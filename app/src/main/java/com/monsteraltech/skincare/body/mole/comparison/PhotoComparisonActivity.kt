package com.monsteraltech.skincare.body.mole.comparison

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.monsteraltech.skincare.body.mole.MoleViewerArgs
import dagger.hilt.android.AndroidEntryPoint

/** El antes y el después de un lunar, con dos fotos cualesquiera de las suyas. */
@AndroidEntryPoint
class PhotoComparisonActivity : AppCompatActivity() {
    private val viewModel: PhotoComparisonViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val actions = ComparisonActions(::finish, viewModel::retry, viewModel::chooseBefore, viewModel::chooseAfter)
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            PhotoComparisonScreen(state, actions)
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.start()
    }

    companion object {
        /** @param photoId foto que se quiere comparar; sin ella, la última. */
        fun intent(context: Context, moleId: String, photoId: String? = null): Intent =
            Intent(context, PhotoComparisonActivity::class.java)
                .putExtra(MoleViewerArgs.EXTRA_MOLE_ID, moleId)
                .putExtra(MoleViewerArgs.EXTRA_ANALYSIS_ID, photoId)
    }
}
