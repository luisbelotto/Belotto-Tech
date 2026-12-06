package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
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

data class ProblemTypeStat(
    val category: String,
    val count: Int,
    val completedCount: Int,
    val totalSeconds: Long,
    val totalRevenue: Double,
    val percentage: Float,
    val colorHex: Long
)

enum class ProblemChartMetric(val label: String) {
    COUNT("Quantidade"),
    HOURS("Horas"),
    REVENUE("Faturamento")
}

private val KNOWN_CATEGORY_COLORS: Map<String, Long> = mapOf(
    "hardware" to 0xFF0284C7L,
    "redes & wi-fi" to 0xFF0D9488L,
    "software" to 0xFF6366F1L,
    "servidores" to 0xFF7C3AEDL,
    "impressoras & periféricos" to 0xFFD97706L,
    "backup & cloud" to 0xFF10B981L,
    "suporte geral" to 0xFF0077B6L,
    "geral" to 0xFF0891B2L
)

private val FALLBACK_PALETTE: List<Long> = listOf(
    0xFF0284C7L,
    0xFF0D9488L,
    0xFF6366F1L,
    0xFFD97706L,
    0xFF10B981L,
    0xFF7C3AEDL,
    0xFFEC4899L,
    0xFFEA580CL,
    0xFF0891B2L,
    0xFF4F46E5L
)

fun aggregateTicketsByProblemType(tickets: List<Ticket>): List<ProblemTypeStat> {
    if (tickets.isEmpty()) return emptyList()
    val totalCount = tickets.size.toFloat()

    val grouped = tickets.groupBy { ticket ->
        ticket.category.trim().ifBlank { "Suporte Geral" }
    }

    val sortedEntries = grouped.entries.sortedWith(
        compareByDescending<Map.Entry<String, List<Ticket>>> { it.value.size }
            .thenByDescending { entry -> entry.value.sumOf { it.totalAmount } }
            .thenBy { it.key.lowercase(Locale("pt", "BR")) }
    )

    return sortedEntries.mapIndexed { index, (category, catTickets) ->
        val normalizedKey = category.lowercase(Locale("pt", "BR"))
        val colorHex = KNOWN_CATEGORY_COLORS[normalizedKey]
            ?: FALLBACK_PALETTE[index % FALLBACK_PALETTE.size]
        val count = catTickets.size
        val completedCount = catTickets.count { it.status == TicketStatus.CONCLUIDO }
        val totalSeconds = catTickets.sumOf { it.workedSeconds }
        val totalRevenue = catTickets.sumOf { it.totalAmount }
        val percentage = (count.toFloat() / totalCount) * 100f

        ProblemTypeStat(
            category = category,
            count = count,
            completedCount = completedCount,
            totalSeconds = totalSeconds,
            totalRevenue = totalRevenue,
            percentage = percentage,
            colorHex = colorHex
        )
    }
}

private fun formatDurationShort(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return "${hours}h ${minutes}m"
}

@Composable
fun ProblemTypeChartsSection(
    tickets: List<Ticket>,
    onExportProblemTypePdf: () -> Unit,
    includeValues: Boolean = true,
    modifier: Modifier = Modifier
) {
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val stats = remember(tickets) { aggregateTicketsByProblemType(tickets) }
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

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (stats.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = BelottoBluePrimary,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = "Sem chamados no filtro atual",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color(0xFF0F172A)
                    )
                    Text(
                        text = "Ajuste o período, cliente ou status de pagamento acima para visualizar os gráficos por tipo de problema.",
                        fontSize = 12.sp,
                        color = Color(0xFF64748B)
                    )
                }
            }
            return@Column
        }

        // 1. Export / Generate PDF with Problem Type Charts CTA Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color(0xFFBAE6FD))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(BelottoCyanLight, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Build,
                            contentDescription = null,
                            tint = BelottoBluePrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Análise por Tipo de Problema",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = "${stats.size} categoria(s) • ${tickets.size} chamado(s) analisado(s)",
                            fontSize = 12.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                }

                Button(
                    onClick = onExportProblemTypePdf,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("button_generate_problem_type_pdf"),
                    colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (includeValues) {
                            "Gerar Relatório PDF com Gráficos"
                        } else {
                            "Gerar PDF com Gráficos (Sem Valores)"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }

        // 2. Donut Chart Card (Distribuição Percentual por Tipo de Problema)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("card_problem_type_donut_chart"),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column {
                    Text(
                        text = "Distribuição por Tipo de Problema",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color(0xFF0F172A)
                    )
                    Text(
                        text = "Participação percentual de cada categoria no total de chamados",
                        fontSize = 11.sp,
                        color = Color(0xFF64748B)
                    )
                }

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val isWide = maxWidth >= 420.dp
                    if (isWide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            DonutChartCanvas(
                                stats = stats,
                                totalTickets = tickets.size,
                                modifier = Modifier.size(164.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ProblemTypeLegendList(stats = stats)
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            DonutChartCanvas(
                                stats = stats,
                                totalTickets = tickets.size,
                                modifier = Modifier.size(168.dp)
                            )
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ProblemTypeLegendList(stats = stats)
                            }
                        }
                    }
                }
            }
        }

        // 3. Horizontal Bar Chart Card with Metric Switcher
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("card_problem_type_bar_chart"),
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
                Column {
                    Text(
                        text = "Comparativo por Categoria",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color(0xFF0F172A)
                    )
                    Text(
                        text = if (includeValues) {
                            "Alterne o indicador para comparar volume, tempo ou receita"
                        } else {
                            "Alterne o indicador para comparar volume ou tempo de atendimento"
                        },
                        fontSize = 11.sp,
                        color = Color(0xFF64748B)
                    )
                }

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
                            modifier = Modifier.testTag("metric_chip_${metric.name}"),
                            label = {
                                Text(
                                    text = metric.label,
                                    fontSize = 12.sp,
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
                            ProblemChartMetric.HOURS -> formatDurationShort(item.totalSeconds)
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
                                        text = item.category,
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
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFFF1F5F9))
                            ) {
                                if (itemValue > 0.0) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(fraction.coerceAtLeast(0.04f))
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(barColor)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Breakdown Cards by Problem Type
        Text(
            text = "Resumo por Tipo de Problema",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        stats.forEach { stat ->
            val catColor = Color(stat.colorHex)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                                    .size(12.dp)
                                    .background(catColor, RoundedCornerShape(3.dp))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stat.category,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color(0xFF0F172A)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = catColor.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = "${String.format(Locale("pt", "BR"), "%.1f", stat.percentage)}%",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = catColor
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Chamados", fontSize = 10.sp, color = Color(0xFF64748B))
                            Text(
                                "${stat.count} (${stat.completedCount} ok)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF1E293B)
                            )
                        }
                        Column(horizontalAlignment = if (includeValues) Alignment.CenterHorizontally else Alignment.End) {
                            Text("Tempo", fontSize = 10.sp, color = Color(0xFF64748B))
                            Text(
                                formatDurationShort(stat.totalSeconds),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF1E293B)
                            )
                        }
                        if (includeValues) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Faturamento", fontSize = 10.sp, color = Color(0xFF64748B))
                                Text(
                                    currencyFormat.format(stat.totalRevenue),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BelottoBluePrimary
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
fun ProblemTypeOverviewChartCard(
    tickets: List<Ticket>,
    onOpenFullAnalysis: () -> Unit,
    modifier: Modifier = Modifier
) {
    val stats = remember(tickets) { aggregateTicketsByProblemType(tickets) }
    if (stats.isEmpty()) return

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_overview_problem_type_chart"),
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gráfico por Tipo de Problemas",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F172A)
                    )
                    Text(
                        text = "${stats.size} categoria(s) • ${tickets.size} chamado(s)",
                        fontSize = 11.sp,
                        color = Color(0xFF64748B)
                    )
                }
                TextButton(
                    onClick = onOpenFullAnalysis,
                    modifier = Modifier.testTag("button_expand_problem_type_chart")
                ) {
                    Text(
                        text = "Detalhes",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = BelottoBluePrimary
                    )
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isWide = maxWidth >= 420.dp
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        DonutChartCanvas(
                            stats = stats,
                            totalTickets = tickets.size,
                            modifier = Modifier.size(144.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            ProblemTypeLegendList(stats = stats)
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        DonutChartCanvas(
                            stats = stats,
                            totalTickets = tickets.size,
                            modifier = Modifier.size(148.dp)
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ProblemTypeLegendList(stats = stats)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DonutChartCanvas(
    stats: List<ProblemTypeStat>,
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
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A)
            )
            Text(
                text = if (totalTickets == 1) "chamado" else "chamados",
                fontSize = 11.sp,
                color = Color(0xFF64748B)
            )
        }
    }
}

@Composable
private fun ProblemTypeLegendList(stats: List<ProblemTypeStat>) {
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
                    text = stat.category,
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
