package com.example.util

import android.content.Context
import com.example.data.model.Client
import com.example.data.model.ClientContract
import com.example.data.model.CompanyProfile
import com.example.data.model.ContractInvoice
import com.example.data.model.FinancialCost
import com.example.data.model.Quote
import com.example.data.model.Sale
import com.example.data.model.Ticket
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BackupManager {
    private val fileDateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private val displayDateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))

    fun createBackupJson(
        clients: List<Client>,
        tickets: List<Ticket>,
        companyProfile: CompanyProfile,
        quotes: List<Quote> = emptyList(),
        contracts: List<ClientContract> = emptyList(),
        contractInvoices: List<ContractInvoice> = emptyList(),
        sales: List<Sale> = emptyList(),
        costs: List<FinancialCost> = emptyList()
    ): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("backupDate", System.currentTimeMillis())
        root.put("formattedDate", displayDateFormat.format(Date()))

        // Clients
        val clientsArr = JSONArray()
        clients.forEach { c ->
            val o = JSONObject()
            o.put("id", c.id)
            o.put("name", c.name)
            o.put("document", c.document)
            o.put("phone", c.phone)
            o.put("email", c.email)
            o.put("address", c.address)
            val branchesArr = JSONArray()
            c.branches.forEach { branchesArr.put(it) }
            o.put("branches", branchesArr)
            if (c.customHourlyRate != null) o.put("customHourlyRate", c.customHourlyRate)
            o.put("notes", c.notes)
            o.put("createdAt", c.createdAt)
            if (!c.logoFilePath.isNullOrBlank()) o.put("logoFilePath", c.logoFilePath)
            clientsArr.put(o)
        }
        root.put("clients", clientsArr)

        // Tickets
        val ticketsArr = JSONArray()
        tickets.forEach { t ->
            val o = JSONObject()
            o.put("id", t.id)
            o.put("ticketNumber", t.ticketNumber)
            o.put("clientId", t.clientId)
            o.put("clientName", t.clientName)
            o.put("clientBranch", t.clientBranch)
            o.put("clientPhone", t.clientPhone)
            o.put("clientEmail", t.clientEmail)
            o.put("title", t.title)
            o.put("description", t.description)
            o.put("equipment", t.equipment)
            o.put("category", t.category)
            o.put("priority", t.priority.name)
            o.put("status", t.status.name)
            o.put("hourlyRate", t.hourlyRate)
            o.put("workedSeconds", t.workedSeconds)
            o.put("fixedServiceFee", t.fixedServiceFee)
            o.put("partsAndExpenses", t.partsAndExpenses)
            o.put("partsDescription", t.partsDescription)
            o.put("technicianNotes", t.technicianNotes)
            o.put("solutionNotes", t.solutionNotes)
            o.put("createdAt", t.createdAt)
            if (t.startedAt != null) o.put("startedAt", t.startedAt)
            if (t.completedAt != null) o.put("completedAt", t.completedAt)
            o.put("isPaid", t.isPaid)
            if (t.paidAt != null) o.put("paidAt", t.paidAt)
            if (!t.sourceQuoteNumber.isNullOrBlank()) o.put("sourceQuoteNumber", t.sourceQuoteNumber)
            if (t.quoteItems.isNotEmpty()) {
                val qItemsArr = JSONArray()
                t.quoteItems.forEach { item ->
                    val itemObj = JSONObject()
                    itemObj.put("id", item.id)
                    itemObj.put("description", item.description)
                    itemObj.put("quantity", item.quantity)
                    itemObj.put("unitPrice", item.unitPrice)
                    qItemsArr.put(itemObj)
                }
                o.put("quoteItems", qItemsArr)
            }
            if (t.quoteDiscount > 0.0) o.put("quoteDiscount", t.quoteDiscount)
            if (t.isDurationManuallyAdjusted) o.put("isDurationManuallyAdjusted", true)
            ticketsArr.put(o)
        }
        root.put("tickets", ticketsArr)

        // Quotes
        val quotesArr = JSONArray()
        quotes.forEach { q ->
            val o = JSONObject()
            o.put("id", q.id)
            o.put("quoteNumber", q.quoteNumber)
            o.put("clientId", q.clientId)
            o.put("clientName", q.clientName)
            o.put("clientBranch", q.clientBranch)
            o.put("clientPhone", q.clientPhone)
            o.put("clientEmail", q.clientEmail)
            o.put("title", q.title)
            o.put("equipment", q.equipment)
            o.put("category", q.category)
            val itemsArr = JSONArray()
            q.items.forEach { item ->
                val itemObj = JSONObject()
                itemObj.put("id", item.id)
                itemObj.put("description", item.description)
                itemObj.put("quantity", item.quantity)
                itemObj.put("unitPrice", item.unitPrice)
                itemsArr.put(itemObj)
            }
            o.put("items", itemsArr)
            o.put("discount", q.discount)
            o.put("validityDays", q.validityDays)
            o.put("notes", q.notes)
            o.put("status", q.status.name)
            o.put("createdAt", q.createdAt)
            if (q.approvedAt != null) o.put("approvedAt", q.approvedAt)
            if (q.convertedTicketId != null) o.put("convertedTicketId", q.convertedTicketId)
            if (!q.convertedTicketNumber.isNullOrBlank()) o.put("convertedTicketNumber", q.convertedTicketNumber)
            if (q.convertedSaleId != null) o.put("convertedSaleId", q.convertedSaleId)
            if (!q.convertedSaleNumber.isNullOrBlank()) o.put("convertedSaleNumber", q.convertedSaleNumber)
            quotesArr.put(o)
        }
        root.put("quotes", quotesArr)

        // Company Profile
        val comp = JSONObject()
        comp.put("companyName", companyProfile.companyName)
        comp.put("document", companyProfile.document)
        comp.put("phone", companyProfile.phone)
        comp.put("email", companyProfile.email)
        comp.put("address", companyProfile.address)
        comp.put("technicianName", companyProfile.technicianName)
        comp.put("defaultHourlyRate", companyProfile.defaultHourlyRate)
        comp.put("pixKey", companyProfile.pixKey)
        comp.put("pixKeyType", companyProfile.pixKeyType)
        comp.put("bankInfo", companyProfile.bankInfo)
        comp.put("invoiceNotes", companyProfile.invoiceNotes)
        comp.put("logoFilePath", companyProfile.logoFilePath ?: "")
        comp.put(
            "website",
            companyProfile.website.trim()
                .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
                .ifBlank { "www.belottoinfo.com.br" }
        )
        root.put("companyProfile", comp)

        // Contracts
        val contractsArr = JSONArray()
        contracts.forEach { ctr ->
            val o = JSONObject()
            o.put("id", ctr.id)
            o.put("contractNumber", ctr.contractNumber)
            o.put("clientId", ctr.clientId)
            o.put("clientName", ctr.clientName)
            o.put("clientBranch", ctr.clientBranch)
            o.put("clientPhone", ctr.clientPhone)
            o.put("clientEmail", ctr.clientEmail)
            o.put("title", ctr.title)
            o.put("description", ctr.description)
            o.put("amount", ctr.amount)
            o.put("recurrence", ctr.recurrence.name)
            o.put("customIntervalValue", ctr.customIntervalValue)
            o.put("customIntervalUnit", ctr.customIntervalUnit.name)
            o.put("dueDay", ctr.dueDay)
            o.put("startDate", ctr.startDate)
            o.put("nextBillingDate", ctr.nextBillingDate)
            o.put("status", ctr.status.name)
            o.put("autoGenerateInvoices", ctr.autoGenerateInvoices)
            o.put("notes", ctr.notes)
            o.put("createdAt", ctr.createdAt)
            if (ctr.lastBilledAt != null) o.put("lastBilledAt", ctr.lastBilledAt)
            contractsArr.put(o)
        }
        root.put("contracts", contractsArr)

        // Contract Invoices
        val contractInvoicesArr = JSONArray()
        contractInvoices.forEach { inv ->
            val o = JSONObject()
            o.put("id", inv.id)
            o.put("invoiceNumber", inv.invoiceNumber)
            o.put("contractId", inv.contractId)
            o.put("contractNumber", inv.contractNumber)
            o.put("clientId", inv.clientId)
            o.put("clientName", inv.clientName)
            o.put("clientBranch", inv.clientBranch)
            o.put("clientPhone", inv.clientPhone)
            o.put("clientEmail", inv.clientEmail)
            o.put("title", inv.title)
            o.put("description", inv.description)
            o.put("referenceLabel", inv.referenceLabel)
            o.put("periodStartAt", inv.periodStartAt)
            o.put("periodEndAt", inv.periodEndAt)
            o.put("dueDate", inv.dueDate)
            o.put("amount", inv.amount)
            o.put("contractBaseAmount", inv.contractBaseAmount)
            o.put("isPaid", inv.isPaid)
            if (inv.paidAt != null) o.put("paidAt", inv.paidAt)
            o.put("autoGenerated", inv.autoGenerated)
            if (inv.sentToClientAt != null) o.put("sentToClientAt", inv.sentToClientAt)
            o.put("createdAt", inv.createdAt)
            if (inv.includedSales.isNotEmpty()) {
                val includedArr = JSONArray()
                inv.includedSales.forEach { s ->
                    val sObj = JSONObject()
                    sObj.put("saleId", s.saleId)
                    sObj.put("saleNumber", s.saleNumber)
                    sObj.put("title", s.title)
                    sObj.put("amount", s.amount)
                    sObj.put("summary", s.summary)
                    if (s.installmentId != null) sObj.put("installmentId", s.installmentId)
                    if (s.installmentNumber != null) sObj.put("installmentNumber", s.installmentNumber)
                    if (s.totalInstallments != null) sObj.put("totalInstallments", s.totalInstallments)
                    includedArr.put(sObj)
                }
                o.put("includedSales", includedArr)
            }
            contractInvoicesArr.put(o)
        }
        root.put("contractInvoices", contractInvoicesArr)

        // Sales
        val salesArr = JSONArray()
        sales.forEach { sale ->
            val o = JSONObject()
            o.put("id", sale.id)
            o.put("saleNumber", sale.saleNumber)
            o.put("clientId", sale.clientId)
            o.put("clientName", sale.clientName)
            o.put("clientBranch", sale.clientBranch)
            o.put("clientPhone", sale.clientPhone)
            o.put("clientEmail", sale.clientEmail)
            o.put("title", sale.title)
            val itemsArr = JSONArray()
            sale.items.forEach { item ->
                val iObj = JSONObject()
                iObj.put("id", item.id)
                iObj.put("description", item.description)
                iObj.put("quantity", item.quantity)
                iObj.put("unitPrice", item.unitPrice)
                itemsArr.put(iObj)
            }
            o.put("items", itemsArr)
            o.put("discount", sale.discount)
            o.put("paymentType", sale.paymentType.name)
            o.put("paymentMethod", sale.paymentMethod.name)
            o.put("downPayment", sale.downPayment)
            o.put("downPaymentPaid", sale.downPaymentPaid)
            if (sale.downPaymentPaidAt != null) o.put("downPaymentPaidAt", sale.downPaymentPaidAt)
            o.put("installmentCount", sale.installmentCount)
            o.put("firstDueDate", sale.firstDueDate)
            o.put("remindersEnabled", sale.remindersEnabled)
            o.put("reminderLeadDays", sale.reminderLeadDays)
            val instArr = JSONArray()
            sale.installments.forEach { inst ->
                val instObj = JSONObject()
                instObj.put("id", inst.id)
                instObj.put("number", inst.number)
                instObj.put("totalInstallments", inst.totalInstallments)
                instObj.put("amount", inst.amount)
                instObj.put("dueDate", inst.dueDate)
                instObj.put("isPaid", inst.isPaid)
                if (inst.paidAt != null) instObj.put("paidAt", inst.paidAt)
                instObj.put("paymentMethod", inst.paymentMethod)
                if (inst.dueReminderSentAt != null) instObj.put("dueReminderSentAt", inst.dueReminderSentAt)
                if (inst.overdueReminderSentAt != null) instObj.put("overdueReminderSentAt", inst.overdueReminderSentAt)
                if (inst.paidViaContractInvoiceId != null) instObj.put("paidViaContractInvoiceId", inst.paidViaContractInvoiceId)
                instArr.put(instObj)
            }
            o.put("installments", instArr)
            o.put("notes", sale.notes)
            o.put("saleDate", sale.saleDate)
            o.put("isCashPaid", sale.isCashPaid)
            if (sale.cashPaidAt != null) o.put("cashPaidAt", sale.cashPaidAt)
            if (sale.linkedContractId != null) o.put("linkedContractId", sale.linkedContractId)
            if (sale.linkedContractNumber.isNotBlank()) o.put("linkedContractNumber", sale.linkedContractNumber)
            if (sale.linkedContractTitle.isNotBlank()) o.put("linkedContractTitle", sale.linkedContractTitle)
            if (sale.paidViaContractInvoiceId != null) o.put("paidViaContractInvoiceId", sale.paidViaContractInvoiceId)
            salesArr.put(o)
        }
        root.put("sales", salesArr)

        // Financial Costs
        val costsArr = JSONArray()
        costs.forEach { cost ->
            val o = JSONObject()
            o.put("id", cost.id)
            o.put("costNumber", cost.costNumber)
            o.put("category", cost.category.name)
            o.put("description", cost.description)
            o.put("amount", cost.amount)
            o.put("costDate", cost.costDate)
            o.put("supplierOrProvider", cost.supplierOrProvider)
            o.put("paymentMethod", cost.paymentMethod.name)
            if (cost.linkedSaleId != null) o.put("linkedSaleId", cost.linkedSaleId)
            if (cost.linkedSaleNumber.isNotBlank()) o.put("linkedSaleNumber", cost.linkedSaleNumber)
            if (cost.linkedSaleTitle.isNotBlank()) o.put("linkedSaleTitle", cost.linkedSaleTitle)
            if (cost.linkedSaleClientName.isNotBlank()) o.put("linkedSaleClientName", cost.linkedSaleClientName)
            o.put("notes", cost.notes)
            o.put("createdAt", cost.createdAt)
            costsArr.put(o)
        }
        root.put("costs", costsArr)

        return root.toString(2)
    }

    fun saveBackupToFile(context: Context, json: String): File {
        val backupsDir = File(context.filesDir, "backups").apply { mkdirs() }
        val filename = "belotto_tech_backup_${fileDateFormat.format(Date())}.json"
        val file = File(backupsDir, filename)
        file.writeText(json)
        return file
    }

    fun getBackupFiles(context: Context): List<File> {
        val backupsDir = File(context.filesDir, "backups")
        if (!backupsDir.exists()) return emptyList()
        return backupsDir.listFiles { _, name -> name.endsWith(".json") }?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    data class BackupExecutionResult(
        val localSuccess: Boolean,
        val localFilePath: String,
        val driveAttempted: Boolean = false,
        val driveSuccess: Boolean = false,
        val driveNeedsConsentIntent: android.app.PendingIntent? = null,
        val driveMessage: String = ""
    )

    fun scheduleDailyBackup(context: Context) {
        // Schedule alarm at 20:00 every day
        DailyBackupReceiver.scheduleDailyAlarm(context)

        // Check if today's 20:00 backup was already missed
        val prefs = context.getSharedPreferences("techdesk_backup_prefs", Context.MODE_PRIVATE)
        val lastBackup = prefs.getLong("last_backup_timestamp", 0L)
        val oneDayMillis = 24 * 3600 * 1000L
        val calendar = java.util.Calendar.getInstance()
        val currentHour = calendar.get(java.util.Calendar.HOUR_OF_DAY)
        if (currentHour >= 20 && System.currentTimeMillis() - lastBackup > oneDayMillis) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                executeBackupWithDriveSync(context, isBackground = true)
            }
        }
    }

    fun performManualBackup(context: Context): Pair<Boolean, String> {
        return try {
            val dbFile = File(context.filesDir, "techdesk_database.json")
            val content = if (dbFile.exists()) dbFile.readText() else "{}"
            val file = saveBackupToFile(context, content)
            
            context.getSharedPreferences("techdesk_backup_prefs", Context.MODE_PRIVATE)
                .edit()
                .putLong("last_backup_timestamp", System.currentTimeMillis())
                .apply()

            NotificationHelper.sendNotification(
                context = context,
                title = "Backup Concluído",
                message = "Backup de segurança salvo em: ${file.name}"
            )
            Pair(true, file.absolutePath)
        } catch (e: Exception) {
            Pair(false, e.localizedMessage ?: "Erro desconhecido")
        }
    }

    suspend fun executeBackupWithDriveSync(
        context: Context,
        isBackground: Boolean = false
    ): BackupExecutionResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val localResult = performManualBackup(context)
        if (!localResult.first) {
            return@withContext BackupExecutionResult(
                localSuccess = false,
                localFilePath = localResult.second
            )
        }

        val localFile = File(localResult.second)
        val driveStatus = GoogleDriveBackupHelper.getStatus(context)

        val shouldUploadToDrive = if (isBackground) {
            driveStatus.isEnabled && driveStatus.isConnected
        } else {
            driveStatus.isEnabled
        }

        if (!shouldUploadToDrive) {
            return@withContext BackupExecutionResult(
                localSuccess = true,
                localFilePath = localFile.absolutePath,
                driveAttempted = false,
                driveSuccess = false
            )
        }

        val uploadOutcome = GoogleDriveBackupHelper.uploadBackupFile(context, localFile)
        if (uploadOutcome.success) {
            NotificationHelper.sendNotification(
                context = context,
                title = "Backup no Google Drive",
                message = "Cópia enviada para pasta ${GoogleDriveBackupHelper.DRIVE_FOLDER_NAME}: ${localFile.name}"
            )
        }

        BackupExecutionResult(
            localSuccess = true,
            localFilePath = localFile.absolutePath,
            driveAttempted = true,
            driveSuccess = uploadOutcome.success,
            driveNeedsConsentIntent = uploadOutcome.needsConsentIntent,
            driveMessage = uploadOutcome.message
        )
    }

    fun restoreBackupFromFile(file: File): String? {
        return try {
            if (file.exists()) file.readText() else null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun shareBackupFile(context: Context, file: File) {
        ExportHelper.shareFile(context, file, "application/json", "Compartilhar Arquivo de Backup JSON")
    }
}
