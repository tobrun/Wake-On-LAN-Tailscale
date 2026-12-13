# Wake-on-LAN agent

Wake, check and shut down the machines on your LAN from any browser, anywhere.

A Wake-on-LAN magic packet is a layer-2 broadcast that only travels on the local network, and a sleeping machine isn't running a VPN, so a phone can't wake it directly.
Instead, one always-on box on the LAN (a NAS, a Raspberry Pi, a home server, a router) runs a small **agent** that serves a web page and does the LAN work:

```
Browser ──HTTPS──► HTTPS front (tailscale serve / caddy / nginx) ──► agent (127.0.0.1:8787, host network)
                                                                    ├─ WoL UDP broadcast :9 ─► target NIC
                                                                    ├─ TCP probe :22        ─► online/offline
                                                                    └─ ssh (forced command) ─► poweroff
```

The web page is a phone-friendly installable PWA: no app store, no build step, no external assets.

## Quick start

1. Pick one always-on Linux box on the same LAN as the machines you want to control.
2. Follow [docs/setup.md](docs/setup.md) once: it covers enabling WoL on the targets, letting the agent shut them down over SSH with a single-command forced key, and running the agent (Docker or bare metal).
3. On each phone or laptop, open the agent's address, enter the token once, and "Add to Home screen".

## Web page

Open the agent's address in any browser and enter the `api_token` once.
The token is kept in that browser's local storage.
A link of the form `https://<agent>/#token=<token>` signs a browser in directly; the token is in the URL fragment, so it is never sent to the server, and the page removes it from the address bar.
Use "Add to Home screen" on a phone to get an app icon.

## Agent API

The page and its files under `/static` are public.
All `/api` routes require `Authorization: Bearer <api_token>`.

| Method | Path                           | Result |
|--------|--------------------------------|--------|
| GET    | `/`                            | The web page |
| GET    | `/healthz`                     | `{"status":"ok"}` |
| GET    | `/api/machines`                | `[{id, name, state, last_change}]` |
| POST   | `/api/machines/{id}/wake`      | Sends the magic packet; the state becomes `booting` (a no-op if the machine is already online) |
| POST   | `/api/machines/{id}/shutdown`  | Runs the machine's `shutdown_command` over SSH; the state becomes `shutting_down` (409 if offline, 502 if SSH fails) |

`state` is one of `online`, `offline`, `booting`, or `shutting_down`.

## Configuration

All configuration lives in one YAML file (`config.example.yaml` is the template; `docs/setup.md` explains every field).
Machine identity, addresses, SSH user and the shutdown command are per-machine; anything about *how* the agent is exposed (TLS, DNS, ACLs) is deliberately left to the HTTPS front in front of it.

## Development

```sh
python3 -m venv .venv && .venv/bin/pip install -e '.[dev]' && .venv/bin/pytest
```

Run the agent locally with `wol-agent --config config.yaml`.
The page is plain HTML, CSS and JavaScript in `wol_agent/static/`, with no build step.

## Security

See [SECURITY.md](SECURITY.md) for the threat model and how to report vulnerabilities.

## License

[MIT](LICENSE)
