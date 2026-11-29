package lat.vss.guard.engine

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import kotlinx.coroutines.delay

data class Mem(val total: Long, val avail: Long) { val usedPct: Float get() = if (total == 0L) 0f else 1f - avail.toFloat() / total }
data class Disk(val total: Long, val free: Long) { val usedPct: Float get() = if (total == 0L) 0f else 1f - free.toFloat() / total }
data class Battery(val level: Int, val tempC: Float, val charging: Boolean, val health: String)
data class AppUse(val pkg: String, val label: String, val lastUsed: Long, val sizeBytes: Long, val cacheBytes: Long = 0)
data class ForegroundEvent(val pkg: String, val label: String, val time: Long, val userApp: Boolean)
data class BoostResult(val freed: Long, val apps: Int)

/**
 * Estado do DNS privado. blocking = um domínio de anúncio de teste foi barrado de verdade
 * (null quando não deu para testar, por exemplo sem internet).
 */
data class DnsStatus(val active: Boolean, val server: String?, val ours: Boolean, val blocking: Boolean?)

class Optimizer(private val context: Context) {
    private val pm = context.packageManager
    private val am = context.getSystemService(ActivityManager::class.java)

    fun memory(): Mem {
        val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
        return Mem(mi.totalMem, mi.availMem)
    }

    fun disk(): Disk {
        val s = StatFs(Environment.getDataDirectory().path)
        return Disk(s.totalBytes, s.availableBytes)
    }

    fun battery(): Battery {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.let { (it.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100) / maxOf(1, it.getIntExtra(BatteryManager.EXTRA_SCALE, 100)) } ?: 0
        val temp = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val health = when (i?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Boa"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Superaquecida"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Desgastada"
            BatteryManager.BATTERY_HEALTH_COLD -> "Fria"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Tensão alta"
            else -> "Normal"
        }
        return Battery(level, temp, status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL, health)
    }

    private fun userApps(): List<ApplicationInfo> {
        @Suppress("DEPRECATION")
        return pm.getInstalledApplications(0).filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != context.packageName }
    }

    /** Fecha apps parados em segundo plano. O Android pode reabrir alguns; medimos o que foi liberado de fato. */
    suspend fun boost(): BoostResult {
        val before = memory().avail
        val apps = userApps()
        apps.forEach { runCatching { am.killBackgroundProcesses(it.packageName) } }
        delay(1800)
        val after = memory().avail
        return BoostResult(maxOf(0L, after - before), apps.size)
    }

    @Suppress("DEPRECATION")
    fun hasUsageAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun sizeOf(ai: ApplicationInfo): Pair<Long, Long> = runCatching {
        val ssm = context.getSystemService(StorageStatsManager::class.java)
        val st = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, ai.packageName, Process.myUserHandle())
        (st.appBytes + st.dataBytes) to st.cacheBytes
    }.getOrDefault(0L to 0L)

    /** Apps sem uso há [days] dias (e instalados há mais tempo que isso). */
    fun unusedApps(days: Int = 30): List<AppUse> {
        if (!hasUsageAccess()) return emptyList()
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val end = System.currentTimeMillis()
        val cutoff = end - days * 86_400_000L
        val stats = usm.queryAndAggregateUsageStats(end - 120L * 86_400_000L, end)
        return userApps().mapNotNull { ai ->
            val installedAt = runCatching { pm.getPackageInfo(ai.packageName, 0).firstInstallTime }.getOrDefault(0L)
            if (installedAt > cutoff) return@mapNotNull null
            val last = stats[ai.packageName]?.lastTimeUsed ?: 0L
            if (last > cutoff) return@mapNotNull null
            val (size, cache) = sizeOf(ai)
            AppUse(ai.packageName, ai.loadLabel(pm).toString(), last, size, cache)
        }.sortedByDescending { it.sizeBytes }
    }

    /** Caches por app (o Android não deixa apagar o cache de outro app; abrimos a tela dele). */
    fun appCaches(): List<AppUse> {
        if (!hasUsageAccess()) return emptyList()
        return userApps().map { ai ->
            val (size, cache) = sizeOf(ai)
            AppUse(ai.packageName, ai.loadLabel(pm).toString(), 0L, size, cache)
        }.filter { it.cacheBytes > 1024 * 1024 }.sortedByDescending { it.cacheBytes }
    }

    /** Quais apps abriram uma tela nos últimos minutos: mostra quem exibiu aquele anúncio em tela cheia. */
    @Suppress("DEPRECATION")
    fun recentForeground(minutes: Int = 20): List<ForegroundEvent> {
        if (!hasUsageAccess()) return emptyList()
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val end = System.currentTimeMillis()
        val events = usm.queryEvents(end - minutes * 60_000L, end)
        val e = UsageEvents.Event()
        val out = ArrayList<ForegroundEvent>()
        val home = runCatching {
            pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        }.getOrNull()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType != UsageEvents.Event.MOVE_TO_FOREGROUND) continue
            val pkg = e.packageName
            if (pkg == context.packageName || pkg == home || pkg == "com.android.systemui") continue
            if (out.lastOrNull()?.pkg == pkg) continue
            val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: continue
            out += ForegroundEvent(pkg, ai.loadLabel(pm).toString(), e.timeStamp, ai.flags and ApplicationInfo.FLAG_SYSTEM == 0)
        }
        return out.reversed()
    }

    /** Apps com permissão de aparecer por cima de outros (porta de entrada de anúncio fora do app). */
    @Suppress("DEPRECATION")
    fun overlayApps(): List<AppUse> {
        val ops = context.getSystemService(AppOpsManager::class.java)
        return userApps().filter { ai ->
            runCatching {
                val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, ai.uid, ai.packageName)
                else ops.checkOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, ai.uid, ai.packageName)
                mode == AppOpsManager.MODE_ALLOWED
            }.getOrDefault(false)
        }.map { AppUse(it.packageName, it.loadLabel(pm).toString(), 0L, 0L) }.sortedBy { it.label.lowercase() }
    }

    fun dnsStatus(): DnsStatus {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        if (Build.VERSION.SDK_INT < 28) return DnsStatus(false, null, false, null) // DNS privado chegou no Android 9
        val lp = runCatching { cm.getLinkProperties(cm.activeNetwork) }.getOrNull()
        var active = lp?.isPrivateDnsActive == true
        var server = lp?.privateDnsServerName
        if (server.isNullOrBlank()) {
            // Sem rede ativa o LinkProperties vem vazio: lê o que o usuário configurou.
            val cr = context.contentResolver
            val mode = runCatching { android.provider.Settings.Global.getString(cr, "private_dns_mode") }.getOrNull()
            if (mode == "hostname") {
                server = runCatching { android.provider.Settings.Global.getString(cr, "private_dns_specifier") }.getOrNull()
                if (lp == null) active = !server.isNullOrBlank()
            }
        }
        val ours = server?.lowercase()?.let { s -> AD_BLOCK_SERVERS.any { s == it || s.endsWith(".$it") } } == true
        val blocking = if (active) testBlocking() else null
        return DnsStatus(active, server?.takeIf { it.isNotBlank() }, ours, blocking)
    }

    /** Pergunta ao DNS por domínios de anúncio conhecidos: bloqueadores respondem 0.0.0.0 ou nada. */
    private fun testBlocking(): Boolean? {
        val probes = listOf("doubleclick.net", "googleadservices.com", "ads.yahoo.com")
        var answered = 0
        var blocked = 0
        for (host in probes) {
            val r = runCatching { java.net.InetAddress.getAllByName(host).toList() }
            if (r.isFailure) { blocked++; answered++; continue }
            answered++
            if (r.getOrThrow().all { it.isAnyLocalAddress || it.isLoopbackAddress }) blocked++
        }
        // Sem internet tudo falha: aí não dá para afirmar nada.
        val online = runCatching { java.net.InetAddress.getAllByName("vss.lat").isNotEmpty() }.getOrDefault(false)
        if (!online || answered == 0) return null
        return blocked >= 2
    }

    fun labelOf(pkg: String): String = runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrDefault(pkg)

    companion object {
        /** DNS privado que bloqueia domínios de anúncio e rastreamento no aparelho todo. */
        const val AD_BLOCK_DNS = "dns.adguard-dns.com"
        /** Servidores conhecidos que bloqueiam anúncios. */
        val AD_BLOCK_SERVERS = listOf("adguard-dns.com", "dns.adguard.com", "dns.nextdns.io", "blahdns.com", "mullvad.net", "controld.com")
    }
}
