package com.shreecast.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.shreecast.app.ui.theme.ShreeSecondaryBlue

@Composable
fun PhoneToTvIllustration(
    modifier: Modifier = Modifier,
    strokeColor: Color = ShreeSecondaryBlue
) {
    Canvas(
        modifier = modifier
            .width(156.dp)
            .height(68.dp)
    ) {
        val strokeWidth = 2.dp.toPx()
        val tvWidth = size.width * 0.44f
        val tvHeight = size.height * 0.72f

        // TV bezel
        drawRoundRect(
            color = strokeColor,
            topLeft = Offset(4f, 6f),
            size = Size(tvWidth, tvHeight),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = Stroke(width = strokeWidth)
        )
        // TV stand
        val standCenterX = 4f + tvWidth / 2f
        val standTopY = 6f + tvHeight
        drawLine(
            color = strokeColor,
            start = Offset(standCenterX, standTopY),
            end = Offset(standCenterX, standTopY + 7.dp.toPx()),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
        drawLine(
            color = strokeColor,
            start = Offset(standCenterX - 16.dp.toPx(), standTopY + 7.dp.toPx()),
            end = Offset(standCenterX + 16.dp.toPx(), standTopY + 7.dp.toPx()),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )

        // Bidirectional arrows between TV and Phone
        val arrowStartX = tvWidth + 14.dp.toPx()
        val arrowEndX = size.width * 0.68f - 10.dp.toPx()
        val topArrowY = size.height * 0.36f
        val bottomArrowY = size.height * 0.56f

        // Right-pointing arrow
        drawLine(
            color = strokeColor,
            start = Offset(arrowStartX, topArrowY),
            end = Offset(arrowEndX, topArrowY),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
        val rightHead = Path().apply {
            moveTo(arrowEndX - 5.dp.toPx(), topArrowY - 4.dp.toPx())
            lineTo(arrowEndX, topArrowY)
            lineTo(arrowEndX - 5.dp.toPx(), topArrowY + 4.dp.toPx())
        }
        drawPath(rightHead, color = strokeColor, style = Stroke(width = strokeWidth, cap = StrokeCap.Round))

        // Left-pointing arrow
        drawLine(
            color = strokeColor,
            start = Offset(arrowEndX, bottomArrowY),
            end = Offset(arrowStartX, bottomArrowY),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
        val leftHead = Path().apply {
            moveTo(arrowStartX + 5.dp.toPx(), bottomArrowY - 4.dp.toPx())
            lineTo(arrowStartX, bottomArrowY)
            lineTo(arrowStartX + 5.dp.toPx(), bottomArrowY + 4.dp.toPx())
        }
        drawPath(leftHead, color = strokeColor, style = Stroke(width = strokeWidth, cap = StrokeCap.Round))

        // Smartphone outline
        val phoneX = size.width * 0.68f
        val phoneW = size.width * 0.25f
        val phoneH = size.height * 0.86f
        drawRoundRect(
            color = strokeColor,
            topLeft = Offset(phoneX, 4f),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
            style = Stroke(width = strokeWidth)
        )
        // Speaker notch
        drawLine(
            color = strokeColor,
            start = Offset(phoneX + phoneW * 0.35f, 11.dp.toPx()),
            end = Offset(phoneX + phoneW * 0.65f, 11.dp.toPx()),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}
