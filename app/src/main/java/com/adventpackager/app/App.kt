package com.adventpackager.app

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.adventpackager.app.data.AdventRepository
import com.adventpackager.app.domain.SystemClockProvider
import com.adventpackager.app.ui.AdventRoot
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

private val Context.store by preferencesDataStore("advent_prefs")

class AdventApp : Application() {
    lateinit var repo: AdventRepository
    override fun onCreate() {
        super.onCreate()
        repo = AdventRepository(this, SystemClockProvider)
        repo.purgeExports()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "daily_unlock", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DailyUnlockWorker>(24, TimeUnit.HOURS).build(),
        )
    }

    suspend fun creatorId(): String {
        val key = stringPreferencesKey("creator_id")
        store.data.first()[key]?.let { return it }
        val id = UUID.randomUUID().toString()
        store.edit { it[key] = id }
        return id
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as AdventApp
        setContent { AdventRoot(app, intent?.data) }
    }
}

class DailyUnlockWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val granted = android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) return Result.success()
        val ready = (applicationContext as AdventApp).repo.readyToday()
        if (ready.isEmpty()) return Result.success()
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("daily", "Daily unlock", NotificationManager.IMPORTANCE_DEFAULT))
        ready.forEachIndexed { i, (title, day) ->
            nm.notify(i, NotificationCompat.Builder(applicationContext, "daily")
                .setSmallIcon(android.R.drawable.star_on).setContentTitle(title)
                .setContentText("Day $day is ready to open").setAutoCancel(true).build())
        }
        return Result.success()
    }
}
