package ca.inventorytracker.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ca.inventorytracker.InventoryApp

/** Runs the missed-report check (which generates any outstanding monthly
 *  Excel + PDF reports) and chains the next month's run. */
class MonthlyReportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as InventoryApp
        return try {
            app.container.reportService.checkMissedReports()
            ReportScheduler.scheduleNext(applicationContext)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
