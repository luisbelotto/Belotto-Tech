package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.*
import com.example.ui.theme.BelottoBlueDark
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import com.example.util.ExportHelper
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class EditableSaleItemRow(
    val id: Long,
    val description: String,
    val quantityText: String,
    val unitPriceText: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaleEditDialog(
    sale: Sale?,
    clients: List<Client>,
    nextSaleNumber: String,
    onDismiss: () -> Unit,
    onSave: (Sale) -> Unit
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }

    val initialClient = remember(sale, clients) {
        if (sale != null && sale.clientId > 0L) {
            clients.firstOrNull { it.id == sale.clientId }
        } else null
    }

    var selectedClientId by remember { mutableLongStateOf(sale?.clientId ?: (initialClient?.id ?: 0L)) }
    var clientName by remember { mutableStateOf(sale?.clientName ?: "") }
    var clientBranch by remember { mutableStateOf(sale?.clientBranch ?: "") }
    var clientPhone by remember { mutableStateOf(sale?.clientPhone ?: "") }
    var clientEmail by remember { mutableStateOf(sale?.clientEmail ?: "") }
    var title by remember { mutableStateOf(sale?.title ?: "") }
    var notes by remember { mutableStateOf(sale?.notes ?: "") }
    var saleDate by remember { mutableLongStateOf(sale?.saleDate ?: System.currentTimeMillis()) }

    var itemRows by remember {
        mutableStateOf(
            if (sale != null && sale.items.isNotEmpty()) {
                sale.items.map {
                    EditableSaleItemRow(
                        id = it.id,
                        description = it.description,
                        quantityText = if (it.quantity % 1.0 == 0.0) it.quantity.toInt().toString() else it.quantity.toString(),
                        unitPriceText = String.format(Locale.US, "%.2f", it.unitPrice)
                    )
                }
            } else {
                listOf(EditableSaleItemRow(id = System.currentTimeMillis(), description = "", quantityText = "1", unitPriceText = ""))
            }
        )
    }

    var discountText by remember {
        mutableStateOf(if ((sale?.discount ?: 0.0) > 0.0) String.format(Locale.US, "%.2f", sale!!.discount) else "")
    }
    var paymentType by remember { mutableStateOf(sale?.paymentType ?: SalePaymentType.A_VISTA) }
    var paymentMethod by remember { mutableStateOf(sale?.paymentMethod ?: SalePaymentMethod.PIX) }
    var isCashPaid by remember { mutableStateOf(sale?.isCashPaid ?: true) }
    var downPaymentText by remember {
        mutableStateOf(if ((sale?.downPayment ?: 0.0) > 0.0) String.format(Locale.US, "%.2f", sale!!.downPayment) else "")
    }
    var downPaymentPaid by remember { mutableStateOf(sale?.downPaymentPaid ?: true) }
    var installmentCount by remember { mutableIntStateOf((sale?.installmentCount ?: 2).coerceIn(2, 36)) }
    var firstDueDate by remember {
        mutableLongStateOf(
            sale?.firstDueDate ?: Calendar.getInstance().apply {
                add(Calendar.DAY_OF_MONTH, 30)
                set(Calendar.HOUR_OF_DAY, 9)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        )
    }
    var remindersEnabled by remember { mutableStateOf(sale?.remindersEnabled ?: true) }
    var reminderLeadDays by remember { mutableIntStateOf(sale?.reminderLeadDays ?: SaleBillingHelper.DEFAULT_REMINDER_LEAD_DAYS) }

    var showClientDropdown by remember { mutableStateOf(false) }
    var showSaleDatePicker by remember { mutableStateOf(false) }
    var showFirstDuePicker by remember { mutableStateOf(false) }

    val parsedItems = remember(itemRows) {
        itemRows.mapNotNull { row ->
            val desc = row.description.trim()
            val qty = row.quantityText.replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.01) ?: 1.0
            val price = row.unitPriceText.replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
            if (desc.isBlank() && price <= 0.0) null
            else SaleItem(id = row.id, description = desc.ifBlank { "Produto / Equipamento" }, quantity = qty, unitPrice = price)
        }
    }
    val subtotal = parsedItems.sumOf { it.subtotal }
    val discount = discountText.replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val totalAmount = (subtotal - discount).coerceAtLeast(0.0)
    val downPayment = (downPaymentText.replace(',', '.').toDoubleOrNull() ?: 0.0).coerceIn(0.0, totalAmount)

    val previewInstallments = remember(paymentType, totalAmount, downPayment, installmentCount, firstDueDate, sale) {
        if (paymentType != SalePaymentType.PARCELADO) {
            emptyList()
        } else {
            val sameStructure = sale != null &&
                sale.paymentType == SalePaymentType.PARCELADO &&
                sale.installments.size == installmentCount &&
                kotlin.math.abs(sale.totalAmount - totalAmount) < 0.02 &&
                kotlin.math.abs(sale.downPayment - downPayment) < 0.02 &&
                SaleBillingHelper.startOfDay(sale.firstDueDate) == SaleBillingHelper.startOfDay(firstDueDate)
            if (sameStructure) {
                sale!!.installments
            } else {
                SaleBillingHelper.generateInstallments(
                    totalAmount = totalAmount,
                    downPayment = downPayment,
                    installmentCount = installmentCount,
                    firstDueDate = firstDueDate
                )
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.92f)
                .widthIn(max = 620.dp),
            shape = RoundedCornerShape(20.dp),
            color = Color.White
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BelottoBluePrimary)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = if (sale == null) "Nova Venda ($nextSaleNumber)" else "Editar ${sale.saleNumber}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                        Text(
                            text = "Total: ${currencyFormat.format(totalAmount)}",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = Color.White)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Client Selector
                    Text("Cliente", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BelottoBlueDark)

                    if (clients.isNotEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { showClientDropdown = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("button_select_sale_client"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (selectedClientId > 0L) "Cliente: $clientName" else "Selecionar Cliente Cadastrado (Opcional)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }
                            DropdownMenu(
                                expanded = showClientDropdown,
                                onDismissRequest = { showClientDropdown = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Cliente Avulso (Digitar manualmente)") },
                                    onClick = {
                                        selectedClientId = 0L
                                        showClientDropdown = false
                                    }
                                )
                                clients.sortedAlphabetically().forEach { cl ->
                                    DropdownMenuItem(
                                        text = { Text(cl.name) },
                                        onClick = {
                                            selectedClientId = cl.id
                                            clientName = cl.name
                                            clientPhone = cl.phone
                                            clientEmail = cl.email
                                            if (cl.branches.size == 1) {
                                                clientBranch = cl.branches.first()
                                            }
                                            showClientDropdown = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    val selectedClient = clients.firstOrNull { it.id == selectedClientId }
                    if (selectedClient != null && selectedClient.branches.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            selectedClient.branches.forEach { branch ->
                                FilterChip(
                                    selected = clientBranch == branch,
                                    onClick = { clientBranch = if (clientBranch == branch) "" else branch },
                                    label = { Text(branch, fontSize = 11.sp) }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = clientName,
                        onValueChange = { clientName = it },
                        label = { Text("Nome do Cliente *") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_sale_client_name")
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = clientPhone,
                            onValueChange = { clientPhone = it },
                            label = { Text("WhatsApp / Tel") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = clientEmail,
                            onValueChange = { clientEmail = it },
                            label = { Text("E-mail") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Título / Resumo da Venda") },
                            placeholder = { Text("Ex: Notebook Dell, Roteador, SSD...") },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f)
                        )
                        OutlinedButton(
                            onClick = { showSaleDatePicker = true },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Data", fontSize = 10.sp, color = Color(0xFF64748B))
                                Text(dateFmt.format(Date(saleDate)), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    HorizontalDivider(color = Color(0xFFE2E8F0))

                    // Items
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Produtos / Itens da Venda", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BelottoBlueDark)
                        TextButton(
                            onClick = {
                                itemRows = itemRows + EditableSaleItemRow(
                                    id = System.currentTimeMillis() + itemRows.size + 1L,
                                    description = "",
                                    quantityText = "1",
                                    unitPriceText = ""
                                )
                            },
                            modifier = Modifier.testTag("button_add_sale_item")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Adicionar Item", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    itemRows.forEachIndexed { idx, row ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = row.description,
                                        onValueChange = { v ->
                                            itemRows = itemRows.mapIndexed { i, r -> if (i == idx) r.copy(description = v) else r }
                                        },
                                        label = { Text("Produto / Item ${idx + 1}") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("input_sale_item_desc_$idx")
                                    )
                                    if (itemRows.size > 1) {
                                        IconButton(onClick = {
                                            itemRows = itemRows.filterIndexed { i, _ -> i != idx }
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Remover Item", tint = Color(0xFFEF4444))
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = row.quantityText,
                                        onValueChange = { v ->
                                            itemRows = itemRows.mapIndexed { i, r -> if (i == idx) r.copy(quantityText = v) else r }
                                        },
                                        label = { Text("Qtd") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(0.7f)
                                    )
                                    OutlinedTextField(
                                        value = row.unitPriceText,
                                        onValueChange = { v ->
                                            itemRows = itemRows.mapIndexed { i, r -> if (i == idx) r.copy(unitPriceText = v) else r }
                                        },
                                        label = { Text("Valor Unit. (R$)") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1.3f)
                                            .testTag("input_sale_item_price_$idx")
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = discountText,
                            onValueChange = { discountText = it },
                            label = { Text("Desconto (R$)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Card(
                            modifier = Modifier.weight(1f),
                            colors = CardDefaults.cardColors(containerColor = BelottoCyanLight),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text("Total Líquido", fontSize = 11.sp, color = BelottoBlueDark)
                                Text(
                                    text = currencyFormat.format(totalAmount),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BelottoBluePrimary
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = Color(0xFFE2E8F0))

                    // Payment Conditions
                    Text("Condição de Pagamento", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BelottoBlueDark)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SalePaymentType.values().forEach { type ->
                            val selected = paymentType == type
                            FilterChip(
                                selected = selected,
                                onClick = { paymentType = type },
                                label = { Text(type.label, fontWeight = FontWeight.SemiBold) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("chip_sale_type_${type.name}")
                            )
                        }
                    }

                    // Payment method chips
                    Text("Forma de Pagamento", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF475569))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SalePaymentMethod.values().forEach { method ->
                            FilterChip(
                                selected = paymentMethod == method,
                                onClick = { paymentMethod = method },
                                label = { Text(method.label, fontSize = 12.sp) }
                            )
                        }
                    }

                    if (paymentType == SalePaymentType.A_VISTA) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF0FDF4)),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFBBF7D0))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Pagamento à vista recebido?", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(
                                        text = if (isCashPaid) "Entrará imediatamente no relatório financeiro" else "Ficará como venda pendente a receber",
                                        fontSize = 11.sp,
                                        color = Color(0xFF475569)
                                    )
                                }
                                Switch(
                                    checked = isCashPaid,
                                    onCheckedChange = { isCashPaid = it },
                                    modifier = Modifier.testTag("switch_sale_cash_paid")
                                )
                            }
                        }
                    } else {
                        // PARCELADO configuration
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = downPaymentText,
                                onValueChange = { downPaymentText = it },
                                label = { Text("Entrada (Opcional R$)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { showFirstDuePicker = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 56.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("1º Vencimento", fontSize = 10.sp, color = Color(0xFF64748B))
                                    Text(dateFmt.format(Date(firstDueDate)), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        if (downPayment > 0.009) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Entrada já foi paga?", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Switch(checked = downPaymentPaid, onCheckedChange = { downPaymentPaid = it })
                            }
                        }

                        Text("Quantidade de Parcelas: ${installmentCount}x", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E293B))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(2, 3, 4, 6, 10, 12).forEach { count ->
                                FilterChip(
                                    selected = installmentCount == count,
                                    onClick = { installmentCount = count },
                                    label = { Text("${count}x") },
                                    modifier = Modifier.testTag("chip_installments_$count")
                                )
                            }
                            OutlinedIconButton(
                                onClick = { if (installmentCount > 2) installmentCount-- },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Text("-", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            }
                            OutlinedIconButton(
                                onClick = { if (installmentCount < 36) installmentCount++ },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Mais parcelas", modifier = Modifier.size(16.dp))
                            }
                        }

                        // Billing Reminder Card
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFFDE68A))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Lembretes de Cobrança Automáticos",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = Color(0xFF92400E)
                                        )
                                        Text(
                                            text = "Notifica antes do vencimento e em caso de atraso para você cobrar.",
                                            fontSize = 11.sp,
                                            color = Color(0xFFB45309)
                                        )
                                    }
                                    Switch(
                                        checked = remindersEnabled,
                                        onCheckedChange = { remindersEnabled = it },
                                        modifier = Modifier.testTag("switch_sale_reminders")
                                    )
                                }

                                if (remindersEnabled) {
                                    Text("Avisar com antecedência de:", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF78350F))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf(0 to "No dia", 3 to "3 dias antes", 5 to "5 dias antes").forEach { (days, lbl) ->
                                            FilterChip(
                                                selected = reminderLeadDays == days,
                                                onClick = { reminderLeadDays = days },
                                                label = { Text(lbl, fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Installments Preview
                        if (previewInstallments.isNotEmpty()) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Prévia das Parcelas (${previewInstallments.size}x)",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = BelottoBlueDark
                                    )
                                    previewInstallments.forEach { inst ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Parcela ${inst.number}/${inst.totalInstallments} • ${dateFmt.format(Date(inst.dueDate))}",
                                                fontSize = 12.sp,
                                                color = Color(0xFF334155)
                                            )
                                            Text(
                                                text = currencyFormat.format(inst.amount) + if (inst.isPaid) " (Paga)" else "",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (inst.isPaid) Color(0xFF059669) else Color(0xFF0F172A)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Observações / Garantia") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalDivider(color = Color(0xFFE2E8F0))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Cancelar")
                    }
                    Button(
                        onClick = {
                            if (clientName.trim().isEmpty()) {
                                Toast.makeText(context, "Informe o nome do cliente.", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            if (parsedItems.isEmpty() || totalAmount <= 0.0) {
                                Toast.makeText(context, "Adicione ao menos 1 item com valor maior que zero.", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            val resolvedTitle = title.trim().ifBlank {
                                parsedItems.firstOrNull()?.description ?: "Venda de Produtos"
                            }
                            val finalSale = Sale(
                                id = sale?.id ?: 0L,
                                saleNumber = sale?.saleNumber ?: "",
                                clientId = selectedClientId,
                                clientName = clientName.trim(),
                                clientBranch = clientBranch.trim(),
                                clientPhone = clientPhone.trim(),
                                clientEmail = clientEmail.trim(),
                                title = resolvedTitle,
                                items = parsedItems,
                                discount = discount,
                                paymentType = paymentType,
                                paymentMethod = paymentMethod,
                                downPayment = if (paymentType == SalePaymentType.PARCELADO) downPayment else 0.0,
                                downPaymentPaid = if (paymentType == SalePaymentType.PARCELADO && downPayment > 0.009) downPaymentPaid else false,
                                downPaymentPaidAt = if (paymentType == SalePaymentType.PARCELADO && downPayment > 0.009 && downPaymentPaid) {
                                    sale?.downPaymentPaidAt ?: saleDate
                                } else null,
                                installmentCount = if (paymentType == SalePaymentType.PARCELADO) installmentCount else 1,
                                firstDueDate = firstDueDate,
                                remindersEnabled = paymentType == SalePaymentType.PARCELADO && remindersEnabled,
                                reminderLeadDays = reminderLeadDays,
                                installments = if (paymentType == SalePaymentType.PARCELADO) previewInstallments else emptyList(),
                                notes = notes.trim(),
                                saleDate = saleDate,
                                isCashPaid = if (paymentType == SalePaymentType.A_VISTA) isCashPaid else false,
                                cashPaidAt = if (paymentType == SalePaymentType.A_VISTA && isCashPaid) {
                                    sale?.cashPaidAt ?: saleDate
                                } else null
                            )
                            onSave(finalSale)
                        },
                        modifier = Modifier
                            .weight(1.4f)
                            .heightIn(min = 48.dp)
                            .testTag("button_save_sale"),
                        colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Salvar Venda", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showSaleDatePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = saleDate)
        DatePickerDialog(
            onDismissRequest = { showSaleDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { saleDate = it + 12 * 3_600_000L }
                    showSaleDatePicker = false
                }) { Text("Confirmar") }
            },
            dismissButton = {
                TextButton(onClick = { showSaleDatePicker = false }) { Text("Cancelar") }
            }
        ) {
            DatePicker(state = state)
        }
    }

    if (showFirstDuePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = firstDueDate)
        DatePickerDialog(
            onDismissRequest = { showFirstDuePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { firstDueDate = it + 12 * 3_600_000L }
                    showFirstDuePicker = false
                }) { Text("Confirmar") }
            },
            dismissButton = {
                TextButton(onClick = { showFirstDuePicker = false }) { Text("Cancelar") }
            }
        ) {
            DatePicker(state = state)
        }
    }
}

@Composable
fun SaleDetailDialog(
    sale: Sale,
    companyProfile: CompanyProfile,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleCashPaid: (Boolean) -> Unit,
    onToggleDownPaymentPaid: (Boolean) -> Unit,
    onToggleInstallmentPaid: (SaleInstallment, Boolean) -> Unit
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f)
                .widthIn(max = 620.dp),
            shape = RoundedCornerShape(20.dp),
            color = Color.White
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BelottoBluePrimary)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${sale.saleNumber} • ${sale.clientName}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${dateFmt.format(Date(sale.saleDate))} • ${sale.paymentSummaryLabel}",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = Color.White)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Financial Summary
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Total", fontSize = 11.sp, color = Color(0xFF64748B))
                                Text(currencyFormat.format(sale.totalAmount), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Recebido", fontSize = 11.sp, color = Color(0xFF64748B))
                                Text(currencyFormat.format(sale.paidAmount), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF059669))
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Em Aberto", fontSize = 11.sp, color = Color(0xFF64748B))
                                Text(
                                    currencyFormat.format(sale.remainingAmount),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sale.remainingAmount > 0.009) Color(0xFFD97706) else Color(0xFF64748B)
                                )
                            }
                        }
                    }

                    // Items
                    Text("Itens da Venda", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BelottoBlueDark)
                    sale.items.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${SaleBillingHelper.formatQuantity(item.quantity)}x ${item.description}",
                                fontSize = 13.sp,
                                color = Color(0xFF334155),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = currencyFormat.format(item.subtotal),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF0F172A)
                            )
                        }
                    }
                    if (sale.discount > 0.009) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Desconto", fontSize = 12.sp, color = Color(0xFF64748B))
                            Text("-${currencyFormat.format(sale.discount)}", fontSize = 12.sp, color = Color(0xFFEF4444))
                        }
                    }

                    HorizontalDivider(color = Color(0xFFE2E8F0))

                    if (sale.paymentType == SalePaymentType.A_VISTA) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (sale.isCashPaid) Color(0xFFF0FDF4) else Color(0xFFFFFBEB)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (sale.isCashPaid) Color(0xFFBBF7D0) else Color(0xFFFDE68A))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (sale.isCashPaid) "Venda Quitada (${sale.paymentMethod.label})" else "Pagamento À Vista Pendente",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    sale.cashPaidAt?.let {
                                        Text("Recebido em ${dateFmt.format(Date(it))}", fontSize = 11.sp, color = Color(0xFF047857))
                                    }
                                }
                                Button(
                                    onClick = { onToggleCashPaid(!sale.isCashPaid) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (sale.isCashPaid) Color(0xFF64748B) else Color(0xFF10B981)
                                    ),
                                    modifier = Modifier.testTag("button_toggle_cash_sale_paid")
                                ) {
                                    Text(if (sale.isCashPaid) "Reabrir" else "Receber", fontSize = 12.sp)
                                }
                            }
                        }
                    } else {
                        if (sale.downPayment > 0.009) {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (sale.downPaymentPaid) Color(0xFFF0FDF4) else Color(0xFFFFFBEB)
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("Entrada", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Text(currencyFormat.format(sale.downPayment), fontSize = 12.sp, color = Color(0xFF334155))
                                    }
                                    OutlinedButton(onClick = { onToggleDownPaymentPaid(!sale.downPaymentPaid) }) {
                                        Text(if (sale.downPaymentPaid) "Paga ✓" else "Marcar Paga", fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Parcelas & Lembretes de Cobrança", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BelottoBlueDark)
                            Surface(
                                color = if (sale.remindersEnabled) Color(0xFFFEF3C7) else Color(0xFFF1F5F9),
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = if (sale.remindersEnabled) "Lembretes ON (${sale.reminderLeadDays}d)" else "Lembretes OFF",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sale.remindersEnabled) Color(0xFFB45309) else Color(0xFF64748B),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        sale.installments.forEach { inst ->
                            val reminderKind = SaleBillingHelper.classifyInstallmentReminder(sale, inst)
                            val cardBg = when {
                                inst.isPaid -> Color(0xFFF0FDF4)
                                reminderKind == InstallmentReminderKind.OVERDUE -> Color(0xFFFEF2F2)
                                reminderKind == InstallmentReminderKind.DUE_TODAY -> Color(0xFFFFFBEB)
                                else -> Color(0xFFF8FAFC)
                            }
                            Card(
                                colors = CardDefaults.cardColors(containerColor = cardBg),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        inst.isPaid -> Color(0xFFBBF7D0)
                                        reminderKind == InstallmentReminderKind.OVERDUE -> Color(0xFFFECACA)
                                        reminderKind == InstallmentReminderKind.DUE_TODAY -> Color(0xFFFDE68A)
                                        else -> Color(0xFFE2E8F0)
                                    }
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Parcela ${inst.number}/${inst.totalInstallments} • ${currencyFormat.format(inst.amount)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = Color(0xFF0F172A)
                                            )
                                            val subtitle = if (inst.isPaid) {
                                                "Paga em ${dateFmt.format(Date(inst.paidAt ?: inst.dueDate))}"
                                            } else {
                                                val delta = SaleBillingHelper.daysUntilDueExact(inst.dueDate)
                                                val tag = when {
                                                    delta < 0 -> " • VENCIDA há ${kotlin.math.abs(delta)}d"
                                                    delta == 0 -> " • VENCE HOJE"
                                                    else -> ""
                                                }
                                                "Venc.: ${dateFmt.format(Date(inst.dueDate))}$tag"
                                            }
                                            Text(
                                                text = subtitle,
                                                fontSize = 11.sp,
                                                color = when {
                                                    inst.isPaid -> Color(0xFF059669)
                                                    reminderKind == InstallmentReminderKind.OVERDUE -> Color(0xFFDC2626)
                                                    reminderKind == InstallmentReminderKind.DUE_TODAY -> Color(0xFFD97706)
                                                    else -> Color(0xFF64748B)
                                                },
                                                fontWeight = FontWeight.Medium
                                            )
                                        }

                                        Button(
                                            onClick = { onToggleInstallmentPaid(inst, !inst.isPaid) },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (inst.isPaid) Color(0xFF64748B) else Color(0xFF10B981)
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .heightIn(min = 40.dp)
                                                .testTag("button_toggle_installment_${inst.number}")
                                        ) {
                                            Text(if (inst.isPaid) "Estornar" else "Dar Baixa", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }

                                    if (!inst.isPaid) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    ExportHelper.shareSaleInstallmentReminderWhatsApp(context, sale, inst, companyProfile)
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 42.dp),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Cobrar WhatsApp", fontSize = 11.sp)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    ExportHelper.shareSaleInstallmentReminderEmail(context, sale, inst, companyProfile)
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 42.dp),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Cobrar E-mail", fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (sale.notes.isNotBlank()) {
                        Text("Observações: ${sale.notes}", fontSize = 12.sp, color = Color(0xFF475569))
                    }
                }

                HorizontalDivider(color = Color(0xFFE2E8F0))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF4444)),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Excluir", modifier = Modifier.size(16.dp))
                    }
                    OutlinedButton(
                        onClick = onEdit,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Editar", fontSize = 12.sp)
                    }
                    Button(
                        onClick = { ExportHelper.shareSaleWhatsAppText(context, sale, companyProfile) },
                        colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                        modifier = Modifier
                            .weight(1.3f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Compartilhar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Excluir Venda ${sale.saleNumber}?") },
            text = { Text("Esta ação removerá permanentemente a venda e suas parcelas do aplicativo.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) { Text("Excluir") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDeleteConfirm = false }) { Text("Cancelar") }
            }
        )
    }
}
