package com.example.data.model

enum class TicketPriority(val label: String, val colorHex: Long) {
    BAIXA("Baixa", 0xFF10B981),       // Green
    MEDIA("Média", 0xFF0284C7),       // Blue
    ALTA("Alta", 0xFFF59E0B),         // Amber
    CRITICA("Crítica", 0xFFEF4444)     // Red
}

enum class TicketStatus(val label: String) {
    ABERTO("Aberto"),
    EM_ATENDIMENTO("Em Atendimento"),
    AGUARDANDO("Aguardando Peça/Cliente"),
    CONCLUIDO("Concluído"),
    CANCELADO("Cancelado")
}

data class Ticket(
    val id: Long = 0,
    val ticketNumber: String,
    val clientId: Long,
    val clientName: String,
    val clientBranch: String = "",
    val clientPhone: String = "",
    val clientEmail: String = "",
    val title: String,
    val description: String,
    val equipment: String = "",
    val category: String = "Suporte Geral",
    val priority: TicketPriority = TicketPriority.MEDIA,
    val status: TicketStatus = TicketStatus.ABERTO,
    val hourlyRate: Double = 120.0,
    val workedSeconds: Long = 0L,
    val fixedServiceFee: Double = 0.0,
    val partsAndExpenses: Double = 0.0,
    val partsDescription: String = "",
    val technicianNotes: String = "",
    val solutionNotes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val startedAt: Long? = null,
    val completedAt: Long? = null,
    val isPaid: Boolean = false,
    val paidAt: Long? = null,
    val photos: List<String> = emptyList(),
    val sourceQuoteNumber: String? = null,
    val quoteItems: List<QuoteItem> = emptyList(),
    val quoteDiscount: Double = 0.0,
    val fiscalNoteAttachments: List<InvoiceAttachment> = emptyList(),
    val isDurationManuallyAdjusted: Boolean = false
) {
    val laborCost: Double
        get() = (workedSeconds / 3600.0) * hourlyRate

    val quoteNetTotal: Double
        get() = (quoteItems.sumOf { it.subtotal } - quoteDiscount).coerceAtLeast(0.0)

    val totalAmount: Double
        get() = laborCost + fixedServiceFee + partsAndExpenses

    val hasOpenInvoice: Boolean
        get() = !isPaid && status != TicketStatus.CANCELADO && totalAmount > 0.009

    fun totalAmountWithSeconds(seconds: Long): Double =
        ((seconds / 3600.0) * hourlyRate) + fixedServiceFee + partsAndExpenses

    fun hasOpenInvoiceWithSeconds(seconds: Long): Boolean =
        !isPaid && status != TicketStatus.CANCELADO && totalAmountWithSeconds(seconds) > 0.009

    val formattedDuration: String
        get() {
            val hours = workedSeconds / 3600
            val minutes = (workedSeconds % 3600) / 60
            val seconds = workedSeconds % 60
            return String.format("%02d:%02d:%02d", hours, minutes, seconds)
        }
}
