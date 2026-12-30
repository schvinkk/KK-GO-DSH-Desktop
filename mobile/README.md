# KK Go 手机版（原生 Android APK v2.3.0）

> 不是 PWA，不是网页书签，也不是只能远程连电脑的壳。
> APK 直接内置 Ubuntu 24.04 arm64 + Node.js 24 + DeepSeek Harness 0.2.2 + proot 运行时，安装后在手机本地就能跑完整 DSH 引擎；同时保留「连接电脑」局域网/组网模式。

## 两种运行模式

### 📱 本机运行（默认，不依赖电脑 / 局域网）

1. 安装 `dist/KKGo-Mobile-2.3.0.apk`（Android 10+，arm64-v8a，已签名；首次安装需允许「安装未知应用」）；
2. 首次运行请预留 3 GB 以上可用空间，点「启动本机 KK Go」后 App 会把内置运行时解压到应用私有目录（约 1.5–2 GB，需几分钟，保持前台）；
3. 启动 DSH 前会按 DSHA 的启动契约自动执行 `register-builtin-plugins.py`，把官方核心 bundle（dsh-base / dsh-web-app）与内置插件注册进 web profile（日志 `/root/.dsh/kkgo-register.log`），避免首次启动缺插件白屏；
4. 点「授予文件访问权限」开启「所有文件访问」后重启本机引擎，即可把 `/storage/emulated/0` 挂载进引擎读写手机文件；未授权时挂载应用专属外置目录（文件管理器可见）；
5. 出问题可点「查看引擎日志」（`files/linux/engine.log`，超过 2 MB 自动轮转）；
6. v2.2.0 参考 dsh-Go 强化本机运行时：
   - proot 开启 `--link2symlink` / `--sysvipc`，补全 `/dev/shm`、`/dev/fd`、`/sys/fs/selinux` 空目录、`/storage` 绑定和 `PROOT_L2S_DIR`；
   - 前台保活服务 + 启动期 WakeLock + 启动期屏幕常亮：解压/启动不怕熄屏休眠，切到后台/划掉任务后本机 DSH 继续运行，通知栏可查看状态并一键停止引擎；设置里提供「后台保活设置」引导关闭电池限制；
   - Android 网络切换（Wi-Fi ↔ 5G）时自动重写 guest `/etc/resolv.conf`（IPv4 优先、过滤 link-local、原子替换），户外切换网络保持 DNS 可用；
   - 启动前清理过期 proot 临时目录与上次残留 node 进程；停止时先结束 guest node 再收尾 proot，避免孤儿进程占端口；
   - 写入 `/root/.dsh/AGENTS.md` 运行环境说明（proot 下直接选 `danger-full-access`，不要用会失败的 `workspace-write` 沙箱；默认工作目录 `/root/workspace`；手机存储 `/sdcard` 与快捷方式 `/root/手机存储`），用户删掉首行标记后不再覆盖；
   - 默认配置 `/root/.npmrc` 与 npm/pnpm 环境变量走国内镜像 `registry.npmmirror.com`，`NODE_OPTIONS=--dns-result-order=ipv4first`；
   - 首次解压前检查剩余空间（至少 2 GB）；解压异常直接中止并在下次清空重来；`allowBackup=false` 防止包含会话凭据的 rootfs 被系统备份；启动 240 秒无访问地址会明确报超时而不是无限转圈。

### 🖥 连接电脑（局域网 / Tailscale / ZeroTier）

1. 电脑端托盘右键 →「手机访问（连接 KK Go 手机版）…」→ 复制 `http://<电脑局域网IP>:18633/?token=…`；
2. 手机 App 顶部切到「连接电脑」→ 粘贴地址 → 连接并进入。

### 🔄 检查更新（v2.3.0 新增）

- **入口**：首屏右上角「⟳ 检查更新」；底部「版本与更新」卡片（检查更新 / 下载并安装）；进入 DSH 界面后若发现新版本，顶栏会出现「新版本 vX」角标；App 启动 1.5 秒后也会静默检查一次（同一版本只主动弹窗提示一次）。
- **检查通道**（自动按顺序回退）：GitHub Releases API → 国内 CDN 更新清单 `update.json`（`cdn.jsdelivr.net` / `gcore.jsdelivr.net`）→ `releases.atom` + 资产页。手机版版本号从 APK 资产名 `KKGo-Mobile-<version>.apk` 解析，不再误用电脑版 Release tag。
- **下载与校验**：系统 `DownloadManager` 下载（通知栏进度、可切后台），GitHub 直连失败自动切换 `gh-proxy.com` / `ghproxy.net` 镜像；下载完成计算 SHA-256 并与发布校验值比对，通过后调起系统安装器覆盖安装；未授权「安装未知应用」会先引导授权。
- **断点/后台恢复**：下载任务与校验信息保存在 SharedPreferences，App 被切后台或重建后回到前台会自动恢复进度或直接拉起已校验的安装包。

## 目录结构

- `android/app/src/main/java/com/schvinkk/kkgo/mobile/MainActivity.java`：原生壳、双模式 UI、WebView 桥接、文件上传/下载/分享、版本与更新 UI/下载/安装
- `android/app/src/main/java/com/schvinkk/kkgo/mobile/AppUpdateManager.java`：检查更新（GitHub API → 国内 CDN update.json → releases.atom 回退）、版本比较、镜像地址、SHA-256 校验
- `android/app/src/main/java/com/schvinkk/kkgo/mobile/ApkProvider.java`：更新 APK 专用只读 ContentProvider（不依赖 AndroidX FileProvider，供系统安装器安全读取已校验安装包）
- `android/app/src/main/java/com/schvinkk/kkgo/mobile/LocalEngine.java`：本机引擎管理（存储预检、首次解压、proot 启动、网络切换 DNS 刷新、AGENTS.md/npm 镜像初始化、token URL 捕获、日志轮转/超时/重启）
- `android/app/src/main/java/com/schvinkk/kkgo/mobile/LocalEngineService.java`：本机引擎前台保活服务（WakeLock、低优先级通知、通知栏停止引擎）
- `android/app/src/main/java/com/schvinkk/kkgo/mobile/TarGzExtractor.java`：纯 Java 流式 tar.gz 解包器
- `android/app/src/main/assets/`：`offline-rootfs.bin`、`dsh-runtime.bin`、`ca-certificates.crt`、`register-builtin-plugins.py`、`builtin-plugins.json`
- `android/app/src/main/jniLibs/arm64-v8a/`：`libproot.so`、`libprootloader.so`、`libprootloader32.so`、`libtalloc.so`、`libandroidshmem.so`
- `build-apk.ps1`：aapt2 + javac + d8 + zipalign + apksigner 打包脚本（保持 UTF-8 BOM）

## 构建

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File D:\kkgo-src\mobile\build-apk.ps1
```

产物输出到 `dist/KKGo-Mobile-2.3.0.apk` 与 `.sha256`。

## 运行时素材来源与许可

- Ubuntu 24.04 arm64 离线 rootfs、Node.js 24、DSH 0.2.2 运行时包与 proot 原生库来自 MIT 许可的开源项目 **DSHA**（Copyright (c) 2026 qiannianhuanxiang）的离线构建输入资产；proot 来自 Termux（MIT）。本仓库复用其公开运行时资产，并采用其 MIT 许可的 `register-builtin-plugins.py` 启动脚本（精简了 `builtin-plugins.json` 为本项目实际内置的插件名单），在 KK Go 自研启动器中集成，不包含其 Java 源码。
