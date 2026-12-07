package com.shreecast.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shreecast.app.core.permissions.PermissionManager
import com.shreecast.app.data.local.ThemeMode
import com.shreecast.app.ui.navigation.ShreeCastNavGraph
import com.shreecast.app.ui.theme.ShreeCastTheme
import com.shreecast.app.viewmodel.CastingViewModel
import com.shreecast.app.viewmodel.ConnectDeviceViewModel
import com.shreecast.app.viewmodel.HomeViewModel
import com.shreecast.app.viewmodel.RemoteViewModel
import com.shreecast.app.viewmodel.SettingsViewModel
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private lateinit var connectViewModel: ConnectDeviceViewModel
    private val pendingNavigationRoute = MutableStateFlow<String?>(null)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (::connectViewModel.isInitialized) {
            connectViewModel.setLocalPermissionGranted(
                PermissionManager.hasLocalDiscoveryPermissions(this)
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        pendingNavigationRoute.value = intent?.getStringExtra(EXTRA_NAVIGATE_ROUTE)

        val container = (application as ShreeCastApplication).container

        connectViewModel = ViewModelProvider(
            this,
            ConnectDeviceViewModel.Factory(
                container.deviceRepository,
                container.discoverDevicesUseCase,
                container.connectDeviceUseCase,
                container.networkMonitor,
                container.dataStoreManager
            )
        )[ConnectDeviceViewModel::class.java]

        val homeViewModel = ViewModelProvider(
            this,
            HomeViewModel.Factory(
                container.deviceRepository,
                container.mediaRepository,
                container.castMediaUseCase,
                container.castManager,
                container.networkMonitor,
                container.dataStoreManager
            )
        )[HomeViewModel::class.java]

        val castingViewModel = ViewModelProvider(
            this,
            CastingViewModel.Factory(
                container.castManager,
                container.stopCastingUseCase
            )
        )[CastingViewModel::class.java]

        val remoteViewModel = ViewModelProvider(
            this,
            RemoteViewModel.Factory(
                container.deviceRepository,
                container.castManager,
                container.smartRemoteController
            )
        )[RemoteViewModel::class.java]

        val settingsViewModel = ViewModelProvider(
            this,
            SettingsViewModel.Factory(
                container.dataStoreManager,
                container.deviceRepository,
                container.castManager
            )
        )[SettingsViewModel::class.java]

        val hasDiscoveryPerm = PermissionManager.hasLocalDiscoveryPermissions(this)
        connectViewModel.setLocalPermissionGranted(hasDiscoveryPerm)
        if (!hasDiscoveryPerm) {
            val perms = PermissionManager.requiredDiscoveryPermissions()
            if (perms.isNotEmpty()) {
                permissionLauncher.launch(perms)
            }
        }

        setContent {
            val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
            val pendingRoute by pendingNavigationRoute.collectAsStateWithLifecycle()
            val useDark = when (settings.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            LaunchedEffect(useDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (useDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (useDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
            }

            ShreeCastTheme(themeMode = settings.themeMode) {
                ShreeCastNavGraph(
                    connectViewModel = connectViewModel,
                    homeViewModel = homeViewModel,
                    castingViewModel = castingViewModel,
                    remoteViewModel = remoteViewModel,
                    settingsViewModel = settingsViewModel,
                    pendingRoute = pendingRoute,
                    onPendingRouteHandled = { pendingNavigationRoute.value = null },
                    onRequestDiscoveryPermission = {
                        val perms = PermissionManager.requiredDiscoveryPermissions()
                        if (perms.isNotEmpty()) {
                            permissionLauncher.launch(perms)
                        } else {
                            connectViewModel.setLocalPermissionGranted(true)
                        }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val route = intent.getStringExtra(EXTRA_NAVIGATE_ROUTE)
        if (!route.isNullOrBlank()) {
            pendingNavigationRoute.value = route
        }
    }

    companion object {
        const val EXTRA_NAVIGATE_ROUTE = "extra_navigate_route"
        const val ROUTE_REMOTE = "remote"
        const val ROUTE_CONNECT = "connect_device"
        const val ROUTE_CASTING = "casting"

        fun createRouteIntent(context: Context, route: String): Intent {
            return Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_NAVIGATE_ROUTE, route)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
        }
    }
}
