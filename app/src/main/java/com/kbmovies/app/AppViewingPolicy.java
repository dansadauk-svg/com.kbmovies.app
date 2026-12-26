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

/** This Android release contains no subscription or purchase entry points. */
final class AppViewingPolicy {
    private static final String[] PAYMENT_HOSTS = {
        "flutterwave.com", "ravepay.co", "paystack.com", "paydsd.com"
    };
    private final String script;

    AppViewingPolicy(Context context, WebView view) {
        try (InputStream in = context.getAssets().open("app-viewing-policy.js");
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            script = new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception error) {
            throw new IllegalStateException("App viewing policy is missing", error);
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(view, script, new HashSet<>(Arrays.asList(
                    "https://kbmovies.ng", "https://www.kbmovies.ng")));
        }
    }

    static boolean blocks(Uri uri) {
        if (uri == null) return false;
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.US);
        for (String paymentHost : PAYMENT_HOSTS) {
            if (host.equals(paymentHost) || host.endsWith("." + paymentHost)) return true;
        }
        if (!host.equals("kbmovies.ng") && !host.equals("www.kbmovies.ng")) return false;
        String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.US);
        if (path.matches("/(subscribe|subscription|subscriptions|checkout|payment|payments|payment-callback|redeem|redeem-code)(/.*)?")
                || path.startsWith("/wp-json/kb-movies/v1/google-play/")) return true;
        String action = uri.isHierarchical() ? uri.getQueryParameter("action") : null;
        return paymentAction(action);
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
        String host = uri.getHost();
        if ("kbmovies.ng".equalsIgnoreCase(host) || "www.kbmovies.ng".equalsIgnoreCase(host)) {
            view.evaluateJavascript(script, null);
        }
    }

    static WebResourceResponse blockedResponse() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Unavailable",
                java.util.Collections.emptyMap(), new ByteArrayInputStream(
                "Payments are unavailable in this app.".getBytes(StandardCharsets.UTF_8)));
    }
}
