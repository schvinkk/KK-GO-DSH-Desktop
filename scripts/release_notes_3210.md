# KK Go v3.21.0 · 手机版 2.13.0 连接可靠性修复（扫码黑屏 / 相册二维码 / 手电筒 / 剪贴板 / 401 引导）+ 桌面 3.21.0

> 下载前请对照各文件 `.sha256`。手机版同签名（`CN=KK Go Mobile`，SHA-256 `f84bca2d…d330a9`）可直接覆盖 2.7–2.12 老版本，数据、已解压运行时与连接记录保留；versionCode 19 / versionName 2.13.0。

## 一、手机版 2.13.0（versionCode 19）— 这一轮修的是「连得上」的硬 Bug

1. **扫码相机不再永久黑屏（生命周期真 Bug）**
   - 旧版 `QrScanDialog` 在 `surfaceDestroyed` 直接 `releaseCamera()` 并把 `released=true`，切后台、锁屏、弹系统权限框、分屏回来后再也不会重新打开相机，只能看到黑预览。
   - 现拆分为 `closed`（仅对话框关闭时置位）与 `surfaceReady`：`surfaceDestroyed` 只暂停并释放相机，`surfaceCreated` 自动重启预览；对话框 dismiss 才退出相机 HandlerThread。
2. **扫码更好用**
   - 新支持手电筒按钮（`FLASH_MODE_TORCH`，无闪光灯设备自动隐藏）；
   - 900ms 后开始的周期自动对焦；
   - `OrientationEventListener` 跟随横竖屏实时纠正预览方向（旧版只在启动时算一次）；
   - 识别先全幅 `HybridBinarizer`，再中心 72% 区域 `Hybrid` / `GlobalHistogram` 双二值化回退，并保留 90° 旋转再试；拍屏幕反光、二维码偏小识别更稳。
3. **从相册选二维码（相机不可用也能连）**
   - 扫码页底部新增「从相册选二维码」按钮 → 系统 `ACTION_OPEN_DOCUMENT` 选图 → 后台线程采样解码（最长边约 1800px，`RGBLuminanceSource` + ZXing，含 R/B 交换反色兜底）→ 走与相机扫码同一套安全回填逻辑。
   - 相机被占用、权限被拒、或用户对着同一台电脑截二维码图时都能完成连接。
4. **权限与剪贴板**
   - 相机权限被永久拒绝（系统不再弹窗）时，给出对话框「去设置授权 / 从相册选二维码 / 取消」，不再只弹一条 toast 无路可走。
   - Android 10+ 剪贴板读取改到 `onWindowFocusChanged(true)` 后延迟 350ms 执行（`onResume` 阶段读通常为空），解决「复制了连接地址却不出现一键填入条」。
5. **URL 与连接细节**
   - `cleanPastedUrl`：支持大小写 `HTTP://`/`HTTPS://`，裁剪分享文案中的中英文标点、右括号、引号、书名号与 `<>` 尾部符号；
   - `normalizeUrl`：地址里已有空 `token=` 时正确替换为手动 token，不再追加第二个 `&token=`；
   - 新增 `hasTokenParam` / `isLoopbackUrl`：按解析后的 host 精确判断 `127.0.0.1` / `localhost` / `::1`，不再被 token 字符串误伤本机/远端判断与持久化；
   - `onReceivedHttpError`：主框架 401/403 显示「访问被拒绝，token 可能已过期（重启电脑端/DSH 后 token 会变化），请重新复制或扫描最新地址」引导页并保留修改地址入口；4xx/5xx 均有可读错误页；修复错误覆盖层出现后 `onPageFinished` 仍把顶栏状态点刷新成绿色的问题。
6. **保留 2.12.0 能力**：扫一扫、剪贴板地址识别、手动 token 折叠、引擎中心状态总览去大边框、运行态去掉重复大标题、对话顶栏 32dp（图标 28dp）、底栏与按钮收紧、卡片圆角 13dp / 内边距 10.5dp / 页面边距 12dp、文件搜索排序/文本与图片预览/导出/重命名/删除二次确认、最近 4 条连接胶囊。

## 二、完整离线版 APK（主推）与轻量版

| 文件 | 大小 | SHA-256 |
| --- | --- | --- |
| `KKGo-Mobile-2.13.0.apk`（完整离线版，装好首启零联网） | 345,938,476 B（约 330 MB） | `1151c376c66aa94f9c8a8d8959879e9d7a016ec9b593dd50a00bf54236d8e098` |
| `KKGo-Mobile-2.13.0-Lite.apk`（轻量在线版） | 12,462,458 B（约 11.9 MB） | `77fca8a82890b192da4fd8b4af3ce98e2e4f2fca30cf4ae6d120b46921f74a0c` |

- 完整离线版内置瘦身 Ubuntu 24.04 arm64（123,525,221 B，SHA-256 `d2c5b2c2…c8b078`）与 DSH 0.2.2-rc.5 / Node v24.22.1（209,950,725 B，SHA-256 `6476e3bf…53c53eb`），首次点「启动本机 KK Go」直接从 APK 释放并 SHA-256 校验，全程无需联网。
- 轻量版保留 `.part` 断点续传、多镜像、断点续解。
- 两个 APK 均已 `aapt2 dump badging` 校验：versionCode 19 / versionName 2.13.0，`CAMERA` 权限（camera/autofocus 为可选特性不强制）；dex 含 `decodeQrImageAsync` / `openQrImagePicker` / `isLoopbackUrl` / `hasTokenParam` / `scheduleClipboardHintRefresh` / `onPickImage` / `2.13.0` 等新实现。
- 仍建议通过 DSH 插件 `kkgo-dsh-mobile-link-1.0.0.tgz`（42 KB，本 Release 附件含同款）连接任意 DSH 0.2.x：`dsh plugin --profile web add <tgz路径>` 后重启 DSH，侧栏「手机连接」生成带 token 地址与离线二维码，手机「扫一扫」/「从相册选二维码」/粘贴即可连接，无需安装 KK Go 桌面端。

## 三、桌面版 3.21.0

- `KKGo-Setup-3.21.0.exe`：374,796,136 B（约 357.4 MB），SHA-256 `40ae25612a98d81eba839bbc3d211872ae8c0317faf90ad2c6d549e37701f9ea`，Authenticode `Valid`（`CN=KK Go Code Signing`）。
- 内嵌手机版 2.13.0 轻量 APK（`KKGo-Mobile-2.13.0-Lite.apk`，12,462,458 B），覆盖安装保留全部会话/模型/插件配置；DSH 0.2.2-rc.5 / Node v24.22.1 内核沿用。
- `runtime.json` 中 rootfs / 内核 URL 与 APK 内 `runtime-bundle.json` 统一指向 `v3.21.0`；两个 tar.gz 的 SHA-256 与上一版一致（未改运行时内容）。

## 四、验证与边界

- **已实测**：Windows 上 javac / d8 / aapt2 / apksigner 真实构建成功（仅 Shizuku 依赖注解告警），离线与轻量双 APK 均签名并生成 `.sha256`；`aapt2 dump badging`、zip/dex 检查（versionCode 19、2.13.0、CAMERA、新方法字符串、离线包两份 ZIP_STORED tar.gz 与 `runtime-bundle.json` 指向 v3.21.0）通过；桌面 `build.ps1` 真实构建通过，`Get-AuthenticodeSignature` 为 Valid，内嵌 APK SHA-256 与 2.13.0 Lite 一致，并生成 `.sha256`。
- **未实测边界**：本机/云端构建机均无 Android 真机、模拟器或 adb；原生相机扫码切后台回归、相册选图解码、剪贴板焦点读取与真机首启解压需在真机上最终验收（代码路径均已完整静态实现与编译校验，无 TODO/占位）。
