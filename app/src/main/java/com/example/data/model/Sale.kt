package com.example.data.model

import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToLong

enum class SalePaymentType(val label: String) {
    A_VISTA("À Vista"),
    PARCELADO("Parcelado")
}

enum class SalePaymentMethod(val label: String) {
    PIX("PIX"),
    DINHEIRO("Dinheiro"),
    CARTAO_CREDITO("Cartão de Crédito"),
    CARTAO_DEBITO("Cartão de Débito"),
    BOLETO("Boleto"),
    TRANSFERENCIA("Transferência")
}

data class SaleItem(
    val id: Long = System.currentTimeMillis(),
    val description: String,
    val quantity: Double = 1.0,
    val unitPrice: Double = 0.0
) {
    val subtotal: Double
        get() = (quantity * unitPrice).coerceAtLeast(0.0)
}

data class SaleInstallment(
    val id: Long = 0,
    val number: Int,
    val totalInstallments: Int,
    val amount: Double,
    val dueDate: Long,
    val isPaid: Boolean = false,
    val paidAt: Long? = null,
    val paymentMethod: String = "",
    val dueReminderSentAt: Long? = null,
    val overdueReminderSentAt: Long? = null,
    val paidViaContractInvoiceId: Long? = null
)

data class Sale(
    val id: Long = 0,
    val saleNumber: String = "",
    val clientId: Long = 0,
    val clientName: String,
    val clientBranch: String = "",
    val clientPhone: String = "",
    val clientEmail: String = "",
    val title: String = "",
    val items: List<SaleItem> = emptyList(),
    val discount: Double = 0.0,
    val paymentType: SalePaymentType = SalePaymentType.A_VISTA,
    val paymentMethod: SalePaymentMethod = SalePaymentMethod.PIX,
    val downPayment: Double = 0.0,
    val downPaymentPaid: Boolean = true,
    val downPaymentPaidAt: Long? = null,
    val installmentCount: Int = 1,
    val firstDueDate: Long = System.currentTimeMillis(),
    val remindersEnabled: Boolean = true,
    val reminderLeadDays: Int = SaleBillingHelper.DEFAULT_REMINDER_LEAD_DAYS,
    val installments: List<SaleInstallment> = emptyList(),
    val notes: String = "",
    val saleDate: Long = System.currentTimeMillis(),
    val isCashPaid: Boolean = false,
    val cashPaidAt: Long? = null,
    val linkedContractId: Long? = null,
    val linkedContractNumber: String = "",
    val linkedContractTitle: String = "",
    val paidViaContractInvoiceId: Long? = null
) {
    val subtotalAmount: Double
        get() = items.sumOf { it.subtotal }

    val totalAmount: Double
        get() = (subtotalAmount - discount).coerceAtLeast(0.0)

    val paidAmount: Double
        get() = when (paymentType) {
            SalePaymentType.A_VISTA -> if (isCashPaid) totalAmount else 0.0
            SalePaymentType.PARCELADO -> {
                val entryPaid = if (downPayment > 0.009 && downPaymentPaid) downPayment else 0.0
                val instPaid = installments.filter { it.isPaid }.sumOf { it.amount }
                (entryPaid + instPaid).coerceAtMost(totalAmount + 0.01)
            }
        }

    val remainingAmount: Double
        get() = (totalAmount - paidAmount).coerceAtLeast(0.0)

    val isFullyPaid: Boolean
        get() = when (paymentType) {
            SalePaymentType.A_VISTA -> isCashPaid
            SalePaymentType.PARCELADO -> {
                val entryOk = downPayment <= 0.009 || downPaymentPaid
                entryOk && installments.isNotEmpty() && installments.all { it.isPaid }
            }
        }

    val nextOpenInstallment: SaleInstallment?
        get() = if (paymentType == SalePaymentType.PARCELADO) {
            installments.filter { !it.isPaid }.minByOrNull { it.dueDate }
        } else {
            null
        }

    val paymentSummaryLabel: String
        get() = when (paymentType) {
            SalePaymentType.A_VISTA -> "À Vista (${paymentMethod.label})"
            SalePaymentType.PARCELADO -> {
                val count = installments.size.coerceAtLeast(installmentCount.coerceAtLeast(2))
                val paidCount = installments.count { it.isPaid }
                "${count}x Parcelas ($paidCount/$count pagas)"
            }
        }
}

enum class InstallmentReminderKind {
    NONE,
    DUE_SOON,
    DUE_TODAY,
    OVERDUE
}

data class PendingSaleReminder(
    val sale: Sale,
    val installment: SaleInstallment,
    val kind: InstallmentReminderKind,
    val daysDelta: Int
)

object SaleBillingHelper {

    const val DEFAULT_REMINDER_LEAD_DAYS = 3

    fun startOfDay(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /**
     * Positive = days remaining until due date (0 = today).
     * Negative = days overdue (e.g. -2 = 2 days overdue).
     */
    fun daysUntilDue(
        dueDate: Long,
        referenceNowMillis: Long = System.currentTimeMillis()
    ): Int {
        val diffMillis = (startOfDay(dueDate) + 12L * 3_600_000L) - startOfDay(referenceNowMillis)
        val rawDays = diffMillis / 86_400_000L
        return if (diffMillis < 0L) {
            -(((-diffMillis) + 86_399_999L - 12L * 3_600_000L) / 86_400_000L).coerceAtLeast(1L).toInt()
        } else {
            rawDays.toInt()
        }
    }

    fun daysUntilDueExact(
        dueDate: Long,
        referenceNowMillis: Long = System.currentTimeMillis()
    ): Int {
        val dueDay = Calendar.getInstance().apply { timeInMillis = startOfDay(dueDate) }
        val refDay = Calendar.getInstance().apply { timeInMillis = startOfDay(referenceNowMillis) }
        val diff = (dueDay.timeInMillis + 12L * 3_600_000L) - (refDay.timeInMillis + 12L * 3_600_000L)
        return Math.round(diff / 86_400_000.0).toInt()
    }

    fun classifyInstallmentReminder(
        sale: Sale,
        installment: SaleInstallment,
        referenceNowMillis: Long = System.currentTimeMillis()
    ): InstallmentReminderKind {
        if (sale.paymentType != SalePaymentType.PARCELADO || !sale.remindersEnabled || installment.isPaid) {
            return InstallmentReminderKind.NONE
        }
        val delta = daysUntilDueExact(installment.dueDate, referenceNowMillis)
        val lead = sale.reminderLeadDays.coerceIn(0, 15)
        return when {
            delta < 0 -> InstallmentReminderKind.OVERDUE
            delta == 0 -> InstallmentReminderKind.DUE_TODAY
            delta <= lead -> InstallmentReminderKind.DUE_SOON
            else -> InstallmentReminderKind.NONE
        }
    }

    fun collectActiveReminders(
        sales: List<Sale>,
        referenceNowMillis: Long = System.currentTimeMillis()
    ): List<PendingSaleReminder> {
        val result = mutableListOf<PendingSaleReminder>()
        sales.forEach { sale ->
            if (sale.paymentType == SalePaymentType.PARCELADO && sale.remindersEnabled) {
                sale.installments.forEach { inst ->
                    val kind = classifyInstallmentReminder(sale, inst, referenceNowMillis)
                    if (kind != InstallmentReminderKind.NONE) {
                        result.add(
                            PendingSaleReminder(
                                sale = sale,
                                installment = inst,
                                kind = kind,
                                daysDelta = daysUntilDueExact(inst.dueDate, referenceNowMillis)
                            )
                        )
                    }
                }
            }
        }
        return result.sortedBy { it.installment.dueDate }
    }

    fun generateInstallments(
        totalAmount: Double,
        downPayment: Double = 0.0,
        installmentCount: Int,
        firstDueDate: Long,
        baseId: Long = System.currentTimeMillis(),
        preferredDueDay: Int? = null
    ): List<SaleInstallment> {
        val safeCount = installmentCount.coerceIn(2, 36)
        val safeDown = downPayment.coerceIn(0.0, totalAmount)
        val financedAmount = (totalAmount - safeDown).coerceAtLeast(0.0)

        val totalCents = (financedAmount * 100.0).roundToLong().coerceAtLeast(0L)
        val baseCents = totalCents / safeCount
        val remainderCents = (totalCents % safeCount).toInt()

        val firstCal = Calendar.getInstance().apply {
            timeInMillis = firstDueDate
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val desiredDay = (preferredDueDay ?: firstCal.get(Calendar.DAY_OF_MONTH)).coerceIn(1, 31)

        return (0 until safeCount).map { idx ->
            val centsForThis = baseCents + if (idx == safeCount - 1) remainderCents else 0
            val dueCal = Calendar.getInstance().apply {
                timeInMillis = firstCal.timeInMillis
                if (idx > 0) {
                    set(Calendar.DAY_OF_MONTH, 1)
                    add(Calendar.MONTH, idx)
                    val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
                    set(Calendar.DAY_OF_MONTH, desiredDay.coerceAtMost(maxDay))
                }
            }
            SaleInstallment(
                id = baseId + idx + 1L,
                number = idx + 1,
                totalInstallments = safeCount,
                amount = centsForThis / 100.0,
                dueDate = dueCal.timeInMillis,
                isPaid = false
            )
        }
    }

    fun formatQuantity(qty: Double): String {
        return if (qty % 1.0 == 0.0) {
            qty.toInt().toString()
        } else {
            String.format(Locale("pt", "BR"), "%.2f", qty)
        }
    }
}
