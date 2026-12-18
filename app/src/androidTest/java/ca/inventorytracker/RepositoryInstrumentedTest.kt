package ca.inventorytracker

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.inventorytracker.core.AllocationMethod
import ca.inventorytracker.core.CalcEngine
import ca.inventorytracker.core.Dates
import ca.inventorytracker.data.InventoryDatabase
import ca.inventorytracker.data.InventoryRepository
import ca.inventorytracker.data.ProductEntity
import ca.inventorytracker.data.PurchaseBatchEntity
import ca.inventorytracker.data.PurchaseLineInput
import ca.inventorytracker.data.SaleEntity
import ca.inventorytracker.data.SaleLineInput
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * On-device integration tests (require an emulator/device): full workflow
 * purchase -> FIFO sale -> return -> cancel, plus a migration smoke check
 * that the v1 schema creates cleanly. In the build sandbox these compile but
 * are not executed (no emulator); see BUILD-REPORT.md.
 */
@RunWith(AndroidJUnit4::class)
class RepositoryInstrumentedTest {
    private lateinit var db: InventoryDatabase
    private lateinit var repo: InventoryRepository

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, InventoryDatabase::class.java).build()
        repo = InventoryRepository(db)
    }

    @Test fun fullWorkflow() = runBlocking {
        val productId = repo.saveProduct(ProductEntity(name = "Widget", defaultSellingPriceMinor = 50000, minStockAlert = 2))
        val today = LocalDate.now().toEpochDay()
        repo.confirmPurchase(
            PurchaseBatchEntity(dateEpochDay = today - 10, supplier = "S", shippingCostMinor = 10000, allocationMethod = "BY_VALUE"),
            listOf(PurchaseLineInput(productId, 10, 20000, 50000))
        )
        assertEquals(10, repo.availableQty(productId))
        val saleId = repo.recordSale(
            SaleEntity(dateEpochDay = today),
            listOf(SaleLineInput(productId, 4, 50000, 0, 0))
        )
        assertEquals(6, repo.availableQty(productId))
        val data = repo.loadData()
        val summary = CalcEngine.periodSummary(data, Dates.Range.ALL)
        // Landed/unit = (200000 + 10000) / 10 = 21000; COGS = 4 x 21000 = 84000
        assertEquals(84000L, summary.cogsMinor)
        assertEquals(200000L - 84000L, summary.realizedProfitMinor)

        val lineId = repo.linesForSale(saleId).first().id
        repo.recordReturn(lineId, today, 1, 50000, restockSellable = true, notes = "")
        assertEquals(7, repo.availableQty(productId))

        repo.cancelSale(saleId)
        assertEquals(10, repo.availableQty(productId))
        val after = CalcEngine.periodSummary(repo.loadData(), Dates.Range.ALL)
        assertEquals(0L, after.grossSalesMinor)
        assertTrue(after.unitsSold == 0)
    }

    @Test fun oversellBlockedByDefault() = runBlocking {
        val productId = repo.saveProduct(ProductEntity(name = "Gadget", defaultSellingPriceMinor = 1000))
        var threw = false
        try {
            repo.recordSale(SaleEntity(dateEpochDay = LocalDate.now().toEpochDay()),
                listOf(SaleLineInput(productId, 1, 1000)))
        } catch (e: Exception) { threw = true }
        assertTrue(threw)
    }

    @Test fun editPurchaseRecalculatesWithoutFkError() = runBlocking {
        // Regression for the v1.0.1 bug: editPurchase deleted purchase_lines
        // before the shipping_allocations that reference them (FK 787).
        val p = repo.saveProduct(ProductEntity(name = "Flask", defaultSellingPriceMinor = 1000))
        val today = LocalDate.now().toEpochDay()
        val batchId = repo.confirmPurchase(
            PurchaseBatchEntity(dateEpochDay = today, supplier = "S", shippingCostMinor = 350000, allocationMethod = "BY_VALUE"),
            listOf(PurchaseLineInput(p, 500, 300, 1000))
        )
        assertEquals(500, repo.availableQty(p))
        val batch = repo.batchById(batchId)!!
        repo.editPurchase(
            batch.copy(shippingCostMinor = 100000),
            listOf(PurchaseLineInput(p, 400, 300, 1000))
        )
        assertEquals(400, repo.availableQty(p))
        val lines = repo.linesForBatch(batchId)
        assertEquals(1, lines.size)
        // Landed = 400*300 + 100000 = 220000
        assertEquals(220000L, lines.first().landedTotalMinor)
        val allocs = repo.allocationsForBatch(batchId)
        assertEquals(1, allocs.size)
        assertEquals(100000L, allocs.first().allocatedShippingMinor)
    }

    @Test fun editSaleFetchesEntryAndRecosts() = runBlocking {
        val p = repo.saveProduct(ProductEntity(name = "Kettle", defaultSellingPriceMinor = 4000))
        val today = LocalDate.now().toEpochDay()
        repo.confirmPurchase(
            PurchaseBatchEntity(dateEpochDay = today - 5, supplier = "S", shippingCostMinor = 0, allocationMethod = "BY_VALUE"),
            listOf(PurchaseLineInput(p, 10, 2000, 4000))
        )
        val saleId = repo.recordSale(
            SaleEntity(dateEpochDay = today - 2, channel = "Shop"),
            listOf(SaleLineInput(p, 4, 4000, 0, 0))
        )
        assertEquals(6, repo.availableQty(p))
        // Edit: move the entry date, change channel, sell 6 instead of 4.
        val original = repo.saleById(saleId)!!
        repo.editSale(
            original.copy(dateEpochDay = today - 1, channel = "Online"),
            listOf(SaleLineInput(p, 6, 4000, 0, 0))
        )
        assertEquals(4, repo.availableQty(p))
        val edited = repo.saleById(saleId)!!
        assertEquals(today - 1, edited.dateEpochDay)
        assertEquals("Online", edited.channel)
        val summary = CalcEngine.periodSummary(repo.loadData(), Dates.Range.ALL)
        assertEquals(6L * 2000L, summary.cogsMinor)
        assertEquals(6, summary.unitsSold)
        // A sale with a return can no longer be edited.
        val lineId = repo.linesForSale(saleId).first().id
        repo.recordReturn(lineId, today, 1, 4000, restockSellable = true, notes = "")
        var blocked = false
        try {
            repo.editSale(edited, listOf(SaleLineInput(p, 5, 4000, 0, 0)))
        } catch (e: Exception) { blocked = true }
        assertTrue(blocked)
    }

    @Test fun allocationMethodStored() = runBlocking {
        val p = repo.saveProduct(ProductEntity(name = "A", defaultSellingPriceMinor = 100))
        repo.confirmPurchase(
            PurchaseBatchEntity(dateEpochDay = 20000, shippingCostMinor = 300, allocationMethod = AllocationMethod.EQUAL_PER_UNIT.name),
            listOf(PurchaseLineInput(p, 3, 100, 200))
        )
        assertEquals(3, repo.availableQty(p))
    }
}
