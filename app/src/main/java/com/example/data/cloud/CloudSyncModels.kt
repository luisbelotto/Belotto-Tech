package com.example.data.cloud

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class TeamRole(val label: String) {
    ADMIN("Administrador"),
    MEMBER("Equipe");

    val isAdmin: Boolean get() = this == ADMIN

    companion object {
        fun fromRaw(raw: String?): TeamRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEMBER
    }
}

data class WorkspaceMemberInfo(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val role: TeamRole = TeamRole.MEMBER
)

data class WorkspaceInfo(
    val workspaceId: String = "",
    val name: String = "",
    val ownerUid: String = "",
    val inviteCode: String = "",
    val memberUids: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    val membersInfo: List<WorkspaceMemberInfo> = emptyList()
) {
    fun roleFor(uid: String): TeamRole =
        if (uid == ownerUid || uid in adminUids) TeamRole.ADMIN else TeamRole.MEMBER
}

data class WorkspaceInviteInfo(
    val inviteCode: String = "",
    val workspaceId: String = "",
    val workspaceName: String = "",
    val ownerUid: String = "",
    val adminUids: List<String> = emptyList(),
    val active: Boolean = true
)

data class WorkspaceJoinRequest(
    val requesterUid: String = "",
    val email: String = "",
    val displayName: String = "",
    val inviteCode: String = "",
    val status: String = "PENDING",
    val adminUids: List<String> = emptyList()
)

data class UserWorkspaceLink(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val activeWorkspaceId: String = "",
    val role: TeamRole = TeamRole.MEMBER
)

enum class CloudSyncStatus(val label: String) {
    DISCONNECTED("Desconectado"),
    SYNCING("Sincronizando..."),
    SYNCED("Sincronizado em nuvem"),
    OFFLINE_OR_ERROR("Offline (cache local ativo)")
}

sealed interface CloudSessionState {
    data object Loading : CloudSessionState
    data class NeedsWorkspaceSetup(
        val userUid: String,
        val email: String,
        val displayName: String,
        val pendingWorkspaceId: String? = null,
        val pendingWorkspaceName: String? = null,
        val pendingInviteCode: String? = null,
        val pendingStatus: String? = null
    ) : CloudSessionState
    data class Migrating(
        val message: String,
        val completedSteps: Int,
        val totalSteps: Int
    ) : CloudSessionState
    data class Ready(
        val workspace: WorkspaceInfo,
        val currentRole: TeamRole,
        val syncStatus: CloudSyncStatus = CloudSyncStatus.SYNCED,
        val pendingJoinRequests: List<WorkspaceJoinRequest> = emptyList()
    ) : CloudSessionState
    data class Error(val message: String) : CloudSessionState
}

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?,
    auth: FirebaseAuth = FirebaseAuth.getInstance()
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = auth.currentUser
    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

fun unwrapFirestoreError(error: Throwable): Throwable {
    val firestoreError = generateSequence(error) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
    if (firestoreError == null && error is CancellationException) {
        throw error
    }
    return firestoreError ?: error
}
