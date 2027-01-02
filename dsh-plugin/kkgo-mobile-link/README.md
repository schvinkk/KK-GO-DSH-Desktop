# KK Go Mobile Link — DSH Mobile Bridge Plugin

Turn **any DeepSeek Harness (DSH)** installation into a phone-connectable host. Install this plugin into DSH and users who only have **KK Go Mobile** can connect over the same Wi-Fi or a mesh VPN (Tailscale / ZeroTier) — **without installing KK Go Desktop**.

- Repository: `schvinkk/kkgo-dsh-mobile-link` (standalone)
- Version: `1.1.1`
- Supported DSH: `>=0.2.0-0` with **no upper bound**; verified on `0.2.2-rc.5` and `0.4.0-rc.2`
- Runtime dependencies: **none** (the MIT-licensed QR encoder is vendored under `lib/vendor/`)
- License: Schvinkk · ZFluentK Non-Commercial License 1.0

![The “手机连接” sidebar panel on DSH 0.4 (token and QR redacted)](docs/assets/panel-dsh-0.4.png)

## Install

From GitHub (recommended):

```bash
dsh plugin --profile web add github:schvinkk/kkgo-dsh-mobile-link#v1.1.1
dsh web
```

Or download `kkgo-dsh-mobile-link-1.1.1.tgz` from the [GitHub Release](https://github.com/schvinkk/kkgo-dsh-mobile-link/releases):

```bash
dsh plugin --profile web add /absolute/path/to/kkgo-dsh-mobile-link-1.1.1.tgz
dsh web
```

Use your actual profile name instead of `web` if you launch DSH with `dsh --profile <name>`. Remove it with:

```bash
dsh plugin --profile web remove kkgo-dsh-mobile-link
```

After installing and restarting DSH Web:

1. A **“手机连接” (Mobile Link)** entry appears in the sidebar workspace group.
2. Open it to see the running bridge, the tokenized connection URL and an offline-generated QR code.
3. In **KK Go Mobile**, switch to “连接电脑 (Connect to computer)”, scan the QR code or paste the URL, and connect.

## Cross-version compatibility

DSH's kernel and login plumbing evolve quickly, so this plugin declares **no upper version ceiling** (`engines.dsh: ">=0.2.0-0"`) and probes the live kernel for the capabilities it has:

| Capability | Preferred path | Automatic fallback |
| --- | --- | --- |
| Launch token | DSH 0.2.x `connection.authenticatedUrl()` | DSH 0.3+ public `webserver/entry-url` event; also passively observes emitted entries; then `remoteConnection.loginUrl()` |
| Web origin | `webServer.getOrigin()` | `webServer.origin` / `protocol + host + port` / `config.host + config.port` |
| Route registration | `connection.fetch.register()` (owner-only, 0.2.x–0.4.x) | If `connection` is missing or renamed, after 2.5s falls back to `webServer.register({ kind: 'exact', auth: 'required' })` (also probes the legacy `{ path, handler }` shape) |
| Hard dependencies | `webServer` only | `connection` is discovered dynamically; the plugin still activates if a future kernel drops the Connection service |
| Diagnostics | `GET /api/kkgo-mobile/status` returns `compat: { mode: 'adaptive', route, tokenSource }` | Clear diagnostic when every token source fails |

**Verified matrix**

| DSH version | Token source in practice | Route mode | Result |
| --- | --- | --- | --- |
| `0.2.2-rc.5` | `connection.authenticatedUrl` | `connection.fetch` | Phone-path E2E passed; headless Chromium sidebar panel rendered with 0 console errors |
| `0.4.0-rc.2` | `webserver/entry-url` | `connection.fetch` | Phone-path E2E passed; headless Chromium sidebar panel rendered with 0 console errors |

> If a future DSH removes every token interface above, the plugin reports an explicit diagnostic naming the tried APIs and the official `host-authentication-token` plugin; such a breaking change would need a follow-up plugin release.

## Features

| Feature | Description |
| --- | --- |
| Live status | Running / stopped / failed state, actual port, connected terminals, request count, target DSH port |
| Copy URL | Copies the full tokenized URL for the mobile app |
| QR code | Rendered locally as SVG by the DSH host plugin; no third-party QR service |
| Multiple interfaces | Lists every reachable LAN / mesh-VPN IPv4 address with interface label and recommendation |
| Start / stop | Stops listeners and frees the port immediately; preference persisted to `$DSH_HOME/kkgo-mobile-link.json` |
| Re-detect network | Re-binds all addresses after switching Wi-Fi, hotspot or turning on Tailscale |
| Restart bridge | Restarts listeners without changing settings |
| Custom port | `1024–65535`; automatically scans `18633–18652` when the preferred port is busy |
| Owner-only API | `/api/kkgo-mobile/*` routes exposed through the owner-authenticated connection router |

## How it works

```
KK Go Mobile ──HTTP/WebSocket──▶ LAN_IP:18633 ──▶ 127.0.0.1:<DSH web port>
                                   │
                        Host / Origin / Referer rewritten
                        Location / Set-Cookie rewritten
```

- HTTP reverse proxy and WebSocket upgrade proxy use Node built-ins; SSE and streaming responses work.
- Interfaces are bound by concrete address (never `0.0.0.0`); DSH's own token authentication still applies.
- The QR encoder is vendored from MIT-licensed `qrcode-generator` (see `THIRD_PARTY_NOTICES.md`).

## Configuration

`$DSH_HOME/kkgo-mobile-link.json` (default `~/.dsh/kkgo-mobile-link.json`):

```json
{
  "version": 1,
  "enabled": true,
  "port": 18633,
  "allowPublic": false
}
```

- `enabled`: start the bridge when the plugin loads; toggled by the panel's start/stop button.
- `port`: preferred port.
- `allowPublic`: defaults to `false` (only RFC1918 private and CGNAT `100.64/10` mesh-VPN addresses). Enable only if you really need to bind a public NIC.

Set `KKGO_MOBILE_LINK_CONFIG` to use a custom config file path.

## Troubleshooting

- **Phone cannot open the URL**: make sure both devices are on the same Wi-Fi; disable AP isolation / guest isolation; allow the port in the computer firewall when prompted.
- **Different networks**: install Tailscale or ZeroTier on both sides and pick the “组网 / 虚拟专网” address in the panel.
- **401 / 403**: DSH launch tokens rotate on restart; refresh/restart the bridge and scan again.
- **Port busy**: keep the default to auto-scan the next ports, or choose a port above 20000 and click Apply Port.
- **Multiple adapters**: prefer the entry marked “推荐” / “Wi-Fi 局域网”; virtual adapters such as `vEthernet` or `docker` are usually unreachable from a phone.

## Development

```bash
npm test          # 21 tests: compat layer, route fallback, interface classification, port scan, HTTP/WS proxy, QR, lifecycle, client syntax regression
npm run pack      # builds dist/kkgo-dsh-mobile-link-1.1.1.tgz
```

Real verification performed in this repository:

- `npm test`: 21/21 passed.
- Installed and ran with DSH `0.2.2-rc.5` and `0.4.0-rc.2`; the full phone path (token entry → cookie → DSH HTML through the bridge → plugin status API → QR SVG → anonymous guard) passed on both.
- Headless Chromium opened the bridge URL on both versions: the “手机连接” sidebar entry appeared, the panel and QR rendered, and the console had 0 errors.

## License

Plugin code follows the repository `LICENSE` (Schvinkk · ZFluentK Non-Commercial License 1.0). The vendored `qrcode-generator` is MIT-licensed; see `THIRD_PARTY_NOTICES.md`. Commercial use, resale or paid redistribution is prohibited; keep the repository and author attribution.
