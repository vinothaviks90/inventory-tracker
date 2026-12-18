package ca.inventorytracker.data

import androidx.room.withTransaction
import ca.inventorytracker.core.AllocationEngine
import ca.inventorytracker.core.AllocationMethod
import ca.inventorytracker.core.AssignmentDto
import ca.inventorytracker.core.AdjustmentDto
import ca.inventorytracker.core.BusinessData
import ca.inventorytracker.core.Dates
import ca.inventorytracker.core.ExpenseDto
import ca.inventorytracker.core.FifoEngine
import ca.inventorytracker.core.Money
import ca.inventorytracker.core.MovementDto
import ca.inventorytracker.core.ProductDto
import ca.inventorytracker.core.PurchaseBatchDto
import ca.inventorytracker.core.PurchaseLineDto
import ca.inventorytracker.core.ReturnDto
import ca.inventorytracker.core.SaleDto
import ca.inventorytracker.core.SaleLineDto
import ca.inventorytracker.core.StockLayerDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Input for one purchase line in the batch editor. */
data class PurchaseLineInput(
    val productId: Long,
    val qty: Int,
    val unitPriceMinor: Long,
    val plannedSellingPriceMinor: Long
)

/** Input for one sale line in the sale editor. */
data class SaleLineInput(
    val productId: Long,
    val qty: Int,
    val unitPriceMinor: Long,
    val discountMinor: Long = 0,
    val additionalExpenseMinor: Long = 0
)

class InventoryRepository(private val db: InventoryDatabase) {

    /** Bumped after every mutation; ViewModels observe it to reload snapshots. */
    val dataVersion = MutableStateFlow(0)
    private fun bump() { dataVersion.value += 1 }

    private val products = db.productDao()
    private val purchases = db.purchaseDao()
    private val stock = db.stockDao()
    private val sales = db.saleDao()
    private val misc = db.miscDao()

    // ---------- settings ----------
    suspend fun settings(): AppSettingsEntity {
        misc.getSettings()?.let { return it }
        val def = AppSettingsEntity()
        misc.insertSettings(def)
        return def
    }
    suspend fun saveSettings(s: AppSettingsEntity) { misc.updateSettings(s); bump() }
    fun observeSettings() = misc.observeSettings()

    // ---------- observation ----------
    fun observeProducts() = products.observeAll()
    fun observeBatches() = purchases.observeBatches()
    fun observeSales() = sales.observeSales()
    fun observeExpenses() = misc.observeExpenses()
    fun observeReports() = misc.observeReports()
    fun observeMovements() = stock.observeMovements()
    fun observeAudit() = misc.observeAudit()

    suspend fun productById(id: Long) = products.getById(id)
    suspend fun batchById(id: Long) = purchases.getBatch(id)
    suspend fun linesForBatch(id: Long) = purchases.getLinesForBatch(id)
    suspend fun allocationsForBatch(id: Long) = purchases.getAllocationsForBatch(id)
    suspend fun saleById(id: Long) = sales.getSale(id)
    suspend fun linesForSale(id: Long) = sales.getLinesForSale(id)
    suspend fun assignmentsForLine(id: Long) = sales.getAssignmentsForLine(id)
    suspend fun returnsForSale(id: Long) = sales.getActiveReturnsForSale(id)
    suspend fun layersForProduct(id: Long) = stock.getLayersForProduct(id)
    suspend fun movementsForProduct(id: Long) = stock.getMovementsForProduct(id)
    suspend fun getReport(ym: String, type: String) = misc.getReport(ym, type)
    suspend fun allReports() = misc.getAllReports()

    // ---------- snapshot for the calculation engine ----------
    suspend fun loadData(): BusinessData {
        val prods = products.getAll()
        val batches = purchases.getAllBatches()
        val lines = purchases.getAllLines()
        val layers = stock.getAllLayers()
        val allSales = sales.getAllSales()
        val saleLines = sales.getAllSaleLines()
        val assignments = sales.getAllAssignments()
        val returns = sales.getAllReturns()
        val movements = stock.getAllMovements()
        val expenses = misc.getAllExpenses()
        val adjustments = stock.getAllAdjustments()
        val saleIdByLine = saleLines.associate { it.id to it.saleId }
        return BusinessData(
            products = prods.map { ProductDto(it.id, it.name, it.sku, it.category, it.defaultSellingPriceMinor, it.minStockAlert, it.status, it.notes) },
            batches = batches.map { PurchaseBatchDto(it.id, it.dateEpochDay, it.supplier, it.allocationMethod, it.shippingCostMinor, it.otherLandedCostMinor, it.status) },
            purchaseLines = lines.map { PurchaseLineDto(it.id, it.batchId, it.productId, it.qty, it.unitPriceMinor, it.allocatedShippingMinor, it.allocatedOtherMinor, it.landedTotalMinor, it.landedPerUnitMinor, it.plannedSellingPriceMinor) },
            layers = layers.map { StockLayerDto(it.id, it.productId, it.purchaseLineId, it.qtyRemaining, it.costRemainingMinor, it.dateEpochDay) },
            sales = allSales.map { SaleDto(it.id, it.dateEpochDay, it.channel, it.status) },
            saleLines = saleLines.map { SaleLineDto(it.id, it.saleId, it.productId, it.qty, it.unitPriceMinor, it.discountMinor, it.additionalExpenseMinor) },
            assignments = assignments.map { AssignmentDto(it.id, it.saleLineId, it.saleId, it.stockLayerId, it.purchaseLineId, it.productId, it.qty, it.costMinor) },
            returns = returns.map { ReturnDto(it.id, it.saleId, it.saleLineId, it.productId, it.dateEpochDay, it.qty, it.refundMinor, it.restockSellable, it.restoredCostMinor, it.status) },
            movements = movements.map { MovementDto(it.id, it.productId, it.dateEpochDay, it.type, it.qtyDelta) },
            expenses = expenses.map { ExpenseDto(it.id, it.dateEpochDay, it.category, it.description, it.amountMinor) },
            adjustments = adjustments.map { AdjustmentDto(it.id, it.productId, it.dateEpochDay, it.qtyDelta, it.costMinor, it.reason) }
        ).also { /* saleIdByLine kept for future joins */ saleIdByLine.size }
    }

    private suspend fun audit(type: String, id: Long, action: String, details: String = "") {
        misc.insertAudit(AuditLogEntity(0, System.currentTimeMillis(), type, id, action, details))
    }

    // ---------- products ----------
    suspend fun saveProduct(p: ProductEntity): Long {
        val id = if (p.id == 0L) {
            val newId = products.insert(p.copy(createdAtMillis = System.currentTimeMillis()))
            audit("PRODUCT", newId, "CREATE", p.name)
            newId
        } else {
            products.update(p)
            audit("PRODUCT", p.id, "UPDATE", p.name)
            p.id
        }
        bump(); return id
    }

    // ---------- purchases ----------
    /** Preview allocations + landed costs for the batch editor (no writes). */
    fun previewPurchase(
        lines: List<PurchaseLineInput>, shippingMinor: Long, otherMinor: Long, method: AllocationMethod
    ): List<PurchaseLineEntity> {
        val inputs = lines.map { AllocationEngine.LineInput(it.qty, it.unitPriceMinor) }
        val ship = AllocationEngine.allocate(shippingMinor, inputs, method)
        val other = AllocationEngine.allocate(otherMinor, inputs, method)
        return lines.mapIndexed { i, l ->
            val base = l.qty.toLong() * l.unitPriceMinor
            val landed = base + ship[i].allocatedMinor + other[i].allocatedMinor
            PurchaseLineEntity(
                batchId = 0, productId = l.productId, qty = l.qty, unitPriceMinor = l.unitPriceMinor,
                allocatedShippingMinor = ship[i].allocatedMinor, allocatedOtherMinor = other[i].allocatedMinor,
                landedTotalMinor = landed, landedPerUnitMinor = Money.perUnit(landed, l.qty),
                plannedSellingPriceMinor = l.plannedSellingPriceMinor
            )
        }
    }

    suspend fun confirmPurchase(
        batch: PurchaseBatchEntity, lines: List<PurchaseLineInput>
    ): Long {
        require(lines.isNotEmpty()) { "Add at least one product line" }
        require(lines.all { it.qty > 0 }) { "Every line needs a quantity above zero" }
        val method = runCatching { AllocationMethod.valueOf(batch.allocationMethod) }
            .getOrDefault(AllocationMethod.BY_VALUE)
        val computed = previewPurchase(lines, batch.shippingCostMinor, batch.otherLandedCostMinor, method)
        var batchId = 0L
        db.withTransaction {
            batchId = purchases.insertBatch(batch.copy(status = "CONFIRMED", createdAtMillis = System.currentTimeMillis()))
            computed.forEach { line ->
                val lineId = purchases.insertLine(line.copy(batchId = batchId))
                purchases.insertAllocation(
                    ShippingAllocationEntity(
                        batchId = batchId, purchaseLineId = lineId, productId = line.productId,
                        allocatedShippingMinor = line.allocatedShippingMinor,
                        allocatedOtherMinor = line.allocatedOtherMinor,
                        shippingPerUnitMinor = Money.perUnit(line.allocatedShippingMinor, line.qty)
                    )
                )
                stock.insertLayer(
                    StockLayerEntity(
                        productId = line.productId, purchaseLineId = lineId, batchId = batchId,
                        dateEpochDay = batch.dateEpochDay, qtyReceived = line.qty,
                        qtyRemaining = line.qty, costRemainingMinor = line.landedTotalMinor
                    )
                )
                stock.insertMovement(
                    InventoryMovementEntity(
                        productId = line.productId, dateEpochDay = batch.dateEpochDay,
                        type = "PURCHASE", qtyDelta = line.qty,
                        refType = "PURCHASE_BATCH", refId = batchId,
                        createdAtMillis = System.currentTimeMillis()
                    )
                )
            }
            audit("PURCHASE_BATCH", batchId, "CONFIRM",
                "lines=${lines.size} landed=${computed.sumOf { it.landedTotalMinor }}")
        }
        bump(); return batchId
    }

    /** True when none of the batch's stock has been consumed, returned or adjusted. */
    private suspend fun batchUntouched(batchId: Long): Boolean {
        val lines = purchases.getLinesForBatch(batchId)
        val lineIds = lines.map { it.id }.toSet()
        if (sales.getAllAssignments().any { it.purchaseLineId in lineIds }) return false
        val layers = stock.getAllLayers().filter { it.batchId == batchId }
        return layers.all { it.qtyRemaining == it.qtyReceived }
    }

    suspend fun editPurchase(batch: PurchaseBatchEntity, lines: List<PurchaseLineInput>) {
        check(batchUntouched(batch.id)) {
            "This batch already has sales against its stock, so it can no longer be edited. Cancel is also blocked; record an adjustment instead."
        }
        val method = runCatching { AllocationMethod.valueOf(batch.allocationMethod) }
            .getOrDefault(AllocationMethod.BY_VALUE)
        val computed = previewPurchase(lines, batch.shippingCostMinor, batch.otherLandedCostMinor, method)
        db.withTransaction {
            purchases.updateBatch(batch)
            // Delete order matters: shipping_allocations reference purchase
            // lines by FK, so allocations (and the batch's layers/movements)
            // must go before the lines themselves, or SQLite raises
            // SQLITE_CONSTRAINT_FOREIGNKEY.
            purchases.deleteAllocationsForBatch(batch.id)
            stock.deleteLayersForBatch(batch.id)
            stock.deleteMovementsForBatch(batch.id)
            purchases.deleteLinesForBatch(batch.id)
            computed.forEach { line ->
                val lineId = purchases.insertLine(line.copy(batchId = batch.id))
                purchases.insertAllocation(
                    ShippingAllocationEntity(
                        batchId = batch.id, purchaseLineId = lineId, productId = line.productId,
                        allocatedShippingMinor = line.allocatedShippingMinor,
                        allocatedOtherMinor = line.allocatedOtherMinor,
                        shippingPerUnitMinor = Money.perUnit(line.allocatedShippingMinor, line.qty)
                    )
                )
                stock.insertLayer(
                    StockLayerEntity(
                        productId = line.productId, purchaseLineId = lineId, batchId = batch.id,
                        dateEpochDay = batch.dateEpochDay, qtyReceived = line.qty,
                        qtyRemaining = line.qty, costRemainingMinor = line.landedTotalMinor
                    )
                )
                stock.insertMovement(
                    InventoryMovementEntity(
                        productId = line.productId, dateEpochDay = batch.dateEpochDay,
                        type = "PURCHASE", qtyDelta = line.qty,
                        refType = "PURCHASE_BATCH", refId = batch.id,
                        createdAtMillis = System.currentTimeMillis()
                    )
                )
            }
            audit("PURCHASE_BATCH", batch.id, "EDIT", "allocations recalculated")
        }
        bump()
    }

    suspend fun cancelPurchase(batchId: Long) {
        check(batchUntouched(batchId)) {
            "This batch already has sales against its stock and cannot be cancelled."
        }
        db.withTransaction {
            val batch = purchases.getBatch(batchId) ?: return@withTransaction
            purchases.updateBatch(batch.copy(status = "CANCELLED"))
            purchases.getLinesForBatch(batchId).forEach { line ->
                stock.insertMovement(
                    InventoryMovementEntity(
                        productId = line.productId, dateEpochDay = Dates.todayEpochDay(),
                        type = "PURCHASE_CANCEL", qtyDelta = -line.qty,
                        refType = "PURCHASE_BATCH", refId = batchId,
                        createdAtMillis = System.currentTimeMillis()
                    )
                )
            }
            stock.deleteLayersForBatch(batchId)
            audit("PURCHASE_BATCH", batchId, "CANCEL")
        }
        bump()
    }

    // ---------- sales ----------
    suspend fun recordSale(sale: SaleEntity, lines: List<SaleLineInput>): Long {
        require(lines.isNotEmpty()) { "Add at least one product line" }
        require(lines.all { it.qty > 0 }) { "Every line needs a quantity above zero" }
        val allowNegative = settings().allowNegativeStock
        var saleId = 0L
        db.withTransaction {
            saleId = sales.insertSale(sale.copy(status = "COMPLETED", createdAtMillis = System.currentTimeMillis()))
            applySaleLines(saleId, sale, lines, allowNegative)
            audit("SALE", saleId, "CREATE", "lines=${lines.size}")
        }
        bump(); return saleId
    }

    /** Inserts sale lines and consumes FIFO layers. Must be called inside a transaction. */
    private suspend fun applySaleLines(
        saleId: Long, sale: SaleEntity, lines: List<SaleLineInput>, allowNegative: Boolean
    ) {
            for (input in lines) {
                val saleLineId = sales.insertSaleLine(
                    SaleLineEntity(
                        saleId = saleId, productId = input.productId, qty = input.qty,
                        unitPriceMinor = input.unitPriceMinor, discountMinor = input.discountMinor,
                        additionalExpenseMinor = input.additionalExpenseMinor
                    )
                )
                val layers = fifoLayers(input.productId)
                // Fallback unit cost for shortfall units: newest layer's unit
                // cost, else the product's latest landed unit cost, else 0.
                val fallback = layers.lastOrNull { it.qtyRemaining > 0 }?.perUnitMinor
                    ?: latestLandedPerUnit(input.productId)
                val result = FifoEngine.consume(layers, input.qty, fallback)
                if (result.shortfallQty > 0 && !allowNegative) {
                    throw IllegalStateException(
                        "Not enough stock for product ${input.productId}: short by ${result.shortfallQty} unit(s). Enable negative inventory in Settings to allow this sale."
                    )
                }
                result.updatedLayers.forEach { layer ->
                    if (layer.qtyRemaining != layers.first { it.layerId == layer.layerId }.qtyRemaining ||
                        layer.costRemainingMinor != layers.first { it.layerId == layer.layerId }.costRemainingMinor
                    ) {
                        val entity = stock.getLayer(layer.layerId)!!
                        stock.updateLayer(entity.copy(qtyRemaining = layer.qtyRemaining, costRemainingMinor = layer.costRemainingMinor))
                    }
                }
                result.assignments.forEach { a ->
                    sales.insertAssignment(
                        SaleCostAssignmentEntity(
                            saleLineId = saleLineId, saleId = saleId, stockLayerId = a.layerId,
                            purchaseLineId = a.purchaseLineId, productId = input.productId,
                            qty = a.qty, costMinor = a.costMinor
                        )
                    )
                }
                if (result.shortfallQty > 0) {
                    // Negative-stock placeholder layer keeps available qty honest.
                    val negLayerId = stock.insertLayer(
                        StockLayerEntity(
                            productId = input.productId, purchaseLineId = null, batchId = null,
                            dateEpochDay = sale.dateEpochDay, qtyReceived = -result.shortfallQty,
                            qtyRemaining = -result.shortfallQty, costRemainingMinor = 0
                        )
                    )
                    sales.insertAssignment(
                        SaleCostAssignmentEntity(
                            saleLineId = saleLineId, saleId = saleId, stockLayerId = negLayerId,
                            purchaseLineId = null, productId = input.productId,
                            qty = result.shortfallQty, costMinor = fallback * result.shortfallQty
                        )
                    )
                }
                stock.insertMovement(
                    InventoryMovementEntity(
                        productId = input.productId, dateEpochDay = sale.dateEpochDay,
                        type = "SALE", qtyDelta = -input.qty,
                        refType = "SALE", refId = saleId,
                        createdAtMillis = System.currentTimeMillis()
                    )
                )
            }
    }

    suspend fun cancelSale(saleId: Long) {
        check(sales.getActiveReturnsForSale(saleId).isEmpty()) {
            "This sale has returns recorded. Void those returns before cancelling the sale."
        }
        db.withTransaction {
            val sale = sales.getSale(saleId) ?: return@withTransaction
            check(sale.status != "CANCELLED") { "Sale is already cancelled" }
            for (line in sales.getLinesForSale(saleId)) {
                for (a in sales.getAssignmentsForLine(line.id)) {
                    val layer = stock.getLayer(a.stockLayerId) ?: continue
                    stock.updateLayer(
                        layer.copy(
                            qtyRemaining = layer.qtyRemaining + a.qty,
                            costRemainingMinor = layer.costRemainingMinor + a.costMinor
                        )
                    )
                }
                stock.insertMovement(
                    InventoryMovementEntity(
                        productId = line.productId, dateEpochDay = Dates.todayEpochDay(),
                        type = "SALE_CANCEL_RESTORE", qtyDelta = line.qty,
                        refType = "SALE", refId = saleId,
                        createdAtMillis = System.currentTimeMillis()
                    )
                )
            }
            sales.updateSale(sale.copy(status = "CANCELLED"))
            audit("SALE", saleId, "CANCEL", "stock restored")
        }
        bump()
    }


    /**
     * Edits a sale's details (date, channel, lines, prices). The original FIFO
     * consumption is restored, the old lines/assignments/movements removed,
     * and the edited lines are re-costed through FIFO — all in one
     * transaction, so a failed edit leaves the sale untouched. Blocked when
     * the sale has returns (same rule as cancel) or is already cancelled.
     */
    suspend fun editSale(sale: SaleEntity, lines: List<SaleLineInput>) {
        require(lines.isNotEmpty()) { "Add at least one product line" }
        require(lines.all { it.qty > 0 }) { "Every line needs a quantity above zero" }
        check(sales.getActiveReturnsForSale(sale.id).isEmpty()) {
            "This sale has returns recorded, so it can no longer be edited. Void those returns first, or cancel the sale and record it again."
        }
        val allowNegative = settings().allowNegativeStock
        db.withTransaction {
            val existing = sales.getSale(sale.id) ?: throw IllegalStateException("Sale not found")
            check(existing.status != "CANCELLED") { "A cancelled sale cannot be edited" }
            // 1) Restore the original FIFO consumption to its layers.
            val shortfallLayerIds = mutableSetOf<Long>()
            for (line in sales.getLinesForSale(sale.id)) {
                for (a in sales.getAssignmentsForLine(line.id)) {
                    val layer = stock.getLayer(a.stockLayerId) ?: continue
                    stock.updateLayer(
                        layer.copy(
                            qtyRemaining = layer.qtyRemaining + a.qty,
                            costRemainingMinor = layer.costRemainingMinor + a.costMinor
                        )
                    )
                    if (a.purchaseLineId == null && layer.qtyReceived < 0) {
                        // Negative-stock placeholder created for this sale:
                        // drop it so no phantom cost stays on the books.
                        shortfallLayerIds += layer.id
                    }
                }
            }
            shortfallLayerIds.forEach { stock.deleteLayerById(it) }
            // 2) Remove the old lines, cost assignments and movements.
            sales.deleteAssignmentsForSale(sale.id)
            sales.deleteLinesForSale(sale.id)
            stock.deleteMovementsForSale(sale.id)
            // 3) Save the edited header (including the entry date).
            sales.updateSale(
                sale.copy(status = existing.status, createdAtMillis = existing.createdAtMillis)
            )
            // 4) Re-apply FIFO costing for the edited lines.
            applySaleLines(sale.id, sale, lines, allowNegative)
            audit("SALE", sale.id, "EDIT", "details updated; FIFO re-costed")
        }
        bump()
    }

    suspend fun recordReturn(
        saleLineId: Long, dateEpochDay: Long, qty: Int, refundMinor: Long,
        restockSellable: Boolean, notes: String
    ): Long {
        require(qty > 0) { "Return quantity must be above zero" }
        val line = sales.getSaleLine(saleLineId) ?: throw IllegalStateException("Sale line not found")
        val alreadyReturned = sales.getActiveReturnsForLine(saleLineId).sumOf { it.qty }
        require(qty <= line.qty - alreadyReturned) {
            "Return quantity exceeds the un-returned quantity on this line"
        }
        var returnId = 0L
        db.withTransaction {
            var restoredCost = 0L
            val allocations = mutableListOf<ReturnAllocationEntity>()
            if (restockSellable) {
                var remaining = qty
                // Restore against the most recently consumed layers first.
                val assignments = sales.getAssignmentsForLine(saleLineId).sortedByDescending { it.id }
                for (a in assignments) {
                    if (remaining == 0) break
                    val alreadyRestored = sales.getReturnAllocationsForAssignment(a.id).sumOf { it.qty }
                    val restorable = a.qty - alreadyRestored
                    if (restorable <= 0) continue
                    val take = minOf(remaining, restorable)
                    val cost = FifoEngine.proportionalCost(
                        FifoEngine.Assignment(a.stockLayerId, a.purchaseLineId, a.productId, a.qty, a.costMinor), take
                    )
                    allocations += ReturnAllocationEntity(
                        returnId = 0, assignmentId = a.id, stockLayerId = a.stockLayerId,
                        qty = take, costMinor = cost
                    )
                    restoredCost += cost
                    remaining -= take
                }
                check(remaining == 0) { "Could not trace the original cost layers for this return" }
            }
            returnId = sales.insertReturn(
                ReturnEntity(
                    saleId = line.saleId, saleLineId = saleLineId, productId = line.productId,
                    dateEpochDay = dateEpochDay, qty = qty, refundMinor = refundMinor,
                    restockSellable = restockSellable, restoredCostMinor = restoredCost, notes = notes
                )
            )
            for (alloc in allocations) {
                sales.insertReturnAllocation(alloc.copy(returnId = returnId))
                val layer = stock.getLayer(alloc.stockLayerId) ?: continue
                stock.updateLayer(
                    layer.copy(
                        qtyRemaining = layer.qtyRemaining + alloc.qty,
                        costRemainingMinor = layer.costRemainingMinor + alloc.costMinor
                    )
                )
            }
            if (restockSellable) {
                stock.insertMovement(
                    InventoryMovementEntity(
                        productId = line.productId, dateEpochDay = dateEpochDay,
                        type = "RETURN_IN", qtyDelta = qty,
                        refType = "RETURN", refId = returnId,
                        createdAtMillis = System.currentTimeMillis()
                    )
                )
            }
            audit("RETURN", returnId, "CREATE", "qty=$qty refund=$refundMinor restock=$restockSellable")
        }
        bump(); return returnId
    }

    // ---------- adjustments ----------
    suspend fun recordAdjustment(
        productId: Long, dateEpochDay: Long, qtyDelta: Int, reason: String, note: String
    ) {
        require(qtyDelta != 0) { "Adjustment quantity cannot be zero" }
        val allowNegative = settings().allowNegativeStock
        db.withTransaction {
            var cost = 0L
            if (qtyDelta > 0) {
                val layers = stock.getLayersForProduct(productId)
                val avail = layers.sumOf { it.qtyRemaining }
                val value = layers.sumOf { it.costRemainingMinor }
                val perUnit = if (avail > 0) Money.perUnit(value, avail) else latestLandedPerUnit(productId)
                cost = perUnit * qtyDelta
                stock.insertLayer(
                    StockLayerEntity(
                        productId = productId, purchaseLineId = null, batchId = null,
                        dateEpochDay = dateEpochDay, qtyReceived = qtyDelta,
                        qtyRemaining = qtyDelta, costRemainingMinor = cost
                    )
                )
            } else {
                val layers = fifoLayers(productId)
                val result = FifoEngine.consume(layers, -qtyDelta)
                if (result.shortfallQty > 0 && !allowNegative) {
                    throw IllegalStateException("Adjustment exceeds available stock by ${result.shortfallQty} unit(s)")
                }
                cost = result.cogsMinor
                result.updatedLayers.forEach { layer ->
                    val entity = stock.getLayer(layer.layerId)!!
                    stock.updateLayer(entity.copy(qtyRemaining = layer.qtyRemaining, costRemainingMinor = layer.costRemainingMinor))
                }
                if (result.shortfallQty > 0) {
                    stock.insertLayer(
                        StockLayerEntity(
                            productId = productId, purchaseLineId = null, batchId = null,
                            dateEpochDay = dateEpochDay, qtyReceived = -result.shortfallQty,
                            qtyRemaining = -result.shortfallQty, costRemainingMinor = 0
                        )
                    )
                }
            }
            stock.insertAdjustment(
                StockAdjustmentEntity(
                    productId = productId, dateEpochDay = dateEpochDay, qtyDelta = qtyDelta,
                    costMinor = cost, reason = reason, note = note
                )
            )
            stock.insertMovement(
                InventoryMovementEntity(
                    productId = productId, dateEpochDay = dateEpochDay,
                    type = "ADJUSTMENT", qtyDelta = qtyDelta,
                    refType = "ADJUSTMENT", refId = 0, note = reason,
                    createdAtMillis = System.currentTimeMillis()
                )
            )
            audit("ADJUSTMENT", productId, "CREATE", "delta=$qtyDelta reason=$reason")
        }
        bump()
    }

    // ---------- expenses ----------
    suspend fun saveExpense(e: ExpenseEntity) {
        if (e.id == 0L) misc.insertExpense(e) else misc.updateExpense(e)
        bump()
    }
    suspend fun deleteExpense(e: ExpenseEntity) { misc.deleteExpense(e); bump() }

    // ---------- report registry ----------
    suspend fun upsertReport(r: MonthlyReportEntity) {
        val existing = misc.getReport(r.yearMonth, r.type)
        if (existing == null) misc.insertReport(r) else misc.updateReport(r.copy(id = existing.id))
    }

    // ---------- helpers ----------
    private suspend fun fifoLayers(productId: Long): List<FifoEngine.Layer> =
        stock.getLayersForProduct(productId)
            .sortedWith(compareBy({ it.dateEpochDay }, { it.id }))
            .map { FifoEngine.Layer(it.id, it.purchaseLineId, it.productId, it.qtyRemaining, it.costRemainingMinor, it.dateEpochDay) }

    private suspend fun latestLandedPerUnit(productId: Long): Long {
        val lines = purchases.getAllLines().filter { it.productId == productId }
        if (lines.isEmpty()) return 0L
        val batchDate = purchases.getAllBatches().associate { it.id to it.dateEpochDay }
        return lines.maxByOrNull { batchDate[it.batchId] ?: 0L }?.landedPerUnitMinor ?: 0L
    }

    suspend fun availableQty(productId: Long): Int =
        stock.getLayersForProduct(productId).sumOf { it.qtyRemaining }

    // ---------- raw access for import / backup-restore ----------
    suspend fun <T> tx(block: suspend () -> T): T = db.withTransaction { block() }
    fun bumpAfterExternalChange() = bump()
    suspend fun insertProductRaw(e: ProductEntity) = products.insert(e)
    suspend fun insertBatchRaw(e: PurchaseBatchEntity) = purchases.insertBatch(e)
    suspend fun insertLineRaw(e: PurchaseLineEntity) = purchases.insertLine(e)
    suspend fun insertAllocationRaw(e: ShippingAllocationEntity) = purchases.insertAllocation(e)
    suspend fun insertLayerRaw(e: StockLayerEntity) = stock.insertLayer(e)
    suspend fun updateLayerRaw(e: StockLayerEntity) = stock.updateLayer(e)
    suspend fun insertSaleRaw(e: SaleEntity) = sales.insertSale(e)
    suspend fun insertSaleLineRaw(e: SaleLineEntity) = sales.insertSaleLine(e)
    suspend fun insertAssignmentRaw(e: SaleCostAssignmentEntity) = sales.insertAssignment(e)
    suspend fun insertMovementRaw(e: InventoryMovementEntity) = stock.insertMovement(e)
    suspend fun insertReportRaw(e: MonthlyReportEntity) = misc.insertReport(e)
    suspend fun allLayers() = stock.getAllLayers()
    suspend fun allProductIds(): Set<Long> = products.getAll().map { it.id }.toSet()
    suspend fun allBatchIds(): Set<Long> = purchases.getAllBatches().map { it.id }.toSet()
    suspend fun allSaleIds(): Set<Long> = sales.getAllSales().map { it.id }.toSet()

    /** Replace the whole database with a restored snapshot (FK-safe order). */
    suspend fun replaceAllData(snap: FullSnapshot, reports: List<MonthlyReportEntity>) {
        db.clearAllTables()
        db.withTransaction {
            snap.products.forEach { products.insert(it) }
            snap.batches.forEach { purchases.insertBatch(it) }
            snap.purchaseLines.forEach { purchases.insertLine(it) }
            snap.allocations.forEach { purchases.insertAllocation(it) }
            snap.layers.forEach { stock.insertLayer(it) }
            snap.sales.forEach { sales.insertSale(it) }
            snap.saleLines.forEach { sales.insertSaleLine(it) }
            snap.assignments.forEach { sales.insertAssignment(it) }
            snap.returns.forEach { sales.insertReturn(it) }
            snap.returnAllocations.forEach { sales.insertReturnAllocation(it) }
            snap.movements.forEach { stock.insertMovement(it) }
            snap.expenses.forEach { misc.insertExpense(it) }
            snap.adjustments.forEach { stock.insertAdjustment(it) }
            reports.forEach { misc.insertReport(it) }
            if (misc.getSettings() == null) misc.insertSettings(snap.settings) else misc.updateSettings(snap.settings)
            audit("BACKUP", 0, "RESTORE", "full database restore")
        }
        bump()
    }

    /** Everything the report generators need: engine DTOs + raw entities. */
    suspend fun fullSnapshot(): FullSnapshot = FullSnapshot(
        data = loadData(),
        products = products.getAll(),
        batches = purchases.getAllBatches(),
        purchaseLines = purchases.getAllLines(),
        allocations = purchases.getAllAllocations(),
        layers = stock.getAllLayers(),
        sales = sales.getAllSales(),
        saleLines = sales.getAllSaleLines(),
        assignments = sales.getAllAssignments(),
        returns = sales.getAllReturns(),
        returnAllocations = sales.getAllReturnAllocations(),
        movements = stock.getAllMovements(),
        expenses = misc.getAllExpenses(),
        adjustments = stock.getAllAdjustments(),
        settings = settings()
    )
}

/** Raw entity bundle used by Excel/PDF/backup generators. */
data class FullSnapshot(
    val data: BusinessData,
    val products: List<ProductEntity>,
    val batches: List<PurchaseBatchEntity>,
    val purchaseLines: List<PurchaseLineEntity>,
    val allocations: List<ShippingAllocationEntity>,
    val layers: List<StockLayerEntity>,
    val sales: List<SaleEntity>,
    val saleLines: List<SaleLineEntity>,
    val assignments: List<SaleCostAssignmentEntity>,
    val returns: List<ReturnEntity>,
    val returnAllocations: List<ReturnAllocationEntity> = emptyList(),
    val movements: List<InventoryMovementEntity>,
    val expenses: List<ExpenseEntity>,
    val adjustments: List<StockAdjustmentEntity>,
    val settings: AppSettingsEntity
)
