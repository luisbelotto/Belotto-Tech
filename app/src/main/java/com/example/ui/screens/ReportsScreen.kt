package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.Client
import com.example.data.model.sortedAlphabetically
import com.example.data.model.CompanyProfile
import com.example.data.model.Ticket
import android.widget.Toast
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.List
import com.example.data.model.TicketStatus
import com.example.ui.components.BranchAttendanceChartCard
import com.example.ui.components.MonthYearPickerDialog
import com.example.ui.components.MonthlyPerformanceChart
import com.example.ui.components.ProblemTypeChartsSection
import com.example.ui.components.ProblemTypeOverviewChartCard
import com.example.ui.components.aggregateTicketsByBranch
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import com.example.util.ExportHelper
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

internal enum class ReportViewMode {
    OVERVIEW,
    PROBLEM_TYPE
}

internal enum class ReportPaymentFilter {
    ALL,
    OPEN_INVOICES,
    PAID
}

internal fun isTicketPaidInvoice(ticket: Ticket): Boolean =
    ticket.isPaid && ticket.status != TicketStatus.CANCELADO && ticket.totalAmount > 0.009

internal fun resolveAvailableBranches(
    selectedClient: Client?,
    tickets: List<Ticket>
): List<String> {
    if (selectedClient == null) return emptyList()
    return (selectedClient.branches + tickets.filter { it.clientId == selectedClient.id }.map { it.clientBranch })
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
}

internal fun filterTicketsByPayment(
    tickets: List<Ticket>,
    paymentFilter: ReportPaymentFilter
): List<Ticket> = when (paymentFilter) {
    ReportPaymentFilter.ALL -> tickets
    ReportPaymentFilter.OPEN_INVOICES -> tickets.filter { it.hasOpenInvoice }
    ReportPaymentFilter.PAID -> tickets.filter { isTicketPaidInvoice(it) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    tickets: List<Ticket>,
    clients: List<Client> = emptyList(),
    companyProfile: CompanyProfile,
    isAdmin: Boolean = true
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }

    val initialCal = remember { Calendar.getInstance() }
    var selectedPeriod by remember { mutableStateOf("MÊS") }
    var selectedMonth by remember { mutableStateOf(initialCal.get(Calendar.MONTH)) }
    var selectedYear by remember { mutableStateOf(initialCal.get(Calendar.YEAR)) }
    var selectedClientId by remember { mutableStateOf<Long?>(null) } // null = Todos os clientes
    var selectedBranch by remember { mutableStateOf<String?>(null) }
    var paymentFilter by remember { mutableStateOf(ReportPaymentFilter.ALL) }
    var hideValues by remember { mutableStateOf(false) }
    var reportViewMode by remember { mutableStateOf(ReportViewMode.OVERVIEW) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showMonthPickerDialog by remember { mutableStateOf(false) }
    var expandedClientDropdown by remember { mutableStateOf(false) }

    val effectiveHideValues = if (!isAdmin) true else hideValues
    val effectivePaymentFilter = if (!isAdmin) ReportPaymentFilter.ALL else paymentFilter

    val selectedClient = clients.firstOrNull { it.id == selectedClientId }
    val availableBranches = remember(selectedClient, tickets) {
        resolveAvailableBranches(selectedClient, tickets)
    }

    val monthYearLabel = remember(selectedMonth, selectedYear) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.YEAR, selectedYear)
            set(Calendar.MONTH, selectedMonth)
        }
        val raw = SimpleDateFormat("MMMM/yyyy", Locale("pt", "BR")).format(cal.time)
        raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("pt", "BR")) else it.toString() }
    }

    val currentMonthYearLabel = remember {
        val raw = SimpleDateFormat("MMMM/yyyy", Locale("pt", "BR")).format(initialCal.time)
        raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("pt", "BR")) else it.toString() }
    }

    val periodDisplayLabel = when (selectedPeriod) {
        "MÊS" -> monthYearLabel
        "ÚLTIMOS 30 DIAS" -> "Últimos 30 dias ($currentMonthYearLabel)"
        else -> "Todos ($currentMonthYearLabel)"
    }
    val exportPeriodLabel = buildString {
        append(periodDisplayLabel)
        if (selectedClient != null && selectedBranch != null) append(" • Loja/Filial: $selectedBranch")
        when (effectivePaymentFilter) {
            ReportPaymentFilter.OPEN_INVOICES -> append(" • Faturas em Aberto")
            ReportPaymentFilter.PAID -> append(" • Pagos")
            ReportPaymentFilter.ALL -> Unit
        }
        if (effectiveHideValues) append(" • Sem valores")
    }

    val periodAndClientFiltered = tickets.filter { ticket ->
        val matchesClient = selectedClientId == null || ticket.clientId == selectedClientId
        val matchesBranch = selectedClient == null || selectedBranch == null || ticket.clientBranch.equals(selectedBranch, ignoreCase = true)

        val now = Calendar.getInstance()
        val ticketCal = Calendar.getInstance().apply { timeInMillis = ticket.createdAt }
        val matchesPeriod = when (selectedPeriod) {
            "MÊS" -> {
                ticketCal.get(Calendar.MONTH) == selectedMonth &&
                        ticketCal.get(Calendar.YEAR) == selectedYear
            }
            "ÚLTIMOS 30 DIAS" -> {
                val thirtyDaysAgo = now.timeInMillis - (30L * 24 * 3600 * 1000)
                ticket.createdAt >= thirtyDaysAgo
            }
            else -> true
        }
        matchesClient && matchesBranch && matchesPeriod
    }

    val openInvoicesCount = periodAndClientFiltered.count { it.hasOpenInvoice }
    val paidInvoicesCount = periodAndClientFiltered.count { isTicketPaidInvoice(it) }
    val filtered = filterTicketsByPayment(periodAndClientFiltered, effectivePaymentFilter)
    val hasBranchesInFiltered = remember(filtered) { aggregateTicketsByBranch(filtered).isNotEmpty() }

    val totalHoursSeconds = filtered.sumOf { it.workedSeconds }
    val totalRevenue = filtered.sumOf { it.totalAmount }
    val completedCount = filtered.count { it.status == TicketStatus.CONCLUIDO }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Relatórios de Atendimento", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(
                        onClick = { showExportDialog = true },
                        modifier = Modifier.testTag("button_export_reports_menu")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Exportar Relatório PDF")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.White,
                    titleContentColor = BelottoBluePrimary
                )
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(BackgroundLight),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Logo in Report header (Per user prompt: "Alterar logotipo nos relatórios de atendimentos")
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.logo_belotto_horizontal),
                            contentDescription = "Belotto Informática",
                            modifier = Modifier
                                .height(44.dp)
                                .widthIn(max = 220.dp)
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Text(companyProfile.companyName, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(companyProfile.technicianName, fontSize = 11.sp, color = Color(0xFF64748B))
                            Text(
                                text = "Período: $periodDisplayLabel",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BelottoBluePrimary
                            )
                        }
                    }
                }
            }

            // Filter Selectors: Period and Client
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Period Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "MÊS" to "Mês ($monthYearLabel)",
                            "ÚLTIMOS 30 DIAS" to "Últimos 30 Dias",
                            "TODOS" to "Todos"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = selectedPeriod == key,
                                onClick = { selectedPeriod = key },
                                label = { Text(label, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BelottoCyanLight,
                                    selectedLabelColor = BelottoBluePrimary
                                )
                            )
                        }
                    }

                    // Month/Year navigation bar when filtering by Month
                    if (selectedPeriod == "MÊS") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                IconButton(
                                    onClick = {
                                        if (selectedMonth == Calendar.JANUARY) {
                                            selectedMonth = Calendar.DECEMBER
                                            selectedYear -= 1
                                        } else {
                                            selectedMonth -= 1
                                        }
                                    }
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = "Mês anterior",
                                        tint = BelottoBluePrimary
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("button_pick_report_month")
                                        .clickable { showMonthPickerDialog = true }
                                ) {
                                    Icon(
                                        Icons.Default.DateRange,
                                        contentDescription = null,
                                        tint = BelottoBluePrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Mês: $monthYearLabel",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF0F172A)
                                    )
                                    Icon(
                                        Icons.Default.ArrowDropDown,
                                        contentDescription = "Escolher mês do relatório",
                                        tint = BelottoBluePrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        if (selectedMonth == Calendar.DECEMBER) {
                                            selectedMonth = Calendar.JANUARY
                                            selectedYear += 1
                                        } else {
                                            selectedMonth += 1
                                        }
                                    }
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = "Próximo mês",
                                        tint = BelottoBluePrimary
                                    )
                                }
                            }
                        }
                    }

                    // Open Invoices & Paid Filter Chips (Admin only; Members see attendance-only badge)
                    if (isAdmin) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = paymentFilter == ReportPaymentFilter.OPEN_INVOICES,
                                onClick = {
                                    paymentFilter = if (paymentFilter == ReportPaymentFilter.OPEN_INVOICES) {
                                        ReportPaymentFilter.ALL
                                    } else {
                                        ReportPaymentFilter.OPEN_INVOICES
                                    }
                                },
                                modifier = Modifier.testTag("filter_open_invoices"),
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Warning,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = if (paymentFilter == ReportPaymentFilter.OPEN_INVOICES) Color(0xFFB45309) else Color(0xFFD97706)
                                    )
                                },
                                label = {
                                    Text(
                                        "Somente Faturas em Aberto ($openInvoicesCount)",
                                        fontSize = 12.sp,
                                        fontWeight = if (paymentFilter == ReportPaymentFilter.OPEN_INVOICES) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFFFEF3C7),
                                    selectedLabelColor = Color(0xFFB45309)
                                )
                            )

                            FilterChip(
                                selected = paymentFilter == ReportPaymentFilter.PAID,
                                onClick = {
                                    paymentFilter = if (paymentFilter == ReportPaymentFilter.PAID) {
                                        ReportPaymentFilter.ALL
                                    } else {
                                        ReportPaymentFilter.PAID
                                    }
                                },
                                modifier = Modifier.testTag("filter_paid_invoices"),
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = if (paymentFilter == ReportPaymentFilter.PAID) Color(0xFF047857) else Color(0xFF10B981)
                                    )
                                },
                                label = {
                                    Text(
                                        "Pagos ($paidInvoicesCount)",
                                        fontSize = 12.sp,
                                        fontWeight = if (paymentFilter == ReportPaymentFilter.PAID) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFFD1FAE5),
                                    selectedLabelColor = Color(0xFF047857)
                                )
                            )

                            FilterChip(
                                selected = hideValues,
                                onClick = { hideValues = !hideValues },
                                modifier = Modifier.testTag("filter_hide_values"),
                                leadingIcon = {
                                    if (hideValues) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = BelottoBluePrimary
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        "Sem valores",
                                        fontSize = 12.sp,
                                        fontWeight = if (hideValues) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BelottoCyanLight,
                                    selectedLabelColor = BelottoBluePrimary
                                )
                            )
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BelottoCyanLight,
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFBAE6FD)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("banner_reports_member_no_values")
                        ) {
                            Text(
                                text = "Modo Equipe • Somente relatórios de atendimento (sem valores)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BelottoBluePrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    // Client Selection (inline expandable card, avoids PopupWindow transaction issues)
                    val currentSelectedClient = clients.firstOrNull { it.id == selectedClientId }
                    val currentClientName = currentSelectedClient?.name ?: "Todos os Clientes (Geral)"
                    val currentClientLogo = currentSelectedClient?.logoFilePath?.let { java.io.File(it) }?.takeIf { it.exists() }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedClientDropdown = !expandedClientDropdown },
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (expandedClientDropdown) BelottoBluePrimary else Color(0xFFCBD5E1)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (currentClientLogo != null) {
                                    Surface(
                                        modifier = Modifier.size(34.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xFFF8FAFC),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                                    ) {
                                        coil.compose.AsyncImage(
                                            model = currentClientLogo,
                                            contentDescription = "Logo de $currentClientName",
                                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(3.dp)
                                        )
                                    }
                                } else {
                                    Icon(
                                        Icons.Default.Person,
                                        contentDescription = null,
                                        tint = BelottoBluePrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text("Filtrar por Cliente", fontSize = 11.sp, color = Color(0xFF64748B))
                                    Text(
                                        text = currentClientName,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF0F172A)
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (selectedClientId != null) {
                                    IconButton(
                                        onClick = {
                                            selectedClientId = null
                                            selectedBranch = null
                                            expandedClientDropdown = false
                                        },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Clear,
                                            contentDescription = "Limpar filtro de cliente",
                                            tint = Color(0xFF64748B),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Icon(
                                    Icons.Default.ArrowDropDown,
                                    contentDescription = "Selecionar cliente",
                                    tint = BelottoBluePrimary,
                                    modifier = Modifier.rotate(if (expandedClientDropdown) 180f else 0f)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = expandedClientDropdown) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedClientId = null
                                            selectedBranch = null
                                            expandedClientDropdown = false
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "Todos os Clientes (Relatório Geral)",
                                        fontSize = 14.sp,
                                        fontWeight = if (selectedClientId == null) FontWeight.Bold else FontWeight.Normal,
                                        color = if (selectedClientId == null) BelottoBluePrimary else Color(0xFF1E293B)
                                    )
                                    if (selectedClientId == null) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = BelottoBluePrimary, modifier = Modifier.size(18.dp))
                                    }
                                }

                                clients.sortedAlphabetically().forEach { client ->
                                    HorizontalDivider(color = Color(0xFFF1F5F9))
                                    val isSelected = selectedClientId == client.id
                                    val itemLogoFile = client.logoFilePath?.let { java.io.File(it) }?.takeIf { it.exists() }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedClientId = client.id
                                                selectedBranch = null
                                                expandedClientDropdown = false
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (itemLogoFile != null) {
                                                Surface(
                                                    modifier = Modifier.size(28.dp),
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = Color(0xFFF8FAFC),
                                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                                                ) {
                                                    coil.compose.AsyncImage(
                                                        model = itemLogoFile,
                                                        contentDescription = "Logo de ${client.name}",
                                                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .padding(2.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    client.name,
                                                    fontSize = 14.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (isSelected) BelottoBluePrimary else Color(0xFF1E293B)
                                                )
                                                if (client.branches.isNotEmpty()) {
                                                    Text(
                                                        "Lojas/Filiais: ${client.branches.joinToString(", ")}",
                                                        fontSize = 11.sp,
                                                        color = BelottoBluePrimary
                                                    )
                                                } else if (client.document.isNotBlank()) {
                                                    Text(client.document, fontSize = 11.sp, color = Color(0xFF94A3B8))
                                                }
                                            }
                                        }
                                        if (isSelected) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = BelottoBluePrimary, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Store / Branch Filter Chips (only shown when a specific client with branches is selected)
                    if (selectedClient != null && availableBranches.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = selectedBranch == null,
                                onClick = { selectedBranch = null },
                                label = { Text("Todas as Lojas/Filiais", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BelottoCyanLight,
                                    selectedLabelColor = BelottoBluePrimary
                                )
                            )
                            availableBranches.forEach { branchName ->
                                FilterChip(
                                    selected = selectedBranch == branchName,
                                    onClick = {
                                        selectedBranch = if (selectedBranch == branchName) null else branchName
                                    },
                                    label = { Text(branchName, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = BelottoCyanLight,
                                        selectedLabelColor = BelottoBluePrimary
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // Report View Mode Selector (Visão Geral vs Gráficos por Tipo de Problema)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val isOverview = reportViewMode == ReportViewMode.OVERVIEW
                        val isProblemType = reportViewMode == ReportViewMode.PROBLEM_TYPE

                        Surface(
                            onClick = { reportViewMode = ReportViewMode.OVERVIEW },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .testTag("tab_report_overview"),
                            shape = RoundedCornerShape(10.dp),
                            color = if (isOverview) BelottoCyanLight else Color.Transparent
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.List,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = if (isOverview) BelottoBluePrimary else Color(0xFF64748B)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Visão Geral",
                                    fontSize = 12.sp,
                                    fontWeight = if (isOverview) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isOverview) BelottoBluePrimary else Color(0xFF475569)
                                )
                            }
                        }

                        Surface(
                            onClick = { reportViewMode = ReportViewMode.PROBLEM_TYPE },
                            modifier = Modifier
                                .weight(1.25f)
                                .heightIn(min = 44.dp)
                                .testTag("tab_report_problem_type"),
                            shape = RoundedCornerShape(10.dp),
                            color = if (isProblemType) BelottoCyanLight else Color.Transparent
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Build,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = if (isProblemType) BelottoBluePrimary else Color(0xFF64748B)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Por Tipo de Problema",
                                    fontSize = 12.sp,
                                    fontWeight = if (isProblemType) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isProblemType) BelottoBluePrimary else Color(0xFF475569)
                                )
                            }
                        }
                    }
                }
            }

            // KPI Cards
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!effectiveHideValues) {
                        Card(
                            modifier = Modifier.weight(1f),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = when (effectivePaymentFilter) {
                                        ReportPaymentFilter.OPEN_INVOICES -> "Total em Aberto"
                                        ReportPaymentFilter.PAID -> "Total Pago"
                                        ReportPaymentFilter.ALL -> "Total Faturado"
                                    },
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B)
                                )
                                Text(
                                    text = currencyFormat.format(totalRevenue),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = when (effectivePaymentFilter) {
                                        ReportPaymentFilter.OPEN_INVOICES -> Color(0xFFB45309)
                                        ReportPaymentFilter.PAID -> Color(0xFF047857)
                                        ReportPaymentFilter.ALL -> BelottoBluePrimary
                                    }
                                )
                            }
                        }
                    }

                    Card(
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Horas Trabalhadas", fontSize = 11.sp, color = Color(0xFF64748B))
                            val h = totalHoursSeconds / 3600
                            val m = (totalHoursSeconds % 3600) / 60
                            Text("${h}h ${m}m", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E293B))
                        }
                    }

                    Card(
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Atendimentos", fontSize = 11.sp, color = Color(0xFF64748B))
                            Text("${filtered.size} ($completedCount ok)", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                        }
                    }
                }
            }

            if (reportViewMode == ReportViewMode.PROBLEM_TYPE) {
                item {
                    ProblemTypeChartsSection(
                        tickets = filtered,
                        includeValues = !effectiveHideValues,
                        onExportProblemTypePdf = {
                            val ok = ExportHelper.shareProblemTypeChartReport(
                                context = context,
                                tickets = filtered,
                                client = selectedClient,
                                periodLabel = exportPeriodLabel,
                                company = companyProfile,
                                includeValues = !effectiveHideValues
                            )
                            if (!ok) {
                                Toast.makeText(
                                    context,
                                    "Não há chamados suficientes para gerar o relatório.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    )
                }
            } else {
                // Chart: Monthly Performance
                item {
                    MonthlyPerformanceChart(tickets = filtered)
                }

                // Chart: Problem Types in General Attendance Overview
                item {
                    ProblemTypeOverviewChartCard(
                        tickets = filtered,
                        onOpenFullAnalysis = { reportViewMode = ReportViewMode.PROBLEM_TYPE }
                    )
                }

                // Chart: Attendance by Branch (only shown when branches exist)
                if (hasBranchesInFiltered) {
                    item {
                        BranchAttendanceChartCard(
                            tickets = filtered,
                            includeValues = !effectiveHideValues
                        )
                    }
                }

                // Report Table
                item {
                    Text("Detalhamento por Chamado", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }

                items(filtered) { ticket ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            width = 1.dp,
                            color = if (isAdmin && ticket.hasOpenInvoice) Color(0xFFF59E0B) else Color(0xFFE2E8F0)
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${ticket.ticketNumber} • ${ticket.clientName}", fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                if (!effectiveHideValues) {
                                    Text(
                                        currencyFormat.format(ticket.totalAmount),
                                        fontWeight = FontWeight.Bold,
                                        color = if (ticket.hasOpenInvoice) Color(0xFFB45309) else BelottoBluePrimary
                                    )
                                }
                            }
                            if (ticket.clientBranch.isNotBlank()) {
                                Text(
                                    text = "Loja / Filial: ${ticket.clientBranch}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BelottoBluePrimary
                                )
                            }
                            Text(ticket.title, fontSize = 12.sp, color = Color(0xFF475569))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Duração: ${ticket.formattedDuration}", fontSize = 11.sp, color = Color(0xFF94A3B8))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (isAdmin) {
                                        if (ticket.hasOpenInvoice) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = Color(0xFFFEF3C7)
                                            ) {
                                                Text(
                                                    text = "Fatura em aberto",
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFB45309)
                                                )
                                            }
                                        } else if (isTicketPaidInvoice(ticket)) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = Color(0xFFD1FAE5)
                                            ) {
                                                Text(
                                                    text = "Pago",
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFF047857)
                                                )
                                            }
                                        }
                                    }
                                    Text(dateFormat.format(Date(ticket.createdAt)), fontSize = 11.sp, color = Color(0xFF94A3B8))
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(30.dp))
            }
        }
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            containerColor = Color.White,
            title = {
                Text(
                    text = "Exportar Relatório em PDF",
                    fontWeight = FontWeight.Bold,
                    color = BelottoBluePrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Escolha o formato de relatório que deseja gerar para os filtros selecionados:",
                        fontSize = 13.sp,
                        color = Color(0xFF475569)
                    )

                    if (isAdmin) {
                        Surface(
                            onClick = { hideValues = !hideValues },
                            shape = RoundedCornerShape(12.dp),
                            color = if (hideValues) Color(0xFFF0F9FF) else Color(0xFFF8FAFC),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (hideValues) BelottoBluePrimary else Color(0xFFE2E8F0)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Gerar relatório sem valores",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = Color(0xFF0F172A)
                                    )
                                    Text(
                                        text = "Ocultar valores monetários (R$) no PDF",
                                        fontSize = 11.sp,
                                        color = Color(0xFF64748B)
                                    )
                                }
                                Switch(
                                    checked = hideValues,
                                    onCheckedChange = { hideValues = it },
                                    modifier = Modifier.testTag("switch_export_without_values")
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Perfil Equipe: os relatórios em PDF serão gerados exclusivamente sem valores monetários.",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = BelottoBluePrimary
                        )
                    }

                    Card(
                        onClick = {
                            showExportDialog = false
                            val ok = ExportHelper.shareProblemTypeChartReport(
                                context = context,
                                tickets = filtered,
                                client = selectedClient,
                                periodLabel = exportPeriodLabel,
                                company = companyProfile,
                                includeValues = !effectiveHideValues
                            )
                            if (!ok) {
                                Toast.makeText(
                                    context,
                                    "Nenhum chamado encontrado para gerar o relatório com gráficos.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_option_problem_type_pdf"),
                        colors = CardDefaults.cardColors(containerColor = BelottoCyanLight),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF7DD3FC))
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Gráficos por Tipo de Problema (PDF)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = BelottoBluePrimary
                            )
                            Text(
                                text = if (effectiveHideValues) {
                                    "Gráfico de rosca, barras e tabela por categoria (sem valores)."
                                } else {
                                    "Gera gráfico de rosca, barras comparativas e tabela analítica por categoria."
                                },
                                fontSize = 11.sp,
                                color = Color(0xFF334155)
                            )
                        }
                    }

                    Card(
                        onClick = {
                            showExportDialog = false
                            if (selectedClient != null) {
                                ExportHelper.shareClientAttendanceReport(
                                    context = context,
                                    tickets = filtered,
                                    client = selectedClient,
                                    periodLabel = exportPeriodLabel,
                                    company = companyProfile,
                                    includeValues = !effectiveHideValues
                                )
                            } else {
                                ExportHelper.shareGeneralReport(
                                    context = context,
                                    tickets = filtered,
                                    periodLabel = exportPeriodLabel,
                                    company = companyProfile,
                                    includeValues = !effectiveHideValues
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_option_standard_pdf"),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Relatório Geral / Atendimentos (PDF)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                text = when {
                                    effectiveHideValues && hasBranchesInFiltered ->
                                        "Gráficos por tipo de problemas e por filial, mais atendimentos sem valores."
                                    effectiveHideValues ->
                                        "Gráfico por tipo de problemas e lista de atendimentos sem valores."
                                    hasBranchesInFiltered ->
                                        "Inclui gráficos por tipo de problemas e por filial, com horários e valores."
                                    else ->
                                        "Inclui gráfico por tipo de problemas e lista completa com horários e valores."
                                },
                                fontSize = 11.sp,
                                color = Color(0xFF64748B)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExportDialog = false }) {
                    Text("Fechar")
                }
            }
        )
    }

    if (showMonthPickerDialog) {
        MonthYearPickerDialog(
            initialMonth = selectedMonth,
            initialYear = selectedYear,
            onDismiss = { showMonthPickerDialog = false },
            onSelectMonthYear = { month, year ->
                selectedMonth = month
                selectedYear = year
                selectedPeriod = "MÊS"
                showMonthPickerDialog = false
            }
        )
    }
}
