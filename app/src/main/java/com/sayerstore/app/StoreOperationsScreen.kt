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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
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

private suspend fun loadOpProducts(): List<OpProduct> {
    val response = SupabaseProvider.client.functions.invoke(
        function = "store-operations",
        body = buildJsonObject { put("action", "list_products") }
    )
    return Json { ignoreUnknownKeys = true }.decodeFromString<List<OpProduct>>(response.bodyAsText())
}

@Serializable
private data class OpCustomer(
    val id: String,
    val full_name: String,
    val phone: String? = null,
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

private data class SaleDraftLine(
    val product: OpProduct,
    val quantity: Double,
    val unitPrice: Double
)

@Composable
fun NewSaleForm(onCompleted: () -> Unit) {
    val products = remember { mutableStateListOf<OpProduct>() }
    val customers = remember { mutableStateListOf<OpCustomer>() }
    val warehouses = remember { mutableStateListOf<OpWarehouse>() }
    val basket = remember { mutableStateListOf<SaleDraftLine>() }
    val scope = rememberCoroutineScope()
    var product by remember { mutableStateOf<OpProduct?>(null) }
    var selectedCustomer by remember { mutableStateOf<OpCustomer?>(null) }
    var warehouse by remember { mutableStateOf<OpWarehouse?>(null) }
    var quantity by remember { mutableStateOf("1") }
    var price by remember { mutableStateOf("") }
    var paid by remember { mutableStateOf("0") }
    var paymentMethod by remember { mutableStateOf("cash") }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingRequest by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(Unit) {
        try {
            products.addAll(
                loadOpProducts().filter { it.is_active }
            )
            customers.addAll(
                SupabaseProvider.client.from("customers").select()
                    .decodeList<OpCustomer>().filter { it.is_active }
            )
            product = products.firstOrNull()
            price = product?.sale_price?.toString() ?: ""
            warehouses.addAll(
                SupabaseProvider.client.from("warehouses").select()
                    .decodeList<OpWarehouse>().filter { it.is_active }
            )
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

    val parsedQuantity = quantity.toDoubleOrNull() ?: 0.0
    val parsedPrice = price.toDoubleOrNull() ?: -1.0
    val total = basket.sumOf { it.quantity * it.unitPrice }
    val paymentOptions = listOf("cash", "bank_transfer", "card", "other")

    Column(
        Modifier.fillMaxWidth().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("فاتورة بيع جديدة", style = MaterialTheme.typography.titleLarge)

        if (products.isNotEmpty()) {
            ChoiceSelector(
                "المنتج",
                product?.name ?: "اختر المنتج",
                products,
                { it.name + (it.sku?.let { sku -> " · " + sku } ?: "") }
            ) {
                product = it
                price = it.sale_price.toString()
            }
        }

        if (customers.isNotEmpty()) {
            ChoiceSelector(
                "العميل (اختياري للبيع النقدي)",
                selectedCustomer?.full_name ?: "مبيعات عامة / اختر عميل",
                customers,
                { it.full_name + (it.phone?.let { phone -> " · " + phone } ?: "") }
            ) { selectedCustomer = it }
            if (selectedCustomer != null) {
                OutlinedButton(onClick = { selectedCustomer = null }) {
                    Text("إلغاء ربط العميل")
                }
            }
        }

        if (warehouses.isNotEmpty()) {
            ChoiceSelector("المستودع", warehouse?.name ?: "اختر المستودع", warehouses, { it.name }) {
                warehouse = it
            }
        }

        OutlinedTextField(
            value = quantity,
            onValueChange = { quantity = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("الكمية") },
            singleLine = true
        )
        OutlinedTextField(
            value = price,
            onValueChange = { price = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("سعر الوحدة بالريال اليمني") },
            singleLine = true
        )

        OutlinedButton(
            onClick = {
                val selected = product
                if (selected == null || parsedQuantity <= 0.0 || parsedPrice < 0.0) {
                    message = "اختر منتجاً وأدخل كمية وسعراً صحيحين."
                } else {
                    basket.add(SaleDraftLine(selected, parsedQuantity, parsedPrice))
                    quantity = "1"
                    price = selected.sale_price.toString()
                    message = null
                }
            },
            enabled = product != null && parsedQuantity > 0.0 && parsedPrice >= 0.0,
            modifier = Modifier.fillMaxWidth()
        ) { Text("إضافة الصنف إلى الفاتورة") }

        Text("أصناف الفاتورة: " + basket.size, style = MaterialTheme.typography.titleMedium)
        basket.forEachIndexed { index, line ->
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(line.product.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            line.quantity.toString() + " × " +
                                formatOperationMoney(line.unitPrice) + " = " +
                                formatOperationMoney(line.quantity * line.unitPrice)
                        )
                    }
                    OutlinedButton(onClick = { basket.removeAt(index) }) {
                        Text("حذف")
                    }
                }
            }
        }

        Text(
            "الإجمالي: " + formatOperationMoney(total),
            style = MaterialTheme.typography.titleLarge
        )

        OutlinedTextField(
            value = paid,
            onValueChange = { paid = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("المبلغ المدفوع (0 للآجل)") },
            singleLine = true
        )

        ChoiceSelector(
            "طريقة الدفع",
            when (paymentMethod) {
                "cash" -> "نقداً"
                "bank_transfer" -> "تحويل بنكي"
                "card" -> "بطاقة"
                else -> "أخرى"
            },
            paymentOptions,
            { method ->
                when (method) {
                    "cash" -> "نقداً"
                    "bank_transfer" -> "تحويل بنكي"
                    "card" -> "بطاقة"
                    else -> "أخرى"
                }
            }
        ) { paymentMethod = it }

        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy && basket.isNotEmpty() && warehouse != null
                && (paid.toDoubleOrNull() ?: -1.0) >= 0.0
                && (paid.toDoubleOrNull() ?: 0.0) <= total
                && ((paid.toDoubleOrNull() ?: 0.0) >= total || selectedCustomer != null),
            onClick = {
                scope.launch {
                    busy = true
                    message = null
                    try {
                        val paidValue = paid.toDoubleOrNull() ?: 0.0
                        val fingerprint = buildString {
                            append("sale|").append(warehouse!!.id).append('|')
                            append(selectedCustomer?.id.orEmpty()).append('|')
                            append(paidValue).append('|').append(paymentMethod)
                            basket.forEach { line ->
                                append('|').append(line.product.id).append(':')
                                append(line.quantity).append(':').append(line.unitPrice)
                            }
                        }
                        val request = resolveIdempotencyRequest(fingerprint, pendingRequest)
                        pendingRequest = request
                        SupabaseProvider.client.functions.invoke(
                            function = "store-operations",
                            body = buildJsonObject {
                                put("action", "create_sale")
                                put("idempotency_key", request.second)
                                put("warehouse_id", warehouse!!.id)
                                if (selectedCustomer == null) put("customer_id", JsonNull)
                                else put("customer_id", selectedCustomer!!.id)
                                put("discount_amount", 0)
                                put("tax_amount", 0)
                                put("paid_amount", paidValue)
                                put("payment_method", paymentMethod)
                                put("items", buildJsonArray {
                                    basket.forEach { line ->
                                        add(buildJsonObject {
                                            put("product_id", line.product.id)
                                            put("quantity", line.quantity)
                                            put("unit_price", line.unitPrice)
                                            put("discount_amount", 0)
                                        })
                                    }
                                })
                            }
                        )
                        pendingRequest = null
                        message = "تم تسجيل الفاتورة وتحديث المخزون مركزياً."
                        basket.clear()
                        paid = "0"
                        selectedCustomer = null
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
    var pendingRequest by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(Unit) {
        try {
            products.addAll(loadOpProducts().filter { it.is_active })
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
                        val fingerprint = "inventory|${warehouse!!.id}|${product!!.id}|${quantityDelta}|${notes.trim()}"
                        val request = resolveIdempotencyRequest(fingerprint, pendingRequest)
                        pendingRequest = request
                        SupabaseProvider.client.functions.invoke(
                            function = "store-operations",
                            body = buildJsonObject {
                                put("action", "adjust_inventory")
                                put("idempotency_key", request.second)
                                put("warehouse_id", warehouse!!.id)
                                put("product_id", product!!.id)
                                put("quantity_delta", quantityDelta)
                                put("notes", notes.trim())
                            }
                        )
                        pendingRequest = null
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

@Serializable
private data class PurchaseRecord(
    val id: String,
    val purchase_number: String? = null,
    val supplier_id: String,
    val status: String,
    val total_amount: Double,
    val paid_amount: Double,
    val currency: String = "YER",
    val created_at: String
)

private data class PurchaseDraftLine(
    val product: OpProduct,
    val quantity: Double,
    val unitCost: Double
)

@Composable
fun PurchaseManagementScreen() {
    val products = remember { mutableStateListOf<OpProduct>() }
    val warehouses = remember { mutableStateListOf<OpWarehouse>() }
    val suppliers = remember { mutableStateListOf<OpSupplier>() }
    val basket = remember { mutableStateListOf<PurchaseDraftLine>() }
    var purchaseHistory by remember { mutableStateOf<List<PurchaseRecord>>(emptyList()) }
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
    var pendingRequest by remember { mutableStateOf<Pair<String, String>?>(null) }

    suspend fun reload() {
        products.clear()
        warehouses.clear()
        suppliers.clear()
        products.addAll(
            loadOpProducts().filter { it.is_active }
        )
        warehouses.addAll(
            SupabaseProvider.client.from("warehouses").select()
                .decodeList<OpWarehouse>().filter { it.is_active }
        )
        suppliers.addAll(
            SupabaseProvider.client.from("suppliers").select()
                .decodeList<OpSupplier>().filter { it.is_active }
        )
        purchaseHistory = SupabaseProvider.client.from("purchases").select()
            .decodeList<PurchaseRecord>().sortedByDescending { it.created_at }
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

    val parsedQuantity = quantity.toDoubleOrNull() ?: 0.0
    val parsedCost = cost.toDoubleOrNull() ?: -1.0
    val total = basket.sumOf { it.quantity * it.unitCost }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("مورد جديد", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = supplierName,
                        onValueChange = { supplierName = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("اسم المورد") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = supplierPhone,
                        onValueChange = { supplierPhone = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("هاتف المورد") },
                        singleLine = true
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && supplierName.isNotBlank(),
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    SupabaseProvider.client.from("suppliers").insert(buildJsonObject {
                                        put("name", supplierName.trim())
                                        if (supplierPhone.isNotBlank()) put("phone", supplierPhone.trim())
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
                    Text("فاتورة مشتريات جديدة", style = MaterialTheme.typography.titleLarge)
                    if (suppliers.isNotEmpty()) {
                        ChoiceSelector("المورد", supplier?.name ?: "اختر المورد", suppliers, { it.name }) {
                            supplier = it
                        }
                    } else {
                        Text("أضف مورداً أولاً لتسجيل المشتريات.")
                    }
                    if (products.isNotEmpty()) {
                        ChoiceSelector("المنتج", product?.name ?: "اختر المنتج", products, { it.name }) {
                            product = it
                            cost = it.cost_price.toString()
                        }
                    }
                    if (warehouses.isNotEmpty()) {
                        ChoiceSelector("المستودع", warehouse?.name ?: "اختر المستودع", warehouses, { it.name }) {
                            warehouse = it
                        }
                    }
                    OutlinedTextField(
                        value = quantity,
                        onValueChange = { quantity = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("الكمية المستلمة") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = cost,
                        onValueChange = { cost = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("تكلفة الوحدة") },
                        singleLine = true
                    )
                    OutlinedButton(
                        enabled = product != null && parsedQuantity > 0.0 && parsedCost >= 0.0,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val selected = product
                            if (selected != null) {
                                basket.add(PurchaseDraftLine(selected, parsedQuantity, parsedCost))
                                quantity = "1"
                                cost = selected.cost_price.toString()
                                message = null
                            }
                        }
                    ) { Text("إضافة الصنف إلى المشتريات") }
                    Text("أصناف الفاتورة: " + basket.size, style = MaterialTheme.typography.titleMedium)
                    basket.forEachIndexed { index, line ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth().padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(line.product.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        line.quantity.toString() + " × " +
                                            formatOperationMoney(line.unitCost) + " = " +
                                            formatOperationMoney(line.quantity * line.unitCost)
                                    )
                                }
                                OutlinedButton(onClick = { basket.removeAt(index) }) {
                                    Text("حذف")
                                }
                            }
                        }
                    }
                    Text("إجمالي المشتريات: " + formatOperationMoney(total),
                        style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(
                        value = paid,
                        onValueChange = { paid = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("المبلغ المدفوع للمورد") },
                        singleLine = true
                    )
                    ChoiceSelector(
                        "طريقة الدفع",
                        when (method) {
                            "cash" -> "نقداً"
                            "bank_transfer" -> "تحويل بنكي"
                            "card" -> "بطاقة"
                            else -> "أخرى"
                        },
                        listOf("cash", "bank_transfer", "card", "other"),
                        { value ->
                            when (value) {
                                "cash" -> "نقداً"
                                "bank_transfer" -> "تحويل بنكي"
                                "card" -> "بطاقة"
                                else -> "أخرى"
                            }
                        }
                    ) { method = it }

                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && supplier != null && warehouse != null && basket.isNotEmpty()
                            && (paid.toDoubleOrNull() ?: -1.0) >= 0.0
                            && (paid.toDoubleOrNull() ?: 0.0) <= total,
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    val paidValue = paid.toDoubleOrNull() ?: 0.0
                                    val fingerprint = buildString {
                                        append("purchase|").append(supplier!!.id).append('|')
                                        append(warehouse!!.id).append('|').append(paidValue)
                                        append('|').append(method)
                                        basket.forEach { line ->
                                            append('|').append(line.product.id).append(':')
                                            append(line.quantity).append(':').append(line.unitCost)
                                        }
                                    }
                                    val request = resolveIdempotencyRequest(fingerprint, pendingRequest)
                                    pendingRequest = request
                                    SupabaseProvider.client.functions.invoke(
                                        function = "store-operations",
                                        body = buildJsonObject {
                                            put("action", "receive_purchase")
                                            put("idempotency_key", request.second)
                                            put("supplier_id", supplier!!.id)
                                            put("warehouse_id", warehouse!!.id)
                                            put("discount_amount", 0)
                                            put("tax_amount", 0)
                                            put("paid_amount", paidValue)
                                            put("payment_method", method)
                                            put("items", buildJsonArray {
                                                basket.forEach { line ->
                                                    add(buildJsonObject {
                                                        put("product_id", line.product.id)
                                                        put("quantity", line.quantity)
                                                        put("unit_cost", line.unitCost)
                                                        put("discount_amount", 0)
                                                    })
                                                }
                                            })
                                        }
                                    )
                                    pendingRequest = null
                                    message = "تم استلام المشتريات وتحديث المخزون مركزياً."
                                    basket.clear()
                                    quantity = "1"
                                    paid = "0"
                                    reload()
                                } catch (e: Exception) {
                                    message = e.message ?: "تعذر تسجيل المشتريات."
                                } finally { busy = false }
                            }
                        }
                    ) { Text(if (busy) "جارٍ تسجيل المشتريات..." else "تأكيد الاستلام") }
                    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        }

        item {
            Text("سجل المشتريات", style = MaterialTheme.typography.titleLarge)
        }
        items(purchaseHistory, key = { it.id }) { purchase ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(purchase.purchase_number ?: purchase.id.take(8),
                        style = MaterialTheme.typography.titleMedium)
                    Text("الإجمالي: " + formatOperationMoney(purchase.total_amount))
                    Text("المدفوع: " + formatOperationMoney(purchase.paid_amount))
                    Text("الحالة: " + purchase.status + " · " + purchase.created_at.take(10))
                }
            }
        }
        if (purchaseHistory.isEmpty()) item { Text("لا توجد مشتريات مسجلة.") }
    }
}

@Serializable
private data class FinanceAccount(
    val id: String,
    val code: String,
    val name_ar: String,
    val account_type: String,
    val is_active: Boolean = true
)

@Serializable
private data class ExpenseRecord(
    val id: String,
    val expense_number: String? = null,
    val description: String,
    val amount: Double,
    val currency: String = "YER",
    val expense_date: String,
    val payment_method: String
)

@Composable
fun ExpensesScreen() {
    val scope = rememberCoroutineScope()
    var accounts by remember { mutableStateOf<List<FinanceAccount>>(emptyList()) }
    var expenses by remember { mutableStateOf<List<ExpenseRecord>>(emptyList()) }
    var selectedAccount by remember { mutableStateOf<FinanceAccount?>(null) }
    var amount by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var expenseDate by remember { mutableStateOf(java.time.LocalDate.now().toString()) }
    var paymentMethod by remember { mutableStateOf("cash") }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingRequest by remember { mutableStateOf<Pair<String, String>?>(null) }

    suspend fun reload() {
        val accountRows = SupabaseProvider.client.from("accounts")
            .select().decodeList<FinanceAccount>()
        accounts = accountRows.filter { it.is_active }
        if (selectedAccount == null) {
            selectedAccount = accounts.firstOrNull {
                it.account_type == "expense" && it.code == "6100"
            } ?: accounts.firstOrNull { it.account_type == "expense" }
        }
        expenses = SupabaseProvider.client.from("expenses")
            .select().decodeList<ExpenseRecord>()
            .sortedByDescending { it.expense_date }
    }

    LaunchedEffect(Unit) {
        try {
            reload()
        } catch (e: Exception) {
            message = e.message ?: "تعذر تحميل الحسابات والمصروفات."
        } finally {
            loading = false
        }
    }

    if (loading) {
        CircularProgressIndicator(Modifier.padding(16.dp))
        return
    }

    val expenseAccounts = accounts.filter { it.account_type == "expense" }
    val cashCode = if (paymentMethod == "cash") "1110" else "1120"
    val cashAccount = accounts.firstOrNull { it.code == cashCode && it.account_type == "asset" }
    val parsedAmount = amount.toDoubleOrNull()

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("تسجيل مصروف", style = MaterialTheme.typography.titleLarge)
                    if (expenseAccounts.isNotEmpty()) {
                        ChoiceSelector(
                            "بند المصروف",
                            selectedAccount?.name_ar ?: "اختر حساب المصروف",
                            expenseAccounts,
                            { it.code + " · " + it.name_ar }
                        ) { selectedAccount = it }
                    } else {
                        Text("لا يوجد حساب مصروف نشط.")
                    }
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("بيان المصروف") },
                        singleLine = false
                    )
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("المبلغ بالريال اليمني") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = expenseDate,
                        onValueChange = { expenseDate = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("التاريخ (YYYY-MM-DD)") },
                        singleLine = true
                    )
                    ChoiceSelector(
                        "طريقة الدفع",
                        if (paymentMethod == "cash") "نقداً" else "تحويل بنكي",
                        listOf("cash", "bank_transfer"),
                        { if (it == "cash") "نقداً" else "تحويل بنكي" }
                    ) { paymentMethod = it }
                    Text(
                        "سيُرحّل المصروف إلى حساب " +
                            if (paymentMethod == "cash") "الصندوق" else "البنك",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && selectedAccount != null && cashAccount != null
                            && !parsedAmount.isNullOrNaNOrNonPositive()
                            && description.trim().length >= 3
                            && expenseDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}")),
                        onClick = {
                            scope.launch {
                                busy = true
                                message = null
                                try {
                                    val value = amount.toDouble()
                                    java.time.LocalDate.parse(expenseDate)
                                    val fingerprint = "expense|${selectedAccount!!.id}|${cashAccount!!.id}|${value}|${description.trim()}|${expenseDate}|${paymentMethod}"
                                    val request = resolveIdempotencyRequest(fingerprint, pendingRequest)
                                    pendingRequest = request
                                    SupabaseProvider.client.functions.invoke(
                                        function = "store-operations",
                                        body = buildJsonObject {
                                            put("action", "create_expense")
                                            put("idempotency_key", request.second)
                                            put("expense_account_id", selectedAccount!!.id)
                                            put("cash_account_id", cashAccount!!.id)
                                            put("amount", value)
                                            put("description", description.trim())
                                            put("expense_date", expenseDate)
                                            put("payment_method", paymentMethod)
                                        }
                                    )
                                    pendingRequest = null
                                    message = "تم تسجيل المصروف وترحيل القيد المحاسبي."
                                    amount = ""
                                    description = ""
                                    reload()
                                } catch (e: Exception) {
                                    message = e.message ?: "تعذر تسجيل المصروف."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    ) {
                        Text(if (busy) "جارٍ التسجيل..." else "حفظ وترحيل المصروف")
                    }
                    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        item {
            Text("سجل المصروفات", style = MaterialTheme.typography.titleLarge)
        }
        items(expenses, key = { it.id }) { expense ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(expense.description, style = MaterialTheme.typography.titleMedium)
                    Text(expense.expense_number ?: expense.id.take(8))
                    Text(formatOperationMoney(expense.amount) + " · " + expense.expense_date)
                    Text(if (expense.payment_method == "cash") "نقداً" else "تحويل بنكي")
                }
            }
        }
        if (expenses.isEmpty()) item { Text("لا توجد مصروفات مسجلة.") }
    }
}

private fun resolveIdempotencyRequest(
    fingerprint: String,
    pending: Pair<String, String>?
): Pair<String, String> =
    pending?.takeIf { it.first == fingerprint }
        ?: (fingerprint to java.util.UUID.randomUUID().toString())


private fun Double?.isNullOrNaNOrNonPositive(): Boolean =
    this == null || this.isNaN() || this <= 0.0


private fun formatOperationMoney(value: Double): String =
    String.format(java.util.Locale.US, "%,.0f ر.ي", value)
