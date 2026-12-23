package com.example

import com.example.data.BackupJsonCodec
import com.example.domain.math.CalculatorInputReducer
import com.example.domain.math.EvalResult
import com.example.domain.math.ExprCursor
import com.example.domain.math.ExprToken
import com.example.domain.math.MathEngine
import com.example.domain.math.MathOp
import com.example.domain.math.NumberFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CalculatorInputReducerTest {

    private class Harness {
        private var id = 1L
        var state = CalculatorInputReducer.State()
            private set

        private fun nextId() = id++

        fun digits(s: String) {
            for (ch in s) {
                when (ch) {
                    in '0'..'9' -> state = CalculatorInputReducer.onDigit(state, ch.toString(), ::nextId)
                    '.' -> state = CalculatorInputReducer.onDecimalPoint(state, ::nextId)
                    '+' -> state = CalculatorInputReducer.onOperator(state, MathOp.ADD, ::nextId)
                    '-', '−' -> state = CalculatorInputReducer.onOperator(state, MathOp.SUB, ::nextId)
                    '*', '×' -> state = CalculatorInputReducer.onOperator(state, MathOp.MUL, ::nextId)
                    '/', '÷' -> state = CalculatorInputReducer.onOperator(state, MathOp.DIV, ::nextId)
                    '%' -> state = CalculatorInputReducer.onOperator(state, MathOp.PERCENT, ::nextId)
                    '(', ')' -> state = CalculatorInputReducer.onParenthesis(state, ::nextId)
                    '±' -> state = CalculatorInputReducer.onToggleSign(state, ::nextId)
                    '⌫' -> state = CalculatorInputReducer.onBackspace(state)
                    'C' -> state = CalculatorInputReducer.onClearAll()
                    '=' -> equals()
                }
            }
        }

        fun equals(): CalculatorInputReducer.EqualsOutcome {
            val outcome = CalculatorInputReducer.onEquals(state, ::nextId)
            when (outcome) {
                is CalculatorInputReducer.EqualsOutcome.Evaluated -> state = outcome.newState
                is CalculatorInputReducer.EqualsOutcome.Failed -> state = outcome.newState
                CalculatorInputReducer.EqualsOutcome.Ignored -> Unit
            }
            return outcome
        }

        fun insert(canonical: String, label: String = "") {
            val updated = CalculatorInputReducer.insertCanonical(state, canonical, label, "", ::nextId)
            if (updated != null) state = updated
        }

        fun canonicalResult(): String {
            val res = state.liveResult
            assertTrue("Expected Success but got $res (tokens=${state.tokens})", res is EvalResult.Success)
            return (res as EvalResult.Success).canonical
        }
    }

    @Test
    fun unaryMinusBeforeParenthesesEvaluatesAccurately() {
        // Previously "-(3+4)" produced "-0 * (3+4) = 0"! Now MUST equal -7.
        val h = Harness()
        h.digits("-(3+4)=")
        assertEquals("-7", h.canonicalResult())

        // Leading negative number followed by addition: -5 + 8 = 3
        h.digits("C-5+8=")
        assertEquals("3", h.canonicalResult())

        // Negative decimal from leading minus: -.5 * 4 = -2
        h.digits("C-.5*4=")
        assertEquals("-2", h.canonicalResult())

        // Toggle sign after multiplication: 5 × ± 3 = -15
        h.digits("C5*±3=")
        assertEquals("-15", h.canonicalResult())

        // Toggle sign before parens after operator: 5 × ± ( 3 + 4 ) = -35
        h.digits("C5*±(3+4)=")
        assertEquals("-35", h.canonicalResult())
    }

    @Test
    fun unaryOperatorInsideParensCannotBeReplacedWithMulOrDiv() {
        val h = Harness()
        // Typing "(" then "-" then "×" must NOT create invalid "( ×"
        h.digits("(-*5+2)=")
        assertEquals("-3", h.canonicalResult())

        // Typing "(" then "-" then "+" cancels unary minus cleanly -> "(5+2) = 7"
        h.digits("C(-+5+2)=")
        assertEquals("7", h.canonicalResult())
    }

    @Test
    fun chainedEqualsPreservesFullPrecisionAndManualEditResetsExactValue() {
        val h = Harness()
        // 1 ÷ 3 = then × 3 = MUST equal 1 (zero rounding drift!)
        h.digits("1/3=")
        assertEquals("0.333333333333", h.canonicalResult())
        h.digits("*3=")
        assertEquals("1", h.canonicalResult())

        // 1 ÷ 3 = + 1 ÷ 3 = + 1 ÷ 3 = MUST equal 1
        h.digits("C1/3=+1/3=+1/3=")
        assertEquals("1", h.canonicalResult())

        // 1 ÷ 7 = then ± then × 7 = MUST equal -1
        h.digits("C1/7=±*7=")
        assertEquals("-1", h.canonicalResult())

        // Manual backspace edits the visible digits and drops hidden exactValue
        h.digits("C1/3=⌫*3=")
        assertEquals("0.99999999999", h.canonicalResult())
    }

    @Test
    fun scientificNotationResultsCannotBeCorruptedByBackspaceToggleSignOrDigits() {
        val h = Harness()
        // 999999999 × 999999999 = 9.99999998E+17
        h.digits("999999999*999999999=")
        assertEquals("9.99999998E+17", h.canonicalResult())

        // Pressing backspace on scientific notation clears the token cleanly instead of turning into "E+1"
        h.digits("⌫")
        assertTrue(h.state.tokens.isEmpty())

        // Pressing ± then digit after scientific result starts fresh instead of creating "E+175"
        h.digits("999999999*999999999=±")
        assertEquals("-9.99999998E+17", h.canonicalResult())
        h.digits("5")
        assertEquals("5", h.canonicalResult())

        // Continuing arithmetic on scientific result works cleanly
        h.digits("C1000000000*1000000000=")
        assertEquals("1E+18", h.canonicalResult())
        h.digits("/1000000000=")
        assertEquals("1000000000", h.canonicalResult())
    }

    @Test
    fun trailingDecimalPointsAreCleanedBeforeOperatorsAndParentheses() {
        val h = Harness()
        h.digits("5.+3=")
        assertEquals("8", h.canonicalResult())

        h.digits("C2.(3+4)=")
        assertEquals("14", h.canonicalResult())
    }

    @Test
    fun canonicalInsertionNeverMixesCommasAndDotsAndHandlesSignsCleanly() {
        val h = Harness()
        // Insert onto empty
        h.insert("12500.75", "Kira")
        assertEquals("12500.75", h.canonicalResult())

        // Insert another value onto existing number -> auto-inserts '+' (never concatenates decimals)
        h.insert("845.25", "Elektrik")
        assertEquals("13346", h.canonicalResult())

        // Insert negative canonical after unary minus -> double negative becomes positive!
        h.digits("C-")
        h.insert("-10")
        assertEquals("10", h.canonicalResult())

        // Insert positive canonical after toggle sign "-" -> becomes negative!
        h.digits("C5*±")
        h.insert("12.5")
        assertEquals("-62.5", h.canonicalResult())

        // Insert zero after "-" -> becomes "0" (never "-0")
        h.digits("C±")
        h.insert("0")
        assertEquals("0", (h.state.tokens.single() as ExprToken.NumberToken).rawValue)
    }

    @Test
    fun fuzzTest1000RandomKeypadSequencesMaintainAllInvariantsWithoutCrash() {
        val rng = Random(987654321)
        val keys = listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "+", "-", "*", "/", "%", "(", "±", "⌫", "=", "C", "INS")
        val h = Harness()

        repeat(1000) { step ->
            val key = keys[rng.nextInt(keys.size)]
            when (key) {
                "INS" -> h.insert(
                    listOf("1250.75", "-42.5", "0", "1E+16", "1E-10", "0.125")[rng.nextInt(6)]
                )
                else -> h.digits(key)
            }

            // Invariant 1: Every NumberToken has clean canonical syntax (no commas, spaces, or double dots)
            for (token in h.state.tokens) {
                if (token is ExprToken.NumberToken) {
                    assertFalse("Comma leaked at step $step: ${token.rawValue}", token.rawValue.contains(','))
                    assertFalse("Space leaked at step $step: ${token.rawValue}", token.rawValue.contains(' '))
                    assertTrue("Double dot at step $step: ${token.rawValue}", token.rawValue.count { it == '.' } <= 1)
                    // Display formatting must never throw
                    NumberFormatter.formatCanonicalForDisplay(token.rawValue)
                }
            }

            // Invariant 2: Preview builder and strict/preview evaluation must never throw
            MathEngine.buildExpressionPreview(h.state.tokens)
            MathEngine.evaluate(h.state.tokens, allowIncompletePreview = true)
            MathEngine.evaluate(h.state.tokens, allowIncompletePreview = false)

            // Invariant 3: Token JSON encoding & decoding must never throw
            val encoded = BackupJsonCodec.encodeTokens(h.state.tokens)
            val decoded = BackupJsonCodec.decodeTokens(encoded)
            assertEquals("Token count mismatch after JSON round-trip at step $step", h.state.tokens.size, decoded.size)
        }
    }

    @Test
    fun removeLastTokenDeletesWholeNumberBoxTogetherWithAttachedOperator() {
        val h = Harness()
        h.digits("12500+845-20")
        assertEquals(5, h.state.tokens.size)

        // Removes "- 20" (number box + its operator) in ONE single step!
        var s = CalculatorInputReducer.onRemoveLastToken(h.state)
        assertEquals(3, s.tokens.size)
        assertEquals("13345", (s.liveResult as EvalResult.Success).canonical)

        // Removes "+ 845" (number box + its operator) in ONE single step!
        s = CalculatorInputReducer.onRemoveLastToken(s)
        assertEquals(1, s.tokens.size)
        assertEquals("12500", (s.liveResult as EvalResult.Success).canonical)

        // Removes the remaining "12500" box
        s = CalculatorInputReducer.onRemoveLastToken(s)
        assertTrue(s.tokens.isEmpty())
        assertEquals(EvalResult.Empty, s.liveResult)

        // Calling again on empty state is a safe no-op
        s = CalculatorInputReducer.onRemoveLastToken(s)
        assertTrue(s.tokens.isEmpty())

        // Trailing percentage term: "200 + 10%" removes "+ 10%" in one step -> leaves 200
        val hPct = Harness()
        hPct.digits("200+10%")
        val afterPct = CalculatorInputReducer.onRemoveLastToken(hPct.state)
        assertEquals(1, afterPct.tokens.size)
        assertEquals("200", (afterPct.liveResult as EvalResult.Success).canonical)

        // Dangling trailing operator: "12500+" removes only "+" -> keeps 12500 intact
        val hDangling = Harness()
        hDangling.digits("12500+")
        val afterDangling = CalculatorInputReducer.onRemoveLastToken(hDangling.state)
        assertEquals(1, afterDangling.tokens.size)
        assertEquals("12500", (afterDangling.liveResult as EvalResult.Success).canonical)

        // Parenthesized expression: "5+(3+4)" -> removes ")", then "+ 4", then "3" (preserving "(")
        val hParen = Harness()
        hParen.digits("5+(3+4)")
        var p = CalculatorInputReducer.onRemoveLastToken(hParen.state) // drops ")"
        assertEquals(6, p.tokens.size)
        p = CalculatorInputReducer.onRemoveLastToken(p) // drops "+ 4" together
        assertEquals(4, p.tokens.size)
        p = CalculatorInputReducer.onRemoveLastToken(p) // drops "3" without deleting "("
        assertEquals(3, p.tokens.size)
        assertTrue(p.tokens.last() is ExprToken.ParenToken)
    }

    @Test
    fun rapidConsecutiveInputsAndDanglingDecimalSignGuardsStayExact() {
        val h = Harness()
        // Rapid consecutive operator switches + chained business percentages + parens
        h.digits("1000+-*÷-20%+18%*(2+3)=")
        // Operator switches resolve to last binary op: 1000 - 20% = 800, then + (18% * 5 = 0.9) = 800.9
        assertEquals("800.9", h.canonicalResult())

        // Dangling "-0." followed by operator or parenthesis normalizes cleanly to "0"
        h.digits("C-.+5=")
        assertEquals("5", h.canonicalResult())

        h.digits("C-.(3+4)=")
        assertEquals("0", h.canonicalResult())

        // Percent on incomplete unary minus is cleanly ignored (never produces invalid "-%")
        h.digits("C-%5+3=")
        assertEquals("-2", h.canonicalResult())
    }

    @Test
    fun digitalCursorEditsAnnotatedNumberInPlaceAndPreservesNote() {
        var nextId = 100L
        val gen = { nextId++ }
        val num1 = ExprToken.NumberToken(id = 1L, rawValue = "1200", label = "Kira", detailNote = "Ev kirası")
        val opAdd = ExprToken.OperatorToken(id = 2L, op = MathOp.ADD)
        val num2 = ExprToken.NumberToken(id = 3L, rawValue = "300", label = "Su", detailNote = "")

        var state = CalculatorInputReducer.State(
            tokens = listOf(num1, opAdd, num2),
            liveResult = MathEngine.evaluate(listOf(num1, opAdd, num2), allowIncompletePreview = true)
        )

        // Place cursor inside "1200" after '2' (offset 2 -> "12|00") and type '5' -> "12500"
        state = CalculatorInputReducer.setCursor(state, ExprCursor.InNumber(1L, 2))
        state = CalculatorInputReducer.onDigit(state, "5", gen)
        val edited1 = state.tokens[0] as ExprToken.NumberToken
        assertEquals("12500", edited1.rawValue)
        assertEquals("Kira", edited1.label)
        assertEquals("Ev kirası", edited1.detailNote)
        assertEquals("12800", (state.liveResult as EvalResult.Success).canonical)
        assertEquals(ExprCursor.InNumber(1L, 3), state.cursor)

        // Backspace at offset 3 removes '5' -> back to "1200" while still preserving "Kira"
        state = CalculatorInputReducer.onBackspace(state)
        val afterBs = state.tokens[0] as ExprToken.NumberToken
        assertEquals("1200", afterBs.rawValue)
        assertEquals("Kira", afterBs.label)
        assertEquals("1500", (state.liveResult as EvalResult.Success).canonical)

        // Insert decimal point mid-number ("12.00" -> 12 + 300 = 312)
        state = CalculatorInputReducer.onDecimalPoint(state, gen)
        assertEquals("12.00", (state.tokens[0] as ExprToken.NumberToken).rawValue)
        assertEquals("312", (state.liveResult as EvalResult.Success).canonical)

        // Toggle sign on first number while cursor is inside it -> "-12.00" + 300 = 288
        state = CalculatorInputReducer.onToggleSign(state, gen)
        assertEquals("-12.00", (state.tokens[0] as ExprToken.NumberToken).rawValue)
        assertEquals("288", (state.liveResult as EvalResult.Success).canonical)
    }

    @Test
    fun digitalCursorInsertsBeforeAndAfterOperatorAndSplitsNumbersCleanly() {
        var nextId = 200L
        val gen = { nextId++ }
        val h = Harness()
        h.digits("100+200")
        var state = h.state

        // Tap RIGHT half of '+' (Between(2): "100 + | 200") -> type "50+" -> "100 + 50 + 200 = 350"
        state = CalculatorInputReducer.setCursor(state, ExprCursor.Between(2))
        state = CalculatorInputReducer.onDigit(state, "5", gen)
        state = CalculatorInputReducer.onDigit(state, "0", gen)
        state = CalculatorInputReducer.onOperator(state, MathOp.ADD, gen)
        assertEquals("350", (state.liveResult as EvalResult.Success).canonical)

        // Tap RIGHT half of first '+' (Between(2)) and press '×' -> switches '+' to '×' -> "100 × 50 + 200 = 5200"
        state = CalculatorInputReducer.setCursor(state, ExprCursor.Between(2))
        state = CalculatorInputReducer.onOperator(state, MathOp.MUL, gen)
        assertEquals("5200", (state.liveResult as EvalResult.Success).canonical)

        // Tap LEFT half of '×' (Between(1): "100 | × 50 + 200") -> type "0" -> appends to "100" => "1000 × 50 + 200 = 50200"
        state = CalculatorInputReducer.setCursor(state, ExprCursor.Between(1))
        state = CalculatorInputReducer.onDigit(state, "0", gen)
        assertEquals("50200", (state.liveResult as EvalResult.Success).canonical)

        // Mid-number split: place cursor in middle of "1000" (offset 2 -> "10|00") and press '+' -> "10 + 0 × 50 + 200 = 210"
        val firstId = state.tokens[0].id
        state = CalculatorInputReducer.setCursor(state, ExprCursor.InNumber(firstId, 2))
        state = CalculatorInputReducer.onOperator(state, MathOp.ADD, gen)
        assertEquals("210", (state.liveResult as EvalResult.Success).canonical)
        // Right half of "10|00" MUST be normalized to "0", never unnormalized "00"!
        assertEquals("0", (state.tokens[2] as ExprToken.NumberToken).rawValue)
    }

    @Test
    fun chainedEqualsPreservesExactRationalAcrossCancellationAndSignToggle() {
        val h = Harness()
        // 1 ÷ 3 = -> × 3 = -> − 1 = MUST equal exact "0" (previously "-1E-40"!)
        h.digits("1/3=*3=-1=")
        assertEquals("0", h.canonicalResult())

        // 1 ÷ 7 = -> ± -> × 7 = -> + 1 = MUST equal exact "0"
        h.digits("C1/7=±*7=+1=")
        assertEquals("0", h.canonicalResult())

        // 1 ÷ 3 = -> + 1 ÷ 6 = -> + 1 ÷ 2 = -> − 1 = MUST equal exact "0"
        h.digits("C1/3=+1/6=+1/2=-1=")
        assertEquals("0", h.canonicalResult())
    }

    @Test
    fun midNumberSplitNormalizesLeadingZerosForOperatorAndParenthesis() {
        var nextId = 500L
        val gen = { nextId++ }

        // Split "1205" at offset 2 ("12|05") with '(' -> right token MUST be "5", not "05"
        val h1 = Harness()
        h1.digits("1205")
        val id1 = h1.state.tokens[0].id
        var s1 = CalculatorInputReducer.setCursor(h1.state, ExprCursor.InNumber(id1, 2))
        s1 = CalculatorInputReducer.onParenthesis(s1, gen)
        val nums1 = s1.tokens.filterIsInstance<ExprToken.NumberToken>()
        assertEquals(listOf("12", "5"), nums1.map { it.rawValue })
        assertEquals("60", (s1.liveResult as EvalResult.Success).canonical)

        // Split "100.25" at offset 1 ("1|00.25") with '+' -> right token MUST be "0.25", not "00.25"
        val h2 = Harness()
        h2.digits("100.25")
        val id2 = h2.state.tokens[0].id
        var s2 = CalculatorInputReducer.setCursor(h2.state, ExprCursor.InNumber(id2, 1))
        s2 = CalculatorInputReducer.onOperator(s2, MathOp.ADD, gen)
        val nums2 = s2.tokens.filterIsInstance<ExprToken.NumberToken>()
        assertEquals(listOf("1", "0.25"), nums2.map { it.rawValue })
        assertEquals("1.25", (s2.liveResult as EvalResult.Success).canonical)
    }

    @Test
    fun fuzzTest2000RandomKeypadAndCursorSequencesMaintainCanonicalInvariants() {
        val rng = Random(20261129)
        val keys = listOf(
            "0", "1", "2", "3", "4", "5", "6", "7", "8", "9",
            ".", "+", "-", "*", "/", "%", "(", "±", "⌫", "=", "C", "INS", "CUR", "DELTOK"
        )
        var nextId = 1L
        val gen = { nextId++ }
        var state = CalculatorInputReducer.State()

        repeat(2000) { step ->
            when (val key = keys[rng.nextInt(keys.size)]) {
                "INS" -> {
                    val sample = listOf("1250.75", "-42.5", "0", "1E+16", "1E-10", "0.125")[rng.nextInt(6)]
                    state = CalculatorInputReducer.insertCanonical(state, sample, "", "", gen) ?: state
                }
                "CUR" -> {
                    val cursor = if (state.tokens.isEmpty() || rng.nextInt(4) == 0) {
                        null
                    } else if (rng.nextBoolean()) {
                        ExprCursor.Between(rng.nextInt(0, state.tokens.size + 1))
                    } else {
                        val nums = state.tokens.filterIsInstance<ExprToken.NumberToken>()
                        if (nums.isEmpty()) {
                            ExprCursor.Between(rng.nextInt(0, state.tokens.size + 1))
                        } else {
                            val chosen = nums[rng.nextInt(nums.size)]
                            ExprCursor.InNumber(chosen.id, rng.nextInt(0, chosen.rawValue.length + 1))
                        }
                    }
                    state = CalculatorInputReducer.setCursor(state, cursor)
                }
                "DELTOK" -> state = CalculatorInputReducer.onRemoveLastToken(state)
                "C" -> state = CalculatorInputReducer.onClearAll()
                "⌫" -> state = CalculatorInputReducer.onBackspace(state)
                "±" -> state = CalculatorInputReducer.onToggleSign(state, gen)
                "(" -> state = CalculatorInputReducer.onParenthesis(state, gen)
                "." -> state = CalculatorInputReducer.onDecimalPoint(state, gen)
                "+" -> state = CalculatorInputReducer.onOperator(state, MathOp.ADD, gen)
                "-" -> state = CalculatorInputReducer.onOperator(state, MathOp.SUB, gen)
                "*" -> state = CalculatorInputReducer.onOperator(state, MathOp.MUL, gen)
                "/" -> state = CalculatorInputReducer.onOperator(state, MathOp.DIV, gen)
                "%" -> state = CalculatorInputReducer.onOperator(state, MathOp.PERCENT, gen)
                "=" -> {
                    when (val out = CalculatorInputReducer.onEquals(state, gen)) {
                        is CalculatorInputReducer.EqualsOutcome.Evaluated -> state = out.newState
                        is CalculatorInputReducer.EqualsOutcome.Failed -> state = out.newState
                        CalculatorInputReducer.EqualsOutcome.Ignored -> Unit
                    }
                }
                else -> state = CalculatorInputReducer.onDigit(state, key, gen)
            }

            // Invariants on every token
            for (token in state.tokens) {
                if (token is ExprToken.NumberToken) {
                    val raw = token.rawValue
                    assertFalse("Comma at step $step: $raw", raw.contains(','))
                    assertFalse("Space at step $step: $raw", raw.contains(' '))
                    assertTrue("Double dot at step $step: $raw", raw.count { it == '.' } <= 1)
                    // Never allow unnormalized multi-leading-zero integers like "00" or "05"
                    val unsigned = raw.removePrefix("-")
                    val intPart = unsigned.substringBefore('.').substringBefore('E').substringBefore('e')
                    assertFalse("Unnormalized leading zeros at step $step: $raw", intPart.length > 1 && intPart.startsWith("0"))
                    NumberFormatter.formatCanonicalForDisplay(raw)
                }
            }
            MathEngine.buildExpressionPreview(state.tokens)
            MathEngine.evaluate(state.tokens, allowIncompletePreview = true)
            MathEngine.evaluate(state.tokens, allowIncompletePreview = false)
            val encoded = BackupJsonCodec.encodeTokens(state.tokens)
            val decoded = BackupJsonCodec.decodeTokens(encoded)
            assertEquals("JSON round-trip mismatch at step $step", state.tokens.size, decoded.size)
        }
    }

    @Test
    fun midExpressionOperatorCursorPreventsAdjacentBinaryOpsAndHandlesUnaryMinus() {
        var nextId = 900L
        val gen = { nextId++ }

        // 1) Cursor immediately BEFORE an existing binary operator ("10 | × 20"): pressing '+' replaces '×' -> "10 + 20 = 30"
        val h = Harness()
        h.digits("10*20")
        var state = CalculatorInputReducer.setCursor(h.state, ExprCursor.Between(1))
        state = CalculatorInputReducer.onOperator(state, MathOp.ADD, gen)
        assertEquals(3, state.tokens.size)
        assertEquals(MathOp.ADD, (state.tokens[1] as ExprToken.OperatorToken).op)
        assertEquals("30", (state.liveResult as EvalResult.Success).canonical)

        // 2) Cursor at position 0 ("| 50"): pressing '−' inserts unary minus -> "-50"; pressing '−' again does NOT stack "--"; pressing '+' cancels it back to "50"
        val h2 = Harness()
        h2.digits("50")
        var s2 = CalculatorInputReducer.setCursor(h2.state, ExprCursor.Between(0))
        s2 = CalculatorInputReducer.onOperator(s2, MathOp.SUB, gen)
        assertEquals("-50", (s2.liveResult as EvalResult.Success).canonical)
        val sizeAfterUnary = s2.tokens.size
        s2 = CalculatorInputReducer.onOperator(s2, MathOp.SUB, gen)
        assertEquals("Should not stack double unary minus", sizeAfterUnary, s2.tokens.size)
        s2 = CalculatorInputReducer.onOperator(s2, MathOp.ADD, gen)
        assertEquals("50", (s2.liveResult as EvalResult.Success).canonical)

        // 3) Adjacent NumberTokens preview explicitly shows '×' matching implicit multiplication
        val adjacentTokens = listOf<ExprToken>(
            ExprToken.NumberToken(1L, "10"),
            ExprToken.NumberToken(2L, "20")
        )
        assertEquals("10 × 20", MathEngine.buildExpressionPreview(adjacentTokens))
        assertEquals("200", (MathEngine.evaluate(adjacentTokens, false) as EvalResult.Success).canonical)
    }

    @Test
    fun midExpressionParenthesisAfterLoneMinusAndOperatorBeforePercent() {
        var nextId = 1200L
        val gen = { nextId++ }

        // 1) Mid-expression onParenthesis right after lone NumberToken("-"):
        //    "(5 + -| 3" + "()" must convert "-" to OperatorToken(SUB) and insert OPEN "(", never broken ")"
        val baseTokens = listOf<ExprToken>(
            ExprToken.ParenToken(1L, isOpen = true),
            ExprToken.NumberToken(2L, "5"),
            ExprToken.OperatorToken(3L, MathOp.ADD),
            ExprToken.NumberToken(4L, "-"),
            ExprToken.NumberToken(5L, "3")
        )
        var s = CalculatorInputReducer.State(tokens = baseTokens, cursor = ExprCursor.Between(4))
        s = CalculatorInputReducer.onParenthesis(s, gen)
        assertTrue(s.tokens[3] is ExprToken.OperatorToken && (s.tokens[3] as ExprToken.OperatorToken).op == MathOp.SUB)
        assertTrue(s.tokens[4] is ExprToken.ParenToken && (s.tokens[4] as ExprToken.ParenToken).isOpen)
        assertEquals(ExprCursor.Between(5), s.cursor)

        // 2) Mid-expression operator immediately before '%':
        //    "10 | % + 5" + "×" must step past '%' and replace '+' cleanly -> "10% × 5 = 0.5"
        val pctTokens = listOf<ExprToken>(
            ExprToken.NumberToken(10L, "10"),
            ExprToken.OperatorToken(11L, MathOp.PERCENT),
            ExprToken.OperatorToken(12L, MathOp.ADD),
            ExprToken.NumberToken(13L, "5")
        )
        var sPct = CalculatorInputReducer.State(tokens = pctTokens, cursor = ExprCursor.Between(1))
        sPct = CalculatorInputReducer.onOperator(sPct, MathOp.MUL, gen)
        assertEquals(4, sPct.tokens.size)
        assertEquals(MathOp.PERCENT, (sPct.tokens[1] as ExprToken.OperatorToken).op)
        assertEquals(MathOp.MUL, (sPct.tokens[2] as ExprToken.OperatorToken).op)
        assertEquals("0.5", (sPct.liveResult as EvalResult.Success).canonical)

        // 3) Mid-expression operator immediately before trailing '%':
        //    "10 | %" + "+" -> "10% +" (valid expression, never "10 + %")
        val trailingPctTokens = listOf<ExprToken>(
            ExprToken.NumberToken(20L, "10"),
            ExprToken.OperatorToken(21L, MathOp.PERCENT)
        )
        var sTrail = CalculatorInputReducer.State(tokens = trailingPctTokens, cursor = ExprCursor.Between(1))
        sTrail = CalculatorInputReducer.onOperator(sTrail, MathOp.ADD, gen)
        assertEquals(3, sTrail.tokens.size)
        assertEquals(MathOp.PERCENT, (sTrail.tokens[1] as ExprToken.OperatorToken).op)
        assertEquals(MathOp.ADD, (sTrail.tokens[2] as ExprToken.OperatorToken).op)
        assertEquals("0.1", (sTrail.liveResult as EvalResult.Success).canonical)
    }

    @Test
    fun inNumberBackspaceUnsticksZeroDotAndPositionsCursorForIntegerReplacement() {
        var nextId = 1500L
        val gen = { nextId++ }

        // 1) "0|." + Backspace MUST remove the token cleanly instead of staying stuck on "0."
        val sZeroDot = CalculatorInputReducer.State(
            tokens = listOf(ExprToken.NumberToken(1L, "0.")),
            cursor = ExprCursor.InNumber(1L, 1)
        )
        val afterZeroDotBs = CalculatorInputReducer.onBackspace(sZeroDot)
        assertTrue("Expected 0|. backspace to delete token, got ${afterZeroDotBs.tokens}", afterZeroDotBs.tokens.isEmpty())

        // 2) "-0|." + Backspace MUST also remove the token cleanly
        val sNegZeroDot = CalculatorInputReducer.State(
            tokens = listOf(ExprToken.NumberToken(2L, "-0.")),
            cursor = ExprCursor.InNumber(2L, 2)
        )
        val afterNegZeroDotBs = CalculatorInputReducer.onBackspace(sNegZeroDot)
        assertTrue(afterNegZeroDotBs.tokens.isEmpty())

        // 3) "1|.5" + Backspace -> "0|.5" (cursor at offset 1) -> typing "2" yields "2.5" (not "20.5")
        val sOnePointFive = CalculatorInputReducer.State(
            tokens = listOf(ExprToken.NumberToken(3L, "1.5")),
            cursor = ExprCursor.InNumber(3L, 1)
        )
        val afterDelOne = CalculatorInputReducer.onBackspace(sOnePointFive)
        assertEquals("0.5", (afterDelOne.tokens.single() as ExprToken.NumberToken).rawValue)
        assertEquals(ExprCursor.InNumber(3L, 1), afterDelOne.cursor)
        val afterTypeTwo = CalculatorInputReducer.onDigit(afterDelOne, "2", gen)
        assertEquals("2.5", (afterTypeTwo.tokens.single() as ExprToken.NumberToken).rawValue)
    }

    @Test
    fun scientificFunctionsConstantsPostfixOpsAndAngleToggleWorkCleanly() {
        var nextId = 2000L
        val gen = { nextId++ }
        var s = CalculatorInputReducer.State()

        // sin(30) in DEG = 0.5
        s = CalculatorInputReducer.onFunction(s, com.example.domain.math.MathFunc.SIN, gen)
        s = CalculatorInputReducer.onDigit(s, "3", gen)
        s = CalculatorInputReducer.onDigit(s, "0", gen)
        s = CalculatorInputReducer.onParenthesis(s, gen)
        assertEquals("0.5", (s.liveResult as EvalResult.Success).canonical)

        // Switching DEG -> RAD immediately re-evaluates liveResult
        s = CalculatorInputReducer.setAngleMode(s, com.example.domain.math.AngleMode.RAD)
        assertTrue(s.liveResult is EvalResult.Success)
        assertTrue((s.liveResult as EvalResult.Success).canonical != "0.5")

        // Backspace on newly inserted function + '(' deletes BOTH tokens together
        var sFunc = CalculatorInputReducer.State()
        sFunc = CalculatorInputReducer.onFunction(sFunc, com.example.domain.math.MathFunc.SQRT, gen)
        assertEquals(2, sFunc.tokens.size)
        sFunc = CalculatorInputReducer.onBackspace(sFunc)
        assertTrue(sFunc.tokens.isEmpty())

        // Wrapping a just-evaluated result with √: 9 = -> √ -> √(9) = 3
        var sWrap = CalculatorInputReducer.State()
        sWrap = CalculatorInputReducer.onDigit(sWrap, "9", gen)
        val eq = CalculatorInputReducer.onEquals(sWrap, gen) as CalculatorInputReducer.EqualsOutcome.Evaluated
        sWrap = CalculatorInputReducer.onFunction(eq.newState, com.example.domain.math.MathFunc.SQRT, gen)
        assertEquals("3", (sWrap.liveResult as EvalResult.Success).canonical)

        // Postfix x² and x! + constant π JSON round-trip
        var sPost = CalculatorInputReducer.State()
        sPost = CalculatorInputReducer.onDigit(sPost, "5", gen)
        sPost = CalculatorInputReducer.onOperator(sPost, MathOp.FACTORIAL, gen)
        assertEquals("120", (sPost.liveResult as EvalResult.Success).canonical)
        sPost = CalculatorInputReducer.onOperator(sPost, MathOp.ADD, gen)
        sPost = CalculatorInputReducer.onConstant(sPost, com.example.domain.math.MathConst.PI, gen)
        val encoded = BackupJsonCodec.encodeTokens(sPost.tokens)
        val decoded = BackupJsonCodec.decodeTokens(encoded)
        assertEquals(sPost.tokens.size, decoded.size)
        assertTrue(decoded.last() is ExprToken.ConstantToken)

        // onClearAll defaults to DEG when omitted and preserves RAD when passed
        val clearedDefault = CalculatorInputReducer.onClearAll()
        assertTrue(clearedDefault.tokens.isEmpty())
        assertEquals(com.example.domain.math.AngleMode.DEG, clearedDefault.angleMode)
        assertEquals(EvalResult.Empty, clearedDefault.liveResult)

        val clearedRad = CalculatorInputReducer.onClearAll(com.example.domain.math.AngleMode.RAD)
        assertTrue(clearedRad.tokens.isEmpty())
        assertEquals(com.example.domain.math.AngleMode.RAD, clearedRad.angleMode)

        // Pressing ± in RAD mode MUST preserve AngleMode.RAD (never silently reset to DEG)
        var sRad = CalculatorInputReducer.setAngleMode(CalculatorInputReducer.State(), com.example.domain.math.AngleMode.RAD)
        sRad = CalculatorInputReducer.onFunction(sRad, com.example.domain.math.MathFunc.SIN, gen)
        sRad = CalculatorInputReducer.onDigit(sRad, "1", gen)
        sRad = CalculatorInputReducer.onToggleSign(sRad, gen)
        assertEquals(com.example.domain.math.AngleMode.RAD, sRad.angleMode)
        assertTrue((sRad.liveResult as EvalResult.Success).value.toDouble() in -0.85..-0.83)
    }

    @Test
    fun onEqualsAutoBalancesUnclosedParensInSnapshotAndRejectsEmptyParens() {
        var nextId = 3000L
        val gen = { nextId++ }

        // sin(30 + '=' -> 0.5 and snapshotTokens balanced as sin(30)
        var s1 = CalculatorInputReducer.State()
        s1 = CalculatorInputReducer.onFunction(s1, com.example.domain.math.MathFunc.SIN, gen)
        s1 = CalculatorInputReducer.onDigit(s1, "3", gen)
        s1 = CalculatorInputReducer.onDigit(s1, "0", gen)
        val out1 = CalculatorInputReducer.onEquals(s1, gen)
        assertTrue("Expected Evaluated for sin(30, got $out1", out1 is CalculatorInputReducer.EqualsOutcome.Evaluated)
        val eval1 = out1 as CalculatorInputReducer.EqualsOutcome.Evaluated
        assertEquals("0.5", eval1.evalResult.canonical)
        assertEquals("sin(30)", MathEngine.buildExpressionPreview(eval1.snapshotTokens))
        val resTok1 = eval1.newState.tokens.single() as ExprToken.NumberToken
        assertEquals("Sonuç: sin(30)", resTok1.detailNote)

        // √(144 + 25 + '=' -> 13 and snapshotTokens balanced as √(144 + 25)
        var s2 = CalculatorInputReducer.State()
        s2 = CalculatorInputReducer.onFunction(s2, com.example.domain.math.MathFunc.SQRT, gen)
        for (d in "144") s2 = CalculatorInputReducer.onDigit(s2, d.toString(), gen)
        s2 = CalculatorInputReducer.onOperator(s2, MathOp.ADD, gen)
        for (d in "25") s2 = CalculatorInputReducer.onDigit(s2, d.toString(), gen)
        val eval2 = CalculatorInputReducer.onEquals(s2, gen) as CalculatorInputReducer.EqualsOutcome.Evaluated
        assertEquals("13", eval2.evalResult.canonical)
        assertEquals("√(144 + 25)", MathEngine.buildExpressionPreview(eval2.snapshotTokens))

        // Nested unclosed parens: sin(cos(0 + '=' -> balanced as sin(cos(0))
        var sNested = CalculatorInputReducer.State()
        sNested = CalculatorInputReducer.onFunction(sNested, com.example.domain.math.MathFunc.SIN, gen)
        sNested = CalculatorInputReducer.onFunction(sNested, com.example.domain.math.MathFunc.COS, gen)
        sNested = CalculatorInputReducer.onDigit(sNested, "0", gen)
        val evalNested = CalculatorInputReducer.onEquals(sNested, gen) as CalculatorInputReducer.EqualsOutcome.Evaluated
        assertEquals("sin(cos(0))", MathEngine.buildExpressionPreview(evalNested.snapshotTokens))

        // Empty open paren: sin( + '=' MUST fail
        var sEmpty = CalculatorInputReducer.State()
        sEmpty = CalculatorInputReducer.onFunction(sEmpty, com.example.domain.math.MathFunc.SIN, gen)
        val outEmpty = CalculatorInputReducer.onEquals(sEmpty, gen)
        assertTrue("Expected Failed for sin(, got $outEmpty", outEmpty is CalculatorInputReducer.EqualsOutcome.Failed)

        // Empty open paren after number: 60cos( + '=' MUST fail
        var sEmptyAfterNum = CalculatorInputReducer.State()
        sEmptyAfterNum = CalculatorInputReducer.onDigit(sEmptyAfterNum, "6", gen)
        sEmptyAfterNum = CalculatorInputReducer.onDigit(sEmptyAfterNum, "0", gen)
        sEmptyAfterNum = CalculatorInputReducer.onFunction(sEmptyAfterNum, com.example.domain.math.MathFunc.COS, gen)
        val outEmptyAfterNum = CalculatorInputReducer.onEquals(sEmptyAfterNum, gen)
        assertTrue("Expected Failed for 60cos(, got $outEmptyAfterNum", outEmptyAfterNum is CalculatorInputReducer.EqualsOutcome.Failed)
    }

    @Test
    fun errorRecoveryResetsOnFreshInputWhilePreservingBackspaceAndLiveMidTyping() {
        var nextId = 4000L
        val gen = { nextId++ }

        fun failedAsin2State(): CalculatorInputReducer.State {
            var s = CalculatorInputReducer.State()
            s = CalculatorInputReducer.onFunction(s, com.example.domain.math.MathFunc.ASIN, gen)
            s = CalculatorInputReducer.onDigit(s, "2", gen)
            s = CalculatorInputReducer.onParenthesis(s, gen)
            val failed = CalculatorInputReducer.onEquals(s, gen) as CalculatorInputReducer.EqualsOutcome.Failed
            assertEquals(com.example.domain.math.MathErrorCode.OUT_OF_DOMAIN, failed.error.code)
            return failed.newState
        }

        // 1) After sin⁻¹(2) = -> pressing 5 clears error and leaves only 5
        val afterDigit = CalculatorInputReducer.onDigit(failedAsin2State(), "5", gen)
        assertEquals(1, afterDigit.tokens.size)
        assertEquals("5", (afterDigit.liveResult as EvalResult.Success).canonical)
        assertFalse(afterDigit.justFailedEquals)

        // 2) After sin⁻¹(2) = -> '.', 'π', '√', '(', and 'Ans' all start fresh cleanly
        val afterDot = CalculatorInputReducer.onDecimalPoint(failedAsin2State(), gen)
        assertEquals("0.", (afterDot.tokens.single() as ExprToken.NumberToken).rawValue)

        val afterConst = CalculatorInputReducer.onConstant(failedAsin2State(), com.example.domain.math.MathConst.PI, gen)
        assertTrue(afterConst.tokens.single() is ExprToken.ConstantToken)

        val afterFunc = CalculatorInputReducer.onFunction(failedAsin2State(), com.example.domain.math.MathFunc.SQRT, gen)
        assertEquals(2, afterFunc.tokens.size)
        assertEquals(com.example.domain.math.MathFunc.SQRT, (afterFunc.tokens[0] as ExprToken.FunctionToken).func)

        val afterParen = CalculatorInputReducer.onParenthesis(failedAsin2State(), gen)
        assertTrue(afterParen.tokens.single() is ExprToken.ParenToken && (afterParen.tokens.single() as ExprToken.ParenToken).isOpen)

        val afterAns = CalculatorInputReducer.onInsertScientificNumber(failedAsin2State(), "42", nextId = gen)
        assertEquals("42", (afterAns.liveResult as EvalResult.Success).canonical)

        // 3) After sin⁻¹(2) = -> Backspace deletes ')' so user can fix '2' to '0.5' -> 30°
        var editable = CalculatorInputReducer.onBackspace(failedAsin2State())
        assertFalse(editable.justFailedEquals)
        assertEquals(3, editable.tokens.size) // sin⁻¹, (, 2
        editable = CalculatorInputReducer.onBackspace(editable) // sin⁻¹, (
        editable = CalculatorInputReducer.onDigit(editable, "0", gen)
        editable = CalculatorInputReducer.onDecimalPoint(editable, gen)
        editable = CalculatorInputReducer.onDigit(editable, "5", gen)
        assertEquals("30", (editable.liveResult as EvalResult.Success).canonical)

        // 4) Live sealed closed error sin⁻¹(2) (even before pressing '=') recovers cleanly on '5'
        var sLiveClosed = CalculatorInputReducer.State()
        sLiveClosed = CalculatorInputReducer.onFunction(sLiveClosed, com.example.domain.math.MathFunc.ASIN, gen)
        sLiveClosed = CalculatorInputReducer.onDigit(sLiveClosed, "2", gen)
        sLiveClosed = CalculatorInputReducer.onParenthesis(sLiveClosed, gen)
        assertTrue(sLiveClosed.liveResult is EvalResult.Error)
        val afterLiveReset = CalculatorInputReducer.onDigit(sLiveClosed, "5", gen)
        assertEquals(1, afterLiveReset.tokens.size)
        assertEquals("5", (afterLiveReset.liveResult as EvalResult.Success).canonical)

        // 5) CRITICAL: Transient live-preview errors while still typing MUST NEVER wipe the expression!
        // 1 ÷ 0.5 = 2 (transient DIVIDE_BY_ZERO after '0')
        val hDivDec = Harness()
        hDivDec.digits("1/0.5=")
        assertEquals("2", hDivDec.canonicalResult())

        // ln(0.5) (transient OUT_OF_DOMAIN after '0')
        var sLn = CalculatorInputReducer.State()
        sLn = CalculatorInputReducer.onFunction(sLn, com.example.domain.math.MathFunc.LN, gen)
        sLn = CalculatorInputReducer.onDigit(sLn, "0", gen)
        assertTrue(sLn.liveResult is EvalResult.Error)
        sLn = CalculatorInputReducer.onDecimalPoint(sLn, gen)
        sLn = CalculatorInputReducer.onDigit(sLn, "5", gen)
        assertTrue("ln(0.5) must stay intact and evaluate", sLn.liveResult is EvalResult.Success)
        assertEquals(3, sLn.tokens.size)

        // tan(90.5) (transient DOMAIN_ERROR after '90')
        var sTan = CalculatorInputReducer.State()
        sTan = CalculatorInputReducer.onFunction(sTan, com.example.domain.math.MathFunc.TAN, gen)
        sTan = CalculatorInputReducer.onDigit(sTan, "9", gen)
        sTan = CalculatorInputReducer.onDigit(sTan, "0", gen)
        assertTrue(sTan.liveResult is EvalResult.Error)
        sTan = CalculatorInputReducer.onDecimalPoint(sTan, gen)
        sTan = CalculatorInputReducer.onDigit(sTan, "5", gen)
        assertTrue("tan(90.5) must stay intact and evaluate", sTan.liveResult is EvalResult.Success)

        // √(-4 + 20) = 4 (transient OUT_OF_DOMAIN after '-4' and '+')
        var sSqrtSum = CalculatorInputReducer.State()
        sSqrtSum = CalculatorInputReducer.onFunction(sSqrtSum, com.example.domain.math.MathFunc.SQRT, gen)
        sSqrtSum = CalculatorInputReducer.onOperator(sSqrtSum, MathOp.SUB, gen)
        sSqrtSum = CalculatorInputReducer.onDigit(sSqrtSum, "4", gen)
        sSqrtSum = CalculatorInputReducer.onOperator(sSqrtSum, MathOp.ADD, gen)
        assertTrue(sSqrtSum.liveResult is EvalResult.Error)
        sSqrtSum = CalculatorInputReducer.onDigit(sSqrtSum, "2", gen)
        sSqrtSum = CalculatorInputReducer.onDigit(sSqrtSum, "0", gen)
        assertEquals("4", (sSqrtSum.liveResult as EvalResult.Success).canonical)

        // cos⁻¹(2 ÷ 4) = 60 (transient OUT_OF_DOMAIN after '2' and '÷')
        var sAcosDiv = CalculatorInputReducer.State()
        sAcosDiv = CalculatorInputReducer.onFunction(sAcosDiv, com.example.domain.math.MathFunc.ACOS, gen)
        sAcosDiv = CalculatorInputReducer.onDigit(sAcosDiv, "2", gen)
        sAcosDiv = CalculatorInputReducer.onOperator(sAcosDiv, MathOp.DIV, gen)
        assertTrue(sAcosDiv.liveResult is EvalResult.Error)
        sAcosDiv = CalculatorInputReducer.onDigit(sAcosDiv, "4", gen)
        assertEquals("60", (sAcosDiv.liveResult as EvalResult.Success).canonical)

        // 1 ÷ (5 - 5)^0 = 1 (operator after closed error does not wipe)
        var sPowZero = CalculatorInputReducer.State()
        sPowZero = CalculatorInputReducer.onDigit(sPowZero, "1", gen)
        sPowZero = CalculatorInputReducer.onOperator(sPowZero, MathOp.DIV, gen)
        sPowZero = CalculatorInputReducer.onParenthesis(sPowZero, gen)
        sPowZero = CalculatorInputReducer.onDigit(sPowZero, "5", gen)
        sPowZero = CalculatorInputReducer.onOperator(sPowZero, MathOp.SUB, gen)
        sPowZero = CalculatorInputReducer.onDigit(sPowZero, "5", gen)
        sPowZero = CalculatorInputReducer.onParenthesis(sPowZero, gen)
        assertTrue(sPowZero.liveResult is EvalResult.Error)
        sPowZero = CalculatorInputReducer.onOperator(sPowZero, MathOp.POW, gen)
        sPowZero = CalculatorInputReducer.onDigit(sPowZero, "0", gen)
        assertEquals("1", (sPowZero.liveResult as EvalResult.Success).canonical)
    }
}

