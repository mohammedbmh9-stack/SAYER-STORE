package com.sayerstore.local.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sayerstore.local.data.LocalApi
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private data class PosLine(val productId:String,val name:String,val unitPrice:Double,val quantity:Double) {
    val amount:Double get() = unitPrice * quantity
}

private suspend fun posItems(api:LocalApi,path:String):JSONArray {
    val response=api.request("GET",path,authenticated=true)
    check(response.ok){response.body.optString("message","تعذر تحميل البيانات.")}
    return response.body.optJSONArray("items") ?: JSONArray()
}

@Composable
fun SalesWorkspace(api:LocalApi) {
    val scope=rememberCoroutineScope()
    var products by remember{mutableStateOf(JSONArray())}
    var customers by remember{mutableStateOf(JSONArray())}
    var warehouses by remember{mutableStateOf(JSONArray())}
    var history by remember{mutableStateOf(JSONArray())}
    val basket=remember{mutableStateListOf<PosLine>()}
    var loading by remember{mutableStateOf(true)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var refresh by remember{mutableIntStateOf(0)}
    var showDialog by remember{mutableStateOf(false)}
    var productId by remember{mutableStateOf("")}
    var customerId by remember{mutableStateOf("")}
    var warehouseId by remember{mutableStateOf("")}
    var quantity by remember{mutableStateOf("1")}
    var paid by remember{mutableStateOf("0")}
    var method by remember{mutableStateOf("cash")}
    var productMenu by remember{mutableStateOf(false)}
    var customerMenu by remember{mutableStateOf(false)}
    var warehouseMenu by remember{mutableStateOf(false)}
    var methodMenu by remember{mutableStateOf(false)}
    val total=basket.sumOf{it.amount}
    val paidNumber=paid.toDoubleOrNull()?:-1.0

    suspend fun reload() {
        loading=true
        try {
            val p=posItems(api,"/api/v1/products")
            val c=posItems(api,"/api/v1/customers")
            val w=posItems(api,"/api/v1/warehouses")
            val s=posItems(api,"/api/v1/sales")
            products=p;customers=c;warehouses=w;history=s;error=""
            if(warehouseId.isBlank()&&w.length()>0) warehouseId=w.optJSONObject(0)?.optString("id").orEmpty()
        } catch(e:Exception) { error=e.message?:"تعذر تحميل نقطة البيع." }
        finally { loading=false }
    }
    LaunchedEffect(refresh){reload()}

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("نقطة البيع",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                Text("سلة متعددة الأصناف · اعتماد مركزي",color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick={refresh++}) { Text("تحديث") }
        }
        ElevatedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp)) {
            Row(Modifier.fillMaxWidth().padding(15.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                Column { Text("الفواتير",color=MaterialTheme.colorScheme.onSurfaceVariant);Text(history.length().toString(),fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge) }
                Column { Text("أصناف السلة",color=MaterialTheme.colorScheme.onSurfaceVariant);Text(basket.size.toString(),fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge) }
            }
        }
        Button(onClick={showDialog=true},enabled=!loading&&products.length()>0&&warehouses.length()>0,modifier=Modifier.fillMaxWidth().height(52.dp),shape=RoundedCornerShape(16.dp)) { Text("فاتورة بيع جديدة") }
        if(loading) CircularProgressIndicator()
        else if(error.isNotBlank()) TextButton(onClick={refresh++}) { Text(error) }
        else if(history.length()==0) Text("لا توجد فواتير مبيعات بعد.",color=MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            Text("سجل المبيعات",fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium)
            for(i in 0 until minOf(history.length(),50)) {
                val sale=history.optJSONObject(i) ?: JSONObject()
                ElevatedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(13.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text(sale.optString("orderNumber"),fontWeight=FontWeight.Bold)
                        Text(sale.optString("customerName","بيع نقدي"),color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("الإجمالي "+sale.optString("totalAmount")+" ر.ي · المدفوع "+sale.optString("paidAmount")+" ر.ي")
                    }
                }
            }
        }
    }

    if(showDialog) AlertDialog(
        onDismissRequest={if(!busy)showDialog=false},
        title={Text("فاتورة متعددة الأصناف")},
        text={
            Column(Modifier.heightIn(max=560.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick={warehouseMenu=true},modifier=Modifier.fillMaxWidth()) {
                        val item=(0 until warehouses.length()).mapNotNull{warehouses.optJSONObject(it)}.firstOrNull{it.optString("id")==warehouseId}
                        Text(item?.optString("name")?:"اختر المخزن")
                    }
                    DropdownMenu(expanded=warehouseMenu,onDismissRequest={warehouseMenu=false}) {
                        for(i in 0 until warehouses.length()) { val w=warehouses.optJSONObject(i)?:continue;DropdownMenuItem(text={Text(w.optString("name"))},onClick={warehouseId=w.optString("id");warehouseMenu=false}) }
                    }
                }
                Box {
                    OutlinedButton(onClick={productMenu=true},modifier=Modifier.fillMaxWidth()) { Text("اختر منتجاً") }
                    DropdownMenu(expanded=productMenu,onDismissRequest={productMenu=false}) {
                        for(i in 0 until products.length()) { val p=products.optJSONObject(i)?:continue;DropdownMenuItem(text={Text(p.optString("name")+" · "+p.optString("salePrice")+" ر.ي")},onClick={productId=p.optString("id");productMenu=false}) }
                    }
                }
                OutlinedTextField(quantity,{quantity=it},label={Text("الكمية")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                OutlinedButton(
                    enabled=productId.isNotBlank()&&(quantity.toDoubleOrNull()?:0.0)>0,
                    onClick={
                        val p=(0 until products.length()).mapNotNull{products.optJSONObject(it)}.firstOrNull{it.optString("id")==productId}
                        val q=quantity.toDoubleOrNull()
                        if(p!=null&&q!=null&&q>0) {
                            val price=p.optString("salePrice").toDoubleOrNull()?:0.0
                            val index=basket.indexOfFirst{it.productId==productId}
                            if(index>=0)basket[index]=basket[index].copy(quantity=basket[index].quantity+q)
                            else basket.add(PosLine(productId,p.optString("name"),price,q))
                            productId="";quantity="1"
                        }
                    },
                    modifier=Modifier.fillMaxWidth()
                ){Text("إضافة الصنف")}
                basket.forEachIndexed{index,line->
                    Row(Modifier.fillMaxWidth().padding(vertical=3.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) { Text(line.name,fontWeight=FontWeight.SemiBold);Text(line.quantity.toString()+" × "+line.unitPrice+" = "+line.amount+" ر.ي") }
                        TextButton(onClick={basket.removeAt(index)}){Text("حذف")}
                    }
                }
                Text("الإجمالي: "+total+" ر.ي",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                Box {
                    OutlinedButton(onClick={customerMenu=true},modifier=Modifier.fillMaxWidth()) {
                        val item=(0 until customers.length()).mapNotNull{customers.optJSONObject(it)}.firstOrNull{it.optString("id")==customerId}
                        Text(item?.optString("name")?:"عميل نقدي / اختر عميلاً")
                    }
                    DropdownMenu(expanded=customerMenu,onDismissRequest={customerMenu=false}) {
                        DropdownMenuItem(text={Text("عميل نقدي")},onClick={customerId="";customerMenu=false})
                        for(i in 0 until customers.length()) { val c=customers.optJSONObject(i)?:continue;DropdownMenuItem(text={Text(c.optString("name"))},onClick={customerId=c.optString("id");customerMenu=false}) }
                    }
                }
                OutlinedTextField(paid,{paid=it},label={Text("المبلغ المدفوع")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                Box {
                    OutlinedButton(onClick={methodMenu=true},modifier=Modifier.fillMaxWidth()) { Text(when(method){"cash"->"نقداً";"bank_transfer"->"تحويل بنكي";"card"->"بطاقة";else->"أخرى"}) }
                    DropdownMenu(expanded=methodMenu,onDismissRequest={methodMenu=false}) {
                        listOf("cash" to "نقداً","bank_transfer" to "تحويل بنكي","card" to "بطاقة","other" to "أخرى").forEach { pair -> DropdownMenuItem(text={Text(pair.second)},onClick={method=pair.first;methodMenu=false}) }
                    }
                }
                if(paidNumber>=0&&paidNumber<total&&customerId.isBlank()) Text("البيع الآجل يتطلب تحديد العميل.",color=MaterialTheme.colorScheme.error)
                if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
            }
        },
        confirmButton={
            Button(
                enabled=!busy&&basket.isNotEmpty()&&warehouseId.isNotBlank()&&paidNumber>=0&&paidNumber<=total&&(paidNumber>=total||customerId.isNotBlank()),
                onClick={
                    scope.launch {
                        busy=true
                        try {
                            val body=JSONObject()
                                .put("warehouseId",warehouseId)
                                .put("customerId",if(customerId.isBlank())JSONObject.NULL else customerId)
                                .put("paidAmount",paidNumber)
                                .put("paymentMethod",method)
                                .put("idempotencyKey",UUID.randomUUID().toString())
                                .put("items",JSONArray().apply{basket.forEach{line->put(JSONObject().put("productId",line.productId).put("quantity",line.quantity))}})
                            val response=api.request("POST","/api/v1/sales",body,true)
                            check(response.ok){response.body.optString("message","تعذر اعتماد فاتورة البيع.")}
                            basket.clear();paid="0";customerId="";showDialog=false;refresh++
                        } catch(e:Exception) { error=e.message?:"تعذر اعتماد البيع." }
                        finally { busy=false }
                    }
                }
            ) { Text(if(busy)"جارٍ الاعتماد..." else "اعتماد الفاتورة") }
        },
        dismissButton={TextButton(onClick={if(!busy)showDialog=false}){Text("إلغاء")}}
    )
}
