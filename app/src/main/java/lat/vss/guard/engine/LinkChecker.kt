package lat.vss.guard.engine

import android.content.Context
import java.net.HttpURLConnection
import java.net.IDN
import java.net.URI
import java.net.URL

data class LinkReport(
    val input: String,
    val finalUrl: String,
    val host: String,
    val hops: List<String>,
    val findings: List<Finding>,
) {
    val level: Int get() = findings.maxOfOrNull { it.severity } ?: 0
}

/**
 * Verificador de links contra golpes (phishing): imitação de bancos e lojas, domínios disfarçados,
 * encurtadores (seguimos o redirecionamento para mostrar o destino real) e a base de domínios
 * maliciosos do VSS Guard.
 */
class LinkChecker(private val context: Context) {

    private val brands = mapOf(
        "nubank" to setOf("nubank.com.br", "nu.com.br"),
        "itau" to setOf("itau.com.br", "itaucard.com.br"),
        "bradesco" to setOf("bradesco.com.br", "bradescocartoes.com.br", "next.me"),
        "caixa" to setOf("caixa.gov.br"),
        "santander" to setOf("santander.com.br"),
        "bancodobrasil" to setOf("bb.com.br"),
        "mercadopago" to setOf("mercadopago.com.br", "mercadopago.com"),
        "mercadolivre" to setOf("mercadolivre.com.br", "mercadolibre.com"),
        "picpay" to setOf("picpay.com"),
        "bancointer" to setOf("bancointer.com.br", "inter.co"),
        "correios" to setOf("correios.com.br"),
        "receita" to setOf("gov.br"),
        "detran" to setOf("gov.br"),
        "serasa" to setOf("serasa.com.br"),
        "whatsapp" to setOf("whatsapp.com", "whatsapp.net", "wa.me"),
        "instagram" to setOf("instagram.com"),
        "facebook" to setOf("facebook.com", "fb.com", "fb.me"),
        "netflix" to setOf("netflix.com"),
        "shopee" to setOf("shopee.com.br"),
        "magalu" to setOf("magazineluiza.com.br", "magalu.com"),
        "americanas" to setOf("americanas.com.br"),
        "amazon" to setOf("amazon.com.br", "amazon.com"),
        "paypal" to setOf("paypal.com"),
        "google" to setOf("google.com", "google.com.br", "goo.gl", "youtube.com"),
        "apple" to setOf("apple.com", "icloud.com"),
        "gov" to setOf("gov.br"),
    )

    private val shorteners = setOf(
        "bit.ly", "tinyurl.com", "cutt.ly", "t.co", "is.gd", "rb.gy", "shorturl.at", "s.id", "ow.ly", "encurtador.com.br",
        "tiny.cc", "rebrand.ly", "bitly.com", "linktr.ee", "short.io", "abre.ai", "l1nk.dev", "v.gd", "t.ly", "x.gd",
    )

    private val riskyTlds = setOf(
        "zip", "mov", "xyz", "top", "click", "icu", "buzz", "cyou", "monster", "rest", "sbs", "cfd", "lol", "quest",
        "gq", "tk", "ml", "cf", "ga", "work", "country", "support", "live", "shop", "online", "site", "store", "fun",
    )

    private val baitWords = listOf("login", "senha", "atualiz", "regulariz", "bloque", "premio", "prêmio", "resgat", "pix",
        "token", "seguranca", "segurança", "cadastro", "desbloque", "fatura", "boleto", "taxa", "multa", "restitui")

    fun check(raw: String, followRedirects: Boolean = true): LinkReport {
        val input = extractUrl(raw)
        val hops = ArrayList<String>()
        var url = input
        if (followRedirects) {
            for (i in 0 until 6) {
                val next = runCatching { redirectOf(url) }.getOrNull() ?: break
                hops += next
                url = next
            }
        }
        val f = ArrayList<Finding>()
        val uri = runCatching { URI(url) }.getOrNull()
        val host = (uri?.host ?: url.substringAfter("://").substringBefore('/').substringBefore('?')).lowercase().trimEnd('.')
        if (host.isBlank()) return LinkReport(input, url, "", hops, listOf(Finding(1, "Não parece um link", "Cole um endereço que comece com http ou www.")))

        val db = Signatures.get(context)
        val base = registrable(host)
        // Confere o endereço e cada domínio "pai" (a.b.golpe.com → b.golpe.com → golpe.com)
        val labels = host.split('.')
        val hit = (0 until labels.size - 1).asSequence().map { labels.drop(it).joinToString(".") }.firstNotNullOfOrNull { db.domains[it] }
        hit?.let { f += Finding(3, "Site malicioso conhecido: $it", "Este domínio está na base de golpes do VSS Guard.") }

        if (url.substringAfter("://").substringBefore('/').contains('@'))
            f += Finding(3, "Endereço disfarçado com @", "Tudo antes do @ é ignorado pelo navegador. O site real é $host.")
        if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(host))
            f += Finding(2, "Endereço numérico", "Sites legítimos usam nome, não números (IP).")
        if (host.split('.').any { it.startsWith("xn--") }) {
            val shown = runCatching { IDN.toUnicode(host) }.getOrDefault(host)
            f += Finding(2, "Letras disfarçadas", "O endereço usa caracteres de outros alfabetos que parecem letras comuns: $shown")
        }

        val flat = host.replace("-", "").replace(".", "")
        for ((brand, official) in brands) {
            if (!flat.contains(brand)) continue
            if (official.any { host == it || host.endsWith(".$it") }) continue
            if (brand == "gov" && host.endsWith(".gov.br")) continue
            f += Finding(3, "Imita ${brand.replaceFirstChar { it.uppercase() }}", "O nome aparece no endereço, mas o site oficial é ${official.first()}. Este é $base.")
            break
        }
        val officialHost = brands.values.any { set -> set.any { host == it || host.endsWith(".$it") } } || host.endsWith(".gov.br")

        val tld = host.substringAfterLast('.')
        if (tld in riskyTlds && !officialHost) f += Finding(1, "Domínio .$tld", "Terminação muito usada em golpes por ser barata. Desconfie.")
        if (host.count { it == '.' } >= 4 && !officialHost) f += Finding(1, "Endereço longo demais", "Vários subdomínios costumam esconder o site real: $base.")
        if (host.count { it == '-' } >= 3) f += Finding(1, "Muitos hífens", "Comum em endereços falsos como banco-seguro-atualizacao.com.")
        if (url.startsWith("http://")) f += Finding(1, "Sem cadeado (http)", "A conexão não é protegida. Nunca digite senha aqui.")
        val inputHost = runCatching { URI(input).host?.lowercase() }.getOrNull() ?: ""
        if (host in shorteners || inputHost in shorteners || registrable(inputHost) in shorteners)
            f += Finding(1, "Link encurtado", if (hops.isNotEmpty()) "Seguimos o link: o destino real é $host." else "Encurtadores escondem o destino. Não foi possível ver o destino agora.")
        val lower = url.lowercase()
        if (!officialHost && baitWords.count { lower.contains(it) } >= 2)
            f += Finding(1, "Palavras de isca", "O endereço fala de senha, Pix, prêmio ou bloqueio. É o roteiro típico de golpe.")
        if (lower.endsWith(".apk") || lower.contains(".apk?"))
            f += Finding(2, "Baixa um app", "O link baixa um instalador .apk direto, fora da loja. Golpes bancários chegam assim.")

        return LinkReport(input, url, host, hops, f.sortedByDescending { it.severity })
    }

    private fun extractUrl(raw: String): String {
        val m = Regex("(https?://\\S+|www\\.\\S+|[a-z0-9-]+(\\.[a-z0-9-]+)+(/\\S*)?)", RegexOption.IGNORE_CASE).find(raw.trim())
        val u = (m?.value ?: raw.trim()).trimEnd('.', ',', ')', ']', '"', '\'')
        return if (u.startsWith("http://", true) || u.startsWith("https://", true)) u else "https://$u"
    }

    /** Uma etapa de redirecionamento (sem carregar a página). */
    private fun redirectOf(url: String): String? {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            requestMethod = "GET"
            connectTimeout = 6000; readTimeout = 6000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) VSSGuard")
        }
        return try {
            val code = c.responseCode
            if (code in 300..399) c.getHeaderField("Location")?.let { URL(URL(url), it).toString() } else null
        } finally { c.disconnect() }
    }

    companion object {
        private val secondLevel = setOf("com", "gov", "org", "net", "edu", "art", "blog", "app", "dev", "ind", "eco", "co")

        fun registrable(host: String): String {
            val parts = host.split('.').filter { it.isNotEmpty() }
            if (parts.size <= 2) return host
            val tld = parts.last()
            return if (tld.length == 2 && parts[parts.size - 2] in secondLevel) parts.takeLast(3).joinToString(".")
            else parts.takeLast(2).joinToString(".")
        }
    }
}
