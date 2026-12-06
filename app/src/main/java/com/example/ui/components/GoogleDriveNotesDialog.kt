package com.example.ui.components

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.InvoiceAttachment
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import com.example.util.*
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun GoogleDriveNotesBrowserDialog(
    title: String = "Google Drive • notas_clientes",
    attachToSubFolder: String? = null,
    onNoteAttached: ((InvoiceAttachment) -> Unit)? = null,
    onConfigUpdated: ((DriveNotesConfig) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var config by remember { mutableStateOf(GoogleDriveNotesHelper.getConfig(context)) }
    var folderNameInput by remember { mutableStateOf(config.folderName) }
    var filesList by remember { mutableStateOf<List<DriveNoteFile>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedSubfolder by remember { mutableStateOf<String?>(null) }
    var isSyncing by remember { mutableStateOf(false) }
    var downloadingFileId by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var pendingActionAfterConsent by remember { mutableStateOf<String?>("SYNC") }
    var pendingDownloadNote by remember { mutableStateOf<DriveNoteFile?>(null) }

    fun handleSyncOutcome(outcome: DriveNotesSyncOutcome) {
        when (outcome) {
            is DriveNotesSyncOutcome.Success -> {
                config = outcome.config
                filesList = outcome.files
                statusMessage = if (outcome.files.isEmpty()) {
                    "Pasta \"${outcome.config.folderName}\" mapeada (nenhum arquivo encontrado)."
                } else {
                    "${outcome.files.size} nota(s) encontrada(s) na pasta \"${outcome.config.folderName}\"."
                }
                onConfigUpdated?.invoke(outcome.config)
            }
            is DriveNotesSyncOutcome.Error -> {
                config = outcome.config
                statusMessage = outcome.message
                onConfigUpdated?.invoke(outcome.config)
            }
            is DriveNotesSyncOutcome.NeedsConsent -> Unit
        }
    }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val action = pendingActionAfterConsent
        val targetNote = pendingDownloadNote
        pendingActionAfterConsent = null
        pendingDownloadNote = null

        scope.launch {
            val auth = GoogleDriveNotesHelper.handleConsentIntentResult(
                context = context,
                intent = result.data,
                resultCode = result.resultCode
            )
            when (auth) {
                is DriveAuthOutcome.Authorized -> {
                    if (action == "DOWNLOAD" && targetNote != null) {
                        downloadingFileId = targetNote.id
                        val dl = GoogleDriveNotesHelper.downloadNoteFile(
                            context = context,
                            note = targetNote,
                            attachToSubFolder = attachToSubFolder,
                            accessTokenOverride = auth.accessToken
                        )
                        downloadingFileId = null
                        if (dl.success && dl.localFile != null) {
                            filesList = filesList.map {
                                if (it.id == targetNote.id) it.copy(localFilePath = dl.localFile.absolutePath) else it
                            }
                            Toast.makeText(context, dl.message, Toast.LENGTH_SHORT).show()
                            if (dl.attachment != null) {
                                onNoteAttached?.invoke(dl.attachment)
                            }
                        } else {
                            statusMessage = dl.message
                        }
                    } else {
                        isSyncing = true
                        val syncOutcome = GoogleDriveNotesHelper.mapFolderAndListFiles(
                            context = context,
                            folderNameOverride = folderNameInput,
                            accessTokenOverride = auth.accessToken
                        )
                        isSyncing = false
                        handleSyncOutcome(syncOutcome)
                    }
                }
                is DriveAuthOutcome.Error -> {
                    isSyncing = false
                    downloadingFileId = null
                    statusMessage = auth.message
                    config = GoogleDriveNotesHelper.getConfig(context)
                    onConfigUpdated?.invoke(config)
                }
                is DriveAuthOutcome.NeedsUserConsent -> {
                    isSyncing = false
                    downloadingFileId = null
                    statusMessage = "Autorização adicional necessária."
                }
            }
        }
    }

    fun triggerSync() {
        scope.launch {
            isSyncing = true
            statusMessage = null
            when (
                val outcome = GoogleDriveNotesHelper.mapFolderAndListFiles(
                    context = context,
                    folderNameOverride = folderNameInput
                )
            ) {
                is DriveNotesSyncOutcome.NeedsConsent -> {
                    isSyncing = false
                    pendingActionAfterConsent = "SYNC"
                    pendingDownloadNote = null
                    consentLauncher.launch(IntentSenderRequest.Builder(outcome.pendingIntent.intentSender).build())
                }
                else -> {
                    isSyncing = false
                    handleSyncOutcome(outcome)
                }
            }
        }
    }

    fun triggerDownloadOrAttach(note: DriveNoteFile, forceDownload: Boolean = false) {
        val existingLocal = note.localFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
        if (!forceDownload && existingLocal != null && onNoteAttached != null && !attachToSubFolder.isNullOrBlank()) {
            val att = AttachmentHelper.importLocalFileAsAttachment(
                context = context,
                sourceFile = existingLocal,
                displayName = existingLocal.name,
                mimeTypeHint = note.mimeType,
                subFolder = attachToSubFolder
            )
            if (att != null) {
                Toast.makeText(context, "Nota \"${note.name}\" anexada!", Toast.LENGTH_SHORT).show()
                onNoteAttached(att)
                return
            }
        }

        scope.launch {
            downloadingFileId = note.id
            val outcome = GoogleDriveNotesHelper.downloadNoteFile(
                context = context,
                note = note,
                attachToSubFolder = attachToSubFolder
            )
            downloadingFileId = null
            if (outcome.needsConsentIntent != null) {
                pendingActionAfterConsent = "DOWNLOAD"
                pendingDownloadNote = note
                consentLauncher.launch(IntentSenderRequest.Builder(outcome.needsConsentIntent.intentSender).build())
            } else if (outcome.success && outcome.localFile != null) {
                filesList = filesList.map {
                    if (it.id == note.id) it.copy(localFilePath = outcome.localFile.absolutePath) else it
                }
                Toast.makeText(context, outcome.message, Toast.LENGTH_SHORT).show()
                if (outcome.attachment != null) {
                    onNoteAttached?.invoke(outcome.attachment)
                }
            } else {
                statusMessage = outcome.message
                Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    LaunchedEffect(Unit) {
        if (config.isConnected) {
            triggerSync()
        }
    }

    val availableSubfolders = remember(filesList) {
        filesList.mapNotNull { it.subfolderName.takeIf { s -> s.isNotBlank() } }.distinct().sorted()
    }
    val filteredFiles = remember(filesList, searchQuery, selectedSubfolder) {
        filesList.filter { file ->
            val matchesQuery = searchQuery.isBlank() ||
                file.name.contains(searchQuery, ignoreCase = true) ||
                file.subfolderName.contains(searchQuery, ignoreCase = true)
            val matchesSub = selectedSubfolder == null || file.subfolderName == selectedSubfolder
            matchesQuery && matchesSub
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                if (config.connectedEmail.isNotBlank()) {
                    Text(
                        text = "Conta: ${config.connectedEmail}",
                        fontSize = 11.5.sp,
                        color = BelottoBluePrimary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 490.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = folderNameInput,
                        onValueChange = { folderNameInput = it },
                        label = { Text("Pasta no Drive") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_drive_notes_folder_name")
                    )
                    Button(
                        onClick = { triggerSync() },
                        enabled = !isSyncing && folderNameInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("button_drive_notes_sync")
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sincronizar", fontSize = 12.sp)
                        }
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (statusMessage?.contains("Erro", ignoreCase = true) == true ||
                            statusMessage?.contains("não encontrada", ignoreCase = true) == true
                        ) Color(0xFFFEF2F2) else Color(0xFFF0F9FF),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusMessage ?: "",
                            fontSize = 11.5.sp,
                            color = Color(0xFF334155),
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                if (filesList.isNotEmpty()) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Buscar NF por nome ou cliente...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_drive_notes_search")
                    )
                }

                if (availableSubfolders.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedSubfolder == null,
                            onClick = { selectedSubfolder = null },
                            label = { Text("Todas (${filesList.size})", fontSize = 11.sp) }
                        )
                        availableSubfolders.forEach { sub ->
                            FilterChip(
                                selected = selectedSubfolder == sub,
                                onClick = { selectedSubfolder = if (selectedSubfolder == sub) null else sub },
                                label = { Text(sub, fontSize = 11.sp) }
                            )
                        }
                    }
                }

                if (isSyncing && filesList.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = BelottoBluePrimary)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Mapeando pasta \"$folderNameInput\" no Drive...",
                                fontSize = 12.sp,
                                color = Color(0xFF64748B)
                            )
                        }
                    }
                } else if (filteredFiles.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFF8FAFC),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (!config.isConnected) {
                                    "Toque em \"Sincronizar\" para conectar sua conta Google e listar os arquivos da pasta \"${folderNameInput.ifBlank { "notas_clientes" }}\"."
                                } else {
                                    "Nenhum arquivo encontrado neste filtro."
                                },
                                fontSize = 12.sp,
                                color = Color(0xFF475569)
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredFiles, key = { it.id }) { note ->
                            val isLocalReady = note.localFilePath?.let { File(it).exists() } == true
                            val isBusy = downloadingFileId == note.id
                            val badgeColor = when (note.shortTypeLabel) {
                                "PDF" -> Color(0xFFDC2626)
                                "XML" -> Color(0xFF0284C7)
                                "IMG" -> Color(0xFF7C3AED)
                                else -> Color(0xFF475569)
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, if (isLocalReady) Color(0xFFBBF7D0) else Color(0xFFE2E8F0)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("drive_note_item_${note.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .background(badgeColor.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 7.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = note.shortTypeLabel,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = badgeColor
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = note.name,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF0F172A),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val meta = buildList {
                                            if (note.subfolderName.isNotBlank()) add(note.subfolderName)
                                            AttachmentHelper.formatFileSize(note.sizeBytes).takeIf { it.isNotBlank() }?.let { add(it) }
                                            if (isLocalReady) add("Baixada no aparelho")
                                        }.joinToString(" • ")
                                        if (meta.isNotBlank()) {
                                            Text(
                                                text = meta,
                                                fontSize = 10.5.sp,
                                                color = if (isLocalReady) Color(0xFF15803D) else Color(0xFF64748B),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    if (isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(22.dp),
                                            strokeWidth = 2.dp,
                                            color = BelottoBluePrimary
                                        )
                                    } else if (onNoteAttached != null) {
                                        Button(
                                            onClick = { triggerDownloadOrAttach(note, forceDownload = false) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = BelottoBluePrimary),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("button_attach_drive_note_${note.id}")
                                        ) {
                                            Text(if (isLocalReady) "Anexar" else "Baixar e Anexar", fontSize = 11.sp)
                                        }
                                    } else {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            OutlinedButton(
                                                onClick = { triggerDownloadOrAttach(note, forceDownload = true) },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("button_download_drive_note_${note.id}")
                                            ) {
                                                Text(if (isLocalReady) "Atualizar" else "Baixar", fontSize = 11.sp)
                                            }
                                            if (isLocalReady) {
                                                IconButton(
                                                    onClick = {
                                                        val f = note.localFilePath?.let { File(it) }
                                                        if (f != null && f.exists()) {
                                                            ExportHelper.shareFile(
                                                                context = context,
                                                                file = f,
                                                                mimeType = AttachmentHelper.resolveMimeType(note.mimeType, f.name),
                                                                chooserTitle = "Compartilhar ${note.name}"
                                                            )
                                                        }
                                                    },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Share,
                                                        contentDescription = "Compartilhar arquivo baixado",
                                                        tint = BelottoBluePrimary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar")
            }
        }
    )
}
