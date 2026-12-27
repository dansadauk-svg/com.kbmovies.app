package com.kbmovies.app;

public final class WebCheckoutRoutesTest {
    public static void main(String[] args) {
        String[] entries = {"https://kbmovies.ng/subscribe/", "https://www.kbmovies.ng/subscribe/?mk_plan=monthly",
                "https://kbmovies.ng/%73ubscribe/", "https://kbmovies.ng/checkout/", "https://kbmovies.ng/plans/"};
        String[] rejected = {null, "", "http://kbmovies.ng/subscribe/", "https://kbmovies.ng.evil.test/subscribe/",
                "https://kbmovies.ng@evil.test/subscribe/", "https://user@kbmovies.ng/subscribe/",
                "https://kbmovies.ng:444/subscribe/", "https://checkout.flutterwave.com/pay/",
                "https://kbmovies.ng/wp-admin/admin-post.php", "https://kbmovies.ng/account/", "javascript:alert(1)"};
        String[] secure = {"https://checkout.flutterwave.com/v3/hosted/pay", "https://bank.example/3ds?token=123",
                "https://kbmovies.ng/account/?mkmas_msg=payment_pending"};
        String[] insecure = {"http://bank.example/3ds", "javascript:alert(1)", "file:///tmp/pay", "intent://bank",
                "https://user:password@bank.example/pay", "https://bank.example:444/pay"};
        for (String url : entries) if (!WebCheckoutRoutes.isInitialUrl(url)) throw new AssertionError("Checkout entry blocked: " + url);
        for (String url : rejected) if (WebCheckoutRoutes.isInitialUrl(url)) throw new AssertionError("Untrusted checkout entry: " + url);
        for (String url : secure) if (!WebCheckoutRoutes.isSecurePage(url)) throw new AssertionError("HTTPS checkout blocked: " + url);
        for (String url : insecure) if (WebCheckoutRoutes.isSecurePage(url)) throw new AssertionError("Unsafe checkout navigation: " + url);
        System.out.println("PASS: " + (entries.length + rejected.length + secure.length + insecure.length) + " website checkout route cases");
    }
}
