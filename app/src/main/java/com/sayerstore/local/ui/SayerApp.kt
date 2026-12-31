package com.sayerstore.local.ui
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sayerstore.local.data.LocalApi
import com.sayerstore.local.data.ServerSettings
import com.sayerstore.local.data.StoreCache
import com.sayerstore.local.ui.ProductsWorkspace
import com.sayerstore.local.ui.CategoriesWorkspace
import com.sayerstore.local.ui.CustomersWorkspace
import com.sayerstore.local.ui.InventoryWorkspace
import kotlinx.coroutines.launch
import org.json.JSONObject

private enum class Stage { CONNECT, STOREFRONT, SETUP, IDENTITY, LOGIN, HOME }
private enum class Section(val title:String) {
 HOME("الرئيسية"), PRODUCTS("المنتجات"), SALES("المبيعات"), PURCHASES("المشتريات"), SUPPLIERS("الموردون"), CATEGORIES("الأقسام"), INVENTORY("المخزون"),
 CUSTOMERS("العملاء"), ORDERS("الطلبات"), PAYMENTS("المدفوعات"), ACCOUNTING("المحاسبة"),
 REPORTS("التقارير"), STAFF("الموظفون"), SETTINGS("إعدادات المتجر")
}
@Composable fun SayerApp() {
 val context=LocalContext.current
 val settings=remember{ServerSettings(context)}
 val api=remember{LocalApi(settings)}
 val scope= rememberCoroutineScope()
 var stage by remember{mutableStateOf(Stage.CONNECT)}
 var section by remember{mutableStateOf(Section.HOME)}
 var serverUrl by remember{mutableStateOf("")}
 var fullName by remember{mutableStateOf("")}
 var email by remember{mutableStateOf("")}
 var password by remember{mutableStateOf("")}
 var bootstrap by remember{mutableStateOf("")}
 var displayName by remember{mutableStateOf("مالك المتجر")}
 var identityRequired by remember{mutableStateOf(true)}
 var ownerRequired by remember{mutableStateOf(true)}
 var storeName by remember{mutableStateOf("SAYER STORE")}
 var storePhone by remember{mutableStateOf("")}
 var storeAddress by remember{mutableStateOf("")}
 var storeCity by remember{mutableStateOf("")}
 var primaryColor by remember{mutableStateOf("#0158A6")}
 var secondaryColor by remember{mutableStateOf("#003B78")}
 var accentColor by remember{mutableStateOf("#F15206")}
 var busy by remember{mutableStateOf(false)}
 var message by remember{mutableStateOf("")}
 var summary by remember{mutableStateOf(JSONObject())}
 LaunchedEffect(Unit){serverUrl=settings.getServerUrl()}
 fun launchRequest(action:suspend()->Unit){scope.launch{busy=true;message="";try{action()}catch(e:Exception){message=e.message?:"تعذر إكمال العملية."}finally{busy=false}}}
 Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
  AnimatedContent(stage,transitionSpec={fadeIn() togetherWith fadeOut()},label="onboarding"){
   when(it){
    Stage.CONNECT->ConnectScreen(serverUrl,{serverUrl=it},busy,message){
     launchRequest{
      val address=serverUrl.trim().trimEnd('/')
      require(address.startsWith("https://")){"أدخل عنوان HTTPS للخادم المحلي."}
      settings.saveServerUrl(address)
      val health=api.request("GET","/api/v1/health")
      require(health.ok){"الخادم غير متاح أو عنوانه غير صحيح."}
      val setup=api.request("GET","/api/v1/setup/status")
      identityRequired=setup.body.optBoolean("identityRequired",true);ownerRequired=setup.body.optBoolean("ownerRequired",setup.body.optBoolean("setupRequired",true));stage=Stage.STOREFRONT
     }
    }
    Stage.STOREFRONT->GuestStorefront(api,ownerRequired,{stage=Stage.SETUP},{stage=Stage.LOGIN})
   Stage.SETUP->SetupScreen(fullName,{fullName=it},email,{email=it},password,{password=it},bootstrap,{bootstrap=it},busy,message){
     launchRequest{
      val response=api.request("POST","/api/v1/setup/owner",JSONObject().put("fullName",fullName).put("email",email).put("password",password).put("bootstrapToken",bootstrap))
      require(response.ok){response.body.optString("message","فشل تأسيس الحساب الأول.")}
      settings.saveToken(response.body.getString("token"));displayName=fullName;identityRequired=true;stage=Stage.IDENTITY
     }
    }
    Stage.LOGIN->LoginScreen(email,{email=it},password,{password=it},busy,message){
     launchRequest{
      val response=api.request("POST","/api/v1/auth/login",JSONObject().put("identifier",email).put("password",password))
      require(response.ok){response.body.optString("message","بيانات الدخول غير صحيحة.")}
      settings.saveToken(response.body.getString("token"));displayName=response.body.optString("fullName",email);stage=if(identityRequired)Stage.IDENTITY else Stage.HOME
     }
    }
    Stage.IDENTITY->IdentityScreen(
     storeName,{storeName=it},storePhone,{storePhone=it},storeAddress,{storeAddress=it},storeCity,{storeCity=it},
     primaryColor,{primaryColor=it},secondaryColor,{secondaryColor=it},accentColor,{accentColor=it},busy,message
    ){
     launchRequest{
      val body=JSONObject().put("storeName",storeName).put("phone",storePhone).put("address",storeAddress).put("city",storeCity)
       .put("primaryColor",primaryColor).put("secondaryColor",secondaryColor).put("accentColor",accentColor)
      val response=api.request("POST","/api/v1/setup/identity",body,authenticated=true)
      require(response.ok){response.body.optString("message","لم يتم حفظ هوية المتجر.")}
      identityRequired=false;stage=Stage.HOME
     }
    }
    Stage.HOME->StoreHome(displayName,section,{section=it},summary,{summary=it},busy,message,api){
     launchRequest{try{api.request("POST","/api/v1/auth/logout",org.json.JSONObject(),authenticated=true)}finally{settings.clearToken();stage=Stage.LOGIN}}
    }
   }
  }
 }
}
@Composable private fun BrandHeader(subtitle:String){
 Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.fillMaxWidth()){
  Box(Modifier.size(68.dp).shadow(16.dp,RoundedCornerShape(23.dp)).background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary,MaterialTheme.colorScheme.secondary)),RoundedCornerShape(23.dp)),contentAlignment=Alignment.Center){Text("S",color=Color.White,fontSize=36.sp,fontWeight=FontWeight.Black)}
  Spacer(Modifier.height(13.dp));Text("SAYER STORE",fontSize=28.sp,fontWeight=FontWeight.ExtraBold)
  Text(subtitle,color=MaterialTheme.colorScheme.onSurfaceVariant)
 }
}
@Composable private fun PremiumCard(content:@Composable ColumnScope.()->Unit){
 Card(Modifier.fillMaxWidth().shadow(12.dp,RoundedCornerShape(27.dp)),shape=RoundedCornerShape(27.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface),elevation=CardDefaults.cardElevation(4.dp)){Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=content)}
}
@Composable private fun ConnectScreen(value:String,onValue:(String)->Unit,busy:Boolean,message:String,onConnect:()->Unit){
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
  BrandHeader("اتصال شبكة المتجر");Spacer(Modifier.height(28.dp))
  PremiumCard{
   Text("ربط الجهاز بالخادم المركزي",fontWeight=FontWeight.Bold,fontSize=19.sp)
   Text("أدخل عنوان HTTPS للخادم الموجود داخل شبكة المتجر. لا يستخدم هذا التطبيق خدمة سحابية.",color=MaterialTheme.colorScheme.onSurfaceVariant)
   OutlinedTextField(value,onValue,label={Text("عنوان الخادم")},placeholder={Text("https://store.local:8443")},modifier=Modifier.fillMaxWidth(),singleLine=true)
   ErrorText(message)
   Button(onClick=onConnect,enabled=!busy&&value.isNotBlank(),modifier=Modifier.fillMaxWidth().height(53.dp),shape=RoundedCornerShape(17.dp)){if(busy)CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)else Text("فحص الاتصال والمتابعة")}
  }
 }
}
@Composable private fun SetupScreen(name:String,onName:(String)->Unit,email:String,onEmail:(String)->Unit,password:String,onPassword:(String)->Unit,bootstrap:String,onBootstrap:(String)->Unit,busy:Boolean,message:String,onSetup:()->Unit){
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
  BrandHeader("إعداد المتجر لأول مرة");Spacer(Modifier.height(22.dp))
  PremiumCard{
   Text("إنشاء حساب المالك الرئيسي",fontWeight=FontWeight.Bold,fontSize=20.sp)
   Text("رمز التأسيس يأتي من إعداد الخادم ويعمل فقط قبل إنشاء أول مالك.",color=MaterialTheme.colorScheme.onSurfaceVariant)
   OutlinedTextField(name,onName,label={Text("اسم المالك")},modifier=Modifier.fillMaxWidth(),singleLine=true)
   OutlinedTextField(email,onEmail,label={Text("البريد أو اسم المستخدم")},modifier=Modifier.fillMaxWidth(),singleLine=true)
   OutlinedTextField(password,onPassword,label={Text("كلمة المرور (12 حرفاً على الأقل)")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),singleLine=true)
   OutlinedTextField(bootstrap,onBootstrap,label={Text("رمز التأسيس")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),singleLine=true)
   ErrorText(message)
   Button(onClick=onSetup,enabled=!busy&&name.isNotBlank()&&email.isNotBlank()&&password.length>=12&&bootstrap.isNotBlank(),modifier=Modifier.fillMaxWidth().height(53.dp),shape=RoundedCornerShape(17.dp)){if(busy)CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)else Text("إنشاء حساب المالك")}
  }
 }
}
@Composable private fun IdentityScreen(
 storeName:String,onStoreName:(String)->Unit,phone:String,onPhone:(String)->Unit,address:String,onAddress:(String)->Unit,city:String,onCity:(String)->Unit,
 primary:String,onPrimary:(String)->Unit,secondary:String,onSecondary:(String)->Unit,accent:String,onAccent:(String)->Unit,
 busy:Boolean,message:String,onSave:()->Unit
){
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
  BrandHeader("اختر هوية متجرك");Spacer(Modifier.height(22.dp))
  PremiumCard{
   Text("بيانات المتجر",fontWeight=FontWeight.Bold,fontSize=20.sp)
   OutlinedTextField(storeName,onStoreName,label={Text("اسم المتجر")},modifier=Modifier.fillMaxWidth(),singleLine=true)
   OutlinedTextField(phone,onPhone,label={Text("رقم الهاتف")},modifier=Modifier.fillMaxWidth(),singleLine=true)
   OutlinedTextField(city,onCity,label={Text("المدينة")},modifier=Modifier.fillMaxWidth(),singleLine=true)
   OutlinedTextField(address,onAddress,label={Text("العنوان")},modifier=Modifier.fillMaxWidth())
   Divider()
   Text("ألوان الهوية الثلاثة",fontWeight=FontWeight.Bold,fontSize=18.sp)
   OutlinedTextField(primary,onPrimary,label={Text("Primary Color — HEX")},modifier=Modifier.fillMaxWidth(),singleLine=true)
   OutlinedTextField(secondary,onSecondary,label={Text("Secondary Color — HEX")},modifier=Modifier.fillMaxWidth(),singleLine=true)
   OutlinedTextField(accent,onAccent,label={Text("Accent Color — HEX")},modifier=Modifier.fillMaxWidth(),singleLine=true)
   Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
    listOf(primary,secondary,accent).forEach{hex->val color=runCatching{Color(android.graphics.Color.parseColor(hex))}.getOrDefault(Color.LightGray);Box(Modifier.weight(1f).height(42.dp).background(color,RoundedCornerShape(12.dp)))}
   }
   Text("تُحفظ الهوية على الخادم المركزي لجميع الأجهزة.",color=MaterialTheme.colorScheme.onSurfaceVariant)
   ErrorText(message)
   Button(onClick=onSave,enabled=!busy&&storeName.isNotBlank(),modifier=Modifier.fillMaxWidth().height(53.dp),shape=RoundedCornerShape(17.dp)){if(busy)CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)else Text("حفظ الهوية واعتمادها")}
  }
 }
}

@Composable private fun LoginScreen(email:String,onEmail:(String)->Unit,password:String,onPassword:(String)->Unit,busy:Boolean,message:String,onLogin:()->Unit){
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
  BrandHeader("دخول الموظفين");Spacer(Modifier.height(25.dp))
  PremiumCard{
   Text("مرحباً بعودتك",fontWeight=FontWeight.Bold,fontSize=21.sp)
   OutlinedTextField(email,onEmail,label={Text("البريد أو اسم المستخدم")},modifier=Modifier.fillMaxWidth(),singleLine=true)
   OutlinedTextField(password,onPassword,label={Text("كلمة المرور")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),singleLine=true)
   ErrorText(message)
   Button(onClick=onLogin,enabled=!busy&&email.isNotBlank()&&password.isNotBlank(),modifier=Modifier.fillMaxWidth().height(53.dp),shape=RoundedCornerShape(17.dp)){if(busy)CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)else Text("تسجيل الدخول")}
  }
 }
}
@Composable private fun ErrorText(message:String){if(message.isNotBlank())Text(message,color=MaterialTheme.colorScheme.error,fontSize=13.sp)}
@Composable
private fun StoreHome(
    name: String,
    section: Section,
    onSection: (Section) -> Unit,
    summary: JSONObject,
    onSummary: (JSONObject) -> Unit,
    busy: Boolean,
    message: String,
    api: LocalApi,
    onLogout: () -> Unit
) {
    var loadError by remember { mutableStateOf("") }
    val context = LocalContext.current
    val cache = remember(context) { StoreCache(context) }

    LaunchedEffect(Unit) {
        val cached = runCatching { cache.read("dashboard.summary") }.getOrNull()
        if (cached != null) {
            runCatching { JSONObject(cached.payloadJson) }
                .onSuccess { onSummary(it) }
        }
        try {
            val response = api.request("GET", "/api/v1/dashboard/summary", authenticated = true)
            if (response.ok) {
                onSummary(response.body)
                runCatching { cache.save("dashboard.summary", response.body.toString()) }
                loadError = ""
            } else {
                loadError = if (cached != null)
                    "تعذر تحديث البيانات؛ تُعرض آخر نسخة محفوظة على هذا الجهاز."
                else response.body.optString("message", "تعذر جلب ملخص المتجر.")
            }
        } catch (error: Exception) {
            loadError = if (cached != null)
                "الخادم غير متصل؛ تُعرض آخر نسخة محفوظة على هذا الجهاز."
            else error.message ?: "تعذر الاتصال بالخادم."
        }
    }

    val navigationItems = listOf(
        Section.HOME,
        Section.PRODUCTS,
        Section.SALES,
        Section.PURCHASES,
        Section.INVENTORY
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 5.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        androidx.compose.material3.Text(
                            text = "SAYER STORE",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                        androidx.compose.material3.Text(
                            text = name,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    androidx.compose.material3.Text(
                        text = "شبكة المتجر",
                        color = MaterialTheme.colorScheme.secondary
                    )
                    TextButton(onClick = onLogout) {
                        androidx.compose.material3.Text(text = "خروج")
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar {
                navigationItems.forEach { item ->
                    NavigationBarItem(
                        selected = section == item,
                        onClick = { onSection(item) },
                        icon = {
                            androidx.compose.material3.Text(
                                text = when (item) {
                                    Section.HOME -> "⌂"
                                    Section.PRODUCTS -> "▦"
                                    Section.SALES -> "▤"
                                    Section.PURCHASES -> "▣"
                                    Section.INVENTORY -> "◫"
                                    else -> "•"
                                }
                            )
                        },
                        label = {
                            androidx.compose.material3.Text(
                                text = item.title,
                                maxLines = 1
                            )
                        }
                    )
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            when (section) {
                Section.HOME -> {
                    androidx.compose.material3.Text(
                        text = "لوحة المتجر",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard(
                            "المنتجات",
                            summary.optString("products", "—"),
                            Modifier.weight(1f)
                        )
                        MetricCard(
                            "الطلبات",
                            summary.optString("orders", "—"),
                            Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard(
                            "العملاء",
                            summary.optString("customers", "—"),
                            Modifier.weight(1f)
                        )
                        MetricCard(
                            "المخازن",
                            summary.optString("warehouses", "—"),
                            Modifier.weight(1f)
                        )
                    }
                    androidx.compose.material3.Text(
                        text = "أقسام النظام",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Section.entries
                        .filter { it != Section.HOME && it != Section.SETTINGS }
                        .forEach { item ->
                            ElevatedCard(
                                onClick = { onSection(item) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(17.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    androidx.compose.material3.Text(
                                        text = item.title,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    androidx.compose.material3.Text(
                                        text = "فتح",
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                }

                Section.SALES -> SalesWorkspace(api)
                Section.PURCHASES -> PurchaseWorkspace(api)
                Section.PRODUCTS -> ProductsWorkspace(api)
                Section.CATEGORIES -> CategoriesWorkspace(api)
                Section.CUSTOMERS -> CustomersWorkspace(api)
                Section.INVENTORY -> InventoryWorkspace(api)
                Section.STAFF -> EmployeesWorkspace(api)

                Section.SUPPLIERS -> {
                    androidx.compose.material3.Text(
                        text = "الموردون",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    androidx.compose.material3.Text(
                        text = "إدارة الموردين متاحة من شاشة المشتريات، ويمكن إضافة المورد أو عرضه هناك."
                    )
                    Button(onClick = { onSection(Section.PURCHASES) }) {
                        androidx.compose.material3.Text(text = "فتح المشتريات")
                    }
                }

                Section.SETTINGS -> {
                    androidx.compose.material3.Text(
                        text = "إعدادات المتجر",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    androidx.compose.material3.Text(
                        text = "إعداد الاتصال والهوية البصرية وبيانات المتجر."
                    )
                }

                else -> {
                    androidx.compose.material3.Text(
                        text = section.title,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    androidx.compose.material3.Text(
                        text = "هذا القسم لم تُستكمل خدمته بعد. لن يتم تسجيل عمليات شكلية."
                    )
                }
            }

            if (loadError.isNotBlank() && section == Section.HOME) {
                ErrorText(loadError)
            }
        }
    }
}

@Composable private fun MetricCard(title:String,value:String,modifier:Modifier=Modifier){
 ElevatedCard(modifier,shape=RoundedCornerShape(22.dp),colors=CardDefaults.elevatedCardColors(containerColor=MaterialTheme.colorScheme.surface)){Column(Modifier.padding(17.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){Text(title,color=MaterialTheme.colorScheme.onSurfaceVariant);Text(value,fontSize=25.sp,fontWeight=FontWeight.ExtraBold,color=MaterialTheme.colorScheme.primary)}}
}
