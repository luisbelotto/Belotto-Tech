package com.example.data.model

enum class QuoteStatus(val label: String) {
    PENDENTE("Aguardando Aprovação"),
    APROVADO("Aprovado"),
    RECUSADO("Recusado")
}

data class QuoteItem(
    val id: Long = System.currentTimeMillis(),
    val description: String,
    val quantity: Double = 1.0,
    val unitPrice: Double = 0.0
) {
    val subtotal: Double
        get() = (quantity * unitPrice).coerceAtLeast(0.0)
}

data class Quote(
    val id: Long = 0,
    val quoteNumber: String,
    val clientId: Long = 0,
    val clientName: String,
    val clientBranch: String = "",
    val clientPhone: String = "",
    val clientEmail: String = "",
    val title: String,
    val equipment: String = "",
    val category: String = "Suporte Geral",
    val items: List<QuoteItem> = emptyList(),
    val discount: Double = 0.0,
    val validityDays: Int = 5,
    val notes: String = "",
    val status: QuoteStatus = QuoteStatus.PENDENTE,
    val createdAt: Long = System.currentTimeMillis(),
    val approvedAt: Long? = null,
    val convertedTicketId: Long? = null,
    val convertedTicketNumber: String? = null,
    val convertedSaleId: Long? = null,
    val convertedSaleNumber: String? = null
) {
    val subtotalAmount: Double
        get() = items.sumOf { it.subtotal }

    val totalAmount: Double
        get() = (subtotalAmount - discount).coerceAtLeast(0.0)
}
