package ca.inventorytracker.core

import java.math.BigDecimal
import java.math.RoundingMode

enum class AllocationMethod { BY_VALUE, BY_QUANTITY, EQUAL_PER_UNIT }

/**
 * Deterministic allocation of a combined amount (shipping / other landed cost)
 * across purchase lines. Uses largest-remainder rounding so the sum of the
 * allocated parts always equals the exact amount entered, to the minor unit.
 */
object AllocationEngine {

    data class LineInput(val qty: Int, val unitPriceMinor: Long) {
        val baseCostMinor: Long get() = qty.toLong() * unitPriceMinor
    }

    data class LineAllocation(
        val allocatedMinor: Long,
        val perUnitMinor: Long
    )

    /**
     * Allocate [totalMinor] across [lines].
     *
     * - BY_VALUE weights lines by base purchase cost. If the total base cost is
     *   zero (proportional allocation impossible), it falls back to quantity
     *   weights, then to an equal split across lines. It never divides by zero.
     * - BY_QUANTITY weights lines by unit count.
     * - EQUAL_PER_UNIT computes a per-unit rate and assigns qty * rate per line,
     *   distributing the rounding remainder one minor unit at a time to the
     *   earliest lines so the total still matches exactly.
     */
    fun allocate(totalMinor: Long, lines: List<LineInput>, method: AllocationMethod): List<LineAllocation> {
        if (lines.isEmpty()) return emptyList()
        if (totalMinor == 0L) return lines.map { LineAllocation(0L, 0L) }
        val weights: List<BigDecimal> = when (method) {
            AllocationMethod.BY_VALUE -> {
                val totalBase = lines.sumOf { it.baseCostMinor }
                when {
                    totalBase > 0 -> lines.map { BigDecimal(it.baseCostMinor) }
                    lines.sumOf { it.qty } > 0 -> lines.map { BigDecimal(it.qty) }
                    else -> lines.map { BigDecimal.ONE }
                }
            }
            AllocationMethod.BY_QUANTITY, AllocationMethod.EQUAL_PER_UNIT -> {
                if (lines.sumOf { it.qty } > 0) lines.map { BigDecimal(it.qty) }
                else lines.map { BigDecimal.ONE }
            }
        }
        val totalWeight = weights.fold(BigDecimal.ZERO) { a, b -> a + b }
        require(totalWeight.signum() > 0) { "Allocation denominator is zero" }

        // Exact shares, floored; leftover minor units go to the largest
        // fractional remainders, ties broken by line order (deterministic).
        val exact = weights.map { w ->
            BigDecimal(totalMinor).multiply(w).divide(totalWeight, 10, RoundingMode.DOWN)
        }
        val floored = exact.map { it.setScale(0, RoundingMode.FLOOR).longValueExact() }.toMutableList()
        var remainder = totalMinor - floored.sum()
        val order = lines.indices.sortedWith(
            compareByDescending<Int> { idx -> exact[idx].subtract(BigDecimal(floored[idx])) }.thenBy { it }
        )
        var i = 0
        while (remainder > 0 && order.isNotEmpty()) {
            floored[order[i % order.size]] += 1
            remainder -= 1
            i++
        }
        // Negative totals (refunds of shipping) mirror the same distribution.
        while (remainder < 0 && order.isNotEmpty()) {
            floored[order[i % order.size]] -= 1
            remainder += 1
            i++
        }
        return lines.mapIndexed { idx, line ->
            LineAllocation(
                allocatedMinor = floored[idx],
                perUnitMinor = if (line.qty > 0) Money.perUnit(floored[idx], line.qty) else 0L
            )
        }
    }
}
