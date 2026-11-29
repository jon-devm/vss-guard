package lat.vss.guard.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import lat.vss.guard.GuardApp
import lat.vss.guard.Perms
import lat.vss.guard.R
import lat.vss.guard.engine.JunkScanner
import lat.vss.guard.engine.Prefs
import java.util.concurrent.TimeUnit

/** Limpeza automática semanal: apaga só os grupos seguros (temporários, miniaturas, restos, instaladores usados, pastas vazias). */
class CleanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        Prefs.init(c)
        if (!Perms.allFiles(c)) return Result.success()
        val scanner = JunkScanner(c)
        val groups = scanner.scan(deep = false) { }
        val paths = groups.filter { it.safe }.flatMap { g -> g.items.map { it.path } }
        val freed = scanner.delete(paths)
        Prefs.totalCleanBytes = Prefs.totalCleanBytes + freed
        if (freed >= 50L * 1024 * 1024 && (Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)) {
            val n = NotificationCompat.Builder(c, GuardApp.CHANNEL_REPORTS)
                .setSmallIcon(R.drawable.ic_stat_guard)
                .setContentTitle("Limpeza automática concluída")
                .setContentText("${lat.vss.guard.ui.bytes(freed)} liberados")
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(c).notify(7001, n)
        }
        return Result.success()
    }

    companion object {
        private const val NAME = "guard-clean"
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<CleanWorker>(7, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(false).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }
        fun cancel(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(NAME)
    }
}
