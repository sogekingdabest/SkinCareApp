package com.monsteraltech.skincare.body.mole.dialog

import android.content.res.Configuration
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.setFragmentResult
import androidx.fragment.app.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.mole.MoleListViewModel
import dagger.hilt.android.AndroidEntryPoint

/** Elige en qué lunar se guarda una foto. Ocupa toda la pantalla: con letra grande, un recuadro no daba para la lista. */
@AndroidEntryPoint
class MoleSelectorDialog : DialogFragment() {
    /** El lunar elegido y la nota que ya tiene. */
    class Choice(val moleId: String, val description: String)

    private val viewModel: MoleListViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.Theme_SkinCare_TFM)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val actions = MoleSelectorActions(
            search = viewModel::search,
            choose = { finishWith(Choice(it.id, it.description)) },
            createNew = { finishWith(null) },
            loadMore = viewModel::loadMore, retry = viewModel::retry, leave = ::dismiss,
        )
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                MoleSelectorScreen(state, viewModel.query, actions)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.start(selector = true)
        val window = dialog?.window ?: return
        WindowCompat.enableEdgeToEdge(window)
        // Hasta Android 10, el teclado solo se mide si la ventana pide encoger.
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
    }

    private fun finishWith(choice: Choice?) {
        setFragmentResult(RESULT, Bundle().apply {
            putString(MOLE_ID, choice?.moleId)
            putString(DESCRIPTION, choice?.description)
        })
        dismiss()
    }

    companion object {
        const val TAG = "MoleSelectorDialog"
        private const val RESULT = "mole_selector"
        private const val MOLE_ID = "mole_id"
        private const val DESCRIPTION = "description"

        /**
         * Recibe la elección; null es guardar en un lunar nuevo. Hay que llamarla al crear la pantalla:
         * así llega también si se ha recreado, al girar el móvil, con el selector abierto.
         */
        fun listen(activity: FragmentActivity, onChosen: (Choice?) -> Unit) =
            activity.supportFragmentManager.setFragmentResultListener(RESULT, activity) { _, result ->
                onChosen(result.getString(MOLE_ID)?.let { Choice(it, result.getString(DESCRIPTION).orEmpty()) })
            }
    }
}
