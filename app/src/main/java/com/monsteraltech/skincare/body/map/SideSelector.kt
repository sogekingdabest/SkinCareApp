package com.monsteraltech.skincare.body.map

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.domain.BodySide

/** Delante o detrás. [dueAway] son los pendientes del lado que no se ve: sin ellos no habría pista. */
@Composable
internal fun SideSelector(side: BodySide, onSide: (BodySide) -> Unit, modifier: Modifier = Modifier, dueAway: Int = 0) {
    val colors = LocalBodyMapColors.current
    Row(modifier.clip(CircleShape).border(1.5.dp, colors.ink, CircleShape).selectableGroup()) {
        for (option in listOf(BodySide.FRONT, BodySide.BACK)) {
            val selected = option == side
            val due = if (selected) 0 else dueAway
            val name = stringResource(if (option == BodySide.BACK) R.string.map_side_back else R.string.map_side_front)
            val description = if (due == 0) name else stringResource(R.string.map_side_due, name, due)
            Row(
                Modifier
                    .background(if (selected) colors.action else Color.Transparent)
                    .selectable(selected, role = Role.RadioButton) { onSide(option) }
                    .semantics { contentDescription = description }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, color = if (selected) colors.onAction else colors.ink, style = MapType.zone)
                // Ámbar con texto oscuro en los dos temas, como la luna llena.
                if (due > 0) Text(
                    "$due",
                    Modifier.background(colors.moonFull, CircleShape).widthIn(min = 22.dp * LocalDensity.current.fontScale).padding(horizontal = 6.dp, vertical = 2.dp),
                    color = colors.moonDark, style = MapType.smallStrong, textAlign = TextAlign.Center,
                )
            }
        }
    }
}
