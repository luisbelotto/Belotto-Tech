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

    val timerState: StateFlow<ActiveTimerState> = TimerService.timerState
    val timersMap: StateFlow<Map<Long, ActiveTimerState>> = TimerService.timersMap

    private val _pendingSharedTicketDraft = MutableStateFlow<SharedTicketDraft?>(null)
    val pendingSharedTicketDraft: StateFlow<SharedTicketDraft?> = _pendingSharedTicketDraft.asStateFlow()

    private val _driveBackupStatus = MutableStateFlow(GoogleDriveBackupHelper.getStatus(application))
    val driveBackupStatus: StateFlow<DriveBackupStatus> = _driveBackupStatus.asStateFlow()

    init {
        TimerService.restoreIfRunning(getApplication())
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

    fun updateCompanyProfile(profile: CompanyProfile) {
        viewModelScope.launch {
            repository.updateCompanyProfile(profile)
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
