package lat.vss.guard

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import lat.vss.guard.ui.GuardRoot
import lat.vss.guard.ui.GuardTheme
import lat.vss.guard.ui.GuardViewModel
import lat.vss.guard.ui.Tab

class MainActivity : ComponentActivity() {
    private val vm: GuardViewModel by viewModels()
    private val startTab = mutableStateOf(Tab.Home)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readTab(intent)
        if (savedInstanceState == null) vm.handleIncoming(intent)
        setContent { GuardTheme { GuardRoot(vm, startTab) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readTab(intent)
        vm.handleIncoming(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    private fun readTab(i: Intent?) {
        if (i?.getStringExtra("tab") == "protect") startTab.value = Tab.Protect
    }
}
