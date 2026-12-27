package com.kbmovies.app;

import java.net.URLDecoder;
import java.util.ArrayDeque;
import java.util.Locale;

/** URL rules used by the viewing-only app, independent of Android UI classes. */
final class ViewerRoutes {
    static String path(String value) {
        String decoded = value == null ? "/" : value;
        try {
            for (int i = 0; i < 3; i++) {
                String next = URLDecoder.decode(decoded.replace("+", "%2B"), "UTF-8");
                if (next.equals(decoded)) break;
                decoded = next;
            }
        } catch (Exception invalid) { return null; }
        ArrayDeque<String> parts = new ArrayDeque<>();
        for (String part : decoded.replace('\\', '/').split("/+")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..")) { if (!parts.isEmpty()) parts.removeLast(); }
            else parts.add(part);
        }
        StringBuilder result = new StringBuilder();
        for (String part : parts) result.append('/').append(part);
        return (result.length() == 0 ? "/" : result.toString()).toLowerCase(Locale.US);
    }

    static boolean blocksPath(String value) {
        String path = path(value);
        if (path == null) return true;
        if (path.matches("/(subscribe|subscription|subscriptions|checkout|payment|payments|payment-callback|redeem|redeem-code|bank-transfer|manual-payment|buy|plans|admin-dashboard|customer-care)(/.*)?")) return true;
        if (path.equals("/wp-admin") || (path.startsWith("/wp-admin/") &&
                !path.equals("/wp-admin/admin-post.php") && !path.equals("/wp-admin/admin-ajax.php"))) return true;
        return path.startsWith("/wp-json/kb-movies/v1/google-play/") || path.equals("/wp-json/kb-movies/v1/google-play") ||
                path.startsWith("/kb-movies/v1/google-play/") || path.equals("/kb-movies/v1/google-play");
    }

    static boolean blocksAction(String action) {
        if (action == null) return false;
        String value = action.toLowerCase(Locale.US);
        return (value.startsWith("mkmas_") || value.startsWith("paydsd_") || value.startsWith("mkvs_")) &&
                value.matches(".*(payment|paydsd|paystack|flutterwave|checkout|subscription|redeem|bank_transfer|purchase|billing).*" );
    }

    static boolean blocksParameter(String key, String value) {
        if ("action".equals(key)) return blocksAction(value);
        if ("mkmas_payment".equals(key)) return value != null && value.matches("(?i)start|bank_transfer|callback");
        if ("page_id".equals(key)) return "11".equals(value);
        return ("rest_route".equals(key) || "pagename".equals(key)) && blocksPath(value);
    }
}
