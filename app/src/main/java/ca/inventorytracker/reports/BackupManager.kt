package ca.inventorytracker.reports

import android.content.Context
import ca.inventorytracker.data.AppSettingsEntity
import ca.inventorytracker.data.ExpenseEntity
import ca.inventorytracker.data.FullSnapshot
import ca.inventorytracker.data.InventoryMovementEntity
import ca.inventorytracker.data.InventoryRepository
import ca.inventorytracker.data.MonthlyReportEntity
import ca.inventorytracker.data.ProductEntity
import ca.inventorytracker.data.PurchaseBatchEntity
import ca.inventorytracker.data.PurchaseLineEntity
import ca.inventorytracker.data.ReturnAllocationEntity
import ca.inventorytracker.data.ReturnEntity
import ca.inventorytracker.data.SaleCostAssignmentEntity
import ca.inventorytracker.data.SaleEntity
import ca.inventorytracker.data.SaleLineEntity
import ca.inventorytracker.data.ShippingAllocationEntity
import ca.inventorytracker.data.StockAdjustmentEntity
import ca.inventorytracker.data.StockLayerEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class RestoreResult(
    val products: Int, val batches: Int, val sales: Int, val expenses: Int
)

/**
 * Structured, versioned JSON backup of the entire database. Excel and PDF
 * reports are portable business records, but this backup is the complete
 * restore source (brief §19). A recovery backup is always written before a
 * restore replaces live data.
 */
class BackupManager(private val repo: InventoryRepository) {

    companion object { const val BACKUP_VERSION = 1 }

    suspend fun exportJson(): ByteArray {
        val snap = repo.fullSnapshot()
        val reports = repo.allReports()
        val root = JSONObject()
        root.put("version", BACKUP_VERSION)
        root.put("exportedAtMillis", System.currentTimeMillis())
        root.put("products", JSONArray().apply { snap.products.forEach { p ->
            put(JSONObject().apply {
                put("id", p.id); put("name", p.name); put("sku", p.sku); put("category", p.category)
                put("description", p.description); put("defaultSellingPriceMinor", p.defaultSellingPriceMinor)
                put("minStockAlert", p.minStockAlert); put("status", p.status); put("notes", p.notes)
                put("createdAtMillis", p.createdAtMillis)
            }) } })
        root.put("batches", JSONArray().apply { snap.batches.forEach { b ->
            put(JSONObject().apply {
                put("id", b.id); put("dateEpochDay", b.dateEpochDay); put("supplier", b.supplier)
                put("invoiceRef", b.invoiceRef); put("trackingRef", b.trackingRef)
                put("shippingCostMinor", b.shippingCostMinor); put("otherLandedCostMinor", b.otherLandedCostMinor)
                put("allocationMethod", b.allocationMethod); put("currencyCode", b.currencyCode)
                put("exchangeRate", b.exchangeRate); put("notes", b.notes); put("status", b.status)
                put("createdAtMillis", b.createdAtMillis)
            }) } })
        root.put("purchaseLines", JSONArray().apply { snap.purchaseLines.forEach { l ->
            put(JSONObject().apply {
                put("id", l.id); put("batchId", l.batchId); put("productId", l.productId); put("qty", l.qty)
                put("unitPriceMinor", l.unitPriceMinor); put("allocatedShippingMinor", l.allocatedShippingMinor)
                put("allocatedOtherMinor", l.allocatedOtherMinor); put("landedTotalMinor", l.landedTotalMinor)
                put("landedPerUnitMinor", l.landedPerUnitMinor); put("plannedSellingPriceMinor", l.plannedSellingPriceMinor)
            }) } })
        root.put("allocations", JSONArray().apply { snap.allocations.forEach { a ->
            put(JSONObject().apply {
                put("id", a.id); put("batchId", a.batchId); put("purchaseLineId", a.purchaseLineId)
                put("productId", a.productId); put("allocatedShippingMinor", a.allocatedShippingMinor)
                put("allocatedOtherMinor", a.allocatedOtherMinor); put("shippingPerUnitMinor", a.shippingPerUnitMinor)
            }) } })
        root.put("layers", JSONArray().apply { snap.layers.forEach { l ->
            put(JSONObject().apply {
                put("id", l.id); put("productId", l.productId)
                if (l.purchaseLineId != null) put("purchaseLineId", l.purchaseLineId) else put("purchaseLineId", JSONObject.NULL)
                if (l.batchId != null) put("batchId", l.batchId) else put("batchId", JSONObject.NULL)
                put("dateEpochDay", l.dateEpochDay); put("qtyReceived", l.qtyReceived)
                put("qtyRemaining", l.qtyRemaining); put("costRemainingMinor", l.costRemainingMinor)
            }) } })
        root.put("sales", JSONArray().apply { snap.sales.forEach { s ->
            put(JSONObject().apply {
                put("id", s.id); put("dateEpochDay", s.dateEpochDay); put("channel", s.channel)
                put("orderNumber", s.orderNumber); put("customerRef", s.customerRef)
                put("paymentStatus", s.paymentStatus); put("notes", s.notes); put("status", s.status)
                put("createdAtMillis", s.createdAtMillis)
            }) } })
        root.put("saleLines", JSONArray().apply { snap.saleLines.forEach { l ->
            put(JSONObject().apply {
                put("id", l.id); put("saleId", l.saleId); put("productId", l.productId); put("qty", l.qty)
                put("unitPriceMinor", l.unitPriceMinor); put("discountMinor", l.discountMinor)
                put("additionalExpenseMinor", l.additionalExpenseMinor)
            }) } })
        root.put("assignments", JSONArray().apply { snap.assignments.forEach { a ->
            put(JSONObject().apply {
                put("id", a.id); put("saleLineId", a.saleLineId); put("saleId", a.saleId)
                put("stockLayerId", a.stockLayerId)
                if (a.purchaseLineId != null) put("purchaseLineId", a.purchaseLineId) else put("purchaseLineId", JSONObject.NULL)
                put("productId", a.productId); put("qty", a.qty); put("costMinor", a.costMinor)
            }) } })
        root.put("returns", JSONArray().apply { snap.returns.forEach { r ->
            put(JSONObject().apply {
                put("id", r.id); put("saleId", r.saleId); put("saleLineId", r.saleLineId); put("productId", r.productId)
                put("dateEpochDay", r.dateEpochDay); put("qty", r.qty); put("refundMinor", r.refundMinor)
                put("restockSellable", r.restockSellable); put("restoredCostMinor", r.restoredCostMinor)
                put("status", r.status); put("notes", r.notes)
            }) } })
        root.put("returnAllocations", JSONArray().apply { snap.returnAllocations.forEach { a ->
            put(JSONObject().apply {
                put("id", a.id); put("returnId", a.returnId); put("assignmentId", a.assignmentId)
                put("stockLayerId", a.stockLayerId); put("qty", a.qty); put("costMinor", a.costMinor)
            }) } })
        root.put("movements", JSONArray().apply { snap.movements.forEach { m ->
            put(JSONObject().apply {
                put("id", m.id); put("productId", m.productId); put("dateEpochDay", m.dateEpochDay)
                put("type", m.type); put("qtyDelta", m.qtyDelta); put("refType", m.refType)
                put("refId", m.refId); put("note", m.note); put("createdAtMillis", m.createdAtMillis)
            }) } })
        root.put("expenses", JSONArray().apply { snap.expenses.forEach { e ->
            put(JSONObject().apply {
                put("id", e.id); put("dateEpochDay", e.dateEpochDay); put("category", e.category)
                put("description", e.description); put("amountMinor", e.amountMinor)
            }) } })
        root.put("adjustments", JSONArray().apply { snap.adjustments.forEach { a ->
            put(JSONObject().apply {
                put("id", a.id); put("productId", a.productId); put("dateEpochDay", a.dateEpochDay)
                put("qtyDelta", a.qtyDelta); put("costMinor", a.costMinor); put("reason", a.reason); put("note", a.note)
            }) } })
        root.put("reports", JSONArray().apply { reports.forEach { r ->
            put(JSONObject().apply {
                put("id", r.id); put("yearMonth", r.yearMonth); put("type", r.type); put("fileName", r.fileName)
                put("status", r.status); put("generatedAtMillis", r.generatedAtMillis); put("fileUri", r.fileUri)
                put("fileSize", r.fileSize); put("lastError", r.lastError); put("version", r.version)
                put("regeneratedCount", r.regeneratedCount)
            }) } })
        root.put("settings", JSONObject().apply {
            val s = snap.settings
            put("businessName", s.businessName); put("currencyCode", s.currencyCode); put("currencySymbol", s.currencySymbol)
            put("dateFormat", s.dateFormat); put("decimalPrecision", s.decimalPrecision); put("roundingMode", s.roundingMode)
            put("defaultAllocationMethod", s.defaultAllocationMethod); put("costingMethod", s.costingMethod)
            put("allowNegativeStock", s.allowNegativeStock); put("monthlyReportsEnabled", s.monthlyReportsEnabled)
            put("reportFolderUri", s.reportFolderUri); put("lowStockAlertsEnabled", s.lowStockAlertsEnabled)
            put("themeMode", s.themeMode)
        })
        return root.toString(2).toByteArray(Charsets.UTF_8)
    }

    /** Safety copy kept inside the app before imports and restores. */
    suspend fun createInternalBackup(context: Context): File {
        val dir = File(context.filesDir, "backups").apply { mkdirs() }
        val file = File(dir, "backup-${System.currentTimeMillis()}.json")
        file.writeBytes(exportJson())
        return file
    }

    suspend fun restore(jsonBytes: ByteArray): RestoreResult {
        val root = JSONObject(String(jsonBytes, Charsets.UTF_8))
        val version = root.optInt("version", -1)
        require(version == BACKUP_VERSION) { "Unsupported backup version: $version" }

        fun arr(name: String): JSONArray = root.optJSONArray(name) ?: JSONArray()
        fun JSONObject.longOrNull(key: String): Long? =
            if (isNull(key)) null else optLong(key)

        val products = (0 until arr("products").length()).map { i ->
            val o = arr("products").getJSONObject(i)
            ProductEntity(o.getLong("id"), o.optString("name"), o.optString("sku"), o.optString("category"),
                o.optString("description"), o.optLong("defaultSellingPriceMinor"), o.optInt("minStockAlert"),
                o.optString("status", "ACTIVE"), o.optString("notes"), o.optLong("createdAtMillis"))
        }
        val batches = (0 until arr("batches").length()).map { i ->
            val o = arr("batches").getJSONObject(i)
            PurchaseBatchEntity(o.getLong("id"), o.getLong("dateEpochDay"), o.optString("supplier"),
                o.optString("invoiceRef"), o.optString("trackingRef"), o.optLong("shippingCostMinor"),
                o.optLong("otherLandedCostMinor"), o.optString("allocationMethod", "BY_VALUE"),
                o.optString("currencyCode", "INR"), o.optString("exchangeRate", "1"), o.optString("notes"),
                o.optString("status", "CONFIRMED"), o.optLong("createdAtMillis"))
        }
        val lines = (0 until arr("purchaseLines").length()).map { i ->
            val o = arr("purchaseLines").getJSONObject(i)
            PurchaseLineEntity(o.getLong("id"), o.getLong("batchId"), o.getLong("productId"), o.getInt("qty"),
                o.getLong("unitPriceMinor"), o.optLong("allocatedShippingMinor"), o.optLong("allocatedOtherMinor"),
                o.optLong("landedTotalMinor"), o.optLong("landedPerUnitMinor"), o.optLong("plannedSellingPriceMinor"))
        }
        val allocations = (0 until arr("allocations").length()).map { i ->
            val o = arr("allocations").getJSONObject(i)
            ShippingAllocationEntity(o.getLong("id"), o.getLong("batchId"), o.getLong("purchaseLineId"),
                o.getLong("productId"), o.optLong("allocatedShippingMinor"), o.optLong("allocatedOtherMinor"),
                o.optLong("shippingPerUnitMinor"))
        }
        val layers = (0 until arr("layers").length()).map { i ->
            val o = arr("layers").getJSONObject(i)
            StockLayerEntity(o.getLong("id"), o.getLong("productId"), o.longOrNull("purchaseLineId"),
                o.longOrNull("batchId"), o.getLong("dateEpochDay"), o.getInt("qtyReceived"),
                o.getInt("qtyRemaining"), o.optLong("costRemainingMinor"))
        }
        val sales = (0 until arr("sales").length()).map { i ->
            val o = arr("sales").getJSONObject(i)
            SaleEntity(o.getLong("id"), o.getLong("dateEpochDay"), o.optString("channel"), o.optString("orderNumber"),
                o.optString("customerRef"), o.optString("paymentStatus", "PAID"), o.optString("notes"),
                o.optString("status", "COMPLETED"), o.optLong("createdAtMillis"))
        }
        val saleLines = (0 until arr("saleLines").length()).map { i ->
            val o = arr("saleLines").getJSONObject(i)
            SaleLineEntity(o.getLong("id"), o.getLong("saleId"), o.getLong("productId"), o.getInt("qty"),
                o.getLong("unitPriceMinor"), o.optLong("discountMinor"), o.optLong("additionalExpenseMinor"))
        }
        val assignments = (0 until arr("assignments").length()).map { i ->
            val o = arr("assignments").getJSONObject(i)
            SaleCostAssignmentEntity(o.getLong("id"), o.getLong("saleLineId"), o.getLong("saleId"),
                o.getLong("stockLayerId"), o.longOrNull("purchaseLineId"), o.getLong("productId"),
                o.getInt("qty"), o.optLong("costMinor"))
        }
        val returns = (0 until arr("returns").length()).map { i ->
            val o = arr("returns").getJSONObject(i)
            ReturnEntity(o.getLong("id"), o.getLong("saleId"), o.getLong("saleLineId"), o.getLong("productId"),
                o.getLong("dateEpochDay"), o.getInt("qty"), o.optLong("refundMinor"),
                o.optBoolean("restockSellable", true), o.optLong("restoredCostMinor"),
                o.optString("status", "ACTIVE"), o.optString("notes"))
        }
        val returnAllocations = (0 until arr("returnAllocations").length()).map { i ->
            val o = arr("returnAllocations").getJSONObject(i)
            ReturnAllocationEntity(o.getLong("id"), o.getLong("returnId"), o.getLong("assignmentId"),
                o.getLong("stockLayerId"), o.getInt("qty"), o.optLong("costMinor"))
        }
        val movements = (0 until arr("movements").length()).map { i ->
            val o = arr("movements").getJSONObject(i)
            InventoryMovementEntity(o.getLong("id"), o.getLong("productId"), o.getLong("dateEpochDay"),
                o.optString("type"), o.getInt("qtyDelta"), o.optString("refType"), o.optLong("refId"),
                o.optString("note"), o.optLong("createdAtMillis"))
        }
        val expenses = (0 until arr("expenses").length()).map { i ->
            val o = arr("expenses").getJSONObject(i)
            ExpenseEntity(o.getLong("id"), o.getLong("dateEpochDay"), o.optString("category"),
                o.optString("description"), o.optLong("amountMinor"))
        }
        val adjustments = (0 until arr("adjustments").length()).map { i ->
            val o = arr("adjustments").getJSONObject(i)
            StockAdjustmentEntity(o.getLong("id"), o.getLong("productId"), o.getLong("dateEpochDay"),
                o.getInt("qtyDelta"), o.optLong("costMinor"), o.optString("reason"), o.optString("note"))
        }
        val reports = (0 until arr("reports").length()).map { i ->
            val o = arr("reports").getJSONObject(i)
            MonthlyReportEntity(o.getLong("id"), o.optString("yearMonth"), o.optString("type"),
                o.optString("fileName"), o.optString("status", "PENDING"), o.optLong("generatedAtMillis"),
                o.optString("fileUri"), o.optLong("fileSize"), o.optString("lastError"),
                o.optInt("version"), o.optInt("regeneratedCount"))
        }
        val so = root.optJSONObject("settings")
        val settings = if (so == null) AppSettingsEntity() else AppSettingsEntity(
            businessName = so.optString("businessName", "My Business"),
            currencyCode = so.optString("currencyCode", "INR"),
            currencySymbol = so.optString("currencySymbol", "₹"),
            dateFormat = so.optString("dateFormat", "yyyy-MM-dd"),
            decimalPrecision = so.optInt("decimalPrecision", 2),
            roundingMode = so.optString("roundingMode", "HALF_UP"),
            defaultAllocationMethod = so.optString("defaultAllocationMethod", "BY_VALUE"),
            costingMethod = so.optString("costingMethod", "FIFO"),
            allowNegativeStock = so.optBoolean("allowNegativeStock", false),
            monthlyReportsEnabled = so.optBoolean("monthlyReportsEnabled", true),
            reportFolderUri = so.optString("reportFolderUri", ""),
            lowStockAlertsEnabled = so.optBoolean("lowStockAlertsEnabled", true),
            themeMode = so.optString("themeMode", "SYSTEM")
        )
        val snap = FullSnapshot(
            data = ca.inventorytracker.core.BusinessData(), // recomputed on next load
            products = products, batches = batches, purchaseLines = lines, allocations = allocations,
            layers = layers, sales = sales, saleLines = saleLines, assignments = assignments,
            returns = returns, returnAllocations = returnAllocations, movements = movements,
            expenses = expenses, adjustments = adjustments, settings = settings
        )
        repo.replaceAllData(snap, reports)
        return RestoreResult(products.size, batches.size, sales.size, expenses.size)
    }
}
