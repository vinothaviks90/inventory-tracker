package ca.inventorytracker.reports

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import ca.inventorytracker.core.CalcEngine
import ca.inventorytracker.core.Dates
import ca.inventorytracker.core.Money
import ca.inventorytracker.data.FullSnapshot
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class PdfStockRow(val name: String, val qty: Int, val valueMinor: Long, val avgLandedMinor: Long)

/** Everything a PDF report needs, assembled from the shared CalcEngine so the
 *  PDF totals always reconcile with the dashboard and Excel outputs. */
data class PdfReportData(
    val businessName: String,
    val title: String,
    val periodLabel: String,
    val generatedLabel: String,
    val symbol: String,
    val summary: CalcEngine.PeriodSummary,
    val productRows: List<CalcEngine.ProductRow>,
    val stockRows: List<PdfStockRow>,
    val profitByProduct: Map<String, Long>,
    val expenseBreakdown: Map<String, Long>,
    val stockTitle: String
)

object PdfReportDataFactory {
    fun monthly(snap: FullSnapshot, yearMonth: String): PdfReportData {
        val monthly = CalcEngine.monthlySummary(snap.data, yearMonth)
        val range = Dates.Range(Dates.monthStartEpochDay(yearMonth), Dates.monthEndEpochDay(yearMonth), yearMonth)
        val nameById = snap.products.associate { it.id to it.name }
        return PdfReportData(
            businessName = snap.settings.businessName,
            title = "Monthly Inventory & Profit Report",
            periodLabel = yearMonth,
            generatedLabel = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
            symbol = snap.settings.currencySymbol,
            summary = monthly.summary,
            productRows = monthly.productRows,
            stockRows = snap.products.map { p ->
                val st = monthly.monthEndStock[p.id]
                PdfStockRow(p.name, st?.availableQty ?: 0, st?.stockValueMinor ?: 0,
                    Money.perUnit(st?.stockValueMinor ?: 0, st?.availableQty ?: 0))
            },
            profitByProduct = CalcEngine.profitByProduct(snap.data, range),
            expenseBreakdown = CalcEngine.expenseBreakdown(snap.data, range),
            stockTitle = "Month-End Inventory ($yearMonth)"
        )
    }

    fun forRange(snap: FullSnapshot, range: Dates.Range, title: String): PdfReportData {
        val stock = CalcEngine.currentStock(snap.data)
        return PdfReportData(
            businessName = snap.settings.businessName,
            title = title,
            periodLabel = "${Dates.format(range.fromEpochDay)} to ${Dates.format(range.toEpochDay)}",
            generatedLabel = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
            symbol = snap.settings.currencySymbol,
            summary = CalcEngine.periodSummary(snap.data, range),
            productRows = CalcEngine.productReport(snap.data, range),
            stockRows = snap.products.map { p ->
                val st = stock[p.id]
                PdfStockRow(p.name, st?.availableQty ?: 0, st?.stockValueMinor ?: 0,
                    Money.perUnit(st?.stockValueMinor ?: 0, st?.availableQty ?: 0))
            },
            profitByProduct = CalcEngine.profitByProduct(snap.data, range),
            expenseBreakdown = CalcEngine.expenseBreakdown(snap.data, range),
            stockTitle = "Current Inventory"
        )
    }
}

object PdfReportGenerator {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 36f
    private const val CONTENT_W = PAGE_W - 2 * MARGIN

    private val titlePaint = Paint().apply { textSize = 17f; isFakeBoldText = true; color = Color.rgb(21, 101, 192) }
    private val subPaint = Paint().apply { textSize = 10.5f; color = Color.DKGRAY }
    private val headPaint = Paint().apply { textSize = 9.5f; isFakeBoldText = true; color = Color.WHITE }
    private val cellPaint = Paint().apply { textSize = 9.5f; color = Color.BLACK }
    private val cellRight = Paint().apply { textSize = 9.5f; color = Color.BLACK; textAlign = Paint.Align.RIGHT }
    private val sectionPaint = Paint().apply { textSize = 12.5f; isFakeBoldText = true; color = Color.rgb(21, 101, 192) }
    private val footerPaint = Paint().apply { textSize = 8.5f; color = Color.GRAY }
    private val barLabelPaint = Paint().apply { textSize = 9f; color = Color.BLACK }
    private val barValuePaint = Paint().apply { textSize = 9f; color = Color.DKGRAY }

    private fun money(v: Long, symbol: String) = Money.formatWithSymbol(v, symbol)

    private fun fit(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val n = paint.breakText(text, true, maxWidth - paint.measureText("…"), null)
        return text.substring(0, n.coerceAtLeast(0)) + "…"
    }

    fun build(data: PdfReportData): ByteArray {
        val pages = mutableListOf<(Canvas) -> Unit>()
        pages += { c -> drawSummaryPage(c, data) }
        pages += { c -> drawChartsPage(c, data) }
        // Product table pages (header repeated, fixed row height).
        val prodCols = listOf(
            Col("Product", 118f, false), Col("Sold", 34f, true), Col("Net Revenue", 78f, true),
            Col("COGS", 70f, true), Col("Profit", 74f, true), Col("Margin", 52f, true),
            Col("Stock Value", 78f, true)
        )
        val prodRowsPerPage = 38
        val prodChunks = data.productRows.chunked(prodRowsPerPage).ifEmpty { listOf(emptyList()) }
        prodChunks.forEach { chunk ->
            pages += { c ->
                var y = headerBlock(c, data, "Product-Wise Financials")
                y = tableHeader(c, y, prodCols)
                chunk.forEach { r ->
                    y = tableRow(c, y, prodCols, listOf(
                        r.name, r.soldQty.toString(), money(r.netRevenueMinor, data.symbol),
                        money(r.cogsMinor, data.symbol), money(r.realizedProfitMinor, data.symbol),
                        r.marginPercent?.let { "$it%" } ?: "N/A",
                        money(r.remainingStockValueMinor, data.symbol)))
                }
                val s = data.summary
                y += 6f
                c.drawText("Totals — Net revenue ${money(s.netRevenueMinor, data.symbol)} · COGS ${money(s.cogsMinor, data.symbol)} · Realized profit ${money(s.realizedProfitMinor, data.symbol)}", MARGIN, y, cellPaint)
            }
        }
        // Stock table pages.
        val stockCols = listOf(
            Col("Product", 220f, false), Col("Qty", 60f, true),
            Col("Avg Landed", 100f, true), Col("Value", 123f, true)
        )
        val stockRowsPerPage = 40
        val stockChunks = data.stockRows.chunked(stockRowsPerPage).ifEmpty { listOf(emptyList()) }
        stockChunks.forEach { chunk ->
            pages += { c ->
                var y = headerBlock(c, data, data.stockTitle)
                y = tableHeader(c, y, stockCols)
                chunk.forEach { r ->
                    y = tableRow(c, y, stockCols, listOf(
                        r.name, r.qty.toString(), money(r.avgLandedMinor, data.symbol), money(r.valueMinor, data.symbol)))
                }
                y += 6f
                c.drawText("Total inventory value: ${money(data.stockRows.sumOf { it.valueMinor }, data.symbol)}", MARGIN, y, cellPaint)
            }
        }

        val doc = PdfDocument()
        pages.forEachIndexed { i, draw ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, i + 1).create())
            draw(page.canvas)
            page.canvas.drawText("${data.businessName} — ${data.title}", MARGIN, PAGE_H - 18f, footerPaint)
            val pageLabel = "Page ${i + 1} of ${pages.size}"
            page.canvas.drawText(pageLabel, PAGE_W - MARGIN - footerPaint.measureText(pageLabel), PAGE_H - 18f, footerPaint)
            doc.finishPage(page)
        }
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        return out.toByteArray()
    }

    private data class Col(val title: String, val width: Float, val right: Boolean)

    private fun headerBlock(c: Canvas, data: PdfReportData, section: String): Float {
        var y = MARGIN + 6f
        c.drawText(data.businessName, MARGIN, y, titlePaint); y += 20f
        c.drawText("${data.title} — $section", MARGIN, y, sectionPaint); y += 15f
        c.drawText("Period: ${data.periodLabel}   ·   Generated: ${data.generatedLabel}", MARGIN, y, subPaint); y += 16f
        return y
    }

    private fun tableHeader(c: Canvas, y0: Float, cols: List<Col>): Float {
        val rect = RectF(MARGIN, y0 - 11f, MARGIN + CONTENT_W, y0 + 5f)
        c.drawRect(rect, Paint().apply { color = Color.rgb(21, 101, 192) })
        var x = MARGIN + 4f
        cols.forEach { col ->
            if (col.right) {
                val p = Paint(headPaint).apply { textAlign = Paint.Align.RIGHT }
                c.drawText(col.title, x + col.width - 8f, y0, p)
            } else {
                c.drawText(fit(col.title, headPaint, col.width - 8f), x, y0, headPaint)
            }
            x += col.width
        }
        return y0 + 18f
    }

    private fun tableRow(c: Canvas, y0: Float, cols: List<Col>, values: List<String>): Float {
        var x = MARGIN + 4f
        cols.forEachIndexed { i, col ->
            val v = values.getOrElse(i) { "" }
            if (col.right) c.drawText(fit(v, cellRight, col.width - 8f), x + col.width - 8f, y0, cellRight)
            else c.drawText(fit(v, cellPaint, col.width - 8f), x, y0, cellPaint)
            x += col.width
        }
        val line = Paint().apply { color = Color.rgb(224, 224, 224); strokeWidth = 0.7f }
        c.drawLine(MARGIN, y0 + 4f, MARGIN + CONTENT_W, y0 + 4f, line)
        return y0 + 15f
    }

    private fun drawSummaryPage(c: Canvas, data: PdfReportData) {
        val s = data.summary
        var y = MARGIN + 6f
        c.drawText(data.businessName, MARGIN, y, titlePaint); y += 22f
        c.drawText(data.title, MARGIN, y, sectionPaint); y += 16f
        c.drawText("Period: ${data.periodLabel}   ·   Generated: ${data.generatedLabel}", MARGIN, y, subPaint); y += 26f
        val rows = listOf(
            "Total base purchase cost" to money(s.basePurchaseMinor, data.symbol),
            "Combined shipping expenses" to money(s.shippingMinor, data.symbol),
            "Other landed costs" to money(s.otherLandedMinor, data.symbol),
            "Total landed inventory cost" to money(s.landedTotalMinor, data.symbol),
            "Gross sales" to money(s.grossSalesMinor, data.symbol),
            "Discounts" to money(s.discountsMinor, data.symbol),
            "Refunds" to money(s.refundsMinor, data.symbol),
            "Net revenue" to money(s.netRevenueMinor, data.symbol),
            "Cost of goods sold (FIFO)" to money(s.cogsMinor, data.symbol),
            "Additional sales expenses" to money(s.salesExpensesMinor, data.symbol),
            "Realized profit" to money(s.realizedProfitMinor, data.symbol),
            "Realized profit margin" to (s.marginPercent?.let { "$it%" } ?: "N/A"),
            "Operational expenses (tracked separately)" to money(s.operationalExpensesMinor, data.symbol),
            "Units purchased" to s.unitsPurchased.toString(),
            "Units sold" to s.unitsSold.toString()
        )
        val cols = listOf(Col("Item", 300f, false), Col("Amount", 203f, true))
        y = tableHeader(c, y, cols)
        rows.forEach { (k, v) -> y = tableRow(c, y, cols, listOf(k, v)) }
        y += 18f
        c.drawText(fit("Realized profit counts completed sales only. Estimated profit on unsold inventory is shown in the product table and is never added to realized profit.", cellPaint, CONTENT_W), MARGIN, y, cellPaint)
    }

    private fun drawChartsPage(c: Canvas, data: PdfReportData) {
        var y = headerBlock(c, data, "Charts")
        c.drawText("Realized Profit by Product", MARGIN, y, sectionPaint); y += 8f
        y = drawBars(c, y, data.profitByProduct, data.symbol, signed = true)
        y += 22f
        c.drawText("Expense Breakdown", MARGIN, y, sectionPaint); y += 8f
        y = drawBars(c, y, data.expenseBreakdown, data.symbol, signed = false)
        if (data.profitByProduct.isEmpty() && data.expenseBreakdown.isEmpty()) {
            c.drawText("No data for this period yet.", MARGIN, y + 16f, cellPaint)
        }
    }

    private fun drawBars(c: Canvas, y0: Float, values: Map<String, Long>, symbol: String, signed: Boolean): Float {
        if (values.isEmpty()) return y0 + 8f
        var y = y0
        val labelW = 130f
        val valueW = 92f
        val barAreaW = CONTENT_W - labelW - valueW
        val maxAbs = values.values.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1L)
        val maxNeg = if (signed) values.values.filter { it < 0 }.minOrNull()?.let { kotlin.math.abs(it) } ?: 0L else 0L
        val zeroX = MARGIN + labelW + if (signed && maxNeg > 0) barAreaW * (maxNeg.toDouble() / (maxAbs + maxNeg)) else 0.0
        val colors = listOf(21 to 101, 0 to 150, 104 to 159, 255 to 143, 142 to 68)
        values.entries.take(10).forEachIndexed { i, (label, v) ->
            y += 15f
            c.drawText(fit(label, barLabelPaint, labelW - 6f), MARGIN, y, barLabelPaint)
            val w = barAreaW * (kotlin.math.abs(v).toDouble() / (maxAbs + maxNeg).coerceAtLeast(1L))
            val colorPair = colors[i % colors.size]
            val paint = Paint().apply {
                color = if (v < 0) Color.rgb(198, 40, 40) else Color.rgb(colorPair.first, colorPair.second, 200)
            }
            val top = y - 9f
            if (v >= 0) c.drawRect(RectF(zeroX.toFloat(), top, (zeroX + w).toFloat(), y + 2f), paint)
            else c.drawRect(RectF((zeroX - w).toFloat(), top, zeroX.toFloat(), y + 2f), paint)
            c.drawText(money(v, symbol), MARGIN + labelW + barAreaW + 6f, y, barValuePaint)
            y += 3f
        }
        return y + 6f
    }
}
