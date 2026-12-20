package com.songsgate.player.ui

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

// Ink on paper, from the logo, with one muted brass accent for what is selected, playing or in
// progress. The same colours as the Windows app.
private val LightColors = lightColorScheme(
    primary = Color(0xFF8A6A2C), onPrimary = Color.White,
    primaryContainer = Color(0x1F8A6A2C), onPrimaryContainer = Color(0xFF111111),
    secondary = Color(0xFF8A6A2C), onSecondary = Color.White,
    secondaryContainer = Color(0x1F8A6A2C), onSecondaryContainer = Color(0xFF111111),
    tertiary = Color(0xFF8A6A2C),
    background = Color.White, onBackground = Color(0xFF111111),
    surface = Color.White, onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFECEBE7), onSurfaceVariant = Color(0xFF5C5C5C),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF6F5F3),
    surfaceContainer = Color(0xFFF6F5F3), surfaceContainerHigh = Color(0xFFF6F5F3),
    surfaceContainerHighest = Color(0xFFECEBE7),
    surfaceTint = Color.Transparent,
    outline = Color(0xFFC9C6C0), outlineVariant = Color(0xFFE3E1DD),
    error = Color(0xFFC62828),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFC9A35A), onPrimary = Color(0xFF111111),
    primaryContainer = Color(0x29C9A35A), onPrimaryContainer = Color(0xFFF2F2F2),
    secondary = Color(0xFFC9A35A), onSecondary = Color(0xFF111111),
    secondaryContainer = Color(0x29C9A35A), onSecondaryContainer = Color(0xFFF2F2F2),
    tertiary = Color(0xFFC9A35A),
    background = Color(0xFF111111), onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF111111), onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF242424), onSurfaceVariant = Color(0xFFA3A3A3),
    surfaceContainerLowest = Color(0xFF111111), surfaceContainerLow = Color(0xFF191919),
    surfaceContainer = Color(0xFF191919), surfaceContainerHigh = Color(0xFF1E1E1E),
    surfaceContainerHighest = Color(0xFF242424),
    surfaceTint = Color.Transparent,
    outline = Color(0xFF4A4A4A), outlineVariant = Color(0xFF2C2C2C),
    error = Color(0xFFFF7B7B),
)

/** Light, dark, or following the phone. Kept on this phone only, never synced. */
enum class ThemeMode(val label: String) { System("System"), Light("Light"), Dark("Dark") }

object ThemeSetting {
    private const val PREFS = "ui"
    private const val KEY = "theme"
    private var state: MutableIntState? = null

    private fun state(ctx: Context): MutableIntState = state ?: run {
        val saved = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        mutableIntStateOf((ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.System).ordinal).also { state = it }
    }

    fun get(ctx: Context): ThemeMode = ThemeMode.entries[state(ctx).intValue]

    fun set(ctx: Context, mode: ThemeMode) {
        state(ctx).intValue = mode.ordinal
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, mode.name).apply()
    }
}

/** The logo's serif, for headings: Charis SIL (a free Charter), bundled with its licence. */
@Composable
private fun serif(): FontFamily {
    val assets = LocalContext.current.assets
    return remember(assets) { FontFamily(Font("fonts/CharisSIL-Bold.ttf", assets, FontWeight.Bold)) }
}

@Composable
fun SongsGateTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dark = when (ThemeSetting.get(ctx)) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> isSystemInDarkTheme()
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val serif = serif()
    val base = Typography()
    val type = base.copy(
        headlineMedium = base.headlineMedium.copy(fontFamily = serif, fontWeight = FontWeight.Bold),
        headlineSmall = TextStyle(fontFamily = serif, fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 32.sp),
        titleLarge = base.titleLarge.copy(fontFamily = serif, fontWeight = FontWeight.Bold),
        titleMedium = TextStyle(fontFamily = serif, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
    )
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = type, content = content)
}

val ColorScheme.isDark: Boolean get() = background.red < 0.5f

/** Ink-filled, for the main action (Play, Sync now, Pair), as on the PC. */
@Composable
fun inkButtonColors() = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.onSurface,
    contentColor = MaterialTheme.colorScheme.surface,
)

// The logo's mark (a gear for the dot, an eighth note for the comma) and brush line, as paths.
private const val GEAR = "M-14.0,-8.5 L-10.9,-11.6 L-9.0,-11.1 L-8.2,-6.7 L-6.6,-5.4 L-2.1,-5.4 L-1.2,-3.7 L-3.7,-0.0 L-3.5,2.0 L-0.4,5.1 L-0.9,7.0 L-5.3,7.8 L-6.6,9.4 L-6.6,13.9 L-8.3,14.8 L-12.0,12.3 L-14.0,12.5 L-17.1,15.6 L-19.0,15.1 L-19.8,10.7 L-21.4,9.4 L-25.9,9.4 L-26.8,7.7 L-24.3,4.0 L-24.5,2.0 L-27.6,-1.1 L-27.1,-3.0 L-22.7,-3.8 L-21.4,-5.4 L-21.4,-9.9 L-19.7,-10.8 L-16.0,-8.3Z M-9.8,2 A4.2,4.2 0 1 1 -18.2,2 A4.2,4.2 0 1 1 -9.8,2Z"
// The note's head, stem, flag and tail, drawn one by one: in one path, pieces traced in opposite
// directions cancel where they overlap and leave holes.
private val NOTE = listOf(
    "M-15.876,55.287 A13,9.5 -24 1,0 7.876,44.713 A13,9.5 -24 1,0 -15.876,55.287Z",
    "M5.5,48 L12.5,46 L12.5,-14 L5.5,-14Z",
    "M5.5,-16 L12.5,-16 C14.0,-6 22,-2 27,8 C31,16 30,26 25,33 C27,24 24,16 18,12 C14,9 12.5,8 12.5,6Z",
    "M5,54 C5,66 -2,76 -13,82 C-6,74 -4,66 -5,58Z",
)
private const val BRUSH = "M0,6 C60,3 20,0 100,1.2 C220,2.4 120,0.6 200,5 C110,8.4 180,10.2 100,9 C-40,7.8 90,9.6 0,6Z"

private fun path(d: String, evenOdd: Boolean = false): Path =
    PathParser().parsePathString(d).toPath().apply { if (evenOdd) fillType = PathFillType.EvenOdd }

private val gearPath by lazy { path(GEAR, evenOdd = true) }
private val notePaths by lazy { NOTE.map { path(it) } }
private val brushPath by lazy { path(BRUSH) }

/** The semicolon mark, `height` tall. */
@Composable
fun Mark(height: Dp, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(modifier.size(height * 64f / 102f, height)) {
        val k = size.height / 102f
        scale(k, k, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            translate(30f, 18f) {
                drawPath(gearPath, ink)
                notePaths.forEach { drawPath(it, ink) }
            }
        }
    }
}

/** The logo's brush line, `width` wide. */
@Composable
fun BrushLine(width: Dp, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(modifier.size(width, width * 12f / 200f)) {
        val k = size.width / 200f
        scale(k, k, pivot = androidx.compose.ui.geometry.Offset.Zero) { drawPath(brushPath, ink) }
    }
}
