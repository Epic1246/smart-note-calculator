package com.example.domain.math

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.acosh
import kotlin.math.asin
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.atanh
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan
import kotlin.math.tanh

/**
 * Hybrid Exact BigRational + 64-Digit BigDecimal recursive-descent expression evaluator
 * with full scientific calculator support (DEG/RAD trig, inverse/hyperbolic trig, logarithms,
 * roots, powers, factorial, modulo, scientific EE, abs, floor, π, e).
 *
 * Operator precedence (highest -> lowest):
 *   Primary (number, π, e, parens, prefix functions)
 *   > Postfix unary (%, !, ², ³, ⁻¹)
 *   > Exponentiation / Roots / EE (^, ʸ√, E — right-associative)
 *   > Prefix unary (+, −)
 *   > Multiplicative (×, ÷, mod)
 *   > Additive (+, − with smart business percentages)
 */
object MathEngine {

    private val MC = MathContext(64, RoundingMode.HALF_UP)
    private const val MAX_PAREN_DEPTH = 64
    private const val MAX_PARSER_RECURSION = 96
    private const val CANCELLATION_GUARD_EXP_DIFF = 59L

    val PI_BD: BigDecimal = BigDecimal("3.1415926535897932384626433832795028841971693993751058209749445923")
    val E_BD: BigDecimal = BigDecimal("2.7182818284590452353602874713526624977572470936999595749669676277")
    private val TWO_PI_BD: BigDecimal = PI_BD.multiply(BigDecimal("2"), MC)
    private val HALF_PI_BD: BigDecimal = PI_BD.divide(BigDecimal("2"), MC)
    private val THREE_HALF_PI_BD: BigDecimal = PI_BD.multiply(BigDecimal("1.5"), MC)
    private val RAD_SNAP_EPS: BigDecimal = BigDecimal("1E-50")
    private const val LN_10 = 2.302585092994046
    private const val LN_2 = 0.6931471805599453
    private const val LOG10_E = 0.4342944819032518
    private const val LOG2_10 = 3.321928094887362
    private val BD_360 = BigDecimal("360")
    private val BD_180 = BigDecimal("180")
    private val BD_HALF = BigDecimal("0.5")

    fun evaluate(
        tokens: List<ExprToken>,
        allowIncompletePreview: Boolean = true,
        angleMode: AngleMode = AngleMode.DEG
    ): EvalResult {
        if (tokens.isEmpty()) return EvalResult.Empty

        return try {
            val normalized = prepareTokens(tokens, allowIncompletePreview)
            if (normalized.isEmpty()) return EvalResult.Empty

            val parser = Parser(normalized, angleMode)
            val result = parser.parseExpression()
            if (!parser.isAtEnd()) {
                throw MathSyntaxException("Geçersiz ifade")
            } else {
                val finalDecimal = result.toDecimal()
                checkFiniteBounds(finalDecimal)
                val canonical = NumberFormatter.toCanonical(finalDecimal)
                val formatted = NumberFormatter.formatCanonicalForDisplay(canonical)
                EvalResult.Success(
                    value = finalDecimal,
                    canonical = canonical,
                    formatted = formatted,
                    exactRational = result.rational,
                    isApproximate = result.isApproximate
                )
            }
        } catch (_: DivideByZeroException) {
            EvalResult.Error("Sıfıra bölünemez")
        } catch (_: OutOfDomainException) {
            EvalResult.Error("Tanım aralığı dışı", MathErrorCode.OUT_OF_DOMAIN)
        } catch (_: DomainException) {
            EvalResult.Error("Tanımsız işlem", MathErrorCode.DOMAIN_ERROR)
        } catch (_: OverflowException) {
            EvalResult.Error("Sayı sınırı aşıldı")
        } catch (e: MathSyntaxException) {
            if (allowIncompletePreview) EvalResult.Empty else EvalResult.Error(e.message ?: "Geçersiz ifade")
        } catch (_: ArithmeticException) {
            EvalResult.Error("Sayı sınırı aşıldı")
        }
    }

    /**
     * Produces a human-readable clean expression string (using unambiguous display formatting).
     */
    fun buildExpressionPreview(tokens: List<ExprToken>): String {
        if (tokens.isEmpty()) return ""
        val sb = StringBuilder()
        tokens.forEachIndexed { idx, token ->
            val prev = tokens.getOrNull(idx - 1)
            when (token) {
                is ExprToken.NumberToken -> {
                    val numStr = NumberFormatter.formatCanonicalForDisplay(token.rawValue)
                    if (token.label.isNotBlank()) {
                        sb.append(token.label).append("(").append(numStr).append(")")
                    } else {
                        sb.append(numStr)
                    }
                }
                is ExprToken.OperatorToken -> {
                    when {
                        token.op.isPostfix -> sb.append(token.op.symbol)
                        token.op == MathOp.POW || token.op == MathOp.NTH_ROOT || token.op == MathOp.EXP10 -> {
                            sb.append(token.op.symbol)
                        }
                        token.op == MathOp.SUB && (
                            prev == null ||
                                (prev is ExprToken.ParenToken && prev.isOpen) ||
                                (prev is ExprToken.OperatorToken && !prev.op.isPostfix) ||
                                prev is ExprToken.FunctionToken
                            ) -> {
                            sb.append("−")
                        }
                        else -> sb.append(" ").append(token.op.symbol).append(" ")
                    }
                }
                is ExprToken.ParenToken -> {
                    sb.append(if (token.isOpen) "(" else ")")
                }
                is ExprToken.FunctionToken -> {
                    sb.append(token.func.symbol)
                }
                is ExprToken.ConstantToken -> {
                    sb.append(token.constant.symbol)
                }
            }
            if (idx < tokens.lastIndex) {
                val next = tokens[idx + 1]
                val needsImplicitMulDisplay = when {
                    token is ExprToken.NumberToken ->
                        next is ExprToken.NumberToken || next is ExprToken.ConstantToken || next is ExprToken.FunctionToken
                    token is ExprToken.ConstantToken ->
                        next is ExprToken.NumberToken || next is ExprToken.ConstantToken || next is ExprToken.FunctionToken ||
                            (next is ExprToken.ParenToken && next.isOpen)
                    token is ExprToken.ParenToken && !token.isOpen ->
                        next is ExprToken.NumberToken || next is ExprToken.ConstantToken || next is ExprToken.FunctionToken ||
                            (next is ExprToken.ParenToken && next.isOpen)
                    token is ExprToken.OperatorToken && token.op.isPostfix ->
                        next is ExprToken.NumberToken || next is ExprToken.ConstantToken || next is ExprToken.FunctionToken ||
                            (next is ExprToken.ParenToken && next.isOpen)
                    else -> false
                }
                if (needsImplicitMulDisplay) {
                    sb.append(" × ")
                }
            }
        }
        return sb.toString().trim()
    }

    /**
     * Hybrid numeric value: holds either an exact bounded [BigRational] (<= 2048 bits, so
     * mathematically guaranteed |exp| <= 617 << 9999 without needing eager BigDecimal division)
     * or a 64-digit [BigDecimal] fallback with exactness provenance ([isApproximate]).
     */
    private class CalcVal(
        val rational: BigRational?,
        private var cachedDecimal: BigDecimal?,
        val isApproximate: Boolean
    ) {
        val isZero: Boolean
            get() = rational?.isZero ?: (cachedDecimal!!.compareTo(BigDecimal.ZERO) == 0)

        fun toDecimal(): BigDecimal {
            cachedDecimal?.let { return it }
            val converted = rational!!.toBigDecimal(MC)
            cachedDecimal = converted
            return converted
        }

        /**
         * Returns true if converting this value to a 64-digit [BigDecimal] via [toDecimal]
         * introduces or carries any rounding error. Called only on the rare fallback path.
         */
        fun isDecimalApproximate(): Boolean {
            if (isApproximate) return true
            val r = rational ?: return false
            if (r.isZero) return false
            val dec = toDecimal()
            return if (r.den == BigInteger.ONE) {
                dec.compareTo(BigDecimal(r.num)) != 0
            } else {
                dec.multiply(BigDecimal(r.den)).compareTo(BigDecimal(r.num)) != 0
            }
        }

        fun negate(): CalcVal = CalcVal(
            rational = rational?.negate(),
            cachedDecimal = cachedDecimal?.let {
                if (it.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO else it.negate()
            },
            isApproximate = isApproximate
        )

        companion object {
            val ZERO = CalcVal(BigRational.ZERO, BigDecimal.ZERO, isApproximate = false)
            fun ofRational(r: BigRational): CalcVal =
                if (r.isZero) ZERO else CalcVal(r, null, isApproximate = false)
            fun ofDecimal(d: BigDecimal, isApproximate: Boolean): CalcVal =
                if (d.compareTo(BigDecimal.ZERO) == 0) ZERO else CalcVal(null, d, isApproximate = isApproximate)
        }
    }

    private fun addVals(a: CalcVal, b: CalcVal): CalcVal {
        if (a.isZero) return b
        if (b.isZero) return a
        val r = if (a.rational != null && b.rational != null) a.rational.add(b.rational) else null
        if (r != null) return CalcVal.ofRational(r)
        return addOrSubFallback(a, b, isSub = false)
    }

    private fun subVals(a: CalcVal, b: CalcVal): CalcVal {
        if (b.isZero) return a
        if (a.isZero) return b.negate()
        val r = if (a.rational != null && b.rational != null) a.rational.subtract(b.rational) else null
        if (r != null) return CalcVal.ofRational(r)
        return addOrSubFallback(a, b, isSub = true)
    }

    private fun addOrSubFallback(a: CalcVal, b: CalcVal, isSub: Boolean): CalcVal {
        val da = a.toDecimal()
        val db = b.toDecimal()
        val eitherApprox = a.isDecimalApproximate() || b.isDecimalApproximate()
        val raw = if (isSub) da.subtract(db, MC) else da.add(db, MC)
        val snapped = snapCancellationNoise(da, db, raw, eitherApprox)
        checkFiniteBounds(snapped)
        val resultApprox = when {
            snapped.compareTo(BigDecimal.ZERO) == 0 -> false
            eitherApprox -> true
            else -> {
                val cleanA = da.stripTrailingZeros()
                val cleanB = db.stripTrailingZeros()
                val expA = NumberFormatter.scientificExponent(cleanA)
                val expB = NumberFormatter.scientificExponent(cleanB)
                val span = maxOf(expA, expB) - minOf(expA - cleanA.precision() + 1L, expB - cleanB.precision() + 1L) + 1L
                when {
                    span <= MC.precision.toLong() -> false
                    span <= MC.precision.toLong() + 2L -> {
                        val exact = if (isSub) cleanA.subtract(cleanB) else cleanA.add(cleanB)
                        exact.stripTrailingZeros().precision() > MC.precision
                    }
                    else -> true
                }
            }
        }
        return CalcVal.ofDecimal(snapped, isApproximate = resultApprox)
    }

    private fun mulVals(a: CalcVal, b: CalcVal): CalcVal {
        if (a.isZero || b.isZero) return CalcVal.ZERO
        val r = if (a.rational != null && b.rational != null) a.rational.multiply(b.rational) else null
        if (r != null) return CalcVal.ofRational(r)
        val da = a.toDecimal()
        val db = b.toDecimal()
        val dec = da.multiply(db, MC)
        checkFiniteBounds(dec)
        val approx = if (a.isDecimalApproximate() || b.isDecimalApproximate()) {
            true
        } else {
            val cleanA = da.stripTrailingZeros()
            val cleanB = db.stripTrailingZeros()
            when {
                cleanA.precision() + cleanB.precision() <= MC.precision -> false
                cleanA.precision() <= MC.precision && cleanB.precision() <= MC.precision -> {
                    cleanA.multiply(cleanB).stripTrailingZeros().precision() > MC.precision
                }
                else -> true
            }
        }
        return CalcVal.ofDecimal(dec, isApproximate = approx)
    }

    private fun divVals(a: CalcVal, b: CalcVal): CalcVal {
        if (b.isZero) throw DivideByZeroException()
        if (a.isZero) return CalcVal.ZERO
        val r = if (a.rational != null && b.rational != null) a.rational.divide(b.rational) else null
        if (r != null) return CalcVal.ofRational(r)
        val da = a.toDecimal()
        val db = b.toDecimal()
        val dec = da.divide(db, MC)
        checkFiniteBounds(dec)
        val approx = if (a.isDecimalApproximate() || b.isDecimalApproximate()) {
            true
        } else {
            val cleanA = da.stripTrailingZeros()
            val cleanB = db.stripTrailingZeros()
            if (cleanA.precision() <= MC.precision && cleanB.precision() <= MC.precision) {
                dec.multiply(cleanB).compareTo(cleanA) != 0
            } else {
                true
            }
        }
        return CalcVal.ofDecimal(dec, isApproximate = approx)
    }

    private fun divByHundredVal(a: CalcVal): CalcVal {
        if (a.isZero) return CalcVal.ZERO
        val r = a.rational?.divideByHundred()
        if (r != null) return CalcVal.ofRational(r)
        // Exact O(1) base-10 exponent shift: introduces zero rounding error
        val dec = a.toDecimal().scaleByPowerOfTen(-2)
        checkFiniteBounds(dec)
        return CalcVal.ofDecimal(dec, isApproximate = a.isDecimalApproximate())
    }

    private fun snapCancellationNoise(
        a: BigDecimal,
        b: BigDecimal,
        result: BigDecimal,
        eitherApproximate: Boolean
    ): BigDecimal {
        if (!eitherApproximate ||
            result.compareTo(BigDecimal.ZERO) == 0 ||
            a.compareTo(BigDecimal.ZERO) == 0 ||
            b.compareTo(BigDecimal.ZERO) == 0
        ) {
            return result
        }
        val maxInputExp = maxOf(
            NumberFormatter.scientificExponent(a),
            NumberFormatter.scientificExponent(b)
        )
        val resultExp = NumberFormatter.scientificExponent(result)
        return if (maxInputExp - resultExp >= CANCELLATION_GUARD_EXP_DIFF) {
            BigDecimal.ZERO
        } else {
            result
        }
    }

    private sealed class CalcItem {
        data class Num(val value: CalcVal) : CalcItem()
        data class Op(val op: MathOp) : CalcItem()
        data class Paren(val isOpen: Boolean) : CalcItem()
        data class Func(val func: MathFunc) : CalcItem()
    }

    private fun prepareTokens(tokens: List<ExprToken>, allowIncompletePreview: Boolean): List<CalcItem> {
        val raw = mutableListOf<CalcItem>()

        tokens.forEachIndexed { index, token ->
            when (token) {
                is ExprToken.NumberToken -> {
                    val tokenRational = token.exactRational
                    if (tokenRational != null) {
                        raw.add(CalcItem.Num(CalcVal.ofRational(tokenRational)))
                        return@forEachIndexed
                    }
                    val parsedBd = if (token.exactValue == null) {
                        cleanIncompleteNumber(token.rawValue)?.toBigDecimalOrNull()
                    } else {
                        null
                    }
                    val bdRaw = token.exactValue ?: parsedBd
                    if (bdRaw == null) {
                        if (allowIncompletePreview && index == tokens.lastIndex) {
                            return@forEachIndexed
                        }
                        throw MathSyntaxException("Eksik değer")
                    }
                    if (bdRaw.compareTo(BigDecimal.ZERO) == 0) {
                        raw.add(CalcItem.Num(CalcVal.ZERO))
                        return@forEachIndexed
                    }
                    checkFiniteBounds(bdRaw)
                    val rational = if (!token.isApproximate) BigRational.fromBigDecimalOrNull(bdRaw) else null
                    val calcVal = if (rational != null) {
                        CalcVal(rational = rational, cachedDecimal = bdRaw, isApproximate = false)
                    } else {
                        CalcVal.ofDecimal(bdRaw, isApproximate = token.isApproximate)
                    }
                    raw.add(CalcItem.Num(calcVal))
                }
                is ExprToken.OperatorToken -> raw.add(CalcItem.Op(token.op))
                is ExprToken.ParenToken -> raw.add(CalcItem.Paren(token.isOpen))
                is ExprToken.FunctionToken -> raw.add(CalcItem.Func(token.func))
                is ExprToken.ConstantToken -> {
                    val bd = when (token.constant) {
                        MathConst.PI -> PI_BD
                        MathConst.E -> E_BD
                    }
                    raw.add(CalcItem.Num(CalcVal.ofDecimal(bd, isApproximate = true)))
                }
            }
        }

        if (allowIncompletePreview) {
            // Trim trailing binary/unary operators, empty open parentheses, and trailing prefix functions
            while (raw.isNotEmpty()) {
                val last = raw.last()
                val shouldTrim = (last is CalcItem.Op && !last.op.isPostfix) ||
                    (last is CalcItem.Paren && last.isOpen) ||
                    last is CalcItem.Func
                if (shouldTrim) {
                    raw.removeAt(raw.lastIndex)
                } else {
                    break
                }
            }
        }

        if (raw.isEmpty()) return emptyList()

        // Insert implicit multiplication where mathematically unambiguous:
        // ValueEnd -> (Num, ')', postfix op) followed by ValueStart -> (Num, '(', Func)
        val withImplicitMul = mutableListOf<CalcItem>()
        for (item in raw) {
            if (withImplicitMul.isNotEmpty()) {
                val prev = withImplicitMul.last()
                val prevIsValueEnd = prev is CalcItem.Num ||
                    (prev is CalcItem.Paren && !prev.isOpen) ||
                    (prev is CalcItem.Op && prev.op.isPostfix)
                val currIsValueStart = item is CalcItem.Num ||
                    (item is CalcItem.Paren && item.isOpen) ||
                    item is CalcItem.Func
                if (prevIsValueEnd && currIsValueStart) {
                    withImplicitMul.add(CalcItem.Op(MathOp.MUL))
                }
            }
            withImplicitMul.add(item)
        }

        // Auto-close unmatched open parens (tracking max nesting depth)
        var openBalance = 0
        var maxDepth = 0
        for (item in withImplicitMul) {
            if (item is CalcItem.Paren) {
                if (item.isOpen) {
                    openBalance++
                    if (openBalance > maxDepth) maxDepth = openBalance
                } else {
                    openBalance--
                    if (openBalance < 0) {
                        throw MathSyntaxException("Hatalı parantez")
                    }
                }
            }
        }
        if (maxDepth > MAX_PAREN_DEPTH) {
            throw MathSyntaxException("Çok fazla iç içe parantez")
        }
        if (openBalance > 0) {
            repeat(openBalance) {
                withImplicitMul.add(CalcItem.Paren(isOpen = false))
            }
        }

        return withImplicitMul
    }

    private fun cleanIncompleteNumber(raw: String): String? {
        val trimmed = raw.trim().replace('−', '-')
        if (trimmed.isEmpty() || trimmed == "-" || trimmed == "+" || trimmed == "." || trimmed == "-.") {
            return null
        }
        return if (trimmed.endsWith(".")) trimmed.dropLast(1) else trimmed
    }

    private fun checkFiniteBounds(value: BigDecimal) {
        if (!NumberFormatter.isWithinExponentBounds(value)) {
            throw OverflowException()
        }
    }

    // --- Scientific & High-Precision Mathematical Operations ---

    private fun fromDoubleSafe(d: Double, snapNearZero: Boolean = false, snapNearInt: Boolean = false): CalcVal {
        if (d.isNaN()) throw DomainException()
        if (d.isInfinite()) throw OverflowException()
        if (d == 0.0) return CalcVal.ZERO
        if (snapNearZero && abs(d) < 1e-14) return CalcVal.ZERO
        if (snapNearInt && abs(d) < 1e14) {
            val rounded = d.roundToLong()
            // Only snap to non-zero integers so genuine tiny values like 1E-13 are never zeroed
            if (rounded != 0L && abs(d - rounded.toDouble()) < 1e-12) {
                return CalcVal.ofRational(BigRational.of(BigInteger.valueOf(rounded), BigInteger.ONE)!!)
            }
        }
        val bd = BigDecimal.valueOf(d)
        checkFiniteBounds(bd)
        return CalcVal.ofDecimal(bd, isApproximate = true)
    }

    /**
     * Overflow/underflow-free natural logarithm for any positive [BigDecimal] across 10^(-9999)..10^(+9999)
     * via `x = m * 10^k` (`m in [1, 10)`): `ln(x) = ln(m) + k * ln(10)`.
     */
    private fun lnPositiveDouble(bd: BigDecimal): Double {
        val k = NumberFormatter.scientificExponent(bd)
        val m = bd.scaleByPowerOfTen((-k).toInt()).toDouble()
        return ln(m) + k.toDouble() * LN_10
    }

    /**
     * Overflow/underflow-free base-10 logarithm for any positive [BigDecimal] across 10^(-9999)..10^(+9999).
     */
    private fun log10PositiveDouble(bd: BigDecimal): Double {
        val k = NumberFormatter.scientificExponent(bd)
        val m = bd.scaleByPowerOfTen((-k).toInt()).toDouble()
        return log10(m) + k.toDouble()
    }

    /**
     * Overflow/underflow-free `10^y` supporting the full `|exp| <= 9999` range by splitting `y = k + f`
     * with integer `k` and fractional `f in [0, 1)`.
     */
    private fun pow10RealVal(y: Double, snapNearInt: Boolean = false): CalcVal {
        if (y.isNaN()) throw DomainException()
        if (y.isInfinite()) {
            if (y > 0.0) throw OverflowException() else return CalcVal.ZERO
        }
        if (y > 9999.999) throw OverflowException()
        if (y < -9999.999) return CalcVal.ZERO
        if (abs(y) <= 300.0) {
            return fromDoubleSafe(10.0.pow(y), snapNearZero = false, snapNearInt = snapNearInt)
        }
        val k = kotlin.math.floor(y).toInt()
        val f = y - k.toDouble()
        val mantissa = 10.0.pow(f)
        val res = BigDecimal.valueOf(mantissa).scaleByPowerOfTen(k)
        checkFiniteBounds(res)
        return CalcVal.ofDecimal(res, isApproximate = true)
    }

    /**
     * Exact integer-power exponentiation on [BigRational] when numerator & denominator stay <= 2048 bits.
     */
    private fun powRationalExactOrNull(r: BigRational, expInt: Int): BigRational? {
        if (expInt == 0) return BigRational.ONE
        if (r.isZero) {
            if (expInt < 0) throw DivideByZeroException()
            return BigRational.ZERO
        }
        val baseNum = if (expInt < 0) r.den else r.num
        val baseDen = if (expInt < 0) r.num else r.den
        val absExp = abs(expInt)
        // Quick bit-length bound before allocating large BigIntegers
        val maxBits = maxOf(baseNum.abs().bitLength(), baseDen.abs().bitLength()).toLong() * absExp.toLong()
        if (maxBits > 2048L) return null
        val pNum = baseNum.pow(absExp)
        val pDen = baseDen.pow(absExp)
        return BigRational.of(pNum, pDen)
    }

    /**
     * Returns `k` if [bd] is an exact integer power of 2 (`2^k`, positive or negative `k`), else `null`.
     */
    private fun exactPowerOfTwoExponentOrNull(bd: BigDecimal): Long? {
        val clean = bd.stripTrailingZeros()
        if (clean.compareTo(BigDecimal.ZERO) <= 0) return null
        val scale = clean.scale()
        return if (scale <= 0) {
            val intVal = try { clean.toBigIntegerExact() } catch (_: ArithmeticException) { return null }
            if (intVal.signum() <= 0 || intVal.bitCount() != 1) null else (intVal.bitLength() - 1).toLong()
        } else {
            // 2^(-k) = 5^k / 10^k -> scale == k and unscaled == 5^k
            if (scale > 2000) return null
            val expected = BigInteger.valueOf(5L).pow(scale)
            if (clean.unscaledValue() == expected) -scale.toLong() else null
        }
    }

    private fun exactIntOrNull(v: CalcVal, maxAbs: Long = 10000L): Long? {
        val r = v.rational
        if (r != null) {
            if (r.den != BigInteger.ONE) return null
            if (r.num.abs() > BigInteger.valueOf(maxAbs)) return null
            return r.num.toLong()
        }
        val bd = v.toDecimal().stripTrailingZeros()
        if (bd.scale() > 0) return null
        return try {
            val l = bd.longValueExact()
            if (abs(l) <= maxAbs) l else null
        } catch (_: ArithmeticException) {
            null
        }
    }

    private fun modVals(a: CalcVal, b: CalcVal): CalcVal {
        if (b.isZero) throw DivideByZeroException()
        if (a.isZero) return CalcVal.ZERO
        // 1. Exact BigRational modulo: (p/q) mod (r/s) = ((p*s) rem (r*q)) / (q*s)
        val ra = a.rational
        val rb = b.rational
        if (ra != null && rb != null) {
            val ps = ra.num.multiply(rb.den)
            val rq = rb.num.multiply(ra.den)
            val remNum = ps.remainder(rq)
            if (remNum.signum() == 0) return CalcVal.ZERO
            val qs = ra.den.multiply(rb.den)
            val exactRat = BigRational.of(remNum, qs)
            if (exactRat != null) return CalcVal.ofRational(exactRat)
        }
        val da = a.toDecimal()
        val db = b.toDecimal()
        // 2. Exact integer BigDecimal modulo even when quotient exceeds 64 digits (e.g. 1E100 mod 7 = 4)
        val cleanA = da.stripTrailingZeros()
        val cleanB = db.stripTrailingZeros()
        if (cleanA.scale() <= 0 && cleanB.scale() <= 0 &&
            NumberFormatter.scientificExponent(cleanA) <= 2000L &&
            NumberFormatter.scientificExponent(cleanB) <= 2000L
        ) {
            val ia = cleanA.toBigIntegerExact()
            val ib = cleanB.toBigIntegerExact()
            val remInt = ia.remainder(ib)
            val remBd = BigDecimal(remInt)
            checkFiniteBounds(remBd)
            val r = BigRational.fromBigDecimalOrNull(remBd)
            return if (r != null) CalcVal.ofRational(r) else CalcVal.ofDecimal(remBd, isApproximate = false)
        }
        val rem = da.remainder(db, MC)
        checkFiniteBounds(rem)
        val r = if (!a.isDecimalApproximate() && !b.isDecimalApproximate()) {
            BigRational.fromBigDecimalOrNull(rem)
        } else null
        return if (r != null) CalcVal.ofRational(r) else CalcVal.ofDecimal(rem, isApproximate = true)
    }

    private fun reciprocalVal(v: CalcVal): CalcVal {
        if (v.isZero) throw DivideByZeroException()
        return divVals(CalcVal.ofRational(BigRational.ONE), v)
    }

    private fun squareVal(v: CalcVal): CalcVal = mulVals(v, v)

    private fun cubeVal(v: CalcVal): CalcVal = mulVals(mulVals(v, v), v)

    private fun absVal(v: CalcVal): CalcVal {
        val r = v.rational
        if (r != null) return CalcVal.ofRational(r.abs())
        return CalcVal.ofDecimal(v.toDecimal().abs(), isApproximate = v.isApproximate)
    }

    private fun floorVal(v: CalcVal): CalcVal {
        val floored = v.toDecimal().setScale(0, RoundingMode.FLOOR)
        checkFiniteBounds(floored)
        val r = BigRational.fromBigDecimalOrNull(floored)
        return if (r != null) CalcVal.ofRational(r) else CalcVal.ofDecimal(floored, isApproximate = false)
    }

    private fun sqrtBigDecimal64(x: BigDecimal): BigDecimal {
        val cmp = x.compareTo(BigDecimal.ZERO)
        if (cmp < 0) throw OutOfDomainException()
        if (cmp == 0) return BigDecimal.ZERO
        val dbl = x.toDouble()
        var guess = if (dbl.isFinite() && dbl > 0.0) {
            BigDecimal.valueOf(kotlin.math.sqrt(dbl))
        } else {
            val exp = NumberFormatter.scientificExponent(x)
            BigDecimal.ONE.scaleByPowerOfTen((exp / 2L).toInt())
        }
        val two = BigDecimal.valueOf(2L)
        repeat(10) {
            val next = guess.add(x.divide(guess, MC), MC).divide(two, MC)
            if (next.compareTo(guess) == 0) return next
            guess = next
        }
        return guess
    }

    private fun sqrtVal(v: CalcVal): CalcVal {
        val bd = v.toDecimal()
        val cmp = bd.compareTo(BigDecimal.ZERO)
        if (cmp < 0) throw OutOfDomainException()
        if (cmp == 0) return CalcVal.ZERO
        val res = sqrtBigDecimal64(bd)
        checkFiniteBounds(res)
        // Check if exact square (e.g. sqrt(9) = 3, sqrt(0.25) = 0.5)
        val clean = res.stripTrailingZeros()
        if (!v.isDecimalApproximate() && clean.precision() <= 32 && clean.multiply(clean).compareTo(bd) == 0) {
            val r = BigRational.fromBigDecimalOrNull(clean)
            if (r != null) return CalcVal.ofRational(r)
            return CalcVal.ofDecimal(clean, isApproximate = false)
        }
        return CalcVal.ofDecimal(res, isApproximate = true)
    }

    private fun cbrtVal(v: CalcVal): CalcVal {
        val bd = v.toDecimal()
        val cmp = bd.compareTo(BigDecimal.ZERO)
        if (cmp == 0) return CalcVal.ZERO
        val negative = cmp < 0
        val ax = bd.abs()
        val dbl = ax.toDouble()
        var guess = if (dbl.isFinite() && dbl > 0.0) {
            BigDecimal.valueOf(dbl.pow(1.0 / 3.0))
        } else {
            val exp = NumberFormatter.scientificExponent(ax)
            BigDecimal.ONE.scaleByPowerOfTen((exp / 3L).toInt())
        }
        val two = BigDecimal.valueOf(2L)
        val three = BigDecimal.valueOf(3L)
        repeat(12) {
            val g2 = guess.multiply(guess, MC)
            val next = two.multiply(guess, MC).add(ax.divide(g2, MC), MC).divide(three, MC)
            if (next.compareTo(guess) == 0) {
                guess = next
                return@repeat
            }
            guess = next
        }
        val signed = if (negative) guess.negate() else guess
        checkFiniteBounds(signed)
        val clean = signed.stripTrailingZeros()
        if (!v.isDecimalApproximate() && clean.precision() <= 24 &&
            clean.multiply(clean).multiply(clean).compareTo(bd) == 0
        ) {
            val r = BigRational.fromBigDecimalOrNull(clean)
            if (r != null) return CalcVal.ofRational(r)
            return CalcVal.ofDecimal(clean, isApproximate = false)
        }
        return CalcVal.ofDecimal(signed, isApproximate = true)
    }

    private fun powIntBigDecimal(base: BigDecimal, expInt: Int): BigDecimal {
        if (expInt == 0) return BigDecimal.ONE
        if (base.compareTo(BigDecimal.ZERO) == 0) {
            if (expInt < 0) throw DivideByZeroException()
            return BigDecimal.ZERO
        }
        val absExp = abs(expInt)
        // Guard against exponent overflow before computing
        val baseExp = NumberFormatter.scientificExponent(base)
        if (abs(baseExp.toDouble() * absExp.toDouble()) > 10200.0) {
            throw OverflowException()
        }
        var acc = BigDecimal.ONE
        var b = base
        var e = absExp
        while (e > 0) {
            if ((e and 1) == 1) {
                acc = acc.multiply(b, MC)
                checkFiniteBounds(acc)
            }
            e = e ushr 1
            if (e > 0) {
                b = b.multiply(b, MC)
                checkFiniteBounds(b)
            }
        }
        return if (expInt < 0) {
            val inv = BigDecimal.ONE.divide(acc, MC)
            checkFiniteBounds(inv)
            inv
        } else {
            acc
        }
    }

    private fun powVals(base: CalcVal, expVal: CalcVal): CalcVal {
        if (expVal.isZero) return CalcVal.ofRational(BigRational.ONE)
        val intExp = exactIntOrNull(expVal, maxAbs = 9999L)
        if (intExp != null) {
            // Preserve 100% exact rational arithmetic for integer powers like (1/3)^2 or 3^(-2)
            val rBase = base.rational
            if (rBase != null) {
                val exactRat = powRationalExactOrNull(rBase, intExp.toInt())
                if (exactRat != null) return CalcVal.ofRational(exactRat)
            }
            val bdBase = base.toDecimal()
            val res = powIntBigDecimal(bdBase, intExp.toInt())
            val approx = base.isDecimalApproximate() || (intExp < 0 && res.scale() > 20)
            val r = if (!approx) BigRational.fromBigDecimalOrNull(res) else null
            return if (r != null) CalcVal.ofRational(r) else CalcVal.ofDecimal(res, isApproximate = approx)
        }
        // High-precision 64-digit routing for exact ±1/2 and ±1/3 exponents (e.g. 2^0.5, 9^(1/2), (-8)^(1/3))
        val rExpExact = expVal.rational
        if (rExpExact != null) {
            if (rExpExact.den == BigInteger.valueOf(2L) && rExpExact.num.abs() == BigInteger.ONE) {
                val root = sqrtVal(base)
                return if (rExpExact.num.signum() < 0) reciprocalVal(root) else root
            }
            if (rExpExact.den == BigInteger.valueOf(3L) && rExpExact.num.abs() == BigInteger.ONE) {
                val root = cbrtVal(base)
                return if (rExpExact.num.signum() < 0) reciprocalVal(root) else root
            }
        }
        val bdBase = base.toDecimal()
        val cmp = bdBase.compareTo(BigDecimal.ZERO)
        val bdExp = expVal.toDecimal()
        if (cmp == 0) {
            if (bdExp.compareTo(BigDecimal.ZERO) < 0) throw DivideByZeroException()
            return CalcVal.ZERO
        }
        // Negative base with rational odd-denominator exponent (e.g. (-8)^(2/3) = 4, (-32)^(1/5) = -2)
        if (cmp < 0) {
            val rExp = expVal.rational
            if (rExp != null && rExp.den.testBit(0)) {
                val mag = powVals(absVal(base), expVal)
                return if (rExp.num.testBit(0)) mag.negate() else mag
            }
            throw OutOfDomainException()
        }
        val dBase = bdBase.toDouble()
        val dExp = bdExp.toDouble()
        if (dBase.isFinite() && dBase > 0.0 && dExp.isFinite()) {
            val direct = dBase.pow(dExp)
            if (direct.isFinite() && (direct != 0.0 || dExp * log10PositiveDouble(bdBase) < -9999.0)) {
                return fromDoubleSafe(direct, snapNearZero = false, snapNearInt = true)
            }
        }
        // Overflow/underflow-free real power via 10^(exp * log10(base)) across 10^(-9999)..10^(+9999)
        if (!dExp.isFinite()) throw OverflowException()
        val log10Res = dExp * log10PositiveDouble(bdBase)
        return pow10RealVal(log10Res, snapNearInt = true)
    }

    private fun nthRootVals(indexVal: CalcVal, radicand: CalcVal): CalcVal {
        if (indexVal.isZero) throw DomainException()
        val intIdx = exactIntOrNull(indexVal, maxAbs = 9999L)
        if (intIdx == 2L) return sqrtVal(radicand)
        if (intIdx == 3L) return cbrtVal(radicand)
        if (intIdx == 1L) return radicand

        val bdX = radicand.toDecimal()
        val cmp = bdX.compareTo(BigDecimal.ZERO)
        if (cmp == 0) {
            if (indexVal.toDecimal().compareTo(BigDecimal.ZERO) < 0) throw DivideByZeroException()
            return CalcVal.ZERO
        }
        if (cmp < 0) {
            if (intIdx != null && (intIdx % 2L != 0L)) {
                val mag = nthRootVals(indexVal, absVal(radicand))
                return mag.negate()
            }
            throw OutOfDomainException()
        }
        val invIndex = reciprocalVal(indexVal)
        return powVals(radicand, invIndex)
    }

    private fun exp10Vals(mantissa: CalcVal, expVal: CalcVal): CalcVal {
        val intExp = exactIntOrNull(expVal, maxAbs = 9999L)
        if (intExp != null) {
            val scaled = mantissa.toDecimal().scaleByPowerOfTen(intExp.toInt())
            checkFiniteBounds(scaled)
            val r = if (!mantissa.isDecimalApproximate()) BigRational.fromBigDecimalOrNull(scaled) else null
            return if (r != null) CalcVal.ofRational(r) else CalcVal.ofDecimal(scaled, isApproximate = mantissa.isDecimalApproximate())
        }
        val p10 = powVals(CalcVal.ofRational(BigRational.of(BigInteger.TEN, BigInteger.ONE)!!), expVal)
        return mulVals(mantissa, p10)
    }

    private fun factorialVal(v: CalcVal): CalcVal {
        val bd = v.toDecimal().stripTrailingZeros()
        if (bd.compareTo(BigDecimal.ZERO) < 0) {
            if (bd.scale() <= 0) throw OutOfDomainException() // negative integers are poles of Gamma
        }
        val intN = exactIntOrNull(v, maxAbs = 3250L)
        if (intN != null) {
            if (intN < 0L) throw OutOfDomainException()
            if (intN > 3248L) throw OverflowException()
            if (intN <= 1L) return CalcVal.ofRational(BigRational.ONE)
            var acc = BigInteger.ONE
            for (k in 2L..intN) {
                acc = acc.multiply(BigInteger.valueOf(k))
            }
            val resBd = BigDecimal(acc)
            checkFiniteBounds(resBd)
            val r = if (acc.bitLength() <= 2048) BigRational.of(acc, BigInteger.ONE) else null
            return if (r != null) CalcVal.ofRational(r) else CalcVal.ofDecimal(resBd, isApproximate = false)
        }
        // Real non-integer factorial via Lanczos Gamma(x + 1)
        val x = bd.toDouble()
        if (!x.isFinite() || x > 170.6) throw OverflowException()
        if (x < -170.5) return CalcVal.ZERO
        val g = lanczosGamma(x + 1.0)
        return fromDoubleSafe(g, snapNearZero = false, snapNearInt = true)
    }

    private fun lanczosGamma(z: Double): Double {
        if (z < 0.5) {
            val s = sin(Math.PI * z)
            if (abs(s) < 1e-15) throw OutOfDomainException()
            return Math.PI / (s * lanczosGamma(1.0 - z))
        }
        val coeffs = doubleArrayOf(
            676.5203681218851, -1259.1392167224028, 771.32342877765313,
            -176.61502916214059, 12.507343278686905, -0.13857109526572012,
            9.9843695780195716e-6, 1.5056327351493116e-7
        )
        val zm1 = z - 1.0
        var sum = 0.99999999999980993
        for (i in coeffs.indices) {
            sum += coeffs[i] / (zm1 + i + 1.0)
        }
        val t = zm1 + 7.5
        return kotlin.math.sqrt(2.0 * Math.PI) * t.pow(zm1 + 0.5) * exp(-t) * sum
    }

    private fun evalFunction(func: MathFunc, arg: CalcVal, angleMode: AngleMode): CalcVal {
        val bd = arg.toDecimal()
        return when (func) {
            MathFunc.SQRT -> sqrtVal(arg)
            MathFunc.CBRT -> cbrtVal(arg)
            MathFunc.ABS -> absVal(arg)
            MathFunc.FLOOR -> floorVal(arg)
            MathFunc.EXP -> {
                if (arg.isZero) return CalcVal.ofRational(BigRational.ONE)
                val d = bd.toDouble()
                if (!d.isFinite()) {
                    if (bd.signum() > 0) throw OverflowException() else return CalcVal.ZERO
                }
                if (d > 23025.85) throw OverflowException()
                if (d < -23025.85) return CalcVal.ZERO
                if (d in -700.0..700.0) {
                    fromDoubleSafe(exp(d), snapNearZero = false)
                } else {
                    pow10RealVal(d * LOG10_E, snapNearInt = false)
                }
            }
            MathFunc.POW10 -> {
                val intK = exactIntOrNull(arg, maxAbs = 9999L)
                if (intK != null) {
                    val res = BigDecimal.ONE.scaleByPowerOfTen(intK.toInt())
                    checkFiniteBounds(res)
                    val r = BigRational.fromBigDecimalOrNull(res)
                    if (r != null) CalcVal.ofRational(r) else CalcVal.ofDecimal(res, isApproximate = false)
                } else {
                    powVals(CalcVal.ofRational(BigRational.of(BigInteger.TEN, BigInteger.ONE)!!), arg)
                }
            }
            MathFunc.POW2 -> {
                powVals(CalcVal.ofRational(BigRational.of(BigInteger.valueOf(2L), BigInteger.ONE)!!), arg)
            }
            MathFunc.LN -> {
                if (bd.compareTo(BigDecimal.ZERO) <= 0) throw OutOfDomainException()
                if (bd.compareTo(BigDecimal.ONE) == 0) return CalcVal.ZERO
                if (bd.subtract(E_BD).abs().compareTo(BigDecimal("1E-14")) < 0) {
                    return CalcVal.ofRational(BigRational.ONE)
                }
                fromDoubleSafe(lnPositiveDouble(bd), snapNearZero = false, snapNearInt = true)
            }
            MathFunc.LOG10 -> {
                if (bd.compareTo(BigDecimal.ZERO) <= 0) throw OutOfDomainException()
                if (bd.compareTo(BigDecimal.ONE) == 0) return CalcVal.ZERO
                // Exact integer power of 10 check (e.g. log(1000) = 3, log(0.01) = -2)
                val clean = bd.stripTrailingZeros()
                if (clean.unscaledValue() == BigInteger.ONE) {
                    return CalcVal.ofRational(BigRational.of(BigInteger.valueOf(-clean.scale().toLong()), BigInteger.ONE)!!)
                }
                fromDoubleSafe(log10PositiveDouble(bd), snapNearZero = false, snapNearInt = true)
            }
            MathFunc.LOG2 -> {
                if (bd.compareTo(BigDecimal.ZERO) <= 0) throw OutOfDomainException()
                if (bd.compareTo(BigDecimal.ONE) == 0) return CalcVal.ZERO
                // Exact integer power of 2 check (e.g. log2(1024) = 10, log2(0.125) = -3, log2(2^500) = 500)
                exactPowerOfTwoExponentOrNull(bd)?.let { exp2 ->
                    return CalcVal.ofRational(BigRational.of(BigInteger.valueOf(exp2), BigInteger.ONE)!!)
                }
                val k = NumberFormatter.scientificExponent(bd)
                val m = bd.scaleByPowerOfTen((-k).toInt()).toDouble()
                fromDoubleSafe(log2(m) + k.toDouble() * LOG2_10, snapNearZero = false, snapNearInt = true)
            }
            MathFunc.SIN -> evalTrig(bd, angleMode, isSin = true, isCos = false)
            MathFunc.COS -> evalTrig(bd, angleMode, isSin = false, isCos = true)
            MathFunc.TAN -> evalTrig(bd, angleMode, isSin = false, isCos = false)
            MathFunc.ASIN -> {
                val d = bd.toDouble()
                if (!d.isFinite() || d < -1.0 || d > 1.0) throw OutOfDomainException()
                if (d == 0.0) return CalcVal.ZERO
                val rad = asin(d)
                val out = if (angleMode == AngleMode.DEG) Math.toDegrees(rad) else rad
                fromDoubleSafe(out, snapNearZero = false, snapNearInt = angleMode == AngleMode.DEG)
            }
            MathFunc.ACOS -> {
                val d = bd.toDouble()
                if (!d.isFinite() || d < -1.0 || d > 1.0) throw OutOfDomainException()
                if (d == 1.0) return CalcVal.ZERO
                val rad = acos(d)
                val out = if (angleMode == AngleMode.DEG) Math.toDegrees(rad) else rad
                fromDoubleSafe(out, snapNearZero = false, snapNearInt = angleMode == AngleMode.DEG)
            }
            MathFunc.ATAN -> {
                if (arg.isZero) return CalcVal.ZERO
                val d = bd.toDouble()
                if (!d.isFinite()) {
                    val sign = if (bd.signum() < 0) -1.0 else 1.0
                    return if (angleMode == AngleMode.DEG) {
                        CalcVal.ofRational(BigRational.of(BigInteger.valueOf((90.0 * sign).toLong()), BigInteger.ONE)!!)
                    } else {
                        CalcVal.ofDecimal(if (sign < 0) HALF_PI_BD.negate() else HALF_PI_BD, isApproximate = true)
                    }
                }
                val rad = atan(d)
                val out = if (angleMode == AngleMode.DEG) Math.toDegrees(rad) else rad
                fromDoubleSafe(out, snapNearZero = false, snapNearInt = angleMode == AngleMode.DEG)
            }
            MathFunc.SINH -> {
                if (arg.isZero) return CalcVal.ZERO
                val d = bd.toDouble()
                if (!d.isFinite() || abs(d) > 23025.85) throw OverflowException()
                if (abs(d) <= 709.0) {
                    fromDoubleSafe(sinh(d), snapNearZero = false)
                } else {
                    val mag = pow10RealVal(abs(d) * LOG10_E - log10(2.0), snapNearInt = false)
                    if (d < 0.0) mag.negate() else mag
                }
            }
            MathFunc.COSH -> {
                if (arg.isZero) return CalcVal.ofRational(BigRational.ONE)
                val d = bd.toDouble()
                if (!d.isFinite() || abs(d) > 23025.85) throw OverflowException()
                if (abs(d) <= 709.0) {
                    fromDoubleSafe(cosh(d), snapNearZero = false)
                } else {
                    pow10RealVal(abs(d) * LOG10_E - log10(2.0), snapNearInt = false)
                }
            }
            MathFunc.TANH -> {
                if (arg.isZero) return CalcVal.ZERO
                val d = bd.toDouble()
                if (!d.isFinite() || abs(d) > 25.0) {
                    return CalcVal.ofRational(if (bd.signum() < 0) BigRational.ONE.negate() else BigRational.ONE)
                }
                fromDoubleSafe(tanh(d), snapNearZero = false)
            }
            MathFunc.ASINH -> {
                if (arg.isZero) return CalcVal.ZERO
                val d = bd.toDouble()
                if (!d.isFinite() || abs(d) > 1e150) {
                    val mag = lnPositiveDouble(bd.abs()) + LN_2
                    return fromDoubleSafe(if (bd.signum() < 0) -mag else mag, snapNearZero = false)
                }
                fromDoubleSafe(asinh(d), snapNearZero = false)
            }
            MathFunc.ACOSH -> {
                val cmp1 = bd.compareTo(BigDecimal.ONE)
                if (cmp1 < 0) throw OutOfDomainException()
                if (cmp1 == 0) return CalcVal.ZERO
                val d = bd.toDouble()
                if (!d.isFinite() || d > 1e150) {
                    return fromDoubleSafe(lnPositiveDouble(bd) + LN_2, snapNearZero = false)
                }
                fromDoubleSafe(acosh(d), snapNearZero = false)
            }
            MathFunc.ATANH -> {
                val d = bd.toDouble()
                if (!d.isFinite() || d <= -1.0 || d >= 1.0) throw OutOfDomainException()
                if (d == 0.0) return CalcVal.ZERO
                fromDoubleSafe(atanh(d), snapNearZero = false)
            }
        }
    }

    private fun reduceDegModulo(bd: BigDecimal, period: BigDecimal, periodInt: Long): BigDecimal {
        val clean = bd.stripTrailingZeros()
        if (clean.scale() <= 0 && NumberFormatter.scientificExponent(clean) in 50L..2000L) {
            var rem = clean.toBigIntegerExact().remainder(BigInteger.valueOf(periodInt))
            if (rem.signum() < 0) rem = rem.add(BigInteger.valueOf(periodInt))
            return BigDecimal(rem)
        }
        if (NumberFormatter.scientificExponent(bd) > 58L) throw DomainException()
        var mod = bd.remainder(period, MC)
        if (mod.compareTo(BigDecimal.ZERO) < 0) mod = mod.add(period)
        return mod
    }

    private fun evalTrig(bd: BigDecimal, angleMode: AngleMode, isSin: Boolean, isCos: Boolean): CalcVal {
        if (angleMode == AngleMode.DEG) {
            if (bd.compareTo(BigDecimal.ZERO) == 0) {
                return if (isCos) CalcVal.ofRational(BigRational.ONE) else CalcVal.ZERO
            }
            // Reduce degrees modulo 360 in exact BigDecimal/BigInteger so sin(360000000) == 0 and sin(1E100) works cleanly
            val mod = reduceDegModulo(bd, BD_360, 360L)
            val dMod = mod.toDouble()
            if (isSin) {
                when {
                    mod.compareTo(BigDecimal.ZERO) == 0 || abs(dMod - 180.0) < 1e-13 || abs(dMod - 360.0) < 1e-13 -> return CalcVal.ZERO
                    abs(dMod - 90.0) < 1e-13 -> return CalcVal.ofRational(BigRational.ONE)
                    abs(dMod - 270.0) < 1e-13 -> return CalcVal.ofRational(BigRational.ONE.negate())
                    abs(dMod - 30.0) < 1e-13 || abs(dMod - 150.0) < 1e-13 -> return CalcVal.ofDecimal(BD_HALF, false)
                    abs(dMod - 210.0) < 1e-13 || abs(dMod - 330.0) < 1e-13 -> return CalcVal.ofDecimal(BD_HALF.negate(), false)
                }
                return fromDoubleSafe(sin(Math.toRadians(dMod)), snapNearZero = false)
            }
            if (isCos) {
                when {
                    mod.compareTo(BigDecimal.ZERO) == 0 || abs(dMod - 360.0) < 1e-13 -> return CalcVal.ofRational(BigRational.ONE)
                    abs(dMod - 90.0) < 1e-13 || abs(dMod - 270.0) < 1e-13 -> return CalcVal.ZERO
                    abs(dMod - 180.0) < 1e-13 -> return CalcVal.ofRational(BigRational.ONE.negate())
                    abs(dMod - 60.0) < 1e-13 || abs(dMod - 300.0) < 1e-13 -> return CalcVal.ofDecimal(BD_HALF, false)
                    abs(dMod - 120.0) < 1e-13 || abs(dMod - 240.0) < 1e-13 -> return CalcVal.ofDecimal(BD_HALF.negate(), false)
                }
                return fromDoubleSafe(cos(Math.toRadians(dMod)), snapNearZero = false)
            }
            // TAN in DEG
            val mod180 = reduceDegModulo(bd, BD_180, 180L)
            val d180 = mod180.toDouble()
            when {
                abs(d180 - 90.0) < 1e-12 -> throw DomainException()
                mod180.compareTo(BigDecimal.ZERO) == 0 || abs(d180 - 180.0) < 1e-13 -> return CalcVal.ZERO
                abs(d180 - 45.0) < 1e-13 -> return CalcVal.ofRational(BigRational.ONE)
                abs(d180 - 135.0) < 1e-13 -> return CalcVal.ofRational(BigRational.ONE.negate())
            }
            return fromDoubleSafe(tan(Math.toRadians(d180)), snapNearZero = false)
        } else {
            // 64-digit BigDecimal radian range reduction modulo 2π:
            // makes sin(π) == 0, cos(π/2) == 0, tan(π/2) == DomainException, sin(1e6*π) == 0 exact
            // while NEVER snapping genuine tiny angles like sin(1e-15) to 0!
            if (bd.compareTo(BigDecimal.ZERO) == 0) {
                return if (isCos) CalcVal.ofRational(BigRational.ONE) else CalcVal.ZERO
            }
            if (NumberFormatter.scientificExponent(bd) > 58L) throw DomainException()
            var rMod = bd.remainder(TWO_PI_BD, MC)
            if (rMod.compareTo(BigDecimal.ZERO) < 0) rMod = rMod.add(TWO_PI_BD, MC)

            val near0 = rMod.abs().compareTo(RAD_SNAP_EPS) < 0 ||
                rMod.subtract(TWO_PI_BD, MC).abs().compareTo(RAD_SNAP_EPS) < 0
            val nearHalfPi = rMod.subtract(HALF_PI_BD, MC).abs().compareTo(RAD_SNAP_EPS) < 0
            val nearPi = rMod.subtract(PI_BD, MC).abs().compareTo(RAD_SNAP_EPS) < 0
            val nearThreeHalfPi = rMod.subtract(THREE_HALF_PI_BD, MC).abs().compareTo(RAD_SNAP_EPS) < 0

            if (isSin) {
                when {
                    near0 || nearPi -> return CalcVal.ZERO
                    nearHalfPi -> return CalcVal.ofRational(BigRational.ONE)
                    nearThreeHalfPi -> return CalcVal.ofRational(BigRational.ONE.negate())
                }
                return fromDoubleSafe(sin(rMod.toDouble()), snapNearZero = false)
            }
            if (isCos) {
                when {
                    near0 -> return CalcVal.ofRational(BigRational.ONE)
                    nearHalfPi || nearThreeHalfPi -> return CalcVal.ZERO
                    nearPi -> return CalcVal.ofRational(BigRational.ONE.negate())
                }
                return fromDoubleSafe(cos(rMod.toDouble()), snapNearZero = false)
            }
            // TAN in RAD
            when {
                nearHalfPi || nearThreeHalfPi -> throw DomainException()
                near0 || nearPi -> return CalcVal.ZERO
            }
            val rad = rMod.toDouble()
            val c = cos(rad)
            if (abs(c) < 1e-15) throw DomainException()
            return fromDoubleSafe(tan(rad), snapNearZero = false)
        }
    }

    private class DivideByZeroException : RuntimeException()
    private class DomainException : RuntimeException()
    private class OutOfDomainException : RuntimeException()
    private class OverflowException : RuntimeException()
    private class MathSyntaxException(msg: String) : RuntimeException(msg)

    private class Parser(
        private val items: List<CalcItem>,
        private val angleMode: AngleMode
    ) {
        private var pos = 0
        private var depth = 0

        fun isAtEnd(): Boolean = pos >= items.size

        private fun peek(): CalcItem? = items.getOrNull(pos)

        private fun consume(): CalcItem = items[pos++]

        private inline fun <T> withDepthGuard(block: () -> T): T {
            depth++
            if (depth > MAX_PARSER_RECURSION) {
                throw MathSyntaxException("Çok fazla iç içe işlem")
            }
            return try {
                block()
            } finally {
                depth--
            }
        }

        /**
         * Additive layer: handles + and −, including smart business percentages:
         * `base + rhs%` => `base + (base × rhs / 100)`
         * `base - rhs%` => `base - (base × rhs / 100)`
         */
        fun parseExpression(): CalcVal {
            var left = parseTerm().value

            while (true) {
                val next = peek()
                if (next is CalcItem.Op && (next.op == MathOp.ADD || next.op == MathOp.SUB)) {
                    consume()
                    val rightTerm = parseTerm()
                    val delta = if (rightTerm.isRelativePercent) {
                        mulVals(left, rightTerm.value)
                    } else {
                        rightTerm.value
                    }
                    left = if (next.op == MathOp.ADD) {
                        addVals(left, delta)
                    } else {
                        subVals(left, delta)
                    }
                } else {
                    break
                }
            }
            return left
        }

        private data class TermResult(val value: CalcVal, val isRelativePercent: Boolean)

        /**
         * Multiplicative layer: handles ×, ÷, and mod.
         */
        private fun parseTerm(): TermResult {
            val first = parseUnary()
            var acc = first.value
            var chainedMulDiv = false

            while (true) {
                val next = peek()
                if (next is CalcItem.Op && (next.op == MathOp.MUL || next.op == MathOp.DIV || next.op == MathOp.MOD)) {
                    chainedMulDiv = true
                    consume()
                    val right = parseUnary()
                    acc = when (next.op) {
                        MathOp.MUL -> mulVals(acc, right.value)
                        MathOp.DIV -> divVals(acc, right.value)
                        else -> modVals(acc, right.value)
                    }
                } else {
                    break
                }
            }

            return TermResult(
                value = acc,
                isRelativePercent = first.hadPercent && !chainedMulDiv
            )
        }

        private data class FactorResult(val value: CalcVal, val hadPercent: Boolean)

        /**
         * Unary prefix layer: handles + and −.
         * Binds looser than exponentiation (`-2^2 = -4`, matching Casio/standard algebra).
         */
        private fun parseUnary(): FactorResult {
            val next = peek() ?: throw MathSyntaxException("Eksik değer")
            if (next is CalcItem.Op && (next.op == MathOp.ADD || next.op == MathOp.SUB)) {
                consume()
                val inner = withDepthGuard { parseUnary() }
                val signed = if (next.op == MathOp.SUB) inner.value.negate() else inner.value
                return FactorResult(signed, inner.hadPercent)
            }
            return parsePower()
        }

        /**
         * Exponentiation / Nth-root / Scientific EE layer (right-associative: `2^3^2 = 512`, `2^-3 = 0.125`).
         */
        private fun parsePower(): FactorResult {
            val base = parsePostfix()
            val next = peek()
            if (next is CalcItem.Op && (next.op == MathOp.POW || next.op == MathOp.NTH_ROOT || next.op == MathOp.EXP10)) {
                consume()
                val rhs = withDepthGuard { parseUnary() } // allows negative exponents like 2^-3 and right-assoc 2^3^2
                val computed = when (next.op) {
                    MathOp.POW -> powVals(base.value, rhs.value)
                    MathOp.NTH_ROOT -> nthRootVals(base.value, rhs.value)
                    else -> exp10Vals(base.value, rhs.value)
                }
                return FactorResult(computed, hadPercent = false)
            }
            return base
        }

        /**
         * Postfix unary layer: handles chainable `%`, `!`, `²`, `³`, `⁻¹`.
         */
        private fun parsePostfix(): FactorResult {
            var value = parsePrimary()
            var hadPercent = false

            while (true) {
                val next = peek()
                if (next is CalcItem.Op && next.op.isPostfix) {
                    consume()
                    value = when (next.op) {
                        MathOp.PERCENT -> {
                            hadPercent = true
                            divByHundredVal(value)
                        }
                        MathOp.FACTORIAL -> {
                            hadPercent = false
                            factorialVal(value)
                        }
                        MathOp.SQUARE -> {
                            hadPercent = false
                            squareVal(value)
                        }
                        MathOp.CUBE -> {
                            hadPercent = false
                            cubeVal(value)
                        }
                        MathOp.RECIPROCAL -> {
                            hadPercent = false
                            reciprocalVal(value)
                        }
                        else -> value
                    }
                } else {
                    break
                }
            }
            return FactorResult(value, hadPercent)
        }

        /**
         * Primary layer: numbers, constants, parenthesized groups, and prefix functions (`sin(x)`, `√x`, etc.).
         */
        private fun parsePrimary(): CalcVal {
            val next = peek() ?: throw MathSyntaxException("Eksik değer")
            return when (next) {
                is CalcItem.Num -> {
                    consume()
                    next.value
                }
                is CalcItem.Paren -> {
                    if (!next.isOpen) throw MathSyntaxException("Hatalı parantez")
                    consume()
                    val inner = withDepthGuard { parseExpression() }
                    val closing = peek()
                    if (closing !is CalcItem.Paren || closing.isOpen) {
                        throw MathSyntaxException("Parantez kapatılmadı")
                    }
                    consume()
                    inner
                }
                is CalcItem.Func -> {
                    consume()
                    val argVal = if (peek() is CalcItem.Paren && (peek() as CalcItem.Paren).isOpen) {
                        consume()
                        val inner = withDepthGuard { parseExpression() }
                        val closing = peek()
                        if (closing !is CalcItem.Paren || closing.isOpen) {
                            throw MathSyntaxException("Parantez kapatılmadı")
                        }
                        consume()
                        inner
                    } else {
                        // Also supports shorthand like √9 or sin 30 without parens
                        withDepthGuard { parseUnary().value }
                    }
                    evalFunction(next.func, argVal, angleMode)
                }
                else -> throw MathSyntaxException("Beklenmeyen işlem")
            }
        }
    }
}
