package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.categorizer.CategoryCatalog
import com.example.domain.math.AngleMode
import com.example.domain.math.DisplayLayoutMode
import com.example.domain.math.EvalResult
import com.example.domain.math.ExprCursor
import com.example.domain.math.ExprToken
import com.example.domain.math.KeypadMode
import com.example.domain.math.MathConst
import com.example.domain.math.MathErrorCode
import com.example.domain.math.MathFunc
import com.example.domain.math.MathOp
import com.example.domain.math.NumberFormatter
import com.example.util.AppLocale
import com.example.ui.theme.CasioLcdInk
import com.example.ui.theme.CasioLcdInkMuted
import com.example.ui.theme.CeramicBodyTop
import com.example.ui.theme.DisplayBezelEdge
import com.example.ui.theme.EditorialFontFamily
import com.example.ui.theme.FountainPenBlue
import com.example.ui.theme.GraphiteInk
import com.example.ui.theme.GraphiteMuted
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LabelInkDark
import com.example.ui.theme.NumberChipBorder
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.ui.theme.TerracottaAccent
import com.example.ui.theme.TerracottaSoft
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val NumberChipShape = RoundedCornerShape(10.dp)
private val BackspaceCapsuleShape = RoundedCornerShape(
    topStart = 12.dp,
    bottomStart = 12.dp,
    topEnd = 2.dp,
    bottomEnd = 6.dp
)
private val DetailDotShape = RoundedCornerShape(50)
private val CasioLcdSegmentShadow = Color(0x32142019)

// Lightened translucent veils over the native brushed-metal chassis texture so the exact
// whitish-grayish-cream chip color is preserved while revealing the real chassis grain at a lighter tone.
private val ChipSelectedVeilBrush = Brush.verticalGradient(
    colors = listOf(Color(0xBEEAF3FD), Color(0xB6DCEAF8))
)
private val ChipAnnotatedVeilBrush = Brush.verticalGradient(
    colors = listOf(Color(0xA4FCFCFA), Color(0x98F3F3EF))
)
private val ChipDefaultVeilBrush = Brush.verticalGradient(
    colors = listOf(Color(0x9EF9F9F7), Color(0x92EFEFEB))
)
private val LedgerDefaultVeilBrush = Brush.verticalGradient(
    colors = listOf(Color(0xA6FCFCFA), Color(0x98EFEFEB))
)

private val CasioLcdGlyphShadow = Shadow(
    color = Color(0x30142019),
    offset = Offset(1.3f, 1.9f),
    blurRadius = 0.6f
)

/**
 * Maps a visual character offset in a display-formatted number (which may contain `\u202F`
 * narrow no-break space thousands separators) to the exact character offset in `rawValue`.
 */
private fun displayOffsetToRawOffset(rawValue: String, formatted: String, displayOffset: Int): Int {
    val clamped = displayOffset.coerceIn(0, formatted.length)
    var rawCount = 0
    for (i in 0 until clamped) {
        if (formatted[i] != '\u202F') rawCount++
    }
    return rawCount.coerceIn(0, rawValue.length)
}

/**
 * Maps a raw character offset in `rawValue` back to the exact character offset in `formatted`.
 */
private fun rawOffsetToDisplayOffset(formatted: String, rawOffset: Int): Int {
    if (rawOffset <= 0) return 0
    var seen = 0
    for (i in formatted.indices) {
        if (formatted[i] != '\u202F') {
            seen++
            if (seen == rawOffset) return i + 1
        }
    }
    return formatted.length
}

/**
 * Shared Backspace tap + 400ms hold-to-delete gesture modifier used by both the visible LCD
 * Backspace capsule and its invisible right-edge extension reaching the phone screen's right edge.
 */
internal fun Modifier.backspaceHoldGesture(
    scope: CoroutineScope,
    hasTokensProvider: () -> Boolean,
    onBackspaceProvider: () -> Unit,
    onRemoveLastTokenProvider: () -> Unit,
    onKeyVibrateProvider: (Boolean) -> Unit,
    onPressedChanged: (Boolean) -> Unit
): Modifier = this.pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        onPressedChanged(true)
        var didLongPressDelete = false
        val holdJob = scope.launch {
            delay(400L)
            if (hasTokensProvider()) {
                didLongPressDelete = true
                onKeyVibrateProvider(true)
                onRemoveLastTokenProvider()
                while (hasTokensProvider()) {
                    delay(400L)
                    if (hasTokensProvider()) {
                        onKeyVibrateProvider(true)
                        onRemoveLastTokenProvider()
                    }
                }
            }
        }
        val up = try {
            waitForUpOrCancellation()
        } finally {
            holdJob.cancel()
            onPressedChanged(false)
        }
        if (up != null && !didLongPressDelete) {
            onKeyVibrateProvider(false)
            onBackspaceProvider()
        }
    }
}

private const val NOTE_LONG_PRESS_MS = APP_LONG_PRESS_MS

/**
 * Fixed 150ms fast tap / long-press detector for adding & editing number notes.
 * Shares [APP_LONG_PRESS_MS] across all devices and screens.
 */
private fun Modifier.tapOrTimedLongPress(
    key: Any?,
    scope: CoroutineScope,
    onTap: (Offset) -> Unit,
    onLongPress: () -> Unit
): Modifier = this.appTapOrLongPress(
    key = key,
    scope = scope,
    onTap = onTap,
    onLongPress = onLongPress
)

/**
 * Draws a crisp retro segmented LCD bar with subtle glass drop-shadow underneath.
 */
private fun DrawScope.drawLcdBar(
    start: Offset,
    end: Offset,
    strokeWidth: Float,
    shadowOffset: Offset
) {
    drawLine(
        color = CasioLcdSegmentShadow,
        start = start + shadowOffset,
        end = end + shadowOffset,
        strokeWidth = strokeWidth,
        cap = StrokeCap.Butt
    )
    drawLine(
        color = CasioLcdInk,
        start = start,
        end = end,
        strokeWidth = strokeWidth,
        cap = StrokeCap.Butt
    )
}

private val LocalLcdCursorActive = androidx.compose.runtime.compositionLocalOf { true }

/**
 * Authentic vintage Casio segmented monochrome black blinking digital cursor.
 * Drawn as two stacked crisp LCD vertical segments separated by a clean center gap,
 * matching the segmented retro LCD operators (`+`, `−`, `×`, `÷`).
 */
@Composable
private fun CasioDigitalCursor(
    resetKey: Any?,
    height: Dp = 32.dp,
    modifier: Modifier = Modifier
) {
    val isCursorActive = LocalLcdCursorActive.current
    var visible by remember(resetKey) { mutableStateOf(true) }
    LaunchedEffect(resetKey, isCursorActive) {
        visible = true
        if (!isCursorActive) return@LaunchedEffect
        while (true) {
            delay(540L)
            visible = false
            delay(420L)
            visible = true
        }
    }
    Canvas(
        modifier = modifier
            .width(6.dp)
            .height(height)
            .testTag("lcd_digital_cursor")
    ) {
        if (visible) {
            val barW = 3.6.dp.toPx()
            val gapH = 3.0.dp.toPx()
            val cx = (size.width - 1.2.dp.toPx()) / 2f
            val midY = size.height / 2f
            val topEnd = (midY - gapH / 2f).coerceAtLeast(1f)
            val botStart = (midY + gapH / 2f).coerceAtMost(size.height - 1f)
            val shadow = Offset(1.2.dp.toPx(), 1.6.dp.toPx())

            drawLcdBar(
                start = Offset(cx, 0.5.dp.toPx()),
                end = Offset(cx, topEnd),
                strokeWidth = barW,
                shadowOffset = shadow
            )
            drawLcdBar(
                start = Offset(cx, botStart),
                end = Offset(cx, size.height - 0.5.dp.toPx()),
                strokeWidth = barW,
                shadowOffset = shadow
            )
        }
    }
}

/**
 * Compact, bold vintage Casio 14-segment LCD operator glyph (`+`, `−`, `×`, `÷`, `%`)
 * built from crisp two-part broken segments ("kesik kesik") that take roughly a single
 * character-square width while remaining unmistakable and authentic.
 * Division (`÷`) uses wide-spaced round dots far from its split bar so it never resembles `+`.
 */
@Composable
private fun CasioSegmentedOperatorGlyph(
    op: MathOp,
    glyphWidth: Dp = 18.dp,
    glyphHeight: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(width = glyphWidth, height = glyphHeight)) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val shadow = Offset(0.95.dp.toPx(), 1.3.dp.toPx())

        when (op) {
            MathOp.ADD -> {
                val stroke = 2.6.dp.toPx()
                val gapHalf = 1.15.dp.toPx()
                val hPad = 0.8.dp.toPx()
                val armLen = (w / 2f - hPad).coerceAtLeast(3.dp.toPx())
                // Two horizontal segments tightly meeting around a crisp LCD center gap
                drawLcdBar(Offset(hPad, cy), Offset(cx - gapHalf, cy), stroke, shadow)
                drawLcdBar(Offset(cx + gapHalf, cy), Offset(w - hPad, cy), stroke, shadow)
                // Two vertical segments tightly meeting around the same center gap
                drawLcdBar(Offset(cx, (cy - armLen).coerceAtLeast(1.dp.toPx())), Offset(cx, cy - gapHalf), stroke, shadow)
                drawLcdBar(Offset(cx, cy + gapHalf), Offset(cx, (cy + armLen).coerceAtMost(h - 1.dp.toPx())), stroke, shadow)
            }
            MathOp.SUB -> {
                // Bold compact 2-segment broken minus bar (~1 square wide)
                val stroke = 2.8.dp.toPx()
                val gapHalf = 1.05.dp.toPx()
                val hPad = 0.8.dp.toPx()
                drawLcdBar(Offset(hPad, cy), Offset(cx - gapHalf, cy), stroke, shadow)
                drawLcdBar(Offset(cx + gapHalf, cy), Offset(w - hPad, cy), stroke, shadow)
            }
            MathOp.MUL -> {
                // Four compact diagonal LCD segments radiating from a crisp center break
                val stroke = 2.5.dp.toPx()
                val gapHalf = 1.0.dp.toPx()
                val radius = (minOf(w, h) * 0.38f)
                drawLcdBar(Offset(cx - radius, cy - radius), Offset(cx - gapHalf, cy - gapHalf), stroke, shadow)
                drawLcdBar(Offset(cx + gapHalf, cy + gapHalf), Offset(cx + radius, cy + radius), stroke, shadow)
                drawLcdBar(Offset(cx + radius, cy - radius), Offset(cx + gapHalf, cy - gapHalf), stroke, shadow)
                drawLcdBar(Offset(cx - gapHalf, cy + gapHalf), Offset(cx - radius, cy + radius), stroke, shadow)
            }
            MathOp.DIV -> {
                // Wide-spaced round dots far from the split horizontal bar -> 100% distinct from `+`
                val stroke = 2.4.dp.toPx()
                val gapHalf = 0.85.dp.toPx()
                val hPad = 0.6.dp.toPx()
                drawLcdBar(Offset(hPad, cy), Offset(cx - gapHalf, cy), stroke, shadow)
                drawLcdBar(Offset(cx + gapHalf, cy), Offset(w - hPad, cy), stroke, shadow)

                val dotRadius = 1.85.dp.toPx()
                val topDotCenter = Offset(cx, dotRadius + 1.1.dp.toPx())
                val botDotCenter = Offset(cx, h - dotRadius - 1.1.dp.toPx())

                drawCircle(CasioLcdSegmentShadow, dotRadius, topDotCenter + shadow)
                drawCircle(CasioLcdInk, dotRadius, topDotCenter)

                drawCircle(CasioLcdSegmentShadow, dotRadius, botDotCenter + shadow)
                drawCircle(CasioLcdInk, dotRadius, botDotCenter)
            }
            MathOp.PERCENT -> {
                // Two compact broken diagonal slash segments + crisp LCD hollow rings
                val stroke = 2.1.dp.toPx()
                val gapHalf = 0.95.dp.toPx()
                val sx = w * 0.14f
                val sy = h * 0.14f
                drawLcdBar(Offset(w - sx, sy), Offset(cx + gapHalf, cy - gapHalf), stroke, shadow)
                drawLcdBar(Offset(cx - gapHalf, cy + gapHalf), Offset(sx, h - sy), stroke, shadow)

                val ringSize = 4.3.dp.toPx()
                val ringStroke = Stroke(width = 1.45.dp.toPx())
                val tl = Offset(1.dp.toPx(), 1.6.dp.toPx())
                val br = Offset(w - 1.dp.toPx() - ringSize, h - 1.6.dp.toPx() - ringSize)

                drawRect(CasioLcdSegmentShadow, tl + shadow, Size(ringSize, ringSize), style = ringStroke)
                drawRect(CasioLcdInk, tl, Size(ringSize, ringSize), style = ringStroke)

                drawRect(CasioLcdSegmentShadow, br + shadow, Size(ringSize, ringSize), style = ringStroke)
                drawRect(CasioLcdInk, br, Size(ringSize, ringSize), style = ringStroke)
            }
            MathOp.POW -> {
                // Crisp broken-segment caret (^) with a clean LCD gap at the apex
                val stroke = 2.3.dp.toPx()
                val gap = 1.15.dp.toPx()
                val topY = h * 0.16f
                val botY = h * 0.62f
                val leftX = w * 0.14f
                val rightX = w * 0.86f
                drawLcdBar(Offset(leftX, botY), Offset(cx - gap, topY + gap * 0.7f), stroke, shadow)
                drawLcdBar(Offset(cx + gap, topY + gap * 0.7f), Offset(rightX, botY), stroke, shadow)
            }
            MathOp.MOD -> {
                drawLcdWord(
                    word = "mod",
                    x0 = 0.5.dp.toPx(),
                    y0 = h * 0.10f,
                    totalWidth = w - 1.dp.toPx(),
                    charHeight = h * 0.80f,
                    strokeWidth = 1.85.dp.toPx(),
                    shadowOffset = shadow
                )
            }
            MathOp.NTH_ROOT -> {
                // Crisp broken-segment superscript y + bold broken-segment radical √
                drawLcdChar(
                    ch = 'y',
                    x0 = 0.4.dp.toPx(),
                    y0 = h * 0.04f,
                    cw = w * 0.28f,
                    chHeight = h * 0.44f,
                    strokeWidth = 1.55.dp.toPx(),
                    shadowOffset = shadow
                )
                drawLcdRadical(
                    x0 = w * 0.24f,
                    y0 = h * 0.10f,
                    rw = w * 0.74f,
                    rh = h * 0.82f,
                    strokeWidth = 2.15.dp.toPx(),
                    shadowOffset = shadow
                )
            }
            MathOp.EXP10 -> {
                drawLcdChar(
                    ch = 'E',
                    x0 = w * 0.16f,
                    y0 = h * 0.12f,
                    cw = w * 0.68f,
                    chHeight = h * 0.76f,
                    strokeWidth = 2.15.dp.toPx(),
                    shadowOffset = shadow
                )
            }
            MathOp.FACTORIAL -> {
                val stroke = 2.6.dp.toPx()
                val gap = 1.1.dp.toPx()
                val topY = h * 0.10f
                val stemMid = h * 0.38f
                val stemBot = h * 0.66f
                drawLcdBar(Offset(cx, topY), Offset(cx, stemMid - gap), stroke, shadow)
                drawLcdBar(Offset(cx, stemMid + gap), Offset(cx, stemBot), stroke, shadow)
                val dotR = 1.8.dp.toPx()
                val dotCenter = Offset(cx, h * 0.84f)
                drawCircle(CasioLcdSegmentShadow, dotR, dotCenter + shadow)
                drawCircle(CasioLcdInk, dotR, dotCenter)
            }
            MathOp.SQUARE -> {
                drawLcdChar(
                    ch = '2',
                    x0 = w * 0.16f,
                    y0 = h * 0.04f,
                    cw = w * 0.68f,
                    chHeight = h * 0.54f,
                    strokeWidth = 1.9.dp.toPx(),
                    shadowOffset = shadow
                )
            }
            MathOp.CUBE -> {
                drawLcdChar(
                    ch = '3',
                    x0 = w * 0.16f,
                    y0 = h * 0.04f,
                    cw = w * 0.68f,
                    chHeight = h * 0.54f,
                    strokeWidth = 1.9.dp.toPx(),
                    shadowOffset = shadow
                )
            }
            MathOp.RECIPROCAL -> {
                val supStroke = 1.75.dp.toPx()
                val supY = h * 0.05f
                val supH = h * 0.50f
                // Broken minus + 1 in superscript region
                val mY = supY + supH * 0.50f
                drawLcdBar(Offset(w * 0.06f, mY), Offset(w * 0.44f, mY), supStroke, shadow)
                drawLcdChar(
                    ch = '1',
                    x0 = w * 0.54f,
                    y0 = supY,
                    cw = w * 0.38f,
                    chHeight = supH,
                    strokeWidth = supStroke,
                    shadowOffset = shadow
                )
            }
        }
    }
}

/**
 * Draws a crisp vintage Casio broken-segment radical sign (`√`) built from separated
 * LCD bars matching `+`, `−`, `×`, `÷`.
 */
private fun DrawScope.drawLcdRadical(
    x0: Float,
    y0: Float,
    rw: Float,
    rh: Float,
    strokeWidth: Float,
    shadowOffset: Offset
) {
    val g = strokeWidth * 0.46f
    val xTick = x0 + rw * 0.18f
    val yTick = y0 + rh * 0.52f
    val xBot = x0 + rw * 0.36f
    val yBot = y0 + rh * 0.94f
    val xPeak = x0 + rw * 0.64f
    val yPeak = y0 + rh * 0.08f
    val xMidDiag = (xBot + xPeak) * 0.5f
    val yMidDiag = (yBot + yPeak) * 0.5f
    // Entry tick
    drawLcdBar(Offset(x0, yTick + rh * 0.06f), Offset(xTick - g * 0.3f, yTick), strokeWidth, shadowOffset)
    // Downward plunge
    drawLcdBar(Offset(xTick + g * 0.2f, yTick + g * 0.4f), Offset(xBot - g * 0.15f, yBot - g * 0.4f), strokeWidth, shadowOffset)
    // Tall upward diagonal split into 2 crisp LCD bars
    drawLcdBar(Offset(xBot + g * 0.25f, yBot - g * 0.3f), Offset(xMidDiag - g * 0.28f, yMidDiag + g * 0.65f), strokeWidth, shadowOffset)
    drawLcdBar(Offset(xMidDiag + g * 0.28f, yMidDiag - g * 0.65f), Offset(xPeak - g * 0.2f, yPeak + g * 0.3f), strokeWidth, shadowOffset)
    // Roof bar
    drawLcdBar(Offset(xPeak + g * 0.45f, yPeak), Offset(x0 + rw, yPeak), strokeWidth, shadowOffset)
}

private fun lcdCharWeight(ch: Char): Float = when (ch) {
    'i', 'l', '1' -> 0.56f
    'm' -> 1.38f
    't', '⌊' -> 0.80f
    else -> 1.0f
}

/**
 * Draws a multi-character broken-segment Casio LCD word (e.g. `sin`, `cos`, `log`, `mod`, `abs`)
 * with crisp LCD segment gaps and uniform visual rhythm.
 */
private fun DrawScope.drawLcdWord(
    word: String,
    x0: Float,
    y0: Float,
    totalWidth: Float,
    charHeight: Float,
    strokeWidth: Float,
    shadowOffset: Offset
) {
    if (word.isEmpty()) return
    val gapFrac = 0.28f
    val totalUnits = word.sumOf { lcdCharWeight(it).toDouble() }.toFloat() + gapFrac * (word.length - 1).coerceAtLeast(0)
    val unitW = totalWidth / totalUnits.coerceAtLeast(0.5f)
    var curX = x0
    for (ch in word) {
        val cw = unitW * lcdCharWeight(ch)
        drawLcdChar(ch, curX, y0, cw, charHeight, strokeWidth, shadowOffset)
        curX += cw + unitW * gapFrac
    }
}

/**
 * Draws a single broken-segment vintage Casio LCD character (lowercase letters, digits, π, ⌊, ^)
 * using separated `drawLcdBar` strokes so every symbol shares the exact retro Casio visual language.
 */
private fun DrawScope.drawLcdChar(
    ch: Char,
    x0: Float,
    y0: Float,
    cw: Float,
    chHeight: Float,
    strokeWidth: Float,
    shadowOffset: Offset
) {
    val x1 = x0 + cw
    val cx = x0 + cw * 0.5f
    val ascY = y0 + chHeight * 0.06f
    val xTop = y0 + chHeight * 0.30f
    val xMid = y0 + chHeight * 0.61f
    val xBot = y0 + chHeight * 0.92f
    val g = (strokeWidth * 0.58f).coerceAtMost(minOf(cw, chHeight) * 0.16f)

    fun hBar(y: Float, left: Float = x0, right: Float = x1) {
        if (right - left > g * 2f) {
            drawLcdBar(Offset(left + g, y), Offset(right - g, y), strokeWidth, shadowOffset)
        }
    }
    fun vBar(x: Float, top: Float, bot: Float) {
        if (bot - top > g * 2f) {
            drawLcdBar(Offset(x, top + g), Offset(x, bot - g), strokeWidth, shadowOffset)
        }
    }

    when (ch) {
        's' -> {
            hBar(xTop); vBar(x0, xTop, xMid); hBar(xMid); vBar(x1, xMid, xBot); hBar(xBot)
        }
        'i' -> {
            val dotR = strokeWidth * 0.62f
            val dotC = Offset(cx, ascY + dotR)
            drawCircle(CasioLcdSegmentShadow, dotR, dotC + shadowOffset)
            drawCircle(CasioLcdInk, dotR, dotC)
            vBar(cx, xTop, xMid)
            vBar(cx, xMid, xBot)
        }
        'n' -> {
            vBar(x0, xTop, xMid); vBar(x0, xMid, xBot)
            hBar(xTop)
            vBar(x1, xTop, xMid); vBar(x1, xMid, xBot)
        }
        'c' -> {
            hBar(xTop)
            vBar(x0, xTop, xMid); vBar(x0, xMid, xBot)
            hBar(xBot)
        }
        'o' -> {
            hBar(xTop); hBar(xBot)
            vBar(x0, xTop, xMid); vBar(x0, xMid, xBot)
            vBar(x1, xTop, xMid); vBar(x1, xMid, xBot)
        }
        't' -> {
            val sx = x0 + cw * 0.34f
            vBar(sx, ascY, xMid); vBar(sx, xMid, xBot)
            drawLcdBar(Offset(x0, xTop), Offset(sx - g * 0.7f, xTop), strokeWidth, shadowOffset)
            drawLcdBar(Offset(sx + g * 0.7f, xTop), Offset(x1, xTop), strokeWidth, shadowOffset)
            hBar(xBot, sx, x1)
        }
        'a' -> {
            hBar(xTop)
            vBar(x1, xTop, xMid); vBar(x1, xMid, xBot)
            hBar(xMid)
            vBar(x0, xMid, xBot)
            hBar(xBot)
        }
        'h' -> {
            vBar(x0, ascY, xTop); vBar(x0, xTop, xMid); vBar(x0, xMid, xBot)
            hBar(xTop)
            vBar(x1, xTop, xMid); vBar(x1, xMid, xBot)
        }
        'l' -> {
            val sx = x0 + cw * 0.35f
            vBar(sx, ascY, xMid); vBar(sx, xMid, xBot)
            drawLcdBar(Offset(sx + g * 0.5f, xBot), Offset(x1, xBot), strokeWidth, shadowOffset)
        }
        'g' -> {
            val descY = y0 + chHeight * 1.06f
            hBar(xTop); vBar(x0, xTop, xMid); hBar(xMid)
            vBar(x1, xTop, xMid); vBar(x1, xMid, descY)
            hBar(descY)
        }
        'b' -> {
            vBar(x0, ascY, xTop); vBar(x0, xTop, xMid); vBar(x0, xMid, xBot)
            hBar(xTop); hBar(xBot)
            vBar(x1, xTop, xMid); vBar(x1, xMid, xBot)
        }
        'd' -> {
            vBar(x1, ascY, xTop); vBar(x1, xTop, xMid); vBar(x1, xMid, xBot)
            hBar(xTop); hBar(xBot)
            vBar(x0, xTop, xMid); vBar(x0, xMid, xBot)
        }
        'e' -> {
            hBar(xTop); vBar(x0, xTop, xMid); vBar(x1, xTop, xMid)
            hBar(xMid); vBar(x0, xMid, xBot); hBar(xBot)
        }
        'm' -> {
            vBar(x0, xTop, xMid); vBar(x0, xMid, xBot)
            vBar(cx, xTop, xMid); vBar(cx, xMid, xBot)
            vBar(x1, xTop, xMid); vBar(x1, xMid, xBot)
            hBar(xTop, x0, cx); hBar(xTop, cx, x1)
        }
        'y' -> {
            vBar(x0, ascY, xMid); vBar(x1, ascY, xMid)
            hBar(xMid); vBar(x1, xMid, xBot); hBar(xBot)
        }
        'E' -> {
            val midY = (ascY + xBot) * 0.5f
            hBar(ascY); hBar(midY, x0, x0 + cw * 0.88f); hBar(xBot)
            vBar(x0, ascY, midY); vBar(x0, midY, xBot)
        }
        '0' -> {
            val midY = (ascY + xBot) * 0.5f
            hBar(ascY); hBar(xBot)
            vBar(x0, ascY, midY); vBar(x0, midY, xBot)
            vBar(x1, ascY, midY); vBar(x1, midY, xBot)
        }
        '1' -> {
            val midY = (ascY + xBot) * 0.5f
            val sx = x0 + cw * 0.65f
            vBar(sx, ascY, midY); vBar(sx, midY, xBot)
        }
        '2' -> {
            val midY = (ascY + xBot) * 0.5f
            hBar(ascY); vBar(x1, ascY, midY); hBar(midY); vBar(x0, midY, xBot); hBar(xBot)
        }
        '3' -> {
            val midY = (ascY + xBot) * 0.5f
            hBar(ascY); vBar(x1, ascY, midY); hBar(midY); vBar(x1, midY, xBot); hBar(xBot)
        }
        '^' -> {
            val topY = ascY
            val botY = xMid
            drawLcdBar(Offset(x0, botY), Offset(cx - g * 0.75f, topY + g * 0.5f), strokeWidth, shadowOffset)
            drawLcdBar(Offset(cx + g * 0.75f, topY + g * 0.5f), Offset(x1, botY), strokeWidth, shadowOffset)
        }
        '⌊' -> {
            val midY = (ascY + xBot) * 0.5f
            val sx = x0 + cw * 0.22f
            vBar(sx, ascY, midY); vBar(sx, midY, xBot)
            drawLcdBar(Offset(sx + g * 0.7f, xBot), Offset(x1, xBot), strokeWidth, shadowOffset)
        }
        'π' -> {
            // Two-part split horizontal bar + two broken vertical legs + tiny right foot
            drawLcdBar(Offset(x0, xTop), Offset(cx - g * 0.65f, xTop), strokeWidth, shadowOffset)
            drawLcdBar(Offset(cx + g * 0.65f, xTop), Offset(x1, xTop), strokeWidth, shadowOffset)
            val lx = x0 + cw * 0.27f
            val rx = x0 + cw * 0.73f
            vBar(lx, xTop, xMid); vBar(lx, xMid, xBot)
            vBar(rx, xTop, xMid); vBar(rx, xMid, xBot)
            drawLcdBar(Offset(rx + g * 0.5f, xBot), Offset(x1, xBot), strokeWidth, shadowOffset)
        }
    }
}

/**
 * Compact vintage Casio broken-segment LCD constant glyph (`π`, `e`).
 */
@Composable
private fun CasioSegmentedConstantGlyph(
    constant: MathConst,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(width = 18.dp, height = 22.dp)) {
        val w = size.width
        val h = size.height
        val shadow = Offset(0.95.dp.toPx(), 1.3.dp.toPx())
        when (constant) {
            MathConst.PI -> drawLcdChar(
                ch = 'π',
                x0 = 1.dp.toPx(),
                y0 = 0.5.dp.toPx(),
                cw = w - 2.dp.toPx(),
                chHeight = h - 1.dp.toPx(),
                strokeWidth = 2.3.dp.toPx(),
                shadowOffset = shadow
            )
            MathConst.E -> drawLcdChar(
                ch = 'e',
                x0 = 2.2.dp.toPx(),
                y0 = 0.5.dp.toPx(),
                cw = w - 4.4.dp.toPx(),
                chHeight = h - 1.dp.toPx(),
                strokeWidth = 2.25.dp.toPx(),
                shadowOffset = shadow
            )
        }
    }
}

/**
 * Vintage Casio broken-segment LCD function glyph (`√`, `³√`, `sin`, `cos⁻¹`, `sinh`, `ln`, `log₂`, `e^`, `10^`, `2^`, `abs`, `⌊`).
 * Drawn entirely from crisp separated LCD strokes matching `+`, `−`, `×`, `÷`.
 */
@Composable
private fun CasioSegmentedFunctionGlyph(
    func: MathFunc,
    modifier: Modifier = Modifier
) {
    val glyphWidth = when (func) {
        MathFunc.SQRT -> 20.dp
        MathFunc.CBRT -> 26.dp
        MathFunc.FLOOR -> 14.dp
        MathFunc.LN, MathFunc.EXP, MathFunc.POW2 -> 24.dp
        MathFunc.POW10 -> 30.dp
        MathFunc.SIN, MathFunc.COS, MathFunc.TAN, MathFunc.LOG10, MathFunc.ABS -> 32.dp
        MathFunc.LOG2 -> 38.dp
        MathFunc.SINH, MathFunc.COSH, MathFunc.TANH -> 41.dp
        MathFunc.ASIN, MathFunc.ACOS, MathFunc.ATAN -> 45.dp
        MathFunc.ASINH, MathFunc.ACOSH, MathFunc.ATANH -> 54.dp
    }
    Canvas(modifier = modifier.size(width = glyphWidth, height = 24.dp)) {
        val w = size.width
        val h = size.height
        val shadow = Offset(0.9.dp.toPx(), 1.25.dp.toPx())
        val baseStroke = 1.9.dp.toPx()
        val supStroke = 1.45.dp.toPx()

        fun drawInverseSup(startX: Float, supW: Float) {
            val supY = h * 0.04f
            val supH = h * 0.44f
            val mY = supY + supH * 0.50f
            drawLcdBar(Offset(startX, mY), Offset(startX + supW * 0.44f, mY), supStroke, shadow)
            drawLcdChar('1', startX + supW * 0.52f, supY, supW * 0.44f, supH, supStroke, shadow)
        }

        when (func) {
            MathFunc.SQRT -> drawLcdRadical(
                x0 = 1.dp.toPx(), y0 = 1.5.dp.toPx(),
                rw = w - 2.dp.toPx(), rh = h - 3.dp.toPx(),
                strokeWidth = 2.25.dp.toPx(), shadowOffset = shadow
            )
            MathFunc.CBRT -> {
                drawLcdChar('3', 0.4.dp.toPx(), h * 0.04f, w * 0.27f, h * 0.44f, 1.55.dp.toPx(), shadow)
                drawLcdRadical(w * 0.24f, h * 0.08f, w * 0.74f, h * 0.84f, 2.2.dp.toPx(), shadow)
            }
            MathFunc.FLOOR -> drawLcdChar('⌊', 2.dp.toPx(), 1.dp.toPx(), w - 4.dp.toPx(), h - 2.dp.toPx(), 2.2.dp.toPx(), shadow)
            MathFunc.SIN -> drawLcdWord("sin", 1.dp.toPx(), 1.dp.toPx(), w - 2.dp.toPx(), h - 2.dp.toPx(), baseStroke, shadow)
            MathFunc.COS -> drawLcdWord("cos", 1.dp.toPx(), 1.dp.toPx(), w - 2.dp.toPx(), h - 2.dp.toPx(), baseStroke, shadow)
            MathFunc.TAN -> drawLcdWord("tan", 1.dp.toPx(), 1.dp.toPx(), w - 2.dp.toPx(), h - 2.dp.toPx(), baseStroke, shadow)
            MathFunc.SINH -> drawLcdWord("sinh", 1.dp.toPx(), 1.dp.toPx(), w - 2.dp.toPx(), h - 2.dp.toPx(), baseStroke, shadow)
            MathFunc.COSH -> drawLcdWord("cosh", 1.dp.toPx(), 1.dp.toPx(), w - 2.dp.toPx(), h - 2.dp.toPx(), baseStroke, shadow)
            MathFunc.TANH -> drawLcdWord("tanh", 1.dp.toPx(), 1.dp.toPx(), w - 2.dp.toPx(), h - 2.dp.toPx(), baseStroke, shadow)
            MathFunc.ASIN -> {
                val baseW = w * 0.68f
                drawLcdWord("sin", 0.8.dp.toPx(), 1.dp.toPx(), baseW, h - 2.dp.toPx(), baseStroke, shadow)
                drawInverseSup(baseW + 1.8.dp.toPx(), w - baseW - 2.4.dp.toPx())
            }
            MathFunc.ACOS -> {
                val baseW = w * 0.68f
                drawLcdWord("cos", 0.8.dp.toPx(), 1.dp.toPx(), baseW, h - 2.dp.toPx(), baseStroke, shadow)
                drawInverseSup(baseW + 1.8.dp.toPx(), w - baseW - 2.4.dp.toPx())
            }
            MathFunc.ATAN -> {
                val baseW = w * 0.68f
                drawLcdWord("tan", 0.8.dp.toPx(), 1.dp.toPx(), baseW, h - 2.dp.toPx(), baseStroke, shadow)
                drawInverseSup(baseW + 1.8.dp.toPx(), w - baseW - 2.4.dp.toPx())
            }
            MathFunc.ASINH -> {
                val baseW = w * 0.73f
                drawLcdWord("sinh", 0.8.dp.toPx(), 1.dp.toPx(), baseW, h - 2.dp.toPx(), baseStroke, shadow)
                drawInverseSup(baseW + 1.8.dp.toPx(), w - baseW - 2.4.dp.toPx())
            }
            MathFunc.ACOSH -> {
                val baseW = w * 0.73f
                drawLcdWord("cosh", 0.8.dp.toPx(), 1.dp.toPx(), baseW, h - 2.dp.toPx(), baseStroke, shadow)
                drawInverseSup(baseW + 1.8.dp.toPx(), w - baseW - 2.4.dp.toPx())
            }
            MathFunc.ATANH -> {
                val baseW = w * 0.73f
                drawLcdWord("tanh", 0.8.dp.toPx(), 1.dp.toPx(), baseW, h - 2.dp.toPx(), baseStroke, shadow)
                drawInverseSup(baseW + 1.8.dp.toPx(), w - baseW - 2.4.dp.toPx())
            }
            MathFunc.LN -> drawLcdWord("ln", 1.5.dp.toPx(), 1.dp.toPx(), w - 3.dp.toPx(), h - 2.dp.toPx(), baseStroke, shadow)
            MathFunc.LOG10 -> drawLcdWord("log", 1.dp.toPx(), 1.dp.toPx(), w - 2.dp.toPx(), h - 2.dp.toPx(), baseStroke, shadow)
            MathFunc.LOG2 -> {
                val baseW = w * 0.74f
                drawLcdWord("log", 0.8.dp.toPx(), 1.dp.toPx(), baseW, h - 2.dp.toPx(), baseStroke, shadow)
                drawLcdChar('2', baseW + 1.6.dp.toPx(), h * 0.48f, w - baseW - 2.4.dp.toPx(), h * 0.48f, supStroke, shadow)
            }
            MathFunc.ABS -> drawLcdWord("abs", 1.dp.toPx(), 1.dp.toPx(), w - 2.dp.toPx(), h - 2.dp.toPx(), baseStroke, shadow)
            MathFunc.EXP -> drawLcdWord("e^", 1.dp.toPx(), 1.dp.toPx(), w - 2.dp.toPx(), h - 2.dp.toPx(), baseStroke, shadow)
            MathFunc.POW10 -> drawLcdWord("10^", 1.dp.toPx(), 1.dp.toPx(), w - 2.dp.toPx(), h - 2.dp.toPx(), baseStroke, shadow)
            MathFunc.POW2 -> drawLcdWord("2^", 1.dp.toPx(), 1.dp.toPx(), w - 2.dp.toPx(), h - 2.dp.toPx(), baseStroke, shadow)
        }
    }
}

/**
 * Compact vintage Casio segmented LCD parenthesis glyph (`(`, `)`).
 * Built from crisp broken segments matching the compact old-school operators.
 */
@Composable
private fun CasioSegmentedParenGlyph(
    isOpen: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(width = 11.dp, height = 24.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 2.2.dp.toPx()
        val gap = 1.6.dp.toPx()
        val shadow = Offset(0.9.dp.toPx(), 1.2.dp.toPx())
        val spineX = if (isOpen) w * 0.34f else w * 0.66f
        val tipX = if (isOpen) w * 0.88f else w * 0.12f
        val topJointY = h * 0.24f
        val botJointY = h * 0.76f
        val midY = h * 0.5f

        drawLcdBar(
            start = Offset(tipX, h * 0.08f),
            end = Offset(spineX + (if (isOpen) 0.5.dp.toPx() else -0.5.dp.toPx()), topJointY - gap * 0.3f),
            strokeWidth = stroke,
            shadowOffset = shadow
        )
        drawLcdBar(
            start = Offset(spineX, topJointY + gap * 0.25f),
            end = Offset(spineX, midY - gap * 0.45f),
            strokeWidth = stroke,
            shadowOffset = shadow
        )
        drawLcdBar(
            start = Offset(spineX, midY + gap * 0.45f),
            end = Offset(spineX, botJointY - gap * 0.25f),
            strokeWidth = stroke,
            shadowOffset = shadow
        )
        drawLcdBar(
            start = Offset(spineX + (if (isOpen) 0.5.dp.toPx() else -0.5.dp.toPx()), botJointY + gap * 0.3f),
            end = Offset(tipX, h * 0.92f),
            strokeWidth = stroke,
            shadowOffset = shadow
        )
    }
}

/**
 * Spacious tokenized display canvas that:
 * 1. Renders aesthetic Newsreader editorial notes cleanly ABOVE each number.
 * 2. Renders real brushed-metal chassis texture at a slightly lighter tone inside every number box.
 * 3. Features a monochrome black Casio digital LCD cursor and matching large Casio digital operators
 *    (`+`, `−`, `×`, `÷`, `%`, `(`, `)`).
 * 4. Tapping inside any number places the cursor right at that digit offset for in-place editing
 *    without losing notes; tapping left/right half of any operator places the cursor before/after it;
 *    tapping a note header opens the detail card; long-pressing any number opens the inline note editor.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpressionDisplayCanvas(
    tokens: List<ExprToken>,
    liveResult: EvalResult,
    layoutMode: DisplayLayoutMode,
    cursor: ExprCursor?,
    chassisTextureBrush: Brush,
    detailTokenId: Long?,
    editingNoteTokenId: Long?,
    onMoveCursor: (ExprCursor) -> Unit,
    onTokenSingleTap: (Long) -> Unit,
    onTokenLongPress: (Long) -> Unit,
    onDismissPopovers: () -> Unit,
    onLiveTokenAnnotation: (tokenId: Long, label: String, detailNote: String) -> Unit,
    onSaveTokenAnnotation: (tokenId: Long, label: String, detailNote: String) -> Unit,
    onOpenCategoryPicker: (noteLabel: String, currentCategoryId: String, tokenId: Long?) -> Unit = { _, _, _ -> },
    onBackspace: () -> Unit,
    onRemoveLastToken: () -> Unit,
    onKeyVibrate: (isEmphasis: Boolean) -> Unit = {},
    externalBackspacePressed: Boolean = false,
    onBackspaceBoundsInRoot: (Rect) -> Unit = {},
    keypadMode: KeypadMode = KeypadMode.STANDARD,
    angleMode: AngleMode = AngleMode.DEG,
    isSecondMode: Boolean = false,
    isHypMode: Boolean = false,
    isCursorActive: Boolean = true,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val haptic = LocalHapticFeedback.current
    val backspaceScope = rememberCoroutineScope()
    val currentOnBackspace by rememberUpdatedState(onBackspace)
    val currentOnRemoveLastToken by rememberUpdatedState(onRemoveLastToken)
    val currentOnKeyVibrate by rememberUpdatedState(onKeyVibrate)
    val currentHasTokens by rememberUpdatedState(tokens.isNotEmpty())
    var isBackspacePressed by remember { mutableStateOf(false) }
    val backspaceHighlight = isBackspacePressed || externalBackspacePressed

    // Auto-scroll to bottom only when appending at the end and content overflows
    LaunchedEffect(tokens.size, layoutMode) {
        if (cursor == null && scrollState.maxValue > scrollState.value) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    val onLongPressWithHaptic = remember(haptic, onTokenLongPress) {
        { tokenId: Long ->
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onTokenLongPress(tokenId)
        }
    }

    val onMoveCursorWithHaptic = remember(haptic, onMoveCursor) {
        { nextCursor: ExprCursor ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onMoveCursor(nextCursor)
        }
    }

    val editingToken = remember(tokens, editingNoteTokenId) {
        if (editingNoteTokenId == null) {
            null
        } else {
            tokens.filterIsInstance<ExprToken.NumberToken>().find { it.id == editingNoteTokenId }
        }
    }

    val cursorResetKey = remember(tokens, cursor) { Pair(tokens, cursor) }
    val effectiveBetweenIndex = when (cursor) {
        null -> tokens.size
        is ExprCursor.Between -> cursor.index.coerceIn(0, tokens.size)
        is ExprCursor.InNumber -> -1
    }

    val showLcdModeStrip = keypadMode == KeypadMode.SCIENTIFIC || angleMode == AngleMode.RAD || isSecondMode || isHypMode

    androidx.compose.runtime.CompositionLocalProvider(LocalLcdCursorActive provides isCursorActive) {
    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Subtle authentic Casio monochrome LCD status indicators (DEG/RAD, 2nd, HYP) when scientific active
            if (showLcdModeStrip) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 5.dp, bottom = 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LcdStatusPill(text = if (angleMode == AngleMode.DEG) "DEG" else "RAD", active = true)
                    if (isSecondMode) {
                        LcdStatusPill(text = "2nd", active = true)
                    }
                    if (isHypMode) {
                        LcdStatusPill(text = "HYP", active = true)
                    }
                }
            }

            // Scrollable spacious annotated expression area; tapping blank LCD space moves cursor to end
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (tokens.isNotEmpty()) {
                                onMoveCursor(ExprCursor.Between(tokens.size))
                            }
                        }
                    )
                    .verticalScroll(scrollState)
                    .padding(horizontal = 14.dp, vertical = if (showLcdModeStrip) 6.dp else 10.dp)
            ) {
                if (tokens.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "0",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 38.sp,
                                fontWeight = FontWeight.Medium,
                                color = CasioLcdInk.copy(alpha = 0.56f)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            CasioDigitalCursor(resetKey = cursorResetKey, height = 38.dp)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(id = R.string.lcd_empty_hint),
                            fontFamily = EditorialFontFamily,
                            fontStyle = FontStyle.Italic,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = CasioLcdInk.copy(alpha = 0.72f),
                            textAlign = TextAlign.End
                        )
                    }
                } else {
                    when (layoutMode) {
                        DisplayLayoutMode.SMART_FLOW -> {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    tokens.forEachIndexed { idx, token ->
                                        if (effectiveBetweenIndex == idx) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.Bottom)
                                                    .padding(bottom = 3.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                CasioDigitalCursor(
                                                    resetKey = cursorResetKey,
                                                    height = 32.dp
                                                )
                                            }
                                        }
                                        key(token.id) {
                                            when (token) {
                                                is ExprToken.NumberToken -> {
                                                    val inNumberOffset = (cursor as? ExprCursor.InNumber)
                                                        ?.takeIf { it.tokenId == token.id }
                                                        ?.charOffset
                                                    AnnotatedNumberAtomicChip(
                                                        token = token,
                                                        chassisTextureBrush = chassisTextureBrush,
                                                        isHighlighted = token.id == detailTokenId || token.id == editingNoteTokenId,
                                                        cursorCharOffset = inNumberOffset,
                                                        cursorResetKey = cursorResetKey,
                                                        onPlaceCursorInNumber = { rawOffset ->
                                                            onMoveCursorWithHaptic(ExprCursor.InNumber(token.id, rawOffset))
                                                        },
                                                        onTokenSingleTap = onTokenSingleTap,
                                                        onTokenLongPress = onLongPressWithHaptic,
                                                        modifier = Modifier.align(Alignment.Bottom)
                                                    )
                                                }
                                                is ExprToken.OperatorToken -> {
                                                    OperatorFlowChip(
                                                        op = token.op,
                                                        tokenIndex = idx,
                                                        onSelectSide = { targetIdx ->
                                                            onMoveCursorWithHaptic(ExprCursor.Between(targetIdx))
                                                        },
                                                        modifier = Modifier.align(Alignment.Bottom)
                                                    )
                                                }
                                                is ExprToken.ParenToken -> {
                                                    ParenFlowChip(
                                                        isOpen = token.isOpen,
                                                        tokenIndex = idx,
                                                        onSelectSide = { targetIdx ->
                                                            onMoveCursorWithHaptic(ExprCursor.Between(targetIdx))
                                                        },
                                                        modifier = Modifier.align(Alignment.Bottom)
                                                    )
                                                }
                                                is ExprToken.FunctionToken -> {
                                                    FunctionFlowChip(
                                                        func = token.func,
                                                        tokenIndex = idx,
                                                        onSelectSide = { targetIdx ->
                                                            onMoveCursorWithHaptic(ExprCursor.Between(targetIdx))
                                                        },
                                                        modifier = Modifier.align(Alignment.Bottom)
                                                    )
                                                }
                                                is ExprToken.ConstantToken -> {
                                                    ConstantFlowChip(
                                                        constant = token.constant,
                                                        tokenIndex = idx,
                                                        onSelectSide = { targetIdx ->
                                                            onMoveCursorWithHaptic(ExprCursor.Between(targetIdx))
                                                        },
                                                        modifier = Modifier.align(Alignment.Bottom)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (effectiveBetweenIndex == tokens.size) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.Bottom)
                                                .padding(bottom = 3.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CasioDigitalCursor(
                                                resetKey = cursorResetKey,
                                                height = 32.dp
                                            )
                                        }
                                    }
                                }

                                // Subtle discoverability hint when user hasn't added a note yet
                                val hasAnyNote = remember(tokens) {
                                    tokens.any { it is ExprToken.NumberToken && (it.label.isNotBlank() || it.detailNote.isNotBlank()) }
                                }
                                if (!hasAnyNote && tokens.size <= 3) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = stringResource(id = R.string.lcd_discover_hint),
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 11.sp,
                                        fontStyle = FontStyle.Italic,
                                        color = GraphiteMuted.copy(alpha = 0.72f)
                                    )
                                }
                            }
                        }

                        DisplayLayoutMode.LEDGER_LIST -> {
                            LedgerTapeColumn(
                                tokens = tokens,
                                chassisTextureBrush = chassisTextureBrush,
                                cursor = cursor,
                                cursorResetKey = cursorResetKey,
                                highlightedId = detailTokenId ?: editingNoteTokenId,
                                onMoveCursor = onMoveCursorWithHaptic,
                                onSingleTap = onTokenSingleTap,
                                onLongPress = onLongPressWithHaptic
                            )
                        }
                    }
                }
            }

            // Crisp monochrome LCD hairline separating expression area and live result
            HorizontalDivider(
                thickness = 1.dp,
                color = Color(0x52213027),
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 0.dp, top = 4.dp, bottom = 0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "=",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = CasioLcdInk.copy(alpha = 0.56f),
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = 4.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    when (liveResult) {
                        EvalResult.Empty -> {
                            Text(
                                text = "0",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = (-0.6).sp,
                                color = CasioLcdInk.copy(alpha = 0.30f),
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("live_result_text")
                            )
                        }
                        is EvalResult.Success -> {
                            val sizeSp = when {
                                liveResult.formatted.length > 16 -> 18.sp
                                liveResult.formatted.length > 11 -> 22.sp
                                else -> 29.sp
                            }
                            Text(
                                text = liveResult.formatted,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = sizeSp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.6).sp,
                                color = CasioLcdInk,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("live_result_text")
                            )
                        }
                        is EvalResult.Error -> {
                            val errorText = stringResource(
                                id = when (liveResult.code) {
                                    MathErrorCode.DIVIDE_BY_ZERO -> R.string.error_divide_by_zero
                                    MathErrorCode.OVERFLOW -> R.string.error_overflow
                                    MathErrorCode.MISSING_VALUE -> R.string.error_missing_value
                                    MathErrorCode.INVALID_PARENTHESIS -> R.string.error_invalid_parenthesis
                                    MathErrorCode.TOO_MANY_NESTED_PARENS -> R.string.error_too_many_nested_parens
                                    MathErrorCode.TOO_DEEP_NESTING -> R.string.error_too_deep_nesting
                                    MathErrorCode.UNCLOSED_PARENTHESIS -> R.string.error_unclosed_parenthesis
                                    MathErrorCode.UNEXPECTED_OPERATOR -> R.string.error_unexpected_operator
                                    MathErrorCode.DOMAIN_ERROR -> R.string.error_domain
                                    MathErrorCode.OUT_OF_DOMAIN -> R.string.error_out_of_domain
                                    MathErrorCode.INVALID_EXPRESSION -> R.string.error_invalid_expression
                                }
                            )
                            Text(
                                text = errorText,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TerracottaAccent,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                modifier = Modifier.testTag("live_result_error")
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                // Flush-right recessed LCD Backspace capsule (106.dp x 56.dp) pressed right against
                // the LCD glass edge; paired with an invisible right-edge extension in PhotorealisticCalculator
                // reaching all the way to the phone screen's far right border.
                Box(
                    modifier = Modifier
                        .testTag("key_backspace")
                        .onGloballyPositioned { coords ->
                            onBackspaceBoundsInRoot(coords.boundsInRoot())
                        }
                        .defaultMinSize(minWidth = 106.dp, minHeight = 56.dp)
                        .clip(BackspaceCapsuleShape)
                        .background(
                            if (backspaceHighlight) {
                                Color(0x4D17241D)
                            } else {
                                Color(0x1817241D)
                            }
                        )
                        .border(
                            width = 1.15.dp,
                            color = Color(0xA625352C),
                            shape = BackspaceCapsuleShape
                        )
                        .semantics {
                            onClick {
                                currentOnBackspace()
                                true
                            }
                            onLongClick {
                                currentOnRemoveLastToken()
                                true
                            }
                        }
                        .backspaceHoldGesture(
                            scope = backspaceScope,
                            hasTokensProvider = { currentHasTokens },
                            onBackspaceProvider = { currentOnBackspace() },
                            onRemoveLastTokenProvider = { currentOnRemoveLastToken() },
                            onKeyVibrateProvider = { emphasis -> currentOnKeyVibrate(emphasis) },
                            onPressedChanged = { pressed -> isBackspacePressed = pressed }
                        )
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Backspace,
                        contentDescription = stringResource(id = R.string.cd_backspace),
                        tint = if (tokens.isNotEmpty()) {
                            CasioLcdInk
                        } else {
                            CasioLcdInkMuted.copy(alpha = 0.52f)
                        },
                        modifier = Modifier.size(27.dp)
                    )
                }
            }
        }

        // Long-Press Direct Inline Keyboard Note Editor
        AnimatedVisibility(
            visible = editingToken != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(6.dp)
        ) {
            editingToken?.let { token ->
                DirectTokenNoteEditor(
                    token = token,
                    onLiveChange = { label, detail ->
                        onLiveTokenAnnotation(token.id, label, detail)
                    },
                    onTapCategory = { noteLabel, currentCatId ->
                        onOpenCategoryPicker(noteLabel, currentCatId, token.id)
                    },
                    onClose = { label, detail ->
                        onSaveTokenAnnotation(token.id, label, detail)
                    }
                )
            }
        }
    }
    }
}

@Composable
private fun AnnotatedNumberAtomicChip(
    token: ExprToken.NumberToken,
    chassisTextureBrush: Brush,
    isHighlighted: Boolean,
    cursorCharOffset: Int?,
    cursorResetKey: Any?,
    onPlaceCursorInNumber: (rawOffset: Int) -> Unit,
    onTokenSingleTap: (Long) -> Unit,
    onTokenLongPress: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val formatted = remember(token.rawValue) {
        NumberFormatter.formatCanonicalForDisplay(token.rawValue)
    }
    val hasLabel = token.label.isNotBlank()
    val hasDetail = token.detailNote.isNotBlank()
    val categoryEmoji = remember(token.categoryId, hasLabel) {
        if (hasLabel && token.categoryId.isNotEmpty()) {
            CategoryCatalog.byId(token.categoryId).emoji
        } else {
            ""
        }
    }
    val isCursorInside = cursorCharOffset != null
    val gestureScope = rememberCoroutineScope()

    // Lightened translucent veil over the real brushed-metal chassis texture keeps the
    // exact whitish-grayish-cream chip color while inheriting the calculator body's native grain.
    val chipVeilBrush = when {
        isHighlighted -> ChipSelectedVeilBrush
        hasLabel || hasDetail -> ChipAnnotatedVeilBrush
        else -> ChipDefaultVeilBrush
    }
    val chipBorder = when {
        isHighlighted -> FountainPenBlue
        isCursorInside -> CasioLcdInk.copy(alpha = 0.72f)
        hasLabel -> FountainPenBlue.copy(alpha = 0.45f)
        else -> NumberChipBorder
    }

    var textLayoutResult by remember(token.id, formatted) { mutableStateOf<TextLayoutResult?>(null) }
    val currentRaw by rememberUpdatedState(token.rawValue)
    val currentFormatted by rememberUpdatedState(formatted)
    val currentOnPlaceCursor by rememberUpdatedState(onPlaceCursorInNumber)
    val currentOnSingleTap by rememberUpdatedState(onTokenSingleTap)
    val currentOnLongPress by rememberUpdatedState(onTokenLongPress)

    Column(
        modifier = modifier
            .testTag("number_token_${token.id}")
            .shadow(elevation = 1.5.dp, shape = NumberChipShape, clip = false)
            .clip(NumberChipShape)
            .background(chassisTextureBrush)
            .background(chipVeilBrush)
            .border(
                width = if (isHighlighted || isCursorInside) 1.35.dp else 1.dp,
                color = chipBorder,
                shape = NumberChipShape
            )
            .padding(horizontal = 9.dp, vertical = 4.5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Refined editorial serif label perched crisply ABOVE the number:
        // single tap opens the full detail card; 150ms long press edits the note.
        if (hasLabel || hasDetail) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .semantics {
                        onClick {
                            currentOnSingleTap(token.id)
                            true
                        }
                        onLongClick {
                            currentOnLongPress(token.id)
                            true
                        }
                    }
                    .tapOrTimedLongPress(
                        key = token.id,
                        scope = gestureScope,
                        onTap = { currentOnSingleTap(token.id) },
                        onLongPress = { currentOnLongPress(token.id) }
                    )
                    .padding(horizontal = 2.dp)
            ) {
                if (hasLabel && categoryEmoji.isNotEmpty()) {
                    Text(
                        text = categoryEmoji,
                        fontSize = 13.5.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(end = 3.dp)
                    )
                }
                if (hasLabel) {
                    Text(
                        text = token.label,
                        fontFamily = EditorialFontFamily,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.15).sp,
                        color = LabelInkDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 18.sp
                    )
                } else {
                    Text(
                        text = stringResource(id = R.string.lcd_badge_noted),
                        fontFamily = EditorialFontFamily,
                        fontStyle = FontStyle.Italic,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LabelInkDark.copy(alpha = 0.82f),
                        lineHeight = 15.sp
                    )
                }
                if (hasDetail) {
                    Spacer(modifier = Modifier.width(3.dp))
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(DetailDotShape)
                            .background(TerracottaAccent)
                    )
                }
            }
        }

        // Unbroken atomic formatted number with direct digit-offset cursor placement & 150ms long press for notes
        Box(
            modifier = Modifier
                .semantics {
                    onClick {
                        currentOnPlaceCursor(currentRaw.length)
                        true
                    }
                    onLongClick {
                        currentOnLongPress(token.id)
                        true
                    }
                }
                .tapOrTimedLongPress(
                    key = token.id,
                    scope = gestureScope,
                    onTap = { tapOffset ->
                        val layout = textLayoutResult
                        val rawOffset = if (layout != null) {
                            val displayIdx = layout.getOffsetForPosition(tapOffset)
                            displayOffsetToRawOffset(currentRaw, currentFormatted, displayIdx)
                        } else {
                            currentRaw.length
                        }
                        currentOnPlaceCursor(rawOffset)
                    },
                    onLongPress = { currentOnLongPress(token.id) }
                ),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = formatted,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = if (formatted.length > 14) 17.sp else 21.sp,
                fontWeight = FontWeight.SemiBold,
                color = GraphiteInk,
                maxLines = 1,
                softWrap = false,
                onTextLayout = { textLayoutResult = it }
            )

            // Crisp monochrome black digital cursor overlaid at exact pixel x without shifting digits
            if (cursorCharOffset != null) {
                val layout = textLayoutResult
                if (layout != null) {
                    val displayOff = rawOffsetToDisplayOffset(formatted, cursorCharOffset)
                        .coerceIn(0, formatted.length)
                    val cursorX = layout.getHorizontalPosition(displayOff, usePrimaryDirection = true)
                        .coerceIn(0f, layout.size.width.toFloat())
                    CasioDigitalCursor(
                        resetKey = cursorResetKey,
                        height = if (formatted.length > 14) 24.dp else 28.dp,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .offset { IntOffset((cursorX - 2.5f).roundToInt(), 0) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LcdStatusPill(
    text: String,
    active: Boolean
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) CasioLcdInk.copy(alpha = 0.85f) else Color.Transparent)
            .padding(horizontal = 5.dp, vertical = 1.5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            color = Color(0xFFE7EDE7),
            lineHeight = 11.sp
        )
    }
}

/**
 * Large vintage Casio segmented monochrome black LCD operator glyph (`+`, `−`, `×`, `÷`, `%`, `^`, `mod`, `ʸ√`, `E`, `!`, `²`, `³`, `⁻¹`).
 * Tapping the left half places the cursor directly BEFORE this operator;
 * tapping the right half places the cursor directly AFTER this operator.
 */
@Composable
private fun OperatorFlowChip(
    op: MathOp,
    tokenIndex: Int,
    onSelectSide: (targetBetweenIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val glyphW = when (op) {
        MathOp.MOD -> 32.dp
        MathOp.NTH_ROOT -> 25.dp
        MathOp.RECIPROCAL -> 21.dp
        MathOp.PERCENT -> 17.dp
        MathOp.FACTORIAL -> 13.dp
        MathOp.SQUARE, MathOp.CUBE -> 15.dp
        MathOp.POW, MathOp.EXP10 -> 17.dp
        else -> 18.dp
    }
    val glyphH = when (op) {
        MathOp.PERCENT -> 20.dp
        MathOp.MOD -> 21.dp
        else -> 22.dp
    }
    val currentTokenIndex by rememberUpdatedState(tokenIndex)
    val currentOnSelectSide by rememberUpdatedState(onSelectSide)

    Box(
        modifier = modifier
            .testTag("operator_token_$tokenIndex")
            .defaultMinSize(minWidth = (glyphW + 2.dp), minHeight = 38.dp)
            .pointerInput(Unit) {
                detectTapGestures { tapOffset ->
                    val targetIndex = if (tapOffset.x < size.width / 2f) {
                        currentTokenIndex
                    } else {
                        currentTokenIndex + 1
                    }
                    currentOnSelectSide(targetIndex)
                }
            }
            .padding(horizontal = 0.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        CasioSegmentedOperatorGlyph(
            op = op,
            glyphWidth = glyphW,
            glyphHeight = glyphH
        )
    }
}

/**
 * Compact vintage Casio broken-segment LCD function glyph chip (`√`, `³√`, `sin`, `cos⁻¹`, `ln`, `log₂`, etc.).
 */
@Composable
private fun FunctionFlowChip(
    func: MathFunc,
    tokenIndex: Int,
    onSelectSide: (targetBetweenIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentTokenIndex by rememberUpdatedState(tokenIndex)
    val currentOnSelectSide by rememberUpdatedState(onSelectSide)

    Box(
        modifier = modifier
            .testTag("func_token_$tokenIndex")
            .defaultMinSize(minHeight = 38.dp)
            .pointerInput(Unit) {
                detectTapGestures { tapOffset ->
                    val targetIndex = if (tapOffset.x < size.width / 2f) {
                        currentTokenIndex
                    } else {
                        currentTokenIndex + 1
                    }
                    currentOnSelectSide(targetIndex)
                }
            }
            .padding(horizontal = 1.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        CasioSegmentedFunctionGlyph(func = func)
    }
}

/**
 * Compact vintage Casio broken-segment LCD constant glyph chip (`π`, `e`).
 */
@Composable
private fun ConstantFlowChip(
    constant: MathConst,
    tokenIndex: Int,
    onSelectSide: (targetBetweenIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentTokenIndex by rememberUpdatedState(tokenIndex)
    val currentOnSelectSide by rememberUpdatedState(onSelectSide)

    Box(
        modifier = modifier
            .testTag("const_token_$tokenIndex")
            .defaultMinSize(minWidth = 20.dp, minHeight = 38.dp)
            .pointerInput(Unit) {
                detectTapGestures { tapOffset ->
                    val targetIndex = if (tapOffset.x < size.width / 2f) {
                        currentTokenIndex
                    } else {
                        currentTokenIndex + 1
                    }
                    currentOnSelectSide(targetIndex)
                }
            }
            .padding(horizontal = 0.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        CasioSegmentedConstantGlyph(constant = constant)
    }
}

/**
 * Compact vintage Casio segmented monochrome black LCD parenthesis glyph (`(`, `)`).
 * Tapping left/right half places the cursor directly before or after the parenthesis.
 */
@Composable
private fun ParenFlowChip(
    isOpen: Boolean,
    tokenIndex: Int,
    onSelectSide: (targetBetweenIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentTokenIndex by rememberUpdatedState(tokenIndex)
    val currentOnSelectSide by rememberUpdatedState(onSelectSide)

    Box(
        modifier = modifier
            .testTag("paren_token_$tokenIndex")
            .defaultMinSize(minWidth = 14.dp, minHeight = 38.dp)
            .pointerInput(Unit) {
                detectTapGestures { tapOffset ->
                    val targetIndex = if (tapOffset.x < size.width / 2f) {
                        currentTokenIndex
                    } else {
                        currentTokenIndex + 1
                    }
                    currentOnSelectSide(targetIndex)
                }
            }
            .padding(horizontal = 0.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        CasioSegmentedParenGlyph(isOpen = isOpen)
    }
}

/**
 * Vertical adding-machine / ledger tape mode for long lists of additions and subtractions.
 * Each line keeps the operator and full unbroken number + handwritten note cleanly aligned,
 * shares the lightened brushed-chassis box texture, and supports direct digital cursor editing.
 */
@Composable
private fun LedgerTapeColumn(
    tokens: List<ExprToken>,
    chassisTextureBrush: Brush,
    cursor: ExprCursor?,
    cursorResetKey: Any?,
    highlightedId: Long?,
    onMoveCursor: (ExprCursor) -> Unit,
    onSingleTap: (Long) -> Unit,
    onLongPress: (Long) -> Unit
) {
    val gestureScope = rememberCoroutineScope()
    val currentOnSingleTap by rememberUpdatedState(onSingleTap)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnMoveCursor by rememberUpdatedState(onMoveCursor)

    // Group leading operator with its following number for clean ledger lines
    val rows = remember(tokens) {
        val list = mutableListOf<Pair<String, ExprToken>>()
        var pendingPrefix = ""
        tokens.forEach { token ->
            when (token) {
                is ExprToken.OperatorToken -> {
                    if (token.op.isPostfix && list.isNotEmpty()) {
                        val last = list.removeAt(list.lastIndex)
                        list.add(Pair("${last.first}${token.op.symbol}", last.second))
                    } else {
                        pendingPrefix = if (pendingPrefix.isEmpty()) token.op.symbol else "$pendingPrefix ${token.op.symbol}"
                    }
                }
                is ExprToken.ParenToken -> {
                    val sym = if (token.isOpen) "(" else ")"
                    pendingPrefix = if (pendingPrefix.isEmpty()) sym else "$pendingPrefix$sym"
                }
                is ExprToken.FunctionToken -> {
                    pendingPrefix = if (pendingPrefix.isEmpty()) token.func.symbol else "$pendingPrefix ${token.func.symbol}"
                }
                is ExprToken.ConstantToken -> {
                    pendingPrefix = if (pendingPrefix.isEmpty()) token.constant.symbol else "$pendingPrefix ${token.constant.symbol}"
                }
                is ExprToken.NumberToken -> {
                    list.add(Pair(pendingPrefix, token))
                    pendingPrefix = ""
                }
            }
        }
        if (pendingPrefix.isNotEmpty()) {
            list.add(Pair(pendingPrefix, ExprToken.OperatorToken(-1L, MathOp.ADD)))
        }
        list
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        rows.forEachIndexed { idx, (prefix, token) ->
            key(token.id, idx) {
                if (token is ExprToken.NumberToken) {
                    val isSelected = token.id == highlightedId
                    val inNumberOffset = (cursor as? ExprCursor.InNumber)
                        ?.takeIf { it.tokenId == token.id }
                        ?.charOffset
                    val formatted = remember(token.rawValue) {
                        NumberFormatter.formatCanonicalForDisplay(token.rawValue)
                    }
                    var numLayout by remember(token.id, formatted) { mutableStateOf<TextLayoutResult?>(null) }
                    val currentRaw by rememberUpdatedState(token.rawValue)
                    val currentFormatted by rememberUpdatedState(formatted)
                    val rowVeil = if (isSelected) ChipSelectedVeilBrush else LedgerDefaultVeilBrush

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(elevation = 1.dp, shape = NumberChipShape, clip = false)
                            .clip(NumberChipShape)
                            .background(chassisTextureBrush)
                            .background(rowVeil)
                            .border(
                                width = if (isSelected || inNumberOffset != null) 1.3.dp else 1.dp,
                                color = when {
                                    isSelected -> FountainPenBlue
                                    inNumberOffset != null -> CasioLcdInk.copy(alpha = 0.72f)
                                    else -> NumberChipBorder
                                },
                                shape = NumberChipShape
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .semantics {
                                    onClick {
                                        currentOnSingleTap(token.id)
                                        true
                                    }
                                    onLongClick {
                                        currentOnLongPress(token.id)
                                        true
                                    }
                                }
                                .tapOrTimedLongPress(
                                    key = token.id,
                                    scope = gestureScope,
                                    onTap = { currentOnSingleTap(token.id) },
                                    onLongPress = { currentOnLongPress(token.id) }
                                )
                        ) {
                            val singlePrefixOp = MathOp.fromSymbol(prefix.trim())
                            Box(
                                modifier = Modifier.width(24.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (singlePrefixOp != null) {
                                    CasioSegmentedOperatorGlyph(
                                        op = singlePrefixOp,
                                        glyphWidth = 17.dp,
                                        glyphHeight = 21.dp
                                    )
                                } else {
                                    Text(
                                        text = prefix.ifEmpty { if (idx == 0) "•" else "" },
                                        style = TextStyle(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 23.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = CasioLcdInk,
                                            shadow = CasioLcdGlyphShadow
                                        )
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                if (token.label.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (token.categoryId.isNotEmpty()) {
                                            val emoji = CategoryCatalog.byId(token.categoryId).emoji
                                            Text(
                                                text = emoji,
                                                fontSize = 15.sp,
                                                modifier = Modifier.padding(end = 4.dp)
                                            )
                                        }
                                        Text(
                                            text = token.label,
                                            fontFamily = EditorialFontFamily,
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = (-0.15).sp,
                                            color = LabelInkDark,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                } else {
                                    Text(
                                        text = stringResource(id = R.string.lcd_item_hold_hint, idx + 1),
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Normal,
                                        letterSpacing = 0.sp,
                                        color = GraphiteMuted.copy(alpha = 0.7f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (token.detailNote.isNotBlank()) {
                                    Text(
                                        text = token.detailNote,
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 11.sp,
                                        color = GraphiteMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .semantics {
                                    onClick {
                                        currentOnMoveCursor(ExprCursor.InNumber(token.id, currentRaw.length))
                                        true
                                    }
                                    onLongClick {
                                        currentOnLongPress(token.id)
                                        true
                                    }
                                }
                                .tapOrTimedLongPress(
                                    key = token.id,
                                    scope = gestureScope,
                                    onTap = { tapOffset ->
                                        val layout = numLayout
                                        val rawOff = if (layout != null) {
                                            val dIdx = layout.getOffsetForPosition(tapOffset)
                                            displayOffsetToRawOffset(currentRaw, currentFormatted, dIdx)
                                        } else {
                                            currentRaw.length
                                        }
                                        currentOnMoveCursor(ExprCursor.InNumber(token.id, rawOff))
                                    },
                                    onLongPress = { currentOnLongPress(token.id) }
                                ),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = formatted,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = GraphiteInk,
                                maxLines = 1,
                                softWrap = false,
                                onTextLayout = { numLayout = it }
                            )
                            if (inNumberOffset != null) {
                                val layout = numLayout
                                if (layout != null) {
                                    val dOff = rawOffsetToDisplayOffset(formatted, inNumberOffset)
                                        .coerceIn(0, formatted.length)
                                    val cx = layout.getHorizontalPosition(dOff, usePrimaryDirection = true)
                                        .coerceIn(0f, layout.size.width.toFloat())
                                    CasioDigitalCursor(
                                        resetKey = cursorResetKey,
                                        height = 26.dp,
                                        modifier = Modifier
                                            .align(Alignment.CenterStart)
                                            .offset { IntOffset((cx - 2.5f).roundToInt(), 0) }
                                    )
                                }
                            }
                        }
                    }
                } else if (prefix.isNotBlank()) {
                    val trailingOp = MathOp.fromSymbol(prefix.trim())
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 10.dp)
                    ) {
                        if (trailingOp != null) {
                            CasioSegmentedOperatorGlyph(
                                op = trailingOp,
                                glyphWidth = 18.dp,
                                glyphHeight = 22.dp
                            )
                        } else {
                            Text(
                                text = prefix,
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = CasioLcdInk,
                                    shadow = CasioLcdGlyphShadow
                                )
                            )
                        }
                        if (cursor == null || (cursor is ExprCursor.Between && cursor.index == tokens.size)) {
                            Spacer(modifier = Modifier.width(6.dp))
                            CasioDigitalCursor(resetKey = cursorResetKey, height = 28.dp)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean note detail card shown inside the full-screen modal barrier in DeskWorkspaceScreen.
 * Dismissed by tapping outside; displays the note's category badge read-only.
 */
@Composable
fun TokenDetailPopover(
    token: ExprToken.NumberToken,
    modifier: Modifier = Modifier
) {
    val isTurkish = AppLocale.isTurkish(LocalContext.current)
    val catMeta = remember(token.categoryId, token.label) {
        if (token.label.isNotBlank()) {
            CategoryCatalog.byId(token.categoryId.ifEmpty { CategoryCatalog.OTHER_ID })
        } else {
            null
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("token_detail_popover"),
        shape = RoundedCornerShape(18.dp),
        color = CeramicBodyTop.copy(alpha = 0.98f),
        border = BorderStroke(1.2.dp, LabelInkDark.copy(alpha = 0.25f)),
        shadowElevation = 12.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = token.label.ifBlank { stringResource(id = R.string.note_untitled_number) },
                fontFamily = EditorialFontFamily,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.25).sp,
                color = LabelInkDark
            )
            if (catMeta != null) {
                val accent = Color(catMeta.colorArgb)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(accent.copy(alpha = 0.12f))
                        .border(0.9.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(9.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                        .testTag("token_detail_category_pill"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = catMeta.emoji, fontSize = 14.sp)
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = catMeta.displayName(isTurkish),
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = NumberFormatter.formatCanonicalForDisplay(token.rawValue),
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = GraphiteInk
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = token.detailNote.ifBlank {
                    stringResource(id = R.string.note_no_detail_placeholder)
                },
                fontFamily = PlusJakartaFontFamily,
                fontSize = 14.sp,
                color = GraphiteMuted
            )
        }
    }
}

@Composable
private fun DirectTokenNoteEditor(
    token: ExprToken.NumberToken,
    onLiveChange: (label: String, detailNote: String) -> Unit,
    onTapCategory: (noteLabel: String, currentCategoryId: String) -> Unit,
    onClose: (label: String, detailNote: String) -> Unit
) {
    var labelText by remember(token.id) { mutableStateOf(token.label) }
    var detailText by remember(token.id) { mutableStateOf(token.detailNote) }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val isTurkish = AppLocale.isTurkish(LocalContext.current)
    val liveCategory = remember(token.categoryId, labelText) {
        if (labelText.isNotBlank() && token.categoryId.isNotEmpty()) {
            CategoryCatalog.byId(token.categoryId)
        } else {
            null
        }
    }

    // Long-press immediately focuses input and pops open the soft keyboard!
    LaunchedEffect(token.id) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .testTag("direct_note_editor"),
        shape = RoundedCornerShape(16.dp),
        color = CeramicBodyTop,
        border = BorderStroke(1.2.dp, TerracottaAccent.copy(alpha = 0.6f)),
        shadowElevation = 8.dp
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(
                            id = R.string.note_editor_title,
                            NumberFormatter.formatCanonicalForDisplay(token.rawValue)
                        ),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TerracottaAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (liveCategory != null) {
                        val accent = Color(liveCategory.colorArgb)
                        Spacer(modifier = Modifier.width(6.dp))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accent.copy(alpha = 0.13f))
                                .border(0.85.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                .clickable {
                                    keyboardController?.hide()
                                    onTapCategory(labelText, liveCategory.id)
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                .testTag("note_editor_category_pill"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = liveCategory.emoji, fontSize = 12.sp)
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = liveCategory.displayName(isTurkish),
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Row {
                    IconButton(
                        onClick = {
                            keyboardController?.hide()
                            onClose(labelText, detailText)
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(id = R.string.cd_close),
                            tint = GraphiteMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            keyboardController?.hide()
                            onClose(labelText, detailText)
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(TerracottaSoft)
                            .testTag("save_token_note_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = stringResource(id = R.string.cd_save_note),
                            tint = TerracottaAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedTextField(
                value = labelText,
                onValueChange = { next ->
                    if (next.length <= 28) {
                        labelText = next
                        onLiveChange(next, detailText)
                    }
                },
                placeholder = {
                    Text(
                        stringResource(id = R.string.note_label_placeholder),
                        fontFamily = EditorialFontFamily,
                        fontStyle = FontStyle.Italic,
                        fontSize = 15.sp
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        keyboardController?.hide()
                        onClose(labelText, detailText)
                    }
                ),
                textStyle = TextStyle(
                    fontFamily = EditorialFontFamily,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LabelInkDark
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = FountainPenBlue,
                    unfocusedBorderColor = DisplayBezelEdge
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .testTag("note_label_input")
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = detailText,
                onValueChange = { next ->
                    if (next.contains('\n') || next.contains('\r')) {
                        val cleaned = next
                            .replace("\r\n", " ")
                            .replace('\n', ' ')
                            .replace('\r', ' ')
                            .trim()
                            .take(160)
                        detailText = cleaned
                        onLiveChange(labelText, cleaned)
                        keyboardController?.hide()
                        onClose(labelText, cleaned)
                    } else if (next.length <= 160) {
                        detailText = next
                        onLiveChange(labelText, next)
                    }
                },
                placeholder = {
                    Text(
                        stringResource(id = R.string.note_detail_placeholder),
                        fontSize = 12.sp
                    )
                },
                maxLines = 2,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        keyboardController?.hide()
                        onClose(labelText, detailText)
                    }
                ),
                textStyle = TextStyle(
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 13.sp,
                    color = GraphiteInk
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = FountainPenBlue,
                    unfocusedBorderColor = DisplayBezelEdge
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("note_detail_input")
            )
        }
    }
}
