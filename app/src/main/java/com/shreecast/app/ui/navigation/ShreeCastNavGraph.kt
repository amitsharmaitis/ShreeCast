package com.shreecast.app.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.shreecast.app.ui.screens.CastingScreen
import com.shreecast.app.ui.screens.ConnectDeviceScreen
import com.shreecast.app.ui.screens.HomeScreen
import com.shreecast.app.ui.screens.PhotoPickerScreen
import com.shreecast.app.ui.screens.RemoteScreen
import com.shreecast.app.ui.screens.SettingsScreen
import com.shreecast.app.ui.screens.VideoPickerScreen
import com.shreecast.app.viewmodel.CastingViewModel
import com.shreecast.app.viewmodel.ConnectDeviceViewModel
import com.shreecast.app.viewmodel.HomeViewModel
import com.shreecast.app.viewmodel.RemoteViewModel
import com.shreecast.app.viewmodel.SettingsViewModel

@Composable
fun ShreeCastNavGraph(
    connectViewModel: ConnectDeviceViewModel,
    homeViewModel: HomeViewModel,
    castingViewModel: CastingViewModel,
    remoteViewModel: RemoteViewModel,
    settingsViewModel: SettingsViewModel,
    onRequestDiscoveryPermission: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val showBottomBar = currentRoute in setOf(
        Screen.Home.route,
        Screen.Remote.route,
        Screen.Settings.route
    )

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = backStackEntry?.destination?.hierarchy?.any { it.route == Screen.Home.route } == true,
                        onClick = {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(Screen.Home.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.Default.Cast, contentDescription = "Home") },
                        label = { Text("Home") }
                    )
                    NavigationBarItem(
                        selected = backStackEntry?.destination?.hierarchy?.any { it.route == Screen.Remote.route } == true,
                        onClick = {
                            navController.navigate(Screen.Remote.route) {
                                popUpTo(Screen.Home.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.Default.SettingsRemote, contentDescription = "Remote") },
                        label = { Text("Remote") }
                    )
                    NavigationBarItem(
                        selected = backStackEntry?.destination?.hierarchy?.any { it.route == Screen.Settings.route } == true,
                        onClick = {
                            navController.navigate(Screen.Settings.route) {
                                popUpTo(Screen.Home.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                        label = { Text("Settings") }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Home.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.ConnectDevice.route) {
                ConnectDeviceScreen(
                    viewModel = connectViewModel,
                    canNavigateBack = navController.previousBackStackEntry != null,
                    onBack = { navController.popBackStack() },
                    onConnectedNavigateHome = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Home.route) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onConnectLater = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Home.route) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onOpenSettings = { navController.navigate(Screen.Settings.route) },
                    onRequestPermission = onRequestDiscoveryPermission
                )
            }

            composable(Screen.Home.route) {
                HomeScreen(
                    viewModel = homeViewModel,
                    onOpenConnectDevice = { navController.navigate(Screen.ConnectDevice.route) },
                    onOpenVideoPickerPreview = { navController.navigate(Screen.VideoPicker.route) },
                    onOpenPhotoPickerPreview = { navController.navigate(Screen.PhotoPicker.route) },
                    onOpenCasting = { navController.navigate(Screen.Casting.route) },
                    onOpenSettings = { navController.navigate(Screen.Settings.route) }
                )
            }

            composable(Screen.VideoPicker.route) {
                VideoPickerScreen(
                    viewModel = homeViewModel,
                    onBack = { navController.popBackStack() },
                    onCastStarted = {
                        navController.navigate(Screen.Casting.route) {
                            popUpTo(Screen.Home.route)
                        }
                    },
                    onRequireDeviceConnection = { navController.navigate(Screen.ConnectDevice.route) }
                )
            }

            composable(Screen.PhotoPicker.route) {
                PhotoPickerScreen(
                    viewModel = homeViewModel,
                    onBack = { navController.popBackStack() },
                    onCastStarted = {
                        navController.navigate(Screen.Casting.route) {
                            popUpTo(Screen.Home.route)
                        }
                    },
                    onRequireDeviceConnection = { navController.navigate(Screen.ConnectDevice.route) }
                )
            }

            composable(Screen.Casting.route) {
                CastingScreen(
                    viewModel = castingViewModel,
                    onBack = { navController.popBackStack() },
                    onStoppedNavigateHome = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Home.route) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(Screen.Remote.route) {
                RemoteScreen(
                    viewModel = remoteViewModel,
                    onBack = { navController.navigate(Screen.Home.route) },
                    onOpenConnectDevice = { navController.navigate(Screen.ConnectDevice.route) }
                )
            }

            composable(Screen.Settings.route) {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    onBack = { navController.popBackStack() },
                    onResetAppDataComplete = {
                        homeViewModel.clearSelectedMedia()
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Home.route) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                )
            }
        }
    }
}
