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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.inventorytracker.data.MonthlyReportEntity
import ca.inventorytracker.reports.ReportService
import ca.inventorytracker.reports.StorageHelper
import ca.inventorytracker.ui.components.ConfirmDialog
import ca.inventorytracker.ui.components.EmptyState
import ca.inventorytracker.ui.components.VmMessage
import ca.inventorytracker.ui.components.openStoredFile
import ca.inventorytracker.ui.components.shareStoredFile
import ca.inventorytracker.ui.vm.ReportsViewModel

@Composable
fun MoreScreen(onNavigate: (String) -> Unit) {
    val items = listOf(
        "monthly_reports" to ("Monthly Reports" to "Generate and check this year's monthly Excel + PDF reports"),
        "reports_archive" to ("Reports Archive" to "All generated reports by year, with open / share / regenerate"),
        "excel_data" to ("Excel Import & Export" to "Master workbook, monthly workbooks, and workbook import"),
        "pdf_reports" to ("PDF Reports" to "Generate monthly or custom-range PDF reports"),
        "expenses" to ("Expenses" to "Operational business expenses, tracked separately from landed costs"),
        "backup_restore" to ("Backup & Restore" to "Structured backup of all business data"),
        "settings" to ("Settings" to "Business, currency, allocation, reporting and theme"),
        "history" to ("Transaction History" to "Inventory movements and the audit log")
    )
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("More", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
        }
        items(items, key = { it.first }) { (route, pair) ->
            Card(Modifier.fillMaxWidth().clickable { onNavigate(route) }) {
                Column(Modifier.padding(14.dp)) {
                    Text(pair.first, fontWeight = FontWeight.SemiBold)
                    Text(pair.second, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ReportActions(
    record: MonthlyReportEntity?,
    type: String,
    yearMonth: String,
    vm: ReportsViewModel,
    label: String
) {
    val context = LocalContext.current
    var confirmRegen by remember { mutableStateOf(false) }
    val mime = if (type == ReportService.TYPE_EXCEL) StorageHelper.MIME_XLSX else StorageHelper.MIME_PDF
    val verified = record?.let { vm.verified(it) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "$label: ${verified?.status ?: "PENDING"}" +
                (verified?.fileName?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "") +
                (verified?.generatedAtMillis?.takeIf { it > 0 }?.let {
                    " · " + java.time.Instant.ofEpochMilli(it).toString().take(16).replace("T", " ")
                } ?: "") +
                (verified?.fileSize?.takeIf { it > 0 }?.let { " · ${it / 1024} KB" } ?: "") +
                (verified?.version?.takeIf { it > 1 }?.let { " · v$it" } ?: ""),
            style = MaterialTheme.typography.bodySmall
        )
        if (!verified?.lastError.isNullOrBlank()) {
            Text("Error: ${verified?.lastError}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (verified?.status == "GENERATED") {
                OutlinedButton(onClick = { openStoredFile(context, verified.fileUri, mime) }) { Text("Open") }
                OutlinedButton(onClick = { shareStoredFile(context, verified.fileUri, mime) }) { Text("Share") }
                OutlinedButton(onClick = { confirmRegen = true }) { Text("Regenerate") }
            } else {
                Button(onClick = { vm.generateMonth(yearMonth, type, regenerate = false) }) { Text("Generate") }
            }
        }
    }
    if (confirmRegen) {
        ConfirmDialog(
            title = "Regenerate $label report?",
            message = "The existing file will be replaced. The registry keeps the version and regeneration count. Historical figures are recalculated from the saved transactions, so the report stays reproducible.",
            confirmLabel = "Regenerate",
            onConfirm = { vm.generateMonth(yearMonth, type, regenerate = true); confirmRegen = false },
            onDismiss = { confirmRegen = false }
        )
    }
}

@Composable
fun MonthlyReportsScreen(vm: ReportsViewModel = viewModel()) {
    val reports by vm.reports.collectAsState()
    val months by vm.months.collectAsState()
    Column(Modifier.fillMaxSize()) {
        VmMessage(vm)
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Monthly Reports", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Reports for each completed month are generated automatically on the 1st. Missed months are recovered when the app starts.",
                    style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { vm.checkMissed() }) { Text("Check for missed reports now") }
            }
            if (months.isEmpty()) {
                item { EmptyState("No completed months yet — your first monthly report appears after the 1st of next month.") }
            }
            items(months, key = { it }) { ym ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(ym, fontWeight = FontWeight.Bold)
                        ReportActions(
                            reports.firstOrNull { it.yearMonth == ym && it.type == ReportService.TYPE_EXCEL },
                            ReportService.TYPE_EXCEL, ym, vm, "Excel"
                        )
                        ReportActions(
                            reports.firstOrNull { it.yearMonth == ym && it.type == ReportService.TYPE_PDF },
                            ReportService.TYPE_PDF, ym, vm, "PDF"
                        )
                        OutlinedButton(onClick = { vm.generateBoth(ym, regenerate = true) }) {
                            Text("Regenerate both")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReportsArchiveScreen(vm: ReportsViewModel = viewModel()) {
    val reports by vm.reports.collectAsState()
    val context = LocalContext.current
    val verifiedReports = reports.map { vm.verified(it) }
    val byYear = verifiedReports.groupBy { it.yearMonth.take(4) }.toSortedMap(reverseOrder())
    Column(Modifier.fillMaxSize()) {
        VmMessage(vm)
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Reports Archive", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("File presence is verified against storage. A report whose file is missing is marked Needs Attention and can be regenerated.",
                    style = MaterialTheme.typography.bodySmall)
            }
            if (verifiedReports.isEmpty()) {
                item { EmptyState("No reports generated yet.") }
            }
            byYear.forEach { (year, yearReports) ->
                item {
                    Text(year, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                items(yearReports.sortedByDescending { it.yearMonth }, key = { it.id }) { r ->
                    val mime = if (r.type == ReportService.TYPE_EXCEL) StorageHelper.MIME_XLSX else StorageHelper.MIME_PDF
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${r.yearMonth} — ${r.type}", fontWeight = FontWeight.SemiBold)
                            Text("${r.fileName} · ${r.status}" +
                                (if (r.fileSize > 0) " · ${r.fileSize / 1024} KB" else "") +
                                (if (r.version > 1) " · v${r.version} (${r.regeneratedCount} regenerations)" else ""),
                                style = MaterialTheme.typography.bodySmall)
                            if (r.lastError.isNotBlank()) {
                                Text(r.lastError, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (r.status == "GENERATED") {
                                    OutlinedButton(onClick = { openStoredFile(context, r.fileUri, mime) }) { Text("Open") }
                                    OutlinedButton(onClick = { shareStoredFile(context, r.fileUri, mime) }) { Text("Share") }
                                }
                                OutlinedButton(onClick = { vm.generateMonth(r.yearMonth, r.type, regenerate = true) }) {
                                    Text("Regenerate")
                                }
                            }
                        }
                    }
                }
            }
            item {
                OutlinedButton(onClick = { vm.exportAllMonthly() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Export all monthly Excel workbooks")
                }
            }
        }
    }
}
