package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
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
import com.example.data.model.Client
import com.example.data.model.CompanyProfile
import com.example.data.model.Quote
import com.example.data.model.QuoteStatus
import com.example.ui.theme.*
import com.example.util.QuoteExportHelper
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotesScreen(
    quotes: List<Quote>,
    clients: List<Client>,
    companyProfile: CompanyProfile,
    nextQuoteNumber: String,
    nextTicketNumber: String,
    externalOpenNewQuoteSignal: Int = 0,
    onSaveQuote: (Quote) -> Unit,
    onDeleteQuote: (Long) -> Unit,
    onUpdateQuoteStatus: (Quote, QuoteStatus) -> Unit,
    onConfirmQuoteToTicket: (Quote, Boolean, Boolean) -> Unit,
    onOpenConvertedTicket: (Long) -> Unit
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("TODOS") }
    var editingQuote by remember { mutableStateOf<Quote?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }

    var quoteToSend by remember { mutableStateOf<Quote?>(null) }
    var quoteToConfirm by remember { mutableStateOf<Quote?>(null) }
    var quoteToDelete by remember { mutableStateOf<Quote?>(null) }

    LaunchedEffect(externalOpenNewQuoteSignal) {
        if (externalOpenNewQuoteSignal > 0) {
            editingQuote = null
            showEditDialog = true
        }
    }

    val filteredQuotes = quotes.filter { q ->
        val matchesSearch = q.quoteNumber.contains(searchQuery, ignoreCase = true) ||
                q.clientName.contains(searchQuery, ignoreCase = true) ||
                q.clientBranch.contains(searchQuery, ignoreCase = true) ||
                q.title.contains(searchQuery, ignoreCase = true) ||
                q.items.any { it.description.contains(searchQuery, ignoreCase = true) }
        val matchesFilter = when (selectedFilter) {
            "PENDENTE" -> q.status == QuoteStatus.PENDENTE
            "APROVADO" -> q.status == QuoteStatus.APROVADO
            "RECUSADO" -> q.status == QuoteStatus.RECUSADO
            else -> true
        }
        matchesSearch && matchesFilter
    }

    val pendingCount = quotes.count { it.status == QuoteStatus.PENDENTE }
    val approvedCount = quotes.count { it.status == QuoteStatus.APROVADO }
    val pendingTotal = quotes.filter { it.status == QuoteStatus.PENDENTE }.sumOf { it.totalAmount }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Orçamentos", fontWeight = FontWeight.Bold)
                        Text(
                            text = "Propostas comerciais e conversão em chamados",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.White,
                    titleContentColor = BelottoBluePrimary
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingQuote = null
                    showEditDialog = true
                },
                containerColor = BelottoBluePrimary,
                contentColor = Color.White,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Novo Orçamento", fontWeight = FontWeight.Bold) },
                modifier = Modifier.testTag("fab_new_quote")
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(BackgroundLight),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Summary Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuoteSummaryCard(
                        title = "Aguardando",
                        value = "$pendingCount",
                        bg = Color(0xFFFEF3C7),
                        accent = Color(0xFFB45309),
                        modifier = Modifier.weight(1f)
                    )
                    QuoteSummaryCard(
                        title = "Aprovados",
                        value = "$approvedCount",
                        bg = Color(0xFFD1FAE5),
                        accent = Color(0xFF047857),
                        modifier = Modifier.weight(1f)
                    )
                    QuoteSummaryCard(
                        title = "Em Aberto",
                        value = currencyFormat.format(pendingTotal),
                        bg = BelottoCyanLight,
                        accent = BelottoBluePrimary,
                        modifier = Modifier.weight(1.3f)
                    )
                }
            }

            // Search & Filter Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_search_quotes"),
                        placeholder = { Text("Buscar orçamento, cliente, serviço...", fontSize = 14.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Limpar busca")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White
                        )
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "TODOS" to "Todos (${quotes.size})",
                            "PENDENTE" to "Aguardando ($pendingCount)",
                            "APROVADO" to "Aprovados ($approvedCount)",
                            "RECUSADO" to "Recusados"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = selectedFilter == key,
                                onClick = { selectedFilter = key },
                                modifier = Modifier.testTag("filter_quotes_$key"),
                                label = { Text(label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BelottoCyanLight,
                                    selectedLabelColor = BelottoBluePrimary
                                )
                            )
                        }
                    }
                }
            }

            if (filteredQuotes.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.Create,
                                contentDescription = null,
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "Nenhum orçamento encontrado",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color(0xFF334155)
                            )
                            Text(
                                text = "Toque em \"Novo Orçamento\" para detalhar serviços e valores, enviar via WhatsApp ou PDF e converter em chamado quando aprovado.",
                                fontSize = 12.sp,
                                color = Color(0xFF64748B)
                            )
                        }
                    }
                }
            } else {
                items(filteredQuotes, key = { it.id }) { quote ->
                    QuoteCard(
                        quote = quote,
                        currencyFormat = currencyFormat,
                        dateFormat = dateFormat,
                        onEdit = {
                            editingQuote = quote
                            showEditDialog = true
                        },
                        onSend = { quoteToSend = quote },
                        onConfirm = { quoteToConfirm = quote },
                        onOpenTicket = { ticketId -> onOpenConvertedTicket(ticketId) },
                        onMarkRefused = { onUpdateQuoteStatus(quote, QuoteStatus.RECUSADO) },
                        onReopenPending = { onUpdateQuoteStatus(quote, QuoteStatus.PENDENTE) },
                        onDelete = { quoteToDelete = quote }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    // Create / Edit Quote Dialog
    if (showEditDialog) {
        QuoteEditDialog(
            quote = editingQuote,
            clients = clients,
            nextQuoteNumber = nextQuoteNumber,
            defaultNotes = companyProfile.invoiceNotes,
            onDismiss = { showEditDialog = false },
            onSave = { saved ->
                onSaveQuote(saved)
                showEditDialog = false
                Toast.makeText(
                    context,
                    "Orçamento ${saved.quoteNumber} salvo!",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    // Send Quote Modal (WhatsApp text or PDF)
    if (quoteToSend != null) {
        val target = quoteToSend!!
        val matchedClient = clients.firstOrNull { it.id == target.clientId }

        AlertDialog(
            onDismissRequest = { quoteToSend = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = BelottoBluePrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Enviar Orçamento ${target.quoteNumber}", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${target.clientName} • ${currencyFormat.format(target.totalAmount)}",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = Color(0xFF334155)
                    )
                    Text(
                        text = "Escolha como deseja enviar a proposta com a descrição dos serviços e valores:",
                        fontSize = 12.sp,
                        color = Color(0xFF64748B)
                    )

                    Button(
                        onClick = {
                            QuoteExportHelper.shareQuoteWhatsAppText(
                                context = context,
                                quote = target,
                                company = companyProfile,
                                preferDirectContact = false
                            )
                            quoteToSend = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("button_send_quote_whatsapp_text"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF16A34A)
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Enviar Texto via WhatsApp / Apps", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }

                    Button(
                        onClick = {
                            val ok = QuoteExportHelper.shareQuotePdf(
                                context = context,
                                quote = target,
                                client = matchedClient,
                                company = companyProfile
                            )
                            if (!ok) {
                                Toast.makeText(context, "Erro ao gerar o PDF do orçamento.", Toast.LENGTH_SHORT).show()
                            }
                            quoteToSend = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("button_send_quote_pdf"),
                        colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Enviar Orçamento em PDF", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            QuoteExportHelper.copyQuoteTextToClipboard(context, target, companyProfile)
                            Toast.makeText(context, "Texto do orçamento copiado!", Toast.LENGTH_SHORT).show()
                            quoteToSend = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Create, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Copiar Texto do Orçamento", fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { quoteToSend = null }) {
                    Text("Fechar")
                }
            }
        )
    }

    // Confirm Quote -> Convert to Ticket Dialog
    if (quoteToConfirm != null) {
        val target = quoteToConfirm!!
        var startTimerNow by remember(target.id) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { quoteToConfirm = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Confirmar Orçamento?", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Ao confirmar ${target.quoteNumber} (${target.clientName}), ele será aprovado e convertido automaticamente no chamado $nextTicketNumber.",
                        fontSize = 13.sp,
                        color = Color(0xFF334155)
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFF8FAFC),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(target.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF0F172A))
                            Text(
                                text = "${target.items.size} serviço(s) • Total: ${currencyFormat.format(target.totalAmount)}",
                                fontSize = 12.sp,
                                color = BelottoBluePrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { startTimerNow = !startTimerNow },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = startTimerNow,
                            onCheckedChange = { startTimerNow = it }
                        )
                        Text(
                            text = "Iniciar atendimento e cronômetro imediatamente",
                            fontSize = 12.sp,
                            color = Color(0xFF334155)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onConfirmQuoteToTicket(target, false, startTimerNow)
                        quoteToConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                    modifier = Modifier.testTag("button_confirm_convert_quote")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Confirmar e Abrir Chamado", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { quoteToConfirm = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Delete Confirmation Dialog
    if (quoteToDelete != null) {
        val target = quoteToDelete!!
        AlertDialog(
            onDismissRequest = { quoteToDelete = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEF4444))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Apagar Orçamento?", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text("Deseja realmente apagar o orçamento ${target.quoteNumber} (${target.clientName})?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteQuote(target.id)
                        quoteToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    modifier = Modifier.testTag("button_confirm_delete_quote")
                ) {
                    Text("Sim, Apagar")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { quoteToDelete = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun QuoteSummaryCard(
    title: String,
    value: String,
    bg: Color,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Surface(shape = RoundedCornerShape(6.dp), color = bg) {
                Text(
                    text = title,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    maxLines = 1
                )
            }
            Text(
                text = value,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuoteCard(
    quote: Quote,
    currencyFormat: NumberFormat,
    dateFormat: SimpleDateFormat,
    onEdit: () -> Unit,
    onSend: () -> Unit,
    onConfirm: () -> Unit,
    onOpenTicket: (Long) -> Unit,
    onMarkRefused: () -> Unit,
    onReopenPending: () -> Unit,
    onDelete: () -> Unit
) {
    val statusColor = when (quote.status) {
        QuoteStatus.PENDENTE -> StatusWaiting
        QuoteStatus.APROVADO -> StatusCompleted
        QuoteStatus.RECUSADO -> StatusCancelled
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEdit() }
            .testTag("quote_card_${quote.id}"),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = quote.quoteNumber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = BelottoBluePrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = dateFormat.format(Date(quote.createdAt)),
                        fontSize = 11.sp,
                        color = Color(0xFF94A3B8)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = statusColor.copy(alpha = 0.14f)
                ) {
                    val badgeLabel = if (quote.status == QuoteStatus.APROVADO && !quote.convertedTicketNumber.isNullOrBlank()) {
                        "Aprovado • ${quote.convertedTicketNumber}"
                    } else {
                        quote.status.label
                    }
                    Text(
                        text = badgeLabel,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = quote.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color(0xFF0F172A),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (quote.clientBranch.isNotBlank()) "${quote.clientName} • ${quote.clientBranch}" else quote.clientName,
                    fontSize = 13.sp,
                    color = Color(0xFF64748B)
                )
            }

            // Itemized summary preview
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFF8FAFC),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF1F5F9))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    quote.items.take(3).forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "• ${QuoteExportHelper.formatQuantity(item.quantity)}x ${item.description}",
                                fontSize = 12.sp,
                                color = Color(0xFF334155),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = currencyFormat.format(item.subtotal),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF1E293B)
                            )
                        }
                    }
                    if (quote.items.size > 3) {
                        Text(
                            text = "+ ${quote.items.size - 3} outro(s) serviço(s)/item(ns)",
                            fontSize = 11.sp,
                            color = BelottoBluePrimary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    HorizontalDivider(color = Color(0xFFE2E8F0), modifier = Modifier.padding(vertical = 2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Validade: ${quote.validityDays} dia(s)",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                        Text(
                            text = "Total: ${currencyFormat.format(quote.totalAmount)}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = BelottoBluePrimary
                        )
                    }
                }
            }

            // Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onSend,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .testTag("button_send_quote_${quote.id}"),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp), tint = BelottoBluePrimary)
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Enviar", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = BelottoBluePrimary)
                }

                if (quote.convertedTicketId != null) {
                    Button(
                        onClick = { onOpenTicket(quote.convertedTicketId) },
                        modifier = Modifier
                            .weight(1.3f)
                            .heightIn(min = 44.dp)
                            .testTag("button_open_converted_ticket_${quote.id}"),
                        colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Abrir ${quote.convertedTicketNumber ?: "Chamado"}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                } else if (quote.status != QuoteStatus.RECUSADO) {
                    Button(
                        onClick = onConfirm,
                        modifier = Modifier
                            .weight(1.3f)
                            .heightIn(min = 44.dp)
                            .testTag("button_confirm_quote_${quote.id}"),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Confirmar OS", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    OutlinedButton(
                        onClick = onReopenPending,
                        modifier = Modifier
                            .weight(1.3f)
                            .heightIn(min = 44.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Reabrir", fontSize = 12.sp)
                    }
                }

                if (quote.status == QuoteStatus.PENDENTE) {
                    IconButton(
                        onClick = onMarkRefused,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Marcar como Recusado",
                            tint = Color(0xFF64748B),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Apagar Orçamento",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
