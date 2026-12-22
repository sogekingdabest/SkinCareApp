package com.monsteraltech.skincare
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.activity.viewModels
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import com.monsteraltech.skincare.utils.InsetEdges
import com.monsteraltech.skincare.utils.applySystemBarInsets
import com.monsteraltech.skincare.utils.reserveBottomBar
import dagger.hilt.android.AndroidEntryPoint
import com.monsteraltech.skincare.account.AccountProfileRepository
import com.monsteraltech.skincare.camera.CameraActivity
import com.monsteraltech.skincare.data.SessionManager
import com.monsteraltech.skincare.databinding.ActivityMainBinding
import com.monsteraltech.skincare.fragments.AccountFragment
import com.monsteraltech.skincare.fragments.MyBodyFragment
import com.monsteraltech.skincare.login.LoginActivity
import com.monsteraltech.skincare.utils.MedicalDisclaimerHelper
import com.monsteraltech.skincare.utils.ThemeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import javax.inject.Inject
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()
    @Inject
    lateinit var userProfileManager: AccountProfileRepository
    private lateinit var themeManager: ThemeManager
    private lateinit var sessionManager: SessionManager
    private lateinit var disclaimerHelper: MedicalDisclaimerHelper
    private var isLoggingOut = false
    private var selectedTab = R.id.navigation_my_body
    // Solo intercepta el gesto fuera de "Mi cuerpo": en la pestaña inicial el sistema
    // gestiona el back predictivo (animación de vuelta al inicio).
    private val returnToBodyTabCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            binding.navigation.selectedItemId = R.id.navigation_my_body
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val startTime = System.currentTimeMillis()
        Log.d("MainActivity", "Iniciando MainActivity con optimizaciones")
        initializeManagers()
        binding = ActivityMainBinding.inflate(layoutInflater)
        enableEdgeToEdge()
        setContentView(binding.root)
        // La barra de estado la reserva cada fragment, para que su fondo se dibuje detrás.
        // El contenedor ocupa la pantalla entera y pasa a cada pestaña, como inset inferior, lo
        // que tapa la barra; su contenido termina por encima de ella.
        binding.fragmentContainer.reserveBottomBar(binding.navigation)
        // Sustituye el padding automático de BottomNavigationView, que no cuenta los recortes laterales.
        binding.navigation.applySystemBarInsets(padding = InsetEdges(left = true, right = true, bottom = true))
        lifecycleScope.launch {
            try {
                themeManager.applyThemeFromUserSettings()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.w("MainActivity", "Error al aplicar tema: ${e.message}")
            }
        }
        if (!OpenCVLoader.initLocal()) {
            Log.d("OpenCV", "Unable to load OpenCV!")
        } else {
            Log.d("OpenCV", "OpenCV loaded successfully")
        }
        binding.navigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.navigation_my_body -> {
                    openTab(R.id.navigation_my_body)
                    true
                }
                R.id.camera_capture_button -> {
                    val intent = Intent(this, CameraActivity::class.java)
                    startActivity(intent)
                    false
                }
                R.id.navigation_account -> {
                    openTab(R.id.navigation_account)
                    true
                }
                else -> false
            }
        }
        selectedTab = savedInstanceState?.getInt("selectedTab", R.id.navigation_my_body)
            ?: R.id.navigation_my_body
        binding.navigation.selectedItemId = selectedTab
        openTab(selectedTab)
        onBackPressedDispatcher.addCallback(this, returnToBodyTabCallback)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.isLoggingOut.collect { loading ->
                        isLoggingOut = loading
                        binding.logoutLoadingOverlay.visibility = if (loading) View.VISIBLE else View.GONE
                        binding.navigation.isEnabled = !loading
                        invalidateOptionsMenu()
                    }
                }
                launch { viewModel.requiresLogin.collect { if (it) navigateToLogin() } }
            }
        }
        val elapsedTime = System.currentTimeMillis() - startTime
        Log.d("MainActivity", "MainActivity inicializada en ${elapsedTime}ms")

        disclaimerHelper.showInitialDisclaimerIfNeeded(this) {
            checkPreloadedData()
        }
    }
    private fun openTab(itemId: Int) {
        if (supportFragmentManager.isStateSaved) return
        val tag = if (itemId == R.id.navigation_account) "account" else "my_body"
        val selected = supportFragmentManager.findFragmentByTag(tag)
            ?: if (tag == "account") AccountFragment() else MyBodyFragment()
        supportFragmentManager.beginTransaction().apply {
            setReorderingAllowed(true)
            supportFragmentManager.fragments.filter { it !== selected }.forEach {
                hide(it)
                setMaxLifecycle(it, Lifecycle.State.STARTED)
            }
            if (!selected.isAdded) add(R.id.fragment_container, selected, tag) else show(selected)
            setMaxLifecycle(selected, Lifecycle.State.RESUMED)
            setPrimaryNavigationFragment(selected)
        }.commitNow()
        selectedTab = itemId
        // En horizontal los recortes dejan franjas a los lados: siguen el fondo de la pestaña.
        binding.fragmentContainer.setBackgroundResource(if (tag == "my_body") R.color.map_field else 0)
        returnToBodyTabCallback.isEnabled = itemId != R.id.navigation_my_body
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("selectedTab", selectedTab)
        super.onSaveInstanceState(outState)
    }

    private fun initializeManagers() {
        try {
            themeManager = ThemeManager.getInstance()
            themeManager.initialize(userProfileManager)
            sessionManager = SessionManager.getInstance(this)
            disclaimerHelper = MedicalDisclaimerHelper(this)
            Log.d("MainActivity", "Managers inicializados correctamente")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.e("MainActivity", "Error al inicializar managers: ${e.message}", e)
        }
    }
    private fun checkPreloadedData() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val cacheStats = sessionManager.getCacheStats()
                Log.d("MainActivity", "Cache stats al iniciar: $cacheStats")
                if (cacheStats["cached_data_exists"] == true) {
                    Log.d("MainActivity", "Datos de sesión precargados disponibles")
                    preloadAdditionalUserData()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.w("MainActivity", "Error al verificar datos precargados: ${e.message}")
            }
        }
    }
    private suspend fun preloadAdditionalUserData() {
        try {
            Log.d("MainActivity", "Precargando datos adicionales de usuario")
            withContext(Dispatchers.Main) {
                Log.d("MainActivity", "Datos adicionales precargados exitosamente")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.w("MainActivity", "Error al precargar datos adicionales: ${e.message}")
        }
    }
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }
    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_logout)?.isEnabled = !isLoggingOut
        return super.onPrepareOptionsMenu(menu)
    }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_logout -> {
                if (!isLoggingOut) showLogoutConfirmationDialog()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }
    private fun showLogoutConfirmationDialog() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.account_logout))
            .setMessage(getString(R.string.account_logout_confirm))
            .setPositiveButton(getString(R.string.account_logout_confirm_button)) { _, _ ->
                logoutWithProgress()
            }
            .setNegativeButton(getString(R.string.account_logout_cancel), null)
            .show()
    }
    fun logoutWithProgress() = viewModel.logout()

    private fun navigateToLogin() {
        val intent = Intent(this, LoginActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
}
