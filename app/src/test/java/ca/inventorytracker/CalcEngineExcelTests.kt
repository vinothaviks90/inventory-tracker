package ca.inventorytracker

import ca.inventorytracker.core.AssignmentDto
import ca.inventorytracker.core.BusinessData
import ca.inventorytracker.core.CalcEngine
import ca.inventorytracker.core.Dates
import ca.inventorytracker.core.ExpenseDto
import ca.inventorytracker.core.ProductDto
import ca.inventorytracker.core.PurchaseBatchDto
import ca.inventorytracker.core.PurchaseLineDto
import ca.inventorytracker.core.ReturnDto
import ca.inventorytracker.core.SaleDto
import ca.inventorytracker.core.SaleLineDto
import ca.inventorytracker.core.StockLayerDto
import ca.inventorytracker.data.AppSettingsEntity
import ca.inventorytracker.data.FullSnapshot
import ca.inventorytracker.data.ProductEntity
import ca.inventorytracker.data.PurchaseBatchEntity
import ca.inventorytracker.data.PurchaseLineEntity
import ca.inventorytracker.data.SaleEntity
import ca.inventorytracker.data.SaleLineEntity
import ca.inventorytracker.data.SaleCostAssignmentEntity
import ca.inventorytracker.data.ShippingAllocationEntity
import ca.inventorytracker.data.StockLayerEntity
import ca.inventorytracker.reports.ExcelExporter
import ca.inventorytracker.reports.ExcelImporter
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.LocalDate

private fun day(y: Int, m: Int, d: Int): Long = LocalDate.of(y, m, d).toEpochDay()

/**
 * Canonical scenario (all amounts in paise):
 *  Sep 5 batch: Widget x10 @200 + Gadget x5 @400, shipping 200 split by value (100/100).
 *  Oct 3 batch: Widget x10 @240, no shipping.
 *  Oct 10 sale: Widget x12 @500, discount 100, expense 50 -> FIFO COGS 2100+480=2580.
 *  Oct 12 sale: Gadget x2 @1000 -> COGS 840.
 *  Oct 15 return: Widget x2 refund 1000, restocked, restores 480 of COGS.
 *  Oct 20 expense: Rent 5000.
 */
object Scenario {
    fun data(): BusinessData = BusinessData(
        products = listOf(
            ProductDto(1, "Widget", "W1", "General", 50000, 3, "ACTIVE"),
            ProductDto(2, "Gadget", "G1", "General", 100000, 2, "ACTIVE")
        ),
        batches = listOf(
            PurchaseBatchDto(1, day(2026, 9, 5), "Supplier A", "BY_VALUE", 20000, 0, "CONFIRMED"),
            PurchaseBatchDto(2, day(2026, 10, 3), "Supplier B", "BY_VALUE", 0, 0, "CONFIRMED")
        ),
        purchaseLines = listOf(
            PurchaseLineDto(1, 1, 1, 10, 20000, 10000, 0, 210000, 21000, 50000),
            PurchaseLineDto(2, 1, 2, 5, 40000, 10000, 0, 210000, 42000, 100000),
            PurchaseLineDto(3, 2, 1, 10, 24000, 0, 0, 240000, 24000, 50000)
        ),
        layers = listOf(
            StockLayerDto(1, 1, 1, 0, 0, day(2026, 9, 5)),
            StockLayerDto(2, 2, 2, 3, 126000, day(2026, 9, 5)),
            StockLayerDto(3, 1, 3, 10, 240000, day(2026, 10, 3))
        ),
        sales = listOf(
            SaleDto(1, day(2026, 10, 10), "Amazon", "COMPLETED"),
            SaleDto(2, day(2026, 10, 12), "Amazon", "COMPLETED")
        ),
        saleLines = listOf(
            SaleLineDto(1, 1, 1, 12, 50000, 10000, 5000),
            SaleLineDto(2, 2, 2, 2, 100000, 0, 0)
        ),
        assignments = listOf(
            AssignmentDto(1, 1, 1, 1, 1, 1, 10, 210000),
            AssignmentDto(2, 1, 1, 3, 3, 1, 2, 48000),
            AssignmentDto(3, 2, 2, 2, 2, 2, 2, 84000)
        ),
        returns = listOf(
            ReturnDto(1, 1, 1, 1, day(2026, 10, 15), 2, 100000, true, 48000, "ACTIVE")
        ),
        expenses = listOf(ExpenseDto(1, day(2026, 10, 20), "Rent", "Office", 500000))
    )

    fun snapshot(): FullSnapshot {
        val d = data()
        return FullSnapshot(
            data = d,
            products = listOf(
                ProductEntity(1, "Widget", "W1", "General", "", 50000, 3, "ACTIVE"),
                ProductEntity(2, "Gadget", "G1", "General", "", 100000, 2, "ACTIVE")
            ),
            batches = listOf(
                PurchaseBatchEntity(1, day(2026, 9, 5), "Supplier A", shippingCostMinor = 20000, allocationMethod = "BY_VALUE"),
                PurchaseBatchEntity(2, day(2026, 10, 3), "Supplier B", allocationMethod = "BY_VALUE")
            ),
            purchaseLines = listOf(
                PurchaseLineEntity(1, 1, 1, 10, 20000, 10000, 0, 210000, 21000, 50000),
                PurchaseLineEntity(2, 1, 2, 5, 40000, 10000, 0, 210000, 42000, 100000),
                PurchaseLineEntity(3, 2, 1, 10, 24000, 0, 0, 240000, 24000, 50000)
            ),
            allocations = listOf(
                ShippingAllocationEntity(1, 1, 1, 1, 10000, 0, 1000),
                ShippingAllocationEntity(2, 1, 2, 2, 10000, 0, 2000)
            ),
            layers = listOf(
                StockLayerEntity(1, 1, 1, 1, day(2026, 9, 5), 10, 0, 0),
                StockLayerEntity(2, 2, 2, 1, day(2026, 9, 5), 5, 3, 126000),
                StockLayerEntity(3, 1, 3, 2, day(2026, 10, 3), 10, 10, 240000)
            ),
            sales = listOf(
                SaleEntity(1, day(2026, 10, 10), "Amazon"),
                SaleEntity(2, day(2026, 10, 12), "Amazon")
            ),
            saleLines = listOf(
                SaleLineEntity(1, 1, 1, 12, 50000, 10000, 5000),
                SaleLineEntity(2, 2, 2, 2, 100000, 0, 0)
            ),
            assignments = listOf(
                SaleCostAssignmentEntity(1, 1, 1, 1, 1, 1, 10, 210000),
                SaleCostAssignmentEntity(2, 1, 1, 3, 3, 1, 2, 48000),
                SaleCostAssignmentEntity(3, 2, 2, 2, 2, 2, 2, 84000)
            ),
            returns = emptyList(),
            movements = emptyList(),
            expenses = listOf(ca.inventorytracker.data.ExpenseEntity(1, day(2026, 10, 20), "Rent", "Office", 500000)),
            adjustments = emptyList(),
            settings = AppSettingsEntity(businessName = "Test Biz")
        )
    }
}

class CalcEngineTest {
    @Test fun estimatedProfitUsesBatchPlannedPriceOverProductDefault() {
        // Regression (v1.0.2 -> v1.0.3): the Dashboard's estimated profit used
        // the Product Master default price while the batch screen used the
        // batch's planned sale price, so the two totals never matched.
        // Product default 1500, batch planned 2000, landed 1012000 for 500
        // units -> estimate must be 500*2000 - 1012000... in minor units:
        val d = BusinessData(
            products = listOf(ProductDto(1, "Flask", "", "", 150000, 0, "ACTIVE")),
            batches = listOf(PurchaseBatchDto(1, day(2026, 10, 1), "S", "BY_VALUE", 0, 0, "CONFIRMED")),
            purchaseLines = listOf(
                PurchaseLineDto(1, 1, 1, 500, 300, 0, 0, 1012000, 2024, 200000)
            ),
            layers = listOf(StockLayerDto(1, 1, 1, 500, 1012000, day(2026, 10, 1)))
        )
        assertEquals(200000L, CalcEngine.effectivePriceByProduct(d)[1])
        val stock = CalcEngine.currentStock(d).getValue(1)
        assertEquals(500L * 200000L - 1012000L, stock.estimatedProfitMinor)
    }

    private val data = Scenario.data()
    private val oct = Dates.Range(day(2026, 10, 1), day(2026, 10, 31), "October")
    private val sep = Dates.Range(day(2026, 9, 1), day(2026, 9, 30), "September")

    @Test fun octoberSummary() {
        val s = CalcEngine.periodSummary(data, oct)
        assertEquals(240000L, s.basePurchaseMinor)
        assertEquals(0L, s.shippingMinor)
        assertEquals(800000L, s.grossSalesMinor)
        assertEquals(10000L, s.discountsMinor)
        assertEquals(100000L, s.refundsMinor)
        assertEquals(690000L, s.netRevenueMinor)
        // COGS: 258000 + 84000 - 48000 restored by the return
        assertEquals(294000L, s.cogsMinor)
        assertEquals(5000L, s.salesExpensesMinor)
        assertEquals(391000L, s.realizedProfitMinor)
        assertEquals("56.67", s.marginPercent?.toPlainString())
        assertEquals(14, s.unitsSold)
        assertEquals(2, s.unitsReturned)
        assertEquals(500000L, s.operationalExpensesMinor)
    }

    @Test fun septemberSummaryAndZeroRevenueMargin() {
        val s = CalcEngine.periodSummary(data, sep)
        assertEquals(400000L, s.basePurchaseMinor)
        assertEquals(20000L, s.shippingMinor)
        assertEquals(420000L, s.landedTotalMinor)
        assertEquals(0L, s.netRevenueMinor)
        assertEquals(0L, s.realizedProfitMinor)
        assertNull("Margin must be N/A when net revenue is zero", s.marginPercent)
    }

    @Test fun currentInventoryAndEstimatedProfitKeptSeparate() {
        val stock = CalcEngine.currentStock(data)
        assertEquals(10, stock[1]?.availableQty)
        assertEquals(240000L, stock[1]?.stockValueMinor)
        assertEquals(260000L, stock[1]?.estimatedProfitMinor) // 10 x 500 - 2400
        assertEquals(3, stock[2]?.availableQty)
        assertEquals(126000L, stock[2]?.stockValueMinor)
        // Estimated profit is never inside realized profit:
        val all = CalcEngine.periodSummary(data, Dates.Range.ALL)
        assertEquals(391000L, all.realizedProfitMinor)
    }

    @Test fun fifoAcrossBatchesInProductRow() {
        val rows = CalcEngine.productReport(data, oct)
        val widget = rows.first { it.productId == 1L }
        assertEquals(10, widget.purchasedQty)
        assertEquals(12, widget.soldQty)
        assertEquals(600000L, widget.grossSalesMinor)
        assertEquals(110000L, widget.discountsAndRefundsMinor)
        assertEquals(490000L, widget.netRevenueMinor)
        assertEquals(210000L, widget.cogsMinor) // 258000 - 48000 restored
        assertEquals(275000L, widget.realizedProfitMinor)
        val gadget = rows.first { it.productId == 2L }
        assertEquals(116000L, gadget.realizedProfitMinor)
        // Product rows reconcile with the period summary.
        assertEquals(391000L, rows.sumOf { it.realizedProfitMinor })
    }

    @Test fun monthEndSnapshotReconstruction() {
        val sepEnd = CalcEngine.stockAsOf(data, day(2026, 9, 30))
        assertEquals(10, sepEnd[1]?.availableQty)
        assertEquals(210000L, sepEnd[1]?.stockValueMinor)
        assertEquals(5, sepEnd[2]?.availableQty)
        assertEquals(210000L, sepEnd[2]?.stockValueMinor)
        val monthly = CalcEngine.monthlySummary(data, "2026-09")
        assertEquals(420000L, monthly.monthEndStock.values.sumOf { it.stockValueMinor })
        assertEquals(420000L, monthly.summary.landedTotalMinor)
    }

    @Test fun chartDataReconciles() {
        assertEquals(240000L, CalcEngine.purchaseCostByProduct(data, oct).values.sum())
        assertEquals(391000L, CalcEngine.profitByProduct(data, oct).values.sum())
        assertEquals(690000L, CalcEngine.revenueByProduct(data, oct).values.sum())
        assertEquals(420000L, CalcEngine.landedByProduct(data, sep).values.sum())
        assertEquals(20000L, CalcEngine.shippingByProduct(data, sep).values.sum())
    }

    @Test fun cancelledSaleExcludedEverywhere() {
        val cancelled = data.copy(
            sales = data.sales.map { if (it.id == 2L) it.copy(status = "CANCELLED") else it }
        )
        val s = CalcEngine.periodSummary(cancelled, oct)
        assertEquals(600000L, s.grossSalesMinor)
        assertEquals(210000L, s.cogsMinor)
    }
}

class ExcelTest {
    private val snap = Scenario.snapshot()

    private fun sheetNames(bytes: ByteArray): List<String> =
        XSSFWorkbook(ByteArrayInputStream(bytes)).use { wb -> (0 until wb.numberOfSheets).map { wb.getSheetName(it) } }

    @Test fun masterWorkbookHasAllSheets() {
        val names = sheetNames(ExcelExporter.buildMaster(snap))
        assertEquals(
            listOf(
                "Dashboard Summary", "Product Master", "Purchase Batches", "Purchase Line Items",
                "Shipping Allocation", "Sales Transactions", "Inventory Movements", "Current Inventory",
                "Product Profitability", "Expense Breakdown", "Settings and Reference Data"
            ), names
        )
    }

    @Test fun monthlyWorkbookHasAllSheets() {
        val names = sheetNames(ExcelExporter.buildMonthly(snap, "2026-10"))
        assertEquals(
            listOf(
                "Monthly Summary", "Product Purchases", "Shipping Allocation", "Sales Transactions",
                "Monthly Expenses", "Product-Wise Profit", "Month-End Inventory", "Stock Movements", "Chart Data"
            ), names
        )
    }

    @Test fun monthlySummaryCarriesEngineTotals() {
        val wb = XSSFWorkbook(ByteArrayInputStream(ExcelExporter.buildMonthly(snap, "2026-10")))
        val sheet = wb.getSheet("Monthly Summary")
        var foundProfit = false
        for (row in sheet) {
            val label = row.getCell(0)?.stringCellValue ?: continue
            if (label == "Realized profit") {
                val cell = row.getCell(1)
                assertEquals(CellType.NUMERIC, cell?.cellType)
                // Same figure the CalcEngine test asserts: 391000 paise = 3910.00
                assertEquals(3910.00, cell!!.numericCellValue, 0.001)
                foundProfit = true
            }
        }
        wb.close()
        assertTrue("Realized profit row present", foundProfit)
    }

    @Test fun importPreviewRoundTripAndDuplicates() {
        val bytes = ExcelExporter.buildMaster(snap)
        val fresh = ExcelImporter.parseImportPreview(bytes, emptySet(), emptySet(), emptySet())
        assertNull(fresh.fatalError)
        assertEquals(2, fresh.newProducts.size)
        assertEquals(2, fresh.newBatches.size)
        assertEquals(2, fresh.newSales.size)
        assertTrue(fresh.canApply)
        // Re-importing into a database that already has these IDs duplicates everything.
        val again = ExcelImporter.parseImportPreview(bytes, setOf(1L, 2L), setOf(1L, 2L), setOf(1L, 2L))
        assertEquals(2, again.duplicateProducts)
        assertEquals(2, again.duplicateBatches)
        assertEquals(2, again.duplicateSales)
        assertTrue(again.newProducts.isEmpty() && again.newBatches.isEmpty() && again.newSales.isEmpty())
    }

    @Test fun importRejectsGarbage() {
        val preview = ExcelImporter.parseImportPreview("not a workbook".toByteArray(), emptySet(), emptySet(), emptySet())
        assertNotNull(preview.fatalError)
    }
}
