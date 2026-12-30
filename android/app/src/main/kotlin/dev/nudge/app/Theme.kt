package dev.nudge.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The icon's own colours: plum and mint from the shaking phone icon. The same by day and by night. */
object Brand {
    val bar = Color(0xFF3B2A55); val onBar = Color(0xFFF3EAFB)
    /** For the one thing on a screen I'm most likely to tap. */
    val accent = Color(0xFF8FE0C8); val onAccent = Color(0xFF00382B)
}

private val Dark = darkColorScheme(
    primary = Color(0xFFCDB4F5), onPrimary = Color(0xFF2C1650), primaryContainer = Color(0xFF523A7A), onPrimaryContainer = Color(0xFFEBDFFC), inversePrimary = Color(0xFF5A3B8C),
    secondary = Color(0xFFCDB4F5), onSecondary = Color(0xFF2C1650), secondaryContainer = Color(0xFF523A7A), onSecondaryContainer = Color(0xFFEBDFFC),
    tertiary = Color(0xFF8FE0C8), onTertiary = Color(0xFF00382B), tertiaryContainer = Brand.accent, onTertiaryContainer = Brand.onAccent,
    background = Color(0xFF130D1B), onBackground = Color(0xFFF2EDF8), surface = Color(0xFF130D1B), onSurface = Color(0xFFF2EDF8), surfaceVariant = Color(0xFF3A2E51), onSurfaceVariant = Color(0xFFC0B5CF), surfaceTint = Color(0xFFCDB4F5),
    inverseSurface = Color(0xFFDACFE7), inverseOnSurface = Color(0xFF1E1628), outline = Color(0xFF8C7FA0), outlineVariant = Color(0xFF44365C), surfaceBright = Color(0xFF4A3C65), surfaceDim = Color(0xFF0D0813),
    surfaceContainerLowest = Color(0xFF0D0813), surfaceContainerLow = Color(0xFF1B1426), surfaceContainer = Color(0xFF231A31), surfaceContainerHigh = Color(0xFF2D2340), surfaceContainerHighest = Color(0xFF3A2E51),
)

private val Light = lightColorScheme(
    primary = Color(0xFF5A3B8C), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFFE4D6F8), onPrimaryContainer = Color(0xFF2A1250), inversePrimary = Color(0xFFCDB4F5),
    secondary = Color(0xFF5A3B8C), onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFE4D6F8), onSecondaryContainer = Color(0xFF2A1250),
    tertiary = Color(0xFF0B6650), onTertiary = Color(0xFFFFFFFF), tertiaryContainer = Brand.accent, onTertiaryContainer = Brand.onAccent,
    background = Color(0xFFFAF7FD), onBackground = Color(0xFF1E1628), surface = Color(0xFFFAF7FD), onSurface = Color(0xFF1E1628), surfaceVariant = Color(0xFFDACFE7), onSurfaceVariant = Color(0xFF5B4F6B), surfaceTint = Color(0xFF5A3B8C),
    inverseSurface = Color(0xFF3A2E51), inverseOnSurface = Color(0xFFF2EDF8), outline = Color(0xFF7D708E), outlineVariant = Color(0xFFCFC3DD), surfaceBright = Color(0xFFFAF7FD), surfaceDim = Color(0xFFDACFE7),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF4EFF9), surfaceContainer = Color(0xFFECE5F4), surfaceContainerHigh = Color(0xFFE5DCEF), surfaceContainerHighest = Color(0xFFDACFE7),
)

private val Shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp))

/** Follows the phone's dark mode, but not its colours. */
@Composable
fun NudgeTheme(content: @Composable () -> Unit) = MaterialTheme(if (isSystemInDarkTheme()) Dark else Light, shapes = Shapes) { content() }

/** The bar at the top, in the colour of the icon. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Bar(title: String, back: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) = TopAppBar(
    { Text(title, Modifier.semantics { heading() }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }, navigationIcon = { if (back != null) BackButton(back) },
    // Buttons with only words normally use the main colour, which wouldn't show up here.
    actions = { MaterialTheme(MaterialTheme.colorScheme.copy(primary = Brand.onBar)) { actions() } },
    colors = TopAppBarDefaults.topAppBarColors(containerColor = Brand.bar, scrolledContainerColor = Brand.bar, titleContentColor = Brand.onBar, navigationIconContentColor = Brand.onBar, actionIconContentColor = Brand.onBar),
)

/** The floating button for adding something. */
@Composable
fun AddButton(text: String, tap: () -> Unit) = ExtendedFloatingActionButton(tap, containerColor = Brand.accent, contentColor = Brand.onAccent) { Text(text, fontWeight = FontWeight.SemiBold) }
