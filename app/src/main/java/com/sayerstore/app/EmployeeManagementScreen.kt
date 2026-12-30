package com.sayerstore.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.result.decodeList
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val staffRoles = listOf(
    "salesperson" to "بائع",
    "warehouse_keeper" to "أمين مخزن",
    "accountant" to "محاسب",
    "manager" to "مدير",
    "owner" to "مالك"
)

@Serializable
private data class StaffProfile(
    val id: String,
    val full_name: String? = null,
    val phone: String? = null,
    val role_code: String,
    val is_active: Boolean
)

@Serializable
private data class StaffEmployee(
    val id: String,
    val profile_id: String? = null,
    val employee_number: String? = null,
    val job_title: String? = null,
    val is_active: Boolean
)

@Serializable
private data class StaffPermission(
    val role_code: String,
    val permission_code: String
)

@Serializable
private data class PermissionCatalog(
    val code: String,
    val name_ar: String,
    val description: String? = null
)

private data class StaffRow(val profile: StaffProfile, val employee: StaffEmployee?)

@Composable
fun EmployeeManagementScreen(onLogout: () -> Unit) {
    val scope = rememberCoroutineScope()
    val staff = remember { mutableStateListOf<StaffRow>() }
    val rolePermissions = remember { mutableStateListOf<StaffPermission>() }
    val permissionCatalog = remember { mutableStateListOf<PermissionCatalog>() }
    val selectedPermissions = remember { mutableStateListOf<String>() }
    var email by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var jobTitle by remember { mutableStateOf("") }
    var employeeNumber by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf("salesperson") }
    var permissionRole by remember { mutableStateOf("salesperson") }
    var busy by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var adminAccess by remember { mutableStateOf(false) }
    var ownerAccess by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        loading = true
        try {
            val profiles = SupabaseProvider.client.from("profiles").select().decodeList<StaffProfile>()
            val currentUserId = SupabaseProvider.client.auth.currentUserOrNull()?.id
            val currentProfile = profiles.firstOrNull { it.id == currentUserId }
            adminAccess = currentProfile != null && currentProfile.is_active &&
                currentProfile.role_code in listOf("owner", "manager")
            ownerAccess = currentProfile != null && currentProfile.is_active &&
                currentProfile.role_code == "owner"
            if (!adminAccess) {
                staff.clear()
                rolePermissions.clear()
                return
            }
            val employees = SupabaseProvider.client.from("employees").select().decodeList<StaffEmployee>()
            val employeeByProfile = employees.mapNotNull { row -> row.profile_id?.let { it to row } }.toMap()
            staff.clear()
            profiles.sortedBy { it.full_name ?: "" }.forEach { profile ->
                staff.add(StaffRow(profile, employeeByProfile[profile.id]))
            }
            rolePermissions.clear()
            rolePermissions.addAll(
                SupabaseProvider.client.from("role_permissions").select().decodeList<StaffPermission>()
            )
            permissionCatalog.clear()
            permissionCatalog.addAll(
                SupabaseProvider.client.from("permissions").select().decodeList<PermissionCatalog>()
            )
            selectedPermissions.clear()
            selectedPermissions.addAll(rolePermissions.filter { it.role_code == permissionRole }.map { it.permission_code })
        } catch (error: Exception) {
            message = error.message ?: "تعذر تحميل بيانات الموظفين."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    if (loading && !adminAccess) {
        Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
            CircularProgressIndicator()
        }
        return
    }
    if (!adminAccess) {
        Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("لا تملك صلاحية إدارة الموظفين.")
            OutlinedButton(onClick = onLogout) { Text("تسجيل الخروج") }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("SAYER STORE", style = MaterialTheme.typography.titleLarge)
                Text("إدارة الموظفين والصلاحيات", style = MaterialTheme.typography.titleMedium)
            }
            OutlinedButton(onClick = onLogout) { Text("خروج") }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("دعوة موظف جديد", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(email, { email = it }, label = { Text("البريد الإلكتروني") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(fullName, { fullName = it }, label = { Text("اسم الموظف") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(phone, { phone = it }, label = { Text("رقم الهاتف (اختياري)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(jobTitle, { jobTitle = it }, label = { Text("المسمى الوظيفي") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(employeeNumber, { employeeNumber = it }, label = { Text("الرقم الوظيفي (اختياري)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Text("الدور الوظيفي")
                staffRoles.filter { it.first != "owner" && (ownerAccess || it.first != "manager") }.forEach { (code, label) ->
                    OutlinedButton(onClick = { selectedRole = code }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (selectedRole == code) "✓ $label" else label)
                    }
                }
                Button(
                    onClick = {
                        message = null
                        scope.launch {
                            busy = true
                            try {
                                require(email.contains("@")) { "أدخل بريداً إلكترونياً صحيحاً." }
                                require(fullName.isNotBlank()) { "أدخل اسم الموظف." }
                                SupabaseProvider.client.functions.invoke(
                                    function = "employee-admin",
                                    body = buildJsonObject {
                                        put("action", "invite")
                                        put("email", email.trim())
                                        put("full_name", fullName.trim())
                                        put("phone", phone.trim())
                                        put("job_title", jobTitle.trim())
                                        put("employee_number", employeeNumber.trim())
                                        put("role_code", selectedRole)
                                    }
                                )
                                message = "تم إرسال دعوة الموظف إلى البريد الإلكتروني."
                                email = ""; fullName = ""; phone = ""; jobTitle = ""; employeeNumber = ""
                                reload()
                            } catch (error: Exception) {
                                message = error.message ?: "تعذر إرسال الدعوة."
                            } finally { busy = false }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy
                ) { Text(if (busy) "جارٍ الإرسال..." else "إرسال الدعوة") }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("صلاحيات الأدوار", style = MaterialTheme.typography.titleMedium)
                staffRoles.forEach { (code, label) ->
                    OutlinedButton(onClick = { permissionRole = code }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (permissionRole == code) "✓ $label" else label)
                    }
                }
                rolePermissions.filter { it.role_code == permissionRole }.forEach {
                    Text("• \${it.permission_code}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        Text("قائمة الموظفين", style = MaterialTheme.typography.titleMedium)
        if (loading) CircularProgressIndicator()
        else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(staff, key = { it.profile.id }) { row ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(row.profile.full_name ?: "موظف بدون اسم", style = MaterialTheme.typography.titleSmall)
                            Text("الدور: \${staffRoles.firstOrNull { it.first == row.profile.role_code }?.second ?: row.profile.role_code}")
                            Text("الهاتف: \${row.profile.phone ?: "—"}")
                            Text("المسمى: \${row.employee?.job_title ?: "—"}")
                            Text(if (row.profile.is_active) "الحالة: نشط" else "الحالة: موقوف")
                            Text("تغيير الدور")
                            staffRoles.filter { it.first != "owner" && it.first != row.profile.role_code && (ownerAccess || it.first != "manager") }.forEach { (nextRole, nextLabel) ->
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            message = null
                                            try {
                                                SupabaseProvider.client.functions.invoke(
                                                    function = "employee-admin",
                                                    body = buildJsonObject {
                                                        put("action", "update")
                                                        put("profile_id", row.profile.id)
                                                        put("role_code", nextRole)
                                                    }
                                                )
                                                reload()
                                                message = "تم تحديث دور الموظف."
                                            } catch (error: Exception) {
                                                message = error.message ?: "تعذر تغيير الدور."
                                            } finally { busy = false }
                                        }
                                    }
                                ) { Text("تعيين: $nextLabel") }
                            }
                            if (row.profile.role_code != "owner" && row.profile.role_code != "pending") {
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            message = null
                                            try {
                                                SupabaseProvider.client.functions.invoke(
                                                    function = "employee-admin",
                                                    body = buildJsonObject {
                                                        put("action", "set_active")
                                                        put("profile_id", row.profile.id)
                                                        put("is_active", !row.profile.is_active)
                                                    }
                                                )
                                                reload()
                                                message = "تم تحديث حالة الموظف."
                                            } catch (error: Exception) {
                                                message = error.message ?: "تعذر تحديث حالة الموظف."
                                            } finally { busy = false }
                                        }
                                    }
                                ) { Text(if (row.profile.is_active) "إيقاف الموظف" else "تفعيل الموظف") }
                            }
                        }
                    }
                }
            }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}
