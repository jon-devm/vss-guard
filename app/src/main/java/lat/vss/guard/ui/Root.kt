package lat.vss.guard.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Início", Icons.Outlined.Home),
    Protect("Proteção", Icons.Outlined.Shield),
    Clean("Limpeza", Icons.Outlined.CleaningServices),
    Boost("Otimizar", Icons.Outlined.Speed),
}

sealed interface Sub {
    data class Detail(val pkg: String, val apkPath: String?) : Sub
    data object Shield : Sub
    data object Permissions : Sub
    data object Security : Sub
    data object Privacy : Sub
    data object Trusted : Sub
    data class Link(val text: String) : Sub
}

@Composable
fun GuardRoot(vm: GuardViewModel, tabState: MutableState<Tab>) {
    var tab by tabState
    var sub by remember { mutableStateOf<Sub?>(null) }
    val request by vm.openRequest.collectAsState()
    LaunchedEffect(request) { request?.let { sub = it; vm.consumeOpen() } }
    // Primeira vez: mostra as permissões antes de tudo, para a análise já sair completa.
    LaunchedEffect(Unit) {
        if (!lat.vss.guard.engine.Prefs.onboarded) {
            lat.vss.guard.engine.Prefs.onboarded = true
            if (sub == null) sub = Sub.Permissions
        }
    }
    BackHandler(enabled = sub != null) { sub = null }
    BackHandler(enabled = sub == null && tab != Tab.Home) { tab = Tab.Home }

    Scaffold(
        containerColor = G.bg,
        bottomBar = {
            if (sub == null) NavigationBar(containerColor = G.surface, tonalElevation = 0.dp) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label, style = T.small) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = G.ink, selectedTextColor = G.ink, indicatorColor = G.accentSoft,
                            unselectedIconColor = G.muted, unselectedTextColor = G.muted,
                        ),
                    )
                }
            }
        },
    ) { pad ->
        val m = Modifier.padding(pad)
        when (val s = sub) {
            is Sub.Detail -> DetailScreen(vm, s.pkg, s.apkPath, m) { sub = null }
            Sub.Shield -> ShieldScreen(vm, m) { sub = null }
            Sub.Permissions -> PermissionsScreen(vm, m) { sub = null }
            Sub.Security -> SecurityScreen(vm, m) { sub = null }
            Sub.Privacy -> PrivacyScreen(vm, m) { sub = null }
            Sub.Trusted -> TrustedScreen(vm, m, back = { sub = null }) { sub = it }
            is Sub.Link -> LinkScreen(vm, s.text, m) { sub = null }
            null -> when (tab) {
                Tab.Home -> HomeScreen(vm, m,
                    goScan = { tab = Tab.Protect; vm.runScan() },
                    goTab = { tab = it },
                    open = { sub = it })
                Tab.Protect -> ProtectScreen(vm, m) { sub = it }
                Tab.Clean -> CleanScreen(vm, m) { sub = it }
                Tab.Boost -> BoostScreen(vm, m) { sub = it }
            }
        }
    }
}
