package lat.vss.guard

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import lat.vss.guard.engine.Optimizer

/** Estado das permissões e atalhos para as telas do sistema. */
object Perms {
    fun allFiles(c: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(c, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun usage(c: Context): Boolean = Optimizer(c).hasUsageAccess()

    fun notifications(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED


    private fun pkgUri(c: Context) = Uri.parse("package:${c.packageName}")

    fun open(c: Context, vararg intents: Intent) {
        for (i in intents) {
            try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: ActivityNotFoundException) { } catch (_: SecurityException) { }
        }
    }

    fun openAllFiles(c: Context) = open(c,
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkgUri(c)),
        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri(c)))

    fun openUsage(c: Context) = open(c,
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, pkgUri(c)),
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))

    /** Tela de notificações de um app: é por ela que o usuário desliga as propagandas dele. */
    fun openAppNotifications(c: Context, pkg: String) = open(c,
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))

    fun openAppDetails(c: Context, pkg: String) = open(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))

    fun uninstall(c: Context, pkg: String) = open(c,
        Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))

    fun openOverlay(c: Context, pkg: String) = open(c,
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkg")),
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))

    fun openAccessibility(c: Context) = open(c, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    fun openSecurity(c: Context) = open(c, Intent(Settings.ACTION_SECURITY_SETTINGS), Intent(Settings.ACTION_SETTINGS))
    fun openNetwork(c: Context) = open(c, Intent(Settings.ACTION_WIRELESS_SETTINGS), Intent(Settings.ACTION_SETTINGS))
    fun openBattery(c: Context) = open(c, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), Intent(Settings.ACTION_SETTINGS))
    fun openStorage(c: Context) = open(c, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS), Intent(Settings.ACTION_SETTINGS))

    fun openUnknownSources(c: Context, pkg: String) = open(c,
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$pkg")),
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
    fun openDevOptions(c: Context) = open(c, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), Intent(Settings.ACTION_SETTINGS))
    fun openLock(c: Context) = open(c, Intent(android.app.admin.DevicePolicyManager.ACTION_SET_NEW_PASSWORD), Intent(Settings.ACTION_SECURITY_SETTINGS))
    fun openUpdate(c: Context) = open(c, Intent("android.settings.SYSTEM_UPDATE_SETTINGS"), Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), Intent(Settings.ACTION_SETTINGS))

    fun paste(c: Context): String =
        c.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c)?.toString() ?: ""

    fun copy(c: Context, text: String) {
        c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("VSS Guard", text))
    }
}
