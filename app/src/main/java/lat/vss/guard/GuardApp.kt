package lat.vss.guard

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import lat.vss.guard.engine.Prefs
import lat.vss.guard.service.GuardWorker

class GuardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, "Alertas de segurança", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Avisos quando um app perigoso é instalado"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_REPORTS, "Relatórios", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Resumo da limpeza automática"
            }
        )
        if (Prefs.autoProtect) GuardWorker.schedule(this)
        if (Prefs.autoClean) lat.vss.guard.service.CleanWorker.schedule(this)
    }

    companion object {
        const val CHANNEL_ALERTS = "alerts"
        const val CHANNEL_REPORTS = "reports"
    }
}
