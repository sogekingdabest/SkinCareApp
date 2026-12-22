package com.monsteraltech.skincare.body.placement

import android.content.Context
import android.content.Intent
import android.os.Bundle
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
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.camera.MoleCaptureContract
import com.monsteraltech.skincare.utils.UIUtils
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/**
 * «Márcalo en el cuerpo»: sitúa un lunar ya guardado. Salir sin marcar lo deja sin situar, y se
 * puede volver cuando se quiera. Termina con RESULT_OK si el sitio ha cambiado.
 */
@AndroidEntryPoint
class BodyPlacementActivity : AppCompatActivity() {
    private val viewModel: BodyPlacementViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val actions = PlacementActions(
            showSide = viewModel::showSide, mark = viewModel::mark, save = viewModel::save,
            remove = viewModel::remove, leave = ::finish,
        )
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            BodyPlacementScreen(state, intent.getBooleanExtra(EXTRA_JUST_SAVED, false), actions)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    if (state.done && !isFinishing) {
                        UIUtils.showSuccessToast(this@BodyPlacementActivity,
                            getString(if (state.draft == null) R.string.place_removed else R.string.place_saved))
                        setResult(RESULT_OK)
                        finish()
                    }
                }
            }
        }
    }

    companion object {
        private const val EXTRA_JUST_SAVED = "JUST_SAVED"

        /** [side] es solo por qué lado empezar a mirar. [justSaved] ofrece dejarlo para luego. */
        fun intent(context: Context, moleId: String, side: BodySide = BodySide.UNSPECIFIED, justSaved: Boolean = false): Intent =
            Intent(context, BodyPlacementActivity::class.java)
                .putExtra(MoleCaptureContract.EXTRA_MOLE_ID, moleId)
                .putExtra(MoleCaptureContract.EXTRA_BODY_SIDE, side.value)
                .putExtra(EXTRA_JUST_SAVED, justSaved)
    }
}
