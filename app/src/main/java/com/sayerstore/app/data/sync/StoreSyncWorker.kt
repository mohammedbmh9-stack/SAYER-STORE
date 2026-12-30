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
import io.github.jan.supabase.functions.invoke
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.json.Json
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
                val payload = Json.parseToJsonElement(operation.payloadJson)
                when (operation.resource) {
                    "products", "customers" -> {
                        require(operation.action == "insert") { "Unsupported queued table action." }
                        client.from(operation.resource).insert(payload)
                    }
                    "store-operations" -> {
                        require(operation.action == "store-operations") { "Invalid function route." }
                        client.functions.invoke(function = operation.action, body = payload)
                    }
                    else -> error("Unsupported queued resource.")
                }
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
