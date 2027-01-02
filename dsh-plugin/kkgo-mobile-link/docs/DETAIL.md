# KK Go Mobile Link (DSH Plugin)

## What it does

`kkgo-dsh-mobile-link` is a DeepSeek Harness plugin that runs a phone access bridge inside any DSH installation. Users who only have **KK Go Mobile** can connect over the local network or a mesh VPN — no KK Go Desktop install and no public internet exposure required.

- Adds a “手机连接” (Mobile Link) workspace entry to the DSH sidebar;
- Shows a tokenized connection URL and an offline-generated QR code;
- Binds all reachable concrete LAN / Tailscale / ZeroTier IPv4 addresses;
- Supports start/stop, restart, network re-detection and custom ports, persisted under the DSH home directory.

## Install

Download the `kkgo-dsh-mobile-link-1.0.0.tgz` Release asset:

```bash
dsh plugin --profile web add /path/to/kkgo-dsh-mobile-link-1.0.0.tgz
dsh web
```

Open the sidebar entry and scan the QR code from KK Go Mobile's “连接电脑” page, or paste the URL.

## Security

- Binds concrete interface addresses by default, never `0.0.0.0`;
- Only private RFC1918 and CGNAT mesh-VPN ranges unless `allowPublic` is explicitly enabled in the config file;
- DSH token authentication stays in effect; management routes are owner-only;
- Stops immediately when DSH stops or the plugin is disabled.
