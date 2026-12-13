# Security Policy

## Reporting a Vulnerability

Please report security vulnerabilities privately via GitHub's
["Report a vulnerability"](../../security/advisories/new) form.
Expect a response within a week. Please do not open a public issue for
unpatched vulnerabilities.

## What this tool does, and what it does not

The agent can wake machines with Wake-on-LAN and shut them down over SSH, so
treat its host like a machine with power control over your LAN.

- **API token.** Every `/api` route requires a long random bearer token,
  compared in constant time. Generate one with `openssl rand -hex 32`. Anyone
  with the token can shut your machines down, so keep the agent reachable only
  over a trusted network (a tailnet, a VPN, or your LAN) and always serve it
  over HTTPS. Never expose it to the public internet.
- **SSH key.** The agent's key should only ever be able to shut machines down.
  The setup guide uses a dedicated user plus an `authorized_keys` forced command
  and a sudoers rule limited to a single `systemctl poweroff` invocation, so a
  leaked key cannot run anything else.
- **Host keys.** Target host keys are recorded with
  `StrictHostKeyChecking=accept-new` in a file you persist (`data/known_hosts`).
  Review that file after the first connect and keep it; a changed key makes
  future shutdowns to that target fail.
- **Web page.** The page sends the token only to its own origin, keeps it in
  `localStorage`, and is served with a strict Content-Security-Policy, no
  inline script, and `no-referrer`. The `#token=` sign-in link puts the token
  in the URL fragment, which browsers never send to the server.

## Things intentionally out of scope

- Multi-user accounts or per-machine permissions (one shared token by design).
- Encryption of `config.yaml` and `known_hosts` at rest; protect the deploy
  directory with normal file permissions.
- WoL across routers or the internet; the magic packet is a layer-2 broadcast
  by design.
