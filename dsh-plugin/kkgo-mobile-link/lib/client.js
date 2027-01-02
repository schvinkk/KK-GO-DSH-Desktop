/* KK Go Mobile Link — DSH browser client panel (sidebar entry + main panel). */
window.__ModuleLoader__.load({
  id: 'kkgo-dsh-mobile-link',
  factory: function (require) {
    var module = { exports: {} };
    var exports = module.exports;
    Object.defineProperty(exports, '__esModule', { value: true });
    var react = require('react');
    var h = react.createElement;

    var PANEL_ID = 'kkgo-mobile-link';
    var STYLE_ID = 'kk-mlink-style-v1';
    var APP_VERSION = '1.1.1';
    var RELEASE_URL = 'https://github.com/schvinkk/kkgo-dsh-mobile-link/releases/latest';

    function ensureStyle() {
      if (typeof document === 'undefined') return;
      if (document.getElementById(STYLE_ID)) return;
      var style = document.createElement('style');
      style.id = STYLE_ID;
      style.textContent = [
        '.kk-mlink{--ml-bg:var(--kk-bg,#f4f6fa);--ml-card:var(--kk-surface,#fff);--ml-soft:var(--kk-surface-soft,#f7f9fc);--ml-tint:#f1f5fb;--ml-line:var(--kk-line,#e7ecf3);--ml-text:var(--kk-text,#172033);--ml-sub:var(--kk-text-sub,#4f5b70);--ml-dim:var(--kk-text-dim,#8b95a7);--ml-accent:#3482ff;--ml-accent-deep:#1f6feb;--ml-accent-soft:#eaf2ff;--ml-ok:#12a67f;--ml-ok-soft:#e7f7f1;--ml-warn:#e5484d;--ml-warn-soft:#fdeeee;--ml-amber:#d67f12;--ml-amber-soft:#fff5e5;height:100%;overflow-y:auto;overflow-x:hidden;background:var(--ml-bg);color:var(--ml-text);box-sizing:border-box;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI","PingFang SC","Microsoft YaHei",sans-serif;}',
        '.kk-mlink *{box-sizing:border-box;}',
        '.kk-mlink-inner{max-width:960px;margin:0 auto;padding:22px 24px 40px;}',
        '.kk-mlink-head{display:flex;align-items:center;gap:12px;flex-wrap:wrap;margin-bottom:16px;}',
        '.kk-mlink-logo{width:42px;height:42px;border-radius:13px;background:linear-gradient(135deg,#4c9aff,#1f6feb);display:flex;align-items:center;justify-content:center;color:#fff;flex:none;box-shadow:0 4px 12px rgba(31,111,235,.22);}',
        '.kk-mlink-titlewrap{flex:1;min-width:180px;}',
        '.kk-mlink-h1{font-size:21px;font-weight:700;letter-spacing:.01em;display:flex;align-items:center;gap:7px;line-height:1.25;}',
        '.kk-mlink-ver{font-size:10.5px;font-weight:600;color:var(--ml-accent-deep);background:var(--ml-accent-soft);padding:2px 7px;border-radius:99px;}',
        '.kk-mlink-sub{font-size:12px;color:var(--ml-dim);margin-top:3px;line-height:1.45;}',
        '.kk-mlink-headactions{display:flex;gap:7px;flex-wrap:wrap;}',
        '.kk-mlink-btn{appearance:none;border:1px solid var(--ml-line);background:var(--ml-card);color:var(--ml-text);border-radius:10px;padding:8px 12px;font-size:12.5px;font-weight:600;line-height:1.2;cursor:pointer;display:inline-flex;align-items:center;gap:6px;transition:background .15s,border-color .15s,transform .1s;white-space:nowrap;}',
        '.kk-mlink-btn:hover{background:var(--ml-soft);border-color:#d7e0ec;}',
        '.kk-mlink-btn:active{transform:translateY(1px);}',
        '.kk-mlink-btn:disabled{opacity:.55;cursor:not-allowed;}',
        '.kk-mlink-btn.primary{background:var(--ml-accent);border-color:var(--ml-accent);color:#fff;}',
        '.kk-mlink-btn.primary:hover{background:var(--ml-accent-deep);border-color:var(--ml-accent-deep);}',
        '.kk-mlink-btn.soft{background:var(--ml-tint);border-color:transparent;color:var(--ml-sub);}',
        '.kk-mlink-btn.soft:hover{background:#e7eef9;}',
        '.kk-mlink-btn.danger{color:var(--ml-warn);background:var(--ml-warn-soft);border-color:transparent;}',
        '.kk-mlink-btn.sm{padding:6px 10px;font-size:11.5px;border-radius:9px;}',
        '.kk-mlink-card{background:var(--ml-card);border:1px solid var(--ml-line);border-radius:15px;padding:14px 15px;margin-bottom:12px;box-shadow:0 1px 2px rgba(15,23,42,.03);}',
        '.kk-mlink-status{display:flex;align-items:center;gap:9px;flex-wrap:wrap;}',
        '.kk-mlink-dot{width:8px;height:8px;border-radius:50%;background:var(--ml-dim);flex:none;}',
        '.kk-mlink-dot.ok{background:var(--ml-ok);box-shadow:0 0 0 3px rgba(18,166,127,.14);}',
        '.kk-mlink-dot.warn{background:var(--ml-amber);box-shadow:0 0 0 3px rgba(214,127,18,.14);}',
        '.kk-mlink-dot.err{background:var(--ml-warn);box-shadow:0 0 0 3px rgba(229,72,77,.14);}',
        '.kk-mlink-statustext{font-size:14px;font-weight:700;}',
        '.kk-mlink-statusmeta{font-size:12px;color:var(--ml-dim);}',
        '.kk-mlink-spacer{flex:1;}',
        '.kk-mlink-metrics{display:flex;gap:6px;flex-wrap:wrap;}',
        '.kk-mlink-chip{font-size:11px;color:var(--ml-sub);background:var(--ml-tint);border-radius:99px;padding:4px 9px;line-height:1.3;white-space:nowrap;}',
        '.kk-mlink-chip b{color:var(--ml-text);font-weight:700;}',
        '.kk-mlink-alert{margin-top:10px;border-radius:11px;padding:9px 11px;font-size:12px;line-height:1.55;background:var(--ml-warn-soft);color:#a3282d;border:1px solid rgba(229,72,77,.16);word-break:break-word;}',
        '.kk-mlink-alert.amber{background:var(--ml-amber-soft);color:#8a5a14;border-color:rgba(214,127,18,.18);}',
        '.kk-mlink-connect{display:flex;gap:16px;align-items:stretch;}',
        '.kk-mlink-connectmain{flex:1;min-width:0;}',
        '.kk-mlink-kicker{font-size:11.5px;font-weight:700;color:var(--ml-dim);letter-spacing:.03em;margin-bottom:7px;}',
        '.kk-mlink-urlrow{display:flex;gap:8px;align-items:stretch;}',
        '.kk-mlink-urlbox{flex:1;min-width:0;background:var(--ml-soft);border:1px solid var(--ml-line);border-radius:11px;padding:9px 11px;font-family:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;font-size:12.5px;line-height:1.5;color:var(--ml-text);word-break:break-all;user-select:all;}',
        '.kk-mlink-urlbox.muted{color:var(--ml-dim);font-family:inherit;user-select:none;}',
        '.kk-mlink-connectactions{display:flex;gap:7px;margin-top:9px;flex-wrap:wrap;align-items:center;}',
        '.kk-mlink-qr{width:148px;flex:none;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:6px;background:var(--ml-soft);border:1px solid var(--ml-line);border-radius:13px;padding:9px;}',
        '.kk-mlink-qr img{width:124px;height:124px;display:block;border-radius:7px;background:#fff;}',
        '.kk-mlink-qr .ph{width:124px;height:124px;border-radius:7px;background:#fff;border:1px dashed var(--ml-line);display:flex;align-items:center;justify-content:center;text-align:center;font-size:11px;color:var(--ml-dim);padding:10px;line-height:1.5;}',
        '.kk-mlink-qr span{font-size:10.5px;color:var(--ml-dim);text-align:center;line-height:1.35;}',
        '.kk-mlink-hosts{margin-top:10px;border-top:1px solid var(--ml-line);padding-top:9px;display:flex;flex-direction:column;gap:6px;}',
        '.kk-mlink-host{display:flex;align-items:center;gap:9px;padding:7px 9px;border:1px solid var(--ml-line);background:var(--ml-soft);border-radius:10px;cursor:pointer;transition:border-color .15s,background .15s;}',
        '.kk-mlink-host:hover{border-color:#cfdcf0;background:#fff;}',
        '.kk-mlink-host.active{border-color:rgba(52,130,255,.55);background:var(--ml-accent-soft);}',
        '.kk-mlink-radio{width:15px;height:15px;border-radius:50%;border:1.5px solid #b7c3d6;flex:none;display:flex;align-items:center;justify-content:center;}',
        '.kk-mlink-host.active .kk-mlink-radio{border-color:var(--ml-accent);}',
        '.kk-mlink-host.active .kk-mlink-radio:after{content:"";width:7px;height:7px;border-radius:50%;background:var(--ml-accent);}',
        '.kk-mlink-hostinfo{flex:1;min-width:0;}',
        '.kk-mlink-hostname{font-size:12.5px;font-weight:600;color:var(--ml-text);display:flex;align-items:center;gap:6px;flex-wrap:wrap;}',
        '.kk-mlink-kind{font-size:10px;font-weight:600;color:var(--ml-accent-deep);background:var(--ml-accent-soft);border-radius:99px;padding:1px 6px;line-height:1.5;}',
        '.kk-mlink-hostaddr{font-family:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;font-size:11.5px;color:var(--ml-dim);margin-top:2px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;}',
        '.kk-mlink-twocol{display:grid;grid-template-columns:1fr 1fr;gap:12px;}',
        '.kk-mlink-twocol .kk-mlink-card{margin-bottom:0;}',
        '.kk-mlink-row{display:flex;align-items:center;gap:8px;flex-wrap:wrap;}',
        '.kk-mlink-input{width:104px;background:var(--ml-soft);border:1px solid var(--ml-line);border-radius:10px;padding:7px 9px;font-size:12.5px;color:var(--ml-text);outline:none;font-family:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;}',
        '.kk-mlink-input:focus{border-color:var(--ml-accent);box-shadow:0 0 0 3px rgba(52,130,255,.12);}',
        '.kk-mlink-hint{font-size:11.5px;color:var(--ml-dim);line-height:1.55;margin-top:7px;}',
        '.kk-mlink-sec-title{font-size:13.5px;font-weight:700;margin-bottom:8px;display:flex;align-items:center;gap:7px;}',
        '.kk-mlink-steps{margin:0;padding:0;list-style:none;display:flex;flex-direction:column;gap:8px;}',
        '.kk-mlink-steps li{display:flex;gap:9px;font-size:12.5px;line-height:1.6;color:var(--ml-sub);}',
        '.kk-mlink-num{width:20px;height:20px;border-radius:7px;background:var(--ml-accent-soft);color:var(--ml-accent-deep);font-size:11px;font-weight:700;display:flex;align-items:center;justify-content:center;flex:none;margin-top:1px;}',
        '.kk-mlink-steps b{color:var(--ml-text);font-weight:600;}',
        '.kk-mlink-note{font-size:11.5px;color:var(--ml-dim);line-height:1.6;margin-top:10px;padding-top:9px;border-top:1px dashed var(--ml-line);}',
        '.kk-mlink-note a{color:var(--ml-accent-deep);text-decoration:none;font-weight:600;}',
        '.kk-mlink-note a:hover{text-decoration:underline;}',
        '.kk-mlink-foot{font-size:11px;color:var(--ml-dim);line-height:1.6;padding:2px 2px 0;}',
        '.kk-mlink-toast{position:fixed;left:50%;bottom:26px;transform:translateX(-50%);background:#172033;color:#fff;font-size:12.5px;padding:9px 14px;border-radius:11px;box-shadow:0 8px 24px rgba(15,23,42,.22);z-index:9999;max-width:88vw;text-align:center;}',
        '.kk-mlink-toast.err{background:#b42328;}',
        '.kk-mlink-skeleton{height:120px;border-radius:15px;background:linear-gradient(90deg,#eef2f8 25%,#f7f9fc 37%,#eef2f8 63%);background-size:400% 100%;animation:kk-mlink-shimmer 1.4s ease infinite;margin-bottom:12px;}',
        '@keyframes kk-mlink-shimmer{0%{background-position:100% 50%;}100%{background-position:0 50%;}}',
        '@media (max-width:720px){.kk-mlink-inner{padding:14px 12px 28px;}.kk-mlink-head{gap:9px;margin-bottom:12px;}.kk-mlink-h1{font-size:18px;}.kk-mlink-logo{width:36px;height:36px;border-radius:11px;}.kk-mlink-card{padding:12px;border-radius:13px;margin-bottom:10px;}.kk-mlink-connect{flex-direction:column;gap:10px;}.kk-mlink-qr{width:100%;flex-direction:row;justify-content:flex-start;padding:9px 11px;gap:11px;}.kk-mlink-qr img,.kk-mlink-qr .ph{width:96px;height:96px;flex:none;}.kk-mlink-qr span{text-align:left;}.kk-mlink-twocol{grid-template-columns:1fr;}.kk-mlink-urlrow{flex-direction:column;}.kk-mlink-urlrow .kk-mlink-btn{align-self:flex-start;}}',
      ].join('\n');
      document.head.appendChild(style);
    }

    function copyText(text) {
      if (typeof navigator !== 'undefined' && navigator.clipboard && window.isSecureContext) {
        return navigator.clipboard.writeText(text).catch(function () { return legacyCopy(text); });
      }
      return Promise.resolve(legacyCopy(text));
    }

    function legacyCopy(text) {
      try {
        var ta = document.createElement('textarea');
        ta.value = text;
        ta.setAttribute('readonly', '');
        ta.style.position = 'fixed';
        ta.style.top = '-1000px';
        ta.style.opacity = '0';
        document.body.appendChild(ta);
        ta.select();
        var ok = document.execCommand('copy');
        document.body.removeChild(ta);
        return ok;
      } catch (e) {
        return false;
      }
    }

    function readJsonSafe(res) {
      return res.text().then(function (t) {
        try {
          return t ? JSON.parse(t) : {};
        } catch (e) {
          return { ok: false, error: t || ('HTTP ' + res.status) };
        }
      });
    }

    function requestJson(path, init) {
      return fetch(path, Object.assign({ credentials: 'same-origin', cache: 'no-store' }, init || {}))
        .then(function (res) {
          return readJsonSafe(res).then(function (data) {
            if (!res.ok || data.ok === false) {
              var err = new Error(data.error || (res.status === 401 || res.status === 403 ? '需要在本机 DSH 页面登录后才能管理' : '请求失败（HTTP ' + res.status + '）'));
              err.status = res.status;
              throw err;
            }
            return data;
          });
        });
    }

    function PhoneLinkIcon(props) {
      var size = (props && props.size) || 18;
      return h('svg', { width: size, height: size, viewBox: '0 0 24 24', fill: 'none', stroke: 'currentColor', strokeWidth: 1.8, strokeLinecap: 'round', strokeLinejoin: 'round', 'aria-hidden': 'true' },
        h('rect', { x: 7, y: 2.5, width: 10, height: 19, rx: 2.4 }),
        h('path', { d: 'M10.4 18.6h3.2' }),
        h('path', { d: 'M9.6 8.6c1.4-1.3 3.4-1.3 4.8 0M10.9 11c.6-.5 1.6-.5 2.2 0' }),
        h('circle', { cx: 12, cy: 13.1, r: .8, fill: 'currentColor', stroke: 'none' }),
        h('path', { d: 'M19 6.5c1.4 1.4 1.4 3.6 0 5M21.4 4.3c2.7 2.7 2.7 7.1 0 9.8', opacity: .75 })
      );
    }

    function MobileLinkIcon() {
      return h('span', { className: 'kk-mlink-navicon', style: { display: 'inline-flex', alignItems: 'center', justifyContent: 'center' } },
        h(PhoneLinkIcon, { size: 18 })
      );
    }

    function StatusDot(props) {
      return h('span', { className: 'kk-mlink-dot ' + (props.tone || '') });
    }

    function MobileLinkPanel() {
      var dataState = react.useState(null);
      var data = dataState[0];
      var setData = dataState[1];
      var loadErrorState = react.useState('');
      var loadError = loadErrorState[0];
      var setLoadError = loadErrorState[1];
      var loadingState = react.useState(true);
      var loading = loadingState[0];
      var setLoading = loadingState[1];
      var busyState = react.useState('');
      var busy = busyState[0];
      var setBusy = busyState[1];
      var selectedIpState = react.useState('');
      var selectedIp = selectedIpState[0];
      var setSelectedIp = selectedIpState[1];
      var portState = react.useState('');
      var portDraft = portState[0];
      var setPortDraft = portState[1];
      var portDirtyState = react.useState(false);
      var portDirty = portDirtyState[0];
      var setPortDirty = portDirtyState[1];
      var toastState = react.useState(null);
      var toast = toastState[0];
      var setToast = toastState[1];
      var qrFailState = react.useState(false);
      var qrFailed = qrFailState[0];
      var setQrFailed = qrFailState[1];
      var aliveRef = react.useRef(true);
      var toastTimer = react.useRef(null);

      function showToast(message, isError) {
        setToast({ message: message, err: !!isError });
        if (toastTimer.current) clearTimeout(toastTimer.current);
        toastTimer.current = setTimeout(function () {
          if (aliveRef.current) setToast(null);
        }, 2400);
      }

      function applyData(next) {
        if (!aliveRef.current) return;
        setData(next);
        setLoadError('');
        if (!portDirty && next && next.config && next.config.port) setPortDraft(String(next.config.port));
      }

      function load(silent) {
        if (!silent) setLoading(true);
        return requestJson('/api/kkgo-mobile/status')
          .then(function (next) {
            applyData(next);
            if (!silent && aliveRef.current) setLoading(false);
          })
          .catch(function (err) {
            if (!aliveRef.current) return;
            setLoadError(err.message || '无法读取插件状态');
            setLoading(false);
          });
      }

      react.useEffect(function () {
        aliveRef.current = true;
        ensureStyle();
        load(false);
        var timer = setInterval(function () {
          if (aliveRef.current && !document.hidden) load(true);
        }, 3000);
        return function () {
          aliveRef.current = false;
          clearInterval(timer);
          if (toastTimer.current) clearTimeout(toastTimer.current);
        };
      }, []);

      react.useEffect(function () {
        setQrFailed(false);
      }, [selectedIp, data && data.qrStamp, data && data.running]);

      var hosts = (data && data.hosts) || [];
      var selected = null;
      for (var i = 0; i < hosts.length; i++) {
        if (hosts[i].ip === selectedIp) { selected = hosts[i]; break; }
      }
      if (!selected) {
        for (var j = 0; j < hosts.length; j++) {
          if (hosts[j].primary) { selected = hosts[j]; break; }
        }
      }
      if (!selected && hosts.length) selected = hosts[0];

      var running = !!(data && data.running);
      var enabled = !!(data && data.enabled);
      var tone = running ? 'ok' : (!enabled ? '' : (busy || (data && data.starting)) ? 'warn' : (data && data.lastError) ? 'err' : 'warn');
      var statusTitle = running ? '桥接运行中' : !enabled ? '桥接已停止' : (busy === 'toggle' || (data && data.starting)) ? '正在启动桥接…' : (data && data.lastError) ? '桥接启动失败' : '等待 DSH Web 服务';
      var statusMeta = running
        ? ('端口 ' + data.port + ' · 已连接 ' + (data.clients || 0) + ' 个终端')
        : !enabled ? '开启后会生成二维码与局域网访问地址'
          : (data && data.targetPort) ? ('目标 DSH 端口 ' + data.targetPort) : '正在等待 DSH Web 服务就绪';

      function postAction(path, body, key, okMessage) {
        if (busy) return;
        setBusy(key);
        requestJson(path, {
          method: 'POST',
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify(body || {}),
        })
          .then(function (next) {
            if (!aliveRef.current) return;
            applyData(next);
            if (okMessage) showToast(typeof okMessage === 'function' ? okMessage(next) : okMessage, false);
          })
          .catch(function (err) {
            if (aliveRef.current) showToast(err.message || '操作失败', true);
          })
          .finally(function () {
            if (aliveRef.current) setBusy('');
          });
      }

      function onToggle() {
        postAction('/api/kkgo-mobile/config', { enabled: !enabled }, 'toggle', !enabled ? '已开启手机连接桥' : '已停止手机连接桥');
      }

      function onRefresh() {
        postAction('/api/kkgo-mobile/refresh', {}, 'refresh', function (next) {
          if (next.running) return '已重新检测网络并绑定 ' + next.hosts.length + ' 个地址';
          return next.lastError || '网络已刷新';
        });
      }

      function onRestart() {
        postAction('/api/kkgo-mobile/restart', {}, 'restart', '桥接已重启');
      }

      function onApplyPort() {
        var raw = String(portDraft || '').trim();
        var num = Number(raw);
        if (!/^\d+$/.test(raw) || num < 1024 || num > 65535) {
          showToast('端口需为 1024–65535 的整数', true);
          return;
        }
        if (data && data.config && data.config.port === num) {
          setPortDirty(false);
          showToast('端口没有变化');
          return;
        }
        postAction('/api/kkgo-mobile/config', { port: num }, 'port', function (next) {
          if (next.running) return '已切换到端口 ' + next.port;
          return next.lastError || '端口已保存，但桥接未启动';
        });
        setPortDirty(false);
      }

      function onCopySelected() {
        if (!selected || !selected.url) return;
        copyText(selected.url).then(function (ok) {
          if (!aliveRef.current) return;
          showToast(ok ? '已复制连接地址（含 token）' : '复制失败，请长按地址手动复制', !ok);
        });
      }

      function onCopyRow(evt, host) {
        evt.stopPropagation();
        if (!host || !host.url) return;
        copyText(host.url).then(function (ok) {
          if (aliveRef.current) showToast(ok ? '已复制 ' + host.label + ' 地址' : '复制失败，请手动复制', !ok);
        });
      }

      function onBack() {
        try {
          var layout = window.__kkgoLayout || window.__kkgoMobileLinkLayout;
          if (layout && typeof layout.selectPanel === 'function') {
            layout.selectPanel(null);
            return;
          }
        } catch (e) { /* fall through */ }
        try {
          window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
        } catch (e2) { /* ignore */ }
      }

      function openRelease(evt) {
        evt.preventDefault();
        try { window.open(RELEASE_URL, '_blank', 'noopener,noreferrer'); } catch (e) { /* ignore */ }
      }

      var qrSrc = selected && running && selected.url
        ? ('/api/kkgo-mobile/qr.svg?host=' + encodeURIComponent(selected.ip) + '&v=' + encodeURIComponent((data && data.qrStamp) || '0'))
        : '';

      var bodyChildren = [];

      if (loading && !data) {
        bodyChildren.push(h('div', { key: 'sk1', className: 'kk-mlink-skeleton' }));
        bodyChildren.push(h('div', { key: 'sk2', className: 'kk-mlink-skeleton' }));
      } else if (!data && loadError) {
        bodyChildren.push(h('div', { key: 'err', className: 'kk-mlink-card' },
          h('div', { className: 'kk-mlink-sec-title' }, '无法读取插件状态'),
          h('div', { className: 'kk-mlink-hint' }, loadError),
          h('div', { className: 'kk-mlink-connectactions' },
            h('button', { className: 'kk-mlink-btn primary', onClick: function () { load(false); } }, '重试')
          )
        ));
      } else if (data) {
        // 1. Status card
        var statusChildren = [
          h('div', { key: 'st', className: 'kk-mlink-status' },
            h(StatusDot, { tone: tone }),
            h('span', { className: 'kk-mlink-statustext' }, statusTitle),
            h('span', { className: 'kk-mlink-statusmeta' }, statusMeta),
            h('div', { className: 'kk-mlink-spacer' }),
            h('div', { className: 'kk-mlink-metrics' },
              h('span', { className: 'kk-mlink-chip' }, '请求 ', h('b', null, String(data.requestsTotal || 0))),
              h('span', { className: 'kk-mlink-chip' }, '终端 ', h('b', null, String(data.clients || 0)))
            )
          ),
        ];
        if (data.lastError) {
          statusChildren.push(h('div', { key: 'le', className: 'kk-mlink-alert' }, data.lastError));
        }
        if (data.needsRefresh) {
          statusChildren.push(h('div', { key: 'nr', className: 'kk-mlink-alert amber' },
            '检测到本机网络地址已变化，当前地址可能已失效。点「重新检测网络」更新绑定。'
          ));
        }
        if (data.warnings && data.warnings.length) {
          statusChildren.push(h('div', { key: 'warn', className: 'kk-mlink-alert amber' }, data.warnings.join('；')));
        }
        statusChildren.push(h('div', { key: 'act', className: 'kk-mlink-connectactions' },
          h('button', {
            className: 'kk-mlink-btn ' + (enabled ? 'soft' : 'primary'),
            disabled: !!busy,
            onClick: onToggle,
          }, busy === 'toggle' ? '处理中…' : enabled ? '停止桥接' : '开启手机连接'),
          h('button', { className: 'kk-mlink-btn', disabled: !!busy || !enabled, onClick: onRefresh }, busy === 'refresh' ? '检测中…' : '重新检测网络'),
          h('button', { className: 'kk-mlink-btn', disabled: !!busy || !enabled, onClick: onRestart }, busy === 'restart' ? '重启中…' : '重启桥接'),
          h('div', { className: 'kk-mlink-spacer' }),
          h('span', { className: 'kk-mlink-chip' }, '插件 v', h('b', null, data.pluginVersion || APP_VERSION))
        ));
        bodyChildren.push(h('div', { key: 'status', className: 'kk-mlink-card' }, statusChildren));

        // 2. Address + QR card
        var connectLeft;
        if (running && selected) {
          connectLeft = h('div', { className: 'kk-mlink-connectmain' },
            h('div', { className: 'kk-mlink-kicker' }, '推荐给手机的连接地址（已包含本次 token）'),
            h('div', { className: 'kk-mlink-urlrow' },
              h('div', { className: 'kk-mlink-urlbox' }, selected.url),
              h('button', { className: 'kk-mlink-btn primary', onClick: onCopySelected },
                h(CopyIcon, null), '复制地址')
            ),
            h('div', { className: 'kk-mlink-connectactions' },
              h('button', { className: 'kk-mlink-btn sm', onClick: function () { setSelectedIp(selected.ip); } }, '当前：' + selected.label + ' · ' + selected.ip),
              h('span', { className: 'kk-mlink-chip' }, '手机和电脑需网络互通')
            ),
            hosts.length > 1 ? h('div', { className: 'kk-mlink-hosts' },
              hosts.map(function (host) {
                var active = selected && host.ip === selected.ip;
                return h('div', {
                  key: host.ip,
                  className: 'kk-mlink-host' + (active ? ' active' : ''),
                  role: 'button',
                  tabIndex: 0,
                  onClick: function () { setSelectedIp(host.ip); },
                  onKeyDown: function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); setSelectedIp(host.ip); } },
                },
                  h('span', { className: 'kk-mlink-radio' }),
                  h('div', { className: 'kk-mlink-hostinfo' },
                    h('div', { className: 'kk-mlink-hostname' },
                      h('span', null, host.label),
                      h('span', { className: 'kk-mlink-kind' }, host.kindLabel),
                      host.primary ? h('span', { className: 'kk-mlink-kind' }, '推荐') : null
                    ),
                    h('div', { className: 'kk-mlink-hostaddr' }, host.ip + ':' + host.port + ' · ' + host.name)
                  ),
                  h('button', {
                    className: 'kk-mlink-btn sm',
                    onClick: function (e) { onCopyRow(e, host); },
                  }, '复制')
                );
              })
            ) : null
          );
        } else {
          connectLeft = h('div', { className: 'kk-mlink-connectmain' },
            h('div', { className: 'kk-mlink-kicker' }, '连接地址'),
            h('div', { className: 'kk-mlink-urlbox muted' },
              !enabled ? '桥接已停止。开启后会在这里显示带 token 的地址与二维码。' : (data.lastError ? '桥接未能启动，请查看上方错误或更换端口后重试。' : '正在等待 DSH Web 服务就绪…')
            ),
            h('div', { className: 'kk-mlink-connectactions' },
              h('span', { className: 'kk-mlink-chip' }, '无需安装 KK Go 电脑版'),
              h('span', { className: 'kk-mlink-chip' }, '支持 Wi-Fi / Tailscale / ZeroTier')
            )
          );
        }
        bodyChildren.push(h('div', { key: 'connect', className: 'kk-mlink-card' },
          h('div', { className: 'kk-mlink-connect' },
            connectLeft,
            h('div', { className: 'kk-mlink-qr' },
              running && qrSrc && !qrFailed
                ? h('img', {
                    src: qrSrc,
                    alt: '手机连接二维码',
                    onError: function () { setQrFailed(true); },
                  })
                : h('div', { className: 'ph' }, running ? '二维码生成中…' : '启动桥接后生成二维码'),
              h('span', null, running ? '用 KK Go 手机版扫一扫' : '等待桥接运行')
            )
          )
        ));

        // 3. Settings + guide
        var settingsCard = h('div', { key: 'settings', className: 'kk-mlink-card' },
          h('div', { className: 'kk-mlink-sec-title' }, '桥接设置'),
          h('div', { className: 'kk-mlink-row' },
            h('span', { style: { fontSize: '12.5px', color: 'var(--ml-sub)' } }, '首选端口'),
            h('input', {
              className: 'kk-mlink-input',
              value: portDraft,
              inputMode: 'numeric',
              maxLength: 5,
              onChange: function (e) {
                var v = e.target.value.replace(/[^\d]/g, '').slice(0, 5);
                setPortDraft(v);
                setPortDirty(true);
              },
              onKeyDown: function (e) { if (e.key === 'Enter') onApplyPort(); },
              'aria-label': '桥接端口',
            }),
            h('button', { className: 'kk-mlink-btn', disabled: !!busy || !portDirty, onClick: onApplyPort },
              busy === 'port' ? '切换中…' : '应用端口'),
            data && data.port && data.port !== data.config.port
              ? h('span', { className: 'kk-mlink-chip' }, '当前实际端口 ', h('b', null, String(data.port)))
              : null
          ),
          h('div', { className: 'kk-mlink-hint' },
            '默认 18633，若被占用会自动顺延尝试 18633–18652。只监听本机实际的局域网 / 组网 IPv4 地址，不会绑定 0.0.0.0；每次访问仍需当前 DSH 的启动 token。配置保存在 DSH 数据目录的 kkgo-mobile-link.json。'
          )
        );

        var guideCard = h('div', { key: 'guide', className: 'kk-mlink-card' },
          h('div', { className: 'kk-mlink-sec-title' }, '三步连上手机版'),
          h('ol', { className: 'kk-mlink-steps' },
            h('li', null, h('span', { className: 'kk-mlink-num' }, '1'), h('div', null, '在手机安装 ', h('b', null, 'KK Go 手机版'), '（本插件不要求电脑上安装 KK Go 桌面端）。')),
            h('li', null, h('span', { className: 'kk-mlink-num' }, '2'), h('div', null, '让手机与这台电脑处于同一 Wi-Fi，或同时登录 Tailscale / ZeroTier；然后在手机首页切到 ', h('b', null, '「连接电脑」'), '。')),
            h('li', null, h('span', { className: 'kk-mlink-num' }, '3'), h('div', null, '点「扫一扫」扫描右侧二维码，或复制上方地址粘贴后点 ', h('b', null, '「连接并进入 KK Go」'), '。'))
          ),
          h('div', { className: 'kk-mlink-note' },
            '连不上时依次检查：Windows 防火墙是否放行该端口、路由器是否开启了 AP 隔离 / 访客网络隔离、手机与电脑是否真的在同一网段。'),
          h('div', { className: 'kk-mlink-note' },
            h('a', { href: RELEASE_URL, onClick: openRelease }, '下载 KK Go 手机版安装包'),
            ' · 离线包首次打开即本地释放运行时，无需再联网下载；轻量包仅 12 MB。'
          )
        );

        bodyChildren.push(h('div', { key: 'twocol', className: 'kk-mlink-twocol' }, settingsCard, guideCard));
        bodyChildren.push(h('div', { key: 'foot', className: 'kk-mlink-foot' },
          'KK Go Mobile Link · 你的 DSH 留在本机，手机通过局域网直连，不经过任何第三方服务器。关闭 DSH 或停用插件后桥接立即停止。'
        ));
      }

      return h('div', { className: 'kk-mlink' },
        h('div', { className: 'kk-mlink-inner' },
          h('div', { className: 'kk-mlink-head' },
            h('div', { className: 'kk-mlink-logo' }, h(PhoneLinkIcon, { size: 24 })),
            h('div', { className: 'kk-mlink-titlewrap' },
              h('div', { className: 'kk-mlink-h1' }, '手机连接', h('span', { className: 'kk-mlink-ver' }, 'v' + APP_VERSION)),
              h('div', { className: 'kk-mlink-sub' }, '把任意 DeepSeek Harness 变成手机可连主机 · 无需安装 KK Go 电脑版')
            ),
            h('div', { className: 'kk-mlink-headactions' },
              h('button', { className: 'kk-mlink-btn sm', onClick: function () { load(false); }, disabled: !!busy }, '刷新状态'),
              h('button', { className: 'kk-mlink-btn sm', onClick: onBack }, '← 返回会话')
            )
          ),
          bodyChildren,
          toast ? h('div', { className: 'kk-mlink-toast' + (toast.err ? ' err' : '') }, toast.message) : null
        )
      );
    }

    function CopyIcon() {
      return h('svg', { width: 14, height: 14, viewBox: '0 0 24 24', fill: 'none', stroke: 'currentColor', strokeWidth: 2, strokeLinecap: 'round', strokeLinejoin: 'round', 'aria-hidden': 'true' },
        h('rect', { x: 9, y: 9, width: 11, height: 11, rx: 2 }),
        h('path', { d: 'M5 15V5a2 2 0 0 1 2-2h10' })
      );
    }

    function ensurePanelSlots(ctx) {
      ctx.slots.inject('sidebar.panellist', function () {
        return ctx.slots.register({ name: 'sidebar.panellist', id: PANEL_ID, order: 12, label: '手机连接' }, MobileLinkIcon);
      });
      ctx.slots.inject('main', function () {
        return ctx.slots.register({ name: 'main', key: PANEL_ID }, MobileLinkPanel);
      });
    }

    var inject = ['slots', 'layout'];

    function apply(ctx) {
      ensureStyle();
      try {
        if (ctx.layout) window.__kkgoMobileLinkLayout = ctx.layout;
      } catch (e) { /* optional */ }
      try {
        ensurePanelSlots(ctx);
      } catch (e) {
        console.error('[kkgo-mobile-link] slot registration failed', e);
      }
    }

    exports.apply = apply;
    exports.inject = inject;
    return module.exports;
  },
});
