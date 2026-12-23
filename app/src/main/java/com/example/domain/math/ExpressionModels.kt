package com.example.domain.math

import androidx.compose.runtime.Immutable
import java.math.BigDecimal

enum class AngleMode {
    DEG,
    RAD
}

enum class KeypadMode {
    STANDARD,
    SCIENTIFIC
}

enum class MathOp(
    val symbol: String,
    val isPostfix: Boolean = false
) {
    ADD("+"),
    SUB("−"),
    MUL("×"),
    DIV("÷"),
    PERCENT("%", isPostfix = true),
    MOD("mod"),
    POW("^"),
    NTH_ROOT("ʸ√"),
    EXP10("E"),
    FACTORIAL("!", isPostfix = true),
    SQUARE("²", isPostfix = true),
    CUBE("³", isPostfix = true),
    RECIPROCAL("⁻¹", isPostfix = true);

    val usesSecondMode: Boolean
        get() = this == CUBE || this == NTH_ROOT

    companion object {
        fun fromSymbol(symbol: String): MathOp? = when (symbol) {
            "+" -> ADD
            "-", "−" -> SUB
            "*", "×", "x", "X" -> MUL
            "/", "÷" -> DIV
            "%" -> PERCENT
            "mod", "MOD" -> MOD
            "^" -> POW
            "ʸ√" -> NTH_ROOT
            "E", "EE" -> EXP10
            "!" -> FACTORIAL
            "²" -> SQUARE
            "³" -> CUBE
            "⁻¹" -> RECIPROCAL
            else -> null
        }

        fun fromName(name: String): MathOp? = when (name) {
            "ADD" -> ADD
            "SUB" -> SUB
            "MUL" -> MUL
            "DIV" -> DIV
            "PERCENT" -> PERCENT
            "MOD" -> MOD
            "POW" -> POW
            "NTH_ROOT" -> NTH_ROOT
            "EXP10" -> EXP10
            "FACTORIAL" -> FACTORIAL
            "SQUARE" -> SQUARE
            "CUBE" -> CUBE
            "RECIPROCAL" -> RECIPROCAL
            else -> null
        }
    }
}

enum class MathFunc(val symbol: String) {
    SQRT("√"),
    CBRT("³√"),
    SIN("sin"),
    COS("cos"),
    TAN("tan"),
    ASIN("sin⁻¹"),
    ACOS("cos⁻¹"),
    ATAN("tan⁻¹"),
    SINH("sinh"),
    COSH("cosh"),
    TANH("tanh"),
    ASINH("sinh⁻¹"),
    ACOSH("cosh⁻¹"),
    ATANH("tanh⁻¹"),
    LN("ln"),
    LOG10("log"),
    LOG2("log₂"),
    ABS("abs"),
    FLOOR("⌊"),
    EXP("e^"),
    POW10("10^"),
    POW2("2^");

    val usesSecondMode: Boolean
        get() = when (this) {
            CBRT, ASIN, ACOS, ATAN, ASINH, ACOSH, ATANH, EXP, POW10, FLOOR, LOG2, POW2 -> true
            else -> false
        }

    val usesHypMode: Boolean
        get() = when (this) {
            SINH, COSH, TANH, ASINH, ACOSH, ATANH -> true
            else -> false
        }

    companion object {
        fun fromName(name: String): MathFunc? = when (name) {
            "SQRT" -> SQRT
            "CBRT" -> CBRT
            "SIN" -> SIN
            "COS" -> COS
            "TAN" -> TAN
            "ASIN" -> ASIN
            "ACOS" -> ACOS
            "ATAN" -> ATAN
            "SINH" -> SINH
            "COSH" -> COSH
            "TANH" -> TANH
            "ASINH" -> ASINH
            "ACOSH" -> ACOSH
            "ATANH" -> ATANH
            "LN" -> LN
            "LOG10" -> LOG10
            "LOG2" -> LOG2
            "ABS" -> ABS
            "FLOOR" -> FLOOR
            "EXP" -> EXP
            "POW10" -> POW10
            "POW2" -> POW2
            else -> null
        }
    }
}

enum class MathConst(val symbol: String) {
    PI("π"),
    E("e");

    companion object {
        fun fromName(name: String): MathConst? = when (name) {
            "PI" -> PI
            "E" -> E
            else -> null
        }
    }
}

/**
 * Structured expression token model.
 * CRITICAL INVARIANT: NumberToken.rawValue ALWAYS stores pure canonical decimal notation
 * (digits 0-9, optional leading '-', optional '.' decimal separator, NEVER thousands separators or commas).
 */
@Immutable
sealed class ExprToken {
    abstract val id: Long

    @Immutable
    data class NumberToken(
        override val id: Long,
        val rawValue: String,
        val label: String = "",
        val detailNote: String = "",
        val exactValue: BigDecimal? = null,
        val exactRational: BigRational? = null,
        val isApproximate: Boolean = false,
        val categoryId: String = "",
        val isUserOverridden: Boolean = false
    ) : ExprToken()

    @Immutable
    data class OperatorToken(
        override val id: Long,
        val op: MathOp
    ) : ExprToken()

    @Immutable
    data class ParenToken(
        override val id: Long,
        val isOpen: Boolean
    ) : ExprToken()

    @Immutable
    data class FunctionToken(
        override val id: Long,
        val func: MathFunc
    ) : ExprToken()

    @Immutable
    data class ConstantToken(
        override val id: Long,
        val constant: MathConst
    ) : ExprToken()
}

enum class MathErrorCode {
    DIVIDE_BY_ZERO,
    OVERFLOW,
    DOMAIN_ERROR,
    OUT_OF_DOMAIN,
    INVALID_EXPRESSION,
    MISSING_VALUE,
    INVALID_PARENTHESIS,
    TOO_MANY_NESTED_PARENS,
    TOO_DEEP_NESTING,
    UNCLOSED_PARENTHESIS,
    UNEXPECTED_OPERATOR
}

@Immutable
sealed class EvalResult {
    @Immutable
    data object Empty : EvalResult()

    @Immutable
    data class Success(
        val value: BigDecimal,
        val canonical: String,
        val formatted: String,
        val exactRational: BigRational? = null,
        val isApproximate: Boolean = false
    ) : EvalResult()

    @Immutable
    data class Error(
        val message: String,
        val code: MathErrorCode = codeForMessage(message)
    ) : EvalResult() {
        companion object {
            fun codeForMessage(message: String): MathErrorCode = when (message) {
                "Sıfıra bölünemez" -> MathErrorCode.DIVIDE_BY_ZERO
                "Sayı sınırı aşıldı" -> MathErrorCode.OVERFLOW
                "Tanımsız işlem" -> MathErrorCode.DOMAIN_ERROR
                "Tanım aralığı dışı" -> MathErrorCode.OUT_OF_DOMAIN
                "Eksik değer" -> MathErrorCode.MISSING_VALUE
                "Hatalı parantez" -> MathErrorCode.INVALID_PARENTHESIS
                "Çok fazla iç içe parantez" -> MathErrorCode.TOO_MANY_NESTED_PARENS
                "Çok fazla iç içe işlem" -> MathErrorCode.TOO_DEEP_NESTING
                "Parantez kapatılmadı" -> MathErrorCode.UNCLOSED_PARENTHESIS
                "Beklenmeyen işlem" -> MathErrorCode.UNEXPECTED_OPERATOR
                else -> MathErrorCode.INVALID_EXPRESSION
            }
        }
    }
}

enum class DisplayLayoutMode {
    SMART_FLOW,
    LEDGER_LIST
}
