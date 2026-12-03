package com.shreecast.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shreecast.app.core.permissions.PermissionManager
import com.shreecast.app.ui.navigation.ShreeCastNavGraph
import com.shreecast.app.ui.theme.ShreeCastTheme
import com.shreecast.app.viewmodel.CastingViewModel
import com.shreecast.app.viewmodel.ConnectDeviceViewModel
import com.shreecast.app.viewmodel.HomeViewModel
import com.shreecast.app.viewmodel.RemoteViewModel
import com.shreecast.app.viewmodel.SettingsViewModel

class MainActivity : ComponentActivity() {

    private lateinit var connectViewModel: ConnectDeviceViewModel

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
        enableEdgeToEdge()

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
                container.networkMonitor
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
                container.castManager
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
            ShreeCastTheme(themeMode = settings.themeMode) {
                ShreeCastNavGraph(
                    connectViewModel = connectViewModel,
                    homeViewModel = homeViewModel,
                    castingViewModel = castingViewModel,
                    remoteViewModel = remoteViewModel,
                    settingsViewModel = settingsViewModel,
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
}
