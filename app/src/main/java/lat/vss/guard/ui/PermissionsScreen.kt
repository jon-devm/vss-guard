package lat.vss.guard.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import lat.vss.guard.Perms

@Composable
fun PermissionsScreen(vm: GuardViewModel, modifier: Modifier, back: () -> Unit) {
    val perms by vm.perms.collectAsState()
    val ctx = LocalContext.current
    val runtime = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.onResume() }

    @Composable
    fun Item(title: String, why: String, ok: Boolean, grant: () -> Unit) {
        ListRow(title, why) {
            if (ok) Icon(Icons.Outlined.CheckCircle, null, tint = G.accent, modifier = Modifier.size(24.dp))
            else GhostButton("Permitir", grant)
        }
    }

    LazyColumn(modifier, contentPadding = ScreenPadding) {
        item {
            ScreenHeader("Permissões", "O VSS Guard só usa cada uma para a função descrita. Nada sai do seu aparelho.", back)
            Spacer(Modifier.height(18.dp))
            Block {
                Item("Acesso aos arquivos", "Limpeza e análise de instaladores .apk", perms.allFiles) {
                    if (Build.VERSION.SDK_INT >= 30) Perms.openAllFiles(ctx)
                    else runtime.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
                }
                Hairline()
                Item("Acesso de uso", "Detector de anúncios, apps parados e caches", perms.usage) { Perms.openUsage(ctx) }
                Hairline()
                Item("Notificações", "Avisos da proteção automática", perms.notifications) {
                    if (Build.VERSION.SDK_INT >= 33) runtime.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
                Hairline()
                Item("Acesso às notificações", "Escudo contra notificações de propaganda", perms.listener) { Perms.openListener(ctx) }
            }
        }
    }
}
