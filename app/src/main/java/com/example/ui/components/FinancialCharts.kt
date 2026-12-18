package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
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
import com.example.data.model.ClientFinancialStat
import com.example.data.model.CostCategoryStat
import com.example.data.model.MonthlyFinancialPoint
import com.example.data.model.OriginFinancialStat
import com.example.data.model.PaymentOrigin
import com.example.ui.theme.BelottoBluePrimary
import java.text.NumberFormat
import java.util.Locale

@Composable
fun FinancialMonthlyReceivedBarChart(
    points: List<MonthlyFinancialPoint>,
    modifier: Modifier = Modifier
) {
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val hasAnyCosts = remember(points) { points.any { it.costAmount > 0.009 } }
    val maxVal = remember(points) {
        (points.maxOfOrNull { maxOf(it.totalAmount, it.costAmount) } ?: 0.0).coerceAtLeast(100.0)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_financial_monthly_chart"),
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
                        text = if (hasAnyCosts) {
                            "Recebimentos x Custos (Últimos 6 Meses)"
                        } else {
                            "Recebimentos por Mês (Últimos 6 Meses)"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color(0xFF0F172A)
                    )
                    Text(
                        text = if (hasAnyCosts) {
                            "Comparativo mensal de entradas (empilhadas) e custos lançados"
                        } else {
                            "Comparativo empilhado de chamados, contratos e vendas"
                        },
                        fontSize = 11.sp,
                        color = Color(0xFF64748B)
                    )
                }
            }

            // Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PaymentOrigin.values().forEach { origin ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .background(Color(origin.colorHex), CircleShape)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = origin.label,
                            fontSize = 11.sp,
                            color = Color(0xFF475569),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                if (hasAnyCosts) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .background(Color(0xFFDC2626), CircleShape)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Custos",
                            fontSize = 11.sp,
                            color = Color(0xFFDC2626),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Bars Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom
            ) {
                points.forEach { point ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (point.totalAmount >= 1000.0) {
                                "R$${String.format(Locale("pt", "BR"), "%.1fk", point.totalAmount / 1000.0)}"
                            } else if (point.totalAmount > 0.0) {
                                "R$${point.totalAmount.toInt()}"
                            } else {
                                "-"
                            },
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF334155),
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(4.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(if (hasAnyCosts) 18.dp else 28.dp)
                                    .height(116.dp),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawRoundRect(
                                        color = Color(0xFFF1F5F9),
                                        topLeft = Offset.Zero,
                                        size = size,
                                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                    )
                                    val totalRatio = (point.totalAmount / maxVal).toFloat().coerceIn(0f, 1f)
                                    if (totalRatio > 0f && point.totalAmount > 0.0) {
                                        var currentTop = size.height
                                        val segments = listOf(
                                            point.ticketAmount to Color(PaymentOrigin.TICKET.colorHex),
                                            point.contractAmount to Color(PaymentOrigin.CONTRACT.colorHex),
                                            point.saleAmount to Color(PaymentOrigin.SALE.colorHex)
                                        )
                                        segments.forEach { (segAmount, segColor) ->
                                            if (segAmount > 0.0) {
                                                val segHeight = ((segAmount / maxVal).toFloat() * size.height)
                                                    .coerceAtLeast(4.dp.toPx())
                                                    .coerceAtMost(currentTop)
                                                val topY = (currentTop - segHeight).coerceAtLeast(0f)
                                                drawRoundRect(
                                                    color = segColor,
                                                    topLeft = Offset(0f, topY),
                                                    size = Size(size.width, currentTop - topY),
                                                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                                                )
                                                currentTop = topY
                                            }
                                        }
                                    }
                                }
                            }

                            if (hasAnyCosts) {
                                Box(
                                    modifier = Modifier
                                        .width(12.dp)
                                        .height(116.dp),
                                    contentAlignment = Alignment.BottomCenter
                                ) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        drawRoundRect(
                                            color = Color(0xFFFEE2E2),
                                            topLeft = Offset.Zero,
                                            size = size,
                                            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                                        )
                                        val costRatio = (point.costAmount / maxVal).toFloat().coerceIn(0f, 1f)
                                        if (costRatio > 0f && point.costAmount > 0.0) {
                                            val h = (costRatio * size.height).coerceAtLeast(4.dp.toPx()).coerceAtMost(size.height)
                                            drawRoundRect(
                                                color = Color(0xFFDC2626),
                                                topLeft = Offset(0f, size.height - h),
                                                size = Size(size.width, h),
                                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = point.label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF475569)
                        )
                    }
                }
            }

            val sixMonthTotal = points.sumOf { it.totalAmount }
            val sixMonthCosts = points.sumOf { it.costAmount }
            val sixMonthNet = sixMonthTotal - sixMonthCosts
            HorizontalDivider(color = Color(0xFFF1F5F9))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recebido (6m):",
                    fontSize = 12.sp,
                    color = Color(0xFF64748B)
                )
                Text(
                    text = currencyFormat.format(sixMonthTotal),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = BelottoBluePrimary
                )
            }
            if (hasAnyCosts) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Custos (6m) • Saldo Líq.:",
                        fontSize = 12.sp,
                        color = Color(0xFF64748B)
                    )
                    Text(
                        text = "-${currencyFormat.format(sixMonthCosts)} • ${currencyFormat.format(sixMonthNet)}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sixMonthNet >= 0.0) Color(0xFF059669) else Color(0xFFDC2626)
                    )
                }
            }
        }
    }
}

@Composable
fun FinancialOriginDonutCard(
    originStats: List<OriginFinancialStat>,
    totalReceived: Double,
    modifier: Modifier = Modifier
) {
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_financial_origin_donut"),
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
            Text(
                text = "Recebimentos por Origem",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color(0xFF0F172A)
            )

            if (originStats.isEmpty() || totalReceived <= 0.009) {
                Text(
                    text = "Nenhum pagamento recebido no filtro selecionado.",
                    fontSize = 12.sp,
                    color = Color(0xFF64748B)
                )
                return@Column
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isWide = maxWidth >= 420.dp
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        OriginDonutCanvas(
                            stats = originStats,
                            totalReceivedText = currencyFormat.format(totalReceived),
                            modifier = Modifier.size(144.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OriginLegendRows(stats = originStats, currencyFormat = currencyFormat)
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        OriginDonutCanvas(
                            stats = originStats,
                            totalReceivedText = currencyFormat.format(totalReceived),
                            modifier = Modifier.size(152.dp)
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OriginLegendRows(stats = originStats, currencyFormat = currencyFormat)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OriginDonutCanvas(
    stats: List<OriginFinancialStat>,
    totalReceivedText: String,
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
            val gap = if (stats.size > 1) 2.5f else 0f

            var startAngle = -90f
            stats.forEach { stat ->
                val rawSweep = (stat.percentage / 100f) * 360f
                val sweep = (rawSweep - gap).coerceAtLeast(1.5f)
                drawArc(
                    color = Color(stat.origin.colorHex),
                    startAngle = startAngle,
                    sweepAngle = sweep,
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
                text = "Recebido",
                fontSize = 10.sp,
                color = Color(0xFF64748B)
            )
            Text(
                text = totalReceivedText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun OriginLegendRows(
    stats: List<OriginFinancialStat>,
    currencyFormat: NumberFormat
) {
    stats.forEach { stat ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(Color(stat.origin.colorHex), RoundedCornerShape(3.dp))
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${stat.origin.label} (${stat.count})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF1E293B)
                    )
                }
                Text(
                    text = "${currencyFormat.format(stat.totalAmount)} (${String.format(Locale("pt", "BR"), "%.1f", stat.percentage)}%)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(stat.origin.colorHex)
                )
            }
            LinearProgressIndicator(
                progress = { (stat.percentage / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = Color(stat.origin.colorHex),
                trackColor = Color(0xFFF1F5F9)
            )
        }
    }
}

@Composable
fun FinancialReceivedVsPendingCard(
    totalReceived: Double,
    totalPending: Double,
    modifier: Modifier = Modifier
) {
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val grandTotal = (totalReceived + totalPending).coerceAtLeast(0.01)
    val receivedRatio = (totalReceived / grandTotal).toFloat().coerceIn(0f, 1f)
    val receivedPct = receivedRatio * 100f

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_financial_received_vs_pending"),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recebido x A Receber em Aberto",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color(0xFF0F172A)
                )
                Text(
                    text = "${String.format(Locale("pt", "BR"), "%.0f", receivedPct)}% recebido",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF10B981)
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp))
            ) {
                drawRect(color = Color(0xFFFDE68A), size = size)
                if (receivedRatio > 0f) {
                    drawRect(
                        color = Color(0xFF10B981),
                        size = Size(size.width * receivedRatio, size.height)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Recebido no filtro", fontSize = 11.sp, color = Color(0xFF64748B))
                    Text(
                        currencyFormat.format(totalReceived),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF059669)
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("A Receber (Geral)", fontSize = 11.sp, color = Color(0xFF64748B))
                    Text(
                        currencyFormat.format(totalPending),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFD97706)
                    )
                }
            }
        }
    }
}

@Composable
fun FinancialClientsBarCard(
    clients: List<ClientFinancialStat>,
    modifier: Modifier = Modifier
) {
    if (clients.isEmpty()) return
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val maxClientAmount = remember(clients) {
        (clients.maxOfOrNull { it.totalAmount } ?: 1.0).coerceAtLeast(1.0)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_financial_top_clients"),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Ranking de Clientes Pagantes",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color(0xFF0F172A)
            )
            clients.forEachIndexed { idx, item ->
                val ratio = (item.totalAmount / maxClientAmount).toFloat().coerceIn(0.05f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${idx + 1}. ${item.clientName}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF1E293B),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${currencyFormat.format(item.totalAmount)} (${item.count} pgto${if (item.count == 1) "" else "s"})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = BelottoBluePrimary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = BelottoBluePrimary,
                        trackColor = Color(0xFFF1F5F9)
                    )
                }
            }
        }
    }
}

@Composable
fun FinancialCostsBreakdownCard(
    costStats: List<CostCategoryStat>,
    totalCosts: Double,
    totalReceived: Double,
    netProfit: Double,
    modifier: Modifier = Modifier
) {
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_financial_costs_breakdown"),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFFFECACA))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Custos por Categoria & Resultado",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color(0xFF0F172A)
                )
                Text(
                    text = currencyFormat.format(totalCosts),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFDC2626)
                )
            }

            if (costStats.isEmpty() || totalCosts <= 0.009) {
                Text(
                    text = "Nenhum custo lançado no filtro selecionado.",
                    fontSize = 12.sp,
                    color = Color(0xFF64748B)
                )
            } else {
                costStats.forEach { stat ->
                    val catColor = Color(stat.category.colorHex)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .background(catColor, RoundedCornerShape(3.dp))
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${stat.category.shortLabel} (${stat.count})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF1E293B),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "${currencyFormat.format(stat.totalAmount)} (${String.format(Locale("pt", "BR"), "%.1f", stat.percentage)}%)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = catColor
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (stat.percentage / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = catColor,
                            trackColor = Color(0xFFF1F5F9)
                        )
                    }
                }
            }

            HorizontalDivider(color = Color(0xFFF1F5F9))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Resultado Líquido (Recebido - Custos)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF475569)
                )
                val profitColor = if (netProfit >= 0.0) Color(0xFF059669) else Color(0xFFDC2626)
                val marginPct = if (totalReceived > 0.009) ((netProfit / totalReceived) * 100.0) else 0.0
                val suffix = if (totalReceived > 0.009) {
                    " (${String.format(Locale("pt", "BR"), "%.0f", marginPct)}%)"
                } else ""
                Text(
                    text = "${currencyFormat.format(netProfit)}$suffix",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = profitColor
                )
            }
        }
    }
}
