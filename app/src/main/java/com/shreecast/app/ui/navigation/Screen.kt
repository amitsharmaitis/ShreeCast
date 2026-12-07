package com.shreecast.app.ui.navigation

sealed class Screen(val route: String) {
    data object ConnectDevice : Screen("connect_device")
    data object Home : Screen("home")
    data object Remote : Screen("remote")
    data object VideoPicker : Screen("video_picker")
    data object LocalVideoPlayer : Screen("local_video_player")
    data object PhotoPicker : Screen("photo_picker")
    data object Casting : Screen("casting")
    data object Settings : Screen("settings")
    data object OnlineImages : Screen("online_images")
    data object WebCasting : Screen("web_casting")
    data object CameraCast : Screen("camera_cast")
    data object ScreenMirror : Screen("screen_mirror")
}
