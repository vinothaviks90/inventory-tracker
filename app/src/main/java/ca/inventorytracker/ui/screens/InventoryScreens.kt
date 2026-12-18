package ca.inventorytracker.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import ca.inventorytracker.data.ProductEntity
import ca.inventorytracker.ui.components.DateField
import ca.inventorytracker.ui.components.EmptyState
import ca.inventorytracker.ui.components.MoneyField
import ca.inventorytracker.ui.components.VmMessage
import ca.inventorytracker.ui.components.moneyText
import ca.inventorytracker.ui.vm.InventoryViewModel

@Composable
fun InventoryScreen(onOpenProduct: (Long) -> Unit, onAddProduct: () -> Unit, vm: InventoryViewModel = viewModel()) {
    val products by vm.products.collectAsState()
    val stock by vm.stockByProduct.collectAsState()
    val realized by vm.realizedByProduct.collectAsState()
    val settings by vm.settings.collectAsState()
    var query by remember { mutableStateOf("") }
    val filtered = products.filter {
        query.isBlank() || it.name.contains(query, true) || it.sku.contains(query, true) ||
            it.category.contains(query, true)
    }
    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = onAddProduct) { Icon(Icons.Default.Add, "Add product") }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            VmMessage(vm)
            OutlinedTextField(query, { query = it }, label = { Text("Search products") },
                modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(10.dp))
            if (filtered.isEmpty()) {
                EmptyState(if (products.isEmpty()) "No products yet. Tap + to add your first product." else "No products match your search.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.id }) { p ->
                        val st = stock[p.id]
                        val low = p.status == "ACTIVE" && (st?.availableQty ?: 0) <= p.minStockAlert
                        Card(Modifier.fillMaxWidth().clickable { onOpenProduct(p.id) }) {
                            Column(Modifier.padding(12.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(p.name, fontWeight = FontWeight.SemiBold)
                                    if (p.status == "ARCHIVED") Text("ARCHIVED", style = MaterialTheme.typography.labelSmall)
                                    else if (low) Text("LOW STOCK", style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error)
                                }
                                Text(
                                    "SKU: ${p.sku.ifBlank { "—" }} · Available: ${st?.availableQty ?: 0} · Value: ${moneyText(st?.stockValueMinor ?: 0, settings.currencySymbol)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "Sale price: ${moneyText(p.defaultSellingPriceMinor, settings.currencySymbol)} · Profit realized: ${moneyText(realized[p.id] ?: 0, settings.currencySymbol)}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProductDetailScreen(productId: Long, onEdit: (Long) -> Unit, vm: InventoryViewModel = viewModel()) {
    val settings by vm.settings.collectAsState()
    val detail by vm.detail.collectAsState()
    var showAdjust by remember { mutableStateOf(false) }
    LaunchedEffect(productId) { vm.loadDetail(productId) }

    Column(Modifier.fillMaxSize()) {
        VmMessage(vm)
        val d = detail
        if (d == null) {
            EmptyState("Loading…")
            return@Column
        }
        val p = d.product
        val symbol = settings.currencySymbol
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(p.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("SKU ${p.sku.ifBlank { "—" }} · ${p.category.ifBlank { "No category" }} · ${p.status}",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(onClick = { onEdit(p.id) }) { Text("Edit") }
                }
                if (p.description.isNotBlank()) Text(p.description)
            }
            item {
                val r = d.reportRow
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Inventory & profit (all time)", fontWeight = FontWeight.SemiBold)
                        Text("Purchased: ${r?.purchasedQty ?: 0} · Sold: ${r?.soldQty ?: 0} · Available: ${d.stock?.availableQty ?: 0}")
                        Text("Stock value (FIFO): ${moneyText(d.stock?.stockValueMinor ?: 0, symbol)}")
                        Text("Avg landed cost/unit: ${moneyText(r?.avgLandedPerUnitMinor ?: 0, symbol)} · Default sale price: ${moneyText(p.defaultSellingPriceMinor, symbol)}")
                        Text("Realized profit: ${moneyText(r?.realizedProfitMinor ?: 0, symbol)}")
                        Text("Estimated profit on remaining stock: ${moneyText(d.stock?.estimatedProfitMinor ?: 0, symbol)}")
                        Text("Min stock alert: ${p.minStockAlert}")
                    }
                }
            }
            item {
                Button(onClick = { showAdjust = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Record stock adjustment")
                }
            }
            item { Text("Cost layers (FIFO)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            if (d.layers.isEmpty()) {
                item { Text("No cost layers yet — buy this product to create one.") }
            } else {
                items(d.layers, key = { it.id }) { l ->
                    Text("• ${Dates.format(l.dateEpochDay)} — ${l.qtyRemaining}/${l.qtyReceived} units left, value ${moneyText(l.costRemainingMinor, symbol)}" +
                        if (l.purchaseLineId != null) " (purchase line ${l.purchaseLineId})" else " (adjustment/negative layer)")
                }
            }
            item { Text("Movement history", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            if (d.movements.isEmpty()) {
                item { Text("No movements yet.") }
            } else {
                items(d.movements, key = { it.id }) { m ->
                    Text("• ${Dates.format(m.dateEpochDay)} — ${m.type}: ${if (m.qtyDelta >= 0) "+" else ""}${m.qtyDelta}")
                }
            }
        }

        if (showAdjust) {
            AdjustmentDialog(
                onDismiss = { showAdjust = false },
                onSave = { date, delta, reason, note ->
                    vm.recordAdjustment(p.id, date, delta, reason, note)
                    showAdjust = false
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdjustmentDialog(onDismiss: () -> Unit, onSave: (Long, Int, String, String) -> Unit) {
    var date by remember { mutableLongStateOf(Dates.todayEpochDay()) }
    var qtyText by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("Damage / loss") }
    var note by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    val reasons = listOf("Damage / loss", "Found stock", "Counting correction", "Sample / giveaway", "Other")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Stock adjustment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField("Date", date, { date = it }, Modifier.fillMaxWidth())
                OutlinedTextField(qtyText, { qtyText = it }, label = { Text("Quantity change (+ add / − remove)") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(reason, {}, readOnly = true, label = { Text("Reason") },
                        modifier = Modifier.fillMaxWidth().menuAnchor(),
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) })
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        reasons.forEach { r ->
                            DropdownMenuItem(text = { Text(r) }, onClick = { reason = r; expanded = false })
                        }
                    }
                }
                OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth())
                Text("Negative adjustments consume stock FIFO and record the cost as a loss.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val delta = qtyText.trim().toIntOrNull() ?: 0
                if (delta != 0) onSave(date, delta, reason, note)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ProductEditScreen(productId: Long, onDone: () -> Unit, vm: InventoryViewModel = viewModel()) {
    val products by vm.products.collectAsState()
    val existing = products.firstOrNull { it.id == productId }
    var name by remember(productId) { mutableStateOf(existing?.name ?: "") }
    var sku by remember(productId) { mutableStateOf(existing?.sku ?: "") }
    var category by remember(productId) { mutableStateOf(existing?.category ?: "") }
    var description by remember(productId) { mutableStateOf(existing?.description ?: "") }
    var price by remember(productId) { mutableStateOf(existing?.let { Money.toMajorString(it.defaultSellingPriceMinor) } ?: "") }
    var alert by remember(productId) { mutableStateOf(existing?.minStockAlert?.toString() ?: "0") }
    var archived by remember(productId) { mutableStateOf(existing?.status == "ARCHIVED") }
    var notes by remember(productId) { mutableStateOf(existing?.notes ?: "") }
    LaunchedEffect(existing) {
        if (existing != null && name.isEmpty()) {
            name = existing.name; sku = existing.sku; category = existing.category
            description = existing.description
            price = Money.toMajorString(existing.defaultSellingPriceMinor)
            alert = existing.minStockAlert.toString(); archived = existing.status == "ARCHIVED"
            notes = existing.notes
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        VmMessage(vm)
        Text(if (productId == 0L) "Add product" else "Edit product",
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        OutlinedTextField(name, { name = it }, label = { Text("Product name *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(sku, { sku = it }, label = { Text("SKU / product code") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(category, { category = it }, label = { Text("Category") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(description, { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
        MoneyField("Default selling price per unit", price, { price = it }, Modifier.fillMaxWidth())
        OutlinedTextField(alert, { alert = it }, label = { Text("Minimum stock alert quantity") },
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Archived", Modifier.weight(1f))
            Switch(checked = archived, onCheckedChange = { archived = it })
        }
        Button(
            onClick = {
                val p = ProductEntity(
                    id = productId, name = name.trim(), sku = sku.trim(), category = category.trim(),
                    description = description.trim(),
                    defaultSellingPriceMinor = Money.parseToMinor(price) ?: 0,
                    minStockAlert = alert.toIntOrNull() ?: 0,
                    status = if (archived) "ARCHIVED" else "ACTIVE",
                    notes = notes.trim(),
                    createdAtMillis = existing?.createdAtMillis ?: 0
                )
                if (p.name.isNotBlank()) vm.saveProduct(p, onDone)
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save product") }
    }
}
