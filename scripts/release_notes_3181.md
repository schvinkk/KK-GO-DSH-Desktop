# KK Go v3.18.1 · 手机版 2.10.0：完整离线版「点开即解压」+ 真实 DSH 网页 UI 逐项重构

本次两条主线：① 把手机版 2.9.0 截图里暴露的“堆叠、重叠、变形、双栏截断、按钮换行、超大圆角/边框、空白块、点了没反应的按钮”在 **真实 DSH 0.2.2-rc.5 网页、390×844 手机视口、真实指针点击/文字输入** 下逐页复现并修到可用；② 解决“轻量包点进去还要联网下载约 334MB、速度不稳”的痛点：新增 **完整离线版 APK（首装零下载、直接从安装包释放解压）** 作为默认主推，同时保留 **轻量在线版** 供小体积需求。

## 圆桌会议：四个角色怎么看“包太小 vs 还要下载”

| 角色 | 核心关切 | 结论 |
| --- | --- | --- |
| 用户 | 装好点开还要等 334MB 下载，网络一慢就卡住/失败；只想下载一次、点开就能用；细节不能堆叠重叠 | 首先要求“装完即用”，不接受把下载留给首次启动；同时希望有明确说明，不要下错包 |
| 产品经理 | 默认路径必须最省心；不能制造更多困惑；保留小体积选择覆盖流量/存储敏感人群 | 主推 `KKGo-Mobile-2.10.0.apk` 完整离线版；`KKGo-Mobile-2.10.0-Lite.apk` 作为可选轻量在线版；两包同版本号、同签名、同功能，仅运行时交付方式不同 |
| 开发者 / 架构 | 不另起一套运行时体系；复用现有断点续解、SHA-256、staging、内核独立更新；不能破坏 2.8/2.9 老用户 | 离线版把现有 `kkgo-rootfs-arm64.tar.gz` + 内核 tar.gz 原样（`aapt2 -0 gz`）放进 APK assets；`RuntimeStore.ensurePayload()` 检测到同名 asset 时直接从安装包写入 payload 并 SHA-256 校验，随后复用 `TarGzExtractor` 断点续解；离线版文案自动切换“从安装包释放（无需联网）”；远端新内核文件名不在 assets 时自动回退到下载更新 |
| 开源标杆 / 调研 | dsh-Go v2.1.0 单个 Android arm64 APK 约 288MB（288,475,392 B，内置 Ubuntu PRoot + Node + DSH 0.3.0-rc.2），README 说明首次本机安装约需预留 1GB 空间、也可选 Remote host 跳过本机运行时 | 采纳“单 APK 内置本地运行时、首次只在本机安装”的默认体验；KK Go 离线包约 330MB 接近标杆体积，并额外保留 11.6MB 轻量在线包和内核独立更新/切换/回退；只借鉴产品设计，不复制 dsh-Go 代码 |

## 手机版 2.10.0（versionCode 16，签名同 2.9.0 可直接覆盖安装）

### 1. 完整离线版 APK（默认主推，首启零下载）
- `KKGo-Mobile-2.10.0.apk`：345,623,084 字节（约 329.6 MiB），SHA-256 `0bfc6685fa6f64ce93b103345c03275352b43e1769b75e54e6dc126506ca0f67`。
- APK assets 原样内置：`kkgo-rootfs-arm64.tar.gz`（123,525,221 B，SHA-256 `d2c5b2c29440ebe7041f8a03dd755fdb7a39ca1d160643c5f391c2d128c8b078`）+ `kkgo-runtime-dsh-0.2.2-rc.5-node-v24.22.1.tar.gz`（209,950,725 B，SHA-256 `6476e3bfb4de932b484109eea9a7c8c065fe0cc69a5f5864b0e5d370853c53eb`）。
- 首次启动：`ensurePayload()` 从 APK assets 释放到本地 payload（带“正在从安装包释放（无需联网）… 45%”进度）→ 强制 SHA-256 校验 → 沿用 `TarGzExtractor` 断点续解；中途被杀/切后台后下次继续（payload `.verified` 可复用）。释放完成安装后自动清理本地 payload 副本。
- 轻量在线版仍可独立使用：`KKGo-Mobile-2.10.0-Lite.apk`：12,147,066 字节（约 11.6 MiB），SHA-256 `68b540eec04665ef75dd9c28c31a01e9ff7473d4d1dafeb09be6c839f208ecee`，保留 `.part` 断点续传、多镜像与断点续解。
- 构建脚本：`build-apk.ps1 -Offline` 生成完整离线版（命名 `KKGo-Mobile-<版本>.apk`，与手机自更新识别规则一致）；默认生成轻量在线版（`...-Lite.apk`）；`-BundleRuntime` 保留旧全量模式。二者同 versionCode 16 / versionName 2.10.0，签名证书 SHA-256 `f84bca2dd2ca1ed59f805bee154266c0ab8bd9abd8d6c729569159ff89d330a9`。

### 2. 首页 / 顶栏 / 输入区
- 恢复 DSH 原生鲸鱼标志与「探索未至之境」单行标题，去掉空白圆角方块、重复拼接的「KK Go / 为你开工」假品牌覆盖与多余渐变光晕；恢复「预览版」徽标。
- 整屏白底，去掉悬浮圆角画布；顶栏固定 44px，右侧按钮不再溢出；顶栏与内容左右对齐一致。
- 输入卡恢复 1px 细边框、16px 圆角、轻阴影；聚焦仅显示浅蓝细边。
- 「默认工作区」「标准模式」恢复轻量透明文字按钮，移除把「标准模式」压成 0 宽的 `max-width: calc(50% - 4px)`。
- 加号菜单、模式菜单、工作区菜单真实点按正常；点按空白即可关闭；模型选择器无可用模型时显示“暂无可用模型”浮层；隐藏窄屏恒为 0 宽无反馈的「打开右侧边栏」按钮。

### 3. 侧栏抽屉
- `.hHd-Xa_root[role="dialog"]` 不再被通用弹窗规则误伤成“双层大圆角白卡 + 底边悬空”：贴边、全高 331px、无圆角无阴影。
- 品牌区恢复真实 `deepseek HARNESS` 鲸鱼字标；新会话改为 40px 左对齐透明行；底部「更多」贴底；删除会误关用户手动打开侧栏的“首屏 1.5 秒自动收起”定时器；触屏隐藏悬浮 tooltip。

### 4. 目录选择器（选择工作区）
- 全屏底部单列抽屉（距顶 24px、顶部 16px 圆角）；页脚 `新建文件夹 / 显示隐藏文件 / 取消 / 打开` 在 390px 宽保持单行无横向滚动条。
- 空目录显示居中浅灰提示卡「此文件夹为空，可直接点「打开」选中当前文件夹」。
- 真实操作：进入 Desktop → 返回主目录 → 新建文件夹输入 `kkgo-test` 并点创建 → 自动进入 `主目录 › kkgo-test`；打开抽屉时隐藏底层左上角侧栏按钮，修复 24px 顶缝露半截图标的叠层。

### 5. 整页面板（插件 / 自动化任务）与设置弹窗
- 全局面板顶部增加 44px 独立条带：左上角侧栏按钮不再压住「插件」「自动化任务」标题；插件卡片说明窄屏 2–3 行完整换行。
- 设置弹窗四标签（通用设置 / 模型 / 内置插件 / Agent 预设）改 2×2 网格全部可见；内部滚动加 `overscroll-behavior: contain`。

### 6. 原生侧检查
- 对 `MainActivity` / `LocalEngine` / `RuntimeStore` / 其余原生模块做静态审计：四 Tab、引擎中心、文件、备份、终端、破甲工坊、Shizuku、诊断、更新、深链等入口均有真实实现与调用点，未发现 TODO/占位/仅 Toast 空按钮；新增离线版文案自动识别，说明页面不再把离线包误写成“轻量版/按需下载”。
- 无 Android 真机/模拟器/adb：原生界面未做真机截图回归；真机首次释放解压、SAF 映射、内核切换待真机最终验收（与 2.9.0 相同边界）。

## 验证记录（真实页面，非 mock）
- 环境：DSH 0.2.2-rc.5 干净 profile + browse 目录选择器补丁，Edge CDP，390×844 视口，真实 `mousePressed/mouseReleased` 与 `Input.insertText`。
- 首页：`overflowRight=0`、`scrollWidth=390`；原生鲸鱼 + 单行标题；加号菜单真实点开→点空白关闭；模式/工作区/模型菜单无溢出。
- 侧栏：贴边全高，品牌正常；从插件页打开仍正常。
- 插件页：标题 top=73 > 侧栏按钮 bottom=41；卡片说明换行完整；自动化页标题 y=73 无重叠。
- 设置：四标签 2×2 全部可见；关闭正常。
- 目录选择器：四个底部操作单行无溢出；空目录提示正常；新建文件夹并进入成功。
- APK：`aapt2 dump badging` 核对包名 `com.schvinkk.kkgo.mobile`、versionCode 16、versionName 2.10.0；离线 APK 解包核对 assets 已包含两份 tar.gz 原样存储（未二次压缩）、`runtime-bundle.json` 的 release/URL 指向 `v3.18.1`、SHA-256 与源文件一致；APK v3 验签通过；轻量 APK 仅含 10 个轻量 assets，不含 tar.gz。

## 构建产物
- 手机完整离线版 `KKGo-Mobile-2.10.0.apk`：345,623,084 B，SHA-256 `0bfc6685fa6f64ce93b103345c03275352b43e1769b75e54e6dc126506ca0f67`。
- 手机轻量在线版 `KKGo-Mobile-2.10.0-Lite.apk`：12,147,066 B，SHA-256 `68b540eec04665ef75dd9c28c31a01e9ff7473d4d1dafeb09be6c839f208ecee`。
- 桌面版 `KKGo-Setup-3.18.1.exe`：374,485,616 B（约 357.1 MiB），SHA-256 `fab235338bf5e99538992c9e8ccecc81c0ff612bb8d7e6e391cb25e4c48bd528`，内嵌手机 2.10.0 轻量 APK（`KKGo-Mobile-2.10.0-Lite.apk`，12,147,066 B，SHA-256 `68b540eec04665ef75dd9c28c31a01e9ff7473d4d1dafeb09be6c839f208ecee`）；Authenticode 签名 Valid（`CN=KK Go Code Signing`），附 `KKGo-Setup-3.18.1.exe.sha256`。
- 运行时资产沿用 DSH 0.2.2-rc.5 / Node v24.22.1 内核与瘦身 Ubuntu 24.04 arm64 rootfs（文件名与 SHA-256 不变），本 Release 同步附带 `runtime.json`、`update.json` 与两项运行时资产及其 `.sha256`。
