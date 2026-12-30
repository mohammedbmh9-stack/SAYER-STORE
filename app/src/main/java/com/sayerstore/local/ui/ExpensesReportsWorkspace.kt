package com.sayerstore.local.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import java.time.LocalDate
import java.util.UUID

@Composable
fun ExpensesWorkspace(api:LocalApi) {
    val scope=rememberCoroutineScope()
    var expenses by remember{mutableStateOf(JSONArray())}
    var accounts by remember{mutableStateOf(JSONArray())}
    var loading by remember{mutableStateOf(true)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var refresh by remember{mutableIntStateOf(0)}
    var dialog by remember{mutableStateOf(false)}
    var accountCode by remember{mutableStateOf("")}
    var amount by remember{mutableStateOf("")}
    var description by remember{mutableStateOf("")}
    var date by remember{mutableStateOf(LocalDate.now().toString())}
    var method by remember{mutableStateOf("cash")}
    var accountMenu by remember{mutableStateOf(false)}
    var methodMenu by remember{mutableStateOf(false)}

    LaunchedEffect(refresh) {
        loading=true
        try {
            val a=api.request("GET","/api/v1/accounts/expenses",authenticated=true)
            val e=api.request("GET","/api/v1/expenses",authenticated=true)
            check(a.ok){a.body.optString("message","تعذر تحميل حسابات المصروفات.")}
            check(e.ok){e.body.optString("message","تعذر تحميل المصروفات.")}
            accounts=a.body.optJSONArray("items")?:JSONArray()
            expenses=e.body.optJSONArray("items")?:JSONArray()
            if(accountCode.isBlank()&&accounts.length()>0)accountCode=accounts.optJSONObject(0)?.optString("code").orEmpty()
            error=""
        } catch(ex:Exception) { error=ex.message?:"تعذر تحميل المصروفات." }
        finally { loading=false }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("المصروفات",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                Text("كل مصروف يُسجل بقيد محاسبي متوازن",color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick={refresh++}){Text("تحديث")}
        }
        Button(onClick={dialog=true},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp)){Text("إضافة مصروف")}
        if(loading) CircularProgressIndicator()
        else if(error.isNotBlank()) TextButton(onClick={refresh++}){Text(error)}
        else if(expenses.length()==0) Text("لا توجد مصروفات مسجلة.")
        else LazyColumn(Modifier.heightIn(max=600.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(expenses.length()) { i ->
                val item=expenses.optJSONObject(i)?:JSONObject()
                ElevatedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text(item.optString("expenseNumber"),fontWeight=FontWeight.Bold)
                        Text(item.optString("accountName"),color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(item.optString("description"))
                        Text(item.optString("amount")+" ر.ي · "+item.optString("expenseDate"))
                    }
                }
            }
        }
    }

    if(dialog) AlertDialog(
        onDismissRequest={if(!busy)dialog=false},
        title={Text("تسجيل مصروف")},
        text={
            Column(Modifier.heightIn(max=520.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick={accountMenu=true},modifier=Modifier.fillMaxWidth()) {
                        val a=(0 until accounts.length()).mapNotNull{accounts.optJSONObject(it)}.firstOrNull{it.optString("code")==accountCode}
                        Text(a?.optString("name")?:"اختر حساب المصروف")
                    }
                    DropdownMenu(accountMenu,{accountMenu=false}) {
                        for(i in 0 until accounts.length()) {
                            val a=accounts.optJSONObject(i)?:continue
                            DropdownMenuItem(text={Text(a.optString("code")+" · "+a.optString("name"))},onClick={accountCode=a.optString("code");accountMenu=false})
                        }
                    }
                }
                OutlinedTextField(amount,{amount=it},label={Text("المبلغ")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                OutlinedTextField(description,{description=it},label={Text("وصف المصروف")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(date,{date=it},label={Text("التاريخ YYYY-MM-DD")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                Box {
                    OutlinedButton(onClick={methodMenu=true},modifier=Modifier.fillMaxWidth()){Text(when(method){"cash"->"نقداً";"bank_transfer"->"تحويل بنكي";"card"->"بطاقة";else->"أخرى"})}
                    DropdownMenu(methodMenu,{methodMenu=false}) {
                        listOf("cash" to "نقداً","bank_transfer" to "تحويل بنكي","card" to "بطاقة","other" to "أخرى").forEach{p->DropdownMenuItem(text={Text(p.second)},onClick={method=p.first;methodMenu=false})}
                    }
                }
                if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
            }
        },
        confirmButton={
            Button(
                enabled=!busy&&accountCode.isNotBlank()&&(amount.toDoubleOrNull()?:0.0)>0&&description.isNotBlank()&&runCatching{LocalDate.parse(date)}.isSuccess,
                onClick={
                    scope.launch{
                        busy=true
                        try{
                            val body=JSONObject().put("expenseCode",accountCode).put("amount",amount.toDouble()).put("description",description).put("expenseDate",date).put("paymentMethod",method).put("idempotencyKey",UUID.randomUUID().toString())
                            val response=api.request("POST","/api/v1/expenses",body,true)
                            check(response.ok){response.body.optString("message","تعذر حفظ المصروف.")}
                            dialog=false;amount="";description="";refresh++
                        }catch(ex:Exception){error=ex.message?:"تعذر حفظ المصروف."}
                        finally{busy=false}
                    }
                }
            ){Text(if(busy)"جارٍ التسجيل..." else "اعتماد المصروف")}
        },
        dismissButton={TextButton(onClick={if(!busy)dialog=false}){Text("إلغاء")}}
    )
}

@Composable
fun ReportsWorkspace(api:LocalApi) {
    var data by remember{mutableStateOf(JSONObject())}
    var error by remember{mutableStateOf("")}
    var loading by remember{mutableStateOf(true)}
    var refresh by remember{mutableIntStateOf(0)}
    var from by remember{mutableStateOf(LocalDate.now().withDayOfMonth(1).toString())}
    var to by remember{mutableStateOf(LocalDate.now().toString())}
    LaunchedEffect(refresh) {
        loading=true
        try {
            val response=api.request("GET","/api/v1/reports/summary?from=$from&to=$to",authenticated=true)
            check(response.ok){response.body.optString("message","تعذر تحميل التقرير.")}
            data=response.body;error=""
        }catch(ex:Exception){error=ex.message?:"تعذر تحميل التقرير."}
        finally{loading=false}
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("التقارير المالية",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
        OutlinedTextField(from,{from=it},label={Text("من تاريخ YYYY-MM-DD")},modifier=Modifier.fillMaxWidth(),singleLine=true)
        OutlinedTextField(to,{to=it},label={Text("إلى تاريخ YYYY-MM-DD")},modifier=Modifier.fillMaxWidth(),singleLine=true)
        Button(onClick={refresh++},modifier=Modifier.fillMaxWidth()){Text("تحديث التقرير")}
        if(loading)CircularProgressIndicator()
        else if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        else {
            ReportMetric("إجمالي الإيرادات",data.optString("revenue")+" ر.ي")
            ReportMetric("المبالغ المحصلة",data.optString("collected")+" ر.ي")
            ReportMetric("المستحقات",data.optString("receivables")+" ر.ي")
            ReportMetric("تكلفة البضاعة المباعة",data.optString("cogs")+" ر.ي")
            ReportMetric("مجمل الربح",data.optString("grossProfit")+" ر.ي")
            ReportMetric("مصروفات التشغيل",data.optString("operatingExpenses")+" ر.ي")
            ReportMetric("صافي الربح",data.optString("netProfit")+" ر.ي")
            ReportMetric("قيمة المشتريات",data.optString("purchasesTotal")+" ر.ي")
            ReportMetric("عدد المبيعات",data.optString("salesCount"))
            ReportMetric("عدد المشتريات",data.optString("purchaseCount"))
            Text("الفترة: "+data.optString("from")+" — "+data.optString("to"),color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
@Composable private fun ReportMetric(title:String,value:String){
    ElevatedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(15.dp),horizontalArrangement=Arrangement.SpaceBetween) {
            Text(title,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value,fontWeight=FontWeight.Bold)
        }
    }
}
