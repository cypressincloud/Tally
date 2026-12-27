package com.example.budgetapp.aa

import com.example.budgetapp.database.LedgerMemberEntity
import com.example.budgetapp.database.SplitExpenseEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AaSplitCalculatorTest {

    @Test
    fun parseYuanToCents_handlesPrecisionAndInvalidInputs() {
        assertEquals(10000L, AaSplitCalculator.parseYuanToCents("100"))
        assertEquals(1234L, AaSplitCalculator.parseYuanToCents("12.34"))
        assertEquals(123456L, AaSplitCalculator.parseYuanToCents("1,234.56"))
        assertEquals(100L, AaSplitCalculator.parseYuanToCents("0.999"))
        assertNull(AaSplitCalculator.parseYuanToCents("0"))
        assertNull(AaSplitCalculator.parseYuanToCents("-5"))
        assertNull(AaSplitCalculator.parseYuanToCents("abc"))
        assertNull(AaSplitCalculator.parseYuanToCents(""))
    }

    @Test
    fun formatCents_formatsCleanly() {
        assertEquals("400", AaSplitCalculator.formatCents(40000L))
        assertEquals("12.5", AaSplitCalculator.formatCents(1250L))
        assertEquals("12.34", AaSplitCalculator.formatCents(1234L))
        assertEquals("-0.05", AaSplitCalculator.formatCents(-5L))
    }

    @Test
    fun splitEqual_distributesRemainderExactly() {
        val shares = AaSplitCalculator.splitEqual(1000L, listOf("a", "b", "c"))
        assertEquals(334L, shares["a"])
        assertEquals(333L, shares["b"])
        assertEquals(333L, shares["c"])
        assertEquals(1000L, shares.values.sum())
    }

    @Test
    fun splitByWeights_largestRemainderGuaranteesExactSum() {
        val shares = AaSplitCalculator.splitByWeights(
            1000L,
            linkedMapOf("a" to 1.0, "b" to 1.0, "c" to 1.0)
        )
        assertEquals(1000L, shares.values.sum())
        assertEquals(3, shares.size)

        val weighted = AaSplitCalculator.splitByWeights(
            1000L,
            linkedMapOf("a" to 2.0, "b" to 1.0, "c" to 1.0)
        )
        assertEquals(500L, weighted["a"])
        assertEquals(250L, weighted["b"])
        assertEquals(250L, weighted["c"])
    }

    @Test
    fun computePerspective_distinguishesAllRoles() {
        val exp = SplitExpenseEntity().apply {
            payerId = "alice"
            totalAmount = 3000L
            sharesJson = AaSplitCalculator.serializeShares(mapOf("alice" to 1000L, "bob" to 2000L))
        }
        val aliceView = AaSplitCalculator.computePerspective(exp, "alice", "¥")
        assertEquals(AaSplitCalculator.PerspectiveType.RECEIVABLE, aliceView.type)
        assertEquals(2000L, aliceView.deltaCents)

        val bobView = AaSplitCalculator.computePerspective(exp, "bob", "¥")
        assertEquals(AaSplitCalculator.PerspectiveType.PAYABLE, bobView.type)
        assertEquals(-2000L, bobView.deltaCents)

        val charlieView = AaSplitCalculator.computePerspective(exp, "charlie", "¥")
        assertEquals(AaSplitCalculator.PerspectiveType.NOT_INVOLVED, charlieView.type)
        assertEquals(0L, charlieView.deltaCents)
    }

    @Test
    fun calculateSettlement_minimizesTransfersAndBalancesToZero() {
        val members = listOf(
            LedgerMemberEntity().apply { memberId = "a"; nickname = "Alice" },
            LedgerMemberEntity().apply { memberId = "b"; nickname = "Bob" },
            LedgerMemberEntity().apply { memberId = "c"; nickname = "Charlie" }
        )
        // Alice paid 90 yuan split equally (30 each); Bob paid 30 yuan split equally (10 each)
        // Net: Alice +50, Bob -10, Charlie -40
        val expenses = listOf(
            SplitExpenseEntity().apply {
                payerId = "a"
                totalAmount = 9000L
                sharesJson = AaSplitCalculator.serializeShares(AaSplitCalculator.splitEqual(9000L, listOf("a", "b", "c")))
            },
            SplitExpenseEntity().apply {
                payerId = "b"
                totalAmount = 3000L
                sharesJson = AaSplitCalculator.serializeShares(AaSplitCalculator.splitEqual(3000L, listOf("a", "b", "c")))
            }
        )
        val summary = AaSplitCalculator.calculateSettlement(members, expenses)
        assertEquals(12000L, summary.totalExpenseCents)
        assertEquals(0L, summary.memberBalances.sumOf { it.netBalanceCents })
        assertEquals(2, summary.transfers.size)
        assertEquals(5000L, summary.transfers.sumOf { it.amountCents })
        assertTrue(summary.transfers.all { it.toMemberId == "a" })
    }
}
