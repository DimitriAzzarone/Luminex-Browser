package com.dimitriazzarone.luminex;
import android.Manifest;

import android.app.Activity;
import android.app.DownloadManager;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.app.UiModeManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.autofill.AutofillManager;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.json.JSONObject;
import org.json.JSONTokener;

public class MainActivity extends Activity {
    private static final String HOME_URL = "https://www.google.com";
    private static final String CONTROL_SCHEME = "luminex";
    private static final String PREFS = "luminex_v2_preferences";
    private static final String PREF_THEME = "theme";
    private static final String PREF_TAB_LIMIT = "tab_limit";
    private static final String PREF_UI_SIZE = "ui_size";
    private static final String PREF_AD_BLOCK = "ad_block";
    private static final String PREF_AD_EXCEPTIONS = "ad_exceptions";
    private static final String PREF_LITE = "lite_mode";
    private static final String PREF_HISTORY = "history_enabled";
    private static final String PREF_SPLIT = "split_mode";
    private static final String PREF_TABS = "saved_tabs";
    private static final String PREF_JAVASCRIPT = "javascript_enabled";
    private static final String PREF_DESKTOP_MODE = "desktop_mode";
    private static final String THEME_AUTO = "auto";
    private static final String THEME_LIGHT = "light";
    private static final String THEME_DARK = "dark";
    private static final String UI_COMPACT = "compact";
    private static final String UI_NORMAL = "normal";
    private static final String UI_LARGE = "large";
    private static final int REQUEST_WRITE_DOWNLOAD_PERMISSION = 4107;

    // LUMINEX_REMOTE_CONTROL_V1
    private static final String CONTROL_SERVER_URL =
            "https://luminex-ai-control.dimitri-azzarone.workers.dev/device/next";
    private static final String CONTROL_RESULT_URL =
            "https://luminex-ai-control.dimitri-azzarone.workers.dev/device/result";
    private static final long CONTROL_POLL_INTERVAL_MS = 2500L;
    private static final String CONTROL_READ_SCRIPT =
            "(function(){"
                    + "var links=[],seen={};"
                    + "var as=document.querySelectorAll('a[href]');"
                    + "for(var i=0;i<as.length&&links.length<150;i++){"
                    + "var a=as[i],h=(a.href||'').replace(/\\/ref=[^?#]*/,'');"
                    + "var t=(a.innerText||a.getAttribute('aria-label')||'')"
                    + ".replace(/\\s+/g,' ').trim();"
                    + "if(!t||!/^https?:/.test(h)||seen[h])continue;"
                    + "seen[h]=1;links.push({t:t.substring(0,90),h:h});}"
                    + "return JSON.stringify({url:location.href,title:document.title,"
                    + "text:document.body?document.body.innerText.substring(0,40000):'',"
                    + "links:links});"
                    + "})()";

    private static final String[] CONSERVATIVE_AD_HOST_PARTS = {
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adnxs.com", "amazon-adsystem.com", "criteo.com",
        "taboola.com", "outbrain.com", "scorecardresearch.com"
    };

    private LinearLayout root;
    private LinearLayout toolbar;
    private LinearLayout tabsBar;
    private LinearLayout browserArea;
    private EditText address;
    private TextView blockedBadge;
    private TextView privateBadge;
    private final ArrayList<Tab> tabs = new ArrayList<>();
    private int activeTab = -1;
    private boolean splitMode;
    private boolean darkMode;
    private boolean liteMode;
    private boolean adBlockEnabled;
    private boolean historyEnabled;
    private boolean javaScriptEnabled;
    private boolean desktopMode;
    private boolean privateMode;
    private int tabLimit;
    private int sessionBlockedCount;
    private float uiScale = 1f;
    private PendingDownload pendingDownload;
    private WebView secondaryWebView;
    private android.webkit.ValueCallback<Uri[]> fileChooserCallback;
    private static final int REQUEST_FILE_CHOOSER = 4108;
    private SharedPreferences prefs;
    private HistoryDb historyDb;
    private final ArrayList<Tab> normalSessionTabs = new ArrayList<>();
    private int normalSessionActiveTab = -1;
    private final Handler controlHandler = new Handler(Looper.getMainLooper());
    private volatile boolean controlPolling;
    private volatile boolean controlRequestInFlight;
    private volatile boolean controlPageLoading;
    private final Runnable controlPollRunnable = new Runnable() {
        @Override public void run() {
            if (!controlPolling) return;
            if (controlRequestInFlight) {
                controlHandler.postDelayed(this, CONTROL_POLL_INTERVAL_MS);
                return;
            }
            controlRequestInFlight = true;
            new Thread(() -> {
                try {
                    pollNextControlCommand();
                } finally {
                    controlRequestInFlight = false;
                    if (controlPolling) {
                        controlHandler.postDelayed(controlPollRunnable, CONTROL_POLL_INTERVAL_MS);
                    }
                }
            }, "luminex-control-poll").start();
        }
    };

    private static class PendingDownload {
        final String url;
        final String userAgent;
        final String contentDisposition;
        final String mimeType;
        final long contentLength;
        final String referer;

        PendingDownload(String url, String userAgent, String contentDisposition,
                        String mimeType, long contentLength, String referer) {
            this.url = url;
            this.userAgent = userAgent;
            this.contentDisposition = contentDisposition;
            this.mimeType = mimeType;
            this.contentLength = contentLength;
            this.referer = referer;
        }
    }

    private static class Tab {
        String title = "Nuova scheda";
        String url = HOME_URL;
        WebView webView;
        TextView button;
        int blockedCount;
    }

    private static class HistoryItem {
        long id;
        String title;
        String url;
        long visitedAt;

        @Override public String toString() {
            String when = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                    .format(new Date(visitedAt));
            return title + "\n" + url + "\n" + when;
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        historyDb = new HistoryDb(this);
        tabLimit = clamp(prefs.getInt(PREF_TAB_LIMIT, 12), 2, 50);
        resolveUiScale();
        adBlockEnabled = prefs.getBoolean(PREF_AD_BLOCK, true);
        liteMode = prefs.getBoolean(PREF_LITE, false);
        historyEnabled = prefs.getBoolean(PREF_HISTORY, true);
        javaScriptEnabled = prefs.getBoolean(PREF_JAVASCRIPT, true);
        desktopMode = prefs.getBoolean(PREF_DESKTOP_MODE, false);
        splitMode = prefs.getBoolean(PREF_SPLIT, false);
        resolveTheme();

        CookieManager.getInstance().setAcceptCookie(true);
        buildUi();
        restoreTabs();
        handleControlIntent(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleControlIntent(intent);
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(du(8), du(8), du(8), du(8));
        setContentView(root);

        toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, du(isTablet() ? 66 : 58)));

        addToolbarButton("‹", "Indietro", v -> goBack());
        addToolbarButton("›", "Avanti", v -> goForward());

        address = new EditText(this);
        address.setSingleLine(true);
        address.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(isTablet() ? 18 : 16));
        address.setHint("Cerca o inserisci indirizzo");
        address.setPadding(du(18), 0, du(18), 0);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setOnEditorActionListener((v, action, event) -> {
            openAddress(address.getText().toString());
            return true;
        });
        LinearLayout.LayoutParams addressParams = new LinearLayout.LayoutParams(0, du(isTablet() ? 52 : 48), 1f);
        addressParams.setMargins(du(3), 0, du(3), 0);
        toolbar.addView(address, addressParams);

        addToolbarButton("↻", "Ricarica", v -> reload());
        if (isTablet()) {
            addToolbarButton("⌂", "Home", v -> loadCurrent(HOME_URL));
            addToolbarButton("+", "Nuova scheda", v -> newTab(HOME_URL));
            addToolbarButton("▦", "Griglia schede", v -> showTabGrid());
            addToolbarButton("▥", "Due pagine", v -> toggleSplit());
        }
        addToolbarButton("⋮", "Menu", this::showMenu);

        LinearLayout statusBar = new LinearLayout(this);
        statusBar.setOrientation(LinearLayout.HORIZONTAL);
        statusBar.setGravity(Gravity.CENTER_VERTICAL);

        blockedBadge = new TextView(this);
        blockedBadge.setGravity(Gravity.CENTER_VERTICAL);
        blockedBadge.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(12));
        blockedBadge.setPadding(du(8), 0, du(8), 0);
        statusBar.addView(blockedBadge, new LinearLayout.LayoutParams(0, du(26), 1f));

        privateBadge = new TextView(this);
        privateBadge.setText("Privata");
        privateBadge.setGravity(Gravity.CENTER);
        privateBadge.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(12));
        privateBadge.setPadding(du(10), 0, du(10), 0);
        privateBadge.setVisibility(privateMode ? View.VISIBLE : View.GONE);
        statusBar.addView(privateBadge, new LinearLayout.LayoutParams(-2, du(26)));
        root.addView(statusBar, new LinearLayout.LayoutParams(-1, du(26)));

        HorizontalScrollView tabsScroll = new HorizontalScrollView(this);
        tabsScroll.setHorizontalScrollBarEnabled(false);
        tabsBar = new LinearLayout(this);
        tabsBar.setOrientation(LinearLayout.HORIZONTAL);
        tabsScroll.addView(tabsBar, new HorizontalScrollView.LayoutParams(-2, du(48)));
        root.addView(tabsScroll, new LinearLayout.LayoutParams(-1, du(48)));

        browserArea = new LinearLayout(this);
        browserArea.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(browserArea, new LinearLayout.LayoutParams(-1, 0, 1));
        applyTheme();
    }

    private void addToolbarButton(String text, String description, View.OnClickListener action) {
        TextView button = new TextView(this);
        button.setText(text);
        button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(isTablet() ? 24 : 22));
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(description);
        button.setOnClickListener(action);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(du(isTablet() ? 54 : 46), du(isTablet() ? 52 : 48));
        params.setMargins(du(2), 0, du(2), 0);
        toolbar.addView(button, params);
    }

    private void newTab(String url) {
        if (tabs.size() >= tabLimit) {
            Toast.makeText(this, "Limite di " + tabLimit + " schede raggiunto", Toast.LENGTH_LONG).show();
            return;
        }
        Tab tab = new Tab();
        tab.webView = createWebView(tab);
        tabs.add(tab);
        addTabButton(tab);
        selectTab(tabs.size() - 1);
        tab.webView.loadUrl(url == null || url.trim().isEmpty() ? HOME_URL : url);
        saveTabs();
    }

    private WebView createWebView(Tab tab) {
        WebView webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(javaScriptEnabled);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadsImagesAutomatically(!liteMode);
        settings.setBlockNetworkImage(liteMode);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        applyDesktopModeToWebView(webView);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) settings.setSafeBrowsingEnabled(true);

        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, !liteMode);
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            webView.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES);
        }

        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onReceivedTitle(WebView view, String title) {
                tab.title = TextUtils.isEmpty(title) ? "Scheda" : title;
                updateTabLabel(tab);
                saveTabs();
            }

            @Override
            public boolean onShowFileChooser(
                    WebView webView,
                    android.webkit.ValueCallback<Uri[]> filePathCallback,
                    WebChromeClient.FileChooserParams fileChooserParams
            ) {
                if (fileChooserCallback != null) {
                    fileChooserCallback.onReceiveValue(null);
                }

                fileChooserCallback = filePathCallback;

                try {
                    Intent intent = fileChooserParams.createIntent();
                    startActivityForResult(intent, REQUEST_FILE_CHOOSER);
                    return true;
                } catch (Exception error) {
                    fileChooserCallback = null;
                    Toast.makeText(
                            MainActivity.this,
                            "Impossibile aprire il selettore file.",
                            Toast.LENGTH_LONG
                    ).show();
                    return false;
                }
            }

            @Override public boolean onCreateWindow(WebView view, boolean dialog, boolean userGesture, android.os.Message resultMsg) {
                if (tabs.size() >= tabLimit) return false;
                newTab("about:blank");
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(tabs.get(activeTab).webView);
                resultMsg.sendToTarget();
                return true;
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    return true;
                } catch (Exception ignored) {
                    return false;
                }
            }

            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (!adBlockEnabled || !isBlockableRequest(tab, request)) return null;
                tab.blockedCount++;
                sessionBlockedCount++;
                runOnUiThread(() -> updateBlockedBadge());
                return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
            }

            @Override public void onPageStarted(WebView view, String url, Bitmap favicon) {
                controlPageLoading = true;
                tab.url = url == null ? HOME_URL : url;
                if (tabs.indexOf(tab) == activeTab) address.setText(tab.url);
                tab.blockedCount = 0;
                updateBlockedBadge();
            }

            @Override public void onPageFinished(WebView view, String url) {
                controlPageLoading = false;
                tab.url = url == null ? HOME_URL : url;
                if (tabs.indexOf(tab) == activeTab) address.setText(tab.url);
                CookieManager.getInstance().flush();
                if (!privateMode && historyEnabled && isHttpUrl(tab.url)) {
                    historyDb.add(tab.title, tab.url, System.currentTimeMillis());
                }
                saveTabs();
            }

            @Override public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                int index = tabs.indexOf(tab);
                String recoveryUrl = tab.url;
                detach(view);
                view.destroy();
                tab.webView = createWebView(tab);
                if (index == activeTab) refreshBrowserArea();
                tab.webView.loadUrl(recoveryUrl);
                return true;
            }
        });
        webView.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) ->
                handleDownloadRequest(webView, url, userAgent, contentDisposition, mimeType, contentLength));

        return webView;
    }

    private void handleDownloadRequest(WebView sourceView, String url, String userAgent,
                                       String contentDisposition, String mimeType, long contentLength) {
        if (!isHttpUrl(url)) {
            Toast.makeText(this, "Download non supportato: sono ammessi soltanto URL HTTP o HTTPS.", Toast.LENGTH_LONG).show();
            return;
        }

        String referer = sourceView == null ? null : sourceView.getUrl();
        PendingDownload request = new PendingDownload(url, userAgent, contentDisposition, mimeType, contentLength, referer);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                && Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingDownload = request;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_WRITE_DOWNLOAD_PERMISSION);
            return;
        }
        enqueueDownload(request);
    }

    private void enqueueDownload(PendingDownload pending) {
        if (pending == null || !isHttpUrl(pending.url)) {
            Toast.makeText(this, "Impossibile avviare il download: URL non valido.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Uri uri = Uri.parse(pending.url);
            String fileName = sanitizeDownloadFileName(URLUtil.guessFileName(
                    pending.url, pending.contentDisposition, pending.mimeType));
            DownloadManager.Request request = new DownloadManager.Request(uri);
            request.setTitle(fileName);
            request.setDescription(pending.contentLength > 0
                    ? "Download di " + fileName + " (" + readableBytes(pending.contentLength) + ")"
                    : "Download di " + fileName);
            if (!TextUtils.isEmpty(pending.mimeType)) request.setMimeType(pending.mimeType);
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.allowScanningByMediaScanner();
            request.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI | DownloadManager.Request.NETWORK_MOBILE);
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
            if (!TextUtils.isEmpty(pending.userAgent)) request.addRequestHeader("User-Agent", pending.userAgent);
            String cookies = CookieManager.getInstance().getCookie(pending.url);
            if (!TextUtils.isEmpty(cookies)) request.addRequestHeader("Cookie", cookies);
            if (isHttpUrl(pending.referer)) request.addRequestHeader("Referer", pending.referer);

            DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            if (manager == null) throw new RuntimeException("DownloadManager non disponibile");
            manager.enqueue(request);
            Toast.makeText(this, "Download accodato: " + fileName, Toast.LENGTH_LONG).show();
        } catch (IllegalArgumentException error) {
            showDownloadError(error);
        } catch (SecurityException error) {
            showDownloadError(error);
        } catch (RuntimeException error) {
            showDownloadError(error);
        }
    }

    private String sanitizeDownloadFileName(String guessedName) {
        String value = TextUtils.isEmpty(guessedName) ? "download-" + System.currentTimeMillis() : guessedName;
        value = value.replaceAll("[\\/\\p{Cntrl}]", "_").replace("..", "_").trim();
        while (value.startsWith(".")) value = value.substring(1);
        if (value.isEmpty() || ".".equals(value) || "..".equals(value)) value = "download-" + System.currentTimeMillis();
        return value.length() > 180 ? value.substring(value.length() - 180) : value;
    }

    private String readableBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double value = bytes;
        String[] units = {"KB", "MB", "GB", "TB"};
        int index = -1;
        do { value /= 1024d; index++; } while (value >= 1024d && index < units.length - 1);
        return String.format(Locale.getDefault(), "%.1f %s", value, units[index]);
    }

    private void showDownloadError(RuntimeException error) {
        String detail = TextUtils.isEmpty(error.getMessage()) ? error.getClass().getSimpleName() : error.getMessage();
        Toast.makeText(this, "Download non avviato: " + detail, Toast.LENGTH_LONG).show();
    }

    private boolean isBlockableRequest(Tab tab, WebResourceRequest request) {
        if (request == null || request.isForMainFrame()) return false;
        Uri requestUri = request.getUrl();
        String scheme = requestUri.getScheme();
        if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) return false;

        String requestHost = normalizeHost(requestUri.getHost());
        String pageHost = hostFromUrl(tab.url);
        if (TextUtils.isEmpty(requestHost) || TextUtils.isEmpty(pageHost)) return false;
        if (requestHost.equals(pageHost)) return false;
        if (isAdException(pageHost)) return false;

        for (String domain : CONSERVATIVE_AD_HOST_PARTS) {
            String normalizedDomain = normalizeHost(domain);
            if (requestHost.equals(normalizedDomain) || requestHost.endsWith("." + normalizedDomain)) return true;
        }
        return false;
    }

    private void addTabButton(Tab tab) {
        LinearLayout holder = new LinearLayout(this);
        holder.setGravity(Gravity.CENTER_VERTICAL);
        holder.setPadding(du(5), 0, du(3), 0);
        holder.setTag(tab);

        tab.button = new TextView(this);
        tab.button.setText(tab.title);
        tab.button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(14));
        tab.button.setSingleLine(true);
        tab.button.setEllipsize(TextUtils.TruncateAt.END);
        tab.button.setGravity(Gravity.CENTER_VERTICAL);
        tab.button.setPadding(du(12), 0, du(12), 0);
        tab.button.setOnClickListener(v -> selectTab(tabs.indexOf(tab)));

        TextView close = new TextView(this);
        close.setText("×");
        close.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(22));
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("Chiudi scheda");
        close.setOnClickListener(v -> closeTab(tab));

        holder.addView(tab.button, new LinearLayout.LayoutParams(du(isTablet() ? 210 : 145), du(40)));
        holder.addView(close, new LinearLayout.LayoutParams(du(40), du(40)));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-2, du(44));
        hp.setMargins(du(3), du(2), du(3), du(2));
        tabsBar.addView(holder, hp);
        applyTheme();
    }

    private void updateTabLabel(Tab tab) {
        if (tab.button == null) return;
        String title = TextUtils.isEmpty(tab.title) ? "Scheda" : tab.title;
        if (title.length() > 30) title = title.substring(0, 30) + "…";
        tab.button.setText(title);
    }

    private void selectTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        activeTab = index;
        refreshBrowserArea();
        String current = tabs.get(index).webView.getUrl();
        address.setText(current == null ? tabs.get(index).url : current);
        updateBlockedBadge();
        applyTheme();
    }

    private void closeTab(Tab tab) {
        int index = tabs.indexOf(tab);
        if (index < 0) return;
        tab.webView.stopLoading();
        detach(tab.webView);
        tab.webView.destroy();
        tabs.remove(index);
        for (int i = 0; i < tabsBar.getChildCount(); i++) {
            if (tabsBar.getChildAt(i).getTag() == tab) {
                tabsBar.removeViewAt(i);
                break;
            }
        }
        if (tabs.isEmpty()) {
            activeTab = -1;
            newTab(HOME_URL);
        } else {
            selectTab(Math.max(0, Math.min(index, tabs.size() - 1)));
        }
        saveTabs();
    }

    private void refreshBrowserArea() {
        browserArea.removeAllViews();
        if (activeTab < 0) return;
        WebView primary = tabs.get(activeTab).webView;
        detach(primary);
        browserArea.addView(primary, new LinearLayout.LayoutParams(0, -1, splitMode ? 1 : 2));

        if (splitMode) {
            if (secondaryWebView == null || secondaryWebView == primary) {
                Tab secondaryTab = new Tab();
                secondaryWebView = createWebView(secondaryTab);
                secondaryWebView.loadUrl(HOME_URL);
            }
            detach(secondaryWebView);
            View divider = new View(this);
            divider.setBackgroundColor(darkMode ? Color.DKGRAY : Color.LTGRAY);
            browserArea.addView(divider, new LinearLayout.LayoutParams(du(2), -1));
            browserArea.addView(secondaryWebView, new LinearLayout.LayoutParams(0, -1, 1));
        }
    }

    private void showTabGrid() {
        ScrollView scroll = new ScrollView(this);
        GridLayout grid = new GridLayout(this);
        int columns = getResources().getConfiguration().screenWidthDp >= 900 ? 4
                : getResources().getConfiguration().screenWidthDp >= 600 ? 3 : 2;
        grid.setColumnCount(columns);
        grid.setPadding(du(8), du(8), du(8), du(8));
        scroll.addView(grid);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Schede aperte (" + tabs.size() + "/" + tabLimit + ")")
                .setView(scroll)
                .setNegativeButton("Chiudi", null)
                .create();

        for (Tab tab : new ArrayList<>(tabs)) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(du(12), du(12), du(12), du(12));
            card.setBackground(roundRect(darkMode ? Color.rgb(42, 45, 53) : Color.WHITE, 16));

            ImageView preview = new ImageView(this);
            preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
            preview.setContentDescription("Anteprima di " + tab.title);
            Bitmap thumbnail = captureTabPreview(tab.webView);
            if (thumbnail != null) {
                preview.setImageBitmap(thumbnail);
            } else {
                preview.setBackgroundColor(darkMode ? Color.rgb(55, 58, 67) : Color.rgb(225, 228, 235));
            }
            card.addView(preview, new LinearLayout.LayoutParams(-1, du(isTablet() ? 150 : 110)));

            TextView title = new TextView(this);
            title.setText(tab.title);
            title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(16));
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setTextColor(darkMode ? Color.WHITE : Color.rgb(28, 30, 35));
            card.addView(title);

            TextView url = new TextView(this);
            url.setText(tab.url);
            url.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(12));
            url.setMaxLines(2);
            url.setEllipsize(TextUtils.TruncateAt.END);
            url.setTextColor(darkMode ? Color.LTGRAY : Color.DKGRAY);
            card.addView(url);

            LinearLayout actions = new LinearLayout(this);
            Button open = new Button(this);
            open.setText("Apri");
            open.setOnClickListener(v -> {
                selectTab(tabs.indexOf(tab));
                dialog.dismiss();
            });
            Button close = new Button(this);
            close.setText("Chiudi");
            close.setOnClickListener(v -> {
                closeTab(tab);
                dialog.dismiss();
                showTabGrid();
            });
            actions.addView(open, new LinearLayout.LayoutParams(0, du(48), 1));
            actions.addView(close, new LinearLayout.LayoutParams(0, du(48), 1));
            card.addView(actions);

            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = 0;
            params.height = -2;
            params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            params.setMargins(du(6), du(6), du(6), du(6));
            grid.addView(card, params);
        }
        dialog.show();
    }

    private Bitmap captureTabPreview(WebView webView) {
        if (webView == null || webView.getWidth() <= 0 || webView.getHeight() <= 0) return null;
        int targetWidth = isTablet() ? 420 : 300;
        int targetHeight = Math.max(180, targetWidth * 9 / 16);
        try {
            Bitmap bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.RGB_565);
            Canvas canvas = new Canvas(bitmap);
            float sx = targetWidth / (float) webView.getWidth();
            float sy = targetHeight / (float) webView.getHeight();
            canvas.scale(sx, sy);
            webView.draw(canvas);
            return bitmap;
        } catch (OutOfMemoryError | RuntimeException error) {
            return null;
        }
    }

    private void toggleSplit() {
        splitMode = !splitMode;
        prefs.edit().putBoolean(PREF_SPLIT, splitMode).apply();
        refreshBrowserArea();
    }

    private void handleControlIntent(Intent intent) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction())) return;
        Uri data = intent.getData();
        if (data == null || !CONTROL_SCHEME.equalsIgnoreCase(data.getScheme())) return;

        String command = data.getHost();
        if (TextUtils.isEmpty(command)) {
            showControlError("Comando Luminex non valido");
            return;
        }

        switch (command.toLowerCase(Locale.ROOT)) {
            case "open": {
                String url = data.getQueryParameter("url");
                if (!isHttpUrl(url)) {
                    showControlError("Sono ammessi solo indirizzi http o https");
                    return;
                }
                loadCurrent(url);
                break;
            }
            case "new-tab": {
                String url = data.getQueryParameter("url");
                if (TextUtils.isEmpty(url)) url = HOME_URL;
                if (!isHttpUrl(url)) {
                    showControlError("Sono ammessi solo indirizzi http o https");
                    return;
                }
                newTab(url);
                break;
            }
            case "back":
                goBack();
                break;
            case "forward":
                goForward();
                break;
            case "reload":
                reload();
                break;
            case "home":
                loadCurrent(HOME_URL);
                break;
            default:
                showControlError("Comando Luminex sconosciuto: " + command);
                return;
        }

        Toast.makeText(this, "Comando Luminex eseguito: " + command, Toast.LENGTH_SHORT).show();
    }

    private void showControlError(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void openAddress(String input) {
        if (activeTab < 0) return;
        String value = input == null ? "" : input.trim();
        if (value.isEmpty()) return;
        if (!value.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")) {
            value = value.contains(".") && !value.contains(" ")
                    ? "https://" + value
                    : "https://www.google.com/search?q=" + Uri.encode(value);
        }
        loadCurrent(value);
    }

    private void loadCurrent(String url) {
        if (activeTab >= 0) tabs.get(activeTab).webView.loadUrl(url);
    }

    private void goBack() {
        if (activeTab >= 0 && tabs.get(activeTab).webView.canGoBack()) tabs.get(activeTab).webView.goBack();
    }

    private void goForward() {
        if (activeTab >= 0 && tabs.get(activeTab).webView.canGoForward()) tabs.get(activeTab).webView.goForward();
    }

    private void reload() {
        if (activeTab >= 0) tabs.get(activeTab).webView.reload();
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add("Home");
        menu.getMenu().add("Nuova scheda");
        menu.getMenu().add(privateMode ? "Chiudi sessione privata" : "Nuova sessione privata");
        menu.getMenu().add("Schede in griglia");
        menu.getMenu().add("Cronologia");
        menu.getMenu().add("Assistente AI");
        menu.getMenu().add("Impostazioni");
        menu.getMenu().add(splitMode ? "Disattiva pagine affiancate" : "Attiva pagine affiancate");
        menu.getMenu().add("Picture-in-Picture");
        menu.getMenu().add("Condividi pagina");
        menu.getMenu().add("Cancella dati di navigazione");
        menu.setOnMenuItemClickListener(item -> {
            String title = item.getTitle().toString();
            switch (title) {
                case "Home": loadCurrent(HOME_URL); break;
                case "Nuova scheda": newTab(HOME_URL); break;
                case "Nuova sessione privata": startPrivateSession(); break;
                case "Chiudi sessione privata": closePrivateSession(); break;
                case "Schede in griglia": showTabGrid(); break;
                case "Cronologia": showHistory(""); break;
                case "Assistente AI": showAiPanel(); break;
                case "Impostazioni": showSettings(); break;
                case "Picture-in-Picture": enterPip(); break;
                case "Condividi pagina": sharePage(); break;
                case "Cancella dati di navigazione": confirmClearData(); break;
                default:
                    if (title.contains("affiancate")) toggleSplit();
                    break;
            }
            return true;
        });
        menu.show();
    }

    private void startPrivateSession() {
        if (privateMode) return;
        saveTabs();
        normalSessionTabs.clear();
        normalSessionTabs.addAll(tabs);
        normalSessionActiveTab = activeTab;
        for (Tab tab : normalSessionTabs) detach(tab.webView);
        tabs.clear();
        activeTab = -1;
        tabsBar.removeAllViews();
        browserArea.removeAllViews();
        if (secondaryWebView != null) {
            detach(secondaryWebView);
            secondaryWebView.destroy();
            secondaryWebView = null;
        }
        privateMode = true;
        splitMode = false;
        if (privateBadge != null) privateBadge.setVisibility(View.VISIBLE);
        newTab(HOME_URL);
        Toast.makeText(this, "Sessione privata applicativa avviata", Toast.LENGTH_LONG).show();
    }

    private void closePrivateSession() {
        if (!privateMode) return;
        new AlertDialog.Builder(this).setTitle("Chiudere la sessione privata?")
                .setMessage("Le WebView private saranno chiuse e la loro cache e cronologia locale saranno cancellate. CookieManager e altri dati WebView possono essere condivisi a livello applicativo: questa modalità non equivale a Chrome Incognito.")
                .setNegativeButton("Annulla", null)
                .setPositiveButton("Chiudi", (d, w) -> finishPrivateSession()).show();
    }

    private void finishPrivateSession() {
        for (Tab tab : new ArrayList<>(tabs)) {
            try {
                tab.webView.stopLoading();
                tab.webView.clearHistory();
                tab.webView.clearCache(true);
                detach(tab.webView);
                tab.webView.destroy();
            } catch (RuntimeException ignored) { }
        }
        tabs.clear();
        if (secondaryWebView != null) {
            try {
                secondaryWebView.stopLoading();
                secondaryWebView.clearHistory();
                secondaryWebView.clearCache(true);
                detach(secondaryWebView);
                secondaryWebView.destroy();
            } catch (RuntimeException ignored) { }
            secondaryWebView = null;
        }
        tabsBar.removeAllViews();
        browserArea.removeAllViews();
        privateMode = false;
        splitMode = prefs.getBoolean(PREF_SPLIT, false);
        tabs.addAll(normalSessionTabs);
        normalSessionTabs.clear();
        for (Tab tab : tabs) {
            tab.button = null;
            addTabButton(tab);
        }
        activeTab = tabs.isEmpty() ? -1 : clamp(normalSessionActiveTab, 0, tabs.size() - 1);
        normalSessionActiveTab = -1;
        if (privateBadge != null) privateBadge.setVisibility(View.GONE);
        if (tabs.isEmpty()) newTab(HOME_URL); else selectTab(activeTab);
        Toast.makeText(this, "Sessione privata chiusa", Toast.LENGTH_SHORT).show();
    }

    private void showSettings() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(du(22), du(8), du(22), du(8));

        addSettingButton(panel, "Tema: " + themeLabel(), v -> chooseTheme());
        addSettingButton(panel, "Dimensione interfaccia: " + uiSizeLabel(), v -> chooseUiSize());
        addSettingButton(panel, "Limite schede: " + tabLimit, v -> chooseTabLimit());

        Switch ads = new Switch(this);
        ads.setText("Blocco pubblicità prudente");
        ads.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(15));
        ads.setChecked(adBlockEnabled);
        ads.setOnCheckedChangeListener((button, checked) -> {
            adBlockEnabled = checked;
            prefs.edit().putBoolean(PREF_AD_BLOCK, checked).apply();
            updateBlockedBadge();
            promptReloadPage("Impostazione del blocco pubblicità aggiornata.");
        });
        panel.addView(ads, new LinearLayout.LayoutParams(-1, du(52)));

        addSettingButton(panel, isCurrentSiteExcepted() ? "Riattiva blocco sul sito" : "Consenti pubblicità sul sito", v -> toggleCurrentSiteException());
        addSettingButton(panel, "Gestisci eccezioni siti", v -> showAdExceptions());

        Switch lite = new Switch(this);
        lite.setText("Modalità Lite manuale");
        lite.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(15));
        lite.setChecked(liteMode);
        lite.setOnCheckedChangeListener((button, checked) -> setLiteMode(checked));
        panel.addView(lite, new LinearLayout.LayoutParams(-1, du(52)));

        Switch history = new Switch(this);
        history.setText("Salva cronologia interna");
        history.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(15));
        history.setChecked(historyEnabled);
        history.setOnCheckedChangeListener((button, checked) -> {
            historyEnabled = checked;
            prefs.edit().putBoolean(PREF_HISTORY, checked).apply();
        });
        panel.addView(history, new LinearLayout.LayoutParams(-1, du(52)));

        Switch javaScript = new Switch(this);
        javaScript.setText("JavaScript");
        javaScript.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(15));
        javaScript.setChecked(javaScriptEnabled);
        final boolean[] javaScriptSwitchUpdating = {false};
        javaScript.setOnCheckedChangeListener((button, checked) -> {
            if (javaScriptSwitchUpdating[0] || checked == javaScriptEnabled) return;
            if (!checked) {
                javaScriptSwitchUpdating[0] = true;
                button.setChecked(true);
                javaScriptSwitchUpdating[0] = false;
                confirmDisableJavaScript(button, javaScriptSwitchUpdating);
            } else {
                setJavaScriptEnabled(true, true);
            }
        });
        panel.addView(javaScript, new LinearLayout.LayoutParams(-1, du(52)));

        Switch desktop = new Switch(this);
        desktop.setText("Modalità desktop per i siti");
        desktop.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(15));
        desktop.setChecked(desktopMode);
        desktop.setOnCheckedChangeListener((button, checked) -> setDesktopMode(checked));
        panel.addView(desktop, new LinearLayout.LayoutParams(-1, du(52)));

        addSettingButton(panel, "Impostazioni Autofill Android", v -> openAutofillSettings());
        new AlertDialog.Builder(this).setTitle("Impostazioni Luminex").setView(panel).setPositiveButton("Chiudi", null).show();
    }

    private void addSettingButton(LinearLayout panel, String text, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(15));
        button.setAllCaps(false);
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, du(52));
        params.setMargins(0, du(2), 0, du(2));
        panel.addView(button, params);
    }

    private void chooseTheme() {
        String[] labels = {"Automatico Android", "Chiaro", "Scuro"};
        new AlertDialog.Builder(this).setTitle("Tema")
                .setItems(labels, (dialog, which) -> {
                    String value = which == 1 ? THEME_LIGHT : which == 2 ? THEME_DARK : THEME_AUTO;
                    prefs.edit().putString(PREF_THEME, value).apply();
                    resolveTheme();
                    applyTheme();
                    refreshBrowserArea();
                }).show();
    }

    private void chooseUiSize() {
        String[] labels = {"Compatta", "Normale", "Grande"};
        new AlertDialog.Builder(this).setTitle("Dimensione interfaccia")
                .setItems(labels, (dialog, which) -> {
                    String value = which == 0 ? UI_COMPACT : which == 2 ? UI_LARGE : UI_NORMAL;
                    prefs.edit().putString(PREF_UI_SIZE, value).apply();
                    resolveUiScale();
                    rebuildUiPreservingTabs();
                }).show();
    }

    private String uiSizeLabel() {
        String value = prefs.getString(PREF_UI_SIZE, UI_NORMAL);
        if (UI_COMPACT.equals(value)) return "Compatta";
        if (UI_LARGE.equals(value)) return "Grande";
        return "Normale";
    }

    private void resolveUiScale() {
        String value = prefs.getString(PREF_UI_SIZE, UI_NORMAL);
        uiScale = UI_COMPACT.equals(value) ? 0.88f : UI_LARGE.equals(value) ? 1.18f : 1f;
    }

    private void rebuildUiPreservingTabs() {
        for (Tab tab : tabs) {
            tab.button = null;
            detach(tab.webView);
        }
        if (secondaryWebView != null) detach(secondaryWebView);
        buildUi();
        for (Tab tab : tabs) addTabButton(tab);
        refreshBrowserArea();
        if (activeTab >= 0) address.setText(tabs.get(activeTab).url);
        updateBlockedBadge();
    }

    private void chooseTabLimit() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(tabLimit));
        new AlertDialog.Builder(this).setTitle("Limite schede (2-50)").setView(input)
                .setNegativeButton("Annulla", null)
                .setPositiveButton("Salva", (dialog, which) -> {
                    try {
                        tabLimit = clamp(Integer.parseInt(input.getText().toString()), 2, 50);
                        prefs.edit().putInt(PREF_TAB_LIMIT, tabLimit).apply();
                    } catch (NumberFormatException e) {
                        Toast.makeText(this, "Valore non valido", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    private void confirmDisableJavaScript(android.widget.CompoundButton javaScriptSwitch, boolean[] internalUpdate) {
        new AlertDialog.Builder(this)
                .setTitle("Disattivare JavaScript?")
                .setMessage("Molti siti, accessi, moduli e pagamenti possono smettere di funzionare. La modifica sarà applicata a tutte le schede aperte.")
                .setNegativeButton("Annulla", null)
                .setPositiveButton("Disattiva", (d, w) -> {
                    setJavaScriptEnabled(false, true);
                    internalUpdate[0] = true;
                    javaScriptSwitch.setChecked(false);
                    internalUpdate[0] = false;
                }).show();
    }

    private void setJavaScriptEnabled(boolean enabled, boolean offerReload) {
        javaScriptEnabled = enabled;
        prefs.edit().putBoolean(PREF_JAVASCRIPT, enabled).apply();
        for (Tab tab : tabs) tab.webView.getSettings().setJavaScriptEnabled(enabled);
        if (secondaryWebView != null) secondaryWebView.getSettings().setJavaScriptEnabled(enabled);
        if (offerReload) promptReloadPage("JavaScript è stato " + (enabled ? "attivato" : "disattivato") + " su tutte le WebView aperte.");
    }

    private void setLiteMode(boolean enabled) {
        liteMode = enabled;
        prefs.edit().putBoolean(PREF_LITE, enabled).apply();
        for (Tab tab : tabs) applyLiteToWebView(tab.webView);
        if (secondaryWebView != null) applyLiteToWebView(secondaryWebView);
        Toast.makeText(this, "Modalità Lite " + (enabled ? "attiva" : "disattiva") + ". Ricarica le pagine.", Toast.LENGTH_LONG).show();
    }

    private void setDesktopMode(boolean enabled) {
        desktopMode = enabled;
        prefs.edit().putBoolean(PREF_DESKTOP_MODE, enabled).apply();
        for (Tab tab : tabs) applyDesktopModeToWebView(tab.webView);
        if (secondaryWebView != null) applyDesktopModeToWebView(secondaryWebView);
        promptReloadPage("Modalità desktop " + (enabled ? "attivata" : "disattivata") + " su tutte le schede.");
    }

    private void applyDesktopModeToWebView(WebView webView) {
        WebSettings settings = webView.getSettings();
        if (!desktopMode) {
            settings.setUserAgentString(null);
            return;
        }
        String userAgent = WebSettings.getDefaultUserAgent(this)
                .replaceAll("\\s*;\\s*wv", "")
                .replaceAll("\\([^)]*Android[^)]*\\)", "(X11; Linux x86_64)")
                .replace(" Version/4.0", "")
                .replace(" Mobile", "");
        settings.setUserAgentString(userAgent);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
    }

    private void applyLiteToWebView(WebView webView) {
        webView.getSettings().setLoadsImagesAutomatically(!liteMode);
        webView.getSettings().setBlockNetworkImage(liteMode);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, !liteMode);
    }

    private void toggleCurrentSiteException() {
        if (activeTab < 0) return;
        String host = hostFromUrl(tabs.get(activeTab).url);
        if (TextUtils.isEmpty(host)) {
            Toast.makeText(this, "Sito non valido", Toast.LENGTH_SHORT).show();
            return;
        }
        Set<String> exceptions = new HashSet<>(prefs.getStringSet(PREF_AD_EXCEPTIONS, Collections.emptySet()));
        if (!exceptions.remove(host)) exceptions.add(host);
        prefs.edit().putStringSet(PREF_AD_EXCEPTIONS, exceptions).apply();
        Toast.makeText(this, exceptions.contains(host) ? "Sito aggiunto alle eccezioni" : "Eccezione rimossa", Toast.LENGTH_SHORT).show();
        promptReloadPage("Eccezione del sito aggiornata.");
    }

    private void showAdExceptions() {
        Set<String> set = new HashSet<>(prefs.getStringSet(PREF_AD_EXCEPTIONS, Collections.emptySet()));
        if (set.isEmpty()) {
            Toast.makeText(this, "Nessuna eccezione salvata", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] hosts = set.toArray(new String[0]);
        boolean[] checked = new boolean[hosts.length];
        new AlertDialog.Builder(this).setTitle("Seleziona eccezioni da eliminare")
                .setMultiChoiceItems(hosts, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setNegativeButton("Annulla", null)
                .setPositiveButton("Elimina", (dialog, which) -> {
                    for (int i = 0; i < hosts.length; i++) if (checked[i]) set.remove(hosts[i]);
                    prefs.edit().putStringSet(PREF_AD_EXCEPTIONS, set).apply();
                    promptReloadPage("Elenco eccezioni aggiornato.");
                }).show();
    }

    private void promptReloadPage(String message) {
        if (activeTab < 0) return;
        new AlertDialog.Builder(this).setTitle("Ricaricare la pagina?")
                .setMessage(message + " La modifica si applica pienamente alle nuove richieste.")
                .setNegativeButton("Più tardi", null)
                .setPositiveButton("Ricarica", (d, w) -> reload()).show();
    }

    private void showHistory(String initialQuery) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        EditText search = new EditText(this);
        search.setHint("Cerca titolo o URL");
        search.setSingleLine(true);
        search.setText(initialQuery);
        panel.addView(search, new LinearLayout.LayoutParams(-1, du(50)));
        Button deletePeriod = new Button(this);
        deletePeriod.setText("Elimina per periodo");
        deletePeriod.setAllCaps(false);
        panel.addView(deletePeriod, new LinearLayout.LayoutParams(-1, du(48)));
        ListView list = new ListView(this);
        panel.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Cronologia Luminex")
                .setView(panel)
                .setNeutralButton("Cancella tutto", null)
                .setNegativeButton("Chiudi", null)
                .create();

        deletePeriod.setOnClickListener(v -> showHistoryRangeDeletion(() -> { dialog.dismiss(); showHistory(search.getText().toString()); }));

        Runnable refresh = () -> {
            List<HistoryItem> items = historyDb.search(search.getText().toString());
            ArrayAdapter<HistoryItem> adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, items);
            list.setAdapter(adapter);
            list.setOnItemClickListener((parent, view, position, id) -> {
                HistoryItem item = items.get(position);
                loadCurrent(item.url);
                dialog.dismiss();
            });
            list.setOnItemLongClickListener((parent, view, position, id) -> {
                HistoryItem item = items.get(position);
                new AlertDialog.Builder(this).setTitle("Elimina voce")
                        .setMessage(item.title + "\n" + item.url)
                        .setNegativeButton("Annulla", null)
                        .setPositiveButton("Elimina", (d, w) -> {
                            historyDb.delete(item.id);
                            showHistory(search.getText().toString());
                            dialog.dismiss();
                        }).show();
                return true;
            });
        };
        search.setOnEditorActionListener((v, actionId, event) -> { refresh.run(); return true; });
        dialog.setOnShowListener(d -> {
            refresh.run();
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v ->
                    new AlertDialog.Builder(this).setTitle("Cancella tutta la cronologia?")
                            .setNegativeButton("Annulla", null)
                            .setPositiveButton("Cancella", (x, y) -> { historyDb.clear(); refresh.run(); }).show());
        });
        dialog.show();
    }

    private void showHistoryRangeDeletion(Runnable afterDelete) {
        String[] choices = {"Ultima ora", "Oggi", "Ultimi 7 giorni", "Intervallo personalizzato"};
        new AlertDialog.Builder(this).setTitle("Elimina cronologia per periodo")
                .setItems(choices, (dialog, which) -> {
                    long now = System.currentTimeMillis();
                    if (which == 0) deleteHistoryRange(now - 60L * 60L * 1000L, now, afterDelete);
                    else if (which == 1) {
                        Calendar start = Calendar.getInstance();
                        start.set(Calendar.HOUR_OF_DAY, 0); start.set(Calendar.MINUTE, 0);
                        start.set(Calendar.SECOND, 0); start.set(Calendar.MILLISECOND, 0);
                        deleteHistoryRange(start.getTimeInMillis(), now, afterDelete);
                    } else if (which == 2) deleteHistoryRange(now - 7L * 24L * 60L * 60L * 1000L, now, afterDelete);
                    else chooseCustomHistoryStart(afterDelete);
                }).show();
    }

    private void chooseCustomHistoryStart(Runnable afterDelete) {
        Calendar initial = Calendar.getInstance();
        new android.app.DatePickerDialog(this, (view, year, month, day) -> {
            Calendar start = Calendar.getInstance();
            start.set(year, month, day, 0, 0, 0); start.set(Calendar.MILLISECOND, 0);
            chooseCustomHistoryEnd(start.getTimeInMillis(), afterDelete);
        }, initial.get(Calendar.YEAR), initial.get(Calendar.MONTH), initial.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void chooseCustomHistoryEnd(long start, Runnable afterDelete) {
        Calendar initial = Calendar.getInstance();
        new android.app.DatePickerDialog(this, (view, year, month, day) -> {
            Calendar end = Calendar.getInstance();
            end.set(year, month, day, 23, 59, 59); end.set(Calendar.MILLISECOND, 999);
            if (end.getTimeInMillis() < start) {
                Toast.makeText(this, "La data finale precede quella iniziale", Toast.LENGTH_LONG).show();
                return;
            }
            deleteHistoryRange(start, end.getTimeInMillis(), afterDelete);
        }, initial.get(Calendar.YEAR), initial.get(Calendar.MONTH), initial.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void deleteHistoryRange(long start, long end, Runnable afterDelete) {
        new AlertDialog.Builder(this).setTitle("Conferma eliminazione")
                .setMessage("Eliminare le visite comprese nel periodo selezionato?")
                .setNegativeButton("Annulla", null)
                .setPositiveButton("Elimina", (d, w) -> {
                    int deleted = historyDb.deleteRange(start, end);
                    Toast.makeText(this, "Voci eliminate: " + deleted, Toast.LENGTH_SHORT).show();
                    afterDelete.run();
                }).show();
    }

    private void showAiPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(du(20), du(10), du(20), du(10));
        TextView info = new TextView(this);
        info.setText("Luminex prepara il prompt, chiede conferma, lo copia negli appunti e apre il servizio scelto. Non invia automaticamente nulla.");
        info.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, du(14));
        info.setPadding(0, 0, 0, du(12));
        panel.addView(info);
        addSettingButton(panel, "Apri ChatGPT", v -> openExternal("https://chatgpt.com"));
        addSettingButton(panel, "Apri Gemini", v -> openExternal("https://gemini.google.com"));
        addSettingButton(panel, "Apri Claude", v -> openExternal("https://claude.ai"));
        addSettingButton(panel, "Riassumi", v -> startAiTask("Riassumi", "Riassumi il seguente contenuto in modo fedele e conciso, evidenziando i punti principali:"));
        addSettingButton(panel, "Spiega in modo semplice", v -> startAiTask("Spiega in modo semplice", "Spiega il seguente contenuto con parole semplici, esempi chiari e senza dare per scontate conoscenze specialistiche:"));
        addSettingButton(panel, "Crea appunti", v -> startAiTask("Crea appunti", "Trasforma il seguente contenuto in appunti ordinati con titoli, concetti chiave e punti essenziali:"));
        addSettingButton(panel, "Crea quiz", v -> startAiTask("Crea quiz", "Crea un quiz sul seguente contenuto con domande varie e soluzioni separate alla fine:"));
        new AlertDialog.Builder(this).setTitle("Assistente AI").setView(panel).setPositiveButton("Chiudi", null).show();
    }

    private interface TextCallback { void accept(String text); }

    private void startAiTask(String taskName, String instruction) {
        getSelectedText(text -> {
            if (TextUtils.isEmpty(text.trim())) {
                Toast.makeText(this, "Inserisci un testo", Toast.LENGTH_SHORT).show();
                return;
            }
            String prompt = instruction + "\n\n" + text.trim();
            chooseAiService(taskName, prompt);
        });
    }

    private void chooseAiService(String taskName, String prompt) {
        String[] services = {"ChatGPT", "Gemini", "Claude"};
        new AlertDialog.Builder(this).setTitle(taskName + ": scegli servizio")
                .setItems(services, (d, which) -> {
                    String service;
                    String url;
                    if (which == 1) {
                        service = "Gemini";
                        url = "https://gemini.google.com";
                    } else if (which == 2) {
                        service = "Claude";
                        url = "https://claude.ai";
                    } else {
                        service = "ChatGPT";
                        url = "https://chatgpt.com";
                    }
                    confirmAiHandoff(service, url, prompt);
                }).show();
    }

    private void getSelectedText(TextCallback callback) {
        if (activeTab < 0 || !javaScriptEnabled) {
            requestManualAiText(callback, javaScriptEnabled ? "Inserisci il testo" : "JavaScript è disattivato: inserisci il testo manualmente");
            return;
        }
        tabs.get(activeTab).webView.evaluateJavascript("(window.getSelection && window.getSelection().toString()) || ''", value -> {
            String selected = decodeJavascriptString(value);
            if (TextUtils.isEmpty(selected)) requestManualAiText(callback, "Nessun testo selezionato: incolla o scrivi il testo");
            else callback.accept(selected);
        });
    }

    private void requestManualAiText(TextCallback callback, String hint) {
        final EditText input = new EditText(this);
        input.setHint(hint);
        input.setMinLines(5);
        input.setPadding(du(12), du(8), du(12), du(8));
        new AlertDialog.Builder(this).setTitle("Testo per l'assistente").setView(input)
                .setNegativeButton("Annulla", null)
                .setPositiveButton("Continua", (d, w) -> callback.accept(input.getText().toString())).show();
    }

    private void confirmAiHandoff(String service, String serviceUrl, String prompt) {
        if (TextUtils.isEmpty(prompt)) {
            Toast.makeText(this, "Nessun contenuto da preparare", Toast.LENGTH_SHORT).show();
            return;
        }
        String preview = prompt.length() > 700 ? prompt.substring(0, 700) + "…" : prompt;
        new AlertDialog.Builder(this).setTitle("Conferma apertura di " + service)
                .setMessage("Il prompt completo sarà copiato negli appunti. " + service + " verrà aperto, ma Luminex non incollerà né invierà automaticamente nulla.\n\n" + preview)
                .setNegativeButton("Annulla", null)
                .setPositiveButton("Copia e apri", (d, w) -> {
                    ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    clipboard.setPrimaryClip(ClipData.newPlainText("Luminex AI prompt", prompt));
                    openExternal(serviceUrl);
                    Toast.makeText(this, "Prompt copiato: controllalo, incollalo e invialo tu", Toast.LENGTH_LONG).show();
                }).show();
    }

    private String decodeJavascriptString(String value) {
        if (value == null || "null".equals(value)) return "";
        String result = value;
        if (result.length() >= 2 && result.startsWith("\"") && result.endsWith("\"")) {
            result = result.substring(1, result.length() - 1);
        }
        return result.replace("\\n", "\n").replace("\\t", "\t").replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private void enterPip() {
        if (activeTab < 0 || !isHttpUrl(currentUrl())) {
            Toast.makeText(this, "Apri prima una pagina web o un video", Toast.LENGTH_LONG).show();
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            Toast.makeText(this, "Picture-in-Picture richiede Android 8 o successivo", Toast.LENGTH_LONG).show();
            return;
        }
        if (!getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            Toast.makeText(this, "Picture-in-Picture non supportato da questo dispositivo", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            boolean entered = enterPictureInPictureMode(new PictureInPictureParams.Builder().build());
            if (!entered) Toast.makeText(this, "Impossibile entrare in Picture-in-Picture in questo momento", Toast.LENGTH_LONG).show();
        } catch (IllegalStateException | SecurityException e) {
            Toast.makeText(this, "Picture-in-Picture non disponibile in questo momento", Toast.LENGTH_LONG).show();
        }
    }

    private void checkAutofillStatus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        AutofillManager manager = getSystemService(AutofillManager.class);
        if (manager != null && !manager.hasEnabledAutofillServices()) {
            new AlertDialog.Builder(this).setTitle("Autofill non attivo")
                    .setMessage("Luminex non salva password. Per usare credenziali protette, attiva un servizio Autofill nelle impostazioni Android.")
                    .setNegativeButton("Non ora", null)
                    .setPositiveButton("Apri impostazioni", (d, w) -> openAutofillSettings()).show();
        }
    }

    private void openAutofillSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try { startActivity(new Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)); return; }
            catch (Exception ignored) { }
        }
        try { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        catch (Exception ignored) { Toast.makeText(this, "Impostazioni non disponibili", Toast.LENGTH_SHORT).show(); }
    }

    private void sharePage() {
        String url = currentUrl();
        if (TextUtils.isEmpty(url)) return;
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, url);
        startActivity(Intent.createChooser(intent, "Condividi pagina"));
    }

    private void confirmClearData() {
        new AlertDialog.Builder(this).setTitle("Cancella dati di navigazione")
                .setMessage("Vuoi eliminare cookie, cache, dati WebView e cronologia interna?")
                .setNegativeButton("Annulla", null)
                .setPositiveButton("Cancella", (d, w) -> {
                    CookieManager.getInstance().removeAllCookies(null);
                    CookieManager.getInstance().flush();
                    WebStorage.getInstance().deleteAllData();
                    historyDb.clear();
                    for (Tab tab : tabs) {
                        tab.webView.clearCache(true);
                        tab.webView.clearHistory();
                    }
                    Toast.makeText(this, "Dati cancellati", Toast.LENGTH_SHORT).show();
                }).show();
    }

    private void resolveTheme() {
        String theme = prefs == null ? THEME_AUTO : prefs.getString(PREF_THEME, THEME_AUTO);
        if (THEME_DARK.equals(theme)) darkMode = true;
        else if (THEME_LIGHT.equals(theme)) darkMode = false;
        else {
            int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            darkMode = night == Configuration.UI_MODE_NIGHT_YES;
        }
    }

    private String themeLabel() {
        String theme = prefs.getString(PREF_THEME, THEME_AUTO);
        if (THEME_DARK.equals(theme)) return "Scuro";
        if (THEME_LIGHT.equals(theme)) return "Chiaro";
        return "Automatico";
    }

    private void applyTheme() {
        if (root == null) return;
        int bg = darkMode ? Color.rgb(24, 26, 31) : Color.rgb(246, 247, 251);
        int panel = darkMode ? Color.rgb(42, 45, 53) : Color.WHITE;
        int text = darkMode ? Color.WHITE : Color.rgb(28, 30, 35);
        Window window = getWindow();
        window.setStatusBarColor(darkMode ? Color.rgb(17, 19, 24) : Color.rgb(235, 237, 243));
        window.setNavigationBarColor(darkMode ? Color.rgb(17, 19, 24) : Color.rgb(235, 237, 243));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            window.getDecorView().setSystemUiVisibility(darkMode ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        root.setBackgroundColor(bg);
        toolbar.setBackground(roundRect(panel, 18));
        tabsBar.setBackgroundColor(bg);
        blockedBadge.setTextColor(text);
        if (privateBadge != null) {
            privateBadge.setTextColor(Color.WHITE);
            privateBadge.setBackground(roundRect(Color.rgb(92, 55, 145), 12));
        }
        address.setTextColor(text);
        address.setHintTextColor(darkMode ? Color.LTGRAY : Color.GRAY);
        address.setBackground(roundRect(darkMode ? Color.rgb(55, 58, 67) : Color.rgb(232, 235, 242), 24));

        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View view = toolbar.getChildAt(i);
            if (view instanceof TextView && view != address) {
                ((TextView) view).setTextColor(text);
                view.setBackground(roundRect(darkMode ? Color.rgb(48, 51, 60) : Color.rgb(239, 241, 247), 14));
            }
        }
        for (int i = 0; i < tabsBar.getChildCount(); i++) {
            View child = tabsBar.getChildAt(i);
            Tab tab = (Tab) child.getTag();
            boolean active = tab != null && tabs.indexOf(tab) == activeTab;
            child.setBackground(roundRect(active ? panel : (darkMode ? Color.rgb(33, 35, 41) : Color.rgb(225, 228, 235)), 16));
            if (child instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) child;
                for (int j = 0; j < group.getChildCount(); j++) {
                    if (group.getChildAt(j) instanceof TextView) ((TextView) group.getChildAt(j)).setTextColor(text);
                }
            }
        }
    }

    private void updateBlockedBadge() {
        if (blockedBadge == null) return;
        int count = activeTab >= 0 ? tabs.get(activeTab).blockedCount : 0;
        blockedBadge.setText(adBlockEnabled ? "Bloccati: scheda " + count + " · sessione " + sessionBlockedCount : "Blocco pubblicità disattivato");
    }

    private void saveTabs() {
        if (privateMode) return;
        if (prefs == null) return;
        StringBuilder builder = new StringBuilder();
        for (Tab tab : tabs) {
            if (builder.length() > 0) builder.append('\n');
            builder.append(Uri.encode(TextUtils.isEmpty(tab.url) ? HOME_URL : tab.url));
        }
        prefs.edit().putString(PREF_TABS, builder.toString()).apply();
    }

    private void restoreTabs() {
        String saved = prefs.getString(PREF_TABS, "");
        if (!TextUtils.isEmpty(saved)) {
            for (String encoded : saved.split("\\n")) {
                if (tabs.size() >= tabLimit) break;
                String url = Uri.decode(encoded);
                if (!TextUtils.isEmpty(url)) newTab(url);
            }
        }
        if (tabs.isEmpty()) newTab(HOME_URL);
    }

    private String currentUrl() {
        return activeTab >= 0 ? tabs.get(activeTab).url : "";
    }

    private boolean isCurrentSiteExcepted() {
        return isAdException(hostFromUrl(currentUrl()));
    }

    private boolean isAdException(String host) {
        if (TextUtils.isEmpty(host)) return false;
        return prefs.getStringSet(PREF_AD_EXCEPTIONS, Collections.emptySet()).contains(host);
    }

    private String hostFromUrl(String url) {
        try {
            return normalizeHost(Uri.parse(url).getHost());
        } catch (Exception ignored) {
            return "";
        }
    }

    private String normalizeHost(String host) {
        if (host == null) return "";
        String normalized = host.trim().toLowerCase(Locale.ROOT);
        while (normalized.endsWith(".")) normalized = normalized.substring(0, normalized.length() - 1);
        return normalized;
    }

    private boolean isHttpUrl(String url) {
        if (TextUtils.isEmpty(url)) return false;
        try {
            String scheme = Uri.parse(url).getScheme();
            return "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
        } catch (Exception ignored) {
            return false;
        }
    }

    private void openExternal(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception e) { loadCurrent(url); }
    }

    private boolean isTablet() {
        return getResources().getConfiguration().smallestScreenWidthDp >= 600;
    }

    private void detach(View view) {
        if (view != null && view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
    }

    private GradientDrawable roundRect(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(du(radiusDp));
        return drawable;
    }

    private int du(int value) {
        return Math.max(1, Math.round(dp(value) * uiScale));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (THEME_AUTO.equals(prefs.getString(PREF_THEME, THEME_AUTO))) {
            resolveTheme();
            applyTheme();
            refreshBrowserArea();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_WRITE_DOWNLOAD_PERMISSION && pendingDownload != null) {
            PendingDownload request = pendingDownload;
            pendingDownload = null;
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                enqueueDownload(request);
            } else {
                Toast.makeText(this, "Permesso negato: il download non è stato avviato.", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_FILE_CHOOSER) {
            android.webkit.ValueCallback<Uri[]> callback = fileChooserCallback;
            fileChooserCallback = null;

            if (callback != null) {
                Uri[] results = WebChromeClient.FileChooserParams.parseResult(
                        resultCode,
                        data
                );
                callback.onReceiveValue(results);
            }
            return;
        }

        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override public void onBackPressed() {
        if (activeTab >= 0 && tabs.get(activeTab).webView.canGoBack()) tabs.get(activeTab).webView.goBack();
        else super.onBackPressed();
    }

    @Override protected void onResume() {
        super.onResume();
        startControlPolling();
    }

    @Override protected void onPause() {
        stopControlPolling();
        saveTabs();
        CookieManager.getInstance().flush();
        super.onPause();
    }

    private void startControlPolling() {
        if (TextUtils.isEmpty(BuildConfig.DEVICE_TOKEN)) {
            android.util.Log.w("LuminexControl", "DEVICE_TOKEN non configurato");
            return;
        }
        controlPolling = true;
        controlHandler.removeCallbacks(controlPollRunnable);
        controlHandler.post(controlPollRunnable);
    }

    private void stopControlPolling() {
        controlPolling = false;
        controlHandler.removeCallbacks(controlPollRunnable);
    }

    private void pollNextControlCommand() {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(CONTROL_SERVER_URL).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            connection.setUseCaches(false);
            connection.setRequestProperty("Authorization", "Bearer " + BuildConfig.DEVICE_TOKEN);
            connection.setRequestProperty("Accept", "application/json");

            int status = connection.getResponseCode();
            if (status == HttpURLConnection.HTTP_NO_CONTENT) return;
            if (status != HttpURLConnection.HTTP_OK) {
                android.util.Log.w("LuminexControl", "Risposta server: HTTP " + status);
                return;
            }

            String body = readUtf8(connection.getInputStream());
            JSONObject command = new JSONObject(body);
            String action = command.optString("action", "");
            String targetUrl = command.optString("url", null);
            String commandId = command.optString("id", "");
            runOnUiThread(() -> executeRemoteCommand(action, targetUrl, commandId));
        } catch (Exception error) {
            android.util.Log.w("LuminexControl", "Polling non riuscito", error);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private String readUtf8(InputStream input) throws Exception {
        StringBuilder result = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) result.append(line);
        }
        return result.toString();
    }

    private void executeRemoteCommand(String action, String targetUrl, String commandId) {
        switch (action) {
            case "read":
                readActivePage(commandId, targetUrl);
                return;
            case "open":
                if (!isHttpUrl(targetUrl)) {
                    showControlError("Comando remoto rifiutato: URL non valido");
                    return;
                }
                loadCurrent(targetUrl);
                break;
            case "new-tab":
                newTab(HOME_URL);
                break;
            case "back":
                goBack();
                break;
            case "forward":
                goForward();
                break;
            case "reload":
                reload();
                break;
            case "home":
                loadCurrent(HOME_URL);
                break;
            default:
                android.util.Log.w("LuminexControl", "Comando remoto sconosciuto: " + action);
                return;
        }
        Toast.makeText(this, "Comando remoto eseguito: " + action, Toast.LENGTH_SHORT).show();
    }

    private void readActivePage(String id, String targetUrl) {
        if (TextUtils.isEmpty(id)) return;
        if (activeTab < 0) {
            sendReadResult(id, null, "nessuna scheda aperta");
            return;
        }
        if (!javaScriptEnabled) {
            sendReadResult(id, null, "JavaScript disattivato nel browser");
            return;
        }
        if (!TextUtils.isEmpty(targetUrl)) {
            if (!isHttpUrl(targetUrl)) {
                sendReadResult(id, null, "URL non valido");
                return;
            }
            controlPageLoading = true;
            loadCurrent(targetUrl);
        }
        readWhenReady(id, System.currentTimeMillis() + 20000L);
    }

    private void readWhenReady(final String id, final long deadline) {
        if (controlPageLoading && System.currentTimeMillis() < deadline) {
            controlHandler.postDelayed(() -> readWhenReady(id, deadline), 500L);
            return;
        }
        controlHandler.postDelayed(() -> extractActivePage(id), 1200L);
    }

    private void extractActivePage(final String id) {
        if (activeTab < 0 || activeTab >= tabs.size()) {
            sendReadResult(id, null, "nessuna scheda aperta");
            return;
        }
        tabs.get(activeTab).webView.evaluateJavascript(CONTROL_READ_SCRIPT, value -> {
            try {
                Object parsed = new JSONTokener(value).nextValue();
                sendReadResult(id, new JSONObject(String.valueOf(parsed)), null);
            } catch (Exception error) {
                sendReadResult(id, null, "lettura non riuscita");
            }
        });
    }

    private void sendReadResult(final String id, final JSONObject page, final String error) {
        new Thread(() -> {
            HttpURLConnection connection = null;
            try {
                JSONObject body = page != null ? page : new JSONObject();
                body.put("id", id);
                body.put("ok", error == null);
                if (error != null) body.put("error", error);
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);

                connection = (HttpURLConnection) new URL(CONTROL_RESULT_URL).openConnection();
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setConnectTimeout(8000);
                connection.setReadTimeout(8000);
                connection.setUseCaches(false);
                connection.setRequestProperty("Authorization", "Bearer " + BuildConfig.DEVICE_TOKEN);
                connection.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(bytes);
                }
                int status = connection.getResponseCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    android.util.Log.w("LuminexControl", "Invio lettura: HTTP " + status);
                }
            } catch (Exception failure) {
                android.util.Log.w("LuminexControl", "Invio lettura non riuscito", failure);
            } finally {
                if (connection != null) connection.disconnect();
            }
        }, "luminex-control-result").start();
    }

    @Override protected void onDestroy() {
        for (Tab tab : tabs) {
            detach(tab.webView);
            tab.webView.destroy();
        }
        for (Tab tab : normalSessionTabs) {
            detach(tab.webView);
            tab.webView.destroy();
        }
        if (secondaryWebView != null) {
            detach(secondaryWebView);
            secondaryWebView.destroy();
        }
        historyDb.close();
        super.onDestroy();
    }

    private static class HistoryDb extends SQLiteOpenHelper {
        private static final String DB_NAME = "luminex_history.db";
        private static final int DB_VERSION = 1;

        HistoryDb(Context context) { super(context, DB_NAME, null, DB_VERSION); }

        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE history (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, url TEXT NOT NULL, visited_at INTEGER NOT NULL)");
            db.execSQL("CREATE INDEX history_url_time ON history(url, visited_at)");
        }

        @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) { }

        void add(String title, String url, long visitedAt) {
            if (TextUtils.isEmpty(url)) return;
            Uri parsed = Uri.parse(url);
            String scheme = parsed.getScheme();
            if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) return;

            SQLiteDatabase db = getWritableDatabase();
            long duplicateWindowStart = visitedAt - 10_000L;
            try (Cursor cursor = db.query("history", new String[]{"id"},
                    "url=? AND visited_at>=?", new String[]{url, String.valueOf(duplicateWindowStart)},
                    null, null, "visited_at DESC", "1")) {
                if (cursor.moveToFirst()) return;
            }

            android.content.ContentValues values = new android.content.ContentValues();
            values.put("title", TextUtils.isEmpty(title) ? url : title);
            values.put("url", url);
            values.put("visited_at", visitedAt);
            db.insert("history", null, values);
        }

        List<HistoryItem> search(String query) {
            ArrayList<HistoryItem> result = new ArrayList<>();
            String filter = query == null ? "" : query.trim();
            String selection = filter.isEmpty() ? null : "title LIKE ? OR url LIKE ?";
            String[] args = filter.isEmpty() ? null : new String[]{"%" + filter + "%", "%" + filter + "%"};
            try (Cursor cursor = getReadableDatabase().query("history", new String[]{"id", "title", "url", "visited_at"}, selection, args, null, null, "visited_at DESC", "500")) {
                while (cursor.moveToNext()) {
                    HistoryItem item = new HistoryItem();
                    item.id = cursor.getLong(0);
                    item.title = cursor.getString(1);
                    item.url = cursor.getString(2);
                    item.visitedAt = cursor.getLong(3);
                    result.add(item);
                }
            }
            return result;
        }

        void delete(long id) { getWritableDatabase().delete("history", "id=?", new String[]{String.valueOf(id)}); }
        int deleteRange(long start, long end) {
            return getWritableDatabase().delete("history", "visited_at>=? AND visited_at<=?", new String[]{String.valueOf(start), String.valueOf(end)});
        }
        void clear() { getWritableDatabase().delete("history", null, null); }
    }
}
