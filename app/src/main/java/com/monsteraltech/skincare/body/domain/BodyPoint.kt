package com.monsteraltech.skincare.body.domain

/** Lado desde el que se ve un lunar. Las claves se guardan: no dependen de los textos de la app. */
enum class BodySide(val value: String) {
    FRONT("front"), BACK("back"), UNSPECIFIED("unspecified");

    companion object {
        fun fromValue(value: String?): BodySide? = entries.firstOrNull { it.value == value }
    }
}

/**
 * Punto exacto de un lunar sobre la silueta vista desde [side]. [x] e [y] van de 0 a 1 dentro del
 * rectángulo que ocupa la silueta, desde su esquina superior izquierda, así que no dependen del
 * tamaño del dibujo. Sin lado el punto no significa nada: de espaldas, la izquierda del dibujo es
 * la izquierda de la persona; de frente, su derecha.
 */
data class BodyPoint(val side: BodySide, val x: Double, val y: Double) {
    init {
        require(isValid(side, x, y)) { "Punto del cuerpo no válido" }
    }

    companion object {
        /** El punto guardado, o null si el lunar está sin situar o sus datos no tienen sentido. */
        fun of(side: BodySide, x: Double?, y: Double?): BodyPoint? =
            if (x != null && y != null && isValid(side, x, y)) BodyPoint(side, x, y) else null

        private fun isValid(side: BodySide, x: Double, y: Double) =
            side != BodySide.UNSPECIFIED && x in 0.0..1.0 && y in 0.0..1.0
    }
}
