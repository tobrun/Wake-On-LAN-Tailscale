import pytest

from wol_agent.config import Config

TOKEN = "test-token-0123456789"


@pytest.fixture
def config() -> Config:
    return Config.model_validate(
        {
            "api_token": TOKEN,
            "machines": [
                {"id": "server", "name": "Server", "mac": "AA-BB-CC-DD-EE-01", "ip": "192.168.1.10",
                 "broadcast": "192.168.1.255"},
                {"id": "workstation", "name": "Workstation", "mac": "aa:bb:cc:dd:ee:02", "ip": "192.168.1.11"},
            ],
        }
    )
