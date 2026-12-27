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

/** App-only checkout and navigation policy. Browser visitors are unaffected. */
final class AppViewingPolicy {
    private static final String[] PAYMENT_HOSTS = {
        "flutterwave.com", "ravepay.co", "paystack.com", "paydsd.com",
        "paypal.com", "stripe.com", "monnify.com", "wa.me", "whatsapp.com"
    };
    private final String script;
    private final String checkoutScript;

    AppViewingPolicy(Context context, WebView view) {
        script = readAsset(context, "app-viewing-policy.js");
        checkoutScript = readAsset(context, "app-play-checkout.js");
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(view, script, new HashSet<>(Arrays.asList(
                    "https://kbmovies.ng", "https://www.kbmovies.ng")));
        }
    }

    private static String readAsset(Context context, String name) {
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

    static boolean blocks(Uri uri) {
        if (uri == null) return false;
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.US);
        for (String paymentHost : PAYMENT_HOSTS) {
            if (host.equals(paymentHost) || host.endsWith("." + paymentHost)) return true;
        }
        if (!host.equals("kbmovies.ng") && !host.equals("www.kbmovies.ng")) return false;
        if (!isSite(uri)) return true;
        String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.US);
        if (path.matches("/(checkout|payment|payments|payment-callback|redeem|redeem-code)(/.*)?")) return true;
        try {
            return paymentAction(uri.getQueryParameter("action")) ||
                    "start".equals(uri.getQueryParameter("mkmas_payment")) ||
                    "bank_transfer".equals(uri.getQueryParameter("mkmas_payment"));
        } catch (UnsupportedOperationException ignored) {
            return true;
        }
    }

    static boolean paymentAction(String action) {
        if (action == null) return false;
        String value = action.toLowerCase(Locale.US);
        return (value.startsWith("mkmas_") || value.startsWith("paydsd_") || value.startsWith("mkvs_"))
                && (value.contains("payment") || value.contains("paydsd") || value.contains("flutterwave")
                || value.contains("checkout") || value.contains("subscription") || value.contains("redeem"));
    }

    void apply(WebView view) {
        Uri uri = Uri.parse(view.getUrl() == null ? "" : view.getUrl());
        if (isSite(uri)) {
            view.evaluateJavascript(script, null);
        }
    }

    boolean isCheckoutAsset(Uri uri) {
        return isSite(uri) && "/wp-content/plugins/kb-movies-access/assets/mk-google-play-checkout.js".equals(uri.getPath());
    }

    WebResourceResponse checkoutResponse() {
        return new WebResourceResponse("application/javascript", "UTF-8", 200, "OK",
                java.util.Collections.singletonMap("Cache-Control", "no-store"),
                new ByteArrayInputStream(checkoutScript.getBytes(StandardCharsets.UTF_8)));
    }

    static WebResourceResponse blockedResponse() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Unavailable",
                java.util.Collections.emptyMap(), new ByteArrayInputStream(
                "Use Google Play checkout in this app.".getBytes(StandardCharsets.UTF_8)));
    }
}
