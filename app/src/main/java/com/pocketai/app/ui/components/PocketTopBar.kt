package com.pocketai.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketai.app.device.DeviceMetrics
import com.pocketai.app.inference.InferenceStatus
import com.pocketai.app.ui.theme.ElectricCyan
import com.pocketai.app.ui.theme.HairlineSubtle
import com.pocketai.app.ui.theme.ObsidianBg
import com.pocketai.app.ui.theme.StatusCritical
import com.pocketai.app.ui.theme.StatusOffline
import com.pocketai.app.ui.theme.StatusWarning
import com.pocketai.app.ui.theme.TextPrimary
import com.pocketai.app.ui.theme.TextSecondary
import com.pocketai.app.ui.theme.TextTertiary

@Composable
fun PocketTopBar(
    metrics: DeviceMetrics,
    modifier: Modifier = Modifier,
    inferenceStatus: InferenceStatus = InferenceStatus.Unloaded,
    activeModelDisplayName: String? = null
) {
    val (statusText, dotColor) = when (inferenceStatus) {
        is InferenceStatus.Ready -> "AEGIS Core · Ready" to StatusOffline
        is InferenceStatus.Inferring -> "AEGIS Core · Generating" to ElectricCyan
        is InferenceStatus.Loading -> "AEGIS Core · Loading" to StatusWarning
        is InferenceStatus.Error -> "AEGIS Core · Unavailable" to StatusCritical
        is InferenceStatus.Unloaded, is InferenceStatus.NoModelLoaded -> "AEGIS Core · Offline" to TextTertiary
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ObsidianBg)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PocketLogoMark(size = 24.dp)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = "AEGIS",
                    maxLines = 1,
                    softWrap = false,
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        letterSpacing = 1.4.sp
                    )
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = statusText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Normal
                        )
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = HairlineSubtle)
    }
}

@Composable
fun PocketLogoMark(
    size: androidx.compose.ui.unit.Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val corner = androidx.compose.ui.geometry.CornerRadius(w * 0.22f, h * 0.22f)

        drawRoundRect(
            color = Color(0xFF0A0A0A),
            cornerRadius = corner
        )
        drawRoundRect(
            color = Color(0xFF2A2A2A),
            cornerRadius = corner,
            style = Stroke(width = 1.dp.toPx())
        )

        val sx = w / 108f
        val sy = h / 108f

        val frame = Path().apply {
            moveTo(50f * sx, 24f * sy)
            lineTo(58f * sx, 24f * sy)
            lineTo(82f * sx, 82f * sy)
            lineTo(71f * sx, 82f * sy)
            lineTo(54f * sx, 39f * sy)
            lineTo(37f * sx, 82f * sy)
            lineTo(26f * sx, 82f * sy)
            close()
        }
        drawPath(frame, color = Color.White)

        val crossbar = Path().apply {
            moveTo(42.5f * sx, 59f * sy)
            lineTo(65.5f * sx, 59f * sy)
            lineTo(68.5f * sx, 67f * sy)
            lineTo(39.5f * sx, 67f * sy)
            close()
        }
        drawPath(crossbar, color = Color.White)
    }
}
