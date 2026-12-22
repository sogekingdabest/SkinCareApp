package com.monsteraltech.skincare.body.map

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.monsteraltech.skincare.R

/** Los valores están en colors.xml, con su variante nocturna, porque la barra inferior también los usa. */
@Immutable
internal class BodyMapColors(
    val field: Color, val ink: Color,
    val body: Color, val bodyFaint: Color, val bodyLine: Color,
    val moon: Color, val moonDark: Color, val moonFull: Color,
    val capsule: Color, val onCapsule: Color,
    val panel: Color, val panelInk: Color, val panelSoft: Color, val rule: Color, val handle: Color,
    val pill: Color,
    val action: Color, val onAction: Color,
)

internal val LocalBodyMapColors = staticCompositionLocalOf<BodyMapColors> { error("Falta BodyMapTheme") }

internal object MapType {
    val title = TextStyle(fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
    val sheetTitle = TextStyle(fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
    val panelTitle = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
    val rowTitle = TextStyle(fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
    val button = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
    val zone = TextStyle(fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
    val body = TextStyle(fontSize = 14.sp, lineHeight = 19.sp)
    val small = TextStyle(fontSize = 13.sp, lineHeight = 17.sp)
    val smallStrong = small.copy(fontWeight = FontWeight.Bold)
}

@Composable
internal fun BodyMapTheme(content: @Composable () -> Unit) {
    val colors = BodyMapColors(
        field = colorResource(R.color.map_field), ink = colorResource(R.color.map_ink),
        body = colorResource(R.color.map_body), bodyFaint = colorResource(R.color.map_body_faint),
        bodyLine = colorResource(R.color.map_body_line),
        moon = colorResource(R.color.map_moon), moonDark = colorResource(R.color.map_moon_dark),
        moonFull = colorResource(R.color.map_moon_full),
        capsule = colorResource(R.color.map_capsule), onCapsule = colorResource(R.color.map_on_capsule),
        panel = colorResource(R.color.map_panel), panelInk = colorResource(R.color.map_panel_ink),
        panelSoft = colorResource(R.color.map_panel_soft), rule = colorResource(R.color.map_rule),
        handle = colorResource(R.color.map_handle), pill = colorResource(R.color.map_pill),
        action = colorResource(R.color.map_action), onAction = colorResource(R.color.map_on_action),
    )
    val scheme = (if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()).copy(
        primary = colors.action, onPrimary = colors.onAction,
        background = colors.field, onBackground = colors.ink,
        surface = colors.panel, onSurface = colors.panelInk, onSurfaceVariant = colors.panelSoft,
        outlineVariant = colors.rule,
    )
    CompositionLocalProvider(LocalBodyMapColors provides colors) { MaterialTheme(scheme, content = content) }
}
