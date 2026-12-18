package ca.inventorytracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    version = 1,
    exportSchema = true,
    entities = [
        ProductEntity::class, PurchaseBatchEntity::class, PurchaseLineEntity::class,
        ShippingAllocationEntity::class, StockLayerEntity::class, SaleEntity::class,
        SaleLineEntity::class, SaleCostAssignmentEntity::class, ReturnEntity::class,
        ReturnAllocationEntity::class, InventoryMovementEntity::class, ExpenseEntity::class,
        StockAdjustmentEntity::class, MonthlyReportEntity::class, AppSettingsEntity::class,
        AuditLogEntity::class
    ]
)
abstract class InventoryDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun purchaseDao(): PurchaseDao
    abstract fun stockDao(): StockDao
    abstract fun saleDao(): SaleDao
    abstract fun miscDao(): MiscDao

    companion object {
        @Volatile private var instance: InventoryDatabase? = null
        fun get(context: Context): InventoryDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext, InventoryDatabase::class.java, "inventory.db"
            ).build().also { instance = it }
        }
    }
}
