package lat.vss.guard.engine

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Base de ameaças conhecidas. Vem uma cópia dentro do app (assets/signatures.json) e o app
 * baixa a versão mais nova do repositório no GitHub. Quanto maior a base, mais ameaças por nome
 * o app reconhece; as heurísticas funcionam mesmo sem ela.
 */
data class Marker(val pattern: String, val name: String, val severity: Int)

data class SigDb(
    val version: Int,
    val updated: String,
    val packages: Map<String, String>,
    val sha256: Map<String, String>,
    val certs: Map<String, String>,
    val markers: List<Marker>,
    val domains: Map<String, String> = emptyMap(),
) {
    val size: Int get() = packages.size + sha256.size + certs.size + markers.size + domains.size

    companion object {
        fun parse(text: String): SigDb {
            val o = JSONObject(text)
            fun map(key: String): Map<String, String> {
                val m = o.optJSONObject(key) ?: return emptyMap()
                return m.keys().asSequence().associate { it.lowercase() to m.optString(it) }
            }
            val arr = o.optJSONArray("markers")
            val markers = buildList {
                if (arr != null) for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    add(Marker(m.getString("pattern"), m.getString("name"), m.optInt("severity", 2)))
                }
            }
            return SigDb(o.optInt("version"), o.optString("updated"), map("packages"), map("sha256"), map("certs"), markers, map("domains"))
        }
    }
}

object Signatures {
    private const val REMOTE = "https://raw.githubusercontent.com/jon-devm/vss-guard/main/signatures/db.json"
    @Volatile private var cached: SigDb? = null

    fun get(context: Context): SigDb {
        cached?.let { return it }
        val bundled = SigDb.parse(context.assets.open("signatures.json").bufferedReader().use { it.readText() })
        val saved = Prefs.signatureJson?.let { runCatching { SigDb.parse(it) }.getOrNull() }
        val db = if (saved != null && saved.version > bundled.version) saved else bundled
        cached = db
        return db
    }

    /** Baixa a base nova (no máximo a cada 6 h). Sem internet, segue com a que tem. */
    fun refresh(context: Context, force: Boolean = false): Boolean {
        if (!force && System.currentTimeMillis() - Prefs.signatureCheckedAt < 6 * 3_600_000L) return false
        return runCatching {
            val c = (URL(REMOTE).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000; readTimeout = 8000
                setRequestProperty("Cache-Control", "no-cache")
            }
            val text = c.inputStream.bufferedReader().use { it.readText() }
            c.disconnect()
            val fresh = SigDb.parse(text)
            Prefs.signatureCheckedAt = System.currentTimeMillis()
            if (fresh.version > get(context).version) {
                Prefs.signatureJson = text
                cached = fresh
                true
            } else false
        }.getOrDefault(false)
    }
}
