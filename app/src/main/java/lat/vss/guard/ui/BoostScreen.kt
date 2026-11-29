package lat.vss.guard.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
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
                    "Desligue as notificações de quem manda propaganda",
                    icon = Icons.Outlined.NotificationsOff, onClick = { open(Sub.Shield) })
            }
        }

        item {
            Spacer(Modifier.height(12.dp))
            DnsCard(vm)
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

@Composable
private fun DnsCard(vm: GuardViewModel) {
    val dns by vm.dns.collectAsState()
    val busy by vm.dnsBusy.collectAsState()
    val ctx = LocalContext.current
    // Ao voltar das configurações a tela retoma e o onResume já confere de novo.
    Block {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bloqueio de anúncios na rede", style = T.title, color = G.ink, modifier = Modifier.weight(1f))
                val d = dns
                val (label, color) = when {
                    busy && d == null -> "Verificando" to G.muted
                    d == null || !d.active -> "Desligado" to G.muted
                    d.blocking == true || (d.ours && d.blocking == null) -> "Ativo" to G.accent
                    else -> "DNS sem bloqueio" to G.warn
                }
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(6.dp))
                Text(label, style = T.small, color = color)
            }
            Spacer(Modifier.height(6.dp))
            val d = dns
            if (d != null && d.active) {
                Text(
                    when {
                        d.blocking == true -> "Funcionando: anúncios e rastreadores estão sendo barrados em todos os apps e no navegador."
                        d.blocking == null -> "DNS privado ligado. Conecte-se à internet para testar o bloqueio."
                        d.ours -> "O DNS está ligado, mas o teste não confirmou o bloqueio. Toque em Testar de novo."
                        else -> "Seu DNS privado está ligado, mas não bloqueia anúncios. Troque pelo endereço abaixo."
                    },
                    style = T.small, color = G.muted,
                )
                Spacer(Modifier.height(10.dp))
                Fact2("Servidor", d.server ?: "automático")
                Fact2("Teste com domínio de anúncio", when (d.blocking) { true -> "bloqueado"; false -> "passou"; null -> "sem internet" })
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton(if (busy) "Testando…" else "Testar de novo", { vm.checkDns() }, Modifier.weight(1f))
                    GhostButton("Configurar", { Perms.openNetwork(ctx) }, Modifier.weight(1f))
                }
                if (d.blocking == false || (!d.ours && d.blocking != true)) {
                    Spacer(Modifier.height(10.dp))
                    GhostButton("Copiar ${Optimizer.AD_BLOCK_DNS}", {
                        Perms.copy(ctx, Optimizer.AD_BLOCK_DNS)
                        Toast.makeText(ctx, "Endereço copiado", Toast.LENGTH_SHORT).show()
                    }, Modifier.fillMaxWidth())
                }
            } else {
                Text("Um DNS privado barra domínios de propaganda e rastreamento em todos os apps e no navegador, sem gastar bateria.",
                    style = T.small, color = G.muted)
                Spacer(Modifier.height(12.dp))
                Text("1. Copie o endereço: ${Optimizer.AD_BLOCK_DNS}", style = T.small, color = G.ink)
                Text("2. Abra Rede e internet > DNS privado.", style = T.small, color = G.ink)
                Text("3. Escolha \"Nome do host\", cole e salve.", style = T.small, color = G.ink)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("Copiar", {
                        Perms.copy(ctx, Optimizer.AD_BLOCK_DNS)
                        Toast.makeText(ctx, "Endereço copiado", Toast.LENGTH_SHORT).show()
                    }, Modifier.weight(1f))
                    GhostButton("Configurar", { Perms.openNetwork(ctx) }, Modifier.weight(1f))
                }
                Note("Ao voltar para o VSS Guard, conferimos sozinhos se o bloqueio ficou ativo.", Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun Fact2(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = T.small, color = G.muted, modifier = Modifier.weight(1f))
        Text(value, style = T.small, color = G.ink)
    }
}
