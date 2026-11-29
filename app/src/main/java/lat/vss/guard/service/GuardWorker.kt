package lat.vss.guard.service

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import lat.vss.guard.GuardApp
import lat.vss.guard.MainActivity
import lat.vss.guard.R
import lat.vss.guard.engine.AppScanner
import lat.vss.guard.engine.Prefs
import lat.vss.guard.engine.Signatures
import java.util.concurrent.TimeUnit

/** Proteção automática: confere apps novos ou atualizados e avisa se algum for perigoso. */
class GuardWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Prefs.init(applicationContext)
        Signatures.refresh(applicationContext)
        checkChanged(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "guard-auto"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<GuardWorker>(3, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun cancel(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(NAME)

        /** Analisa os apps instalados ou atualizados desde a última vez. Retorna quantos perigosos achou. */
        fun checkChanged(context: Context): Int {
            val pm = context.packageManager
            val seq = Prefs.changedSeq
            val changed = pm.getChangedPackages(seq)
            if (changed == null) return 0
            Prefs.changedSeq = changed.sequenceNumber
            if (seq == 0) return 0 // primeira vez: só marca o ponto de partida
            val scanner = AppScanner(context)
            var risky = 0
            changed.packageNames.forEach { pkg ->
                val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@forEach
                if (ai.flags and ApplicationInfo.FLAG_SYSTEM != 0 || pkg == context.packageName) return@forEach
                val r = runCatching { scanner.scanPackage(pkg, deep = true) }.getOrNull() ?: return@forEach
                if (r.level >= 2) {
                    risky++
                    notify(context, pkg.hashCode(), r.label, r.findings.firstOrNull()?.title ?: "Comportamento suspeito", r.level)
                }
            }
            return risky
        }

        private fun notify(context: Context, id: Int, label: String, reason: String, level: Int) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).putExtra("tab", "protect").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(context, GuardApp.CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_stat_guard)
                .setContentTitle(if (level >= 3) "$label é perigoso" else "$label é suspeito")
                .setContentText(reason)
                .setStyle(NotificationCompat.BigTextStyle().bigText("$reason. Toque para ver os detalhes e remover."))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            NotificationManagerCompat.from(context).notify(id, n)
        }
    }
}
