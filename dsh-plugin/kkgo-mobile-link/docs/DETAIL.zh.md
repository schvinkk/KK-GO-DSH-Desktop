# KK Go 手机连接（DSH 插件）

## 这是什么

`kkgo-dsh-mobile-link` 是安装在任意 DeepSeek Harness 里的插件，为只装了 **KK Go 手机版** 的用户提供「手机访问桥」——不用安装 KK Go 电脑桌面端，也不用把 DSH 暴露到公网。

- 侧栏新增「手机连接」工作台入口，主区打开管理面板；
- 面板展示带当前 DSH 启动 token 的连接地址和由本机生成的二维码；
- 可同时监听 Wi-Fi、有线、Tailscale / ZeroTier 等多个具体网卡地址；
- 支持启停、重启、重新检测网络、自定义端口，配置持久化到 DSH 数据目录。

## 安装

从独立仓库 `schvinkk/kkgo-dsh-mobile-link` 安装：

```bash
# 直接从 GitHub（推荐）
dsh plugin --profile web add github:schvinkk/kkgo-dsh-mobile-link#v1.1.1
# 或下载 Release 资产 kkgo-dsh-mobile-link-1.1.1.tgz 后本地安装
dsh plugin --profile web add /path/to/kkgo-dsh-mobile-link-1.1.1.tgz
dsh web
```

重启后侧栏出现「手机连接」。手机版在「连接电脑」里点「扫一扫」扫描二维码或粘贴地址即可。

## 安全边界

- 只绑定具体网卡地址，默认绝不绑定 `0.0.0.0`；
- 只监听私网与 CGNAT 组网地址（除非在配置文件显式开启 `allowPublic`）；
- DSH 进程级 token 鉴权保持不变，管理接口仅限本机 owner 访问；
- 关闭 DSH 或停用插件后桥接立即停止，不常驻后台服务。

## 跨版本兼容

`engines.dsh` 只设下界 `>=0.2.0-0`，不设上限。运行时依次自动探测：

- token：`connection.authenticatedUrl()`（0.2.x）→ `webserver/entry-url` 事件（0.3+）→ `remoteConnection.loginUrl()`；
- 路由：`connection.fetch.register()`（0.2.x–0.4.x）→ `webServer.register()` 回退；
- Web 源站：`webServer.getOrigin()` → `webServer.origin` → `protocol + host + port`。

已在 DSH `0.2.2-rc.5`（token 来源 `connection.authenticatedUrl`）与 `0.4.0-rc.2`（token 来源 `webserver/entry-url`）完成真实端到端与侧栏面板验证。状态接口的 `compat.tokenSource` 会标明当前实际生效的来源。

## 源码与测试

源码即独立仓库 `schvinkk/kkgo-dsh-mobile-link` 根目录，包含 21 项单元测试（`npm test`）、真实 DSH 端到端验证脚本和打包脚本。
