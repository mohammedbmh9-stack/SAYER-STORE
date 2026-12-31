package com.sayerstore.app

import android.app.Application
import com.posthog.PostHog
import com.posthog.android.PostHogAndroid
import com.posthog.android.PostHogAndroidConfig
import io.sentry.android.core.SentryAndroid

class SayerStoreApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SentryAndroid.init(this) { options ->
            options.dsn = "https://a9146c3bf9115abff7f0074b16ed8478@o4512696913625088.ingest.us.sentry.io/4512696921096192"
            options.environment = if (BuildConfig.DEBUG) "development" else "production"
            options.release = "com.sayerstore.app@0.2.0"
            options.tracesSampleRate = if (BuildConfig.DEBUG) 1.0 else 0.2
            options.isAttachScreenshot = false
            options.isAttachViewHierarchy = false
            options.dataCollection.userInfo = false
        }

        if (BuildConfig.POSTHOG_PROJECT_TOKEN.isNotBlank() && BuildConfig.POSTHOG_HOST.isNotBlank()) {
            val config = PostHogAndroidConfig(
                BuildConfig.POSTHOG_PROJECT_TOKEN,
                host = BuildConfig.POSTHOG_HOST
            )
            PostHogAndroid.setup(this, config)
            PostHog.capture("sayer_store_monitoring_initialized")
        }
    }
}
