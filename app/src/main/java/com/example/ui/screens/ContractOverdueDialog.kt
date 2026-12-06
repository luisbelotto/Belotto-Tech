package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Client
import com.example.data.model.CompanyProfile
import com.example.data.model.ContractBillingHelper
import com.example.data.model.ContractInvoice
import com.example.ui.theme.BelottoBluePrimary
import com.example.util.ExportHelper
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ContractOverdueAlertDialog(
    invoice: ContractInvoice,
    clients: List<Client>,
    companyProfile: CompanyProfile,
    onNoticeSent: (ContractInvoice) -> Unit,
    onMarkPaid: (ContractInvoice) -> Unit,
    onUpdateInvoiceEmails: (ContractInvoice, List<String>) -> Unit = { _, _ -> },
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }
    val daysOverdue = remember(invoice.dueDate) {
        ContractBillingHelper.daysOverdue(invoice.dueDate).coerceAtLeast(1)
    }

    val matchedClient = remember(invoice, clients) {
        clients.firstOrNull { it.id == invoice.clientId }
            ?: clients.firstOrNull { it.name.equals(invoice.clientName, ignoreCase = true) }
    }

    var confirmedToSend by remember(invoice.id) { mutableStateOf(false) }
    var showEmailRecipientsDialog by remember { mutableStateOf(false) }

    val registeredEmails = remember(invoice.clientEmail, matchedClient?.email) {
        val fromInvoice = ContractBillingHelper.parseEmailList(invoice.clientEmail)
        if (fromInvoice.isNotEmpty()) fromInvoice
        else ContractBillingHelper.parseEmailList(matchedClient?.email.orEmpty())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    tint = Color(0xFFDC2626)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Aviso de Fatura Vencida",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = Color(0xFF991B1B),
                    modifier = Modifier.testTag("dialog_overdue_invoice_alert")
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF2F2)),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFFCA5A5))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${invoice.invoiceNumber} • ${invoice.contractNumber}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Color(0xFF991B1B)
                            )
                            Text(
                                text = currencyFormat.format(invoice.amount),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color(0xFFDC2626)
                            )
                        }
                        Text(
                            text = invoice.clientName + if (invoice.clientBranch.isNotBlank()) " (${invoice.clientBranch})" else "",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = Color(0xFF1E293B)
                        )
                        Text(
                            text = "${invoice.title} • Ref: ${invoice.referenceLabel}",
                            fontSize = 12.sp,
                            color = Color(0xFF475569)
                        )
                        Text(
                            text = "Vencimento: ${dateFormat.format(Date(invoice.dueDate))} • $daysOverdue dia(s) sem pagamento",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFB91C1C)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFFFFBEB),
                    border = BorderStroke(1.dp, Color(0xFFFCD34D)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (!confirmedToSend) {
                            "Nenhuma mensagem foi enviada ao cliente automaticamente. O aviso de vencimento só será enviado se você confirmar abaixo."
                        } else {
                            "Envio confirmado por você! Escolha como deseja enviar o aviso de vencimento para ${invoice.clientName}:"
                        },
                        modifier = Modifier.padding(10.dp),
                        fontSize = 12.sp,
                        color = Color(0xFF92400E)
                    )
                }

                if (!confirmedToSend) {
                    Button(
                        onClick = { confirmedToSend = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("button_confirm_send_overdue"),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Confirmar e Enviar Aviso ao Cliente", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = { onMarkPaid(invoice) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("button_overdue_mark_paid"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color(0xFF047857))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Já Recebi — Marcar como Paga", color = Color(0xFF047857), fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Button(
                        onClick = {
                            ExportHelper.shareContractOverdueWhatsAppText(
                                context = context,
                                invoice = invoice,
                                company = companyProfile,
                                daysOverdue = daysOverdue
                            )
                            onNoticeSent(invoice)
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("button_send_overdue_whatsapp"),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Enviar Aviso no WhatsApp", fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = { showEmailRecipientsDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("button_send_overdue_email"),
                        colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Enviar Aviso por E-mail", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            ExportHelper.copyContractOverdueTextToClipboard(
                                context = context,
                                invoice = invoice,
                                company = companyProfile,
                                daysOverdue = daysOverdue
                            )
                            Toast.makeText(context, "Mensagem de aviso copiada!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("button_copy_overdue_text"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Create, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Copiar Texto do Aviso")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (confirmedToSend) {
                    TextButton(onClick = { confirmedToSend = false }) {
                        Text("Voltar")
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("button_dismiss_overdue_alert")
                ) {
                    Text(if (confirmedToSend) "Fechar" else "Não Enviar Agora")
                }
            }
        }
    )

    if (showEmailRecipientsDialog) {
        EmailRecipientsConfirmDialog(
            title = "Enviar Aviso de Vencimento por E-mail",
            subtitle = "Fatura ${invoice.invoiceNumber} • ${invoice.clientName}",
            initialEmails = registeredEmails,
            showAttachPdfToggle = false,
            onDismiss = { showEmailRecipientsDialog = false },
            onConfirmSend = { emails, saveToContract, _ ->
                if (saveToContract) {
                    onUpdateInvoiceEmails(invoice, emails)
                }
                val updatedInvoice = invoice.copy(clientEmail = ContractBillingHelper.joinEmailList(emails))
                ExportHelper.shareContractOverdueEmail(
                    context = context,
                    invoice = updatedInvoice,
                    company = companyProfile,
                    daysOverdue = daysOverdue,
                    recipientEmailsOverride = emails
                )
                onNoticeSent(updatedInvoice)
                showEmailRecipientsDialog = false
                onDismiss()
            }
        )
    }
}
