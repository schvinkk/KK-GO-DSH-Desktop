# KK Go 桌面版 v3.1.8 — 代码签名版（含 v3.1.7 全部插件修复）

> 覆盖安装即可，不用卸载、不会丢数据。运行时内核仍是 dsh `0.2.2-rc.5` / 便携 Node `v24.22.1` / 内置 pnpm `10.34.10`。

## 本次新增：真正的代码签名（补齐 v3.1.7 的缺口）

- 新增仓库脚本 `sign.ps1`：在当前用户证书库创建/复用 `CN=KK Go Code Signing` 代码签名证书（SHA256），把公钥证书导入 `CurrentUser\Root`，用 `Set-AuthenticodeSignature` 签名；时间戳服务器不可达时回退为不带时间戳签名。
- `build.ps1` 原先引用了但仓库里不存在的 `sign.ps1` 已补齐，打包流程恢复为：先签 `app\KK Go.exe` → Inno 打包 → 再签安装包。
- 实测：`app\KK Go.exe` 与 `KKGo-Setup-3.1.8.exe` 的 Authenticode 签名在本机校验 `Status = Valid`，签名者 `CN=KK Go Code Signing`。
- 说明：这是**自签证书**，本机受信任；换到别的电脑第一次运行仍可能提示「未知发布者」，点「仍要运行」即可，彻底消除需商业 OV/EV 证书；同 `app\docs\数字签名指南.md`。

## 同时包含 v3.1.7 的插件安装/更新修复

1. **插件市场拒绝安装/更新**（`this host is 3.1.5 — refused before installing`）：`build.ps1` 不再把 KK Go 应用版本写进 `app\dsh\package.json`；内核版本保持 `0.2.2-rc.5`（实测 `dsh --version` 与 dshmarket `dshHostInfo()` 都返回 `0.2.2-rc.5`）。
2. **`ERR_PNPM_UNEXPECTED_STORE`**：启动器 `RepairProfileForPlugins()` 自动把 `profile\.npmrc` 的 `store-dir` 对齐到 `node_modules/.modules.yaml` 记录的 store。
3. **cordis 双实例**：老 profile 自动补 `pnpm.overrides["@deepseek-ai/cordis"] = "4.1.0"`。
4. **内置 pnpm 已接线**：实测 `dsh plugin --profile web add dsh-lingxi-tabbit-models-0.1.3.tgz` 用随包 pnpm 安装 exit 0。

## 校验（发布前实测）

- Inno 编译前签名 `app\KK Go.exe`、编译后签名 `KKGo-Setup-3.1.8.exe`；`Get-AuthenticodeSignature` 两个文件均为 `Valid`；
- 构建日志确认 `dsh kernel version kept: 0.2.2-rc.5`、`ui-brand-kkgo` 品牌层双闸门通过、真实启动 `--startup` 冒烟通过；
- 安装包文件名 `KKGo-Setup-3.1.8.exe`，`关于 KK Go` 显示版本 `3.1.8`。

| 文件 | 说明 |
|---|---|
| `KKGo-Setup-3.1.8.exe` | Windows x64 安装包（已代码签名） |
| `KKGo-Setup-3.1.8.exe.sha256` | SHA-256 校验值 |