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
        if (Prefs.autoProtect) GuardWorker.schedule(this)
    }

    companion object {
        const val CHANNEL_ALERTS = "alerts"
    }
}
