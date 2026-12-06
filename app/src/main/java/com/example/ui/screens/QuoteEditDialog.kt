package com.example.ui.screens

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
import androidx.compose.ui.graphics.Color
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
import com.example.data.model.QuoteItem
import com.example.data.model.QuoteStatus
import com.example.ui.theme.BelottoBlueDark
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import java.text.NumberFormat
import java.util.Locale

private data class EditableQuoteItem(
    val id: Long,
    val description: String,
    val quantityText: String,
    val unitPriceText: String
) {
    val parsedQuantity: Double
        get() = quantityText.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0

    val parsedUnitPrice: Double
        get() = unitPriceText.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0

    val subtotal: Double
        get() = parsedQuantity * parsedUnitPrice
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuoteEditDialog(
    quote: Quote?,
    clients: List<Client>,
    nextQuoteNumber: String,
    defaultNotes: String = "",
    onDismiss: () -> Unit,
    onSave: (Quote) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val isNew = quote == null
    val assignedNumber = quote?.quoteNumber ?: nextQuoteNumber.ifBlank { "#ORC-1001" }

    val initialClient = remember(quote?.id, clients) {
        if (quote != null && quote.clientId > 0L) {
            clients.firstOrNull { it.id == quote.clientId }
        } else if (quote == null) {
            clients.firstOrNull()
        } else {
            null
        }
    }

    var selectedClientId by remember(quote?.id) {
        mutableStateOf(quote?.clientId ?: initialClient?.id ?: 0L)
    }
    var clientName by remember(quote?.id) {
        mutableStateOf(quote?.clientName ?: initialClient?.name ?: "")
    }
    var clientBranch by remember(quote?.id) {
        mutableStateOf(quote?.clientBranch ?: initialClient?.branches?.singleOrNull() ?: "")
    }
    var clientPhone by remember(quote?.id) {
        mutableStateOf(quote?.clientPhone ?: initialClient?.phone ?: "")
    }
    var clientEmail by remember(quote?.id) {
        mutableStateOf(quote?.clientEmail ?: initialClient?.email ?: "")
    }
    var title by remember(quote?.id) { mutableStateOf(quote?.title ?: "") }
    var equipment by remember(quote?.id) { mutableStateOf(quote?.equipment ?: "") }
    var category by remember(quote?.id) { mutableStateOf(quote?.category ?: "Suporte Geral") }
    var discountText by remember(quote?.id) {
        mutableStateOf(if ((quote?.discount ?: 0.0) > 0.0) quote!!.discount.toString() else "")
    }
    var validityDaysText by remember(quote?.id) {
        mutableStateOf((quote?.validityDays ?: 5).toString())
    }
    var notes by remember(quote?.id) {
        mutableStateOf(quote?.notes ?: defaultNotes)
    }

    var itemsState by remember(quote?.id) {
        mutableStateOf(
            if (quote != null && quote.items.isNotEmpty()) {
                quote.items.map { item ->
                    EditableQuoteItem(
                        id = item.id,
                        description = item.description,
                        quantityText = if (item.quantity % 1.0 == 0.0) item.quantity.toInt().toString() else item.quantity.toString(),
                        unitPriceText = if (item.unitPrice > 0.0) item.unitPrice.toString() else ""
                    )
                }
            } else {
                listOf(
                    EditableQuoteItem(
                        id = System.currentTimeMillis(),
                        description = "",
                        quantityText = "1",
                        unitPriceText = ""
                    )
                )
            }
        )
    }

    var validationError by remember { mutableStateOf<String?>(null) }
    var expandedClients by remember { mutableStateOf(false) }
    var expandedCategory by remember { mutableStateOf(false) }

    val categories = listOf(
        "Suporte Geral",
        "Hardware",
        "Redes & Wi-Fi",
        "Servidores",
        "Software",
        "Backup & Cloud",
        "Impressoras & Periféricos"
    )

    val selectedClient = clients.firstOrNull { it.id == selectedClientId }
    val subtotal = itemsState.sumOf { it.subtotal }
    val parsedDiscount = discountText.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val totalAmount = (subtotal - parsedDiscount).coerceAtLeast(0.0)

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
                    .padding(18.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isNew) "Novo Orçamento ($assignedNumber)" else "Editar Orçamento $assignedNumber",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = BelottoBluePrimary
                        )
                        Text(
                            text = "Descreva os serviços e valores para enviar ao cliente",
                            style = MaterialTheme.typography.bodySmall,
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

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = Color(0xFFE2E8F0))
                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Client Selector
                    Text("1. Dados do Cliente", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF1E293B))

                    ExposedDropdownMenuBox(
                        expanded = expandedClients,
                        onExpandedChange = { expandedClients = !expandedClients }
                    ) {
                        OutlinedTextField(
                            value = selectedClient?.name ?: "Cliente avulso / digitar abaixo",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Selecionar Cliente Cadastrado") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedClients) },
                            modifier = Modifier
                                .menuAnchor()
                                .fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = expandedClients,
                            onDismissRequest = { expandedClients = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Cliente Avulso (Digitar manualmente)") },
                                onClick = {
                                    selectedClientId = 0L
                                    expandedClients = false
                                }
                            )
                            clients.sortedAlphabetically().forEach { client ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(client.name, fontWeight = FontWeight.SemiBold)
                                            if (client.phone.isNotBlank()) {
                                                Text(client.phone, fontSize = 11.sp, color = Color(0xFF64748B))
                                            }
                                        }
                                    },
                                    onClick = {
                                        selectedClientId = client.id
                                        clientName = client.name
                                        clientPhone = client.phone
                                        clientEmail = client.email
                                        clientBranch = client.branches.singleOrNull() ?: ""
                                        expandedClients = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = clientName,
                        onValueChange = {
                            clientName = it
                            if (selectedClient != null && it != selectedClient.name) {
                                selectedClientId = 0L
                            }
                        },
                        label = { Text("Nome do Cliente *") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_quote_client_name"),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp)
                    )

                    if (selectedClient != null && selectedClient.branches.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Loja / Filial:", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xFF475569))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                selectedClient.branches.forEach { branch ->
                                    FilterChip(
                                        selected = clientBranch == branch,
                                        onClick = { clientBranch = if (clientBranch == branch) "" else branch },
                                        label = { Text(branch, fontSize = 12.sp) }
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = clientPhone,
                            onValueChange = { clientPhone = it },
                            label = { Text("WhatsApp / Telefone") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            shape = RoundedCornerShape(10.dp)
                        )
                        OutlinedTextField(
                            value = clientBranch,
                            onValueChange = { clientBranch = it },
                            label = { Text("Loja / Filial") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )
                    }

                    HorizontalDivider(color = Color(0xFFF1F5F9))

                    // Proposal details
                    Text("2. Identificação do Orçamento", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF1E293B))

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Título / Assunto * (ex: Upgrade SSD e Formatação)") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_quote_title"),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = equipment,
                            onValueChange = { equipment = it },
                            label = { Text("Equipamento (opcional)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )

                        ExposedDropdownMenuBox(
                            expanded = expandedCategory,
                            onExpandedChange = { expandedCategory = !expandedCategory },
                            modifier = Modifier.weight(1f)
                        ) {
                            OutlinedTextField(
                                value = category,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Categoria") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedCategory) },
                                modifier = Modifier
                                    .menuAnchor()
                                    .fillMaxWidth(),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp)
                            )
                            ExposedDropdownMenu(
                                expanded = expandedCategory,
                                onDismissRequest = { expandedCategory = false }
                            ) {
                                categories.forEach { cat ->
                                    DropdownMenuItem(
                                        text = { Text(cat) },
                                        onClick = {
                                            category = cat
                                            expandedCategory = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = Color(0xFFF1F5F9))

                    // Services / Line Items
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("3. Serviços e Valores", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF1E293B))
                        Text(
                            text = "${itemsState.size} item(ns)",
                            fontSize = 12.sp,
                            color = BelottoBluePrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    itemsState.forEachIndexed { index, item ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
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
                                    Text(
                                        text = "Serviço / Item #${index + 1}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = BelottoBlueDark
                                    )
                                    if (itemsState.size > 1) {
                                        IconButton(
                                            onClick = {
                                                itemsState = itemsState.filterNot { it.id == item.id }
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Remover item",
                                                tint = Color(0xFFEF4444),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = item.description,
                                    onValueChange = { newVal ->
                                        itemsState = itemsState.map {
                                            if (it.id == item.id) it.copy(description = newVal) else it
                                        }
                                    },
                                    label = { Text("Descrição do serviço ou peça *") },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("input_quote_item_desc_$index"),
                                    maxLines = 3,
                                    shape = RoundedCornerShape(8.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = Color.White,
                                        unfocusedContainerColor = Color.White
                                    )
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = item.quantityText,
                                        onValueChange = { newVal ->
                                            val clean = newVal.filter { it.isDigit() || it == '.' || it == ',' }
                                            itemsState = itemsState.map {
                                                if (it.id == item.id) it.copy(quantityText = clean) else it
                                            }
                                        },
                                        label = { Text("Qtd") },
                                        modifier = Modifier.weight(0.8f),
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        shape = RoundedCornerShape(8.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = Color.White,
                                            unfocusedContainerColor = Color.White
                                        )
                                    )
                                    OutlinedTextField(
                                        value = item.unitPriceText,
                                        onValueChange = { newVal ->
                                            val clean = newVal.filter { it.isDigit() || it == '.' || it == ',' }
                                            itemsState = itemsState.map {
                                                if (it.id == item.id) it.copy(unitPriceText = clean) else it
                                            }
                                        },
                                        label = { Text("Valor Unit. (R$)") },
                                        modifier = Modifier
                                            .weight(1.2f)
                                            .testTag("input_quote_item_price_$index"),
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        shape = RoundedCornerShape(8.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = Color.White,
                                            unfocusedContainerColor = Color.White
                                        )
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        horizontalAlignment = Alignment.End
                                    ) {
                                        Text("Subtotal", fontSize = 10.sp, color = Color(0xFF64748B))
                                        Text(
                                            text = currencyFormat.format(item.subtotal),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = BelottoBluePrimary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            itemsState = itemsState + EditableQuoteItem(
                                id = System.currentTimeMillis() + itemsState.size,
                                description = "",
                                quantityText = "1",
                                unitPriceText = ""
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("button_add_quote_item"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Adicionar Serviço / Item", fontWeight = FontWeight.SemiBold)
                    }

                    HorizontalDivider(color = Color(0xFFF1F5F9))

                    // Discount, validity and notes
                    Text("4. Condições & Observações", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF1E293B))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = discountText,
                            onValueChange = { newVal ->
                                discountText = newVal.filter { it.isDigit() || it == '.' || it == ',' }
                            },
                            label = { Text("Desconto (R$)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(10.dp)
                        )
                        OutlinedTextField(
                            value = validityDaysText,
                            onValueChange = { newVal ->
                                validityDaysText = newVal.filter { it.isDigit() }
                            },
                            label = { Text("Validade (dias)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Observações, prazos e garantia") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(10.dp)
                    )

                    if (validationError != null) {
                        Surface(
                            color = Color(0xFFFEF2F2),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFECACA))
                        ) {
                            Text(
                                text = validationError!!,
                                color = Color(0xFFDC2626),
                                fontSize = 12.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = Color(0xFFE2E8F0))
                Spacer(modifier = Modifier.height(10.dp))

                // Total summary and Save CTA
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BelottoCyanLight,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Valor Total do Orçamento", fontSize = 11.sp, color = BelottoBlueDark)
                            if (parsedDiscount > 0.0) {
                                Text(
                                    text = "Subtotal ${currencyFormat.format(subtotal)} - Desc. ${currencyFormat.format(parsedDiscount)}",
                                    fontSize = 10.sp,
                                    color = Color(0xFF475569)
                                )
                            }
                        }
                        Text(
                            text = currencyFormat.format(totalAmount),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = BelottoBluePrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            focusManager.clearFocus()
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Cancelar")
                    }
                    Button(
                        onClick = {
                            val validItems = itemsState
                                .filter { it.description.isNotBlank() }
                                .map {
                                    QuoteItem(
                                        id = it.id,
                                        description = it.description.trim(),
                                        quantity = it.parsedQuantity.takeIf { q -> q > 0.0 } ?: 1.0,
                                        unitPrice = it.parsedUnitPrice
                                    )
                                }
                            when {
                                clientName.isBlank() -> {
                                    validationError = "Informe o nome do cliente para salvar o orçamento."
                                }
                                validItems.isEmpty() -> {
                                    validationError = "Adicione pelo menos um serviço ou item com descrição."
                                }
                                else -> {
                                    validationError = null
                                    val resolvedTitle = title.trim().ifBlank {
                                        validItems.first().description.take(60)
                                    }
                                    val finalQuote = Quote(
                                        id = quote?.id ?: 0L,
                                        quoteNumber = quote?.quoteNumber ?: assignedNumber,
                                        clientId = selectedClientId,
                                        clientName = clientName.trim(),
                                        clientBranch = clientBranch.trim(),
                                        clientPhone = clientPhone.trim(),
                                        clientEmail = clientEmail.trim(),
                                        title = resolvedTitle,
                                        equipment = equipment.trim(),
                                        category = category,
                                        items = validItems,
                                        discount = parsedDiscount,
                                        validityDays = validityDaysText.toIntOrNull()?.coerceAtLeast(1) ?: 5,
                                        notes = notes.trim(),
                                        status = quote?.status ?: QuoteStatus.PENDENTE,
                                        createdAt = quote?.createdAt ?: System.currentTimeMillis(),
                                        approvedAt = quote?.approvedAt,
                                        convertedTicketId = quote?.convertedTicketId,
                                        convertedTicketNumber = quote?.convertedTicketNumber
                                    )
                                    focusManager.clearFocus()
                                    onSave(finalQuote)
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1.4f)
                            .heightIn(min = 48.dp)
                            .testTag("button_save_quote"),
                        colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Salvar Orçamento", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
