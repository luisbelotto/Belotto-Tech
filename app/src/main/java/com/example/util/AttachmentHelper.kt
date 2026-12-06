package com.example.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.data.model.InvoiceAttachment
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object AttachmentHelper {

    fun importUriToPrivateAttachment(
        context: Context,
        uri: Uri,
        subFolder: String
    ): InvoiceAttachment? {
        return try {
            val contentResolver = context.contentResolver
            var displayName: String? = null
            var reportedSize = 0L

            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) reportedSize = cursor.getLong(sizeIdx)
                }
            }

            val rawName = displayName?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: "nota_fiscal_${System.currentTimeMillis()}.pdf"

            val sanitizedFileName = rawName.replace(Regex("""[^a-zA-Z0-9._\- ]"""), "_").trim()
                .ifBlank { "nota_fiscal_${System.currentTimeMillis()}" }

            val detectedMime = resolveMimeType(
                resolverMime = contentResolver.getType(uri),
                fileName = sanitizedFileName
            )

            val targetDir = File(context.filesDir, "fiscal_notes/$subFolder").apply { mkdirs() }
            val uniqueFileName = "${System.currentTimeMillis()}_$sanitizedFileName"
            val destFile = File(targetDir, uniqueFileName)

            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            val actualSize = if (destFile.exists()) destFile.length() else reportedSize
            val now = System.currentTimeMillis()
            InvoiceAttachment(
                id = now + (sanitizedFileName.hashCode().toLong() and 0xFFFFL),
                displayName = rawName,
                localFilePath = destFile.absolutePath,
                mimeType = detectedMime,
                sizeBytes = actualSize,
                addedAt = now
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun importLocalFileAsAttachment(
        context: Context,
        sourceFile: File,
        displayName: String = sourceFile.name,
        mimeTypeHint: String? = null,
        subFolder: String
    ): InvoiceAttachment? {
        return try {
            if (!sourceFile.exists() || !sourceFile.isFile || sourceFile.length() <= 0L) {
                return null
            }
            val rawName = displayName.ifBlank { sourceFile.name }.ifBlank {
                "nota_fiscal_${System.currentTimeMillis()}.pdf"
            }
            val sanitizedFileName = rawName.replace(Regex("""[^a-zA-Z0-9._\- ]"""), "_").trim()
                .ifBlank { "nota_fiscal_${System.currentTimeMillis()}" }

            val detectedMime = resolveMimeType(
                resolverMime = mimeTypeHint,
                fileName = sanitizedFileName
            )

            val targetDir = File(context.filesDir, "fiscal_notes/$subFolder").apply { mkdirs() }
            val uniqueFileName = "${System.currentTimeMillis()}_$sanitizedFileName"
            val destFile = File(targetDir, uniqueFileName)
            sourceFile.copyTo(destFile, overwrite = true)

            val now = System.currentTimeMillis()
            InvoiceAttachment(
                id = now + (sanitizedFileName.hashCode().toLong() and 0xFFFFL),
                displayName = rawName,
                localFilePath = destFile.absolutePath,
                mimeType = detectedMime,
                sizeBytes = destFile.length(),
                addedAt = now
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun deleteLocalAttachment(attachment: InvoiceAttachment) {
        try {
            val file = File(attachment.localFilePath)
            if (file.exists() && file.isFile) {
                file.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun resolveExistingAttachmentFiles(attachments: List<InvoiceAttachment>): List<Pair<File, String>> {
        return attachments.mapNotNull { att ->
            val file = File(att.localFilePath)
            if (file.exists() && file.isFile && file.length() > 0L) {
                file to att.mimeType
            } else {
                null
            }
        }
    }

    fun resolveMimeType(resolverMime: String?, fileName: String): String {
        if (!resolverMime.isNullOrBlank() && resolverMime != "application/octet-stream") {
            return resolverMime
        }
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "pdf" -> "application/pdf"
            "xml" -> "text/xml"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    fun resolveCombinedShareMimeType(mimeTypes: List<String>): String {
        if (mimeTypes.isEmpty()) return "application/pdf"
        val distinct = mimeTypes.map { it.lowercase(Locale.ROOT) }.distinct()
        return when {
            distinct.all { it == "application/pdf" } -> "application/pdf"
            distinct.all { it.startsWith("image/") } -> "image/*"
            distinct.size == 1 -> distinct.first()
            else -> "*/*"
        }
    }

    fun formatFileSize(sizeBytes: Long): String {
        if (sizeBytes <= 0L) return ""
        return when {
            sizeBytes < 1024L -> "$sizeBytes B"
            sizeBytes < 1024L * 1024L -> "${(sizeBytes / 1024.0).toInt().coerceAtLeast(1)} KB"
            else -> String.format(Locale("pt", "BR"), "%.1f MB", sizeBytes / (1024.0 * 1024.0))
        }
    }

    fun buildFilesShareIntent(
        context: Context,
        filesWithMime: List<Pair<File, String>>,
        subject: String,
        bodyText: String,
        recipientEmails: List<String> = emptyList()
    ): Intent? {
        if (filesWithMime.isEmpty()) return null
        val uris = ArrayList<Uri>(
            filesWithMime.map { (file, _) ->
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }
        )
        val combinedMime = resolveCombinedShareMimeType(filesWithMime.map { it.second })

        return if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = combinedMime
                putExtra(Intent.EXTRA_STREAM, uris.first())
                clipData = ClipData.newRawUri("Documento Anexo", uris.first())
            }
        } else {
            val clip = ClipData.newRawUri("Documentos Anexos", uris.first())
            for (i in 1 until uris.size) {
                clip.addItem(ClipData.Item(uris[i]))
            }
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = combinedMime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                clipData = clip
            }
        }.apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, bodyText)
            if (recipientEmails.isNotEmpty()) {
                putExtra(Intent.EXTRA_EMAIL, recipientEmails.toTypedArray())
            }
        }
    }
}
