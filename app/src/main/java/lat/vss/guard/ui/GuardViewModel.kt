package lat.vss.guard.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lat.vss.guard.Perms
import lat.vss.guard.engine.AppReport
import lat.vss.guard.engine.AppScanner
import lat.vss.guard.engine.AppUse
import lat.vss.guard.engine.Battery
import lat.vss.guard.engine.BoostResult
import lat.vss.guard.engine.Disk
import lat.vss.guard.engine.ForegroundEvent
import lat.vss.guard.engine.JunkGroup
import lat.vss.guard.engine.JunkScanner
import lat.vss.guard.engine.Mem
import lat.vss.guard.engine.Optimizer
import lat.vss.guard.engine.Prefs
import lat.vss.guard.engine.Signatures
import lat.vss.guard.engine.Check
import lat.vss.guard.engine.InstallerApp
import lat.vss.guard.engine.LinkChecker
import lat.vss.guard.engine.LinkReport
import lat.vss.guard.engine.PrivacyGroup
import lat.vss.guard.engine.PrivacyScanner
import lat.vss.guard.engine.SecurityCheck
import lat.vss.guard.service.CleanWorker
import lat.vss.guard.service.GuardWorker
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

data class PermState(val allFiles: Boolean = false, val usage: Boolean = false, val notifications: Boolean = false) {
    val missing: Int get() = listOf(allFiles, usage, notifications).count { !it }
}

data class ScanState(
    val running: Boolean = false,
    val deep: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val current: String = "",
    val apps: List<AppReport>? = null,
    val apks: List<AppReport> = emptyList(),
    val finishedAt: Long = 0,
)

data class CleanState(
    val running: Boolean = false,
    val deep: Boolean = false,
    val progress: String = "",
    val groups: List<JunkGroup>? = null,
    val selected: Set<String> = emptySet(),
    val freed: Long? = null,
    val cleaning: Boolean = false,
)

data class Insights(
    val loading: Boolean = false,
    val recent: List<ForegroundEvent> = emptyList(),
    val unused: List<AppUse> = emptyList(),
    val caches: List<AppUse> = emptyList(),
    val overlay: List<AppUse> = emptyList(),
)

class GuardViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val opt = Optimizer(app)

    private val _mem = MutableStateFlow(opt.memory()); val mem: StateFlow<Mem> = _mem.asStateFlow()
    private val _disk = MutableStateFlow(opt.disk()); val disk: StateFlow<Disk> = _disk.asStateFlow()
    private val _battery = MutableStateFlow(opt.battery()); val battery: StateFlow<Battery> = _battery.asStateFlow()
    private val _perms = MutableStateFlow(PermState()); val perms: StateFlow<PermState> = _perms.asStateFlow()
    private val _scan = MutableStateFlow(ScanState()); val scan: StateFlow<ScanState> = _scan.asStateFlow()
    private val _clean = MutableStateFlow(CleanState()); val clean: StateFlow<CleanState> = _clean.asStateFlow()
    private val _insights = MutableStateFlow(Insights()); val insights: StateFlow<Insights> = _insights.asStateFlow()
    private val _boost = MutableStateFlow<BoostResult?>(null); val boost: StateFlow<BoostResult?> = _boost.asStateFlow()
    private val _boosting = MutableStateFlow(false); val boosting: StateFlow<Boolean> = _boosting.asStateFlow()
    private val _auto = MutableStateFlow(Prefs.autoProtect); val auto: StateFlow<Boolean> = _auto.asStateFlow()
    private val _sigVersion = MutableStateFlow(Signatures.get(app).let { "v${it.version} · ${it.size} regras" })
    val sigVersion: StateFlow<String> = _sigVersion.asStateFlow()
    private val _security = MutableStateFlow<List<Check>?>(null); val security: StateFlow<List<Check>?> = _security.asStateFlow()
    private val _installers = MutableStateFlow<List<InstallerApp>>(emptyList()); val installers: StateFlow<List<InstallerApp>> = _installers.asStateFlow()
    private val _privacy = MutableStateFlow<List<PrivacyGroup>?>(null); val privacy: StateFlow<List<PrivacyGroup>?> = _privacy.asStateFlow()
    private val _link = MutableStateFlow<LinkReport?>(null); val link: StateFlow<LinkReport?> = _link.asStateFlow()
    private val _linkBusy = MutableStateFlow(false); val linkBusy: StateFlow<Boolean> = _linkBusy.asStateFlow()
    private val _autoClean = MutableStateFlow(Prefs.autoClean); val autoClean: StateFlow<Boolean> = _autoClean.asStateFlow()
    private val _open = MutableStateFlow<Sub?>(null); val openRequest: StateFlow<Sub?> = _open.asStateFlow()
    private val _ignored = MutableStateFlow(Prefs.ignored); val ignored: StateFlow<Set<String>> = _ignored.asStateFlow()
    private val _dns = MutableStateFlow<lat.vss.guard.engine.DnsStatus?>(null); val dns: StateFlow<lat.vss.guard.engine.DnsStatus?> = _dns.asStateFlow()
    private val _dnsBusy = MutableStateFlow(false); val dnsBusy: StateFlow<Boolean> = _dnsBusy.asStateFlow()
    private val _userApps = MutableStateFlow<List<AppUse>?>(null); val userApps: StateFlow<List<AppUse>?> = _userApps.asStateFlow()

    fun onResume() {
        _perms.value = PermState(Perms.allFiles(ctx), Perms.usage(ctx), Perms.notifications(ctx))
        _mem.value = opt.memory(); _disk.value = opt.disk(); _battery.value = opt.battery()
        pruneUninstalled()
        loadSecurity()
        checkDns()
    }

    fun checkDns() {
        if (_dnsBusy.value) return
        _dnsBusy.value = true
        viewModelScope.launch(Dispatchers.IO) {
            _dns.value = runCatching { opt.dnsStatus() }.getOrNull()
            _dnsBusy.value = false
        }
    }

    // ---------------- Checagem, privacidade, links ----------------

    fun loadSecurity() {
        viewModelScope.launch(Dispatchers.IO) {
            val sc = SecurityCheck(ctx)
            _security.value = runCatching { sc.run() }.getOrDefault(emptyList())
            _installers.value = runCatching { sc.unknownSourceApps() }.getOrDefault(emptyList())
        }
    }

    fun loadPrivacy() {
        viewModelScope.launch(Dispatchers.IO) { _privacy.value = runCatching { PrivacyScanner(ctx).scan() }.getOrDefault(emptyList()) }
    }

    fun checkLink(text: String) {
        if (text.isBlank() || _linkBusy.value) return
        _linkBusy.value = true
        viewModelScope.launch(Dispatchers.IO) {
            Signatures.refresh(ctx)
            _link.value = runCatching { LinkChecker(ctx).check(text) }.getOrNull()
            _linkBusy.value = false
        }
    }

    fun clearLink() { _link.value = null }

    fun consumeOpen() { _open.value = null }

    /** Algo chegou de fora: um .apk para analisar antes de instalar ou um link compartilhado. */
    fun handleIncoming(intent: Intent?) {
        intent ?: return
        val type = intent.type ?: ""
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> if (type.startsWith("text/")) null else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            else -> null
        }
        if (intent.action == Intent.ACTION_SEND && type.startsWith("text/")) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            _link.value = null
            _open.value = Sub.Link(text)
            checkLink(text)
            return
        }
        if (uri == null || !(type == "application/vnd.android.package-archive" || uri.toString().endsWith(".apk", true))) return
        _scan.update { it.copy(running = true, current = "Analisando o instalador", total = 0) }
        viewModelScope.launch(Dispatchers.IO) {
            val report = runCatching {
                val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                } ?: "instalador.apk"
                val dir = File(ctx.cacheDir, "incoming").apply { mkdirs() }
                val file = File(dir, name.replace(Regex("[^A-Za-z0-9._-]"), "_").let { if (it.endsWith(".apk", true)) it else "$it.apk" })
                ctx.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
                Signatures.refresh(ctx)
                AppScanner(ctx).scanApkFile(file, deep = true)
            }.getOrNull()
            _scan.update { s -> s.copy(running = false, current = "", apks = listOfNotNull(report) + s.apks.filter { it.apkPath != report?.apkPath }) }
            if (report != null) _open.value = Sub.Detail(report.pkg, report.apkPath)
        }
    }

    fun isIncoming(path: String) = path.startsWith(File(ctx.cacheDir, "incoming").path)

    fun setAutoClean(on: Boolean) {
        Prefs.autoClean = on; _autoClean.value = on
        if (on) CleanWorker.schedule(ctx) else CleanWorker.cancel(ctx)
    }

    /** Pontuação de 0 a 100 que resume o estado do aparelho. */
    fun score(): Int {
        var s = 100
        val apps = _scan.value.apps
        if (apps == null && Prefs.lastScanAt == 0L) s -= 10
        apps?.let { list ->
            s -= list.count { it.level >= 3 } * 25
            s -= list.count { it.level == 2 } * 8
        } ?: run { s -= Prefs.lastThreats * 15 }
        s -= _scan.value.apks.count { it.level >= 3 } * 10
        if (_disk.value.usedPct > 0.9f) s -= 12 else if (_disk.value.usedPct > 0.8f) s -= 6
        if (_mem.value.usedPct > 0.85f) s -= 5
        if (!_perms.value.allFiles || !_perms.value.usage) s -= 4
        if (!Prefs.autoProtect) s -= 6
        _security.value?.filter { !it.ok }?.forEach { s -= when (it.severity) { 3 -> 15; 2 -> 6; else -> 2 } }
        return s.coerceIn(0, 100)
    }

    // ---------------- Proteção ----------------

    fun setDeepScan(deep: Boolean) = _scan.update { it.copy(deep = deep) }

    fun runScan() {
        if (_scan.value.running) return
        val deep = _scan.value.deep
        _scan.update { it.copy(running = true, done = 0, total = 0, current = "Atualizando a base de ameaças") }
        viewModelScope.launch(Dispatchers.IO) {
            Signatures.refresh(ctx)
            _sigVersion.value = Signatures.get(ctx).let { "v${it.version} · ${it.size} regras" }
            val scanner = AppScanner(ctx)
            val apps = scanner.scanAll(deep) { p -> _scan.update { it.copy(done = p.done, total = p.total, current = p.current) } }
            _scan.update { it.copy(current = "Procurando instaladores .apk") }
            val apks = if (Perms.allFiles(ctx)) runCatching { scanner.scanApkFiles(deep) }.getOrDefault(emptyList()) else emptyList()
            GuardWorker.checkChanged(ctx) // marca o ponto de partida da proteção automática
            val threats = apps.count { it.level >= 2 }
            Prefs.lastScanAt = System.currentTimeMillis(); Prefs.lastThreats = threats
            _scan.update { it.copy(running = false, apps = apps, apks = apks, finishedAt = System.currentTimeMillis(), current = "") }
        }
    }

    fun updateSignatures(done: (Boolean) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val changed = Signatures.refresh(ctx, force = true)
            _sigVersion.value = Signatures.get(ctx).let { "v${it.version} · ${it.size} regras" }
            withContext(Dispatchers.Main) { done(changed) }
        }
    }

    fun ignore(pkg: String, on: Boolean) {
        Prefs.ignore(pkg, on)
        _ignored.value = Prefs.ignored
        viewModelScope.launch(Dispatchers.IO) {
            val r = runCatching { AppScanner(ctx).scanPackage(pkg, _scan.value.deep) }.getOrNull() ?: return@launch
            _scan.update { s -> s.copy(apps = s.apps?.map { if (it.pkg == pkg) r else it }?.sortedByDescending { it.level }) }
        }
    }

    fun deleteApk(path: String): Boolean {
        val ok = File(path).delete()
        if (ok) _scan.update { s -> s.copy(apks = s.apks.filter { it.apkPath != path }) }
        return ok
    }

    private fun pruneUninstalled() {
        val apps = _scan.value.apps ?: return
        val pm = ctx.packageManager
        val still = apps.filter { r -> runCatching { pm.getApplicationInfo(r.pkg, 0) }.isSuccess }
        if (still.size != apps.size) {
            _scan.update { it.copy(apps = still) }
            Prefs.lastThreats = still.count { it.level >= 2 }
        }
    }

    fun setAuto(on: Boolean) {
        Prefs.autoProtect = on; _auto.value = on
        if (on) GuardWorker.schedule(ctx) else GuardWorker.cancel(ctx)
    }

    // ---------------- Limpeza ----------------

    fun setDeepClean(deep: Boolean) = _clean.update { it.copy(deep = deep) }

    fun runClean() {
        if (_clean.value.running) return
        val deep = _clean.value.deep
        _clean.update { it.copy(running = true, progress = "Começando", freed = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val groups = JunkScanner(ctx).scan(deep) { p -> _clean.update { it.copy(progress = p) } }
            val selected = groups.filter { it.safe }.flatMap { g -> g.items.map { it.path } }.toSet()
            _clean.update { it.copy(running = false, groups = groups, selected = selected) }
        }
    }

    fun togglePath(path: String) = _clean.update { s ->
        s.copy(selected = if (path in s.selected) s.selected - path else s.selected + path)
    }

    fun toggleGroup(g: JunkGroup) = _clean.update { s ->
        val paths = g.items.map { it.path }
        val all = paths.all { it in s.selected }
        s.copy(selected = if (all) s.selected - paths.toSet() else s.selected + paths)
    }

    fun selectedBytes(s: CleanState): Long =
        s.groups?.flatMap { it.items }?.filter { it.path in s.selected }?.distinctBy { it.path }?.sumOf { it.size } ?: 0L

    fun cleanSelected() {
        val s = _clean.value
        if (s.cleaning || s.selected.isEmpty()) return
        _clean.update { it.copy(cleaning = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val freed = JunkScanner(ctx).delete(s.selected)
            Prefs.lastCleanBytes = freed
            Prefs.totalCleanBytes = Prefs.totalCleanBytes + freed
            val left = s.groups?.map { g -> g.copy(items = g.items.filter { it.path !in s.selected }) }?.filter { it.items.isNotEmpty() }
            _disk.value = opt.disk()
            _clean.update { it.copy(cleaning = false, freed = freed, groups = left, selected = emptySet()) }
        }
    }

    // ---------------- Otimização ----------------

    fun runBoost() {
        if (_boosting.value) return
        _boosting.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val r = opt.boost()
            _mem.value = opt.memory()
            _boost.value = r
            _boosting.value = false
        }
    }

    fun loadInsights() {
        if (_insights.value.loading) return
        _insights.update { it.copy(loading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val recent = runCatching { opt.recentForeground() }.getOrDefault(emptyList())
            val overlay = runCatching { opt.overlayApps() }.getOrDefault(emptyList())
            val unused = runCatching { opt.unusedApps() }.getOrDefault(emptyList())
            val caches = runCatching { opt.appCaches() }.getOrDefault(emptyList())
            _insights.value = Insights(false, recent, unused, caches, overlay)
        }
    }

    /** Apps do usuário para a tela de notificações: os suspeitos e os que aparecem por cima vêm primeiro. */
    fun loadUserApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val pm = ctx.packageManager
            val risk = _scan.value.apps?.associate { it.pkg to it.level } ?: emptyMap()
            val overlay = runCatching { opt.overlayApps().map { it.pkg }.toSet() }.getOrDefault(emptySet())
            @Suppress("DEPRECATION")
            val list = pm.getInstalledApplications(0)
                .filter { it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != ctx.packageName }
                .map { AppUse(it.packageName, it.loadLabel(pm).toString(), 0L, 0L) }
                .sortedWith(compareByDescending<AppUse> { (risk[it.pkg] ?: 0) + if (it.pkg in overlay) 2 else 0 }.thenBy { it.label.lowercase() })
            _userApps.value = list
        }
    }

    fun riskOf(pkg: String): Int = _scan.value.apps?.firstOrNull { it.pkg == pkg }?.level ?: 0

    fun label(pkg: String) = opt.labelOf(pkg)

}
