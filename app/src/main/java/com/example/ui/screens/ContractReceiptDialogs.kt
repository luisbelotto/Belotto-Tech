package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.Client
import com.example.data.model.CompanyProfile
import com.example.data.model.ContractBillingHelper
import com.example.data.model.ContractInvoice
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import com.example.util.ExportHelper
import java.io.File
import java.text.NumberFormat
import java.util.Locale

@Composable
fun EmailRecipientsConfirmDialog(
    title: String,
    subtitle: String,
    initialEmails: List<String>,
    showAttachPdfToggle: Boolean = false,
    initialAttachPdf: Boolean = true,
    attachPdfToggleLabel: String = "Anexar Recibo em PDF no e-mail",
    showSaveToTargetCheckbox: Boolean = true,
    saveToTargetLabel: String = "Salvar e-mail(s) no cadastro deste contrato",
    onDismiss: () -> Unit,
    onConfirmSend: (
        emails: List<String>,
        saveToContract: Boolean,
        attachPdf: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val editableEmails = remember(initialEmails) {
        mutableStateListOf<String>().apply { addAll(initialEmails) }
    }
    var newEmailInput by remember { mutableStateOf("") }
    var saveToContract by remember { mutableStateOf(true) }
    var attachPdf by remember { mutableStateOf(initialAttachPdf) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = BelottoBluePrimary
                    )
                }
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
                Text(
                    text = "Destinatário(s) do E-mail",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0F172A)
                )
                Text(
                    text = "Confira ou altere o(s) e-mail(s) cadastrado(s) e adicione outras contas se desejar:",
                    fontSize = 11.5.sp,
                    color = Color(0xFF64748B)
                )

                if (editableEmails.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFFEF3C7),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Nenhum e-mail cadastrado ainda. Informe pelo menos um e-mail abaixo.",
                            modifier = Modifier.padding(10.dp),
                            fontSize = 11.5.sp,
                            color = Color(0xFF92400E)
                        )
                    }
                } else {
                    editableEmails.forEachIndexed { index, emailValue ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = emailValue,
                                onValueChange = { updated ->
                                    editableEmails[index] = updated
                                },
                                label = { Text("E-mail ${index + 1}") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("input_confirm_email_$index")
                            )
                            IconButton(
                                onClick = { editableEmails.removeAt(index) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("button_remove_confirm_email_$index")
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Remover e-mail ${index + 1}",
                                    tint = Color(0xFFEF4444)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = newEmailInput,
                        onValueChange = { newEmailInput = it },
                        label = { Text("Adicionar conta de e-mail") },
                        placeholder = { Text("exemplo@empresa.com.br") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_add_extra_email")
                    )
                    FilledTonalIconButton(
                        onClick = {
                            val parsed = ContractBillingHelper.parseEmailList(newEmailInput)
                            if (parsed.isNotEmpty()) {
                                parsed.forEach { candidate ->
                                    if (editableEmails.none { it.equals(candidate, ignoreCase = true) }) {
                                        editableEmails.add(candidate)
                                    }
                                }
                                newEmailInput = ""
                            }
                        },
                        enabled = newEmailInput.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("button_add_extra_email")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Adicionar conta de e-mail")
                    }
                }

                if (showAttachPdfToggle) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BelottoCyanLight.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, BelottoBluePrimary.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = attachPdfToggleLabel,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF0F172A),
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = attachPdf,
                                onCheckedChange = { attachPdf = it },
                                modifier = Modifier.testTag("switch_receipt_email_attach_pdf")
                            )
                        }
                    }
                }

                if (showSaveToTargetCheckbox) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = saveToContract,
                            onCheckedChange = { saveToContract = it },
                            modifier = Modifier.testTag("checkbox_save_emails_to_contract")
                        )
                        Text(
                            text = saveToTargetLabel,
                            fontSize = 12.sp,
                            color = Color(0xFF334155)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val combinedRaw = (editableEmails.toList() + ContractBillingHelper.parseEmailList(newEmailInput))
                        .joinToString(",")
                    val finalEmails = ContractBillingHelper.parseEmailList(combinedRaw)
                    if (finalEmails.isEmpty()) {
                        Toast.makeText(
                            context,
                            "Informe pelo menos um e-mail para enviar.",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        onConfirmSend(finalEmails, saveToContract, attachPdf)
                    }
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("button_confirm_send_email_recipients"),
                colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Enviar E-mail")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
fun ContractReceiptShareDialog(
    invoice: ContractInvoice,
    clients: List<Client>,
    companyProfile: CompanyProfile,
    onUpdateInvoiceEmails: (ContractInvoice, List<String>) -> Unit = { _, _ -> },
    onUpdateInvoicePaidDate: ((ContractInvoice, Long) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }

    val matchedClient = remember(invoice, clients) {
        clients.firstOrNull { it.id == invoice.clientId }
            ?: clients.firstOrNull { it.name.equals(invoice.clientName, ignoreCase = true) }
    }

    var showEmailRecipientsDialog by remember { mutableStateOf(false) }

    val initialEmails = remember(invoice.clientEmail, matchedClient?.email) {
        val fromInvoice = ContractBillingHelper.parseEmailList(invoice.clientEmail)
        if (fromInvoice.isNotEmpty()) fromInvoice
        else ContractBillingHelper.parseEmailList(matchedClient?.email.orEmpty())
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
                    modifier = Modifier.testTag("dialog_contract_receipt_title")
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val clientLogoFile = matchedClient?.logoFilePath?.let { File(it) }?.takeIf { it.exists() }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFECFDF5)),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFA7F3D0))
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
                            if (clientLogoFile != null) {
                                Surface(
                                    modifier = Modifier.size(38.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, Color(0xFFA7F3D0))
                                ) {
                                    AsyncImage(
                                        model = clientLogoFile,
                                        contentDescription = "Logo de ${invoice.clientName}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(3.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = invoice.clientName,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = Color(0xFF065F46)
                                )
                                Text(
                                    text = "Fatura ${invoice.invoiceNumber} • ${currencyFormat.format(invoice.amount)} paga",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = Color(0xFF047857)
                                )
                            }
                        }
                        Text(
                            text = "Contrato ${invoice.contractNumber} • ${invoice.referenceLabel}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF047857)
                        )
                        Text(
                            text = "Recibo com agradecimento pronto para enviar:",
                            fontSize = 12.sp,
                            color = Color(0xFF047857)
                        )
                    }
                }
                if (onUpdateInvoicePaidDate != null) {
                    com.example.ui.components.PaymentDateEditCard(
                        paidAtMillis = invoice.paidAt ?: System.currentTimeMillis(),
                        onClick = {
                            com.example.ui.components.openPaymentDatePicker(
                                context = context,
                                initialMillis = invoice.paidAt ?: System.currentTimeMillis()
                            ) { picked ->
                                onUpdateInvoicePaidDate(invoice, picked)
                            }
                        },
                        testTag = "button_edit_receipt_contract_paid_date"
                    )
                }

                Button(
                    onClick = {
                        ExportHelper.shareContractReceiptWhatsAppText(context, invoice, companyProfile)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("button_send_contract_receipt_whatsapp"),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Enviar Recibo no WhatsApp", fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = { showEmailRecipientsDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("button_send_contract_receipt_email"),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF047857)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Enviar Recibo por E-mail", fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        val ok = ExportHelper.shareContractReceiptPdf(context, invoice, matchedClient, companyProfile)
                        if (!ok) {
                            Toast.makeText(context, "Não foi possível gerar o PDF do recibo.", Toast.LENGTH_SHORT).show()
                        } else {
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("button_send_contract_receipt_pdf"),
                    colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Enviar Recibo em PDF", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        ExportHelper.copyContractReceiptTextToClipboard(context, invoice, companyProfile)
                        Toast.makeText(context, "Recibo copiado com agradecimento!", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("button_copy_contract_receipt_text"),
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

    if (showEmailRecipientsDialog) {
        EmailRecipientsConfirmDialog(
            title = "Enviar Recibo por E-mail",
            subtitle = "Fatura ${invoice.invoiceNumber} • ${invoice.clientName}",
            initialEmails = initialEmails,
            showAttachPdfToggle = true,
            initialAttachPdf = true,
            onDismiss = { showEmailRecipientsDialog = false },
            onConfirmSend = { emails, saveToContract, attachPdf ->
                if (saveToContract) {
                    onUpdateInvoiceEmails(invoice, emails)
                }
                val updatedInvoice = invoice.copy(clientEmail = ContractBillingHelper.joinEmailList(emails))
                val ok = ExportHelper.shareContractReceiptEmail(
                    context = context,
                    invoice = updatedInvoice,
                    client = matchedClient,
                    company = companyProfile,
                    recipientEmailsOverride = emails,
                    attachPdf = attachPdf
                )
                if (!ok) {
                    Toast.makeText(context, "Não foi possível abrir o aplicativo de e-mail.", Toast.LENGTH_SHORT).show()
                }
                showEmailRecipientsDialog = false
                onDismiss()
            }
        )
    }
}
