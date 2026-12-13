import pytest
from pydantic import ValidationError

from wol_agent.config import Config, load_config


def test_mac_is_normalised(config):
    assert config.machine("server").mac == "aa:bb:cc:dd:ee:01"
    assert config.machine("workstation").broadcast == "255.255.255.255"
    assert config.machine("nope") is None


def test_rejects_bad_mac():
    with pytest.raises(ValidationError):
        Config.model_validate(
            {"api_token": "x" * 16, "machines": [{"id": "a", "name": "A", "mac": "zz", "ip": "1.2.3.4"}]}
        )


def test_rejects_duplicate_ids():
    m = {"id": "a", "name": "A", "mac": "00:11:22:33:44:55", "ip": "1.2.3.4"}
    with pytest.raises(ValidationError):
        Config.model_validate({"api_token": "x" * 16, "machines": [m, m]})


def test_token_from_env(tmp_path, monkeypatch):
    path = tmp_path / "config.yaml"
    path.write_text("machines:\n  - {id: a, name: A, mac: '00:11:22:33:44:55', ip: 1.2.3.4}\n")
    monkeypatch.setenv("WOL_AGENT_TOKEN", "from-env-0123456789")
    assert load_config(path).api_token == "from-env-0123456789"
