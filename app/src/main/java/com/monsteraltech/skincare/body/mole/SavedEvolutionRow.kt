package com.monsteraltech.skincare.body.mole

import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.mole.model.SavedEvolution

/** Fila E de las vistas guardadas: puntuación medida (también 0), "No comparable" u oculta. */
internal fun SavedEvolution.bindTo(layout: View, scoreText: TextView, progress: ProgressBar) {
    when (this) {
        is SavedEvolution.Measured -> {
            layout.visibility = View.VISIBLE
            progress.visibility = View.VISIBLE
            scoreText.text = "${String.format("%.1f", score)}/3"
            progress.progress = ((score / 3f) * 100).toInt()
        }
        is SavedEvolution.NotComparable -> {
            layout.visibility = View.VISIBLE
            progress.visibility = View.INVISIBLE
            scoreText.setText(R.string.analysis_evolution_not_comparable)
        }
        SavedEvolution.NotRequested -> layout.visibility = View.GONE
    }
}
