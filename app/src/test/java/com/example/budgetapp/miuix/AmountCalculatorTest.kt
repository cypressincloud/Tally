package com.example.budgetapp.miuix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountCalculatorTest {

    @Test
    fun sanitizeAmountExpression_handlesDecimalsAndOperators() {
        assertEquals("12.5+8.8+6", sanitizeAmountExpression("12.5+8.8+6"))
        assertEquals("12.50-3.25", sanitizeAmountExpression("12.509--3.258"))
        assertEquals("10+5", sanitizeAmountExpression("+10+-+5"))
        assertEquals("10.25", sanitizeAmountExpression("10.2.5.9"))
    }

    @Test
    fun evaluateAmountExpression_computesSumAndDifference() {
        assertEquals(27.3, evaluateAmountExpression("12.5+8.8+6")!!, 0.001)
        assertEquals(19.3, evaluateAmountExpression("12.5+8.8-2")!!, 0.001)
        assertEquals(12.5, evaluateAmountExpression("12.5+")!!, 0.001)
        assertNull(evaluateAmountExpression(""))
    }
}
