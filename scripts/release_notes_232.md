# KK Go 手机版 v2.3.2（versionCode 9）

> 针对真机首次启动本机离线引擎失败日志的定向修复。

## 真机日志定位到的根因

- `spill-local`：`ENOENT: no such file or directory, mkdtemp '/tmp/dsh-spill-XXXXXX'`
  —— 精简后的离线 rootfs 缺少空目录 `/tmp`，DSH 插件启动写缓存/临时文件时直接失败。
- `tools` / `mcp-resources` / `session-checkpoint-policy` 等核心插件：
  `Cannot find package 'dsha-destructive-policy' imported from .../@deepseek-ai/dsh-tools/lib/index.js`
  —— 离线 DSH 运行时（0.2.2-rc.1）里的 dsh-tools / dsh-tool-bash / dsh-tool-fs / dsh-tool-str-replace-editor
  带有 DSHA 注入的 `dsha-destructive-policy` 导入，但运行时包没有携带该模块，导致核心插件全部加载失败、DSH 无法启动。
- 内置插件注册：`builtin-plugins.json` 之前列了 4 个未随 APK 携带的 DSHA 插件实体，注册脚本会报实体缺失并跳过创建 web profile。

## 2.3.2 修复内容

1. **补齐 `dsha-destructive-policy` 兼容模块**：解压运行时后在 DSH 的 `node_modules` 中写入纯 JS 兼容模块，提供 dsh-tools / 工具插件需要的全部导出（attachPolicy、captureExecution、prepareOperation、verifyGlobalConsent、verifyDispatch、preparedEnvironment、verifyBashRequest、guardIntent）。工具审批与沙箱仍由 DSH 自有流程处理；已在本机用 Node 22 实测 `dsh-tools`、`dsh-tools/pipeline`、`dsh-spill-local`、`dsh-session-checkpoint-policy`、`dsh-mcp-resources`、`dsh-tool-bash`、`dsh-tool-fs`、`dsh-tool-str-replace-editor` 全部可正常 import。
2. **补齐 `/tmp`、`/var/tmp`、`/run`**：每次启动前自动创建并放开读写执行权限，`mkdtemp('/tmp/dsh-spill-XXXXXX')` 不再 ENOENT。
3. **内置插件注册修正**：`builtin-plugins.json` 只保留官方核心 bundle（`@deepseek-ai/dsh-base`、`@deepseek-ai/dsh-web-app`）；`register-builtin-plugins.py` 在无额外插件时也会自动创建/校准 `web profile`，返回 0（已在假 root 环境实测生成正确的 profile manifest）。
4. **引擎标记升级为 `.kkgo-engine-v4`**：覆盖安装 2.3.1 后首次启动会一次性重新解压安装运行时，并写入兼容模块，避免旧 rootfs 残留导致修复不生效。
5. 保留：staging 原子安装、KkDialog 弹窗、检查更新三通道 + SHA-256 校验 + 覆盖安装。
6. 修复「检查更新」同一 Release 存在多个手机版 APK 时误选旧版本的问题：GitHub API 与发布页回退通道均改为选择版本号最高的 APK 及其对应的 `.sha256`。

## 校验值

- 安装包：`KKGo-Mobile-2.3.2.apk`
- 大小：447,076,583 字节
- SHA-256：`13e39582505e65431f357412f3ca63521ebd6e11f1b781c5603722910e9b2662`

> 说明：APK 已完成编译、v3 签名、aapt2/zip 内容校验（含 2.3.2 版本号、`dsha-destructive-policy` 与 `.kkgo-engine-v4` 字符串、内置插件清单）；当前环境 adb 无法连接真机，首次真机启动流程仍需安装后确认。
