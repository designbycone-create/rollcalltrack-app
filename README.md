# Roll Call Track

Android app (`com.rollcalltrack.app`) for the nonpartisan congressional record at [rollcalltrack.com](https://rollcalltrack.com). Option C, Civic Utility: stone background, navy header, pill filters, yea/nay bars, and a Pro sheet.

The app is distributed as a signed APK from GitHub Releases. It does **not** use Google Play Billing, AdMob, or AdSense.

## What it does

- **Free:** House and Senate roll calls, bills, members, FOIA helper, and STOCK Act filings. Lists come from the public HTML on rollcalltrack.com. A page opens in an in-app WebView for the full vote, bill, member, or FOIA screen.
- **Pro:** local watchlist, STOCK Act trade alerts, advanced trade filters, a Pro badge, and a shorter refresh interval. Checkout is live Stripe Checkout (`$1.99/mo` or `$19.99/yr`, save 16%) opened in Chrome Custom Tabs. The rollcalltrack.com Worker owns the Stripe session and the entitlement.
- **Ads:** the app does not ship an ad SDK. WebViews inject CSS and block ad hosts (`googlesyndication.com`, `doubleclick.net`, and the related AdSense endpoints) so site ad slots do not render.

## Architecture

- Kotlin, Jetpack Compose, a single activity, and a `StateFlow` view model.
- `FeedParsers` reads the server-rendered vote, trade, and member HTML. No API secret is required for browsing.
- `SecureStore` keeps an anonymous UUID (`app_user_id`) in `EncryptedSharedPreferences`, plus the receipt email, the last Checkout session id, the entitlement cache, watchlist, and alert baseline. The id matches `[A-Za-z0-9_-]{1,200}`.
- Checkout opens `https://rollcalltrack.com/pro/checkout?plan=monthly|yearly&app_user_id=<id>` and adds `&email=` when a receipt address is already saved. No payment secret is in the APK.
- After Stripe, the welcome page opens `rollcalltrack://pro/activate?session_id=cs_...`. The app reads `session_id`, calls `/api/pro/status`, stores a returned email, and unlocks Pro when `active` is true.
- Entitlement checks call `https://rollcalltrack.com/api/pro/status` with `app_user_id`, and optionally `email` and `session_id`. The JSON is `{ "active": boolean, "status": "none"|"active"|"trialing"|"past_due"|"canceled"|"incomplete", "plan"?, "updatedAt"?, "email"? }`. `active: true` unlocks Pro. Non-200 responses and HTML do not clear a cached Pro subscription (seven-day offline grace).
- Settings › Pro and the paywall both restore by this device's id, or by the email used at Stripe Checkout. A successful restore saves that email and unlocks Pro.
- Requests send `User-Agent: RollCallTrack-Android/<versionName>`.
- **Update alerts:** first launch can ask once for an email. **Skip for now** stores `onboarding_email_seen` and the app stays fully usable. The weekly Congress & trades newsletter is a separate checkbox, off until the user turns it on. Submit is `POST /api/app/subscribe` (`source` `onboarding` or `settings`). Settings has the same card for anyone who skipped, and shows a saved address so the newsletter choice can be updated.
- **In-app updates:** once per launch, at most every 6 hours, `GET /api/app/latest`. A newer `versionCode` that the user has not dismissed shows a banner. The download opens only when the URL starts with `https://rollcalltrack.com/` or `https://github.com/designbycone-create/rollcalltrack-app/`. A failed check stays quiet.
- Release builds set `debuggable=false`, `allowBackup=false`, and `usesCleartextTraffic=false`, and are minified.

## Pro checkout

Monthly is `$1.99/mo`. Yearly is `$19.99/yr` (Save 16%). Stripe charges those amounts on the Worker. The app only redirects and verifies.

Restore Purchase is on the paywall and under Settings › Pro. Leave the email blank to check this install, or enter the Stripe receipt email. The welcome page's "Open RollCallTrack App" button is the return path after Checkout.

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
