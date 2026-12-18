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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.KeyboardType
import com.example.data.model.Client
import com.example.data.model.CompanyProfile
import com.example.data.model.Quote
import com.example.data.model.QuoteStatus
import com.example.data.model.SaleBillingHelper
import com.example.data.model.SalePaymentMethod
import com.example.data.model.SalePaymentType
import com.example.ui.theme.*
import com.example.util.QuoteExportHelper
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class QuoteApprovalTarget {
    TICKET,
    SALE
}

data class QuoteSaleConversionOptions(
    val paymentType: SalePaymentType = SalePaymentType.A_VISTA,
    val paymentMethod: SalePaymentMethod = SalePaymentMethod.PIX,
    val isCashPaid: Boolean = false,
    val downPayment: Double = 0.0,
    val downPaymentPaid: Boolean = true,
    val installmentCount: Int = 2,
    val firstDueDate: Long = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_MONTH, 30)
        set(Calendar.HOUR_OF_DAY, 9)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis,
    val remindersEnabled: Boolean = true,
    val reminderLeadDays: Int = SaleBillingHelper.DEFAULT_REMINDER_LEAD_DAYS
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotesScreen(
    quotes: List<Quote>,
    clients: List<Client>,
    companyProfile: CompanyProfile,
    nextQuoteNumber: String,
    nextTicketNumber: String,
    nextSaleNumber: String = "#VND-1001",
    isAdmin: Boolean = true,
    externalOpenNewQuoteSignal: Int = 0,
    onSaveQuote: (Quote) -> Unit,
    onDeleteQuote: (Long) -> Unit,
    onUpdateQuoteStatus: (Quote, QuoteStatus) -> Unit,
    onConfirmQuoteToTicket: (Quote, Boolean, Boolean) -> Unit,
    onConfirmQuoteToSale: (Quote, QuoteSaleConversionOptions) -> Unit = { _, _ -> },
    onOpenConvertedTicket: (Long) -> Unit,
    onOpenConvertedSale: (Long) -> Unit = {}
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
                            text = if (isAdmin) {
                                "Propostas comerciais • converter em chamado ou venda"
                            } else {
                                "Propostas comerciais • converter em chamado"
                            },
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
                        isAdmin = isAdmin,
                        currencyFormat = currencyFormat,
                        dateFormat = dateFormat,
                        onEdit = {
                            editingQuote = quote
                            showEditDialog = true
                        },
                        onSend = { quoteToSend = quote },
                        onConfirm = { quoteToConfirm = quote },
                        onOpenTicket = { ticketId -> onOpenConvertedTicket(ticketId) },
                        onOpenSale = { saleId -> onOpenConvertedSale(saleId) },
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

    // Confirm Quote -> Convert to Ticket or Sale Dialog
    if (quoteToConfirm != null) {
        val target = quoteToConfirm!!
        var approvalTarget by remember(target.id, isAdmin) { mutableStateOf(QuoteApprovalTarget.TICKET) }
        var startTimerNow by remember(target.id) { mutableStateOf(false) }

        var salePaymentType by remember(target.id) { mutableStateOf(SalePaymentType.A_VISTA) }
        var salePaymentMethod by remember(target.id) { mutableStateOf(SalePaymentMethod.PIX) }
        var saleIsCashPaid by remember(target.id) { mutableStateOf(false) }
        var saleDownPaymentText by remember(target.id) { mutableStateOf("") }
        var saleDownPaymentPaid by remember(target.id) { mutableStateOf(true) }
        var saleInstallmentCount by remember(target.id) { mutableIntStateOf(2) }
        var saleFirstDueDate by remember(target.id) {
            mutableLongStateOf(
                Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_MONTH, 30)
                    set(Calendar.HOUR_OF_DAY, 9)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
            )
        }
        var saleRemindersEnabled by remember(target.id) { mutableStateOf(true) }
        var showDueDatePicker by remember { mutableStateOf(false) }

        val parsedDownPayment = (saleDownPaymentText.replace(',', '.').toDoubleOrNull() ?: 0.0)
            .coerceIn(0.0, target.totalAmount)
        val previewInstallments = remember(salePaymentType, target.totalAmount, parsedDownPayment, saleInstallmentCount, saleFirstDueDate) {
            if (salePaymentType == SalePaymentType.PARCELADO) {
                SaleBillingHelper.generateInstallments(
                    totalAmount = target.totalAmount,
                    downPayment = parsedDownPayment,
                    installmentCount = saleInstallmentCount,
                    firstDueDate = saleFirstDueDate
                )
            } else {
                emptyList()
            }
        }

        AlertDialog(
            onDismissRequest = { quoteToConfirm = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Aprovar Orçamento", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFF8FAFC),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "${target.quoteNumber} • ${target.clientName}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF64748B)
                            )
                            Text(target.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF0F172A))
                            Text(
                                text = "${target.items.size} item(ns) • Total: ${currencyFormat.format(target.totalAmount)}",
                                fontSize = 12.sp,
                                color = BelottoBluePrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (isAdmin) {
                        Text(
                            text = "Converter orçamento aprovado em:",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = Color(0xFF1E293B)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val ticketSelected = approvalTarget == QuoteApprovalTarget.TICKET
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { approvalTarget = QuoteApprovalTarget.TICKET }
                                    .testTag("option_approve_as_ticket"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (ticketSelected) Color(0xFFE0F2FE) else Color(0xFFF8FAFC),
                                border = androidx.compose.foundation.BorderStroke(
                                    width = if (ticketSelected) 2.dp else 1.dp,
                                    color = if (ticketSelected) BelottoBluePrimary else Color(0xFFCBD5E1)
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.Build,
                                            contentDescription = null,
                                            tint = if (ticketSelected) BelottoBluePrimary else Color(0xFF64748B),
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Chamado (OS)",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = if (ticketSelected) BelottoBluePrimary else Color(0xFF334155)
                                        )
                                    }
                                    Text(
                                        text = nextTicketNumber,
                                        fontSize = 11.sp,
                                        color = Color(0xFF64748B)
                                    )
                                }
                            }

                            val saleSelected = approvalTarget == QuoteApprovalTarget.SALE
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { approvalTarget = QuoteApprovalTarget.SALE }
                                    .testTag("option_approve_as_sale"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (saleSelected) Color(0xFFD1FAE5) else Color(0xFFF8FAFC),
                                border = androidx.compose.foundation.BorderStroke(
                                    width = if (saleSelected) 2.dp else 1.dp,
                                    color = if (saleSelected) Color(0xFF059669) else Color(0xFFCBD5E1)
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.ShoppingCart,
                                            contentDescription = null,
                                            tint = if (saleSelected) Color(0xFF059669) else Color(0xFF64748B),
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Venda",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = if (saleSelected) Color(0xFF065F46) else Color(0xFF334155)
                                        )
                                    }
                                    Text(
                                        text = nextSaleNumber,
                                        fontSize = 11.sp,
                                        color = Color(0xFF64748B)
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Converter orçamento aprovado em Chamado ($nextTicketNumber):",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = Color(0xFF1E293B)
                        )
                    }

                    if (!isAdmin || approvalTarget == QuoteApprovalTarget.TICKET) {
                        Text(
                            text = "Será aberto o chamado $nextTicketNumber com todos os serviços e valores do orçamento.",
                            fontSize = 12.sp,
                            color = Color(0xFF475569)
                        )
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
                    } else {
                        Text(
                            text = "Será registrada a venda $nextSaleNumber no módulo Financeiro com os itens do orçamento.",
                            fontSize = 12.sp,
                            color = Color(0xFF475569)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = salePaymentType == SalePaymentType.A_VISTA,
                                onClick = { salePaymentType = SalePaymentType.A_VISTA },
                                label = { Text("À Vista", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("chip_quote_sale_avista")
                            )
                            FilterChip(
                                selected = salePaymentType == SalePaymentType.PARCELADO,
                                onClick = { salePaymentType = SalePaymentType.PARCELADO },
                                label = { Text("Parcelado", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("chip_quote_sale_parcelado")
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SalePaymentMethod.values().forEach { method ->
                                FilterChip(
                                    selected = salePaymentMethod == method,
                                    onClick = { salePaymentMethod = method },
                                    label = { Text(method.label, fontSize = 11.sp) }
                                )
                            }
                        }

                        if (salePaymentType == SalePaymentType.A_VISTA) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { saleIsCashPaid = !saleIsCashPaid },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = saleIsCashPaid,
                                    onCheckedChange = { saleIsCashPaid = it }
                                )
                                Text(
                                    text = "Pagamento já recebido (marcar como pago)",
                                    fontSize = 12.sp,
                                    color = Color(0xFF334155)
                                )
                            }
                        } else {
                            OutlinedTextField(
                                value = saleDownPaymentText,
                                onValueChange = { saleDownPaymentText = it },
                                label = { Text("Entrada opcional (R$)", fontSize = 12.sp) },
                                placeholder = { Text("0.00") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (parsedDownPayment > 0.009) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { saleDownPaymentPaid = !saleDownPaymentPaid },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = saleDownPaymentPaid,
                                        onCheckedChange = { saleDownPaymentPaid = it }
                                    )
                                    Text(
                                        text = "Entrada já recebida",
                                        fontSize = 12.sp,
                                        color = Color(0xFF334155)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Parcelas", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Color(0xFF334155))
                                    val firstInstVal = previewInstallments.firstOrNull()?.amount ?: 0.0
                                    Text(
                                        text = "${saleInstallmentCount}x de ${currencyFormat.format(firstInstVal)}",
                                        fontSize = 11.sp,
                                        color = Color(0xFF059669),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    FilledTonalIconButton(
                                        onClick = { if (saleInstallmentCount > 2) saleInstallmentCount-- },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Text("-", fontWeight = FontWeight.Bold)
                                    }
                                    Text(
                                        text = "${saleInstallmentCount}x",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp)
                                    )
                                    FilledTonalIconButton(
                                        onClick = { if (saleInstallmentCount < 36) saleInstallmentCount++ },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Text("+", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = { showDueDatePicker = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("1º Vencimento: ${dateFormat.format(Date(saleFirstDueDate))}", fontSize = 12.sp)
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { saleRemindersEnabled = !saleRemindersEnabled },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = saleRemindersEnabled,
                                    onCheckedChange = { saleRemindersEnabled = it }
                                )
                                Text(
                                    text = "Gerar lembretes de cobrança das parcelas",
                                    fontSize = 12.sp,
                                    color = Color(0xFF334155)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (!isAdmin || approvalTarget == QuoteApprovalTarget.TICKET) {
                            onConfirmQuoteToTicket(target, false, startTimerNow)
                        } else {
                            onConfirmQuoteToSale(
                                target,
                                QuoteSaleConversionOptions(
                                    paymentType = salePaymentType,
                                    paymentMethod = salePaymentMethod,
                                    isCashPaid = saleIsCashPaid,
                                    downPayment = parsedDownPayment,
                                    downPaymentPaid = saleDownPaymentPaid,
                                    installmentCount = saleInstallmentCount,
                                    firstDueDate = saleFirstDueDate,
                                    remindersEnabled = saleRemindersEnabled
                                )
                            )
                        }
                        quoteToConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isAdmin && approvalTarget == QuoteApprovalTarget.SALE) Color(0xFF059669) else BelottoBluePrimary
                    ),
                    modifier = Modifier.testTag("button_confirm_convert_quote")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isAdmin && approvalTarget == QuoteApprovalTarget.SALE) "Aprovar e Gerar Venda" else "Aprovar e Abrir Chamado",
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { quoteToConfirm = null }) {
                    Text("Cancelar")
                }
            }
        )

        if (showDueDatePicker) {
            val pickerState = rememberDatePickerState(initialSelectedDateMillis = saleFirstDueDate)
            DatePickerDialog(
                onDismissRequest = { showDueDatePicker = false },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pickerState.selectedDateMillis?.let { picked ->
                                val utcCal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
                                    timeInMillis = picked
                                }
                                val localCal = Calendar.getInstance().apply {
                                    set(
                                        utcCal.get(Calendar.YEAR),
                                        utcCal.get(Calendar.MONTH),
                                        utcCal.get(Calendar.DAY_OF_MONTH),
                                        9,
                                        0,
                                        0
                                    )
                                    set(Calendar.MILLISECOND, 0)
                                }
                                saleFirstDueDate = localCal.timeInMillis
                            }
                            showDueDatePicker = false
                        }
                    ) {
                        Text("OK")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDueDatePicker = false }) {
                        Text("Cancelar")
                    }
                }
            ) {
                DatePicker(state = pickerState)
            }
        }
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
    isAdmin: Boolean = true,
    currencyFormat: NumberFormat,
    dateFormat: SimpleDateFormat,
    onEdit: () -> Unit,
    onSend: () -> Unit,
    onConfirm: () -> Unit,
    onOpenTicket: (Long) -> Unit,
    onOpenSale: (Long) -> Unit,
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
                    val badgeLabel = when {
                        quote.status == QuoteStatus.APROVADO && !quote.convertedTicketNumber.isNullOrBlank() ->
                            "Aprovado • ${quote.convertedTicketNumber}"
                        quote.status == QuoteStatus.APROVADO && !quote.convertedSaleNumber.isNullOrBlank() ->
                            "Aprovado • ${quote.convertedSaleNumber}"
                        else -> quote.status.label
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
                } else if (quote.convertedSaleId != null) {
                    if (isAdmin) {
                        Button(
                            onClick = { onOpenSale(quote.convertedSaleId) },
                            modifier = Modifier
                                .weight(1.3f)
                                .heightIn(min = 44.dp)
                                .testTag("button_open_converted_sale_${quote.id}"),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F766E)),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Abrir ${quote.convertedSaleNumber ?: "Venda"}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Surface(
                            modifier = Modifier
                                .weight(1.3f)
                                .heightIn(min = 44.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFF1F5F9),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFCBD5E1))
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                Text("Convertido em Venda", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF475569))
                            }
                        }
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
                        Text("Aprovar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
