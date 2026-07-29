package com.dimitriazzarone.luminex;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Toast;
import android.widget.ToggleButton;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private static final String HOME = "https://www.google.com/";
    private static final int MAX_TABS = 10;

    private final List<TabState> tabs = new ArrayList<>();

    private WebView webView;
    private FrameLayout webContainer;
    private EditText addressBar;
    private ProgressBar progressBar;
    private ToggleButton liteButton;
    private Button tabsButton;

    private int activeTabIndex = -1;
    private boolean liteMode = false;

    private static class TabState {
        String title = "Nuova scheda";
        String url = HOME;
        Bundle webState;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildInterface();

        Uri incoming = getIntent().getData();
        String firstUrl = incoming != null ? incoming.toString() : HOME;
        addTab(firstUrl);
    }

    private void buildInterface() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(7, 20, 38));

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(8), dp(6), dp(8), dp(6));

        addressBar = new EditText(this);
        addressBar.setSingleLine(true);
        addressBar.setHint("Cerca o digita un indirizzo");
        addressBar.setTextColor(Color.WHITE);
        addressBar.setHintTextColor(Color.LTGRAY);
        addressBar.setBackgroundColor(Color.rgb(24, 37, 65));
        addressBar.setPadding(dp(16), 0, dp(16), 0);
        addressBar.setImeOptions(EditorInfo.IME_ACTION_GO);

        Button goButton = new Button(this);
        goButton.setText("VAI");

        topBar.addView(addressBar, new LinearLayout.LayoutParams(0, dp(52), 1));

        LinearLayout.LayoutParams goParams =
                new LinearLayout.LayoutParams(dp(64), dp(52));
        goParams.setMargins(dp(6), 0, 0, 0);
        topBar.addView(goButton, goParams);

        progressBar = new ProgressBar(
                this,
                null,
                android.R.attr.progressBarStyleHorizontal
        );
        progressBar.setMax(100);
        progressBar.setVisibility(View.GONE);

        webContainer = new FrameLayout(this);

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER);
        bottomBar.setBackgroundColor(Color.rgb(16, 29, 53));

        Button back = makeButton("‹");
        Button forward = makeButton("›");
        Button home = makeButton("⌂");
        Button reload = makeButton("↻");
        Button newTab = makeButton("+");
        tabsButton = makeButton("1");
        Button closeTab = makeButton("×");

        liteButton = new ToggleButton(this);
        liteButton.setTextOff("LITE");
        liteButton.setTextOn("LITE ✓");

        bottomBar.addView(back, buttonParams());
        bottomBar.addView(forward, buttonParams());
        bottomBar.addView(home, buttonParams());
        bottomBar.addView(reload, buttonParams());
        bottomBar.addView(newTab, buttonParams());
        bottomBar.addView(tabsButton, buttonParams());
        bottomBar.addView(closeTab, buttonParams());
        bottomBar.addView(liteButton, buttonParams());

        root.addView(topBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(progressBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(4)));
        root.addView(webContainer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(bottomBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(62)));

        setContentView(root);

        goButton.setOnClickListener(v -> navigate(addressBar.getText().toString()));

        addressBar.setOnEditorActionListener((v, actionId, event) -> {
            boolean enterPressed = event != null
                    && event.getKeyCode() == KeyEvent.KEYCODE_ENTER;
            if (actionId == EditorInfo.IME_ACTION_GO || enterPressed) {
                navigate(addressBar.getText().toString());
                return true;
            }
            return false;
        });

        back.setOnClickListener(v -> {
            if (webView != null && webView.canGoBack()) webView.goBack();
        });
        forward.setOnClickListener(v -> {
            if (webView != null && webView.canGoForward()) webView.goForward();
        });
        home.setOnClickListener(v -> {
            if (webView != null) webView.loadUrl(HOME);
        });
        reload.setOnClickListener(v -> {
            if (webView != null) webView.reload();
        });
        newTab.setOnClickListener(v -> addTab(HOME));
        tabsButton.setOnClickListener(v -> showTabChooser());
        closeTab.setOnClickListener(v -> closeCurrentTab());
        liteButton.setOnCheckedChangeListener((buttonView, checked) -> {
            liteMode = checked;
            applyLiteMode(checked, true);
        });
    }

    private Button makeButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(20);
        button.setAllCaps(false);
        return button;
    }

    private LinearLayout.LayoutParams buttonParams() {
        return new LinearLayout.LayoutParams(0, dp(62), 1);
    }

    private void addTab(String initialUrl) {
        if (tabs.size() >= MAX_TABS) {
            Toast.makeText(this, "Limite di " + MAX_TABS + " schede raggiunto",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        saveCurrentTab();
        TabState tab = new TabState();
        tab.url = initialUrl == null || initialUrl.trim().isEmpty() ? HOME : initialUrl;
        tabs.add(tab);
        activeTabIndex = tabs.size() - 1;
        createWebView();
        webView.loadUrl(tab.url);
        updateTabsButton();
    }

    private void switchToTab(int index) {
        if (index < 0 || index >= tabs.size() || index == activeTabIndex) return;
        saveCurrentTab();
        activeTabIndex = index;
        TabState tab = tabs.get(activeTabIndex);
        createWebView();
        boolean restored = tab.webState != null
                && webView.restoreState(tab.webState) != null;
        if (!restored) webView.loadUrl(tab.url == null ? HOME : tab.url);
        updateTabsButton();
    }

    private void closeCurrentTab() {
        if (tabs.isEmpty() || activeTabIndex < 0) return;
        if (tabs.size() == 1) {
            TabState tab = tabs.get(0);
            tab.title = "Nuova scheda";
            tab.url = HOME;
            tab.webState = null;
            createWebView();
            webView.loadUrl(HOME);
            updateTabsButton();
            return;
        }
        tabs.remove(activeTabIndex);
        activeTabIndex = Math.min(activeTabIndex, tabs.size() - 1);
        TabState tab = tabs.get(activeTabIndex);
        createWebView();
        boolean restored = tab.webState != null
                && webView.restoreState(tab.webState) != null;
        if (!restored) webView.loadUrl(tab.url == null ? HOME : tab.url);
        updateTabsButton();
    }

    private void showTabChooser() {
        if (tabs.isEmpty()) return;
        saveCurrentTab();
        String[] labels = new String[tabs.size()];
        for (int i = 0; i < tabs.size(); i++) {
            TabState tab = tabs.get(i);
            String title = tab.title == null || tab.title.trim().isEmpty()
                    ? "Scheda " + (i + 1) : tab.title;
            labels[i] = (i == activeTabIndex ? "✓ " : "") + title;
        }
        new AlertDialog.Builder(this)
                .setTitle("Schede aperte")
                .setItems(labels, (dialog, which) -> switchToTab(which))
                .setNegativeButton("Annulla", null)
                .show();
    }

    private void saveCurrentTab() {
        if (webView == null || activeTabIndex < 0 || activeTabIndex >= tabs.size()) return;
        TabState tab = tabs.get(activeTabIndex);
        String url = webView.getUrl();
        String title = webView.getTitle();
        if (url != null && !url.trim().isEmpty()) tab.url = url;
        if (title != null && !title.trim().isEmpty()) tab.title = title;
        Bundle state = new Bundle();
        webView.saveState(state);
        tab.webState = state;
    }

    private void createWebView() {
        destroyCurrentWebView();
        webView = new WebView(this);
        webContainer.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(!liteMode);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setCacheMode(liteMode
                ? WebSettings.LOAD_CACHE_ELSE_NETWORK
                : WebSettings.LOAD_DEFAULT);
        settings.setLoadsImagesAutomatically(!liteMode);
        settings.setBlockNetworkImage(liteMode);

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, false);

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int progress) {
                progressBar.setProgress(progress);
                progressBar.setVisibility(progress >= 100 ? View.GONE : View.VISIBLE);
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                if (activeTabIndex >= 0 && activeTabIndex < tabs.size()
                        && title != null && !title.trim().isEmpty()) {
                    tabs.get(activeTabIndex).title = title;
                }
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view,
                                                    WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if ("http".equalsIgnoreCase(scheme)
                        || "https".equalsIgnoreCase(scheme)) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception exception) {
                    Toast.makeText(MainActivity.this,
                            "Nessuna applicazione compatibile",
                            Toast.LENGTH_SHORT).show();
                }
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url,
                                      android.graphics.Bitmap favicon) {
                updateCurrentTabUrl(url);
                addressBar.setText(url);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                updateCurrentTabUrl(url);
                addressBar.setText(url);
            }

            @Override
            public boolean onRenderProcessGone(WebView view,
                                               RenderProcessGoneDetail detail) {
                String restoreUrl = HOME;
                if (activeTabIndex >= 0 && activeTabIndex < tabs.size()) {
                    restoreUrl = tabs.get(activeTabIndex).url;
                    tabs.get(activeTabIndex).webState = null;
                }
                liteMode = true;
                liteButton.setChecked(true);
                createWebView();
                webView.loadUrl(restoreUrl == null ? HOME : restoreUrl);
                Toast.makeText(MainActivity.this,
                        "Memoria liberata: scheda ripristinata in modalità Lite",
                        Toast.LENGTH_LONG).show();
                return true;
            }
        });
    }

    private void updateCurrentTabUrl(String url) {
        if (activeTabIndex >= 0 && activeTabIndex < tabs.size()
                && url != null && !url.trim().isEmpty()) {
            tabs.get(activeTabIndex).url = url;
        }
    }

    private void updateTabsButton() {
        if (tabsButton != null) tabsButton.setText(String.valueOf(Math.max(1, tabs.size())));
    }

    private void navigate(String input) {
        if (webView == null) return;
        String value = input == null ? "" : input.trim();
        if (value.isEmpty()) return;
        if (value.startsWith("http://") || value.startsWith("https://")) {
            webView.loadUrl(value);
        } else if (!value.contains(" ") && value.contains(".")) {
            webView.loadUrl("https://" + value);
        } else {
            webView.loadUrl("https://www.google.com/search?q=" + Uri.encode(value));
        }
    }

    private void applyLiteMode(boolean enabled, boolean reload) {
        if (webView == null) return;
        WebSettings settings = webView.getSettings();
        settings.setLoadsImagesAutomatically(!enabled);
        settings.setBlockNetworkImage(enabled);
        settings.setJavaScriptEnabled(!enabled);
        settings.setCacheMode(enabled
                ? WebSettings.LOAD_CACHE_ELSE_NETWORK
                : WebSettings.LOAD_DEFAULT);
        if (enabled) webView.clearCache(false);
        if (reload) webView.reload();
    }

    private void destroyCurrentWebView() {
        if (webView == null) return;
        webContainer.removeView(webView);
        webView.stopLoading();
        webView.loadUrl("about:blank");
        webView.removeAllViews();
        webView.destroy();
        webView = null;
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (webView == null) return;
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            saveCurrentTab();
            webView.stopLoading();
            webView.clearCache(false);
        }
        if (level >= TRIM_MEMORY_RUNNING_CRITICAL) {
            liteMode = true;
            liteButton.setChecked(true);
            applyLiteMode(true, true);
        }
    }

    @Override
    protected void onPause() {
        saveCurrentTab();
        if (webView != null) {
            webView.onPause();
            webView.pauseTimers();
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
            webView.resumeTimers();
        }
    }

    @Override
    protected void onDestroy() {
        saveCurrentTab();
        destroyCurrentWebView();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    private int dp(int value) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }
}
