(function () {
  if (window.__kkgoMobileInjected) return;
  window.__kkgoMobileInjected = true;

  function safeToast(msg) {
    try { if (window.KKGoNative && window.KKGoNative.toast) window.KKGoNative.toast(String(msg)); } catch (e) {}
  }

  window.KKGoMobile = {
    version: '2.9.0',
    attach: function () {
      var el = document.querySelector('input[type=file]');
      if (!el) return false;
      el.click();
      return true;
    }
  };

  // 下载 blob/data 文件 → 原生保存到 下载/KKGo/
  try {
    document.addEventListener('click', function (e) {
      try {
        var a = e.target && e.target.closest ? e.target.closest('a[download]') : null;
        if (!a) return;
        var href = a.href || '';
        var name = a.getAttribute('download') || '';
        if (href.indexOf('blob:') === 0 || href.indexOf('data:') === 0) {
          e.preventDefault();
          e.stopPropagation();
          fetch(href).then(function (r) { return r.blob(); }).then(function (b) {
            var fr = new FileReader();
            fr.onload = function () {
              var s = String(fr.result || '');
              var i = s.indexOf(',');
              var b64 = i >= 0 ? s.slice(i + 1) : '';
              window.KKGoNative.saveFile(name || 'kkgo-file', b.type || 'application/octet-stream', b64);
            };
            fr.readAsDataURL(b);
          }).catch(function () { safeToast('保存失败：无法读取文件内容'); });
        }
      } catch (err) {}
    }, true);
  } catch (e) {}

  // 手机窄屏：首屏自动收起侧栏一次
  try {
    var tries = 0;
    var iv = setInterval(function () {
      tries++;
      if (window.innerWidth >= 720) { clearInterval(iv); return; }
      var mask = document.querySelector('[class*="drawerMask"]');
      var side = document.querySelector('[class*="sidebarCol"]');
      if (mask && side) {
        clearInterval(iv);
        setTimeout(function () { try { mask.click(); } catch (err) {} }, 900);
      } else if (tries > 80) {
        clearInterval(iv);
      }
    }, 400);
  } catch (e) {}

  // ---------- DSH 工作区目录选择器移动端增强 ----------
  function findDirDialog() {
    var list = document.querySelectorAll('.ZuhsRW_dialog, [class*="ZuhsRW_dialog"]');
    for (var i = list.length - 1; i >= 0; i--) {
      var el = list[i];
      if (!el || !el.isConnected) continue;
      // 不能用 offsetParent：弹层为 position:fixed 时 offsetParent 恒为 null
      var cs = null;
      try { cs = window.getComputedStyle(el); } catch (err) {}
      if (el.getClientRects().length > 0 && (!cs || (cs.display !== 'none' && cs.visibility !== 'hidden'))) {
        return el;
      }
    }
    return null;
  }

  function enhanceDirDialog() {
    var dlg = findDirDialog();
    if (!dlg) return;
    try {
      var twoPane = !!dlg.querySelector('[class*="ZuhsRW_divider"]');
      dlg.classList.toggle('kkgo-dir-two', twoPane);
      if (!dlg.querySelector('.kkgo-native-folder-btn')) {
        var header = dlg.querySelector('[class*="ZuhsRW_header"]') || dlg;
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'kkgo-native-folder-btn';
        btn.innerHTML = '<span class="kkgo-nfb-ico">📁</span><span>从手机存储选择任意文件夹</span>';
        btn.addEventListener('click', function (ev) {
          ev.preventDefault();
          ev.stopPropagation();
          try {
            if (window.KKGoNative && window.KKGoNative.pickFolder) window.KKGoNative.pickFolder();
            else safeToast('当前环境不支持系统文件夹选择器');
          } catch (err) {
            safeToast('无法打开系统文件夹选择器');
          }
        });
        header.appendChild(btn);
        var tip = document.createElement('div');
        tip.className = 'kkgo-native-folder-tip';
        tip.textContent = '支持内部存储、SD 卡任意目录（也可在下方列表逐级进入）';
        header.appendChild(tip);
      }
    } catch (e) {}
  }

  function waitAndOpen(dlg, attempt) {
    try {
      var input = dlg.querySelector('[class*="ZuhsRW_pathInput"]');
      if (input) {
        if (attempt < 36) setTimeout(function () { waitAndOpen(dlg, attempt + 1); }, 250);
        else safeToast('路径已填入但页面仍在加载，请点右下角「打开」');
        return;
      }
      if (!document.body.contains(dlg)) return;
      var alertEl = dlg.querySelector('[class*="ZuhsRW_error"], [role="alert"]');
      if (alertEl && (alertEl.textContent || '').trim()) {
        safeToast('无法打开该文件夹：' + alertEl.textContent.trim());
        return;
      }
      var buttons = dlg.querySelectorAll('[class*="ZuhsRW_footerBar"] button');
      var openBtn = null;
      for (var i = 0; i < buttons.length; i++) {
        var txt = (buttons[i].textContent || '').trim();
        if (txt === '打开' || txt === 'Open' || txt === '開く' || txt === 'Ouvrir') {
          openBtn = buttons[i];
          break;
        }
      }
      if (openBtn && !openBtn.disabled) {
        openBtn.click();
        return;
      }
      if (attempt < 40) setTimeout(function () { waitAndOpen(dlg, attempt + 1); }, 250);
      else safeToast('已填入路径，请在窗口里点「打开」确认');
    } catch (e) {
      safeToast('自动确认目录失败，请手动点「打开」');
    }
  }

  window.KKGoMobile.onNativeFolderPicked = function (path) {
    var dlg = findDirDialog();
    if (!dlg) {
      safeToast('目录选择窗口已关闭，请重新选择工作区');
      return;
    }
    try {
      var edit = dlg.querySelector('[aria-label="编辑路径"], [aria-label="Edit path"], [class*="crumbEditZone"]');
      if (!edit) {
        safeToast('请点路径右侧的小铅笔图标，粘贴：' + path);
        return;
      }
      edit.click();
      var tries = 0;
      var timer = setInterval(function () {
        tries++;
        var input = dlg.querySelector('[class*="ZuhsRW_pathInput"]') || dlg.querySelector('input[aria-label="编辑路径"], input[aria-label="Edit path"]');
        if (!input) {
          if (tries > 30) {
            clearInterval(timer);
            safeToast('无法进入路径输入状态，请重试');
          }
          return;
        }
        clearInterval(timer);
        var setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
        setter.call(input, path);
        input.dispatchEvent(new Event('input', { bubbles: true }));
        // React 受控输入框在 input 事件结束后才刷新 state；下一拍再派发 Enter，确保 navigate(pathDraft) 读到新路径
        setTimeout(function () {
          var cur = dlg.querySelector('[class*="ZuhsRW_pathInput"]') || input;
          try { cur.focus(); } catch (err) {}
          cur.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
          setTimeout(function () { waitAndOpen(dlg, 0); }, 380);
        }, 140);
      }, 60);
    } catch (err) {
      safeToast('回填目录失败：' + err);
    }
  };

  try { enhanceDirDialog(); } catch (e) {}
  setInterval(enhanceDirDialog, 400);
  document.addEventListener('click', function () { setTimeout(enhanceDirDialog, 60); }, true);
})();
