package lat.vss.guard.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lat.vss.guard.engine.Optimizer
import lat.vss.guard.ui.bytes

/** Botão nas Configurações Rápidas: libera memória sem abrir o app. */
class BoostTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartListening() {
        super.onStartListening()
        show(Tile.STATE_INACTIVE, "Liberar memória")
    }

    override fun onClick() {
        super.onClick()
        show(Tile.STATE_ACTIVE, "Liberando…")
        scope.launch {
            val r = withContext(Dispatchers.IO) { Optimizer(applicationContext).boost() }
            show(Tile.STATE_INACTIVE, if (r.freed > 0) "${bytes(r.freed)} livres" else "Memória livre")
        }
    }

    private fun show(state: Int, sub: String) {
        val t = qsTile ?: return
        t.state = state
        t.label = "VSS Boost"
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = sub
        t.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
