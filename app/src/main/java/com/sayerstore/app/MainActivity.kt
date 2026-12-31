package com.sayerstore.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.sayerstore.app.data.sync.StoreSyncScheduler
import com.sayerstore.app.ui.components.BmhBrandLockup
import com.sayerstore.app.ui.theme.SayerStoreTheme
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private enum class AccessType(val title: String) {
    OWNER("المالك / المدير"),
    STAFF("الموظف"),
    CUSTOMER("العميل")
}

private fun friendlyAuthError(error: Throwable): String {
    val raw = error.message.orEmpty()
    val normalized = raw.lowercase()
    return when {
        "invalid_credentials" in normalized || "invalid login credentials" in normalized ->
            "بيانات الدخول غير صحيحة. تحقق من البريد الإلكتروني وكلمة المرور."
        "over_email_send_rate_limit" in normalized || "rate limit" in normalized ->
            "تم تجاوز الحد المؤقت لإرسال الرسائل. انتظر قليلاً ثم أعد المحاولة."
        "email_not_confirmed" in normalized ->
            "يرجى تأكيد بريدك الإلكتروني قبل تسجيل الدخول."
        "network" in normalized || "timeout" in normalized || "connection" in normalized ->
            "تعذر الاتصال بالخدمة. تحقق من الإنترنت ثم أعد المحاولة."
        "user not found" in normalized ->
            "لا يوجد حساب مرتبط بهذا البريد الإلكتروني. تحقق من البريد أو أنشئ الحساب."
        "too many requests" in normalized ->
            "محاولات كثيرة خلال وقت قصير. انتظر قليلاً ثم أعد المحاولة."
        else ->
            "تعذر إكمال العملية حالياً. لم نتمكن من تسجيل الدخول. تحقق من البيانات أو أعد تعيين كلمة المرور."
    }
}

@Serializable
private data class LoginProfile(
    val id: String,
    val full_name: String? = null,
    val role_code: String,
    val is_active: Boolean
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SayerStoreTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        AuthenticationGate()
                    }
                }
            }
        }
        // Never let background sync initialization delay or prevent the first UI frame.
        window.decorView.post {
            runCatching { StoreSyncScheduler.enqueue(applicationContext) }
        }
    }
}

@Composable
private fun AuthenticationGate() {
    val scope = rememberCoroutineScope()
    var accessType by remember { mutableStateOf(AccessType.OWNER) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var fullName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var creatingAccount by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var signedIn by remember { mutableStateOf(false) }
    var guestMode by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }

    fun showMessage(value: String, isError: Boolean = false) {
        message = value
        messageIsError = isError
    }

    if (guestMode) {
        CustomerPortalScreen(onLogout = { guestMode = false; accessType = AccessType.OWNER; message = null }, isGuest = true)
        return
    }

    if (signedIn) {
        StoreApplication(onLogout = {
            scope.launch {
                busy = true
                runCatching { SupabaseProvider.client.auth.signOut() }
                signedIn = false
                password = ""
                busy = false
            }
        })
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        Color(0xFF0A203B),
                        MaterialTheme.colorScheme.background
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
                )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    BmhBrandLockup()
                    Text("SAYER STORE", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface)
                    Text("إدارة متجرك والتسوق من مكان واحد", style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))

        AccessType.values().forEach { type ->
            if (type == accessType) {
                Button(onClick = { }, modifier = Modifier.fillMaxWidth(), enabled = false) {
                    Text(type.title)
                }
            } else {
                OutlinedButton(onClick = {
                    accessType = type
                    creatingAccount = false
                    message = null
                }, modifier = Modifier.fillMaxWidth()) { Text(type.title) }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            when (accessType) {
                AccessType.OWNER -> "دخول مالك المتجر أو المدير"
                AccessType.STAFF -> "دخول الموظفين بحساباتهم وصلاحياتهم"
                AccessType.CUSTOMER -> "دخول العميل أو إنشاء حساب عميل"
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )

        if (creatingAccount && accessType != AccessType.STAFF) {
            OutlinedTextField(
                value = fullName, onValueChange = { fullName = it },
                modifier = Modifier.fillMaxWidth(), label = { Text("الاسم الكامل") }, singleLine = true
            )
            if (accessType == AccessType.CUSTOMER) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = phone, onValueChange = { phone = it },
                    modifier = Modifier.fillMaxWidth(), label = { Text("رقم الهاتف (اختياري)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = email, onValueChange = { email = it.trim() },
            modifier = Modifier.fillMaxWidth(), label = { Text("البريد الإلكتروني") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = password, onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth(), label = { Text("كلمة المرور") },
            singleLine = true, visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = { showPassword = !showPassword }) {
                Text(if (showPassword) "إخفاء كلمة المرور" else "إظهار كلمة المرور")
            }
        }

        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                message = null
                scope.launch {
                    busy = true
                    try {
                        require(BuildConfig.SUPABASE_URL.startsWith("https://")) { "إعداد الاتصال السحابي غير صحيح." }
                        require(email.contains("@") && email.length <= 254) { "أدخل بريداً إلكترونياً صحيحاً." }
                        require(password.length >= 8) { "كلمة المرور يجب ألا تقل عن 8 أحرف." }
                        val client = SupabaseProvider.client
                        if (creatingAccount) {
                            require(accessType != AccessType.STAFF) { "إنشاء حساب الموظف يتم بدعوة من إدارة المتجر." }
                            require(fullName.trim().length >= 2) { "أدخل الاسم الكامل." }
                            client.auth.signUpWith(Email) {
                                this.email = email
                                this.password = password
                                data = buildJsonObject { put("full_name", fullName.trim()) }
                            }
                            val sessionAvailable = client.auth.currentUserOrNull() != null
                            if (sessionAvailable) {
                                if (accessType == AccessType.OWNER) {
                                    client.postgrest.rpc("claim_first_store_owner", buildJsonObject {
                                        put("p_full_name", fullName.trim())
                                    })
                                    showMessage("تم إنشاء حساب مالك المتجر. مرحباً بك.")
                                } else {
                                    client.postgrest.rpc("register_customer_account", buildJsonObject {
                                        put("p_full_name", fullName.trim())
                                        put("p_phone", phone.trim())
                                    })
                                    showMessage("تم إنشاء حساب العميل بنجاح.")
                                }
                                signedIn = true
                            } else {
                                showMessage("تم إنشاء الحساب. تحقق من بريدك الإلكتروني لتفعيل الحساب، ثم ارجع وسجّل الدخول.")
                                creatingAccount = false
                            }
                        } else {
                            client.auth.signInWith(Email) {
                                this.email = email
                                this.password = password
                            }
                            val userId = client.auth.currentUserOrNull()?.id
                                ?: throw IllegalStateException("تعذر التحقق من جلسة الدخول.")
                            val profile = client.from("profiles").select()
                                .decodeList<LoginProfile>().firstOrNull { it.id == userId }
                                ?: throw IllegalStateException("لم يتم العثور على ملف الحساب.")
                            when (accessType) {
                                AccessType.OWNER -> {
                                    if (profile.role_code == "pending") {
                                        client.postgrest.rpc("claim_first_store_owner", buildJsonObject {
                                            put("p_full_name", profile.full_name ?: fullName.trim())
                                        })
                                    } else {
                                        require(profile.role_code in listOf("owner", "manager")) {
                                            "هذا الحساب ليس حساب مالك أو مدير."
                                        }
                                    }
                                }
                                AccessType.STAFF -> require(profile.role_code in listOf(
                                    "accountant", "warehouse_keeper", "salesperson"
                                )) { "هذا الحساب ليس حساب موظف. استخدم بوابة المالك أو المدير إذا كان حسابك إدارياً." }
                                AccessType.CUSTOMER -> {
                                    if (profile.role_code == "pending") {
                                        require(fullName.trim().length >= 2) { "أدخل اسمك لإكمال تسجيل حساب العميل." }
                                        client.postgrest.rpc("register_customer_account", buildJsonObject {
                                            put("p_full_name", fullName.trim())
                                            put("p_phone", phone.trim())
                                        })
                                    } else {
                                        require(profile.role_code == "customer") { "هذا الحساب ليس حساب عميل." }
                                    }
                                }
                            }
                            require(profile.is_active || profile.role_code == "pending") {
                                "الحساب غير مفعّل. تواصل مع مالك المتجر."
                            }
                            signedIn = true
                        }
                    } catch (error: Exception) {
                        runCatching { SupabaseProvider.client.auth.signOut() }
                        showMessage(friendlyAuthError(error), true)
                    } finally {
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy
        ) {
            if (busy) CircularProgressIndicator()
            else Text(if (creatingAccount) "إنشاء الحساب" else "تسجيل الدخول")
        }

        if (accessType != AccessType.STAFF) {
            TextButton(
                enabled = !busy,
                onClick = {
                    creatingAccount = !creatingAccount
                    message = null
                }
            ) {
                Text(if (creatingAccount) "لدي حساب بالفعل — تسجيل الدخول" else "إنشاء حساب جديد")
            }
        }

        OutlinedButton(
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            onClick = { guestMode = true; message = null }
        ) { Text("تصفح المتجر كضيف") }

        TextButton(
            enabled = !busy,
            onClick = {
                message = null
                scope.launch {
                    busy = true
                    try {
                        require(email.contains("@")) { "أدخل بريدك الإلكتروني أولاً." }
                        SupabaseProvider.client.auth.resetPasswordForEmail(email)
                        showMessage("إذا كان البريد مسجلاً، ستصلك رسالة إعادة تعيين كلمة المرور.")
                    } catch (error: Exception) {
                        showMessage(friendlyAuthError(error), true)
                    } finally { busy = false }
                }
            }
        ) { Text("نسيت كلمة المرور؟") }

                    message?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            it,
                            color = if (messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}
