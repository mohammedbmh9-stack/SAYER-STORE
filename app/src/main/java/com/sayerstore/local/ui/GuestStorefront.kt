package com.sayerstore.local.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sayerstore.local.data.LocalApi
import com.sayerstore.local.data.StoreCache
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun GuestStorefront(
    api: LocalApi,
    ownerRequired: Boolean,
    onOwnerActivation: () -> Unit,
    onStaffLogin: () -> Unit
) {
    val context = LocalContext.current
    val cache = remember(context) { StoreCache(context) }
    var storeName by remember { mutableStateOf("SAYER STORE") }
    var products by remember { mutableStateOf(JSONArray()) }
    var categories by remember { mutableStateOf(JSONArray()) }
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var offlineNotice by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(refresh, query, selectedCategory) {
        if (query.isNotBlank()) delay(300)
        loading = true
        error = ""
        offlineNotice = ""
        try {
            val store = api.request("GET", "/api/v1/storefront")
            check(store.ok) { store.body.optString("message", "تعذر تحميل بيانات المتجر.") }
            storeName = store.body.optString("storeName", "SAYER STORE")
            cache.save("guest.store", store.body.toString())
            val suffix = buildList {
                if (query.isNotBlank()) add("q=" + java.net.URLEncoder.encode(query.trim(), "UTF-8"))
                if (selectedCategory.isNotBlank()) add("categoryId=" + java.net.URLEncoder.encode(selectedCategory, "UTF-8"))
            }.joinToString("&").let { if (it.isBlank()) "" else "?$it" }
            val catalog = api.request("GET", "/api/v1/storefront/products$suffix")
            check(catalog.ok) { catalog.body.optString("message", "تعذر تحميل المنتجات.") }
            products = catalog.body.optJSONArray("items") ?: JSONArray()
            cache.save("guest.products.${query.trim()}.${selectedCategory}", products.toString())
            val categoryReply = api.request("GET", "/api/v1/storefront/categories")
            check(categoryReply.ok) { categoryReply.body.optString("message", "تعذر تحميل الأقسام.") }
            categories = categoryReply.body.optJSONArray("items") ?: JSONArray()
            cache.save("guest.categories", categories.toString())
        } catch (e: Exception) {
            val cachedStore = runCatching { cache.read("guest.store") }.getOrNull()
            val cachedProducts = runCatching { cache.read("guest.products.${query.trim()}.${selectedCategory}") }.getOrNull()
            val cachedCategories = runCatching { cache.read("guest.categories") }.getOrNull()
            if (cachedStore != null && cachedProducts != null) {
                runCatching { JSONObject(cachedStore.payloadJson) }.onSuccess {
                    storeName = it.optString("storeName", "SAYER STORE")
                }
                runCatching { JSONArray(cachedProducts.payloadJson) }.onSuccess { products = it }
                if (cachedCategories != null) {
                    runCatching { JSONArray(cachedCategories.payloadJson) }.onSuccess { categories = it }
                }
                offlineNotice = "أنت تتصفح آخر نسخة محفوظة؛ قد لا تعكس الأسعار أو التوفر الحالي."
            } else {
                error = e.message ?: "تعذر الاتصال بالمتجر."
            }
        } finally {
            loading = false
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 5.dp) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text(storeName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    Text("تسوّق المنتجات واكتشف الأقسام", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onStaffLogin, modifier = Modifier.weight(1f)) { Text("دخول الموظفين") }
                    if (ownerRequired) {
                        Button(onClick = onOwnerActivation, modifier = Modifier.weight(1f)) { Text("تفعيل المالك") }
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ElevatedCard(shape = RoundedCornerShape(26.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("أهلاً بك في $storeName", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                        Text("تصفح المتجر كضيف. تسجيل الدخول غير مطلوب لاستكشاف المنتجات.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("ابحث عن منتج") }
                        )
                    }
                }
            }
            if (categories.length() > 0) {
                item {
                    Text("الأقسام", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(selected = selectedCategory.isBlank(), onClick = { selectedCategory = "" }, label = { Text("الكل") })
                        }
                        items(categories.length()) { index ->
                            val category = categories.optJSONObject(index) ?: JSONObject()
                            FilterChip(
                                selected = selectedCategory == category.optString("id"),
                                onClick = { selectedCategory = category.optString("id") },
                                label = { Text(category.optString("name")) }
                            )
                        }
                    }
                }
            }
            if (offlineNotice.isNotBlank()) item {\n                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(14.dp)) {\n                    Text(offlineNotice, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSecondaryContainer)\n                }\n            }\n            item { Text("المنتجات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
            when {
                loading -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = androidx.compose.ui.Alignment.Center) { CircularProgressIndicator() } }
                error.isNotBlank() -> item {
                    ElevatedCard(shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(error, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { refresh++ }) { Text("إعادة المحاولة") }
                        }
                    }
                }
                products.length() == 0 -> item {
                    ElevatedCard(shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(18.dp)) {
                            Text("لا توجد منتجات منشورة حالياً", fontWeight = FontWeight.Bold)
                            Text("ستظهر هنا المنتجات التي يضيفها المالك ويجعلها نشطة.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                else -> items(products.length()) { index ->
                    val product = products.optJSONObject(index) ?: JSONObject()
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 5.dp)
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (product.optBoolean("featured")) {
                                Text("منتج مميز", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelMedium)
                            }
                            Text(product.optString("name"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("رمز الصنف: " + product.optString("sku"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            product.optString("description").takeIf { it.isNotBlank() }?.let { Text(it, maxLines = 3) }
                            val discount = product.optString("discountPrice")
                            Text(
                                (if (discount.isNotBlank() && discount != "null") discount else product.optString("salePrice")) + " ر.ي",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}
