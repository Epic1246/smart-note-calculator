# Changelog

## v2.1.8
- **Scientific Mode UX & Error Clarity:** Balanced unclosed parentheses in `=` history snapshots and result notes while rejecting empty open parentheses; added safe post-error recovery on fresh inputs without disrupting live mid-typing (`1 ÷ 0.5`, `ln(0.5)`, `tan(90.5)`, `√(-4 + 20)`); preserved `DEG`/`RAD` angle mode across `C` clears; added one-shot auto-reset for consumed `2nd` and `hyp` modifiers; and separated out-of-domain errors (`Out of domain` / `Tanım aralığı dışı`) from undefined asymptotes (`Undefined operation` / `Tanımsız işlem`).

## v2.1.3
- **Updated App Launcher Icon:** Replaced the launcher icon with the new spiral-notebook artwork on a crisp `#FFFFFF` background, generating single-pass Lanczos-downsampled density-exact adaptive foregrounds (`mipmap-mdpi` through `mipmap-xxxhdpi`, `108px`–`432px`) and matching square & circular legacy icons framed cleanly for both square/squircle and round launcher masks.

## v2.1.2
- **Asset & Repository Hygiene:** Losslessly stripped embedded image metadata from documentation screenshots (bit-for-bit identical pixel output) and refreshed release packaging metadata with zero runtime or performance changes.

## v2.1.1
- **Clean Fresh Installs & Strict Offline Privacy:** Disabled Android Cloud Auto Backup and Device Transfer restore (`android:allowBackup="false"` with explicit exclude-all `backup_rules.xml` and `data_extraction_rules.xml`) so reinstalling the app always opens with a clean LCD and empty history unless a local `Documents/` ledger backup is intentionally kept or restored.

## v2.1.0
- **One-Tap Category Change Inside Note Editor:** Once a number is long-pressed to open `DirectTokenNoteEditor`, tapping the category pill now opens the 19-category picker immediately (no second long-press needed), while keeping LCD chips, detail popovers, and the Label Archive free of accidental taps.
- **Smoother 120Hz Page Transitions & Lighter Runtime:** Added process-scoped full-resolution `DeskTextureCache` with GPU `prepareToDraw()` and background secondary asset pre-warming; pre-warmed offscreen desk surfaces with per-surface state slicing and non-clipping 1:1 hardware layers during active desk glides; eliminated idle Choreographer wakeups in `WindowSunlightReflectionOverlay` and offscreen cursor blinks; hoisted shared `BlurMaskFilter` paints and GPU RenderNodes across History cards; split static vs. scroll-synced graph grid layers in Math Notebook; and moved `KeyVibrationEngine` Binder IPC off the main thread.
- **Repository & Licensing:** Added GNU General Public License v3.0 (`LICENSE`), `NOTICE`, `CONTRIBUTING.md`, `SECURITY.md`, GitHub issue/PR templates, organized README screenshots into `docs/screenshots/`, and polished `README.md`.

## v2.0.9
- **Intentional Category Picker Gesture:** Restricted opening the category picker exclusively to **pressing and holding** (`150 ms`) on the category icon/badge inside the open inline note editor (`DirectTokenNoteEditor`), removing accidental single-tap category triggers from LCD chips, note detail popovers, and the Label Archive.

## v2.0.8
- **Main-Calculator Category Picker & Direct History Transfer:** Removed accidental tap-to-change-category triggers from History cards so tapping anywhere on a history note transfers directly into the calculator; added direct one-tap category switching on the category emoji in both Smart Flow and Ledger List modes on the main calculator LCD.
- **Deleted Notes Search & Date Filter + High-Volume SQL Pagination:** Added search and date filtering (matching either creation or deletion dates) inside the Deleted Notes modal; upgraded History and Deleted pipelines to SQL `LIMIT` progressive windowing (`120`/`100`), composite-index date-range pushdown, lightweight SQL distinct-year/count queries, lazy `Groups` tab collection, and progressive windowing on Category and Group detail views.
- **Bilingual History Backup Filenames & Contents:** Localized both the auto-synced and manually exported ledger files (`Documents/NoteCalculator_History.txt` in English, `Documents/NotluHesap_Gecmis.txt` in Turkish) with in-place rename on language change, normalized default titles (`Calculation`/`Hesaplama`), and seamless cross-language auto-discovery.
- **LCD Monochrome Polish:** Matched the LCD `=` indicator color directly to the empty-state `0` monochrome ink (`CasioLcdInk` at 56% alpha).

## v2.0.7
- **Memory & APK Size Optimization:** Moved all 10 raster textures and key atlases to `res/drawable-nodpi/` and converted artwork to high-fidelity/lossless WebP (81% drawable size reduction; prevents 3×–4× density upscaling on high-DPI phones and eliminates GPU texture limit risks). Scientific atlas cropping is now dynamically derived from bitmap dimensions.
- **Transactional Persistence & Custom Category Backup:** Wrapped multi-step `HistoryRepository` mutations (group create/update, backup import, label backfill, category override saves) in atomic Room transactions; added lossless export/import of custom category overrides (`CUSTOM CATEGORIES` / `ÖZEL KATEGORİLER`) in `Documents/NotluHesap_Gecmis.txt`.
- **Hardened JSON Parser:** Added EOF bounds checking in `parseString()`, UTF-8 BOM handling, strict number & `\uXXXX` validation, `Locale.ROOT` formatting, and a 128-level recursion guard in `BackupJsonCodec`.
- **Modularization & Test Coverage:** Split `CalculatorViewModel` (`CalculatorUiModels`, `HistoryLedgerAggregator`) and `HistoryNotebookSurface` (`HistoryNotebookCards`, `HistoryDateFilterDialog`), unified LRU caching across Categories and Label Archive, added official Gradle 9.3.1 wrapper (`./gradlew` / `gradlew.bat`), and added 4 new unit test suites (`BackupJsonCodecTest`, `DeskMathCalculatorsTest`, `HistoryLedgerAggregatorTest`, `HistoryRepositoryTest`).

## v2.0.6
- Added `bütçe` / `budget` (`finance` 💳) and `yol` / `yol parası` / commute fare terms (`transport` 🚗) to the offline categorizer with collision-free unit tests.

## v2.0.5
- Added side-by-side `Backup` and `Restore` (opening directly to `Documents/`) controls in the History Notebook header.
- Removed ellipsis truncation on long-press history calculation details so full multi-line notes wrap cleanly onto the ruled lines.
- Refined feathered card translucency and implemented high-volume ledger architecture (composite SQLite indexes in `MIGRATION_5_6`, zero-row SQL counts/existence checks, 4,096-entry LRU cache, 120 ms search debounce, progressive windowing, and lazy tab flow collection).

## v2.0.4
- Fixed History scroll anchoring so History always opens at the newest bottom entry unless manually scrolled upward.
- Made 150 ms long-press calculation details stay visible until returning to the calculator and reopening History.
- Enabled explicit Android Auto Backup & Device Transfer rules and strengthened startup recovery for `Documents/NotluHesap_Gecmis.txt`.

## v2.0.0 – v2.0.3
- Released `com.notecalculator` v2.0 with marbled-metallic chassis texture, DSEG14 Classic solar LED status panel, 12-pack (~27,450 term) offline bilingual categorizer, hardened hybrid `BigRational` + 64-digit `BigDecimal` scientific math engine, unified 150 ms app-wide long-press, borderless feathered ruled history cards, multi-device aspect-ratio compatibility, and permanent release signing.
