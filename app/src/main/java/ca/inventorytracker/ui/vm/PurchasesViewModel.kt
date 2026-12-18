package ca.inventorytracker.ui.vm

import android.app.Application
import androidx.lifecycle.viewModelScope
import ca.inventorytracker.core.AllocationMethod
import ca.inventorytracker.data.ProductEntity
import ca.inventorytracker.data.PurchaseBatchEntity
import ca.inventorytracker.data.PurchaseLineEntity
import ca.inventorytracker.data.PurchaseLineInput
import ca.inventorytracker.data.ShippingAllocationEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PurchasesViewModel(app: Application) : BaseViewModel(app) {
    val batches = repo.observeBatches()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val products = repo.observeProducts()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val detail = MutableStateFlow<BatchDetail?>(null)

    data class BatchDetail(
        val batch: PurchaseBatchEntity,
        val lines: List<PurchaseLineEntity>,
        val allocations: List<ShippingAllocationEntity>
    )

    fun loadDetail(batchId: Long) {
        viewModelScope.launch {
            val b = repo.batchById(batchId) ?: return@launch
            detail.value = BatchDetail(b, repo.linesForBatch(batchId), repo.allocationsForBatch(batchId))
        }
    }

    fun preview(
        lines: List<PurchaseLineInput>, shippingMinor: Long, otherMinor: Long, method: AllocationMethod
    ): List<PurchaseLineEntity> = repo.previewPurchase(lines, shippingMinor, otherMinor, method)

    fun confirm(batch: PurchaseBatchEntity, lines: List<PurchaseLineInput>, onDone: () -> Unit) =
        runTask("Purchase batch saved — inventory updated") {
            if (batch.id == 0L) repo.confirmPurchase(batch, lines) else repo.editPurchase(batch, lines)
            onDone()
        }

    fun cancel(batchId: Long) = runTask("Batch cancelled") { repo.cancelPurchase(batchId) }
}
