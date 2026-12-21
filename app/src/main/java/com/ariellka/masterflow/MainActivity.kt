package com.ariellka.masterflow

import com.ariellka.masterflow.navigation.AppLinks
import com.ariellka.masterflow.ui.DashboardRoute
import com.ariellka.masterflow.ui.DashboardViewModel

import com.ariellka.masterflow.data.preferences.ThemePreferences
import com.ariellka.masterflow.data.preferences.ServerSettings
import com.ariellka.masterflow.data.remote.NetworkClient

import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var preferences: ThemePreferences
    @Inject lateinit var serverSettings: ServerSettings
    private val dashboard: DashboardViewModel by viewModels()
    private var pendingNetworkAction: (() -> Unit)? = null
    private var networkPermissionRequested = false
    private val networkPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pendingNetworkAction
        pendingNetworkAction = null
        if (granted) (action ?: { dashboard.refresh() })()
    }
    private val networkSettings = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val action = pendingNetworkAction
        pendingNetworkAction = null
        if (Build.VERSION.SDK_INT < 37 || ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) action?.invoke()
    }

    private fun requestNetworkAccess(onGranted: () -> Unit) {
        if (Build.VERSION.SDK_INT < 37 || ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) {
            onGranted()
            return
        }
        pendingNetworkAction = onGranted
        if (networkPermissionRequested && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_LOCAL_NETWORK)) {
            networkSettings.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } else {
            networkPermissionRequested = true
            networkPermission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }
    private var incomingLink by mutableStateOf<String?>(null)
    private var incomingLinkVersion by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        incomingLink = intent.dataString

        // CoroutineScope(Dispatchers.IO).launch {
            // suspend
        // }

        setContent {
            val themeMode by preferences.theme.collectAsStateWithLifecycle(initialValue = "system")
            val serverAddress by serverSettings.address.collectAsStateWithLifecycle(initialValue = NetworkClient.BASE_URL)
            DashboardRoute(
                viewModel = dashboard,
                onRequestNetworkAccess = ::requestNetworkAccess,
                serverAddress = serverAddress,
                onServerAddressChanged = { address ->
                    serverSettings.update(address)
                    requestNetworkAccess { dashboard.refresh() }
                },
                initialLink = incomingLink,
                linkVersion = incomingLinkVersion,
                onExit = { finish() },
                initialThemeMode = themeMode,
                onThemeChanged = { mode -> lifecycleScope.launch { preferences.setTheme(mode) } },
                onDarkThemeChanged = { dark ->
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                },
                onShare = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, AppLinks.HOME_LINK)
                    }
                    startActivity(Intent.createChooser(shareIntent, getString(R.string.share_app)))
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val link = intent.dataString ?: return
        incomingLink = link
        incomingLinkVersion++
        Log.d("MasterFlow", "Новая ссылка: ${intent.data}")
    }

    override fun onStart() { super.onStart(); Log.d("MasterFlow", "onStart") }
    override fun onResume() { super.onResume(); Log.d("MasterFlow", "onResume") }
    override fun onPause() { super.onPause(); Log.d("MasterFlow", "onPause") }
    override fun onStop() { super.onStop(); Log.d("MasterFlow", "onStop") }
    override fun onDestroy() { super.onDestroy(); Log.d("MasterFlow", "onDestroy") }
}
