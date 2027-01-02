package com.sayerstore.server
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.mindrot.jbcrypt.BCrypt
import java.security.MessageDigest
import java.util.Date

fun main(args:Array<String>)=EngineMain.main(args)
fun Application.module() {
 Database.start(
  System.getenv("DATABASE_URL")?:error("DATABASE_URL is required"),
  System.getenv("DATABASE_USER")?:error("DATABASE_USER is required"),
  System.getenv("DATABASE_PASSWORD")?:error("DATABASE_PASSWORD is required"),
  System.getenv("ALLOW_SCHEMA_MIGRATIONS")?.equals("true",ignoreCase=true)==true
 )
 install(ContentNegotiation){json(Json{ignoreUnknownKeys=true;explicitNulls=false})}
 install(StatusPages){
  exception<IllegalArgumentException>{call,cause->call.respond(HttpStatusCode.BadRequest,ApiMessage(cause.message?.takeIf{it.isNotBlank()}?:"بيانات الطلب غير صحيحة."))}
  exception<IllegalStateException>{call,cause->call.respond(HttpStatusCode.Conflict,ApiMessage(cause.message?.takeIf{it.isNotBlank()}?:"تعذر تنفيذ العملية بسبب تعارض في حالة البيانات."))}
  exception<Throwable>{call,cause->this@module.environment.log.error("Request failed",cause);call.respond(HttpStatusCode.InternalServerError,ApiMessage("حدث خطأ داخلي. راجع سجل الخادم."))}
 }
 val secret=System.getenv("JWT_SECRET")?:error("JWT_SECRET is required")
 require(secret.length>=48){"JWT_SECRET must contain at least 48 characters"}
 val issuer=System.getenv("JWT_ISSUER")?:"sayer-store-local"
 install(Authentication){jwt("auth-jwt"){
  realm="SAYER STORE";verifier(JWT.require(Algorithm.HMAC256(secret)).withIssuer(issuer).build())
  validate{credential->val sid=credential.payload.id;val subject=credential.payload.subject;if(!subject.isNullOrBlank()&&!credential.payload.getClaim("role").asString().isNullOrBlank()&&!sid.isNullOrBlank()&&Database.isSessionActive(sid))JWTPrincipal(credential.payload) else null}
 }}
 routing {
  get("/api/v1/health"){call.respond(mapOf("status" to "ok","service" to "sayer-store-local"))}
  get("/api/v1/storefront") { call.respond(Database.publicStore()) }
  get("/api/v1/storefront/products") {
   val query=call.request.queryParameters["q"]?.trim()?.take(80)
   val categoryId=call.request.queryParameters["categoryId"]?.trim()?.takeIf{it.isNotBlank()}
   call.respond(mapOf("items" to Database.listStorefrontProducts(query,categoryId)))
  }
  get("/api/v1/storefront/categories") { call.respond(mapOf("items" to Database.listStorefrontCategories())) }
  get("/api/v1/setup/status"){call.respond(mapOf("setupRequired" to !Database.isProvisioned(),"ownerRequired" to !Database.isProvisioned(),"identityRequired" to Database.identityRequired()))}
  post("/api/v1/setup/owner"){
   val req=call.receive<SetupOwnerRequest>();val bootstrap=System.getenv("BOOTSTRAP_TOKEN")?:""
   if(bootstrap.length<24||!MessageDigest.isEqual(bootstrap.toByteArray(),req.bootstrapToken.toByteArray())){call.respond(HttpStatusCode.Forbidden,ApiMessage("رمز التأسيس غير صحيح."));return@post}
   if(Database.isProvisioned()){call.respond(HttpStatusCode.Conflict,ApiMessage("تم تأسيس المالك مسبقاً."));return@post}
   if(!AuthInputPolicy.isValidOwner(req.fullName,req.email,req.password)){call.respond(HttpStatusCode.BadRequest,ApiMessage("تحقق من الاسم والبريد، واجعل كلمة المرور لا تقل عن 12 حرفاً ولا تتجاوز 72 بايتاً بترميز UTF-8."));return@post}
   val user=Database.createOwner(req.fullName.trim(),AuthInputPolicy.normalizeIdentifier(req.email),BCrypt.hashpw(req.password,BCrypt.gensalt(12)))
   val sessionId=Database.createSession(user.id)
   call.respond(OwnerResponse(user.id,user.fullName,user.role,token(user.id,user.role,sessionId,secret,issuer)))
  }
  post("/api/v1/auth/login"){
   val req=call.receive<LoginRequest>()
   if(!AuthInputPolicy.isValidLogin(req.identifier,req.password)){call.respond(HttpStatusCode.BadRequest,ApiMessage("أدخل معرف دخول صالحاً وكلمة مرور صالحة لا تتجاوز 72 بايتاً بترميز UTF-8."));return@post}
   val identifier=AuthInputPolicy.normalizeIdentifier(req.identifier)
   val identifierHash=sha256Hex(identifier)
   val attemptKey=AuthInputPolicy.loginAttemptKey(call.request.local.remoteHost,identifierHash)
   if(Database.loginBlocked(attemptKey)){call.respond(HttpStatusCode.TooManyRequests,ApiMessage("تم إيقاف محاولات الدخول مؤقتاً. حاول بعد 15 دقيقة."));return@post}
   val user=Database.findUser(identifier)
   if(user==null||!user.active||!BCrypt.checkpw(req.password,user.passwordHash)){
    Database.recordLoginFailure(attemptKey)
    call.respond(HttpStatusCode.Unauthorized,ApiMessage("بيانات الدخول غير صحيحة أو الحساب موقوف."));return@post
   }
   Database.clearLoginFailures(attemptKey)
   val sessionId=Database.createSession(user.id)
   call.respond(LoginResponse(user.id,user.fullName,user.role,token(user.id,user.role,sessionId,secret,issuer)))
  }
  authenticate("auth-jwt"){
   post("/api/v1/setup/identity"){
    if(!call.hasCurrentRole("SUPER_ADMIN")){call.respond(HttpStatusCode.Forbidden,ApiMessage("إعداد هوية المتجر متاح للمالك فقط."));return@post}
    val r=call.receive<StoreIdentityRequest>()
    val hex=Regex("^#[0-9A-Fa-f]{6}$")
    if(r.storeName.isBlank()||!hex.matches(r.primaryColor)||!hex.matches(r.secondaryColor)||!hex.matches(r.accentColor)){
     call.respond(HttpStatusCode.BadRequest,ApiMessage("اسم المتجر والألوان بصيغة HEX من ست خانات مطلوبة."));return@post
    }
    val principal=call.principal<JWTPrincipal>()!!
    Database.saveIdentity(principal.payload.subject,r)
    call.respond(mapOf("saved" to true,"message" to "تم حفظ هوية المتجر على الخادم."))
   }
   post("/api/v1/auth/logout"){
    val p=call.principal<JWTPrincipal>()!!
    val sessionId=p.payload.id
    if(!sessionId.isNullOrBlank())Database.revokeSession(sessionId,p.payload.subject)
    call.respond(mapOf("revoked" to true))
   }
   get("/api/v1/auth/me"){
    val p=call.principal<JWTPrincipal>()!!
    val userId=p.payload.subject
    val currentUser=Database.currentUser(userId)
    if(currentUser==null||!currentUser.active){
     call.respond(HttpStatusCode.Unauthorized,ApiMessage("الجلسة غير صالحة أو الحساب غير نشط."))
     return@get
    }
    call.respond(mapOf("id" to currentUser.id,"fullName" to currentUser.fullName,"role" to currentUser.role))
   }
   get("/api/v1/employees"){
    if(!call.hasPermission("employees.manage")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إدارة الموظفين."));return@get}
    call.respond(mapOf("items" to Database.listEmployees()))
   }
   post("/api/v1/employees"){
    if(!call.hasPermission("employees.manage")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إدارة الموظفين."));return@post}
    val p=call.principal<JWTPrincipal>()!!
    val req=call.receive<EmployeeRequest>()
    if(req.fullName.isBlank()||req.email.isBlank()||req.employeeCode.isBlank()||!AuthInputPolicy.isValidPassword(req.password,AuthInputPolicy.MIN_OWNER_PASSWORD_LENGTH)){call.respond(HttpStatusCode.BadRequest,ApiMessage("تحقق من الاسم والبريد والرقم الوظيفي، واجعل كلمة المرور 12 حرفاً على الأقل ولا تتجاوز 72 بايتاً بترميز UTF-8."));return@post}
    if(req.role=="ADMIN"&&!call.hasPermission("roles.manage")){call.respond(HttpStatusCode.Forbidden,ApiMessage("تعيين مدير يتطلب المالك الرئيسي."));return@post}
    val created=Database.createEmployee(p.payload.subject,req,BCrypt.hashpw(req.password,BCrypt.gensalt(12)))
    call.respond(HttpStatusCode.Created,created)
   }
   patch("/api/v1/employees/{id}/status"){
    if(!call.hasPermission("employees.manage")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إدارة الموظفين."));return@patch}
    val p=call.principal<JWTPrincipal>()!!
    val id=call.parameters["id"]?:run{call.respond(HttpStatusCode.BadRequest,ApiMessage("رقم الموظف مطلوب."));return@patch}
    val req=call.receive<EmployeeStatusRequest>()
    Database.setEmployeeActive(p.payload.subject,id,req.active)
    call.respond(mapOf("updated" to true,"active" to req.active))
   }
   patch("/api/v1/employees/{id}/role"){
    if(!call.hasPermission("roles.manage")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إدارة الأدوار."));return@patch}
    val p=call.principal<JWTPrincipal>()!!
    val id=call.parameters["id"]?:run{call.respond(HttpStatusCode.BadRequest,ApiMessage("رقم الموظف مطلوب."));return@patch}
    val req=call.receive<EmployeeRoleRequest>()
    Database.setEmployeeRole(p.payload.subject,id,req.role)
    call.respond(mapOf("updated" to true,"role" to req.role))
   }
   get("/api/v1/dashboard/summary"){if(!call.hasPermission("dashboard.read")){call.respond(HttpStatusCode.Forbidden,ApiMessage("لا تملك صلاحية لوحة المتجر."));return@get};call.respond(Database.dashboardSummary())}
   get("/api/v1/orders"){
    if(!call.hasPermission("orders.read")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية عرض الطلبات."));return@get}
    call.respond(mapOf("items" to Database.listOrders()))
   }
   post("/api/v1/orders"){
    if(!call.hasPermission("orders.manage")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إنشاء الطلبات."));return@post}
    val principal=call.principal<JWTPrincipal>()!!
    val r=call.receive<Database.OrderCreateRequest>()
    val validUuid:(String)->Boolean={value->runCatching{java.util.UUID.fromString(value)}.isSuccess}
    if(r.items.isEmpty()||r.items.size>100||r.idempotencyKey.isBlank()||r.idempotencyKey.length !in 16..160||
       !validUuid(r.warehouseId)||(r.customerId!=null&&!validUuid(r.customerId))||
       r.items.any{!validUuid(it.productId)||!it.quantity.isFinite()||it.quantity<=0||it.quantity>999999999999999.0}||
       !r.discountAmount.isFinite()||r.discountAmount<0||r.discountAmount>9999999999999999.0||
       !r.shippingAmount.isFinite()||r.shippingAmount<0||r.shippingAmount>9999999999999999.0||
       (r.notes?.length?:0)>2000){
     call.respond(HttpStatusCode.BadRequest,ApiMessage("تحقق من معرفات المخزن والعميل والمنتجات، والكميات والمبالغ ومفتاح العملية."));return@post
    }
    val result=Database.createOrder(principal.payload.subject,r)
    call.respond(if(result.replayed)HttpStatusCode.OK else HttpStatusCode.Created,result)
   }
   post("/api/v1/orders/{id}/confirm"){
    if(!call.hasPermission("orders.confirm")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية تأكيد الطلبات."));return@post}
    val id=call.parameters["id"]?:run{call.respond(HttpStatusCode.BadRequest,ApiMessage("رقم الطلب مطلوب."));return@post}
    if(runCatching{java.util.UUID.fromString(id)}.isFailure){call.respond(HttpStatusCode.BadRequest,ApiMessage("معرف الطلب غير صحيح."));return@post}
    call.respond(Database.transitionOrder(call.principal<JWTPrincipal>()!!.payload.subject,id,"CONFIRM"))
   }
   post("/api/v1/orders/{id}/cancel"){
    if(!call.hasPermission("orders.cancel")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إلغاء الطلبات."));return@post}
    val id=call.parameters["id"]?:run{call.respond(HttpStatusCode.BadRequest,ApiMessage("رقم الطلب مطلوب."));return@post}
    if(runCatching{java.util.UUID.fromString(id)}.isFailure){call.respond(HttpStatusCode.BadRequest,ApiMessage("معرف الطلب غير صحيح."));return@post}
    call.respond(Database.transitionOrder(call.principal<JWTPrincipal>()!!.payload.subject,id,"CANCEL"))
   }
   post("/api/v1/orders/{id}/fulfill"){
    if(!call.hasPermission("orders.fulfill")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية تجهيز الطلبات."));return@post}
    val id=call.parameters["id"]?:run{call.respond(HttpStatusCode.BadRequest,ApiMessage("رقم الطلب مطلوب."));return@post}
    if(runCatching{java.util.UUID.fromString(id)}.isFailure){call.respond(HttpStatusCode.BadRequest,ApiMessage("معرف الطلب غير صحيح."));return@post}
    call.respond(Database.transitionOrder(call.principal<JWTPrincipal>()!!.payload.subject,id,"FULFILL"))
   }
   
   get("/api/v1/products"){if(!call.hasPermission("products.read")){call.respond(HttpStatusCode.Forbidden,ApiMessage("لا تملك صلاحية عرض المنتجات."));return@get};call.respond(mapOf("items" to Database.listProducts()))}
   get("/api/v1/sales"){
    if(!call.hasPermission("sales.read")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية عرض المبيعات."));return@get}
    call.respond(mapOf("items" to Database.listSales()))
   }
   post("/api/v1/sales"){
    if(!call.hasPermission("sales.create")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية تسجيل البيع."));return@post}
    val principal=call.principal<JWTPrincipal>()!!
    val request=call.receive<SaleRequest>()
    if(request.items.isEmpty()||request.items.size>100||request.idempotencyKey.length !in 16..160||request.items.any{!it.quantity.isFinite()||it.quantity<=0}||!request.paidAmount.isFinite()||request.paidAmount<0){
     call.respond(HttpStatusCode.BadRequest,ApiMessage("تحقق من الأصناف والكميات والمبلغ المدفوع ومفتاح العملية."));return@post
    }
    call.respond(Database.createSale(principal.payload.subject,request))
   }

   post("/api/v1/products"){
    if(!call.hasPermission("products.manage")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إدارة المنتجات."));return@post}
    val r=call.receive<ProductRequest>()
    if(r.sku.isBlank()||r.sku.length>80||r.name.isBlank()||r.name.length>220||r.unitName.isBlank()||!r.salePrice.isFinite()||!r.costPrice.isFinite()||!r.minStock.isFinite()||r.salePrice<0||r.costPrice<0||r.minStock<0||r.discountPrice?.let{!it.isFinite()||it<0||it>r.salePrice}==true){call.respond(HttpStatusCode.BadRequest,ApiMessage("تحقق من رمز الصنف واسمه وأسعاره وكميته الدنيا."));return@post}
    call.respond(HttpStatusCode.Created,Database.createProduct(r))
   }
   get("/api/v1/categories"){if(!call.hasPermission("products.read")){call.respond(HttpStatusCode.Forbidden,ApiMessage("لا تملك صلاحية عرض الأقسام."));return@get};call.respond(mapOf("items" to Database.listCategories()))}
   post("/api/v1/categories"){
    if(!call.hasPermission("products.manage")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إدارة الأقسام."));return@post}
    val r=call.receive<CategoryRequest>()
    if(r.code.isBlank()||r.name.isBlank()){call.respond(HttpStatusCode.BadRequest,ApiMessage("رمز القسم واسمه مطلوبان."));return@post}
    call.respond(HttpStatusCode.Created,Database.createCategory(r))
   }
   get("/api/v1/warehouses"){if(!call.hasPermission("inventory.read")){call.respond(HttpStatusCode.Forbidden,ApiMessage("لا تملك صلاحية عرض المخازن."));return@get};call.respond(mapOf("items" to Database.listWarehouses()))}
   get("/api/v1/suppliers"){
    if(!call.hasPermission("suppliers.read")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية عرض الموردين."));return@get}
    call.respond(mapOf("items" to Database.listSuppliers()))
   }
   post("/api/v1/suppliers"){
    if(!call.hasPermission("suppliers.manage")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إضافة الموردين."));return@post}
    val r=call.receive<SupplierRequest>()
    if(r.name.isBlank()){call.respond(HttpStatusCode.BadRequest,ApiMessage("اسم المورد مطلوب."));return@post}
    call.respond(HttpStatusCode.Created,Database.createSupplier(r))
   }
   get("/api/v1/accounts/expenses"){
    if(!call.hasPermission("accounting.read")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية عرض دليل الحسابات."));return@get}
    call.respond(mapOf("items" to Database.listExpenseAccounts()))
   }
   get("/api/v1/expenses"){
    if(!call.hasPermission("accounting.read")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية عرض المصروفات."));return@get}
    call.respond(mapOf("items" to Database.listExpenses()))
   }
   post("/api/v1/expenses"){
    if(!call.hasPermission("accounting.manage")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية تسجيل المصروفات."));return@post}
    val p=call.principal<JWTPrincipal>()!!
    val request=call.receive<ExpenseRequest>()
    if(!request.amount.isFinite()||request.amount<=0||request.description.isBlank()||request.expenseCode.isBlank()||request.idempotencyKey.length !in 16..160){
     call.respond(HttpStatusCode.BadRequest,ApiMessage("أدخل قيمة المصروف ووصفه ورمزه ومفتاح العملية."));return@post
    }
    call.respond(Database.createExpense(p.payload.subject,request))
   }
   get("/api/v1/reports/summary"){
    if(!call.hasPermission("reports.read")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية عرض التقارير."));return@get}
    val from=call.request.queryParameters["from"]?:java.time.LocalDate.now(java.time.ZoneId.of("Asia/Aden")).withDayOfMonth(1).toString()
    val to=call.request.queryParameters["to"]?:java.time.LocalDate.now(java.time.ZoneId.of("Asia/Aden")).toString()
    val start=runCatching{java.time.LocalDate.parse(from)}.getOrElse{call.respond(HttpStatusCode.BadRequest,ApiMessage("تاريخ البداية غير صحيح."));return@get}
    val end=runCatching{java.time.LocalDate.parse(to)}.getOrElse{call.respond(HttpStatusCode.BadRequest,ApiMessage("تاريخ النهاية غير صحيح."));return@get}
    if(end.isBefore(start)){call.respond(HttpStatusCode.BadRequest,ApiMessage("تاريخ النهاية يسبق البداية."));return@get}
    call.respond(Database.financialSummary(start,end))
   }
   get("/api/v1/purchases"){
    if(!call.hasPermission("purchases.read")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية عرض المشتريات."));return@get}
    call.respond(mapOf("items" to Database.listPurchases()))
   }
   post("/api/v1/purchases/receive"){
    if(!call.hasPermission("purchases.receive")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية استلام المشتريات."));return@post}
    val principal=call.principal<JWTPrincipal>()!!
    val r=call.receive<PurchaseRequest>()
    if(r.items.isEmpty()||r.items.size>100||r.idempotencyKey.length !in 16..160||r.items.any{!it.quantity.isFinite()||!it.unitCost.isFinite()||it.quantity<=0||it.unitCost<0}||!r.paidAmount.isFinite()||!r.discountAmount.isFinite()||r.paidAmount<0||r.discountAmount<0){
     call.respond(HttpStatusCode.BadRequest,ApiMessage("تحقق من الأصناف والكميات والتكلفة والخصم والمبلغ المدفوع."));return@post
    }
    call.respond(Database.receivePurchase(principal.payload.subject,r))
   }

   get("/api/v1/customers"){if(!call.hasPermission("customers.read")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية عرض العملاء."));return@get};call.respond(mapOf("items" to Database.listCustomers()))}
   post("/api/v1/customers"){
    if(!call.hasPermission("customers.manage")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إدارة العملاء."));return@post}
    val r=call.receive<CustomerRequest>()
    if(r.fullName.isBlank()){call.respond(HttpStatusCode.BadRequest,ApiMessage("اسم العميل مطلوب."));return@post}
    call.respond(HttpStatusCode.Created,Database.createCustomer(r))
   }
   get("/api/v1/inventory/stock"){
    if(!call.hasPermission("inventory.read")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية عرض المخزون."));return@get}
    call.respond(mapOf("items" to Database.listStock()))
   }
   post("/api/v1/inventory/adjustments"){
    if(!call.hasPermission("inventory.adjust")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية تسوية المخزون."));return@post}
    val principal=call.principal<JWTPrincipal>()!!
    val r=call.receive<StockAdjustmentRequest>()
    if(r.idempotencyKey.length !in 16..160||!r.quantityDelta.isFinite()||r.quantityDelta==0.0||r.notes.isBlank()){call.respond(HttpStatusCode.BadRequest,ApiMessage("مفتاح العملية والكمية والسبب مطلوبة."));return@post}
    call.respond(Database.adjustStock(principal.payload.subject,r))
   }
  }
 }
}
private suspend fun ApplicationCall.hasCurrentRole(role:String):Boolean {
 val userId=principal<JWTPrincipal>()?.payload?.subject?:return false
 return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){Database.userHasRole(userId,role)}
 }
private suspend fun ApplicationCall.hasPermission(permission:String):Boolean{
 val userId=principal<JWTPrincipal>()?.payload?.subject?:return false
 return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){Database.hasPermission(userId,permission)}
}
private fun sha256Hex(value:String):String=MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString(""){"%02x".format(it)}
private fun token(id:String,role:String,sessionId:String,secret:String,issuer:String)=JWT.create().withIssuer(issuer).withSubject(id).withClaim("role",role).withJWTId(sessionId).withIssuedAt(Date()).withExpiresAt(Date(System.currentTimeMillis()+8*60*60*1000)).sign(Algorithm.HMAC256(secret))
@Serializable data class ApiMessage(val message:String)
@Serializable data class SetupOwnerRequest(val fullName:String,val email:String,val password:String,val bootstrapToken:String)
@Serializable data class LoginRequest(val identifier:String,val password:String)
@Serializable data class OwnerResponse(val id:String,val fullName:String,val role:String,val token:String)
@Serializable data class LoginResponse(val id:String,val fullName:String,val role:String,val token:String)
@Serializable data class ProductRequest(val sku:String,val barcode:String?=null,val name:String,val categoryId:String?=null,val description:String?=null,val costPrice:Double,val salePrice:Double,val discountPrice:Double?=null,val unitName:String="قطعة",val minStock:Double=0.0,val trackStock:Boolean=true)
@Serializable data class CategoryRequest(val code:String,val name:String,val description:String?=null,val parentId:String?=null)
@Serializable data class CustomerRequest(val fullName:String,val phone:String?=null,val email:String?=null,val notes:String?=null)
@Serializable data class StockAdjustmentRequest(val warehouseId:String,val productId:String,val quantityDelta:Double,val notes:String,val idempotencyKey:String)
@Serializable data class SaleLineRequest(val productId:String,val quantity:Double)
@Serializable data class SaleRequest(val warehouseId:String,val customerId:String?=null,val paidAmount:Double,val paymentMethod:String="cash",val items:List<SaleLineRequest>,val idempotencyKey:String)
@Serializable data class SaleResult(val orderId:String,val orderNumber:String,val totalAmount:String,val paidAmount:String,val status:String,val replayed:Boolean=false)
@Serializable data class SaleListDto(val id:String,val orderNumber:String,val customerName:String?,val totalAmount:String,val paidAmount:String,val status:String,val paymentStatus:String,val createdAt:String)
@Serializable data class SupplierRequest(val name:String,val phone:String?=null,val email:String?=null)
@Serializable data class SupplierDto(val id:String,val name:String,val phone:String?,val email:String?,val active:Boolean)
@Serializable data class PurchaseLineRequest(val productId:String,val quantity:Double,val unitCost:Double)
@Serializable data class AccountDto(val id:String,val code:String,val name:String)
@Serializable data class ExpenseRequest(val expenseCode:String,val amount:Double,val description:String,val expenseDate:String,val paymentMethod:String="cash",val idempotencyKey:String)
@Serializable data class ExpenseResult(val expenseId:String,val expenseNumber:String,val amount:String,val journalEntryId:String,val replayed:Boolean=false)
@Serializable data class ExpenseDto(val id:String,val expenseNumber:String,val accountName:String,val amount:String,val description:String,val expenseDate:String)
@Serializable data class FinancialSummary(val from:String,val to:String,val salesCount:Long,val revenue:String,val collected:String,val receivables:String,val cogs:String,val operatingExpenses:String,val grossProfit:String,val netProfit:String,val purchaseCount:Long,val purchasesTotal:String)
@Serializable data class PurchaseRequest(val supplierId:String,val warehouseId:String,val paidAmount:Double,val discountAmount:Double=0.0,val paymentMethod:String="cash",val items:List<PurchaseLineRequest>,val idempotencyKey:String,val notes:String?=null)
@Serializable data class PurchaseResult(val purchaseId:String,val purchaseNumber:String,val totalAmount:String,val paidAmount:String,val status:String,val replayed:Boolean=false)
@Serializable data class PurchaseDto(val id:String,val purchaseNumber:String,val supplierName:String,val totalAmount:String,val paidAmount:String,val status:String,val createdAt:String)
@Serializable data class EmployeeRoleRequest(val role:String)
@Serializable data class EmployeeStatusRequest(val active:Boolean)
@Serializable data class StoreIdentityRequest(val storeName:String,val description:String?=null,val phone:String?=null,val address:String?=null,val city:String?=null,val primaryColor:String,val secondaryColor:String,val accentColor:String)
