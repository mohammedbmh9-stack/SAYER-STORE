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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.sayerstore.local.data.LocalApi
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val employeeRoles = listOf(
    "SALES" to "مبيعات",
    "WAREHOUSE" to "مخازن",
    "ACCOUNTANT" to "محاسب",
    "CUSTOMER" to "عميل",
    "ADMIN" to "مدير"
)

private fun employeeRoleLabel(role: String): String = employeeRoles.firstOrNull { it.first == role }?.second ?: role

@Composable
fun EmployeesWorkspace(api:LocalApi) {
    val scope=rememberCoroutineScope()
    var employees by remember{mutableStateOf(JSONArray())}
    var loading by remember{mutableStateOf(true)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var refresh by remember{mutableIntStateOf(0)}
    var showDialog by remember{mutableStateOf(false)}
    var fullName by remember{mutableStateOf("")}
    var email by remember{mutableStateOf("")}
    var username by remember{mutableStateOf("")}
    var phone by remember{mutableStateOf("")}
    var employeeCode by remember{mutableStateOf("")}
    var jobTitle by remember{mutableStateOf("")}
    var password by remember{mutableStateOf("")}
    var role by remember{mutableStateOf("SALES")}
    var roleMenu by remember{mutableStateOf(false)}
    var expandedEmployeeId by remember{mutableStateOf("")}

    LaunchedEffect(refresh) {
        loading=true
        try {
            val response=api.request("GET","/api/v1/employees",authenticated=true)
            check(response.ok){response.body.optString("message","تعذر تحميل الموظفين.")}
            employees=response.body.optJSONArray("items")?:JSONArray()
            error=""
        } catch(e:Exception) { error=e.message?:"تعذر تحميل الموظفين." }
        finally { loading=false }
    }

    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("الموظفون والصلاحيات",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                Text("إضافة الحسابات وإدارة الأدوار وحالة التفعيل",color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick={refresh++}) { Text("تحديث") }
        }
        Button(onClick={showDialog=true},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp)) { Text("إضافة موظف") }
        if(error.isNotBlank() && !loading) Text(error,color=MaterialTheme.colorScheme.error)
        when {
            loading -> CircularProgressIndicator()
            employees.length()==0 -> Text("لا يوجد موظفون بعد.",color=MaterialTheme.colorScheme.onSurfaceVariant)
            else -> LazyColumn(Modifier.heightIn(max=600.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                items(employees.length()) { index ->
                    val employee=employees.optJSONObject(index)?:JSONObject()
                    val employeeId=employee.optString("userId")
                    val employeeRole=employee.optString("role")
                    val active=employee.optBoolean("active")
                    ElevatedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Text(employee.optString("fullName"),fontWeight=FontWeight.Bold)
                            Text(employee.optString("email")+" · "+employeeRoleLabel(employeeRole),color=MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(employee.optString("employeeCode")+" · "+employee.optString("jobTitle"),style=MaterialTheme.typography.bodySmall)
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                                Text(if(active)"الحساب نشط" else "الحساب موقوف",color=if(active)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                                TextButton(
                                    enabled=!busy && employeeId.isNotBlank(),
                                    onClick={
                                        scope.launch {
                                            busy=true
                                            try {
                                                val response=api.request(
                                                    "PATCH","/api/v1/employees/$employeeId/status",
                                                    JSONObject().put("active",!active),true
                                                )
                                                check(response.ok){response.body.optString("message","تعذر تحديث حالة الموظف.")}
                                                error=""
                                                refresh++
                                            } catch(e:Exception) { error=e.message?:"تعذر تحديث حالة الموظف." }
                                            finally { busy=false }
                                        }
                                    }
                                ) { Text(if(active)"إيقاف الحساب" else "إعادة التفعيل") }
                            }
                            Box {
                                OutlinedButton(
                                    enabled=!busy && employeeId.isNotBlank(),
                                    onClick={expandedEmployeeId=if(expandedEmployeeId==employeeId)"" else employeeId}
                                ) { Text("تغيير الدور: "+employeeRoleLabel(employeeRole)) }
                                DropdownMenu(
                                    expanded=expandedEmployeeId==employeeId,
                                    onDismissRequest={expandedEmployeeId=""}
                                ) {
                                    employeeRoles.forEach { option ->
                                        DropdownMenuItem(
                                            text={Text(option.second)},
                                            enabled=option.first!=employeeRole && !busy,
                                            onClick={
                                                expandedEmployeeId=""
                                                scope.launch {
                                                    busy=true
                                                    try {
                                                        val response=api.request(
                                                            "PATCH","/api/v1/employees/$employeeId/role",
                                                            JSONObject().put("role",option.first),true
                                                        )
                                                        check(response.ok){response.body.optString("message","تعذر تغيير دور الموظف.")}
                                                        error=""
                                                        refresh++
                                                    } catch(e:Exception) { error=e.message?:"تعذر تغيير دور الموظف." }
                                                    finally { busy=false }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if(showDialog) AlertDialog(
        onDismissRequest={if(!busy)showDialog=false},
        title={Text("إضافة موظف")},
        text={
            Column(Modifier.heightIn(max=560.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                OutlinedTextField(fullName,{fullName=it},label={Text("الاسم الكامل")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(email,{email=it},label={Text("البريد الإلكتروني")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(username,{username=it},label={Text("اسم المستخدم (اختياري)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(phone,{phone=it},label={Text("الهاتف")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(employeeCode,{employeeCode=it},label={Text("الرقم الوظيفي")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(jobTitle,{jobTitle=it},label={Text("المسمى الوظيفي")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(password,{password=it},label={Text("كلمة المرور (12 حرفاً على الأقل)")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
                Box {
                    OutlinedButton(onClick={roleMenu=true},modifier=Modifier.fillMaxWidth()) {
                        Text(employeeRoleLabel(role))
                    }
                    DropdownMenu(expanded=roleMenu,onDismissRequest={roleMenu=false}) {
                        employeeRoles.forEach { option ->
                            DropdownMenuItem(text={Text(option.second)},onClick={role=option.first;roleMenu=false})
                        }
                    }
                }
                if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
            }
        },
        confirmButton={
            Button(
                enabled=!busy&&fullName.isNotBlank()&&email.isNotBlank()&&employeeCode.isNotBlank()&&password.length>=12,
                onClick={
                    scope.launch {
                        busy=true
                        try {
                            val body=JSONObject()
                                .put("fullName",fullName)
                                .put("email",email)
                                .put("username",if(username.isBlank())JSONObject.NULL else username)
                                .put("phone",phone)
                                .put("employeeCode",employeeCode)
                                .put("jobTitle",jobTitle)
                                .put("password",password)
                                .put("role",role)
                            val response=api.request("POST","/api/v1/employees",body,true)
                            check(response.ok){response.body.optString("message","تعذر إنشاء الموظف.")}
                            showDialog=false
                            fullName="";email="";username="";phone="";employeeCode="";jobTitle="";password="";role="SALES"
                            error=""
                            refresh++
                        } catch(e:Exception) { error=e.message?:"تعذر إنشاء الموظف." }
                        finally { busy=false }
                    }
                }
            ) { Text(if(busy)"جارٍ التنفيذ..." else "حفظ الموظف") }
        },
        dismissButton={TextButton(onClick={if(!busy)showDialog=false}){Text("إلغاء")}}
    )
}
