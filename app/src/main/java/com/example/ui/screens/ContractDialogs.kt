package com.example.ui.screens

import android.app.DatePickerDialog
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.*
import com.example.ui.components.AttachSalePdfsCard
import com.example.ui.components.FiscalNoteAttachmentsCard
import com.example.ui.components.MonthYearPickerDialog
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import com.example.ui.theme.StatusCompleted
import com.example.util.ContractAttendanceScope
import com.example.util.ContractPdfMode
import com.example.util.ContractSendChannel
import com.example.util.ExportHelper
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContractEditDialog(
    contract: ClientContract?,
    clients: List<Client>,
    preselectedClient: Client? = null,
    nextContractNumber: String,
    onDismiss: () -> Unit,
    onSave: (ClientContract) -> Unit,
    onDelete: (Long) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }

    val initialClient = remember(contract, preselectedClient, clients) {
        when {
            contract != null -> clients.firstOrNull { it.id == contract.clientId }
                ?: clients.firstOrNull { it.name.equals(contract.clientName, ignoreCase = true) }
            preselectedClient != null -> preselectedClient
            else -> clients.firstOrNull()
        }
    }

    var selectedClient by remember { mutableStateOf(initialClient) }
    var clientExpanded by remember { mutableStateOf(false) }
    var selectedBranch by remember { mutableStateOf(contract?.clientBranch ?: "") }
    val contractEmails = remember(contract, initialClient) {
        val raw = contract?.clientEmail?.takeIf { it.isNotBlank() } ?: initialClient?.email.orEmpty()
        mutableStateListOf<String>().apply {
            addAll(ContractBillingHelper.parseEmailList(raw))
        }
    }
    var newContractEmailInput by remember { mutableStateOf("") }
    var title by remember { mutableStateOf(contract?.title ?: "Contrato de Suporte Mensal de TI") }
    var description by remember { mutableStateOf(contract?.description ?: "") }
    var amountInput by remember {
        mutableStateOf(
            if (contract != null && contract.amount > 0.0) {
                String.format(Locale.US, "%.2f", contract.amount)
            } else {
                ""
            }
        )
    }
    var recurrence by remember { mutableStateOf(contract?.recurrence ?: ContractRecurrence.MENSAL) }
    var dueDayInput by remember { mutableStateOf((contract?.dueDay ?: 10).toString()) }
    var intervalValueInput by remember { mutableStateOf((contract?.customIntervalValue ?: 1).toString()) }
    var intervalUnit by remember { mutableStateOf(contract?.customIntervalUnit ?: ContractIntervalUnit.MESES) }
    var nextBillingDate by remember {
        mutableLongStateOf(
            contract?.nextBillingDate ?: ContractBillingHelper.calculateInitialNextBillingDate(
                recurrence = ContractRecurrence.MENSAL,
                dueDay = 10,
                startDate = System.currentTimeMillis()
            )
        )
    }
    var autoGenerateInvoices by remember { mutableStateOf(contract?.autoGenerateInvoices ?: true) }
    var status by remember { mutableStateOf(contract?.status ?: ContractStatus.ATIVO) }
    var notes by remember { mutableStateOf(contract?.notes ?: "") }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val parsedDueDay = (dueDayInput.toIntOrNull() ?: 10).coerceIn(1, 31)
    val parsedInterval = (intervalValueInput.toIntOrNull() ?: 1).coerceAtLeast(1)
    val parsedAmount = amountInput.replace(",", ".").toDoubleOrNull() ?: -1.0
    val clientDisplayName = selectedClient?.name ?: contract?.clientName.orEmpty()
    val canSave = clientDisplayName.isNotBlank() && title.isNotBlank() && parsedAmount >= 0.0

    AlertDialog(
        onDismissRequest = {
            focusManager.clearFocus()
            onDismiss()
        },
        title = {
            Text(
                text = if (contract == null) "Novo Contrato Fixo ($nextContractNumber)" else "Editar ${contract.contractNumber}",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Client selector
                ExposedDropdownMenuBox(
                    expanded = clientExpanded,
                    onExpandedChange = { clientExpanded = !clientExpanded }
                ) {
                    OutlinedTextField(
                        value = clientDisplayName.ifBlank { "Selecione um cliente *" },
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Cliente *") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = clientExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                            .testTag("dropdown_contract_client")
                    )
                    ExposedDropdownMenu(
                        expanded = clientExpanded,
                        onDismissRequest = { clientExpanded = false }
                    ) {
                        clients.sortedAlphabetically().forEach { client ->
                            DropdownMenuItem(
                                text = { Text(client.name) },
                                onClick = {
                                    val prevEmails = ContractBillingHelper.parseEmailList(selectedClient?.email.orEmpty())
                                    selectedClient = client
                                    if (selectedBranch.isNotBlank() && client.branches.none { it.equals(selectedBranch, ignoreCase = true) }) {
                                        selectedBranch = ""
                                    }
                                    if (contractEmails.isEmpty() || (contract == null && contractEmails.toList() == prevEmails)) {
                                        contractEmails.clear()
                                        contractEmails.addAll(ContractBillingHelper.parseEmailList(client.email))
                                    }
                                    clientExpanded = false
                                }
                            )
                        }
                    }
                }

                // Client branch chips if available
                val availableBranches = selectedClient?.branches.orEmpty()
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

                // Contract e-mail(s) section
                Text(
                    text = "E-mail(s) para envio da fatura",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BelottoBluePrimary
                )
                contractEmails.forEachIndexed { index, emailValue ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = emailValue,
                            onValueChange = { updated -> contractEmails[index] = updated },
                            label = { Text("E-mail ${index + 1}") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("input_contract_email_$index")
                        )
                        IconButton(
                            onClick = { contractEmails.removeAt(index) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("button_remove_contract_email_$index")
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
                        value = newContractEmailInput,
                        onValueChange = { newContractEmailInput = it },
                        label = { Text(if (contractEmails.isEmpty()) "E-mail para cobrança" else "Adicionar outro e-mail") },
                        placeholder = { Text("financeiro@cliente.com.br") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_contract_email")
                    )
                    FilledTonalIconButton(
                        onClick = {
                            val parsed = ContractBillingHelper.parseEmailList(newContractEmailInput)
                            if (parsed.isNotEmpty()) {
                                parsed.forEach { candidate ->
                                    if (contractEmails.none { it.equals(candidate, ignoreCase = true) }) {
                                        contractEmails.add(candidate)
                                    }
                                }
                                newContractEmailInput = ""
                            }
                        },
                        enabled = newContractEmailInput.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("button_add_contract_email")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Adicionar e-mail no contrato")
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título do Contrato / Plano *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_contract_title")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Descrição dos Serviços Inclusos") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_contract_description")
                )

                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it },
                    label = { Text("Valor da Cobrança (R$) *") },
                    placeholder = { Text("Ex: 650.00") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_contract_amount")
                )

                HorizontalDivider(color = Color(0xFFE2E8F0))

                Text(
                    text = "Recorrência da Cobrança",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = BelottoBluePrimary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ContractRecurrence.entries.forEach { rec ->
                        val selected = recurrence == rec
                        FilterChip(
                            selected = selected,
                            onClick = {
                                recurrence = rec
                                if (contract == null) {
                                    nextBillingDate = ContractBillingHelper.calculateInitialNextBillingDate(
                                        recurrence = rec,
                                        dueDay = parsedDueDay,
                                        startDate = System.currentTimeMillis(),
                                        customIntervalValue = parsedInterval,
                                        customIntervalUnit = intervalUnit
                                    )
                                }
                            },
                            label = { Text(rec.label, fontSize = 12.sp) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chip_recurrence_${rec.name.lowercase()}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BelottoCyanLight,
                                selectedLabelColor = BelottoBluePrimary
                            )
                        )
                    }
                }

                if (recurrence == ContractRecurrence.MENSAL) {
                    OutlinedTextField(
                        value = dueDayInput,
                        onValueChange = { dueDayInput = it.filter { ch -> ch.isDigit() }.take(2) },
                        label = { Text("Dia de Vencimento no Mês (1 a 31)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_contract_due_day")
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf(5, 10, 15, 20, 25)) { presetDay ->
                            AssistChip(
                                onClick = {
                                    dueDayInput = presetDay.toString()
                                    if (contract == null) {
                                        nextBillingDate = ContractBillingHelper.calculateInitialNextBillingDate(
                                            recurrence = ContractRecurrence.MENSAL,
                                            dueDay = presetDay,
                                            startDate = System.currentTimeMillis()
                                        )
                                    }
                                },
                                label = { Text("Dia $presetDay", fontSize = 11.sp) }
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Intervalo Personalizado",
                        fontSize = 12.sp,
                        color = Color(0xFF475569)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = intervalValueInput,
                            onValueChange = { intervalValueInput = it.filter { ch -> ch.isDigit() }.take(3) },
                            label = { Text("A cada") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .weight(0.9f)
                                .testTag("input_contract_interval_value")
                        )
                        ContractIntervalUnit.entries.forEach { unit ->
                            FilterChip(
                                selected = intervalUnit == unit,
                                onClick = { intervalUnit = unit },
                                label = { Text(unit.label, fontSize = 11.sp) },
                                modifier = Modifier.testTag("chip_interval_unit_${unit.name.lowercase()}")
                            )
                        }
                    }

                    // Quick custom interval presets
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val presets = listOf(
                            Triple("Quinzenal (15d)", 15, ContractIntervalUnit.DIAS),
                            Triple("Semanal (1 sem)", 1, ContractIntervalUnit.SEMANAS),
                            Triple("Bimestral (2m)", 2, ContractIntervalUnit.MESES),
                            Triple("Trimestral (3m)", 3, ContractIntervalUnit.MESES),
                            Triple("Semestral (6m)", 6, ContractIntervalUnit.MESES)
                        )
                        items(presets) { (label, valNum, unit) ->
                            AssistChip(
                                onClick = {
                                    intervalValueInput = valNum.toString()
                                    intervalUnit = unit
                                    if (contract == null) {
                                        nextBillingDate = ContractBillingHelper.calculateInitialNextBillingDate(
                                            recurrence = ContractRecurrence.PERSONALIZADA,
                                            dueDay = parsedDueDay,
                                            startDate = System.currentTimeMillis(),
                                            customIntervalValue = valNum,
                                            customIntervalUnit = unit
                                        )
                                    }
                                },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }

                    if (intervalUnit == ContractIntervalUnit.MESES) {
                        OutlinedTextField(
                            value = dueDayInput,
                            onValueChange = { dueDayInput = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = { Text("Dia Preferencial de Vencimento (1 a 31)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Next billing date picker row
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFF0F9FF),
                    border = BorderStroke(1.dp, Color(0xFFBAE6FD)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("button_pick_next_billing_date")
                        .clickable {
                            val cal = Calendar.getInstance().apply { timeInMillis = nextBillingDate }
                            DatePickerDialog(
                                context,
                                { _, year, month, dayOfMonth ->
                                    val picked = Calendar.getInstance().apply {
                                        set(year, month, dayOfMonth, 9, 0, 0)
                                        set(Calendar.MILLISECOND, 0)
                                    }
                                    nextBillingDate = picked.timeInMillis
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
                            Text(
                                text = "Próxima Data de Cobrança",
                                fontSize = 11.sp,
                                color = Color(0xFF475569)
                            )
                            Text(
                                text = dateFormat.format(Date(nextBillingDate)),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = BelottoBluePrimary
                            )
                        }
                        Icon(
                            Icons.Default.DateRange,
                            contentDescription = "Alterar próxima data de cobrança",
                            tint = BelottoBluePrimary
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Gerar e enviar automaticamente",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF1E293B)
                        )
                        Text(
                            text = "Cria a fatura 5 dias antes do vencimento e abre o envio para o cliente.",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                    Switch(
                        checked = autoGenerateInvoices,
                        onCheckedChange = { autoGenerateInvoices = it },
                        modifier = Modifier.testTag("switch_auto_generate_contract")
                    )
                }

                Text(
                    text = "Status do Contrato",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BelottoBluePrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ContractStatus.entries.forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = { status = st },
                            label = { Text(st.label, fontSize = 11.5.sp) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chip_contract_status_${st.name.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Observações internas") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (canSave) {
                        focusManager.clearFocus()
                        val targetClient = selectedClient
                        val combinedEmails = ContractBillingHelper.joinEmailList(
                            contractEmails.toList() + ContractBillingHelper.parseEmailList(newContractEmailInput)
                        )
                        val toSave = ClientContract(
                            id = contract?.id ?: 0L,
                            contractNumber = contract?.contractNumber ?: "",
                            clientId = targetClient?.id ?: contract?.clientId ?: 0L,
                            clientName = targetClient?.name ?: clientDisplayName,
                            clientBranch = selectedBranch.trim(),
                            clientPhone = targetClient?.phone ?: contract?.clientPhone.orEmpty(),
                            clientEmail = combinedEmails,
                            title = title.trim(),
                            description = description.trim(),
                            amount = parsedAmount,
                            recurrence = recurrence,
                            customIntervalValue = parsedInterval,
                            customIntervalUnit = intervalUnit,
                            dueDay = parsedDueDay,
                            startDate = contract?.startDate ?: System.currentTimeMillis(),
                            nextBillingDate = nextBillingDate,
                            status = status,
                            autoGenerateInvoices = autoGenerateInvoices,
                            notes = notes.trim(),
                            createdAt = contract?.createdAt ?: System.currentTimeMillis(),
                            lastBilledAt = contract?.lastBilledAt
                        )
                        onSave(toSave)
                    }
                },
                enabled = canSave,
                modifier = Modifier.testTag("button_save_contract")
            ) {
                Text("Salvar Contrato")
            }
        },
        dismissButton = {
            Row {
                if (contract != null) {
                    TextButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("button_delete_contract")
                    ) {
                        Text("Excluir", color = Color(0xFFEF4444))
                    }
                }
                TextButton(
                    onClick = {
                        focusManager.clearFocus()
                        onDismiss()
                    }
                ) {
                    Text("Cancelar")
                }
            }
        }
    )

    if (showDeleteConfirm && contract != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Excluir ${contract.contractNumber}?") },
            text = {
                Text("Deseja excluir o contrato fixo \"${contract.title}\" de ${contract.clientName}?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(contract.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    modifier = Modifier.testTag("button_confirm_delete_contract")
                ) {
                    Text("Excluir")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
fun GenerateContractInvoiceDialog(
    contract: ClientContract,
    sales: List<Sale> = emptyList(),
    contractInvoices: List<ContractInvoice> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (
        advanceCycle: Boolean,
        customAmount: Double?,
        customReferenceLabel: String?,
        customDueDate: Long?,
        includedSales: List<ContractInvoiceIncludedSale>
    ) -> Unit
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }
    val initialPeriod = remember(contract) {
        ContractBillingHelper.calculateBillingPeriod(
            billingDate = contract.nextBillingDate,
            recurrence = contract.recurrence,
            customIntervalValue = contract.customIntervalValue,
            customIntervalUnit = contract.customIntervalUnit
        )
    }

    val candidateSales = remember(contract.id, contract.clientId, contract.clientName, sales) {
        ContractBillingHelper.resolveCandidateSalesForClient(
            clientId = contract.clientId,
            clientName = contract.clientName,
            sales = sales,
            contractId = contract.id
        )
    }
    var referenceLabel by remember { mutableStateOf(initialPeriod.referenceLabel) }
    var amountInput by remember { mutableStateOf(String.format(Locale.US, "%.2f", contract.amount)) }
    var dueDate by remember { mutableLongStateOf(contract.nextBillingDate) }
    var advanceCycle by remember { mutableStateOf(true) }

    val activePeriod = remember(dueDate, contract) {
        ContractBillingHelper.calculateBillingPeriod(
            billingDate = dueDate,
            recurrence = contract.recurrence,
            customIntervalValue = contract.customIntervalValue,
            customIntervalUnit = contract.customIntervalUnit
        )
    }
    val allExistingInclusions = remember(contractInvoices) {
        contractInvoices.flatMap { it.includedSales }
    }
    val alreadyFullInvoicedSaleIds = remember(allExistingInclusions) {
        allExistingInclusions.filter { it.installmentId == null }.map { it.saleId }.toSet()
    }
    val alreadyInvoicedInstallmentIds = remember(allExistingInclusions) {
        allExistingInclusions.mapNotNull { it.installmentId }.toSet()
    }

    val initialSelectedSaleIds = remember(contract.id, candidateSales, alreadyFullInvoicedSaleIds, alreadyInvoicedInstallmentIds, activePeriod) {
        candidateSales
            .filter { sale ->
                sale.linkedContractId == contract.id &&
                    !sale.isFullyPaid &&
                    sale.id !in alreadyFullInvoicedSaleIds &&
                    ContractBillingHelper.toAutoIncludedSalesForPeriod(
                        sale = sale,
                        periodStartAt = activePeriod.startAt,
                        periodEndAt = activePeriod.endAt,
                        invoiceDueDate = dueDate,
                        excludedInstallmentIds = alreadyInvoicedInstallmentIds
                    ).isNotEmpty()
            }
            .map { it.id }
            .toSet()
    }
    var selectedSaleIds by remember(contract.id) { mutableStateOf(initialSelectedSaleIds) }

    val parsedBaseAmount = amountInput.replace(",", ".").toDoubleOrNull()
    val chosenIncludedSales = remember(candidateSales, selectedSaleIds, activePeriod, dueDate, alreadyInvoicedInstallmentIds) {
        candidateSales
            .filter { it.id in selectedSaleIds }
            .flatMap { sale ->
                ContractBillingHelper.toManualIncludedSalesForInvoice(
                    sale = sale,
                    periodStartAt = activePeriod.startAt,
                    periodEndAt = activePeriod.endAt,
                    invoiceDueDate = dueDate,
                    excludedInstallmentIds = alreadyInvoicedInstallmentIds
                )
            }
    }
    val includedSalesTotal = remember(chosenIncludedSales) {
        chosenIncludedSales.sumOf { it.amount }
    }
    val combinedTotal = (parsedBaseAmount ?: 0.0) + includedSalesTotal

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Gerar Fatura • ${contract.contractNumber}",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 490.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${contract.clientName} • ${contract.title}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BelottoBluePrimary
                )

                OutlinedTextField(
                    value = referenceLabel,
                    onValueChange = { referenceLabel = it },
                    label = { Text("Referência da Cobrança *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_invoice_reference")
                )

                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it },
                    label = { Text("Valor do Contrato Fixo (R$) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_invoice_amount")
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFF0F9FF),
                    border = BorderStroke(1.dp, Color(0xFFBAE6FD)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("button_pick_invoice_due_date")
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
                                dateFormat.format(Date(dueDate)),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = BelottoBluePrimary
                            )
                        }
                        Icon(Icons.Default.DateRange, contentDescription = "Escolher vencimento", tint = BelottoBluePrimary)
                    }
                }

                // Registered Client Sales Picker
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFF8FAFC),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("card_generate_invoice_sales_picker")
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
                                text = "Incluir Vendas Registradas (${chosenIncludedSales.size}/${candidateSales.size})",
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

                        if (candidateSales.isEmpty()) {
                            Text(
                                text = "Nenhuma venda registrada encontrada para ${contract.clientName}.",
                                fontSize = 11.5.sp,
                                color = Color(0xFF64748B)
                            )
                        } else {
                            Text(
                                text = "Marque as vendas abaixo para somar ao valor desta fatura recorrente:",
                                fontSize = 11.sp,
                                color = Color(0xFF64748B)
                            )
                            candidateSales.forEach { sale ->
                                val isSelected = sale.id in selectedSaleIds
                                val previewInclusions = ContractBillingHelper.toManualIncludedSalesForInvoice(
                                    sale = sale,
                                    periodStartAt = activePeriod.startAt,
                                    periodEndAt = activePeriod.endAt,
                                    invoiceDueDate = dueDate,
                                    excludedInstallmentIds = alreadyInvoicedInstallmentIds
                                )
                                val includedAmt = previewInclusions.sumOf { it.amount }
                                val installmentBadge = previewInclusions.firstOrNull()?.summary
                                val statusText = if (sale.isFullyPaid) "Quitada" else "Em aberto"
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isSelected) BelottoCyanLight else Color.White,
                                    border = BorderStroke(1.dp, if (isSelected) BelottoBluePrimary else Color(0xFFE2E8F0)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("checkbox_generate_invoice_sale_${sale.id}")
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
                                                text = if (sale.paymentType == SalePaymentType.PARCELADO && !installmentBadge.isNullOrBlank()) {
                                                    "$installmentBadge • ${dateFormat.format(Date(sale.saleDate))}"
                                                } else {
                                                    "${dateFormat.format(Date(sale.saleDate))} • ${sale.paymentSummaryLabel} ($statusText)"
                                                },
                                                fontSize = 10.5.sp,
                                                color = if (sale.isFullyPaid) Color(0xFF64748B) else Color(0xFFB45309)
                                            )
                                            if (sale.linkedContractId == contract.id) {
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
                                Text(currencyFormat.format(parsedBaseAmount), fontSize = 11.5.sp, color = Color(0xFF065F46))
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Avançar para o próximo ciclo",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Atualiza a próxima cobrança do contrato (${contract.recurrenceSummary}).",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                    Switch(
                        checked = advanceCycle,
                        onCheckedChange = { advanceCycle = it },
                        modifier = Modifier.testTag("switch_advance_cycle")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (parsedBaseAmount != null && parsedBaseAmount >= 0.0 && referenceLabel.isNotBlank()) {
                        onConfirm(advanceCycle, parsedBaseAmount, referenceLabel.trim(), dueDate, chosenIncludedSales)
                    }
                },
                enabled = parsedBaseAmount != null && parsedBaseAmount >= 0.0 && referenceLabel.isNotBlank(),
                modifier = Modifier.testTag("button_confirm_generate_invoice")
            ) {
                Text("Gerar & Enviar")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
fun ContractInvoiceSendDialog(
    invoice: ContractInvoice,
    clients: List<Client>,
    tickets: List<Ticket>,
    sales: List<Sale> = emptyList(),
    companyProfile: CompanyProfile,
    onInvoiceSent: (ContractInvoice) -> Unit = {},
    onUpdateInvoiceEmails: (ContractInvoice, List<String>) -> Unit = { _, _ -> },
    onUpdateInvoiceAttachments: (ContractInvoice, List<InvoiceAttachment>) -> Unit = { _, _ -> },
    onUpdateInvoiceIncludedSales: (ContractInvoice, List<ContractInvoiceIncludedSale>) -> Unit = { _, _ -> },
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }

    val matchedClient = remember(invoice, clients) {
        clients.firstOrNull { it.id == invoice.clientId }
            ?: clients.firstOrNull { it.name.equals(invoice.clientName, ignoreCase = true) }
    }

    val candidateSales = remember(invoice.contractId, invoice.clientId, invoice.clientName, sales) {
        ContractBillingHelper.resolveCandidateSalesForClient(
            clientId = invoice.clientId,
            clientName = invoice.clientName,
            sales = sales,
            contractId = invoice.contractId
        )
    }

    var localAttachments by remember(invoice.id, invoice.fiscalNoteAttachments) {
        mutableStateOf(invoice.fiscalNoteAttachments)
    }
    var localIncludedSales by remember(invoice.id, invoice.includedSales) {
        mutableStateOf(invoice.includedSales)
    }
    var selectedPdfSaleIds by remember(invoice.id) {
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
    var showSalesEditor by remember(invoice.id) { mutableStateOf(false) }

    val localTotalAmount = remember(invoice.contractBaseAmount, localIncludedSales) {
        (invoice.contractBaseAmount + localIncludedSales.sumOf { it.amount }).coerceAtLeast(0.0)
    }

    val effectiveInvoice = remember(invoice, localAttachments, localIncludedSales, localTotalAmount) {
        invoice.copy(
            fiscalNoteAttachments = localAttachments,
            includedSales = localIncludedSales,
            amount = localTotalAmount
        )
    }

    var pdfMode by remember { mutableStateOf(ContractPdfMode.INVOICE_AND_ATTENDANCE) }
    var attendanceScope by remember { mutableStateOf(ContractAttendanceScope.INVOICE_PERIOD) }
    val initialCal = remember(invoice.dueDate) {
        Calendar.getInstance().apply { timeInMillis = invoice.dueDate }
    }
    var selectedReportMonth by remember(invoice.id) { mutableIntStateOf(initialCal.get(Calendar.MONTH)) }
    var selectedReportYear by remember(invoice.id) { mutableIntStateOf(initialCal.get(Calendar.YEAR)) }
    var showMonthPickerDialog by remember { mutableStateOf(false) }
    var pendingEmailSendType by remember { mutableStateOf<String?>(null) }
    var hideAttendanceValues by remember { mutableStateOf(false) }

    val selectedMonthLabel = remember(selectedReportMonth, selectedReportYear) {
        ContractBillingHelper.formatMonthYearLabel(selectedReportMonth, selectedReportYear)
    }

    val periodTickets = remember(invoice, tickets) {
        ContractBillingHelper.resolveAttendanceTicketsForInvoice(
            invoice = invoice,
            allTickets = tickets,
            includeAllPeriods = false
        )
    }
    val monthTickets = remember(invoice, tickets, selectedReportMonth, selectedReportYear) {
        ContractBillingHelper.resolveAttendanceTicketsForMonth(
            invoice = invoice,
            allTickets = tickets,
            month = selectedReportMonth,
            year = selectedReportYear
        )
    }
    val allClientTickets = remember(invoice, tickets) {
        ContractBillingHelper.resolveAttendanceTicketsForInvoice(
            invoice = invoice,
            allTickets = tickets,
            includeAllPeriods = true
        )
    }

    val chosenAttendanceTickets = when (attendanceScope) {
        ContractAttendanceScope.INVOICE_PERIOD -> periodTickets
        ContractAttendanceScope.SELECTED_MONTH -> monthTickets
        ContractAttendanceScope.ALL_CLIENT_TICKETS -> allClientTickets
    }
    val branchSuffix = if (invoice.clientBranch.isNotBlank()) " • Filial ${invoice.clientBranch}" else ""
    val attendancePeriodLabel = when (attendanceScope) {
        ContractAttendanceScope.INVOICE_PERIOD -> "${invoice.referenceLabel}$branchSuffix"
        ContractAttendanceScope.SELECTED_MONTH -> "$selectedMonthLabel$branchSuffix"
        ContractAttendanceScope.ALL_CLIENT_TICKETS -> "Todos os atendimentos$branchSuffix"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Enviar Fatura ${invoice.invoiceNumber}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
                Text(
                    text = "${invoice.clientName} • Ref: ${invoice.referenceLabel}",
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
                // Summary Banner
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFF0F9FF),
                    border = BorderStroke(1.dp, Color(0xFFBAE6FD)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val clientLogoFile = matchedClient?.logoFilePath?.let { File(it) }?.takeIf { it.exists() }
                            if (clientLogoFile != null) {
                                Surface(
                                    modifier = Modifier.size(38.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, Color(0xFFE2E8F0))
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
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = invoice.clientName,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = Color(0xFF0F172A)
                                )
                                Text(
                                    text = invoice.title,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.5.sp,
                                    color = Color(0xFF475569)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = currencyFormat.format(effectiveInvoice.amount),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = BelottoBluePrimary
                            )
                        }
                        if (localIncludedSales.isNotEmpty()) {
                            Text(
                                text = "Contrato Fixo: ${currencyFormat.format(invoice.contractBaseAmount)}",
                                fontSize = 11.sp,
                                color = Color(0xFF334155)
                            )
                            localIncludedSales.forEach { s ->
                                Text(
                                    text = "• Venda ${s.saleNumber} (${s.title}): ${currencyFormat.format(s.amount)}",
                                    fontSize = 11.sp,
                                    color = BelottoBluePrimary
                                )
                            }
                        }
                        Text(
                            text = "Vencimento: ${dateFormat.format(Date(invoice.dueDate))} • ${if (invoice.isPaid) "Pago" else "Em Aberto"}",
                            fontSize = 11.5.sp,
                            color = if (invoice.isPaid) StatusCompleted else Color(0xFF475569)
                        )
                    }
                }

                // Inline Included Sales Editor Card
                if (candidateSales.isNotEmpty() || localIncludedSales.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFF8FAFC),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("button_toggle_invoice_sales_editor")
                                    .clickable { showSalesEditor = !showSalesEditor },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Vendas Incluídas na Fatura (${localIncludedSales.size})",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF0F172A)
                                    )
                                    Text(
                                        text = if (localIncludedSales.isEmpty()) {
                                            "Toque para somar vendas registradas de ${invoice.clientName}"
                                        } else {
                                            "Adicionais: ${currencyFormat.format(localIncludedSales.sumOf { it.amount })}"
                                        },
                                        fontSize = 11.sp,
                                        color = Color(0xFF64748B)
                                    )
                                }
                                Icon(
                                    imageVector = if (showSalesEditor) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Expandir vendas",
                                    tint = BelottoBluePrimary
                                )
                            }

                            if (showSalesEditor) {
                                candidateSales.forEach { sale ->
                                    val existingForSale = localIncludedSales.filter { it.saleId == sale.id }
                                    val checked = existingForSale.isNotEmpty()
                                    val previewEntries = existingForSale.ifEmpty {
                                        ContractBillingHelper.toManualIncludedSalesForInvoice(
                                            sale = sale,
                                            periodStartAt = invoice.periodStartAt,
                                            periodEndAt = invoice.periodEndAt,
                                            invoiceDueDate = invoice.dueDate
                                        )
                                    }
                                    val amt = previewEntries.sumOf { it.amount }
                                    val installmentBadge = previewEntries.firstOrNull()
                                        ?.takeIf { it.installmentId != null }
                                        ?.summary
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (checked) BelottoCyanLight else Color.White,
                                        border = BorderStroke(1.dp, if (checked) BelottoBluePrimary else Color(0xFFE2E8F0)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("checkbox_send_dialog_sale_${sale.id}")
                                            .clickable {
                                                val updatedList = if (checked) {
                                                    localIncludedSales.filterNot { it.saleId == sale.id }
                                                } else {
                                                    localIncludedSales + previewEntries
                                                }
                                                localIncludedSales = updatedList
                                                val newTotal = (invoice.contractBaseAmount + updatedList.sumOf { it.amount }).coerceAtLeast(0.0)
                                                onUpdateInvoiceIncludedSales(
                                                    effectiveInvoice.copy(includedSales = updatedList, amount = newTotal),
                                                    updatedList
                                                )
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 6.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = checked,
                                                onCheckedChange = { isChecked ->
                                                    val updatedList = if (!isChecked) {
                                                        localIncludedSales.filterNot { it.saleId == sale.id }
                                                    } else if (localIncludedSales.none { it.saleId == sale.id }) {
                                                        localIncludedSales + previewEntries
                                                    } else {
                                                        localIncludedSales
                                                    }
                                                    localIncludedSales = updatedList
                                                    val newTotal = (invoice.contractBaseAmount + updatedList.sumOf { it.amount }).coerceAtLeast(0.0)
                                                    onUpdateInvoiceIncludedSales(
                                                        effectiveInvoice.copy(includedSales = updatedList, amount = newTotal),
                                                        updatedList
                                                    )
                                                }
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${sale.saleNumber} • ${sale.title.ifBlank { "Venda" }}",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (!installmentBadge.isNullOrBlank()) {
                                                        "$installmentBadge • ${dateFormat.format(Date(sale.saleDate))}"
                                                    } else {
                                                        "${dateFormat.format(Date(sale.saleDate))} • ${sale.paymentSummaryLabel}"
                                                    },
                                                    fontSize = 10.sp,
                                                    color = Color(0xFF64748B)
                                                )
                                            }
                                            Text(
                                                text = currencyFormat.format(amt),
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = BelottoBluePrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (invoice.autoGenerated && invoice.sentToClientAt == null && !invoice.isPaid) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFFEF3C7),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Fatura automática criada 5 dias antes do vencimento — escolha abaixo como enviar ao cliente.",
                            modifier = Modifier.padding(10.dp),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF92400E)
                        )
                    }
                }

                FiscalNoteAttachmentsCard(
                    attachments = localAttachments,
                    storageSubFolder = "contract_${invoice.id}",
                    onAttachmentsChanged = { updatedList ->
                        localAttachments = updatedList
                        onUpdateInvoiceAttachments(invoice.copy(fiscalNoteAttachments = updatedList), updatedList)
                    },
                    testTagPrefix = "contract_invoice_nf"
                )

                AttachSalePdfsCard(
                    clientName = invoice.clientName,
                    candidateSales = candidateSales,
                    selectedSaleIds = selectedPdfSaleIds,
                    onSelectionChanged = { selectedPdfSaleIds = it },
                    includedSaleIdsHint = localIncludedSales.map { it.saleId }.toSet(),
                    testTagPrefix = "contract_invoice_sale_pdf"
                )

                // SECTION 1: Send as Text
                Text(
                    text = "1. Enviar em Texto",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0F172A)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onInvoiceSent(effectiveInvoice)
                            ExportHelper.shareContractInvoiceWhatsAppText(
                                context = context,
                                invoice = effectiveInvoice,
                                company = companyProfile,
                                attachedSales = selectedPdfSales,
                                clients = clients,
                                client = matchedClient
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("button_send_contract_whatsapp_text"),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A))
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "WhatsApp$attachmentBadge",
                            fontSize = 12.sp
                        )
                    }

                    Button(
                        onClick = {
                            pendingEmailSendType = "TEXT"
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("button_send_contract_email_text"),
                        colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "E-mail$attachmentBadge",
                            fontSize = 12.sp
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        ExportHelper.copyContractInvoiceTextToClipboard(context, effectiveInvoice, companyProfile)
                        Toast.makeText(context, "Texto da fatura copiado!", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("button_copy_contract_text")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copiar Texto da Fatura", fontSize = 12.sp)
                }

                HorizontalDivider(color = Color(0xFFE2E8F0))

                // SECTION 2: Send as PDF (+ Attendance Report PDF option)
                Text(
                    text = "2. Enviar em PDF",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0F172A)
                )
                Text(
                    text = "Escolha quais documentos PDF deseja anexar:",
                    fontSize = 11.5.sp,
                    color = Color(0xFF64748B)
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ContractPdfMode.entries.forEach { mode ->
                        val selected = pdfMode == mode
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) BelottoCyanLight else Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, if (selected) BelottoBluePrimary else Color(0xFFE2E8F0)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("option_pdf_mode_${mode.name.lowercase()}")
                                .clickable { pdfMode = mode }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { pdfMode = mode }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.label,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) BelottoBluePrimary else Color(0xFF1E293B)
                                    )
                                    val subtitle = when (mode) {
                                        ContractPdfMode.INVOICE_ONLY -> "Anexa apenas o PDF da fatura recorrente."
                                        ContractPdfMode.INVOICE_AND_ATTENDANCE -> "Anexa a fatura + o Relatório de Atendimentos em PDF do cliente."
                                        ContractPdfMode.ATTENDANCE_ONLY -> "Envia apenas o Relatório de Atendimentos em PDF do cliente."
                                    }
                                    Text(
                                        text = subtitle,
                                        fontSize = 11.sp,
                                        color = Color(0xFF64748B)
                                    )
                                }
                            }
                        }
                    }
                }

                if (pdfMode != ContractPdfMode.INVOICE_ONLY) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFF8FAFC),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Opções do Relatório de Atendimentos",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = BelottoBluePrimary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = attendanceScope == ContractAttendanceScope.INVOICE_PERIOD,
                                    onClick = { attendanceScope = ContractAttendanceScope.INVOICE_PERIOD },
                                    label = { Text("Período (${periodTickets.size})", fontSize = 11.sp) },
                                    modifier = Modifier.testTag("chip_attendance_scope_period")
                                )
                                FilterChip(
                                    selected = attendanceScope == ContractAttendanceScope.SELECTED_MONTH,
                                    onClick = { attendanceScope = ContractAttendanceScope.SELECTED_MONTH },
                                    label = { Text("Mês (${monthTickets.size})", fontSize = 11.sp) },
                                    modifier = Modifier.testTag("chip_attendance_scope_month")
                                )
                                FilterChip(
                                    selected = attendanceScope == ContractAttendanceScope.ALL_CLIENT_TICKETS,
                                    onClick = { attendanceScope = ContractAttendanceScope.ALL_CLIENT_TICKETS },
                                    label = { Text("Todos (${allClientTickets.size})", fontSize = 11.sp) },
                                    modifier = Modifier.testTag("chip_attendance_scope_all")
                                )
                            }

                            if (attendanceScope == ContractAttendanceScope.SELECTED_MONTH) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, Color(0xFFBAE6FD)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        IconButton(
                                            onClick = {
                                                if (selectedReportMonth == Calendar.JANUARY) {
                                                    selectedReportMonth = Calendar.DECEMBER
                                                    selectedReportYear -= 1
                                                } else {
                                                    selectedReportMonth -= 1
                                                }
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("button_contract_report_prev_month")
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                                contentDescription = "Mês anterior",
                                                tint = BelottoBluePrimary
                                            )
                                        }

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("button_contract_report_pick_month")
                                                .clickable { showMonthPickerDialog = true },
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                Icons.Default.DateRange,
                                                contentDescription = null,
                                                tint = BelottoBluePrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = selectedMonthLabel,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF0F172A)
                                            )
                                            Icon(
                                                Icons.Default.ArrowDropDown,
                                                contentDescription = "Escolher mês",
                                                tint = BelottoBluePrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        IconButton(
                                            onClick = {
                                                if (selectedReportMonth == Calendar.DECEMBER) {
                                                    selectedReportMonth = Calendar.JANUARY
                                                    selectedReportYear += 1
                                                } else {
                                                    selectedReportMonth += 1
                                                }
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("button_contract_report_next_month")
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                contentDescription = "Próximo mês",
                                                tint = BelottoBluePrimary
                                            )
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Omitir valores no relatório",
                                    fontSize = 12.sp,
                                    color = Color(0xFF334155),
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = hideAttendanceValues,
                                    onCheckedChange = { hideAttendanceValues = it },
                                    modifier = Modifier.testTag("switch_hide_attendance_values")
                                )
                            }
                            if (chosenAttendanceTickets.isEmpty()) {
                                Text(
                                    text = "Nenhum atendimento registrado neste filtro (o relatório será gerado zerado ou selecione \"Todos\").",
                                    fontSize = 11.sp,
                                    color = Color(0xFFB45309)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val ok = ExportHelper.shareContractInvoicePdf(
                                context = context,
                                invoice = effectiveInvoice,
                                client = matchedClient,
                                company = companyProfile,
                                channel = ContractSendChannel.WHATSAPP,
                                pdfMode = pdfMode,
                                attendanceTickets = chosenAttendanceTickets,
                                attendancePeriodLabel = attendancePeriodLabel,
                                includeAttendanceValues = !hideAttendanceValues,
                                attachedSales = selectedPdfSales,
                                clients = clients
                            )
                            if (ok) {
                                onInvoiceSent(effectiveInvoice)
                            } else {
                                Toast.makeText(context, "Não foi possível gerar o PDF.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("button_send_contract_whatsapp_pdf"),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A))
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "WhatsApp PDF$attachmentBadge",
                            fontSize = 12.sp
                        )
                    }

                    Button(
                        onClick = {
                            pendingEmailSendType = "PDF"
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("button_send_contract_email_pdf"),
                        colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "E-mail PDF$attachmentBadge",
                            fontSize = 12.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar")
            }
        }
    )

    if (pendingEmailSendType != null) {
        val registeredEmails = remember(invoice.clientEmail, matchedClient?.email) {
            val fromInvoice = ContractBillingHelper.parseEmailList(invoice.clientEmail)
            if (fromInvoice.isNotEmpty()) fromInvoice
            else ContractBillingHelper.parseEmailList(matchedClient?.email.orEmpty())
        }
        EmailRecipientsConfirmDialog(
            title = if (pendingEmailSendType == "PDF") "Enviar PDF por E-mail" else "Enviar Fatura por E-mail",
            subtitle = "Fatura ${invoice.invoiceNumber} • ${invoice.clientName}",
            initialEmails = registeredEmails,
            showAttachPdfToggle = false,
            onDismiss = { pendingEmailSendType = null },
            onConfirmSend = { emails, saveToContract, _ ->
                if (saveToContract) {
                    onUpdateInvoiceEmails(effectiveInvoice, emails)
                }
                val updatedInvoice = effectiveInvoice.copy(clientEmail = ContractBillingHelper.joinEmailList(emails))
                if (pendingEmailSendType == "TEXT") {
                    onInvoiceSent(updatedInvoice)
                    ExportHelper.shareContractInvoiceEmailText(
                        context = context,
                        invoice = updatedInvoice,
                        company = companyProfile,
                        recipientEmailsOverride = emails,
                        attachedSales = selectedPdfSales,
                        clients = clients,
                        client = matchedClient
                    )
                } else {
                    val ok = ExportHelper.shareContractInvoicePdf(
                        context = context,
                        invoice = updatedInvoice,
                        client = matchedClient,
                        company = companyProfile,
                        channel = ContractSendChannel.EMAIL,
                        pdfMode = pdfMode,
                        attendanceTickets = chosenAttendanceTickets,
                        attendancePeriodLabel = attendancePeriodLabel,
                        includeAttendanceValues = !hideAttendanceValues,
                        recipientEmailsOverride = emails,
                        attachedSales = selectedPdfSales,
                        clients = clients
                    )
                    if (ok) {
                        onInvoiceSent(updatedInvoice)
                    } else {
                        Toast.makeText(context, "Não foi possível gerar o PDF.", Toast.LENGTH_SHORT).show()
                    }
                }
                pendingEmailSendType = null
            }
        )
    }

    if (showMonthPickerDialog) {
        MonthYearPickerDialog(
            initialMonth = selectedReportMonth,
            initialYear = selectedReportYear,
            onDismiss = { showMonthPickerDialog = false },
            onSelectMonthYear = { month, year ->
                selectedReportMonth = month
                selectedReportYear = year
                showMonthPickerDialog = false
            }
        )
    }
}
