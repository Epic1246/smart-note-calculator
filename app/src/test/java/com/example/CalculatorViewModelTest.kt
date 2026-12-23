package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.domain.math.AngleMode
import com.example.domain.math.EvalResult
import com.example.domain.math.ExprToken
import com.example.domain.math.KeypadMode
import com.example.domain.math.MathConst
import com.example.domain.math.MathErrorCode
import com.example.domain.math.MathFunc
import com.example.domain.math.MathOp
import com.example.ui.viewmodel.CalculatorViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CalculatorViewModelTest {

    private fun createViewModel(): CalculatorViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        return CalculatorViewModel(app)
    }

    @Test
    fun clearAllPreservesRadModeAndHandlesAnsMemory() {
        val vm = createViewModel()
        vm.setKeypadMode(KeypadMode.SCIENTIFIC)
        vm.toggleAngleMode()
        assertEquals(AngleMode.RAD, vm.uiState.value.angleMode)

        // cos(π) = -1 in RAD
        vm.onScientificFunction(MathFunc.COS)
        vm.onConstant(MathConst.PI)
        vm.onEquals()
        assertEquals("-1", (vm.uiState.value.liveResult as EvalResult.Success).canonical)
        assertTrue(vm.uiState.value.hasAnsMemory)

        // Pressing C on non-empty screen clears tokens, preserves RAD AND preserves Ans memory
        vm.onClearAll()
        assertTrue(vm.uiState.value.tokens.isEmpty())
        assertEquals(AngleMode.RAD, vm.uiState.value.angleMode)
        assertTrue(vm.uiState.value.hasAnsMemory)

        vm.onAns()
        assertEquals("-1", (vm.uiState.value.liveResult as EvalResult.Success).canonical)

        // Clear to empty, then press C again on empty screen -> clears Ans memory while STILL preserving RAD
        vm.onClearAll()
        assertTrue(vm.uiState.value.tokens.isEmpty())
        vm.onClearAll()
        assertEquals(AngleMode.RAD, vm.uiState.value.angleMode)
        assertFalse(vm.uiState.value.hasAnsMemory)

        vm.onAns()
        assertEquals("0", (vm.uiState.value.liveResult as EvalResult.Success).canonical)
    }

    @Test
    fun secondAndHypModesAutoResetAfterConsumingFunctionOrOperator() {
        val vm = createViewModel()
        vm.setKeypadMode(KeypadMode.SCIENTIFIC)

        // 1) 2nd + hyp + sinh⁻¹ -> inserts sinh⁻¹( and resets BOTH isSecondMode and isHypMode
        vm.toggleSecondMode()
        vm.toggleHypMode()
        assertTrue(vm.uiState.value.isSecondMode)
        assertTrue(vm.uiState.value.isHypMode)
        vm.onScientificFunction(MathFunc.ASINH)
        assertFalse(vm.uiState.value.isSecondMode)
        assertFalse(vm.uiState.value.isHypMode)
        assertEquals(MathFunc.ASINH, (vm.uiState.value.tokens.first() as ExprToken.FunctionToken).func)

        // 2) hyp + sinh -> resets isHypMode
        vm.onClearAll()
        vm.toggleHypMode()
        assertTrue(vm.uiState.value.isHypMode)
        vm.onScientificFunction(MathFunc.SINH)
        assertFalse(vm.uiState.value.isHypMode)

        // 3) 2nd + eˣ -> resets isSecondMode
        vm.onClearAll()
        vm.toggleSecondMode()
        vm.onScientificFunction(MathFunc.EXP)
        assertFalse(vm.uiState.value.isSecondMode)

        // 4) 2nd + log₂ -> resets isSecondMode
        vm.onClearAll()
        vm.toggleSecondMode()
        vm.onScientificFunction(MathFunc.LOG2)
        assertFalse(vm.uiState.value.isSecondMode)

        // 5) 2nd + x³ (CUBE operator) and 2nd + ʸ√x (NTH_ROOT operator) -> reset isSecondMode
        vm.onClearAll()
        vm.onDigit("3")
        vm.toggleSecondMode()
        assertTrue(vm.uiState.value.isSecondMode)
        vm.onOperator(MathOp.CUBE)
        assertFalse(vm.uiState.value.isSecondMode)
        assertEquals("27", (vm.uiState.value.liveResult as EvalResult.Success).canonical)

        vm.onClearAll()
        vm.onDigit("4")
        vm.toggleSecondMode()
        vm.onOperator(MathOp.NTH_ROOT)
        assertFalse(vm.uiState.value.isSecondMode)

        // 6) 2nd + Rand -> resets isSecondMode
        vm.onClearAll()
        vm.toggleSecondMode()
        vm.onRand()
        assertFalse(vm.uiState.value.isSecondMode)
        assertEquals(1, vm.uiState.value.tokens.size)

        // 7) 2nd + hyp + eˣ -> consumes only isSecondMode, keeps unconsumed isHypMode
        vm.onClearAll()
        vm.toggleSecondMode()
        vm.toggleHypMode()
        vm.onScientificFunction(MathFunc.EXP)
        assertFalse(vm.uiState.value.isSecondMode)
        assertTrue(vm.uiState.value.isHypMode)
    }

    @Test
    fun errorRecoveryAndBackspaceCorrectionWorkEndToEndInViewModel() {
        val vm = createViewModel()

        // sin⁻¹(2) -> = -> OUT_OF_DOMAIN error -> press 5 -> clears error and shows only 5
        vm.onScientificFunction(MathFunc.ASIN)
        vm.onDigit("2")
        vm.onParenthesis()
        vm.onEquals()
        val err = vm.uiState.value.liveResult as EvalResult.Error
        assertEquals(MathErrorCode.OUT_OF_DOMAIN, err.code)
        assertTrue(vm.uiState.value.justFailedEquals)

        vm.onDigit("5")
        assertFalse(vm.uiState.value.justFailedEquals)
        assertEquals(1, vm.uiState.value.tokens.size)
        assertEquals("5", (vm.uiState.value.liveResult as EvalResult.Success).canonical)

        // sin⁻¹(2) -> = -> ⌫ -> deletes ')' and allows fixing the argument to 0.5 -> 30
        vm.onClearAll()
        vm.onScientificFunction(MathFunc.ASIN)
        vm.onDigit("2")
        vm.onParenthesis()
        vm.onEquals()
        assertTrue(vm.uiState.value.justFailedEquals)

        vm.onBackspace()
        assertFalse(vm.uiState.value.justFailedEquals)
        vm.onBackspace()
        vm.onDigit("0")
        vm.onDecimalPoint()
        vm.onDigit("5")
        vm.onEquals()
        assertEquals("30", (vm.uiState.value.liveResult as EvalResult.Success).canonical)
    }
}
