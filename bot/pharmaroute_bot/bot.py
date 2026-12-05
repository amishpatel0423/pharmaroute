"""Discord slash commands. Messages show labels and counts only: never addresses or names."""

from __future__ import annotations

import logging
import ssl

import discord
from aiohttp import web
from discord import app_commands

from .api import create_app, format_time
from .config import Config
from .privacy import PrivacyError, check_label
from .store import Store, now_ms

log = logging.getLogger(__name__)

STATUS_EMOJI = {"queued": "⏳", "on_phone": "📱", "delivered": "✅", "failed": "⚠️"}
STATUS_TEXT = {"queued": "waiting for the phone", "on_phone": "on the driver's route", "delivered": "delivered", "failed": "failed"}
MAX_ADDRESS_LEN = 200


def describe(stop_id: int, label: str | None) -> str:
    return f"#{stop_id}" + (f" ({label})" if label else "")


class PharmaRouteBot(discord.Client):
    def __init__(self, cfg: Config, store: Store):
        super().__init__(intents=discord.Intents.default())
        self.cfg = cfg
        self.store = store
        self.tree = app_commands.CommandTree(self)
        self._runner: web.AppRunner | None = None
        register_commands(self)

    async def setup_hook(self) -> None:
        app = create_app(self.store, self.cfg.api_token, self.post_update, self.cfg.tz)
        self._runner = web.AppRunner(app)
        await self._runner.setup()
        ssl_ctx = None
        if self.cfg.tls_cert and self.cfg.tls_key:
            ssl_ctx = ssl.create_default_context(ssl.Purpose.CLIENT_AUTH)
            ssl_ctx.load_cert_chain(self.cfg.tls_cert, self.cfg.tls_key)
        await web.TCPSite(self._runner, self.cfg.http_host, self.cfg.http_port, ssl_context=ssl_ctx).start()
        log.info("HTTP API listening on %s:%s (%s)", self.cfg.http_host, self.cfg.http_port, "https" if ssl_ctx else "http")

        if self.cfg.guild_id:
            guild = discord.Object(id=self.cfg.guild_id)
            self.tree.copy_global_to(guild=guild)
            await self.tree.sync(guild=guild)
        else:
            await self.tree.sync()

    async def close(self) -> None:
        if self._runner:
            await self._runner.cleanup()
        await super().close()

    async def post_update(self, text: str) -> None:
        if not self.cfg.channel_id:
            return
        channel = self.get_channel(self.cfg.channel_id) or await self.fetch_channel(self.cfg.channel_id)
        await channel.send(text, allowed_mentions=discord.AllowedMentions.none())


def is_staff(cfg: Config):
    def predicate(interaction: discord.Interaction) -> bool:
        member = interaction.user
        roles = getattr(member, "roles", [])
        return any(r.name == cfg.staff_role or str(r.id) == cfg.staff_role for r in roles)
    return app_commands.check(predicate)


class BulkAddModal(discord.ui.Modal, title="Bulk add stops"):
    lines = discord.ui.TextInput(
        label="One stop per line: address | label",
        style=discord.TextStyle.paragraph,
        placeholder="10234 104 St NW, Edmonton | Bag 14\n8882 170 St NW, Edmonton | Bag 15",
        max_length=4000,
    )

    def __init__(self, bot: PharmaRouteBot):
        super().__init__()
        self.bot = bot

    async def on_submit(self, interaction: discord.Interaction) -> None:
        added: list[str] = []
        problems: list[str] = []
        for n, raw in enumerate(str(self.lines.value).splitlines(), start=1):
            if not raw.strip():
                continue
            address, _, label_text = raw.partition("|")
            address = address.strip()
            if not address or len(address) > MAX_ADDRESS_LEN:
                problems.append(f"line {n}: address missing or too long")
                continue
            try:
                label = check_label(label_text)
            except PrivacyError as e:
                problems.append(f"line {n}: {e}")
                continue
            stop_id = self.bot.store.add_stop(address, label, created_by=str(interaction.user.id))
            added.append(describe(stop_id, label))
        text = f"Queued {len(added)} stop(s): {', '.join(added) or 'none'}."
        if problems:
            text += "\nNot added:\n" + "\n".join(f"• {p}" for p in problems)
        await interaction.response.send_message(text[:1900], ephemeral=True)


class ConfirmClear(discord.ui.View):
    def __init__(self, bot: PharmaRouteBot):
        super().__init__(timeout=60)
        self.bot = bot

    @discord.ui.button(label="Yes, clear everything", style=discord.ButtonStyle.danger)
    async def confirm(self, interaction: discord.Interaction, _: discord.ui.Button) -> None:
        self.bot.store.clear()
        await interaction.response.edit_message(content="Cleared all queued stops, events and progress.", view=None)

    @discord.ui.button(label="Cancel", style=discord.ButtonStyle.secondary)
    async def cancel(self, interaction: discord.Interaction, _: discord.ui.Button) -> None:
        await interaction.response.edit_message(content="Nothing was cleared.", view=None)


def register_commands(bot: PharmaRouteBot) -> None:
    tree, store, cfg = bot.tree, bot.store, bot.cfg
    staff = is_staff(cfg)

    @tree.command(name="add", description="Queue a delivery stop for the driver")
    @app_commands.describe(
        address="Delivery address",
        label="Bag number or initials only. Never a patient name.",
        notes="Gate code, buzz number (not posted in the channel)",
        emergency="Deliver before everything else",
        first="Deliver first (after emergencies)",
        last="Deliver last",
    )
    @staff
    async def add(interaction: discord.Interaction, address: str, label: str | None = None, notes: str | None = None,
                  emergency: bool = False, first: bool = False, last: bool = False) -> None:
        address = address.strip()
        if not address or len(address) > MAX_ADDRESS_LEN:
            return await interaction.response.send_message("Enter an address (200 characters max).", ephemeral=True)
        if emergency and last:
            return await interaction.response.send_message("An emergency stop can't be pinned last: emergencies go first.", ephemeral=True)
        if first and last:
            return await interaction.response.send_message("A stop can't be both first and last.", ephemeral=True)
        try:
            clean_label = check_label(label)
        except PrivacyError as e:
            return await interaction.response.send_message(str(e), ephemeral=True)
        stop_id = store.add_stop(address, clean_label, (notes or "").strip()[:500] or None,
                                 emergency=emergency, first=first, last=last, created_by=str(interaction.user.id))
        flags = [f for f, on in (("EMERGENCY", emergency), ("first", first), ("last", last)) if on]
        await interaction.response.send_message(
            f"Queued stop {describe(stop_id, clean_label)}" + (f" [{', '.join(flags)}]" if flags else "")
            + ". The driver's phone picks it up within 2 minutes while the app is open.",
            ephemeral=True,
        )
        if emergency:
            await bot.post_update(f"🚨 New EMERGENCY stop added: {clean_label or f'stop #{stop_id}'}")

    @tree.command(name="bulkadd", description="Queue several stops at once")
    @staff
    async def bulkadd(interaction: discord.Interaction) -> None:
        await interaction.response.send_modal(BulkAddModal(bot))

    @tree.command(name="list", description="Show queued and in-progress stops")
    @staff
    async def list_cmd(interaction: discord.Interaction) -> None:
        stops = store.list_stops()
        if not stops:
            return await interaction.response.send_message("No stops queued from Discord today.", ephemeral=True)
        lines = []
        for s in stops:
            tags = "".join(t for t, on in ((" 🚨", s.emergency), (" ⬆️first", s.first), (" ⬇️last", s.last)) if on)
            lines.append(f"{STATUS_EMOJI[s.status]} {describe(s.id, s.label)}{tags}: {STATUS_TEXT[s.status]}")
        await interaction.response.send_message("\n".join(lines)[:1900], ephemeral=True)

    @tree.command(name="remove", description="Remove a queued stop that the phone hasn't picked up yet")
    @app_commands.describe(id="Stop number from /list")
    @staff
    async def remove(interaction: discord.Interaction, id: int) -> None:
        result = store.remove(id)
        text = {
            "removed": f"Removed stop #{id}.",
            "on_phone": f"Stop #{id} is already on the driver's phone. Ask the driver to delete it there.",
            "missing": f"There is no stop #{id}.",
        }[result]
        await interaction.response.send_message(text, ephemeral=True)

    @tree.command(name="clear", description="Clear all queued stops, events and progress")
    @staff
    async def clear(interaction: discord.Interaction) -> None:
        await interaction.response.send_message("Clear everything for today?", view=ConfirmClear(bot), ephemeral=True)

    @tree.command(name="status", description="Driver progress")
    @staff
    async def status(interaction: discord.Interaction) -> None:
        p = store.progress()
        if not p:
            return await interaction.response.send_message("No update from the driver yet today.", ephemeral=True)
        eta = f" · about {round(p['eta_seconds'] / 60)} min of driving left" if p.get("eta_seconds") else ""
        await interaction.response.send_message(
            f"🚚 {p['delivered']} delivered · {p['remaining']} remaining · {p['failed']} failed{eta}\n"
            f"Last update {format_time(p['updated_at'], cfg.tz)}",
            ephemeral=True,
        )

    @tree.command(name="summary", description="Post today's delivery summary in the channel")
    @staff
    async def summary(interaction: discord.Interaction) -> None:
        s = store.summary()
        lines = [
            "📋 **Delivery summary**",
            f"✅ Delivered: {s['delivered']}",
            f"⚠️ Failed: {s['failed']}",
        ]
        if s["progress"]:
            lines.append(f"📦 Still on route: {s['progress']['remaining']}")
        if s["first_at"]:
            lines.append(f"🕒 {format_time(s['first_at'], cfg.tz)} to {format_time(s['last_at'], cfg.tz)}")
        lines.append(f"Queued from Discord: {s['queued_from_discord']}")
        await interaction.response.send_message("\n".join(lines), allowed_mentions=discord.AllowedMentions.none())

    @tree.error
    async def on_error(interaction: discord.Interaction, error: app_commands.AppCommandError) -> None:
        if isinstance(error, app_commands.CheckFailure):
            text = f"You need the **{cfg.staff_role}** role to use this command."
        else:
            log.exception("Command failed", exc_info=error)
            text = "Something went wrong. Try again."
        if interaction.response.is_done():
            await interaction.followup.send(text, ephemeral=True)
        else:
            await interaction.response.send_message(text, ephemeral=True)
