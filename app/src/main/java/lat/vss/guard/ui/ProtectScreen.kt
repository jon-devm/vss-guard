package lat.vss.guard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.widget.Toast
import lat.vss.guard.Perms
import lat.vss.guard.engine.AppReport

@Composable
fun ProtectScreen(vm: GuardViewModel, modifier: Modifier, open: (Sub) -> Unit) {
    val scan by vm.scan.collectAsState()
    val perms by vm.perms.collectAsState()
    val sig by vm.sigVersion.collectAsState()
    val ctx = LocalContext.current
    var showLow by remember { mutableStateOf(false) }

    LazyColumn(modifier, contentPadding = ScreenPadding) {
        item {
            ScreenHeader("Proteção", "Antivírus e anti-adware para seus apps e para instaladores .apk guardados no aparelho.")
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip("Rápida", !scan.deep, { vm.setDeepScan(false) })
                Chip("Profunda", scan.deep, { vm.setDeepScan(true) })
                PremiumTag()
            }
            Note(if (scan.deep) "Além das regras da análise rápida, abre o código de cada app procurando kits de adware e compara o arquivo com a base de ameaças. Demora mais."
                 else "Confere permissões perigosas, apps escondidos, imitações de bancos e apps famosos, e a base de ameaças.")
            Spacer(Modifier.height(10.dp))
        }
        item {
            if (scan.running) {
                Block {
                    Column(Modifier.padding(18.dp)) {
                        Text(if (scan.total > 0) "Analisando ${scan.done} de ${scan.total}" else "Preparando", style = T.title, color = G.ink)
                        Spacer(Modifier.height(12.dp))
                        if (scan.total > 0) LinearProgressIndicator(
                            progress = { scan.done / scan.total.toFloat() }, modifier = Modifier.fillMaxWidth(),
                            color = G.ink, trackColor = G.line,
                        ) else LinearProgressIndicator(Modifier.fillMaxWidth(), color = G.ink, trackColor = G.line)
                        Spacer(Modifier.height(10.dp))
                        Text(scan.current, style = T.small, color = G.muted, maxLines = 1)
                    }
                }
            } else {
                PrimaryButton(if (scan.apps == null) "Analisar agora" else "Analisar de novo", { vm.runScan() })
            }
        }

        val apps = scan.apps
        if (apps != null && !scan.running) {
            val high = apps.filter { it.level == 3 }
            val mid = apps.filter { it.level == 2 }
            val low = apps.filter { it.level == 1 }
            item {
                SectionLabel("Resultado")
                Block {
                    Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        Count("Perigosos", high.size, G.danger, Modifier.weight(1f))
                        Count("Suspeitos", mid.size, G.warn, Modifier.weight(1f))
                        Count("Analisados", apps.size, G.ink, Modifier.weight(1f))
                    }
                }
                if (high.isEmpty() && mid.isEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Block { ListRow("Nenhuma ameaça encontrada", "Seus apps não mostraram comportamento perigoso.", icon = Icons.Outlined.CheckCircle, iconTint = G.accent) }
                }
            }
            if (high.isNotEmpty()) item { ReportList("Perigosos", high, open) }
            if (mid.isNotEmpty()) item { ReportList("Suspeitos", mid, open) }
            if (low.isNotEmpty()) item {
                SectionLabel("Merecem atenção (${low.size})") {
                    Text(if (showLow) "Esconder" else "Mostrar", style = T.small, color = G.ink,
                        modifier = Modifier.clickableText { showLow = !showLow }.padding(4.dp))
                }
                if (showLow) ReportBlock(low, open)
                else Note("Pontos de cuidado comuns, como app instalado fora da loja oficial. Não indicam vírus sozinhos.")
            }
        }

        if (!scan.running && (scan.apks.isNotEmpty() || !perms.allFiles)) item {
            SectionLabel("Instaladores .apk no aparelho")
            if (!perms.allFiles) Block {
                ListRow("Permitir acesso aos arquivos", "Para analisar instaladores antes de você abrir.", icon = Icons.Outlined.FolderOpen,
                    onClick = { Perms.openAllFiles(ctx) })
            } else ReportBlock(scan.apks, open)
        }

        item {
            SectionLabel("Ferramentas")
            Block {
                ListRow("Checagem do sistema", "Bloqueio de tela, depuração, atualizações, root e quem instala apps",
                    icon = Icons.Outlined.PhonelinkLock, onClick = { open(Sub.Security) })
                Hairline()
                ListRow("Verificar link", "Descubra se um link de SMS ou WhatsApp é golpe", icon = Icons.Outlined.Link, onClick = { open(Sub.Link("")) })
                Hairline()
                ListRow("Privacidade", "Quem acessa câmera, microfone, localização e SMS", icon = Icons.Outlined.PrivacyTip, onClick = { open(Sub.Privacy) })
                Hairline()
                ListRow("Apps confiáveis", "Apps que você liberou dos alertas", icon = Icons.Outlined.ThumbUp, onClick = { open(Sub.Trusted) })
            }
            Note("Dica: no gerenciador de arquivos, toque em um .apk e escolha \"Analisar com VSS Guard\" antes de instalar.")
        }
        item {
            SectionLabel("Base de ameaças")
            Block {
                ListRow(sig, "Atualiza sozinha a cada 6 horas") {
                    GhostButton("Atualizar", {
                        vm.updateSignatures { changed ->
                            Toast.makeText(ctx, if (changed) "Base atualizada" else "Você já tem a versão mais nova", Toast.LENGTH_SHORT).show()
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun Count(label: String, n: Int, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier) {
        Text("$n", style = T.metric, color = if (n > 0) color else G.ink)
        Text(label, style = T.small, color = G.muted)
    }
}

@Composable
private fun ReportList(title: String, list: List<AppReport>, open: (Sub) -> Unit) {
    SectionLabel("$title (${list.size})")
    ReportBlock(list, open)
}

@Composable
fun ReportBlock(list: List<AppReport>, open: (Sub) -> Unit) {
    Block {
        list.forEachIndexed { i, r ->
            if (i > 0) Hairline()
            ListRow(
                r.label,
                r.findings.firstOrNull()?.title ?: (if (r.apkPath != null) "Instalador sem problemas" else "Sem problemas"),
                dot = severityColor(r.level, G),
                onClick = { open(Sub.Detail(r.pkg, r.apkPath)) },
            )
        }
    }
}
