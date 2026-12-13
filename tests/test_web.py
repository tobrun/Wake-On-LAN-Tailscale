import json

import pytest
from fastapi.testclient import TestClient

from wol_agent.main import STATIC_DIR, create_app


@pytest.fixture
def client(config):
    async def probe(_machine):
        return True

    return TestClient(create_app(config, probe=probe))


def test_page_is_public(client):
    r = client.get("/")
    assert r.status_code == 200
    assert r.headers["content-type"].startswith("text/html")
    assert '<script src="/static/app.js"' in r.text


def test_page_has_strict_headers(client):
    r = client.get("/")
    assert "default-src 'self'" in r.headers["content-security-policy"]
    assert r.headers["x-content-type-options"] == "nosniff"
    assert r.headers["cache-control"] == "no-cache"


@pytest.mark.parametrize(
    ("path", "content_type"),
    [
        ("/static/app.js", "text/javascript"),
        ("/static/app.css", "text/css"),
        ("/static/icon.svg", "image/svg+xml"),
        ("/static/manifest.json", "application/json"),
    ],
)
def test_assets_are_served(client, path, content_type):
    r = client.get(path)
    assert r.status_code == 200
    assert r.headers["content-type"].startswith(content_type)


def test_manifest_icons_exist():
    manifest = json.loads((STATIC_DIR / "manifest.json").read_text())
    for icon in manifest["icons"]:
        assert (STATIC_DIR / icon["src"].removeprefix("/static/")).is_file(), icon["src"]


def test_api_docs_are_disabled(client):
    assert client.get("/docs").status_code == 404
    assert client.get("/openapi.json").status_code == 404
