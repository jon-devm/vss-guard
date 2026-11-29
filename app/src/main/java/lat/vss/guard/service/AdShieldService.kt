package lat.vss.guard.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import lat.vss.guard.engine.Prefs

/** Conta as notificações de cada app e remove na hora as dos apps que você silenciou. */
class AdShieldService : NotificationListenerService() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg == packageName || pkg == "android" || pkg == "com.android.systemui") return
        if (sbn.isOngoing) return
        val blocked = pkg in Prefs.muted
        if (blocked) runCatching { cancelNotification(sbn.key) }
        Prefs.bumpNotif(pkg, blocked)
    }
}
