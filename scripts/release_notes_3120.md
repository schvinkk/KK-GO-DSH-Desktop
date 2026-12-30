# KK Go v3.12.0

## 本次更新（重点：参考 dsh-Go 深度强化手机版本机运行时 + 桌面端安装/控制台修复）

### 手机版 2.2.0（Android arm64，versionCode 6）
参考开源项目 [dsh-Go](https://github.com/ccch1mneyyy/dsh-Go) 的 Android 本机运行设计，在 KK Go 自己的原生壳上补齐以下能力（不是 fork、不是照抄其界面与插件）：

- **proot 启动链对齐 Android 实战参数**：启用 `--link2symlink` 与 `--sysvipc`；设置 `PROOT_L2S_DIR`；补全 `/dev/urandom→/dev/random`、`/dev/fd`、`/dev/shm`、`/sys/fs/selinux` 空目录、`/storage`（授权所有文件访问时）等绑定；宿主环境变量清空后仅保留最小集合（`PATH/ANDROID_ROOT/ANDROID_DATA/HOME/TMPDIR/PROOT_*`）。
- **前台保活服务 + 防熄屏休眠**：新增 `LocalEngineService`（`specialUse` 前台服务，Android 14 合规声明），解压/启动期间持有 `PARTIAL_WAKE_LOCK`，就绪后释放并切换为“本机引擎运行中”低优先级通知（带「停止本机引擎」动作）；启动期间主界面保持屏幕常亮。退到后台或划掉任务不再直接杀掉本机引擎，重新打开 App 会自动恢复连接。
- **网络切换自动刷新 DNS**：监听系统默认网络变化（Wi-Fi ↔ 5G ↔ 热点），自动重写 guest `/etc/resolv.conf`：过滤 link-local/loopback，IPv4 优先、最多 2 个系统 DNS + 国内/公共 fallback（223.5.5.5、119.29.29.29、8.8.8.8），先删符号链接再原子替换，解决户外切网后解析失效。
- **进程与临时目录清理**：启动前清理无主的 `proot-<pid>-xxxxxx` 临时目录和上次残留的 node 进程；停止引擎时先结束 guest 内 node 再收尾 proot（proot 会忽略 SIGTERM），避免孤儿进程占用端口和内存；修复 Activity 重建时可能重复拉起第二个引擎的并发问题；启动 240 秒无访问地址会明确报超时。
- **运行环境自描述 AGENTS.md**：自动写入 `/root/.dsh/AGENTS.md`（带托管标记，用户删除标记后不再覆盖）：说明当前是 Android proot Ubuntu 24.04 环境、需要沙箱权限时直接用 `danger-full-access`（`workspace-write` 依赖 bwrap/Landlock 会失败）、默认工作目录 `/root/workspace`、已装 node/npm/pnpm/python3/pip/git、如何访问 `/sdcard` 与 `/storage/emulated/0`、以及未授权时的引导方式。
- **移动端友好配置**：`/root/.npmrc` 默认国内镜像，npm/pnpm 环境变量与 pnpm 包装脚本均默认 `https://registry.npmmirror.com/`；`NODE_OPTIONS=--dns-result-order=ipv4first`、`UV_USE_IO_URING=0`、`NARB_DISABLE_NATIVE_CACHE=1`；创建 `/root/workspace` 和 `/root/手机存储 → /sdcard` 快捷方式。
- **存储与隐私加固**：首次解压前检查至少 2 GB 可用空间；解压条目写入失败直接中止并在下次清空重来（避免 tar 流错位）；日志超过 2 MB 自动轮转；`allowBackup=false` 防止包含会话凭据的 rootfs 被系统备份；修复 `KKGoNative.getInfo()` 版本号硬编码 2.0.0；主界面新增「停止本机引擎」「后台保活设置」按钮（引导关闭电池优化、查看应用详情）。
- **继续保留双模式**：本机离线运行（默认） + 连接电脑（局域网 / Tailscale / ZeroTier），互不替代。

### 桌面版 3.12.0（Windows）
- 安装包内置手机版 **2.2.0** APK（`mobile\KKGo-Mobile-2.2.0.apk`）及 SHA256。
- **修复「KK Go 控制台」被主窗口遮挡/失焦**：从主窗口或托盘点「设置」「检查更新」等入口时，控制台窗口可靠置前并拿到焦点（`TopMost` 瞬时切换 + `BringToFront` + `Activate` + `Focus`），不再出现点了看不见/以为没反应。
- **覆盖升级自动清理旧手机版 APK**：安装器 `[InstallDelete]` 增加清理 `{app}\mobile\KKGo-Mobile-*.apk` 与 `.sha256`，解决旧安装目录累积多个历史 APK 占用磁盘的问题。
- 保留并继续支持：DSH 内核与内置 Node.js 运行时独立升级 / 切换 / 回退、启动进度窗、更新中心固定页面映射、检查更新 403 回退 releases.atom。

> 说明：手机版 2.2.0 已完成编译、签名、APK 清单/权限/Service 声明校验；当前开发机未连接 Android 真机，真机首次启动体验仍需安装后确认。桌面版 3.12.0 已完成构建、签名并覆盖安装验收。
