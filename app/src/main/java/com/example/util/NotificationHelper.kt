package com.example.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity

object NotificationHelper {
    const val CHANNEL_ID_TIMER = "belotto_tech_timer"
    const val CHANNEL_ID_ALERTS = "belotto_tech_alerts"
    const val EXTRA_CONTRACT_INVOICE_ID = "extra_contract_invoice_id"
    const val EXTRA_OVERDUE_CONTRACT_INVOICE_ID = "extra_overdue_contract_invoice_id"
    const val EXTRA_SALE_ID = "extra_sale_id"
    private val notificationSeq = java.util.concurrent.atomic.AtomicInteger(1000)

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val timerChannel = NotificationChannel(
                CHANNEL_ID_TIMER,
                "Cronômetro de Atendimento",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Notificação contínua do tempo de atendimento em andamento"
                setShowBadge(false)
            }

            val alertsChannel = NotificationChannel(
                CHANNEL_ID_ALERTS,
                "Alertas & Backups",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notificações de chamados e backups automáticos"
            }

            manager.createNotificationChannel(timerChannel)
            manager.createNotificationChannel(alertsChannel)
        }
    }

    fun showNotification(
        context: Context,
        notificationId: Int,
        title: String,
        message: String,
        contractInvoiceId: Long? = null,
        overdueContractInvoiceId: Long? = null,
        saleId: Long? = null
    ) {
        createChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (contractInvoiceId != null && contractInvoiceId > 0L) {
                putExtra(EXTRA_CONTRACT_INVOICE_ID, contractInvoiceId)
            }
            if (overdueContractInvoiceId != null && overdueContractInvoiceId > 0L) {
                putExtra(EXTRA_OVERDUE_CONTRACT_INVOICE_ID, overdueContractInvoiceId)
            }
            if (saleId != null && saleId > 0L) {
                putExtra(EXTRA_SALE_ID, saleId)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_ALERTS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        manager.notify(notificationId, notification)
    }

    fun sendNotification(
        context: Context,
        title: String,
        message: String,
        contractInvoiceId: Long? = null,
        overdueContractInvoiceId: Long? = null,
        saleId: Long? = null
    ) {
        showNotification(
            context = context,
            notificationId = notificationSeq.incrementAndGet(),
            title = title,
            message = message,
            contractInvoiceId = contractInvoiceId,
            overdueContractInvoiceId = overdueContractInvoiceId,
            saleId = saleId
        )
    }
}
