package com.monsteraltech.skincare.body.review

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
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.camera.CameraActivity
import com.monsteraltech.skincare.camera.MoleCaptureContract
import dagger.hilt.android.AndroidEntryPoint

/**
 * Revisión de los lunares pendientes, de uno en uno. Cada paso abre la cámara; al guardar la foto se
 * vuelve aquí, ya en el siguiente. Salir a medias no pierde nada: lo hecho está guardado.
 */
@AndroidEntryPoint
class ReviewActivity : AppCompatActivity() {
    private val viewModel: ReviewViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val actions = ReviewActions(
            takePhoto = { startActivity(captureIntent(it)) }, postpone = viewModel::postpone,
            openMole = { startActivity(MoleViewerArgs(it).toIntent(this)) },
            resume = viewModel::resume, retry = viewModel::retry, leave = ::finish,
        )
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            ReviewScreen(state, actions)
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    private fun captureIntent(mole: MoleListEntry) = Intent(this, CameraActivity::class.java)
        .putExtra(MoleCaptureContract.EXTRA_MOLE_ID, mole.id)
        .putExtra(MoleCaptureContract.EXTRA_BODY_REGION_ID, mole.bodyRegionId.value)
        .putExtra(MoleCaptureContract.EXTRA_BODY_SIDE, mole.bodySide.value)
        .putExtra(MoleCaptureContract.EXTRA_REVIEW, true)

    companion object {
        /** Vuelve a la revisión que está en marcha y cierra la cámara, que queda por encima. */
        fun resumeIntent(context: Context): Intent = Intent(context, ReviewActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
