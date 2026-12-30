package com.schvinkk.kkgo.mobile;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final String PREFS = "kkgo_mobile";
    private static final String KEY_URL = "server_url";
    private static final String KEY_LOCAL_URL = "local_engine_url";
    private static final String KEY_MODE = "run_mode";
    private static final String MODE_LOCAL = "local";
    private static final String MODE_REMOTE = "remote";
    private static final int REQ_FILE = 4101;
    private static final int REQ_ALL_FILES = 4103;
    private static final int REQ_PERM_AUDIO = 4102;
    private static final int REQ_NOTIF = 4104;
    private static final int REQ_INSTALL_PACKAGES = 4105;
    private static final String KEY_UPDATE_PROMPTED = "update_prompted_mobile_version";
    private static final String KEY_UPDATE_LAST_CHECK = "update_last_check_ms";
    private static final String KEY_UPDATE_DL_ID = "update_download_id";
    private static final String KEY_UPDATE_DL_VERSION = "update_download_version";
    private static final String KEY_UPDATE_DL_NAME = "update_download_name";
    private static final String KEY_UPDATE_DL_SHA = "update_download_sha_url";
    private static final String KEY_UPDATE_DL_SHA256 = "update_download_sha256";
    private static final String KEY_UPDATE_DL_URLS = "update_download_urls";
    private static final String KEY_UPDATE_DL_URL_IDX = "update_download_url_idx";
    private static final String KEY_UPDATE_DL_SIZE = "update_download_size";
    private static final String APP_VERSION = "2.3.0";
    private static final long MAX_BRIDGE_SAVE_BYTES = 64L * 1024 * 1024;

    private static final int BG = 0xFF0A0F24;
    private static final int BG_CARD = 0xFF121A3A;
    private static final int BG_INPUT = 0xFF0B112C;
    private static final int STROKE = 0xFF2A3566;
    private static final int TEXT = 0xFFF2F5FF;
    private static final int TEXT_DIM = 0xFF9AA6D4;
    private static final int ACCENT = 0xFF6D6BFF;
    private static final int OK = 0xFF35D08A;
    private static final int WARN = 0xFFFF6B6B;

    private final Handler ui = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private ScrollView setupView;
    private FrameLayout webContainer;
    private EditText urlInput;
    private EditText tokenInput;
    private TextView connectStatus;
    private LinearLayout localCard;
    private LinearLayout remoteCard;
    private TextView localModeTab;
    private TextView remoteModeTab;
    private TextView localBtn;
    private TextView stopLocalBtn;
    private TextView localStatus;
    private ProgressBar localProgress;
    private String runMode = MODE_LOCAL;
    private boolean localStarting = false;
    private WebView webView;
    private ProgressBar progressBar;
    private TextView hostText;
    private View statusDot;
    private View errorOverlay;
    private TextView errorText;

    private SharedPreferences prefs;
    private String currentUrl = "";
    private ValueCallback<Uri[]> filePathCallback;
    private PermissionRequest pendingPermissionRequest;
    private boolean webCreated = false;
    private boolean pageFailed = false;

    // 版本与更新（App 自更新：检查 GitHub Release → 下载 APK → SHA-256 校验 → 调起系统安装器）
    private TextView updateTopBtn;
    private TextView updateBadgeBtn;
    private TextView updateStatus;
    private TextView updateCheckBtn;
    private TextView updateInstallBtn;
    private AppUpdateManager.UpdateInfo latestUpdate;
    private boolean updateChecking = false;
    private boolean pendingInstallPermission = false;
    private long activeUpdateDownloadId = -1;
    private long updateDownloadHandledId = -1;
    private BroadcastReceiver updateDownloadReceiver;
    private Runnable updatePollRunnable;

    private static final String INJECT_JS =
            "(function(){\n" +
            "  if (window.__kkgoMobileInjected) return;\n" +
            "  window.__kkgoMobileInjected = true;\n" +
            "  window.KKGoMobile = {\n" +
            "    version: '2.0.0',\n" +
            "    attach: function(){\n" +
            "      var el = document.querySelector('input[type=file]');\n" +
            "      if (!el) return false;\n" +
            "      el.click();\n" +
            "      return true;\n" +
            "    }\n" +
            "  };\n" +
            "  try {\n" +
            "    document.addEventListener('click', function(e){\n" +
            "      try {\n" +
            "        var a = e.target && e.target.closest ? e.target.closest('a[download]') : null;\n" +
            "        if (!a) return;\n" +
            "        var href = a.href || '';\n" +
            "        var name = a.getAttribute('download') || '';\n" +
            "        if (href.indexOf('blob:') === 0 || href.indexOf('data:') === 0) {\n" +
            "          e.preventDefault(); e.stopPropagation();\n" +
            "          fetch(href).then(function(r){ return r.blob(); }).then(function(b){\n" +
            "            var fr = new FileReader();\n" +
            "            fr.onload = function(){\n" +
            "              var s = String(fr.result || ''); var i = s.indexOf(',');\n" +
            "              var b64 = i >= 0 ? s.slice(i + 1) : '';\n" +
            "              window.KKGoNative.saveFile(name || 'kkgo-file', b.type || 'application/octet-stream', b64);\n" +
            "            };\n" +
            "            fr.readAsDataURL(b);\n" +
            "          }).catch(function(){ try { window.KKGoNative.toast('保存失败：无法读取文件内容'); } catch(err){} });\n" +
            "        }\n" +
            "      } catch (err) {}\n" +
            "    }, true);\n" +
            "  } catch (e) {}\n" +
            "  // 手机窄屏：DSH 默认会展开左侧边栏抽屉，这里在界面就绪后自动收起一次，露出对话主区；\n" +
            "  // 之后用户可随时点左上角“展开侧边栏”按钮重新打开，不再自动干预。\n" +
            "  try {\n" +
            "    var tries = 0;\n" +
            "    var iv = setInterval(function(){\n" +
            "      tries++;\n" +
            "      if (window.innerWidth >= 720) { clearInterval(iv); return; }\n" +
            "      var mask = document.querySelector('[class*=\"drawerMask\"]');\n" +
            "      var side = document.querySelector('[class*=\"sidebarCol\"]');\n" +
            "      if (mask && side) {\n" +
            "        clearInterval(iv);\n" +
            "        setTimeout(function(){ try { mask.click(); } catch (err) {} }, 900);\n" +
            "      } else if (tries > 80) {\n" +
            "        clearInterval(iv);\n" +
            "      }\n" +
            "    }, 400);\n" +
            "  } catch (e) {}\n" +
            "})();";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        configureWindow();

        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        setContentView(root);
        registerUpdateDownloadReceiver();

        setupView = buildSetupView();
        root.addView(setupView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        String saved = prefs.getString(KEY_URL, "");
        currentUrl = saved == null ? "" : saved;
        boolean deep = handleDeepLink(getIntent());
        runMode = deep ? MODE_REMOTE : prefs.getString(KEY_MODE, MODE_LOCAL);
        if (!MODE_LOCAL.equals(runMode) && !MODE_REMOTE.equals(runMode)) runMode = MODE_LOCAL;
        applyModeUi();
        if (!TextUtils.isEmpty(currentUrl)) urlInput.setText(currentUrl);

        if (MODE_LOCAL.equals(runMode)) {
            showSetup(false);
            // 默认主模式：进入后自动启动/恢复手机本机引擎，就绪即进入界面
            startLocalMode(false);
        } else if (!TextUtils.isEmpty(currentUrl) && !deep) {
            showSetup(false);
            openWeb(currentUrl);
        } else if (deep) {
            prefs.edit().putString(KEY_URL, currentUrl).apply();
            showSetup(false);
            openWeb(currentUrl);
        } else {
            showSetup(false);
        }

        // 启动后静默检查更新：不阻塞界面、不打扰本机引擎启动；有新版本时更新顶部角标并提示一次
        ui.postDelayed(() -> checkForUpdates(false), 1500);
    }

    private void configureWindow() {
        Window w = getWindow();
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(BG);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(true);
        }
        View decor = w.getDecorView();
        decor.setSystemUiVisibility(0);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (handleDeepLink(intent)) {
            runMode = MODE_REMOTE;
            applyModeUi();
            prefs.edit().putString(KEY_URL, currentUrl).putString(KEY_MODE, MODE_REMOTE).apply();
            openWeb(currentUrl);
        }
    }

    /** kkgo://connect?url=...&token=... */
    private boolean handleDeepLink(Intent intent) {
        if (intent == null || intent.getData() == null) return false;
        Uri data = intent.getData();
        if (!"kkgo".equalsIgnoreCase(data.getScheme())) return false;
        String u = data.getQueryParameter("url");
        String t = data.getQueryParameter("token");
        if (TextUtils.isEmpty(u)) return false;
        String built = normalizeUrl(u.trim(), t == null ? "" : t.trim());
        if (urlInput != null) urlInput.setText(built);
        if (tokenInput != null && !TextUtils.isEmpty(t)) tokenInput.setText(t.trim());
        currentUrl = built;
        return true;
    }

    // ---------------------------------------------------------------------
    // Setup screen
    // ---------------------------------------------------------------------

    private ScrollView buildSetupView() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackground(makeGradient(new int[]{0xFF101838, 0xFF070B1A}, 315, 0));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(22);
        col.setPadding(pad, dp(26), pad, dp(28));
        sv.addView(col, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 顶部右侧：检查更新入口（首屏可见，不用翻到底部；发现新版本会变成醒目的「发现新版本 vX」）
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topLp.bottomMargin = dp(2);
        col.addView(topRow, topLp);
        updateTopBtn = chip("⟳ 检查更新");
        updateTopBtn.setOnClickListener(v -> checkForUpdates(true));
        topRow.addView(updateTopBtn);

        // Hero
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams lpLogo = new LinearLayout.LayoutParams(dp(74), dp(74));
        lpLogo.gravity = Gravity.CENTER_HORIZONTAL;
        col.addView(logo, lpLogo);

        TextView title = text("KK Go 手机版", 27, TEXT, true);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        col.addView(title, lp);

        TextView sub = text("DeepSeek Harness · 手机原生客户端", 13, TEXT_DIM, false);
        sub.setGravity(Gravity.CENTER_HORIZONTAL);
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(14);
        col.addView(sub, lp);

        // 运行模式切换：本机运行（默认，不依赖电脑） / 连接电脑（局域网、组网）
        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        col.addView(modeRow, lp);

        localModeTab = modeTab("📱 本机运行", "手机自带引擎 · 离线可用");
        localModeTab.setOnClickListener(v -> switchMode(MODE_LOCAL));
        modeRow.addView(localModeTab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        remoteModeTab = modeTab("🖥 连接电脑", "局域网 / 组网远程");
        remoteModeTab.setOnClickListener(v -> switchMode(MODE_REMOTE));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.leftMargin = dp(8);
        modeRow.addView(remoteModeTab, mlp);

        localCard = buildLocalCard();
        col.addView(localCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Connect card
        LinearLayout card = new LinearLayout(this);
        remoteCard = card;
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(makeRound(BG_CARD, 20, STROKE, 1));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        col.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.addView(text("电脑端地址（KK Go / DSH Web）", 12, TEXT_DIM, true));

        urlInput = new EditText(this);
        urlInput.setHint("http://192.168.1.8:18632/?token=...");
        urlInput.setHintTextColor(0xFF6E7AA8);
        urlInput.setTextColor(TEXT);
        urlInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        urlInput.setSingleLine(true);
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setBackground(makeRound(BG_INPUT, 12, STROKE, 1));
        urlInput.setPadding(dp(12), dp(11), dp(12), dp(11));
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        card.addView(urlInput, lp);

        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        card.addView(tools, lp);

        TextView pasteBtn = chip("📋 粘贴地址");
        pasteBtn.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                    && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence s = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (s != null && s.length() > 0) {
                    urlInput.setText(cleanPastedUrl(s.toString()));
                    urlInput.setSelection(urlInput.getText().length());
                }
            } else {
                toast("剪贴板里没有内容");
            }
        });
        tools.addView(pasteBtn);

        TextView clearBtn = chip("清空");
        clearBtn.setOnClickListener(v -> urlInput.setText(""));
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(8);
        tools.addView(clearBtn, lp);

        TextView tokenLabel = text("访问令牌（可选，地址里已带 token 时可留空）", 12, TEXT_DIM, true);
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        card.addView(tokenLabel, lp);

        tokenInput = new EditText(this);
        tokenInput.setHint("仅填 token 值，例如 MrIFZ5-...");
        tokenInput.setHintTextColor(0xFF6E7AA8);
        tokenInput.setTextColor(TEXT);
        tokenInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tokenInput.setSingleLine(true);
        tokenInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        tokenInput.setBackground(makeRound(BG_INPUT, 12, STROKE, 1));
        tokenInput.setPadding(dp(12), dp(11), dp(12), dp(11));
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        card.addView(tokenInput, lp);

        TextView connectBtn = primaryBtn("连接并进入 KK Go");
        connectBtn.setOnClickListener(v -> {
            String raw = urlInput.getText() == null ? "" : urlInput.getText().toString().trim();
            if (TextUtils.isEmpty(raw)) {
                setStatus("请先填写电脑端 KK Go 地址", WARN);
                return;
            }
            String finalUrl = normalizeUrl(raw, tokenInput.getText() == null ? "" : tokenInput.getText().toString().trim());
            // 本地地址是临时 token，不能当远端地址持久化；只记住非本机地址
            if (!finalUrl.contains("127.0.0.1") && !finalUrl.contains("localhost")) {
                prefs.edit().putString(KEY_URL, finalUrl).apply();
            }
            openWeb(finalUrl);
        });
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        lp.topMargin = dp(16);
        card.addView(connectBtn, lp);

        LinearLayout subRow = new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        card.addView(subRow, lp);

        TextView testBtn = secondaryBtn("测试连接");
        testBtn.setOnClickListener(v -> testConnection());
        subRow.addView(testBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));

        TextView helpBtn = secondaryBtn("如何连接电脑？");
        helpBtn.setOnClickListener(v -> showHelpDialog());
        lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        lp.leftMargin = dp(10);
        subRow.addView(helpBtn, lp);

        connectStatus = text("", 12, TEXT_DIM, false);
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        card.addView(connectStatus, lp);

        // Feature list
        TextView sec = text("双模式 + 手机原生能力", 13, TEXT_DIM, true);
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(22);
        lp.bottomMargin = dp(8);
        col.addView(sec, lp);

        col.addView(featureRow("📱", "本机运行 · 不依赖电脑", "内置 Ubuntu 24.04 + Node.js 24 + DeepSeek Harness 运行时，在手机本地真实运行；出门、断 Wi-Fi 也能用。"));
        col.addView(featureRow("🖥", "连接电脑 · 局域网 / 组网", "同一 Wi-Fi 填电脑端地址即可用电脑算力与已装插件；异地可用 Tailscale / ZeroTier。"));
        col.addView(featureRow("📎", "手机文件直传 / 读写", "顶部「📎」从相册 / 文档选文件真实上传；授权「所有文件访问」后本机引擎可直接读写手机存储。"));
        col.addView(featureRow("📥", "下载直接存手机", "AI 生成的文件、图片一键保存到手机「下载/KKGo」，支持 blob 与普通链接。"));
        col.addView(featureRow("📋", "原生分享 / 复制 / 语音", "一键复制、系统分享，麦克风按系统提示授权即可。"));
        col.addView(featureRow("⚡", "原生 DSH 界面 + 插件", "保留 DSH 完整 Web 界面与插件市场，不套假首页；窄屏自动收起侧栏。"));

        // 版本与更新卡片：检查更新、下载并安装新版（自动 SHA-256 校验 + 调起系统安装器，数据不丢）
        LinearLayout updateCard = buildUpdateCard();
        LinearLayout.LayoutParams uclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uclp.topMargin = dp(18);
        col.addView(updateCard, uclp);

        TextView foot = text("KK Go Mobile v" + APP_VERSION + " · 本机引擎 + 连接电脑双模式 · schvinkk", 11, 0xFF6B78A6, false);
        foot.setGravity(Gravity.CENTER_HORIZONTAL);
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        col.addView(foot, lp);

        return sv;
    }

    private LinearLayout buildUpdateCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(makeRound(BG_CARD, 18, STROKE, 1));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = text("版本与更新", 15, TEXT, true);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView cur = text("v" + APP_VERSION, 11, 0xFFB9C3E8, true);
        cur.setPadding(dp(8), dp(4), dp(8), dp(4));
        cur.setBackground(makeRound(0xFF1A2350, 8, STROKE, 1));
        head.addView(cur);

        updateStatus = text("点击「检查更新」从 GitHub 获取最新手机版安装包；下载完成后自动校验 SHA-256 并调起系统安装（覆盖安装不丢数据）。", 12, TEXT_DIM, false);
        updateStatus.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(8);
        card.addView(updateStatus, slp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(10);
        card.addView(row, rlp);

        updateCheckBtn = secondaryBtn("检查更新");
        updateCheckBtn.setOnClickListener(v -> checkForUpdates(true));
        row.addView(updateCheckBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));

        updateInstallBtn = primaryBtn("下载并安装");
        updateInstallBtn.setEnabled(false);
        updateInstallBtn.setAlpha(0.45f);
        updateInstallBtn.setOnClickListener(v -> startUpdateFlow());
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        ilp.leftMargin = dp(10);
        row.addView(updateInstallBtn, ilp);

        return card;
    }

    private TextView modeTab(String title, String sub) {
        TextView tv = text(title + "\n" + sub, 13, TEXT, true);
        tv.setGravity(Gravity.CENTER);
        tv.setLineSpacing(dp(3), 1f);
        tv.setPadding(dp(8), dp(11), dp(8), dp(11));
        tv.setClickable(true);
        return tv;
    }

    private LinearLayout buildLocalCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(makeRound(BG_CARD, 20, 0xFF3D4C9A, 1));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView title = text("本机运行 · 内置真实引擎", 16, TEXT, true);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView badge = text("无需电脑", 10, OK, true);
        badge.setPadding(dp(8), dp(4), dp(8), dp(4));
        badge.setBackground(makeRound(0xFF123B33, 8, 0xFF1F7A5C, 1));
        head.addView(badge);

        TextView desc = text("手机内置 Ubuntu 24.04 + Node.js 24 + DeepSeek Harness 完整运行时，装好就在手机上本地跑，不连电脑、不在局域网也能用。首次启动自动解压约 1.5 GB 到应用私有目录（需预留 2 GB 以上空间），之后每次直接启动。", 12, TEXT_DIM, false);
        desc.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(9);
        card.addView(desc, dlp);

        TextView storageTip = text("文件访问：授权「所有文件访问」后，本机 DSH 可直接读写手机存储；未授权时使用应用专属目录（文件管理器可见）。", 11, 0xFF8FA0D8, false);
        storageTip.setLineSpacing(dp(2), 1f);
        dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(7);
        card.addView(storageTip, dlp);

        localProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        localProgress.setIndeterminate(true);
        localProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        localProgress.setVisibility(View.GONE);
        dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
        dlp.topMargin = dp(12);
        card.addView(localProgress, dlp);

        localStatus = text("尚未启动 · 点下方按钮在手机上启动 KK Go", 12, 0xFFB9C3E8, false);
        localStatus.setLineSpacing(dp(2), 1f);
        dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(10);
        card.addView(localStatus, dlp);

        localBtn = primaryBtn("启动本机 KK Go");
        localBtn.setOnClickListener(v -> startLocalMode(true));
        dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        dlp.topMargin = dp(14);
        card.addView(localBtn, dlp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(10);
        card.addView(row, dlp);

        TextView grantBtn = secondaryBtn("授予文件访问权限");
        grantBtn.setOnClickListener(v -> requestAllFilesAccess());
        row.addView(grantBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));

        TextView logBtn = secondaryBtn("查看引擎日志");
        logBtn.setOnClickListener(v -> showEngineLogDialog());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        rlp.leftMargin = dp(10);
        row.addView(logBtn, rlp);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(10);
        card.addView(row2, dlp);

        stopLocalBtn = secondaryBtn("停止本机引擎");
        stopLocalBtn.setOnClickListener(v -> stopLocalEngine());
        row2.addView(stopLocalBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));

        TextView batteryBtn = secondaryBtn("后台保活设置");
        batteryBtn.setOnClickListener(v -> showBatteryKeepAliveDialog());
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        r2lp.leftMargin = dp(10);
        row2.addView(batteryBtn, r2lp);

        return card;
    }

    /** 停止手机本机引擎（释放内存并结束 guest 内的 node 与 proot）。 */
    private void stopLocalEngine() {
        try {
            LocalEngine.get(this).stop();
        } catch (Exception ignored) {
        }
        localStarting = false;
        try {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Exception ignored) {
        }
        if (localProgress != null) localProgress.setVisibility(View.GONE);
        if (localStatus != null) {
            localStatus.setText("本机引擎已停止 · 点下方按钮可重新启动");
            localStatus.setTextColor(0xFFB9C3E8);
        }
        if (localBtn != null) localBtn.setText("启动本机 KK Go");
        toast("本机引擎已停止");
    }

    /** 后台保活设置：引导用户把 KK Go 加入电池优化白名单，避免户外/锁屏后本机引擎被系统冻结。 */
    private void showBatteryKeepAliveDialog() {
        boolean ignoring = false;
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) ignoring = true;
        } catch (Exception ignored) {
        }
        String msg = "本机引擎在后台执行任务时，部分手机的省电策略可能会限制它的网络或 CPU。\n\n"
                + "建议把 KK Go 设为「无限制 / 允许后台运行」，并在最近任务里给它加锁。\n\n"
                + "当前状态：" + (ignoring ? "已允许后台不受限制 ✓" : "仍受系统省电策略限制，建议去设置");
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("后台保活设置")
                .setMessage(msg)
                .setPositiveButton("去设置", (d, w) -> openBatteryOptimizationSettings())
                .setNegativeButton("关闭", null);
        if (!ignoring) {
            b.setNeutralButton("应用详情", (d, w) -> openAppDetailsSettings());
        }
        b.show();
    }

    private void openBatteryOptimizationSettings() {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
            return;
        } catch (Exception ignored) {
        }
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            return;
        } catch (Exception ignored) {
        }
        openAppDetailsSettings();
    }

    private void openAppDetailsSettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            toast("无法打开系统设置，请手动到 系统设置 → 应用 → KK Go 手机版 中设置电池策略");
        }
    }

    private void ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return;
        try {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            }
        } catch (Exception ignored) {
        }
    }

    private void switchMode(String mode) {
        if (mode == null || mode.equals(runMode)) return;
        runMode = mode;
        prefs.edit().putString(KEY_MODE, mode).apply();
        applyModeUi();
        if (MODE_LOCAL.equals(mode) && localStatus != null) {
            LocalEngine eng = LocalEngine.get(this);
            if (!eng.isRunning()) {
                localStatus.setText("尚未启动 · 点下方按钮在手机上启动 KK Go");
                localStatus.setTextColor(0xFFB9C3E8);
            }
        } else if (MODE_REMOTE.equals(mode)) {
            String saved = prefs.getString(KEY_URL, "");
            if (!TextUtils.isEmpty(saved) && saved.contains("127.0.0.1")) saved = "";
            if (urlInput != null && TextUtils.isEmpty(urlInput.getText().toString())) urlInput.setText(saved);
        }
    }

    private void applyModeUi() {
        boolean local = MODE_LOCAL.equals(runMode);
        if (localCard != null) localCard.setVisibility(local ? View.VISIBLE : View.GONE);
        if (remoteCard != null) remoteCard.setVisibility(local ? View.GONE : View.VISIBLE);
        if (localModeTab != null) {
            localModeTab.setBackground(local
                    ? gradientRound(0xFF5566FF, 0xFF8A5CFF, 14)
                    : makeRound(0xFF111A3A, 14, 0xFF26335F, 1));
            localModeTab.setTextColor(local ? Color.WHITE : 0xFFAAB6E4);
        }
        if (remoteModeTab != null) {
            remoteModeTab.setBackground(!local
                    ? gradientRound(0xFF5566FF, 0xFF8A5CFF, 14)
                    : makeRound(0xFF111A3A, 14, 0xFF26335F, 1));
            remoteModeTab.setTextColor(!local ? Color.WHITE : 0xFFAAB6E4);
        }
    }

    private GradientDrawable gradientRound(int c1, int c2, int radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{c1, c2});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** 启动/恢复手机本机 DSH 引擎。manual=true 时失败会弹日志对话框。 */
    private void startLocalMode(boolean manual) {
        if (localStarting) return;
        final LocalEngine engine = LocalEngine.get(this);
        if (engine.isRunning() && !TextUtils.isEmpty(engine.getReadyUrl())) {
            localStatus.setText("本机引擎已就绪 ✓");
            localStatus.setTextColor(OK);
            if (localBtn != null) localBtn.setText("进入本机 KK Go");
            currentUrl = engine.getReadyUrl();
            openWeb(currentUrl);
            return;
        }
        if (!LocalEngine.isSupportedAbi()) {
            String m = "本机引擎目前只内置 arm64-v8a（64 位 ARM）运行时，这台设备的 CPU 架构不受支持；可改用「连接电脑」模式。";
            localStatus.setText(m);
            localStatus.setTextColor(WARN);
            if (manual) new AlertDialog.Builder(this).setTitle("无法本机运行").setMessage(m)
                    .setPositiveButton("知道了", null).show();
            return;
        }
        localStarting = true;
        ensureNotificationPermission();
        try {
            // 首次解压/启动期间保持屏幕常亮，避免熄屏后 CPU 休眠拖慢解压（就绪后释放）
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Exception ignored) {
        }
        // 启动前台保活服务：解压/启动期间持有 WakeLock，之后常驻低优先级通知，切到后台任务也不断
        LocalEngineService.start(this);
        localProgress.setVisibility(View.VISIBLE);
        localProgress.setIndeterminate(true);
        localBtn.setText("正在准备 / 启动…");
        localStatus.setText("正在检查本机运行环境…");
        localStatus.setTextColor(0xFFB9C3E8);
        engine.start(new LocalEngine.Listener() {
            @Override
            public void onPhase(String text, boolean indeterminate, int percent) {
                ui.post(() -> {
                    if (localStatus == null) return;
                    localStatus.setText(text);
                    localStatus.setTextColor(0xFFB9C3E8);
                });
            }

            @Override
            public void onReady(String url) {
                ui.post(() -> {
                    localStarting = false;
                    try {
                        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    } catch (Exception ignored) {
                    }
                    if (localProgress != null) localProgress.setVisibility(View.GONE);
                    if (localStatus != null) {
                        localStatus.setText("本机引擎已就绪 ✓ 正在进入界面…");
                        localStatus.setTextColor(OK);
                    }
                    if (localBtn != null) localBtn.setText("进入本机 KK Go");
                    prefs.edit().putString(KEY_MODE, MODE_LOCAL).putString(KEY_LOCAL_URL, url).apply();
                    currentUrl = url;
                    openWeb(url);
                });
            }

            @Override
            public void onError(String message) {
                ui.post(() -> {
                    localStarting = false;
                    try {
                        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    } catch (Exception ignored) {
                    }
                    if (localProgress != null) localProgress.setVisibility(View.GONE);
                    if (localStatus != null) {
                        localStatus.setText(message);
                        localStatus.setTextColor(WARN);
                    }
                    if (localBtn != null) localBtn.setText("重试启动");
                    if (manual) {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("本机引擎启动失败")
                                .setMessage(message + "\n\n最近日志：\n" + briefTail(engine.tailText()))
                                .setPositiveButton("知道了", null)
                                .setNegativeButton("查看完整日志", (d, w) -> showEngineLogDialog())
                                .show();
                    }
                });
            }

            @Override
            public void onExit(int code, String tail) {
                ui.post(() -> {
                    String msg = "本机引擎已退出（code=" + code + "）。\n" + briefTail(tail);
                    localStarting = false;
                    try {
                        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    } catch (Exception ignored) {
                    }
                    if (localProgress != null) localProgress.setVisibility(View.GONE);
                    if (localStatus != null && setupView != null && setupView.getVisibility() == View.VISIBLE) {
                        localStatus.setText(msg);
                        localStatus.setTextColor(WARN);
                        if (localBtn != null) localBtn.setText("重新启动");
                    }
                    if (webContainer != null && webContainer.getVisibility() == View.VISIBLE) {
                        pageFailed = true;
                        showLoadError("本机引擎已退出（code=" + code + "）\n" + briefTail(tail));
                    }
                });
            }
        });
    }

    private static String briefTail(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() > 600) t = t.substring(t.length() - 600);
        return t;
    }

    private void requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT < 30) {
            toast("当前系统版本无需单独授权，本机引擎会直接挂载共享存储");
            return;
        }
        if (Environment.isExternalStorageManager()) {
            toast("已获得「所有文件访问」权限，可直接读写手机存储");
            return;
        }
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivityForResult(i, REQ_ALL_FILES);
        } catch (Exception e) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (Exception e2) {
                toast("无法打开系统授权页，请到 系统设置 → 应用 → KK Go 手机版 → 权限 中开启文件访问");
            }
        }
    }

    private void showEngineLogDialog() {
        String log = LocalEngine.get(this).tailText();
        if (TextUtils.isEmpty(log)) log = "暂无日志。启动一次本机引擎后这里会显示 proot / DSH 输出。";
        ScrollView sv = new ScrollView(this);
        TextView tv = text(log, 11, 0xFFD5DCFF, false);
        tv.setPadding(dp(18), dp(12), dp(18), dp(12));
        tv.setTextIsSelectable(true);
        sv.addView(tv);
        new AlertDialog.Builder(this)
                .setTitle("本机引擎日志")
                .setView(sv)
                .setPositiveButton("关闭", null)
                .show();
    }

    private View featureRow(String emoji, String title, String desc) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackground(makeRound(0xFF101735, 16, 0xFF202B58, 1));
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(8);
        row.setLayoutParams(rlp);

        TextView em = text(emoji, 20, TEXT, false);
        row.addView(em);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(12);
        row.addView(texts, tlp);

        texts.addView(text(title, 14, TEXT, true));
        TextView d = text(desc, 12, TEXT_DIM, false);
        d.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(3);
        texts.addView(d, dlp);
        return row;
    }

    private void setStatus(String msg, int color) {
        if (connectStatus == null) return;
        connectStatus.setText(msg);
        connectStatus.setTextColor(color);
        connectStatus.setVisibility(TextUtils.isEmpty(msg) ? View.GONE : View.VISIBLE);
    }

    private void testConnection() {
        String raw = urlInput.getText() == null ? "" : urlInput.getText().toString().trim();
        if (TextUtils.isEmpty(raw)) {
            setStatus("请先填写地址", WARN);
            return;
        }
        final String url = normalizeUrl(raw, tokenInput.getText() == null ? "" : tokenInput.getText().toString().trim());
        setStatus("正在测试 " + url + " …", TEXT_DIM);
        new Thread(() -> {
            String result;
            int color;
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(8000);
                conn.setRequestMethod("GET");
                conn.setRequestProperty("User-Agent", "KKGoMobile/1.0");
                int code = conn.getResponseCode();
                if (code >= 200 && code < 400) {
                    result = "连接成功（HTTP " + code + "），可以进入。";
                    color = OK;
                } else if (code == 401 || code == 403) {
                    result = "服务器可达，但访问被拒绝（HTTP " + code + "）：请检查 token 是否最新。";
                    color = 0xFFFFB454;
                } else if (code < 500) {
                    result = "服务器可达（HTTP " + code + "），可以尝试进入。";
                    color = OK;
                } else {
                    result = "服务器返回异常（HTTP " + code + "）。";
                    color = WARN;
                }
            } catch (Exception e) {
                result = "连不上：" + shortErr(e) + "\n请确认手机和电脑在同一 Wi-Fi，地址端口正确，且电脑端已放行端口。";
                color = WARN;
            } finally {
                if (conn != null) conn.disconnect();
            }
            final String r = result;
            final int c = color;
            ui.post(() -> setStatus(r, c));
        }).start();
    }

    private void showHelpDialog() {
        String msg =
                "① 电脑端先打开 KK Go，保持服务在运行。\n\n" +
                "② 在电脑端开启手机访问后，会得到类似\n" +
                "   http://192.168.x.x:18632/?token=xxxx\n" +
                "的地址，复制整条粘贴到本 App。\n\n" +
                "③ 手机和电脑需网络互通：\n" +
                "   · 同一 Wi-Fi 用局域网 IP；\n" +
                "   · 不在同一网络可用 Tailscale / ZeroTier 组网；\n" +
                "   · 电脑防火墙需放行对应端口。\n\n" +
                "④ token 每次重启服务都会变化，若提示 401/403 请重新复制最新地址。\n\n" +
                "提示：也可以把地址做成 kkgo://connect?url=... 链接，点击直接打开本 App。";
        new AlertDialog.Builder(this)
                .setTitle("如何连接电脑上的 KK Go")
                .setMessage(msg)
                .setPositiveButton("知道了", null)
                .show();
    }

    // ---------------------------------------------------------------------
    // Web screen
    // ---------------------------------------------------------------------

    private void showSetup(boolean focusUrl) {
        if (webContainer != null) webContainer.setVisibility(View.GONE);
        if (setupView != null) {
            setupView.setVisibility(View.VISIBLE);
            if (focusUrl && urlInput != null) {
                urlInput.requestFocus();
            }
        }
    }

    private void openWeb(String url) {
        currentUrl = url;
        if (!webCreated) {
            buildWebScreen();
        }
        if (setupView != null) setupView.setVisibility(View.GONE);
        webContainer.setVisibility(View.VISIBLE);
        pageFailed = false;
        errorOverlay.setVisibility(View.GONE);
        updateHostLabel(url);
        if (webView.getUrl() != null && webView.getUrl().equals(url)) {
            webView.reload();
        } else {
            webView.loadUrl(url);
        }
    }

    private void buildWebScreen() {
        webCreated = true;
        webContainer = new FrameLayout(this);
        webContainer.setBackgroundColor(BG);
        root.addView(webContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(BG);
        webContainer.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xFF0D1330);
        bar.setPadding(dp(10), 0, dp(6), 0);
        col.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        statusDot = new View(this);
        statusDot.setBackground(makeRound(OK, 99, 0, 0));
        bar.addView(statusDot, new LinearLayout.LayoutParams(dp(8), dp(8)));

        hostText = text("KK Go", 12, 0xFFB9C3E8, false);
        hostText.setSingleLine(true);
        hostText.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hlp.leftMargin = dp(8);
        hlp.rightMargin = dp(4);
        bar.addView(hostText, hlp);

        // 发现新版本时在顶栏显示醒目角标，使用过程中也能一键升级
        updateBadgeBtn = text("", 11, Color.WHITE, true);
        updateBadgeBtn.setPadding(dp(9), dp(5), dp(9), dp(5));
        updateBadgeBtn.setBackground(makeRound(0xFF4F46E5, 10, 0xFF9B8CFF, 1));
        updateBadgeBtn.setVisibility(View.GONE);
        updateBadgeBtn.setOnClickListener(v -> showUpdateDialog());
        LinearLayout.LayoutParams ubLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ubLp.rightMargin = dp(4);
        bar.addView(updateBadgeBtn, ubLp);

        TextView reload = barBtn("↻");
        reload.setContentDescription("刷新");
        reload.setOnClickListener(v -> {
            pageFailed = false;
            errorOverlay.setVisibility(View.GONE);
            if (webView.getUrl() == null) webView.loadUrl(currentUrl);
            else webView.reload();
        });
        bar.addView(reload);

        TextView attach = barBtn("📎");
        attach.setContentDescription("选择手机文件");
        attach.setOnClickListener(v -> {
            webView.evaluateJavascript(
                    "(function(){try{return !!(window.KKGoMobile && window.KKGoMobile.attach());}catch(e){return false;}})()",
                    value -> {
                        if (!"true".equals(value)) {
                            toast("页面上还没找到附件入口，等加载完成后可点输入框左侧回形针");
                        }
                    });
        });
        bar.addView(attach);

        TextView settings = barBtn("⋮");
        settings.setContentDescription("设置");
        settings.setOnClickListener(v -> {
            if (urlInput != null) urlInput.setText(currentUrl);
            showSetup(false);
            if (webView != null) webView.onPause();
        });
        bar.addView(settings);

        // Thin progress bar
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        progressBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x00000000));
        col.addView(progressBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        // WebView
        webView = createWebView();
        col.addView(webView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Error overlay
        errorOverlay = new LinearLayout(this);
        ((LinearLayout) errorOverlay).setOrientation(LinearLayout.VERTICAL);
        ((LinearLayout) errorOverlay).setGravity(Gravity.CENTER);
        errorOverlay.setBackgroundColor(0xE60A0F24);
        errorOverlay.setPadding(dp(28), dp(28), dp(28), dp(28));
        errorOverlay.setVisibility(View.GONE);
        errorOverlay.setClickable(true);

        TextView errTitle = text("无法连接到 KK Go", 20, TEXT, true);
        errTitle.setGravity(Gravity.CENTER_HORIZONTAL);
        ((LinearLayout) errorOverlay).addView(errTitle);

        errorText = text("", 13, TEXT_DIM, false);
        errorText.setGravity(Gravity.CENTER_HORIZONTAL);
        errorText.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etLp.topMargin = dp(12);
        ((LinearLayout) errorOverlay).addView(errorText, etLp);

        TextView retry = primaryBtn("重新加载");
        retry.setOnClickListener(v -> {
            pageFailed = false;
            errorOverlay.setVisibility(View.GONE);
            boolean local = currentUrl != null && currentUrl.contains("127.0.0.1");
            if (local && !LocalEngine.get(this).isRunning()) {
                startLocalMode(true);
            } else {
                webView.loadUrl(currentUrl);
            }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(180), dp(46));
        rlp.topMargin = dp(20);
        ((LinearLayout) errorOverlay).addView(retry, rlp);

        TextView backSetup = secondaryBtn(MODE_LOCAL.equals(runMode) ? "本机引擎设置" : "修改地址 / 设置");
        backSetup.setOnClickListener(v -> {
            if (urlInput != null) urlInput.setText(currentUrl);
            showSetup(false);
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(180), dp(42));
        blp.topMargin = dp(10);
        ((LinearLayout) errorOverlay).addView(backSetup, blp);

        webContainer.addView(errorOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private WebView createWebView() {
        WebView wv = new WebView(this);
        wv.setBackgroundColor(BG);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setSupportMultipleWindows(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        String ua = s.getUserAgentString();
        if (ua != null && !ua.contains("KKGoMobile")) {
            s.setUserAgentString(ua + " KKGoMobile/2.0");
        }

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(wv, true);

        wv.addJavascriptInterface(new Bridge(), "KKGoNative");

        wv.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                if (progressBar != null) {
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(5);
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (progressBar != null) {
                    progressBar.setProgress(100);
                    progressBar.setVisibility(View.GONE);
                }
                CookieManager.getInstance().flush();
                view.evaluateJavascript(INJECT_JS, null);
                statusDot.setBackground(makeRound(OK, 99, 0, 0));
                hostText.setTextColor(0xFFB9C3E8);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    pageFailed = true;
                    showLoadError(String.valueOf(error != null ? error.getDescription() : "网络错误"));
                }
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse errorResponse) {
                if (request != null && request.isForMainFrame() && errorResponse != null
                        && errorResponse.getStatusCode() >= 500) {
                    pageFailed = true;
                    showLoadError("服务器异常 HTTP " + errorResponse.getStatusCode());
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
                if ("http".equals(scheme) || "https".equals(scheme)) {
                    Uri cur = Uri.parse(currentUrl);
                    boolean sameHost = eq(cur.getHost(), uri.getHost())
                            && ((cur.getPort() == -1 ? defaultPort(cur.getScheme()) : cur.getPort())
                            == (uri.getPort() == -1 ? defaultPort(uri.getScheme()) : uri.getPort()));
                    if (sameHost) return false;
                    openExternal(uri.toString());
                    return true;
                }
                if ("kkgo".equals(scheme)) return true;
                openExternal(uri.toString());
                return true;
            }
        });

        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (progressBar != null) {
                    progressBar.setProgress(newProgress);
                    progressBar.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
                }
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                    filePathCallback = null;
                }
                filePathCallback = callback;
                try {
                    Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                    String[] accepts = params != null ? params.getAcceptTypes() : null;
                    if (accepts != null) {
                        List<String> mimes = new ArrayList<>();
                        for (String a : accepts) {
                            if (a == null) continue;
                            String t = a.trim().toLowerCase(Locale.ROOT);
                            if (t.startsWith(".") ) {
                                // 扩展名通配由系统按 */* 处理，避免误过滤
                                continue;
                            }
                            if (t.contains("/") && !t.equals("*/*")) mimes.add(t);
                        }
                        if (!mimes.isEmpty()) {
                            intent.putExtra(Intent.EXTRA_MIME_TYPES, mimes.toArray(new String[0]));
                        }
                    }
                    boolean multi = params == null || params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE;
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multi);
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    startActivityForResult(Intent.createChooser(intent, "选择手机文件"), REQ_FILE);
                    return true;
                } catch (ActivityNotFoundException e) {
                    filePathCallback = null;
                    toast("系统没有可用的文件选择器");
                    return false;
                }
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                if (request == null) return;
                boolean needsAudio = false;
                for (String r : request.getResources()) {
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) needsAudio = true;
                }
                if (!needsAudio) {
                    request.deny();
                    return;
                }
                if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED) {
                    request.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                } else {
                    pendingPermissionRequest = request;
                    requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_PERM_AUDIO);
                }
            }
        });

        wv.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition,
                                        String mimetype, long contentLength) {
                handleDownload(url, userAgent, contentDisposition, mimetype);
            }
        });

        wv.setOnLongClickListener(v -> false);
        return wv;
    }

    private void showLoadError(String reason) {
        if (errorOverlay == null) return;
        statusDot.setBackground(makeRound(WARN, 99, 0, 0));
        hostText.setTextColor(WARN);
        boolean local = currentUrl != null && (currentUrl.contains("127.0.0.1") || currentUrl.contains("localhost"));
        if (local) {
            errorText.setText(reason + "\n\n本机引擎排查：\n· 首次启动需要解压约 1.5 GB 运行时，请保持前台并确认存储充足\n"
                    + "· 点右上角「⋮」回到设置 → 查看引擎日志，可看到 proot / DSH 的完整输出\n"
                    + "· 回到设置点「重试启动」可重新拉起本机引擎\n\n当前地址：" + currentUrl);
        } else {
            errorText.setText(reason + "\n\n请确认：\n· 电脑端 KK Go 正在运行且已开启手机访问\n· 手机和电脑网络互通\n· 地址与 token 为最新\n\n当前地址：" + currentUrl);
        }
        errorOverlay.setVisibility(View.VISIBLE);
    }

    private void updateHostLabel(String url) {
        try {
            Uri u = Uri.parse(url);
            String host = u.getHost();
            int port = u.getPort();
            if ("127.0.0.1".equals(host) || "localhost".equals(host)) {
                hostText.setText("本机引擎" + (port > 0 ? " · :" + port : ""));
            } else {
                hostText.setText((host == null ? "KK Go" : host) + (port > 0 ? ":" + port : ""));
            }
        } catch (Exception e) {
            hostText.setText("KK Go");
        }
    }

    private void handleDownload(String url, String userAgent, String contentDisposition, String mimetype) {
        if (url == null) return;
        try {
            if (url.startsWith("data:")) {
                int comma = url.indexOf(',');
                if (comma > 0) {
                    String head = url.substring(5, comma);
                    String mime = head.split(";")[0];
                    String payload = url.substring(comma + 1);
                    byte[] bytes = head.contains(";base64") ? Base64.decode(payload, Base64.DEFAULT)
                            : Uri.decode(payload).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    String name = "kkgo-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date())
                            + (mime.contains("png") ? ".png" : mime.contains("jpeg") ? ".jpg" : ".bin");
                    saveBytes(name, mime, bytes);
                }
                return;
            }
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                openExternal(url);
                return;
            }
            String fileName = sanitizeName(URLUtil.guessFileName(url, contentDisposition, mimetype));
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
            req.addRequestHeader("User-Agent", userAgent == null ? "KKGoMobile/1.0" : userAgent);
            String cookie = CookieManager.getInstance().getCookie(url);
            if (cookie != null && !cookie.isEmpty()) req.addRequestHeader("Cookie", cookie);
            if (mimetype != null && !mimetype.isEmpty()) req.setMimeType(mimetype);
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "KKGo/" + fileName);
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            dm.enqueue(req);
            toast("开始下载：" + fileName + "（保存到 下载/KKGo）");
        } catch (Exception e) {
            toast("下载失败：" + shortErr(e));
        }
    }

    // ---------------------------------------------------------------------
    // 版本与更新（App 自更新：检查 GitHub Release → 下载 APK → SHA-256 校验 → 调起系统安装）
    // ---------------------------------------------------------------------

    private void registerUpdateDownloadReceiver() {
        if (updateDownloadReceiver != null) return;
        updateDownloadReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                try {
                    if (intent == null || !DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) return;
                    long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                    long saved = prefs.getLong(KEY_UPDATE_DL_ID, -1);
                    if (id > 0 && id == saved) {
                        activeUpdateDownloadId = id;
                        finalizeUpdateDownload(id);
                    }
                } catch (Exception ignored) {
                }
            }
        };
        IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(updateDownloadReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(updateDownloadReceiver, filter);
            }
        } catch (Exception ignored) {
        }
    }

    private void unregisterUpdateDownloadReceiver() {
        if (updateDownloadReceiver != null) {
            try {
                unregisterReceiver(updateDownloadReceiver);
            } catch (Exception ignored) {
            }
            updateDownloadReceiver = null;
        }
    }

    private void cleanupUpdatePoll() {
        if (updatePollRunnable != null) {
            try {
                ui.removeCallbacks(updatePollRunnable);
            } catch (Exception ignored) {
            }
            updatePollRunnable = null;
        }
    }

    private boolean isUpdateDownloadBusy() {
        return activeUpdateDownloadId > 0 || prefs.getLong(KEY_UPDATE_DL_ID, -1) > 0;
    }

    private void clearUpdateDownloadPrefs() {
        try {
            prefs.edit().remove(KEY_UPDATE_DL_ID).remove(KEY_UPDATE_DL_VERSION)
                    .remove(KEY_UPDATE_DL_NAME).remove(KEY_UPDATE_DL_SHA).remove(KEY_UPDATE_DL_SHA256)
                    .remove(KEY_UPDATE_DL_URLS).remove(KEY_UPDATE_DL_URL_IDX).remove(KEY_UPDATE_DL_SIZE).apply();
        } catch (Exception ignored) {
        }
    }

    private long[] queryDownload(long id) {
        DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        if (dm == null || id <= 0) return null;
        Cursor c = null;
        try {
            c = dm.query(new DownloadManager.Query().setFilterById(id));
            if (c == null || !c.moveToFirst()) return null;
            return new long[]{
                    c.getInt(c.getColumnIndex(DownloadManager.COLUMN_STATUS)),
                    c.getInt(c.getColumnIndex(DownloadManager.COLUMN_REASON)),
                    c.getLong(c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                    c.getLong(c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            };
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void checkForUpdates(boolean manual) {
        if (isFinishing() || isDestroyed()) return;
        if (updateChecking) {
            if (manual) toast("正在检查更新，请稍候…");
            return;
        }
        updateChecking = true;
        if (updateCheckBtn != null) {
            updateCheckBtn.setEnabled(false);
            updateCheckBtn.setAlpha(0.6f);
            updateCheckBtn.setText("检查中…");
        }
        if (manual && updateStatus != null) {
            updateStatus.setTextColor(TEXT_DIM);
            updateStatus.setText("正在连接 GitHub 检查最新版本…");
        }
        if (manual && updateTopBtn != null) {
            boolean hasKnownNew = latestUpdate != null && AppUpdateManager.isNewer(latestUpdate.mobileVersion, APP_VERSION);
            if (!hasKnownNew) updateTopBtn.setText("检查中…");
        }
        new Thread(() -> {
            try {
                final AppUpdateManager.UpdateInfo info = AppUpdateManager.fetchLatest(this, APP_VERSION);
                runOnUiThread(() -> applyUpdateCheckResult(info, null, manual));
            } catch (Exception e) {
                final String err = AppUpdateManager.shortErr(e);
                runOnUiThread(() -> applyUpdateCheckResult(null, err, manual));
            }
        }, "kkgo-update-check").start();
    }

    private void applyUpdateCheckResult(AppUpdateManager.UpdateInfo info, String error, boolean manual) {
        if (isFinishing() || isDestroyed()) return;
        updateChecking = false;
        if (updateCheckBtn != null) {
            updateCheckBtn.setEnabled(true);
            updateCheckBtn.setAlpha(1f);
            updateCheckBtn.setText("检查更新");
        }
        if (info == null) {
            if (updateTopBtn != null && (latestUpdate == null || !AppUpdateManager.isNewer(latestUpdate.mobileVersion, APP_VERSION))) {
                updateTopBtn.setText("⟳ 检查更新");
            }
            if (manual) {
                if (updateStatus != null) {
                    updateStatus.setTextColor(WARN);
                    updateStatus.setText("检查更新失败：" + error + "。请检查网络后重试，或打开发布页手动下载。");
                }
                if (updateCheckBtn != null) updateCheckBtn.setAlpha(1f);
                toast("检查更新失败：" + error);
                showUpdateErrorDialog(error);
            } else if (latestUpdate == null && updateStatus != null) {
                updateStatus.setTextColor(TEXT_DIM);
                updateStatus.setText("当前版本 v" + APP_VERSION + " · 暂未连上 GitHub（可稍后点「检查更新」重试，或打开发布页）。");
            }
            return;
        }
        latestUpdate = info;
        prefs.edit().putLong(KEY_UPDATE_LAST_CHECK, System.currentTimeMillis()).apply();
        boolean newer = AppUpdateManager.isNewer(info.mobileVersion, APP_VERSION);
        if (newer) {
            if (updateTopBtn != null) {
                updateTopBtn.setText("发现新版本 v" + info.mobileVersion);
                updateTopBtn.setTextColor(Color.WHITE);
                updateTopBtn.setBackground(makeRound(0xFF3A2F9E, 10, 0xFF8A7BFF, 1));
            }
            if (updateBadgeBtn != null) {
                updateBadgeBtn.setText("新版本 v" + info.mobileVersion);
                updateBadgeBtn.setVisibility(View.VISIBLE);
            }
            if (updateStatus != null) {
                updateStatus.setTextColor(0xFFC9D2FF);
                updateStatus.setText("发现新版本 v" + info.mobileVersion + "（当前 v" + APP_VERSION + "）· 安装包 "
                        + AppUpdateManager.formatSize(info.apkSize) + " · " + info.source
                        + "\n点右侧「下载并安装」即可升级，自动 SHA-256 校验，覆盖安装不丢数据。");
            }
            if (updateInstallBtn != null && !isUpdateDownloadBusy()) {
                updateInstallBtn.setEnabled(true);
                updateInstallBtn.setAlpha(1f);
                updateInstallBtn.setText("下载并安装 v" + info.mobileVersion);
            }
            String prompted = prefs.getString(KEY_UPDATE_PROMPTED, "");
            if (manual || !info.mobileVersion.equals(prompted)) {
                if (!manual) prefs.edit().putString(KEY_UPDATE_PROMPTED, info.mobileVersion).apply();
                showUpdateDialog();
            }
        } else {
            if (updateTopBtn != null) {
                updateTopBtn.setText("⟳ 检查更新");
                updateTopBtn.setTextColor(0xFFC7D0F2);
                updateTopBtn.setBackground(makeRound(0xFF1A2350, 10, STROKE, 1));
            }
            if (updateBadgeBtn != null) updateBadgeBtn.setVisibility(View.GONE);
            if (updateStatus != null) {
                updateStatus.setTextColor(TEXT_DIM);
                updateStatus.setText("当前已是最新版本 v" + APP_VERSION + "（GitHub 最新手机版 v" + info.mobileVersion + " · " + info.source + "）");
            }
            if (updateInstallBtn != null && !isUpdateDownloadBusy()) {
                updateInstallBtn.setEnabled(false);
                updateInstallBtn.setAlpha(0.45f);
                updateInstallBtn.setText("已是最新版本");
            }
            if (manual) showLatestDialog(info);
        }
    }

    private void showLatestDialog(AppUpdateManager.UpdateInfo info) {
        new AlertDialog.Builder(this)
                .setTitle("已是最新版本")
                .setMessage("当前版本：v" + APP_VERSION + "\nGitHub 最新手机版：v" + info.mobileVersion
                        + "\n检查通道：" + info.source + "\n\n你已经在使用最新版本，无需更新。")
                .setPositiveButton("知道了", null)
                .setNeutralButton("打开发布页", (d, w) -> openReleasePage())
                .show();
    }

    private void showUpdateErrorDialog(String err) {
        new AlertDialog.Builder(this)
                .setTitle("检查更新失败")
                .setMessage("无法连接 GitHub 更新服务：\n" + err + "\n\n请检查网络后重试；也可以打开发布页用浏览器手动下载安装。")
                .setPositiveButton("重试", (d, w) -> checkForUpdates(true))
                .setNegativeButton("关闭", null)
                .setNeutralButton("打开发布页", (d, w) -> openReleasePage())
                .show();
    }

    private void openReleasePage() {
        String url = latestUpdate != null && !TextUtils.isEmpty(latestUpdate.pageUrl)
                ? latestUpdate.pageUrl : AppUpdateManager.RELEASES_PAGE;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast("无法打开浏览器，请手动访问：" + url);
        }
    }

    private void showUpdateDialog() {
        if (latestUpdate == null) {
            checkForUpdates(true);
            return;
        }
        final AppUpdateManager.UpdateInfo info = latestUpdate;
        if (!AppUpdateManager.isNewer(info.mobileVersion, APP_VERSION)) {
            showLatestDialog(info);
            return;
        }
        String notes = info.notes == null ? "" : info.notes.trim();
        if (notes.length() > 2200) notes = notes.substring(0, 2200) + "\n…（完整说明请打开发布页查看）";
        if (notes.isEmpty()) notes = "（该版本未附带更新说明，可打开发布页查看）";
        StringBuilder sb = new StringBuilder();
        sb.append("当前版本：v").append(APP_VERSION).append("\n");
        sb.append("最新版本：v").append(info.mobileVersion);
        if (!TextUtils.isEmpty(info.tag)) sb.append("（Release ").append(info.tag).append("）");
        sb.append("\n安装包：").append(info.apkName);
        if (info.apkSize > 0) sb.append("（").append(AppUpdateManager.formatSize(info.apkSize)).append("）");
        sb.append("\n更新通道：").append(info.source);
        sb.append("\n\n更新说明：\n").append(notes);
        new AlertDialog.Builder(this)
                .setTitle("发现新版本 v" + info.mobileVersion)
                .setMessage(sb.toString())
                .setPositiveButton("立即更新", (d, w) -> startUpdateFlow())
                .setNegativeButton("稍后再说", null)
                .setNeutralButton("打开发布页", (d, w) -> openReleasePage())
                .show();
    }

    private void startUpdateFlow() {
        if (latestUpdate == null || !AppUpdateManager.isNewer(latestUpdate.mobileVersion, APP_VERSION)) {
            checkForUpdates(true);
            return;
        }
        if (isUpdateDownloadBusy()) {
            toast("更新包正在下载或校验中，请稍候…");
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            pendingInstallPermission = true;
            toast("请打开「允许来自此来源的应用」，返回后自动开始下载更新");
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName()));
                startActivityForResult(i, REQ_INSTALL_PACKAGES);
            } catch (Exception e) {
                pendingInstallPermission = false;
                toast("无法打开安装权限设置，请手动允许后重试");
                openAppDetailsSettings();
            }
            return;
        }
        startApkDownload();
    }

    private void startApkDownload() {
        final AppUpdateManager.UpdateInfo info = latestUpdate;
        if (info == null) {
            checkForUpdates(true);
            return;
        }
        if (!AppUpdateManager.isNewer(info.mobileVersion, APP_VERSION)) {
            toast("当前已是最新版本");
            return;
        }
        if (TextUtils.isEmpty(info.apkUrl)) {
            toast("没有可用的安装包地址，已打开发布页");
            openReleasePage();
            return;
        }
        ensureNotificationPermission();
        cleanupUpdatePoll();
        List<String> candidates = AppUpdateManager.downloadCandidates(info.apkUrl);
        if (candidates.isEmpty()) {
            toast("没有可用的安装包地址，已打开发布页");
            openReleasePage();
            return;
        }
        String err = enqueueUpdateFrom(candidates, 0, info.mobileVersion, info.apkName,
                info.shaUrl == null ? "" : info.shaUrl, info.sha256 == null ? "" : info.sha256, info.apkSize);
        if (err != null) {
            toast("启动下载失败：" + err + "，已打开发布页");
            openReleasePage();
        }
    }

    /**
     * 尝试从 urls[startIdx..] 依次加入系统 DownloadManager 队列：
     * 直连 GitHub 失败（HTTP/网络/被拦）时自动换 gh-proxy / ghproxy 镜像，最后统一 SHA-256 校验。
     */
    private String enqueueUpdateFrom(List<String> urls, int startIdx, String ver, String apkName,
                                     String shaUrl, String sha256, long size) {
        DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        if (dm == null) return "系统下载服务不可用";
        String lastErr = "";
        for (int idx = startIdx; idx < urls.size(); idx++) {
            try {
                long old = prefs.getLong(KEY_UPDATE_DL_ID, -1);
                if (old > 0) {
                    try {
                        dm.remove(old);
                    } catch (Exception ignored) {
                    }
                }
                File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                if (dir != null) {
                    File oldFile = new File(dir, apkName);
                    if (oldFile.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        oldFile.delete();
                    }
                }
                DownloadManager.Request req = new DownloadManager.Request(Uri.parse(urls.get(idx)));
                req.setTitle("KK Go 手机版 v" + ver + (idx > 0 ? "（备用通道）" : ""));
                req.setDescription("正在下载安装包 · " + apkName);
                req.setMimeType("application/vnd.android.package-archive");
                req.addRequestHeader("User-Agent", "KKGoMobile/" + APP_VERSION);
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                req.setAllowedOverMetered(true);
                req.setAllowedOverRoaming(true);
                req.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, apkName);
                long id = dm.enqueue(req);
                activeUpdateDownloadId = id;
                updateDownloadHandledId = -1;
                prefs.edit()
                        .putLong(KEY_UPDATE_DL_ID, id)
                        .putString(KEY_UPDATE_DL_VERSION, ver)
                        .putString(KEY_UPDATE_DL_NAME, apkName)
                        .putString(KEY_UPDATE_DL_SHA, shaUrl == null ? "" : shaUrl)
                        .putString(KEY_UPDATE_DL_SHA256, sha256 == null ? "" : sha256)
                        .putString(KEY_UPDATE_DL_URLS, TextUtils.join("\n", urls))
                        .putInt(KEY_UPDATE_DL_URL_IDX, idx)
                        .putLong(KEY_UPDATE_DL_SIZE, size)
                        .apply();
                if (updateInstallBtn != null) {
                    updateInstallBtn.setEnabled(false);
                    updateInstallBtn.setAlpha(0.6f);
                    updateInstallBtn.setText("下载中…");
                }
                if (updateCheckBtn != null) updateCheckBtn.setEnabled(false);
                if (updateStatus != null) {
                    updateStatus.setTextColor(0xFFC9D2FF);
                    updateStatus.setText((idx == 0 ? "已开始下载 " : "已自动切换备用通道 " + (idx + 1) + "/" + urls.size() + " 继续下载 ")
                            + apkName + "（" + AppUpdateManager.formatSize(size) + "）…\n"
                            + "下载完成后会自动校验 SHA-256 并调起系统安装器，可切到后台等待。");
                }
                toast(idx == 0 ? ("开始下载 v" + ver + "，完成后自动弹出安装") : "已切换备用通道继续下载更新包");
                pollUpdateDownload(id);
                return null;
            } catch (Exception e) {
                lastErr = AppUpdateManager.shortErr(e);
            }
        }
        return lastErr.isEmpty() ? "没有可用下载通道" : lastErr;
    }

    private void pollUpdateDownload(final long id) {
        cleanupUpdatePoll();
        updatePollRunnable = new Runnable() {
            private void scheduleNext() {
                if (updatePollRunnable == this) {
                    ui.postDelayed(this, 700);
                }
            }

            @Override
            public void run() {
                if (isFinishing() || isDestroyed()) return;
                long saved = prefs.getLong(KEY_UPDATE_DL_ID, -1);
                if (saved != id) return;
                long[] q = queryDownload(id);
                if (q == null) {
                    scheduleNext();
                    return;
                }
                int status = (int) q[0];
                long done = q[2];
                long total = q[3];
                if (status == DownloadManager.STATUS_SUCCESSFUL || status == DownloadManager.STATUS_FAILED) {
                    finalizeUpdateDownload(id);
                    return;
                }
                int pct = total > 0 ? (int) Math.min(100, done * 100 / total) : 0;
                if (updateStatus != null) {
                    updateStatus.setTextColor(0xFFC9D2FF);
                    updateStatus.setText("正在下载 " + prefs.getString(KEY_UPDATE_DL_NAME, "更新包") + "  " + pct + "%  ("
                            + AppUpdateManager.formatSize(done) + " / " + AppUpdateManager.formatSize(total)
                            + ")\n下载完成后会自动校验 SHA-256 并调起系统安装器。");
                }
                if (updateInstallBtn != null) updateInstallBtn.setText("下载中 " + pct + "%");
                scheduleNext();
            }
        };
        ui.post(updatePollRunnable);
    }

    private void finalizeUpdateDownload(final long id) {
        if (id <= 0 || isFinishing() || isDestroyed()) return;
        if (updateDownloadHandledId == id) return;
        updateDownloadHandledId = id;
        cleanupUpdatePoll();
        activeUpdateDownloadId = id;
        long[] q = queryDownload(id);
        if (q == null) {
            updateDownloadHandledId = -1;
            return;
        }
        int status = (int) q[0];
        int reason = (int) q[1];
        if (status == DownloadManager.STATUS_RUNNING || status == DownloadManager.STATUS_PENDING
                || status == DownloadManager.STATUS_PAUSED) {
            updateDownloadHandledId = -1;
            pollUpdateDownload(id);
            return;
        }
        if (status != DownloadManager.STATUS_SUCCESSFUL) {
            String reasonText = downloadFailReason(reason);
            // 直连 GitHub 失败时自动切换下一个镜像通道（gh-proxy / ghproxy），都失败才报错
            String savedUrls = prefs.getString(KEY_UPDATE_DL_URLS, "");
            int savedIdx = prefs.getInt(KEY_UPDATE_DL_URL_IDX, 0);
            String savedVer = prefs.getString(KEY_UPDATE_DL_VERSION, "");
            String savedName = prefs.getString(KEY_UPDATE_DL_NAME, "");
            String savedShaUrl = prefs.getString(KEY_UPDATE_DL_SHA, "");
            String savedSha256 = prefs.getString(KEY_UPDATE_DL_SHA256, "");
            long savedSize = prefs.getLong(KEY_UPDATE_DL_SIZE, 0);
            List<String> urls = new ArrayList<>();
            if (!TextUtils.isEmpty(savedUrls)) {
                for (String u : savedUrls.split("\n")) {
                    if (!TextUtils.isEmpty(u.trim())) urls.add(u.trim());
                }
            }
            if (savedIdx + 1 < urls.size() && !TextUtils.isEmpty(savedName)) {
                updateDownloadHandledId = -1;
                String retryErr = enqueueUpdateFrom(urls, savedIdx + 1, savedVer, savedName,
                        savedShaUrl, savedSha256, savedSize);
                if (retryErr == null) {
                    return;
                }
                reasonText = reasonText + "；备用通道也不可用：" + retryErr;
            }
            clearUpdateDownloadPrefs();
            activeUpdateDownloadId = -1;
            updateDownloadHandledId = -1;
            if (updateStatus != null) {
                updateStatus.setTextColor(WARN);
                updateStatus.setText("下载失败：" + reasonText + "。可点右侧按钮重试，或打开发布页手动下载。");
            }
            if (updateInstallBtn != null) {
                updateInstallBtn.setEnabled(true);
                updateInstallBtn.setAlpha(1f);
                updateInstallBtn.setText("重试下载 v" + (latestUpdate != null ? latestUpdate.mobileVersion : ""));
            }
            if (updateCheckBtn != null) updateCheckBtn.setEnabled(true);
            toast("更新包下载失败：" + reasonText);
            return;
        }

        final String apkName = prefs.getString(KEY_UPDATE_DL_NAME, "");
        final String shaUrl = prefs.getString(KEY_UPDATE_DL_SHA, "");
        final String knownSha256 = prefs.getString(KEY_UPDATE_DL_SHA256, "");
        final String ver = prefs.getString(KEY_UPDATE_DL_VERSION, "");
        if (updateStatus != null) {
            updateStatus.setTextColor(0xFFC9D2FF);
            updateStatus.setText("下载完成，正在进行 SHA-256 完整性校验…");
        }
        if (updateInstallBtn != null) updateInstallBtn.setText("正在校验安装包…");
        if (updateCheckBtn != null) updateCheckBtn.setEnabled(false);
        new Thread(() -> {
            String fail = null;
            File apk = null;
            String actualSha = "";
            String expectSha = "";
            try {
                File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                if (dir == null) dir = getFilesDir();
                apk = new File(dir, apkName);
                if (!apk.exists() || apk.length() < 1024 * 1024) throw new IOException("安装包文件不完整");
                expectSha = !TextUtils.isEmpty(knownSha256) ? knownSha256 : AppUpdateManager.fetchExpectedSha(shaUrl);
                if (!TextUtils.isEmpty(expectSha)) {
                    actualSha = AppUpdateManager.sha256(apk);
                    if (!expectSha.equalsIgnoreCase(actualSha)) {
                        throw new IOException("SHA-256 校验失败（安装包可能损坏）");
                    }
                }
            } catch (Exception e) {
                fail = AppUpdateManager.shortErr(e);
            }
            final String err = fail;
            final File apkFile = apk;
            final String verifiedSha = actualSha;
            final boolean hashVerified = !TextUtils.isEmpty(expectSha) && !TextUtils.isEmpty(actualSha);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (err != null) {
                    try {
                        if (apkFile != null) {
                            //noinspection ResultOfMethodCallIgnored
                            apkFile.delete();
                        }
                    } catch (Exception ignored) {
                    }
                    clearUpdateDownloadPrefs();
                    activeUpdateDownloadId = -1;
                    updateDownloadHandledId = -1;
                    if (updateStatus != null) {
                        updateStatus.setTextColor(WARN);
                        updateStatus.setText("更新校验失败：" + err + "。已清理损坏文件，请点右侧按钮重新下载。");
                    }
                    if (updateInstallBtn != null) {
                        updateInstallBtn.setEnabled(true);
                        updateInstallBtn.setAlpha(1f);
                        updateInstallBtn.setText("重试下载 v" + ver);
                    }
                    if (updateCheckBtn != null) updateCheckBtn.setEnabled(true);
                    toast("更新包校验失败：" + err);
                    return;
                }
                if (updateStatus != null) {
                    updateStatus.setTextColor(OK);
                    updateStatus.setText(hashVerified
                            ? "安装包 SHA-256 校验通过 ✓ 正在打开系统安装器，按提示完成覆盖安装即可（数据不丢失）。\nSHA-256: " + verifiedSha
                            : "安装包已下载完成（未获取到校验文件，已跳过哈希校验），正在打开系统安装器…");
                }
                if (updateInstallBtn != null) updateInstallBtn.setText("打开系统安装器…");
                launchApkInstaller(id, apkName, ver);
            });
        }, "kkgo-update-verify").start();
    }

    private String downloadFailReason(int reason) {
        int code = Math.abs(reason);
        switch (code) {
            case 1001: return "文件已存在（1001）";
            case 1004: return "网络或下载地址错误（1004）";
            case 1006: return "手机存储空间不足（1006）";
            case 1007: return "存储卡不可用（1007）";
            case 1008: return "网络中断，无法继续下载（1008）";
            case 1009: return "无法写入下载目录（1009）";
            case 1010: return "下载地址被拒绝（1010）";
            default: return "原因码 " + reason;
        }
    }

    private void launchApkInstaller(long id, String apkName, String ver) {
        DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        Uri uri = null;
        try {
            // 优先用 KK Go 自带 ApkProvider（exported=false + 临时授予读权限），
            // 避免 Android 10+ 上 FileUriExposedException 以及部分 ROM 对 DownloadManager URI 的限制。
            File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir == null) dir = getFilesDir();
            File apkFile = dir == null ? null : new File(dir, apkName);
            if (apkFile != null && apkFile.exists()) {
                uri = ApkProvider.uriFor(apkName);
            }
            if (uri == null && dm != null) uri = dm.getUriForDownloadedFile(id);
        } catch (Exception ignored) {
        }
        try {
            if (uri == null) throw new IOException("系统未返回安装包 URI");
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(uri, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(install);
            clearUpdateDownloadPrefs();
            activeUpdateDownloadId = -1;
            if (updateInstallBtn != null) {
                updateInstallBtn.setEnabled(true);
                updateInstallBtn.setAlpha(1f);
                updateInstallBtn.setText("重新下载 v" + ver);
            }
            if (updateCheckBtn != null) updateCheckBtn.setEnabled(true);
            toast("已打开系统安装器，按提示完成安装（覆盖安装不丢数据）");
        } catch (Exception e) {
            if (updateStatus != null) {
                updateStatus.setTextColor(WARN);
                updateStatus.setText("无法自动调起系统安装器：" + AppUpdateManager.shortErr(e)
                        + "。安装包已下载，可点「下载并安装」重试，或打开发布页用浏览器下载。");
            }
            if (updateInstallBtn != null) {
                updateInstallBtn.setEnabled(true);
                updateInstallBtn.setAlpha(1f);
                updateInstallBtn.setText("重试下载 v" + ver);
            }
            if (updateCheckBtn != null) updateCheckBtn.setEnabled(true);
            clearUpdateDownloadPrefs();
            activeUpdateDownloadId = -1;
            updateDownloadHandledId = -1;
            toast("无法调起系统安装器，已打开发布页供手动下载");
            openReleasePage();
        }
    }

    /** App 被切到后台/重建后回到前台：恢复下载进度展示，或完成之前已下载好的更新包安装。 */
    private void resumeUpdateDownloadState() {
        long id = prefs.getLong(KEY_UPDATE_DL_ID, -1);
        if (id <= 0) return;
        long[] q = queryDownload(id);
        if (q == null) {
            clearUpdateDownloadPrefs();
            activeUpdateDownloadId = -1;
            updateDownloadHandledId = -1;
            return;
        }
        int status = (int) q[0];
        if (status == DownloadManager.STATUS_RUNNING || status == DownloadManager.STATUS_PENDING
                || status == DownloadManager.STATUS_PAUSED) {
            activeUpdateDownloadId = id;
            if (updateCheckBtn != null) updateCheckBtn.setEnabled(false);
            if (updateInstallBtn != null) {
                updateInstallBtn.setEnabled(false);
                updateInstallBtn.setAlpha(0.6f);
                updateInstallBtn.setText("下载中…");
            }
            pollUpdateDownload(id);
        } else if (status == DownloadManager.STATUS_SUCCESSFUL) {
            activeUpdateDownloadId = id;
            finalizeUpdateDownload(id);
        } else if (status == DownloadManager.STATUS_FAILED) {
            activeUpdateDownloadId = id;
            updateDownloadHandledId = -1;
            finalizeUpdateDownload(id);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_INSTALL_PACKAGES) {
            // 实际处理放在 onResume（系统设置页返回时 onResume 一定会先于/伴随回调触发）
            return;
        }
        if (requestCode == REQ_ALL_FILES) {
            if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) {
                toast("已获得文件访问权限；重启本机引擎后生效（点「重试启动」或重新打开本机模式）");
            }
        }
        if (requestCode == REQ_FILE) {
            if (filePathCallback == null) return;
            Uri[] results = null;
            if (resultCode == RESULT_OK && data != null) {
                ClipData clip = data.getClipData();
                if (clip != null && clip.getItemCount() > 0) {
                    results = new Uri[clip.getItemCount()];
                    for (int i = 0; i < clip.getItemCount(); i++) {
                        results[i] = clip.getItemAt(i).getUri();
                    }
                } else if (data.getData() != null) {
                    results = new Uri[]{data.getData()};
                }
            }
            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERM_AUDIO && pendingPermissionRequest != null) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            try {
                if (granted) {
                    pendingPermissionRequest.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                } else {
                    pendingPermissionRequest.deny();
                    toast("没有麦克风权限，语音输入不可用");
                }
            } catch (Exception ignored) {
            }
            pendingPermissionRequest = null;
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (webView != null) {
            webView.onPause();
            CookieManager.getInstance().flush();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null && webContainer != null && webContainer.getVisibility() == View.VISIBLE) {
            webView.onResume();
        }
        // 从「安装未知应用」系统设置页返回：已授权则自动开始下载更新包
        if (pendingInstallPermission) {
            pendingInstallPermission = false;
            boolean canInstall = Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls();
            if (canInstall && latestUpdate != null) {
                toast("已允许安装更新，开始下载…");
                ui.postDelayed(this::startApkDownload, 350);
            } else {
                toast("尚未允许「安装未知应用」，无法自动安装更新包");
            }
        }
        resumeUpdateDownloadState();
        // 从系统设置返回后刷新本机引擎状态（例如刚授权完文件访问）
        if (setupView != null && setupView.getVisibility() == View.VISIBLE && MODE_LOCAL.equals(runMode)) {
            LocalEngine eng = LocalEngine.get(this);
            if (eng.isRunning() && !TextUtils.isEmpty(eng.getReadyUrl())) {
                localStarting = false;
                if (localProgress != null) localProgress.setVisibility(View.GONE);
                if (localStatus != null) {
                    localStatus.setText("本机引擎已就绪 ✓");
                    localStatus.setTextColor(OK);
                }
                if (localBtn != null) localBtn.setText("进入本机 KK Go");
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (webContainer != null && webContainer.getVisibility() == View.VISIBLE) {
            if (webView != null && webView.canGoBack()) {
                webView.goBack();
                return;
            }
            if (setupView != null) {
                if (urlInput != null) urlInput.setText(currentUrl);
                showSetup(false);
                return;
            }
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        cleanupUpdatePoll();
        unregisterUpdateDownloadReceiver();
        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(null);
            filePathCallback = null;
        }
        if (webView != null) {
            try {
                webView.stopLoading();
                webView.removeJavascriptInterface("KKGoNative");
                webView.destroy();
            } catch (Exception ignored) {
            }
            webView = null;
        }
        // 退出/划掉界面时不停止本机引擎：前台服务保活，通知栏可一键停止；重启 App 后自动恢复连接
        try {
            LocalEngine.get(this).attachListener(null);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    // ---------------------------------------------------------------------
    // JS Bridge
    // ---------------------------------------------------------------------

    private class Bridge {
        @JavascriptInterface
        public String getInfo() {
            String model = Build.MANUFACTURER + " " + Build.MODEL;
            String ver = APP_VERSION;
            try {
                String pv = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                if (!TextUtils.isEmpty(pv)) ver = pv;
            } catch (Exception ignored) {
            }
            return "{\"platform\":\"android\",\"model\":\"" + esc(model) + "\",\"sdk\":" + Build.VERSION.SDK_INT
                    + ",\"app\":\"KKGoMobile\",\"version\":\"" + esc(ver) + "\",\"mode\":\"" + esc(runMode) + "\"}";
        }

        @JavascriptInterface
        public void toast(String msg) {
            ui.post(() -> Toast.makeText(MainActivity.this, safe(msg), Toast.LENGTH_SHORT).show());
        }

        @JavascriptInterface
        public void copyText(String text) {
            ui.post(() -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("KK Go", safe(text)));
                    Toast.makeText(MainActivity.this, "已复制到剪贴板", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void shareText(String text, String title) {
            ui.post(() -> {
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, safe(text));
                if (!TextUtils.isEmpty(title)) send.putExtra(Intent.EXTRA_SUBJECT, title);
                try {
                    startActivity(Intent.createChooser(send, "分享 KK Go 内容"));
                } catch (Exception e) {
                    toast("没有可用的分享应用");
                }
            });
        }

        @JavascriptInterface
        public void vibrate(int ms) {
            try {
                Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                if (v != null && v.hasVibrator()) {
                    int dur = Math.max(10, Math.min(ms <= 0 ? 30 : ms, 300));
                    v.vibrate(VibrationEffect.createOneShot(dur, VibrationEffect.DEFAULT_AMPLITUDE));
                }
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public void saveFile(String name, String mime, String base64) {
            try {
                if (base64 == null) {
                    toast("保存失败：文件内容为空");
                    return;
                }
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                if (bytes.length > MAX_BRIDGE_SAVE_BYTES) {
                    toast("文件超过 64MB，暂不支持通过此通道保存");
                    return;
                }
                saveBytes(sanitizeName(name), TextUtils.isEmpty(mime) ? "application/octet-stream" : mime, bytes);
            } catch (Exception e) {
                toast("保存失败：" + shortErr(e));
            }
        }

        @JavascriptInterface
        public void openExternal(String url) {
            ui.post(() -> MainActivity.this.openExternal(url));
        }
    }

    private void saveBytes(String name, String mime, byte[] bytes) {
        String fixedName = sanitizeName(name);
        try {
            ContentResolver cr = getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, fixedName);
            values.put(MediaStore.Downloads.MIME_TYPE, mime);
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/KKGo");
            values.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                ui.post(() -> toast("保存失败：无法写入下载目录"));
                return;
            }
            try (OutputStream os = cr.openOutputStream(uri)) {
                if (os == null) throw new IOException("openOutputStream null");
                os.write(bytes);
            }
            values.clear();
            values.put(MediaStore.Downloads.IS_PENDING, 0);
            cr.update(uri, values, null, null);
            ui.post(() -> Toast.makeText(MainActivity.this,
                    "已保存到 下载/KKGo/" + fixedName, Toast.LENGTH_LONG).show());
        } catch (Exception e) {
            ui.post(() -> toast("保存失败：" + shortErr(e)));
        }
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private void openExternal(String url) {
        if (TextUtils.isEmpty(url)) return;
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast("无法打开链接：" + url);
        }
    }

    private String normalizeUrl(String raw, String token) {
        String u = raw.trim();
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            u = "http://" + u;
        }
        if (!TextUtils.isEmpty(token)) {
            if (!u.contains("token=")) {
                u += (u.contains("?") ? "&" : "?") + "token=" + Uri.encode(token);
            }
        }
        return u;
    }

    private String cleanPastedUrl(String s) {
        String t = s.trim();
        // 常见分享文案里可能夹带中文说明，提取第一个 http(s) 链接
        int idx = t.indexOf("http://");
        if (idx < 0) idx = t.indexOf("https://");
        if (idx > 0) {
            String rest = t.substring(idx);
            int end = rest.length();
            for (int i = 0; i < rest.length(); i++) {
                char c = rest.charAt(i);
                if (Character.isWhitespace(c) || c == '，' || c == '。' || c == '”' || c == '"') {
                    end = i;
                    break;
                }
            }
            t = rest.substring(0, end);
        }
        return t;
    }

    private static int defaultPort(String scheme) {
        return "https".equalsIgnoreCase(scheme) ? 443 : 80;
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equalsIgnoreCase(b);
    }

    private static String sanitizeName(String name) {
        String n = name == null ? "" : name.trim();
        n = n.replace('\\', '_').replace('/', '_').replace(':', '_')
                .replace('*', '_').replace('?', '_').replace('"', '_')
                .replace('<', '_').replace('>', '_').replace('|', '_');
        if (n.isEmpty() || n.equals(".") || n.equals("..")) n = "kkgo-file";
        if (n.length() > 120) {
            int dot = n.lastIndexOf('.');
            String ext = (dot > 0 && n.length() - dot <= 10) ? n.substring(dot) : "";
            n = n.substring(0, 120 - ext.length()) + ext;
        }
        return n;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String shortErr(Exception e) {
        String m = e.getMessage();
        if (m == null || m.isEmpty()) m = e.getClass().getSimpleName();
        return m.length() > 90 ? m.substring(0, 90) : m;
    }

    private void toast(String msg) {
        ui.post(() -> Toast.makeText(this, safe(msg), Toast.LENGTH_SHORT).show());
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setIncludeFontPadding(false);
        return tv;
    }

    private GradientDrawable makeRound(int fill, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }

    private GradientDrawable makeGradient(int[] colors, int angle, int radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        g.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView chip(String label) {
        TextView tv = text(label, 12, 0xFFC7D0F2, false);
        tv.setPadding(dp(11), dp(7), dp(11), dp(7));
        tv.setBackground(makeRound(0xFF1A2350, 10, STROKE, 1));
        tv.setClickable(true);
        return tv;
    }

    private TextView primaryBtn(String label) {
        TextView tv = text(label, 15, Color.WHITE, true);
        tv.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF5566FF, 0xFF8A5CFF});
        g.setCornerRadius(dp(14));
        tv.setBackground(g);
        tv.setClickable(true);
        tv.setElevation(dp(2));
        return tv;
    }

    private TextView secondaryBtn(String label) {
        TextView tv = text(label, 13, 0xFFD5DCFF, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(makeRound(0xFF18214A, 12, 0xFF33407A, 1));
        tv.setClickable(true);
        return tv;
    }

    private TextView barBtn(String label) {
        TextView tv = text(label, 18, 0xFFE4E9FF, false);
        tv.setGravity(Gravity.CENTER);
        tv.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
        tv.setClickable(true);
        return tv;
    }
}