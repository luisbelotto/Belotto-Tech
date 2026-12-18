package com.example.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Client
import com.example.data.model.sortedAlphabetically
import com.example.data.model.Quote
import com.example.data.model.Ticket
import com.example.data.model.TicketPriority
import com.example.data.model.TicketStatus
import com.example.ui.components.PaymentDateEditCard
import com.example.ui.components.openPaymentDatePicker
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanAccent
import com.example.ui.theme.BelottoCyanLight
import com.example.util.ShareIntentHelper
import com.example.util.SharedTicketDraft
import java.text.SimpleDateFormat
import java.util.*

internal fun resolveLastAttendedClient(
    clients: List<Client>,
    tickets: List<Ticket>
): Client? {
    val nonCancelledTickets = tickets.filter { it.status != TicketStatus.CANCELADO }
    val candidates = nonCancelledTickets.ifEmpty { tickets }
    val latestTicket = candidates.maxWithOrNull(
        compareBy<Ticket> {
            maxOf(it.completedAt ?: 0L, it.startedAt ?: 0L, it.createdAt)
        }.thenBy { it.id }
    )

    if (latestTicket != null) {
        val matched = clients.firstOrNull { it.id == latestTicket.clientId }
            ?: latestTicket.clientName.takeIf { it.isNotBlank() }?.let { name ->
                clients.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
            }
        if (matched != null) return matched
        if (latestTicket.clientName.isNotBlank()) {
            return Client(
                id = latestTicket.clientId,
                name = latestTicket.clientName,
                phone = latestTicket.clientPhone,
                email = latestTicket.clientEmail
            )
        }
    }
    return clients.firstOrNull()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketEditDialog(
    ticket: Ticket?,
    clients: List<Client>,
    tickets: List<Ticket> = emptyList(),
    defaultHourlyRate: Double = 120.0,
    nextTicketNumber: String = "",
    initialDraft: SharedTicketDraft? = null,
    linkedQuote: Quote? = null,
    isAdmin: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (Ticket, Boolean) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val isNew = ticket == null
    val assignedTicketNumber = ticket?.ticketNumber ?: nextTicketNumber.ifBlank { "#CH-1001" }

    val defaultClient = if (ticket == null && initialDraft != null) {
        initialDraft.matchedClientId?.let { id -> clients.firstOrNull { it.id == id } }
    } else if (ticket == null) {
        resolveLastAttendedClient(clients = clients, tickets = tickets)
    } else {
        clients.firstOrNull()
    }

    var clientName by remember(ticket?.id, initialDraft, defaultClient?.id) {
        mutableStateOf(ticket?.clientName ?: (initialDraft?.matchedClientName ?: defaultClient?.name ?: ""))
    }
    var clientId by remember(ticket?.id, initialDraft, defaultClient?.id) {
        mutableStateOf(ticket?.clientId ?: (initialDraft?.matchedClientId ?: defaultClient?.id ?: 0L))
    }
    var clientBranch by remember(ticket?.id, initialDraft, defaultClient?.id) {
        mutableStateOf(
            ticket?.clientBranch ?: (initialDraft?.matchedBranch ?: defaultClient?.branches?.singleOrNull() ?: "")
        )
    }
    var clientPhone by remember(ticket?.id, initialDraft, defaultClient?.id) {
        mutableStateOf(ticket?.clientPhone ?: (initialDraft?.matchedPhone ?: defaultClient?.phone ?: ""))
    }
    var clientEmail by remember(ticket?.id, initialDraft, defaultClient?.id) {
        mutableStateOf(ticket?.clientEmail ?: (initialDraft?.matchedEmail ?: defaultClient?.email ?: ""))
    }

    var title by remember(ticket?.id, initialDraft) {
        mutableStateOf(ticket?.title ?: (initialDraft?.suggestedTitle ?: ""))
    }
    var description by remember(ticket?.id, initialDraft) {
        mutableStateOf(ticket?.description ?: (initialDraft?.description ?: ""))
    }
    var equipment by remember(ticket?.id, initialDraft) { mutableStateOf(ticket?.equipment ?: "") }
    var category by remember(ticket?.id, initialDraft) {
        mutableStateOf(ticket?.category ?: (initialDraft?.suggestedCategory ?: "Suporte Geral"))
    }
    var priority by remember(ticket?.id, initialDraft) { mutableStateOf(ticket?.priority ?: TicketPriority.MEDIA) }
    var status by remember(ticket?.id, initialDraft) { mutableStateOf(ticket?.status ?: TicketStatus.ABERTO) }
    var hourlyRate by remember(ticket?.id, initialDraft, defaultClient?.id) {
        mutableStateOf((ticket?.hourlyRate ?: initialDraft?.matchedHourlyRate ?: defaultClient?.customHourlyRate ?: defaultHourlyRate).toString())
    }
    val effectiveQuoteNumber = remember(ticket?.id, linkedQuote?.id) {
        ticket?.sourceQuoteNumber ?: linkedQuote?.quoteNumber
    }
    val effectiveQuoteItems = remember(ticket?.id, linkedQuote?.id) {
        ticket?.quoteItems?.takeIf { it.isNotEmpty() } ?: linkedQuote?.items ?: emptyList()
    }
    val effectiveQuoteDiscount = remember(ticket?.id, linkedQuote?.id) {
        if (ticket?.quoteItems?.isNotEmpty() == true) ticket.quoteDiscount else (linkedQuote?.discount ?: 0.0)
    }
    val effectiveQuoteTotal = remember(effectiveQuoteItems, effectiveQuoteDiscount) {
        (effectiveQuoteItems.sumOf { it.subtotal } - effectiveQuoteDiscount).coerceAtLeast(0.0)
    }

    var serviceValue by remember(ticket?.id, initialDraft) {
        mutableStateOf(
            if ((ticket?.fixedServiceFee ?: 0.0) > 0.0) ticket!!.fixedServiceFee.toString() else ""
        )
    }
    var billingMode by remember(ticket?.id, initialDraft) {
        mutableStateOf(
            when {
                (ticket?.fixedServiceFee ?: 0.0) > 0.0 && (ticket?.hourlyRate ?: defaultHourlyRate) <= 0.0 -> "SERVICO"
                (ticket?.fixedServiceFee ?: 0.0) > 0.0 -> "AMBOS"
                else -> "HORA"
            }
        )
    }
    var partsExpenses by remember(ticket?.id, initialDraft) { mutableStateOf((ticket?.partsAndExpenses ?: 0.0).toString()) }
    var partsDescription by remember(ticket?.id, initialDraft) { mutableStateOf(ticket?.partsDescription ?: "") }
    var technicianNotes by remember(ticket?.id, initialDraft) { mutableStateOf(ticket?.technicianNotes ?: "") }

    // Date and Time of Opening adjustment (User request: "deixar ajustar a data e hora de abertura dos chamados")
    var createdAtMillis by remember(ticket?.id, initialDraft) { mutableStateOf(ticket?.createdAt ?: System.currentTimeMillis()) }
    var paidAtMillis by remember(ticket?.id, initialDraft) {
        mutableLongStateOf(ticket?.paidAt ?: System.currentTimeMillis())
    }

    // Option to start stopwatch immediately (User request: "ao abrir um chamado já liberar a opção de iniciar o cronômetro")
    var startTimerImmediately by remember(ticket?.id, initialDraft) { mutableStateOf(isNew) }

    // Photos state (User request: upload de fotos de arquivo ou direto da camera)
    var photosList by remember(ticket?.id, initialDraft) {
        mutableStateOf(ticket?.photos ?: initialDraft?.photoPaths ?: emptyList<String>())
    }
    var currentCameraUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val photoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            val savedPaths = uris.mapNotNull { uri ->
                com.example.util.PhotoHelper.saveUriToFile(context, uri)
            }
            photosList = photosList + savedPaths
        }
    }

    val cameraLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && currentCameraUri != null) {
            val savedPath = com.example.util.PhotoHelper.saveUriToFile(context, currentCameraUri!!)
            if (savedPath != null) {
                photosList = photosList + listOf(savedPath)
            }
        }
    }

    var expandedClients by remember { mutableStateOf(false) }
    var expandedCategory by remember { mutableStateOf(false) }
    var expandedStatus by remember { mutableStateOf(false) }

    val categories = listOf("Suporte Geral", "Hardware", "Redes & Wi-Fi", "Servidores", "Software", "Backup & Cloud", "Impressoras & Periféricos")

    val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))

    Dialog(
        onDismissRequest = {
            focusManager.clearFocus()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.92f),
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (isNew) "Abertura de Chamado ($assignedTicketNumber)" else "Editar Chamado ${ticket.ticketNumber}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = BelottoBluePrimary
                        )
                        Text(
                            text = if (isNew) "Preencha os detalhes do atendimento" else "Atualize as informações do chamado",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF64748B)
                        )
                    }
                    IconButton(onClick = {
                        focusManager.clearFocus()
                        onDismiss()
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = Color(0xFFE2E8F0))
                Spacer(modifier = Modifier.height(12.dp))

                // Scrollable Form Content
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (isNew && initialDraft != null) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .testTag("banner_whatsapp_import"),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFECFDF5)),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFA7F3D0))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = null,
                                    tint = Color(0xFF059669),
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Mensagem importada do WhatsApp",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = Color(0xFF065F46)
                                    )
                                    val importSummary = buildString {
                                        if (initialDraft.matchedClientName != null) {
                                            append("Cliente identificado: ${initialDraft.matchedClientName}")
                                            if (!initialDraft.matchedBranch.isNullOrBlank()) {
                                                append(" (${initialDraft.matchedBranch})")
                                            }
                                        } else {
                                            append("Revise os dados e selecione o cliente abaixo.")
                                        }
                                        if (initialDraft.photoPaths.isNotEmpty()) {
                                            append(" • ${initialDraft.photoPaths.size} foto(s) anexada(s)")
                                        }
                                    }
                                    Text(
                                        text = importSummary,
                                        fontSize = 11.sp,
                                        color = Color(0xFF047857)
                                    )
                                }
                            }
                        }
                    }

                    // Start Timer Immediately Card Banner (Prominent feature)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                        colors = CardDefaults.cardColors(containerColor = if (startTimerImmediately) BelottoCyanLight else Color(0xFFF8FAFC)),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (startTimerImmediately) BelottoCyanAccent else Color(0xFFE2E8F0)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { startTimerImmediately = !startTimerImmediately }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = if (startTimerImmediately) BelottoBluePrimary else Color(0xFF64748B),
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Iniciar cronômetro agora",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = if (startTimerImmediately) BelottoBluePrimary else Color(0xFF1E293B)
                                    )
                                    Text(
                                        text = "Inicia o atendimento e cronômetro em background imediatamente",
                                        fontSize = 12.sp,
                                        color = Color(0xFF64748B)
                                    )
                                }
                            }
                            Switch(
                                checked = startTimerImmediately,
                                onCheckedChange = { startTimerImmediately = it },
                                modifier = Modifier.testTag("switch_start_timer")
                            )
                        }
                    }

                    // Opening Date & Time Picker Card
                    Text(
                        text = "Data e Hora de Abertura",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFF1E293B)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val cal = Calendar.getInstance().apply { timeInMillis = createdAtMillis }
                                DatePickerDialog(
                                    context,
                                    { _, year, month, dayOfMonth ->
                                        cal.set(Calendar.YEAR, year)
                                        cal.set(Calendar.MONTH, month)
                                        cal.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                                        TimePickerDialog(
                                            context,
                                            { _, hourOfDay, minute ->
                                                cal.set(Calendar.HOUR_OF_DAY, hourOfDay)
                                                cal.set(Calendar.MINUTE, minute)
                                                createdAtMillis = cal.timeInMillis
                                            },
                                            cal.get(Calendar.HOUR_OF_DAY),
                                            cal.get(Calendar.MINUTE),
                                            true
                                        ).show()
                                    },
                                    cal.get(Calendar.YEAR),
                                    cal.get(Calendar.MONTH),
                                    cal.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            },
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFCBD5E1))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.DateRange, contentDescription = null, tint = BelottoBluePrimary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = dateFormat.format(Date(createdAtMillis)),
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 15.sp,
                                    color = Color(0xFF1E293B)
                                )
                            }
                            Text(
                                text = "Alterar",
                                color = BelottoBluePrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Client Selection (inline expandable selector, avoids PopupWindow transaction issues)
                    Text("Cliente", style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = clientName,
                        onValueChange = { clientName = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Nome do cliente ou empresa") },
                        trailingIcon = {
                            if (clients.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        focusManager.clearFocus()
                                        expandedClients = !expandedClients
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = "Selecionar cliente",
                                        modifier = Modifier.rotate(if (expandedClients) 180f else 0f)
                                    )
                                }
                            }
                        },
                        singleLine = true
                    )
                    if (isNew && initialDraft != null && initialDraft.matchedClientId == null && clientName.isBlank() && clients.isNotEmpty()) {
                        Text(
                            text = "Cliente não identificado na mensagem — toque na seta para selecionar ou deixe em branco (Cliente Avulso).",
                            fontSize = 11.sp,
                            color = Color(0xFFB45309),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    AnimatedVisibility(visible = expandedClients && clients.isNotEmpty()) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFCBD5E1))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 200.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                clients.sortedAlphabetically().forEachIndexed { index, c ->
                                    val isSelected = clientId == c.id
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                clientName = c.name
                                                clientId = c.id
                                                clientBranch = if (c.branches.size == 1) c.branches.first() else ""
                                                clientPhone = c.phone
                                                clientEmail = c.email
                                                if (c.customHourlyRate != null) {
                                                    hourlyRate = c.customHourlyRate.toString()
                                                }
                                                expandedClients = false
                                                focusManager.clearFocus()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                c.name,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                color = if (isSelected) BelottoBluePrimary else Color(0xFF0F172A)
                                            )
                                            if (c.branches.isNotEmpty()) {
                                                Text(
                                                    "Lojas/Filiais: ${c.branches.joinToString(", ")}",
                                                    fontSize = 11.sp,
                                                    color = BelottoBluePrimary
                                                )
                                            } else if (c.document.isNotBlank()) {
                                                Text(c.document, fontSize = 11.sp, color = Color(0xFF64748B))
                                            }
                                        }
                                        if (isSelected) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = BelottoBluePrimary, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    if (index < clients.lastIndex) {
                                        HorizontalDivider(color = Color(0xFFE2E8F0))
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Store / Branch selection for selected client (quick chips + editable text)
                    val selectedClientObj = clients.firstOrNull {
                        it.id == clientId || (clientName.isNotBlank() && it.name.equals(clientName.trim(), ignoreCase = true))
                    }
                    val availableBranches = selectedClientObj?.branches ?: emptyList()

                    Text("Loja / Filial (Opcional)", style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = clientBranch,
                        onValueChange = { clientBranch = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_ticket_branch"),
                        placeholder = {
                            Text(
                                if (availableBranches.isNotEmpty()) "Selecione abaixo ou digite a loja/filial"
                                else "Ex: Loja 01 - Centro"
                            )
                        },
                        trailingIcon = {
                            if (clientBranch.isNotBlank()) {
                                IconButton(onClick = { clientBranch = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Limpar loja/filial", modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true
                    )

                    if (availableBranches.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = clientBranch.isBlank(),
                                onClick = {
                                    clientBranch = ""
                                    focusManager.clearFocus()
                                },
                                label = { Text("Matriz / Geral", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BelottoCyanLight,
                                    selectedLabelColor = BelottoBluePrimary
                                )
                            )
                            availableBranches.forEach { branchName ->
                                val isBranchSelected = clientBranch.equals(branchName, ignoreCase = true)
                                FilterChip(
                                    selected = isBranchSelected,
                                    onClick = {
                                        clientBranch = branchName
                                        focusManager.clearFocus()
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

                    Spacer(modifier = Modifier.height(12.dp))

                    // Title
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_ticket_title"),
                        label = { Text("Título do Problema / Solicitação *") },
                        placeholder = { Text("Ex: Computador não inicializa") },
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Equipment / Asset
                    OutlinedTextField(
                        value = equipment,
                        onValueChange = { equipment = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Equipamento / Modelo") },
                        placeholder = { Text("Ex: Notebook Dell Inspiron 15") },
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Category (inline expandable selector)
                    Text("Categoria", style = MaterialTheme.typography.labelLarge, color = Color(0xFF1E293B))
                    Spacer(modifier = Modifier.height(4.dp))
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                focusManager.clearFocus()
                                expandedCategory = !expandedCategory
                            },
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFCBD5E1))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = category,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                color = Color(0xFF1E293B)
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = "Alterar categoria",
                                tint = BelottoBluePrimary,
                                modifier = Modifier.rotate(if (expandedCategory) 180f else 0f)
                            )
                        }
                    }

                    AnimatedVisibility(visible = expandedCategory) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            categories.forEach { cat ->
                                val isCatSelected = category == cat
                                FilterChip(
                                    selected = isCatSelected,
                                    onClick = {
                                        category = cat
                                        expandedCategory = false
                                    },
                                    label = { Text(cat, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = BelottoCyanLight,
                                        selectedLabelColor = BelottoBluePrimary
                                    )
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Priority (single-tap chips, no PopupWindow)
                    Text("Prioridade", style = MaterialTheme.typography.labelLarge, color = Color(0xFF1E293B))
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TicketPriority.values().forEach { prio ->
                            val isSelected = priority == prio
                            val prioColor = Color(prio.colorHex)
                            FilterChip(
                                selected = isSelected,
                                onClick = { priority = prio },
                                label = {
                                    Text(
                                        prio.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = prioColor.copy(alpha = 0.15f),
                                    selectedLabelColor = prioColor
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Status do Chamado (Aberto, Em Andamento, Aguardando, Concluído, Cancelado)
                    Text("Status do Chamado", style = MaterialTheme.typography.labelLarge, color = Color(0xFF1E293B))
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            TicketStatus.ABERTO to Color(0xFF0284C7),
                            TicketStatus.EM_ATENDIMENTO to Color(0xFF2563EB),
                            TicketStatus.AGUARDANDO to Color(0xFFF59E0B)
                        ).forEach { (st, color) ->
                            val isSelected = status == st
                            FilterChip(
                                selected = isSelected,
                                onClick = { status = st },
                                label = { Text(st.label, fontSize = 11.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = color.copy(alpha = 0.15f),
                                    selectedLabelColor = color
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            TicketStatus.CONCLUIDO to Color(0xFF10B981),
                            TicketStatus.CANCELADO to Color(0xFF64748B)
                        ).forEach { (st, color) ->
                            val isSelected = status == st
                            FilterChip(
                                selected = isSelected,
                                onClick = { status = st },
                                label = { Text(st.label, fontSize = 11.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = color.copy(alpha = 0.15f),
                                    selectedLabelColor = color
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Description
                    if (isNew) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Descrição", style = MaterialTheme.typography.labelLarge, color = Color(0xFF1E293B))
                            TextButton(
                                onClick = {
                                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                                    val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                                    if (clipText.isNotBlank()) {
                                        val pastedDraft = ShareIntentHelper.buildDraft(
                                            rawText = clipText,
                                            clients = clients
                                        )
                                        if (title.isBlank()) title = pastedDraft.suggestedTitle
                                        description = pastedDraft.description
                                        if (clientName.isBlank() && pastedDraft.matchedClientName != null) {
                                            clientId = pastedDraft.matchedClientId ?: 0L
                                            clientName = pastedDraft.matchedClientName
                                            clientPhone = pastedDraft.matchedPhone ?: ""
                                            clientEmail = pastedDraft.matchedEmail ?: ""
                                            if (pastedDraft.matchedHourlyRate != null) {
                                                hourlyRate = pastedDraft.matchedHourlyRate.toString()
                                            }
                                        }
                                        if (clientBranch.isBlank() && !pastedDraft.matchedBranch.isNullOrBlank()) {
                                            clientBranch = pastedDraft.matchedBranch
                                        }
                                        if (category == "Suporte Geral" && pastedDraft.suggestedCategory != "Suporte Geral") {
                                            category = pastedDraft.suggestedCategory
                                        }
                                        android.widget.Toast.makeText(context, "Mensagem colada no chamado!", android.widget.Toast.LENGTH_SHORT).show()
                                    } else {
                                        android.widget.Toast.makeText(context, "Nenhum texto copiado na área de transferência.", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.testTag("button_paste_whatsapp_text")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Colar mensagem copiada", fontSize = 12.sp)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Descrição detalhada do chamado") },
                        minLines = 3,
                        maxLines = 5
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Financial fields (Admin only)
                    if (isAdmin) {
                    Text("Valores e Honorários", style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "HORA" to "Por Hora",
                            "SERVICO" to "Valor por Serviço",
                            "AMBOS" to "Hora + Serviço"
                        ).forEach { (mode, label) ->
                            FilterChip(
                                selected = billingMode == mode,
                                onClick = {
                                    billingMode = mode
                                    val baseRate = clients.firstOrNull { it.id == clientId }?.customHourlyRate ?: defaultHourlyRate
                                    when (mode) {
                                        "HORA" -> {
                                            if ((hourlyRate.replace(",", ".").toDoubleOrNull() ?: 0.0) <= 0.0) {
                                                hourlyRate = baseRate.toString()
                                            }
                                            serviceValue = ""
                                        }
                                        "SERVICO" -> {
                                            hourlyRate = "0"
                                            if ((serviceValue.replace(",", ".").toDoubleOrNull() ?: 0.0) <= 0.0 && effectiveQuoteTotal > 0.0) {
                                                serviceValue = String.format(Locale.US, "%.2f", effectiveQuoteTotal)
                                            }
                                        }
                                        "AMBOS" -> {
                                            if ((hourlyRate.replace(",", ".").toDoubleOrNull() ?: 0.0) <= 0.0) {
                                                hourlyRate = baseRate.toString()
                                            }
                                            if ((serviceValue.replace(",", ".").toDoubleOrNull() ?: 0.0) <= 0.0 && effectiveQuoteTotal > 0.0) {
                                                serviceValue = String.format(Locale.US, "%.2f", effectiveQuoteTotal)
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("chip_billing_$mode"),
                                label = { Text(label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BelottoCyanLight,
                                    selectedLabelColor = BelottoBluePrimary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    when (billingMode) {
                        "HORA" -> {
                            OutlinedTextField(
                                value = hourlyRate,
                                onValueChange = { hourlyRate = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("input_ticket_hourly_rate"),
                                label = { Text("Valor/Hora (R$)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true
                            )
                        }
                        "SERVICO" -> {
                            OutlinedTextField(
                                value = serviceValue,
                                onValueChange = { serviceValue = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("input_ticket_service_value"),
                                label = { Text("Valor por Serviço (R$)") },
                                placeholder = { Text("Ex: 180,00") },
                                supportingText = {
                                    Text(
                                        text = "Valor fechado pelo serviço (sem cobrança por hora no cronômetro).",
                                        fontSize = 11.sp
                                    )
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true
                            )
                        }
                        else -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = hourlyRate,
                                    onValueChange = { hourlyRate = it },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("input_ticket_hourly_rate"),
                                    label = { Text("Valor/Hora (R$)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = serviceValue,
                                    onValueChange = { serviceValue = it },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("input_ticket_service_value"),
                                    label = { Text("Valor por Serviço (R$)") },
                                    placeholder = { Text("Ex: 180,00") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true
                                )
                            }
                        }
                    }

                    if (billingMode != "HORA" && effectiveQuoteItems.isNotEmpty()) {
                        val brCurrency = remember { java.text.NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF0F9FF)),
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFBAE6FD))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Itens puxados do orçamento ${effectiveQuoteNumber ?: ""} para a fatura:",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BelottoBluePrimary
                                )
                                effectiveQuoteItems.forEach { item ->
                                    val qtyStr = if (item.quantity % 1.0 == 0.0) {
                                        item.quantity.toInt().toString()
                                    } else {
                                        String.format(Locale("pt", "BR"), "%.2f", item.quantity)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "• ${qtyStr}x ${item.description}",
                                            fontSize = 11.sp,
                                            color = Color(0xFF334155),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = brCurrency.format(item.subtotal),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF0F172A)
                                        )
                                    }
                                }
                                if (effectiveQuoteDiscount > 0.0) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Desconto do orçamento", fontSize = 11.sp, color = Color(0xFF64748B))
                                        Text("-${brCurrency.format(effectiveQuoteDiscount)}", fontSize = 11.sp, color = Color(0xFFEF4444))
                                    }
                                }
                            }
                        }
                    }

                    } // end isAdmin financial pricing block

                    Spacer(modifier = Modifier.height(8.dp))

                    if (isAdmin) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = partsExpenses,
                                onValueChange = { partsExpenses = it },
                                modifier = Modifier.weight(1f),
                                label = { Text("Peças/Gastos (R$)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = partsDescription,
                                onValueChange = { partsDescription = it },
                                modifier = Modifier.weight(1.5f),
                                label = { Text("Descrição Peças") },
                                placeholder = { Text("Ex: SSD 500GB") },
                                singleLine = true
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = partsDescription,
                            onValueChange = { partsDescription = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Peças / Materiais Utilizados") },
                            placeholder = { Text("Ex: SSD 500GB, cabo Cat6") },
                            singleLine = true
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Solução aplicada
                    OutlinedTextField(
                        value = technicianNotes,
                        onValueChange = { technicianNotes = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Solução aplicada") },
                        placeholder = { Text("Descreva os procedimentos realizados e a solução aplicada") },
                        minLines = 2
                    )

                    if (isAdmin && ticket?.isPaid == true) {
                        Spacer(modifier = Modifier.height(12.dp))
                        PaymentDateEditCard(
                            paidAtMillis = paidAtMillis,
                            onClick = {
                                openPaymentDatePicker(context, paidAtMillis) { picked ->
                                    paidAtMillis = picked
                                }
                            },
                            testTag = "button_edit_ticket_dialog_paid_date"
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Photos / Attachments Section (Camera and Gallery/Files upload)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Share,
                                        contentDescription = null,
                                        tint = BelottoBluePrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Fotos do Chamado (${photosList.size})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = Color(0xFF1E293B)
                                    )
                                }
                            }

                            Text(
                                text = "Anexe fotos do equipamento, peças danificadas ou recibos via câmera ou arquivos.",
                                fontSize = 12.sp,
                                color = Color(0xFF64748B)
                            )

                            // Action buttons: Direct from Camera or Files/Gallery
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
                                    Text("Câmera", fontSize = 13.sp)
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
                                    Text("Arquivos/Galeria", fontSize = 13.sp)
                                }
                            }

                            // Preview grid/row of photos
                            if (photosList.isNotEmpty()) {
                                androidx.compose.foundation.lazy.LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(photosList.size) { idx ->
                                        val path = photosList[idx]
                                        val photoFile = remember(path) { java.io.File(path) }
                                        val photoExists = remember(path) { photoFile.exists() }
                                        Box(
                                            modifier = Modifier
                                                .size(80.dp)
                                                .background(Color(0xFFE2E8F0), RoundedCornerShape(8.dp))
                                        ) {
                                            if (photoExists) {
                                                coil.compose.AsyncImage(
                                                    model = photoFile,
                                                    contentDescription = "Foto $idx",
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .clip(RoundedCornerShape(8.dp)),
                                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                                )
                                            } else {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(4.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Center
                                                ) {
                                                    Icon(
                                                        Icons.Default.Phone,
                                                        contentDescription = "Aparelho de origem",
                                                        tint = Color(0xFF64748B),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Text(
                                                        text = "Local origem",
                                                        fontSize = 9.sp,
                                                        color = Color(0xFF475569)
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = {
                                                    photosList = photosList.filterIndexed { i, _ -> i != idx }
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

                    Spacer(modifier = Modifier.height(16.dp))
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            focusManager.clearFocus()
                            onDismiss()
                        },
                        modifier = Modifier.weight(0.8f)
                    ) {
                        Text("Cancelar")
                    }

                    // Main Save button
                    Button(
                        onClick = {
                            if (title.isBlank()) return@Button
                            focusManager.clearFocus()
                            val generatedNumber = ticket?.ticketNumber ?: assignedTicketNumber
                            val finalTicket = Ticket(
                                id = ticket?.id ?: 0L,
                                ticketNumber = generatedNumber,
                                clientId = clientId,
                                clientName = clientName.ifBlank { "Cliente Avulso" },
                                clientBranch = clientBranch.trim(),
                                clientPhone = clientPhone,
                                clientEmail = clientEmail,
                                title = title.trim(),
                                description = description.trim(),
                                equipment = equipment.trim(),
                                category = category,
                                priority = priority,
                                status = if (startTimerImmediately) TicketStatus.EM_ATENDIMENTO else status,
                                hourlyRate = if (isAdmin) {
                                    if (billingMode == "SERVICO") 0.0 else (hourlyRate.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: defaultHourlyRate)
                                } else {
                                    ticket?.hourlyRate ?: (defaultClient?.customHourlyRate ?: defaultHourlyRate)
                                },
                                workedSeconds = ticket?.workedSeconds ?: 0L,
                                fixedServiceFee = if (isAdmin) {
                                    if (billingMode == "HORA") 0.0 else (serviceValue.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0)
                                } else {
                                    ticket?.fixedServiceFee ?: 0.0
                                },
                                partsAndExpenses = if (isAdmin) {
                                    partsExpenses.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                                } else {
                                    ticket?.partsAndExpenses ?: 0.0
                                },
                                partsDescription = partsDescription.trim(),
                                technicianNotes = technicianNotes.trim(),
                                solutionNotes = ticket?.solutionNotes ?: "",
                                createdAt = createdAtMillis,
                                startedAt = if (startTimerImmediately) (ticket?.startedAt ?: System.currentTimeMillis()) else ticket?.startedAt,
                                completedAt = ticket?.completedAt,
                                isPaid = ticket?.isPaid ?: false,
                                paidAt = if (isAdmin && ticket?.isPaid == true) paidAtMillis else ticket?.paidAt,
                                photos = photosList,
                                fiscalNoteAttachments = ticket?.fiscalNoteAttachments ?: emptyList(),
                                sourceQuoteNumber = effectiveQuoteNumber,
                                quoteItems = effectiveQuoteItems,
                                quoteDiscount = effectiveQuoteDiscount,
                                isDurationManuallyAdjusted = ticket?.isDurationManuallyAdjusted ?: false
                            )
                            onSave(finalTicket, startTimerImmediately)
                        },
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("button_save_ticket"),
                        colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                        enabled = title.isNotBlank()
                    ) {
                        Icon(
                            imageVector = if (startTimerImmediately) Icons.Default.PlayArrow else Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (startTimerImmediately) "Criar & Iniciar" else "Salvar Chamado")
                    }
                }
            }
        }
    }
}
