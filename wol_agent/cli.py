from __future__ import annotations

import argparse
import os

from .config import load_config
from .main import create_app


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(
        prog="wol-agent",
        description="Wake, check and shut down the machines on your LAN.",
    )
    parser.add_argument(
        "--config",
        help="path to config.yaml (default: $WOL_AGENT_CONFIG, ./config.yaml, or /config/config.yaml)",
    )
    parser.add_argument("--host", default=os.environ.get("HOST", "127.0.0.1"))
    parser.add_argument("--port", type=int, default=int(os.environ.get("PORT", "8787")))
    args = parser.parse_args(argv)

    import uvicorn

    app = create_app(load_config(args.config))
    uvicorn.run(app, host=args.host, port=args.port)
