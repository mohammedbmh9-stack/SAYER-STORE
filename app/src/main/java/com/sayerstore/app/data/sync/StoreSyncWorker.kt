package com.sayerstore.app.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sayerstore.app.SupabaseProvider
import com.sayerstore.app.data.local.StoreDatabase
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.util.concurrent.TimeUnit

class StoreSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val dao = StoreDatabase.get(applicationContext).pendingOperations()
        val pending = dao.nextBatch()
        if (pending.isEmpty()) return Result.success()

        val client = SupabaseProvider.client
        if (client.auth.currentUserOrNull() == null) return Result.retry()

        for (operation in pending) {
            try {
                val original = Json.parseToJsonElement(operation.payloadJson).jsonObject
                val payload = buildJsonObject {
                    original.forEach { (key, value) -> put(key, value) }
                    put("idempotency_key", operation.idempotencyKey)
                }
                val operationName = payload["action"]?.jsonPrimitive?.contentOrNull
                require(operation.resource == "store-operations" && operation.action == "store-operations") {
                    "Only store-operations requests may be synchronized."
                }
                require(operationName in setOf("create_sale", "adjust_inventory", "receive_purchase", "create_expense")) {
                    "Unsupported queued business operation."
                }
                client.functions.invoke(function = "store-operations", body = payload)
                dao.delete(operation.id)
            } catch (error: Exception) {
                dao.markFailed(operation.id, error.message?.take(500) ?: "Sync failed")
                return Result.retry()
            }
        }
        return Result.success()
    }
}

object StoreSyncScheduler {
    private const val UNIQUE_WORK_NAME = "sayer-store-periodic-sync"

    fun enqueue(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<StoreSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun runNow(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = androidx.work.OneTimeWorkRequestBuilder<StoreSyncWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueue(request)
    }
}
