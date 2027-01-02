#!/usr/bin/env node
// KK Go 2.14.0 自适应布局契约测试：不依赖 Android 设备，校验源码关键断点与所有页面入口没有回退。
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const read = (p) => fs.readFileSync(path.join(root, p), 'utf8');
const javaDir = 'mobile/android/app/src/main/java/com/schvinkk/kkgo/mobile';
const main = read(`${javaDir}/MainActivity.java`);
const ui = read(`${javaDir}/KkUi.java`);
const dlg = read(`${javaDir}/KkDialog.java`);
const css = read('mobile/android/app/src/main/assets/kkgo-mobile-theme.css');
const inject = read('mobile/android/app/src/main/assets/mobile-inject.js');
const styles = read('mobile/android/app/src/main/res/values/styles.xml');
const manifest = read('mobile/android/app/src/main/AndroidManifest.xml');
const desktop = read('runtime/kkgo-brand/lib/client.js');

let passed = 0;
const failures = [];
function ok(name, cond) {
  if (cond) { passed++; console.log(`  ✓ ${name}`); }
  else { failures.push(name); console.error(`  ✗ ${name}`); }
}
function section(t) { console.log(`\n[${t}]`); }

section('版本与入口');
ok('MainActivity 版本 2.14.0 / Build 20', /APP_VERSION = "2\.14\.0"/.test(main) && /APP_VERSION_CODE = 20/.test(main));
ok('inject 版本 2.14.0', /version: '2\.14\.0'/.test(inject));
ok('页面正文全部改走动态边距 KkUi.applyPagePadding（5 处入口）',
  (main.match(/KkUi\.applyPagePadding\(this, col\);/g) || []).length >= 5);
ok('不再遗留固定页面 padding dp(12),10,22', !main.includes('col.setPadding(dp(12), dp(10), dp(12), dp(22))'));

section('原生断点与密度');
ok('KkUi.windowWidthDp 读取真实窗口宽度（折叠屏/分屏）', /static int windowWidthDp/.test(ui));
ok('600dp 宽屏断点', /windowWidthDp\(c\) >= 600/.test(ui));
ok('840dp 大屏断点', /windowWidthDp\(c\) >= 840/.test(ui));
ok('页面内容列平滑增长到上限 880dp 且左右至少 24dp', /int content = Math\.min\(880, w - 48\)/.test(ui) && /Math\.max\(dp\(c, 24\), dp\(c, centered\)\)/.test(ui));
ok('页面边距入口区分手机/宽屏顶部与底部', /isWide\(c\) \? 14 : 10/.test(ui) && /isWide\(c\) \? 32 : 22/.test(ui));
ok('卡片、快捷磁贴、列表行随宽屏加密度', /wide \? 13f : 10\.5f/.test(ui) && /wide \? 30 : 26/.test(ui) && /wide \? 54 : 44/.test(ui));
ok('弹窗限宽 560dp 居中', /maxDialog = Math\.min\(560, w - 48\)/.test(ui) && /dialogHorizontalPadding/.test(ui));
ok('日志/图片预览弹窗宽限 860dp', /dialogWideHorizontalPadding/.test(ui) && /maxDialog = Math\.min\(860, w - 48\)/.test(ui));

section('导航栏自适应（手机底部 / 平板左侧栏）');
ok('buildShell 调用 attachShellChildren', /attachShellChildren\(\);\s*\n\s*installKeyboardWatcher\(\)/.test(main));
ok('宽屏横向 layout：左侧导航栏 + 分隔线 + 内容区', /shellView\.setOrientation\(LinearLayout\.HORIZONTAL\)/.test(main) && /railWidth = KkUi\.isLarge\(this\) \? dp\(88\) : dp\(78\)/.test(main));
ok('手机纵向 layout：内容区 + 底部导航', /shellView\.setOrientation\(LinearLayout\.VERTICAL\)/.test(main));
ok('导航栏方向/间距/图标/标签按宽度重排', /navRow\.setOrientation\(wide \? LinearLayout\.VERTICAL : LinearLayout\.HORIZONTAL\)/.test(main) && /wide \? 52 : 44/.test(main) && /wide \? 21 : 18/.test(main));
ok('onConfigurationChanged 原地重排，不重建 Activity', /public void onConfigurationChanged\(android\.content\.res\.Configuration newConfig\)/.test(main) && /attachShellChildren\(\);/.test(main));
ok('旋转/分屏后重新套用页面留白和子页面头部边距', /KkUi\.applyPagePadding\(this, pageColumnOf\(/.test(main) && /subPageHeader\.setPadding\(h, 0, h, 0\)/.test(main));
ok('宽屏键盘弹出时不隐藏左侧导航栏', /&& !KkUi\.isWide\(MainActivity\.this\)/.test(main));

section('弹窗与启动体验');
ok('KkDialog 全部弹窗水平限宽（3 处底部弹窗）', (dlg.match(/root\.setPadding\(KkUi\.dialogHorizontalPadding\(a\), dp\(a, 14\), KkUi\.dialogHorizontalPadding\(a\), dp\(a, 14\)\);/g) || []).length === 3);
ok('日志弹窗走宽弹窗规则', /dialogWideHorizontalPadding\(a\), dp\(a, 24\)/.test(dlg));
ok('图片预览走宽弹窗规则', /dialogWideHorizontalPadding\(a\), dp\(a, 16\)/.test(dlg));
ok('操作菜单走标准弹窗规则', /dialogHorizontalPadding\(a\), dp\(a, 16\)/.test(dlg));
ok('styles.xml 启动窗口为浅色 #F4F6FA', /windowBackground">#F4F6FA/.test(styles) && /windowLightStatusBar">true/.test(styles) && /windowLightNavigationBar">true/.test(styles));
ok('移除 windowDisablePreview 黑屏占位', !styles.includes('windowDisablePreview'));
ok('AndroidManifest 声明 resizeableActivity 且 configChanges 覆盖旋转/分屏', /android:resizeableActivity="true"/.test(manifest) && /orientation\|screenSize\|keyboardHidden\|screenLayout\|smallestScreenSize\|uiMode/.test(manifest));

section('对话页面字号（设置页真实功能）');
ok('设置页新增“对话页面字号”入口', /对话页面字号/.test(main) && /settingsZoomSub = findActionRowSubtitle\(zoomRow\)/.test(main));
ok('五档 90–130% 循环并写入偏好', /final int\[\] steps = \{90, 100, 110, 120, 130\}/.test(main) && /KEY_WEB_TEXT_ZOOM/.test(main));
ok('WebView 创建时应用 textZoom', /s\.setTextZoom\(webTextZoom\)/.test(main));
ok('调整后立即更新 WebView 与副标题', /webView\.getSettings\(\)\.setTextZoom\(webTextZoom\)/.test(main));
ok('onCreate 恢复保存的字号并做范围兜底', /webTextZoom = prefs\.getInt\(KEY_WEB_TEXT_ZOOM, 100\)/.test(main) && /webTextZoom < 90 \|\| webTextZoom > 130/.test(main));

section('WebView 平板/折叠屏 CSS 与 JS');
ok('600–760dp 折叠屏：抽屉 320px / 最大 42vw', /@media \(min-width: 600px\) and \(max-width: 760px\)/.test(css) && /width: 320px !important; max-width: 42vw !important/.test(css));
ok('≥600dp 触屏：热区 ≥40px，弹层 560/640/600 限宽', /@media \(min-width: 600px\) and \(pointer: coarse\)/.test(css) && /min-width: 40px !important; min-height: 40px !important/.test(css) && /\.VOzbGW_panel \{ width: min\(640px/.test(css));
ok('761–1024dp 平板横屏：画布边距收紧、插件面板 22px', /@media \(min-width: 761px\) and \(max-width: 1024px\)/.test(css) && /\.pI_x6G_frame \{ padding: 8px !important; gap: 8px !important; \}/.test(css));
ok('≥1024dp 破甲工坊三列，≥600 两列，窄屏仍一列', /@media \(min-width: 1024px\)/.test(css) && /grid-template-columns: repeat\(3, minmax\(0, 1fr\)\)/.test(css) && /grid-template-columns: repeat\(2, minmax\(0, 1fr\)\) !important/.test(css));
ok('inject 监听 resize/orientationchange/visualViewport 并同步宽度档位', /function syncKkgoViewport/.test(inject) && /kkgo-tablet/.test(inject) && /window\.visualViewport/.test(inject) && /isTablet: function/.test(inject));

section('桌面端窄窗口');
ok('桌面主题新增 ≤1120px 窄窗适配与 ≥1500px 三列', /@media \(max-width: 1120px\)/.test(desktop) && /@media \(min-width: 1500px\)/.test(desktop));
ok('桌面窄窗仍保留 ≤760px 单列规则在其后', desktop.indexOf('@media (max-width: 1120px)') < desktop.indexOf('@media (max-width: 760px)'));

console.log(`\n${failures.length ? '❌' : '✅'} responsive contract: ${passed} passed, ${failures.length} failed`);
if (failures.length) process.exit(1);
