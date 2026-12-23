# Release Build & Signing Guide

## Production Configuration
- **Application ID:** `com.notecalculator` (`namespace = "com.example"`)
- **Min / Target / Compile SDK:** `24` (Android 7.0) / `36` / `36`
- **Gradle Wrapper:** Gradle `9.3.1` (`./gradlew` / `gradlew.bat`), JDK `21`
- **R8 Full Mode & Optimization:**
  - `android.enableR8.fullMode=true`
  - `android.nonTransitiveRClass=true`
  - `isMinifyEnabled = true`, `isShrinkResources = true`, `isCrunchPngs = true`, `isDebuggable = false`
  - `androidResources { localeFilters += setOf("tr", "en") }`
  - `jniLibs.useLegacyPackaging = false` (Android 15/16 16 KB page-size alignment)
  - `res/drawable-nodpi/` WebP artwork eliminates density upscaling and keeps APK size compact (~3.5–4 MB)
- **ProGuard Rules ([app/proguard-rules.pro](../app/proguard-rules.pro)):**
  - `-allowaccessmodification` and `-repackageclasses 'o'`
  - Strips debug logging (`Log.v/d/i`) and Kotlin `Intrinsics` null-check string allocations from hot 120Hz paths
  - Preserves `AndroidViewModel(Application)`, Room `RoomDatabase` / `@Entity` / `@Dao` / `*_Impl` classes, and math/state enums (`MathOp`, `MathFunc`, `MathConst`, `AngleMode`, `KeypadMode`)

---

## Local Build & Verification

Run the full JVM unit test suite (11 test classes covering exact math, input reducer, ViewModel flows, locale resources, desk calculators, categorizer, JSON/text codecs, history aggregation, and transactional repository logic):

```bash
./gradlew :app:testDebugUnitTest
```

Build the R8 Full Mode release APK:

```bash
./gradlew :app:assembleRelease
```

---

## Release Signing

Configure the following environment variables locally — or as **GitHub Repository Secrets** for automated tag releases — using your permanent upload keystore (`keyAlias = "upload"`):

| Variable | Description |
|---|---|
| `KEYSTORE_PATH` (local) / `KEYSTORE_BASE64` (CI) | Path to PKCS12/JKS keystore file, or Base64-encoded keystore for GitHub Actions |
| `STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Key password for alias `upload` |

Using a single permanent keystore across releases ensures every future APK installs seamlessly over previous versions without uninstalling or losing local history.
