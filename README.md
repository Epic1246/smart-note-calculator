<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="72" height="72" alt="Smart Note Calculator icon" />

# Smart Note Calculator

**A tactile, sunlit-desk calculator where every number carries its story.**

[![Latest Release](https://img.shields.io/github/v/release/Epic1246/smart-note-calculator?style=flat-square&color=2E7D32&label=)](https://github.com/Epic1246/smart-note-calculator/releases/latest)
[![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/Epic1246/smart-note-calculator/releases/latest)

<p>
  <a href="#privacy-first">
    <img src="https://img.shields.io/badge/ZERO_PERMISSIONS-100%25_OFFLINE_%C2%B7_NO_ADS_%C2%B7_NO_TRACKING-0D9488?style=for-the-badge&labelColor=0F172A&logo=adguard&logoColor=2DD4BF" alt="Zero Permissions · 100% Offline · No Ads · No Tracking" height="36" />
  </a>
</p>

<a href="https://github.com/Epic1246/smart-note-calculator/releases/latest/download/SmartNoteCalculator.apk">
  <img src="https://img.shields.io/badge/DOWNLOAD_APK-Latest_Release-2E7D32?style=for-the-badge&logo=android&logoColor=white" alt="Download Latest Smart Note Calculator APK" height="64" />
</a>

<br/>
<br/>

<sub><a href="https://github.com/Epic1246/smart-note-calculator/releases/latest">Latest Release (Signed APK &amp; Source Code ZIP)</a></sub>

</div>

---

## Screenshots

<p align="center">
  <a href="https://raw.githubusercontent.com/Epic1246/smart-note-calculator/main/docs/screenshots/calculator-notes.jpg"><img src="docs/screenshots/calculator-notes.jpg" width="32%" alt="Calculator — Write notes on numbers" /></a>
  <a href="https://raw.githubusercontent.com/Epic1246/smart-note-calculator/main/docs/screenshots/history-ledger.jpg"><img src="docs/screenshots/history-ledger.jpg" width="32%" alt="History Ledger — Every calculation, saved" /></a>
  <a href="https://raw.githubusercontent.com/Epic1246/smart-note-calculator/main/docs/screenshots/math-notebook.jpg"><img src="docs/screenshots/math-notebook.jpg" width="32%" alt="Math Notebook — Solve ratios in seconds" /></a>
</p>

<p align="center">
  <sub>Click any screenshot to open full resolution and zoom.</sub>
</p>

---

<a id="privacy-first"></a>

🛡️ **Zero permissions, 100% offline by design** — no internet permission in the manifest, no storage or runtime permission prompts, no ads, no tracking, and no cloud sync; every calculation and note stays strictly on your device.<br/>
✅ **Label numbers as you calculate** — long-press any figure to attach a note, so you never wonder what a total was for.<br/>
✅ **Instant offline sorting** — groceries, rent, dining, bills, and 19 categories auto-sort in `<1 ms` in English and Turkish, and remember your manual picks.<br/>
✅ **A ledger that never forgets** — swipe down to a ruled notebook with search, date filters, custom groups, soft-delete recovery, and auto-synced `.txt` backups in `Documents/`.<br/>
✅ **Sunlit desk craft** — pearl-ivory hardware, archival cotton paper, and natural oak wood built to feel like a real desk.<br/>
✅ **Everyday math, one swipe right** — graph-paper tools for direct &amp; inverse ratios, download ETAs, and unit-price comparisons.<br/>
✅ **Scientific mode on flip** — swipe the keypad for a 3D coin-flip into scientific functions and a retro solar LED strip.

## Tech Highlights

- **Exact Arithmetic:** Hybrid `BigRational` + 64-digit `BigDecimal` engine—zero rounding drift across fractions, percentages, powers, and scientific functions.
- **120Hz Smoothness:** Zero-recomposition Jetpack Compose keypad, pre-warmed full-res `drawable-nodpi` WebP assets, off-main-thread haptics, SQL-windowed pagination + 4,096-entry LRU cache for 10,000+ notes, and a `<1 ms` O(1) offline categorizer.
- **Hardened &amp; Offline:** Atomic Room transactions, 11 JVM unit test suites, R8 Full Mode, zero network permissions, and Android 15/16 16 KB page-size alignment.

---

## Build

Requires **JDK 21** and the **Android SDK** (Compile SDK 36).

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

> Locally, `:app:assembleRelease` produces an unsigned R8 Full Mode APK unless the signing environment variables in [docs/RELEASE_BUILD.md](docs/RELEASE_BUILD.md) are configured.

[Architecture](docs/ARCHITECTURE.md) · [Design System](docs/DESIGN_SYSTEM.md) · [Release &amp; Signing](docs/RELEASE_BUILD.md) · [Changelog](docs/CHANGELOG.md) · [Contributing](CONTRIBUTING.md) · [License (GPLv3)](LICENSE)
