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
  val id=java.util.UUID.randomUUID().toString()
  c.prepareStatement("insert into app_users(id,full_name,email,password_hash,role_code,is_active) values (?::uuid,?,?,?,'SUPER_ADMIN',true)").use{p->p.setString(1,id);p.setString(2,name);p.setString(3,email);p.setString(4,hash);p.executeUpdate()}
  c.prepareStatement("insert into audit_logs(actor_id,action,entity_type,entity_id) values (?::uuid,'SYSTEM_OWNER_PROVISIONED','app_users',?::uuid)").use{p->p.setString(1,id);p.setString(2,id);p.executeUpdate()}
  LocalUser(id,name,"SUPER_ADMIN",hash,true)
 }
 fun findUser(email:String):LocalUser?=read{c->c.prepareStatement("select id::text,full_name,role_code,password_hash,is_active from app_users where email=?").use{p->p.setString(1,email);p.executeQuery().use{r->if(!r.next())null else LocalUser(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5))}}}
 fun dashboardSummary():DashboardSummary=read{c->
  fun count(table:String)=c.createStatement().use{s->s.executeQuery("select count(*) from $table").use{r->r.next();r.getLong(1)}}
  DashboardSummary(count("products"),count("orders"),count("customers"),count("warehouses"))
 }
 fun listProducts(): List<ProductDto> = read{c->c.createStatement().use{s->s.executeQuery("select id::text,sku,name,sale_price,cost_price,is_active from products order by name limit 500").use{r->buildList{while(r.next())add(ProductDto(r.getString(1),r.getString(2),r.getString(3),r.getBigDecimal(4).toPlainString(),r.getBigDecimal(5).toPlainString(),r.getBoolean(6)))}}}}
 fun listCategories(): List<CategoryDto> = read{c->c.createStatement().use{s->s.executeQuery("select id::text,code,name_ar,parent_id::text,is_active from categories order by sort_order,name_ar").use{r->buildList{while(r.next())add(CategoryDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5)))}}}}
 fun listWarehouses(): List<WarehouseDto> = read{c->c.createStatement().use{s->s.executeQuery("select id::text,code,name,location,is_active from warehouses order by name").use{r->buildList{while(r.next())add(WarehouseDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5)))}}}}
 fun listCustomers(): List<CustomerDto> = read{c->c.createStatement().use{s->s.executeQuery("select id::text,full_name,phone,email,is_active from customers order by full_name limit 500").use{r->buildList{while(r.next())add(CustomerDto(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5)))}}}}
}
