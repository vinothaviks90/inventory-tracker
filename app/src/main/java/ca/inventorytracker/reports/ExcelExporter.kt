package ca.inventorytracker.reports

import ca.inventorytracker.core.CalcEngine
import ca.inventorytracker.core.Dates
import ca.inventorytracker.data.FullSnapshot
import org.apache.poi.ss.usermodel.CellStyle
import org.apache.poi.ss.usermodel.FillPatternType
import org.apache.poi.ss.usermodel.IndexedColors
import org.apache.poi.ss.usermodel.Workbook
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.Date

/** Marker for a money cell: stored as a numeric major-unit value. */
class MoneyCell(val minor: Long)

private class SheetWriter(
    private val wb: Workbook,
    name: String,
    private val headerStyle: CellStyle,
    private val moneyStyle: CellStyle,
    private val dateStyle: CellStyle
) {
    val sheet = wb.createSheet(name)!!
    private var rowIdx = 0

    fun header(vararg cols: String) {
        val row = sheet.createRow(rowIdx++)
        cols.forEachIndexed { i, title ->
            val cell = row.createCell(i)
            cell.setCellValue(title)
            cell.cellStyle = headerStyle
        }
        sheet.createFreezePane(0, 1)
        sheet.setAutoFilter(
            org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, maxOf(0, cols.size - 1))
        )
        cols.forEachIndexed { i, title -> sheet.setColumnWidth(i, (title.length + 14).coerceIn(14, 46) * 256) }
    }

    fun row(vararg values: Any?) {
        val row = sheet.createRow(rowIdx++)
        values.forEachIndexed { i, v ->
            if (v == null) return@forEachIndexed
            val cell = row.createCell(i)
            when (v) {
                is MoneyCell -> { cell.setCellValue(v.minor / 100.0); cell.cellStyle = moneyStyle }
                is String -> cell.setCellValue(v)
                is Int -> cell.setCellValue(v.toDouble())
                is Long -> cell.setCellValue(v.toDouble())
                is Double -> cell.setCellValue(v)
                is Boolean -> cell.setCellValue(if (v) "Yes" else "No")
                is LocalDate -> {
                    cell.setCellValue(Date.from(v.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()))
                    cell.cellStyle = dateStyle
                }
                else -> cell.setCellValue(v.toString())
            }
        }
    }

    fun blank() { rowIdx++ }
}

object ExcelExporter {

    private fun newBook(): Pair<XSSFWorkbook, Triple<CellStyle, CellStyle, CellStyle>> {
        val wb = XSSFWorkbook()
        val headerFont = wb.createFont().apply { bold = true; color = IndexedColors.WHITE.index }
        val headerStyle = wb.createCellStyle().apply {
            setFont(headerFont)
            fillForegroundColor = IndexedColors.DARK_BLUE.index
            fillPattern = FillPatternType.SOLID_FOREGROUND
        }
        val moneyStyle = wb.createCellStyle().apply {
            dataFormat = wb.createDataFormat().getFormat("#,##0.00")
        }
        val dateStyle = wb.createCellStyle().apply {
            dataFormat = wb.createDataFormat().getFormat("yyyy-mm-dd")
        }
        return wb to Triple(headerStyle, moneyStyle, dateStyle)
    }

    private fun Workbook.toBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        write(out); close()
        return out.toByteArray()
    }

    private fun XSSFWorkbook.writer(name: String, styles: Triple<CellStyle, CellStyle, CellStyle>) =
        SheetWriter(this, name, styles.first, styles.second, styles.third)

    // ---------------------------------------------------------------
    // MASTER WORKBOOK — Inventory_Master.xlsx (11 sheets)
    // ---------------------------------------------------------------
    fun buildMaster(snap: FullSnapshot): ByteArray {
        val (wb, styles) = newBook()
        val data = snap.data
        val productName = snap.products.associate { it.id to it.name }
        val allSummary = CalcEngine.periodSummary(data, Dates.Range.ALL)
        val stock = CalcEngine.currentStock(data)

        wb.writer("Dashboard Summary", styles).apply {
            header("Metric", "Amount / Count")
            row("Business", snap.settings.businessName)
            row("Currency", snap.settings.currencyCode)
            row("Total base purchase cost", MoneyCell(allSummary.basePurchaseMinor))
            row("Total shipping cost", MoneyCell(allSummary.shippingMinor))
            row("Other landed costs", MoneyCell(allSummary.otherLandedMinor))
            row("Total landed cost of purchased inventory", MoneyCell(allSummary.landedTotalMinor))
            row("Gross sales", MoneyCell(allSummary.grossSalesMinor))
            row("Discounts", MoneyCell(allSummary.discountsMinor))
            row("Refunds", MoneyCell(allSummary.refundsMinor))
            row("Net revenue", MoneyCell(allSummary.netRevenueMinor))
            row("Cost of goods sold (FIFO)", MoneyCell(allSummary.cogsMinor))
            row("Additional sales expenses", MoneyCell(allSummary.salesExpensesMinor))
            row("Realized profit", MoneyCell(allSummary.realizedProfitMinor))
            row("Realized profit margin %", allSummary.marginPercent?.toDouble() ?: "N/A")
            row("Operational expenses (separate)", MoneyCell(allSummary.operationalExpensesMinor))
            row("Current inventory value", MoneyCell(stock.values.sumOf { it.stockValueMinor }))
            row("Estimated profit on remaining inventory (not realized)", MoneyCell(stock.values.sumOf { it.estimatedProfitMinor }))
            row("Total units purchased", allSummary.unitsPurchased)
            row("Total units sold", allSummary.unitsSold)
            row("Available units", stock.values.sumOf { it.availableQty })
        }

        wb.writer("Product Master", styles).apply {
            header("Product ID", "Name", "SKU", "Category", "Description", "Default Selling Price", "Min Stock Alert", "Status", "Notes")
            snap.products.forEach {
                row(it.id, it.name, it.sku, it.category, it.description, MoneyCell(it.defaultSellingPriceMinor), it.minStockAlert, it.status, it.notes)
            }
        }

        wb.writer("Purchase Batches", styles).apply {
            header("Batch ID", "Date", "Supplier", "Invoice Ref", "Tracking Ref", "Shipping Cost", "Other Landed Cost", "Allocation Method", "Currency", "Exchange Rate", "Status", "Base Purchase Cost", "Total Landed Cost", "Notes")
            snap.batches.forEach { b ->
                val lines = snap.purchaseLines.filter { it.batchId == b.id }
                row(b.id, Dates.toLocalDate(b.dateEpochDay), b.supplier, b.invoiceRef, b.trackingRef,
                    MoneyCell(b.shippingCostMinor), MoneyCell(b.otherLandedCostMinor), b.allocationMethod,
                    b.currencyCode, b.exchangeRate, b.status,
                    MoneyCell(lines.sumOf { it.qty.toLong() * it.unitPriceMinor }),
                    MoneyCell(lines.sumOf { it.landedTotalMinor }), b.notes)
            }
        }

        wb.writer("Purchase Line Items", styles).apply {
            header("Line ID", "Batch ID", "Product ID", "Product", "Qty", "Unit Price", "Base Cost", "Allocated Shipping", "Allocated Other", "Total Landed Cost", "Landed Cost Per Unit", "Planned Selling Price", "Expected Profit Per Unit", "Expected Total Profit")
            snap.purchaseLines.forEach { l ->
                val expUnit = l.plannedSellingPriceMinor - l.landedPerUnitMinor
                row(l.id, l.batchId, l.productId, productName[l.productId] ?: "", l.qty,
                    MoneyCell(l.unitPriceMinor), MoneyCell(l.qty.toLong() * l.unitPriceMinor),
                    MoneyCell(l.allocatedShippingMinor), MoneyCell(l.allocatedOtherMinor),
                    MoneyCell(l.landedTotalMinor), MoneyCell(l.landedPerUnitMinor),
                    MoneyCell(l.plannedSellingPriceMinor), MoneyCell(expUnit), MoneyCell(expUnit * l.qty))
            }
        }

        wb.writer("Shipping Allocation", styles).apply {
            header("Allocation ID", "Batch ID", "Line ID", "Product ID", "Product", "Qty", "Base Cost", "Allocated Shipping", "Shipping Per Unit", "Allocated Other Landed")
            val lineById = snap.purchaseLines.associateBy { it.id }
            snap.allocations.forEach { a ->
                val l = lineById[a.purchaseLineId]
                row(a.id, a.batchId, a.purchaseLineId, a.productId, productName[a.productId] ?: "",
                    l?.qty ?: 0, MoneyCell((l?.qty ?: 0).toLong() * (l?.unitPriceMinor ?: 0)),
                    MoneyCell(a.allocatedShippingMinor), MoneyCell(a.shippingPerUnitMinor),
                    MoneyCell(a.allocatedOtherMinor))
            }
        }

        salesSheet(wb, styles, snap, null)
        movementsSheet(wb, styles, snap, null)

        wb.writer("Current Inventory", styles).apply {
            header("Product ID", "Product", "SKU", "Purchased Qty", "Sold Qty", "Returned Qty (sellable)", "Adjustments", "Available Qty", "Stock Value", "Avg Landed Cost Per Unit", "Default Selling Price", "Realized Profit", "Estimated Profit on Remaining", "Low Stock")
            val rows = CalcEngine.productReport(data, Dates.Range.ALL)
            val rowById = rows.associateBy { it.productId }
            snap.products.forEach { p ->
                val st = stock[p.id]
                val r = rowById[p.id]
                row(p.id, p.name, p.sku, r?.purchasedQty ?: 0, r?.soldQty ?: 0,
                    data.returns.filter { it.productId == p.id && it.restockSellable && it.status != "CANCELLED" }.sumOf { it.qty },
                    data.adjustments.filter { it.productId == p.id }.sumOf { it.qtyDelta },
                    st?.availableQty ?: 0, MoneyCell(st?.stockValueMinor ?: 0),
                    MoneyCell(ca.inventorytracker.core.Money.perUnit(st?.stockValueMinor ?: 0, st?.availableQty ?: 0)),
                    MoneyCell(p.defaultSellingPriceMinor), MoneyCell(r?.realizedProfitMinor ?: 0),
                    MoneyCell(st?.estimatedProfitMinor ?: 0),
                    (st?.availableQty ?: 0) <= p.minStockAlert && p.status == "ACTIVE")
            }
        }

        productProfitSheet(wb, styles, CalcEngine.productReport(data, Dates.Range.ALL), "Product Profitability")

        wb.writer("Expense Breakdown", styles).apply {
            header("Type", "Date / Category", "Description", "Amount")
            row("Base purchase cost (capitalized)", "", "", MoneyCell(allSummary.basePurchaseMinor))
            row("Shipping (capitalized)", "", "", MoneyCell(allSummary.shippingMinor))
            row("Other landed cost (capitalized)", "", "", MoneyCell(allSummary.otherLandedMinor))
            snap.expenses.forEach {
                row("Operational expense", Dates.toLocalDate(it.dateEpochDay).toString() + " / " + it.category, it.description, MoneyCell(it.amountMinor))
            }
            row("Additional sales expenses", "", "", MoneyCell(allSummary.salesExpensesMinor))
        }

        wb.writer("Settings and Reference Data", styles).apply {
            header("Key", "Value")
            val s = snap.settings
            row("Business name", s.businessName)
            row("Currency code", s.currencyCode)
            row("Currency symbol", s.currencySymbol)
            row("Date format", s.dateFormat)
            row("Decimal precision", s.decimalPrecision)
            row("Rounding mode", s.roundingMode)
            row("Default allocation method", s.defaultAllocationMethod)
            row("Costing method", s.costingMethod)
            row("Allow negative stock", s.allowNegativeStock)
            row("Monthly reports enabled", s.monthlyReportsEnabled)
            row("Allocation methods", "BY_VALUE | BY_QUANTITY | EQUAL_PER_UNIT")
            row("Report note", "Excel/PDF reports are portable business records. The structured in-app backup is the complete restore source.")
        }

        return wb.toBytes()
    }

    // ---------------------------------------------------------------
    // MONTHLY WORKBOOK — Inventory_Report_YYYY_MM.xlsx (9 sheets)
    // ---------------------------------------------------------------
    fun buildMonthly(snap: FullSnapshot, yearMonth: String): ByteArray {
        val (wb, styles) = newBook()
        val data = snap.data
        val productName = snap.products.associate { it.id to it.name }
        val monthly = CalcEngine.monthlySummary(data, yearMonth)
        val s = monthly.summary
        val range = Dates.Range(Dates.monthStartEpochDay(yearMonth), Dates.monthEndEpochDay(yearMonth), yearMonth)
        val batchById = snap.batches.associateBy { it.id }

        wb.writer("Monthly Summary", styles).apply {
            header("Metric", "Amount / Count")
            row("Business", snap.settings.businessName)
            row("Reporting month", yearMonth)
            row("Base purchase cost", MoneyCell(s.basePurchaseMinor))
            row("Combined shipping", MoneyCell(s.shippingMinor))
            row("Other landed costs", MoneyCell(s.otherLandedMinor))
            row("Total landed inventory cost", MoneyCell(s.landedTotalMinor))
            row("Gross sales", MoneyCell(s.grossSalesMinor))
            row("Discounts", MoneyCell(s.discountsMinor))
            row("Refunds", MoneyCell(s.refundsMinor))
            row("Net revenue", MoneyCell(s.netRevenueMinor))
            row("Cost of goods sold (FIFO)", MoneyCell(s.cogsMinor))
            row("Additional sales expenses", MoneyCell(s.salesExpensesMinor))
            row("Realized profit", MoneyCell(s.realizedProfitMinor))
            row("Realized profit margin %", s.marginPercent?.toDouble() ?: "N/A")
            row("Operational expenses", MoneyCell(s.operationalExpensesMinor))
            row("Units purchased", s.unitsPurchased)
            row("Units sold", s.unitsSold)
            row("Month-end inventory value", MoneyCell(monthly.monthEndStock.values.sumOf { it.stockValueMinor }))
            row("Month-end units", monthly.monthEndStock.values.sumOf { it.availableQty })
            row("Estimated profit on month-end stock (not realized)", MoneyCell(monthly.monthEndStock.values.sumOf { it.estimatedProfitMinor }))
        }

        wb.writer("Product Purchases", styles).apply {
            header("Line ID", "Batch ID", "Date", "Product ID", "Product", "Qty", "Unit Price", "Base Cost", "Allocated Shipping", "Allocated Other", "Total Landed Cost", "Landed Cost Per Unit", "Planned Selling Price")
            snap.purchaseLines.filter { l ->
                val b = batchById[l.batchId]
                b != null && b.status == "CONFIRMED" && range.contains(b.dateEpochDay)
            }.forEach { l ->
                row(l.id, l.batchId, Dates.toLocalDate(batchById[l.batchId]!!.dateEpochDay), l.productId,
                    productName[l.productId] ?: "", l.qty, MoneyCell(l.unitPriceMinor),
                    MoneyCell(l.qty.toLong() * l.unitPriceMinor), MoneyCell(l.allocatedShippingMinor),
                    MoneyCell(l.allocatedOtherMinor), MoneyCell(l.landedTotalMinor),
                    MoneyCell(l.landedPerUnitMinor), MoneyCell(l.plannedSellingPriceMinor))
            }
        }

        wb.writer("Shipping Allocation", styles).apply {
            header("Allocation ID", "Batch ID", "Line ID", "Product", "Allocated Shipping", "Shipping Per Unit", "Allocated Other Landed")
            val monthBatchIds = snap.batches.filter { it.status == "CONFIRMED" && range.contains(it.dateEpochDay) }.map { it.id }.toSet()
            snap.allocations.filter { it.batchId in monthBatchIds }.forEach { a ->
                row(a.id, a.batchId, a.purchaseLineId, productName[a.productId] ?: "",
                    MoneyCell(a.allocatedShippingMinor), MoneyCell(a.shippingPerUnitMinor), MoneyCell(a.allocatedOtherMinor))
            }
        }

        salesSheet(wb, styles, snap, range)
        wb.writer("Monthly Expenses", styles).apply {
            header("Expense ID", "Date", "Category", "Description", "Amount")
            snap.expenses.filter { range.contains(it.dateEpochDay) }.forEach {
                row(it.id, Dates.toLocalDate(it.dateEpochDay), it.category, it.description, MoneyCell(it.amountMinor))
            }
            row("", "", "", "Total operational expenses", MoneyCell(s.operationalExpensesMinor))
            row("", "", "", "Additional sales expenses", MoneyCell(s.salesExpensesMinor))
        }

        productProfitSheet(wb, styles, monthly.productRows, "Product-Wise Profit")

        wb.writer("Month-End Inventory", styles).apply {
            header("Product ID", "Product", "SKU", "Quantity at Month End", "Value at Month End", "Avg Landed Cost Per Unit")
            snap.products.forEach { p ->
                val st = monthly.monthEndStock[p.id]
                row(p.id, p.name, p.sku, st?.availableQty ?: 0, MoneyCell(st?.stockValueMinor ?: 0),
                    MoneyCell(ca.inventorytracker.core.Money.perUnit(st?.stockValueMinor ?: 0, st?.availableQty ?: 0)))
            }
        }

        movementsSheet(wb, styles, snap, range)

        wb.writer("Chart Data", styles).apply {
            header("Product", "Base Purchase Cost", "Allocated Shipping", "Total Landed Cost", "Net Revenue", "Realized Profit")
            val landed = CalcEngine.landedByProduct(data, range)
            val base = CalcEngine.purchaseCostByProduct(data, range)
            val ship = CalcEngine.shippingByProduct(data, range)
            val rev = CalcEngine.revenueByProduct(data, range)
            val profit = CalcEngine.profitByProduct(data, range)
            (base.keys + ship.keys + landed.keys + rev.keys + profit.keys).forEach { name ->
                row(name, MoneyCell(base[name] ?: 0), MoneyCell(ship[name] ?: 0),
                    MoneyCell(landed[name] ?: 0), MoneyCell(rev[name] ?: 0), MoneyCell(profit[name] ?: 0))
            }
        }

        return wb.toBytes()
    }

    // ---------------------------------------------------------------
    private fun salesSheet(wb: XSSFWorkbook, styles: Triple<CellStyle, CellStyle, CellStyle>, snap: FullSnapshot, range: Dates.Range?) {
        val productName = snap.products.associate { it.id to it.name }
        val saleById = snap.sales.associateBy { it.id }
        val cogsByLine = snap.assignments.groupBy { it.saleLineId }.mapValues { (_, a) -> a.sumOf { it.costMinor } }
        val w = wb.writer("Sales Transactions", styles)
        w.header("Sale ID", "Line ID", "Date", "Product ID", "Product", "Qty", "Actual Unit Price", "Gross Sales", "Discount", "Sales Expense", "FIFO COGS", "Line Profit Before Refunds", "Channel", "Order No", "Customer", "Payment Status", "Sale Status")
        snap.saleLines.filter { l ->
            val sale = saleById[l.saleId]
            sale != null && (range == null || range.contains(sale.dateEpochDay))
        }.forEach { l ->
            val sale = saleById[l.saleId]!!
            val cogs = cogsByLine[l.id] ?: 0
            val profit = l.qty.toLong() * l.unitPriceMinor - l.discountMinor - l.additionalExpenseMinor - cogs
            w.row(l.saleId, l.id, Dates.toLocalDate(sale.dateEpochDay), l.productId, productName[l.productId] ?: "",
                l.qty, MoneyCell(l.unitPriceMinor), MoneyCell(l.qty.toLong() * l.unitPriceMinor),
                MoneyCell(l.discountMinor), MoneyCell(l.additionalExpenseMinor), MoneyCell(cogs),
                MoneyCell(profit), sale.channel, sale.orderNumber, sale.customerRef, sale.paymentStatus, sale.status)
        }
    }

    private fun movementsSheet(wb: XSSFWorkbook, styles: Triple<CellStyle, CellStyle, CellStyle>, snap: FullSnapshot, range: Dates.Range?) {
        val productName = snap.products.associate { it.id to it.name }
        val w = wb.writer(if (range == null) "Inventory Movements" else "Stock Movements", styles)
        w.header("Movement ID", "Date", "Product ID", "Product", "Type", "Qty Change", "Reference Type", "Reference ID", "Note")
        snap.movements.filter { range == null || range.contains(it.dateEpochDay) }.forEach { m ->
            w.row(m.id, Dates.toLocalDate(m.dateEpochDay), m.productId, productName[m.productId] ?: "",
                m.type, m.qtyDelta, m.refType, m.refId, m.note)
        }
    }

    private fun productProfitSheet(wb: XSSFWorkbook, styles: Triple<CellStyle, CellStyle, CellStyle>, rows: List<CalcEngine.ProductRow>, sheetName: String) {
        val w = wb.writer(sheetName, styles)
        w.header("Product ID", "Product", "SKU", "Purchased Qty", "Sold Qty", "Available Qty",
            "Avg Base Purchase Price", "Avg Shipping Per Unit", "Avg Landed Cost Per Unit",
            "Planned Sale Price", "Actual Avg Sale Price", "Gross Sales", "Discounts and Refunds",
            "Net Revenue", "COGS", "Additional Sales Expenses", "Realized Profit", "Profit Margin %",
            "Remaining Stock Value", "Estimated Profit on Remaining Stock")
        rows.forEach { r ->
            w.row(r.productId, r.name, r.sku, r.purchasedQty, r.soldQty, r.availableQty,
                MoneyCell(r.avgBasePriceMinor), MoneyCell(r.avgShippingPerUnitMinor), MoneyCell(r.avgLandedPerUnitMinor),
                MoneyCell(r.plannedSalePriceMinor), MoneyCell(r.actualAvgSalePriceMinor),
                MoneyCell(r.grossSalesMinor), MoneyCell(r.discountsAndRefundsMinor), MoneyCell(r.netRevenueMinor),
                MoneyCell(r.cogsMinor), MoneyCell(r.salesExpensesMinor), MoneyCell(r.realizedProfitMinor),
                r.marginPercent?.toDouble() ?: "N/A", MoneyCell(r.remainingStockValueMinor),
                MoneyCell(r.estimatedProfitRemainingMinor))
        }
    }
}
