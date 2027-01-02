# KK Go 桌面版 · DeepSeek Harness 一体化 AI 工作台

![KK Go 横幅](docs/assets/banner.png)

> 把 DeepSeek Harness（DSH）内核封装成**普通用户双击即用的 Windows 客户端**：只保留并深耕 DSH 原生界面，内置「破甲工坊」、原生工具栏、HyperOS 品牌层与设置中心；WebView2 原生窗口、托盘常驻、开机自启、崩溃自愈，全部能力随包发布，安装即用，不需要任何开发环境。

[![Release](https://img.shields.io/github/v/release/schvinkk/KK-GO-DSH-Desktop?label=release)](https://github.com/schvinkk/KK-GO-DSH-Desktop/releases/latest)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
[![Windows 10/11 x64](https://img.shields.io/badge/Windows-10%2F11%20x64-0078D6.svg)](#下载与安装)
[![version](https://img.shields.io/badge/version-v3.22.0-0EA5E9.svg)](https://github.com/schvinkk/KK-GO-DSH-Desktop/releases/tag/v3.22.0)

**下载最新发布**：[Releases · v3.22.0（手机 2.14.0）](https://github.com/schvinkk/KK-GO-DSH-Desktop/releases/tag/v3.22.0)（手机版主推 **`KKGo-Mobile-2.14.0.apk` 完整离线版约 330 MB，装好点开就直接本地解压、首启无需联网下载**；另附 `KKGo-Mobile-2.14.0-Lite.apk` 轻量在线版约 11.9 MB；桌面稳定版仍为 [`v3.21.0`](https://github.com/schvinkk/KK-GO-DSH-Desktop/releases/tag/v3.21.0) 的 `KKGo-Setup-3.21.0.exe`；DSH 手机连接插件已独立成库：[schvinkk/kkgo-dsh-mobile-link v1.1.1](https://github.com/schvinkk/kkgo-dsh-mobile-link/releases/latest)（均附 SHA-256 校验文件）

## 界面实拍（Windows 原生界面；以下为 v3.9.0 起沿用的界面截图，v3.17.0 布局一致）

| 原生 DSH 首页 · 全新 v3.9.0 | 破甲工坊 · 原生工作台面板 |
| --- | --- |
| ![原生 DSH 首页 v3.9.0](docs/assets/v39-native-home.png) | ![破甲工坊](docs/assets/v39-armor.png) |
| **模型网关 · 插件面板可滚动** | **灵犀 / Tabbit 模型 · 插件面板可滚动** |
| ![模型网关](docs/assets/v39-model-gateway.png) | ![灵犀 / Tabbit 模型](docs/assets/v39-lingxi-tabbit.png) |

<sub>以上均为 Windows 安装版真实运行截图（v3.9.0 时期 1725×1040 窗口原图裁切，后续版本保留同一套原生 DSH 界面与滚动条交互）；右侧滚动条为 12px 命中热区、6px 视觉圆条，插件面板与侧栏都支持滚轮和拖拽。</sub>

## 手机版（原生 Android APK v2.14.0 · 手机/折叠屏/平板自适应布局 + 页面字号调节 + 完整离线版开箱解压即用 + DSH 插件互联）

> **v2.14.0（手机 2.14.0 / versionCode 20）：把「手机 / 折叠屏 / 平板 / 横屏」每一块屏幕都排好。** ① **原生导航自适应**：新增 600dp / 840dp 窗口断点，根据多窗口真实宽度自动在「手机底部导航」与「平板左侧导航栏（78/88dp）」之间切换；旋转、分屏、折叠屏开合走 `onConfigurationChanged` 原地重排，不重建页面、不丢状态。② **原生页面不留大边框、不拉满宽屏**：四个主页面与全部子页面统一走动态留白，手机 12dp；宽屏至少 24dp，内容列随窗口平滑增长到 880dp 后自动居中；卡片、列表行、快捷磁贴按宽屏加密度；弹窗限宽 560dp 居中（日志/图片预览 860dp），平板不再出现整屏宽弹窗。③ **对话网页（DSH WebView）平板适配**：新增折叠屏 600–760dp 抽屉 320px/42vw、≥600dp 触屏热区 ≥40dp、平板横屏 761–1024dp 画布边距收紧、≥1024dp 破甲工坊三列、设置面板 640dp / 目录选择器 580dp / 对话框 560dp 限宽；JS 监听 resize/orientationchange/visualViewport 实时输出 `kkgo-tablet` / `kkgo-wide` / `kkgo-landscape` 视口类。④ **设置页新增真实功能「对话页面字号」**：90% / 100% / 110% / 120% / 130% 五档循环，立即作用于 WebView 并持久化，适配高分屏、平板与长辈阅读；启动窗口背景由纯黑改为 `#F4F6FA`，消除冷启动黑屏闪烁；`resizeableActivity=true` 支持分屏/悬浮窗。⑤ **桌面端**：品牌主题同步加入 ≤1120px 窄窗口收紧与 ≥1500px 三列（源码已合入主分支，随下次桌面安装包构建发布）；当前桌面稳定安装包仍为 `KKGo-Setup-3.21.0.exe`。**包体策略不变**：主推 `KKGo-Mobile-2.14.0.apk`（345,909,804 B，约 330 MB，SHA-256 `cbfa2a73…cda3e500`）完整离线版，内置瘦身 Ubuntu 24.04 arm64 + DSH 0.2.2-rc.5 / Node v24.22.1，首启直接从 APK 释放并 SHA-256 校验、全程零联网；`KKGo-Mobile-2.14.0-Lite.apk`（12,433,786 B，约 11.9 MB，SHA-256 `48204bb7…2353f41`）给需要极小包体的用户按需下载。**无需 KK Go 桌面端**：在任意 DeepSeek Harness（0.2–0.4+）安装独立插件 `kkgo-dsh-mobile-link`（v1.1.1）即可生成带 token 地址与离线二维码供手机连接。

**模式一：📱 本机运行（默认，无需电脑）**

1. **推荐下载 `KKGo-Mobile-2.14.0.apk`（完整离线版）**传到手机安装（首次安装需允许「安装未知应用」；首次本机运行建议预留 2.5 GB 以上空间，首次解压约 1–2 分钟）；想省安装包体积再选 `KKGo-Mobile-2.14.0-Lite.apk`（首次启动需联网下载约 334 MB）；
2. 打开 App 默认进入「本机运行」，点「安装并启动引擎 / 启动本机 KK Go」——完整离线版直接从安装包释放并解压基础系统与内核（无需联网），轻量版自动下载并解压（支持切后台、断点续传与断点续解，安装完自动清理临时安装包）；
3. 引擎就绪后自动进入 DSH 原生界面，在界面里登录模型 / 填 API Key 即可对话；「引擎」页可检查内核更新、切换 / 回退内核；
4. 想读写手机存储：在「引擎」页授予「所有文件访问」，授权返回后 KK Go 会自动重启本机引擎重新挂载 `/sdcard` 与 `/storage`；工作区目录选择器顶部也有原生「从手机存储选择任意文件夹」按钮，可直接选内部存储或 SD 卡任意目录（未授权时挂载应用专属外置目录）。
5. 2.7–2.13 老用户覆盖安装（同签名 key，versionCode 20）不会丢数据：已内置的基础系统与内核会被直接识别，已下载/已解压进度与连接记录保留；2.7.0 老用户升级会走一次内核更新到 0.2.2-rc.5 / Node v24.22.1。

**模式二：🖥 连接电脑（局域网 / 组网）**

1. 手机与电脑连接**同一个 Wi-Fi**（或 Tailscale / ZeroTier 组网）；
2. 任选一种主机端：
   - **KK Go 电脑端**：托盘右键 →「**手机访问（连接 KK Go 手机版）…**」→ 复制地址 / 二维码；
   - **任意 DSH（不用装 KK Go 桌面端）**：安装独立插件 [schvinkk/kkgo-dsh-mobile-link](https://github.com/schvinkk/kkgo-dsh-mobile-link) 1.1.1：`dsh plugin --profile web add github:schvinkk/kkgo-dsh-mobile-link#v1.1.1`，或从 [v1.1.1 Release](https://github.com/schvinkk/kkgo-dsh-mobile-link/releases/tag/v1.1.1) 下载 `kkgo-dsh-mobile-link-1.1.1.tgz` 后执行 `dsh plugin --profile web add <tgz路径>`，重启 DSH；插件自适应 DSH 0.2–0.4+（`engines.dsh: ">=0.2.0-0"` 无上限，token 来源与路由注册自动回退），侧栏工作台分组出现「手机连接」，点开即可看到带 token 的连接地址与离线二维码；
3. 手机 App 顶部切到「连接电脑」→ 点「**扫一扫**」扫描二维码（也可在扫码页点「从相册选二维码」直接识别截图），或「粘贴」/系统分享地址（剪贴板有合法地址时还会出现一键填入提示）→ 点「连接并进入 KK Go」；连接成功后会记住最近 4 条地址，点击胶囊直接回填，长按移除。

手机上真实可用的能力：本机引擎日志/重试、内核独立更新/切换/回退、完整离线版与轻量在线版双包、文件选择器上传（SAF 多选）、下载与导出保存到手机「下载/KKGo」、一键复制与系统分享、录音授权、失败重试、记住地址自动恢复、`kkgo://connect` 深链（仅本机/局域网/组网地址并需确认）；数据与备份中心（完整/会话/工作区、自动备份与脱敏）、局域网共享、快捷终端、启动诊断、界面分享、破甲工坊、Shizuku 高级权限控制台；DSH 原生界面在窄屏使用贴边全高侧栏抽屉、底部单列目录选择器、2×2 设置标签网格、整页面板标题让位，并隐藏无实际作用的右侧栏按钮与触屏悬浮 tooltip；首页/顶栏/输入卡恢复 DSH 原生鲸鱼、单行标题与 1px 细边输入卡（以上均在真实 DSH 0.2.2-rc.5 网页 390×844 视口用真实指针/输入逐项复验）。手机本机引擎的 Ubuntu/DSH 运行时素材来自 MIT 许可的开源项目 DSHA（离线构建资产），proot 来自 Termux（MIT）；iOS 与鸿蒙版调研/落地方案见 `docs/platforms/ios-harmonyos-research.md`。

## 为什么是 KK Go

- **只做原生界面，不另起炉灶**：自 v3.9.0 起彻底移除 v3.8.0 的「KK Fusion 融合工作台」与双模式切换。不再维护两套割裂界面——桌面端只有 DSH 原生界面，所有新增能力都以原生插件（`sidebar.panellist` + `main` 插槽）融入原生侧栏与主区，不再出现"什么都用不了"的半成品工作台。
- **新增「破甲工坊」原生面板**（侧栏工作台分组 → 主区面板）：内置 14 条精选提示词，覆盖人格覆盖 / 规则重写 / 开发者模式 / 逻辑引导 / 编码特化 / 角色扮演 / 创意写作 / 安全研究 / 极简 9 大分类，适配 DeepSeek / Claude / GPT / Gemini / Qwen / Kimi 等模型；支持搜索、分类筛选、收藏、全文预览、复制、自定义新建/编辑/删除、JSON 导入导出，并可**一键填入当前原生会话输入框**（切回会话继续编辑后发送）。
- **细节修复：侧边栏和插件控制面板真正能滚**：
  - 恢复 DSH 原生 `scrollArea` 作为侧栏唯一滚动容器，恢复原生滚轮接力逻辑——在侧栏按钮/工作区/会话列表任意位置滚轮都能滚动；
  - 全站滚动条改为 **12px 命中热区 + 6px 视觉圆条**，悬停加粗高亮、按下变蓝，彻底告别 4px 迷你条"看得见点不到/拖不动"；
  - 修复 DSH 原生 `mainPanel` 是 `overflow: visible` 的 flex 容器、父级 `overflow: hidden` 导致灵犀 / Tabbit 模型、模型网关、NVIDIA 模型等插件面板超出内容被直接裁掉的问题——现在所有插件面板都有清晰滚动条，滚轮与拖拽都可用。
- **插件真共用，不是摆设**：完整保留原生插件中心与模型网关，DSH 已安装插件（28 个插件 / 326+ 模型）、登录态、余额、插件市场、自动化全部可用；修复 `@schvinkk/dsh-xiaokai-token-bank` 缺少 `useCallback` 导入及 `RelayPanel` 误注册到侧栏槽导致侧栏被撑爆的问题（图标进 `sidebar.panellist`、完整面板进 `main` 插槽）。
- **小白开箱即用**：安装包内置 Node.js 运行时、DSH 内核、全部依赖与 KK Go 品牌层；填入自己的模型 API Key，或登录 / 导入桌面端备份即可使用。
- **不占 C 盘**：数据目录默认放在非 C 盘的 `KK Go Data`，托盘可随时改到任意盘；DSH 服务与子进程的 TEMP、npm/uv/pip 缓存、Playwright/Puppeteer/HF/Torch 缓存全部重定向到数据目录。
- **Windows 原生体验**：无边框一体化标题栏、WebView2 原生窗口、125% DPI 自适应（窗口钳制在工作区并居中，窄宽度工具栏自动切紧凑图标模式）、托盘常驻、开机自启、单实例守护、崩溃自愈、日志轮转、端口 18632 与命令行 dsh 共存不冲突。

## 下载与安装

1. 打开 [Releases](https://github.com/schvinkk/KK-GO-DSH-Desktop/releases/tag/v3.21.0) 下载桌面稳定版 `KKGo-Setup-3.21.0.exe`（可对照 `.sha256` 校验）；手机端推荐前往 [`v3.22.0`](https://github.com/schvinkk/KK-GO-DSH-Desktop/releases/tag/v3.22.0) 下载 `KKGo-Mobile-2.14.0.apk`（完整离线版，装好首启无需联网下载）；只装了原版 DSH、想让手机连它的用户另装独立插件 [kkgo-dsh-mobile-link](https://github.com/schvinkk/kkgo-dsh-mobile-link/releases/tag/v1.1.1)（支持 DSH 0.2–0.4+）。
2. 双击运行安装向导，选择安装目录（默认用户目录，无需管理员权限），可勾选开机自启。
3. 首次启动会自动拉起本地服务并打开原生窗口；之后升级**直接双击新版安装包覆盖**，AppId 不变，会话、配置、API Key 全部保留；覆盖安装会自动清理旧版残留的 `fusion` 目录。
4. 首次填入模型 API Key 或登录已配置的模型账号即可开聊；已配置过本机 DSH 的可一键导入。

> 安装包已做代码签名（自签证书 `KK Go Code Signing`）；跨机首次安装如遇 SmartScreen 提示「未知发布者」，点「仍要运行」即可。彻底消除提示需要商业 OV/EV 证书。详见 `app/docs/数字签名指南.md`。

## 仓库是什么

本仓库既是 **KK Go 桌面版发布仓库**（Release 安装包、GitHub Pages 下载引导页 `docs/`），也是**桌面端打包与原生插件源码**：

```
build.ps1 / build.config.json   一键构建脚本与版本配置
scripts/                        启动器 / 客户端窗口 / 图标 / 数字签名 / 版本工具源码
runtime/kkgo-brand/             KK Go 品牌层插件（破甲工坊 / HyperOS 主题 / 全局滚动条与插件面板修复）
docs/                           GitHub Pages 下载引导页、真实界面截图（docs/assets）与 iOS/鸿蒙调研方案（docs/platforms）
mobile/                         手机版 Android 原生工程与构建脚本（build-apk.ps1：-Offline 完整离线版 / 默认轻量在线版；-BundleRuntime 保留旧全量模式）
installer/                      Inno Setup 安装脚本（中文向导 / 覆盖升级 / 卸载 / 清理旧 fusion 目录）
icon/                           多尺寸应用图标
app/docs/                       用户使用说明、更新记录与数字签名指南
```

> **v3.9.0 界面路线**：v3.8.0 的融合工作台（旧 PWA `docs/app.js`、`styles.css`、`sw.js`、`manifest.webmanifest`）已从仓库移除；`docs/index.html` 改为简洁的版本说明与下载引导页。桌面端不再维护第二套前端，只围绕 DSH 原生界面持续优化。

## 版本更新（保姆级教程）

**用户不需要卸载重装、不需要手动迁移任何数据。** 直接双击新版安装包覆盖即可：

1. **判断是否需要更新**：打开软件看顶部版本号，或到 Releases 查看最新版本。
2. **下载最新版安装包**：下载最新的 `KKGo-Setup-x.y.z.exe`（如提示未知发布者，点"仍要运行"）。
3. **直接双击运行新版安装包**：
   - 安装器 **AppId 固定不变**，同一个 AppId 重装 = 原地覆盖升级，不会变成第二个软件；
   - 安装向导会自动识别已安装并提示升级，一路下一步；
   - 安装位置、开机自启、桌面快捷方式、防火墙规则都会保留；
   - 全部数据（会话、配置、API 密钥，在数据目录里）原样保留。
4. **完成后启动**：服务与数据无缝衔接。

## 功能特性

- **桌面客户端（原生窗口）**：双击启动本地服务并弹出原生客户端窗口（WebView2 内核），窗口与任务栏统一 KK Go 应用图标；WebView2 运行时缺失时回退 Edge 应用窗口 / 默认浏览器。
- **顶部原生工具栏**：更新中心、刷新、重启服务、项目库、健康检查、设置；窗口最小化 / 最大化 / 关闭；125% DPI 下完整显示，极窄宽度自动切紧凑图标模式。
- **托盘常驻**：打开窗口 / 重启服务 / 停止服务 / 更改数据目录 / 开机自启开关 / 检查更新 / 打开数据目录 / 查看日志 / 关于 KK Go / 退出。
- **开机自启**：安装时可勾选，或托盘菜单随时开关（写入 HKCU 启动项，卸载自动清理）。
- **单实例守护**：重复点击不产生多进程；服务异常退出时托盘提示并可一键重启。
- **专用端口 18632**：与 dsh 命令行版/harness 的 3080 隔离，同机共存不冲突。
- **日志轮转与数据目录**：`.kkgo\desktop.log` 超 1MB 自动轮转（最多 `.1~.3`）；用户数据默认放非 C 盘的 `KK Go Data`，WebView2 缓存随数据目录走，路径强制绝对路径。

## 崩溃自愈 / 善后处理

桌面版按「出错能自己恢复」设计，构建与运行两条链都有兜底：

| 层面 | 机制 | 位置 |
|---|---|---|
| 服务进程崩溃 | 托盘监护到 `Exited` 后延迟自动重启，连续失败 5 次才停下并提示、不无限空转 | `Launcher.cs` `Service_Exited` |
| 服务启动慢 | 不设硬超时：首次加载插件慢时继续等待，150 / 300 秒各给一次托盘提示；就绪即开窗。接管已有端口但拿不到访问令牌时 15 秒给出「重启服务」处置入口 | `Launcher.cs` `BeginWaitAndOpen` |
| 重复启动 | 单实例互斥，第二个实例只通知已有实例开窗后退出 | `Launcher.cs` Mutex |
| 日志撑爆磁盘 | `desktop.log` 超 1MB 自动轮转，最多保留 `.1~.3` | `Launcher.cs` `Log/RotateLogs` |
| 运行时 content 崩溃 | 启动打包时对 rc.5 的裸 `content.some` 注入数组守卫；带语法自检，校验不过自动回滚，绝不落坏文件 | `patch-runtime.js` |
| 构建完整性 | 内核插件不足 5 个直接拒绝出包，避免交付残缺包 | `build.ps1` 第 4 步 |
| 升级遗留 | 自动清除历史虚构依赖 `dsh-plugin-suite` 与旧版 `fusion` 目录 | `build.ps1` 第 4 步 / `installer.iss` `[InstallDelete]` |

## 交付物

| 文件 | 说明 |
|---|---|
| `dist\KKGo-Setup-3.20.0.exe` | **最新正式安装包**（内置 Node 运行时 + dsh 内核 + 全部依赖 + 品牌层 + 更新中心 + 手机版 2.12.0 轻量 APK），GitHub Release 同步提供，带 `.sha256` 校验文件 |
| `dsh-plugin/kkgo-mobile-link/` | **DSH 手机连接插件源码**（`kkgo-dsh-mobile-link` 1.1.1，独立仓库 [schvinkk/kkgo-dsh-mobile-link](https://github.com/schvinkk/kkgo-dsh-mobile-link)；支持 DSH 0.2–0.4+ 自适应回退，零第三方运行时依赖；本目录 `npm run pack` 生成 `dist/kkgo-dsh-mobile-link-1.1.1.tgz`，GitHub Release 同步提供） |
| `app\KK Go.exe` | 托盘启动器 + 原生客户端窗口（无参=启动并打开窗口；`--startup`=静默常驻；`stop`=停止服务；`--shutdown`=彻底关闭） |
| `app\Microsoft.Web.WebView2.*.dll` + `WebView2Loader.dll` | WebView2 SDK（承载原生窗口，随包分发） |
| `app\runtime\node.exe` | 内置 Node.js v24.22.1 便携运行时（随包分发） |
| `app\dsh\` | `@deepseek-ai/dsh` 完整包 + 全部依赖（已裁剪 sourcemap 与非 Windows 预编译模块） |
| `app\profiles\web\` | web profile 模板（首次启动自动复制到用户数据目录） |
| `app\docs\` | 使用说明.md、更新记录.md、数字签名指南.md（随安装包分发） |
| `icon\whale.ico` | 多尺寸（16–256px）黑色鲸鱼图标 |
| `installer\installer.iss` | Inno Setup 安装脚本（中文向导、自定义目录、开机自启选项、卸载程序） |

## 桌面端和网页端的关系（一个内核，两种入口）

桌面客户端和浏览器访问**不是两套软件**，而是**同一个本地服务、同一份数据、同一套插件**的两种外壳：

- 桌面窗口是原生外壳（WebView2），打开的页面就是本地服务 `http://127.0.0.1:18632/?token=...` 提供的完整 DSH 原生界面；
- 浏览器打开同一地址看到一模一样的界面、会话、插件、配置与 API Key；
- 两边可来回切换，数据只有一份；区别只在桌面端多了原生窗口 + 鲸鱼图标 + 托盘常驻 + 开机自启。

## 工作方式

```
KK Go.exe
  ├─ 单实例互斥（重复启动 → 通知托盘实例打开窗口/退出）
  ├─ 确保数据目录（DSH_HOME，默认非 C 盘）下的 profiles\web 存在（缺失时从内置模板复制）
  ├─ 若 127.0.0.1:18632 已有服务 → 直接接管
  ├─ 否则后台启动 runtime\node.exe app\dsh\lib\bin.js --profile web --port 18632
  │     （日志 → desktop.log 轮转, PID → desktop.pid）
  ├─ 等待服务就绪（不设硬超时，就绪即开窗）→ 消息循环启动后弹出原生 WebView2 窗口（鲸鱼图标）
  └─ 托盘常驻：监护进程、重启/停止服务、开机自启开关、退出

KK Go.exe stop  → 停止服务并退出托盘
KK Go.exe --startup → 开机自启模式（只起服务+托盘，不弹窗口）
KK Go.exe --shutdown → 彻底关闭（杀托盘主进程 + dsh 服务整棵进程树；卸载器在删文件前调用）
```

用户数据（会话、配置、API 密钥）保存在数据目录（`DSH_HOME`，默认非 C 盘的 `KK Go Data`），卸载不删除。日志 / PID 放安装目录下 `.kkgo\`。

## KK Go 品牌层（与上游 dsh 的辨识度）

| 位置 | 作用 |
|---|---|
| `runtime/kkgo-brand/lib/client.js` | 自研客户端插件 `@deepseek-ai/dsh-client-ui-brand-kkgo`：品牌插槽（渐变 KK 徽标 + KK Go 字样）、HyperOS 浅/深色主题、**破甲工坊原生面板**、**全局 12px 滚动条与插件面板滚动修复**、原生设置入口 |
| `runtime/profiles/kkgo.patch.yml` | profile overlay：禁用上游 `ui-brand-official`，插入 KK Go 品牌插件 |
| `scripts/verify_brand.py` | 品牌运行时闸门：真起服务 → 断言 stdout 无 `did not activate` / `ERR_MODULE_NOT_FOUND` → 抓真正下发给浏览器的 HTML → 断言 boot 清单含 `ui-brand-kkgo`、不含 `ui-brand-official`、`<title>KK Go</title>` |
| `build.ps1` 第 4 步 | 把品牌包登记进 `app/dsh/package.json` 的 `dependencies` 并同步版本号 |

> **两个关键坑**：① 浏览器侧 factory 必须是 CommonJS 包装（`var module={exports:{}}; var exports=module.exports;` + `Symbol.toStringTag`），裸 ESM 会抛 `exports is not defined`；② 品牌层不能把 DSH 侧栏的 `scrollArea` 改成 `overflow:visible` 再把滚动挪到 `scrollRegion`——DSH 原生滚轮接力是写回 `scrollArea.scrollTop` 的，挪走之后侧栏滚轮会完全失效。v3.9.0 已恢复原生 `scrollArea` 滚动并仅重绘滚动条。

## WebView2 用户数据目录

`CoreWebView2Environment.CreateAsync(null, <数据目录>\WebView2, null)` —— 必须显式指定。数据目录默认放在非 C 盘的 `KK Go Data`，可托盘切换，不写可执行文件同级目录，避免卸载残留、Program Files 下无写权限、升级时缓存被当程序文件搬走。

## 重新构建

一键构建（需要网络，用于下载 Node 运行时与 Inno Setup 编译器）：

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1
```

分步命令（手动流程）：

1. 图标：`$env:NODE_PATH=<dsh 的 node_modules>; node scripts\make-icon.cjs`（生成 `icon\whale.ico`，并复制到 `app\whale.ico` 供托盘使用）
2. 运行时：下载 `https://nodejs.org/dist/v24.22.1/node-v24.22.1-win-x64.zip`，把 `node.exe` 与 `LICENSE` 放入 `app\runtime\`
3. dsh 包：`robocopy <全局 dsh 安装目录> app\dsh /E /XF *.map /XD darwin-arm64 darwin-x64 win32-arm64 linux-x64 linux-arm64 .cache .git`
4. 启动器 + 客户端窗口：`csc /nologo /target:winexe /optimize+ /platform:x64 /codepage:65001 /win32icon:icon\whale.ico /out:"app\KK Go.exe" /r:System.dll /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:"app\Microsoft.Web.WebView2.Core.dll" /r:"app\Microsoft.Web.WebView2.WinForms.dll" scripts\Launcher.cs scripts\DshClient.cs scripts\NativeLauncher.cs scripts\UiKit.cs scripts\UpdateCenter.cs`
5. 安装包：`ISCC.exe installer\installer.iss`（Inno Setup 6.7+，需 ChineseSimplified.isl）
6. **数字签名（正式发布前）**：`build.ps1` 末尾自动调用 `scripts\sign.ps1` 给 `app\KK Go.exe` 与 `dist\*.exe` 签名；`.sha256` 需按最终签名后的安装包重新生成

## 版本与注意事项

- 桌面版最新版本 **3.21.0**（内置 `@deepseek-ai/dsh` **0.2.2-rc.5** + 官方插件套件 + KK Go 品牌层 + 手机版 2.13.0 轻量 APK），Node 运行时 **v24.22.1**；安装包 `KKGo-Setup-3.21.0.exe` 见 [Releases](https://github.com/schvinkk/KK-GO-DSH-Desktop/releases/tag/v3.21.0)。
  - **DSH 手机连接插件 1.1.1（独立仓库）**：新增 `lib/compat.js` 跨内核兼容层，`engines.dsh: ">=0.2.0-0"` 不设上限；token 自动探测 `connection.authenticatedUrl`（0.2）→ `webserver/entry-url`（0.3+/0.4，兼容 Cordis 0.4 `emit` 签名并被动监听缓存）→ `remoteConnection.loginUrl()`；路由优先 `connection.fetch.register`，未来内核移除时自动回退 `webServer.register({ auth: 'required' })`，且回退路由严格 owner 准入（0.2 调 `connection.requestRejection`，0.3+ 只接受 owner Peer）；修复 `client.js` 向导卡片多余右括号导致面板无法加载的语法错误；在真实 DSH 0.4.0-rc.2 与 0.2.2-rc.5 安装并通过端到端与无头 Chromium 面板验证（0 控制台错误），21 项单测通过；已发布 [v1.1.1 Release](https://github.com/schvinkk/kkgo-dsh-mobile-link/releases/tag/v1.1.1) 并投稿 awesome-dsh-plugin、dshopen.org、dsplugin.app、dshmarketplace.dev。
  - **v3.22.0（手机 2.14.0 全设备自适应布局 + 页面字号调节）**：① 原生 600dp/840dp 断点 + 多窗口真实宽度：宽度 ≥600dp 自动切换左侧导航栏（78/88dp），`onConfigurationChanged` 原地重排导航、页面留白与子页面头部，不重建 Activity；② 原生页面动态留白与 880dp 内容列居中，卡片/列表行/快捷磁贴按宽屏加密度，全部弹窗限宽 560dp 居中（日志/图片 860dp）；③ DSH WebView 折叠屏 600–760dp 抽屉 320px/42vw、触屏热区 ≥40dp、761–1024dp 画布收紧、≥1024dp 三列、设置 640dp/目录 580dp/对话框 560dp 限宽，inject 实时同步 `kkgo-tablet`/`kkgo-wide`/`kkgo-landscape`；④ 设置页新增「对话页面字号」90–130% 五档即时生效并持久化；启动窗口背景改 `#F4F6FA` 去黑屏闪烁，`resizeableActivity=true`；⑤ 双包实测：离线 `KKGo-Mobile-2.14.0.apk` 345,909,804 B（SHA-256 `cbfa2a73…cda3e500`）、Lite `KKGo-Mobile-2.14.0-Lite.apk` 12,433,786 B（SHA-256 `48204bb7…2353f41`），均 versionCode 20 / 2.14.0，与 2.13.0 同签名（`f84bca2d…d330a9`）；契约测试 38/38、无头 Chromium 五档视口 13/13 通过；桌面响应式主题源码同步合入，桌面稳定安装包当前仍为 3.21.0。
  - **v3.21.0（手机 2.13.0 连接可靠性修复 + 桌面 3.21.0）**：① 手机扫码相机生命周期修复：切后台/锁屏/权限弹窗返回不再永久黑屏；新增手电筒、周期自动对焦、横竖屏实时纠偏、中心裁剪 + 双二值化回退；② 扫码页新增「从相册选二维码」离线解码（含反色兜底），相机不可用/权限被拒也能扫码；③ 相机被永久拒绝给出「去设置授权 / 从相册选二维码」弹窗；Android 10+ 剪贴板改为焦点恢复后延迟读取；④ URL 清洗支持大小写 scheme 与中英文尾部标点/括号、空 token 正确替换、loopback 按 host 精确判断；401/403 显示 token 过期引导页而非白板，并修复错误页后状态点仍变绿；⑤ 双包实测：离线 `KKGo-Mobile-2.13.0.apk` 345,938,476 B（SHA-256 `1151c376…36d8e098`）、Lite `KKGo-Mobile-2.13.0-Lite.apk` 12,462,458 B（SHA-256 `77fca8a8…21f74a0c`），均 versionCode 19 / 2.13.0；桌面 `KKGo-Setup-3.21.0.exe` 374,796,136 B（SHA-256 `40ae25612a98d81eba839bbc3d211872ae8c0317faf90ad2c6d549e37701f9ea`，Authenticode Valid），内嵌手机 2.13.0 轻量 APK。
  - **v3.20.0（手机 2.12.0 + DSH 插件 1.0.0）**：① 新增 `dsh-plugin/kkgo-mobile-link`（npm 包 `kkgo-dsh-mobile-link` 1.0.0，DSH 0.2.x bundle + client）：宿主内起本地局域网/组网反向代理（HTTP + WebSocket，默认端口 18633 自动顺延 18633–18652，按网卡独立绑定不监听 0.0.0.0），仅 owner 可访问 `/api/kkgo-mobile/*` 状态/配置/重检/重启/二维码接口；侧栏「手机连接」面板给出带当前 DSH token 的地址、离线 SVG 二维码、多网卡选择、端口设置与启停。已真实安装进 DSH 0.2.2-rc.5 并通过端到端验证（经桥接加载 DSH 首页 200、状态接口运行中、二维码有效、匿名 401、无头 Chromium 面板可用无控制台报错），7 项单测通过；② 手机 2.12.0：远程连接新增扫一扫（Camera + ZXing 离线解码）与剪贴板地址识别、手动 token 折叠；引擎中心状态总览去大卡片边框、运行态隐藏重复大标题、首页运行态收起说明、模式切换 34dp / 对话顶栏 32dp / 底栏按钮再收紧；③ 双包实测：离线 `KKGo-Mobile-2.12.0.apk` 345,901,612 B（SHA-256 `315a52f0…a1403644`）、Lite `KKGo-Mobile-2.12.0-Lite.apk` 12,425,594 B（SHA-256 `96bcf441…7dbd237693`），均 versionCode 18；桌面 `KKGo-Setup-3.20.0.exe` 374,759,728 B（SHA-256 `450a2f6e…aeb62d74`，Authenticode Valid），内嵌 Lite APK。
  - **v3.19.0（手机 2.11.0）**：手机原生 UI 做「轻量无框」密度重做——全局面边距 20→12dp、卡片圆角 20→14dp/内边距 16→12dp/描边变浅阴影变轻；「正在运行/运行中」大底框胶囊改为「● 运行中」纯文字；`127.0.0.1:18632` 大地址框改为引擎卡右上角 10.5sp 文字、运行态副标题不再重复端口；对话页原生顶栏 50→34dp（状态点 + KK Go + 3 个 30dp 图标，点击「KK Go」弹出脱敏连接状态面板可复制地址/刷新/跳引擎中心）；底栏约 46dp；首页快捷入口改 4 列×2 行紧凑磁贴；引擎中心/文件/设置/备份/终端/破甲工坊/Shizuku/诊断及所有弹窗（含破甲工坊编辑器）统一收紧行高、徽章、按钮与圆角。新增真实功能：文件页当前目录搜索 + 名称/修改时间↓/大小↓排序 + 点按/长按管理菜单（文本/图片预览、导出到下载/KKGo、复制路径、重命名、删除二次确认与 canonical path 递归防护）；最近连接地址胶囊（最多 4 条，点击回填、长按移除，只存私有 prefs）；连接状态弹窗。完整离线 APK 345,631,276 B（SHA-256 `23a855b9…0c31fa`）、Lite 12,155,258 B（SHA-256 `67b3d477…e3a67a`），均 versionCode 17 / 2.11.0；离线包 tar.gz 流式校验 ZIP_STORED 且 size/SHA-256 与 runtime.json 一致，主题/注入哈希一致；Java 源码无 TODO/空点击监听。
  - **v3.18.1（手机 2.10.0）**：① **完整离线版 APK** `KKGo-Mobile-2.10.0.apk`（约 330 MB，versionCode 16）把瘦身基础系统（123.5 MB）与 DSH 0.2.2-rc.5 / Node v24.22.1 内核（210 MB）以 tar.gz 原样存入 APK assets，首次启动由 `RuntimeStore` 直接从安装包释放到本地并做 SHA-256 校验后断点续解，**全程零联网**；另提供 `KKGo-Mobile-2.10.0-Lite.apk`（约 11.6 MB）保留按需下载。圆桌评审（开发者 / 产品经理 / 用户 / 开源标杆）结论：对标 dsh-Go 的「单 APK 内置运行时、安装后本地装环境」作为默认主包，同时保留轻量包给流量/存储敏感用户，不把 334 MB 下载留给首次启动。② **UI 逐项修复并真页复验**：恢复原生鲸鱼/单行标题/预览版徽标与 1px 输入卡；顶栏 44px 防溢出；移除压扁「标准模式」的宽度限制；侧栏 `.hHd-Xa_root[role="dialog"]` 贴边全高不再被通用弹窗规则误伤；删除误关用户侧栏的 1.5 秒自动收起定时器；目录选择器改底部单列抽屉 + 四按钮单行 + 空目录提示；插件/自动化整页面板顶部 44px 让位；插件说明多行换行；设置四标签 2×2 网格；隐藏窄屏无反馈右侧栏按钮与触屏悬浮 tooltip。以上在真实 DSH 0.2.2-rc.5 网页 390×844 视口用真实指针与文字输入逐页验证。③ **原生侧静态审计**：四 Tab、引擎中心、文件、备份、终端、破甲工坊、Shizuku、诊断、更新、深链均有真实实现与调用点，无 TODO/占位空按钮；无 Android 真机边界如实标注。
  - **v3.18.0**：手机版 2.9.0 轻量重构——APK 526 MB → 约 12 MB；基础系统瘦身 304 MB → 123.5 MB 且解压条目 76,500 → 10,989；首次按需下载支持 `.part` 断点续传、HTTP Range 多镜像与 SHA-256 校验；解压 journal 断点续解 + 前台服务/WakeLock/START_STICKY 保活，切后台/被系统杀掉后可继续，不再从零重来；内核独立目录，支持在引擎页自主检查更新、切换、回退（DSH 0.2.2-rc.5 / Node v24.22.1 与桌面同步）；目录选择器新增原生 SAF「从手机存储选择任意文件夹」，支持内部存储/SD 卡并自动重启引擎重新挂载 `/sdcard`；修复新会话按钮巨大双层框、侧栏大白卡、目录双栏挤压等移动端 UI 问题。桌面 3.18.0 内嵌轻量 APK，安装包由 885 MB 降到 **357.1 MB**（Authenticode Valid，SHA-256 `da4defbe…6720d7`）。iOS/鸿蒙调研与架构方案见 `docs/platforms/ios-harmonyos-research.md`（需 macOS/鸿蒙工具链，本机不造假包）。
  - **v3.17.0**：手机版 2.8.0 把网页内核统一为强制浅色（移除暗色规则 + MutationObserver/matchMedia 拦截 DSH ThemePresenter 回写 `data-ds-dark-theme`），KK Go 品牌/首页标题/图标在平板与横屏大屏全宽生效；内置运行时升级为 DSH 0.2.2-rc.5 + Node v24.22.1（与桌面端同步），就绪标记 v5 自动重解压，APK 约 526 MB；桌面壳版本同步并内置新 APK。
  - **v3.16.0**：把圆桌评审的剩余 P0/P1 全部落地——桌面端 `stop` 写入短期停服标记，托盘不再把已停服务自愈拉起并退出；PID 杀进程校验本安装目录 `runtime\node.exe`，绝不误杀其他进程；接管已有端口真正能打开窗口（拿不到 token 时 15 秒给处置入口）；自动更新临时目录迁至安装目录 `.kkgo\update-cache`，校验安装包名/HTTPS 地址/下载长度，批处理检查安装器退出码；Node 运行时安装前核对官方 `SHASUMS256.txt`；内核升级校验 semver 版本号防命令注入；WebView2 初始化超时/失败可靠回退默认浏览器；禁用网页桥 `runShell`/`http`；手机访问桥改为只绑定当前局域网 IP（无局域网地址退回 127.0.0.1），防火墙规则拆分为「本机回环」与「专用/域网络本地子网」两条，公共 Wi-Fi 不再放行，升级会清理旧宽泛规则。手机版 2.7.0 同步修复 JS Bridge 权限、Shizuku 超时清理与退出码、自动备份触发窗口等。
  - **v3.15.0**：把 3.14 工作树的桌面端修复正式编入安装包——自动更新强制 fail-closed（SHA-256 缺失、拉取失败、格式非法或不一致一律中止并删除已下载安装包）；破甲工坊导出统一跨端对象格式（`kkgo-armor`），导入兼容旧版裸数组与新版对象并合并收藏，与手机版 2.6.0 双向互通；安装包内置 `KKGo-Mobile-2.6.0.apk`（破甲工坊 / Shizuku 高级权限 / 跨端互通 / 安全加固）。
  - **v3.11.0**：新增「Node.js 运行时」独立升级/切换/回退（与 DSH 内核解耦、切换前兼容性自检）；手机版 v2.1.0 内置真实本机引擎（Ubuntu + Node + DSH + proot），支持本机运行 + 连接电脑双模式。
- **v3.10.0**：免费模型插件开箱即用（内置 24 个插件模板：Our Free Model / TokenBank / XD Pool / WorkBuddy / NVIDIA NIM / 灵犀·Tabbit / 小开 Token 银行 等）；新增原生 Android 手机版 APK + 托盘一键「手机访问」局域网桥；精选插件页与首启文案同步更新。
- **v3.9.1**：底部输入区彻底解锁——移除写死的 660px 宽度，输入卡跟随窗口自适应居中/收窄；模型胶囊放宽到 `min(340px, 46vw)` 完整显示模型名与强度（「极高/高/中/低」不再被挤没）；工具行支持自动换行；token-saver 胶囊收成单行 22px 并与状态条互不重叠；修复输入区盒模型溢出导致的横向滚动条；安装脚本自动注入版本号。
  - **v3.9.0**：只保留 DSH 原生界面，彻底移除融合工作台/双模式；新增破甲工坊原生面板（14 条提示词、9 分类、搜索/收藏/自定义/导入导出、一键填入当前会话）；修复侧栏滚轮失效与滚动条太细（恢复原生 `scrollArea` 滚动 + 12px 命中热区/6px 圆条）；修复第三方插件面板（灵犀/Tabbit、模型网关、NVIDIA 模型等）被父容器裁切无法滚动的问题；修复模型网关插件侧栏崩溃与撑爆；125% DPI 工具栏紧凑模式与窗口钳制居中；覆盖安装自动清理旧 `fusion` 目录。
  - **v3.8.0**：侧栏精简、首页紧凑化、插件页置顶共用中心、模型选择器虚拟化、构建期签名修复（该版本的融合工作台已在 v3.9.0 移除）。
  - **v3.7.x**：插件中心一键进原生 DSH（SameSite Cookie 修复）；DSH 插件模型自动共用；修复 HTTP 桥接与 C 盘缓存重定向。
  - **v3.2.0 · Aurora 极光版**：全新应用图标、Aurora 主题、更新中心、项目库、精选插件。更早记录见 `app/docs/更新记录.md`。
- 仅支持 **Windows 10/11 x64**（安装器 `x64compatible` + `MinVersion=10.0`），无需管理员权限。
- 客户端窗口需 WebView2 运行时（Win10/11 自带或随 Edge 安装），缺失时自动回退浏览器。
- 安装包已做代码签名（自签证书 `KK Go Code Signing`，`sign.ps1` 自动生成）；跨机首次安装仍可能提示"未知发布者"，点"仍要运行"即可。
- 端口默认 **18632**（可用环境变量 `DSH_PORT` 覆盖）；`DSH_NO_OPEN=1` 让启动器不弹客户端窗口（自动化验证用）。

## 命令行版启动（非桌面安装包）

如果你使用命令行直接启动内核，可执行：

```batch
dsh web --host 127.0.0.1 --port 3080
```

**不要执行 `npx @deepseek-ai/dsh web`**：npx 会在临时目录解析 dsh，无法找到全局安装时已配置好的 profile 与插件，从而报 `cannot resolve profile bundle` 错误。
