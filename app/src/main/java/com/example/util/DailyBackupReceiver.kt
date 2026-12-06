package com.example.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DailyBackupReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        // Schedule next day's backup at 20:00
        scheduleDailyAlarm(context)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Check and generate automatic contract invoices 5 days before due date
                try {
                    val repo = com.example.data.repository.TechDeskRepository(context)
                    val generatedInvoices = repo.processDueContractInvoices()
                    val dateFmt = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("pt", "BR"))
                    generatedInvoices.forEach { inv ->
                        val dueFmt = dateFmt.format(java.util.Date(inv.dueDate))
                        repo.addNotification(
                            title = "Fatura Criada (5d antes) • ${inv.invoiceNumber}",
                            message = "${inv.clientName} • Venc. $dueFmt. Pronta para enviar ao cliente."
                        )
                        NotificationHelper.sendNotification(
                            context = context,
                            title = "Enviar Fatura ${inv.invoiceNumber} • ${inv.clientName}",
                            message = "Gerada 5 dias antes do vencimento ($dueFmt). Toque para enviar.",
                            contractInvoiceId = inv.id
                        )
                    }

                    val overdueInvoices = repo.processOverdueContractInvoices()
                    overdueInvoices.forEach { inv ->
                        val dueFmt = dateFmt.format(java.util.Date(inv.dueDate))
                        val daysLate = com.example.data.model.ContractBillingHelper.daysOverdue(inv.dueDate)
                        repo.addNotification(
                            title = "Fatura Vencida (+${daysLate}d) • ${inv.invoiceNumber}",
                            message = "${inv.clientName} • Venc. $dueFmt em aberto. Toque para confirmar se deseja enviar aviso."
                        )
                        NotificationHelper.sendNotification(
                            context = context,
                            title = "Aviso de Vencido: ${inv.invoiceNumber} • ${inv.clientName}",
                            message = "Em aberto há $daysLate dia(s) (venc. $dueFmt). Nada foi enviado ao cliente — toque para confirmar.",
                            overdueContractInvoiceId = inv.id
                        )
                    }

                    val saleReminders = repo.processDueSaleReminders()
                    val currencyFmt = java.text.NumberFormat.getCurrencyInstance(java.util.Locale("pt", "BR"))
                    saleReminders.forEach { reminder ->
                        val dueFmt = dateFmt.format(java.util.Date(reminder.installment.dueDate))
                        val amountFmt = currencyFmt.format(reminder.installment.amount)
                        val titlePrefix = when (reminder.kind) {
                            com.example.data.model.InstallmentReminderKind.OVERDUE ->
                                "Parcela Vencida (${kotlin.math.abs(reminder.daysDelta)}d)"
                            com.example.data.model.InstallmentReminderKind.DUE_TODAY ->
                                "Parcela Vence Hoje"
                            com.example.data.model.InstallmentReminderKind.DUE_SOON ->
                                "Lembrete de Parcela (${reminder.daysDelta}d)"
                            else -> "Lembrete de Cobrança"
                        }
                        val notifTitle = "$titlePrefix • ${reminder.sale.saleNumber} (${reminder.installment.number}/${reminder.installment.totalInstallments})"
                        val notifMsg = "${reminder.sale.clientName} • $amountFmt • Venc. $dueFmt"
                        repo.addNotification(title = notifTitle, message = notifMsg)
                        NotificationHelper.sendNotification(
                            context = context,
                            title = notifTitle,
                            message = notifMsg,
                            saleId = reminder.sale.id
                        )
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                val result = BackupManager.executeBackupWithDriveSync(context, isBackground = true)
                if (result.localSuccess) {
                    val driveSuffix = when {
                        result.driveSuccess -> " Cópia enviada para Google Drive (${GoogleDriveBackupHelper.DRIVE_FOLDER_NAME})."
                        result.driveAttempted -> " (Drive pendente: ${result.driveMessage})"
                        else -> ""
                    }
                    NotificationHelper.sendNotification(
                        context = context,
                        title = "Backup Diário Realizado (20:00)",
                        message = "Backup automático de segurança concluído.$driveSuffix"
                    )
                } else {
                    NotificationHelper.sendNotification(
                        context = context,
                        title = "Alerta de Backup",
                        message = "Não foi possível concluir o backup automático: ${result.localFilePath}"
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val REQUEST_CODE = 88200

        fun scheduleDailyAlarm(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, DailyBackupReceiver::class.java)
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags)

            val calendar = Calendar.getInstance().apply {
                timeInMillis = System.currentTimeMillis()
                set(Calendar.HOUR_OF_DAY, 20)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                // If it is already past 20:00 today, schedule for 20:00 tomorrow
                if (timeInMillis <= System.currentTimeMillis()) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        calendar.timeInMillis,
                        pendingIntent
                    )
                } else {
                    alarmManager.setRepeating(
                        AlarmManager.RTC_WAKEUP,
                        calendar.timeInMillis,
                        AlarmManager.INTERVAL_DAY,
                        pendingIntent
                    )
                }
            } catch (e: Exception) {
                // In case exact alarm permission is restricted, fallback to inexact set
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    calendar.timeInMillis,
                    pendingIntent
                )
            }
        }
    }
}
