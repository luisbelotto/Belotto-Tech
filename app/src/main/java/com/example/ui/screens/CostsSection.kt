package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import com.example.ui.components.openPaymentDatePicker
import com.example.ui.theme.BelottoBlueDark
import com.example.ui.theme.BelottoBluePrimary
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun CostsSection(
    costs: List<FinancialCost>,
    sales: List<Sale>,
    nextCostNumber: String,
    externalTriggerNewCostSignal: Int = 0,
    onSaveCost: (FinancialCost) -> Unit,
    onDeleteCost: (Long) -> Unit
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryFilter by remember { mutableStateOf<CostCategory?>(null) }
    var editingCost by remember { mutableStateOf<FinancialCost?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }
    var deleteConfirmCost by remember { mutableStateOf<FinancialCost?>(null) }

    LaunchedEffect(externalTriggerNewCostSignal) {
        if (externalTriggerNewCostSignal > 0) {
            editingCost = null
            showEditDialog = true
        }
    }

    val currentMonthCosts = remember(costs) {
        val now = Calendar.getInstance()
        val yr = now.get(Calendar.YEAR)
        val mo = now.get(Calendar.MONTH)
        costs.filter { c ->
            val cal = Calendar.getInstance().apply { timeInMillis = c.costDate }
            cal.get(Calendar.YEAR) == yr && cal.get(Calendar.MONTH) == mo
        }.sumOf { it.amount }
    }
    val totalAllCosts = remember(costs) { costs.sumOf { it.amount } }
    val equipmentCosts = remember(costs) {
        costs.filter { it.category == CostCategory.EQUIPAMENTO_VENDA || it.linkedSaleId != null }
            .sumOf { it.amount }
    }

    val filteredCosts = remember(costs, searchQuery, selectedCategoryFilter) {
        costs.filter { cost ->
            val matchesQuery = searchQuery.isBlank() ||
                cost.costNumber.contains(searchQuery, ignoreCase = true) ||
                cost.description.contains(searchQuery, ignoreCase = true) ||
                cost.supplierOrProvider.contains(searchQuery, ignoreCase = true) ||
                cost.linkedSaleNumber.contains(searchQuery, ignoreCase = true) ||
                cost.linkedSaleClientName.contains(searchQuery, ignoreCase = true) ||
                cost.notes.contains(searchQuery, ignoreCase = true)
            val matchesCategory = selectedCategoryFilter == null || cost.category == selectedCategoryFilter
            matchesQuery && matchesCategory
        }.sortedByDescending { it.costDate }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // KPI Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CostKpiBox(
                        title = "Custos no Mês",
                        value = currencyFormat.format(currentMonthCosts),
                        tint = Color(0xFFDC2626),
                        bg = Color(0xFFFEF2F2),
                        modifier = Modifier.weight(1f)
                    )
                    CostKpiBox(
                        title = "Equip. / Vendas",
                        value = currencyFormat.format(equipmentCosts),
                        tint = Color(0xFFEA580C),
                        bg = Color(0xFFFFF7ED),
                        modifier = Modifier.weight(1f)
                    )
                    CostKpiBox(
                        title = "Total Geral",
                        value = currencyFormat.format(totalAllCosts),
                        tint = Color(0xFF334155),
                        bg = Color(0xFFF8FAFC),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Search Bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar custo, fornecedor, venda, Uber...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Clear, contentDescription = "Limpar busca")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_search_cost")
                )
            }

            // Category Filter Chips
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedCategoryFilter == null,
                        onClick = { selectedCategoryFilter = null },
                        label = { Text("Todos (${costs.size})", fontSize = 12.sp) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chip_cost_filter_all"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BelottoBluePrimary,
                            selectedLabelColor = Color.White
                        )
                    )
                    CostCategory.values().forEach { category ->
                        val catColor = Color(category.colorHex)
                        FilterChip(
                            selected = selectedCategoryFilter == category,
                            onClick = {
                                selectedCategoryFilter = if (selectedCategoryFilter == category) null else category
                            },
                            label = { Text(category.shortLabel, fontSize = 12.sp) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("chip_cost_filter_${category.name.lowercase()}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = catColor,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            // Cost List
            if (filteredCosts.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ShoppingCart,
                                contentDescription = null,
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = if (costs.isEmpty()) "Nenhum custo lançado ainda" else "Nenhum custo encontrado no filtro",
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF334155)
                            )
                            Text(
                                text = "Registre custos de equipamentos vendidos, serviços terceirizados, transporte por aplicativo, entregas e despesas.",
                                fontSize = 12.sp,
                                color = Color(0xFF64748B)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = {
                                    editingCost = null
                                    showEditDialog = true
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("button_empty_add_cost"),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Lançar Primeiro Custo", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                items(filteredCosts, key = { it.id }) { cost ->
                    val linkedSale = remember(sales, cost.linkedSaleId) {
                        cost.linkedSaleId?.let { sid -> sales.firstOrNull { it.id == sid } }
                    }
                    CostListCard(
                        cost = cost,
                        linkedSale = linkedSale,
                        currencyFormat = currencyFormat,
                        dateFmt = dateFmt,
                        onEdit = {
                            editingCost = cost
                            showEditDialog = true
                        },
                        onDelete = {
                            deleteConfirmCost = cost
                        }
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = {
                editingCost = null
                showEditDialog = true
            },
            containerColor = Color(0xFFDC2626),
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("fab_add_cost")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Add, contentDescription = "Lançar Custo")
                Spacer(modifier = Modifier.width(6.dp))
                Text("Lançar Custo", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }

    if (showEditDialog) {
        CostEditDialog(
            initialCost = editingCost,
            nextCostNumber = nextCostNumber,
            sales = sales,
            onDismiss = { showEditDialog = false },
            onSave = { cost ->
                onSaveCost(cost)
                showEditDialog = false
                Toast.makeText(
                    context,
                    if (editingCost == null) "Custo lançado com sucesso!" else "Custo atualizado!",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    deleteConfirmCost?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmCost = null },
            title = { Text("Excluir Custo", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Deseja remover o custo ${target.costNumber} (${target.description} - ${currencyFormat.format(target.amount)})? Esta ação atualizará o relatório financeiro."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCost(target.id)
                        deleteConfirmCost = null
                        Toast.makeText(context, "Custo excluído.", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Excluir", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteConfirmCost = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun CostKpiBox(
    title: String,
    value: String,
    tint: Color,
    bg: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = bg),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(title, fontSize = 10.5.sp, color = Color(0xFF475569), maxLines = 1)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CostListCard(
    cost: FinancialCost,
    linkedSale: Sale?,
    currencyFormat: NumberFormat,
    dateFmt: SimpleDateFormat,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val catColor = Color(cost.category.colorHex)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .testTag("cost_card_${cost.id}"),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .background(catColor, CircleShape)
                    )
                    if (cost.costNumber.isNotBlank()) {
                        Text(
                            text = cost.costNumber,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = catColor
                        )
                    }
                    Surface(
                        color = catColor.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = cost.category.shortLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = catColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Text(
                    text = "- ${currencyFormat.format(cost.amount)}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color(0xFFDC2626)
                )
            }

            Text(
                text = cost.description.ifBlank { cost.category.label },
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = Color(0xFF0F172A),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            val metaParts = buildList {
                add("Data: ${dateFmt.format(Date(cost.costDate))}")
                if (cost.supplierOrProvider.isNotBlank()) add(cost.supplierOrProvider)
                add(cost.paymentMethod.label)
            }
            Text(
                text = metaParts.joinToString(" • "),
                fontSize = 11.5.sp,
                color = Color(0xFF64748B),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (cost.linkedSaleId != null || cost.linkedSaleNumber.isNotBlank()) {
                val saleTotal = linkedSale?.totalAmount
                val marginText = if (saleTotal != null) {
                    val margin = saleTotal - cost.amount
                    " • Venda: ${currencyFormat.format(saleTotal)} • Lucro: ${currencyFormat.format(margin)}"
                } else ""
                Surface(
                    color = Color(0xFFEFF6FF),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = buildString {
                            append("Vinculado à Venda")
                            if (cost.linkedSaleNumber.isNotBlank()) append(" ${cost.linkedSaleNumber}")
                            if (cost.linkedSaleClientName.isNotBlank()) append(" (${cost.linkedSaleClientName})")
                            append(marginText)
                        },
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BelottoBluePrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (onDelete != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("button_edit_cost_${cost.id}")
                    ) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = "Editar custo",
                            tint = BelottoBluePrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("button_delete_cost_${cost.id}")
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Excluir custo",
                            tint = Color(0xFFDC2626),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CostEditDialog(
    initialCost: FinancialCost?,
    nextCostNumber: String,
    sales: List<Sale>,
    onDismiss: () -> Unit,
    onSave: (FinancialCost) -> Unit
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }

    var category by remember { mutableStateOf(initialCost?.category ?: CostCategory.EQUIPAMENTO_VENDA) }
    var description by remember { mutableStateOf(initialCost?.description ?: "") }
    var amountText by remember {
        mutableStateOf(
            if (initialCost != null && initialCost.amount > 0.0) {
                String.format(Locale.US, "%.2f", initialCost.amount).replace(".", ",")
            } else {
                ""
            }
        )
    }
    var costDateMillis by remember { mutableLongStateOf(initialCost?.costDate ?: System.currentTimeMillis()) }
    var supplierOrProvider by remember { mutableStateOf(initialCost?.supplierOrProvider ?: "") }
    var paymentMethod by remember { mutableStateOf(initialCost?.paymentMethod ?: SalePaymentMethod.PIX) }
    var selectedSaleId by remember { mutableStateOf(initialCost?.linkedSaleId) }
    var notes by remember { mutableStateOf(initialCost?.notes ?: "") }
    var showSalePicker by remember { mutableStateOf(false) }

    val selectedSale = remember(sales, selectedSaleId) {
        selectedSaleId?.let { id -> sales.firstOrNull { it.id == id } }
    }

    val descriptionHint = when (category) {
        CostCategory.EQUIPAMENTO_VENDA -> "Ex: Compra SSD Kingston / Notebook vendido"
        CostCategory.SERVICO_TERCEIRIZADO -> "Ex: Mão de obra terceirizada de cabeamento"
        CostCategory.TRANSPORTE_APP -> "Ex: Uber / 99 ida e volta ao cliente"
        CostCategory.ENTREGA_FRETE -> "Ex: Motoboy / Frete entrega equipamento"
        CostCategory.OUTROS -> "Ex: Taxa bancária, insumos, embalagem"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f),
            shape = RoundedCornerShape(20.dp),
            color = Color.White
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFDC2626))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = if (initialCost == null) "Novo Lançamento de Custo" else "Editar Custo ${initialCost.costNumber}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = Color.White
                        )
                        Text(
                            text = initialCost?.costNumber ?: nextCostNumber,
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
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
                    // Category Selector
                    Text("Categoria do Custo", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BelottoBlueDark)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CostCategory.values().forEach { cat ->
                            val selected = category == cat
                            val catColor = Color(cat.colorHex)
                            FilterChip(
                                selected = selected,
                                onClick = { category = cat },
                                label = { Text(cat.shortLabel, fontSize = 12.sp) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("chip_cost_category_${cat.name.lowercase()}"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = catColor,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    // Sale Link Selector (helpful for Equipment, Delivery, or Outsourced costs on a Sale)
                    if (sales.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Vincular a uma Venda (Opcional)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = BelottoBlueDark
                            )
                            OutlinedButton(
                                onClick = { showSalePicker = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("button_cost_pick_sale"),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (selectedSale != null) BelottoBluePrimary else Color(0xFFCBD5E1)
                                )
                            ) {
                                Icon(
                                    Icons.Default.ShoppingCart,
                                    contentDescription = null,
                                    tint = BelottoBluePrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (selectedSale != null) {
                                        "${selectedSale.saleNumber} • ${selectedSale.clientName} (${currencyFormat.format(selectedSale.totalAmount)})"
                                    } else {
                                        "Selecionar Venda para vincular custo"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                    color = if (selectedSale != null) BelottoBlueDark else Color(0xFF475569)
                                )
                                if (selectedSale != null) {
                                    IconButton(
                                        onClick = { selectedSaleId = null },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Clear,
                                            contentDescription = "Desvincular venda",
                                            tint = Color(0xFF64748B)
                                        )
                                    }
                                } else {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = Color(0xFF64748B))
                                }
                            }

                            val parsedAmt = amountText.replace(",", ".").toDoubleOrNull() ?: 0.0
                            if (selectedSale != null && parsedAmt > 0.0) {
                                val margin = selectedSale.totalAmount - parsedAmt
                                Surface(
                                    color = if (margin >= 0) Color(0xFFECFDF5) else Color(0xFFFEF2F2),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "Venda: ${currencyFormat.format(selectedSale.totalAmount)} • Margem após este custo: ${currencyFormat.format(margin)}",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (margin >= 0) Color(0xFF047857) else Color(0xFFDC2626),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Description
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Descrição do Custo *") },
                        placeholder = { Text(descriptionHint, fontSize = 12.sp) },
                        singleLine = false,
                        maxLines = 2,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_cost_description")
                    )

                    // Amount & Date
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { input ->
                                amountText = input.filter { it.isDigit() || it == ',' || it == '.' }
                            },
                            label = { Text("Valor (R$) *") },
                            placeholder = { Text("0,00") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("input_cost_amount")
                        )

                        OutlinedButton(
                            onClick = {
                                openPaymentDatePicker(context, costDateMillis) { picked ->
                                    costDateMillis = picked
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 56.dp)
                                .testTag("button_cost_date"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(dateFmt.format(Date(costDateMillis)), fontSize = 13.sp)
                        }
                    }

                    // Supplier / App / Provider
                    OutlinedTextField(
                        value = supplierOrProvider,
                        onValueChange = { supplierOrProvider = it },
                        label = { Text("Fornecedor / App / Prestador (Opcional)") },
                        placeholder = { Text("Ex: Distribuidora, Uber, 99, Motoboy, Técnico", fontSize = 12.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_cost_supplier")
                    )

                    // Payment Method
                    Text("Forma de Pagamento", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BelottoBlueDark)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SalePaymentMethod.values().forEach { method ->
                            FilterChip(
                                selected = paymentMethod == method,
                                onClick = { paymentMethod = method },
                                label = { Text(method.label, fontSize = 12.sp) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    // Notes
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Observações (Opcional)") },
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_cost_notes")
                    )
                }

                // Bottom Save Bar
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
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Cancelar")
                    }
                    Button(
                        onClick = {
                            val parsedAmount = amountText.replace(",", ".").toDoubleOrNull() ?: 0.0
                            if (parsedAmount <= 0.0) {
                                Toast.makeText(context, "Informe um valor de custo maior que zero.", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            val finalDescription = description.trim().ifBlank {
                                if (selectedSale != null) {
                                    "${category.shortLabel} - ${selectedSale.title.ifBlank { selectedSale.saleNumber }}"
                                } else {
                                    category.label
                                }
                            }
                            val cost = FinancialCost(
                                id = initialCost?.id ?: 0L,
                                costNumber = initialCost?.costNumber?.ifBlank { nextCostNumber } ?: nextCostNumber,
                                category = category,
                                description = finalDescription,
                                amount = parsedAmount,
                                costDate = costDateMillis,
                                supplierOrProvider = supplierOrProvider.trim(),
                                paymentMethod = paymentMethod,
                                linkedSaleId = selectedSale?.id,
                                linkedSaleNumber = selectedSale?.saleNumber ?: "",
                                linkedSaleTitle = selectedSale?.title ?: "",
                                linkedSaleClientName = selectedSale?.clientName ?: "",
                                notes = notes.trim(),
                                createdAt = initialCost?.createdAt ?: System.currentTimeMillis()
                            )
                            onSave(cost)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                        modifier = Modifier
                            .weight(1.4f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("button_save_cost")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Salvar Custo", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showSalePicker) {
        AlertDialog(
            onDismissRequest = { showSalePicker = false },
            title = { Text("Selecionar Venda", fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(sales.sortedByDescending { it.saleDate }, key = { it.id }) { sale ->
                        val isChosen = selectedSaleId == sale.id
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedSaleId = sale.id
                                    if (description.isBlank()) {
                                        val firstItem = sale.items.firstOrNull()?.description
                                        description = sale.title.ifBlank { firstItem ?: "Equipamento ${sale.saleNumber}" }
                                    }
                                    showSalePicker = false
                                },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isChosen) Color(0xFFEFF6FF) else Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, if (isChosen) BelottoBluePrimary else Color(0xFFE2E8F0))
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = sale.saleNumber,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = BelottoBluePrimary
                                    )
                                    Text(
                                        text = currencyFormat.format(sale.totalAmount),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = Color(0xFF059669)
                                    )
                                }
                                Text(
                                    text = sale.title.ifBlank { sale.items.firstOrNull()?.description ?: "Venda" },
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = Color(0xFF0F172A),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${sale.clientName} • ${dateFmt.format(Date(sale.saleDate))}",
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showSalePicker = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Fechar")
                }
            }
        )
    }
}
