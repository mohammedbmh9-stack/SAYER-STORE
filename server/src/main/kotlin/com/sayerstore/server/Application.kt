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
 Database.start(System.getenv("DATABASE_URL")?:error("DATABASE_URL is required"),System.getenv("DATABASE_USER")?:error("DATABASE_USER is required"),System.getenv("DATABASE_PASSWORD")?:error("DATABASE_PASSWORD is required"))
 install(ContentNegotiation){json(Json{ignoreUnknownKeys=true;explicitNulls=false})}
 install(StatusPages){exception<Throwable>{call,cause->this@module.environment.log.error("Request failed",cause);call.respond(HttpStatusCode.InternalServerError,ApiMessage("حدث خطأ داخلي. راجع سجل الخادم."))}}
 val secret=System.getenv("JWT_SECRET")?:error("JWT_SECRET is required")
 require(secret.length>=48){"JWT_SECRET must contain at least 48 characters"}
 val issuer=System.getenv("JWT_ISSUER")?:"sayer-store-local"
 install(Authentication){jwt("auth-jwt"){
  realm="SAYER STORE";verifier(JWT.require(Algorithm.HMAC256(secret)).withIssuer(issuer).build())
  validate{c->if(!c.payload.subject.isNullOrBlank()&&!c.payload.getClaim("role").asString().isNullOrBlank())JWTPrincipal(c.payload) else null}
 }}
 routing {
  get("/api/v1/health"){call.respond(mapOf("status" to "ok","service" to "sayer-store-local"))}
  get("/api/v1/setup/status"){call.respond(mapOf("setupRequired" to !Database.isProvisioned(),"ownerRequired" to !Database.isProvisioned(),"identityRequired" to Database.identityRequired()))}
  post("/api/v1/setup/owner"){
   val req=call.receive<SetupOwnerRequest>();val bootstrap=System.getenv("BOOTSTRAP_TOKEN")?:""
   if(bootstrap.length<24||!MessageDigest.isEqual(bootstrap.toByteArray(),req.bootstrapToken.toByteArray())){call.respond(HttpStatusCode.Forbidden,ApiMessage("رمز التأسيس غير صحيح."));return@post}
   if(Database.isProvisioned()){call.respond(HttpStatusCode.Conflict,ApiMessage("تم تأسيس المالك مسبقاً."));return@post}
   if(req.fullName.isBlank()||req.email.isBlank()||req.password.length<12){call.respond(HttpStatusCode.BadRequest,ApiMessage("أدخل الاسم والبريد وكلمة مرور لا تقل عن 12 حرفاً."));return@post}
   val user=Database.createOwner(req.fullName.trim(),req.email.trim().lowercase(),BCrypt.hashpw(req.password,BCrypt.gensalt(12)))
   call.respond(OwnerResponse(user.id,user.fullName,user.role,token(user.id,user.role,secret,issuer)))
  }
  post("/api/v1/auth/login"){
   val req=call.receive<LoginRequest>();val user=Database.findUser(req.email.trim().lowercase())
   if(user==null||!user.active||!BCrypt.checkpw(req.password,user.passwordHash)){call.respond(HttpStatusCode.Unauthorized,ApiMessage("بيانات الدخول غير صحيحة أو الحساب موقوف."));return@post}
   call.respond(LoginResponse(user.id,user.fullName,user.role,token(user.id,user.role,secret,issuer)))
  }
  authenticate("auth-jwt"){
   post("/api/v1/setup/identity"){
    if(!call.hasRole("SUPER_ADMIN")){call.respond(HttpStatusCode.Forbidden,ApiMessage("إعداد هوية المتجر متاح للمالك فقط."));return@post}
    val r=call.receive<StoreIdentityRequest>()
    val hex=Regex("^#[0-9A-Fa-f]{6}$")
    if(r.storeName.isBlank()||!hex.matches(r.primaryColor)||!hex.matches(r.secondaryColor)||!hex.matches(r.accentColor)){
     call.respond(HttpStatusCode.BadRequest,ApiMessage("اسم المتجر والألوان بصيغة HEX من ست خانات مطلوبة."));return@post
    }
    val principal=call.principal<JWTPrincipal>()!!
    Database.saveIdentity(principal.payload.subject,r)
    call.respond(mapOf("saved" to true,"message" to "تم حفظ هوية المتجر على الخادم."))
   }
   get("/api/v1/auth/me"){val p=call.principal<JWTPrincipal>()!!;call.respond(mapOf("id" to p.payload.subject,"role" to p.payload.getClaim("role").asString()))}
   get("/api/v1/dashboard/summary"){call.respond(Database.dashboardSummary())}
   get("/api/v1/products"){call.respond(mapOf("items" to Database.listProducts()))}
   get("/api/v1/sales"){
    if(!call.hasRole("SUPER_ADMIN","ADMIN","SALES","ACCOUNTANT")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية عرض المبيعات."));return@get}
    call.respond(mapOf("items" to Database.listSales()))
   }
   post("/api/v1/sales"){
    if(!call.hasRole("SUPER_ADMIN","ADMIN","SALES")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية تسجيل البيع."));return@post}
    val principal=call.principal<JWTPrincipal>()!!
    val request=call.receive<SaleRequest>()
    if(request.items.isEmpty()||request.items.size>100||request.idempotencyKey.length<16||request.items.any{it.quantity<=0}||request.paidAmount<0){
     call.respond(HttpStatusCode.BadRequest,ApiMessage("تحقق من الأصناف والكميات والمبلغ المدفوع ومفتاح العملية."));return@post
    }
    call.respond(Database.createSale(principal.payload.subject,request))
   }

   post("/api/v1/products"){
    if(!call.hasRole("SUPER_ADMIN","ADMIN","WAREHOUSE")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إدارة المنتجات."));return@post}
    val r=call.receive<ProductRequest>()
    if(r.sku.isBlank()||r.name.isBlank()||r.salePrice<0||r.costPrice<0||r.minStock<0){call.respond(HttpStatusCode.BadRequest,ApiMessage("تحقق من رمز الصنف واسمه وأسعاره وكميته الدنيا."));return@post}
    call.respond(HttpStatusCode.Created,Database.createProduct(r))
   }
   get("/api/v1/categories"){call.respond(mapOf("items" to Database.listCategories()))}
   post("/api/v1/categories"){
    if(!call.hasRole("SUPER_ADMIN","ADMIN","WAREHOUSE")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إدارة الأقسام."));return@post}
    val r=call.receive<CategoryRequest>()
    if(r.code.isBlank()||r.name.isBlank()){call.respond(HttpStatusCode.BadRequest,ApiMessage("رمز القسم واسمه مطلوبان."));return@post}
    call.respond(HttpStatusCode.Created,Database.createCategory(r))
   }
   get("/api/v1/warehouses"){call.respond(mapOf("items" to Database.listWarehouses()))}
   get("/api/v1/suppliers"){
    if(!call.hasRole("SUPER_ADMIN","ADMIN","WAREHOUSE","ACCOUNTANT")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية عرض الموردين."));return@get}
    call.respond(mapOf("items" to Database.listSuppliers()))
   }
   post("/api/v1/suppliers"){
    if(!call.hasRole("SUPER_ADMIN","ADMIN","WAREHOUSE","ACCOUNTANT")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إضافة الموردين."));return@post}
    val r=call.receive<SupplierRequest>()
    if(r.name.isBlank()){call.respond(HttpStatusCode.BadRequest,ApiMessage("اسم المورد مطلوب."));return@post}
    call.respond(HttpStatusCode.Created,Database.createSupplier(r))
   }
   get("/api/v1/purchases"){
    if(!call.hasRole("SUPER_ADMIN","ADMIN","WAREHOUSE","ACCOUNTANT")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية عرض المشتريات."));return@get}
    call.respond(mapOf("items" to Database.listPurchases()))
   }
   post("/api/v1/purchases/receive"){
    if(!call.hasRole("SUPER_ADMIN","ADMIN","WAREHOUSE","ACCOUNTANT")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية استلام المشتريات."));return@post}
    val principal=call.principal<JWTPrincipal>()!!
    val r=call.receive<PurchaseRequest>()
    if(r.items.isEmpty()||r.items.size>100||r.idempotencyKey.length<16||r.items.any{it.quantity<=0||it.unitCost<0}||r.paidAmount<0||r.discountAmount<0){
     call.respond(HttpStatusCode.BadRequest,ApiMessage("تحقق من الأصناف والكميات والتكلفة والخصم والمبلغ المدفوع."));return@post
    }
    call.respond(Database.receivePurchase(principal.payload.subject,r))
   }

   get("/api/v1/customers"){call.respond(mapOf("items" to Database.listCustomers()))}
   post("/api/v1/customers"){
    if(!call.hasRole("SUPER_ADMIN","ADMIN","SALES")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية إدارة العملاء."));return@post}
    val r=call.receive<CustomerRequest>()
    if(r.fullName.isBlank()){call.respond(HttpStatusCode.BadRequest,ApiMessage("اسم العميل مطلوب."));return@post}
    call.respond(HttpStatusCode.Created,Database.createCustomer(r))
   }
   get("/api/v1/inventory/stock"){
    if(!call.hasRole("SUPER_ADMIN","ADMIN","WAREHOUSE","ACCOUNTANT")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية عرض المخزون."));return@get}
    call.respond(mapOf("items" to Database.listStock()))
   }
   post("/api/v1/inventory/adjustments"){
    if(!call.hasRole("SUPER_ADMIN","ADMIN","WAREHOUSE")){call.respond(HttpStatusCode.Forbidden,ApiMessage("ليست لديك صلاحية تسوية المخزون."));return@post}
    val principal=call.principal<JWTPrincipal>()!!
    val r=call.receive<StockAdjustmentRequest>()
    if(r.idempotencyKey.length<16||r.quantityDelta==0.0||r.notes.isBlank()){call.respond(HttpStatusCode.BadRequest,ApiMessage("مفتاح العملية والكمية والسبب مطلوبة."));return@post}
    call.respond(Database.adjustStock(principal.payload.subject,r))
   }
  }
 }
}
private fun ApplicationCall.hasRole(vararg roles:String):Boolean=principal<JWTPrincipal>()?.payload?.getClaim("role")?.asString() in roles
private fun token(id:String,role:String,secret:String,issuer:String)=JWT.create().withIssuer(issuer).withSubject(id).withClaim("role",role).withIssuedAt(Date()).withExpiresAt(Date(System.currentTimeMillis()+8*60*60*1000)).sign(Algorithm.HMAC256(secret))
@Serializable data class ApiMessage(val message:String)
@Serializable data class SetupOwnerRequest(val fullName:String,val email:String,val password:String,val bootstrapToken:String)
@Serializable data class LoginRequest(val email:String,val password:String)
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
@Serializable data class PurchaseRequest(val supplierId:String,val warehouseId:String,val paidAmount:Double,val discountAmount:Double=0.0,val paymentMethod:String="cash",val items:List<PurchaseLineRequest>,val idempotencyKey:String,val notes:String?=null)
@Serializable data class PurchaseResult(val purchaseId:String,val purchaseNumber:String,val totalAmount:String,val paidAmount:String,val status:String,val replayed:Boolean=false)
@Serializable data class PurchaseDto(val id:String,val purchaseNumber:String,val supplierName:String,val totalAmount:String,val paidAmount:String,val status:String,val createdAt:String)
@Serializable data class StoreIdentityRequest(val storeName:String,val description:String?=null,val phone:String?=null,val address:String?=null,val city:String?=null,val primaryColor:String,val secondaryColor:String,val accentColor:String)
