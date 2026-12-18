package ca.inventorytracker.di

import android.content.Context
import ca.inventorytracker.data.InventoryDatabase
import ca.inventorytracker.data.InventoryRepository
import ca.inventorytracker.reports.BackupManager
import ca.inventorytracker.reports.ExcelImporter
import ca.inventorytracker.reports.ReportService
import ca.inventorytracker.reports.StorageHelper

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database: InventoryDatabase = InventoryDatabase.get(appContext)
    val repository: InventoryRepository = InventoryRepository(database)
    val storage: StorageHelper = StorageHelper(appContext)
    val reportService: ReportService = ReportService(appContext, repository, storage)
    val backupManager: BackupManager = BackupManager(repository)
    val excelImporter: ExcelImporter = ExcelImporter(repository)
}
