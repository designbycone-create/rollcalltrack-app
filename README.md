# Roll Call Track

Android app (`com.rollcalltrack.app`) for the nonpartisan congressional record at [rollcalltrack.com](https://rollcalltrack.com). Option C, Civic Utility: stone background, navy header, pill filters, yea/nay bars, and a Pro sheet.

The app is distributed as a signed APK from GitHub Releases. It does **not** use Google Play Billing, AdMob, or AdSense.

## What it does

- **Free:** House and Senate roll calls, bills, members, FOIA helper, and STOCK Act filings. Lists come from the public HTML on rollcalltrack.com. A page opens in an in-app WebView for the full vote, bill, member, or FOIA screen.
- **Pro:** local watchlist, STOCK Act trade alerts, advanced trade filters, a Pro badge, and a shorter refresh interval. Checkout is a RevenueCat Web Purchase Link (Stripe) in Chrome Custom Tabs.
- **Ads:** the app does not ship an ad SDK. WebViews inject CSS and block ad hosts (`googlesyndication.com`, `doubleclick.net`, and the related AdSense endpoints) so site ad slots do not render.

## Architecture

- Kotlin, Jetpack Compose, a single activity, and a `StateFlow` view model.
- `FeedParsers` reads the server-rendered vote, trade, and member HTML. No API secret is required for browsing.
- `SecureStore` keeps an anonymous UUID (`app_user_id`) in `EncryptedSharedPreferences`, plus the entitlement cache, watchlist, and alert baseline.
- `BillingConfig` / `app/build.gradle.kts` hold the Web Purchase Link token, redemption scheme, package ids, and entitlement URL.
- Entitlement checks call `https://rollcalltrack.com/api/entitlement?app_uid=<id>`. A redemption link adds `redemption_token` and `redeem_url`. The RevenueCat secret stays on the server.
- Release builds set `debuggable=false`, `allowBackup=false`, and `usesCleartextTraffic=false`, and are minified.

## Plug in live checkout

Do this only after Stripe is attached to the **production** RevenueCat Billing config. Do not put a sandbox token in the app. The client refuses to open checkout while the placeholder is set, or if the token contains `sandbox` or `test_`. The button then reads **Checkout activating soon**.

1. In RevenueCat, create the `$1.99` monthly and `$19.99` yearly products, an offering, and the `adfree` entitlement.
2. Funnels → Purchase Links → create a **production** Web Purchase Link. Copy its token (the path segment in `https://pay.rev.cat/<token>`).
3. In `app/build.gradle.kts`, set `WEB_PURCHASE_TOKEN` to that token.
4. Web config → Redemption Links → copy the custom scheme (shape `rc-…`). Set both `revenueCatRedemptionScheme` and `REDEMPTION_SCHEME` to it. The manifest intent-filter uses the placeholder so redemption links open the app.
5. Optional: set `MONTHLY_PACKAGE_ID` and `ANNUAL_PACKAGE_ID` (often `$rc_monthly` and `$rc_annual`) so checkout skips the hosted package list. In Gradle strings, escape `$` as `\$`.
6. Point the purchase-link success redirect at `rctrack://purchase` if you want a direct return. The app also accepts `rctrack://redeem`.
7. Implement `GET /api/entitlement?app_uid=` on the site. Suggested JSON: `{"pro":true,"entitlement":"adfree","expires_at":"2027-01-01T00:00:00Z"}`. `404` means not Pro. `5xx` and HTML challenge pages do not clear a cached Pro subscription (seven-day offline grace). When the query includes `redemption_token` or `redeem_url`, the worker should redeem that web purchase for `app_uid` with the RevenueCat secret, then return the entitlement. Cache that lookup for a few minutes.

Prices on the sheet are display copy for the same $1.99 and $19.99 products. Stripe charges the amount configured in RevenueCat.

## Signing

The release keystore stays **outside git**.

```bash
mkdir -p ~/.rollcalltrack
keytool -genkeypair -keystore ~/.rollcalltrack/rollcalltrack-release.jks \
  -storetype PKCS12 -alias rollcalltrack -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=RollCallTrack, OU=Android, O=RollCallTrack, L=Washington, ST=DC, C=US"
```

Write `~/.rollcalltrack/keystore.properties` (or a gitignored `keystore.properties` in the repo root):

```
storeFile=/absolute/path/rollcalltrack-release.jks
storePassword=…
keyAlias=rollcalltrack
keyPassword=…
```

`keystore.properties.example` shows the keys. Never commit the `.jks` or the passwords.

## Build

Requirements: JDK 21, Android SDK 35, build-tools 35.0.0.

```bash
export ANDROID_HOME="$HOME/android-sdk"   # or your SDK path
./gradlew testDebugUnitTest lintDebug assembleRelease
```

The release APK is `app/build/outputs/apk/release/app-release.apk` when `keystore.properties` is present. CI (`.github/workflows/android.yml`) installs Android platform 35 on the runner, then runs unit tests and debug lint. It does not sign a release, because the keystore is not in the repo.

`scripts/verify-apk.sh` checks package name, `debuggable`, `allowBackup`, cleartext, the absence of AdMob / Play Billing / `ca-pub-` markers, and prints the SHA-256.

## License of the bundled typeface

Vote titles use a subset of [Source Serif 4](https://github.com/adobe-fonts/source-serif) (SIL Open Font License). See `third_party/source-serif/OFL.txt`. The reserved font name Source is unchanged; this is the original font, subset for Latin.
