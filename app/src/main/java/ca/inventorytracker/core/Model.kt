package ca.inventorytracker.core

/** Plain data snapshots the calculation engine works on. The repository maps
 *  Room entities into these so the engine is shared (and unit-tested) across
 *  the dashboard, product reports, charts, Excel and PDF outputs. */

data class ProductDto(
    val id: Long, val name: String, val sku: String, val category: String,
    val defaultSellingPriceMinor: Long, val minStockAlert: Int,
    val status: String, val notes: String = ""
)

data class PurchaseBatchDto(
    val id: Long, val dateEpochDay: Long, val supplier: String,
    val allocationMethod: String, val shippingCostMinor: Long,
    val otherLandedCostMinor: Long, val status: String
)

data class PurchaseLineDto(
    val id: Long, val batchId: Long, val productId: Long, val qty: Int,
    val unitPriceMinor: Long, val allocatedShippingMinor: Long,
    val allocatedOtherMinor: Long, val landedTotalMinor: Long,
    val landedPerUnitMinor: Long, val plannedSellingPriceMinor: Long
) { val baseCostMinor: Long get() = qty.toLong() * unitPriceMinor }

data class StockLayerDto(
    val id: Long, val productId: Long, val purchaseLineId: Long?,
    val qtyRemaining: Int, val costRemainingMinor: Long, val dateEpochDay: Long
)

data class SaleDto(
    val id: Long, val dateEpochDay: Long, val channel: String, val status: String
)

data class SaleLineDto(
    val id: Long, val saleId: Long, val productId: Long, val qty: Int,
    val unitPriceMinor: Long, val discountMinor: Long, val additionalExpenseMinor: Long
) { val grossMinor: Long get() = qty.toLong() * unitPriceMinor }

data class AssignmentDto(
    val id: Long, val saleLineId: Long, val saleId: Long, val stockLayerId: Long,
    val purchaseLineId: Long?, val productId: Long, val qty: Int, val costMinor: Long
)

data class ReturnDto(
    val id: Long, val saleId: Long, val saleLineId: Long, val productId: Long,
    val dateEpochDay: Long, val qty: Int, val refundMinor: Long,
    val restockSellable: Boolean, val restoredCostMinor: Long, val status: String
)

data class MovementDto(
    val id: Long, val productId: Long, val dateEpochDay: Long,
    val type: String, val qtyDelta: Int
)

data class ExpenseDto(
    val id: Long, val dateEpochDay: Long, val category: String,
    val description: String, val amountMinor: Long
)

data class AdjustmentDto(
    val id: Long, val productId: Long, val dateEpochDay: Long,
    val qtyDelta: Int, val costMinor: Long, val reason: String
)

data class BusinessData(
    val products: List<ProductDto> = emptyList(),
    val batches: List<PurchaseBatchDto> = emptyList(),
    val purchaseLines: List<PurchaseLineDto> = emptyList(),
    val layers: List<StockLayerDto> = emptyList(),
    val sales: List<SaleDto> = emptyList(),
    val saleLines: List<SaleLineDto> = emptyList(),
    val assignments: List<AssignmentDto> = emptyList(),
    val returns: List<ReturnDto> = emptyList(),
    val movements: List<MovementDto> = emptyList(),
    val expenses: List<ExpenseDto> = emptyList(),
    val adjustments: List<AdjustmentDto> = emptyList()
)
