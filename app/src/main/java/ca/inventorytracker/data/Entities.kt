package ca.inventorytracker.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "products", indices = [Index("name"), Index("sku")])
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sku: String = "",
    val category: String = "",
    val description: String = "",
    val defaultSellingPriceMinor: Long = 0,
    val minStockAlert: Int = 0,
    val status: String = "ACTIVE", // ACTIVE | ARCHIVED
    val notes: String = "",
    val createdAtMillis: Long = 0
)

@Entity(
    tableName = "purchase_batches",
    indices = [Index("dateEpochDay")]
)
data class PurchaseBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateEpochDay: Long,
    val supplier: String = "",
    val invoiceRef: String = "",
    val trackingRef: String = "",
    val shippingCostMinor: Long = 0,
    val otherLandedCostMinor: Long = 0,
    val allocationMethod: String = "BY_VALUE",
    val currencyCode: String = "INR",
    val exchangeRate: String = "1",
    val notes: String = "",
    val status: String = "CONFIRMED", // CONFIRMED | CANCELLED
    val createdAtMillis: Long = 0
)

@Entity(
    tableName = "purchase_lines",
    foreignKeys = [
        ForeignKey(PurchaseBatchEntity::class, ["id"], ["batchId"]),
        ForeignKey(ProductEntity::class, ["id"], ["productId"])
    ],
    indices = [Index("batchId"), Index("productId")]
)
data class PurchaseLineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: Long,
    val productId: Long,
    val qty: Int,
    val unitPriceMinor: Long,
    val allocatedShippingMinor: Long = 0,
    val allocatedOtherMinor: Long = 0,
    val landedTotalMinor: Long = 0,
    val landedPerUnitMinor: Long = 0,
    val plannedSellingPriceMinor: Long = 0
)

@Entity(
    tableName = "shipping_allocations",
    foreignKeys = [
        ForeignKey(PurchaseBatchEntity::class, ["id"], ["batchId"]),
        ForeignKey(PurchaseLineEntity::class, ["id"], ["purchaseLineId"])
    ],
    indices = [Index("batchId"), Index("purchaseLineId")]
)
data class ShippingAllocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: Long,
    val purchaseLineId: Long,
    val productId: Long,
    val allocatedShippingMinor: Long,
    val allocatedOtherMinor: Long,
    val shippingPerUnitMinor: Long
)

/** A FIFO cost layer. Created by a purchase line, a positive adjustment, or
 *  as a negative placeholder when negative stock is explicitly allowed. */
@Entity(
    tableName = "stock_layers",
    foreignKeys = [ForeignKey(ProductEntity::class, ["id"], ["productId"])],
    indices = [Index("productId"), Index("purchaseLineId")]
)
data class StockLayerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val purchaseLineId: Long? = null,
    val batchId: Long? = null,
    val dateEpochDay: Long,
    val qtyReceived: Int,
    val qtyRemaining: Int,
    val costRemainingMinor: Long
)

@Entity(tableName = "sales", indices = [Index("dateEpochDay")])
data class SaleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateEpochDay: Long,
    val channel: String = "",
    val orderNumber: String = "",
    val customerRef: String = "",
    val paymentStatus: String = "PAID",
    val notes: String = "",
    val status: String = "COMPLETED", // COMPLETED | CANCELLED
    val createdAtMillis: Long = 0
)

@Entity(
    tableName = "sale_lines",
    foreignKeys = [
        ForeignKey(SaleEntity::class, ["id"], ["saleId"]),
        ForeignKey(ProductEntity::class, ["id"], ["productId"])
    ],
    indices = [Index("saleId"), Index("productId")]
)
data class SaleLineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    val productId: Long,
    val qty: Int,
    val unitPriceMinor: Long,
    val discountMinor: Long = 0,
    val additionalExpenseMinor: Long = 0
)

/** Records the exact historical landed cost assigned to units of a sale line. */
@Entity(
    tableName = "sale_cost_assignments",
    foreignKeys = [ForeignKey(SaleLineEntity::class, ["id"], ["saleLineId"])],
    indices = [Index("saleLineId"), Index("stockLayerId")]
)
data class SaleCostAssignmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleLineId: Long,
    val saleId: Long,
    val stockLayerId: Long,
    val purchaseLineId: Long? = null,
    val productId: Long,
    val qty: Int,
    val costMinor: Long
)

@Entity(
    tableName = "returns",
    foreignKeys = [
        ForeignKey(SaleEntity::class, ["id"], ["saleId"]),
        ForeignKey(SaleLineEntity::class, ["id"], ["saleLineId"])
    ],
    indices = [Index("saleId"), Index("saleLineId"), Index("dateEpochDay")]
)
data class ReturnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    val saleLineId: Long,
    val productId: Long,
    val dateEpochDay: Long,
    val qty: Int,
    val refundMinor: Long,
    val restockSellable: Boolean = true,
    val restoredCostMinor: Long = 0,
    val status: String = "ACTIVE", // ACTIVE | CANCELLED
    val notes: String = ""
)

@Entity(tableName = "return_allocations", indices = [Index("returnId"), Index("assignmentId")])
data class ReturnAllocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val returnId: Long,
    val assignmentId: Long,
    val stockLayerId: Long,
    val qty: Int,
    val costMinor: Long
)

@Entity(
    tableName = "inventory_movements",
    foreignKeys = [ForeignKey(ProductEntity::class, ["id"], ["productId"])],
    indices = [Index("productId"), Index("dateEpochDay")]
)
data class InventoryMovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val dateEpochDay: Long,
    val type: String, // PURCHASE | SALE | RETURN_IN | ADJUSTMENT | SALE_CANCEL_RESTORE | PURCHASE_CANCEL
    val qtyDelta: Int,
    val refType: String = "",
    val refId: Long = 0,
    val note: String = "",
    val createdAtMillis: Long = 0
)

@Entity(tableName = "expenses", indices = [Index("dateEpochDay")])
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateEpochDay: Long,
    val category: String,
    val description: String = "",
    val amountMinor: Long
)

@Entity(
    tableName = "stock_adjustments",
    foreignKeys = [ForeignKey(ProductEntity::class, ["id"], ["productId"])],
    indices = [Index("productId"), Index("dateEpochDay")]
)
data class StockAdjustmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val dateEpochDay: Long,
    val qtyDelta: Int,
    val costMinor: Long = 0, // consumed cost (negative adj.) or added cost (positive adj.)
    val reason: String = "",
    val note: String = ""
)

@Entity(
    tableName = "monthly_reports",
    indices = [Index(value = ["yearMonth", "type"], unique = true)]
)
data class MonthlyReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val yearMonth: String,
    val type: String, // EXCEL | PDF
    val fileName: String,
    val status: String = "PENDING", // PENDING | GENERATED | FAILED | NEEDS_ATTENTION
    val generatedAtMillis: Long = 0,
    val fileUri: String = "",
    val fileSize: Long = 0,
    val lastError: String = "",
    val version: Int = 0,
    val regeneratedCount: Int = 0
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val businessName: String = "My Business",
    val currencyCode: String = "INR",
    val currencySymbol: String = "₹",
    val dateFormat: String = "yyyy-MM-dd",
    val decimalPrecision: Int = 2,
    val roundingMode: String = "HALF_UP",
    val defaultAllocationMethod: String = "BY_VALUE",
    val costingMethod: String = "FIFO",
    val allowNegativeStock: Boolean = false,
    val monthlyReportsEnabled: Boolean = true,
    val reportFolderUri: String = "",
    val lowStockAlertsEnabled: Boolean = true,
    val themeMode: String = "SYSTEM" // SYSTEM | LIGHT | DARK
)

@Entity(tableName = "audit_log", indices = [Index("timestampMillis")])
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMillis: Long,
    val entityType: String,
    val entityId: Long,
    val action: String,
    val details: String = ""
)
