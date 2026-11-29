package lat.vss.guard.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import lat.vss.guard.R

@Immutable
data class GuardColors(
    val bg: Color,
    val surface: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val accent: Color,
    val accentSoft: Color,
    val warn: Color,
    val danger: Color,
    val premium: Color,
    val onInk: Color,
)

private val Light = GuardColors(
    bg = Color(0xFFF2F4F7), surface = Color(0xFFFFFFFF), ink = Color(0xFF101418), muted = Color(0xFF66707B),
    line = Color(0xFFE2E6EB), accent = Color(0xFF0E9F86), accentSoft = Color(0xFFDDF3EE), warn = Color(0xFFB97C0C),
    danger = Color(0xFFCF3F35), premium = Color(0xFF9C7B4A), onInk = Color(0xFFFFFFFF),
)
private val Dark = GuardColors(
    bg = Color(0xFF0B0E11), surface = Color(0xFF14191E), ink = Color(0xFFEDF1F4), muted = Color(0xFF8C96A1),
    line = Color(0xFF222930), accent = Color(0xFF2FD3B5), accentSoft = Color(0xFF10302A), warn = Color(0xFFE6AE47),
    danger = Color(0xFFFF6A5C), premium = Color(0xFFD7BB8B), onInk = Color(0xFF0B0E11),
)

val LocalGuard = staticCompositionLocalOf { Light }
val G: GuardColors @Composable get() = LocalGuard.current

val Manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(R.font.manrope_extrabold, FontWeight.ExtraBold),
)

object T {
    val score = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 64.sp, letterSpacing = (-2.5).sp)
    val headline = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.6).sp)
    val title = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp)
    val body = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp)
    val small = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp)
    val metric = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = (-0.4).sp)
    val button = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
}

@Composable
fun GuardTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val c = if (dark) Dark else Light
    val scheme = if (dark) darkColorScheme(primary = c.accent, background = c.bg, surface = c.surface, onSurface = c.ink, onBackground = c.ink)
    else lightColorScheme(primary = c.accent, background = c.bg, surface = c.surface, onSurface = c.ink, onBackground = c.ink)
    CompositionLocalProvider(LocalGuard provides c) {
        MaterialTheme(colorScheme = scheme, typography = Typography(bodyLarge = T.body), content = content)
    }
}
