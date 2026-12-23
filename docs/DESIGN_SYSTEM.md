# Design System & Interaction Guide

Smart Note Calculator is designed around a warm, sunlit studio desk aesthetic — blending tactile desk hardware with archival paper stationery.

---

## 1. Desk Workspace Layout (`DeskWorkspaceScreen.kt`)

Three physical surfaces share a continuous 2D oak desk (`img_desk_light_oak.jpg`) that pans 1:1 with user gestures using pure GPU `graphicsLayer { translationX / translationY }` transforms and unified calm accelerated glide timing (`DeskSingleGlideEasing`):

- **Center — Physical Calculator:** Marbled-metallic pearl-ivory calculator chassis with recessed monochrome LCD, retro solar LED status strip, and 4×5 circular keycap grid.
- **Above — History Ledger Notebook:** Swipe down from below the LCD to reveal the lined archival ledger notebook (`Hesap Defteri` / `History Ledger`). Always opens at the bottom (newest entries) unless manually scrolled up.
- **Left — Grid Math Notebook:** Swipe right from below the LCD to reveal the 24 dp graph-paper notebook housing Download Speed & ETA, Direct/Inverse Ratio, and Unit Price Comparator tools.

---

## 2. Physical Calculator Chassis & Keypad (`PhotorealisticCalculator.kt`, `PhotorealisticKeypad.kt`)

- **Aspect-Ratio Lock:** The chassis locks its native aspect ratio across both width and height so circular keys never distort on tall 21:9/22:9 phones, foldables, or tablets; hardware engravings scale proportionally to chassis width so large system font settings never clip them.
- **Solar Panel Retro LED Strip (`SolarRetroLedPanel`):** Uses `DSEG14 Classic` 14-segment typography inside the solar panel window. Idle segments stay subtly recessed with zero animation; active scientific states (`2ND`, `RAD`, `HYP`, `MEM`) light up in crisp crimson LED, and math errors blink `ERROR` cleanly.
- **Fixed 4×5 Standard Layout:**
  - Row 1: `C` | `()` | `%` | `÷`
  - Row 2: `7` | `8` | `9` | `×`
  - Row 3: `4` | `5` | `6` | `−`
  - Row 4: `1` | `2` | `3` | `+`
  - Row 5: `±` | `0` | `.` | `=`
  - `⌫` stays anchored to the bottom-right corner of the LCD display (with an extended right-edge touch zone) to keep the 4×5 grid symmetrical.
- **3D Coin-Flip Scientific Mode:** Swiping horizontally across the keypad flips all 20 circular keys in-place using staggered 3D coin-flip physics (`560 ms` wave, parabolic lift, dynamic shadow, and rim shading). Toggling `2nd` or `hyp` depresses the active key in a shaded state and flips only the keys whose function changes; once a `2nd` or `hyp` function is pressed, the consumed modifier(s) automatically reset to default.
- **Tactile Feedback & Optional Fingertip Overlay:** Rapid `30 ms` key depression with crisp spring return (`stiffness = 2200`, `dampingRatio = 0.84`), off-main-thread hardware vibration (`34 ms` standard / `88 ms` emphasis), and an optional toggleable fingertip overlay (`FingertipPressOverlay`).

---

## 3. Editorial Typography & LCD Expression Canvas (`ExpressionDisplayCanvas.kt`, `Type.kt`)

- **Font Pairing (Full Turkish & Latin Support):**
  - **Editorial Notes & Headings:** `Newsreader` (serif, optical size & italic axes)
  - **Numbers & Results:** `JetBrains Mono`
  - **Micro Labels & Controls:** `Plus Jakarta Sans`
  - **Hardware Status Panel:** `DSEG14 Classic`
- **Unified `150 ms` Long-Press (`AppLongPress.kt`):** Every long-press gesture across the app (labeling a number on the LCD, revealing full multi-line calculation details on a History card, transferring values from the Math Notebook) uses a consistent, device-independent `150 ms` threshold regardless of OEM `ViewConfiguration` timeouts.
- **Cursor-Aware Editing:** Tapping any digit or symbol places a monochrome Casio-style cursor for in-place insertion or editing; holding `⌫` removes whole number tokens + attached operators smoothly.

---

## 4. Archival Notebooks (`PhotorealisticNotebookFrame.kt`, `HistoryNotebookSurface.kt`, `HistoryNotebookCards.kt`, `MathNotebookSurface.kt`)

- **Shared Physical Shell:** Soft cotton-fiber paper texture, 3-layer Gaussian desk shadow, stacked page edges, and stitched left spine.
- **24 dp Pixel-Locked Grid:** All headers, tabs, search inputs, cards, and multi-line wrapped notes snap to exact integer multiples of the 24 dp ruled/grid pitch (`snapHeightToLineGridTop`) so ink always rests cleanly on ruled lines.
- **Feathered Borderless Cards (`whiterRuledPaperCard`):** History, Category, and Group cards use a two-layer softly feathered white paper wash over the ruled lines — brighter in the center for legibility while dissolving softly at the corners so the blue notebook rules remain prominent.
- **History Header & Recovery:** Clean two-row header pairing `Backup` and `Restore` (opening directly to `Documents/`) next to the ledger title, with continuous auto-save status and a `Deleted` recovery menu on the row below.
