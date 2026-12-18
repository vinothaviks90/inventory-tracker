package ca.inventorytracker.ui.vm

import android.app.Application
import androidx.lifecycle.viewModelScope
import ca.inventorytracker.data.AppSettingsEntity
import ca.inventorytracker.data.AuditLogEntity
import ca.inventorytracker.data.ExpenseEntity
import ca.inventorytracker.data.InventoryMovementEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ExpensesViewModel(app: Application) : BaseViewModel(app) {
    val expenses = repo.observeExpenses()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings = MutableStateFlow(AppSettingsEntity())

    init { reloadOnDataChange { settings.value = repo.settings() } }

    fun save(e: ExpenseEntity) = runTask("Expense saved") { repo.saveExpense(e) }
    fun delete(e: ExpenseEntity) = runTask("Expense deleted") { repo.deleteExpense(e) }
}

class SettingsViewModel(app: Application) : BaseViewModel(app) {
    val settings = MutableStateFlow(AppSettingsEntity())

    init {
        viewModelScope.launch {
            repo.observeSettings().collect { if (it != null) settings.value = it }
        }
        viewModelScope.launch { settings.value = repo.settings() }
    }

    fun save(s: AppSettingsEntity) = runTask("Settings saved") { repo.saveSettings(s) }

    fun setReportFolder(uriString: String) = runTask("Report folder updated") {
        val current = repo.settings()
        repo.saveSettings(current.copy(reportFolderUri = uriString))
        settings.value = current.copy(reportFolderUri = uriString)
    }
}

class HistoryViewModel(app: Application) : BaseViewModel(app) {
    val movements = repo.observeMovements()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList<InventoryMovementEntity>())
    val audit = repo.observeAudit()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList<AuditLogEntity>())
    val productNames = MutableStateFlow<Map<Long, String>>(emptyMap())

    init {
        reloadOnDataChange {
            productNames.value = repo.loadData().products.associate { it.id to it.name }
        }
    }
}
