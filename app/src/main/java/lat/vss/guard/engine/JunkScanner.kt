package lat.vss.guard.engine

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

data class JunkItem(val path: String, val name: String, val size: Long, val note: String = "")

data class JunkGroup(
    val id: String,
    val title: String,
    val detail: String,
    val items: List<JunkItem>,
    /** Seguro apagar sem olhar: vem marcado. Os outros o usuário escolhe arquivo por arquivo. */
    val safe: Boolean,
    val deep: Boolean = false,
) {
    val size: Long get() = items.sumOf { it.size }
}

class JunkScanner(private val context: Context) {
    private val pm = context.packageManager
    private val root = Environment.getExternalStorageDirectory()

    private val installed: Set<String> by lazy {
        @Suppress("DEPRECATION")
        pm.getInstalledApplications(0).map { it.packageName }.toSet()
    }

    fun scan(deep: Boolean, onProgress: (String) -> Unit): List<JunkGroup> {
        val temp = ArrayList<JunkItem>()
        val thumbs = ArrayList<JunkItem>()
        val trash = ArrayList<JunkItem>()
        val apkOld = ArrayList<JunkItem>()
        val apkOther = ArrayList<JunkItem>()
        val large = ArrayList<JunkItem>()
        val oldDownloads = ArrayList<JunkItem>()
        val empty = ArrayList<JunkItem>()
        val all = ArrayList<File>()

        val now = System.currentTimeMillis()
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
        var count = 0

        /** Retorna true se a pasta ficou sem nenhum arquivo dentro. */
        fun walk(dir: File, depth: Int): Boolean {
            if (depth > 14 || count > 250_000) return false
            val list = dir.listFiles() ?: return false
            var hasFile = false
            for (f in list) {
                if (f.isDirectory) {
                    if (depth == 1 && dir.name == "Android" && (f.name == "data" || f.name == "obb")) { hasFile = true; continue }
                    if (f.name == ".thumbnails") {
                        val sz = dirSize(f)
                        if (sz > 0) thumbs += JunkItem(f.path, relative(f), sz, "Miniaturas de fotos; o sistema cria de novo")
                        hasFile = true
                        continue
                    }
                    if (count % 400 == 0) onProgress(relative(f))
                    val isEmpty = walk(f, depth + 1)
                    if (isEmpty && depth >= 1) empty += JunkItem(f.path, relative(f), 0, "Pasta vazia") else hasFile = true
                } else {
                    count++
                    hasFile = true
                    val name = f.name
                    val lower = name.lowercase()
                    val size = f.length()
                    when {
                        name.startsWith(".trashed-") -> trash += JunkItem(f.path, relative(f), size, "Já está na lixeira da galeria")
                        lower.endsWith(".tmp") || lower.endsWith(".temp") || lower.endsWith(".log") ||
                            name.startsWith("~$") || lower.endsWith(".part") || lower.endsWith(".crdownload") ->
                            temp += JunkItem(f.path, relative(f), size, "Arquivo temporário")
                        lower.endsWith(".apk") -> {
                            val p = apkPackage(f)
                            if (p != null && isInstalledSameOrNewer(p.first, p.second)) apkOld += JunkItem(f.path, relative(f), size, "Já instalado")
                            else apkOther += JunkItem(f.path, relative(f), size, "Instalador")
                        }
                    }
                    if (size >= 100L * 1024 * 1024) large += JunkItem(f.path, relative(f), size, "Arquivo grande")
                    if (deep) {
                        if (f.path.startsWith(downloads) && now - f.lastModified() > 90L * 86_400_000L)
                            oldDownloads += JunkItem(f.path, relative(f), size, "Baixado há mais de 90 dias")
                        if (size >= 1024 * 1024) all += f
                    }
                }
            }
            return !hasFile
        }
        walk(root, 0)

        // Restos de apps desinstalados (pastas com nome de pacote que não está mais instalado)
        onProgress("Procurando restos de apps desinstalados")
        val residual = ArrayList<JunkItem>()
        val pkgName = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+){2,}$")
        listOf(File(root, "Android/media"), root).forEach { base ->
            base.listFiles()?.forEach { d ->
                if (d.isDirectory && pkgName.matches(d.name) && d.name !in installed) {
                    val sz = dirSize(d)
                    residual += JunkItem(d.path, relative(d), sz, "De um app que não está mais instalado")
                }
            }
        }

        val groups = ArrayList<JunkGroup>()
        groups += JunkGroup("cache", "Cache do VSS Guard", "Arquivos temporários deste app.", ownCache(), safe = true)
        groups += JunkGroup("temp", "Arquivos temporários", "Downloads incompletos, registros (.log) e temporários.", temp, safe = true)
        groups += JunkGroup("thumbs", "Miniaturas", "Prévias de fotos e vídeos. A galeria cria de novo quando precisar.", thumbs, safe = true)
        groups += JunkGroup("residual", "Restos de apps desinstalados", "Pastas deixadas por apps que você já removeu.", residual, safe = true)
        groups += JunkGroup("apk_old", "Instaladores já usados", "Arquivos .apk de apps que já estão instalados.", apkOld, safe = true)
        groups += JunkGroup("empty", "Pastas vazias", "Pastas sem nenhum arquivo.", empty.take(2000), safe = true)
        groups += JunkGroup("trash", "Lixeira da galeria", "Fotos e vídeos que você já mandou para a lixeira.", trash, safe = false)
        groups += JunkGroup("apk", "Outros instaladores (.apk)", "Confira antes: pode ser um app que você ainda quer instalar.", apkOther, safe = false)
        groups += JunkGroup("large", "Arquivos grandes", "Acima de 100 MB. Escolha o que não precisa mais.", large.sortedByDescending { it.size }, safe = false)
        if (deep) {
            onProgress("Comparando arquivos repetidos")
            groups += JunkGroup("dups", "Arquivos repetidos", "Cópias idênticas. Mantemos uma de cada; as outras vêm listadas aqui.", duplicates(all), safe = false, deep = true)
            groups += JunkGroup("old_dl", "Downloads antigos", "Na pasta Download há mais de 90 dias.", oldDownloads.sortedByDescending { it.size }, safe = false, deep = true)
        }
        return groups.filter { it.items.isNotEmpty() }
    }

    fun delete(paths: Collection<String>): Long {
        var freed = 0L
        for (p in paths) {
            val f = File(p)
            if (!f.exists()) continue
            if (p.startsWith(context.cacheDir.path) || p == context.cacheDir.path) {
                val sz = dirSize(f); f.listFiles()?.forEach { it.deleteRecursively() }; freed += sz; continue
            }
            val sz = if (f.isDirectory) dirSize(f) else f.length()
            val ok = if (f.isDirectory) f.deleteRecursively() else f.delete()
            if (ok) freed += sz
        }
        return freed
    }

    private fun ownCache(): List<JunkItem> = buildList {
        listOfNotNull(context.cacheDir, context.externalCacheDir).forEach { d ->
            val sz = dirSize(d)
            if (sz > 0) add(JunkItem(d.path, "Cache interno", sz))
        }
    }

    private fun duplicates(files: List<File>): List<JunkItem> {
        val bySize = files.take(8000).groupBy { it.length() }.filter { it.value.size > 1 }
        val out = ArrayList<JunkItem>()
        for ((_, same) in bySize) {
            val byHead = same.groupBy { runCatching { hash(it, 64 * 1024) }.getOrDefault(it.path) }.filter { it.value.size > 1 }
            for ((_, h) in byHead) {
                val byFull = h.groupBy { runCatching { hash(it, Long.MAX_VALUE) }.getOrDefault(it.path) }.filter { it.value.size > 1 }
                for ((_, copies) in byFull) {
                    // Mantém o mais antigo (normalmente o original) e lista as cópias.
                    val keep = copies.minByOrNull { it.lastModified() }!!
                    copies.filter { it != keep }.forEach { out += JunkItem(it.path, relative(it), it.length(), "Cópia de ${keep.name}") }
                }
            }
        }
        return out.sortedByDescending { it.size }
    }

    private fun hash(f: File, limit: Long): String {
        val md = MessageDigest.getInstance("SHA-1")
        FileInputStream(f).use { s ->
            val b = ByteArray(1 shl 16)
            var left = limit
            while (left > 0) {
                val n = s.read(b, 0, minOf(b.size.toLong(), left).toInt())
                if (n <= 0) break
                md.update(b, 0, n); left -= n
            }
        }
        return AppScanner.hex(md.digest())
    }

    @Suppress("DEPRECATION")
    private fun apkPackage(f: File): Pair<String, Long>? = runCatching {
        val pi = pm.getPackageArchiveInfo(f.path, 0) ?: return null
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
        pi.packageName to code
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun isInstalledSameOrNewer(pkg: String, code: Long): Boolean = runCatching {
        val pi = pm.getPackageInfo(pkg, 0)
        val have = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
        have >= code
    }.getOrElse { e -> if (e is PackageManager.NameNotFoundException) false else false }

    private fun relative(f: File): String = f.path.removePrefix(root.path).trimStart('/').ifEmpty { f.name }

    companion object {
        fun dirSize(f: File): Long {
            if (!f.exists()) return 0
            if (f.isFile) return f.length()
            var total = 0L
            f.walkTopDown().maxDepth(20).forEach { if (it.isFile) total += it.length() }
            return total
        }
    }
}
