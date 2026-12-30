package com.sayerstore.app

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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import kotlinx.serialization.json.JsonNull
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
    val email: String? = null,
    val address: String? = null,
    val notes: String? = null,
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

private enum class HomeTab(val title: String, val icon: String) {
    DASHBOARD("الرئيسية", "⌂"),
    PRODUCTS("المنتجات", "▦"),
    STOCK("المخزون", "▤"),
    SALES("المبيعات", "د."),
    CUSTOMERS("العملاء", "♙"),
    PURCHASES("المشتريات", "⇧"),
    ACCOUNTING("المصروفات", "ر.ي")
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
    val canManageCustomers = current.role_code in listOf("owner", "manager", "salesperson")
    val canViewSales = current.role_code in listOf("owner", "manager", "accountant", "salesperson")
    val canCreateSales = current.role_code in listOf("owner", "manager", "salesperson")
    val canManagePurchases = current.role_code in listOf("owner", "manager", "accountant", "warehouse_keeper")
    val canManageAccounting = current.role_code in listOf("owner", "manager", "accountant")
    val canManageCategories = current.role_code in listOf("owner", "manager", "warehouse_keeper")
    val canViewReports = current.role_code in listOf("owner", "manager", "accountant")
    Scaffold(
        bottomBar = {
            NavigationBar {
                HomeTab.values().filter {
                    (it != HomeTab.SALES || canViewSales) &&
                        (it != HomeTab.CUSTOMERS || canManageCustomers) &&
                        (it != HomeTab.PURCHASES || canManagePurchases) &&
                        (it != HomeTab.ACCOUNTING || canManageAccounting)
                }.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Text(tab.icon, style = MaterialTheme.typography.titleMedium) },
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
                    canManageSettings = isAdmin,
                    canManageCustomers = canManageCustomers,
                    canViewSales = canViewSales,
                    canCreateSales = canCreateSales
                )
                HomeTab.PRODUCTS -> ProductsScreen(role = current.role_code)
                HomeTab.STOCK -> StockScreen(role = current.role_code)
                HomeTab.SALES -> SalesScreen(canCreate = canCreateSales)
                HomeTab.CUSTOMERS -> CustomersScreen()
                HomeTab.PURCHASES -> PurchaseManagementScreen()
                HomeTab.ACCOUNTING -> ExpensesScreen()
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
    canManageSettings: Boolean,
    canManageCustomers: Boolean,
    canViewSales: Boolean,
    canCreateSales: Boolean
) {
    var productCount by remember { mutableStateOf("—") }
    var customerCount by remember { mutableStateOf("—") }
    var saleCount by remember { mutableStateOf("—") }
    LaunchedEffect(Unit) {
        runCatching {
            productCount = SupabaseProvider.client.from("products").select(columns = Columns.list("id"))
                .decodeList<kotlinx.serialization.json.JsonObject>().size.toString()
        }
        runCatching {
            customerCount = SupabaseProvider.client.from("customers")
                .select(columns = Columns.list("id"))
                .decodeList<kotlinx.serialization.json.JsonObject>().size.toString()
        }
        runCatching {
            saleCount = SupabaseProvider.client.from("sales")
                .select(columns = Columns.list("id"))
                .decodeList<kotlinx.serialization.json.JsonObject>().size.toString()
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("مرحباً بك في متجرك", style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold)
        Text("ملخص SAYER STORE")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("المنتجات", productCount, Modifier.weight(1f))
            MetricCard("العملاء", customerCount, Modifier.weight(1f))
            MetricCard("الفواتير", saleCount, Modifier.weight(1f))
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الوصول السريع", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold)
                Button(onClick = onProducts, modifier = Modifier.fillMaxWidth()) {
                    Text("إدارة المنتجات")
                }
                Button(onClick = onStock, modifier = Modifier.fillMaxWidth()) {
                    Text("عرض المخزون")
                }
                if (canViewSales) {
                    Button(onClick = onSales, modifier = Modifier.fillMaxWidth()) {
                        Text(if (canCreateSales) "سجل المبيعات وإنشاء فاتورة" else "عرض سجل المبيعات")
                    }
                }
                if (canManageCustomers) {
                    Button(onClick = onCustomers, modifier = Modifier.fillMaxWidth()) {
                        Text("إدارة العملاء")
                    }
                }
                if (canManagePurchases) {
                    Button(onClick = onPurchases, modifier = Modifier.fillMaxWidth()) {
                        Text("المشتريات والموردون")
                    }
                }
                if (canManageAccounting) {
                    Button(onClick = onAccounting, modifier = Modifier.fillMaxWidth()) {
                        Text("المصروفات والحسابات")
                    }
                }
                if (canManageCategories) {
                    OutlinedButton(onClick = onCategories, modifier = Modifier.fillMaxWidth()) {
                        Text("إدارة تصنيفات المنتجات")
                    }
                }
                if (canViewReports) {
                    OutlinedButton(onClick = onReports, modifier = Modifier.fillMaxWidth()) {
                        Text("التقارير التشغيلية")
                    }
                }
                if (canManageSettings) {
                    OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) {
                        Text("إعدادات المتجر")
                    }
                }
                if (canManageEmployees) {
                    OutlinedButton(onClick = onEmployees, modifier = Modifier.fillMaxWidth()) {
                        Text("إدارة الموظفين والصلاحيات")
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("إعدادات المتجر", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold)
                Text("النطاق: متجر واحد")
                Text("العملة: الريال اليمني (YER)")
                Text("المستخدم: " + (profile.full_name ?: profile.role_code))
                Text("الاتصال: Supabase Cloud")
                Text("عمليات البيع وحركات المخزون تحتاج المعاملات الخادمية الذرية.")
            }
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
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
    var minStock by remember { mutableStateOf("0") }
    var editingProductId by remember { mutableStateOf<String?>(null) }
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
                    Text(if (editingProductId == null) "إضافة منتج" else "تعديل المنتج",
                        style = MaterialTheme.typography.titleMedium)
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
                    OutlinedTextField(minStock, { minStock = it }, Modifier.fillMaxWidth(),
                        label = { Text("حد التنبيه للمخزون") }, singleLine = true)
                    Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                        scope.launch {
                            busy = true
                            message = null
                            try {
                                require(name.isNotBlank()) { "اكتب اسم المنتج." }
                                val submittedName = name.trim()
                                val submittedSku = sku.trim().takeIf { it.isNotBlank() }
                                val submittedCategoryId = selectedCategory?.id
                                val sale = salePrice.toDoubleOrNull() ?: 0.0
                                val cost = costPrice.toDoubleOrNull() ?: 0.0
                                val minimum = minStock.toDoubleOrNull() ?: 0.0
                                require(sale >= 0.0 && cost >= 0.0 && minimum >= 0.0) {
                                    "الأسعار وحد التنبيه لا يمكن أن تكون سالبة."
                                }
                                val targetId = editingProductId
                                if (targetId == null) {
                                    SupabaseProvider.client.from("products").insert(buildJsonObject {
                                        put("name", submittedName)
                                        if (submittedSku == null) put("sku", JsonNull) else put("sku", submittedSku)
                                        if (submittedCategoryId == null) put("category_id", JsonNull)
                                        else put("category_id", submittedCategoryId)
                                        put("unit_name", "قطعة")
                                        put("sale_price", sale)
                                        put("cost_price", cost)
                                        put("min_stock", minimum)
                                        put("track_stock", true)
                                        put("is_active", true)
                                    })
                                } else {
                                    SupabaseProvider.client.from("products").update({
                                        set("name", submittedName)
                                        set("sku", submittedSku)
                                        set("category_id", submittedCategoryId)
                                        set("sale_price", sale)
                                        set("cost_price", cost)
                                        set("min_stock", minimum)
                                        set("updated_at", java.time.Instant.now().toString())
                                    }) {
                                        filter {
                                            eq("id", targetId)
                                        }
                                    }
                                }
                                name = ""; sku = ""; salePrice = ""; costPrice = ""; minStock = "0"
                                editingProductId = null
                                selectedCategory = null
                                reload()
                                if (targetId != null) {
                                    val saved = products.firstOrNull { it.id == targetId }
                                        ?: throw IllegalStateException("تعذر العثور على المنتج بعد التحديث.")
                                    if (saved.name != submittedName || saved.sku != submittedSku ||
                                        saved.category_id != submittedCategoryId ||
                                        saved.sale_price != sale || saved.cost_price != cost ||
                                        saved.min_stock != minimum) {
                                        throw IllegalStateException("لم تتطابق بيانات المنتج المحفوظة مع التعديلات.")
                                    }
                                }
                                message = if (targetId == null) "تم حفظ المنتج والتحقق منه."
                                    else "تم تحديث المنتج والتحقق من حفظه."
                            } catch (e: Exception) {
                                message = e.message ?: "تعذر حفظ المنتج."
                            } finally { busy = false }
                        }
                    }) {
                        Text(if (busy) "جارٍ الحفظ..." else if (editingProductId == null) "حفظ المنتج" else "حفظ التعديلات")
                    }
                    if (editingProductId != null) {
                        OutlinedButton(
                            onClick = {
                                editingProductId = null
                                name = ""; sku = ""; salePrice = ""; costPrice = ""; minStock = "0"
                                selectedCategory = null
                                message = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy
                        ) { Text("إلغاء التعديل") }
                    }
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
                            if (role != "salesperson") {
                                Text("التكلفة: " + money(product.cost_price))
                            }
                            Text("البيع: " + money(product.sale_price))
                            Text(if (product.is_active) "نشط" else "متوقف")
                            if (canManage) {
                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !busy,
                                    onClick = {
                                        editingProductId = product.id
                                        name = product.name
                                        sku = product.sku.orEmpty()
                                        salePrice = product.sale_price.toString()
                                        costPrice = product.cost_price.toString()
                                        minStock = product.min_stock.toString()
                                        selectedCategory = categories.firstOrNull { it.id == product.category_id }
                                        message = null
                                    }
                                ) { Text("تعديل بيانات المنتج") }
                            }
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
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var editingCustomerId by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        loading = true
        try {
            val rows = SupabaseProvider.client.from("customers")
                .select(columns = Columns.list("id", "customer_number", "full_name", "phone", "email", "address", "notes", "is_active"))
                .decodeList<HomeCustomer>()
            customers.clear()
            customers.addAll(rows.sortedBy { it.full_name.lowercase() })
        } finally { loading = false }
    }

    LaunchedEffect(Unit) {
        try { reload() }
        catch (e: Exception) { message = e.message ?: "تعذر تحميل العملاء." }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
            label = { Text("بحث عن عميل") }, singleLine = true)
        Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (editingCustomerId == null) "إضافة عميل" else "تعديل بيانات العميل",
                    style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(name, { name = it; message = null }, Modifier.fillMaxWidth(),
                    label = { Text("اسم العميل") }, singleLine = true, enabled = !busy)
                OutlinedTextField(phone, { phone = it; message = null }, Modifier.fillMaxWidth(),
                    label = { Text("رقم الهاتف") }, singleLine = true, enabled = !busy)
                OutlinedTextField(email, { email = it; message = null }, Modifier.fillMaxWidth(),
                    label = { Text("البريد الإلكتروني (اختياري)") }, singleLine = true, enabled = !busy)
                OutlinedTextField(address, { address = it; message = null }, Modifier.fillMaxWidth(),
                    label = { Text("العنوان (اختياري)") }, singleLine = true, enabled = !busy)
                OutlinedTextField(notes, { notes = it; message = null }, Modifier.fillMaxWidth(),
                    label = { Text("ملاحظات (اختياري)") }, singleLine = true, enabled = !busy)
                Button(enabled = !busy && name.trim().length >= 2,
                    modifier = Modifier.fillMaxWidth(), onClick = {
                    scope.launch {
                        busy = true
                        message = null
                        val submittedName = name.trim()
                        val submittedPhone = phone.trim().takeIf { it.isNotBlank() }
                        val submittedEmail = email.trim().takeIf { it.isNotBlank() }
                        val submittedAddress = address.trim().takeIf { it.isNotBlank() }
                        val submittedNotes = notes.trim().takeIf { it.isNotBlank() }
                        val targetId = editingCustomerId
                        try {
                            if (submittedEmail != null) {
                                require(android.util.Patterns.EMAIL_ADDRESS.matcher(submittedEmail).matches()) {
                                    "تحقق من صيغة البريد الإلكتروني."
                                }
                            }
                            if (targetId == null) {
                                SupabaseProvider.client.from("customers").insert(buildJsonObject {
                                    put("full_name", submittedName)
                                    if (submittedPhone == null) put("phone", JsonNull) else put("phone", submittedPhone)
                                    if (submittedEmail == null) put("email", JsonNull) else put("email", submittedEmail)
                                    if (submittedAddress == null) put("address", JsonNull) else put("address", submittedAddress)
                                    if (submittedNotes == null) put("notes", JsonNull) else put("notes", submittedNotes)
                                    put("opening_balance", 0)
                                    put("is_active", true)
                                })
                                name = ""; phone = ""; email = ""; address = ""; notes = ""
                                editingCustomerId = null
                                message = "تم تسجيل العميل بنجاح."
                                runCatching { reload() }.onFailure {
                                    message = "تم حفظ العميل، لكن تعذر تحديث القائمة الآن. أعد فتح الشاشة لتحديثها."
                                }
                            } else {
                                SupabaseProvider.client.from("customers").update({
                                    set("full_name", submittedName)
                                    set("phone", submittedPhone)
                                    set("email", submittedEmail)
                                    set("address", submittedAddress)
                                    set("notes", submittedNotes)
                                    set("updated_at", java.time.Instant.now().toString())
                                }) {
                                    filter {
                                        eq("id", targetId)
                                    }
                                }
                                reload()
                                val saved = customers.firstOrNull { it.id == targetId }
                                    ?: throw IllegalStateException("تعذر العثور على العميل بعد التعديل.")
                                if (saved.full_name != submittedName || saved.phone != submittedPhone ||
                                    saved.email != submittedEmail || saved.address != submittedAddress ||
                                    saved.notes != submittedNotes) {
                                    throw IllegalStateException("لم تتطابق بيانات العميل المحفوظة مع التعديل.")
                                }
                                name = ""; phone = ""; email = ""; address = ""; notes = ""
                                editingCustomerId = null
                                message = "تم تحديث بيانات العميل والتحقق منها."
                            }
                        } catch (e: Exception) {
                            message = e.message ?: "تعذر حفظ بيانات العميل."
                        } finally { busy = false }
                    }
                }) {
                    Text(if (busy) "جارٍ الحفظ..." else if (editingCustomerId == null) "حفظ العميل" else "حفظ التعديلات")
                }
                if (editingCustomerId != null) {
                    OutlinedButton(
                        onClick = {
                            editingCustomerId = null
                            name = ""; phone = ""; email = ""; address = ""; notes = ""
                            message = null
                        },
                        modifier = Modifier.fillMaxWidth(), enabled = !busy
                    ) { Text("إلغاء التعديل") }
                }
            }
        }
        if (loading) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(12.dp))
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(customers.filter {
                it.full_name.contains(search, true) || (it.phone ?: "").contains(search, true) ||
                    (it.email ?: "").contains(search, true)
            }, key = { it.id }) { customer ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(customer.full_name, fontWeight = FontWeight.Bold)
                        Text(customer.phone ?: "لا يوجد رقم هاتف")
                        customer.email?.let { Text(it) }
                        customer.address?.let { Text("العنوان: $it") }
                        customer.notes?.let { Text("ملاحظات: $it") }
                        Text(if (customer.is_active) "نشط" else "متوقف")
                        OutlinedButton(
                            onClick = {
                                editingCustomerId = customer.id
                                name = customer.full_name
                                phone = customer.phone.orEmpty()
                                email = customer.email.orEmpty()
                                address = customer.address.orEmpty()
                                notes = customer.notes.orEmpty()
                                message = null
                            },
                            modifier = Modifier.fillMaxWidth(), enabled = !busy
                        ) { Text("تعديل بيانات العميل") }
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
private fun SalesScreen(canCreate: Boolean) {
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
                if (canCreate) {
                    Button(onClick = { creatingSale = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("إنشاء فاتورة بيع")
                    }
                } else {
                    Text("صلاحية هذا الحساب تتيح عرض سجل المبيعات فقط.")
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
                        Text("الحالة: " + sale.status + " · " + sale.currency)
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


@Composable
private fun CategoriesScreen() {
    val categories = remember { mutableStateListOf<HomeCategory>() }
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<String?>(null) }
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
            value = name, onValueChange = { name = it; message = null },
            modifier = Modifier.fillMaxWidth(), label = { Text("اسم التصنيف") },
            singleLine = true, enabled = !busy
        )
        OutlinedTextField(
            value = description, onValueChange = { description = it; message = null },
            modifier = Modifier.fillMaxWidth(), label = { Text("الوصف (اختياري)") },
            singleLine = true, enabled = !busy
        )
        Button(
            enabled = !busy && name.trim().length >= 2,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                scope.launch {
                    busy = true
                    message = null
                    val submittedName = name.trim()
                    val submittedDescription = description.trim().takeIf { it.isNotBlank() }
                    val targetId = editingId
                    try {
                        if (targetId == null) {
                            SupabaseProvider.client.from("categories").insert(buildJsonObject {
                                put("name", submittedName)
                                if (submittedDescription == null) put("description", JsonNull)
                                else put("description", submittedDescription)
                                put("is_active", true)
                            })
                        } else {
                            SupabaseProvider.client.from("categories").update({
                                set("name", submittedName)
                                set("description", submittedDescription)
                                set("updated_at", java.time.Instant.now().toString())
                            }) {
                                filter {
                                    eq("id", targetId)
                                }
                            }
                        }
                        reload()
                        if (targetId != null) {
                            val saved = categories.firstOrNull { it.id == targetId }
                                ?: throw IllegalStateException("تعذر العثور على التصنيف بعد التعديل.")
                            if (saved.name != submittedName || saved.description != submittedDescription) {
                                throw IllegalStateException("لم تتطابق بيانات التصنيف المحفوظة مع التعديل.")
                            }
                        }
                        name = ""
                        description = ""
                        editingId = null
                        message = if (targetId == null) "تمت إضافة التصنيف والتحقق منه."
                            else "تم تعديل التصنيف والتحقق من حفظه."
                    } catch (e: Exception) {
                        message = e.message ?: "تعذر حفظ التصنيف."
                    } finally { busy = false }
                }
            }
        ) {
            Text(if (busy) "جارٍ الحفظ..." else if (editingId == null) "إضافة تصنيف" else "حفظ التعديلات")
        }
        if (editingId != null) {
            OutlinedButton(
                onClick = { editingId = null; name = ""; description = ""; message = null },
                modifier = Modifier.fillMaxWidth(), enabled = !busy
            ) { Text("إلغاء التعديل") }
        }

        if (loading) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(12.dp))
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories, key = { it.id }) { category ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(category.name, fontWeight = FontWeight.Bold)
                            Text(category.description ?: "بدون وصف")
                            Text(if (category.is_active) "نشط" else "متوقف")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        editingId = category.id
                                        name = category.name
                                        description = category.description.orEmpty()
                                        message = null
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f)
                                ) { Text("تعديل") }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            message = null
                                            val desired = !category.is_active
                                            try {
                                                SupabaseProvider.client.from("categories").update({
                                                    set("is_active", desired)
                                                    set("updated_at", java.time.Instant.now().toString())
                                                }) {
                                                    filter {
                                                        eq("id", category.id)
                                                    }
                                                }
                                                reload()
                                                val saved = categories.firstOrNull { it.id == category.id }
                                                if (saved?.is_active != desired) {
                                                    throw IllegalStateException("تعذر التحقق من حالة التصنيف بعد الحفظ.")
                                                }
                                                message = if (desired) "تم تفعيل التصنيف."
                                                    else "تم إيقاف التصنيف مع الاحتفاظ بالمنتجات المرتبطة به."
                                            } catch (e: Exception) {
                                                message = e.message ?: "تعذر تغيير حالة التصنيف."
                                            } finally { busy = false }
                                        }
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f)
                                ) { Text(if (category.is_active) "إيقاف" else "تفعيل") }
                            }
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
    val created_at: String
)

@Serializable
private data class ReportPurchase(
    val total_amount: Double,
    val paid_amount: Double,
    val created_at: String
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
                .decodeList<ReportSale>().filter { it.created_at.startsWith(month) }
            purchases = SupabaseProvider.client.from("purchases").select()
                .decodeList<ReportPurchase>().filter { it.created_at.startsWith(month) }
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
    var storeName by remember { mutableStateOf("") }
    var timezone by remember { mutableStateOf("Asia/Aden") }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var savedMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    suspend fun reload() {
        val row = SupabaseProvider.client.from("store_settings")
            .select().decodeList<HomeStoreSettings>().firstOrNull()
            ?: throw IllegalStateException("لم يتم العثور على إعدادات المتجر.")
        settings = row
        storeName = row.store_name
        timezone = row.timezone
    }

    LaunchedEffect(Unit) {
        try {
            reload()
        } catch (e: Exception) {
            error = e.message ?: "تعذر تحميل إعدادات المتجر."
        } finally {
            loading = false
        }
    }

    if (loading) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) { CircularProgressIndicator() }
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("إعدادات المتجر", style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold)
        Text("تُحفظ التعديلات على قاعدة البيانات السحابية وتظهر على الأجهزة المتصلة.",
            style = MaterialTheme.typography.bodyMedium)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("البيانات الأساسية", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = storeName,
                    onValueChange = { storeName = it; error = null; savedMessage = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("اسم المتجر") },
                    singleLine = true,
                    enabled = !saving
                )
                OutlinedTextField(
                    value = timezone,
                    onValueChange = { timezone = it; error = null; savedMessage = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("المنطقة الزمنية") },
                    supportingText = { Text("مثال: Asia/Aden") },
                    singleLine = true,
                    enabled = !saving
                )
                Text("لغة واجهة هذه النسخة: العربية (RTL)",
                    style = MaterialTheme.typography.labelLarge)
                Text("لن يظهر خيار تبديل اللغة حتى تكتمل ترجمة جميع الشاشات؛ لا نعرض اختياراً لا يغيّر الواجهة فعلياً.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("إعدادات مالية ثابتة", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold)
                Text("العملة الأساسية: YER — الريال اليمني")
                Text("العملة مقيدة في قاعدة البيانات ولا يمكن تغييرها من هذه الشاشة.")
                Text("المعرّف: ${settings?.id ?: 1}")
            }
        }

        Button(
            onClick = {
                val normalizedName = storeName.trim()
                val normalizedTimezone = timezone.trim()
                if (normalizedName.length !in 2..120) {
                    error = "اسم المتجر يجب أن يكون بين حرفين و120 حرفاً."
                    return@Button
                }
                val timezoneIsValid = normalizedTimezone.length in 3..64 &&
                    runCatching { java.time.ZoneId.of(normalizedTimezone) }.isSuccess
                if (!timezoneIsValid) {
                    error = "أدخل منطقة زمنية معروفة مثل Asia/Aden."
                    return@Button
                }
                scope.launch {
                    saving = true
                    error = null
                    savedMessage = null
                    try {
                        SupabaseProvider.client.from("store_settings").update({
                            set("store_name", normalizedName)
                            set("timezone", normalizedTimezone)
                            set("updated_at", java.time.Instant.now().toString())
                        }) {
                            filter {
                                eq("id", 1)
                            }
                        }
                        // Re-read through the signed-in user's session. Never show success
                        // until the persisted values match the submitted values.
                        val persisted = SupabaseProvider.client.from("store_settings")
                            .select().decodeList<HomeStoreSettings>().firstOrNull()
                            ?: throw IllegalStateException("تعذر التحقق من حفظ الإعدادات.")
                        if (persisted.store_name != normalizedName ||
                            persisted.timezone != normalizedTimezone) {
                            throw IllegalStateException("لم تتطابق الإعدادات المحفوظة مع القيم المطلوبة.")
                        }
                        settings = persisted
                        storeName = persisted.store_name
                        timezone = persisted.timezone
                        savedMessage = "تم حفظ إعدادات المتجر والتحقق منها بنجاح."
                    } catch (e: Exception) {
                        error = e.message ?: "تعذر حفظ الإعدادات. تحقق من صلاحيات الحساب والاتصال."
                    } finally {
                        saving = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !saving
        ) {
            if (saving) CircularProgressIndicator()
            else Text("حفظ إعدادات المتجر")
        }
        savedMessage?.let {
            Text(it, color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium)
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium)
        }
        Text("هذه الشاشة متاحة للمالك والمدير فقط. وتظل صلاحيات قاعدة البيانات هي الحاجز الأمني النهائي.",
            style = MaterialTheme.typography.bodySmall)
    }
}
