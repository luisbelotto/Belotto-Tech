package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import com.example.data.model.Client
import java.text.Normalizer

data class SharedTicketDraft(
    val suggestedTitle: String,
    val description: String,
    val matchedClientId: Long? = null,
    val matchedClientName: String? = null,
    val matchedBranch: String? = null,
    val matchedPhone: String? = null,
    val matchedEmail: String? = null,
    val matchedHourlyRate: Double? = null,
    val suggestedCategory: String = "Suporte Geral",
    val photoPaths: List<String> = emptyList(),
    val rawText: String = "",
    val draftId: Long = System.nanoTime()
)

data class ExtractedSharePayload(
    val rawText: String,
    val subject: String,
    val streamUris: List<Uri>
)

data class ProcessedStreamsResult(
    val extraText: String,
    val photoPaths: List<String>
)

object ShareIntentHelper {
    const val EXTRA_SHARE_HANDLED = "com.example.EXTRA_SHARE_HANDLED"

    private val whatsAppLineRegex = Regex(
        """^\[\d{1,2}/\d{1,2}(?:/\d{2,4})?,?\s*\d{1,2}:\d{2}(?::\d{2})?]\s*([^:]+):\s*(.*)$"""
    )
    private val greetingPrefixRegex = Regex(
        """^(?:ol[áa]|oi|bom dia|boa tarde|boa noite|tudo bem\??)[,!.\s-]+""",
        RegexOption.IGNORE_CASE
    )

    fun isShareIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        if (intent.getBooleanExtra(EXTRA_SHARE_HANDLED, false)) return false
        val action = intent.action ?: return false
        if (
            action != Intent.ACTION_SEND &&
            action != Intent.ACTION_SEND_MULTIPLE &&
            action != Intent.ACTION_PROCESS_TEXT
        ) {
            return false
        }

        val hasProcessText = !intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT).isNullOrBlank()
        val hasSingleText = !intent.getStringExtra(Intent.EXTRA_TEXT).isNullOrBlank() ||
            !intent.getCharSequenceExtra(Intent.EXTRA_TEXT).isNullOrBlank()
        val hasListText = !intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT).isNullOrEmpty() ||
            !intent.getStringArrayListExtra(Intent.EXTRA_TEXT).isNullOrEmpty()
        val hasStream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) != null ||
            !IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).isNullOrEmpty()
        val hasClipData = intent.clipData != null && intent.clipData!!.itemCount > 0

        return hasProcessText || hasSingleText || hasListText || hasStream || hasClipData
    }

    fun extractPayloadAndMarkHandled(intent: Intent, context: Context? = null): ExtractedSharePayload {
        val textParts = mutableListOf<String>()

        intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
            textParts.add(it)
        }

        val singleText = intent.getStringExtra(Intent.EXTRA_TEXT)
            ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        singleText?.trim()?.takeIf { it.isNotEmpty() }?.let { textParts.add(it) }

        intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT)?.forEach { cs ->
            cs?.toString()?.trim()?.takeIf { it.isNotEmpty() && !textParts.contains(it) }?.let { textParts.add(it) }
        }
        intent.getStringArrayListExtra(Intent.EXTRA_TEXT)?.forEach { str ->
            str?.trim()?.takeIf { it.isNotEmpty() && !textParts.contains(it) }?.let { textParts.add(it) }
        }

        val subjectExtra = intent.getStringExtra(Intent.EXTRA_SUBJECT)
            ?: intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()
            ?: ""

        val uris = LinkedHashSet<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let {
                    uris.add(it)
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.forEach {
                    uris.add(it)
                }
            }
        }

        intent.clipData?.let { clipData ->
            for (i in 0 until clipData.itemCount) {
                val item = clipData.getItemAt(i) ?: continue
                item.uri?.let { uris.add(it) }
                val clipText = item.text?.toString()?.trim()
                    ?: if (item.uri == null && context != null) {
                        runCatching { item.coerceToText(context)?.toString()?.trim() }.getOrNull()
                    } else null
                if (!clipText.isNullOrBlank() && textParts.none { it.contains(clipText) }) {
                    textParts.add(clipText)
                }
            }
        }

        intent.putExtra(EXTRA_SHARE_HANDLED, true)
        return ExtractedSharePayload(
            rawText = textParts.joinToString("\n").trim(),
            subject = subjectExtra.trim(),
            streamUris = uris.take(10)
        )
    }

    fun processSharedStreams(context: Context, streamUris: List<Uri>): ProcessedStreamsResult {
        if (streamUris.isEmpty()) return ProcessedStreamsResult("", emptyList())
        val extraTextParts = mutableListOf<String>()
        val savedPhotos = mutableListOf<String>()

        streamUris.forEach { uri ->
            runCatching {
                val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
                val lastSegment = uri.lastPathSegment.orEmpty().lowercase()
                if (mime.startsWith("text/") || lastSegment.endsWith(".txt")) {
                    val txt = context.contentResolver.openInputStream(uri)?.use { stream ->
                        val bytes = stream.readBytes()
                        val capped = if (bytes.size > 32768) bytes.copyOf(32768) else bytes
                        capped.toString(Charsets.UTF_8).trim()
                    }
                    if (!txt.isNullOrBlank()) {
                        extraTextParts.add(txt)
                    }
                } else if (mime.isBlank() || mime.startsWith("image/")) {
                    PhotoHelper.saveUriToFile(context, uri)?.let { savedPhotos.add(it) }
                }
            }
        }

        return ProcessedStreamsResult(
            extraText = extraTextParts.joinToString("\n\n").trim(),
            photoPaths = savedPhotos
        )
    }

    fun buildDraft(
        rawText: String,
        subject: String = "",
        photoPaths: List<String> = emptyList(),
        clients: List<Client> = emptyList()
    ): SharedTicketDraft {
        val combinedRaw = buildString {
            if (subject.isNotBlank() && !rawText.contains(subject, ignoreCase = true)) {
                append(subject.trim())
                if (rawText.isNotBlank()) append("\n")
            }
            append(rawText.trim())
        }.trim()

        val senders = mutableListOf<String>()
        val cleanBodies = mutableListOf<String>()

        combinedRaw.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isNotEmpty()) {
                val match = whatsAppLineRegex.matchEntire(trimmed)
                if (match != null) {
                    val sender = match.groupValues[1].trim()
                    val body = match.groupValues[2].trim()
                    if (sender.isNotBlank()) senders.add(sender)
                    if (body.isNotBlank()) cleanBodies.add(body)
                } else {
                    cleanBodies.add(trimmed)
                }
            }
        }

        val (matchedClient, matchedBranch) = findBestClientAndBranch(
            fullText = combinedRaw,
            senders = senders,
            clients = clients
        )

        val suggestedTitle = buildSuggestedTitle(
            cleanBodies = cleanBodies,
            hasPhotos = photoPaths.isNotEmpty()
        )

        val description = when {
            combinedRaw.isNotBlank() -> combinedRaw
            photoPaths.isNotEmpty() -> "Foto(s) recebida(s) via WhatsApp Business."
            else -> ""
        }

        val suggestedCategory = guessCategory(combinedRaw)

        return SharedTicketDraft(
            suggestedTitle = suggestedTitle,
            description = description,
            matchedClientId = matchedClient?.id,
            matchedClientName = matchedClient?.name,
            matchedBranch = matchedBranch ?: matchedClient?.branches?.singleOrNull(),
            matchedPhone = matchedClient?.phone,
            matchedEmail = matchedClient?.email,
            matchedHourlyRate = matchedClient?.customHourlyRate,
            suggestedCategory = suggestedCategory,
            photoPaths = photoPaths,
            rawText = combinedRaw
        )
    }

    private fun buildSuggestedTitle(cleanBodies: List<String>, hasPhotos: Boolean): String {
        val firstMeaningful = cleanBodies.firstOrNull { line ->
            !line.equals("<Mídia oculta>", ignoreCase = true) &&
                !line.equals("<Arquivo de mídia oculto>", ignoreCase = true) &&
                !line.equals("Imagem", ignoreCase = true)
        }.orEmpty()

        if (firstMeaningful.isBlank()) {
            return if (hasPhotos) "Chamado via WhatsApp (Foto anexa)" else "Chamado via WhatsApp"
        }

        val withoutGreeting = greetingPrefixRegex.replaceFirst(firstMeaningful, "").trim()
        val candidate = if (withoutGreeting.length >= 6) withoutGreeting else firstMeaningful
        val singleLine = candidate.replace(Regex("""\s+"""), " ").trim()

        if (singleLine.length <= 60) return singleLine
        val cut = singleLine.take(60)
        val lastSpace = cut.lastIndexOf(' ')
        val trimmedCut = if (lastSpace >= 25) cut.substring(0, lastSpace) else cut
        return "$trimmedCut..."
    }

    private fun findBestClientAndBranch(
        fullText: String,
        senders: List<String>,
        clients: List<Client>
    ): Pair<Client?, String?> {
        if (clients.isEmpty()) return null to null

        val normalizedText = normalize(fullText)
        val normalizedSenders = senders.map { normalize(it) }
        val textDigits = fullText.filter { it.isDigit() }

        // 1. Check specific client branch matches first (most informative)
        val branchCandidates = mutableListOf<Pair<Client, String>>()
        for (client in clients) {
            for (branch in client.branches) {
                val normBranch = normalize(branch)
                if (normBranch.length >= 3 && (normalizedText.contains(normBranch) || normalizedSenders.any { it.contains(normBranch) })) {
                    branchCandidates.add(client to branch)
                }
            }
        }
        if (branchCandidates.isNotEmpty()) {
            val best = branchCandidates.maxByOrNull { it.second.length }!!
            return best.first to best.second
        }

        // 2. Check exact or substring client name match (prioritize longest client name)
        val nameCandidates = clients.filter { client ->
            val normName = normalize(client.name)
            normName.length >= 3 && (
                normalizedSenders.any { it.contains(normName) || (it.length >= 3 && normName.contains(it)) } ||
                    normalizedText.contains(normName)
                )
        }
        if (nameCandidates.isNotEmpty()) {
            val bestClient = nameCandidates.maxByOrNull { it.name.length }!!
            return bestClient to null
        }

        // 3. Check phone number match (last 8 or 9 digits)
        if (textDigits.length >= 8) {
            val phoneMatch = clients.firstOrNull { client ->
                val cDigits = client.phone.filter { it.isDigit() }
                if (cDigits.length >= 8) {
                    val tail = cDigits.takeLast(8)
                    textDigits.contains(tail) || senders.any { it.filter { ch -> ch.isDigit() }.contains(tail) }
                } else {
                    false
                }
            }
            if (phoneMatch != null) return phoneMatch to null
        }

        return null to null
    }

    private fun guessCategory(text: String): String {
        val norm = normalize(text)
        if (norm.isBlank()) return "Suporte Geral"
        return when {
            listOf("impressora", "toner", "cartucho", "scanner", "etiqueta", "cupom", "nao imprime", "fiscal").any { norm.contains(it) } ->
                "Impressoras & Periféricos"
            listOf("wi-fi", "wifi", "rede", "roteador", "internet", "switch", "cabo de rede", "sem sinal", "ip").any { norm.contains(it) } ->
                "Redes & Wi-Fi"
            listOf("servidor", "server", "dominio", "active directory", "banco de dados").any { norm.contains(it) } ->
                "Servidores"
            listOf("backup", "nuvem", "cloud", "onedrive", "google drive").any { norm.contains(it) } ->
                "Backup & Cloud"
            listOf("pdv", "sistema", "erp", "nota fiscal", "nfce", "nfe", "software", "windows", "office", "certificado").any { norm.contains(it) } ->
                "Software"
            listOf("fonte", "ssd", "hd", "memoria", "ram", "teclado", "mouse", "monitor", "notebook", "pc ", "computador", "nao liga").any { norm.contains(it) } ->
                "Hardware"
            else -> "Suporte Geral"
        }
    }

    private fun normalize(input: String): String {
        if (input.isBlank()) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return decomposed.replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .lowercase()
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
