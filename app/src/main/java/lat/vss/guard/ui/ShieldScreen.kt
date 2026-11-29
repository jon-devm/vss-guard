package lat.vss.guard.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import lat.vss.guard.Perms

@Composable
fun ShieldScreen(vm: GuardViewModel, modifier: Modifier, back: () -> Unit) {
    val perms by vm.perms.collectAsState()
    val counts by vm.notif.collectAsState()
    val muted by vm.muted.collectAsState()
    val ctx = LocalContext.current
    val rows = (counts.keys + muted).distinct().sortedByDescending { counts[it] ?: 0 }

    LazyColumn(modifier, contentPadding = ScreenPadding) {
        item {
            ScreenHeader("Escudo de notificações", "Silencie apps que enchem a barra de propaganda. As notificações deles somem assim que chegam.", back)
            Spacer(Modifier.height(18.dp))
        }
        if (!perms.listener) item {
            Block {
                Column(Modifier.padding(18.dp)) {
                    Text("Ative o escudo", style = T.title, color = G.ink)
                    Spacer(Modifier.height(4.dp))
                    Text("O Android pede que você libere o acesso às notificações para o VSS Guard. Nada é enviado para fora do aparelho: só contamos e removemos as dos apps que você escolher.",
                        style = T.small, color = G.muted)
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton("Ativar o escudo", { Perms.openListener(ctx) })
                }
            }
        } else {
            item {
                Block {
                    Column(Modifier.padding(18.dp)) {
                        Text("${vm.blockedToday()}", style = T.metric, color = G.ink)
                        Text("notificações bloqueadas hoje", style = T.small, color = G.muted)
                    }
                }
            }
            item {
                SectionLabel("Apps que mandaram notificação hoje")
                if (rows.isEmpty()) Note("As notificações de hoje vão aparecer aqui.")
                else Block {
                    rows.forEachIndexed { i, pkg ->
                        if (i > 0) Hairline()
                        val n = counts[pkg] ?: 0
                        ListRow(vm.label(pkg), if (pkg in muted) "Silenciado · $n hoje" else plural(n, "notificação hoje", "notificações hoje")) {
                            Switch(pkg in muted, { vm.mute(pkg, it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = G.danger, checkedThumbColor = G.surface))
                        }
                    }
                }
                Note("Ligue a chave para silenciar. Mensagens e chamadas de apps silenciados também somem, então use só em quem manda propaganda.")
            }
        }
    }
}
