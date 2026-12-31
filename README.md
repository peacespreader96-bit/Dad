# AMJAD — A Son's Gift

Ultra-lightweight Kotlin Android app (SDK 35, Kotlin 2.1, AGP 8.7.3) built for saving Facebook & Facebook Lite Reels directly to Gallery via your own FastAPI server.

## Features
- **SON'S GIFT Splash Screen**: Animated golden sparkle splash with Dad's portrait.
- **Dad Portrait Background**: Clean auto-cropped full-screen portrait behind glassmorphic cards.
- **Facebook & Facebook Lite Support**: Works via **Share → AMJAD** AND via the **Facebook-only floating button** (automatically hides whenever Facebook / FB Lite is closed).
- **In-App API Relay Setup**: Change Server URL or API Key anytime without rebuilding the APK.
- **GitHub Auto-Updater**: Checks `peacespreader96-bit/Dad` Releases and installs new signed APKs in one tap.

## One-Time Permanent Keystore Setup (for Seamless Future Updates)
Generate your permanent keystore once (works on PC or in **Termux** on Android):

```bash
keytool -genkey -v -keystore amjad-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias amjad
base64 -w 0 amjad-release.jks > keystore_base64.txt
```

Then go to **GitHub Repo → Settings → Secrets and variables → Actions → New repository secret** and add:
1. `KEYSTORE_BASE64` — full contents of `keystore_base64.txt`
2. `KEYSTORE_PASSWORD` — your keystore password
3. `KEY_ALIAS` — `amjad`
4. `KEY_PASSWORD` — your key password

## How to Build & Push an Auto-Update
1. Upload all files from this ZIP to `https://github.com/peacespreader96-bit/Dad`.
2. Push a version tag (or create a Release tag like `v1.0.1` in GitHub's **Releases** tab).
3. GitHub Actions compiles the signed `AMJAD-v1.0.1.apk` in ~1–2 minutes and attaches it to the Release automatically.
4. Next time AMJAD opens on your dad's phone, it pops up **Update Available → Download & Install**.
