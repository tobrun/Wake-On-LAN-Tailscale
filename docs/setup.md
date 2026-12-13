# Setup

You need one always-on Linux box on the same LAN as the machines you want to control (a NAS, Raspberry Pi, home server, router), and a machine to configure it from.
Throughout, "**the agent host**" means that box.

## 1. Each target machine

These steps assume Linux. See [Other operating systems](#other-operating-systems) for macOS and Windows notes.

**Enable Wake-on-LAN**

1. In the BIOS/UEFI, enable "Wake on LAN" / "Power on by PCI-E". Disable "ErP" / "Deep sleep" if the board has it, because those cut power to the NIC.
2. Find the wired interface and MAC address: `ip -br link`. WoL needs Ethernet; Wi-Fi generally won't work.
3. Check support: `sudo ethtool <nic> | grep -i wake`. You want `Supports Wake-on: ...g...`.
4. Make it persistent (pick the one that matches your system):
   - NetworkManager: `nmcli c modify "<connection>" 802-3-ethernet.wake-on-lan magic`
   - systemd-networkd: create `/etc/systemd/network/50-wol.link`:
     ```ini
     [Match]
     MACAddress=<mac>

     [Link]
     NamePolicy=kernel database onboard slot path
     WakeOnLan=magic
     ```
5. Reboot, then confirm `ethtool <nic>` shows `Wake-on: g`.
6. On your router, give the machine a **DHCP reservation** so its IP never changes.

**Allow the agent host to power it off, and nothing else**

1. Create a dedicated user: `sudo useradd -m -s /bin/sh poweroff`
2. Allow that user exactly one command: `sudo visudo -f /etc/sudoers.d/poweroff`
   ```
   poweroff ALL=(root) NOPASSWD: /usr/bin/systemctl poweroff
   ```
3. Make sure `sshd` is running and starts on boot. The agent also uses port 22 to detect that the machine is up.
4. After generating the key on the agent host (step 2 below), add it to `/home/poweroff/.ssh/authorized_keys` with a **forced command**, all on one line:
   ```
   command="sudo /usr/bin/systemctl poweroff",no-pty,no-port-forwarding,no-agent-forwarding,no-X11-forwarding ssh-ed25519 AAAA... wol-agent
   ```
   Even if the key leaks, it can only shut the machine down.
   Then set permissions: `sudo chown -R poweroff: /home/poweroff/.ssh && sudo chmod 700 /home/poweroff/.ssh && sudo chmod 600 /home/poweroff/.ssh/authorized_keys`

## 2. Run the agent

Clone this repo on the agent host, then pick Docker or bare metal.

### Docker (recommended)

Works anywhere Docker runs. On a Synology NAS: install **Container Manager** from Package Center and use the steps below over SSH; the Container Manager UI also has a "Project" feature that points at this folder.

```sh
git clone https://github.com/tobrun/wol-agent.git && cd wol-agent
mkdir -p keys data
ssh-keygen -t ed25519 -N "" -C wol-agent -f keys/id_ed25519
cat keys/id_ed25519.pub          # put this into each target's authorized_keys (see above)
cp config.example.yaml config.yaml
openssl rand -hex 32             # use this as api_token in config.yaml
```

Edit `config.yaml`: the `api_token`, plus each machine's `mac`, `ip` and `broadcast` (e.g. `192.168.1.255` for a `192.168.1.0/24` LAN). See [Configuration reference](#configuration-reference).

Start it:

```sh
docker compose up -d --build     # sudo on most systems
```

Check it locally on the host:

```sh
curl -H "Authorization: Bearer <token>" http://127.0.0.1:8787/api/machines
```

Test shutdown access once by hand. This also records the target's host key in `data/known_hosts`:

```sh
docker exec -it wol-agent ssh -i /keys/id_ed25519 -o UserKnownHostsFile=/data/known_hosts poweroff@<target-ip>
```

Careful: **this really powers the machine off.**

To update later, `git pull` (keeping `config.yaml`, `keys/` and `data/`) and run `docker compose up -d --build` again.

### Bare metal

```sh
python3 -m venv .venv && .venv/bin/pip install .
cp config.example.yaml config.yaml      # then edit it; the ssh_key/known_hosts
                                        # defaults are container paths, so point
                                        # them somewhere real like ~/.ssh/...
.venv/bin/wol-agent --host 127.0.0.1 --port 8787
```

Run it under your init system of choice (systemd unit, etc.).
The container needs host networking for the WoL broadcast; bare metal has that naturally.

## 3. Expose it

The agent binds to loopback and speaks plain HTTP; put something in front that adds HTTPS.
Never expose it to the public internet. Any of these works:

- **A tailnet or VPN (easiest).** With [Tailscale](https://tailscale.com): install it on the agent host, then
  ```sh
  sudo tailscale serve --bg --https=8443 http://127.0.0.1:8787
  ```
  The agent is now at `https://<host-name>.<tailnet>.ts.net:8443` (HTTPS certificates must be enabled for the tailnet: admin console → DNS → HTTPS Certificates; the port is 8443 because 443 is often taken).
  Optionally restrict access further with Tailscale ACLs. WireGuard or any VPN that reaches the host works the same way with your own TLS front.
- **A reverse proxy on your LAN.** Any HTTPS reverse proxy (Caddy, nginx, ...) that forwards to `127.0.0.1:8787`. For example, Caddy with an internal CA: `https://machines.internal { reverse_proxy 127.0.0.1:8787 }`.
- **HTTP on the LAN only.** Fine to try things out, but the bearer token then crosses your LAN in clear text, so switch to one of the options above for real use.

## 4. Your devices

1. Join the tailnet / VPN, or just be on the LAN, depending on step 3.
2. Open the agent's address in a browser, enter the `api_token`, and tap **Sign in**.
   To skip typing the token, open `https://<agent-address>/#token=<api_token>` once instead, for example from a QR code.
3. On a phone, use the browser's **Add to Home screen** to get an app icon.

## Configuration reference

| Key                | Default              | Meaning |
|--------------------|----------------------|---------|
| `api_token`        | -                    | Bearer token for all `/api` routes (min 16 chars). Can come from the `WOL_AGENT_TOKEN` env var instead. |
| `ssh_key`          | `/keys/id_ed25519`   | Private key used for shutdown SSH, inside the container. |
| `known_hosts`      | `/data/known_hosts`  | Where target host keys are recorded. Keep it. |
| `boot_timeout`     | `120`                | Seconds to show "booting" before falling back to the probe result. |
| `shutdown_timeout` | `90`                 | Same, for "shutting down". |
| `machines[].id`    | -                    | Stable slug used in API paths. |
| `machines[].name`  | -                    | Shown on the page. |
| `machines[].mac`   | -                    | NIC MAC address, for the magic packet. |
| `machines[].ip`    | -                    | Should be a DHCP reservation or static. |
| `machines[].broadcast` | `255.255.255.255` | Subnet broadcast address of the target's LAN. |
| `machines[].ssh_user` | `poweroff`        | SSH user used for shutdown. |
| `machines[].ssh_port` | `22`              | SSH port for shutdown. |
| `machines[].probe_port` | `22`            | TCP port that means "online" when it accepts connections. |
| `machines[].shutdown_command` | `poweroff` | Command sent over SSH. With the recommended forced-command setup the real power-off runs regardless, but it must still be what your forced-command setup accepts. |

Environment variables: `WOL_AGENT_CONFIG` (config path) and `WOL_AGENT_TOKEN` (token override).
`docker-compose.yml` also reads `HOST` / `PORT`.

## Other operating systems

Waking works the same (it is just a magic packet) as long as WoL is enabled in the OS/firmware.
For shutdown, the agent runs `shutdown_command` over SSH, and the recommended forced-command pattern works anywhere there is an SSH server:

- **macOS**: enable Remote Login; the forced command can run `osascript -e 'tell application "System Events" to shut down'` (set `ssh_user` to a regular user and `shutdown_command` accordingly).
- **Windows**: with the OpenSSH server, the forced command can run `shutdown /s /t 0`.

## Troubleshooting

- **Wake does nothing:** check that the `broadcast` address matches your LAN, and that the container uses `network_mode: host`. Watch for the packet on the target's LAN with `sudo tcpdump -i <nic> udp port 9`. Some NICs only wake from a soft-off (S5) if the machine was shut down cleanly with WoL armed.
- **Shown offline while it's up:** the agent probes `probe_port` (22 by default). Make sure sshd is listening and not firewalled from the agent host.
- **Shutdown fails with 502:** the error text from ssh is shown on the page. `Permission denied (publickey)` means the authorized_keys entry or its permissions are wrong.
