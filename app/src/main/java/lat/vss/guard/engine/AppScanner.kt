package lat.vss.guard.engine

import android.Manifest
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.provider.Telephony
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.zip.ZipFile

/** 1 = atenção, 2 = suspeito, 3 = perigoso */
data class Finding(val severity: Int, val title: String, val detail: String)

data class AppReport(
    val pkg: String,
    val label: String,
    val version: String,
    val installer: String?,
    val fromStore: Boolean,
    val sizeBytes: Long,
    val installedAt: Long,
    val findings: List<Finding>,
    val apkPath: String? = null, // preenchido para arquivos .apk encontrados no armazenamento
) {
    val level: Int
        get() {
            val top = findings.maxOfOrNull { it.severity } ?: 0
            val strong = findings.count { it.severity >= 2 }
            return if (strong >= 3) 3 else top
        }
}

data class ScanProgress(val done: Int, val total: Int, val current: String)

class AppScanner(private val context: Context) {
    private val pm = context.packageManager
    private val db = Signatures.get(context)

    private val trustedStores = setOf(
        "com.android.vending", "com.google.android.feedback", "com.amazon.venezia",
        "com.sec.android.app.samsungapps", "com.huawei.appmarket", "com.xiaomi.market",
        "com.xiaomi.mipicks", "com.heytap.market", "com.oppo.market", "com.bbk.appstore",
        "com.vivo.appstore", "com.motorola.ccc.ota", "org.fdroid.fdroid", "com.aurora.store",
        "com.apkpure.aegon", "com.transsion.phoenix",
    )

    /** Apps conhecidos que golpistas costumam copiar: nome na tela → pacotes oficiais. */
    private val famous = mapOf(
        "whatsapp" to setOf("com.whatsapp", "com.whatsapp.w4b"),
        "instagram" to setOf("com.instagram.android", "com.instagram.lite", "com.instagram.barcelona"),
        "facebook" to setOf("com.facebook.katana", "com.facebook.lite", "com.facebook.orca", "com.facebook.mlite"),
        "telegram" to setOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram"),
        "nubank" to setOf("com.nu.production"),
        "itaú" to setOf("com.itau", "com.itau.empresas", "com.itaucard", "br.com.itau.personnalite"),
        "bradesco" to setOf("com.bradesco", "br.com.bradesco.next", "com.bradesco.br.bradescocartoes"),
        "caixa" to setOf("br.com.gabba.Caixa", "br.gov.caixa.tem", "br.com.caixa.fgts.trabalhador", "br.gov.caixa.habitacao"),
        "banco do brasil" to setOf("br.com.bb.android"),
        "santander" to setOf("com.santander.app", "br.com.santander.way"),
        "mercado pago" to setOf("com.mercadopago.wallet"),
        "picpay" to setOf("com.picpay"),
        "inter" to setOf("br.com.intermedium"),
        "gov.br" to setOf("br.gov.meugovbr"),
        "google chrome" to setOf("com.android.chrome"),
        "youtube" to setOf("com.google.android.youtube", "com.google.android.apps.youtube.music"),
        "netflix" to setOf("com.netflix.mediaclient"),
        "tiktok" to setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go"),
        "play store" to setOf("com.android.vending"),
        "google play" to setOf("com.android.vending", "com.google.android.gms"),
    )

    private val cr = context.contentResolver
    private val enabledA11y = (Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").lowercase()
    private val enabledListeners = (Settings.Secure.getString(cr, "enabled_notification_listeners") ?: "").lowercase()
    private val activeAdmins = runCatching {
        context.getSystemService(DevicePolicyManager::class.java).activeAdmins?.map { it.packageName }?.toSet()
    }.getOrNull() ?: emptySet()
    private val defaultSms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()

    /** Todos os apps instalados pelo usuário (não do sistema), menos o próprio VSS Guard. */
    fun userPackages(): List<String> {
        @Suppress("DEPRECATION")
        val all = pm.getInstalledApplications(0)
        return all.filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != context.packageName }
            .map { it.packageName }
    }

    /** Analisa em paralelo (até 4 apps ao mesmo tempo): a análise profunda fica bem mais rápida. */
    fun scanAll(deep: Boolean, onProgress: (ScanProgress) -> Unit): List<AppReport> {
        val pkgs = userPackages()
        val out = java.util.Collections.synchronizedList(ArrayList<AppReport>(pkgs.size))
        val done = java.util.concurrent.atomic.AtomicInteger(0)
        val threads = if (deep) minOf(4, Runtime.getRuntime().availableProcessors()).coerceAtLeast(2) else 3
        val pool = java.util.concurrent.Executors.newFixedThreadPool(threads)
        pkgs.forEach { pkg ->
            pool.execute {
                runCatching { scanPackage(pkg, deep) }.getOrNull()?.let(out::add)
                onProgress(ScanProgress(done.incrementAndGet(), pkgs.size, pkg))
            }
        }
        pool.shutdown()
        pool.awaitTermination(30, java.util.concurrent.TimeUnit.MINUTES)
        onProgress(ScanProgress(pkgs.size, pkgs.size, ""))
        return out.toList().sortedWith(compareByDescending<AppReport> { it.level }.thenBy { it.label.lowercase() })
    }

    @Suppress("DEPRECATION")
    private fun info(pkg: String): PackageInfo {
        var flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS
        flags = flags or if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        return pm.getPackageInfo(pkg, flags)
    }

    @Suppress("DEPRECATION")
    private fun installerOf(pkg: String): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).installingPackageName
        else pm.getInstallerPackageName(pkg)
    }.getOrNull()

    fun scanPackage(pkg: String, deep: Boolean): AppReport {
        val pi = info(pkg)
        val ai = pi.applicationInfo!!
        val label = ai.loadLabel(pm).toString()
        val installer = installerOf(pkg)
        val fromStore = installer != null && installer in trustedStores
        val apkFiles = buildList {
            ai.sourceDir?.let { add(File(it)) }
            ai.splitSourceDirs?.forEach { add(File(it)) }
        }
        val size = apkFiles.sumOf { it.length() }
        val f = ArrayList<Finding>()

        // 1) Base de ameaças conhecidas
        db.packages[pkg.lowercase()]?.let { f += Finding(3, "Ameaça conhecida: $it", "Este pacote está na lista de ameaças do VSS Guard.") }
        val certs = certSha256(pi)
        certs.firstNotNullOfOrNull { db.certs[it] }?.let {
            f += Finding(3, "Assinatura de ameaça conhecida: $it", "O certificado deste app é usado por apps maliciosos conhecidos.")
        }

        analyzeCommon(pi, label, fromStore, launcher = pm.getLaunchIntentForPackage(pkg) != null, f)

        // Permissões ativas agora (só faz sentido para apps instalados)
        if (pkg.lowercase() in activeAdmins) {
            f += Finding(if (fromStore) 2 else 3, "É administrador do aparelho",
                "Apps com esse poder podem bloquear a tela, apagar dados e dificultar a própria remoção. Desative em Configurações > Segurança > Apps de administração antes de desinstalar.")
        }
        if (enabledA11y.contains("$pkg/".lowercase())) {
            f += Finding(if (fromStore) 1 else 3, "Acessibilidade ligada",
                "Pode ler tudo o que aparece na tela e tocar por você. É o recurso mais usado por golpes bancários.")
        }
        if (enabledListeners.contains("$pkg/".lowercase())) {
            f += Finding(if (fromStore) 1 else 2, "Lê suas notificações",
                "Pode ler mensagens e códigos de verificação que chegam por notificação.")
        }
        if (overlayAllowed(ai.uid, pkg)) {
            f += Finding(if (fromStore) 1 else 2, "Pode aparecer por cima de outros apps",
                "É assim que muitos adwares mostram anúncios em tela cheia fora do app.")
        }
        if (!fromStore) {
            f += Finding(1, "Instalado fora de loja oficial",
                if (installer == null) "Não sabemos de onde veio: provavelmente de um arquivo .apk." else "Instalado por: $installer")
        }

        if (deep) deepScan(apkFiles, f)

        val ignored = pkg in Prefs.ignored
        return AppReport(
            pkg = pkg, label = label, version = pi.versionName ?: "",
            installer = installer, fromStore = fromStore, sizeBytes = size,
            installedAt = pi.firstInstallTime,
            findings = if (ignored) emptyList() else f.sortedByDescending { it.severity },
        )
    }

    /** Regras que valem para app instalado e para arquivo .apk. */
    private fun analyzeCommon(pi: PackageInfo, label: String, fromStore: Boolean, launcher: Boolean, f: MutableList<Finding>) {
        val pkg = pi.packageName
        val perms = pi.requestedPermissions?.toSet() ?: emptySet()
        val services = pi.services ?: emptyArray()
        val receivers = pi.receivers ?: emptyArray()
        val unknown = !fromStore

        // Imitando um app famoso
        val name = label.lowercase().trim()
        for ((brand, official) in famous) {
            val looksLike = name == brand || (brand.length >= 5 && name.contains(brand))
            if (looksLike && pkg !in official && unknown) {
                f += Finding(3, "Se passa por \"${label}\"",
                    "O nome imita um app conhecido, mas o pacote ($pkg) não é o oficial. Golpe comum para roubar senhas e dinheiro.")
                break
            }
        }

        val hasA11y = services.any { it.permission == Manifest.permission.BIND_ACCESSIBILITY_SERVICE }
        val hasAdmin = receivers.any { it.permission == Manifest.permission.BIND_DEVICE_ADMIN }
        val hasListener = services.any { it.permission == Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE }
        val sms = perms.any { it in setOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS) }
        val overlay = Manifest.permission.SYSTEM_ALERT_WINDOW in perms
        val installs = Manifest.permission.REQUEST_INSTALL_PACKAGES in perms
        val boot = Manifest.permission.RECEIVE_BOOT_COMPLETED in perms
        val calls = Manifest.permission.READ_CALL_LOG in perms || "android.permission.PROCESS_OUTGOING_CALLS" in perms

        if (unknown && hasA11y && (overlay || sms)) {
            f += Finding(3, "Combinação típica de trojan bancário",
                "Pede acessibilidade junto com ${if (overlay) "sobreposição de tela" else "SMS"}. Assim um app consegue mostrar telas falsas de banco e capturar senhas e códigos.")
        } else if (unknown && hasA11y) {
            f += Finding(2, "Pede controle por acessibilidade", "Fora da loja oficial, isso merece cuidado.")
        }
        if (sms && pkg != defaultSms) {
            f += Finding(if (unknown) 3 else 2, "Acessa seus SMS",
                "Pode ler códigos de verificação do banco e de contas. Só o app de mensagens precisa disso.")
        }
        if (hasAdmin && unknown) f += Finding(2, "Pode virar administrador do aparelho", "Usado por apps que tentam impedir a desinstalação.")
        if (hasListener && unknown) f += Finding(1, "Pode ler notificações", "Pede acesso às suas notificações.")
        if (installs && unknown) f += Finding(2, "Pode instalar outros apps", "Comum em apps que baixam outros apps escondidos (droppers).")
        if (calls && unknown) f += Finding(2, "Acessa suas chamadas", "Lê o histórico ou as ligações que você faz.")

        if (!launcher && perms.contains(Manifest.permission.INTERNET)) {
            val stealth = overlay || hasA11y || boot
            f += if (stealth && unknown) Finding(3, "Escondido e roda sozinho",
                "Não tem ícone na tela inicial, inicia com o aparelho e pode aparecer por cima de outros apps. É o comportamento clássico de adware.")
            else Finding(1, "Sem ícone na tela inicial", "Não aparece na gaveta de apps. Pode ser normal (teclados, plugins), mas confira se você reconhece.")
        }
        if (isDebugCert(pi)) f += Finding(2, "Assinado com chave de teste", "Apps legítimos publicados não usam a chave de depuração do Android.")
    }

    // ---------- varredura profunda: hash do APK e marcas no código ----------

    private fun deepScan(apks: List<File>, f: MutableList<Finding>) {
        apks.firstOrNull()?.let { base ->
            val hash = sha256(base)
            db.sha256[hash]?.let { f += Finding(3, "Arquivo malicioso conhecido: $it", "O APK é idêntico a uma ameaça catalogada.") }
        }
        val found = LinkedHashMap<String, Marker>()
        for (apk in apks) {
            runCatching {
                ZipFile(apk).use { zip ->
                    zip.entries().asSequence()
                        .filter { it.name.startsWith("classes") && it.name.endsWith(".dex") }
                        .forEach { e -> zip.getInputStream(e).use { s -> searchMarkers(s, db.markers).forEach { found[it.name] = it } } }
                }
            }
        }
        found.values.forEach { m ->
            f += Finding(m.severity, if (m.severity >= 3) "Código malicioso: ${m.name}" else "SDK de anúncios agressivo: ${m.name}",
                if (m.severity >= 3) "O código do app contém partes de uma família de malware conhecida."
                else "Esse kit é conhecido por anúncios fora do app, notificações de propaganda ou atalhos indesejados.")
        }
    }

    private fun searchMarkers(input: java.io.InputStream, markers: List<Marker>): List<Marker> {
        if (markers.isEmpty()) return emptyList()
        val pats = markers.map { it to it.pattern.toByteArray(Charsets.UTF_8) }
        val maxLen = pats.maxOf { it.second.size }
        val buf = ByteArray(1 shl 20)
        var carry = 0
        val hits = HashSet<Marker>()
        while (true) {
            val n = input.read(buf, carry, buf.size - carry)
            if (n <= 0) break
            val len = carry + n
            for ((m, p) in pats) if (m !in hits && indexOf(buf, len, p) >= 0) hits += m
            if (hits.size == pats.size) break
            carry = minOf(maxLen - 1, len)
            System.arraycopy(buf, len - carry, buf, 0, carry)
        }
        return hits.toList()
    }

    private fun indexOf(buf: ByteArray, len: Int, p: ByteArray): Int {
        if (p.isEmpty() || p.size > len) return -1
        val first = p[0]
        var i = 0
        val last = len - p.size
        while (i <= last) {
            if (buf[i] == first) {
                var j = 1
                while (j < p.size && buf[i + j] == p[j]) j++
                if (j == p.size) return i
            }
            i++
        }
        return -1
    }

    // ---------- arquivos .apk no armazenamento ----------

    /** Analisa arquivos .apk guardados no aparelho (Downloads, WhatsApp etc.) antes que sejam instalados. */
    fun scanApkFiles(deep: Boolean): List<AppReport> {
        val root = Environment.getExternalStorageDirectory()
        val files = ArrayList<File>()
        fun walk(dir: File, depth: Int) {
            if (depth > 8 || files.size > 400) return
            val list = dir.listFiles() ?: return
            for (x in list) {
                if (x.isDirectory) {
                    if (x.name == "Android" && depth == 0) continue
                    walk(x, depth + 1)
                } else if (x.name.endsWith(".apk", ignoreCase = true)) files += x
            }
        }
        walk(root, 0)
        return files.mapNotNull { runCatching { scanApkFile(it, deep) }.getOrNull() }
            .sortedByDescending { it.level }
    }

    @Suppress("DEPRECATION")
    fun scanApkFile(file: File, deep: Boolean): AppReport? {
        var flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS
        flags = flags or if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val pi = pm.getPackageArchiveInfo(file.path, flags) ?: return null
        val ai = pi.applicationInfo ?: return null
        ai.sourceDir = file.path
        ai.publicSourceDir = file.path
        val label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(file.nameWithoutExtension)
        val f = ArrayList<Finding>()
        db.packages[pi.packageName.lowercase()]?.let { f += Finding(3, "Ameaça conhecida: $it", "Este arquivo instala um app da lista de ameaças.") }
        certSha256(pi).firstNotNullOfOrNull { db.certs[it] }?.let { f += Finding(3, "Assinatura de ameaça conhecida: $it", "Certificado usado por apps maliciosos.") }
        analyzeCommon(pi, label, fromStore = false, launcher = true, f = f)
        // Para arquivo, "fora da loja" é óbvio: não conta como achado.
        if (deep) deepScan(listOf(file), f)
        return AppReport(
            pkg = pi.packageName, label = label, version = pi.versionName ?: "", installer = null,
            fromStore = false, sizeBytes = file.length(), installedAt = file.lastModified(),
            findings = f.sortedByDescending { it.severity }, apkPath = file.path,
        )
    }

    // ---------- utilidades ----------

    @Suppress("DEPRECATION")
    private fun overlayAllowed(uid: Int, pkg: String): Boolean = runCatching {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, pkg)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, pkg)
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun rawSignatures(pi: PackageInfo): List<ByteArray> =
        if (Build.VERSION.SDK_INT >= 28) {
            val si = pi.signingInfo
            val arr = if (si == null) null else if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
            arr?.map { it.toByteArray() } ?: emptyList()
        } else pi.signatures?.map { it.toByteArray() } ?: emptyList()

    private fun certSha256(pi: PackageInfo): List<String> = rawSignatures(pi).map { hex(MessageDigest.getInstance("SHA-256").digest(it)) }

    private fun isDebugCert(pi: PackageInfo): Boolean = rawSignatures(pi).any { bytes ->
        runCatching {
            val c = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate
            c.subjectX500Principal.name.contains("CN=Android Debug", ignoreCase = true)
        }.getOrDefault(false)
    }

    companion object {
        fun sha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { s ->
                val b = ByteArray(1 shl 16)
                while (true) { val n = s.read(b); if (n <= 0) break; md.update(b, 0, n) }
            }
            return hex(md.digest())
        }

        fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }
    }
}
