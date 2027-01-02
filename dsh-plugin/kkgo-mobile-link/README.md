# KK Go Mobile Link — DSH Mobile Bridge Plugin

Turn **any DeepSeek Harness (DSH)** installation into a phone-connectable host. Install this plugin into DSH and users who only have **KK Go Mobile** can connect over the same Wi-Fi or a mesh VPN (Tailscale / ZeroTier) — **without installing KK Go Desktop**.

- Repository path: `dsh-plugin/kkgo-mobile-link/` (inside `schvinkk/KK-GO-DSH-Desktop`)
- Version: `1.0.0`
- Supported DSH: `>=0.2.0-0 <0.3.0` (verified on DSH `0.2.2-rc.5`)
- Runtime dependencies: **none** (the MIT-licensed QR encoder is vendored under `lib/vendor/`)

## Install

Download `kkgo-dsh-mobile-link-1.0.0.tgz` from the GitHub Release (or run `npm run pack` in this folder), then:

```bash
dsh plugin --profile web add /absolute/path/to/kkgo-dsh-mobile-link-1.0.0.tgz
dsh web
```

After installing and restarting DSH Web:

1. A new **“手机连接” (Mobile Link)** entry appears in the sidebar workspace group.
2. Open it to see the running bridge, the tokenized connection URL and an offline-generated QR code.
3. In **KK Go Mobile**, switch to “连接电脑 (Connect to computer)”, scan the QR code or paste the URL, and tap connect.

Remove it with:

```bash
dsh plugin --profile web remove kkgo-dsh-mobile-link
```

Use your actual profile name instead of `web` if you launch DSH with `dsh --profile <name>`.

## Features

| Feature | Description |
| --- | --- |
| Live status | Running / stopped / failed state, actual port, connected WebSocket terminals, request count, target DSH port |
| Copy URL | Copies the full tokenized URL for the mobile app |
| QR code | Rendered locally as SVG by the DSH host plugin; no third-party QR service |
| Multiple interfaces | Lists every reachable LAN / mesh-VPN IPv4 address with interface label and recommendation |
| Start / stop | Stops listeners and frees the port immediately; preference persisted to `$DSH_HOME/kkgo-mobile-link.json` |
| Re-detect network | Re-binds all addresses after switching Wi-Fi, hotspot or turning on Tailscale |
| Restart bridge | Restarts listeners without changing settings |
| Custom port | `1024–65535`; automatically scans `18633–18652` when the preferred port is busy |
| Owner-only API | `/api/kkgo-mobile/*` routes registered through `ctx.connection.fetch` |

## How it works

```
KK Go Mobile ──HTTP/WebSocket──▶ LAN_IP:18633 ──▶ 127.0.0.1:<DSH web port>
                                   │
                        Host / Origin / Referer rewritten
                        Location / Set-Cookie rewritten
```

- Reads the current DSH web origin via `ctx.webServer.getOrigin()` and the process launch token via `ctx.connection.authenticatedUrl()`.
- Registers owner-only exact routes via `ctx.connection.fetch.register()`.
- Implements both the HTTP reverse proxy and WebSocket upgrade proxy with Node built-ins, so SSE and streaming responses work.
- Binds concrete interface addresses (never `0.0.0.0`); DSH's own token authentication still applies.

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
cd dsh-plugin/kkgo-mobile-link
npm test          # 7 tests: interface classification, port scan, HTTP/WS proxy, QR, service lifecycle
npm run pack      # builds dist/kkgo-dsh-mobile-link-1.0.0.tgz
```

End-to-end verification lives at the repository root:

```bash
node scripts/verify_dsh_mobile_link.mjs --url "http://127.0.0.1:39082/?token=<token>"
# or let the script spawn DSH web itself:
node scripts/verify_dsh_mobile_link.mjs --dsh-bin <path/to/dsh/lib/bin.js> --dsh-home <DSH_HOME> --port 39082
```

It follows the real phone path: tokenized bridge entry → auth cookie → DSH HTML through the bridge → plugin status API → QR SVG → anonymous-access guard. Verified on DSH 0.2.2-rc.5 (HTTP 200, QR SVG, 401 anonymous, sidebar panel rendered in headless Chromium with zero console errors).

## License

Plugin code follows the repository `LICENSE` (Schvinkk · ZFluentK Non-Commercial License 1.0). The vendored `qrcode-generator` is MIT-licensed; see `THIRD_PARTY_NOTICES.md`. Commercial use, resale or paid redistribution is prohibited; keep the repository and author attribution.
