package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.example.R
import com.example.data.model.CompanyProfile
import com.example.data.model.Ticket
import com.example.data.model.TicketPriority
import com.example.data.model.TicketStatus
import com.example.ui.components.PaymentDateEditCard
import com.example.ui.components.openPaymentDatePicker
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.util.ActiveTimerState
import com.example.util.ExportHelper
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketDetailScreen(
    ticket: Ticket,
    companyProfile: CompanyProfile,
    viewModel: MainViewModel,
    timerState: ActiveTimerState,
    timersMap: Map<Long, ActiveTimerState> = emptyMap(),
    isAdmin: Boolean = true,
    onBack: () -> Unit,
    onEditTicket: (Ticket) -> Unit,
    onOpenInvoice: (Ticket) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")) }
    val allClients by viewModel.clients.collectAsState()
    val matchedClient = remember(allClients, ticket.clientId, ticket.clientName) {
        allClients.firstOrNull { c ->
            (ticket.clientId > 0L && c.id == ticket.clientId) ||
                c.name.equals(ticket.clientName, ignoreCase = true)
        }
    }

    val ticketTimer = timersMap[ticket.id] ?: if (timerState.ticketId == ticket.id) timerState else null
    val isTrackingThisTicket = ticketTimer != null
    val isTimerRunning = ticketTimer?.isRunning == true

    val displaySeconds = ticketTimer?.seconds ?: ticket.workedSeconds
    val hours = displaySeconds / 3600
    val minutes = (displaySeconds % 3600) / 60
    val seconds = displaySeconds % 60
    val formattedDuration = String.format("%02d:%02d:%02d", hours, minutes, seconds)
    val liveLaborCost = (displaySeconds / 3600.0) * ticket.hourlyRate
    val liveTotalAmount = ticket.totalAmountWithSeconds(displaySeconds)
    val hasOpenInvoice = ticket.hasOpenInvoiceWithSeconds(displaySeconds)

    var showManualTimeDialog by remember { mutableStateOf(false) }

    var showCompleteConfirmDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showRatShareDialog by remember { mutableStateOf(false) }
    var showReceiptDialog by remember { mutableStateOf(false) }
    var showStatusChangeDialog by remember { mutableStateOf(false) }
    var selectedPhotoPath by remember { mutableStateOf<String?>(null) }
    var currentCameraUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val photoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            val savedPaths = uris.mapNotNull { uri ->
                com.example.util.PhotoHelper.saveUriToFile(context, uri)
            }
            if (savedPaths.isNotEmpty()) {
                val updatedTicket = ticket.copy(photos = ticket.photos + savedPaths)
                viewModel.updateTicket(updatedTicket)
            }
        }
    }

    val cameraLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && currentCameraUri != null) {
            val savedPath = com.example.util.PhotoHelper.saveUriToFile(context, currentCameraUri!!)
            if (savedPath != null) {
                val updatedTicket = ticket.copy(photos = ticket.photos + listOf(savedPath))
                viewModel.updateTicket(updatedTicket)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(ticket.ticketNumber, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            if (ticket.clientBranch.isNotBlank()) "${ticket.clientName} • ${ticket.clientBranch}" else ticket.clientName,
                            fontSize = 12.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                actions = {
                    IconButton(onClick = { onEditTicket(ticket) }) {
                        Icon(Icons.Default.Edit, contentDescription = "Editar")
                    }
                    IconButton(
                        onClick = {
                            if (isAdmin) {
                                ExportHelper.shareWorkOrderReport(context, ticket, companyProfile, matchedClient)
                            } else {
                                showRatShareDialog = true
                            }
                        }
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Compartilhar Relatório")
                    }
                    IconButton(
                        onClick = { showDeleteConfirmDialog = true },
                        modifier = Modifier.testTag("button_delete_ticket")
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Apagar Chamado",
                            tint = Color(0xFFEF4444)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.White,
                    titleContentColor = BelottoBluePrimary
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(BackgroundLight)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ==================== OPEN INVOICE ALERT BANNER ====================
            if (isAdmin && hasOpenInvoice) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("alert_open_invoice"),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7)),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, Color(0xFFF59E0B))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = "Alerta de fatura em aberto",
                                tint = Color(0xFFD97706),
                                modifier = Modifier.size(24.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Alerta: Fatura em Aberto",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = Color(0xFF92400E)
                                )
                                Text(
                                    text = "Valores a receber: ${currencyFormat.format(liveTotalAmount)} • Pagamento pendente",
                                    fontSize = 12.sp,
                                    color = Color(0xFFB45309)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onOpenInvoice(ticket) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFD97706))
                            ) {
                                Text("Abrir Fatura", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF92400E))
                            }
                            Button(
                                onClick = {
                                    viewModel.updateTicket(
                                        ticket.copy(
                                            isPaid = true,
                                            paidAt = ticket.paidAt ?: System.currentTimeMillis()
                                        )
                                    )
                                    showReceiptDialog = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("button_detail_mark_paid"),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Marcar Pago", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // ==================== STOPWATCH / TIMER HEADER CARD ====================
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (isTimerRunning) BelottoCyanLight else Color.White
                ),
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(
                    width = if (isTimerRunning) 2.dp else 1.dp,
                    color = if (isTimerRunning) BelottoCyanAccent else Color(0xFFE2E8F0)
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isTimerRunning) Color(0xFF10B981) else Color(0xFF94A3B8)
                                    )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isTimerRunning) "CRONÔMETRO ATIVO (EM BACKGROUND)" else "CRONÔMETRO DE ATENDIMENTO",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isTimerRunning) BelottoBluePrimary else Color(0xFF64748B)
                            )
                        }

                        // Status badge (Clickable to switch between Aberto, Em Andamento, Aguardando, Concluído, Cancelado)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = when (ticket.status) {
                                TicketStatus.ABERTO -> StatusOpen.copy(alpha = 0.15f)
                                TicketStatus.EM_ATENDIMENTO -> StatusInProgress.copy(alpha = 0.15f)
                                TicketStatus.AGUARDANDO -> StatusWaiting.copy(alpha = 0.15f)
                                TicketStatus.CONCLUIDO -> StatusCompleted.copy(alpha = 0.15f)
                                TicketStatus.CANCELADO -> StatusCancelled.copy(alpha = 0.15f)
                            },
                            modifier = Modifier.clickable { showStatusChangeDialog = true }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = ticket.status.label,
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
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    Icons.Default.ArrowDropDown,
                                    contentDescription = "Mudar Status",
                                    tint = when (ticket.status) {
                                        TicketStatus.ABERTO -> StatusOpen
                                        TicketStatus.EM_ATENDIMENTO -> StatusInProgress
                                        TicketStatus.AGUARDANDO -> StatusWaiting
                                        TicketStatus.CONCLUIDO -> StatusCompleted
                                        TicketStatus.CANCELADO -> StatusCancelled
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Timer Big Text with Click to Edit
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showManualTimeDialog = true }
                            .padding(vertical = 2.dp)
                    ) {
                        Text(
                            text = formattedDuration,
                            fontSize = 38.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isTimerRunning) BelottoBluePrimary else Color(0xFF1E293B),
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = "Editar tempo de atendimento",
                            tint = BelottoBluePrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (isAdmin) {
                        Text(
                            text = "Valor/Hora: ${currencyFormat.format(ticket.hourlyRate)}  •  Subtotal Mão de Obra: ${currencyFormat.format((displaySeconds / 3600.0) * ticket.hourlyRate)}",
                            fontSize = 12.sp,
                            color = Color(0xFF64748B)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Stopwatch Controls - Immediately available to start!
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!isTimerRunning) {
                            // Instant Start / Resume button
                            Button(
                                onClick = { viewModel.startTimerForTicket(ticket) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("button_start_timer"),
                                colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (ticket.workedSeconds > 0) "Continuar" else "Iniciar")
                            }

                            // Manual time edit button
                            OutlinedButton(
                                onClick = { showManualTimeDialog = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = BelottoBluePrimary)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ajustar Tempo")
                            }
                        } else {
                            // Running controls: Pause and Stop specifically for this ticket
                            Button(
                                onClick = { viewModel.pauseTimerForTicket(ticket.id) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("button_pause_timer"),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pausar")
                            }

                            OutlinedButton(
                                onClick = { viewModel.stopTimerForTicket(ticket.id) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("button_stop_timer"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color(0xFFEF4444))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Parar & Salvar", color = Color(0xFFEF4444))
                            }

                            IconButton(
                                onClick = { showManualTimeDialog = true },
                                modifier = Modifier.size(42.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Editar Tempo", tint = BelottoBluePrimary)
                            }
                        }
                    }
                }
            }

            // ==================== TICKET DETAILS CARD ====================
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = ticket.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1E293B)
                    )

                    if (ticket.clientBranch.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(16.dp), tint = BelottoBluePrimary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Loja / Filial: ${ticket.clientBranch}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BelottoBluePrimary
                            )
                        }
                    }

                    if (ticket.equipment.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp), tint = BelottoBluePrimary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Equipamento: ${ticket.equipment}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF334155)
                            )
                        }
                    }

                    if (ticket.description.isNotBlank()) {
                        Text(
                            text = ticket.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF475569)
                        )
                    }

                    HorizontalDivider(color = Color(0xFFF1F5F9))

                    // Dates Info
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Abertura", fontSize = 11.sp, color = Color(0xFF94A3B8))
                            Text(dateFormat.format(Date(ticket.createdAt)), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Prioridade", fontSize = 11.sp, color = Color(0xFF94A3B8))
                            Text(
                                text = ticket.priority.label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(ticket.priority.colorHex)
                            )
                        }
                    }

                    if (ticket.technicianNotes.isNotBlank()) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("Solução aplicada:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(ticket.technicianNotes, fontSize = 13.sp, color = Color(0xFF334155))
                            }
                        }
                    }
                }
            }

            // ==================== PHOTOS & ATTACHMENTS CARD ====================
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Share, contentDescription = null, tint = BelottoBluePrimary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Fotos & Evidências (${ticket.photos.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1E293B)
                            )
                        }
                    }

                    Text(
                        text = "Registre fotos do equipamento, número de série, peças ou comprovantes via câmera ou arquivos.",
                        fontSize = 12.sp,
                        color = Color(0xFF64748B)
                    )

                    // Action buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val (uri, _) = com.example.util.PhotoHelper.createTempPictureUri(context)
                                currentCameraUri = uri
                                cameraLauncher.launch(uri)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Tirar Foto", fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    androidx.activity.result.PickVisualMediaRequest(
                                        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Galeria/Arquivo", fontSize = 12.sp)
                        }
                    }

                    if (ticket.photos.isNotEmpty()) {
                        androidx.compose.foundation.lazy.LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(ticket.photos.size) { idx ->
                                val photoPath = ticket.photos[idx]
                                val photoFile = remember(photoPath) { java.io.File(photoPath) }
                                val photoExists = remember(photoPath) { photoFile.exists() }
                                Box(
                                    modifier = Modifier
                                        .size(96.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFFF1F5F9))
                                        .clickable { selectedPhotoPath = photoPath }
                                ) {
                                    if (photoExists) {
                                        coil.compose.AsyncImage(
                                            model = photoFile,
                                            contentDescription = "Foto ${idx + 1}",
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                        )
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                Icons.Default.Phone,
                                                contentDescription = "Salvo no aparelho de origem",
                                                tint = Color(0xFF64748B),
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "Salvo no aparelho de origem",
                                                fontSize = 9.sp,
                                                lineHeight = 10.sp,
                                                color = Color(0xFF475569)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            val updatedList = ticket.photos.filterIndexed { i, _ -> i != idx }
                                            viewModel.updateTicket(ticket.copy(photos = updatedList))
                                        },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(24.dp)
                                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(bottomStart = 8.dp))
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remover",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ==================== FINANCIAL BREAKDOWN / MEMBER RAT CARD ====================
            if (isAdmin) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Orçamento & Faturamento",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1E293B)
                            )
                            if (hasOpenInvoice) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFFEF3C7),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF59E0B))
                                ) {
                                    Text(
                                        text = "FATURA EM ABERTO",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFB45309)
                                    )
                                }
                            } else if (ticket.isPaid && liveTotalAmount > 0.009) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFD1FAE5)
                                ) {
                                    Text(
                                        text = "PAGO",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF047857)
                                    )
                                }
                            }
                        }

                        if (ticket.isPaid) {
                            Spacer(modifier = Modifier.height(6.dp))
                            PaymentDateEditCard(
                                paidAtMillis = ticket.paidAt ?: System.currentTimeMillis(),
                                onClick = {
                                    openPaymentDatePicker(
                                        context = context,
                                        initialMillis = ticket.paidAt ?: System.currentTimeMillis()
                                    ) { picked ->
                                        viewModel.updateTicket(ticket.copy(paidAt = picked))
                                    }
                                },
                                testTag = "button_edit_detail_ticket_paid_date"
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        if (displaySeconds > 0L && (ticket.hourlyRate > 0.0 || liveLaborCost > 0.0 || ticket.fixedServiceFee <= 0.0)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Mão de Obra ($formattedDuration)", color = Color(0xFF64748B), fontSize = 13.sp)
                                Text(currencyFormat.format(liveLaborCost), fontWeight = FontWeight.Medium, fontSize = 13.sp)
                            }
                        }

                        if (ticket.fixedServiceFee > 0.0) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Valor por Serviço", color = Color(0xFF64748B), fontSize = 13.sp)
                                Text(currencyFormat.format(ticket.fixedServiceFee), fontWeight = FontWeight.Medium, fontSize = 13.sp)
                            }
                        }

                        if (ticket.partsAndExpenses > 0.0) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Peças / Peças Extras", color = Color(0xFF64748B), fontSize = 13.sp)
                                Text(currencyFormat.format(ticket.partsAndExpenses), fontWeight = FontWeight.Medium, fontSize = 13.sp)
                            }
                            if (ticket.partsDescription.isNotBlank()) {
                                Text("• ${ticket.partsDescription}", fontSize = 11.sp, color = Color(0xFF94A3B8))
                            }
                        }

                        HorizontalDivider(color = Color(0xFFE2E8F0), modifier = Modifier.padding(vertical = 4.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("TOTAL", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = BelottoBluePrimary)
                            Text(
                                currencyFormat.format(liveTotalAmount),
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = BelottoBluePrimary
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { showRatShareDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("button_share_rat"),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Enviar RAT (Resumo Sem Valores)", fontWeight = FontWeight.Bold)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onOpenInvoice(ticket) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Ver Fatura")
                                }

                                if (ticket.status != TicketStatus.CONCLUIDO) {
                                    Button(
                                        onClick = { showCompleteConfirmDialog = true },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("button_complete_ticket"),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Concluir")
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Atendimento & RAT (Sem Valores)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1E293B)
                        )
                        if (ticket.partsDescription.isNotBlank()) {
                            Text(
                                text = "Peças / Materiais: ${ticket.partsDescription}",
                                fontSize = 13.sp,
                                color = Color(0xFF475569)
                            )
                        }
                        Button(
                            onClick = { showRatShareDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("button_share_rat"),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Enviar RAT (Resumo Sem Valores)", fontWeight = FontWeight.Bold)
                        }
                        if (ticket.status != TicketStatus.CONCLUIDO) {
                            Button(
                                onClick = { showCompleteConfirmDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("button_complete_ticket"),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Concluir Atendimento", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }

    if (showCompleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showCompleteConfirmDialog = false },
            title = { Text("Finalizar Atendimento?") },
            text = { Text("O cronômetro será finalizado e o chamado ${ticket.ticketNumber} será marcado como Concluído.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.completeTicket(ticket)
                        showCompleteConfirmDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                ) {
                    Text("Sim, Finalizar")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showCompleteConfirmDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEF4444))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Apagar Chamado?", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text("Tem certeza que deseja apagar o chamado ${ticket.ticketNumber} (${ticket.title})? Esta ação é irreversível e excluirá o histórico de tempo, faturamento e fotos anexadas.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteTicket(ticket.id)
                        showDeleteConfirmDialog = false
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Sim, Apagar Chamado")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Modal to choose format for RAT (PDF or WhatsApp/Text)
    if (showRatShareDialog) {
        AlertDialog(
            onDismissRequest = { showRatShareDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Share, contentDescription = null, tint = Color(0xFF0284C7))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Enviar RAT (Sem Valores)", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "O Relatório de Atendimento Técnico (RAT) resume o tempo trabalhado, descrição, peças e solução executada sem valores monetários discriminados.",
                        fontSize = 13.sp,
                        color = Color(0xFF475569)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = {
                            ExportHelper.shareRatSummaryText(context, ticket, companyProfile)
                            showRatShareDialog = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Enviar Resumo RAT no WhatsApp")
                    }
                    Button(
                        onClick = {
                            ExportHelper.shareRatReport(context, ticket, companyProfile, matchedClient)
                            showRatShareDialog = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Compartilhar RAT em PDF Oficial")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showRatShareDialog = false }) {
                    Text("Fechar")
                }
            }
        )
    }

    if (showReceiptDialog) {
        ReceiptShareDialog(
            ticket = ticket.copy(
                isPaid = true,
                paidAt = ticket.paidAt ?: System.currentTimeMillis()
            ),
            companyProfile = companyProfile,
            client = matchedClient,
            onUpdatePaidDate = { picked ->
                viewModel.updateTicket(ticket.copy(isPaid = true, paidAt = picked))
            },
            onDismiss = { showReceiptDialog = false }
        )
    }

    // Modal to change ticket status to any of the 5 options
    if (showStatusChangeDialog) {
        AlertDialog(
            onDismissRequest = { showStatusChangeDialog = false },
            title = {
                Text("Alterar Status do Chamado", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        TicketStatus.ABERTO to Color(0xFF0284C7),
                        TicketStatus.EM_ATENDIMENTO to Color(0xFF2563EB),
                        TicketStatus.AGUARDANDO to Color(0xFFF59E0B),
                        TicketStatus.CONCLUIDO to Color(0xFF10B981),
                        TicketStatus.CANCELADO to Color(0xFF64748B)
                    ).forEach { (st, color) ->
                        val isCurrent = ticket.status == st
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isCurrent) color.copy(alpha = 0.15f) else Color(0xFFF8FAFC),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isCurrent) color else Color(0xFFE2E8F0)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val updatedTicket = if (st == TicketStatus.CONCLUIDO) {
                                        ticket.copy(
                                            status = st,
                                            completedAt = ticket.completedAt ?: System.currentTimeMillis()
                                        )
                                    } else {
                                        ticket.copy(status = st)
                                    }
                                    viewModel.updateTicket(updatedTicket)
                                    showStatusChangeDialog = false
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = st.label,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isCurrent) color else Color(0xFF334155),
                                    fontSize = 14.sp
                                )
                                if (isCurrent) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showStatusChangeDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Full photo preview dialog
    if (selectedPhotoPath != null) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { selectedPhotoPath = null }
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(),
                shape = RoundedCornerShape(16.dp),
                color = Color.Black
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconButton(onClick = { selectedPhotoPath = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Fechar", tint = Color.White)
                        }
                    }
                    val previewFile = java.io.File(selectedPhotoPath!!)
                    if (previewFile.exists()) {
                        coil.compose.AsyncImage(
                            model = previewFile,
                            contentDescription = "Visualização de Foto",
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 450.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.Phone,
                                contentDescription = "Arquivo salvo apenas no aparelho de origem",
                                tint = Color.White,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "Arquivo salvo apenas no aparelho de origem",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }
        }
    }

    // Modal to manually adjust attendance time
    if (showManualTimeDialog) {
        var editHours by remember { mutableStateOf((displaySeconds / 3600).toString()) }
        var editMinutes by remember { mutableStateOf(((displaySeconds % 3600) / 60).toString()) }
        var editSeconds by remember { mutableStateOf((displaySeconds % 60).toString()) }

        AlertDialog(
            onDismissRequest = { showManualTimeDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Edit, contentDescription = null, tint = BelottoBluePrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Editar Tempo de Atendimento", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Ajuste o tempo total trabalhado no chamado ${ticket.ticketNumber}:",
                        fontSize = 13.sp,
                        color = Color(0xFF64748B)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = editHours,
                            onValueChange = { editHours = it.filter { c -> c.isDigit() } },
                            label = { Text("Horas") },
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = editMinutes,
                            onValueChange = { editMinutes = it.filter { c -> c.isDigit() } },
                            label = { Text("Minutos") },
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = editSeconds,
                            onValueChange = { editSeconds = it.filter { c -> c.isDigit() } },
                            label = { Text("Segundos") },
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true
                        )
                    }

                    Text(
                        text = "Ajustes rápidos:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF475569)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SuggestionChip(
                            onClick = {
                                val curM = editMinutes.toLongOrNull() ?: 0L
                                editMinutes = (curM + 15).toString()
                            },
                            label = { Text("+15m", fontSize = 11.sp) }
                        )
                        SuggestionChip(
                            onClick = {
                                val curM = editMinutes.toLongOrNull() ?: 0L
                                editMinutes = (curM + 30).toString()
                            },
                            label = { Text("+30m", fontSize = 11.sp) }
                        )
                        SuggestionChip(
                            onClick = {
                                val curH = editHours.toLongOrNull() ?: 0L
                                editHours = (curH + 1).toString()
                            },
                            label = { Text("+1h", fontSize = 11.sp) }
                        )
                        SuggestionChip(
                            onClick = {
                                editHours = "0"
                                editMinutes = "0"
                                editSeconds = "0"
                            },
                            label = { Text("Zerar", fontSize = 11.sp, color = Color(0xFFEF4444)) }
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val h = editHours.toLongOrNull() ?: 0L
                        val m = editMinutes.toLongOrNull() ?: 0L
                        val s = editSeconds.toLongOrNull() ?: 0L
                        val totalSec = (h * 3600) + (m * 60) + s
                        viewModel.updateTicketDuration(ticket.id, totalSec)
                        showManualTimeDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary)
                ) {
                    Text("Salvar Tempo")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showManualTimeDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
