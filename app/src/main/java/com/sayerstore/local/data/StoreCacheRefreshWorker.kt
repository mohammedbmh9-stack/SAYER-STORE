package com.sayerstore.local.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class StoreCacheRefreshWorker(
    appContext: Context,
    workerParameters: WorkerParameters
) : CoroutineWorker(appContext, workerParameters) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val settings = ServerSettings(applicationContext)
        val token = settings.getToken()
        if (token.isBlank() || settings.getServerUrl().isBlank()) return@withContext Result.success()

        val api = LocalApi(settings)
        val cache = StoreCache(applicationContext)
        val resources = listOf(
            "products" to "/api/v1/products",
            "categories" to "/api/v1/categories",
            "customers" to "/api/v1/customers",
            "warehouses" to "/api/v1/warehouses",
            "inventory" to "/api/v1/inventory/stock",
            "sales" to "/api/v1/sales",
            "purchases" to "/api/v1/purchases",
            "expenses" to "/api/v1/expenses",
            "employees" to "/api/v1/employees",
            "dashboard" to "/api/v1/dashboard/summary"
        )

        return@withContext try {
            for ((resource, path) in resources) {
                val response = api.request("GET", path, authenticated = true)
                if (!response.ok) {
                    if (response.code == 401 || response.code == 403) return@withContext Result.success()
                    return@withContext Result.retry()
                }
                cache.save(resource, response.body.toString())
            }
            cache.removeExpired()
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

object StoreCacheScheduler {
    private const val UNIQUE_WORK = "sayer-store-cache-refresh"

    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<StoreCacheRefreshWorker>(
            15, TimeUnit.MINUTES
        ).setConstraints(constraints).build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }
}
