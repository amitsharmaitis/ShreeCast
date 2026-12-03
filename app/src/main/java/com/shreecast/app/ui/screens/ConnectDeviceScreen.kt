package com.shreecast.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shreecast.app.core.permissions.PermissionManager
import com.shreecast.app.domain.model.AppUiState
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.QrScanResult
import com.shreecast.app.domain.model.WifiSecurity
import com.shreecast.app.ui.components.PhoneToTvIllustration
import com.shreecast.app.ui.components.QrScannerDialog
import com.shreecast.app.ui.components.ShreeCard
import com.shreecast.app.ui.components.ShreePrimaryButton
import com.shreecast.app.ui.theme.ShreeAccentTeal
import com.shreecast.app.ui.theme.ShreeSecondaryBlue
import com.shreecast.app.ui.theme.ShreeSubtleBlue
import com.shreecast.app.ui.theme.ShreeWarning
import com.shreecast.app.viewmodel.ConnectDeviceViewModel

@OptIn(ExperimentalMaterial3Api::class)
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

    LaunchedEffect(Unit) {
        viewModel.startScan()
    }

    val selectedDevice = devices.firstOrNull { it.udn == selectedUdn }
    val isConnecting = uiState is AppUiState.Connecting

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    if (canNavigateBack) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                title = {
                    Text(
                        text = "Connect Device",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                },
                actions = {
                    IconButton(onClick = { showHelpDialog = true }) {
                        Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = "Connection help")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PhoneToTvIllustration()
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Connect your TV",
                style = MaterialTheme.typography.headlineMedium,
                color = ShreeSecondaryBlue,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Select your device below and make sure it is connected to the same WiFi network as your phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            networkStatus.troubleshootingHint?.let { hint ->
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ShreeWarning.copy(alpha = 0.14f))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = ShreeWarning,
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(ShreeAccentTeal.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Wifi,
                        contentDescription = null,
                        tint = ShreeAccentTeal,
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
                        Text("Join")
                    }
                    IconButton(
                        onClick = { viewModel.dismissScannedWifi() },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss Wi-Fi QR notice",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            ShreeCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Available Devices (${devices.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { showQrScanner = true },
                                enabled = !isConnecting
                            ) {
                                Icon(
                                    imageVector = Icons.Default.QrCodeScanner,
                                    contentDescription = "Scan QR code",
                                    tint = ShreeSecondaryBlue
                                )
                            }
                            IconButton(
                                onClick = { viewModel.startScan() },
                                enabled = !isScanning && !isConnecting
                            ) {
                                if (isScanning) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = "Rescan devices",
                                        tint = ShreeSecondaryBlue
                                    )
                                }
                            }
                        }
                    }

                    if (isScanning) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = ShreeSecondaryBlue
                        )
                    } else {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    }

                    when {
                        uiState is AppUiState.CheckingPermissions -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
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
                                    onClick = onRequestPermission
                                )
                            }
                        }

                        devices.isEmpty() && !isScanning -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Default.Tv,
                                    contentDescription = null,
                                    modifier = Modifier.size(44.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(onClick = { viewModel.startScan() }) {
                                        Text("Rescan WiFi")
                                    }
                                    TextButton(onClick = { showQrScanner = true }) {
                                        Icon(
                                            imageVector = Icons.Default.QrCodeScanner,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = ShreeAccentTeal
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Scan QR", color = ShreeAccentTeal)
                                    }
                                }
                            }
                        }

                        else -> {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                items(devices, key = { it.udn }) { device ->
                                    DeviceRow(
                                        device = device,
                                        isSelected = device.udn == selectedUdn,
                                        onClick = { viewModel.selectDevice(device) }
                                    )
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (uiState is AppUiState.Error) {
                val err = (uiState as AppUiState.Error).error
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "${err.title}: ${err.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            } else if (qrErrorMessage != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = qrErrorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            ShreePrimaryButton(
                text = if (isConnecting) "Connecting..." else "Continue",
                enabled = selectedDevice != null &&
                    selectedDevice.capabilities.isDlnaCompatible &&
                    !isConnecting,
                onClick = { viewModel.connectSelected(onConnected = { onConnectedNavigateHome() }) },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            TextButton(
                onClick = onConnectLater,
                enabled = !isConnecting
            ) {
                Text(
                    text = "Connect Later",
                    color = ShreeSecondaryBlue,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }

    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            title = { Text("TV Connection Guide") },
            text = {
                Text(
                    "ShreeCast connects over local WiFi using the DLNA/UPnP MediaRenderer standard.\n\n" +
                        "1. Turn on your Smart TV and ensure it is on the same WiFi router as this phone.\n" +
                        "2. Disable any active VPN or Guest WiFi isolation.\n" +
                        "3. Some Smart TVs require enabling DLNA / Content Sharing in TV network settings.\n" +
                        "4. TVs without DLNA renderer support cannot be discovered here."
                )
            },
            confirmButton = {
                TextButton(onClick = { showHelpDialog = false }) {
                    Text("Got it")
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
                        viewModel.pairDirectTvFromQr(result)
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
            // Fall through to Wi-Fi settings if device ROM blocks ACTION_WIFI_ADD_NETWORKS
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
    onClick: () -> Unit
) {
    val bgColor = if (isSelected) ShreeSubtleBlue.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Tv,
                contentDescription = null,
                tint = ShreeSecondaryBlue,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.friendlyName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            val statusSuffix = if (!device.capabilities.isDlnaCompatible) {
                "Unsupported (No AVTransport)"
            } else {
                device.displaySubtitle
            }
            Text(
                text = statusSuffix,
                style = MaterialTheme.typography.bodySmall,
                color = if (device.capabilities.isDlnaCompatible) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                }
            )
        }
        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = ShreeSecondaryBlue,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
