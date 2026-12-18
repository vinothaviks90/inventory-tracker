package ca.inventorytracker.core

import java.math.BigDecimal

/**
 * The single financial calculation engine. Dashboard, product reports,
 * charts, Excel workbooks and PDF reports all derive their numbers here,
 * so every surface reconciles with the others.
 *
 * Rules (see brief §17):
 *  - Realized profit = Net revenue − COGS (FIFO) − additional sales expenses.
 *  - Estimated profit on unsold stock is NEVER added to realized profit.
 *  - Purchase cost is expensed through COGS only; it is not double-counted.
 *  - Operational expenses are tracked separately from capitalized landed cost.
 *  - Margin is null (displayed "N/A") when net revenue is zero or negative.
 */
object CalcEngine {

    const val STATUS_ACTIVE = "ACTIVE"
    const val STATUS_ARCHIVED = "ARCHIVED"
    const val STATUS_CONFIRMED = "CONFIRMED"
    const val STATUS_CANCELLED = "CANCELLED"
    const val STATUS_COMPLETED = "COMPLETED"

    data class PeriodSummary(
        val basePurchaseMinor: Long = 0,
        val shippingMinor: Long = 0,
        val otherLandedMinor: Long = 0,
        val unitsPurchased: Int = 0,
        val grossSalesMinor: Long = 0,
        val discountsMinor: Long = 0,
        val refundsMinor: Long = 0,
        val salesExpensesMinor: Long = 0,
        val cogsMinor: Long = 0,
        val operationalExpensesMinor: Long = 0,
        val unitsSold: Int = 0,
        val unitsReturned: Int = 0
    ) {
        val landedTotalMinor: Long get() = basePurchaseMinor + shippingMinor + otherLandedMinor
        val netRevenueMinor: Long get() = grossSalesMinor - discountsMinor - refundsMinor
        val realizedProfitMinor: Long get() = netRevenueMinor - cogsMinor - salesExpensesMinor
        val marginPercent: BigDecimal?
            get() = if (netRevenueMinor <= 0) null else Money.percent(realizedProfitMinor, netRevenueMinor)
    }

    data class ProductStock(
        val productId: Long,
        val availableQty: Int,
        val stockValueMinor: Long,
        val estimatedProfitMinor: Long,
        val hasPrice: Boolean
    )

    data class ProductRow(
        val productId: Long, val name: String, val sku: String,
        val purchasedQty: Int, val soldQty: Int, val availableQty: Int,
        val avgBasePriceMinor: Long, val avgShippingPerUnitMinor: Long,
        val avgLandedPerUnitMinor: Long, val plannedSalePriceMinor: Long,
        val actualAvgSalePriceMinor: Long,
        val grossSalesMinor: Long, val discountsAndRefundsMinor: Long,
        val netRevenueMinor: Long, val cogsMinor: Long,
        val salesExpensesMinor: Long, val realizedProfitMinor: Long,
        val marginPercent: BigDecimal?,
        val remainingStockValueMinor: Long, val estimatedProfitRemainingMinor: Long
    )

    private fun activeSales(data: BusinessData) = data.sales.filter { it.status != STATUS_CANCELLED }
    private fun confirmedBatches(data: BusinessData) = data.batches.filter { it.status == STATUS_CONFIRMED }
    private fun activeReturns(data: BusinessData) = data.returns.filter { it.status != STATUS_CANCELLED }

    fun periodSummary(data: BusinessData, range: Dates.Range): PeriodSummary {
        val batches = confirmedBatches(data).filter { range.contains(it.dateEpochDay) }
        val batchIds = batches.map { it.id }.toSet()
        val lines = data.purchaseLines.filter { it.batchId in batchIds }
        val sales = activeSales(data).filter { range.contains(it.dateEpochDay) }
        val saleIds = sales.map { it.id }.toSet()
        val saleLines = data.saleLines.filter { it.saleId in saleIds }
        val saleLineIds = saleLines.map { it.id }.toSet()
        val returns = activeReturns(data).filter { range.contains(it.dateEpochDay) }
        val cogsGross = data.assignments.filter { it.saleLineId in saleLineIds }.sumOf { it.costMinor }
        val restored = returns.sumOf { it.restoredCostMinor }
        return PeriodSummary(
            basePurchaseMinor = lines.sumOf { it.baseCostMinor },
            shippingMinor = batches.sumOf { it.shippingCostMinor },
            otherLandedMinor = batches.sumOf { it.otherLandedCostMinor },
            unitsPurchased = lines.sumOf { it.qty },
            grossSalesMinor = saleLines.sumOf { it.grossMinor },
            discountsMinor = saleLines.sumOf { it.discountMinor },
            refundsMinor = returns.sumOf { it.refundMinor },
            salesExpensesMinor = saleLines.sumOf { it.additionalExpenseMinor },
            cogsMinor = cogsGross - restored,
            operationalExpensesMinor = data.expenses.filter { range.contains(it.dateEpochDay) }.sumOf { it.amountMinor },
            unitsSold = saleLines.sumOf { it.qty },
            unitsReturned = returns.sumOf { it.qty }
        )
    }

    /** Current stock per product, from live FIFO layers. */
    fun currentStock(data: BusinessData): Map<Long, ProductStock> {
        val priceByProduct = effectivePriceByProduct(data)
        return data.products.associate { p ->
            val layers = data.layers.filter { it.productId == p.id }
            val qty = layers.sumOf { it.qtyRemaining }
            val value = layers.sumOf { it.costRemainingMinor }
            val price = priceByProduct[p.id] ?: 0L
            val est = if (price > 0) layers.sumOf { it.qtyRemaining.toLong() * price } - value else 0L
            p.id to ProductStock(p.id, qty, value, est, price > 0)
        }
    }

    /** Latest planned selling price, falling back to the product default price. */
    fun effectivePriceByProduct(data: BusinessData): Map<Long, Long> {
        val batchDate = data.batches.associate { it.id to it.dateEpochDay }
        val latestPlanned = data.purchaseLines
            .filter { it.plannedSellingPriceMinor > 0 }
            .groupBy { it.productId }
            .mapValues { (_, ls) -> ls.maxByOrNull { batchDate[it.batchId] ?: 0L }!!.plannedSellingPriceMinor }
        return data.products.associate { p ->
            // Planned price from the latest purchase batch wins, matching the
            // batch screen's expected-profit math; the product default price
            // is only a fallback when no batch planned price exists.
            p.id to (latestPlanned[p.id] ?: p.defaultSellingPriceMinor)
        }
    }

    /**
     * Inventory snapshot as of [epochDay] (end of day), reconstructed from the
     * current layers plus all dated events after that day. This is what makes
     * historical month-end reports reproducible.
     */
    fun stockAsOf(data: BusinessData, epochDay: Long): Map<Long, ProductStock> {
        val saleDate = data.sales.associate { it.id to it.dateEpochDay }
        val activeSaleIds = activeSales(data).map { it.id }.toSet()
        val batchById = data.batches.associateBy { it.id }
        val current = currentStock(data)
        return data.products.associate { p ->
            var qty = current[p.id]?.availableQty ?: 0
            var value = current[p.id]?.stockValueMinor ?: 0L
            // Sales after the date: units were still in stock then.
            for (a in data.assignments) {
                if (a.productId != p.id || a.saleId !in activeSaleIds) continue
                val d = saleDate[a.saleId] ?: continue
                if (d > epochDay) { qty += a.qty; value += a.costMinor }
            }
            // Purchases after the date: not yet in stock then.
            for (l in data.purchaseLines) {
                if (l.productId != p.id) continue
                val b = batchById[l.batchId] ?: continue
                if (b.status != STATUS_CONFIRMED) continue
                if (b.dateEpochDay > epochDay) { qty -= l.qty; value -= l.landedTotalMinor }
            }
            // Sellable returns after the date: units were not back yet.
            for (r in activeReturns(data)) {
                if (r.productId != p.id) continue
                if (r.dateEpochDay > epochDay && r.restockSellable) {
                    qty -= r.qty; value -= r.restoredCostMinor
                }
            }
            // Adjustments after the date: undo their effect.
            for (adj in data.adjustments) {
                if (adj.productId != p.id) continue
                if (adj.dateEpochDay > epochDay) {
                    qty -= adj.qtyDelta
                    value += if (adj.qtyDelta < 0) adj.costMinor else -adj.costMinor
                }
            }
            val price = effectivePriceByProduct(data)[p.id] ?: 0L
            val est = if (price > 0) qty.toLong() * price - value else 0L
            p.id to ProductStock(p.id, qty, value, est, price > 0)
        }
    }

    fun productReport(data: BusinessData, range: Dates.Range): List<ProductRow> {
        val batchById = data.batches.associateBy { it.id }
        val stock = currentStock(data)
        val sales = activeSales(data).filter { range.contains(it.dateEpochDay) }
        val saleIds = sales.map { it.id }.toSet()
        val returns = activeReturns(data).filter { range.contains(it.dateEpochDay) }
        return data.products.map { p ->
            val pLines = data.purchaseLines.filter {
                it.productId == p.id && batchById[it.batchId]?.status == STATUS_CONFIRMED &&
                    range.contains(batchById[it.batchId]!!.dateEpochDay)
            }
            val purchasedQty = pLines.sumOf { it.qty }
            val purchasedBase = pLines.sumOf { it.baseCostMinor }
            val purchasedShip = pLines.sumOf { it.allocatedShippingMinor }
            val purchasedLanded = pLines.sumOf { it.landedTotalMinor }
            val sLines = data.saleLines.filter { it.productId == p.id && it.saleId in saleIds }
            val sLineIds = sLines.map { it.id }.toSet()
            val soldQty = sLines.sumOf { it.qty }
            val gross = sLines.sumOf { it.grossMinor }
            val discounts = sLines.sumOf { it.discountMinor }
            val pReturns = returns.filter { it.productId == p.id }
            val refunds = pReturns.sumOf { it.refundMinor }
            val restored = pReturns.sumOf { it.restoredCostMinor }
            val cogs = data.assignments.filter { it.saleLineId in sLineIds }.sumOf { it.costMinor } - restored
            val expenses = sLines.sumOf { it.additionalExpenseMinor }
            val net = gross - discounts - refunds
            val profit = net - cogs - expenses
            val st = stock[p.id]
            ProductRow(
                productId = p.id, name = p.name, sku = p.sku,
                purchasedQty = purchasedQty, soldQty = soldQty,
                availableQty = st?.availableQty ?: 0,
                avgBasePriceMinor = Money.perUnit(purchasedBase, purchasedQty),
                avgShippingPerUnitMinor = Money.perUnit(purchasedShip, purchasedQty),
                avgLandedPerUnitMinor = Money.perUnit(purchasedLanded, purchasedQty),
                plannedSalePriceMinor = effectivePriceByProduct(data)[p.id] ?: 0L,
                actualAvgSalePriceMinor = Money.perUnit(gross, soldQty),
                grossSalesMinor = gross,
                discountsAndRefundsMinor = discounts + refunds,
                netRevenueMinor = net, cogsMinor = cogs,
                salesExpensesMinor = expenses, realizedProfitMinor = profit,
                marginPercent = if (net <= 0) null else Money.percent(profit, net),
                remainingStockValueMinor = st?.stockValueMinor ?: 0L,
                estimatedProfitRemainingMinor = st?.estimatedProfitMinor ?: 0L
            )
        }.sortedBy { it.name.lowercase() }
    }

    data class MonthlySummary(
        val yearMonth: String,
        val summary: PeriodSummary,
        val monthEndStock: Map<Long, ProductStock>,
        val productRows: List<ProductRow>
    )

    fun monthlySummary(data: BusinessData, yearMonth: String): MonthlySummary {
        val range = Dates.Range(
            Dates.monthStartEpochDay(yearMonth), Dates.monthEndEpochDay(yearMonth), yearMonth
        )
        return MonthlySummary(
            yearMonth = yearMonth,
            summary = periodSummary(data, range),
            monthEndStock = stockAsOf(data, range.toEpochDay),
            productRows = productReport(data, range)
        )
    }

    // ---- Chart data (all derived from the same engine outputs) ----

    fun purchaseCostByProduct(data: BusinessData, range: Dates.Range): Map<String, Long> {
        val batchById = data.batches.associateBy { it.id }
        val nameById = data.products.associate { it.id to it.name }
        return data.purchaseLines.filter {
            batchById[it.batchId]?.status == STATUS_CONFIRMED &&
                range.contains(batchById[it.batchId]!!.dateEpochDay)
        }.groupBy { nameById[it.productId] ?: "?" }
            .mapValues { (_, ls) -> ls.sumOf { it.baseCostMinor } }
            .filterValues { it != 0L }
    }

    fun shippingByProduct(data: BusinessData, range: Dates.Range): Map<String, Long> {
        val batchById = data.batches.associateBy { it.id }
        val nameById = data.products.associate { it.id to it.name }
        return data.purchaseLines.filter {
            batchById[it.batchId]?.status == STATUS_CONFIRMED &&
                range.contains(batchById[it.batchId]!!.dateEpochDay)
        }.groupBy { nameById[it.productId] ?: "?" }
            .mapValues { (_, ls) -> ls.sumOf { it.allocatedShippingMinor } }
            .filterValues { it != 0L }
    }

    fun landedByProduct(data: BusinessData, range: Dates.Range): Map<String, Long> {
        val batchById = data.batches.associateBy { it.id }
        val nameById = data.products.associate { it.id to it.name }
        return data.purchaseLines.filter {
            batchById[it.batchId]?.status == STATUS_CONFIRMED &&
                range.contains(batchById[it.batchId]!!.dateEpochDay)
        }.groupBy { nameById[it.productId] ?: "?" }
            .mapValues { (_, ls) -> ls.sumOf { it.landedTotalMinor } }
            .filterValues { it != 0L }
    }

    fun profitByProduct(data: BusinessData, range: Dates.Range): Map<String, Long> =
        productReport(data, range).associate { it.name to it.realizedProfitMinor }
            .filterValues { it != 0L }

    fun revenueByProduct(data: BusinessData, range: Dates.Range): Map<String, Long> =
        productReport(data, range).associate { it.name to it.netRevenueMinor }
            .filterValues { it != 0L }

    /** Shipping + purchase base + operational expenses, shown as separate
     *  categories. Note: purchase base and shipping are capitalized into
     *  inventory and expensed through COGS on sale — this breakdown is a
     *  cash/cost view, not an addition to realized profit. */
    fun expenseBreakdown(data: BusinessData, range: Dates.Range): Map<String, Long> {
        val s = periodSummary(data, range)
        return linkedMapOf(
            "Product purchases (base)" to s.basePurchaseMinor,
            "Shipping" to s.shippingMinor,
            "Other landed costs" to s.otherLandedMinor,
            "Operational expenses" to s.operationalExpensesMinor,
            "Sales expenses" to s.salesExpensesMinor
        ).filterValues { it != 0L }
    }

    fun lowStockProducts(data: BusinessData): List<ProductDto> {
        val stock = currentStock(data)
        return data.products.filter {
            it.status == STATUS_ACTIVE && (stock[it.id]?.availableQty ?: 0) <= it.minStockAlert
        }
    }
}
