package com.example.domain.math

import java.math.BigDecimal

/**
 * Exact digital cursor position inside an annotated expression:
 * - [Between]: between token `index - 1` and token `index` (`0..tokens.size`).
 * - [InNumber]: inside the `NumberToken` with [tokenId] at raw character index [charOffset]
 *   (`0..token.rawValue.length`), enabling in-place digit editing without losing notes.
 */
sealed interface ExprCursor {
    data class Between(val index: Int) : ExprCursor
    data class InNumber(val tokenId: Long, val charOffset: Int) : ExprCursor
}

/**
 * Pure, deterministic calculator keypad and expression state machine.
 *
 * Extracted from CalculatorViewModel so every keypad sequence, unary minus,
 * parenthesis rule, scientific-notation guard, chained-equals precision,
 * mid-expression/mid-number cursor editing, and canonical history insertion
 * can be exhaustively verified in pure JVM tests.
 */
object CalculatorInputReducer {

    private const val MAX_NUMBER_DIGITS = 20

    data class State(
        val tokens: List<ExprToken> = emptyList(),
        val liveResult: EvalResult = EvalResult.Empty,
        val justEvaluated: Boolean = false,
        val justFailedEquals: Boolean = false,
        val cursor: ExprCursor? = null,
        val angleMode: AngleMode = AngleMode.DEG
    )

    sealed class EqualsOutcome {
        data class Evaluated(
            val newState: State,
            val evalResult: EvalResult.Success,
            val snapshotTokens: List<ExprToken>,
            val shouldRecordHistory: Boolean
        ) : EqualsOutcome()

        data class Failed(
            val error: EvalResult.Error,
            val newState: State
        ) : EqualsOutcome()

        data object Ignored : EqualsOutcome()
    }

    /**
     * Returns true when pressing a fresh value/function/parenthesis key at the end of the display
     * should replace the current expression instead of appending onto it.
     */
    fun shouldResetOnFreshInput(state: State): Boolean =
        (state.justEvaluated && state.cursor == null) || shouldResetOnError(state)

    private fun shouldResetOnError(state: State): Boolean {
        if (state.cursor != null) return false
        if (state.justFailedEquals) return true
        if (state.liveResult is EvalResult.Error) {
            val last = state.tokens.lastOrNull()
            // Auto-reset on live-preview errors only when sealed by a closing ')' or postfix op
            // (e.g. `sin⁻¹(2)`, `(-1)!`), never while typing in-progress operands like `1 ÷ 0.5`, `ln(0.5)`, `tan(90.5)`, or `√(-4 + 20)`.
            return (last is ExprToken.ParenToken && !last.isOpen) ||
                (last is ExprToken.OperatorToken && last.op.isPostfix)
        }
        return false
    }

    fun setAngleMode(state: State, angleMode: AngleMode): State {
        if (state.angleMode == angleMode) return state
        val result = MathEngine.evaluate(state.tokens, allowIncompletePreview = true, angleMode = angleMode)
        return State(
            tokens = state.tokens,
            liveResult = result,
            justEvaluated = state.justEvaluated,
            justFailedEquals = state.justFailedEquals && result is EvalResult.Error,
            cursor = resolveCursorOrNull(state.tokens, state.cursor),
            angleMode = angleMode
        )
    }

    /**
     * Inserts a scientific prefix function (`sin(`, `√(`, `ln(`, etc.).
     * If a result was just evaluated with no mid-expression cursor, wraps that result cleanly (`√(16)`).
     */
    fun onFunction(state: State, func: MathFunc, nextId: () -> Long): State {
        if (state.justEvaluated && state.cursor == null && state.tokens.size == 1) {
            val wrapped = listOf(
                ExprToken.FunctionToken(id = nextId(), func = func),
                ExprToken.ParenToken(id = nextId(), isOpen = true),
                state.tokens.first(),
                ExprToken.ParenToken(id = nextId(), isOpen = false)
            )
            return recompute(wrapped, justEvaluated = false, cursor = null, angleMode = state.angleMode)
        }
        if (shouldResetOnError(state)) {
            return recompute(
                listOf(
                    ExprToken.FunctionToken(id = nextId(), func = func),
                    ExprToken.ParenToken(id = nextId(), isOpen = true)
                ),
                justEvaluated = false,
                cursor = null,
                angleMode = state.angleMode
            )
        }

        val currentTokens = state.tokens.toMutableList()
        val effective = resolveCursor(currentTokens, state.cursor)
        val insertIndex = when (effective) {
            is ExprCursor.Between -> effective.index.coerceIn(0, currentTokens.size)
            is ExprCursor.InNumber -> {
                val idx = currentTokens.indexOfFirst { it.id == effective.tokenId }
                if (idx < 0) currentTokens.size else if (effective.charOffset == 0) idx else idx + 1
            }
        }

        // Convert bare "-" into unary minus operator before the function
        val prev = currentTokens.getOrNull(insertIndex - 1)
        var actualIndex = insertIndex
        if (prev is ExprToken.NumberToken && prev.rawValue == "-") {
            currentTokens[actualIndex - 1] = ExprToken.OperatorToken(id = nextId(), op = MathOp.SUB)
        } else if (prev is ExprToken.NumberToken && prev.rawValue.endsWith(".")) {
            currentTokens[actualIndex - 1] = prev.copy(
                rawValue = cleanTrailingDot(prev.rawValue),
                exactValue = null,
                exactRational = null,
                isApproximate = false
            )
        }

        val wasAtEnd = state.cursor == null || actualIndex == currentTokens.size
        currentTokens.add(actualIndex, ExprToken.FunctionToken(id = nextId(), func = func))
        currentTokens.add(actualIndex + 1, ExprToken.ParenToken(id = nextId(), isOpen = true))
        val nextCursor = if (wasAtEnd) null else ExprCursor.Between(actualIndex + 2)
        return recompute(currentTokens, justEvaluated = false, cursor = nextCursor, angleMode = state.angleMode)
    }

    /**
     * Inserts a symbolic mathematical constant (`π` or `e`) at the cursor position.
     */
    fun onConstant(state: State, constant: MathConst, nextId: () -> Long): State {
        if (shouldResetOnFreshInput(state)) {
            return recompute(
                listOf(ExprToken.ConstantToken(id = nextId(), constant = constant)),
                justEvaluated = false,
                cursor = null,
                angleMode = state.angleMode
            )
        }
        val currentTokens = state.tokens.toMutableList()
        val effective = resolveCursor(currentTokens, state.cursor)
        val insertIndex = when (effective) {
            is ExprCursor.Between -> effective.index.coerceIn(0, currentTokens.size)
            is ExprCursor.InNumber -> {
                val idx = currentTokens.indexOfFirst { it.id == effective.tokenId }
                if (idx < 0) currentTokens.size else if (effective.charOffset == 0) idx else idx + 1
            }
        }
        val prev = currentTokens.getOrNull(insertIndex - 1)
        if (prev is ExprToken.NumberToken && prev.rawValue == "-") {
            currentTokens[insertIndex - 1] = ExprToken.OperatorToken(id = nextId(), op = MathOp.SUB)
        } else if (prev is ExprToken.NumberToken && prev.rawValue.endsWith(".")) {
            currentTokens[insertIndex - 1] = prev.copy(
                rawValue = cleanTrailingDot(prev.rawValue),
                exactValue = null,
                exactRational = null,
                isApproximate = false
            )
        }
        val wasAtEnd = state.cursor == null || insertIndex == currentTokens.size
        currentTokens.add(insertIndex, ExprToken.ConstantToken(id = nextId(), constant = constant))
        val nextCursor = if (wasAtEnd) null else ExprCursor.Between(insertIndex + 1)
        return recompute(currentTokens, justEvaluated = false, cursor = nextCursor, angleMode = state.angleMode)
    }

    /**
     * Moves the digital LCD cursor to [cursor], clamping to valid token/character bounds.
     * Clears `justEvaluated` so placing the cursor on an evaluated result immediately
     * allows editing that number or inserting before/after it instead of clearing it.
     */
    fun setCursor(state: State, cursor: ExprCursor?): State {
        val resolved = resolveCursorOrNull(state.tokens, cursor)
        return state.copy(
            cursor = resolved,
            justEvaluated = if (cursor != null) false else state.justEvaluated,
            justFailedEquals = if (cursor != null) false else state.justFailedEquals
        )
    }

    fun onDigit(state: State, digit: String, nextId: () -> Long): State {
        if (digit.length != 1 || digit[0] !in '0'..'9') return state

        if (shouldResetOnFreshInput(state)) {
            return recompute(
                listOf(ExprToken.NumberToken(id = nextId(), rawValue = digit)),
                justEvaluated = false,
                cursor = null,
                angleMode = state.angleMode
            )
        }

        val currentTokens = state.tokens.toMutableList()
        val effective = resolveCursor(currentTokens, state.cursor)

        // End-of-expression fast path
        if (effective is ExprCursor.Between && effective.index == currentTokens.size) {
            val last = currentTokens.lastOrNull()
            when {
                last is ExprToken.NumberToken -> {
                    if (isScientific(last.rawValue)) {
                        currentTokens.add(ExprToken.OperatorToken(id = nextId(), op = MathOp.MUL))
                        currentTokens.add(ExprToken.NumberToken(id = nextId(), rawValue = digit))
                    } else {
                        val updatedRaw = appendDigitToEnd(last.rawValue, digit)
                        if (updatedRaw != last.rawValue) {
                            currentTokens[currentTokens.lastIndex] = last.copy(
                                rawValue = updatedRaw,
                                exactValue = null,
                                exactRational = null,
                                isApproximate = false
                            )
                        }
                    }
                }
                last is ExprToken.OperatorToken &&
                    last.op == MathOp.SUB &&
                    isUnaryPosition(currentTokens, currentTokens.lastIndex) -> {
                    currentTokens[currentTokens.lastIndex] = ExprToken.NumberToken(
                        id = nextId(),
                        rawValue = "-$digit"
                    )
                }
                else -> {
                    currentTokens.add(ExprToken.NumberToken(id = nextId(), rawValue = digit))
                }
            }
            return recompute(currentTokens, justEvaluated = false, cursor = null, angleMode = state.angleMode)
        }

        // Cursor inside a specific NumberToken -> edit in place preserving label & detailNote
        if (effective is ExprCursor.InNumber) {
            val idx = currentTokens.indexOfFirst { it.id == effective.tokenId }
            val tok = currentTokens.getOrNull(idx) as? ExprToken.NumberToken
                ?: return onDigit(state.copy(cursor = null), digit, nextId)
            return insertDigitInNumber(currentTokens, idx, tok, effective.charOffset, digit, nextId, state.angleMode)
        }

        // Cursor strictly between tokens (0 <= pos < currentTokens.size)
        val pos = (effective as ExprCursor.Between).index.coerceIn(0, currentTokens.size)
        val prev = currentTokens.getOrNull(pos - 1)
        return when {
            prev is ExprToken.NumberToken && !isScientific(prev.rawValue) -> {
                insertDigitInNumber(currentTokens, pos - 1, prev, prev.rawValue.length, digit, nextId, state.angleMode)
            }
            prev is ExprToken.OperatorToken &&
                prev.op == MathOp.SUB &&
                isUnaryPosition(currentTokens, pos - 1) -> {
                val newId = nextId()
                currentTokens[pos - 1] = ExprToken.NumberToken(id = newId, rawValue = "-$digit")
                recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.InNumber(newId, 2), angleMode = state.angleMode)
            }
            else -> {
                val newId = nextId()
                currentTokens.add(pos, ExprToken.NumberToken(id = newId, rawValue = digit))
                recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.InNumber(newId, 1), angleMode = state.angleMode)
            }
        }
    }

    fun onDecimalPoint(state: State, nextId: () -> Long): State {
        if (shouldResetOnFreshInput(state)) {
            return recompute(
                listOf(ExprToken.NumberToken(id = nextId(), rawValue = "0.")),
                justEvaluated = false,
                cursor = null,
                angleMode = state.angleMode
            )
        }

        val currentTokens = state.tokens.toMutableList()
        val effective = resolveCursor(currentTokens, state.cursor)

        // End-of-expression fast path
        if (effective is ExprCursor.Between && effective.index == currentTokens.size) {
            val last = currentTokens.lastOrNull()
            when {
                last is ExprToken.NumberToken -> {
                    if (isScientific(last.rawValue)) {
                        currentTokens.add(ExprToken.OperatorToken(id = nextId(), op = MathOp.MUL))
                        currentTokens.add(ExprToken.NumberToken(id = nextId(), rawValue = "0."))
                    } else if (!last.rawValue.contains('.')) {
                        val updatedRaw = if (last.rawValue == "-") "-0." else "${last.rawValue}."
                        currentTokens[currentTokens.lastIndex] = last.copy(
                            rawValue = updatedRaw,
                            exactValue = null,
                            exactRational = null,
                            isApproximate = false
                        )
                    }
                }
                last is ExprToken.OperatorToken &&
                    last.op == MathOp.SUB &&
                    isUnaryPosition(currentTokens, currentTokens.lastIndex) -> {
                    currentTokens[currentTokens.lastIndex] = ExprToken.NumberToken(
                        id = nextId(),
                        rawValue = "-0."
                    )
                }
                else -> {
                    currentTokens.add(ExprToken.NumberToken(id = nextId(), rawValue = "0."))
                }
            }
            return recompute(currentTokens, justEvaluated = false, cursor = null, angleMode = state.angleMode)
        }

        // Cursor inside a specific NumberToken
        if (effective is ExprCursor.InNumber) {
            val idx = currentTokens.indexOfFirst { it.id == effective.tokenId }
            val tok = currentTokens.getOrNull(idx) as? ExprToken.NumberToken
                ?: return onDecimalPoint(state.copy(cursor = null), nextId)
            return insertDecimalInNumber(currentTokens, idx, tok, effective.charOffset, nextId, state.angleMode)
        }

        // Cursor strictly between tokens
        val pos = (effective as ExprCursor.Between).index.coerceIn(0, currentTokens.size)
        val prev = currentTokens.getOrNull(pos - 1)
        return when {
            prev is ExprToken.NumberToken && !isScientific(prev.rawValue) -> {
                insertDecimalInNumber(currentTokens, pos - 1, prev, prev.rawValue.length, nextId, state.angleMode)
            }
            prev is ExprToken.OperatorToken &&
                prev.op == MathOp.SUB &&
                isUnaryPosition(currentTokens, pos - 1) -> {
                val newId = nextId()
                currentTokens[pos - 1] = ExprToken.NumberToken(id = newId, rawValue = "-0.")
                recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.InNumber(newId, 3), angleMode = state.angleMode)
            }
            else -> {
                val newId = nextId()
                currentTokens.add(pos, ExprToken.NumberToken(id = newId, rawValue = "0."))
                recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.InNumber(newId, 2), angleMode = state.angleMode)
            }
        }
    }

    fun onOperator(state: State, op: MathOp, nextId: () -> Long): State {
        val currentTokens = state.tokens.toMutableList()
        val effective = resolveCursor(currentTokens, state.cursor)

        // End-of-expression fast path
        if (effective is ExprCursor.Between && effective.index == currentTokens.size) {
            return applyOperatorAtEnd(currentTokens, op, nextId, state.angleMode)
        }

        // Cursor inside a specific NumberToken
        if (effective is ExprCursor.InNumber) {
            val idx = currentTokens.indexOfFirst { it.id == effective.tokenId }
            val tok = currentTokens.getOrNull(idx) as? ExprToken.NumberToken
                ?: return applyOperatorAtEnd(currentTokens, op, nextId, state.angleMode)
            val raw = tok.rawValue
            val offset = effective.charOffset.coerceIn(0, raw.length)

            // At very start of number -> treat as Between(idx)
            if (offset == 0 || (raw.startsWith("-") && offset == 1 && raw.length > 1)) {
                return applyOperatorBetween(currentTokens, idx, op, nextId, state.angleMode)
            }
            // At very end of number -> treat as Between(idx + 1)
            if (offset >= raw.length) {
                return if (idx == currentTokens.lastIndex) {
                    applyOperatorAtEnd(currentTokens, op, nextId, state.angleMode)
                } else {
                    applyOperatorBetween(currentTokens, idx + 1, op, nextId, state.angleMode)
                }
            }
            // Mid-number split (never split scientific notation mid-mantissa/exponent)
            if (isScientific(raw)) {
                return applyOperatorBetween(currentTokens, idx + 1, op, nextId, state.angleMode)
            }

            val leftRaw = cleanTrailingDot(raw.substring(0, offset))
            val rightRaw = raw.substring(offset).let { part ->
                val prefixed = if (part.startsWith(".")) "0$part" else part
                stripLeadingIntegerZeros(prefixed)
            }
            if (leftRaw.isEmpty() || leftRaw == "-") {
                return applyOperatorBetween(currentTokens, idx, op, nextId, state.angleMode)
            }

            currentTokens[idx] = tok.copy(rawValue = leftRaw, exactValue = null, exactRational = null, isApproximate = false)
            val opToken = ExprToken.OperatorToken(id = nextId(), op = op)
            currentTokens.add(idx + 1, opToken)
            if (rightRaw.isNotEmpty()) {
                val rightTok = ExprToken.NumberToken(id = nextId(), rawValue = rightRaw)
                currentTokens.add(idx + 2, rightTok)
            }
            return recompute(
                currentTokens,
                justEvaluated = false,
                cursor = ExprCursor.Between(idx + 2),
                angleMode = state.angleMode
            )
        }

        // Cursor strictly between tokens
        val pos = (effective as ExprCursor.Between).index.coerceIn(0, currentTokens.size)
        return applyOperatorBetween(currentTokens, pos, op, nextId, state.angleMode)
    }

    fun onParenthesis(state: State, nextId: () -> Long): State {
        if (shouldResetOnFreshInput(state)) {
            return recompute(
                listOf(ExprToken.ParenToken(id = nextId(), isOpen = true)),
                justEvaluated = false,
                cursor = null,
                angleMode = state.angleMode
            )
        }

        val currentTokens = state.tokens.toMutableList()
        val effective = resolveCursor(currentTokens, state.cursor)

        // End-of-expression fast path
        if (effective is ExprCursor.Between && effective.index == currentTokens.size) {
            return applyParenthesisAtEnd(currentTokens, nextId, state.angleMode)
        }

        val insertPos = when (effective) {
            is ExprCursor.Between -> effective.index.coerceIn(0, currentTokens.size)
            is ExprCursor.InNumber -> {
                val idx = currentTokens.indexOfFirst { it.id == effective.tokenId }
                val tok = currentTokens.getOrNull(idx) as? ExprToken.NumberToken
                if (tok == null) {
                    currentTokens.size
                } else if (effective.charOffset == 0) {
                    idx
                } else if (effective.charOffset >= tok.rawValue.length || isScientific(tok.rawValue)) {
                    idx + 1
                } else {
                    val leftRaw = cleanTrailingDot(tok.rawValue.substring(0, effective.charOffset))
                    val rightRaw = tok.rawValue.substring(effective.charOffset).let { part ->
                        val prefixed = if (part.startsWith(".")) "0$part" else part
                        stripLeadingIntegerZeros(prefixed)
                    }
                    if (leftRaw.isNotEmpty() && leftRaw != "-") {
                        currentTokens[idx] = tok.copy(rawValue = leftRaw, exactValue = null, exactRational = null, isApproximate = false)
                        currentTokens.add(idx + 1, ExprToken.NumberToken(id = nextId(), rawValue = rightRaw))
                        idx + 1
                    } else {
                        idx
                    }
                }
            }
        }

        if (insertPos == currentTokens.size) {
            return applyParenthesisAtEnd(currentTokens, nextId, state.angleMode)
        }

        val prev = currentTokens.getOrNull(insertPos - 1)
        if (prev is ExprToken.NumberToken && prev.rawValue == "-") {
            currentTokens[insertPos - 1] = ExprToken.OperatorToken(
                id = nextId(),
                op = MathOp.SUB
            )
            currentTokens.add(insertPos, ExprToken.ParenToken(id = nextId(), isOpen = true))
            return recompute(
                currentTokens,
                justEvaluated = false,
                cursor = ExprCursor.Between(insertPos + 1),
                angleMode = state.angleMode
            )
        }
        if (prev is ExprToken.NumberToken && prev.rawValue.endsWith(".")) {
            currentTokens[insertPos - 1] = prev.copy(
                rawValue = cleanTrailingDot(prev.rawValue),
                exactValue = null,
                exactRational = null,
                isApproximate = false
            )
        }

        val prefix = currentTokens.subList(0, insertPos)
        val unclosedBefore = prefix.count { it is ExprToken.ParenToken && it.isOpen } -
            prefix.count { it is ExprToken.ParenToken && !it.isOpen }
        val refreshedPrev = currentTokens.getOrNull(insertPos - 1)
        val shouldClose = unclosedBefore > 0 && (
            (refreshedPrev is ExprToken.NumberToken && refreshedPrev.rawValue != "-") ||
                refreshedPrev is ExprToken.ConstantToken ||
                (refreshedPrev is ExprToken.ParenToken && !refreshedPrev.isOpen) ||
                (refreshedPrev is ExprToken.OperatorToken && refreshedPrev.op.isPostfix)
            )
        currentTokens.add(insertPos, ExprToken.ParenToken(id = nextId(), isOpen = !shouldClose))
        return recompute(
            currentTokens,
            justEvaluated = false,
            cursor = ExprCursor.Between(insertPos + 1),
            angleMode = state.angleMode
        )
    }

    fun onToggleSign(state: State, nextId: () -> Long): State {
        val currentTokens = state.tokens.toMutableList()
        val effective = resolveCursor(currentTokens, state.cursor)

        // End-of-expression fast path
        if (effective is ExprCursor.Between && effective.index == currentTokens.size) {
            val last = currentTokens.lastOrNull()
            var keepJustEvaluated = false
            when {
                last == null -> {
                    currentTokens.add(ExprToken.NumberToken(id = nextId(), rawValue = "-"))
                }
                last is ExprToken.NumberToken -> {
                    keepJustEvaluated = toggleNumberTokenAt(currentTokens, currentTokens.lastIndex, state.justEvaluated)
                }
                last is ExprToken.OperatorToken &&
                    last.op == MathOp.SUB &&
                    isUnaryPosition(currentTokens, currentTokens.lastIndex) -> {
                    currentTokens.removeAt(currentTokens.lastIndex)
                }
                (last is ExprToken.OperatorToken && !last.op.isPostfix) ||
                    (last is ExprToken.ParenToken && last.isOpen) -> {
                    currentTokens.add(ExprToken.NumberToken(id = nextId(), rawValue = "-"))
                }
            }
            return recompute(currentTokens, justEvaluated = keepJustEvaluated, cursor = null, angleMode = state.angleMode)
        }

        // Cursor inside a specific NumberToken
        if (effective is ExprCursor.InNumber) {
            val idx = currentTokens.indexOfFirst { it.id == effective.tokenId }
            val tok = currentTokens.getOrNull(idx) as? ExprToken.NumberToken
                ?: return onToggleSign(state.copy(cursor = null), nextId)
            val wasNeg = tok.rawValue.startsWith("-")
            if (tok.rawValue == "-") {
                currentTokens.removeAt(idx)
                return recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(idx), angleMode = state.angleMode)
            }
            toggleNumberTokenAt(currentTokens, idx, false)
            val updatedTok = currentTokens[idx] as ExprToken.NumberToken
            val delta = if (wasNeg) -1 else 1
            val newOffset = (effective.charOffset + delta).coerceIn(0, updatedTok.rawValue.length)
            return recompute(
                currentTokens,
                justEvaluated = false,
                cursor = ExprCursor.InNumber(updatedTok.id, newOffset),
                angleMode = state.angleMode
            )
        }

        // Cursor strictly between tokens
        val pos = (effective as ExprCursor.Between).index.coerceIn(0, currentTokens.size)
        val prev = currentTokens.getOrNull(pos - 1)
        return when {
            prev is ExprToken.NumberToken -> {
                if (prev.rawValue == "-") {
                    currentTokens.removeAt(pos - 1)
                    recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(pos - 1), angleMode = state.angleMode)
                } else {
                    toggleNumberTokenAt(currentTokens, pos - 1, false)
                    recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(pos), angleMode = state.angleMode)
                }
            }
            prev is ExprToken.OperatorToken &&
                prev.op == MathOp.SUB &&
                isUnaryPosition(currentTokens, pos - 1) -> {
                currentTokens.removeAt(pos - 1)
                recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(pos - 1), angleMode = state.angleMode)
            }
            prev == null ||
                (prev is ExprToken.OperatorToken && !prev.op.isPostfix) ||
                (prev is ExprToken.ParenToken && prev.isOpen) -> {
                val newId = nextId()
                currentTokens.add(pos, ExprToken.NumberToken(id = newId, rawValue = "-"))
                recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.InNumber(newId, 1), angleMode = state.angleMode)
            }
            else -> state
        }
    }

    fun onBackspace(state: State): State {
        val currentTokens = state.tokens.toMutableList()
        if (currentTokens.isEmpty()) return state

        val effective = resolveCursor(currentTokens, state.cursor)

        // End-of-expression fast path
        if (effective is ExprCursor.Between && effective.index == currentTokens.size) {
            val last = currentTokens.last()
            if (last is ExprToken.NumberToken) {
                if (isScientific(last.rawValue)) {
                    currentTokens.removeAt(currentTokens.lastIndex)
                } else {
                    val stripped = last.rawValue.dropLast(1)
                    if (stripped.isEmpty() || stripped == "-") {
                        currentTokens.removeAt(currentTokens.lastIndex)
                    } else {
                        currentTokens[currentTokens.lastIndex] = last.copy(
                            rawValue = stripped,
                            exactValue = null,
                            exactRational = null,
                            isApproximate = false
                        )
                    }
                }
            } else {
                currentTokens.removeAt(currentTokens.lastIndex)
                // If user deleted an opening '(' that belonged to a prefix function like `sin(`, remove the function too
                if (last is ExprToken.ParenToken && last.isOpen && currentTokens.lastOrNull() is ExprToken.FunctionToken) {
                    currentTokens.removeAt(currentTokens.lastIndex)
                }
            }
            return recompute(currentTokens, justEvaluated = false, cursor = null, angleMode = state.angleMode)
        }

        // Cursor inside a specific NumberToken
        if (effective is ExprCursor.InNumber) {
            val idx = currentTokens.indexOfFirst { it.id == effective.tokenId }
            val tok = currentTokens.getOrNull(idx) as? ExprToken.NumberToken
                ?: return onBackspace(state.copy(cursor = null))
            val offset = effective.charOffset.coerceIn(0, tok.rawValue.length)

            if (offset == 0) {
                return backspaceBeforeIndex(currentTokens, idx, state.angleMode)
            }
            if (isScientific(tok.rawValue)) {
                currentTokens.removeAt(idx)
                return recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(idx), angleMode = state.angleMode)
            }
            val updatedRaw = tok.rawValue.removeRange(offset - 1, offset)
            val removingSoleZeroBeforeDot =
                (updatedRaw == "." && (tok.rawValue == "0." || tok.rawValue == ".")) ||
                    (updatedRaw == "-." && (tok.rawValue == "-0." || tok.rawValue == "-."))
            if (updatedRaw.isEmpty() || updatedRaw == "-" || removingSoleZeroBeforeDot) {
                currentTokens.removeAt(idx)
                return recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(idx), angleMode = state.angleMode)
            }
            val normalized = normalizeAfterDeletion(updatedRaw)
            val nextOffset = when {
                normalized.startsWith("0.") && updatedRaw.startsWith(".") -> 1
                normalized.startsWith("-0.") && updatedRaw.startsWith("-.") -> 2
                else -> (offset - 1).coerceIn(0, normalized.length)
            }
            currentTokens[idx] = tok.copy(rawValue = normalized, exactValue = null, exactRational = null, isApproximate = false)
            return recompute(
                currentTokens,
                justEvaluated = false,
                cursor = ExprCursor.InNumber(tok.id, nextOffset),
                angleMode = state.angleMode
            )
        }

        // Cursor strictly between tokens
        val pos = (effective as ExprCursor.Between).index.coerceIn(0, currentTokens.size)
        return backspaceBeforeIndex(currentTokens, pos, state.angleMode)
    }

    /**
     * Removes the active/trailing number box together with its attached operator (+, −, ×, ÷) in one step
     * (and for postfix ops like %, !, ², ³, ⁻¹, removes the postfix op + its value + preceding operator) so hold-to-delete at
     * 0.4s intervals never stalls on intermediate operator symbols.
     */
    fun onRemoveLastToken(state: State): State {
        if (state.tokens.isEmpty()) return state
        val updated = state.tokens.toMutableList()
        val effective = resolveCursor(updated, state.cursor)

        val targetIndex = when (effective) {
            is ExprCursor.Between -> if (effective.index == 0) return state else effective.index - 1
            is ExprCursor.InNumber -> {
                val idx = updated.indexOfFirst { it.id == effective.tokenId }
                if (idx < 0) updated.lastIndex else idx
            }
        }
        val wasAtEnd = state.cursor == null ||
            (effective is ExprCursor.Between && effective.index == updated.size)

        val removed = updated.removeAt(targetIndex)
        var newCursorPos = targetIndex
        when {
            removed is ExprToken.NumberToken || removed is ExprToken.ConstantToken -> {
                val prev = updated.getOrNull(newCursorPos - 1)
                if (prev is ExprToken.OperatorToken && !prev.op.isPostfix) {
                    updated.removeAt(newCursorPos - 1)
                    newCursorPos--
                }
            }
            removed is ExprToken.OperatorToken && removed.op.isPostfix -> {
                val prevNum = updated.getOrNull(newCursorPos - 1)
                if (prevNum is ExprToken.NumberToken || prevNum is ExprToken.ConstantToken) {
                    updated.removeAt(newCursorPos - 1)
                    newCursorPos--
                    val prevOp = updated.getOrNull(newCursorPos - 1)
                    if (prevOp is ExprToken.OperatorToken && !prevOp.op.isPostfix) {
                        updated.removeAt(newCursorPos - 1)
                        newCursorPos--
                    }
                }
            }
            removed is ExprToken.ParenToken && removed.isOpen -> {
                if (updated.getOrNull(newCursorPos - 1) is ExprToken.FunctionToken) {
                    updated.removeAt(newCursorPos - 1)
                    newCursorPos--
                }
            }
        }
        val nextCursor = if (wasAtEnd || newCursorPos >= updated.size) {
            null
        } else {
            ExprCursor.Between(newCursorPos.coerceIn(0, updated.size))
        }
        return recompute(updated, justEvaluated = false, cursor = nextCursor, angleMode = state.angleMode)
    }

    fun onClearAll(angleMode: AngleMode = AngleMode.DEG): State = State(angleMode = angleMode)

    fun onEquals(
        state: State,
        nextId: () -> Long,
        resultNotePrefix: String = "Sonuç"
    ): EqualsOutcome {
        if (state.tokens.isEmpty()) return EqualsOutcome.Ignored
        val strictEval = MathEngine.evaluate(
            tokens = state.tokens,
            allowIncompletePreview = false,
            angleMode = state.angleMode
        )
        return when (strictEval) {
            is EvalResult.Success -> {
                var openBalance = 0
                for (token in state.tokens) {
                    if (token is ExprToken.ParenToken) {
                        if (token.isOpen) openBalance++ else openBalance--
                    }
                }
                val snapshotTokens = if (openBalance > 0) {
                    buildList(state.tokens.size + openBalance) {
                        addAll(state.tokens)
                        repeat(openBalance) {
                            add(ExprToken.ParenToken(id = nextId(), isOpen = false))
                        }
                    }
                } else {
                    state.tokens
                }
                val canonical = strictEval.canonical
                val hasMultiPartOrNote = snapshotTokens.size > 1 ||
                    snapshotTokens.filterIsInstance<ExprToken.NumberToken>().any {
                        it.label.isNotBlank() || it.detailNote.isNotBlank()
                    }
                val resultToken = ExprToken.NumberToken(
                    id = nextId(),
                    rawValue = canonical,
                    label = "",
                    detailNote = if (hasMultiPartOrNote) {
                        "$resultNotePrefix: ${MathEngine.buildExpressionPreview(snapshotTokens)}"
                    } else {
                        ""
                    },
                    // Preserve exact rational + 64-digit BigDecimal precision and exactness provenance for chained operations
                    exactValue = strictEval.value,
                    exactRational = strictEval.exactRational,
                    isApproximate = strictEval.isApproximate
                )
                EqualsOutcome.Evaluated(
                    newState = State(
                        tokens = listOf(resultToken),
                        liveResult = strictEval,
                        justEvaluated = true,
                        justFailedEquals = false,
                        cursor = null,
                        angleMode = state.angleMode
                    ),
                    evalResult = strictEval,
                    snapshotTokens = snapshotTokens,
                    shouldRecordHistory = !state.justEvaluated
                )
            }
            is EvalResult.Error -> EqualsOutcome.Failed(
                error = strictEval,
                newState = state.copy(
                    liveResult = strictEval,
                    justEvaluated = false,
                    justFailedEquals = true,
                    cursor = null
                )
            )
            EvalResult.Empty -> EqualsOutcome.Ignored
        }
    }

    fun insertCanonical(
        state: State,
        rawCanonical: String,
        label: String = "",
        detail: String = "",
        nextId: () -> Long
    ): State? {
        val safeCanonical = NumberFormatter.sanitizeToCanonical(rawCanonical) ?: return null

        val replaceAll = shouldResetOnFreshInput(state)
        val currentTokens = if (replaceAll) {
            mutableListOf()
        } else {
            state.tokens.toMutableList()
        }

        val effective = resolveCursor(currentTokens, if (replaceAll) null else state.cursor)
        val insertPos = when (effective) {
            is ExprCursor.Between -> effective.index.coerceIn(0, currentTokens.size)
            is ExprCursor.InNumber -> {
                val idx = currentTokens.indexOfFirst { it.id == effective.tokenId }
                if (idx < 0) currentTokens.size else idx + 1
            }
        }
        val atEnd = insertPos == currentTokens.size

        val prev = currentTokens.getOrNull(insertPos - 1)
        var nextPos = insertPos
        when {
            prev == null -> {
                currentTokens.add(
                    insertPos,
                    ExprToken.NumberToken(nextId(), safeCanonical, label.take(24), detail)
                )
                nextPos = insertPos + 1
            }
            prev is ExprToken.NumberToken &&
                (prev.rawValue == "0" || prev.rawValue == "-0" || prev.rawValue == "-") -> {
                val value = if (prev.rawValue == "-0" || prev.rawValue == "-") {
                    negateCanonical(safeCanonical)
                } else {
                    safeCanonical
                }
                currentTokens[insertPos - 1] = prev.copy(
                    rawValue = value,
                    label = label.take(24).ifBlank { prev.label },
                    detailNote = detail.ifBlank { prev.detailNote },
                    exactValue = null,
                    exactRational = null,
                    isApproximate = false
                )
                nextPos = insertPos
            }
            prev is ExprToken.OperatorToken &&
                prev.op == MathOp.SUB &&
                isUnaryPosition(currentTokens, insertPos - 1) -> {
                currentTokens[insertPos - 1] = ExprToken.NumberToken(
                    id = nextId(),
                    rawValue = negateCanonical(safeCanonical),
                    label = label.take(24),
                    detailNote = detail
                )
                nextPos = insertPos
            }
            prev is ExprToken.OperatorToken && !prev.op.isPostfix -> {
                currentTokens.add(
                    insertPos,
                    ExprToken.NumberToken(nextId(), safeCanonical, label.take(24), detail)
                )
                nextPos = insertPos + 1
            }
            prev is ExprToken.ParenToken && prev.isOpen -> {
                currentTokens.add(
                    insertPos,
                    ExprToken.NumberToken(nextId(), safeCanonical, label.take(24), detail)
                )
                nextPos = insertPos + 1
            }
            else -> {
                // Never concatenate digits onto an existing decimal number; insert '+' cleanly
                currentTokens.add(insertPos, ExprToken.OperatorToken(nextId(), MathOp.ADD))
                currentTokens.add(
                    insertPos + 1,
                    ExprToken.NumberToken(nextId(), safeCanonical, label.take(24), detail)
                )
                nextPos = insertPos + 2
            }
        }
        val nextCursor = if (atEnd) null else ExprCursor.Between(nextPos)
        return recompute(currentTokens, justEvaluated = false, cursor = nextCursor, angleMode = state.angleMode)
    }

    /**
     * Inserts a scientific value (`Ans` or `Rand`) as a canonical [ExprToken.NumberToken].
     * Replaces a just-evaluated expression, or inserts with implicit multiplication after values.
     */
    fun onInsertScientificNumber(
        state: State,
        rawCanonical: String,
        exactValue: BigDecimal? = null,
        exactRational: BigRational? = null,
        isApproximate: Boolean = false,
        nextId: () -> Long
    ): State {
        val safeCanonical = NumberFormatter.sanitizeToCanonical(rawCanonical) ?: return state
        val numToken = ExprToken.NumberToken(
            id = nextId(),
            rawValue = safeCanonical,
            exactValue = exactValue,
            exactRational = exactRational,
            isApproximate = isApproximate
        )
        if (shouldResetOnFreshInput(state)) {
            return recompute(listOf(numToken), justEvaluated = false, cursor = null, angleMode = state.angleMode)
        }
        val currentTokens = state.tokens.toMutableList()
        val effective = resolveCursor(currentTokens, state.cursor)
        val insertPos = when (effective) {
            is ExprCursor.Between -> effective.index.coerceIn(0, currentTokens.size)
            is ExprCursor.InNumber -> {
                val idx = currentTokens.indexOfFirst { it.id == effective.tokenId }
                if (idx < 0) currentTokens.size else if (effective.charOffset == 0) idx else idx + 1
            }
        }
        val prev = currentTokens.getOrNull(insertPos - 1)
        if (prev is ExprToken.NumberToken && prev.rawValue.endsWith(".")) {
            currentTokens[insertPos - 1] = prev.copy(
                rawValue = cleanTrailingDot(prev.rawValue),
                exactValue = null,
                exactRational = null,
                isApproximate = false
            )
        }
        val refreshedPrev = currentTokens.getOrNull(insertPos - 1)
        if (refreshedPrev is ExprToken.NumberToken && refreshedPrev.rawValue == "-") {
            currentTokens[insertPos - 1] = numToken.copy(
                rawValue = negateCanonical(safeCanonical),
                exactValue = exactValue?.negate(),
                exactRational = exactRational?.negate()
            )
            val nextCursor = if (state.cursor == null || insertPos >= currentTokens.size) null else ExprCursor.Between(insertPos)
            return recompute(currentTokens, justEvaluated = false, cursor = nextCursor, angleMode = state.angleMode)
        }
        val atEnd = state.cursor == null || insertPos == currentTokens.size
        currentTokens.add(insertPos, numToken)
        val nextCursor = if (atEnd) null else ExprCursor.Between(insertPos + 1)
        return recompute(currentTokens, justEvaluated = false, cursor = nextCursor, angleMode = state.angleMode)
    }

    fun updateTokenNumberValue(state: State, tokenId: Long, rawInput: String): State? {
        val canonical = NumberFormatter.sanitizeToCanonical(rawInput) ?: return null
        val updated = state.tokens.map { token ->
            if (token is ExprToken.NumberToken && token.id == tokenId) {
                token.copy(rawValue = canonical, exactValue = null, exactRational = null, isApproximate = false)
            } else {
                token
            }
        }
        return recompute(
            updated,
            justEvaluated = false,
            cursor = resolveCursorOrNull(updated, state.cursor),
            angleMode = state.angleMode
        )
    }

    // --- Internal cursor-aware helpers ---

    private fun resolveCursor(tokens: List<ExprToken>, cursor: ExprCursor?): ExprCursor {
        return resolveCursorOrNull(tokens, cursor) ?: ExprCursor.Between(tokens.size)
    }

    private fun resolveCursorOrNull(tokens: List<ExprToken>, cursor: ExprCursor?): ExprCursor? {
        if (cursor == null) return null
        return when (cursor) {
            is ExprCursor.Between -> {
                val clamped = cursor.index.coerceIn(0, tokens.size)
                if (clamped == tokens.size) null else ExprCursor.Between(clamped)
            }
            is ExprCursor.InNumber -> {
                val tok = tokens.firstOrNull { it.id == cursor.tokenId } as? ExprToken.NumberToken
                if (tok == null) {
                    null
                } else {
                    ExprCursor.InNumber(tok.id, cursor.charOffset.coerceIn(0, tok.rawValue.length))
                }
            }
        }
    }

    private fun appendDigitToEnd(raw: String, digit: String): String = when {
        raw == "0" -> digit
        raw == "-0" -> "-$digit"
        raw == "-" -> "-$digit"
        countDigits(raw) >= MAX_NUMBER_DIGITS -> raw
        else -> raw + digit
    }

    private fun insertDigitInNumber(
        currentTokens: MutableList<ExprToken>,
        idx: Int,
        tok: ExprToken.NumberToken,
        rawOffset: Int,
        digit: String,
        nextId: () -> Long,
        angleMode: AngleMode = AngleMode.DEG
    ): State {
        val raw = tok.rawValue
        if (isScientific(raw)) {
            val mulId = nextId()
            val numId = nextId()
            currentTokens.add(idx + 1, ExprToken.OperatorToken(id = mulId, op = MathOp.MUL))
            currentTokens.add(idx + 2, ExprToken.NumberToken(id = numId, rawValue = digit))
            return recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.InNumber(numId, 1), angleMode = angleMode)
        }
        val pos = rawOffset.coerceIn(0, raw.length)
        val (updatedRaw, nextOffset) = when {
            raw == "-" -> "-$digit" to 2
            raw == "0" -> if (pos == 0 && digit != "0") "${digit}0" to 1 else digit to 1
            raw == "-0" -> "-$digit" to 2
            countDigits(raw) >= MAX_NUMBER_DIGITS -> raw to pos
            else -> {
                // Never insert a digit before the leading minus sign (would create "5-12")
                val safePos = if (raw.startsWith("-") && pos == 0) 1 else pos
                val inserted = raw.substring(0, safePos) + digit + raw.substring(safePos)
                val normalized = stripLeadingIntegerZeros(inserted)
                val shrink = inserted.length - normalized.length
                val targetOff = (safePos + 1 - shrink).coerceIn(0, normalized.length)
                normalized to targetOff
            }
        }
        currentTokens[idx] = tok.copy(rawValue = updatedRaw, exactValue = null, exactRational = null, isApproximate = false)
        return recompute(
            currentTokens,
            justEvaluated = false,
            cursor = ExprCursor.InNumber(tok.id, nextOffset),
            angleMode = angleMode
        )
    }

    private fun insertDecimalInNumber(
        currentTokens: MutableList<ExprToken>,
        idx: Int,
        tok: ExprToken.NumberToken,
        rawOffset: Int,
        nextId: () -> Long,
        angleMode: AngleMode = AngleMode.DEG
    ): State {
        val raw = tok.rawValue
        if (isScientific(raw)) {
            val mulId = nextId()
            val numId = nextId()
            currentTokens.add(idx + 1, ExprToken.OperatorToken(id = mulId, op = MathOp.MUL))
            currentTokens.add(idx + 2, ExprToken.NumberToken(id = numId, rawValue = "0."))
            return recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.InNumber(numId, 2), angleMode = angleMode)
        }
        if (raw.contains('.')) {
            return recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.InNumber(tok.id, rawOffset.coerceIn(0, raw.length)), angleMode = angleMode)
        }
        val pos = rawOffset.coerceIn(0, raw.length)
        val (updatedRaw, nextOffset) = when {
            raw == "-" -> "-0." to 3
            raw.startsWith("-") && pos <= 1 -> "-0.${raw.removePrefix("-")}" to 3
            pos == 0 -> "0.$raw" to 2
            else -> (raw.substring(0, pos) + "." + raw.substring(pos)) to (pos + 1)
        }
        currentTokens[idx] = tok.copy(rawValue = updatedRaw, exactValue = null, exactRational = null, isApproximate = false)
        return recompute(
            currentTokens,
            justEvaluated = false,
            cursor = ExprCursor.InNumber(tok.id, nextOffset),
            angleMode = angleMode
        )
    }

    private fun applyOperatorAtEnd(
        currentTokens: MutableList<ExprToken>,
        op: MathOp,
        nextId: () -> Long,
        angleMode: AngleMode = AngleMode.DEG
    ): State {
        // Clean trailing dangling decimal point on the preceding NumberToken (e.g. "5." -> "5")
        val lastBeforeOp = currentTokens.lastOrNull()
        if (lastBeforeOp is ExprToken.NumberToken && lastBeforeOp.rawValue.endsWith(".")) {
            currentTokens[currentTokens.lastIndex] = lastBeforeOp.copy(
                rawValue = cleanTrailingDot(lastBeforeOp.rawValue),
                exactValue = null,
                exactRational = null,
                isApproximate = false
            )
        }

        if (op.isPostfix) {
            val last = currentTokens.lastOrNull()
            val canApplyPostfix = (last is ExprToken.NumberToken &&
                last.rawValue != "-" && last.rawValue != "." && last.rawValue != "-.") ||
                last is ExprToken.ConstantToken ||
                (last is ExprToken.ParenToken && !last.isOpen) ||
                (last is ExprToken.OperatorToken && last.op.isPostfix)
            if (canApplyPostfix) {
                currentTokens.add(ExprToken.OperatorToken(id = nextId(), op = op))
            }
            return recompute(currentTokens, justEvaluated = false, cursor = null, angleMode = angleMode)
        }

        if (currentTokens.isEmpty()) {
            if (op == MathOp.SUB) {
                currentTokens.add(ExprToken.OperatorToken(id = nextId(), op = MathOp.SUB))
            }
            return recompute(currentTokens, justEvaluated = false, cursor = null, angleMode = angleMode)
        }

        val last = currentTokens.last()
        when {
            last is ExprToken.NumberToken && last.rawValue == "-" -> {
                if (op != MathOp.SUB) {
                    currentTokens.removeAt(currentTokens.lastIndex)
                    val prev = currentTokens.lastOrNull()
                    if (prev is ExprToken.OperatorToken && !prev.op.isPostfix) {
                        if (!isUnaryPosition(currentTokens, currentTokens.lastIndex)) {
                            currentTokens[currentTokens.lastIndex] = prev.copy(op = op)
                        }
                    } else if (prev is ExprToken.NumberToken ||
                        prev is ExprToken.ConstantToken ||
                        (prev is ExprToken.ParenToken && !prev.isOpen) ||
                        (prev is ExprToken.OperatorToken && prev.op.isPostfix)
                    ) {
                        currentTokens.add(ExprToken.OperatorToken(id = nextId(), op = op))
                    }
                }
            }
            last is ExprToken.OperatorToken && !last.op.isPostfix -> {
                if (isUnaryPosition(currentTokens, currentTokens.lastIndex)) {
                    if (op == MathOp.ADD) {
                        currentTokens.removeAt(currentTokens.lastIndex)
                    }
                } else if (op == MathOp.SUB && (last.op == MathOp.POW || last.op == MathOp.NTH_ROOT || last.op == MathOp.EXP10)) {
                    // Allow negative exponents / roots like 2^−3 and 5E−2
                    currentTokens.add(ExprToken.OperatorToken(id = nextId(), op = MathOp.SUB))
                } else {
                    currentTokens[currentTokens.lastIndex] = last.copy(op = op)
                }
            }
            last is ExprToken.ParenToken && last.isOpen -> {
                if (op == MathOp.SUB) {
                    currentTokens.add(ExprToken.OperatorToken(id = nextId(), op = MathOp.SUB))
                }
            }
            else -> {
                currentTokens.add(ExprToken.OperatorToken(id = nextId(), op = op))
            }
        }
        return recompute(currentTokens, justEvaluated = false, cursor = null, angleMode = angleMode)
    }

    private fun applyOperatorBetween(
        currentTokens: MutableList<ExprToken>,
        pos: Int,
        op: MathOp,
        nextId: () -> Long,
        angleMode: AngleMode = AngleMode.DEG
    ): State {
        val safePos = pos.coerceIn(0, currentTokens.size)
        if (safePos == currentTokens.size) {
            return applyOperatorAtEnd(currentTokens, op, nextId, angleMode)
        }

        val prev = currentTokens.getOrNull(safePos - 1)
        if (prev is ExprToken.NumberToken && prev.rawValue.endsWith(".")) {
            currentTokens[safePos - 1] = prev.copy(
                rawValue = cleanTrailingDot(prev.rawValue),
                exactValue = null,
                exactRational = null,
                isApproximate = false
            )
        }
        val refreshedPrev = currentTokens.getOrNull(safePos - 1)

        if (op.isPostfix) {
            val canApplyPostfix = (refreshedPrev is ExprToken.NumberToken &&
                refreshedPrev.rawValue != "-" && refreshedPrev.rawValue != "." && refreshedPrev.rawValue != "-.") ||
                refreshedPrev is ExprToken.ConstantToken ||
                (refreshedPrev is ExprToken.ParenToken && !refreshedPrev.isOpen) ||
                (refreshedPrev is ExprToken.OperatorToken && refreshedPrev.op.isPostfix)
            if (canApplyPostfix) {
                currentTokens.add(safePos, ExprToken.OperatorToken(id = nextId(), op = op))
                return recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(safePos + 1), angleMode = angleMode)
            }
            return recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(safePos), angleMode = angleMode)
        }

        val nextTok = currentTokens.getOrNull(safePos)

        if (safePos == 0) {
            if (nextTok is ExprToken.OperatorToken && nextTok.op == MathOp.SUB) {
                return if (op == MathOp.ADD) {
                    currentTokens.removeAt(0)
                    recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(0), angleMode = angleMode)
                } else {
                    recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(1), angleMode = angleMode)
                }
            }
            if (op == MathOp.SUB) {
                currentTokens.add(0, ExprToken.OperatorToken(id = nextId(), op = MathOp.SUB))
                return recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(1), angleMode = angleMode)
            }
            return recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(0), angleMode = angleMode)
        }

        return when {
            refreshedPrev is ExprToken.NumberToken && refreshedPrev.rawValue == "-" -> {
                if (op != MathOp.SUB) {
                    currentTokens.removeAt(safePos - 1)
                    applyOperatorBetween(currentTokens, safePos - 1, op, nextId, angleMode)
                } else {
                    recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(safePos), angleMode = angleMode)
                }
            }
            refreshedPrev is ExprToken.OperatorToken && !refreshedPrev.op.isPostfix -> {
                if (isUnaryPosition(currentTokens, safePos - 1)) {
                    if (op == MathOp.ADD) {
                        currentTokens.removeAt(safePos - 1)
                        recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(safePos - 1), angleMode = angleMode)
                    } else {
                        recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(safePos), angleMode = angleMode)
                    }
                } else if (op == MathOp.SUB && (refreshedPrev.op == MathOp.POW || refreshedPrev.op == MathOp.NTH_ROOT || refreshedPrev.op == MathOp.EXP10)) {
                    currentTokens.add(safePos, ExprToken.OperatorToken(id = nextId(), op = MathOp.SUB))
                    recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(safePos + 1), angleMode = angleMode)
                } else {
                    currentTokens[safePos - 1] = refreshedPrev.copy(op = op)
                    recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(safePos), angleMode = angleMode)
                }
            }
            refreshedPrev is ExprToken.ParenToken && refreshedPrev.isOpen -> {
                if (nextTok is ExprToken.OperatorToken && nextTok.op == MathOp.SUB) {
                    if (op == MathOp.ADD) {
                        currentTokens.removeAt(safePos)
                        recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(safePos), angleMode = angleMode)
                    } else {
                        recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(safePos + 1), angleMode = angleMode)
                    }
                } else if (op == MathOp.SUB) {
                    currentTokens.add(safePos, ExprToken.OperatorToken(id = nextId(), op = MathOp.SUB))
                    recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(safePos + 1), angleMode = angleMode)
                } else {
                    recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(safePos), angleMode = angleMode)
                }
            }
            nextTok is ExprToken.OperatorToken && nextTok.op.isPostfix -> {
                applyOperatorBetween(currentTokens, safePos + 1, op, nextId, angleMode)
            }
            nextTok is ExprToken.OperatorToken && !nextTok.op.isPostfix -> {
                currentTokens[safePos] = nextTok.copy(op = op)
                recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(safePos + 1), angleMode = angleMode)
            }
            else -> {
                currentTokens.add(safePos, ExprToken.OperatorToken(id = nextId(), op = op))
                recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(safePos + 1), angleMode = angleMode)
            }
        }
    }

    private fun applyParenthesisAtEnd(
        currentTokens: MutableList<ExprToken>,
        nextId: () -> Long,
        angleMode: AngleMode = AngleMode.DEG
    ): State {
        val last = currentTokens.lastOrNull()
        if (last is ExprToken.NumberToken && last.rawValue == "-") {
            currentTokens[currentTokens.lastIndex] = ExprToken.OperatorToken(
                id = nextId(),
                op = MathOp.SUB
            )
            currentTokens.add(ExprToken.ParenToken(id = nextId(), isOpen = true))
            return recompute(currentTokens, justEvaluated = false, cursor = null, angleMode = angleMode)
        }
        if (last is ExprToken.NumberToken && last.rawValue.endsWith(".")) {
            currentTokens[currentTokens.lastIndex] = last.copy(
                rawValue = cleanTrailingDot(last.rawValue),
                exactValue = null,
                exactRational = null,
                isApproximate = false
            )
        }

        val openCount = currentTokens.count { it is ExprToken.ParenToken && it.isOpen }
        val closeCount = currentTokens.count { it is ExprToken.ParenToken && !it.isOpen }
        val unclosed = openCount - closeCount
        val refreshedLast = currentTokens.lastOrNull()

        val shouldClose = unclosed > 0 && (
            refreshedLast is ExprToken.NumberToken ||
                refreshedLast is ExprToken.ConstantToken ||
                (refreshedLast is ExprToken.ParenToken && !refreshedLast.isOpen) ||
                (refreshedLast is ExprToken.OperatorToken && refreshedLast.op.isPostfix)
            )

        currentTokens.add(ExprToken.ParenToken(id = nextId(), isOpen = !shouldClose))
        return recompute(currentTokens, justEvaluated = false, cursor = null, angleMode = angleMode)
    }

    private fun toggleNumberTokenAt(
        currentTokens: MutableList<ExprToken>,
        index: Int,
        justEvaluated: Boolean
    ): Boolean {
        val tok = currentTokens[index] as ExprToken.NumberToken
        return when {
            tok.rawValue == "-" -> {
                currentTokens.removeAt(index)
                false
            }
            tok.rawValue == "0" -> {
                currentTokens[index] = tok.copy(rawValue = "-0", exactValue = null, exactRational = null, isApproximate = false)
                false
            }
            tok.rawValue == "-0" -> {
                currentTokens[index] = tok.copy(rawValue = "0", exactValue = null, exactRational = null, isApproximate = false)
                false
            }
            tok.rawValue.startsWith("-") -> {
                currentTokens[index] = tok.copy(
                    rawValue = tok.rawValue.removePrefix("-"),
                    exactValue = tok.exactValue?.negate(),
                    exactRational = tok.exactRational?.negate()
                )
                justEvaluated && currentTokens.size == 1
            }
            else -> {
                currentTokens[index] = tok.copy(
                    rawValue = "-${tok.rawValue}",
                    exactValue = tok.exactValue?.negate(),
                    exactRational = tok.exactRational?.negate()
                )
                justEvaluated && currentTokens.size == 1
            }
        }
    }

    private fun backspaceBeforeIndex(
        currentTokens: MutableList<ExprToken>,
        pos: Int,
        angleMode: AngleMode = AngleMode.DEG
    ): State {
        if (pos <= 0) {
            return recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(0), angleMode = angleMode)
        }
        val target = currentTokens[pos - 1]
        return if (target is ExprToken.NumberToken) {
            if (isScientific(target.rawValue)) {
                currentTokens.removeAt(pos - 1)
                recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(pos - 1), angleMode = angleMode)
            } else {
                val stripped = target.rawValue.dropLast(1)
                if (stripped.isEmpty() || stripped == "-") {
                    currentTokens.removeAt(pos - 1)
                    recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(pos - 1), angleMode = angleMode)
                } else {
                    currentTokens[pos - 1] = target.copy(rawValue = stripped, exactValue = null, exactRational = null, isApproximate = false)
                    recompute(
                        currentTokens,
                        justEvaluated = false,
                        cursor = ExprCursor.InNumber(target.id, stripped.length),
                        angleMode = angleMode
                    )
                }
            }
        } else {
            currentTokens.removeAt(pos - 1)
            var nextPos = pos - 1
            if (target is ExprToken.ParenToken && target.isOpen &&
                nextPos > 0 && currentTokens[nextPos - 1] is ExprToken.FunctionToken
            ) {
                currentTokens.removeAt(nextPos - 1)
                nextPos--
            }
            recompute(currentTokens, justEvaluated = false, cursor = ExprCursor.Between(nextPos), angleMode = angleMode)
        }
    }

    private fun cleanTrailingDot(raw: String): String {
        if (!raw.endsWith(".")) return raw
        val trimmed = raw.dropLast(1)
        return if (trimmed.isEmpty() || trimmed == "-0" || trimmed == "-") "0" else trimmed
    }

    private fun stripLeadingIntegerZeros(raw: String): String {
        val isNeg = raw.startsWith("-")
        val body = if (isNeg) raw.substring(1) else raw
        val dotIdx = body.indexOf('.')
        val intPart = if (dotIdx >= 0) body.substring(0, dotIdx) else body
        val fracPart = if (dotIdx >= 0) body.substring(dotIdx) else ""
        val trimmedInt = intPart.trimStart('0').ifEmpty { "0" }
        val prefix = if (isNeg) "-" else ""
        return "$prefix$trimmedInt$fracPart"
    }

    private fun normalizeAfterDeletion(raw: String): String {
        if (raw.startsWith(".")) return "0$raw"
        if (raw.startsWith("-.")) return "-0${raw.substring(1)}"
        return stripLeadingIntegerZeros(raw)
    }

    private fun isUnaryPosition(tokens: List<ExprToken>, index: Int): Boolean {
        val prev = tokens.getOrNull(index - 1)
        return prev == null ||
            (prev is ExprToken.ParenToken && prev.isOpen) ||
            (prev is ExprToken.OperatorToken && (prev.op == MathOp.POW || prev.op == MathOp.NTH_ROOT || prev.op == MathOp.EXP10))
    }

    private fun countDigits(raw: String): Int {
        var count = 0
        for (i in 0 until raw.length) {
            if (raw[i] in '0'..'9') count++
        }
        return count
    }

    private fun isScientific(raw: String): Boolean =
        raw.contains('E') || raw.contains('e')

    private fun negateCanonical(canonical: String): String {
        val bd = canonical.toBigDecimalOrNull() ?: return canonical
        if (bd.compareTo(BigDecimal.ZERO) == 0) return "0"
        return if (canonical.startsWith("-")) canonical.removePrefix("-") else "-$canonical"
    }

    private fun recompute(
        tokens: List<ExprToken>,
        justEvaluated: Boolean,
        cursor: ExprCursor? = null,
        angleMode: AngleMode = AngleMode.DEG
    ): State {
        val result = MathEngine.evaluate(tokens, allowIncompletePreview = true, angleMode = angleMode)
        return State(
            tokens = tokens,
            liveResult = result,
            justEvaluated = justEvaluated,
            justFailedEquals = false,
            cursor = resolveCursorOrNull(tokens, cursor),
            angleMode = angleMode
        )
    }
}
