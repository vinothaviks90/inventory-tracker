package ca.inventorytracker

import android.app.Application
import ca.inventorytracker.di.AppContainer
import ca.inventorytracker.work.ReportScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class InventoryApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ReportScheduler.scheduleNext(this)
        // Missed-report recovery: Android can delay or drop background runs
        // (device off, force-stop), so every app start checks the registry
        // and generates anything outstanding. The registry prevents duplicates.
        appScope.launch {
            runCatching { container.reportService.checkMissedReports() }
        }
    }
}
