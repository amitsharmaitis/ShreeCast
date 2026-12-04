package com.shreecast.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.TvOff
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shreecast.app.domain.model.CastError
import com.shreecast.app.ui.components.ShreeOutlinedButton
import com.shreecast.app.ui.components.ShreePrimaryButton
import com.shreecast.app.ui.theme.ShreeError

@Composable
fun ErrorScreen(
    error: CastError,
    onPrimaryAction: () -> Unit,
    onSecondaryAction: () -> Unit = {}
) {
    val icon = when (error) {
        is CastError.WifiDisconnected -> Icons.Default.WifiOff
        is CastError.NoTvFound, is CastError.ConnectionLost, is CastError.UnsupportedTv -> Icons.Default.TvOff
        else -> Icons.Default.ErrorOutline
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(ShreeError.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = error.title,
                tint = ShreeError,
                modifier = Modifier.size(36.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = error.title,
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = error.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(28.dp))
        ShreePrimaryButton(
            text = error.primaryActionLabel,
            onClick = onPrimaryAction,
            modifier = Modifier.fillMaxWidth()
        )

        error.secondaryActionLabel?.let { secondary ->
            Spacer(modifier = Modifier.height(12.dp))
            ShreeOutlinedButton(
                text = secondary,
                onClick = onSecondaryAction,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
