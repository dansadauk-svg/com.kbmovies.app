package com.kbmovies.app;

import android.app.Activity;
import android.text.TextUtils;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import androidx.annotation.NonNull;

import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;
import com.google.android.gms.ads.rewarded.ServerSideVerificationOptions;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Narrow JavaScript bridge used by the KB Movies player.
 *
 * WordPress creates and signs each session. This class only loads the exact ad
 * unit selected by the server and reports Google Mobile Ads callbacks back to
 * the page. No movie URL or access decision is stored in the Android app.
 */
public final class RewardedAdsBridge {
    private static final String BRIDGE_VERSION = "1.0";
    private static final String TEST_REWARDED_UNIT = "ca-app-pub-3940256099942544/5224354917";

    private final Activity activity;
    private final WebView webView;
    private RewardedAd rewardedAd;
    private boolean requestInProgress;
    private String activeSessionId = "";

    RewardedAdsBridge(Activity activity, WebView webView) {
        this.activity = activity;
        this.webView = webView;
    }

    @JavascriptInterface
    public String getVersion() {
        return BRIDGE_VERSION;
    }

    @JavascriptInterface
    public void showRewarded(final String sessionJson) {
        activity.runOnUiThread(() -> loadAndShow(sessionJson));
    }

    private void loadAndShow(String sessionJson) {
        if (!isTrustedPage()) {
            emitFailure("", "untrusted_page", "Rewarded ads are available only on kbmovies.ng.");
            return;
        }
        if (requestInProgress) {
            emitFailure(activeSessionId, "already_loading", "Another rewarded ad is already loading.");
            return;
        }

        final JSONObject session;
        try {
            session = new JSONObject(sessionJson == null ? "{}" : sessionJson);
        } catch (JSONException exception) {
            emitFailure("", "invalid_session", "The rewarded-ad session is invalid.");
            return;
        }

        final String sessionId = session.optString("session_id", "");
        final String adUnitId = session.optString("ad_unit_id", "");
        final String ssvUserId = session.optString("ssv_user_id", "");
        final String customData = session.optString("custom_data", "");
        final boolean testMode = session.optBoolean("test_mode", true);

        if (TextUtils.isEmpty(sessionId) || !isValidAdUnit(adUnitId)
                || TextUtils.isEmpty(ssvUserId) || TextUtils.isEmpty(customData)) {
            emitFailure(sessionId, "missing_session_data", "The server did not provide complete ad details.");
            return;
        }
        if (testMode && !TEST_REWARDED_UNIT.equals(adUnitId)) {
            emitFailure(sessionId, "unsafe_test_unit", "Test mode requires Google's rewarded demo unit.");
            return;
        }

        requestInProgress = true;
        activeSessionId = sessionId;
        rewardedAd = null;

        RewardedAd.load(
                activity,
                adUnitId,
                new AdRequest.Builder().build(),
                new RewardedAdLoadCallback() {
                    @Override
                    public void onAdLoaded(@NonNull RewardedAd ad) {
                        rewardedAd = ad;
                        emit("onLoaded", payload(sessionId));

                        ServerSideVerificationOptions.Builder verification =
                                new ServerSideVerificationOptions.Builder()
                                        .setUserId(ssvUserId)
                                        .setCustomData(customData);
                        rewardedAd.setServerSideVerificationOptions(verification.build());

                        rewardedAd.setFullScreenContentCallback(new FullScreenContentCallback() {
                            @Override
                            public void onAdShowedFullScreenContent() {
                                emit("onShown", payload(sessionId));
                            }

                            @Override
                            public void onAdDismissedFullScreenContent() {
                                emit("onDismissed", payload(sessionId));
                                clearActiveRequest();
                            }

                            @Override
                            public void onAdFailedToShowFullScreenContent(@NonNull AdError adError) {
                                emitFailure(sessionId, String.valueOf(adError.getCode()), adError.getMessage());
                                clearActiveRequest();
                            }
                        });

                        if (activity.isFinishing() || activity.isDestroyed()) {
                            emitFailure(sessionId, "activity_closed", "The app screen is closing.");
                            clearActiveRequest();
                            return;
                        }

                        rewardedAd.show(activity, rewardItem -> {
                            JSONObject reward = payload(sessionId);
                            try {
                                reward.put("reward_amount", rewardItem.getAmount());
                                reward.put("reward_type", rewardItem.getType());
                            } catch (JSONException ignored) {}
                            emit("onEarned", reward);
                        });
                    }

                    @Override
                    public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                        emitFailure(sessionId, String.valueOf(loadAdError.getCode()), loadAdError.getMessage());
                        clearActiveRequest();
                    }
                }
        );
    }

    private boolean isTrustedPage() {
        String url = webView == null ? null : webView.getUrl();
        if (url == null) return false;
        return url.startsWith("https://kbmovies.ng/") || url.equals("https://kbmovies.ng")
                || url.startsWith("https://www.kbmovies.ng/") || url.equals("https://www.kbmovies.ng");
    }

    private boolean isValidAdUnit(String value) {
        return value != null && value.matches("^ca-app-pub-[0-9]+/[0-9]+$");
    }

    private JSONObject payload(String sessionId) {
        JSONObject payload = new JSONObject();
        try { payload.put("session_id", sessionId == null ? "" : sessionId); } catch (JSONException ignored) {}
        return payload;
    }

    private void emitFailure(String sessionId, String code, String message) {
        JSONObject payload = payload(sessionId);
        try {
            payload.put("error_code", code == null ? "unknown" : code);
            payload.put("message", message == null ? "Rewarded ad failed." : message);
        } catch (JSONException ignored) {}
        emit("onFailed", payload);
    }

    private void emit(String method, JSONObject payload) {
        if (webView == null) return;
        final String jsonString = payload == null ? "{}" : payload.toString();
        final String script = "window.KBRewardedAdsWeb&&window.KBRewardedAdsWeb."
                + method + "(" + JSONObject.quote(jsonString) + ");";
        activity.runOnUiThread(() -> webView.evaluateJavascript(script, null));
    }

    private void clearActiveRequest() {
        rewardedAd = null;
        requestInProgress = false;
        activeSessionId = "";
    }

    void destroy() {
        clearActiveRequest();
    }
}

