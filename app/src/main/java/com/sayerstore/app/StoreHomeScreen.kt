package com.sayerstore.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class HomeProfile(
    val id: String,
    val full_name: String? = null,
    val role_code: String,
    val is_active: Boolean
)

@Serializable
private data class HomeCategory(
    val id: String,
    val name: String,
    val description: String? = null,
    val is_active: Boolean = true
)

@Serializable
private data class HomeProduct(
    val id: String,
    val sku: String? = null,
    val barcode: String? = null,
    val name: String,
    val category_id: String? = null,
    val unit_name: String = "قطعة",
    val sale_price: Double = 0.0,
    val cost_price: Double = 0.0,
    val min_stock: Double = 0.0,
    val track_stock: Boolean = true,
    val is_active: Boolean = true
)

private suspend fun loadHomeProducts(): List<HomeProduct> {
    val response = SupabaseProvider.client.functions.invoke(
        function = "store-operations",
        body = buildJsonObject { put("action", "list_products") }
    )
    return Json { ignoreUnknownKeys = true }.decodeFromString<List<HomeProduct>>(response.bodyAsText())
}

@Serializable
private data class HomeCustomer(
    val id: String,
    val customer_number: String? = null,
    val full_name: String,
    val phone: String? = null,
    val opening_balance: Double = 0.0,
    val is_active: Boolean = true
)

@Serializable
private data class HomeStock(
    val warehouse_id: String,
    val product_id: String,
    val quantity: Double,
    val reserved_quantity: Double = 0.0
)

@Serializable
private data class HomeSale(
    val id: String,
    val invoice_number: String? = null,
    val status: String,
    val total_amount: Double,
    val paid_amount: Double,
    val currency: String = "YER",
    val created_at: String
)

private enum class HomeTab(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    DASHBOARD("الرئيسية", Icons.Filled.Home),
    PRODUCTS("المنتجات", Icons.Filled.Inventory),
    STOCK("المخزون", Icons.Filled.Inventory),
    SALES("المبيعات", Icons.Filled.Receipt),
    CUSTOMERS("العملاء", Icons.Filled.People),
    PURCHASES("المشتريات", Icons.Filled.Receipt),
    ACCOUNTING("المصروفات", Icons.Filled.Receipt),
    MORE("المزيد", Icons.Filled.MoreHoriz)
}

@Composable
fun StoreApplication(onLogout: () -> Unit) {
    var profile by remember { mutableStateOf<HomeProfile?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var selectedTab by remember { mutableStateOf(HomeTab.DASHBOARD) }
    var showEmployees by remember { mutableStateOf(false) }
    var showCategories by remember { mutableStateOf(false) }
    var showReports by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            val userId = SupabaseProvider.client.auth.currentUserOrNull()?.id
                ?: throw IllegalStateException("انتهت جلسة الدخول. سجّل الدخول مجدداً.")
            profile = SupabaseProvider.client.from("profiles")
                .select().decodeList<HomeProfile>().firstOrNull { it.id == userId }
            if (profile == null || profile?.is_active != true) {
                errorMessage = "الحساب غير مفعّل. تواصل مع مالك المتجر."
            }
        } catch (e: Exception) {
            errorMessage = e.message ?: "تعذر التحقق من صلاحيات الحساب."
        } finally {
            loading = false
        }
    }

    if (loading) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
        }
        return
    }

    val current = profile
    if (current?.is_active == true && current.role_code == "customer") {
        CustomerPortalScreen(onLogout = onLogout)
        return
    }
    if (current == null || !current.is_active) {
        Column(Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(errorMessage ?: "الحساب غير مفعّل", color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onLogout) { Text("العودة إلى تسجيل الدخول") }
        }
        return
    }

    if (showSettings) {
        Column(Modifier.fillMaxSize()) {
            OutlinedButton(
                onClick = { showSettings = false },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            ) { Text("العودة إلى لوحة المتجر") }
            StoreSettingsScreen()
        }
        return
    }

    if (showReports) {
        Column(Modifier.fillMaxSize()) {
            OutlinedButton(
                onClick = { showReports = false },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            ) { Text("العودة إلى لوحة المتجر") }
            ReportsScreen()
        }
        return
    }

    if (showCategories) {
        Column(Modifier.fillMaxSize()) {
            OutlinedButton(
                onClick = { showCategories = false },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            ) { Text("العودة إلى لوحة المتجر") }
            CategoriesScreen()
        }
        return
    }

    if (showEmployees) {
        Column(Modifier.fillMaxSize()) {
            OutlinedButton(
                onClick = { showEmployees = false },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            ) { Text("العودة إلى لوحة المتجر") }
            EmployeeManagementScreen(onLogout = onLogout)
        }
        return
    }

    val isAdmin = current.role_code == "owner" || current.role_code == "manager"
    val canManagePurchases = current.role_code in listOf("owner", "manager", "accountant", "warehouse_keeper")
    val canManageAccounting = current.role_code in listOf("owner", "manager", "accountant")
    val canManageCategories = current.role_code in listOf("owner", "manager", "warehouse_keeper")
    val canViewReports = current.role_code in listOf("owner", "manager", "accountant")
    Scaffold(
        bottomBar = {
            NavigationBar {
                listOf(
                    HomeTab.DASHBOARD,
                    HomeTab.PRODUCTS,
                    HomeTab.SALES,
                    HomeTab.STOCK,
                    HomeTab.MORE
                ).forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.title) },
                        label = { Text(tab.title, maxLines = 1) }
                    )
                }
            }
        }
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("SAYER STORE", style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold)
                    Text(current.full_name?.takeIf { it.isNotBlank() } ?: current.role_code,
                        style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isAdmin) {
                        OutlinedButton(onClick = { showEmployees = true }) { Text("الموظفون") }
                    }
                    OutlinedButton(onClick = onLogout) { Text("خروج") }
                }
            }
            when (selectedTab) {
                HomeTab.DASHBOARD -> DashboardScreen(
                    profile = current,
                    onProducts = { selectedTab = HomeTab.PRODUCTS },
                    onStock = { selectedTab = HomeTab.STOCK },
                    onSales = { selectedTab = HomeTab.SALES },
                    onCustomers = { selectedTab = HomeTab.CUSTOMERS },
                    onPurchases = { selectedTab = HomeTab.PURCHASES },
                    onAccounting = { selectedTab = HomeTab.ACCOUNTING },
                    onCategories = { showCategories = true },
                    onReports = { showReports = true },
                    onSettings = { showSettings = true },
                    onEmployees = { showEmployees = true },
                    canManageEmployees = isAdmin,
                    canManagePurchases = canManagePurchases,
                    canManageAccounting = canManageAccounting,
                    canManageCategories = canManageCategories,
                    canViewReports = canViewReports,
                    canManageSettings = isAdmin
                )
                HomeTab.PRODUCTS -> ProductsScreen(role = current.role_code)
                HomeTab.STOCK -> StockScreen(role = current.role_code)
                HomeTab.SALES -> SalesScreen()
                HomeTab.CUSTOMERS -> CustomersScreen()
                HomeTab.PURCHASES -> PurchaseManagementScreen()
                HomeTab.ACCOUNTING -> ExpensesScreen()
                HomeTab.MORE -> MoreManagementScreen(
                    onCustomers = { selectedTab = HomeTab.CUSTOMERS },
                    onPurchases = { selectedTab = HomeTab.PURCHASES },
                    onAccounting = { selectedTab = HomeTab.ACCOUNTING },
                    onCategories = { showCategories = true },
                    onReports = { showReports = true },
                    onSettings = { showSettings = true },
                    onEmployees = { showEmployees = true },
                    canManagePurchases = canManagePurchases,
                    canManageAccounting = canManageAccounting,
                    canManageCategories = canManageCategories,
                    canViewReports = canViewReports,
                    canManageEmployees = isAdmin,
                    canManageSettings = isAdmin
                )
            }
        }
    }
}

@Composable
private fun DashboardScreen(
    profile: HomeProfile,
    onProducts: () -> Unit,
    onStock: () -> Unit,
    onSales: () -> Unit,
    onCustomers: () -> Unit,
    onPurchases: () -> Unit,
    onAccounting: () -> Unit,
    onCategories: () -> Unit,
    onReports: () -> Unit,
    onSettings: () -> Unit,
    onEmployees: () -> Unit,
    canManageEmployees: Boolean,
    canManagePurchases: Boolean,
    canManageAccounting: Boolean,
    canManageCategories: Boolean,
    canViewReports: Boolean,
    canManageSettings: Boolean
) {
    var productCount by remember { mutableStateOf("—") }
    var customerCount by remember { mutableStateOf("—") }
    var saleCount by remember { mutableStateOf("—") }
    var salesTotal by remember { mutableStateOf(0.0) }
    var collectedTotal by remember { mutableStateOf(0.0) }
    var recentSales by remember { mutableStateOf(emptyList<HomeSale>()) }
    var dailySales by remember { mutableStateOf(emptyList<Double>()) }
    var loading by remember { mutableStateOf(true) }

    suspend fun refreshDashboard() {
        loading = true
        runCatching {
            productCount = SupabaseProvider.client.from("products")
                .select(columns = Columns.list("id"))
                .decodeList<kotlinx.serialization.json.JsonObject>().size.toString()
        }
        runCatching {
            customerCount = SupabaseProvider.client.from("customers").select()
                .decodeList<HomeCustomer>().size.toString()
        }
        runCatching {
            val rows = SupabaseProvider.client.from("sales")
                .select(columns = Columns.list(
                    "id", "invoice_number", "status", "total_amount",
                    "paid_amount", "currency", "created_at"
                )).decodeList<HomeSale>()
            val confirmedRows = rows.filter { it.status == "confirmed" }
            saleCount = confirmedRows.size.toString()
            salesTotal = confirmedRows.sumOf { it.total_amount }
            collectedTotal = confirmedRows.sumOf { it.paid_amount }
            recentSales = confirmedRows.sortedByDescending { it.created_at }.take(4)
            dailySales = confirmedRows.groupBy { it.created_at.take(10) }
                .toSortedMap().values.map { day -> day.sumOf { it.total_amount } }.takeLast(7)
        }
        loading = false
    }
    LaunchedEffect(Unit) { refreshDashboard() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            ),
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    "BMH  •  SAYER STORE",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "مرحباً، " + (profile.full_name?.takeIf { it.isNotBlank() } ?: "مدير المتجر"),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "نظرة مباشرة على أداء متجرك اليوم",
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    "إجمالي المبيعات المسجلة",
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    dashboardMoney(salesTotal) + " ر.ي",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "المحصل: " + dashboardMoney(collectedTotal) + " ر.ي",
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "BMH",
                        color = MaterialTheme.colorScheme.tertiary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }

        Text("ملخص المتجر", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("المنتجات", productCount, Modifier.weight(1f))
            MetricCard("العملاء", customerCount, Modifier.weight(1f))
            MetricCard("الفواتير", saleCount, Modifier.weight(1f))
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("حركة المبيعات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("حسب الأيام المسجلة في النظام", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("آخر 7 أيام", color = MaterialTheme.colorScheme.tertiary,
                        style = MaterialTheme.typography.labelMedium)
                }
                if (dailySales.isEmpty()) {
                    Text(
                        if (loading) "جارٍ تحميل بيانات المبيعات..." else "ستظهر حركة المبيعات هنا بعد تسجيل أول فاتورة.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    val maxValue = (dailySales.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
                    Row(
                        Modifier.fillMaxWidth().height(104.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        dailySales.forEach { amount ->
                            Column(
                                Modifier.weight(1f).fillMaxHeight(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                Text(
                                    dashboardMoney(amount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Spacer(Modifier.height(5.dp))
                                Box(
                                    Modifier.fillMaxWidth().height(
                                        (72.0 * (amount / maxValue)).coerceAtLeast(5.0).dp
                                    ).background(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.shapes.small
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("آخر الفواتير", modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "المتبقي: " + dashboardMoney((salesTotal - collectedTotal).coerceAtLeast(0.0)) + " ر.ي",
                        color = MaterialTheme.colorScheme.tertiary,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                if (recentSales.isEmpty()) {
                    Text(
                        if (loading) "جارٍ تحميل الفواتير..." else "لا توجد فواتير مسجلة حتى الآن.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    recentSales.forEach { sale ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(sale.invoice_number ?: "فاتورة بيع",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold)
                                Text(sale.created_at.replace("T", " ").take(16),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(dashboardMoney(sale.total_amount) + " ر.ي",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold)
                                Text(
                                    if (sale.paid_amount >= sale.total_amount) "مكتملة السداد" else "متبقي",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sale.paid_amount >= sale.total_amount)
                                        MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }
                    }
                }
                OutlinedButton(onClick = onSales, modifier = Modifier.fillMaxWidth()) {
                    Text("عرض جميع الفواتير")
                }
            }
        }

        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("الوصول السريع", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onProducts, modifier = Modifier.weight(1f)) { Text("المنتجات") }
                    Button(onClick = onStock, modifier = Modifier.weight(1f)) { Text("المخزون") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onSales, modifier = Modifier.weight(1f)) { Text("المبيعات") }
                    OutlinedButton(onClick = onCustomers, modifier = Modifier.weight(1f)) { Text("العملاء") }
                }
                if (canManagePurchases || canManageAccounting) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canManagePurchases) {
                            OutlinedButton(onClick = onPurchases, modifier = Modifier.weight(1f)) { Text("المشتريات") }
                        }
                        if (canManageAccounting) {
                            OutlinedButton(onClick = onAccounting, modifier = Modifier.weight(1f)) { Text("المصروفات") }
                        }
                    }
                }
                if (canManageCategories || canViewReports) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canManageCategories) {
                            OutlinedButton(onClick = onCategories, modifier = Modifier.weight(1f)) { Text("التصنيفات") }
                        }
                        if (canViewReports) {
                            OutlinedButton(onClick = onReports, modifier = Modifier.weight(1f)) { Text("التقارير") }
                        }
                    }
                }
                if (canManageEmployees || canManageSettings) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canManageEmployees) {
                            OutlinedButton(onClick = onEmployees, modifier = Modifier.weight(1f)) { Text("الموظفون") }
                        }
                        if (canManageSettings) {
                            OutlinedButton(onClick = onSettings, modifier = Modifier.weight(1f)) { Text("الإعدادات") }
                        }
                    }
                }
            }
        }

        Text(
            "BMH · جودة وضمان · الرفيق في كل بيت",
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium
        )
    }
}

@Composable
private fun MoreManagementScreen(
    onCustomers: () -> Unit,
    onPurchases: () -> Unit,
    onAccounting: () -> Unit,
    onCategories: () -> Unit,
    onReports: () -> Unit,
    onSettings: () -> Unit,
    onEmployees: () -> Unit,
    canManagePurchases: Boolean,
    canManageAccounting: Boolean,
    canManageCategories: Boolean,
    canViewReports: Boolean,
    canManageEmployees: Boolean,
    canManageSettings: Boolean
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("مركز الإدارة", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "الأقسام الإضافية المتاحة وفق صلاحيات حسابك",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCustomers, modifier = Modifier.fillMaxWidth()) {
                    Text("إدارة العملاء")
                }
                if (canManagePurchases) {
                    OutlinedButton(onClick = onPurchases, modifier = Modifier.fillMaxWidth()) {
                        Text("المشتريات والموردون")
                    }
                }
                if (canManageAccounting) {
                    OutlinedButton(onClick = onAccounting, modifier = Modifier.fillMaxWidth()) {
                        Text("المحاسبة والمصروفات")
                    }
                }
                if (canManageCategories) {
                    OutlinedButton(onClick = onCategories, modifier = Modifier.fillMaxWidth()) {
                        Text("تصنيفات المنتجات")
                    }
                }
                if (canViewReports) {
                    OutlinedButton(onClick = onReports, modifier = Modifier.fillMaxWidth()) {
                        Text("التقارير والتحليلات")
                    }
                }
                if (canManageEmployees) {
                    OutlinedButton(onClick = onEmployees, modifier = Modifier.fillMaxWidth()) {
                        Text("الموظفون والصلاحيات")
                    }
                }
                if (canManageSettings) {
                    OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) {
                        Text("إعدادات المتجر")
                    }
                }
            }
        }
    }
}

private fun dashboardMoney(value: Double): String = "%.0f".format(value)

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ProductsScreen(role: String) {
    val products = remember { mutableStateListOf<HomeProduct>() }
    val categories = remember { mutableStateListOf<HomeCategory>() }
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var sku by remember { mutableStateOf("") }
    var salePrice by remember { mutableStateOf("") }
    var costPrice by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<HomeCategory?>(null) }
    var categoryMenuExpanded by remember { mutableStateOf(false) }
    val canManage = role in listOf("owner", "manager", "warehouse_keeper")

    suspend fun reload() {
        loading = true
        try {
            val rows = loadHomeProducts()
            val categoryRows = SupabaseProvider.client.from("categories").select().decodeList<HomeCategory>()
            categories.clear()
            categories.addAll(categoryRows.filter { it.is_active }.sortedBy { it.name })
            products.clear()
            products.addAll(rows.sortedBy { it.name.lowercase() })
            message = null
        } catch (e: Exception) {
            message = e.message ?: "تعذر تحميل المنتجات."
        } finally { loading = false }
    }
    LaunchedEffect(Unit) { reload() }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
            label = { Text("بحث باسم المنتج أو الرمز") }, singleLine = true)
        if (canManage) {
            Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("إضافة منتج", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(),
                        label = { Text("اسم المنتج") }, singleLine = true)
                    OutlinedTextField(sku, { sku = it }, Modifier.fillMaxWidth(),
                        label = { Text("رمز المنتج SKU") }, singleLine = true)
                    androidx.compose.foundation.layout.Box {
                        OutlinedButton(onClick = { categoryMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(selectedCategory?.name ?: "اختر تصنيف المنتج (اختياري)")
                        }
                        DropdownMenu(expanded = categoryMenuExpanded, onDismissRequest = { categoryMenuExpanded = false }) {
                            DropdownMenuItem(text = { Text("بدون تصنيف") }, onClick = {
                                selectedCategory = null
                                categoryMenuExpanded = false
                            })
                            categories.forEach { category ->
                                DropdownMenuItem(text = { Text(category.name) }, onClick = {
                                    selectedCategory = category
                                    categoryMenuExpanded = false
                                })
                            }
                        }
                    }
                    OutlinedTextField(salePrice, { salePrice = it }, Modifier.fillMaxWidth(),
                        label = { Text("سعر البيع بالريال") }, singleLine = true)
                    OutlinedTextField(costPrice, { costPrice = it }, Modifier.fillMaxWidth(),
                        label = { Text("سعر التكلفة بالريال") }, singleLine = true)
                    Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                        scope.launch {
                            busy = true
                            try {
                                require(name.isNotBlank()) { "اكتب اسم المنتج." }
                                val sale = salePrice.toDoubleOrNull() ?: 0.0
                                val cost = costPrice.toDoubleOrNull() ?: 0.0
                                require(sale >= 0.0 && cost >= 0.0) { "الأسعار لا يمكن أن تكون سالبة." }
                                SupabaseProvider.client.from("products").insert(buildJsonObject {
                                    put("name", name.trim())
                                    if (sku.isNotBlank()) put("sku", sku.trim())
                                    selectedCategory?.let { put("category_id", it.id) }
                                    put("unit_name", "قطعة")
                                    put("sale_price", sale)
                                    put("cost_price", cost)
                                    put("min_stock", 0)
                                    put("track_stock", true)
                                    put("is_active", true)
                                })
                                name = ""; sku = ""; salePrice = ""; costPrice = ""
                                selectedCategory = null
                                message = "تم حفظ المنتج."
                                reload()
                            } catch (e: Exception) {
                                message = e.message ?: "تعذر حفظ المنتج."
                            } finally { busy = false }
                        }
                    }) { Text(if (busy) "جارٍ الحفظ..." else "حفظ المنتج") }
                }
            }
        }
        if (loading) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(12.dp))
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(products.filter {
                    it.name.contains(search, true) ||
                        (it.sku ?: "").contains(search, true) ||
                        (it.barcode ?: "").contains(search, true)
                }, key = { it.id }) { product ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(product.name, fontWeight = FontWeight.Bold)
                            val categoryName = categories.firstOrNull { it.id == product.category_id }?.name
                            Text("SKU: " + (product.sku ?: "—") + " · " + product.unit_name)
                            categoryName?.let { Text("التصنيف: " + it) }
                            Text("التكلفة: " + money(product.cost_price) + " · البيع: " + money(product.sale_price))
                            Text(if (product.is_active) "نشط" else "متوقف")
                        }
                    }
                }
            }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun CustomersScreen() {
    val customers = remember { mutableStateListOf<HomeCustomer>() }
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }

    suspend fun reload() {
        loading = true
        try {
            val rows = SupabaseProvider.client.from("customers").select().decodeList<HomeCustomer>()
            customers.clear()
            customers.addAll(rows.sortedBy { it.full_name.lowercase() })
            message = null
        } catch (e: Exception) {
            message = e.message ?: "تعذر تحميل العملاء."
        } finally { loading = false }
    }
    LaunchedEffect(Unit) { reload() }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
            label = { Text("بحث عن عميل") }, singleLine = true)
        Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("إضافة عميل", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(),
                    label = { Text("اسم العميل") }, singleLine = true)
                OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(),
                    label = { Text("رقم الهاتف") }, singleLine = true)
                Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                    scope.launch {
                        busy = true
                        try {
                            require(name.isNotBlank()) { "اكتب اسم العميل." }
                            SupabaseProvider.client.from("customers").insert(buildJsonObject {
                                put("full_name", name.trim())
                                put("phone", phone.trim())
                                put("opening_balance", 0)
                                put("is_active", true)
                            })
                            name = ""; phone = ""
                            message = "تم حفظ العميل."
                            reload()
                        } catch (e: Exception) {
                            message = e.message ?: "تعذر حفظ العميل."
                        } finally { busy = false }
                    }
                }) { Text(if (busy) "جارٍ الحفظ..." else "حفظ العميل") }
            }
        }
        if (loading) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(12.dp))
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(customers.filter {
                it.full_name.contains(search, true) || (it.phone ?: "").contains(search, true)
            }, key = { it.id }) { customer ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(customer.full_name, fontWeight = FontWeight.Bold)
                        Text(customer.phone ?: "لا يوجد رقم هاتف")
                        Text("الرصيد الافتتاحي: " + money(customer.opening_balance))
                    }
                }
            }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun StockScreen(role: String) {
    val stock = remember { mutableStateListOf<HomeStock>() }
    val products = remember { mutableStateListOf<HomeProduct>() }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            stock.addAll(SupabaseProvider.client.from("warehouse_stock").select().decodeList<HomeStock>())
            products.addAll(loadHomeProducts())
        } catch (e: Exception) {
            message = e.message ?: "تعذر تحميل المخزون."
        } finally { loading = false }
    }
    if (loading) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) { CircularProgressIndicator() }
    } else {
        val names = products.associate { it.id to it.name }
        LazyColumn(Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("أرصدة المخزون", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold)
                Text("الكميات المعروضة من قاعدة البيانات المركزية.")
                Spacer(Modifier.height(8.dp))
            }
            if (role in listOf("owner", "manager", "warehouse_keeper")) {
                item { InventoryAdjustmentForm() }
            }
            items(stock, key = { it.warehouse_id + "-" + it.product_id }) { row ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(names[row.product_id] ?: row.product_id, fontWeight = FontWeight.Bold)
                            Text("المحجوز: " + row.reserved_quantity.toString())
                        }
                        Text("المتاح: " + (row.quantity - row.reserved_quantity).toString(),
                            style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            if (stock.isEmpty()) item { Text("لا توجد أرصدة مخزون مسجلة بعد.") }
        }
    }
    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun SalesScreen() {
    val sales = remember { mutableStateListOf<HomeSale>() }
    var loading by remember { mutableStateOf(true) }
    var creatingSale by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    if (creatingSale) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            OutlinedButton(onClick = { creatingSale = false }) { Text("العودة إلى سجل المبيعات") }
            NewSaleForm(onCompleted = { creatingSale = false })
        }
        return
    }
    LaunchedEffect(Unit) {
        try {
            sales.addAll(SupabaseProvider.client.from("sales").select().decodeList<HomeSale>())
        } catch (e: Exception) {
            message = e.message ?: "تعذر تحميل سجل المبيعات."
        } finally { loading = false }
    }
    if (loading) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) { CircularProgressIndicator() }
    } else {
        LazyColumn(Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("سجل المبيعات", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold)
                Text("الفواتير المسجلة من النظام المركزي.")
                Button(onClick = { creatingSale = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("إنشاء فاتورة بيع")
                }
                Spacer(Modifier.height(8.dp))
            }
            items(sales, key = { it.id }) { sale ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("فاتورة " + (sale.invoice_number ?: sale.id.take(8)),
                            fontWeight = FontWeight.Bold)
                        Text("الإجمالي: " + money(sale.total_amount))
                        Text("المدفوع: " + money(sale.paid_amount))
                        Text("الحالة: " + saleStatusAr(sale.status) + " · " + sale.currency)
                        Text(sale.created_at.take(10), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (sales.isEmpty()) item { Text("لا توجد فواتير حتى الآن.") }
        }
    }
    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

private fun money(value: Double): String =
    String.format(java.util.Locale.US, "%,.0f ر.ي", value)

private fun saleStatusAr(status: String): String = when (status) {
    "confirmed" -> "مؤكدة"
    "pending_sync" -> "بانتظار المزامنة"
    "draft" -> "مسودة"
    "cancelled" -> "ملغاة"
    else -> "غير معروفة"
}


@Composable
private fun CategoriesScreen() {
    val categories = remember { mutableStateListOf<HomeCategory>() }
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        val rows = SupabaseProvider.client.from("categories")
            .select().decodeList<HomeCategory>()
        categories.clear()
        categories.addAll(rows.sortedBy { it.name.lowercase() })
    }

    LaunchedEffect(Unit) {
        try { reload() }
        catch (e: Exception) { message = e.message ?: "تعذر تحميل التصنيفات." }
        finally { loading = false }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("تصنيفات المنتجات", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = name, onValueChange = { name = it },
            modifier = Modifier.fillMaxWidth(), label = { Text("اسم التصنيف") },
            singleLine = true
        )
        OutlinedTextField(
            value = description, onValueChange = { description = it },
            modifier = Modifier.fillMaxWidth(), label = { Text("الوصف (اختياري)") },
            singleLine = true
        )
        Button(
            enabled = !busy && name.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                scope.launch {
                    busy = true
                    try {
                        SupabaseProvider.client.from("categories").insert(buildJsonObject {
                            put("name", name.trim())
                            put("description", description.trim().ifBlank { null })
                            put("is_active", true)
                        })
                        name = ""
                        description = ""
                        message = "تم حفظ التصنيف."
                        reload()
                    } catch (e: Exception) {
                        message = e.message ?: "تعذر حفظ التصنيف."
                    } finally { busy = false }
                }
            }
        ) { Text(if (busy) "جارٍ الحفظ..." else "إضافة تصنيف") }

        if (loading) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(12.dp))
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories, key = { it.id }) { category ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(category.name, fontWeight = FontWeight.Bold)
                            Text(category.description ?: "بدون وصف")
                            Text(if (category.is_active) "نشط" else "متوقف")
                        }
                    }
                }
                if (categories.isEmpty()) item { Text("لا توجد تصنيفات بعد.") }
            }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}


@Serializable
private data class ReportSale(
    val total_amount: Double,
    val paid_amount: Double,
    val created_at: String,
    val status: String
)

@Serializable
private data class ReportPurchase(
    val total_amount: Double,
    val paid_amount: Double,
    val created_at: String,
    val status: String
)

@Serializable
private data class ReportExpense(
    val amount: Double,
    val expense_date: String
)

@Composable
private fun ReportsScreen() {
    var sales by remember { mutableStateOf<List<ReportSale>>(emptyList()) }
    var purchases by remember { mutableStateOf<List<ReportPurchase>>(emptyList()) }
    var expenses by remember { mutableStateOf<List<ReportExpense>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val month = java.time.LocalDate.now().toString().take(7)

    LaunchedEffect(Unit) {
        try {
            sales = SupabaseProvider.client.from("sales").select()
                .decodeList<ReportSale>()
                .filter { it.created_at.startsWith(month) && it.status == "confirmed" }
            purchases = SupabaseProvider.client.from("purchases").select()
                .decodeList<ReportPurchase>()
                .filter { it.created_at.startsWith(month) && it.status == "received" }
            expenses = SupabaseProvider.client.from("expenses").select()
                .decodeList<ReportExpense>().filter { it.expense_date.startsWith(month) }
        } catch (e: Exception) {
            error = e.message ?: "تعذر تحميل التقرير."
        } finally {
            loading = false
        }
    }

    if (loading) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) { CircularProgressIndicator() }
        return
    }

    val salesTotal = sales.sumOf { it.total_amount }
    val salesPaid = sales.sumOf { it.paid_amount }
    val purchaseTotal = purchases.sumOf { it.total_amount }
    val expensesTotal = expenses.sumOf { it.amount }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("التقرير التشغيلي الشهري", style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold)
        Text("الفترة: $month · الريال اليمني")
        MetricCard("عدد الفواتير", sales.size.toString(), Modifier.fillMaxWidth())
        MetricCard("إجمالي المبيعات", money(salesTotal), Modifier.fillMaxWidth())
        MetricCard("المبالغ المحصلة", money(salesPaid), Modifier.fillMaxWidth())
        MetricCard("المتبقي من المبيعات", money((salesTotal - salesPaid).coerceAtLeast(0.0)), Modifier.fillMaxWidth())
        MetricCard("إجمالي المشتريات", money(purchaseTotal), Modifier.fillMaxWidth())
        MetricCard("إجمالي المصروفات", money(expensesTotal), Modifier.fillMaxWidth())
        Text(
            "هذه أرقام تشغيلية من السجلات الحالية وليست قائمة دخل أو صافي ربح معتمداً. " +
                "لم تكتمل بعد تكلفة البضاعة المباعة وربط جميع المشتريات والمبيعات بدفتر الأستاذ.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}


@Serializable
private data class HomeStoreSettings(
    val id: Int,
    val store_name: String,
    val base_currency: String,
    val timezone: String,
    val locale: String
)

@Composable
private fun StoreSettingsScreen() {
    var settings by remember { mutableStateOf<HomeStoreSettings?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            settings = SupabaseProvider.client.from("store_settings")
                .select().decodeList<HomeStoreSettings>().firstOrNull()
            if (settings == null) error = "لم يتم إعداد سجل المتجر بعد."
        } catch (e: Exception) {
            error = e.message ?: "تعذر تحميل إعدادات المتجر."
        } finally { loading = false }
    }

    if (loading) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) { CircularProgressIndicator() }
        return
    }

    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("إعدادات المتجر", style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold)
        settings?.let { config ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("اسم المتجر", style = MaterialTheme.typography.labelMedium)
                    Text(config.store_name, style = MaterialTheme.typography.titleLarge)
                    Text("العملة الأساسية: " + config.base_currency)
                    Text("المنطقة الزمنية: " + config.timezone)
                    Text("لغة النظام: " + config.locale)
                }
            }
            Text(
                "تُقرأ هذه الإعدادات من قاعدة المتجر السحابية. تعديل الإعدادات سيُضاف ضمن صلاحيات الإدارة في المرحلة التالية.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
