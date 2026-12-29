# KK Go 桌面版 — 打包工程

> DSH 内核 Windows 桌面客户端打包工程，内置 Node.js 运行时与全部依赖，普通用户可直接安装使用。
> DSH kernel Windows desktop client packaging project with built-in Node.js runtime and all dependencies; ready for regular users to install and use.

---

# KK Go 桌面版 — 打包工程

把 dsh 内核（`@deepseek-ai/dsh`）封装成**普通用户可直接安装使用的
Windows 桌面客户端安装包**，与手机端 dsh-Go 同属一套「KK Go」品牌：安装包自带
Node.js 运行时与全部依赖，无需用户安装任何开发环境；内置黑色鲸鱼图标（由
`scripts/make-icon.cjs` 零依赖生成）。

> **v3.0.0 补全说明**：本仓库此前只有构建脚本、没有任何打包源文件，是个无法构建的
> 空壳。现已补齐全部缺失文件（`scripts/Launcher.cs`、`scripts/DshClient.cs`、
> `scripts/app.manifest`、`scripts/make-icon.cjs`、`icon/whale.ico`、
> `installer/installer.iss`、`app/docs/数字签名指南.md`），并在 `build.ps1` 中移除了
> 指向虚构插件包的依赖（那是启动即崩溃的根源）。现在可以真正打包出安装包。

## v3.8.0 更新：界面减法与小白化 · 手机文案纠正 · 启动/加载修复

- **侧栏精简**：常用 4 项（对话 / 工作区与终端 / 模型与 API / 内置与插件）+「⋯ 更多功能」折叠（任务看板 / 智能体 / MCP 与连接器 / 提示词库，带角标且进入时自动展开），系统组只留设置。
- **首页紧凑化**：缩小 Logo/标题/说明/能力卡片占位，输入区不再挤压首屏；桌面未授权工作区时提供「📁 可选：授权一个工作区文件夹」与可点击的页头工作区按钮。
- **手机文案纠正**：手机 PWA 说明改为「填入自己的模型 API 或导入桌面端备份即可使用全部内置功能」，不再误称已自动接入本机 DSH；桌面端保留「✅ 直接可用」状态条。
- **插件页置顶共用中心**：进入即显示 DSH 插件共用中心（已装插件 / 已接入模型 / 网关状态），插件列表立即渲染，不再等网关 20 秒超时；内置 8 卡全部可点。
- **启动修复**：旧版持久化的 native 视图自动回到对话；`?action=native` 桌面端直接切顶层原生 DSH。
- **328+ 模型选择器提速**：默认只渲染前 80 个，输入关键词搜索全部。
- **构建期签名修复**：`sign.ps1` 改用 .NET X509Store 读取证书，并在子进程显式加载系统 Security 模块，解决子进程找不到 `Cert:` 驱动器 / 无法加载 `Set-AuthenticodeSignature` 导致 `app\KK Go.exe` 未签名的问题（构建日志 9/9 签名成功）。

## v3.7.1 修复：插件中心一键进原生 · 小白首屏直达可用

- 「打开使用 / 打开原生插件中心」改为同窗口直接切顶层原生 DSH（修复 SameSite=Lax Cookie 跨站 iframe 被拦截导致认证失败的问题），插件登录 / 余额 / 插件市场 / 自动化全部可用，顶部胶囊一键切回融合。
- 首页在已自动接入模型时显示「✅ 直接可用」状态条（当前模型 + DSH 共用模型数），新手无需配置即可开聊。
- 模型搜索占位与手机宽度适配。

## v3.7.0 新特性：插件真共用 · 模型直连 · 内置能力全可用

- **DSH 插件模型自动共用**：自动读取本机 DSH 模型网关（`profiles/web/.env`），把已安装插件（TokenBank / NVIDIA / 灵犀·Tabbit / XD Pool / 免费模型 等）聚合的模型（实测 326 个）同步进融合工作台，自动选为当前模型；服务启动慢时自动重试；模型切换支持搜索全部模型。
- **原生插件中心**：融合工作台内嵌完整原生 DSH 前端（带最新 token），插件自带的登录 / 余额 / 插件市场 / 自动化 / 模型面板全部可直接使用，和原生模式一致。
- **8 项内置能力全部可点击**：卡片直接进入对应功能页；PWA 卡片提供手机安装指引。
- **修复 HTTP 桥接致命 bug**（`HttpWebResponse` 提前释放导致所有真实网络请求抛「无法访问已释放的对象」）；修复工具栏设置按钮无响应；修复清空数据不清理工作区授权。
- **C 盘减负**：DSH 服务及子进程的 TEMP、npm/uv/pip 缓存、Playwright/Puppeteer/HF/Torch 缓存全部重定向到 `DSH_HOME\cache`（默认 D 盘）；同时清理了 C 盘可安全删除的历史缓存与旧安装临时目录（实测 C 盘可用空间 16.2 GB → 18.6 GB，其余占用为全局 npm / uv 工具硬链接文件，删缓存不会释放）。

## v3.6.0 新特性：UI/UX 深度适配与打磨

- **高 DPI 全缩放**：无边框工具栏（品牌、文字、模式胶囊、功能按钮、窗口按钮、内边距）随系统 DPI 等比缩放，默认窗口按 DPI 自适应并限制在屏幕工作区；125% 缩放下实测 1725×1040 布局正常、文字清晰。
- **移动端真适配**：390 / 320 宽度无横向溢出；底部固定输入区 + 5 格导航安全区适配；触控目标 40–52px；输入框 16px 防 iOS 放大；移动端设置项与弹窗自动换行铺满。
- **体验修复**：未连接模型引导、桌面端侧栏可收起、侧栏导航紧凑不再截断、审批弹窗关闭不再卡死、最近对话嵌套按钮修复、工作区授权重启自动恢复、终端中文输出 UTF-8/GBK 智能解码。
- 手机 PWA 与桌面融合工作台共用同一套 `docs/` 源码；GitHub Pages 发布地址：`https://schvinkk.github.io/KK-GO-DSH-Desktop/`。

## v3.5.0 新特性：原生 × 融合双模式 + 移动版

- **一体化无边框窗口**：自绘标题栏与工具栏融合，去掉系统标题栏/双层边框，模式切换、窗口按钮同排，窗口可拖动缩放。
- **KK Fusion 融合工作台**：一键从原生 DSH 切换到融合工作台（`docs/` 目录，随安装包内置）。把 Claude Code / Codex / Grok / WorkBuddy / Muse 的能力融进一套界面：多模型 API / OAuth 授权、6 大智能体预设、本地文件与终端工具、MCP 客户端（Bearer / OAuth 2.0 PKCE）、任务看板、提示词库、工作区编辑与终端。
- **内置核心能力**：模型中心、MCP 客户端、编码工具、任务看板、提示词库、文件/终端工作区全部随客户端发布，不依赖 DSH 插件市场，也不受内核升级影响；切回原生 DSH 后仍完整兼容原有 DSH 插件。
- **移动版 PWA**：`docs/` 同时是响应式移动端应用（manifest + Service Worker + 离线壳 + 安全区/触控适配），通过 HTTPS 访问即可「添加到主屏幕」安装使用。GitHub Pages 发布地址：`https://schvinkk.github.io/KK-GO-DSH-Desktop/`。
- **安全**：严格 CSP、全部输出转义、工作区路径越界校验、工具调用审批（每次询问 / 读写分级 / 完全自动）；密钥仅保存在本机；Service Worker 不缓存 API 数据。

## 开箱即用：内置能力清单（不用你自己装任何插件）

**核心卖点**：这个安装包**已经把 dsh 内核的全部常用官方能力内置好了**。用户下载、安装、双击打开，
只要在「设置 → 模型」里填上自己的大模型（DeepSeek / OpenAI 兼容 / Anthropic / Gemini 等）的 API Key，
下面这些功能**全部直接可用，无需再去开源平台找插件安装、无需任何开发环境**。

内置能力（来自内核 `standard` preset + 品牌层，随包分发，启动即激活）：

| 类别 | 内置能力 | 说明 |
|---|---|---|
| 对话与人格 | 角色人设（persona）、Agent 指令（agent-instructions）、时间上下文（time-context） | 开箱即对话 |
| 终端执行 | PowerShell（Windows 上启用）、Bash（非 Windows 启用） | 能跑命令 |
| 文件 | 读写/编辑文件（tool-fs）、文件搜索（tool-fs-search） | 操作本机文件 |
| 任务与计划 | 定时任务（tool-jobs）、日程（tool-schedule）、目标（command-goal / tool-goal）、规划模式（plan-mode） | 长任务、计划 |
| 技能 | 技能加载（tool-skill）、文件系统技能（skill-filesystem） | 内置 skills |
| 上下文管理 | 自动压缩（compaction-basic / command-compact / tool-result-pruner） | 长对话不爆上下文 |
| 子代理/工作流 | 子代理控制、子代理（spawn/fork）、workflow（tool-workflow / workflow-ptc） | 多代理协作 |
| 交互 | 提问（tool-ask-user）、待办（tool-todo）、展示结果（present） | 交互式协作 |
| 联网 | 网页获取 + 搜索（tool-web） | 联网查资料 |
| 办公 | 办公文档（tool-office） | 处理文档 |
| 插件管理 | 插件管理器（tool-plugin-manager） | 在界面内按需管理插件 |

> 也就是说：**下载这个安装包 = 已经装好了上面整套能力**。用户唯一要做的就是配置自己的大模型。
> 想要更多/第三方插件时，可在软件内的「插件管理」里安装，不是必须的。

## 版本更新（保姆级教程）

**用户不需要卸载重装、不需要手动迁移任何数据。** 只要版本比当前旧，按下面做即可，
整个过程和装普通软件一样，直接**覆盖**在原来上面：

1. **判断是否需要更新**：打开软件，托盘右键 → 「关于」，或看安装目录 `docs` 里的版本号；
   如果你手上的版本号比 GitHub 最新版（见本页「交付物」里的 `dist\KKGo-Setup-x.y.z.exe`）小，就更新。
2. **下载最新版安装包**：到本仓库 Releases / 下载页，下载最新的 `KKGo-Setup-x.y.z.exe`。
   （若浏览器提示"未知发布者/没有通过安全验证"，点"仍要运行"即可，见下方「数字签名」说明。）
3. **直接双击运行新版安装包**：
   - 安装器 **AppId 固定不变**，因此**同一个 AppId 重装 = 原地覆盖升级**，
     直接盖在你已安装的版本上，**不会变成第二个软件**；
   - 安装向导会**自动识别到已安装**并提示"检测到已安装，是否升级"，一路点"下一步"即可；
   - **安装位置、开机自启、桌面快捷方式、防火墙规则都会保留**；
   - 你的全部数据（会话、配置、API 密钥，在数据目录里）**原样保留**，升级后登录态不变。
4. **完成后点"立即启动"**：服务与数据无缝衔接，秒开。

> 一句话记住：**新版安装包直接双击 → 选"升级/下一步" → 数据自动保留 → 完事。** 老版本自动被覆盖。

## 功能特性

- **桌面客户端（原生窗口）**：双击图标启动本地服务并弹出**原生客户端窗口**
  （系统 WebView2 内核，无浏览器外壳），窗口与任务栏**统一黑色鲸鱼图标**；
  WebView2 运行时缺失时回退到带鲸鱼图标的 Edge 应用窗口 / 默认浏览器
- **托盘常驻**：启动后系统托盘常驻黑色鲸鱼图标 —— 打开窗口 / 重启服务 /
  停止服务释放内存 / 更改数据目录 / 开机自启开关 / 检查更新 / 打开数据目录 /
  查看日志 / 关于 KK Go / 退出（完整功能，不是精简版）
- **开机自启**：安装时可勾选，或托盘菜单随时开关（写入 HKCU 启动项，卸载自动清理）
- **自定义安装目录**：安装向导可自由选择目录（默认用户目录，无需管理员权限）
- **单实例守护**：重复点击不产生多进程；服务异常退出时托盘提示并可一键重启
- **专用端口 18632**：与 dsh 命令行版/harness 的 3080 隔离，同机共存不冲突
- **日志轮转**：安装目录下 `.kkgo\desktop.log` 超 1MB 自动轮转，不占磁盘；用户数据默认放**非 C 盘**（安装目录下的 `KK Go Data`，或 `D:\KK Go Data` 等），托盘「更改数据目录」可自选任意盘。WebViews 缓存随数据目录走，路径强制绝对路径，绝不占 C 盘、绝不给浏览器相对路径
- **性能友好**：托盘进程 BelowNormal 优先级不抢资源；常驻内存约 175MB；
  冷启动约 5–10s、热启动 3–6s、常驻后客户端**秒开**

## 崩溃自愈 / 善后处理

桌面版按「出错能自己恢复」设计，构建与运行两条链都有兜底：

| 层面 | 机制 | 位置 |
|---|---|---|
| 服务进程崩溃 | 托盘监护到 `Exited` 后延迟自动重启，连续失败 5 次才停下并提示、不无限空转 | `Launcher.cs` `Service_Exited` |
| 服务启动超时 | 就绪等待上限 150 秒，超时气泡提示，不卡死 | `Launcher.cs` `BeginWaitAndOpen` |
| 重复启动 | 单实例互斥，第二个实例只通知已有实例开窗后退出 | `Launcher.cs` Mutex |
| 日志撑爆磁盘 | `desktop.log` 超 1MB 自动轮转，最多保留 `.1~.3` | `Launcher.cs` `Log/RotateLogs` |
| 运行时 content 崩溃 | 启动打包时对 rc.5 的裸 `content.some` 注入数组守卫；带语法自检，校验不过自动回滚，绝不落坏文件 | `patch-runtime.js` |
| 构建完整性 | 内核插件不足 5 个直接拒绝出包，避免交付残缺包 | `build.ps1` 第 4 步 |
| 升级遗留 | 自动清除历史虚构依赖 `dsh-plugin-suite`，避免升级后仍带崩溃源 | `build.ps1` 第 4 步 |

> 自愈原则：任何单点失败都只 `SKIP`/回滚并以 0 退出，绝不因补丁或日志问题反过来把客户端弄崩。

## 交付物

| 文件 | 说明 |
|---|---|
| `dist\KKGo-Setup-3.8.0.exe` | **最新正式安装包**（内置 Node 运行时 + dsh 内核 + 全部依赖 + 品牌层 + 更新中心），发给用户直接安装。GitHub Release 同步提供，带 `.sha256` 校验文件 |
| `start-dsh-3080.bat` | 命令行/PWA 版启动脚本：用**全局 `dsh web`** 启动 3080 端口，避免 `npx` 导致的 profile bundle 解析失败 |
| `app\KK Go.exe` | 托盘启动器 + 原生客户端窗口（无参=启动并打开窗口；`--startup`=静默常驻；`stop`=停止服务；`--shutdown`=彻底关闭） |
| `app\Microsoft.Web.WebView2.*.dll` + `WebView2Loader.dll` | WebView2 SDK（承载原生窗口，随包分发） |
| `app\runtime\node.exe` | 内置 Node.js v24.22.1 便携运行时（随包分发） |
| `app\dsh\` | `@deepseek-ai/dsh` 完整包 + 全部依赖（已裁剪 sourcemap 与非 Windows 预编译模块） |
| `app\profiles\web\` | web profile 模板（首次启动自动复制到用户数据目录） |
| `app\docs\` | 使用说明.md、数字签名指南.md（随安装包分发） |
| `icon\whale.ico` | 多尺寸（16–256px）黑色鲸鱼图标 |
| `installer\installer.iss` | Inno Setup 安装脚本（中文向导、自定义目录、开机自启选项、卸载程序） |

## 桌面端和网页端的关系（一个内核，两种入口）

**理解本项目的关键**：桌面客户端和浏览器网页端**不是两套软件**，而是**同一个本地服务、
同一份数据、同一套插件**的两种外壳：

- 桌面窗口是原生外壳（WebView2），打开的页面就是本地服务
  `http://127.0.0.1:18632/?token=...` 提供的**完整 KK Go 界面**；
- 浏览器打开同一地址看到的是**一模一样的界面、会话、插件** —— 同一个服务供页面，
  功能/插件/会话/配置/API Key **完全联通、实时同步**；
- 两边**可来回切换**：桌面聊一半去浏览器接着聊，反之亦然，数据只有一份；
- 区别只在**外壳**：桌面端多了原生窗口 + 鲸鱼图标 + 托盘常驻 + 开机自启，浏览器端就是个标签页。
  内核能力完全相同，**没有任何阉割**。

> 用户那套「自己的框架界面」就是 dsh 内核提供的完整界面，桌面版只是给它套了个原生窗口。

## 工作方式

```
KK Go.exe
  ├─ 单实例互斥（重复启动 → 通知托盘实例打开窗口/退出）
  ├─ 确保数据目录（DSH_HOME，默认非 C 盘）下的 profiles\web 存在（缺失时从内置模板复制）
  ├─ 若 127.0.0.1:18632 已有服务 → 直接接管
  ├─ 否则后台启动 runtime\node.exe app\dsh\lib\bin.js --profile web --port 18632
  │     （日志 → desktop.log 轮转, PID → desktop.pid）
  ├─ 等待服务就绪（最多 150 秒）→ 消息循环启动后弹出原生 WebView2 窗口（鲸鱼图标）
  └─ 托盘常驻：监护进程、重启/停止服务、开机自启开关、退出

KK Go.exe stop  → 停止服务并退出托盘（开始菜单快捷方式）
KK Go.exe --startup → 开机自启模式（只起服务+托盘，不弹窗口）
KK Go.exe --shutdown → 彻底关闭（杀托盘主进程 + dsh 服务整棵进程树；卸载器在删文件前调用）
```

> **`--shutdown` 为什么必须有**：dsh 服务是独立的 `node.exe` 子进程，会一直持有
> `<安装目录>\runtime\node.exe` 的文件句柄。不先杀掉它，Inno 卸载时就删不掉这个
> 93MB 的核心文件，用户看到的"卸载"就变成"卸载一半"。安装器的 `[UninstallRun]`
> 会在删文件前调用 `--shutdown`，配合 `[Setup] CloseApplications=yes` 双保险。

用户数据（会话、配置、API 密钥）保存在**数据目录**（`DSH_HOME`，默认放**非 C 盘**的 `KK Go Data`，可托盘右键「更改数据目录」改到任意盘），卸载不删除。
日志 / PID 放安装目录下 `.kkgo\`（`desktop.log` / `desktop.pid`）。

## KK Go 品牌层（与上游 dsh 的辨识度）

| 位置 | 作用 |
|---|---|
| `runtime/kkgo-brand/` | 自研客户端插件 `@deepseek-ai/dsh-client-ui-brand-kkgo`，通过 `sidebar.brand.mark` / `sidebar.brand.name` 两个插槽渲染「渐变 KK 徽标 + KK Go 字样」 |
| `runtime/profiles/kkgo.patch.yml` | profile overlay：禁用上游 `ui-brand-official`，插入 KK Go 品牌插件 |
| `scripts/verify_brand.py` | **品牌运行时闸门**：真起服务 → 断言 stdout 无 `did not activate` / `ERR_MODULE_NOT_FOUND` → 抓真正下发给浏览器的 HTML → 断言 boot 清单含 `ui-brand-kkgo`、不含 `ui-brand-official`、`<title>KK Go</title>`。闸门不过，构建直接失败 |
| `build.ps1` 第 4 步 | 把品牌包登记进 `app/dsh/package.json` 的 `dependencies`（**必须**——否则 dsh 的包解析双域机制收不到它，浏览器侧直接 `ERR_MODULE_NOT_FOUND`） |

> **浏览器侧 factory 必须是 CommonJS 包装**：官方写法是
> `var module={exports:{}}; var exports=module.exports;` +
> `Object.defineProperty(exports, Symbol.toStringTag, {value:'Module'})`。
> 直接写裸 ESM 会抛 `exports is not defined`，整个侧边栏品牌区空白。

## WebView2 用户数据目录

`CoreWebView2Environment.CreateAsync(null, %LOCALAPPDATA%\KK Go\WebView2, null)` —— **必须显式指定**。
不指定时 WebView2 默认写在**可执行文件同级目录**（`<安装目录>\KK Go.exe.WebView2`），
后果有三：卸载后残留一整个浏览器缓存目录；装到 Program Files 时没有写权限导致 WebView2 起不来；
和程序文件混在一起，升级时被当成程序文件一起搬走。

## 重新构建

一键构建（需要网络，用于下载 Node 运行时与 Inno Setup 编译器）：

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1
```

分步命令（手动流程）：
1. 图标：`$env:NODE_PATH=<dsh 的 node_modules>; node scripts\make-icon.cjs`
   （生成 `icon\whale.ico`，并复制到 `app\whale.ico` 供托盘使用）
2. 运行时：下载 `https://nodejs.org/dist/v24.22.1/node-v24.22.1-win-x64.zip`，
   把 `node.exe` 与 `LICENSE` 放入 `app\runtime\`
3. dsh 包：`robocopy <全局 dsh 安装目录> app\dsh /E /XF *.map /XD darwin-arm64 darwin-x64 win32-arm64 linux-x64 linux-arm64 .cache .git`
4. 启动器 + 客户端窗口：`csc /nologo /target:winexe /optimize+ /platform:x64 /codepage:65001
   /win32icon:icon\whale.ico /out:"app\KK Go.exe"
   /r:System.dll /r:System.Windows.Forms.dll /r:System.Drawing.dll
   /r:"app\Microsoft.Web.WebView2.Core.dll" /r:"app\Microsoft.Web.WebView2.WinForms.dll"
   scripts\Launcher.cs scripts\DshClient.cs`
   （WebView2 SDK 从 NuGet 的 `Microsoft.Web.WebView2` 包提取 net462 三个 DLL 放入 app 根目录）
5. 安装包：`ISCC.exe installer\installer.iss`（Inno Setup 6.7+，需 ChineseSimplified.isl）
6. **数字签名（正式发布前）**：见 `app\docs\数字签名指南.md` —— 先签
   `KK Go.exe` 再编译安装包，最后签安装包

## 版本与注意事项

- 桌面版版本 **3.2.0 · Aurora 极光版**（内置 `@deepseek-ai/dsh` **0.2.2-rc.5** + 官方插件套件 + KK Go Aurora 品牌主题），Node 运行时 **v24.22.1**
  - **v3.2.0 大更新**：① 全新二次元应用图标（替换旧黑鱼图标，exe/托盘/安装器/Web favicon 同步）；② Aurora 极光主题重做整个界面 + 原生窗口顶部工具条/深色标题栏/托盘菜单；③ 全新「更新中心」：软件更新检查、内核升级（内置 npm 暂存安装+自动打补丁+启动验证+失败自动回滚）、我的项目库（自有仓库最新 Release 与 NEW 提醒）、精选插件（23 个第三方插件一键补装）、更新记录；④ 修复重启服务/刷新界面失效、EADDRINUSE、config-manager js-yaml 覆写崩溃、停止残留 node 进程。详见 `app/docs/更新记录.md`。
  - **v3.1.8 修复**：补齐代码签名脚本 `sign.ps1`（自签证书 `CN=KK Go Code Signing`，打包前签 `KK Go.exe`、出包后签安装包，本机受信任、签名状态 Valid）；功能与 v3.1.7 相同（插件市场兼容性 + pnpm store / cordis 自愈）。
  - **v3.1.7 修复**：① 插件市场「拒绝安装/更新」根因 —— pp\dsh\package.json 的 version 曾被写成 KK Go 应用版本（3.1.5），被市场当成宿主内核版本拒绝所有 ngines.dsh <0.3.0 的插件；现改为保持内核版本 0.2.2-rc.5 并校验；② 启动器自愈：ERR_PNPM_UNEXPECTED_STORE 自动对齐 .npmrc store-dir 到 
ode_modules 已用 store；老 profile 自动补 pnpm.overrides（cordis 4.1.0）；③ 构建脚本图标/Inno 下载容错与版本同步。
  - **v3.1.6 修复**：① 根治 UTF-8 BOM 导致的 `Unexpected token '﻿'` 启动崩溃——入口/worker 引导脚本与清单解析全部做 BOM 容错，profile 模板改为无 BOM 写盘；② 随包自带 pnpm 10.34.10（`tools\pnpm`），不再依赖用户机器另装包管理器；③ 锁定 `@deepseek-ai/cordis` 4.1.0，避免解析到 4.2.1 造成双实例冲突；④ 关闭 HMR/调试上下文与遥测埋点，减少占用；⑤ 内核不再硬锁定，可按需要自行升级。
  - **v3.1.5 修复**：服务起不来 / 界面 HTTP ERROR 404；同时修正版本号漂移，「关于 KK Go」与安装包、文档全部统一显示 3.1.5。
  - **v3.1.4 紧急修复**：① 数据目录必须用绝对路径（`D:KK Go Data` 这种驱动器相对路径会让 WebView2 弹「无法创建数据目录」、窗口直接废掉）；② 覆盖升级优先复用已有数据目录，不丢凭据/会话；③ 安装包本体补上官方鲸鱼图标（`SetupIconFile`）。从 3.1.3 直接覆盖安装即可，无需卸载。
  - **内核版本可自由指定/升级**：不与任何端硬绑定。默认 `0.2.2-rc.5`，可通过命令行 `-DshVer`、环境变量 `DSH_VER` 或 `build.config.json` 的 `dshVer` 任意指定/升级
  - build.ps1 会按指定版本 `npm install @deepseek-ai/dsh@<版本>` 固定内核，不依赖构建机全局 npm 版本；版本号不符会直接报错停止
  - Node 版本同样可配（`-NodeVer` / 环境变量 `NODE_VER` / `build.config.json`），默认 v24.22.1；原生模块 ABI 需与所选内核匹配，勿随意更换
- 仅支持 **Windows 10/11 x64**（安装器已限制 `x64compatible` + `MinVersion=10.0`），
  无需管理员权限
- 客户端窗口需 WebView2 运行时（Win10/11 自带或随 Edge 安装），缺失时自动回退浏览器
- 安装包已做代码签名（自签证书 `KK Go Code Signing`，`sign.ps1` 自动生成），
  本机 SmartScreen 可识别；**跨机首次安装仍可能提示"未知发布者"，点"仍要运行"即可**
  （自签 CA 不在系统信任库中；彻底消除需商业 OV/EV 证书 + 下载信誉积累，详见 `app\docs\数字签名指南.md`）
- 端口默认 **18632**（客户端专用，避开 dsh 的 3080），可用环境变量 `DSH_PORT` 覆盖
- 测试环境变量：`DSH_NO_OPEN=1` 让启动器不弹客户端窗口（自动化验证用）

## 命令行/PWA 版启动（非桌面安装包）

如果你使用的是 Edge PWA 快捷方式或浏览器访问 `http://127.0.0.1:3080`，请用本包附带的：

```batch
start-dsh-3080.bat
```

或手动执行：

```batch
dsh web --host 127.0.0.1 --port 3080
```

**不要执行 `npx @deepseek-ai/dsh web`**。npx 会在临时目录解析 dsh，无法找到全局安装时已经配置好的 profile 与插件，从而报 `cannot resolve profile bundle` 错误。
