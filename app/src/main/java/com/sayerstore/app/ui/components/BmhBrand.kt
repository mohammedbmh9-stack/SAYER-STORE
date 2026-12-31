package com.sayerstore.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val BmhBlue = Color(0xFF0158A6)
private val BmhOrange = Color(0xFFF15206)

/**
 * Lightweight vector recreation of the BMH flower-and-wordmark identity.
 * It remains crisp at different densities and does not depend on a raster logo.
 */
@Composable
fun BmhBrandLockup(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .background(Color.White, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(48.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val petalWidth = 9.dp.toPx()
            val petalHeight = 19.dp.toPx()
            val top = center.y - 23.dp.toPx()
            repeat(8) { index ->
                rotate(index * 45f, pivot = center) {
                    drawRoundRect(
                        color = BmhOrange,
                        topLeft = Offset(center.x - petalWidth / 2f, top),
                        size = Size(petalWidth, petalHeight),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(petalWidth / 2f)
                    )
                }
            }
            drawCircle(Color.White, radius = 3.dp.toPx(), center = center)
        }
        Column(Modifier.padding(start = 9.dp)) {
            Text(
                "BMH",
                color = BmhBlue,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black
            )
            Text(
                "عالم الولاعات",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
