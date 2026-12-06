package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Ticket
import com.example.data.model.TicketStatus
import com.example.ui.theme.BelottoBlueDark
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import java.text.NumberFormat
import java.util.Locale

data class BranchStat(
    val branchName: String,
    val count: Int,
    val completedCount: Int,
    val totalSeconds: Long,
    val totalRevenue: Double,
    val percentage: Float,
    val colorHex: Long
)

private val BRANCH_PALETTE: List<Long> = listOf(
    0xFF0077B6L,
    0xFF0D9488L,
    0xFF0284C7L,
    0xFF6366F1L,
    0xFFD97706L,
    0xFF10B981L,
    0xFF7C3AEDL,
    0xFFEC4899L,
    0xFFEA580CL,
    0xFF0891B2L
)

private const val UNSPECIFIED_BRANCH_LABEL = "Sem filial"

fun aggregateTicketsByBranch(tickets: List<Ticket>): List<BranchStat> {
    if (tickets.isEmpty()) return emptyList()
    val hasAnyBranch = tickets.any { it.clientBranch.trim().isNotBlank() }
    if (!hasAnyBranch) return emptyList()

    val totalCount = tickets.size.toFloat()
    val grouped = tickets.groupBy { ticket ->
        ticket.clientBranch.trim().ifBlank { UNSPECIFIED_BRANCH_LABEL }
    }

    val sortedEntries = grouped.entries.sortedWith(
        compareBy<Map.Entry<String, List<Ticket>>> { it.key == UNSPECIFIED_BRANCH_LABEL }
            .thenByDescending { it.value.size }
            .thenByDescending { entry -> entry.value.sumOf { it.totalAmount } }
            .thenBy { it.key.lowercase(Locale("pt", "BR")) }
    )

    return sortedEntries.mapIndexed { index, (branchName, branchTickets) ->
        val count = branchTickets.size
        val completedCount = branchTickets.count { it.status == TicketStatus.CONCLUIDO }
        val totalSeconds = branchTickets.sumOf { it.workedSeconds }
        val totalRevenue = branchTickets.sumOf { it.totalAmount }
        val percentage = (count.toFloat() / totalCount) * 100f
        val colorHex = if (branchName == UNSPECIFIED_BRANCH_LABEL) {
            0xFF94A3B8L
        } else {
            BRANCH_PALETTE[index % BRANCH_PALETTE.size]
        }

        BranchStat(
            branchName = branchName,
            count = count,
            completedCount = completedCount,
            totalSeconds = totalSeconds,
            totalRevenue = totalRevenue,
            percentage = percentage,
            colorHex = colorHex
        )
    }
}

private fun formatBranchDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return "${hours}h ${minutes}m"
}

@Composable
fun BranchAttendanceChartCard(
    tickets: List<Ticket>,
    includeValues: Boolean = true,
    modifier: Modifier = Modifier
) {
    val stats = remember(tickets) { aggregateTicketsByBranch(tickets) }
    if (stats.isEmpty()) return

    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    var selectedMetric by remember { mutableStateOf(ProblemChartMetric.COUNT) }
    val activeMetric = if (!includeValues && selectedMetric == ProblemChartMetric.REVENUE) {
        ProblemChartMetric.COUNT
    } else {
        selectedMetric
    }
    val availableMetrics = remember(includeValues) {
        if (includeValues) ProblemChartMetric.values().toList()
        else listOf(ProblemChartMetric.COUNT, ProblemChartMetric.HOURS)
    }
    val namedBranchesCount = remember(stats) {
        stats.count { it.branchName != UNSPECIFIED_BRANCH_LABEL }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_overview_branch_chart"),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(BelottoCyanLight, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Place,
                            contentDescription = null,
                            tint = BelottoBluePrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Atendimentos por Filial",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = "$namedBranchesCount filial(is) • ${tickets.size} chamado(s)",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                }
            }

            // Donut + Legend distribution
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isWide = maxWidth >= 420.dp
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        BranchDonutChartCanvas(
                            stats = stats,
                            totalTickets = tickets.size,
                            modifier = Modifier.size(138.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BranchLegendList(stats = stats)
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BranchDonutChartCanvas(
                            stats = stats,
                            totalTickets = tickets.size,
                            modifier = Modifier.size(142.dp)
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BranchLegendList(stats = stats)
                        }
                    }
                }
            }

            HorizontalDivider(color = Color(0xFFF1F5F9))

            // Metric switcher + horizontal comparison bars
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                availableMetrics.forEach { metric ->
                    val isSelected = activeMetric == metric
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedMetric = metric },
                        modifier = Modifier.testTag("branch_metric_chip_${metric.name}"),
                        label = {
                            Text(
                                text = metric.label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BelottoCyanLight,
                            selectedLabelColor = BelottoBluePrimary
                        )
                    )
                }
            }

            val maxMetricValue = remember(stats, activeMetric) {
                when (activeMetric) {
                    ProblemChartMetric.COUNT -> stats.maxOfOrNull { it.count.toDouble() } ?: 1.0
                    ProblemChartMetric.HOURS -> stats.maxOfOrNull { it.totalSeconds.toDouble() } ?: 1.0
                    ProblemChartMetric.REVENUE -> stats.maxOfOrNull { it.totalRevenue } ?: 1.0
                }.coerceAtLeast(0.01)
            }

            val sortedForMetric = remember(stats, activeMetric) {
                when (activeMetric) {
                    ProblemChartMetric.COUNT -> stats
                    ProblemChartMetric.HOURS -> stats.sortedByDescending { it.totalSeconds }
                    ProblemChartMetric.REVENUE -> stats.sortedByDescending { it.totalRevenue }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                sortedForMetric.forEach { item ->
                    val itemValue = when (activeMetric) {
                        ProblemChartMetric.COUNT -> item.count.toDouble()
                        ProblemChartMetric.HOURS -> item.totalSeconds.toDouble()
                        ProblemChartMetric.REVENUE -> item.totalRevenue
                    }
                    val fraction = (itemValue / maxMetricValue).toFloat().coerceIn(0f, 1f)
                    val valueLabel = when (activeMetric) {
                        ProblemChartMetric.COUNT -> "${item.count} (${String.format(Locale("pt", "BR"), "%.1f", item.percentage)}%)"
                        ProblemChartMetric.HOURS -> formatBranchDuration(item.totalSeconds)
                        ProblemChartMetric.REVENUE -> currencyFormat.format(item.totalRevenue)
                    }
                    val barColor = Color(item.colorHex)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .background(barColor, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = item.branchName,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF1E293B),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = valueLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = BelottoBlueDark
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(0xFFF1F5F9))
                        ) {
                            if (itemValue > 0.0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction.coerceAtLeast(0.04f))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(barColor)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BranchDonutChartCanvas(
    stats: List<BranchStat>,
    totalTickets: Int,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = size.minDimension * 0.22f
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(inset, inset)
            val gapDegrees = if (stats.size > 1) 2.2f else 0f

            var startAngle = -90f
            stats.forEach { stat ->
                val rawSweep = (stat.percentage / 100f) * 360f
                val sweepAngle = (rawSweep - gapDegrees).coerceAtLeast(1.5f)
                drawArc(
                    color = Color(stat.colorHex),
                    startAngle = startAngle,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                )
                startAngle += rawSweep
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$totalTickets",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A)
            )
            Text(
                text = if (totalTickets == 1) "chamado" else "chamados",
                fontSize = 10.sp,
                color = Color(0xFF64748B)
            )
        }
    }
}

@Composable
private fun BranchLegendList(stats: List<BranchStat>) {
    stats.forEach { stat ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(Color(stat.colorHex), RoundedCornerShape(3.dp))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stat.branchName,
                    fontSize = 12.sp,
                    color = Color(0xFF334155),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${stat.count} (${String.format(Locale("pt", "BR"), "%.1f", stat.percentage)}%)",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A)
            )
        }
    }
}
