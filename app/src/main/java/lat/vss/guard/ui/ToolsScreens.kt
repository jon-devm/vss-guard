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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import lat.vss.guard.Perms

// ---------------- Checagem de segurança do sistema ----------------

@Composable
fun SecurityScreen(vm: GuardViewModel, modifier: Modifier, back: () -> Unit) {
    val checks by vm.security.collectAsState()
    val installers by vm.installers.collectAsState()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { vm.loadSecurity() }

    LazyColumn(modifier, contentPadding = ScreenPadding) {
        item {
            ScreenHeader("Checagem do sistema", "Configurações do aparelho que abrem a porta para golpes e invasões.", back)
            Spacer(Modifier.height(18.dp))
        }
        item {
            val list = checks
            if (list == null) Note("Verificando…")
            else Block {
                list.forEachIndexed { i, c ->
                    if (i > 0) Hairline()
                    Row(Modifier.padding(18.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(c.title, style = T.title, color = if (c.ok) G.ink else severityColor(c.severity, G))
                            Spacer(Modifier.height(3.dp))
                            Text(c.detail, style = T.small, color = G.muted)
                            val action: (() -> Unit)? = when (c.action) {
                                "lock" -> { { Perms.openLock(ctx) } }
                                "dev" -> { { Perms.openDevOptions(ctx) } }
                                "update" -> { { Perms.openUpdate(ctx) } }
                                "security" -> { { Perms.openSecurity(ctx) } }
                                else -> null
                            }
                            if (!c.ok && action != null) {
                                Spacer(Modifier.height(10.dp))
                                GhostButton("Corrigir", action)
                            }
                        }
                        if (c.ok) {
                            Spacer(Modifier.width(10.dp))
                            androidx.compose.material3.Icon(Icons.Outlined.CheckCircle, null, tint = G.accent)
                        }
                    }
                }
            }
        }
        if (installers.isNotEmpty()) item {
            SectionLabel("Podem instalar apps (${installers.size})")
            Block {
                installers.forEachIndexed { i, a ->
                    if (i > 0) Hairline()
                    ListRow(a.label, "Toque para tirar a permissão", onClick = { Perms.openUnknownSources(ctx, a.pkg) })
                }
            }
            Note("Navegador, WhatsApp e gerenciadores de arquivos com essa permissão são o caminho mais comum dos apps falsos. Libere só quando for instalar algo e tire depois.")
        }
    }
}

// ---------------- Privacidade ----------------

@Composable
fun PrivacyScreen(vm: GuardViewModel, modifier: Modifier, back: () -> Unit) {
    val groups by vm.privacy.collectAsState()
    val ctx = LocalContext.current
    val open = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(Unit) { vm.loadPrivacy() }

    LazyColumn(modifier, contentPadding = ScreenPadding) {
        item {
            ScreenHeader("Privacidade", "Quais apps têm acesso liberado a cada parte da sua vida digital.", back)
            Spacer(Modifier.height(18.dp))
        }
        item {
            val list = groups
            if (list == null) Note("Verificando…")
            else if (list.isEmpty()) Block { ListRow("Nenhum acesso sensível liberado", null, icon = Icons.Outlined.CheckCircle, iconTint = G.accent) }
            else Block {
                list.forEachIndexed { i, g ->
                    if (i > 0) Hairline()
                    ListRow(g.title, "${plural(g.apps.size, "app", "apps")} · ${g.detail}",
                        onClick = { open[g.id] = !(open[g.id] ?: false) }) {
                        Text(if (open[g.id] == true) "Fechar" else "Ver", style = T.small, color = G.muted)
                    }
                    if (open[g.id] == true) g.apps.forEach { a ->
                        Row(Modifier.fillMaxWidth().clickable { Perms.openAppDetails(ctx, a.pkg) }.padding(start = 34.dp, end = 18.dp, top = 10.dp, bottom = 10.dp)) {
                            Text(a.label, style = T.body, color = G.ink, modifier = Modifier.weight(1f))
                            Text("Ajustar", style = T.small, color = G.muted)
                        }
                    }
                }
            }
            Note("Toque em um app e abra Permissões para tirar o acesso. Localização em segundo plano, microfone e SMS são os mais sensíveis.")
        }
    }
}

// ---------------- Verificador de links ----------------

@Composable
fun LinkScreen(vm: GuardViewModel, initial: String, modifier: Modifier, back: () -> Unit) {
    val report by vm.link.collectAsState()
    val busy by vm.linkBusy.collectAsState()
    val ctx = LocalContext.current
    var text by rememberSaveable { mutableStateOf(initial) }

    LazyColumn(modifier, contentPadding = ScreenPadding) {
        item {
            ScreenHeader("Verificar link", "Cole um link recebido por SMS, WhatsApp ou e-mail antes de abrir. Também dá para compartilhar o link direto para o VSS Guard.", back)
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("https://…", style = T.body) },
                textStyle = T.body,
                singleLine = false, maxLines = 4,
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { vm.checkLink(text) }),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = G.ink, unfocusedBorderColor = G.line, cursorColor = G.ink,
                    focusedContainerColor = G.surface, unfocusedContainerColor = G.surface),
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton("Colar", { text = Perms.paste(ctx) })
                if (text.isNotEmpty()) GhostButton("Limpar", { text = ""; vm.clearLink() })
            }
            Spacer(Modifier.height(12.dp))
            PrimaryButton(if (busy) "Verificando…" else "Verificar", { vm.checkLink(text) }, enabled = !busy && text.isNotBlank())
            if (busy) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = G.ink, trackColor = G.line)
            }
        }
        report?.let { r ->
            item {
                SectionLabel("Resultado")
                Block {
                    val (title, color) = when (r.level) {
                        3 -> "Golpe provável. Não abra." to G.danger
                        2 -> "Suspeito. Evite abrir." to G.warn
                        1 -> "Atenção" to G.warn
                        else -> "Nenhum sinal de golpe" to G.accent
                    }
                    Column(Modifier.padding(18.dp)) {
                        Text(title, style = T.title, color = color)
                        Spacer(Modifier.height(4.dp))
                        Text("Site: ${r.host}", style = T.small, color = G.ink)
                        if (r.hops.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("Passa por ${plural(r.hops.size, "redirecionamento", "redirecionamentos")} até: ${r.finalUrl}", style = T.small, color = G.muted, maxLines = 3)
                        }
                    }
                    r.findings.forEach { f ->
                        Hairline()
                        ListRow(f.title, f.detail, dot = severityColor(f.severity, G))
                    }
                }
                Note("Nenhum verificador pega todos os golpes. Na dúvida, entre pelo app oficial do banco ou da loja, nunca pelo link.")
            }
        }
    }
}

// ---------------- Apps confiáveis ----------------

@Composable
fun TrustedScreen(vm: GuardViewModel, modifier: Modifier, back: () -> Unit, open: (Sub) -> Unit) {
    val ignored by vm.ignored.collectAsState()
    LazyColumn(modifier, contentPadding = ScreenPadding) {
        item {
            ScreenHeader("Apps confiáveis", "Apps que você marcou como confiáveis não aparecem nos alertas.", back)
            Spacer(Modifier.height(18.dp))
            if (ignored.isEmpty()) Note("Nenhum app marcado. Na tela de um app, toque em \"Confio neste app\".")
            else Block {
                ignored.sorted().forEachIndexed { i, pkg ->
                    if (i > 0) Hairline()
                    ListRow(vm.label(pkg), pkg) { GhostButton("Remover", { vm.ignore(pkg, false) }) }
                }
            }
        }
    }
}
