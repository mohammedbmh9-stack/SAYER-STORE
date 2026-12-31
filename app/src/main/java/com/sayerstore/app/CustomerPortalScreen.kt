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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sayerstore.app.ui.components.BmhBrandLockup
import io.github.jan.supabase.postgrest.from
import com.sayerstore.app.data.local.PublicCatalogCacheEntity
import com.sayerstore.app.data.local.StoreDatabase
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

@Serializable
private data class CustomerCatalogItem(
    val id: String,
    val sku: String? = null,
    val name: String,
    val description: String? = null,
    val unit_name: String = "قطعة",
    val sale_price: Double = 0.0,
    val is_active: Boolean = true
)

@Composable
fun CustomerPortalScreen(onLogout: (() -> Unit)?, isGuest: Boolean = false) {
    val products = remember { mutableStateListOf<CustomerCatalogItem>() }
    val context = LocalContext.current
    val catalogCache = remember(context) { StoreDatabase.get(context).publicCatalog() }
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun refresh() {
        loading = true
        try {
            val rows = SupabaseProvider.client.from("public_catalog").select()
                .decodeList<CustomerCatalogItem>()
            val activeRows = rows.filter { it.is_active }.sortedBy { it.name.lowercase() }
            products.clear()
            products.addAll(activeRows)
            error = null
            runCatching {
                catalogCache.clear()
                catalogCache.upsertAll(activeRows.map { item ->
                    PublicCatalogCacheEntity(
                        id = item.id,
                        sku = item.sku,
                        name = item.name,
                        description = item.description,
                        unitName = item.unit_name,
                        salePrice = item.sale_price,
                        isActive = true,
                        updatedAt = System.currentTimeMillis().toString()
                    )
                })
            }
        } catch (e: Exception) {
            val cachedRows = runCatching { catalogCache.observeActive().first() }.getOrDefault(emptyList())
            if (cachedRows.isNotEmpty()) {
                products.clear()
                products.addAll(cachedRows.map { item ->
                    CustomerCatalogItem(
                        id = item.id,
                        sku = item.sku,
                        name = item.name,
                        description = item.description,
                        unit_name = item.unitName,
                        sale_price = item.salePrice,
                        is_active = item.isActive
                    )
                })
                error = "لا يوجد اتصال حالياً؛ تعرض آخر نسخة محفوظة من الكتالوج."
            } else {
                error = e.message ?: "تعذر تحميل كتالوج المتجر."
            }
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                BmhBrandLockup()
                Text("متجر المنتجات", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (onLogout != null) { OutlinedButton(onClick = onLogout) { Text(if (isGuest) "إنهاء التصفح" else "تسجيل الخروج") } }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = search, onValueChange = { search = it },
            modifier = Modifier.fillMaxWidth(), label = { Text("ابحث عن منتج") }, singleLine = true
        )
        Spacer(Modifier.height(10.dp))
        if (loading) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        } else {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (products.isEmpty()) {
                Text("لا توجد منتجات منشورة حالياً.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(products.filter {
                        it.name.contains(search, true) || (it.sku ?: "").contains(search, true)
                    }, key = { it.id }) { product ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text(product.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                product.description?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall)
                                }
                                Text("السعر: " + "%.0f".format(product.sale_price) + " ر.ي · الوحدة: " + product.unit_name)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = { scope.launch { refresh() } },
            enabled = !loading
        ) { Text("تحديث المنتجات") }
        Text(
            if (isGuest) "أنت تتصفح كضيف. أنشئ حساب عميل لتسجيل الدخول ومتابعة مشترياتك." else "لإتمام الطلب، تواصل مع المتجر أو اطلب من موظف المبيعات تسجيل طلبك.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
