# KK Go v3.20.0 · DSH 手机连接插件 1.0.0 + 手机版 2.12.0 扫一扫/剪贴板识别 + 引擎与顶栏再收紧

本次正面回应两件事：① **别人只用 KK Go 手机版、没装 KK Go 桌面端，也要能连上自己的 DeepSeek Harness**——新增独立 DSH 插件 `kkgo-dsh-mobile-link`；② **手机版「正在运行 / 127.0.0.1 地址」的大边框、大标题与顶栏底栏继续收紧**，并补上扫码连接、剪贴板识别这类真正常用的细节。

## 一、DSH 插件 `kkgo-dsh-mobile-link` 1.0.0（无需 KK Go 桌面端）

源码在仓库 `dsh-plugin/kkgo-mobile-link/`，npm 包名 `kkgo-dsh-mobile-link`，Release 附件 `kkgo-dsh-mobile-link-1.0.0.tgz`（43,310 B，SHA-256 `131acb289df620fe7b7236b8d26519676a24ba35a83d4fcd504eae51c1911a2b`）。

**安装（任意 DSH 0.2.x）**

```bash
dsh plugin --profile web add <下载路径>/kkgo-dsh-mobile-link-1.0.0.tgz
# 重启 DSH Web 后，侧栏工作台分组出现「手机连接」
```

**能力**
- 在 DSH 进程内起本地局域网/组网反向代理（HTTP + WebSocket 升级代理），把 DSH 的 Web 端口安全暴露给同一 Wi-Fi / Tailscale / ZeroTier 下的 KK Go 手机版；Host / Origin / Referer 重写，Location / Set-Cookie 回写。
- 端口默认 18633，冲突自动在 18633–18652 顺延；按具体 IPv4 网卡分别绑定（Wi-Fi / 有线 / Tailscale / ZeroTier / 虚拟网卡分类评分），**不监听 0.0.0.0**；默认只接受 RFC1918 私网与 CGNAT 100.64/10，无局域网地址时退回 127.0.0.1。
- 仅 DSH owner 可管理：`/api/kkgo-mobile/{status,qr.svg,config,refresh,restart}`；配置存入 `$DSH_HOME/kkgo-mobile-link.json`。
- 侧栏「手机连接」面板：运行状态、端口、已连接终端数、请求数；带**当前 DSH token** 的地址一键复制；**离线生成 SVG 二维码**（不依赖外网二维码服务）；多网卡选择、端口设置、停止/开启、重新检测网络、重启桥接、三步引导与排障提示。
- 停止桥接采用优雅排空（在途请求不会被掐断），修复了经桥接切端口时触发重启的那条请求被中断的问题。
- 零第三方运行时依赖（只内置 MIT 许可的 `qrcode-generator` 2.0.4，附 `THIRD_PARTY_NOTICES.md`）。

**真实验证**
- `npm test` 7/7 通过（网卡分类、端口顺延、HTTP/WS 代理、二维码、服务生命周期含在途请求切端口）。
- 真实安装进 DSH 0.2.2-rc.5（Node 24）web profile 并冷启动；`scripts/verify_dsh_mobile_link.mjs` 走手机路径：桥接 token 登录 → 经桥接加载 DSH 首页 200（41,514 B HTML）→ 状态接口运行中 → 二维码 SVG（9,205 B）→ 匿名访问 401 全部通过。
- 无头 Chromium 经桥接打开 DSH：侧栏出现「手机连接」，面板渲染状态/地址/二维码/设置/引导，控制台无 error/warning、无横向溢出；通过桥接实时 POST 切端口 18633↔18640 均成功。

## 二、手机版 2.12.0（versionCode 18，同签名可直接覆盖 2.11.0）

**连接电脑更省事**
- 远程连接卡新增「扫一扫」：原生 Camera + SurfaceView 预览、后台 HandlerThread 节流解码，ZXing core 3.5.3 离线解码（`MultiFormatReader` / `HybridBinarizer` / `PlanarYUVLuminanceSource`，必要时尝试旋转 90°）；识别 `kkgo://connect?url=&token=` 深链与 http(s) 地址，仅允许本机/局域网/组网地址，只回填输入框并提示，点「连接并进入 KK Go」才跳转。
- `CAMERA` 权限按需申请并有拒绝说明；camera / autofocus 声明为可选特性（不强制安装设备必须有相机）。
- 剪贴板识别：首页远程模式回到前台读取剪贴板，若是合法私网连接地址则显示「已识别剪贴板中的连接地址 · 点击填入」条（不展示其它剪贴板内容）；手动 token 输入默认折叠为「地址没带 token？手动填写」，扫到/粘贴无 token 地址时自动展开。
- 说明：连接 KK Go 桌面端或装了 `kkgo-dsh-mobile-link` 插件的 DSH 均可扫码/粘贴地址。

**边框、标题、胶囊再收紧（小屏优先）**
- 引擎中心状态总览（「● 运行中」+ `127.0.0.1:…`）不再套白底大卡片边框，平铺在页面底色上；运行态隐藏与状态行重复的「本机引擎运行中」大标题/副标题，合并成一行「DSH … · Node.js … · 已就绪」。
- 首页本机卡运行/启动时收起重复说明，状态改为「服务已就绪 · 点击下方进入 KK Go 对话」。
- 首页品牌栏（logo 30dp / 17sp / PRO 8.5sp / 版本 10.5sp）、模式切换 38→34dp、对话页原生顶栏 34→32dp（按钮 30→28dp）、底部导航图标盒 24→22dp、引擎/连接/子按钮 40→38/34dp、输入框 padding 11/9→10/8、KkUi 卡片圆角 13dp / 内边距 10.5dp、描边 `#E9EEF5/#DFE7F1`。
- 2.11.0 的 12dp 页边距、纯文字状态、4×2 磁贴、全部子页与弹窗收紧、文件搜索/排序/文本与图片预览/导出/重命名/删除、最近连接全部保留。

## 三、桌面版 3.20.0

- 内嵌手机 2.12.0 轻量 APK；DSH 0.2.2-rc.5 / Node v24.22.1 沿用；`KKGo-Setup-3.20.0.exe` 374,759,728 B（约 357.4 MB，SHA-256 `450a2f6ec06f1604b6b4a60db1b42a0fc95ffa28fcbcbcf274577e58aeb62d74`，Authenticode Valid，`CN=KK Go Code Signing`）。

## 四、Release 资产与校验

| 资产 | 大小 | SHA-256 |
|---|---:|---|
| `KKGo-Setup-3.20.0.exe` | 374,759,728 B | `450a2f6ec06f1604b6b4a60db1b42a0fc95ffa28fcbcbcf274577e58aeb62d74` |
| `KKGo-Mobile-2.12.0.apk`（完整离线版） | 345,901,612 B | `315a52f02b9285d2ee9d8d4f5337560e80b039e4b3544e771292d247a1403644` |
| `KKGo-Mobile-2.12.0-Lite.apk`（轻量在线版） | 12,425,594 B | `96bcf441610c84c23d9f72dca0e634b1f146a418df259c0973e7477dbd237693` |
| `kkgo-dsh-mobile-link-1.0.0.tgz`（DSH 插件） | 43,310 B | `131acb289df620fe7b7236b8d26519676a24ba35a83d4fcd504eae51c1911a2b` |
| `kkgo-rootfs-arm64.tar.gz`（基础系统，Lite/运行时分发） | 123,525,221 B | `d2c5b2c29440ebe7041f8a03dd755fdb7a39ca1d160643c5f391c2d128c8b078` |
| `kkgo-runtime-dsh-0.2.2-rc.5-node-v24.22.1.tar.gz`（DSH 内核，Lite/运行时分发） | 209,950,725 B | `6476e3bfb4de932b484109eea9a7c8c065fe0cc69a5f5864b0e5d370853c53eb` |

同时附带 `update.json`、`runtime.json` 与各资产 `.sha256`。完整离线 APK 内嵌 `runtime-bundle.json` 与 `runtime.json` 的 rootfs / 内核 URL 已统一指向 `v3.20.0`，两份 tar.gz 在 APK 内为 ZIP_STORED 且 size/SHA-256 与 `runtime.json` 一致。

## 五、验证范围与已知边界

- **已实测**：插件单元测试 7/7；真实 DSH 0.2.2-rc.5 安装启动 + 手机路径端到端验证 + 无头 Chromium 面板验证；手机 APK javac / d8 / aapt2 / apksigner 真实构建，`aapt2 dump badging` 校验 versionCode 18 / versionName 2.12.0 与 CAMERA 权限，dex 校验含 `QrScanDialog` / `openQrScan` / `refreshClipboardHint` / `2.12.0` / `kkgo-mobile-link`；离线包资产校验；桌面安装包构建与 Authenticode 验证。
- **未在本机验证**：本机没有 Android 真机 / 模拟器 / adb，**原生相机扫码、剪贴板识别弹条、新紧凑布局的实际观感、真机首启解压**需在真机上最终验收；桌面安装包本轮只做了构建与签名校验，未执行静默安装。
