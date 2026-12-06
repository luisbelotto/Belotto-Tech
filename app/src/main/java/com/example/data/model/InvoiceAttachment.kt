package com.example.data.model

data class InvoiceAttachment(
    val id: Long = System.currentTimeMillis(),
    val displayName: String,
    val localFilePath: String,
    val mimeType: String = "application/pdf",
    val sizeBytes: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
) {
    val shortTypeLabel: String
        get() = when {
            mimeType.contains("pdf", ignoreCase = true) || displayName.endsWith(".pdf", ignoreCase = true) -> "PDF"
            mimeType.contains("xml", ignoreCase = true) || displayName.endsWith(".xml", ignoreCase = true) -> "XML"
            mimeType.startsWith("image/", ignoreCase = true) -> "IMG"
            else -> "ARQ"
        }
}
