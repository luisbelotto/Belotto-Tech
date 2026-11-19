package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Ticket
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanAccent
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun MonthlyPerformanceChart(
    tickets: List<Ticket>,
    modifier: Modifier = Modifier
) {
    // Group completed and total tickets by last 6 months
    val calendar = Calendar.getInstance()
    val monthLabels = mutableListOf<String>()
    val monthCounts = mutableListOf<Int>()
    val monthRevenues = mutableListOf<Double>()

    val sdf = SimpleDateFormat("MMM", Locale("pt", "BR"))

    for (i in 5 downTo 0) {
        val cal = Calendar.getInstance()
        cal.add(Calendar.MONTH, -i)
        val monthYearStr = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(cal.time)
        val label = sdf.format(cal.time).replaceFirstChar { it.uppercase() }
        monthLabels.add(label)

        val monthTickets = tickets.filter {
            val tCal = Calendar.getInstance().apply { timeInMillis = it.createdAt }
            val tMonthYear = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(tCal.time)
            tMonthYear == monthYearStr
        }
        monthCounts.add(monthTickets.size)
        monthRevenues.add(monthTickets.sumOf { it.totalAmount })
    }

    val maxCount = (monthCounts.maxOrNull() ?: 1).coerceAtLeast(4)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Volume de Chamados (Últimos 6 meses)",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Total: ${tickets.size}",
                style = MaterialTheme.typography.labelLarge,
                color = BelottoBluePrimary
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val barWidth = size.width / (monthLabels.size * 2f)
                val spacing = size.width / monthLabels.size

                // Draw background grid lines
                val gridLines = 4
                for (j in 0..gridLines) {
                    val y = size.height * (1f - j.toFloat() / gridLines)
                    drawLine(
                        color = Color(0xFFE2E8F0),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                }

                // Draw bars
                monthCounts.forEachIndexed { index, count ->
                    val x = index * spacing + (spacing - barWidth) / 2f
                    val barHeight = if (maxCount > 0) (count.toFloat() / maxCount) * (size.height - 20f) else 0f
                    val y = size.height - barHeight

                    // Gradient bar
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(BelottoCyanAccent, BelottoBluePrimary)
                        ),
                        topLeft = Offset(x, y),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(8f, 8f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Month labels row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            monthLabels.forEachIndexed { idx, label ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        color = Color(0xFF64748B)
                    )
                    Text(
                        text = "${monthCounts[idx]}",
                        fontSize = 11.sp,
                        color = BelottoBluePrimary
                    )
                }
            }
        }
    }
}
