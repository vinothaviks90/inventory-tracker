package ca.inventorytracker.ui.screens

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.inventorytracker.core.AllocationMethod
import ca.inventorytracker.core.Dates
import ca.inventorytracker.core.Money
import ca.inventorytracker.data.ExpenseEntity
import ca.inventorytracker.reports.StorageHelper
import ca.inventorytracker.ui.components.ConfirmDialog
import ca.inventorytracker.ui.components.DateField
import ca.inventorytracker.ui.components.EmptyState
import ca.inventorytracker.ui.components.MoneyField
import ca.inventorytracker.ui.components.VmMessage
import ca.inventorytracker.ui.components.moneyText
import ca.inventorytracker.ui.components.openStoredFile
import ca.inventorytracker.ui.components.shareStoredFile
import ca.inventorytracker.ui.vm.ExpensesViewModel
import ca.inventorytracker.ui.vm.HistoryViewModel
import ca.inventorytracker.ui.vm.ReportsViewModel
import ca.inventorytracker.ui.vm.SettingsViewModel

@Composable
fun ExcelDataScreen(vm: ReportsViewModel = viewModel()) {
    val context = LocalContext.current
    val lastFile by vm.lastFile.collectAsState()
    val preview by vm.importPreview.collectAsState()
    val months by vm.months.collectAsState()
    var importUri by remember { mutableStateOf<Uri?>(null) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.previewImport(uri)
    }
    Column(Modifier.fillMaxSize()) {
        VmMessage(vm)
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Excel Import & Export", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("The master workbook holds the full business history in 11 sheets. Monthly workbooks hold one month each. The app database stays authoritative — Excel is never the only copy.",
                    style = MaterialTheme.typography.bodySmall)
            }
            item {
                Button(onClick = { vm.exportMaster() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Export master workbook (Inventory_Master.xlsx)")
                }
            }
            item { Text("Monthly workbooks", fontWeight = FontWeight.SemiBold) }
            if (months.isEmpty()) {
                item { Text("No completed months yet.") }
            } else {
                items(months, key = { it }) { ym ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(ym)
                        OutlinedButton(onClick = { vm.exportMonthly(ym) }) { Text("Export") }
                    }
                }
            }
            item {
                OutlinedButton(onClick = { vm.exportAllMonthly() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Export all monthly workbooks")
                }
            }
            item {
                Spacer(Modifier.height(6.dp))
                Text("Import a master workbook", fontWeight = FontWeight.SemiBold)
                Text("Validation, duplicate detection by ID and a preview run before anything is written. Existing records are never overwritten silently, and an internal backup is taken first. Returns/refunds are not carried by Excel — use a structured backup for those.",
                    style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = {
                        importLauncher.launch(arrayOf(StorageHelper.MIME_XLSX, "application/octet-stream"))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Choose workbook to import…") }
            }
            lastFile?.let { f ->
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Saved: ${f.displayName}", fontWeight = FontWeight.SemiBold)
                            Text("${f.sizeBytes / 1024} KB", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val mime = if (f.displayName.endsWith(".pdf")) StorageHelper.MIME_PDF
                                    else if (f.displayName.endsWith(".json")) StorageHelper.MIME_JSON
                                    else StorageHelper.MIME_XLSX
                                OutlinedButton(onClick = { openStoredFile(context, f.uriString, mime) }) { Text("Open") }
                                OutlinedButton(onClick = { shareStoredFile(context, f.uriString, mime) }) { Text("Share") }
                            }
                        }
                    }
                }
            }
        }
    }

    preview?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.importPreview.value = null },
            title = { Text("Import preview") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (p.fatalError != null) {
                        Text(p.fatalError, color = MaterialTheme.colorScheme.error)
                    } else {
                        Text("New products: ${p.newProducts.size} (duplicates skipped: ${p.duplicateProducts})")
                        Text("New purchase batches: ${p.newBatches.size} (duplicates skipped: ${p.duplicateBatches})")
                        Text("New sales: ${p.newSales.size} (duplicates skipped: ${p.duplicateSales})")
                        Text("Sales are re-costed through FIFO in date order; a sale whose stock cannot be traced will be skipped and reported.")
                    }
                    p.invalidRows.forEach { Text("Invalid: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    p.warnings.forEach { Text("Note: $it", style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                if (p.canApply) {
                    TextButton(onClick = { vm.applyImport() }) { Text("Import") }
                }
            },
            dismissButton = { TextButton(onClick = { vm.importPreview.value = null }) { Text("Close") } }
        )
    }
}

@Composable
fun PdfReportsScreen(vm: ReportsViewModel = viewModel()) {
    val context = LocalContext.current
    val months by vm.months.collectAsState()
    val lastFile by vm.lastFile.collectAsState()
    var from by remember { mutableLongStateOf(Dates.todayEpochDay() - 30) }
    var to by remember { mutableLongStateOf(Dates.todayEpochDay()) }
    Column(Modifier.fillMaxSize()) {
        VmMessage(vm)
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("PDF Reports", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("A4 reports with the financial summary, product-wise table, stock valuation and charts. Generated from saved transactions, never from screen values.",
                    style = MaterialTheme.typography.bodySmall)
            }
            item { Text("Monthly PDF", fontWeight = FontWeight.SemiBold) }
            if (months.isEmpty()) {
                item { Text("No completed months yet.") }
            } else {
                items(months, key = { it }) { ym ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(ym)
                        OutlinedButton(onClick = { vm.generatePdfMonthly(ym) }) { Text("Generate PDF") }
                    }
                }
            }
            item {
                Text("Custom range PDF", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                DateField("From", from, { from = it }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                DateField("To", to, { to = it }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { vm.generatePdfRange(Dates.Range(minOf(from, to), maxOf(from, to), "Custom")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Generate PDF for range") }
            }
            lastFile?.let { f ->
                if (f.displayName.endsWith(".pdf")) {
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Saved: ${f.displayName}", fontWeight = FontWeight.SemiBold)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(onClick = { openStoredFile(context, f.uriString, StorageHelper.MIME_PDF) }) { Text("View") }
                                    OutlinedButton(onClick = { shareStoredFile(context, f.uriString, StorageHelper.MIME_PDF) }) { Text("Share") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExpensesScreen(vm: ExpensesViewModel = viewModel()) {
    val expenses by vm.expenses.collectAsState()
    val settings by vm.settings.collectAsState()
    var editing by remember { mutableStateOf<ExpenseEntity?>(null) }
    var showForm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        VmMessage(vm)
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("Expenses", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Operational expenses only — rent, packaging, ads, software. Purchase and shipping costs are capitalized into inventory and never entered here (no double counting).",
                    style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                Button(onClick = { editing = null; showForm = true }, modifier = Modifier.fillMaxWidth()) { Text("Add expense") }
                Text("Total recorded: ${moneyText(expenses.sumOf { it.amountMinor }, settings.currencySymbol)}",
                    fontWeight = FontWeight.SemiBold)
            }
            if (expenses.isEmpty()) {
                item { EmptyState("No expenses recorded yet.") }
            }
            items(expenses, key = { it.id }) { e ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${e.category} — ${moneyText(e.amountMinor, settings.currencySymbol)}", fontWeight = FontWeight.SemiBold)
                            Text(Dates.format(e.dateEpochDay), style = MaterialTheme.typography.bodySmall)
                        }
                        if (e.description.isNotBlank()) Text(e.description, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { editing = e; showForm = true }) { Text("Edit") }
                            OutlinedButton(onClick = { vm.delete(e) }) { Text("Delete") }
                        }
                    }
                }
            }
        }
    }
    if (showForm) {
        ExpenseFormDialog(
            initial = editing,
            onDismiss = { showForm = false },
            onSave = { vm.save(it); showForm = false }
        )
    }
}

@Composable
private fun ExpenseFormDialog(initial: ExpenseEntity?, onDismiss: () -> Unit, onSave: (ExpenseEntity) -> Unit) {
    var date by remember { mutableLongStateOf(initial?.dateEpochDay ?: Dates.todayEpochDay()) }
    var category by remember { mutableStateOf(initial?.category ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var amount by remember { mutableStateOf(initial?.let { Money.toMajorString(it.amountMinor) } ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add expense" else "Edit expense") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField("Date", date, { date = it }, Modifier.fillMaxWidth())
                OutlinedTextField(category, { category = it }, label = { Text("Category (Rent, Packaging, Ads…)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                MoneyField("Amount", amount, { amount = it }, Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amt = Money.parseToMinor(amount) ?: 0
                if (category.isNotBlank() && amt > 0) {
                    onSave(ExpenseEntity(initial?.id ?: 0, date, category.trim(), description.trim(), amt))
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun BackupRestoreScreen(vm: ReportsViewModel = viewModel()) {
    val context = LocalContext.current
    val lastFile by vm.lastFile.collectAsState()
    var confirmRestore by remember { mutableStateOf<Uri?>(null) }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) confirmRestore = uri
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        VmMessage(vm)
        Text("Backup & Restore", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("The structured backup contains every product, purchase, allocation, sale, FIFO cost assignment, return, movement, expense and setting. Excel and PDF files are portable business records, but this backup is the complete restore source.",
            style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { vm.exportBackup() }, modifier = Modifier.fillMaxWidth()) { Text("Back up all app data") }
        lastFile?.let { f ->
            if (f.displayName.endsWith(".json")) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Saved: ${f.displayName}", fontWeight = FontWeight.SemiBold)
                        OutlinedButton(onClick = { shareStoredFile(context, f.uriString, StorageHelper.MIME_JSON) }) { Text("Share backup") }
                    }
                }
            }
        }
        OutlinedButton(
            onClick = { restoreLauncher.launch(arrayOf(StorageHelper.MIME_JSON, "application/octet-stream")) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Restore from a backup file…") }
        Text("Restoring replaces all current data. A recovery backup of the current data is saved inside the app first, and the file is validated before anything is replaced.",
            style = MaterialTheme.typography.bodySmall)
    }
    confirmRestore?.let { uri ->
        ConfirmDialog(
            title = "Restore this backup?",
            message = "All current business data will be replaced by the backup. A recovery backup of the current data is taken first.",
            confirmLabel = "Restore",
            onConfirm = { vm.restoreBackup(uri); confirmRestore = null },
            onDismiss = { confirmRestore = null }
        )
    }
}

@Composable
fun SettingsScreen(vm: SettingsViewModel = viewModel()) {
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current
    var businessName by remember(settings.businessName) { mutableStateOf(settings.businessName) }
    var currencyCode by remember(settings.currencyCode) { mutableStateOf(settings.currencyCode) }
    var currencySymbol by remember(settings.currencySymbol) { mutableStateOf(settings.currencySymbol) }
    var defaultMethod by remember(settings.defaultAllocationMethod) { mutableStateOf(settings.defaultAllocationMethod) }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            ca.inventorytracker.reports.StorageHelper(context).persistTreePermission(uri)
            vm.setReportFolder(uri.toString())
        }
    }
    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        VmMessage(vm)
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        OutlinedTextField(businessName, { businessName = it }, label = { Text("Business name (shown on reports)") }, modifier = Modifier.fillMaxWidth())
        var showCurrencyPicker by remember { mutableStateOf(false) }
        val selectedCurrency = ca.inventorytracker.core.Currencies.byCode(currencyCode)
        OutlinedButton(onClick = { showCurrencyPicker = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Currency: ${selectedCurrency.symbol}  ·  ${selectedCurrency.code} — ${selectedCurrency.name}")
        }
        Text("Tap to change — all prices in the app and reports use this currency.",
            style = MaterialTheme.typography.bodySmall)
        if (showCurrencyPicker) {
            var query by remember { mutableStateOf("") }
            val options = ca.inventorytracker.core.Currencies.ALL.filter {
                query.isBlank() || it.code.contains(query, true) || it.name.contains(query, true)
            }
            AlertDialog(
                onDismissRequest = { showCurrencyPicker = false },
                title = { Text("Select currency") },
                text = {
                    Column {
                        OutlinedTextField(query, { query = it }, label = { Text("Search") },
                            modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(Modifier.height(320.dp)) {
                            items(options) { c ->
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        currencyCode = c.code; currencySymbol = c.symbol
                                        showCurrencyPicker = false
                                    }.padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(c.symbol, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp))
                                    Column {
                                        Text("${c.code} — ${c.name}")
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showCurrencyPicker = false }) { Text("Cancel") } }
            )
        }
        Text("Default shipping allocation method", fontWeight = FontWeight.SemiBold)
        AllocationMethod.values().forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = defaultMethod == m.name, onClick = { defaultMethod = m.name })
                Text(m.name.replace("_", " "))
            }
        }
        Text("Inventory costing method: FIFO (fixed default)", style = MaterialTheme.typography.bodyMedium)
        SettingSwitch("Allow negative inventory (sell beyond available stock)",
            settings.allowNegativeStock) { vm.save(settings.copy(allowNegativeStock = it)) }
        SettingSwitch("Automatic monthly reports (Excel + PDF on the 1st)",
            settings.monthlyReportsEnabled) { vm.save(settings.copy(monthlyReportsEnabled = it)) }
        SettingSwitch("Low-stock alerts on the dashboard",
            settings.lowStockAlertsEnabled) { vm.save(settings.copy(lowStockAlertsEnabled = it)) }
        Text("Report destination folder", fontWeight = FontWeight.SemiBold)
        Text(
            if (settings.reportFolderUri.isBlank()) "Not set — reports are saved inside the app (Documents/InventoryTracker layout is used once a folder is picked)."
            else "Custom folder selected. Files go to InventoryTracker/Master and InventoryTracker/Monthly/<year> inside it.",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedButton(onClick = { folderLauncher.launch(null) }, modifier = Modifier.fillMaxWidth()) {
            Text("Choose report folder…")
        }
        Text("Theme", fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("SYSTEM", "LIGHT", "DARK").forEach { mode ->
                androidx.compose.material3.FilterChip(
                    selected = settings.themeMode == mode,
                    onClick = { vm.save(settings.copy(themeMode = mode)) },
                    label = { Text(mode) }
                )
            }
        }
        Button(
            onClick = {
                vm.save(settings.copy(
                    businessName = businessName.trim().ifEmpty { settings.businessName },
                    currencyCode = currencyCode.trim().ifEmpty { "INR" },
                    currencySymbol = currencySymbol.trim().ifEmpty { "₹" },
                    defaultAllocationMethod = defaultMethod
                ))
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save settings") }
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun HistoryScreen(vm: HistoryViewModel = viewModel()) {
    val movements by vm.movements.collectAsState()
    val audit by vm.audit.collectAsState()
    val names by vm.productNames.collectAsState()
    var tab by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        VmMessage(vm)
        Text("Transaction History", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            androidx.compose.material3.FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Inventory movements") })
            androidx.compose.material3.FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Audit log") })
        }
        Spacer(Modifier.height(8.dp))
        if (tab == 0) {
            if (movements.isEmpty()) EmptyState("No movements yet.")
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(movements, key = { it.id }) { m ->
                    Text("${Dates.format(m.dateEpochDay)} — ${names[m.productId] ?: "Product ${m.productId}"}: ${m.type} ${if (m.qtyDelta >= 0) "+" else ""}${m.qtyDelta}" +
                        if (m.note.isNotBlank()) " (${m.note})" else "",
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else {
            if (audit.isEmpty()) EmptyState("No audit entries yet.")
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(audit, key = { it.id }) { a ->
                    val when_ = java.time.Instant.ofEpochMilli(a.timestampMillis).toString().take(16).replace("T", " ")
                    Text("$when_ — ${a.entityType} #${a.entityId}: ${a.action}${if (a.details.isNotBlank()) " (${a.details})" else ""}",
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
