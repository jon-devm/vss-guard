package lat.vss.guard.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lat.vss.guard.Perms

@Composable
fun CleanScreen(vm: GuardViewModel, modifier: Modifier, open: (Sub) -> Unit) {
    val clean by vm.clean.collectAsState()
    val disk by vm.disk.collectAsState()
    val perms by vm.perms.collectAsState()
    val insights by vm.insights.collectAsState()
    val ctx = LocalContext.current
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    val selectedBytes = vm.selectedBytes(clean)

    LazyColumn(modifier, contentPadding = ScreenPadding) {
        item {
            ScreenHeader("Limpeza", "Libera espaço apagando o que sobra no armazenamento.")
            Spacer(Modifier.height(18.dp))
            Block { Meter("Armazenamento", "${bytes(disk.free)} livres de ${bytes(disk.total)}", disk.usedPct, Modifier.padding(18.dp)) }
        }
        if (!perms.allFiles) item {
            Spacer(Modifier.height(12.dp))
            Block {
                ListRow("Permitir acesso aos arquivos", "Sem essa permissão o Android não deixa encontrar nem apagar arquivos.",
                    icon = Icons.Outlined.FolderOpen, onClick = { Perms.openAllFiles(ctx) })
            }
        }
        item {
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip("Rápida", !clean.deep, { vm.setDeepClean(false) })
                Chip("Profunda", clean.deep, { vm.setDeepClean(true) })
                PremiumTag()
            }
            Note(if (clean.deep) "Também encontra arquivos repetidos e downloads antigos. Demora mais."
                 else "Temporários, miniaturas, restos de apps desinstalados, instaladores e pastas vazias.")
            Spacer(Modifier.height(10.dp))
        }
        item {
            when {
                clean.running -> Block {
                    Column(Modifier.padding(18.dp)) {
                        Text("Procurando arquivos", style = T.title, color = G.ink)
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = G.ink, trackColor = G.line)
                        Spacer(Modifier.height(10.dp))
                        Text(clean.progress, style = T.small, color = G.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                clean.groups == null -> PrimaryButton("Procurar arquivos", { vm.runClean() }, enabled = perms.allFiles)
                else -> Unit
            }
        }
        clean.freed?.let { freed ->
            item {
                Spacer(Modifier.height(12.dp))
                Block {
                    ListRow(if (freed > 0) "${bytes(freed)} liberados" else "Nada foi apagado", "Limpeza concluída.",
                        icon = Icons.Outlined.CheckCircle, iconTint = G.accent)
                }
            }
        }
        val groups = clean.groups
        if (groups != null && !clean.running) {
            if (groups.isEmpty()) item {
                Spacer(Modifier.height(12.dp))
                Block { ListRow("Nada para limpar", "Seu armazenamento está organizado.", icon = Icons.Outlined.CheckCircle, iconTint = G.accent) }
            } else item {
                SectionLabel("Encontrado")
                Block {
                    groups.forEachIndexed { i, g ->
                        if (i > 0) Hairline()
                        val all = g.items.all { it.path in clean.selected }
                        val some = g.items.any { it.path in clean.selected }
                        Row(
                            Modifier.fillMaxWidth().clickable { if (g.safe && g.items.size == 1) vm.toggleGroup(g) else expanded[g.id] = !(expanded[g.id] ?: false) }
                                .padding(start = 6.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(all, { vm.toggleGroup(g) }, colors = CheckboxDefaults.colors(checkedColor = G.ink, checkmarkColor = G.onInk, uncheckedColor = if (some) G.ink else G.muted))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(g.title, style = T.title, color = G.ink, modifier = Modifier.weight(1f, fill = false))
                                    if (g.deep) { Spacer(Modifier.width(8.dp)); PremiumTag() }
                                }
                                Text("${plural(g.items.size, "item", "itens")} · ${g.detail}", style = T.small, color = G.muted, maxLines = 2)
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(bytes(g.size), style = T.small, color = G.ink)
                        }
                        if (expanded[g.id] == true) {
                            g.items.take(80).forEach { item ->
                                Row(Modifier.fillMaxWidth().clickable { vm.togglePath(item.path) }.padding(start = 30.dp, end = 18.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(item.path in clean.selected, { vm.togglePath(item.path) },
                                        colors = CheckboxDefaults.colors(checkedColor = G.ink, checkmarkColor = G.onInk, uncheckedColor = G.muted))
                                    Column(Modifier.weight(1f)) {
                                        Text(item.name, style = T.small, color = G.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (item.note.isNotBlank()) Text(item.note, style = T.small, color = G.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(bytes(item.size), style = T.small, color = G.muted)
                                }
                            }
                            if (g.items.size > 80) Note("E mais ${g.items.size - 80}. Marque o grupo inteiro para incluir todos.", Modifier.padding(start = 30.dp))
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                PrimaryButton(if (clean.cleaning) "Limpando…" else if (selectedBytes > 0) "Limpar ${bytes(selectedBytes)}" else "Marque o que quer apagar",
                    { vm.cleanSelected() }, enabled = selectedBytes > 0 && !clean.cleaning)
                Spacer(Modifier.height(10.dp))
                GhostButton("Procurar de novo", { vm.runClean() }, Modifier.fillMaxWidth())
                Note("Os grupos marcados são seguros para apagar. Os outros vêm desmarcados: confira antes.")
            }
        }
        item {
            val auto by vm.autoClean.collectAsState()
            SectionLabel("Limpeza automática")
            Block {
                ListRow("Limpar toda semana", "Apaga só o que é seguro: temporários, miniaturas, restos e instaladores já usados") {
                    androidx.compose.material3.Switch(auto, { vm.setAutoClean(it) },
                        colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = G.accent, checkedThumbColor = G.surface))
                }
            }
        }
        item {
            SectionLabel("Cache dos outros apps")
            if (!perms.usage) Block {
                ListRow("Permitir acesso de uso", "Para mostrar quanto cache cada app guarda.", icon = Icons.Outlined.QueryStats, onClick = { Perms.openUsage(ctx) })
            } else {
                androidx.compose.runtime.LaunchedEffect(Unit) { if (insights.caches.isEmpty()) vm.loadInsights() }
                if (insights.caches.isEmpty()) Note(if (insights.loading) "Calculando…" else "Nenhum app com cache grande.")
                else Block {
                    insights.caches.take(10).forEachIndexed { i, a ->
                        if (i > 0) Hairline()
                        ListRow(a.label, "${bytes(a.cacheBytes)} de cache", onClick = { Perms.openAppDetails(ctx, a.pkg) })
                    }
                }
                Note("O Android não deixa um app apagar o cache de outro. Toque no app, abra Armazenamento e use Limpar cache.")
            }
        }
    }
}
