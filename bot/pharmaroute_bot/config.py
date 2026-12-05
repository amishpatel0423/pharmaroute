from __future__ import annotations

import os
from dataclasses import dataclass


@dataclass(frozen=True)
class Config:
    discord_token: str
    api_token: str
    guild_id: int | None
    channel_id: int | None
    staff_role: str
    http_host: str
    http_port: int
    tls_cert: str | None
    tls_key: str | None
    db_path: str
    tz: str

    @staticmethod
    def from_env() -> "Config":
        def opt_int(name: str) -> int | None:
            value = os.environ.get(name, "").strip()
            return int(value) if value else None

        cfg = Config(
            discord_token=os.environ.get("DISCORD_TOKEN", "").strip(),
            api_token=os.environ.get("API_TOKEN", "").strip(),
            guild_id=opt_int("GUILD_ID"),
            channel_id=opt_int("CHANNEL_ID"),
            staff_role=os.environ.get("STAFF_ROLE", "Pharmacy Staff").strip(),
            http_host=os.environ.get("HTTP_HOST", "0.0.0.0").strip(),
            http_port=int(os.environ.get("HTTP_PORT", "8080")),
            tls_cert=os.environ.get("TLS_CERT", "").strip() or None,
            tls_key=os.environ.get("TLS_KEY", "").strip() or None,
            db_path=os.environ.get("DB_PATH", "data/pharmaroute.db").strip(),
            tz=os.environ.get("TZ", "America/Edmonton").strip(),
        )
        if not cfg.discord_token:
            raise SystemExit("DISCORD_TOKEN is not set (see .env.example)")
        if len(cfg.api_token) < 24:
            raise SystemExit("API_TOKEN must be set to a long random secret (at least 24 characters)")
        return cfg
