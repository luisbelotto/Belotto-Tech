package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.Ticket
import com.example.ui.screens.*
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoTechTheme
import com.example.ui.viewmodel.MainViewModel
import com.example.util.AppSecurityManager
import com.example.util.BackupManager

import android.widget.Toast
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

enum class AppTab(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    DASHBOARD("Chamados", Icons.Default.List),
    QUOTES("Orçamentos", Icons.Default.Create),
    FINANCIAL("Financeiro", Icons.Default.ShoppingCart),
    REPORTS("Relatórios", Icons.Default.DateRange),
    CLIENTS("Clientes", Icons.Default.Person),
    SETTINGS("Ajustes", Icons.Default.Settings)
}

class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val isAppLockedState = mutableStateOf(false)
    private var backgroundedAtMillis: Long = 0L

    override fun onResume() {
        super.onResume()
        val cfg = AppSecurityManager.loadConfig(this)
        if (!cfg.isLockEnabled) {
            isAppLockedState.value = false
        } else if (cfg.lockOnBackground && AppSecurityManager.shouldLockAfterBackground(backgroundedAtMillis)) {
            isAppLockedState.value = true
        }
        backgroundedAtMillis = 0L
        viewModel.syncRunningTimersToTickets()
        viewModel.processDueContractInvoices()
        viewModel.processDueSaleReminders()
    }

    override fun onStop() {
        super.onStop()
        backgroundedAtMillis = System.currentTimeMillis()
        viewModel.syncRunningTimersToTickets()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleIncomingShareIntent(intent, this)
        viewModel.handleNotificationIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        isAppLockedState.value = AppSecurityManager.loadConfig(this).isLockEnabled

        // Schedule daily automatic JSON backup per user request
        BackupManager.scheduleDailyBackup(applicationContext)

        // Handle incoming share from WhatsApp Business or other apps
        viewModel.handleIncomingShareIntent(intent, this)
        viewModel.handleNotificationIntent(intent)

        setContent {
            BelottoTechTheme {
                val context = LocalContext.current
                val securityConfig by AppSecurityManager.configFlow(context)
                    .collectAsStateWithLifecycle(initialValue = AppSecurityManager.loadConfig(context))
                val isAppLocked by isAppLockedState

                if (securityConfig.isLockEnabled && isAppLocked) {
                    AppLockScreen(
                        securityConfig = securityConfig,
                        onUnlocked = { isAppLockedState.value = false }
                    )
                    return@BelottoTechTheme
                }

                // Request POST_NOTIFICATIONS permission on Android 13+
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val permissionLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission()
                    ) { _ -> }

                    LaunchedEffect(Unit) {
                        if (ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                val tickets by viewModel.tickets.collectAsStateWithLifecycle()
                val clients by viewModel.clients.collectAsStateWithLifecycle()
                val quotes by viewModel.quotes.collectAsStateWithLifecycle()
                val companyProfile by viewModel.companyProfile.collectAsStateWithLifecycle()
                val notifications by viewModel.notifications.collectAsStateWithLifecycle()
                val contracts by viewModel.contracts.collectAsStateWithLifecycle()
                val contractInvoices by viewModel.contractInvoices.collectAsStateWithLifecycle()
                val sales by viewModel.sales.collectAsStateWithLifecycle()
                val timerState by viewModel.timerState.collectAsStateWithLifecycle()
                val timersMap by viewModel.timersMap.collectAsStateWithLifecycle()
                val pendingSharedDraft by viewModel.pendingSharedTicketDraft.collectAsStateWithLifecycle()
                val pendingAutoSendInvoiceId by viewModel.pendingAutoSendInvoiceId.collectAsStateWithLifecycle()
                val pendingOverdueAlertInvoiceId by viewModel.pendingOverdueAlertInvoiceId.collectAsStateWithLifecycle()
                val pendingSaleReminderId by viewModel.pendingSaleReminderId.collectAsStateWithLifecycle()

                var currentTab by remember { mutableStateOf(AppTab.DASHBOARD) }
                var financialInitialSubTab by remember { mutableStateOf(FinancialSubTab.RECEBIMENTOS) }
                var selectedTicketId by remember { mutableStateOf<Long?>(null) }
                var invoiceTicketId by remember { mutableStateOf<Long?>(null) }
                var editingTicket by remember { mutableStateOf<Ticket?>(null) }
                var showTicketDialog by remember { mutableStateOf(false) }
                var showNotificationsDialog by remember { mutableStateOf(false) }
                var openNewQuoteSignal by remember { mutableIntStateOf(0) }
                var mainReceiptDialogInvoice by remember { mutableStateOf<com.example.data.model.ContractInvoice?>(null) }

                LaunchedEffect(pendingSharedDraft) {
                    if (pendingSharedDraft != null) {
                        editingTicket = null
                        selectedTicketId = null
                        invoiceTicketId = null
                        currentTab = AppTab.DASHBOARD
                        showTicketDialog = true
                    }
                }

                LaunchedEffect(pendingSaleReminderId) {
                    if (pendingSaleReminderId != null) {
                        selectedTicketId = null
                        invoiceTicketId = null
                        financialInitialSubTab = FinancialSubTab.VENDAS
                        currentTab = AppTab.FINANCIAL
                    }
                }

                val unreadNotifsCount = notifications.count { !it.isRead }

                val selectedTicket = tickets.firstOrNull { it.id == selectedTicketId }
                val invoiceTicket = tickets.firstOrNull { it.id == invoiceTicketId }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    bottomBar = {
                        if (selectedTicket == null && invoiceTicket == null) {
                            NavigationBar(
                                containerColor = Color.White,
                                tonalElevation = 8.dp
                            ) {
                                AppTab.values().forEach { tab ->
                                    NavigationBarItem(
                                        selected = currentTab == tab,
                                        onClick = { currentTab = tab },
                                        icon = { Icon(tab.icon, contentDescription = tab.title) },
                                        label = {
                                            Text(
                                                text = tab.title,
                                                fontSize = 9.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                fontWeight = if (currentTab == tab) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = BelottoBluePrimary,
                                            selectedTextColor = BelottoBluePrimary,
                                            indicatorColor = Color(0xFFE0F2FE)
                                        )
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        val resolveLinkedQuote: (com.example.data.model.Ticket) -> com.example.data.model.Quote? = { t ->
                            quotes.firstOrNull { q ->
                                q.convertedTicketId == t.id ||
                                    (!t.sourceQuoteNumber.isNullOrBlank() && q.quoteNumber == t.sourceQuoteNumber) ||
                                    (!q.convertedTicketNumber.isNullOrBlank() && q.convertedTicketNumber == t.ticketNumber)
                            }
                        }

                        when {
                            invoiceTicket != null -> {
                                val linked = resolveLinkedQuote(invoiceTicket)
                                val enrichedInvoiceTicket = if (invoiceTicket.quoteItems.isEmpty() && linked != null && linked.items.isNotEmpty()) {
                                    invoiceTicket.copy(
                                        sourceQuoteNumber = invoiceTicket.sourceQuoteNumber ?: linked.quoteNumber,
                                        quoteItems = linked.items,
                                        quoteDiscount = linked.discount
                                    )
                                } else {
                                    invoiceTicket
                                }
                                val invoiceClient = clients.firstOrNull { c ->
                                    (enrichedInvoiceTicket.clientId > 0L && c.id == enrichedInvoiceTicket.clientId) ||
                                        c.name.equals(enrichedInvoiceTicket.clientName, ignoreCase = true)
                                }
                                InvoiceScreen(
                                    ticket = enrichedInvoiceTicket,
                                    companyProfile = companyProfile,
                                    client = invoiceClient,
                                    sales = sales,
                                    clients = clients,
                                    onBack = { invoiceTicketId = null },
                                    onMarkPaid = {
                                        viewModel.updateTicket(
                                            enrichedInvoiceTicket.copy(
                                                isPaid = true,
                                                paidAt = System.currentTimeMillis()
                                            )
                                        )
                                    },
                                    onUpdateTicket = { updated ->
                                        viewModel.updateTicket(updated)
                                    }
                                )
                            }
                            selectedTicket != null -> {
                                TicketDetailScreen(
                                    ticket = selectedTicket,
                                    companyProfile = companyProfile,
                                    viewModel = viewModel,
                                    timerState = timerState,
                                    timersMap = timersMap,
                                    onBack = { selectedTicketId = null },
                                    onEditTicket = {
                                        editingTicket = it
                                        showTicketDialog = true
                                    },
                                    onOpenInvoice = {
                                        invoiceTicketId = it.id
                                    }
                                )
                            }
                            else -> {
                                when (currentTab) {
                                    AppTab.DASHBOARD -> DashboardScreen(
                                        tickets = tickets,
                                        timerState = timerState,
                                        timersMap = timersMap,
                                        viewModel = viewModel,
                                        unreadNotifsCount = unreadNotifsCount,
                                        onOpenNotifications = {
                                            viewModel.markAllNotificationsRead()
                                            showNotificationsDialog = true
                                        },
                                        onOpenTicketDetail = { ticket ->
                                            selectedTicketId = ticket.id
                                        },
                                        onCreateTicketClick = {
                                            editingTicket = null
                                            showTicketDialog = true
                                        },
                                        onCreateQuoteClick = {
                                            currentTab = AppTab.QUOTES
                                            openNewQuoteSignal++
                                        },
                                        onOpenSalesClick = {
                                            financialInitialSubTab = FinancialSubTab.VENDAS
                                            currentTab = AppTab.FINANCIAL
                                        }
                                    )
                                    AppTab.FINANCIAL -> FinancialScreen(
                                        tickets = tickets,
                                        contractInvoices = contractInvoices,
                                        sales = sales,
                                        clients = clients,
                                        companyProfile = companyProfile,
                                        nextSaleNumber = viewModel.getNextSaleNumber(),
                                        initialSubTab = financialInitialSubTab,
                                        externalOpenSaleId = pendingSaleReminderId,
                                        onConsumeExternalSaleId = { viewModel.dismissSaleNotificationPrompt() },
                                        onSaveSale = { viewModel.saveSale(it) },
                                        onDeleteSale = { viewModel.deleteSale(it) },
                                        onToggleSaleCashPaid = { s, paid -> viewModel.toggleSaleCashPaid(s, paid) },
                                        onToggleSaleDownPaymentPaid = { s, paid -> viewModel.toggleSaleDownPaymentPaid(s, paid) },
                                        onToggleSaleInstallmentPaid = { s, inst, paid ->
                                            viewModel.toggleSaleInstallmentPaid(s, inst.id, paid)
                                        },
                                        onUpdateReceivedPaymentDate = { entryId, newPaidAtMillis ->
                                            viewModel.updateReceivedPaymentDate(entryId, newPaidAtMillis)
                                        }
                                    )
                                    AppTab.QUOTES -> QuotesScreen(
                                        quotes = quotes,
                                        clients = clients,
                                        companyProfile = companyProfile,
                                        nextQuoteNumber = viewModel.getNextQuoteNumber(),
                                        nextTicketNumber = viewModel.getNextTicketNumber(),
                                        nextSaleNumber = viewModel.getNextSaleNumber(),
                                        externalOpenNewQuoteSignal = openNewQuoteSignal,
                                        onSaveQuote = { viewModel.saveQuote(it) },
                                        onDeleteQuote = { viewModel.deleteQuote(it) },
                                        onUpdateQuoteStatus = { quote, status ->
                                            viewModel.updateQuoteStatus(quote, status)
                                        },
                                        onConfirmQuoteToTicket = { quote, transferFee, startTimer ->
                                            viewModel.confirmQuoteAndCreateTicket(
                                                quote = quote,
                                                transferTotalAsFixedFee = transferFee,
                                                startTimerImmediately = startTimer
                                            ) { approvedQuote, createdTicket ->
                                                Toast.makeText(
                                                    context,
                                                    "Orçamento ${approvedQuote.quoteNumber} confirmado! Chamado ${createdTicket.ticketNumber} aberto.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                                selectedTicketId = createdTicket.id
                                            }
                                        },
                                        onConfirmQuoteToSale = { quote, options ->
                                            viewModel.confirmQuoteAndCreateSale(
                                                quote = quote,
                                                paymentType = options.paymentType,
                                                paymentMethod = options.paymentMethod,
                                                isCashPaid = options.isCashPaid,
                                                downPayment = options.downPayment,
                                                downPaymentPaid = options.downPaymentPaid,
                                                installmentCount = options.installmentCount,
                                                firstDueDate = options.firstDueDate,
                                                remindersEnabled = options.remindersEnabled,
                                                reminderLeadDays = options.reminderLeadDays
                                            ) { approvedQuote, createdSale ->
                                                Toast.makeText(
                                                    context,
                                                    "Orçamento ${approvedQuote.quoteNumber} aprovado! Venda ${createdSale.saleNumber} registrada.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                                viewModel.openSaleInFinancial(createdSale.id)
                                            }
                                        },
                                        onOpenConvertedTicket = { ticketId ->
                                            if (tickets.any { it.id == ticketId }) {
                                                selectedTicketId = ticketId
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    "O chamado vinculado não foi encontrado.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                        onOpenConvertedSale = { saleId ->
                                            if (sales.any { it.id == saleId }) {
                                                viewModel.openSaleInFinancial(saleId)
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    "A venda vinculada não foi encontrada.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    )
                                    AppTab.REPORTS -> ReportsScreen(
                                        tickets = tickets,
                                        clients = clients,
                                        companyProfile = companyProfile
                                    )
                                    AppTab.CLIENTS -> ClientsScreen(
                                        clients = clients,
                                        onSaveClient = { viewModel.saveClient(it) },
                                        onDeleteClient = { viewModel.deleteClient(it) },
                                        tickets = tickets,
                                        sales = sales,
                                        contracts = contracts,
                                        contractInvoices = contractInvoices,
                                        companyProfile = companyProfile,
                                        nextContractNumber = viewModel.getNextContractNumber(),
                                        onSaveContract = { viewModel.saveContract(it) },
                                        onDeleteContract = { viewModel.deleteContract(it) },
                                        onGenerateContractInvoice = { contract, advanceCycle, customAmount, customRef, customDueDate, includedSales, onGenerated ->
                                            viewModel.generateInvoiceForContract(
                                                contract = contract,
                                                advanceCycle = advanceCycle,
                                                customAmount = customAmount,
                                                customReferenceLabel = customRef,
                                                customDueDate = customDueDate,
                                                includedSales = includedSales,
                                                onGenerated = onGenerated
                                            )
                                        },
                                        onToggleContractInvoicePaid = { inv, paid, onUpdated ->
                                            viewModel.markContractInvoicePaid(inv, paid, onUpdated = onUpdated)
                                        },
                                        onContractInvoiceSent = { inv ->
                                            viewModel.markContractInvoiceSent(inv)
                                        },
                                        onUpdateContractInvoiceEmails = { inv, emails ->
                                            viewModel.updateContractInvoiceEmails(inv, emails)
                                        },
                                        onUpdateContractInvoiceAttachments = { inv, attachments ->
                                            viewModel.updateContractInvoiceAttachments(inv, attachments)
                                        },
                                        onUpdateContractInvoiceIncludedSales = { inv, includedSales ->
                                            viewModel.updateContractInvoiceIncludedSales(inv, includedSales)
                                        },
                                        onSaveContractInvoice = { inv, onSaved ->
                                            viewModel.saveContractInvoice(inv, onSaved)
                                        },
                                        onDeleteContractInvoice = { viewModel.deleteContractInvoice(it) },
                                        onProcessDueContractInvoices = { viewModel.processDueContractInvoices() }
                                    )
                                    AppTab.SETTINGS -> SettingsScreen(
                                        companyProfile = companyProfile,
                                        viewModel = viewModel,
                                        onSaveProfile = { viewModel.updateCompanyProfile(it) },
                                        onLockNow = { isAppLockedState.value = true }
                                    )
                                }
                            }
                        }
                    }
                }

                // Ticket Creation / Editing Dialog
                if (showTicketDialog) {
                    val linkedQuoteForEditing = editingTicket?.let { et ->
                        quotes.firstOrNull { q ->
                            q.convertedTicketId == et.id ||
                                (!et.sourceQuoteNumber.isNullOrBlank() && q.quoteNumber == et.sourceQuoteNumber) ||
                                (!q.convertedTicketNumber.isNullOrBlank() && q.convertedTicketNumber == et.ticketNumber)
                        }
                    }
                    TicketEditDialog(
                        ticket = editingTicket,
                        clients = clients,
                        tickets = tickets,
                        defaultHourlyRate = companyProfile.defaultHourlyRate,
                        nextTicketNumber = viewModel.getNextTicketNumber(),
                        initialDraft = if (editingTicket == null) pendingSharedDraft else null,
                        linkedQuote = linkedQuoteForEditing,
                        onDismiss = {
                            showTicketDialog = false
                            viewModel.clearPendingSharedTicketDraft()
                        },
                        onSave = { ticketToSave, startTimerImmediately ->
                            viewModel.saveTicket(ticketToSave, startTimerImmediately) { saved ->
                                showTicketDialog = false
                                viewModel.clearPendingSharedTicketDraft()
                                // If starting timer immediately or creating, open the detail screen
                                if (startTimerImmediately) {
                                    selectedTicketId = saved.id
                                }
                            }
                        }
                    )
                }

                // In-App Notifications Dialog
                if (showNotificationsDialog) {
                    NotificationsDialog(
                        notifications = notifications,
                        onDismiss = { showNotificationsDialog = false },
                        onClearAll = {
                            viewModel.clearAllNotifications()
                            showNotificationsDialog = false
                        }
                    )
                }

                // Auto-Generated Contract Invoice Send Dialog (created 5 days before due date)
                val autoSendInvoice = pendingAutoSendInvoiceId?.let { id ->
                    contractInvoices.firstOrNull { it.id == id }
                }
                if (autoSendInvoice != null) {
                    ContractInvoiceSendDialog(
                        invoice = autoSendInvoice,
                        clients = clients,
                        tickets = tickets,
                        sales = sales,
                        companyProfile = companyProfile,
                        onInvoiceSent = { inv -> viewModel.markContractInvoiceSent(inv) },
                        onUpdateInvoiceEmails = { inv, emails ->
                            viewModel.updateContractInvoiceEmails(inv, emails)
                        },
                        onUpdateInvoiceAttachments = { inv, attachments ->
                            viewModel.updateContractInvoiceAttachments(inv, attachments)
                        },
                        onUpdateInvoiceIncludedSales = { inv, includedSales ->
                            viewModel.updateContractInvoiceIncludedSales(inv, includedSales)
                        },
                        onDismiss = { viewModel.dismissAutoSendPrompt() }
                    )
                }

                // 10+ Days Overdue Contract Invoice Alert Dialog (never sends to client unless technician confirms)
                val overdueAlertInvoice = pendingOverdueAlertInvoiceId?.let { id ->
                    contractInvoices.firstOrNull { it.id == id && !it.isPaid }
                }
                if (overdueAlertInvoice != null) {
                    com.example.ui.screens.ContractOverdueAlertDialog(
                        invoice = overdueAlertInvoice,
                        clients = clients,
                        companyProfile = companyProfile,
                        onNoticeSent = { inv -> viewModel.markContractInvoiceSent(inv) },
                        onMarkPaid = { inv ->
                            viewModel.dismissOverdueAlertPrompt()
                            viewModel.markContractInvoicePaid(inv, true) { updatedInv ->
                                mainReceiptDialogInvoice = updatedInv
                            }
                        },
                        onUpdateInvoiceEmails = { inv, emails ->
                            viewModel.updateContractInvoiceEmails(inv, emails)
                        },
                        onDismiss = { viewModel.dismissOverdueAlertPrompt() }
                    )
                }

                mainReceiptDialogInvoice?.let { rInv ->
                    val latestReceiptInv = contractInvoices.firstOrNull { it.id == rInv.id } ?: rInv
                    com.example.ui.screens.ContractReceiptShareDialog(
                        invoice = latestReceiptInv,
                        clients = clients,
                        companyProfile = companyProfile,
                        onUpdateInvoiceEmails = { inv, emails ->
                            viewModel.updateContractInvoiceEmails(inv, emails)
                        },
                        onUpdateInvoicePaidDate = { inv, pickedMillis ->
                            viewModel.saveContractInvoice(inv.copy(isPaid = true, paidAt = pickedMillis)) { updatedInv ->
                                mainReceiptDialogInvoice = updatedInv
                            }
                        },
                        onDismiss = { mainReceiptDialogInvoice = null }
                    )
                }
            }
        }
    }
}
