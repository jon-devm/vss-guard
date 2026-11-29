package lat.vss.guard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lat.vss.guard.engine.Prefs

/** Indicador de carregamento para a direita de uma linha (ou nada). */
fun spinner(on: Boolean): (@Composable RowScope.() -> Unit)? =
    if (on) { { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = G.ink) } } else null

@Composable
fun HomeScreen(vm: GuardViewModel, modifier: Modifier, goScan: () -> Unit, goTab: (Tab) -> Unit, open: (Sub) -> Unit) {
    val mem by vm.mem.collectAsState()
    val disk by vm.disk.collectAsState()
    val battery by vm.battery.collectAsState()
    val perms by vm.perms.collectAsState()
    val scan by vm.scan.collectAsState()
    val auto by vm.auto.collectAsState()
    val boosting by vm.boosting.collectAsState()
    val boost by vm.boost.collectAsState()
    val security by vm.security.collectAsState()
    val score = vm.score()

    val threats = scan.apps?.count { it.level >= 2 } ?: Prefs.lastThreats
    val (headline, sub) = when {
        scan.running -> "Analisando…" to "Isso leva alguns segundos."
        threats > 0 -> "${plural(threats, "app precisa", "apps precisam")} de atenção" to "Toque em Analisar para ver o que encontramos."
        Prefs.lastScanAt == 0L -> "Faça a primeira análise" to "Vamos conferir os apps e o armazenamento."
        else -> "Tudo protegido" to "Última análise ${ago(Prefs.lastScanAt)}."
    }

    LazyColumn(modifier, contentPadding = ScreenPadding) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("VSS Guard", style = T.title, color = G.ink)
                Text("  & Optimizer", style = T.title, color = G.muted, modifier = Modifier.weight(1f))
                if (perms.missing > 0) GhostButton("Permissões", { open(Sub.Permissions) }, color = G.warn)
            }
        }
        item {
            Box(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
                ScoreRing(score, "de 100")
            }
        }
        item {
            Text(headline, style = T.headline, color = G.ink, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Text(sub, style = T.body, color = G.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
            PrimaryButton(if (scan.running) "Analisando…" else "Analisar agora", goScan, enabled = !scan.running)
            Spacer(Modifier.height(16.dp))
        }
        item {
            Block {
                Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Meter("Memória", pct(mem.usedPct), mem.usedPct, Modifier.weight(1f))
                    Meter("Armazenamento", pct(disk.usedPct), disk.usedPct, Modifier.weight(1f))
                    Meter("Bateria", "${battery.level}%", battery.level / 100f, Modifier.weight(1f))
                }
            }
        }
        item {
            SectionLabel("Ações rápidas")
            Block {
                ListRow("Limpar arquivos",
                    if (Prefs.totalCleanBytes > 0) "${bytes(Prefs.totalCleanBytes)} liberados até agora" else "Temporários, restos de apps e instaladores",
                    icon = Icons.Outlined.CleaningServices, onClick = { goTab(Tab.Clean) })
                Hairline()
                ListRow("Liberar memória",
                    when {
                        boosting -> "Fechando apps parados…"
                        boost != null && boost!!.freed > 0 -> "${bytes(boost!!.freed)} liberados agora"
                        boost != null -> "A memória já estava livre"
                        else -> "${bytes(mem.avail)} livres de ${bytes(mem.total)}"
                    },
                    icon = Icons.Outlined.Memory, onClick = { vm.runBoost() },
                    trailing = spinner(boosting))
                Hairline()
                ListRow("Verificar link", "Recebeu um link estranho? Descubra se é golpe",
                    icon = Icons.Outlined.Link, onClick = { open(Sub.Link("")) })
                Hairline()
                ListRow("Checagem do sistema",
                    security?.count { !it.ok }?.let { if (it > 0) "${plural(it, "ponto precisa", "pontos precisam")} de ajuste" else "Tudo certo nas configurações" } ?: "Bloqueio, atualizações e instaladores",
                    icon = Icons.Outlined.PhonelinkLock, onClick = { open(Sub.Security) })
                Hairline()
                ListRow("Quem mostrou esse anúncio?", "Descubra qual app abriu aquela propaganda",
                    icon = Icons.Outlined.Campaign, onClick = { goTab(Tab.Boost) })
                Hairline()
                ListRow("Escudo de notificações",
                    "Desligue as notificações de quem manda propaganda",
                    icon = Icons.Outlined.NotificationsOff, onClick = { open(Sub.Shield) })
            }
        }
        item {
            SectionLabel("Proteção automática")
            Block {
                ListRow("Vigiar apps novos", "Analisa cada app instalado ou atualizado e avisa se for perigoso",
                    icon = Icons.Outlined.VerifiedUser) {
                    Switch(auto, { vm.setAuto(it) }, colors = SwitchDefaults.colors(checkedTrackColor = G.accent, checkedThumbColor = G.surface))
                }
            }
            if (auto && !perms.notifications) Note("Permita as notificações para receber os avisos.")
        }
    }
}
