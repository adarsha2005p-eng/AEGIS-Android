package com.pocketai.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketai.app.device.DeviceMetrics
import com.pocketai.app.ui.theme.CardNavy
import com.pocketai.app.ui.theme.CyberCyan
import com.pocketai.app.ui.theme.StatusCritical
import com.pocketai.app.ui.theme.StatusWarning

@Composable
fun DeviceResourcePill(
    metrics: DeviceMetrics,
    modifier: Modifier = Modifier
) {
    val ramColor = when {
        metrics.ramUsagePercent > 88 -> StatusCritical
        metrics.ramUsagePercent > 75 -> StatusWarning
        else -> CyberCyan
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(CardNavy.copy(alpha = 0.85f))
            .border(1.dp, ramColor.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Memory,
                contentDescription = "RAM Usage",
                tint = ramColor,
                modifier = Modifier.size(13.dp)
            )

            Text(
                text = "${metrics.availableRamMb}M",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = ramColor
                )
            )

            // Small indicator for 4GB target device
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(ramColor)
            )

            Text(
                text = "${metrics.ramUsagePercent}%",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = ramColor
                )
            )
        }
    }
}
