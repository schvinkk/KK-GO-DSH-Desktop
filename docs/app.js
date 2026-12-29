'use strict';
/* =========================================================================
 * KK Go Fusion v3.5.0 — 融合 AI 工作台
 * 内置：多模型 API / OAuth PKCE / 本地编码代理工具 / MCP 客户端 / 任务 / 工作区 / PWA
 * 安全：密钥仅保存在本机 localStorage；DOM 输出全部转义；SW 不缓存 API 响应
 * ========================================================================= */
const APP_VERSION = '3.8.0';
const STORAGE_KEY = 'kkgo.fusion.v2';
const $ = (sel, root) => (root || document).querySelector(sel);
const $$ = (sel, root) => Array.from((root || document).querySelectorAll(sel));
const uid = (p) => (p || 'id') + '_' + Math.random().toString(36).slice(2, 9) + Date.now().toString(36).slice(-4);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
function esc(s) {
  return String(s == null ? '' : s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}
function safeJson(obj) { try { return JSON.stringify(obj, null, 2); } catch (e) { return String(obj); } }
function parseJsonSafe(s, fallback) { try { return JSON.parse(s); } catch (e) { return fallback; } }
function shortPath(p, max) {
  p = p || '';
  max = max || 26;
  if (p.length <= max) return p;
  return '…' + p.slice(-(max - 1));
}
function fmtBytes(n) { if (!n) return ''; if (n < 1024) return n + ' B'; if (n < 1048576) return (n / 1024).toFixed(n < 10240 ? 1 : 0) + ' KB'; return (n / 1048576).toFixed(1) + ' MB'; }
function timeAgo(ts) {
  const d = Date.now() - (ts || 0);
  if (d < 60000) return '刚刚';
  if (d < 3600000) return Math.floor(d / 60000) + ' 分钟前';
  if (d < 86400000) return Math.floor(d / 3600000) + ' 小时前';
  return Math.floor(d / 86400000) + ' 天前';
}

/* ============================== Native Bridge ============================== */
const Bridge = {
  available: !!(window.chrome && window.chrome.webview && window.chrome.webview.postMessage),
  _seq: 0,
  _pending: new Map(),
  init() {
    if (!this.available) return;
    try {
      window.chrome.webview.addEventListener('message', (ev) => {
        let msg = ev.data;
        if (typeof msg === 'string') { try { msg = JSON.parse(msg); } catch (e) { return; } }
        if (msg && msg.native) { handleNativeCommand(msg.native); return; }
        if (!msg || msg.id == null || !this._pending.has(msg.id)) return;
        const p = this._pending.get(msg.id);
        this._pending.delete(msg.id);
        clearTimeout(p.timer);
        if (msg.ok) p.resolve(msg.result);
        else p.reject(new Error(msg.error || '本机操作失败'));
      });
    } catch (e) { this.available = false; }
  },
  call(method, params) {
    if (!this.available) return Promise.reject(new Error('此能力仅在 KK Go 桌面端可用'));
    return new Promise((resolve, reject) => {
      const id = ++this._seq;
      const timer = setTimeout(() => {
        this._pending.delete(id);
        reject(new Error('本机操作超时: ' + method));
      }, 130000);
      this._pending.set(id, { resolve, reject, timer });
      try { window.chrome.webview.postMessage(JSON.stringify({ id, method, params: params || {} })); }
      catch (e) { clearTimeout(timer); this._pending.delete(id); reject(e); }
    });
  }
};
function handleNativeCommand(cmd) {
  try {
    if (cmd === 'openSettings') { if (ui.modal) closeModal(); navigate('settings'); return 'ok'; }
    if (cmd === 'openPlugins') { navigate('plugins'); return 'ok'; }
    if (cmd === 'openNative') { navigate('native'); return 'ok'; }
  } catch (e) { console.warn('native command failed', e); }
}
window.__kkgoNativeCommand = handleNativeCommand;

/* ============================== Provider catalog ============================== */
const PROVIDER_DEFS = [
  { id: 'deepseek', name: 'DeepSeek 深度求索', kind: 'openai', baseUrl: 'https://api.deepseek.com/v1', color: '#4d6bfe', short: 'DS', desc: 'DeepSeek V3 / R1，高性价比推理与编码', models: ['deepseek-chat', 'deepseek-reasoner'] },
  { id: 'openai', name: 'OpenAI · ChatGPT', kind: 'openai', baseUrl: 'https://api.openai.com/v1', color: '#10a37f', short: 'OA', desc: 'GPT / o 系列模型，原生函数工具调用', models: ['gpt-4o', 'gpt-4.1', 'o3-mini'] },
  { id: 'anthropic', name: 'Anthropic · Claude', kind: 'anthropic', baseUrl: 'https://api.anthropic.com/v1', color: '#d97757', short: 'CL', desc: 'Claude Code 同源模型，强代码与长上下文', models: ['claude-sonnet-4-5', 'claude-opus-4-1', 'claude-3-7-sonnet-latest'] },
  { id: 'gemini', name: 'Google Gemini', kind: 'gemini', baseUrl: 'https://generativelanguage.googleapis.com/v1beta', color: '#4285f4', short: 'GM', desc: 'Gemini 2.5 Pro / Flash，多模态与超长上下文', models: ['gemini-2.5-pro', 'gemini-2.5-flash'] },
  { id: 'xai', name: 'xAI · Grok', kind: 'openai', baseUrl: 'https://api.x.ai/v1', color: '#111827', short: 'GR', desc: 'Grok 4 系列，擅长实时研究型任务', models: ['grok-4', 'grok-3-mini'] },
  { id: 'openrouter', name: 'OpenRouter', kind: 'openai', baseUrl: 'https://openrouter.ai/api/v1', color: '#6366f1', short: 'OR', desc: '一个密钥聚合 300+ 国内外模型', models: ['openai/gpt-4o', 'anthropic/claude-sonnet-4.5', 'x-ai/grok-4'] },
  { id: 'groq', name: 'Groq Cloud', kind: 'openai', baseUrl: 'https://api.groq.com/openai/v1', color: '#f55036', short: 'GQ', desc: '超快推理云，低延迟 Agent', models: ['llama-3.3-70b-versatile'] },
  { id: 'mistral', name: 'Mistral AI', kind: 'openai', baseUrl: 'https://api.mistral.ai/v1', color: '#ff7000', short: 'MI', desc: 'Mistral Large / Codestral', models: ['mistral-large-latest', 'codestral-latest'] },
  { id: 'ollama', name: 'Ollama 本地模型', kind: 'openai', baseUrl: 'http://127.0.0.1:11434/v1', color: '#334155', short: 'OL', desc: '本机 / 局域网运行开源模型，数据不出门', models: ['qwen2.5-coder:7b', 'llama3.2'], noKey: true },
  { id: 'custom', name: '自定义 OpenAI 兼容', kind: 'openai', baseUrl: '', color: '#64748b', short: '＋', desc: '任何 OpenAI / Anthropic / Gemini 兼容中转或自建服务', models: [], custom: true }
];

function defaultProviders() {
  const map = {};
  PROVIDER_DEFS.forEach((d) => {
    map[d.id] = Object.assign({}, d, {
      apiKey: '', oauthToken: '', oauth: { authEndpoint: '', tokenEndpoint: '', registrationEndpoint: '', clientId: '', clientSecret: '', scope: '', redirectPort: 53682 },
      models: (d.models || []).slice(), enabled: true
    });
  });
  return map;
}

function defaultAgents() {
  return [
    { id: 'coding', name: '编码代理', short: '编码 · Claude Code / Codex 风格', icon: '⌘', color: '#e8f1ff', prompt: '你是 KK Go 的资深全栈编码代理，风格参考 Claude Code 与 Codex。先阅读和理解现有代码，再做最小而完整的改动；需要时使用 list_dir / read_file 查看代码、用 write_file 修改文件、用 run_shell 运行测试或构建。不要臆造文件或测试结果；遇到不确定的信息先检查工作区。完成后用简洁的中文总结：改动内容、涉及文件、验证结果与后续建议。' },
    { id: 'office', name: '办公助手', short: '办公 · WorkBuddy 风格', icon: '▤', color: '#e8f7ee', prompt: '你是 KK Go 的办公效率助手，风格参考 WorkBuddy。擅长整理文档、会议纪要、项目计划、数据分析方案与汇报材料。回答结构清晰、重点先行；必要时调用任务工具把可执行事项写入任务看板，或读取工作区文件作为资料。' },
    { id: 'research', name: '研究助手', short: '研究 · Grok 风格', icon: '◎', color: '#fff2dd', prompt: '你是 KK Go 的研究与信息分析助手，风格参考 Grok。擅长拆解问题、提出假设、查证资料并给出可执行的结论。需要外部信息时使用 fetch_url 工具读取网页；区分事实、推断与未知，引用来源链接，不编造数据。' },
    { id: 'writer', name: '创意助手', short: '创意 · Muse 风格', icon: '✎', color: '#f1ecff', prompt: '你是 KK Go 的创意写作助手，风格参考 Muse。擅长长文、文案、脚本、品牌故事与头脑风暴。先理解受众与目标，再给出有画面感、节奏感且可直接使用的文本，并提供 1–2 个可替换方案。' },
    { id: 'automation', name: '自动化代理', short: '自动化 · 任务执行', icon: '⚡', color: '#e2f7fb', prompt: '你是 KK Go 的自动化任务代理。把用户目标拆解为步骤，能执行的立即执行：用 task_add 把待办加入任务看板，用工作区工具读写文件、运行命令；每完成一步报告结果，失败时分析原因并给出修复动作。' },
    { id: 'full', name: '全自动交付', short: '全自动 · 多面手', icon: '✦', color: '#ffe9ec', prompt: '你是 KK Go 的全自动交付代理，融合 Claude Code、Codex、Grok、WorkBuddy、Muse 的能力：既能调研、规划、编码、运行命令，也能写作与整理。面对复杂目标时先给出简短计划，然后直接使用可用工具推进，直到交付可验证的结果。' }
  ];
}

function defaultPrompts() {
  return [
    { id: 'p1', title: '代码审查（严格模式）', prompt: '请审查当前工作区最近的改动，从正确性、安全性、性能、可维护性四个维度列出问题，按严重程度排序，并直接给出修复补丁或修改建议。' },
    { id: 'p2', title: '从零实现一个功能', prompt: '请帮我实现以下需求：\n\n1. 先阅读工作区了解现有架构与约定；\n2. 给出简短实现计划；\n3. 直接编码实现并运行测试验证；\n4. 最后总结改动文件与使用方式。\n\n需求：' },
    { id: 'p3', title: '项目复盘与下一步计划', prompt: '请基于以下项目现状做一次全面复盘：已完成什么、还存在哪些风险与缺口、下一步按优先级排序的行动清单（含负责人/时间建议）。' },
    { id: 'p4', title: '联机调研报告', prompt: '请围绕以下主题做一份结构化调研：核心结论、关键事实（带来源链接）、不同观点、对我的启发与可执行建议。\n\n主题：' }
  ];
}

const BUILTIN_MODULES = [
  { icon: '◈', name: '多模型接入中心', target: 'models', actionLabel: '管理模型', desc: 'OpenAI、Claude、Gemini、DeepSeek、Grok、OpenRouter、Groq、Mistral、Ollama 与自定义兼容端点，统一 API Key / OAuth 授权。' },
  { icon: '⇄', name: 'MCP 客户端与 OAuth', target: 'connectors', actionLabel: '连接 MCP', desc: '内置 Streamable HTTP MCP 客户端、会话保持、工具发现与调用；支持 Bearer Token 与 OAuth 2.0 PKCE 本机回环授权。' },
  { icon: '⌘', name: '本地编码工具链', target: 'workspace', actionLabel: '打开工作区', desc: '读取/写入工作区文件、执行命令行、抓取网页，带路径越界保护与只读/写入分级审批。' },
  { icon: '✦', name: '智能体编排', target: 'agents', actionLabel: '配置智能体', desc: '编码、办公、研究、创意、自动化与全自动交付预设，可自定义系统提示词并自动调用本地与 MCP 工具。' },
  { icon: '✓', name: '任务看板', target: 'tasks', actionLabel: '打开看板', desc: '待办 / 进行中 / 已完成三列看板，可一键交给智能体执行并自动回写结果。' },
  { icon: '❝', name: '提示词库', target: 'prompts', actionLabel: '打开提示词', desc: '内置高质量提示词模板，可新增、编辑并一键填入对话。' },
  { icon: '▣', name: '工作区与终端', target: 'workspace', actionLabel: '打开终端', desc: '桌面端授权文件夹后可在界面内浏览文件、编辑保存与执行终端命令。' },
  { icon: '⇩', name: '移动版 PWA', target: 'pwa', actionLabel: '安装手机版', desc: '响应式适配手机 / 平板 / 桌面，支持添加到主屏幕离线启动；核心能力全部随包内置。' }
];

const MCP_PRESETS = [
  { id: 'github', name: 'GitHub 官方 MCP', url: 'https://api.githubcopilot.com/mcp/', hint: 'GitHub 仓库 / Issue / PR 工具；支持 OAuth 或 GitHub 个人访问令牌' },
  { id: 'cloudflare', name: 'Cloudflare MCP', url: 'https://docs.mcp.cloudflare.com/mcp', hint: 'Cloudflare 文档与开发者服务工具' },
  { id: 'supabase', name: 'Supabase MCP', url: 'https://mcp.supabase.com/mcp', hint: 'Supabase 数据库与项目管理工具' },
  { id: 'notion', name: 'Notion MCP', url: 'https://mcp.notion.com/mcp', hint: 'Notion 页面与知识库工具（OAuth）' },
  { id: 'custom', name: '自定义 HTTP MCP', url: '', hint: '接入任何支持 Streamable HTTP 的远程 MCP 服务器' }
];

/* ============================== State ============================== */
const DEFAULT_SETTINGS = { agentMode: true, approval: 'readonly', maxSteps: 8, temperature: 0.4, enterToSend: true, fontSize: 'md', theme: 'light', accent: 'blue' };
const DEFAULT_STATE = () => ({
  version: 2,
  theme: 'light',
  accent: 'blue',
  view: 'chat',
  activeProvider: 'deepseek',
  sidebarCollapsed: false,
  activeModel: 'deepseek-chat',
  activeAgent: 'coding',
  settings: Object.assign({}, DEFAULT_SETTINGS),
  providers: defaultProviders(),
  mcpServers: [],
  agents: defaultAgents(),
  sessions: [],
  activeSessionId: null,
  tasks: [],
  prompts: defaultPrompts(),
  dshPlugins: [],
  notes: []
});

let state = loadState();
let ui = {
  draft: '',
  running: false,
  abort: false,
  modal: null,
  mcpTab: 'servers',
  editAgent: null,
  ws: { listing: {}, expanded: [], activeFile: null, content: '', dirty: false, tab: 'files', termLog: [], busy: false },
  bridgeInfo: null,
  rpcSeq: 0,
  installPrompt: null,
  moreOpen: false,
  booted: false
};

function loadState() {
  const base = DEFAULT_STATE();
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return base;
    const saved = JSON.parse(raw);
    if (!saved || typeof saved !== 'object') return base;
    const merged = Object.assign(base, saved);
    merged.settings = Object.assign({}, DEFAULT_SETTINGS, saved.settings || {});
    const defs = defaultProviders();
    merged.providers = Object.assign({}, defs, saved.providers || {});
    Object.keys(defs).forEach((k) => { merged.providers[k] = Object.assign({}, defs[k], merged.providers[k] || {}); merged.providers[k].oauth = Object.assign({}, defs[k].oauth, merged.providers[k].oauth || {}); });
    // 清理上次异常退出的 pending 状态
    (merged.sessions || []).forEach((s) => (s.messages || []).forEach((m) => { if (m.pending) { m.pending = false; if (!m.content && !m.error) m.error = '上次运行被中断'; } }));
    merged.theme = merged.theme || merged.settings.theme || 'light';
    merged.accent = merged.accent || merged.settings.accent || 'blue';
    return merged;
  } catch (e) { return base; }
}
let _saveTimer = null;
function save(immediate) {
  if (_saveTimer) clearTimeout(_saveTimer);
  const doSave = () => { try { localStorage.setItem(STORAGE_KEY, JSON.stringify(state)); } catch (e) { toast('本地存储空间不足，保存失败', 'err'); } };
  if (immediate) doSave(); else _saveTimer = setTimeout(doSave, 180);
}

function activeProvider() { return state.providers[state.activeProvider] || null; }
function activeAgent() { return (state.agents || []).find((a) => a.id === state.activeAgent) || state.agents[0] || defaultAgents()[0]; }
function activeSession() { return (state.sessions || []).find((s) => s.id === state.activeSessionId) || null; }
function providerKey(p) { return String((p && (p.apiKey || p.oauthToken)) || '').trim(); }
function providerConnected(p) {
  if (!p) return false;
  if (p.id === 'ollama') return true;
  if (p.id === 'custom') return !!p.baseUrl && p.models && p.models.length > 0;
  if (p.shared) return !!(providerKey(p) && p.models && p.models.length > 0);
  return !!providerKey(p);
}
function modelLabel() {
  const p = activeProvider();
  if (!p) return '选择模型';
  return p.name.split(' ')[0] + ' · ' + state.activeModel;
}

/* ============================== Icons ============================== */
const ICON = {
  copy: '⧉', check: '✓', close: '✕', plus: '＋', trash: '🗑', bolt: '⚡', plug: '⇄', send: '↑', stop: '■',
  folder: '▣', file: '▤', term: '▸', gear: '⚙', star: '✦', warn: '⚠', brain: '◈', link: '↗'
};

/* ============================== Toast / Modal ============================== */
function toast(msg, type) {
  const root = $('#toastRoot');
  if (!root) return;
  const el = document.createElement('div');
  el.className = 'toast' + (type === 'err' ? ' err' : type === 'ok' ? ' ok' : '');
  el.textContent = msg;
  root.appendChild(el);
  setTimeout(() => { try { el.remove(); } catch (e) {} }, 3200);
}

function openModal(html, wide) {
  const root = $('#modalRoot');
  root.innerHTML = '<div class="modal' + (wide ? ' wide' : '') + '" role="dialog" aria-modal="true">' + html + '</div>';
  root.hidden = false;
  setTimeout(() => { const f = root.querySelector('[autofocus], input:not([type=hidden]), textarea'); if (f) { try { f.focus(); } catch (e) {} } }, 30);
}
function closeModal(skipApproval) {
  const root = $('#modalRoot');
  root.hidden = true;
  root.innerHTML = '';
  ui.modal = null;
  const r = ui.approvalResolve;
  ui.approvalResolve = null;
  if (r && !skipApproval) { try { r(false); } catch (e) {} }
}

function openApprovalModal(toolName, args) {
  return new Promise((resolve) => {
    ui.approvalResolve = resolve;
    openModal(
      '<div class="modal-head"><h2>允许智能体调用工具？</h2></div>' +
      '<div class="modal-body">' +
      '<div class="callout warn mb12">工具 <b>' + esc(toolName) + '</b> 将访问你的本机资源。请确认参数安全后再允许。</div>' +
      '<div class="field"><label>调用参数</label><pre class="tool-card" style="margin:0;padding:10px;white-space:pre-wrap;word-break:break-word">' + esc(safeJson(args || {})) + '</pre></div>' +
      '</div>' +
      '<div class="modal-foot"><button class="btn danger" data-action="approval" data-value="deny">拒绝</button>' +
      '<button class="btn" data-action="approval" data-value="session">本次会话总是允许</button>' +
      '<button class="btn primary" data-action="approval" data-value="allow">允许本次</button></div>'
    );
  });
}

/* ============================== Routing / Render ============================== */
const VIEW_META = {
  chat: ['对话', '多模型 · 本地工具 · MCP 扩展'],
  models: ['模型与 API', 'API Key / OAuth 授权 · 国内外模型一站连接'],
  connectors: ['MCP 与连接器', '授权接入外部工具与数据源'],
  agents: ['智能体', '参考 Claude Code · Codex · Grok · WorkBuddy · Muse 的能力预设'],
  workspace: ['工作区与终端', '授权文件夹 · 浏览 / 编辑 / 运行命令'],
  tasks: ['任务看板', '待办 · 进行中 · 已完成'],
  prompts: ['提示词库', '把常用工作流变成一键指令'],
  plugins: ['内置与插件', '核心能力随软件内置 · 与 DSH 原生插件真正共用'],
  native: ['原生插件中心', '直接运行 DSH 完整原生界面与全部已装插件'],
  settings: ['设置', '外观 · 智能体安全 · 数据 · 关于']
};

function applyTheme() {
  document.body.dataset.theme = state.theme === 'dark' ? 'dark' : 'light';
  document.body.dataset.accent = state.accent || 'blue';
  document.body.dataset.fontsize = state.settings.fontSize || 'md';
  const app = $('#app');
  if (app) app.classList.toggle('sb-collapsed', !!state.sidebarCollapsed);
  const meta = $('meta[name="theme-color"]');
  if (meta) meta.setAttribute('content', state.theme === 'dark' ? '#0b0f15' : '#eef2f7');
}

function toggleSidebar() {
  if (window.matchMedia('(max-width: 900px)').matches) { const app = $('#app'); if (app) app.classList.toggle('sb-open'); }
  else { state.sidebarCollapsed = !state.sidebarCollapsed; save(); applyTheme(); }
}

function navigate(view) {
  if (!VIEW_META[view]) view = 'chat';
  if (view === 'native' && Bridge.available) { actions.openNative(); return; }
  state.view = view;
  save();
  closeSidebar();
  renderAll();
  if (view === 'workspace') refreshWorkspace();
  if (view === 'plugins') loadDshShare();
  if (view === 'native') { renderView(); loadDshShare(true); }
}

function renderAll() {
  applyTheme();
  renderSidebar();
  renderTopbar();
  renderView();
}

function renderSidebar() {
  const app = $('#app');
  if (app) { app.classList.remove('sb-open'); app.classList.toggle('sb-collapsed', !!state.sidebarCollapsed); }
  $$('#sbNav .nav-item').forEach((b) => b.classList.toggle('active', b.dataset.view === state.view));
  $$('.mobile-nav button').forEach((b) => b.classList.toggle('active', b.dataset.view === state.view));
  const wp = $('#workspacePath');
  if (wp) wp.textContent = state.workspace ? shortPath(state.workspace, 24) : '未选择 · 点击授权文件夹';
  const wc = $('#workspaceCard');
  if (wc) wc.title = state.workspace || '选择 Agent 工作区文件夹';
  const nc = $('#navChatCount'); if (nc) nc.textContent = (state.sessions || []).length ? String(state.sessions.length) : '';
  const tc = $('#navTaskCount'); if (tc) { const n = (state.tasks || []).filter((t) => t.status !== 'done').length; tc.textContent = n ? String(n) : ''; }
  const mc = $('#navModelCount'); if (mc) { const n = Object.values(state.providers || {}).filter(providerConnected).length; mc.textContent = n ? String(n) : ''; }
  const mcp = $('#navMcpCount'); if (mcp) { const n = (state.mcpServers || []).filter((s) => s.connected).length; mcp.textContent = n ? String(n) : ''; }
  // 次级功能收进「更多功能」，常用项更少、小白不迷路；点进次级页时自动展开
  const secondary = ['tasks', 'agents', 'connectors', 'prompts'];
  if (secondary.indexOf(state.view) >= 0) ui.moreOpen = true;
  const nm = $('#navMore'), nmb = $('#navMoreBtn'), nmc = $('#navMoreChev');
  if (nm) nm.hidden = !ui.moreOpen;
  if (nmb) nmb.setAttribute('aria-expanded', ui.moreOpen ? 'true' : 'false');
  if (nmc) nmc.textContent = ui.moreOpen ? '▴' : '▾';
  const mb = $('#navMoreBadge'); if (mb) { const n = (state.tasks || []).filter((t) => t.status !== 'done').length + (state.mcpServers || []).filter((s) => s.connected).length; mb.textContent = n ? String(n) : ''; }
  const sl = $('#sessionList');
  if (sl) {
    const list = (state.sessions || []).slice().sort((a, b) => (b.updatedAt || 0) - (a.updatedAt || 0)).slice(0, 30);
    sl.innerHTML = list.length ? list.map((s) =>
      '<div class="session-item' + (s.id === state.activeSessionId ? ' active' : '') + '" role="button" tabindex="0" data-action="openSession" data-id="' + esc(s.id) + '">' +
      '<span class="st">' + esc(s.title || '新对话') + '</span>' +
      '<button class="del" data-action="deleteSession" data-id="' + esc(s.id) + '" title="删除对话" aria-label="删除对话">✕</button></div>'
    ).join('') : '<div class="muted small" style="padding:6px 8px">还没有对话，点「新对话」开始</div>';
  }
  const tb = $('#themeBtn'); if (tb) tb.textContent = state.theme === 'dark' ? '☀ 浅色模式' : '🌙 深色模式';
  const nb = $('#nativeBtn'); if (nb) nb.style.display = Bridge.available ? '' : 'none';
  const ib = $('#installBtn'); if (ib) ib.hidden = !ui.installPrompt || window.matchMedia('(display-mode: standalone)').matches;
}
function toggleMoreNav() { ui.moreOpen = !ui.moreOpen; renderSidebar(); }

function renderTopbar() {
  const meta = VIEW_META[state.view] || VIEW_META.chat;
  const t = $('#viewTitle'), s = $('#viewSub');
  if (t) t.textContent = meta[0];
  if (s) s.textContent = meta[1];
  const p = activeProvider();
  const pill = $('#modelPillText');
  if (pill) pill.textContent = p ? (p.name.split(' ')[0] + ' · ' + state.activeModel) : '选择模型';
  const dot = $('#modelPill .dot');
  if (dot) { dot.className = 'dot ' + (p && providerConnected(p) ? 'ok' : 'warn'); }
}

function renderView() {
  const host = $('#viewHost');
  if (!host) return;
  let html = '';
  switch (state.view) {
    case 'chat': html = viewChat(); break;
    case 'models': html = viewModels(); break;
    case 'connectors': html = viewConnectors(); break;
    case 'agents': html = viewAgents(); break;
    case 'workspace': html = viewWorkspace(); break;
    case 'tasks': html = viewTasks(); break;
    case 'prompts': html = viewPrompts(); break;
    case 'plugins': html = viewPlugins(); break;
    case 'native': html = viewNative(); break;
    case 'settings': html = viewSettings(); break;
    default: html = viewChat();
  }
  host.innerHTML = html;
  if (state.view === 'chat') {
    const s = activeSession();
    if (s && s.messages && s.messages.length) scrollChatBottom(); else { const sc = $('#chatScroll'); if (sc) sc.scrollTop = 0; }
    const ta = $('#chatInput');
    if (ta) { autoGrow(ta); }
  }
  if (state.view === 'native') {
    const fr = $('#nativeFrame');
    if (fr) fr.addEventListener('load', () => { const ld = $('#nativeLoading'); if (ld) ld.style.display = 'none'; });
    // 兜底：如果 iframe 被混合内容策略拦截或长时间未完成加载，给出可点击的独立原生模式入口
    setTimeout(() => {
      const ld = $('#nativeLoading');
      if (ld && ld.style.display !== 'none' && ld.textContent.indexOf('加载') >= 0) {
        ld.innerHTML = '<div>内嵌原生界面加载较慢或受到浏览器策略限制。</div><button class="btn sm primary" data-action="backNative">改用独立原生模式打开</button>';
      }
    }, 9000);
  }
}

/* ============================== Markdown ============================== */
function renderMarkdown(text) {
  if (!text) return '';
  let src = String(text);
  const blocks = [];
  src = src.replace(/```([\w.+#-]*)\n?([\s\S]*?)```/g, (m, lang, code) => {
    const idx = blocks.length;
    blocks.push('<div class="code-head"><span>' + esc(lang || 'code') + '</span><button class="copy-code" data-action="copyCode" data-idx="' + idx + '">复制</button></div><pre><code>' + esc(code.replace(/\n$/, '')) + '</code></pre>');
    return '\u0000CODE' + idx + '\u0000';
  });
  src = esc(src);
  // links (only http/https)
  src = src.replace(/\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g, '<a href="$2" target="_blank" rel="noopener noreferrer">$1</a>');
  // inline code
  src = src.replace(/`([^`\n]+)`/g, '<code class="inline">$1</code>');
  // headings
  src = src.replace(/^### (.+)$/gm, '<h3>$1</h3>').replace(/^## (.+)$/gm, '<h2>$1</h2>').replace(/^# (.+)$/gm, '<h1>$1</h1>');
  // blockquotes
  src = src.replace(/^&gt; (.+)$/gm, '<blockquote>$1</blockquote>');
  // bold / italic
  src = src.replace(/\*\*([^*\n]+)\*\*/g, '<strong>$1</strong>');
  // lists
  src = src.replace(/(?:^|\n)((?:[-*] .+(?:\n|$))+)/g, (m, block) => '\n<ul>' + block.trim().split('\n').map((l) => '<li>' + l.replace(/^[-*] /, '') + '</li>').join('') + '</ul>');
  src = src.replace(/(?:^|\n)((?:\d+\. .+(?:\n|$))+)/g, (m, block) => '\n<ol>' + block.trim().split('\n').map((l) => '<li>' + l.replace(/^\d+\. /, '') + '</li>').join('') + '</ol>');
  // paragraphs
  src = src.split(/\n{2,}/).map((p) => {
    if (/^\s*<(h[1-3]|ul|ol|blockquote|pre|div)/.test(p) || /^\s*<div class="code-head"/.test(p)) return p;
    return '<p>' + p.replace(/\n/g, '<br>') + '</p>';
  }).join('');
  src = src.replace(/\u0000CODE(\d+)\u0000/g, (m, i) => blocks[Number(i)] || '');
  return src;
}

/* ============================== Chat ============================== */
function newChat(silent) {
  if (ui.running) { toast('当前对话正在执行，请先停止', 'err'); return null; }
  const s = { id: uid('s'), title: '新对话', createdAt: Date.now(), updatedAt: Date.now(), messages: [], providerId: state.activeProvider, model: state.activeModel, agentId: state.activeAgent };
  state.sessions.unshift(s);
  state.activeSessionId = s.id;
  save();
  if (!silent) { state.view = 'chat'; renderAll(); setTimeout(() => { const ta = $('#chatInput'); if (ta) ta.focus(); }, 60); }
  return s;
}

function ensureSession() {
  let s = activeSession();
  if (!s) s = newChat(true);
  return s;
}

function scrollChatBottom() {
  const sc = $('#chatScroll');
  if (sc) sc.scrollTop = sc.scrollHeight;
}

function autoGrow(ta) {
  try { ta.style.height = 'auto'; ta.style.height = Math.min(180, Math.max(26, ta.scrollHeight)) + 'px'; } catch (e) {}
}

function composerHtml() {
  const agent = activeAgent();
  const p = activeProvider();
  const running = ui.running;
  return '<div class="composer-wrap"><div class="composer">' +
    '<textarea id="chatInput" data-input="chat" rows="1" placeholder="' + esc('发消息或派任务给 ' + agent.name + '…') + '"' + (running ? ' disabled' : '') + '>' + esc(ui.draft) + '</textarea>' +
    '<div class="composer-bar">' +
    '<button class="comp-chip" data-action="nav" data-view="agents" title="切换智能体">' + esc(agent.icon) + ' <span class="lbl">' + esc(agent.name) + '</span></button>' +
    '<button class="comp-chip' + (state.settings.agentMode ? ' agent-on' : '') + '" data-action="toggleAgentMode" title="切换是否自动调用工具"><span class="dot ' + (state.settings.agentMode ? 'ok' : '') + '"></span><span class="lbl">' + (state.settings.agentMode ? '代理模式 · 自动工具' : '仅聊天') + '</span></button>' +
    '<button class="comp-chip" data-action="nav" data-view="models" title="切换模型">◈ <span class="lbl">' + esc(p ? (p.name.split(' ')[0] + ' · ' + state.activeModel) : '选择模型') + '</span></button>' +
    (running
      ? '<button class="send-btn stop" data-action="stopChat" title="停止生成">■</button>'
      : '<button class="send-btn" data-action="sendChat" title="发送 (Enter)">↑</button>') +
    '</div></div>' +
    '<div class="composer-hint"><span>Enter 发送 · Shift+Enter 换行 · 工具调用受审批保护</span><span>' + esc(state.settings.approval === 'full' ? '自动批准' : state.settings.approval === 'readonly' ? '读写分级审批' : '每次询问') + '</span></div></div>';
}

function viewChat() {
  const s = activeSession();
  const agent = activeAgent();
  const msgs = s ? s.messages || [] : [];
  const p = activeProvider();
  const missingKey = p && !providerConnected(p);
  const desktop = !!Bridge.available;
  const readyModels = Object.values(state.providers || {}).filter(providerConnected).reduce((n, x) => n + ((x.models || []).length || 1), 0);
  const readyHint = (desktop && p && providerConnected(p))
    ? '<div class="hero-ready">✅ 直接可用：已连接 <b>' + esc(state.activeModel || '默认模型') + '</b>' + (p.shared ? ' · 自动共用 DSH 已装插件的 ' + readyModels + ' 个模型（右上角可随时切换）' : '') + '</div>'
    : '';
  const wsHint = (desktop && !state.workspace)
    ? '<button class="hero-ws" data-action="pickWorkspace">📁 可选：授权一个工作区文件夹，让我能直接读写本地文件</button>'
    : '';
  const heroDesc = desktop
    ? '不用配置任何东西——已自动接入本机 DSH 已装插件和模型，直接输入任务就能用；工作区、终端、MCP 与全部模型都在同一个界面里。'
    : '在手机浏览器填入你自己的模型 API（或导入桌面端导出的备份）即可使用全部内置功能；对话、任务、提示词和 MCP 远程连接都可以直接用。';
  let inner = '';
  if (!msgs.length) {
    inner =
      '<div class="hero">' +
      '<div class="hero-orb"><img src="icons/brand-mark.png" alt="KK Go"></div>' +
      '<h2>KK Go，把 <span>所有 AI 助手</span> 融进一个工作台</h2>' +
      '<p>' + esc(heroDesc) + '</p>' +
      readyHint +
      wsHint +
      (missingKey ? '<button class="hero-connect" data-action="nav" data-view="models">⚠ 尚未连接「' + esc(p.name.split(' ')[0]) + '」 · 点击配置模型 →</button>' : '') +
      '<div class="hero-grid">' +
      '<div class="hero-card" data-action="heroPrompt" data-prompt="请阅读当前工作区的项目结构，先给我一份简明导览，然后告诉我可以从哪里开始优化。"><span class="hc-ico">⌘</span><b>编码代理</b><span>读代码、改文件、跑测试，像 Claude Code / Codex 一样交付</span></div>' +
      '<div class="hero-card" data-action="heroPrompt" data-prompt="帮我把今天的工作整理成一份结构化日报：完成了什么、遇到的问题、明天的优先事项。"><span class="hc-ico">▤</span><b>办公协同</b><span>日报、会议纪要、方案与计划，一句话生成可交付文档</span></div>' +
      '<div class="hero-card" data-action="heroPrompt" data-prompt="请围绕「本地优先的 AI Agent 工作台」做一份调研，列出关键趋势、代表产品和可执行建议，并给出真实来源链接。"><span class="hc-ico">◎</span><b>研究分析</b><span>拆解问题、查证网页、给出带来源的结论</span></div>' +
      '<div class="hero-card" data-action="heroPrompt" data-prompt="把「完成 KK Go 融合工作台的下一次发布准备」拆解成任务，并添加到任务看板。"><span class="hc-ico">⚡</span><b>自动化执行</b><span>拆任务、写看板、调用 MCP 与本地工具自动推进</span></div>' +
      '</div></div>';
  } else {
    inner = msgs.map((m) => renderMessage(m, agent)).join('');
  }
  const head =
    '<div class="chat-head">' +
    '<button class="agent-chip" data-action="nav" data-view="agents" title="切换智能体">' + esc(agent.icon) + ' ' + esc(agent.name) + ' <span class="chev">⌄</span></button>' +
    '<button class="ws-chip" data-action="pickWorkspace" title="点击选择/授权工作区文件夹">▣ ' + esc(state.workspace ? shortPath(state.workspace, 28) : (desktop ? '未选择工作区 · 点击选择' : '移动/网页版')) + '</button>' +
    '<span class="tag blue">' + (state.settings.agentMode ? '代理模式' : '纯聊天') + '</span>' +
    (missingKey ? '<button class="tag amber chip-btn" data-action="nav" data-view="models" title="点击配置模型">⚠ 未连接模型 · 去配置</button>' : '') +
    '<span class="grow"></span>' +
    '<button class="btn sm" data-action="newChat">＋ 新对话</button>' +
    '</div>';
  return '<div class="chat-shell">' + head +
    '<div class="chat-scroll" id="chatScroll"><div class="chat-inner">' + inner + '</div></div>' +
    composerHtml() + '</div>';
}

function renderMessage(m, agent) {
  const isUser = m.role === 'user';
  const avatar = isUser ? '<div class="msg-avatar">你</div>' : '<div class="msg-avatar"><img src="icons/brand-mark.png" alt="KK"></div>';
  if (isUser) {
    return '<div class="msg user">' + avatar + '<div class="msg-body"><div class="msg-meta">' + timeAgo(m.ts) + '</div><div class="msg-content">' + esc(m.content).replace(/\n/g, '<br>') + '</div></div></div>';
  }
  let inner = '';
  if (m.toolLog && m.toolLog.length) inner += m.toolLog.map(renderToolCard).join('');
  if (m.content) inner += '<div class="msg-content">' + renderMarkdown(m.content) + '</div>';
  if (m.error) inner += '<div class="msg-error">⚠ ' + esc(m.error) + '</div>';
  if (m.pending) {
    const last = m.toolLog && m.toolLog.length ? m.toolLog[m.toolLog.length - 1] : null;
    let label = '正在思考…';
    if (last && last.status === 'running') label = '正在调用工具 ' + last.name + '…';
    else if (last && last.status === 'awaiting') label = '等待你授权工具 ' + last.name + '…';
    else if (m.toolLog && m.toolLog.length) label = '正在整理工具结果…';
    inner += '<div class="thinking"><span class="spinner"></span><span>' + esc(label) + '</span></div>';
  }
  if (!inner) inner = '<div class="msg-content muted">（空）</div>';
  return '<div class="msg assistant">' + avatar + '<div class="msg-body"><div class="msg-meta"><b>' + esc(agent ? agent.name : 'Agent') + '</b><span>' + esc((m.provider || '') + (m.model ? ' · ' + m.model : '')) + '</span><span>' + timeAgo(m.ts) + '</span></div>' + inner + '</div></div>';
}

function renderToolCard(step) {
  const stMap = { running: '执行中…', awaiting: '等待授权', ok: '完成', error: '失败', denied: '已拒绝' };
  const stateCls = step.status === 'ok' ? 'ok' : step.status === 'error' ? 'err' : 'running';
  const preview = step.args && Object.keys(step.args).length ? Object.keys(step.args).map((k) => k + ': ' + String(step.args[k]).slice(0, 60)).join(' · ') : '';
  let body = '';
  if (step.args && Object.keys(step.args).length) body += '参数：\n' + safeJson(step.args) + '\n\n';
  if (step.result) body += '结果：\n' + String(step.result).slice(0, 12000);
  return '<details class="tool-card"' + (step.status === 'error' || step.status === 'denied' ? '' : ' open') + '>' +
    '<summary><span class="tool-ico">' + (step.name.indexOf('mcp__') === 0 ? '⇄' : '⌘') + '</span><span>' + esc(step.name) + '</span><span class="muted small" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;max-width:260px">' + esc(preview) + '</span><span class="tool-state ' + stateCls + '">' + (stMap[step.status] || step.status) + '</span></summary>' +
    '<pre>' + esc(body || '（无输出）') + '</pre></details>';
}

function appendUserMessage(text) {
  const s = ensureSession();
  s.messages.push({ id: uid('m'), role: 'user', content: text, ts: Date.now() });
  s.updatedAt = Date.now();
  if (s.title === '新对话') s.title = text.replace(/\s+/g, ' ').slice(0, 26) || '新对话';
  save();
  return s;
}

async function sendChat(textOverride) {
  if (ui.running) return;
  const text = String(textOverride != null ? textOverride : ui.draft).trim();
  if (!text) return;
  ui.draft = '';
  const s = appendUserMessage(text);
  state.view = 'chat';
  const agent = activeAgent();
  const p = activeProvider();
  const model = state.activeModel;
  const assistant = { id: uid('m'), role: 'assistant', content: '', toolLog: [], pending: true, ts: Date.now(), agent: agent.id, provider: p ? p.name : '', model: model };
  s.messages.push(assistant);
  ui.running = true; ui.abort = false;
  renderAll();
  requestAnimationFrame(scrollChatBottom);
  try {
    if (!p) throw new Error('还没有选择模型。请先到「模型与 API」配置一个模型提供方。');
    if (!model) throw new Error('还没有选择模型名称。请到「模型与 API」选择或填写一个模型。');
    if (!providerConnected(p)) throw new Error('「' + p.name + '」尚未配置 API Key。请到「模型与 API」点击配置并保存密钥。');
    const history = s.messages.filter((m) => m.id !== assistant.id && (m.role === 'user' || m.role === 'assistant') && m.content).map((m) => ({ role: m.role, content: m.content }));
    if (state.settings.agentMode) await runAgentLoop(s, assistant, p, model, agent, history);
    else {
      const res = await callModel(p, model, history, { system: agent.prompt });
      assistant.content = res.text || '（模型没有返回文本）';
    }
  } catch (err) {
    assistant.error = (err && err.message) ? err.message : String(err);
  } finally {
    ui.running = false;
    assistant.pending = false;
    assistant.ts = assistant.ts || Date.now();
    s.updatedAt = Date.now();
    save();
    renderAll();
    requestAnimationFrame(scrollChatBottom);
  }
}

function stopChat() {
  ui.abort = true;
  toast('正在停止…');
}

/* ============================== Tools ============================== */
function buildTools() {
  const schemas = [];
  const executors = {};
  const add = (name, description, parameters, run) => {
    schemas.push({ name: name, description: description, parameters: parameters || { type: 'object', properties: {} } });
    executors[name] = { run: run };
  };
  // 内置任务工具（不依赖桌面端 / 内核）
  add('task_add', '把一条待办任务添加到 KK Go 任务看板（todo 列）。当用户要求规划任务或拆解步骤时使用。', {
    type: 'object', properties: { title: { type: 'string', description: '任务标题，简洁明确' }, note: { type: 'string', description: '可选的补充说明' } }, required: ['title']
  }, async (args) => {
    const title = String((args && args.title) || '').trim(); if (!title) return '错误：title 不能为空';
    state.tasks.unshift({ id: uid('t'), title: title, note: String((args && args.note) || ''), status: 'todo', createdAt: Date.now() });
    save(); renderSidebar();
    return '已添加到任务看板：' + title + '（当前共 ' + state.tasks.length + ' 条任务）';
  });
  if (Bridge.available) {
    add('fetch_url', '读取一个公开网页的内容（GET，返回去除标签后的正文，最多 12000 字符），用于调研、查证资料。', {
      type: 'object', properties: { url: { type: 'string', description: '完整的 http/https URL' } }, required: ['url']
    }, async (args) => {
      const url = String((args && args.url) || '').trim();
      if (!/^https?:\/\//i.test(url)) return '错误：只支持 http/https 链接';
      const r = await Bridge.call('http', { method: 'GET', url: url, timeoutSec: 45 });
      const txt = htmlToText(String(r.body || ''));
      return 'URL: ' + url + '\nHTTP ' + r.status + '\n\n' + txt.slice(0, 12000);
    });
  }
  if (Bridge.available && state.workspace) {
    add('list_dir', '列出当前工作区内某个目录的文件与子目录。path 为空表示工作区根目录。', {
      type: 'object', properties: { path: { type: 'string', description: '相对工作区路径，留空为根目录' } }
    }, async (args) => {
      const r = await Bridge.call('listDir', { path: String((args && args.path) || '') });
      if (r.ok === false) throw new Error(r.error || '列目录失败');
      const lines = (r.entries || []).map((e) => (e.isDir ? '[DIR]  ' : '[FILE] ') + e.name + (e.isDir ? '' : '  (' + fmtBytes(e.size) + ')'));
      return '工作区根目录: ' + r.root + '\n当前目录: ' + (r.path || '') + '\n共 ' + lines.length + ' 项\n' + lines.join('\n');
    });
    add('read_file', '读取工作区内一个文本文件的内容（UTF-8，最多 400000 字符）。修改前先用它了解现有代码。', {
      type: 'object', properties: { path: { type: 'string', description: '相对工作区路径' } }, required: ['path']
    }, async (args) => {
      const r = await Bridge.call('readFile', { path: String((args && args.path) || '') });
      if (r.ok === false) throw new Error(r.error || '读取失败');
      return (r.truncated ? '（文件较大，仅显示前 400000 字符）\n' : '') + String(r.content || '');
    });
    add('write_file', '在工作区内创建或覆盖写入一个文本文件。会自动创建父目录。写入前尽量先 read_file 确认路径与现有内容。', {
      type: 'object', properties: { path: { type: 'string', description: '相对工作区路径' }, content: { type: 'string', description: '完整文件内容' } }, required: ['path', 'content']
    }, async (args) => {
      const r = await Bridge.call('writeFile', { path: String((args && args.path) || ''), content: String((args && args.content) || '') });
      if (r.ok === false) throw new Error(r.error || '写入失败');
      ui.ws.listing = {}; // 下次刷新重新读取
      if (state.view === 'workspace') refreshWorkspace();
      return '已写入 ' + r.path + '（' + r.bytes + ' 字节）';
    });
    add('run_shell', '在当前工作区执行一条系统命令（Windows cmd，最长 90 秒），返回退出码与输出。用于构建、测试、查看 git 状态等。', {
      type: 'object', properties: { command: { type: 'string', description: '要执行的命令，例如 npm test' }, cwd: { type: 'string', description: '可选的工作区相对目录' } }, required: ['command']
    }, async (args) => {
      const r = await Bridge.call('runShell', { command: String((args && args.command) || ''), cwd: String((args && args.cwd) || '') });
      if (r.ok === false) throw new Error(r.error || '执行失败');
      return 'exitCode=' + r.exitCode + '\n' + (r.output || '（无输出）');
    });
  }
  // MCP 工具
  (state.mcpServers || []).filter((s) => s.connected && s.tools && s.tools.length).forEach((srv) => {
    const slug = String(srv.name || srv.id).replace(/[^a-zA-Z0-9_]/g, '_').slice(0, 20) || 'mcp';
    srv.tools.forEach((t) => {
      let safe = String(t.name || '').replace(/[^a-zA-Z0-9_-]/g, '_');
      let full = 'mcp__' + slug + '__' + safe;
      let n = 1; while (executors[full]) { full = 'mcp__' + slug + '__' + safe + '_' + (++n); }
      const schema = t.inputSchema && typeof t.inputSchema === 'object' ? t.inputSchema : { type: 'object', properties: {} };
      add(full, (t.description || ('MCP 工具 ' + t.name)) + '（来自 ' + srv.name + '）', schema, async (args) => {
        return await callMcpTool(srv, t.name, args || {});
      });
      executors[full].mcp = true;
    });
  });
  return { schemas: schemas, executors: executors };
}

function htmlToText(html) {
  return String(html || '')
    .replace(/<script[\s\S]*?<\/script>/gi, ' ').replace(/<style[\s\S]*?<\/style>/gi, ' ')
    .replace(/<noscript[\s\S]*?<\/noscript>/gi, ' ')
    .replace(/<\/(p|div|li|h[1-6]|tr|br)>/gi, '\n').replace(/<br\s*\/?>/gi, '\n')
    .replace(/<[^>]+>/g, ' ')
    .replace(/&nbsp;/g, ' ').replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#39;/g, "'")
    .replace(/[ \t]+/g, ' ').replace(/\n\s*\n\s*\n+/g, '\n\n').trim();
}

function needsApproval(name) {
  if (state.settings.approval === 'full') return false;
  const agent = activeAgent();
  // 本次会话总是允许的工具
  const s = activeSession();
  if (s && s.autoApproveTools && s.autoApproveTools.indexOf(name) >= 0) return false;
  if (state.settings.approval === 'ask') return true;
  // readonly：读操作自动，写入/执行/外部 MCP 需确认
  if (name === 'list_dir' || name === 'read_file' || name === 'fetch_url' || name === 'task_add') return false;
  return true;
}

function redrawChatKeepScroll() {
  const sc = $('#chatScroll'); const oldTop = sc ? sc.scrollTop : 0; const nearBottom = sc ? (sc.scrollHeight - sc.scrollTop - sc.clientHeight < 160) : true;
  // 只更新消息区，保留 composer 输入焦点
  const host = $('#viewHost');
  if (!host) return;
  const s = activeSession();
  if (!s) return;
  const list = $('.chat-inner', host);
  if (list) {
    const agent = activeAgent();
    list.innerHTML = s.messages.map((m) => renderMessage(m, agent)).join('');
    if (nearBottom) scrollChatBottom(); else if ($('#chatScroll')) $('#chatScroll').scrollTop = oldTop;
  } else renderAll();
}

async function runAgentLoop(session, assistant, provider, model, agent, history) {
  const msgs = history.map((m) => ({ role: m.role, content: m.content }));
  const ctx = buildTools();
  let steps = 0;
  let guard = 0;
  while (guard++ < 32) {
    if (ui.abort) throw new Error('已停止生成');
    const fullSystem = agent.prompt + '\n\n当前环境：' + (state.workspace ? ('工作区 ' + state.workspace) : '未选择本地工作区（不能读写文件或执行命令）') +
      '\n可用工具：' + (ctx.schemas.length ? ctx.schemas.map((t) => t.name).join(', ') : '无（直接用对话回答）') +
      '\n调用工具时请严格使用提供的工具协议；不需要工具时直接给出最终回答。';
    let res;
    try {
      res = await callModel(provider, model, msgs, { system: fullSystem, tools: ctx.schemas, temperature: state.settings.temperature });
    } catch (e) {
      const m = String(e && e.message || e);
      if (ctx.schemas.length && /tool|function|tools/i.test(m) && !/auth|key|401|403|429/i.test(m)) {
        // 某些兼容端点不支持 tools，退化为纯对话一次
        res = await callModel(provider, model, msgs, { system: fullSystem, temperature: state.settings.temperature });
      } else throw e;
    }
    if (ui.abort) throw new Error('已停止生成');
    if (!res.toolCalls || !res.toolCalls.length) {
      assistant.content = res.text || '（模型没有返回文本）';
      return;
    }
    if (steps >= state.settings.maxSteps) {
      assistant.content = (res.text ? res.text + '\n\n' : '') + '已达到最大工具调用轮数（' + state.settings.maxSteps + ' 步），已停止继续调用工具。可在设置中调大上限。';
      return;
    }
    steps++;
    msgs.push({ role: 'assistant', content: res.text || '', toolCalls: res.toolCalls });
    if (res.text) { assistant.content = res.text; redrawChatKeepScroll(); }
    for (const tc of res.toolCalls) {
      if (ui.abort) throw new Error('已停止生成');
      const step = { id: uid('st'), name: tc.name, args: tc.args || {}, status: 'awaiting' };
      assistant.toolLog.push(step);
      redrawChatKeepScroll();
      const ex = ctx.executors[tc.name];
      if (!ex) {
        step.status = 'error'; step.result = '未知工具或工具未启用：' + tc.name;
        msgs.push({ role: 'tool', toolCallId: tc.id, name: tc.name, content: step.result });
        redrawChatKeepScroll();
        continue;
      }
      if (needsApproval(tc.name) && state.settings.approval !== 'full') {
        const ok = await openApprovalModal(tc.name, tc.args);
        if (!ok) {
          step.status = 'denied'; step.result = '用户拒绝了本次工具调用，请根据情况改用其他方式或向用户说明。';
          msgs.push({ role: 'tool', toolCallId: tc.id, name: tc.name, content: step.result });
          redrawChatKeepScroll();
          continue;
        }
      }
      step.status = 'running';
      redrawChatKeepScroll();
      try {
        const out = await ex.run(tc.args || {});
        step.status = 'ok';
        step.result = typeof out === 'string' ? out : safeJson(out);
      } catch (e) {
        step.status = 'error';
        step.result = '工具执行失败：' + (e && e.message ? e.message : String(e));
      }
      msgs.push({ role: 'tool', toolCallId: tc.id, name: tc.name, content: (step.result || '').slice(0, 14000) });
      // 防止工具结果过大撑爆上下文
      if (msgs.length > 90) msgs.splice(1, msgs.length - 80);
      redrawChatKeepScroll();
    }
    assistant.pending = true;
    redrawChatKeepScroll();
  }
  assistant.content = assistant.content || '代理循环达到保护上限，已停止。';
}

/* ============================== Model adapters ============================== */
function sanitizeSchema(s) {
  if (!s || typeof s !== 'object') return { type: 'object', properties: {} };
  if (Array.isArray(s)) return s.map(sanitizeSchema);
  const out = {};
  Object.keys(s).forEach((k) => {
    if (k === '$schema' || k === 'additionalProperties' || k === 'default' || k === 'title' || k === 'examples') return;
    const v = s[k];
    if (k === 'properties' && v && typeof v === 'object') { out.properties = {}; Object.keys(v).forEach((pk) => { out.properties[pk] = sanitizeSchema(v[pk]); }); }
    else if (k === 'items' && v && typeof v === 'object') out.items = sanitizeSchema(v);
    else if (k === 'anyOf' || k === 'oneOf') out[k] = v.map(sanitizeSchema);
    else out[k] = v;
  });
  return out;
}

function textFromContent(c) {
  if (typeof c === 'string') return c;
  if (Array.isArray(c)) return c.map((x) => (typeof x === 'string' ? x : (x && (x.text || x.content)) || '')).join('');
  return c == null ? '' : String(c);
}

async function apiFetch(url, opts) {
  opts = opts || {};
  const method = (opts.method || 'GET').toUpperCase();
  const timeoutSec = opts.timeoutSec || 120;
  if (Bridge.available) {
    const res = await Bridge.call('http', { method: method, url: url, headers: opts.headers || {}, body: opts.body != null ? String(opts.body) : '', timeoutSec: timeoutSec });
    if (res && res.ok === false) throw new Error(res.error || '本机网络请求失败');
    const bodyText = String(res.body == null ? '' : res.body);
    return {
      ok: res.status >= 200 && res.status < 300, status: res.status, headers: res.headers || {},
      text: async () => bodyText, json: async () => JSON.parse(bodyText)
    };
  }
  try {
    return await fetch(url, { method: method, headers: opts.headers || {}, body: opts.body != null ? opts.body : undefined });
  } catch (e) {
    throw new Error('网络请求失败（浏览器直连可能被 CORS 拦截，建议使用 KK Go 桌面版，或让模型 / MCP 服务允许跨域）: ' + (e.message || e));
  }
}

function explainHttpError(providerName, status, bodyText) {
  let detail = '';
  try { const j = JSON.parse(bodyText); detail = (j.error && (j.error.message || (typeof j.error === 'string' ? j.error : JSON.stringify(j.error)))) || j.message || j.msg || ''; } catch (e) { detail = String(bodyText || '').slice(0, 240); }
  if (status === 401) return providerName + ' 返回 401：API Key 无效或已过期。请检查密钥是否正确。';
  if (status === 403) return providerName + ' 返回 403：没有权限或地区/额度受限。' + (detail ? '（' + detail + '）' : '');
  if (status === 404) return providerName + ' 返回 404：接口地址或模型名不存在。' + (detail ? '（' + detail + '）' : '');
  if (status === 429) return providerName + ' 返回 429：请求过于频繁或额度不足。' + (detail ? '（' + detail + '）' : '');
  return providerName + ' 请求失败（HTTP ' + status + '）' + (detail ? '：' + detail : '');
}

async function callModel(p, model, msgs, opts) {
  opts = opts || {};
  const kind = p.kind || 'openai';
  const base = String(p.baseUrl || '').replace(/\/+$/, '');
  const key = providerKey(p);
  if (!base) throw new Error('「' + p.name + '」未配置接口地址 Base URL');
  if (!key && !p.noKey && p.id !== 'custom') throw new Error('「' + p.name + '」尚未配置 API Key');
  if (kind === 'anthropic') return callAnthropic(p, base, key, model, msgs, opts);
  if (kind === 'gemini') return callGemini(p, base, key, model, msgs, opts);
  return callOpenAi(p, base, key, model, msgs, opts);
}

async function callOpenAi(p, base, key, model, msgs, opts) {
  const out = [];
  if (opts.system) out.push({ role: 'system', content: opts.system });
  msgs.forEach((m) => {
    if (m.role === 'tool') out.push({ role: 'tool', tool_call_id: m.toolCallId, content: String(m.content || '') });
    else if (m.role === 'assistant' && m.toolCalls && m.toolCalls.length) {
      out.push({ role: 'assistant', content: m.content || '', tool_calls: m.toolCalls.map((tc) => ({ id: tc.id, type: 'function', function: { name: tc.name, arguments: JSON.stringify(tc.args || {}) } })) });
    } else out.push({ role: m.role, content: String(m.content || '') });
  });
  const body = { model: model, messages: out, stream: false };
  if (opts.temperature != null) body.temperature = Number(opts.temperature);
  if (opts.tools && opts.tools.length) {
    body.tools = opts.tools.map((t) => ({ type: 'function', function: { name: t.name, description: t.description || '', parameters: t.parameters || { type: 'object', properties: {} } } }));
    body.tool_choice = 'auto';
  }
  const headers = { 'Content-Type': 'application/json', 'Accept': 'application/json' };
  if (key) headers['Authorization'] = 'Bearer ' + key;
  if (p.id === 'openrouter') { headers['HTTP-Referer'] = 'https://kkgo.fusion.local'; headers['X-Title'] = 'KK Go Fusion'; }
  const r = await apiFetch(base + '/chat/completions', { method: 'POST', headers: headers, body: JSON.stringify(body), timeoutSec: 180 });
  const text = await r.text();
  if (!r.ok) throw new Error(explainHttpError(p.name, r.status, text));
  let data; try { data = JSON.parse(text); } catch (e) { throw new Error(p.name + ' 返回了非 JSON 响应：' + text.slice(0, 200)); }
  if (data.error) throw new Error(p.name + ' 错误：' + (data.error.message || JSON.stringify(data.error)));
  const ch = data.choices && data.choices[0];
  if (!ch) throw new Error(p.name + ' 返回为空（没有 choices）');
  const msg = ch.message || {};
  const toolCalls = (msg.tool_calls || []).map((tc) => {
    let args = {};
    try { args = tc.function && tc.function.arguments ? JSON.parse(tc.function.arguments) : {}; } catch (e) { args = { _raw: tc.function ? tc.function.arguments : '' }; }
    if (!args || typeof args !== 'object') args = { value: args };
    return { id: tc.id || uid('call'), name: (tc.function && tc.function.name) || 'unknown', args: args };
  });
  return { text: textFromContent(msg.content), toolCalls: toolCalls, usage: data.usage || null };
}

async function callAnthropic(p, base, key, model, msgs, opts) {
  const messages = [];
  let i = 0;
  while (i < msgs.length) {
    const m = msgs[i];
    if (m.role === 'assistant') {
      const blocks = [];
      if (m.content) blocks.push({ type: 'text', text: String(m.content) });
      (m.toolCalls || []).forEach((tc) => {
        const safeId = String(tc.id || uid('toolu')).replace(/[^a-zA-Z0-9_-]/g, '_').slice(0, 60);
        blocks.push({ type: 'tool_use', id: safeId, name: tc.name, input: tc.args && typeof tc.args === 'object' ? tc.args : {} });
      });
      if (blocks.length) messages.push({ role: 'assistant', content: blocks });
      i++; continue;
    }
    if (m.role === 'tool') {
      const blocks = [];
      while (i < msgs.length && msgs[i].role === 'tool') {
        const t = msgs[i];
        blocks.push({ type: 'tool_result', tool_use_id: String(t.toolCallId || '').replace(/[^a-zA-Z0-9_-]/g, '_').slice(0, 60), content: String(t.content || '').slice(0, 14000) });
        i++;
      }
      messages.push({ role: 'user', content: blocks });
      continue;
    }
    messages.push({ role: 'user', content: String(m.content || '') });
    i++;
  }
  const body = { model: model, max_tokens: 4096, messages: messages };
  if (opts.system) body.system = String(opts.system);
  if (opts.temperature != null) body.temperature = Math.min(1, Math.max(0, Number(opts.temperature)));
  if (opts.tools && opts.tools.length) body.tools = opts.tools.map((t) => ({ name: t.name, description: t.description || '', input_schema: sanitizeSchema(t.parameters) }));
  const headers = { 'Content-Type': 'application/json', 'x-api-key': key, 'anthropic-version': '2023-06-01', 'anthropic-dangerous-direct-browser-access': 'true' };
  const r = await apiFetch(base + '/messages', { method: 'POST', headers: headers, body: JSON.stringify(body), timeoutSec: 180 });
  const text = await r.text();
  if (!r.ok) throw new Error(explainHttpError(p.name, r.status, text));
  let data; try { data = JSON.parse(text); } catch (e) { throw new Error(p.name + ' 返回了非 JSON 响应：' + text.slice(0, 200)); }
  if (data.type === 'error' || data.error) throw new Error(p.name + ' 错误：' + ((data.error && data.error.message) || JSON.stringify(data.error || data)));
  let outText = ''; const toolCalls = [];
  (data.content || []).forEach((b) => {
    if (b.type === 'text') outText += b.text || '';
    else if (b.type === 'tool_use') toolCalls.push({ id: b.id || uid('toolu'), name: b.name, args: (b.input && typeof b.input === 'object') ? b.input : {} });
  });
  return { text: outText, toolCalls: toolCalls, usage: data.usage || null };
}

async function callGemini(p, base, key, model, msgs, opts) {
  const contents = [];
  let i = 0;
  while (i < msgs.length) {
    const m = msgs[i];
    if (m.role === 'assistant') {
      const parts = [];
      if (m.content) parts.push({ text: String(m.content) });
      (m.toolCalls || []).forEach((tc) => parts.push({ functionCall: { name: tc.name, args: tc.args && typeof tc.args === 'object' ? tc.args : {} } }));
      if (parts.length) contents.push({ role: 'model', parts: parts });
      i++; continue;
    }
    if (m.role === 'tool') {
      const parts = [];
      while (i < msgs.length && msgs[i].role === 'tool') {
        const t = msgs[i];
        parts.push({ functionResponse: { name: t.name || 'tool', response: { result: String(t.content || '').slice(0, 14000) } } });
        i++;
      }
      contents.push({ role: 'user', parts: parts });
      continue;
    }
    contents.push({ role: 'user', parts: [{ text: String(m.content || '') }] });
    i++;
  }
  const body = { contents: contents };
  if (opts.system) body.systemInstruction = { parts: [{ text: String(opts.system) }] };
  const gc = { maxOutputTokens: 4096 };
  if (opts.temperature != null) gc.temperature = Math.min(2, Math.max(0, Number(opts.temperature)));
  body.generationConfig = gc;
  if (opts.tools && opts.tools.length) body.tools = [{ functionDeclarations: opts.tools.map((t) => ({ name: t.name, description: t.description || '', parameters: sanitizeSchema(t.parameters) })) }];
  const mName = encodeURIComponent(String(model).replace(/^models\//, ''));
  const url = base + '/models/' + mName + ':generateContent?key=' + encodeURIComponent(key);
  const r = await apiFetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body), timeoutSec: 180 });
  const text = await r.text();
  if (!r.ok) throw new Error(explainHttpError(p.name, r.status, text));
  let data; try { data = JSON.parse(text); } catch (e) { throw new Error(p.name + ' 返回了非 JSON 响应：' + text.slice(0, 200)); }
  if (data.error) throw new Error(p.name + ' 错误：' + (data.error.message || JSON.stringify(data.error)));
  if (data.promptFeedback && data.promptFeedback.blockReason) throw new Error(p.name + ' 安全策略阻止了该请求：' + data.promptFeedback.blockReason);
  const cand = data.candidates && data.candidates[0];
  if (!cand) throw new Error(p.name + ' 返回为空（没有 candidates）');
  let outText = ''; const toolCalls = [];
  const parts = (cand.content && cand.content.parts) || [];
  parts.forEach((part, idx) => {
    if (part.text) outText += part.text;
    else if (part.functionCall) toolCalls.push({ id: 'gem_' + Date.now().toString(36) + '_' + idx, name: part.functionCall.name, args: part.functionCall.args || {} });
  });
  return { text: outText, toolCalls: toolCalls, usage: data.usageMetadata || null };
}

/* ============================== Providers / Models UI ============================== */
function viewModels() {
  const list = Object.values(state.providers || {});
  const gw = state.providers['dsh-gateway'];
  const cards = list.map((p) => {
    const conn = providerConnected(p);
    const isActive = p.id === state.activeProvider;
    const allModels = p.models || [];
    const models = allModels.slice(0, 8);
    return '<div class="provider-card' + (p.shared ? ' shared' : '') + '">' +
      '<div class="provider-head">' +
      '<div class="provider-logo" style="background:' + esc(p.color || '#3482ff') + '">' + esc(p.short || p.name.slice(0, 2)) + '</div>' +
      '<div class="grow" style="min-width:0"><h3>' + esc(p.name) + ' ' + (isActive ? '<span class="tag blue">当前</span>' : '') + (p.shared ? ' <span class="tag blue">DSH 共用</span>' : '') + '</h3><div class="p-sub">' + esc(p.desc || p.baseUrl || '自定义模型服务') + '</div></div>' +
      '<span class="p-status tag ' + (conn ? 'green' : 'amber') + '">' + (conn ? '已连接' : (p.noKey ? '本地可用' : '未配置')) + '</span>' +
      '</div>' +
      '<div class="provider-models">' + (models.length ? models.map((m) => '<button class="model-chip' + (isActive && state.activeModel === m ? ' active' : '') + '" data-action="pickModel" data-provider="' + esc(p.id) + '" data-model="' + esc(m) + '" title="' + esc(m) + '">' + esc(m) + '</button>').join('') + (allModels.length > 8 ? '<button class="model-chip more" data-action="showModels" data-id="' + esc(p.id) + '">＋ 全部 ' + allModels.length + ' 个模型</button>' : '') : '<span class="muted small">还没有模型，点击「配置」获取或手动添加</span>') + '</div>' +
      '<div class="provider-foot">' +
      '<button class="btn sm" data-action="editProvider" data-id="' + esc(p.id) + '">⚙ 配置 / ' + (conn ? '修改密钥' : '连接') + '</button>' +
      '<button class="btn sm soft" data-action="testProvider" data-id="' + esc(p.id) + '">测试</button>' +
      (allModels.length > 8 ? '<button class="btn sm soft" data-action="showModels" data-id="' + esc(p.id) + '">模型列表</button>' : '') +
      '<span class="grow"></span>' +
      (allModels.length ? '<span class="muted small model-total">' + allModels.length + ' 个模型</span>' : '') +
      '</div></div>';
  }).join('');
  return '<div class="view-scroll">' +
    '<div class="section-head"><div><h2>连接你的模型</h2><p>支持 API Key 与 OAuth 2.0 PKCE 授权；密钥仅保存在本机，不会上传到 KK Go 服务器。</p></div>' +
    '<button class="btn primary" data-action="newProvider">＋ 添加自定义模型</button></div>' +
    (gw ? '<div class="callout shared-banner mb12"><span>⇄</span><div><b>DSH 插件共用已开启：</b>已通过本机 DSH 模型网关接入 ' + (gw.models || []).length + ' 个模型（来自你已安装的 TokenBank / NVIDIA / 灵犀·Tabbit / XD Pool / 免费模型等插件）。在对话页右上角切换模型即可直接使用。 <button class="btn sm soft" data-action="openPluginsCenter">查看插件共用中心</button></div></div>' : '') +
    '<div class="callout mb12"><span>◈</span><div>点击模型名称可直接切换当前对话模型。桌面端通过本机网络桥接请求，绕过浏览器 CORS 限制；移动 PWA 直接连接模型服务（需服务端允许跨域）。</div></div>' +
    '<div class="grid-auto">' + cards + '</div>' +
    '</div>';
}

function openProviderModal(id, isNew) {
  const p = id ? state.providers[id] : { id: 'custom_' + Date.now().toString(36), name: '', kind: 'openai', baseUrl: '', apiKey: '', oauthToken: '', models: [], custom: true, oauth: {} };
  ui.modal = { type: 'provider', id: p.id, isNew: !!isNew };
  ui.modalTemp = { models: (p.models || []).slice() };
  const o = p.oauth || {};
  const kindOpts = [['openai', 'OpenAI 兼容（/chat/completions）'], ['anthropic', 'Anthropic Claude（/messages）'], ['gemini', 'Google Gemini（generateContent）']];
  openModal(
    '<div class="modal-head"><h2>' + (isNew ? '添加自定义模型服务' : '配置 · ' + esc(p.name)) + '</h2><button class="icon-btn" data-action="closeModal" aria-label="关闭">✕</button></div>' +
    '<div class="modal-body">' +
    (p.id === 'custom' && false ? '' : '') +
    (p.id.startsWith('custom') || isNew ?
      '<div class="field"><label>显示名称</label><input class="input" id="pfName" value="' + esc(p.name || '') + '" placeholder="例如：公司中转站 / 本地 LM Studio"></div>' +
      '<div class="field"><label>接口协议</label><select class="input" id="pfKind">' + kindOpts.map((k) => '<option value="' + k[0] + '"' + ((p.kind || 'openai') === k[0] ? ' selected' : '') + '>' + esc(k[1]) + '</option>').join('') + '</select></div>' : '') +
    '<div class="field"><label>接口地址 Base URL</label><input class="input" id="pfBase" value="' + esc(p.baseUrl || '') + '" placeholder="https://api.openai.com/v1"></div>' +
    '<div class="field"><label>API Key / 访问令牌' + (p.noKey ? '（可留空）' : '') + '</label><input class="input" id="pfKey" type="password" autocomplete="off" value="' + esc(p.apiKey || '') + '" placeholder="sk-…（只保存在本机）"><div class="field-hint">也可以通过下方 OAuth 登录授权自动填入</div></div>' +
    '<div class="field"><label>模型列表（每行一个）</label><textarea class="input" id="pfModels" placeholder="gpt-4o&#10;deepseek-chat">' + esc((p.models || []).join('\n')) + '</textarea></div>' +
    '<div class="row mb12"><button class="btn sm" data-action="fetchModels">⟳ 从服务端获取模型列表</button><button class="btn sm" data-action="testProviderFromModal">测试连接</button><span class="grow"></span></div>' +
    '<details class="oauth-box"><summary>🔐 OAuth 2.0 授权登录（高级 · 可选）</summary>' +
    '<div class="field-hint mb12">适用于支持 OAuth 2.0 授权码 + PKCE 的模型网关 / 企业平台。桌面端会打开系统浏览器并自动监听 127.0.0.1 回调；移动端授权后粘贴回调链接。</div>' +
    '<div class="field-row"><div class="field"><label>Authorization Endpoint</label><input class="input" id="pfAuth" value="' + esc(o.authEndpoint || '') + '" placeholder="https://…/oauth/authorize"></div>' +
    '<div class="field"><label>Token Endpoint</label><input class="input" id="pfToken" value="' + esc(o.tokenEndpoint || '') + '" placeholder="https://…/oauth/token"></div></div>' +
    '<div class="field-row"><div class="field"><label>Client ID</label><input class="input" id="pfClient" value="' + esc(o.clientId || '') + '" placeholder="留空则尝试动态注册"></div>' +
    '<div class="field"><label>Client Secret（公共客户端可空）</label><input class="input" id="pfSecret" type="password" value="' + esc(o.clientSecret || '') + '"></div></div>' +
    '<div class="field-row"><div class="field"><label>Scope</label><input class="input" id="pfScope" value="' + esc(o.scope || '') + '" placeholder="openid profile"></div>' +
    '<div class="field"><label>动态注册 Endpoint（可选）</label><input class="input" id="pfReg" value="' + esc(o.registrationEndpoint || '') + '"></div></div>' +
    '<button class="btn sm primary" data-action="providerOAuth">授权并填入令牌</button> <span id="pfOAuthStatus" class="muted small"></span>' +
    '</details>' +
    '</div>' +
    '<div class="modal-foot"><span class="left" id="pfStatus"></span><button class="btn" data-action="closeModal">取消</button><button class="btn primary" data-action="saveProvider">保存</button></div>', true
  );
}

function readProviderForm() {
  const nameEl = $('#pfName'), kindEl = $('#pfKind');
  return {
    name: nameEl ? nameEl.value.trim() : '',
    kind: kindEl ? kindEl.value : null,
    baseUrl: ($('#pfBase') || {}).value ? $('#pfBase').value.trim() : '',
    apiKey: ($('#pfKey') || {}).value ? $('#pfKey').value.trim() : '',
    models: (($('#pfModels') || {}).value || '').split(/[\n,]+/).map((x) => x.trim()).filter(Boolean),
    oauth: {
      authEndpoint: ($('#pfAuth') || {}).value ? $('#pfAuth').value.trim() : '',
      tokenEndpoint: ($('#pfToken') || {}).value ? $('#pfToken').value.trim() : '',
      registrationEndpoint: ($('#pfReg') || {}).value ? $('#pfReg').value.trim() : '',
      clientId: ($('#pfClient') || {}).value ? $('#pfClient').value.trim() : '',
      clientSecret: ($('#pfSecret') || {}).value ? $('#pfSecret').value.trim() : '',
      scope: ($('#pfScope') || {}).value ? $('#pfScope').value.trim() : ''
    }
  };
}

function providerFormTemp() {
  const f = readProviderForm();
  const base = state.providers[ui.modal && ui.modal.id] || { id: 'custom_tmp', name: f.name || '自定义', color: '#64748b', short: '自', kind: f.kind || 'openai' };
  return Object.assign({}, base, f, { kind: f.kind || base.kind || 'openai', name: f.name || base.name, oauthToken: base.oauthToken || '' });
}

async function fetchProviderModels(temp) {
  const base = String(temp.baseUrl || '').replace(/\/+$/, '');
  const key = providerKey(temp);
  if (!base) throw new Error('请先填写 Base URL');
  if (temp.kind === 'gemini') {
    if (!key) throw new Error('Gemini 需要 API Key');
    const r = await apiFetch(base + '/models?key=' + encodeURIComponent(key), { method: 'GET', headers: { 'Accept': 'application/json' } });
    const text = await r.text(); if (!r.ok) throw new Error(explainHttpError(temp.name, r.status, text));
    const data = JSON.parse(text);
    return (data.models || []).map((m) => String(m.name || '').replace(/^models\//, '')).filter(Boolean);
  }
  if (temp.kind === 'anthropic') {
    const headers = { 'x-api-key': key, 'anthropic-version': '2023-06-01', 'anthropic-dangerous-direct-browser-access': 'true' };
    const r = await apiFetch(base + '/models?limit=100', { method: 'GET', headers: headers });
    const text = await r.text(); if (!r.ok) throw new Error(explainHttpError(temp.name, r.status, text));
    const data = JSON.parse(text); return (data.data || []).map((m) => m.id).filter(Boolean);
  }
  const headers = { 'Accept': 'application/json' }; if (key) headers['Authorization'] = 'Bearer ' + key;
  const r = await apiFetch(base + '/models', { method: 'GET', headers: headers });
  const text = await r.text(); if (!r.ok) throw new Error(explainHttpError(temp.name, r.status, text));
  const data = JSON.parse(text);
  return (data.data || data.models || []).map((m) => (typeof m === 'string' ? m : m.id || m.name)).filter(Boolean);
}

async function testProvider(id) {
  const p = state.providers[id]; if (!p) return;
  toast('正在测试 ' + p.name + '…');
  try {
    const models = await fetchProviderModels(p);
    if (!p.noKey && !providerKey(p) && p.id !== 'custom') throw new Error('尚未配置 API Key');
    toast('连接成功：' + (models.length ? '获取到 ' + models.length + ' 个模型' : '服务可访问'), 'ok');
    if (models.length) { p.models = Array.from(new Set([].concat(models, p.models || []))).slice(0, 100); save(); renderAll(); }
  } catch (e) { toast('连接失败：' + (e.message || e), 'err'); }
}

async function saveProviderFromModal() {
  const id = ui.modal && ui.modal.id; if (!id) return;
  const f = readProviderForm();
  let p = state.providers[id];
  if (!p) {
    p = Object.assign({}, PROVIDER_DEFS.find((d) => d.id === 'custom'), { id: id, apiKey: '', oauthToken: '', models: [], custom: true });
    state.providers[id] = p;
  }
  if (id.startsWith('custom') || p.custom) {
    if (!f.name) { $('#pfStatus').textContent = '请填写显示名称'; return; }
    p.name = f.name; p.short = f.name.slice(0, 2); p.kind = f.kind || p.kind || 'openai';
    p.desc = '自定义 ' + (p.kind === 'openai' ? 'OpenAI 兼容' : p.kind === 'anthropic' ? 'Anthropic' : 'Gemini') + ' 服务';
  }
  p.baseUrl = f.baseUrl;
  p.apiKey = f.apiKey;
  p.models = f.models;
  p.oauth = Object.assign({}, p.oauth || {}, f.oauth);
  if (!p.models.length) { $('#pfStatus').textContent = '请至少填写一个模型名称，或点击「获取模型列表」'; return; }
  if (!p.baseUrl) { $('#pfStatus').textContent = '请填写 Base URL'; return; }
  if (!state.providers[state.activeProvider] || state.activeProvider === 'deepseek' && !providerKey(state.providers[state.activeProvider]) && providerConnected(p)) {
    state.activeProvider = p.id; state.activeModel = p.models[0];
  }
  if (state.activeProvider === p.id && (!state.activeModel || p.models.indexOf(state.activeModel) < 0)) state.activeModel = p.models[0];
  save(true); closeModal(); renderAll(); toast('已保存 ' + p.name, 'ok');
}

async function providerOAuthFlow() {
  const temp = providerFormTemp();
  const o = temp.oauth || {};
  const statusEl = $('#pfOAuthStatus');
  if (!o.authEndpoint || !o.tokenEndpoint) { if (statusEl) statusEl.textContent = '请先填写 Authorization Endpoint 与 Token Endpoint'; return; }
  try {
    if (statusEl) statusEl.textContent = '正在发起 OAuth…';
    const tok = await oauthPkceFlow(o, (msg) => { if (statusEl) statusEl.textContent = msg; });
    const keyEl = $('#pfKey'); if (keyEl) keyEl.value = tok.accessToken;
    if (statusEl) statusEl.textContent = '授权成功，令牌已填入 API Key（请保存）';
    toast('OAuth 授权成功', 'ok');
  } catch (e) { if (statusEl) statusEl.textContent = '授权失败：' + (e.message || e); toast('OAuth 授权失败：' + (e.message || e), 'err'); }
}

/* ============================== OAuth PKCE ============================== */
function b64url(bytes) {
  let bin = '';
  new Uint8Array(bytes).forEach((b) => { bin += String.fromCharCode(b); });
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
async function pkcePair() {
  const rnd = crypto.getRandomValues(new Uint8Array(48));
  const verifier = b64url(rnd);
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier));
  return { verifier: verifier, challenge: b64url(digest), state: b64url(crypto.getRandomValues(new Uint8Array(16))) };
}

async function oauthPkceFlow(o, onStatus) {
  const port = Number(o.redirectPort || 53682);
  const redirectUri = 'http://127.0.0.1:' + port + '/callback';
  const cb = onStatus || function () {};
  const pk = await pkcePair();
  let clientId = String(o.clientId || '').trim();
  let clientSecret = String(o.clientSecret || '').trim();
  if (!clientId && o.registrationEndpoint) {
    cb('正在动态注册 OAuth 客户端…');
    const rr = await apiFetch(o.registrationEndpoint, {
      method: 'POST', headers: { 'Content-Type': 'application/json', 'Accept': 'application/json' },
      body: JSON.stringify({ client_name: 'KK Go Fusion', redirect_uris: [redirectUri], grant_types: ['authorization_code', 'refresh_token'], response_types: ['code'], token_endpoint_auth_method: 'none' })
    });
    const rt = await rr.text();
    if (!rr.ok) throw new Error('动态客户端注册失败（HTTP ' + rr.status + '）：' + rt.slice(0, 200));
    const reg = JSON.parse(rt); clientId = reg.client_id; if (reg.client_secret) clientSecret = reg.client_secret;
    if (!clientId) throw new Error('动态注册未返回 client_id');
  }
  if (!clientId) throw new Error('缺少 Client ID（且没有可用的动态注册端点）');
  const params = new URLSearchParams({ response_type: 'code', client_id: clientId, redirect_uri: redirectUri, code_challenge: pk.challenge, code_challenge_method: 'S256', state: pk.state });
  if (o.scope) params.set('scope', o.scope);
  const authUrl = o.authEndpoint + (o.authEndpoint.indexOf('?') >= 0 ? '&' : '?') + params.toString();
  let code = '';
  if (Bridge.available) {
    cb('已打开浏览器，请在浏览器中完成授权…');
    await Bridge.call('oauthStart', { authUrl: authUrl, port: port });
    let done = false;
    for (let i = 0; i < 300; i++) {
      await sleep(650);
      const poll = await Bridge.call('oauthPoll', {});
      if (poll.status === 'done') {
        const u = new URL('http://127.0.0.1' + poll.callbackPath);
        const err = u.searchParams.get('error'); if (err) throw new Error('授权被拒绝：' + err + ' ' + (u.searchParams.get('error_description') || ''));
        if (u.searchParams.get('state') && u.searchParams.get('state') !== pk.state) throw new Error('OAuth state 校验失败');
        code = u.searchParams.get('code') || ''; done = true; break;
      }
      if (poll.status === 'error') throw new Error('等待回调失败：' + (poll.error || '未知错误'));
    }
    if (!done) throw new Error('等待授权超时（5 分钟）');
  } else {
    cb('已打开授权页面，完成后请粘贴回调地址…');
    try { window.open(authUrl, '_blank', 'noopener'); } catch (e) {}
    const pasted = window.prompt('完成授权后，请把浏览器地址栏里的完整回调 URL 粘贴到这里：');
    if (!pasted) throw new Error('已取消');
    let u; try { u = new URL(pasted.trim()); } catch (e) { throw new Error('回调 URL 格式不正确'); }
    const err = u.searchParams.get('error'); if (err) throw new Error('授权被拒绝：' + err);
    if (u.searchParams.get('state') && u.searchParams.get('state') !== pk.state) throw new Error('OAuth state 校验失败');
    code = u.searchParams.get('code') || ''; if (!code) throw new Error('回调 URL 中缺少 code 参数');
  }
  cb('正在交换访问令牌…');
  const form = new URLSearchParams({ grant_type: 'authorization_code', code: code, redirect_uri: redirectUri, client_id: clientId, code_verifier: pk.verifier });
  if (clientSecret) form.set('client_secret', clientSecret);
  const tr = await apiFetch(o.tokenEndpoint, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded', 'Accept': 'application/json' }, body: form.toString() });
  const tt = await tr.text();
  if (!tr.ok) throw new Error('令牌交换失败（HTTP ' + tr.status + '）：' + tt.slice(0, 240));
  let data; try { data = JSON.parse(tt); } catch (e) { throw new Error('令牌响应不是 JSON：' + tt.slice(0, 160)); }
  const accessToken = data.access_token || data.api_key || data.token;
  if (!accessToken) throw new Error('令牌响应缺少 access_token');
  return { accessToken: accessToken, refreshToken: data.refresh_token || '', expiresAt: data.expires_in ? Date.now() + Number(data.expires_in) * 1000 : 0 };
}

/* ============================== MCP ============================== */
function parseMcpBody(text, id) {
  const trimmed = String(text || '').trim();
  if (!trimmed) return null;
  try { return JSON.parse(trimmed); } catch (e) {}
  // SSE: 多个 event，取匹配 id 或最后一个有 result/error 的消息
  let last = null;
  trimmed.split(/\r?\n\r?\n/).forEach((chunk) => {
    const dataLines = chunk.split(/\r?\n/).filter((l) => l.startsWith('data:')).map((l) => l.slice(5).trim()).filter(Boolean);
    if (!dataLines.length) return;
    const obj = parseJsonSafe(dataLines.join('\n'), null);
    if (!obj) return;
    if (id != null && obj.id === id) last = obj;
    else if (!last && (obj.result !== undefined || obj.error !== undefined)) last = obj;
  });
  return last;
}

async function mcpRpc(server, method, params, opts) {
  opts = opts || {};
  const headers = { 'Content-Type': 'application/json', 'Accept': 'application/json, text/event-stream', 'MCP-Protocol-Version': '2025-03-26' };
  if (server.token) headers['Authorization'] = 'Bearer ' + server.token;
  if (server.accessToken) headers['Authorization'] = 'Bearer ' + server.accessToken;
  if (server.sessionId) headers['Mcp-Session-Id'] = server.sessionId;
  if (server.customHeaders && typeof server.customHeaders === 'object') Object.assign(headers, server.customHeaders);
  const payload = { jsonrpc: '2.0', method: method, params: params || {} };
  const reqId = opts.notification ? undefined : (++ui.rpcSeq);
  if (!opts.notification) payload.id = reqId;
  const r = await apiFetch(server.url, { method: 'POST', headers: headers, body: JSON.stringify(payload), timeoutSec: 60 });
  const h = r.headers || {};
  let sid = '';
  Object.keys(h).forEach((k) => { if (k.toLowerCase() === 'mcp-session-id') sid = h[k]; });
  if (sid) server.sessionId = Array.isArray(sid) ? sid[0] : sid;
  const text = await r.text();
  if (opts.notification && (r.status === 202 || r.status === 204 || r.status === 200)) return {};
  const msg = parseMcpBody(text, reqId);
  if (!r.ok) throw new Error((msg && msg.error && msg.error.message) || text.slice(0, 240) || ('MCP 请求失败 HTTP ' + r.status));
  if (msg && msg.error) throw new Error(msg.error.message || JSON.stringify(msg.error));
  return (msg && msg.result) || {};
}

async function connectMcp(id) {
  const srv = (state.mcpServers || []).find((s) => s.id === id); if (!srv) return;
  srv.lastError = '';
  srv.connecting = true; save(); renderAll();
  try {
    srv.sessionId = '';
    const init = await mcpRpc(srv, 'initialize', { protocolVersion: '2025-03-26', capabilities: { roots: { listChanged: false } }, clientInfo: { name: 'KK Go Fusion', version: APP_VERSION } });
    srv.serverInfo = (init && init.serverInfo) || {};
    try { await mcpRpc(srv, 'notifications/initialized', {}, { notification: true }); } catch (e) {}
    const toolsRes = await mcpRpc(srv, 'tools/list', {});
    srv.tools = Array.isArray(toolsRes.tools) ? toolsRes.tools.map((t) => ({ name: t.name, description: t.description || '', inputSchema: t.inputSchema || { type: 'object', properties: {} } })) : [];
    srv.connected = true;
    srv.connectedAt = Date.now();
    toast('MCP 已连接：' + srv.name + ' · ' + srv.tools.length + ' 个工具', 'ok');
  } catch (e) {
    srv.connected = false; srv.lastError = e.message || String(e);
    toast('MCP 连接失败：' + srv.lastError, 'err');
  } finally {
    srv.connecting = false; save(); renderAll();
  }
}

async function callMcpTool(srv, toolName, args) {
  const res = await mcpRpc(srv, 'tools/call', { name: toolName, arguments: args || {} });
  let out = '';
  if (res && Array.isArray(res.content)) {
    out = res.content.map((c) => {
      if (c.type === 'text') return c.text || '';
      if (c.type === 'image') return '[图片 ' + (c.mimeType || 'image') + ' 已省略]';
      if (c.type === 'resource') return '[资源 ' + ((c.resource && (c.resource.uri || c.resource.text)) || '') + ']';
      return JSON.stringify(c);
    }).join('\n');
  } else if (res && res.structuredContent) out = JSON.stringify(res.structuredContent, null, 2);
  else out = JSON.stringify(res || {});
  if (res && res.isError) throw new Error('MCP 工具返回错误：' + out.slice(0, 500));
  return out || '（工具没有返回文本）';
}

function openMcpModal(id, presetId) {
  let srv = id ? (state.mcpServers || []).find((s) => s.id === id) : null;
  const preset = MCP_PRESETS.find((p) => p.id === presetId) || null;
  const o = (srv && srv.oauth) || { authEndpoint: '', tokenEndpoint: '', registrationEndpoint: '', clientId: '', clientSecret: '', scope: '' };
  ui.modal = { type: 'mcp', id: id || null, preset: presetId || null };
  openModal(
    '<div class="modal-head"><h2>' + (srv ? '编辑 MCP 服务器' : '添加 MCP 服务器') + '</h2><button class="icon-btn" data-action="closeModal">✕</button></div>' +
    '<div class="modal-body">' +
    (preset ? '<div class="callout mb12"><span>⇄</span><div>' + esc(preset.hint) + '</div></div>' : '') +
    '<div class="field"><label>名称</label><input class="input" id="mcpName" value="' + esc((srv && srv.name) || (preset && preset.name) || '') + '" placeholder="例如：GitHub MCP"></div>' +
    '<div class="field"><label>MCP 服务器地址（Streamable HTTP）</label><input class="input" id="mcpUrl" value="' + esc((srv && srv.url) || (preset && preset.url) || '') + '" placeholder="https://example.com/mcp"></div>' +
    '<div class="field"><label>Bearer Token / API Key（可选）</label><input class="input" id="mcpToken" type="password" value="' + esc((srv && srv.token) || '') + '" placeholder="使用 OAuth 授权时可留空"></div>' +
    '<details class="oauth-box" ' + (srv && srv.oauth && srv.oauth.authEndpoint ? 'open' : '') + '><summary>🔐 OAuth 2.0 PKCE 授权（高级）</summary>' +
    '<div class="field-hint mb12">填写授权服务器的端点后，可点击列表里的「OAuth 授权」打开浏览器完成授权；桌面端自动监听 127.0.0.1:53682 回调。</div>' +
    '<div class="field"><label>Authorization Endpoint</label><input class="input" id="mcpAuth" value="' + esc(o.authEndpoint || '') + '" placeholder="https://…/authorize"></div>' +
    '<div class="field"><label>Token Endpoint</label><input class="input" id="mcpTokenEp" value="' + esc(o.tokenEndpoint || '') + '" placeholder="https://…/token"></div>' +
    '<div class="field-row"><div class="field"><label>Client ID（可空）</label><input class="input" id="mcpClient" value="' + esc(o.clientId || '') + '"></div><div class="field"><label>动态注册 Endpoint（可选）</label><input class="input" id="mcpReg" value="' + esc(o.registrationEndpoint || '') + '"></div></div>' +
    '<div class="field-row"><div class="field"><label>Scope</label><input class="input" id="mcpScope" value="' + esc(o.scope || '') + '" placeholder="read write"></div><div class="field"><label>Client Secret（公共客户端可空）</label><input class="input" id="mcpSecret" type="password" value="' + esc(o.clientSecret || '') + '"></div></div>' +
    '</details></div>' +
    '<div class="modal-foot"><span class="left" id="mcpModalStatus"></span><button class="btn" data-action="closeModal">取消</button><button class="btn primary" data-action="saveMcp">保存并连接</button></div>', true
  );
}

async function saveMcpFromModal() {
  const name = $('#mcpName').value.trim(), url = $('#mcpUrl').value.trim();
  if (!name || !url) { $('#mcpModalStatus').textContent = '请填写名称与服务器地址'; return; }
  if (!/^https?:\/\//i.test(url)) { $('#mcpModalStatus').textContent = '地址需要以 http:// 或 https:// 开头'; return; }
  let srv = ui.modal.id ? (state.mcpServers || []).find((s) => s.id === ui.modal.id) : null;
  if (!srv) { srv = { id: uid('mcp'), tools: [], connected: false }; state.mcpServers.push(srv); }
  srv.name = name; srv.url = url; srv.token = $('#mcpToken').value.trim();
  srv.oauth = { authEndpoint: $('#mcpAuth').value.trim(), tokenEndpoint: $('#mcpTokenEp').value.trim(), registrationEndpoint: $('#mcpReg').value.trim(), clientId: $('#mcpClient').value.trim(), clientSecret: $('#mcpSecret').value.trim(), scope: $('#mcpScope').value.trim(), redirectPort: 53682 };
  save(true); closeModal(); renderAll();
  await connectMcp(srv.id);
}

async function mcpOAuth(id) {
  const srv = (state.mcpServers || []).find((s) => s.id === id); if (!srv) return;
  const o = srv.oauth || {};
  if (!o.authEndpoint || !o.tokenEndpoint) { toast('请先编辑该 MCP 服务器，填写 OAuth 授权端点与令牌端点', 'err'); openMcpModal(id); return; }
  toast('正在发起 MCP OAuth 授权…');
  try {
    const tok = await oauthPkceFlow(o, (msg) => toast(msg));
    srv.accessToken = tok.accessToken; srv.token = ''; srv.oauthExpiresAt = tok.expiresAt || 0;
    save(); toast('OAuth 授权成功，正在连接 MCP…', 'ok');
    await connectMcp(id);
  } catch (e) { toast('OAuth 失败：' + (e.message || e), 'err'); }
}

/* ============================== Connectors view ============================== */
function viewConnectors() {
  const tab = ui.mcpTab || 'servers';
  let body = '';
  if (tab === 'servers') {
    const list = state.mcpServers || [];
    body = '<div class="section-head"><div><h2>MCP 服务器</h2><p>兼容 Streamable HTTP MCP；连接后工具会自动出现在智能体可用工具里。</p></div><button class="btn primary" data-action="newMcp">＋ 添加 MCP 服务器</button></div>' +
      (list.length ? '<div class="grid-auto">' + list.map((s) => {
        const count = (s.tools || []).length;
        return '<div class="mcp-card">' +
          '<h3>' + esc(s.name) + ' <span class="tag ' + (s.connected ? 'green' : (s.connecting ? 'amber' : 'red')) + '">' + (s.connected ? '已连接' : (s.connecting ? '连接中…' : '未连接')) + '</span>' + (s.accessToken ? '<span class="tag blue">OAuth</span>' : '') + '</h3>' +
          '<div class="mcp-url" title="' + esc(s.url) + '">' + esc(s.url) + '</div>' +
          (s.connected ? '<div class="small muted">' + esc((s.serverInfo && s.serverInfo.name) || 'MCP Server') + ' · ' + count + ' 个工具' + (s.sessionId ? ' · 会话已保持' : '') + '</div>' : '') +
          (s.lastError ? '<div class="msg-error">⚠ ' + esc(s.lastError) + '</div>' : '') +
          (count ? '<div class="mcp-tools">' + s.tools.slice(0, 12).map((t) => '<span class="tag" title="' + esc(t.description || '') + '">' + esc(t.name) + '</span>').join('') + (count > 12 ? '<span class="tag">+' + (count - 12) + '</span>' : '') + '</div>' : '') +
          '<div class="row mt8">' +
          (s.connected ? '<button class="btn sm" data-action="mcpConnect" data-id="' + esc(s.id) + '">重新连接</button><button class="btn sm" data-action="mcpDisconnect" data-id="' + esc(s.id) + '">断开</button>' : '<button class="btn sm primary" data-action="mcpConnect" data-id="' + esc(s.id) + '"' + (s.connecting ? ' disabled' : '') + '>连接</button>') +
          (s.oauth && s.oauth.authEndpoint ? '<button class="btn sm soft" data-action="mcpOAuth" data-id="' + esc(s.id) + '">OAuth 授权</button>' : '') +
          '<span class="grow"></span><button class="btn sm" data-action="editMcp" data-id="' + esc(s.id) + '">编辑</button><button class="btn sm danger" data-action="deleteMcp" data-id="' + esc(s.id) + '">删除</button>' +
          '</div></div>';
      }).join('') + '</div>' : '<div class="card empty"><b>还没有 MCP 服务器</b>可以从「快捷连接器」选择 GitHub / Cloudflare / Supabase 模板，或添加自定义 Streamable HTTP MCP 服务器。</div>');
  } else if (tab === 'presets') {
    body = '<div class="section-head"><div><h2>快捷连接器</h2><p>常见服务 MCP 模板；端点与授权方式以服务商官方文档为准。</p></div></div>' +
      '<div class="grid-auto">' + MCP_PRESETS.map((p) =>
        '<div class="provider-card"><div class="provider-head"><div class="provider-logo" style="background:linear-gradient(135deg,#334155,#64748b)">' + esc(p.name.slice(0, 1)) + '</div><div class="grow"><h3>' + esc(p.name) + '</h3><div class="p-sub">' + esc(p.hint) + '</div></div></div>' +
        '<div class="mcp-url">' + esc(p.url || '自定义地址') + '</div>' +
        '<div class="provider-foot"><button class="btn sm primary" data-action="useMcpPreset" data-preset="' + esc(p.id) + '">使用此模板</button></div></div>'
      ).join('') + '</div>';
  } else {
    const provs = Object.values(state.providers || {}).filter(providerConnected);
    const servers = (state.mcpServers || []).filter((s) => s.connected);
    body = '<div class="section-head"><div><h2>我的连接</h2><p>已授权的模型与 MCP 工具总览</p></div></div>' +
      '<div class="grid-2">' +
      '<div class="card"><h3 class="card-title">已连接模型提供方</h3>' + (provs.length ? provs.map((p) => '<div class="plugin-row mt8"><span class="provider-logo" style="width:24px;height:24px;font-size:10px;border-radius:7px;background:' + esc(p.color) + '">' + esc(p.short) + '</span><b>' + esc(p.name) + '</b><span class="tag green">已连接</span></div>').join('') : '<p class="card-sub">暂无，请到「模型与 API」配置。</p>') + '</div>' +
      '<div class="card"><h3 class="card-title">已连接 MCP 服务器</h3>' + (servers.length ? servers.map((s) => '<div class="plugin-row mt8"><b>' + esc(s.name) + '</b><span class="tag green">' + (s.tools || []).length + ' 工具</span></div>').join('') : '<p class="card-sub">暂无，请到「MCP 服务器」连接。</p>') + '</div>' +
      '</div>' +
      '<div class="callout mt12"><span>🛡</span><div>所有令牌只存储在本机浏览器 localStorage，不会经过 KK Go 服务器；跨域请求由桌面端本机桥接直接发往目标服务。</div></div>';
  }
  return '<div class="view-scroll">' +
    '<div class="tabs">' +
    '<button class="' + (tab === 'servers' ? 'active' : '') + '" data-action="mcpTab" data-tab="servers">MCP 服务器</button>' +
    '<button class="' + (tab === 'presets' ? 'active' : '') + '" data-action="mcpTab" data-tab="presets">快捷连接器</button>' +
    '<button class="' + (tab === 'mine' ? 'active' : '') + '" data-action="mcpTab" data-tab="mine">我的连接</button>' +
    '</div>' + body + '</div>';
}

/* ============================== Agents view ============================== */
function viewAgents() {
  const list = state.agents || defaultAgents();
  return '<div class="view-scroll">' +
    '<div class="section-head"><div><h2>智能体预设</h2><p>参考 Claude Code、Codex、Grok、WorkBuddy、Muse 的能力定位；点击「设为当前」立即生效，提示词可自由修改。</p></div><button class="btn" data-action="resetAgents">恢复默认</button></div>' +
    '<div class="grid-2">' + list.map((a) =>
      '<div class="agent-card' + (a.id === state.activeAgent ? ' active' : '') + '">' +
      '<div class="row"><div class="agent-ico" style="background:' + esc(a.color || '#e8f1ff') + '">' + esc(a.icon || '✦') + '</div><div class="grow"><h3>' + esc(a.name) + (a.id === state.activeAgent ? ' <span class="tag blue">当前</span>' : '') + '</h3><div class="muted small">' + esc(a.short || '') + '</div></div></div>' +
      '<textarea class="input" data-input="agentPrompt" data-id="' + esc(a.id) + '" placeholder="系统提示词">' + esc(a.prompt || '') + '</textarea>' +
      '<div class="row"><button class="btn sm primary" data-action="setAgent" data-id="' + esc(a.id) + '">设为当前</button><button class="btn sm" data-action="saveAgent" data-id="' + esc(a.id) + '">保存提示词</button><span class="grow"></span><span class="muted small">' + esc(a.name) + '</span></div>' +
      '</div>'
    ).join('') + '</div>' +
    '<div class="callout mt12"><span>⌘</span><div>当前工具：' + (Bridge.available ? (state.workspace ? 'list_dir · read_file · write_file · run_shell · fetch_url · task_add' : 'fetch_url · task_add（选择工作区后可解锁文件与终端工具）') : 'task_add（移动 / 网页版；桌面端解锁本机工具）') + (state.mcpServers && state.mcpServers.some((s) => s.connected) ? ' · MCP 工具' : '') + '</div></div>' +
    '</div>';
}

/* ============================== Workspace view ============================== */
async function refreshWorkspace() {
  if (!Bridge.available) { if (state.view === 'workspace') renderView(); return; }
  try {
    const info = await Bridge.call('info', {});
    if (info && info.workspace) state.workspace = info.workspace;
    else if (state.workspace) {
      try { const r = await Bridge.call('setWorkspace', { path: state.workspace }); if (r && r.path) state.workspace = r.path; }
      catch (e) { state.workspace = ''; save(); toast('之前授权的工作区不可用，请重新选择：' + (e.message || ''), 'err'); }
    }
    if (!state.workspace) { ui.ws.error = ''; renderSidebar(); if (state.view === 'workspace') renderView(); return; }
    const r = await Bridge.call('listDir', { path: '' });
    if (r.ok === false) { ui.ws.error = r.error; renderView(); return; }
    ui.ws.listing = { '': r.entries || [] };
    ui.ws.expanded = [];
    ui.ws.error = '';
  } catch (e) { ui.ws.error = e.message || String(e); }
  renderSidebar();
  if (state.view === 'workspace') renderView();
}

async function pickWorkspace() {
  if (!Bridge.available) { toast('本地工作区仅在 KK Go 桌面端可用；移动版可使用对话、模型、MCP 与任务看板', 'err'); return; }
  try {
    const r = await Bridge.call('pickWorkspace', {});
    if (r && r.path) {
      state.workspace = r.path; ui.ws = { listing: {}, expanded: [], activeFile: null, content: '', dirty: false, tab: 'files', termLog: ui.ws.termLog || [], busy: false };
      save(); toast('工作区已授权：' + r.path, 'ok');
      if (state.view === 'workspace') refreshWorkspace(); else { renderSidebar(); if (state.view === 'chat') renderView(); }
    }
  } catch (e) { toast('选择失败：' + (e.message || e), 'err'); }
}

async function wsLoadDir(path) {
  try {
    const r = await Bridge.call('listDir', { path: path });
    if (r.ok === false) throw new Error(r.error);
    ui.ws.listing[path] = r.entries || [];
    if (ui.ws.expanded.indexOf(path) < 0) ui.ws.expanded.push(path);
  } catch (e) { toast('读取目录失败：' + (e.message || e), 'err'); }
  if (state.view === 'workspace') renderView();
}

async function wsOpenFile(path) {
  try {
    const r = await Bridge.call('readFile', { path: path });
    if (r.ok === false) throw new Error(r.error);
    ui.ws.activeFile = path; ui.ws.content = r.content || ''; ui.ws.dirty = false; ui.ws.tab = 'files';
    if (state.view === 'workspace') renderView();
  } catch (e) { toast('打开文件失败：' + (e.message || e), 'err'); }
}

async function wsSaveFile() {
  if (!ui.ws.activeFile) return;
  const ta = $('#codeEditor'); const content = ta ? ta.value : ui.ws.content;
  try {
    const r = await Bridge.call('writeFile', { path: ui.ws.activeFile, content: content });
    if (r.ok === false) throw new Error(r.error);
    ui.ws.content = content; ui.ws.dirty = false; toast('已保存 ' + ui.ws.activeFile, 'ok'); renderView();
  } catch (e) { toast('保存失败：' + (e.message || e), 'err'); }
}

async function wsRunShell() {
  const inp = $('#termInput'); const cmd = inp ? inp.value.trim() : ''; if (!cmd) return;
  if (inp) inp.value = '';
  ui.ws.termLog.push({ type: 'cmd', text: cmd });
  ui.ws.termLog.push({ type: 'out', text: '执行中…' });
  renderView();
  try {
    const r = await Bridge.call('runShell', { command: cmd, cwd: '' });
    ui.ws.termLog.pop();
    ui.ws.termLog.push({ type: (r.exitCode === 0 ? 'out' : 'err'), text: (r.output || '（无输出）') + '\n[exitCode=' + r.exitCode + ']' });
  } catch (e) { ui.ws.termLog.pop(); ui.ws.termLog.push({ type: 'err', text: '执行失败：' + (e.message || e) }); }
  renderView();
  const out = $('#termOut'); if (out) out.scrollTop = out.scrollHeight;
}

function treeHtml() {
  const expanded = ui.ws.expanded || [];
  let html = '';
  const renderLevel = (dirPath, depth) => {
    const entries = ui.ws.listing[dirPath] || [];
    entries.forEach((e) => {
      const rel = dirPath ? dirPath + '/' + e.name : e.name;
      const isDir = e.isDir;
      const open = isDir && expanded.indexOf(rel) >= 0;
      html += '<div class="tree-row' + (rel === ui.ws.activeFile ? ' active' : '') + '" data-action="wsEntry" data-path="' + esc(rel) + '" data-dir="' + (isDir ? '1' : '0') + '" style="padding-left:' + (7 + depth * 14) + 'px" role="button">' +
        '<span class="tw">' + (isDir ? (open ? '▾' : '▸') : '') + '</span><span class="tname">' + (isDir ? '📁 ' : '') + esc(e.name) + '</span>' + (!isDir ? '<span class="tsize">' + esc(fmtBytes(e.size)) + '</span>' : '') + '</div>';
      if (isDir && open) renderLevel(rel, depth + 1);
    });
  };
  renderLevel('', 0);
  return html || '<div class="empty">空工作区</div>';
}

function viewWorkspace() {
  if (!Bridge.available) {
    return '<div class="view-scroll"><div class="card"><div class="empty"><b>移动 / 网页版</b>本地工作区与终端需要在 KK Go 桌面端授权文件夹后使用。<br>你仍然可以使用对话、模型 API、MCP 远程连接、任务看板与提示词库。</div>' +
      '<div class="row" style="justify-content:center"><button class="btn primary" data-action="nav" data-view="chat">返回对话</button><button class="btn" data-action="nav" data-view="models">配置模型</button></div></div></div>';
  }
  if (!state.workspace) {
    return '<div class="view-scroll"><div class="card"><div class="empty"><b>授权一个工作区文件夹</b>Agent 只能在你授权的文件夹内读写文件与执行命令，不会越界访问其他目录。<br>授权后可在对话中让编码代理读取代码、修改文件并运行测试。</div>' +
      '<div class="row" style="justify-content:center"><button class="btn primary" data-action="pickWorkspace">▣ 选择工作区文件夹</button></div></div></div>';
  }
  const tab = ui.ws.tab || 'files';
  let right = '';
  if (tab === 'terminal') {
    right = '<div class="ws-body"><div class="term"><div class="term-out" id="termOut">' +
      (ui.ws.termLog.length ? ui.ws.termLog.map((l) => '<div class="term-line-' + l.type + '">' + (l.type === 'cmd' ? '❯ ' : '') + esc(l.text) + '</div>').join('') : '<div class="muted">在下方输入命令，例如 dir / git status / npm test…</div>') +
      '</div><div class="term-input-row"><span>❯</span><input id="termInput" data-input="term" placeholder="输入命令后按 Enter 运行…" autocomplete="off"><button data-action="termRun">运行</button></div></div></div>';
  } else {
    right = ui.ws.activeFile ?
      '<div class="ws-body"><div class="ws-panel-head"><span>' + esc(ui.ws.activeFile) + '</span>' + (ui.ws.dirty ? '<span class="tag amber">未保存</span>' : '') + '<span class="grow"></span><button class="btn sm primary" data-action="wsSave">保存</button></div>' +
      '<textarea id="codeEditor" class="code-editor" data-input="editor" spellcheck="false">' + esc(ui.ws.content) + '</textarea></div>' :
      '<div class="ws-body"><div class="empty"><b>选择一个文件</b>从左侧文件树点击文本文件即可预览与编辑；改动后点击保存，或 Ctrl+S。</div></div>';
  }
  return '<div class="view-scroll" style="display:flex;flex-direction:column;overflow:hidden;padding-bottom:4px">' +
    '<div class="section-head" style="flex:0 0 auto"><div><h2>工作区</h2><p title="' + esc(state.workspace) + '">▣ ' + esc(shortPath(state.workspace, 60)) + '</p></div>' +
    '<div class="row"><button class="btn sm" data-action="wsRefresh">⟳ 刷新</button><button class="btn sm" data-action="pickWorkspace">更换工作区</button></div></div>' +
    (ui.ws.error ? '<div class="msg-error mb12">⚠ ' + esc(ui.ws.error) + '</div>' : '') +
    '<div class="ws-layout">' +
    '<div class="ws-panel ws-tree-panel"><div class="ws-panel-head"><span>文件</span><span class="path">' + esc(shortPath(state.workspace, 20)) + '</span></div><div class="tree">' + (ui.ws.listing[''] ? treeHtml() : '<div class="empty">加载中…</div>') + '</div></div>' +
    '<div class="ws-panel ws-editor-panel"><div class="ws-tabs"><button class="' + (tab === 'files' ? 'active' : '') + '" data-action="wsTab" data-tab="files">文件编辑</button><button class="' + (tab === 'terminal' ? 'active' : '') + '" data-action="wsTab" data-tab="terminal">终端</button></div>' + right + '</div>' +
    '</div></div>';
}

/* ============================== Tasks view ============================== */
function viewTasks() {
  const cols = [['todo', '待办'], ['doing', '进行中'], ['done', '已完成']];
  const tasks = state.tasks || [];
  return '<div class="view-scroll">' +
    '<div class="section-head"><div><h2>任务看板</h2><p>把想法拆成任务；点击「交给 Agent」会自动新建对话并让当前智能体开始执行。</p></div></div>' +
    '<div class="add-task-row"><input id="taskInput" class="input" data-input="taskNew" placeholder="输入任务标题，按 Enter 添加…" autocomplete="off"><button class="btn primary" data-action="addTask">＋ 添加任务</button></div>' +
    '<div class="kanban">' + cols.map(([key, label]) => {
      const items = tasks.filter((t) => (t.status || 'todo') === key);
      return '<div class="kcol ' + key + '"><div class="kcol-head"><span class="kcol-dot"></span>' + label + '<span class="cnt">' + items.length + '</span></div>' +
        (items.length ? items.map((t) =>
          '<div class="task-card"><h4>' + esc(t.title) + '</h4>' + (t.note ? '<p>' + esc(t.note) + '</p>' : '') +
          '<div class="task-actions">' +
          (key !== 'todo' ? '<button class="btn sm" data-action="taskBack" data-id="' + esc(t.id) + '">← 上一步</button>' : '') +
          (key !== 'done' ? '<button class="btn sm" data-action="taskNext" data-id="' + esc(t.id) + '">下一步 →</button>' : '') +
          '<button class="btn sm soft" data-action="taskToAgent" data-id="' + esc(t.id) + '">✦ 交给 Agent</button>' +
          '<button class="btn sm danger" data-action="taskDelete" data-id="' + esc(t.id) + '">删除</button>' +
          '</div></div>'
        ).join('') : '<div class="empty small">暂无任务</div>') + '</div>';
    }).join('') + '</div></div>';
}

function addTaskFromInput() {
  const inp = $('#taskInput'); if (!inp) return;
  const title = inp.value.trim(); if (!title) return;
  state.tasks.unshift({ id: uid('t'), title: title, note: '', status: 'todo', createdAt: Date.now() });
  save(); renderSidebar(); renderView();
}

/* ============================== Prompts ============================== */
function viewPrompts() {
  const list = state.prompts || defaultPrompts();
  return '<div class="view-scroll">' +
    '<div class="section-head"><div><h2>提示词库</h2><p>常用提示词模板，一键填入对话输入框；也可以让智能体直接按模板执行。</p></div><button class="btn primary" data-action="newPrompt">＋ 新建提示词</button></div>' +
    '<div class="grid-auto">' + list.map((p) =>
      '<div class="prompt-card"><h3>' + esc(p.title) + '</h3><p>' + esc(p.prompt) + '</p>' +
      '<div class="row"><button class="btn sm primary" data-action="usePrompt" data-id="' + esc(p.id) + '">使用</button><span class="grow"></span><button class="btn sm danger" data-action="deletePrompt" data-id="' + esc(p.id) + '">删除</button></div></div>'
    ).join('') + '</div></div>';
}

function openPromptModal() {
  openModal('<div class="modal-head"><h2>新建提示词</h2><button class="icon-btn" data-action="closeModal">✕</button></div>' +
    '<div class="modal-body"><div class="field"><label>标题</label><input class="input" id="prTitle" placeholder="例如：发布前检查清单"></div>' +
    '<div class="field"><label>提示词内容</label><textarea class="input" id="prPrompt" rows="7" placeholder="写下完整指令…"></textarea></div></div>' +
    '<div class="modal-foot"><button class="btn" data-action="closeModal">取消</button><button class="btn primary" data-action="savePrompt">保存</button></div>');
}

/* ============================== Plugins / DSH sharing ============================== */
async function loadDshShare(forceRender) {
  if (!Bridge.available) {
    if (state.view === 'plugins' || state.view === 'native') renderView();
    return;
  }
  if (ui.dshShareLoading) return;
  ui.dshShareLoading = true;
  try {
    const info = await Bridge.call('dshShare', {});
    ui.dshShare = info || {};
    state.dshPlugins = (info && Array.isArray(info.plugins) ? info.plugins : []).map((p) => (typeof p === 'string' ? { name: p } : p));
    save();
    // 先把插件列表/共用中心渲染出来（不要等模型网关 20 秒同步超时），网关同步在后台继续
    if (state.view === 'plugins' || state.view === 'native' || state.view === 'models') renderView();
    try { await syncDshGateway({ silent: true }); } catch (e) { console.warn('syncDshGateway failed', e); }
  } catch (e) { console.warn('dshShare failed', e); }
  ui.dshShareLoading = false;
  if (state.view === 'plugins' || state.view === 'native' || state.view === 'models') renderView();
  else if (state.view === 'chat') {
    renderSidebar(); renderTopbar();
    const s = activeSession();
    if (!s || !(s.messages || []).length) renderView();
  }
}

/** 把 DSH 已装插件的模型网关接入融合工作台：真正的插件共用，而不是只读展示。 */
async function syncDshGateway(opts) {
  opts = opts || {};
  const gw = ui.dshShare && ui.dshShare.gateway;
  if (!gw || !gw.found || !gw.url || !gw.key) {
    if (!opts.silent) toast('未检测到 DSH 模型网关：请先切到一次原生 DSH 让插件完成加载，再回来同步', 'err');
    return false;
  }
  let models = [];
  let err = '';
  try {
    const res = await Bridge.call('http', { method: 'GET', url: gw.url.replace(/\/+$/, '') + '/models', headers: { Authorization: 'Bearer ' + gw.key, Accept: 'application/json' }, timeoutSec: 20 });
    if (res && res.status >= 200 && res.status < 300) {
      const data = JSON.parse(res.body || '{}');
      const arr = data.data || data.models || [];
      models = arr.map((x) => String(typeof x === 'string' ? x : (x.id || x.name || ''))).filter(Boolean);
    } else err = 'DSH 服务正在加载插件（HTTP ' + (res ? res.status : '?') + '）';
  } catch (e) { err = 'DSH 服务正在加载插件或暂不可用'; }
  const prev = state.providers['dsh-gateway'] || {};
  const finalModels = models.length ? Array.from(new Set(models)) : (prev.models || []);
  const allModels = Array.from(new Set([].concat(finalModels, prev.models || [])));
  if (!allModels.length) {
    // 服务刚启动时 DSH 插件还没加载完，网关会暂时 500/超时：不要写入空供应商，也不要切走当前模型，稍后自动重试
    ui.dshSyncError = err || 'DSH 服务尚未就绪';
    scheduleDshRetry();
    if (!opts.silent) { toast(ui.dshSyncError + '，已安排自动重试', 'err'); renderView(); }
    return false;
  }
  const base = PROVIDER_DEFS.find((d) => d.id === 'custom') || {};
  const p = Object.assign({}, base, {
    id: 'dsh-gateway', name: 'DSH 插件共用网关', kind: 'openai', baseUrl: gw.url, apiKey: gw.key,
    models: allModels, custom: false, shared: true, noKey: false, color: '#0284c7', short: 'DSH',
    desc: '自动共用 DSH 已装插件的模型：TokenBank / NVIDIA / 灵犀·Tabbit / XD Pool / 免费模型等',
    oauth: prev.oauth || {}
  });
  state.providers['dsh-gateway'] = p;
  const cur = activeProvider();
  if (!state.activeProvider || !cur || !providerConnected(cur) || !state.activeModel) {
    const pref = ['deepseek-account/deepseek-flash', 'nvidia-group/nvidia/nemotron-3.5-lightning-30b-a3b'];
    state.activeProvider = 'dsh-gateway';
    state.activeModel = pref.find((m) => allModels.indexOf(m) >= 0) || allModels[0] || '';
  }
  save();
  ui.dshSyncError = '';
  if (_dshRetryTimer) { try { clearTimeout(_dshRetryTimer); } catch (e) {} _dshRetryTimer = null; }
  if (!opts.silent) { toast('已同步 DSH 插件模型 ' + allModels.length + ' 个，可直接在对话里切换使用', 'ok'); renderAll(); }
  else if (opts.afterRetry) {
    if (state.view === 'plugins' || state.view === 'native' || state.view === 'models') renderView();
    else if (state.view === 'chat') { renderSidebar(); renderTopbar(); const s = activeSession(); if (!s || !(s.messages || []).length) renderView(); }
  }
  return true;
}
let _dshRetryTimer = null;
function scheduleDshRetry() {
  if (!Bridge.available || _dshRetryTimer) return;
  _dshRetryTimer = setTimeout(async () => {
    _dshRetryTimer = null;
    try {
      if (!ui.dshShare) { const info = await Bridge.call('dshShare', {}); ui.dshShare = info || {}; state.dshPlugins = (info.plugins || []).map((p) => (typeof p === 'string' ? { name: p } : p)); save(); }
      const ok = await syncDshGateway({ silent: true, afterRetry: true });
      if (!ok) { if (state.view === 'plugins') renderView(); scheduleDshRetry(); }
    } catch (e) { scheduleDshRetry(); }
  }, 12000);
}

function viewPlugins() {
  const dsh = (state.dshPlugins || []).map((p) => (typeof p === 'string' ? { name: p } : p));
  const gw = ui.dshShare && ui.dshShare.gateway;
  const gp = state.providers['dsh-gateway'];
  const gwCount = gp ? (gp.models || []).length : 0;
  const builtinCards = BUILTIN_MODULES.map((m) =>
    '<button class="plugin-card interactive" data-action="openBuiltin" data-target="' + esc(m.target) + '">' +
    '<div class="plugin-ico">' + esc(m.icon) + '</div>' +
    '<div class="grow"><h3>' + esc(m.name) + ' <span class="tag green">内置</span></h3><p>' + esc(m.desc) + '</p>' +
    '<div class="plugin-link">' + esc(m.actionLabel || '打开') + ' →</div></div></button>'
  ).join('');
  const hub = !Bridge.available ? '<div class="callout"><span>⇄</span><div>DSH 插件共用与原生插件中心需要 KK Go 桌面端。手机版可直接使用已经同步到本机的 DSH 共用模型。</div></div>' :
    '<div class="card dsh-hub"><div class="dsh-hub-head"><h3 class="card-title">DSH 插件共用中心 <span class="tag blue">真·共用</span></h3>' +
      '<div class="row wrap gap8">' +
      '<button class="btn sm" data-action="refreshDsh">↻ 刷新插件</button>' +
      '<button class="btn sm primary" data-action="syncDshGateway">⇄ 同步 DSH 全部模型</button>' +
      '<button class="btn sm primary" data-action="openNative">打开原生插件中心（全部插件可用）→</button>' +
      '</div></div>' +
      '<div class="dsh-stats mt12">' +
      '<div class="dsh-stat"><span class="dsh-stat-num">' + dsh.length + '</span><span>已装 DSH 插件</span></div>' +
      '<div class="dsh-stat"><span class="dsh-stat-num">' + (gw && gw.found ? (gwCount || '…') : '—') + '</span><span>' + (!gw || !gw.found ? '未检测到模型网关' : (gwCount ? '个模型已接入融合工作台' : '模型加载中（DSH 正在加载插件）')) + '</span></div>' +
      '<div class="dsh-stat"><span class="dsh-stat-num">' + (gw && gw.found ? '●' : '○') + '</span><span>' + (gw && gw.found ? ('本机网关 ' + esc(gw.url) + (gwCount ? '' : ' · 自动重试中')) : '请先切到一次原生 DSH 激活插件') + '</span></div>' +
      '</div>' +
      (ui.dshSyncError ? '<div class="callout mt12"><span>⚠</span><div>' + (gwCount ? ('模型列表刷新失败：' + esc(ui.dshSyncError) + '（已保留上次同步的模型）') : 'DSH 插件模型网关还没有就绪（DSH 插件启动需要一点时间），正在自动重试，无需手动操作；也可以点「同步 DSH 全部模型」立即重试。') + '</div></div>' : '') +
      '<div class="callout mt12"><span>⇄</span><div><b>这些插件不是摆设，已真正共用：</b>DSH 模型网关会把 TokenBank、NVIDIA、灵犀 / Tabbit、XD Pool、WorkBuddy、免费模型等插件提供的模型聚合成 OpenAI 兼容接口；点击「同步 DSH 全部模型」后，在「对话」右上角切换模型即可直接用它们干活。</div></div>' +
      '<div class="callout mt12"><span>🧩</span><div><b>插件自带界面（登录、查余额、插件市场、自动化任务等）：</b>点击「打开使用」会切到完整原生 DSH 界面（同一个 KK Go 窗口，顶部胶囊一键切回融合工作台），插件和原生模式下完全一致、可登录、可操作。</div></div>' +
      '</div>';
  const pluginRows = dsh.length ? dsh.map((p) => {
    const name = p.name || '';
    const isModel = !!p.modelPlugin;
    return '<div class="dsh-plugin-row"><div class="dsh-plugin-ico">' + (isModel ? '◈' : '🧩') + '</div><div class="grow" style="min-width:0">' +
      '<div class="dsh-plugin-name"><code>' + esc(name) + '</code>' + (p.version ? ' <span class="muted small">v' + esc(p.version) + '</span>' : '') + '</div>' +
      (p.description ? '<div class="dsh-plugin-desc">' + esc(p.description) + '</div>' : '') +
      '</div><div class="dsh-plugin-tags">' + (p.own ? '<span class="tag blue">KK 自研</span>' : '') + (isModel ? '<span class="tag green">模型已共用</span>' : '<span class="tag">原生插件</span>') +
      '<button class="btn sm soft" data-action="openNative">打开使用</button></div></div>';
  }).join('') : '<div class="empty">' + (Bridge.available ? '正在读取 DSH 插件列表…' : '桌面端可查看并使用 DSH 原生插件') + '</div>';
  return '<div class="view-scroll">' +
    hub +
    '<div class="section-head mt16"><div><h2>内置核心能力</h2><p>每张卡片都可以点击直接进入使用；它们直接写进 KK Go Fusion 本体，随安装包发布、不依赖 DSH 内核升级。</p></div><span class="tag green">' + BUILTIN_MODULES.length + ' 项内置 · 全部可用</span></div>' +
    '<div class="grid-auto builtins-grid">' + builtinCards + '</div>' +
    '<div class="card mt16"><h3 class="card-title">已安装的 DeepSeek Harness 插件（' + dsh.length + ' 个）</h3>' +
    '<p class="card-sub">下面展示的是当前 DSH 配置里真实安装的插件；带「模型已共用」的插件，其模型已进入融合工作台可选模型列表。点击「打开使用」进入原生 DSH 界面操作所有插件（登录 / 余额 / 插件市场 / 自动化任务等）。</p>' +
    '<div class="dsh-plugins mt12">' + pluginRows + '</div>' +
    '</div>' +
    '</div>';
}

function viewNative() {
  const share = ui.dshShare || {};
  const url = share.nativeUrl || '';
  const plugins = state.dshPlugins || [];
  if (!Bridge.available) return '<div class="view-scroll"><div class="empty"><b>原生插件中心仅在 KK Go 桌面端提供</b>手机版可直接使用已同步的 DSH 共用模型与所有内置功能。</div></div>';
  const frame = url
    ? '<iframe id="nativeFrame" class="native-frame" src="' + esc(url) + '" title="DSH 原生插件中心" allow="clipboard-read; clipboard-write"></iframe><div id="nativeLoading" class="native-loading">正在加载原生 DSH 插件界面…</div>'
    : '<div class="native-loading">正在获取 DSH 本地地址…</div>';
  return '<div class="native-wrap">' +
    '<div class="native-head"><div class="grow"><b>DSH 原生插件中心</b><span class="muted small"> · 已装 ' + plugins.length + ' 个插件，这里加载的就是完整原生 DSH 前端：TokenBank、灵犀 / Tabbit、XD Pool、NVIDIA 模型、插件市场、自动化任务等可直接登录与操作，和原生模式完全一致。</span></div>' +
    '<button class="btn sm soft" data-action="refreshNative">↻ 刷新内嵌页</button>' +
    '<button class="btn sm" data-action="backToPlugins">← 返回插件中心</button></div>' +
    frame + '</div>';
}

/* ============================== Settings view ============================== */
function viewSettings() {
  const s = state.settings;
  const seg = (action, attr, options, current) => '<div class="seg">' + options.map((o) => '<button class="' + (String(current) === String(o[0]) ? 'active' : '') + '" data-action="' + action + '" ' + attr + '="' + esc(o[0]) + '">' + esc(o[1]) + '</button>').join('') + '</div>';
  return '<div class="view-scroll"><div class="grid-2">' +
    '<div class="card"><h3 class="card-title">外观</h3>' +
    '<div class="set-row"><div class="set-copy"><b>主题模式</b><span>浅色 / 深色，自动跟随你的选择</span></div>' + seg('setTheme', 'data-value', [['light', '浅色'], ['dark', '深色']], state.theme) + '</div>' +
    '<div class="set-row"><div class="set-copy"><b>主题色</b><span>晴空蓝 / 星云紫 / 森绿</span></div><div class="swatches">' +
    [['blue', '#3482ff'], ['violet', '#7a5cff'], ['green', '#12a56b']].map((c) => '<button class="swatch' + (state.accent === c[0] ? ' active' : '') + '" style="background:' + c[1] + '" data-action="setAccent" data-value="' + c[0] + '" title="' + c[0] + '"></button>').join('') + '</div></div>' +
    '<div class="set-row"><div class="set-copy"><b>界面字号</b><span>小 / 标准 / 大</span></div>' + seg('setFontSize', 'data-value', [['sm', '小'], ['md', '标准'], ['lg', '大']], s.fontSize) + '</div>' +
    '</div>' +
    '<div class="card"><h3 class="card-title">智能体与工具安全</h3>' +
    '<div class="set-row"><div class="set-copy"><b>代理模式</b><span>开启后智能体可自动调用工作区、任务与 MCP 工具</span></div><button class="switch' + (s.agentMode ? ' on' : '') + '" data-action="toggleAgentMode" aria-label="代理模式"></button></div>' +
    '<div class="set-row wrap-mobile"><div class="set-copy"><b>工具审批策略</b><span>只读自动放行，写入 / 命令 / MCP 需确认</span></div>' + seg('setApproval', 'data-value', [['ask', '每次询问'], ['readonly', '读写分级'], ['full', '完全自动']], s.approval) + '</div>' +
    '<div class="set-row"><div class="set-copy"><b>最大工具调用轮数</b><span>单次回复中最多执行多少轮工具调用</span></div><select class="input" style="width:96px" data-change="maxSteps">' + [4, 6, 8, 12, 16, 24].map((n) => '<option value="' + n + '"' + (Number(s.maxSteps) === n ? ' selected' : '') + '>' + n + ' 轮</option>').join('') + '</select></div>' +
    '<div class="set-row"><div class="set-copy"><b>生成温度</b><span>更低更稳定，更高更有创意（' + esc(s.temperature) + '）</span></div><input type="range" min="0" max="1" step="0.1" value="' + esc(s.temperature) + '" data-change="temperature" style="width:130px"></div>' +
    '</div>' +
    '<div class="card"><h3 class="card-title">数据与隐私</h3>' +
    '<p class="card-sub">对话、任务、提示词、模型配置和 API Key 都保存在本机浏览器 localStorage；请求只发送给你配置的模型 / MCP 服务。</p>' +
    '<div class="row mt12"><button class="btn" data-action="exportData">⇩ 导出全部数据</button><button class="btn" data-action="importData">⇧ 导入数据</button><button class="btn danger" data-action="wipeData">清空本机数据</button></div>' +
    '<input type="file" id="importFile" accept="application/json" style="display:none" data-change="importFile">' +
    '</div>' +
    (Bridge.available ?
      '<div class="card"><h3 class="card-title">运行环境</h3>' +
      '<div class="set-row"><div class="set-copy"><b>本机桥接</b><span>' + (ui.bridgeInfo ? '已连接 · KK Go 桌面端 v' + esc(ui.bridgeInfo.version) + ' · 数据目录 ' + esc(shortPath(ui.bridgeInfo.dataDir || '', 28)) : '已连接（正在读取信息…）') + '</span></div><span class="tag green">桌面端</span></div>' +
      '<div class="set-row"><div class="set-copy"><b>工作区权限</b><span>' + (state.workspace ? esc(state.workspace) : '未授权文件夹（Agent 只能对话，不能访问本机文件）') + '</span></div><button class="btn sm" data-action="pickWorkspace">' + (state.workspace ? '更换' : '选择文件夹') + '</button></div>' +
      '<div class="set-row"><div class="set-copy"><b>桥接自检</b><span>测试本机文件 / 终端 / HTTP 桥接是否正常</span></div><button class="btn sm primary" data-action="testBridge">运行自检</button></div>' +
      '</div>' : '') +
    '<div class="card"><h3 class="card-title">界面与关于</h3>' +
    '<div class="set-row"><div class="set-copy"><b>KK Go Fusion 版本</b><span>v' + APP_VERSION + ' · 内置核心能力 ' + BUILTIN_MODULES.length + ' 项</span></div><span class="tag blue">v' + APP_VERSION + '</span></div>' +
    (Bridge.available ?
      '<div class="set-row"><div class="set-copy"><b>原生界面</b><span>一键切回 DeepSeek Harness 原生界面（当前是融合工作台）</span></div><button class="btn" data-action="backNative">↩ 切回原生 DSH</button></div>' :
      '<div class="callout"><span>⇩</span><div>手机使用：在浏览器菜单选择「添加到主屏幕」即可像 App 一样安装；PWA 需要 HTTPS 访问。</div></div>') +
    '<div class="set-row"><div class="set-copy"><b>快捷键</b><span>Ctrl+K 命令面板 · Enter 发送 · Shift+Enter 换行 · Ctrl+S 保存文件</span></div></div>' +
    '</div>' +
    '</div></div>';
}

function exportData() {
  try {
    const blob = new Blob([JSON.stringify(state, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a'); a.href = url; a.download = 'kkgo-fusion-backup-' + new Date().toISOString().slice(0, 10) + '.json';
    document.body.appendChild(a); a.click(); a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 2000);
    toast('已导出备份（包含 API Key，请妥善保管）', 'ok');
  } catch (e) { toast('导出失败：' + e.message, 'err'); }
}

/* ============================== Command palette ============================== */
function openCommand() {
  const cmds = [
    ['chat', '💬', '对话'], ['models', '◈', '模型与 API'], ['connectors', '⇄', 'MCP 与连接器'], ['agents', '✦', '智能体'],
    ['workspace', '⌘', '工作区与终端'], ['tasks', '✓', '任务看板'], ['prompts', '❝', '提示词库'], ['plugins', '▤', '内置与插件'], ['native', '🧩', '原生插件中心'], ['settings', '⚙', '设置']
  ];
  openModal('<div class="modal-head"><h2>命令面板</h2><button class="icon-btn" data-action="closeModal">✕</button></div>' +
    '<div class="modal-body"><div class="field"><input class="input" id="cmdSearch" data-input="cmdSearch" placeholder="搜索页面、对话或操作…" autofocus></div>' +
    '<div class="quick-model-list" id="cmdList">' + cmds.map((c) => '<button class="quick-model-item" data-action="cmdGo" data-view="' + c[0] + '"><span style="font-size:16px">' + c[1] + '</span><span class="qm-name">' + c[2] + '</span></button>').join('') +
    '<button class="quick-model-item" data-action="newChat"><span style="font-size:16px">＋</span><span class="qm-name">新建对话</span></button></div></div>');
}

/* ============================== Model picker ============================== */
function modelPickerItemHtml(p, m) {
  const active = state.activeProvider === p.id && state.activeModel === m;
  return '<button class="quick-model-item model-opt' + (active ? ' active' : '') + '" data-action="pickModel" data-provider="' + esc(p.id) + '" data-model="' + esc(m) + '" data-search="' + esc((m + ' ' + p.name).toLowerCase()) + '"><span class="provider-logo" style="width:26px;height:26px;font-size:10px;border-radius:8px;background:' + esc(p.color || '#3482ff') + '">' + esc(p.short || 'AI') + '</span><span style="min-width:0"><span class="qm-name">' + esc(m) + '</span><br><span class="qm-sub">' + esc(p.name) + (p.shared ? ' · DSH 共用' : '') + '</span></span></button>';
}
function openModelPicker() {
  const provs = Object.values(state.providers || {}).filter(providerConnected);
  let total = 0;
  let html = '<div class="modal-head"><h2>切换模型</h2><button class="icon-btn" data-action="closeModal">✕</button></div><div class="modal-body">';
  html += '<div class="field"><input class="input" id="modelSearchInput" data-input="modelSearch" placeholder="搜索模型 / 来源（如 nvidia、tokenbank）…" autocomplete="off"></div>';
  let idx = 0, itemsHtml = '';
  provs.forEach((p) => (p.models || []).forEach((m) => { total++; idx++; itemsHtml += modelPickerItemHtml(p, m).replace('model-opt', 'model-opt' + (idx <= 80 ? '' : ' extra-model')); }));
  html += '<div class="quick-model-list model-picker-list" id="modelPickerList" data-total="' + total + '">' + itemsHtml;
  if (!provs.length) html += '<div class="empty"><b>还没有已连接的模型</b>请先到「模型与 API」配置 API Key，或检查 DSH 模型网关是否已接入。</div>';
  html += '</div></div><div class="modal-foot"><span class="muted small grow" id="modelCountHint">' + (total > 80 ? ('共 ' + total + ' 个可用模型 · 显示前 80 个，输入关键词搜索全部') : ('共 ' + total + ' 个可用模型')) + '</span><button class="btn" data-action="nav" data-view="models">管理模型</button></div>';
  openModal(html);
}
function openPwaInfo() {
  const url = 'https://schvinkk.github.io/KK-GO-DSH-Desktop/';
  openModal('<div class="modal-head"><h2>安装手机版 KK Go（PWA）</h2><button class="icon-btn" data-action="closeModal">✕</button></div>' +
    '<div class="modal-body"><p class="small" style="line-height:1.8">手机版与桌面端共用同一套工作台，支持模型对话、智能体工具、任务看板、提示词与 MCP 远程连接；本地文件和终端工具仅在桌面端可用。</p>' +
    '<div class="field"><label>手机浏览器打开这个 HTTPS 地址</label><div class="copy-box">' + esc(url) + '</div></div>' +
    '<div class="callout mt12"><span>📱</span><div><b>iPhone：</b>Safari 打开 → 底部「分享」→「添加到主屏幕」→ 添加。<br><b>Android：</b>Chrome / Edge 打开 → 右上角菜单 →「安装应用 / 添加到主屏幕」。</div></div>' +
    '<div class="callout mt12"><span>⇄</span><div>想在手机上直接用 DSH 插件里的模型？先在桌面端「内置与插件 → DSH 插件共用中心」点同步；模型列表会随数据导出/导入或手动配置迁移。</div></div>' +
    '</div><div class="modal-foot"><button class="btn" data-action="copyPwaLink">复制链接</button><button class="btn" data-action="openPwaLink">在浏览器打开</button><button class="btn primary" data-action="closeModal">知道了</button></div>');
}
function openModelListModal(providerId) {
  const p = state.providers[providerId];
  if (!p) return;
  const models = p.models || [];
  let html = '<div class="modal-head"><h2>' + esc(p.name) + ' · 全部模型</h2><button class="icon-btn" data-action="closeModal">✕</button></div><div class="modal-body">' +
    '<div class="field"><input class="input" id="modelSearchInput" data-input="modelSearch" placeholder="搜索 ' + models.length + ' 个模型…" autocomplete="off"></div>' +
    '<div class="quick-model-list model-picker-list" id="modelPickerList">' +
    models.map((m) => modelPickerItemHtml(p, m)).join('') + '</div></div>' +
    '<div class="modal-foot"><span class="muted small grow">点击即可切换当前对话模型</span><button class="btn" data-action="closeModal">关闭</button></div>';
  openModal(html);
}

/* ============================== Global Event handling ============================== */
function closeSidebar() { const app = $('#app'); if (app) app.classList.remove('sb-open'); }

const CLICK_ACTIONS = {
  nav: (el) => { if (ui.modal) closeModal(); navigate(el.dataset.view); },
  openBuiltin: (el) => {
    const t = el.dataset.target;
    if (t === 'pwa') { openPwaInfo(); return; }
    closeSidebar();
    navigate(t);
  },
  openPluginsCenter: () => navigate('plugins'),
  openNative: async () => {
    // 桌面端直接切到原生 DSH 顶层界面：DSH 的登录态 Cookie 是 SameSite=Lax，跨站 iframe 里会被浏览器拦截
    // （实测 iframe 内显示 dsh web authentication required）。切顶层后全部插件登录 / 查余额 / 插件市场
    // / 自动化任务与原生模式完全一致；点顶部模式胶囊一键切回融合工作台。
    if (Bridge.available) {
      try { await Bridge.call('switchMode', { mode: 'native' }); return; }
      catch (e) { toast('打开原生 DSH 失败：' + ((e && e.message) || e), 'err'); }
    }
    state.view = 'native'; save(); renderAll();
  },
  backToPlugins: () => navigate('plugins'),
  refreshNative: () => { const fr = $('#nativeFrame'); const ld = $('#nativeLoading'); if (fr) { if (ld) { ld.style.display = 'flex'; ld.textContent = '正在刷新原生 DSH 插件界面…'; } fr.src = fr.src; } },
  refreshDsh: async () => { toast('正在刷新 DSH 插件列表…', 'info'); await loadDshShare(true); },
  syncDshGateway: async () => { await syncDshGateway({ silent: false }); },
  showModels: (el) => openModelListModal(el.dataset.id),
  openPwa: () => openPwaInfo(),
  copyPwaLink: async () => { try { await navigator.clipboard.writeText('https://schvinkk.github.io/KK-GO-DSH-Desktop/'); toast('已复制手机版地址', 'ok'); } catch (e) { toast('复制失败，请手动选择地址', 'err'); } },
  openPwaLink: async () => { const u = 'https://schvinkk.github.io/KK-GO-DSH-Desktop/'; if (Bridge.available) { try { await Bridge.call('openExternal', { url: u }); return; } catch (e) {} } try { window.open(u, '_blank', 'noopener'); } catch (e) {} },
  openSidebar: () => toggleSidebar(),
  toggleMoreNav: () => toggleMoreNav(),
  toggleSidebar: () => toggleSidebar(),
  closeSidebar: () => closeSidebar(),
  toggleTheme: () => { state.theme = state.theme === 'dark' ? 'light' : 'dark'; state.settings.theme = state.theme; save(); applyTheme(); renderAll(); },
  backNative: async () => { if (Bridge.available) { try { await Bridge.call('switchMode', { mode: 'native' }); } catch (e) { toast('切换失败：' + e.message, 'err'); } } else toast('仅在 KK Go 桌面端支持切回原生 DSH'); },
  installPwa: async () => {
    if (ui.installPrompt) { ui.installPrompt.prompt(); try { await ui.installPrompt.userChoice; } catch (e) {} ui.installPrompt = null; renderSidebar(); return; }
    const isIOS = /iphone|ipad|ipod/i.test(navigator.userAgent);
    if (isIOS) openModal('<div class="modal-head"><h2>安装到 iPhone / iPad</h2><button class="icon-btn" data-action="closeModal">✕</button></div><div class="modal-body"><p class="small" style="line-height:1.8">1. 在 Safari 底部点「分享」按钮<br>2. 选择「添加到主屏幕」<br>3. 点右上角「添加」，即可像 App 一样全屏离线启动。</p></div><div class="modal-foot"><button class="btn primary" data-action="closeModal">知道了</button></div>');
    else toast('请使用浏览器菜单里的「安装应用 / 添加到主屏幕」');
  },
  pickWorkspace: () => pickWorkspace(),
  openModelPicker: () => openModelPicker(),
  openCommand: () => openCommand(),
  closeModal: () => closeModal(),
  newChat: () => { closeModal(); newChat(false); },
  openSession: (el) => { const s = state.sessions.find((x) => x.id === el.dataset.id); if (s && !ui.running) { state.activeSessionId = s.id; state.view = 'chat'; save(); closeSidebar(); renderAll(); } },
  deleteSession: (el, e) => { e.stopPropagation(); if (ui.running && state.activeSessionId === el.dataset.id) { toast('请先停止当前对话', 'err'); return; } state.sessions = state.sessions.filter((s) => s.id !== el.dataset.id); if (state.activeSessionId === el.dataset.id) state.activeSessionId = state.sessions.length ? state.sessions[0].id : null; save(); renderAll(); },
  heroPrompt: (el) => { ui.draft = el.dataset.prompt || ''; if (!activeSession() || (activeSession().messages || []).length) newChat(true); state.view = 'chat'; renderAll(); setTimeout(() => { const ta = $('#chatInput'); if (ta) { autoGrow(ta); ta.focus(); } }, 50); },
  sendChat: () => sendChat(),
  stopChat: () => stopChat(),
  toggleAgentMode: () => { state.settings.agentMode = !state.settings.agentMode; save(); renderAll(); },
  copyCode: async (el) => {
    try { const pre = el.closest('.code-head').nextElementSibling; const txt = pre ? pre.innerText : ''; await navigator.clipboard.writeText(txt); el.textContent = '已复制'; setTimeout(() => { try { el.textContent = '复制'; } catch (e) {} }, 1200); } catch (e) { toast('复制失败', 'err'); }
  },
  pickModel: (el) => { state.activeProvider = el.dataset.provider; state.activeModel = el.dataset.model; save(); closeModal(); renderAll(); toast('已切换模型：' + state.activeModel, 'ok'); },
  newProvider: () => openProviderModal(null, true),
  editProvider: (el) => openProviderModal(el.dataset.id, false),
  testProvider: (el) => testProvider(el.dataset.id),
  saveProvider: () => saveProviderFromModal(),
  fetchModels: async () => {
    const status = $('#pfStatus'); const temp = providerFormTemp();
    if (status) status.textContent = '正在获取模型列表…';
    try { const models = await fetchProviderModels(temp); const ta = $('#pfModels'); if (ta) ta.value = models.join('\n'); if (status) status.textContent = '获取到 ' + models.length + ' 个模型'; toast('获取到 ' + models.length + ' 个模型', 'ok'); }
    catch (e) { if (status) status.textContent = '获取失败：' + (e.message || e); }
  },
  testProviderFromModal: async () => {
    const status = $('#pfStatus'); const temp = providerFormTemp();
    if (status) status.textContent = '正在测试连接…';
    try { const models = await fetchProviderModels(temp); if (status) status.textContent = '连接成功' + (models.length ? '，可用 ' + models.length + ' 个模型' : ''); }
    catch (e) { if (status) status.textContent = '测试失败：' + (e.message || e); }
  },
  providerOAuth: () => providerOAuthFlow(),
  mcpTab: (el) => { ui.mcpTab = el.dataset.tab; renderView(); },
  newMcp: () => openMcpModal(null, null),
  editMcp: (el) => openMcpModal(el.dataset.id, null),
  useMcpPreset: (el) => { ui.mcpTab = 'servers'; openMcpModal(null, el.dataset.preset); },
  saveMcp: () => saveMcpFromModal(),
  mcpConnect: (el) => connectMcp(el.dataset.id),
  mcpDisconnect: (el) => { const s = state.mcpServers.find((x) => x.id === el.dataset.id); if (s) { s.connected = false; save(); renderAll(); toast('已断开 ' + s.name); } },
  mcpOAuth: (el) => mcpOAuth(el.dataset.id),
  deleteMcp: (el) => { const s = state.mcpServers.find((x) => x.id === el.dataset.id); if (s && confirm('删除 MCP 服务器「' + s.name + '」？')) { state.mcpServers = state.mcpServers.filter((x) => x.id !== el.dataset.id); save(); renderAll(); } },
  setAgent: (el) => { state.activeAgent = el.dataset.id; save(); renderAll(); toast('当前智能体：' + activeAgent().name, 'ok'); },
  saveAgent: (el) => {
    const ta = document.querySelector('[data-input="agentPrompt"][data-id="' + el.dataset.id + '"]');
    const a = state.agents.find((x) => x.id === el.dataset.id);
    if (ta && a) { a.prompt = ta.value; save(); toast('已保存提示词', 'ok'); }
  },
  resetAgents: () => { if (confirm('恢复 6 个智能体的默认提示词？')) { state.agents = defaultAgents(); save(); renderView(); toast('已恢复默认', 'ok'); } },
  wsRefresh: () => refreshWorkspace(),
  wsTab: (el) => { ui.ws.tab = el.dataset.tab; renderView(); },
  wsEntry: (el) => { const p = el.dataset.path; if (el.dataset.dir === '1') { if (ui.ws.expanded.indexOf(p) >= 0) { ui.ws.expanded = ui.ws.expanded.filter((x) => x !== p); renderView(); } else { if (!ui.ws.listing[p]) wsLoadDir(p); else { ui.ws.expanded.push(p); renderView(); } } } else wsOpenFile(p); },
  wsSave: () => wsSaveFile(),
  termRun: () => wsRunShell(),
  addTask: () => addTaskFromInput(),
  taskNext: (el) => { const t = state.tasks.find((x) => x.id === el.dataset.id); if (t) { t.status = t.status === 'todo' ? 'doing' : 'done'; save(); renderSidebar(); renderView(); } },
  taskBack: (el) => { const t = state.tasks.find((x) => x.id === el.dataset.id); if (t) { t.status = t.status === 'done' ? 'doing' : 'todo'; save(); renderSidebar(); renderView(); } },
  taskDelete: (el) => { state.tasks = state.tasks.filter((x) => x.id !== el.dataset.id); save(); renderSidebar(); renderView(); },
  taskToAgent: (el) => {
    const t = state.tasks.find((x) => x.id === el.dataset.id); if (!t) return;
    if (ui.running) { toast('当前有对话正在执行', 'err'); return; }
    const s = newChat(true);
    ui.draft = '请帮我完成这个任务：' + t.title + (t.note ? '\n补充说明：' + t.note : '');
    state.view = 'chat'; save(); renderAll();
    setTimeout(() => sendChat(), 60);
  },
  newPrompt: () => openPromptModal(),
  savePrompt: () => { const title = $('#prTitle').value.trim(), prompt = $('#prPrompt').value.trim(); if (!title || !prompt) { toast('请填写标题和提示词内容', 'err'); return; } state.prompts.unshift({ id: uid('p'), title: title, prompt: prompt }); save(); closeModal(); renderView(); toast('已保存提示词', 'ok'); },
  deletePrompt: (el) => { if (confirm('删除这个提示词？')) { state.prompts = state.prompts.filter((p) => p.id !== el.dataset.id); save(); renderView(); } },
  usePrompt: (el) => { const p = state.prompts.find((x) => x.id === el.dataset.id); if (!p) return; ui.draft = p.prompt; if (!activeSession() || (activeSession().messages || []).length) newChat(true); state.view = 'chat'; renderAll(); setTimeout(() => { const ta = $('#chatInput'); if (ta) { autoGrow(ta); ta.focus(); ta.setSelectionRange(ta.value.length, ta.value.length); } }, 50); },
  setTheme: (el) => { state.theme = el.dataset.value; state.settings.theme = state.theme; save(); renderAll(); },
  setAccent: (el) => { state.accent = el.dataset.value; state.settings.accent = state.accent; save(); renderAll(); },
  setFontSize: (el) => { state.settings.fontSize = el.dataset.value; save(); renderAll(); },
  setApproval: (el) => { state.settings.approval = el.dataset.value; save(); renderView(); toast('审批策略已更新', 'ok'); },
  exportData: () => exportData(),
  importData: () => { const f = $('#importFile'); if (f) f.click(); },
  wipeData: async () => {
    if (!confirm('确定清空本机所有 KK Fusion 数据？包括 API Key、对话、任务、MCP 配置与工作区授权，此操作不可恢复。')) return;
    try { if (Bridge.available) await Bridge.call('setWorkspace', { path: '' }); } catch (e) {}
    localStorage.removeItem(STORAGE_KEY);
    location.reload();
  },
  cmdGo: (el) => { closeModal(); navigate(el.dataset.view); },
  testBridge: async () => {
    if (!Bridge.available) { toast('当前不是桌面端，无需桥接自检'); return; }
    try {
      const info = await Bridge.call('info', {}); ui.bridgeInfo = info;
      let extra = '';
      if (state.workspace) {
        const r = await Bridge.call('listDir', { path: '' });
        if (r.ok === false) throw new Error(r.error || '工作区读取失败');
        extra = ' · 文件桥接正常（' + (r.entries || []).length + ' 项）';
      }
      let httpInfo = ' · HTTP 桥接未测';
      try { const hr = await Bridge.call('http', { method: 'GET', url: 'https://api.github.com/zen', timeoutSec: 15 }); httpInfo = ' · HTTP 桥接正常 (' + hr.status + ')'; }
      catch (he) { httpInfo = ' · 外网 HTTP 检测未通过（不影响本机功能）'; }
      toast('本机桥接正常 · KK Go v' + info.version + extra + httpInfo, 'ok');
      renderView();
    } catch (e) { toast('桥接自检失败：' + (e.message || e), 'err'); }
  },
  approval: (el) => {
    const v = el.dataset.value;
    const s = activeSession();
    const lastStep = s && s.messages && s.messages.length ? (s.messages[s.messages.length - 1].toolLog || []).slice(-1)[0] : null;
    if (v === 'session' && s && lastStep) { s.autoApproveTools = s.autoApproveTools || []; if (s.autoApproveTools.indexOf(lastStep.name) < 0) s.autoApproveTools.push(lastStep.name); }
    const resolve = ui.approvalResolve; ui.approvalResolve = null; closeModal(true);
    if (resolve) resolve(v !== 'deny');
  }
};

document.addEventListener('click', (e) => {
  const el = e.target.closest('[data-action]');
  if (!el) {
    // 点击模态遮罩关闭
    if (e.target.id === 'modalRoot') closeModal();
    return;
  }
  const act = el.dataset.action;
  const fn = CLICK_ACTIONS[act];
  if (fn) { try { fn(el, e); } catch (err) { console.error(err); toast('操作失败：' + (err.message || err), 'err'); } }
});

document.addEventListener('input', (e) => {
  const t = e.target;
  if (!t || !t.dataset) return;
  if (t.dataset.input === 'chat') { ui.draft = t.value; autoGrow(t); }
  else if (t.dataset.input === 'editor') { ui.ws.content = t.value; if (!ui.ws.dirty) { ui.ws.dirty = true; const head = t.closest('.ws-body').querySelector('.ws-panel-head'); if (head && !head.querySelector('.tag')) { const sp = document.createElement('span'); sp.className = 'tag amber'; sp.textContent = '未保存'; head.insertBefore(sp, head.querySelector('.grow')); } } }
  else if (t.dataset.input === 'cmdSearch') {
    const q = t.value.trim().toLowerCase();
    $$('#cmdList .quick-model-item').forEach((b) => { b.style.display = !q || b.innerText.toLowerCase().indexOf(q) >= 0 ? '' : 'none'; });
  }
  else if (t.dataset.input === 'modelSearch') {
    const q = t.value.trim().toLowerCase();
    const list = $('#modelPickerList');
    const total = list ? (parseInt(list.dataset.total || '0', 10) || 0) : 0;
    if (list) list.classList.toggle('searching', !!q);
    let shown = 0;
    $$('#modelPickerList .model-opt').forEach((b) => { const ok = !q || (b.dataset.search || '').indexOf(q) >= 0 || b.innerText.toLowerCase().indexOf(q) >= 0; b.style.display = ok ? '' : 'none'; if (ok) shown++; });
    const hint = $('#modelCountHint');
    if (hint) hint.textContent = q ? ('匹配 ' + shown + ' 个模型') : (total > 80 ? ('共 ' + total + ' 个可用模型 · 显示前 80 个，输入关键词搜索全部') : ('共 ' + total + ' 个可用模型'));
  }
});

document.addEventListener('change', async (e) => {
  const t = e.target;
  if (!t || !t.dataset) return;
  if (t.dataset.change === 'maxSteps') { state.settings.maxSteps = Number(t.value) || 8; save(); }
  else if (t.dataset.change === 'temperature') { state.settings.temperature = Number(t.value); save(); const copy = t.closest('.set-row').querySelector('.set-copy span'); if (copy) copy.textContent = '更低更稳定，更高更有创意（' + state.settings.temperature + '）'; }
  else if (t.dataset.change === 'importFile') {
    const file = t.files && t.files[0]; if (!file) return;
    try {
      const text = await file.text(); const obj = JSON.parse(text);
      if (!obj || typeof obj !== 'object' || !obj.providers) throw new Error('不是有效的 KK Fusion 备份文件');
      if (!confirm('导入会覆盖当前本机数据（包括 API Key 与对话），继续吗？')) return;
      localStorage.setItem(STORAGE_KEY, JSON.stringify(obj)); location.reload();
    } catch (err) { toast('导入失败：' + (err.message || err), 'err'); }
  }
});

document.addEventListener('keydown', (e) => {
  const t = e.target;
  if (t && t.id === 'chatInput') {
    if (e.key === 'Enter' && !e.shiftKey && !e.isComposing && state.settings.enterToSend && !matchMedia('(pointer: coarse)').matches) { e.preventDefault(); sendChat(); }
    return;
  }
  if (t && t.id === 'taskInput' && e.key === 'Enter' && !e.isComposing) { e.preventDefault(); addTaskFromInput(); return; }
  if (t && t.id === 'termInput' && e.key === 'Enter') { e.preventDefault(); wsRunShell(); return; }
  if (t && t.id === 'codeEditor' && (e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') { e.preventDefault(); wsSaveFile(); return; }
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); openCommand(); return; }
  if (e.key === 'Escape') { const mr = $('#modalRoot'); if (mr && !mr.hidden) closeModal(); else closeSidebar(); }
});

/* ============================== PWA installation ============================== */
window.addEventListener('beforeinstallprompt', (e) => { e.preventDefault(); ui.installPrompt = e; renderSidebar(); });
window.addEventListener('appinstalled', () => { ui.installPrompt = null; renderSidebar(); toast('KK Go 已安装到本机', 'ok'); });

/* ============================== Boot ============================== */
async function boot() {
  Bridge.init();
  applyTheme();
  // 旧版可能把 state.view 持久化成了 native（桌面端内嵌 iframe 页）；桌面端 native 页面已改为直切原生模式，启动时回到对话
  if (state.view === 'native' && Bridge.available) { state.view = 'chat'; save(); }
  renderAll();
  if (Bridge.available) {
    try {
      const info = await Bridge.call('info', {});
      ui.bridgeInfo = info;
      if (info && info.workspace) state.workspace = info.workspace;
      else if (info && state.workspace) {
        try { const r = await Bridge.call('setWorkspace', { path: state.workspace }); if (!r || !r.path) state.workspace = ''; }
        catch (e) { state.workspace = ''; ui.ws.error = '之前授权的工作区不可用，请重新选择文件夹'; }
      }
      if (state.workspace && !ui.ws.listing[''] && state.view === 'workspace') { /* 由 refreshWorkspace 读取 */ }
      save();
      renderSidebar();
      if (state.view === 'chat') renderView();
      if (state.view === 'workspace') refreshWorkspace();
      renderView();
    } catch (e) { console.warn('bridge info failed', e); }
    await loadDshShare();
  }
  // URL 快捷方式（PWA shortcuts）
  try {
    const act = new URLSearchParams(location.search).get('action');
    if (act === 'native' && Bridge.available) { actions.openNative(); }
    else if (act && VIEW_META[act]) { state.view = act; renderAll(); if (act === 'workspace') refreshWorkspace(); if (act === 'plugins' || act === 'native') loadDshShare(true); }
  } catch (e) {}
  // Service Worker：桌面虚拟主机跳过注册（避免开发缓存），GitHub Pages/HTTPS 正常注册
  if ('serviceWorker' in navigator && location.protocol === 'https:' && location.hostname !== 'kkgo.fusion') {
    try { await navigator.serviceWorker.register('./sw.js', { scope: './' }); } catch (e) { console.warn('SW register failed', e); }
  }
  ui.booted = true;
}

window.__kkgoOpenSettings = function () { if (ui.modal) closeModal(); navigate('settings'); return 'ok'; };
window.__kkgoFusion = { version: APP_VERSION, getState: () => state, navigate: navigate };

if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot);
else boot();