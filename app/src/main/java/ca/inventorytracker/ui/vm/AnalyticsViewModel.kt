package ca.inventorytracker.ui.vm

import android.app.Application
import androidx.lifecycle.viewModelScope
import ca.inventorytracker.core.BusinessData
import ca.inventorytracker.core.CalcEngine
import ca.inventorytracker.core.Dates
import ca.inventorytracker.data.AppSettingsEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class AnalyticsViewModel(app: Application) : BaseViewModel(app) {
    val settings = MutableStateFlow(AppSettingsEntity())
    val preset = MutableStateFlow("Current month")
    val customRange = MutableStateFlow<Dates.Range?>(null)
    val data = MutableStateFlow(BusinessData())
    val rows = MutableStateFlow<List<CalcEngine.ProductRow>>(emptyList())
    val sortBy = MutableStateFlow("Name")
    val stockStatusFilter = MutableStateFlow("All")

    init { reloadOnDataChange { refresh() } }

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

    fun setSort(s: String) { sortBy.value = s; applySort() }
    fun setStockFilter(f: String) { stockStatusFilter.value = f; applySort() }

    fun currentRange(): Dates.Range = customRange.value ?: Dates.rangeFor(preset.value)

    private suspend fun refresh() {
        settings.value = repo.settings()
        data.value = repo.loadData()
        applySort()
    }

    private fun applySort() {
        var r = CalcEngine.productReport(data.value, currentRange())
        r = when (stockStatusFilter.value) {
            "In stock" -> r.filter { it.availableQty > 0 }
            "Out of stock" -> r.filter { it.availableQty <= 0 }
            else -> r
        }
        rows.value = when (sortBy.value) {
            "Profit" -> r.sortedByDescending { it.realizedProfitMinor }
            "Revenue" -> r.sortedByDescending { it.netRevenueMinor }
            "Sold qty" -> r.sortedByDescending { it.soldQty }
            else -> r.sortedBy { it.name.lowercase() }
        }
    }
}
