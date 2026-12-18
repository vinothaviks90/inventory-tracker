package ca.inventorytracker.ui.vm

import android.app.Application
import androidx.lifecycle.viewModelScope
import ca.inventorytracker.core.BusinessData
import ca.inventorytracker.core.CalcEngine
import ca.inventorytracker.core.Dates
import ca.inventorytracker.data.AppSettingsEntity
import ca.inventorytracker.data.ProductEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class DashboardViewModel(app: Application) : BaseViewModel(app) {
    val settings = MutableStateFlow(AppSettingsEntity())
    val preset = MutableStateFlow("Current month")
    val customRange = MutableStateFlow<Dates.Range?>(null)
    val summary = MutableStateFlow(CalcEngine.PeriodSummary())
    val stock = MutableStateFlow<Map<Long, CalcEngine.ProductStock>>(emptyMap())
    val lowStock = MutableStateFlow<List<ProductEntity>>(emptyList())
    val data = MutableStateFlow(BusinessData())

    init {
        reloadOnDataChange { refresh() }
    }

    fun setPreset(p: String) {
        preset.value = p
        if (p != "Custom") customRange.value = null
        viewModelScope.launch { runCatching { refresh() } }
    }

    fun setCustomRange(range: Dates.Range) {
        customRange.value = range
        preset.value = "Custom"
        viewModelScope.launch { runCatching { refresh() } }
    }

    fun currentRange(): Dates.Range =
        customRange.value ?: Dates.rangeFor(preset.value)

    private suspend fun refresh() {
        settings.value = repo.settings()
        val d = repo.loadData()
        data.value = d
        val range = currentRange()
        summary.value = CalcEngine.periodSummary(d, range)
        stock.value = CalcEngine.currentStock(d)
        val low = CalcEngine.lowStockProducts(d)
        lowStock.value = low.mapNotNull { repo.productById(it.id) }
    }
}
