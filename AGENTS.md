# Development Guidelines — Android TV Media Remote (`PlayMPV`)

## 🎯 Target Platforms & Distribution

- **First-Class Targets**: Android TV / Google TV & Android Mobile (API 26+, `arm64-v8a` / `armeabi-v7a`).

---

## 🧉 Identity & Tone

- User-facing UI copy, logs, and scripts embrace an authentic, friendly Argentine tone (_"ojo al piojo"_, _"joyita"_, _"cortala de una"_, _"más manija"_).
- Internal Kotlin code remains clean, modular, and strongly typed by feature.
- Every file/class must have a header KDoc/comment explaining what it does and how to use it.
- Every comment must be in Argentine Spanish.
- Carpincho-inspired warm amber/dark colorscheme.
- Conventional commits with title AND body in Argentine Spanish (friendly Argentine tone); never add `Co-Authored-By` or AI attribution.

---

## 🏗️ Architecture & Technical Overview

Unified Android TV & Mobile media client and remote controller built with **Kotlin + Jetpack Compose + Compose TV**.

- **Core** (`app/src/main/java/ar/carpincho/plaympv/core/`):
  - `AppContainer.kt`: manual DI container.
  - `network/`: `CarpinchoNetwork`, `UrlAuthHelper`, `HttpResult`.
  - `discovery/`: LAN subnet & service discovery (`SuiteServiceDiscovery`, `SubnetDetector`).
  - `storage/`: `DataStoreAppPreferences`, `AndroidKeystoreCredentialVault`, `CacheCodec`.
- **Features** (`feature/`):
  - `rockola/` (default port `17290`): remote & `local_player` WebSocket sync.
  - `links/` (default port `17292`): stream/IPTV catalog & playback.
  - `dragon/` (default port `17296`): series/movies remote catalog & streaming.
  - `archivos/` (default port `17298`): Dufs HTTP/WebDAV browser.
  - `youtube/`: embedded YouTube playback & watch progress sync.
- **Players** (`player/`): `libmpv` native player (`PlayerActivity`) & Media3 `ExoPlayerActivity`.
- **ADB Utilities**:
  - `deploy.sh`: builds release APK (incremental, `--force` to rebuild) and installs over ADB (USB/TCP).

---

## ✅ Mandatory Verification & Quality Standards

Whenever changes are made to Kotlin/Android code, **always** execute before finalizing:

1. **Unit Tests**: `./gradlew testDebugUnitTest`
2. **Lint & Build**: `./gradlew lintDebug assembleDebug`
3. **Security Hygiene**: Never commit `keystore.properties` or `local.properties`. Use RFC 5737 / generic test IPs and credentials in unit tests.
4. **Commit**: After completing and verifying each change, create a conventional commit with both title and body in Argentine Spanish (friendly Argentine tone); never add `Co-Authored-By` or AI attribution.

### Force TDD

Whenever changes are about to be made, first create the tests, make sure they fail, and then start implementing the changes.
