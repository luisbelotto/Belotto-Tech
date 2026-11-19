package com.example.util

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class DriveBackupStatus(
    val isEnabled: Boolean = true,
    val isConnected: Boolean = false,
    val connectedEmail: String = "",
    val folderName: String = GoogleDriveBackupHelper.DRIVE_FOLDER_NAME,
    val lastSyncTimestamp: Long = 0L,
    val lastSyncedFileName: String = "",
    val lastError: String = ""
)

sealed class DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome()
    data class NeedsUserConsent(val pendingIntent: PendingIntent) : DriveAuthOutcome()
    data class Error(val message: String) : DriveAuthOutcome()
}

data class DriveUploadOutcome(
    val success: Boolean,
    val fileId: String = "",
    val fileName: String = "",
    val folderName: String = GoogleDriveBackupHelper.DRIVE_FOLDER_NAME,
    val message: String = "",
    val needsConsentIntent: PendingIntent? = null
)

object GoogleDriveBackupHelper {
    const val DRIVE_FOLDER_NAME = "Backup Belottotech"
    const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
    const val SCOPE_USER_EMAIL = "https://www.googleapis.com/auth/userinfo.email"

    private const val PREFS_NAME = "techdesk_drive_backup_prefs"
    private const val KEY_DRIVE_ENABLED = "drive_backup_enabled"
    private const val KEY_DRIVE_CONNECTED = "drive_connected"
    private const val KEY_CONNECTED_EMAIL = "drive_connected_email"
    private const val KEY_CACHED_FOLDER_ID = "drive_backup_folder_id"
    private const val KEY_LAST_SYNC_AT = "drive_last_sync_at"
    private const val KEY_LAST_FILE_NAME = "drive_last_file_name"
    private const val KEY_LAST_ERROR = "drive_last_error"

    private const val DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files"
    private const val DRIVE_UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files"
    private const val USERINFO_URL = "https://www.googleapis.com/oauth2/v3/userinfo"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getStatus(context: Context): DriveBackupStatus {
        val p = prefs(context)
        return DriveBackupStatus(
            isEnabled = p.getBoolean(KEY_DRIVE_ENABLED, true),
            isConnected = p.getBoolean(KEY_DRIVE_CONNECTED, false),
            connectedEmail = p.getString(KEY_CONNECTED_EMAIL, "").orEmpty(),
            folderName = DRIVE_FOLDER_NAME,
            lastSyncTimestamp = p.getLong(KEY_LAST_SYNC_AT, 0L),
            lastSyncedFileName = p.getString(KEY_LAST_FILE_NAME, "").orEmpty(),
            lastError = p.getString(KEY_LAST_ERROR, "").orEmpty()
        )
    }

    fun setDriveEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DRIVE_ENABLED, enabled).apply()
    }

    fun disconnect(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_DRIVE_CONNECTED, false)
            .putBoolean(KEY_DRIVE_ENABLED, false)
            .remove(KEY_CONNECTED_EMAIL)
            .remove(KEY_CACHED_FOLDER_ID)
            .remove(KEY_LAST_ERROR)
            .apply()
    }

    private fun saveConnectedState(context: Context, email: String?) {
        prefs(context).edit().apply {
            putBoolean(KEY_DRIVE_CONNECTED, true)
            putBoolean(KEY_DRIVE_ENABLED, true)
            if (!email.isNullOrBlank()) {
                putString(KEY_CONNECTED_EMAIL, email)
            }
            remove(KEY_LAST_ERROR)
        }.apply()
    }

    private fun saveLastError(context: Context, message: String) {
        prefs(context).edit().putString(KEY_LAST_ERROR, message).apply()
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    private fun authorizationClient(context: Context) =
        context.findActivity()?.let { Identity.getAuthorizationClient(it) }
            ?: Identity.getAuthorizationClient(context)

    suspend fun authorize(context: Context): DriveAuthOutcome = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val client = authorizationClient(context)

        suspend fun requestWithScopes(scopes: List<Scope>): AuthorizationResult {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(scopes)
                .build()
            return client.authorize(request).awaitTask()
        }

        try {
            val result: AuthorizationResult = try {
                requestWithScopes(listOf(Scope(SCOPE_DRIVE_FILE), Scope(SCOPE_USER_EMAIL)))
            } catch (firstErr: ApiException) {
                if (firstErr.statusCode == 8 || firstErr.statusCode == 10) {
                    Log.w("GoogleDriveBackup", "Retrying authorize with drive.file scope only after ApiException(${firstErr.statusCode})")
                    requestWithScopes(listOf(Scope(SCOPE_DRIVE_FILE)))
                } else {
                    throw firstErr
                }
            }

            if (result.hasResolution()) {
                val pending = result.pendingIntent
                if (pending != null) {
                    DriveAuthOutcome.NeedsUserConsent(pending)
                } else {
                    DriveAuthOutcome.Error("É necessário autorizar o acesso ao Google Drive.")
                }
            } else {
                val token = result.accessToken
                if (!token.isNullOrBlank()) {
                    val existingEmail = getStatus(appContext).connectedEmail
                    val resolvedEmail = if (existingEmail.isBlank()) fetchUserEmail(token) else existingEmail
                    saveConnectedState(appContext, resolvedEmail)
                    DriveAuthOutcome.Authorized(token)
                } else {
                    DriveAuthOutcome.Error("Token de acesso ao Google Drive não retornado.")
                }
            }
        } catch (e: ApiException) {
            Log.e("GoogleDriveBackup", "authorize failed: code=${e.statusCode} msg=${e.message}", e)
            val msg = when (e.statusCode) {
                8 -> "Erro interno do Google Play Services (código 8). Verifique se há uma conta Google ativa no aparelho e tente novamente."
                10 -> "Configuração OAuth Android pendente para esta assinatura no projeto Google Cloud (código 10)."
                7 -> "Sem conexão com a internet para conectar ao Google Drive."
                else -> "Falha na autorização Google (${e.statusCode}): ${e.localizedMessage ?: "erro desconhecido"}"
            }
            saveLastError(appContext, msg)
            DriveAuthOutcome.Error(msg)
        } catch (e: Exception) {
            Log.e("GoogleDriveBackup", "authorize unexpected failure", e)
            val msg = "Erro ao autenticar no Google Drive: ${e.localizedMessage ?: "desconhecido"}"
            saveLastError(appContext, msg)
            DriveAuthOutcome.Error(msg)
        }
    }

    suspend fun handleConsentIntentResult(
        context: Context,
        intent: Intent?,
        resultCode: Int = Activity.RESULT_OK
    ): DriveAuthOutcome =
        withContext(Dispatchers.IO) {
            val appContext = context.applicationContext
            if (resultCode == Activity.RESULT_CANCELED && intent == null) {
                return@withContext DriveAuthOutcome.Error("Autorização cancelada pelo usuário.")
            }
            if (intent == null) {
                return@withContext DriveAuthOutcome.Error("Autorização cancelada pelo usuário.")
            }
            try {
                val result = authorizationClient(context)
                    .getAuthorizationResultFromIntent(intent)
                val token = result.accessToken
                if (!token.isNullOrBlank()) {
                    val email = fetchUserEmail(token)
                    saveConnectedState(appContext, email)
                    DriveAuthOutcome.Authorized(token)
                } else {
                    DriveAuthOutcome.Error("Não foi possível obter acesso ao Google Drive.")
                }
            } catch (e: ApiException) {
                Log.e("GoogleDriveBackup", "getAuthorizationResultFromIntent failed: code=${e.statusCode} msg=${e.message}", e)
                val msg = when (e.statusCode) {
                    16 -> "Autorização cancelada."
                    8 -> "Erro interno ao concluir login no Google Drive (código 8). Verifique sua conta Google no aparelho e tente novamente."
                    10 -> "Assinatura/pacote OAuth Android inválido no Google Cloud (código 10)."
                    else -> "Falha ao concluir login no Google Drive (código ${e.statusCode})."
                }
                saveLastError(appContext, msg)
                DriveAuthOutcome.Error(msg)
            } catch (e: Exception) {
                Log.e("GoogleDriveBackup", "handleConsentIntentResult unexpected error", e)
                val msg = "Erro ao processar resposta do Google Drive: ${e.localizedMessage ?: "desconhecido"}"
                saveLastError(appContext, msg)
                DriveAuthOutcome.Error(msg)
            }
        }

    suspend fun uploadBackupFile(
        context: Context,
        backupFile: File,
        accessTokenOverride: String? = null
    ): DriveUploadOutcome = withContext(Dispatchers.IO) {
        if (!backupFile.exists()) {
            return@withContext DriveUploadOutcome(
                success = false,
                message = "Arquivo de backup local não encontrado."
            )
        }

        val token = if (!accessTokenOverride.isNullOrBlank()) {
            accessTokenOverride
        } else {
            when (val auth = authorize(context)) {
                is DriveAuthOutcome.Authorized -> auth.accessToken
                is DriveAuthOutcome.NeedsUserConsent -> {
                    return@withContext DriveUploadOutcome(
                        success = false,
                        message = "Autorize sua conta Google Drive para enviar o backup.",
                        needsConsentIntent = auth.pendingIntent
                    )
                }
                is DriveAuthOutcome.Error -> {
                    return@withContext DriveUploadOutcome(
                        success = false,
                        message = auth.message
                    )
                }
            }
        }

        try {
            var folderId = findOrCreateBackupFolder(context, token)
            var uploadResult = performMultipartUpload(token, folderId, backupFile)

            // If cached folder was deleted remotely (HTTP 404), clear cache, recreate folder, and retry once
            if (!uploadResult.first && uploadResult.second == 404) {
                prefs(context).edit().remove(KEY_CACHED_FOLDER_ID).apply()
                folderId = findOrCreateBackupFolder(context, token)
                uploadResult = performMultipartUpload(token, folderId, backupFile)
            }

            if (uploadResult.first) {
                val uploadedId = uploadResult.third
                prefs(context).edit()
                    .putLong(KEY_LAST_SYNC_AT, System.currentTimeMillis())
                    .putString(KEY_LAST_FILE_NAME, backupFile.name)
                    .remove(KEY_LAST_ERROR)
                    .apply()
                DriveUploadOutcome(
                    success = true,
                    fileId = uploadedId,
                    fileName = backupFile.name,
                    folderName = DRIVE_FOLDER_NAME,
                    message = "Backup enviado para Google Drive ($DRIVE_FOLDER_NAME)."
                )
            } else {
                val errMsg = if (uploadResult.second == 401) {
                    prefs(context).edit().putBoolean(KEY_DRIVE_CONNECTED, false).apply()
                    "Sessão do Google Drive expirada. Conecte novamente."
                } else {
                    "Falha no envio ao Drive (HTTP ${uploadResult.second}): ${uploadResult.third}"
                }
                saveLastError(context, errMsg)
                DriveUploadOutcome(success = false, message = errMsg)
            }
        } catch (e: Exception) {
            val errMsg = "Erro ao enviar backup para o Google Drive: ${e.localizedMessage ?: "sem conexão"}"
            saveLastError(context, errMsg)
            DriveUploadOutcome(success = false, message = errMsg)
        }
    }

    internal fun buildFolderSearchQuery(folderName: String = DRIVE_FOLDER_NAME): String {
        val escaped = folderName.replace("'", "\\'")
        return "name='$escaped' and mimeType='application/vnd.google-apps.folder' and trashed=false"
    }

    internal fun buildMultipartUploadBody(
        fileName: String,
        folderId: String,
        fileBytes: ByteArray,
        boundary: String
    ): ByteArray {
        val metadataJson = JSONObject().apply {
            put("name", fileName)
            put("mimeType", "application/json")
            put("parents", JSONArray().apply { put(folderId) })
        }.toString()

        val output = ByteArrayOutputStream()
        fun writeAscii(text: String) {
            output.write(text.toByteArray(StandardCharsets.UTF_8))
        }

        writeAscii("--$boundary\r\n")
        writeAscii("Content-Type: application/json; charset=UTF-8\r\n\r\n")
        writeAscii(metadataJson)
        writeAscii("\r\n--$boundary\r\n")
        writeAscii("Content-Type: application/json; charset=UTF-8\r\n\r\n")
        output.write(fileBytes)
        writeAscii("\r\n--$boundary--\r\n")

        return output.toByteArray()
    }

    private fun findOrCreateBackupFolder(context: Context, accessToken: String): String {
        val p = prefs(context)
        val cachedId = p.getString(KEY_CACHED_FOLDER_ID, null)
        if (!cachedId.isNullOrBlank()) {
            val checkResp = executeJsonRequest(
                url = "$DRIVE_FILES_URL/$cachedId?fields=id,name,trashed",
                method = "GET",
                accessToken = accessToken
            )
            if (checkResp.first in 200..299) {
                val obj = JSONObject(checkResp.second)
                if (!obj.optBoolean("trashed", false)) {
                    return cachedId
                }
            }
            p.edit().remove(KEY_CACHED_FOLDER_ID).apply()
        }

        val query = URLEncoder.encode(buildFolderSearchQuery(DRIVE_FOLDER_NAME), "UTF-8")
        val searchResp = executeJsonRequest(
            url = "$DRIVE_FILES_URL?q=$query&fields=files(id,name)&spaces=drive",
            method = "GET",
            accessToken = accessToken
        )
        if (searchResp.first in 200..299) {
            val filesArr = JSONObject(searchResp.second).optJSONArray("files")
            if (filesArr != null && filesArr.length() > 0) {
                val existingId = filesArr.getJSONObject(0).getString("id")
                p.edit().putString(KEY_CACHED_FOLDER_ID, existingId).apply()
                return existingId
            }
        }

        val createBody = JSONObject().apply {
            put("name", DRIVE_FOLDER_NAME)
            put("mimeType", "application/vnd.google-apps.folder")
        }.toString()
        val createResp = executeJsonRequest(
            url = "$DRIVE_FILES_URL?fields=id,name",
            method = "POST",
            accessToken = accessToken,
            jsonBody = createBody
        )
        if (createResp.first in 200..299) {
            val newId = JSONObject(createResp.second).getString("id")
            p.edit().putString(KEY_CACHED_FOLDER_ID, newId).apply()
            return newId
        }
        throw IllegalStateException("Não foi possível criar pasta $DRIVE_FOLDER_NAME (HTTP ${createResp.first}): ${createResp.second}")
    }

    private fun performMultipartUpload(
        accessToken: String,
        folderId: String,
        file: File
    ): Triple<Boolean, Int, String> {
        val boundary = "belottotech_${UUID.randomUUID().toString().replace("-", "")}"
        val bodyBytes = buildMultipartUploadBody(
            fileName = file.name,
            folderId = folderId,
            fileBytes = file.readBytes(),
            boundary = boundary
        )

        val conn = (URL("$DRIVE_UPLOAD_URL?uploadType=multipart&fields=id,name").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 30000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
            setFixedLengthStreamingMode(bodyBytes.size)
        }

        return try {
            conn.outputStream.use { it.write(bodyBytes) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val respText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code in 200..299) {
                val fileId = runCatching { JSONObject(respText).optString("id", "") }.getOrDefault("")
                Triple(true, code, fileId)
            } else {
                Triple(false, code, respText)
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchUserEmail(accessToken: String): String? {
        return try {
            val resp = executeJsonRequest(
                url = USERINFO_URL,
                method = "GET",
                accessToken = accessToken
            )
            if (resp.first in 200..299) {
                JSONObject(resp.second).optString("email", "").takeIf { it.isNotBlank() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun executeJsonRequest(
        url: String,
        method: String,
        accessToken: String,
        jsonBody: String? = null
    ): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Authorization", "Bearer $accessToken")
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
        }
        return try {
            if (jsonBody != null) {
                conn.outputStream.use { it.write(jsonBody.toByteArray(StandardCharsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to body
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun <T> Task<T>.awaitTask(): T =
        suspendCancellableCoroutine { cont ->
            addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result)
            }
            addOnFailureListener { exception ->
                if (cont.isActive) cont.resumeWithException(exception)
            }
            addOnCanceledListener {
                if (cont.isActive) cont.cancel()
            }
        }
}
