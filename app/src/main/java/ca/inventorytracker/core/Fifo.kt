package ca.inventorytracker.core

import java.math.BigDecimal

/**
 * FIFO inventory costing. Each purchase line (or positive stock adjustment)
 * creates a cost layer holding a remaining quantity and a remaining total
 * landed cost (minor units). Consuming part of a layer takes a proportional
 * share of its remaining cost; consuming the whole layer takes the exact
 * remaining cost, so no rounding residue is ever stranded in a layer.
 */
object FifoEngine {

    data class Layer(
        val layerId: Long,
        val purchaseLineId: Long?,
        val productId: Long,
        val qtyRemaining: Int,
        val costRemainingMinor: Long,
        val dateEpochDay: Long = 0L
    ) {
        val perUnitMinor: Long get() = Money.perUnit(costRemainingMinor, qtyRemaining)
    }

    data class Assignment(
        val layerId: Long,
        val purchaseLineId: Long?,
        val productId: Long,
        val qty: Int,
        val costMinor: Long
    ) {
        val perUnitMinor: Long get() = Money.perUnit(costMinor, qty)
    }

    data class ConsumeResult(
        val assignments: List<Assignment>,
        val updatedLayers: List<Layer>,
        val shortfallQty: Int,
        val cogsMinor: Long
    )

    /**
     * Consume [qty] units FIFO from [layers] (must be sorted oldest first).
     * If stock is insufficient, consumes everything available and reports the
     * shortfall; the caller decides whether negative inventory is allowed.
     * Shortfall units are costed at [fallbackPerUnitMinor] (used for COGS when
     * negative stock is enabled) but create no assignment rows.
     */
    fun consume(layers: List<Layer>, qty: Int, fallbackPerUnitMinor: Long = 0L): ConsumeResult {
        require(qty >= 0) { "qty must be >= 0" }
        val assignments = mutableListOf<Assignment>()
        val updated = layers.toMutableList()
        var remaining = qty
        var cogs = 0L
        for (i in updated.indices) {
            if (remaining == 0) break
            val layer = updated[i]
            if (layer.qtyRemaining <= 0) continue
            val take = minOf(remaining, layer.qtyRemaining)
            val cost = if (take == layer.qtyRemaining) {
                layer.costRemainingMinor
            } else {
                // Proportional share of remaining cost, HALF_UP, capped at the
                // layer's remaining cost.
                val share = BigDecimal(layer.costRemainingMinor)
                    .multiply(BigDecimal(take))
                    .divide(BigDecimal(layer.qtyRemaining), 0, Money.ROUNDING)
                    .longValueExact()
                share.coerceAtMost(layer.costRemainingMinor)
            }
            assignments += Assignment(layer.layerId, layer.purchaseLineId, layer.productId, take, cost)
            cogs += cost
            updated[i] = layer.copy(
                qtyRemaining = layer.qtyRemaining - take,
                costRemainingMinor = layer.costRemainingMinor - cost
            )
            remaining -= take
        }
        if (remaining > 0 && fallbackPerUnitMinor != 0L) {
            cogs += fallbackPerUnitMinor * remaining
        }
        return ConsumeResult(assignments, updated, remaining, cogs)
    }

    /** Split the cost of [returnedQty] out of an original [assignment] proportionally. */
    fun proportionalCost(assignment: Assignment, returnedQty: Int): Long {
        if (returnedQty <= 0) return 0L
        if (returnedQty >= assignment.qty) return assignment.costMinor
        return BigDecimal(assignment.costMinor)
            .multiply(BigDecimal(returnedQty))
            .divide(BigDecimal(assignment.qty), 0, Money.ROUNDING)
            .longValueExact()
            .coerceAtMost(assignment.costMinor)
    }

    fun valuationMinor(layers: List<Layer>): Long = layers.sumOf { it.costRemainingMinor }
    fun availableQty(layers: List<Layer>): Int = layers.sumOf { it.qtyRemaining }
}
