package ca.inventorytracker.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

val ChartPalette = listOf(
    Color(0xFF1565C0), Color(0xFF00897B), Color(0xFFEF6C00), Color(0xFF6A1B9A),
    Color(0xFFAD1457), Color(0xFF2E7D32), Color(0xFF4527A0), Color(0xFFC62828),
    Color(0xFF00838F), Color(0xFF4E342E)
)

/** Pie chart for non-negative distributions, with legend and percentages. */
@Composable
fun PieChartCard(title: String, data: Map<String, Long>, formatValue: (Long) -> String) {
    val positive = data.filterValues { it > 0 }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        if (positive.isEmpty()) {
            Text("No data for this period", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return
        }
        val total = positive.values.sum().toDouble()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(150.dp)) {
                var start = -90f
                positive.entries.forEachIndexed { i, (_, v) ->
                    val sweep = (v / total * 360).toFloat()
                    drawArc(
                        color = ChartPalette[i % ChartPalette.size],
                        startAngle = start, sweepAngle = sweep, useCenter = true,
                        size = Size(size.width, size.height)
                    )
                    start += sweep
                }
                drawCircle(color = Color.White.copy(alpha = 0.0f), style = Stroke(1f))
            }
            Spacer(Modifier.width(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                positive.entries.forEachIndexed { i, (label, v) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(ChartPalette[i % ChartPalette.size]))
                        Spacer(Modifier.width(6.dp))
                        val pct = v / total * 100
                        Text("$label — ${formatValue(v)} (${String.format("%.1f", pct)}%)",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

/** Horizontal bar chart that supports negative values (e.g. loss-making products). */
@Composable
fun BarChartCard(title: String, data: Map<String, Long>, formatValue: (Long) -> String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        if (data.isEmpty()) {
            Text("No data for this period", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return
        }
        val maxAbs = data.values.maxOf { kotlin.math.abs(it) }.toDouble().coerceAtLeast(1.0)
        val negativeColor = Color(0xFFC62828)
        data.entries.sortedByDescending { it.value }.forEachIndexed { i, (label, v) ->
            val frac = (kotlin.math.abs(v) / maxAbs).toFloat()
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(104.dp), maxLines = 2)
                Box(Modifier.weight(1f).height(16.dp)) {
                    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                        val midX = if (data.values.any { it < 0 }) size.width * 0.35f else 0f
                        drawLine(
                            color = Color.Gray, start = Offset(midX, 0f), end = Offset(midX, size.height),
                            strokeWidth = 2f
                        )
                        val barW = (size.width - midX) * frac * if (v < 0) (midX / (size.width - midX)) else 1f
                        val w = if (v < 0) midX * frac else (size.width - midX) * frac
                        drawRect(
                            color = if (v < 0) negativeColor else ChartPalette[i % ChartPalette.size],
                            topLeft = Offset(if (v < 0) midX - w else midX, 2f),
                            size = Size(w.coerceAtLeast(2f), size.height - 4f)
                        )
                        @Suppress("UNUSED_VARIABLE") val ignored = barW
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(formatValue(v), style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(86.dp))
            }
        }
    }
}
