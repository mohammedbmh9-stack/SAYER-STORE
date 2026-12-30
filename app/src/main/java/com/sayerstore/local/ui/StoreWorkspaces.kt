package com.sayerstore.local.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sayerstore.local.data.LocalApi
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private suspend fun loadItems(api: LocalApi, path: String): JSONArray {
    val reply = api.request("GET", path, authenticated = true)
    check(reply.ok) { reply.body.optString("message", "تعذر تحميل البيانات.") }
    return reply.body.optJSONArray("items") ?: JSONArray()
}

@Composable
private fun Header(title: String, subtitle: String, refresh: () -> Unit, add: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = refresh) { Text("تحديث") }
        if (add != null) Button(onClick = add, shape = RoundedCornerShape(14.dp)) { Text("إضافة") }
    }
}
@Composable
private fun ItemCard(title: String, detail: String, amount: String = "") {
    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (amount.isNotBlank()) Text(amount, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
    }
}
@Composable
fun ProductsWorkspace(api: LocalApi) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf(JSONArray()) }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf(false) }
    var sku by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var minStock by remember { mutableStateOf("0") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(refresh) {
        loading = true
        try { items = loadItems(api, "/api/v1/products"); error = "" }
        catch (e: Exception) { error = e.message ?: "تعذر تحميل المنتجات." }
        finally { loading = false }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header("المنتجات", "الأصناف والأسعار والباركود", { refresh++ }) { dialog = true }
        when {
            loading -> CircularProgressIndicator()
            error.isNotBlank() -> TextButton(onClick = { refresh++ }) { Text(error) }
            items.length() == 0 -> ItemCard("لا توجد منتجات", "أضف الصنف الأول لبدء إدارة المخزون.")
            else -> LazyColumn(Modifier.heightIn(max = 620.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items.length()) { i ->
                    val p = items.optJSONObject(i) ?: JSONObject()
                    ItemCard(p.optString("name"), "SKU: " + p.optString("sku"), "سعر البيع: " + p.optString("salePrice") + " ر.ي")
                }
            }
        }
    }
    if (dialog) AlertDialog(
        onDismissRequest = { if (!busy) dialog = false },
        title = { Text("إضافة منتج") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                OutlinedTextField(sku, { sku = it }, label = { Text("SKU") }, singleLine = true)
                OutlinedTextField(name, { name = it }, label = { Text("اسم المنتج") }, singleLine = true)
                OutlinedTextField(cost, { cost = it }, label = { Text("سعر التكلفة") }, singleLine = true)
                OutlinedTextField(price, { price = it }, label = { Text("سعر البيع") }, singleLine = true)
                OutlinedTextField(minStock, { minStock = it }, label = { Text("حد التنبيه") }, singleLine = true)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && sku.isNotBlank() && name.isNotBlank() &&
                    (cost.toDoubleOrNull() ?: -1.0) >= 0 &&
                    (price.toDoubleOrNull() ?: -1.0) >= 0 &&
                    (minStock.toDoubleOrNull() ?: -1.0) >= 0,
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            val body = JSONObject().put("sku", sku).put("name", name)
                                .put("costPrice", cost.toDouble()).put("salePrice", price.toDouble())
                                .put("minStock", minStock.toDouble())
                            val reply = api.request("POST", "/api/v1/products", body, true)
                            check(reply.ok) { reply.body.optString("message", "تعذر حفظ المنتج.") }
                            dialog = false; sku = ""; name = ""; cost = ""; price = ""; minStock = "0"; refresh++
                        } catch (e: Exception) { error = e.message ?: "تعذر حفظ المنتج." }
                        finally { busy = false }
                    }
                }
            ) { Text(if (busy) "جارٍ الحفظ" else "حفظ المنتج") }
        },
        dismissButton = { TextButton(onClick = { if (!busy) dialog = false }) { Text("إلغاء") } }
    )
}

@Composable
fun CategoriesWorkspace(api: LocalApi) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf(JSONArray()) }
    var error by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(refresh) { try { items = loadItems(api, "/api/v1/categories"); error = "" } catch (e: Exception) { error = e.message ?: "تعذر تحميل الأقسام." } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header("الأقسام", "تصنيف المنتجات وترتيبها", { refresh++ }) { dialog = true }
        if (error.isNotBlank()) TextButton(onClick = { refresh++ }) { Text(error) }
        else if (items.length() == 0) ItemCard("لا توجد أقسام", "أنشئ القسم الأول.")
        else LazyColumn(Modifier.heightIn(max = 620.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items.length()) { i -> val c = items.optJSONObject(i) ?: JSONObject(); ItemCard(c.optString("name"), "رمز القسم: " + c.optString("code")) }
        }
    }
    if (dialog) AlertDialog(
        onDismissRequest = { if (!busy) dialog = false }, title = { Text("إضافة قسم") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(code, { code = it }, label = { Text("رمز القسم") })
            OutlinedTextField(name, { name = it }, label = { Text("اسم القسم") })
            OutlinedTextField(description, { description = it }, label = { Text("الوصف") })
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        } },
        confirmButton = { Button(enabled = !busy && code.isNotBlank() && name.isNotBlank(), onClick = {
            scope.launch { busy = true; try {
                val r = api.request("POST", "/api/v1/categories", JSONObject().put("code", code).put("name", name).put("description", description), true)
                check(r.ok) { r.body.optString("message", "تعذر حفظ القسم.") }
                dialog = false; code = ""; name = ""; description = ""; refresh++
            } catch (e: Exception) { error = e.message ?: "تعذر الحفظ." } finally { busy = false } }
        }) { Text("حفظ") } },
        dismissButton = { TextButton(onClick = { dialog = false }) { Text("إلغاء") } }
    )
}

@Composable
fun CustomersWorkspace(api: LocalApi) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf(JSONArray()) }
    var error by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(refresh) { try { items = loadItems(api, "/api/v1/customers"); error = "" } catch (e: Exception) { error = e.message ?: "تعذر تحميل العملاء." } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header("العملاء", "ملفات العملاء وبيانات التواصل", { refresh++ }) { dialog = true }
        if (error.isNotBlank()) TextButton(onClick = { refresh++ }) { Text(error) }
        else if (items.length() == 0) ItemCard("لا يوجد عملاء", "أضف أول عميل.")
        else LazyColumn(Modifier.heightIn(max = 620.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items.length()) { i -> val c = items.optJSONObject(i) ?: JSONObject(); ItemCard(c.optString("name"), c.optString("phone"), c.optString("email")) }
        }
    }
    if (dialog) AlertDialog(
        onDismissRequest = { if (!busy) dialog = false }, title = { Text("إضافة عميل") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("اسم العميل") })
            OutlinedTextField(phone, { phone = it }, label = { Text("رقم الهاتف") })
            OutlinedTextField(email, { email = it }, label = { Text("البريد الإلكتروني") })
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        } },
        confirmButton = { Button(enabled = !busy && name.isNotBlank(), onClick = {
            scope.launch { busy = true; try {
                val r = api.request("POST", "/api/v1/customers", JSONObject().put("fullName", name).put("phone", phone).put("email", email), true)
                check(r.ok) { r.body.optString("message", "تعذر حفظ العميل.") }
                dialog = false; name = ""; phone = ""; email = ""; refresh++
            } catch (e: Exception) { error = e.message ?: "تعذر الحفظ." } finally { busy = false } }
        }) { Text("حفظ العميل") } },
        dismissButton = { TextButton(onClick = { dialog = false }) { Text("إلغاء") } }
    )
}

@Composable
fun InventoryWorkspace(api: LocalApi) {
    var items by remember { mutableStateOf(JSONArray()) }
    var error by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(refresh) { loading = true; try { items = loadItems(api, "/api/v1/inventory/stock"); error = "" } catch (e: Exception) { error = e.message ?: "تعذر تحميل المخزون." } finally { loading = false } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header("المخزون", "الأرصدة حسب المخزن", { refresh++ })
        when {
            loading -> CircularProgressIndicator()
            error.isNotBlank() -> TextButton(onClick = { refresh++ }) { Text(error) }
            items.length() == 0 -> ItemCard("لا توجد أرصدة", "أضف منتجات ومخزوناً افتتاحياً.")
            else -> LazyColumn(Modifier.heightIn(max = 620.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items.length()) { i ->
                    val s = items.optJSONObject(i) ?: JSONObject()
                    ItemCard(s.optString("productName"), s.optString("warehouseName") + " · " + s.optString("sku"),
                        "المتاح: " + s.optString("available") + " | المحجوز: " + s.optString("reserved"))
                }
            }
        }
    }
}
