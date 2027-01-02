package com.sayerstore.server
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.sql.Connection

data class ProductSaleData(val id:String,val sku:String,val name:String,val salePrice:java.math.BigDecimal,val costPrice:java.math.BigDecimal,val trackStock:Boolean)
@kotlinx.serialization.Serializable data class EmployeeDto(val userId:String,val fullName:String,val email:String,val username:String?,val phone:String?,val role:String,val employeeCode:String,val jobTitle:String?,val active:Boolean)
@kotlinx.serialization.Serializable data class EmployeeRequest(val fullName:String,val email:String,val username:String?,val phone:String?,val password:String,val role:String,val employeeCode:String,val jobTitle:String?)
data class LocalUser(val id:String,val fullName:String,val role:String,val passwordHash:String,val active:Boolean)
@kotlinx.serialization.Serializable data class DashboardSummary(val products:Long,val orders:Long,val customers:Long,val warehouses:Long)
@kotlinx.serialization.Serializable data class StorefrontProductDto(val id:String,val sku:String,val name:String,val description:String?,val salePrice:String,val discountPrice:String?,val unitName:String,val featured:Boolean)
@kotlinx.serialization.Serializable data class PublicStoreDto(val storeName:String,val city:String?,val primaryColor:String,val secondaryColor:String,val accentColor:String,val setupCompleted:Boolean)
@kotlinx.serialization.Serializable data class ProductDto(val id:String,val sku:String,val name:String,val salePrice:String,val costPrice:String,val active:Boolean)
@kotlinx.serialization.Serializable data class CategoryDto(val id:String,val code:String,val name:String,val parentId:String?,val active:Boolean)
@kotlinx.serialization.Serializable data class WarehouseDto(val id:String,val code:String,val name:String,val location:String?,val active:Boolean)
@kotlinx.serialization.Serializable data class CustomerDto(val id:String,val name:String,val phone:String?,val email:String?,val active:Boolean)
@kotlinx.serialization.Serializable data class StockDto(val warehouseId:String,val warehouseName:String,val productId:String,val sku:String,val productName:String,val quantity:String,val reserved:String,val available:String)

object Database {
 private fun idempotencyHash(value:String):String = java.security.MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 0xff)}
 private lateinit var pool:HikariDataSource
 fun start(url:String,user:String,password:String,allowSchemaMigrations:Boolean=false){
  pool=HikariDataSource(HikariConfig().apply{jdbcUrl=url;username=user;this.password=password;maximumPoolSize=12;minimumIdle=2;connectionTimeout=10000})
  try {
   pool.connection.use{connection->
    val migrations=listOf("V1__initial_schema.sql","V2__purchases_and_accounting.sql","V3__rbac_employees_sessions.sql","V4__order_lifecycle_foundation.sql")
    val migrationTableExists=connection.prepareStatement("select to_regclass('public.schema_migrations') is not null").use{p->p.executeQuery().use{r->r.next();r.getBoolean(1)}}
    if(!migrationTableExists&&!allowSchemaMigrations){
     error("Database schema is not initialized. Back up the database, review migrations, then explicitly set ALLOW_SCHEMA_MIGRATIONS=true for the one-time initialization.")
    }
    if(allowSchemaMigrations){
     connection.autoCommit=false
     try {
      connection.createStatement().use{it.execute("create table if not exists schema_migrations(version varchar(40) primary key, installed_at timestamptz not null default now())")}
      for(file in migrations){
       val version=file.substringBefore("__")
       val applied=connection.prepareStatement("select 1 from schema_migrations where version=?").use{p->p.setString(1,version);p.executeQuery().use{it.next()}}
       if(!applied){
        val sql=Database::class.java.getResourceAsStream("/db/migration/"+file)?.bufferedReader()?.use{it.readText()} ?: error("Missing migration resource: "+file)
        connection.createStatement().use{it.execute(sql)}
        connection.prepareStatement("insert into schema_migrations(version) values(?)").use{p->p.setString(1,version);p.executeUpdate()}
       }
      }
      connection.commit()
     } catch(error:Throwable) {
      connection.rollback()
      throw error
     } finally {connection.autoCommit=true}
    } else {
     val missing=migrations.map{it.substringBefore("__")}.filterNot{version->
      connection.prepareStatement("select 1 from schema_migrations where version=?").use{p->p.setString(1,version);p.executeQuery().use{it.next()}}
     }
     check(missing.isEmpty()){"Database migrations are pending: "+missing.joinToString(", ")+". Back up and review before explicitly enabling migrations."}
    }
   }
  } catch(error:Throwable) {
   pool.close()
   throw error
  }
 }
 private fun <T> read(block:(Connection)->T):T=pool.connection.use(block)
 private fun <T> tx(block:(Connection)->T):T=pool.connection.use{c->c.autoCommit=false;try{val v=block(c);c.commit();v}catch(e:Throwable){c.rollback();throw e}finally{c.autoCommit=true}}
 fun isProvisioned():Boolean=read{c->c.createStatement().use{s->s.executeQuery("select exists(select 1 from app_users where role_code='SUPER_ADMIN' and is_active)").use{r->r.next();r.getBoolean(1)}}}
 fun createOwner(name:String,email:String,hash:String)=tx{c->
  c.createStatement().use{it.execute("select pg_advisory_xact_lock(9283746501)")}
  c.createStatement().use{s->s.executeQuery("select exists(select 1 from app_users where role_code='SUPER_ADMIN' and is_active)").use{r->r.next();check(!r.getBoolean(1)){"تم تأسيس المالك مسبقاً."}}}
  val id=java.util.UUID.randomUUID().toString()
  c.prepareStatement("insert into app_users(id,full_name,email,password_hash,role_code,is_active) values (?::uuid,?,?,?,'SUPER_ADMIN',true)").use{p->p.setString(1,id);p.setString(2,name);p.setString(3,email);p.setString(4,hash);p.executeUpdate()}
  c.prepareStatement("insert into audit_logs(actor_id,action,entity_type,entity_id) values (?::uuid,'SYSTEM_OWNER_PROVISIONED','app_users',?::uuid)").use{p->p.setString(1,id);p.setString(2,id);p.executeUpdate()}
  LocalUser(id,name,"SUPER_ADMIN",hash,true)
 }
 fun identityRequired():Boolean=read{c->c.createStatement().use{s->s.executeQuery("select setup_completed from store_settings where id=1").use{r->r.next();!r.getBoolean(1)}}}
 fun saveIdentity(actor:String,r:StoreIdentityRequest)=tx{c->
  c.prepareStatement("update store_settings set store_name=?,description=?,phone=?,address=?,city=?,primary_color=?,secondary_color=?,accent_color=?,setup_completed=true,updated_at=now() where id=1").use{p->
   p.setString(1,r.storeName.trim());p.setString(2,r.description);p.setString(3,r.phone);p.setString(4,r.address);p.setString(5,r.city);p.setString(6,r.primaryColor.uppercase());p.setString(7,r.secondaryColor.uppercase());p.setString(8,r.accentColor.uppercase());check(p.executeUpdate()==1){"لم يتم العثور على إعدادات المتجر."}
  }
  c.prepareStatement("insert into audit_logs(actor_id,action,entity_type,details) values(?::uuid,'STORE_IDENTITY_UPDATED','store_settings',jsonb_build_object('storeName',?))").use{p->p.setString(1,actor);p.setString(2,r.storeName.trim());p.executeUpdate()}
 }
 fun findUser(identifier:String):LocalUser?=read{c->c.prepareStatement("select id::text,full_name,role_code,password_hash,is_active from app_users where lower(email)=? or lower(coalesce(username,''))=? limit 1").use{p->p.setString(1,identifier.lowercase());p.setString(2,identifier.lowercase());p.executeQuery().use{r->if(!r.next())null else LocalUser(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5))}}}
 fun currentUser(userId:String):LocalUser?=read{c->
  c.prepareStatement("select id::text,full_name,role_code,password_hash,is_active from app_users where id=?::uuid").use{p->
   p.setString(1,userId)
   p.executeQuery().use{r->if(!r.next())null else LocalUser(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5))}
  }
 }
 fun createSession(userId:String):String=tx{c->
  val id=java.util.UUID.randomUUID().toString()
  c.prepareStatement("insert into user_sessions(id,user_id,expires_at) values(?::uuid,?::uuid,now()+interval '8 hours')").use{p->p.setString(1,id);p.setString(2,userId);p.executeUpdate()}
  id
 }
 fun isSessionActive(sessionId:String):Boolean=runCatching{read{c->c.prepareStatement("select exists(select 1 from user_sessions s join app_users u on u.id=s.user_id where s.id=?::uuid and s.revoked_at is null and s.expires_at>now() and u.is_active)").use{p->p.setString(1,sessionId);p.executeQuery().use{it.next();it.getBoolean(1)}}}}.getOrDefault(false)
 fun revokeSession(sessionId:String,userId:String){read{c->c.prepareStatement("update user_sessions set revoked_at=now() where id=?::uuid and user_id=?::uuid and revoked_at is null").use{p->p.setString(1,sessionId);p.setString(2,userId);p.executeUpdate()}}}
 fun userHasRole(userId:String,role:String):Boolean=read{c->c.prepareStatement("select exists(select 1 from app_users where id=?::uuid and role_code=? and is_active)").use{p->p.setString(1,userId);p.setString(2,role);p.executeQuery().use{it.next();it.getBoolean(1)}}}
 fun hasPermission(userId:String,permission:String):Boolean=read{c->c.prepareStatement("select exists(select 1 from app_users u join role_permissions rp on rp.role_code=u.role_code where u.id=?::uuid and u.is_active and rp.permission_code=?)").use{p->p.setString(1,userId);p.setString(2,permission);p.executeQuery().use{it.next();it.getBoolean(1)}}}
 fun loginBlocked(identifierHash:String):Boolean=read{c->c.prepareStatement("select coalesce((select locked_until>now() from auth_login_attempts where identifier_hash=?),false)").use{p->p.setString(1,identifierHash);p.executeQuery().use{it.next();it.getBoolean(1)}}}
 fun recordLoginFailure(identifierHash:String){read{c->c.prepareStatement("""insert into auth_login_attempts(identifier_hash,failed_attempts,window_started_at,locked_until,updated_at)
 values(?,1,now(),null,now())
 on conflict(identifier_hash) do update set
 failed_attempts=case when auth_login_attempts.window_started_at < now()-interval '15 minutes' then 1 else auth_login_attempts.failed_attempts+1 end,
 window_started_at=case when auth_login_attempts.window_started_at < now()-interval '15 minutes' then now() else auth_login_attempts.window_started_at end,
 locked_until=case when auth_login_attempts.window_started_at < now()-interval '15 minutes' then null when auth_login_attempts.failed_attempts+1>=5 then now()+interval '15 minutes' else auth_login_attempts.locked_until end,
 updated_at=now()""").use{p->p.setString(1,identifierHash);p.executeUpdate()}}}
 fun clearLoginFailures(identifierHash:String){read{c->c.prepareStatement("delete from auth_login_attempts where identifier_hash=?").use{p->p.setString(1,identifierHash);p.executeUpdate()}}}
 fun listEmployees():List<EmployeeDto> =read{c->c.createStatement().use{s->s.executeQuery("select u.id::text,u.full_name,u.email,u.username,u.phone,u.role_code,e.employee_code,e.job_title,u.is_active from app_users u join employees e on e.user_id=u.id order by u.full_name").use{q->buildList{while(q.next())add(EmployeeDto(q.getString(1),q.getString(2),q.getString(3),q.getString(4),q.getString(5),q.getString(6),q.getString(7),q.getString(8),q.getBoolean(9)))}}}}
 fun createEmployee(actor:String,r:EmployeeRequest,passwordHash:String):EmployeeDto=tx{c->
  check(r.role in setOf("ADMIN","SALES","WAREHOUSE","ACCOUNTANT","CUSTOMER")){"الدور المطلوب غير مسموح."}
  val actorRole=c.prepareStatement("select role_code from app_users where id=?::uuid and is_active").use{p->p.setString(1,actor);p.executeQuery().use{q->check(q.next()){"الحساب الإداري غير نشط."};q.getString(1)}}
  if(r.role=="ADMIN")check(actorRole=="SUPER_ADMIN"){"إنشاء مدير يتطلب صلاحية المالك الرئيسي."}
  val userId=java.util.UUID.randomUUID().toString()
  c.prepareStatement("insert into app_users(id,full_name,email,username,phone,password_hash,role_code,is_active) values(?::uuid,?,?,?,?,?,?,true)").use{p->
   p.setString(1,userId);p.setString(2,r.fullName.trim());p.setString(3,r.email.trim().lowercase());p.setString(4,r.username?.trim()?.lowercase());p.setString(5,r.phone);p.setString(6,passwordHash);p.setString(7,r.role);p.executeUpdate()
  }
  c.prepareStatement("insert into employees(user_id,employee_code,phone,job_title,created_by) values(?::uuid,?,?,?,?::uuid)").use{p->p.setString(1,userId);p.setString(2,r.employeeCode.trim());p.setString(3,r.phone);p.setString(4,r.jobTitle);p.setString(5,actor);p.executeUpdate()}
  c.prepareStatement("insert into audit_logs(actor_id,action,entity_type,entity_id,details) values(?::uuid,'EMPLOYEE_CREATED','app_users',?::uuid,jsonb_build_object('role',?,'employeeCode',?))").use{p->p.setString(1,actor);p.setString(2,userId);p.setString(3,r.role);p.setString(4,r.employeeCode);p.executeUpdate()}
  EmployeeDto(userId,r.fullName,r.email,r.username,r.phone,r.role,r.employeeCode,r.jobTitle,true)
 }
 fun setEmployeeActive(actor:String,userId:String,active:Boolean){tx{c->
  val targetRole=c.prepareStatement("select role_code from app_users where id=?::uuid for update").use{p->p.setString(1,userId);p.executeQuery().use{q->check(q.next()){"الموظف غير موجود."};q.getString(1)}}
  check(targetRole!="SUPER_ADMIN"&&actor!=userId){"لا يمكن تعطيل المالك الرئيسي أو حسابك الحالي."}
  c.prepareStatement("update app_users set is_active=? where id=?::uuid").use{p->p.setBoolean(1,active);p.setString(2,userId);p.executeUpdate()}
  if(!active)c.prepareStatement("update user_sessions set revoked_at=now() where user_id=?::uuid and revoked_at is null").use{p->p.setString(1,userId);p.executeUpdate()}
  c.prepareStatement("insert into audit_logs(actor_id,action,entity_type,entity_id,details) values(?::uuid,?,'app_users',?::uuid,jsonb_build_object('isActive',?))").use{p->p.setString(1,actor);p.setString(2,if(active)"EMPLOYEE_ACTIVATED" else "EMPLOYEE_DEACTIVATED");p.setString(3,userId);p.setBoolean(4,active);p.executeUpdate()}
 }}
 fun setEmployeeRole(actor:String,userId:String,newRole:String){tx{c->
  check(newRole in setOf("ADMIN","SALES","WAREHOUSE","ACCOUNTANT","CUSTOMER")){"الدور الجديد غير مسموح."}
  val actorRole=c.prepareStatement("select role_code from app_users where id=?::uuid and is_active").use{p->p.setString(1,actor);p.executeQuery().use{q->check(q.next()){"الحساب الإداري غير نشط."};q.getString(1)}}
  if(newRole=="ADMIN")check(actorRole=="SUPER_ADMIN"){"تعيين المدير يتطلب المالك الرئيسي."}
  val targetRole=c.prepareStatement("select role_code from app_users where id=?::uuid for update").use{p->p.setString(1,userId);p.executeQuery().use{q->check(q.next()){"الموظف غير موجود."};q.getString(1)}}
  check(targetRole!="SUPER_ADMIN"){"لا يمكن تغيير دور المالك الرئيسي."}
  c.prepareStatement("update app_users set role_code=? where id=?::uuid").use{p->p.setString(1,newRole);p.setString(2,userId);p.executeUpdate()}
  // Role claims in already-issued JWTs must not outlive a role change.
  c.prepareStatement("update user_sessions set revoked_at=now() where user_id=?::uuid and revoked_at is null").use{p->p.setString(1,userId);p.executeUpdate()}
  c.prepareStatement("insert into audit_logs(actor_id,action,entity_type,entity_id,details) values(?::uuid,'EMPLOYEE_ROLE_CHANGED','app_users',?::uuid,jsonb_build_object('previousRole',?,'role',?))").use{p->p.setString(1,actor);p.setString(2,userId);p.setString(3,targetRole);p.setString(4,newRole);p.executeUpdate()}
 }}

 fun dashboardSummary(): DashboardSummary {
  return read { connection ->
   fun count(table: String): Long {
    return connection.createStatement().use { statement ->
     statement.executeQuery("select count(*) from $table").use { result ->
      result.next()
      result.getLong(1)
     }
    }
   }
   DashboardSummary(count("products"),count("orders"),count("customers"),count("warehouses"))
  }
 }
 fun createSale(actor:String,r:SaleRequest):SaleResult=tx{c->
  val requestHash=idempotencyHash(listOf("POS_SALE",r.warehouseId,r.customerId.orEmpty(),java.math.BigDecimal.valueOf(r.paidAmount).stripTrailingZeros().toPlainString(),r.paymentMethod,r.items.groupBy{it.productId}.toSortedMap().entries.joinToString(";"){(id,items)->id+":"+items.fold(java.math.BigDecimal.ZERO){sum,item->sum.add(java.math.BigDecimal.valueOf(item.quantity))}.stripTrailingZeros().toPlainString()}).joinToString("|"))
  c.prepareStatement("select pg_advisory_xact_lock(hashtextextended(?,0))").use{p->p.setString(1,r.idempotencyKey);p.execute()}
  c.prepareStatement("select actor_id::text,operation,response_json->>'orderId',response_json->>'orderNumber',response_json->>'totalAmount',response_json->>'paidAmount',response_json->>'status',response_json->>'requestHash' from idempotency_keys where key=?").use{p->
   p.setString(1,r.idempotencyKey)
   p.executeQuery().use{q->if(q.next()){
    check(q.getString(1)==actor&&q.getString(2)=="POS_SALE"){"مفتاح العملية مستخدم لعملية أخرى."}
    check(q.getString(8)==requestHash){"مفتاح العملية أُعيد استخدامه ببيانات بيع مختلفة."}
    return@tx SaleResult(q.getString(3),q.getString(4),q.getString(5),q.getString(6),q.getString(7),true)
   }}
  }
  check(r.paymentMethod in setOf("cash","bank_transfer","card","other")){"طريقة الدفع غير مدعومة."}
  c.prepareStatement("select 1 from warehouses where id=?::uuid and is_active").use{p->p.setString(1,r.warehouseId);p.executeQuery().use{q->check(q.next()){"المخزن غير موجود أو غير نشط."}}}
  if(r.customerId!=null){
   c.prepareStatement("select 1 from customers where id=?::uuid and is_active").use{p->p.setString(1,r.customerId);p.executeQuery().use{q->check(q.next()){"العميل غير موجود أو موقوف."}}}
  }
  val merged=r.items.groupBy{it.productId}.toSortedMap().mapValues{(_,lines)->lines.fold(java.math.BigDecimal.ZERO){sum,line->sum.add(java.math.BigDecimal.valueOf(line.quantity))}}
  val orderId=java.util.UUID.randomUUID().toString()
  val orderNumber="POS-"+java.time.LocalDate.now().toString().replace("-","")+"-"+orderId.take(8).uppercase()
  var subtotal=java.math.BigDecimal.ZERO
  val products=mutableListOf<Pair<ProductSaleData,java.math.BigDecimal>>()
  for((productId,quantity) in merged){
   check(quantity.signum()>0){"كمية الصنف غير صحيحة."}
   val product=c.prepareStatement("select id::text,sku,name,sale_price,cost_price,track_stock from products where id=?::uuid and is_active for share").use{p->
    p.setString(1,productId)
    p.executeQuery().use{q->check(q.next()){"أحد المنتجات غير موجود أو موقوف."};ProductSaleData(q.getString(1),q.getString(2),q.getString(3),q.getBigDecimal(4),q.getBigDecimal(5),q.getBoolean(6))}
   }
   subtotal=subtotal.add(product.salePrice.multiply(quantity))
   products.add(product to quantity)
  }
  val total=subtotal.setScale(2,java.math.RoundingMode.HALF_UP)
  val paid=java.math.BigDecimal.valueOf(r.paidAmount).setScale(2,java.math.RoundingMode.HALF_UP)
  check(paid<=total){"المبلغ المدفوع أكبر من قيمة الفاتورة."}
  if(paid<total)check(!r.customerId.isNullOrBlank()){"يلزم تحديد العميل عند البيع الآجل."}
  c.prepareStatement("insert into orders(id,order_number,customer_id,status,payment_status,currency,subtotal,discount_amount,shipping_amount,total_amount,paid_amount,created_by) values(?::uuid,?,?::uuid,'COMPLETED',?,'YER',?,0,0,?,?,?::uuid)").use{p->
   p.setString(1,orderId);p.setString(2,orderNumber);p.setString(3,r.customerId)
   p.setString(4,if(paid==total)"PAID" else if(paid.signum()>0)"PARTIAL" else "UNPAID")
   p.setBigDecimal(5,total);p.setBigDecimal(6,total);p.setBigDecimal(7,paid);p.setString(8,actor);p.executeUpdate()
  }
  for((product,quantity) in products){
   val lineTotal=product.salePrice.multiply(quantity).setScale(2,java.math.RoundingMode.HALF_UP)
   c.prepareStatement("insert into order_items(order_id,product_id,product_name_snapshot,sku_snapshot,quantity,unit_price,unit_cost_snapshot,discount_amount,line_total) values(?::uuid,?::uuid,?,?,?,?,?,0,?)").use{p->
    p.setString(1,orderId);p.setString(2,product.id);p.setString(3,product.name);p.setString(4,product.sku)
    p.setBigDecimal(5,quantity);p.setBigDecimal(6,product.salePrice);p.setBigDecimal(7,product.costPrice);p.setBigDecimal(8,lineTotal);p.executeUpdate()
   }
   if(product.trackStock){
    c.prepareStatement("insert into warehouse_stock(warehouse_id,product_id,quantity,reserved_quantity) values(?::uuid,?::uuid,0,0) on conflict do nothing").use{p->p.setString(1,r.warehouseId);p.setString(2,product.id);p.executeUpdate()}
    val balance=c.prepareStatement("select quantity,reserved_quantity from warehouse_stock where warehouse_id=?::uuid and product_id=?::uuid for update").use{p->
     p.setString(1,r.warehouseId);p.setString(2,product.id)
     p.executeQuery().use{q->check(q.next()){"رصيد المخزون غير متاح."};q.getBigDecimal(1) to q.getBigDecimal(2)}
    }
    val available=balance.first.subtract(balance.second)
    check(available>=quantity){"المخزون غير كافٍ للصنف "+product.name+"."}
    val after=balance.first.subtract(quantity)
    c.prepareStatement("update warehouse_stock set quantity=?,updated_at=now() where warehouse_id=?::uuid and product_id=?::uuid").use{p->
     p.setBigDecimal(1,after);p.setString(2,r.warehouseId);p.setString(3,product.id);p.executeUpdate()
    }
    c.prepareStatement("insert into stock_movements(warehouse_id,product_id,movement_type,quantity_delta,quantity_before,quantity_after,reference_type,reference_id,idempotency_key,notes,created_by) values(?::uuid,?::uuid,'SALE',?,?,?,'ORDER',?::uuid,?,?,?::uuid)").use{p->
     p.setString(1,r.warehouseId);p.setString(2,product.id);p.setBigDecimal(3,quantity.negate());p.setBigDecimal(4,balance.first);p.setBigDecimal(5,after)
     p.setString(6,orderId);p.setString(7,r.idempotencyKey+":"+product.id);p.setString(8,"POS "+orderNumber);p.setString(9,actor);p.executeUpdate()
    }
   }
  }
  if(paid.signum()>0){
   c.prepareStatement("insert into payments(payment_number,order_id,customer_id,payment_method,amount,status,reviewed_by,reviewed_at) values(?,?,?::uuid,?,?,'APPROVED',?::uuid,now())").use{p->
    p.setString(1,"RCPT-"+orderId.take(10).uppercase());p.setString(2,orderId);p.setString(3,r.customerId);p.setString(4,r.paymentMethod);p.setBigDecimal(5,paid);p.setString(6,actor);p.executeUpdate()
   }
  }
  fun accountId(code:String):String=c.prepareStatement("select id::text from accounts where code=? and is_active").use{p->p.setString(1,code);p.executeQuery().use{q->check(q.next()){"الحساب المحاسبي غير موجود: "+code};q.getString(1)}}
  val revenueAccount=accountId("4000")
  val cashAccountCode=when(r.paymentMethod){"cash"->"1000";"bank_transfer"->"1010";"card"->"1020";else->"1030"}
  val cashAccount=if(paid.signum()>0)accountId(cashAccountCode) else ""
  val receivableAccount=if(total>paid)accountId("1200") else ""
  val inventoryAccount=accountId("1300")
  val cogsAccount=accountId("5000")
  val cogs=products.filter{it.first.trackStock}.fold(java.math.BigDecimal.ZERO){sum,pair->sum.add(pair.first.costPrice.multiply(pair.second))}.setScale(2,java.math.RoundingMode.HALF_UP)
  val entryId=java.util.UUID.randomUUID().toString()
  val entryNumber="JE-POS-"+orderId.take(12).uppercase()
  c.prepareStatement("insert into journal_entries(id,entry_number,entry_date,description,source_type,source_id,status,created_by,posted_at) values(?::uuid,?,current_date,?,'POS_SALE',?::uuid,'POSTED',?::uuid,now())").use{p->p.setString(1,entryId);p.setString(2,entryNumber);p.setString(3,"ترحيل فاتورة بيع "+orderNumber);p.setString(4,orderId);p.setString(5,actor);p.executeUpdate()}
  fun journalLine(account:String,description:String,debit:java.math.BigDecimal,credit:java.math.BigDecimal){
   c.prepareStatement("insert into journal_lines(entry_id,account_id,description,debit,credit) values(?::uuid,?::uuid,?,?,?)").use{p->p.setString(1,entryId);p.setString(2,account);p.setString(3,description);p.setBigDecimal(4,debit);p.setBigDecimal(5,credit);p.executeUpdate()}
  }
  if(paid.signum()>0)journalLine(cashAccount,"تحصيل فاتورة "+orderNumber,paid,java.math.BigDecimal.ZERO)
  if(total>paid)journalLine(receivableAccount,"ذمم فاتورة "+orderNumber,total.subtract(paid),java.math.BigDecimal.ZERO)
  journalLine(revenueAccount,"إيرادات فاتورة "+orderNumber,java.math.BigDecimal.ZERO,total)
  if(cogs.signum()>0){
   journalLine(cogsAccount,"تكلفة بضاعة فاتورة "+orderNumber,cogs,java.math.BigDecimal.ZERO)
   journalLine(inventoryAccount,"تخفيض المخزون لفاتورة "+orderNumber,java.math.BigDecimal.ZERO,cogs)
  }
  c.prepareStatement("update orders set accounting_entry_id=?::uuid where id=?::uuid").use{p->p.setString(1,entryId);p.setString(2,orderId);p.executeUpdate()}
  val result=SaleResult(orderId,orderNumber,total.toPlainString(),paid.toPlainString(),"COMPLETED")
  c.prepareStatement("insert into idempotency_keys(key,actor_id,operation,response_json) values(?,?::uuid,'POS_SALE',jsonb_build_object('orderId',?,'orderNumber',?,'totalAmount',?,'paidAmount',?,'status','COMPLETED','requestHash',?))").use{p->
   p.setString(1,r.idempotencyKey);p.setString(2,actor);p.setString(3,orderId);p.setString(4,orderNumber);p.setString(5,total.toPlainString());p.setString(6,paid.toPlainString());p.setString(7,requestHash);p.executeUpdate()
  }
  c.prepareStatement("insert into audit_logs(actor_id,action,entity_type,entity_id,details) values(?::uuid,'POS_SALE_CREATED','orders',?::uuid,jsonb_build_object('orderNumber',?,'total',?,'paid',?))").use{p->
   p.setString(1,actor);p.setString(2,orderId);p.setString(3,orderNumber);p.setString(4,total.toPlainString());p.setString(5,paid.toPlainString());p.executeUpdate()
  }
  result
 }

 @kotlinx.serialization.Serializable data class OrderResult(val orderId:String,val orderNumber:String,val totalAmount:String,val status:String,val replayed:Boolean=false)
 @kotlinx.serialization.Serializable data class OrderListDto(val id:String,val orderNumber:String,val customerName:String?,val status:String,val totalAmount:String,val paymentStatus:String,val createdAt:String)
 fun listOrders():List<OrderListDto> =read{c->c.createStatement().use{s->s.executeQuery("select o.id::text,o.order_number,c.full_name,o.status,o.total_amount::text,o.payment_status,o.created_at::text from orders o left join customers c on c.id=o.customer_id where o.status in ('DRAFT','CONFIRMED','CANCELLED','FULFILLED') order by o.created_at desc limit 500").use{q->buildList{while(q.next())add(OrderListDto(q.getString(1),q.getString(2),q.getString(3),q.getString(4),q.getString(5),q.getString(6),q.getString(7)))}}}}
 @kotlinx.serialization.Serializable data class OrderLineRequest(val productId:String,val quantity:Double)
 @kotlinx.serialization.Serializable data class OrderCreateRequest(val warehouseId:String,val customerId:String?=null,val discountAmount:Double=0.0,val shippingAmount:Double=0.0,val notes:String?=null,val items:List<OrderLineRequest>,val idempotencyKey:String)

 fun createOrder(actor:String,r:OrderCreateRequest):OrderResult=tx{c->
  val requestHash=idempotencyHash(listOf("ORDER_CREATE",r.warehouseId,r.customerId.orEmpty(),java.math.BigDecimal.valueOf(r.discountAmount).stripTrailingZeros().toPlainString(),java.math.BigDecimal.valueOf(r.shippingAmount).stripTrailingZeros().toPlainString(),r.notes.orEmpty(),r.items.groupBy{it.productId}.toSortedMap().entries.joinToString(";"){(id,items)->id+":"+items.fold(java.math.BigDecimal.ZERO){sum,item->sum.add(java.math.BigDecimal.valueOf(item.quantity))}.stripTrailingZeros().toPlainString()}).joinToString("|"))
  c.prepareStatement("select pg_advisory_xact_lock(hashtextextended(?,0))").use{p->p.setString(1,r.idempotencyKey);p.execute()}
  c.prepareStatement("select k.actor_id::text,k.operation,k.response_json->>'orderId',k.response_json->>'orderNumber',k.response_json->>'totalAmount',o.status,k.response_json->>'requestHash' from idempotency_keys k join orders o on o.id=(k.response_json->>'orderId')::uuid where k.key=?").use{p->
   p.setString(1,r.idempotencyKey);p.executeQuery().use{q->if(q.next()){
    check(q.getString(1)==actor&&q.getString(2)=="ORDER_CREATE"){"مفتاح العملية مستخدم لعملية أخرى."}
    check(q.getString(7)==requestHash){"مفتاح العملية أُعيد استخدامه ببيانات طلب مختلفة."}
    return@tx OrderResult(q.getString(3),q.getString(4),q.getString(5),q.getString(6),true)
   }}
  }
  c.prepareStatement("select 1 from warehouses where id=?::uuid and is_active").use{p->p.setString(1,r.warehouseId);p.executeQuery().use{q->check(q.next()){"المخزن غير موجود أو غير نشط."}}}
  if(r.customerId!=null)c.prepareStatement("select 1 from customers where id=?::uuid and is_active").use{p->p.setString(1,r.customerId);p.executeQuery().use{q->check(q.next()){"العميل غير موجود أو موقوف."}}}
  val grouped=r.items.groupBy{it.productId}.toSortedMap().mapValues{(_,v)->v.fold(java.math.BigDecimal.ZERO){a,x->a.add(java.math.BigDecimal.valueOf(x.quantity))}}
  val orderId=java.util.UUID.randomUUID().toString()
  val number="ORD-"+java.time.LocalDate.now(java.time.ZoneId.of("Asia/Aden")).toString().replace("-","")+"-"+orderId.take(8).uppercase()
  val products=grouped.map{(id,qty)->
   val product=c.prepareStatement("select id::text,sku,name,sale_price,cost_price,track_stock from products where id=?::uuid and is_active for share").use{p->p.setString(1,id);p.executeQuery().use{q->check(q.next()){"منتج غير موجود أو موقوف."};ProductSaleData(q.getString(1),q.getString(2),q.getString(3),q.getBigDecimal(4),q.getBigDecimal(5),q.getBoolean(6))}}
   product to qty
  }
  var subtotal=java.math.BigDecimal.ZERO
  for((p,q) in products)subtotal=subtotal.add(p.salePrice.multiply(q))
  subtotal=subtotal.setScale(2,java.math.RoundingMode.HALF_UP)
  val discount=java.math.BigDecimal.valueOf(r.discountAmount).setScale(2,java.math.RoundingMode.HALF_UP)
  val shipping=java.math.BigDecimal.valueOf(r.shippingAmount).setScale(2,java.math.RoundingMode.HALF_UP)
  check(discount.signum()>=0&&discount<=subtotal&&shipping.signum()>=0){"الخصم أو الشحن غير صحيح."}
  val total=subtotal.subtract(discount).add(shipping).setScale(2,java.math.RoundingMode.HALF_UP)
  check(total.signum()>0){"إجمالي الطلب يجب أن يكون موجباً."}
  c.prepareStatement("insert into orders(id,order_number,customer_id,warehouse_id,idempotency_key,status,payment_status,currency,subtotal,discount_amount,shipping_amount,total_amount,paid_amount,notes,created_by) values(?::uuid,?,?::uuid,?::uuid,?,'DRAFT','UNPAID','YER',?,?,?,?,0,?,?::uuid)").use{p->
   p.setString(1,orderId);p.setString(2,number);p.setString(3,r.customerId);p.setString(4,r.warehouseId);p.setString(5,r.idempotencyKey);p.setBigDecimal(6,subtotal);p.setBigDecimal(7,discount);p.setBigDecimal(8,shipping);p.setBigDecimal(9,total);p.setString(10,r.notes);p.setString(11,actor);p.executeUpdate()
  }
  for((p,q) in products)c.prepareStatement("insert into order_items(order_id,product_id,product_name_snapshot,sku_snapshot,quantity,unit_price,unit_cost_snapshot,discount_amount,line_total) values(?::uuid,?::uuid,?,?,?,?,?,0,?)").use{x->x.setString(1,orderId);x.setString(2,p.id);x.setString(3,p.name);x.setString(4,p.sku);x.setBigDecimal(5,q);x.setBigDecimal(6,p.salePrice);x.setBigDecimal(7,p.costPrice);x.setBigDecimal(8,p.salePrice.multiply(q).setScale(2,java.math.RoundingMode.HALF_UP));x.executeUpdate()}
  c.prepareStatement("insert into order_status_history(order_id,new_status,changed_by,reason) values(?::uuid,'DRAFT',?::uuid,'إنشاء الطلب')").use{p->p.setString(1,orderId);p.setString(2,actor);p.executeUpdate()}
  c.prepareStatement("insert into idempotency_keys(key,actor_id,operation,response_json) values(?,?::uuid,'ORDER_CREATE',jsonb_build_object('orderId',?,'orderNumber',?,'totalAmount',?,'requestHash',?))").use{p->p.setString(1,r.idempotencyKey);p.setString(2,actor);p.setString(3,orderId);p.setString(4,number);p.setString(5,total.toPlainString());p.setString(6,requestHash);p.executeUpdate()}
  c.prepareStatement("insert into audit_logs(actor_id,action,entity_type,entity_id) values(?::uuid,'ORDER_CREATED','orders',?::uuid)").use{p->p.setString(1,actor);p.setString(2,orderId);p.executeUpdate()}
  OrderResult(orderId,number,total.toPlainString(),"DRAFT")
 }

 fun transitionOrder(actor:String,orderId:String,action:String):OrderResult=tx{c->
  val row=c.prepareStatement("select order_number,status,warehouse_id::text,total_amount::text from orders where id=?::uuid for update").use{p->p.setString(1,orderId);p.executeQuery().use{q->check(q.next()){"الطلب غير موجود."};listOf(q.getString(1),q.getString(2),q.getString(3),q.getString(4))}}
  val number=row[0];val status=row[1];val warehouse=row[2]
  val next=when(action){
   "CONFIRM"->{
    check(status=="DRAFT"){"لا يمكن تأكيد الطلب إلا من حالة المسودة."}
    val items=c.prepareStatement("select oi.product_id::text,oi.quantity,p.track_stock from order_items oi join products p on p.id=oi.product_id where oi.order_id=?::uuid order by oi.product_id").use{p->p.setString(1,orderId);p.executeQuery().use{q->buildList{while(q.next())add(Triple(q.getString(1),q.getBigDecimal(2),q.getBoolean(3)))}}}
    check(items.isNotEmpty()){"الطلب لا يحتوي على أصناف."}
    for((product,qty,tracked) in items)if(tracked){
     c.prepareStatement("insert into warehouse_stock(warehouse_id,product_id,quantity,reserved_quantity) values(?::uuid,?::uuid,0,0) on conflict do nothing").use{p->p.setString(1,warehouse);p.setString(2,product);p.executeUpdate()}
     val n=c.prepareStatement("update warehouse_stock set reserved_quantity=reserved_quantity+?,updated_at=now() where warehouse_id=?::uuid and product_id=?::uuid and quantity-reserved_quantity>=?").use{p->p.setBigDecimal(1,qty);p.setString(2,warehouse);p.setString(3,product);p.setBigDecimal(4,qty);p.executeUpdate()}
     check(n==1){"المخزون المتاح غير كافٍ لأحد أصناف الطلب."}
     c.prepareStatement("insert into stock_reservations(order_id,warehouse_id,product_id,quantity,status) values(?::uuid,?::uuid,?,?,'ACTIVE')").use{p->p.setString(1,orderId);p.setString(2,warehouse);p.setString(3,product);p.setBigDecimal(4,qty);p.executeUpdate()}
    }
    "CONFIRMED"
   }
   "CANCEL"->{
    check(status=="DRAFT"||status=="CONFIRMED"){"لا يمكن إلغاء الطلب في حالته الحالية."}
    val active=c.prepareStatement("select product_id::text,quantity from stock_reservations where order_id=?::uuid and status='ACTIVE' order by product_id").use{p->p.setString(1,orderId);p.executeQuery().use{q->buildList{while(q.next())add(q.getString(1) to q.getBigDecimal(2))}}}
    for((product,qty) in active){val n=c.prepareStatement("update warehouse_stock set reserved_quantity=reserved_quantity-?,updated_at=now() where warehouse_id=?::uuid and product_id=?::uuid and reserved_quantity>=?").use{p->p.setBigDecimal(1,qty);p.setString(2,warehouse);p.setString(3,product);p.setBigDecimal(4,qty);p.executeUpdate()};check(n==1){"فشل تحرير الحجز؛ يلزم فحص المخزون."}}
    c.prepareStatement("update stock_reservations set status='RELEASED' where order_id=?::uuid and status='ACTIVE'").use{p->p.setString(1,orderId);p.executeUpdate()}
    "CANCELLED"
   }
   "FULFILL"->{
    check(status=="CONFIRMED"){"لا يمكن صرف المخزون إلا لطلب مؤكد."}
    val active=c.prepareStatement("select product_id::text,quantity from stock_reservations where order_id=?::uuid and status='ACTIVE' order by product_id").use{p->p.setString(1,orderId);p.executeQuery().use{q->buildList{while(q.next())add(q.getString(1) to q.getBigDecimal(2))}}}
    val expected=c.prepareStatement("select count(*) from order_items oi join products p on p.id=oi.product_id where oi.order_id=?::uuid and p.track_stock").use{p->p.setString(1,orderId);p.executeQuery().use{q->q.next();q.getInt(1)}}
    check(active.size==expected){"عدد حجوزات المخزون لا يطابق أصناف الطلب؛ أوقف التجهيز وافحص البيانات."}
    for((product,qty) in active){
     val before=c.prepareStatement("select quantity,reserved_quantity from warehouse_stock where warehouse_id=?::uuid and product_id=?::uuid for update").use{p->p.setString(1,warehouse);p.setString(2,product);p.executeQuery().use{q->check(q.next()){"رصيد المخزون غير موجود."};q.getBigDecimal(1) to q.getBigDecimal(2)}}
     check(before.first>=qty&&before.second>=qty){"رصيد المخزون لا يطابق الحجز؛ أوقف العملية وافحصه."}
     val after=before.first.subtract(qty)
     c.prepareStatement("update warehouse_stock set quantity=?,reserved_quantity=reserved_quantity-?,updated_at=now() where warehouse_id=?::uuid and product_id=?::uuid").use{p->p.setBigDecimal(1,after);p.setBigDecimal(2,qty);p.setString(3,warehouse);p.setString(4,product);p.executeUpdate()}
     c.prepareStatement("insert into stock_movements(warehouse_id,product_id,movement_type,quantity_delta,quantity_before,quantity_after,reference_type,reference_id,idempotency_key,notes,created_by) values(?::uuid,?::uuid,'ORDER_FULFILL',?,?,?,'ORDER',?::uuid,?,?,?::uuid)").use{p->p.setString(1,warehouse);p.setString(2,product);p.setBigDecimal(3,qty.negate());p.setBigDecimal(4,before.first);p.setBigDecimal(5,after);p.setString(6,orderId);p.setString(7,"ORDER_FULFILL:"+orderId+":"+product);p.setString(8,"تجهيز الطلب "+number);p.setString(9,actor);p.executeUpdate()}
    }
    c.prepareStatement("update stock_reservations set status='CONSUMED' where order_id=?::uuid and status='ACTIVE'").use{p->p.setString(1,orderId);p.executeUpdate()}
    "FULFILLED"
   }
   else->throw IllegalArgumentException("إجراء الطلب غير مدعوم.")
  }
  c.prepareStatement("update orders set status=?,updated_at=now() where id=?::uuid").use{p->p.setString(1,next);p.setString(2,orderId);p.executeUpdate()}
  c.prepareStatement("insert into order_status_history(order_id,previous_status,new_status,changed_by,reason) values(?::uuid,?,?,?::uuid,?)").use{p->p.setString(1,orderId);p.setString(2,status);p.setString(3,next);p.setString(4,actor);p.setString(5,action);p.executeUpdate()}
  c.prepareStatement("insert into audit_logs(actor_id,action,entity_type,entity_id,details) values(?::uuid,?,'orders',?::uuid,jsonb_build_object('previousStatus',?,'status',?))").use{p->p.setString(1,actor);p.setString(2,"ORDER_"+next);p.setString(3,orderId);p.setString(4,status);p.setString(5,next);p.executeUpdate()}
  OrderResult(orderId,number,row[3],next)
 }
 fun receivePurchase(actor:String,r:PurchaseRequest):PurchaseResult=tx{c->
  val requestHash=idempotencyHash(listOf("PURCHASE_RECEIVE",r.supplierId,r.warehouseId,java.math.BigDecimal.valueOf(r.paidAmount).stripTrailingZeros().toPlainString(),java.math.BigDecimal.valueOf(r.discountAmount).stripTrailingZeros().toPlainString(),r.paymentMethod,r.notes.orEmpty(),r.items.map{it.productId+":"+java.math.BigDecimal.valueOf(it.quantity).stripTrailingZeros().toPlainString()+":"+java.math.BigDecimal.valueOf(it.unitCost).setScale(2,java.math.RoundingMode.HALF_UP).toPlainString()}.sorted().joinToString(";")).joinToString("|"))
  c.prepareStatement("select pg_advisory_xact_lock(hashtextextended(?,0))").use{p->p.setString(1,r.idempotencyKey);p.execute()}
  c.prepareStatement("select actor_id::text,operation,response_json->>'purchaseId',response_json->>'purchaseNumber',response_json->>'totalAmount',response_json->>'paidAmount',response_json->>'status',response_json->>'requestHash' from idempotency_keys where key=?").use{p->
   p.setString(1,r.idempotencyKey)
   p.executeQuery().use{q->if(q.next()){
    check(q.getString(1)==actor&&q.getString(2)=="PURCHASE_RECEIVE"){"مفتاح العملية مستخدم لعملية أخرى."}
    check(q.getString(8)==requestHash){"مفتاح العملية أُعيد استخدامه ببيانات شراء مختلفة."}
    return@tx PurchaseResult(q.getString(3),q.getString(4),q.getString(5),q.getString(6),q.getString(7),true)
   }}
  }
  check(r.paymentMethod in setOf("cash","bank_transfer","card","other")){"طريقة الدفع غير مدعومة."}
  c.prepareStatement("select 1 from suppliers where id=?::uuid and is_active").use{p->p.setString(1,r.supplierId);p.executeQuery().use{q->check(q.next()){"المورد غير موجود أو موقوف."}}}
  c.prepareStatement("select 1 from warehouses where id=?::uuid and is_active").use{p->p.setString(1,r.warehouseId);p.executeQuery().use{q->check(q.next()){"المخزن غير موجود أو موقوف."}}}
  val lines=mutableListOf<Triple<ProductSaleData,java.math.BigDecimal,java.math.BigDecimal>>()
  var subtotal=java.math.BigDecimal.ZERO
  for(line in r.items){
   val quantity=java.math.BigDecimal.valueOf(line.quantity)
   check(quantity.signum()>0){"كمية الشراء غير صحيحة."}
   val cost=java.math.BigDecimal.valueOf(line.unitCost).setScale(2,java.math.RoundingMode.HALF_UP)
   check(cost.signum()>=0){"تكلفة الوحدة غير صحيحة."}
   val product=c.prepareStatement("select id::text,sku,name,sale_price,cost_price,track_stock from products where id=?::uuid and is_active for share").use{p->
    p.setString(1,line.productId);p.executeQuery().use{q->check(q.next()){"أحد المنتجات غير موجود أو موقوف."};ProductSaleData(q.getString(1),q.getString(2),q.getString(3),q.getBigDecimal(4),q.getBigDecimal(5),q.getBoolean(6))}
   }
   val lineTotal=quantity.multiply(cost).setScale(2,java.math.RoundingMode.HALF_UP)
   subtotal=subtotal.add(lineTotal)
   lines.add(Triple(product,quantity,cost))
  }
  subtotal=subtotal.setScale(2,java.math.RoundingMode.HALF_UP)
  val discount=java.math.BigDecimal.valueOf(r.discountAmount).setScale(2,java.math.RoundingMode.HALF_UP)
  check(discount<=subtotal){"الخصم أكبر من قيمة المشتريات."}
  val total=subtotal.subtract(discount).setScale(2,java.math.RoundingMode.HALF_UP)
  check(total.signum()>0){"إجمالي المشتريات يجب أن يكون أكبر من صفر."}
  val paid=java.math.BigDecimal.valueOf(r.paidAmount).setScale(2,java.math.RoundingMode.HALF_UP)
  check(paid<=total){"المدفوع أكبر من إجمالي المشتريات."}
  val purchaseId=java.util.UUID.randomUUID().toString()
  val number="PUR-"+java.time.LocalDate.now().toString().replace("-","")+"-"+purchaseId.take(8).uppercase()
  c.prepareStatement("insert into purchases(id,purchase_number,supplier_id,warehouse_id,status,subtotal,discount_amount,tax_amount,total_amount,paid_amount,currency,notes,created_by,idempotency_key) values(?::uuid,?,?::uuid,?::uuid,'RECEIVED',?,?,0,?,?,'YER',?,?::uuid,?)").use{p->
   p.setString(1,purchaseId);p.setString(2,number);p.setString(3,r.supplierId);p.setString(4,r.warehouseId);p.setBigDecimal(5,subtotal);p.setBigDecimal(6,discount);p.setBigDecimal(7,total);p.setBigDecimal(8,paid);p.setString(9,r.notes);p.setString(10,actor);p.setString(11,r.idempotencyKey);p.executeUpdate()
  }
  var stockGross=java.math.BigDecimal.ZERO
  var nonStockGross=java.math.BigDecimal.ZERO
  val grouped=lines.groupBy{it.first.id}.toSortedMap()
  for((_,group) in grouped){
   val product=group.first().first
   val quantity=group.fold(java.math.BigDecimal.ZERO){sum,line->sum.add(line.second)}
   val lineGross=group.fold(java.math.BigDecimal.ZERO){sum,line->sum.add(line.second.multiply(line.third))}
   if(product.trackStock)stockGross=stockGross.add(lineGross) else nonStockGross=nonStockGross.add(lineGross)
  }
  for((product,quantity,cost) in lines){
   val lineTotal=quantity.multiply(cost).setScale(2,java.math.RoundingMode.HALF_UP)
   c.prepareStatement("insert into purchase_items(purchase_id,product_id,product_name_snapshot,sku_snapshot,quantity,unit_cost,discount_amount,line_total) values(?::uuid,?::uuid,?,?,?, ?,0,?)").use{p->
    p.setString(1,purchaseId);p.setString(2,product.id);p.setString(3,product.name);p.setString(4,product.sku);p.setBigDecimal(5,quantity);p.setBigDecimal(6,cost);p.setBigDecimal(7,lineTotal);p.executeUpdate()
   }
  }
  for((productId,group) in grouped){
   val product=group.first().first
   if(product.trackStock){
    val quantity=group.fold(java.math.BigDecimal.ZERO){sum,line->sum.add(line.second)}
    c.prepareStatement("insert into warehouse_stock(warehouse_id,product_id,quantity,reserved_quantity) values(?::uuid,?::uuid,0,0) on conflict do nothing").use{p->p.setString(1,r.warehouseId);p.setString(2,productId);p.executeUpdate()}
    val before=c.prepareStatement("select quantity from warehouse_stock where warehouse_id=?::uuid and product_id=?::uuid for update").use{p->p.setString(1,r.warehouseId);p.setString(2,productId);p.executeQuery().use{q->check(q.next()){"رصيد المخزون غير متاح."};q.getBigDecimal(1)}}
    val after=before.add(quantity)
    c.prepareStatement("update warehouse_stock set quantity=?,updated_at=now() where warehouse_id=?::uuid and product_id=?::uuid").use{p->p.setBigDecimal(1,after);p.setString(2,r.warehouseId);p.setString(3,productId);p.executeUpdate()}
    c.prepareStatement("insert into stock_movements(warehouse_id,product_id,movement_type,quantity_delta,quantity_before,quantity_after,reference_type,reference_id,idempotency_key,notes,created_by) values(?::uuid,?::uuid,'PURCHASE',?,?,?,'PURCHASE',?::uuid,?,?,?::uuid)").use{p->
     p.setString(1,r.warehouseId);p.setString(2,productId);p.setBigDecimal(3,quantity);p.setBigDecimal(4,before);p.setBigDecimal(5,after);p.setString(6,purchaseId);p.setString(7,r.idempotencyKey+":"+productId);p.setString(8,"استلام مشتريات "+number);p.setString(9,actor);p.executeUpdate()
    }
   }
  }
  if(paid.signum()>0){
   c.prepareStatement("insert into supplier_payments(payment_number,supplier_id,purchase_id,payment_method,amount,currency,paid_by,notes,idempotency_key) values(?,?,?::uuid,?,?,'YER',?,?,?)").use{p->
    p.setString(1,"SPAY-"+purchaseId.take(10).uppercase());p.setString(2,r.supplierId);p.setString(3,purchaseId);p.setString(4,r.paymentMethod);p.setBigDecimal(5,paid);p.setString(6,actor);p.setString(7,r.notes);p.setString(8,r.idempotencyKey+":payment");p.executeUpdate()
   }
  }
  fun accountId(code:String):String=c.prepareStatement("select id::text from accounts where code=? and is_active").use{p->p.setString(1,code);p.executeQuery().use{q->check(q.next()){"الحساب المحاسبي غير موجود: "+code};q.getString(1)}}
  val inventoryAccount=accountId("1300")
  val operatingExpenseAccount=accountId("6100")
  val payableAccount=if(total>paid)accountId("2000") else ""
  val cashCode=when(r.paymentMethod){"cash"->"1000";"bank_transfer"->"1010";"card"->"1020";else->"1030"}
  val cashAccount=if(paid.signum()>0)accountId(cashCode) else ""
  val inventoryDebit=if(subtotal.signum()>0)stockGross.multiply(total).divide(subtotal,2,java.math.RoundingMode.HALF_UP) else java.math.BigDecimal.ZERO
  val expenseDebit=total.subtract(inventoryDebit)
  val entryId=java.util.UUID.randomUUID().toString()
  val entryNumber="JE-PUR-"+purchaseId.take(12).uppercase()
  c.prepareStatement("insert into journal_entries(id,entry_number,entry_date,description,source_type,source_id,status,created_by,posted_at) values(?::uuid,?,current_date,?,'PURCHASE',?::uuid,'POSTED',?::uuid,now())").use{p->p.setString(1,entryId);p.setString(2,entryNumber);p.setString(3,"ترحيل مشتريات "+number);p.setString(4,purchaseId);p.setString(5,actor);p.executeUpdate()}
  fun line(account:String,desc:String,debit:java.math.BigDecimal,credit:java.math.BigDecimal){
   c.prepareStatement("insert into journal_lines(entry_id,account_id,description,debit,credit) values(?::uuid,?::uuid,?,?,?)").use{p->p.setString(1,entryId);p.setString(2,account);p.setString(3,desc);p.setBigDecimal(4,debit);p.setBigDecimal(5,credit);p.executeUpdate()}
  }
  if(inventoryDebit.signum()>0)line(inventoryAccount,"إضافة مخزون من "+number,inventoryDebit,java.math.BigDecimal.ZERO)
  if(expenseDebit.signum()>0)line(operatingExpenseAccount,"أصناف غير مخزنية من "+number,expenseDebit,java.math.BigDecimal.ZERO)
  if(paid.signum()>0)line(cashAccount,"سداد مشتريات "+number,java.math.BigDecimal.ZERO,paid)
  if(total>paid)line(payableAccount,"ذمم مورد مشتريات "+number,java.math.BigDecimal.ZERO,total.subtract(paid))
  c.prepareStatement("update purchases set accounting_entry_id=?::uuid where id=?::uuid").use{p->p.setString(1,entryId);p.setString(2,purchaseId);p.executeUpdate()}
  val result=PurchaseResult(purchaseId,number,total.toPlainString(),paid.toPlainString(),"RECEIVED")
  c.prepareStatement("insert into idempotency_keys(key,actor_id,operation,response_json) values(?,?::uuid,'PURCHASE_RECEIVE',jsonb_build_object('purchaseId',?,'purchaseNumber',?,'totalAmount',?,'paidAmount',?,'status','RECEIVED','requestHash',?))").use{p->p.setString(1,r.idempotencyKey);p.setString(2,actor);p.setString(3,purchaseId);p.setString(4,number);p.setString(5,total.toPlainString());p.setString(6,paid.toPlainString());p.setString(7,requestHash);p.executeUpdate()}
  c.prepareStatement("insert into audit_logs(actor_id,action,entity_type,entity_id,details) values(?::uuid,'PURCHASE_RECEIVED','purchases',?::uuid,jsonb_build_object('purchaseNumber',?,'total',?,'paid',?))").use{p->p.setString(1,actor);p.setString(2,purchaseId);p.setString(3,number);p.setString(4,total.toPlainString());p.setString(5,paid.toPlainString());p.executeUpdate()}
  result
 }
 fun listExpenseAccounts():List<AccountDto> =read{c->c.createStatement().use{s->s.executeQuery("select id::text,code,name_ar from accounts where account_type='EXPENSE' and is_active and code<>'5000' order by code").use{q->buildList{while(q.next())add(AccountDto(q.getString(1),q.getString(2),q.getString(3)))}}}}
 fun createExpense(actor:String,r:ExpenseRequest):ExpenseResult=tx{c->
  val requestHash=idempotencyHash(listOf("EXPENSE_CREATE",r.expenseCode,java.math.BigDecimal.valueOf(r.amount).setScale(2,java.math.RoundingMode.HALF_UP).toPlainString(),r.description.trim(),r.expenseDate,r.paymentMethod).joinToString("|"))
  c.prepareStatement("select pg_advisory_xact_lock(hashtextextended(?,0))").use{p->p.setString(1,r.idempotencyKey);p.execute()}
  c.prepareStatement("select actor_id::text,operation,response_json->>'expenseId',response_json->>'expenseNumber',response_json->>'amount',response_json->>'journalEntryId',response_json->>'requestHash' from idempotency_keys where key=?").use{p->
   p.setString(1,r.idempotencyKey)
   p.executeQuery().use{q->if(q.next()){
    check(q.getString(1)==actor&&q.getString(2)=="EXPENSE_CREATE"){"مفتاح العملية مستخدم لعملية أخرى."}
    check(q.getString(7)==requestHash){"مفتاح العملية أُعيد استخدامه ببيانات مصروف مختلفة."}
    return@tx ExpenseResult(q.getString(3),q.getString(4),q.getString(5),q.getString(6),true)
   }}
  }
  val amount=java.math.BigDecimal.valueOf(r.amount).setScale(2,java.math.RoundingMode.HALF_UP)
  check(amount.signum()>0){"قيمة المصروف يجب أن تكون أكبر من صفر."}
  val expenseAccount=c.prepareStatement("select id::text,name_ar from accounts where code=? and account_type='EXPENSE' and is_active and code<>'5000'").use{p->
   p.setString(1,r.expenseCode);p.executeQuery().use{q->check(q.next()){"رمز حساب المصروف غير موجود أو ليس حساب مصروف."};q.getString(1) to q.getString(2)}
  }
  val cashCode=when(r.paymentMethod){"cash"->"1000";"bank_transfer"->"1010";"card"->"1020";"other"->"1030";else->throw IllegalStateException("طريقة دفع المصروف غير مدعومة.")}
  val cashAccount=c.prepareStatement("select id::text from accounts where code=? and is_active").use{p->p.setString(1,cashCode);p.executeQuery().use{q->check(q.next()){"حساب الصندوق أو البنك غير موجود."};q.getString(1)}}
  val expenseDate=java.time.LocalDate.parse(r.expenseDate)
  val expenseId=java.util.UUID.randomUUID().toString()
  val expenseNumber="EXP-"+expenseDate.toString().replace("-","")+"-"+expenseId.take(8).uppercase()
  val journalId=java.util.UUID.randomUUID().toString()
  val journalNumber="JE-EXP-"+expenseId.take(12).uppercase()
  c.prepareStatement("insert into expenses(id,expense_number,account_id,amount,description,expense_date,created_by) values(?::uuid,?,?::uuid,?,?,?,?::uuid)").use{p->
   p.setString(1,expenseId);p.setString(2,expenseNumber);p.setString(3,expenseAccount.first);p.setBigDecimal(4,amount);p.setString(5,r.description.trim());p.setObject(6,expenseDate);p.setString(7,actor);p.executeUpdate()
  }
  c.prepareStatement("insert into journal_entries(id,entry_number,entry_date,description,source_type,source_id,status,created_by,posted_at) values(?::uuid,?,?,?,'EXPENSE',?::uuid,'POSTED',?::uuid,now())").use{p->
   p.setString(1,journalId);p.setString(2,journalNumber);p.setObject(3,expenseDate);p.setString(4,"مصروف "+r.description.trim());p.setString(5,expenseId);p.setString(6,actor);p.executeUpdate()
  }
  c.prepareStatement("update expenses set journal_entry_id=?::uuid where id=?::uuid").use{p->p.setString(1,journalId);p.setString(2,expenseId);p.executeUpdate()}

  c.prepareStatement("insert into journal_lines(entry_id,account_id,description,debit,credit) values(?::uuid,?::uuid,?,?,0),(?::uuid,?::uuid,?,0,?)").use{p->
   p.setString(1,journalId);p.setString(2,expenseAccount.first);p.setString(3,r.description.trim());p.setBigDecimal(4,amount)
   p.setString(5,journalId);p.setString(6,cashAccount);p.setString(7,"سداد "+r.description.trim());p.setBigDecimal(8,amount);p.executeUpdate()
  }
  c.prepareStatement("insert into idempotency_keys(key,actor_id,operation,response_json) values(?,?::uuid,'EXPENSE_CREATE',jsonb_build_object('expenseId',?,'expenseNumber',?,'amount',?,'journalEntryId',?,'requestHash',?))").use{p->
   p.setString(1,r.idempotencyKey);p.setString(2,actor);p.setString(3,expenseId);p.setString(4,expenseNumber);p.setString(5,amount.toPlainString());p.setString(6,journalId);p.setString(7,requestHash);p.executeUpdate()
  }
  c.prepareStatement("insert into audit_logs(actor_id,action,entity_type,entity_id,details) values(?::uuid,'EXPENSE_CREATED','expenses',?::uuid,jsonb_build_object('expenseNumber',?,'amount',?))").use{p->p.setString(1,actor);p.setString(2,expenseId);p.setString(3,expenseNumber);p.setString(4,amount.toPlainString());p.executeUpdate()}
  ExpenseResult(expenseId,expenseNumber,amount.toPlainString(),journalId)
 }
 fun listExpenses():List<ExpenseDto> =read{c->c.createStatement().use{s->s.executeQuery("select e.id::text,e.expense_number,a.name_ar,e.amount::text,e.description,e.expense_date::text from expenses e join accounts a on a.id=e.account_id order by e.expense_date desc,e.created_at desc limit 300").use{q->buildList{while(q.next())add(ExpenseDto(q.getString(1),q.getString(2),q.getString(3),q.getString(4),q.getString(5),q.getString(6)))}}}}
 fun financialSummary(from:java.time.LocalDate,to:java.time.LocalDate):FinancialSummary=read{c->
  fun sum(sql:String):java.math.BigDecimal=c.prepareStatement(sql).use{p->p.setObject(1,from);p.setObject(2,to);p.executeQuery().use{q->q.next();q.getBigDecimal(1)?:java.math.BigDecimal.ZERO}}
  val revenue=sum("select coalesce(sum(credit-debit),0) from journal_lines l join journal_entries e on e.id=l.entry_id join accounts a on a.id=l.account_id where e.status='POSTED' and e.entry_date between ? and ? and a.code='4000'")
  val cogs=sum("select coalesce(sum(debit-credit),0) from journal_lines l join journal_entries e on e.id=l.entry_id join accounts a on a.id=l.account_id where e.status='POSTED' and e.entry_date between ? and ? and a.code='5000'")
  val expenses=sum("select coalesce(sum(debit-credit),0) from journal_lines l join journal_entries e on e.id=l.entry_id join accounts a on a.id=l.account_id where e.status='POSTED' and e.entry_date between ? and ? and a.account_type='EXPENSE' and a.code<>'5000'")
  val collected=sum("select coalesce(sum(amount),0) from payments where status='APPROVED' and created_at::date between ? and ?")
  val salesCount=c.prepareStatement("select count(*) from orders where status in ('COMPLETED','CONFIRMED','FULFILLED') and created_at::date between ? and ?").use{p->p.setObject(1,from);p.setObject(2,to);p.executeQuery().use{q->q.next();q.getLong(1)}}
  val purchasesTotal=sum("select coalesce(sum(total_amount),0) from purchases where status='RECEIVED' and created_at::date between ? and ?")
  val purchaseCount=c.prepareStatement("select count(*) from purchases where status='RECEIVED' and created_at::date between ? and ?").use{p->p.setObject(1,from);p.setObject(2,to);p.executeQuery().use{q->q.next();q.getLong(1)}}
  val receivables=sum("select coalesce(sum(total_amount-paid_amount),0) from orders where status in ('COMPLETED','CONFIRMED','FULFILLED') and created_at::date between ? and ?")
  FinancialSummary(from.toString(),to.toString(),salesCount,revenue.toPlainString(),collected.toPlainString(),receivables.toPlainString(),cogs.toPlainString(),expenses.toPlainString(),revenue.subtract(cogs).toPlainString(),revenue.subtract(cogs).subtract(expenses).toPlainString(),purchaseCount,purchasesTotal.toPlainString())
 }
 fun listSales(): List<SaleListDto> =read{c->c.createStatement().use{s->s.executeQuery("select o.id::text,o.order_number,c.full_name,o.total_amount::text,o.paid_amount::text,o.status,o.payment_status,o.created_at::text from orders o left join customers c on c.id=o.customer_id order by o.created_at desc limit 300").use{q->buildList{while(q.next())add(SaleListDto(q.getString(1),q.getString(2),q.getString(3),q.getString(4),q.getString(5),q.getString(6),q.getString(7),q.getString(8)))}}}}
 fun publicStore():PublicStoreDto=read{c->c.createStatement().use{s->s.executeQuery("select store_name,city,primary_color,secondary_color,accent_color,setup_completed from store_settings where id=1").use{r->check(r.next());PublicStoreDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getBoolean(6))}}}
 fun listStorefrontProducts(query:String?=null,categoryId:String?=null):List<StorefrontProductDto> =read{c->
  c.prepareStatement("select p.id::text,p.sku,p.name,p.description,p.sale_price::text,p.discount_price::text,p.unit_name,p.is_featured from products p left join categories c on c.id=p.category_id where p.is_active=true and (c.id is null or c.is_active=true) and (? is null or p.name ilike '%'||?||'%' or p.sku ilike '%'||?||'%') and (? is null or p.category_id=?::uuid) order by p.is_featured desc,p.name limit 200").use{p->
   p.setString(1,query?.takeIf{it.isNotBlank()});p.setString(2,query?.takeIf{it.isNotBlank()});p.setString(3,query?.takeIf{it.isNotBlank()});p.setString(4,categoryId);p.setString(5,categoryId)
   p.executeQuery().use{r->buildList{while(r.next())add(StorefrontProductDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getString(6),r.getString(7),r.getBoolean(8)))}}
  }
 }
 fun listStorefrontCategories():List<CategoryDto> =read{c->c.createStatement().use{s->s.executeQuery("select id::text,code,name_ar,parent_id::text,is_active from categories where is_active=true order by sort_order,name_ar").use{r->buildList{while(r.next())add(CategoryDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5)))}}}}
 fun listProducts():List<ProductDto> =read{c->c.createStatement().use{s->s.executeQuery("select id::text,sku,name,sale_price,cost_price,is_active from products order by name limit 500").use{r->buildList{while(r.next())add(ProductDto(r.getString(1),r.getString(2),r.getString(3),r.getBigDecimal(4).toPlainString(),r.getBigDecimal(5).toPlainString(),r.getBoolean(6)))}}}}
 fun createProduct(r:ProductRequest):ProductDto=tx{c->
  val id=c.prepareStatement("insert into products(sku,barcode,name,category_id,description,cost_price,sale_price,discount_price,unit_name,min_stock,track_stock) values(?,?,?,?::uuid,?,?,?,?,?,?,?) returning id::text").use{p->p.setString(1,r.sku.trim());p.setString(2,r.barcode);p.setString(3,r.name.trim());p.setString(4,r.categoryId);p.setString(5,r.description);p.setBigDecimal(6,java.math.BigDecimal.valueOf(r.costPrice));p.setBigDecimal(7,java.math.BigDecimal.valueOf(r.salePrice));p.setBigDecimal(8,r.discountPrice?.let{java.math.BigDecimal.valueOf(it)});p.setString(9,r.unitName);p.setBigDecimal(10,java.math.BigDecimal.valueOf(r.minStock));p.setBoolean(11,r.trackStock);p.executeQuery().use{it.next();it.getString(1)}}
  ProductDto(id,r.sku,r.name,r.salePrice.toString(),r.costPrice.toString(),true)
 }
 fun listCategories():List<CategoryDto> =read{c->c.createStatement().use{s->s.executeQuery("select id::text,code,name_ar,parent_id::text,is_active from categories order by sort_order,name_ar").use{r->buildList{while(r.next())add(CategoryDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5)))}}}}
 fun createCategory(r:CategoryRequest):CategoryDto=read{c->c.prepareStatement("insert into categories(code,name_ar,description,parent_id) values(?,?,?,?::uuid) returning id::text").use{p->p.setString(1,r.code.trim());p.setString(2,r.name.trim());p.setString(3,r.description);p.setString(4,r.parentId);p.executeQuery().use{it.next();CategoryDto(it.getString(1),r.code,r.name,r.parentId,true)}}}
 fun listSuppliers():List<SupplierDto> =read{c->c.createStatement().use{s->s.executeQuery("select id::text,name,phone,email,is_active from suppliers order by name").use{q->buildList{while(q.next())add(SupplierDto(q.getString(1),q.getString(2),q.getString(3),q.getString(4),q.getBoolean(5)))}}}}
 fun createSupplier(r:SupplierRequest):SupplierDto=tx{c->c.prepareStatement("insert into suppliers(name,phone,email) values(?,?,?) returning id::text").use{p->p.setString(1,r.name.trim());p.setString(2,r.phone);p.setString(3,r.email);p.executeQuery().use{q->q.next();SupplierDto(q.getString(1),r.name,r.phone,r.email,true)}}}
 fun listPurchases():List<PurchaseDto> =read{c->c.createStatement().use{s->s.executeQuery("select p.id::text,p.purchase_number,s.name,p.total_amount::text,p.paid_amount::text,p.status,p.created_at::text from purchases p join suppliers s on s.id=p.supplier_id order by p.created_at desc limit 300").use{q->buildList{while(q.next())add(PurchaseDto(q.getString(1),q.getString(2),q.getString(3),q.getString(4),q.getString(5),q.getString(6),q.getString(7)))}}}}
 fun listWarehouses():List<WarehouseDto> =read{c->c.createStatement().use{s->s.executeQuery("select id::text,code,name,location,is_active from warehouses order by name").use{r->buildList{while(r.next())add(WarehouseDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5)))}}}}
 fun listCustomers():List<CustomerDto> =read{c->c.createStatement().use{s->s.executeQuery("select id::text,full_name,phone,email,is_active from customers order by full_name limit 500").use{r->buildList{while(r.next())add(CustomerDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5)))}}}}
 fun createCustomer(r:CustomerRequest):CustomerDto=read{c->c.prepareStatement("insert into customers(full_name,phone,email,notes) values(?,?,?,?) returning id::text").use{p->p.setString(1,r.fullName.trim());p.setString(2,r.phone);p.setString(3,r.email);p.setString(4,r.notes);p.executeQuery().use{it.next();CustomerDto(it.getString(1),r.fullName,r.phone,r.email,true)}}}
 fun listStock():List<StockDto> =read{c->c.createStatement().use{s->s.executeQuery("select w.id::text,w.name,p.id::text,p.sku,p.name,ws.quantity::text,ws.reserved_quantity::text,(ws.quantity-ws.reserved_quantity)::text from warehouse_stock ws join warehouses w on w.id=ws.warehouse_id join products p on p.id=ws.product_id order by p.name,w.name").use{r->buildList{while(r.next())add(StockDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getString(6),r.getString(7),r.getString(8)))}}}}
 fun adjustStock(actor:String,r:StockAdjustmentRequest):Map<String,String> =tx{c->
  c.prepareStatement("select pg_advisory_xact_lock(hashtextextended(?,0))").use{p->p.setString(1,r.idempotencyKey);p.execute()}
  c.prepareStatement("select created_by::text,warehouse_id::text,product_id::text,quantity_delta::text,quantity_after::text from stock_movements where idempotency_key=?").use{p->p.setString(1,r.idempotencyKey);p.executeQuery().use{q->if(q.next()){
    check(q.getString(1)==actor&&q.getString(2)==r.warehouseId&&q.getString(3)==r.productId&&java.math.BigDecimal(q.getString(4)).compareTo(java.math.BigDecimal.valueOf(r.quantityDelta))==0){"مفتاح العملية أُعيد استخدامه ببيانات تسوية مخزون مختلفة."}
    return@tx mapOf("status" to "already_applied","quantityDelta" to q.getString(4),"quantityAfter" to q.getString(5))
   }}}
  c.prepareStatement("insert into warehouse_stock(warehouse_id,product_id,quantity,reserved_quantity) values(?::uuid,?::uuid,0,0) on conflict do nothing").use{p->p.setString(1,r.warehouseId);p.setString(2,r.productId);p.executeUpdate()}
  val before=c.prepareStatement("select quantity::text from warehouse_stock where warehouse_id=?::uuid and product_id=?::uuid for update").use{p->p.setString(1,r.warehouseId);p.setString(2,r.productId);p.executeQuery().use{q->check(q.next()){"المخزون غير موجود."};q.getBigDecimal(1)}}
  val delta=java.math.BigDecimal.valueOf(r.quantityDelta);val after=before.add(delta)
  check(after.signum()>=0){"لا يمكن أن يصبح المخزون سالباً."}
  c.prepareStatement("update warehouse_stock set quantity=?,updated_at=now() where warehouse_id=?::uuid and product_id=?::uuid").use{p->p.setBigDecimal(1,after);p.setString(2,r.warehouseId);p.setString(3,r.productId);p.executeUpdate()}
  c.prepareStatement("insert into stock_movements(warehouse_id,product_id,movement_type,quantity_delta,quantity_before,quantity_after,idempotency_key,notes,created_by) values(?::uuid,?::uuid,'ADJUSTMENT',?,?,?,?,?,?::uuid)").use{p->p.setString(1,r.warehouseId);p.setString(2,r.productId);p.setBigDecimal(3,delta);p.setBigDecimal(4,before);p.setBigDecimal(5,after);p.setString(6,r.idempotencyKey);p.setString(7,r.notes);p.setString(8,actor);p.executeUpdate()}
  c.prepareStatement("insert into audit_logs(actor_id,action,entity_type,details) values(?::uuid,'STOCK_ADJUSTMENT','warehouse_stock',jsonb_build_object('warehouseId',?,'productId',?,'delta',?))").use{p->p.setString(1,actor);p.setString(2,r.warehouseId);p.setString(3,r.productId);p.setDouble(4,r.quantityDelta);p.executeUpdate()}
  mapOf("status" to "applied","quantityBefore" to before.toPlainString(),"quantityAfter" to after.toPlainString())
 }
}
