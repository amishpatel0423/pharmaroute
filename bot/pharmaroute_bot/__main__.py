import logging

from dotenv import load_dotenv

from .bot import PharmaRouteBot
from .config import Config
from .store import Store


def main() -> None:
    load_dotenv()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
    cfg = Config.from_env()
    store = Store(cfg.db_path)
    bot = PharmaRouteBot(cfg, store)
    bot.run(cfg.discord_token, log_handler=None)


if __name__ == "__main__":
    main()
