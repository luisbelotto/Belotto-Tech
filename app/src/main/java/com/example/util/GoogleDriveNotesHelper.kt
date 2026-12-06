package com.example.util

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import com.example.data.model.InvoiceAttachment
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class DriveNotesConfig(
    val folderName: String = GoogleDriveNotesHelper.DEFAULT_NOTES_FOLDER_NAME,
    val mappedFolderId: String = "",
    val isConnected: Boolean = false,
    val connectedEmail: String = "",
    val lastSyncTimestamp: Long = 0L,
    val lastFileCount: Int = 0,
    val lastError: String = ""
)

data class DriveNoteFile(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long = 0L,
    val modifiedTimeIso: String = "",
    val subfolderName: String = "",
    val localFilePath: String? = null
) {
    val shortTypeLabel: String
        get() {
            val lowerName = name.lowercase(Locale.ROOT)
            val lowerMime = mimeType.lowercase(Locale.ROOT)
            return when {
                lowerMime == "application/pdf" || lowerName.endsWith(".pdf") -> "PDF"
                lowerMime.contains("xml") || lowerName.endsWith(".xml") -> "XML"
                lowerMime.startsWith("image/") ||
                    lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
                    lowerName.endsWith(".png") || lowerName.endsWith(".webp") -> "IMG"
                lowerMime.startsWith("application/vnd.google-apps.") -> "DOC"
                else -> "ARQ"
            }
        }
}

sealed class DriveNotesSyncOutcome {
    data class Success(
        val config: DriveNotesConfig,
        val files: List<DriveNoteFile>
    ) : DriveNotesSyncOutcome()

    data class NeedsConsent(val pendingIntent: PendingIntent) : DriveNotesSyncOutcome()

    data class Error(
        val message: String,
        val config: DriveNotesConfig
    ) : DriveNotesSyncOutcome()
}

data class DriveNoteDownloadOutcome(
    val success: Boolean,
    val localFile: File? = null,
    val attachment: InvoiceAttachment? = null,
    val message: String = "",
    val needsConsentIntent: PendingIntent? = null
)

object GoogleDriveNotesHelper {

    const val DEFAULT_NOTES_FOLDER_NAME = "notas_clientes"
    const val SCOPE_DRIVE_READONLY = "https://www.googleapis.com/auth/drive.readonly"
    const val SCOPE_USER_EMAIL = "https://www.googleapis.com/auth/userinfo.email"
    const val DRIVE_FOLDER_MIME = "application/vnd.google-apps.folder"

    private const val PREFS_NAME = "techdesk_drive_notes_prefs"
    private const val KEY_FOLDER_NAME = "notes_folder_name"
    private const val KEY_MAPPED_FOLDER_ID = "notes_mapped_folder_id"
    private const val KEY_CONNECTED = "notes_drive_connected"
    private const val KEY_CONNECTED_EMAIL = "notes_drive_email"
    private const val KEY_LAST_SYNC_AT = "notes_last_sync_at"
    private const val KEY_LAST_FILE_COUNT = "notes_last_file_count"
    private const val KEY_LAST_ERROR = "notes_last_error"

    private const val DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files"
    private const val USERINFO_URL = "https://www.googleapis.com/oauth2/v3/userinfo"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getConfig(context: Context): DriveNotesConfig {
        val p = prefs(context)
        return DriveNotesConfig(
            folderName = p.getString(KEY_FOLDER_NAME, DEFAULT_NOTES_FOLDER_NAME)
                ?.ifBlank { DEFAULT_NOTES_FOLDER_NAME }
                ?: DEFAULT_NOTES_FOLDER_NAME,
            mappedFolderId = p.getString(KEY_MAPPED_FOLDER_ID, "").orEmpty(),
            isConnected = p.getBoolean(KEY_CONNECTED, false),
            connectedEmail = p.getString(KEY_CONNECTED_EMAIL, "").orEmpty(),
            lastSyncTimestamp = p.getLong(KEY_LAST_SYNC_AT, 0L),
            lastFileCount = p.getInt(KEY_LAST_FILE_COUNT, 0),
            lastError = p.getString(KEY_LAST_ERROR, "").orEmpty()
        )
    }

    fun setFolderName(context: Context, folderName: String) {
        val cleanName = folderName.trim().ifBlank { DEFAULT_NOTES_FOLDER_NAME }
        val p = prefs(context)
        val previous = p.getString(KEY_FOLDER_NAME, DEFAULT_NOTES_FOLDER_NAME)
        p.edit().apply {
            putString(KEY_FOLDER_NAME, cleanName)
            if (previous != cleanName) {
                remove(KEY_MAPPED_FOLDER_ID)
            }
            remove(KEY_LAST_ERROR)
        }.apply()
    }

    fun disconnect(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_CONNECTED, false)
            .remove(KEY_CONNECTED_EMAIL)
            .remove(KEY_MAPPED_FOLDER_ID)
            .remove(KEY_LAST_ERROR)
            .apply()
    }

    private fun saveConnectedState(context: Context, email: String?) {
        prefs(context).edit().apply {
            putBoolean(KEY_CONNECTED, true)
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
                requestWithScopes(
                    listOf(
                        Scope(SCOPE_DRIVE_READONLY),
                        Scope(SCOPE_USER_EMAIL)
                    )
                )
            } catch (firstErr: ApiException) {
                if (firstErr.statusCode == 8 || firstErr.statusCode == 10) {
                    Log.w("GoogleDriveNotes", "Retrying authorize with drive.readonly only after ApiException(${firstErr.statusCode})")
                    requestWithScopes(listOf(Scope(SCOPE_DRIVE_READONLY)))
                } else {
                    throw firstErr
                }
            }

            if (result.hasResolution()) {
                val pending = result.pendingIntent
                if (pending != null) {
                    DriveAuthOutcome.NeedsUserConsent(pending)
                } else {
                    DriveAuthOutcome.Error("É necessário autorizar o acesso de leitura ao Google Drive.")
                }
            } else {
                val token = result.accessToken
                if (!token.isNullOrBlank()) {
                    val existingEmail = getConfig(appContext).connectedEmail
                    val resolvedEmail = if (existingEmail.isBlank()) fetchUserEmail(token) else existingEmail
                    saveConnectedState(appContext, resolvedEmail)
                    DriveAuthOutcome.Authorized(token)
                } else {
                    DriveAuthOutcome.Error("Token de acesso ao Google Drive não retornado.")
                }
            }
        } catch (e: ApiException) {
            Log.e("GoogleDriveNotes", "authorize failed: code=${e.statusCode}", e)
            val msg = when (e.statusCode) {
                8 -> "Erro interno do Google Play Services (código 8). Verifique a conta Google do aparelho."
                10 -> "Configuração OAuth Android pendente no Google Cloud (código 10)."
                7 -> "Sem conexão com a internet para acessar o Google Drive."
                else -> "Falha na autorização Google (${e.statusCode}): ${e.localizedMessage ?: "erro desconhecido"}"
            }
            saveLastError(appContext, msg)
            DriveAuthOutcome.Error(msg)
        } catch (e: Exception) {
            Log.e("GoogleDriveNotes", "authorize unexpected failure", e)
            val msg = "Erro ao autenticar no Google Drive: ${e.localizedMessage ?: "desconhecido"}"
            saveLastError(appContext, msg)
            DriveAuthOutcome.Error(msg)
        }
    }

    suspend fun handleConsentIntentResult(
        context: Context,
        intent: Intent?,
        resultCode: Int = Activity.RESULT_OK
    ): DriveAuthOutcome = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        if (resultCode == Activity.RESULT_CANCELED && intent == null) {
            return@withContext DriveAuthOutcome.Error("Autorização cancelada pelo usuário.")
        }
        if (intent == null) {
            return@withContext DriveAuthOutcome.Error("Autorização cancelada pelo usuário.")
        }
        try {
            val result = authorizationClient(context).getAuthorizationResultFromIntent(intent)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                val email = fetchUserEmail(token)
                saveConnectedState(appContext, email)
                DriveAuthOutcome.Authorized(token)
            } else {
                DriveAuthOutcome.Error("Não foi possível obter acesso ao Google Drive.")
            }
        } catch (e: ApiException) {
            val msg = when (e.statusCode) {
                16 -> "Autorização cancelada."
                8 -> "Erro interno ao concluir login Google (código 8)."
                10 -> "Configuração OAuth Android inválida no Google Cloud (código 10)."
                else -> "Falha ao concluir login no Google Drive (código ${e.statusCode})."
            }
            saveLastError(appContext, msg)
            DriveAuthOutcome.Error(msg)
        } catch (e: Exception) {
            val msg = "Erro ao processar resposta do Google Drive: ${e.localizedMessage ?: "desconhecido"}"
            saveLastError(appContext, msg)
            DriveAuthOutcome.Error(msg)
        }
    }

    suspend fun mapFolderAndListFiles(
        context: Context,
        folderNameOverride: String? = null,
        accessTokenOverride: String? = null
    ): DriveNotesSyncOutcome = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        folderNameOverride?.takeIf { it.isNotBlank() }?.let {
            setFolderName(appContext, it)
        }
        val config = getConfig(appContext)
        val folderName = config.folderName

        val token = if (!accessTokenOverride.isNullOrBlank()) {
            accessTokenOverride
        } else {
            when (val auth = authorize(context)) {
                is DriveAuthOutcome.Authorized -> auth.accessToken
                is DriveAuthOutcome.NeedsUserConsent -> {
                    return@withContext DriveNotesSyncOutcome.NeedsConsent(auth.pendingIntent)
                }
                is DriveAuthOutcome.Error -> {
                    return@withContext DriveNotesSyncOutcome.Error(auth.message, getConfig(appContext))
                }
            }
        }

        try {
            val folderId = resolveMappedFolderId(appContext, token, folderName, config.mappedFolderId)
            if (folderId == null) {
                val err = "Pasta \"$folderName\" não encontrada no Google Drive. Crie uma pasta chamada \"$folderName\" no seu Google Drive e tente sincronizar novamente."
                saveLastError(appContext, err)
                return@withContext DriveNotesSyncOutcome.Error(err, getConfig(appContext))
            }

            val rootChildrenJson = listChildrenJson(token, folderId)
            val (subfolders, rootFiles) = parseDriveItemsFromJson(rootChildrenJson, subfolderName = "")

            val collectedFiles = mutableListOf<DriveNoteFile>()
            collectedFiles.addAll(rootFiles)

            // Also inspect 1-level client subfolders inside notas_clientes/<Cliente>/
            subfolders.take(25).forEach { (subId, subName) ->
                runCatching {
                    val subJson = listChildrenJson(token, subId)
                    val (_, subFiles) = parseDriveItemsFromJson(subJson, subfolderName = subName)
                    collectedFiles.addAll(subFiles)
                }
            }

            val resolvedWithLocal = collectedFiles
                .distinctBy { it.id }
                .sortedWith(
                    compareByDescending<DriveNoteFile> { it.modifiedTimeIso }
                        .thenBy { it.name.lowercase(Locale.ROOT) }
                )
                .map { note ->
                    val existing = resolveExistingDownloadedFile(appContext, note)
                    note.copy(localFilePath = existing?.absolutePath)
                }

            prefs(appContext).edit()
                .putBoolean(KEY_CONNECTED, true)
                .putString(KEY_MAPPED_FOLDER_ID, folderId)
                .putLong(KEY_LAST_SYNC_AT, System.currentTimeMillis())
                .putInt(KEY_LAST_FILE_COUNT, resolvedWithLocal.size)
                .remove(KEY_LAST_ERROR)
                .apply()

            DriveNotesSyncOutcome.Success(
                config = getConfig(appContext),
                files = resolvedWithLocal
            )
        } catch (e: DriveHttpException) {
            if (e.code == 401) {
                prefs(appContext).edit().putBoolean(KEY_CONNECTED, false).apply()
                val err = "Sessão do Google Drive expirada. Conecte novamente."
                saveLastError(appContext, err)
                DriveNotesSyncOutcome.Error(err, getConfig(appContext))
            } else {
                val err = "Falha ao listar pasta \"$folderName\" (HTTP ${e.code})."
                saveLastError(appContext, err)
                DriveNotesSyncOutcome.Error(err, getConfig(appContext))
            }
        } catch (e: Exception) {
            val err = "Erro ao mapear pasta \"$folderName\": ${e.localizedMessage ?: "sem conexão"}"
            saveLastError(appContext, err)
            DriveNotesSyncOutcome.Error(err, getConfig(appContext))
        }
    }

    suspend fun downloadNoteFile(
        context: Context,
        note: DriveNoteFile,
        attachToSubFolder: String? = null,
        accessTokenOverride: String? = null
    ): DriveNoteDownloadOutcome = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val token = if (!accessTokenOverride.isNullOrBlank()) {
            accessTokenOverride
        } else {
            when (val auth = authorize(context)) {
                is DriveAuthOutcome.Authorized -> auth.accessToken
                is DriveAuthOutcome.NeedsUserConsent -> {
                    return@withContext DriveNoteDownloadOutcome(
                        success = false,
                        message = "Autorize o Google Drive para baixar a nota fiscal.",
                        needsConsentIntent = auth.pendingIntent
                    )
                }
                is DriveAuthOutcome.Error -> {
                    return@withContext DriveNoteDownloadOutcome(
                        success = false,
                        message = auth.message
                    )
                }
            }
        }

        try {
            val isGoogleDoc = note.mimeType.startsWith("application/vnd.google-apps.")
            val encodedId = URLEncoder.encode(note.id, "UTF-8")
            val downloadUrl = if (isGoogleDoc) {
                "$DRIVE_FILES_URL/$encodedId/export?mimeType=${URLEncoder.encode("application/pdf", "UTF-8")}&supportsAllDrives=true"
            } else {
                "$DRIVE_FILES_URL/$encodedId?alt=media&supportsAllDrives=true"
            }

            val baseDir = getDownloadDir(appContext)
            val targetDir = if (note.subfolderName.isNotBlank()) {
                val safeSub = sanitizePathSegment(note.subfolderName)
                File(baseDir, safeSub).apply { mkdirs() }
            } else {
                baseDir.apply { mkdirs() }
            }

            val targetDisplayName = if (isGoogleDoc && !note.name.endsWith(".pdf", ignoreCase = true)) {
                "${note.name}.pdf"
            } else {
                note.name
            }
            val safeFileName = sanitizeLocalFileName(targetDisplayName, note.id)
            val outFile = File(targetDir, safeFileName)

            val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 30000
                setRequestProperty("Authorization", "Bearer $token")
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                conn.disconnect()
                if (code == 401) {
                    prefs(appContext).edit().putBoolean(KEY_CONNECTED, false).apply()
                    return@withContext DriveNoteDownloadOutcome(
                        success = false,
                        message = "Sessão do Google Drive expirada. Conecte novamente."
                    )
                }
                return@withContext DriveNoteDownloadOutcome(
                    success = false,
                    message = "Erro ao baixar \"${note.name}\" (HTTP $code): ${errBody.take(120)}"
                )
            }

            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
            conn.disconnect()

            val effectiveMime = if (isGoogleDoc) "application/pdf" else note.mimeType
            val attachment = if (!attachToSubFolder.isNullOrBlank()) {
                AttachmentHelper.importLocalFileAsAttachment(
                    context = appContext,
                    sourceFile = outFile,
                    displayName = targetDisplayName,
                    mimeTypeHint = effectiveMime,
                    subFolder = attachToSubFolder
                )
            } else {
                null
            }

            DriveNoteDownloadOutcome(
                success = true,
                localFile = outFile,
                attachment = attachment,
                message = if (attachment != null) {
                    "Nota \"${targetDisplayName}\" baixada e anexada!"
                } else {
                    "Nota \"${targetDisplayName}\" baixada com sucesso!"
                }
            )
        } catch (e: Exception) {
            DriveNoteDownloadOutcome(
                success = false,
                message = "Erro ao baixar nota do Drive: ${e.localizedMessage ?: "sem conexão"}"
            )
        }
    }

    fun getDownloadDir(context: Context): File {
        return File(context.filesDir, "drive_notas_clientes")
    }

    fun resolveExistingDownloadedFile(context: Context, note: DriveNoteFile): File? {
        val baseDir = getDownloadDir(context)
        val candidateDirs = listOfNotNull(
            if (note.subfolderName.isNotBlank()) File(baseDir, sanitizePathSegment(note.subfolderName)) else null,
            baseDir
        )
        val isGoogleDoc = note.mimeType.startsWith("application/vnd.google-apps.")
        val expectedName = if (isGoogleDoc && !note.name.endsWith(".pdf", ignoreCase = true)) {
            "${note.name}.pdf"
        } else {
            note.name
        }
        val safeFileName = sanitizeLocalFileName(expectedName, note.id)
        for (dir in candidateDirs) {
            val f = File(dir, safeFileName)
            if (f.exists() && f.isFile && f.length() > 0L) {
                return f
            }
        }
        return null
    }

    fun listDownloadedLocalFiles(context: Context): List<File> {
        val dir = getDownloadDir(context)
        if (!dir.exists()) return emptyList()
        return dir.walkTopDown()
            .filter { it.isFile && it.length() > 0L }
            .sortedByDescending { it.lastModified() }
            .toList()
    }

    internal fun buildFolderSearchQuery(folderName: String = DEFAULT_NOTES_FOLDER_NAME): String {
        val escaped = folderName.trim().ifBlank { DEFAULT_NOTES_FOLDER_NAME }.replace("'", "\\'")
        return "name='$escaped' and mimeType='$DRIVE_FOLDER_MIME' and trashed=false"
    }

    internal fun buildChildrenListQuery(folderId: String): String {
        val escaped = folderId.replace("'", "\\'")
        return "'$escaped' in parents and trashed=false"
    }

    internal fun parseFolderIdFromSearchJson(jsonString: String): String? {
        return try {
            val filesArr = JSONObject(jsonString).optJSONArray("files") ?: return null
            if (filesArr.length() > 0) {
                filesArr.getJSONObject(0).optString("id", "").takeIf { it.isNotBlank() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseDriveItemsFromJson(
        jsonString: String,
        subfolderName: String = ""
    ): Pair<List<Pair<String, String>>, List<DriveNoteFile>> {
        val subfolders = mutableListOf<Pair<String, String>>()
        val files = mutableListOf<DriveNoteFile>()
        try {
            val filesArr = JSONObject(jsonString).optJSONArray("files") ?: return subfolders to files
            for (i in 0 until filesArr.length()) {
                val obj = filesArr.getJSONObject(i)
                val id = obj.optString("id", "").trim()
                val name = obj.optString("name", "").trim()
                val mimeType = obj.optString("mimeType", "").trim()
                if (id.isBlank() || name.isBlank()) continue
                if (mimeType == DRIVE_FOLDER_MIME) {
                    subfolders.add(id to name)
                } else {
                    val sizeBytes = obj.optString("size", "0").toLongOrNull() ?: obj.optLong("size", 0L)
                    val modifiedTime = obj.optString("modifiedTime", "")
                    files.add(
                        DriveNoteFile(
                            id = id,
                            name = name,
                            mimeType = mimeType.ifBlank { "application/octet-stream" },
                            sizeBytes = sizeBytes.coerceAtLeast(0L),
                            modifiedTimeIso = modifiedTime,
                            subfolderName = subfolderName
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        return subfolders to files
    }

    internal fun sanitizePathSegment(raw: String): String {
        return raw.replace(Regex("""[^a-zA-Z0-9._\- ]"""), "_").trim().ifBlank { "pasta" }
    }

    internal fun sanitizeLocalFileName(rawName: String, fileId: String): String {
        val cleanName = rawName.replace(Regex("""[^a-zA-Z0-9._\- ]"""), "_").trim()
            .ifBlank { "nota_fiscal.pdf" }
        val shortId = fileId.replace(Regex("""[^a-zA-Z0-9_-]"""), "").take(8)
        val dotIndex = cleanName.lastIndexOf('.')
        return if (dotIndex in 1 until cleanName.length - 1 && shortId.isNotBlank()) {
            val base = cleanName.substring(0, dotIndex)
            val ext = cleanName.substring(dotIndex)
            "${base}_${shortId}${ext}"
        } else if (shortId.isNotBlank()) {
            "${cleanName}_${shortId}"
        } else {
            cleanName
        }
    }

    private fun resolveMappedFolderId(
        appContext: Context,
        accessToken: String,
        folderName: String,
        cachedFolderId: String
    ): String? {
        if (cachedFolderId.isNotBlank()) {
            val checkResp = executeJsonRequest(
                url = "$DRIVE_FILES_URL/${URLEncoder.encode(cachedFolderId, "UTF-8")}?fields=id,name,trashed&supportsAllDrives=true",
                accessToken = accessToken
            )
            if (checkResp.first in 200..299) {
                val obj = JSONObject(checkResp.second)
                val remoteName = obj.optString("name", "")
                if (!obj.optBoolean("trashed", false) && remoteName.equals(folderName, ignoreCase = true)) {
                    return cachedFolderId
                }
            }
            prefs(appContext).edit().remove(KEY_MAPPED_FOLDER_ID).apply()
        }

        val query = URLEncoder.encode(buildFolderSearchQuery(folderName), "UTF-8")
        val searchUrl = "$DRIVE_FILES_URL?q=$query&fields=files(id,name)&spaces=drive&includeItemsFromAllDrives=true&supportsAllDrives=true"
        val resp = executeJsonRequest(url = searchUrl, accessToken = accessToken)
        if (resp.first !in 200..299) {
            throw DriveHttpException(resp.first, resp.second)
        }
        return parseFolderIdFromSearchJson(resp.second)
    }

    private fun listChildrenJson(accessToken: String, folderId: String): String {
        val query = URLEncoder.encode(buildChildrenListQuery(folderId), "UTF-8")
        val url = "$DRIVE_FILES_URL?q=$query&fields=files(id,name,mimeType,size,modifiedTime)&pageSize=100&orderBy=modifiedTime%20desc&includeItemsFromAllDrives=true&supportsAllDrives=true"
        val resp = executeJsonRequest(url = url, accessToken = accessToken)
        if (resp.first !in 200..299) {
            throw DriveHttpException(resp.first, resp.second)
        }
        return resp.second
    }

    private fun fetchUserEmail(accessToken: String): String? {
        return try {
            val resp = executeJsonRequest(url = USERINFO_URL, accessToken = accessToken)
            if (resp.first in 200..299) {
                JSONObject(resp.second).optString("email", "").takeIf { it.isNotBlank() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun executeJsonRequest(url: String, accessToken: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to body
        } finally {
            conn.disconnect()
        }
    }

    private class DriveHttpException(val code: Int, val body: String) : Exception("HTTP $code")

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
