package ca.inventorytracker.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<ProductEntity>>
    @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE")
    suspend fun getAll(): List<ProductEntity>
    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun getById(id: Long): ProductEntity?
    @Query("SELECT * FROM products WHERE name LIKE '%' || :q || '%' OR sku LIKE '%' || :q || '%' ORDER BY name")
    suspend fun search(q: String): List<ProductEntity>
    @Insert suspend fun insert(p: ProductEntity): Long
    @Update suspend fun update(p: ProductEntity)
    @Delete suspend fun delete(p: ProductEntity)
}

@Dao
interface PurchaseDao {
    @Query("SELECT * FROM purchase_batches ORDER BY dateEpochDay DESC, id DESC")
    fun observeBatches(): Flow<List<PurchaseBatchEntity>>
    @Query("SELECT * FROM purchase_batches ORDER BY dateEpochDay, id")
    suspend fun getAllBatches(): List<PurchaseBatchEntity>
    @Query("SELECT * FROM purchase_batches WHERE id = :id")
    suspend fun getBatch(id: Long): PurchaseBatchEntity?
    @Insert suspend fun insertBatch(b: PurchaseBatchEntity): Long
    @Update suspend fun updateBatch(b: PurchaseBatchEntity)

    @Query("SELECT * FROM purchase_lines ORDER BY id")
    suspend fun getAllLines(): List<PurchaseLineEntity>
    @Query("SELECT * FROM purchase_lines WHERE batchId = :batchId ORDER BY id")
    suspend fun getLinesForBatch(batchId: Long): List<PurchaseLineEntity>
    @Query("SELECT * FROM purchase_lines WHERE id = :id")
    suspend fun getLine(id: Long): PurchaseLineEntity?
    @Insert suspend fun insertLine(l: PurchaseLineEntity): Long
    @Update suspend fun updateLine(l: PurchaseLineEntity)
    @Query("DELETE FROM purchase_lines WHERE batchId = :batchId")
    suspend fun deleteLinesForBatch(batchId: Long)

    @Query("SELECT * FROM shipping_allocations ORDER BY id")
    suspend fun getAllAllocations(): List<ShippingAllocationEntity>
    @Query("SELECT * FROM shipping_allocations WHERE batchId = :batchId ORDER BY id")
    suspend fun getAllocationsForBatch(batchId: Long): List<ShippingAllocationEntity>
    @Insert suspend fun insertAllocation(a: ShippingAllocationEntity): Long
    @Query("DELETE FROM shipping_allocations WHERE batchId = :batchId")
    suspend fun deleteAllocationsForBatch(batchId: Long)
}

@Dao
interface StockDao {
    @Query("SELECT * FROM stock_layers ORDER BY dateEpochDay, id")
    suspend fun getAllLayers(): List<StockLayerEntity>
    @Query("SELECT * FROM stock_layers WHERE productId = :productId ORDER BY dateEpochDay, id")
    suspend fun getLayersForProduct(productId: Long): List<StockLayerEntity>
    @Query("SELECT * FROM stock_layers WHERE id = :id")
    suspend fun getLayer(id: Long): StockLayerEntity?
    @Insert suspend fun insertLayer(l: StockLayerEntity): Long
    @Update suspend fun updateLayer(l: StockLayerEntity)
    @Query("DELETE FROM stock_layers WHERE batchId = :batchId")
    suspend fun deleteLayersForBatch(batchId: Long)
    @Query("DELETE FROM stock_layers WHERE id = :id")
    suspend fun deleteLayerById(id: Long)

    @Query("SELECT * FROM inventory_movements ORDER BY dateEpochDay DESC, id DESC")
    fun observeMovements(): Flow<List<InventoryMovementEntity>>
    @Query("SELECT * FROM inventory_movements ORDER BY dateEpochDay, id")
    suspend fun getAllMovements(): List<InventoryMovementEntity>
    @Query("SELECT * FROM inventory_movements WHERE productId = :productId ORDER BY dateEpochDay DESC, id DESC")
    suspend fun getMovementsForProduct(productId: Long): List<InventoryMovementEntity>
    @Insert suspend fun insertMovement(m: InventoryMovementEntity): Long
    @Query("DELETE FROM inventory_movements WHERE refType = 'PURCHASE_BATCH' AND refId = :batchId")
    suspend fun deleteMovementsForBatch(batchId: Long)
    @Query("DELETE FROM inventory_movements WHERE refType = 'SALE' AND refId = :saleId")
    suspend fun deleteMovementsForSale(saleId: Long)

    @Query("SELECT * FROM stock_adjustments ORDER BY dateEpochDay, id")
    suspend fun getAllAdjustments(): List<StockAdjustmentEntity>
    @Insert suspend fun insertAdjustment(a: StockAdjustmentEntity): Long
}

@Dao
interface SaleDao {
    @Query("SELECT * FROM sales ORDER BY dateEpochDay DESC, id DESC")
    fun observeSales(): Flow<List<SaleEntity>>
    @Query("SELECT * FROM sales ORDER BY dateEpochDay, id")
    suspend fun getAllSales(): List<SaleEntity>
    @Query("SELECT * FROM sales WHERE id = :id")
    suspend fun getSale(id: Long): SaleEntity?
    @Insert suspend fun insertSale(s: SaleEntity): Long
    @Update suspend fun updateSale(s: SaleEntity)

    @Query("SELECT * FROM sale_lines ORDER BY id")
    suspend fun getAllSaleLines(): List<SaleLineEntity>
    @Query("SELECT * FROM sale_lines WHERE saleId = :saleId ORDER BY id")
    suspend fun getLinesForSale(saleId: Long): List<SaleLineEntity>
    @Query("SELECT * FROM sale_lines WHERE id = :id")
    suspend fun getSaleLine(id: Long): SaleLineEntity?
    @Insert suspend fun insertSaleLine(l: SaleLineEntity): Long
    @Query("DELETE FROM sale_lines WHERE saleId = :saleId")
    suspend fun deleteLinesForSale(saleId: Long)

    @Query("SELECT * FROM sale_cost_assignments ORDER BY id")
    suspend fun getAllAssignments(): List<SaleCostAssignmentEntity>
    @Query("SELECT * FROM sale_cost_assignments WHERE saleLineId = :saleLineId ORDER BY id")
    suspend fun getAssignmentsForLine(saleLineId: Long): List<SaleCostAssignmentEntity>
    @Insert suspend fun insertAssignment(a: SaleCostAssignmentEntity): Long
    @Query("DELETE FROM sale_cost_assignments WHERE saleId = :saleId")
    suspend fun deleteAssignmentsForSale(saleId: Long)

    @Query("SELECT * FROM returns ORDER BY dateEpochDay, id")
    suspend fun getAllReturns(): List<ReturnEntity>
    @Query("SELECT * FROM returns WHERE saleLineId = :saleLineId AND status = 'ACTIVE'")
    suspend fun getActiveReturnsForLine(saleLineId: Long): List<ReturnEntity>
    @Query("SELECT * FROM returns WHERE saleId = :saleId AND status = 'ACTIVE'")
    suspend fun getActiveReturnsForSale(saleId: Long): List<ReturnEntity>
    @Insert suspend fun insertReturn(r: ReturnEntity): Long
    @Update suspend fun updateReturn(r: ReturnEntity)

    @Query("SELECT * FROM return_allocations ORDER BY id")
    suspend fun getAllReturnAllocations(): List<ReturnAllocationEntity>
    @Query("SELECT * FROM return_allocations WHERE assignmentId = :assignmentId")
    suspend fun getReturnAllocationsForAssignment(assignmentId: Long): List<ReturnAllocationEntity>
    @Insert suspend fun insertReturnAllocation(a: ReturnAllocationEntity): Long
}

@Dao
interface MiscDao {
    @Query("SELECT * FROM expenses ORDER BY dateEpochDay DESC, id DESC")
    fun observeExpenses(): Flow<List<ExpenseEntity>>
    @Query("SELECT * FROM expenses ORDER BY dateEpochDay, id")
    suspend fun getAllExpenses(): List<ExpenseEntity>
    @Insert suspend fun insertExpense(e: ExpenseEntity): Long
    @Update suspend fun updateExpense(e: ExpenseEntity)
    @Delete suspend fun deleteExpense(e: ExpenseEntity)

    @Query("SELECT * FROM monthly_reports ORDER BY yearMonth DESC, type")
    fun observeReports(): Flow<List<MonthlyReportEntity>>
    @Query("SELECT * FROM monthly_reports ORDER BY yearMonth, type")
    suspend fun getAllReports(): List<MonthlyReportEntity>
    @Query("SELECT * FROM monthly_reports WHERE yearMonth = :ym AND type = :type")
    suspend fun getReport(ym: String, type: String): MonthlyReportEntity?
    @Insert suspend fun insertReport(r: MonthlyReportEntity): Long
    @Update suspend fun updateReport(r: MonthlyReportEntity)

    @Query("SELECT * FROM app_settings WHERE id = 1")
    fun observeSettings(): Flow<AppSettingsEntity?>
    @Query("SELECT * FROM app_settings WHERE id = 1")
    suspend fun getSettings(): AppSettingsEntity?
    @Insert suspend fun insertSettings(s: AppSettingsEntity)
    @Update suspend fun updateSettings(s: AppSettingsEntity)

    @Query("SELECT * FROM audit_log ORDER BY timestampMillis DESC, id DESC LIMIT 500")
    fun observeAudit(): Flow<List<AuditLogEntity>>
    @Query("SELECT * FROM audit_log ORDER BY timestampMillis, id")
    suspend fun getAllAudit(): List<AuditLogEntity>
    @Insert suspend fun insertAudit(a: AuditLogEntity): Long
}
