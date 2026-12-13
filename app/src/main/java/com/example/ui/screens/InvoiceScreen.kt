package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.Client
import com.example.data.model.CompanyProfile
import com.example.data.model.ContractBillingHelper
import com.example.data.model.Sale
import com.example.data.model.Ticket
import com.example.ui.components.AttachSalePdfsCard
import com.example.ui.components.FiscalNoteAttachmentsCard
import com.example.ui.components.PaymentDateEditCard
import com.example.ui.components.openPaymentDatePicker
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.BelottoBlueDark
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import com.example.util.ExportHelper
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceScreen(
    ticket: Ticket,
    companyProfile: CompanyProfile,
    client: Client? = null,
    sales: List<Sale> = emptyList(),
    clients: List<Client> = emptyList(),
    onBack: () -> Unit,
    onMarkPaid: () -> Unit,
    onUpdateTicket: ((Ticket) -> Unit)? = null
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")) }
    var showShareDialog by remember { mutableStateOf(false) }
    var showEmailDialog by remember { mutableStateOf(false) }
    var showReceiptDialog by remember { mutableStateOf(false) }
    var localAttachments by remember(ticket.id, ticket.fiscalNoteAttachments) {
        mutableStateOf(ticket.fiscalNoteAttachments)
    }
    val candidateSales = remember(ticket.clientId, ticket.clientName, sales) {
        ContractBillingHelper.resolveCandidateSalesForClient(
            clientId = ticket.clientId,
            clientName = ticket.clientName,
            sales = sales
        )
    }
    var selectedPdfSaleIds by remember(ticket.id) {
        mutableStateOf<Set<Long>>(emptySet())
    }
    val selectedPdfSales = remember(candidateSales, selectedPdfSaleIds) {
        candidateSales.filter { it.id in selectedPdfSaleIds }
    }
    val attachmentBadge = remember(localAttachments.size, selectedPdfSales.size) {
        when {
            localAttachments.isNotEmpty() && selectedPdfSales.isNotEmpty() -> " (+NF +Venda)"
            localAttachments.isNotEmpty() -> " (+NF)"
            selectedPdfSales.isNotEmpty() -> " (+Venda)"
            else -> ""
        }
    }
    val effectiveTicket = remember(ticket, localAttachments) {
        ticket.copy(fiscalNoteAttachments = localAttachments)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Fatura de Serviços", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showShareDialog = true },
                        modifier = Modifier.testTag("button_invoice_share_menu")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Compartilhar Fatura")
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
            // Billing Mode Switcher (especially helpful for tickets converted from Quotes)
            if (onUpdateTicket != null && (ticket.quoteItems.isNotEmpty() || ticket.fixedServiceFee > 0.0 || ticket.workedSeconds > 0L)) {
                val isServiceValueMode = ticket.fixedServiceFee > 0.0 && ticket.hourlyRate <= 0.0
                val isHourlyMode = !isServiceValueMode && ticket.fixedServiceFee <= 0.0
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Cobrança:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF475569)
                        )
                        FilterChip(
                            selected = isHourlyMode,
                            onClick = {
                                val fallbackRate = companyProfile.defaultHourlyRate.takeIf { it > 0.0 } ?: 120.0
                                onUpdateTicket(
                                    ticket.copy(
                                        hourlyRate = if (ticket.hourlyRate > 0.0) ticket.hourlyRate else fallbackRate,
                                        fixedServiceFee = 0.0
                                    )
                                )
                            },
                            modifier = Modifier.testTag("invoice_chip_hourly"),
                            label = { Text("Por Hora", fontSize = 12.sp) }
                        )
                        FilterChip(
                            selected = isServiceValueMode,
                            onClick = {
                                val targetServiceValue = when {
                                    ticket.fixedServiceFee > 0.0 -> ticket.fixedServiceFee
                                    ticket.quoteNetTotal > 0.0 -> ticket.quoteNetTotal
                                    else -> 0.0
                                }
                                onUpdateTicket(
                                    ticket.copy(
                                        hourlyRate = 0.0,
                                        fixedServiceFee = targetServiceValue
                                    )
                                )
                            },
                            modifier = Modifier.testTag("invoice_chip_service_value"),
                            label = { Text("Valor por Serviço", fontSize = 12.sp) }
                        )
                    }
                }
            }

            // Document Card (Simulating standard letterhead invoice with logo)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0)),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Logo and Company Details Row (Prominent logo placement)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.logo_belotto_horizontal),
                            contentDescription = "Belotto Informática",
                            modifier = Modifier
                                .height(46.dp)
                                .widthIn(max = 220.dp)
                        )

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "FATURA",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = BelottoBluePrimary
                            )
                            Text(
                                text = "Nº ${ticket.ticketNumber.replace("#", "")}",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = Color(0xFF64748B)
                            )
                            Text(
                                text = dateFormat.format(Date()),
                                fontSize = 11.sp,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    }

                    HorizontalDivider(color = Color(0xFFF1F5F9))

                    // Company Information
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(companyProfile.companyName, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = BelottoBlueDark)
                        if (companyProfile.document.isNotBlank()) {
                            Text("CNPJ/CPF: ${companyProfile.document}", fontSize = 12.sp, color = Color(0xFF64748B))
                        }
                        if (companyProfile.phone.isNotBlank()) {
                            Text("Contato: ${companyProfile.phone} • ${companyProfile.email}", fontSize = 12.sp, color = Color(0xFF64748B))
                        }
                        if (companyProfile.address.isNotBlank()) {
                            Text("Endereço: ${companyProfile.address}", fontSize = 12.sp, color = Color(0xFF64748B))
                        }
                    }

                    HorizontalDivider(color = Color(0xFFE2E8F0))

                    // Client details
                    val clientLogoFile = client?.logoFilePath?.let { File(it) }?.takeIf { it.exists() }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (clientLogoFile != null) {
                            Surface(
                                modifier = Modifier.size(56.dp),
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFF8FAFC),
                                border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                            ) {
                                AsyncImage(
                                    model = clientLogoFile,
                                    contentDescription = "Logo de ${ticket.clientName}",
                                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(4.dp)
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("DADOS DO CLIENTE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = BelottoBluePrimary)
                            Text(ticket.clientName, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF1E293B))
                            if (ticket.clientPhone.isNotBlank()) {
                                Text("Telefone: ${ticket.clientPhone}", fontSize = 12.sp, color = Color(0xFF64748B))
                            }
                            if (ticket.clientEmail.isNotBlank()) {
                                Text("E-mail: ${ticket.clientEmail}", fontSize = 12.sp, color = Color(0xFF64748B))
                            }
                            if (ticket.equipment.isNotBlank()) {
                                Text("Equipamento: ${ticket.equipment}", fontSize = 12.sp, color = Color(0xFF64748B))
                            }
                        }
                    }

                    HorizontalDivider(color = Color(0xFFE2E8F0))

                    // Line Items
                    Text("DISCRIMINAÇÃO DOS SERVIÇOS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = BelottoBluePrimary)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val showLaborRow = ticket.workedSeconds > 0L &&
                            (ticket.hourlyRate > 0.0 || ticket.laborCost > 0.0 || ticket.fixedServiceFee <= 0.0)

                        // Labor (hourly - only when hours were recorded)
                        if (showLaborRow) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ticket.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(
                                        "Tempo trabalhado: ${ticket.formattedDuration} @ ${currencyFormat.format(ticket.hourlyRate)}/h",
                                        fontSize = 11.sp,
                                        color = Color(0xFF64748B)
                                    )
                                }
                                Text(currencyFormat.format(ticket.laborCost), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }

                        // Service Value (Valor por Serviço) - Pull items from Quote when available
                        if (ticket.fixedServiceFee > 0.0) {
                            if (ticket.quoteItems.isNotEmpty()) {
                                ticket.quoteItems.forEach { item ->
                                    val qtyStr = if (item.quantity % 1.0 == 0.0) {
                                        item.quantity.toInt().toString()
                                    } else {
                                        String.format(Locale("pt", "BR"), "%.2f", item.quantity)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.description, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color(0xFF1E293B))
                                            Text(
                                                "Qtd: ${qtyStr} × ${currencyFormat.format(item.unitPrice)}",
                                                fontSize = 11.sp,
                                                color = Color(0xFF64748B)
                                            )
                                        }
                                        Text(currencyFormat.format(item.subtotal), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    }
                                }
                                if (ticket.quoteDiscount > 0.0) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Desconto (${ticket.sourceQuoteNumber ?: "Orçamento"})",
                                            fontSize = 12.sp,
                                            color = Color(0xFF64748B),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "-${currencyFormat.format(ticket.quoteDiscount)}",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = Color(0xFFEF4444)
                                        )
                                    }
                                }
                                val diff = ticket.fixedServiceFee - ticket.quoteNetTotal
                                if (kotlin.math.abs(diff) > 0.01) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Ajuste Valor por Serviço",
                                            fontSize = 12.sp,
                                            color = Color(0xFF64748B),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = currencyFormat.format(diff),
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            } else {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Valor por Serviço", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color(0xFF1E293B))
                                        if (!showLaborRow) {
                                            Text(ticket.title, fontSize = 11.sp, color = Color(0xFF64748B))
                                        }
                                    }
                                    Text(currencyFormat.format(ticket.fixedServiceFee), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                            }
                        }

                        // Parts / Expenses
                        if (ticket.partsAndExpenses > 0.0) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Peças e Componentes Aplicados", fontSize = 13.sp, color = Color(0xFF475569))
                                    if (ticket.partsDescription.isNotBlank()) {
                                        Text(ticket.partsDescription, fontSize = 11.sp, color = Color(0xFF94A3B8))
                                    }
                                }
                                Text(currencyFormat.format(ticket.partsAndExpenses), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }

                    HorizontalDivider(color = Color(0xFFCBD5E1), thickness = 1.5.dp)

                    // Grand Total
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("VALOR TOTAL", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = BelottoBlueDark)
                        Text(
                            currencyFormat.format(ticket.totalAmount),
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = BelottoBluePrimary
                        )
                    }

                    val appliedSolution = remember(ticket.technicianNotes, ticket.solutionNotes) {
                        ExportHelper.resolveAppliedSolutionText(ticket)
                    }
                    if (appliedSolution.isNotBlank()) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("card_invoice_applied_solution"),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "SOLUÇÃO APLICADA",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = BelottoBluePrimary
                                )
                                Text(
                                    text = appliedSolution,
                                    fontSize = 12.5.sp,
                                    color = Color(0xFF334155),
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }

                    // Payment details / Pix
                    if (companyProfile.pixKey.isNotBlank()) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = BelottoCyanLight),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("PAGAMENTO VIA PIX", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = BelottoBlueDark)
                                Text("Chave (${companyProfile.pixKeyType}): ${companyProfile.pixKey}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = BelottoBluePrimary)
                                if (companyProfile.bankInfo.isNotBlank()) {
                                    Text("Banco: ${companyProfile.bankInfo}", fontSize = 11.sp, color = Color(0xFF475569))
                                }
                            }
                        }
                    }

                    if (companyProfile.invoiceNotes.isNotBlank()) {
                        Text(
                            text = companyProfile.invoiceNotes,
                            fontSize = 11.sp,
                            color = Color(0xFF94A3B8)
                        )
                    }

                    Text(
                        text = ExportHelper.resolveCompanyWebsite(companyProfile),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = BelottoBluePrimary,
                        modifier = Modifier.testTag("text_invoice_company_website")
                    )
                }
            }

            FiscalNoteAttachmentsCard(
                attachments = localAttachments,
                storageSubFolder = "ticket_${ticket.id}",
                onAttachmentsChanged = { updatedList ->
                    localAttachments = updatedList
                    onUpdateTicket?.invoke(ticket.copy(fiscalNoteAttachments = updatedList))
                },
                testTagPrefix = "ticket_invoice_nf"
            )

            AttachSalePdfsCard(
                clientName = ticket.clientName,
                candidateSales = candidateSales,
                selectedSaleIds = selectedPdfSaleIds,
                onSelectionChanged = { selectedPdfSaleIds = it },
                testTagPrefix = "ticket_invoice_sale_pdf"
            )

            // Share Options Row (WhatsApp & E-mail + PDF)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        ExportHelper.shareInvoiceWhatsAppText(
                            context = context,
                            ticket = effectiveTicket,
                            company = companyProfile,
                            attachedSales = selectedPdfSales,
                            clients = clients,
                            client = client
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("button_invoice_whatsapp_text"),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "WhatsApp$attachmentBadge",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                Button(
                    onClick = { showEmailDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("button_invoice_email"),
                    colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "E-mail$attachmentBadge",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    ExportHelper.shareInvoice(
                        context = context,
                        ticket = effectiveTicket,
                        company = companyProfile,
                        client = client,
                        attachedSales = selectedPdfSales,
                        clients = clients
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("button_invoice_pdf"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BelottoBluePrimary.copy(alpha = 0.55f))
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(17.dp), tint = BelottoBluePrimary)
                Spacer(modifier = Modifier.width(6.dp))
                val pdfExtrasText = buildList {
                    if (localAttachments.isNotEmpty()) add("${localAttachments.size} NF")
                    if (selectedPdfSales.isNotEmpty()) add("${selectedPdfSales.size} Venda(s)")
                }.joinToString(" + ")
                Text(
                    text = if (pdfExtrasText.isNotEmpty()) {
                        "Enviar Fatura em PDF (+ $pdfExtrasText)"
                    } else {
                        "Enviar Fatura em PDF"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = BelottoBluePrimary
                )
            }

            // Mark Paid Button or Paid Receipt Section
            if (!ticket.isPaid) {
                Button(
                    onClick = {
                        onMarkPaid()
                        showReceiptDialog = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("button_mark_invoice_paid"),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Marcar como Pago", fontWeight = FontWeight.Bold)
                }
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFECFDF5)),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFFA7F3D0))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF059669), modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Fatura Paga • Recibo Disponível",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Color(0xFF065F46)
                            )
                        }
                        PaymentDateEditCard(
                            paidAtMillis = effectiveTicket.paidAt ?: System.currentTimeMillis(),
                            onClick = {
                                openPaymentDatePicker(
                                    context = context,
                                    initialMillis = effectiveTicket.paidAt ?: System.currentTimeMillis()
                                ) { picked ->
                                    onUpdateTicket?.invoke(effectiveTicket.copy(isPaid = true, paidAt = picked))
                                    Toast.makeText(context, "Data do pagamento atualizada!", Toast.LENGTH_SHORT).show()
                                }
                            },
                            testTag = "button_edit_ticket_paid_date"
                        )
                        Button(
                            onClick = { showReceiptDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("button_open_receipt_dialog"),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Enviar Recibo com Agradecimento", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showReceiptDialog) {
        ReceiptShareDialog(
            ticket = effectiveTicket.copy(
                isPaid = true,
                paidAt = effectiveTicket.paidAt ?: System.currentTimeMillis()
            ),
            companyProfile = companyProfile,
            client = client,
            onUpdatePaidDate = onUpdateTicket?.let { updater ->
                { picked ->
                    updater(effectiveTicket.copy(isPaid = true, paidAt = picked))
                }
            },
            onDismiss = { showReceiptDialog = false }
        )
    }

    if (showEmailDialog) {
        val registeredEmails = remember(effectiveTicket.clientEmail) {
            ContractBillingHelper.parseEmailList(effectiveTicket.clientEmail)
        }
        EmailRecipientsConfirmDialog(
            title = "Enviar Fatura por E-mail",
            subtitle = "OS ${effectiveTicket.ticketNumber} • ${effectiveTicket.clientName}",
            initialEmails = registeredEmails,
            showAttachPdfToggle = true,
            initialAttachPdf = true,
            attachPdfToggleLabel = "Anexar PDF da Fatura no e-mail",
            showSaveToTargetCheckbox = onUpdateTicket != null,
            saveToTargetLabel = "Salvar e-mail(s) neste chamado",
            onDismiss = { showEmailDialog = false },
            onConfirmSend = { emails, saveToTarget, attachPdf ->
                val updatedTicket = if (saveToTarget && onUpdateTicket != null) {
                    val saved = effectiveTicket.copy(clientEmail = ContractBillingHelper.joinEmailList(emails))
                    onUpdateTicket(saved)
                    saved
                } else {
                    effectiveTicket.copy(clientEmail = ContractBillingHelper.joinEmailList(emails))
                }
                val ok = ExportHelper.shareTicketInvoiceEmail(
                    context = context,
                    ticket = updatedTicket,
                    company = companyProfile,
                    recipientEmailsOverride = emails,
                    attachInvoicePdf = attachPdf,
                    client = client,
                    attachedSales = selectedPdfSales,
                    clients = clients
                )
                if (!ok) {
                    Toast.makeText(context, "Não foi possível abrir o aplicativo de e-mail.", Toast.LENGTH_SHORT).show()
                }
                showEmailDialog = false
            }
        )
    }

    if (showShareDialog) {
        AlertDialog(
            onDismissRequest = { showShareDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Share, contentDescription = null, tint = BelottoBluePrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Enviar Fatura ${ticket.ticketNumber}", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = when {
                            localAttachments.isNotEmpty() && selectedPdfSales.isNotEmpty() ->
                                "Escolha o canal de envio (${localAttachments.size} NF e ${selectedPdfSales.size} PDF(s) de venda irão junto):"
                            localAttachments.isNotEmpty() ->
                                "Escolha o canal de envio (as ${localAttachments.size} nota(s) fiscal(is) anexada(s) irão junto):"
                            selectedPdfSales.isNotEmpty() ->
                                "Escolha o canal de envio (${selectedPdfSales.size} PDF(s) de venda irão junto):"
                            else ->
                                "Escolha o formato para enviar a fatura ao cliente:"
                        },
                        fontSize = 13.sp,
                        color = Color(0xFF64748B)
                    )
                    Button(
                        onClick = {
                            ExportHelper.shareInvoiceWhatsAppText(
                                context = context,
                                ticket = effectiveTicket,
                                company = companyProfile,
                                attachedSales = selectedPdfSales,
                                clients = clients,
                                client = client
                            )
                            showShareDialog = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("dialog_button_invoice_whatsapp_text"),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (attachmentBadge.isNotEmpty()) "Enviar via WhatsApp$attachmentBadge" else "Enviar Texto via WhatsApp",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Button(
                        onClick = {
                            showShareDialog = false
                            showEmailDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("dialog_button_invoice_email"),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Enviar por E-mail$attachmentBadge",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Button(
                        onClick = {
                            ExportHelper.shareInvoice(
                                context = context,
                                ticket = effectiveTicket,
                                company = companyProfile,
                                client = client,
                                attachedSales = selectedPdfSales,
                                clients = clients
                            )
                            showShareDialog = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("dialog_button_invoice_pdf"),
                        colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Enviar Fatura em PDF$attachmentBadge",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            ExportHelper.copyInvoiceTextToClipboard(context, effectiveTicket, companyProfile)
                            Toast.makeText(context, "Texto da fatura copiado!", Toast.LENGTH_SHORT).show()
                            showShareDialog = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Create, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Copiar Texto da Fatura")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showShareDialog = false }) {
                    Text("Fechar")
                }
            }
        )
    }
}

@Composable
fun ReceiptShareDialog(
    ticket: Ticket,
    companyProfile: CompanyProfile,
    client: Client? = null,
    onUpdatePaidDate: ((Long) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    var currentPaidAt by remember(ticket.id, ticket.paidAt) {
        mutableLongStateOf(ticket.paidAt ?: System.currentTimeMillis())
    }
    val effectiveReceiptTicket = remember(ticket, currentPaidAt) {
        ticket.copy(paidAt = currentPaidAt)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Pagamento Confirmado!",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    modifier = Modifier.testTag("dialog_receipt_title")
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val receiptClientLogoFile = client?.logoFilePath?.let { File(it) }?.takeIf { it.exists() }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFECFDF5)),
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFA7F3D0))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (receiptClientLogoFile != null) {
                                Surface(
                                    modifier = Modifier.size(38.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFA7F3D0))
                                ) {
                                    AsyncImage(
                                        model = receiptClientLogoFile,
                                        contentDescription = "Logo de ${ticket.clientName}",
                                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(3.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = ticket.clientName,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = Color(0xFF065F46)
                                )
                                Text(
                                    text = "Fatura ${ticket.ticketNumber} • ${currencyFormat.format(ticket.totalAmount)} paga",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = Color(0xFF047857)
                                )
                            }
                        }
                        Text(
                            text = "Envie agora o recibo quitado com mensagem de agradecimento:",
                            fontSize = 11.5.sp,
                            color = Color(0xFF047857)
                        )
                    }
                }

                if (onUpdatePaidDate != null) {
                    PaymentDateEditCard(
                        paidAtMillis = currentPaidAt,
                        onClick = {
                            openPaymentDatePicker(context, currentPaidAt) { picked ->
                                currentPaidAt = picked
                                onUpdatePaidDate(picked)
                            }
                        },
                        testTag = "button_edit_receipt_ticket_paid_date"
                    )
                }

                Button(
                    onClick = {
                        ExportHelper.shareReceiptWhatsAppText(context, effectiveReceiptTicket, companyProfile)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("button_send_receipt_whatsapp"),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Enviar Recibo no WhatsApp", fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        ExportHelper.shareReceiptPdf(context, effectiveReceiptTicket, companyProfile, client)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("button_send_receipt_pdf"),
                    colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Enviar Recibo em PDF", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        ExportHelper.copyReceiptTextToClipboard(context, effectiveReceiptTicket, companyProfile)
                        Toast.makeText(context, "Recibo copiado com mensagem de agradecimento!", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("button_copy_receipt_text"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Create, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Copiar Texto do Recibo")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar")
            }
        }
    )
}
