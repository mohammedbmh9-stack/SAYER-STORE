package com.sayerstore.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sayerstore.app.ui.theme.SayerStoreTheme
import io.github.jan.supabase.auth.providers.builtin.Email
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SayerStoreTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        StaffAuthenticationScreen()
                    }
                }
            }
        }
    }
}

@Composable
private fun StaffAuthenticationScreen() {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var signedIn by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    if (signedIn) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("SAYER STORE", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text("تم تسجيل الدخول بنجاح.")
            Text("واجهة النظام ستُربط بوحدات المتجر في المرحلة التالية.")
            Spacer(Modifier.height(20.dp))
            OutlinedButton(onClick = {
                scope.launch {
                    busy = true
                    runCatching { SupabaseProvider.client.auth.signOut() }
                    signedIn = false
                    busy = false
                }
            }, enabled = !busy) { Text("تسجيل الخروج") }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("SAYER STORE", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text("دخول الموظفين", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(
            value = email,
            onValueChange = { email = it.trim() },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("البريد الإلكتروني") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("كلمة المرور") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                message = null
                scope.launch {
                    busy = true
                    try {
                        require(BuildConfig.SUPABASE_URL.isNotBlank()) { "إعداد رابط Supabase غير مكتمل." }
                        require(BuildConfig.SUPABASE_PUBLISHABLE_KEY.isNotBlank()) { "مفتاح Supabase غير مضبوط." }
                        require(email.contains("@")) { "أدخل بريداً إلكترونياً صحيحاً." }
                        require(password.isNotBlank()) { "أدخل كلمة المرور." }
                        SupabaseProvider.client.auth.signInWith(Email) {
                            this.email = email
                            this.password = password
                        }
                        signedIn = true
                    } catch (error: Exception) {
                        message = error.message ?: "تعذر تسجيل الدخول. تحقق من البيانات والاتصال."
                    } finally {
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy
        ) {
            if (busy) CircularProgressIndicator()
            else Text("تسجيل الدخول")
        }
        TextButton(
            onClick = {
                message = null
                scope.launch {
                    busy = true
                    try {
                        require(email.contains("@")) { "أدخل بريدك الإلكتروني أولاً." }
                        SupabaseProvider.client.auth.resetPasswordForEmail(email)
                        message = "إذا كان البريد مسجلاً، ستصلك رسالة إعادة تعيين كلمة المرور."
                    } catch (error: Exception) {
                        message = error.message ?: "تعذر إرسال طلب إعادة التعيين."
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy
        ) { Text("نسيت كلمة المرور؟") }

        message?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}
