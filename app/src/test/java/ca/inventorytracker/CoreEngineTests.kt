package ca.inventorytracker

import ca.inventorytracker.core.AllocationEngine
import ca.inventorytracker.core.AllocationMethod
import ca.inventorytracker.core.Dates
import ca.inventorytracker.core.FifoEngine
import ca.inventorytracker.core.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MoneyTest {
    @Test fun parseAndFormat() {
        assertEquals(123450L, Money.parseToMinor("1234.5"))
        assertEquals(79900L, Money.parseToMinor("₹799"))
        assertEquals(100000L, Money.parseToMinor("1,000.00"))
        assertEquals("1,234.50", Money.format(123450))
        assertEquals("-₹50.00", Money.formatWithSymbol(-5000, "₹"))
        assertEquals("₹0.00", Money.formatWithSymbol(0, "₹"))
    }

    @Test fun perUnitAndPercent() {
        assertEquals(3333L, Money.perUnit(10000, 3)) // 33.33
        assertEquals(0L, Money.perUnit(10000, 0))
        assertEquals("25.00", Money.percent(2500, 10000)?.toPlainString())
        assertNull(Money.percent(100, 0))
    }
}

class AllocationTest {
    private fun lines(vararg pairs: Pair<Int, Long>) =
        pairs.map { AllocationEngine.LineInput(it.first, it.second) }

    @Test fun byValueSumsExactly() {
        // shipping 100.00 across base costs 300 / 100 / 100 -> 60 / 20 / 20
        val res = AllocationEngine.allocate(10000, lines(3 to 10000, 1 to 10000, 2 to 5000), AllocationMethod.BY_VALUE)
        assertEquals(10000L, res.sumOf { it.allocatedMinor })
        assertEquals(6000L, res[0].allocatedMinor)
        assertEquals(2000L, res[1].allocatedMinor)
        assertEquals(2000L, res[2].allocatedMinor)
    }

    @Test fun byValueRemainderIsDeterministic() {
        // 100 paise across three equal lines -> 34/33/33, first line wins the remainder
        val res = AllocationEngine.allocate(100, lines(1 to 100, 1 to 100, 1 to 100), AllocationMethod.BY_VALUE)
        assertEquals(100L, res.sumOf { it.allocatedMinor })
        assertEquals(listOf(34L, 33L, 33L), res.map { it.allocatedMinor })
    }

    @Test fun byQuantity() {
        val res = AllocationEngine.allocate(9000, lines(1 to 99900, 2 to 100, 6 to 100), AllocationMethod.BY_QUANTITY)
        assertEquals(9000L, res.sumOf { it.allocatedMinor })
        assertEquals(1000L, res[0].allocatedMinor)
        assertEquals(2000L, res[1].allocatedMinor)
        assertEquals(6000L, res[2].allocatedMinor)
    }

    @Test fun equalPerUnit() {
        // 10 units total, 50.00 shipping -> 5.00 per unit
        val res = AllocationEngine.allocate(5000, lines(4 to 100, 6 to 100), AllocationMethod.EQUAL_PER_UNIT)
        assertEquals(5000L, res.sumOf { it.allocatedMinor })
        assertEquals(2000L, res[0].allocatedMinor)
        assertEquals(3000L, res[1].allocatedMinor)
        assertEquals(500L, res[0].perUnitMinor)
    }

    @Test fun zeroValueFallsBackSafely() {
        // All unit prices zero: proportional-by-value impossible -> quantity fallback, still exact.
        val res = AllocationEngine.allocate(1000, lines(1 to 0, 3 to 0), AllocationMethod.BY_VALUE)
        assertEquals(1000L, res.sumOf { it.allocatedMinor })
        assertEquals(250L, res[0].allocatedMinor)
        assertEquals(750L, res[1].allocatedMinor)
    }

    @Test fun zeroShippingAndEmpty() {
        assertTrue(AllocationEngine.allocate(0, lines(2 to 500), AllocationMethod.BY_VALUE).all { it.allocatedMinor == 0L })
        assertTrue(AllocationEngine.allocate(1000, emptyList(), AllocationMethod.BY_VALUE).isEmpty())
    }

    @Test fun oddAmountsAlwaysSumExactly() {
        val inputs = lines(7 to 333, 3 to 777, 11 to 111, 5 to 999)
        for (total in listOf(1L, 7L, 999L, 123456L)) {
            for (m in AllocationMethod.values()) {
                assertEquals(total, AllocationEngine.allocate(total, inputs, m).sumOf { it.allocatedMinor })
            }
        }
    }
}

class FifoTest {
    private fun layer(id: Long, qty: Int, cost: Long, product: Long = 1) =
        FifoEngine.Layer(id, id, product, qty, cost, id)

    @Test fun partialConsumeProportionalCost() {
        val res = FifoEngine.consume(listOf(layer(1, 10, 10000)), 4)
        assertEquals(4000L, res.cogsMinor)
        assertEquals(6, res.updatedLayers[0].qtyRemaining)
        assertEquals(6000L, res.updatedLayers[0].costRemainingMinor)
        assertEquals(0, res.shortfallQty)
    }

    @Test fun fullConsumeTakesExactRemainder() {
        // Awkward cost: 3 units for 100.00. Consume 1 (33.33), then the rest must be exactly 66.67.
        val first = FifoEngine.consume(listOf(layer(1, 3, 10000)), 1)
        assertEquals(3333L, first.cogsMinor)
        val second = FifoEngine.consume(first.updatedLayers, 2)
        assertEquals(6667L, second.cogsMinor)
        assertEquals(0L, second.updatedLayers[0].costRemainingMinor)
    }

    @Test fun oldestLayerFirstAcrossBatches() {
        val layers = listOf(layer(1, 5, 5000), layer(2, 5, 7500)) // 10.00/unit then 15.00/unit
        val res = FifoEngine.consume(layers, 7)
        assertEquals(5000L + 3000L, res.cogsMinor)
        assertEquals(2, res.assignments.size)
        assertEquals(5, res.assignments[0].qty)
        assertEquals(2, res.assignments[1].qty)
        assertEquals(3, res.updatedLayers[1].qtyRemaining)
    }

    @Test fun shortfallReportedAndFallbackCosted() {
        val res = FifoEngine.consume(listOf(layer(1, 2, 2000)), 5, fallbackPerUnitMinor = 1200)
        assertEquals(3, res.shortfallQty)
        assertEquals(2000L + 3600L, res.cogsMinor)
    }

    @Test fun proportionalReturnCost() {
        val a = FifoEngine.Assignment(1, 1, 1, 3, 10000)
        assertEquals(3333L, FifoEngine.proportionalCost(a, 1))
        assertEquals(10000L, FifoEngine.proportionalCost(a, 3))
        assertEquals(0L, FifoEngine.proportionalCost(a, 0))
    }

    @Test fun valuationSumsLayers() {
        val layers = listOf(layer(1, 5, 5000), layer(2, 0, 0), layer(3, 2, 900))
        assertEquals(5900L, FifoEngine.valuationMinor(layers))
        assertEquals(7, FifoEngine.availableQty(layers))
    }
}

class DatesTest {
    @Test fun monthBoundaries() {
        assertEquals("2026-10", Dates.monthKey(LocalDate.of(2026, 10, 31).toEpochDay()))
        assertEquals(LocalDate.of(2026, 10, 1).toEpochDay(), Dates.monthStartEpochDay("2026-10"))
        assertEquals(LocalDate.of(2026, 10, 31).toEpochDay(), Dates.monthEndEpochDay("2026-10"))
        // Leap year February
        assertEquals(LocalDate.of(2028, 2, 29).toEpochDay(), Dates.monthEndEpochDay("2028-02"))
    }

    @Test fun previousMonth() {
        assertEquals("2026-10", Dates.previousMonthKey(LocalDate.of(2026, 11, 1)))
        assertEquals("2025-12", Dates.previousMonthKey(LocalDate.of(2026, 1, 15)))
    }

    @Test fun monthsBetweenInclusive() {
        assertEquals(listOf("2026-08", "2026-09", "2026-10"), Dates.monthsBetween("2026-08", "2026-10"))
        assertEquals(emptyList<String>(), Dates.monthsBetween("2026-11", "2026-10"))
    }

    @Test fun missingMonthsForReportRecovery() {
        // Duplicate prevention: months already generated are not "missing".
        assertEquals(
            listOf("2026-09"),
            Dates.monthsMissing("2026-08", "2026-10", setOf("2026-08", "2026-10"))
        )
        // No activity yet: only the previous month itself is due.
        assertEquals(listOf("2026-10"), Dates.monthsMissing(null, "2026-10", emptySet()))
        assertEquals(emptyList<String>(), Dates.monthsMissing("2026-10", "2026-10", setOf("2026-10")))
    }

    @Test fun rangePresets() {
        val today = LocalDate.of(2026, 10, 28)
        val month = Dates.rangeFor("Current month", today)
        assertEquals(LocalDate.of(2026, 10, 1).toEpochDay(), month.fromEpochDay)
        assertEquals(LocalDate.of(2026, 10, 31).toEpochDay(), month.toEpochDay)
        val prev = Dates.rangeFor("Previous month", today)
        assertEquals(LocalDate.of(2026, 9, 30).toEpochDay(), prev.toEpochDay)
        val week = Dates.rangeFor("Last 7 days", today)
        assertEquals(7, week.toEpochDay - week.fromEpochDay + 1)
    }
}
