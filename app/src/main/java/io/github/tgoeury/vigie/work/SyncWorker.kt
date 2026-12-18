package io.github.tgoeury.vigie.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.tgoeury.vigie.MainActivity
import io.github.tgoeury.vigie.R
import io.github.tgoeury.vigie.VigieApplication
import io.github.tgoeury.vigie.data.LocalNetwork
import io.github.tgoeury.vigie.data.VigieException
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Passage périodique (15 min, le minimum permis par Android) : rejoue les labels restés
 * en file, puis signale s'il reste des situations à traiter.
 *
 * Ce n'est pas une alerte temps réel : rien ne sort du réseau local, donc pas de service
 * de notification poussée. Le canal d'alerte immédiat reste le chat.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as VigieApplication).container
        if (container.store.session.first() == null || !LocalNetwork.granted(applicationContext)) {
            return Result.success()
        }
        return try {
            container.repository.flushLabels()
            val state = container.repository.state()
            val count = state.pendingAlerts + state.triageCount
            // On ne notifie que si le nombre a augmenté : pas de rappel toutes les 15 minutes.
            if (count > container.store.lastNotifiedCount() && container.store.notificationsEnabled.first()) {
                notify(state.pendingAlerts, state.triageCount)
            }
            container.store.setLastNotifiedCount(count)
            Result.success()
        } catch (e: VigieException) {
            Result.success() // serveur hors de portée (hors du domicile, sans VPN) : au prochain passage
        }
    }

    private fun notify(alerts: Int, triage: Int) {
        val context = applicationContext
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val text = when {
            alerts > 0 -> if (alerts == 1) "1 alerte attend une réponse" else "$alerts alertes attendent une réponse"
            triage == 1 -> "1 situation à classer"
            else -> "$triage situations à classer"
        }
        val intent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Vigie")
            .setContentText(text)
            .setContentIntent(intent)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(1, notification)
    }

    companion object {
        private const val CHANNEL = "triage"
        private const val WORK = "sync"

        fun createChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL,
                context.getString(R.string.channel_triage),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = context.getString(R.string.channel_triage_description) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
