package ca.inventorytracker.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.inventorytracker.core.CalcEngine
import ca.inventorytracker.core.Dates
import ca.inventorytracker.ui.components.BarChartCard
import ca.inventorytracker.ui.components.DateField
import ca.inventorytracker.ui.components.PieChartCard
import ca.inventorytracker.ui.components.VmMessage
import ca.inventorytracker.ui.components.moneyText
import ca.inventorytracker.ui.vm.AnalyticsViewModel

@Composable
fun AnalyticsScreen(vm: AnalyticsViewModel = viewModel()) {
    val settings by vm.settings.collectAsState()
    val data by vm.data.collectAsState()
    val rows by vm.rows.collectAsState()
    val preset by vm.preset.collectAsState()
    val sortBy by vm.sortBy.collectAsState()
    val stockFilter by vm.stockStatusFilter.collectAsState()
    val symbol = settings.currencySymbol
    val range = vm.currentRange()
    var showCustom by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        VmMessage(vm)
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Text("Analytics", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    (Dates.RANGE_PRESETS + "Custom").forEach { p ->
                        FilterChip(
                            selected = preset == p,
                            onClick = { if (p == "Custom") showCustom = true else vm.setPreset(p) },
                            label = { Text(p, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
            item {
                Text("Charts — ${range.label}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("All figures come from the same calculation engine as the dashboard and reports.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item { PieChartCard("A · Purchase Cost by Product", CalcEngine.purchaseCostByProduct(data, range)) { moneyText(it, symbol) } }
            item { PieChartCard("B · Shipping Cost by Product", CalcEngine.shippingByProduct(data, range)) { moneyText(it, symbol) } }
            item { PieChartCard("C · Total Landed Cost by Product", CalcEngine.landedByProduct(data, range)) { moneyText(it, symbol) } }
            item { BarChartCard("D · Realized Profit by Product", CalcEngine.profitByProduct(data, range)) { moneyText(it, symbol) } }
            item { PieChartCard("E · Sales Revenue by Product (net)", CalcEngine.revenueByProduct(data, range)) { moneyText(it, symbol) } }
            item {
                PieChartCard("F · Expense Breakdown", CalcEngine.expenseBreakdown(data, range)) { moneyText(it, symbol) }
                Text("Note: purchase and shipping amounts are capitalized into inventory and expensed through COGS when units sell — this chart is a cost view, not an addition to profit.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                Spacer(Modifier.height(8.dp))
                Text("Product-wise financial report", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Name", "Profit", "Revenue", "Sold qty").forEach { s ->
                        FilterChip(selected = sortBy == s, onClick = { vm.setSort(s) },
                            label = { Text(s, style = MaterialTheme.typography.labelSmall) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("All", "In stock", "Out of stock").forEach { f ->
                        FilterChip(selected = stockFilter == f, onClick = { vm.setStockFilter(f) },
                            label = { Text(f, style = MaterialTheme.typography.labelSmall) })
                    }
                }
            }
            if (rows.isEmpty()) {
                item { Text("No products yet.") }
            } else {
                item {
                    Column(Modifier.horizontalScroll(rememberScrollState())) {
                        Text(
                            "Product | Purch | Sold | Avail | Avg Base | Avg Ship/u | Avg Landed | Planned | Avg Sale | Gross | Disc+Ref | Net Rev | COGS | Sales Exp | Profit | Margin | Stock Value | Est Profit",
                            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold
                        )
                        rows.forEach { r ->
                            Text(
                                "${r.name} | ${r.purchasedQty} | ${r.soldQty} | ${r.availableQty} | ${moneyText(r.avgBasePriceMinor, symbol)} | ${moneyText(r.avgShippingPerUnitMinor, symbol)} | ${moneyText(r.avgLandedPerUnitMinor, symbol)} | ${moneyText(r.plannedSalePriceMinor, symbol)} | ${moneyText(r.actualAvgSalePriceMinor, symbol)} | ${moneyText(r.grossSalesMinor, symbol)} | ${moneyText(r.discountsAndRefundsMinor, symbol)} | ${moneyText(r.netRevenueMinor, symbol)} | ${moneyText(r.cogsMinor, symbol)} | ${moneyText(r.salesExpensesMinor, symbol)} | ${moneyText(r.realizedProfitMinor, symbol)} | ${r.marginPercent?.let { "$it%" } ?: "N/A"} | ${moneyText(r.remainingStockValueMinor, symbol)} | ${moneyText(r.estimatedProfitRemainingMinor, symbol)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                item { Text("Product cards", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
            }
            items(rows.size) { i ->
                val r = rows[i]
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(r.name, fontWeight = FontWeight.SemiBold)
                        Text("Purchased ${r.purchasedQty} · Sold ${r.soldQty} · Available ${r.availableQty}",
                            style = MaterialTheme.typography.bodySmall)
                        Text("Net revenue ${moneyText(r.netRevenueMinor, symbol)} · COGS ${moneyText(r.cogsMinor, symbol)}",
                            style = MaterialTheme.typography.bodySmall)
                        Text("Realized profit ${moneyText(r.realizedProfitMinor, symbol)} · Margin ${r.marginPercent?.let { "$it%" } ?: "N/A"}",
                            style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text("Stock value ${moneyText(r.remainingStockValueMinor, symbol)} · Est. profit remaining ${moneyText(r.estimatedProfitRemainingMinor, symbol)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (showCustom) {
        var from by remember { mutableLongStateOf(Dates.todayEpochDay() - 30) }
        var to by remember { mutableLongStateOf(Dates.todayEpochDay()) }
        AlertDialog(
            onDismissRequest = { showCustom = false },
            title = { Text("Custom range") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateField("From", from, { from = it }, Modifier.fillMaxWidth())
                    DateField("To", to, { to = it }, Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.setCustomRange(Dates.Range(minOf(from, to), maxOf(from, to), "Custom"))
                    showCustom = false
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { showCustom = false }) { Text("Cancel") } }
        )
    }
}
