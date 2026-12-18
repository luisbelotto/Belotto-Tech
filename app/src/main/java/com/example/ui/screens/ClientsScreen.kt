package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.Client
import com.example.data.model.ClientContract
import com.example.data.model.CompanyProfile
import com.example.data.model.ContractInvoice
import com.example.data.model.ContractInvoiceIncludedSale
import com.example.data.model.ContractStatus
import com.example.data.model.InvoiceAttachment
import com.example.data.model.Sale
import com.example.data.model.Ticket
import com.example.data.model.sortedAlphabetically
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import com.example.ui.theme.StatusCompleted
import com.example.util.PhotoHelper
import java.io.File
import java.text.NumberFormat
import java.util.*

private enum class ClientsMainSection(val label: String) {
    CLIENTS("Clientes"),
    CONTRACTS("Contratos Fixos")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClientsScreen(
    clients: List<Client>,
    onSaveClient: (Client) -> Unit,
    onDeleteClient: (Long) -> Unit,
    isAdmin: Boolean = true,
    tickets: List<Ticket> = emptyList(),
    sales: List<Sale> = emptyList(),
    contracts: List<ClientContract> = emptyList(),
    contractInvoices: List<ContractInvoice> = emptyList(),
    companyProfile: CompanyProfile = CompanyProfile(),
    nextContractNumber: String = "#CTR-1001",
    onSaveContract: (ClientContract) -> Unit = {},
    onDeleteContract: (Long) -> Unit = {},
    onGenerateContractInvoice: (
        contract: ClientContract,
        advanceCycle: Boolean,
        customAmount: Double?,
        customReferenceLabel: String?,
        customDueDate: Long?,
        includedSales: List<ContractInvoiceIncludedSale>,
        onGenerated: (ContractInvoice) -> Unit
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onToggleContractInvoicePaid: (ContractInvoice, Boolean, (ContractInvoice) -> Unit) -> Unit = { _, _, _ -> },
    onContractInvoiceSent: (ContractInvoice) -> Unit = {},
    onUpdateContractInvoiceEmails: (ContractInvoice, List<String>) -> Unit = { _, _ -> },
    onUpdateContractInvoiceAttachments: (ContractInvoice, List<InvoiceAttachment>) -> Unit = { _, _ -> },
    onUpdateContractInvoiceIncludedSales: (ContractInvoice, List<ContractInvoiceIncludedSale>) -> Unit = { _, _ -> },
    onSaveContractInvoice: (ContractInvoice, (ContractInvoice) -> Unit) -> Unit = { _, _ -> },
    onDeleteContractInvoice: (Long) -> Unit = {},
    onProcessDueContractInvoices: () -> Unit = {}
) {
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    var activeSection by remember { mutableStateOf(ClientsMainSection.CLIENTS) }
    var searchQuery by remember { mutableStateOf("") }
    var showDialog by remember { mutableStateOf(false) }
    var editingClient by remember { mutableStateOf<Client?>(null) }

    var showContractDialog by remember { mutableStateOf(false) }
    var editingContract by remember { mutableStateOf<ClientContract?>(null) }
    var preselectedContractClient by remember { mutableStateOf<Client?>(null) }
    var generateInvoiceTargetContract by remember { mutableStateOf<ClientContract?>(null) }
    var editingContractInvoice by remember { mutableStateOf<ContractInvoice?>(null) }
    var sendDialogInvoice by remember { mutableStateOf<ContractInvoice?>(null) }
    var receiptDialogInvoice by remember { mutableStateOf<ContractInvoice?>(null) }
    var overdueAlertDialogInvoice by remember { mutableStateOf<ContractInvoice?>(null) }

    LaunchedEffect(isAdmin) {
        if (!isAdmin && activeSection != ClientsMainSection.CLIENTS) {
            activeSection = ClientsMainSection.CLIENTS
        }
    }

    BackHandler(enabled = isAdmin && activeSection == ClientsMainSection.CONTRACTS) {
        activeSection = ClientsMainSection.CLIENTS
    }

    val openContractInvoicesCount = contractInvoices.count { !it.isPaid }

    val filtered = remember(clients, searchQuery) {
        clients
            .filter {
                it.name.contains(searchQuery, ignoreCase = true) ||
                    it.document.contains(searchQuery, ignoreCase = true) ||
                    it.phone.contains(searchQuery, ignoreCase = true) ||
                    it.branches.any { b -> b.contains(searchQuery, ignoreCase = true) }
            }
            .sortedAlphabetically()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (activeSection == ClientsMainSection.CLIENTS) "Clientes" else "Contratos Fixos",
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.White,
                    titleContentColor = BelottoBluePrimary
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (activeSection == ClientsMainSection.CLIENTS) {
                        editingClient = null
                        showDialog = true
                    } else {
                        editingContract = null
                        preselectedContractClient = null
                        showContractDialog = true
                    }
                },
                containerColor = BelottoBluePrimary,
                contentColor = Color.White,
                modifier = Modifier.testTag(
                    if (activeSection == ClientsMainSection.CLIENTS) "fab_add_client" else "fab_add_contract"
                )
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = if (activeSection == ClientsMainSection.CLIENTS) {
                        "Adicionar Cliente"
                    } else {
                        "Novo Contrato Fixo"
                    }
                )
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(BackgroundLight)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Section Switcher: Clientes vs Contratos Fixos (Admin only)
            if (isAdmin) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ClientsMainSection.entries.forEach { section ->
                        val selected = activeSection == section
                        val label = if (section == ClientsMainSection.CONTRACTS && openContractInvoicesCount > 0) {
                            "${section.label} ($openContractInvoicesCount)"
                        } else {
                            section.label
                        }
                        FilterChip(
                            selected = selected,
                            onClick = { activeSection = section },
                            label = {
                                Text(
                                    text = label,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 13.sp
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chip_clients_section_${section.name.lowercase()}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BelottoBluePrimary,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(
                        if (activeSection == ClientsMainSection.CLIENTS) {
                            "Buscar clientes por nome, CNPJ, telefone, filial..."
                        } else {
                            "Buscar contratos ou faturas por cliente, nº, referência..."
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.White,
                    unfocusedContainerColor = Color.White
                )
            )

            if (activeSection == ClientsMainSection.CLIENTS) {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 80.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.id }) { client ->
                        val clientContracts = contracts.filter {
                            (it.clientId == client.id || it.clientName.equals(client.name, ignoreCase = true)) &&
                                it.status == ContractStatus.ATIVO
                        }
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    editingClient = client
                                    showDialog = true
                                },
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val logoFile = client.logoFilePath?.let { File(it) }?.takeIf { it.exists() }
                                    if (logoFile != null) {
                                        Surface(
                                            modifier = Modifier.size(42.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            color = Color(0xFFF8FAFC),
                                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                                        ) {
                                            AsyncImage(
                                                model = logoFile,
                                                contentDescription = "Logo de ${client.name}",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(4.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        client.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = Color(0xFF1E293B),
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isAdmin && client.customHourlyRate != null) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = BelottoCyanLight
                                        ) {
                                            Text(
                                                "${currencyFormat.format(client.customHourlyRate)}/h",
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = BelottoBluePrimary
                                            )
                                        }
                                    }
                                }

                                if (client.document.isNotBlank()) {
                                    Text("CNPJ/CPF: ${client.document}", fontSize = 12.sp, color = Color(0xFF64748B))
                                }
                                if (client.phone.isNotBlank() || client.email.isNotBlank()) {
                                    Text(
                                        listOf(client.phone, client.email).filter { it.isNotBlank() }.joinToString(" • "),
                                        fontSize = 12.sp,
                                        color = Color(0xFF64748B)
                                    )
                                }
                                if (client.address.isNotBlank()) {
                                    Text("Endereço: ${client.address}", fontSize = 11.sp, color = Color(0xFF94A3B8))
                                }
                                if (client.branches.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xFFF0F9FF),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFBAE6FD))
                                    ) {
                                        Text(
                                            text = "Lojas / Filiais (${client.branches.size}): ${client.branches.joinToString(" • ")}",
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = BelottoBluePrimary
                                        )
                                    }
                                }

                                if (isAdmin) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (clientContracts.isNotEmpty()) {
                                            val firstContract = clientContracts.first()
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = StatusCompleted.copy(alpha = 0.14f),
                                                modifier = Modifier.clickable {
                                                    activeSection = ClientsMainSection.CONTRACTS
                                                    searchQuery = client.name
                                                }
                                            ) {
                                                Text(
                                                    text = "Contrato Fixo: ${firstContract.recurrenceSummary} • ${currencyFormat.format(clientContracts.sumOf { it.amount })}",
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color(0xFF047857)
                                                )
                                            }
                                        } else {
                                            Spacer(modifier = Modifier.width(1.dp))
                                        }

                                        TextButton(
                                            onClick = {
                                                editingContract = clientContracts.firstOrNull()
                                                preselectedContractClient = client
                                                showContractDialog = true
                                            },
                                            modifier = Modifier.testTag("button_client_contract_${client.id}")
                                        ) {
                                            Icon(
                                                Icons.Default.DateRange,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                if (clientContracts.isNotEmpty()) "Ver Contrato" else "+ Contrato Fixo",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                ContractsAndInvoicesContent(
                    contracts = contracts,
                    contractInvoices = contractInvoices,
                    clients = clients,
                    searchQuery = searchQuery,
                    onEditContract = { ctr ->
                        editingContract = ctr
                        preselectedContractClient = null
                        showContractDialog = true
                    },
                    onGenerateInvoiceClick = { ctr ->
                        generateInvoiceTargetContract = ctr
                    },
                    onEditInvoiceClick = { inv ->
                        editingContractInvoice = inv
                    },
                    onSendInvoiceClick = { inv ->
                        sendDialogInvoice = inv
                    },
                    onToggleInvoicePaid = { inv, paid ->
                        onToggleContractInvoicePaid(inv, paid) { updatedInv ->
                            if (paid) {
                                receiptDialogInvoice = updatedInv
                            }
                        }
                    },
                    onUpdateInvoicePaidDate = { inv, pickedMillis ->
                        onSaveContractInvoice(inv.copy(isPaid = true, paidAt = pickedMillis)) { _ -> }
                    },
                    onOpenReceiptClick = { inv ->
                        receiptDialogInvoice = inv
                    },
                    onOpenOverdueAlertClick = { inv ->
                        overdueAlertDialogInvoice = inv
                    },
                    onDeleteInvoice = onDeleteContractInvoice,
                    onProcessDueInvoices = onProcessDueContractInvoices
                )
            }
        }
    }

    if (showDialog) {
        ClientDialog(
            client = editingClient,
            isAdmin = isAdmin,
            onDismiss = { showDialog = false },
            onSave = { saved ->
                onSaveClient(saved)
                showDialog = false
            },
            onDelete = { id ->
                onDeleteClient(id)
                showDialog = false
            }
        )
    }

    if (isAdmin && showContractDialog) {
        ContractEditDialog(
            contract = editingContract,
            clients = clients,
            preselectedClient = preselectedContractClient,
            nextContractNumber = nextContractNumber,
            onDismiss = { showContractDialog = false },
            onSave = { saved ->
                onSaveContract(saved)
                showContractDialog = false
            },
            onDelete = { contractId ->
                onDeleteContract(contractId)
                showContractDialog = false
            }
        )
    }

    generateInvoiceTargetContract?.let { targetContract ->
        GenerateContractInvoiceDialog(
            contract = targetContract,
            sales = sales,
            contractInvoices = contractInvoices,
            onDismiss = { generateInvoiceTargetContract = null },
            onConfirm = { advanceCycle, customAmount, customRef, customDueDate, includedSales ->
                generateInvoiceTargetContract = null
                onGenerateContractInvoice(
                    targetContract,
                    advanceCycle,
                    customAmount,
                    customRef,
                    customDueDate,
                    includedSales
                ) { createdInvoice ->
                    sendDialogInvoice = createdInvoice
                }
            }
        )
    }

    sendDialogInvoice?.let { inv ->
        val latestInv = contractInvoices.firstOrNull { it.id == inv.id } ?: inv
        ContractInvoiceSendDialog(
            invoice = latestInv,
            clients = clients,
            tickets = tickets,
            sales = sales,
            companyProfile = companyProfile,
            onInvoiceSent = onContractInvoiceSent,
            onUpdateInvoiceEmails = onUpdateContractInvoiceEmails,
            onUpdateInvoiceAttachments = onUpdateContractInvoiceAttachments,
            onUpdateInvoiceIncludedSales = onUpdateContractInvoiceIncludedSales,
            onDismiss = { sendDialogInvoice = null }
        )
    }

    receiptDialogInvoice?.let { rInv ->
        val latestReceiptInv = contractInvoices.firstOrNull { it.id == rInv.id } ?: rInv
        ContractReceiptShareDialog(
            invoice = latestReceiptInv,
            clients = clients,
            companyProfile = companyProfile,
            onUpdateInvoiceEmails = onUpdateContractInvoiceEmails,
            onUpdateInvoicePaidDate = { inv, pickedMillis ->
                onSaveContractInvoice(inv.copy(isPaid = true, paidAt = pickedMillis)) { updatedInv ->
                    receiptDialogInvoice = updatedInv
                }
            },
            onDismiss = { receiptDialogInvoice = null }
        )
    }

    editingContractInvoice?.let { inv ->
        val latestInv = contractInvoices.firstOrNull { it.id == inv.id } ?: inv
        ContractInvoiceEditDialog(
            invoice = latestInv,
            clients = clients,
            contracts = contracts,
            sales = sales,
            onDismiss = { editingContractInvoice = null },
            onSave = { updatedInvoice ->
                editingContractInvoice = null
                onSaveContractInvoice(updatedInvoice) { _ -> }
            }
        )
    }

    overdueAlertDialogInvoice?.let { oInv ->
        val latestOverdueInv = contractInvoices.firstOrNull { it.id == oInv.id } ?: oInv
        ContractOverdueAlertDialog(
            invoice = latestOverdueInv,
            clients = clients,
            companyProfile = companyProfile,
            onNoticeSent = onContractInvoiceSent,
            onMarkPaid = { inv ->
                overdueAlertDialogInvoice = null
                onToggleContractInvoicePaid(inv, true) { updatedInv ->
                    receiptDialogInvoice = updatedInv
                }
            },
            onUpdateInvoiceEmails = onUpdateContractInvoiceEmails,
            onDismiss = { overdueAlertDialogInvoice = null }
        )
    }
}

@Composable
private fun ClientDialog(
    client: Client?,
    isAdmin: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (Client) -> Unit,
    onDelete: (Long) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var name by remember { mutableStateOf(client?.name ?: "") }
    var document by remember { mutableStateOf(client?.document ?: "") }
    var phone by remember { mutableStateOf(client?.phone ?: "") }
    var email by remember { mutableStateOf(client?.email ?: "") }
    var address by remember { mutableStateOf(client?.address ?: "") }
    var branches by remember { mutableStateOf(client?.branches ?: emptyList()) }
    var newBranchInput by remember { mutableStateOf("") }
    var customRate by remember { mutableStateOf(client?.customHourlyRate?.toString() ?: "") }
    var notes by remember { mutableStateOf(client?.notes ?: "") }
    var logoFilePath by remember { mutableStateOf(client?.logoFilePath) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }

    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val savedPath = PhotoHelper.saveClientLogoToFile(context, uri)
            if (savedPath != null) {
                logoFilePath = savedPath
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            focusManager.clearFocus()
            onDismiss()
        },
        title = { Text(if (client == null) "Novo Cliente" else "Editar Cliente") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Client Logo Picker Section
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFF8FAFC),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val validLogoFile = logoFilePath?.let { File(it) }?.takeIf { it.exists() }
                        Surface(
                            modifier = Modifier.size(56.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White,
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFCBD5E1))
                        ) {
                            if (validLogoFile != null) {
                                AsyncImage(
                                    model = validLogoFile,
                                    contentDescription = "Logo do cliente",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(4.dp)
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    Icon(
                                        imageVector = Icons.Default.AddCircle,
                                        contentDescription = "Sem logo cadastrada",
                                        tint = Color(0xFF94A3B8),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Logo do Cliente",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = Color(0xFF1E293B)
                            )
                            Text(
                                text = "Aparece nas faturas e relatórios PDF.",
                                fontSize = 11.sp,
                                color = Color(0xFF64748B)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        logoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .testTag("button_pick_client_logo"),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(if (validLogoFile != null) "Trocar Logo" else "Escolher Logo", fontSize = 11.5.sp)
                                }
                                if (validLogoFile != null) {
                                    TextButton(
                                        onClick = { logoFilePath = null },
                                        modifier = Modifier
                                            .heightIn(min = 36.dp)
                                            .testTag("button_remove_client_logo"),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text("Remover", fontSize = 11.5.sp, color = Color(0xFFEF4444))
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome / Razão Social *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_client_name")
                )
                OutlinedTextField(
                    value = document,
                    onValueChange = { document = it },
                    label = { Text("CNPJ ou CPF") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Telefone / WhatsApp") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("E-mail") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Endereço Completo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isAdmin) {
                    OutlinedTextField(
                        value = customRate,
                        onValueChange = { customRate = it },
                        label = { Text("Valor/Hora Personalizado (R$)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = Color(0xFFE2E8F0))

                Text(
                    text = "Lojas / Filiais (${branches.size})",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = BelottoBluePrimary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = newBranchInput,
                        onValueChange = { newBranchInput = it },
                        label = { Text("Nova Loja ou Filial") },
                        placeholder = { Text("Ex: Loja 01 - Centro") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_new_branch")
                    )
                    FilledTonalIconButton(
                        onClick = {
                            val trimmed = newBranchInput.trim()
                            if (trimmed.isNotBlank() && branches.none { it.equals(trimmed, ignoreCase = true) }) {
                                branches = branches + trimmed
                                newBranchInput = ""
                            }
                        },
                        enabled = newBranchInput.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("button_add_branch")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Adicionar loja ou filial")
                    }
                }

                if (branches.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        branches.forEachIndexed { idx, branchName ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFF0F9FF),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFBAE6FD)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = branchName,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color(0xFF0F172A),
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            branches = branches.filterIndexed { i, _ -> i != idx }
                                        },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remover loja ou filial",
                                            tint = Color(0xFF64748B),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        focusManager.clearFocus()
                        val pendingBranch = newBranchInput.trim()
                        val finalBranches = if (pendingBranch.isNotBlank() && branches.none { it.equals(pendingBranch, ignoreCase = true) }) {
                            branches + pendingBranch
                        } else {
                            branches
                        }
                        val toSave = Client(
                            id = client?.id ?: 0L,
                            name = name.trim(),
                            document = document.trim(),
                            phone = phone.trim(),
                            email = email.trim(),
                            address = address.trim(),
                            branches = finalBranches,
                            customHourlyRate = if (isAdmin) customRate.toDoubleOrNull() else client?.customHourlyRate,
                            notes = notes.trim(),
                            createdAt = client?.createdAt ?: System.currentTimeMillis(),
                            logoFilePath = logoFilePath?.takeIf { it.isNotBlank() }
                        )
                        onSave(toSave)
                    }
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("button_save_client")
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            Row {
                if (client != null) {
                    TextButton(
                        onClick = { showDeleteConfirmDialog = true },
                        modifier = Modifier.testTag("button_delete_client")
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

    if (showDeleteConfirmDialog && client != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEF4444))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Apagar Cliente?", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text(
                    "Tem certeza que deseja apagar o cliente \"${client.name}\"? Todos os dados cadastrados deste cliente (incluindo lojas/filiais vinculadas) serão excluídos permanentemente."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        showDeleteConfirmDialog = false
                        onDelete(client.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    modifier = Modifier.testTag("button_confirm_delete_client")
                ) {
                    Text("Sim, Apagar")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDeleteConfirmDialog = false },
                    modifier = Modifier.testTag("button_cancel_delete_client")
                ) {
                    Text("Cancelar")
                }
            }
        )
    }
}
