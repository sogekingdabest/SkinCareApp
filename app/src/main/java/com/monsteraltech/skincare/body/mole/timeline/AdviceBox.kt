package com.monsteraltech.skincare.body.mole.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.analysis.Advice
import com.monsteraltech.skincare.analysis.NextStep
import com.monsteraltech.skincare.body.map.LocalBodyMapColors
import com.monsteraltech.skincare.body.map.MapType

/** Qué conviene hacer. El color acompaña: lo dicen el texto y el icono. */
@Composable
internal fun AdviceBox(advice: Advice, modifier: Modifier = Modifier) {
    val colors = LocalBodyMapColors.current
    val (container, ink) = when (advice.step) {
        NextStep.KEEP_TRACKING -> colors.rule to colors.panelInk
        NextStep.REPEAT_PHOTO -> colors.pill to colors.panelInk
        NextStep.CONSULT, NextStep.CONSULT_SOON ->
            colorResource(R.color.md_theme_tertiaryContainer) to colorResource(R.color.md_theme_onTertiaryContainer)
        NextStep.CONSULT_NOW ->
            colorResource(R.color.md_theme_errorContainer) to colorResource(R.color.md_theme_onErrorContainer)
    }
    Row(
        modifier.fillMaxWidth().background(container, RoundedCornerShape(16.dp)).semantics(mergeDescendants = true) {}.padding(16.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(advice.step.icon), contentDescription = null, Modifier.size(24.dp), tint = ink)
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text(advice.title, color = ink, style = MapType.rowTitle)
            Text(advice.detail, color = ink, style = MapType.body)
        }
    }
}

private val NextStep.icon: Int
    get() = when (this) {
        NextStep.KEEP_TRACKING -> R.drawable.ic_result_track
        NextStep.REPEAT_PHOTO -> R.drawable.ic_nav_camera
        NextStep.CONSULT, NextStep.CONSULT_SOON, NextStep.CONSULT_NOW -> R.drawable.ic_result_appointment
    }
