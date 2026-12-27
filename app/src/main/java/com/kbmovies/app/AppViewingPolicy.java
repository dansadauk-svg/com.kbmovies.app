package com.kbmovies.app;

import android.content.Context;
import android.net.Uri;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;

/** Main reader policy. Website payments run in a separate, bridge-free WebView. */
final class AppViewingPolicy {
    private static final String[] PAYMENT_HOSTS = {
        "flutterwave.com", "ravepay.co", "paystack.com", "paydsd.com",
        "paypal.com", "stripe.com", "monnify.com", "wa.me", "whatsapp.com"
    };
    private final String script;
    private final boolean ready;

    AppViewingPolicy(Context context, WebView view) {
        script = readAsset(context, "app-viewing-policy.js");
        ready = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT);
        if (ready) {
            WebViewCompat.addDocumentStartJavaScript(view, script, new HashSet<>(Arrays.asList(
                    "https://kbmovies.ng", "https://www.kbmovies.ng")));
        }
    }

    boolean isReady() { return ready; }

    static String readAsset(Context context, String name) {
        try (InputStream in = context.getAssets().open(name);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception error) {
            throw new IllegalStateException("App viewing policy is missing", error);
        }
    }

    static boolean isSite(Uri uri) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null ||
                (uri.getPort() != -1 && uri.getPort() != 443)) return false;
        return "kbmovies.ng".equalsIgnoreCase(uri.getHost()) || "www.kbmovies.ng".equalsIgnoreCase(uri.getHost());
    }

    static boolean isPlayStore(Uri uri) {
        if (uri == null || !uri.isHierarchical() || !"com.kbmovies.app".equals(uri.getQueryParameter("id"))) return false;
        return ("market".equalsIgnoreCase(uri.getScheme()) && "details".equalsIgnoreCase(uri.getHost())) ||
                ("https".equalsIgnoreCase(uri.getScheme()) && "play.google.com".equalsIgnoreCase(uri.getHost()) &&
                        "/store/apps/details".equals(uri.getPath()) && uri.getUserInfo() == null);
    }

    static boolean blocksNavigation(Uri uri) {
        return !isSite(uri) || blocks(uri);
    }

    static boolean isWebCheckout(Uri uri) {
        return BuildConfig.WEB_CHECKOUT_ENABLED && uri != null && WebCheckoutRoutes.isInitialUrl(uri.toString());
    }

    static boolean blocks(Uri uri) {
        if (uri == null) return false;
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.US);
        for (String paymentHost : PAYMENT_HOSTS) {
            if (host.equals(paymentHost) || host.endsWith("." + paymentHost)) return true;
        }
        if (!host.equals("kbmovies.ng") && !host.equals("www.kbmovies.ng")) return false;
        if (!isSite(uri)) return true;
        String path = ViewerRoutes.path(uri.getPath());
        if (path == null || ViewerRoutes.blocksPath(path)) return true;
        if (path.endsWith("/mk-google-play-checkout.js") || path.endsWith("/mk-subscription-offer.js") ||
                path.endsWith("/whatsapp-team.js") || path.contains("/kb-movies-inapp-popups/")) return true;
        try {
            for (String key : new String[]{"action", "mkmas_payment", "page_id", "rest_route", "pagename"}) {
                for (String value : uri.getQueryParameters(key)) {
                    if (ViewerRoutes.blocksParameter(key, value)) return true;
                }
            }
            return false;
        } catch (UnsupportedOperationException ignored) {
            return true;
        }
    }

    void apply(WebView view) {
        Uri uri = Uri.parse(view.getUrl() == null ? "" : view.getUrl());
        if (isSite(uri)) {
            view.evaluateJavascript(script, null);
        }
    }

    static WebResourceResponse blockedResponse() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Unavailable",
                java.util.Collections.emptyMap(), new ByteArrayInputStream(
                "Open subscription checkout from a premium movie.".getBytes(StandardCharsets.UTF_8)));
    }
}
