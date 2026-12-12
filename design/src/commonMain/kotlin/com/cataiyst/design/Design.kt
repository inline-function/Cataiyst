package com.cataiyst.design

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * One place for the numbers a screen is allowed to use. All of them sit on a 4dp grid,
 * and [gutter] is exactly avatar + gap so rows in a list all begin on the same vertical line.
 */
object Ui {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp

    val avatar = 28.dp
    val glyph = 15.dp
    val chip = 28.dp

    /** 28 + 8: the column every non-user row is indented to. */
    val gutter = 36.dp
}

/**
 * The palette is fixed rather than taken from the wallpaper: one accent, held across the
 * whole app, is what makes a screen read as a product instead of as system settings.
 * The hexes live here and nowhere else; every call site keeps naming roles.
 */
@Composable
fun CataiystColorScheme(): ColorScheme = CataiystColorScheme(isSystemInDarkTheme())

/**
 * The same palette with the scheme chosen by the caller. Web defaults to dark, per the
 * style checklist, so it asks for the dark half explicitly instead of reading the platform.
 */
@Composable
fun CataiystColorScheme(dark: Boolean): ColorScheme {
    return if (dark) {
        ColorScheme(
            primary = Color(0xFFFF5C8A),
            onPrimary = Color(0xFF3E001D),
            primaryContainer = Color(0xFF7C1348),
            onPrimaryContainer = Color(0xFFFFD9E3),
            secondary = Color(0xFFE0B7C9),
            onSecondary = Color(0xFF402532),
            secondaryContainer = Color(0xFF583B49),
            onSecondaryContainer = Color(0xFFFDD9E6),
            tertiary = Color(0xFFB79CFF),
            onTertiary = Color(0xFF2C0E6B),
            tertiaryContainer = Color(0xFF443069),
            onTertiaryContainer = Color(0xFFE7DDFF),
            error = Color(0xFFFF8A66),
            onError = Color(0xFF4E1200),
            errorContainer = Color(0xFF5C2312),
            onErrorContainer = Color(0xFFFFDBCB),
            background = Color(0xFF0E0B12),
            onBackground = Color(0xFFEDE6EA),
            surface = Color(0xFF0E0B12),
            onSurface = Color(0xFFEDE6EA),
            surfaceVariant = Color(0xFF352E3C),
            onSurfaceVariant = Color(0xFFA393A0),
            outline = Color(0xFF8B7F88),
            outlineVariant = Color(0xFF403848),
            surfaceTint = Color(0xFFFF5C8A),
            scrim = Color(0xFF000000),
            inverseSurface = Color(0xFFEDE6EA),
            inverseOnSurface = Color(0xFF1F1A1E),
            inversePrimary = Color(0xFFB4215C),
            surfaceDim = Color(0xFF0A070D),
            surfaceBright = Color(0xFF332D3A),
            surfaceContainerLowest = Color(0xFF131018),
            surfaceContainerLow = Color(0xFF1A1620),
            surfaceContainer = Color(0xFF201B28),
            surfaceContainerHigh = Color(0xFF272131),
            surfaceContainerHighest = Color(0xFF302A3A),
        )
    } else {
        ColorScheme(
            primary = Color(0xFFB4215C),
            onPrimary = Color(0xFFFFF8F8),
            primaryContainer = Color(0xFFFFD9E3),
            onPrimaryContainer = Color(0xFF410015),
            secondary = Color(0xFF755765),
            onSecondary = Color(0xFFFFF8F8),
            secondaryContainer = Color(0xFFFFD9E6),
            onSecondaryContainer = Color(0xFF2B1521),
            tertiary = Color(0xFF6A4CA8),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFE9DDFF),
            onTertiaryContainer = Color(0xFF24005B),
            error = Color(0xFFA03A00),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDBCF),
            onErrorContainer = Color(0xFF341000),
            background = Color(0xFFFFF8F9),
            onBackground = Color(0xFF1F1418),
            surface = Color(0xFFFFF8F9),
            onSurface = Color(0xFF1F1418),
            surfaceVariant = Color(0xFFEADAE1),
            onSurfaceVariant = Color(0xFF4F4448),
            outline = Color(0xFF817579),
            outlineVariant = Color(0xFFD3C5CA),
            surfaceTint = Color(0xFFB4215C),
            scrim = Color(0xFF000000),
            inverseSurface = Color(0xFF352E3C),
            inverseOnSurface = Color(0xFFF4EAEE),
            inversePrimary = Color(0xFFFFB0C8),
            surfaceDim = Color(0xFFE0D6D9),
            surfaceBright = Color(0xFFFDF6F8),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFDF2F5),
            surfaceContainer = Color(0xFFF8ECF0),
            surfaceContainerHigh = Color(0xFFF2E7EA),
            surfaceContainerHighest = Color(0xFFECE0E4),
        )
    }
}

/** Green, blue and amber have no Material 3 role to borrow. */
@Composable
fun SuccessColor(): Color = if (isSystemInDarkTheme()) Color(0xFF4FC98A) else Color(0xFF1E8A55)

@Composable
fun RunningColor(): Color = if (isSystemInDarkTheme()) Color(0xFF5BA8FF) else Color(0xFF1E6FD0)

@Composable
fun WarningColor(): Color = if (isSystemInDarkTheme()) Color(0xFFF0B84A) else Color(0xFFA9750F)

/**
 * "This is running", whether it is a task, a build or a plugin. One blue for both: the checklist
 * records that two shades had grown apart for the same meaning, and a state colour that changes
 * with the thing it describes stops being a state colour.
 */
@Composable
fun pluginStateColor(enabled: Boolean): Color = when {
    !enabled -> MaterialTheme.colorScheme.error
    isSystemInDarkTheme() -> Color(0xFF5BA8FF)
    else -> Color(0xFF1E6FD0)
}

/**
 * Additions in a diff. Green sits outside the rose accent on purpose.
 */
@Composable
fun diffAddedColor(): Color = if (isSystemInDarkTheme()) {
    Color(0xFF74D69B)
} else {
    Color(0xFF1D7A46)
}

/**
 * A status that lives in a 4dp bar rather than in a coloured block.
 * One loud element per screen stays readable; three full-bleed containers stop meaning anything.
 * Put it first inside `Row(Modifier.height(IntrinsicSize.Min))` so it spans the content.
 */
@Composable
fun AccentBar(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxHeight()
            .width(4.dp)
            .clip(CircleShape)
            .background(color),
    )
}

/**
 * 操作 rows carry their verdict in a short bar rather than [AccentBar]'s full-height one:
 * the rows sit shoulder to shoulder with no gap, so a bar that spanned each row would
 * read as one continuous stripe and stop saying anything about the individual verdicts.
 */
@Composable
fun ToneBar(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.width(3.dp).height(14.dp).clip(CircleShape).background(color))
}
