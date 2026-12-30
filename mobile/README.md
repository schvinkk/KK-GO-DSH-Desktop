# KK Go 手机版（原生 Android APK v2.1.1）

> 不是 PWA，不是网页书签，也不是只能远程连电脑的壳。
> APK 直接内置 Ubuntu 24.04 arm64 + Node.js 24 + DeepSeek Harness 0.2.2 + proot 运行时，安装后在手机本地就能跑完整 DSH 引擎；同时保留「连接电脑」局域网/组网模式。

## 两种运行模式

### 📱 本机运行（默认，不依赖电脑 / 局域网）

1. 安装 `dist/KKGo-Mobile-2.1.1.apk`（Android 10+，arm64-v8a，已签名；首次安装需允许「安装未知应用」）；
2. 首次运行请预留 3 GB 以上可用空间，点「启动本机 KK Go」后 App 会把内置运行时解压到应用私有目录（约 1.5–2 GB，需几分钟，保持前台）；
3. 启动 DSH 前会按 DSHA 的启动契约自动执行 `register-builtin-plugins.py`，把官方核心 bundle（dsh-base / dsh-web-app）与内置插件注册进 web profile（日志 `/root/.dsh/kkgo-register.log`），避免首次启动缺插件白屏；
4. 点「授予文件访问权限」开启「所有文件访问」后重启本机引擎，即可把 `/storage/emulated/0` 挂载进引擎读写手机文件；未授权时挂载应用专属外置目录（文件管理器可见）；
5. 出问题可点「查看引擎日志」（`files/linux/engine.log`）。

### 🖥 连接电脑（局域网 / Tailscale / ZeroTier）

1. 电脑端托盘右键 →「手机访问（连接 KK Go 手机版）…」→ 复制 `http://<电脑局域网IP>:18633/?token=…`；
2. 手机 App 顶部切到「连接电脑」→ 粘贴地址 → 连接并进入。

## 目录结构

- `android/app/src/main/java/com/schvinkk/kkgo/mobile/MainActivity.java`：原生壳、双模式 UI、WebView 桥接、文件上传/下载/分享
- `android/app/src/main/java/com/schvinkk/kkgo/mobile/LocalEngine.java`：本机引擎管理（首次解压、proot 启动、token URL 捕获、日志/重启）
- `android/app/src/main/java/com/schvinkk/kkgo/mobile/TarGzExtractor.java`：纯 Java 流式 tar.gz 解包器
- `android/app/src/main/assets/`：`offline-rootfs.bin`、`dsh-runtime.bin`、`ca-certificates.crt`、`register-builtin-plugins.py`、`builtin-plugins.json`
- `android/app/src/main/jniLibs/arm64-v8a/`：`libproot.so`、`libprootloader.so`、`libprootloader32.so`、`libtalloc.so`、`libandroidshmem.so`
- `build-apk.ps1`：aapt2 + javac + d8 + zipalign + apksigner 打包脚本（保持 UTF-8 BOM）

## 构建

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File D:\kkgo-src\mobile\build-apk.ps1
```

产物输出到 `dist/KKGo-Mobile-2.1.1.apk` 与 `.sha256`。

## 运行时素材来源与许可

- Ubuntu 24.04 arm64 离线 rootfs、Node.js 24、DSH 0.2.2 运行时包与 proot 原生库来自 MIT 许可的开源项目 **DSHA**（Copyright (c) 2026 qiannianhuanxiang）的离线构建输入资产；proot 来自 Termux（MIT）。本仓库复用其公开运行时资产，并采用其 MIT 许可的 `register-builtin-plugins.py` 启动脚本（精简了 `builtin-plugins.json` 为本项目实际内置的插件名单），在 KK Go 自研启动器中集成，不包含其 Java 源码。
