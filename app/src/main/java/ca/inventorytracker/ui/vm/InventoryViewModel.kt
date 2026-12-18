package ca.inventorytracker.ui.vm

import android.app.Application
import androidx.lifecycle.viewModelScope
import ca.inventorytracker.core.CalcEngine
import ca.inventorytracker.data.InventoryMovementEntity
import ca.inventorytracker.data.ProductEntity
import ca.inventorytracker.data.StockLayerEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class InventoryViewModel(app: Application) : BaseViewModel(app) {
    val products = repo.observeProducts()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings = MutableStateFlow(ca.inventorytracker.data.AppSettingsEntity())
    val stockByProduct = MutableStateFlow<Map<Long, CalcEngine.ProductStock>>(emptyMap())
    val realizedByProduct = MutableStateFlow<Map<Long, Long>>(emptyMap())
    val detail = MutableStateFlow<ProductDetail?>(null)

    data class ProductDetail(
        val product: ProductEntity,
        val stock: CalcEngine.ProductStock?,
        val layers: List<StockLayerEntity>,
        val movements: List<InventoryMovementEntity>,
        val reportRow: CalcEngine.ProductRow?
    )

    init {
        reloadOnDataChange {
            settings.value = repo.settings()
            val d = repo.loadData()
            stockByProduct.value = CalcEngine.currentStock(d)
            realizedByProduct.value = CalcEngine.productReport(d, ca.inventorytracker.core.Dates.Range.ALL)
                .associate { it.productId to it.realizedProfitMinor }
            detail.value?.let { loadDetail(it.product.id) }
        }
    }

    fun loadDetail(productId: Long) {
        viewModelScope.launch {
            val p = repo.productById(productId) ?: return@launch
            val d = repo.loadData()
            detail.value = ProductDetail(
                product = p,
                stock = CalcEngine.currentStock(d)[productId],
                layers = repo.layersForProduct(productId),
                movements = repo.movementsForProduct(productId),
                reportRow = CalcEngine.productReport(d, ca.inventorytracker.core.Dates.Range.ALL)
                    .firstOrNull { it.productId == productId }
            )
        }
    }

    fun saveProduct(p: ProductEntity, onDone: () -> Unit) = runTask("Product saved") {
        repo.saveProduct(p)
        onDone()
    }

    fun recordAdjustment(productId: Long, dateEpochDay: Long, qtyDelta: Int, reason: String, note: String) =
        runTask("Adjustment recorded") {
            repo.recordAdjustment(productId, dateEpochDay, qtyDelta, reason, note)
            loadDetail(productId)
        }
}
