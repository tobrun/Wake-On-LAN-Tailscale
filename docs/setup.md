# Setup

## 1. Each target machine (server and workstation, Linux)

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

**Allow the NAS to power it off, and nothing else**
1. Create a dedicated user: `sudo useradd -m -s /bin/sh poweroff`
2. Allow that user exactly one command: `sudo visudo -f /etc/sudoers.d/poweroff`
   ```
   poweroff ALL=(root) NOPASSWD: /usr/bin/systemctl poweroff
   ```
3. Make sure `sshd` is running and starts on boot. The agent also uses port 22 to detect that the machine is up.
4. After generating the key on the NAS (step 2 below), add it to `/home/poweroff/.ssh/authorized_keys` with a **forced command**, all on one line:
   ```
   command="sudo /usr/bin/systemctl poweroff",no-pty,no-port-forwarding,no-agent-forwarding,no-X11-forwarding ssh-ed25519 AAAA... wol-agent
   ```
   Even if the key leaks, it can only shut the machine down.
   Then set permissions: `sudo chown -R poweroff: /home/poweroff/.ssh && sudo chmod 700 /home/poweroff/.ssh && sudo chmod 600 /home/poweroff/.ssh/authorized_keys`

## 2. Synology NAS

1. Install **Tailscale** and **Container Manager** from Package Center. Log in to Tailscale.
2. Enable SSH on the NAS (Control Panel → Terminal & SNMP), then SSH in and copy this repo's `agent/` directory to e.g. `/volume1/docker/wol-agent`.
3. In that directory:
   ```sh
   mkdir -p keys data
   ssh-keygen -t ed25519 -N "" -C wol-agent -f keys/id_ed25519
   cat keys/id_ed25519.pub          # put this into each target's authorized_keys (see above)
   cp config.example.yaml config.yaml
   openssl rand -hex 32             # use this as api_token in config.yaml
   ```
   Fill in each machine's `mac`, `ip`, and `broadcast` (e.g. `192.168.1.255` for a `192.168.1.0/24` LAN).
4. Start it: `sudo docker compose up -d --build`. You can also create a Container Manager "Project" pointing at this folder.
5. Check it from the NAS: `curl -H "Authorization: Bearer <token>" http://127.0.0.1:8787/api/machines`
6. Test shutdown access once by hand. This also records the host key in `data/known_hosts`:
   `sudo docker exec -it wol-agent ssh -i /keys/id_ed25519 -o UserKnownHostsFile=/data/known_hosts poweroff@<target-ip>`
   Careful: **this really powers the machine off.**
7. Expose it to your tailnet over HTTPS:
   ```sh
   sudo tailscale serve --bg --https=443 http://127.0.0.1:8787
   ```
   It's now at `https://<nas-name>.<tailnet>.ts.net`. HTTPS certificates must be enabled for the tailnet (admin console → DNS → HTTPS Certificates). Optionally, restrict access to the NAS with Tailscale ACLs.

## 3. Phone

1. Install the Tailscale app and sign in to the same tailnet.
2. Install the APK (`adb install app-debug.apk`, or copy it over and sideload it).
3. On first launch, enter the agent URL (`https://<nas-name>.<tailnet>.ts.net`) and the token, tap **Test connection**, then **Save**.

## Troubleshooting

- **Wake does nothing:** check that the `broadcast` address matches your LAN, and that the container uses `network_mode: host`. Watch for the packet on the target's LAN with `sudo tcpdump -i <nic> udp port 9`. Some NICs only wake from a soft-off (S5) if the machine was shut down cleanly with WoL armed.
- **Shown offline while it's up:** the agent probes `probe_port` (22 by default). Make sure sshd is listening and not firewalled from the NAS.
- **Shutdown fails with 502:** the error text from ssh is shown in the app. `Permission denied (publickey)` means the authorized_keys entry or its permissions are wrong.
