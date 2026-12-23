package com.monsteraltech.skincare.body.mole

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.mole.comparison.PhotoComparisonActivity
import com.monsteraltech.skincare.body.mole.timeline.PhotoActions
import com.monsteraltech.skincare.body.mole.timeline.PhotoScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/** Una foto guardada de un lunar. */
@AndroidEntryPoint
class MoleViewerActivity : AppCompatActivity() {
    private val viewModel: MoleViewerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val args = MoleViewerArgs.fromIntent(intent)
        val actions = PhotoActions(
            leave = ::finish, retry = viewModel::retry,
            compare = { startActivity(PhotoComparisonActivity.intent(this, args.moleId, args.analysisId)) },
            saveValues = viewModel::saveUserValues,
        )
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val saving by viewModel.isSavingUserValues.collectAsStateWithLifecycle()
            PhotoScreen(state, saving, actions)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.events.collect { event ->
                    val saved = event is MoleViewerViewModel.Event.UserValuesSaved
                    Toast.makeText(this@MoleViewerActivity, if (saved) R.string.photo_values_saved else R.string.photo_values_not_saved,
                        Toast.LENGTH_SHORT).show()
                }
            }
        }
        viewModel.initialize(args)
    }
}
