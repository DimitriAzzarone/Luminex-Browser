package com.dimitriazzarone.luminex;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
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

import org.json.JSONObject;
import org.json.JSONTokener;

public class MainActivity extends Activity implements RemoteControl.Listener {

    private static final String HOME = "https://www.google.com/";

    private static final String READ_SCRIPT =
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

    private final Handler handler = new Handler(Looper.getMainLooper());

    private WebView webView;
    private FrameLayout webContainer;
    private EditText addressBar;
    private ProgressBar progressBar;
    private ToggleButton liteButton;
    private ToggleButton aiButton;
    private RemoteControl remote;
    private boolean pageLoading = false;
    private String lastUrl = HOME;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        remote = new RemoteControl(this, this);
        buildInterface();
        createWebView();

        Uri incoming = getIntent().getData();
        webView.loadUrl(incoming != null ? incoming.toString() : HOME);
    }

    private void buildInterface() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(7, 20, 38));

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(10, 8, 10, 8);

        addressBar = new EditText(this);
        addressBar.setSingleLine(true);
        addressBar.setHint("Cerca o digita un indirizzo");
        addressBar.setTextColor(Color.WHITE);
        addressBar.setHintTextColor(Color.LTGRAY);
        addressBar.setBackgroundColor(Color.rgb(24, 37, 65));
        addressBar.setPadding(18, 0, 18, 0);
        addressBar.setImeOptions(EditorInfo.IME_ACTION_GO);

        Button goButton = new Button(this);
        goButton.setText("VAI");

        topBar.addView(
                addressBar,
                new LinearLayout.LayoutParams(0, dp(52), 1)
        );

        LinearLayout.LayoutParams goParams =
                new LinearLayout.LayoutParams(dp(65), dp(52));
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

        liteButton = new ToggleButton(this);
        liteButton.setTextOff("LITE");
        liteButton.setTextOn("LITE ✓");

        bottomBar.addView(back, buttonParams());
        bottomBar.addView(forward, buttonParams());
        bottomBar.addView(home, buttonParams());
        bottomBar.addView(reload, buttonParams());
        bottomBar.addView(liteButton, buttonParams());

        aiButton = new ToggleButton(this);
        aiButton.setTextOff("AI");
        aiButton.setTextOn("AI ✓");
        bottomBar.addView(aiButton, buttonParams());

        root.addView(
                topBar,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                )
        );

        root.addView(
                progressBar,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(4)
                )
        );

        root.addView(
                webContainer,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        0,
                        1
                )
        );

        root.addView(
                bottomBar,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(62)
                )
        );

        setContentView(root);

        goButton.setOnClickListener(v -> navigate(addressBar.getText().toString()));

        addressBar.setOnEditorActionListener((v, actionId, event) -> {
            boolean enterPressed =
                    event != null &&
                    event.getKeyCode() == KeyEvent.KEYCODE_ENTER;

            if (actionId == EditorInfo.IME_ACTION_GO || enterPressed) {
                navigate(addressBar.getText().toString());
                return true;
            }

            return false;
        });

        back.setOnClickListener(v -> {
            if (webView.canGoBack()) {
                webView.goBack();
            }
        });

        forward.setOnClickListener(v -> {
            if (webView.canGoForward()) {
                webView.goForward();
            }
        });

        home.setOnClickListener(v -> webView.loadUrl(HOME));
        reload.setOnClickListener(v -> webView.reload());

        liteButton.setOnCheckedChangeListener(
                (buttonView, checked) -> applyLiteMode(checked)
        );

        aiButton.setOnClickListener(v -> {
            if (!aiButton.isChecked()) {
                setRemoteEnabled(false);
            } else if (!remote.isConfigured()) {
                aiButton.setChecked(false);
                showRemoteSettings();
            } else {
                setRemoteEnabled(true);
            }
        });

        aiButton.setOnLongClickListener(v -> {
            showRemoteSettings();
            return true;
        });
    }

    private void setRemoteEnabled(boolean enabled) {
        if (enabled) {
            if (liteButton.isChecked()) {
                liteButton.setChecked(false);
            }
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            remote.start();
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            remote.stop();
        }
        aiButton.setChecked(enabled);
    }

    private void showRemoteSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        final EditText urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setHint("https://luminex-ai-control....workers.dev");
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setText(remote.getBaseUrl());

        final EditText tokenInput = new EditText(this);
        tokenInput.setSingleLine(true);
        tokenInput.setHint(
                remote.isConfigured()
                        ? "Token salvato (lascia vuoto per tenerlo)"
                        : "Token dispositivo"
        );
        tokenInput.setInputType(
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
        );

        box.addView(urlInput);
        box.addView(tokenInput);

        new AlertDialog.Builder(this)
                .setTitle("Controllo AI")
                .setView(box)
                .setPositiveButton("Salva e attiva", (dialog, which) -> {
                    boolean saved = remote.save(
                            urlInput.getText().toString(),
                            tokenInput.getText().toString()
                    );
                    if (!saved) {
                        Toast.makeText(
                                this,
                                "Serve un indirizzo che inizia con https://",
                                Toast.LENGTH_LONG
                        ).show();
                    } else if (!remote.isConfigured()) {
                        Toast.makeText(
                                this,
                                "Inserisci anche il token",
                                Toast.LENGTH_LONG
                        ).show();
                    } else {
                        setRemoteEnabled(true);
                    }
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    @Override
    public void onStatus(String status) {
        Toast.makeText(this, "Luminex AI: " + status, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onCommand(JSONObject command) {
        if (webView == null) {
            return;
        }

        String action = command.optString("action");
        String url = command.optString("url", "");

        switch (action) {
            case "open":
                if (!url.isEmpty()) {
                    webView.loadUrl(url);
                }
                break;
            case "new-tab":
            case "home":
                webView.loadUrl(HOME);
                break;
            case "back":
                if (webView.canGoBack()) {
                    webView.goBack();
                }
                break;
            case "forward":
                if (webView.canGoForward()) {
                    webView.goForward();
                }
                break;
            case "reload":
                webView.reload();
                break;
            case "read":
                readPage(command.optString("id"), url);
                break;
            default:
                break;
        }
    }

    private void readPage(String id, String url) {
        if (id.isEmpty()) {
            return;
        }
        if (!webView.getSettings().getJavaScriptEnabled()) {
            sendReadError(id, "modalita' Lite attiva: JavaScript disattivato");
            return;
        }

        if (!url.isEmpty()) {
            pageLoading = true;
            webView.loadUrl(url);
        }
        readWhenReady(id, System.currentTimeMillis() + 20000);
    }

    private void readWhenReady(final String id, final long deadline) {
        if (webView == null) {
            sendReadError(id, "browser non disponibile");
            return;
        }

        if (pageLoading && System.currentTimeMillis() < deadline) {
            handler.postDelayed(() -> readWhenReady(id, deadline), 500);
            return;
        }

        handler.postDelayed(() -> extractPage(id), 1200);
    }

    private void extractPage(final String id) {
        if (webView == null) {
            sendReadError(id, "browser non disponibile");
            return;
        }

        webView.evaluateJavascript(READ_SCRIPT, value -> {
            try {
                Object parsed = new JSONTokener(value).nextValue();
                JSONObject page = new JSONObject(String.valueOf(parsed));
                page.put("id", id);
                page.put("ok", true);
                remote.sendResult(page);
            } catch (Exception exception) {
                sendReadError(id, "lettura non riuscita");
            }
        });
    }

    private void sendReadError(String id, String message) {
        try {
            JSONObject result = new JSONObject();
            result.put("id", id);
            result.put("ok", false);
            result.put("error", message);
            remote.sendResult(result);
        } catch (Exception ignored) {
            // il server rispondera' con il messaggio di mancata risposta
        }
    }

    private Button makeButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(22);
        return button;
    }

    private LinearLayout.LayoutParams buttonParams() {
        return new LinearLayout.LayoutParams(0, dp(62), 1);
    }

    private void createWebView() {
        if (webView != null) {
            webContainer.removeView(webView);
            webView.destroy();
        }

        webView = new WebView(getApplicationContext());

        webContainer.addView(
                webView,
                new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                )
        );

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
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
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, false);

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int progress) {
                progressBar.setProgress(progress);
                progressBar.setVisibility(
                        progress >= 100 ? View.GONE : View.VISIBLE
                );
            }
        });

        webView.setWebViewClient(new WebViewClient() {

            @Override
            public boolean shouldOverrideUrlLoading(
                    WebView view,
                    WebResourceRequest request
            ) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();

                if ("http".equalsIgnoreCase(scheme) ||
                        "https".equalsIgnoreCase(scheme)) {
                    return false;
                }

                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception exception) {
                    Toast.makeText(
                            MainActivity.this,
                            "Nessuna applicazione compatibile",
                            Toast.LENGTH_SHORT
                    ).show();
                }

                return true;
            }

            @Override
            public void onPageStarted(
                    WebView view,
                    String url,
                    android.graphics.Bitmap favicon
            ) {
                pageLoading = true;
                lastUrl = url;
                addressBar.setText(url);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageLoading = false;
                lastUrl = url;
                addressBar.setText(url);
            }

            @Override
            public boolean onRenderProcessGone(
                    WebView view,
                    RenderProcessGoneDetail detail
            ) {
                String restoreUrl = lastUrl;

                createWebView();
                liteButton.setChecked(true);
                applyLiteMode(true);
                webView.loadUrl(restoreUrl);

                Toast.makeText(
                        MainActivity.this,
                        "Memoria liberata: pagina ripristinata in modalità Lite",
                        Toast.LENGTH_LONG
                ).show();

                return true;
            }
        });
    }

    private void navigate(String input) {
        String value = input == null ? "" : input.trim();

        if (value.isEmpty()) {
            return;
        }

        if (value.startsWith("http://") || value.startsWith("https://")) {
            webView.loadUrl(value);
        } else if (!value.contains(" ") && value.contains(".")) {
            webView.loadUrl("https://" + value);
        } else {
            webView.loadUrl(
                    "https://www.google.com/search?q=" + Uri.encode(value)
            );
        }
    }

    private void applyLiteMode(boolean enabled) {
        if (webView == null) {
            return;
        }

        WebSettings settings = webView.getSettings();
        settings.setLoadsImagesAutomatically(!enabled);
        settings.setBlockNetworkImage(enabled);
        settings.setJavaScriptEnabled(!enabled);
        settings.setCacheMode(
                enabled
                        ? WebSettings.LOAD_CACHE_ELSE_NETWORK
                        : WebSettings.LOAD_DEFAULT
        );

        if (enabled) {
            webView.clearCache(false);
        }

        webView.reload();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);

        if (webView == null) {
            return;
        }

        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            webView.stopLoading();
            webView.clearCache(false);
        }

        if (level >= TRIM_MEMORY_RUNNING_CRITICAL) {
            liteButton.setChecked(true);
            applyLiteMode(true);
        }
    }

    @Override
    protected void onPause() {
        remote.stop();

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

        if (aiButton.isChecked()) {
            remote.start();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        remote.destroy();

        if (webView != null) {
            webContainer.removeView(webView);
            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.clearHistory();
            webView.removeAllViews();
            webView.destroy();
            webView = null;
        }

        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    private int dp(int value) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }
}
