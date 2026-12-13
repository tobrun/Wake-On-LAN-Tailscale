from __future__ import annotations

import asyncio
import time
from collections.abc import Awaitable, Callable
from enum import Enum

from .config import Machine

Probe = Callable[[Machine], Awaitable[bool]]


class State(str, Enum):
    ONLINE = "online"
    OFFLINE = "offline"
    BOOTING = "booting"
    SHUTTING_DOWN = "shutting_down"


async def tcp_probe(machine: Machine, timeout: float = 1.0) -> bool:
    """A machine counts as up when its probe port (sshd by default) accepts connections."""
    try:
        _, writer = await asyncio.wait_for(
            asyncio.open_connection(machine.ip, machine.probe_port), timeout
        )
    except (OSError, asyncio.TimeoutError):
        return False
    writer.close()
    try:
        await writer.wait_closed()
    except OSError:
        pass
    return True


class Tracker:
    """Combines live probe results with the agent's own recent actions.

    After a wake the machine reports `booting` until the probe succeeds or the boot
    timeout passes, and after a shutdown it reports `shutting_down` until the probe
    fails or the shutdown timeout passes.
    """

    def __init__(
        self,
        machine: Machine,
        probe: Probe,
        boot_timeout: float,
        shutdown_timeout: float,
        clock: Callable[[], float] = time.monotonic,
        wall_clock: Callable[[], float] = time.time,
    ) -> None:
        self.machine = machine
        self._probe = probe
        self._boot_timeout = boot_timeout
        self._shutdown_timeout = shutdown_timeout
        self._clock = clock
        self._wall_clock = wall_clock
        self._pending: tuple[State, float] | None = None
        self._last_state: State | None = None
        self.last_change: float | None = None

    def mark_booting(self) -> None:
        self._pending = (State.BOOTING, self._clock() + self._boot_timeout)
        self._record(State.BOOTING)

    def mark_shutting_down(self) -> None:
        self._pending = (State.SHUTTING_DOWN, self._clock() + self._shutdown_timeout)
        self._record(State.SHUTTING_DOWN)

    async def state(self) -> State:
        reachable = await self._probe(self.machine)
        state = State.ONLINE if reachable else State.OFFLINE
        if self._pending is not None:
            kind, deadline = self._pending
            done = reachable if kind is State.BOOTING else not reachable
            if done or self._clock() >= deadline:
                self._pending = None
            else:
                state = kind
        self._record(state)
        return state

    def _record(self, state: State) -> None:
        if state is not self._last_state:
            self._last_state = state
            self.last_change = self._wall_clock()
