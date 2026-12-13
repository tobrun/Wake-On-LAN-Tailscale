"""Tests for the SSH shutdown invocation."""

from wol_agent.config import Config
from wol_agent.power import ShutdownError, ssh_command


def make_config(**machine_overrides) -> Config:
    machine = {
        "id": "server",
        "name": "Server",
        "mac": "aa:bb:cc:dd:ee:01",
        "ip": "192.168.1.10",
        **machine_overrides,
    }
    return Config.model_validate({"api_token": "test-token-0123456789", "machines": [machine]})


def test_uses_configured_command_and_paths():
    config = make_config(shutdown_command="osascript -e 'tell app \"System Events\" to shut down'", ssh_user="mac")
    argv = ssh_command(config, config.machines[0])
    assert argv[0] == "ssh"
    assert f"mac@{config.machines[0].ip}" in argv
    assert argv[-1] == "osascript -e 'tell app \"System Events\" to shut down'"
    assert argv[argv.index("-i") + 1] == "/keys/id_ed25519"  # default ssh_key
    known_hosts_opt = argv[argv.index("UserKnownHostsFile=/data/known_hosts") - 1]
    assert known_hosts_opt == "-o"  # default known_hosts


def test_default_command_is_poweroff():
    config = make_config()
    assert ssh_command(config, config.machines[0])[-1] == "poweroff"


def test_shutdown_error_is_runtime_error():
    assert issubclass(ShutdownError, RuntimeError)
