KB Movies Android v2.11.0 (versionCode 23)
Server-Controlled AdMob Rewarded Ads
=====================================

Included
--------
- Google Mobile Ads SDK 25.6.0.
- Native JavaScript bridge named KBRewardedAdsNative.
- Rewarded ad loading, full-screen callbacks and earned-reward callbacks.
- AdMob server-side verification user_id and custom_data from WordPress.
- Origin protection: the ad bridge runs only on https://kbmovies.ng.
- Safe test defaults using Google's sample AdMob App ID and rewarded test unit.
- Server-selected ad unit IDs, so pre-roll and mid-roll can be changed or
  paused from WordPress without releasing a new app build.

Before a live Play Store build
------------------------------
1. Create/register com.kbmovies.app in AdMob.
2. Copy the AdMob App ID (the value containing a ~ character).
3. In GitHub repository Settings > Secrets and variables > Actions, add:
      ADMOB_APP_ID = ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY
4. Create two Rewarded ad units in AdMob.
5. Enter their slash-format IDs in WordPress:
      KB Movies Access > Rewarded Ads
6. Enter the SSV callback URL displayed by WordPress in both ad units.
7. Build and test with WordPress Test mode ON first.
8. Turn Test mode OFF only after the complete reward and SSV flow works.

Important
---------
- The AdMob App ID is build-time Android metadata and cannot safely be changed
  from the server. Placement switches, midpoint, fail behavior and rewarded ad
  unit IDs are server controlled.
- Never click live ads during testing. Google can flag invalid traffic.
- If the app may serve users in the EEA, UK or Switzerland, complete Google's
  required consent flow before switching to live ads.

Matching WordPress packages
---------------------------
- KB Movies Access v7.15.0+
- KB Movies Video Player v7.7.0+

