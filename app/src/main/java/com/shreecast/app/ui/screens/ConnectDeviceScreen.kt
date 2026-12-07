package com.shreecast.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shreecast.app.core.permissions.PermissionManager
import com.shreecast.app.domain.model.AppUiState
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.QrScanResult
import com.shreecast.app.domain.model.WifiSecurity
import com.shreecast.app.ui.components.QrScannerDialog
import com.shreecast.app.ui.components.ShreeCard
import com.shreecast.app.ui.components.ShreePrimaryButton
import com.shreecast.app.ui.theme.BorderSubtle
import com.shreecast.app.ui.theme.ConnectPink
import com.shreecast.app.ui.theme.IconAmber
import com.shreecast.app.ui.theme.StatusGreen
import com.shreecast.app.ui.theme.SurfaceCard
import com.shreecast.app.ui.theme.SurfaceElevated
import com.shreecast.app.viewmodel.ConnectDeviceViewModel

@Composable
fun ConnectDeviceScreen(
    viewModel: ConnectDeviceViewModel,
    canNavigateBack: Boolean,
    onBack: () -> Unit,
    onConnectedNavigateHome: () -> Unit,
    onConnectLater: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestPermission: () -> Unit
) {
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val selectedUdn by viewModel.selectedUdn.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val networkStatus by viewModel.networkStatus.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scannedWifi by viewModel.scannedWifi.collectAsStateWithLifecycle()
    val qrErrorMessage by viewModel.qrErrorMessage.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var showHelpDialog by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var showIpDialog by remember { mutableStateOf(false) }
    var manualIp by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.startScan()
    }

    val isConnecting = uiState is AppUiState.Connecting
    val spinTransition = rememberInfiniteTransition(label = "refresh_spin")
    val spinAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "refresh_angle"
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            // Top Action Bar matching Connect design reference
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (canNavigateBack) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = ConnectPink
                            )
                        }
                    }
                    IconButton(
                        onClick = { viewModel.startScan() },
                        enabled = !isScanning && !isConnecting,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh devices",
                            tint = ConnectPink,
                            modifier = Modifier
                                .size(24.dp)
                                .rotate(if (isScanning) spinAngle else 0f)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = { showQrScanner = true },
                        enabled = !isConnecting,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = "Scan QR code",
                            tint = ConnectPink,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = { showHelpDialog = true },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Connection guide",
                            tint = ConnectPink,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = ConnectPink,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Page Heading
            Text(
                text = "Connect",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )

            networkStatus.troubleshootingHint?.let { hint ->
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(IconAmber.copy(alpha = 0.14f))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = IconAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            scannedWifi?.let { wifi ->
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StatusGreen.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Wifi,
                        contentDescription = null,
                        tint = StatusGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Wi-Fi QR Ready: ${wifi.ssid}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (wifi.password.isNotEmpty()) {
                                "Security: ${wifi.security.name} · Password copied"
                            } else {
                                "Open network (${wifi.security.name})"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { launchWifiQrConnect(context, wifi) }) {
                        Text("Join", color = ConnectPink)
                    }
                    IconButton(
                        onClick = { viewModel.dismissScannedWifi() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss Wi-Fi QR notice",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Device List Container matching reference card (rounded-lg bg-surface-card border-subtle)
            ShreeCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                containerColor = MaterialTheme.colorScheme.surface,
                cornerRadius = 20.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (isScanning || isConnecting) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = ConnectPink,
                            trackColor = SurfaceElevated
                        )
                    }

                    when {
                        uiState is AppUiState.CheckingPermissions -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Local Network Access Needed",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "ShreeCast needs local WiFi permission to discover DLNA TVs on your network.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                ShreePrimaryButton(
                                    text = "Grant Permission",
                                    containerColor = ConnectPink,
                                    onClick = onRequestPermission
                                )
                            }
                        }

                        devices.isEmpty() && !isScanning -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tv,
                                    contentDescription = null,
                                    modifier = Modifier.size(44.dp),
                                    tint = ConnectPink
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "No TV Found",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Make sure your TV is switched on and connected to the same WiFi network.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(onClick = { viewModel.startScan() }) {
                                        Text("Rescan WiFi", color = ConnectPink)
                                    }
                                    TextButton(onClick = { showQrScanner = true }) {
                                        Icon(
                                            imageVector = Icons.Default.QrCodeScanner,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = StatusGreen
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Scan QR", color = StatusGreen)
                                    }
                                }
                            }
                        }

                        devices.isEmpty() && isScanning -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tv,
                                    contentDescription = null,
                                    modifier = Modifier.size(40.dp),
                                    tint = ConnectPink
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Scanning for TVs...",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Searching your local WiFi network for compatible DLNA renderers.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        else -> {
                            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                                itemsIndexed(devices, key = { _, item -> item.udn }) { index, device ->
                                    if (index > 0) {
                                        HorizontalDivider(color = BorderSubtle)
                                    }
                                    DeviceRow(
                                        device = device,
                                        isSelected = device.udn == selectedUdn,
                                        enabled = !isConnecting,
                                        onClick = {
                                            viewModel.selectDevice(device)
                                            if (device.capabilities.isDlnaCompatible) {
                                                viewModel.connectSelected {
                                                    onConnectedNavigateHome()
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (uiState is AppUiState.Error) {
                val err = (uiState as AppUiState.Error).error
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "${err.title}: ${err.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (qrErrorMessage != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = qrErrorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            if (isConnecting) {
                Text(
                    text = "Connecting to TV...",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { showIpDialog = true },
                    enabled = !isConnecting
                ) {
                    Text(
                        text = "Connect by IP",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                TextButton(
                    onClick = onConnectLater,
                    enabled = !isConnecting
                ) {
                    Text(
                        text = "Connect Later",
                        color = ConnectPink,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }

    if (showIpDialog) {
        AlertDialog(
            onDismissRequest = { showIpDialog = false },
            containerColor = SurfaceCard,
            title = { Text("Connect TV by IP") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your Smart TV's local Wi-Fi IP address if multicast discovery is filtered by your router.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = manualIp,
                        onValueChange = { manualIp = it },
                        singleLine = true,
                        placeholder = { Text("192.168.1.50") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Done
                        ),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                            onDone = {
                                showIpDialog = false
                                viewModel.connectByIpAddress(manualIp) {
                                    onConnectedNavigateHome()
                                }
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showIpDialog = false
                        viewModel.connectByIpAddress(manualIp) {
                            onConnectedNavigateHome()
                        }
                    }
                ) {
                    Text("Connect", color = ConnectPink)
                }
            },
            dismissButton = {
                TextButton(onClick = { showIpDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            containerColor = SurfaceCard,
            title = { Text("TV Connection Guide") },
            text = {
                Text(
                    "ShreeCast connects over local WiFi using the DLNA/UPnP MediaRenderer standard.\n\n" +
                        "1. Turn on your Smart TV and ensure it is on the same WiFi router as this phone.\n" +
                        "2. Disable any active VPN or Guest WiFi isolation.\n" +
                        "3. Some Smart TVs require enabling DLNA / Content Sharing in TV network settings.\n" +
                        "4. You can tap the QR icon or 'Connect by IP' to pair directly."
                )
            },
            confirmButton = {
                TextButton(onClick = { showHelpDialog = false }) {
                    Text("Got it", color = ConnectPink)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showHelpDialog = false
                    onOpenSettings()
                }) {
                    Text("Settings")
                }
            }
        )
    }

    if (showQrScanner) {
        QrScannerDialog(
            onDismiss = { showQrScanner = false },
            onDecoded = { result ->
                showQrScanner = false
                when (result) {
                    is QrScanResult.WifiConfig -> {
                        viewModel.onQrWifiScanned(result)
                        launchWifiQrConnect(context, result)
                    }
                    is QrScanResult.TvPairing -> {
                        viewModel.pairDirectTvFromQr(result) {
                            onConnectedNavigateHome()
                        }
                    }
                    is QrScanResult.Invalid -> Unit
                }
            }
        )
    }
}

private fun launchWifiQrConnect(
    context: Context,
    wifi: QrScanResult.WifiConfig
) {
    if (wifi.password.isNotEmpty()) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Wi-Fi Password", wifi.password))
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifi.security != WifiSecurity.WEP) {
        try {
            val builder = WifiNetworkSuggestion.Builder()
                .setSsid(wifi.ssid)
                .setIsHiddenSsid(wifi.hidden)
            if (wifi.security == WifiSecurity.WPA && wifi.password.isNotEmpty()) {
                builder.setWpa2Passphrase(wifi.password)
            }
            val intent = Intent(Settings.ACTION_WIFI_ADD_NETWORKS).apply {
                putParcelableArrayListExtra(
                    Settings.EXTRA_WIFI_NETWORK_LIST,
                    arrayListOf(builder.build())
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return
        } catch (_: Exception) {
        }
    }

    try {
        context.startActivity(PermissionManager.createWifiSettingsIntent())
    } catch (_: Exception) {
    }
}

@Composable
private fun DeviceRow(
    device: CastDevice,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val bgColor = if (isSelected) SurfaceElevated else MaterialTheme.colorScheme.surface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = Icons.Default.Tv,
                contentDescription = null,
                tint = ConnectPink,
                modifier = Modifier.size(30.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.friendlyName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val subtitle = if (!device.capabilities.isDlnaCompatible) {
                    "Unsupported (No AVTransport service)"
                } else {
                    device.displaySubtitle
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    color = if (device.capabilities.isDlnaCompatible) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            }
        }
        if (isSelected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = ConnectPink,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
