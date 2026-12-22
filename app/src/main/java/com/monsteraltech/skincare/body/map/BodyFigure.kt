package com.monsteraltech.skincare.body.map

import android.graphics.Region
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import com.monsteraltech.skincare.body.domain.BodyPoint
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal val BodySide.opposite: BodySide
    get() = when (this) {
        BodySide.FRONT -> BodySide.BACK
        BodySide.BACK -> BodySide.FRONT
        BodySide.UNSPECIFIED -> this
    }

/**
 * Zona que ocupa en la vista [side] el hueco que esta ocupa de frente: al dar la vuelta al cuerpo,
 * brazos y piernas cambian de lado en el dibujo. Vale en los dos sentidos.
 */
internal fun BodyRegionId.seenFrom(side: BodySide): BodyRegionId = if (side != BodySide.BACK) this else when (this) {
    BodyRegionId.RIGHT_ARM -> BodyRegionId.LEFT_ARM
    BodyRegionId.LEFT_ARM -> BodyRegionId.RIGHT_ARM
    BodyRegionId.RIGHT_LEG -> BodyRegionId.LEFT_LEG
    BodyRegionId.LEFT_LEG -> BodyRegionId.RIGHT_LEG
    else -> this
}

/**
 * Silueta en su propio espacio de [WIDTH] x [HEIGHT] unidades. De frente, el lado derecho de la
 * persona queda a la izquierda del dibujo; de espaldas, a la derecha. El contorno es simétrico y
 * sirve para las dos vistas.
 */
internal object BodyFigure {
    const val WIDTH = 300f
    const val HEIGHT = 830f

    /** Lo que ocupa de verdad la silueta dentro de ese espacio. */
    val bounds = Rect(8f, 38f, 292f, 807f)

    /**
     * [region] es la que ocupa esta parte del dibujo de frente. [center] es un punto cualquiera de
     * dentro, por el que empezar a marcar; [view], lo que se encuadra al abrir la zona.
     */
    class Zone(val region: BodyRegionId, clip: String, val center: Offset, val view: Rect) {
        val path: Path = Path.combine(PathOperation.Intersect, outline, parse(clip))
        private val touchable = Region().apply {
            setPath(path.asAndroidPath(), Region(0, 0, WIDTH.toInt(), HEIGHT.toInt()))
        }

        fun contains(point: Offset): Boolean = touchable.contains(point.x.roundToInt(), point.y.roundToInt())
    }

    private val outline: Path by lazy(LazyThreadSafetyMode.NONE) { parse(OUTLINE) }

    val zones: List<Zone> by lazy(LazyThreadSafetyMode.NONE) {
        listOf(
            Zone(BodyRegionId.HEAD, "M0 0H300V152H170Q150 162 130 152H0Z", Offset(150f, 90f), Rect(90f, 28f, 210f, 172f)),
            Zone(
                BodyRegionId.TORSO,
                "M78 152H130Q150 162 170 152H222L220 178L212 236L211 262L213 295L216 325L223 355L224 394" +
                    "Q192 424 150 430Q108 424 76 394L77 355L84 325L87 295L89 262L88 236L80 178Z",
                Offset(150f, 262f), Rect(50f, 146f, 250f, 440f),
            ),
            Zone(
                BodyRegionId.RIGHT_ARM,
                "M0 152H78L80 178L88 236L89 262L87 295L84 325L77 355L65 395L60 480H0Z",
                Offset(68f, 263f), Rect(-6f, 160f, 116f, 476f),
            ),
            Zone(
                BodyRegionId.LEFT_ARM,
                "M300 152H222L220 178L212 236L211 262L213 295L216 325L223 355L235 395L240 480H300Z",
                Offset(232f, 263f), Rect(184f, 160f, 306f, 476f),
            ),
            Zone(
                BodyRegionId.RIGHT_LEG, "M76 394Q108 424 150 430V830H60V394Z",
                Offset(115f, 520f), Rect(56f, 392f, 170f, 815f),
            ),
            Zone(
                BodyRegionId.LEFT_LEG, "M224 394Q192 424 150 430V830H240V394Z",
                Offset(185f, 520f), Rect(130f, 392f, 244f, 815f),
            ),
        )
    }

    /** Cortes entre zonas, del color del fondo. */
    val seams: Path by lazy(LazyThreadSafetyMode.NONE) {
        parse("M130 152Q150 162 170 152M76 158Q82 200 88 242M224 158Q218 200 212 242M76 394Q108 424 150 430Q192 424 224 394")
    }

    /** Clavículas, ombligo y rodillas, o columna, omóplatos y corvas: dicen de qué lado se ve el cuerpo. */
    fun details(side: BodySide): Path = if (side == BodySide.BACK) backDetails else frontDetails

    private val backDetails: Path by lazy(LazyThreadSafetyMode.NONE) {
        parse("M150 184V366M108 200Q132 214 126 250M192 200Q168 214 174 250M104 600Q115 594 128 600M196 600Q185 594 172 600")
    }

    private val frontDetails: Path by lazy(LazyThreadSafetyMode.NONE) {
        parse("M102 184Q124 178 142 188M198 184Q176 178 158 188M150 352V360M102 590Q114 600 126 592M198 590Q186 600 174 592")
    }

    fun zone(region: BodyRegionId?, side: BodySide): Zone? {
        val drawn = region?.seenFrom(side)
        return zones.firstOrNull { it.region == drawn }
    }

    /** Zona tocada. [slop] perdona los toques que caen justo fuera, porque los brazos son finos. */
    fun zoneAt(point: Offset, slop: Float, side: BodySide): BodyRegionId? {
        val inside = nearest(point, slop, null, side) ?: return null
        return zones.first { it.contains(inside) }.region.seenFrom(side)
    }

    /**
     * El propio [point] si cae en el cuerpo o, si no, uno de dentro a [slop] como mucho. Con
     * [region], solo vale esa zona.
     */
    fun nearest(point: Offset, slop: Float, region: BodyRegionId?, side: BodySide): Offset? {
        val allowed = if (region == null) zones else listOfNotNull(zone(region, side))
        if (allowed.any { it.contains(point) }) return point
        for (ring in 1..RINGS) for (step in 0 until DIRECTIONS) {
            val angle = step * 2 * Math.PI / DIRECTIONS
            val radius = slop * ring / RINGS
            val near = point + Offset((cos(angle) * radius).toFloat(), (sin(angle) * radius).toFloat())
            if (allowed.any { it.contains(near) }) return near
        }
        return null
    }

    fun offsetOf(point: BodyPoint) = Offset(
        bounds.left + (point.x * bounds.width).toFloat(), bounds.top + (point.y * bounds.height).toFloat(),
    )

    fun pointAt(offset: Offset, side: BodySide) = BodyPoint(
        side,
        ((offset.x - bounds.left) / bounds.width).toDouble().coerceIn(0.0, 1.0),
        ((offset.y - bounds.top) / bounds.height).toDouble().coerceIn(0.0, 1.0),
    )

    private const val RINGS = 6
    private const val DIRECTIONS = 16

    private fun parse(data: String): Path = PathParser().parsePathString(data).toPath()

    private const val OUTLINE =
        "M150 38 C156.7 38 164.5 39 170 43 C175.5 47 180.7 54.8 183 62 C185.3 69.2 184.8 77.7 184 86 " +
        "C183.2 94.3 180.7 104.7 178 112 C175.3 119.3 169.8 124.3 168 130 " +
        "C166.2 135.7 165.5 141.2 167 146 C168.5 150.8 171.2 155.3 177 159 " +
        "C182.8 162.7 194.2 164.8 202 168 C209.8 171.2 217.8 173.7 224 178 " +
        "C230.2 182.3 235.3 187.5 239 194 C242.7 200.5 244.3 208.3 246 217 " +
        "C247.7 225.7 248.2 236.2 249 246 C249.8 255.8 249.7 266 251 276 C252.3 286 255 296 257 306 " +
        "C259 316 261.3 325.3 263 336 C264.7 346.7 265.8 360 267 370 C268.2 380 267.7 389.3 270 396 " +
        "C272.3 402.7 277.5 405 281 410 C284.5 415 289.2 421.5 291 426 C292.8 430.5 293.2 435.3 292 437 " +
        "C290.8 438.7 285.7 433.5 284 436 C282.3 438.5 283.3 447 282 452 C280.7 457 279.2 463.3 276 466 " +
        "C272.8 468.7 266.5 469.7 263 468 C259.5 466.3 256.8 461.3 255 456 " +
        "C253.2 450.7 252.5 443.3 252 436 C251.5 428.7 252.5 418.7 252 412 " +
        "C251.5 405.3 250.7 402.7 249 396 C247.3 389.3 244.8 381 242 372 C239.2 363 235 351.7 232 342 " +
        "C229 332.3 226 323 224 314 C222 305 221.3 296.7 220 288 C218.7 279.3 217.3 270.3 216 262 " +
        "C214.7 253.7 212.7 242 212 238 C211.3 242 209.2 253.3 208 262 C206.8 270.7 205.3 280.3 205 290 " +
        "C204.7 299.7 204.8 309.2 206 320 C207.2 330.8 209.8 342.5 212 355 " +
        "C214.2 367.5 217.5 382.5 219 395 C220.5 407.5 221 417.5 221 430 C221 442.5 220.5 455 219 470 " +
        "C217.5 485 214.5 504.2 212 520 C209.5 535.8 206 552 204 565 C202 578 200.2 588 200 598 " +
        "C199.8 608 202.3 616.7 203 625 C203.7 633.3 204.7 637.2 204 648 C203.3 658.8 201.2 677.2 199 690 " +
        "C196.8 702.8 193.3 714.3 191 725 C188.7 735.7 185.3 746.7 185 754 " +
        "C184.7 761.3 186.3 764.5 189 769 C191.7 773.5 198.3 776.5 201 781 " +
        "C203.7 785.5 205.7 791.8 205 796 C204.3 800.2 201.7 804.2 197 806 " +
        "C192.3 807.8 183.2 807.7 177 807 C170.8 806.3 163.2 806.5 160 802 " +
        "C156.8 797.5 158.2 790.3 158 780 C157.8 769.7 158.7 755 159 740 C159.3 725 159.5 706.7 160 690 " +
        "C160.5 673.3 161.7 654.2 162 640 C162.3 625.8 162.5 616.7 162 605 C161.5 593.3 160 585.8 159 570 " +
        "C158 554.2 156.8 528.3 156 510 C155.2 491.7 154.5 472.7 154 460 C153.5 447.3 153.7 439.7 153 434 " +
        "C152.3 428.3 150.5 427.3 150 426 C149.5 427.3 147.7 428.3 147 434 " +
        "C146.3 439.7 146.5 447.3 146 460 C145.5 472.7 144.8 491.7 144 510 C143.2 528.3 142 554.2 141 570 " +
        "C140 585.8 138.5 593.3 138 605 C137.5 616.7 137.7 625.8 138 640 C138.3 654.2 139.5 673.3 140 690 " +
        "C140.5 706.7 140.7 725 141 740 C141.3 755 142.2 769.7 142 780 C141.8 790.3 143.2 797.5 140 802 " +
        "C136.8 806.5 129.2 806.3 123 807 C116.8 807.7 107.7 807.8 103 806 C98.3 804.2 95.7 800.2 95 796 " +
        "C94.3 791.8 96.3 785.5 99 781 C101.7 776.5 108.3 773.5 111 769 C113.7 764.5 115.3 761.3 115 754 " +
        "C114.7 746.7 111.3 735.7 109 725 C106.7 714.3 103.2 702.8 101 690 C98.8 677.2 96.7 658.8 96 648 " +
        "C95.3 637.2 96.3 633.3 97 625 C97.7 616.7 100.2 608 100 598 C99.8 588 98 578 96 565 " +
        "C94 552 90.5 535.8 88 520 C85.5 504.2 82.5 485 81 470 C79.5 455 79 442.5 79 430 " +
        "C79 417.5 79.5 407.5 81 395 C82.5 382.5 85.8 367.5 88 355 C90.2 342.5 92.8 330.8 94 320 " +
        "C95.2 309.2 95.3 299.7 95 290 C94.7 280.3 93.2 270.7 92 262 C90.8 253.3 88.7 242 88 238 " +
        "C87.3 242 85.3 253.7 84 262 C82.7 270.3 81.3 279.3 80 288 C78.7 296.7 78 305 76 314 " +
        "C74 323 71 332.3 68 342 C65 351.7 60.8 363 58 372 C55.2 381 52.7 389.3 51 396 " +
        "C49.3 402.7 48.5 405.3 48 412 C47.5 418.7 48.5 428.7 48 436 C47.5 443.3 46.8 450.7 45 456 " +
        "C43.2 461.3 40.5 466.3 37 468 C33.5 469.7 27.2 468.7 24 466 C20.8 463.3 19.3 457 18 452 " +
        "C16.7 447 17.7 438.5 16 436 C14.3 433.5 9.2 438.7 8 437 C6.8 435.3 7.2 430.5 9 426 " +
        "C10.8 421.5 15.5 415 19 410 C22.5 405 27.7 402.7 30 396 C32.3 389.3 31.8 380 33 370 " +
        "C34.2 360 35.3 346.7 37 336 C38.7 325.3 41 316 43 306 C45 296 47.7 286 49 276 " +
        "C50.3 266 50.2 255.8 51 246 C51.8 236.2 52.3 225.7 54 217 C55.7 208.3 57.3 200.5 61 194 " +
        "C64.7 187.5 69.8 182.3 76 178 C82.2 173.7 90.2 171.2 98 168 C105.8 164.8 117.2 162.7 123 159 " +
        "C128.8 155.3 131.5 150.8 133 146 C134.5 141.2 133.8 135.7 132 130 " +
        "C130.2 124.3 124.7 119.3 122 112 C119.3 104.7 116.8 94.3 116 86 C115.2 77.7 114.7 69.2 117 62 " +
        "C119.3 54.8 124.5 47 130 43 C135.5 39 143.3 38 150 38 Z"
}
