package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.theme.BelottoBlueDark
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import com.example.util.ExportHelper
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SaleFilter(val label: String) {
    TODAS("Todas"),
    PARCELADAS("Parceladas"),
    EM_ABERTO("Em Aberto"),
    QUITADAS("Quitadas")
}

@Composable
fun SalesSection(
    sales: List<Sale>,
    clients: List<Client>,
    contracts: List<ClientContract> = emptyList(),
    contractInvoices: List<ContractInvoice> = emptyList(),
    companyProfile: CompanyProfile,
    nextSaleNumber: String,
    externalOpenSaleId: Long? = null,
    onConsumeExternalSaleId: () -> Unit = {},
    onSaveSale: (Sale) -> Unit,
    onDeleteSale: (Long) -> Unit,
    onToggleCashPaid: (Sale, Boolean) -> Unit,
    onToggleDownPaymentPaid: (Sale, Boolean) -> Unit,
    onToggleInstallmentPaid: (Sale, SaleInstallment, Boolean) -> Unit
) {
    val context = LocalContext.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(SaleFilter.TODAS) }
    var editingSale by remember { mutableStateOf<Sale?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }
    var detailSaleId by remember { mutableStateOf<Long?>(null) }
    var emailConfirmSale by remember { mutableStateOf<Sale?>(null) }

    LaunchedEffect(externalOpenSaleId, sales) {
        if (externalOpenSaleId != null && sales.any { it.id == externalOpenSaleId }) {
            detailSaleId = externalOpenSaleId
            onConsumeExternalSaleId()
        }
    }

    val activeReminders = remember(sales) {
        SaleBillingHelper.collectActiveReminders(sales)
    }

    val totalVolume = remember(sales) { sales.sumOf { it.totalAmount } }
    val totalReceived = remember(sales) { sales.sumOf { it.paidAmount } }
    val totalPending = remember(sales) { sales.sumOf { it.remainingAmount } }

    val filteredSales = remember(sales, searchQuery, selectedFilter) {
        sales.filter { sale ->
            val matchesQuery = searchQuery.isBlank() ||
                sale.saleNumber.contains(searchQuery, ignoreCase = true) ||
                sale.clientName.contains(searchQuery, ignoreCase = true) ||
                sale.title.contains(searchQuery, ignoreCase = true) ||
                sale.items.any { it.description.contains(searchQuery, ignoreCase = true) }
            val matchesFilter = when (selectedFilter) {
                SaleFilter.TODAS -> true
                SaleFilter.PARCELADAS -> sale.paymentType == SalePaymentType.PARCELADO
                SaleFilter.EM_ABERTO -> !sale.isFullyPaid
                SaleFilter.QUITADAS -> sale.isFullyPaid
            }
            matchesQuery && matchesFilter
        }.sortedByDescending { it.saleDate }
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
                    SaleKpiChip(
                        title = "Total Vendas",
                        value = currencyFormat.format(totalVolume),
                        tint = BelottoBluePrimary,
                        bg = Color(0xFFF0F9FF),
                        modifier = Modifier.weight(1f)
                    )
                    SaleKpiChip(
                        title = "Recebido",
                        value = currencyFormat.format(totalReceived),
                        tint = Color(0xFF059669),
                        bg = Color(0xFFF0FDF4),
                        modifier = Modifier.weight(1f)
                    )
                    SaleKpiChip(
                        title = "A Receber",
                        value = currencyFormat.format(totalPending),
                        tint = Color(0xFFD97706),
                        bg = Color(0xFFFFFBEB),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Active Installment Billing Reminders Banner
            if (activeReminders.isNotEmpty()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_sale_billing_reminders"),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Notifications,
                                        contentDescription = null,
                                        tint = Color(0xFFD97706),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Lembretes de Cobrança (${activeReminders.size})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = Color(0xFF92400E)
                                    )
                                }
                            }

                            activeReminders.take(4).forEach { rem ->
                                val isOverdue = rem.kind == InstallmentReminderKind.OVERDUE
                                val badgeText = when (rem.kind) {
                                    InstallmentReminderKind.OVERDUE -> "Atraso ${kotlin.math.abs(rem.daysDelta)}d"
                                    InstallmentReminderKind.DUE_TODAY -> "Vence hoje"
                                    InstallmentReminderKind.DUE_SOON -> "Em ${rem.daysDelta}d"
                                    else -> ""
                                }
                                Surface(
                                    color = Color.White,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, if (isOverdue) Color(0xFFFECACA) else Color(0xFFFDE68A)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { detailSaleId = rem.sale.id }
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
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${rem.sale.clientName} • ${rem.sale.saleNumber}",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp,
                                                    color = Color(0xFF0F172A),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "Parcela ${rem.installment.number}/${rem.installment.totalInstallments} • ${currencyFormat.format(rem.installment.amount)} • Venc. ${dateFmt.format(Date(rem.installment.dueDate))}",
                                                    fontSize = 11.sp,
                                                    color = Color(0xFF475569)
                                                )
                                            }
                                            Surface(
                                                color = if (isOverdue) Color(0xFFFEE2E2) else Color(0xFFFEF3C7),
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text(
                                                    text = badgeText,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isOverdue) Color(0xFFB91C1C) else Color(0xFFB45309),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedButton(
                                                onClick = {
                                                    ExportHelper.shareSaleInstallmentReminderWhatsApp(
                                                        context = context,
                                                        sale = rem.sale,
                                                        installment = rem.installment,
                                                        company = companyProfile
                                                    )
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 38.dp)
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(13.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("WhatsApp", fontSize = 11.sp)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    ExportHelper.shareSaleInstallmentReminderEmail(
                                                        context = context,
                                                        sale = rem.sale,
                                                        installment = rem.installment,
                                                        company = companyProfile
                                                    )
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 38.dp)
                                            ) {
                                                Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(13.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("E-mail", fontSize = 11.sp)
                                            }
                                            Button(
                                                onClick = { onToggleInstallmentPaid(rem.sale, rem.installment, true) },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 38.dp)
                                            ) {
                                                Text("Pago", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Search & Filter
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Buscar venda, cliente ou produto...", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Limpar")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_search_sales")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SaleFilter.values().forEach { filter ->
                            FilterChip(
                                selected = selectedFilter == filter,
                                onClick = { selectedFilter = filter },
                                label = { Text(filter.label, fontSize = 12.sp) }
                            )
                        }
                    }
                }
            }

            if (filteredSales.isEmpty()) {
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
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.ShoppingCart,
                                contentDescription = null,
                                tint = BelottoBluePrimary,
                                modifier = Modifier.size(38.dp)
                            )
                            Text(
                                text = if (sales.isEmpty()) "Nenhuma venda registrada ainda" else "Nenhuma venda encontrada neste filtro",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                text = "Registre vendas à vista ou parceladas com lembretes automáticos de cobrança.",
                                fontSize = 12.sp,
                                color = Color(0xFF64748B)
                            )
                            Button(
                                onClick = {
                                    editingSale = null
                                    showEditDialog = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Registrar Primeira Venda")
                            }
                        }
                    }
                }
            } else {
                items(filteredSales, key = { it.id }) { sale ->
                    val matchedClient = clients.firstOrNull { c ->
                        (sale.clientId > 0L && c.id == sale.clientId) ||
                            (sale.clientName.isNotBlank() && c.name.equals(sale.clientName.trim(), ignoreCase = true))
                    }
                    SaleListCard(
                        sale = sale,
                        currencyFormat = currencyFormat,
                        dateFmt = dateFmt,
                        onClick = { detailSaleId = sale.id },
                        onSendWhatsApp = {
                            ExportHelper.shareSaleWhatsAppText(context, sale, companyProfile)
                        },
                        onSendEmail = {
                            emailConfirmSale = sale
                        },
                        onSendPdf = {
                            val ok = ExportHelper.shareSalePdf(context, sale, companyProfile, matchedClient)
                            if (!ok) {
                                android.widget.Toast.makeText(context, "Não foi possível gerar o PDF da venda.", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = {
                editingSale = null
                showEditDialog = true
            },
            containerColor = BelottoBluePrimary,
            contentColor = Color.White,
            icon = { Icon(Icons.Default.Add, contentDescription = null) },
            text = { Text("Nova Venda", fontWeight = FontWeight.Bold) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("fab_new_sale")
        )
    }

    if (showEditDialog) {
        SaleEditDialog(
            sale = editingSale,
            clients = clients,
            contracts = contracts,
            contractInvoices = contractInvoices,
            nextSaleNumber = nextSaleNumber,
            onDismiss = { showEditDialog = false },
            onSave = { saved ->
                onSaveSale(saved)
                showEditDialog = false
            }
        )
    }

    val activeDetailSale = detailSaleId?.let { id -> sales.firstOrNull { it.id == id } }
    if (activeDetailSale != null) {
        SaleDetailDialog(
            sale = activeDetailSale,
            clients = clients,
            companyProfile = companyProfile,
            onDismiss = { detailSaleId = null },
            onEdit = {
                editingSale = activeDetailSale
                detailSaleId = null
                showEditDialog = true
            },
            onSaveSale = onSaveSale,
            onDelete = {
                detailSaleId = null
                onDeleteSale(activeDetailSale.id)
            },
            onToggleCashPaid = { paid -> onToggleCashPaid(activeDetailSale, paid) },
            onToggleDownPaymentPaid = { paid -> onToggleDownPaymentPaid(activeDetailSale, paid) },
            onToggleInstallmentPaid = { inst, paid -> onToggleInstallmentPaid(activeDetailSale, inst, paid) }
        )
    }

    emailConfirmSale?.let { targetSale ->
        val matchedClient = clients.firstOrNull { c ->
            (targetSale.clientId > 0L && c.id == targetSale.clientId) ||
                (targetSale.clientName.isNotBlank() && c.name.equals(targetSale.clientName.trim(), ignoreCase = true))
        }
        val initialEmails = remember(targetSale.id, targetSale.clientEmail, matchedClient?.email) {
            val fromSale = ContractBillingHelper.parseEmailList(targetSale.clientEmail)
            if (fromSale.isNotEmpty()) fromSale
            else ContractBillingHelper.parseEmailList(matchedClient?.email.orEmpty())
        }
        EmailRecipientsConfirmDialog(
            title = "Enviar Venda por E-mail",
            subtitle = "${targetSale.saleNumber} • ${targetSale.clientName}",
            initialEmails = initialEmails,
            showAttachPdfToggle = true,
            initialAttachPdf = true,
            attachPdfToggleLabel = "Anexar PDF da Venda no e-mail",
            showSaveToTargetCheckbox = true,
            saveToTargetLabel = "Salvar e-mail(s) nesta venda",
            onDismiss = { emailConfirmSale = null },
            onConfirmSend = { emails, saveToSale, attachPdf ->
                val updatedSale = if (saveToSale) {
                    val saved = targetSale.copy(clientEmail = ContractBillingHelper.joinEmailList(emails))
                    onSaveSale(saved)
                    saved
                } else {
                    targetSale.copy(clientEmail = ContractBillingHelper.joinEmailList(emails))
                }
                val ok = ExportHelper.shareSaleEmail(
                    context = context,
                    sale = updatedSale,
                    company = companyProfile,
                    recipientEmailsOverride = emails,
                    attachSalePdf = attachPdf,
                    client = matchedClient
                )
                if (!ok) {
                    android.widget.Toast.makeText(context, "Não foi possível abrir o aplicativo de e-mail.", android.widget.Toast.LENGTH_SHORT).show()
                }
                emailConfirmSale = null
            }
        )
    }
}

@Composable
private fun SaleKpiChip(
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
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SaleListCard(
    sale: Sale,
    currencyFormat: NumberFormat,
    dateFmt: SimpleDateFormat,
    onClick: () -> Unit,
    onSendWhatsApp: () -> Unit,
    onSendEmail: () -> Unit,
    onSendPdf: () -> Unit
) {
    val nextOpen = sale.nextOpenInstallment
    val hasOverdue = sale.paymentType == SalePaymentType.PARCELADO &&
        sale.installments.any { !it.isPaid && SaleBillingHelper.daysUntilDueExact(it.dueDate) < 0 }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("sale_card_${sale.id}"),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, if (hasOverdue) Color(0xFFFECACA) else Color(0xFFE2E8F0))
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
                        text = sale.saleNumber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = BelottoBluePrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = if (sale.paymentType == SalePaymentType.PARCELADO) BelottoCyanLight else Color(0xFFF1F5F9),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = sale.paymentType.label,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sale.paymentType == SalePaymentType.PARCELADO) BelottoBlueDark else Color(0xFF475569),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                val statusText = when {
                    sale.isFullyPaid -> "Quitada"
                    hasOverdue -> "Parcela Vencida"
                    else -> "Em Aberto"
                }
                val statusColor = when {
                    sale.isFullyPaid -> Color(0xFF059669)
                    hasOverdue -> Color(0xFFDC2626)
                    else -> Color(0xFFD97706)
                }
                Surface(
                    color = statusColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = statusText,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = sale.title.ifBlank { sale.items.firstOrNull()?.description ?: "Venda" },
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = Color(0xFF0F172A),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${sale.clientName} • ${dateFmt.format(Date(sale.saleDate))}",
                        fontSize = 12.sp,
                        color = Color(0xFF64748B)
                    )
                    if (sale.linkedContractId != null || sale.linkedContractNumber.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            color = Color(0xFFEFF6FF),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = buildString {
                                    append("Contrato")
                                    if (sale.linkedContractNumber.isNotBlank()) append(" ${sale.linkedContractNumber}")
                                    if (sale.linkedContractTitle.isNotBlank()) append(" • ${sale.linkedContractTitle}")
                                },
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BelottoBluePrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = currencyFormat.format(sale.totalAmount),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color(0xFF0F172A)
                )
            }

            if (sale.paymentType == SalePaymentType.PARCELADO && sale.installments.isNotEmpty()) {
                val paidCount = sale.installments.count { it.isPaid }
                val progress = paidCount.toFloat() / sale.installments.size.toFloat()
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = if (sale.isFullyPaid) Color(0xFF10B981) else BelottoBluePrimary,
                    trackColor = Color(0xFFF1F5F9)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$paidCount/${sale.installments.size} parcelas pagas",
                        fontSize = 11.sp,
                        color = Color(0xFF475569)
                    )
                    if (nextOpen != null) {
                        Text(
                            text = "Próx.: ${dateFmt.format(Date(nextOpen.dueDate))} (${currencyFormat.format(nextOpen.amount)})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (hasOverdue) Color(0xFFDC2626) else BelottoBlueDark
                        )
                    }
                }
            }

            HorizontalDivider(color = Color(0xFFF1F5F9))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onSendWhatsApp,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("button_sale_card_whatsapp_${sale.id}")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = Color(0xFF16A34A)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("WhatsApp", fontSize = 11.5.sp, color = Color(0xFF15803D))
                }
                OutlinedButton(
                    onClick = onSendEmail,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("button_sale_card_email_${sale.id}")
                ) {
                    Icon(
                        Icons.Default.Email,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = BelottoBluePrimary
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("E-mail", fontSize = 11.5.sp, color = BelottoBluePrimary)
                }
                OutlinedButton(
                    onClick = onSendPdf,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("button_sale_card_pdf_${sale.id}")
                ) {
                    Icon(
                        Icons.Default.Share,
                        contentDescription = "Enviar PDF da venda",
                        modifier = Modifier.size(14.dp),
                        tint = Color(0xFF475569)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("PDF", fontSize = 11.5.sp, color = Color(0xFF334155))
                }
            }
        }
    }
}
