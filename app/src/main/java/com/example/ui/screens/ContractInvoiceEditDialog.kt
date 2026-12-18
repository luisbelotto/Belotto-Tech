package com.example.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.components.FiscalNoteAttachmentsCard
import com.example.ui.components.PaymentDateEditCard
import com.example.ui.components.openPaymentDatePicker
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun ContractInvoiceEditDialog(
    invoice: ContractInvoice,
    clients: List<Client>,
    contracts: List<ClientContract> = emptyList(),
    sales: List<Sale> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (ContractInvoice) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }

    val matchedClient = remember(invoice.clientId, invoice.clientName, clients) {
        clients.firstOrNull { it.id == invoice.clientId }
            ?: clients.firstOrNull { it.name.equals(invoice.clientName, ignoreCase = true) }
    }
    val linkedContract = remember(invoice.contractId, contracts) {
        contracts.firstOrNull { it.id == invoice.contractId }
    }

    val initialBaseAmount = remember(invoice.id, invoice.contractBaseAmount, invoice.amount, invoice.includedSales) {
        if (invoice.includedSales.isNotEmpty() || invoice.contractBaseAmount > 0.0) {
            invoice.contractBaseAmount
        } else {
            invoice.amount
        }
    }

    var title by remember(invoice.id) { mutableStateOf(invoice.title) }
    var description by remember(invoice.id) { mutableStateOf(invoice.description) }
    var referenceLabel by remember(invoice.id) { mutableStateOf(invoice.referenceLabel) }
    var baseAmountInput by remember(invoice.id) {
        mutableStateOf(String.format(Locale.US, "%.2f", initialBaseAmount))
    }
    var dueDate by remember(invoice.id) { mutableLongStateOf(invoice.dueDate) }
    var selectedBranch by remember(invoice.id) { mutableStateOf(invoice.clientBranch) }
    var isPaid by remember(invoice.id) { mutableStateOf(invoice.isPaid) }
    var paidAtMillis by remember(invoice.id) { mutableLongStateOf(invoice.paidAt ?: System.currentTimeMillis()) }
    var localAttachments by remember(invoice.id, invoice.fiscalNoteAttachments) {
        mutableStateOf(invoice.fiscalNoteAttachments)
    }

    val invoiceEmails = remember(invoice.id) {
        mutableStateListOf<String>().apply {
            addAll(ContractBillingHelper.parseEmailList(invoice.clientEmail))
        }
    }
    var newEmailInput by remember(invoice.id) { mutableStateOf("") }

    val existingInclusionsBySaleId = remember(invoice.id, invoice.includedSales) {
        invoice.includedSales.groupBy { it.saleId }
    }
    val candidateSales = remember(invoice.contractId, invoice.clientId, invoice.clientName, sales) {
        ContractBillingHelper.resolveCandidateSalesForClient(
            clientId = invoice.clientId,
            clientName = invoice.clientName,
            sales = sales,
            contractId = invoice.contractId
        )
    }
    val orphanedIncludedSales = remember(invoice.includedSales, candidateSales) {
        val candidateIds = candidateSales.map { it.id }.toSet()
        invoice.includedSales.filter { it.saleId !in candidateIds }
    }
    var selectedSaleIds by remember(invoice.id) {
        mutableStateOf(invoice.includedSales.map { it.saleId }.toSet())
    }

    val parsedBaseAmount = baseAmountInput.replace(",", ".").toDoubleOrNull()
    val chosenIncludedSales = remember(candidateSales, orphanedIncludedSales, selectedSaleIds, existingInclusionsBySaleId, dueDate, invoice) {
        val fromCandidates = candidateSales
            .filter { it.id in selectedSaleIds }
            .flatMap { sale ->
                existingInclusionsBySaleId[sale.id]
                    ?: ContractBillingHelper.toManualIncludedSalesForInvoice(
                        sale = sale,
                        periodStartAt = invoice.periodStartAt,
                        periodEndAt = invoice.periodEndAt,
                        invoiceDueDate = dueDate
                    )
            }
        val fromOrphaned = orphanedIncludedSales.filter { it.saleId in selectedSaleIds }
        fromCandidates + fromOrphaned
    }
    val includedSalesTotal = remember(chosenIncludedSales) {
        chosenIncludedSales.sumOf { it.amount.coerceAtLeast(0.0) }
    }
    val combinedTotal = ((parsedBaseAmount ?: 0.0).coerceAtLeast(0.0) + includedSalesTotal).coerceAtLeast(0.0)
    val canSave = title.isNotBlank() &&
        referenceLabel.isNotBlank() &&
        parsedBaseAmount != null &&
        parsedBaseAmount >= 0.0

    val availableBranches = remember(matchedClient, invoice.clientBranch) {
        val clientBranches = matchedClient?.branches.orEmpty()
        if (invoice.clientBranch.isNotBlank() && clientBranches.none { it.equals(invoice.clientBranch, ignoreCase = true) }) {
            clientBranches + invoice.clientBranch
        } else {
            clientBranches
        }
    }

    AlertDialog(
        onDismissRequest = {
            focusManager.clearFocus()
            onDismiss()
        },
        title = {
            Column(modifier = Modifier.testTag("dialog_edit_contract_invoice_title")) {
                Text(
                    text = "Editar Fatura ${invoice.invoiceNumber}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Text(
                    text = "${invoice.clientName} • Contrato ${invoice.contractNumber}",
                    fontSize = 12.sp,
                    color = BelottoBluePrimary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título / Plano *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_edit_contract_invoice_title")
                )

                OutlinedTextField(
                    value = referenceLabel,
                    onValueChange = { referenceLabel = it },
                    label = { Text("Referência da Cobrança *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_edit_contract_invoice_reference")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Descrição dos Serviços") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_edit_contract_invoice_description")
                )

                OutlinedTextField(
                    value = baseAmountInput,
                    onValueChange = { baseAmountInput = it },
                    label = { Text("Valor Base do Contrato (R$) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_edit_contract_invoice_base_amount")
                )

                // Due date picker
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFF0F9FF),
                    border = BorderStroke(1.dp, Color(0xFFBAE6FD)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("button_edit_contract_invoice_due_date")
                        .clickable {
                            val cal = Calendar.getInstance().apply { timeInMillis = dueDate }
                            DatePickerDialog(
                                context,
                                { _, year, month, dayOfMonth ->
                                    val picked = Calendar.getInstance().apply {
                                        set(year, month, dayOfMonth, 9, 0, 0)
                                        set(Calendar.MILLISECOND, 0)
                                    }
                                    dueDate = picked.timeInMillis
                                },
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH),
                                cal.get(Calendar.DAY_OF_MONTH)
                            ).show()
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Vencimento da Fatura", fontSize = 11.sp, color = Color(0xFF475569))
                            Text(
                                text = dateFormat.format(Date(dueDate)),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = BelottoBluePrimary
                            )
                        }
                        Icon(
                            Icons.Default.DateRange,
                            contentDescription = "Alterar data de vencimento",
                            tint = BelottoBluePrimary
                        )
                    }
                }

                // Branch selector if available
                if (availableBranches.isNotEmpty()) {
                    Text(
                        text = "Loja / Filial (opcional)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BelottoBluePrimary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = selectedBranch.isBlank(),
                                onClick = { selectedBranch = "" },
                                label = { Text("Todas / Geral", fontSize = 11.sp) }
                            )
                        }
                        items(availableBranches) { branch ->
                            FilterChip(
                                selected = selectedBranch.equals(branch, ignoreCase = true),
                                onClick = { selectedBranch = branch },
                                label = { Text(branch, fontSize = 11.sp) }
                            )
                        }
                    }
                }

                // Multi-email editor
                Text(
                    text = "E-mail(s) para envio da fatura",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BelottoBluePrimary
                )
                invoiceEmails.forEachIndexed { index, emailValue ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = emailValue,
                            onValueChange = { updated -> invoiceEmails[index] = updated },
                            label = { Text("E-mail ${index + 1}") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("input_edit_invoice_email_$index")
                        )
                        IconButton(
                            onClick = { invoiceEmails.removeAt(index) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("button_remove_edit_invoice_email_$index")
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Remover e-mail ${index + 1}",
                                tint = Color(0xFFEF4444)
                            )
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
                        label = { Text(if (invoiceEmails.isEmpty()) "E-mail para cobrança" else "Adicionar outro e-mail") },
                        placeholder = { Text("financeiro@cliente.com.br") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_edit_invoice_email_new")
                    )
                    FilledTonalIconButton(
                        onClick = {
                            val parsed = ContractBillingHelper.parseEmailList(newEmailInput)
                            if (parsed.isNotEmpty()) {
                                parsed.forEach { candidate ->
                                    if (invoiceEmails.none { it.equals(candidate, ignoreCase = true) }) {
                                        invoiceEmails.add(candidate)
                                    }
                                }
                                newEmailInput = ""
                            }
                        },
                        enabled = newEmailInput.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("button_add_edit_invoice_email")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Adicionar e-mail na fatura")
                    }
                }

                // Registered Client Sales Picker
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFF8FAFC),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("card_edit_invoice_sales_picker")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Vendas Incluídas (${chosenIncludedSales.size}/${candidateSales.size + orphanedIncludedSales.size})",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0F172A)
                            )
                            if (includedSalesTotal > 0.009) {
                                Text(
                                    text = "+ ${currencyFormat.format(includedSalesTotal)}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BelottoBluePrimary
                                )
                            }
                        }

                        if (candidateSales.isEmpty() && orphanedIncludedSales.isEmpty()) {
                            Text(
                                text = "Nenhuma venda registrada encontrada para ${invoice.clientName}.",
                                fontSize = 11.5.sp,
                                color = Color(0xFF64748B)
                            )
                        } else {
                            candidateSales.forEach { sale ->
                                val isSelected = sale.id in selectedSaleIds
                                val previewInclusions = existingInclusionsBySaleId[sale.id]
                                    ?: ContractBillingHelper.toManualIncludedSalesForInvoice(
                                        sale = sale,
                                        periodStartAt = invoice.periodStartAt,
                                        periodEndAt = invoice.periodEndAt,
                                        invoiceDueDate = dueDate
                                    )
                                val includedAmt = previewInclusions.sumOf { it.amount }
                                val installmentBadge = previewInclusions.firstOrNull()
                                    ?.takeIf { it.installmentId != null }
                                    ?.summary
                                val statusText = if (sale.isFullyPaid) "Quitada" else "Em aberto"
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isSelected) BelottoCyanLight else Color.White,
                                    border = BorderStroke(1.dp, if (isSelected) BelottoBluePrimary else Color(0xFFE2E8F0)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("checkbox_edit_invoice_sale_${sale.id}")
                                        .clickable {
                                            selectedSaleIds = if (isSelected) {
                                                selectedSaleIds - sale.id
                                            } else {
                                                selectedSaleIds + sale.id
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 6.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = isSelected,
                                            onCheckedChange = { checked ->
                                                selectedSaleIds = if (checked) {
                                                    selectedSaleIds + sale.id
                                                } else {
                                                    selectedSaleIds - sale.id
                                                }
                                            }
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${sale.saleNumber} • ${sale.title.ifBlank { "Venda" }}",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF0F172A),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (!installmentBadge.isNullOrBlank()) {
                                                    "$installmentBadge • ${dateFormat.format(Date(sale.saleDate))}"
                                                } else {
                                                    "${dateFormat.format(Date(sale.saleDate))} • ${sale.paymentSummaryLabel} ($statusText)"
                                                },
                                                fontSize = 10.5.sp,
                                                color = if (sale.isFullyPaid) Color(0xFF64748B) else Color(0xFFB45309)
                                            )
                                            if (sale.linkedContractId == invoice.contractId) {
                                                Text(
                                                    text = "Vinculada a este contrato",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = BelottoBluePrimary
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = currencyFormat.format(includedAmt),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) BelottoBluePrimary else Color(0xFF334155)
                                        )
                                    }
                                }
                            }

                            orphanedIncludedSales.forEach { orphan ->
                                val isSelected = orphan.saleId in selectedSaleIds
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isSelected) BelottoCyanLight else Color.White,
                                    border = BorderStroke(1.dp, if (isSelected) BelottoBluePrimary else Color(0xFFE2E8F0)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedSaleIds = if (isSelected) {
                                                selectedSaleIds - orphan.saleId
                                            } else {
                                                selectedSaleIds + orphan.saleId
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 6.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = isSelected,
                                            onCheckedChange = { checked ->
                                                selectedSaleIds = if (checked) {
                                                    selectedSaleIds + orphan.saleId
                                                } else {
                                                    selectedSaleIds - orphan.saleId
                                                }
                                            }
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${orphan.saleNumber} • ${orphan.title}",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF0F172A),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (orphan.summary.isNotBlank()) {
                                                Text(
                                                    text = orphan.summary,
                                                    fontSize = 10.5.sp,
                                                    color = Color(0xFF64748B)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = currencyFormat.format(orphan.amount),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) BelottoBluePrimary else Color(0xFF334155)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Live Total Preview Card
                if (parsedBaseAmount != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFECFDF5),
                        border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Contrato Fixo:", fontSize = 11.5.sp, color = Color(0xFF065F46))
                                Text(currencyFormat.format(parsedBaseAmount.coerceAtLeast(0.0)), fontSize = 11.5.sp, color = Color(0xFF065F46))
                            }
                            if (chosenIncludedSales.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Vendas Incluídas (${chosenIncludedSales.size}):", fontSize = 11.5.sp, color = Color(0xFF065F46))
                                    Text(currencyFormat.format(includedSalesTotal), fontSize = 11.5.sp, color = Color(0xFF065F46))
                                }
                            }
                            HorizontalDivider(color = Color(0xFFA7F3D0), modifier = Modifier.padding(vertical = 2.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Total da Fatura:", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF047857))
                                Text(currencyFormat.format(combinedTotal), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF047857))
                            }
                        }
                    }
                }

                // Payment status switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Fatura Paga",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF1E293B)
                        )
                        Text(
                            text = if (isPaid) "Marcada como quitada no financeiro." else "Pendente de recebimento.",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                    Switch(
                        checked = isPaid,
                        onCheckedChange = { checked ->
                            isPaid = checked
                            if (checked && paidAtMillis <= 0L) {
                                paidAtMillis = System.currentTimeMillis()
                            }
                        },
                        modifier = Modifier.testTag("switch_edit_contract_invoice_paid")
                    )
                }

                if (isPaid) {
                    PaymentDateEditCard(
                        paidAtMillis = paidAtMillis,
                        onClick = {
                            openPaymentDatePicker(context, paidAtMillis) { picked ->
                                paidAtMillis = picked
                            }
                        },
                        testTag = "button_edit_contract_invoice_paid_date"
                    )
                }

                FiscalNoteAttachmentsCard(
                    attachments = localAttachments,
                    storageSubFolder = "contract_${invoice.id}",
                    onAttachmentsChanged = { updatedList ->
                        localAttachments = updatedList
                    },
                    testTagPrefix = "edit_contract_invoice_nf"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (canSave && parsedBaseAmount != null) {
                        focusManager.clearFocus()
                        val safeBase = parsedBaseAmount.coerceAtLeast(0.0)
                        val combinedEmails = ContractBillingHelper.joinEmailList(
                            invoiceEmails.toList() + ContractBillingHelper.parseEmailList(newEmailInput)
                        )
                        val updatedPeriod = if (dueDate != invoice.dueDate) {
                            ContractBillingHelper.calculateBillingPeriod(
                                billingDate = dueDate,
                                recurrence = linkedContract?.recurrence ?: ContractRecurrence.MENSAL,
                                customIntervalValue = linkedContract?.customIntervalValue ?: 1,
                                customIntervalUnit = linkedContract?.customIntervalUnit ?: ContractIntervalUnit.MESES
                            )
                        } else {
                            null
                        }
                        val updatedInvoice = invoice.copy(
                            clientBranch = selectedBranch.trim(),
                            clientEmail = combinedEmails,
                            title = title.trim(),
                            description = description.trim(),
                            referenceLabel = referenceLabel.trim(),
                            periodStartAt = updatedPeriod?.startAt ?: invoice.periodStartAt,
                            periodEndAt = updatedPeriod?.endAt ?: invoice.periodEndAt,
                            dueDate = dueDate,
                            contractBaseAmount = safeBase,
                            includedSales = chosenIncludedSales,
                            amount = (safeBase + includedSalesTotal).coerceAtLeast(0.0),
                            isPaid = isPaid,
                            paidAt = if (isPaid) paidAtMillis else null,
                            fiscalNoteAttachments = localAttachments
                        )
                        onSave(updatedInvoice)
                    }
                },
                enabled = canSave,
                modifier = Modifier.testTag("button_save_contract_invoice")
            ) {
                Text("Salvar Alterações")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    focusManager.clearFocus()
                    onDismiss()
                },
                modifier = Modifier.testTag("button_cancel_edit_contract_invoice")
            ) {
                Text("Cancelar")
            }
        }
    )
}
