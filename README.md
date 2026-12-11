# Machine Manager

Check, wake, and shut down the home server and workstation from an Android phone, from anywhere, over Tailscale.

A Wake-on-LAN magic packet is a layer-2 broadcast that only travels on the local network, and a sleeping machine isn't running Tailscale, so the phone can't wake it directly. Instead, the always-on Synology NAS runs a small **agent** on the LAN. The phone talks to the agent over Tailscale, and the agent does the LAN work:

```
Phone (Tailscale) ──HTTPS──► NAS: tailscale serve ──► agent (127.0.0.1:8787, host network)
                                                       ├─ WoL UDP broadcast :9 ─► target NIC
                                                       ├─ TCP probe :22        ─► online/offline
                                                       └─ ssh (forced command) ─► systemctl poweroff
```

| Path       | What                                                        |
|------------|-------------------------------------------------------------|
| `agent/`   | Python/FastAPI relay, packaged as a Docker container for the NAS |
| `android/` | Kotlin + Jetpack Compose app                                |
| `docs/setup.md` | Step-by-step setup for targets, NAS, and phone         |

## Agent API

All routes except `/healthz` require `Authorization: Bearer <api_token>`.

| Method | Path                           | Result |
|--------|--------------------------------|--------|
| GET    | `/healthz`                     | `{"status":"ok"}` |
| GET    | `/api/machines`                | `[{id, name, state, last_change}]` |
| POST   | `/api/machines/{id}/wake`      | Sends the magic packet; the state becomes `booting` (a no-op if the machine is already online) |
| POST   | `/api/machines/{id}/shutdown`  | SSH poweroff; the state becomes `shutting_down` (409 if offline, 502 if SSH fails) |

`state` is one of `online`, `offline`, `booting`, or `shutting_down`.

## Development

```sh
# agent
cd agent && python3 -m venv .venv && .venv/bin/pip install -e '.[dev]' && .venv/bin/pytest

# android (JDK 17 + Android SDK 35; sdk.dir in android/local.properties)
cd android && ./gradlew assembleDebug testDebugUnitTest
# APK: android/app/build/outputs/apk/debug/app-debug.apk
```
