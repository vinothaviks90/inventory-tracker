package ca.inventorytracker.ui.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ca.inventorytracker.InventoryApp
import ca.inventorytracker.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

abstract class BaseViewModel(app: Application) : AndroidViewModel(app) {
    val container: AppContainer = (app as InventoryApp).container
    val repo get() = container.repository

    val message = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)

    /** Live app settings (currency symbol etc.), refreshed on every data change. */
    val settingsFlow = MutableStateFlow(ca.inventorytracker.data.AppSettingsEntity())

    init {
        viewModelScope.launch {
            runCatching { settingsFlow.value = repo.settings() }
            repo.dataVersion.collect { runCatching { settingsFlow.value = repo.settings() } }
        }
    }

    fun clearMessage() { message.value = null }

    protected fun runTask(success: String? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            busy.value = true
            try {
                block()
                if (success != null) message.value = success
            } catch (e: Exception) {
                message.value = e.message ?: "Something went wrong"
            } finally {
                busy.value = false
            }
        }
    }

    /** Re-run [block] whenever the repository data version changes. */
    protected fun reloadOnDataChange(block: suspend () -> Unit) {
        viewModelScope.launch {
            repo.dataVersion.collect { runCatching { block() } }
        }
    }
}
