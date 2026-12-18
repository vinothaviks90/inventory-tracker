package ca.inventorytracker.reports

import android.content.Context
import ca.inventorytracker.core.Dates
import ca.inventorytracker.data.InventoryRepository
import ca.inventorytracker.data.MonthlyReportEntity

/**
 * Generates monthly Excel + PDF reports, keeps the persistent report
 * registry, and recovers missed months. Duplicate prevention: a month/type
 * that already has a GENERATED registry entry backed by an existing file is
 * never regenerated implicitly — only on explicit user request.
 */
class ReportService(
    private val context: Context,
    private val repo: InventoryRepository,
    private val storage: StorageHelper
) {
    companion object {
        const val TYPE_EXCEL = "EXCEL"
        const val TYPE_PDF = "PDF"
        fun excelFileName(yearMonth: String) = "Inventory_Report_${yearMonth.replace("-", "_")}.xlsx"
        fun pdfFileName(yearMonth: String) = "Inventory_Report_${yearMonth.replace("-", "_")}.pdf"
        const val MASTER_FILE_NAME = "Inventory_Master.xlsx"
    }

    private suspend fun writeReportFile(
        yearMonth: String?, fileName: String, mime: String, bytes: ByteArray
    ): StoredFile {
        val settings = repo.settings()
        val year = yearMonth?.take(4)
        val segments = if (yearMonth == null) listOf("InventoryTracker", "Master")
        else listOf("InventoryTracker", "Monthly", year!!)
        val subDir = if (yearMonth == null) "Master" else "Monthly/$year"
        if (settings.reportFolderUri.isNotBlank()) {
            try {
                return storage.writeToTree(settings.reportFolderUri, segments, fileName, mime, bytes)
            } catch (e: Exception) {
                Notifier.notify(
                    context, "Report folder unavailable",
                    "The selected folder could not be written, so $fileName was saved inside the app instead. Data is safe."
                )
            }
        }
        return storage.writeToAppStorage(subDir, fileName, bytes)
    }

    /** Generate (or regenerate) one monthly report. Returns the registry row. */
    suspend fun generateMonthly(yearMonth: String, type: String, regenerate: Boolean = false): MonthlyReportEntity {
        val fileName = if (type == TYPE_EXCEL) excelFileName(yearMonth) else pdfFileName(yearMonth)
        val existing = repo.getReport(yearMonth, type)
        if (!regenerate && existing?.status == "GENERATED" && storage.exists(existing.fileUri)) {
            return existing // already generated and verified — no duplicates
        }
        val base = existing ?: MonthlyReportEntity(yearMonth = yearMonth, type = type, fileName = fileName)
        return try {
            val snap = repo.fullSnapshot()
            val bytes = if (type == TYPE_EXCEL) ExcelExporter.buildMonthly(snap, yearMonth)
            else PdfReportGenerator.build(PdfReportDataFactory.monthly(snap, yearMonth))
            val stored = writeReportFile(
                yearMonth, fileName,
                if (type == TYPE_EXCEL) StorageHelper.MIME_XLSX else StorageHelper.MIME_PDF, bytes
            )
            val updated = base.copy(
                fileName = fileName, status = "GENERATED",
                generatedAtMillis = System.currentTimeMillis(),
                fileUri = stored.uriString, fileSize = stored.sizeBytes, lastError = "",
                version = if (existing?.status == "GENERATED") base.version + 1 else maxOf(1, base.version),
                regeneratedCount = if (regenerate && existing?.status == "GENERATED") base.regeneratedCount + 1 else base.regeneratedCount
            )
            repo.upsertReport(updated)
            repo.getReport(yearMonth, type) ?: updated
        } catch (e: Exception) {
            val failed = base.copy(
                fileName = fileName, status = "FAILED",
                lastError = e.message ?: e.javaClass.simpleName
            )
            repo.upsertReport(failed)
            Notifier.notify(context, "Monthly report failed", "$fileName could not be generated: ${failed.lastError}")
            repo.getReport(yearMonth, type) ?: failed
        }
    }

    suspend fun generateMasterExcel(): StoredFile {
        val snap = repo.fullSnapshot()
        return writeReportFile(null, MASTER_FILE_NAME, StorageHelper.MIME_XLSX, ExcelExporter.buildMaster(snap))
    }

    suspend fun generatePdfForRange(range: Dates.Range, title: String): StoredFile {
        val snap = repo.fullSnapshot()
        val bytes = PdfReportGenerator.build(PdfReportDataFactory.forRange(snap, range, title))
        val name = "Inventory_Report_${Dates.format(range.fromEpochDay)}_to_${Dates.format(range.toEpochDay)}.pdf"
        return writeReportFile(null, name, StorageHelper.MIME_PDF, bytes)
    }

    /**
     * Find months that should have reports but don't, and generate them.
     * Covers every month from the first recorded activity through last month.
     * Safe to call on every app start: the registry prevents duplicates.
     * Returns the months that were generated by this call.
     */
    suspend fun checkMissedReports(): List<String> {
        val settings = repo.settings()
        if (!settings.monthlyReportsEnabled) return emptyList()
        val data = repo.loadData()
        val activityMonths = (data.batches.map { Dates.monthKey(it.dateEpochDay) } +
            data.sales.map { Dates.monthKey(it.dateEpochDay) })
        val earliest = activityMonths.minOrNull()
        val through = Dates.previousMonthKey()
        val generatedExcel = repo.allReports()
            .filter { it.type == TYPE_EXCEL && it.status == "GENERATED" && storage.exists(it.fileUri) }
            .map { it.yearMonth }.toSet()
        val generatedPdf = repo.allReports()
            .filter { it.type == TYPE_PDF && it.status == "GENERATED" && storage.exists(it.fileUri) }
            .map { it.yearMonth }.toSet()
        val candidateMonths = Dates.monthsMissing(earliest, through, generatedExcel intersect generatedPdf)
        val done = mutableListOf<String>()
        for (ym in candidateMonths) {
            if (ym !in generatedExcel) generateMonthly(ym, TYPE_EXCEL)
            if (ym !in generatedPdf) generateMonthly(ym, TYPE_PDF)
            val ex = repo.getReport(ym, TYPE_EXCEL)
            val pdf = repo.getReport(ym, TYPE_PDF)
            if (ex?.status == "GENERATED" && pdf?.status == "GENERATED") {
                done += ym
                Notifier.notify(context, "Monthly reports ready", "Inventory_Report_${ym.replace("-", "_")} (Excel + PDF) generated.")
            }
        }
        return done
    }

    /** Verify a registry entry against the real file system. */
    fun verify(record: MonthlyReportEntity): MonthlyReportEntity {
        if (record.status == "GENERATED" && !storage.exists(record.fileUri)) {
            return record.copy(status = "NEEDS_ATTENTION", lastError = "File missing at the recorded destination")
        }
        return record
    }
}
