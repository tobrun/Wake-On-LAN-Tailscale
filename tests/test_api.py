import pytest
from fastapi.testclient import TestClient

from wol_agent.main import create_app
from wol_agent.power import ShutdownError

from .conftest import TOKEN

AUTH = {"Authorization": f"Bearer {TOKEN}"}


@pytest.fixture
def env(config):
    up = {"server": True, "workstation": False}
    woken, shut = [], []
    fail = {"shutdown": None}

    async def probe(machine):
        return up[machine.id]

    def waker(machine):
        woken.append(machine.id)

    async def shutdowner(_config, machine):
        if fail["shutdown"]:
            raise ShutdownError(fail["shutdown"])
        shut.append(machine.id)

    client = TestClient(create_app(config, probe=probe, waker=waker, shutdowner=shutdowner))
    return client, up, woken, shut, fail


def test_healthz_is_public(env):
    client, *_ = env
    assert client.get("/healthz").json() == {"status": "ok"}


@pytest.mark.parametrize("headers", [{}, {"Authorization": "Bearer wrong"}, {"Authorization": TOKEN}])
def test_requires_token(env, headers):
    client, *_ = env
    assert client.get("/api/machines", headers=headers).status_code == 401
    assert client.post("/api/machines/server/wake", headers=headers).status_code == 401


def test_list(env):
    client, *_ = env
    body = client.get("/api/machines", headers=AUTH).json()
    assert [(m["id"], m["name"], m["state"]) for m in body] == [
        ("server", "Server", "online"),
        ("workstation", "Workstation", "offline"),
    ]
    assert all(isinstance(m["last_change"], float) for m in body)


def test_wake_offline_machine(env):
    client, up, woken, *_ = env
    r = client.post("/api/machines/workstation/wake", headers=AUTH)
    assert r.status_code == 200
    assert r.json()["state"] == "booting"
    assert woken == ["workstation"]
    up["workstation"] = True
    assert client.get("/api/machines", headers=AUTH).json()[1]["state"] == "online"


def test_wake_online_machine_is_noop(env):
    client, _, woken, *_ = env
    r = client.post("/api/machines/server/wake", headers=AUTH)
    assert r.json()["state"] == "online"
    assert woken == []


def test_shutdown(env):
    client, up, _, shut, _ = env
    r = client.post("/api/machines/server/shutdown", headers=AUTH)
    assert r.status_code == 200
    assert r.json()["state"] == "shutting_down"
    assert shut == ["server"]
    up["server"] = False
    assert client.get("/api/machines", headers=AUTH).json()[0]["state"] == "offline"


def test_shutdown_offline_conflicts(env):
    client, *_ = env
    assert client.post("/api/machines/workstation/shutdown", headers=AUTH).status_code == 409


def test_shutdown_failure_is_reported(env):
    client, *_, fail = env
    fail["shutdown"] = "Permission denied (publickey)"
    r = client.post("/api/machines/server/shutdown", headers=AUTH)
    assert r.status_code == 502
    assert "Permission denied" in r.json()["detail"]
    assert client.get("/api/machines", headers=AUTH).json()[0]["state"] == "online"


def test_unknown_machine(env):
    client, *_ = env
    assert client.post("/api/machines/nope/wake", headers=AUTH).status_code == 404
