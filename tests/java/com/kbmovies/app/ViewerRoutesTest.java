package com.kbmovies.app;

public final class ViewerRoutesTest {
    public static void main(String[] args) {
        String[] blocked = {"/subscribe/", "/SUBSCRIBE", "//subscribe//", "/%73ubscribe/", "/%2573ubscribe/",
                "/movies/../subscribe/", "/movies/%2e%2e/subscribe/", "/subscription", "/subscriptions/weekly",
                "/checkout", "/payment", "/payments", "/redeem-code", "/bank-transfer", "/buy", "/plans",
                "/wp-admin/admin.php", "/admin-dashboard/", "/wp-json/kb-movies/v1/google-play/checkout",
                "/kb-movies/v1/google-play/purchase", "/%not-valid"};
        String[] allowed = {"/", "/account/", "/movies/", "/search/", "/category/latest/", "/a-movie-title/",
                "/terms-of-service/", "/privacy-policy/", "/wp-login.php", "/wp-admin/admin-post.php",
                "/wp-admin/admin-ajax.php", "/wp-json/kb-movies/v1/rewarded-ssv", "/customer-care/",
                "/CUSTOMER-CARE/", "/%63ustomer-care/"};
        for (String value : blocked) if (!ViewerRoutes.blocksPath(value)) throw new AssertionError("Allowed purchase path: " + value);
        for (String value : allowed) if (ViewerRoutes.blocksPath(value)) throw new AssertionError("Blocked viewing/auth path: " + value);
        for (String action : new String[]{"mkmas_start_paystack", "mkmas_start_bank_transfer", "mkmas_paydsd_start_subscription",
                "mkmas_redeem_code", "paydsd_checkout", "mkvs_payment"}) {
            if (!ViewerRoutes.blocksAction(action)) throw new AssertionError("Allowed purchase action: " + action);
        }
        for (String action : new String[]{"mkmas_login_user", "mkmas_register_user", "mkmas_complete_frontend_password_reset",
                "mkmc_download_movie", "mkmas_player_heartbeat", "save_progress", "mkmas_cc_stage_receipt"}) {
            if (ViewerRoutes.blocksAction(action)) throw new AssertionError("Blocked non-purchase action: " + action);
        }
        String[][] badParams = {{"action", "mkmas_start_paystack"}, {"mkmas_payment", "START"},
                {"mkmas_payment", "callback"}, {"page_id", "11"}, {"pagename", "subscribe"},
                {"rest_route", "/kb-movies/v1/google-play/checkout"}};
        String[][] goodParams = {{"action", "mkmas_login_user"}, {"action", "mkmc_download_movie"},
                {"page_id", "9"}, {"pagename", "account"}, {"rest_route", "/kb-movies/v1/rewarded-ssv"},
                {"pagename", "customer-care"}};
        for (String[] pair : badParams) if (!ViewerRoutes.blocksParameter(pair[0], pair[1])) throw new AssertionError("Allowed payment query");
        for (String[] pair : goodParams) if (ViewerRoutes.blocksParameter(pair[0], pair[1])) throw new AssertionError("Blocked viewing/auth query");
        System.out.println("PASS: " + (blocked.length + allowed.length + 13 + badParams.length + goodParams.length) + " native route/action cases");
    }
}
