package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.components.FinancialClientsBarCard
import com.example.ui.components.FinancialCostsBreakdownCard
import com.example.ui.components.FinancialMonthlyReceivedBarChart
import com.example.ui.components.FinancialOriginDonutCard
import com.example.ui.components.FinancialReceivedVsPendingCard
import com.example.ui.components.openPaymentDatePicker
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.BelottoBlueDark
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import com.example.util.ExportHelper
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class FinancialSubTab(val label: String) {
    RECEBIMENTOS("Recebimentos"),
    VENDAS("Vendas"),
    CUSTOS("Custos")
}

private enum class FinancialEntriesView(val label: String) {
    TODOS("Todos"),
    RECEBIDOS("Recebimentos"),
    A_RECEBER("A Receber"),
    CUSTOS("Custos")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinancialScreen(
    tickets: List<Ticket>,
    contractInvoices: List<ContractInvoice>,
    sales: List<Sale>,
    clients: List<Client>,
    contracts: List<ClientContract> = emptyList(),
    costs: List<FinancialCost> = emptyList(),
    companyProfile: CompanyProfile,
    nextSaleNumber: String,
    nextCostNumber: String = "#CST-1001",
    initialSubTab: FinancialSubTab = FinancialSubTab.RECEBIMENTOS,
    externalOpenSaleId: Long? = null,
    onConsumeExternalSaleId: () -> Unit = {},
    onSaveSale: (Sale) -> Unit,
    onDeleteSale: (Long) -> Unit,
    onToggleSaleCashPaid: (Sale, Boolean) -> Unit,
    onToggleSaleDownPaymentPaid: (Sale, Boolean) -> Unit,
    onToggleSaleInstallmentPaid: (Sale, SaleInstallment, Boolean) -> Unit,
    onSaveCost: (FinancialCost) -> Unit = {},
    onDeleteCost: (Long) -> Unit = {},
    onUpdateReceivedPaymentDate: (String, Long) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }

    var selectedSubTab by remember { mutableStateOf(initialSubTab) }
    LaunchedEffect(initialSubTab) {
        selectedSubTab = initialSubTab
    }
    LaunchedEffect(externalOpenSaleId) {
        if (externalOpenSaleId != null) {
            selectedSubTab = FinancialSubTab.VENDAS
        }
    }

    val currentCal = remember { Calendar.getInstance() }
    var selectedPeriod by remember { mutableStateOf(FinancialPeriod.MES) }
    var selectedYear by remember { mutableIntStateOf(currentCal.get(Calendar.YEAR)) }
    var selectedMonth by remember { mutableIntStateOf(currentCal.get(Calendar.MONTH)) }
    var originFilter by remember { mutableStateOf<PaymentOrigin?>(null) }
    var entriesView by remember { mutableStateOf(FinancialEntriesView.TODOS) }

    val summary = remember(tickets, contractInvoices, sales, costs, selectedPeriod, selectedYear, selectedMonth, originFilter) {
        FinancialAggregator.buildSummary(
            tickets = tickets,
            contractInvoices = contractInvoices,
            sales = sales,
            period = selectedPeriod,
            selectedYear = selectedYear,
            selectedMonthZeroBased = selectedMonth,
            originFilter = originFilter,
            costs = costs
        )
    }

    val periodLabel = remember(selectedPeriod, selectedYear, selectedMonth) {
        if (selectedPeriod == FinancialPeriod.MES) {
            FinancialAggregator.formatMonthYearLabel(selectedYear, selectedMonth)
        } else {
            selectedPeriod.label
        }
    }
    val originLabel = originFilter?.label ?: "Todas as Origens"
    val activeRemindersCount = remember(sales) {
        SaleBillingHelper.collectActiveReminders(sales).size
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Financeiro & Vendas", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.White,
                    titleContentColor = BelottoBluePrimary
                ),
                actions = {
                    if (selectedSubTab != FinancialSubTab.VENDAS) {
                        IconButton(
                            onClick = {
                                val ok = ExportHelper.shareFinancialReceivedPdf(
                                    context = context,
                                    summary = summary,
                                    company = companyProfile,
                                    periodLabel = periodLabel,
                                    originFilterLabel = originLabel
                                )
                                if (!ok) {
                                    Toast.makeText(context, "Erro ao gerar PDF financeiro.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.testTag("button_topbar_financial_pdf")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Exportar PDF Financeiro", tint = BelottoBluePrimary)
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(BackgroundLight)
        ) {
            // Segmented Sub-Tabs: Recebimentos | Vendas | Custos
            Surface(
                color = Color.White,
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FinancialSubTab.values().forEach { tab ->
                        val selected = selectedSubTab == tab
                        val badgeSuffix = when {
                            tab == FinancialSubTab.VENDAS && activeRemindersCount > 0 -> " ($activeRemindersCount)"
                            tab == FinancialSubTab.CUSTOS && costs.isNotEmpty() -> " (${costs.size})"
                            else -> ""
                        }
                        val tabTestTag = when (tab) {
                            FinancialSubTab.RECEBIMENTOS -> "tab_financial_received"
                            FinancialSubTab.VENDAS -> "tab_financial_sales"
                            FinancialSubTab.CUSTOS -> "tab_financial_costs"
                        }
                        FilterChip(
                            selected = selected,
                            onClick = { selectedSubTab = tab },
                            label = {
                                Text(
                                    text = "${tab.label}$badgeSuffix",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = if (tab == FinancialSubTab.CUSTOS) Color(0xFFDC2626) else BelottoBluePrimary,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag(tabTestTag)
                        )
                    }
                }
            }

            if (selectedSubTab == FinancialSubTab.VENDAS) {
                SalesSection(
                    sales = sales,
                    clients = clients,
                    contracts = contracts,
                    contractInvoices = contractInvoices,
                    companyProfile = companyProfile,
                    nextSaleNumber = nextSaleNumber,
                    externalOpenSaleId = externalOpenSaleId,
                    onConsumeExternalSaleId = onConsumeExternalSaleId,
                    onSaveSale = onSaveSale,
                    onDeleteSale = onDeleteSale,
                    onToggleCashPaid = onToggleSaleCashPaid,
                    onToggleDownPaymentPaid = onToggleSaleDownPaymentPaid,
                    onToggleInstallmentPaid = onToggleSaleInstallmentPaid
                )
            } else if (selectedSubTab == FinancialSubTab.CUSTOS) {
                CostsSection(
                    costs = costs,
                    sales = sales,
                    nextCostNumber = nextCostNumber,
                    onSaveCost = onSaveCost,
                    onDeleteCost = onDeleteCost
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Period & Month Controls
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Filtro de Recebimentos", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BelottoBlueDark)

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FinancialPeriod.values().forEach { period ->
                                        FilterChip(
                                            selected = selectedPeriod == period,
                                            onClick = { selectedPeriod = period },
                                            label = { Text(period.label, fontSize = 12.sp) }
                                        )
                                    }
                                }

                                if (selectedPeriod == FinancialPeriod.MES) {
                                    Surface(
                                        color = Color(0xFFF8FAFC),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            IconButton(onClick = {
                                                val c = Calendar.getInstance().apply {
                                                    set(Calendar.YEAR, selectedYear)
                                                    set(Calendar.MONTH, selectedMonth)
                                                    add(Calendar.MONTH, -1)
                                                }
                                                selectedYear = c.get(Calendar.YEAR)
                                                selectedMonth = c.get(Calendar.MONTH)
                                            }) {
                                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Mês anterior")
                                            }
                                            Text(
                                                text = FinancialAggregator.formatMonthYearLabel(selectedYear, selectedMonth),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = BelottoBlueDark
                                            )
                                            IconButton(onClick = {
                                                val c = Calendar.getInstance().apply {
                                                    set(Calendar.YEAR, selectedYear)
                                                    set(Calendar.MONTH, selectedMonth)
                                                    add(Calendar.MONTH, 1)
                                                }
                                                selectedYear = c.get(Calendar.YEAR)
                                                selectedMonth = c.get(Calendar.MONTH)
                                            }) {
                                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Próximo mês")
                                            }
                                        }
                                    }
                                }

                                // Origin Chips
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = originFilter == null,
                                        onClick = { originFilter = null },
                                        label = { Text("Todas Origens", fontSize = 12.sp) }
                                    )
                                    PaymentOrigin.values().forEach { origin ->
                                        FilterChip(
                                            selected = originFilter == origin,
                                            onClick = { originFilter = if (originFilter == origin) null else origin },
                                            label = { Text(origin.label, fontSize = 12.sp) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Hero KPIs Card (Paid Receipts + Open Receivables)
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, Color(0xFFBAE6FD))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        color = Color(0xFFECFDF5),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color(0xFFA7F3D0))
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = "Recebimentos Pagos",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF065F46)
                                            )
                                            Text(
                                                text = currencyFormat.format(summary.totalReceived),
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF059669),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${summary.entries.size} pgto(s) ($periodLabel)",
                                                fontSize = 10.5.sp,
                                                color = Color(0xFF047857)
                                            )
                                        }
                                    }

                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        color = Color(0xFFFFFBEB),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color(0xFFFDE68A))
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = "Valores a Receber",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF92400E)
                                            )
                                            Text(
                                                text = currencyFormat.format(summary.totalPendingReceivables),
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFD97706),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (summary.overduePendingAmount > 0.009) {
                                                    "${summary.pendingEntries.size} título(s) • Venc: ${currencyFormat.format(summary.overduePendingAmount)}"
                                                } else {
                                                    "${summary.pendingEntries.size} título(s) em aberto"
                                                },
                                                fontSize = 10.5.sp,
                                                color = if (summary.overduePendingAmount > 0.009) Color(0xFFDC2626) else Color(0xFFB45309),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { selectedSubTab = FinancialSubTab.CUSTOS }
                                            .testTag("card_hero_total_costs"),
                                        color = Color(0xFFFEF2F2),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color(0xFFFECACA))
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = "Custos Lançados",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF991B1B)
                                            )
                                            Text(
                                                text = currencyFormat.format(summary.totalCosts),
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFDC2626),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${summary.costEntries.size} lançamento(s) • Toque p/ gerenciar",
                                                fontSize = 10.sp,
                                                color = Color(0xFFB91C1C),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    val profitPositive = summary.netProfit >= 0.0
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("card_hero_net_profit"),
                                        color = if (profitPositive) Color(0xFFF0F9FF) else Color(0xFFFEF2F2),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, if (profitPositive) Color(0xFFBAE6FD) else Color(0xFFFECACA))
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = "Saldo Líquido (Lucro)",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (profitPositive) BelottoBlueDark else Color(0xFF991B1B)
                                            )
                                            Text(
                                                text = currencyFormat.format(summary.netProfit),
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (profitPositive) BelottoBluePrimary else Color(0xFFDC2626),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Recebido - Custos ($periodLabel)",
                                                fontSize = 10.sp,
                                                color = Color(0xFF475569),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MiniOriginBox(
                                        label = "Chamados",
                                        value = currencyFormat.format(summary.totalTicketsReceived),
                                        color = Color(PaymentOrigin.TICKET.colorHex),
                                        modifier = Modifier.weight(1f)
                                    )
                                    MiniOriginBox(
                                        label = "Contratos",
                                        value = currencyFormat.format(summary.totalContractsReceived),
                                        color = Color(PaymentOrigin.CONTRACT.colorHex),
                                        modifier = Modifier.weight(1f)
                                    )
                                    MiniOriginBox(
                                        label = "Vendas",
                                        value = currencyFormat.format(summary.totalSalesReceived),
                                        color = Color(PaymentOrigin.SALE.colorHex),
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Button(
                                    onClick = {
                                        val ok = ExportHelper.shareFinancialReceivedPdf(
                                            context = context,
                                            summary = summary,
                                            company = companyProfile,
                                            periodLabel = periodLabel,
                                            originFilterLabel = originLabel
                                        )
                                        if (!ok) {
                                            Toast.makeText(context, "Erro ao gerar PDF financeiro.", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("button_export_financial_pdf"),
                                    colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Gerar Relatório PDF (Receitas, Custos e A Receber)", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                }
                            }
                        }
                    }

                    // Charts
                    item {
                        FinancialMonthlyReceivedBarChart(points = summary.monthlyPoints)
                    }
                    item {
                        FinancialOriginDonutCard(
                            originStats = summary.originStats,
                            totalReceived = summary.totalReceived
                        )
                    }
                    if (summary.totalCosts > 0.009 || costs.isNotEmpty()) {
                        item {
                            FinancialCostsBreakdownCard(
                                costStats = summary.costCategoryStats,
                                totalCosts = summary.totalCosts,
                                totalReceived = summary.totalReceived,
                                netProfit = summary.netProfit
                            )
                        }
                    }
                    item {
                        FinancialReceivedVsPendingCard(
                            totalReceived = summary.totalReceived,
                            totalPending = summary.totalPendingReceivables
                        )
                    }
                    if (summary.topClients.isNotEmpty()) {
                        item {
                            FinancialClientsBarCard(clients = summary.topClients)
                        }
                    }

                    // Section View Filter: Todos | Recebimentos | A Receber | Custos
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FinancialEntriesView.entries.forEach { viewOption ->
                                val countSuffix = when (viewOption) {
                                    FinancialEntriesView.TODOS -> ""
                                    FinancialEntriesView.RECEBIDOS -> " (${summary.entries.size})"
                                    FinancialEntriesView.A_RECEBER -> " (${summary.pendingEntries.size})"
                                    FinancialEntriesView.CUSTOS -> " (${summary.costEntries.size})"
                                }
                                FilterChip(
                                    selected = entriesView == viewOption,
                                    onClick = { entriesView = viewOption },
                                    label = { Text("${viewOption.label}$countSuffix", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("chip_financial_view_${viewOption.name.lowercase()}"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = if (viewOption == FinancialEntriesView.CUSTOS) Color(0xFFDC2626) else BelottoBluePrimary,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                    }

                    // Received Payments History
                    if (entriesView == FinancialEntriesView.TODOS || entriesView == FinancialEntriesView.RECEBIDOS) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recebimentos Pagos (${summary.entries.size})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Color(0xFF0F172A)
                                )
                                Text(
                                    text = currencyFormat.format(summary.totalReceived),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = Color(0xFF059669)
                                )
                            }
                        }

                        if (summary.entries.isEmpty()) {
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = Color.White),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "Nenhum recebimento pago encontrado neste período.",
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF475569)
                                        )
                                        Text(
                                            text = "Marque chamados, faturas ou parcelas de vendas como pagos para aparecerem aqui.",
                                            fontSize = 12.sp,
                                            color = Color(0xFF64748B)
                                        )
                                    }
                                }
                            }
                        } else {
                            items(summary.entries, key = { it.id }) { entry ->
                                ReceivedPaymentRowCard(
                                    entry = entry,
                                    currencyFormat = currencyFormat,
                                    dateFmt = dateFmt,
                                    onEditPaymentDate = {
                                        openPaymentDatePicker(context, entry.paymentDate) { picked ->
                                            onUpdateReceivedPaymentDate(entry.id, picked)
                                            Toast.makeText(
                                                context,
                                                "Data do pagamento atualizada!",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // Open Receivables List
                    if (entriesView == FinancialEntriesView.TODOS || entriesView == FinancialEntriesView.A_RECEBER) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Valores a Receber em Aberto (${summary.pendingEntries.size})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Color(0xFF0F172A)
                                )
                                Text(
                                    text = currencyFormat.format(summary.totalPendingReceivables),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = Color(0xFFD97706)
                                )
                            }
                        }

                        if (summary.pendingEntries.isEmpty()) {
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = Color.White),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "Nenhum valor em aberto a receber!",
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF059669)
                                        )
                                        Text(
                                            text = "Todos os chamados, faturas de contratos e vendas estão quitados.",
                                            fontSize = 12.sp,
                                            color = Color(0xFF64748B)
                                        )
                                    }
                                }
                            }
                        } else {
                            items(summary.pendingEntries, key = { it.id }) { pending ->
                                PendingReceivableRowCard(
                                    entry = pending,
                                    currencyFormat = currencyFormat,
                                    dateFmt = dateFmt
                                )
                            }
                        }
                    }

                    // Costs List in Financial Report Overview
                    if (entriesView == FinancialEntriesView.TODOS || entriesView == FinancialEntriesView.CUSTOS) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Custos Lançados (${summary.costEntries.size})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Color(0xFF0F172A)
                                )
                                TextButton(
                                    onClick = { selectedSubTab = FinancialSubTab.CUSTOS },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text(
                                        text = "Gerenciar (${currencyFormat.format(summary.totalCosts)})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        color = Color(0xFFDC2626)
                                    )
                                }
                            }
                        }

                        if (summary.costEntries.isEmpty()) {
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = Color.White),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "Nenhum custo lançado neste período.",
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF475569)
                                        )
                                        Text(
                                            text = "Acesse a aba Custos para lançar equipamentos, terceirizados, Uber/entregas e despesas.",
                                            fontSize = 12.sp,
                                            color = Color(0xFF64748B)
                                        )
                                    }
                                }
                            }
                        } else {
                            items(summary.costEntries, key = { "overview_cost_${it.id}" }) { cost ->
                                val linkedSale = remember(sales, cost.linkedSaleId) {
                                    cost.linkedSaleId?.let { sid -> sales.firstOrNull { it.id == sid } }
                                }
                                CostListCard(
                                    cost = cost,
                                    linkedSale = linkedSale,
                                    currencyFormat = currencyFormat,
                                    dateFmt = dateFmt,
                                    onEdit = { selectedSubTab = FinancialSubTab.CUSTOS }
                                )
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun MiniOriginBox(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.08f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Text(label, fontSize = 10.5.sp, color = Color(0xFF475569), maxLines = 1)
            Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ReceivedPaymentRowCard(
    entry: ReceivedPaymentEntry,
    currencyFormat: NumberFormat,
    dateFmt: SimpleDateFormat,
    onEditPaymentDate: () -> Unit
) {
    val originColor = Color(entry.origin.colorHex)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEditPaymentDate)
            .testTag("card_received_payment_${entry.id}"),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(originColor, CircleShape)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = entry.documentNumber,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = originColor
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = originColor.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(5.dp)
                        ) {
                            Text(
                                text = entry.origin.label,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = originColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = entry.clientName,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = Color(0xFF0F172A),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${entry.description} • Pago em ${dateFmt.format(Date(entry.paymentDate))} • ${entry.paymentMethodLabel}",
                        fontSize = 11.sp,
                        color = Color(0xFF64748B),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = currencyFormat.format(entry.amount),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color(0xFF059669)
                )
                IconButton(
                    onClick = onEditPaymentDate,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("button_edit_payment_date_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DateRange,
                        contentDescription = "Editar data do pagamento",
                        tint = Color(0xFF059669),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingReceivableRowCard(
    entry: PendingReceivableEntry,
    currencyFormat: NumberFormat,
    dateFmt: SimpleDateFormat
) {
    val originColor = Color(entry.origin.colorHex)
    val statusColor = when (entry.status) {
        PendingReceivableStatus.VENCIDO -> Color(0xFFDC2626)
        PendingReceivableStatus.VENCE_HOJE -> Color(0xFFD97706)
        PendingReceivableStatus.EM_ABERTO -> Color(0xFF0284C7)
    }
    val statusLabel = when (entry.status) {
        PendingReceivableStatus.VENCIDO -> "Vencido (+${entry.daysOverdue.coerceAtLeast(1)}d)"
        PendingReceivableStatus.VENCE_HOJE -> "Vence Hoje"
        PendingReceivableStatus.EM_ABERTO -> "Em Aberto"
    }
    val dateLabel = entry.dueDateMillis?.let { "Venc. ${dateFmt.format(Date(it))}" }
        ?: "Criado ${dateFmt.format(Date(entry.createdDateMillis))}"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("card_pending_receivable_${entry.id}"),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (entry.status == PendingReceivableStatus.VENCIDO) Color(0xFFFECACA) else Color(0xFFE2E8F0))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(statusColor, CircleShape)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = entry.documentNumber,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = originColor
                        )
                        Surface(
                            color = originColor.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(5.dp)
                        ) {
                            Text(
                                text = entry.origin.label,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = originColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Surface(
                            color = statusColor.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(5.dp)
                        ) {
                            Text(
                                text = statusLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    val clientText = if (entry.clientBranch.isNotBlank()) {
                        "${entry.clientName} (${entry.clientBranch})"
                    } else {
                        entry.clientName
                    }
                    Text(
                        text = clientText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = Color(0xFF0F172A),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${entry.description} • $dateLabel",
                        fontSize = 11.sp,
                        color = Color(0xFF64748B),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = currencyFormat.format(entry.amount),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = statusColor
            )
        }
    }
}
