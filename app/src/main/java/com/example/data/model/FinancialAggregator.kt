package com.example.data.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class PaymentOrigin(val label: String, val colorHex: Long) {
    TICKET("Chamados", 0xFF0284C7L),
    CONTRACT("Contratos", 0xFF7C3AEDL),
    SALE("Vendas", 0xFF10B981L)
}

enum class FinancialPeriod(val label: String) {
    MES("Por Mês"),
    ULTIMOS_30_DIAS("30 Dias"),
    ULTIMOS_6_MESES("6 Meses"),
    TODOS("Tudo")
}

data class ReceivedPaymentEntry(
    val id: String,
    val origin: PaymentOrigin,
    val documentNumber: String,
    val clientName: String,
    val clientBranch: String = "",
    val description: String,
    val paymentDate: Long,
    val amount: Double,
    val paymentMethodLabel: String
)

enum class PendingReceivableStatus(val label: String) {
    EM_ABERTO("Em Aberto"),
    VENCE_HOJE("Vence Hoje"),
    VENCIDO("Vencido")
}

data class PendingReceivableEntry(
    val id: String,
    val origin: PaymentOrigin,
    val documentNumber: String,
    val clientName: String,
    val clientBranch: String = "",
    val description: String,
    val dueDateMillis: Long?,
    val createdDateMillis: Long,
    val amount: Double,
    val status: PendingReceivableStatus,
    val daysOverdue: Int = 0
)

data class MonthlyFinancialPoint(
    val year: Int,
    val monthZeroBased: Int,
    val label: String,
    val ticketAmount: Double,
    val contractAmount: Double,
    val saleAmount: Double
) {
    val totalAmount: Double
        get() = ticketAmount + contractAmount + saleAmount
}

data class OriginFinancialStat(
    val origin: PaymentOrigin,
    val count: Int,
    val totalAmount: Double,
    val percentage: Float
)

data class ClientFinancialStat(
    val clientName: String,
    val count: Int,
    val totalAmount: Double,
    val percentage: Float
)

data class FinancialSummary(
    val entries: List<ReceivedPaymentEntry>,
    val pendingEntries: List<PendingReceivableEntry> = emptyList(),
    val totalReceived: Double,
    val totalTicketsReceived: Double,
    val totalContractsReceived: Double,
    val totalSalesReceived: Double,
    val totalPendingReceivables: Double,
    val overduePendingAmount: Double = 0.0,
    val totalOverdueSalesAmount: Double,
    val originStats: List<OriginFinancialStat>,
    val monthlyPoints: List<MonthlyFinancialPoint>,
    val topClients: List<ClientFinancialStat>
)

object FinancialAggregator {

    fun collectAllReceivedPayments(
        tickets: List<Ticket>,
        contractInvoices: List<ContractInvoice>,
        sales: List<Sale>
    ): List<ReceivedPaymentEntry> {
        val list = mutableListOf<ReceivedPaymentEntry>()

        // 1. Paid Tickets
        tickets.forEach { ticket ->
            if (ticket.isPaid && ticket.totalAmount > 0.009) {
                val paidDate = ticket.paidAt ?: ticket.completedAt ?: ticket.createdAt
                list.add(
                    ReceivedPaymentEntry(
                        id = "ticket_${ticket.id}",
                        origin = PaymentOrigin.TICKET,
                        documentNumber = ticket.ticketNumber,
                        clientName = ticket.clientName,
                        clientBranch = ticket.clientBranch,
                        description = ticket.title.ifBlank { "Atendimento técnico" },
                        paymentDate = paidDate,
                        amount = ticket.totalAmount,
                        paymentMethodLabel = "OS Paga"
                    )
                )
            }
        }

        // 2. Paid Contract Invoices
        contractInvoices.forEach { inv ->
            if (inv.isPaid && inv.amount > 0.009) {
                val paidDate = inv.paidAt ?: inv.dueDate
                list.add(
                    ReceivedPaymentEntry(
                        id = "contract_${inv.id}",
                        origin = PaymentOrigin.CONTRACT,
                        documentNumber = inv.invoiceNumber,
                        clientName = inv.clientName,
                        clientBranch = inv.clientBranch,
                        description = "${inv.title} (${inv.referenceLabel})".trim(),
                        paymentDate = paidDate,
                        amount = inv.amount,
                        paymentMethodLabel = "Contrato Fixo"
                    )
                )
            }
        }

        // 3. Paid Sales (À Vista, Entrada, and Parcelas)
        sales.forEach { sale ->
            when (sale.paymentType) {
                SalePaymentType.A_VISTA -> {
                    if (sale.isCashPaid && sale.totalAmount > 0.009) {
                        list.add(
                            ReceivedPaymentEntry(
                                id = "sale_cash_${sale.id}",
                                origin = PaymentOrigin.SALE,
                                documentNumber = sale.saleNumber,
                                clientName = sale.clientName,
                                clientBranch = sale.clientBranch,
                                description = sale.title.ifBlank { "Venda à vista" },
                                paymentDate = sale.cashPaidAt ?: sale.saleDate,
                                amount = sale.totalAmount,
                                paymentMethodLabel = sale.paymentMethod.label
                            )
                        )
                    }
                }
                SalePaymentType.PARCELADO -> {
                    if (sale.downPayment > 0.009 && sale.downPaymentPaid) {
                        list.add(
                            ReceivedPaymentEntry(
                                id = "sale_down_${sale.id}",
                                origin = PaymentOrigin.SALE,
                                documentNumber = sale.saleNumber,
                                clientName = sale.clientName,
                                clientBranch = sale.clientBranch,
                                description = "${sale.title.ifBlank { "Venda" }} • Entrada",
                                paymentDate = sale.downPaymentPaidAt ?: sale.saleDate,
                                amount = sale.downPayment,
                                paymentMethodLabel = sale.paymentMethod.label
                            )
                        )
                    }
                    sale.installments.filter { it.isPaid && it.amount > 0.009 }.forEach { inst ->
                        list.add(
                            ReceivedPaymentEntry(
                                id = "sale_inst_${sale.id}_${inst.id}",
                                origin = PaymentOrigin.SALE,
                                documentNumber = sale.saleNumber,
                                clientName = sale.clientName,
                                clientBranch = sale.clientBranch,
                                description = "${sale.title.ifBlank { "Venda" }} • Parcela ${inst.number}/${inst.totalInstallments}",
                                paymentDate = inst.paidAt ?: inst.dueDate,
                                amount = inst.amount,
                                paymentMethodLabel = inst.paymentMethod.ifBlank { sale.paymentMethod.label }
                            )
                        )
                    }
                }
            }
        }

        return list.sortedByDescending { it.paymentDate }
    }

    fun collectAllPendingReceivables(
        tickets: List<Ticket>,
        contractInvoices: List<ContractInvoice>,
        sales: List<Sale>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<PendingReceivableEntry> {
        val list = mutableListOf<PendingReceivableEntry>()

        val saleIdsIncludedInOpenContracts = contractInvoices
            .filter { !it.isPaid }
            .flatMap { it.includedSales }
            .map { it.saleId }
            .toSet()

        // 1. Open Tickets
        tickets.forEach { ticket ->
            if (ticket.hasOpenInvoice && ticket.totalAmount > 0.009) {
                list.add(
                    PendingReceivableEntry(
                        id = "pending_ticket_${ticket.id}",
                        origin = PaymentOrigin.TICKET,
                        documentNumber = ticket.ticketNumber,
                        clientName = ticket.clientName,
                        clientBranch = ticket.clientBranch,
                        description = ticket.title.ifBlank { "Atendimento técnico" },
                        dueDateMillis = null,
                        createdDateMillis = ticket.createdAt,
                        amount = ticket.totalAmount,
                        status = PendingReceivableStatus.EM_ABERTO,
                        daysOverdue = 0
                    )
                )
            }
        }

        // 2. Open Contract Invoices
        contractInvoices.forEach { inv ->
            if (!inv.isPaid && inv.amount > 0.009) {
                val delta = SaleBillingHelper.daysUntilDueExact(inv.dueDate, nowMillis)
                val status = when {
                    delta < 0 -> PendingReceivableStatus.VENCIDO
                    delta == 0 -> PendingReceivableStatus.VENCE_HOJE
                    else -> PendingReceivableStatus.EM_ABERTO
                }
                val baseDesc = "${inv.title} (${inv.referenceLabel})".trim()
                val fullDesc = if (inv.includedSales.isNotEmpty()) {
                    "$baseDesc + ${inv.includedSales.size} venda(s)"
                } else {
                    baseDesc
                }
                list.add(
                    PendingReceivableEntry(
                        id = "pending_contract_${inv.id}",
                        origin = PaymentOrigin.CONTRACT,
                        documentNumber = inv.invoiceNumber,
                        clientName = inv.clientName,
                        clientBranch = inv.clientBranch,
                        description = fullDesc,
                        dueDateMillis = inv.dueDate,
                        createdDateMillis = inv.createdAt,
                        amount = inv.amount,
                        status = status,
                        daysOverdue = if (delta < 0) -delta else 0
                    )
                )
            }
        }

        // 3. Open Sales (excluding sales already billed in open contract invoices)
        sales.forEach { sale ->
            if (sale.id in saleIdsIncludedInOpenContracts) {
                return@forEach
            }
            when (sale.paymentType) {
                SalePaymentType.A_VISTA -> {
                    if (!sale.isCashPaid && sale.totalAmount > 0.009) {
                        list.add(
                            PendingReceivableEntry(
                                id = "pending_sale_cash_${sale.id}",
                                origin = PaymentOrigin.SALE,
                                documentNumber = sale.saleNumber,
                                clientName = sale.clientName,
                                clientBranch = sale.clientBranch,
                                description = "${sale.title.ifBlank { "Venda à vista" }} • À Vista",
                                dueDateMillis = sale.saleDate,
                                createdDateMillis = sale.saleDate,
                                amount = sale.totalAmount,
                                status = PendingReceivableStatus.EM_ABERTO,
                                daysOverdue = 0
                            )
                        )
                    }
                }
                SalePaymentType.PARCELADO -> {
                    if (sale.downPayment > 0.009 && !sale.downPaymentPaid) {
                        list.add(
                            PendingReceivableEntry(
                                id = "pending_sale_down_${sale.id}",
                                origin = PaymentOrigin.SALE,
                                documentNumber = sale.saleNumber,
                                clientName = sale.clientName,
                                clientBranch = sale.clientBranch,
                                description = "${sale.title.ifBlank { "Venda" }} • Entrada",
                                dueDateMillis = sale.saleDate,
                                createdDateMillis = sale.saleDate,
                                amount = sale.downPayment,
                                status = PendingReceivableStatus.EM_ABERTO,
                                daysOverdue = 0
                            )
                        )
                    }
                    sale.installments.filter { !it.isPaid && it.amount > 0.009 }.forEach { inst ->
                        val delta = SaleBillingHelper.daysUntilDueExact(inst.dueDate, nowMillis)
                        val status = when {
                            delta < 0 -> PendingReceivableStatus.VENCIDO
                            delta == 0 -> PendingReceivableStatus.VENCE_HOJE
                            else -> PendingReceivableStatus.EM_ABERTO
                        }
                        list.add(
                            PendingReceivableEntry(
                                id = "pending_sale_inst_${sale.id}_${inst.id}",
                                origin = PaymentOrigin.SALE,
                                documentNumber = sale.saleNumber,
                                clientName = sale.clientName,
                                clientBranch = sale.clientBranch,
                                description = "${sale.title.ifBlank { "Venda" }} • Parcela ${inst.number}/${inst.totalInstallments}",
                                dueDateMillis = inst.dueDate,
                                createdDateMillis = sale.saleDate,
                                amount = inst.amount,
                                status = status,
                                daysOverdue = if (delta < 0) -delta else 0
                            )
                        )
                    }
                }
            }
        }

        return list.sortedWith(
            compareBy<PendingReceivableEntry> {
                when (it.status) {
                    PendingReceivableStatus.VENCIDO -> 0
                    PendingReceivableStatus.VENCE_HOJE -> 1
                    PendingReceivableStatus.EM_ABERTO -> 2
                }
            }
                .thenByDescending { it.daysOverdue }
                .thenBy { it.dueDateMillis ?: it.createdDateMillis }
        )
    }

    fun calculatePendingReceivables(
        tickets: List<Ticket>,
        contractInvoices: List<ContractInvoice>,
        sales: List<Sale>
    ): Double {
        return collectAllPendingReceivables(tickets, contractInvoices, sales).sumOf { it.amount }
    }

    fun buildSummary(
        tickets: List<Ticket>,
        contractInvoices: List<ContractInvoice>,
        sales: List<Sale>,
        period: FinancialPeriod,
        selectedYear: Int,
        selectedMonthZeroBased: Int,
        originFilter: PaymentOrigin? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): FinancialSummary {
        val allEntries = collectAllReceivedPayments(tickets, contractInvoices, sales)

        val periodFiltered = allEntries.filter { entry ->
            matchesPeriod(
                timestamp = entry.paymentDate,
                period = period,
                selectedYear = selectedYear,
                selectedMonthZeroBased = selectedMonthZeroBased,
                nowMillis = nowMillis
            )
        }

        val originFiltered = if (originFilter != null) {
            periodFiltered.filter { it.origin == originFilter }
        } else {
            periodFiltered
        }

        val totalTickets = originFiltered.filter { it.origin == PaymentOrigin.TICKET }.sumOf { it.amount }
        val totalContracts = originFiltered.filter { it.origin == PaymentOrigin.CONTRACT }.sumOf { it.amount }
        val totalSales = originFiltered.filter { it.origin == PaymentOrigin.SALE }.sumOf { it.amount }
        val totalReceived = totalTickets + totalContracts + totalSales

        val originStats = PaymentOrigin.values().mapNotNull { origin ->
            val group = originFiltered.filter { it.origin == origin }
            val sum = group.sumOf { it.amount }
            if (group.isEmpty() || sum <= 0.009) {
                null
            } else {
                val pct = if (totalReceived > 0.0) ((sum / totalReceived) * 100.0).toFloat() else 0f
                OriginFinancialStat(
                    origin = origin,
                    count = group.size,
                    totalAmount = sum,
                    percentage = pct
                )
            }
        }

        // Last 6 months ending at selectedYear/selectedMonthZeroBased (if MES) or current month
        val anchorCal = Calendar.getInstance().apply {
            if (period == FinancialPeriod.MES) {
                set(Calendar.YEAR, selectedYear)
                set(Calendar.MONTH, selectedMonthZeroBased)
            } else {
                timeInMillis = nowMillis
            }
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val monthNameFmt = SimpleDateFormat("MMM", Locale("pt", "BR"))
        val chartEntries = if (originFilter != null) {
            allEntries.filter { it.origin == originFilter }
        } else {
            allEntries
        }

        val monthlyPoints = (5 downTo 0).map { offset ->
            val mCal = (anchorCal.clone() as Calendar).apply {
                add(Calendar.MONTH, -offset)
            }
            val yr = mCal.get(Calendar.YEAR)
            val mo = mCal.get(Calendar.MONTH)
            val monthEntries = chartEntries.filter { entry ->
                val eCal = Calendar.getInstance().apply { timeInMillis = entry.paymentDate }
                eCal.get(Calendar.YEAR) == yr && eCal.get(Calendar.MONTH) == mo
            }
            val rawLabel = monthNameFmt.format(Date(mCal.timeInMillis))
                .replace(".", "")
                .replaceFirstChar { it.uppercase() }
            MonthlyFinancialPoint(
                year = yr,
                monthZeroBased = mo,
                label = rawLabel,
                ticketAmount = monthEntries.filter { it.origin == PaymentOrigin.TICKET }.sumOf { it.amount },
                contractAmount = monthEntries.filter { it.origin == PaymentOrigin.CONTRACT }.sumOf { it.amount },
                saleAmount = monthEntries.filter { it.origin == PaymentOrigin.SALE }.sumOf { it.amount }
            )
        }

        val topClients = originFiltered
            .groupBy { it.clientName.trim().ifBlank { "Cliente Avulso" } }
            .map { (clientName, group) ->
                val sum = group.sumOf { it.amount }
                val pct = if (totalReceived > 0.0) ((sum / totalReceived) * 100.0).toFloat() else 0f
                ClientFinancialStat(
                    clientName = clientName,
                    count = group.size,
                    totalAmount = sum,
                    percentage = pct
                )
            }
            .sortedByDescending { it.totalAmount }
            .take(6)

        val allPending = collectAllPendingReceivables(tickets, contractInvoices, sales, nowMillis)
        val filteredPending = if (originFilter != null) {
            allPending.filter { it.origin == originFilter }
        } else {
            allPending
        }
        val pendingReceivables = filteredPending.sumOf { it.amount }
        val overduePendingAmount = filteredPending
            .filter { it.status == PendingReceivableStatus.VENCIDO }
            .sumOf { it.amount }
        val overdueSalesAmount = SaleBillingHelper.collectActiveReminders(sales, nowMillis)
            .filter { it.kind == InstallmentReminderKind.OVERDUE }
            .sumOf { it.installment.amount }

        return FinancialSummary(
            entries = originFiltered,
            pendingEntries = filteredPending,
            totalReceived = totalReceived,
            totalTicketsReceived = totalTickets,
            totalContractsReceived = totalContracts,
            totalSalesReceived = totalSales,
            totalPendingReceivables = pendingReceivables,
            overduePendingAmount = overduePendingAmount,
            totalOverdueSalesAmount = overdueSalesAmount,
            originStats = originStats,
            monthlyPoints = monthlyPoints,
            topClients = topClients
        )
    }

    private fun matchesPeriod(
        timestamp: Long,
        period: FinancialPeriod,
        selectedYear: Int,
        selectedMonthZeroBased: Int,
        nowMillis: Long
    ): Boolean {
        return when (period) {
            FinancialPeriod.TODOS -> true
            FinancialPeriod.ULTIMOS_30_DIAS -> {
                val cutoff = nowMillis - 30L * 86_400_000L
                timestamp >= cutoff
            }
            FinancialPeriod.ULTIMOS_6_MESES -> {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = nowMillis
                    add(Calendar.MONTH, -6)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                timestamp >= cal.timeInMillis
            }
            FinancialPeriod.MES -> {
                val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
                cal.get(Calendar.YEAR) == selectedYear && cal.get(Calendar.MONTH) == selectedMonthZeroBased
            }
        }
    }

    fun formatMonthYearLabel(year: Int, monthZeroBased: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val fmt = SimpleDateFormat("MMMM 'de' yyyy", Locale("pt", "BR"))
        return fmt.format(cal.time).replaceFirstChar { it.uppercase() }
    }
}
