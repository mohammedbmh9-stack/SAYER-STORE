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

private data class PurchaseLineUi(val productId:String,val name:String,val quantity:Double,val unitCost:Double){
 val amount:Double get()=quantity*unitCost
}
@Composable
fun PurchaseWorkspace(api:LocalApi){
 val scope=rememberCoroutineScope()
 var products by remember{mutableStateOf(JSONArray())}
 var suppliers by remember{mutableStateOf(JSONArray())}
 var warehouses by remember{mutableStateOf(JSONArray())}
 var history by remember{mutableStateOf(JSONArray())}
 val basket=remember{mutableStateListOf<PurchaseLineUi>()}
 var loading by remember{mutableStateOf(true)}
 var busy by remember{mutableStateOf(false)}
 var error by remember{mutableStateOf("")}
 var refresh by remember{mutableIntStateOf(0)}
 var purchaseDialog by remember{mutableStateOf(false)}
 var supplierDialog by remember{mutableStateOf(false)}
 var supplierId by remember{mutableStateOf("")}
 var warehouseId by remember{mutableStateOf("")}
 var productId by remember{mutableStateOf("")}
 var quantity by remember{mutableStateOf("1")}
 var unitCost by remember{mutableStateOf("0")}
 var paid by remember{mutableStateOf("0")}
 var discount by remember{mutableStateOf("0")}
 var paymentMethod by remember{mutableStateOf("cash")}
 var supplierName by remember{mutableStateOf("")}
 var supplierPhone by remember{mutableStateOf("")}
 var supplierEmail by remember{mutableStateOf("")}
 var supplierMenu by remember{mutableStateOf(false)}
 var warehouseMenu by remember{mutableStateOf(false)}
 var productMenu by remember{mutableStateOf(false)}
 var methodMenu by remember{mutableStateOf(false)}
 val subtotal=basket.sumOf{it.amount}
 val total=subtotal-(discount.toDoubleOrNull()?:0.0)
 val paidValue=paid.toDoubleOrNull()?:-1.0

 suspend fun load(){
  loading=true
  try{
   val p=api.request("GET","/api/v1/products",authenticated=true)
   val s=api.request("GET","/api/v1/suppliers",authenticated=true)
   val w=api.request("GET","/api/v1/warehouses",authenticated=true)
   val h=api.request("GET","/api/v1/purchases",authenticated=true)
   listOf(p,s,w,h).forEach{check(it.ok){it.body.optString("message","تعذر تحميل بيانات المشتريات.")}}
   products=p.body.optJSONArray("items")?:JSONArray()
   suppliers=s.body.optJSONArray("items")?:JSONArray()
   warehouses=w.body.optJSONArray("items")?:JSONArray()
   history=h.body.optJSONArray("items")?:JSONArray()
   if(warehouseId.isBlank()&&warehouses.length()>0)warehouseId=warehouses.optJSONObject(0)?.optString("id").orEmpty()
   error=""
  }catch(e:Exception){error=e.message?:"تعذر تحميل المشتريات."}
  finally{loading=false}
 }
 LaunchedEffect(refresh){load()}
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
   Column(Modifier.weight(1f)){Text("المشتريات",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold);Text("استلام الموردين وتحديث المخزون",color=MaterialTheme.colorScheme.onSurfaceVariant)}
   TextButton(onClick={refresh++}){Text("تحديث")}
  }
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
   PurchaseMetric("الموردون",suppliers.length().toString(),Modifier.weight(1f))
   PurchaseMetric("الفواتير",history.length().toString(),Modifier.weight(1f))
  }
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
   OutlinedButton(onClick={supplierDialog=true},modifier=Modifier.weight(1f)){Text("إضافة مورد")}
   Button(onClick={purchaseDialog=true},enabled=!loading&&products.length()>0&&suppliers.length()>0&&warehouses.length()>0,modifier=Modifier.weight(1f)){Text("فاتورة شراء")}
  }
  if(loading)CircularProgressIndicator()
  else if(error.isNotBlank())TextButton(onClick={refresh++}){Text(error)}
  else if(history.length()==0)Text("لا توجد مشتريات مسجلة.",color=MaterialTheme.colorScheme.onSurfaceVariant)
  else{
   Text("سجل المشتريات",fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium)
   for(i in 0 until minOf(history.length(),60)){
    val item=history.optJSONObject(i)?:JSONObject()
    ElevatedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp)){
     Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
      Text(item.optString("purchaseNumber"),fontWeight=FontWeight.Bold)
      Text(item.optString("supplierName"),color=MaterialTheme.colorScheme.onSurfaceVariant)
      Text("الإجمالي: "+item.optString("totalAmount")+" ر.ي · المدفوع: "+item.optString("paidAmount")+" ر.ي")
     }
    }
   }
  }
 }
 if(supplierDialog)AlertDialog(
  onDismissRequest={if(!busy)supplierDialog=false},
  title={Text("إضافة مورد جديد")},
  text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
   OutlinedTextField(supplierName,{supplierName=it},label={Text("اسم المورد")},modifier=Modifier.fillMaxWidth())
   OutlinedTextField(supplierPhone,{supplierPhone=it},label={Text("الهاتف")},modifier=Modifier.fillMaxWidth())
   OutlinedTextField(supplierEmail,{supplierEmail=it},label={Text("البريد الإلكتروني")},modifier=Modifier.fillMaxWidth())
   if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
  }},
  confirmButton={Button(enabled=!busy&&supplierName.isNotBlank(),onClick={scope.launch{busy=true;try{
   val r=api.request("POST","/api/v1/suppliers",JSONObject().put("name",supplierName).put("phone",supplierPhone).put("email",supplierEmail),true)
   check(r.ok){r.body.optString("message","تعذر حفظ المورد.")}
   supplierDialog=false;supplierName="";supplierPhone="";supplierEmail="";refresh++
  }catch(e:Exception){error=e.message?:"تعذر حفظ المورد."}finally{busy=false}}}){Text("حفظ المورد")}},
  dismissButton={TextButton(onClick={if(!busy)supplierDialog=false}){Text("إلغاء")}}
 )
 if(purchaseDialog)AlertDialog(
  onDismissRequest={if(!busy)purchaseDialog=false},
  title={Text("استلام مشتريات متعددة الأصناف")},
  text={Column(Modifier.heightIn(max=560.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
   Box{
    OutlinedButton(onClick={supplierMenu=true},modifier=Modifier.fillMaxWidth()){
     Text((0 until suppliers.length()).mapNotNull{suppliers.optJSONObject(it)}.firstOrNull{it.optString("id")==supplierId}?.optString("name")?:"اختر المورد")
    }
    DropdownMenu(supplierMenu,{supplierMenu=false}){
     for(i in 0 until suppliers.length()){val item=suppliers.optJSONObject(i)?:continue;DropdownMenuItem(text={Text(item.optString("name"))},onClick={supplierId=item.optString("id");supplierMenu=false})}
    }
   }
   Box{
    OutlinedButton(onClick={warehouseMenu=true},modifier=Modifier.fillMaxWidth()){
     Text((0 until warehouses.length()).mapNotNull{warehouses.optJSONObject(it)}.firstOrNull{it.optString("id")==warehouseId}?.optString("name")?:"اختر المخزن")
    }
    DropdownMenu(warehouseMenu,{warehouseMenu=false}){
     for(i in 0 until warehouses.length()){val item=warehouses.optJSONObject(i)?:continue;DropdownMenuItem(text={Text(item.optString("name"))},onClick={warehouseId=item.optString("id");warehouseMenu=false})}
    }
   }
   Box{
    OutlinedButton(onClick={productMenu=true},modifier=Modifier.fillMaxWidth()){Text("اختر منتجاً")}
    DropdownMenu(productMenu,{productMenu=false}){
     for(i in 0 until products.length()){val item=products.optJSONObject(i)?:continue;DropdownMenuItem(text={Text(item.optString("name"))},onClick={productId=item.optString("id");unitCost=item.optString("costPrice","0");productMenu=false})}
    }
   }
   OutlinedTextField(quantity,{quantity=it},label={Text("الكمية")},modifier=Modifier.fillMaxWidth())
   OutlinedTextField(unitCost,{unitCost=it},label={Text("تكلفة الوحدة")},modifier=Modifier.fillMaxWidth())
   OutlinedButton(
    onClick={
     val p=(0 until products.length()).mapNotNull{products.optJSONObject(it)}.firstOrNull{it.optString("id")==productId}
     val q=quantity.toDoubleOrNull();val cost=unitCost.toDoubleOrNull()
     if(p!=null&&q!=null&&q>0&&cost!=null&&cost>=0){
      basket.add(PurchaseLineUi(productId,p.optString("name"),q,cost));productId="";quantity="1";unitCost="0"
     }
    },
    enabled=productId.isNotBlank()&&(quantity.toDoubleOrNull()?:0.0)>0&&(unitCost.toDoubleOrNull()?:-1.0)>=0,
    modifier=Modifier.fillMaxWidth()
   ){Text("إضافة الصنف")}
   basket.forEachIndexed{index,line->
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
     Column(Modifier.weight(1f)){Text(line.name,fontWeight=FontWeight.SemiBold);Text(line.quantity.toString()+" × "+line.unitCost+" = "+line.amount+" ر.ي")}
     TextButton(onClick={basket.removeAt(index)}){Text("حذف")}
    }
   }
   Text("المجموع قبل الخصم: "+subtotal+" ر.ي",fontWeight=FontWeight.Bold)
   OutlinedTextField(discount,{discount=it},label={Text("الخصم")},modifier=Modifier.fillMaxWidth())
   Text("الإجمالي: "+total+" ر.ي",fontWeight=FontWeight.Bold)
   OutlinedTextField(paid,{paid=it},label={Text("المبلغ المدفوع للمورد")},modifier=Modifier.fillMaxWidth())
   Box{
    OutlinedButton(onClick={methodMenu=true},modifier=Modifier.fillMaxWidth()){Text(when(paymentMethod){"cash"->"نقداً";"bank_transfer"->"تحويل بنكي";"card"->"بطاقة";else->"أخرى"})}
    DropdownMenu(methodMenu,{methodMenu=false}){
     listOf("cash" to "نقداً","bank_transfer" to "تحويل بنكي","card" to "بطاقة","other" to "أخرى").forEach{pair->DropdownMenuItem(text={Text(pair.second)},onClick={paymentMethod=pair.first;methodMenu=false})}
    }
   }
   if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
  }},
  confirmButton={Button(enabled=!busy&&supplierId.isNotBlank()&&warehouseId.isNotBlank()&&basket.isNotEmpty()&&(discount.toDoubleOrNull()?:-1.0)>=0&&total>0&&paidValue>=0&&paidValue<=total,onClick={
   scope.launch{busy=true;try{
    val body=JSONObject().put("supplierId",supplierId).put("warehouseId",warehouseId).put("paidAmount",paidValue).put("discountAmount",discount.toDouble()).put("paymentMethod",paymentMethod).put("idempotencyKey",UUID.randomUUID().toString()).put("items",JSONArray().apply{basket.forEach{line->put(JSONObject().put("productId",line.productId).put("quantity",line.quantity).put("unitCost",line.unitCost))}})
    val r=api.request("POST","/api/v1/purchases/receive",body,true)
    check(r.ok){r.body.optString("message","تعذر استلام المشتريات.")}
    basket.clear();supplierId="";paid="0";discount="0";purchaseDialog=false;refresh++
   }catch(e:Exception){error=e.message?:"تعذر تسجيل المشتريات."}finally{busy=false}}
  }){Text(if(busy)"جارٍ الاستلام..." else "تأكيد الاستلام")}},
  dismissButton={TextButton(onClick={if(!busy)purchaseDialog=false}){Text("إلغاء")}}
 )
}
@Composable private fun PurchaseMetric(title:String,value:String,modifier:Modifier=Modifier){
 ElevatedCard(modifier,shape=RoundedCornerShape(17.dp)){Column(Modifier.padding(13.dp)){Text(title,color=MaterialTheme.colorScheme.onSurfaceVariant);Text(value,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge)}}
}
