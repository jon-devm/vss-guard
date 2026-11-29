package lat.vss.guard.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import lat.vss.guard.Perms
import lat.vss.guard.engine.Optimizer

@Composable
fun BoostScreen(vm: GuardViewModel, modifier: Modifier, open: (Sub) -> Unit) {
    val mem by vm.mem.collectAsState()
    val battery by vm.battery.collectAsState()
    val perms by vm.perms.collectAsState()
    val boosting by vm.boosting.collectAsState()
    val boost by vm.boost.collectAsState()
    val insights by vm.insights.collectAsState()
    val scan by vm.scan.collectAsState()
    val ctx = LocalContext.current

    LaunchedEffect(perms.usage) { vm.loadInsights() }

    LazyColumn(modifier, contentPadding = ScreenPadding) {
        item {
            ScreenHeader("Otimizar", "Memória, bateria e os caminhos por onde os anúncios entram.")
            Spacer(Modifier.height(18.dp))
            Block {
                Column(Modifier.padding(18.dp)) {
                    Meter("Memória em uso", "${bytes(mem.total - mem.avail)} de ${bytes(mem.total)}", mem.usedPct)
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(if (boosting) "Liberando…" else "Liberar memória", { vm.runBoost() }, enabled = !boosting)
                    boost?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(if (it.freed > 0) "${bytes(it.freed)} liberados fechando apps parados." else "A memória já estava livre. O Android cuida bem dela sozinho.",
                            style = T.small, color = G.muted)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Block {
                ListRow("Bateria ${battery.level}%", "${if (battery.charging) "Carregando · " else ""}${battery.tempC}°C · saúde ${battery.health.lowercase()}",
                    icon = Icons.Outlined.BatteryChargingFull, onClick = { Perms.openBattery(ctx) })
            }
            if (battery.tempC >= 42f) Note("A bateria está quente. Tire da capa ou do carregador e feche jogos e câmera por alguns minutos.")
        }

        item { SectionLabel("Otimização profunda") { PremiumTag() } }
        if (!perms.usage) item {
            Block {
                ListRow("Permitir acesso de uso", "Necessário para o detector de anúncios, apps parados e caches.",
                    icon = Icons.Outlined.QueryStats, onClick = { Perms.openUsage(ctx) })
            }
            Spacer(Modifier.height(12.dp))
        }

        item {
            Block {
                Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 6.dp)) {
                    Text("Quem mostrou esse anúncio?", style = T.title, color = G.ink)
                    Spacer(Modifier.height(4.dp))
                    Text("Apps que abriram uma tela nos últimos 20 minutos, do mais recente ao mais antigo. O que você não abriu é o suspeito.",
                        style = T.small, color = G.muted)
                    Spacer(Modifier.height(12.dp))
                    GhostButton(if (insights.loading) "Atualizando…" else "Atualizar", { vm.loadInsights() })
                    Spacer(Modifier.height(6.dp))
                }
                if (perms.usage && insights.recent.isEmpty() && !insights.loading) Note("Nada nos últimos 20 minutos.", Modifier.padding(horizontal = 14.dp))
                insights.recent.take(15).forEach { e ->
                    Hairline()
                    val known = scan.apps?.firstOrNull { it.pkg == e.pkg }
                    ListRow(e.label, "${time(e.time)} · ${if (e.userApp) e.pkg else "app do sistema"}",
                        dot = known?.let { severityColor(it.level, G) },
                        onClick = { if (known != null) open(Sub.Detail(e.pkg, null)) else Perms.openAppDetails(ctx, e.pkg) })
                }
            }
        }

        item {
            Spacer(Modifier.height(12.dp))
            Block {
                ListRow("Escudo de notificações",
                    vm.blockedToday().let { if (it > 0) "${plural(it, "propaganda bloqueada", "propagandas bloqueadas")} hoje" else "Silencie apps que mandam propaganda" },
                    icon = Icons.Outlined.NotificationsOff, onClick = { open(Sub.Shield) })
            }
        }

        item {
            Spacer(Modifier.height(12.dp))
            Block {
                Column(Modifier.padding(18.dp)) {
                    Text("Bloqueio de anúncios na rede", style = T.title, color = G.ink)
                    Spacer(Modifier.height(4.dp))
                    Text("Um DNS privado barra domínios de propaganda e rastreamento em todos os apps e no navegador, sem gastar bateria.",
                        style = T.small, color = G.muted)
                    Spacer(Modifier.height(12.dp))
                    Text("1. Copie o endereço: ${Optimizer.AD_BLOCK_DNS}", style = T.small, color = G.ink)
                    Text("2. Abra Rede e internet > DNS privado.", style = T.small, color = G.ink)
                    Text("3. Escolha \"Nome do host\", cole e salve.", style = T.small, color = G.ink)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GhostButton("Copiar endereço", {
                            Perms.copy(ctx, Optimizer.AD_BLOCK_DNS)
                            Toast.makeText(ctx, "Endereço copiado", Toast.LENGTH_SHORT).show()
                        })
                        GhostButton("Abrir configurações", { Perms.openNetwork(ctx) })
                    }
                }
            }
        }

        if (insights.overlay.isNotEmpty()) item {
            SectionLabel("Podem aparecer por cima de outros apps (${insights.overlay.size})")
            Block {
                insights.overlay.forEachIndexed { i, a ->
                    if (i > 0) Hairline()
                    ListRow(a.label, "Toque para tirar a permissão se não reconhece", onClick = { Perms.openOverlay(ctx, a.pkg) })
                }
            }
            Note("É por aqui que muitos adwares mostram propaganda em tela cheia, fora do app.")
        }

        if (insights.unused.isNotEmpty()) item {
            SectionLabel("Sem uso há 30 dias (${insights.unused.size})")
            Block {
                insights.unused.take(20).forEachIndexed { i, a ->
                    if (i > 0) Hairline()
                    ListRow(a.label,
                        "${if (a.lastUsed > 0) "Último uso ${date(a.lastUsed)}" else "Não usado recentemente"}${if (a.sizeBytes > 0) " · ${bytes(a.sizeBytes)}" else ""}",
                        onClick = { Perms.uninstall(ctx, a.pkg) })
                }
            }
            Note("Apps parados ocupam espaço e alguns continuam rodando em segundo plano. Toque para desinstalar.")
        }
    }
}
