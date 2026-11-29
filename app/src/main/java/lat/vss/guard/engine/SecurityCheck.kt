package lat.vss.guard.engine

import android.Manifest
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.provider.Settings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/** Um item da checagem de segurança do sistema. action = qual tela abrir para corrigir. */
data class Check(val id: String, val title: String, val detail: String, val ok: Boolean, val severity: Int, val action: String? = null)

data class InstallerApp(val pkg: String, val label: String)

class SecurityCheck(private val context: Context) {
    private val pm = context.packageManager
    private val cr = context.contentResolver

    fun run(): List<Check> {
        val out = ArrayList<Check>()

        val km = context.getSystemService(KeyguardManager::class.java)
        val locked = km.isDeviceSecure
        out += Check("lock", if (locked) "Bloqueio de tela ativo" else "Sem bloqueio de tela",
            if (locked) "Senha, PIN, padrão ou biometria protegem o aparelho."
            else "Qualquer pessoa com o celular na mão abre seus apps e bancos. Ative um PIN ou senha.",
            locked, 3, "lock")

        val adb = Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1
        out += Check("adb", if (adb) "Depuração USB ligada" else "Depuração USB desligada",
            if (adb) "Permite instalar e controlar apps por cabo. Desligue se você não é desenvolvedor."
            else "Ninguém consegue controlar o aparelho pelo cabo USB.", !adb, 2, "dev")

        val patch = Build.VERSION.SECURITY_PATCH
        val age = runCatching {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(patch)!!.time
            ((System.currentTimeMillis() - d) / 86_400_000L).toInt()
        }.getOrDefault(0)
        val patchOk = age < 120
        out += Check("patch", if (patchOk) "Atualização de segurança em dia" else "Atualização de segurança atrasada",
            "Última atualização: $patch${if (age > 0) " (há ${age / 30} meses)" else ""}. " +
                if (patchOk) "Correções recentes contra falhas conhecidas." else "Procure por atualização do sistema. Aparelhos sem atualização ficam expostos a falhas já conhecidas.",
            patchOk, if (age > 365) 2 else 1, "update")

        val rooted = isRooted()
        out += Check("root", if (rooted) "Aparelho com root" else "Sistema original",
            if (rooted) "Com root, um app malicioso pode ganhar controle total. Bancos podem não funcionar."
            else "Nenhum sinal de root ou sistema modificado.", !rooted, 2)

        val enc = runCatching { context.getSystemService(DevicePolicyManager::class.java).storageEncryptionStatus }.getOrDefault(0)
        val encOk = enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE || enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER ||
            enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY
        out += Check("enc", if (encOk) "Armazenamento criptografado" else "Armazenamento sem criptografia",
            if (encOk) "Seus arquivos ficam ilegíveis sem o desbloqueio." else "Ative a criptografia nas configurações de segurança.",
            encOk, 1, "security")

        val installers = unknownSourceApps()
        out += Check("installers",
            if (installers.isEmpty()) "Nenhum app pode instalar outros" else "${installers.size} ${if (installers.size == 1) "app pode" else "apps podem"} instalar outros apps",
            if (installers.isEmpty()) "Só as lojas oficiais instalam apps."
            else "Golpes começam por aqui: um link no navegador ou no WhatsApp instala o app falso. Tire a permissão dos que não precisam.",
            installers.isEmpty(), 1, "installers")

        val oldAndroid = Build.VERSION.SDK_INT < 29
        out += Check("android", if (oldAndroid) "Android antigo" else "Versão do Android com suporte",
            "Android ${Build.VERSION.RELEASE}. " + if (oldAndroid) "Versões abaixo do 10 não recebem mais correções de segurança." else "Recebe proteções modernas de privacidade.",
            !oldAndroid, 1)

        val dev = Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        if (dev && !adb) out += Check("dev", "Opções do desenvolvedor ligadas", "Não é um risco sozinho, mas desligue se não usa.", false, 1, "dev")

        return out.sortedWith(compareBy<Check> { it.ok }.thenByDescending { it.severity })
    }

    /** Apps (fora as lojas) com a permissão "Instalar apps desconhecidos". */
    @Suppress("DEPRECATION")
    fun unknownSourceApps(): List<InstallerApp> {
        val op = AppOpsManager.permissionToOp(Manifest.permission.REQUEST_INSTALL_PACKAGES) ?: return emptyList()
        val ops = context.getSystemService(AppOpsManager::class.java)
        val stores = setOf("com.android.vending", "com.sec.android.app.samsungapps", "com.xiaomi.market", "com.huawei.appmarket",
            "com.amazon.venezia", "org.fdroid.fdroid", "com.heytap.market", "com.oppo.market", "com.vivo.appstore", "com.bbk.appstore")
        return pm.getInstalledApplications(0).filter { ai ->
            if (ai.packageName in stores || ai.packageName == context.packageName) return@filter false
            if (ai.flags and ApplicationInfo.FLAG_SYSTEM != 0 && ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0) return@filter false
            runCatching {
                val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(op, ai.uid, ai.packageName) else ops.checkOpNoThrow(op, ai.uid, ai.packageName)
                mode == AppOpsManager.MODE_ALLOWED
            }.getOrDefault(false)
        }.map { InstallerApp(it.packageName, it.loadLabel(pm).toString()) }.sortedBy { it.label.lowercase() }
    }

    private fun isRooted(): Boolean {
        if (Build.TAGS?.contains("test-keys") == true) return true
        val paths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/data/local/xbin/su", "/data/local/bin/su",
            "/system/sd/xbin/su", "/system/bin/failsafe/su", "/data/adb/magisk", "/system/app/Superuser.apk")
        if (paths.any { File(it).exists() }) return true
        val managers = listOf("com.topjohnwu.magisk", "eu.chainfire.supersu", "com.koushikdutta.superuser", "me.weishu.kernelsu", "com.noshufou.android.su")
        return managers.any { p -> runCatching { pm.getApplicationInfo(p, 0) }.isSuccess }
    }
}
