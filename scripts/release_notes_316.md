# KK Go 桌面版 v3.1.6 — 根治 BOM 启动崩溃、随包自带 pnpm、裁剪遥测占用

> 这一版把上一轮排障中手工打上的修复全部固化进打包工程，避免换机器、重装后复发。
> **直接下载下面的安装包，覆盖安装即可，不用卸载、不会丢数据。**

## 🔧 本次修了什么

### 1. 根治 UTF-8 BOM 导致的启动崩溃（致命 bug）

- **根因**：profile / 插件清单的 `package.json` 若带 UTF-8 BOM（PowerShell 5.1 的
  `-Encoding utf8` 默认会写出 BOM），上游 `JSON.parse` 遇到 BOM 直接抛
  `Unexpected token '﻿'`，服务进程退出，端口 18632 监听不到，界面起不来。
- **修复**：
  - 入口 `bin.js`、worker 引导脚本注入 BOM 容错的 `JSON.parse` 包装；
  - 清单解析（`readProfileManifest`）显式去掉 BOM 再解析；
  - profile 模板 `package.json` 改为**无 BOM UTF-8** 写盘，从源头不再产生 BOM；
  - 上述补丁由构建期 `patch-runtime.js` 幂等注入，带语法自检、失败回滚，不会落坏文件。

### 2. 随包自带 pnpm，不再依赖外部包管理器

- 内置 **pnpm 10.34.10** 到 `tools\pnpm`，插件安装/重装依赖直接走随包 pnpm；
- 启动器按安装目录解析 pnpm 路径（环境变量 `KKGO_PNPM_CMD` 可覆盖），不写死盘符；
- 缺包时不再出现「pnpm 命令找不到」。

### 3. 锁定 cordis 4.1.0，消除双实例冲突

- profile 模板通过 `pnpm.overrides` 把 `@deepseek-ai/cordis` 锁到 **4.1.0**，
  避免解析到 4.2.1 造成两个 cordis 实例、插件注册异常。

### 4. 裁剪开发态、遥测与推荐占用

- 关闭 HMR、client-hmr、开发调试上下文（`hmr` / `client-hmr` / `harness-dev-context`）；
- 关闭 otel、会话遥测、桌面产品埋点、产品分析上报（`otel` / `session-telemetry-otel` / `desktop-product-telemetry` / `product-analytics`）；
- 说明：`experimental-inspector` / `session-inspector` 与创意建议、插件推荐系列插件不在 web profile 默认装载清单里，覆盖层写不存在的 id 会让 `--patch` 直接报 `entry not found`，故不列入（发布前已从 patch 中移除并注明原因）。

### 5. 内核不再硬锁定

- 本版默认内核 `0.2.2-rc.5`（已验证兼容），但不与任何端硬绑定；
- 后续可通过 `-DshVer` / `DSH_VER` / `build.config.json` 的 `dshVer` 自行升级内核。

## 🧪 这次怎么验证的

- 用上游原始备份（`.orig.bak`）在模拟目录里跑 `patch-runtime.js`：BOM 包装、清单去 BOM、
  pnpm 默认值三处补丁全部命中，`node --check` 语法校验通过，重复执行幂等不叠加；
- `--dump-config` 核对被关闭条目在实际装载清单中存在；
- 回归干净环境路径，无副作用。

## ✅ 从 v3.1.5 覆盖升级（保姆级）

1. 下载 `KKGo-Setup-3.1.6.exe`。
2. **不用先卸载**，直接双击运行，一路下一步。
3. 安装程序会自动结束正在运行的 KK Go 和它的 Node 内核（只结束本软件自己的进程）。
4. 装完重新打开 KK Go —— 数据目录、会话、凭据都在。

> 想确认是不是新版：托盘图标右键 → **关于 KK Go**，版本号应显示 `3.1.6`。

### 6. 构建链修复（发布前补齐）

- `build.ps1`：品牌层安装（原 5.5 步）前移到冒烟闸门（6.5 步）之前 —— 全新克隆构建时 `app/profiles/kkgo.patch.yml` 尚未落盘，旧顺序必然失败；品牌层脚本本身幂等。
- `runtime/profiles/kkgo.patch.yml`：移除未装载条目的 id（见上）。
- 发布包实测通过：manifest 校验 → 真实启动 `--startup` 冒烟 → 品牌层闸门 A/B（`ui-brand-kkgo` 生效、`ui-brand-official` 禁用、页面标题 `KK Go`）→ Inno 编译。
## 📦 内置功能/插件清单

- **内核**：DeepSeek Harness（dsh）`0.2.2-rc.5` + 便携 Node `v24.22.1` + 内置 pnpm `10.34.10`，随包自带，无需另装开发环境。
- **品牌插件**：`dsh-kkgo-brand`（KK Go 专属品牌，已注册为安装依赖）。
- **桌面功能**：原生窗口（WebView2，失败自动回退 Edge 应用窗口/浏览器）、托盘常驻、
  打开窗口、重启服务、停止服务释放内存、更改数据目录、开机自启、检查更新、
  打开数据目录、查看日志、关于 KK Go、退出。
- **数据目录**：默认 `安装目录\KK Go Data`（非 C 盘），可用托盘菜单随时改到任意盘；
  卸载只删程序与快捷方式，不动数据。
- **网络**：首次启动若本地端口被防火墙拦截，会请求一条仅允许本机的放行规则（UAC 确认）。
