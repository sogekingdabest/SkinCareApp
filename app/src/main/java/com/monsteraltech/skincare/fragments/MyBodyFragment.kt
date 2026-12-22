package com.monsteraltech.skincare.fragments

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.BodyPartActivity
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.map.BodyMapActions
import com.monsteraltech.skincare.body.map.BodyMapScreen
import com.monsteraltech.skincare.body.map.BodyMapViewModel
import com.monsteraltech.skincare.body.map.ZoneActions
import com.monsteraltech.skincare.body.mole.MoleViewerArgs
import com.monsteraltech.skincare.body.placement.BodyPlacementActivity
import com.monsteraltech.skincare.body.presentation.BodyRegionContract
import com.monsteraltech.skincare.body.review.ReviewActivity
import com.monsteraltech.skincare.camera.CameraActivity
import com.monsteraltech.skincare.camera.MoleCaptureContract
import com.monsteraltech.skincare.utils.MedicalDisclaimerHelper
import dagger.hilt.android.AndroidEntryPoint

/** Pestaña «Cuerpo». El aviso médico inicial lo muestra MainActivity. */
@AndroidEntryPoint
class MyBodyFragment : Fragment() {
    private val viewModel: BodyMapViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val actions = BodyMapActions(
            openZone = viewModel::openZone,
            zone = ZoneActions(
                close = viewModel::closeZone,
                openMole = { startActivity(MoleViewerArgs(it).toIntent(requireContext())) },
                placeMole = { startActivity(BodyPlacementActivity.intent(requireContext(), it)) },
                addMole = { region, side ->
                    startActivity(regionIntent(CameraActivity::class.java, region)
                        .putExtra(MoleCaptureContract.EXTRA_BODY_SIDE, side.value))
                },
                search = { startActivity(regionIntent(BodyPartActivity::class.java, it)) },
                showSide = viewModel::showSide,
            ),
            review = { startActivity(Intent(requireContext(), ReviewActivity::class.java)) },
            retry = viewModel::retry,
            showDisclaimer = { MedicalDisclaimerHelper(requireContext()).showInformationalDisclaimer(requireActivity()) },
        )
        return ComposeView(requireContext()).apply {
            id = R.id.body_map
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val openZone by viewModel.openZone.collectAsStateWithLifecycle()
                val side by viewModel.side.collectAsStateWithLifecycle()
                BodyMapScreen(state, openZone, side, actions)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    private fun regionIntent(screen: Class<*>, region: BodyRegionId) =
        Intent(requireContext(), screen).putExtra(BodyRegionContract.EXTRA_REGION_ID, region.value)
}
