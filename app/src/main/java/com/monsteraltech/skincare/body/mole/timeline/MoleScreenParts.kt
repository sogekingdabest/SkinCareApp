package com.monsteraltech.skincare.body.mole.timeline

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.map.LocalBodyMapColors
import com.monsteraltech.skincare.body.map.MapType
import com.monsteraltech.skincare.body.map.MolePhoto
import com.monsteraltech.skincare.camera.PreviewActivity
import kotlinx.coroutines.delay

/** Desde este ancho, las pantallas del lunar ponen las fotos a un lado y el texto al otro. */
internal val WIDE_FROM = 600.dp
internal val PANEL_SHAPE = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** Volver y, si ya se sabe, de qué lunar se trata. */
@Composable
internal fun ScreenHeader(title: String?, subtitle: String?, leave: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalBodyMapColors.current
    Row(modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(leave) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.timeline_back), tint = colors.ink) }
        if (title != null) Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(title, Modifier.semantics { heading() }, color = colors.ink, style = MapType.sheetTitle,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = colors.ink, style = MapType.body)
        }
    }
}

@Composable
internal fun moleTitle(title: String): String = title.ifBlank { stringResource(R.string.map_unnamed_mole) }

/** Los de Material salen de un color que esta paleta no define. */
@Composable
internal fun sliderColors(): SliderColors {
    val colors = LocalBodyMapColors.current
    return SliderDefaults.colors(inactiveTrackColor = colors.action.copy(alpha = 0.25f), inactiveTickColor = colors.action)
}

/** El mismo recorte que en la comprobación de la foto y en el resultado: el lunar se ve más de cerca. */
@Composable
internal fun ClosePhoto(image: String, modifier: Modifier) = Box(modifier.clipToBounds()) {
    MolePhoto(image, Modifier.fillMaxSize().graphicsLayer {
        scaleX = PreviewActivity.COMPARISON_ZOOM
        scaleY = PreviewActivity.COMPARISON_ZOOM
    })
}

/** La lectura es local: el aviso solo aparece si de verdad tarda. */
@Composable
internal fun LoadingNotice(modifier: Modifier = Modifier) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(400); slow = true }
    if (slow) Text(stringResource(R.string.map_loading), modifier.padding(horizontal = 24.dp, vertical = 32.dp),
        color = LocalBodyMapColors.current.ink, style = MapType.rowTitle)
}

@Composable
internal fun FailureNotice(
    authentication: Boolean, missing: Boolean, leave: () -> Unit, retry: () -> Unit, @StringRes missingTitle: Int = R.string.timeline_missing,
) {
    val text = when {
        missing -> null
        authentication -> stringResource(R.string.error_authentication)
        else -> stringResource(R.string.map_load_error_text)
    }
    val leaves = missing || authentication
    Notice(stringResource(if (missing) missingTitle else R.string.map_load_error), text,
        stringResource(if (leaves) R.string.timeline_back else R.string.list_retry), if (leaves) leave else retry)
}

@Composable
internal fun Notice(title: String, text: String?, action: String, onAction: () -> Unit) {
    val colors = LocalBodyMapColors.current
    Column(Modifier.padding(horizontal = 24.dp, vertical = 32.dp), Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, color = colors.ink, style = MapType.sheetTitle)
            if (text != null) Text(text, color = colors.ink, style = MapType.body)
        }
        Button(onAction, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(action, style = MapType.button) }
    }
}
