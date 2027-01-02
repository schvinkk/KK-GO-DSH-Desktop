# KK Go Mobile Link (DSH Plugin)

## What it does

`kkgo-dsh-mobile-link` is a DeepSeek Harness plugin that runs a phone access bridge inside any DSH installation. Users who only have **KK Go Mobile** can connect over the local network or a mesh VPN — no KK Go Desktop install and no public internet exposure required.

- Adds a “手机连接” (Mobile Link) workspace entry to the DSH sidebar;
- Shows a tokenized connection URL and an offline-generated QR code;
- Binds all reachable concrete LAN / Tailscale / ZeroTier IPv4 addresses;
- Supports start/stop, restart, network re-detection and custom ports, persisted under the DSH home directory.

## Install

Install from the standalone repository `schvinkk/kkgo-dsh-mobile-link`:

```bash
# directly from GitHub (recommended)
dsh plugin --profile web add github:schvinkk/kkgo-dsh-mobile-link#v1.1.1
# or download the kkgo-dsh-mobile-link-1.1.1.tgz Release asset and install locally
dsh plugin --profile web add /path/to/kkgo-dsh-mobile-link-1.1.1.tgz
dsh web
```

Open the sidebar entry and scan the QR code from KK Go Mobile's “连接电脑” page, or paste the URL.

## Cross-version compatibility

`engines.dsh` declares only a lower bound (`>=0.2.0-0`) with no upper ceiling. At runtime the plugin probes, in order:

- token: `connection.authenticatedUrl()` (0.2.x) → `webserver/entry-url` event (0.3+) → `remoteConnection.loginUrl()`;
- routes: `connection.fetch.register()` (0.2.x–0.4.x) → `webServer.register()` fallback;
- web origin: `webServer.getOrigin()` → `webServer.origin` → `protocol + host + port`.

Verified end-to-end with the sidebar panel on DSH `0.2.2-rc.5` (token source `connection.authenticatedUrl`) and `0.4.0-rc.2` (token source `webserver/entry-url`). The status API exposes the active source in `compat.tokenSource`.

## Security

- Binds concrete interface addresses by default, never `0.0.0.0`;
- Only private RFC1918 and CGNAT mesh-VPN ranges unless `allowPublic` is explicitly enabled in the config file;
- DSH token authentication stays in effect; management routes are owner-only;
- Stops immediately when DSH stops or the plugin is disabled.
