package ca.inventorytracker.reports

import android.content.Context
import ca.inventorytracker.core.FifoEngine
import ca.inventorytracker.core.Money
import ca.inventorytracker.data.InventoryMovementEntity
import ca.inventorytracker.data.InventoryRepository
import ca.inventorytracker.data.ProductEntity
import ca.inventorytracker.data.PurchaseBatchEntity
import ca.inventorytracker.data.PurchaseLineEntity
import ca.inventorytracker.data.SaleCostAssignmentEntity
import ca.inventorytracker.data.SaleEntity
import ca.inventorytracker.data.SaleLineEntity
import ca.inventorytracker.data.ShippingAllocationEntity
import ca.inventorytracker.data.StockLayerEntity
import org.apache.poi.ss.usermodel.Cell
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.Row
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.ZoneId

data class ParsedBatch(val batch: PurchaseBatchEntity, val lines: List<PurchaseLineEntity>)
data class ParsedSale(val sale: SaleEntity, val lines: List<SaleLineEntity>)

data class ImportPreview(
    val fatalError: String? = null,
    val newProducts: List<ProductEntity> = emptyList(),
    val duplicateProducts: Int = 0,
    val newBatches: List<ParsedBatch> = emptyList(),
    val duplicateBatches: Int = 0,
    val newSales: List<ParsedSale> = emptyList(),
    val duplicateSales: Int = 0,
    val invalidRows: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
) {
    val canApply: Boolean
        get() = fatalError == null && (newProducts.isNotEmpty() || newBatches.isNotEmpty() || newSales.isNotEmpty())
}

data class ImportResult(
    val products: Int, val batches: Int, val sales: Int, val skippedSales: Int
)

/**
 * Imports a master workbook (the format produced by ExcelExporter).
 *
 * Guarantees:
 *  - Sheet, column and required-field validation before anything is written.
 *  - Duplicate detection by stable ID: records that already exist are skipped,
 *    never overwritten silently.
 *  - A preview is always shown first; applying takes an internal backup, then
 *    writes inside one transaction.
 *  - Purchases recreate FIFO layers; sales are re-costed through the same
 *    FIFO engine in date order. Sales whose stock cannot be traced are
 *    skipped and reported. Returns/refunds are not carried by Excel — they
 *    live in the structured backup (see README).
 */
class ExcelImporter(private val repo: InventoryRepository) {

    companion object {
        // ---------- cell helpers ----------
        private fun cellStr(row: Row, idx: Int): String {
            val c = row.getCell(idx) ?: return ""
            return when (c.cellType) {
                CellType.STRING -> c.stringCellValue.trim()
                CellType.NUMERIC -> {
                    val d = c.numericCellValue
                    if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()
                }
                CellType.BOOLEAN -> c.booleanCellValue.toString()
                else -> ""
            }
        }

        private fun cellLong(row: Row, idx: Int): Long {
            val c = row.getCell(idx) ?: return 0L
            return when (c.cellType) {
                CellType.NUMERIC -> c.numericCellValue.toLong()
                CellType.STRING -> c.stringCellValue.trim().toLongOrNull() ?: 0L
                else -> 0L
            }
        }

        private fun cellMoneyMinor(row: Row, idx: Int): Long {
            val c = row.getCell(idx) ?: return 0L
            return when (c.cellType) {
                CellType.NUMERIC -> Math.round(c.numericCellValue * 100.0)
                CellType.STRING -> Money.parseToMinor(c.stringCellValue) ?: 0L
                else -> 0L
            }
        }

        private fun cellDate(row: Row, idx: Int): LocalDate? {
            val c = row.getCell(idx) ?: return null
            return try {
                when {
                    c.cellType == CellType.NUMERIC && org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(c) ->
                        c.localDateTimeCellValue.toLocalDate()
                    c.cellType == CellType.STRING -> LocalDate.parse(c.stringCellValue.trim().take(10))
                    else -> null
                }
            } catch (e: Exception) { null }
        }

        private fun headerMap(row: Row?): Map<String, Int> {
            if (row == null) return emptyMap()
            val map = mutableMapOf<String, Int>()
            for (i in 0..row.lastCellNum) {
                val v = row.getCell(i)?.takeIf { it.cellType == CellType.STRING }?.stringCellValue?.trim()
                if (!v.isNullOrEmpty()) map[v] = i
            }
            return map
        }

        private fun col(headers: Map<String, Int>, vararg names: String): Int =
            names.firstNotNullOfOrNull { headers[it] } ?: -1

        /** Pure preview against explicit existing-ID sets (unit-testable). */
        fun parseImportPreview(
            bytes: ByteArray,
            existingProductIds: Set<Long>,
            existingBatchIds: Set<Long>,
            existingSaleIds: Set<Long>
        ): ImportPreview {
            val wb = try {
                XSSFWorkbook(ByteArrayInputStream(bytes))
            } catch (e: Exception) {
                return ImportPreview(fatalError = "This file could not be read as an Excel workbook (.xlsx).")
            }
            val invalid = mutableListOf<String>()
            val warnings = mutableListOf<String>()

            // --- products ---
            val newProducts = mutableListOf<ProductEntity>()
            var dupProducts = 0
            val fileProductIds = mutableSetOf<Long>()
            wb.getSheet("Product Master")?.let { sheet ->
                val h = headerMap(sheet.getRow(0))
                val idC = col(h, "Product ID"); val nameC = col(h, "Name")
                if (idC < 0 || nameC < 0) {
                    invalid += "Product Master: required columns 'Product ID' and 'Name' not found"
                } else {
                    for (r in 1..sheet.lastRowNum) {
                        val row = sheet.getRow(r) ?: continue
                        val name = cellStr(row, nameC)
                        if (name.isEmpty()) continue
                        val id = cellLong(row, idC)
                        if (id == 0L) { invalid += "Product Master row ${r + 1}: missing Product ID"; continue }
                        if (id in existingProductIds || id in fileProductIds) { dupProducts++; continue }
                        fileProductIds += id
                        newProducts += ProductEntity(
                            id = id, name = name,
                            sku = cellStr(row, col(h, "SKU")),
                            category = cellStr(row, col(h, "Category")),
                            description = cellStr(row, col(h, "Description")),
                            defaultSellingPriceMinor = cellMoneyMinor(row, col(h, "Default Selling Price")),
                            minStockAlert = cellLong(row, col(h, "Min Stock Alert")).toInt(),
                            status = cellStr(row, col(h, "Status")).ifEmpty { "ACTIVE" },
                            notes = cellStr(row, col(h, "Notes"))
                        )
                    }
                }
            } ?: warnings.add("No 'Product Master' sheet — products will not be imported")
            val knownProductIds = existingProductIds + fileProductIds + newProducts.map { it.id }

            // --- purchase batches + lines ---
            val batchRows = mutableMapOf<Long, PurchaseBatchEntity>()
            wb.getSheet("Purchase Batches")?.let { sheet ->
                val h = headerMap(sheet.getRow(0))
                for (r in 1..sheet.lastRowNum) {
                    val row = sheet.getRow(r) ?: continue
                    val id = cellLong(row, col(h, "Batch ID"))
                    if (id == 0L) continue
                    val date = cellDate(row, col(h, "Date")) ?: LocalDate.of(1970, 1, 1)
                    batchRows[id] = PurchaseBatchEntity(
                        id = id, dateEpochDay = date.toEpochDay(),
                        supplier = cellStr(row, col(h, "Supplier")),
                        invoiceRef = cellStr(row, col(h, "Invoice Ref")),
                        trackingRef = cellStr(row, col(h, "Tracking Ref")),
                        shippingCostMinor = cellMoneyMinor(row, col(h, "Shipping Cost")),
                        otherLandedCostMinor = cellMoneyMinor(row, col(h, "Other Landed Cost")),
                        allocationMethod = cellStr(row, col(h, "Allocation Method")).ifEmpty { "BY_VALUE" },
                        currencyCode = cellStr(row, col(h, "Currency")).ifEmpty { "INR" },
                        exchangeRate = cellStr(row, col(h, "Exchange Rate")).ifEmpty { "1" },
                        notes = cellStr(row, col(h, "Notes")),
                        status = cellStr(row, col(h, "Status")).ifEmpty { "CONFIRMED" }
                    )
                }
            }
            val linesByBatch = mutableMapOf<Long, MutableList<PurchaseLineEntity>>()
            wb.getSheet("Purchase Line Items")?.let { sheet ->
                val h = headerMap(sheet.getRow(0))
                for (r in 1..sheet.lastRowNum) {
                    val row = sheet.getRow(r) ?: continue
                    val lineId = cellLong(row, col(h, "Line ID"))
                    val batchId = cellLong(row, col(h, "Batch ID"))
                    val productId = cellLong(row, col(h, "Product ID"))
                    val qty = cellLong(row, col(h, "Qty")).toInt()
                    if (lineId == 0L || batchId == 0L) continue
                    if (productId !in knownProductIds) {
                        invalid += "Purchase Line Items row ${r + 1}: unknown Product ID $productId — line skipped"
                        continue
                    }
                    if (qty <= 0) {
                        invalid += "Purchase Line Items row ${r + 1}: quantity must be above zero — line skipped"
                        continue
                    }
                    val landedTotal = cellMoneyMinor(row, col(h, "Total Landed Cost"))
                    linesByBatch.getOrPut(batchId) { mutableListOf() } += PurchaseLineEntity(
                        id = lineId, batchId = batchId, productId = productId, qty = qty,
                        unitPriceMinor = cellMoneyMinor(row, col(h, "Unit Price")),
                        allocatedShippingMinor = cellMoneyMinor(row, col(h, "Allocated Shipping")),
                        allocatedOtherMinor = cellMoneyMinor(row, col(h, "Allocated Other")),
                        landedTotalMinor = landedTotal,
                        landedPerUnitMinor = Money.perUnit(landedTotal, qty),
                        plannedSellingPriceMinor = cellMoneyMinor(row, col(h, "Planned Selling Price"))
                    )
                }
            }
            val newBatches = mutableListOf<ParsedBatch>()
            var dupBatches = 0
            for ((batchId, batch) in batchRows) {
                if (batchId in existingBatchIds) { dupBatches++; continue }
                val lines = linesByBatch[batchId].orEmpty()
                if (lines.isEmpty() && batch.status != "CANCELLED") {
                    warnings += "Purchase batch $batchId has no valid lines — skipped"
                    continue
                }
                newBatches += ParsedBatch(batch, lines)
            }

            // --- sales ---
            val saleRows = mutableMapOf<Long, SaleEntity>()
            val saleLinesBySale = mutableMapOf<Long, MutableList<SaleLineEntity>>()
            wb.getSheet("Sales Transactions")?.let { sheet ->
                val h = headerMap(sheet.getRow(0))
                for (r in 1..sheet.lastRowNum) {
                    val row = sheet.getRow(r) ?: continue
                    val saleId = cellLong(row, col(h, "Sale ID"))
                    val lineId = cellLong(row, col(h, "Line ID"))
                    if (saleId == 0L || lineId == 0L) continue
                    val productId = cellLong(row, col(h, "Product ID"))
                    if (productId !in knownProductIds) {
                        invalid += "Sales Transactions row ${r + 1}: unknown Product ID $productId — line skipped"
                        continue
                    }
                    if (!saleRows.containsKey(saleId)) {
                        val date = cellDate(row, col(h, "Date")) ?: LocalDate.of(1970, 1, 1)
                        saleRows[saleId] = SaleEntity(
                            id = saleId, dateEpochDay = date.toEpochDay(),
                            channel = cellStr(row, col(h, "Channel")),
                            orderNumber = cellStr(row, col(h, "Order No")),
                            customerRef = cellStr(row, col(h, "Customer")),
                            paymentStatus = cellStr(row, col(h, "Payment Status")).ifEmpty { "PAID" },
                            status = cellStr(row, col(h, "Sale Status")).ifEmpty { "COMPLETED" }
                        )
                    }
                    saleLinesBySale.getOrPut(saleId) { mutableListOf() } += SaleLineEntity(
                        id = lineId, saleId = saleId, productId = productId,
                        qty = cellLong(row, col(h, "Qty")).toInt(),
                        unitPriceMinor = cellMoneyMinor(row, col(h, "Actual Unit Price")),
                        discountMinor = cellMoneyMinor(row, col(h, "Discount")),
                        additionalExpenseMinor = cellMoneyMinor(row, col(h, "Sales Expense"))
                    )
                }
            }
            val newSales = mutableListOf<ParsedSale>()
            var dupSales = 0
            for ((saleId, sale) in saleRows) {
                if (saleId in existingSaleIds) { dupSales++; continue }
                if (sale.status == "CANCELLED") {
                    warnings += "Sale $saleId is cancelled in the file — skipped (history stays in the source app)"
                    continue
                }
                val lines = saleLinesBySale[saleId].orEmpty()
                if (lines.isEmpty()) continue
                newSales += ParsedSale(sale, lines)
            }

            if (newProducts.isEmpty() && newBatches.isEmpty() && newSales.isEmpty() &&
                dupProducts == 0 && dupBatches == 0 && dupSales == 0
            ) {
                return ImportPreview(
                    fatalError = "No importable records found. Expected the sheets of an Inventory_Master.xlsx export.",
                    invalidRows = invalid, warnings = warnings
                )
            }
            warnings += "Returns and refunds are not carried by Excel files; they are preserved in structured backups."
            return ImportPreview(
                newProducts = newProducts, duplicateProducts = dupProducts,
                newBatches = newBatches.sortedWith(compareBy({ it.batch.dateEpochDay }, { it.batch.id })),
                duplicateBatches = dupBatches,
                newSales = newSales.sortedWith(compareBy({ it.sale.dateEpochDay }, { it.sale.id })),
                duplicateSales = dupSales, invalidRows = invalid, warnings = warnings
            )
        }

    }


    // ---------- preview ----------
    suspend fun preview(bytes: ByteArray): ImportPreview =
        parseImportPreview(bytes, repo.allProductIds(), repo.allBatchIds(), repo.allSaleIds())

    // ---------- apply ----------
    suspend fun apply(preview: ImportPreview, context: Context): ImportResult {
        require(preview.canApply) { "Nothing to import" }
        BackupManager(repo).createInternalBackup(context)
        var skippedSales = 0
        repo.tx {
            preview.newProducts.forEach { repo.insertProductRaw(it) }

            // In-memory FIFO layers: existing stock + imported purchases.
            val layersByProduct = mutableMapOf<Long, MutableList<FifoEngine.Layer>>()
            val layerEntities = mutableMapOf<Long, StockLayerEntity>()
            repo.allLayers().forEach { l ->
                layerEntities[l.id] = l
                layersByProduct.getOrPut(l.productId) { mutableListOf() } +=
                    FifoEngine.Layer(l.id, l.purchaseLineId, l.productId, l.qtyRemaining, l.costRemainingMinor, l.dateEpochDay)
            }
            layersByProduct.values.forEach { it.sortWith(compareBy({ l -> l.dateEpochDay }, { l -> l.layerId })) }

            for (parsed in preview.newBatches) {
                val batch = parsed.batch
                repo.insertBatchRaw(batch)
                for (line in parsed.lines) {
                    repo.insertLineRaw(line)
                    repo.insertAllocationRaw(
                        ShippingAllocationEntity(
                            batchId = batch.id, purchaseLineId = line.id, productId = line.productId,
                            allocatedShippingMinor = line.allocatedShippingMinor,
                            allocatedOtherMinor = line.allocatedOtherMinor,
                            shippingPerUnitMinor = Money.perUnit(line.allocatedShippingMinor, line.qty)
                        )
                    )
                    if (batch.status == "CONFIRMED") {
                        val layerId = repo.insertLayerRaw(
                            StockLayerEntity(
                                productId = line.productId, purchaseLineId = line.id, batchId = batch.id,
                                dateEpochDay = batch.dateEpochDay, qtyReceived = line.qty,
                                qtyRemaining = line.qty, costRemainingMinor = line.landedTotalMinor
                            )
                        )
                        layerEntities[layerId] = StockLayerEntity(
                            id = layerId, productId = line.productId, purchaseLineId = line.id,
                            batchId = batch.id, dateEpochDay = batch.dateEpochDay,
                            qtyReceived = line.qty, qtyRemaining = line.qty,
                            costRemainingMinor = line.landedTotalMinor
                        )
                        layersByProduct.getOrPut(line.productId) { mutableListOf() } +=
                            FifoEngine.Layer(layerId, line.id, line.productId, line.qty, line.landedTotalMinor, batch.dateEpochDay)
                        layersByProduct[line.productId]!!.sortWith(compareBy({ l -> l.dateEpochDay }, { l -> l.layerId }))
                        repo.insertMovementRaw(
                            InventoryMovementEntity(
                                productId = line.productId, dateEpochDay = batch.dateEpochDay,
                                type = "PURCHASE", qtyDelta = line.qty,
                                refType = "PURCHASE_BATCH", refId = batch.id,
                                note = "Excel import", createdAtMillis = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }

            val touchedLayers = mutableSetOf<Long>()
            for (parsed in preview.newSales) {
                // Snapshot in-memory layers; consume line by line against the
                // working copy, and roll the snapshot back if any line of this
                // sale cannot be costed from known stock.
                val snapshot = layersByProduct.mapValues { it.value.toList() }
                var ok = true
                val results = mutableListOf<Pair<SaleLineEntity, FifoEngine.ConsumeResult>>()
                for (line in parsed.lines) {
                    val layers = layersByProduct[line.productId].orEmpty()
                    val available = layers.sumOf { maxOf(0, it.qtyRemaining) }
                    if (line.qty > available) { ok = false; break }
                    val res = FifoEngine.consume(layers, line.qty)
                    results += line to res
                    layersByProduct[line.productId] = res.updatedLayers.toMutableList()
                }
                if (!ok) {
                    layersByProduct.clear()
                    snapshot.forEach { (k, v) -> layersByProduct[k] = v.toMutableList() }
                    skippedSales++
                    continue
                }
                repo.insertSaleRaw(parsed.sale)
                for ((line, res) in results) {
                    repo.insertSaleLineRaw(line)
                    res.assignments.forEach { a ->
                        repo.insertAssignmentRaw(
                            SaleCostAssignmentEntity(
                                saleLineId = line.id, saleId = parsed.sale.id, stockLayerId = a.layerId,
                                purchaseLineId = a.purchaseLineId, productId = line.productId,
                                qty = a.qty, costMinor = a.costMinor
                            )
                        )
                        touchedLayers += a.layerId
                    }
                    res.updatedLayers.forEach { ul -> touchedLayers += ul.layerId }
                    repo.insertMovementRaw(
                        InventoryMovementEntity(
                            productId = line.productId, dateEpochDay = parsed.sale.dateEpochDay,
                            type = "SALE", qtyDelta = -line.qty,
                            refType = "SALE", refId = parsed.sale.id,
                            note = "Excel import", createdAtMillis = System.currentTimeMillis()
                        )
                    )
                }
            }
            // Persist final layer states.
            for ((productId, layers) in layersByProduct) {
                for (l in layers) {
                    if (l.layerId in touchedLayers || preview.newBatches.isNotEmpty()) {
                        val entity = layerEntities[l.layerId] ?: continue
                        if (entity.qtyRemaining != l.qtyRemaining || entity.costRemainingMinor != l.costRemainingMinor) {
                            repo.updateLayerRaw(entity.copy(qtyRemaining = l.qtyRemaining, costRemainingMinor = l.costRemainingMinor))
                        }
                    }
                }
            }
        }
        repo.bumpAfterExternalChange()
        return ImportResult(
            products = preview.newProducts.size,
            batches = preview.newBatches.size,
            sales = preview.newSales.size - skippedSales,
            skippedSales = skippedSales
        )
    }
}
