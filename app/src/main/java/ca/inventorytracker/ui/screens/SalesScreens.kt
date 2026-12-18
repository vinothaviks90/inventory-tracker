package ca.inventorytracker.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.inventorytracker.core.Dates
import ca.inventorytracker.core.Money
import ca.inventorytracker.data.SaleEntity
import ca.inventorytracker.data.SaleLineInput
import ca.inventorytracker.ui.components.ConfirmDialog
import ca.inventorytracker.ui.components.DateField
import ca.inventorytracker.ui.components.EmptyState
import ca.inventorytracker.ui.components.MoneyField
import ca.inventorytracker.ui.components.ProductPickerDialog
import ca.inventorytracker.ui.components.VmMessage
import ca.inventorytracker.ui.components.moneyText
import ca.inventorytracker.ui.vm.SalesViewModel

@Composable
fun SalesScreen(onOpenSale: (Long) -> Unit, onAddSale: () -> Unit, vm: SalesViewModel = viewModel()) {
    val sales by vm.salesList.collectAsState()
    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = onAddSale) { Icon(Icons.Default.Add, "New sale") }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            VmMessage(vm)
            Text("Sales", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            if (sales.isEmpty()) {
                EmptyState("No sales yet. Tap + to record a sale — profit is calculated with FIFO costs.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sales, key = { it.id }) { s ->
                        Card(Modifier.fillMaxWidth().clickable { onOpenSale(s.id) }) {
                            Column(Modifier.padding(12.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Sale #${s.id} — ${Dates.format(s.dateEpochDay)}", fontWeight = FontWeight.SemiBold)
                                    if (s.status == "CANCELLED") Text("CANCELLED", color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.labelSmall)
                                }
                                Text(
                                    "${s.channel.ifBlank { "No channel" }} · Order ${s.orderNumber.ifBlank { "—" }} · ${s.paymentStatus}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private class SaleLineState(
    val productId: Long, val productName: String, val available: Int,
    qty: String, price: String
) {
    var qty by mutableStateOf(qty)
    var price by mutableStateOf(price)
    var discount by mutableStateOf("")
    var expense by mutableStateOf("")
}

@Composable
fun SaleEditScreen(saleId: Long = 0L, onDone: () -> Unit, vm: SalesViewModel = viewModel()) {
    val products by vm.products.collectAsState()
    val available by vm.availableByProduct.collectAsState()
    val sym = vm.settingsFlow.collectAsState().value.currencySymbol
    var date by remember { mutableLongStateOf(Dates.todayEpochDay()) }
    var channel by remember { mutableStateOf("") }
    var orderNo by remember { mutableStateOf("") }
    var customer by remember { mutableStateOf("") }
    var paymentStatus by remember { mutableStateOf("PAID") }
    var notes by remember { mutableStateOf("") }
    val lines = remember { mutableStateListOf<SaleLineState>() }
    var showPicker by remember { mutableStateOf(false) }
    val detail by vm.detail.collectAsState()
    var loaded by remember { mutableStateOf(saleId == 0L) }
    LaunchedEffect(saleId) { if (saleId != 0L) vm.loadDetail(saleId) }
    LaunchedEffect(detail) {
        val d = detail
        if (saleId != 0L && d != null && d.sale.id == saleId && !loaded) {
            loaded = true
            // Fetch the original entry: date and every detail come from the
            // saved sale, not from today / blank defaults.
            date = d.sale.dateEpochDay
            channel = d.sale.channel; orderNo = d.sale.orderNumber; customer = d.sale.customerRef
            paymentStatus = d.sale.paymentStatus; notes = d.sale.notes
            lines.clear()
            d.lines.forEach { l ->
                val pname = products.firstOrNull { it.id == l.productId }?.name ?: "Product ${l.productId}"
                val st = SaleLineState(
                    l.productId, pname, (available[l.productId] ?: 0) + l.qty,
                    l.qty.toString(), Money.toMajorString(l.unitPriceMinor)
                )
                st.discount = Money.toMajorString(l.discountMinor)
                st.expense = Money.toMajorString(l.additionalExpenseMinor)
                lines += st
            }
        }
    }

    val inputs = lines.mapNotNull { ls ->
        val qty = ls.qty.toIntOrNull() ?: 0
        if (qty <= 0) null else SaleLineInput(
            ls.productId, qty, Money.parseToMinor(ls.price) ?: 0,
            Money.parseToMinor(ls.discount) ?: 0, Money.parseToMinor(ls.expense) ?: 0
        )
    }
    val gross = inputs.sumOf { it.qty.toLong() * it.unitPriceMinor }
    val discounts = inputs.sumOf { it.discountMinor }
    val expenses = inputs.sumOf { it.additionalExpenseMinor }

    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        VmMessage(vm)
        Text("New sale", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        DateField("Sale date", date, { date = it }, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(channel, { channel = it }, label = { Text("Channel (e.g. Amazon)") }, modifier = Modifier.weight(1f))
            OutlinedTextField(orderNo, { orderNo = it }, label = { Text("Order no.") }, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(customer, { customer = it }, label = { Text("Customer ref") }, modifier = Modifier.weight(1f))
            OutlinedTextField(paymentStatus, { paymentStatus = it }, label = { Text("Payment status") }, modifier = Modifier.weight(1f))
        }
        Text("Products in this order", fontWeight = FontWeight.SemiBold)
        lines.forEachIndexed { index, ls ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${ls.productName} (available: ${ls.available})", fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { lines.removeAt(index) }) { Icon(Icons.Default.Delete, "Remove") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(ls.qty, { ls.qty = it }, label = { Text("Qty") }, modifier = Modifier.weight(1f), singleLine = true)
                        MoneyField("Actual price/unit", ls.price, { ls.price = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MoneyField("Discount", ls.discount, { ls.discount = it }, Modifier.weight(1f))
                        MoneyField("Sales expense", ls.expense, { ls.expense = it }, Modifier.weight(1f))
                    }
                }
            }
        }
        OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) { Text("+ Add product") }
        if (inputs.isNotEmpty()) {
            Text("Gross ${moneyText(gross, sym)} · Discounts ${moneyText(discounts, sym)} · Net revenue ${moneyText(gross - discounts, sym)} · Sales expenses ${moneyText(expenses, sym)}",
                fontWeight = FontWeight.SemiBold)
            Text("FIFO cost of goods and realized profit are calculated when the sale is saved.",
                style = MaterialTheme.typography.bodySmall)
        }
        OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = {
                val sale = SaleEntity(
                    id = saleId,
                    dateEpochDay = date, channel = channel.trim(), orderNumber = orderNo.trim(),
                    customerRef = customer.trim(), paymentStatus = paymentStatus.trim().ifEmpty { "PAID" },
                    notes = notes.trim()
                )
                if (saleId == 0L) vm.record(sale, inputs, onDone) else vm.edit(sale, inputs, onDone)
            },
            enabled = inputs.isNotEmpty() && inputs.size == lines.size,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (saleId == 0L) "Save sale" else "Save changes") }
    }

    if (showPicker) {
        ProductPickerDialog(
            products = products.filter { it.status == "ACTIVE" },
            onPick = { p ->
                lines += SaleLineState(
                    p.id, p.name, available[p.id] ?: 0, "1",
                    Money.toMajorString(p.defaultSellingPriceMinor)
                )
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }
}

@Composable
fun SaleDetailScreen(saleId: Long, onEdit: (Long) -> Unit = {}, vm: SalesViewModel = viewModel()) {
    val detail by vm.detail.collectAsState()
    val products by vm.products.collectAsState()
    val sym = vm.settingsFlow.collectAsState().value.currencySymbol
    var confirmCancel by remember { mutableStateOf(false) }
    var returnLineId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(saleId) { vm.loadDetail(saleId) }

    Column(Modifier.fillMaxSize()) {
        VmMessage(vm)
        val d = detail
        if (d == null) { EmptyState("Loading…"); return@Column }
        val s = d.sale
        val nameById = products.associate { it.id to it.name }
        val gross = d.lines.sumOf { it.qty.toLong() * it.unitPriceMinor }
        val discounts = d.lines.sumOf { it.discountMinor }
        val expenses = d.lines.sumOf { it.additionalExpenseMinor }
        val refunds = d.returns.sumOf { it.refundMinor }
        val cogsGross = d.assignmentsByLine.values.flatten().sumOf { it.costMinor }
        val restored = d.returns.sumOf { it.restoredCostMinor }
        val cogs = cogsGross - restored
        val net = gross - discounts - refunds
        val profit = net - cogs - expenses

        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("Sale #${s.id}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("${Dates.format(s.dateEpochDay)} · ${s.channel.ifBlank { "—" }} · Order ${s.orderNumber.ifBlank { "—" }} · ${s.paymentStatus} · ${s.status}")
                if (s.customerRef.isNotBlank()) Text("Customer: ${s.customerRef}")
                if (s.notes.isNotBlank()) Text("Notes: ${s.notes}")
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Financials", fontWeight = FontWeight.SemiBold)
                        Text("Gross sales: ${moneyText(gross, sym)}")
                        Text("Discounts: ${moneyText(discounts, sym)} · Refunds: ${moneyText(refunds, sym)}")
                        Text("Net revenue: ${moneyText(net, sym)}")
                        Text("COGS (FIFO): ${moneyText(cogs, sym)} · Sales expenses: ${moneyText(expenses, sym)}")
                        Text("Realized profit: ${moneyText(profit, sym)}", fontWeight = FontWeight.Bold)
                    }
                }
            }
            item { Text("Lines", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(d.lines, key = { it.id }) { l ->
                val lineAssignments = d.assignmentsByLine[l.id].orEmpty()
                val lineCogs = lineAssignments.sumOf { it.costMinor }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${nameById[l.productId] ?: "Product ${l.productId}"} — ${l.qty} × ${moneyText(l.unitPriceMinor, sym)}",
                            fontWeight = FontWeight.SemiBold)
                        Text("FIFO cost: ${moneyText(lineCogs, sym)} (${lineAssignments.joinToString { "${it.qty} from layer ${it.stockLayerId}" }})",
                            style = MaterialTheme.typography.bodySmall)
                        Text("Discount ${moneyText(l.discountMinor, sym)} · Expense ${moneyText(l.additionalExpenseMinor, sym)} · Line profit ${moneyText(l.qty.toLong() * l.unitPriceMinor - l.discountMinor - l.additionalExpenseMinor - lineCogs, sym)}",
                            style = MaterialTheme.typography.bodySmall)
                        if (s.status != "CANCELLED") {
                            OutlinedButton(onClick = { returnLineId = l.id }) { Text("Record return / refund") }
                        }
                    }
                }
            }
            if (d.returns.isNotEmpty()) {
                item { Text("Returns", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                items(d.returns, key = { it.id }) { r ->
                    Text("• ${Dates.format(r.dateEpochDay)} — ${nameById[r.productId] ?: ""}: ${r.qty} units, refund ${moneyText(r.refundMinor, sym)}, restocked: ${if (r.restockSellable) "yes" else "no"}")
                }
            }
            if (s.status != "CANCELLED") {
                item {
                    Button(onClick = { onEdit(s.id) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Edit this sale")
                    }
                }
                item {
                    OutlinedButton(onClick = { confirmCancel = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Cancel this sale (restores stock)")
                    }
                }
            }
        }

        if (confirmCancel) {
            ConfirmDialog(
                title = "Cancel sale #${s.id}?",
                message = "All units will be restored to their original FIFO cost layers. The sale stays in history as CANCELLED.",
                confirmLabel = "Cancel sale",
                onConfirm = { vm.cancel(s.id); confirmCancel = false },
                onDismiss = { confirmCancel = false }
            )
        }
        returnLineId?.let { lineId ->
            ReturnDialog(
                onDismiss = { returnLineId = null },
                onSave = { date, qty, refund, restock, note ->
                    vm.recordReturn(lineId, date, qty, refund, restock, note, s.id)
                    returnLineId = null
                }
            )
        }
    }
}

@Composable
private fun ReturnDialog(onDismiss: () -> Unit, onSave: (Long, Int, Long, Boolean, String) -> Unit) {
    var date by remember { mutableLongStateOf(Dates.todayEpochDay()) }
    var qty by remember { mutableStateOf("1") }
    var refund by remember { mutableStateOf("") }
    var restock by remember { mutableStateOf(true) }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record return / refund") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField("Return date", date, { date = it }, Modifier.fillMaxWidth())
                OutlinedTextField(qty, { qty = it }, label = { Text("Quantity returned") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                MoneyField("Refund amount", refund, { refund = it }, Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Restock as sellable", Modifier.weight(1f))
                    Switch(checked = restock, onCheckedChange = { restock = it })
                }
                Text(
                    if (restock) "Units go back into their original FIFO layers and their cost is credited back."
                    else "Units are written off: the refund reduces revenue but the cost stays expensed.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(note, { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val q = qty.toIntOrNull() ?: 0
                if (q > 0) onSave(date, q, Money.parseToMinor(refund) ?: 0, restock, note.trim())
            }) { Text("Save return") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
