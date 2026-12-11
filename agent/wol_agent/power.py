from __future__ import annotations

import asyncio

from .config import Config, Machine


class ShutdownError(RuntimeError):
    pass


async def ssh_shutdown(config: Config, machine: Machine, timeout: float = 15.0) -> None:
    """Ask the target to power off over SSH.

    The target's authorized_keys entry forces the real command, so the command sent
    here is only informational.
    """
    proc = await asyncio.create_subprocess_exec(
        "ssh",
        "-i", config.ssh_key,
        "-p", str(machine.ssh_port),
        "-o", "BatchMode=yes",
        "-o", "ConnectTimeout=5",
        "-o", "StrictHostKeyChecking=accept-new",
        "-o", f"UserKnownHostsFile={config.known_hosts}",
        f"{machine.ssh_user}@{machine.ip}",
        "poweroff",
        stdin=asyncio.subprocess.DEVNULL,
        stdout=asyncio.subprocess.PIPE,
        stderr=asyncio.subprocess.PIPE,
    )
    try:
        _, stderr = await asyncio.wait_for(proc.communicate(), timeout)
    except asyncio.TimeoutError:
        proc.kill()
        raise ShutdownError("ssh timed out")
    message = stderr.decode(errors="replace").strip()
    # The machine may drop the connection as it goes down; that still counts as success.
    if proc.returncode == 0 or (proc.returncode == 255 and "closed by remote host" in message):
        return
    raise ShutdownError(message or f"ssh exited with {proc.returncode}")
