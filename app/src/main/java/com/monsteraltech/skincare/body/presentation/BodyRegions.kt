package com.monsteraltech.skincare.body.presentation

import android.content.Context
import androidx.annotation.StringRes
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import java.util.Locale

/** Names and legacy colors belong to presentation; neither is a persisted identifier. */
object BodyRegions {
    data class Item(val id: BodyRegionId, @StringRes val nameRes: Int, val maskColor: Int) {
        val legacyColor: String get() = String.format(Locale.ROOT, "#%08X", maskColor)
    }
    val selectable = listOf(
        Item(BodyRegionId.HEAD, R.string.body_region_head, 0xFF000000.toInt()),
        Item(BodyRegionId.RIGHT_ARM, R.string.body_region_right_arm, 0xFFED1C24.toInt()),
        Item(BodyRegionId.TORSO, R.string.body_region_torso, 0xFFFFC90E.toInt()),
        Item(BodyRegionId.LEFT_ARM, R.string.body_region_left_arm, 0xFF22B14C.toInt()),
        Item(BodyRegionId.RIGHT_LEG, R.string.body_region_right_leg, 0xFF3F48CC.toInt()),
        Item(BodyRegionId.LEFT_LEG, R.string.body_region_left_leg, 0xFFED00FF.toInt())
    )
    fun item(id: BodyRegionId?): Item? = selectable.firstOrNull { it.id == id }

    /** Un lunar antiguo sin zona conserva el sitio que se escribió al guardarlo. */
    fun label(context: Context, id: BodyRegionId, side: BodySide, legacyLabel: String): String =
        if (item(id) == null && legacyLabel.isNotBlank()) legacyLabel else context.getString(regionName(id, side))
}

/** El torso visto por detrás es la espalda; las demás zonas se llaman igual por los dos lados. */
@StringRes
internal fun regionName(region: BodyRegionId, side: BodySide): Int =
    if (region == BodyRegionId.TORSO && side == BodySide.BACK) R.string.map_back_zone
    else BodyRegions.item(region)?.nameRes ?: R.string.map_unassigned_zone
