/*
 * KK Go - dsh 运行时自愈补丁（构建期执行，见 build.ps1 第 5 步）
 *
 * 本脚本在打包时对刚从 npm 拉下来的 dsh 内核做最小、可回滚的表达式级修补，
 * 复现线上排障时手工打上的几处修复。所有补丁都满足：
 *   - 幂等：带对应 [KKGO-*] 标记即跳过，重复执行不会叠加
 *   - 语法自检：写盘前用 node --check 校验，校验不过回滚、绝不落坏文件
 *   - 失败安全：任何单点失败只 SKIP，整体以 0 退出，绝不因补丁阻断出包
 *
 * 目前覆盖的自愈项：
 *   A. content.some 数组守卫（rc.5 dsh-api-session-controller 裸 content 崩溃）
 *   B. BOM 容错：入口 bin.js 与 worker 引导脚本注入 BOM 容忍的 JSON.parse 包装
 *   C. 清单解析显式去 BOM（dsh-app-boot 读 profile/plugin 清单）
 *   D. 内置 pnpm：插件管理器默认命令走随包自带的 tools\pnpm（KKGO_PNPM_CMD 可覆盖）
 *
 * 用法: node patch-runtime.js   (仓库根目录；兼容旧 packaging/ 目录)
 */
'use strict';
const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');

const MARK_BOM = '[KKGO-BOM-JSON]';
const MARK_PNPM = 'KKGO_PNPM_CMD';

// ---------- 目标定位 ----------
// 打包后布局: <repo>/app/dsh/lib/bin.js，<repo>/app/dsh/node_modules/@deepseek-ai/*
function resolveAppDir() {
  const candidates = [
    path.join(__dirname, 'app'),
    path.join(__dirname, 'packaging', 'app'),
    __dirname,
  ];
  for (const c of candidates) {
    if (fs.existsSync(path.join(c, 'dsh', 'lib', 'bin.js'))) return c;
  }
  return candidates[0];
}

function resolveScopeRoot(appDir) {
  const candidates = [
    path.join(appDir, 'dsh', 'node_modules', '@deepseek-ai'),
    path.join(__dirname, 'app', 'dsh', 'node_modules', '@deepseek-ai'),
    path.join(__dirname, 'node_modules', '@deepseek-ai'),
  ];
  for (const c of candidates) if (fs.existsSync(c)) return c;
  return candidates[0];
}

// 支持 --dsh=<目录>（或环境变量 KKGO_PATCH_DSH_DIR）指向自定义 dsh 目录：
// 更新中心的「内核升级」会在临时目录里下载新版内核，打完同样的补丁后再原子切换。
function argValue(name) {
  const prefix = name + '=';
  for (const a of process.argv.slice(2)) {
    if (a.startsWith(prefix)) return a.slice(prefix.length).replace(/^"|"$/g, '');
  }
  return '';
}
const OVERRIDE_DSH = argValue('--dsh') || process.env.KKGO_PATCH_DSH_DIR || '';
const APP_DIR = resolveAppDir();
const DSH_MAIN = OVERRIDE_DSH ? path.resolve(OVERRIDE_DSH) : path.join(APP_DIR, 'dsh');
const SCOPE_ROOT = OVERRIDE_DSH
  ? path.join(DSH_MAIN, 'node_modules', '@deepseek-ai')
  : resolveScopeRoot(APP_DIR);

// ---------- 通用读写 + 语法自检 ----------
function readSource(file) {
  return fs.readFileSync(file, 'utf8');
}

// 写盘前 node --check；失败则回滚临时文件、不落盘。
function writeChecked(file, source, label) {
  const dir = path.dirname(file);
  const base = path.basename(file);
  const tmp = path.join(dir, base + '.dshpatch.tmp.js');
  try {
    fs.writeFileSync(tmp, source, 'utf8');
    execFileSync(process.execPath, ['--check', tmp], { stdio: 'ignore' });
    fs.renameSync(tmp, file);
    console.log('PATCHED (syntax verified):', label);
  } catch (e) {
    try { fs.unlinkSync(tmp); } catch (_) {}
    console.log('SKIP (syntax check failed, rolled back):', label, '-', String(e.message).split('\n')[0]);
  }
}

// ---------- A. content.some 数组守卫（既有补丁） ----------
// 只把裸变量 content.some( 替换为 (Array.isArray(content)?content:[]).some(；
// 不碰 block.content.some / node.content.some 这类成员访问。
function isBareCall(source, index) {
  let j = index - 1;
  while (j >= 0 && /\s/.test(source[j])) j--;
  if (j < 0) return true;
  const c = source[j];
  if (c === '.' || /[A-Za-z0-9_$\]\)]/.test(c)) return false;
  return true;
}

function patchContentSome(file) {
  const label = path.basename(path.dirname(file)) + '/' + path.basename(file);
  if (!fs.existsSync(file)) {
    console.log('SKIP (missing):', label);
    return;
  }
  let s = readSource(file);
  if (s.includes(MARK_BOM) || s.includes('Array.isArray(content)')) {
    console.log('ALREADY PATCHED:', label);
    return;
  }
  const orig = s;
  s = s.replace(/content\.some\(/g, (match, offset) => {
    if (!isBareCall(orig, offset)) return match;
    return '(Array.isArray(content)?content:[]).some(';
  });
  if (s === orig) {
    console.log('NO CHANGE (no bare content.some):', label);
    return;
  }
  if (!s.includes(MARK_BOM)) s = '/* ' + MARK_BOM + ' */\n' + s;
  writeChecked(file, s, label);
}

// ---------- B. BOM 容错：JSON.parse 包装 ----------
const BOM_WRAPPER = [
  '// [KKGO-BOM-JSON] BOM-tolerant JSON.parse: a manifest saved with a UTF-8 BOM must not break startup.',
  '{',
  '\tconst __kkgoJsonParse = JSON.parse;',
  '\tJSON.parse = function (text, reviver) {',
  '\t\tconst normalized = typeof text === "string" && text.charCodeAt(0) === 0xfeff ? text.slice(1) : text;',
  '\t\treturn __kkgoJsonParse(normalized, reviver);',
  '\t};',
  '}',
  '',
].join('\n');

function patchBomWrapper(file) {
  const label = path.basename(path.dirname(file)) + '/' + path.basename(file);
  if (!fs.existsSync(file)) {
    console.log('SKIP (missing):', label);
    return;
  }
  const s = readSource(file);
  if (s.includes(MARK_BOM)) {
    console.log('ALREADY PATCHED:', label);
    return;
  }
  let out;
  if (s.startsWith('#!')) {
    const nl = s.indexOf('\n');
    out = s.slice(0, nl + 1) + BOM_WRAPPER + s.slice(nl + 1);
  } else {
    out = BOM_WRAPPER + s;
  }
  writeChecked(file, out, label);
}

// ---------- C. 清单解析显式去 BOM ----------
function patchManifestBomStrip(file) {
  const label = path.basename(path.dirname(file)) + '/' + path.basename(file);
  if (!fs.existsSync(file)) {
    console.log('SKIP (missing):', label);
    return;
  }
  const s = readSource(file);
  if (s.includes('charCodeAt(0) === 0xFEFF') || s.includes('charCodeAt(0)===0xFEFF')) {
    console.log('ALREADY PATCHED:', label);
    return;
  }
  if (!/JSON\.parse\(raw\)/.test(s)) {
    console.log('NO CHANGE (JSON.parse(raw) not found):', label);
    return;
  }
  const out = s.replace(/JSON\.parse\(raw\)/g,
    'JSON.parse(raw.charCodeAt(0)===0xFEFF?raw.slice(1):raw)');
  writeChecked(file, out, label);
}

// ---------- D. 内置 pnpm：默认命令走随包 pnpm ----------
// 打包时随包自带 tools\pnpm；启动器把绝对路径写进 KKGO_PNPM_CMD 注入子进程。
// 这里只把内核默认值改成「KKGO_PNPM_CMD 优先，缺失时回退系统 pnpm」，
// 不写死任何机器绝对路径，保证安装到任意目录都能用。
function patchBundledPnpm(file) {
  const label = path.basename(path.dirname(file)) + '/' + path.basename(file);
  if (!fs.existsSync(file)) {
    console.log('SKIP (missing):', label);
    return;
  }
  let s = readSource(file);
  if (s.includes(MARK_PNPM)) {
    console.log('ALREADY PATCHED:', label);
    return;
  }
  const orig = s;
  // schema 默认值：.default("pnpm") / .default('pnpm')
  s = s.replace(/\.default\((['"])pnpm\1\)/g,
    '.default(process.env.KKGO_PNPM_CMD || "pnpm")');
  // execa 回退：options.command ?? "pnpm"
  s = s.replace(/options\.command \?\? (['"])pnpm\1/g,
    'options.command ?? (process.env.KKGO_PNPM_CMD || "pnpm")');
  if (s === orig) {
    console.log('NO CHANGE (pnpm default not found):', label);
    return;
  }
  writeChecked(file, s, label);
}

function main() {
  console.log('[DSH-HARNESS-PATCH] dsh runtime self-heal patch');
  console.log('app dir:', APP_DIR);
  console.log('scope root:', SCOPE_ROOT);

  // A. content.some 守卫
  try {
    patchContentSome(path.join(SCOPE_ROOT, 'dsh-api-session-controller', 'lib', 'client.js'));
  } catch (e) {
    console.log('SKIP (error): api-session-controller -', e.message);
  }

  // B. BOM 容错包装：CLI 入口 + worker 引导
  try {
    patchBomWrapper(path.join(DSH_MAIN, 'lib', 'bin.js'));
  } catch (e) {
    console.log('SKIP (error): bin.js -', e.message);
  }
  try {
    patchBomWrapper(path.join(SCOPE_ROOT, 'dsh-app-boot', 'lib', 'worker', 'profile-resolution-bootstrap.js'));
  } catch (e) {
    console.log('SKIP (error): worker bootstrap -', e.message);
  }

  // C. 清单解析去 BOM
  try {
    patchManifestBomStrip(path.join(SCOPE_ROOT, 'dsh-app-boot', 'lib', 'index.js'));
  } catch (e) {
    console.log('SKIP (error): app-boot index -', e.message);
  }

  // D. 内置 pnpm 默认命令
  const managerFiles = [
    path.join(SCOPE_ROOT, 'dsh-plugin-manager', 'lib', 'index.js'),
    path.join(SCOPE_ROOT, 'dsh-plugin-manager', 'lib', 'types', 'operations.js'),
    path.join(SCOPE_ROOT, 'dsh-plugin-manager', 'lib', 'types', 'index.js'),
  ];
  for (const f of managerFiles) {
    try { patchBundledPnpm(f); } catch (e) { console.log('SKIP (error):', f, '-', e.message); }
  }

  console.log('[DSH-HARNESS-PATCH] done (non-fatal by design).');
}

main();
