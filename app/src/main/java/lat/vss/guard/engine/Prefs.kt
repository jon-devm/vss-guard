package lat.vss.guard.engine

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/** Preferências do app (lista de ignorados, apps silenciados, contadores do escudo, último scan). */
object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        sp = context.applicationContext.getSharedPreferences("guard", Context.MODE_PRIVATE)
    }

    var autoProtect: Boolean
        get() = sp.getBoolean("auto_protect", true)
        set(v) = sp.edit().putBoolean("auto_protect", v).apply()

    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()

    var autoClean: Boolean
        get() = sp.getBoolean("auto_clean", false)
        set(v) = sp.edit().putBoolean("auto_clean", v).apply()

    var lastScanAt: Long
        get() = sp.getLong("last_scan_at", 0L)
        set(v) = sp.edit().putLong("last_scan_at", v).apply()

    var lastThreats: Int
        get() = sp.getInt("last_threats", 0)
        set(v) = sp.edit().putInt("last_threats", v).apply()

    var lastCleanBytes: Long
        get() = sp.getLong("last_clean_bytes", 0L)
        set(v) = sp.edit().putLong("last_clean_bytes", v).apply()

    var totalCleanBytes: Long
        get() = sp.getLong("total_clean_bytes", 0L)
        set(v) = sp.edit().putLong("total_clean_bytes", v).apply()

    var changedSeq: Int
        get() = sp.getInt("changed_seq", 0)
        set(v) = sp.edit().putInt("changed_seq", v).apply()

    var signatureJson: String?
        get() = sp.getString("sig_json", null)
        set(v) = sp.edit().putString("sig_json", v).apply()

    var signatureCheckedAt: Long
        get() = sp.getLong("sig_checked_at", 0L)
        set(v) = sp.edit().putLong("sig_checked_at", v).apply()

    val ignored: Set<String> get() = sp.getStringSet("ignored", emptySet())!!.toSet()
    fun ignore(pkg: String, on: Boolean) {
        val s = ignored.toMutableSet(); if (on) s += pkg else s -= pkg
        sp.edit().putStringSet("ignored", s).apply()
    }

    val muted: Set<String> get() = sp.getStringSet("muted", emptySet())!!.toSet()
    fun mute(pkg: String, on: Boolean) {
        val s = muted.toMutableSet(); if (on) s += pkg else s -= pkg
        sp.edit().putStringSet("muted", s).apply()
    }

    /** Contagem de notificações por app no dia (o escudo zera a cada novo dia). */
    fun notifCounts(): Map<String, Int> {
        val day = (System.currentTimeMillis() / 86_400_000L).toInt()
        if (sp.getInt("notif_day", -1) != day) return emptyMap()
        val o = JSONObject(sp.getString("notif_counts", "{}") ?: "{}")
        return o.keys().asSequence().associateWith { o.optInt(it) }
    }

    fun bumpNotif(pkg: String, blocked: Boolean) {
        val day = (System.currentTimeMillis() / 86_400_000L).toInt()
        val o = if (sp.getInt("notif_day", -1) == day) JSONObject(sp.getString("notif_counts", "{}") ?: "{}") else JSONObject()
        o.put(pkg, o.optInt(pkg) + 1)
        val blockedToday = if (sp.getInt("notif_day", -1) == day) sp.getInt("blocked_today", 0) else 0
        sp.edit()
            .putInt("notif_day", day)
            .putString("notif_counts", o.toString())
            .putInt("blocked_today", blockedToday + if (blocked) 1 else 0)
            .apply()
    }

    fun blockedToday(): Int {
        val day = (System.currentTimeMillis() / 86_400_000L).toInt()
        return if (sp.getInt("notif_day", -1) == day) sp.getInt("blocked_today", 0) else 0
    }
}
