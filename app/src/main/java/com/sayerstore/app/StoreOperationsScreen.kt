package com.sayerstore.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.functions.invoke
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.result.decodeList
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class OpProduct(
    val id: String,
    val name: String,
    val sku: String? = null,
    val sale_price: Double = 0.0,
    val cost_price: Double = 0.0,
    val is_active: Boolean = true
)

@Serializable
private data class OpWarehouse(
    val id: String,
    val name: String,
    val is_default: Boolean = false,
    val is_active: Boolean = true
)

@Serializable
private data class OpSupplier(
    val id: String,
    val name: String,
    val phone: String? = null,
    val is_active: Boolean = true
)

@Composable
private fun <T> ChoiceSelector(
    title: String,
    selectedLabel: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(selectedLabel)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(optionLabel(option)) },
                        onClick = {
                            onSelect(option)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun NewSaleForm(onCompleted: () -> Unit) {
    val products = remember { mutableListOf<OpProduct>() }
    val warehouses = remember { mutableListOf<OpWarehouse>() }
    val scope = rememberCoroutineScope()
    var product by remember { mutableStateOf<OpProduct?>(null) }
    var warehouse by remember { mutableStateOf<OpWarehouse?>(null) }
    var quantity by remember { mutableStateOf("1") }
    var price by remember { mutableStateOf("") }
    var paid by remember { mutableStateOf("0") }
    var paymentMethod by remember { mutableStateOf("cash") }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            val productRows = SupabaseProvider.client.from("products").select().decodeList<OpProduct>()
            products.addAll(productRows.filter { it.is_active })
            product = products.firstOrNull()
            price = product?.sale_price?.toString() ?: ""
            val warehouseRows = SupabaseProvider.client.from("warehouses").select().decodeList<OpWarehouse>()
            warehouses.addAll(warehouseRows.filter { it.is_active })
            warehouse = warehouses.firstOrNull { it.is_default } ?: warehouses.firstOrNull()
            if (warehouses.isEmpty()) message = "لا يوجد مستودع نشط. أنشئ مستودعاً أولاً."
            if (products.isEmpty()) message = "أضف منتجاً نشطاً أولاً."
        } catch (e: Exception) {
            message = e.message ?: "تعذر تحميل بيانات البيع."
        } finally { loading = false }
    }

    if (loading) {
        CircularProgressIndicator(Modifier.padding(16.dp))
        return
    }

    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("فاتورة بيع جديدة", style = MaterialTheme.typography.titleLarge)
        if (products.isNotEmpty()) {
            ChoiceSelector("المنتج", product?.name ?: "اختر المنتج", products,
                { it.name + (it.sku?.let { sku -> " · " + sku } ?: "") }) {
                product = it
                price = it.sale_price.toString()
            }
        }
        if (warehouses.isNotEmpty()) {
            ChoiceSelector("المستودع", warehouse?.name ?: "اختر المستودع", warehouses, { it.name }) {
                warehouse = it
            }
        }
        OutlinedTextField(quantity, { quantity = it }, Modifier.fillMaxWidth(),
            label = { Text("الكمية") }, singleLine = true)
        OutlinedTextField(price, { price = it }, Modifier.fillMaxWidth(),
            label = { Text("سعر الوحدة بالريال اليمني") }, singleLine = true)
        OutlinedTextField(paid, { paid = it }, Modifier.fillMaxWidth(),
            label = { Text("المبلغ المدفوع (0 للآجل)") }, singleLine = true)
        ChoiceSelector("طريقة الدفع", paymentMethod, listOf("cash", "bank_transfer", "card", "other"),
            { method -> when (method) {
                "cash" -> "نقداً"
                "bank_transfer" -> "تحويل بنكي"
                "card" -> "بطاقة"
                else -> "أخرى"
            } }) { paymentMethod = it }
        val q = quantity.toDoubleOrNull() ?: 0.0
        val p = price.toDoubleOrNull() ?: 0.0
        Text("إجمالي الفاتورة: " + String.format(java.util.Locale.US, "%,.0f ر.ي", q * p))
        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy && product != null && warehouse != null && q > 0 && p >= 0,
            onClick = {
                scope.launch {
                    busy = true
                    message = null
                    try {
                        val paidValue = paid.toDoubleOrNull() ?: 0.0
                        require(paidValue >= 0 && paidValue <= q * p) { "المبلغ المدفوع غير صحيح." }
                        SupabaseProvider.client.functions.invoke(
                            function = "store-operations",
                            body = buildJsonObject {
                                put("action", "create_sale")
                                put("idempotency_key", java.util.UUID.randomUUID().toString())
                                put("warehouse_id", warehouse!!.id)
                                put("customer_id", JsonNull)
                                put("discount_amount", 0)
                                put("tax_amount", 0)
                                put("paid_amount", paidValue)
                                put("payment_method", paymentMethod)
                                put("items", buildJsonArray {
                                    add(buildJsonObject {
                                        put("product_id", product!!.id)
                                        put("quantity", q)
                                        put("unit_price", p)
                                        put("discount_amount", 0)
                                    })
                                })
                            }
                        )
                        message = "تم تسجيل البيع وتحديث المخزون مركزياً."
                        quantity = "1"
                        paid = "0"
                        onCompleted()
                    } catch (e: Exception) {
                        message = e.message ?: "تعذر تسجيل البيع. تحقق من المخزون والاتصال."
                    } finally { busy = false }
                }
            }
        ) { Text(if (busy) "جارٍ تسجيل الفاتورة..." else "تأكيد البيع") }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
fun InventoryAdjustmentForm() {
    val products = remember { mutableListOf<OpProduct>() }
    val warehouses = remember { mutableListOf<OpWarehouse>() }
    val scope = rememberCoroutineScope()
    var product by remember { mutableStateOf<OpProduct?>(null) }
    var warehouse by remember { mutableStateOf<OpWarehouse?>(null) }
    var delta by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            products.addAll(SupabaseProvider.client.from("products").select()
                .decodeList<OpProduct>().filter { it.is_active })
            warehouses.addAll(SupabaseProvider.client.from("warehouses").select()
                .decodeList<OpWarehouse>().filter { it.is_active })
            product = products.firstOrNull()
            warehouse = warehouses.firstOrNull { it.is_default } ?: warehouses.firstOrNull()
        } catch (e: Exception) { message = e.message ?: "تعذر تحميل خيارات المخزون." }
        finally { loading = false }
    }

    if (loading) {
        CircularProgressIndicator(Modifier.padding(16.dp))
        return
    }
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("تسوية المخزون", style = MaterialTheme.typography.titleLarge)
        if (products.isNotEmpty()) ChoiceSelector("المنتج", product?.name ?: "اختر المنتج",
            products, { it.name }) { product = it }
        if (warehouses.isNotEmpty()) ChoiceSelector("المستودع", warehouse?.name ?: "اختر المستودع",
            warehouses, { it.name }) { warehouse = it }
        OutlinedTextField(delta, { delta = it }, Modifier.fillMaxWidth(),
            label = { Text("فرق الكمية (+ إضافة، - خصم)") }, singleLine = true)
        OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(),
            label = { Text("سبب التسوية") }, singleLine = false)
        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy && product != null && warehouse != null
                && (delta.toDoubleOrNull() ?: 0.0) != 0.0 && notes.trim().length >= 3,
            onClick = {
                scope.launch {
                    busy = true
                    message = null
                    try {
                        val quantityDelta = delta.toDouble()
                        SupabaseProvider.client.functions.invoke(
                            function = "store-operations",
                            body = buildJsonObject {
                                put("action", "adjust_inventory")
                                put("idempotency_key", java.util.UUID.randomUUID().toString())
                                put("warehouse_id", warehouse!!.id)
                                put("product_id", product!!.id)
                                put("quantity_delta", quantityDelta)
                                put("notes", notes.trim())
                            }
                        )
                        message = "تم حفظ التسوية وتسجيل حركة المخزون."
                        delta = ""
                        notes = ""
                    } catch (e: Exception) {
                        message = e.message ?: "تعذر تنفيذ التسوية."
                    } finally { busy = false }
                }
            }
        ) { Text(if (busy) "جارٍ الحفظ..." else "حفظ التسوية") }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
fun PurchaseManagementScreen() {
    val products = remember { mutableListOf<OpProduct>() }
    val warehouses = remember { mutableListOf<OpWarehouse>() }
    val suppliers = remember { mutableListOf<OpSupplier>() }
    val scope = rememberCoroutineScope()
    var product by remember { mutableStateOf<OpProduct?>(null) }
    var warehouse by remember { mutableStateOf<OpWarehouse?>(null) }
    var supplier by remember { mutableStateOf<OpSupplier?>(null) }
    var quantity by remember { mutableStateOf("1") }
    var cost by remember { mutableStateOf("") }
    var paid by remember { mutableStateOf("0") }
    var method by remember { mutableStateOf("cash") }
    var supplierName by remember { mutableStateOf("") }
    var supplierPhone by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        products.clear()
        warehouses.clear()
        suppliers.clear()
        products.addAll(SupabaseProvider.client.from("products").select()
            .decodeList<OpProduct>().filter { it.is_active })
        warehouses.addAll(SupabaseProvider.client.from("warehouses").select()
            .decodeList<OpWarehouse>().filter { it.is_active })
        suppliers.addAll(SupabaseProvider.client.from("suppliers").select()
            .decodeList<OpSupplier>().filter { it.is_active })
        if (product == null) product = products.firstOrNull()
        if (warehouse == null) warehouse = warehouses.firstOrNull { it.is_default } ?: warehouses.firstOrNull()
        if (supplier == null) supplier = suppliers.firstOrNull()
        if (cost.isBlank()) cost = product?.cost_price?.toString() ?: ""
    }
    LaunchedEffect(Unit) {
        try { reload() }
        catch (e: Exception) { message = e.message ?: "تعذر تحميل بيانات المشتريات." }
        finally { loading = false }
    }

    if (loading) {
        CircularProgressIndicator(Modifier.padding(16.dp))
        return
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("مورد جديد", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(supplierName, { supplierName = it }, Modifier.fillMaxWidth(),
                        label = { Text("اسم المورد") }, singleLine = true)
                    OutlinedTextField(supplierPhone, { supplierPhone = it }, Modifier.fillMaxWidth(),
                        label = { Text("هاتف المورد") }, singleLine = true)
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && supplierName.isNotBlank(),
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    SupabaseProvider.client.from("suppliers").insert(buildJsonObject {
                                        put("name", supplierName.trim())
                                        put("phone", supplierPhone.trim())
                                        put("opening_balance", 0)
                                        put("is_active", true)
                                    })
                                    supplierName = ""
                                    supplierPhone = ""
                                    reload()
                                    message = "تم حفظ المورد."
                                } catch (e: Exception) {
                                    message = e.message ?: "تعذر حفظ المورد. تحقق من صلاحيتك."
                                } finally { busy = false }
                            }
                        }
                    ) { Text("حفظ المورد") }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("استلام مشتريات", style = MaterialTheme.typography.titleLarge)
                    if (suppliers.isNotEmpty()) ChoiceSelector("المورد", supplier?.name ?: "اختر المورد",
                        suppliers, { it.name }) { supplier = it }
                    else Text("أضف مورداً أولاً لتسجيل المشتريات.")
                    if (products.isNotEmpty()) ChoiceSelector("المنتج", product?.name ?: "اختر المنتج",
                        products, { it.name }) {
                        product = it
                        cost = it.cost_price.toString()
                    }
                    if (warehouses.isNotEmpty()) ChoiceSelector("المستودع", warehouse?.name ?: "اختر المستودع",
                        warehouses, { it.name }) { warehouse = it }
                    OutlinedTextField(quantity, { quantity = it }, Modifier.fillMaxWidth(),
                        label = { Text("الكمية المستلمة") }, singleLine = true)
                    OutlinedTextField(cost, { cost = it }, Modifier.fillMaxWidth(),
                        label = { Text("تكلفة الوحدة") }, singleLine = true)
                    OutlinedTextField(paid, { paid = it }, Modifier.fillMaxWidth(),
                        label = { Text("المبلغ المدفوع للمورد") }, singleLine = true)
                    ChoiceSelector("طريقة الدفع", method, listOf("cash", "bank_transfer", "card", "other"),
                        { value -> when(value) {
                            "cash" -> "نقداً"
                            "bank_transfer" -> "تحويل بنكي"
                            "card" -> "بطاقة"
                            else -> "أخرى"
                        } }) { method = it }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && supplier != null && product != null && warehouse != null
                            && (quantity.toDoubleOrNull() ?: 0.0) > 0
                            && (cost.toDoubleOrNull() ?: -1.0) >= 0,
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    val q = quantity.toDouble()
                                    val unitCost = cost.toDouble()
                                    val paidValue = paid.toDoubleOrNull() ?: 0.0
                                    require(paidValue >= 0 && paidValue <= q * unitCost) {
                                        "المبلغ المدفوع غير صحيح."
                                    }
                                    SupabaseProvider.client.functions.invoke(
                                        function = "store-operations",
                                        body = buildJsonObject {
                                            put("action", "receive_purchase")
                                            put("idempotency_key", java.util.UUID.randomUUID().toString())
                                            put("supplier_id", supplier!!.id)
                                            put("warehouse_id", warehouse!!.id)
                                            put("discount_amount", 0)
                                            put("tax_amount", 0)
                                            put("paid_amount", paidValue)
                                            put("payment_method", method)
                                            put("items", buildJsonArray {
                                                add(buildJsonObject {
                                                    put("product_id", product!!.id)
                                                    put("quantity", q)
                                                    put("unit_cost", unitCost)
                                                    put("discount_amount", 0)
                                                })
                                            })
                                        }
                                    )
                                    message = "تم استلام المشتريات وزيادة رصيد المخزون."
                                    quantity = "1"
                                    paid = "0"
                                } catch (e: Exception) {
                                    message = e.message ?: "تعذر تسجيل المشتريات."
                                } finally { busy = false }
                            }
                        }
                    ) { Text(if (busy) "جارٍ تسجيل المشتريات..." else "تأكيد الاستلام") }
                }
            }
        }
        item { message?.let { Text(it, color = MaterialTheme.colorScheme.error) } }
    }
}
