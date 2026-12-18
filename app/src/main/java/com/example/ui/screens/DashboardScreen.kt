package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.Ticket
import com.example.data.model.TicketPriority
import com.example.data.model.TicketStatus
import com.example.ui.components.MonthlyPerformanceChart
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.util.ActiveTimerState
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    tickets: List<Ticket>,
    timerState: ActiveTimerState,
    timersMap: Map<Long, ActiveTimerState> = emptyMap(),
    viewModel: MainViewModel,
    unreadNotifsCount: Int,
    isAdmin: Boolean = true,
    pendingJoinRequestsCount: Int = 0,
    onOpenTeamRequests: () -> Unit = {},
    onOpenNotifications: () -> Unit,
    onOpenTicketDetail: (Ticket) -> Unit,
    onCreateTicketClick: () -> Unit,
    onCreateQuoteClick: () -> Unit = {},
    onOpenSalesClick: () -> Unit = {}
) {
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yy HH:mm", Locale("pt", "BR")) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("TODOS") }
    var ticketToDelete by remember { mutableStateOf<Ticket?>(null) }

    LaunchedEffect(isAdmin) {
        if (!isAdmin && selectedFilter == "FATURA_ABERTA") {
            selectedFilter = "TODOS"
        }
    }

    val filteredTickets = tickets.filter { ticket ->
        val matchesSearch = ticket.title.contains(searchQuery, ignoreCase = true) ||
                ticket.clientName.contains(searchQuery, ignoreCase = true) ||
                ticket.clientBranch.contains(searchQuery, ignoreCase = true) ||
                ticket.ticketNumber.contains(searchQuery, ignoreCase = true)
        val liveSec = timersMap[ticket.id]?.seconds ?: ticket.workedSeconds
        val matchesFilter = when (selectedFilter) {
            "ABERTO" -> ticket.status == TicketStatus.ABERTO
            "EM_ATENDIMENTO" -> ticket.status == TicketStatus.EM_ATENDIMENTO
            "AGUARDANDO" -> ticket.status == TicketStatus.AGUARDANDO
            "CONCLUIDO" -> ticket.status == TicketStatus.CONCLUIDO
            "FATURA_ABERTA" -> ticket.hasOpenInvoiceWithSeconds(liveSec)
            else -> true
        }
        matchesSearch && matchesFilter
    }

    val countOpen = tickets.count { it.status == TicketStatus.ABERTO }
    val countInProgress = tickets.count { it.status == TicketStatus.EM_ATENDIMENTO }
    val countWaiting = tickets.count { it.status == TicketStatus.AGUARDANDO }
    val countCompleted = tickets.count { it.status == TicketStatus.CONCLUIDO }
    val countOpenInvoices = tickets.count { ticket ->
        val liveSec = timersMap[ticket.id]?.seconds ?: ticket.workedSeconds
        ticket.hasOpenInvoiceWithSeconds(liveSec)
    }
    val totalWorkedHours = (tickets.sumOf { it.workedSeconds } / 3600L).coerceAtLeast(0L)

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onCreateTicketClick,
                containerColor = BelottoBluePrimary,
                contentColor = Color.White,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Novo Chamado", fontWeight = FontWeight.Bold) },
                modifier = Modifier.testTag("fab_new_ticket")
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
            // ==================== APP BRANDING HEADER (MATCHING MOCKUP) ====================
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF1F6FB)),
                    shape = RoundedCornerShape(20.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2EAF4))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Square Logo with rounded borders & soft outline
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(14.dp))
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.logo_belotto_horizontal),
                                contentDescription = "Logo Belotto Informática",
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Belotto Informática",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0F172A)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isAdmin) "Painel Técnico & Ordens de Serviço" else "Painel Técnico • Perfil Equipe",
                                fontSize = 12.sp,
                                color = Color(0xFF64748B)
                            )
                        }

                        // Notifications bell button
                        BadgedBox(
                            badge = {
                                if (unreadNotifsCount > 0) {
                                    Badge(containerColor = Color(0xFFEF4444)) {
                                        Text("$unreadNotifsCount")
                                    }
                                }
                            }
                        ) {
                            IconButton(
                                onClick = onOpenNotifications,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            ) {
                                Icon(
                                    Icons.Default.Notifications,
                                    contentDescription = "Notificações",
                                    tint = BelottoBluePrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (isAdmin && pendingJoinRequestsCount > 0) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenTeamRequests() }
                            .testTag("card_dashboard_pending_team_requests"),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7)),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF59E0B))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Default.Person,
                                    contentDescription = null,
                                    tint = Color(0xFFB45309),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "$pendingJoinRequestsCount solicitação(ões) de acesso à equipe aguardando aprovação",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF78350F)
                                )
                            }
                            Text(
                                text = "Revisar",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = BelottoBluePrimary
                            )
                        }
                    }
                }
            }

            // ==================== ACTIVE TIMERS BANNER (IF TICKING) ====================
            val activeTimers = timersMap.values.filter { it.ticketId != null && (it.isRunning || it.seconds > 0) }
                .ifEmpty { if (timerState.ticketId != null) listOf(timerState) else emptyList() }

            if (activeTimers.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        activeTimers.forEach { activeTimer ->
                            val activeTicketId = activeTimer.ticketId ?: return@forEach
                            val hours = activeTimer.seconds / 3600
                            val minutes = (activeTimer.seconds % 3600) / 60
                            val seconds = activeTimer.seconds % 60
                            val formatted = String.format("%02d:%02d:%02d", hours, minutes, seconds)

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val currentTicket = tickets.firstOrNull { it.id == activeTicketId }
                                        if (currentTicket != null) onOpenTicketDetail(currentTicket)
                                    },
                                colors = CardDefaults.cardColors(containerColor = BelottoCyanLight),
                                shape = RoundedCornerShape(14.dp),
                                border = androidx.compose.foundation.BorderStroke(1.5.dp, BelottoCyanAccent)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(if (activeTimer.isRunning) BelottoBluePrimary else Color(0xFFF59E0B)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (activeTimer.isRunning) Icons.Default.PlayArrow else Icons.Default.Refresh,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                text = "${activeTimer.ticketNumber} • ${activeTimer.clientName}",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = BelottoBlueDark,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (activeTimer.isRunning) "Em andamento: $formatted" else "Pausado: $formatted",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (activeTimer.isRunning) Color(0xFF0369A1) else Color(0xFFD97706)
                                            )
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (activeTimer.isRunning) {
                                            IconButton(onClick = { viewModel.pauseTimerForTicket(activeTicketId) }) {
                                                Icon(Icons.Default.Refresh, contentDescription = "Pausar", tint = BelottoBlueDark)
                                            }
                                        } else {
                                            val currentTicket = tickets.firstOrNull { it.id == activeTicketId }
                                            if (currentTicket != null) {
                                                IconButton(onClick = { viewModel.startTimerForTicket(currentTicket) }) {
                                                    Icon(Icons.Default.PlayArrow, contentDescription = "Retomar", tint = BelottoBluePrimary)
                                                }
                                            }
                                        }
                                        IconButton(onClick = { viewModel.stopTimerForTicket(activeTicketId) }) {
                                            Icon(Icons.Default.Check, contentDescription = "Salvar e Parar", tint = Color(0xFF10B981))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ==================== 4 METRICS OVERVIEW CARDS (MATCHING MOCKUP) ====================
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricCardModern(
                        title = "Abertos",
                        value = "$countOpen",
                        icon = Icons.Default.DateRange,
                        iconBg = Color(0xFFFEF3C7),
                        iconTint = Color(0xFFD97706),
                        modifier = Modifier.weight(1f)
                    )
                    MetricCardModern(
                        title = "Em Andamento",
                        value = "$countInProgress",
                        icon = Icons.Default.Build,
                        iconBg = Color(0xFFBAE6FD),
                        iconTint = Color(0xFF0284C7),
                        modifier = Modifier.weight(1f)
                    )
                    MetricCardModern(
                        title = "Concluídos",
                        value = "$countCompleted",
                        icon = Icons.Default.CheckCircle,
                        iconBg = Color(0xFFD1FAE5),
                        iconTint = Color(0xFF10B981),
                        modifier = Modifier.weight(1f)
                    )
                    MetricCardModern(
                        title = "Horas TI",
                        value = "${totalWorkedHours}h",
                        icon = Icons.Default.Refresh,
                        iconBg = Color(0xFFE0E7FF),
                        iconTint = Color(0xFF6366F1),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // ==================== COLLAPSIBLE MONTHLY PERFORMANCE SECTION ====================
            item {
                com.example.ui.components.MonthlyPerformanceCollapsibleSection(tickets = tickets)
            }

            // ==================== SEARCH & FILTERS ====================
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_search_tickets"),
                        placeholder = { Text("Buscar por cliente, equipamento, chamado...", fontSize = 14.sp, color = Color(0xFF64748B)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF64748B)) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = null)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color(0xFFF8FAFC),
                            unfocusedContainerColor = Color(0xFFF8FAFC),
                            focusedBorderColor = Color(0xFFBAE6FD),
                        )
                    )

                    // Filter chips (scrollable horizontally)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val waitingLabel = if (countWaiting > 0) {
                            "${TicketStatus.AGUARDANDO.label} ($countWaiting)"
                        } else {
                            TicketStatus.AGUARDANDO.label
                        }
                        val filterItems = buildList {
                            add("TODOS" to "Todos")
                            if (isAdmin) {
                                add("FATURA_ABERTA" to "Faturas em Aberto ($countOpenInvoices)")
                            }
                            add("ABERTO" to "Abertos")
                            add("EM_ATENDIMENTO" to "Em Atendimento")
                            add("AGUARDANDO" to waitingLabel)
                            add("CONCLUIDO" to "Concluídos")
                        }
                        filterItems.forEach { (key, label) ->
                            val isInvoiceFilter = key == "FATURA_ABERTA"
                            val isWaitingFilter = key == "AGUARDANDO"
                            FilterChip(
                                selected = selectedFilter == key,
                                onClick = { selectedFilter = key },
                                modifier = when {
                                    isInvoiceFilter -> Modifier.testTag("filter_open_invoices")
                                    isWaitingFilter -> Modifier.testTag("filter_waiting_tickets")
                                    else -> Modifier
                                },
                                leadingIcon = if (isInvoiceFilter && countOpenInvoices > 0) {
                                    {
                                        Icon(
                                            Icons.Default.Warning,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = if (selectedFilter == key) Color(0xFFB45309) else Color(0xFFD97706)
                                        )
                                    }
                                } else null,
                                label = { Text(label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (isInvoiceFilter || isWaitingFilter) Color(0xFFFEF3C7) else BelottoCyanLight,
                                    selectedLabelColor = if (isInvoiceFilter || isWaitingFilter) Color(0xFFB45309) else BelottoBluePrimary
                                )
                            )
                        }
                    }
                }
            }

            // ==================== TICKET LIST ====================
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Atendimentos (${filteredTickets.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1E293B)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isAdmin) {
                            FilledTonalButton(
                                onClick = onOpenSalesClick,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color(0xFFECFDF5),
                                    contentColor = Color(0xFF059669)
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("button_dashboard_open_sales")
                            ) {
                                Icon(
                                    Icons.Default.ShoppingCart,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Vendas", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        FilledTonalButton(
                            onClick = onCreateQuoteClick,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = BelottoCyanLight,
                                contentColor = BelottoBluePrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("button_dashboard_new_quote")
                        ) {
                            Icon(
                                Icons.Default.Create,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Orçamento", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (filteredTickets.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Default.Info,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = Color(0xFF94A3B8)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Nenhum chamado encontrado.",
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF64748B)
                            )
                        }
                    }
                }
            } else {
                items(filteredTickets, key = { it.id }) { ticket ->
                    val ticketTimer = timersMap[ticket.id] ?: if (timerState.ticketId == ticket.id) timerState else null
                    val isRunningThis = ticketTimer?.isRunning == true
                    val liveSeconds = ticketTimer?.seconds ?: ticket.workedSeconds
                    val hours = liveSeconds / 3600
                    val minutes = (liveSeconds % 3600) / 60
                    val seconds = liveSeconds % 60
                    val liveDuration = String.format("%02d:%02d:%02d", hours, minutes, seconds)
                    val hasOpenInvoice = ticket.hasOpenInvoiceWithSeconds(liveSeconds)
                    val liveTotalAmount = ticket.totalAmountWithSeconds(liveSeconds)

                    TicketRowCard(
                        ticket = ticket,
                        isRunning = isRunningThis,
                        displayDuration = liveDuration,
                        hasOpenInvoice = isAdmin && hasOpenInvoice,
                        openInvoiceAmountFormatted = if (isAdmin) currencyFormat.format(liveTotalAmount) else "",
                        onOpen = { onOpenTicketDetail(ticket) },
                        onStartTimer = { viewModel.startTimerForTicket(ticket) },
                        onPauseTimer = { viewModel.pauseTimerForTicket(ticket.id) },
                        onDelete = { ticketToDelete = ticket }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(60.dp))
            }
        }
    }

    if (ticketToDelete != null) {
        val target = ticketToDelete!!
        AlertDialog(
            onDismissRequest = { ticketToDelete = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEF4444))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Apagar Chamado?", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text("Deseja realmente apagar o chamado ${target.ticketNumber} (${target.title})? Todos os dados vinculados serão excluídos permanentemente.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteTicket(target.id)
                        ticketToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    modifier = Modifier.testTag("button_confirm_delete_ticket")
                ) {
                    Text("Sim, Apagar")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { ticketToDelete = null },
                    modifier = Modifier.testTag("button_cancel_delete_ticket")
                ) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun MetricCardModern(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconBg: Color,
    iconTint: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF1F6FB)),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2EAF4)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = value,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                fontSize = 11.sp,
                color = Color(0xFF64748B),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TicketRowCard(
    ticket: Ticket,
    isRunning: Boolean,
    displayDuration: String = ticket.formattedDuration,
    hasOpenInvoice: Boolean = ticket.hasOpenInvoice,
    openInvoiceAmountFormatted: String = "",
    onOpen: () -> Unit,
    onStartTimer: () -> Unit,
    onPauseTimer: () -> Unit = {},
    onDelete: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR")) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen() }
            .testTag("ticket_card_${ticket.id}"),
        colors = CardDefaults.cardColors(
            containerColor = if (isRunning) BelottoCyanLight else Color.White
        ),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(
            width = if (isRunning) 1.5.dp else 1.dp,
            color = if (isRunning) BelottoCyanAccent else Color(0xFFE2E8F0)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = ticket.ticketNumber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = BelottoBluePrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color(ticket.priority.colorHex).copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = ticket.priority.label,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(ticket.priority.colorHex)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = when (ticket.status) {
                        TicketStatus.ABERTO -> StatusOpen.copy(alpha = 0.1f)
                        TicketStatus.EM_ATENDIMENTO -> StatusInProgress.copy(alpha = 0.1f)
                        TicketStatus.AGUARDANDO -> StatusWaiting.copy(alpha = 0.1f)
                        TicketStatus.CONCLUIDO -> StatusCompleted.copy(alpha = 0.1f)
                        TicketStatus.CANCELADO -> StatusCancelled.copy(alpha = 0.1f)
                    }
                ) {
                    Text(
                        text = ticket.status.label,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when (ticket.status) {
                            TicketStatus.ABERTO -> StatusOpen
                            TicketStatus.EM_ATENDIMENTO -> StatusInProgress
                            TicketStatus.AGUARDANDO -> StatusWaiting
                            TicketStatus.CONCLUIDO -> StatusCompleted
                            TicketStatus.CANCELADO -> StatusCancelled
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = ticket.title,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = Color(0xFF1E293B),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = if (ticket.clientBranch.isNotBlank()) "${ticket.clientName} • ${ticket.clientBranch}" else ticket.clientName,
                fontSize = 13.sp,
                color = Color(0xFF64748B)
            )

            if (hasOpenInvoice) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFFEF3C7),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF59E0B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = "Alerta de fatura em aberto",
                                tint = Color(0xFFD97706),
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Fatura em aberto",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFB45309)
                            )
                        }
                        if (openInvoiceAmountFormatted.isNotBlank()) {
                            Text(
                                text = openInvoiceAmountFormatted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFB45309)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = Color(0xFFF1F5F9))
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.DateRange,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = Color(0xFF94A3B8)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = dateFormat.format(Date(ticket.createdAt)),
                        fontSize = 11.sp,
                        color = Color(0xFF64748B)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = if (isRunning) BelottoCyanAccent else BelottoBluePrimary
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = displayDuration,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isRunning) BelottoCyanAccent else BelottoBluePrimary
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ticket.status != TicketStatus.CONCLUIDO) {
                        if (isRunning) {
                            TextButton(
                                onClick = onPauseTimer,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = "Pausar",
                                    modifier = Modifier.size(16.dp),
                                    tint = Color(0xFFF59E0B)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    "Pausar",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFF59E0B)
                                )
                            }
                        } else {
                            TextButton(
                                onClick = onStartTimer,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = BelottoBluePrimary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    if (ticket.workedSeconds > 0) "Continuar" else "Iniciar",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BelottoBluePrimary
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Apagar Chamado",
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
