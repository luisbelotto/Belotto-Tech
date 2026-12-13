package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Sale
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AttachSalePdfsCard(
    clientName: String,
    candidateSales: List<Sale>,
    selectedSaleIds: Set<Long>,
    onSelectionChanged: (Set<Long>) -> Unit,
    includedSaleIdsHint: Set<Long> = emptySet(),
    testTagPrefix: String = "invoice_sale_pdf",
    initiallyExpanded: Boolean = candidateSales.isNotEmpty() && includedSaleIdsHint.isNotEmpty()
) {
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }
    var expanded by remember(testTagPrefix, candidateSales.size) { mutableStateOf(initiallyExpanded) }

    val matchingHintIds = remember(candidateSales, includedSaleIdsHint) {
        val candidateIds = candidateSales.map { it.id }.toSet()
        includedSaleIdsHint.filter { it in candidateIds }.toSet()
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFFF8FAFC),
        border = BorderStroke(1.dp, if (selectedSaleIds.isNotEmpty()) BelottoBluePrimary.copy(alpha = 0.45f) else Color(0xFFE2E8F0)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_card")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${testTagPrefix}_toggle")
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ShoppingCart,
                        contentDescription = null,
                        tint = BelottoBluePrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Anexar PDF da Venda (${selectedSaleIds.size})",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = when {
                                selectedSaleIds.isNotEmpty() ->
                                    "${selectedSaleIds.size} PDF(s) de venda irão junto com a fatura e a nota fiscal"
                                candidateSales.isEmpty() ->
                                    "Nenhuma venda registrada encontrada para $clientName"
                                else ->
                                    "Opcional: anexe o PDF de venda(s) junto com a fatura e NF"
                            },
                            fontSize = 11.sp,
                            color = if (selectedSaleIds.isNotEmpty()) BelottoBluePrimary else Color(0xFF64748B)
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "Recolher vendas" else "Expandir vendas",
                    tint = BelottoBluePrimary
                )
            }

            if (expanded) {
                if (candidateSales.isEmpty()) {
                    Text(
                        text = "Não há vendas registradas para $clientName no momento.",
                        fontSize = 11.sp,
                        color = Color(0xFF64748B)
                    )
                } else {
                    if (matchingHintIds.isNotEmpty() || selectedSaleIds.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (matchingHintIds.isNotEmpty() && !selectedSaleIds.containsAll(matchingHintIds)) {
                                AssistChip(
                                    onClick = { onSelectionChanged(selectedSaleIds + matchingHintIds) },
                                    label = { Text("Marcar incluídas (${matchingHintIds.size})", fontSize = 11.sp) },
                                    modifier = Modifier.testTag("${testTagPrefix}_select_included")
                                )
                            }
                            if (selectedSaleIds.isNotEmpty()) {
                                AssistChip(
                                    onClick = { onSelectionChanged(emptySet()) },
                                    label = { Text("Limpar seleção", fontSize = 11.sp) },
                                    modifier = Modifier.testTag("${testTagPrefix}_clear")
                                )
                            }
                        }
                    }

                    candidateSales.forEach { sale ->
                        val isSelected = sale.id in selectedSaleIds
                        val statusStr = if (sale.isFullyPaid) "Quitada" else "Em aberto"
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) BelottoCyanLight else Color.White,
                            border = BorderStroke(1.dp, if (isSelected) BelottoBluePrimary else Color(0xFFE2E8F0)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("${testTagPrefix}_item_${sale.id}")
                                .clickable {
                                    onSelectionChanged(
                                        if (isSelected) selectedSaleIds - sale.id else selectedSaleIds + sale.id
                                    )
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { checked ->
                                        onSelectionChanged(
                                            if (checked) selectedSaleIds + sale.id else selectedSaleIds - sale.id
                                        )
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${sale.saleNumber} • ${sale.title.ifBlank { "Venda" }}",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF0F172A),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${dateFormat.format(Date(sale.saleDate))} • ${sale.paymentSummaryLabel} ($statusStr)",
                                        fontSize = 10.sp,
                                        color = Color(0xFF64748B)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = currencyFormat.format(sale.totalAmount),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) BelottoBluePrimary else Color(0xFF334155)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
