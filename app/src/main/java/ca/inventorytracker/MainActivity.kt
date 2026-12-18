package ca.inventorytracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ca.inventorytracker.ui.AppIcons
import ca.inventorytracker.ui.screens.AnalyticsScreen
import ca.inventorytracker.ui.screens.BackupRestoreScreen
import ca.inventorytracker.ui.screens.DashboardScreen
import ca.inventorytracker.ui.screens.ExcelDataScreen
import ca.inventorytracker.ui.screens.ExpensesScreen
import ca.inventorytracker.ui.screens.HistoryScreen
import ca.inventorytracker.ui.screens.InventoryScreen
import ca.inventorytracker.ui.screens.MonthlyReportsScreen
import ca.inventorytracker.ui.screens.MoreScreen
import ca.inventorytracker.ui.screens.PdfReportsScreen
import ca.inventorytracker.ui.screens.ProductDetailScreen
import ca.inventorytracker.ui.screens.ProductEditScreen
import ca.inventorytracker.ui.screens.PurchaseDetailScreen
import ca.inventorytracker.ui.screens.PurchaseEditScreen
import ca.inventorytracker.ui.screens.PurchasesScreen
import ca.inventorytracker.ui.screens.ReportsArchiveScreen
import ca.inventorytracker.ui.screens.SaleDetailScreen
import ca.inventorytracker.ui.screens.SaleEditScreen
import ca.inventorytracker.ui.screens.SalesScreen
import ca.inventorytracker.ui.screens.SettingsScreen
import ca.inventorytracker.ui.theme.InventoryTheme
import ca.inventorytracker.ui.vm.SettingsViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { InventoryRoot() }
    }
}

private data class Tab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InventoryRoot(settingsVm: SettingsViewModel = viewModel()) {
    val settings by settingsVm.settings.collectAsState()
    InventoryTheme(themeMode = settings.themeMode) {
        val navController = rememberNavController()
        val tabs = listOf(
            Tab("dashboard", "Dashboard", Icons.Default.Home),
            Tab("inventory", "Inventory", AppIcons.Inventory),
            Tab("purchases", "Purchases", Icons.Default.ShoppingCart),
            Tab("sales", "Sales", AppIcons.Receipt),
            Tab("analytics", "Analytics", AppIcons.BarChart)
        )
        val backStack by navController.currentBackStackEntryAsState()
        val currentRoute = backStack?.destination?.route ?: "dashboard"
        val isTab = tabs.any { it.route == currentRoute }
        val titles = mapOf(
            "dashboard" to "Dashboard", "inventory" to "Inventory", "purchases" to "Purchases",
            "sales" to "Sales", "analytics" to "Analytics", "more" to "More",
            "monthly_reports" to "Monthly Reports", "reports_archive" to "Reports Archive",
            "excel_data" to "Excel Import & Export", "pdf_reports" to "PDF Reports",
            "expenses" to "Expenses", "backup_restore" to "Backup & Restore",
            "settings" to "Settings", "history" to "Transaction History",
            "product/{id}" to "Product", "product_edit/{id}" to "Product",
            "batch/{id}" to "Purchase Batch", "batch_edit/{id}" to "Purchase Batch",
            "sale/{id}" to "Sale", "sale_new" to "New Sale"
        )
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(titles[currentRoute] ?: settings.businessName) },
                    navigationIcon = {
                        if (!isTab) {
                            IconButton(onClick = { navController.popBackStack() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                            }
                        }
                    },
                    actions = {
                        if (currentRoute != "more") {
                            IconButton(onClick = { navController.navigate("more") }) {
                                Icon(Icons.Default.MoreVert, "More")
                            }
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo("dashboard") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        ) { padding ->
            NavHost(navController, startDestination = "dashboard", modifier = Modifier.padding(padding)) {
                composable("dashboard") { DashboardScreen() }
                composable("inventory") {
                    InventoryScreen(
                        onOpenProduct = { navController.navigate("product/$it") },
                        onAddProduct = { navController.navigate("product_edit/0") }
                    )
                }
                composable(
                    "product/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })
                ) { entry ->
                    ProductDetailScreen(
                        productId = entry.arguments?.getLong("id") ?: 0L,
                        onEdit = { navController.navigate("product_edit/$it") }
                    )
                }
                composable(
                    "product_edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })
                ) { entry ->
                    ProductEditScreen(
                        productId = entry.arguments?.getLong("id") ?: 0L,
                        onDone = { navController.popBackStack() }
                    )
                }
                composable("purchases") {
                    PurchasesScreen(
                        onOpenBatch = { navController.navigate("batch/$it") },
                        onAddBatch = { navController.navigate("batch_edit/0") }
                    )
                }
                composable(
                    "batch/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })
                ) { entry ->
                    PurchaseDetailScreen(
                        batchId = entry.arguments?.getLong("id") ?: 0L,
                        onEdit = { navController.navigate("batch_edit/$it") }
                    )
                }
                composable(
                    "batch_edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })
                ) { entry ->
                    PurchaseEditScreen(
                        batchId = entry.arguments?.getLong("id") ?: 0L,
                        onDone = { navController.popBackStack() }
                    )
                }
                composable("sales") {
                    SalesScreen(
                        onOpenSale = { navController.navigate("sale/$it") },
                        onAddSale = { navController.navigate("sale_new") }
                    )
                }
                composable("sale_new") {
                    SaleEditScreen(saleId = 0L, onDone = { navController.popBackStack() })
                }
                composable(
                    "sale_edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })
                ) { entry ->
                    SaleEditScreen(
                        saleId = entry.arguments?.getLong("id") ?: 0L,
                        onDone = { navController.popBackStack() }
                    )
                }
                composable(
                    "sale/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })
                ) { entry ->
                    SaleDetailScreen(
                        saleId = entry.arguments?.getLong("id") ?: 0L,
                        onEdit = { navController.navigate("sale_edit/$it") }
                    )
                }
                composable("analytics") { AnalyticsScreen() }
                composable("more") { MoreScreen(onNavigate = { navController.navigate(it) }) }
                composable("monthly_reports") { MonthlyReportsScreen() }
                composable("reports_archive") { ReportsArchiveScreen() }
                composable("excel_data") { ExcelDataScreen() }
                composable("pdf_reports") { PdfReportsScreen() }
                composable("expenses") { ExpensesScreen() }
                composable("backup_restore") { BackupRestoreScreen() }
                composable("settings") { SettingsScreen() }
                composable("history") { HistoryScreen() }
            }
        }
    }
}
