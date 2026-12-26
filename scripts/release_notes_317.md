# KK Go 桌面版 v3.1.7 — 修复插件市场「拒绝安装/更新」与构建链健壮性

> 覆盖安装即可，不用卸载、不会丢数据。运行时内核仍是 dsh `0.2.2-rc.5` / 便携 Node `v24.22.1` / 内置 pnpm `10.34.10`。

## 🔧 修复：插件安装 / 更新失败（重点）

本机实测安装版日志里的三种真实报错，逐个根治：

1. **插件市场直接拒绝安装/更新（`this host is 3.1.5 — refused before installing`）**
   - 根因：旧 `build.ps1` 把 KK Go 的**应用版本号**写进了 `app\dsh\package.json` 的 `version` 字段。
     dshmarket 的宿主兼容检查、插件管理器、`dsh --version` 都把这个字段当作 **dsh 内核版本**读取；
     被写成 `3.1.5` 后，所有声明 `engines.dsh: ">=0.1.5-rc.1 <0.3.0"` 的插件都不满足区间，插件市场和插件更新直接被拒。
   - 修复：`build.ps1` 不再戳这个字段，改为**校验并保持内核版本 = `dshVer`（0.2.2-rc.5）**，写错会被自动纠偏并在构建日志打印。
2. **`ERR_PNPM_UNEXPECTED_STORE`（node_modules 与 pnpm store 不一致，装/更任何插件都失败）**
   - 根因：历史安装的 `node_modules` 链接自旧 store（如 `D:\.pnpm-store\v10`），后来 `.npmrc` 的 `store-dir` 指向了别的目录，pnpm 拒绝混用。
   - 修复：启动器启动时执行幂等的 profile 自愈 `RepairProfileForPlugins()`：
     读 `node_modules/.modules.yaml` 里记录的 `storeDir`，与 `profile\.npmrc` 的 `store-dir` 比对，不一致就把 `.npmrc` 对齐到 `node_modules` 正在用的 store，并写 `desktop.log`（`profile 自愈: pnpm store-dir 对齐现有 node_modules -> ...`）。
3. **插件解析到 `@deepseek-ai/cordis@4.2.1`（双实例/peer 警告）**
   - 修复：新 profile 模板自带 `pnpm.overrides["@deepseek-ai/cordis"]="4.1.0"`；老 profile 缺这条时启动器自愈自动补写（`profile 自愈: 写入 pnpm.overrides ...`）。
4. **内置 pnpm 已接线并验证**：`NativeLauncher` 把 `KKGO_PNPM_CMD` 设为 `<安装目录>\tools\pnpm\pnpm.cmd`，`patch-runtime.js` 把插件管理器的 pnpm 默认命令改为 `process.env.KKGO_PNPM_CMD || "pnpm"`（构建产物 `dsh-plugin-manager/lib/index.js` 已确认含该补丁）。

> 升级提示：如果之前手工改过 `profile\.npmrc` / `package.json`，新版启动时会自动对齐，无需再动配置；升级后打开插件市场即可正常安装和更新。

## 其他修复

- **图标步骤不再覆盖仓库图标**：`build.ps1` 优先使用仓库自带 `icon\whale.ico`，缺失时才尝试官方源 Pillow / 手绘兜底；不再每次构建改写 tracked 的 `app\whale.ico`。
- **Inno Setup 下载容错**：直链被网络重置时自动重试并退回 GitHub API release asset 端点，不再因一次连接重置中断打包。
- **版本号全链一致**：`build.config.json`、`installer.iss`（`MyAppVersion` 与输出文件名 `KKGo-Setup-3.1.7.exe`）、`Launcher.cs`、README、`app/docs/使用说明.md` 统一 3.1.7。
- **发布说明校准**：修正 `release_notes_316.md` 中“创意建议/插件推荐已关闭”的不实描述；新增本说明。
- **仓库整洁**：同步提交 `app\whale.ico`（与 `icon\whale.ico` 同字节）。

## 校验（发布前实测）

- 构建日志确认 `dsH kernel version kept: 0.2.2-rc.5`（安装包内 `dsh\package.json version` 不再是 3.1.7）；
- 品牌层闸门 A（`--dump-config` 含 `ui-brand-kkgo`、`ui-brand-official` 已禁用）+ 闸门 B（真起服务抓 HTML，boot 清单含 `ui-brand-kkgo`、标题 `KK Go`）；
- 真实启动 `KK Go.exe --startup` 冒烟：dsh 服务监听成功；
- Inno Setup 6.7.3 编译成功。

## 覆盖升级

1. 下载 `KKGo-Setup-3.1.7.exe`（同目录 `.sha256` 校验）。
2. 不用先卸载，直接双击一路下一步；安装器会先结束正在运行的 KK Go 与内核。
3. 托盘右键 → 关于 KK Go，版本显示 `3.1.7`；打开插件市场安装/更新插件验证恢复正常。

| 文件 | 说明 |
|---|---|
| `KKGo-Setup-3.1.7.exe` | Windows x64 安装包 |
| `KKGo-Setup-3.1.7.exe.sha256` | SHA-256 校验值 |