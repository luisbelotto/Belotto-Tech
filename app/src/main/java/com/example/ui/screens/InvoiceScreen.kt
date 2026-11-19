package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Share
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.CompanyProfile
import com.example.data.model.Ticket
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.BelottoBlueDark
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import com.example.util.ExportHelper
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceScreen(
    ticket: Ticket,
    companyProfile: CompanyProfile,
    onBack: () -> Unit,
    onMarkPaid: () -> Unit,
    onUpdateTicket: ((Ticket) -> Unit)? = null
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")) }
    var showShareDialog by remember { mutableStateOf(false) }
    var showReceiptDialog by remember { mutableStateOf(false) }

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
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                }
            }

            // Share Options Row (WhatsApp Text & PDF)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        ExportHelper.shareInvoiceWhatsAppText(context, ticket, companyProfile)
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
                    Text("WhatsApp (Texto)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                OutlinedButton(
                    onClick = {
                        ExportHelper.shareInvoice(context, ticket, companyProfile)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("button_invoice_pdf"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(17.dp), tint = BelottoBluePrimary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Enviar PDF", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BelottoBluePrimary)
                }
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
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFA7F3D0))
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
            ticket = ticket.copy(isPaid = true),
            companyProfile = companyProfile,
            onDismiss = { showReceiptDialog = false }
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
                        text = "Escolha o formato para enviar a fatura ao cliente:",
                        fontSize = 13.sp,
                        color = Color(0xFF64748B)
                    )
                    Button(
                        onClick = {
                            ExportHelper.shareInvoiceWhatsAppText(context, ticket, companyProfile)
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
                        Text("Enviar Texto via WhatsApp", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            ExportHelper.shareInvoice(context, ticket, companyProfile)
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
                        Text("Enviar Fatura em PDF", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            ExportHelper.copyInvoiceTextToClipboard(context, ticket, companyProfile)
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
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }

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
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFECFDF5)),
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFA7F3D0))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Fatura ${ticket.ticketNumber} • ${currencyFormat.format(ticket.totalAmount)} paga",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = Color(0xFF065F46)
                        )
                        Text(
                            text = "Envie agora o recibo quitado com mensagem de agradecimento para ${ticket.clientName}:",
                            fontSize = 12.sp,
                            color = Color(0xFF047857)
                        )
                    }
                }

                Button(
                    onClick = {
                        ExportHelper.shareReceiptWhatsAppText(context, ticket, companyProfile)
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
                        ExportHelper.shareReceiptPdf(context, ticket, companyProfile)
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
                        ExportHelper.copyReceiptTextToClipboard(context, ticket, companyProfile)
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
