package lat.vss.guard.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import lat.vss.guard.Perms
import lat.vss.guard.engine.Prefs

@Composable
fun DetailScreen(vm: GuardViewModel, pkg: String, apkPath: String?, modifier: Modifier, back: () -> Unit) {
    val scan by vm.scan.collectAsState()
    val ctx = LocalContext.current
    val r = if (apkPath != null) scan.apks.firstOrNull { it.apkPath == apkPath } else scan.apps?.firstOrNull { it.pkg == pkg }
    if (r == null) {
        LazyColumn(modifier, contentPadding = ScreenPadding) {
            item { ScreenHeader("Removido", "Este item não está mais no aparelho.", back) }
        }
        return
    }
    val ignored = pkg in Prefs.ignored
    LazyColumn(modifier, contentPadding = ScreenPadding) {
        item {
            ScreenHeader(r.label, r.apkPath ?: r.pkg, back)
            Spacer(Modifier.height(14.dp))
            Block {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(severityColor(r.level, G)))
                    Spacer(Modifier.width(10.dp))
                    Text(if (ignored) "Marcado como confiável" else severityName(r.level), style = T.title, color = severityColor(if (ignored) 0 else r.level, G))
                }
                Hairline()
                Fact("Versão", r.version.ifBlank { "—" })
                Fact("Origem", when {
                    r.apkPath != null -> "Arquivo no armazenamento"
                    r.fromStore -> "Loja oficial (${r.installer})"
                    r.installer != null -> r.installer
                    else -> "Desconhecida (instalado por arquivo)"
                })
                Fact("Tamanho", bytes(r.sizeBytes))
                Fact(if (r.apkPath != null) "Modificado em" else "Instalado em", date(r.installedAt))
            }
        }
        item {
            SectionLabel("O que encontramos")
            Block {
                if (r.findings.isEmpty()) ListRow(if (ignored) "Você marcou este app como confiável" else "Nada suspeito", null)
                r.findings.forEachIndexed { i, f ->
                    if (i > 0) Hairline()
                    Row(Modifier.padding(18.dp)) {
                        Box(Modifier.padding(top = 7.dp).size(8.dp).clip(CircleShape).background(severityColor(f.severity, G)))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(f.title, style = T.title, color = G.ink)
                            Spacer(Modifier.height(3.dp))
                            Text(f.detail, style = T.small, color = G.muted)
                        }
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(22.dp))
            if (r.apkPath != null && vm.isIncoming(r.apkPath)) {
                Block {
                    ListRow(
                        if (r.level >= 2) "Não instale este app" else if (r.level == 1) "Instale só se confiar na origem" else "Nenhum sinal de ameaça",
                        "Analisamos o instalador antes da instalação. Volte e instale pelo gerenciador de arquivos se decidir seguir.",
                        dot = severityColor(r.level, G),
                    )
                }
            } else if (r.apkPath != null) {
                PrimaryButton("Apagar instalador", {
                    val ok = vm.deleteApk(r.apkPath)
                    Toast.makeText(ctx, if (ok) "Instalador apagado" else "Não foi possível apagar", Toast.LENGTH_SHORT).show()
                    if (ok) back()
                }, danger = r.level >= 2)
            } else {
                PrimaryButton("Desinstalar", { Perms.uninstall(ctx, r.pkg) }, danger = r.level >= 2)
                Spacer(Modifier.height(10.dp))
                val titles = r.findings.map { it.title }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("Configurações do app", { Perms.openAppDetails(ctx, r.pkg) }, Modifier.fillMaxWidth())
                    if (titles.any { it.contains("administrador", true) })
                        GhostButton("Desativar administrador", { Perms.openSecurity(ctx) }, Modifier.fillMaxWidth())
                    if (titles.any { it.contains("Acessibilidade", true) })
                        GhostButton("Desligar acessibilidade", { Perms.openAccessibility(ctx) }, Modifier.fillMaxWidth())
                    if (titles.any { it.contains("por cima", true) })
                        GhostButton("Tirar permissão de aparecer por cima", { Perms.openOverlay(ctx, r.pkg) }, Modifier.fillMaxWidth())
                    GhostButton(if (ignored) "Voltar a analisar este app" else "Confio neste app", { vm.ignore(r.pkg, !ignored) }, Modifier.fillMaxWidth(), color = G.muted)
                }
                if (titles.any { it.contains("administrador", true) })
                    Note("Se o Android não deixar desinstalar, desative primeiro o administrador do aparelho e tente de novo.")
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 11.dp)) {
        Text(label, style = T.small, color = G.muted, modifier = Modifier.weight(0.4f))
        Text(value, style = T.small, color = G.ink, modifier = Modifier.weight(0.6f))
    }
}
