package com.schvinkk.kkgo.mobile;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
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
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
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
import android.os.StatFs;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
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
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    private static final int REQ_CAMERA = 4106;
    private static final int REQ_QR_IMAGE = 4107;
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
    static final String APP_VERSION = "2.14.0";
    private static final int APP_VERSION_CODE = 20;
    private static final int REQ_PICK_FOLDER = 1009;
    private boolean kernelUpdateBusy = false;
    private String kernelPhaseText = "";
    private int kernelPercent = 0;
    private boolean kernelIndeterminate = true;
    private static final long MAX_BRIDGE_SAVE_BYTES = 64L * 1024 * 1024;
    private boolean pendingQrScan = false;
    private boolean clipHintPosted = false;
    private boolean remoteTokenExpanded = false;
    private LinearLayout remoteTokenWrap = null;
    private TextView remoteTokenToggle = null;
    private TextView remoteClipHint = null;
    private String pendingClipUrl = "";
    private static final String KEY_WEB_THEME = "web_theme_enabled";
    private static final String KEY_WEB_TEXT_ZOOM = "web_text_zoom";
    private int webTextZoom = 100;
    private TextView settingsZoomSub;
    private boolean navRailMode = false;
    private LinearLayout navRow;
    private View navLine;
    private View navRailDivider;
    private LinearLayout subPageHeader;
    private static final String KEY_RECENT_URLS = "recent_remote_urls";
    private static final int TAB_CHAT = 0;
    private static final int TAB_ENGINE = 1;
    private static final int TAB_FILES = 2;
    private static final int TAB_SETTINGS = 3;

    // 兼容旧代码的浅色主题语义色（与 KkUi 设计系统一致）
    private static final int BG = KkUi.BG;
    private static final int BG_CARD = KkUi.SURFACE;
    private static final int BG_INPUT = 0xFFF6F8FB;
    private static final int STROKE = KkUi.STROKE;
    private static final int TEXT = KkUi.TEXT;
    private static final int TEXT_DIM = 0xFF566276;
    private static final int ACCENT = KkUi.ACCENT;
    private static final int OK = 0xFF0D9A74;
    private static final int WARN = KkUi.WARN;

    private final Handler ui = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private LinearLayout shellView;
    private FrameLayout tabHost;
    private LinearLayout bottomNav;
    private final LinearLayout[] navItems = new LinearLayout[4];
    private final FrameLayout[] navIconBoxes = new FrameLayout[4];
    private final KkIconView[] navIcons = new KkIconView[4];
    private final TextView[] navLabels = new TextView[4];
    private int currentTab = TAB_CHAT;
    private volatile boolean webActive = false;

    private ScrollView setupView;
    private FrameLayout webContainer;
    private EditText urlInput;
    private EditText tokenInput;
    private TextView connectStatus;
    private LinearLayout remoteRecentWrap;
    private LinearLayout remoteRecentRow;
    private LinearLayout localCard;
    private LinearLayout remoteCard;
    private LinearLayout localModeTab;
    private LinearLayout remoteModeTab;
    private TextView localModeTitle, localModeSub, remoteModeTitle, remoteModeSub;
    private KkIconView localModeIcon, remoteModeIcon;
    private TextView homeStatusPill;
    private TextView localBtn;
    private TextView stopLocalBtn;
    private TextView localStatus;
    private ProgressBar localProgress;
    private TextView localDesc;
    private String runMode = MODE_LOCAL;
    private boolean localStarting = false;
    private WebView webView;
    private ProgressBar progressBar;
    private TextView hostText;
    private View statusDot;
    private View errorOverlay;
    private TextView errorText;

    private SharedPreferences prefs;
    private volatile String currentUrl = "";
    private volatile String webPageUrl = "";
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

    // 引擎中心页
    private ScrollView engineScroll;
    private TextView engStatusPill;
    private TextView engHeadline;
    private TextView engSubline;
    private TextView engPortText;
    private ProgressBar engProgress;
    private TextView engProgressText;
    private TextView engPrimaryBtn;
    private TextView engStopBtn;
    private TextView engLogPreview;
    private TextView engKernelVal, engNodeVal, engPythonVal, engPnpmVal;
    private TextView engCompatVal, engEnvVal;
    private TextView engStorageVal, engFreeVal, engStorageSub;
    private TextView engAccessState, engAccessTrail, engKeepAliveState, engKeepAliveTrail;
    private String enginePhaseText = "";
    private String engineErrorText = "";
    private String engineExitText = "";
    private int enginePercent = 0;
    private boolean engineIndeterminate = true;
    private long cachedRuntimeBytes = -1;
    private long cachedRuntimeAt = 0;
    private long cachedFreeBytes = -1;
    private Runnable engineTicker;
    private boolean activityResumed = false;

    // 文件页
    private ScrollView filesScroll;
    private LinearLayout filesList;
    private TextView filesPathText;
    private TextView filesSummary;
    private LinearLayout filesNewBtn;
    private FrameLayout filesBackBtn;
    private KkIconView filesBackIcon;
    private final LinearLayout[] filesRootTabs = new LinearLayout[4];
    private final TextView[] filesRootLabels = new TextView[4];
    private final ArrayList<File> filesStack = new ArrayList<>();
    private int filesRootKind = 0;
    private boolean filesLoading = false;
    private EditText filesSearchInput;
    private TextView filesSortBtn;
    private String filesQuery = "";
    private int filesSortMode = 0;

    // 设置页
    private ScrollView settingsScroll;
    private LinearLayout settingsModeLocal;
    private LinearLayout settingsModeRemote;
    private TextView settingsModeLocalTitle, settingsModeRemoteTitle, settingsModeLocalSub, settingsModeRemoteSub;
    private KkIconView settingsModeLocalIcon, settingsModeRemoteIcon;
    private FrameLayout settingsThemeSwitch;
    private View settingsThemeThumb;
    private TextView settingsThemeState;
    private TextView settingsVersionPill;
    private TextView settingsStorageSummary;

    private boolean webThemeEnabled = true;
    private String themeCss = null;
    private String logoDataUrl = null;

    // 子页面（数据与备份 / 快捷终端 / 启动诊断）
    private FrameLayout subPageHost;
    private TextView subPageTitle;
    private ScrollView subPageScroll;
    private FrameLayout subPageBottom;
    private String subPageKey = "";

    // 数据与备份
    private boolean backupBusy = false;
    private boolean autoBackupRunning = false;
    private long lastAutoBackupCheck = 0L;
    private long engineReadyAt = 0L;
    private LinearLayout backupProgressPanel;
    private ProgressBar backupProgressBar;
    private TextView backupProgressText;
    private LinearLayout backupListCard;
    private FrameLayout backupAutoSwitch;
    private View backupAutoThumb;

    // 局域网共享
    private FrameLayout settingsLanSwitch;
    private View settingsLanThumb;
    private TextView settingsLanState;

    // 快捷终端
    private boolean terminalRunning = false;
    private TextView terminalOutput;
    private TextView terminalRunningText;
    private TextView terminalRunBtn;
    private EditText terminalInput;
    private final StringBuilder terminalBuffer = new StringBuilder();

    // 破甲工坊（提示词工作台）
    private String armorQuery = "";
    private String armorCategory = ArmorWorkshop.CAT_ALL;
    private EditText armorSearchInput;
    private LinearLayout armorCatsHost;
    private LinearLayout armorListHost;
    private TextView armorCountText;
    private volatile String pendingArmorText = null;

    // Shizuku 高级权限控制台
    private boolean shizukuExecuting = false;
    private TextView shizukuOutput;
    private TextView shizukuOutputMeta;
    private TextView shizukuStatePill;
    private TextView shizukuHeroDesc;
    private TextView shizukuAuthBtn;
    private TextView shizukuRunBtn;
    private EditText shizukuInput;
    private final StringBuilder shizukuBuffer = new StringBuilder();
    private TextView settingsShizukuSub;
    private ShizukuManager.Listener shizukuListener;

    private String injectJsCache;
    private String loadInjectJs() {
        if (injectJsCache != null) return injectJsCache;
        try (InputStream in = getAssets().open("mobile-inject.js")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            injectJsCache = new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            injectJsCache = "";
        }
        return injectJsCache;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        webThemeEnabled = prefs.getBoolean(KEY_WEB_THEME, true);
        webTextZoom = prefs.getInt(KEY_WEB_TEXT_ZOOM, 100);
        if (webTextZoom < 90 || webTextZoom > 130) webTextZoom = 100;
        configureWindow();

        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        setContentView(root);
        registerUpdateDownloadReceiver();

        // Shizuku binder / 授权状态变化时刷新设置页副标题与控制台
        shizukuListener = new ShizukuManager.Listener() {
            @Override
            public void onShizukuStateChanged() {
                refreshShizukuUi();
            }
        };
        ShizukuManager.get(this).addListener(shizukuListener);

        buildShell();

        String saved = prefs.getString(KEY_URL, "");
        currentUrl = saved == null ? "" : saved;
        handleDeepLink(getIntent());
        boolean deep = false;
        runMode = prefs.getString(KEY_MODE, MODE_LOCAL);
        if (!MODE_LOCAL.equals(runMode) && !MODE_REMOTE.equals(runMode)) runMode = MODE_LOCAL;
        applyModeUi();
        if (!TextUtils.isEmpty(currentUrl)) urlInput.setText(currentUrl);

        showSetup(false);
        if (MODE_LOCAL.equals(runMode)) {
            // 默认主模式：进入后自动启动/恢复手机本机引擎，就绪即进入对话界面
            startLocalMode(false);
        } else if (!TextUtils.isEmpty(currentUrl) && !deep) {
            openWeb(currentUrl);
        }
        refreshEngineUi();
        refreshSettingsUi();

        // 启动后静默检查更新：不阻塞界面、不打扰本机引擎启动；有新版本时更新顶部角标并提示一次
        ui.postDelayed(() -> checkForUpdates(false), 1500);
        startEngineTicker();
    }

    private void configureWindow() {
        Window w = getWindow();
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(KkUi.SURFACE);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(true);
        }
        View decor = w.getDecorView();
        decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }

    private void buildShell() {
        shellView = new LinearLayout(this);
        shellView.setOrientation(LinearLayout.VERTICAL);
        shellView.setBackgroundColor(BG);
        root.addView(shellView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        tabHost = new FrameLayout(this);
        shellView.addView(tabHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setupView = buildSetupView();
        tabHost.addView(setupView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        engineScroll = buildEnginePage();
        tabHost.addView(engineScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        engineScroll.setVisibility(View.GONE);

        filesScroll = buildFilesPage();
        tabHost.addView(filesScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        filesScroll.setVisibility(View.GONE);

        settingsScroll = buildSettingsPage();
        tabHost.addView(settingsScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        settingsScroll.setVisibility(View.GONE);

        bottomNav = buildBottomNav();
        navRailDivider = new View(this);
        navRailDivider.setBackgroundColor(0xFFEDF1F6);
        attachShellChildren();

        installKeyboardWatcher();
        applyTabVisibility();
    }

    /** 手机/平板/横屏/分屏共用：窄屏底部导航，宽度 ≥ 600dp 自动切换为左侧导航栏。 */
    private void attachShellChildren() {
        boolean wide = KkUi.isWide(this);
        navRailMode = wide;
        shellView.removeAllViews();
        configureNavForWidth(wide);
        if (wide) {
            shellView.setOrientation(LinearLayout.HORIZONTAL);
            int railWidth = KkUi.isLarge(this) ? dp(88) : dp(78);
            shellView.addView(bottomNav, new LinearLayout.LayoutParams(railWidth, ViewGroup.LayoutParams.MATCH_PARENT));
            shellView.addView(navRailDivider, new LinearLayout.LayoutParams(Math.max(1, dp(0.5f)), ViewGroup.LayoutParams.MATCH_PARENT));
            shellView.addView(tabHost, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        } else {
            shellView.setOrientation(LinearLayout.VERTICAL);
            shellView.addView(tabHost, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            shellView.addView(bottomNav, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private void configureNavForWidth(boolean wide) {
        if (bottomNav == null || navRow == null) return;
        bottomNav.setElevation(dp(wide ? 0 : 5));
        if (navLine != null) navLine.setVisibility(wide ? View.GONE : View.VISIBLE);
        navRow.setOrientation(wide ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        navRow.setGravity(wide ? (Gravity.TOP | Gravity.CENTER_HORIZONTAL) : Gravity.CENTER_VERTICAL);
        navRow.setPadding(dp(6), dp(wide ? 18 : 3), dp(6), dp(wide ? 6 : 3));
        for (int i = 0; i < 4; i++) {
            LinearLayout item = navItems[i];
            if (item == null) continue;
            item.setPadding(0, dp(wide ? 6 : 1), 0, dp(wide ? 6 : 1));
            item.setMinimumHeight(dp(wide ? 62 : 0));
            FrameLayout box = navIconBoxes[i];
            if (box != null) {
                LinearLayout.LayoutParams iblp = new LinearLayout.LayoutParams(dp(wide ? 52 : 44), dp(wide ? 30 : 22));
                box.setLayoutParams(iblp);
                if (box.getChildCount() > 0) {
                    View icon = box.getChildAt(0);
                    FrameLayout.LayoutParams ilp = (FrameLayout.LayoutParams) icon.getLayoutParams();
                    ilp.width = dp(wide ? 21 : 18);
                    ilp.height = dp(wide ? 21 : 18);
                    icon.setLayoutParams(ilp);
                }
            }
            TextView label = navLabels[i];
            if (label != null) {
                label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, wide ? 11.4f : 10f);
                LinearLayout.LayoutParams llp = (LinearLayout.LayoutParams) label.getLayoutParams();
                llp.topMargin = dp(wide ? 3 : 1);
                label.setLayoutParams(llp);
            }
            LinearLayout.LayoutParams lp;
            if (wide) {
                lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = i == 0 ? 0 : dp(4);
            } else {
                lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            }
            item.setLayoutParams(lp);
        }
        updateNavStyles();
    }

    /** 方向、分屏、折叠屏开合后不重建 Activity：原地刷新导航模式、页面留白与子页面边距。 */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        try {
            configureWindow();
            if (shellView != null) attachShellChildren();
            KkUi.applyPagePadding(this, pageColumnOf(setupView));
            KkUi.applyPagePadding(this, pageColumnOf(engineScroll));
            KkUi.applyPagePadding(this, pageColumnOf(filesScroll));
            KkUi.applyPagePadding(this, pageColumnOf(settingsScroll));
            if (subPageHeader != null) {
                int h = KkUi.pageHorizontalPadding(this);
                subPageHeader.setPadding(h, 0, h, 0);
            }
            if (root != null) {
                root.requestLayout();
                root.invalidate();
            }
            if (webView != null) {
                webView.requestLayout();
                applyPageTheme(webView);
            }
        } catch (Exception ignored) {
        }
    }

    private LinearLayout pageColumnOf(ScrollView sv) {
        if (sv == null || sv.getChildCount() == 0) return new LinearLayout(this);
        View child = sv.getChildAt(0);
        return child instanceof LinearLayout ? (LinearLayout) child : new LinearLayout(this);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // 外部连接链接不再自动切换/加载：仅校验并在原生弹窗中请用户确认
        handleDeepLink(intent);
    }

    private String pendingDeepUrl = "";
    private String pendingDeepToken = "";

    /** kkgo://connect?url=...&token=...（只接受本机/私网/组网地址，且必须经用户确认） */
    private boolean handleDeepLink(Intent intent) {
        if (intent == null || intent.getData() == null) return false;
        Uri data = intent.getData();
        if (!"kkgo".equalsIgnoreCase(data.getScheme())) return false;
        String u = data.getQueryParameter("url");
        String t = data.getQueryParameter("token");
        if (TextUtils.isEmpty(u)) return false;
        String built = normalizeUrl(u.trim(), t == null ? "" : t.trim());
        // 深链可被任意 App / 浏览器拉起：只允许本机/局域网/组网地址，避免把带原生 JS 桥的 WebView 导航到公网页面
        if (!isPrivateConnectUrl(built)) {
            toast("已忽略不安全的连接链接：仅支持本机或局域网/组网地址");
            return false;
        }
        pendingDeepUrl = built;
        pendingDeepToken = t == null ? "" : t.trim();
        String display;
        try {
            Uri pu = Uri.parse(built);
            int port = pu.getPort();
            display = pu.getHost() + (port > 0 ? ":" + port : "")
                    + (pu.getQueryParameter("token") != null ? "（含访问 token）" : "");
        } catch (Exception e) {
            display = "该局域网地址";
        }
        KkDialog.show(this, "检测到外部连接链接",
                "外部应用请求让 KK Go 连接以下地址：\n\n" + display
                        + "\n\n确认后才会切换到「连接电脑」模式并打开该地址；来源不明的链接请点取消。",
                "连接", this::acceptPendingDeepLink,
                "取消", () -> {
                    pendingDeepUrl = "";
                    pendingDeepToken = "";
                    toast("已取消连接链接");
                }, null, null);
        return true;
    }

    private void acceptPendingDeepLink() {
        final String built = pendingDeepUrl;
        final String token = pendingDeepToken;
        pendingDeepUrl = "";
        pendingDeepToken = "";
        if (TextUtils.isEmpty(built)) return;
        currentUrl = built;
        if (urlInput != null) urlInput.setText(built);
        if (tokenInput != null && !TextUtils.isEmpty(token)) tokenInput.setText(token);
        if (!MODE_REMOTE.equals(runMode)) {
            runMode = MODE_REMOTE;
            applyModeUi();
            try {
                LocalEngine eng = LocalEngine.get(this);
                if (eng.isRunning() || eng.isStarting()) eng.stop();
            } catch (Exception ignored) {
            }
        }
        prefs.edit().putString(KEY_MODE, MODE_REMOTE).putString(KEY_URL, built).apply();
        refreshEngineUi();
        refreshSettingsUi();
        openWeb(built);
    }

    private static boolean isValidSha256(String s) {
        if (s == null) return false;
        String v = s.trim().toLowerCase(Locale.US);
        if (v.length() != 64) return false;
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return false;
        }
        return true;
    }

    /**
     * 原生 JS Bridge 只允许在受信任页面（HTTPS，或本机/私有网段 HTTP）中调用。
     * 公网明文 HTTP 页面不注入能力；桥方法内部仍会逐个再次校验，避免页面跳转后被带走。
     */
    private boolean isBridgeTrustedCall() {
        if (!webActive) return false;
        String page = webPageUrl;
        if (TextUtils.isEmpty(page)) page = currentUrl;
        return isTrustedWebUrl(currentUrl) && isTrustedWebUrl(page);
    }

    private static boolean isTrustedWebUrl(String url) {
        if (TextUtils.isEmpty(url)) return false;
        try {
            Uri u = Uri.parse(url);
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            if ("https".equals(scheme)) return u.getHost() != null && !u.getHost().isEmpty();
            if ("http".equals(scheme)) return isPrivateConnectUrl(url);
        } catch (Exception ignored) {
        }
        return false;
    }

    /** 仅接受 http/https 且主机为本机、私有网段或组网（CGNAT 100.64/10）IP 字面量的连接地址。 */
    private static boolean isPrivateConnectUrl(String url) {
        try {
            Uri u = Uri.parse(url);
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) return false;
            String host = u.getHost();
            if (host == null) return false;
            host = host.trim().toLowerCase(Locale.ROOT);
            if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
            if (host.equals("localhost") || host.equals("::1")) return true;
            String[] parts = host.split("\\.");
            if (parts.length != 4) return false;
            int[] ip = new int[4];
            for (int i = 0; i < 4; i++) {
                if (parts[i].isEmpty() || parts[i].length() > 3) return false;
                for (int j = 0; j < parts[i].length(); j++) {
                    char c = parts[i].charAt(j);
                    if (c < '0' || c > '9') return false;
                }
                ip[i] = Integer.parseInt(parts[i]);
                if (ip[i] < 0 || ip[i] > 255) return false;
            }
            if (ip[0] == 127 || ip[0] == 10) return true;
            if (ip[0] == 192 && ip[1] == 168) return true;
            if (ip[0] == 172 && ip[1] >= 16 && ip[1] <= 31) return true;
            if (ip[0] == 169 && ip[1] == 254) return true;
            if (ip[0] == 100 && ip[1] >= 64 && ip[1] <= 127) return true; // Tailscale / CGNAT
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    // ---------------------------------------------------------------------
    // Setup screen
    // ---------------------------------------------------------------------

    private ScrollView buildSetupView() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(BG);
        sv.setClipToPadding(false);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout col = KkUi.column(this);
        KkUi.applyPagePadding(this, col);
        sv.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 顶部品牌栏：图标 + KK Go PRO + 版本（紧凑，无边框）
        LinearLayout header = KkUi.row(this);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(30), dp(30));
        logoLp.rightMargin = dp(8);
        header.addView(logo, logoLp);

        LinearLayout brandCol = KkUi.column(this);
        brandCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout brandRow = KkUi.row(this);
        TextView brandName = KkUi.text(this, "KK Go", 17, KkUi.TEXT, true);
        brandRow.addView(brandName);
        TextView pro = KkUi.pill(this, "PRO", KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP);
        pro.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f);
        pro.setPadding(dp(5), dp(1), dp(5), dp(1));
        LinearLayout.LayoutParams proLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        proLp.leftMargin = dp(5);
        brandRow.addView(pro, proLp);
        brandCol.addView(brandRow);
        TextView brandSub = KkUi.text(this, "DeepSeek Harness 手机版", 10.5f, KkUi.TEXT_DIM, false);
        LinearLayout.LayoutParams bsLp = KkUi.lpMatchWrap();
        bsLp.topMargin = dp(2);
        brandCol.addView(brandSub, bsLp);
        header.addView(brandCol);

        updateTopBtn = KkUi.pill(this, "v" + APP_VERSION, KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP);
        updateTopBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        updateTopBtn.setPadding(dp(8), dp(3), dp(8), dp(3));
        updateTopBtn.setOnClickListener(v -> checkForUpdates(true));
        header.addView(updateTopBtn);
        col.addView(header, KkUi.lpMatchWrap());

        // 模式切换：浅灰分段 + 白色选中滑块（紧凑 38dp）
        LinearLayout modeBox = KkUi.row(this);
        modeBox.setBackground(KkUi.round(this, 0xFFEAEEF5, 10));
        modeBox.setPadding(dp(2.5f), dp(2.5f), dp(2.5f), dp(2.5f));
        localModeTab = buildLocalModeTab();
        modeBox.addView(localModeTab, new LinearLayout.LayoutParams(0, dp(34), 1f));
        remoteModeTab = buildRemoteModeTab();
        LinearLayout.LayoutParams rmlp = new LinearLayout.LayoutParams(0, dp(34), 1f);
        rmlp.leftMargin = dp(2.5f);
        modeBox.addView(remoteModeTab, rmlp);
        col.addView(modeBox, KkUi.lpWithTop(this, 8));

        localCard = buildLocalCard();
        col.addView(localCard, KkUi.lpWithTop(this, 8));

        remoteCard = buildRemoteCard();
        col.addView(remoteCard, KkUi.lpWithTop(this, 8));

        // 快捷入口：4 列 × 2 行紧凑磁贴，小屏也不用翻很久
        homeQuickSection = KkUi.column(this);
        TextView quickLabel = KkUi.sectionLabel(this, "快捷入口");
        LinearLayout.LayoutParams qlp = KkUi.lpMatchWrap();
        qlp.topMargin = dp(14);
        qlp.bottomMargin = dp(6);
        homeQuickSection.addView(quickLabel, qlp);

        LinearLayout quickRow1 = KkUi.row(this);
        quickRow1.setOrientation(LinearLayout.HORIZONTAL);
        addQuickTile(quickRow1, KkIconView.CPU, KkUi.ACCENT_SOFT, KkUi.ACCENT,
                "引擎中心", "内核、运行时与自检", () -> selectTab(TAB_ENGINE));
        addQuickTile(quickRow1, KkIconView.FOLDER, KkUi.OK_SOFT, KkUi.OK,
                "文件管理", "工作区与手机存储", () -> selectTab(TAB_FILES));
        addQuickTile(quickRow1, KkIconView.SHIELD, KkUi.AMBER_SOFT, KkUi.AMBER,
                "破甲工坊", "提示词工作台与收藏", () -> openArmorPage());
        addQuickTile(quickRow1, KkIconView.BOLT, KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP,
                "Shizuku", "以 ADB shell 身份执行", () -> openShizukuPage());
        homeQuickSection.addView(quickRow1, KkUi.lpMatchWrap());

        LinearLayout quickRow2 = KkUi.row(this);
        LinearLayout.LayoutParams q2lp = KkUi.lpMatchWrap();
        q2lp.topMargin = dp(7);
        homeQuickSection.addView(quickRow2, q2lp);
        addQuickTile(quickRow2, KkIconView.BACKUP, KkUi.OK_SOFT, KkUi.OK,
                "数据备份", "会话与工作区备份恢复", () -> openBackupPage());
        addQuickTile(quickRow2, KkIconView.TERMINAL, KkUi.AMBER_SOFT, KkUi.AMBER,
                "快捷终端", "在手机运行时执行命令", () -> openTerminalPage());
        addQuickTile(quickRow2, KkIconView.TERMINAL, KkUi.AMBER_SOFT, KkUi.AMBER,
                "引擎日志", "启动与运行完整输出", () -> showEngineLogDialog());
        addQuickTile(quickRow2, KkIconView.BATTERY, KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP,
                "后台保活", "锁屏后保持引擎运行", () -> showBatteryKeepAliveDialog());
        col.addView(homeQuickSection, KkUi.lpMatchWrap());

        TextView foot = KkUi.text(this, "KK Go Mobile v" + APP_VERSION + " · Build " + APP_VERSION_CODE, 10.5f, KkUi.TEXT_DIM, false);
        foot.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams flp = KkUi.lpMatchWrap();
        flp.topMargin = dp(12);
        col.addView(foot, flp);

        return sv;
    }

    private LinearLayout homeQuickSection;

    private void addQuickTile(LinearLayout row, int icon, int iconBg, int iconFg,
                              String title, String sub, Runnable onClick) {
        LinearLayout tile = KkUi.compactQuickTile(this, icon, iconBg, iconFg, title);
        if (!TextUtils.isEmpty(sub)) tile.setContentDescription(title + "：" + sub);
        tile.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (row.getChildCount() > 0) lp.leftMargin = dp(7);
        row.addView(tile, lp);
    }

    private LinearLayout buildLocalModeTab() {
        LinearLayout tab = KkUi.row(this);
        tab.setGravity(Gravity.CENTER);
        tab.setClickable(true);
        tab.setFocusable(true);
        localModeIcon = new KkIconView(this, KkIconView.DEVICE, KkUi.TEXT_SUB);
        tab.addView(localModeIcon, new LinearLayout.LayoutParams(dp(14), dp(14)));
        LinearLayout texts = KkUi.column(this);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(6);
        localModeTitle = KkUi.text(this, "本机运行", 12, KkUi.TEXT_SUB, true);
        texts.addView(localModeTitle);
        localModeSub = KkUi.text(this, "手机内置引擎", 9, KkUi.TEXT_DIM, false);
        LinearLayout.LayoutParams slp = KkUi.lpMatchWrap();
        slp.topMargin = dp(1);
        texts.addView(localModeSub, slp);
        tab.addView(texts, tlp);
        tab.setOnClickListener(v -> switchMode(MODE_LOCAL));
        return tab;
    }

    private LinearLayout buildRemoteModeTab() {
        LinearLayout tab = KkUi.row(this);
        tab.setGravity(Gravity.CENTER);
        tab.setClickable(true);
        tab.setFocusable(true);
        remoteModeIcon = new KkIconView(this, KkIconView.CPU, KkUi.TEXT_SUB);
        tab.addView(remoteModeIcon, new LinearLayout.LayoutParams(dp(14), dp(14)));
        LinearLayout texts = KkUi.column(this);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(6);
        remoteModeTitle = KkUi.text(this, "连接电脑", 12, KkUi.TEXT_SUB, true);
        texts.addView(remoteModeTitle);
        remoteModeSub = KkUi.text(this, "局域网 / 组网", 9, KkUi.TEXT_DIM, false);
        LinearLayout.LayoutParams slp = KkUi.lpMatchWrap();
        slp.topMargin = dp(1);
        texts.addView(remoteModeSub, slp);
        tab.addView(texts, tlp);
        tab.setOnClickListener(v -> switchMode(MODE_REMOTE));
        return tab;
    }

    private LinearLayout buildLocalCard() {
        LinearLayout card = KkUi.card(this);

        LinearLayout head = KkUi.row(this);
        TextView title = KkUi.text(this, "本机引擎", 15.5f, KkUi.TEXT, true);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        homeStatusPill = KkUi.text(this, "● 准备中", 11f, KkUi.ACCENT_DEEP, true);
        homeStatusPill.setSingleLine(true);
        head.addView(homeStatusPill);
        card.addView(head, KkUi.lpMatchWrap());

        localDesc = KkUi.text(this, "DeepSeek Harness 直接运行在手机本地，离线也能用，无需电脑或局域网。",
                11.5f, KkUi.TEXT_DIM, false);
        localDesc.setLineSpacing(dp(1.5f), 1.05f);
        LinearLayout.LayoutParams dlp = KkUi.lpMatchWrap();
        dlp.topMargin = dp(4);
        card.addView(localDesc, dlp);

        localProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        localProgress.setIndeterminate(true);
        localProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(KkUi.ACCENT));
        localProgress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(KkUi.ACCENT));
        localProgress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFE6EEFB));
        localProgress.setBackground(KkUi.round(this, 0xFFE6EEFB, 99));
        localProgress.setVisibility(View.GONE);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
        plp.topMargin = dp(9);
        card.addView(localProgress, plp);

        localStatus = KkUi.text(this, "尚未启动 · 点击下方按钮在本机启动 KK Go", 12, KkUi.TEXT_SUB, false);
        localStatus.setLineSpacing(dp(2), 1.05f);
        LinearLayout.LayoutParams slp = KkUi.lpMatchWrap();
        slp.topMargin = dp(7);
        card.addView(localStatus, slp);

        localBtn = KkUi.primaryButton(this, "启动本机 KK Go");
        localBtn.setOnClickListener(v -> startLocalMode(true));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        blp.topMargin = dp(8);
        card.addView(localBtn, blp);

        LinearLayout tipRow = KkUi.row(this);
        LinearLayout.LayoutParams trlp = KkUi.lpMatchWrap();
        trlp.topMargin = dp(7);
        KkIconView info = new KkIconView(this, KkIconView.INFO, KkUi.TEXT_DIM);
        tipRow.addView(info, new LinearLayout.LayoutParams(dp(12), dp(12)));
        TextView tip = KkUi.text(this, "未授权「所有文件访问」时使用应用专属目录，文件管理器可见",
                10.5f, KkUi.TEXT_DIM, false);
        tip.setMaxLines(1);
        tip.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tipLp.leftMargin = dp(5);
        tipRow.addView(tip, tipLp);
        card.addView(tipRow, trlp);

        return card;
    }

    private EditText buildInput(String hint, int inputType) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setHintTextColor(0xFFA7B0BF);
        input.setTextColor(KkUi.TEXT);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        input.setSingleLine(true);
        input.setInputType(inputType);
        input.setBackground(KkUi.round(this, BG_INPUT, 10, KkUi.STROKE_STRONG, 1));
        input.setPadding(dp(10), dp(8), dp(10), dp(8));
        input.setIncludeFontPadding(false);
        return input;
    }

    private LinearLayout buildRemoteCard() {
        LinearLayout card = KkUi.card(this);

        LinearLayout head = KkUi.row(this);
        head.addView(KkUi.text(this, "连接电脑或 DSH 插件", 15.2f, KkUi.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(KkUi.pill(this, "局域网 / 组网", KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP));
        card.addView(head, KkUi.lpMatchWrap());

        TextView desc = KkUi.text(this, "同一 Wi-Fi / 组网；KK Go 电脑端或装了 kkgo-mobile-link 插件的任意 DSH 都可连接", 11.5f, KkUi.TEXT_DIM, false);
        LinearLayout.LayoutParams dlp = KkUi.lpMatchWrap();
        dlp.topMargin = dp(4);
        card.addView(desc, dlp);

        TextView urlLabel = KkUi.text(this, "连接地址", 11.5f, KkUi.TEXT_SUB, true);
        LinearLayout.LayoutParams ulp = KkUi.lpMatchWrap();
        ulp.topMargin = dp(8);
        card.addView(urlLabel, ulp);

        urlInput = buildInput("http://192.168.1.8:18633/?token=...",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        LinearLayout.LayoutParams ilp = KkUi.lpMatchWrap();
        ilp.topMargin = dp(5);
        card.addView(urlInput, ilp);

        LinearLayout tools = KkUi.row(this);
        LinearLayout.LayoutParams tlp = KkUi.lpMatchWrap();
        tlp.topMargin = dp(6);
        card.addView(tools, tlp);

        LinearLayout pasteBtn = KkUi.iconTextButton(this, KkIconView.COPY, "粘贴",
                KkUi.ACCENT_DEEP, KkUi.ACCENT_TINT, 0, 9, 28);
        tools.addView(pasteBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)));
        pasteBtn.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                    && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence s = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (s != null && s.length() > 0) {
                    String cleaned = cleanPastedUrl(s.toString());
                    if (TextUtils.isEmpty(cleaned)) {
                        toast("剪贴板里没有可用内容");
                    } else if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) {
                        toast("剪贴板内容不是连接地址（需要 http:// 或 https:// 开头）");
                    } else {
                        urlInput.setText(cleaned);
                        urlInput.setSelection(urlInput.getText().length());
                        if (hasTokenParam(cleaned)) {
                            if (tokenInput != null) tokenInput.setText("");
                            setRemoteTokenExpanded(false);
                        } else {
                            setRemoteTokenExpanded(true);
                        }
                        refreshRecentConnections();
                        refreshClipboardHint();
                    }
                } else {
                    toast("剪贴板里没有可用内容");
                }
            } else {
                toast("剪贴板里没有内容");
            }
        });

        LinearLayout scanBtn = KkUi.iconTextButton(this, KkIconView.CAMERA, "扫一扫",
                KkUi.ACCENT_DEEP, KkUi.ACCENT_SOFT, 0, 9, 28);
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28));
        sblp.leftMargin = dp(6);
        tools.addView(scanBtn, sblp);
        scanBtn.setOnClickListener(v -> openQrScan());

        LinearLayout clearBtn = KkUi.iconTextButton(this, KkIconView.CLOSE, "清空",
                KkUi.TEXT_SUB, KkUi.SURFACE_TINT, 0, 9, 28);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28));
        clp.leftMargin = dp(6);
        clearBtn.setOnClickListener(v -> {
            urlInput.setText("");
            refreshClipboardHint();
        });
        tools.addView(clearBtn, clp);

        // 剪贴板里若有连接地址，直接给出可点击的填入提示
        remoteClipHint = KkUi.text(this, "", 11.3f, KkUi.ACCENT_DEEP, true);
        remoteClipHint.setPadding(dp(9), dp(6), dp(9), dp(6));
        remoteClipHint.setBackground(KkUi.ripple(KkUi.round(this, KkUi.ACCENT_TINT, 10), 0x143482FF));
        remoteClipHint.setSingleLine(true);
        remoteClipHint.setEllipsize(TextUtils.TruncateAt.END);
        remoteClipHint.setVisibility(View.GONE);
        remoteClipHint.setOnClickListener(v -> {
            if (TextUtils.isEmpty(pendingClipUrl)) return;
            urlInput.setText(pendingClipUrl);
            urlInput.setSelection(urlInput.getText().length());
            if (hasTokenParam(pendingClipUrl)) {
                if (tokenInput != null) tokenInput.setText("");
                setRemoteTokenExpanded(false);
            } else {
                setRemoteTokenExpanded(true);
            }
            refreshRecentConnections();
            refreshClipboardHint();
            toast("已填入剪贴板中的连接地址");
        });
        LinearLayout.LayoutParams chlp = KkUi.lpMatchWrap();
        chlp.topMargin = dp(6);
        card.addView(remoteClipHint, chlp);

        // 最近连接：快速回填，省得每次翻聊天记录找地址
        remoteRecentWrap = KkUi.column(this);
        remoteRecentRow = KkUi.row(this);
        HorizontalScrollView recentScroll = new HorizontalScrollView(this);
        recentScroll.setHorizontalScrollBarEnabled(false);
        recentScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        recentScroll.addView(remoteRecentRow, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        remoteRecentWrap.addView(recentScroll, KkUi.lpMatchWrap());
        remoteRecentWrap.setVisibility(View.GONE);
        LinearLayout.LayoutParams rrlp = KkUi.lpMatchWrap();
        rrlp.topMargin = dp(6);
        card.addView(remoteRecentWrap, rrlp);

        // token 手动输入默认折叠：绝大多数连接地址已自带 token，需要时再展开，给首页省下两行高度
        remoteTokenToggle = KkUi.text(this, "地址没带 token？手动填写", 11.2f, KkUi.ACCENT_DEEP, true);
        remoteTokenToggle.setPadding(dp(2), dp(6), dp(2), dp(3));
        remoteTokenToggle.setClickable(true);
        remoteTokenToggle.setFocusable(true);
        remoteTokenToggle.setOnClickListener(v -> setRemoteTokenExpanded(!remoteTokenExpanded));
        LinearLayout.LayoutParams rtlp = KkUi.lpMatchWrap();
        rtlp.topMargin = dp(3);
        card.addView(remoteTokenToggle, rtlp);

        remoteTokenWrap = KkUi.column(this);
        remoteTokenWrap.setVisibility(View.GONE);
        TextView tokenLabel = KkUi.text(this, "访问令牌（仅填 token 值）", 11.3f, KkUi.TEXT_SUB, true);
        remoteTokenWrap.addView(tokenLabel, KkUi.lpMatchWrap());
        tokenInput = buildInput("例如 MrIFZ5-...",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        LinearLayout.LayoutParams tilp = KkUi.lpMatchWrap();
        tilp.topMargin = dp(5);
        remoteTokenWrap.addView(tokenInput, tilp);
        LinearLayout.LayoutParams rtwlp = KkUi.lpMatchWrap();
        rtwlp.topMargin = dp(3);
        card.addView(remoteTokenWrap, rtwlp);
        setRemoteTokenExpanded(remoteTokenExpanded);

        TextView connectBtn = KkUi.primaryButton(this, "连接并进入 KK Go");
        connectBtn.setOnClickListener(v -> {
            String raw = urlInput.getText() == null ? "" : urlInput.getText().toString().trim();
            if (TextUtils.isEmpty(raw)) {
                setStatus("请先填写连接地址，或点「扫一扫」识别二维码", WARN);
                return;
            }
            String finalUrl = normalizeUrl(raw, tokenInput.getText() == null ? "" : tokenInput.getText().toString().trim());
            // 本地地址是临时 token，不能当远端地址持久化；只记住非本机地址
            if (!isLoopbackUrl(finalUrl)) {
                prefs.edit().putString(KEY_URL, finalUrl).apply();
                rememberRecentUrl(finalUrl);
            } else {
                prefs.edit().remove(KEY_URL).apply();
            }
            openWeb(finalUrl);
        });
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        cblp.topMargin = dp(10);
        card.addView(connectBtn, cblp);

        LinearLayout subRow = KkUi.row(this);
        LinearLayout.LayoutParams srlp = KkUi.lpMatchWrap();
        srlp.topMargin = dp(7);
        card.addView(subRow, srlp);

        TextView testBtn = KkUi.softButton(this, "测试连接");
        testBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        testBtn.setOnClickListener(v -> testConnection());
        subRow.addView(testBtn, new LinearLayout.LayoutParams(0, dp(34), 1f));

        TextView helpBtn = KkUi.softButton(this, "如何连接电脑 / DSH");
        helpBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        helpBtn.setOnClickListener(v -> showHelpDialog());
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(0, dp(34), 1f);
        hlp.leftMargin = dp(7);
        subRow.addView(helpBtn, hlp);

        connectStatus = KkUi.text(this, "", 11.5f, KkUi.TEXT_SUB, false);
        connectStatus.setLineSpacing(dp(1.5f), 1.04f);
        connectStatus.setPadding(dp(8), dp(6), dp(8), dp(6));
        connectStatus.setVisibility(View.GONE);
        LinearLayout.LayoutParams cslp = KkUi.lpMatchWrap();
        cslp.topMargin = dp(7);
        card.addView(connectStatus, cslp);

        refreshRecentConnections();
        refreshClipboardHint();
        return card;
    }

    private void setRemoteTokenExpanded(boolean expanded) {
        remoteTokenExpanded = expanded;
        if (remoteTokenWrap != null) remoteTokenWrap.setVisibility(expanded ? View.VISIBLE : View.GONE);
        if (remoteTokenToggle != null) {
            remoteTokenToggle.setText(expanded ? "收起手动 token 输入" : "地址没带 token？手动填写");
        }
    }

    /** 读取剪贴板里是否正好有一条可用的局域网连接地址，给出建议填入提示（不读取也不展示其它隐私内容）。 */
    private void refreshClipboardHint() {
        if (remoteClipHint == null) return;
        String candidate = "";
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                    && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence s = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (s != null) {
                    String cleaned = cleanPastedUrl(s.toString());
                    if ((cleaned.startsWith("http://") || cleaned.startsWith("https://"))
                            && isPrivateConnectUrl(cleaned)) {
                        candidate = cleaned;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        String current = urlInput == null || urlInput.getText() == null ? "" : urlInput.getText().toString().trim();
        if (!TextUtils.isEmpty(candidate) && !candidate.equals(current)) {
            pendingClipUrl = candidate;
            remoteClipHint.setText("已识别剪贴板中的连接地址 · 点击填入 " + shortUrlLabel(candidate));
            remoteClipHint.setVisibility(View.VISIBLE);
        } else {
            pendingClipUrl = "";
            remoteClipHint.setVisibility(View.GONE);
        }
    }

    private void openQrScan() {
        try {
            if (Build.VERSION.SDK_INT >= 23
                    && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                pendingQrScan = true;
                requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
                return;
            }
        } catch (Exception ignored) {
        }
        openQrScanNow();
    }

    private void openQrScanNow() {
        QrScanDialog.open(this, new QrScanDialog.Listener() {
            @Override
            public void onDecoded(String text) {
                handleQrScanResult(text);
            }

            @Override
            public void onError(String message) {
                toast(TextUtils.isEmpty(message) ? "扫码失败" : message);
            }

            @Override
            public void onPickImage() {
                openQrImagePicker();
            }
        });
    }

    /** 从系统相册/文件选择器挑一张二维码截图离线解码：相机不可用、权限被拒或在看同一台电脑时都能用。 */
    private void openQrImagePicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(Intent.createChooser(intent, "选择二维码图片"), REQ_QR_IMAGE);
        } catch (ActivityNotFoundException e) {
            toast("系统没有可用的图片选择器");
        } catch (Throwable t) {
            toast("无法打开相册：" + shortErr(new Exception(String.valueOf(t.getMessage()))));
        }
    }

    private void decodeQrImageAsync(final Uri uri) {
        if (uri == null) return;
        toast("正在识别图片中的二维码…");
        new Thread(() -> {
            String decoded = null;
            String error = null;
            Bitmap bmp = null;
            try {
                ContentResolver cr = getContentResolver();
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                try (InputStream in = cr.openInputStream(uri)) {
                    BitmapFactory.decodeStream(in, null, bounds);
                }
                int sample = 1;
                int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
                while (maxSide > 0 && maxSide / sample > 1800) sample *= 2;
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = Math.max(1, sample);
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                try (InputStream in = cr.openInputStream(uri)) {
                    bmp = BitmapFactory.decodeStream(in, null, opts);
                }
                if (bmp == null) {
                    error = "无法读取这张图片";
                } else {
                    int w = bmp.getWidth();
                    int h = bmp.getHeight();
                    if (w <= 0 || h <= 0) {
                        error = "图片尺寸无效";
                    } else {
                        int[] pixels = new int[w * h];
                        bmp.getPixels(pixels, 0, w, 0, 0, w, h);
                        MultiFormatReader reader = new MultiFormatReader();
                        List<BarcodeFormat> formats = new ArrayList<>();
                        formats.add(BarcodeFormat.QR_CODE);
                        Map<DecodeHintType, Object> hints = new java.util.EnumMap<>(DecodeHintType.class);
                        hints.put(DecodeHintType.POSSIBLE_FORMATS, formats);
                        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
                        hints.put(DecodeHintType.CHARACTER_SET, "UTF-8");
                        RGBLuminanceSource source = new RGBLuminanceSource(w, h, pixels);
                        try {
                            BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
                            Result r = reader.decode(bitmap, hints);
                            if (r != null && !TextUtils.isEmpty(r.getText())) decoded = r.getText();
                        } catch (Throwable ignored) {
                        }
                        if (decoded == null) {
                            // 绿色主题 / 反色二维码兜底：交换 R/B 再试一次足够覆盖绝大多数反色图
                            try {
                                int[] swapped = new int[pixels.length];
                                for (int i = 0; i < pixels.length; i++) {
                                    int c = pixels[i];
                                    swapped[i] = 0xFF000000 | ((c & 0xFF) << 16) | (c & 0xFF00) | ((c >> 16) & 0xFF);
                                }
                                RGBLuminanceSource inv = new RGBLuminanceSource(w, h, swapped);
                                Result r2 = reader.decode(new BinaryBitmap(new HybridBinarizer(inv)), hints);
                                if (r2 != null && !TextUtils.isEmpty(r2.getText())) decoded = r2.getText();
                            } catch (Throwable ignored) {
                            }
                        }
                        if (decoded == null) error = "这张图片里没有识别到二维码，请换一张更清晰、完整的截图";
                    }
                }
            } catch (Throwable t) {
                error = "读取图片失败：" + t.getClass().getSimpleName();
            } finally {
                if (bmp != null) {
                    try {
                        bmp.recycle();
                    } catch (Throwable ignored) {
                    }
                }
            }
            final String d = decoded;
            final String err = error;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!TextUtils.isEmpty(d)) handleQrScanResult(d);
                else toast(TextUtils.isEmpty(err) ? "未识别到二维码" : err);
            });
        }, "kkgo-qr-image").start();
    }

    /** 扫码结果仅接受 kkgo://connect 深链或 http(s) 地址；识别后只填入输入框，点连接才真正跳转。 */
    private void handleQrScanResult(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (TextUtils.isEmpty(text)) {
            toast("二维码内容为空");
            return;
        }
        String url = "";
        String token = "";
        try {
            if (text.startsWith("kkgo://")) {
                Uri u = Uri.parse(text);
                if (!"connect".equalsIgnoreCase(u.getHost())) {
                    toast("不是 KK Go 连接二维码");
                    return;
                }
                String q = u.getQueryParameter("url");
                String t = u.getQueryParameter("token");
                if (!TextUtils.isEmpty(q)) url = cleanPastedUrl(q);
                if (!TextUtils.isEmpty(t)) token = t.trim();
            } else {
                url = cleanPastedUrl(text);
            }
        } catch (Exception e) {
            toast("无法解析二维码内容");
            return;
        }
        if (TextUtils.isEmpty(url) || !(url.startsWith("http://") || url.startsWith("https://"))) {
            toast("不是连接地址二维码");
            return;
        }
        if (!isPrivateConnectUrl(url)) {
            toast("仅支持本机或局域网 / 组网地址");
            return;
        }
        if (MODE_LOCAL.equals(runMode)) {
            runMode = MODE_REMOTE;
            prefs.edit().putString(KEY_MODE, MODE_REMOTE).apply();
            applyModeUi();
        }
        if (urlInput != null) {
            urlInput.setText(url);
            urlInput.setSelection(urlInput.getText().length());
        }
        if (tokenInput != null) tokenInput.setText(token);
        setRemoteTokenExpanded(!hasTokenParam(url) || !TextUtils.isEmpty(token));
        refreshRecentConnections();
        refreshClipboardHint();
        setStatus("已识别连接二维码，点「连接并进入 KK Go」即可", OK);
        toast("已填入二维码地址");
    }

    /** 记录最近连接成功的电脑端完整地址（含当次 token，仅存应用私有 SharedPreferences，最多 4 条；点击即可回填重连，长按删除）。 */
    private void rememberRecentUrl(String url) {
        if (TextUtils.isEmpty(url)) return;
        String clean = url.trim();
        while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        if (clean.isEmpty() || isLoopbackUrl(clean) || !isPrivateConnectUrl(clean)) return;
        List<String> list = loadRecentUrlList();
        list.remove(clean);
        list.add(0, clean);
        while (list.size() > 4) list.remove(list.size() - 1);
        prefs.edit().putString(KEY_RECENT_URLS, TextUtils.join("\n", list)).apply();
        refreshRecentConnections();
    }

    private List<String> loadRecentUrlList() {
        List<String> list = new ArrayList<>();
        try {
            String raw = prefs.getString(KEY_RECENT_URLS, "");
            if (!TextUtils.isEmpty(raw)) {
                for (String line : raw.split("\n")) {
                    String u = line == null ? "" : line.trim();
                    if (!u.isEmpty() && !list.contains(u)) list.add(u);
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private void refreshRecentConnections() {
        if (remoteRecentWrap == null || remoteRecentRow == null) return;
        remoteRecentRow.removeAllViews();
        final List<String> list = loadRecentUrlList();
        // 当前输入框里的地址不重复展示
        String current = urlInput == null || urlInput.getText() == null ? "" : urlInput.getText().toString().trim();
        if (!TextUtils.isEmpty(current)) list.remove(current);
        if (list.isEmpty()) {
            remoteRecentWrap.setVisibility(View.GONE);
            return;
        }
        TextView label = KkUi.text(this, "最近", 10.5f, KkUi.TEXT_DIM, true);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.rightMargin = dp(5);
        remoteRecentRow.addView(label, llp);
        for (int i = 0; i < list.size(); i++) {
            final String u = list.get(i);
            String shown = shortUrlLabel(u);
            TextView chip = KkUi.text(this, shown, 10.5f, KkUi.TEXT_SUB, false);
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            chip.setPadding(dp(8), dp(4), dp(8), dp(4));
            chip.setBackground(KkUi.ripple(KkUi.round(this, KkUi.SURFACE_TINT, 99), 0x14000000));
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(v -> {
                if (urlInput != null) {
                    urlInput.setText(u);
                    urlInput.setSelection(urlInput.getText().length());
                }
                if (hasTokenParam(u)) {
                    if (tokenInput != null) tokenInput.setText("");
                    setRemoteTokenExpanded(false);
                } else {
                    setRemoteTokenExpanded(true);
                }
                refreshRecentConnections();
                refreshClipboardHint();
                toast("已填入最近连接地址，点「连接并进入 KK Go」即可");
            });
            chip.setOnLongClickListener(v -> {
                List<String> latest = loadRecentUrlList();
                latest.remove(u);
                prefs.edit().putString(KEY_RECENT_URLS, TextUtils.join("\n", latest)).apply();
                refreshRecentConnections();
                toast("已移除这条最近连接");
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = dp(5);
            remoteRecentRow.addView(chip, lp);
        }
        remoteRecentWrap.setVisibility(View.VISIBLE);
    }

    private static String shortUrlLabel(String url) {
        try {
            Uri u = Uri.parse(url);
            String host = u.getHost();
            int port = u.getPort();
            if (TextUtils.isEmpty(host)) return "连接地址";
            return host + (port > 0 ? ":" + port : "");
        } catch (Exception e) {
            return "连接地址";
        }
    }

    // ---------------------------------------------------------------------
    // 底部导航与页面切换
    // ---------------------------------------------------------------------

    private static final int[] NAV_ICONS = {KkIconView.CHAT, KkIconView.CPU, KkIconView.FOLDER, KkIconView.SETTINGS};
    private static final String[] NAV_LABELS = {"对话", "引擎", "文件", "设置"};

    private LinearLayout buildBottomNav() {
        LinearLayout wrapper = KkUi.column(this);
        wrapper.setBackgroundColor(KkUi.SURFACE);
        wrapper.setElevation(dp(5));

        View line = new View(this);
        line.setBackgroundColor(0xFFEDF1F6);
        wrapper.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f))));
        navLine = line;

        LinearLayout row = KkUi.row(this);
        row.setPadding(dp(8), dp(3), dp(8), dp(3));
        wrapper.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        navRow = row;

        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout item = KkUi.column(this);
            item.setGravity(Gravity.CENTER);
            item.setClickable(true);
            item.setFocusable(true);
            item.setPadding(0, dp(1), 0, dp(1));

            FrameLayout iconBox = new FrameLayout(this);
            iconBox.setBackground(KkUi.round(this, 0x00000000, 99));
            KkIconView icon = new KkIconView(this, NAV_ICONS[i], KkUi.TEXT_DIM);
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(18), dp(18));
            ilp.gravity = Gravity.CENTER;
            iconBox.addView(icon, ilp);
            LinearLayout.LayoutParams iblp = new LinearLayout.LayoutParams(dp(44), dp(22));
            item.addView(iconBox, iblp);

            TextView label = KkUi.text(this, NAV_LABELS[i], 10, KkUi.TEXT_DIM, true);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = dp(1);
            item.addView(label, llp);

            item.setOnClickListener(v -> {
                try {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                } catch (Exception ignored) {
                }
                selectTab(idx);
            });
            row.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            navItems[i] = item;
            navIconBoxes[i] = iconBox;
            navIcons[i] = icon;
            navLabels[i] = label;
        }
        updateNavStyles();
        return wrapper;
    }

    private void updateNavStyles() {
        for (int i = 0; i < 4; i++) {
            if (navItems[i] == null) continue;
            boolean active = i == currentTab;
            navIconBoxes[i].setBackground(KkUi.round(this, active ? KkUi.ACCENT_SOFT : 0x00000000, 99));
            int color = active ? KkUi.ACCENT : KkUi.TEXT_DIM;
            navIcons[i].setIconColor(color);
            navLabels[i].setTextColor(active ? KkUi.ACCENT : KkUi.TEXT_DIM);
            navLabels[i].setTypeface(Typeface.create(active ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        }
    }

    private void selectTab(int tab) {
        if (tab < 0 || tab > TAB_SETTINGS) return;
        if (subPageHost != null && subPageHost.getVisibility() == View.VISIBLE) closeSubPage();
        currentTab = tab;
        applyTabVisibility();
        if (tab == TAB_ENGINE) {
            refreshEngineUi();
            refreshStorageInfoAsync(false);
        } else if (tab == TAB_FILES) {
            if (filesStack.isEmpty()) selectFilesRoot(filesRootKind == -1 ? 0 : filesRootKind);
            else loadFiles();
        } else if (tab == TAB_SETTINGS) {
            refreshSettingsUi();
            refreshStorageInfoAsync(false);
        } else if (tab == TAB_CHAT) {
            refreshHomeUi();
        }
        if (webView != null) {
            if (tab == TAB_CHAT && webActive) webView.onResume();
            else webView.onPause();
        }
    }

    private void applyTabVisibility() {
        if (engineScroll == null) return;
        if (currentTab == TAB_CHAT) {
            if (webActive && webContainer != null) {
                webContainer.setVisibility(View.VISIBLE);
                setupView.setVisibility(View.GONE);
            } else {
                if (webContainer != null) webContainer.setVisibility(View.GONE);
                setupView.setVisibility(View.VISIBLE);
            }
            engineScroll.setVisibility(View.GONE);
            filesScroll.setVisibility(View.GONE);
            settingsScroll.setVisibility(View.GONE);
        } else {
            setupView.setVisibility(View.GONE);
            if (webContainer != null) webContainer.setVisibility(View.GONE);
            engineScroll.setVisibility(currentTab == TAB_ENGINE ? View.VISIBLE : View.GONE);
            filesScroll.setVisibility(currentTab == TAB_FILES ? View.VISIBLE : View.GONE);
            settingsScroll.setVisibility(currentTab == TAB_SETTINGS ? View.VISIBLE : View.GONE);
        }
        updateNavStyles();
    }

    private void installKeyboardWatcher() {
        try {
            final int[] baseHeight = {0};
            root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                try {
                    if (bottomNav == null) return;
                    Rect r = new Rect();
                    root.getGlobalVisibleRect(r);
                    int h = r.height();
                    if (baseHeight[0] == 0 && h > 0) baseHeight[0] = h;
                    // 页面切换时可见高度变化，取当前根视图高度作为基准更稳定
                    int rootHeight = root.getHeight();
                    if (rootHeight > baseHeight[0]) baseHeight[0] = rootHeight;
                    boolean keyboardOpen = baseHeight[0] > 0 && (baseHeight[0] - h) > dp(160);
                    boolean hide = keyboardOpen && currentTab == TAB_CHAT && webActive && !KkUi.isWide(MainActivity.this);
                    int want = hide ? View.GONE : View.VISIBLE;
                    if (bottomNav.getVisibility() != want) bottomNav.setVisibility(want);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    private void startEngineTicker() {
        if (engineTicker != null) return;
        engineTicker = new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || isDestroyed()) return;
                try {
                    if (activityResumed && (currentTab == TAB_ENGINE || currentTab == TAB_SETTINGS || currentTab == TAB_CHAT)) {
                        refreshEngineUi();
                        if (currentTab == TAB_SETTINGS) refreshSettingsUi();
                        refreshStorageInfoAsync(false);
                    }
                    if (activityResumed) maybeRunAutoBackup();
                } catch (Exception ignored) {
                }
                ui.postDelayed(this, 2000);
            }
        };
        ui.postDelayed(engineTicker, 2000);
    }

    // ==== HOME_UI_PLACEHOLDER ====


    /** 停止手机本机引擎（释放内存并结束 guest 内的 node 与 proot）。 */
    private void stopLocalEngine() {
        try {
            LocalEngine.get(this).stop();
        } catch (Exception ignored) {
        }
        localStarting = false;
        enginePhaseText = "";
        engineErrorText = "";
        engineExitText = "";
        try {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Exception ignored) {
        }
        if (localProgress != null) localProgress.setVisibility(View.GONE);
        if (MODE_LOCAL.equals(runMode) && webActive) {
            // 本机引擎已主动停止：不强制跳 Tab，只让对话页回到启动页，避免继续显示已失效的网页
            webActive = false;
            pageFailed = false;
            if (webContainer != null) webContainer.setVisibility(View.GONE);
            if (webView != null) {
                try {
                    webView.onPause();
                } catch (Exception ignored) {
                }
            }
            applyTabVisibility();
        }
        refreshEngineUi();
        refreshSettingsUi();
        toast("本机引擎已停止");
        // 停止后的空闲时间适合做每日自动备份（此时 .dsh 不再被写入，数据一致）
        if (ui != null) ui.postDelayed(this::maybeRunAutoBackup, 1600);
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
                + "当前状态：" + (ignoring ? "已允许后台不受限制" : "仍受系统省电策略限制，建议去设置");
        if (!ignoring) {
            KkDialog.show(this, "后台保活设置", msg,
                    "去设置", () -> openBatteryOptimizationSettings(),
                    "关闭", null,
                    "应用详情", () -> openAppDetailsSettings());
        } else {
            KkDialog.show(this, "后台保活设置", msg,
                    "去设置", () -> openBatteryOptimizationSettings(),
                    "关闭", null, null, null);
        }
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
        engineErrorText = "";
        engineExitText = "";
        applyModeUi();
        refreshEngineUi();
        refreshSettingsUi();
        if (MODE_REMOTE.equals(mode)) {
            String saved = prefs.getString(KEY_URL, "");
            if (!TextUtils.isEmpty(saved) && isLoopbackUrl(saved)) saved = "";
            if (urlInput != null && TextUtils.isEmpty(urlInput.getText().toString())) urlInput.setText(saved);
        } else {
            String savedLocal = prefs.getString(KEY_LOCAL_URL, "");
            if (!TextUtils.isEmpty(savedLocal)) {
                LocalEngine eng = LocalEngine.get(this);
                if (eng.isRunning() && !TextUtils.isEmpty(eng.getReadyUrl())) currentUrl = eng.getReadyUrl();
            }
        }
    }

    private void styleModeTab(LinearLayout tab, KkIconView icon, TextView title, TextView sub, boolean active) {
        if (tab == null) return;
        tab.setBackground(KkUi.round(this, active ? KkUi.SURFACE : 0x00000000, 12,
                active ? KkUi.STROKE : 0, active ? 1 : 0));
        tab.setElevation(active ? dp(1) : 0);
        if (icon != null) icon.setIconColor(active ? KkUi.ACCENT : KkUi.TEXT_DIM);
        if (title != null) title.setTextColor(active ? KkUi.ACCENT_DEEP : KkUi.TEXT_SUB);
        if (sub != null) sub.setTextColor(active ? KkUi.TEXT_SUB : KkUi.TEXT_DIM);
    }

    private void applyModeUi() {
        boolean local = MODE_LOCAL.equals(runMode);
        if (localCard != null) localCard.setVisibility(local ? View.VISIBLE : View.GONE);
        if (remoteCard != null) remoteCard.setVisibility(local ? View.GONE : View.VISIBLE);
        if (homeQuickSection != null) homeQuickSection.setVisibility(local ? View.VISIBLE : View.GONE);
        if (!local) refreshClipboardHint();
        styleModeTab(localModeTab, localModeIcon, localModeTitle, localModeSub, local);
        styleModeTab(remoteModeTab, remoteModeIcon, remoteModeTitle, remoteModeSub, !local);
        styleSettingsModeTabs();
    }

    /** 启动/恢复手机本机 DSH 引擎。manual=true 时失败会弹日志对话框。 */
    private void startLocalMode(boolean manual) {
        final LocalEngine engine = LocalEngine.get(this);
        if (engine.isRunning() && !TextUtils.isEmpty(engine.getReadyUrl())) {
            localStarting = false;
            engineErrorText = "";
            engineExitText = "";
            enginePhaseText = "服务已就绪";
            engineIndeterminate = false;
            enginePercent = 100;
            refreshEngineUi();
            currentUrl = engine.getReadyUrl();
            openWeb(currentUrl);
            return;
        }
        if (engine.isStarting()) {
            // Activity 被系统回收/重建后重新接回仍在进行的下载、解压或启动：只换监听器，不重启、不清进度
            localStarting = true;
            engineErrorText = "";
            engineExitText = "";
            String liveText = engine.getCurrentPhaseText();
            if (!TextUtils.isEmpty(liveText)) enginePhaseText = liveText;
            else if (TextUtils.isEmpty(enginePhaseText)) enginePhaseText = "正在准备本机引擎…";
            engineIndeterminate = engine.getCurrentPhaseIndeterminate();
            enginePercent = engine.getCurrentPhasePercent();
            ensureNotificationPermission();
            try {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } catch (Exception ignored) {
            }
            // 后台保活服务：先让引擎进入 starting 状态再拉起服务，避免服务误判“无任务”而立即退出
            engine.start(buildLocalListener(engine, manual));
            LocalEngineService.start(this);
            refreshEngineUi();
            refreshSettingsUi();
            if (manual) toast("本机引擎正在后台继续准备，进度已同步…");
            return;
        }
        if (localStarting) {
            if (manual) toast("本机引擎正在启动，请稍候…");
            return;
        }
        if (!LocalEngine.isSupportedAbi()) {
            String m = "本机引擎目前只内置 arm64-v8a（64 位 ARM）运行时，这台设备的 CPU 架构不受支持；可改用「连接电脑」模式。";
            engineErrorText = m;
            localStatus.setText(m);
            localStatus.setTextColor(WARN);
            refreshEngineUi();
            if (manual) KkDialog.alert(this, "无法本机运行", m, "知道了", null);
            return;
        }
        localStarting = true;
        engineErrorText = "";
        engineExitText = "";
        enginePhaseText = "正在检查本机运行环境…";
        enginePercent = 0;
        engineIndeterminate = true;
        ensureNotificationPermission();
        try {
            // 首次解压/启动期间保持屏幕常亮，避免熄屏后 CPU 休眠拖慢解压（就绪后释放）
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Exception ignored) {
        }
        // 启动前台保活服务：下载/解压/启动期间持有 WakeLock，之后常驻低优先级通知，切到后台任务也不断
        LocalEngineService.start(this);
        if (localProgress != null) {
            localProgress.setVisibility(View.VISIBLE);
            localProgress.setIndeterminate(true);
        }
        refreshEngineUi();
        refreshSettingsUi();
        // 启动前台保活服务：先启动引擎使其处于 starting，再拉起服务（下载/解压/启动期间持有 WakeLock）
        engine.start(buildLocalListener(engine, manual));
        LocalEngineService.start(this);
    }

    private LocalEngine.Listener buildLocalListener(final LocalEngine engine, final boolean manual) {
        return new LocalEngine.Listener() {
            @Override
            public void onPhase(String text, boolean indeterminate, int percent) {
                ui.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    enginePhaseText = text == null ? "" : text;
                    engineIndeterminate = indeterminate;
                    enginePercent = percent;
                    if (localProgress != null) {
                        localProgress.setVisibility(View.VISIBLE);
                        localProgress.setIndeterminate(indeterminate);
                        if (!indeterminate && percent > 0) localProgress.setProgress(percent);
                    }
                    refreshEngineUi();
                });
            }

            @Override
            public void onReady(String url) {
                ui.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    localStarting = false;
                    engineReadyAt = System.currentTimeMillis();
                    engineErrorText = "";
                    engineExitText = "";
                    enginePhaseText = "服务已就绪";
                    engineIndeterminate = false;
                    enginePercent = 100;
                    try {
                        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    } catch (Exception ignored) {
                    }
                    if (localProgress != null) localProgress.setVisibility(View.GONE);
                    prefs.edit().putString(KEY_MODE, MODE_LOCAL).putString(KEY_LOCAL_URL, url).apply();
                    currentUrl = url;
                    refreshEngineUi();
                    refreshSettingsUi();
                    openWeb(url);
                });
            }

            @Override
            public void onError(String message) {
                ui.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    localStarting = false;
                    try {
                        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    } catch (Exception ignored) {
                    }
                    if (localProgress != null) localProgress.setVisibility(View.GONE);
                    String shortMsg = message == null ? "启动失败" : message;
                    if (shortMsg.length() > 420) shortMsg = shortMsg.substring(0, 420) + "…";
                    engineErrorText = shortMsg;
                    enginePhaseText = "";
                    refreshEngineUi();
                    refreshSettingsUi();
                    if (manual) {
                        String brief = briefTail(engine.tailText());
                        String body = message + (TextUtils.isEmpty(brief) ? "" : "\n\n最近日志：\n" + brief);
                        KkDialog.show(MainActivity.this, "本机引擎启动失败", body,
                                "查看完整日志", () -> showEngineLogDialog(),
                                "重试启动", () -> startLocalMode(true),
                                "关闭", null);
                    }
                });
            }

            @Override
            public void onExit(int code, String tail) {
                ui.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    boolean wasStarting = localStarting;
                    localStarting = false;
                    try {
                        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    } catch (Exception ignored) {
                    }
                    if (localProgress != null) localProgress.setVisibility(View.GONE);
                    String msg = "引擎已退出（code=" + code + "）" + (TextUtils.isEmpty(briefTail(tail)) ? "" : "\n" + briefTail(tail));
                    if (wasStarting) {
                        engineErrorText = msg;
                        enginePhaseText = "";
                    } else {
                        engineExitText = msg;
                        enginePhaseText = "";
                    }
                    refreshEngineUi();
                    refreshSettingsUi();
                    if (webContainer != null && webContainer.getVisibility() == View.VISIBLE && webActive) {
                        pageFailed = true;
                        showLoadError("本机引擎已退出（code=" + code + "）\n" + briefTail(tail));
                    }
                });
            }
        };
    }

    // ------------------------------------------------------------------
    // 原生全量目录选择器：把 Android 系统 SAF 目录选择结果转成 guest 路径并回填给 DSH 目录选择器
    // ------------------------------------------------------------------

    private void startNativeFolderPicker() {
        final LocalEngine eng = LocalEngine.get(this);
        if (!eng.hasFullStorageAccess()) {
            KkDialog.show(this, "需要「所有文件访问」权限",
                    "要让工作区访问手机内部存储和 SD 卡里的任意文件夹，需要先授予 KK Go「所有文件访问」权限。授权后返回即可重新选择。",
                    "去授权", this::requestAllFilesAccess,
                    "取消", null, null, null);
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
            if (Build.VERSION.SDK_INT >= 26) {
                try {
                    i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                            Uri.parse("content://com.android.externalstorage.documents/document/primary%3A"));
                } catch (Exception ignored) {
                }
            }
            startActivityForResult(i, REQ_PICK_FOLDER);
        } catch (ActivityNotFoundException e) {
            toast("这台手机没有可用的系统文件选择器");
        } catch (Exception e) {
            toast("打开系统文件选择器失败：" + shortErr(e));
        }
    }

    /** SAF 目录树 URI → guest 内可访问路径（内部存储映射为 /sdcard，SD 卡为 /storage/<卷ID>）。 */
    private String resolveTreeUriToGuestPath(Uri treeUri) {
        try {
            if (treeUri == null) return null;
            String auth = treeUri.getAuthority() == null ? "" : treeUri.getAuthority();
            String docId = null;
            try {
                docId = DocumentsContract.getTreeDocumentId(treeUri);
            } catch (Exception ignored) {
            }
            if (TextUtils.isEmpty(docId)) {
                // 兼容部分厂商/下载提供方返回的 tree URI：.../tree/<encoded docId>
                String seg = treeUri.getLastPathSegment();
                if (!TextUtils.isEmpty(seg) && seg.contains("/tree/")) seg = seg.substring(seg.lastIndexOf("/tree/") + 6);
                if (seg != null && seg.startsWith("tree/")) seg = seg.substring(5);
                docId = seg;
            }
            if (TextUtils.isEmpty(docId)) return null;
            if (!docId.contains(":") && !docId.startsWith("raw:")) docId = Uri.decode(docId);
            String rel = null;
            if (docId.startsWith("raw:")) {
                String raw = docId.substring(4);
                while (raw.startsWith("/")) raw = raw.substring(1);
                if (raw.startsWith("storage/emulated/0")) {
                    rel = raw.substring("storage/emulated/0".length());
                    while (rel.startsWith("/")) rel = rel.substring(1);
                } else if (raw.startsWith("storage/")) {
                    String rest = raw.substring("storage/".length());
                    int slash = rest.indexOf('/');
                    String vol = slash < 0 ? rest : rest.substring(0, slash);
                    String sub = slash < 0 ? "" : rest.substring(slash + 1);
                    File dir = new File(new File("/storage", vol), sub);
                    if (!dir.isDirectory() || !dir.canRead()) return null;
                    return dir.getCanonicalPath();
                } else {
                    return null;
                }
            } else {
                int colon = docId.indexOf(':');
                if (colon <= 0) return null;
                String vol = docId.substring(0, colon);
                rel = docId.substring(colon + 1);
                if (!"primary".equalsIgnoreCase(vol) && !vol.matches("[A-Za-z0-9-]+")) return null;
                if (!"primary".equalsIgnoreCase(vol)) {
                    while (rel.startsWith("/")) rel = rel.substring(1);
                    if (rel.contains("..")) return null;
                    File base = new File("/storage", vol);
                    File dir = rel.isEmpty() ? base : new File(base, rel);
                    if (!dir.isDirectory() || !dir.canRead()) return null;
                    String canonBase = base.getCanonicalPath();
                    String canonDir = dir.getCanonicalPath();
                    if (!canonDir.equals(canonBase) && !canonDir.startsWith(canonBase + File.separator)) return null;
                    return dir.getAbsolutePath();
                }
                // primary 卷：兼容 raw: 解析出的前导斜杠
                while (rel.startsWith("/")) rel = rel.substring(1);
            }
            if (rel.contains("..")) return null;
            File base = new File("/storage/emulated/0");
            File dir = rel.isEmpty() ? base : new File(base, rel);
            if (!dir.isDirectory() || !dir.canRead()) return null;
            String canonBase = base.getCanonicalPath();
            String canonDir = dir.getCanonicalPath();
            if (!canonDir.equals(canonBase) && !canonDir.startsWith(canonBase + File.separator)) return null;
            return rel.isEmpty() ? "/sdcard" : "/sdcard/" + rel;
        } catch (Exception e) {
            return null;
        }
    }

    private void deliverNativeFolderPick(String guestPath) {
        if (webView == null || !webActive) return;
        try {
            String js = "window.KKGoMobile && window.KKGoMobile.onNativeFolderPicked && window.KKGoMobile.onNativeFolderPicked("
                    + JSONObject.quote(guestPath) + ");";
            webView.evaluateJavascript(js, null);
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------
    // 内核独立更新 / 切换 / 回退（轻量 APK：基础系统与内核分离）
    // ------------------------------------------------------------------

    private void checkKernelUpdate() {
        if (kernelUpdateBusy || localStarting) {
            toast("当前有任务正在进行，请稍候再试");
            return;
        }
        final LocalEngine eng = LocalEngine.get(this);
        if (!eng.isRootfsReady()) {
            KkDialog.alert(this, "基础系统尚未安装", "当前只安装了轻量 APK。请先到「引擎中心」点「安装并启动引擎」，完成基础系统安装后即可独立检查/更新/回退内核。", "知道了", null);
            return;
        }
        if (eng.isRunning()) {
            KkDialog.show(this, "先停止本机引擎再检查更新",
                    "检查并更新内核需要先停止正在运行的本机引擎。若发现新内核，下载与解压完成后会自动重启引擎；工作区、会话与配置不受影响。",
                    "停止并检查", () -> {
                        try {
                            eng.stop();
                        } catch (Exception ignored) {
                        }
                        localStarting = false;
                        ui.postDelayed(this::doCheckKernelUpdate, 700);
                    },
                    "取消", null, null, null);
            return;
        }
        doCheckKernelUpdate();
    }

    private void doCheckKernelUpdate() {
        if (kernelUpdateBusy) return;
        kernelUpdateBusy = true;
        kernelPhaseText = "正在检查内核更新源…";
        kernelPercent = 0;
        kernelIndeterminate = true;
        toast("正在检查内核更新源…");
        final LocalEngine eng = LocalEngine.get(this);
        final String currentDsh = eng.getDshVersion();
        final String currentNode = eng.getNodeVersion();
        final int installedCount = eng.listInstalledKernels().size();
        new Thread(() -> {
            String error = null;
            RuntimeStore.Manifest manifest = null;
            RuntimeStore.Component latestNew = null;
            RuntimeStore.Component latestAny = null;
            try {
                manifest = eng.getRuntimeStore().fetchManifest();
                if (manifest != null && !manifest.kernels.isEmpty()) {
                    latestAny = manifest.kernels.get(0);
                    for (RuntimeStore.Component k : manifest.kernels) {
                        if (!k.isValid()) continue;
                        if (RuntimeStore.isNewerKernel(k, currentDsh, currentNode)
                                && !eng.getRuntimeStore().isRuntimeReady(RuntimeStore.safeId(k.id))) {
                            latestNew = k;
                            break;
                        }
                    }
                }
            } catch (Exception e) {
                error = shortErr(e);
            }
            final RuntimeStore.Component fNew = latestNew;
            final RuntimeStore.Component fAny = latestAny;
            final String fErr = error;
            ui.post(() -> {
                kernelUpdateBusy = false;
                kernelPhaseText = "";
                if (isFinishing() || isDestroyed()) return;
                if (fErr != null || (fAny == null && fNew == null)) {
                    LocalEngineService.onEngineStoppedFromEngine();
                    KkDialog.show(this, "检查内核更新失败",
                            "暂时无法连接内核更新源，请检查网络后重试。\n\n当前内核：DSH " + currentDsh + " · Node " + currentNode
                                    + (fErr == null ? "" : "\n\n原因：" + fErr),
                            "重新检查", this::doCheckKernelUpdate,
                            installedCount > 1 ? "管理已安装内核" : "关闭",
                            installedCount > 1 ? this::showKernelSwitchDialog : null,
                            null, null);
                    return;
                }
                refreshEngineUi();
                if (fNew != null) {
                    String notes = TextUtils.isEmpty(fNew.notes) ? "" : "\n\n更新内容：" + fNew.notes;
                    String body = "当前内核：DSH " + currentDsh + " · Node " + currentNode
                            + "\n\n发现新内核：" + fNew.name
                            + "\nDSH " + fNew.dshVersion + " · Node " + fNew.nodeVersion
                            + "\n内核包：" + formatBytes(fNew.size) + "（只下载内核，不重装 APK，也不用重下基础系统）"
                            + notes
                            + "\n\n更新过程：下载内核包 → 后台解压到独立目录 → 校验 → 自动切换并重启引擎。旧内核会保留，可随时回退。";
                    KkDialog.show(this, "发现新内核", body,
                            "下载并更新", () -> startKernelInstall(fNew),
                            "取消", null,
                            installedCount > 1 ? "管理已安装内核" : null,
                            installedCount > 1 ? this::showKernelSwitchDialog : null);
                } else {
                    String body = "当前内核已是最新。\n\n当前内核：DSH " + currentDsh + " · Node " + currentNode
                            + "\n最新内核：" + fAny.name
                            + "\nDSH " + fAny.dshVersion + " · Node " + fAny.nodeVersion
                            + "\n\n以后发布新内核时，这里可以直接单独下载升级，无需重装 APK，也无需重新下载基础系统。";
                    KkDialog.show(this, "内核已是最新", body,
                            "知道了", null,
                            installedCount > 1 ? "切换 / 回退内核" : "关闭",
                            installedCount > 1 ? this::showKernelSwitchDialog : null,
                            "重新检查", this::doCheckKernelUpdate);
                }
            });
        }, "kkgo-kernel-check").start();
    }

    private void startKernelInstall(final RuntimeStore.Component kernel) {
        if (kernelUpdateBusy || localStarting) {
            toast("当前有任务正在进行，请稍候再试");
            return;
        }
        final LocalEngine eng = LocalEngine.get(this);
        if (eng.isRunning()) {
            KkDialog.show(this, "安装内核前需要重启引擎",
                    "将先停止本机引擎，下载并解压新内核，完成后自动重新启动。工作区、会话与配置不受影响。",
                    "继续安装", () -> doStartKernelInstall(kernel),
                    "取消", null, null, null);
            return;
        }
        doStartKernelInstall(kernel);
    }

    private void doStartKernelInstall(final RuntimeStore.Component kernel) {
        if (kernelUpdateBusy) return;
        final LocalEngine eng = LocalEngine.get(this);
        kernelUpdateBusy = true;
        localStarting = true;
        engineErrorText = "";
        engineExitText = "";
        enginePhaseText = "正在准备下载内核 " + kernel.name + "…";
        engineIndeterminate = true;
        enginePercent = 0;
        ensureNotificationPermission();
        LocalEngineService.startForKernelUpdate(this);
        try {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Exception ignored) {
        }
        refreshEngineUi();
        refreshSettingsUi();
        toast("开始下载并安装新内核；可切到后台，完成后会自动重启引擎");
        new Thread(() -> {
            String error = null;
            try {
                if (eng.isRunning()) {
                    eng.stop();
                    Thread.sleep(800);
                }
                LocalEngine.Listener listener = buildLocalListener(eng, false);
                eng.attachListener(listener);
                eng.installKernelFromUi(kernel, (text, indeterminate, percent) -> {
                    ui.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        enginePhaseText = text == null ? "" : text;
                        engineIndeterminate = indeterminate;
                        enginePercent = percent;
                        refreshEngineUi();
                    });
                });
            } catch (Throwable t) {
                error = LocalEngine.describeErrorPublic(t);
            }
            final String fErr = error;
            ui.post(() -> {
                kernelUpdateBusy = false;
                localStarting = false;
                try {
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                } catch (Exception ignored) {
                }
                if (isFinishing() || isDestroyed()) return;
                if (fErr != null) {
                    LocalEngineService.finishKernelHold();
                    engineErrorText = "内核更新失败：" + fErr;
                    enginePhaseText = "";
                    refreshEngineUi();
                    refreshSettingsUi();
                    KkDialog.show(this, "内核更新失败",
                            "新内核未启用，仍使用原内核，数据未受影响。\n\n原因：" + fErr
                                    + "\n\n已下载的分片和已解压进度会保留，网络恢复后可重试继续。",
                            "重试更新", () -> startKernelInstall(kernel),
                            "查看日志", () -> showEngineLogDialog(),
                            "关闭", null);
                    return;
                }
                LocalEngineService.finishKernelHold();
                enginePhaseText = "内核已切换到 " + kernel.name + "，正在重新启动引擎…";
                engineIndeterminate = true;
                enginePercent = 0;
                refreshEngineUi();
                toast("内核已更新，正在重启本机引擎…");
                ui.postDelayed(() -> {
                    if (!isFinishing() && !isDestroyed()) startLocalMode(false);
                }, 350);
            });
        }, "kkgo-kernel-install").start();
    }

    private void showKernelSwitchDialog() {
        if (kernelUpdateBusy || localStarting) {
            toast("当前有任务正在进行，请稍候再试");
            return;
        }
        final LocalEngine eng = LocalEngine.get(this);
        if (!eng.isRootfsReady()) {
            KkDialog.alert(this, "基础系统尚未安装", "请先启动一次本机引擎，完成基础系统安装后再管理内核。", "知道了", null);
            return;
        }
        final List<RuntimeStore.Installed> list = eng.listInstalledKernels();
        if (list.size() <= 1) {
            KkDialog.alert(this, "暂无其他可切换内核", "当前只安装了一个内核。点击「检查内核更新」可下载新内核；安装新内核后，旧内核会自动保留用于一键回退。", "知道了", null);
            return;
        }
        final String prev = eng.getRuntimeStore().getPreviousId();
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            RuntimeStore.Installed ins = list.get(i);
            StringBuilder sb = new StringBuilder();
            sb.append(ins.name).append("  ·  DSH ").append(ins.dshVersion).append(" / Node ").append(ins.nodeVersion);
            if (ins.active) sb.append("（当前）");
            if (!prev.isEmpty() && prev.equals(ins.id) && !ins.active) sb.append("（上一版）");
            labels[i] = sb.toString();
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle("切换 / 回退内核")
                .setItems(labels, (d, which) -> {
                    RuntimeStore.Installed ins = list.get(which);
                    if (ins.active) {
                        toast("这个内核正在使用中");
                        return;
                    }
                    confirmKernelSwitch(ins);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmKernelSwitch(final RuntimeStore.Installed target) {
        final LocalEngine eng = LocalEngine.get(this);
        boolean running = eng.isRunning();
        String currentName = "";
        for (RuntimeStore.Installed ins : eng.listInstalledKernels()) {
            if (ins.active) currentName = ins.name + "（DSH " + ins.dshVersion + "）";
        }
        KkDialog.show(this, "切换到指定内核",
                "将从「" + currentName + "」切换到「" + target.name + "（DSH " + target.dshVersion + " · Node "
                        + target.nodeVersion + "）」。\n\n" + (running ? "将停止并重启本机引擎，" : "")
                        + "工作区、会话与配置保持不变；原内核会保留在列表里，可随时再切回来。",
                "切换" + (running ? "并重启" : ""), () -> {
                    try {
                        if (eng.isRunning()) eng.stop();
                        localStarting = false;
                        eng.switchActiveKernel(target.id);
                        toast("已切换内核：" + target.name);
                        refreshEngineUi();
                        refreshSettingsUi();
                        ui.postDelayed(() -> {
                            if (!isFinishing() && !isDestroyed()) startLocalMode(false);
                        }, 650);
                    } catch (Exception e) {
                        KkDialog.alert(this, "切换内核失败", shortErr(e), "知道了", null);
                    }
                },
                "取消", null, null, null);
    }

    private void confirmRestartEngine() {
        final LocalEngine eng = LocalEngine.get(this);
        if (localStarting || eng.isStarting()) {
            toast("引擎正在启动中，请稍候再重启");
            return;
        }
        boolean running = eng.isRunning();
        String msg = running
                ? "将停止当前引擎并重新启动本机 DSH 服务，工作区与设置数据不会丢失。"
                : "将重新启动本机引擎；如果运行时尚未安装，首次会自动解压约 1.6 GB 文件。";
        KkDialog.show(this, "重启本机引擎", msg,
                "立即重启", this::restartEngineNow,
                "取消", null, null, null);
    }

    /** 立即停止并重启本机引擎（重启期间回到启动进度）。 */
    private void restartEngineNow() {
        try {
            LocalEngine.get(this).stop();
        } catch (Exception ignored) {
        }
        localStarting = false;
        engineErrorText = "";
        engineExitText = "";
        enginePhaseText = "正在重新启动引擎…";
        engineIndeterminate = true;
        enginePercent = 0;
        if (localProgress != null) {
            localProgress.setVisibility(View.VISIBLE);
            localProgress.setIndeterminate(true);
        }
        refreshEngineUi();
        toast("正在重启本机引擎…");
        ui.postDelayed(() -> {
            if (!isFinishing() && !isDestroyed()) startLocalMode(true);
        }, 1100);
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
        KkDialog.showLog(this, "本机引擎日志",
                "解包器 / proot / DSH 完整输出 · 可上下滑动 · 点「复制日志」发给开发者", log);
    }

    private void setStatus(String msg, int color) {
        if (connectStatus == null) return;
        connectStatus.setText(msg);
        if (TextUtils.isEmpty(msg)) {
            connectStatus.setVisibility(View.GONE);
            return;
        }
        int fg, bg;
        if (color == WARN) {
            fg = KkUi.WARN;
            bg = KkUi.WARN_SOFT;
        } else if (color == OK) {
            fg = KkUi.OK;
            bg = KkUi.OK_SOFT;
        } else if (color == KkUi.AMBER) {
            fg = KkUi.AMBER;
            bg = KkUi.AMBER_SOFT;
        } else {
            fg = KkUi.TEXT_SUB;
            bg = KkUi.ACCENT_TINT;
        }
        connectStatus.setTextColor(fg);
        connectStatus.setBackground(KkUi.round(this, bg, 10));
        connectStatus.setVisibility(View.VISIBLE);
    }

    private void testConnection() {
        String raw = urlInput.getText() == null ? "" : urlInput.getText().toString().trim();
        if (TextUtils.isEmpty(raw)) {
            setStatus("请先填写地址", WARN);
            return;
        }
        final String url = normalizeUrl(raw, tokenInput.getText() == null ? "" : tokenInput.getText().toString().trim());
        setStatus("正在测试 " + LocalEngine.redactSecrets(url) + " …", TEXT_DIM);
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
                conn.setRequestProperty("User-Agent", "KKGoMobile/" + APP_VERSION);
                int code = conn.getResponseCode();
                if (code >= 200 && code < 400) {
                    result = "连接成功（HTTP " + code + "），可以进入。";
                    color = OK;
                } else if (code == 401 || code == 403) {
                    result = "服务器可达，但访问被拒绝（HTTP " + code + "）：请检查 token 是否最新。";
                    color = KkUi.AMBER;
                } else if (code < 500) {
                    result = "服务器可达（HTTP " + code + "），可以尝试进入。";
                    color = OK;
                } else {
                    result = "服务器返回异常（HTTP " + code + "）。";
                    color = WARN;
                }
            } catch (Exception e) {
                result = "连不上：" + shortErr(e) + "\n请确认手机和电脑在同一 Wi-Fi / 组网，地址端口正确，且电脑端防火墙已放行端口。";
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
                "① 电脑端准备（任选一种）：\n" +
                "   · 打开 KK Go 电脑端，开启「手机访问」；\n" +
                "   · 或在你自己的 DeepSeek Harness 中安装 kkgo-dsh-mobile-link 插件（无需 KK Go 电脑端），打开侧栏「手机连接」。\n\n" +
                "② 复制/扫描带 token 的地址，例如\n" +
                "   http://192.168.1.8:18633/?token=xxxx\n" +
                "   或点本页「扫一扫」直接识别面板里的二维码。\n\n" +
                "③ 手机和电脑需网络互通：同一 Wi-Fi 用局域网 IP；不在同一网络可用 Tailscale / ZeroTier 组网（会自动列出组网地址）；电脑防火墙需放行端口。\n\n" +
                "④ token 随 DSH / 电脑端重启会变化，若提示 401/403，重新扫码或刷新插件面板后再复制最新地址。\n\n" +
                "提示：kkgo://connect?url=... 深链同样只接受本机/局域网/组网地址，并会先弹确认框。";
        KkDialog.alert(this, "如何连接电脑或 DSH 插件", msg, "知道了", null);
    }

    // ---------------------------------------------------------------------
    // 引擎中心页
    // ---------------------------------------------------------------------

    private ScrollView buildEnginePage() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(BG);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = KkUi.column(this);
        KkUi.applyPagePadding(this, col);
        sv.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        col.addView(KkUi.pageHeader(this, "引擎中心", "本机运行环境、内核状态与运行时工具"), KkUi.lpMatchWrap());

        // 状态总览：不再套一层大边框/卡片，直接把状态、地址与主操作平铺，小屏少占 20dp 以上
        LinearLayout statusCard = KkUi.column(this);
        statusCard.setPadding(dp(2), 0, dp(2), 0);
        LinearLayout.LayoutParams sclp = KkUi.lpWithTop(this, 8);

        LinearLayout head = KkUi.row(this);
        engStatusPill = KkUi.text(this, "● 准备中", 11f, KkUi.ACCENT_DEEP, true);
        engStatusPill.setSingleLine(true);
        head.addView(engStatusPill);
        View spacer = new View(this);
        head.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        engPortText = KkUi.text(this, "127.0.0.1:18632", 10.5f, KkUi.TEXT_DIM, false);
        engPortText.setSingleLine(true);
        engPortText.setEllipsize(TextUtils.TruncateAt.START);
        head.addView(engPortText);
        statusCard.addView(head, KkUi.lpMatchWrap());

        engHeadline = KkUi.text(this, "本机引擎", 15.5f, KkUi.TEXT, true);
        LinearLayout.LayoutParams hlp = KkUi.lpMatchWrap();
        hlp.topMargin = dp(5);
        statusCard.addView(engHeadline, hlp);

        engSubline = KkUi.text(this, "DSH · Node.js · Python 离线运行时", 11.5f, KkUi.TEXT_DIM, false);
        engSubline.setLineSpacing(dp(1.5f), 1.05f);
        LinearLayout.LayoutParams slp = KkUi.lpMatchWrap();
        slp.topMargin = dp(4);
        statusCard.addView(engSubline, slp);

        engProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        engProgress.setIndeterminate(true);
        engProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(KkUi.ACCENT));
        engProgress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(KkUi.ACCENT));
        engProgress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFE6EEFB));
        engProgress.setBackground(KkUi.round(this, 0xFFE6EEFB, 99));
        engProgress.setVisibility(View.GONE);
        LinearLayout.LayoutParams pgLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
        pgLp.topMargin = dp(10);
        statusCard.addView(engProgress, pgLp);

        engProgressText = KkUi.text(this, "正在读取引擎状态…", 12.3f, KkUi.TEXT_SUB, false);
        engProgressText.setLineSpacing(dp(2), 1.06f);
        LinearLayout.LayoutParams ptLp = KkUi.lpMatchWrap();
        ptLp.topMargin = dp(8);
        statusCard.addView(engProgressText, ptLp);

        LinearLayout btnRow = KkUi.row(this);
        LinearLayout.LayoutParams brlp = KkUi.lpMatchWrap();
        brlp.topMargin = dp(9);
        statusCard.addView(btnRow, brlp);
        engPrimaryBtn = KkUi.primaryButton(this, "启动本机引擎");
        engPrimaryBtn.setOnClickListener(v -> onEnginePrimaryClicked());
        btnRow.addView(engPrimaryBtn, new LinearLayout.LayoutParams(0, dp(38), 1f));

        engStopBtn = KkUi.softButton(this, "停止引擎");
        engStopBtn.setOnClickListener(v -> stopLocalEngine());
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(dp(76), dp(38));
        sblp.leftMargin = dp(8);
        btnRow.addView(engStopBtn, sblp);
        col.addView(statusCard, sclp);

        // 内核与运行时
        addSectionLabel(col, "内核与运行时", 14);
        LinearLayout runtimeCard = KkUi.card(this);
        LinearLayout grid1 = KkUi.row(this);
        engKernelVal = addRuntimeTile(grid1, "DSH 内核", 0, "—");
        engNodeVal = addRuntimeTile(grid1, "Node.js", 8, "—");
        runtimeCard.addView(grid1, KkUi.lpMatchWrap());
        LinearLayout grid2 = KkUi.row(this);
        LinearLayout.LayoutParams g2lp = KkUi.lpMatchWrap();
        g2lp.topMargin = dp(7);
        runtimeCard.addView(grid2, g2lp);
        engPythonVal = addRuntimeTile(grid2, "Python", 0, "—");
        engPnpmVal = addRuntimeTile(grid2, "pnpm", 8, "—");

        LinearLayout compatRow = KkUi.infoRow(this, "dsha 兼容模块",
                engCompatVal = KkUi.valueText(this, "—"));
        LinearLayout.LayoutParams crlp = KkUi.lpMatchWrap();
        crlp.topMargin = dp(4);
        runtimeCard.addView(compatRow, crlp);
        LinearLayout envRow = KkUi.infoRow(this, "运行环境",
                engEnvVal = KkUi.valueText(this, "Ubuntu 24.04 · arm64-v8a"));
        runtimeCard.addView(envRow, KkUi.lpMatchWrap());
        col.addView(runtimeCard, KkUi.lpMatchWrap());

        // 内核独立更新（轻量 APK 架构：内核与基础系统分离，可单独检查更新、下载、切换与回退）
        addSectionLabel(col, "内核独立升级", 14);
        LinearLayout kernelCard = KkUi.card(this);
        TextView kernelHint = KkUi.text(this, "基础系统与 DSH 内核分开安装：升级只需下载内核包，随时可切换或回退，无需重装 APK。", 11.8f, KkUi.TEXT_SUB, false);
        kernelHint.setLineSpacing(dp(1.5f), 1.05f);
        kernelCard.addView(kernelHint, KkUi.lpMatchWrap());
        LinearLayout kernelBtnRow = KkUi.row(this);
        LinearLayout.LayoutParams kbrlp = KkUi.lpMatchWrap();
        kbrlp.topMargin = dp(9);
        kernelCard.addView(kernelBtnRow, kbrlp);
        TextView checkKernelBtn = KkUi.softButton(this, "检查内核更新");
        checkKernelBtn.setOnClickListener(v -> checkKernelUpdate());
        kernelBtnRow.addView(checkKernelBtn, new LinearLayout.LayoutParams(0, dp(36), 1f));
        TextView switchKernelBtn = KkUi.softButton(this, "切换 / 回退内核");
        switchKernelBtn.setOnClickListener(v -> showKernelSwitchDialog());
        LinearLayout.LayoutParams sklp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        sklp.leftMargin = dp(8);
        kernelBtnRow.addView(switchKernelBtn, sklp);
        col.addView(kernelCard, KkUi.lpMatchWrap());

        // 引擎操作
        addSectionLabel(col, "引擎操作", 14);
        LinearLayout opCard = KkUi.plainCard(this);
        LinearLayout restartRow = KkUi.actionRow(this, KkIconView.REFRESH, KkUi.ACCENT_SOFT, KkUi.ACCENT,
                "重启引擎", "重新拉起本机 DSH 服务", "", true, false);
        restartRow.setOnClickListener(v -> confirmRestartEngine());
        opCard.addView(restartRow);
        KkUi.addDivider(this, opCard, 54);

        LinearLayout logRow = KkUi.actionRow(this, KkIconView.TERMINAL, KkUi.AMBER_SOFT, KkUi.AMBER,
                "查看引擎日志", "解包器 · proot · DSH 完整输出", "", true, false);
        logRow.setOnClickListener(v -> showEngineLogDialog());
        opCard.addView(logRow);
        KkUi.addDivider(this, opCard, 54);

        LinearLayout healthRow = KkUi.actionRow(this, KkIconView.SHIELD, KkUi.OK_SOFT, KkUi.OK,
                "运行时自检", "检查组件、兼容模块与目录完整性", "", true, false);
        healthRow.setOnClickListener(v -> runRuntimeHealthCheck());
        opCard.addView(healthRow);
        KkUi.addDivider(this, opCard, 54);

        LinearLayout armorRow = KkUi.actionRow(this, KkIconView.SHIELD, KkUi.AMBER_SOFT, KkUi.AMBER,
                "破甲工坊", "提示词工作台：内置 / 自定义 / 一键填入对话", "", true, false);
        armorRow.setOnClickListener(v -> openArmorPage());
        opCard.addView(armorRow);
        KkUi.addDivider(this, opCard, 54);

        LinearLayout shizukuRow = KkUi.actionRow(this, KkIconView.BOLT, KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP,
                "Shizuku 高级权限", "以 ADB shell 身份执行手机宿主命令", "", true, false);
        shizukuRow.setOnClickListener(v -> openShizukuPage());
        opCard.addView(shizukuRow);
        KkUi.addDivider(this, opCard, 54);

        LinearLayout termRow = KkUi.actionRow(this, KkIconView.TERMINAL, KkUi.AMBER_SOFT, KkUi.AMBER,
                "快捷终端", "在手机运行时里执行诊断与常用命令", "", true, false);
        termRow.setOnClickListener(v -> openTerminalPage());
        opCard.addView(termRow);
        KkUi.addDivider(this, opCard, 54);

        LinearLayout diagRow = KkUi.actionRow(this, KkIconView.DIAG, KkUi.ACCENT_SOFT, KkUi.ACCENT,
                "启动诊断记录", "最近 5 次启动失败 / 异常退出记录", "", true, false);
        diagRow.setOnClickListener(v -> openDiagnosticsPage());
        opCard.addView(diagRow);
        KkUi.addDivider(this, opCard, 54);

        LinearLayout backupRow = KkUi.actionRow(this, KkIconView.BACKUP, KkUi.OK_SOFT, KkUi.OK,
                "数据与备份", "备份 / 恢复会话、配置与工作区", "", true, false);
        backupRow.setOnClickListener(v -> openBackupPage());
        opCard.addView(backupRow);
        KkUi.addDivider(this, opCard, 54);

        LinearLayout cleanRow = KkUi.actionRow(this, KkIconView.TRASH, KkUi.WARN_SOFT, KkUi.WARN,
                "清理临时文件", "清理 /tmp 与解包残留，不删除工作区", "", true, false);
        cleanRow.setOnClickListener(v -> confirmCleanupTemp());
        opCard.addView(cleanRow);
        KkUi.addDivider(this, opCard, 54);

        LinearLayout repairRow = KkUi.actionRow(this, KkIconView.SWAP, KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP,
                "轻量自修复", "重装原生库、证书与辅助脚本，保留数据", "", true, false);
        repairRow.setOnClickListener(v -> confirmRepairRuntime());
        opCard.addView(repairRow);
        col.addView(opCard, KkUi.lpMatchWrap());

        // 存储与设备
        addSectionLabel(col, "存储与设备", 14);
        LinearLayout storageCard = KkUi.plainCard(this);

        LinearLayout storageRow = engineInfoRow(KkIconView.STORAGE, KkUi.ACCENT_SOFT, KkUi.ACCENT,
                "运行时占用", "本机 Ubuntu + DSH + Python/pnpm",
                engStorageVal = KkUi.valueText(this, "计算中…"));
        storageCard.addView(storageRow);
        KkUi.addDivider(this, storageCard, 54);

        TextView freeValRef = engFreeVal = KkUi.valueText(this, "计算中…");
        LinearLayout freeRow = engineInfoRow(KkIconView.STORAGE, KkUi.OK_SOFT, KkUi.OK,
                "可用存储", "首次启动建议预留 2 GB 以上", freeValRef);
        storageCard.addView(freeRow);
        KkUi.addDivider(this, storageCard, 54);

        LinearLayout accessRow = KkUi.actionRow(this, KkIconView.SHIELD, KkUi.ACCENT_SOFT, KkUi.ACCENT,
                "文件访问权限", "未授权时使用应用专属目录", "去授权", false, false);
        // 副标题与右侧状态使用动态引用：重新构建可更新的行
        storageCard.addView(rebuildStorageAccessRow(accessRow));
        KkUi.addDivider(this, storageCard, 54);

        LinearLayout batteryRow = KkUi.actionRow(this, KkIconView.BATTERY, KkUi.OK_SOFT, KkUi.OK,
                "后台保活", "建议设为无限制以保持后台运行", "去设置", false, false);
        storageCard.addView(rebuildBatteryRow(batteryRow));
        col.addView(storageCard, KkUi.lpMatchWrap());

        // 最近日志
        addSectionLabel(col, "最近日志", 14);
        LinearLayout logCard = KkUi.card(this);
        FrameLayout logBox = new FrameLayout(this);
        logBox.setBackground(KkUi.round(this, 0xFFF6F8FB, 10));
        int lpad = dp(9);
        engLogPreview = KkUi.text(this, "暂无日志 · 启动引擎后这里会显示最近输出", 10.5f, 0xFF3A475E, false);
        engLogPreview.setTypeface(Typeface.MONOSPACE);
        engLogPreview.setLineSpacing(dp(2), 1.06f);
        engLogPreview.setPadding(lpad, lpad, lpad, lpad);
        logBox.addView(engLogPreview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        logCard.addView(logBox, KkUi.lpMatchWrap());

        TextView allLogBtn = KkUi.tonalButton(this, "查看完整日志");
        allLogBtn.setOnClickListener(v -> showEngineLogDialog());
        LinearLayout.LayoutParams allLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        allLp.topMargin = dp(8);
        logCard.addView(allLogBtn, allLp);
        col.addView(logCard, KkUi.lpMatchWrap());

        return sv;
    }

    private void addSectionLabel(LinearLayout col, String label, int topMarginDp) {
        TextView tv = KkUi.sectionLabel(this, label);
        LinearLayout.LayoutParams lp = KkUi.lpMatchWrap();
        lp.topMargin = dp(topMarginDp);
        lp.bottomMargin = dp(6);
        col.addView(tv, lp);
    }

    private TextView addRuntimeTile(LinearLayout row, String label, int leftMarginDp, String value) {
        LinearLayout tile = KkUi.column(this);
        tile.setBackground(KkUi.round(this, KkUi.SURFACE_SOFT, 10, KkUi.STROKE, 1));
        tile.setPadding(dp(9), dp(8), dp(9), dp(8));
        TextView l = KkUi.text(this, label, 10.5f, KkUi.TEXT_DIM, true);
        tile.addView(l);
        TextView v = KkUi.text(this, value, 13.5f, KkUi.TEXT, true);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams vlp = KkUi.lpMatchWrap();
        vlp.topMargin = dp(3);
        tile.addView(v, vlp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (leftMarginDp > 0) lp.leftMargin = dp(leftMarginDp);
        row.addView(tile, lp);
        return v;
    }

    private LinearLayout engineInfoRow(int iconType, int iconBg, int iconFg,
                                       String title, String subtitle, TextView trailing) {
        LinearLayout r = KkUi.row(this);
        r.setPadding(dp(12), dp(8), dp(12), dp(8));
        FrameLayout badge = KkUi.iconBadge(this, iconType, iconBg, iconFg, 30, 10);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(30), dp(30));
        blp.rightMargin = dp(10);
        r.addView(badge, blp);
        LinearLayout texts = KkUi.column(this);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(KkUi.text(this, title, 13.5f, KkUi.TEXT, true));
        TextView sub = KkUi.text(this, subtitle, 11.5f, KkUi.TEXT_DIM, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = KkUi.lpMatchWrap();
        slp.topMargin = dp(2);
        texts.addView(sub, slp);
        r.addView(texts);
        if (trailing != null) {
            trailing.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.leftMargin = dp(6);
            r.addView(trailing, tlp);
        }
        return r;
    }

    /** 重新创建带动态引用的行：让 engAccessState / engAccessTrail 指到新行里的 TextView。 */
    private LinearLayout rebuildStorageAccessRow(LinearLayout unused) {
        LinearLayout r = KkUi.row(this);
        r.setBackground(KkUi.ripple(KkUi.round(this, KkUi.SURFACE, 0), 0x0F000000));
        r.setClickable(true);
        r.setFocusable(true);
        r.setPadding(dp(12), dp(8), dp(12), dp(8));
        FrameLayout badge = KkUi.iconBadge(this, KkIconView.SHIELD, KkUi.ACCENT_SOFT, KkUi.ACCENT, 30, 10);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(30), dp(30));
        blp.rightMargin = dp(10);
        r.addView(badge, blp);
        LinearLayout texts = KkUi.column(this);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(KkUi.text(this, "文件访问权限", 13.5f, KkUi.TEXT, true));
        engAccessState = KkUi.text(this, "未授权时使用应用专属目录", 11.5f, KkUi.TEXT_DIM, false);
        engAccessState.setSingleLine(true);
        engAccessState.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = KkUi.lpMatchWrap();
        slp.topMargin = dp(2);
        texts.addView(engAccessState, slp);
        r.addView(texts);
        engAccessTrail = KkUi.text(this, "去授权", 11.5f, KkUi.ACCENT_DEEP, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(6);
        r.addView(engAccessTrail, tlp);
        r.setOnClickListener(v -> requestAllFilesAccess());
        return r;
    }

    private LinearLayout rebuildBatteryRow(LinearLayout unused) {
        LinearLayout r = KkUi.row(this);
        r.setBackground(KkUi.ripple(KkUi.round(this, KkUi.SURFACE, 0), 0x0F000000));
        r.setClickable(true);
        r.setFocusable(true);
        r.setPadding(dp(12), dp(8), dp(12), dp(8));
        FrameLayout badge = KkUi.iconBadge(this, KkIconView.BATTERY, KkUi.OK_SOFT, KkUi.OK, 30, 10);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(30), dp(30));
        blp.rightMargin = dp(10);
        r.addView(badge, blp);
        LinearLayout texts = KkUi.column(this);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(KkUi.text(this, "后台保活", 13.5f, KkUi.TEXT, true));
        engKeepAliveState = KkUi.text(this, "建议设为无限制以保持后台运行", 11.5f, KkUi.TEXT_DIM, false);
        engKeepAliveState.setSingleLine(true);
        engKeepAliveState.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = KkUi.lpMatchWrap();
        slp.topMargin = dp(2);
        texts.addView(engKeepAliveState, slp);
        r.addView(texts);
        engKeepAliveTrail = KkUi.text(this, "去设置", 11.5f, KkUi.ACCENT_DEEP, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(6);
        r.addView(engKeepAliveTrail, tlp);
        r.setOnClickListener(v -> showBatteryKeepAliveDialog());
        return r;
    }

    private void onEnginePrimaryClicked() {
        LocalEngine eng = LocalEngine.get(this);
        if (localStarting || eng.isStarting()) {
            toast("引擎正在启动，请稍候…");
            return;
        }
        if (eng.isRunning()) {
            String url = eng.getReadyUrl();
            if (TextUtils.isEmpty(url)) {
                toast("引擎已运行，正在等待服务地址…");
                return;
            }
            currentUrl = url;
            if (webActive && webView != null) {
                selectTab(TAB_CHAT);
            } else {
                openWeb(url);
            }
            return;
        }
        startLocalMode(true);
    }

    private void refreshHomeUi() {
        refreshEngineUi();
    }

    /** 统一刷新首页、引擎中心、设置页中的引擎状态（轻量，可每秒调用）。 */
    private void refreshEngineUi() {
        if (engStatusPill == null) return;
        LocalEngine eng = LocalEngine.get(this);
        boolean running = eng.isRunning();
        boolean starting = localStarting || eng.isStarting();
        boolean installed = eng.isExtracted();
        boolean offlineBundle = eng.isOfflineBundle();

        String pillText;
        int pillFg, pillBg, dotColor;
        if (starting) {
            pillText = "启动中"; pillFg = KkUi.ACCENT_DEEP; pillBg = KkUi.ACCENT_SOFT; dotColor = KkUi.ACCENT;
        } else if (running) {
            pillText = "运行中"; pillFg = KkUi.OK; pillBg = KkUi.OK_SOFT; dotColor = KkUi.OK;
        } else if (installed) {
            pillText = "已停止"; pillFg = KkUi.TEXT_SUB; pillBg = 0xFFF0F3F8; dotColor = KkUi.TEXT_DIM;
        } else {
            pillText = "未安装"; pillFg = KkUi.AMBER; pillBg = KkUi.AMBER_SOFT; dotColor = KkUi.AMBER;
        }
        if (statusDot != null) {
            boolean localMode = MODE_LOCAL.equals(runMode) || isLoopbackUrl(currentUrl);
            if (!localMode && webActive && !pageFailed) statusDot.setBackground(KkUi.round(this, KkUi.OK, 99));
            else statusDot.setBackground(KkUi.round(this, dotColor, 99));
        }

        // 状态改成「圆点 + 文字」：不再用占地方的胶囊底框
        engStatusPill.setText("● " + pillText);
        engStatusPill.setTextColor(pillFg);
        engStatusPill.setBackground(null);
        engStatusPill.setPadding(0, 0, 0, 0);
        engStatusPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        if (homeStatusPill != null) {
            homeStatusPill.setText("● " + pillText);
            homeStatusPill.setTextColor(pillFg);
            homeStatusPill.setBackground(null);
            homeStatusPill.setPadding(0, 0, 0, 0);
            homeStatusPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        }

        int port = eng.getPort();
        if (running || starting) {
            String lan = running ? eng.getLanUrl() : "";
            if (!TextUtils.isEmpty(lan)) engPortText.setText("局域网 :" + port);
            else engPortText.setText("127.0.0.1:" + port);
        } else {
            engPortText.setText("离线本机引擎");
        }

        String kernel = eng.getDshVersion();
        if (engKernelVal != null) engKernelVal.setText(kernel);
        if (engNodeVal != null) engNodeVal.setText(eng.getNodeVersion());
        if (engPythonVal != null) engPythonVal.setText(eng.getPythonVersion());
        if (engPnpmVal != null) engPnpmVal.setText(eng.getPnpmVersion());
        if (engCompatVal != null) {
            engCompatVal.setText(installed ? "已就绪" : "待安装");
            engCompatVal.setTextColor(installed ? KkUi.OK : KkUi.AMBER);
        }
        if (engEnvVal != null) {
            engEnvVal.setText(LocalEngine.isSupportedAbi() ? "Ubuntu 24.04 · arm64-v8a" : "此设备 CPU 架构不受支持");
            engEnvVal.setTextColor(LocalEngine.isSupportedAbi() ? KkUi.TEXT : KkUi.WARN);
        }

        // 首页本机卡：运行/启动时收起重复的说明文案，只留一行状态，小屏更清爽
        if (localDesc != null) localDesc.setVisibility((starting || running) ? View.GONE : View.VISIBLE);

        // 状态文字
        if (starting) {
            engHeadline.setVisibility(View.VISIBLE);
            engSubline.setVisibility(View.VISIBLE);
            String phase = TextUtils.isEmpty(enginePhaseText) ? "正在启动本机引擎…" : enginePhaseText;
            engHeadline.setText(installed ? "正在启动本机引擎" : "正在准备本机引擎");
            if (installed) {
                engSubline.setText("正在加载 DSH 内核与插件，通常需要十几秒；切到后台也会继续运行");
            } else {
                engSubline.setText(offlineBundle
                        ? "完整离线安装包已就绪：首次启动直接从安装包释放并校验基础系统与内核（无需联网），支持后台解压与断点续解，切走再回来不会中断"
                        : "轻量安装包已就绪：首次启动按需下载基础系统（约 290 MB）与内核（约 200 MB），支持断点续传、后台解压，切走再回来不会中断");
            }
            if (kernelUpdateBusy) {
                engHeadline.setText("正在更新 DSH 内核");
                engSubline.setText("仅下载并解压内核包，基础系统与工作区保持不变；旧内核保留可回退");
            }
            engProgressText.setText(phase);
            engProgressText.setTextColor(KkUi.TEXT_SUB);
            engProgress.setVisibility(View.VISIBLE);
            engProgress.setIndeterminate(engineIndeterminate);
            if (!engineIndeterminate && enginePercent > 0) engProgress.setProgress(enginePercent);
            engPrimaryBtn.setText("正在启动…");
            engPrimaryBtn.setEnabled(false);
            engPrimaryBtn.setAlpha(0.62f);
            engPrimaryBtn.setBackground(KkUi.round(this, KkUi.ACCENT, 12));
            engStopBtn.setVisibility(View.GONE);

            if (localProgress != null) {
                localProgress.setVisibility(View.VISIBLE);
                localProgress.setIndeterminate(engineIndeterminate);
                if (!engineIndeterminate && enginePercent > 0) localProgress.setProgress(enginePercent);
            }
            if (localStatus != null) {
                localStatus.setText(phase);
                localStatus.setTextColor(KkUi.TEXT_SUB);
            }
            if (localBtn != null) {
                localBtn.setText("正在准备 / 启动…");
                localBtn.setEnabled(false);
                localBtn.setAlpha(0.62f);
            }
        } else if (running) {
            // 大标题「本机引擎运行中」与「● 运行中」重复，运行态直接隐藏，只保留一行内核/版本摘要
            engHeadline.setVisibility(View.GONE);
            engSubline.setVisibility(View.GONE);
            engProgress.setVisibility(View.GONE);
            engProgressText.setText("DSH " + kernel + " · Node.js " + eng.getNodeVersion() + " · 已就绪");
            engProgressText.setTextColor(KkUi.OK);
            engPrimaryBtn.setText("进入 KK Go 对话");
            engPrimaryBtn.setEnabled(true);
            engPrimaryBtn.setAlpha(1f);
            engPrimaryBtn.setBackground(KkUi.ripple(KkUi.round(this, KkUi.ACCENT, 12), 0x33FFFFFF));
            engStopBtn.setVisibility(View.VISIBLE);
            engStopBtn.setAlpha(1f);
            engStopBtn.setText("停止引擎");
            if (localProgress != null) localProgress.setVisibility(View.GONE);
            if (localStatus != null) {
                localStatus.setText("服务已就绪 · 点击下方进入 KK Go 对话");
                localStatus.setTextColor(KkUi.OK);
            }
            if (localBtn != null) {
                localBtn.setText("进入本机 KK Go");
                localBtn.setEnabled(true);
                localBtn.setAlpha(1f);
            }
        } else {
            engHeadline.setVisibility(View.VISIBLE);
            engSubline.setVisibility(View.VISIBLE);
            boolean hasError = !TextUtils.isEmpty(engineErrorText);
            boolean hasExit = !TextUtils.isEmpty(engineExitText);
            if (hasError) {
                engHeadline.setText("本机引擎启动失败");
                engSubline.setText("可查看日志排查，或点击下方重试");
                engProgressText.setText(engineErrorText);
                engProgressText.setTextColor(KkUi.WARN);
            } else if (hasExit) {
                engHeadline.setText("本机引擎已停止");
                engSubline.setText("引擎进程已退出，可重新启动");
                engProgressText.setText(engineExitText);
                engProgressText.setTextColor(KkUi.AMBER);
            } else if (installed) {
                engHeadline.setText("本机引擎已停止");
                engSubline.setText("已安装运行时，点击下方按钮即可重新启动");
                engProgressText.setText("引擎未运行，工作区与配置已保留");
                engProgressText.setTextColor(KkUi.TEXT_SUB);
            } else {
                engHeadline.setText("尚未安装本机运行时");
                engSubline.setText(offlineBundle
                        ? "完整离线版：首次启动直接从安装包释放基础系统 + 内核（无需联网），支持后台解压与断点续解"
                        : "轻量安装包：首次启动按需下载基础系统 + 内核，支持断点续传与后台解压");
                engProgressText.setText("点击启动，在手机本地安装并运行 DeepSeek Harness");
                engProgressText.setTextColor(KkUi.TEXT_DIM);
            }
            engProgress.setVisibility(View.GONE);
            engPrimaryBtn.setText(hasError || hasExit ? "重试启动" : (installed ? "启动本机引擎" : "安装并启动引擎"));
            engPrimaryBtn.setEnabled(true);
            engPrimaryBtn.setAlpha(1f);
            engPrimaryBtn.setBackground(KkUi.ripple(KkUi.round(this, KkUi.ACCENT, 12), 0x33FFFFFF));
            engStopBtn.setVisibility(View.GONE);
            if (localProgress != null) localProgress.setVisibility(View.GONE);
            if (localStatus != null) {
                if (hasError) {
                    localStatus.setText(engineErrorText);
                    localStatus.setTextColor(WARN);
                } else if (hasExit) {
                    localStatus.setText(engineExitText);
                    localStatus.setTextColor(KkUi.AMBER);
                } else if (installed) {
                    localStatus.setText("本机引擎已停止 · 点击下方按钮重新启动");
                    localStatus.setTextColor(KkUi.TEXT_SUB);
                } else {
                    localStatus.setText("尚未启动 · 点击下方按钮在本机安装并启动 KK Go");
                    localStatus.setTextColor(KkUi.TEXT_SUB);
                }
            }
            if (localBtn != null) {
                localBtn.setText(hasError || hasExit ? "重试启动" : "启动本机 KK Go");
                localBtn.setEnabled(true);
                localBtn.setAlpha(1f);
            }
        }

        // 权限与保活
        if (engAccessState != null) {
            boolean full = eng.hasFullStorageAccess();
            engAccessState.setText(full ? "已获得「所有文件访问」，可直接读写手机共享存储" : "使用应用专属目录挂载为 /sdcard（无需额外权限）");
            engAccessTrail.setText(full ? "已授权" : "去授权");
            engAccessTrail.setTextColor(full ? KkUi.OK : KkUi.ACCENT_DEEP);
        }
        if (engKeepAliveState != null) {
            boolean ignoring = false;
            try {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                ignoring = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
            } catch (Exception ignored) {
            }
            engKeepAliveState.setText(ignoring ? "已允许后台不受限制，可稳定执行长任务" : "建议设为无限制，避免锁屏后引擎被系统冻结");
            engKeepAliveTrail.setText(ignoring ? "已开启" : "去设置");
            engKeepAliveTrail.setTextColor(ignoring ? KkUi.OK : KkUi.ACCENT_DEEP);
        }

        // 最近日志预览
        if (engLogPreview != null) {
            try {
                String tail = eng.tailText();
                if (TextUtils.isEmpty(tail)) {
                    engLogPreview.setText("暂无日志 · 启动引擎后这里会显示最近输出");
                } else {
                    String[] lines = tail.split("\n");
                    int from = Math.max(0, lines.length - 10);
                    StringBuilder sb = new StringBuilder();
                    for (int i = from; i < lines.length; i++) {
                        if (lines[i].trim().isEmpty()) continue;
                        if (sb.length() > 0) sb.append("\n");
                        String line = lines[i];
                        if (line.length() > 150) line = line.substring(0, 150) + "…";
                        sb.append(line);
                    }
                    engLogPreview.setText(sb.length() == 0 ? "暂无日志" : sb.toString());
                }
            } catch (Exception ignored) {
            }
        }
    }

    private void runRuntimeHealthCheck() {
        final LocalEngine eng = LocalEngine.get(this);
        toast("正在自检运行时…");
        new Thread(() -> {
            final String report = eng.healthCheck();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                KkDialog.show(this, "运行时自检", report,
                        "知道了", null,
                        "复制报告", () -> copyPlainText("KK Go 运行时自检", report),
                        null, null);
            });
        }, "kkgo-health-check").start();
    }

    private void confirmCleanupTemp() {
        final LocalEngine eng = LocalEngine.get(this);
        if (localStarting || eng.isStarting() || eng.isRunning()) {
            KkDialog.alert(this, "请先停止本机引擎",
                    "引擎运行期间会持续使用 /tmp 下的临时文件（proot 会话、DSH spill 等），此时清理可能影响正在进行的任务。\n\n请先到「引擎操作」停止引擎，再回来清理临时文件；工作区与会话数据不会受影响。",
                    "知道了", null);
            return;
        }
        KkDialog.show(this, "清理临时文件",
                "将清理临时目录中残留的 proot 临时目录、DSH 临时文件与解包残留；不会删除工作区、会话数据或已安装的运行时。",
                "立即清理", () -> {
                    toast("正在清理临时文件…");
                    new Thread(() -> {
                        long freed = 0;
                        String err = null;
                        try {
                            freed = LocalEngine.get(this).cleanupTemp();
                        } catch (Exception e) {
                            err = AppUpdateManager.shortErr(e);
                        }
                        final long freedBytes = freed;
                        final String fe = err;
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            if (fe != null) {
                                toast("清理失败：" + fe);
                            } else {
                                toast("已清理临时文件，释放 " + formatBytes(freedBytes));
                            }
                            refreshEngineUi();
                            refreshStorageInfoAsync(true);
                        });
                    }, "kkgo-temp-clean").start();
                },
                "取消", null, null, null);
    }

    private void confirmRepairRuntime() {
        final LocalEngine eng = LocalEngine.get(this);
        if (localStarting || eng.isStarting()) {
            toast("引擎正在启动，请等待启动完成后再修复");
            return;
        }
        if (!eng.isExtracted()) {
            KkDialog.alert(this, "运行时尚未安装",
                    "本机还没有完整的运行时。请直接点击「安装并启动引擎」，首次启动会自动解压并校验全部组件。",
                    "知道了", null);
            return;
        }
        if (eng.isRunning()) {
            toast("请先停止本机引擎，再执行轻量自修复");
            return;
        }
        KkDialog.show(this, "轻量自修复",
                "将重新写入原生 proot 库、CA 证书、内置插件注册脚本，并补齐目录与权限；不会删除工作区、会话数据或重新解压整个运行时。",
                "开始修复", () -> {
                    toast("正在修复运行时…");
                    new Thread(() -> {
                        String err = null;
                        try {
                            eng.repairLightweight();
                        } catch (Exception e) {
                            err = AppUpdateManager.shortErr(e);
                        }
                        final String fe = err;
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            refreshEngineUi();
                            if (fe != null) {
                                KkDialog.alert(this, "运行时修复失败", fe + "\n\n可查看引擎日志了解详细信息。", "知道了", null);
                            } else {
                                toast("运行时轻量修复完成，可重新启动引擎");
                            }
                        });
                    }, "kkgo-runtime-repair").start();
                },
                "取消", null, null, null);
    }

    private void refreshStorageInfoAsync(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && cachedRuntimeAt > 0 && (now - cachedRuntimeAt) < 15000) {
            applyStorageTexts();
            return;
        }
        if (storageBusy) return;
        storageBusy = true;
        new Thread(() -> {
            long runtime = cachedRuntimeBytes;
            long free = cachedFreeBytes;
            try {
                if (runtime < 0 || force) runtime = LocalEngine.get(this).getRuntimeBytes();
                try {
                    StatFs stat = new StatFs(getFilesDir().getAbsolutePath());
                    free = stat.getAvailableBytes();
                } catch (Exception ignored) {
                }
            } catch (Exception ignored) {
            }
            final long r = runtime;
            final long f = free;
            cachedRuntimeBytes = r;
            cachedFreeBytes = f;
            cachedRuntimeAt = System.currentTimeMillis();
            runOnUiThread(() -> {
                storageBusy = false;
                if (isFinishing() || isDestroyed()) return;
                applyStorageTexts();
            });
        }, "kkgo-storage-stat").start();
    }

    private boolean storageBusy = false;

    private void applyStorageTexts() {
        String used = cachedRuntimeBytes >= 0 ? formatBytes(cachedRuntimeBytes) : "计算中…";
        String free = cachedFreeBytes >= 0 ? formatBytes(cachedFreeBytes) : "计算中…";
        if (engStorageVal != null) engStorageVal.setText(used);
        if (engFreeVal != null) engFreeVal.setText(free);
        if (settingsStorageSummary != null) {
            settingsStorageSummary.setText("运行时占用 " + used + " · 当前可用 " + free);
        }
    }

    private void copyPlainText(String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(label, text == null ? "" : text));
                toast("已复制到剪贴板");
            }
        } catch (Exception ignored) {
        }
    }

    private static String formatBytes(long bytes) {
        if (bytes < 0) return "—";
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    // ---------------------------------------------------------------------
    // 文件页
    // ---------------------------------------------------------------------

    private static final String[] FILES_ROOT_LABELS = {"工作区", "文档", "手机存储", "下载"};

    private ScrollView buildFilesPage() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(BG);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = KkUi.column(this);
        KkUi.applyPagePadding(this, col);
        sv.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        col.addView(KkUi.pageHeader(this, "文件", "浏览工作区与手机存储，导出、预览或管理文件"), KkUi.lpMatchWrap());

        LinearLayout rootsRow = KkUi.row(this);
        LinearLayout.LayoutParams rrlp = KkUi.lpWithTop(this, 10);
        col.addView(rootsRow, rrlp);
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout tab = KkUi.row(this);
            tab.setGravity(Gravity.CENTER);
            tab.setClickable(true);
            tab.setFocusable(true);
            TextView label = KkUi.text(this, FILES_ROOT_LABELS[i], 11.5f, KkUi.TEXT_SUB, true);
            label.setSingleLine(true);
            tab.addView(label);
            tab.setOnClickListener(v -> selectFilesRoot(idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(32), 1f);
            if (i > 0) lp.leftMargin = dp(4);
            rootsRow.addView(tab, lp);
            filesRootTabs[i] = tab;
            filesRootLabels[i] = label;
        }
        styleFilesRootTabs();

        // 路径与返回栏
        LinearLayout pathRow = KkUi.row(this);
        LinearLayout.LayoutParams prlp = KkUi.lpWithTop(this, 8);
        col.addView(pathRow, prlp);
        filesBackBtn = new FrameLayout(this);
        filesBackBtn.setBackground(KkUi.ripple(KkUi.round(this, KkUi.SURFACE, 9, KkUi.STROKE, 1), 0x0F000000));
        filesBackBtn.setClickable(true);
        filesBackBtn.setFocusable(true);
        filesBackBtn.setContentDescription("返回上一级");
        filesBackIcon = new KkIconView(this, KkIconView.CHEVRON_LEFT, KkUi.TEXT_SUB);
        FrameLayout.LayoutParams fblp = new FrameLayout.LayoutParams(dp(17), dp(17));
        fblp.gravity = Gravity.CENTER;
        filesBackBtn.addView(filesBackIcon, fblp);
        filesBackBtn.setOnClickListener(v -> filesGoUp());
        pathRow.addView(filesBackBtn, new LinearLayout.LayoutParams(dp(32), dp(32)));

        filesPathText = KkUi.text(this, "工作区", 12.5f, KkUi.TEXT, true);
        filesPathText.setSingleLine(true);
        filesPathText.setEllipsize(TextUtils.TruncateAt.START);
        LinearLayout.LayoutParams ptlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ptlp.leftMargin = dp(8);
        ptlp.rightMargin = dp(5);
        pathRow.addView(filesPathText, ptlp);

        FrameLayout refreshBtn = new FrameLayout(this);
        refreshBtn.setBackground(KkUi.ripple(KkUi.round(this, KkUi.SURFACE, 9, KkUi.STROKE, 1), 0x0F000000));
        refreshBtn.setClickable(true);
        refreshBtn.setFocusable(true);
        refreshBtn.setContentDescription("刷新文件列表");
        KkIconView refreshIcon = new KkIconView(this, KkIconView.REFRESH, KkUi.TEXT_SUB);
        FrameLayout.LayoutParams rflp = new FrameLayout.LayoutParams(dp(17), dp(17));
        rflp.gravity = Gravity.CENTER;
        refreshBtn.addView(refreshIcon, rflp);
        refreshBtn.setOnClickListener(v -> loadFiles());
        pathRow.addView(refreshBtn, new LinearLayout.LayoutParams(dp(32), dp(32)));

        // 统计与新建文件夹
        LinearLayout summaryRow = KkUi.row(this);
        LinearLayout.LayoutParams srlp = KkUi.lpWithTop(this, 8);
        col.addView(summaryRow, srlp);
        filesSummary = KkUi.text(this, "0 项", 11.5f, KkUi.TEXT_DIM, false);
        summaryRow.addView(filesSummary, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        filesNewBtn = KkUi.iconTextButton(this, KkIconView.FOLDER_PLUS, "新建文件夹",
                KkUi.ACCENT_DEEP, KkUi.ACCENT_SOFT, 0, 9, 30);
        filesNewBtn.setOnClickListener(v -> promptNewFolder());
        summaryRow.addView(filesNewBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));

        // 当前目录搜索 + 排序切换（名称 / 时间 / 大小）
        LinearLayout filterRow = KkUi.row(this);
        LinearLayout.LayoutParams frlp = KkUi.lpWithTop(this, 7);
        col.addView(filterRow, frlp);
        filesSearchInput = new EditText(this);
        filesSearchInput.setHint("搜索当前目录");
        filesSearchInput.setHintTextColor(0xFFA7B0BF);
        filesSearchInput.setTextColor(KkUi.TEXT);
        filesSearchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        filesSearchInput.setSingleLine(true);
        filesSearchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        filesSearchInput.setBackground(KkUi.round(this, BG_INPUT, 10, KkUi.STROKE, 1));
        filesSearchInput.setPadding(dp(10), dp(7), dp(10), dp(7));
        filesSearchInput.setIncludeFontPadding(false);
        filesSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                filesQuery = s == null ? "" : s.toString().trim().toLowerCase(Locale.ROOT);
                loadFiles();
            }
        });
        filterRow.addView(filesSearchInput, new LinearLayout.LayoutParams(0, dp(34), 1f));
        filesSortBtn = KkUi.softButton(this, "名称");
        filesSortBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        filesSortBtn.setOnClickListener(v -> {
            filesSortMode = (filesSortMode + 1) % 3;
            updateFilesSortLabel();
            loadFiles();
        });
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(dp(58), dp(34));
        sblp.leftMargin = dp(6);
        filterRow.addView(filesSortBtn, sblp);
        updateFilesSortLabel();

        filesList = KkUi.column(this);
        LinearLayout.LayoutParams fllp = KkUi.lpWithTop(this, 7);
        col.addView(filesList, fllp);

        return sv;
    }

    private void updateFilesSortLabel() {
        if (filesSortBtn == null) return;
        filesSortBtn.setText(filesSortMode == 0 ? "名称" : (filesSortMode == 1 ? "时间↓" : "大小↓"));
        filesSortBtn.setContentDescription("当前按" + (filesSortMode == 0 ? "名称" : (filesSortMode == 1 ? "时间倒序" : "大小倒序")) + "排序，点击切换");
    }

    private void styleFilesRootTabs() {
        for (int i = 0; i < 4; i++) {
            if (filesRootTabs[i] == null) continue;
            boolean active = i == filesRootKind;
            filesRootTabs[i].setBackground(KkUi.round(this, active ? KkUi.ACCENT : KkUi.SURFACE_TINT, 9));
            filesRootLabels[i].setTextColor(active ? KkUi.WHITE : KkUi.TEXT_SUB);
        }
    }

    private File filesRootDir(int kind) {
        LocalEngine eng = LocalEngine.get(this);
        if (kind == 0) return eng.getWorkspaceDir();
        if (kind == 1) return eng.getDocumentsDir();
        if (kind == 2) {
            File shared = eng.getSharedStorageDir();
            if (shared != null) {
                if (!shared.isDirectory()) {
                    try {
                        shared.mkdirs();
                    } catch (Exception ignored) {
                    }
                }
                return shared;
            }
            return getExternalFilesDir(null);
        }
        // 下载目录：优先公共 下载/KKGo（已授权或本应用创建时可读），否则应用专属下载目录
        try {
            File pub = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "KKGo");
            if (pub.isDirectory() && pub.canRead()) return pub;
        } catch (Exception ignored) {
        }
        File ext = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (ext != null && !ext.isDirectory()) {
            try {
                ext.mkdirs();
            } catch (Exception ignored) {
            }
        }
        return ext;
    }

    private void selectFilesRoot(int kind) {
        filesRootKind = kind;
        filesStack.clear();
        clearFilesQuery();
        File root = filesRootDir(kind);
        if (root != null && root.isDirectory()) filesStack.add(root);
        styleFilesRootTabs();
        loadFiles();
    }

    private void clearFilesQuery() {
        filesQuery = "";
        if (filesSearchInput != null) {
            String cur = filesSearchInput.getText() == null ? "" : filesSearchInput.getText().toString();
            if (!cur.isEmpty()) filesSearchInput.setText("");
        }
    }

    private void filesGoUp() {
        if (filesStack.size() > 1) {
            filesStack.remove(filesStack.size() - 1);
            clearFilesQuery();
            loadFiles();
        } else {
            toast("已在根目录");
        }
    }

    private String filesDisplayPath() {
        String base;
        if (filesRootKind == 0) base = "/root/workspace";
        else if (filesRootKind == 1) base = "/root/Documents";
        else if (filesRootKind == 2) base = "手机存储";
        else base = "下载 / KKGo";
        if (filesStack.size() <= 1) return base;
        StringBuilder sb = new StringBuilder(base);
        for (int i = 1; i < filesStack.size(); i++) {
            sb.append(" / ").append(filesStack.get(i).getName());
        }
        return sb.toString();
    }

    private void loadFiles() {
        if (filesList == null) return;
        filesList.removeAllViews();
        File dir = filesStack.isEmpty() ? null : filesStack.get(filesStack.size() - 1);
        boolean installed = LocalEngine.get(this).isExtracted();

        // 路径栏与返回按钮状态
        filesPathText.setText(filesDisplayPath());
        boolean canUp = filesStack.size() > 1;
        filesBackBtn.setAlpha(canUp ? 1f : 0.42f);
        filesBackIcon.setIconColor(canUp ? KkUi.TEXT_SUB : KkUi.TEXT_DIM);

        boolean canCreate = dir != null && dir.isDirectory()
                && ((filesRootKind != 0 && filesRootKind != 1) || installed);
        if (filesNewBtn != null) {
            filesNewBtn.setAlpha(canCreate ? 1f : 0.42f);
            filesNewBtn.setEnabled(canCreate);
        }

        if (dir == null || !dir.isDirectory()) {
            filesSummary.setText("0 项");
            LinearLayout card = KkUi.plainCard(this);
            card.setPadding(dp(14), dp(20), dp(14), dp(20));
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout inner = KkUi.column(this);
            inner.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout badge = KkUi.iconBadge(this, KkIconView.FOLDER, KkUi.ACCENT_SOFT, KkUi.ACCENT, 42, 13);
            inner.addView(badge, new LinearLayout.LayoutParams(dp(42), dp(42)));
            TextView title = KkUi.text(this,
                    (filesRootKind == 0 || filesRootKind == 1) && !installed ? "工作区尚未创建" : "目录暂不存在",
                    14, KkUi.TEXT, true);
            LinearLayout.LayoutParams tlp = KkUi.lpMatchWrap();
            tlp.topMargin = dp(9);
            title.setGravity(Gravity.CENTER_HORIZONTAL);
            inner.addView(title, tlp);
            TextView sub = KkUi.text(this,
                    (filesRootKind == 0 || filesRootKind == 1) && !installed
                            ? "首次启动本机引擎后，会自动创建 /root/workspace 与 /root/Documents 目录" : "请返回上一级或刷新重试",
                    11.8f, KkUi.TEXT_DIM, false);
            LinearLayout.LayoutParams slp = KkUi.lpMatchWrap();
            slp.topMargin = dp(4);
            sub.setGravity(Gravity.CENTER_HORIZONTAL);
            inner.addView(sub, slp);
            card.addView(inner, KkUi.lpMatchWrap());
            filesList.addView(card);
            return;
        }

        File[] raw = dir.listFiles();
        List<File> allEntries = new ArrayList<>();
        if (raw != null) {
            for (File f : raw) {
                if (f == null) continue;
                String n = f.getName();
                if (n.startsWith(".")) continue;
                allEntries.add(f);
            }
        }
        List<File> entries = new ArrayList<>();
        for (File f : allEntries) {
            if (filesQuery.isEmpty() || f.getName().toLowerCase(Locale.ROOT).contains(filesQuery)) {
                entries.add(f);
            }
        }
        final int sortMode = filesSortMode;
        Collections.sort(entries, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                boolean da = a.isDirectory(), db = b.isDirectory();
                if (da != db) return da ? -1 : 1;
                if (sortMode == 1) {
                    int c = Long.compare(b.lastModified(), a.lastModified());
                    return c != 0 ? c : a.getName().compareToIgnoreCase(b.getName());
                }
                if (sortMode == 2) {
                    int c = Long.compare(b.length(), a.length());
                    return c != 0 ? c : a.getName().compareToIgnoreCase(b.getName());
                }
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });

        long total = 0;
        for (File f : entries) {
            if (f.isFile()) total += f.length();
        }
        if (filesQuery.isEmpty()) {
            filesSummary.setText(entries.size() + " 项 · " + formatBytes(total));
        } else {
            filesSummary.setText("匹配 " + entries.size() + " / " + allEntries.size() + " 项 · " + formatBytes(total));
        }

        if (allEntries.isEmpty()) {
            LinearLayout card = KkUi.plainCard(this);
            card.setPadding(dp(14), dp(20), dp(14), dp(20));
            LinearLayout inner = KkUi.column(this);
            inner.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout badge = KkUi.iconBadge(this, KkIconView.FOLDER, KkUi.ACCENT_SOFT, KkUi.ACCENT, 42, 13);
            inner.addView(badge, new LinearLayout.LayoutParams(dp(42), dp(42)));
            TextView title = KkUi.text(this, "这里还没有文件", 14, KkUi.TEXT, true);
            LinearLayout.LayoutParams tlp = KkUi.lpMatchWrap();
            tlp.topMargin = dp(9);
            title.setGravity(Gravity.CENTER_HORIZONTAL);
            inner.addView(title, tlp);
            TextView sub = KkUi.text(this, "在对话中让 AI 生成文件，或点上方「新建文件夹」整理工作区", 11.8f, KkUi.TEXT_DIM, false);
            LinearLayout.LayoutParams slp = KkUi.lpMatchWrap();
            slp.topMargin = dp(4);
            sub.setGravity(Gravity.CENTER_HORIZONTAL);
            inner.addView(sub, slp);
            card.addView(inner, KkUi.lpMatchWrap());
            filesList.addView(card);
            return;
        }

        if (entries.isEmpty()) {
            LinearLayout card = KkUi.plainCard(this);
            card.setPadding(dp(12), dp(14), dp(12), dp(14));
            LinearLayout inner = KkUi.column(this);
            inner.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView title = KkUi.text(this, "没有匹配「" + filesQuery + "」的文件", 13.2f, KkUi.TEXT, true);
            title.setGravity(Gravity.CENTER_HORIZONTAL);
            inner.addView(title);
            TextView sub = KkUi.text(this, "可清空搜索词，或切换上方目录继续查找", 11.8f, KkUi.TEXT_DIM, false);
            LinearLayout.LayoutParams slp = KkUi.lpMatchWrap();
            slp.topMargin = dp(4);
            sub.setGravity(Gravity.CENTER_HORIZONTAL);
            inner.addView(sub, slp);
            card.addView(inner, KkUi.lpMatchWrap());
            filesList.addView(card);
            return;
        }

        LinearLayout card = KkUi.plainCard(this);
        card.setClipToOutline(true);
        for (int i = 0; i < entries.size(); i++) {
            final File f = entries.get(i);
            LinearLayout row = buildFileRow(f);
            row.setOnClickListener(v -> {
                if (f.isDirectory()) {
                    filesStack.add(f);
                    clearFilesQuery();
                    loadFiles();
                } else {
                    showFileDialog(f);
                }
            });
            row.setOnLongClickListener(v -> {
                showFileManageDialog(f);
                return true;
            });
            card.addView(row);
            if (i < entries.size() - 1) KkUi.addDivider(this, card, 54);
        }
        filesList.addView(card);
    }

    private LinearLayout buildFileRow(File f) {
        LinearLayout row = KkUi.row(this);
        row.setBackground(KkUi.ripple(KkUi.round(this, KkUi.SURFACE, 0), 0x0F000000));
        row.setClickable(true);
        row.setFocusable(true);
        row.setPadding(dp(12), dp(7.5f), dp(12), dp(7.5f));

        int icon, bg, fg;
        if (f.isDirectory()) {
            icon = KkIconView.FOLDER; bg = KkUi.ACCENT_SOFT; fg = KkUi.ACCENT;
        } else {
            String ext = fileExt(f.getName());
            if (isImageExt(ext)) {
                icon = KkIconView.FILE; bg = KkUi.OK_SOFT; fg = KkUi.OK;
            } else if (isTextExt(ext)) {
                icon = KkIconView.FILE_TEXT; bg = 0xFFF0EDFF; fg = 0xFF6D5BD0;
            } else if (ext.equals("apk")) {
                icon = KkIconView.DOWNLOAD; bg = KkUi.AMBER_SOFT; fg = KkUi.AMBER;
            } else if (isArchiveExt(ext)) {
                icon = KkIconView.FILE; bg = KkUi.AMBER_SOFT; fg = KkUi.AMBER;
            } else {
                icon = KkIconView.FILE; bg = KkUi.SURFACE_TINT; fg = KkUi.TEXT_SUB;
            }
        }
        FrameLayout badge = KkUi.iconBadge(this, icon, bg, fg, 30, 10);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(30), dp(30));
        blp.rightMargin = dp(10);
        row.addView(badge, blp);

        LinearLayout texts = KkUi.column(this);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView name = KkUi.text(this, f.getName(), 13, KkUi.TEXT, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);
        String sub = f.isDirectory()
                ? "文件夹 · " + formatDateShort(f.lastModified())
                : formatBytes(f.length()) + " · " + formatDateShort(f.lastModified());
        TextView subTv = KkUi.text(this, sub, 10.8f, KkUi.TEXT_DIM, false);
        LinearLayout.LayoutParams slp = KkUi.lpMatchWrap();
        slp.topMargin = dp(2);
        texts.addView(subTv, slp);
        row.addView(texts);

        if (f.isDirectory()) {
            KkIconView chev = new KkIconView(this, KkIconView.CHEVRON_RIGHT, 0xFFB2BAC8);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(16), dp(16));
            clp.leftMargin = dp(2);
            row.addView(chev, clp);
        }
        return row;
    }

    private static String fileExt(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot >= name.length() - 1) return "";
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean isImageExt(String ext) {
        return ext.equals("png") || ext.equals("jpg") || ext.equals("jpeg") || ext.equals("webp")
                || ext.equals("gif") || ext.equals("bmp") || ext.equals("svg") || ext.equals("ico");
    }

    private static boolean isTextExt(String ext) {
        switch (ext) {
            case "txt": case "md": case "markdown": case "json": case "jsonl": case "csv": case "tsv":
            case "log": case "yml": case "yaml": case "xml": case "html": case "htm": case "css":
            case "js": case "mjs": case "cjs": case "ts": case "tsx": case "jsx": case "java":
            case "py": case "sh": case "bat": case "ini": case "conf": case "toml": case "sql":
            case "c": case "cpp": case "h": case "go": case "rs": case "vue": case "properties":
                return true;
            default:
                return false;
        }
    }

    private static boolean isArchiveExt(String ext) {
        return ext.equals("zip") || ext.equals("tar") || ext.equals("gz") || ext.equals("tgz")
                || ext.equals("bz2") || ext.equals("xz") || ext.equals("7z") || ext.equals("rar");
    }

    private static String formatDateShort(long ms) {
        try {
            return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(ms));
        } catch (Exception e) {
            return "";
        }
    }

    private void promptNewFolder() {
        File dir = filesStack.isEmpty() ? null : filesStack.get(filesStack.size() - 1);
        if (dir == null || !dir.isDirectory()) {
            toast("当前目录不可用，请刷新或先启动一次本机引擎");
            return;
        }
        if ((filesRootKind == 0 || filesRootKind == 1) && !LocalEngine.get(this).isExtracted()) {
            toast("请先启动一次本机引擎，完成运行时安装后再创建工作区文件夹");
            return;
        }
        KkDialog.prompt(this, "新建文件夹", "将在当前目录创建子文件夹", "", "文件夹名称", "创建", name -> {
            String n = name == null ? "" : name.trim();
            if (n.isEmpty()) {
                toast("文件夹名称不能为空");
                return;
            }
            if (n.contains("/") || n.contains("\\") || n.equals(".") || n.equals("..") || n.startsWith(".")) {
                toast("名称不能包含 / 或 \\，也不能以 . 开头");
                return;
            }
            File target = new File(dir, n);
            if (target.exists()) {
                toast("同名文件或文件夹已存在");
                return;
            }
            try {
                if (target.mkdirs()) {
                    toast("已创建文件夹：" + n);
                    loadFiles();
                } else {
                    toast("创建失败，请检查存储空间或权限");
                }
            } catch (Exception e) {
                toast("创建失败：" + shortErr(e));
            }
        });
    }

    private void showFileDialog(final File f) {
        showFileManageDialog(f);
    }

    /** 文件/文件夹管理菜单：预览、导出、复制路径、重命名、删除（长按或点按文件均进入）。 */
    private void showFileManageDialog(final File f) {
        if (f == null || !f.exists()) return;
        final boolean isDir = f.isDirectory();
        String ext = fileExt(f.getName());
        final boolean textPreview = !isDir && isTextExt(ext) && f.length() <= 64 * 1024;
        final boolean imagePreview = !isDir && isRasterImageExt(ext) && f.length() <= 24L * 1024 * 1024;
        String info = (isDir ? "文件夹" : "大小：" + formatBytes(f.length()))
                + " · 修改于 " + formatDateShort(f.lastModified())
                + "\n路径：" + f.getAbsolutePath()
                + (isDir ? "\n点击可打开此文件夹，长按可重命名或删除" : "\n点击可打开文件菜单，长按也可呼出");
        final List<String> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        if (isDir) {
            labels.add("打开文件夹");
            actions.add(() -> {
                filesStack.add(f);
                clearFilesQuery();
                loadFiles();
            });
        } else if (textPreview) {
            labels.add("预览文本");
            actions.add(() -> previewTextFile(f));
        } else if (imagePreview) {
            labels.add("预览图片");
            actions.add(() -> previewImageFile(f));
        }
        if (!isDir) {
            labels.add("导出到 下载/KKGo");
            actions.add(() -> exportFileToDownloads(f));
        }
        labels.add("复制路径");
        actions.add(() -> copyPlainText("文件路径", f.getAbsolutePath()));
        labels.add("重命名");
        actions.add(() -> promptRenameFile(f));
        labels.add("删除");
        actions.add(() -> confirmDeleteFile(f));
        KkDialog.showMenu(this, f.getName(), info,
                labels.toArray(new String[0]), actions.toArray(new Runnable[0]), labels.size() - 1);
    }

    private static boolean isRasterImageExt(String ext) {
        return ext.equals("png") || ext.equals("jpg") || ext.equals("jpeg")
                || ext.equals("webp") || ext.equals("bmp") || ext.equals("gif");
    }

    private void previewImageFile(final File f) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                toast("无法识别这张图片的格式");
                return;
            }
            int sample = 1;
            while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
            if (bmp == null) {
                toast("图片解码失败，可能文件已损坏");
                return;
            }
            KkDialog.showImage(this, f.getName(),
                    bounds.outWidth + " × " + bounds.outHeight + " · " + formatBytes(f.length()), bmp);
        } catch (Exception e) {
            toast("无法预览图片：" + shortErr(e));
        }
    }

    private void promptRenameFile(final File f) {
        if (f == null || !f.exists()) return;
        String oldName = f.getName();
        KkDialog.prompt(this, "重命名", "重命名「" + oldName + "」", oldName, "新名称", "保存", input -> {
            String n = input == null ? "" : input.trim();
            if (n.isEmpty()) {
                toast("名称不能为空");
                return;
            }
            if (n.equals(oldName)) return;
            if (n.contains("/") || n.contains("\\") || n.equals(".") || n.equals("..") || n.startsWith(".")) {
                toast("名称不能包含 / 或 \\，也不能以 . 开头");
                return;
            }
            File parent = f.getParentFile();
            if (parent == null) {
                toast("无法获取上级目录");
                return;
            }
            File target = new File(parent, n);
            if (target.exists()) {
                toast("同目录下已存在同名文件或文件夹");
                return;
            }
            try {
                File root = filesStack.isEmpty() ? null : filesStack.get(filesStack.size() - 1);
                if (root != null && !f.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator)) {
                    toast("只能重命名当前目录内的项目");
                    return;
                }
            } catch (Exception ignored) {
            }
            if (f.renameTo(target)) {
                toast("已重命名为 " + n);
                loadFiles();
            } else {
                toast("重命名失败，请检查文件是否被占用或存储权限");
            }
        });
    }

    private void confirmDeleteFile(final File f) {
        if (f == null || !f.exists()) return;
        final boolean isDir = f.isDirectory();
        KkDialog.show(this, "删除「" + f.getName() + "」？",
                isDir ? "将递归删除该文件夹及内部所有内容，删除后无法恢复。"
                        : "将删除该文件，删除后无法恢复。",
                "删除", () -> {
                    File root = filesStack.isEmpty() ? null : filesStack.get(filesStack.size() - 1);
                    boolean ok = deleteRecursivelyGuarded(f, root);
                    toast(ok ? "已删除" : "删除失败：文件可能被占用或没有权限");
                    loadFiles();
                },
                "取消", null, null, null);
    }

    /** 只允许删除当前浏览根目录内部的项目，避免符号链接或异常路径误删外部数据。 */
    private boolean deleteRecursivelyGuarded(File f, File root) {
        if (f == null || !f.exists()) return false;
        try {
            if (root != null) {
                String rootPath = root.getCanonicalPath();
                String targetPath = f.getCanonicalPath();
                if (!targetPath.startsWith(rootPath + File.separator)) return false;
            }
            if (f.isDirectory()) {
                File[] children = f.listFiles();
                if (children != null) {
                    for (File c : children) {
                        if (!deleteRecursivelyGuarded(c, root)) return false;
                    }
                }
            }
            return f.delete();
        } catch (Exception e) {
            return false;
        }
    }

    private void previewTextFile(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[(int) Math.min(64 * 1024, f.length())];
            int off = 0, n;
            while (off < buf.length && (n = in.read(buf, off, buf.length - off)) > 0) off += n;
            String content = new String(buf, 0, off, java.nio.charset.StandardCharsets.UTF_8);
            if (TextUtils.isEmpty(content)) content = "（文件内容为空）";
            KkDialog.showLog(this, f.getName(),
                    "文本预览 · 显示前 " + formatBytes(off) + " / 共 " + formatBytes(f.length()), content);
        } catch (Exception e) {
            toast("无法预览：" + shortErr(e));
        }
    }

    private void exportFileToDownloads(final File f) {
        if (f == null || !f.isFile()) return;
        final String savedName = sanitizeName(f.getName());
        toast("正在导出 " + savedName + "…");
        new Thread(() -> {
            String err = null;
            try {
                ContentResolver cr = getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, savedName);
                values.put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream");
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/KKGo");
                values.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new IOException("无法写入系统下载目录");
                try (InputStream in = new FileInputStream(f); OutputStream os = cr.openOutputStream(uri)) {
                    if (os == null) throw new IOException("无法打开输出流");
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
                values.clear();
                values.put(MediaStore.Downloads.IS_PENDING, 0);
                cr.update(uri, values, null, null);
            } catch (Exception e) {
                err = AppUpdateManager.shortErr(e);
            }
            final String fe = err;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (fe != null) toast("导出失败：" + fe);
                else toast("已导出到 下载/KKGo/" + savedName);
            });
        }, "kkgo-file-export").start();
    }

    // ---------------------------------------------------------------------
    // 设置页
    // ---------------------------------------------------------------------

    private ScrollView buildSettingsPage() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(BG);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = KkUi.column(this);
        KkUi.applyPagePadding(this, col);
        sv.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        col.addView(KkUi.pageHeader(this, "设置", "运行模式、软件更新与界面偏好"), KkUi.lpMatchWrap());

        // 运行模式
        addSectionLabel(col, "运行模式", 11);
        LinearLayout modeRow = KkUi.row(this);
        settingsModeLocal = buildSettingsModeCard(true);
        modeRow.addView(settingsModeLocal, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        settingsModeRemote = buildSettingsModeCard(false);
        LinearLayout.LayoutParams smlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        smlp.leftMargin = dp(8);
        modeRow.addView(settingsModeRemote, smlp);
        col.addView(modeRow, KkUi.lpMatchWrap());

        // 界面
        addSectionLabel(col, "界面与体验", 14);
        LinearLayout uiCard = KkUi.plainCard(this);
        uiCard.setClipToOutline(true);

        LinearLayout themeRow = KkUi.row(this);
        themeRow.setBackground(KkUi.ripple(KkUi.round(this, KkUi.SURFACE, 0), 0x0F000000));
        themeRow.setClickable(true);
        themeRow.setFocusable(true);
        themeRow.setPadding(dp(12), dp(8.5f), dp(12), dp(8.5f));
        FrameLayout themeBadge = KkUi.iconBadge(this, KkIconView.SWAP, KkUi.ACCENT_SOFT, KkUi.ACCENT, 30, 10);
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(dp(30), dp(30));
        tblp.rightMargin = dp(10);
        themeRow.addView(themeBadge, tblp);
        LinearLayout themeTexts = KkUi.column(this);
        themeTexts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        themeTexts.addView(KkUi.text(this, "KK Go 浅色主题", 13.5f, KkUi.TEXT, true));
        TextView themeSub = KkUi.text(this, "保持与原生界面一致的浅色外观，关闭后交还 DSH 原始主题", 11.5f, KkUi.TEXT_DIM, false);
        themeSub.setMaxLines(1);
        themeSub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tslp = KkUi.lpMatchWrap();
        tslp.topMargin = dp(2);
        themeTexts.addView(themeSub, tslp);
        themeRow.addView(themeTexts);

        settingsThemeSwitch = new FrameLayout(this);
        settingsThemeThumb = new View(this);
        settingsThemeThumb.setBackground(KkUi.round(this, KkUi.WHITE, 99));
        settingsThemeThumb.setElevation(dp(1.5f));
        FrameLayout.LayoutParams thlp = new FrameLayout.LayoutParams(dp(20), dp(20));
        thlp.gravity = Gravity.CENTER_VERTICAL;
        thlp.leftMargin = dp(3);
        settingsThemeSwitch.addView(settingsThemeThumb, thlp);
        LinearLayout.LayoutParams swlp = new LinearLayout.LayoutParams(dp(44), dp(26));
        swlp.leftMargin = dp(10);
        themeRow.addView(settingsThemeSwitch, swlp);
        themeRow.setOnClickListener(v -> toggleWebTheme());
        uiCard.addView(themeRow);

        KkUi.addDivider(this, uiCard, 54);
        LinearLayout refreshUiRow = KkUi.actionRow(this, KkIconView.REFRESH, KkUi.OK_SOFT, KkUi.OK,
                "刷新网页界面", "重新加载 DSH 页面并重新应用主题", "", true, false);
        refreshUiRow.setOnClickListener(v -> {
            if (webView != null && webCreated) {
                applyPageTheme(webView);
                webView.reload();
                selectTab(TAB_CHAT);
                toast("正在刷新对话界面…");
            } else {
                toast("对话界面尚未打开，进入后会自动应用当前主题");
            }
        });
        uiCard.addView(refreshUiRow);
        KkUi.addDivider(this, uiCard, 54);
        LinearLayout zoomRow = KkUi.actionRow(this, KkIconView.SWAP, KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP,
                "对话页面字号", zoomSummary(), "", true, false);
        settingsZoomSub = findActionRowSubtitle(zoomRow);
        zoomRow.setOnClickListener(v -> cycleWebTextZoom());
        uiCard.addView(zoomRow);
        col.addView(uiCard, KkUi.lpMatchWrap());

        // 数据与工具（2.5.0 特色功能）
        addSectionLabel(col, "数据与工具", 14);
        LinearLayout toolsCard = KkUi.plainCard(this);
        toolsCard.setClipToOutline(true);
        LinearLayout armorRow = KkUi.actionRow(this, KkIconView.SHIELD, KkUi.AMBER_SOFT, KkUi.AMBER,
                "破甲工坊", "14 条内置提示词 · 自定义 / 收藏 / 一键填入对话", "", true, false);
        armorRow.setOnClickListener(v -> openArmorPage());
        toolsCard.addView(armorRow);
        KkUi.addDivider(this, toolsCard, 54);
        LinearLayout backupRow = KkUi.actionRow(this, KkIconView.BACKUP, KkUi.OK_SOFT, KkUi.OK,
                "数据与备份", "会话 / 配置 / 工作区备份与恢复 · 每日自动备份", "", true, false);
        backupRow.setOnClickListener(v -> openBackupPage());
        toolsCard.addView(backupRow);
        KkUi.addDivider(this, toolsCard, 54);
        LinearLayout termRow = KkUi.actionRow(this, KkIconView.TERMINAL, KkUi.AMBER_SOFT, KkUi.AMBER,
                "快捷终端", "在手机运行时里执行诊断与常用命令", "", true, false);
        termRow.setOnClickListener(v -> openTerminalPage());
        toolsCard.addView(termRow);
        KkUi.addDivider(this, toolsCard, 54);
        LinearLayout diagRow = KkUi.actionRow(this, KkIconView.DIAG, KkUi.ACCENT_SOFT, KkUi.ACCENT,
                "启动诊断记录", "保留最近 5 次启动失败 / 异常退出记录", "", true, false);
        diagRow.setOnClickListener(v -> openDiagnosticsPage());
        toolsCard.addView(diagRow);
        col.addView(toolsCard, KkUi.lpMatchWrap());

        // 高级权限（Shizuku，自愿安装）
        addSectionLabel(col, "高级权限", 14);
        LinearLayout shizukuCard = KkUi.plainCard(this);
        shizukuCard.setClipToOutline(true);
        LinearLayout shizukuRow = KkUi.actionRow(this, KkIconView.BOLT, KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP,
                "Shizuku 高级权限", "未检测 Shizuku", "", true, false);
        // actionRow 的副标题是第 6 个 TextView 子节点（badge, texts[title, sub], texts..., trailing, chevron）
        settingsShizukuSub = findActionRowSubtitle(shizukuRow);
        shizukuRow.setOnClickListener(v -> openShizukuPage());
        shizukuCard.addView(shizukuRow);
        col.addView(shizukuCard, KkUi.lpMatchWrap());

        // 局域网共享（借鉴 DSHA 的局域网访问能力）
        addSectionLabel(col, "互联与共享", 14);
        LinearLayout lanCard = KkUi.plainCard(this);
        lanCard.setClipToOutline(true);

        LinearLayout lanRow = KkUi.row(this);
        lanRow.setBackground(KkUi.ripple(KkUi.round(this, KkUi.SURFACE, 0), 0x0F000000));
        lanRow.setClickable(true);
        lanRow.setFocusable(true);
        lanRow.setPadding(dp(12), dp(8.5f), dp(12), dp(8.5f));
        FrameLayout lanBadge = KkUi.iconBadge(this, KkIconView.LAN, KkUi.ACCENT_SOFT, KkUi.ACCENT, 30, 10);
        LinearLayout.LayoutParams lblp = new LinearLayout.LayoutParams(dp(30), dp(30));
        lblp.rightMargin = dp(10);
        lanRow.addView(lanBadge, lblp);
        LinearLayout lanTexts = KkUi.column(this);
        lanTexts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        lanTexts.addView(KkUi.text(this, "局域网共享", 13.5f, KkUi.TEXT, true));
        settingsLanState = KkUi.text(this, "已关闭 · 仅手机本机可访问", 11.5f, KkUi.TEXT_DIM, false);
        settingsLanState.setMaxLines(1);
        settingsLanState.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lslp = KkUi.lpMatchWrap();
        lslp.topMargin = dp(2);
        lanTexts.addView(settingsLanState, lslp);
        lanRow.addView(lanTexts);

        settingsLanSwitch = new FrameLayout(this);
        settingsLanThumb = new View(this);
        settingsLanThumb.setBackground(KkUi.round(this, KkUi.WHITE, 99));
        settingsLanThumb.setElevation(dp(1.5f));
        FrameLayout.LayoutParams lthlp = new FrameLayout.LayoutParams(dp(20), dp(20));
        lthlp.gravity = Gravity.CENTER_VERTICAL;
        lthlp.leftMargin = dp(3);
        settingsLanSwitch.addView(settingsLanThumb, lthlp);
        LinearLayout.LayoutParams lswlp = new LinearLayout.LayoutParams(dp(44), dp(26));
        lswlp.leftMargin = dp(10);
        lanRow.addView(settingsLanSwitch, lswlp);
        lanRow.setOnClickListener(v -> toggleLanShare(!LocalEngine.get(this).isLanShareEnabled()));
        lanCard.addView(lanRow);
        KkUi.addDivider(this, lanCard, 54);

        LinearLayout lanCopyRow = KkUi.actionRow(this, KkIconView.GLOBE, KkUi.OK_SOFT, KkUi.OK,
                "查看局域网地址", "电脑浏览器打开，手机与电脑需在同一 Wi-Fi", "查看", true, false);
        lanCopyRow.setOnClickListener(v -> showLanAddressDialog());
        lanCard.addView(lanCopyRow);
        col.addView(lanCard, KkUi.lpMatchWrap());

        // 软件更新
        addSectionLabel(col, "软件更新", 14);
        LinearLayout updateCard = KkUi.card(this);
        LinearLayout uhead = KkUi.row(this);
        uhead.addView(KkUi.text(this, "KK Go 手机版", 15.5f, KkUi.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        settingsVersionPill = KkUi.pill(this, "v" + APP_VERSION, KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP);
        uhead.addView(settingsVersionPill);
        updateCard.addView(uhead, KkUi.lpMatchWrap());

        updateStatus = KkUi.text(this, "点击「检查更新」从 GitHub Release 获取最新手机版安装包；下载完成后自动校验 SHA-256 并调起系统安装器，覆盖安装不丢数据。",
                11.8f, KkUi.TEXT_DIM, false);
        updateStatus.setLineSpacing(dp(1.5f), 1.06f);
        LinearLayout.LayoutParams uslp = KkUi.lpMatchWrap();
        uslp.topMargin = dp(8);
        updateCard.addView(updateStatus, uslp);

        LinearLayout urow = KkUi.row(this);
        LinearLayout.LayoutParams urlp = KkUi.lpMatchWrap();
        urlp.topMargin = dp(10);
        updateCard.addView(urow, urlp);
        updateCheckBtn = KkUi.softButton(this, "检查更新");
        updateCheckBtn.setOnClickListener(v -> checkForUpdates(true));
        urow.addView(updateCheckBtn, new LinearLayout.LayoutParams(0, dp(38), 1f));

        updateInstallBtn = KkUi.primaryButton(this, "下载并安装");
        updateInstallBtn.setEnabled(false);
        updateInstallBtn.setAlpha(0.45f);
        updateInstallBtn.setOnClickListener(v -> startUpdateFlow());
        LinearLayout.LayoutParams uilp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        uilp.leftMargin = dp(8);
        urow.addView(updateInstallBtn, uilp);

        TextView updateFoot = KkUi.text(this, "更新通道：GitHub Release · 自动 SHA-256 校验 · 覆盖安装不丢数据", 10.5f, KkUi.TEXT_DIM, false);
        LinearLayout.LayoutParams uflp = KkUi.lpMatchWrap();
        uflp.topMargin = dp(8);
        updateCard.addView(updateFoot, uflp);
        col.addView(updateCard, KkUi.lpMatchWrap());

        // 权限与存储
        addSectionLabel(col, "权限与存储", 14);
        LinearLayout permCard = KkUi.plainCard(this);
        permCard.setClipToOutline(true);

        LinearLayout accessRow = KkUi.actionRow(this, KkIconView.SHIELD, KkUi.ACCENT_SOFT, KkUi.ACCENT,
                "所有文件访问", "授权后可直接读写手机共享存储", "去授权", false, false);
        accessRow.setOnClickListener(v -> requestAllFilesAccess());
        permCard.addView(accessRow);
        KkUi.addDivider(this, permCard, 54);

        LinearLayout batteryRow = KkUi.actionRow(this, KkIconView.BATTERY, KkUi.OK_SOFT, KkUi.OK,
                "后台保活", "设为无限制，锁屏后引擎不被冻结", "去设置", false, false);
        batteryRow.setOnClickListener(v -> showBatteryKeepAliveDialog());
        permCard.addView(batteryRow);
        KkUi.addDivider(this, permCard, 54);

        LinearLayout storageRow = KkUi.row(this);
        storageRow.setPadding(dp(12), dp(8.5f), dp(12), dp(8.5f));
        FrameLayout storageBadge = KkUi.iconBadge(this, KkIconView.STORAGE, KkUi.AMBER_SOFT, KkUi.AMBER, 30, 10);
        LinearLayout.LayoutParams sbBlp = new LinearLayout.LayoutParams(dp(30), dp(30));
        sbBlp.rightMargin = dp(10);
        storageRow.addView(storageBadge, sbBlp);
        LinearLayout storageTexts = KkUi.column(this);
        storageTexts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        storageTexts.addView(KkUi.text(this, "存储占用", 13.5f, KkUi.TEXT, true));
        settingsStorageSummary = KkUi.text(this, "正在统计运行时占用与可用空间…", 11.5f, KkUi.TEXT_DIM, false);
        settingsStorageSummary.setSingleLine(true);
        settingsStorageSummary.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sslp = KkUi.lpMatchWrap();
        sslp.topMargin = dp(2);
        storageTexts.addView(settingsStorageSummary, sslp);
        storageRow.addView(storageTexts);
        permCard.addView(storageRow);
        col.addView(permCard, KkUi.lpMatchWrap());

        // 关于
        addSectionLabel(col, "关于 KK Go", 14);
        LinearLayout aboutCard = KkUi.card(this);
        LinearLayout brandRow = KkUi.row(this);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(34), dp(34));
        logoLp.rightMargin = dp(10);
        brandRow.addView(logo, logoLp);
        LinearLayout aboutTexts = KkUi.column(this);
        aboutTexts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        aboutTexts.addView(KkUi.text(this, "KK Go 手机版", 15, KkUi.TEXT, true));
        TextView verSub = KkUi.text(this, "v" + APP_VERSION + " · Build " + APP_VERSION_CODE + " · schvinkk", 10.8f, KkUi.TEXT_DIM, false);
        LinearLayout.LayoutParams vslp = KkUi.lpMatchWrap();
        vslp.topMargin = dp(2);
        aboutTexts.addView(verSub, vslp);
        brandRow.addView(aboutTexts);
        aboutCard.addView(brandRow);

        TextView aboutDesc = KkUi.text(this, "把完整的 DeepSeek Harness 放进手机：内置 Ubuntu 24.04、Node.js 24 与 DSH 内核，离线也能直接运行；也可以连接电脑端 KK Go 共享算力与插件。",
                11.8f, KkUi.TEXT_SUB, false);
        aboutDesc.setLineSpacing(dp(1.5f), 1.06f);
        LinearLayout.LayoutParams adlp = KkUi.lpMatchWrap();
        adlp.topMargin = dp(9);
        aboutCard.addView(aboutDesc, adlp);

        LinearLayout kv1 = KkUi.infoRow(this, "DSH 内核", KkUi.valueText(this, LocalEngine.get(this).getDshVersion()));
        LinearLayout.LayoutParams kv1lp = KkUi.lpMatchWrap();
        kv1lp.topMargin = dp(5);
        aboutCard.addView(kv1, kv1lp);
        aboutCard.addView(KkUi.infoRow(this, "Node.js / Python",
                KkUi.valueText(this, LocalEngine.NODE_VERSION + " / 3.12")));
        aboutCard.addView(KkUi.infoRow(this, "应用版本", KkUi.valueText(this, "v" + APP_VERSION + " (" + APP_VERSION_CODE + ")")));

        LinearLayout aboutBtns = KkUi.row(this);
        LinearLayout.LayoutParams ablp = KkUi.lpMatchWrap();
        ablp.topMargin = dp(10);
        aboutCard.addView(aboutBtns, ablp);
        TextView releaseBtn = KkUi.outlineButton(this, "打开发布页");
        releaseBtn.setOnClickListener(v -> openReleasePage());
        aboutBtns.addView(releaseBtn, new LinearLayout.LayoutParams(0, dp(38), 1f));
        TextView diagBtn = KkUi.tonalButton(this, "复制诊断信息");
        diagBtn.setOnClickListener(v -> copyDiagnostics());
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        dlp.leftMargin = dp(8);
        aboutBtns.addView(diagBtn, dlp);
        col.addView(aboutCard, KkUi.lpMatchWrap());

        TextView foot = KkUi.text(this, "KK Go，为你开工 · schvinkk", 10.5f, KkUi.TEXT_DIM, false);
        foot.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams flp = KkUi.lpMatchWrap();
        flp.topMargin = dp(14);
        col.addView(foot, flp);

        applyThemeSwitchUi();
        return sv;
    }

    private LinearLayout buildSettingsModeCard(boolean local) {
        LinearLayout card = KkUi.column(this);
        card.setClickable(true);
        card.setFocusable(true);
        card.setMinimumHeight(dp(68));
        card.setPadding(dp(10), dp(9), dp(10), dp(9));
        LinearLayout top = KkUi.row(this);
        KkIconView icon = new KkIconView(this, local ? KkIconView.DEVICE : KkIconView.CPU, KkUi.TEXT_DIM);
        top.addView(icon, new LinearLayout.LayoutParams(dp(18), dp(18)));
        card.addView(top);
        TextView title = KkUi.text(this, local ? "本机运行" : "连接电脑", 13, KkUi.TEXT_SUB, true);
        LinearLayout.LayoutParams tlp = KkUi.lpMatchWrap();
        tlp.topMargin = dp(5);
        card.addView(title, tlp);
        TextView sub = KkUi.text(this, local ? "手机内置引擎 · 离线可用" : "局域网 / 组网连接电脑", 10.3f, KkUi.TEXT_DIM, false);
        LinearLayout.LayoutParams slp = KkUi.lpMatchWrap();
        slp.topMargin = dp(2);
        card.addView(sub, slp);
        card.setOnClickListener(v -> switchMode(local ? MODE_LOCAL : MODE_REMOTE));
        if (local) {
            settingsModeLocalIcon = icon;
            settingsModeLocalTitle = title;
            settingsModeLocalSub = sub;
        } else {
            settingsModeRemoteIcon = icon;
            settingsModeRemoteTitle = title;
            settingsModeRemoteSub = sub;
        }
        return card;
    }

    private void styleSettingsModeTabs() {
        if (settingsModeLocal == null) return;
        boolean local = MODE_LOCAL.equals(runMode);
        styleSettingsModeCard(settingsModeLocal, settingsModeLocalIcon, settingsModeLocalTitle, settingsModeLocalSub, local);
        styleSettingsModeCard(settingsModeRemote, settingsModeRemoteIcon, settingsModeRemoteTitle, settingsModeRemoteSub, !local);
    }

    private void styleSettingsModeCard(LinearLayout card, KkIconView icon, TextView title, TextView sub, boolean active) {
        if (card == null) return;
        card.setBackground(KkUi.round(this, active ? KkUi.SURFACE : KkUi.SURFACE_SOFT, 12,
                active ? KkUi.ACCENT : KkUi.STROKE, 1));
        card.setElevation(active ? dp(0.5f) : 0);
        if (icon != null) icon.setIconColor(active ? KkUi.ACCENT : KkUi.TEXT_DIM);
        if (title != null) title.setTextColor(active ? KkUi.ACCENT_DEEP : KkUi.TEXT_SUB);
        if (sub != null) sub.setTextColor(active ? KkUi.TEXT_SUB : KkUi.TEXT_DIM);
    }

    private void applyThemeSwitchUi() {
        if (settingsThemeSwitch == null || settingsThemeThumb == null) return;
        settingsThemeSwitch.setBackground(KkUi.round(this, webThemeEnabled ? KkUi.ACCENT : 0xFFD5DCE7, 99));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) settingsThemeThumb.getLayoutParams();
        lp.leftMargin = dp(webThemeEnabled ? 21 : 3);
        settingsThemeThumb.setLayoutParams(lp);
    }

    private void toggleWebTheme() {
        webThemeEnabled = !webThemeEnabled;
        prefs.edit().putBoolean(KEY_WEB_THEME, webThemeEnabled).apply();
        applyThemeSwitchUi();
        if (webView != null) applyPageTheme(webView);
        toast(webThemeEnabled ? "已开启 KK Go 浅色主题（强制统一浅色）" : "已切换回 DSH 原始主题");
    }

    private String zoomSummary() {
        return "当前 " + webTextZoom + "% · 90–130% 可调，适配高分屏、平板与长辈阅读";
    }

    /** 对话网页字号：手机小屏怕字小、平板高分屏怕字更小，五档循环并立即写入 WebView。 */
    private void cycleWebTextZoom() {
        final int[] steps = {90, 100, 110, 120, 130};
        int idx = 1;
        for (int i = 0; i < steps.length; i++) {
            if (steps[i] == webTextZoom) { idx = i; break; }
        }
        webTextZoom = steps[(idx + 1) % steps.length];
        prefs.edit().putInt(KEY_WEB_TEXT_ZOOM, webTextZoom).apply();
        if (webView != null) {
            try { webView.getSettings().setTextZoom(webTextZoom); } catch (Exception ignored) {}
        }
        if (settingsZoomSub != null) settingsZoomSub.setText(zoomSummary());
        toast("对话页面字号：" + webTextZoom + "%");
    }

    private void refreshSettingsUi() {
        if (settingsVersionPill == null) return;
        if (settingsZoomSub != null) settingsZoomSub.setText(zoomSummary());
        applyThemeSwitchUi();
        applyLanShareUi();
        applyBackupAutoUi();
        refreshShizukuUi();
        settingsVersionPill.setText("v" + APP_VERSION);
        applyStorageTexts();
        styleSettingsModeTabs();
    }

    private void applyLanShareUi() {
        if (settingsLanSwitch == null) return;
        boolean on = LocalEngine.get(this).isLanShareEnabled();
        settingsLanSwitch.setBackground(KkUi.round(this, on ? KkUi.ACCENT : 0xFFD5DCE7, 99));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) settingsLanThumb.getLayoutParams();
        lp.leftMargin = dp(on ? 21 : 3);
        settingsLanThumb.setLayoutParams(lp);
        if (settingsLanState != null) {
            LocalEngine eng = LocalEngine.get(this);
            String state;
            boolean warn = false;
            if (!on) {
                state = "已关闭 · 仅手机本机可访问";
            } else if (eng.isRunning()) {
                if (!TextUtils.isEmpty(eng.getLanUrl())) {
                    state = "已开启 · 同 Wi-Fi 设备可通过局域网地址访问";
                } else {
                    state = "已开启 · 启动时未检测到 Wi-Fi/热点，当前仅本机可访问（连接后重启引擎）";
                    warn = true;
                }
            } else {
                state = "已开启 · 启动引擎后生效（需连接 Wi-Fi/热点）";
            }
            settingsLanState.setText(state);
            settingsLanState.setTextColor(warn ? KkUi.AMBER : (on ? KkUi.ACCENT_DEEP : KkUi.TEXT_DIM));
        }
    }

    private void toggleLanShare(boolean on) {
        prefs.edit().putBoolean(LocalEngine.PREF_LAN_SHARE, on).apply();
        applyLanShareUi();
        LocalEngine eng = LocalEngine.get(this);
        boolean running = eng.isRunning();
        if (running) {
            KkDialog.show(this, on ? "局域网共享已开启" : "局域网共享已关闭",
                    on ? "需要重启本机引擎才会让 DSH 监听当前 Wi-Fi/热点地址。\n\n开启后，同一 Wi-Fi 下拿到完整地址和 token 的电脑/平板即可访问手机上的会话与文件；DSH 只会绑定一个具体网卡地址，不会暴露到所有网络。请只在可信网络使用。"
                            : "需要重启本机引擎，之后 DSH 只监听本机 127.0.0.1，局域网内其他设备无法访问。",
                    "立即重启", this::restartEngineNow,
                    "稍后", null, null, null);
        } else {
            toast(on ? "局域网共享已开启，启动引擎后生效" : "局域网共享已关闭");
        }
    }

    private void showLanAddressDialog() {
        LocalEngine eng = LocalEngine.get(this);
        if (!eng.isLanShareEnabled()) {
            toast("请先开启局域网共享");
            return;
        }
        if (!eng.isRunning()) {
            toast("请先启动本机引擎（开启共享后需重启引擎生效）");
            return;
        }
        final String url = eng.getLanUrl();
        if (TextUtils.isEmpty(url)) {
            String hint = "当前引擎没有监听局域网地址。\n\n请确认手机已连接 Wi-Fi 或开启热点，然后到引擎页重启一次本机引擎，再回来查看局域网地址。\n\n（DSH 只允许绑定一个具体网卡地址；未检测到 Wi-Fi/热点时，引擎会安全地退回仅本机可访问。）";
            KkDialog.show(this, "局域网地址暂不可用", hint, "知道了", null, null, null, null, null);
            return;
        }
        String msg = "请在电脑/平板的浏览器中打开下面的完整地址（含 ?token=）：\n\n" + url
                + "\n\n· 手机与电脑需处于同一 Wi-Fi / 热点网络\n· 地址中的 token 等同登录凭据，请勿发给不可信的人\n· 手机端停止引擎、断开 Wi-Fi 或重启引擎后，此地址可能失效";
        KkDialog.show(this, "局域网访问地址", msg,
                "复制地址", () -> copyPlainText("局域网访问地址", url),
                "关闭", null, null, null);
    }

    private void copyDiagnostics() {
        try {
            LocalEngine eng = LocalEngine.get(this);
            StringBuilder sb = new StringBuilder();
            sb.append("=== KK Go 手机版诊断信息 ===\n");
            sb.append("应用版本：v").append(APP_VERSION).append(" (Build ").append(APP_VERSION_CODE).append(")\n");
            sb.append("设备：").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                    .append(" · Android ").append(Build.VERSION.RELEASE).append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
            sb.append("CPU 架构：").append(TextUtils.join(", ", Build.SUPPORTED_ABIS)).append("\n");
            sb.append("运行模式：").append(MODE_LOCAL.equals(runMode) ? "本机运行" : "连接电脑").append("\n");
            sb.append("引擎状态：").append(eng.isRunning() ? "运行中" : (eng.isStarting() ? "启动中" : (eng.isExtracted() ? "已停止" : "未安装"))).append("\n");
            if (eng.isRunning()) sb.append("本机地址：").append(eng.getReadyUrl()).append("\n");
            sb.append("运行时版本：DSH ").append(eng.getDshVersion())
                    .append(" · Node ").append(LocalEngine.NODE_VERSION)
                    .append(" · Python ").append(eng.getPythonVersion())
                    .append(" · pnpm ").append(eng.getPnpmVersion()).append("\n");
            sb.append("运行时占用：").append(cachedRuntimeBytes >= 0 ? formatBytes(cachedRuntimeBytes) : "未知")
                    .append(" · 可用空间：").append(cachedFreeBytes >= 0 ? formatBytes(cachedFreeBytes) : "未知").append("\n");
            boolean full = eng.hasFullStorageAccess();
            sb.append("文件访问：" ).append(full ? "所有文件访问" : "应用专属目录").append("\n");
            String tail = eng.tailText();
            if (!TextUtils.isEmpty(tail)) {
                if (tail.length() > 1800) tail = tail.substring(tail.length() - 1800);
                sb.append("\n--- 最近引擎日志 ---\n").append(tail).append("\n");
            }
            copyPlainText("KK Go 诊断信息", sb.toString());
        } catch (Exception e) {
            toast("收集诊断信息失败：" + shortErr(e));
        }
    }

    // ---------------------------------------------------------------------
    // 子页面基础设施（全屏覆盖：返回 + 标题 + 滚动内容 + 可选底部操作栏）
    // ---------------------------------------------------------------------

    private void ensureSubPageHost() {
        if (subPageHost != null) return;
        subPageHost = new FrameLayout(this);
        subPageHost.setBackgroundColor(BG);
        subPageHost.setClickable(true);

        LinearLayout col = KkUi.column(this);
        subPageHost.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout header = KkUi.row(this);
        subPageHeader = header;
        header.setBackgroundColor(KkUi.SURFACE);
        int headerPad = KkUi.isWide(this) ? KkUi.pageHorizontalPadding(this) : dp(8);
        header.setPadding(headerPad, 0, KkUi.isWide(this) ? headerPad : dp(12), 0);
        FrameLayout back = barIconButton(KkIconView.CHEVRON_LEFT, "返回", this::closeSubPage);
        header.addView(back, new LinearLayout.LayoutParams(dp(32), dp(32)));
        subPageTitle = KkUi.text(this, "", 15, KkUi.TEXT, true);
        subPageTitle.setSingleLine(true);
        subPageTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(3);
        header.addView(subPageTitle, tlp);
        col.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        View line = new View(this);
        line.setBackgroundColor(0xFFEEF1F6);
        col.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f))));

        subPageScroll = new ScrollView(this);
        subPageScroll.setBackgroundColor(BG);
        subPageScroll.setVerticalScrollBarEnabled(false);
        subPageScroll.setFillViewport(false);
        col.addView(subPageScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        subPageBottom = new FrameLayout(this);
        subPageBottom.setBackgroundColor(KkUi.SURFACE);
        subPageBottom.setElevation(dp(5));
        subPageBottom.setVisibility(View.GONE);
        col.addView(subPageBottom, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(subPageHost, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        subPageHost.setVisibility(View.GONE);
    }

    private void openSubPage(String key, String title, View content, View bottom) {
        ensureSubPageHost();
        subPageKey = key == null ? "" : key;
        subPageTitle.setText(title == null ? "" : title);
        subPageScroll.removeAllViews();
        subPageScroll.scrollTo(0, 0);
        subPageScroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        subPageBottom.removeAllViews();
        if (bottom != null) {
            subPageBottom.addView(bottom, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            subPageBottom.setVisibility(View.VISIBLE);
        } else {
            subPageBottom.setVisibility(View.GONE);
        }
        subPageHost.setVisibility(View.VISIBLE);
        subPageHost.bringToFront();
    }

    private boolean isSubPageOpen(String key) {
        return subPageHost != null && subPageHost.getVisibility() == View.VISIBLE && key.equals(subPageKey);
    }

    private void closeSubPage() {
        if (subPageHost == null) return;
        hideKeyboardAndClearFocus();
        subPageHost.setVisibility(View.GONE);
        subPageKey = "";
        if (subPageScroll != null) subPageScroll.removeAllViews();
        if (subPageBottom != null) {
            subPageBottom.removeAllViews();
            subPageBottom.setVisibility(View.GONE);
        }
        backupProgressPanel = null;
        backupProgressBar = null;
        backupProgressText = null;
        backupListCard = null;
        backupAutoSwitch = null;
        backupAutoThumb = null;
        terminalOutput = null;
        terminalRunningText = null;
        terminalRunBtn = null;
        terminalInput = null;
        armorSearchInput = null;
        armorCatsHost = null;
        armorListHost = null;
        armorCountText = null;
        shizukuOutput = null;
        shizukuOutputMeta = null;
        shizukuStatePill = null;
        shizukuHeroDesc = null;
        shizukuAuthBtn = null;
        shizukuRunBtn = null;
        shizukuInput = null;
        refreshEngineUi();
        refreshSettingsUi();
    }

    private void hideKeyboardAndClearFocus() {
        try {
            View f = getCurrentFocus();
            if (f != null) {
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(f.getWindowToken(), 0);
                f.clearFocus();
            }
        } catch (Exception ignored) {
        }
    }

    private LinearLayout pageColumn() {
        LinearLayout col = KkUi.column(this);
        KkUi.applyPagePadding(this, col);
        return col;
    }

    // ---------------------------------------------------------------------
    // 数据与备份中心
    // ---------------------------------------------------------------------

    private void openBackupPage() {
        LinearLayout col = pageColumn();

        LinearLayout hero = KkUi.softPanel(this, KkUi.ACCENT_TINT, 12);
        hero.setPadding(dp(12), dp(10), dp(12), dp(10));
        hero.addView(KkUi.text(this, "留一份随时可退的底", 15, KkUi.TEXT, true));
        TextView heroSub = KkUi.text(this,
                "备份为无密码 .tar.gz，自动排除 API Key、登录凭据、缓存、node_modules 与符号链接。\n会话数据建议停止引擎后备份，一致性最好；文件保存在应用内，卸载会清除，重要备份请导出到「下载/KKGo」。",
                11.6f, KkUi.TEXT_SUB, false);
        heroSub.setLineSpacing(dp(1.5f), 1.06f);
        LinearLayout.LayoutParams hslp = KkUi.lpMatchWrap();
        hslp.topMargin = dp(4);
        hero.addView(heroSub, hslp);
        col.addView(hero, KkUi.lpMatchWrap());

        backupProgressPanel = KkUi.softPanel(this, KkUi.ACCENT_SOFT, 10);
        backupProgressPanel.setPadding(dp(11), dp(9), dp(11), dp(9));
        backupProgressPanel.setVisibility(View.GONE);
        backupProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        backupProgressBar.setIndeterminate(true);
        backupProgressBar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(KkUi.ACCENT));
        backupProgressBar.setBackground(KkUi.round(this, 0xFFDCE9FF, 99));
        backupProgressPanel.addView(backupProgressBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4)));
        backupProgressText = KkUi.text(this, "正在备份…", 11.8f, KkUi.ACCENT_DEEP, true);
        LinearLayout.LayoutParams bptlp = KkUi.lpMatchWrap();
        bptlp.topMargin = dp(7);
        backupProgressPanel.addView(backupProgressText, bptlp);
        LinearLayout.LayoutParams bpplp = KkUi.lpMatchWrap();
        bpplp.topMargin = dp(8);
        col.addView(backupProgressPanel, bpplp);

        addSectionLabel(col, "新建备份", 14);
        LinearLayout createCard = KkUi.plainCard(this);
        createCard.setClipToOutline(true);
        LinearLayout fullRow = KkUi.actionRow(this, KkIconView.BACKUP, KkUi.ACCENT_SOFT, KkUi.ACCENT,
                "完整备份", "会话与配置 + 工作区与文档", "", true, false);
        fullRow.setOnClickListener(v -> startCreateBackup(BackupManager.SCOPE_FULL));
        createCard.addView(fullRow);
        KkUi.addDivider(this, createCard, 54);
        LinearLayout dshRow = KkUi.actionRow(this, KkIconView.CHAT, KkUi.OK_SOFT, KkUi.OK,
                "仅会话与配置", "DSH 会话、设置与插件配置（自动备份同款）", "", true, false);
        dshRow.setOnClickListener(v -> startCreateBackup(BackupManager.SCOPE_DSH));
        createCard.addView(dshRow);
        KkUi.addDivider(this, createCard, 54);
        LinearLayout workRow = KkUi.actionRow(this, KkIconView.FOLDER, KkUi.AMBER_SOFT, KkUi.AMBER,
                "仅工作区与文档", "workspace 与 Documents 目录", "", true, false);
        workRow.setOnClickListener(v -> startCreateBackup(BackupManager.SCOPE_WORKSPACE));
        createCard.addView(workRow);
        col.addView(createCard, KkUi.lpMatchWrap());

        LinearLayout listHead = KkUi.row(this);
        LinearLayout.LayoutParams lhlp = KkUi.lpMatchWrap();
        lhlp.topMargin = dp(14);
        lhlp.bottomMargin = dp(6);
        TextView listLabel = KkUi.sectionLabel(this, "已有备份");
        listLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        listHead.addView(listLabel);
        TextView refreshBtn = KkUi.text(this, "刷新", 12.5f, KkUi.ACCENT_DEEP, true);
        refreshBtn.setPadding(dp(10), dp(4), dp(2), dp(4));
        refreshBtn.setClickable(true);
        refreshBtn.setOnClickListener(v -> refreshBackupList());
        listHead.addView(refreshBtn);
        col.addView(listHead, lhlp);

        backupListCard = KkUi.column(this);
        col.addView(backupListCard, KkUi.lpMatchWrap());

        addSectionLabel(col, "自动备份", 14);
        LinearLayout autoCard = KkUi.plainCard(this);
        autoCard.setClipToOutline(true);
        LinearLayout autoRow = KkUi.row(this);
        autoRow.setBackground(KkUi.ripple(KkUi.round(this, KkUi.SURFACE, 0), 0x0F000000));
        autoRow.setClickable(true);
        autoRow.setFocusable(true);
        autoRow.setPadding(dp(12), dp(8.5f), dp(12), dp(8.5f));
        FrameLayout autoBadge = KkUi.iconBadge(this, KkIconView.CLOCK, KkUi.OK_SOFT, KkUi.OK, 30, 10);
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(dp(30), dp(30));
        ablp.rightMargin = dp(10);
        autoRow.addView(autoBadge, ablp);
        LinearLayout autoTexts = KkUi.column(this);
        autoTexts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        autoTexts.addView(KkUi.text(this, "每日自动备份", 13.5f, KkUi.TEXT, true));
        autoTexts.addView(KkUi.text(this, "每日自动备份会话与配置，保留最近 3 份", 11.5f, KkUi.TEXT_DIM, false));
        autoRow.addView(autoTexts);

        backupAutoSwitch = new FrameLayout(this);
        backupAutoThumb = new View(this);
        backupAutoThumb.setBackground(KkUi.round(this, KkUi.WHITE, 99));
        backupAutoThumb.setElevation(dp(1.5f));
        FrameLayout.LayoutParams bathlp = new FrameLayout.LayoutParams(dp(20), dp(20));
        bathlp.gravity = Gravity.CENTER_VERTICAL;
        bathlp.leftMargin = dp(3);
        backupAutoSwitch.addView(backupAutoThumb, bathlp);
        LinearLayout.LayoutParams baslp = new LinearLayout.LayoutParams(dp(44), dp(26));
        baslp.leftMargin = dp(10);
        autoRow.addView(backupAutoSwitch, baslp);
        autoRow.setOnClickListener(v -> toggleAutoBackup(!BackupManager.isAutoEnabled(this)));
        autoCard.addView(autoRow);
        KkUi.addDivider(this, autoCard, 54);
        TextView autoNote = KkUi.text(this,
                "自动备份在引擎停止后的空闲时间于后台执行，不打断对话；每天最多一次。空间不足或引擎正在安装时会自动跳过，下次再补上。",
                11.8f, KkUi.TEXT_DIM, false);
        autoNote.setLineSpacing(dp(1.5f), 1.06f);
        autoNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.3f);
        autoNote.setPadding(dp(12), dp(8), dp(12), dp(10));
        autoCard.addView(autoNote);
        col.addView(autoCard, KkUi.lpMatchWrap());

        openSubPage("backup", "数据与备份", col, null);
        refreshBackupList();
        applyBackupAutoUi();
    }

    private void refreshBackupList() {
        if (backupListCard == null) return;
        backupListCard.removeAllViews();
        List<BackupManager.BackupInfo> list;
        try {
            list = BackupManager.listBackups(this);
        } catch (Exception e) {
            list = new ArrayList<>();
        }
        if (list.isEmpty()) {
            LinearLayout empty = KkUi.softPanel(this, KkUi.SURFACE, 12);
            empty.setBackground(KkUi.round(this, KkUi.SURFACE, 12, KkUi.STROKE, 1));
            empty.setPadding(dp(12), dp(14), dp(12), dp(14));
            empty.addView(KkUi.text(this, "还没有备份", 13.5f, KkUi.TEXT_SUB, true));
            TextView es = KkUi.text(this, "点上方任意范围即可创建第一份备份；重要数据建议同时导出到下载目录长期保存。",
                    11.8f, KkUi.TEXT_DIM, false);
            es.setLineSpacing(dp(2), 1.08f);
            LinearLayout.LayoutParams eslp = KkUi.lpMatchWrap();
            eslp.topMargin = dp(5);
            empty.addView(es, eslp);
            backupListCard.addView(empty, KkUi.lpMatchWrap());
            return;
        }
        SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.US);
        for (int i = 0; i < list.size(); i++) {
            final BackupManager.BackupInfo b = list.get(i);
            String title = fmt.format(new Date(b.mtime)) + " · " + b.scopeLabel();
            String sub = (b.auto ? "自动备份" : "手动备份") + " · " + BackupManager.humanSize(b.size) + " · 点击管理";
            LinearLayout row = KkUi.actionRow(this,
                    b.auto ? KkIconView.CLOCK : KkIconView.BACKUP,
                    b.auto ? KkUi.OK_SOFT : KkUi.ACCENT_SOFT,
                    b.auto ? KkUi.OK : KkUi.ACCENT,
                    title, sub, "", true, false);
            row.setBackground(KkUi.ripple(KkUi.round(this, KkUi.SURFACE, 12, KkUi.STROKE, 1), 0x0F000000));
            row.setOnClickListener(v -> showBackupActions(b));
            LinearLayout.LayoutParams rlp = KkUi.lpMatchWrap();
            if (i > 0) rlp.topMargin = dp(6);
            backupListCard.addView(row, rlp);
        }
    }

    private void showBackupActions(final BackupManager.BackupInfo b) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        String info = "范围：" + b.scopeLabel()
                + "\n时间：" + fmt.format(new Date(b.mtime))
                + "\n大小：" + BackupManager.humanSize(b.size)
                + "\n文件：" + b.name
                + "\n\n恢复前会停止引擎并自动留一份安全备份；导出会复制到「下载/KKGo」。";
        KkDialog.show(this, "备份管理", info,
                "恢复此备份", () -> confirmRestoreBackup(b),
                "导出到下载", () -> exportBackupToDownloads(b),
                "删除", () -> confirmDeleteBackup(b));
    }

    private void confirmDeleteBackup(final BackupManager.BackupInfo b) {
        KkDialog.show(this, "删除这份备份？",
                "将删除应用内备份：" + b.name + "\n大小：" + BackupManager.humanSize(b.size) + "。\n删除后无法找回；如已导出到下载目录，导出文件不受影响。",
                "删除", () -> {
                    if (backupBusy) {
                        toast("备份任务进行中，请稍候");
                        return;
                    }
                    if (b.file != null && b.file.delete()) {
                        toast("已删除备份");
                        refreshBackupList();
                    } else {
                        toast("删除失败，文件可能已不存在");
                        refreshBackupList();
                    }
                },
                "取消", null, null, null);
    }

    private void exportBackupToDownloads(final BackupManager.BackupInfo b) {
        if (b == null || b.file == null || !b.file.isFile()) {
            toast("备份文件不存在");
            return;
        }
        final String savedName = sanitizeName(b.name);
        toast("正在导出 " + savedName + "…");
        new Thread(() -> {
            String err = null;
            try {
                ContentResolver cr = getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, savedName);
                values.put(MediaStore.Downloads.MIME_TYPE, "application/gzip");
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/KKGo");
                values.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new IOException("无法写入系统下载目录");
                boolean ok = false;
                try (InputStream in = new FileInputStream(b.file); OutputStream os = cr.openOutputStream(uri)) {
                    if (os == null) throw new IOException("无法打开输出流");
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                    ok = true;
                } finally {
                    if (!ok) {
                        try {
                            cr.delete(uri, null, null);
                        } catch (Exception ignored) {
                        }
                    }
                }
                values.clear();
                values.put(MediaStore.Downloads.IS_PENDING, 0);
                cr.update(uri, values, null, null);
            } catch (Exception e) {
                err = AppUpdateManager.shortErr(e);
            }
            final String fe = err;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (fe != null) toast("导出失败：" + fe);
                else toast("已导出到 下载/KKGo/" + savedName);
            });
        }, "kkgo-backup-export").start();
    }

    private void startCreateBackup(final String scope) {
        if (backupBusy) {
            toast("正在处理备份任务，请稍候…");
            return;
        }
        final LocalEngine eng = LocalEngine.get(this);
        if (!eng.isExtracted()) {
            toast("请先启动一次本机引擎，完成运行时安装后再备份");
            return;
        }
        if (eng.isStarting()) {
            toast("引擎正在启动或安装，请稍候再备份");
            return;
        }
        if (eng.isRunning() && (BackupManager.SCOPE_FULL.equals(scope) || BackupManager.SCOPE_DSH.equals(scope))) {
            KkDialog.show(this, "引擎正在运行",
                    "正在写入会话或配置，为保证备份内容一致，建议先停止引擎再备份。\n\n停止引擎不会删除任何数据，备份完成后可再到引擎页重新启动。",
                    "停止引擎并备份", () -> {
                        stopLocalEngine();
                        ui.postDelayed(() -> {
                            if (!isFinishing() && !isDestroyed() && !backupBusy) startCreateBackupNow(scope);
                        }, 1500);
                    },
                    "直接备份", () -> startCreateBackupNow(scope),
                    null, null);
            return;
        }
        startCreateBackupNow(scope);
    }

    private void startCreateBackupNow(final String scope) {
        if (backupBusy || autoBackupRunning) {
            toast("正在处理备份任务，请稍候…");
            return;
        }
        final LocalEngine eng = LocalEngine.get(this);
        backupBusy = true;
        setBackupProgressUi(true, "正在准备备份（" + BackupManager.labelOf(scope) + "）…");
        new Thread(() -> {
            try {
                BackupManager.BackupInfo info = BackupManager.createBackup(getApplicationContext(), eng, scope, false,
                        (phase, bytes, files) -> ui.post(() -> {
                            if (isSubPageOpen("backup") && backupProgressText != null) {
                                backupProgressText.setText(phase + " · " + BackupManager.humanSize(bytes) + " / " + files + " 个文件");
                            }
                        }));
                ui.post(() -> {
                    backupBusy = false;
                    setBackupProgressUi(false, "");
                    if (isFinishing() || isDestroyed()) return;
                    toast("备份完成：" + info.name + "（" + BackupManager.humanSize(info.size) + "）");
                    if (isSubPageOpen("backup")) refreshBackupList();
                });
            } catch (Throwable t) {
                final String msg = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                ui.post(() -> {
                    backupBusy = false;
                    setBackupProgressUi(false, "");
                    if (isFinishing() || isDestroyed()) return;
                    KkDialog.show(MainActivity.this, "备份失败", msg, "知道了", null, null, null, null, null);
                });
            }
        }, "kkgo-backup-create").start();
    }

    private void setBackupProgressUi(boolean visible, String msg) {
        if (backupProgressPanel != null) backupProgressPanel.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible && backupProgressText != null) backupProgressText.setText(msg);
    }

    private void applyBackupAutoUi() {
        if (backupAutoSwitch == null || backupAutoThumb == null) return;
        boolean on = BackupManager.isAutoEnabled(this);
        backupAutoSwitch.setBackground(KkUi.round(this, on ? KkUi.ACCENT : 0xFFD5DCE7, 99));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) backupAutoThumb.getLayoutParams();
        lp.leftMargin = dp(on ? 21 : 3);
        backupAutoThumb.setLayoutParams(lp);
    }

    private void toggleAutoBackup(boolean on) {
        BackupManager.setAutoEnabled(this, on);
        applyBackupAutoUi();
        toast(on ? "已开启每日自动备份（保留最近 3 份）" : "已关闭每日自动备份");
    }

    private void confirmRestoreBackup(final BackupManager.BackupInfo b) {
        if (backupBusy || autoBackupRunning) {
            toast("正在处理备份任务，请稍候…");
            return;
        }
        LocalEngine eng = LocalEngine.get(this);
        if (eng.isStarting() || localStarting) {
            toast("引擎正在启动或安装，请稍候再恢复");
            return;
        }
        String msg = "将把「" + b.name + "」（" + b.scopeLabel() + " · " + BackupManager.humanSize(b.size) + "）恢复到手机运行时。\n\n"
                + "· 恢复前会停止当前本机引擎\n"
                + "· 会自动先创建一份同范围的安全备份\n"
                + "· 备份中的同名文件会覆盖现有文件（会话历史与工作区改动请先确认）\n"
                + "· 恢复完成后需要重新启动引擎";
        KkDialog.show(this, "恢复备份", msg,
                "停止并恢复", () -> performRestoreBackup(b),
                "取消", null, null, null);
    }

    private void performRestoreBackup(final BackupManager.BackupInfo b) {
        if (backupBusy || autoBackupRunning) {
            toast("正在处理备份任务，请稍候…");
            return;
        }
        final LocalEngine eng = LocalEngine.get(this);
        backupBusy = true;
        final boolean hadEngine = eng.isRunning() || eng.isStarting() || localStarting;
        if (hadEngine) {
            stopLocalEngine();
        }
        setBackupProgressUi(true, "正在停止引擎并准备恢复…");
        new Thread(() -> {
            try {
                if (hadEngine) Thread.sleep(1400);
                ui.post(() -> {
                    if (isSubPageOpen("backup") && backupProgressText != null) {
                        backupProgressText.setText("正在创建恢复前安全备份（" + b.scopeLabel() + "）…");
                    }
                });
                final String safetyScope = TextUtils.isEmpty(b.scope) ? BackupManager.SCOPE_FULL : b.scope;
                BackupManager.createBackup(getApplicationContext(), eng, safetyScope, true, null);
                ui.post(() -> {
                    if (isSubPageOpen("backup") && backupProgressText != null) {
                        backupProgressText.setText("正在恢复备份，请勿关闭应用…");
                    }
                });
                BackupManager.restoreBackup(getApplicationContext(), eng, b.file,
                        (phase, bytes, files) -> ui.post(() -> {
                            if (isSubPageOpen("backup") && backupProgressText != null) {
                                backupProgressText.setText(phase + " · " + BackupManager.humanSize(bytes) + " / " + files + " 个文件");
                            }
                        }));
                ui.post(() -> {
                    backupBusy = false;
                    setBackupProgressUi(false, "");
                    if (isFinishing() || isDestroyed()) return;
                    refreshEngineUi();
                    refreshSettingsUi();
                    KkDialog.show(MainActivity.this, "恢复完成",
                            "已将备份恢复到手机运行时，并保留了恢复前的安全备份。\n\n建议立即重新启动本机引擎，让会话与配置生效。",
                            "立即启动", () -> {
                                closeSubPage();
                                selectTab(TAB_CHAT);
                                startLocalMode(true);
                            },
                            "稍后", () -> {
                                closeSubPage();
                                selectTab(TAB_ENGINE);
                            }, null, null);
                });
            } catch (Throwable t) {
                final String msg = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                ui.post(() -> {
                    backupBusy = false;
                    setBackupProgressUi(false, "");
                    if (isFinishing() || isDestroyed()) return;
                    refreshEngineUi();
                    refreshSettingsUi();
                    if (isSubPageOpen("backup")) refreshBackupList();
                    KkDialog.show(MainActivity.this, "恢复失败", msg, "知道了", null, null, null, null, null);
                });
            }
        }, "kkgo-backup-restore").start();
    }

    private void maybeRunAutoBackup() {
        if (autoBackupRunning || backupBusy) return;
        if (!BackupManager.isAutoEnabled(this)) return;
        long now = System.currentTimeMillis();
        if (now - BackupManager.lastAutoAt(this) < 24L * 3600_000L) return;
        LocalEngine eng = LocalEngine.get(this);
        if (!eng.isExtracted() || eng.isStarting() || localStarting) return;
        // 引擎运行中也可做每日备份：启动后先稳定运行 5 分钟再快照，避免刚启动写配置时内容不一致；
        // 停止引擎后会立刻触发一次（由 stopLocalEngine 调度），不再强依赖 Activity 存活时手动停止。
        if (eng.isRunning() && engineReadyAt > 0 && now - engineReadyAt < 5L * 60_000L) return;
        if (now - lastAutoBackupCheck < 60_000L) return;
        lastAutoBackupCheck = now;
        autoBackupRunning = true;
        new Thread(() -> {
            BackupManager.BackupInfo made = null;
            try {
                made = BackupManager.autoBackupIfDue(getApplicationContext(), eng, null);
            } catch (Throwable ignored) {
            }
            final BackupManager.BackupInfo fmade = made;
            runOnUiThread(() -> {
                autoBackupRunning = false;
                if (fmade == null || isFinishing() || isDestroyed()) return;
                if (isSubPageOpen("backup")) refreshBackupList();
                toast("已自动备份会话与配置 · " + BackupManager.humanSize(fmade.size));
            });
        }, "kkgo-auto-backup").start();
    }

    // ---------------------------------------------------------------------
    // 快捷终端
    // ---------------------------------------------------------------------

    private void openTerminalPage() {
        final LocalEngine eng = LocalEngine.get(this);
        terminalBuffer.setLength(0);
        terminalBuffer.append("KK Go 快捷终端\n")
                .append("在手机内置 Ubuntu 运行时中以 root 执行，工作目录 /root/workspace。\n")
                .append("支持非交互命令（ls、cat、node -v、df -h 等），单条命令最长运行 30 秒，输出上限 128 KB。\n");

        LinearLayout col = pageColumn();

        LinearLayout envCard = KkUi.card(this);
        LinearLayout envRow = KkUi.row(this);
        FrameLayout envBadge = KkUi.iconBadge(this, KkIconView.TERMINAL, KkUi.AMBER_SOFT, KkUi.AMBER, 30, 10);
        LinearLayout.LayoutParams eblp = new LinearLayout.LayoutParams(dp(30), dp(30));
        eblp.rightMargin = dp(10);
        envRow.addView(envBadge, eblp);
        LinearLayout envTexts = KkUi.column(this);
        envTexts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        envTexts.addView(KkUi.text(this, "手机内置运行时", 13.5f, KkUi.TEXT, true));
        TextView envSub = KkUi.text(this,
                "DSH " + eng.getDshVersion() + " · Node " + LocalEngine.NODE_VERSION
                        + " · Python " + eng.getPythonVersion() + " · " + (eng.isExtracted() ? "已安装" : "未安装"),
                11.2f, eng.isExtracted() ? KkUi.TEXT_DIM : KkUi.AMBER, false);
        envSub.setSingleLine(true);
        envSub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams eslp = KkUi.lpMatchWrap();
        eslp.topMargin = dp(2);
        envTexts.addView(envSub, eslp);
        envRow.addView(envTexts);
        envCard.addView(envRow);
        if (!eng.isExtracted()) {
            TextView warn = KkUi.text(this, "运行时尚未安装：请先到「引擎」页启动一次本机引擎，完成约 1.6 GB 的解压后再使用终端。",
                    11.5f, KkUi.AMBER, false);
            warn.setLineSpacing(dp(1.5f), 1.05f);
            LinearLayout.LayoutParams wlp = KkUi.lpMatchWrap();
            wlp.topMargin = dp(7);
            envCard.addView(warn, wlp);
        }
        col.addView(envCard, KkUi.lpMatchWrap());

        addSectionLabel(col, "快捷命令", 14);
        final String[][] quick = new String[][]{
                {"系统信息", "cat /etc/os-release | head -n 4; echo; uname -a", String.valueOf(KkIconView.INFO)},
                {"版本组件", "node -v; python3 --version; pnpm -v 2>/dev/null || true", String.valueOf(KkIconView.CPU)},
                {"磁盘占用", "df -h / /root /tmp", String.valueOf(KkIconView.STORAGE)},
                {"工作区文件", "ls -lah /root/workspace; echo; ls -lah /root/Documents 2>/dev/null || true", String.valueOf(KkIconView.FOLDER)},
                {"内存与进程", "free -h 2>/dev/null || head -n 4 /proc/meminfo; echo; ps -ef | head -n 12", String.valueOf(KkIconView.SWAP)},
                {"已装插件", "ls -1 /root/.dsh 2>/dev/null | head -n 40; echo; ls -1 /usr/local/lib/node_modules/@deepseek-ai 2>/dev/null | head -n 40", String.valueOf(KkIconView.PAPERCLIP)}
        };
        for (int r = 0; r < 3; r++) {
            LinearLayout qrow = KkUi.row(this);
            for (int c = 0; c < 2; c++) {
                final String[] item = quick[r * 2 + c];
                LinearLayout btn = KkUi.iconTextButton(this, Integer.parseInt(item[2]), item[0],
                        KkUi.TEXT_SUB, KkUi.SURFACE, KkUi.STROKE, 10, 36);
                btn.setOnClickListener(v -> {
                    if (terminalInput != null) terminalInput.setText(item[1]);
                    runTerminalCommand(item[1]);
                });
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(36), 1f);
                if (c == 1) blp.leftMargin = dp(7);
                qrow.addView(btn, blp);
            }
            LinearLayout.LayoutParams qlp = KkUi.lpMatchWrap();
            if (r > 0) qlp.topMargin = dp(6);
            col.addView(qrow, qlp);
        }

        LinearLayout outHead = KkUi.row(this);
        LinearLayout.LayoutParams ohlp = KkUi.lpMatchWrap();
        ohlp.topMargin = dp(14);
        ohlp.bottomMargin = dp(6);
        TextView outLabel = KkUi.sectionLabel(this, "命令输出");
        outLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        outHead.addView(outLabel);
        TextView copyOut = KkUi.text(this, "复制输出", 12.5f, KkUi.ACCENT_DEEP, true);
        copyOut.setPadding(dp(10), dp(4), dp(10), dp(4));
        copyOut.setClickable(true);
        copyOut.setOnClickListener(v -> copyPlainText("终端输出", terminalBuffer.toString()));
        outHead.addView(copyOut);
        TextView clearOut = KkUi.text(this, "清空", 12.5f, KkUi.TEXT_SUB, true);
        clearOut.setPadding(dp(8), dp(4), dp(2), dp(4));
        clearOut.setClickable(true);
        clearOut.setOnClickListener(v -> {
            terminalBuffer.setLength(0);
            if (terminalOutput != null) terminalOutput.setText("（输出已清空）");
        });
        outHead.addView(clearOut);
        col.addView(outHead, ohlp);

        FrameLayout outBox = new FrameLayout(this);
        outBox.setBackground(KkUi.round(this, 0xFFF6F8FB, 10, KkUi.STROKE, 1));
        terminalOutput = KkUi.text(this, terminalBuffer.toString(), 11.2f, 0xFF2B3648, false);
        terminalOutput.setTypeface(Typeface.MONOSPACE);
        terminalOutput.setLineSpacing(dp(1.5f), 1.05f);
        terminalOutput.setPadding(dp(10), dp(10), dp(10), dp(10));
        outBox.addView(terminalOutput, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(outBox, KkUi.lpMatchWrap());

        terminalRunningText = KkUi.text(this, "就绪 · 命令在 proot 运行时中执行", 11.2f, KkUi.TEXT_DIM, false);
        LinearLayout.LayoutParams trlp = KkUi.lpMatchWrap();
        trlp.topMargin = dp(6);
        col.addView(terminalRunningText, trlp);

        // 底部固定输入栏
        LinearLayout bottom = KkUi.column(this);
        View bline = new View(this);
        bline.setBackgroundColor(0xFFEEF1F6);
        bottom.addView(bline, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))));
        LinearLayout inputRow = KkUi.row(this);
        inputRow.setPadding(dp(10), dp(7), dp(10), dp(7));
        terminalInput = new EditText(this);
        terminalInput.setHint("输入命令，如 ls /root/workspace");
        terminalInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        terminalInput.setTextColor(KkUi.TEXT);
        terminalInput.setHintTextColor(KkUi.TEXT_DIM);
        terminalInput.setSingleLine(true);
        terminalInput.setBackground(KkUi.round(this, 0xFFF6F8FB, 10, KkUi.STROKE, 1));
        terminalInput.setPadding(dp(11), dp(8), dp(11), dp(8));
        terminalInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        terminalInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER
                    && event.getAction() == android.view.KeyEvent.ACTION_DOWN)) {
                runTerminalCommand(terminalInput.getText().toString());
                return true;
            }
            return false;
        });
        inputRow.addView(terminalInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        terminalRunBtn = KkUi.primaryButton(this, "运行");
        terminalRunBtn.setOnClickListener(v -> {
            if (terminalInput != null) runTerminalCommand(terminalInput.getText().toString());
        });
        LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(dp(68), dp(38));
        rblp.leftMargin = dp(7);
        inputRow.addView(terminalRunBtn, rblp);
        bottom.addView(inputRow, KkUi.lpMatchWrap());

        openSubPage("terminal", "快捷终端", col, bottom);
        updateTerminalRunUi();
        if (subPageScroll != null) subPageScroll.scrollTo(0, 0);
    }

    private void appendTerminal(String s) {
        if (s == null) return;
        terminalBuffer.append(s);
        if (terminalBuffer.length() > 96 * 1024) {
            terminalBuffer.delete(0, terminalBuffer.length() - 96 * 1024);
        }
        if (terminalOutput != null) terminalOutput.setText(terminalBuffer.toString());
        if (subPageScroll != null) {
            subPageScroll.post(() -> {
                try {
                    if (isSubPageOpen("terminal")) subPageScroll.fullScroll(View.FOCUS_DOWN);
                } catch (Exception ignored) {
                }
            });
        }
    }

    private void updateTerminalRunUi() {
        if (terminalRunBtn != null) {
            terminalRunBtn.setText(terminalRunning ? "运行中" : "运行");
            terminalRunBtn.setEnabled(!terminalRunning);
            terminalRunBtn.setAlpha(terminalRunning ? 0.55f : 1f);
        }
        if (terminalRunningText != null) {
            terminalRunningText.setText(terminalRunning ? "正在执行命令，请稍候（单条最长 30 秒）…" : "就绪 · 命令在 proot 运行时中执行");
            terminalRunningText.setTextColor(terminalRunning ? KkUi.ACCENT_DEEP : KkUi.TEXT_DIM);
        }
    }

    private void runTerminalCommand(String raw) {
        final String cmd = raw == null ? "" : raw.trim();
        if (cmd.isEmpty()) {
            toast("请输入要执行的命令");
            return;
        }
        if (terminalRunning) {
            toast("上一条命令还在运行，请稍候…");
            return;
        }
        final LocalEngine eng = LocalEngine.get(this);
        if (!eng.isExtracted()) {
            appendTerminal("\n$ " + cmd + "\n[未安装] 请先到引擎页启动一次本机引擎，完成运行时安装。\n");
            toast("请先启动一次本机引擎");
            return;
        }
        if (eng.isStarting()) {
            toast("引擎正在启动或安装，请稍候再试");
            return;
        }
        terminalRunning = true;
        updateTerminalRunUi();
        appendTerminal("\n$ " + cmd + "\n");
        new Thread(() -> {
            String out;
            try {
                out = eng.execGuestCommand(cmd, 30);
            } catch (Throwable e) {
                String m = e.getMessage();
                out = "执行失败：" + (m == null || m.isEmpty() ? e.getClass().getSimpleName() : m);
            }
            final String fout = out;
            runOnUiThread(() -> {
                terminalRunning = false;
                updateTerminalRunUi();
                if (isSubPageOpen("terminal")) appendTerminal(fout + "\n");
            });
        }, "kkgo-terminal-cmd").start();
    }

    // ---------------------------------------------------------------------
    // 破甲工坊（提示词工作台）
    // ---------------------------------------------------------------------

    private TextView findActionRowSubtitle(LinearLayout row) {
        if (row == null) return null;
        for (int i = 0; i < row.getChildCount(); i++) {
            View ch = row.getChildAt(i);
            if (ch instanceof LinearLayout && ((LinearLayout) ch).getOrientation() == LinearLayout.VERTICAL
                    && ((ViewGroup) ch).getChildCount() >= 2) {
                View sub = ((LinearLayout) ch).getChildAt(1);
                if (sub instanceof TextView) return (TextView) sub;
            }
        }
        return null;
    }

    private void openArmorPage() {
        armorQuery = "";
        armorCategory = ArmorWorkshop.CAT_ALL;
        LinearLayout col = pageColumn();

        LinearLayout hero = KkUi.softPanel(this, KkUi.AMBER_SOFT, 12);
        hero.setPadding(dp(12), dp(10), dp(12), dp(10));
        hero.addView(KkUi.text(this, "提示词工作台", 15, KkUi.TEXT, true));
        TextView hs = KkUi.text(this,
                "与电脑端破甲工坊同源：人格覆盖、规则重写、开发者模式、逻辑引导、编码特化、角色扮演、创意写作、安全研究、极简。可查看全文、复制或一键填入当前会话；自定义与收藏只保存在本机。",
                11.5f, KkUi.TEXT_SUB, false);
        hs.setLineSpacing(dp(1.5f), 1.06f);
        LinearLayout.LayoutParams hslp = KkUi.lpMatchWrap();
        hslp.topMargin = dp(4);
        hero.addView(hs, hslp);
        armorCountText = KkUi.text(this, "", 11.2f, KkUi.AMBER, true);
        LinearLayout.LayoutParams aclp = KkUi.lpMatchWrap();
        aclp.topMargin = dp(6);
        hero.addView(armorCountText, aclp);
        col.addView(hero, KkUi.lpMatchWrap());

        // 搜索框
        FrameLayout searchWrap = new FrameLayout(this);
        searchWrap.setBackground(KkUi.round(this, KkUi.SURFACE, 10, KkUi.STROKE, 1));
        armorSearchInput = new EditText(this);
        armorSearchInput.setHint("搜索标题、标签或提示词内容");
        armorSearchInput.setHintTextColor(0xFFA7B0BF);
        armorSearchInput.setTextColor(KkUi.TEXT);
        armorSearchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        armorSearchInput.setSingleLine(true);
        armorSearchInput.setInputType(InputType.TYPE_CLASS_TEXT);
        armorSearchInput.setBackground(null);
        armorSearchInput.setPadding(dp(11), dp(8), dp(11), dp(8));
        armorSearchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        armorSearchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                armorQuery = s == null ? "" : s.toString();
                renderArmorList();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        searchWrap.addView(armorSearchInput, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams swlp = KkUi.lpMatchWrap();
        swlp.topMargin = dp(10);
        col.addView(searchWrap, swlp);

        // 分类横向滚动条
        HorizontalScrollView catsScroll = new HorizontalScrollView(this);
        catsScroll.setHorizontalScrollBarEnabled(false);
        catsScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        armorCatsHost = KkUi.row(this);
        catsScroll.addView(armorCatsHost, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams cslp = KkUi.lpMatchWrap();
        cslp.topMargin = dp(7);
        col.addView(catsScroll, cslp);

        // 新建 / 导入 / 导出
        LinearLayout actions = KkUi.row(this);
        TextView newBtn = KkUi.primaryButton(this, "新建提示词");
        newBtn.setOnClickListener(v -> showArmorEditorDialog(null));
        actions.addView(newBtn, new LinearLayout.LayoutParams(0, dp(36), 1f));
        TextView importBtn = KkUi.tonalButton(this, "导入");
        importBtn.setOnClickListener(v -> showArmorImportDialog());
        LinearLayout.LayoutParams iblp = new LinearLayout.LayoutParams(dp(60), dp(36));
        iblp.leftMargin = dp(6);
        actions.addView(importBtn, iblp);
        TextView exportBtn = KkUi.outlineButton(this, "导出");
        exportBtn.setOnClickListener(v -> exportArmorJson());
        LinearLayout.LayoutParams eblp = new LinearLayout.LayoutParams(dp(60), dp(36));
        eblp.leftMargin = dp(6);
        actions.addView(exportBtn, eblp);
        LinearLayout.LayoutParams actlp = KkUi.lpMatchWrap();
        actlp.topMargin = dp(9);
        col.addView(actions, actlp);

        armorListHost = KkUi.column(this);
        LinearLayout.LayoutParams alhp = KkUi.lpMatchWrap();
        alhp.topMargin = dp(4);
        col.addView(armorListHost, alhp);

        TextView note = KkUi.text(this,
                "提示词来自电脑端内置数据与你的本机输入，请自行判断使用场景并遵守所在平台规则。",
                11.5f, KkUi.TEXT_DIM, false);
        note.setLineSpacing(dp(1.5f), 1.06f);
        LinearLayout.LayoutParams nlp = KkUi.lpMatchWrap();
        nlp.topMargin = dp(12);
        col.addView(note, nlp);

        openSubPage("armor", "破甲工坊", col, null);
        renderArmorCategories();
        renderArmorList();
        if (subPageScroll != null) subPageScroll.scrollTo(0, 0);
    }

    private void renderArmorCategories() {
        if (armorCatsHost == null) return;
        // 分类顺序：固定分类 → 用户自定义的新分类 → 收藏 → 自定义
        List<String> cats = new ArrayList<>();
        for (String c : ArmorWorkshop.CATEGORIES) {
            if (ArmorWorkshop.CAT_FAV.equals(c) || ArmorWorkshop.CAT_CUSTOM.equals(c)) continue;
            if (!cats.contains(c)) cats.add(c);
        }
        for (ArmorWorkshop.Prompt p : ArmorWorkshop.loadAll(this)) {
            if (p.cat != null && !p.cat.trim().isEmpty() && !cats.contains(p.cat)) cats.add(p.cat);
        }
        cats.add(ArmorWorkshop.CAT_FAV);
        cats.add(ArmorWorkshop.CAT_CUSTOM);
        if (!cats.contains(armorCategory)) armorCategory = ArmorWorkshop.CAT_ALL;
        armorCatsHost.removeAllViews();
        for (int i = 0; i < cats.size(); i++) {
            final String cat = cats.get(i);
            boolean sel = cat.equals(armorCategory);
            TextView chip = KkUi.text(this, cat, 11.5f, sel ? KkUi.WHITE : KkUi.TEXT_SUB, sel);
            chip.setPadding(dp(10), dp(5), dp(10), dp(5));
            chip.setSingleLine(true);
            chip.setBackground(sel ? KkUi.round(this, KkUi.ACCENT, 99)
                    : KkUi.round(this, KkUi.SURFACE, 99, KkUi.STROKE, 1));
            chip.setClickable(true);
            chip.setFocusable(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = dp(5);
            chip.setOnClickListener(v -> {
                armorCategory = cat;
                renderArmorCategories();
                renderArmorList();
            });
            armorCatsHost.addView(chip, lp);
        }
    }

    private void renderArmorList() {
        if (armorListHost == null) return;
        List<ArmorWorkshop.Prompt> all = ArmorWorkshop.loadAll(this);
        int builtin = 0, custom = 0, fav = 0;
        for (ArmorWorkshop.Prompt p : all) {
            if (p.builtin) builtin++;
            else custom++;
            if (p.favorite) fav++;
        }
        List<ArmorWorkshop.Prompt> items = ArmorWorkshop.search(this, armorQuery, armorCategory);
        if (armorCountText != null) {
            armorCountText.setText("内置 " + builtin + " 条 · 自定义 " + custom + " 条 · 收藏 " + fav
                    + " 条 · 当前显示 " + items.size() + " 条");
        }
        armorListHost.removeAllViews();
        if (items.isEmpty()) {
            LinearLayout empty = KkUi.plainCard(this);
            empty.setPadding(dp(12), dp(16), dp(12), dp(16));
            empty.setGravity(Gravity.CENTER);
            empty.addView(KkUi.text(this, "没有匹配的提示词", 14, KkUi.TEXT, true));
            TextView es = KkUi.text(this, "换个关键词或分类，或者点上方「新建提示词」写下自己的版本。",
                    12, KkUi.TEXT_DIM, false);
            es.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams eslp = KkUi.lpMatchWrap();
            eslp.topMargin = dp(5);
            empty.addView(es, eslp);
            LinearLayout.LayoutParams elp = KkUi.lpMatchWrap();
            elp.topMargin = dp(12);
            armorListHost.addView(empty, elp);
            return;
        }
        for (ArmorWorkshop.Prompt p : items) {
            armorListHost.addView(buildArmorCard(p), KkUi.lpWithTop(this, 8));
        }
    }

    private LinearLayout buildArmorCard(final ArmorWorkshop.Prompt p) {
        LinearLayout card = KkUi.plainCard(this);
        card.setPadding(dp(11), dp(9), dp(11), dp(9));

        LinearLayout top = KkUi.row(this);
        top.addView(KkUi.pill(this, p.cat, KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP));
        LinearLayout.LayoutParams kindLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        kindLp.leftMargin = dp(6);
        top.addView(KkUi.pill(this, p.builtin ? "内置" : "自定义",
                p.builtin ? KkUi.SURFACE_TINT : KkUi.OK_SOFT,
                p.builtin ? KkUi.TEXT_SUB : KkUi.OK), kindLp);
        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        FrameLayout favBtn = new FrameLayout(this);
        favBtn.setBackground(KkUi.ripple(KkUi.round(this, 0xFFF6F8FB, 99), 0x14000000));
        favBtn.setClickable(true);
        favBtn.setFocusable(true);
        KkIconView star = new KkIconView(this, p.favorite ? KkIconView.STAR_FILLED : KkIconView.STAR,
                p.favorite ? KkUi.AMBER : 0xFFA9B3C4);
        FrameLayout.LayoutParams starLp = new FrameLayout.LayoutParams(dp(17), dp(17));
        starLp.gravity = Gravity.CENTER;
        favBtn.addView(star, starLp);
        favBtn.setOnClickListener(v -> {
            boolean now = ArmorWorkshop.toggleFavorite(this, p);
            toast(now ? "已收藏 · " + p.title : "已取消收藏");
            renderArmorList();
        });
        top.addView(favBtn, new LinearLayout.LayoutParams(dp(28), dp(28)));
        card.addView(top, KkUi.lpMatchWrap());

        TextView title = KkUi.text(this, p.title, 14.5f, KkUi.TEXT, true);
        LinearLayout.LayoutParams tlp = KkUi.lpMatchWrap();
        tlp.topMargin = dp(6);
        card.addView(title, tlp);
        if (!TextUtils.isEmpty(p.desc)) {
            TextView desc = KkUi.text(this, p.desc, 11.8f, KkUi.TEXT_SUB, false);
            desc.setLineSpacing(dp(1.5f), 1.05f);
            LinearLayout.LayoutParams dlp = KkUi.lpMatchWrap();
            dlp.topMargin = dp(3);
            card.addView(desc, dlp);
        }
        String tags = p.tagsText();
        if (!tags.isEmpty()) {
            TextView tvTags = KkUi.text(this, "标签 · " + tags, 10.8f, KkUi.TEXT_DIM, false);
            tvTags.setSingleLine(true);
            tvTags.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tglp = KkUi.lpMatchWrap();
            tglp.topMargin = dp(4);
            card.addView(tvTags, tglp);
        }

        LinearLayout preview = KkUi.softPanel(this, 0xFFF7F9FC, 9);
        preview.setPadding(dp(9), dp(7), dp(9), dp(7));
        TextView pv = KkUi.text(this, p.prompt, 11.8f, KkUi.TEXT_SUB, false);
        pv.setLineSpacing(dp(1.5f), 1.06f);
        pv.setMaxLines(2);
        pv.setEllipsize(TextUtils.TruncateAt.END);
        preview.addView(pv, KkUi.lpMatchWrap());
        LinearLayout.LayoutParams plp = KkUi.lpMatchWrap();
        plp.topMargin = dp(7);
        card.addView(preview, plp);

        LinearLayout btnRow = KkUi.row(this);
        TextView viewBtn = KkUi.tonalButton(this, "查看全文");
        viewBtn.setOnClickListener(v -> showArmorDetailDialog(p));
        btnRow.addView(viewBtn, new LinearLayout.LayoutParams(0, dp(34), 1f));
        TextView fillBtn = KkUi.primaryButton(this, "填入对话");
        fillBtn.setOnClickListener(v -> fillArmorPrompt(p));
        LinearLayout.LayoutParams fblp = new LinearLayout.LayoutParams(0, dp(34), 1f);
        fblp.leftMargin = dp(6);
        btnRow.addView(fillBtn, fblp);
        LinearLayout.LayoutParams brlp = KkUi.lpMatchWrap();
        brlp.topMargin = dp(8);
        card.addView(btnRow, brlp);

        if (!p.builtin) {
            LinearLayout editRow = KkUi.row(this);
            TextView editBtn = KkUi.outlineButton(this, "编辑");
            editBtn.setOnClickListener(v -> showArmorEditorDialog(p));
            editRow.addView(editBtn, new LinearLayout.LayoutParams(0, dp(33), 1f));
            TextView delBtn = KkUi.dangerButton(this, "删除");
            delBtn.setOnClickListener(v -> confirmDeleteArmor(p));
            LinearLayout.LayoutParams dblp = new LinearLayout.LayoutParams(0, dp(33), 1f);
            dblp.leftMargin = dp(6);
            editRow.addView(delBtn, dblp);
            LinearLayout.LayoutParams erlp = KkUi.lpMatchWrap();
            erlp.topMargin = dp(6);
            card.addView(editRow, erlp);
        }
        return card;
    }

    private void showArmorDetailDialog(final ArmorWorkshop.Prompt p) {
        StringBuilder msg = new StringBuilder();
        if (!TextUtils.isEmpty(p.desc)) msg.append(p.desc).append("\n");
        String tags = p.tagsText();
        if (!tags.isEmpty()) msg.append("标签：").append(tags).append("\n");
        msg.append(p.builtin ? "来源：电脑端内置提示词" : "来源：本机自定义提示词").append("\n\n");
        msg.append(p.prompt);
        KkDialog.show(this, p.title + " · " + p.cat, msg.toString(),
                "填入当前对话", () -> fillArmorPrompt(p),
                "复制提示词", () -> copyPlainText("破甲提示词", p.prompt),
                "关闭", null);
    }

    private void fillArmorPrompt(final ArmorWorkshop.Prompt p) {
        if (p == null) return;
        final String text = p.prompt == null ? "" : p.prompt.trim();
        if (text.isEmpty()) {
            toast("这条提示词内容为空");
            return;
        }
        if (webView == null || !webCreated || !webActive) {
            KkDialog.show(this, "尚未进入对话界面",
                    "请先启动或连接 KK Go，进入对话页后再把破甲提示词填入输入框。也可以先复制提示词，到对话页手动粘贴。",
                    "复制提示词", () -> copyPlainText("破甲提示词", text),
                    "知道了", null, null, null);
            return;
        }
        pendingArmorText = text;
        if (subPageHost != null && subPageHost.getVisibility() == View.VISIBLE) {
            closeSubPage();
        }
        selectTab(TAB_CHAT);
        final String js = buildArmorInjectJs(text);
        ui.postDelayed(() -> {
            if (webView == null) {
                onArmorInjectResult(false);
                return;
            }
            try {
                webView.evaluateJavascript(js, null);
            } catch (Exception e) {
                onArmorInjectResult(false);
            }
        }, 320);
    }

    private static String buildArmorInjectJs(String text) {
        return "(function(){\n" +
                "  var text=" + JSONObject.quote(text) + ";\n" +
                "  var tries=0, done=false;\n" +
                "  function finish(ok){ if(done) return; done=true; try{ if(window.KKGoNative && window.KKGoNative.armorResult) window.KKGoNative.armorResult(ok?'1':'0'); }catch(e){} }\n" +
                "  function visible(el){ try{ return !!(el.offsetWidth||el.offsetHeight||el.getClientRects().length); }catch(e){ return false; } }\n" +
                "  function pick(){\n" +
                "    var list=document.querySelectorAll('div[contenteditable=\"true\"], textarea');\n" +
                "    var best=null;\n" +
                "    for(var i=0;i<list.length;i++){\n" +
                "      var el=list[i]; if(!visible(el)) continue;\n" +
                "      var tag=el.tagName||''; var ph=el.getAttribute('placeholder')||el.getAttribute('data-placeholder')||'';\n" +
                "      var cls=String(el.className||'');\n" +
                "      if(tag==='TEXTAREA' && (ph.indexOf('发消息')>=0 || ph.indexOf('创建任务')>=0 || ph.indexOf('Message')>=0 || cls.indexOf('uV2eYG_input')>=0)) return el;\n" +
                "      if(!best) best=el;\n" +
                "    }\n" +
                "    return best;\n" +
                "  }\n" +
                "  function apply(el){\n" +
                "    try{\n" +
                "      if(el.tagName==='TEXTAREA'){\n" +
                "        el.focus();\n" +
                "        var d=Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value');\n" +
                "        if(d && d.set) d.set.call(el,text); else el.value=text;\n" +
                "        el.dispatchEvent(new Event('input',{bubbles:true}));\n" +
                "        return (el.value||'').length>0;\n" +
                "      }\n" +
                "      el.focus();\n" +
                "      var before=el.textContent ? el.textContent.length : 0;\n" +
                "      try{\n" +
                "        var range=document.createRange(); range.selectNodeContents(el);\n" +
                "        var sel=window.getSelection(); sel.removeAllRanges(); sel.addRange(range);\n" +
                "        document.execCommand('insertText', false, text);\n" +
                "        if(el.textContent && (el.textContent.length>before || el.textContent.indexOf(text.slice(0,6))>=0)) return true;\n" +
                "      }catch(e){}\n" +
                "      try{\n" +
                "        el.innerText=text;\n" +
                "        el.dispatchEvent(new InputEvent('input',{bubbles:true,inputType:'insertText',data:text}));\n" +
                "        return true;\n" +
                "      }catch(e2){}\n" +
                "    }catch(e){}\n" +
                "    return false;\n" +
                "  }\n" +
                "  function attempt(){\n" +
                "    tries++;\n" +
                "    var el=pick();\n" +
                "    if(el && apply(el)){ finish(true); return; }\n" +
                "    if(tries<60) setTimeout(attempt,150); else finish(false);\n" +
                "  }\n" +
                "  setTimeout(attempt,120);\n" +
                "})();";
    }

    private void onArmorInjectResult(final boolean ok) {
        final String text = pendingArmorText;
        pendingArmorText = null;
        if (ok) {
            toast("已填入当前对话输入框，检查后按发送即可");
        } else if (!TextUtils.isEmpty(text)) {
            copyPlainText("破甲提示词", text);
            toast("未找到对话输入框，提示词已复制到剪贴板，请到对话页粘贴");
        }
    }

    private void confirmDeleteArmor(final ArmorWorkshop.Prompt p) {
        if (p == null || p.builtin) return;
        KkDialog.show(this, "删除自定义提示词？",
                "将删除「" + p.title + "」及其收藏状态；内置提示词不受影响，删除后不可恢复。",
                "删除", () -> {
                    if (ArmorWorkshop.deleteCustom(this, p.id)) {
                        toast("已删除：" + p.title);
                        renderArmorCategories();
                        renderArmorList();
                    } else {
                        toast("删除失败：未找到这条提示词");
                    }
                },
                "取消", null, null, null);
    }

    private void showArmorImportDialog() {
        KkDialog.showText(this, "导入破甲提示词",
                "粘贴从手机端或电脑端导出的 JSON 文本；导入的自定义提示词会作为新条目加入，不会覆盖现有内容。",
                "", "{\"prompts\":[{\"title\":\"...\",\"prompt\":\"...\"}],\"favorites\":[]}",
                "导入", this::importArmorJson);
    }

    private void importArmorJson(String raw) {
        try {
            ArmorWorkshop.ImportResult res = ArmorWorkshop.importJson(this, raw);
            if (res.imported == 0 && res.favorites == 0 && res.skipped > 0) {
                KkDialog.show(this, "没有可导入的提示词",
                        "JSON 中缺少有效的 title/prompt 字段（已跳过 " + res.skipped + " 条）。",
                        "知道了", null, null, null, null, null);
            } else {
                StringBuilder sb = new StringBuilder();
                sb.append("已导入 ").append(res.imported).append(" 条自定义提示词");
                if (res.skipped > 0) sb.append("，跳过 ").append(res.skipped).append(" 条无效条目");
                if (res.favorites > 0) sb.append("，合并 ").append(res.favorites).append(" 条收藏");
                sb.append("。");
                toast(sb.toString());
            }
            renderArmorCategories();
            renderArmorList();
        } catch (Exception e) {
            KkDialog.show(this, "导入失败", "无法解析这段 JSON：" + ShizukuManager.shortMsg(e),
                    "知道了", null, null, null, null, null);
        }
    }

    private void exportArmorJson() {
        final String json = ArmorWorkshop.exportJson(this);
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date());
        String fileName = "kkgo-armor-" + stamp + ".json";
        try {
            saveBytes(fileName, "application/json", json.getBytes("UTF-8"));
        } catch (Exception ignored) {
        }
        int custom = ArmorWorkshop.loadCustom(this).size();
        KkDialog.show(this, "导出破甲提示词",
                "已尝试保存到 下载/KKGo/" + fileName + "（包含 " + custom + " 条自定义提示词与收藏列表）。\n\n"
                        + "完整 JSON 如下，可点「复制 JSON」发到电脑端或聊天备份：\n\n" + json,
                "复制 JSON", () -> copyPlainText("破甲提示词 JSON", json),
                "关闭", null, null, null);
    }

    private void showArmorEditorDialog(final ArmorWorkshop.Prompt existing) {
        try {
            final Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
            FrameLayout root = new FrameLayout(this);
            root.setPadding(dp(14), dp(16), dp(14), dp(16));
            LinearLayout card = KkUi.plainCard(this);
            card.setBackground(KkUi.round(this, KkUi.SURFACE, 16, KkUi.STROKE, 1));
            card.setPadding(dp(16), dp(10), dp(16), dp(14));
            card.setElevation(dp(10));

            View handle = new View(this);
            handle.setBackground(KkUi.round(this, 0xFFDDE3ED, 2));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(32), dp(4));
            hlp.gravity = Gravity.CENTER_HORIZONTAL;
            hlp.bottomMargin = dp(8);
            card.addView(handle, hlp);

            TextView title = KkUi.text(this, existing == null ? "新建提示词" : "编辑提示词", 16.5f, KkUi.TEXT, true);
            card.addView(title);

            ScrollView sv = new ScrollView(this);
            sv.setVerticalScrollBarEnabled(false);
            LinearLayout form = KkUi.column(this);
            sv.addView(form, new ScrollView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            final EditText fTitle = armorEditorField("标题（必填）", existing == null ? "" : existing.title, false, 1);
            final EditText fCat = armorEditorField("分类（如自定义、人格覆盖、规则重写、编码特化）",
                    existing == null ? "自定义" : existing.cat, false, 1);
            final EditText fTags = armorEditorField("标签，用逗号分隔（最多 8 个）",
                    existing == null ? "" : existing.tagsText(), false, 1);
            final EditText fDesc = armorEditorField("一句话简介（可选）", existing == null ? "" : existing.desc, false, 1);
            final EditText fPrompt = armorEditorField("提示词正文（必填）", existing == null ? "" : existing.prompt, true, 7);
            addArmorFormField(form, "标题", fTitle, 0);
            addArmorFormField(form, "分类", fCat, 10);
            addArmorFormField(form, "标签", fTags, 10);
            addArmorFormField(form, "简介", fDesc, 10);
            addArmorFormField(form, "提示词正文", fPrompt, 10);
            int bodyH = Math.min(dp(400), (int) (getResources().getDisplayMetrics().heightPixels * 0.48f));
            LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(dp(180), bodyH));
            svlp.topMargin = dp(8);
            card.addView(sv, svlp);

            LinearLayout btnRow = KkUi.row(this);
            TextView cancel = KkUi.softButton(this, "取消");
            cancel.setOnClickListener(v -> dialog.dismiss());
            btnRow.addView(cancel, new LinearLayout.LayoutParams(0, dp(40), 1f));
            TextView save = KkUi.primaryButton(this, "保存");
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            slp.leftMargin = dp(8);
            btnRow.addView(save, slp);
            LinearLayout.LayoutParams brlp = KkUi.lpMatchWrap();
            brlp.topMargin = dp(10);
            card.addView(btnRow, brlp);

            save.setOnClickListener(v -> {
                String t = fTitle.getText().toString().trim();
                String pr = fPrompt.getText().toString().trim();
                if (t.isEmpty()) {
                    toast("请填写提示词标题");
                    return;
                }
                if (pr.isEmpty()) {
                    toast("请填写提示词正文");
                    return;
                }
                String cat = fCat.getText().toString().trim();
                if (cat.isEmpty() || ArmorWorkshop.CAT_ALL.equals(cat) || ArmorWorkshop.CAT_FAV.equals(cat)) {
                    cat = ArmorWorkshop.CAT_CUSTOM;
                }
                List<String> tags = ArmorWorkshop.splitTags(fTags.getText().toString());
                String desc = fDesc.getText().toString().trim();
                if (existing == null) {
                    ArmorWorkshop.addCustom(this, cat, t, tags, desc, pr);
                    toast("已新建自定义提示词");
                } else {
                    boolean ok = ArmorWorkshop.updateCustom(this, existing.id, cat, t, tags, desc, pr);
                    toast(ok ? "已保存修改" : "保存失败：未找到这条提示词");
                }
                dialog.dismiss();
                renderArmorCategories();
                renderArmorList();
            });

            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.gravity = Gravity.CENTER;
            root.addView(card, clp);
            dialog.setContentView(root);
            Window w = dialog.getWindow();
            if (w != null) {
                w.setBackgroundDrawableResource(android.R.color.transparent);
                w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                w.setDimAmount(0.42f);
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            }
            dialog.setCanceledOnTouchOutside(true);
            dialog.show();
        } catch (Exception e) {
            toast("无法打开编辑器：" + ShizukuManager.shortMsg(e));
        }
    }

    private EditText armorEditorField(String hint, String value, boolean multiline, int minLines) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(0xFFA7B0BF);
        et.setTextColor(KkUi.TEXT);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        et.setText(value == null ? "" : value);
        if (multiline) {
            et.setSingleLine(false);
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            et.setMinLines(minLines);
            et.setMaxLines(10);
            et.setGravity(Gravity.TOP | Gravity.START);
            et.setVerticalScrollBarEnabled(true);
        } else {
            et.setSingleLine(true);
            et.setInputType(InputType.TYPE_CLASS_TEXT);
        }
        et.setBackground(KkUi.round(this, 0xFFF6F8FB, 12, 0xFFE3E9F1, 1));
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        return et;
    }

    private void addArmorFormField(LinearLayout form, String label, EditText field, int topDp) {
        TextView l = KkUi.text(this, label, 12, KkUi.TEXT_SUB, true);
        LinearLayout.LayoutParams llp = KkUi.lpMatchWrap();
        if (topDp > 0) llp.topMargin = dp(topDp);
        form.addView(l, llp);
        LinearLayout.LayoutParams flp = KkUi.lpMatchWrap();
        flp.topMargin = dp(5);
        form.addView(field, flp);
    }

    // ---------------------------------------------------------------------
    // Shizuku 高级权限控制台
    // ---------------------------------------------------------------------

    private void openShizukuPage() {
        LinearLayout col = pageColumn();

        LinearLayout hero = KkUi.softPanel(this, KkUi.ACCENT_TINT, 12);
        hero.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout hrow = KkUi.row(this);
        FrameLayout hb = KkUi.iconBadge(this, KkIconView.BOLT, KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP, 30, 10);
        LinearLayout.LayoutParams hblp = new LinearLayout.LayoutParams(dp(30), dp(30));
        hblp.rightMargin = dp(9);
        hrow.addView(hb, hblp);
        hrow.addView(KkUi.text(this, "Shizuku 高级权限", 14.5f, KkUi.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        shizukuStatePill = KkUi.pill(this, "检测中", KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP);
        hrow.addView(shizukuStatePill);
        hero.addView(hrow, KkUi.lpMatchWrap());
        shizukuHeroDesc = KkUi.text(this, "", 11.6f, KkUi.TEXT_SUB, false);
        shizukuHeroDesc.setLineSpacing(dp(1.5f), 1.06f);
        LinearLayout.LayoutParams hdlp = KkUi.lpMatchWrap();
        hdlp.topMargin = dp(6);
        hero.addView(shizukuHeroDesc, hdlp);

        LinearLayout authRow = KkUi.row(this);
        shizukuAuthBtn = KkUi.primaryButton(this, "检测中…");
        shizukuAuthBtn.setOnClickListener(v -> handleShizukuPrimaryAction());
        authRow.addView(shizukuAuthBtn, new LinearLayout.LayoutParams(0, dp(38), 1f));
        TextView refreshBtn = KkUi.tonalButton(this, "刷新");
        refreshBtn.setOnClickListener(v -> refreshShizukuUi());
        LinearLayout.LayoutParams rflp = new LinearLayout.LayoutParams(dp(62), dp(38));
        rflp.leftMargin = dp(7);
        authRow.addView(refreshBtn, rflp);
        LinearLayout.LayoutParams arlp = KkUi.lpMatchWrap();
        arlp.topMargin = dp(9);
        hero.addView(authRow, arlp);
        col.addView(hero, KkUi.lpMatchWrap());

        // 能力边界说明
        LinearLayout scope = KkUi.card(this);
        scope.addView(KkUi.text(this, "使用前请了解", 14, KkUi.TEXT, true));
        addShizukuScopeRow(scope, KkIconView.CHECK, KkUi.OK_SOFT, KkUi.OK,
                "可以做什么", "在手机宿主以 ADB shell（uid 2000）身份查看系统、电池、网络、应用、存储等信息，执行你主动输入的命令。");
        addShizukuScopeRow(scope, KkIconView.WARN, KkUi.AMBER_SOFT, KkUi.AMBER,
                "权限边界", "Shizuku 提供的是 shell 权限而不是 root 权限，不能绕过 Android 权限模型；高风险命令会二次确认。");
        addShizukuScopeRow(scope, KkIconView.SHIELD, KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP,
                "隐私与安全", "命令只在本机通过 Shizuku 执行，不经过 KK Go 云端，也不会在后台自动运行；单条最长 30 秒。");
        LinearLayout.LayoutParams sclp = KkUi.lpMatchWrap();
        sclp.topMargin = dp(10);
        col.addView(scope, sclp);

        // 快捷命令 2 列 × 4 行
        addSectionLabel(col, "快捷命令", 14);
        final String[][] quick = new String[][]{
                {"系统信息", "getprop ro.product.manufacturer; getprop ro.product.model; echo \"Android $(getprop ro.build.version.release) (SDK $(getprop ro.build.version.sdk))\"; uname -a; id", String.valueOf(KkIconView.INFO)},
                {"电池与内存", "dumpsys battery | grep -E 'level:|status:|temperature:|health:'; echo; (free -m 2>/dev/null || head -n 5 /proc/meminfo)", String.valueOf(KkIconView.BATTERY)},
                {"网络地址", "ip -br addr 2>/dev/null || ifconfig 2>/dev/null; echo; (ip route 2>/dev/null | head -n 6)", String.valueOf(KkIconView.LAN)},
                {"前台界面", "(dumpsys activity activities 2>/dev/null | grep -E 'mResumedActivity|topResumedActivity' | head -n 3); (dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp' | head -n 3)", String.valueOf(KkIconView.DEVICE)},
                {"存储占用", "df -h /data /storage/emulated/0 2>/dev/null", String.valueOf(KkIconView.STORAGE)},
                {"已装应用", "echo \"全部应用: $(pm list packages 2>/dev/null | wc -l)\"; echo \"第三方应用: $(pm list packages -3 2>/dev/null | wc -l)\"; pm list packages -3 2>/dev/null | head -n 12", String.valueOf(KkIconView.PAPERCLIP)},
                {"温度与进程", "for z in /sys/class/thermal/thermal_zone*/temp; do echo \"$z $(cat \"$z\" 2>/dev/null)\"; done | head -n 8; echo; ps -A 2>/dev/null | grep -i shizuku | head -n 4", String.valueOf(KkIconView.CPU)},
                {"下载与相册", "ls -lah /sdcard/Download 2>/dev/null | head -n 12; echo; ls -lah /sdcard/DCIM/Camera 2>/dev/null | head -n 7", String.valueOf(KkIconView.FOLDER)}
        };
        for (int r = 0; r < 4; r++) {
            LinearLayout qrow = KkUi.row(this);
            for (int c = 0; c < 2; c++) {
                final String[] item = quick[r * 2 + c];
                LinearLayout btn = KkUi.iconTextButton(this, Integer.parseInt(item[2]), item[0],
                        KkUi.TEXT_SUB, KkUi.SURFACE, KkUi.STROKE, 10, 36);
                btn.setOnClickListener(v -> {
                    if (shizukuInput != null) shizukuInput.setText(item[1]);
                    runShizukuCommand(item[1]);
                });
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(36), 1f);
                if (c == 1) blp.leftMargin = dp(7);
                qrow.addView(btn, blp);
            }
            LinearLayout.LayoutParams qlp = KkUi.lpMatchWrap();
            if (r > 0) qlp.topMargin = dp(6);
            col.addView(qrow, qlp);
        }

        // 输出
        LinearLayout outHead = KkUi.row(this);
        LinearLayout.LayoutParams ohlp = KkUi.lpMatchWrap();
        ohlp.topMargin = dp(14);
        ohlp.bottomMargin = dp(6);
        TextView outLabel = KkUi.sectionLabel(this, "命令输出");
        outLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        outHead.addView(outLabel);
        shizukuOutputMeta = KkUi.text(this, "尚未执行", 11.2f, KkUi.TEXT_DIM, false);
        outHead.addView(shizukuOutputMeta);
        col.addView(outHead, ohlp);

        LinearLayout outBox = KkUi.softPanel(this, 0xFFF6F8FB, 10);
        outBox.setBackground(KkUi.round(this, 0xFFF6F8FB, 10, KkUi.STROKE, 1));
        shizukuOutput = KkUi.text(this,
                shizukuBuffer.length() == 0 ? "尚未执行命令。选择上方快捷命令，或在底部输入命令后点「运行」。" : shizukuBuffer.toString(),
                11.2f, 0xFF2B3648, false);
        shizukuOutput.setTypeface(Typeface.MONOSPACE);
        shizukuOutput.setLineSpacing(dp(1.5f), 1.05f);
        shizukuOutput.setTextIsSelectable(true);
        shizukuOutput.setPadding(dp(10), dp(10), dp(10), dp(10));
        shizukuOutput.setMinHeight(dp(96));
        outBox.addView(shizukuOutput, KkUi.lpMatchWrap());
        col.addView(outBox, KkUi.lpMatchWrap());

        LinearLayout outBtns = KkUi.row(this);
        TextView copyOut = KkUi.tonalButton(this, "复制输出");
        copyOut.setOnClickListener(v -> copyPlainText("Shizuku 命令输出", shizukuBuffer.toString()));
        outBtns.addView(copyOut, new LinearLayout.LayoutParams(0, dp(36), 1f));
        TextView clearOut = KkUi.softButton(this, "清空输出");
        clearOut.setOnClickListener(v -> {
            shizukuBuffer.setLength(0);
            if (shizukuOutput != null) shizukuOutput.setText("（输出已清空）");
            if (shizukuOutputMeta != null) {
                shizukuOutputMeta.setText("尚未执行");
                shizukuOutputMeta.setTextColor(KkUi.TEXT_DIM);
            }
        });
        LinearLayout.LayoutParams colp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        colp.leftMargin = dp(7);
        outBtns.addView(clearOut, colp);
        LinearLayout.LayoutParams oblp = KkUi.lpMatchWrap();
        oblp.topMargin = dp(7);
        col.addView(outBtns, oblp);

        // 底部固定输入栏
        LinearLayout bottom = KkUi.column(this);
        View bline = new View(this);
        bline.setBackgroundColor(0xFFEEF1F6);
        bottom.addView(bline, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))));
        LinearLayout inputRow = KkUi.row(this);
        inputRow.setPadding(dp(10), dp(7), dp(10), dp(7));
        shizukuInput = new EditText(this);
        shizukuInput.setHint("输入命令（ADB shell 身份）");
        shizukuInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        shizukuInput.setTextColor(KkUi.TEXT);
        shizukuInput.setHintTextColor(KkUi.TEXT_DIM);
        shizukuInput.setSingleLine(true);
        shizukuInput.setBackground(KkUi.round(this, 0xFFF6F8FB, 10, KkUi.STROKE, 1));
        shizukuInput.setPadding(dp(11), dp(8), dp(11), dp(8));
        shizukuInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        shizukuInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER
                    && event.getAction() == android.view.KeyEvent.ACTION_DOWN)) {
                if (shizukuInput != null) runShizukuCommand(shizukuInput.getText().toString());
                return true;
            }
            return false;
        });
        inputRow.addView(shizukuInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        shizukuRunBtn = KkUi.primaryButton(this, "运行");
        shizukuRunBtn.setOnClickListener(v -> {
            if (shizukuInput != null) runShizukuCommand(shizukuInput.getText().toString());
        });
        LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(dp(68), dp(38));
        rblp.leftMargin = dp(7);
        inputRow.addView(shizukuRunBtn, rblp);
        bottom.addView(inputRow, KkUi.lpMatchWrap());

        openSubPage("shizuku", "Shizuku 高级权限", col, bottom);
        refreshShizukuUi();
        updateShizukuRunUi();
        if (subPageScroll != null) subPageScroll.scrollTo(0, 0);
    }

    private void addShizukuScopeRow(LinearLayout parent, int icon, int iconBg, int iconFg, String title, String desc) {
        LinearLayout row = KkUi.row(this);
        LinearLayout.LayoutParams rlp = KkUi.lpMatchWrap();
        rlp.topMargin = dp(7);
        FrameLayout badge = KkUi.iconBadge(this, icon, iconBg, iconFg, 28, 9);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(28), dp(28));
        blp.rightMargin = dp(9);
        blp.topMargin = dp(1);
        row.addView(badge, blp);
        LinearLayout texts = KkUi.column(this);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(KkUi.text(this, title, 12.5f, KkUi.TEXT, true));
        TextView d = KkUi.text(this, desc, 11.5f, KkUi.TEXT_SUB, false);
        d.setLineSpacing(dp(1.5f), 1.05f);
        LinearLayout.LayoutParams dlp = KkUi.lpMatchWrap();
        dlp.topMargin = dp(2);
        texts.addView(d, dlp);
        row.addView(texts);
        parent.addView(row, rlp);
    }

    private void handleShizukuPrimaryAction() {
        ShizukuManager mgr = ShizukuManager.get(this);
        ShizukuManager.State st = mgr.getState();
        if (st == ShizukuManager.State.READY) {
            toast("Shizuku 已就绪，可直接在下方运行命令");
            return;
        }
        if (st == ShizukuManager.State.PERMISSION_DENIED) {
            toast("请在 Shizuku 授权弹窗中允许 KK Go");
            mgr.requestPermission();
            return;
        }
        mgr.openShizukuOrDownload(this);
    }

    private void refreshShizukuUi() {
        final ShizukuManager.State st = ShizukuManager.get(this).getState();
        if (settingsShizukuSub != null) {
            settingsShizukuSub.setText("Shizuku " + ShizukuManager.stateLabel(st) + " · 点击进入控制台与授权引导");
            settingsShizukuSub.setTextColor(st == ShizukuManager.State.READY ? KkUi.OK
                    : (st == ShizukuManager.State.PERMISSION_DENIED ? KkUi.AMBER : KkUi.TEXT_DIM));
        }
        if (shizukuStatePill == null) return;
        String label = ShizukuManager.stateLabel(st);
        int fill, fg;
        if (st == ShizukuManager.State.READY) {
            fill = KkUi.OK_SOFT;
            fg = KkUi.OK;
        } else if (st == ShizukuManager.State.PERMISSION_DENIED) {
            fill = KkUi.AMBER_SOFT;
            fg = KkUi.AMBER;
        } else if (st == ShizukuManager.State.NOT_RUNNING) {
            fill = KkUi.ACCENT_SOFT;
            fg = KkUi.ACCENT_DEEP;
        } else {
            fill = KkUi.WARN_SOFT;
            fg = KkUi.WARN;
        }
        shizukuStatePill.setText(label);
        shizukuStatePill.setTextColor(fg);
        shizukuStatePill.setBackground(KkUi.round(this, fill, 99));
        if (shizukuHeroDesc != null) shizukuHeroDesc.setText(ShizukuManager.stateDescription(st));
        if (shizukuAuthBtn != null) {
            if (st == ShizukuManager.State.READY) {
                shizukuAuthBtn.setText("Shizuku 已就绪");
                shizukuAuthBtn.setTextColor(KkUi.OK);
                shizukuAuthBtn.setBackground(KkUi.ripple(KkUi.round(this, KkUi.OK_SOFT, 12), 0x14000000));
            } else {
                if (st == ShizukuManager.State.PERMISSION_DENIED) {
                    shizukuAuthBtn.setText("允许 KK Go 使用 Shizuku");
                } else if (st == ShizukuManager.State.NOT_RUNNING) {
                    shizukuAuthBtn.setText("打开 Shizuku 启动服务");
                } else {
                    shizukuAuthBtn.setText("安装 Shizuku");
                }
                shizukuAuthBtn.setTextColor(KkUi.WHITE);
                shizukuAuthBtn.setBackground(KkUi.ripple(KkUi.round(this, KkUi.ACCENT, 12), 0x33FFFFFF));
            }
        }
        updateShizukuRunUi();
    }

    private void updateShizukuRunUi() {
        if (shizukuRunBtn != null) {
            shizukuRunBtn.setText(shizukuExecuting ? "运行中" : "运行");
            shizukuRunBtn.setEnabled(!shizukuExecuting);
            shizukuRunBtn.setAlpha(shizukuExecuting ? 0.55f : 1f);
        }
        if (shizukuInput != null) shizukuInput.setEnabled(!shizukuExecuting);
    }

    private static boolean isDangerousShellCommand(String cmd) {
        String c = cmd == null ? "" : cmd.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
        if (c.matches(".*(^|[;&|\\n`]|\\$\\()\\s*(\\.{0,2}/)?(system/bin/)?rm(\\s|$).*")) return true;
        if (c.matches(".*\\brm\\s+(-[a-z]*[rf][a-z]*|/).*")) return true;
        String[] pats = new String[]{
                "rm -rf", "rm -fr", "rm -r", "rm -f", "rm /", "pm uninstall", "pm disable", "pm clear",
                "pm force-stop", "reboot", "shutdown", "wipe", "factory", "format", "mkfs",
                "dd if=", "chmod -r", "chown -r", "killall", "kill -9", "kill -", "svc ", "settings put",
                "setprop ", "am force-stop", "input keyevent 26", "mount -o", "mv /", "cp /", " > ", ">>", " | ", "$(", "`", "\n", ";"
        };
        for (String p : pats) {
            if (c.contains(p)) return true;
        }
        return false;
    }

    /** 仅对无管道/重定向/子命令的明确只读查询免二次确认；其余所有命令一律先确认。 */
    private static boolean isReadOnlyShellCommand(String cmd) {
        if (cmd == null) return false;
        String raw = cmd.trim();
        if (raw.isEmpty()) return false;
        if (raw.matches(".*[;&|`$<>\\n\\r\\\\].*")) return false;
        String c = raw.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        String[] allow = new String[]{
                "getprop", "dumpsys", "df", "free", "uptime", "date", "id", "whoami", "uname",
                "pm list", "pm path", "cmd package list", "ip addr", "ip route", "ifconfig",
                "ls", "ps", "top -b -n 1", "wm size", "wm density", "du", "stat", "which",
                "cat /proc/", "cat /sys/", "cat /system/build.prop", "echo ", "pm list packages"
        };
        for (String a : allow) {
            if (a.endsWith("/") || a.endsWith(" ")) {
                if (c.startsWith(a) && c.length() > a.length()) return true;
            } else if (c.equals(a) || c.startsWith(a + " ")) {
                return true;
            }
        }
        return false;
    }

    private void runShizukuCommand(String raw) {
        final String cmd = raw == null ? "" : raw.trim();
        if (cmd.isEmpty()) {
            toast("请输入要执行的命令");
            return;
        }
        if (shizukuExecuting) {
            toast("上一条命令还在运行，请稍候…");
            return;
        }
        final ShizukuManager mgr = ShizukuManager.get(this);
        final ShizukuManager.State st = mgr.getState();
        if (st != ShizukuManager.State.READY) {
            refreshShizukuUi();
            KkDialog.show(this, "Shizuku 尚未就绪", ShizukuManager.stateDescription(st),
                    st == ShizukuManager.State.PERMISSION_DENIED ? "申请授权" : "去处理",
                    this::handleShizukuPrimaryAction,
                    "取消", null, null, null);
            return;
        }
        if (!isReadOnlyShellCommand(cmd)) {
            final boolean dangerous = isDangerousShellCommand(cmd);
            KkDialog.show(this, dangerous ? "确认执行高风险命令？" : "确认以 ADB shell 执行？",
                    (dangerous
                            ? "该命令可能修改、删除系统或应用数据，且会以 ADB shell 身份在手机宿主运行：\n\n"
                            : "该命令不属于只读查询，会以 ADB shell 身份在手机宿主运行（可能修改系统或应用数据）：\n\n")
                            + cmd + "\n\n确认你了解后果并自行承担风险。",
                    "继续执行", () -> startShizukuCommand(mgr, cmd),
                    "取消", null, null, null);
            return;
        }
        startShizukuCommand(mgr, cmd);
    }

    private void startShizukuCommand(final ShizukuManager mgr, final String cmd) {
        if (shizukuExecuting) return;
        shizukuExecuting = true;
        updateShizukuRunUi();
        appendShizuku("\n$ " + cmd + "\n");
        new Thread(() -> {
            ShizukuManager.Result res = null;
            String err = null;
            try {
                res = mgr.runCommand(cmd, 30000);
            } catch (Throwable t) {
                err = ShizukuManager.shortMsg(t);
            }
            final ShizukuManager.Result fres = res;
            final String ferr = err;
            runOnUiThread(() -> {
                shizukuExecuting = false;
                updateShizukuRunUi();
                if (!isSubPageOpen("shizuku")) return;
                if (fres == null) {
                    appendShizuku("[执行失败] " + ferr + "\n");
                    if (shizukuOutputMeta != null) {
                        shizukuOutputMeta.setText("执行失败");
                        shizukuOutputMeta.setTextColor(KkUi.WARN);
                    }
                    return;
                }
                appendShizuku(fres.output);
                if (!fres.output.endsWith("\n")) appendShizuku("\n");
                String status;
                if (!fres.exitCodeKnown) {
                    status = fres.timedOut ? "超时已终止（30 秒，已清理子进程）" : "命令已结束（退出码不可用）";
                } else {
                    status = fres.timedOut ? "超时已终止（30 秒，已清理子进程）" : ("退出码 " + fres.exitCode);
                }
                appendShizuku("[" + status + " · " + fres.elapsedMs + " ms]\n");
                if (shizukuOutputMeta != null) {
                    shizukuOutputMeta.setText(status + " · " + String.format(Locale.US, "%.2f s", fres.elapsedMs / 1000f));
                    shizukuOutputMeta.setTextColor(fres.isSuccess() ? KkUi.OK : (fres.timedOut ? KkUi.AMBER : KkUi.WARN));
                }
                refreshShizukuUi();
            });
        }, "kkgo-shizuku-cmd").start();
    }

    private void appendShizuku(String s) {
        if (s == null) return;
        shizukuBuffer.append(s);
        if (shizukuBuffer.length() > 96 * 1024) {
            shizukuBuffer.delete(0, shizukuBuffer.length() - 96 * 1024);
        }
        if (shizukuOutput != null) shizukuOutput.setText(shizukuBuffer.toString());
        if (subPageScroll != null) {
            subPageScroll.post(() -> {
                try {
                    if (isSubPageOpen("shizuku")) subPageScroll.fullScroll(View.FOCUS_DOWN);
                } catch (Exception ignored) {
                }
            });
        }
    }

    // ---------------------------------------------------------------------
    // 启动诊断记录
    // ---------------------------------------------------------------------

    private String readTextFileLimited(File f, int maxBytes) {
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while (bos.size() < maxBytes && (n = in.read(buf, 0, Math.min(buf.length, maxBytes - bos.size()))) > 0) {
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private List<File> listDiagnosticFiles() {
        List<File> out = new ArrayList<>();
        try {
            File[] files = LocalEngine.get(this).getDiagDir().listFiles((d, name) ->
                    name != null && name.startsWith("startup-") && name.endsWith(".txt"));
            if (files != null) {
                for (File f : files) if (f.isFile()) out.add(f);
            }
        } catch (Exception ignored) {
        }
        Collections.sort(out, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        return out;
    }

    private static String diagReason(String content) {
        if (content == null) return "启动异常记录";
        for (String line : content.split("\n")) {
            if (line.startsWith("reason=")) {
                String r = line.substring("reason=".length()).trim();
                if (!r.isEmpty()) return r;
            }
        }
        return "启动异常记录";
    }

    private void openDiagnosticsPage() {
        LinearLayout col = pageColumn();
        final List<File> files = listDiagnosticFiles();

        LinearLayout hero = KkUi.softPanel(this, KkUi.ACCENT_TINT, 12);
        hero.setPadding(dp(12), dp(10), dp(12), dp(10));
        hero.addView(KkUi.text(this, "启动诊断记录", 15, KkUi.TEXT, true));
        TextView heroSub = KkUi.text(this,
                "引擎启动失败、超时或意外退出时自动记录最近日志（token 等敏感信息已脱敏），最多保留 5 份。发给开发者可快速定位原因。",
                11.6f, KkUi.TEXT_SUB, false);
        heroSub.setLineSpacing(dp(1.5f), 1.06f);
        LinearLayout.LayoutParams hslp = KkUi.lpMatchWrap();
        hslp.topMargin = dp(4);
        hero.addView(heroSub, hslp);
        col.addView(hero, KkUi.lpMatchWrap());

        addSectionLabel(col, files.isEmpty() ? "诊断记录" : "最近记录（" + files.size() + "）", 14);
        if (files.isEmpty()) {
            LinearLayout empty = KkUi.softPanel(this, KkUi.SURFACE, 12);
            empty.setBackground(KkUi.round(this, KkUi.SURFACE, 12, KkUi.STROKE, 1));
            empty.setPadding(dp(12), dp(14), dp(12), dp(14));
            empty.addView(KkUi.text(this, "暂无诊断记录", 13.5f, KkUi.TEXT_SUB, true));
            TextView es = KkUi.text(this, "这说明最近没有启动失败或异常退出。若引擎出现问题，可先复现一次再回到这里查看。",
                    11.8f, KkUi.TEXT_DIM, false);
            es.setLineSpacing(dp(1.5f), 1.06f);
            LinearLayout.LayoutParams eslp = KkUi.lpMatchWrap();
            eslp.topMargin = dp(4);
            empty.addView(es, eslp);
            col.addView(empty, KkUi.lpMatchWrap());
        } else {
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
            for (int i = 0; i < files.size(); i++) {
                final File f = files.get(i);
                final String content = readTextFileLimited(f, 32 * 1024);
                LinearLayout card = KkUi.column(this);
                card.setBackground(KkUi.ripple(KkUi.round(this, KkUi.SURFACE, 12, KkUi.STROKE, 1), 0x0F000000));
                card.setPadding(dp(11), dp(9), dp(11), dp(9));
                card.setClickable(true);
                card.setFocusable(true);
                LinearLayout top = KkUi.row(this);
                TextView title = KkUi.text(this, fmt.format(new Date(f.lastModified())), 12.8f, KkUi.TEXT, true);
                title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                top.addView(title);
                TextView pill = KkUi.pill(this, files.size() > 0 && i == 0 ? "最近" : "诊断", KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP);
                top.addView(pill);
                card.addView(top, KkUi.lpMatchWrap());
                TextView reason = KkUi.text(this, diagReason(content), 12.5f, KkUi.WARN, true);
                reason.setSingleLine(true);
                reason.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams rlp = KkUi.lpMatchWrap();
                rlp.topMargin = dp(4);
                card.addView(reason, rlp);
                String preview = content.replace("\r", "").trim();
                if (preview.length() > 360) preview = preview.substring(0, 360) + "\n…（点击查看完整记录）";
                TextView body = KkUi.text(this, preview, 10.5f, 0xFF3A475E, false);
                body.setTypeface(Typeface.MONOSPACE);
                body.setLineSpacing(dp(1.5f), 1.05f);
                LinearLayout.LayoutParams blp = KkUi.lpMatchWrap();
                blp.topMargin = dp(5);
                card.addView(body, blp);
                card.setOnClickListener(v -> KkDialog.showLog(MainActivity.this,
                        "启动诊断 · " + fmt.format(new Date(f.lastModified())),
                        "启动诊断记录 · 点击「复制全部」可发给开发者", content));
                LinearLayout.LayoutParams clp = KkUi.lpMatchWrap();
                if (i > 0) clp.topMargin = dp(6);
                col.addView(card, clp);
            }
        }

        LinearLayout btns = KkUi.row(this);
        LinearLayout.LayoutParams blp = KkUi.lpMatchWrap();
        blp.topMargin = dp(12);
        col.addView(btns, blp);
        TextView copyAll = KkUi.tonalButton(this, "复制全部记录");
        copyAll.setOnClickListener(v -> {
            List<File> now = listDiagnosticFiles();
            if (now.isEmpty()) {
                toast("暂无诊断记录可复制");
                return;
            }
            StringBuilder sb = new StringBuilder();
            sb.append("KK Go 手机版启动诊断记录（共 ").append(now.size()).append(" 份）\n");
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
            for (File f : now) {
                sb.append("\n==================== ").append(fmt.format(new Date(f.lastModified())))
                        .append(" ====================\n");
                sb.append(readTextFileLimited(f, 32 * 1024)).append("\n");
            }
            copyPlainText("KK Go 启动诊断记录", sb.toString());
        });
        btns.addView(copyAll, new LinearLayout.LayoutParams(0, dp(38), 1f));

        TextView clearAll = KkUi.outlineButton(this, "清空记录");
        clearAll.setOnClickListener(v -> {
            final List<File> now = listDiagnosticFiles();
            if (now.isEmpty()) {
                toast("暂无诊断记录");
                return;
            }
            KkDialog.show(this, "清空诊断记录？", "将删除现有的 " + now.size() + " 份启动诊断记录，不影响引擎与工作区数据。",
                    "清空", () -> {
                        int n = 0;
                        for (File f : now) {
                            if (f.delete()) n++;
                        }
                        toast("已清空 " + n + " 份诊断记录");
                        if (isSubPageOpen("diagnostics")) openDiagnosticsPage();
                    },
                    "取消", null, null, null);
        });
        LinearLayout.LayoutParams calp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        calp.leftMargin = dp(8);
        btns.addView(clearAll, calp);

        LinearLayout.LayoutParams footLp = KkUi.lpMatchWrap();
        footLp.topMargin = dp(10);
        TextView foot = KkUi.text(this, "诊断记录位置：" + LocalEngine.get(this).getDiagDir().getAbsolutePath() + "（应用私有目录，其他应用不可读取）",
                11, KkUi.TEXT_DIM, false);
        foot.setLineSpacing(dp(2), 1.05f);
        col.addView(foot, footLp);

        openSubPage("diagnostics", "启动诊断记录", col, null);
    }

    // ---------------------------------------------------------------------
    // Web screen
    // ---------------------------------------------------------------------

    private void showSetup(boolean focusUrl) {
        webActive = false;
        currentTab = TAB_CHAT;
        if (webContainer != null) webContainer.setVisibility(View.GONE);
        if (webView != null) {
            try {
                webView.onPause();
            } catch (Exception ignored) {
            }
        }
        applyTabVisibility();
        refreshEngineUi();
        if (focusUrl && urlInput != null) {
            urlInput.requestFocus();
        }
    }

    private void openWeb(String url) {
        if (TextUtils.isEmpty(url)) return;
        String scheme = "";
        try {
            Uri u = Uri.parse(url);
            scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
        } catch (Exception ignored) {
        }
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            toast("只支持打开 http/https 地址");
            return;
        }
        currentUrl = url;
        webPageUrl = url;
        if (!webCreated) {
            buildWebScreen();
        }
        webActive = true;
        currentTab = TAB_CHAT;
        applyTabVisibility();
        pageFailed = false;
        errorOverlay.setVisibility(View.GONE);
        updateHostLabel(url);
        if (webView.getUrl() != null && webView.getUrl().equals(url)) {
            webView.reload();
        } else {
            webView.loadUrl(url);
        }
        try {
            webView.onResume();
        } catch (Exception ignored) {
        }
    }

    private FrameLayout barIconButton(int iconType, String desc, Runnable onClick) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(KkUi.ripple(KkUi.round(this, 0x00000000, 99), 0x183482FF));
        box.setClickable(true);
        box.setFocusable(true);
        box.setContentDescription(desc);
        KkIconView icon = new KkIconView(this, iconType, KkUi.TEXT_SUB);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(18), dp(18));
        ilp.gravity = Gravity.CENTER;
        box.addView(icon, ilp);
        box.setOnClickListener(v -> onClick.run());
        return box;
    }

    private void buildWebScreen() {
        webCreated = true;
        webContainer = new FrameLayout(this);
        webContainer.setBackgroundColor(BG);
        tabHost.addView(webContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(BG);
        webContainer.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 顶部紧凑工具条：只保留状态点、页面标签和 3 个操作，不再展示地址文字占空间
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(KkUi.SURFACE);
        bar.setPadding(dp(8), 0, dp(2), 0);
        col.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)));

        statusDot = new View(this);
        statusDot.setBackground(KkUi.round(this, OK, 99));
        bar.addView(statusDot, new LinearLayout.LayoutParams(dp(6), dp(6)));

        hostText = KkUi.text(this, "KK Go", 11.5f, KkUi.TEXT_SUB, true);
        hostText.setSingleLine(true);
        hostText.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        hostText.setGravity(Gravity.CENTER_VERTICAL);
        hostText.setPadding(dp(2), dp(6), dp(2), dp(6));
        hostText.setOnClickListener(v -> showWebStatusDialog());
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        hlp.leftMargin = dp(4);
        hlp.rightMargin = dp(2);
        bar.addView(hostText, hlp);

        updateBadgeBtn = KkUi.pill(this, "", KkUi.ACCENT, KkUi.WHITE);
        updateBadgeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        updateBadgeBtn.setPadding(dp(8), dp(3), dp(8), dp(3));
        updateBadgeBtn.setVisibility(View.GONE);
        updateBadgeBtn.setOnClickListener(v -> showUpdateDialog());
        LinearLayout.LayoutParams ubLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ubLp.rightMargin = dp(2);
        bar.addView(updateBadgeBtn, ubLp);

        FrameLayout reload = barIconButton(KkIconView.REFRESH, "刷新", () -> {
            pageFailed = false;
            errorOverlay.setVisibility(View.GONE);
            if (webView.getUrl() == null) webView.loadUrl(currentUrl);
            else webView.reload();
        });
        bar.addView(reload, new LinearLayout.LayoutParams(dp(28), dp(28)));

        FrameLayout attach = barIconButton(KkIconView.PAPERCLIP, "选择手机文件", () ->
                webView.evaluateJavascript(
                        "(function(){try{return !!(window.KKGoMobile && window.KKGoMobile.attach());}catch(e){return false;}})()",
                        value -> {
                            if (!"true".equals(value)) {
                                toast("页面上还没找到附件入口，等加载完成后可点输入框左侧回形针");
                            }
                        }));
        bar.addView(attach, new LinearLayout.LayoutParams(dp(28), dp(28)));

        FrameLayout settings = barIconButton(KkIconView.MORE, "更多", this::showWebMenu);
        bar.addView(settings, new LinearLayout.LayoutParams(dp(28), dp(28)));

        View barLine = new View(this);
        barLine.setBackgroundColor(0xFFEEF1F6);
        col.addView(barLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))));

        // 细进度条
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgressTintList(android.content.res.ColorStateList.valueOf(KkUi.ACCENT));
        progressBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x00000000));
        progressBar.setVisibility(View.GONE);
        col.addView(progressBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        // WebView
        webView = createWebView();
        col.addView(webView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 错误覆盖层（浅色卡片式）
        LinearLayout overlay = new LinearLayout(this);
        errorOverlay = overlay;
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setGravity(Gravity.CENTER);
        overlay.setBackgroundColor(KkUi.BG);
        overlay.setPadding(dp(20), dp(20), dp(20), dp(20));
        overlay.setVisibility(View.GONE);
        overlay.setClickable(true);

        FrameLayout errBadge = KkUi.iconBadge(this, KkIconView.WARN, KkUi.WARN_SOFT, KkUi.WARN, 44, 13);
        overlay.addView(errBadge, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView errTitle = KkUi.text(this, "无法连接到 KK Go", 17, KkUi.TEXT, true);
        errTitle.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams etl = KkUi.lpMatchWrap();
        etl.topMargin = dp(10);
        overlay.addView(errTitle, etl);

        errorText = KkUi.text(this, "", 12, KkUi.TEXT_SUB, false);
        errorText.setGravity(Gravity.CENTER_HORIZONTAL);
        errorText.setLineSpacing(dp(2), 1.06f);
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etLp.topMargin = dp(7);
        overlay.addView(errorText, etLp);

        TextView retry = KkUi.primaryButton(this, "重新加载");
        retry.setOnClickListener(v -> {
            pageFailed = false;
            errorOverlay.setVisibility(View.GONE);
            boolean local = isLoopbackUrl(currentUrl);
            if (local && !LocalEngine.get(this).isRunning()) {
                startLocalMode(true);
            } else {
                webView.loadUrl(currentUrl);
            }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(160), dp(40));
        rlp.topMargin = dp(14);
        overlay.addView(retry, rlp);

        TextView backSetup = KkUi.softButton(this, MODE_LOCAL.equals(runMode) ? "返回本机引擎启动页" : "修改地址 / 设置");
        backSetup.setOnClickListener(v -> {
            if (urlInput != null) urlInput.setText(currentUrl);
            showSetup(false);
            if (MODE_REMOTE.equals(runMode)) selectTab(TAB_CHAT);
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(160), dp(38));
        blp.topMargin = dp(8);
        overlay.addView(backSetup, blp);

        webContainer.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showWebMenu() {
        KkDialog.show(this, "更多操作", null,
                "分享当前界面", this::shareCurrentScreen,
                "刷新网页", () -> {
                    if (webView == null) return;
                    pageFailed = false;
                    if (errorOverlay != null) errorOverlay.setVisibility(View.GONE);
                    if (webView.getUrl() == null) webView.loadUrl(currentUrl);
                    else webView.reload();
                },
                "浏览器打开", this::openCurrentInBrowser);
    }

    /** 顶栏标签点击后的连接状态弹窗：地址收敛到这里，需要时再复制或刷新。 */
    private void showWebStatusDialog() {
        LocalEngine eng = LocalEngine.get(this);
        String url = currentUrl == null ? "" : currentUrl;
        String safe = LocalEngine.redactSecrets(url);
        boolean local = isLoopbackUrl(url);
        String state = local
                ? (eng.isRunning() ? "本机引擎运行中" : "本机引擎未运行")
                : "远程连接";
        String msg = "状态：" + state
                + "\n地址：" + (TextUtils.isEmpty(safe) ? "（尚未连接）" : safe)
                + "\n内核：" + eng.getDshVersion() + " · Node.js " + eng.getNodeVersion()
                + "\n\n提示：完整地址包含访问 token，重启引擎后会变化；需要时点下方「复制地址」再粘贴到电脑或另一台设备。";
        KkDialog.show(this, "连接状态", msg,
                "复制地址", () -> {
                    if (TextUtils.isEmpty(url)) toast("当前没有可复制的地址");
                    else copyPlainText("KK Go 地址", url);
                },
                "刷新页面", () -> {
                    if (webView == null) return;
                    pageFailed = false;
                    if (errorOverlay != null) errorOverlay.setVisibility(View.GONE);
                    if (webView.getUrl() == null) webView.loadUrl(currentUrl);
                    else webView.reload();
                },
                "引擎中心", () -> {
                    showSetup(false);
                    selectTab(TAB_ENGINE);
                });
    }

    private void openCurrentInBrowser() {
        if (TextUtils.isEmpty(currentUrl)) {
            toast("当前没有可打开的地址");
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)));
        } catch (Exception e) {
            toast("无法打开系统浏览器");
        }
    }

    /** 截取当前 WebView 可见界面，保存到 下载/KKGo 并调起系统分享面板（借鉴 dsh-Go 分享卡思路）。 */
    private void shareCurrentScreen() {
        if (!webActive || webView == null || webView.getWidth() <= 0 || webView.getHeight() <= 0) {
            toast("当前没有可分享的对话界面");
            return;
        }
        final int w = webView.getWidth();
        final int h = webView.getHeight();
        final Bitmap bmp;
        try {
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        } catch (Throwable t) {
            toast("截取界面失败：内存不足");
            return;
        }
        // 优先用系统 PixelCopy 抓取窗口中的 WebView 区域（对硬件加速 WebView 更可靠），失败再退回 View.draw
        try {
            int[] loc = new int[2];
            webView.getLocationInWindow(loc);
            Rect src = new Rect(loc[0], loc[1], loc[0] + w, loc[1] + h);
            PixelCopy.request(getWindow(), src, bmp, result -> {
                if (result == PixelCopy.SUCCESS) saveAndShareScreenshot(bmp);
                else shareScreenshotByDraw();
            }, new Handler(Looper.getMainLooper()));
        } catch (Throwable t) {
            shareScreenshotByDraw();
        }
    }

    private void shareScreenshotByDraw() {
        if (webView == null || webView.getWidth() <= 0 || webView.getHeight() <= 0) {
            toast("当前没有可分享的对话界面");
            return;
        }
        try {
            Bitmap bmp = Bitmap.createBitmap(webView.getWidth(), webView.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            canvas.drawColor(Color.WHITE);
            webView.draw(canvas);
            saveAndShareScreenshot(bmp);
        } catch (Throwable t) {
            toast("截取界面失败：" + shortErr(new Exception(String.valueOf(t.getMessage()))));
        }
    }

    private void saveAndShareScreenshot(final Bitmap bmp) {
        if (isFinishing() || isDestroyed()) return;
        final String name = "kkgo-screen-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".png";
        new Thread(() -> {
            String err = null;
            Uri uri = null;
            ContentResolver cr = getContentResolver();
            try {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/KKGo");
                values.put(MediaStore.Images.Media.IS_PENDING, 1);
                uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new IOException("无法写入系统下载目录");
                try (OutputStream os = cr.openOutputStream(uri)) {
                    if (os == null) throw new IOException("无法打开输出流");
                    if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, os)) throw new IOException("PNG 编码失败");
                }
                values.clear();
                values.put(MediaStore.Images.Media.IS_PENDING, 0);
                cr.update(uri, values, null, null);
            } catch (Exception e) {
                err = AppUpdateManager.shortErr(e);
                if (uri != null) {
                    try {
                        cr.delete(uri, null, null);
                    } catch (Exception ignored) {
                    }
                    uri = null;
                }
            }
            final Uri furi = uri;
            final String ferr = err;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (ferr != null || furi == null) {
                    toast("保存截图失败：" + (ferr == null ? "未知错误" : ferr));
                    return;
                }
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("image/png");
                send.putExtra(Intent.EXTRA_STREAM, furi);
                send.putExtra(Intent.EXTRA_SUBJECT, "KK Go 对话界面");
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    startActivity(Intent.createChooser(send, "分享 KK Go 界面"));
                } catch (Exception e) {
                    toast("截图已保存到 下载/KKGo/" + name + "，但无法打开分享面板");
                }
            });
        }, "kkgo-screen-share").start();
    }


    private WebView createWebView() {
        WebView wv = new WebView(this);
        wv.setBackgroundColor(BG);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setTextZoom(webTextZoom);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setSupportMultipleWindows(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        String ua = s.getUserAgentString();
        if (ua != null && !ua.contains("KKGoMobile")) {
            s.setUserAgentString(ua + " KKGoMobile/" + APP_VERSION);
        }

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(wv, false);

        wv.addJavascriptInterface(new Bridge(), "KKGoNative");

        wv.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                webPageUrl = url == null ? "" : url;
                webActive = !TextUtils.isEmpty(webPageUrl);
                if (progressBar != null) {
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(5);
                }
            }

            @Override
            public void onPageCommitVisible(WebView view, String url) {
                // 页面首个可见帧之前就套用浅色主题，避免先闪一下 DSH 默认配色再变浅
                applyPageTheme(view);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (progressBar != null) {
                    progressBar.setProgress(100);
                    progressBar.setVisibility(View.GONE);
                }
                CookieManager.getInstance().flush();
                webPageUrl = url == null ? "" : url;
                boolean trusted = isTrustedWebUrl(webPageUrl);
                if (trusted) {
                    applyPageTheme(view);
                    view.evaluateJavascript(loadInjectJs(), null);
                }
                if (!pageFailed) {
                    statusDot.setBackground(KkUi.round(MainActivity.this, OK, 99));
                    hostText.setTextColor(KkUi.TEXT_SUB);
                }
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
                if (request != null && request.isForMainFrame() && errorResponse != null) {
                    int code = errorResponse.getStatusCode();
                    if (code == 401 || code == 403) {
                        pageFailed = true;
                        showLoadError("访问被拒绝（HTTP " + code + "）：访问 token 可能已过期（重启电脑端 / DSH 后 token 会变化）。\n请重新复制或扫描最新连接地址，再点下方「修改地址 / 设置」。");
                    } else if (code >= 400) {
                        pageFailed = true;
                        showLoadError(code >= 500 ? "服务器异常 HTTP " + code : "页面返回 HTTP " + code + "，请检查连接地址是否正确");
                    }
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

    /** 读取打包进 APK 的 KK Go 浅色主题 CSS（与桌面端 kkgo-brand 同一套视觉变量）。 */
    private String loadThemeCss() {
        try (InputStream in = getAssets().open("kkgo-mobile-theme.css")) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    /** 应用图标转成 data URL，供网页端 KK Go 品牌（hero 图标 / 侧栏品牌）使用，无需额外网络请求。 */
    private String loadLogoDataUrl() {
        try {
            Bitmap src = BitmapFactory.decodeResource(getResources(), R.mipmap.ic_launcher);
            if (src == null) return "";
            Bitmap scaled = Bitmap.createScaledBitmap(src, 144, 144, true);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.PNG, 100, bos);
            return "data:image/png;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable t) {
            return "";
        }
    }

    /** 向 DSH 页面注入或移除 KK Go 浅色主题（仅影响网页样式，不改 DSH 数据）。 */
    private void applyPageTheme(WebView view) {
        if (view == null) return;
        if (themeCss == null) themeCss = loadThemeCss();
        if (TextUtils.isEmpty(themeCss)) return;
        String js;
        if (webThemeEnabled) {
            if (logoDataUrl == null) logoDataUrl = loadLogoDataUrl();
            String fullCss = TextUtils.isEmpty(logoDataUrl)
                    ? themeCss
                    : ":root{--kkgo-logo:url('" + logoDataUrl + "');}\n" + themeCss;
            String lockJs = "(function(){try{"
                    + "window.__kkgoForceLight=true;"
                    + "try{if(!window.__kkgoMM&&window.matchMedia){var om=window.matchMedia.bind(window);"
                    + "window.matchMedia=function(q){var r=om(q);if(window.__kkgoForceLight&&String(q).indexOf('prefers-color-scheme')>=0&&String(q).indexOf('dark')>=0){"
                    + "try{Object.defineProperty(r,'matches',{get:function(){return false;},configurable:true});}catch(e){}}return r;};window.__kkgoMM=true;}}catch(e){}"
                    + "var lock=function(){"
                    + "try{var de=document.documentElement;if(de.style.colorScheme!=='light')de.style.colorScheme='light';"
                    + "if(de.getAttribute('data-ds-theme-source')!=='light')de.setAttribute('data-ds-theme-source','light');}catch(e){}"
                    + "try{var b=document.body;if(b){if(b.hasAttribute('data-ds-dark-theme'))b.removeAttribute('data-ds-dark-theme');"
                    + "if(b.getAttribute('data-kkgo-mobile')!=='1')b.setAttribute('data-kkgo-mobile','1');"
                    + "if(b.style.colorScheme&&b.style.colorScheme!=='light')b.style.colorScheme='light';"
                    + "}}catch(e){}"
                    + "};"
                    + "try{if(window.__kkgoThemeObs){window.__kkgoThemeObs.disconnect();window.__kkgoThemeObs=null;}"
                    + "var obs=new MutationObserver(function(){lock();});"
                    + "obs.observe(document.documentElement,{attributes:true,attributeFilter:['style','data-ds-theme-source','class']});"
                    + "if(document.body)obs.observe(document.body,{attributes:true,attributeFilter:['data-ds-dark-theme','style']});"
                    + "window.__kkgoThemeObs=obs;"
                    + "if(window.__kkgoThemeTimer)clearInterval(window.__kkgoThemeTimer);"
                    + "window.__kkgoThemeTimer=setInterval(lock,1500);}catch(e){}"
                    + "lock();"
                    + "}catch(e){}})();";
            js = "(function(){try{var old=document.getElementById('kkgo-hyperos-theme');"
                    + "var s=old||document.createElement('style');s.id='kkgo-hyperos-theme';s.setAttribute('data-kkgo','mobile');"
                    + "s.textContent=" + JSONObject.quote(fullCss) + ";"
                    + "if(!old)(document.head||document.documentElement).appendChild(s);"
                    + "}catch(e){}})();\n" + lockJs;
        } else {
            js = "(function(){try{window.__kkgoForceLight=false;"
                    + "if(window.__kkgoThemeObs){window.__kkgoThemeObs.disconnect();window.__kkgoThemeObs=null;}"
                    + "if(window.__kkgoThemeTimer){clearInterval(window.__kkgoThemeTimer);window.__kkgoThemeTimer=null;}"
                    + "var old=document.getElementById('kkgo-hyperos-theme');if(old) old.remove();"
                    + "document.documentElement.style.colorScheme='';"
                    + "try{document.documentElement.removeAttribute('data-ds-theme-source');}catch(e2){}"
                    + "try{if(document.body)document.body.removeAttribute('data-kkgo-mobile');}catch(e2){}"
                    + "}catch(e){}})();";
        }
        view.evaluateJavascript(js, null);
    }

    private void showLoadError(String reason) {
        if (errorOverlay == null) return;
        statusDot.setBackground(KkUi.round(this, WARN, 99));
        hostText.setTextColor(KkUi.WARN);
        boolean local = isLoopbackUrl(currentUrl);
        if (local) {
            errorText.setText(reason + "\n\n本机引擎排查：\n· 首次启动需要解压约 2 GB 运行时，请保持前台并确认存储充足\n"
                    + "· 切到底部「引擎」→「查看引擎日志」，可看到 proot / DSH 的完整输出\n"
                    + "· 在引擎页点「启动本机引擎」可重新拉起本机引擎\n\n当前地址：" + currentUrl);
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
                // 本机地址不在顶栏常驻展示，点击标签可查看并复制地址，给对话区让出空间
                hostText.setText("KK Go");
                hostText.setContentDescription("KK Go 本机对话，点击查看连接状态");
            } else {
                hostText.setText((host == null ? "KK Go" : host) + (port > 0 ? ":" + port : ""));
                hostText.setContentDescription("已连接 " + hostText.getText() + "，点击查看连接状态");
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
                updateTopBtn.setText("检查更新");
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
                updateTopBtn.setTextColor(KkUi.WHITE);
                updateTopBtn.setBackground(KkUi.ripple(KkUi.round(this, KkUi.ACCENT, 99), 0x33FFFFFF));
            }
            if (updateBadgeBtn != null) {
                updateBadgeBtn.setText("新版本 v" + info.mobileVersion);
                updateBadgeBtn.setVisibility(View.VISIBLE);
            }
            if (updateStatus != null) {
                updateStatus.setTextColor(KkUi.ACCENT_DEEP);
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
                updateTopBtn.setText("检查更新");
                updateTopBtn.setTextColor(KkUi.ACCENT_DEEP);
                updateTopBtn.setBackground(KkUi.round(this, KkUi.ACCENT_SOFT, 99));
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
        String msg = "当前版本：v" + APP_VERSION + "\nGitHub 最新手机版：v" + info.mobileVersion
                + "\n检查通道：" + info.source + "\n\n你已经在使用最新版本，无需更新。";
        KkDialog.show(this, "已是最新版本", msg,
                "知道了", null,
                null, null,
                "打开发布页", () -> openReleasePage());
    }

    private void showUpdateErrorDialog(String err) {
        String msg = "无法连接 GitHub 更新服务：\n" + err + "\n\n请检查网络后重试；也可以打开发布页用浏览器手动下载安装。";
        KkDialog.show(this, "检查更新失败", msg,
                "重试", () -> checkForUpdates(true),
                "关闭", null,
                "打开发布页", () -> openReleasePage());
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
        KkDialog.show(this, "发现新版本 v" + info.mobileVersion, sb.toString(),
                "立即更新", () -> startUpdateFlow(),
                "稍后再说", null,
                "打开发布页", () -> openReleasePage());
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
                    updateStatus.setTextColor(KkUi.TEXT_SUB);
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
                    updateStatus.setTextColor(KkUi.TEXT_SUB);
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
            updateStatus.setTextColor(KkUi.TEXT_SUB);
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
                expectSha = !TextUtils.isEmpty(knownSha256) ? knownSha256.trim() : AppUpdateManager.fetchExpectedSha(shaUrl);
                // fail-closed：自更新必须拿到 64 位 SHA-256 并校验通过，缺少/格式错误一律中止，绝不跳过校验安装
                if (TextUtils.isEmpty(expectSha)) {
                    throw new IOException("未获取到安装包 SHA-256 校验值，为安全起见已中止更新");
                }
                if (!isValidSha256(expectSha)) {
                    throw new IOException("安装包 SHA-256 校验值格式无效");
                }
                actualSha = AppUpdateManager.sha256(apk);
                if (!expectSha.equalsIgnoreCase(actualSha)) {
                    throw new IOException("SHA-256 校验失败（安装包可能损坏）");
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
                    updateStatus.setText("安装包 SHA-256 校验通过，正在打开系统安装器，按提示完成覆盖安装即可（数据不丢失）。\nSHA-256: " + verifiedSha);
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
                LocalEngine eng0 = LocalEngine.get(this);
                if (MODE_LOCAL.equals(runMode) && eng0.isRunning() && !eng0.isStarting()) {
                    toast("已获得全部文件访问权限，正在重启本机引擎以挂载完整手机存储…");
                    ui.postDelayed(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (currentTab == TAB_CHAT) showSetup(true);
                        restartEngineNow();
                    }, 260);
                } else {
                    toast("已获得所有文件访问权限，下次启动本机引擎即可读取完整手机存储");
                }
            }
        }
        if (requestCode == REQ_PICK_FOLDER) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri treeUri = data.getData();
                String guest = resolveTreeUriToGuestPath(treeUri);
                if (guest == null) {
                    toast("暂不支持这个位置：请在系统选择器里选择「内部存储」或 SD 卡里的普通文件夹（不支持网盘/第三方提供方）");
                    return;
                }
                try {
                    getContentResolver().takePersistableUriPermission(treeUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                } catch (Exception ignored) {
                }
                deliverNativeFolderPick(guest);
            }
            return;
        }
        if (requestCode == REQ_QR_IMAGE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                decodeQrImageAsync(data.getData());
            }
            return;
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
        if (requestCode == REQ_CAMERA) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            boolean shouldScan = pendingQrScan;
            pendingQrScan = false;
            if (granted) {
                if (shouldScan) openQrScanNow();
            } else {
                if (!shouldScan) return;
                boolean canAskAgain = true;
                try {
                    canAskAgain = shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
                } catch (Throwable ignored) {
                }
                if (canAskAgain) {
                    toast("没有相机权限，无法扫码；仍可粘贴地址或手动填写");
                } else {
                    KkDialog.show(this, "相机权限未开启",
                            "你已拒绝过相机权限，无法直接打开扫码。可以到系统设置里重新允许「相机」，也可以直接从相册里选一张二维码截图来识别。",
                            "去设置授权", () -> {
                                try {
                                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:" + getPackageName()));
                                    startActivity(i);
                                } catch (Exception e) {
                                    toast("无法打开应用设置，请手动到系统设置里授权相机");
                                }
                            },
                            "从相册选二维码", this::openQrImagePicker,
                            "取消", null);
                }
            }
            return;
        }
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
        activityResumed = false;
        if (webView != null) {
            try {
                webView.onPause();
            } catch (Exception ignored) {
            }
            CookieManager.getInstance().flush();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityResumed = true;
        if (webView != null && currentTab == TAB_CHAT && webActive
                && webContainer != null && webContainer.getVisibility() == View.VISIBLE) {
            try {
                webView.onResume();
            } catch (Exception ignored) {
            }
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
        // 从 Shizuku 授权页/安装页返回时强制刷新一次，避免状态停留在“未授权”
        refreshShizukuUi();
        // 从后台/系统设置返回后刷新本机引擎状态（例如刚授权完文件访问或引擎已在后台启动完成）
        try {
            LocalEngine eng = LocalEngine.get(this);
            if (MODE_LOCAL.equals(runMode) && eng.isStarting()) {
                // 从后台切回：引擎服务仍在下载/解压/启动，同步最新阶段与进度，绝不重置为“未安装”
                localStarting = true;
                String live = eng.getCurrentPhaseText();
                if (!TextUtils.isEmpty(live)) enginePhaseText = live;
                engineIndeterminate = eng.getCurrentPhaseIndeterminate();
                enginePercent = eng.getCurrentPhasePercent();
            }
            if (MODE_LOCAL.equals(runMode) && webActive && webView != null && !eng.isRunning()
                    && !eng.isStarting() && !localStarting) {
                // 引擎确实已停止且不在安装/启动中：回到启动页并展示原因
                if (currentTab == TAB_CHAT) showSetup(false);
            }
            if (MODE_LOCAL.equals(runMode) && eng.isRunning() && !webActive && currentTab == TAB_CHAT) {
                String ready = eng.getReadyUrl();
                if (!TextUtils.isEmpty(ready)) {
                    localStarting = false;
                    engineErrorText = "";
                    engineExitText = "";
                    openWeb(ready);
                }
            }
        } catch (Exception ignored) {
        }
        refreshEngineUi();
        refreshSettingsUi();
        refreshStorageInfoAsync(false);
        if (MODE_REMOTE.equals(runMode) && !webActive) scheduleClipboardHintRefresh();
        if (currentTab == TAB_FILES && filesList != null) loadFiles();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // Android 10+ 只有在窗口获得焦点后才能读取剪贴板；onResume 阶段读通常拿不到
        if (hasFocus && MODE_REMOTE.equals(runMode) && !webActive) scheduleClipboardHintRefresh();
    }

    private void scheduleClipboardHintRefresh() {
        if (clipHintPosted) return;
        clipHintPosted = true;
        ui.postDelayed(() -> {
            clipHintPosted = false;
            if (isFinishing() || isDestroyed()) return;
            if (MODE_REMOTE.equals(runMode) && !webActive) refreshClipboardHint();
        }, 350);
    }

    @Override
    public void onBackPressed() {
        if (subPageHost != null && subPageHost.getVisibility() == View.VISIBLE) {
            closeSubPage();
            return;
        }
        if (currentTab != TAB_CHAT) {
            selectTab(TAB_CHAT);
            return;
        }
        if (webActive && webView != null) {
            if (webView.canGoBack()) {
                webView.goBack();
                return;
            }
            showSetup(false);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        activityResumed = false;
        if (shizukuListener != null) {
            try {
                ShizukuManager.get(this).removeListener(shizukuListener);
            } catch (Exception ignored) {
            }
            shizukuListener = null;
        }
        if (engineTicker != null) {
            try {
                ui.removeCallbacks(engineTicker);
            } catch (Exception ignored) {
            }
        }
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
            if (!isBridgeTrustedCall()) return "{}";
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
            if (!isBridgeTrustedCall()) return;
            ui.post(() -> Toast.makeText(MainActivity.this, safe(msg), Toast.LENGTH_SHORT).show());
        }

        @JavascriptInterface
        public void copyText(String text) {
            if (!isBridgeTrustedCall()) return;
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
            if (!isBridgeTrustedCall()) return;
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
            if (!isBridgeTrustedCall()) return;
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
            if (!isBridgeTrustedCall()) return;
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
            if (!isBridgeTrustedCall()) return;
            ui.post(() -> MainActivity.this.openExternal(url));
        }

        @JavascriptInterface
        public void armorResult(String ok) {
            if (!isBridgeTrustedCall()) return;
            final boolean success = "1".equals(ok) || "true".equalsIgnoreCase(String.valueOf(ok));
            ui.post(() -> MainActivity.this.onArmorInjectResult(success));
        }

        @JavascriptInterface
        public void pickFolder() {
            if (!isBridgeTrustedCall()) return;
            ui.post(MainActivity.this::startNativeFolderPicker);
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
        String scheme = "";
        try {
            Uri uri = Uri.parse(url);
            scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        } catch (Exception ignored) {
        }
        if (!("http".equals(scheme) || "https".equals(scheme) || "mailto".equals(scheme) || "tel".equals(scheme))) {
            toast("已拦截不安全的外部链接协议");
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast("无法打开链接：" + url);
        }
    }

    private static final Pattern TOKEN_PARAM = Pattern.compile("([?&])token=([^&#]*)");

    private String normalizeUrl(String raw, String token) {
        String u = raw == null ? "" : raw.trim();
        if (u.isEmpty()) return u;
        String lower = u.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            u = "http://" + u;
        }
        if (!TextUtils.isEmpty(token)) {
            String tok = token.trim();
            if (!TextUtils.isEmpty(tok)) {
                try {
                    Matcher m = TOKEN_PARAM.matcher(u);
                    if (m.find()) {
                        if (TextUtils.isEmpty(m.group(2))) {
                            u = m.replaceFirst("$1token=" + Matcher.quoteReplacement(Uri.encode(tok)));
                        }
                    } else {
                        u += (u.contains("?") ? "&" : "?") + "token=" + Uri.encode(tok);
                    }
                } catch (Throwable ignored) {
                    u += (u.contains("?") ? "&" : "?") + "token=" + Uri.encode(tok);
                }
            }
        }
        return u;
    }

    private static boolean hasTokenParam(String url) {
        if (TextUtils.isEmpty(url)) return false;
        try {
            String t = Uri.parse(url).getQueryParameter("token");
            return !TextUtils.isEmpty(t);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isLoopbackUrl(String url) {
        if (TextUtils.isEmpty(url)) return false;
        try {
            Uri u = Uri.parse(url);
            String host = u.getHost();
            if (host == null) return false;
            host = host.trim().toLowerCase(Locale.ROOT);
            return host.equals("127.0.0.1") || host.equals("localhost") || host.equals("::1") || host.equals("[::1]");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private String cleanPastedUrl(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.isEmpty()) return t;
        // 常见分享文案里可能夹带中文说明，提取第一个 http(s) 链接（不区分大小写）
        String lower = t.toLowerCase(Locale.ROOT);
        int idx = lower.indexOf("http://");
        int httpsIdx = lower.indexOf("https://");
        if (idx < 0 || (httpsIdx >= 0 && httpsIdx < idx)) idx = httpsIdx;
        if (idx > 0) {
            String rest = t.substring(idx);
            int end = rest.length();
            for (int i = 0; i < rest.length(); i++) {
                char c = rest.charAt(i);
                if (Character.isWhitespace(c) || c == '，' || c == '。' || c == '；' || c == '、'
                        || c == '”' || c == '“' || c == '"' || c == '\'' || c == '）' || c == '）'
                        || c == '】' || c == '》' || c == '>' || c == '<') {
                    end = i;
                    break;
                }
            }
            t = rest.substring(0, end);
        }
        // 去掉复制时常见的尾部标点 / 右括号 / 中文句号
        while (t.length() > 0) {
            char c = t.charAt(t.length() - 1);
            if (c == ')' || c == ']' || c == '}' || c == ',' || c == ';' || c == '.' || c == '。' || c == '，' || c == '；' || c == '）' || c == '】' || c == '"' || c == '\'') {
                t = t.substring(0, t.length() - 1);
            } else {
                break;
            }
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

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        return KkUi.text(this, s, sp, color, bold);
    }

    private GradientDrawable makeRound(int fill, int radiusDp, int strokeColor, int strokeDp) {
        return KkUi.round(this, fill, radiusDp, strokeColor, strokeDp);
    }

    private GradientDrawable makeGradient(int[] colors, int angle, int radiusDp) {
        if (colors == null || colors.length == 0) return KkUi.round(this, KkUi.ACCENT, radiusDp);
        return KkUi.gradient(this, colors[0], colors.length > 1 ? colors[colors.length - 1] : colors[0], radiusDp);
    }

    private TextView chip(String label) {
        TextView tv = KkUi.pill(this, label, KkUi.ACCENT_SOFT, KkUi.ACCENT_DEEP);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setPadding(dp(10), dp(7), dp(10), dp(7));
        tv.setClickable(true);
        return tv;
    }

    private TextView primaryBtn(String label) {
        TextView tv = KkUi.primaryButton(this, label);
        tv.setElevation(dp(1));
        return tv;
    }

    private TextView secondaryBtn(String label) {
        return KkUi.outlineButton(this, label);
    }

    private TextView barBtn(String label) {
        TextView tv = text(label, 18, KkUi.TEXT_SUB, false);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(KkUi.ripple(KkUi.round(this, 0x00000000, 99), 0x183482FF));
        tv.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
        tv.setClickable(true);
        return tv;
    }
}