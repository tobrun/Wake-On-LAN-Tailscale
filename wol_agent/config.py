from __future__ import annotations

import os
import re
from pathlib import Path

import yaml
from pydantic import BaseModel, Field, field_validator, model_validator

MAC_RE = re.compile(r"^([0-9a-f]{2}[:-]){5}[0-9a-f]{2}$", re.IGNORECASE)


class Machine(BaseModel):
    id: str = Field(pattern=r"^[a-z0-9][a-z0-9_-]*$")
    name: str
    mac: str
    ip: str
    broadcast: str = "255.255.255.255"
    ssh_user: str = "poweroff"
    ssh_port: int = 22
    probe_port: int = 22
    # Sent over SSH; on the recommended targets an authorized_keys forced command
    # runs the real power-off command instead, so this only needs to match it loosely.
    shutdown_command: str = "poweroff"

    @field_validator("mac")
    @classmethod
    def _check_mac(cls, v: str) -> str:
        if not MAC_RE.match(v):
            raise ValueError(f"invalid MAC address: {v!r}")
        return v.lower().replace("-", ":")


class Config(BaseModel):
    api_token: str = Field(min_length=16)
    ssh_key: str = "/keys/id_ed25519"
    known_hosts: str = "/data/known_hosts"
    boot_timeout: float = 120.0
    shutdown_timeout: float = 90.0
    machines: list[Machine]

    @model_validator(mode="after")
    def _unique_ids(self) -> "Config":
        ids = [m.id for m in self.machines]
        if len(ids) != len(set(ids)):
            raise ValueError("machine ids must be unique")
        return self

    def machine(self, machine_id: str) -> Machine | None:
        return next((m for m in self.machines if m.id == machine_id), None)


def default_config_path() -> Path:
    """The configured path, else ./config.yaml (bare metal), else the container path."""
    if env := os.environ.get("WOL_AGENT_CONFIG"):
        return Path(env)
    local = Path("config.yaml")
    return local if local.exists() else Path("/config/config.yaml")


def load_config(path: str | os.PathLike[str] | None = None) -> Config:
    path = Path(path or default_config_path())
    with path.open() as f:
        data = yaml.safe_load(f) or {}
    # Allow the token to come from the environment so it can stay out of the file.
    if token := os.environ.get("WOL_AGENT_TOKEN"):
        data["api_token"] = token
    return Config.model_validate(data)
