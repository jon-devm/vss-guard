package lat.vss.guard.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BR = Locale("pt", "BR")

fun bytes(b: Long): String {
    if (b < 1024) return "$b B"
    val units = listOf("KB", "MB", "GB", "TB")
    var v = b / 1024.0
    var i = 0
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    return if (v >= 100 || i == 0) "${v.toInt()} ${units[i]}" else String.format(BR, "%.1f %s", v, units[i])
}

fun pct(f: Float): String = "${(f * 100).toInt()}%"

fun date(ms: Long): String = if (ms <= 0) "—" else SimpleDateFormat("d 'de' MMM 'de' yyyy", BR).format(Date(ms))

fun time(ms: Long): String = SimpleDateFormat("HH:mm", BR).format(Date(ms))

fun ago(ms: Long): String {
    if (ms <= 0) return "nunca"
    val m = (System.currentTimeMillis() - ms) / 60_000
    return when {
        m < 1 -> "agora"
        m < 60 -> "há $m min"
        m < 1440 -> "há ${m / 60} h"
        else -> "há ${m / 1440} dias"
    }
}

fun plural(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"
