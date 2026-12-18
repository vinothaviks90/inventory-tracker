package ca.inventorytracker.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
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
import ca.inventorytracker.ui.components.DateField
import ca.inventorytracker.ui.components.PieChartCard
import ca.inventorytracker.ui.components.StatCard
import ca.inventorytracker.ui.components.VmMessage
import ca.inventorytracker.ui.components.moneyText
import ca.inventorytracker.ui.vm.DashboardViewModel

@Composable
fun DashboardScreen(vm: DashboardViewModel = viewModel()) {
    val settings by vm.settings.collectAsState()
    val summary by vm.summary.collectAsState()
    val stock by vm.stock.collectAsState()
    val lowStock by vm.lowStock.collectAsState()
    val preset by vm.preset.collectAsState()
    val data by vm.data.collectAsState()
    val symbol = settings.currencySymbol
    var showCustom by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        VmMessage(vm)
        LazyColumn(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(settings.businessName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Dashboard", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    (Dates.RANGE_PRESETS + "Custom").forEach { p ->
                        FilterChip(
                            selected = preset == p, onClick = {
                                if (p == "Custom") showCustom = true else vm.setPreset(p)
                            }, label = { Text(p, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
            item {
                Text("Purchases — ${vm.currentRange().label}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Base purchase cost", moneyText(summary.basePurchaseMinor, symbol), Modifier.weight(1f))
                    StatCard("Shipping cost", moneyText(summary.shippingMinor, symbol), Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Other landed costs", moneyText(summary.otherLandedMinor, symbol), Modifier.weight(1f))
                    StatCard("Total landed cost", moneyText(summary.landedTotalMinor, symbol), Modifier.weight(1f))
                }
            }
            item {
                Text("Sales & profit", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Gross sales", moneyText(summary.grossSalesMinor, symbol), Modifier.weight(1f))
                    StatCard("Discounts + refunds", moneyText(summary.discountsMinor + summary.refundsMinor, symbol), Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Net revenue", moneyText(summary.netRevenueMinor, symbol), Modifier.weight(1f))
                    StatCard("Cost of goods sold", moneyText(summary.cogsMinor, symbol), Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Realized profit", moneyText(summary.realizedProfitMinor, symbol), Modifier.weight(1f), emphasize = true)
                    StatCard(
                        "Realized margin",
                        summary.marginPercent?.let { "$it%" } ?: "N/A",
                        Modifier.weight(1f), emphasize = true
                    )
                }
            }
            item {
                Text("Charts — ${vm.currentRange().label}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            item {
                PieChartCard("Sales revenue by product (net)", CalcEngine.revenueByProduct(data, vm.currentRange())) { moneyText(it, symbol) }
            }
            item {
                PieChartCard("Expense breakdown", CalcEngine.expenseBreakdown(data, vm.currentRange())) { moneyText(it, symbol) }
            }
            item {
                Text("Inventory (current)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Inventory value", moneyText(stock.values.sumOf { it.stockValueMinor }, symbol), Modifier.weight(1f))
                    StatCard("Est. profit on remaining stock", moneyText(stock.values.sumOf { it.estimatedProfitMinor }, symbol), Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Units purchased (period)", summary.unitsPurchased.toString(), Modifier.weight(1f))
                    StatCard("Units sold (period)", summary.unitsSold.toString(), Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Available units", stock.values.sumOf { it.availableQty }.toString(), Modifier.weight(1f))
                    StatCard("Operational expenses (period)", moneyText(summary.operationalExpensesMinor, symbol), Modifier.weight(1f))
                }
            }
            if (lowStock.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Text("Low stock alerts", style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                }
                items(lowStock, key = { it.id }) { p ->
                    val available = stock[p.id]?.availableQty ?: 0
                    Text("• ${p.name} — $available left (alert at ${p.minStockAlert})",
                        color = MaterialTheme.colorScheme.error)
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
