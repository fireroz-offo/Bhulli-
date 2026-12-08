# BHULLI KA KHTA (भुल्ली का खाता)
Offline-first Android ledger. Package `com.bhullikakhta.app`, minSdk 26 (Android 8.0), target/compile SDK 34.

## Build APK
- GitHub: upload `bhulli-ka-khta.zip` to repo root -> **Unzip Project** workflow runs -> it triggers **Build APK** -> download APK from Actions artifacts.
- Local: open in Android Studio (Koala+) and Run, or `gradle :app:assembleDebug` (Gradle 8.9, JDK 17). APK: `app/build/outputs/apk/debug/`.
- Signed release: add secrets/env KEYSTORE_PATH, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD.

## Status
This code was written but NOT compiled or run on a device by the author. Fix any compile errors on first build.
Not yet implemented: Supabase sync, WorkManager, restore UI, encrypted backup, notifications, edit sale, SaleItems/Categories/BackupHistory/Users tables, global search beyond customers, PDF/CSV for individual reports (one combined CSV + customer PDF exist).
Money is stored in paise (Long). Credit sale posts one Udhaar to ledger; reports count the sale once. Payments are manual records only (no payment integrations).
