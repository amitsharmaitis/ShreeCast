package com.shreecast.app.ui.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.shreecast.app.ui.screens.CameraCastScreen
import com.shreecast.app.ui.screens.CastingScreen
import com.shreecast.app.ui.screens.ConnectDeviceScreen
import com.shreecast.app.ui.screens.HomeScreen
import com.shreecast.app.ui.screens.OnlineImagesScreen
import com.shreecast.app.ui.screens.PhotoPickerScreen
import com.shreecast.app.ui.screens.RemoteScreen
import com.shreecast.app.ui.screens.ScreenMirrorScreen
import com.shreecast.app.ui.screens.SettingsScreen
import com.shreecast.app.ui.screens.VideoPickerScreen
import com.shreecast.app.ui.screens.WebCastingScreen
import com.shreecast.app.ui.theme.BorderSubtle
import com.shreecast.app.ui.theme.SurfaceBlack
import com.shreecast.app.ui.theme.SurfaceNav
import com.shreecast.app.ui.theme.TextMuted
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
    pendingRoute: String? = null,
    onPendingRouteHandled: () -> Unit = {},
    onRequestDiscoveryPermission: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    LaunchedEffect(pendingRoute) {
        val target = pendingRoute?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        navController.navigate(target) {
            popUpTo(Screen.Home.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
        onPendingRouteHandled()
    }

    val showBottomBar = currentRoute in setOf(
        Screen.Home.route,
        Screen.Remote.route,
        Screen.Settings.route
    )

    val navItemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = Color.White,
        selectedTextColor = Color.White,
        indicatorColor = Color.Transparent,
        unselectedIconColor = TextMuted,
        unselectedTextColor = TextMuted
    )

    Scaffold(
        containerColor = SurfaceBlack,
        bottomBar = {
            if (showBottomBar) {
                Column {
                    HorizontalDivider(color = BorderSubtle, thickness = 1.dp)
                    NavigationBar(
                        containerColor = SurfaceNav,
                        tonalElevation = 0.dp
                    ) {
                        NavigationBarItem(
                            selected = backStackEntry?.destination?.hierarchy?.any { it.route == Screen.Remote.route } == true,
                            onClick = {
                                navController.navigate(Screen.Remote.route) {
                                    popUpTo(Screen.Home.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            colors = navItemColors,
                            icon = { Icon(Icons.Default.Smartphone, contentDescription = "TV Remote") },
                            label = { Text("TV Remote") }
                        )
                        NavigationBarItem(
                            selected = backStackEntry?.destination?.hierarchy?.any { it.route == Screen.Home.route } == true,
                            onClick = {
                                navController.navigate(Screen.Home.route) {
                                    popUpTo(Screen.Home.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            colors = navItemColors,
                            icon = { Icon(Icons.Default.GridView, contentDescription = "Apps") },
                            label = { Text("Apps") }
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
                            colors = navItemColors,
                            icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                            label = { Text("Settings") }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Home.route,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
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
                    onOpenRemote = {
                        navController.navigate(Screen.Remote.route) {
                            popUpTo(Screen.Home.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenVideoPickerPreview = { navController.navigate(Screen.VideoPicker.route) },
                    onOpenPhotoPickerPreview = { slideshow ->
                        navController.navigate("${Screen.PhotoPicker.route}?slideshow=$slideshow")
                    },
                    onOpenScreenMirror = { navController.navigate(Screen.ScreenMirror.route) },
                    onOpenCameraCast = { navController.navigate(Screen.CameraCast.route) },
                    onOpenOnlineImages = { navController.navigate(Screen.OnlineImages.route) },
                    onOpenWebCasting = { navController.navigate(Screen.WebCasting.route) },
                    onOpenCasting = { navController.navigate(Screen.Casting.route) },
                    onOpenSettings = {
                        navController.navigate(Screen.Settings.route) {
                            popUpTo(Screen.Home.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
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

            composable(
                route = "${Screen.PhotoPicker.route}?slideshow={slideshow}",
                arguments = listOf(
                    navArgument("slideshow") {
                        type = NavType.BoolType
                        defaultValue = false
                    }
                )
            ) { entry ->
                val slideshow = entry.arguments?.getBoolean("slideshow") ?: false
                PhotoPickerScreen(
                    viewModel = homeViewModel,
                    slideshowMode = slideshow,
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
                    onBackToApps = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Home.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenConnectDevice = { navController.navigate(Screen.ConnectDevice.route) }
                )
            }

            composable(Screen.Settings.route) {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    onBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.Home.route) {
                                launchSingleTop = true
                            }
                        }
                    },
                    onResetAppDataComplete = {
                        homeViewModel.clearSelectedMedia()
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Home.route) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(Screen.OnlineImages.route) {
                OnlineImagesScreen(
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

            composable(Screen.WebCasting.route) {
                WebCastingScreen(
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

            composable(Screen.CameraCast.route) {
                CameraCastScreen(
                    homeViewModel = homeViewModel,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.ScreenMirror.route) {
                ScreenMirrorScreen(
                    homeViewModel = homeViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenConnectDevice = { navController.navigate(Screen.ConnectDevice.route) }
                )
            }
        }
    }
}
