package com.kbmovies.app;

import android.app.Activity;
import android.net.Uri;
import android.webkit.WebView;

import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import com.android.billingclient.api.AccountIdentifiers;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryProductDetailsResult;
import com.android.billingclient.api.QueryPurchasesParams;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashSet;
import java.util.Arrays;
import java.util.regex.Pattern;

/** Starts Play purchases for the first-party checkout page and relays results for server verification. */
final class GooglePlayCheckout {
    private static final String ORIGIN = "https://kbmovies.ng";
    private static final String MESSAGE_OBJECT = "KBMoviesPlayCheckout";
    private static final String BILLING_CURRENCY = "NGN";
    private static final Pattern PRODUCT = Pattern.compile("[a-z0-9][a-z0-9_.]{0,99}");
    private static final Pattern ACCOUNT = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern CHECKOUT = Pattern.compile("[0-9a-f-]{36}");

    private final Activity activity;
    private final WebView webView;
    private final BillingClient billing;
    private final List<ConnectionRequest> waitingForBilling = new ArrayList<>();
    private boolean connecting;
    private boolean closed;
    private ConnectionRequest activePurchase;
    private String activeAccount;

    static GooglePlayCheckout attach(Activity activity, WebView webView) {
        // The immutable build flag enables Play checkout for all app users.
        if (!BuildConfig.PLAY_BILLING_ENABLED) return null;
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return null;
        GooglePlayCheckout checkout = new GooglePlayCheckout(activity, webView);
        WebViewCompat.addWebMessageListener(webView, MESSAGE_OBJECT, new HashSet<>(Arrays.asList(ORIGIN, "https://www.kbmovies.ng")),
                (view, message, sourceOrigin, isMainFrame, reply) -> {
                    if (isMainFrame && trusted(sourceOrigin) && message.getType() == WebMessageCompat.TYPE_STRING) {
                        checkout.receive(message.getData(), reply);
                    }
                });
        return checkout;
    }

    private GooglePlayCheckout(Activity activity, WebView webView) {
        this.activity = activity;
        this.webView = webView;
        billing = BillingClient.newBuilder(activity)
                .setListener((result, purchases) -> activity.runOnUiThread(() -> purchaseUpdated(result, purchases)))
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .enableAutoServiceReconnection()
                .build();
    }

    private static boolean trusted(Uri origin) {
        return AppViewingPolicy.isSite(origin);
    }

    private void receive(String data, JavaScriptReplyProxy reply) {
        if (closed || data == null || data.length() > 12000) return;
        try {
            JSONObject request = new JSONObject(data);
            String action = request.optString("action");
            String account = request.optString("account");
            if (!ACCOUNT.matcher(account).matches()) {
                send(reply, action + "-error", "sign-in-required");
                return;
            }
            switch (action) {
                case "catalog":
                    JSONArray ids = request.optJSONArray("products");
                    List<String> products = new ArrayList<>();
                    if (ids != null && ids.length() <= 100) {
                        for (int i = 0; i < ids.length(); i++) {
                            String id = ids.optString(i);
                            if (PRODUCT.matcher(id).matches() && !products.contains(id)) products.add(id);
                        }
                    }
                    readCatalog(reply, products);
                    break;
                case "recover":
                    recover(reply, account);
                    break;
                case "buy":
                    String product = request.optString("product");
                    String checkout = request.optString("checkout");
                    if (PRODUCT.matcher(product).matches() && CHECKOUT.matcher(checkout).matches()) {
                        buy(reply, account, product, checkout);
                    } else {
                        send(reply, "purchase-error", "invalid-checkout");
                    }
                    break;
                default:
                    break;
            }
        } catch (JSONException ignored) {
            // The message is not a checkout request.
        }
    }

    private void connect(String action, JavaScriptReplyProxy reply, Runnable work) {
        if (closed) return;
        if (billing.isReady()) {
            work.run();
            return;
        }
        waitingForBilling.add(new ConnectionRequest(action, reply, work));
        if (connecting) return;
        connecting = true;
        billing.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(BillingResult result) {
                activity.runOnUiThread(() -> finishConnection(result.getResponseCode() == BillingClient.BillingResponseCode.OK));
            }

            @Override
            public void onBillingServiceDisconnected() {
                activity.runOnUiThread(() -> finishConnection(false));
            }
        });
    }

    private void finishConnection(boolean ready) {
        connecting = false;
        List<ConnectionRequest> requests = new ArrayList<>(waitingForBilling);
        waitingForBilling.clear();
        if (closed) return;
        for (ConnectionRequest request : requests) {
            if (ready) request.work.run();
            else send(request.reply, request.action + "-error", "play-unavailable");
        }
    }

    private QueryProductDetailsParams productQuery(List<String> ids) {
        List<QueryProductDetailsParams.Product> products = new ArrayList<>();
        for (String id : ids) {
            products.add(QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(id).setProductType(BillingClient.ProductType.INAPP).build());
        }
        return QueryProductDetailsParams.newBuilder().setProductList(products).build();
    }

    private ProductDetails.OneTimePurchaseOfferDetails buyOffer(ProductDetails product) {
        ProductDetails.OneTimePurchaseOfferDetails offer = product.getOneTimePurchaseOfferDetails();
        return offer != null && BILLING_CURRENCY.equals(offer.getPriceCurrencyCode()) ? offer : null;
    }

    private void readCatalog(JavaScriptReplyProxy reply, List<String> ids) {
        if (ids.isEmpty()) {
            send(reply, "catalog", new JSONObject());
            return;
        }
        connect("catalog", reply, () -> readCatalogPage(reply, ids, 0, new JSONObject()));
    }

    private void readCatalogPage(JavaScriptReplyProxy reply, List<String> ids, int start, JSONObject prices) {
        int end = Math.min(start + 20, ids.size());
        billing.queryProductDetailsAsync(productQuery(ids.subList(start, end)), (result, products) ->
                activity.runOnUiThread(() -> {
                    if (closed) return;
                    if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                        send(reply, "catalog-error", "play-unavailable");
                        return;
                    }
                    for (ProductDetails product : products.getProductDetailsList()) {
                        ProductDetails.OneTimePurchaseOfferDetails offer = buyOffer(product);
                        if (offer != null) put(prices, product.getProductId(), offer.getFormattedPrice());
                    }
                    if (end < ids.size()) readCatalogPage(reply, ids, end, prices);
                    else send(reply, "catalog", prices);
                }));
    }

    private void buy(JavaScriptReplyProxy reply, String account, String product, String checkout) {
        connect("purchase", reply, () -> {
            if (activePurchase != null) {
                send(reply, "purchase-error", "purchase-in-progress");
                return;
            }
            activePurchase = new ConnectionRequest("purchase", reply, null);
            activeAccount = account;
            billing.queryProductDetailsAsync(productQuery(Collections.singletonList(product)), (result, products) ->
                    activity.runOnUiThread(() -> launchPurchase(result, products, checkout)));
        });
    }

    private void launchPurchase(BillingResult result, QueryProductDetailsResult products, String checkout) {
        if (closed || activePurchase == null) return;
        if (!trusted(Uri.parse(webView.getUrl() == null ? "" : webView.getUrl())) || activity.isFinishing()) {
            clearPurchase();
            return;
        }
        List<ProductDetails> details = products.getProductDetailsList();
        if (result.getResponseCode() != BillingClient.BillingResponseCode.OK || details.size() != 1) {
            send(clearPurchase(), "purchase-error", "product-unavailable");
            return;
        }
        ProductDetails product = details.get(0);
        ProductDetails.OneTimePurchaseOfferDetails offer = buyOffer(product);
        if (offer == null) {
            send(clearPurchase(), "purchase-error", "product-unavailable");
            return;
        }
        BillingFlowParams.ProductDetailsParams.Builder item = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(product);
        String offerToken = offer.getOfferToken();
        if (offerToken != null && !offerToken.isEmpty()) item.setOfferToken(offerToken);
        BillingFlowParams params = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(Collections.singletonList(item.build()))
                .setObfuscatedAccountId(activeAccount)
                .setObfuscatedProfileId(checkout)
                .build();
        BillingResult opened = billing.launchBillingFlow(activity, params);
        if (opened.getResponseCode() != BillingClient.BillingResponseCode.OK) purchaseUpdated(opened, null);
    }

    private void purchaseUpdated(BillingResult result, List<Purchase> purchases) {
        if (closed || activePurchase == null) return;
        String account = activeAccount;
        JavaScriptReplyProxy reply = clearPurchase();
        switch (result.getResponseCode()) {
            case BillingClient.BillingResponseCode.OK:
                send(reply, "purchase", matchingPurchases(purchases, account));
                break;
            case BillingClient.BillingResponseCode.USER_CANCELED:
                send(reply, "purchase-cancelled", "");
                break;
            case BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED:
                send(reply, "purchase-error", "already-owned");
                recover(reply, account);
                break;
            default:
                send(reply, "purchase-error", "play-unavailable");
        }
    }

    private JavaScriptReplyProxy clearPurchase() {
        JavaScriptReplyProxy reply = activePurchase == null ? null : activePurchase.reply;
        activePurchase = null;
        activeAccount = null;
        return reply;
    }

    private void recover(JavaScriptReplyProxy reply, String account) {
        connect("recovery", reply, () -> billing.queryPurchasesAsync(QueryPurchasesParams.newBuilder()
                        .setProductType(BillingClient.ProductType.INAPP).build(), (result, purchases) ->
                activity.runOnUiThread(() -> {
                    if (closed) return;
                    if (result.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                        send(reply, "recovery", matchingPurchases(purchases, account));
                    } else {
                        send(reply, "recovery-error", "play-unavailable");
                    }
                })));
    }

    private JSONArray matchingPurchases(List<Purchase> purchases, String account) {
        JSONArray matched = new JSONArray();
        if (purchases == null) return matched;
        for (Purchase purchase : purchases) {
            if (purchase.getPurchaseState() != Purchase.PurchaseState.PURCHASED &&
                    purchase.getPurchaseState() != Purchase.PurchaseState.PENDING) continue;
            AccountIdentifiers ids = purchase.getAccountIdentifiers();
            if (ids == null || !account.equals(ids.getObfuscatedAccountId())) continue;
            String checkout = ids.getObfuscatedProfileId();
            if (checkout == null || !CHECKOUT.matcher(checkout).matches()) continue;
            JSONObject item = new JSONObject();
            put(item, "token", purchase.getPurchaseToken());
            put(item, "pending", purchase.getPurchaseState() == Purchase.PurchaseState.PENDING);
            matched.put(item);
        }
        return matched;
    }

    private static void put(JSONObject json, String key, Object value) {
        try {
            json.put(key, value);
        } catch (JSONException ignored) {
            // These values are strings, booleans, and JSON containers.
        }
    }

    private static void send(JavaScriptReplyProxy reply, String event, Object data) {
        if (reply == null) return;
        JSONObject message = new JSONObject();
        put(message, "event", event);
        put(message, "data", data);
        try {
            reply.postMessage(message.toString());
        } catch (IllegalStateException ignored) {
            // The user navigated away; the next checkout page restores purchases.
        }
    }

    void close() {
        closed = true;
        waitingForBilling.clear();
        clearPurchase();
        WebViewCompat.removeWebMessageListener(webView, MESSAGE_OBJECT);
        billing.endConnection();
    }

    private static final class ConnectionRequest {
        final String action;
        final JavaScriptReplyProxy reply;
        final Runnable work;

        ConnectionRequest(String action, JavaScriptReplyProxy reply, Runnable work) {
            this.action = action;
            this.reply = reply;
            this.work = work;
        }
    }
}

