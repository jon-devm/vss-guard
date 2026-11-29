package lat.vss.guard.engine

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager

/** Quem tem acesso a quê: câmera, microfone, localização, contatos, SMS etc. (só permissões concedidas). */
data class PrivacyGroup(val id: String, val title: String, val detail: String, val apps: List<AppUse>)

class PrivacyScanner(private val context: Context) {
    private val pm = context.packageManager

    private val groups = listOf(
        Triple("bg_location", "Localização em segundo plano", "Sabem onde você está mesmo com o app fechado.") to setOf("android.permission.ACCESS_BACKGROUND_LOCATION"),
        Triple("mic", "Microfone", "Podem gravar áudio.") to setOf("android.permission.RECORD_AUDIO"),
        Triple("camera", "Câmera", "Podem tirar fotos e gravar vídeo.") to setOf("android.permission.CAMERA"),
        Triple("sms", "SMS", "Leem suas mensagens, inclusive códigos de verificação.") to setOf("android.permission.READ_SMS", "android.permission.RECEIVE_SMS"),
        Triple("calls", "Chamadas", "Veem o histórico ou fazem ligações.") to setOf("android.permission.READ_CALL_LOG", "android.permission.CALL_PHONE", "android.permission.READ_PHONE_STATE"),
        Triple("contacts", "Contatos", "Leem sua agenda.") to setOf("android.permission.READ_CONTACTS"),
        Triple("location", "Localização", "Sabem onde você está quando estão abertos.") to setOf("android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION"),
        Triple("media", "Fotos e arquivos", "Veem suas fotos, vídeos e arquivos.") to setOf("android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO", "android.permission.READ_EXTERNAL_STORAGE"),
        Triple("calendar", "Agenda", "Leem seus compromissos.") to setOf("android.permission.READ_CALENDAR"),
    )

    @Suppress("DEPRECATION")
    fun scan(): List<PrivacyGroup> {
        val apps = pm.getInstalledApplications(0).filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != context.packageName }
        val granted = HashMap<String, Set<String>>()
        val labels = HashMap<String, String>()
        apps.forEach { ai ->
            val pi = runCatching { pm.getPackageInfo(ai.packageName, PackageManager.GET_PERMISSIONS) }.getOrNull() ?: return@forEach
            granted[ai.packageName] = grantedOf(pi)
            labels[ai.packageName] = ai.loadLabel(pm).toString()
        }
        return groups.map { (meta, perms) ->
            val list = granted.filter { (_, g) -> g.any { it in perms } }.keys
                .map { AppUse(it, labels[it] ?: it, 0L, 0L) }.sortedBy { it.label.lowercase() }
            PrivacyGroup(meta.first, meta.second, meta.third, list)
        }.filter { it.apps.isNotEmpty() }
    }

    private fun grantedOf(pi: PackageInfo): Set<String> {
        val names = pi.requestedPermissions ?: return emptySet()
        val flags = pi.requestedPermissionsFlags ?: return emptySet()
        return names.indices.filter { flags[it] and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0 }.map { names[it] }.toSet()
    }
}
