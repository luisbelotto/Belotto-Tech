package com.example.ui.components

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.util.AttachmentHelper

@Composable
fun FiscalNoteAttachmentsCard(
    attachments: List<InvoiceAttachment>,
    storageSubFolder: String,
    onAttachmentsChanged: (List<InvoiceAttachment>) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "fiscal_note"
) {
    val context = LocalContext.current
    var showDriveNotesDialog by remember { mutableStateOf(false) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val imported = mutableListOf<InvoiceAttachment>()
        var skippedDuplicates = 0
        var failedCount = 0

        uris.forEach { uri ->
            val att = AttachmentHelper.importUriToPrivateAttachment(
                context = context,
                uri = uri,
                subFolder = storageSubFolder
            )
            if (att == null) {
                failedCount++
            } else {
                val alreadyExists = (attachments + imported).any {
                    it.displayName.equals(att.displayName, ignoreCase = true) && it.sizeBytes == att.sizeBytes
                }
                if (alreadyExists) {
                    AttachmentHelper.deleteLocalAttachment(att)
                    skippedDuplicates++
                } else {
                    imported.add(att)
                }
            }
        }

        if (imported.isNotEmpty()) {
            onAttachmentsChanged(attachments + imported)
            val msg = if (imported.size == 1) {
                "Nota fiscal \"${imported.first().displayName}\" anexada!"
            } else {
                "${imported.size} arquivo(s) de nota fiscal anexado(s)!"
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        } else if (skippedDuplicates > 0 && failedCount == 0) {
            Toast.makeText(context, "Este arquivo já está anexado na fatura.", Toast.LENGTH_SHORT).show()
        } else if (failedCount > 0) {
            Toast.makeText(context, "Não foi possível ler o arquivo selecionado.", Toast.LENGTH_SHORT).show()
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Nota Fiscal Externa (${attachments.size})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F172A)
                    )
                    Text(
                        text = if (attachments.isEmpty()) {
                            "Anexe a NF gerada externamente (PDF, XML ou imagem) para enviar junto no E-mail e WhatsApp."
                        } else {
                            "Os anexos abaixo serão enviados junto no E-mail, WhatsApp e PDF."
                        },
                        fontSize = 11.sp,
                        color = Color(0xFF64748B)
                    )
                }
            }

            if (attachments.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    attachments.forEachIndexed { index, attachment ->
                        val badgeColor = when (attachment.shortTypeLabel) {
                            "PDF" -> Color(0xFFDC2626)
                            "XML" -> Color(0xFF0284C7)
                            "IMG" -> Color(0xFF7C3AED)
                            else -> Color(0xFF475569)
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("${testTagPrefix}_item_$index")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .background(badgeColor.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = attachment.shortTypeLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeColor
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = attachment.displayName,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF1E293B),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sizeLabel = AttachmentHelper.formatFileSize(attachment.sizeBytes)
                                    if (sizeLabel.isNotBlank()) {
                                        Text(
                                            text = sizeLabel,
                                            fontSize = 10.5.sp,
                                            color = Color(0xFF64748B)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        AttachmentHelper.deleteLocalAttachment(attachment)
                                        onAttachmentsChanged(attachments.filterNot { it.id == attachment.id })
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("${testTagPrefix}_remove_$index")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Remover anexo ${attachment.displayName}",
                                        tint = Color(0xFFEF4444),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    filePickerLauncher.launch(
                        arrayOf(
                            "application/pdf",
                            "text/xml",
                            "application/xml",
                            "image/*",
                            "*/*"
                        )
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("${testTagPrefix}_attach"),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, BelottoBluePrimary.copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = BelottoBluePrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (attachments.isEmpty()) {
                        "Anexar Nota Fiscal (PDF, XML, Imagem)"
                    } else {
                        "Anexar Mais Arquivos de Nota Fiscal"
                    },
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BelottoBluePrimary
                )
            }

            OutlinedButton(
                onClick = { showDriveNotesDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("${testTagPrefix}_drive_notes"),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFF0F766E).copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = Color(0xFF0F766E),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Baixar do Google Drive (notas_clientes)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF0F766E)
                )
            }
        }
    }

    if (showDriveNotesDialog) {
        GoogleDriveNotesBrowserDialog(
            title = "Baixar NF • Drive (notas_clientes)",
            attachToSubFolder = storageSubFolder,
            onNoteAttached = { importedAtt ->
                val duplicate = attachments.any {
                    it.displayName.equals(importedAtt.displayName, ignoreCase = true) && it.sizeBytes == importedAtt.sizeBytes
                }
                if (duplicate) {
                    AttachmentHelper.deleteLocalAttachment(importedAtt)
                    Toast.makeText(context, "Este arquivo já está anexado na fatura.", Toast.LENGTH_SHORT).show()
                } else {
                    onAttachmentsChanged(attachments + importedAtt)
                    showDriveNotesDialog = false
                }
            },
            onDismiss = { showDriveNotesDialog = false }
        )
    }
}
