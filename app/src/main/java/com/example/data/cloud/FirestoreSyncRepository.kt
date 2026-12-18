package com.example.data.cloud

import android.content.Context
import com.example.R
import com.example.data.model.*
import com.example.data.repository.AppNotification
import com.example.data.repository.LocalDatabaseSnapshot
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

sealed interface JoinRequestOutcome {
    data class Requested(
        val workspaceId: String,
        val workspaceName: String,
        val inviteCode: String
    ) : JoinRequestOutcome
}

class FirestoreSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val knownDocPaths: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private val secureRandom = SecureRandom()

    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: error("Sessão Google não autenticada.")

    private fun workspaceDoc(workspaceId: String): DocumentReference =
        db.collection("workspaces").document(workspaceId)

    private fun userDoc(uid: String): DocumentReference =
        db.collection("users").document(uid)

    private fun inviteDoc(code: String): DocumentReference =
        db.collection("workspaceInvites").document(code)

    private fun generateInviteCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val suffix = buildString {
            repeat(6) {
                append(alphabet[secureRandom.nextInt(alphabet.length)])
            }
        }
        return "BLT-$suffix"
    }

    suspend fun ensureUserProfile(
        uid: String,
        email: String,
        displayName: String
    ): Result<UserWorkspaceLink> = try {
        val activeUid = requireUserId()
        check(activeUid == uid) { "Usuário autenticado divergente." }
        val ref = userDoc(uid)
        val snap = ref.get().await()
        val safeEmail = email.ifBlank { "${uid}@google.user" }.take(200)
        val safeName = displayName.ifBlank { safeEmail.substringBefore("@") }.ifBlank { "Usuário" }.take(120)
        if (!snap.exists()) {
            val payload = mapOf(
                "uid" to uid,
                "email" to safeEmail,
                "displayName" to safeName,
                "activeWorkspaceId" to "",
                "role" to TeamRole.MEMBER.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(
                UserWorkspaceLink(
                    uid = uid,
                    email = safeEmail,
                    displayName = safeName,
                    activeWorkspaceId = "",
                    role = TeamRole.MEMBER
                )
            )
        } else {
            val existingWorkspaceId = snap.getString("activeWorkspaceId").orEmpty()
            val existingRole = TeamRole.fromRaw(snap.getString("role"))
            if (snap.getString("email") != safeEmail || snap.getString("displayName") != safeName) {
                ref.update(
                    mapOf(
                        "email" to safeEmail,
                        "displayName" to safeName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(
                UserWorkspaceLink(
                    uid = uid,
                    email = safeEmail,
                    displayName = safeName,
                    activeWorkspaceId = existingWorkspaceId,
                    role = existingRole
                )
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "users/$uid", auth)
        Result.failure(e)
    }

    fun observeUserProfile(uid: String): Flow<UserWorkspaceLink?> =
        userDoc(uid).snapshots().map { snap ->
            if (!snap.exists()) {
                null
            } else {
                UserWorkspaceLink(
                    uid = snap.getString("uid").orEmpty().ifBlank { uid },
                    email = snap.getString("email").orEmpty(),
                    displayName = snap.getString("displayName").orEmpty(),
                    activeWorkspaceId = snap.getString("activeWorkspaceId").orEmpty(),
                    role = TeamRole.fromRaw(snap.getString("role"))
                )
            }
        }

    fun observeWorkspace(workspaceId: String): Flow<WorkspaceInfo?> =
        workspaceDoc(workspaceId).snapshots().map { snap ->
            FirestoreSyncMappers.snapshotToWorkspace(snap)
        }

    fun observeMyJoinRequest(workspaceId: String, uid: String): Flow<WorkspaceJoinRequest?> =
        workspaceDoc(workspaceId).collection("joinRequests").document(uid)
            .snapshots()
            .map { snap -> FirestoreSyncMappers.snapshotToJoinRequest(snap) }

    fun observePendingJoinRequests(workspaceId: String, adminUid: String): Flow<List<WorkspaceJoinRequest>> =
        workspaceDoc(workspaceId).collection("joinRequests")
            .whereArrayContains("adminUids", adminUid)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { FirestoreSyncMappers.snapshotToJoinRequest(it) }
                    .filter { it.status == "PENDING" }
            }

    // ==================== CREATE WORKSPACE + AUTO MIGRATE ====================
    suspend fun createWorkspaceAndMigrate(
        uid: String,
        email: String,
        displayName: String,
        workspaceName: String,
        snapshot: LocalDatabaseSnapshot,
        onProgress: (message: String, completed: Int, total: Int) -> Unit
    ): Result<WorkspaceInfo> = try {
        val activeUid = requireUserId()
        check(activeUid == uid) { "Usuário autenticado divergente." }

        val workspaceId = "ws_" + UUID.randomUUID().toString().replace("-", "").take(14)
        val inviteCode = generateInviteCode()
        val safeName = workspaceName.trim().ifBlank { "Belotto Informática" }.take(120)
        val safeEmail = email.ifBlank { "${uid}@google.user" }.take(200)
        val safeDisplay = displayName.ifBlank { safeEmail.substringBefore("@") }.ifBlank { "Administrador" }.take(120)

        val membersInfoList = listOf(
            mapOf(
                "uid" to uid,
                "name" to safeDisplay,
                "email" to safeEmail,
                "role" to TeamRole.ADMIN.name
            )
        )
        val adminUids = listOf(uid)
        val memberUids = listOf(uid)

        val wsPayload = mapOf(
            "name" to safeName,
            "ownerUid" to uid,
            "inviteCode" to inviteCode,
            "memberUids" to memberUids,
            "adminUids" to adminUids,
            "membersInfo" to membersInfoList,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val invitePayload = mapOf(
            "workspaceId" to workspaceId,
            "workspaceName" to safeName,
            "ownerUid" to uid,
            "adminUids" to adminUids,
            "active" to true,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        val ops = mutableListOf<Pair<DocumentReference, Map<String, Any>>>()
        val wsRef = workspaceDoc(workspaceId)
        ops.add(wsRef to wsPayload)
        ops.add(inviteDoc(inviteCode) to invitePayload)

        ops.add(
            wsRef.collection("settings").document("companyPublic") to
                FirestoreSyncMappers.companyPublicToMap(
                    snapshot.companyProfile,
                    memberUids,
                    adminUids,
                    isCreate = true
                )
        )
        ops.add(
            wsRef.collection("settings").document("billingPrivate") to
                FirestoreSyncMappers.billingPrivateToMap(
                    snapshot.companyProfile,
                    adminUids,
                    isCreate = true
                )
        )

        snapshot.clients.forEach { c ->
            ops.add(
                wsRef.collection("clients").document("client_${c.id}") to
                    FirestoreSyncMappers.clientToMap(c, memberUids, isCreate = true)
            )
        }
        snapshot.tickets.forEach { t ->
            ops.add(
                wsRef.collection("tickets").document("ticket_${t.id}") to
                    FirestoreSyncMappers.ticketToMap(t, memberUids, isCreate = true)
            )
        }
        snapshot.quotes.forEach { q ->
            ops.add(
                wsRef.collection("quotes").document("quote_${q.id}") to
                    FirestoreSyncMappers.quoteToMap(q, memberUids, isCreate = true)
            )
        }
        snapshot.notifications.take(100).forEach { n ->
            ops.add(
                wsRef.collection("notifications").document("notif_${n.id}") to
                    FirestoreSyncMappers.notificationToMap(n, memberUids, isCreate = true)
            )
        }
        snapshot.contracts.forEach { ctr ->
            ops.add(
                wsRef.collection("contracts").document("contract_${ctr.id}") to
                    FirestoreSyncMappers.contractToMap(ctr, adminUids, isCreate = true)
            )
        }
        snapshot.contractInvoices.forEach { inv ->
            ops.add(
                wsRef.collection("contractInvoices").document("invoice_${inv.id}") to
                    FirestoreSyncMappers.contractInvoiceToMap(inv, adminUids, isCreate = true)
            )
        }
        snapshot.sales.forEach { sale ->
            ops.add(
                wsRef.collection("sales").document("sale_${sale.id}") to
                    FirestoreSyncMappers.saleToMap(sale, adminUids, isCreate = true)
            )
        }
        snapshot.costs.forEach { cost ->
            ops.add(
                wsRef.collection("costs").document("cost_${cost.id}") to
                    FirestoreSyncMappers.costToMap(cost, adminUids, isCreate = true)
            )
        }

        val chunks = ops.chunked(320)
        val totalChunks = (chunks.size + 1).coerceAtLeast(1)
        chunks.forEachIndexed { idx, chunk ->
            onProgress("Enviando dados para a nuvem (${idx + 1}/$totalChunks)...", idx + 1, totalChunks)
            val batch = db.batch()
            chunk.forEach { (ref, payload) ->
                batch.set(ref, payload)
                knownDocPaths.add(ref.path)
            }
            batch.commit().await()
        }

        onProgress("Finalizando vínculo da equipe...", totalChunks, totalChunks)
        userDoc(uid).update(
            mapOf(
                "activeWorkspaceId" to workspaceId,
                "role" to TeamRole.ADMIN.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()

        Result.success(
            WorkspaceInfo(
                workspaceId = workspaceId,
                name = safeName,
                ownerUid = uid,
                inviteCode = inviteCode,
                memberUids = memberUids,
                adminUids = adminUids,
                membersInfo = listOf(
                    WorkspaceMemberInfo(
                        uid = uid,
                        name = safeDisplay,
                        email = safeEmail,
                        role = TeamRole.ADMIN
                    )
                )
            )
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "workspaces", auth)
        Result.failure(e)
    }

    // ==================== JOIN WORKSPACE BY CODE ====================
    suspend fun requestJoinWorkspaceByCode(
        uid: String,
        email: String,
        displayName: String,
        rawCode: String
    ): Result<JoinRequestOutcome> {
        return try {
        val activeUid = requireUserId()
        check(activeUid == uid) { "Usuário autenticado divergente." }
        val cleanCode = rawCode.trim().uppercase()
        require(cleanCode.length in 4..24) { "Código de convite inválido." }

        val inviteSnap = inviteDoc(cleanCode).get().await()
        if (!inviteSnap.exists() || inviteSnap.getBoolean("active") != true) {
            return Result.failure(IllegalArgumentException("Código de convite não encontrado ou inativo."))
        }
        val workspaceId = inviteSnap.getString("workspaceId").orEmpty()
        val workspaceName = inviteSnap.getString("workspaceName").orEmpty().ifBlank { "Equipe" }
        @Suppress("UNCHECKED_CAST")
        val adminUids = (inviteSnap.get("adminUids") as? List<String>).orEmpty()
        if (workspaceId.isBlank() || adminUids.isEmpty()) {
            return Result.failure(IllegalStateException("Convite inválido ou sem administrador ativo."))
        }

        val safeEmail = email.ifBlank { "${uid}@google.user" }.take(200)
        val safeName = displayName.ifBlank { safeEmail.substringBefore("@") }.ifBlank { "Técnico" }.take(120)

        val joinRef = workspaceDoc(workspaceId).collection("joinRequests").document(uid)
        val existingJoin = try {
            joinRef.get().await()
        } catch (_: Exception) {
            null
        }
        if (existingJoin != null && existingJoin.exists()) {
            joinRef.update(
                mapOf(
                    "email" to safeEmail,
                    "displayName" to safeName,
                    "inviteCode" to cleanCode,
                    "status" to "PENDING",
                    "adminUids" to adminUids,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            joinRef.set(
                mapOf(
                    "requesterUid" to uid,
                    "email" to safeEmail,
                    "displayName" to safeName,
                    "inviteCode" to cleanCode,
                    "status" to "PENDING",
                    "adminUids" to adminUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }

        Result.success(
            JoinRequestOutcome.Requested(
                workspaceId = workspaceId,
                workspaceName = workspaceName,
                inviteCode = cleanCode
            )
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "workspaceInvites/$rawCode", auth)
        Result.failure(e)
    }
    }

    suspend fun activateJoinedWorkspace(
        uid: String,
        workspaceId: String
    ): Result<Unit> = try {
        val activeUid = requireUserId()
        check(activeUid == uid)
        userDoc(uid).update(
            mapOf(
                "activeWorkspaceId" to workspaceId,
                "role" to TeamRole.MEMBER.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/$uid", auth)
        Result.failure(e)
    }

    // ==================== ADMIN MEMBER & PERMISSION MANAGEMENT ====================
    suspend fun approveJoinRequest(
        workspace: WorkspaceInfo,
        request: WorkspaceJoinRequest
    ): Result<Unit> = try {
        val activeUid = requireUserId()
        check(activeUid in workspace.adminUids || activeUid == workspace.ownerUid) {
            "Apenas administradores podem aprovar integrantes."
        }
        val newMemberUids = (workspace.memberUids + request.requesterUid).distinct().take(25)
        val newMembersInfo = (
            workspace.membersInfo.filter { it.uid != request.requesterUid } +
                WorkspaceMemberInfo(
                    uid = request.requesterUid,
                    name = request.displayName.ifBlank { "Técnico" },
                    email = request.email,
                    role = TeamRole.MEMBER
                )
            ).take(25)

        val wsRef = workspaceDoc(workspace.workspaceId)
        wsRef.update(
            mapOf(
                "memberUids" to newMemberUids,
                "membersInfo" to newMembersInfo.map {
                    mapOf(
                        "uid" to it.uid,
                        "name" to it.name,
                        "email" to it.email,
                        "role" to it.role.name
                    )
                },
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()

        propagateMemberUidsToOperationalDocs(workspace.workspaceId, activeUid, newMemberUids)

        wsRef.collection("joinRequests").document(request.requesterUid).update(
            mapOf(
                "status" to "APPROVED",
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()

        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "workspaces/${workspace.workspaceId}/joinRequests/${request.requesterUid}", auth)
        Result.failure(e)
    }

    suspend fun rejectJoinRequest(
        workspace: WorkspaceInfo,
        requesterUid: String
    ): Result<Unit> = try {
        val activeUid = requireUserId()
        check(activeUid in workspace.adminUids || activeUid == workspace.ownerUid)
        workspaceDoc(workspace.workspaceId)
            .collection("joinRequests")
            .document(requesterUid)
            .update(
                mapOf(
                    "status" to "REJECTED",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "workspaces/${workspace.workspaceId}/joinRequests/$requesterUid", auth)
        Result.failure(e)
    }

    suspend fun updateMemberRole(
        workspace: WorkspaceInfo,
        targetUid: String,
        newRole: TeamRole
    ): Result<Unit> = try {
        val activeUid = requireUserId()
        check(activeUid in workspace.adminUids || activeUid == workspace.ownerUid) {
            "Apenas administradores podem alterar permissões."
        }
        require(targetUid != workspace.ownerUid || newRole == TeamRole.ADMIN) {
            "O proprietário principal da equipe sempre permanece Administrador."
        }

        val updatedAdminUids = if (newRole == TeamRole.ADMIN) {
            (workspace.adminUids + targetUid).distinct().take(25)
        } else {
            workspace.adminUids.filter { it != targetUid && it == workspace.ownerUid || (it != targetUid) }.distinct()
                .let { list -> if (workspace.ownerUid !in list) (listOf(workspace.ownerUid) + list).distinct() else list }
        }
        val updatedMembersInfo = workspace.membersInfo.map {
            if (it.uid == targetUid) it.copy(role = newRole) else it
        }

        val wsRef = workspaceDoc(workspace.workspaceId)
        wsRef.update(
            mapOf(
                "adminUids" to updatedAdminUids,
                "membersInfo" to updatedMembersInfo.map {
                    mapOf(
                        "uid" to it.uid,
                        "name" to it.name,
                        "email" to it.email,
                        "role" to it.role.name
                    )
                },
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()

        inviteDoc(workspace.inviteCode).update(
            mapOf(
                "adminUids" to updatedAdminUids,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()

        propagateAdminUidsToRestrictedDocs(workspace.workspaceId, activeUid, updatedAdminUids)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "workspaces/${workspace.workspaceId}", auth)
        Result.failure(e)
    }

    suspend fun removeMember(
        workspace: WorkspaceInfo,
        targetUid: String
    ): Result<Unit> = try {
        val activeUid = requireUserId()
        check(activeUid in workspace.adminUids || activeUid == workspace.ownerUid)
        require(targetUid != workspace.ownerUid) { "Não é possível remover o proprietário da equipe." }

        val updatedMemberUids = workspace.memberUids.filter { it != targetUid }
            .let { if (workspace.ownerUid !in it) listOf(workspace.ownerUid) + it else it }
        val updatedAdminUids = workspace.adminUids.filter { it != targetUid }
            .let { if (workspace.ownerUid !in it) listOf(workspace.ownerUid) + it else it }
        val updatedMembersInfo = workspace.membersInfo.filter { it.uid != targetUid }

        val wsRef = workspaceDoc(workspace.workspaceId)
        wsRef.update(
            mapOf(
                "memberUids" to updatedMemberUids,
                "adminUids" to updatedAdminUids,
                "membersInfo" to updatedMembersInfo.map {
                    mapOf(
                        "uid" to it.uid,
                        "name" to it.name,
                        "email" to it.email,
                        "role" to it.role.name
                    )
                },
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()

        inviteDoc(workspace.inviteCode).update(
            mapOf(
                "adminUids" to updatedAdminUids,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()

        propagateMemberUidsToOperationalDocs(workspace.workspaceId, activeUid, updatedMemberUids)
        propagateAdminUidsToRestrictedDocs(workspace.workspaceId, activeUid, updatedAdminUids)
        try {
            wsRef.collection("joinRequests").document(targetUid).delete().await()
        } catch (_: Exception) {
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "workspaces/${workspace.workspaceId}", auth)
        Result.failure(e)
    }

    suspend fun regenerateInviteCode(workspace: WorkspaceInfo): Result<String> = try {
        val activeUid = requireUserId()
        check(activeUid in workspace.adminUids || activeUid == workspace.ownerUid)
        val newCode = generateInviteCode()
        val batch = db.batch()
        batch.set(
            inviteDoc(newCode),
            mapOf(
                "workspaceId" to workspace.workspaceId,
                "workspaceName" to workspace.name,
                "ownerUid" to workspace.ownerUid,
                "adminUids" to workspace.adminUids,
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.update(
            workspaceDoc(workspace.workspaceId),
            mapOf(
                "inviteCode" to newCode,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        try {
            if (workspace.inviteCode.isNotBlank() && workspace.inviteCode != newCode) {
                inviteDoc(workspace.inviteCode).update(
                    mapOf("active" to false, "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            }
        } catch (_: Exception) {
        }
        Result.success(newCode)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "workspaceInvites", auth)
        Result.failure(e)
    }

    private suspend fun propagateMemberUidsToOperationalDocs(
        workspaceId: String,
        currentUid: String,
        memberUids: List<String>
    ) {
        val wsRef = workspaceDoc(workspaceId)
        val docRefsToUpdate = mutableListOf<DocumentReference>()
        val collections = listOf("clients", "tickets", "quotes", "notifications")
        for (colName in collections) {
            val snap = wsRef.collection(colName)
                .whereArrayContains("memberUids", currentUid)
                .get()
                .await()
            snap.documents.forEach { docRefsToUpdate.add(it.reference) }
        }
        val publicSettingsRef = wsRef.collection("settings").document("companyPublic")
        val publicSnap = publicSettingsRef.get().await()
        if (publicSnap.exists()) {
            docRefsToUpdate.add(publicSettingsRef)
        }
        docRefsToUpdate.chunked(320).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { ref ->
                batch.update(
                    ref,
                    mapOf(
                        "memberUids" to memberUids,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
        }
    }

    private suspend fun propagateAdminUidsToRestrictedDocs(
        workspaceId: String,
        currentAdminUid: String,
        adminUids: List<String>
    ) {
        val wsRef = workspaceDoc(workspaceId)
        val docRefsToUpdate = mutableListOf<DocumentReference>()
        val restrictedCols = listOf("contracts", "contractInvoices", "sales", "costs", "joinRequests")
        for (colName in restrictedCols) {
            val snap = wsRef.collection(colName)
                .whereArrayContains("adminUids", currentAdminUid)
                .get()
                .await()
            snap.documents.forEach { docRefsToUpdate.add(it.reference) }
        }
        val publicRef = wsRef.collection("settings").document("companyPublic")
        if (publicRef.get().await().exists()) docRefsToUpdate.add(publicRef)
        val billingRef = wsRef.collection("settings").document("billingPrivate")
        if (billingRef.get().await().exists()) docRefsToUpdate.add(billingRef)

        docRefsToUpdate.chunked(320).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { ref ->
                batch.update(
                    ref,
                    mapOf(
                        "adminUids" to adminUids,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
        }
    }

    // ==================== OBSERVERS (ALIGNED WITH SECURITY RULES) ====================
    fun observeClients(workspaceId: String, uid: String): Flow<List<Client>> =
        workspaceDoc(workspaceId).collection("clients")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    knownDocPaths.add(doc.reference.path)
                    FirestoreSyncMappers.snapshotToClient(doc)
                }
            }

    fun observeTickets(workspaceId: String, uid: String): Flow<List<Ticket>> =
        workspaceDoc(workspaceId).collection("tickets")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    knownDocPaths.add(doc.reference.path)
                    FirestoreSyncMappers.snapshotToTicket(doc)
                }.sortedByDescending { it.createdAt }
            }

    fun observeQuotes(workspaceId: String, uid: String): Flow<List<Quote>> =
        workspaceDoc(workspaceId).collection("quotes")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    knownDocPaths.add(doc.reference.path)
                    FirestoreSyncMappers.snapshotToQuote(doc)
                }.sortedByDescending { it.createdAt }
            }

    fun observeNotifications(workspaceId: String, uid: String): Flow<List<AppNotification>> =
        workspaceDoc(workspaceId).collection("notifications")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    knownDocPaths.add(doc.reference.path)
                    FirestoreSyncMappers.snapshotToNotification(doc)
                }.sortedByDescending { it.timestamp }
            }

    fun observeCompanyPublic(workspaceId: String) =
        workspaceDoc(workspaceId).collection("settings").document("companyPublic")
            .snapshots()
            .map { doc ->
                if (doc.exists()) knownDocPaths.add(doc.reference.path)
                doc
            }

    // ADMIN ONLY OBSERVERS
    fun observeCompanyBilling(workspaceId: String) =
        workspaceDoc(workspaceId).collection("settings").document("billingPrivate")
            .snapshots()
            .map { doc ->
                if (doc.exists()) knownDocPaths.add(doc.reference.path)
                doc
            }

    fun observeContracts(workspaceId: String, adminUid: String): Flow<List<ClientContract>> =
        workspaceDoc(workspaceId).collection("contracts")
            .whereArrayContains("adminUids", adminUid)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    knownDocPaths.add(doc.reference.path)
                    FirestoreSyncMappers.snapshotToContract(doc)
                }.sortedByDescending { it.createdAt }
            }

    fun observeContractInvoices(workspaceId: String, adminUid: String): Flow<List<ContractInvoice>> =
        workspaceDoc(workspaceId).collection("contractInvoices")
            .whereArrayContains("adminUids", adminUid)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    knownDocPaths.add(doc.reference.path)
                    FirestoreSyncMappers.snapshotToContractInvoice(doc)
                }.sortedByDescending { it.createdAt }
            }

    fun observeSales(workspaceId: String, adminUid: String): Flow<List<Sale>> =
        workspaceDoc(workspaceId).collection("sales")
            .whereArrayContains("adminUids", adminUid)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    knownDocPaths.add(doc.reference.path)
                    FirestoreSyncMappers.snapshotToSale(doc)
                }.sortedByDescending { it.saleDate }
            }

    fun observeCosts(workspaceId: String, adminUid: String): Flow<List<FinancialCost>> =
        workspaceDoc(workspaceId).collection("costs")
            .whereArrayContains("adminUids", adminUid)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    knownDocPaths.add(doc.reference.path)
                    FirestoreSyncMappers.snapshotToCost(doc)
                }.sortedByDescending { it.costDate }
            }

    // ==================== UPSERT & DELETE MUTATIONS ====================
    private suspend fun upsertDocument(
        docRef: DocumentReference,
        createMapProvider: () -> Map<String, Any>,
        updateMapProvider: () -> Map<String, Any>
    ): Result<Unit> = try {
        requireUserId()
        if (docRef.path in knownDocPaths) {
            try {
                docRef.update(updateMapProvider()).await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                    docRef.set(createMapProvider()).await()
                    knownDocPaths.add(docRef.path)
                } else {
                    throw e
                }
            }
        } else {
            val snap = docRef.get().await()
            if (snap.exists()) {
                knownDocPaths.add(docRef.path)
                docRef.update(updateMapProvider()).await()
            } else {
                docRef.set(createMapProvider()).await()
                knownDocPaths.add(docRef.path)
            }
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, docRef.path, auth)
        Result.failure(e)
    }

    private suspend fun deleteDocument(docRef: DocumentReference): Result<Unit> = try {
        requireUserId()
        docRef.delete().await()
        knownDocPaths.remove(docRef.path)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, docRef.path, auth)
        Result.failure(e)
    }

    suspend fun saveClient(workspace: WorkspaceInfo, client: Client): Result<Unit> {
        val ref = workspaceDoc(workspace.workspaceId).collection("clients").document("client_${client.id}")
        return upsertDocument(
            ref,
            { FirestoreSyncMappers.clientToMap(client, workspace.memberUids, isCreate = true) },
            { FirestoreSyncMappers.clientToMap(client, workspace.memberUids, isCreate = false) }
        )
    }

    suspend fun deleteClient(workspaceId: String, clientId: Long): Result<Unit> =
        deleteDocument(workspaceDoc(workspaceId).collection("clients").document("client_$clientId"))

    suspend fun saveTicket(workspace: WorkspaceInfo, ticket: Ticket): Result<Unit> {
        val ref = workspaceDoc(workspace.workspaceId).collection("tickets").document("ticket_${ticket.id}")
        return upsertDocument(
            ref,
            { FirestoreSyncMappers.ticketToMap(ticket, workspace.memberUids, isCreate = true) },
            { FirestoreSyncMappers.ticketToMap(ticket, workspace.memberUids, isCreate = false) }
        )
    }

    suspend fun deleteTicket(workspaceId: String, ticketId: Long): Result<Unit> =
        deleteDocument(workspaceDoc(workspaceId).collection("tickets").document("ticket_$ticketId"))

    suspend fun saveQuote(workspace: WorkspaceInfo, quote: Quote): Result<Unit> {
        val ref = workspaceDoc(workspace.workspaceId).collection("quotes").document("quote_${quote.id}")
        return upsertDocument(
            ref,
            { FirestoreSyncMappers.quoteToMap(quote, workspace.memberUids, isCreate = true) },
            { FirestoreSyncMappers.quoteToMap(quote, workspace.memberUids, isCreate = false) }
        )
    }

    suspend fun deleteQuote(workspaceId: String, quoteId: Long): Result<Unit> =
        deleteDocument(workspaceDoc(workspaceId).collection("quotes").document("quote_$quoteId"))

    suspend fun saveNotification(workspace: WorkspaceInfo, notif: AppNotification): Result<Unit> {
        val ref = workspaceDoc(workspace.workspaceId).collection("notifications").document("notif_${notif.id}")
        return upsertDocument(
            ref,
            { FirestoreSyncMappers.notificationToMap(notif, workspace.memberUids, isCreate = true) },
            { FirestoreSyncMappers.notificationToMap(notif, workspace.memberUids, isCreate = false) }
        )
    }

    suspend fun saveCompanyProfile(workspace: WorkspaceInfo, profile: CompanyProfile): Result<Unit> {
        val activeUid = requireUserId()
        check(activeUid in workspace.adminUids || activeUid == workspace.ownerUid) {
            "Apenas administradores podem alterar dados da empresa."
        }
        val publicRef = workspaceDoc(workspace.workspaceId).collection("settings").document("companyPublic")
        val billingRef = workspaceDoc(workspace.workspaceId).collection("settings").document("billingPrivate")
        val r1 = upsertDocument(
            publicRef,
            { FirestoreSyncMappers.companyPublicToMap(profile, workspace.memberUids, workspace.adminUids, isCreate = true) },
            { FirestoreSyncMappers.companyPublicToMap(profile, workspace.memberUids, workspace.adminUids, isCreate = false) }
        )
        if (r1.isFailure) return r1
        return upsertDocument(
            billingRef,
            { FirestoreSyncMappers.billingPrivateToMap(profile, workspace.adminUids, isCreate = true) },
            { FirestoreSyncMappers.billingPrivateToMap(profile, workspace.adminUids, isCreate = false) }
        )
    }

    suspend fun saveContract(workspace: WorkspaceInfo, contract: ClientContract): Result<Unit> {
        val ref = workspaceDoc(workspace.workspaceId).collection("contracts").document("contract_${contract.id}")
        return upsertDocument(
            ref,
            { FirestoreSyncMappers.contractToMap(contract, workspace.adminUids, isCreate = true) },
            { FirestoreSyncMappers.contractToMap(contract, workspace.adminUids, isCreate = false) }
        )
    }

    suspend fun deleteContract(workspaceId: String, contractId: Long): Result<Unit> =
        deleteDocument(workspaceDoc(workspaceId).collection("contracts").document("contract_$contractId"))

    suspend fun saveContractInvoice(workspace: WorkspaceInfo, invoice: ContractInvoice): Result<Unit> {
        val ref = workspaceDoc(workspace.workspaceId).collection("contractInvoices").document("invoice_${invoice.id}")
        return upsertDocument(
            ref,
            { FirestoreSyncMappers.contractInvoiceToMap(invoice, workspace.adminUids, isCreate = true) },
            { FirestoreSyncMappers.contractInvoiceToMap(invoice, workspace.adminUids, isCreate = false) }
        )
    }

    suspend fun deleteContractInvoice(workspaceId: String, invoiceId: Long): Result<Unit> =
        deleteDocument(workspaceDoc(workspaceId).collection("contractInvoices").document("invoice_$invoiceId"))

    suspend fun saveSale(workspace: WorkspaceInfo, sale: Sale): Result<Unit> {
        val ref = workspaceDoc(workspace.workspaceId).collection("sales").document("sale_${sale.id}")
        return upsertDocument(
            ref,
            { FirestoreSyncMappers.saleToMap(sale, workspace.adminUids, isCreate = true) },
            { FirestoreSyncMappers.saleToMap(sale, workspace.adminUids, isCreate = false) }
        )
    }

    suspend fun deleteSale(workspaceId: String, saleId: Long): Result<Unit> =
        deleteDocument(workspaceDoc(workspaceId).collection("sales").document("sale_$saleId"))

    suspend fun saveCost(workspace: WorkspaceInfo, cost: FinancialCost): Result<Unit> {
        val ref = workspaceDoc(workspace.workspaceId).collection("costs").document("cost_${cost.id}")
        return upsertDocument(
            ref,
            { FirestoreSyncMappers.costToMap(cost, workspace.adminUids, isCreate = true) },
            { FirestoreSyncMappers.costToMap(cost, workspace.adminUids, isCreate = false) }
        )
    }

    suspend fun deleteCost(workspaceId: String, costId: Long): Result<Unit> =
        deleteDocument(workspaceDoc(workspaceId).collection("costs").document("cost_$costId"))

    suspend fun deleteNotification(workspaceId: String, notificationId: Long): Result<Unit> =
        deleteDocument(workspaceDoc(workspaceId).collection("notifications").document("notif_$notificationId"))

    suspend fun syncSnapshotToWorkspace(
        workspace: WorkspaceInfo,
        snapshot: LocalDatabaseSnapshot
    ): Result<Unit> = try {
        val activeUid = requireUserId()
        check(activeUid in workspace.adminUids || activeUid == workspace.ownerUid) {
            "Apenas administradores podem restaurar backup para a equipe."
        }
        val wsRef = workspaceDoc(workspace.workspaceId)
        val ops = mutableListOf<Triple<DocumentReference, Map<String, Any>, Boolean>>()
        val pubRef = wsRef.collection("settings").document("companyPublic")
        val pubCreate = pubRef.path !in knownDocPaths
        ops.add(
            Triple(
                pubRef,
                FirestoreSyncMappers.companyPublicToMap(snapshot.companyProfile, workspace.memberUids, workspace.adminUids, isCreate = pubCreate),
                pubCreate
            )
        )
        val billRef = wsRef.collection("settings").document("billingPrivate")
        val billCreate = billRef.path !in knownDocPaths
        ops.add(
            Triple(
                billRef,
                FirestoreSyncMappers.billingPrivateToMap(snapshot.companyProfile, workspace.adminUids, isCreate = billCreate),
                billCreate
            )
        )
        snapshot.clients.forEach { c ->
            val ref = wsRef.collection("clients").document("client_${c.id}")
            val isCreate = ref.path !in knownDocPaths
            ops.add(Triple(ref, FirestoreSyncMappers.clientToMap(c, workspace.memberUids, isCreate = isCreate), isCreate))
        }
        snapshot.tickets.forEach { t ->
            val ref = wsRef.collection("tickets").document("ticket_${t.id}")
            val isCreate = ref.path !in knownDocPaths
            ops.add(Triple(ref, FirestoreSyncMappers.ticketToMap(t, workspace.memberUids, isCreate = isCreate), isCreate))
        }
        snapshot.quotes.forEach { q ->
            val ref = wsRef.collection("quotes").document("quote_${q.id}")
            val isCreate = ref.path !in knownDocPaths
            ops.add(Triple(ref, FirestoreSyncMappers.quoteToMap(q, workspace.memberUids, isCreate = isCreate), isCreate))
        }
        snapshot.contracts.forEach { ctr ->
            val ref = wsRef.collection("contracts").document("contract_${ctr.id}")
            val isCreate = ref.path !in knownDocPaths
            ops.add(Triple(ref, FirestoreSyncMappers.contractToMap(ctr, workspace.adminUids, isCreate = isCreate), isCreate))
        }
        snapshot.contractInvoices.forEach { inv ->
            val ref = wsRef.collection("contractInvoices").document("invoice_${inv.id}")
            val isCreate = ref.path !in knownDocPaths
            ops.add(Triple(ref, FirestoreSyncMappers.contractInvoiceToMap(inv, workspace.adminUids, isCreate = isCreate), isCreate))
        }
        snapshot.sales.forEach { sale ->
            val ref = wsRef.collection("sales").document("sale_${sale.id}")
            val isCreate = ref.path !in knownDocPaths
            ops.add(Triple(ref, FirestoreSyncMappers.saleToMap(sale, workspace.adminUids, isCreate = isCreate), isCreate))
        }
        snapshot.costs.forEach { cost ->
            val ref = wsRef.collection("costs").document("cost_${cost.id}")
            val isCreate = ref.path !in knownDocPaths
            ops.add(Triple(ref, FirestoreSyncMappers.costToMap(cost, workspace.adminUids, isCreate = isCreate), isCreate))
        }
        ops.chunked(320).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { (ref, payload, isCreate) ->
                if (isCreate) {
                    batch.set(ref, payload)
                } else {
                    batch.update(ref, payload)
                }
                knownDocPaths.add(ref.path)
            }
            batch.commit().await()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "workspaces/${workspace.workspaceId}", auth)
        Result.failure(e)
    }
}
