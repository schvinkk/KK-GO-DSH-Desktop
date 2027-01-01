# KK Go v3.17.0

## 本次更新（重点：手机版 2.8.0 全界面统一浅色 + 内核与桌面同步，桌面 3.17.0 同步内置新 APK）

### 手机版 2.8.0（Android arm64，versionCode 14）

- **网页内核强制浅色，与原生 HyperOS 外壳完全统一**：
  - 删除 `kkgo-mobile-theme.css` 中全部暗色变量块、`body[data-ds-dark-theme]` 覆盖与散落的暗色规则，并在 `html` 固定 `color-scheme: light !important`；只保留 HyperOS 白/冰川蓝浅色体系。
  - 原生注入层新增三重锁定：`document.documentElement.colorScheme='light'`、`data-ds-theme-source='light'`，用 `MutationObserver` 监听 `html`/`body` 属性，一旦 DSH ThemePresenter 或启动脚本写回 `data-ds-dark-theme`、深色 `colorScheme` 立即剥离恢复；另设 1.5 秒定时校正与 `prefers-color-scheme: dark` 查询拦截（系统深色模式下也强制浅色）。
  - 设置页「KK Go 浅色主题」关闭时会断开观察器、移除强制属性并把主题控制权交还 DSH；开关说明与提示同步改为「强制浅色统一」。
- **全宽 KK Go 品牌化（平板/折叠屏/横屏大屏同样生效）**：
  - 侧栏 KK Go 品牌标识（Logo + KK Go + PRO 徽标）、首页英雄区图标与「KK Go」标题、副标题「KK Go · 为你开工」、PRO 徽标不再局限于 `≤760px` 媒体查询，提升为全局规则，修复大屏视口下回退为 deepseek 原品牌、首页图标缺失的问题。
- **内置内核/运行时升级到与桌面版同一组合**：
  - 运行时整体替换为 **DSH 0.2.2-rc.5 + Node.js v24.22.1（npm 11.19.1 / corepack，linux-arm64）**，与桌面 3.17.0 使用的 `0.2.2-rc.5 + v24.22.1` 完全一致（调研对照：DSHA 官方仍为 `0.2.2-rc.1` + Node 24；`dsh-Go` 等社区 Android 客户端已用 Node `24.22.1`；DSH 最新 `0.4.x` 有破坏性插件接口变更，故对齐桌面端选择 `0.2.2-rc.5`）。
  - `LocalEngine` 就绪标记由 `.kkgo-engine-v4` 升级为 `.kkgo-engine-v5`，旧用户覆盖安装后自动识别旧 rc.1 运行时并重新解压新包（数据目录 `/root/.dsh`、工作区保留）；`getDshVersion()`、引擎中心 Node 展示（改为读取 `LocalEngine.NODE_VERSION`）、解压空间提示（约 2 GB）同步更新。
  - 新运行时归档 209,950,725 B，SHA-256 `6476e3bfb4de932b484109eea9a7c8c065fe0cc69a5f5864b0e5d370853c53eb`；包含 586 个 npm 包、`@deepseek-ai/dsh-base`/`dsh-web-app`/全部客户端 UI 依赖、Node/npm/corepack/dsh `.bin` 链接，解压 722.8 MB（约 48,384 条目）。
- **APK 体积**：因内置新 Node 运行时，APK 由约 447 MB 增至 526,117,240 B；首次解压约 2 GB（rootfs 约 1.04 GB + runtime 约 0.72 GB），预留 3 GB 以上即可。
- **验证**：
  - 本机真实编译签名通过（`build-apk.ps1 -Version 2.8.0 -VersionCode 14`），`aapt2 dump badging` 确认 `versionCode 14 / versionName 2.8.0`、arm64-v8a、minSdk 29 / targetSdk 34；`apksigner` v3 签名证书 SHA-256 `f84bca2dd2ca1ed59f805bee154266c0ab8bd9abd8d6c729569159ff89d330a9`（与 2.7.0 同签名，可覆盖安装）。
  - APK 内 `assets/dsh-runtime.bin` 哈希与构建归档一致（6476e3bf…3c53eb）；APK 内 `assets/kkgo-mobile-theme.css` 与源文件逐字节一致（无 `data-ds-dark-theme` 选择器、品牌规则位于首个媒体查询之前）。
  - 用 Edge 无头浏览器加载实际 APK 内 CSS + 从 `MainActivity.java` 提取的真实注入脚本，模拟 DSH ThemePresenter 每 100ms 重写 `body[data-ds-dark-theme]`、`colorScheme=dark` 与深色 token（共 8 次）后检查：`bodyHasDark=false`、`html color-scheme=light`、`data-ds-theme-source=light`、body/主区/卡片全部为浅色；4 个品牌伪元素（KK Go / PRO / KK Go · 为你开工 / 标题 KK Go）与首页图标背景全部生效，视口宽 1414px 时仍然生效。

### 桌面版 3.17.0（Windows）

- 桌面壳版本同步为 **3.17.0**，`build.ps1` 真实构建、品牌层安装、Authenticode 签名（`CN=KK Go Code Signing`，状态 Valid）；安装包内置替换为 `mobile\KKGo-Mobile-2.8.0.apk`（含 `.sha256`）。
- 桌面功能与内核沿用 3.16.0（DSH 0.2.2-rc.5 + Node v24.22.1，3.16.0 的圆桌评审 P0/P1 修复全部保留）。

### 产物与校验

| 产物 | 大小 | SHA-256 |
| --- | --- | --- |
| `KKGo-Mobile-2.8.0.apk` | 526,117,240 B | `c4a35ae7cb3767ecb8d5e57ac33c66794a72589eac08ae474593eab8a05cfb8b` |
| `KKGo-Setup-3.17.0.exe` | 885,233,320 B | `6ee55e3f9079da3fabb361d5893f6f2b87fddf3e8f38138cd987c64010cd4937` |

- `update.json`、README、使用说明、更新记录、下载页与手机版 README 已同步为 3.17.0 / 2.8.0。
- **已知边界**：本机无 Android 真机/模拟器连接，真机上首次升级解压新运行时（约 2 GB）与 WebView 内实际渲染仍需真机最终确认；已通过真实编译签名、APK 资产哈希核对、运行时结构与依赖完整性审计、以及 Edge 无头浏览器实际 CSS+注入脚本反复深色回写测试进行可复现验证。
