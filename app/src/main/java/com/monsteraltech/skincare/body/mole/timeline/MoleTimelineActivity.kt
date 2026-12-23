package com.monsteraltech.skincare.body.mole.timeline

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.monsteraltech.skincare.body.mole.AnalysisHistoryViewModel
import com.monsteraltech.skincare.body.mole.MoleViewerArgs
import com.monsteraltech.skincare.body.mole.comparison.PhotoComparisonActivity
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import com.monsteraltech.skincare.body.placement.BodyPlacementActivity
import com.monsteraltech.skincare.camera.CameraActivity
import com.monsteraltech.skincare.camera.MoleCaptureContract
import dagger.hilt.android.AndroidEntryPoint

/** Un lunar y todas sus fotos. Se actualiza sola al volver de hacer otra o de situarlo en el cuerpo. */
@AndroidEntryPoint
class MoleTimelineActivity : AppCompatActivity() {
    private val viewModel: AnalysisHistoryViewModel by viewModels()
    private val moleId by lazy { MoleViewerArgs.fromIntent(intent).moleId }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val actions = TimelineActions(
            leave = ::finish, retry = viewModel::retry,
            takePhoto = { startActivity(captureIntent(it)) },
            compare = { startActivity(PhotoComparisonActivity.intent(this, moleId)) },
            place = { startActivity(BodyPlacementActivity.intent(this, moleId)) },
            openPhoto = { startActivity(MoleViewerArgs(moleId, it).toIntent(this)) },
            loadMore = viewModel::loadMore,
        )
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            TimelineScreen(state, actions)
        }
    }

    /** Con el perfil de ahora: puede haber cambiado mientras la pantalla estaba detrás. */
    override fun onStart() {
        super.onStart()
        viewModel.start(moleId)
    }

    private fun captureIntent(mole: MoleListEntry) = Intent(this, CameraActivity::class.java)
        .putExtra(MoleCaptureContract.EXTRA_MOLE_ID, mole.id)
        .putExtra(MoleCaptureContract.EXTRA_BODY_REGION_ID, mole.bodyRegionId.value)
        .putExtra(MoleCaptureContract.EXTRA_BODY_SIDE, mole.bodySide.value)
}
