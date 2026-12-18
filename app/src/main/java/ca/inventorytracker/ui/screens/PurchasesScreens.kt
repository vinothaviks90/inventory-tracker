package ca.inventorytracker.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import ca.inventorytracker.core.AllocationMethod
import ca.inventorytracker.core.Dates
import ca.inventorytracker.core.Money
import ca.inventorytracker.data.PurchaseBatchEntity
import ca.inventorytracker.data.PurchaseLineInput
import ca.inventorytracker.ui.components.ConfirmDialog
import ca.inventorytracker.ui.components.DateField
import ca.inventorytracker.ui.components.EmptyState
import ca.inventorytracker.ui.components.MoneyField
import ca.inventorytracker.ui.components.ProductPickerDialog
import ca.inventorytracker.ui.components.VmMessage
import ca.inventorytracker.ui.components.moneyText
import ca.inventorytracker.ui.vm.PurchasesViewModel

@Composable
fun PurchasesScreen(onOpenBatch: (Long) -> Unit, onAddBatch: () -> Unit, vm: PurchasesViewModel = viewModel()) {
    val batches by vm.batches.collectAsState()
    val sym = vm.settingsFlow.collectAsState().value.currencySymbol
    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = onAddBatch) { Icon(Icons.Default.Add, "New purchase") }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            VmMessage(vm)
            Text("Purchases", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            if (batches.isEmpty()) {
                EmptyState("No purchase batches yet. Tap + to record a purchase with combined shipping.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(batches, key = { it.id }) { b ->
                        Card(Modifier.fillMaxWidth().clickable { onOpenBatch(b.id) }) {
                            Column(Modifier.padding(12.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Batch #${b.id} — ${Dates.format(b.dateEpochDay)}", fontWeight = FontWeight.SemiBold)
                                    if (b.status == "CANCELLED") Text("CANCELLED", color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.labelSmall)
                                }
                                Text(
                                    "${b.supplier.ifBlank { "No supplier" }} · Shipping ${moneyText(b.shippingCostMinor, sym)} · Other ${moneyText(b.otherLandedCostMinor, sym)} · ${b.allocationMethod}",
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

private class LineState(
    val productId: Long, val productName: String,
    qty: String, unitPrice: String, plannedPrice: String
) {
    var qty by mutableStateOf(qty)
    var unitPrice by mutableStateOf(unitPrice)
    var plannedPrice by mutableStateOf(plannedPrice)
}

@Composable
fun PurchaseEditScreen(
    batchId: Long,
    onDone: () -> Unit,
    vm: PurchasesViewModel = viewModel()
) {
    val products by vm.products.collectAsState()
    val detail by vm.detail.collectAsState()
    val sym = vm.settingsFlow.collectAsState().value.currencySymbol
    var date by remember { mutableLongStateOf(Dates.todayEpochDay()) }
    var supplier by remember { mutableStateOf("") }
    var invoice by remember { mutableStateOf("") }
    var tracking by remember { mutableStateOf("") }
    var shipping by remember { mutableStateOf("") }
    var other by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(AllocationMethod.BY_VALUE) }
    val lines = remember { mutableStateListOf<LineState>() }
    var showPicker by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(batchId) { if (batchId != 0L) vm.loadDetail(batchId) }
    LaunchedEffect(detail) {
        val d = detail
        if (batchId != 0L && d != null && !loaded) {
            loaded = true
            date = d.batch.dateEpochDay
            supplier = d.batch.supplier; invoice = d.batch.invoiceRef; tracking = d.batch.trackingRef
            shipping = Money.toMajorString(d.batch.shippingCostMinor)
            other = Money.toMajorString(d.batch.otherLandedCostMinor)
            notes = d.batch.notes
            method = runCatching { AllocationMethod.valueOf(d.batch.allocationMethod) }.getOrDefault(AllocationMethod.BY_VALUE)
            lines.clear()
            d.lines.forEach { l ->
                lines += LineState(
                    l.productId, products.firstOrNull { it.id == l.productId }?.name ?: "Product ${l.productId}",
                    l.qty.toString(), Money.toMajorString(l.unitPriceMinor), Money.toMajorString(l.plannedSellingPriceMinor)
                )
            }
        }
    }

    val lineInputs = lines.mapNotNull { ls ->
        val qty = ls.qty.toIntOrNull() ?: 0
        if (ls.productId == 0L || qty <= 0) null
        else PurchaseLineInput(ls.productId, qty, Money.parseToMinor(ls.unitPrice) ?: 0, Money.parseToMinor(ls.plannedPrice) ?: 0)
    }
    val shippingMinor = Money.parseToMinor(shipping) ?: 0
    val otherMinor = Money.parseToMinor(other) ?: 0
    val preview = if (lineInputs.size == lines.size && lineInputs.isNotEmpty())
        vm.preview(lineInputs, shippingMinor, otherMinor, method) else emptyList()
    val totalBase = lineInputs.sumOf { it.qty.toLong() * it.unitPriceMinor }
    val totalLanded = preview.sumOf { it.landedTotalMinor }

    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        VmMessage(vm)
        Text(if (batchId == 0L) "New purchase batch" else "Edit purchase batch #${batchId}",
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        DateField("Purchase date", date, { date = it }, Modifier.fillMaxWidth())
        OutlinedTextField(supplier, { supplier = it }, label = { Text("Supplier (optional)") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(invoice, { invoice = it }, label = { Text("Invoice / ref no.") }, modifier = Modifier.weight(1f))
            OutlinedTextField(tracking, { tracking = it }, label = { Text("Tracking ref") }, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MoneyField("Combined shipping cost", shipping, { shipping = it }, Modifier.weight(1f))
            MoneyField("Other landed costs", other, { other = it }, Modifier.weight(1f))
        }
        Text("Shipping allocation method", fontWeight = FontWeight.SemiBold)
        AllocationMethod.values().forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = method == m, onClick = { method = m })
                Text(
                    when (m) {
                        AllocationMethod.BY_VALUE -> "By purchase value (default)"
                        AllocationMethod.BY_QUANTITY -> "By quantity"
                        AllocationMethod.EQUAL_PER_UNIT -> "Equal per unit"
                    }
                )
            }
        }
        Text("Product lines", fontWeight = FontWeight.SemiBold)
        lines.forEachIndexed { index, ls ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(ls.productName, fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { lines.removeAt(index) }) { Icon(Icons.Default.Delete, "Remove line") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(ls.qty, { ls.qty = it }, label = { Text("Qty") }, modifier = Modifier.weight(1f), singleLine = true)
                        MoneyField("Unit price", ls.unitPrice, { ls.unitPrice = it }, Modifier.weight(1f))
                        MoneyField("Planned sale price", ls.plannedPrice, { ls.plannedPrice = it }, Modifier.weight(1f))
                    }
                    val p = preview.getOrNull(index)
                    if (p != null) {
                        Text(
                            "Base ${moneyText(p.qty.toLong() * p.unitPriceMinor, sym)} · Ship alloc ${moneyText(p.allocatedShippingMinor, sym)} · Landed/unit ${moneyText(p.landedPerUnitMinor, sym)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
            Text("+ Add product line")
        }
        if (preview.isNotEmpty()) {
            Text("Allocation preview", fontWeight = FontWeight.SemiBold)
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                Text("Product | Qty | Base | Alloc Shipping | Ship/Unit | Landed Total | Landed/Unit",
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                preview.forEach { p ->
                    val name = lines.firstOrNull { it.productId == p.productId }?.productName ?: ""
                    Text("$name | ${p.qty} | ${moneyText(p.qty.toLong() * p.unitPriceMinor, sym)} | ${moneyText(p.allocatedShippingMinor, sym)} | ${moneyText(Money.perUnit(p.allocatedShippingMinor, p.qty), sym)} | ${moneyText(p.landedTotalMinor, sym)} | ${moneyText(p.landedPerUnitMinor, sym)}",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("Batch totals — Base: ${moneyText(totalBase, sym)} · Shipping: ${moneyText(shippingMinor, sym)} · Other: ${moneyText(otherMinor, sym)} · Landed: ${moneyText(totalLanded, sym)}",
                fontWeight = FontWeight.SemiBold)
            val plannedRevenue = lineInputs.sumOf { it.qty.toLong() * it.plannedSellingPriceMinor }
            Text("Expected profit if all units sell at planned prices: ${moneyText(plannedRevenue - totalLanded, sym)}",
                color = MaterialTheme.colorScheme.primary)
        }
        OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = {
                val batch = PurchaseBatchEntity(
                    id = batchId, dateEpochDay = date, supplier = supplier.trim(),
                    invoiceRef = invoice.trim(), trackingRef = tracking.trim(),
                    shippingCostMinor = shippingMinor, otherLandedCostMinor = otherMinor,
                    allocationMethod = method.name, notes = notes.trim(),
                    status = detail?.batch?.status ?: "CONFIRMED",
                    createdAtMillis = detail?.batch?.createdAtMillis ?: 0
                )
                vm.confirm(batch, lineInputs, onDone)
            },
            enabled = lineInputs.isNotEmpty() && lineInputs.size == lines.size,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (batchId == 0L) "Confirm batch & update inventory" else "Save changes") }
    }

    if (showPicker) {
        ProductPickerDialog(
            products = products.filter { it.status == "ACTIVE" },
            onPick = { p ->
                lines += LineState(p.id, p.name, "1", "", Money.toMajorString(p.defaultSellingPriceMinor))
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }
}

@Composable
fun PurchaseDetailScreen(batchId: Long, onEdit: (Long) -> Unit, vm: PurchasesViewModel = viewModel()) {
    val detail by vm.detail.collectAsState()
    val sym = vm.settingsFlow.collectAsState().value.currencySymbol
    var confirmCancel by remember { mutableStateOf(false) }
    LaunchedEffect(batchId) { vm.loadDetail(batchId) }
    Column(Modifier.fillMaxSize()) {
        VmMessage(vm)
        val d = detail
        if (d == null) { EmptyState("Loading…"); return@Column }
        val b = d.batch
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("Batch #${b.id}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Date ${Dates.format(b.dateEpochDay)} · Supplier ${b.supplier.ifBlank { "—" }} · Status ${b.status}")
                Text("Invoice ${b.invoiceRef.ifBlank { "—" }} · Tracking ${b.trackingRef.ifBlank { "—" }}")
                Text("Shipping ${moneyText(b.shippingCostMinor, sym)} · Other landed ${moneyText(b.otherLandedCostMinor, sym)} · Method ${b.allocationMethod}")
                if (b.notes.isNotBlank()) Text("Notes: ${b.notes}")
            }
            item { Text("Lines", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(d.lines, key = { it.id }) { l ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        Text("Product ${l.productId} — ${l.qty} units @ ${moneyText(l.unitPriceMinor, sym)}", fontWeight = FontWeight.SemiBold)
                        Text("Base ${moneyText(l.qty.toLong() * l.unitPriceMinor, sym)} · Ship ${moneyText(l.allocatedShippingMinor, sym)} · Other ${moneyText(l.allocatedOtherMinor, sym)}",
                            style = MaterialTheme.typography.bodySmall)
                        Text("Landed total ${moneyText(l.landedTotalMinor, sym)} · Landed/unit ${moneyText(l.landedPerUnitMinor, sym)} · Planned price ${moneyText(l.plannedSellingPriceMinor, sym)}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (b.status != "CANCELLED") {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onEdit(b.id) }, modifier = Modifier.weight(1f)) { Text("Edit batch") }
                        OutlinedButton(onClick = { confirmCancel = true }, modifier = Modifier.weight(1f)) { Text("Cancel batch") }
                    }
                    Text("Editing or cancelling is only possible before any stock from this batch is sold.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (confirmCancel) {
            ConfirmDialog(
                title = "Cancel batch #${b.id}?",
                message = "Its stock layers will be removed and a reversal movement recorded. This cannot be undone.",
                confirmLabel = "Cancel batch",
                onConfirm = { vm.cancel(b.id); confirmCancel = false },
                onDismiss = { confirmCancel = false }
            )
        }
    }
}
