package com.kbmovies.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.res.ColorStateList;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.gms.ads.MobileAds;
import com.google.firebase.messaging.FirebaseMessaging;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final String TAG = "KBMoviesMain";
    private static final int REQ_POST_NOTIFICATIONS = 701;
    private static final int REQ_FILE_CHOOSER = 702;
    private static final int REQ_WEB_CHECKOUT = 703;
    private static final String HOME_URL = "https://kbmovies.ng/?source=android_app";
    private static final String SITE_ORIGIN = "https://kbmovies.ng/";

    private WebView webView;
    private SwipeRefreshLayout swipeRefreshLayout;
    private ValueCallback<Uri[]> filePathCallback;
    private ProgressBar topProgressBar;
    private ProgressBar splashProgressBar;
    private TextView splashProgressText;
    private FrameLayout splashOverlay;
    private FrameLayout rootLayout;
    private View customFullscreenView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private int originalSystemUiVisibility;
    private int originalOrientation;
    private boolean firstPageLoaded = false;
    private boolean offlineToastShown = false;
    private RewardedAdsBridge rewardedAdsBridge;
    private AppViewingPolicy viewingPolicy;
    private boolean webCheckoutOpen;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureSystemBars();
        createNotificationChannel();
        MobileAds.initialize(this, initializationStatus -> Log.d(TAG, "Google Mobile Ads initialized"));
        setupWebView();
        if (!viewingPolicy.isReady()) {
            new AlertDialog.Builder(this)
                    .setTitle("Update Android System WebView")
                    .setMessage("Update Android System WebView in Google Play, then reopen KB Movies.")
                    .setPositiveButton("Update WebView", (dialog, which) -> {
                        try {
                            Intent update = new Intent(Intent.ACTION_VIEW,
                                    Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.webview"));
                            update.setPackage("com.android.vending");
                            startActivity(update);
                        } catch (Exception ignored) {
                            Toast.makeText(this, "Open Google Play and update Android System WebView.", Toast.LENGTH_LONG).show();
                        }
                        finish();
                    })
                    .setNegativeButton("Close", (dialog, which) -> finish())
                    .setCancelable(false).show();
            return;
        }
        requestNotificationPermissionIfNeeded();
        registerNativeToken();

        String url = getLaunchUrl();
        loadAppPage(url);
    }

    private void loadAppPage(String url) {
        Uri uri = Uri.parse(url);
        if (AppViewingPolicy.isWebCheckout(uri)) {
            webView.loadUrl(HOME_URL);
            openWebCheckout(uri);
        } else {
            webView.loadUrl(AppViewingPolicy.blocksNavigation(uri) ? HOME_URL : url);
        }
    }

    private void openWebCheckout(Uri uri) {
        if (webCheckoutOpen || !AppViewingPolicy.isWebCheckout(uri)) return;
        webCheckoutOpen = true;
        hideFullscreenCustomView();
        CookieManager.getInstance().flush();
        if (webView != null) {
            webView.evaluateJavascript("document.querySelectorAll('video').forEach(function(v){v.pause();});", null);
        }
        try {
            Intent checkout = new Intent(this, WebCheckoutActivity.class);
            checkout.putExtra("url", uri.toString());
            startActivityForResult(checkout, REQ_WEB_CHECKOUT);
        } catch (Exception error) {
            webCheckoutOpen = false;
            if (webView != null) webView.evaluateJavascript("window.dispatchEvent(new Event('kb-web-checkout-return'));", null);
            Toast.makeText(this, "Could not open checkout. Please try again.", Toast.LENGTH_LONG).show();
        }
    }

    private String getLaunchUrl() {
        Intent intent = getIntent();
        if (intent != null) {
            Uri data = intent.getData();
            if (data != null && ("https".equals(data.getScheme()) || "http".equals(data.getScheme()))) {
                return data.toString();
            }
            String extra = intent.getStringExtra("url");
            if (extra != null && extra.startsWith("http")) return extra;
            extra = intent.getStringExtra("open_url");
            if (extra != null && extra.startsWith("http")) return extra;
            extra = intent.getStringExtra("gcm.notification.link");
            if (extra != null && extra.startsWith("http")) return extra;
        }
        return HOME_URL;
    }

    private void configureSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(Color.WHITE);
            getWindow().setNavigationBarColor(Color.WHITE);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    private void applySafeAreaForCameraCutout(View root) {
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                int top = insets.getSystemWindowInsetTop();
                int bottom = insets.getSystemWindowInsetBottom();
                int left = insets.getSystemWindowInsetLeft();
                int right = insets.getSystemWindowInsetRight();
                view.setPadding(left, top, right, bottom);
                return insets;
            });
            root.post(root::requestApplyInsets);
        }
    }

    private void setupWebView() {
        FrameLayout root = new FrameLayout(this);
        rootLayout = root;
        root.setBackgroundColor(Color.WHITE);
        applySafeAreaForCameraCutout(root);

        swipeRefreshLayout = new SwipeRefreshLayout(this);
        webView = new WebView(this);
        swipeRefreshLayout.addView(webView, new SwipeRefreshLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        root.addView(swipeRefreshLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        topProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        topProgressBar.setMax(100);
        topProgressBar.setProgress(0);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            topProgressBar.setProgressTintList(ColorStateList.valueOf(Color.rgb(0, 76, 63)));
        }
        topProgressBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams topParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(3)
        );
        topParams.gravity = Gravity.TOP;
        root.addView(topProgressBar, topParams);

        splashOverlay = new FrameLayout(this);
        splashOverlay.setBackgroundColor(Color.WHITE);
        FrameLayout.LayoutParams splashParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        );

        LinearLayout splashContent = new LinearLayout(this);
        splashContent.setOrientation(LinearLayout.VERTICAL);
        splashContent.setGravity(Gravity.CENTER);
        splashContent.setPadding(dp(24), dp(24), dp(24), dp(24));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo_splash);
        logo.setAdjustViewBounds(true);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        logoParams.width = dp(156);
        logoParams.height = dp(156);
        logoParams.bottomMargin = dp(10);
        splashContent.addView(logo, logoParams);

        TextView splashTagline = new TextView(this);
        splashTagline.setText("Hausa Entertainment");
        splashTagline.setTextColor(Color.rgb(0, 76, 63));
        splashTagline.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        splashTagline.setGravity(Gravity.CENTER);
        splashTagline.setLetterSpacing(0.04f);
        splashTagline.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams taglineParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        taglineParams.bottomMargin = dp(24);
        splashContent.addView(splashTagline, taglineParams);

        splashProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        splashProgressBar.setMax(100);
        splashProgressBar.setProgress(8);
        splashProgressBar.setIndeterminate(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            splashProgressBar.setProgressTintList(ColorStateList.valueOf(Color.rgb(0, 76, 63)));
        }
        LinearLayout.LayoutParams splashBarParams = new LinearLayout.LayoutParams(
                dp(220),
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        splashContent.addView(splashProgressBar, splashBarParams);

        splashProgressText = new TextView(this);
        splashProgressText.setText("8%");
        splashProgressText.setTextColor(Color.rgb(0, 76, 63));
        splashProgressText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        splashProgressText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams splashTextParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        splashTextParams.topMargin = dp(10);
        splashContent.addView(splashProgressText, splashTextParams);

        FrameLayout.LayoutParams splashContentParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
        );
        splashOverlay.addView(splashContent, splashContentParams);
        root.addView(splashOverlay, splashParams);

        setContentView(root);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setLoadsImagesAutomatically(true);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        updateCacheMode();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        }
        CookieManager.getInstance().setAcceptCookie(true);

        String ua = settings.getUserAgentString();
        settings.setUserAgentString(ua + " KBMoviesAndroid/" + BuildConfig.VERSION_NAME);

        webView.setBackgroundColor(Color.WHITE);
        webView.addJavascriptInterface(new MovieDownloadBridge(), "KBMoviesAndroidBridge");
        rewardedAdsBridge = new RewardedAdsBridge(this, webView);
        webView.addJavascriptInterface(rewardedAdsBridge, "KBRewardedAdsNative");
        viewingPolicy = new AppViewingPolicy(this, webView);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && request != null) {
                    return handleUrl(request.getUrl());
                }
                return false;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(Uri.parse(url));
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (AppViewingPolicy.blocksNavigation(Uri.parse(url))) {
                    view.stopLoading();
                    view.loadUrl(HOME_URL);
                    return;
                }
                viewingPolicy.apply(view);
                updateCacheMode();
                topProgressBar.setVisibility(View.VISIBLE);
                if (!firstPageLoaded) {
                    splashOverlay.setVisibility(View.VISIBLE);
                }
                super.onPageStarted(view, url, favicon);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                viewingPolicy.apply(view);
                swipeRefreshLayout.setRefreshing(false);
                injectDownloadClickInterceptor(view);
                maybeHideSplash();
                super.onPageFinished(view, url);
            }

            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request != null) {
                    if (AppViewingPolicy.blocks(request.getUrl()) ||
                            (request.isForMainFrame() && AppViewingPolicy.blocksNavigation(request.getUrl()))) {
                        return AppViewingPolicy.blockedResponse();
                    }
                }
                return super.shouldInterceptRequest(view, request);
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                topProgressBar.setProgress(newProgress);
                splashProgressBar.setProgress(Math.max(8, newProgress));
                splashProgressText.setText(Math.max(8, newProgress) + "%");
                if (newProgress >= 100) {
                    topProgressBar.setVisibility(View.GONE);
                    maybeHideSplash();
                } else {
                    topProgressBar.setVisibility(View.VISIBLE);
                }
                super.onProgressChanged(view, newProgress);
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customFullscreenView != null) {
                    callback.onCustomViewHidden();
                    return;
                }

                customFullscreenView = view;
                customViewCallback = callback;
                originalSystemUiVisibility = getWindow().getDecorView().getSystemUiVisibility();
                originalOrientation = getRequestedOrientation();

                swipeRefreshLayout.setVisibility(View.GONE);
                topProgressBar.setVisibility(View.GONE);
                splashOverlay.setVisibility(View.GONE);

                FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                );
                params.gravity = Gravity.CENTER;
                rootLayout.addView(customFullscreenView, params);
                rootLayout.setBackgroundColor(Color.BLACK);

                getWindow().getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                );

                try {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                } catch (Exception ignored) {}
            }

            @Override
            public void onHideCustomView() {
                hideFullscreenCustomView();
            }

            @Override
            public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback, FileChooserParams fileChooserParams) {
                if (MainActivity.this.filePathCallback != null) {
                    MainActivity.this.filePathCallback.onReceiveValue(null);
                }
                MainActivity.this.filePathCallback = filePathCallback;
                try {
                    Intent intent = fileChooserParams.createIntent();
                    startActivityForResult(intent, REQ_FILE_CHOOSER);
                    return true;
                } catch (Exception e) {
                    MainActivity.this.filePathCallback = null;
                    Toast.makeText(MainActivity.this, "Cannot open file picker", Toast.LENGTH_SHORT).show();
                    return false;
                }
            }
        });

        webView.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition, String mimeType, long contentLength) {
                startDownload(url, userAgent, contentDisposition, mimeType,
                        webView != null ? webView.getTitle() : "");
            }
        });

        swipeRefreshLayout.setOnRefreshListener(() -> webView.reload());
    }

    private void hideFullscreenCustomView() {
        if (customFullscreenView == null) return;

        try {
            rootLayout.removeView(customFullscreenView);
        } catch (Exception ignored) {}

        customFullscreenView = null;
        rootLayout.setBackgroundColor(Color.WHITE);
        swipeRefreshLayout.setVisibility(View.VISIBLE);

        getWindow().getDecorView().setSystemUiVisibility(originalSystemUiVisibility);
        try {
            setRequestedOrientation(originalOrientation);
        } catch (Exception ignored) {}

        if (customViewCallback != null) {
            customViewCallback.onCustomViewHidden();
            customViewCallback = null;
        }
    }

    private void maybeHideSplash() {
        if (webView.getProgress() >= 100) {
            firstPageLoaded = true;
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                splashOverlay.setVisibility(View.GONE);
                topProgressBar.setVisibility(View.GONE);
            }, 180);
        }
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                getResources().getDisplayMetrics()
        );
    }

    private void updateCacheMode() {
        if (webView == null) return;
        WebSettings settings = webView.getSettings();
        if (isNetworkAvailable()) {
            settings.setCacheMode(WebSettings.LOAD_DEFAULT);
            offlineToastShown = false;
        } else {
            settings.setCacheMode(WebSettings.LOAD_CACHE_ELSE_NETWORK);
            if (!offlineToastShown) {
                offlineToastShown = true;
                Toast.makeText(this, "Offline mode: loading saved pages", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private boolean isNetworkAvailable() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        NetworkInfo networkInfo = cm.getActiveNetworkInfo();
        return networkInfo != null && networkInfo.isConnected();
    }


    private class MovieDownloadBridge {
        @JavascriptInterface
        public void openSubscriptionCheckout() {
            runOnUiThread(() -> {
                if (webView != null && AppViewingPolicy.isSite(Uri.parse(webView.getUrl() == null ? "" : webView.getUrl()))) {
                    openWebCheckout(Uri.parse(SITE_ORIGIN + "subscribe/"));
                }
            });
        }

        @JavascriptInterface
        public void startMovieDownload(final String url, final String movieTitle) {
            if (url == null || url.trim().isEmpty()) return;
            runOnUiThread(() -> startDownload(
                    url,
                    webView != null ? webView.getSettings().getUserAgentString() : "KBMoviesAndroid/" + BuildConfig.VERSION_NAME,
                    "attachment",
                    guessMimeTypeFromUrl(url),
                    movieTitle
            ));
        }
    }

    private void injectDownloadClickInterceptor(WebView view) {
        if (view == null) return;
        String js = "(function(){"
                + "if(window.__kb_movies_download_interceptor_v1)return;"
                + "window.__kb_movies_download_interceptor_v1=true;"
                + "function isDownloadLink(a){"
                + "if(!a||!a.href)return false;"
                + "var h=String(a.href);"
                + "var c=(a.className||'').toString();"
                + "return a.hasAttribute('download')"
                + "|| c.indexOf('mkmc-theme-download-button')!==-1"
                + "|| c.indexOf('mk-watch-white__download')!==-1"
                + "|| c.indexOf('mkmc-watch-download')!==-1"
                + "|| c.indexOf('mkmc-download-button')!==-1"
                + "|| h.indexOf('mkmc_download_movie')!==-1"
                + "|| h.indexOf('action=mkmc_download_movie')!==-1"
                + "|| h.indexOf('response-content-disposition=')!==-1;"
                + "}"
                + "function text(el){return el&&el.textContent?el.textContent.trim():'';}"
                + "function movieTitle(a){"
                + "var v=a.getAttribute('download')||a.getAttribute('data-filename')||a.getAttribute('data-movie-title')||a.getAttribute('data-title')||'';"
                + "if(v&&v.toLowerCase()!=='download')return v;"
                + "var card=a.closest&&a.closest('article,.movie,.movie-card,.mkmc-movie-card,.post,.entry,.mk-watch-white');"
                + "var n=card&&card.querySelector('.movie-title,.entry-title,.mkmc-title,.mk-watch-white__title,h1,h2,h3');"
                + "v=text(n);if(v)return v;"
                + "return text(document.querySelector('.mk-watch-white__title,.mkmc-watch-title,.entry-title,h1'))||document.title||'KB Movies movie';"
                + "}"
                + "document.addEventListener('click',function(e){"
                + "var a=e.target&&e.target.closest?e.target.closest('a'):null;"
                + "if(!isDownloadLink(a))return;"
                + "e.preventDefault();e.stopPropagation();"
                + "try{window.KBMoviesAndroidBridge.startMovieDownload(a.href,movieTitle(a));}catch(err){window.location.href=a.href;}"
                + "},true);"
                + "})();";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            view.evaluateJavascript(js, null);
        } else {
            view.loadUrl("javascript:" + js);
        }
    }

    private boolean isMovieDownloadUrl(Uri uri) {
        if (uri == null) return false;
        String url = uri.toString().toLowerCase(Locale.US);
        return url.contains("action=mkmc_download_movie")
                || url.contains("mkmc_download_movie")
                || url.contains("response-content-disposition=")
                || url.contains("download=");
    }

    private boolean isLikelyMovieFileUrl(Uri uri) {
        if (uri == null) return false;
        String url = uri.toString().toLowerCase(Locale.US);
        String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.US);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.US);

        boolean movieExtension = path.endsWith(".mp4")
                || path.endsWith(".mkv")
                || path.endsWith(".avi")
                || path.endsWith(".mov")
                || path.endsWith(".webm")
                || path.endsWith(".m4v")
                || path.endsWith(".3gp");

        boolean storageHost = host.contains("r2.dev")
                || host.contains("r2.cloudflarestorage.com")
                || host.contains("cloudflare")
                || host.contains("cdn")
                || host.contains("storage")
                || host.contains("amazonaws.com");

        return movieExtension || (storageHost && (url.contains(".mp4") || url.contains(".mkv") || url.contains(".webm") || url.contains("download")));
    }

    private boolean handleUrl(Uri uri) {
        if (uri == null) return false;
        if (AppViewingPolicy.isWebCheckout(uri)) {
            openWebCheckout(uri);
            return true;
        }
        if (AppViewingPolicy.blocks(uri)) return true;
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null) return false;

        if (!AppViewingPolicy.isPlayStore(uri) && ("http".equals(scheme) || "https".equals(scheme))) {
            if (isMovieDownloadUrl(uri) || isLikelyMovieFileUrl(uri)) {
                startDownload(
                        uri.toString(),
                webView != null ? webView.getSettings().getUserAgentString() : "KBMoviesAndroid/" + BuildConfig.VERSION_NAME,
                        "attachment",
                        guessMimeTypeFromUrl(uri.toString()),
                        webView != null ? webView.getTitle() : ""
                );
                return true;
            }
            // Only first-party pages can open inside this app.
            return AppViewingPolicy.blocksNavigation(uri);
        }

        if (AppViewingPolicy.isPlayStore(uri)) {
            try {
                Intent store = new Intent(Intent.ACTION_VIEW, uri);
                store.setPackage("com.android.vending");
                startActivity(store);
            } catch (Exception ignored) {
                Toast.makeText(this, "Open Google Play Store to update KB Movies.", Toast.LENGTH_SHORT).show();
            }
        }
        return true;
    }

    private String guessMimeTypeFromUrl(String url) {
        if (url == null) return "application/octet-stream";
        String lower = url.toLowerCase(Locale.US);
        if (lower.contains(".mp4")) return "video/mp4";
        if (lower.contains(".mkv")) return "video/x-matroska";
        if (lower.contains(".webm")) return "video/webm";
        if (lower.contains(".m4v")) return "video/x-m4v";
        if (lower.contains(".mov")) return "video/quicktime";
        if (lower.contains(".avi")) return "video/x-msvideo";
        if (lower.contains(".3gp")) return "video/3gpp";
        return "application/octet-stream";
    }

    private String cleanDownloadFilename(String url, String contentDisposition, String mimeType, String requestedTitle) {
        String filename = requestedTitle == null ? "" : requestedTitle.trim();
        filename = filename.replaceAll("(?i)\\s*[|–—-]\\s*KB\\s*Movies.*$", "").trim();
        if (filename.equalsIgnoreCase("KB Movies") || filename.equalsIgnoreCase("download")) filename = "";
        if (!filename.isEmpty()) filename = filename.replaceAll("[\\\\/:*?\"<>|]", "-");
        if (filename.isEmpty()) filename = URLUtil.guessFileName(url, contentDisposition, mimeType);
        if (filename != null) filename = filename.trim();

        if (filename == null
                || filename.isEmpty()
                || filename.equalsIgnoreCase("admin-post.php")
                || filename.equalsIgnoreCase("download")
                || filename.toLowerCase(Locale.US).endsWith(".bin")) {
            try {
                Uri uri = Uri.parse(url);
                String downloadName = uri.getQueryParameter("download");
                if (downloadName != null && downloadName.trim().length() > 2) {
                    filename = downloadName.trim();
                }
            } catch (Exception ignored) {}
        }

        if (filename == null || filename.trim().isEmpty() || filename.equalsIgnoreCase("admin-post.php")) {
            String ext = ".mp4";
            String safeUrl = url == null ? "" : url.toLowerCase(Locale.US);
            if (safeUrl.contains(".mkv")) ext = ".mkv";
            else if (safeUrl.contains(".webm")) ext = ".webm";
            else if (safeUrl.contains(".m4v")) ext = ".m4v";
            else if (safeUrl.contains(".mov")) ext = ".mov";
            else if (safeUrl.contains(".avi")) ext = ".avi";
            else if (safeUrl.contains(".3gp")) ext = ".3gp";
            filename = "KB-Movies-" + System.currentTimeMillis() + ext;
        }

        filename = filename.replaceAll("[\\\\/:*?\"<>|]", "-");
        if (!filename.contains(".")) filename = filename + ".mp4";
        return filename;
    }

    private void startDownload(String url, String userAgent, String contentDisposition, String mimeType, String requestedTitle) {
        if (url == null || url.trim().isEmpty()) {
            Toast.makeText(this, "Download link is empty", Toast.LENGTH_SHORT).show();
            return;
        }

        final String originalUrl = url.trim();
        if (!"https".equalsIgnoreCase(Uri.parse(originalUrl).getScheme()) || AppViewingPolicy.blocks(Uri.parse(originalUrl))) {
            Toast.makeText(this, "This download is not available for your account.", Toast.LENGTH_SHORT).show();
            return;
        }
        final String safeUserAgent = userAgent != null ? userAgent : ("KBMoviesAndroid/" + BuildConfig.VERSION_NAME);
        CookieManager.getInstance().flush();
        String currentCookies = CookieManager.getInstance().getCookie(originalUrl);
        if (currentCookies == null || currentCookies.trim().isEmpty()) {
            currentCookies = CookieManager.getInstance().getCookie(SITE_ORIGIN);
        }
        final String authCookies = currentCookies;
        Toast.makeText(this, "Preparing download…", Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            String resolvedUrl = resolveDownloadRedirect(originalUrl, safeUserAgent, authCookies);
            final String destination = resolvedUrl != null && !resolvedUrl.trim().isEmpty() ? resolvedUrl : originalUrl;
            runOnUiThread(() -> {
                if (!"https".equalsIgnoreCase(Uri.parse(destination).getScheme()) || AppViewingPolicy.blocks(Uri.parse(destination))) {
                    Toast.makeText(this, "This download is not available for your account.", Toast.LENGTH_SHORT).show();
                    return;
                }
                enqueueDownload(destination, safeUserAgent, contentDisposition, mimeType, requestedTitle);
            });
        }, "kb-download-resolver").start();
    }

    private String resolveDownloadRedirect(String originalUrl, String userAgent, String authCookies) {
        Uri original = Uri.parse(originalUrl);
        String host = original.getHost() == null ? "" : original.getHost().toLowerCase(Locale.US);
        boolean needsAuthorizationRedirect = host.equals("kbmovies.ng")
                || host.equals("www.kbmovies.ng")
                || originalUrl.contains("mkmc_download_movie");

        if (!needsAuthorizationRedirect) return originalUrl;

        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(originalUrl).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setRequestProperty("User-Agent", userAgent);
            connection.setRequestProperty("Accept", "video/*,application/octet-stream,*/*");

            if (authCookies != null && !authCookies.trim().isEmpty()) {
                connection.setRequestProperty("Cookie", authCookies);
            }

            int code = connection.getResponseCode();
            if (code >= 300 && code < 400) {
                String location = connection.getHeaderField("Location");
                if (location != null && !location.trim().isEmpty()) {
                    return new URL(new URL(originalUrl), location.trim()).toString();
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not pre-resolve download URL; using original URL", e);
        } finally {
            if (connection != null) connection.disconnect();
        }
        return originalUrl;
    }

    private void enqueueDownload(String url, String userAgent, String contentDisposition, String mimeType, String requestedTitle) {
        try {
            String safeMimeType = (mimeType == null || mimeType.trim().isEmpty()) ? guessMimeTypeFromUrl(url) : mimeType;
            if (safeMimeType == null || safeMimeType.trim().isEmpty()) safeMimeType = "application/octet-stream";

            String filename = cleanDownloadFilename(url, contentDisposition, safeMimeType, requestedTitle);
            String cookies = CookieManager.getInstance().getCookie(url);
            if (cookies == null || cookies.trim().isEmpty()) {
                cookies = CookieManager.getInstance().getCookie(SITE_ORIGIN);
            }
            String referer = webView != null && webView.getUrl() != null
                    ? webView.getUrl() : SITE_ORIGIN;
            MovieDownloadService.start(
                    getApplicationContext(),
                    url,
                    filename,
                    safeMimeType,
                    userAgent != null ? userAgent : ("KBMoviesAndroid/" + BuildConfig.VERSION_NAME),
                    cookies,
                    referer
            );
            Toast.makeText(this, "Downloading " + filename, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Log.w(TAG, "Movie download failed", e);
            Toast.makeText(this, "Download failed. Please try again.", Toast.LENGTH_LONG).show();
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_POST_NOTIFICATIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_POST_NOTIFICATIONS) {
            registerNativeToken();
        }
    }

    private void registerNativeToken() {
        FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                MkTokenRegistrar.registerTokenAsync(getApplicationContext(), task.getResult());
                Log.d(TAG, "Native FCM token registered");
            } else {
                Log.w(TAG, "Could not get native FCM token", task.getException());
            }
        });
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) return;
            NotificationChannel channel = new NotificationChannel(
                    "kb_movies_channel",
                    "KB Movies Alerts",
                    NotificationManager.IMPORTANCE_DEFAULT
            );
            channel.setDescription("New movies, new episodes and account alerts from KB Movies.");
            manager.createNotificationChannel(channel);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (webView != null && viewingPolicy != null && viewingPolicy.isReady()) {
            loadAppPage(getLaunchUrl());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateCacheMode();
    }

    @Override
    protected void onDestroy() {
        if (rewardedAdsBridge != null) rewardedAdsBridge.destroy();
        if (webView != null) {
            webView.removeJavascriptInterface("KBRewardedAdsNative");
            webView.destroy();
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (customFullscreenView != null) {
            hideFullscreenCustomView();
        } else if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_WEB_CHECKOUT) {
            webCheckoutOpen = false;
            CookieManager.getInstance().flush();
            if (webView != null) {
                webView.evaluateJavascript("window.dispatchEvent(new Event('kb-web-checkout-return'));", null);
                // Fetch account access again from WordPress; a client callback never grants access.
                webView.reload();
            }
            return;
        }
        if (requestCode == REQ_FILE_CHOOSER && filePathCallback != null) {
            Uri[] results = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int count = data.getClipData().getItemCount();
                    results = new Uri[count];
                    for (int i = 0; i < count; i++) results[i] = data.getClipData().getItemAt(i).getUri();
                } else if (data.getData() != null) {
                    results = new Uri[]{data.getData()};
                }
            }
            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
        }
    }
}

