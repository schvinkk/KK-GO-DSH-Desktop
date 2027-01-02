# KK Go 手机版（原生 Android APK v2.14.0：手机/折叠屏/平板自适应布局 + 页面字号调节 + 完整离线版 + 轻量在线版）

> 不是 PWA，不是网页书签，也不是只能远程连电脑的壳。**2.14.0 主推完整离线版 `KKGo-Mobile-2.14.0.apk`（345,909,804 B，约 330 MB）：把瘦身 Ubuntu 24.04 arm64 基础系统（123.5 MB）与 DSH 0.2.2-rc.5 / Node.js v24.22.1 内核（210 MB）完整打进 APK，装好后首次点「启动本机 KK Go」直接本地释放 + SHA-256 校验 + 断点续解，全程无需联网下载**；另保留 `KKGo-Mobile-2.14.0-Lite.apk`（12,433,786 B，约 11.9 MB）给需要极小包体的用户，首次启动按需下载运行时（断点续传/续解/多镜像）。2.14.0 重点做全设备自适应：600dp/840dp 断点、手机底部导航/平板左侧栏自动切换、旋转分屏原地重排、页面 880dp 内容列居中、弹窗 560dp 限宽、WebView 折叠屏/平板 CSS 全套适配，并新增「对话页面字号」90–130% 五档调节与浅色启动窗口。

## v2.14.0：手机 / 折叠屏 / 平板 / 横屏自适应 + 页面字号调节（versionCode 20）

- **原生导航自适应**：`KkUi.windowWidthDp()` 读取当前窗口真实 dp（兼容分屏/悬浮窗/折叠屏开合），600dp 宽屏断点自动把底部 Tab 切换为左侧 78dp（≥840dp 为 88dp）导航栏，图标/标签/热区按宽度重排；键盘弹出时宽屏不再隐藏侧栏。`onConfigurationChanged` 原地重排导航、四个主页面与子页面头部边距，旋转/折叠不重建 Activity、不丢状态。
- **原生页面去固定边距**：`KkUi.pageHorizontalPadding()` 统一手机 12dp / 宽屏 ≥24dp，内容列随窗口平滑增长到 880dp 后自动居中（无断点跳变）；卡片、快捷磁贴、行列表按宽屏提高内边距、图标与字号；弹窗限宽 560dp 居中，日志与图片预览 860dp，操作菜单/提示框/输入框全部走统一规则。
- **DSH WebView 平板 CSS**：600–760dp 折叠屏抽屉 320px/42vw；≥600dp 触屏按钮/列表/输入区热区 ≥40–46dp；761–1024dp 平板横屏画布边距收紧到 8px、插件面板 22px、侧栏 ≤32vw；≥1024dp 破甲工坊三列；设置面板 640dp、目录选择器 580dp、对话框 560dp，全部居中限宽。CSS 规则只按宽度判定（外接键鼠平板/ChromeOS 同样生效）。
- **视口实时同步**：`mobile-inject.js` 监听 `resize` / `orientationchange` / `visualViewport`，向 `<html>` 写入 `kkgo-tablet` / `kkgo-wide` / `kkgo-landscape` 并提供 `KKGoMobile.isTablet()`。
- **真实新功能「对话页面字号」**：设置 → 界面与体验 → 对话页面字号，90/100/110/120/130% 五档循环，立即 `WebSettings.setTextZoom()` 并持久化；`onCreate` 做范围兜底。
- **启动与系统**：`styles.xml` 窗口背景由纯黑改 `#F4F6FA`，浅色状态栏/导航栏与 `windowLightStatusBar/NavigationBar=true`，去掉 `windowDisablePreview` 黑屏占位；`AndroidManifest` 声明 `resizeableActivity="true"`，支持分屏、悬浮窗、自由窗口。
- **桌面端**：`runtime/kkgo-brand/lib/client.js` 同步加入 `≤1120px` 窄窗口收紧与 `≥1500px` 三列规则（桌面安装包当前稳定为 3.21.0，源码已合入主分支）。
- **构建与验证**：`aapt2 / javac / d8 / zipalign / apksigner` 真实构建通过（versionCode 20 / versionName 2.14.0，签名证书 SHA-256 `f84bca2dd2ca1ed59f805bee154266c0ab8bd9abd8d6c729569159ff89d330a9`，与 2.13.0 同签名可直接覆盖安装）。完整离线 APK `KKGo-Mobile-2.14.0.apk` 345,909,804 B，SHA-256 `cbfa2a73f2b5a8fd207fbfbe2ac04e90aa556adbc900cf5f7b33da1acda3e500`；轻量 APK `KKGo-Mobile-2.14.0-Lite.apk` 12,433,786 B，SHA-256 `48204bb7f7d6a86740bc5c9095688b09ba486f26c3c908777bfe25a292353f41`。离线包内两份 tar.gz 为 Stored，流式校验 SHA-256 与 `runtime.json` 完全一致；`aapt2 dump badging` 确认 versionCode 20 / versionName 2.14.0；dex 含 `onConfigurationChanged` / `attachShellChildren` / `configureNavForWidth` / `cycleWebTextZoom` / `dialogHorizontalPadding` / `dialogWideHorizontalPadding` / `setTextZoom`。自动化：`scripts/test_mobile_responsive.mjs` 38/38 通过；无头 Chromium 在 390/700/800/1280/1600 五档视口计算样式 13/13 通过（折叠屏抽屉 42vw 上限、平板对话框 560px、设置 640px、破甲工坊 1/2/3 列）。**无 Android 真机/模拟器环境，真机触摸与旋转动画仍需在真机做最终目视验收。**

## v2.13.0：连接可靠性 Bug 修复 + 相册二维码 / 手电筒 / 自动对焦（versionCode 19）

- **扫码相机生命周期修复（真 Bug）**：旧版 `surfaceDestroyed` 直接调用 `releaseCamera()` 并把 `released=true`，切后台、锁屏、弹系统权限框或分屏再回来时 `surfaceCreated` 直接跳过，相机预览永久黑屏。现拆分为 `closed`（仅对话框关闭时置位）与 `surfaceReady`，`surfaceDestroyed` 只暂停并释放相机，`surfaceCreated` 自动重启预览；对话框 dismiss 才退出 HandlerThread。
- **扫码体验增强**：支持手电筒（`FLASH_MODE_TORCH`，无闪光灯设备自动隐藏按钮）、900ms 后开始的周期自动对焦、`OrientationEventListener` 实时跟随横竖屏纠正预览方向；识别先全幅 `HybridBinarizer`，再中心 72% 裁剪 `Hybrid`/`GlobalHistogram` 双二值化回退，并保留 90° 旋转再试，屏幕反光/二维码偏小更稳。
- **从相册选二维码**：扫码页底部新增按钮，调系统 `ACTION_OPEN_DOCUMENT` 选图，后台线程采样解码（最长边约 1800px，`RGBLuminanceSource` + ZXing，含 R/B 交换反色兜底），识别后走同一套安全回填逻辑；相机被占用、权限被拒、或用户对着同一台电脑截二维码图时都能连接。
- **权限与剪贴板**：`CAMERA` 被永久拒绝（不再弹系统框）时给出对话框「去设置授权 / 从相册选二维码 / 取消」；Android 10+ 剪贴板读取改到 `onWindowFocusChanged(true)` 后延迟 350ms 执行（`onResume` 阶段读通常为空），解决剪贴板提示条不出现。
- **URL 与连接状态**：`cleanPastedUrl` 支持大小写 `HTTP://`/`HTTPS://`，裁剪中英文标点、右括号、引号与 `<>` 后尾随符号；`normalizeUrl` 对空 `token=` 做替换而不是再拼一个 `&token=`；新增 `hasTokenParam` / `isLoopbackUrl` 按解析后的 host 精确判断 `127.0.0.1`/`localhost`/`::1`，不再被 token 字符串误判；`onReceivedHttpError` 遇到 401/403 显示「访问被拒绝，token 可能已过期」引导页并保留修改地址/设置入口，4xx/5xx 均不再白板；修复错误覆盖层出现后 `onPageFinished` 仍把状态点刷新为绿色的问题。
- **构建与验证**：javac / d8 / aapt2 / apksigner 真实构建通过（versionCode 19 / versionName 2.13.0，签名证书 SHA-256 `f84bca2d…d330a9`）。完整离线 APK `KKGo-Mobile-2.13.0.apk` 345,938,476 B，SHA-256 `1151c376c66aa94f9c8a8d8959879e9d7a016ec9b593dd50a00bf54236d8e098`；轻量 APK `KKGo-Mobile-2.13.0-Lite.apk` 12,462,458 B，SHA-256 `77fca8a82890b192da4fd8b4af3ce98e2e4f2fca30cf4ae6d120b46921f74a0c`。`aapt2 dump badging` 确认 versionCode 19 / versionName 2.13.0 与 CAMERA 权限（camera/autofocus 为可选特性）；dex 含 `QrScanDialog`/`decodeQrImageAsync`/`openQrImagePicker`/`isLoopbackUrl`/`hasTokenParam`/`scheduleClipboardHintRefresh`/`onPickImage`/`2.13.0`/`kkgo-mobile-link`；离线包内嵌 `runtime-bundle.json` 指向 v3.21.0，两份 tar.gz 为 ZIP_STORED 且 size/SHA-256 与 `runtime.json` 一致。本机无 Android 真机/模拟器/adb，原生相机/相册/剪贴板与真机首启解压待真机最终验收。

## v2.12.0：扫一扫连接 / 剪贴板识别 + 引擎/顶栏再收紧（versionCode 18）

- **连接电脑更省事**：远程卡新增「扫一扫」——原生 Camera 预览 + ZXing core 3.5.3 离线解码（`MultiFormatReader`/`HybridBinarizer`/`PlanarYUVLuminanceSource`，必要时尝试旋转 90°），识别二维码里的 `kkgo://connect?url=&token=` 深链或 http(s) 私网/组网地址；仅允许本机/局域网/组网地址，只回填输入框并提示，点「连接并进入 KK Go」才真正跳转。新增 `CAMERA` 权限按需申请与拒绝文案，camera/autofocus 声明为可选特性。剪贴板检测到合法连接地址时显示「已识别剪贴板中的连接地址 · 点击填入」条（不展示其它剪贴板内容）；手动 token 输入默认折叠，扫到/粘贴无 token 地址时自动展开。
- **小屏再收紧**：引擎中心状态总览（「● 运行中」+ `127.0.0.1:…`）不再套白底大卡片边框；运行态隐藏与状态行重复的「本机引擎运行中」大标题/副标题，合并为一行「DSH … · Node.js … · 已就绪」；首页本机卡运行/启动时收起重复说明，状态改为「服务已就绪 · 点击下方进入 KK Go 对话」；首页品牌栏、模式切换 38→34dp、对话页原生顶栏 34→32dp（按钮 30→28dp）、底部导航图标盒 24→22dp、引擎/连接/子按钮 40→38/34dp、输入框 padding 11/9→10/8、KkUi 卡片圆角 13dp/内边距 10.5dp、描边 `#E9EEF5/#DFE7F1` 全部统一收紧（2.11.0 已做的 12dp 页边距、纯文字状态、4×2 磁贴、全部子页弹窗收紧继续保留）。
- **配套插件（无需 KK Go 桌面端）**：DSH 插件 `kkgo-dsh-mobile-link` 1.0.0 可装进任意 DSH 0.2.x，侧栏「手机连接」生成带当前 DSH token 的地址与离线二维码；手机版扫码/粘贴即可连当前 DSH。插件 7 项单测与真实 DSH 0.2.2-rc.5 端到端验证（经桥接加载首页 200、状态接口、二维码、匿名 401、无头 Chromium 面板无报错）均通过，详见 `dsh-plugin/kkgo-mobile-link/README.zh.md`。
- **构建与验证**：javac / d8 / aapt2 / apksigner 真实构建通过（versionCode 18 / versionName 2.12.0，签名证书 SHA-256 `f84bca2d…d330a9`）。完整离线 APK `KKGo-Mobile-2.12.0.apk` 345,901,612 B，SHA-256 `315a52f02b9285d2ee9d8d4f5337560e80b039e4b3544e771292d247a1403644`；轻量 APK `KKGo-Mobile-2.12.0-Lite.apk` 12,425,594 B，SHA-256 `96bcf441610c84c23d9f72dca0e634b1f146a418df259c0973e7477dbd237693`。`aapt2 dump badging` 确认版本与 CAMERA 权限；dex 含 `QrScanDialog`/`openQrScan`/`refreshClipboardHint`/`2.12.0`/`kkgo-mobile-link`；离线包 `runtime-bundle.json` 指向 v3.20.0，两份 tar.gz 为 ZIP_STORED 且 size/SHA-256 与 runtime.json 一致。本机无 Android 真机/模拟器/adb，相机扫码与真机首启解压待真机验收。

## v2.11.0：原生界面「轻量无框」密度重做 + 文件管理/最近连接（versionCode 17）

- **边框、胶囊、留白全面收紧（针对小屏拥挤与「运行中/127.0.0.1:18632」大框）**：全局卡片圆角 20→14dp、内边距 16→12dp、描边更浅、阴影更轻；页面左右边距 20→12dp、分区标题与间距同步压缩。
- **状态与顶栏**：「运行中/正在运行」不再使用带底框的胶囊，改为「● 运行中」纯文字；`127.0.0.1:18632` 从副标题和大框中移出，改为引擎卡右上角 10.5sp 辅助文字，运行态副标题只留一句说明。对话页原生顶栏 50→34dp，只保留状态点 +「KK Go」+ 3 个 30dp 图标；点击「KK Go」弹出连接状态面板（脱敏地址、状态、内核，复制地址/刷新页面/引擎中心）。底部导航约 52→46dp。
- **首页与全部子页**：快捷入口由 2 列大卡改为 4 列 × 2 行紧凑磁贴；引擎中心、文件、设置、备份、终端、破甲工坊、Shizuku、诊断页以及所有弹窗（含破甲工坊新建/编辑提示词编辑器）统一收紧行高、图标徽章、按钮与圆角，弹窗最大圆角 16dp。
- **文件管理升级（真实可用）**：当前目录实时搜索（按名称过滤并显示「匹配 x/y 项」）、按名称 / 修改时间↓ / 大小↓ 三种排序切换；点按或长按文件打开管理菜单：文本预览（≤64KB）、图片预览（png/jpg/webp/bmp/gif ≤24MB，按 1600px 自动采样解码）、导出到 下载/KKGo、复制路径、重命名（重名与非法字符校验）、删除二次确认（只允许删除当前浏览目录内部，canonical path 递归防护）。
- **最近连接（真实可用）**：连接成功的电脑端完整地址（含当次 token，仅保存在应用私有 SharedPreferences，最多 4 条）以 host:port 胶囊展示；点击直接回填，长按移除；token 不显示在胶囊文字里。
- **构建与验证**：javac / d8 / aapt2 / apksigner 真实构建通过（versionCode 17 / versionName 2.11.0）。完整离线 APK `KKGo-Mobile-2.11.0.apk` 345,631,276 B，SHA-256 `23a855b97a6e4f171525b27b436713aec78341f6cef0f91afe5464b2fa0c31fa`；轻量 APK `KKGo-Mobile-2.11.0-Lite.apk` 12,155,258 B，SHA-256 `67b3d4775de423649d4d0f2e817192e18d20d7f0588515f36717789005e3a67a`。APK 内 `runtime-bundle.json` 指向 v3.19.0，离线包内两份 tar.gz 流式校验为 ZIP_STORED 且 size/SHA-256 与 `runtime.json` 一致；主题 CSS 与注入 JS 哈希与源码一致；Java 源码静态扫描无 TODO/空点击监听。本机无 Android 真机/模拟器/adb，原生界面最终像素观感与真机首启解压仍待真机验收。


## v2.10.0：完整离线版「点开即解压」+ 轻量双包 + 真实 DSH 网页 UI 逐项重构（versionCode 16）

- **完整离线 APK（默认推荐，零首启下载）**：`KKGo-Mobile-2.10.0.apk` 内嵌 `kkgo-rootfs-arm64.tar.gz`（123,525,221 B）与 `kkgo-runtime-dsh-0.2.2-rc.5-node-v24.22.1.tar.gz`（209,950,725 B）为原样存储资产（`aapt2 -0 gz`，不再二次压缩）；`RuntimeStore.ensurePayload()` 发现 APK assets 带同名资产时直接从安装包写入本地 payload 并做 SHA-256 校验（`LocalEngine` 进度显示“正在从安装包释放（无需联网）”），随后沿用已有的 `TarGzExtractor` 断点续解与 staging 校验；离线版文案在首页/引擎页自动显示“完整离线版”，轻量版继续显示按需下载文案。后续联网发现新内核时，远端新文件名不在 assets 中会自动回退到下载；若已装离线版临时缺少 payload 且无网络，也能再次从 APK 释放，不依赖 CDN。
- **轻量在线 APK（可选）**：`KKGo-Mobile-2.10.0-Lite.apk` 约 11.6 MB，保留 2.9.0 的 `.part` 断点续传、HTTP Range 多镜像、SHA-256 校验、断点续解与 `START_STICKY` 保活。
- **圆桌评审结论（开发者 / 产品经理 / 用户 / 开源标杆）**：对标 dsh-Go 的「单个 APK 内置本地运行时、首次启动仅在本机安装」体验（其 Android 包约 288 MB，首次本地安装约需 1 GB 空间），把「不把 334 MB 下载丢给用户」作为默认主包；同时不砍掉轻量包，满足流量/存储敏感与后续只更新内核的场景；国产下载网络不稳的痛点通过默认离线包直接消解，而不是再加镜像/加速补丁。
- **UI 逐项修复（在真实 DSH 0.2.2-rc.5 网页 390×844 视口用真实指针/输入复验）**：首页恢复原生鲸鱼 + 单行「探索未至之境」+ 预览版徽标，去掉假品牌覆盖/空白方块；整屏白底、去悬浮圆角画布；顶栏 44px 修复右侧按钮溢出；输入卡 1px 细边/16px 圆角/浅蓝细聚焦边；移除压扁「标准模式」的 `max-width: calc(50% - 4px)`；侧栏 `.hHd-Xa_root[role="dialog"]` 贴边全高 331px，不再被通用弹窗规则误伤成双层圆角白卡；删除会误关用户侧栏的 1.5 秒自动收起定时器；目录选择器底部单列抽屉 + `新建文件夹/显示隐藏文件/取消/打开` 单行 + 空目录提示卡 + 打开时隐藏底层侧栏按钮；插件/自动化整页面板顶部 44px 让位、插件说明多行换行；设置四标签 2×2 网格；隐藏窄屏恒 0 宽无反馈的「打开右侧边栏」按钮与触屏悬浮 tooltip。
- **原生侧审计与验证边界**：Java 构建（versionCode 16 / versionName 2.10.0）后对四 Tab、引擎中心、文件、备份、终端、破甲工坊、Shizuku、诊断、更新、深链做静态审计，均有真实实现与调用点，无 TODO/占位/仅 Toast 空按钮；本机无 Android 真机/模拟器/adb，原生界面与真机首次释放解压、SAF 映射仍待真机最终验收。
- **iOS / 鸿蒙**：调研与落地方案见 `docs/platforms/ios-harmonyos-research.md`（需 macOS/Xcode 与鸿蒙工具链，本机未伪造可安装包）。

## v2.9.0：轻量 APK + 断点续传/续解 + 内核独立更新/回退 + 全存储目录选择 + 移动端 UI 精修（versionCode 15）

- **包体与首装**：APK 从 2.8.0 的 526,117,240 B 降到 12,142,970 B（SHA-256 `f60c05a552140ab947564189d72b661eaa8535d5b762055394d7846508680bb6`），不再内嵌 `offline-rootfs.bin` / `dsh-runtime.bin`，改为 `runtime-bundle.json` 指向 Release 独立资产：`kkgo-rootfs-arm64.tar.gz`（123,525,221 B，SHA-256 `d2c5b2c29440ebe7041f8a03dd755fdb7a39ca1d160643c5f391c2d128c8b078`）与 `kkgo-runtime-dsh-0.2.2-rc.5-node-v24.22.1.tar.gz`（209,950,725 B，SHA-256 `6476e3bfb4de932b484109eea9a7c8c065fe0cc69a5f5864b0e5d370853c53eb`）。瘦身 rootfs 删除与内核重复的 node/node_modules/include 等，压缩包约 304 MB → 123.5 MB，解压条目 76,500 → 10,989；首次合计约 334 MB（比 2.8.0 少约 192 MB），安装完自动清理安装包；安装后占用由约 1.77 GB 降到约 1.08 GB；2.8.0 老用户覆盖安装识别内置运行时，无需重下即可离线启动。
- **断点续传 / 断点续解 / 后台保活**：`RuntimeStore` 使用 `.part` + HTTP Range 多镜像（GitHub / ghfast.top / gh-proxy.com / ghproxy.net）+ SHA-256 校验，拒收 HTML 错误页与长度不符分片；`TarGzExtractor` 新增条目 journal 与压缩流进度，进程被杀/切后台中断后进入同 staging 跳过已完成条目续解；`LocalEngineService` 改为 `START_STICKY` + 进度通知 + 可续期 45 分钟 WakeLock + 内核更新保活状态机；`MainActivity` 回到前台同步进度不再误判为未安装，后台被系统杀掉后可自动续跑。
- **内核独立升级 / 切换 / 回退**：内核解压到 `files/linux/runtimes/<id>/`，proot 绑定 `usr/local/bin`、`usr/local/lib/node_modules`、`usr/local/include`；引擎页新增「检查内核更新」「切换 / 回退内核」，从仓库根 `runtime.json`（jsDelivr → fastly → raw GitHub）拉取平台内核，更新只下约 210 MB 内核包；保留 previous 可一键回退，内置内核作为 last resort；DSH 0.2.2-rc.5 / Node v24.22.1 与桌面 3.18.0 同步。
- **目录选择到手机全部存储**：目录选择器注入原生按钮「从手机存储选择任意文件夹」→ `KKGoNative.pickFolder()` → Android SAF `ACTION_OPEN_DOCUMENT_TREE`（初始 primary:），支持 `primary:`、SD 卷、`raw:` URI 到 guest `/sdcard`、`/storage/<vol>` 的映射与越界校验、持久授权；授权「所有文件访问」返回后若引擎运行中自动重启并重新绑定 `/sdcard`、`/storage`。目录选择器移动端重排为底部弹层、单列逐级进入、46dp 行高、footer 换行与安全区。
- **移动端 UI 精修**：侧栏抽屉贴边全高（86vw）去大白卡与厚阴影；修复 `.hHd-Xa_newSession` 前缀选择器误伤内部 `LabelMask/Content` 导致的新会话巨框/换行；通用弹窗、输入卡、工作区/模式按钮减轻边框阴影；固定定位弹层识别修复 `offsetParent` 恒 null 问题、React 受控输入 140ms Enter 延迟。
- **验证**：本机真实 javac/d8/aapt2/zipalign/apksigner 构建与签名（versionCode 15 / versionName 2.9.0），`node --check mobile-inject.js` 通过，Edge 无头加载真实 DSH 目录选择器 CSS + KK Go CSS + `mobile-inject.js` 验证底部弹层/单列目录/原生按钮（`D:\kkgo-build\mock_picker3.png`）。本机无 Android 真机/模拟器，首次下载、断点续解、SAF 路径映射、内核切换仍需真机验收。
- **iOS / 鸿蒙**：调研与落地方案见 `docs/platforms/ios-harmonyos-research.md`（需 macOS/Xcode 与鸿蒙工具链，本机未伪造可安装包）。

## v2.8.0：全界面统一浅色 + 内核与桌面版同步（versionCode 14）

- **网页内核强制浅色，与原生 HyperOS 外壳完全统一**：移除 DSH 暗色变量与全部 `body[data-ds-dark-theme]` 暗色覆盖；原生注入层新增三重锁定——`html color-scheme: light`、`data-ds-theme-source=light`，并用 `MutationObserver` + 定时校正 + `prefers-color-scheme` 拦截，即使系统处于深色模式或 DSH 主题运行时重新写入 `data-ds-dark-theme`，也会立即剥离并恢复浅色。设置页「KK Go 浅色主题」关闭时会断开观察器并把控制权交还 DSH。
- **全宽 KK Go 品牌化**：品牌标识（KK Go / PRO 徽标）、首页英雄区图标与「KK Go」标题、工作区副标题「KK Go · 为你开工」不再局限于 `≤760px` 窄屏断点；手机、平板、折叠屏、横屏/大屏 WebView 都显示 KK Go 视觉（与电脑版一致），并保留原 DSH 交互逻辑。
- **内核升级到与桌面端同步**：内置运行时升级为 **DSH 0.2.2-rc.5 + Node.js v24.22.1（+ npm 11.19.1 / corepack）**，桌面版 3.17.0 使用同一组合；旧版 0.2.2-rc.1 / Node v24.19.0 的安装升级后会因就绪标记更新（v4 → v5）自动重新解压新运行时，无需卸载，数据不丢。
- **体积与空间**：APK 因新 Node 运行时增加约 79 MB（约 526 MB）；首次解压约 2 GB，仍预留 3 GB 以上空间即可；解压前最低空间校验同步为 2 GB。
- **验证**：本机真实编译 + 签名（versionCode 14 / versionName 2.8.0，SHA-256 `c4a35ae7cb3767ecb8d5e57ac33c66794a72589eac08ae474593eab8a05cfb8b`），`aapt2 dump badging` 与 APK 内资产 SHA-256 核对一致；在 Edge 无头浏览器中以实际 CSS + 原生注入脚本模拟 DSH ThemePresenter 持续重加暗色属性（8 次）后，页面仍保持浅色、品牌/标题/图标正常，且 1414px 宽视口下品牌规则生效。

## v2.7.0：圆桌评审剩余安全与稳定性修复（versionCode 13）

- **原生 JS Bridge 收权**：`KKGoNative` 各方法执行前统一校验当前页面与连接地址，只有 HTTPS 或本机/私网 HTTP 页面可调用；公网明文 HTTP 页面不注入主题与脚本；`openExternal` 仅允许 `http/https/mailto/tel`。
- **WebView 再收紧**：关闭 `setAllowContentAccess(false)`（此前仅关 file 访问）；Bridge/版本号统一读取构建版本（2.7.0 / Build 13）。
- **Shizuku 超时清理**：命令包装记录远端 sh PID（退出自动清理），超时后递归遍历 `/proc/<pid>/task/<pid>/children` 先 TERM 再 KILL 整棵子进程树并删除 PID 文件；`Result.exitCodeKnown` 区分「真实失败退出码」与「查询不到退出码」，界面不再把查询失败显示为 `-1`；从系统授权页返回自动刷新 Shizuku 状态。
- **自动备份双触发**：不再强依赖引擎停止——引擎启动稳定运行 5 分钟后即可触发每日自动备份（停止时仍立即触发），继续保留文本配置内容级凭据脱敏与解压安全上限。
- **沿用 2.6.0 安全基线**：更新校验 fail-closed、深链仅私网并弹确认、引擎日志脱敏、破甲工坊跨端互通、危险命令二次确认。

## v2.6.0：破甲工坊 + Shizuku 高级权限控制台 + 安全加固

- **破甲工坊**：与电脑端同步的 14 条内置提示词；分类浏览、实时搜索、星标收藏、新建/编辑/删除自定义提示词；支持 JSON 导入导出；「一键填入当前对话」兼容 textarea 与 contenteditable 输入框（未进入对话时提供复制提示词）。提示词库来源与电脑端 `ARMOR_PROMPTS` 一致。
- **Shizuku 高级权限控制台**：检测 Shizuku 安装/运行/授权状态，支持跳转安装、申请授权与刷新；内置 8 个只读快捷查询（系统信息、电池与内存、网络地址、前台界面、存储占用、已装应用、温度与进程、下载与相册）；支持自由 ADB shell 命令输入、等宽可选中输出、复制/清空与 30 秒超时终止；**所有非只读命令默认弹窗二次确认**，删除、卸载、清数据、重启等高风险命令额外警示；命令执行日志保留最近输出，重开页面仍可查看。
- **跨端提示词互通**：手机与电脑导出统一使用 `{app, kind, version, exported_at, prompts, favorites}` 对象格式，电脑旧版裸数组与手机旧版导出均可互相导入；导入限制单次 500 条 / 2MB，字段自动截断防止异常数据。
- **入口扩展**：首页快捷入口更新为 2×4（引擎中心 / 文件管理 / 破甲工坊 / Shizuku 权限 / 数据备份 / 快捷终端 / 引擎日志 / 后台保活）；引擎页与设置页新增破甲工坊、Shizuku 高级权限入口。
- **安全加固**：更新强制 fail-closed（未拿到合法 64 位 SHA-256 一律中止并删包）；`kkgo://connect` 外部链接仅允许本机/局域网/组网地址并弹原生确认框，取消不会修改模式或地址；外部打开链接仅允许 `http/https/mailto/tel`；WebView 关闭 file 访问、混合内容与第三方 Cookie；引擎日志全链路脱敏 `token=` / `sk-` / `Bearer`；备份中的文本配置对 API Key / token / secret / password 做 `<redacted>` 替换；解压器限制单文件 1GB / 总量 8GB / 30 万文件，拒绝绝对路径与越界符号链接/硬链接。
- **版本**：versionName `2.6.0` / versionCode `12`（同一签名覆盖安装，数据不丢）。

## v2.5.0：借鉴 dsh-Go / DSHA 的特色功能（辅助能力补齐）

在 2.4.0 浅色原生界面基础上，只借鉴 dsh-Go 与 DSHA 的功能思路、不复制其源码，补齐 5 项手机端特有/辅助能力：

- **数据与备份中心**：完整备份（会话配置 + 工作区文档）/ 仅会话与配置 / 仅工作区与文档三种范围；纯 Java 流式 `.tar.gz` 写入（支持中文与超长路径 PAX 扩展头）；自动排除 API Key、登录凭据、`.env`、缓存、`node_modules`、符号链接；会话备份若引擎在运行会提示先停引擎保证一致性；恢复前自动留一份同范围安全备份，使用项目内 `TarGzExtractor` 做条目级路径穿越校验；支持导出到 `下载/KKGo`、删除管理；每日自动备份会话与配置（默认开启，应用内保留最近 3 份，在引擎停止后的空闲时间后台执行，每天最多一次，不打断对话）。
- **局域网共享**：设置页一键开关；开启后重启引擎，DSH 绑定当前手机 Wi-Fi/热点/以太网的具体 IPv4（遵循 DSH 0.2.2 系列禁止 `--host 0.0.0.0` 的安全策略，不会暴露到所有网络）；设置页可查看/复制含 token 的局域网地址，同 Wi-Fi 的电脑或平板浏览器可直接打开手机上的 DSH；附安全提示，未检测到局域网地址时自动安全回退到 `127.0.0.1`。
- **快捷终端**：在手机内置 Ubuntu 运行时（同一个 proot rootfs）中以 root 执行非交互命令，工作目录 `/root/workspace`；6 个快捷命令（系统信息 / 版本组件 / 磁盘占用 / 工作区文件 / 内存与进程 / 已装插件）、命令输入栏、等宽输出区、复制输出 / 清空；单条命令 30 秒超时、128 KB 输出上限，可随时查看手机运行时状态而不必离开 App。
- **分享当前界面**：对话页「更多」改为 Web 专属操作（分享当前界面 / 刷新网页 / 浏览器打开）；截取当前 WebView 可见区域（优先系统 PixelCopy，失败自动回退 `View.draw`），保存 PNG 到 `下载/KKGo` 并调起系统分享面板（借鉴 dsh-Go 分享卡思路）。
- **启动诊断记录**：引擎启动失败、启动超时或意外退出时自动记录脱敏后的诊断文件（应用版本、原因、退出码、端口、存储/运行时状态 + 最近日志，`token=` / `sk-` 已打码）；保留最近 5 份，支持卡片预览、完整查看、复制全部与清空，便于把问题直接发给开发者定位。
- **入口整合**：首页快捷入口扩展为 2×3（新增数据备份、快捷终端）；引擎页「引擎操作」新增快捷终端、启动诊断记录、数据与备份；设置页新增「数据与工具」与「互联与共享」分组。
- **兼容性修正**：token URL 识别从固定 `127.0.0.1/localhost/0.0.0.0` 扩展为任意主机并统一归一化，兼容局域网绑定地址输出。
- **版本**：versionName `2.5.0` / versionCode `11`。

## v2.4.0：界面与原生功能重做（基础）

- **浅色 HyperOS 风格原生界面**：与电脑版 3.14 一致，`#F4F6FA` 浅灰底 + 白色圆角卡片 + `#3482FF` 冰川蓝主色；全部使用 Canvas 绘制的线性图标（现 36 种），不再使用 emoji、深色霓虹或营销式长文案。
- **四 Tab 底部导航**：对话 / 引擎 / 文件 / 设置；对话页输入时自动收起底栏，子页面带顶栏返回。
- **引擎中心**：运行状态、端口与进度、内核/Node/Python/pnpm 版本、DSH 兼容与运行环境信息，提供重启引擎、查看日志、运行时自检、清理临时文件、轻量自修复；另含存储占用、可用空间、文件访问授权与后台保活入口。
- **原生文件管理**：工作区、文档、手机存储、下载四个根目录；路径导航、当前目录搜索、名称/修改时间/大小排序、新建文件夹、文本预览（≤64KB）、图片预览（自动采样）、导出到系统下载目录（MediaStore Downloads/KKGo）、复制路径、重命名、删除二次确认（当前目录内递归防护）。
- **设置与更新**：本机/连接电脑两种模式卡片、KK Go 浅色主题开关、软件更新（检查 / 下载 / SHA-256 校验 / 系统安装器）、权限与存储、后台保活、关于与诊断信息复制。
- **DSH 网页浅色主题 + 手机窄屏适配 + KK Go 品牌**：WebView 加载页面时注入桌面端同款浅色主题与手机窄屏覆盖样式，并把首页图标/标题/侧栏品牌替换为 KK Go（不联网、不改 DSH 逻辑），可在设置中关闭。

## 两种运行模式

### 本机运行（默认，不依赖电脑 / 局域网）

1. 安装 `dist/KKGo-Mobile-2.11.0.apk`（完整离线版，约 330 MB；或 `dist/KKGo-Mobile-2.11.0-Lite.apk` 轻量版，约 11.6 MB；Android 10+，arm64-v8a，已签名；首次安装需允许「安装未知应用」）；
2. 首次运行建议预留 2.5 GB 以上可用空间：完整离线版点「安装并启动引擎」直接从安装包释放并校验基础系统与内核（无需联网），轻量版按需下载并解压瘦身基础系统与独立内核到应用私有目录；两者都支持断点续解、前台通知 + WakeLock 保活，切后台/被杀后可继续；安装完自动删除临时安装包；
3. 启动 DSH 前会按 DSHA 的启动契约自动执行 `register-builtin-plugins.py`，把官方核心 bundle（dsh-base / dsh-web-app）与内置插件注册进 web profile（日志 `/root/.dsh/kkgo-register.log`），避免首次启动缺插件白屏；
4. 「引擎」页可检查内核更新、切换 / 回退内核（基础系统只装一次）；授予「所有文件访问」返回后自动重启引擎并重新挂载 `/sdcard`、`/storage`，未授权时挂载应用专属外置目录；目录选择器原生「从手机存储选择任意文件夹」支持内部存储与 SD 卡任意目录；
5. 出问题可到「引擎」页查看日志、做运行时自检或轻量自修复（不会清除工作区与会话）；
6. 网络切换（Wi-Fi ↔ 5G）时自动重写 guest `/etc/resolv.conf`（IPv4 优先、过滤 link-local、原子替换）；
7. 启动前清理过期 proot 临时目录与上次残留 node 进程；停止时先结束 guest node 再收尾 proot，避免孤儿进程占端口；
8. 写入 `/root/.dsh/AGENTS.md` 运行环境说明（proot 下直接选 `danger-full-access`，不要用会失败的 `workspace-write` 沙箱；默认工作目录 `/root/workspace`；手机存储 `/sdcard` 与快捷方式 `/root/手机存储`），用户删掉首行标记后不再覆盖；
9. 默认配置 `/root/.npmrc` 与 npm/pnpm 环境变量走国内镜像 `registry.npmmirror.com`，`NODE_OPTIONS=--dns-result-order=ipv4first`；
10. 首次安装前检查剩余空间（至少 2 倍压缩包余量）；解压异常保留 staging 与 journal，下次进入继续而非从零重来；`allowBackup=false` 防止包含会话凭据的运行时被系统备份；启动 240 秒无访问地址会明确报超时而不是无限转圈。
11. 前台保活服务 + 启动期 WakeLock + 安装期屏幕常亮：解压/下载不怕熄屏休眠，切到后台/划掉任务后本机 DSH 继续运行，通知栏可查看进度并一键停止引擎；设置里提供「后台保活」引导关闭电池限制。

### 连接电脑（局域网 / Tailscale / ZeroTier）

1. 电脑端托盘右键 →「手机访问（连接 KK Go 手机版）…」→ 复制 `http://<电脑局域网IP>:18633/?token=…`；
2. 手机 App 首页切到「连接电脑」→ 粘贴地址 → 连接并进入。首页与设置页均提供远程地址粘贴与连接入口；连接成功后会记住最近 4 条连接地址（host:port 胶囊，点击回填、长按移除）。

## 检查更新

- **入口**：首页右上角版本胶囊 / 设置页「软件更新」卡片（检查更新 / 下载并安装）；启动 1.5 秒后静默检查一次（同一版本只提示一次）；进入 DSH 界面后顶栏出现「新版本 vX」角标。
- **检查通道**（自动按顺序回退）：GitHub Releases API → 国内 CDN 更新清单 `update.json`（`cdn.jsdelivr.net` / `gcore.jsdelivr.net`）→ `releases.atom` + 资产页。手机版版本号从 APK 资产名 `KKGo-Mobile-<version>.apk` 解析，同一 Release 存在多个 APK 时自动取版本号最大的。
- **下载与校验**：系统 `DownloadManager` 下载（通知栏进度、可切后台），GitHub 直连失败自动切换 `gh-proxy.com` / `ghproxy.net` 镜像；下载完成计算 SHA-256 并与发布校验值比对，通过后调起系统安装器覆盖安装；未授权「安装未知应用」会先引导授权。
- **断点/后台恢复**：下载任务与校验信息保存在 SharedPreferences，App 被切后台或重建后回到前台会自动恢复进度或直接拉起已校验的安装包。

## 目录结构

- `android/app/src/main/java/com/schvinkk/kkgo/mobile/MainActivity.java`：原生壳（四 Tab、首页/引擎中心/文件管理/设置、更新中心、WebView 桥接与主题注入）
- `KkUi.java`：浅色设计系统与通用控件（卡片、按钮、分段、信息行、图标按钮等）
- `KkDialog.java`：统一自绘对话框（提示、确认、输入、多行 JSON 粘贴、日志查看、动作面板）
- `KkIconView.java`：42 种 Canvas 线性图标，不依赖第三方图标库与 emoji
- `ArmorWorkshop.java`：破甲工坊数据层（内置提示词读取、分类/搜索/收藏/自定义、跨端 JSON 导入导出）
- `ShizukuManager.java`：Shizuku 状态监听、授权引导与 ADB shell 命令执行（30 秒超时、256KB 输出截断）
- `LocalEngine.java`：本机引擎管理（存储预检、首次解压、proot 启动、网络切换 DNS 刷新、AGENTS.md/npm 镜像初始化、token URL 捕获、超时/重启/诊断记录、局域网具体网卡绑定与地址归一化、proot 快捷终端命令、运行时自检、临时文件清理、轻量修复）
- `BackupManager.java`：数据与备份中心（范围备份/恢复、每日自动备份与保留 3 份、导出、清理残留）
- `TarGzWriter.java`：纯 Java 流式 tar.gz 写入器（PAX 中文/超长路径支持、进度回调）
- `LocalEngineService.java`：本机引擎前台保活服务（WakeLock、低优先级通知、通知栏停止引擎）
- `AppUpdateManager.java`：检查更新（GitHub API → 国内 CDN update.json → releases.atom 回退）、版本比较、镜像地址、SHA-256 校验
- `ApkProvider.java`：更新 APK 专用只读 ContentProvider（供系统安装器安全读取已校验安装包）
- `TarGzExtractor.java`：纯 Java 流式 tar.gz 解包器
- `android/app/src/main/assets/kkgo-mobile-theme.css`：DSH 网页主题（桌面端同款浅色主题 + 手机窄屏适配 + KK Go 品牌样式）
- `android/app/src/main/assets/` 其余文件：`offline-rootfs.bin`、`dsh-runtime.bin`、`glibc-python.tar.gz`、`python-support.bin`、`pnpm-runtime.bin`、`ca-certificates.crt`、`register-builtin-plugins.py`、`builtin-plugins.json`、`armor-prompts.json`（14 条破甲提示词）
- `android/app/src/main/jniLibs/arm64-v8a/`：`libproot.so`、`libprootloader.so`、`libprootloader32.so`、`libtalloc.so`、`libandroidshmem.so`
- `build-apk.ps1`：aapt2 + javac + d8 + zipalign + apksigner 打包脚本（保持 UTF-8 BOM）

## 构建

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File D:\kkgo-src\mobile\build-apk.ps1 -Version 2.8.0 -VersionCode 14
```

产物输出到 `dist/KKGo-Mobile-2.8.0.apk` 与 `.sha256`。

> 仓库体积说明：`offline-rootfs.bin`（304 MB）、`dsh-runtime.bin`（210 MB，DSH 0.2.2-rc.5 + Node v24.22.1）超过 GitHub 单文件 100 MB 限制，不随 git 源码提交；源码与其余素材均已入库，核心引擎素材可直接从 Release 的 APK 资产或构建机 `android/app/src/main/assets/` 获取。

## Shizuku 使用前提

Shizuku 控制台需要手机已安装并启动 [Shizuku](https://shizuku.rikka.app/)（Android 11+ 可通过无线调试启动；部分厂商系统需在开发者选项中开启「USB 调试（安全设置）」）。首次进入「Shizuku 权限」页按提示申请授权即可；不想使用 Shizuku 时其余功能完全不受影响。不熟悉命令的用户建议只使用内置快捷查询；任何非只读命令都会先弹窗确认。

## 运行时素材来源与许可

- Ubuntu 24.04 arm64 离线 rootfs、Node.js 24、DSH 0.2.2 运行时包与 proot 原生库来自 MIT 许可的开源项目 **DSHA**（Copyright (c) 2026 qiannianhuanxiang）的离线构建输入资产；proot 来自 Termux（MIT）。本仓库复用其公开运行时资产，并采用其 MIT 许可的 `register-builtin-plugins.py` 启动脚本（精简了 `builtin-plugins.json` 为本项目实际内置的插件名单），在 KK Go 自研启动器中集成，不包含其 Java 源码。
