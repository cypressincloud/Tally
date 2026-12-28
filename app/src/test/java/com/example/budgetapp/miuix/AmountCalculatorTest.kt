package com.example.budgetapp.miuix

import com.example.budgetapp.util.AmountExpressionHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmountCalculatorTest {

    @Test
    fun sanitizeAmountExpression_handlesDecimalsAndAllFourOperators() {
        assertEquals("12.5+8.8+6", sanitizeAmountExpression("12.5+8.8+6"))
        assertEquals("12.50-3.25", sanitizeAmountExpression("12.509--3.258"))
        assertEquals("10+5", sanitizeAmountExpression("+10+-+5"))
        assertEquals("10.25", sanitizeAmountExpression("10.2.5.9"))
        // 乘除规范化与连续运算符替换
        assertEquals("5×3÷2", sanitizeAmountExpression("5*3/2"))
        assertEquals("5×", AmountExpressionHelper.appendOperator("5+", '×'))
        assertEquals("5÷", AmountExpressionHelper.appendOperator("5.", '÷'))
        // 运算符后直接输入小数点自动补 0
        assertEquals("5+0.5", sanitizeAmountExpression("5+.5"))
    }

    @Test
    fun evaluateAmountExpression_respectsPrecedenceAndRounding() {
        assertEquals(27.3, evaluateAmountExpression("12.5+8.8+6")!!, 0.001)
        assertEquals(19.3, evaluateAmountExpression("12.5+8.8-2")!!, 0.001)
        assertEquals(12.5, evaluateAmountExpression("12.5+")!!, 0.001)
        // 乘除优先级高于加减
        assertEquals(16.0, evaluateAmountExpression("10+2×3")!!, 0.001)
        assertEquals(75.0, evaluateAmountExpression("100-50÷2")!!, 0.001)
        assertEquals(3.33, evaluateAmountExpression("10÷3")!!, 0.001)
        assertEquals(12.0, evaluateAmountExpression("10+2×")!!, 0.001)
        assertNull(evaluateAmountExpression(""))
        // 除数为 0 检测
        assertTrue(AmountExpressionHelper.hasDivisionByZero("10÷0"))
        assertNull(evaluateAmountExpression("10÷0"))
        assertFalse(AmountExpressionHelper.hasDivisionByZero("10÷2"))
    }

    @Test
    fun formatResult_trimsTrailingZeros() {
        assertEquals("16", AmountExpressionHelper.formatResult(16.0))
        assertEquals("16.5", AmountExpressionHelper.formatResult(16.5))
        assertEquals("16.25", AmountExpressionHelper.formatResult(16.25))
    }
}
