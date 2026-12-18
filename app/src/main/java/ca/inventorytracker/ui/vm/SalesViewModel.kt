package ca.inventorytracker.ui.vm

import android.app.Application
import androidx.lifecycle.viewModelScope
import ca.inventorytracker.data.ReturnEntity
import ca.inventorytracker.data.SaleCostAssignmentEntity
import ca.inventorytracker.data.SaleEntity
import ca.inventorytracker.data.SaleLineEntity
import ca.inventorytracker.data.SaleLineInput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SalesViewModel(app: Application) : BaseViewModel(app) {
    val salesList = repo.observeSales()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val products = repo.observeProducts()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val detail = MutableStateFlow<SaleDetail?>(null)
    val availableByProduct = MutableStateFlow<Map<Long, Int>>(emptyMap())

    data class SaleDetail(
        val sale: SaleEntity,
        val lines: List<SaleLineEntity>,
        val assignmentsByLine: Map<Long, List<SaleCostAssignmentEntity>>,
        val returns: List<ReturnEntity>
    )

    init {
        reloadOnDataChange {
            val d = repo.loadData()
            availableByProduct.value = d.layers.groupBy { it.productId }
                .mapValues { (_, ls) -> ls.sumOf { it.qtyRemaining } }
        }
    }

    fun loadDetail(saleId: Long) {
        viewModelScope.launch {
            val s = repo.saleById(saleId) ?: return@launch
            val lines = repo.linesForSale(saleId)
            detail.value = SaleDetail(
                sale = s, lines = lines,
                assignmentsByLine = lines.associate { it.id to repo.assignmentsForLine(it.id) },
                returns = repo.returnsForSale(saleId)
            )
        }
    }

    fun record(sale: SaleEntity, lines: List<SaleLineInput>, onDone: () -> Unit) =
        runTask("Sale recorded — profit calculated") {
            repo.recordSale(sale, lines)
            onDone()
        }

    fun edit(sale: SaleEntity, lines: List<SaleLineInput>, onDone: () -> Unit) =
        runTask("Sale updated — profit recalculated") {
            repo.editSale(sale, lines)
            onDone()
        }

    fun cancel(saleId: Long) = runTask("Sale cancelled — stock restored") {
        repo.cancelSale(saleId)
        loadDetail(saleId)
    }

    fun recordReturn(
        saleLineId: Long, dateEpochDay: Long, qty: Int, refundMinor: Long,
        restockSellable: Boolean, notes: String, saleId: Long
    ) = runTask("Return recorded") {
        repo.recordReturn(saleLineId, dateEpochDay, qty, refundMinor, restockSellable, notes)
        loadDetail(saleId)
    }
}
