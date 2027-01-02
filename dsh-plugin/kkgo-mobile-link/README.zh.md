# KK Go Mobile Link — DSH 手机连接插件

把**任意一个 DeepSeek Harness（DSH）**直接变成「手机可连主机」：只要在 DSH 里装了这个插件，只安装 **KK Go 手机版** 的用户也能通过同一 Wi-Fi 或 Tailscale / ZeroTier 连接你的 DSH，**不需要安装 KK Go 桌面端**。

- 插件仓库位置：`dsh-plugin/kkgo-mobile-link/`（属于 `schvinkk/KK-GO-DSH-Desktop`）
- 当前版本：`1.0.0`
- 适用 DSH：`>=0.2.0-0 <0.3.0`（在 DSH `0.2.2-rc.5` 实测通过）
- 依赖：**零第三方运行时依赖**（二维码生成器已按 MIT 许可内置在 `lib/vendor/`）

## 它解决什么问题

以前手机版「连接电脑」只能连 **KK Go 桌面端**内置的访问桥；如果对方电脑上装的是原版 DSH / 别的 DSH 客户端，就没有可连的地址。安装本插件后：

- 桥接运行在**你自己的 DSH 进程里**，侧栏出现「手机连接」面板；
- 面板直接给出带本次 DSH 启动 token 的地址与二维码；
- 手机版扫码 / 粘贴地址即可打开你当前的 DSH 会话、工作区与插件；
- 同时监听本机所有可用的局域网 / 组网 IPv4 地址（Wi-Fi、有线、Tailscale / ZeroTier），换网络可一键重检；
- 支持自定义端口（默认 `18633`，冲突时自动顺延 `18633–18652`）；
- 只监听具体网卡地址，不绑定 `0.0.0.0`；访问仍需当前 DSH 的启动 token。

## 安装

先拿到 `kkgo-dsh-mobile-link-1.0.0.tgz`（可从 GitHub Release 下载，或在本目录执行 `npm run pack` 生成到仓库根目录 `dist/`），然后：

```bash
# 把 <路径> 换成实际 tgz 路径；web 可替换为你正在用的 profile（如 web / desktop 对应的 profile）
dsh plugin --profile web add /absolute/path/to/kkgo-dsh-mobile-link-1.0.0.tgz

# 重启 DSH Web
dsh web
```

安装成功后：

1. DSH 侧栏工作台分组出现 **「手机连接」**；
2. 点开后即可看到「桥接运行中」、带 token 的连接地址和二维码；
3. 手机打开 **KK Go 手机版** → 首页切换到「连接电脑」→ 点「扫一扫」扫描二维码（或复制地址粘贴）→「连接并进入 KK Go」。

卸载：

```bash
dsh plugin --profile web remove kkgo-dsh-mobile-link
```

> 不同 DSH 发行版的 profile 名称可能不同；如果你在用 `dsh --profile <name>` 启动，把命令里的 `web` 换成对应名称即可。

## 面板功能

| 功能 | 说明 |
| --- | --- |
| 运行状态 | 显示运行中 / 已停止 / 启动失败、实际端口、已连接终端数、累计请求数、目标 DSH 端口 |
| 一键复制地址 | 复制带当前 token 的完整地址，直接粘贴到手机版 |
| 二维码 | 由 DSH 本机离线生成 SVG，不经过第三方二维码服务；切换网卡自动换码 |
| 多网卡选择 | 列出所有可用地址（Wi-Fi 局域网 / 有线局域网 / 组网），标注网卡名与推荐项 |
| 停止 / 开启 | 停止后立即关闭监听并释放端口，配置持久化到 `$DSH_HOME/kkgo-mobile-link.json` |
| 重新检测网络 | Wi-Fi 切换、热点开启、Tailscale 上线后重新绑定全部地址 |
| 重启桥接 | 不改变配置，重启监听 |
| 自定义端口 | `1024–65535`，保存后自动切换；被占用时自动顺延 |
| 状态接口 | 仅限 DSH 本机 owner 身份访问的 `/api/kkgo-mobile/*` 路由 |

## 工作原理

```
KK Go 手机版 ──HTTP/WebSocket──▶ 本机网卡IP:18633 ──▶ 127.0.0.1:<DSH Web端口>
                                     │
                          Host / Origin / Referer 重写
                          Location / Set-Cookie 回写
```

- 使用 `ctx.webServer.getOrigin()` 与 `ctx.connection.authenticatedUrl()` 获取当前 DSH 的监听端口和进程级 launch token；
- 使用 `ctx.connection.fetch.register()` 注册 owner-only 的 `/api/kkgo-mobile/*` 路由（未登录或非 owner 返回 403）；
- 反向代理与 WebSocket 升级代理均为 Node 原生实现，支持 SSE / 长连接流式输出；
- 二维码模块来自内置的 MIT `qrcode-generator`（见 `THIRD_PARTY_NOTICES.md`）。

## 配置

首次运行自动生成 `$DSH_HOME/kkgo-mobile-link.json`（默认 `~/.dsh/kkgo-mobile-link.json`）：

```json
{
  "version": 1,
  "enabled": true,
  "port": 18633,
  "allowPublic": false
}
```

- `enabled`：是否随插件启用桥接（面板里的停止/开启会写回这里）；
- `port`：首选端口；
- `allowPublic`：默认 `false`，只监听 RFC1918 私网与 CGNAT `100.64/10`（Tailscale / ZeroTier）；只有你需要监听公网网卡时才手动改为 `true`（不建议，除非你清楚风险并有防火墙策略）。

环境变量（测试/高级用法）：`DSH_HOME` 决定配置与数据目录；`KKGO_MOBILE_LINK_CONFIG` 可指定独立配置文件路径；`KKGO_MOBILE_LINK_PORT` 未单独实现，端口请在面板或配置文件修改。

## 常见问题

- **手机打不开地址**：确认手机和电脑在同一 Wi-Fi；路由器若开启了「AP 隔离 / 访客隔离」会互相不可见；Windows 首次监听可能弹出防火墙提示，请放行专用网络。
- **不在同一网络**：两边都装 Tailscale / ZeroTier，面板会多出「组网 / 虚拟专网」地址，选它生成二维码即可。
- **提示 401 / 403**：token 随 DSH 重启会变，点一下「刷新状态」或「重启桥接」后重新复制/扫码。
- **端口被占用**：保留默认即可自动顺延，或改成 20000 以上端口再点「应用端口」。
- **多网卡分不清**：优先选标有「推荐」或「Wi-Fi 局域网」的那条；`vEthernet` / `docker` 之类虚拟网卡通常不能从手机访问。
- **DSH 更新后插件不兼容**：本插件按 DSH `0.2.x` 的 Cordis 插件与 Connection Fetch API 编写；升级到不兼容主版本时请检查 Release 更新。

## 开发与测试

```bash
cd dsh-plugin/kkgo-mobile-link
npm test          # 7 项测试：网卡分类、端口顺延、HTTP/WebSocket 代理、QR、以及服务生命周期（含在途请求时切换端口）
npm run pack      # 生成 dist/kkgo-dsh-mobile-link-1.0.0.tgz
```

端到端验证脚本在仓库根目录 `scripts/verify_dsh_mobile_link.mjs`，走手机实际路径（token 入口 → Cookie → 经桥接加载 DSH 首页 → 插件状态接口 → 二维码 SVG → 匿名访问拦截）：

```bash
# 方式 A：验证已装插件并启动的 DSH Web
node scripts/verify_dsh_mobile_link.mjs --url "http://127.0.0.1:39082/?token=<启动日志里的token>"

# 方式 B：由脚本自行拉起 DSH Web（Node 24+，冷启动约 1–3 分钟）
node scripts/verify_dsh_mobile_link.mjs --dsh-bin <dsh/lib/bin.js 路径> --dsh-home <DSH_HOME> --port 39082
```

已在 DSH 0.2.2-rc.5 真实环境完成端到端验证：桥接首页返回 200（41,514 B HTML）、插件状态接口返回运行中、二维码 SVG 有效、匿名访问返回 401；无头 Chromium 经桥接打开 DSH 后侧栏出现「手机连接」，面板正常显示地址、二维码、请求/终端计数，控制台无报错。

## 许可证

本插件代码沿用仓库 `LICENSE`（Schvinkk · ZFluentK 非商业使用许可 1.0）；内置 `qrcode-generator` 为 MIT 许可，详见 `THIRD_PARTY_NOTICES.md`。禁止商用、转售或收费分发；转载请注明仓库与作者。
