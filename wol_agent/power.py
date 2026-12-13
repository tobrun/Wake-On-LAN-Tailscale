from __future__ import annotations

import asyncio

from .config import Config, Machine


class ShutdownError(RuntimeError):
    pass


def ssh_command(config: Config, machine: Machine) -> list[str]:
    """The argv for the shutdown invocation, kept separate so it is testable."""
    return [
        "ssh",
        "-i", config.ssh_key,
        "-p", str(machine.ssh_port),
        "-o", "BatchMode=yes",
        "-o", "ConnectTimeout=5",
        "-o", "StrictHostKeyChecking=accept-new",
        "-o", f"UserKnownHostsFile={config.known_hosts}",
        f"{machine.ssh_user}@{machine.ip}",
        machine.shutdown_command,
    ]


async def ssh_shutdown(config: Config, machine: Machine, timeout: float = 15.0) -> None:
    """Ask the target to power off over SSH.

    With the recommended setup the target's authorized_keys entry forces the real
    command, so what is sent here only has to be allowed by that setup.
    """
    proc = await asyncio.create_subprocess_exec(
        *ssh_command(config, machine),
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
