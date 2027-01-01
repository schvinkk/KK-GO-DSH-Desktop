# KK Go 移动端下一步：iOS 与鸿蒙版竞品调研 / 落地方案

> 结论先说：iOS 与鸿蒙版**不能直接复用 Android 的 proot + rootfs 方案**，也不是把 Android 工程改个壳就能编译。可行的路线是“**统一 Web 壳与引擎协议 + 各平台原生运行时适配**”。本机是 Windows，没有 macOS/Xcode、没有鸿蒙 DevEco/签名证书，也没有 Apple/华为真机，所以本轮先把可验证的竞品结论、架构决策、工程拆分、构建与签名条件写清楚，不在 Windows 上伪造一个装不了的包。

## 1. 竞品是怎么做的（2027-01 实测检索）

### 1.1 dsh-Go（ccch1mneyyy/dsh-Go，AGPL-3.0，仅借鉴不复制）

来源：README、`app/ios/README.md`、`app/ohos/README.md`（2027-01-02 读取）。

| 平台 | 本机引擎做法 | 关键限制与配套 |
| --- | --- | --- |
| Android | App 内置 Ubuntu rootfs + Node/DSH，通过 proot 启动；APK 约 278 MB | 与 KK Go Android 路线相同 |
| iOS 15+ | **NodeMobile 24.22.1 进程内运行**（`--jitless`），DSH 作为 JS 跑在同一进程；Node Addon 用独立 framework（flock / require builtin / native host） | 可选 Linux 走 **iSH（ish-arm64）** framework：用户态 x86 模拟，供 shell/git/rg 等；仅 `/workspace` 与私有 `/tmp` 可见；堆上限 256MB；退后台很快被系统暂停，靠回前台检测并重启引擎，iOS 26+ 用 `BGContinuedProcessingTask` 延长正在跑的回合；无 APK 式自更新，凭据放 Keychain |
| 鸿蒙 7.0 / API 26+ | **Flutter ohos 3.47 + 独立编译到 OHOS 的 Node 运行时和 native 库**（与 iOS 共享 `runtime/ohos` 基础层，同样 `--jitless`、约 160 MB 解压）；可选 Linux 客体（`DshGuest` / 原生 host） | 需 oh-flutter、HarmonyOS Command Line Tools、Huawei 账号签名；包内放 rawfile 运行时；后台默认只有短时任务，实验性用静音音频长时任务但不保证；无“所有文件访问”，走系统文件选择器 + 持久授权；不发 App，测试包未签名 HAP 需自签旁加载 |
| 桌面 | Windows / Linux 自带 Node 22 | 与手机共享会话/插件体系 |

值得借鉴的做法：
1. **同一套 Web 前端 + 协议**覆盖多端，平台原生只做壳、文件、通知、进程/运行时管理。
2. **轻量安装包 + 首次按需解压运行时**，内核/运行时与壳分离；KK Go Android 2.9.0 已改成这条路，iOS/鸿蒙继续沿用。
3. **明确写出平台差异**（哪些能力没有就隐藏/提示），不假装全平台一致。
4. **对低内存设备友好**：限制堆、压缩运行时条目、失败可恢复；不把“后台长青”当默认能力。
5. **iOS 额外备选**：iSH 式用户态 Linux 能在 App 沙箱里跑通 Alpine + git/rg/jq 等，但不能当通用 proot，更不能绕过 iOS 文件沙箱。

### 1.2 鸿蒙上跑 Linux 的其他开源路线

| 项目 | 原理 | 对 KK Go 的启发 |
| --- | --- | --- |
| **HiSH**（harmoninux/HiSH，ArkTS，MIT） | 两种引擎：qemu-ohos 全系统模拟（TCI/JIT，手机无 JIT）+ 基于 Kernarium 的 User mode Linux（内核随 App 内置）；内置 Alpine/Debian，支持共享文件夹 `/mnt/share`、端口转发、VNC、多标签 | 若要给鸿蒙提供完整 Linux 用户态（apt/pnpm/python 二进制），UML/QEMU 是成熟可参考路线；但体积、启动速度和内存代价明显，必须做成可选组件 |
| **Termony**（TermonyHQ/Termony） | 把原生命令打包成 `.hnp` 放进 `.hap`，系统自动解包到 `/data/app` 并建 bin 链接 | 证明鸿蒙原生可执行程序有官方打包通道；但仍需要为 OHOS 交叉编译每个二进制，不能直接塞 Android arm64 ELF |
| **Harmonix**（harmoninux/Harmonix） | 基于 qemu-ohos 运行 Linux ELF（aarch64/x86_64） | 与 HiSH 同源，可作为备选参考 |
| **华为开发者联盟博客（2026-10-31）** | 无 JIT 环境下用独立 `.so` 执行核（mksh/toybox/tar/git/curl/node 22/npm/python3 全部独立 .so，统一注册入口） | 说明鸿蒙上“多二进制工具链”可以走“原生库 + 统一入口”方式，不依赖运行时下载的可执行文件 |

### 1.3 其他可借鉴的国内外 AI 移动端思路

- **远程/局域网优先 + 本机引擎可选**：dsh-Go 与 ds-harness-remote 都提供“先连电脑/服务器、再在手机本机跑”的双模式。对中端机和 iOS/鸿蒙首发非常关键：**远程模式可以先上线且不被本机运行时体积与后台限制卡死**。
- **原生聊天 + 官方 Web 界面一键切换**（dsh-Go）：KK Go 目前是原生四 Tab 壳 + WebView 内核页；iOS/鸿蒙第一阶段直接复用 WKWebView / ArkWeb 承载 DSH Web，原生壳负责引擎生命周期、工作区、文件、更新中心与设置。
- **可恢复任务与显式状态**：iOS 后台随时被挂起，必须把“下载/解压/启动/内核更新”拆成可续跑任务，回前台从状态机恢复，不依赖常驻后台。
- **包内不塞大运行时、按平台提供独立运行时包**：与 KK Go 2.9.0 的 `runtime-bundle.json` + `runtime.json` 一致。

## 2. 平台限制与硬约束

### iOS
- **构建**：必须 macOS + Xcode（Swift/Objective-C + WKWebView 壳）；NodeMobile 需预编译为 arm64 iOS framework，native addon 需要对应 framework 并完整重签；本机 Windows 无法编出可验证的 IPA。
- **安装**：公开 App Store 上架对“下载并执行新代码/插件”有严格限制（Guideline 2.5.2），DSH 本地引擎 + 插件市场 + 内核自更新大概率无法过审；现实分发是 **未签名 IPA 自签 / TestFlight（需 90 天内测）/ 企业证书**。必须在下载页明示。
- **本地引擎**：NodeMobile 进程内 `--jitless` 可行（dsh-Go 已验证），DSH 的 Node 版本需固定为可在 iOS 编译的 24.x；`fork/exec` 任意 ELF 不可行；如果插件/脚本需要 pnpm、python、git、rg，则需要 iSH 类用户态 Linux 客体或纯 JS 替代（just-bash）。
- **文件**：只能用 `UIDocumentPicker` + security-scoped bookmark 打开用户选定目录，不能“全盘访问”；工作区需要在 App 沙箱与安全作用域书签之间做映射，复制/持久授权需要设计。
- **后台**：普通 App 退后台很快挂起；下载可交给 `URLSession` background session；解压/引擎运行只能在回前台续跑，iOS 26+ 可申请 `BGContinuedProcessingTask` 延长正在运行的回合。
- **更新**：不能像 Android 一样下载 APK 自更新；应用更新走 TestFlight/重签；**内核/DSH/rootfs 的内容更新可以与 App 二进制更新分离**（前提是审核/分发方式允许）。

### 鸿蒙（HarmonyOS NEXT / 鸿蒙 7.0，API 26+）
- **构建**：需要 DevEco Studio 或 HarmonyOS Command Line Tools（hvigor/ohpm，需华为账号登录下载）、oh-flutter（若用 Flutter）或纯 ArkTS/ArkUI；打包未签名 HAP 可以用公开 SDK，但真机安装/HarmonyOS 分支打包/上架需要华为签名材料（调试证书 + profile）。本机没有这些工具链。
- **本地引擎**：不能直接运行 Android 的 proot/arm64 Linux ELF（无标准 Linux ABI 环境）；dsh-Go 的做法是将 Node 24 与 native 库交叉编译为 OHOS 原生库/可执行，作为进程内或原生宿主运行；若要 apt/pnpm 等完整 Linux 工具链，参考 HiSH 的 UML/QEMU 方案做可选组件，或把常用工具编译成 `.hnp` / 独立 `.so`（Termony / 华为样例）。
- **文件**：类似 iOS，走系统文件选择器 + 持久授权（`FILE_ACCESS_PERSIST`），不申请媒体全盘读取权限；工作区在应用沙箱 + 用户授权 URI。
- **后台**：默认短时任务；`KEEP_BACKGROUND_RUNNING` 普通权限可做短时保活；`KEEP_BACKGROUND_RUNNING_SYSTEM` 属于受限权限，应用市场版本拿不到，自签调试包可用但不保证系统不中止。
- **上架**：动态下发可执行运行时/插件的合规风险与 iOS 类似；首发同样建议以自签 HAP + 远程模式为主。

## 3. KK Go 目标架构（借鉴但不复制，保留 KK Go 自有 UI 与功能）

```
┌───────────────────────────────────────────────┐
│         KK Go 品牌原生外壳（各平台独立实现）      │
│  对话/引擎/文件/设置 4 Tab · 浅色主题 · 工作区     │
└───────────────┬───────────────────────────────┘
                │ 本地 HTTP + 注入脚本（mobile-inject 同契约）
┌───────────────▼───────────────────────────────┐
│  KK Go Web 壳（WKWebView / ArkWeb / Android WebView）│
│  DSH Web 前端 + kkgo-mobile-theme.css + inject  │
└───────────────┬───────────────────────────────┘
                │ 127.0.0.1:<port>（WebSocket/HTTP）
┌───────────────▼───────────────────────────────┐
│            Engine Host（平台原生适配）           │
│ 生命週期/下载/断点续解/内核切换/文件授权/通知     │
├───────────────┬───────────────┬───────────────┤
│ Android proot │ iOS NodeMobile│ HarmonyOS Node│
│ + slim rootfs │ + iSH(可选)   │ (OHOS 原生)    │
│               │               │ + UML(可选)    │
└───────────────┴───────────────┴───────────────┘
                │
        runtime.json / runtime-bundle.json（统一清单）
```

### 3.1 统一引擎协议（三端共用）
沿用 Android 2.9.0 的清单格式，不另起一套：
- `runtime-bundle.json`（随壳内置）：当前平台默认 rootfs/kernel id、sha256、size、URL、最低版本；
- `runtime.json`（远端仓库根，jsDelivr → fastly → raw GitHub 回退）：可发现的新内核列表；每个 kernel 包含 `id / name / dshVersion / nodeVersion / platform / fileName / sha256 / size / url / minShellVersion`；
- 下载：`.part` 断点续传 + HTTP Range + 多镜像 + SHA-256 强制校验；服务端不支持 Range 时降级重下；
- 安装：独立 staging 目录 + 解压日志 + 原子 rename + active/previous 指针 + 旧版本 prune；
- 壳只关心 `EngineStatus`：`notInstalled / downloading / extracting / starting / ready / error / updatingKernel`，便于原生 UI 与 Web 状态同步。

### 3.2 iOS 工程分阶段
**阶段 A（可先交付，无需本机运行时）**：SwiftUI/UIKit 壳 + WKWebView 加载 DSH Web；支持连接 KK Go 桌面端局域网网关/远程主机（需桌面端开 LAN 网关或配对二维码）；本地对话页、引擎页、文件页、设置页保持 KK Go 浅色品牌风格；注入移动 CSS/JS（复用 `kkgo-mobile-theme.css` + `mobile-inject.js`，平台桥接改为 `webkit.messageHandlers.kkgo`）。
**阶段 B（本机引擎）**：
- 预编译 NodeMobile 24.22.1（`--jitless`）与 DSH 运行时包（`kkgo-runtime-dsh-<ver>-node-<ver>-ios.tar.gz`，按需下载到 Application Support）；
- DSH Node Addon 编译成 iOS framework（参考 dsh-Go 暴露的 `DshFlock` / `DshRequireBuiltin` / host 思路，但 KK Go 自己实现必要适配层）；
- 进程内启动 DSH，监听 `127.0.0.1:<port>`；`WKWebView` 加载 `http://127.0.0.1:<port>`，注入主题与桥接；
- 下载用 `URLSession` background session + 断点续传；解压用可续 journal；回到前台自动恢复任务；iOS 26+ 接入 `BGContinuedProcessingTask`；
- 目录选择：`UIDocumentPickerViewController(forOpeningContentTypes: [.folder])`，保存 security-scoped bookmark，映射到引擎工作区（在沙箱内建立书签/复制挂载策略），文件页展示授权目录；
- 内核更新：从 `runtime.json` 拉 iOS 平台 kernel，存到 `Application Support/kkgo/runtimes/<id>/`，active/previous 切换；**App 自身升级仍走重签/TestFlight**。
**阶段 C（可选 Linux）**：接入 iSH framework（OpenMinis/ish-arm64）作为可选组件，仅用于需要 Alpine 用户态的命令/插件；明确 `/workspace` 与私有 `/tmp` 边界，默认关闭、用户显式安装并提示体积与性能。
**验收门槛**：macOS 上 `xcodebuild` 真机 + 模拟器通过；iOS 15/16/18 至少各一台真机验证冷启动、首次下载中断续传、退后台 30 分钟回来恢复、目录书签重开 App 仍可读、升级/回退内核；打未签名 IPA 并在 GitHub Release 标注“需自签”。

### 3.3 鸿蒙工程分阶段
**阶段 A（ArkTS 壳 + 远程模式）**：ArkUI 原生四 Tab + `Web` 组件加载 DSH Web；复用同一份移动 CSS/注入 JS（鸿蒙 Web 组件 `javaScriptProxy` 桥接）；支持远程/局域网连桌面端；文件走 `Picker` + 持久 URI 授权；设置页显式展示平台差异。
**阶段 B（OHOS 原生 Node 运行时）**：
- 交叉编译 Node 24.22.1 for OHOS arm64 + N-API 适配（DSH 所需 flock/require 等），产出原生库/可执行与 rawfile 运行时 zip；采用 `.hnp` 或 rawfile + 动态库方式随 HAP 分发（参考 Termony/华为独立 .so 思路，不抄 dsh-Go 实现）；
- 轻量 HAP 壳（不含运行时）+ 首次按需下载/解压运行时（rawfile 内置默认包或独立下载包，二者可选）；
- 进程内/原生宿主启动 DSH，监听 `127.0.0.1`，ArkWeb 加载；
- 后台：默认短时任务 + 前台服务通知；自签调试包可加 `KEEP_BACKGROUND_RUNNING_SYSTEM` 做长时实验，应用市场包不依赖它；所有下载/解压可续跑。
**阶段 C（可选 Linux 用户态）**：评估 HiSH 式 UML/QEMU 引擎或最小 Alpine 镜像作为“高级模式”，用于 pnpm/python/git 等；默认不安装，至少 2GB 额外空间提示，不能在手机低内存机型默认开启。
**验收门槛**：DevEco/HarmonyOS Command Line Tools 打出可安装 HAP（未签名需自签说明）；HarmonyOS 7.0 真机验证冷启动、后台挂起/恢复、持久文件授权、内核切换/回退、Web 内注入样式正常；上架合规另行评估。

### 3.4 工程目录规划（下一步落地）
```
mobile/
  android/          # 现有 Android 原生工程（2.9.0）
  shared/
    web/            # kkgo-mobile-theme.css + mobile-inject.js 跨端共用源
    contracts/      # runtime-manifest.schema.json / engine-status.md
  ios/              # Swift 工程（阶段 A 开始）
  ohos/             # ArkTS 工程（阶段 A 开始）
docs/platforms/
  ios-harmonyos-research.md
  engine-contract.md
```

## 4. 排期建议（按用户“先把移动版做好再研究 iOS/鸿蒙”的顺序）
1. **先完成当前 Android 2.9.0 / 桌面 3.18.0 发布与真机回归**（用户真机验证首装续传、切后台、目录选择、内核切换）。
2. **M1（1–2 周）**：抽 `mobile/shared/web` 和 `engine-contract.md`；实现 iOS 阶段 A + 鸿蒙阶段 A 的远程模式壳，先让两台设备都能连电脑端 KK Go 使用。
3. **M2（2–4 周，需要 macOS runner）**：iOS 本机 NodeMobile 引擎 + 目录书签 + 内核更新；GitHub Actions macOS 产未签名 IPA + 校验文件。
4. **M3（2–4 周，需要鸿蒙工具链）**：OHOS Node 运行时交叉编译与 HAP 自签构建；ArkWeb 本机引擎联通；产出未签名 HAP。
5. **M4**：可选 Linux 用户态（iOS iSH / 鸿蒙 UML-QEMU）、性能与合规评估、TestFlight/真机分发文档。

## 5. 风险清单
| 风险 | 等级 | 应对 |
| --- | --- | --- |
| iOS App Store 2.5.2 / 鸿蒙市场动态执行限制 | 高 | 只做自签/TestFlight/企业分发，页面明示；不承诺上架 |
| 缺 macOS/Xcode 与鸿蒙签名工具链 | 高 | 先交付可远程模式阶段 A；本机不伪造安装包；需要时接入 macOS CI / 用户提供签名环境 |
| OHOS 原生 Node/addon 编译工作量大 | 高 | 分阶段：先远程模式 + Web 壳，再本地引擎；优先复用上游 Node/DSH 源码，保持自有适配层 |
| 后台保活不保证 | 中 | 所有下载/解压/启动状态机可恢复；不依赖后台常驻；前台通知与续跑提示 |
| 低内存设备 OOM / 存储不足 | 中 | 轻量壳 + 按需下载 + 清理安装包 + 预检查空间；可选 Linux 默认关闭 |
| 目录权限无法全盘 | 中 | 采用平台文件选择器 + 持久书签/URI 授权，复制到沙箱工作区或在授权目录内操作 |

## 6. 参考来源
- dsh-Go README：https://github.com/ccch1mneyyy/dsh-Go
- dsh-Go iOS 工程说明：https://github.com/ccch1mneyyy/dsh-Go/blob/main/app/ios/README.md
- dsh-Go 鸿蒙工程说明：https://github.com/ccch1mneyyy/dsh-Go/blob/main/app/ohos/README.md
- HiSH：https://github.com/harmoninux/HiSH
- Termony：https://github.com/TermonyHQ/Termony
- Harmonix：https://github.com/harmoninux/Harmonix
- 腾讯 Kuikly / deepseek-harness-mobile 实践：https://kuikly.tds.qq.com/home/blog/387
- 华为开发者联盟：无 JIT 环境原生 .so 执行核与工具链（2026-10-31）：https://developer.huawei.com/consumer/cn/blog/topic/03228860711088591
