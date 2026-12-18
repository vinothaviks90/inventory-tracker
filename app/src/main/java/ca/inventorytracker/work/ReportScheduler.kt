package ca.inventorytracker.work

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import ca.inventorytracker.core.Dates
import java.util.concurrent.TimeUnit

object ReportScheduler {
    private const val UNIQUE_NAME = "monthly-report-chain"

    /** Schedule a run shortly after the 1st of next month (local time). Android
     *  may delay background work, so the app also checks for missed reports on
     *  every start — this schedule is the primary trigger, the start-up check
     *  is the recovery path. */
    fun scheduleNext(context: Context) {
        val target = Dates.nextMonthStartMillis() + TimeUnit.HOURS.toMillis(1)
        val delay = (target - System.currentTimeMillis()).coerceAtLeast(TimeUnit.MINUTES.toMillis(15))
        val request = OneTimeWorkRequestBuilder<MonthlyReportWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .addTag("monthly-report")
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.KEEP, request)
    }
}
