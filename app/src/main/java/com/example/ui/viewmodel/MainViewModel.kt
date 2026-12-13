package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.*
import com.example.data.repository.AppNotification
import com.example.data.repository.TechDeskRepository
import com.example.util.ActiveTimerState
import com.example.util.BackupManager
import com.example.util.DriveAuthOutcome
import com.example.util.DriveBackupStatus
import com.example.util.DriveUploadOutcome
import com.example.util.GoogleDriveBackupHelper
import com.example.util.NotificationHelper
import com.example.util.ShareIntentHelper
import com.example.util.SharedTicketDraft
import com.example.util.TimerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TechDeskRepository(application)

    val tickets: StateFlow<List<Ticket>> = repository.tickets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val clients: StateFlow<List<Client>> = repository.clients
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val quotes: StateFlow<List<Quote>> = repository.quotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val companyProfile: StateFlow<CompanyProfile> = repository.companyProfile
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CompanyProfile())

    val notifications: StateFlow<List<AppNotification>> = repository.notifications
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val contracts: StateFlow<List<ClientContract>> = repository.contracts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val contractInvoices: StateFlow<List<ContractInvoice>> = repository.contractInvoices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sales: StateFlow<List<Sale>> = repository.sales
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val timerState: StateFlow<ActiveTimerState> = TimerService.timerState
    val timersMap: StateFlow<Map<Long, ActiveTimerState>> = TimerService.timersMap

    private val _pendingSharedTicketDraft = MutableStateFlow<SharedTicketDraft?>(null)
    val pendingSharedTicketDraft: StateFlow<SharedTicketDraft?> = _pendingSharedTicketDraft.asStateFlow()

    private val _pendingAutoSendInvoiceId = MutableStateFlow<Long?>(null)
    val pendingAutoSendInvoiceId: StateFlow<Long?> = _pendingAutoSendInvoiceId.asStateFlow()

    private val _pendingOverdueAlertInvoiceId = MutableStateFlow<Long?>(null)
    val pendingOverdueAlertInvoiceId: StateFlow<Long?> = _pendingOverdueAlertInvoiceId.asStateFlow()

    private val _pendingSaleReminderId = MutableStateFlow<Long?>(null)
    val pendingSaleReminderId: StateFlow<Long?> = _pendingSaleReminderId.asStateFlow()

    private val _driveBackupStatus = MutableStateFlow(GoogleDriveBackupHelper.getStatus(application))
    val driveBackupStatus: StateFlow<DriveBackupStatus> = _driveBackupStatus.asStateFlow()

    init {
        TimerService.restoreIfRunning(getApplication())
        processDueContractInvoices()
        processDueSaleReminders()
    }

    fun handleNotificationIntent(intent: Intent?) {
        if (intent == null) return
        val invoiceId = intent.getLongExtra(NotificationHelper.EXTRA_CONTRACT_INVOICE_ID, -1L)
        if (invoiceId > 0L) {
            intent.removeExtra(NotificationHelper.EXTRA_CONTRACT_INVOICE_ID)
            _pendingAutoSendInvoiceId.value = invoiceId
        }
        val overdueId = intent.getLongExtra(NotificationHelper.EXTRA_OVERDUE_CONTRACT_INVOICE_ID, -1L)
        if (overdueId > 0L) {
            intent.removeExtra(NotificationHelper.EXTRA_OVERDUE_CONTRACT_INVOICE_ID)
            _pendingOverdueAlertInvoiceId.value = overdueId
        }
        val saleId = intent.getLongExtra(NotificationHelper.EXTRA_SALE_ID, -1L)
        if (saleId > 0L) {
            intent.removeExtra(NotificationHelper.EXTRA_SALE_ID)
            _pendingSaleReminderId.value = saleId
        }
    }

    fun dismissAutoSendPrompt() {
        _pendingAutoSendInvoiceId.value = null
    }

    fun dismissOverdueAlertPrompt() {
        _pendingOverdueAlertInvoiceId.value = null
    }

    fun dismissSaleNotificationPrompt() {
        _pendingSaleReminderId.value = null
    }

    fun openSaleInFinancial(saleId: Long) {
        _pendingSaleReminderId.value = saleId
    }

    fun handleIncomingShareIntent(
        intent: Intent?,
        uiContext: android.content.Context = getApplication()
    ) {
        if (!ShareIntentHelper.isShareIntent(intent)) return
        val nonNullIntent = intent ?: return
        val payload = ShareIntentHelper.extractPayloadAndMarkHandled(nonNullIntent, uiContext)

        viewModelScope.launch {
            val streamsResult = withContext(Dispatchers.IO) {
                ShareIntentHelper.processSharedStreams(uiContext, payload.streamUris)
            }
            val combinedText = listOf(payload.rawText, streamsResult.extraText)
                .filter { it.isNotBlank() }
                .joinToString("\n\n")

            if (combinedText.isBlank() && payload.subject.isBlank() && streamsResult.photoPaths.isEmpty()) {
                return@launch
            }
            val draft = ShareIntentHelper.buildDraft(
                rawText = combinedText,
                subject = payload.subject,
                photoPaths = streamsResult.photoPaths,
                clients = repository.clients.value
            )
            _pendingSharedTicketDraft.value = draft
        }
    }

    fun clearPendingSharedTicketDraft() {
        _pendingSharedTicketDraft.value = null
    }

    fun syncRunningTimersToTickets() {
        TimerService.restoreIfRunning(getApplication())
        val activeMap = timersMap.value
        if (activeMap.isEmpty()) return
        viewModelScope.launch {
            val currentTickets = repository.tickets.value
            activeMap.forEach { (ticketId, timer) ->
                val ticket = currentTickets.firstOrNull { it.id == ticketId }
                if (ticket != null && timer.seconds > ticket.workedSeconds) {
                    repository.saveTicket(ticket.copy(workedSeconds = timer.seconds))
                }
            }
        }
    }

    fun saveTicket(ticket: Ticket, startTimerImmediately: Boolean = false, onSaved: ((Ticket) -> Unit)? = null) {
        viewModelScope.launch {
            val toSave = if (startTimerImmediately && ticket.status == TicketStatus.ABERTO) {
                ticket.copy(
                    status = TicketStatus.EM_ATENDIMENTO,
                    startedAt = ticket.startedAt ?: System.currentTimeMillis()
                )
            } else {
                ticket
            }

            val isNew = ticket.id == 0L
            val saved = repository.saveTicket(toSave)
            
            if (isNew) {
                repository.addNotification(
                    title = "Novo Chamado Aberto",
                    message = "${saved.ticketNumber}: ${saved.title} (${saved.clientName})"
                )
                NotificationHelper.sendNotification(
                    context = getApplication(),
                    title = "Novo Chamado: ${saved.ticketNumber}",
                    message = "${saved.clientName} • ${saved.title}"
                )
            }

            if (startTimerImmediately) {
                TimerService.startTimer(
                    context = getApplication(),
                    ticketId = saved.id,
                    ticketNumber = saved.ticketNumber,
                    clientName = saved.clientName,
                    initialSeconds = saved.workedSeconds
                )
                repository.addNotification(
                    title = "Atendimento Iniciado",
                    message = "Cronômetro ativado para o chamado ${saved.ticketNumber} (${saved.clientName})."
                )
            }
            onSaved?.invoke(saved)
        }
    }

    fun deleteTicket(ticketId: Long) {
        viewModelScope.launch {
            val target = tickets.value.firstOrNull { it.id == ticketId }
            // Stop timer if tracking this ticket
            TimerService.stopTimer(getApplication(), ticketId)
            repository.deleteTicket(ticketId)
            if (target != null) {
                repository.addNotification(
                    title = "Chamado Apagado",
                    message = "O chamado ${target.ticketNumber} foi excluído do sistema."
                )
                NotificationHelper.sendNotification(
                    context = getApplication(),
                    title = "Chamado Apagado",
                    message = "O chamado ${target.ticketNumber} (${target.title}) foi excluído."
                )
            }
        }
    }

    fun startTimerForTicket(ticket: Ticket) {
        val updated = if (ticket.status == TicketStatus.ABERTO) {
            ticket.copy(
                status = TicketStatus.EM_ATENDIMENTO,
                startedAt = ticket.startedAt ?: System.currentTimeMillis()
            )
        } else {
            ticket
        }

        viewModelScope.launch {
            val saved = repository.saveTicket(updated)
            TimerService.startTimer(
                context = getApplication(),
                ticketId = saved.id,
                ticketNumber = saved.ticketNumber,
                clientName = saved.clientName,
                initialSeconds = saved.workedSeconds
            )
            repository.addNotification(
                title = "Cronômetro Ativado",
                message = "Em atendimento: ${saved.ticketNumber} (${saved.clientName})"
            )
            NotificationHelper.sendNotification(
                context = getApplication(),
                title = "Atendimento em Andamento",
                message = "${saved.ticketNumber} • ${saved.clientName}"
            )
        }
    }

    fun pauseTimerForTicket(ticketId: Long) {
        val currentSeconds = timersMap.value[ticketId]?.seconds ?: tickets.value.firstOrNull { it.id == ticketId }?.workedSeconds ?: return
        TimerService.pauseTimer(getApplication(), ticketId)
        viewModelScope.launch {
            val currentTicket = tickets.value.firstOrNull { it.id == ticketId }
            if (currentTicket != null) {
                repository.saveTicket(currentTicket.copy(workedSeconds = currentSeconds))
            }
        }
    }

    fun stopTimerForTicket(ticketId: Long) {
        val currentSeconds = timersMap.value[ticketId]?.seconds ?: tickets.value.firstOrNull { it.id == ticketId }?.workedSeconds ?: return
        TimerService.stopTimer(getApplication(), ticketId)
        viewModelScope.launch {
            val currentTicket = tickets.value.firstOrNull { it.id == ticketId }
            if (currentTicket != null) {
                val saved = repository.saveTicket(currentTicket.copy(workedSeconds = currentSeconds))
                repository.addNotification(
                    title = "Atendimento Salvo",
                    message = "Tempo registrado no chamado ${saved.ticketNumber}: ${saved.formattedDuration}"
                )
            }
        }
    }

    fun pauseTimer() {
        val ticketId = timerState.value.ticketId ?: return
        pauseTimerForTicket(ticketId)
    }

    fun stopTimerAndSave() {
        val ticketId = timerState.value.ticketId ?: return
        stopTimerForTicket(ticketId)
    }

    fun updateTicketDuration(ticketId: Long, newSeconds: Long) {
        viewModelScope.launch {
            val currentTicket = tickets.value.firstOrNull { it.id == ticketId } ?: return@launch
            val safeSeconds = newSeconds.coerceAtLeast(0L)
            val updated = repository.saveTicket(currentTicket.copy(workedSeconds = safeSeconds))
            TimerService.updateTimerSeconds(getApplication(), ticketId, safeSeconds)
            repository.addNotification(
                title = "Tempo Atualizado Manualmente",
                message = "Chamado ${updated.ticketNumber}: ${updated.formattedDuration}"
            )
        }
    }

    fun completeTicket(ticket: Ticket) {
        viewModelScope.launch {
            val activeState = timersMap.value[ticket.id]
            val finalSeconds = activeState?.seconds ?: ticket.workedSeconds
            TimerService.stopTimer(getApplication(), ticket.id)

            val finalTicket = ticket.copy(
                status = TicketStatus.CONCLUIDO,
                completedAt = System.currentTimeMillis(),
                workedSeconds = finalSeconds
            )
            repository.saveTicket(finalTicket)
            repository.addNotification(
                title = "Chamado Concluído",
                message = "Chamado ${ticket.ticketNumber} finalizado com sucesso."
            )
            NotificationHelper.sendNotification(
                context = getApplication(),
                title = "Chamado Concluído: ${ticket.ticketNumber}",
                message = "Atendimento de ${ticket.clientName} finalizado com sucesso."
            )
        }
    }

    fun updateTicket(ticket: Ticket) {
        viewModelScope.launch {
            repository.saveTicket(ticket)
        }
    }

    fun getNextTicketNumber(): String = repository.getNextTicketNumber()

    fun saveClient(client: Client) {
        viewModelScope.launch {
            repository.saveClient(client)
        }
    }

    fun deleteClient(clientId: Long) {
        viewModelScope.launch {
            repository.deleteClient(clientId)
        }
    }

    fun getNextQuoteNumber(): String = repository.getNextQuoteNumber()

    fun saveQuote(quote: Quote, onSaved: ((Quote) -> Unit)? = null) {
        viewModelScope.launch {
            val isNew = quote.id == 0L
            val saved = repository.saveQuote(quote)
            if (isNew) {
                repository.addNotification(
                    title = "Novo Orçamento Criado",
                    message = "${saved.quoteNumber}: ${saved.title} (${saved.clientName})"
                )
            }
            onSaved?.invoke(saved)
        }
    }

    fun deleteQuote(quoteId: Long) {
        viewModelScope.launch {
            val target = quotes.value.firstOrNull { it.id == quoteId }
            repository.deleteQuote(quoteId)
            if (target != null) {
                repository.addNotification(
                    title = "Orçamento Apagado",
                    message = "O orçamento ${target.quoteNumber} foi excluído."
                )
            }
        }
    }

    fun updateQuoteStatus(quote: Quote, status: QuoteStatus) {
        viewModelScope.launch {
            repository.saveQuote(quote.copy(status = status))
        }
    }

    fun confirmQuoteAndCreateTicket(
        quote: Quote,
        transferTotalAsFixedFee: Boolean = true,
        startTimerImmediately: Boolean = false,
        onConverted: ((Quote, Ticket) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val (approvedQuote, savedTicket) = repository.convertQuoteToTicket(
                quote = quote,
                companyProfile = companyProfile.value,
                transferTotalAsFixedFee = transferTotalAsFixedFee,
                startTimerImmediately = startTimerImmediately
            )

            repository.addNotification(
                title = "Orçamento Aprovado • ${savedTicket.ticketNumber}",
                message = "Orçamento ${approvedQuote.quoteNumber} confirmado e convertido no chamado ${savedTicket.ticketNumber} (${savedTicket.clientName})."
            )
            NotificationHelper.sendNotification(
                context = getApplication(),
                title = "Chamado Aberto via Orçamento: ${savedTicket.ticketNumber}",
                message = "${savedTicket.clientName} • ${savedTicket.title}"
            )

            if (startTimerImmediately) {
                TimerService.startTimer(
                    context = getApplication(),
                    ticketId = savedTicket.id,
                    ticketNumber = savedTicket.ticketNumber,
                    clientName = savedTicket.clientName,
                    initialSeconds = savedTicket.workedSeconds
                )
            }

            onConverted?.invoke(approvedQuote, savedTicket)
        }
    }

    fun confirmQuoteAndCreateSale(
        quote: Quote,
        paymentType: SalePaymentType = SalePaymentType.A_VISTA,
        paymentMethod: SalePaymentMethod = SalePaymentMethod.PIX,
        isCashPaid: Boolean = false,
        downPayment: Double = 0.0,
        downPaymentPaid: Boolean = true,
        installmentCount: Int = 2,
        firstDueDate: Long = java.util.Calendar.getInstance().apply {
            add(java.util.Calendar.DAY_OF_MONTH, 30)
            set(java.util.Calendar.HOUR_OF_DAY, 9)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis,
        remindersEnabled: Boolean = true,
        reminderLeadDays: Int = SaleBillingHelper.DEFAULT_REMINDER_LEAD_DAYS,
        onConverted: ((Quote, Sale) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val (approvedQuote, savedSale) = repository.convertQuoteToSale(
                quote = quote,
                paymentType = paymentType,
                paymentMethod = paymentMethod,
                isCashPaid = isCashPaid,
                downPayment = downPayment,
                downPaymentPaid = downPaymentPaid,
                installmentCount = installmentCount,
                firstDueDate = firstDueDate,
                remindersEnabled = remindersEnabled,
                reminderLeadDays = reminderLeadDays
            )

            val currencyFmt = java.text.NumberFormat.getCurrencyInstance(java.util.Locale("pt", "BR"))
            repository.addNotification(
                title = "Orçamento Aprovado • ${savedSale.saleNumber}",
                message = "Orçamento ${approvedQuote.quoteNumber} convertido na venda ${savedSale.saleNumber} (${savedSale.clientName} • ${currencyFmt.format(savedSale.totalAmount)})."
            )
            NotificationHelper.sendNotification(
                context = getApplication(),
                title = "Venda Gerada via Orçamento: ${savedSale.saleNumber}",
                message = "${savedSale.clientName} • ${currencyFmt.format(savedSale.totalAmount)} (${savedSale.paymentSummaryLabel})",
                saleId = savedSale.id
            )

            if (savedSale.paymentType == SalePaymentType.PARCELADO && savedSale.remindersEnabled) {
                processDueSaleReminders()
            }

            onConverted?.invoke(approvedQuote, savedSale)
        }
    }

    fun updateCompanyProfile(profile: CompanyProfile) {
        viewModelScope.launch {
            repository.updateCompanyProfile(profile)
        }
    }

    fun getNextContractNumber(): String = repository.getNextContractNumber()

    fun processDueContractInvoices() {
        viewModelScope.launch {
            val generated = repository.processDueContractInvoices()
            val dateFmt = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("pt", "BR"))
            generated.forEach { invoice ->
                val dueFmt = dateFmt.format(java.util.Date(invoice.dueDate))
                repository.addNotification(
                    title = "Fatura Criada (5d antes) • ${invoice.invoiceNumber}",
                    message = "${invoice.clientName} (${invoice.referenceLabel}) • Venc. $dueFmt"
                )
                NotificationHelper.sendNotification(
                    context = getApplication(),
                    title = "Enviar Fatura ${invoice.invoiceNumber} • ${invoice.clientName}",
                    message = "Criada 5 dias antes do vencimento ($dueFmt). Toque para enviar.",
                    contractInvoiceId = invoice.id
                )
            }
            if (generated.isNotEmpty() && _pendingAutoSendInvoiceId.value == null) {
                _pendingAutoSendInvoiceId.value = generated.first().id
            }

            val newlyOverdue = repository.processOverdueContractInvoices()
            newlyOverdue.forEach { inv ->
                val dueFmt = dateFmt.format(java.util.Date(inv.dueDate))
                val daysLate = ContractBillingHelper.daysOverdue(inv.dueDate)
                repository.addNotification(
                    title = "Fatura Vencida (+${daysLate}d) • ${inv.invoiceNumber}",
                    message = "${inv.clientName} • Venc. $dueFmt em aberto. Toque para confirmar se deseja enviar aviso."
                )
                NotificationHelper.sendNotification(
                    context = getApplication(),
                    title = "Aviso de Vencido: ${inv.invoiceNumber} • ${inv.clientName}",
                    message = "Em aberto há $daysLate dia(s) (venc. $dueFmt). Nada foi enviado ao cliente — toque para confirmar.",
                    overdueContractInvoiceId = inv.id
                )
            }
            if (newlyOverdue.isNotEmpty() && _pendingOverdueAlertInvoiceId.value == null) {
                _pendingOverdueAlertInvoiceId.value = newlyOverdue.first().id
            }
        }
    }

    fun saveContract(contract: ClientContract, onSaved: ((ClientContract) -> Unit)? = null) {
        viewModelScope.launch {
            val isNew = contract.id == 0L
            val saved = repository.saveContract(contract)
            if (isNew) {
                repository.addNotification(
                    title = "Novo Contrato Fixo • ${saved.contractNumber}",
                    message = "${saved.clientName}: ${saved.title} (${saved.recurrenceSummary})"
                )
            }
            if (saved.status == ContractStatus.ATIVO && saved.autoGenerateInvoices) {
                val generated = repository.processDueContractInvoices()
                val dateFmt = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("pt", "BR"))
                generated.forEach { inv ->
                    val dueFmt = dateFmt.format(java.util.Date(inv.dueDate))
                    repository.addNotification(
                        title = "Fatura Criada (5d antes) • ${inv.invoiceNumber}",
                        message = "${inv.clientName} (${inv.referenceLabel}) • Venc. $dueFmt"
                    )
                    NotificationHelper.sendNotification(
                        context = getApplication(),
                        title = "Enviar Fatura ${inv.invoiceNumber} • ${inv.clientName}",
                        message = "Criada 5 dias antes do vencimento ($dueFmt). Toque para enviar.",
                        contractInvoiceId = inv.id
                    )
                }
                if (generated.isNotEmpty() && _pendingAutoSendInvoiceId.value == null) {
                    _pendingAutoSendInvoiceId.value = generated.first().id
                }
            }
            onSaved?.invoke(saved)
        }
    }

    fun deleteContract(contractId: Long) {
        viewModelScope.launch {
            val target = contracts.value.firstOrNull { it.id == contractId }
            repository.deleteContract(contractId)
            if (target != null) {
                repository.addNotification(
                    title = "Contrato Removido",
                    message = "O contrato ${target.contractNumber} (${target.clientName}) foi excluído."
                )
            }
        }
    }

    fun generateInvoiceForContract(
        contract: ClientContract,
        advanceCycle: Boolean = true,
        customAmount: Double? = null,
        customReferenceLabel: String? = null,
        customDueDate: Long? = null,
        includedSales: List<com.example.data.model.ContractInvoiceIncludedSale> = emptyList(),
        onGenerated: ((ContractInvoice) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val (_, invoice) = repository.generateInvoiceForContract(
                contract = contract,
                advanceCycle = advanceCycle,
                customAmount = customAmount,
                customReferenceLabel = customReferenceLabel,
                customDueDate = customDueDate,
                autoGenerated = false,
                includedSales = includedSales
            )
            repository.addNotification(
                title = "Fatura de Contrato Gerada • ${invoice.invoiceNumber}",
                message = "${invoice.clientName} • Ref. ${invoice.referenceLabel}"
            )
            onGenerated?.invoke(invoice)
        }
    }

    fun markContractInvoiceSent(invoice: ContractInvoice) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val updated = invoice.copy(sentToClientAt = now)
            repository.saveContractInvoice(updated)
            if (_pendingAutoSendInvoiceId.value == invoice.id) {
                val nextUnsent = repository.contractInvoices.value.firstOrNull {
                    it.id != invoice.id && it.autoGenerated && !it.isPaid && it.sentToClientAt == null
                }
                _pendingAutoSendInvoiceId.value = nextUnsent?.id
            }
        }
    }

    fun markContractInvoicePaid(
        invoice: ContractInvoice,
        paid: Boolean = true,
        paidAtMillis: Long? = null,
        onUpdated: ((ContractInvoice) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val updated = invoice.copy(
                isPaid = paid,
                paidAt = if (paid) (paidAtMillis ?: invoice.paidAt ?: System.currentTimeMillis()) else null
            )
            repository.saveContractInvoice(updated)
            if (paid) {
                if (_pendingAutoSendInvoiceId.value == invoice.id) {
                    _pendingAutoSendInvoiceId.value = null
                }
                if (_pendingOverdueAlertInvoiceId.value == invoice.id) {
                    _pendingOverdueAlertInvoiceId.value = null
                }
                repository.addNotification(
                    title = "Fatura de Contrato Paga",
                    message = "${updated.invoiceNumber} (${updated.clientName}) marcada como paga."
                )
            }
            onUpdated?.invoke(updated)
        }
    }

    fun updateReceivedPaymentDate(entryId: String, newPaidAtMillis: Long) {
        viewModelScope.launch {
            repository.updateReceivedPaymentDate(entryId, newPaidAtMillis)
        }
    }

    fun updateContractInvoiceEmails(invoice: ContractInvoice, emails: List<String>) {
        viewModelScope.launch {
            val joined = com.example.data.model.ContractBillingHelper.joinEmailList(emails)
            repository.saveContractInvoice(invoice.copy(clientEmail = joined))
            val linkedContract = repository.contracts.value.firstOrNull { it.id == invoice.contractId }
            if (linkedContract != null && linkedContract.clientEmail != joined) {
                repository.saveContract(linkedContract.copy(clientEmail = joined))
            }
        }
    }

    fun updateContractInvoiceAttachments(
        invoice: ContractInvoice,
        attachments: List<InvoiceAttachment>
    ) {
        viewModelScope.launch {
            repository.saveContractInvoice(invoice.copy(fiscalNoteAttachments = attachments))
        }
    }

    fun updateContractInvoiceIncludedSales(
        invoice: ContractInvoice,
        includedSales: List<com.example.data.model.ContractInvoiceIncludedSale>,
        onUpdated: ((ContractInvoice) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val updated = repository.updateContractInvoiceIncludedSales(
                invoiceId = invoice.id,
                includedSales = includedSales,
                contractBaseAmountOverride = invoice.contractBaseAmount
            )
            if (updated != null) {
                onUpdated?.invoke(updated)
            }
        }
    }

    fun saveContractInvoice(
        invoice: ContractInvoice,
        onSaved: ((ContractInvoice) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val saved = repository.saveContractInvoice(invoice)
            if (saved.isPaid) {
                if (_pendingAutoSendInvoiceId.value == saved.id) {
                    _pendingAutoSendInvoiceId.value = null
                }
                if (_pendingOverdueAlertInvoiceId.value == saved.id) {
                    _pendingOverdueAlertInvoiceId.value = null
                }
            }
            onSaved?.invoke(saved)
        }
    }

    fun deleteContractInvoice(invoiceId: Long) {
        viewModelScope.launch {
            if (_pendingAutoSendInvoiceId.value == invoiceId) {
                _pendingAutoSendInvoiceId.value = null
            }
            repository.deleteContractInvoice(invoiceId)
        }
    }

    fun getNextSaleNumber(): String = repository.getNextSaleNumber()

    fun saveSale(sale: Sale, onSaved: ((Sale) -> Unit)? = null) {
        viewModelScope.launch {
            val isNew = sale.id == 0L
            val saved = repository.saveSale(sale)
            if (isNew) {
                val currencyFmt = java.text.NumberFormat.getCurrencyInstance(java.util.Locale("pt", "BR"))
                val summary = if (saved.paymentType == SalePaymentType.PARCELADO && saved.remindersEnabled) {
                    "${saved.clientName} • ${saved.installments.size}x (${currencyFmt.format(saved.totalAmount)}). Lembretes de cobrança ativados."
                } else {
                    "${saved.clientName} • ${currencyFmt.format(saved.totalAmount)} (${saved.paymentSummaryLabel})."
                }
                repository.addNotification(
                    title = "Nova Venda Registrada • ${saved.saleNumber}",
                    message = summary
                )
            }
            if (saved.paymentType == SalePaymentType.PARCELADO && saved.remindersEnabled) {
                processDueSaleReminders()
            }
            onSaved?.invoke(saved)
        }
    }

    fun deleteSale(saleId: Long) {
        viewModelScope.launch {
            val target = sales.value.firstOrNull { it.id == saleId }
            if (_pendingSaleReminderId.value == saleId) {
                _pendingSaleReminderId.value = null
            }
            repository.deleteSale(saleId)
            if (target != null) {
                repository.addNotification(
                    title = "Venda Removida",
                    message = "A venda ${target.saleNumber} (${target.clientName}) foi excluída."
                )
            }
        }
    }

    fun toggleSaleCashPaid(sale: Sale, paid: Boolean, onUpdated: ((Sale) -> Unit)? = null) {
        viewModelScope.launch {
            val updated = repository.toggleSaleCashPaid(sale, paid)
            if (paid) {
                repository.addNotification(
                    title = "Venda Recebida • ${updated.saleNumber}",
                    message = "${updated.clientName} quitou a venda à vista."
                )
            }
            onUpdated?.invoke(updated)
        }
    }

    fun toggleSaleDownPaymentPaid(sale: Sale, paid: Boolean, onUpdated: ((Sale) -> Unit)? = null) {
        viewModelScope.launch {
            val updated = repository.toggleSaleDownPaymentPaid(sale, paid)
            onUpdated?.invoke(updated)
        }
    }

    fun toggleSaleInstallmentPaid(
        sale: Sale,
        installmentId: Long,
        paid: Boolean,
        paymentMethodLabel: String = sale.paymentMethod.label,
        onUpdated: ((Sale) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val updated = repository.toggleSaleInstallmentPaid(sale, installmentId, paid, paymentMethodLabel)
            if (paid) {
                val paidInst = updated.installments.firstOrNull { it.id == installmentId }
                val currencyFmt = java.text.NumberFormat.getCurrencyInstance(java.util.Locale("pt", "BR"))
                repository.addNotification(
                    title = "Parcela Recebida • ${updated.saleNumber}",
                    message = "${updated.clientName} • Parcela ${paidInst?.number ?: ""}/${paidInst?.totalInstallments ?: ""} (${currencyFmt.format(paidInst?.amount ?: 0.0)}) paga."
                )
            }
            onUpdated?.invoke(updated)
        }
    }

    fun processDueSaleReminders() {
        viewModelScope.launch {
            val reminders = repository.processDueSaleReminders()
            val dateFmt = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("pt", "BR"))
            val currencyFmt = java.text.NumberFormat.getCurrencyInstance(java.util.Locale("pt", "BR"))
            reminders.forEach { reminder ->
                val dueFmt = dateFmt.format(java.util.Date(reminder.installment.dueDate))
                val amountFmt = currencyFmt.format(reminder.installment.amount)
                val prefix = when (reminder.kind) {
                    InstallmentReminderKind.OVERDUE ->
                        "Parcela Vencida (${kotlin.math.abs(reminder.daysDelta)}d)"
                    InstallmentReminderKind.DUE_TODAY ->
                        "Parcela Vence Hoje"
                    InstallmentReminderKind.DUE_SOON ->
                        "Lembrete de Cobrança (${reminder.daysDelta}d)"
                    else -> "Lembrete de Cobrança"
                }
                val title = "$prefix • ${reminder.sale.saleNumber} (${reminder.installment.number}/${reminder.installment.totalInstallments})"
                val message = "${reminder.sale.clientName} • $amountFmt • Venc. $dueFmt"
                repository.addNotification(title = title, message = message)
                NotificationHelper.sendNotification(
                    context = getApplication(),
                    title = title,
                    message = message,
                    saleId = reminder.sale.id
                )
            }
        }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            repository.markAllNotificationsRead()
        }
    }

    fun clearAllNotifications() {
        viewModelScope.launch {
            repository.clearAllNotifications()
        }
    }

    fun refreshDriveBackupStatus() {
        _driveBackupStatus.value = GoogleDriveBackupHelper.getStatus(getApplication())
    }

    fun setDriveBackupEnabled(enabled: Boolean) {
        GoogleDriveBackupHelper.setDriveEnabled(getApplication(), enabled)
        refreshDriveBackupStatus()
    }

    fun disconnectGoogleDrive() {
        GoogleDriveBackupHelper.disconnect(getApplication())
        refreshDriveBackupStatus()
    }

    fun connectGoogleDrive(
        uiContext: android.content.Context = getApplication(),
        onResult: (DriveAuthOutcome) -> Unit
    ) {
        viewModelScope.launch {
            val outcome = GoogleDriveBackupHelper.authorize(uiContext)
            refreshDriveBackupStatus()
            onResult(outcome)
        }
    }

    fun completeGoogleDriveConsentAndUpload(
        uiContext: android.content.Context = getApplication(),
        consentData: Intent?,
        resultCode: Int = android.app.Activity.RESULT_OK,
        pendingFilePath: String?,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            when (val auth = GoogleDriveBackupHelper.handleConsentIntentResult(uiContext, consentData, resultCode)) {
                is DriveAuthOutcome.Authorized -> {
                    refreshDriveBackupStatus()
                    if (!pendingFilePath.isNullOrBlank()) {
                        val file = java.io.File(pendingFilePath)
                        val upload = GoogleDriveBackupHelper.uploadBackupFile(
                            context = uiContext,
                            backupFile = file,
                            accessTokenOverride = auth.accessToken
                        )
                        refreshDriveBackupStatus()
                        if (upload.success) {
                            repository.addNotification(
                                title = "Backup no Google Drive",
                                message = "Cópia enviada para pasta ${GoogleDriveBackupHelper.DRIVE_FOLDER_NAME}: ${file.name}"
                            )
                        }
                        onResult(upload.success, upload.message)
                    } else {
                        val email = _driveBackupStatus.value.connectedEmail
                        val suffix = if (email.isNotBlank()) " ($email)" else ""
                        onResult(true, "Google Drive conectado$suffix! Pasta destino: ${GoogleDriveBackupHelper.DRIVE_FOLDER_NAME}.")
                    }
                }
                is DriveAuthOutcome.NeedsUserConsent -> {
                    refreshDriveBackupStatus()
                    onResult(false, "Autorização adicional necessária.")
                }
                is DriveAuthOutcome.Error -> {
                    refreshDriveBackupStatus()
                    onResult(false, auth.message)
                }
            }
        }
    }

    fun uploadFileToDrive(
        uiContext: android.content.Context = getApplication(),
        file: java.io.File,
        onResult: (DriveUploadOutcome) -> Unit
    ) {
        viewModelScope.launch {
            val outcome = GoogleDriveBackupHelper.uploadBackupFile(uiContext, file)
            refreshDriveBackupStatus()
            if (outcome.success) {
                repository.addNotification(
                    title = "Backup no Google Drive",
                    message = "Cópia enviada para pasta ${GoogleDriveBackupHelper.DRIVE_FOLDER_NAME}: ${file.name}"
                )
            }
            onResult(outcome)
        }
    }

    fun executeManualBackup(
        uiContext: android.content.Context = getApplication(),
        onResult: (BackupManager.BackupExecutionResult) -> Unit
    ) {
        viewModelScope.launch {
            val result = BackupManager.executeBackupWithDriveSync(uiContext, isBackground = false)
            refreshDriveBackupStatus()
            if (result.localSuccess) {
                val msg = if (result.driveSuccess) {
                    "Backup local salvo e cópia enviada ao Google Drive (${GoogleDriveBackupHelper.DRIVE_FOLDER_NAME})."
                } else {
                    "Backup local gerado com sucesso em: ${result.localFilePath}"
                }
                repository.addNotification(
                    title = "Backup Concluído",
                    message = msg
                )
            }
            onResult(result)
        }
    }

    fun restoreBackup(jsonContent: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val success = repository.restoreFromJsonString(jsonContent)
            if (success) {
                repository.addNotification(
                    title = "Backup Restaurado",
                    message = "Dados restaurados com sucesso a partir do arquivo JSON."
                )
                onResult(true, "Dados restaurados com sucesso!")
            } else {
                onResult(false, "Erro ao restaurar o arquivo JSON. Verifique o formato.")
            }
        }
    }

    fun getLocalBackupFiles(): List<java.io.File> {
        return BackupManager.getBackupFiles(getApplication())
    }
}
