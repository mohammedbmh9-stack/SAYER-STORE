package com.sayerstore.server
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.sql.Connection

data class LocalUser(val id:String,val fullName:String,val role:String,val passwordHash:String,val active:Boolean)
@kotlinx.serialization.Serializable data class DashboardSummary(val products:Long,val orders:Long,val customers:Long,val warehouses:Long)
@kotlinx.serialization.Serializable data class ProductDto(val id:String,val sku:String,val name:String,val salePrice:String,val costPrice:String,val active:Boolean)
@kotlinx.serialization.Serializable data class CategoryDto(val id:String,val code:String,val name:String,val parentId:String?,val active:Boolean)
@kotlinx.serialization.Serializable data class WarehouseDto(val id:String,val code:String,val name:String,val location:String?,val active:Boolean)
@kotlinx.serialization.Serializable data class CustomerDto(val id:String,val name:String,val phone:String?,val email:String?,val active:Boolean)
@kotlinx.serialization.Serializable data class StockDto(val warehouseId:String,val warehouseName:String,val productId:String,val sku:String,val productName:String,val quantity:String,val reserved:String,val available:String)

object Database {
 private lateinit var pool:HikariDataSource
 fun start(url:String,user:String,password:String){
  pool=HikariDataSource(HikariConfig().apply{jdbcUrl=url;username=user;this.password=password;maximumPoolSize=12;minimumIdle=2;connectionTimeout=10000})
  pool.connection.use{c->val sql=Database::class.java.getResourceAsStream("/db/migration/V1__initial_schema.sql")!!.bufferedReader().use{it.readText()};c.createStatement().use{it.execute(sql)}}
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
 fun findUser(email:String):LocalUser?=read{c->c.prepareStatement("select id::text,full_name,role_code,password_hash,is_active from app_users where email=?").use{p->p.setString(1,email);p.executeQuery().use{r->if(!r.next())null else LocalUser(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5))}}}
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
 fun listProducts():List<ProductDto> =read{c->c.createStatement().use{s->s.executeQuery("select id::text,sku,name,sale_price,cost_price,is_active from products order by name limit 500").use{r->buildList{while(r.next())add(ProductDto(r.getString(1),r.getString(2),r.getString(3),r.getBigDecimal(4).toPlainString(),r.getBigDecimal(5).toPlainString(),r.getBoolean(6)))}}}}
 fun createProduct(r:ProductRequest):ProductDto=tx{c->
  val id=c.prepareStatement("insert into products(sku,barcode,name,category_id,description,cost_price,sale_price,discount_price,unit_name,min_stock,track_stock) values(?,?,?,?::uuid,?,?,?,?,?,?,?) returning id::text").use{p->p.setString(1,r.sku.trim());p.setString(2,r.barcode);p.setString(3,r.name.trim());p.setString(4,r.categoryId);p.setString(5,r.description);p.setBigDecimal(6,java.math.BigDecimal.valueOf(r.costPrice));p.setBigDecimal(7,java.math.BigDecimal.valueOf(r.salePrice));p.setBigDecimal(8,r.discountPrice?.let{java.math.BigDecimal.valueOf(it)});p.setString(9,r.unitName);p.setBigDecimal(10,java.math.BigDecimal.valueOf(r.minStock));p.setBoolean(11,r.trackStock);p.executeQuery().use{it.next();it.getString(1)}}
  ProductDto(id,r.sku,r.name,r.salePrice.toString(),r.costPrice.toString(),true)
 }
 fun listCategories():List<CategoryDto> =read{c->c.createStatement().use{s->s.executeQuery("select id::text,code,name_ar,parent_id::text,is_active from categories order by sort_order,name_ar").use{r->buildList{while(r.next())add(CategoryDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5)))}}}}
 fun createCategory(r:CategoryRequest):CategoryDto=read{c->c.prepareStatement("insert into categories(code,name_ar,description,parent_id) values(?,?,?,?::uuid) returning id::text").use{p->p.setString(1,r.code.trim());p.setString(2,r.name.trim());p.setString(3,r.description);p.setString(4,r.parentId);p.executeQuery().use{it.next();CategoryDto(it.getString(1),r.code,r.name,r.parentId,true)}}}
 fun listWarehouses():List<WarehouseDto> =read{c->c.createStatement().use{s->s.executeQuery("select id::text,code,name,location,is_active from warehouses order by name").use{r->buildList{while(r.next())add(WarehouseDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5)))}}}}
 fun listCustomers():List<CustomerDto> =read{c->c.createStatement().use{s->s.executeQuery("select id::text,full_name,phone,email,is_active from customers order by full_name limit 500").use{r->buildList{while(r.next())add(CustomerDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5)))}}}}
 fun createCustomer(r:CustomerRequest):CustomerDto=read{c->c.prepareStatement("insert into customers(full_name,phone,email,notes) values(?,?,?,?) returning id::text").use{p->p.setString(1,r.fullName.trim());p.setString(2,r.phone);p.setString(3,r.email);p.setString(4,r.notes);p.executeQuery().use{it.next();CustomerDto(it.getString(1),r.fullName,r.phone,r.email,true)}}}
 fun listStock():List<StockDto> =read{c->c.createStatement().use{s->s.executeQuery("select w.id::text,w.name,p.id::text,p.sku,p.name,ws.quantity::text,ws.reserved_quantity::text,(ws.quantity-ws.reserved_quantity)::text from warehouse_stock ws join warehouses w on w.id=ws.warehouse_id join products p on p.id=ws.product_id order by p.name,w.name").use{r->buildList{while(r.next())add(StockDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getString(6),r.getString(7),r.getString(8)))}}}}
 fun adjustStock(actor:String,r:StockAdjustmentRequest):Map<String,String> =tx{c->
  c.prepareStatement("select pg_advisory_xact_lock(hashtextextended(?,0))").use{p->p.setString(1,r.idempotencyKey);p.execute()}
  c.prepareStatement("select quantity_delta::text,quantity_after::text from stock_movements where idempotency_key=?").use{p->p.setString(1,r.idempotencyKey);p.executeQuery().use{q->if(q.next())return@tx mapOf("status" to "already_applied","quantityDelta" to q.getString(1),"quantityAfter" to q.getString(2))}}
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
