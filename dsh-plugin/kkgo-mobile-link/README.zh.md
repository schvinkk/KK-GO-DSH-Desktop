# KK Go Mobile Link — DeepSeek Harness 手机连接插件

把**任意一个 DeepSeek Harness（DSH）**直接变成「手机可连主机」：只要在 DSH 里装了这个插件，只安装 **KK Go 手机版** 的用户也能通过同一 Wi-Fi 或 Tailscale / ZeroTier 连接你的 DSH，**不需要安装 KK Go 桌面端**。

- 独立仓库：`schvinkk/kkgo-dsh-mobile-link`
- 当前版本：`1.1.1`
- 适用 DSH：`>=0.2.0-0`（**无上限**，已真实验证 `0.2.2-rc.5` 与 `0.4.0-rc.2`）
- 运行时依赖：**零第三方依赖**（二维码生成器按 MIT 许可内置在 `lib/vendor/`）
- 许可证：Schvinkk · ZFluentK 非商业使用许可 1.0（禁止商用、转售、收费分发）

![DSH 0.4 侧栏「手机连接」面板（截图中的 token 与二维码已脱敏）](docs/assets/panel-dsh-0.4.png)

## 它解决什么问题

以前手机版「连接电脑」只能连 KK Go 桌面端内置的访问桥；如果对方电脑装的是原版 DSH 或其他 DSH 客户端，就没有可连的地址。安装本插件后：

- 桥接运行在**你自己的 DSH 进程里**，侧栏工作台分组出现「手机连接」面板；
- 面板直接给出带本次 DSH 启动 token 的地址与离线二维码；
- 手机版扫码 / 粘贴地址即可打开你当前的 DSH 会话、工作区与插件；
- 同时监听本机所有可用的局域网 / 组网 IPv4 地址（Wi-Fi、有线、Tailscale / ZeroTier），换网络可一键重检；
- 支持自定义端口（默认 `18633`，冲突时自动顺延 `18633–18652`）；
- 只监听具体网卡地址，不绑定 `0.0.0.0`；访问仍需当前 DSH 的启动 token。

## 安装

### 方式一：直接从 GitHub 安装（推荐）

```bash
dsh plugin --profile web add github:schvinkk/kkgo-dsh-mobile-link#v1.1.1
dsh web
```

### 方式二：下载 Release 离线包

从 [GitHub Release](https://github.com/schvinkk/kkgo-dsh-mobile-link/releases) 下载 `kkgo-dsh-mobile-link-1.1.1.tgz`：

```bash
dsh plugin --profile web add /absolute/path/to/kkgo-dsh-mobile-link-1.1.1.tgz
dsh web
```

`web` 可替换为你实际使用的 profile 名称。卸载：

```bash
dsh plugin --profile web remove kkgo-dsh-mobile-link
```

安装并重启 DSH Web 后：

1. DSH 侧栏工作台分组出现 **「手机连接」**；
2. 点开后即可看到「桥接运行中」、带 token 的连接地址和二维码；
3. 手机打开 **KK Go 手机版** → 首页切到「连接电脑」→ 扫一扫扫描二维码（或复制地址粘贴）→「连接并进入 KK Go」。

## 跨版本兼容设计（为什么 DSH 升级后仍然可用）

DSH 的内核与登录机制一直在演进，本插件**不把版本上限写死**（`engines.dsh` 只有下界 `>=0.2.0-0`，没有 `<0.x` 上限），并在运行时探测当前内核真正具备的接口：

| 能力 | 优先路径 | 自动回退 |
| --- | --- | --- |
| 访问 token | DSH 0.2.x：`connection.authenticatedUrl()` | DSH 0.3+：通过公开事件 `webserver/entry-url` 取签名地址；同时被动监听真实入口事件缓存；再回退 `remoteConnection.loginUrl()` |
| 当前 Web 源站 | `webServer.getOrigin()` | `webServer.origin` / `protocol + host + port` / `config.host + config.port` |
| 路由注册 | `connection.fetch.register()`（0.2.x–0.4.x owner-only） | `connection` 服务缺失或接口改名时，2.5 秒后自动改用 `webServer.register({ kind:'exact', auth:'required' })`（含旧版 `{path,handler}` 形状探测） |
| 服务依赖 | 只硬依赖 `webServer` | `connection` 改为动态发现；即使未来内核移除 Connection 服务，插件仍能激活并工作 |
| 状态诊断 | `GET /api/kkgo-mobile/status` 返回 `compat: { mode:'adaptive', route, tokenSource }` | 所有 token 来源都失败时给出明确诊断，而不是空转 |

**已真实验证的版本矩阵**

| DSH 版本 | 实际 token 来源 | 实际路由模式 | 结果 |
| --- | --- | --- | --- |
| `0.2.2-rc.5` | `connection.authenticatedUrl` | `connection.fetch` | 手机路径 E2E 通过；无头 Chromium 侧栏面板正常、0 控制台错误 |
| `0.4.0-rc.2` | `webserver/entry-url` | `connection.fetch` | 手机路径 E2E 通过；无头 Chromium 侧栏面板正常、0 控制台错误 |

> 说明：如果未来 DSH 彻底移除上述全部 token 接口，插件会给出明确错误提示，提示检查官方 `host-authentication-token` 插件；这类极端破坏性变更需要在插件仓库跟进发布。

## 面板功能

| 功能 | 说明 |
| --- | --- |
| 运行状态 | 运行中 / 已停止 / 启动失败、实际端口、已连接终端数、累计请求数、目标 DSH 端口 |
| 一键复制地址 | 复制带当前 token 的完整地址 |
| 二维码 | 由 DSH 本机离线生成 SVG，不经过第三方服务；切换网卡自动换码 |
| 多网卡选择 | 列出 Wi-Fi / 有线局域网 / 组网地址，标注网卡名与推荐项 |
| 停止 / 开启 | 立即关闭监听并释放端口，配置持久化到 `$DSH_HOME/kkgo-mobile-link.json` |
| 重新检测网络 | Wi-Fi 切换、热点开启、Tailscale 上线后重新绑定全部地址 |
| 重启桥接 | 不改变配置，重启监听 |
| 自定义端口 | `1024–65535`，被占用时自动顺延 |
| 状态接口 | 仅限 DSH owner 身份访问的 `/api/kkgo-mobile/*` 路由 |

## 工作原理

```
KK Go 手机版 ──HTTP/WebSocket──▶ 本机网卡IP:18633 ──▶ 127.0.0.1:<DSH Web端口>
                                     │
                          Host / Origin / Referer 重写
                          Location / Set-Cookie 回写
```

- 反向代理与 WebSocket 升级代理均为 Node 原生实现，支持 SSE / 长连接流式输出；
- 二维码模块来自内置的 MIT `qrcode-generator`（见 `THIRD_PARTY_NOTICES.md`）；
- Host / Origin 重写保证请求命中 DSH 的本地信任边界，手机侧只看到网卡地址。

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

- `enabled`：是否随插件启用桥接（面板里的停止/开启会写回）；
- `port`：首选端口；
- `allowPublic`：默认 `false`，只监听 RFC1918 私网与 CGNAT `100.64/10`（Tailscale / ZeroTier）；仅在确有需要时手动改为 `true`。

`KKGO_MOBILE_LINK_CONFIG` 可指定独立配置文件路径；`DSH_HOME` 决定默认配置目录。

## 常见问题

- **手机打不开地址**：确认手机和电脑在同一 Wi-Fi；路由器若开启「AP 隔离 / 访客隔离」会互相不可见；Windows 首次监听可能弹出防火墙提示，请放行专用网络。
- **不在同一网络**：两边都装 Tailscale / ZeroTier，面板会多出「组网 / 虚拟专网」地址，选它生成二维码。
- **提示 401 / 403**：token 随 DSH 重启会变，点一下「刷新状态」或「重启桥接」后重新复制/扫码。
- **端口被占用**：保留默认即可自动顺延，或改成 20000 以上端口再点「应用端口」。
- **多个网卡分不清**：优先选标有「推荐」或「Wi-Fi 局域网」的条目；`vEthernet` / `docker` 之类虚拟网卡通常不能从手机访问。
- **DSH 升级后**：先看面板状态是否正常；若异常，打开 `GET /api/kkgo-mobile/status` 查看 `compat.tokenSource` 与 `lastError`，并到插件仓库反馈。

## 开发与测试

```bash
npm test          # 21 项测试：兼容层、路由回退、网卡分类、端口顺延、HTTP/WS 代理、QR、服务生命周期、客户端语法回归
npm run pack      # 生成 dist/kkgo-dsh-mobile-link-1.1.1.tgz
```

本仓库已完成的真实验证：

- `npm test`：21/21 通过；
- DSH `0.2.2-rc.5` 与 `0.4.0-rc.2` 安装插件后启动 `dsh web`，走手机真实路径（token 入口 → Cookie → 经桥接加载首页 → 插件状态 → 二维码 SVG → 匿名访问拦截）全部通过；
- 两个版本均用无头 Chromium 打开桥接地址，侧栏出现「手机连接」，点击后面板、二维码正常渲染，控制台 0 错误。

## 许可证

本插件代码沿用仓库 `LICENSE`（Schvinkk · ZFluentK 非商业使用许可 1.0）；内置 `qrcode-generator` 为 MIT 许可，详见 `THIRD_PARTY_NOTICES.md`。禁止商用、转售或收费分发；转载请注明仓库与作者。
