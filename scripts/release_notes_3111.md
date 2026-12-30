# KK Go v3.11.1

## 本次更新（重点：修复手机本机引擎首次启动 + 补齐 Python/pnpm 运行时）

### 手机版 2.1.1（Android arm64，versionCode 5）
- **修复「本机引擎启动失败：无法创建 rootfs 目录」**：首次启动 `ensureDirs()` 创建 `rootfs` 后，解压前的 `mkdirs()` 对已存在目录返回 `false` 被误判失败。现改为先判断目录是否已存在再创建，首次解压可正常进行。
- **补齐 DSHA 同款关键运行时准备**：
  - 内置 Ubuntu glibc Python 3.12（`glibc-python.tar.gz`）与 SQLite/readline 动态库（`python-support.bin`）；
  - 内置离线 pnpm（`pnpm-runtime.bin`）并写入 `/root/dsh-bin/pnpm` 启动器；
  - 启动 DSH 前用 Python 3.12 执行 `register-builtin-plugins.py` 注册官方核心 bundle 与内置插件，避免首次启动缺插件或白屏。
- **启动环境补齐**：`PATH` 加入 `/root/dsh-bin`，设置 `TMPDIR/TMP/TEMP=/tmp`；就绪标记升级为 `.kkgo-engine-v2`，旧版失败残留会自动重新解压修复。
- 继续支持双模式：本机离线运行 + 连接电脑（局域网/组网）；本机运行授权「所有文件访问」后可直接读写手机存储。

### 桌面版 3.11.1（Windows）
- 安装包内置手机版 2.1.1 APK。
- 保留并验证 v3.11.0 修复：更新中心/健康中心/项目库/设置切换不错位；启动进度窗（服务冷启动不再像卡死）；检查更新 403 时自动回退 releases.atom；设置面板动态显示版本号；DSH 内核与 Node.js 运行时独立升级/切换/回退。
- `KKGo-Setup-3.11.1.exe` 与 `KKGo-Mobile-2.1.1.apk` 均提供独立 SHA256 校验文件。

> 说明：本轮手机端已完成编译、签名、打包与安装包内置验证；由于当前开发机未连接 Android 真机/模拟器，真机完整首次启动仍需在手机上安装体验确认。
