package lat.vss.guard.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import lat.vss.guard.Perms

/**
 * Escudo de notificações sem pedir acesso às notificações: o Play Protect bloqueia apps baixados
 * fora da loja que pedem esse acesso. Aqui o usuário desliga as notificações de cada app na
 * própria tela do Android, com os suspeitos primeiro.
 */
@Composable
fun ShieldScreen(vm: GuardViewModel, modifier: Modifier, back: () -> Unit) {
    val apps by vm.userApps.collectAsState()
    val insights by vm.insights.collectAsState()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { vm.loadUserApps() }
    val overlay = insights.overlay.map { it.pkg }.toSet()

    LazyColumn(modifier, contentPadding = ScreenPadding) {
        item {
            ScreenHeader("Escudo de notificações",
                "Toque no app que manda propaganda e desligue as notificações dele. Apps suspeitos e os que aparecem por cima de outros vêm primeiro.", back)
            Spacer(Modifier.height(10.dp))
            Note("Dica: puxe a notificação de propaganda para o lado e segure. O Android mostra qual app mandou.")
        }
        item {
            SectionLabel("Seus apps")
            val list = apps
            if (list == null) Note("Carregando…")
            else Block {
                list.forEachIndexed { i, a ->
                    if (i > 0) Hairline()
                    val level = vm.riskOf(a.pkg)
                    val sub = when {
                        level >= 2 -> "${severityName(level)} · toque para desligar as notificações"
                        a.pkg in overlay -> "Pode aparecer por cima de outros apps"
                        else -> "Notificações"
                    }
                    ListRow(a.label, sub, dot = if (level >= 2) severityColor(level, G) else null,
                        onClick = { Perms.openAppNotifications(ctx, a.pkg) })
                }
            }
        }
    }
}
