package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Ticket
import com.example.data.model.TicketStatus
import java.text.SimpleDateFormat
import java.util.*

enum class ChartFilterMode(val label: String) {
    AMBOS("Ambos"),
    FINALIZADOS("Finalizados"),
    TEMPO_MEDIO("Tempo Médio")
}

@Composable
fun MonthlyPerformanceCollapsibleSection(
    tickets: List<Ticket>,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(true) }
    var filterMode by remember { mutableStateOf(ChartFilterMode.AMBOS) }

    // Last 5 months data calculation (matching Jul, Ago, Set, Out, Nov in mockup)
    val monthsData = remember(tickets) {
        val list = mutableListOf<MonthMetric>()
        val cal = Calendar.getInstance()
        val sdfShort = SimpleDateFormat("MMM", Locale("pt", "BR"))
        val sdfYearMonth = SimpleDateFormat("yyyy-MM", Locale.getDefault())

        for (i in 4 downTo 0) {
            val c = Calendar.getInstance().apply { add(Calendar.MONTH, -i) }
            val ym = sdfYearMonth.format(c.time)
            val label = sdfShort.format(c.time).replaceFirstChar { it.uppercase() }.replace(".", "")

            val monthTickets = tickets.filter {
                val tCal = Calendar.getInstance().apply { timeInMillis = it.createdAt }
                sdfYearMonth.format(tCal.time) == ym
            }

            val completedTickets = monthTickets.filter { it.status == TicketStatus.CONCLUIDO }
            val countCompleted = completedTickets.size
            val avgMinutes = if (completedTickets.isNotEmpty()) {
                (completedTickets.sumOf { it.workedSeconds } / 60.0 / completedTickets.size).toInt()
            } else 0

            list.add(MonthMetric(label, countCompleted, avgMinutes))
        }
        list
    }

    val maxCompleted = (monthsData.maxOfOrNull { it.completedCount } ?: 1).coerceAtLeast(5)
    val maxAvgMinutes = (monthsData.maxOfOrNull { it.avgMinutes } ?: 1).coerceAtLeast(30)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Collapsible Header Row (with blue bar icon and chevron)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { isExpanded = !isExpanded }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .background(Color(0xFF0284C7), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Métricas Mensais de Atendimento",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color(0xFF0F172A)
                )
            }

            IconButton(
                onClick = { isExpanded = !isExpanded },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Recolher" else "Expandir",
                    tint = Color(0xFF0F172A)
                )
            }
        }

        AnimatedVisibility(visible = isExpanded) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0)),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    // Header inside card: Title + Pill filters
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .background(Color(0xFFE0F2FE), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color(0xFF0284C7),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Produtividade Mensal",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = Color(0xFF0F172A)
                                )
                                Text(
                                    text = "Chamados Finalizados & Tempo Médio",
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Pill Filters Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ChartFilterMode.values().forEach { mode ->
                            val isSelected = filterMode == mode
                            Box(
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) Color(0xFFE0F2FE) else Color.White)
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) Color(0xFFBAE6FD) else Color(0xFFE2E8F0),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { filterMode = mode }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = mode.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color(0xFF0369A1) else Color(0xFF64748B)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // BARS CANVAS
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val availableWidth = size.width
                            val slotWidth = availableWidth / monthsData.size
                            val groupWidth = slotWidth * 0.55f

                            val singleBarWidth = when (filterMode) {
                                ChartFilterMode.AMBOS -> groupWidth / 2.3f
                                else -> groupWidth * 0.65f
                            }
                            val barGap = 4f

                            monthsData.forEachIndexed { index, item ->
                                val slotCenterX = index * slotWidth + slotWidth / 2f

                                val heightCompleted = if (maxCompleted > 0) {
                                    (item.completedCount.toFloat() / maxCompleted) * (size.height - 20f)
                                } else 0f

                                val heightTime = if (maxAvgMinutes > 0) {
                                    (item.avgMinutes.toFloat() / maxAvgMinutes) * (size.height - 20f)
                                } else 0f

                                when (filterMode) {
                                    ChartFilterMode.AMBOS -> {
                                        // Left Bar: Cyan / Blue (Completed)
                                        val x1 = slotCenterX - singleBarWidth - (barGap / 2f)
                                        val y1 = size.height - heightCompleted.coerceAtLeast(8f)

                                        if (item.completedCount > 0) {
                                            drawRoundRect(
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(Color(0xFF00A6FB), Color(0xFF0077B6))
                                                ),
                                                topLeft = Offset(x1, y1),
                                                size = Size(singleBarWidth, heightCompleted.coerceAtLeast(8f)),
                                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                            )
                                        }

                                        // Right Bar: Blue-Violet gradient (Average Time)
                                        val x2 = slotCenterX + (barGap / 2f)
                                        val y2 = size.height - heightTime.coerceAtLeast(8f)

                                        if (item.avgMinutes > 0) {
                                            drawRoundRect(
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(Color(0xFF93C5FD), Color(0xFF6366F1))
                                                ),
                                                topLeft = Offset(x2, y2),
                                                size = Size(singleBarWidth, heightTime.coerceAtLeast(8f)),
                                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                            )
                                        }
                                    }
                                    ChartFilterMode.FINALIZADOS -> {
                                        val x = slotCenterX - (singleBarWidth / 2f)
                                        val y = size.height - heightCompleted.coerceAtLeast(8f)
                                        if (item.completedCount > 0) {
                                            drawRoundRect(
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(Color(0xFF00A6FB), Color(0xFF0077B6))
                                                ),
                                                topLeft = Offset(x, y),
                                                size = Size(singleBarWidth, heightCompleted.coerceAtLeast(8f)),
                                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                            )
                                        }
                                    }
                                    ChartFilterMode.TEMPO_MEDIO -> {
                                        val x = slotCenterX - (singleBarWidth / 2f)
                                        val y = size.height - heightTime.coerceAtLeast(8f)
                                        if (item.avgMinutes > 0) {
                                            drawRoundRect(
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(Color(0xFF93C5FD), Color(0xFF6366F1))
                                                ),
                                                topLeft = Offset(x, y),
                                                size = Size(singleBarWidth, heightTime.coerceAtLeast(8f)),
                                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Month Labels
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        monthsData.forEach { m ->
                            Text(
                                text = m.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF64748B)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Legend Row (Dots + Labels)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(Color(0xFF0284C7), RoundedCornerShape(2.dp))
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Total Finalizados (qtd)", fontSize = 11.sp, color = Color(0xFF334155))

                        Spacer(modifier = Modifier.width(18.dp))

                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(Color(0xFF6366F1), RoundedCornerShape(2.dp))
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tempo Médio (minutos)", fontSize = 11.sp, color = Color(0xFF334155))
                    }
                }
            }
        }
    }
}

data class MonthMetric(
    val label: String,
    val completedCount: Int,
    val avgMinutes: Int
)
