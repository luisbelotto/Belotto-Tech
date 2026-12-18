package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.cloud.CloudSessionState
import com.example.data.cloud.CloudSyncStatus
import com.example.data.cloud.FirestoreSyncMappers
import com.example.data.cloud.FirestoreSyncRepository
import com.example.data.cloud.JoinRequestOutcome
import com.example.data.cloud.OperationType
import com.example.data.cloud.TeamRole
import com.example.data.cloud.WorkspaceInfo
import com.example.data.cloud.WorkspaceJoinRequest
import com.example.data.cloud.handleFirestoreError
import com.example.data.cloud.unwrapFirestoreError
import com.example.data.model.*
import com.example.data.repository.AppNotification
import com.example.data.repository.LocalDatabaseSnapshot
import com.example.data.repository.TechDeskRepository
import com.example.util.ActiveTimerState
import com.example.util.BackupManager
import com.example.util.DriveAuthOutcome
import com.example.util.DriveBackupStatus
import com.example.util.DriveUploadOutcome
import com.example.util.FirebaseAuthHelper
import com.example.util.GoogleDriveBackupHelper
import com.example.util.NotificationHelper
import com.example.util.ShareIntentHelper
import com.example.util.SharedTicketDraft
import com.example.util.TimerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel @JvmOverloads constructor(
    application: Application,
    private val cloudSync: FirestoreSyncRepository? = null,
    val currentUserId: String = "",
    val currentUserEmail: String = "",
    val currentUserDisplayName: String = ""
) : AndroidViewModel(application) {

    private val repository = TechDeskRepository(application).apply {
        useCollisionSafeIds = cloudSync != null && currentUserId.isNotBlank()
    }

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

    val costs: StateFlow<List<FinancialCost>> = repository.costs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val timerState: StateFlow<ActiveTimerState> = TimerService.timerState
    val timersMap: StateFlow<Map<Long, ActiveTimerState>> = TimerService.timersMap

    private val _cloudSessionState = MutableStateFlow<CloudSessionState>(
        if (cloudSync != null && currentUserId.isNotBlank()) {
            CloudSessionState.Loading
        } else {
            CloudSessionState.Ready(
                workspace = WorkspaceInfo(
                    workspaceId = "local",
                    name = "Modo Local",
                    ownerUid = currentUserId,
                    memberUids = listOfNotNull(currentUserId.takeIf { it.isNotBlank() }),
                    adminUids = listOfNotNull(currentUserId.takeIf { it.isNotBlank() })
                ),
                currentRole = TeamRole.ADMIN,
                syncStatus = CloudSyncStatus.DISCONNECTED
            )
        }
    )
    val cloudSessionState: StateFlow<CloudSessionState> = _cloudSessionState.asStateFlow()

    private val _activeWorkspace = MutableStateFlow<WorkspaceInfo?>(null)
    val activeWorkspace: StateFlow<WorkspaceInfo?> = _activeWorkspace.asStateFlow()

    private val _currentUserRole = MutableStateFlow(TeamRole.ADMIN)
    val currentUserRole: StateFlow<TeamRole> = _currentUserRole.asStateFlow()

    private val _pendingJoinRequests = MutableStateFlow<List<WorkspaceJoinRequest>>(emptyList())
    val pendingJoinRequests: StateFlow<List<WorkspaceJoinRequest>> = _pendingJoinRequests.asStateFlow()

    private val _syncFeedbackMessage = MutableStateFlow<String?>(null)
    val syncFeedbackMessage: StateFlow<String?> = _syncFeedbackMessage.asStateFlow()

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

    private val syncPrefs = application.getSharedPreferences("belotto_cloud_sync_prefs", Context.MODE_PRIVATE)
    private var sessionJob: Job? = null
    private var workspaceJob: Job? = null
    private var joinWatcherJob: Job? = null
    private val operationalJobs = mutableListOf<Job>()
    private val restrictedJobs = mutableListOf<Job>()
    private var dueChecksExecutedForWorkspaceId: String? = null

    init {
        TimerService.restoreIfRunning(getApplication())
        if (cloudSync != null && currentUserId.isNotBlank()) {
            initializeCloudSession()
        } else {
            processDueContractInvoices()
            processDueSaleReminders()
        }
    }

    fun isCloudMode(): Boolean = cloudSync != null && currentUserId.isNotBlank()

    fun isAdminAuthorized(): Boolean =
        !isCloudMode() || _currentUserRole.value == TeamRole.ADMIN

    private fun activeCloudWorkspace(): WorkspaceInfo? =
        if (isCloudMode()) _activeWorkspace.value else null

    fun clearSyncFeedbackMessage() {
        _syncFeedbackMessage.value = null
    }

    fun retryCloudInitialization() {
        if (isCloudMode()) {
            initializeCloudSession()
        }
    }

    fun getLocalSnapshotSummary(): LocalDatabaseSnapshot = repository.snapshotForMigration()

    private fun pendingWorkspaceIdKey() = "pending_join_ws_id_$currentUserId"
    private fun pendingWorkspaceNameKey() = "pending_join_ws_name_$currentUserId"
    private fun pendingInviteCodeKey() = "pending_join_code_$currentUserId"

    private fun savePendingJoinRequest(wsId: String, wsName: String, code: String) {
        syncPrefs.edit()
            .putString(pendingWorkspaceIdKey(), wsId)
            .putString(pendingWorkspaceNameKey(), wsName)
            .putString(pendingInviteCodeKey(), code)
            .apply()
    }

    private fun clearPendingJoinRequest() {
        syncPrefs.edit()
            .remove(pendingWorkspaceIdKey())
            .remove(pendingWorkspaceNameKey())
            .remove(pendingInviteCodeKey())
            .apply()
    }

    private fun initializeCloudSession() {
        val sync = cloudSync ?: return
        if (currentUserId.isBlank()) return

        cancelCloudJobs()
        _cloudSessionState.value = CloudSessionState.Loading

        sessionJob = viewModelScope.launch {
            val ensureResult = sync.ensureUserProfile(
                uid = currentUserId,
                email = currentUserEmail,
                displayName = currentUserDisplayName
            )
            if (ensureResult.isFailure) {
                val err = unwrapFirestoreError(ensureResult.exceptionOrNull() ?: Exception("Erro de conexão"))
                _cloudSessionState.value = CloudSessionState.Error(
                    err.localizedMessage ?: "Não foi possível conectar ao servidor da equipe."
                )
                return@launch
            }

            var observedWorkspaceId: String? = null
            var observedRole: TeamRole? = null

            sync.observeUserProfile(currentUserId)
                .catch { e ->
                    handleFirestoreError(e, OperationType.GET, "users/$currentUserId")
                    _cloudSessionState.value = CloudSessionState.Error(
                        unwrapFirestoreError(e).localizedMessage ?: "Falha ao carregar perfil na nuvem."
                    )
                }
                .collect { link ->
                    val wsId = link?.activeWorkspaceId.orEmpty()
                    if (wsId.isBlank()) {
                        observedWorkspaceId = null
                        observedRole = null
                        _activeWorkspace.value = null
                        _currentUserRole.value = TeamRole.MEMBER
                        _pendingJoinRequests.value = emptyList()
                        workspaceJob?.cancel()
                        cancelOperationalJobs()
                        cancelRestrictedJobs()
                        repository.clearRestrictedDataInMemory()
                        startPendingJoinWatcher()
                    } else {
                        clearPendingJoinRequest()
                        joinWatcherJob?.cancel()
                        if (wsId != observedWorkspaceId) {
                            observedWorkspaceId = wsId
                            observedRole = null
                            workspaceJob?.cancel()
                            cancelOperationalJobs()
                            cancelRestrictedJobs()

                            workspaceJob = viewModelScope.launch {
                                sync.observeWorkspace(wsId)
                                    .catch { e ->
                                        handleFirestoreError(e, OperationType.GET, "workspaces/$wsId")
                                        _cloudSessionState.value = CloudSessionState.Error(
                                            unwrapFirestoreError(e).localizedMessage ?: "Erro ao sincronizar equipe."
                                        )
                                    }
                                    .collect { ws ->
                                        if (ws == null || currentUserId !in ws.memberUids) {
                                            observedRole = null
                                            _activeWorkspace.value = null
                                            _currentUserRole.value = TeamRole.MEMBER
                                            _pendingJoinRequests.value = emptyList()
                                            cancelOperationalJobs()
                                            cancelRestrictedJobs()
                                            repository.clearRestrictedDataInMemory()
                                            _cloudSessionState.value = CloudSessionState.NeedsWorkspaceSetup(
                                                userUid = currentUserId,
                                                email = currentUserEmail,
                                                displayName = currentUserDisplayName
                                            )
                                            return@collect
                                        }

                                        val resolvedRole = ws.roleFor(currentUserId)
                                        _activeWorkspace.value = ws
                                        _currentUserRole.value = resolvedRole

                                        if (resolvedRole != observedRole) {
                                            observedRole = resolvedRole
                                            cancelOperationalJobs()
                                            cancelRestrictedJobs()
                                            startOperationalListeners(sync, ws, resolvedRole)
                                            if (resolvedRole == TeamRole.ADMIN) {
                                                startRestrictedAdminListeners(sync, ws)
                                            } else {
                                                _pendingJoinRequests.value = emptyList()
                                                _pendingAutoSendInvoiceId.value = null
                                                _pendingOverdueAlertInvoiceId.value = null
                                                _pendingSaleReminderId.value = null
                                                repository.clearRestrictedDataInMemory()
                                            }
                                        }

                                        _cloudSessionState.value = CloudSessionState.Ready(
                                            workspace = ws,
                                            currentRole = resolvedRole,
                                            syncStatus = CloudSyncStatus.SYNCED,
                                            pendingJoinRequests = _pendingJoinRequests.value
                                        )
                                    }
                            }
                        }
                    }
                }
        }
    }

    private fun startPendingJoinWatcher() {
        val sync = cloudSync ?: return
        joinWatcherJob?.cancel()
        val pendingWsId = syncPrefs.getString(pendingWorkspaceIdKey(), "").orEmpty()
        val pendingWsName = syncPrefs.getString(pendingWorkspaceNameKey(), "").orEmpty()
        val pendingCode = syncPrefs.getString(pendingInviteCodeKey(), "").orEmpty()

        if (pendingWsId.isBlank()) {
            _cloudSessionState.value = CloudSessionState.NeedsWorkspaceSetup(
                userUid = currentUserId,
                email = currentUserEmail,
                displayName = currentUserDisplayName
            )
            return
        }

        _cloudSessionState.value = CloudSessionState.NeedsWorkspaceSetup(
            userUid = currentUserId,
            email = currentUserEmail,
            displayName = currentUserDisplayName,
            pendingWorkspaceId = pendingWsId,
            pendingWorkspaceName = pendingWsName,
            pendingInviteCode = pendingCode,
            pendingStatus = "PENDING"
        )

        joinWatcherJob = viewModelScope.launch {
            sync.observeMyJoinRequest(pendingWsId, currentUserId)
                .catch { e ->
                    handleFirestoreError(e, OperationType.GET, "workspaces/$pendingWsId/joinRequests/$currentUserId")
                }
                .collect { req ->
                    val status = req?.status ?: "PENDING"
                    if (status == "APPROVED") {
                        val activated = sync.activateJoinedWorkspace(currentUserId, pendingWsId)
                        if (activated.isSuccess) {
                            clearPendingJoinRequest()
                        } else {
                            _syncFeedbackMessage.value = "Acesso aprovado! Tentando concluir vínculo com a equipe..."
                        }
                    } else if (status == "REJECTED") {
                        clearPendingJoinRequest()
                        _cloudSessionState.value = CloudSessionState.NeedsWorkspaceSetup(
                            userUid = currentUserId,
                            email = currentUserEmail,
                            displayName = currentUserDisplayName,
                            pendingStatus = "REJECTED"
                        )
                    } else {
                        _cloudSessionState.value = CloudSessionState.NeedsWorkspaceSetup(
                            userUid = currentUserId,
                            email = currentUserEmail,
                            displayName = currentUserDisplayName,
                            pendingWorkspaceId = pendingWsId,
                            pendingWorkspaceName = pendingWsName,
                            pendingInviteCode = pendingCode,
                            pendingStatus = status
                        )
                    }
                }
        }
    }

    private fun startOperationalListeners(
        sync: FirestoreSyncRepository,
        ws: WorkspaceInfo,
        role: TeamRole
    ) {
        val wsId = ws.workspaceId

        operationalJobs += viewModelScope.launch {
            sync.observeClients(wsId, currentUserId)
                .catch { e -> markSyncIssue(e, "clients") }
                .collect { list -> repository.applyCloudClients(list) }
        }

        operationalJobs += viewModelScope.launch {
            sync.observeTickets(wsId, currentUserId)
                .catch { e -> markSyncIssue(e, "tickets") }
                .collect { list -> repository.applyCloudTickets(list) }
        }

        operationalJobs += viewModelScope.launch {
            sync.observeQuotes(wsId, currentUserId)
                .catch { e -> markSyncIssue(e, "quotes") }
                .collect { list -> repository.applyCloudQuotes(list) }
        }

        operationalJobs += viewModelScope.launch {
            sync.observeNotifications(wsId, currentUserId)
                .catch { e -> markSyncIssue(e, "notifications") }
                .collect { list -> repository.applyCloudNotifications(list) }
        }

        operationalJobs += viewModelScope.launch {
            val billingFlow = if (role.isAdmin) {
                sync.observeCompanyBilling(wsId)
            } else {
                flowOf(null)
            }
            combine(
                sync.observeCompanyPublic(wsId),
                billingFlow
            ) { pubDoc, billDoc ->
                FirestoreSyncMappers.mergeSnapshotsToCompanyProfile(
                    publicDoc = pubDoc,
                    billingDoc = billDoc,
                    includeBillingFields = role.isAdmin
                )
            }
                .catch { e -> markSyncIssue(e, "settings") }
                .collect { profile -> repository.applyCloudCompanyProfile(profile) }
        }
    }

    private fun startRestrictedAdminListeners(
        sync: FirestoreSyncRepository,
        ws: WorkspaceInfo
    ) {
        val wsId = ws.workspaceId
        var loadedContracts = false
        var loadedInvoices = false
        var loadedSales = false

        fun maybeRunDueChecks() {
            if (loadedContracts && loadedInvoices && loadedSales && dueChecksExecutedForWorkspaceId != wsId) {
                dueChecksExecutedForWorkspaceId = wsId
                processDueContractInvoices()
                processDueSaleReminders()
            }
        }

        restrictedJobs += viewModelScope.launch {
            sync.observeContracts(wsId, currentUserId)
                .catch { e -> markSyncIssue(e, "contracts") }
                .collect { list ->
                    repository.applyCloudContracts(list)
                    loadedContracts = true
                    maybeRunDueChecks()
                }
        }

        restrictedJobs += viewModelScope.launch {
            sync.observeContractInvoices(wsId, currentUserId)
                .catch { e -> markSyncIssue(e, "contractInvoices") }
                .collect { list ->
                    repository.applyCloudContractInvoices(list)
                    loadedInvoices = true
                    maybeRunDueChecks()
                }
        }

        restrictedJobs += viewModelScope.launch {
            sync.observeSales(wsId, currentUserId)
                .catch { e -> markSyncIssue(e, "sales") }
                .collect { list ->
                    repository.applyCloudSales(list)
                    loadedSales = true
                    maybeRunDueChecks()
                }
        }

        restrictedJobs += viewModelScope.launch {
            sync.observeCosts(wsId, currentUserId)
                .catch { e -> markSyncIssue(e, "costs") }
                .collect { list -> repository.applyCloudCosts(list) }
        }

        restrictedJobs += viewModelScope.launch {
            sync.observePendingJoinRequests(wsId, currentUserId)
                .catch { e -> markSyncIssue(e, "joinRequests") }
                .collect { requests ->
                    _pendingJoinRequests.value = requests
                    val currentReady = _cloudSessionState.value
                    if (currentReady is CloudSessionState.Ready) {
                        _cloudSessionState.value = currentReady.copy(pendingJoinRequests = requests)
                    }
                }
        }
    }

    private fun markSyncIssue(error: Throwable, collectionName: String) {
        handleFirestoreError(error, OperationType.LIST, collectionName)
        val current = _cloudSessionState.value
        if (current is CloudSessionState.Ready) {
            _cloudSessionState.value = current.copy(syncStatus = CloudSyncStatus.OFFLINE_OR_ERROR)
        }
    }

    private fun cancelOperationalJobs() {
        operationalJobs.forEach { it.cancel() }
        operationalJobs.clear()
    }

    private fun cancelRestrictedJobs() {
        restrictedJobs.forEach { it.cancel() }
        restrictedJobs.clear()
    }

    private fun cancelCloudJobs() {
        joinWatcherJob?.cancel()
        workspaceJob?.cancel()
        sessionJob?.cancel()
        cancelOperationalJobs()
        cancelRestrictedJobs()
    }

    override fun onCleared() {
        cancelCloudJobs()
        super.onCleared()
    }

    // ==================== CLOUD WORKSPACE & TEAM ACTIONS ====================

    fun createWorkspaceAndMigrate(
        workspaceName: String,
        onResult: (Boolean, String) -> Unit = { _, _ -> }
    ) {
        val sync = cloudSync ?: return
        if (currentUserId.isBlank()) return

        viewModelScope.launch {
            val snapshot = repository.snapshotForMigration()
            _cloudSessionState.value = CloudSessionState.Migrating(
                message = "Preparando envio dos cadastros locais...",
                completedSteps = 0,
                totalSteps = 1
            )
            val result = sync.createWorkspaceAndMigrate(
                uid = currentUserId,
                email = currentUserEmail,
                displayName = currentUserDisplayName,
                workspaceName = workspaceName,
                snapshot = snapshot
            ) { msg, done, total ->
                _cloudSessionState.value = CloudSessionState.Migrating(msg, done, total)
            }
            if (result.isSuccess) {
                clearPendingJoinRequest()
                onResult(true, "Equipe criada e dados enviados para a nuvem com sucesso!")
            } else {
                _cloudSessionState.value = CloudSessionState.NeedsWorkspaceSetup(
                    userUid = currentUserId,
                    email = currentUserEmail,
                    displayName = currentUserDisplayName
                )
                val msg = unwrapFirestoreError(result.exceptionOrNull() ?: Exception())
                    .localizedMessage ?: "Erro ao enviar dados para a nuvem."
                onResult(false, msg)
            }
        }
    }

    fun requestJoinWorkspace(
        inviteCode: String,
        onResult: (Boolean, String) -> Unit = { _, _ -> }
    ) {
        val sync = cloudSync ?: return
        if (currentUserId.isBlank()) return
        viewModelScope.launch {
            val result = sync.requestJoinWorkspaceByCode(
                uid = currentUserId,
                email = currentUserEmail,
                displayName = currentUserDisplayName,
                rawCode = inviteCode
            )
            if (result.isSuccess) {
                val outcome = result.getOrNull() as? JoinRequestOutcome.Requested
                if (outcome != null) {
                    savePendingJoinRequest(outcome.workspaceId, outcome.workspaceName, outcome.inviteCode)
                    startPendingJoinWatcher()
                    onResult(true, "Solicitação enviada para ${outcome.workspaceName}! Aguardando aprovação do administrador.")
                } else {
                    onResult(true, "Solicitação enviada com sucesso!")
                }
            } else {
                val msg = result.exceptionOrNull()?.localizedMessage ?: "Código de convite inválido ou não encontrado."
                onResult(false, msg)
            }
        }
    }

    fun cancelPendingJoinRequest() {
        clearPendingJoinRequest()
        startPendingJoinWatcher()
    }

    fun approveJoinRequest(request: WorkspaceJoinRequest, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        val sync = cloudSync ?: return
        val ws = activeCloudWorkspace() ?: return
        if (!isAdminAuthorized()) {
            onResult(false, "Apenas administradores podem aprovar integrantes.")
            return
        }
        viewModelScope.launch {
            val res = sync.approveJoinRequest(ws, request)
            if (res.isSuccess) {
                recordNotification(
                    title = "Integrante Adicionado à Equipe",
                    message = "${request.displayName} (${request.email}) agora faz parte da equipe como Equipe."
                )
                onResult(true, "${request.displayName} aprovado como Equipe!")
            } else {
                onResult(false, res.exceptionOrNull()?.localizedMessage ?: "Erro ao aprovar solicitação.")
            }
        }
    }

    fun rejectJoinRequest(requesterUid: String, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        val sync = cloudSync ?: return
        val ws = activeCloudWorkspace() ?: return
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val res = sync.rejectJoinRequest(ws, requesterUid)
            onResult(res.isSuccess, if (res.isSuccess) "Solicitação recusada." else "Não foi possível recusar.")
        }
    }

    fun updateMemberRole(targetUid: String, newRole: TeamRole, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        val sync = cloudSync ?: return
        val ws = activeCloudWorkspace() ?: return
        if (!isAdminAuthorized()) {
            onResult(false, "Apenas administradores podem alterar permissões.")
            return
        }
        viewModelScope.launch {
            val res = sync.updateMemberRole(ws, targetUid, newRole)
            onResult(
                res.isSuccess,
                if (res.isSuccess) "Permissão atualizada para ${newRole.label}."
                else res.exceptionOrNull()?.localizedMessage ?: "Erro ao atualizar permissão."
            )
        }
    }

    fun removeTeamMember(targetUid: String, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        val sync = cloudSync ?: return
        val ws = activeCloudWorkspace() ?: return
        if (!isAdminAuthorized()) {
            onResult(false, "Apenas administradores podem remover integrantes.")
            return
        }
        viewModelScope.launch {
            val res = sync.removeMember(ws, targetUid)
            onResult(
                res.isSuccess,
                if (res.isSuccess) "Integrante removido da equipe."
                else res.exceptionOrNull()?.localizedMessage ?: "Erro ao remover integrante."
            )
        }
    }

    fun regenerateInviteCode(onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        val sync = cloudSync ?: return
        val ws = activeCloudWorkspace() ?: return
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val res = sync.regenerateInviteCode(ws)
            if (res.isSuccess) {
                onResult(true, "Novo código gerado: ${res.getOrNull()}")
            } else {
                onResult(false, res.exceptionOrNull()?.localizedMessage ?: "Erro ao gerar novo código.")
            }
        }
    }

    fun signOutCloud(uiContext: Context, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            FirebaseAuthHelper.signOut(
                context = uiContext,
                onBeforeAuthSignOut = {
                    cancelCloudJobs()
                    _activeWorkspace.value = null
                    _pendingJoinRequests.value = emptyList()
                    repository.clearRestrictedDataInMemory()
                }
            )
            onComplete()
        }
    }

    // ==================== CLOUD PUSH HELPERS ====================

    private suspend fun recordNotification(title: String, message: String) {
        repository.addNotification(title = title, message = message)
        val latest = repository.notifications.value.firstOrNull()
        val ws = activeCloudWorkspace()
        if (ws != null && latest != null) {
            cloudSync?.saveNotification(ws, latest)
        }
    }

    private suspend fun pushTicketToCloud(ticket: Ticket) {
        val ws = activeCloudWorkspace() ?: return
        val res = cloudSync?.saveTicket(ws, ticket)
        if (res?.isFailure == true) {
            _syncFeedbackMessage.value = "Chamado salvo offline. Será sincronizado ao reconectar."
        }
    }

    private suspend fun pushClientToCloud(client: Client) {
        val ws = activeCloudWorkspace() ?: return
        cloudSync?.saveClient(ws, client)
    }

    private suspend fun pushQuoteToCloud(quote: Quote) {
        val ws = activeCloudWorkspace() ?: return
        cloudSync?.saveQuote(ws, quote)
    }

    // ==================== NOTIFICATION & SHARE INTENTS ====================

    fun handleNotificationIntent(intent: Intent?) {
        if (intent == null) return
        val adminAllowed = isAdminAuthorized()
        val invoiceId = intent.getLongExtra(NotificationHelper.EXTRA_CONTRACT_INVOICE_ID, -1L)
        if (invoiceId > 0L) {
            intent.removeExtra(NotificationHelper.EXTRA_CONTRACT_INVOICE_ID)
            if (adminAllowed) _pendingAutoSendInvoiceId.value = invoiceId
        }
        val overdueId = intent.getLongExtra(NotificationHelper.EXTRA_OVERDUE_CONTRACT_INVOICE_ID, -1L)
        if (overdueId > 0L) {
            intent.removeExtra(NotificationHelper.EXTRA_OVERDUE_CONTRACT_INVOICE_ID)
            if (adminAllowed) _pendingOverdueAlertInvoiceId.value = overdueId
        }
        val saleId = intent.getLongExtra(NotificationHelper.EXTRA_SALE_ID, -1L)
        if (saleId > 0L) {
            intent.removeExtra(NotificationHelper.EXTRA_SALE_ID)
            if (adminAllowed) _pendingSaleReminderId.value = saleId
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
        if (!isAdminAuthorized()) return
        _pendingSaleReminderId.value = saleId
    }

    fun handleIncomingShareIntent(
        intent: Intent?,
        uiContext: Context = getApplication()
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

    // ==================== TICKETS & TIMERS (ADMIN + MEMBER) ====================

    fun syncRunningTimersToTickets() {
        TimerService.restoreIfRunning(getApplication())
        val activeMap = timersMap.value
        if (activeMap.isEmpty()) return
        viewModelScope.launch {
            val currentTickets = repository.tickets.value
            activeMap.forEach { (ticketId, timer) ->
                val ticket = currentTickets.firstOrNull { it.id == ticketId }
                if (ticket != null && timer.seconds > ticket.workedSeconds) {
                    val saved = repository.saveTicket(ticket.copy(workedSeconds = timer.seconds))
                    pushTicketToCloud(saved)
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
            pushTicketToCloud(saved)

            if (isNew) {
                recordNotification(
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
                recordNotification(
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
            TimerService.stopTimer(getApplication(), ticketId)
            repository.deleteTicket(ticketId)
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.deleteTicket(ws.workspaceId, ticketId)
            }
            if (target != null) {
                recordNotification(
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
            pushTicketToCloud(saved)
            TimerService.startTimer(
                context = getApplication(),
                ticketId = saved.id,
                ticketNumber = saved.ticketNumber,
                clientName = saved.clientName,
                initialSeconds = saved.workedSeconds
            )
            recordNotification(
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
                val saved = repository.saveTicket(currentTicket.copy(workedSeconds = currentSeconds))
                pushTicketToCloud(saved)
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
                pushTicketToCloud(saved)
                recordNotification(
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
            val updated = repository.saveTicket(
                currentTicket.copy(
                    workedSeconds = safeSeconds,
                    isDurationManuallyAdjusted = true
                )
            )
            pushTicketToCloud(updated)
            TimerService.updateTimerSeconds(getApplication(), ticketId, safeSeconds)
            recordNotification(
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
            val saved = repository.saveTicket(finalTicket)
            pushTicketToCloud(saved)
            recordNotification(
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
            val saved = repository.saveTicket(ticket)
            pushTicketToCloud(saved)
        }
    }

    fun getNextTicketNumber(): String = repository.getNextTicketNumber()

    // ==================== CLIENTS (ADMIN + MEMBER) ====================

    fun saveClient(client: Client) {
        viewModelScope.launch {
            val saved = repository.saveClient(client)
            pushClientToCloud(saved)
        }
    }

    fun deleteClient(clientId: Long) {
        viewModelScope.launch {
            repository.deleteClient(clientId)
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.deleteClient(ws.workspaceId, clientId)
            }
        }
    }

    // ==================== QUOTES (ADMIN + MEMBER EXCEPT TO SALE) ====================

    fun getNextQuoteNumber(): String = repository.getNextQuoteNumber()

    fun saveQuote(quote: Quote, onSaved: ((Quote) -> Unit)? = null) {
        viewModelScope.launch {
            val isNew = quote.id == 0L
            val saved = repository.saveQuote(quote)
            pushQuoteToCloud(saved)
            if (isNew) {
                recordNotification(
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
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.deleteQuote(ws.workspaceId, quoteId)
            }
            if (target != null) {
                recordNotification(
                    title = "Orçamento Apagado",
                    message = "O orçamento ${target.quoteNumber} foi excluído."
                )
            }
        }
    }

    fun updateQuoteStatus(quote: Quote, status: QuoteStatus) {
        viewModelScope.launch {
            val saved = repository.saveQuote(quote.copy(status = status))
            pushQuoteToCloud(saved)
        }
    }

    fun confirmQuoteAndCreateTicket(
        quote: Quote,
        transferTotalAsFixedFee: Boolean = true,
        startTimerImmediately: Boolean = false,
        onConverted: ((Quote, Ticket) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val previousClientIds = repository.clients.value.map { it.id }.toSet()
            val (approvedQuote, savedTicket) = repository.convertQuoteToTicket(
                quote = quote,
                companyProfile = companyProfile.value,
                transferTotalAsFixedFee = transferTotalAsFixedFee,
                startTimerImmediately = startTimerImmediately
            )
            repository.clients.value.firstOrNull { it.id == savedTicket.clientId && it.id !in previousClientIds }
                ?.let { pushClientToCloud(it) }
            pushTicketToCloud(savedTicket)
            pushQuoteToCloud(approvedQuote)

            recordNotification(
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
        if (!isAdminAuthorized()) {
            _syncFeedbackMessage.value = "Apenas administradores podem gerar vendas no financeiro."
            return
        }
        viewModelScope.launch {
            val previousClientIds = repository.clients.value.map { it.id }.toSet()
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
            repository.clients.value.firstOrNull { it.id == savedSale.clientId && it.id !in previousClientIds }
                ?.let { pushClientToCloud(it) }
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.saveSale(ws, savedSale)
                cloudSync?.saveQuote(ws, approvedQuote)
            }

            val currencyFmt = java.text.NumberFormat.getCurrencyInstance(java.util.Locale("pt", "BR"))
            recordNotification(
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

    // ==================== ADMIN-ONLY: COMPANY PROFILE ====================

    fun updateCompanyProfile(profile: CompanyProfile) {
        if (!isAdminAuthorized()) {
            _syncFeedbackMessage.value = "Apenas administradores podem alterar logotipo e dados da empresa."
            return
        }
        viewModelScope.launch {
            repository.updateCompanyProfile(profile)
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.saveCompanyProfile(ws, profile)
            }
        }
    }

    // ==================== ADMIN-ONLY: CONTRACTS & INVOICES ====================

    fun getNextContractNumber(): String = repository.getNextContractNumber()

    fun processDueContractInvoices() {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val prevContractDates = repository.contracts.value.associate { it.id to it.nextBillingDate }
            val generated = repository.processDueContractInvoices()
            val ws = activeCloudWorkspace()
            if (ws != null) {
                generated.forEach { cloudSync?.saveContractInvoice(ws, it) }
                repository.contracts.value.forEach { ctr ->
                    if (prevContractDates[ctr.id] != ctr.nextBillingDate || generated.any { it.contractId == ctr.id }) {
                        cloudSync?.saveContract(ws, ctr)
                    }
                }
            }

            val dateFmt = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("pt", "BR"))
            generated.forEach { invoice ->
                val dueFmt = dateFmt.format(java.util.Date(invoice.dueDate))
                recordNotification(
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
            if (ws != null) {
                newlyOverdue.forEach { cloudSync?.saveContractInvoice(ws, it) }
            }
            newlyOverdue.forEach { inv ->
                val dueFmt = dateFmt.format(java.util.Date(inv.dueDate))
                val daysLate = ContractBillingHelper.daysOverdue(inv.dueDate)
                recordNotification(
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
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val isNew = contract.id == 0L
            val saved = repository.saveContract(contract)
            val ws = activeCloudWorkspace()
            if (ws != null) {
                cloudSync?.saveContract(ws, saved)
            }
            if (isNew) {
                recordNotification(
                    title = "Novo Contrato Fixo • ${saved.contractNumber}",
                    message = "${saved.clientName}: ${saved.title} (${saved.recurrenceSummary})"
                )
            }
            if (saved.status == ContractStatus.ATIVO && saved.autoGenerateInvoices) {
                val generated = repository.processDueContractInvoices()
                if (ws != null) {
                    generated.forEach { cloudSync?.saveContractInvoice(ws, it) }
                    repository.contracts.value.firstOrNull { it.id == saved.id }?.let { updatedCtr ->
                        cloudSync?.saveContract(ws, updatedCtr)
                    }
                }
                val dateFmt = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("pt", "BR"))
                generated.forEach { inv ->
                    val dueFmt = dateFmt.format(java.util.Date(inv.dueDate))
                    recordNotification(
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
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val target = contracts.value.firstOrNull { it.id == contractId }
            repository.deleteContract(contractId)
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.deleteContract(ws.workspaceId, contractId)
            }
            if (target != null) {
                recordNotification(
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
        includedSales: List<ContractInvoiceIncludedSale> = emptyList(),
        onGenerated: ((ContractInvoice) -> Unit)? = null
    ) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val (updatedContract, invoice) = repository.generateInvoiceForContract(
                contract = contract,
                advanceCycle = advanceCycle,
                customAmount = customAmount,
                customReferenceLabel = customReferenceLabel,
                customDueDate = customDueDate,
                autoGenerated = false,
                includedSales = includedSales
            )
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.saveContract(ws, updatedContract)
                cloudSync?.saveContractInvoice(ws, invoice)
            }
            recordNotification(
                title = "Fatura de Contrato Gerada • ${invoice.invoiceNumber}",
                message = "${invoice.clientName} • Ref. ${invoice.referenceLabel}"
            )
            onGenerated?.invoke(invoice)
        }
    }

    fun markContractInvoiceSent(invoice: ContractInvoice) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val updated = invoice.copy(sentToClientAt = now)
            val saved = repository.saveContractInvoice(updated)
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.saveContractInvoice(ws, saved)
            }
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
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val salesBefore = repository.sales.value.associateBy { it.id }
            val updated = invoice.copy(
                isPaid = paid,
                paidAt = if (paid) (paidAtMillis ?: invoice.paidAt ?: System.currentTimeMillis()) else null
            )
            val result = repository.saveContractInvoiceWithSettlement(updated)
            val saved = result.invoice
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.saveContractInvoice(ws, saved)
                repository.sales.value.forEach { currentSale ->
                    if (salesBefore[currentSale.id] != currentSale) {
                        cloudSync?.saveSale(ws, currentSale)
                    }
                }
            }
            if (paid) {
                if (_pendingAutoSendInvoiceId.value == saved.id) {
                    _pendingAutoSendInvoiceId.value = null
                }
                if (_pendingOverdueAlertInvoiceId.value == saved.id) {
                    _pendingOverdueAlertInvoiceId.value = null
                }
                val settledSuffix = if (result.settledSales.isNotEmpty()) {
                    " • ${result.settledSales.size} venda(s) baixada(s) automaticamente"
                } else {
                    ""
                }
                recordNotification(
                    title = "Fatura de Contrato Paga",
                    message = "${saved.invoiceNumber} (${saved.clientName}) marcada como paga$settledSuffix."
                )
            }
            onUpdated?.invoke(saved)
        }
    }

    fun updateReceivedPaymentDate(entryId: String, newPaidAtMillis: Long) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val prevTickets = repository.tickets.value.associateBy { it.id }
            val prevInvoices = repository.contractInvoices.value.associateBy { it.id }
            val prevSales = repository.sales.value.associateBy { it.id }
            val ok = repository.updateReceivedPaymentDate(entryId, newPaidAtMillis)
            if (ok) {
                activeCloudWorkspace()?.let { ws ->
                    repository.tickets.value.forEach { t ->
                        if (prevTickets[t.id] != t) cloudSync?.saveTicket(ws, t)
                    }
                    repository.contractInvoices.value.forEach { inv ->
                        if (prevInvoices[inv.id] != inv) cloudSync?.saveContractInvoice(ws, inv)
                    }
                    repository.sales.value.forEach { s ->
                        if (prevSales[s.id] != s) cloudSync?.saveSale(ws, s)
                    }
                }
            }
        }
    }

    fun updateContractInvoiceEmails(invoice: ContractInvoice, emails: List<String>) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val joined = ContractBillingHelper.joinEmailList(emails)
            val savedInv = repository.saveContractInvoice(invoice.copy(clientEmail = joined))
            val ws = activeCloudWorkspace()
            if (ws != null) {
                cloudSync?.saveContractInvoice(ws, savedInv)
            }
            val linkedContract = repository.contracts.value.firstOrNull { it.id == invoice.contractId }
            if (linkedContract != null && linkedContract.clientEmail != joined) {
                val savedCtr = repository.saveContract(linkedContract.copy(clientEmail = joined))
                if (ws != null) {
                    cloudSync?.saveContract(ws, savedCtr)
                }
            }
        }
    }

    fun updateContractInvoiceAttachments(
        invoice: ContractInvoice,
        attachments: List<InvoiceAttachment>
    ) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val saved = repository.saveContractInvoice(invoice.copy(fiscalNoteAttachments = attachments))
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.saveContractInvoice(ws, saved)
            }
        }
    }

    fun updateContractInvoiceIncludedSales(
        invoice: ContractInvoice,
        includedSales: List<ContractInvoiceIncludedSale>,
        onUpdated: ((ContractInvoice) -> Unit)? = null
    ) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val updated = repository.updateContractInvoiceIncludedSales(
                invoiceId = invoice.id,
                includedSales = includedSales,
                contractBaseAmountOverride = invoice.contractBaseAmount
            )
            if (updated != null) {
                activeCloudWorkspace()?.let { ws ->
                    cloudSync?.saveContractInvoice(ws, updated)
                }
                onUpdated?.invoke(updated)
            }
        }
    }

    fun saveContractInvoice(
        invoice: ContractInvoice,
        onSaved: ((ContractInvoice) -> Unit)? = null
    ) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val salesBefore = repository.sales.value.associateBy { it.id }
            val result = repository.saveContractInvoiceWithSettlement(invoice)
            val saved = result.invoice
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.saveContractInvoice(ws, saved)
                repository.sales.value.forEach { currentSale ->
                    if (salesBefore[currentSale.id] != currentSale) {
                        cloudSync?.saveSale(ws, currentSale)
                    }
                }
            }
            if (saved.isPaid) {
                if (_pendingAutoSendInvoiceId.value == saved.id) {
                    _pendingAutoSendInvoiceId.value = null
                }
                if (_pendingOverdueAlertInvoiceId.value == saved.id) {
                    _pendingOverdueAlertInvoiceId.value = null
                }
                if (result.settledSales.isNotEmpty()) {
                    recordNotification(
                        title = "Fatura de Contrato Paga",
                        message = "${saved.invoiceNumber} (${saved.clientName}) • ${result.settledSales.size} venda(s) baixada(s) automaticamente."
                    )
                }
            }
            onSaved?.invoke(saved)
        }
    }

    fun deleteContractInvoice(invoiceId: Long) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            if (_pendingAutoSendInvoiceId.value == invoiceId) {
                _pendingAutoSendInvoiceId.value = null
            }
            repository.deleteContractInvoice(invoiceId)
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.deleteContractInvoice(ws.workspaceId, invoiceId)
            }
        }
    }

    // ==================== ADMIN-ONLY: SALES & COSTS ====================

    fun getNextSaleNumber(): String = repository.getNextSaleNumber()

    fun saveSale(sale: Sale, onSaved: ((Sale) -> Unit)? = null) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val isNew = sale.id == 0L
            val saved = repository.saveSale(sale)
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.saveSale(ws, saved)
            }
            if (isNew) {
                val currencyFmt = java.text.NumberFormat.getCurrencyInstance(java.util.Locale("pt", "BR"))
                val summary = if (saved.paymentType == SalePaymentType.PARCELADO && saved.remindersEnabled) {
                    "${saved.clientName} • ${saved.installments.size}x (${currencyFmt.format(saved.totalAmount)}). Lembretes de cobrança ativados."
                } else {
                    "${saved.clientName} • ${currencyFmt.format(saved.totalAmount)} (${saved.paymentSummaryLabel})."
                }
                recordNotification(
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
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val target = sales.value.firstOrNull { it.id == saleId }
            if (_pendingSaleReminderId.value == saleId) {
                _pendingSaleReminderId.value = null
            }
            repository.deleteSale(saleId)
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.deleteSale(ws.workspaceId, saleId)
            }
            if (target != null) {
                recordNotification(
                    title = "Venda Removida",
                    message = "A venda ${target.saleNumber} (${target.clientName}) foi excluída."
                )
            }
        }
    }

    fun getNextCostNumber(): String = repository.getNextCostNumber()

    fun saveCost(cost: FinancialCost, onSaved: ((FinancialCost) -> Unit)? = null) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val saved = repository.saveCost(cost)
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.saveCost(ws, saved)
            }
            onSaved?.invoke(saved)
        }
    }

    fun deleteCost(costId: Long) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            repository.deleteCost(costId)
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.deleteCost(ws.workspaceId, costId)
            }
        }
    }

    fun toggleSaleCashPaid(sale: Sale, paid: Boolean, onUpdated: ((Sale) -> Unit)? = null) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val updated = repository.toggleSaleCashPaid(sale, paid)
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.saveSale(ws, updated)
            }
            if (paid) {
                recordNotification(
                    title = "Venda Recebida • ${updated.saleNumber}",
                    message = "${updated.clientName} quitou a venda à vista."
                )
            }
            onUpdated?.invoke(updated)
        }
    }

    fun toggleSaleDownPaymentPaid(sale: Sale, paid: Boolean, onUpdated: ((Sale) -> Unit)? = null) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val updated = repository.toggleSaleDownPaymentPaid(sale, paid)
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.saveSale(ws, updated)
            }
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
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val updated = repository.toggleSaleInstallmentPaid(sale, installmentId, paid, paymentMethodLabel)
            activeCloudWorkspace()?.let { ws ->
                cloudSync?.saveSale(ws, updated)
            }
            if (paid) {
                val paidInst = updated.installments.firstOrNull { it.id == installmentId }
                val currencyFmt = java.text.NumberFormat.getCurrencyInstance(java.util.Locale("pt", "BR"))
                recordNotification(
                    title = "Parcela Recebida • ${updated.saleNumber}",
                    message = "${updated.clientName} • Parcela ${paidInst?.number ?: ""}/${paidInst?.totalInstallments ?: ""} (${currencyFmt.format(paidInst?.amount ?: 0.0)}) paga."
                )
            }
            onUpdated?.invoke(updated)
        }
    }

    fun processDueSaleReminders() {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val reminders = repository.processDueSaleReminders()
            val ws = activeCloudWorkspace()
            if (ws != null && reminders.isNotEmpty()) {
                reminders.distinctBy { it.sale.id }.forEach { r ->
                    cloudSync?.saveSale(ws, r.sale)
                }
            }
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
                recordNotification(title = title, message = message)
                NotificationHelper.sendNotification(
                    context = getApplication(),
                    title = title,
                    message = message,
                    saleId = reminder.sale.id
                )
            }
        }
    }

    // ==================== NOTIFICATIONS ====================

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            val unreadBefore = repository.notifications.value.filter { !it.isRead }
            repository.markAllNotificationsRead()
            val ws = activeCloudWorkspace()
            if (ws != null && unreadBefore.isNotEmpty()) {
                unreadBefore.forEach { n ->
                    cloudSync?.saveNotification(ws, n.copy(isRead = true))
                }
            }
        }
    }

    fun clearAllNotifications() {
        viewModelScope.launch {
            val existing = repository.notifications.value.toList()
            repository.clearAllNotifications()
            val ws = activeCloudWorkspace()
            if (ws != null) {
                existing.forEach { n ->
                    cloudSync?.deleteNotification(ws.workspaceId, n.id)
                }
            }
        }
    }

    // ==================== ADMIN-ONLY: BACKUP & RESTORE ====================

    fun refreshDriveBackupStatus() {
        _driveBackupStatus.value = GoogleDriveBackupHelper.getStatus(getApplication())
    }

    fun setDriveBackupEnabled(enabled: Boolean) {
        if (!isAdminAuthorized()) return
        GoogleDriveBackupHelper.setDriveEnabled(getApplication(), enabled)
        refreshDriveBackupStatus()
    }

    fun disconnectGoogleDrive() {
        if (!isAdminAuthorized()) return
        GoogleDriveBackupHelper.disconnect(getApplication())
        refreshDriveBackupStatus()
    }

    fun connectGoogleDrive(
        uiContext: Context = getApplication(),
        onResult: (DriveAuthOutcome) -> Unit
    ) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val outcome = GoogleDriveBackupHelper.authorize(uiContext)
            refreshDriveBackupStatus()
            onResult(outcome)
        }
    }

    fun completeGoogleDriveConsentAndUpload(
        uiContext: Context = getApplication(),
        consentData: Intent?,
        resultCode: Int = android.app.Activity.RESULT_OK,
        pendingFilePath: String?,
        onResult: (Boolean, String) -> Unit
    ) {
        if (!isAdminAuthorized()) return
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
                            recordNotification(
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
        uiContext: Context = getApplication(),
        file: java.io.File,
        onResult: (DriveUploadOutcome) -> Unit
    ) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val outcome = GoogleDriveBackupHelper.uploadBackupFile(uiContext, file)
            refreshDriveBackupStatus()
            if (outcome.success) {
                recordNotification(
                    title = "Backup no Google Drive",
                    message = "Cópia enviada para pasta ${GoogleDriveBackupHelper.DRIVE_FOLDER_NAME}: ${file.name}"
                )
            }
            onResult(outcome)
        }
    }

    fun executeManualBackup(
        uiContext: Context = getApplication(),
        onResult: (BackupManager.BackupExecutionResult) -> Unit
    ) {
        if (!isAdminAuthorized()) return
        viewModelScope.launch {
            val result = BackupManager.executeBackupWithDriveSync(uiContext, isBackground = false)
            refreshDriveBackupStatus()
            if (result.localSuccess) {
                val msg = if (result.driveSuccess) {
                    "Backup local salvo e cópia enviada ao Google Drive (${GoogleDriveBackupHelper.DRIVE_FOLDER_NAME})."
                } else {
                    "Backup local gerado com sucesso em: ${result.localFilePath}"
                }
                recordNotification(
                    title = "Backup Concluído",
                    message = msg
                )
            }
            onResult(result)
        }
    }

    fun restoreBackup(jsonContent: String, onResult: (Boolean, String) -> Unit) {
        if (!isAdminAuthorized()) {
            onResult(false, "Apenas administradores podem restaurar backups.")
            return
        }
        viewModelScope.launch {
            val success = repository.restoreFromJsonString(jsonContent)
            if (success) {
                val ws = activeCloudWorkspace()
                if (ws != null) {
                    val syncRes = cloudSync?.syncSnapshotToWorkspace(ws, repository.snapshotForMigration())
                    if (syncRes?.isFailure == true) {
                        onResult(false, "Restaurado localmente, mas falhou ao sincronizar com a nuvem.")
                        return@launch
                    }
                }
                recordNotification(
                    title = "Backup Restaurado",
                    message = "Dados restaurados com sucesso a partir do arquivo JSON."
                )
                onResult(true, "Dados restaurados e sincronizados com sucesso!")
            } else {
                onResult(false, "Erro ao restaurar o arquivo JSON. Verifique o formato.")
            }
        }
    }

    fun getLocalBackupFiles(): List<java.io.File> {
        return BackupManager.getBackupFiles(getApplication())
    }
}
