package ca.inventorytracker.ui.vm

import android.app.Application
import android.net.Uri
import androidx.lifecycle.viewModelScope
import ca.inventorytracker.core.Dates
import ca.inventorytracker.data.MonthlyReportEntity
import ca.inventorytracker.reports.ImportPreview
import ca.inventorytracker.reports.ReportService
import ca.inventorytracker.reports.StoredFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

class ReportsViewModel(app: Application) : BaseViewModel(app) {
    val reports = repo.observeReports()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val lastFile = MutableStateFlow<StoredFile?>(null)
    val importPreview = MutableStateFlow<ImportPreview?>(null)
    private var importBytes: ByteArray? = null

    /** Months worth showing in Monthly Reports: from earliest activity to last month. */
    val months = MutableStateFlow<List<String>>(emptyList())

    init {
        reloadOnDataChange {
            val d = repo.loadData()
            val activity = (d.batches.map { Dates.monthKey(it.dateEpochDay) } +
                d.sales.map { Dates.monthKey(it.dateEpochDay) })
            val earliest = activity.minOrNull() ?: Dates.previousMonthKey()
            months.value = Dates.monthsBetween(earliest, Dates.previousMonthKey()).reversed()
        }
    }

    fun verified(record: MonthlyReportEntity): MonthlyReportEntity =
        container.reportService.verify(record)

    fun fileExists(uriString: String): Boolean = container.storage.exists(uriString)
    fun fileSize(uriString: String): Long = container.storage.size(uriString)

    fun generateMonth(yearMonth: String, type: String, regenerate: Boolean) =
        runTask("Report ${if (regenerate) "regenerated" else "generated"} for $yearMonth") {
            container.reportService.generateMonthly(yearMonth, type, regenerate)
        }

    fun generateBoth(yearMonth: String, regenerate: Boolean) =
        runTask("Excel + PDF generated for $yearMonth") {
            container.reportService.generateMonthly(yearMonth, ReportService.TYPE_EXCEL, regenerate)
            container.reportService.generateMonthly(yearMonth, ReportService.TYPE_PDF, regenerate)
        }

    fun checkMissed() = runTask("Missed-report check complete") {
        container.reportService.checkMissedReports()
    }

    fun exportMaster() = runTask {
        lastFile.value = container.reportService.generateMasterExcel()
        message.value = "Inventory_Master.xlsx exported"
    }

    fun exportMonthly(yearMonth: String) = runTask {
        val r = container.reportService.generateMonthly(yearMonth, ReportService.TYPE_EXCEL, regenerate = false)
        if (r.status == "GENERATED") {
            lastFile.value = StoredFile(r.fileUri, r.fileSize, r.fileName)
            message.value = "${r.fileName} exported"
        } else {
            message.value = "Export failed: ${r.lastError}"
        }
    }

    fun exportAllMonthly() = runTask("All monthly workbooks exported") {
        for (ym in months.value) {
            container.reportService.generateMonthly(ym, ReportService.TYPE_EXCEL, regenerate = false)
        }
    }

    fun generatePdfMonthly(yearMonth: String) = runTask {
        val r = container.reportService.generateMonthly(yearMonth, ReportService.TYPE_PDF, regenerate = false)
        if (r.status == "GENERATED") {
            lastFile.value = StoredFile(r.fileUri, r.fileSize, r.fileName)
            message.value = "${r.fileName} generated"
        } else {
            message.value = "PDF failed: ${r.lastError}"
        }
    }

    fun generatePdfRange(range: Dates.Range) = runTask("PDF report generated") {
        lastFile.value = container.reportService.generatePdfForRange(range, "Inventory & Profit Report")
    }

    fun exportBackup() = runTask("Backup exported") {
        val bytes = container.backupManager.exportJson()
        val name = "inventory-backup-${System.currentTimeMillis()}.json"
        val settings = repo.settings()
        lastFile.value = if (settings.reportFolderUri.isNotBlank()) {
            container.storage.writeToTree(settings.reportFolderUri, listOf("InventoryTracker", "Backups"), name, StorageHelper_MIME_JSON, bytes)
        } else {
            container.storage.writeToAppStorage("Backups", name, bytes)
        }
    }

    fun previewImport(uri: Uri) = runTask("Import preview ready") {
        val bytes = getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not read the selected file")
        importBytes = bytes
        importPreview.value = container.excelImporter.preview(bytes)
    }

    fun applyImport() = runTask {
        val preview = importPreview.value ?: throw IllegalStateException("No preview")
        val result = container.excelImporter.apply(preview, getApplication())
        importPreview.value = null
        importBytes = null
        message.value = "Imported ${result.products} products, ${result.batches} batches, ${result.sales} sales" +
            if (result.skippedSales > 0) " (${result.skippedSales} sales skipped — stock not traceable)" else ""
    }

    fun restoreBackup(uri: Uri) = runTask {
        val bytes = getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not read the selected file")
        container.backupManager.createInternalBackup(getApplication())
        val result = container.backupManager.restore(bytes)
        message.value = "Backup restored: ${result.products} products, ${result.batches} batches, ${result.sales} sales"
    }

    companion object { const val StorageHelper_MIME_JSON = "application/json" }
}
