// KK Go 品牌插件 —— 浏览器半边（Aurora 极光版）。
//
// 职责：
//   1) 接管侧边栏品牌插槽（sidebar.brand.mark / sidebar.brand.name），
//      用用户自己的二次元立绘图标 + "KK Go · AURORA" 字标替换上游 deepseek HARNESS；
//   2) 注入一套全新的「KK Go Aurora」主题变量（浅色 = 晨光紫青 / 深色 = 深空极光），
//      覆盖 --dsw-* 设计令牌，让整个 Web 界面从里到外换肤，同时保持所有
//      插件与官方组件的可读性（设计令牌是上游官方提供的换肤入口，最稳）。
//
// 注意：factory 内部必须自己声明 module/exports（CommonJS 包装），否则
// `exports.apply = ...` 会抛 "exports is not defined"。
window.__ModuleLoader__.load({
  id: `@deepseek-ai/dsh-client-ui-brand-kkgo`,
  factory: require => {
    var module = { exports: {} };
    var exports = module.exports;
    Object.defineProperty(exports, Symbol.toStringTag, { value: `Module` });

    const react = require(`react`);

    // 图标（icon/web/icon-64.png 的 base64），由 scripts/make-icon.py 生成后写入。
    const KKGO_ICON = `data:image/png;base64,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`;

    const STYLE_ID = `kkgo-aurora-theme`;

    const AURORA_CSS = `
/* ============================================================
   KK Go Aurora 极光主题 v3.2.0
   —— 浅色：晨光（葡紫 / 极光青）
   —— 深色：深空极光（#0A0F22 午夜蓝 + #6366F1 靛紫 + #22D3EE 冰青）
   ============================================================ */
body, body[data-ds-dark-theme] {
  --kkgo-a1: #6366F1;
  --kkgo-a2: #8B5CF6;
  --kkgo-a3: #22D3EE;
  --dsw-alias-brand-primary: #4F46E5 !important;
  --dsw-alias-brand-primary-invert: #EEF1FF !important;
  --dsw-alias-brand-text: #312E81 !important;
  --dsw-alias-brand-primary-new-colorprimary-new-color: #6366F1 !important;
  --dsw-alias-button-primary-fill: #4F46E5 !important;
  --dsw-alias-button-primary-hover: #4338CA !important;
  --dsw-alias-button-primary-dimmed: rgba(79, 70, 229, .35) !important;
  --dsw-alias-button-contrast-fill: #4F46E5 !important;
  --dsw-alias-label-primary-foreground: #FFFFFF !important;
  --dsw-alias-button-info-fill: #0EA5E9 !important;
  --dsw-alias-button-info-hover: #0284C7 !important;
  --dsw-alias-link: #4F46E5 !important;
  --dsw-alias-state-business-primary: #6366F1 !important;
  --dsw-alias-state-done-primary: #8B5CF6 !important;
  --dsw-alias-toast-bg: #1E1B4B !important;
  --dsw-alias-toast-label: #FFFFFF !important;
  --dsw-alias-toast-action: #C7D2FE !important;
  --dsw-alias-tooltip-bg: #1E1B4B !important;
  --dsw-alias-tooltip-label: #FFFFFF !important;
  --dsw-alias-tooltip-key-bg: rgba(255,255,255,.16) !important;
  --dsw-alias-scrollbar-bg-l1: rgba(99,102,241,.32) !important;
  --dsw-alias-scrollbar-hover-l1: rgba(99,102,241,.62) !important;
  --dsw-alias-scrollbar-bg-l2: rgba(99,102,241,.22) !important;
  --dsw-alias-scrollbar-hover-l2: rgba(99,102,241,.52) !important;
  --dsw-alias-markdown-inline-code: rgba(99,102,241,.10) !important;
  --dsw-alias-markdown-tag: rgba(34,211,238,.12) !important;
  --dsw-alias-border-selected: #6366F1 !important;
  --dsw-alias-label-deep-diving: #4F46E5 !important;
  --dsw-alias-label-deep-diving-shimmer: #7C3AED !important;
  --dsw-alias-chart-tools: #8B5CF6 !important;
  --dsw-alias-chart-messages: #6366F1 !important;
  --dsw-alias-turn-trigger-bg: rgba(99,102,241,.08) !important;
  --dsw-alias-turn-trigger-bg-hover: rgba(99,102,241,.16) !important;
  --dsw-alias-bg-multi-select: rgba(99,102,241,.10) !important;
  --dsw-alias-bg-skeleton: rgba(99,102,241,.08) !important;

  /* 浅色：晨光 */
  --dsw-alias-bg-base: #F3F5FF !important;
  --dsw-alias-bg-layer-1: #FFFFFF !important;
  --dsw-alias-bg-layer-2: #FFFFFF !important;
  --dsw-alias-bg-layer-3: #F7F8FF !important;
  --dsw-alias-bg-module-platform: #ECEFFF !important;
  --dsw-alias-bg-overlay: #E7EBFF !important;
  --dsw-alias-bg-mask-drop: rgba(243,245,255,.82) !important;
  --dsw-alias-border-l1: rgba(99,102,241,.08) !important;
  --dsw-alias-border-l2: rgba(99,102,241,.14) !important;
  --dsw-alias-border-l2-darkmode-thin: rgba(99,102,241,.10) !important;
  --dsw-alias-border-l3: rgba(99,102,241,.20) !important;
  --dsw-alias-border-l4: rgba(99,102,241,.28) !important;
  --dsw-alias-border-inverted: rgba(99,102,241,.08) !important;
  --dsw-alias-border-inverted2: rgba(99,102,241,.12) !important;
  --dsw-alias-card-fill: #FFFFFF !important;
  --dsw-alias-card-fill-hover: #F3F5FF !important;
  --dsw-alias-card-tile-fill: rgba(99,102,241,.04) !important;
  --dsw-alias-interactive-bg-hover: rgba(99,102,241,.07) !important;
  --dsw-alias-interactive-bg-active: rgba(99,102,241,.12) !important;
  --dsw-alias-interactive-bg-hover-accent: rgba(99,102,241,.16) !important;
  --dsw-alias-interactive-bg-hover-solid: #EDF0FF !important;
  --dsw-alias-button-floating-fill: #FFFFFF !important;
  --dsw-alias-button-floating-hover: #EEF1FF !important;
  --dsw-alias-button-elevated-fill: #FFFFFF !important;
  --dsw-alias-button-ghost-active-fill: #E6E9FF !important;
  --dsw-alias-button-ghost-active-hover: #DDE2FF !important;
  --dsw-alias-button-ghost-active-border: #6366F1 !important;
  --dsw-alias-button-tool-bar-fill: rgba(79,70,229,.72) !important;
  --dsw-alias-button-tool-bar-fill-invisible: rgba(79,70,229,.35) !important;
  --dsw-alias-button-tool-bar-hover: rgba(79,70,229,.90) !important;
  --dsw-specific-sidebar-fill: #EAEDFF !important;
  --dsw-specific-sidebar-tint: #E2E7FF !important;
  --dsw-specific-sidebar-glass-fill: rgba(255,255,255,.62) !important;
  --dsw-specific-sidebar-glass-hover: rgba(255,255,255,.88) !important;
  --dsw-specific-sidebar-glass-collapsed-fill: rgba(255,255,255,.52) !important;
  --dsw-specific-sidebar-glass-collapsed-hover: rgba(255,255,255,.82) !important;
  --dsw-specific-sidebar-nav-item-active: rgba(79,70,229,.13) !important;
  --dsw-specific-sidebar-nav-item-active-accent: rgba(99,102,241,.08) !important;
  --dsw-specific-input-major: #FFFFFF !important;
  --dsw-specific-login-input: #FFFFFF !important;
  --dsw-specific-bubble: #EEF1FF !important;
  --dsw-specific-tip: #EEF1FF !important;
  --dsw-specific-selector: #F1F3FF !important;
  --dsw-menu-surface-fill: rgba(255,255,255,.92) !important;
  --dsw-specific-menu: rgba(255,255,255,.94) !important;
  --dsw-alias-menu-group-header-fill: rgba(255,255,255,.97) !important;
  --dsw-alias-hovercard-bg: #1E1B4B !important;
  --dsw-alias-hovercard-label-primary: #FFFFFF !important;
  --dsw-alias-hovercard-label-secondary: #C7D2FE !important;
  --dsw-alias-hovercard-label-tertiary: #A5B4FC !important;
}

/* 深色：深空极光 */
body[data-ds-dark-theme] {
  --dsw-static-neutral-bluish-00: #FFFFFF;
  --dsw-static-neutral-bluish-50: #F4F7FF;
  --dsw-static-neutral-bluish-55: #EEF2FF;
  --dsw-static-neutral-bluish-60: #EDF1FF;
  --dsw-static-neutral-bluish-75: #E3E9FF;
  --dsw-static-neutral-bluish-90: #DCE4FF;
  --dsw-static-neutral-bluish-100: #E4EAFF;
  --dsw-static-neutral-bluish-150: #D8E0FF;
  --dsw-static-neutral-bluish-200: #D2DBFA;
  --dsw-static-neutral-bluish-300: #B6C2EA;
  --dsw-static-neutral-bluish-310: #A9B6E3;
  --dsw-static-neutral-bluish-400: #8E9DD0;
  --dsw-static-neutral-bluish-500: #7182B8;
  --dsw-static-neutral-bluish-600: #52639A;
  --dsw-static-neutral-bluish-700: #3A4A7E;
  --dsw-static-neutral-bluish-750: #2A3867;
  --dsw-static-neutral-bluish-800: #202C55;
  --dsw-static-neutral-bluish-850: #182242;
  --dsw-static-neutral-bluish-875: #141C39;
  --dsw-static-neutral-bluish-900: #0F1630;
  --dsw-static-neutral-bluish-950: #0A0F22;
  --dsw-static-neutral-bluish-1000: #070A18;
  --dsw-static-neutral-00: #FFFFFF;
  --dsw-static-neutral-50: #F3F5FF;
  --dsw-static-neutral-100: #E8ECFF;
  --dsw-static-neutral-150: #DDE3FA;
  --dsw-static-neutral-200: #CFD7F2;
  --dsw-static-neutral-250: #BFC8E6;
  --dsw-static-neutral-300: #B0BADB;
  --dsw-static-neutral-400: #8C98C0;
  --dsw-static-neutral-500: #6F7BA6;
  --dsw-static-neutral-550: #5C6892;
  --dsw-static-neutral-600: #4A5680;
  --dsw-static-neutral-700: #36416A;
  --dsw-static-neutral-800: #252E52;
  --dsw-static-neutral-850: #1B2444;
  --dsw-static-neutral-900: #111831;
  --dsw-static-neutral-1000: #070A18;
  --dsw-static-deepseek-50: #EEF1FF;
  --dsw-static-deepseek-100: #E0E5FF;
  --dsw-static-deepseek-200: #C9D1FF;
  --dsw-static-deepseek-300: #AEB9FF;
  --dsw-static-deepseek-400: #98A5FF;
  --dsw-static-deepseek-450: #7C8BFF;
  --dsw-static-deepseek-500: #6366F1;
  --dsw-static-deepseek-600: #4F46E5;
  --dsw-static-blue-300: #BAE6FD;
  --dsw-static-blue-400: #7DD3FC;
  --dsw-static-blue-450: #38BDF8;
  --dsw-static-blue-500: #22D3EE;
  --dsw-static-violet-400: #A78BFA;
  --dsw-static-violet-600: #7C3AED;

  --dsw-alias-bg-base: #0A0F22 !important;
  --dsw-alias-bg-layer-1: #111936 !important;
  --dsw-alias-bg-layer-2: #162044 !important;
  --dsw-alias-bg-layer-3: #1C2952 !important;
  --dsw-alias-bg-module-platform: #141D3D !important;
  --dsw-alias-bg-overlay: #2A3A6B !important;
  --dsw-alias-bg-mask-drop: rgba(12,18,40,.72) !important;
  --dsw-alias-border-l1: rgba(148,170,255,.08) !important;
  --dsw-alias-border-l2: rgba(148,170,255,.14) !important;
  --dsw-alias-border-l2-darkmode-thin: rgba(148,170,255,.08) !important;
  --dsw-alias-border-l3: rgba(148,170,255,.22) !important;
  --dsw-alias-border-l4: rgba(148,170,255,.30) !important;
  --dsw-alias-border-inverted: rgba(148,170,255,.10) !important;
  --dsw-alias-border-inverted2: rgba(148,170,255,.14) !important;
  --dsw-alias-border-selected: #7C8BFF !important;
  --dsw-alias-brand-primary: #EEF2FF !important;
  --dsw-alias-brand-primary-invert: #EEF2FF !important;
  --dsw-alias-brand-text: #EEF2FF !important;
  --dsw-alias-brand-primary-new-colorprimary-new-color: #8B9BFF !important;
  --dsw-alias-button-primary-fill: #6366F1 !important;
  --dsw-alias-button-primary-hover: #818CF8 !important;
  --dsw-alias-button-primary-dimmed: rgba(99,102,241,.35) !important;
  --dsw-alias-label-primary-foreground: #FFFFFF !important;
  --dsw-alias-button-contrast-fill: #6366F1 !important;
  --dsw-alias-button-info-fill: #22D3EE !important;
  --dsw-alias-button-info-hover: #38BDF8 !important;
  --dsw-alias-button-floating-fill: #182242 !important;
  --dsw-alias-button-floating-hover: #202C55 !important;
  --dsw-alias-button-elevated-fill: #253160 !important;
  --dsw-alias-button-ghost-active-fill: #253160 !important;
  --dsw-alias-button-ghost-active-hover: #2E3D72 !important;
  --dsw-alias-button-ghost-active-border: #6366F1 !important;
  --dsw-alias-button-tool-bar-fill: rgba(99,102,241,.55) !important;
  --dsw-alias-button-tool-bar-fill-invisible: rgba(99,102,241,.28) !important;
  --dsw-alias-button-tool-bar-hover: rgba(99,102,241,.78) !important;
  --dsw-alias-card-fill: #141D3D !important;
  --dsw-alias-card-fill-hover: #1A2650 !important;
  --dsw-alias-card-tile-fill: rgba(124,140,255,.08) !important;
  --dsw-alias-interactive-bg-hover: rgba(124,140,255,.09) !important;
  --dsw-alias-interactive-bg-active: rgba(124,140,255,.16) !important;
  --dsw-alias-interactive-bg-hover-accent: rgba(124,140,255,.24) !important;
  --dsw-alias-interactive-bg-hover-solid: #1C2952 !important;
  --dsw-alias-link: #7DD3FC !important;
  --dsw-alias-state-business-primary: #98A5FF !important;
  --dsw-alias-markdown-inline-code: rgba(124,140,255,.16) !important;
  --dsw-alias-markdown-tag: rgba(34,211,238,.14) !important;
  --dsw-alias-markdown-code-block: #0C1330 !important;
  --dsw-alias-markdown-code-block-banner: #111936 !important;
  --dsw-alias-markdown-placeholder: #141D3D !important;
  --dsw-alias-toast-bg: #312E81 !important;
  --dsw-alias-toast-label: #FFFFFF !important;
  --dsw-alias-toast-action: #A5F3FC !important;
  --dsw-alias-tooltip-bg: #312E81 !important;
  --dsw-alias-tooltip-label: #FFFFFF !important;
  --dsw-alias-scrollbar-bg-l1: rgba(124,140,255,.30) !important;
  --dsw-alias-scrollbar-hover-l1: rgba(124,140,255,.60) !important;
  --dsw-alias-scrollbar-bg-l2: rgba(34,211,238,.25) !important;
  --dsw-alias-scrollbar-hover-l2: rgba(34,211,238,.55) !important;
  --dsw-specific-sidebar-fill: #0D142C !important;
  --dsw-specific-sidebar-tint: #101A3A !important;
  --dsw-specific-sidebar-nav-item-active: rgba(124,140,255,.18) !important;
  --dsw-specific-sidebar-nav-item-active-accent: rgba(99,102,241,.18) !important;
  --dsw-specific-sidebar-glass-fill: rgba(20,29,61,.72) !important;
  --dsw-specific-sidebar-glass-hover: rgba(29,41,82,.90) !important;
  --dsw-specific-sidebar-glass-collapsed-fill: rgba(20,29,61,.60) !important;
  --dsw-specific-sidebar-glass-collapsed-hover: rgba(29,41,82,.90) !important;
  --dsw-specific-input-major: #121B3A !important;
  --dsw-specific-login-input: #0F1630 !important;
  --dsw-specific-bubble: #1A2550 !important;
  --dsw-specific-tip: #1A2550 !important;
  --dsw-specific-selector: #1C2952 !important;
  --dsw-specific-menu: rgba(15,22,48,.94) !important;
  --dsw-menu-surface-fill: rgba(15,22,48,.94) !important;
  --dsw-alias-menu-group-header-fill: rgba(15,22,48,.97) !important;
  --dsw-alias-hovercard-bg: #1A2550 !important;
  --dsw-alias-illustration-background: #141D3D !important;
  --dsw-alias-illustration-surface: #253160 !important;
  --dsw-alias-illustration-backing: #2A3A6B !important;
  --dsw-alias-illustration-inset: #2A3A6B !important;
  --dsw-alias-illustration-shadow: #2A3A6B !important;
}

/* —— 全局质感：选区、滚动条、焦点环 —— */
::selection { background: rgba(99, 102, 241, .38) !important; }
*:focus-visible { outline-color: #818CF8 !important; }
::-webkit-scrollbar { width: 10px; height: 10px; }
::-webkit-scrollbar-track { background: transparent; }
::-webkit-scrollbar-thumb {
  background: linear-gradient(180deg, #6366F1 0%, #8B5CF6 55%, #22D3EE 100%) !important;
  border-radius: 999px; border: 2px solid transparent; background-clip: padding-box;
}
::-webkit-scrollbar-thumb:hover {
  background: linear-gradient(180deg, #818CF8 0%, #A78BFA 55%, #67E8F9 100%) !important;
  border: 2px solid transparent; background-clip: padding-box;
}
html { -webkit-font-smoothing: antialiased; text-rendering: optimizeLegibility; }

/* —— KK Go 侧边栏品牌标识 —— */
.kkgo-brand-mark {
  display: inline-flex; align-items: center; justify-content: center;
  flex: 0 0 auto; overflow: hidden; border-radius: 28%;
  box-shadow: 0 2px 8px rgba(79, 70, 229, .35), 0 0 0 1px rgba(255,255,255,.35) inset;
  background: linear-gradient(135deg, #EEF4FF 0%, #E0E9FF 100%);
  transition: transform .18s ease;
}
.kkgo-brand-mark:hover { transform: rotate(-4deg) scale(1.05); }
.kkgo-brand-mark img { width: 100%; height: 100%; object-fit: contain; display: block; pointer-events: none; }
.kkgo-brand-name {
  display: inline-flex; align-items: center; gap: 4px; white-space: nowrap; user-select: none;
  background: linear-gradient(100deg, #4F46E5 0%, #7C3AED 48%, #0891B2 100%);
  -webkit-background-clip: text; background-clip: text; color: transparent !important;
  font-weight: 800; letter-spacing: -.01em;
}
.kkgo-brand-name .kkgo-aurora-pill {
  display: inline-flex; align-items: center; margin-left: 4px; padding: 1px 6px;
  border-radius: 999px; font-size: 9px; font-weight: 700; letter-spacing: .10em;
  color: #fff; background: linear-gradient(100deg, #6366F1 0%, #8B5CF6 50%, #06B6D4 100%);
  box-shadow: 0 1px 4px rgba(99, 102, 241, .45); transform: translateY(-1px);
}
body[data-ds-dark-theme] .kkgo-brand-name {
  background: linear-gradient(100deg, #A5B4FC 0%, #C4B5FD 48%, #67E8F9 100%);
  -webkit-background-clip: text; background-clip: text; color: transparent !important;
}
`;

    function ensureAuroraTheme() {
      if (typeof document === `undefined`) return;
      if (document.getElementById(STYLE_ID)) return;
      const style = document.createElement(`style`);
      style.id = STYLE_ID;
      style.setAttribute(`data-kkgo`, `aurora`);
      style.textContent = AURORA_CSS;
      const host = document.head || document.documentElement;
      if (host) host.appendChild(style);
    }

    // 品牌标记：直接用用户提供的二次元立绘图标。
    // 尺寸跟随上游 FishLogo 的 size 属性，保证与原版排版对齐。
    function KkGoBrandMark(props) {
      const size = (props && props.size) || 24;
      return react.createElement(
        `span`,
        {
          className: `kkgo-brand-mark`,
          title: `KK Go · Aurora`,
          style: { width: size + `px`, height: size + `px` }
        },
        react.createElement(`img`, {
          src: KKGO_ICON,
          alt: `KK Go`,
          draggable: false
        })
      );
    }

    // 品牌名：渐变字标 KK Go + AURORA 胶囊徽标。
    function KkGoBrandName() {
      return react.createElement(
        `span`,
        { className: `kkgo-brand-name` },
        react.createElement(`span`, null, `KK Go`),
        react.createElement(`span`, { className: `kkgo-aurora-pill` }, `AURORA`)
      );
    }

    const inject = [`slots`];

    function apply(ctx) {
      try { ensureAuroraTheme(); } catch (e) { /* 主题失败不影响插槽 */ }
      // 与官方插件同样的嵌套 inject：外层提供注入时机，内层完成两个插槽的注册。
      ctx.slots.inject(`sidebar.brand.mark`, () =>
        ctx.slots.inject(`sidebar.brand.name`, function* () {
          yield ctx.slots.register({ name: `sidebar.brand.mark` }, KkGoBrandMark);
          yield ctx.slots.register({ name: `sidebar.brand.name` }, KkGoBrandName);
        })
      );
    }

    exports.apply = apply;
    exports.inject = inject;
    return module.exports;
  }
});