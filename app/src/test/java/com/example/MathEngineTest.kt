package com.example

import com.example.data.BackupJsonCodec
import com.example.data.HistoryCategory
import com.example.data.HistoryEntity
import com.example.domain.math.BigRational
import com.example.domain.math.DeskMathCalculators
import com.example.domain.math.EvalResult
import com.example.domain.math.ExprToken
import com.example.domain.math.FileSizeUnit
import com.example.domain.math.MathEngine
import com.example.domain.math.MathOp
import com.example.domain.math.NumberFormatter
import com.example.domain.math.ProportionMode
import com.example.domain.math.SpeedUnit
import com.example.domain.math.UnitPriceCategory
import com.example.domain.math.UnitPriceErrorCode
import com.example.domain.math.UnitPriceUnit
import com.example.domain.math.UnitPriceWinner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.random.Random

class MathEngineTest {

    private fun num(v: String, id: Long = 1L, label: String = "", detail: String = "") =
        ExprToken.NumberToken(id = id, rawValue = v, label = label, detailNote = detail)

    private fun op(op: MathOp, id: Long = 2L) = ExprToken.OperatorToken(id = id, op = op)

    private fun paren(open: Boolean, id: Long = 3L) = ExprToken.ParenToken(id = id, isOpen = open)

    private fun evalSuccess(tokens: List<ExprToken>, allowIncomplete: Boolean = false): EvalResult.Success {
        val res = MathEngine.evaluate(tokens, allowIncompletePreview = allowIncomplete)
        assertTrue("Expected Success but got $res", res is EvalResult.Success)
        return res as EvalResult.Success
    }

    @Test
    fun bigDecimalAdditionAndSubtractionHaveZeroFloatingPointDrift() {
        assertEquals("0.3", evalSuccess(listOf(num("0.1", 1), op(MathOp.ADD, 2), num("0.2", 3))).canonical)
        assertEquals("0.2", evalSuccess(listOf(num("0.3", 1), op(MathOp.SUB, 2), num("0.1", 3))).canonical)
        assertEquals("1999", evalSuccess(listOf(num("19.99", 1), op(MathOp.MUL, 2), num("100", 3))).canonical)
        assertEquals(
            "0",
            evalSuccess(
                listOf(
                    num("0.1", 1), op(MathOp.ADD, 2), num("0.1", 3), op(MathOp.ADD, 4),
                    num("0.1", 5), op(MathOp.SUB, 6), num("0.3", 7)
                )
            ).canonical
        )
        // Large-magnitude cancellation
        assertEquals(
            "0.5",
            evalSuccess(
                listOf(num("1000000000000000.5", 1), op(MathOp.SUB, 2), num("1000000000000000", 3))
            ).canonical
        )
    }

    @Test
    fun guardDigitsEliminateRepeatingDecimalRoundTripDrift() {
        // (1 ÷ 3) × 3 == 1
        assertEquals(
            "1",
            evalSuccess(listOf(num("1", 1), op(MathOp.DIV, 2), num("3", 3), op(MathOp.MUL, 4), num("3", 5))).canonical
        )
        // (1 ÷ 7) × 7 == 1
        assertEquals(
            "1",
            evalSuccess(listOf(num("1", 1), op(MathOp.DIV, 2), num("7", 3), op(MathOp.MUL, 4), num("7", 5))).canonical
        )
        // (1 ÷ 9) × 9 == 1
        assertEquals(
            "1",
            evalSuccess(listOf(num("1", 1), op(MathOp.DIV, 2), num("9", 3), op(MathOp.MUL, 4), num("9", 5))).canonical
        )
        // (1 ÷ 3) + (2 ÷ 3) == 1
        assertEquals(
            "1",
            evalSuccess(
                listOf(
                    paren(true, 1), num("1", 2), op(MathOp.DIV, 3), num("3", 4), paren(false, 5),
                    op(MathOp.ADD, 6),
                    paren(true, 7), num("2", 8), op(MathOp.DIV, 9), num("3", 10), paren(false, 11)
                )
            ).canonical
        )
        // Scientific scale repeating cancel-out: (1E20 ÷ 3) × 3 == 1E+20
        assertEquals(
            "1E+20",
            evalSuccess(listOf(num("1E20", 1), op(MathOp.DIV, 2), num("3", 3), op(MathOp.MUL, 4), num("3", 5))).canonical
        )
        // (1 ÷ 6) × 6 == 1, (1 ÷ 13) × 13 == 1, (1 ÷ 17) × 17 == 1
        assertEquals(
            "1",
            evalSuccess(listOf(num("1", 1), op(MathOp.DIV, 2), num("6", 3), op(MathOp.MUL, 4), num("6", 5))).canonical
        )
        assertEquals(
            "1",
            evalSuccess(listOf(num("1", 1), op(MathOp.DIV, 2), num("13", 3), op(MathOp.MUL, 4), num("13", 5))).canonical
        )
        assertEquals(
            "1",
            evalSuccess(listOf(num("1", 1), op(MathOp.DIV, 2), num("17", 3), op(MathOp.MUL, 4), num("17", 5))).canonical
        )
        // Tiny scale repeating cancel-out: (1E-20 ÷ 3) × 3 == 1E-20
        assertEquals(
            "1E-20",
            evalSuccess(listOf(num("1E-20", 1), op(MathOp.DIV, 2), num("3", 3), op(MathOp.MUL, 4), num("3", 5))).canonical
        )
    }

    @Test
    fun tinyAndHugeScientificNumbersPreservePrecisionWithoutUnderflowOrOom() {
        // Tiny values MUST NOT collapse to "0"
        assertEquals(
            "1E-13",
            evalSuccess(listOf(num("1", 1), op(MathOp.DIV, 2), num("10000000000000", 3))).canonical
        )
        assertEquals(
            "1E-18",
            evalSuccess(listOf(num("0.000000001", 1), op(MathOp.MUL, 2), num("0.000000001", 3))).canonical
        )
        assertEquals("1.23456789E-10", NumberFormatter.toCanonical(BigDecimal("1.23456789E-10")))

        // Huge values MUST NOT freeze or OOM
        assertEquals(
            "1E+1000",
            evalSuccess(listOf(num("1E500", 1), op(MathOp.MUL, 2), num("1E500", 3))).canonical
        )

        // Boundary transitions around 1E-8 and 1E15
        assertEquals("0.00000001", NumberFormatter.toCanonical(BigDecimal("1E-8")))
        assertEquals("9E-9", NumberFormatter.toCanonical(BigDecimal("9E-9")))
        assertEquals("0.00000001", NumberFormatter.toCanonical(BigDecimal("9.99999999999E-9")))
        assertEquals("999999999999999", NumberFormatter.toCanonical(BigDecimal("999999999999999")))
        assertEquals("1E+15", NumberFormatter.toCanonical(BigDecimal("1000000000000000")))
        assertEquals("1E+15", NumberFormatter.toCanonical(BigDecimal("999999999999999.9999999999999")))

        // Extreme exponent overflow returns clean Turkish error
        val overflow = MathEngine.evaluate(
            listOf(num("1E6000", 1), op(MathOp.MUL, 2), num("1E6000", 3)),
            allowIncompletePreview = false
        )
        assertTrue(overflow is EvalResult.Error)
        assertEquals("Sayı sınırı aşıldı", (overflow as EvalResult.Error).message)

        val underflow = MathEngine.evaluate(
            listOf(num("1E-6000", 1), op(MathOp.MUL, 2), num("1E-6000", 3)),
            allowIncompletePreview = false
        )
        assertTrue(underflow is EvalResult.Error)
        assertEquals("Sayı sınırı aşıldı", (underflow as EvalResult.Error).message)
    }

    @Test
    fun respectsOperatorPrecedenceAssociativityParenthesesAndUnarySigns() {
        // 2 + 3 × 4 = 14
        assertEquals(
            "14",
            evalSuccess(listOf(num("2", 1), op(MathOp.ADD, 2), num("3", 3), op(MathOp.MUL, 4), num("4", 5))).canonical
        )
        // Left-associativity of - and ÷
        assertEquals(
            "5",
            evalSuccess(listOf(num("10", 1), op(MathOp.SUB, 2), num("3", 3), op(MathOp.SUB, 4), num("2", 5))).canonical
        )
        assertEquals(
            "5",
            evalSuccess(listOf(num("100", 1), op(MathOp.DIV, 2), num("10", 3), op(MathOp.DIV, 4), num("2", 5))).canonical
        )
        assertEquals(
            "20",
            evalSuccess(listOf(num("100", 1), op(MathOp.DIV, 2), num("10", 3), op(MathOp.MUL, 4), num("2", 5))).canonical
        )
        assertEquals(
            "18",
            evalSuccess(listOf(num("20", 1), op(MathOp.SUB, 2), num("5", 3), op(MathOp.ADD, 4), num("3", 5))).canonical
        )

        // (2 + 3) × 4 = 20
        assertEquals(
            "20",
            evalSuccess(
                listOf(
                    paren(true, 1), num("2", 2), op(MathOp.ADD, 3), num("3", 4), paren(false, 5),
                    op(MathOp.MUL, 6), num("4", 7)
                )
            ).canonical
        )

        // Implicit multiplication: 2(3 + 4) = 14, (2 + 3)(4 + 5) = 45, (2 + 3)4 = 20, 50% 200 = 100
        assertEquals(
            "14",
            evalSuccess(listOf(num("2", 1), paren(true, 2), num("3", 3), op(MathOp.ADD, 4), num("4", 5), paren(false, 6))).canonical
        )
        assertEquals(
            "45",
            evalSuccess(
                listOf(
                    paren(true, 1), num("2", 2), op(MathOp.ADD, 3), num("3", 4), paren(false, 5),
                    paren(true, 6), num("4", 7), op(MathOp.ADD, 8), num("5", 9), paren(false, 10)
                )
            ).canonical
        )
        assertEquals(
            "20",
            evalSuccess(
                listOf(paren(true, 1), num("2", 2), op(MathOp.ADD, 3), num("3", 4), paren(false, 5), num("4", 6))
            ).canonical
        )
        assertEquals(
            "100",
            evalSuccess(listOf(num("50", 1), op(MathOp.PERCENT, 2), num("200", 3))).canonical
        )

        // Unary minus before parentheses: -(3 + 4) = -7, 5 × -(3 + 4) = -35, -(-5) = 5
        assertEquals(
            "-7",
            evalSuccess(
                listOf(op(MathOp.SUB, 1), paren(true, 2), num("3", 3), op(MathOp.ADD, 4), num("4", 5), paren(false, 6))
            ).canonical
        )
        assertEquals(
            "-35",
            evalSuccess(
                listOf(
                    num("5", 1), op(MathOp.MUL, 2), op(MathOp.SUB, 3),
                    paren(true, 4), num("3", 5), op(MathOp.ADD, 6), num("4", 7), paren(false, 8)
                )
            ).canonical
        )
        assertEquals(
            "5",
            evalSuccess(listOf(op(MathOp.SUB, 1), paren(true, 2), num("-5", 3), paren(false, 4))).canonical
        )
    }

    @Test
    fun businessPercentageRulesAreAccurateAcrossAllCombinations() {
        // Basic four operations
        assertEquals("220", evalSuccess(listOf(num("200", 1), op(MathOp.ADD, 2), num("10", 3), op(MathOp.PERCENT, 4))).canonical)
        assertEquals("170", evalSuccess(listOf(num("200", 1), op(MathOp.SUB, 2), num("15", 3), op(MathOp.PERCENT, 4))).canonical)
        assertEquals("20", evalSuccess(listOf(num("200", 1), op(MathOp.MUL, 2), num("10", 3), op(MathOp.PERCENT, 4))).canonical)
        assertEquals("400", evalSuccess(listOf(num("200", 1), op(MathOp.DIV, 2), num("50", 3), op(MathOp.PERCENT, 4))).canonical)
        assertEquals("0.5", evalSuccess(listOf(num("50", 1), op(MathOp.PERCENT, 2))).canonical)

        // Compound sequential discount + KDV/VAT: 1000 - 20% + 18% = 800 + 18% = 944
        assertEquals(
            "944",
            evalSuccess(
                listOf(
                    num("1000", 1), op(MathOp.SUB, 2), num("20", 3), op(MathOp.PERCENT, 4),
                    op(MathOp.ADD, 5), num("18", 6), op(MathOp.PERCENT, 7)
                )
            ).canonical
        )
        // +20% then -20% == 96 (not 100)
        assertEquals(
            "96",
            evalSuccess(
                listOf(
                    num("100", 1), op(MathOp.ADD, 2), num("20", 3), op(MathOp.PERCENT, 4),
                    op(MathOp.SUB, 5), num("20", 6), op(MathOp.PERCENT, 7)
                )
            ).canonical
        )
        // Multiplicative precedence over relative percent: 100 + 2 × 50% = 101, 100 + 50% × 2 = 101
        assertEquals(
            "101",
            evalSuccess(
                listOf(num("100", 1), op(MathOp.ADD, 2), num("2", 3), op(MathOp.MUL, 4), num("50", 5), op(MathOp.PERCENT, 6))
            ).canonical
        )
        assertEquals(
            "101",
            evalSuccess(
                listOf(num("100", 1), op(MathOp.ADD, 2), num("50", 3), op(MathOp.PERCENT, 4), op(MathOp.MUL, 5), num("2", 6))
            ).canonical
        )
        // Parenthesized expression with trailing percent: 100 + (5 + 5)% = 110
        assertEquals(
            "110",
            evalSuccess(
                listOf(
                    num("100", 1), op(MathOp.ADD, 2), paren(true, 3), num("5", 4),
                    op(MathOp.ADD, 5), num("5", 6), paren(false, 7), op(MathOp.PERCENT, 8)
                )
            ).canonical
        )
        // Negative & zero percents
        assertEquals("90", evalSuccess(listOf(num("100", 1), op(MathOp.ADD, 2), num("-10", 3), op(MathOp.PERCENT, 4))).canonical)
        assertEquals("-110", evalSuccess(listOf(num("-100", 1), op(MathOp.ADD, 2), num("10", 3), op(MathOp.PERCENT, 4))).canonical)
        assertEquals("0", evalSuccess(listOf(num("0", 1), op(MathOp.ADD, 2), num("50", 3), op(MathOp.PERCENT, 4))).canonical)
        assertEquals("1180", evalSuccess(
            listOf(num("1000", 1), op(MathOp.MUL, 2), paren(true, 3), num("1", 4), op(MathOp.ADD, 5), num("18", 6), op(MathOp.PERCENT, 7), paren(false, 8))
        ).canonical)
    }

    @Test
    fun divisionByZeroSyntaxErrorsAndDepthGuardsFailSafely() {
        val divZero = MathEngine.evaluate(listOf(num("42", 1), op(MathOp.DIV, 2), num("0", 3)), false)
        assertEquals(EvalResult.Error("Sıfıra bölünemez"), divZero)

        val divZeroExpr = MathEngine.evaluate(
            listOf(num("10", 1), op(MathOp.DIV, 2), paren(true, 3), num("5", 4), op(MathOp.SUB, 5), num("5", 6), paren(false, 7)),
            false
        )
        assertEquals(EvalResult.Error("Sıfıra bölünemez"), divZeroExpr)

        val divZeroPct = MathEngine.evaluate(
            listOf(num("100", 1), op(MathOp.DIV, 2), num("0", 3), op(MathOp.PERCENT, 4)),
            false
        )
        assertEquals(EvalResult.Error("Sıfıra bölünemez"), divZeroPct)

        // Strict mode must reject mid-expression unparseable tokens instead of silently dropping them
        val midBad = MathEngine.evaluate(
            listOf(num("5", 1), op(MathOp.ADD, 2), num(".", 3), op(MathOp.ADD, 4), num("3", 5)),
            false
        )
        assertTrue(midBad is EvalResult.Error)

        // Trailing incomplete "-" after ÷ must NOT flash divide-by-zero in live preview
        val previewDivNeg = MathEngine.evaluate(
            listOf(num("5", 1), op(MathOp.DIV, 2), num("-", 3)),
            allowIncompletePreview = true
        )
        assertTrue(previewDivNeg is EvalResult.Success)
        assertEquals("5", (previewDivNeg as EvalResult.Success).canonical)

        // Unmatched closing parenthesis must error
        val extraClose = MathEngine.evaluate(
            listOf(num("2", 1), op(MathOp.ADD, 2), num("3", 3), paren(false, 4)),
            false
        )
        assertTrue(extraClose is EvalResult.Error)

        // Empty parentheses must error
        val emptyParens = MathEngine.evaluate(listOf(paren(true, 1), paren(false, 2)), false)
        assertTrue(emptyParens is EvalResult.Error)

        // Extreme parenthesis nesting (>64) must not throw StackOverflowError
        val deepTokens = buildList {
            var id = 1L
            repeat(100) { add(paren(true, id++)) }
            add(num("1", id++))
            repeat(100) { add(paren(false, id++)) }
        }
        val deepRes = MathEngine.evaluate(deepTokens, false)
        assertTrue(deepRes is EvalResult.Error)
    }

    @Test
    fun commaAndDotNormalizationRejectsMalformedInputsAndNeverConfusesSeparators() {
        // Valid locale formats
        assertEquals("1250.75", NumberFormatter.sanitizeToCanonical("1.250,75"))
        assertEquals("1250.75", NumberFormatter.sanitizeToCanonical("1,250.75"))
        assertEquals("1250.5", NumberFormatter.sanitizeToCanonical("1250,5"))
        assertEquals("1250.5", NumberFormatter.sanitizeToCanonical("1250.5"))
        assertEquals("1250000", NumberFormatter.sanitizeToCanonical("1.250.000"))
        assertEquals("1250000", NumberFormatter.sanitizeToCanonical("1,250,000"))
        assertEquals("-42.5", NumberFormatter.sanitizeToCanonical("−42,5"))
        assertEquals("0.5", NumberFormatter.sanitizeToCanonical(",5"))
        assertEquals("0.5", NumberFormatter.sanitizeToCanonical(".5"))

        // High-precision decimal preservation (16 decimals NOT truncated to 12)
        assertEquals("0.1234567890123456", NumberFormatter.sanitizeToCanonical("0.1234567890123456"))

        // Narrow no-break space display string back to canonical
        val display = NumberFormatter.formatCanonicalForDisplay("12500.75")
        assertEquals("12\u202F500.75", display)
        assertEquals("12500.75", NumberFormatter.sanitizeToCanonical(display))

        // Malformed separator typos MUST be rejected (not silently turned into wrong integers!)
        assertNull(NumberFormatter.parseUserDecimal("12.5.3"))
        assertNull(NumberFormatter.parseUserDecimal("1.2,34"))
        assertNull(NumberFormatter.parseUserDecimal("1,2.34"))
        assertNull(NumberFormatter.parseUserDecimal("1.2.3.4"))
        assertNull(NumberFormatter.parseUserDecimal("1E+50000"))
        assertNull(NumberFormatter.parseUserDecimal("1E-50000"))
        assertNull(NumberFormatter.parseUserDecimal("-"))
        assertNull(NumberFormatter.parseUserDecimal("."))
        assertNull(NumberFormatter.parseUserDecimal(","))
        assertNull(NumberFormatter.parseUserDecimal("abc"))

        // Round-trip property across 500 random numbers including scientific magnitudes
        val rng = Random(20261127)
        repeat(500) {
            val exp = rng.nextInt(-25, 26)
            val mantissa = rng.nextLong(1, 9_999_999_999L)
            val sign = if (rng.nextBoolean()) 1 else -1
            val bd = BigDecimal.valueOf(mantissa * sign).scaleByPowerOfTen(exp - 9)
            val canonical = NumberFormatter.toCanonical(bd)
            val displayed = NumberFormatter.formatCanonicalForDisplay(canonical)
            val roundTripped = NumberFormatter.sanitizeToCanonical(displayed)
            assertEquals("Round-trip failed for $bd -> $canonical -> $displayed", canonical, roundTripped)
        }
    }

    @Test
    fun proportionDirectAndInverseCalculationsAreExactIncludingEdgeCases() {
        val direct = DeskMathCalculators.solveProportion(ProportionMode.DIRECT, "100", "250", "40")
        assertTrue(direct.isValid)
        assertEquals("100", direct.canonicalX)

        val inverse = DeskMathCalculators.solveProportion(ProportionMode.INVERSE, "4", "6", "8")
        assertTrue(inverse.isValid)
        assertEquals("3", inverse.canonicalX)

        // Handles Turkish comma decimal safely
        val commaProp = DeskMathCalculators.solveProportion(ProportionMode.DIRECT, "2,5", "10", "5")
        assertTrue(commaProp.isValid)
        assertEquals("20", commaProp.canonicalX)

        // Tiny result must NOT collapse to 0
        val tiny = DeskMathCalculators.solveProportion(ProportionMode.DIRECT, "1000000000", "1", "1")
        assertTrue(tiny.isValid)
        assertEquals("1E-9", tiny.canonicalX)

        // Negative proportion
        val neg = DeskMathCalculators.solveProportion(ProportionMode.DIRECT, "-10", "-20", "5")
        assertTrue(neg.isValid)
        assertEquals("10", neg.canonicalX)

        // Zero divisor errors
        val directZero = DeskMathCalculators.solveProportion(ProportionMode.DIRECT, "0", "10", "5")
        assertFalse(directZero.isValid)
        assertEquals("A değeri 0 olamaz", directZero.errorMessage)

        val inverseZero = DeskMathCalculators.solveProportion(ProportionMode.INVERSE, "10", "5", "0")
        assertFalse(inverseZero.isValid)
        assertEquals("C değeri 0 olamaz", inverseZero.errorMessage)

        // Overflow safety
        val overflow = DeskMathCalculators.solveProportion(ProportionMode.DIRECT, "1E-6000", "1E6000", "1E6000")
        assertFalse(overflow.isValid)
        assertEquals("Sayı sınırı aşıldı", overflow.errorMessage)

        // Reverse proportion (solving C from A, B, and desired result X)
        val reverseDirect = DeskMathCalculators.solveProportionForC(ProportionMode.DIRECT, "100", "250", "500")
        assertTrue(reverseDirect.isValid)
        assertEquals("200", reverseDirect.canonicalX)

        val reverseInverse = DeskMathCalculators.solveProportionForC(ProportionMode.INVERSE, "4", "6", "12")
        assertTrue(reverseInverse.isValid)
        assertEquals("2", reverseInverse.canonicalX)

        val reverseComma = DeskMathCalculators.solveProportionForC(ProportionMode.DIRECT, "2,5", "10", "20")
        assertTrue(reverseComma.isValid)
        assertEquals("5", reverseComma.canonicalX)

        val reverseDirectZero = DeskMathCalculators.solveProportionForC(ProportionMode.DIRECT, "10", "0", "5")
        assertFalse(reverseDirectZero.isValid)
        assertEquals("B değeri 0 olamaz", reverseDirectZero.errorMessage)

        val reverseInverseZero = DeskMathCalculators.solveProportionForC(ProportionMode.INVERSE, "10", "5", "0")
        assertFalse(reverseInverseZero.isValid)
        assertEquals("Sonuç 0 olamaz", reverseInverseZero.errorMessage)
    }

    @Test
    fun downloadSpeedAndEtaCalculationsAreExactAcrossBoundariesAndExtremes() {
        // 800 MB at 80 Mbps (= 10 MB/s) -> 80 seconds = 1 dk 20 sn
        val res = DeskMathCalculators.calculateDownload(
            rawTotalSize = "800",
            sizeUnit = FileSizeUnit.MB,
            rawDownloaded = "",
            rawSpeed = "80",
            speedUnit = SpeedUnit.MBPS_BIT
        )
        assertTrue(res.isValid)
        assertEquals(0, res.totalSeconds.compareTo(BigDecimal("80")))
        assertEquals("1 dk 20 sn", res.formattedDuration)
        assertEquals("10 MB/s", res.speedMBpsFormatted)
        assertEquals("80 Mbps", res.speedMbpsFormatted)
        assertEquals("1.33", res.transferCanonicalValue)
        assertEquals("İndirme (dk)", res.transferUnitLabel)
        assertEquals("10", res.canonicalSpeedMBps)

        // Default 10 GB @ 100 Mbps (= 12.5 MB/s) -> 819.2 s = 13 dk 39 sn -> 13.65 dk
        val defaultTenGb = DeskMathCalculators.calculateDownload(
            rawTotalSize = "10",
            sizeUnit = FileSizeUnit.GB,
            rawDownloaded = "",
            rawSpeed = "100",
            speedUnit = SpeedUnit.MBPS_BIT
        )
        assertTrue(defaultTenGb.isValid)
        assertEquals("13 dk 39 sn", defaultTenGb.formattedDuration)
        assertEquals("13.65", defaultTenGb.transferCanonicalValue)
        assertEquals("İndirme (dk)", defaultTenGb.transferUnitLabel)
        assertEquals("12.5", defaultTenGb.canonicalSpeedMBps)

        // 10 GB total, 2 GB already downloaded -> 8 GB = 8192 MB @ 8 MB/s -> 1024s = 17 dk 4 sn
        val partial = DeskMathCalculators.calculateDownload(
            rawTotalSize = "10",
            sizeUnit = FileSizeUnit.GB,
            rawDownloaded = "2",
            rawSpeed = "8",
            speedUnit = SpeedUnit.MBPS_BYTE
        )
        assertTrue(partial.isValid)
        assertEquals(0, partial.totalSeconds.compareTo(BigDecimal("1024")))
        assertEquals("17 dk 4 sn", partial.formattedDuration)
        assertEquals("8 GB", partial.remainingSizeFormatted)

        // 59.96 seconds boundary MUST format as "1 dk" (NEVER "60 sn"!)
        assertEquals("1 dk", DeskMathCalculators.formatDurationTurkish(BigDecimal("59.96")))
        assertEquals("59.9 sn", DeskMathCalculators.formatDurationTurkish(BigDecimal("59.9")))

        // Slow connection 1 KB/s MUST NOT display "0 MB/s"
        val slow = DeskMathCalculators.calculateDownload(
            rawTotalSize = "1.001",
            sizeUnit = FileSizeUnit.GB,
            rawDownloaded = "1",
            rawSpeed = "1",
            speedUnit = SpeedUnit.KBPS_BYTE
        )
        assertTrue(slow.isValid)
        assertNotEquals("0 MB/s", slow.speedMBpsFormatted)
        assertEquals("0.001 GB", slow.remainingSizeFormatted)

        // Astronomical duration MUST NOT overflow Long or wrap negative!
        val huge = DeskMathCalculators.calculateDownload(
            rawTotalSize = "1000000000000",
            sizeUnit = FileSizeUnit.TB,
            rawDownloaded = "",
            rawSpeed = "0.001",
            speedUnit = SpeedUnit.KBPS_BYTE
        )
        assertTrue(huge.isValid)
        assertEquals("> 1\u202F000 yıl", huge.formattedDuration)
        assertEquals("> 1 yıl", huge.etaClockFormatted)

        // Completed when downloaded >= total
        val done = DeskMathCalculators.calculateDownload("5", FileSizeUnit.GB, "6", "100", SpeedUnit.MBPS_BIT)
        assertTrue(done.isValid)
        assertEquals("Tamamlandı", done.formattedDuration)
        assertEquals("0 GB", done.remainingSizeFormatted)
    }

    @Test
    fun backupJsonCodecRoundTripsAnnotatedTokensAndHistoryEntries() {
        val tokens = listOf(
            num("12500.5", 1, label = "Kira · Şişli", detail = "Kasım ayı kira ödemesi \"peşin\""),
            op(MathOp.ADD, 2),
            num("845.25", 3, label = "Elektrik", detail = "Fatura no: 4412")
        )
        val encodedTokens = BackupJsonCodec.encodeTokens(tokens)
        val decodedTokens = BackupJsonCodec.decodeTokens(encodedTokens)
        assertEquals(3, decodedTokens.size)
        val first = decodedTokens[0] as ExprToken.NumberToken
        assertEquals("12500.5", first.rawValue)
        assertEquals("Kira · Şişli", first.label)
        assertEquals("Kasım ayı kira ödemesi \"peşin\"", first.detailNote)

        val entry = HistoryEntity(
            id = 7,
            uuid = "uuid-test-1",
            category = HistoryCategory.CALC,
            title = "Kira · Elektrik",
            tokensJson = encodedTokens,
            expressionPreview = "Kira(12 500.5) + Elektrik(845.25)",
            canonicalResult = "13345.75",
            displayResult = "13\u202F345.75",
            createdAtMillis = 1700000000000L
        )
        val backupJson = BackupJsonCodec.encodeBackup(listOf(entry))
        val restored = BackupJsonCodec.decodeBackup(backupJson)
        assertEquals(1, restored.size)
        assertEquals("uuid-test-1", restored[0].uuid)
        assertEquals("13345.75", restored[0].canonicalResult)
        assertEquals("Kira · Elektrik", restored[0].title)
    }

    /**
     * Property-based oracle test: generates 500 random multi-level arithmetic expression trees,
     * computes the ground-truth result independently with BigDecimal(MathContext(40)), and verifies
     * that MathEngine produces the EXACT same canonical output on every single tree.
     */
    @Test
    fun randomized500ExpressionTreesMatchIndependentBigDecimalOracle() {
        val rng = Random(424242)
        val oracleMc = MathContext(40, RoundingMode.HALF_UP)
        var nextId = 1L

        fun genExpr(depth: Int): Pair<List<ExprToken>, BigDecimal> {
            if (depth <= 0) {
                val integer = rng.nextInt(-5000, 5001)
                val frac = if (rng.nextBoolean()) ".${rng.nextInt(1, 999)}" else ""
                val raw = "$integer$frac"
                val bd = BigDecimal(raw)
                return listOf(ExprToken.NumberToken(nextId++, raw)) to bd
            }

            // Build additive chain of 1..3 terms
            val termCount = rng.nextInt(1, 4)
            val allTokens = mutableListOf<ExprToken>()
            var acc = BigDecimal.ZERO

            for (t in 0 until termCount) {
                val (termTokens, termVal) = genTerm(depth - 1, rng, oracleMc) { nextId++ }
                if (t == 0) {
                    allTokens.addAll(termTokens)
                    acc = termVal
                } else {
                    val isAdd = rng.nextBoolean()
                    allTokens.add(ExprToken.OperatorToken(nextId++, if (isAdd) MathOp.ADD else MathOp.SUB))
                    allTokens.addAll(termTokens)
                    acc = if (isAdd) acc.add(termVal, oracleMc) else acc.subtract(termVal, oracleMc)
                }
            }
            return allTokens to acc
        }

        repeat(500) { idx ->
            val (tokens, expectedBd) = genExpr(depth = 3)
            val result = MathEngine.evaluate(tokens, allowIncompletePreview = false)
            assertTrue("Tree #$idx failed with $result", result is EvalResult.Success)
            val actualCanonical = (result as EvalResult.Success).canonical
            val expectedCanonical = NumberFormatter.toCanonical(expectedBd)
            assertEquals(
                "Mismatch on random tree #$idx: ${MathEngine.buildExpressionPreview(tokens)}",
                expectedCanonical,
                actualCanonical
            )
        }
    }

    private fun genTerm(
        depth: Int,
        rng: Random,
        mc: MathContext,
        nextId: () -> Long
    ): Pair<List<ExprToken>, BigDecimal> {
        val factorCount = rng.nextInt(1, 4)
        val tokens = mutableListOf<ExprToken>()
        var acc = BigDecimal.ONE

        for (f in 0 until factorCount) {
            val (fTokens, fVal) = genFactor(depth, rng, mc, nextId)
            if (f == 0) {
                tokens.addAll(fTokens)
                acc = fVal
            } else {
                val isDiv = rng.nextBoolean() && fVal.compareTo(BigDecimal.ZERO) != 0
                tokens.add(ExprToken.OperatorToken(nextId(), if (isDiv) MathOp.DIV else MathOp.MUL))
                tokens.addAll(fTokens)
                acc = if (isDiv) acc.divide(fVal, mc) else acc.multiply(fVal, mc)
            }
        }
        return tokens to acc
    }

    private fun genFactor(
        depth: Int,
        rng: Random,
        mc: MathContext,
        nextId: () -> Long
    ): Pair<List<ExprToken>, BigDecimal> {
        if (depth > 0 && rng.nextInt(4) == 0) {
            // Generate parenthesized sub-expression (a + b) or -(a + b)
            val negate = rng.nextBoolean()
            val aInt = rng.nextInt(-200, 201)
            val bInt = rng.nextInt(-200, 201)
            val isAdd = rng.nextBoolean()
            val aBd = BigDecimal(aInt)
            val bBd = BigDecimal(bInt)
            val inner = if (isAdd) aBd.add(bBd, mc) else aBd.subtract(bBd, mc)
            val tokens = mutableListOf<ExprToken>()
            if (negate) tokens.add(ExprToken.OperatorToken(nextId(), MathOp.SUB))
            tokens.add(ExprToken.ParenToken(nextId(), true))
            tokens.add(ExprToken.NumberToken(nextId(), aInt.toString()))
            tokens.add(ExprToken.OperatorToken(nextId(), if (isAdd) MathOp.ADD else MathOp.SUB))
            tokens.add(ExprToken.NumberToken(nextId(), bInt.toString()))
            tokens.add(ExprToken.ParenToken(nextId(), false))
            return tokens to (if (negate) inner.negate() else inner)
        }
        val numVal = rng.nextInt(-500, 501)
        val raw = if (rng.nextInt(3) == 0) "$numVal.${rng.nextInt(1, 99)}" else numVal.toString()
        return listOf(ExprToken.NumberToken(nextId(), raw)) to BigDecimal(raw)
    }

    @Test
    fun exactRationalEngineEliminatesCatastrophicCancellationAndZeroDivisorTraps() {
        // Classic repeating-decimal cancellation to exact 0 (previously failed with -1E-40!)
        for (d in listOf("3", "6", "7", "9", "11", "13", "17", "19", "23", "97", "999999999999999")) {
            val expr = listOf(
                paren(true, 1), num("1", 2), op(MathOp.DIV, 3), num(d, 4), paren(false, 5),
                op(MathOp.MUL, 6), num(d, 7), op(MathOp.SUB, 8), num("1", 9)
            )
            assertEquals("Expected exact 0 for (1/$d)*$d - 1", "0", evalSuccess(expr).canonical)

            // Dividing by ((1/d)*d - 1) MUST trigger exact DivideByZero error, NEVER ±1E+40!
            val zeroDivTrap = listOf(
                num("1", 10), op(MathOp.DIV, 11),
                paren(true, 12),
                paren(true, 13), num("1", 14), op(MathOp.DIV, 15), num(d, 16), paren(false, 17),
                op(MathOp.MUL, 18), num(d, 19), op(MathOp.SUB, 20), num("1", 21),
                paren(false, 22)
            )
            assertEquals(
                "Expected divide-by-zero for 1/((1/$d)*$d - 1)",
                EvalResult.Error("Sıfıra bölünemez"),
                MathEngine.evaluate(zeroDivTrap, allowIncompletePreview = false)
            )
        }

        // Egyptian fraction identity: 1/3 + 1/6 + 1/2 - 1 == 0
        assertEquals(
            "0",
            evalSuccess(
                listOf(
                    paren(true, 1), num("1", 2), op(MathOp.DIV, 3), num("3", 4), paren(false, 5),
                    op(MathOp.ADD, 6),
                    paren(true, 7), num("1", 8), op(MathOp.DIV, 9), num("6", 10), paren(false, 11),
                    op(MathOp.ADD, 12),
                    paren(true, 13), num("1", 14), op(MathOp.DIV, 15), num("2", 16), paren(false, 17),
                    op(MathOp.SUB, 18), num("1", 19)
                )
            ).canonical
        )

        // Catastrophic absorption across 30 and 50 orders of magnitude:
        // (((1 ÷ 3) + 1E30) − 1E30) × 3 == 1
        assertEquals(
            "1",
            evalSuccess(
                listOf(
                    paren(true, 1),
                    paren(true, 2),
                    paren(true, 3), num("1", 4), op(MathOp.DIV, 5), num("3", 6), paren(false, 7),
                    op(MathOp.ADD, 8), num("1E30", 9),
                    paren(false, 10),
                    op(MathOp.SUB, 11), num("1E30", 12),
                    paren(false, 13),
                    op(MathOp.MUL, 14), num("3", 15)
                )
            ).canonical
        )
        // (((1 ÷ 7) + 1E50) − 1E50) × 7 == 1
        assertEquals(
            "1",
            evalSuccess(
                listOf(
                    paren(true, 1),
                    paren(true, 2),
                    paren(true, 3), num("1", 4), op(MathOp.DIV, 5), num("7", 6), paren(false, 7),
                    op(MathOp.ADD, 8), num("1E50", 9),
                    paren(false, 10),
                    op(MathOp.SUB, 11), num("1E50", 12),
                    paren(false, 13),
                    op(MathOp.MUL, 14), num("7", 15)
                )
            ).canonical
        )

        // Telescoping rational series: sum_{k=3..19} (1/k - 1/(k+1)) = 1/3 - 1/20 = 17/60 -> × 60 == 17
        val telescoping = mutableListOf<ExprToken>()
        var tid = 1L
        telescoping.add(paren(true, tid++))
        for (k in 3..19) {
            if (k > 3) telescoping.add(op(MathOp.ADD, tid++))
            telescoping.add(paren(true, tid++))
            telescoping.add(num("1", tid++))
            telescoping.add(op(MathOp.DIV, tid++))
            telescoping.add(num(k.toString(), tid++))
            telescoping.add(op(MathOp.SUB, tid++))
            telescoping.add(num("1", tid++))
            telescoping.add(op(MathOp.DIV, tid++))
            telescoping.add(num((k + 1).toString(), tid++))
            telescoping.add(paren(false, tid++))
        }
        telescoping.add(paren(false, tid++))
        telescoping.add(op(MathOp.MUL, tid++))
        telescoping.add(num("60", tid++))
        assertEquals("17", evalSuccess(telescoping).canonical)

        // Continued fraction [3; 7, 16] = 355/113 -> × 113 == 355
        val cf = listOf(
            paren(true, 1),
            num("3", 2), op(MathOp.ADD, 3),
            num("1", 4), op(MathOp.DIV, 5),
            paren(true, 6),
            num("7", 7), op(MathOp.ADD, 8),
            num("1", 9), op(MathOp.DIV, 10), num("16", 11),
            paren(false, 12),
            paren(false, 13),
            op(MathOp.MUL, 14), num("113", 15)
        )
        assertEquals("355", evalSuccess(cf).canonical)

        // Financial VAT/KDV reverse calculations
        assertEquals(
            "1000",
            evalSuccess(
                listOf(
                    num("1180", 1), op(MathOp.DIV, 2),
                    paren(true, 3), num("1", 4), op(MathOp.ADD, 5), num("18", 6), op(MathOp.PERCENT, 7), paren(false, 8)
                )
            ).canonical
        )
        assertEquals(
            "1234.56",
            evalSuccess(
                listOf(
                    paren(true, 1), num("1234.56", 2), op(MathOp.DIV, 3), num("1.18", 4), paren(false, 5),
                    op(MathOp.MUL, 6), num("1.18", 7)
                )
            ).canonical
        )
    }

    @Test
    fun extremeMagnitudeHybridFallbackAndRecursionBoundariesAreFaultless() {
        // Hybrid 60-digit BigDecimal fallback + cancellation guard for |exp| > 200:
        // (1E500 ÷ 3) × 3 − 1E500 == 0
        assertEquals(
            "0",
            evalSuccess(
                listOf(
                    num("1E500", 1), op(MathOp.DIV, 2), num("3", 3),
                    op(MathOp.MUL, 4), num("3", 5),
                    op(MathOp.SUB, 6), num("1E500", 7)
                )
            ).canonical
        )
        // Dividing by ((1E500 ÷ 3) × 3 − 1E500) catches divide-by-zero cleanly
        assertEquals(
            EvalResult.Error("Sıfıra bölünemez"),
            MathEngine.evaluate(
                listOf(
                    num("1", 1), op(MathOp.DIV, 2),
                    paren(true, 3),
                    num("1E500", 4), op(MathOp.DIV, 5), num("3", 6),
                    op(MathOp.MUL, 7), num("3", 8),
                    op(MathOp.SUB, 9), num("1E500", 10),
                    paren(false, 11)
                ),
                allowIncompletePreview = false
            )
        )
        // Genuine 50-order difference in BigDecimal fallback MUST NOT be snapped to zero
        assertEquals(
            "1E+450",
            evalSuccess(
                listOf(
                    num("1E500", 1), op(MathOp.ADD, 2), num("1E450", 3),
                    op(MathOp.SUB, 4), num("1E500", 5)
                )
            ).canonical
        )

        // Exact exponent bounds (|exp| == 9999 valid, 10000 overflows)
        assertEquals("1E+9999", evalSuccess(listOf(num("1E9999", 1))).canonical)
        assertEquals(
            EvalResult.Error("Sayı sınırı aşıldı"),
            MathEngine.evaluate(listOf(num("1E9999", 1), op(MathOp.MUL, 2), num("10", 3)), false)
        )
        assertEquals("1E-9999", evalSuccess(listOf(num("1E-9999", 1))).canonical)
        assertEquals(
            EvalResult.Error("Sayı sınırı aşıldı"),
            MathEngine.evaluate(listOf(num("1E-9999", 1), op(MathOp.DIV, 2), num("10", 3)), false)
        )

        // Zero traps
        assertEquals(
            EvalResult.Error("Sıfıra bölünemez"),
            MathEngine.evaluate(listOf(num("0", 1), op(MathOp.DIV, 2), num("0", 3)), false)
        )
        assertEquals("0", evalSuccess(listOf(num("0", 1), op(MathOp.MUL, 2), num("1E5000", 3))).canonical)
        assertEquals("0", evalSuccess(listOf(num("-0", 1), op(MathOp.ADD, 2), num("0", 3))).canonical)

        // Exact max paren nesting depth = 64 succeeds; 65 safely errors
        fun nestedParens(depth: Int): List<ExprToken> = buildList {
            var id = 1L
            repeat(depth) { add(paren(true, id++)) }
            add(num("42", id++))
            repeat(depth) { add(paren(false, id++)) }
        }
        assertEquals("42", evalSuccess(nestedParens(64)).canonical)
        assertTrue(MathEngine.evaluate(nestedParens(65), false) is EvalResult.Error)

        // Deep unary minus chains (40 even -> +5, 41 odd -> -5, 120 -> safe error without StackOverflowError)
        fun unaryChain(count: Int): List<ExprToken> = buildList {
            var id = 1L
            repeat(count) { add(op(MathOp.SUB, id++)) }
            add(num("5", id++))
        }
        assertEquals("5", evalSuccess(unaryChain(40)).canonical)
        assertEquals("-5", evalSuccess(unaryChain(41)).canonical)
        assertTrue(MathEngine.evaluate(unaryChain(120), false) is EvalResult.Error)

        // Complex implicit multiplication & double-percent chains
        // 2(3(4+5)) == 54
        assertEquals(
            "54",
            evalSuccess(
                listOf(
                    num("2", 1), paren(true, 2), num("3", 3), paren(true, 4),
                    num("4", 5), op(MathOp.ADD, 6), num("5", 7),
                    paren(false, 8), paren(false, 9)
                )
            ).canonical
        )
        // (1+2)(3+4)(5+6) == 231
        assertEquals(
            "231",
            evalSuccess(
                listOf(
                    paren(true, 1), num("1", 2), op(MathOp.ADD, 3), num("2", 4), paren(false, 5),
                    paren(true, 6), num("3", 7), op(MathOp.ADD, 8), num("4", 9), paren(false, 10),
                    paren(true, 11), num("5", 12), op(MathOp.ADD, 13), num("6", 14), paren(false, 15)
                )
            ).canonical
        )
        // 50%(200+100) == 150
        assertEquals(
            "150",
            evalSuccess(
                listOf(
                    num("50", 1), op(MathOp.PERCENT, 2),
                    paren(true, 3), num("200", 4), op(MathOp.ADD, 5), num("100", 6), paren(false, 7)
                )
            ).canonical
        )
        // -(2(3-5)) == 4
        assertEquals(
            "4",
            evalSuccess(
                listOf(
                    op(MathOp.SUB, 1), paren(true, 2), num("2", 3),
                    paren(true, 4), num("3", 5), op(MathOp.SUB, 6), num("5", 7),
                    paren(false, 8), paren(false, 9)
                )
            ).canonical
        )
        // 100 + 50%% == 100.5
        assertEquals(
            "100.5",
            evalSuccess(
                listOf(num("100", 1), op(MathOp.ADD, 2), num("50", 3), op(MathOp.PERCENT, 4), op(MathOp.PERCENT, 5))
            ).canonical
        )

        // Harmonic sum over first 300 primes exceeds 2048-bit rational cap -> must seamlessly fall back to 60-digit BigDecimal
        val primes = mutableListOf<Int>()
        var cand = 2
        while (primes.size < 300) {
            if ((2..kotlin.math.sqrt(cand.toDouble()).toInt()).none { cand % it == 0 }) {
                primes.add(cand)
            }
            cand++
        }
        val primeHarmonicTokens = mutableListOf<ExprToken>()
        var pid = 1L
        primes.forEachIndexed { idx, p ->
            if (idx > 0) primeHarmonicTokens.add(op(MathOp.ADD, pid++))
            primeHarmonicTokens.add(num("1", pid++))
            primeHarmonicTokens.add(op(MathOp.DIV, pid++))
            primeHarmonicTokens.add(num(p.toString(), pid++))
        }
        val harmonicRes = evalSuccess(primeHarmonicTokens)
        val refMc = MathContext(60, RoundingMode.HALF_UP)
        val expectedPrimeSum = primes.fold(BigDecimal.ZERO) { acc, p ->
            acc.add(BigDecimal.ONE.divide(BigDecimal.valueOf(p.toLong()), refMc), refMc)
        }
        assertEquals(
            "300-prime harmonic sum must match 60-digit reference after rational-to-decimal fallback",
            NumberFormatter.toCanonical(expectedPrimeSum),
            harmonicRes.canonical
        )
    }

    @Test
    fun deskMathCalculatorsExtremeAndBoundaryStressTests() {
        // Exact 24h (86400s) MUST include date format (contains space, not plain HH:mm)
        val exact24h = DeskMathCalculators.calculateDownload(
            rawTotalSize = "86400",
            sizeUnit = FileSizeUnit.MB,
            rawDownloaded = "",
            rawSpeed = "1",
            speedUnit = SpeedUnit.MBPS_BYTE,
            nowMillis = 1700000000000L
        )
        assertTrue(exact24h.isValid)
        assertTrue("24h ETA should include date: ${exact24h.etaClockFormatted}", exact24h.etaClockFormatted.contains(' '))

        val under24h = DeskMathCalculators.calculateDownload(
            rawTotalSize = "86399",
            sizeUnit = FileSizeUnit.MB,
            rawDownloaded = "",
            rawSpeed = "1",
            speedUnit = SpeedUnit.MBPS_BYTE,
            nowMillis = 1700000000000L
        )
        assertTrue(under24h.isValid)
        assertFalse("23h59m59s ETA should be HH:mm: ${under24h.etaClockFormatted}", under24h.etaClockFormatted.contains(' '))

        // Astronomical 1E9000 TB duration MUST NOT OOM or hang when formatting duration
        assertEquals("> 1\u202F000 yıl", DeskMathCalculators.formatDurationTurkish(BigDecimal("1E9000")))

        // Rational-exact proportion cancellation
        val exactProp = DeskMathCalculators.solveProportion(ProportionMode.DIRECT, "7", "3", "7")
        assertTrue(exactProp.isValid)
        assertEquals("3", exactProp.canonicalX)

        val exactRevProp = DeskMathCalculators.solveProportionForC(ProportionMode.INVERSE, "7", "3", "7")
        assertTrue(exactRevProp.isValid)
        assertEquals("3", exactRevProp.canonicalX)
    }

    /**
     * Independent exact BigInteger-fraction oracle testing 2,000 random deep arithmetic trees
     * (including repeating fractions, nested parentheses, unary signs, negative numbers, and percentages).
     */
    @Test
    fun randomized2000ExpressionTreesMatchIndependentExactRationalOracle() {
        data class ExactFrac(val n: java.math.BigInteger, val d: java.math.BigInteger) {
            fun norm(): ExactFrac {
                if (n.signum() == 0) return ExactFrac(java.math.BigInteger.ZERO, java.math.BigInteger.ONE)
                val sn = if (d.signum() < 0) n.negate() else n
                val sd = if (d.signum() < 0) d.negate() else d
                val g = sn.abs().gcd(sd)
                return ExactFrac(sn.divide(g), sd.divide(g))
            }
            operator fun plus(o: ExactFrac) = ExactFrac(n * o.d + o.n * d, d * o.d).norm()
            operator fun minus(o: ExactFrac) = ExactFrac(n * o.d - o.n * d, d * o.d).norm()
            operator fun times(o: ExactFrac) = ExactFrac(n * o.n, d * o.d).norm()
            operator fun div(o: ExactFrac) = ExactFrac(n * o.d, d * o.n).norm()
            operator fun unaryMinus() = ExactFrac(n.negate(), d)
            fun toCanonical(): String {
                if (n.signum() == 0) return "0"
                val bd = BigDecimal(n).divide(BigDecimal(d), MathContext(60, RoundingMode.HALF_UP))
                return NumberFormatter.toCanonical(bd)
            }
        }

        fun fracOfDecimal(raw: String): ExactFrac {
            val bd = BigDecimal(raw)
            val s = bd.scale()
            return if (s >= 0) {
                ExactFrac(bd.unscaledValue(), java.math.BigInteger.TEN.pow(s)).norm()
            } else {
                ExactFrac(bd.unscaledValue() * java.math.BigInteger.TEN.pow(-s), java.math.BigInteger.ONE).norm()
            }
        }

        val rng = Random(20261129)
        var nextId = 1L

        fun genExpr(depth: Int): Pair<List<ExprToken>, ExactFrac> {
            fun genFactor(d: Int): Pair<List<ExprToken>, ExactFrac> {
                if (d > 0 && rng.nextInt(3) == 0) {
                    val neg = rng.nextBoolean()
                    val (innerTokens, innerVal) = genExpr(d - 1)
                    val out = mutableListOf<ExprToken>()
                    if (neg) out.add(ExprToken.OperatorToken(nextId++, MathOp.SUB))
                    out.add(ExprToken.ParenToken(nextId++, true))
                    out.addAll(innerTokens)
                    out.add(ExprToken.ParenToken(nextId++, false))
                    return out to (if (neg) -innerVal else innerVal)
                }
                val intPart = rng.nextInt(-300, 301)
                val raw = when (rng.nextInt(4)) {
                    0 -> "$intPart.${rng.nextInt(1, 999)}"
                    1 -> "$intPart.${rng.nextInt(1, 9)}"
                    else -> intPart.toString()
                }
                return listOf(ExprToken.NumberToken(nextId++, raw)) to fracOfDecimal(raw)
            }

            fun genTerm(d: Int): Pair<List<ExprToken>, ExactFrac> {
                val count = rng.nextInt(1, 4)
                val out = mutableListOf<ExprToken>()
                var acc = ExactFrac(java.math.BigInteger.ONE, java.math.BigInteger.ONE)
                for (i in 0 until count) {
                    val (ft, fv) = genFactor(d)
                    if (i == 0) {
                        out.addAll(ft)
                        acc = fv
                    } else {
                        val useDiv = rng.nextBoolean() && fv.n.signum() != 0
                        out.add(ExprToken.OperatorToken(nextId++, if (useDiv) MathOp.DIV else MathOp.MUL))
                        out.addAll(ft)
                        acc = if (useDiv) acc / fv else acc * fv
                    }
                }
                return out to acc
            }

            if (depth <= 0) {
                return genFactor(0)
            }
            val termCount = rng.nextInt(1, 4)
            val out = mutableListOf<ExprToken>()
            var acc = ExactFrac(java.math.BigInteger.ZERO, java.math.BigInteger.ONE)
            for (i in 0 until termCount) {
                val (tt, tv) = genTerm(depth - 1)
                if (i == 0) {
                    out.addAll(tt)
                    acc = tv
                } else {
                    val isAdd = rng.nextBoolean()
                    out.add(ExprToken.OperatorToken(nextId++, if (isAdd) MathOp.ADD else MathOp.SUB))
                    out.addAll(tt)
                    acc = if (isAdd) acc + tv else acc - tv
                }
            }
            return out to acc
        }

        repeat(2000) { idx ->
            val (tokens, expectedFrac) = genExpr(depth = 3)
            val result = MathEngine.evaluate(tokens, allowIncompletePreview = false)
            assertTrue("Exact oracle tree #$idx failed with $result", result is EvalResult.Success)
            val actual = (result as EvalResult.Success).canonical
            val expected = expectedFrac.toCanonical()
            assertEquals(
                "Exact rational mismatch on tree #$idx: ${MathEngine.buildExpressionPreview(tokens)}",
                expected,
                actual
            )
        }
    }

    @Test
    fun mathEngineAndDeskCalculatorsAreLocaleInvariantAndFormatEnglishCleanly() {
        val previousLocale = java.util.Locale.getDefault()
        try {
            val testLocales = listOf(
                java.util.Locale.forLanguageTag("tr-TR"),
                java.util.Locale.US,
                java.util.Locale.GERMANY
            )
            val exprTokens = listOf(
                num("12500.75", 1),
                op(MathOp.ADD, 2),
                num("845.5", 3),
                op(MathOp.MUL, 4),
                num("3", 5),
                op(MathOp.DIV, 6),
                num("7", 7),
                op(MathOp.MUL, 8),
                num("7", 9)
            )

            val baselineCalc = (MathEngine.evaluate(exprTokens, false) as EvalResult.Success).canonical
            val baselineProp = DeskMathCalculators.solveProportion(
                ProportionMode.DIRECT, "100", "250", "40", isTurkish = false
            ).canonicalX
            val baselineDl = DeskMathCalculators.calculateDownload(
                "10", FileSizeUnit.GB, "2.5", "100", SpeedUnit.MBPS_BIT, isTurkish = false
            ).totalSeconds

            testLocales.forEach { loc ->
                java.util.Locale.setDefault(loc)
                val evalRes = MathEngine.evaluate(exprTokens, false) as EvalResult.Success
                assertEquals("MathEngine canonical drifted in $loc", baselineCalc, evalRes.canonical)
                assertEquals("1250.75", NumberFormatter.sanitizeToCanonical("1.250,75"))
                assertEquals("1250.75", NumberFormatter.sanitizeToCanonical("1,250.75"))
                assertEquals("12\u202F500.75", NumberFormatter.formatCanonicalForDisplay("12500.75"))

                val prop = DeskMathCalculators.solveProportion(
                    ProportionMode.DIRECT, "100", "250", "40", isTurkish = false
                )
                assertTrue(prop.isValid)
                assertEquals("Proportion drifted in $loc", baselineProp, prop.canonicalX)

                val dl = DeskMathCalculators.calculateDownload(
                    "10", FileSizeUnit.GB, "2.5", "100", SpeedUnit.MBPS_BIT, isTurkish = false
                )
                assertTrue(dl.isValid)
                assertEquals("Download totalSeconds drifted in $loc", baselineDl, dl.totalSeconds)
                assertEquals("Download (min)", dl.transferUnitLabel)
            }

            // English formatting checks
            assertEquals("Done", DeskMathCalculators.formatDuration(BigDecimal.ZERO, isTurkish = false))
            assertEquals("1m 20s", DeskMathCalculators.formatDuration(BigDecimal("80"), isTurkish = false))
            assertEquals(
                "> 1\u202F000 yr",
                DeskMathCalculators.formatDuration(BigDecimal("40000000000"), isTurkish = false)
            )
            val errProp = DeskMathCalculators.solveProportion(
                ProportionMode.DIRECT, "0", "10", "5", isTurkish = false
            )
            assertFalse(errProp.isValid)
            assertEquals("A cannot be 0", errProp.errorMessage)
            assertEquals(com.example.domain.math.ProportionErrorCode.A_ZERO, errProp.errorCode)

            val errDivZero = MathEngine.evaluate(listOf(num("5", 1), op(MathOp.DIV, 2), num("0", 3)), false)
            assertTrue(errDivZero is EvalResult.Error)
            assertEquals(com.example.domain.math.MathErrorCode.DIVIDE_BY_ZERO, (errDivZero as EvalResult.Error).code)
        } finally {
            java.util.Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun algebraicLawsAndPrimeInverseIdentitiesHoldExactly() {
        // Multiplicative inverse (1 ÷ p) × p − 1 == 0 across ALL primes p in 3..997
        fun isPrime(n: Int): Boolean {
            if (n < 2) return false
            var d = 2
            while (d * d <= n) {
                if (n % d == 0) return false
                d++
            }
            return true
        }
        for (p in 3..997) {
            if (!isPrime(p)) continue
            val invTokens = listOf(
                num("1", 1), op(MathOp.DIV, 2), num(p.toString(), 3),
                op(MathOp.MUL, 4), num(p.toString(), 5),
                op(MathOp.SUB, 6), num("1", 7)
            )
            val res = MathEngine.evaluate(invTokens, false) as EvalResult.Success
            assertEquals("Prime inverse failed for p=$p", "0", res.canonical)
        }

        // Distributivity: a × (b + c) − (a × b + a × c) == 0 and fraction addition (a/b + c/d) − (ad + bc)/(bd) == 0
        val rng = Random(20261130)
        repeat(200) { idx ->
            val a = rng.nextInt(-500, 501).let { if (it == 0) 7 else it }
            val b = rng.nextInt(1, 200)
            val c = rng.nextInt(-500, 501)
            val d = rng.nextInt(1, 200)

            // Distributivity with decimals
            val aStr = "$a.${rng.nextInt(1, 99)}"
            val bStr = "$b.${rng.nextInt(1, 99)}"
            val cStr = "$c.${rng.nextInt(1, 99)}"
            val distTokens = listOf(
                num(aStr, 1), op(MathOp.MUL, 2),
                paren(true, 3), num(bStr, 4), op(MathOp.ADD, 5), num(cStr, 6), paren(false, 7),
                op(MathOp.SUB, 8),
                paren(true, 9),
                num(aStr, 10), op(MathOp.MUL, 11), num(bStr, 12),
                op(MathOp.ADD, 13),
                num(aStr, 14), op(MathOp.MUL, 15), num(cStr, 16),
                paren(false, 17)
            )
            val distRes = MathEngine.evaluate(distTokens, false) as EvalResult.Success
            assertEquals("Distributivity failed at #$idx", "0", distRes.canonical)

            // Exact rational fraction addition identity: (a/b + c/d) - ((a*d + b*c) / (b*d)) == 0
            val fracTokens = listOf(
                paren(true, 1),
                num(a.toString(), 2), op(MathOp.DIV, 3), num(b.toString(), 4),
                op(MathOp.ADD, 5),
                num(c.toString(), 6), op(MathOp.DIV, 7), num(d.toString(), 8),
                paren(false, 9),
                op(MathOp.SUB, 10),
                paren(true, 11),
                paren(true, 12),
                num(a.toString(), 13), op(MathOp.MUL, 14), num(d.toString(), 15),
                op(MathOp.ADD, 16),
                num(b.toString(), 17), op(MathOp.MUL, 18), num(c.toString(), 19),
                paren(false, 20),
                op(MathOp.DIV, 21),
                paren(true, 22),
                num(b.toString(), 23), op(MathOp.MUL, 24), num(d.toString(), 25),
                paren(false, 26),
                paren(false, 27)
            )
            val fracRes = MathEngine.evaluate(fracTokens, false) as EvalResult.Success
            assertEquals("Fraction addition identity failed at #$idx", "0", fracRes.canonical)

            // Commutativity of addition and multiplication
            val commAdd = MathEngine.evaluate(
                listOf(
                    num(aStr, 1), op(MathOp.ADD, 2), num(bStr, 3),
                    op(MathOp.SUB, 4), paren(true, 5), num(bStr, 6), op(MathOp.ADD, 7), num(aStr, 8), paren(false, 9)
                ),
                false
            ) as EvalResult.Success
            assertEquals("Add commutativity failed at #$idx", "0", commAdd.canonical)
        }
    }

    @Test
    fun randomized1500ImplicitMulAndPercentOracleMatchesExactRational() {
        data class ExactRat(val n: java.math.BigInteger, val d: java.math.BigInteger) {
            fun norm(): ExactRat {
                if (n.signum() == 0) return ExactRat(java.math.BigInteger.ZERO, java.math.BigInteger.ONE)
                val sn = if (d.signum() < 0) n.negate() else n
                val sd = if (d.signum() < 0) d.negate() else d
                val g = sn.abs().gcd(sd)
                return ExactRat(sn.divide(g), sd.divide(g))
            }
            operator fun plus(o: ExactRat) = ExactRat(n * o.d + o.n * d, d * o.d).norm()
            operator fun minus(o: ExactRat) = ExactRat(n * o.d - o.n * d, d * o.d).norm()
            operator fun times(o: ExactRat) = ExactRat(n * o.n, d * o.d).norm()
            operator fun div(o: ExactRat) = ExactRat(n * o.d, d * o.n).norm()
            operator fun unaryMinus() = ExactRat(n.negate(), d)
            fun toCanonical(): String {
                if (n.signum() == 0) return "0"
                val bd = BigDecimal(n).divide(BigDecimal(d), MathContext(64, RoundingMode.HALF_UP))
                return NumberFormatter.toCanonical(bd)
            }
        }
        fun rat(v: Int) = ExactRat(java.math.BigInteger.valueOf(v.toLong()), java.math.BigInteger.ONE)
        val hundred = rat(100)
        val one = rat(1)
        val rng = Random(20261131)
        var nextId = 1L

        repeat(1500) { idx ->
            val a = rng.nextInt(-250, 251).let { if (it == 0) 13 else it }
            val b = rng.nextInt(1, 150)
            val c = rng.nextInt(1, 90)
            val d = rng.nextInt(1, 80)
            val pct = rng.nextInt(1, 95)

            val ra = rat(a)
            val rb = rat(b)
            val rc = rat(c)
            val rd = rat(d)
            val rp = rat(pct)

            val (tokens, expectedRat) = when (idx % 5) {
                // 1) a(b + c) - d(a - c)
                0 -> listOf(
                    num(a.toString(), nextId++),
                    paren(true, nextId++), num(b.toString(), nextId++), op(MathOp.ADD, nextId++), num(c.toString(), nextId++), paren(false, nextId++),
                    op(MathOp.SUB, nextId++),
                    num(d.toString(), nextId++),
                    paren(true, nextId++), num(a.toString(), nextId++), op(MathOp.SUB, nextId++), num(c.toString(), nextId++), paren(false, nextId++)
                ) to (ra * (rb + rc) - rd * (ra - rc))

                // 2) (a + b)(c - d) ÷ b
                1 -> listOf(
                    paren(true, nextId++), num(a.toString(), nextId++), op(MathOp.ADD, nextId++), num(b.toString(), nextId++), paren(false, nextId++),
                    paren(true, nextId++), num(c.toString(), nextId++), op(MathOp.SUB, nextId++), num(d.toString(), nextId++), paren(false, nextId++),
                    op(MathOp.DIV, nextId++), num(b.toString(), nextId++)
                ) to (((ra + rb) * (rc - rd)) / rb)

                // 3) Contextual additive/subtractive percent: b + pct% - d%
                2 -> listOf(
                    num(b.toString(), nextId++),
                    op(MathOp.ADD, nextId++), num(pct.toString(), nextId++), op(MathOp.PERCENT, nextId++),
                    op(MathOp.SUB, nextId++), num(d.toString(), nextId++), op(MathOp.PERCENT, nextId++)
                ) to run {
                    val step1 = rb * (one + rp / hundred)
                    step1 * (one - rd / hundred)
                }

                // 4) Implicit multiplication after percent: b + pct%(c) = b + (pct/100)*c
                3 -> listOf(
                    num(b.toString(), nextId++),
                    op(MathOp.ADD, nextId++), num(pct.toString(), nextId++), op(MathOp.PERCENT, nextId++),
                    paren(true, nextId++), num(c.toString(), nextId++), paren(false, nextId++)
                ) to (rb + (rp / hundred) * rc)

                // 5) Nested unary minus & implicit paren multiplication: -(a - -(b))(c) ÷ d
                else -> listOf(
                    op(MathOp.SUB, nextId++),
                    paren(true, nextId++),
                    num(a.toString(), nextId++), op(MathOp.SUB, nextId++), op(MathOp.SUB, nextId++),
                    paren(true, nextId++), num(b.toString(), nextId++), paren(false, nextId++),
                    paren(false, nextId++),
                    paren(true, nextId++), num(c.toString(), nextId++), paren(false, nextId++),
                    op(MathOp.DIV, nextId++), num(d.toString(), nextId++)
                ) to (((-(ra + rb)) * rc) / rd)
            }

            val result = MathEngine.evaluate(tokens, allowIncompletePreview = false)
            assertTrue("Implicit/percent oracle #$idx failed: $result", result is EvalResult.Success)
            val expectedCanonical = expectedRat.toCanonical()
            assertEquals(
                "Mismatch at #$idx (${MathEngine.buildExpressionPreview(tokens)})",
                expectedCanonical,
                (result as EvalResult.Success).canonical
            )
        }
    }

    @Test
    fun turkishAndInternationalFinancialAccountingScenariosAreExact() {
        // KDV %20 forward & reverse exactness: 1250 + 20% = 1500; 1500 ÷ 1.2 = 1250
        val kdv20 = MathEngine.evaluate(
            listOf(num("1250", 1), op(MathOp.ADD, 2), num("20", 3), op(MathOp.PERCENT, 4)),
            false
        ) as EvalResult.Success
        assertEquals("1500", kdv20.canonical)

        val kdvReverse = MathEngine.evaluate(
            listOf(
                num("1250.75", 1), op(MathOp.ADD, 2), num("18", 3), op(MathOp.PERCENT, 4),
                op(MathOp.DIV, 5), num("1.18", 6)
            ),
            false
        ) as EvalResult.Success
        // Note: precedence is 1250.75 + (18% ÷ 1.18), whereas parenthesized reverse is (1250.75 + 18%) ÷ 1.18 = 1250.75
        val kdvReverseParen = MathEngine.evaluate(
            listOf(
                paren(true, 1), num("1250.75", 2), op(MathOp.ADD, 3), num("18", 4), op(MathOp.PERCENT, 5), paren(false, 6),
                op(MathOp.DIV, 7), num("1.18", 8)
            ),
            false
        ) as EvalResult.Success
        assertEquals("1250.75", kdvReverseParen.canonical)
        assertTrue(kdvReverse.canonical.isNotBlank())

        // Compound retail discounts: 1000 - 15% - 10% = 850 - 10% = 765
        val compoundDiscount = MathEngine.evaluate(
            listOf(
                num("1000", 1),
                op(MathOp.SUB, 2), num("15", 3), op(MathOp.PERCENT, 4),
                op(MathOp.SUB, 5), num("10", 6), op(MathOp.PERCENT, 7)
            ),
            false
        ) as EvalResult.Success
        assertEquals("765", compoundDiscount.canonical)

        // Installment split & recombine across 3, 6, 7, 9, 12 installments with exact zero drift
        for (installments in listOf(3, 6, 7, 9, 12)) {
            val splitRecombine = MathEngine.evaluate(
                listOf(
                    num("14999.99", 1),
                    op(MathOp.DIV, 2), num(installments.toString(), 3),
                    op(MathOp.MUL, 4), num(installments.toString(), 5)
                ),
                false
            ) as EvalResult.Success
            assertEquals("Installment drift for $installments", "14999.99", splitRecombine.canonical)
        }

        // Large financial sum crossing trillion boundary cleanly
        val trillionCarry = MathEngine.evaluate(
            listOf(num("999999999999.99", 1), op(MathOp.ADD, 2), num("0.01", 3)),
            false
        ) as EvalResult.Success
        assertEquals("1000000000000", trillionCarry.canonical)
    }

    @Test
    fun extremeBoundaryCancellationZeroTrapAndRationalHardening() {
        // 1) Genuine 55-order difference in fallback BigDecimal MUST NOT be snapped to 0!
        val exactLargeDiff = MathEngine.evaluate(
            listOf(
                num("1E500", 1), op(MathOp.ADD, 2), num("1E445", 3),
                op(MathOp.SUB, 4), num("1E500", 5)
            ),
            false
        ) as EvalResult.Success
        assertEquals("1E+445", exactLargeDiff.canonical)

        // 2) Genuine 64-digit fallback rounding noise STILL snaps cleanly to exact 0
        for (divisor in listOf("3", "7", "11", "13", "17")) {
            val fallbackNoise = MathEngine.evaluate(
                listOf(
                    num("1E500", 1), op(MathOp.DIV, 2), num(divisor, 3),
                    op(MathOp.MUL, 4), num(divisor, 5),
                    op(MathOp.SUB, 6), num("1E500", 7)
                ),
                false
            ) as EvalResult.Success
            assertEquals("Fallback noise failed for divisor $divisor", "0", fallbackNoise.canonical)
        }

        // 3) 0 × (1 ÷ 0) MUST return DIVIDE_BY_ZERO, never silently evaluate to 0
        val zeroTimesDivZero = MathEngine.evaluate(
            listOf(
                num("0", 1), op(MathOp.MUL, 2),
                paren(true, 3), num("1", 4), op(MathOp.DIV, 5), num("0", 6), paren(false, 7)
            ),
            false
        )
        assertTrue("Expected Error for 0*(1/0), got $zeroTimesDivZero", zeroTimesDivZero is EvalResult.Error)
        assertEquals(
            com.example.domain.math.MathErrorCode.DIVIDE_BY_ZERO,
            (zeroTimesDivZero as EvalResult.Error).code
        )

        // 4) Negative / unary-minus / grouped percent edge cases
        val subNegPct = MathEngine.evaluate(
            listOf(num("100", 1), op(MathOp.SUB, 2), paren(true, 3), num("-10", 4), paren(false, 5), op(MathOp.PERCENT, 6)),
            false
        ) as EvalResult.Success
        assertEquals("110", subNegPct.canonical)

        val addUnaryNegPct = MathEngine.evaluate(
            listOf(num("100", 1), op(MathOp.ADD, 2), op(MathOp.SUB, 3), paren(true, 4), num("20", 5), paren(false, 6), op(MathOp.PERCENT, 7)),
            false
        ) as EvalResult.Success
        assertEquals("80", addUnaryNegPct.canonical)

        val groupedSumPct = MathEngine.evaluate(
            listOf(paren(true, 1), num("100", 2), op(MathOp.ADD, 3), num("50", 4), paren(false, 5), op(MathOp.PERCENT, 6)),
            false
        ) as EvalResult.Success
        assertEquals("1.5", groupedSumPct.canonical)

        // 5) Poisoned-scale zero literal 0E+99999 normalizes safely to 0
        val poisonedZero = MathEngine.evaluate(
            listOf(num("0E+99999", 1), op(MathOp.ADD, 2), num("5", 3)),
            false
        ) as EvalResult.Success
        assertEquals("5", poisonedZero.canonical)

        // 6) BigRational.fromBigDecimalOrNull strips trailing zeros before scale/bitLength check
        val manyTrailingZeros = BigDecimal("1." + "0".repeat(250))
        val ratOne = com.example.domain.math.BigRational.fromBigDecimalOrNull(manyTrailingZeros)
        assertEquals(com.example.domain.math.BigRational.ONE, ratOne)

        // 7) DeskMathCalculators: 200-case bidirectional proportion round-trip (SOLVE_X <-> SOLVE_C)
        val rng = Random(20261201)
        repeat(200) { idx ->
            val mode = if (idx % 2 == 0) ProportionMode.DIRECT else ProportionMode.INVERSE
            val a = rng.nextInt(1, 500).toString()
            val b = rng.nextInt(1, 500).toString()
            val c = rng.nextInt(1, 500).toString()
            val forward = DeskMathCalculators.solveProportion(mode, a, b, c)
            assertTrue("Forward proportion #$idx invalid", forward.isValid)
            val backward = DeskMathCalculators.solveProportionForC(mode, a, b, forward.canonicalX)
            assertTrue("Backward proportion #$idx invalid", backward.isValid)
            val diff = BigDecimal(backward.canonicalX).subtract(BigDecimal(c)).abs()
            val relTol = BigDecimal(c).multiply(BigDecimal("1E-6")).max(BigDecimal("1E-6"))
            assertTrue(
                "Bidirectional proportion drift at #$idx ($mode: $a,$b,$c -> ${forward.canonicalX} -> ${backward.canonicalX})",
                diff <= relTol
            )
        }

        // 8) DeskMathCalculators: tiny 1E-7 MB/s metric never collapses to "0", and 1E-9000 s finishes in O(1)
        val tinySpeedDl = DeskMathCalculators.calculateDownload(
            rawTotalSize = "1",
            sizeUnit = FileSizeUnit.MB,
            rawDownloaded = "",
            rawSpeed = "0.000001",
            speedUnit = SpeedUnit.MBPS_BIT,
            isTurkish = false
        )
        assertTrue(tinySpeedDl.isValid)
        assertFalse("Tiny MB/s must not format as 0: ${tinySpeedDl.speedMBpsFormatted}", tinySpeedDl.speedMBpsFormatted.startsWith("0 "))
        assertEquals("< 0.01s", DeskMathCalculators.formatDuration(BigDecimal("1E-9000"), isTurkish = false))

        // 9) BackupJsonCodec preserves exact 16-20 digit integers and in-progress keypad drafts verbatim
        val draftTokens = listOf<ExprToken>(
            ExprToken.NumberToken(1L, "1234567890123456", "Fatura"),
            ExprToken.OperatorToken(2L, MathOp.ADD),
            ExprToken.NumberToken(3L, "12."),
            ExprToken.OperatorToken(4L, MathOp.ADD),
            ExprToken.NumberToken(5L, "12345678901234567890"),
            ExprToken.OperatorToken(6L, MathOp.ADD),
            ExprToken.NumberToken(7L, "-0.")
        )
        val decodedDraft = com.example.data.BackupJsonCodec.decodeTokens(
            com.example.data.BackupJsonCodec.encodeTokens(draftTokens)
        )
        assertEquals(
            listOf("1234567890123456", "12.", "12345678901234567890", "-0."),
            decodedDraft.filterIsInstance<ExprToken.NumberToken>().map { it.rawValue }
        )
    }

    @Test
    fun exactnessProvenCancellationAndChainedFallbackPrecision() {
        // 1) Exact 62-digit and 64-digit differences in BigDecimal fallback MUST NEVER be falsely zeroed
        val exact62 = evalSuccess(
            listOf(
                paren(true, 1), num("1E500", 2), op(MathOp.ADD, 3), num("1E439", 4), paren(false, 5),
                op(MathOp.SUB, 6), num("1E500", 7)
            )
        )
        assertEquals("1E+439", exact62.canonical)
        assertFalse(exact62.isApproximate)

        val exact64 = evalSuccess(
            listOf(
                paren(true, 1), num("1E500", 2), op(MathOp.ADD, 3), num("1E437", 4), paren(false, 5),
                op(MathOp.SUB, 6), num("1E500", 7)
            )
        )
        assertEquals("1E+437", exact64.canonical)
        assertFalse(exact64.isApproximate)

        // 2) Exact fallback division by 2 preserves exactness: (1E500 ÷ 2 + 1E438) - 5E499 == 1E+438
        val exactHalfDiff = evalSuccess(
            listOf(
                paren(true, 1),
                num("1E500", 2), op(MathOp.DIV, 3), num("2", 4),
                op(MathOp.ADD, 5), num("1E438", 6),
                paren(false, 7),
                op(MathOp.SUB, 8), num("5E499", 9)
            )
        )
        assertEquals("1E+438", exactHalfDiff.canonical)
        assertFalse(exactHalfDiff.isApproximate)

        // 3) Exact fallback percent shift (scaleByPowerOfTen(-2)): (1E500% + 1E437) - 1E498 == 1E+437
        val exactPctDiff = evalSuccess(
            listOf(
                paren(true, 1),
                num("1E500", 2), op(MathOp.PERCENT, 3),
                op(MathOp.ADD, 4), num("1E437", 5),
                paren(false, 6),
                op(MathOp.SUB, 7), num("1E498", 8)
            )
        )
        assertEquals("1E+437", exactPctDiff.canonical)
        assertFalse(exactPctDiff.isApproximate)

        // 4) Chained '=' provenance: exact (1E500 + 1E439) = then - 1E500 = stays 1E+439,
        //    while approximate (1E500 ÷ 3) = then × 3 = then - 1E500 = snaps cleanly to 0
        val step1Exact = evalSuccess(listOf(num("1E500", 1), op(MathOp.ADD, 2), num("1E439", 3)))
        assertFalse(step1Exact.isApproximate)
        val step1ExactToken = ExprToken.NumberToken(
            id = 10L,
            rawValue = step1Exact.canonical,
            exactValue = step1Exact.value,
            exactRational = step1Exact.exactRational,
            isApproximate = step1Exact.isApproximate
        )
        val step2Exact = evalSuccess(listOf(step1ExactToken, op(MathOp.SUB, 11), num("1E500", 12)))
        assertEquals("1E+439", step2Exact.canonical)

        for (d in listOf("3", "7", "11", "19")) {
            val s1 = evalSuccess(listOf(num("1E500", 1), op(MathOp.DIV, 2), num(d, 3)))
            assertTrue("1E500/$d should be marked approximate", s1.isApproximate)
            val s1Tok = ExprToken.NumberToken(10L, s1.canonical, exactValue = s1.value, exactRational = s1.exactRational, isApproximate = s1.isApproximate)
            val s2 = evalSuccess(listOf(s1Tok, op(MathOp.MUL, 11), num(d, 12)))
            val s2Tok = ExprToken.NumberToken(20L, s2.canonical, exactValue = s2.value, exactRational = s2.exactRational, isApproximate = s2.isApproximate)
            val s3 = evalSuccess(listOf(s2Tok, op(MathOp.SUB, 21), num("1E500", 22)))
            assertEquals("Chained fallback (1E500/$d)*$d - 1E500 failed", "0", s3.canonical)
        }

        // 5) DeskMathCalculators remainingBytes overflow guard
        val overflowDl = DeskMathCalculators.calculateDownload(
            rawTotalSize = "1E9998",
            sizeUnit = FileSizeUnit.TB,
            rawDownloaded = "",
            rawSpeed = "1E9998",
            speedUnit = SpeedUnit.GBPS_BIT,
            isTurkish = false
        )
        assertFalse(overflowDl.isValid)
        assertEquals(com.example.domain.math.DownloadErrorCode.OVERFLOW, overflowDl.errorCode)
    }

    @Test
    fun unitPriceComparatorExactRationalMathCrossUnitsAndRandomizedOracle() {
        // 1) Standard weight comparison: Ürün A: 350 gr — 89 TL vs Ürün B: 850 gr — 205 TL
        val example = DeskMathCalculators.compareUnitPrices(
            category = UnitPriceCategory.WEIGHT,
            rawQtyA = "350",
            unitA = UnitPriceUnit.GRAM,
            rawPriceA = "89",
            rawQtyB = "850",
            unitB = UnitPriceUnit.GRAM,
            rawPriceB = "205",
            isTurkish = true
        )
        assertTrue(example.isValid)
        assertEquals(UnitPriceWinner.PRODUCT_B, example.winner)
        assertEquals("kg", example.baseUnitLabel)
        assertEquals("254.29", example.unitPriceAFormatted)
        assertEquals("241.18", example.unitPriceBFormatted)
        assertEquals("13.11", example.diffPerBaseUnitFormatted)
        assertEquals("5.2", example.savingsPercentFormatted)
        assertEquals(example.unitPriceBCanonical, example.cheaperUnitPriceCanonical)

        // 2) Cross-unit comparison: 500 gr @ 100 TL (= 200/kg) vs 1 kg @ 190 TL (= 190/kg) -> B cheaper by 10/kg (%5)
        val crossWeight = DeskMathCalculators.compareUnitPrices(
            category = UnitPriceCategory.WEIGHT,
            rawQtyA = "500",
            unitA = UnitPriceUnit.GRAM,
            rawPriceA = "100",
            rawQtyB = "1",
            unitB = UnitPriceUnit.KILOGRAM,
            rawPriceB = "190"
        )
        assertTrue(crossWeight.isValid)
        assertEquals(UnitPriceWinner.PRODUCT_B, crossWeight.winner)
        assertEquals("200", crossWeight.unitPriceAFormatted)
        assertEquals("190", crossWeight.unitPriceBFormatted)
        assertEquals("10", crossWeight.diffPerBaseUnitFormatted)
        assertEquals("5", crossWeight.savingsPercentFormatted)

        // 3) Cross-unit volume: 330 ml @ 33 TL (= 100/L) vs 1,5 L @ 120 TL (= 80/L) -> B cheaper by 20/L (%20)
        val crossVol = DeskMathCalculators.compareUnitPrices(
            category = UnitPriceCategory.VOLUME,
            rawQtyA = "330",
            unitA = UnitPriceUnit.MILLILITER,
            rawPriceA = "33",
            rawQtyB = "1,5",
            unitB = UnitPriceUnit.LITER,
            rawPriceB = "120",
            isTurkish = false
        )
        assertTrue(crossVol.isValid)
        assertEquals(UnitPriceWinner.PRODUCT_B, crossVol.winner)
        assertEquals("L", crossVol.baseUnitLabel)
        assertEquals("100", crossVol.unitPriceAFormatted)
        assertEquals("80", crossVol.unitPriceBFormatted)
        assertEquals("20", crossVol.diffPerBaseUnitFormatted)
        assertEquals("20", crossVol.savingsPercentFormatted)

        // 4) Count / piece mode: 6 adet @ 45 vs 10 adet @ 72 -> A=7.5, B=7.2, diff=0.3 (%4)
        val pieces = DeskMathCalculators.compareUnitPrices(
            category = UnitPriceCategory.COUNT,
            rawQtyA = "6",
            unitA = UnitPriceUnit.PIECE,
            rawPriceA = "45",
            rawQtyB = "10",
            unitB = UnitPriceUnit.PIECE,
            rawPriceB = "72",
            isTurkish = true
        )
        assertTrue(pieces.isValid)
        assertEquals(UnitPriceWinner.PRODUCT_B, pieces.winner)
        assertEquals("adet", pieces.baseUnitLabel)
        assertEquals("7.5", pieces.unitPriceAFormatted)
        assertEquals("7.2", pieces.unitPriceBFormatted)
        assertEquals("0.3", pieces.diffPerBaseUnitFormatted)
        assertEquals("4", pieces.savingsPercentFormatted)

        // 5) Exact repeating-fraction equality: 300 gr @ 10 TL == 600 gr @ 20 TL == 0.3 kg @ 10 TL
        val exactEqual = DeskMathCalculators.compareUnitPrices(
            category = UnitPriceCategory.WEIGHT,
            rawQtyA = "300",
            unitA = UnitPriceUnit.GRAM,
            rawPriceA = "10",
            rawQtyB = "600",
            unitB = UnitPriceUnit.GRAM,
            rawPriceB = "20"
        )
        assertTrue(exactEqual.isValid)
        assertEquals(UnitPriceWinner.EQUAL, exactEqual.winner)
        assertEquals("0", exactEqual.diffPerBaseUnitCanonical)
        assertEquals("0", exactEqual.savingsPercentFormatted)

        val exactCrossEqual = DeskMathCalculators.compareUnitPrices(
            category = UnitPriceCategory.WEIGHT,
            rawQtyA = "350",
            unitA = UnitPriceUnit.GRAM,
            rawPriceA = "70",
            rawQtyB = "0.35",
            unitB = UnitPriceUnit.KILOGRAM,
            rawPriceB = "70"
        )
        assertTrue(exactCrossEqual.isValid)
        assertEquals(UnitPriceWinner.EQUAL, exactCrossEqual.winner)

        // 6) Zero prices, tiny non-zero prices, and error validations
        val freeA = DeskMathCalculators.compareUnitPrices(
            UnitPriceCategory.COUNT, "5", UnitPriceUnit.PIECE, "0",
            "5", UnitPriceUnit.PIECE, "10"
        )
        assertTrue(freeA.isValid)
        assertEquals(UnitPriceWinner.PRODUCT_A, freeA.winner)
        assertEquals("100", freeA.savingsPercentFormatted)

        val bothFree = DeskMathCalculators.compareUnitPrices(
            UnitPriceCategory.COUNT, "5", UnitPriceUnit.PIECE, "0",
            "10", UnitPriceUnit.PIECE, "0"
        )
        assertTrue(bothFree.isValid)
        assertEquals(UnitPriceWinner.EQUAL, bothFree.winner)

        val tinyPrice = DeskMathCalculators.compareUnitPrices(
            UnitPriceCategory.COUNT, "1000", UnitPriceUnit.PIECE, "5",
            "1000", UnitPriceUnit.PIECE, "4"
        )
        assertTrue(tinyPrice.isValid)
        assertEquals(UnitPriceWinner.PRODUCT_B, tinyPrice.winner)
        assertEquals("0.005", tinyPrice.unitPriceAFormatted)
        assertEquals("0.004", tinyPrice.unitPriceBFormatted)
        assertEquals("0.001", tinyPrice.diffPerBaseUnitFormatted)

        val zeroQty = DeskMathCalculators.compareUnitPrices(
            UnitPriceCategory.WEIGHT, "0", UnitPriceUnit.GRAM, "50",
            "500", UnitPriceUnit.GRAM, "100"
        )
        assertFalse(zeroQty.isValid)
        assertEquals(UnitPriceErrorCode.QUANTITY_NON_POSITIVE, zeroQty.errorCode)

        val negPrice = DeskMathCalculators.compareUnitPrices(
            UnitPriceCategory.WEIGHT, "500", UnitPriceUnit.GRAM, "-10",
            "500", UnitPriceUnit.GRAM, "100"
        )
        assertFalse(negPrice.isValid)
        assertEquals(UnitPriceErrorCode.PRICE_NEGATIVE, negPrice.errorCode)

        val overflowUp = DeskMathCalculators.compareUnitPrices(
            UnitPriceCategory.WEIGHT, "1E-6000", UnitPriceUnit.GRAM, "1E6000",
            "1", UnitPriceUnit.KILOGRAM, "100"
        )
        assertFalse(overflowUp.isValid)
        assertEquals(UnitPriceErrorCode.OVERFLOW, overflowUp.errorCode)

        // 7) 200-case randomized exact cross-unit oracle test
        val rng = Random(20261205)
        repeat(200) { idx ->
            val cat = UnitPriceCategory.entries[idx % 3]
            val units = cat.availableUnits()
            val uA = units[rng.nextInt(units.size)]
            val uB = units[rng.nextInt(units.size)]
            val qA = rng.nextInt(1, 2000)
            val qB = rng.nextInt(1, 2000)
            val pA = rng.nextInt(1, 5000)
            val pB = rng.nextInt(1, 5000)

            val res = DeskMathCalculators.compareUnitPrices(
                category = cat,
                rawQtyA = qA.toString(),
                unitA = uA,
                rawPriceA = pA.toString(),
                rawQtyB = qB.toString(),
                unitB = uB,
                rawPriceB = pB.toString()
            )
            assertTrue("Randomized unit price #$idx invalid", res.isValid)
            val ratA = BigRational.of(java.math.BigInteger.valueOf(pA.toLong()), java.math.BigInteger.valueOf(qA.toLong()))!!
                .divide(BigRational.fromBigDecimalOrNull(uA.factorToBase)!!)!!
            val ratB = BigRational.of(java.math.BigInteger.valueOf(pB.toLong()), java.math.BigInteger.valueOf(qB.toLong()))!!
                .divide(BigRational.fromBigDecimalOrNull(uB.factorToBase)!!)!!
            val expectedWinner = when {
                ratA < ratB -> UnitPriceWinner.PRODUCT_A
                ratA > ratB -> UnitPriceWinner.PRODUCT_B
                else -> UnitPriceWinner.EQUAL
            }
            assertEquals("Winner mismatch at #$idx", expectedWinner, res.winner)
        }
    }

    @Test
    fun bigRationalCompareToAbsAndApproximateTokenProvenanceRemainExact() {
        val rNeg = BigRational.of(java.math.BigInteger.valueOf(-3L), java.math.BigInteger.valueOf(7L))!!
        val rPos = BigRational.of(java.math.BigInteger.valueOf(3L), java.math.BigInteger.valueOf(7L))!!
        val rLarger = BigRational.of(java.math.BigInteger.valueOf(4L), java.math.BigInteger.valueOf(9L))!! // 28/63 > 27/63
        assertTrue(rNeg < BigRational.ZERO)
        assertTrue(BigRational.ZERO < rPos)
        assertTrue(rPos < rLarger)
        assertEquals(rPos, rNeg.abs())
        assertEquals(0, rPos.compareTo(BigRational.of(java.math.BigInteger.valueOf(6L), java.math.BigInteger.valueOf(14L))!!))

        // Chained approximate token within |exp| <= 200 MUST retain isApproximate = true
        // (never falsely promoted to exact BigRational)
        val approxToken = ExprToken.NumberToken(
            id = 1L,
            rawValue = "3.141592653589",
            exactValue = BigDecimal("3.1415926535897932384626433832795028841971693993751058209749445923"),
            exactRational = null,
            isApproximate = true
        )
        val evalApprox = evalSuccess(listOf(approxToken, op(MathOp.ADD, 2), num("1", 3)))
        assertTrue("Approximate token must stay approximate across chained arithmetic", evalApprox.isApproximate)
        assertNull("Approximate token must not be falsely promoted to exactRational", evalApprox.exactRational)
    }

    @Test
    fun scientificTrigHyperbolicLogRootsPowersFactorialAndConstantsAreAccurate() {
        fun fn(f: com.example.domain.math.MathFunc, id: Long = 10L) = ExprToken.FunctionToken(id = id, func = f)
        fun cst(c: com.example.domain.math.MathConst, id: Long = 20L) = ExprToken.ConstantToken(id = id, constant = c)
        fun evalSci(tokens: List<ExprToken>, mode: com.example.domain.math.AngleMode = com.example.domain.math.AngleMode.DEG): EvalResult.Success {
            val res = MathEngine.evaluate(tokens, allowIncompletePreview = false, angleMode = mode)
            assertTrue("Expected Success but got $res", res is EvalResult.Success)
            return res as EvalResult.Success
        }

        // Exact DEG special angles
        assertEquals("0.5", evalSci(listOf(fn(com.example.domain.math.MathFunc.SIN), paren(true), num("30"), paren(false))).canonical)
        assertEquals("1", evalSci(listOf(fn(com.example.domain.math.MathFunc.SIN), paren(true), num("90"), paren(false))).canonical)
        assertEquals("0", evalSci(listOf(fn(com.example.domain.math.MathFunc.COS), paren(true), num("90"), paren(false))).canonical)
        assertEquals("1", evalSci(listOf(fn(com.example.domain.math.MathFunc.TAN), paren(true), num("45"), paren(false))).canonical)
        assertEquals("30", evalSci(listOf(fn(com.example.domain.math.MathFunc.ASIN), paren(true), num("0.5"), paren(false))).canonical)
        assertEquals("60", evalSci(listOf(fn(com.example.domain.math.MathFunc.ACOS), paren(true), num("0.5"), paren(false))).canonical)
        assertEquals("45", evalSci(listOf(fn(com.example.domain.math.MathFunc.ATAN), paren(true), num("1"), paren(false))).canonical)

        // RAD mode: sin(π/2) == 1, cos(π) == -1
        assertEquals(
            "1",
            evalSci(
                listOf(fn(com.example.domain.math.MathFunc.SIN), paren(true), cst(com.example.domain.math.MathConst.PI), op(MathOp.DIV), num("2"), paren(false)),
                com.example.domain.math.AngleMode.RAD
            ).canonical
        )
        assertEquals(
            "-1",
            evalSci(
                listOf(fn(com.example.domain.math.MathFunc.COS), paren(true), cst(com.example.domain.math.MathConst.PI), paren(false)),
                com.example.domain.math.AngleMode.RAD
            ).canonical
        )

        // tan(90°) -> DOMAIN_ERROR
        val tan90 = MathEngine.evaluate(
            listOf(fn(com.example.domain.math.MathFunc.TAN), paren(true), num("90"), paren(false)),
            allowIncompletePreview = false,
            angleMode = com.example.domain.math.AngleMode.DEG
        )
        assertTrue(tan90 is EvalResult.Error && tan90.code == com.example.domain.math.MathErrorCode.DOMAIN_ERROR)

        // Roots, powers (right-associative 2^3^2 = 512), postfix x², x³, 1/x, x!, mod, EE
        assertEquals("12", evalSci(listOf(fn(com.example.domain.math.MathFunc.SQRT), paren(true), num("144"), paren(false))).canonical)
        assertEquals("-3", evalSci(listOf(fn(com.example.domain.math.MathFunc.CBRT), paren(true), num("-27"), paren(false))).canonical)
        assertEquals("512", evalSci(listOf(num("2"), op(MathOp.POW), num("3"), op(MathOp.POW), num("2"))).canonical)
        assertEquals("3", evalSci(listOf(num("4"), op(MathOp.NTH_ROOT), num("81"))).canonical)
        assertEquals("25", evalSci(listOf(num("5"), op(MathOp.SQUARE))).canonical)
        assertEquals("27", evalSci(listOf(num("3"), op(MathOp.CUBE))).canonical)
        assertEquals("0.25", evalSci(listOf(num("4"), op(MathOp.RECIPROCAL))).canonical)
        assertEquals("120", evalSci(listOf(num("5"), op(MathOp.FACTORIAL))).canonical)
        assertEquals("1", evalSci(listOf(num("0"), op(MathOp.FACTORIAL))).canonical)
        assertEquals("2", evalSci(listOf(num("17"), op(MathOp.MOD), num("5"))).canonical)
        assertEquals("2500", evalSci(listOf(num("2.5"), op(MathOp.EXP10), num("3"))).canonical)

        // Logarithms, exponentials, abs, floor, hyperbolic & implicit multiplication
        assertEquals("1", evalSci(listOf(fn(com.example.domain.math.MathFunc.LN), paren(true), cst(com.example.domain.math.MathConst.E), paren(false))).canonical)
        assertEquals("3", evalSci(listOf(fn(com.example.domain.math.MathFunc.LOG10), paren(true), num("1000"), paren(false))).canonical)
        assertEquals("10", evalSci(listOf(fn(com.example.domain.math.MathFunc.LOG2), paren(true), num("1024"), paren(false))).canonical)
        assertEquals("1000", evalSci(listOf(fn(com.example.domain.math.MathFunc.POW10), paren(true), num("3"), paren(false))).canonical)
        assertEquals("256", evalSci(listOf(fn(com.example.domain.math.MathFunc.POW2), paren(true), num("8"), paren(false))).canonical)
        assertEquals("7.5", evalSci(listOf(fn(com.example.domain.math.MathFunc.ABS), paren(true), num("-7.5"), paren(false))).canonical)
        assertEquals("-4", evalSci(listOf(fn(com.example.domain.math.MathFunc.FLOOR), paren(true), num("-3.2"), paren(false))).canonical)
        assertEquals("0", evalSci(listOf(fn(com.example.domain.math.MathFunc.SINH), paren(true), num("0"), paren(false))).canonical)
        assertEquals("1", evalSci(listOf(fn(com.example.domain.math.MathFunc.COSH), paren(true), num("0"), paren(false))).canonical)
        assertEquals("0", evalSci(listOf(fn(com.example.domain.math.MathFunc.TANH), paren(true), num("0"), paren(false))).canonical)
        assertEquals("0", evalSci(listOf(fn(com.example.domain.math.MathFunc.ASINH), paren(true), num("0"), paren(false))).canonical)
        assertEquals("0", evalSci(listOf(fn(com.example.domain.math.MathFunc.ACOSH), paren(true), num("1"), paren(false))).canonical)
        assertEquals("0", evalSci(listOf(fn(com.example.domain.math.MathFunc.ATANH), paren(true), num("0"), paren(false))).canonical)

        // Implicit multiplication: 2 sin(30) == 1
        assertEquals("1", evalSci(listOf(num("2"), fn(com.example.domain.math.MathFunc.SIN), paren(true), num("30"), paren(false))).canonical)

        // Out-of-domain errors: sqrt(-4), ln(0), asin(2), (-1)!
        val sqrtNeg = MathEngine.evaluate(listOf(fn(com.example.domain.math.MathFunc.SQRT), paren(true), num("-4"), paren(false)))
        assertTrue(sqrtNeg is EvalResult.Error && sqrtNeg.code == com.example.domain.math.MathErrorCode.OUT_OF_DOMAIN)
        assertEquals("Tanım aralığı dışı", (sqrtNeg as EvalResult.Error).message)
        val lnZero = MathEngine.evaluate(listOf(fn(com.example.domain.math.MathFunc.LN), paren(true), num("0"), paren(false)))
        assertTrue(lnZero is EvalResult.Error && lnZero.code == com.example.domain.math.MathErrorCode.OUT_OF_DOMAIN)
        val asinTwo = MathEngine.evaluate(listOf(fn(com.example.domain.math.MathFunc.ASIN), paren(true), num("2"), paren(false)))
        assertTrue(asinTwo is EvalResult.Error && asinTwo.code == com.example.domain.math.MathErrorCode.OUT_OF_DOMAIN)
        val negFact = MathEngine.evaluate(listOf(num("-1"), op(MathOp.FACTORIAL)))
        assertTrue(negFact is EvalResult.Error && negFact.code == com.example.domain.math.MathErrorCode.OUT_OF_DOMAIN)
    }

    @Test
    fun scientificHardeningExtremeRangesExactPowersRadianReductionAndTinyValues() {
        fun fn(f: com.example.domain.math.MathFunc, id: Long = 10L) = ExprToken.FunctionToken(id = id, func = f)
        fun cst(c: com.example.domain.math.MathConst, id: Long = 20L) = ExprToken.ConstantToken(id = id, constant = c)
        fun evalSci(
            tokens: List<ExprToken>,
            mode: com.example.domain.math.AngleMode = com.example.domain.math.AngleMode.DEG
        ): EvalResult.Success {
            val res = MathEngine.evaluate(tokens, allowIncompletePreview = false, angleMode = mode)
            assertTrue("Expected Success but got $res", res is EvalResult.Success)
            return res as EvalResult.Success
        }

        // 1. Exact rational integer powers: (1/3)^2 * 9 - 1 == 0 and (2/3)^(-2) * 4 == 9
        assertEquals(
            "0",
            evalSci(
                listOf(
                    paren(true), num("1"), op(MathOp.DIV), num("3"), paren(false),
                    op(MathOp.POW), num("2"), op(MathOp.MUL), num("9"), op(MathOp.SUB), num("1")
                )
            ).canonical
        )
        assertEquals(
            "9",
            evalSci(
                listOf(
                    paren(true), num("2"), op(MathOp.DIV), num("3"), paren(false),
                    op(MathOp.POW), num("-2"), op(MathOp.MUL), num("4")
                )
            ).canonical
        )

        // 2. 64-digit sqrt/cbrt routing for ^0.5 and ^(1/3): (2^0.5)^2 - 2 == 0, (-8)^(1/3) == -2
        assertEquals(
            "0",
            evalSci(
                listOf(
                    paren(true), num("2"), op(MathOp.POW), num("0.5"), paren(false),
                    op(MathOp.SQUARE), op(MathOp.SUB), num("2")
                )
            ).canonical
        )
        assertEquals(
            "-2",
            evalSci(
                listOf(
                    num("-8"), op(MathOp.POW), paren(true), num("1"), op(MathOp.DIV), num("3"), paren(false)
                )
            ).canonical
        )

        // 3. Tiny values must NEVER be falsely snapped to 0: e^(-35) != 0, sin(1E-15 rad) != 0
        val expNeg35 = evalSci(listOf(fn(com.example.domain.math.MathFunc.EXP), paren(true), num("-35"), paren(false)))
        assertTrue("e^(-35) must not collapse to 0", expNeg35.canonical != "0")
        val sinTinyRad = evalSci(
            listOf(fn(com.example.domain.math.MathFunc.SIN), paren(true), num("1E-15"), paren(false)),
            com.example.domain.math.AngleMode.RAD
        )
        assertTrue("sin(1E-15 rad) must not collapse to 0", sinTinyRad.canonical != "0")

        // 4. 64-digit RAD range reduction: sin(π)==0, cos(π/2)==0, tan(π/2)==DOMAIN_ERROR, sin(1000000π)==0
        assertEquals(
            "0",
            evalSci(listOf(fn(com.example.domain.math.MathFunc.SIN), paren(true), cst(com.example.domain.math.MathConst.PI), paren(false)), com.example.domain.math.AngleMode.RAD).canonical
        )
        assertEquals(
            "0",
            evalSci(listOf(fn(com.example.domain.math.MathFunc.COS), paren(true), cst(com.example.domain.math.MathConst.PI), op(MathOp.DIV), num("2"), paren(false)), com.example.domain.math.AngleMode.RAD).canonical
        )
        val tanHalfPi = MathEngine.evaluate(
            listOf(fn(com.example.domain.math.MathFunc.TAN), paren(true), cst(com.example.domain.math.MathConst.PI), op(MathOp.DIV), num("2"), paren(false)),
            allowIncompletePreview = false,
            angleMode = com.example.domain.math.AngleMode.RAD
        )
        assertTrue(tanHalfPi is EvalResult.Error && tanHalfPi.code == com.example.domain.math.MathErrorCode.DOMAIN_ERROR)
        assertEquals(
            "0",
            evalSci(listOf(fn(com.example.domain.math.MathFunc.SIN), paren(true), num("1000000"), cst(com.example.domain.math.MathConst.PI), paren(false)), com.example.domain.math.AngleMode.RAD).canonical
        )

        // 5. Huge DEG angle & huge modulo: sin(1E100°) succeeds, 1E100 mod 7 == 4
        val sinHugeDeg = evalSci(listOf(fn(com.example.domain.math.MathFunc.SIN), paren(true), num("1E100"), paren(false)), com.example.domain.math.AngleMode.DEG)
        assertTrue(sinHugeDeg.value.abs() <= BigDecimal.ONE)
        assertEquals("4", evalSci(listOf(num("1E100"), op(MathOp.MOD), num("7"))).canonical)

        // 6. Overflow/underflow-free logs, exp, powers & hyperbolics beyond Double.MAX_VALUE (~1E308)
        val ln1e500 = evalSci(listOf(fn(com.example.domain.math.MathFunc.LN), paren(true), num("1E500"), paren(false)))
        assertTrue(ln1e500.value.toDouble() in 1151.29..1151.30)
        val ln1eNeg500 = evalSci(listOf(fn(com.example.domain.math.MathFunc.LN), paren(true), num("1E-500"), paren(false)))
        assertTrue(ln1eNeg500.value.toDouble() in -1151.30..-1151.29)
        assertEquals("500", evalSci(listOf(fn(com.example.domain.math.MathFunc.LOG2), paren(true), num("2"), op(MathOp.POW), num("500"), paren(false))).canonical)
        assertEquals("-3", evalSci(listOf(fn(com.example.domain.math.MathFunc.LOG2), paren(true), num("0.125"), paren(false))).canonical)
        val exp1000 = evalSci(listOf(fn(com.example.domain.math.MathFunc.EXP), paren(true), num("1000"), paren(false)))
        assertTrue("e^1000 should be ~1.97E+434", exp1000.canonical.contains("E+434"))
        val powHugeReal = evalSci(listOf(num("10"), op(MathOp.POW), num("500.5")))
        assertTrue("10^500.5 should be ~3.16E+500", powHugeReal.canonical.contains("E+500"))
        assertEquals("1", evalSci(listOf(fn(com.example.domain.math.MathFunc.TANH), paren(true), num("1E500"), paren(false))).canonical)
        assertEquals("90", evalSci(listOf(fn(com.example.domain.math.MathFunc.ATAN), paren(true), num("1E500"), paren(false)), com.example.domain.math.AngleMode.DEG).canonical)
    }

    @Test
    fun outOfDomainErrorsAreDistinctFromUndefinedAsymptotesAndScientificRegressionsHold() {
        fun fn(f: com.example.domain.math.MathFunc, id: Long = 10L) = ExprToken.FunctionToken(id = id, func = f)
        fun cst(c: com.example.domain.math.MathConst, id: Long = 20L) = ExprToken.ConstantToken(id = id, constant = c)
        fun assertOutOfDomain(tokens: List<ExprToken>) {
            val res = MathEngine.evaluate(tokens, allowIncompletePreview = false)
            assertTrue("Expected OUT_OF_DOMAIN Error, got $res", res is EvalResult.Error)
            val err = res as EvalResult.Error
            assertEquals(com.example.domain.math.MathErrorCode.OUT_OF_DOMAIN, err.code)
            assertEquals("Tanım aralığı dışı", err.message)
        }
        fun assertUndefined(tokens: List<ExprToken>, mode: com.example.domain.math.AngleMode = com.example.domain.math.AngleMode.DEG) {
            val res = MathEngine.evaluate(tokens, allowIncompletePreview = false, angleMode = mode)
            assertTrue("Expected DOMAIN_ERROR, got $res", res is EvalResult.Error)
            val err = res as EvalResult.Error
            assertEquals(com.example.domain.math.MathErrorCode.DOMAIN_ERROR, err.code)
            assertEquals("Tanımsız işlem", err.message)
        }

        // Asymptotes / undefined points stay "Tanımsız işlem"
        assertUndefined(listOf(fn(com.example.domain.math.MathFunc.TAN), paren(true), num("90"), paren(false)))
        assertUndefined(listOf(fn(com.example.domain.math.MathFunc.TAN), paren(true), num("270"), paren(false)))
        assertUndefined(
            listOf(fn(com.example.domain.math.MathFunc.TAN), paren(true), cst(com.example.domain.math.MathConst.PI), op(MathOp.DIV), num("2"), paren(false)),
            com.example.domain.math.AngleMode.RAD
        )
        assertUndefined(listOf(num("0"), op(MathOp.NTH_ROOT), num("8")))

        // Out-of-domain inputs report "Tanım aralığı dışı"
        assertOutOfDomain(listOf(fn(com.example.domain.math.MathFunc.ASIN), paren(true), num("2"), paren(false)))
        assertOutOfDomain(listOf(fn(com.example.domain.math.MathFunc.ACOS), paren(true), num("2"), paren(false)))
        assertOutOfDomain(listOf(fn(com.example.domain.math.MathFunc.SQRT), paren(true), num("-4"), paren(false)))
        assertOutOfDomain(listOf(fn(com.example.domain.math.MathFunc.LOG10), paren(true), num("0"), paren(false)))
        assertOutOfDomain(listOf(fn(com.example.domain.math.MathFunc.LN), paren(true), num("-1"), paren(false)))
        assertOutOfDomain(listOf(fn(com.example.domain.math.MathFunc.LOG2), paren(true), num("0"), paren(false)))
        assertOutOfDomain(listOf(fn(com.example.domain.math.MathFunc.ACOSH), paren(true), num("0.5"), paren(false)))
        assertOutOfDomain(listOf(fn(com.example.domain.math.MathFunc.ATANH), paren(true), num("1"), paren(false)))
        assertOutOfDomain(listOf(num("-5"), op(MathOp.FACTORIAL)))
        assertOutOfDomain(listOf(num("-4"), op(MathOp.POW), num("0.5")))
        assertOutOfDomain(listOf(num("4"), op(MathOp.NTH_ROOT), num("-16")))

        // Scientific UX spec regression expressions
        // sin(30) + cos(60) + tan(45) (DEG) == 2
        assertEquals(
            "2",
            (MathEngine.evaluate(
                listOf(
                    fn(com.example.domain.math.MathFunc.SIN), paren(true), num("30"), paren(false),
                    op(MathOp.ADD),
                    fn(com.example.domain.math.MathFunc.COS), paren(true), num("60"), paren(false),
                    op(MathOp.ADD),
                    fn(com.example.domain.math.MathFunc.TAN), paren(true), num("45"), paren(false)
                ),
                allowIncompletePreview = false,
                angleMode = com.example.domain.math.AngleMode.DEG
            ) as EvalResult.Success).canonical
        )
        // √(144) + 5! - 2^6 == 68
        assertEquals(
            "68",
            (MathEngine.evaluate(
                listOf(
                    fn(com.example.domain.math.MathFunc.SQRT), paren(true), num("144"), paren(false),
                    op(MathOp.ADD), num("5"), op(MathOp.FACTORIAL),
                    op(MathOp.SUB), num("2"), op(MathOp.POW), num("6")
                ),
                allowIncompletePreview = false
            ) as EvalResult.Success).canonical
        )
        // cos(π) + sin(π/2) + (3! × 4) ÷ 8 (RAD) == 3
        assertEquals(
            "3",
            (MathEngine.evaluate(
                listOf(
                    fn(com.example.domain.math.MathFunc.COS), paren(true), cst(com.example.domain.math.MathConst.PI), paren(false),
                    op(MathOp.ADD),
                    fn(com.example.domain.math.MathFunc.SIN), paren(true), cst(com.example.domain.math.MathConst.PI), op(MathOp.DIV), num("2"), paren(false),
                    op(MathOp.ADD),
                    paren(true), num("3"), op(MathOp.FACTORIAL), op(MathOp.MUL), num("4"), paren(false),
                    op(MathOp.DIV), num("8")
                ),
                allowIncompletePreview = false,
                angleMode = com.example.domain.math.AngleMode.RAD
            ) as EvalResult.Success).canonical
        )
        // 100! == 9.332621544E+157
        assertEquals(
            "9.332621544E+157",
            (MathEngine.evaluate(listOf(num("100"), op(MathOp.FACTORIAL)), allowIncompletePreview = false) as EvalResult.Success).canonical
        )
    }
}

