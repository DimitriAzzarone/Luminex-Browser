package com.dimitriazzarone.luminex;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.autofill.AutofillManager;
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
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ToggleButton;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private static final String HOME = "https://www.google.com/";
    private static final int MAX_TABS = 10;
    private static final String PREFS = "luminex_prefs";
    private static final String PREF_THEME = "theme";
    private static final String THEME_LIGHT = "light";
    private static final String THEME_DARK = "dark";
    private static final String THEME_SYSTEM = "system";

    private final List<TabState> tabs = new ArrayList<>();

    private WebView webView;
    private FrameLayout webContainer;
    private EditText addressBar;
    private ProgressBar progressBar;
    private ToggleButton liteButton;
    private Button tabsButton;

    private int activeTabIndex = -1;
    private boolean liteMode = false;
    private String currentTheme = THEME_SYSTEM;

    private static class TabState {
        String title = "Nuova scheda";
        String url = HOME;
        Bundle webState;
        Bitmap preview;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        currentTheme = getSharedPreferences(PREFS, MODE_PRIVATE).getString(PREF_THEME, THEME_SYSTEM);
        buildInterface();

        Uri incoming = getIntent().getData();
        addTab(incoming != null ? incoming.toString() : HOME);
    }

    private void buildInterface() {
        boolean dark = isDarkTheme();
        int backgroundColor = dark ? Color.rgb(7, 20, 38) : Color.rgb(245, 247, 250);
        int barColor = dark ? Color.rgb(16, 29, 53) : Color.rgb(225, 230, 238);
        int fieldColor = dark ? Color.rgb(24, 37, 65) : Color.WHITE;
        int textColor = dark ? Color.WHITE : Color.rgb(25, 30, 40);
        int hintColor = dark ? Color.LTGRAY : Color.DKGRAY;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(backgroundColor);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(8), dp(6), dp(8), dp(6));

        addressBar = new EditText(this);
        addressBar.setSingleLine(true);
        addressBar.setHint("Cerca o digita un indirizzo");
        addressBar.setTextColor(textColor);
        addressBar.setHintTextColor(hintColor);
        addressBar.setBackgroundColor(fieldColor);
        addressBar.setPadding(dp(16), 0, dp(16), 0);
        addressBar.setImeOptions(EditorInfo.IME_ACTION_GO);

        Button goButton = new Button(this);
        goButton.setText("VAI");

        topBar.addView(addressBar, new LinearLayout.LayoutParams(0, dp(52), 1));
        LinearLayout.LayoutParams goParams = new LinearLayout.LayoutParams(dp(64), dp(52));
        goParams.setMargins(dp(6), 0, 0, 0);
        topBar.addView(goButton, goParams);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setVisibility(View.GONE);

        webContainer = new FrameLayout(this);

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER);
        bottomBar.setBackgroundColor(barColor);

        Button back = makeButton("‹");
        Button forward = makeButton("›");
        Button home = makeButton("⌂");
        Button reload = makeButton("↻");
        Button newTab = makeButton("+");
        tabsButton = makeButton("1");

        liteButton = new ToggleButton(this);
        liteButton.setTextOff("LITE");
        liteButton.setTextOn("LITE ✓");
        liteButton.setAllCaps(false);

        bottomBar.addView(back, buttonParams());
        bottomBar.addView(forward, buttonParams());
        bottomBar.addView(home, buttonParams());
        bottomBar.addView(reload, buttonParams());
        bottomBar.addView(newTab, buttonParams());
        bottomBar.addView(tabsButton, buttonParams());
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
            boolean enterPressed = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER;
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
        tabsButton.setOnClickListener(v -> showTabGrid());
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
            Toast.makeText(this, "Limite di " + MAX_TABS + " schede raggiunto", Toast.LENGTH_SHORT).show();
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
        boolean restored = tab.webState != null && webView.restoreState(tab.webState) != null;
        if (!restored) webView.loadUrl(tab.url == null ? HOME : tab.url);
        updateTabsButton();
    }

    private void closeTab(int index) {
        if (index < 0 || index >= tabs.size()) return;

        if (tabs.size() == 1) {
            TabState only = tabs.get(0);
            recyclePreview(only);
            only.title = "Nuova scheda";
            only.url = HOME;
            only.webState = null;
            activeTabIndex = 0;
            createWebView();
            webView.loadUrl(HOME);
            updateTabsButton();
            return;
        }

        recyclePreview(tabs.get(index));
        tabs.remove(index);

        if (index < activeTabIndex) {
            activeTabIndex--;
        } else if (index == activeTabIndex) {
            activeTabIndex = Math.min(index, tabs.size() - 1);
            TabState tab = tabs.get(activeTabIndex);
            createWebView();
            boolean restored = tab.webState != null && webView.restoreState(tab.webState) != null;
            if (!restored) webView.loadUrl(tab.url == null ? HOME : tab.url);
        }

        updateTabsButton();
    }

    private void showTabGrid() {
        if (tabs.isEmpty()) return;
        saveCurrentTab();

        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(12), dp(12));
        root.setBackgroundColor(Color.rgb(10, 20, 36));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("Schede aperte");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setPadding(dp(8), 0, 0, 0);

        Button add = new Button(this);
        add.setText("+");
        add.setTextSize(24);
        add.setAllCaps(false);

        header.addView(title, new LinearLayout.LayoutParams(0, dp(54), 1));
        header.addView(add, new LinearLayout.LayoutParams(dp(64), dp(54)));

        ScrollView scrollView = new ScrollView(this);
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(getResources().getConfiguration().screenWidthDp >= 700 ? 3 : 2);
        grid.setPadding(dp(4), dp(8), dp(4), dp(8));

        for (int i = 0; i < tabs.size(); i++) {
            grid.addView(createTabCard(dialog, i), makeGridParams());
        }

        scrollView.addView(grid);
        root.addView(header);
        root.addView(scrollView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        add.setOnClickListener(v -> {
            dialog.dismiss();
            addTab(HOME);
        });

        dialog.setContentView(root);
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            window.setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    private View createTabCard(Dialog dialog, int index) {
        TabState tab = tabs.get(index);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(8), dp(8), dp(8), dp(8));

        GradientDrawable background = new GradientDrawable();
        background.setColor(index == activeTabIndex ? Color.rgb(38, 65, 105) : Color.rgb(24, 37, 65));
        background.setCornerRadius(dp(14));
        background.setStroke(dp(1), Color.rgb(90, 120, 170));
        card.setBackground(background);

        LinearLayout cardHeader = new LinearLayout(this);
        cardHeader.setOrientation(LinearLayout.HORIZONTAL);
        cardHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(tab.title == null || tab.title.trim().isEmpty() ? "Scheda " + (index + 1) : tab.title);
        title.setTextColor(Color.WHITE);
        title.setSingleLine(true);
        title.setTextSize(15);
        title.setPadding(dp(4), 0, dp(4), 0);

        Button close = new Button(this);
        close.setText("×");
        close.setTextSize(20);
        close.setAllCaps(false);

        cardHeader.addView(title, new LinearLayout.LayoutParams(0, dp(44), 1));
        cardHeader.addView(close, new LinearLayout.LayoutParams(dp(48), dp(44)));

        ImageView preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setBackgroundColor(Color.rgb(235, 235, 235));
        if (tab.preview != null && !tab.preview.isRecycled()) {
            preview.setImageBitmap(tab.preview);
        } else {
            preview.setImageResource(android.R.drawable.ic_menu_view);
            preview.setScaleType(ImageView.ScaleType.CENTER);
        }

        TextView url = new TextView(this);
        url.setText(shortUrl(tab.url));
        url.setTextColor(Color.LTGRAY);
        url.setSingleLine(true);
        url.setTextSize(12);
        url.setPadding(dp(6), dp(6), dp(6), dp(4));

        card.addView(cardHeader);
        card.addView(preview, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(150)));
        card.addView(url);

        card.setOnClickListener(v -> {
            dialog.dismiss();
            switchToTab(index);
        });
        close.setOnClickListener(v -> {
            closeTab(index);
            dialog.dismiss();
            showTabGrid();
        });

        return card;
    }

    private GridLayout.LayoutParams makeGridParams() {
        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.width = 0;
        params.height = GridLayout.LayoutParams.WRAP_CONTENT;
        params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        params.setMargins(dp(6), dp(6), dp(6), dp(6));
        return params;
    }

    private String shortUrl(String value) {
        if (value == null || value.trim().isEmpty()) return HOME;
        return value.length() > 48 ? value.substring(0, 48) + "…" : value;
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
        capturePreview(tab);
    }

    private void capturePreview(TabState tab) {
        if (webView == null || webView.getWidth() <= 0 || webView.getHeight() <= 0) return;
        int width = Math.min(webView.getWidth(), dp(420));
        int height = Math.max(dp(160), width * 9 / 16);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565);
        Canvas canvas = new Canvas(bitmap);
        canvas.scale((float) width / webView.getWidth(), (float) height / webView.getHeight());
        webView.draw(canvas);
        recyclePreview(tab);
        tab.preview = bitmap;
    }

    private void recyclePreview(TabState tab) {
        if (tab.preview != null && !tab.preview.isRecycled()) tab.preview.recycle();
        tab.preview = null;
    }

    private void createWebView() {
        destroyCurrentWebView();

        webView = new WebView(this);
        webView.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES);
        webContainer.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(!liteMode);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSaveFormData(true);
        settings.setCacheMode(liteMode ? WebSettings.LOAD_CACHE_ELSE_NETWORK : WebSettings.LOAD_DEFAULT);
        settings.setLoadsImagesAutomatically(!liteMode);
        settings.setBlockNetworkImage(liteMode);

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, true);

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
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception exception) {
                    Toast.makeText(MainActivity.this, "Nessuna applicazione compatibile", Toast.LENGTH_SHORT).show();
                }
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                updateCurrentTabUrl(url);
                addressBar.setText(url);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                updateCurrentTabUrl(url);
                addressBar.setText(url);
                requestAutofill();
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                String restoreUrl = HOME;
                if (activeTabIndex >= 0 && activeTabIndex < tabs.size()) {
                    restoreUrl = tabs.get(activeTabIndex).url;
                    tabs.get(activeTabIndex).webState = null;
                }
                createWebView();
                webView.loadUrl(restoreUrl == null ? HOME : restoreUrl);
                Toast.makeText(MainActivity.this,
                        "Scheda ripristinata dopo un errore della pagina",
                        Toast.LENGTH_LONG).show();
                return true;
            }
        });
    }

    private void requestAutofill() {
        try {
            AutofillManager autofillManager = getSystemService(AutofillManager.class);
            if (autofillManager != null && webView != null) autofillManager.requestAutofill(webView);
        } catch (Exception ignored) {
        }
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
        settings.setCacheMode(enabled ? WebSettings.LOAD_CACHE_ELSE_NETWORK : WebSettings.LOAD_DEFAULT);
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
    }

    @Override
    protected void onPause() {
        saveCurrentTab();
        if (webView != null) {
            webView.onPause();
            webView.pauseTimers();
        }
        CookieManager.getInstance().flush();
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
        for (TabState tab : tabs) recyclePreview(tab);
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
    private boolean isDarkTheme() {
        if (THEME_DARK.equals(currentTheme)) return true;
        if (THEME_LIGHT.equals(currentTheme)) return false;
        int nightMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return nightMode == Configuration.UI_MODE_NIGHT_YES;
    }

}
