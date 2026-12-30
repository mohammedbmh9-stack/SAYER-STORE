package com.sayerstore.local.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

@Entity(tableName = "resource_cache")
data class CachedResourceEntity(
    @PrimaryKey val resource: String,
    val payloadJson: String,
    val fetchedAtEpochMillis: Long
)

@Dao
interface ResourceCacheDao {
    @Query("SELECT * FROM resource_cache WHERE resource = :resource LIMIT 1")
    suspend fun get(resource: String): CachedResourceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: CachedResourceEntity)

    @Query("DELETE FROM resource_cache WHERE fetchedAtEpochMillis < :olderThan")
    suspend fun deleteOlderThan(olderThan: Long)

    @Query("SELECT * FROM resource_cache ORDER BY fetchedAtEpochMillis DESC")
    suspend fun all(): List<CachedResourceEntity>
}

@Database(entities = [CachedResourceEntity::class], version = 1, exportSchema = true)
abstract class StoreCacheDatabase : RoomDatabase() {
    abstract fun resourceCache(): ResourceCacheDao

    companion object {
        @Volatile private var instance: StoreCacheDatabase? = null
        fun get(context: Context): StoreCacheDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    StoreCacheDatabase::class.java,
                    "sayer-store-cache.db"
                ).build().also { instance = it }
            }
    }
}

class StoreCache(context: Context) {
    private val dao = StoreCacheDatabase.get(context).resourceCache()

    suspend fun save(resource: String, payloadJson: String) {
        require(resource.isNotBlank())
        require(payloadJson.isNotBlank())
        dao.put(CachedResourceEntity(resource, payloadJson, System.currentTimeMillis()))
    }

    suspend fun read(resource: String): CachedResourceEntity? = dao.get(resource)

    suspend fun removeExpired(maxAgeMillis: Long = 7L * 24 * 60 * 60 * 1000) {
        dao.deleteOlderThan(System.currentTimeMillis() - maxAgeMillis)
    }

    suspend fun all(): List<CachedResourceEntity> = dao.all()
}
