# Architecture Overview

Smart Note Calculator is an offline-first Android application built with **Kotlin**, **Jetpack Compose**, **Room**, and a custom hybrid exact arithmetic engine (`BigRational` + 64-digit `BigDecimal`).

---

## 1. Hybrid Exact Math Engine (`domain/math/`)

### Exact Rational + 64-Digit `BigDecimal` Core (`BigRational.kt`, `MathEngine.kt`)
- **Zero Rounding Drift on Rational Arithmetic:** Basic operations (`+`, `−`, `×`, `÷`, `%`, unary `−`, integer powers, exact modulo) run on reduced `BigInteger/BigInteger` fractions (`BigRational`) up to 2048 bits (~616 decimal digits) with lazy decimal conversion.
  - Examples: `(1 ÷ 3) × 3 − 1 == 0`, `(1 ÷ 3)² × 9 − 1 == 0`, `((1 ÷ 3) + 1E30) − 1E30 == 1/3`, `1 ÷ ((1 ÷ 3) × 3 − 1)` cleanly reports divide-by-zero.
- **64-Digit `BigDecimal` & Precision-Tracked Fallback:** When expressions exceed the rational bit bound or invoke transcendentals, evaluation switches to `MathContext(64, RoundingMode.HALF_UP)`.
  - Values carry an `isApproximate` flag so cancellation noise cleanup snaps proven rounding residue without erasing legitimate 62–64 digit differences or tiny non-zero values like `e^(-35)` or `sin(1E-15 rad)`.
  - `^0.5` and `^(1/3)` route directly to 64-digit Newton-Raphson `sqrt` and `cbrt`.
  - `RAD` trigonometry applies 64-digit `2π` range reduction; `ln`, `log₁₀`, `log₂`, `eˣ`, `xʸ`, and hyperbolic functions use overflow/underflow-free decomposition up to `|exp| ≤ 9999`.
- **Safety Bounds:** Maximum parenthesis nesting `64`, parser recursion depth `96` (prevents `StackOverflowError` on deep unary chains), zero-scale normalization, and distinct undefined-operation (`MathErrorCode.DOMAIN_ERROR`) vs. out-of-domain (`MathErrorCode.OUT_OF_DOMAIN`) error reporting.

### Canonical Number Invariant (`NumberFormatter.kt`)
- Internal number tokens (`NumberToken.rawValue`) and persisted history results (`HistoryEntity.canonicalResult`) ALWAYS use pure dot-decimal notation (`12500.75`, optional leading `-` or scientific `E`).
- Display formatting adds narrow non-breaking spaces (`\u202F`) as thousands separators while keeping `.` as the decimal separator.
- Scientific notation thresholds (`|x| ≥ 1E15` or `0 < |x| < 1E-8`) are evaluated before scaling so tiny values never collapse to zero and huge values never allocate excessive digits.

### Pure Input Reducer (`CalculatorInputReducer.kt`)
- All keypad taps, parentheses, sign toggles, scientific function/constant insertion, implicit multiplication (`2(3+4)`, `2π`, `2sin(30)`), commercial percentage (`200 + 10% = 220`), cursor-aware mid-number editing (`ExprCursor.Between` / `ExprCursor.InNumber`), and canonical history insertion are isolated in a pure, Android-free state machine.

### Desk Math Helper Calculators (`DeskMathCalculators.kt`)
- **Bidirectional Direct & Inverse Proportion:** Solves for `X` (`solveProportion`) or reverse-solves for `C` (`solveProportionForC`) using exact rational + 64-digit arithmetic with zero-divisor and overflow guards.
- **Download Speed & ETA:** Supports `KB`/`MB`/`GB`/`TB` and `KB/s`/`MB/s`/`Mbps`/`Gbps`, remaining size, adaptive precision for slow speeds, `59.95 s` minute rollover cutoff, O(1) guards for extreme sub-second/multi-century durations, and localized clock/date ETA formatting.
- **Unit Price Comparator:** Exact rational + 64-digit comparison across weight (`g`/`kg`), volume (`mL`/`L`), and count (`pc`) with cross-unit conversion, exact equality detection on repeating fractions (e.g., `300 g @ 10` == `600 g @ 20`), per-unit difference, and savings percentage.

---

## 2. Offline Bilingual Auto-Categorizer (`domain/categorizer/`, `assets/categorizer/`)

- **Modular Dictionary Packs:** Dynamically discovers and merges `categories.json` and 12 bilingual packs (`pack_01..12_ext_*.json`, ~27,450 indexed TR/EN keywords and global brands across 19 categories) asynchronously on `Dispatchers.Default` with zero UI-thread blocking.
- **Zero-Reflection O(1) Indexing (`NoteCategorizerEngine`):**
  - Parsed via `BackupJsonCodec.parseRawJson` into 3 lookup layers:
    1. **Level 1 (`phrases` & multi-word brands):** Indexed by first normalized token.
    2. **Level 2 (`exact` & short brands `≤ 3` chars):** Direct hash lookup.
    3. **Level 3 (`prefix` & long brands `≥ 4` chars):** 3-char bucketed lookup with per-token longest-stem priority so specific roots beat shorter accidental prefixes (e.g., `bookshelf > book`).
  - Locale-independent Turkish ASCII folding (`İ/I/ı → i`, `Ş/ş → s`, `Ğ/ğ → g`, `Ü/ü → u`, `Ö/ö → o`, `Ç/ç → c`) + diacritic stripping + apostrophe/hyphen dual indexing.
  - Active system language (`tr` vs `en`) + universal brands are scanned first, falling back to the secondary language if unmatched.
- **Personal Category Overrides:** Any manual category change is saved to Room (`user_category_overrides`), takes absolute top priority (Step 1), and is exported/restored in text backups.

---

## 3. 120Hz Rendering, Memory Efficiency & Modular UI (`ui/`)

- **Refresh Rate Lock (`MainActivity.kt`):** Requests the highest supported refresh rate at native resolution via both `preferredDisplayModeId` and `preferredRefreshRate` so LTPO displays stay locked at 120Hz between rapid keystrokes.
- **Zero-Allocation Touch & Draw Pipeline (`PhotorealisticKeypad.kt`, `PhotorealisticCalculator.kt`):**
  - Single unified multi-touch pointer router (`awaitPointerEventScope`) with O(1) hit-testing and swipe cancellation.
  - Direct-imperative fingertip controller (`CoroutineStart.UNDISPATCHED`) mutates `Animatable` values read strictly inside `Canvas` / `graphicsLayer` scopes (0 recompositions per keypress).
  - Pre-allocated paints, shaders, and vibration effects (`KeyVibrationEngine` over a conflated `Channel` on `Dispatchers.Default` — 0 ms UI-thread Binder IPC).
  - All raster artwork lives in `res/drawable-nodpi/` encoded as high-fidelity/lossless WebP so Android never density-upscales 2K textures 3×–4× on high-DPI phones, keeping bitmap RAM low (~28 MB) and eliminating `GL_MAX_TEXTURE_SIZE` crashes.
- **High-Volume Ledger Performance (`HistoryLedgerAggregator.kt`, `HistoryNotebookSurface.kt`, `DeletedHistoryModal.kt`):**
  - Modular UI split across `HistoryNotebookSurface`, `HistoryNotebookCards`, `HistoryDateFilterDialog`, `CalculatorUiModels`, and `HistoryLedgerAggregator`.
  - Shared 4,096-entry epoch-backed LRU cache eliminates duplicate JSON decoding across History cards, Deleted Notes search, cached search (`120 ms` debounce), Auto-Categories, and Label Archive.
  - SQL-windowed progressive pagination (`LIMIT 120` active / `LIMIT 100` deleted, expanding on scroll) paired with composite-index date-range pushdown (`toContiguousMillisRange`), lightweight `SELECT COUNT(*)` & distinct-year SQL queries, strictly lazy tab-scoped flow collection (`Categories` and `Groups` tabs never scan full history when viewing `All Notes`), progressive windowing on Category/Group detail views, and split `plain`/`labeled` `LazyColumn` `contentType` pools keep 10,000+ record active and deleted archives instantaneous.

---

## 4. Transactional Local Persistence & Zero-Permission Backups (`data/`)

- **Undeletable Room Schema (`AppDatabase` v6):**
  - Tables: `calculation_history` (with composite indexes on `(deletedAtMillis, createdAtMillis, id)` and `(createdAtMillis, id)`), `label_archive`, `history_groups`, `history_group_items`, and `user_category_overrides`.
  - Strict zero-SQL-`DELETE` design: records, groups, memberships, and overrides use soft-delete timestamps / `isActive` flags so deleted notes can always be recovered.
  - All multi-step mutations (`createGroup`, `updateGroup`, `saveUserCategoryOverride`, `backfillLabelsFromHistory`, `mergeImportedRecords`) run inside atomic Room transactions via `TransactionRunner`.
- **Hardened Codecs (`BackupJsonCodec.kt`, `HistoryTextCodec.kt`):**
  - Zero-dependency RFC-8259 JSON parser with UTF-8 BOM support, bounds checks, strict number/unicode validation, and a `128`-level nesting guard against stack overflow.
  - Human-readable, lossless UTF-8 text ledger localized by active language (`Documents/NotluHesap_Gecmis.txt` in Turkish, `Documents/NoteCalculator_History.txt` in English) encoding active records, soft-deleted records, groups, label archive, and custom category overrides (`CUSTOM CATEGORIES` / `ÖZEL KATEGORİLER`).
- **Zero-Permission Sync & Recovery (`DocumentsSyncManager.kt`):**
  - Continuously writes updates with adaptive debounce (`450 / 900 / 1500 ms`) via Scoped Storage `MediaStore.Files` (API 29+, renaming in place on language switch) or app-scoped external Documents (API 24–28).
  - Auto-discovers and imports existing backups in either language (`NotluHesap_Gecmis*.txt` or `NoteCalculator_History*.txt`) on startup/resume before write-sync starts, disables Android Cloud Auto Backup (`android:allowBackup="false"`, exclude-all `backup_rules.xml` & `data_extraction_rules.xml`) so fresh installs start cleanly and data stays 100% local, and provides one-tap SAF export/restore opening directly into `Documents/`.
