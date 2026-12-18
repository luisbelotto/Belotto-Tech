package com.example.data.model

enum class CostCategory(
    val label: String,
    val shortLabel: String,
    val colorHex: Long
) {
    EQUIPAMENTO_VENDA("Equipamentos / Produtos (Vendas)", "Equipamentos", 0xFFDC2626L),
    SERVICO_TERCEIRIZADO("Serviços Terceirizados", "Terceirizados", 0xFFEA580CL),
    TRANSPORTE_APP("App de Transporte (Uber/99)", "App Transporte", 0xFFD97706L),
    ENTREGA_FRETE("Entregas / Frete / Motoboy", "Entregas", 0xFF0284C7L),
    OUTROS("Outros Custos", "Outros", 0xFF64748BL)
}

data class FinancialCost(
    val id: Long = 0,
    val costNumber: String = "",
    val category: CostCategory = CostCategory.EQUIPAMENTO_VENDA,
    val description: String = "",
    val amount: Double = 0.0,
    val costDate: Long = System.currentTimeMillis(),
    val supplierOrProvider: String = "",
    val paymentMethod: SalePaymentMethod = SalePaymentMethod.PIX,
    val linkedSaleId: Long? = null,
    val linkedSaleNumber: String = "",
    val linkedSaleTitle: String = "",
    val linkedSaleClientName: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
