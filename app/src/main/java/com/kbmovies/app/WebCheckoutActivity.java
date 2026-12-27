package com.kbmovies.app;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.HashSet;

/** Normal website checkout, sharing login cookies and exposing no Android JS interfaces. */
public final class WebCheckoutActivity extends Activity {
    private WebView paymentView;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String initial = getIntent().getStringExtra("url");
        if (!BuildConfig.WEB_CHECKOUT_ENABLED || !WebCheckoutRoutes.isInitialUrl(initial) ||
                !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            finish();
            return;
        }
        setResult(RESULT_OK);
        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().setNavigationBarColor(Color.WHITE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR |
                (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        if (Build.VERSION.SDK_INT >= 35) root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(8), dp(4), dp(8), dp(4));
        Button back = new Button(this); back.setText("Back"); back.setOnClickListener(v -> onBackPressed());
        toolbar.addView(back, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
        TextView title = new TextView(this); title.setText("Subscription checkout"); title.setTextColor(Color.rgb(0, 76, 63));
        title.setTextSize(16); title.setGravity(android.view.Gravity.CENTER);
        toolbar.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button close = new Button(this); close.setText("Done"); close.setOnClickListener(v -> finish());
        toolbar.addView(close, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
        root.addView(toolbar);
        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100); root.addView(progress, new LinearLayout.LayoutParams(-1, dp(3)));
        paymentView = new WebView(this);
        root.addView(paymentView, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        WebSettings settings = paymentView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(false);
        // Keep the reader's Android UA intact. This dedicated view requests the website checkout.
        settings.setUserAgentString(settings.getUserAgentString() + " KBMoviesWebCheckout/" + BuildConfig.VERSION_NAME);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(paymentView, true);
        String script = AppViewingPolicy.readAsset(this, "app-web-checkout.js");
        WebViewCompat.addDocumentStartJavaScript(paymentView, script, new HashSet<>(Arrays.asList(
                "https://kbmovies.ng", "https://www.kbmovies.ng")));
        paymentView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !canLoad(request.getUrl().toString());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) { return !canLoad(url); }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request.isForMainFrame() && !canLoad(request.getUrl().toString())) {
                    return new WebResourceResponse("text/plain", "UTF-8", 403, "Unavailable",
                            java.util.Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
                }
                return null;
            }
            @Override public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
                if (AppViewingPolicy.isSite(Uri.parse(url))) view.evaluateJavascript(script, null);
            }
        });
        paymentView.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int value) {
                progress.setProgress(value); progress.setVisibility(value == 100 ? View.GONE : View.VISIBLE);
            }
        });
        if (state == null || paymentView.restoreState(state) == null) paymentView.loadUrl(initial);
    }

    private static boolean canLoad(String url) { return "about:blank".equals(url) || WebCheckoutRoutes.isSecurePage(url); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    @Override public void onBackPressed() {
        if (paymentView != null && paymentView.canGoBack()) paymentView.goBack(); else finish();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state); if (paymentView != null) paymentView.saveState(state);
    }
    @Override protected void onDestroy() {
        CookieManager.getInstance().flush();
        if (paymentView != null) { paymentView.stopLoading(); paymentView.destroy(); }
        super.onDestroy();
    }
}
