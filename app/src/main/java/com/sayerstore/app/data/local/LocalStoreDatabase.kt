package com.sayerstore.app.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.util.UUID

@Entity(tableName = "product_cache")
data class ProductCacheEntity(
    @PrimaryKey val id: String,
    val sku: String?,
    val barcode: String?,
    val name: String,
    val unitName: String,
    val salePrice: Double,
    val costPrice: Double,
    val isActive: Boolean,
    val updatedAt: String
)

@Entity(tableName = "customer_cache")
data class CustomerCacheEntity(
    @PrimaryKey val id: String,
    val customerNumber: String?,
    val fullName: String,
    val phone: String?,
    val email: String?,
    val address: String?,
    val isActive: Boolean,
    val updatedAt: String
)

@Entity(tableName = "pending_operations")
data class PendingOperationEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val resource: String,
    val action: String,
    val payloadJson: String,
    val idempotencyKey: String = UUID.randomUUID().toString(),
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val attempts: Int = 0,
    val lastError: String? = null
)

@Dao
interface ProductCacheDao {
    @Query("SELECT * FROM product_cache WHERE isActive = 1 ORDER BY name")
    fun observeActive(): Flow<List<ProductCacheEntity>>

    @Upsert
    suspend fun upsertAll(items: List<ProductCacheEntity>)

    @Query("DELETE FROM product_cache")
    suspend fun clear()
}

@Dao
interface CustomerCacheDao {
    @Query("SELECT * FROM customer_cache WHERE isActive = 1 ORDER BY fullName")
    fun observeActive(): Flow<List<CustomerCacheEntity>>

    @Upsert
    suspend fun upsertAll(items: List<CustomerCacheEntity>)

    @Query("DELETE FROM customer_cache")
    suspend fun clear()
}

@Dao
interface PendingOperationDao {
    @Query("SELECT * FROM pending_operations ORDER BY createdAtEpochMillis LIMIT 100")
    suspend fun nextBatch(): List<PendingOperationEntity>

    @Upsert
    suspend fun enqueue(operation: PendingOperationEntity)

    @Query("DELETE FROM pending_operations WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE pending_operations SET attempts = attempts + 1, lastError = :message WHERE id = :id")
    suspend fun markFailed(id: String, message: String)
}

@Database(
    entities = [ProductCacheEntity::class, CustomerCacheEntity::class, PendingOperationEntity::class],
    version = 1,
    exportSchema = false
)
abstract class StoreDatabase : RoomDatabase() {
    abstract fun products(): ProductCacheDao
    abstract fun customers(): CustomerCacheDao
    abstract fun pendingOperations(): PendingOperationDao

    companion object {
        @Volatile private var instance: StoreDatabase? = null

        fun get(context: Context): StoreDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    StoreDatabase::class.java,
                    "sayer-store-local.db"
                ).build().also { instance = it }
            }
    }
}

class OfflineStoreRepository(private val database: StoreDatabase) {
    fun observeProducts(): Flow<List<ProductCacheEntity>> = database.products().observeActive()

    fun observeCustomers(): Flow<List<CustomerCacheEntity>> = database.customers().observeActive()

    suspend fun cacheProducts(items: List<ProductCacheEntity>) {
        database.products().upsertAll(items)
    }

    suspend fun cacheCustomers(items: List<CustomerCacheEntity>) {
        database.customers().upsertAll(items)
    }

    suspend fun enqueue(resource: String, action: String, payloadJson: String, idempotencyKey: String = UUID.randomUUID().toString()) {
        require(resource == "store-operations" && action == "store-operations") {
            "Only idempotent store-operations requests can be queued."
        }
        require(payloadJson.isNotBlank()) { "A JSON payload is required." }
        val body = Json.parseToJsonElement(payloadJson).jsonObject
        val operation = body["action"]?.jsonPrimitive?.contentOrNull
        require(operation in setOf("create_sale", "adjust_inventory", "receive_purchase", "create_expense")) {
            "Unsupported offline business operation."
        }
        val safePayload = buildJsonObject {
            body.forEach { (key, value) -> put(key, value) }
            put("idempotency_key", idempotencyKey)
        }
        database.pendingOperations().enqueue(
            PendingOperationEntity(
                resource = resource,
                action = action,
                payloadJson = safePayload.toString(),
                idempotencyKey = idempotencyKey
            )
        )
    }
}
