package com.example.ui.viewmodel

import androidx.compose.runtime.Immutable
import com.example.data.DocumentsSyncManager
import com.example.data.HistoryEntity
import com.example.data.HistoryGroupEntity
import com.example.domain.categorizer.CategoryCatalog
import com.example.domain.categorizer.CategoryMeta
import com.example.domain.math.AngleMode
import com.example.domain.math.DeskMathCalculators
import com.example.domain.math.DisplayLayoutMode
import com.example.domain.math.DownloadCalculation
import com.example.domain.math.EvalResult
import com.example.domain.math.ExprCursor
import com.example.domain.math.ExprToken
import com.example.domain.math.FileSizeUnit
import com.example.domain.math.KeypadMode
import com.example.domain.math.ProportionCalculation
import com.example.domain.math.ProportionMode
import com.example.domain.math.ProportionSolveTarget
import com.example.domain.math.SpeedUnit
import com.example.domain.math.UnitPriceCategory
import com.example.domain.math.UnitPriceComparison
import com.example.domain.math.UnitPriceUnit
import java.util.Calendar
import java.util.TimeZone

@Immutable
data class HistoryDateFilter(
    val year: Int? = null,
    val month: Int? = null,
    val day: Int? = null
) {
    val isActive: Boolean get() = year != null || month != null || day != null

    fun matchesTimestamp(
        timestampMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        if (!isActive) return true
        return matchesTimestamp(timestampMillis, Calendar.getInstance(timeZone))
    }

    fun matchesTimestamp(
        timestampMillis: Long,
        reusableCal: Calendar
    ): Boolean {
        if (!isActive) return true
        reusableCal.timeInMillis = timestampMillis
        if (year != null && reusableCal.get(Calendar.YEAR) != year) return false
        if (month != null && (reusableCal.get(Calendar.MONTH) + 1) != month) return false
        if (day != null && reusableCal.get(Calendar.DAY_OF_MONTH) != day) return false
        return true
    }

    /**
     * Matches a deleted history record if EITHER its original creation timestamp OR its deletion
     * timestamp satisfies the selected date filter.
     */
    fun matchesDeletedEntry(
        createdAtMillis: Long,
        deletedAtMillis: Long?,
        reusableCal: Calendar
    ): Boolean {
        if (!isActive) return true
        if (matchesTimestamp(createdAtMillis, reusableCal)) return true
        return deletedAtMillis != null && matchesTimestamp(deletedAtMillis, reusableCal)
    }

    /**
     * Converts contiguous date filters (`year`, `year + month`, or `year + month + day`) into an
     * exact half-open `[startMillis, endMillisExclusive)` epoch range so SQLite can resolve the
     * filter via its composite timestamp index without scanning unrelated years/months.
     * Returns `null` for non-contiguous filters (e.g. month-only or day-only across all years).
     */
    fun toContiguousMillisRange(timeZone: TimeZone = TimeZone.getDefault()): Pair<Long, Long>? {
        val y = year ?: return null
        val m = month
        val d = day
        if (m == null && d != null) return null
        if (m != null && m !in 1..12) return null
        if (d != null && d !in 1..31) return null

        val cal = Calendar.getInstance(timeZone).apply {
            clear()
            set(Calendar.MILLISECOND, 0)
        }
        return when {
            m == null -> {
                cal.set(y, Calendar.JANUARY, 1, 0, 0, 0)
                val start = cal.timeInMillis
                cal.add(Calendar.YEAR, 1)
                start to cal.timeInMillis
            }
            d == null -> {
                cal.set(y, m - 1, 1, 0, 0, 0)
                val start = cal.timeInMillis
                cal.add(Calendar.MONTH, 1)
                start to cal.timeInMillis
            }
            else -> {
                cal.set(y, m - 1, d, 0, 0, 0)
                val start = cal.timeInMillis
                cal.add(Calendar.DAY_OF_MONTH, 1)
                start to cal.timeInMillis
            }
        }
    }

    companion object {
        const val BASE_HISTORY_YEAR = 2026

        fun isLeapYear(year: Int): Boolean =
            (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

        /**
         * Returns the exact number of calendar days for [month] (1..12) in [year].
         * Handles 31-day months, 30-day months, and February 28/29 leap-year rules accurately
         * for 2026 (28 days) and all subsequent years (e.g. 2028 = 29 days).
         */
        fun maxDaysInMonth(
            year: Int?,
            month: Int?,
            currentSystemYear: Int = Calendar.getInstance().get(Calendar.YEAR)
        ): Int {
            if (month == null || month !in 1..12) return 31
            return when (month) {
                4, 6, 9, 11 -> 30
                2 -> {
                    val effectiveYear = year ?: maxOf(BASE_HISTORY_YEAR, currentSystemYear)
                    if (isLeapYear(effectiveYear)) 29 else 28
                }
                else -> 31
            }
        }

        /**
         * Builds the selectable year chips starting strictly from [baseYear] (2026) up to
         * the device's current system clock year, automatically adding 2027, 2028, ... as years progress,
         * plus any saved history entry years >= [baseYear].
         */
        fun buildAvailableYears(
            currentSystemYear: Int = Calendar.getInstance().get(Calendar.YEAR),
            entryYears: Collection<Int> = emptyList(),
            baseYear: Int = BASE_HISTORY_YEAR
        ): List<Int> {
            val topYear = maxOf(baseYear, currentSystemYear)
            val yearSet = LinkedHashSet<Int>()
            for (y in topYear downTo baseYear) {
                yearSet.add(y)
            }
            for (y in entryYears) {
                if (y >= baseYear) {
                    yearSet.add(y)
                }
            }
            return yearSet.sortedDescending()
        }
    }
}

@Immutable
data class ImmutableListBox<T>(
    val items: List<T> = emptyList()
)

@Immutable
sealed class FormattedHistoryToken {
    @Immutable
    data class NumberItem(
        val formattedValue: String,
        val label: String,
        val categoryId: String = "",
        val categoryEmoji: String = ""
    ) : FormattedHistoryToken()

    @Immutable
    data class OperatorItem(val symbol: String) : FormattedHistoryToken()

    @Immutable
    data class ParenItem(val symbol: String) : FormattedHistoryToken()
}

@Immutable
data class HistoryCardUiModel(
    val entry: HistoryEntity,
    val dateLabel: String,
    val groupBadgeText: String,
    val hasGroups: Boolean,
    val tokens: List<FormattedHistoryToken>,
    val hasAnyTokenLabel: Boolean,
    val detailNotesLine: String,
    val primaryCategoryId: String = "",
    val primaryCategoryEmoji: String = "",
    val primaryCategoryColorArgb: Long = 0L,
    val primaryNoteLabel: String = ""
)

@Immutable
data class DeletedHistoryCardUiModel(
    val entry: HistoryEntity,
    val createdLabel: String,
    val deletedLabel: String?,
    val previewLine: String
)

@Immutable
data class LabelArchiveSummary(
    val normalizedKey: String,
    val displayLabel: String,
    val assignedIconKey: String = "",
    val categoryId: String = CategoryCatalog.OTHER_ID,
    val categoryEmoji: String = CategoryCatalog.OTHER.emoji,
    val categoryColorArgb: Long = CategoryCatalog.OTHER.colorArgb,
    val isUserOverridden: Boolean = false,
    val occurrenceCount: Int = 1,
    val totalCanonicalAmount: String = "",
    val lastCanonicalAmount: String = "",
    val lastDetailNote: String = "",
    val lastUsedAtMillis: Long = 0L
)

@Immutable
data class AutoCategorySummary(
    val category: CategoryMeta,
    val noteCount: Int,
    val totalCanonicalAmount: String,
    val latestNotePreview: String,
    val latestActivityMillis: Long
)

@Immutable
data class CategoryPickerTarget(
    val noteLabel: String,
    val currentCategoryId: String,
    val tokenId: Long? = null
)

@Immutable
data class HistoryGroupSummary(
    val group: HistoryGroupEntity,
    val noteCount: Int,
    val memberUuids: Set<String>,
    val totalCanonicalAmount: String,
    val latestNotePreview: String,
    val latestActivityMillis: Long
)

enum class HistoryTab {
    ALL_NOTES,
    CATEGORIES,
    GROUPS
}

enum class DeskZone {
    CALCULATOR,
    MATH_NOTEBOOK,
    HISTORY_NOTEBOOK
}

@Immutable
data class CalculatorUiState(
    val activeZone: DeskZone = DeskZone.CALCULATOR,
    val tokens: List<ExprToken> = emptyList(),
    val liveResult: EvalResult = EvalResult.Empty,
    val justEvaluated: Boolean = false,
    val justFailedEquals: Boolean = false,
    val cursor: ExprCursor? = null,
    val canUndoClear: Boolean = false,
    val layoutMode: DisplayLayoutMode = DisplayLayoutMode.SMART_FLOW,
    val detailTokenId: Long? = null,
    val editingNoteTokenId: Long? = null,
    val fingerAnimationEnabled: Boolean = true,
    // Scientific keypad mode (in-place coin-flip) & angle/hyperbolic modifiers
    val keypadMode: KeypadMode = KeypadMode.STANDARD,
    val isSecondMode: Boolean = false,
    val angleMode: AngleMode = AngleMode.DEG,
    val isHypMode: Boolean = false,
    val hasAnsMemory: Boolean = false,
    // Math Notebook: Ratio / Proportion (bidirectional C <-> X)
    val proportionMode: ProportionMode = ProportionMode.DIRECT,
    val proportionSolveTarget: ProportionSolveTarget = ProportionSolveTarget.SOLVE_X,
    val propA: String = "100",
    val propB: String = "250",
    val propC: String = "40",
    val propX: String = "100",
    val proportionResult: ProportionCalculation = DeskMathCalculators.solveProportion(
        ProportionMode.DIRECT, "100", "250", "40"
    ),
    // Math Notebook: Download Speed & ETA (default 10 GB)
    val dlTotalSize: String = "10",
    val dlSizeUnit: FileSizeUnit = FileSizeUnit.GB,
    val dlDownloaded: String = "",
    val dlSpeed: String = "100",
    val dlSpeedUnit: SpeedUnit = SpeedUnit.MBPS_BIT,
    val downloadResult: DownloadCalculation = DeskMathCalculators.calculateDownload(
        "10", FileSizeUnit.GB, "", "100", SpeedUnit.MBPS_BIT
    ),
    // Math Notebook: Unit Price Comparator (default example: 350 gr — 89 vs 850 gr — 205)
    val upCategory: UnitPriceCategory = UnitPriceCategory.WEIGHT,
    val upQtyA: String = "350",
    val upUnitA: UnitPriceUnit = UnitPriceUnit.GRAM,
    val upPriceA: String = "89",
    val upQtyB: String = "850",
    val upUnitB: UnitPriceUnit = UnitPriceUnit.GRAM,
    val upPriceB: String = "205",
    val unitPriceResult: UnitPriceComparison = DeskMathCalculators.compareUnitPrices(
        UnitPriceCategory.WEIGHT, "350", UnitPriceUnit.GRAM, "89", "850", UnitPriceUnit.GRAM, "205"
    ),
    // History Notebook search, date filter, tabs, categories, groups, deleted notes modal, sync status, label archive & feedback
    val historySearchQuery: String = "",
    val historyDateFilter: HistoryDateFilter = HistoryDateFilter(),
    val historyTab: HistoryTab = HistoryTab.ALL_NOTES,
    val selectedAutoCategoryId: String? = null,
    val selectedGroupUuid: String? = null,
    val showGroupEditorModal: Boolean = false,
    val editingGroupUuid: String? = null,
    val preselectedGroupEntryUuid: String? = null,
    val assigningEntryUuid: String? = null,
    val showLabelArchive: Boolean = false,
    val showDeletedHistory: Boolean = false,
    val deletedSearchQuery: String = "",
    val deletedDateFilter: HistoryDateFilter = HistoryDateFilter(),
    val categoryPickerTarget: CategoryPickerTarget? = null,
    val documentSyncLocation: String = DocumentsSyncManager.PUBLIC_LOCATION_LABEL,
    val lastDocumentSyncMillis: Long? = null,
    val statusBanner: String? = null
)

@Immutable
data class CalculatorSurfaceUiState(
    val tokens: List<ExprToken> = emptyList(),
    val liveResult: EvalResult = EvalResult.Empty,
    val justEvaluated: Boolean = false,
    val cursor: ExprCursor? = null,
    val canUndoClear: Boolean = false,
    val layoutMode: DisplayLayoutMode = DisplayLayoutMode.SMART_FLOW,
    val detailTokenId: Long? = null,
    val editingNoteTokenId: Long? = null,
    val fingerAnimationEnabled: Boolean = true,
    val keypadMode: KeypadMode = KeypadMode.STANDARD,
    val isSecondMode: Boolean = false,
    val angleMode: AngleMode = AngleMode.DEG,
    val isHypMode: Boolean = false,
    val hasAnsMemory: Boolean = false
)

@Immutable
data class MathNotebookUiState(
    val proportionMode: ProportionMode = ProportionMode.DIRECT,
    val proportionSolveTarget: ProportionSolveTarget = ProportionSolveTarget.SOLVE_X,
    val propA: String = "100",
    val propB: String = "250",
    val propC: String = "40",
    val propX: String = "100",
    val proportionResult: ProportionCalculation = DeskMathCalculators.solveProportion(
        ProportionMode.DIRECT, "100", "250", "40"
    ),
    val dlTotalSize: String = "10",
    val dlSizeUnit: FileSizeUnit = FileSizeUnit.GB,
    val dlDownloaded: String = "",
    val dlSpeed: String = "100",
    val dlSpeedUnit: SpeedUnit = SpeedUnit.MBPS_BIT,
    val downloadResult: DownloadCalculation = DeskMathCalculators.calculateDownload(
        "10", FileSizeUnit.GB, "", "100", SpeedUnit.MBPS_BIT
    ),
    val upCategory: UnitPriceCategory = UnitPriceCategory.WEIGHT,
    val upQtyA: String = "350",
    val upUnitA: UnitPriceUnit = UnitPriceUnit.GRAM,
    val upPriceA: String = "89",
    val upQtyB: String = "850",
    val upUnitB: UnitPriceUnit = UnitPriceUnit.GRAM,
    val upPriceB: String = "205",
    val unitPriceResult: UnitPriceComparison = DeskMathCalculators.compareUnitPrices(
        UnitPriceCategory.WEIGHT, "350", UnitPriceUnit.GRAM, "89", "850", UnitPriceUnit.GRAM, "205"
    )
)

@Immutable
data class HistoryWorkspaceUiState(
    val searchQuery: String = "",
    val dateFilter: HistoryDateFilter = HistoryDateFilter(),
    val activeTab: HistoryTab = HistoryTab.ALL_NOTES,
    val selectedAutoCategoryId: String? = null,
    val selectedGroupUuid: String? = null,
    val documentSyncLocation: String = DocumentsSyncManager.PUBLIC_LOCATION_LABEL,
    val isHistoryActive: Boolean = false
)

@Immutable
data class WorkspaceNavigationState(
    val activeZone: DeskZone = DeskZone.CALCULATOR,
    val keypadMode: KeypadMode = KeypadMode.STANDARD,
    val historyTab: HistoryTab = HistoryTab.ALL_NOTES,
    val selectedAutoCategoryId: String? = null,
    val selectedGroupUuid: String? = null,
    val hasDetailToken: Boolean = false,
    val hasEditingNoteToken: Boolean = false,
    val showLabelArchive: Boolean = false,
    val showDeletedHistory: Boolean = false,
    val showGroupEditorModal: Boolean = false,
    val hasAssigningEntry: Boolean = false,
    val hasCategoryPicker: Boolean = false
) {
    val blocksDeskSwipe: Boolean
        get() = hasDetailToken ||
            hasEditingNoteToken ||
            showLabelArchive ||
            showDeletedHistory ||
            showGroupEditorModal ||
            hasAssigningEntry ||
            hasCategoryPicker
}

fun CalculatorUiState.toCalculatorSurfaceState(): CalculatorSurfaceUiState = CalculatorSurfaceUiState(
    tokens = tokens,
    liveResult = liveResult,
    justEvaluated = justEvaluated,
    cursor = cursor,
    canUndoClear = canUndoClear,
    layoutMode = layoutMode,
    detailTokenId = detailTokenId,
    editingNoteTokenId = editingNoteTokenId,
    fingerAnimationEnabled = fingerAnimationEnabled,
    keypadMode = keypadMode,
    isSecondMode = isSecondMode,
    angleMode = angleMode,
    isHypMode = isHypMode,
    hasAnsMemory = hasAnsMemory
)

fun CalculatorUiState.toMathNotebookState(): MathNotebookUiState = MathNotebookUiState(
    proportionMode = proportionMode,
    proportionSolveTarget = proportionSolveTarget,
    propA = propA,
    propB = propB,
    propC = propC,
    propX = propX,
    proportionResult = proportionResult,
    dlTotalSize = dlTotalSize,
    dlSizeUnit = dlSizeUnit,
    dlDownloaded = dlDownloaded,
    dlSpeed = dlSpeed,
    dlSpeedUnit = dlSpeedUnit,
    downloadResult = downloadResult,
    upCategory = upCategory,
    upQtyA = upQtyA,
    upUnitA = upUnitA,
    upPriceA = upPriceA,
    upQtyB = upQtyB,
    upUnitB = upUnitB,
    upPriceB = upPriceB,
    unitPriceResult = unitPriceResult
)

fun CalculatorUiState.toHistoryWorkspaceState(): HistoryWorkspaceUiState = HistoryWorkspaceUiState(
    searchQuery = historySearchQuery,
    dateFilter = historyDateFilter,
    activeTab = historyTab,
    selectedAutoCategoryId = selectedAutoCategoryId,
    selectedGroupUuid = selectedGroupUuid,
    documentSyncLocation = documentSyncLocation,
    isHistoryActive = activeZone == DeskZone.HISTORY_NOTEBOOK
)

fun CalculatorUiState.toWorkspaceNavigationState(): WorkspaceNavigationState = WorkspaceNavigationState(
    activeZone = activeZone,
    keypadMode = keypadMode,
    historyTab = historyTab,
    selectedAutoCategoryId = selectedAutoCategoryId,
    selectedGroupUuid = selectedGroupUuid,
    hasDetailToken = detailTokenId != null,
    hasEditingNoteToken = editingNoteTokenId != null,
    showLabelArchive = showLabelArchive,
    showDeletedHistory = showDeletedHistory,
    showGroupEditorModal = showGroupEditorModal,
    hasAssigningEntry = assigningEntryUuid != null,
    hasCategoryPicker = categoryPickerTarget != null
)
