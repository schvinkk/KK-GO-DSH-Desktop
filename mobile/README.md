# KK Go 手机版（原生 Android APK v2.4.0）

> 不是 PWA，不是网页书签，也不是只能远程连电脑的壳。APK 直接内置 Ubuntu 24.04 arm64 + Node.js 24 + DeepSeek Harness 0.2.2 + proot 运行时，安装后在手机本地就能跑完整 DSH 引擎；同时保留「连接电脑」局域网/组网模式。

## v2.4.0：界面与原生功能重做

- **浅色 HyperOS 风格原生界面**：与电脑版 3.14 一致，`#F4F6FA` 浅灰底 + 白色圆角卡片 + `#3482FF` 冰川蓝主色；全部使用 Canvas 绘制的线性图标，不再使用 emoji、深色霓虹或营销式长文案。
- **四 Tab 底部导航**：对话 / 引擎 / 文件 / 设置。首页为本机启动卡片 + 2×2 快捷入口（引擎中心、文件管理、引擎日志、后台保活）；对话页输入时自动收起底栏。
- **引擎中心**：运行状态、端口与进度、内核/Node/Python/pnpm 版本、DSH 兼容与运行环境信息，提供重启引擎、查看日志、运行时自检、清理临时文件、轻量自修复；另含存储占用、可用空间、文件访问授权与后台保活入口。
- **原生文件管理**：工作区、文档、手机存储、下载四个根目录；路径导航、目录优先排序、新建文件夹、文件详情、文本预览（≤64KB）、复制路径、导出到系统下载目录（MediaStore Downloads/KKGo）。未授权「所有文件访问」时自动使用应用专属外置目录。
- **设置与更新**：本机/连接电脑两种模式卡片、KK Go 浅色主题开关（可随时刷新网页界面）、软件更新（检查 / 下载 / SHA-256 校验 / 系统安装器）、权限与存储、后台保活、关于与诊断信息复制。
- **DSH 网页浅色主题 + 手机窄屏适配 + KK Go 品牌**：WebView 加载页面时注入桌面端同款浅色主题与手机窄屏覆盖样式（全宽白底对话区、白底圆角抽屉、44dp 触摸目标），并把首页图标/标题/侧栏品牌替换为 KK Go（图标使用应用图标转 data URL，不联网、不改 DSH 逻辑）。可在设置中关闭。
- **版本**：versionName `2.4.0` / versionCode `10`。

## 两种运行模式

### 本机运行（默认，不依赖电脑 / 局域网）

1. 安装 `dist/KKGo-Mobile-2.4.0.apk`（Android 10+，arm64-v8a，已签名；首次安装需允许「安装未知应用」）；
2. 首次运行请预留 3 GB 以上可用空间，点「启动本机 KK Go」后 App 会把内置运行时解压到应用私有目录（约 1.5–2 GB，需几分钟，保持前台）；
3. 启动 DSH 前会按 DSHA 的启动契约自动执行 `register-builtin-plugins.py`，把官方核心 bundle（dsh-base / dsh-web-app）与内置插件注册进 web profile（日志 `/root/.dsh/kkgo-register.log`），避免首次启动缺插件白屏；
4. 点「授予文件访问权限」开启「所有文件访问」后重启本机引擎，即可把 `/storage/emulated/0` 挂载进引擎读写手机文件；未授权时挂载应用专属外置目录（文件管理器可见）；
5. 出问题可到「引擎」页查看日志、做运行时自检或轻量自修复（不会清除工作区与会话）；
6. 网络切换（Wi-Fi ↔ 5G）时自动重写 guest `/etc/resolv.conf`（IPv4 优先、过滤 link-local、原子替换）；
7. 启动前清理过期 proot 临时目录与上次残留 node 进程；停止时先结束 guest node 再收尾 proot，避免孤儿进程占端口；
8. 写入 `/root/.dsh/AGENTS.md` 运行环境说明（proot 下直接选 `danger-full-access`，不要用会失败的 `workspace-write` 沙箱；默认工作目录 `/root/workspace`；手机存储 `/sdcard` 与快捷方式 `/root/手机存储`），用户删掉首行标记后不再覆盖；
9. 默认配置 `/root/.npmrc` 与 npm/pnpm 环境变量走国内镜像 `registry.npmmirror.com`，`NODE_OPTIONS=--dns-result-order=ipv4first`；
10. 首次解压前检查剩余空间（至少 2 GB）；解压异常直接中止并在下次清空重来；`allowBackup=false` 防止包含会话凭据的 rootfs 被系统备份；启动 240 秒无访问地址会明确报超时而不是无限转圈。
11. 前台保活服务 + 启动期 WakeLock + 启动期屏幕常亮：解压/启动不怕熄屏休眠，切到后台/划掉任务后本机 DSH 继续运行，通知栏可查看状态并一键停止引擎；设置里提供「后台保活」引导关闭电池限制。

### 连接电脑（局域网 / Tailscale / ZeroTier）

1. 电脑端托盘右键 →「手机访问（连接 KK Go 手机版）…」→ 复制 `http://<电脑局域网IP>:18633/?token=…`；
2. 手机 App 首页切到「连接电脑」→ 粘贴地址 → 连接并进入。首页与设置页均提供远程地址粘贴与连接入口。

## 检查更新

- **入口**：首页右上角版本胶囊 / 设置页「软件更新」卡片（检查更新 / 下载并安装）；启动 1.5 秒后静默检查一次（同一版本只提示一次）；进入 DSH 界面后顶栏出现「新版本 vX」角标。
- **检查通道**（自动按顺序回退）：GitHub Releases API → 国内 CDN 更新清单 `update.json`（`cdn.jsdelivr.net` / `gcore.jsdelivr.net`）→ `releases.atom` + 资产页。手机版版本号从 APK 资产名 `KKGo-Mobile-<version>.apk` 解析，同一 Release 存在多个 APK 时自动取版本号最大的。
- **下载与校验**：系统 `DownloadManager` 下载（通知栏进度、可切后台），GitHub 直连失败自动切换 `gh-proxy.com` / `ghproxy.net` 镜像；下载完成计算 SHA-256 并与发布校验值比对，通过后调起系统安装器覆盖安装；未授权「安装未知应用」会先引导授权。
- **断点/后台恢复**：下载任务与校验信息保存在 SharedPreferences，App 被切后台或重建后回到前台会自动恢复进度或直接拉起已校验的安装包。

## 目录结构

- `android/app/src/main/java/com/schvinkk/kkgo/mobile/MainActivity.java`：原生壳（四 Tab、首页/引擎中心/文件管理/设置、更新中心、WebView 桥接与主题注入）
- `KkUi.java`：浅色设计系统与通用控件（卡片、按钮、分段、信息行、图标按钮等）
- `KkDialog.java`：统一自绘对话框（提示、确认、输入、日志查看、动作面板）
- `KkIconView.java`：31 种 Canvas 线性图标，不依赖第三方图标库与 emoji
- `LocalEngine.java`：本机引擎管理（存储预检、首次解压、proot 启动、网络切换 DNS 刷新、AGENTS.md/npm 镜像初始化、token URL 捕获、日志轮转/超时/重启、运行时自检、临时文件清理、轻量修复）
- `LocalEngineService.java`：本机引擎前台保活服务（WakeLock、低优先级通知、通知栏停止引擎）
- `AppUpdateManager.java`：检查更新（GitHub API → 国内 CDN update.json → releases.atom 回退）、版本比较、镜像地址、SHA-256 校验
- `ApkProvider.java`：更新 APK 专用只读 ContentProvider（供系统安装器安全读取已校验安装包）
- `TarGzExtractor.java`：纯 Java 流式 tar.gz 解包器
- `android/app/src/main/assets/kkgo-mobile-theme.css`：DSH 网页主题（桌面端同款浅色主题 + 手机窄屏适配 + KK Go 品牌样式）
- `android/app/src/main/assets/` 其余文件：`offline-rootfs.bin`、`dsh-runtime.bin`、`glibc-python.tar.gz`、`python-support.bin`、`pnpm-runtime.bin`、`ca-certificates.crt`、`register-builtin-plugins.py`、`builtin-plugins.json`
- `android/app/src/main/jniLibs/arm64-v8a/`：`libproot.so`、`libprootloader.so`、`libprootloader32.so`、`libtalloc.so`、`libandroidshmem.so`
- `build-apk.ps1`：aapt2 + javac + d8 + zipalign + apksigner 打包脚本（保持 UTF-8 BOM）

## 构建

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File D:\kkgo-src\mobile\build-apk.ps1 -Version 2.4.0 -VersionCode 10
```

产物输出到 `dist/KKGo-Mobile-2.4.0.apk` 与 `.sha256`。

## 运行时素材来源与许可

- Ubuntu 24.04 arm64 离线 rootfs、Node.js 24、DSH 0.2.2 运行时包与 proot 原生库来自 MIT 许可的开源项目 **DSHA**（Copyright (c) 2026 qiannianhuanxiang）的离线构建输入资产；proot 来自 Termux（MIT）。本仓库复用其公开运行时资产，并采用其 MIT 许可的 `register-builtin-plugins.py` 启动脚本（精简了 `builtin-plugins.json` 为本项目实际内置的插件名单），在 KK Go 自研启动器中集成，不包含其 Java 源码。
