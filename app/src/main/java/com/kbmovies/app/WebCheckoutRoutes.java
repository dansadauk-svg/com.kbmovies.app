package com.kbmovies.app;

import java.net.URI;

/** Routes for the explicit website-checkout release. */
final class WebCheckoutRoutes {
    static boolean isSecurePage(String value) {
        try {
            URI uri = new URI(value);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null &&
                    uri.getRawUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443);
        } catch (Exception invalid) { return false; }
    }

    static boolean isInitialUrl(String value) {
        if (!isSecurePage(value)) return false;
        try {
            URI uri = new URI(value);
            if (!"kbmovies.ng".equalsIgnoreCase(uri.getHost()) && !"www.kbmovies.ng".equalsIgnoreCase(uri.getHost())) return false;
            String path = ViewerRoutes.path(uri.getRawPath());
            return path != null && path.matches("/(subscribe|subscription|subscriptions|checkout|plans)(/.*)?");
        } catch (Exception invalid) { return false; }
    }
}
