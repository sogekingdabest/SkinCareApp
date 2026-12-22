package com.monsteraltech.skincare.body.map

import androidx.compose.ui.geometry.Offset

/** Una luna del mapa: la de [moles], con el más atrasado delante, dibujada en [center]. */
internal class MoonGroup(val moles: List<MappedMole>, val center: Offset) {
    val mole: MappedMole get() = moles.first()
}

/**
 * Junta los lunares cuyas lunas se taparían, a menos de [minDistance] unidades de la silueta. La
 * luna común va en el sitio real del más atrasado, nunca en un punto intermedio donde no hay nada,
 * y así un grupo se ve pendiente en cuanto lo está uno de los suyos. Los que no tienen punto no
 * salen: [moles] llega ordenado por atraso.
 */
internal fun groupMoons(moles: List<MappedMole>, minDistance: Float): List<MoonGroup> {
    val groups = mutableListOf<Pair<Offset, MutableList<MappedMole>>>()
    for (mole in moles) {
        val at = BodyFigure.offsetOf(mole.point ?: continue)
        val nearest = groups.minByOrNull { (center, _) -> (center - at).getDistanceSquared() }
        if (nearest != null && (nearest.first - at).getDistance() < minDistance) nearest.second += mole
        else groups += at to mutableListOf(mole)
    }
    return groups.map { (center, members) -> MoonGroup(members, center) }
}
