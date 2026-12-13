from __future__ import annotations

import asyncio
import hmac
from collections.abc import Awaitable, Callable

from fastapi import Depends, FastAPI, HTTPException, Request, status
from pydantic import BaseModel

from .config import Config, Machine, load_config
from .power import ShutdownError, ssh_shutdown
from .status import Probe, State, Tracker, tcp_probe
from .wol import send_magic_packet

Waker = Callable[[Machine], None]
Shutdowner = Callable[[Config, Machine], Awaitable[None]]


class MachineStatus(BaseModel):
    id: str
    name: str
    state: State
    last_change: float | None


def _default_waker(machine: Machine) -> None:
    send_magic_packet(machine.mac, machine.broadcast)


def create_app(
    config: Config,
    probe: Probe = tcp_probe,
    waker: Waker = _default_waker,
    shutdowner: Shutdowner = ssh_shutdown,
    tracker_factory: Callable[[Machine], Tracker] | None = None,
) -> FastAPI:
    app = FastAPI(title="WoL agent")
    make_tracker = tracker_factory or (
        lambda m: Tracker(m, probe, config.boot_timeout, config.shutdown_timeout)
    )
    trackers = {m.id: make_tracker(m) for m in config.machines}
    expected = f"Bearer {config.api_token}".encode()

    def require_token(request: Request) -> None:
        given = request.headers.get("authorization", "").encode()
        if not hmac.compare_digest(given, expected):
            raise HTTPException(status.HTTP_401_UNAUTHORIZED, "invalid token")

    def get_tracker(machine_id: str) -> Tracker:
        tracker = trackers.get(machine_id)
        if tracker is None:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "unknown machine")
        return tracker

    async def snapshot(tracker: Tracker) -> MachineStatus:
        state = await tracker.state()
        m = tracker.machine
        return MachineStatus(id=m.id, name=m.name, state=state, last_change=tracker.last_change)

    @app.get("/healthz")
    async def healthz() -> dict[str, str]:
        return {"status": "ok"}

    @app.get("/api/machines", dependencies=[Depends(require_token)])
    async def list_machines() -> list[MachineStatus]:
        return list(await asyncio.gather(*(snapshot(t) for t in trackers.values())))

    @app.post("/api/machines/{machine_id}/wake", dependencies=[Depends(require_token)])
    async def wake(machine_id: str) -> MachineStatus:
        tracker = get_tracker(machine_id)
        if await tracker.state() is State.ONLINE:
            return await snapshot(tracker)
        try:
            waker(tracker.machine)
        except OSError as e:
            raise HTTPException(status.HTTP_502_BAD_GATEWAY, f"failed to send magic packet: {e}")
        tracker.mark_booting()
        return await snapshot(tracker)

    @app.post("/api/machines/{machine_id}/shutdown", dependencies=[Depends(require_token)])
    async def shutdown(machine_id: str) -> MachineStatus:
        tracker = get_tracker(machine_id)
        if await tracker.state() is State.OFFLINE:
            raise HTTPException(status.HTTP_409_CONFLICT, "machine is already offline")
        try:
            await shutdowner(config, tracker.machine)
        except ShutdownError as e:
            raise HTTPException(status.HTTP_502_BAD_GATEWAY, f"shutdown failed: {e}")
        tracker.mark_shutting_down()
        return await snapshot(tracker)

    return app


def app() -> FastAPI:
    """Factory for `uvicorn --factory wol_agent.main:app`."""
    return create_app(load_config())
