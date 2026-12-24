package com.monsteraltech.skincare.analysis

import com.monsteraltech.skincare.body.mole.model.AnalysisData
import java.time.Instant

/**
 * El consejo de ir al dermatólogo de un lunar, venga de la foto que venga. Sigue pendiente hasta que
 * el usuario dice que ya se lo han visto: que una foto posterior salga bien no lo retira.
 *
 * @property photoId foto que dio [advice], y [takenAt] cuándo se hizo.
 * @property seenAt cuándo lo marcó el usuario; null si sigue pendiente.
 * @property photoIds las fotos que se marcan, o se desmarcan, a la vez.
 */
data class Consultation(
    val photoId: String, val takenAt: Instant, val advice: Advice, val seenAt: Instant?, val photoIds: List<String>
) {
    val isPending: Boolean get() = seenAt == null

    /**
     * Si hay que enseñarlo en lugar de [newAdvice], el de una foto recién hecha; null si esa foto no da
     * ninguno. Si la nueva pide lo mismo o más, basta con el suyo.
     */
    fun outweighs(newAdvice: Advice?): Boolean = isPending && (newAdvice == null || newAdvice.step < advice.step)

    companion object {
        /** Metadato de la foto que dio el consejo; se guarda y se copia con ella. */
        const val SEEN_AT_KEY = "dermatologistSeenAt"

        /** El consejo pendiente más urgente o, si no queda ninguno, el último que se marcó. */
        fun of(photos: List<AnalysisData>): Consultation? {
            val all = photos.mapNotNull { photo ->
                val advice = SavedResult.of(photo, isFirstPhoto = false).advice
                if (advice == null || advice.step < NextStep.CONSULT) null
                else Consultation(photo.id, photo.createdAt, advice, seenAt(photo), listOf(photo.id))
            }
            val pending = all.filter { it.isPending }
            val group = pending.ifEmpty {
                val last = all.maxOfOrNull { it.seenAt!! }
                all.filter { it.seenAt == last }
            }
            return group.maxWithOrNull(compareBy({ it.advice.step }, { it.takenAt }))?.copy(photoIds = group.map { it.photoId })
        }

        fun seenAt(photo: AnalysisData): Instant? =
            (photo.analysisMetadata[SEEN_AT_KEY] as? Number)?.toLong()?.takeIf { it > 0 }?.let(Instant::ofEpochMilli)
    }
}
