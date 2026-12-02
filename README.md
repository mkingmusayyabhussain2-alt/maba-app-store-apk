# MABA App Store — Android App (v1.0.0)

MABA App Store ki asli Android app — store ki website
(https://maba-app-store-live.vercel.app/) WebView ke andar khulti hai.

- **Package:** `com.maba.appstore`
- **Version:** 1.0.0 (versionCode 1)
- **Min Android:** 7.0 (API 24) — Tecno SPARK 10C (Android 13) par chalegi
- **Target:** Android 14 (API 34)
- **Size:** ~94 KB (sirf wrapper; store ka data website se aata hai)

## Kya karti hai

- Store ki website app ke andar kholti hai (WebView, JavaScript + DOM storage on)
- **APK download:** Install button dabate hi APK DownloadManager se
  download hoti hai aur install prompt khulta hai. Website pehchanti hai ke
  request app se aayi hai (User-Agent mein `MABAAppStore/1.0`) aur blob ki
  bajaye seedha download URL deti hai — is liye WebView mein download kaam
  karta hai.
- **Unknown sources:** pehli dafa install par Android ki settings khulti hai
  ("Is source se ijazat dein"); ijazat ke baad install prompt khul jata hai.
- **File upload:** release page (APK + icon) aur profile photo ke liye file
  picker khulta hai.
- **Back button:** pehle WebView history mein peeche, phir app band.
- **Splash + icon:** store jaisa green gol "M".

## Build karna

### Tareeqa 0 — GitHub Actions (asli tareeqa)
Har push par GitHub khud APK banata hai (`.github/workflows/build-apk.yml`):
Actions tab → **Build APK** → run → artifact **maba-app-store-apk** download karo.
Signing ke liye repo secrets chahiye (Settings → Secrets and variables → Actions):
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
Keystore kabhi repo mein nahi jata — sirf secrets se aata hai.

### Tareeqa 1 — manual (bina Gradle daemon ke)
```bash
export ANDROID_HOME=/path/to/android-sdk   # build-tools 34.0.0 + platform android-34
export JAVA_HOME=/path/to/jdk-17
export MABA_KEYSTORE_PASSWORD=...
export MABA_KEY_PASSWORD=...
./build-manual.sh
# Output: app/build/outputs/apk/release/app-release.apk
```

### Tareeqa 2 — Gradle (normal machine par)
```bash
export MABA_KEYSTORE_PASSWORD=...
export MABA_KEY_PASSWORD=...
./gradlew assembleRelease
# Output: app/build/outputs/apk/release/app-release.apk
```
App sirf Android framework use karti hai (koi third-party library nahi),
is liye build mein koi Maven dependency download nahi hoti.

## Install karna (phone par)

1. APK file phone par bhejo (WhatsApp / USB / Drive).
2. APK kholo → **Install** dabao.
3. Agar "Unknown apps" ki warning aaye to **Settings** mein ja kar
   "Allow from this source" on karo, phir wapas aa kar Install dabao.
4. App kholo — store khul jaye gi. Kisi app par **Install** dabao to APK
   download ho kar install prompt khule ga.

## Keystore — ZARURI

Release keystore is project mein **nahi** hai (ye ZIP mein bhi nahi hai):
`keystore/maba-app-store-release.keystore` (alias `maba`).
**Future updates ke liye YEHI keystore chahiye hogi** — is ke bagair nayi APK
purani wali ke upar update nahi ho paye gi (Android same signing key mangta
hai). Password `keystore/keystore-info.txt` mein hai — us file ko mehfooz rakho.
GitHub Actions build ke liye keystore repo secrets mein hai (kabhi repo mein
push nahi hoti).

## Play Store?

Ye APK seedha install ke liye hai. Play Store par dalne ke liye alag se
Google Play Console account chahiye hota hai (one-time $25) — wo alag faisla hai.
