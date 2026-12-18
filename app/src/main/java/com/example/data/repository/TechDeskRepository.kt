package com.example.data.repository

import android.content.Context
import com.example.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class AppNotification(
    val id: Long = System.currentTimeMillis(),
    val title: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isRead: Boolean = false
)

data class LocalDatabaseSnapshot(
    val clients: List<Client>,
    val tickets: List<Ticket>,
    val quotes: List<Quote>,
    val contracts: List<ClientContract>,
    val contractInvoices: List<ContractInvoice>,
    val sales: List<Sale>,
    val costs: List<FinancialCost>,
    val companyProfile: CompanyProfile,
    val notifications: List<AppNotification>
)

class TechDeskRepository(private val context: Context) {
    private val dataFile = File(context.filesDir, "techdesk_database.json")
    private val idCounter = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    var useCollisionSafeIds: Boolean = false

    private fun nextEntityId(currentMax: Long): Long {
        return if (!useCollisionSafeIds) {
            if (currentMax <= 0L) 1L else currentMax + 1L
        } else {
            val candidate = System.currentTimeMillis() * 100L + (idCounter.incrementAndGet() % 100L)
            maxOf(candidate, currentMax + 1L)
        }
    }

    private val _tickets = MutableStateFlow<List<Ticket>>(emptyList())
    val tickets: StateFlow<List<Ticket>> = _tickets.asStateFlow()

    private val _clients = MutableStateFlow<List<Client>>(emptyList())
    val clients: StateFlow<List<Client>> = _clients.asStateFlow()

    private val _quotes = MutableStateFlow<List<Quote>>(emptyList())
    val quotes: StateFlow<List<Quote>> = _quotes.asStateFlow()

    private val _contracts = MutableStateFlow<List<ClientContract>>(emptyList())
    val contracts: StateFlow<List<ClientContract>> = _contracts.asStateFlow()

    private val _contractInvoices = MutableStateFlow<List<ContractInvoice>>(emptyList())
    val contractInvoices: StateFlow<List<ContractInvoice>> = _contractInvoices.asStateFlow()

    private val _sales = MutableStateFlow<List<Sale>>(emptyList())
    val sales: StateFlow<List<Sale>> = _sales.asStateFlow()

    private val _costs = MutableStateFlow<List<FinancialCost>>(emptyList())
    val costs: StateFlow<List<FinancialCost>> = _costs.asStateFlow()

    private val _companyProfile = MutableStateFlow(CompanyProfile())
    val companyProfile: StateFlow<CompanyProfile> = _companyProfile.asStateFlow()

    private val _notifications = MutableStateFlow<List<AppNotification>>(emptyList())
    val notifications: StateFlow<List<AppNotification>> = _notifications.asStateFlow()

    init {
        // Automatically ensure the backup from the user is applied
        ensureBackupApplied()
        loadData()
    }

    private fun ensureBackupApplied() {
        val prefs = context.getSharedPreferences("techdesk_backup_prefs", Context.MODE_PRIVATE)
        val applied = prefs.getBoolean("user_backup_applied_v1", false)
        if (!applied) {
            try {
                val assetStream = context.assets.open("default_backup.json")
                val content = assetStream.bufferedReader().use { it.readText() }
                dataFile.writeText(content)
                prefs.edit().putBoolean("user_backup_applied_v1", true).apply()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun loadData() {
        if (!dataFile.exists()) {
            ensureBackupApplied()
            if (!dataFile.exists()) {
                seedInitialData()
                saveData()
                return
            }
        }

        try {
            val jsonStr = dataFile.readText()
            val root = JSONObject(jsonStr)

            // Clients
            val clientsList = mutableListOf<Client>()
            val clientsArray = root.optJSONArray("clients") ?: JSONArray()
            for (i in 0 until clientsArray.length()) {
                val obj = clientsArray.getJSONObject(i)
                clientsList.add(
                    Client(
                        id = obj.getLong("id"),
                        name = obj.getString("name"),
                        document = obj.optString("document", ""),
                        phone = obj.optString("phone", ""),
                        email = obj.optString("email", ""),
                        address = obj.optString("address", ""),
                        branches = mutableListOf<String>().apply {
                            val branchesArr = obj.optJSONArray("branches")
                            if (branchesArr != null) {
                                for (b in 0 until branchesArr.length()) {
                                    val branchName = branchesArr.optString(b, "").trim()
                                    if (branchName.isNotBlank()) add(branchName)
                                }
                            }
                        },
                        customHourlyRate = if (obj.has("customHourlyRate") && !obj.isNull("customHourlyRate")) obj.getDouble("customHourlyRate") else null,
                        notes = obj.optString("notes", ""),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        logoFilePath = obj.optString("logoFilePath", "").ifBlank { null }
                    )
                )
            }
            _clients.value = clientsList

            // Tickets
            val ticketsList = mutableListOf<Ticket>()
            val ticketsArray = root.optJSONArray("tickets") ?: JSONArray()
            for (i in 0 until ticketsArray.length()) {
                val obj = ticketsArray.getJSONObject(i)
                ticketsList.add(
                    Ticket(
                        id = obj.getLong("id"),
                        ticketNumber = obj.getString("ticketNumber"),
                        clientId = obj.getLong("clientId"),
                        clientName = obj.getString("clientName"),
                        clientBranch = obj.optString("clientBranch", ""),
                        clientPhone = obj.optString("clientPhone", ""),
                        clientEmail = obj.optString("clientEmail", ""),
                        title = obj.getString("title"),
                        description = obj.optString("description", ""),
                        equipment = obj.optString("equipment", ""),
                        category = obj.optString("category", "Suporte Geral"),
                        priority = try { TicketPriority.valueOf(obj.getString("priority")) } catch (_: Exception) { TicketPriority.MEDIA },
                        status = try { TicketStatus.valueOf(obj.getString("status")) } catch (_: Exception) { TicketStatus.ABERTO },
                        hourlyRate = obj.optDouble("hourlyRate", 120.0),
                        workedSeconds = obj.optLong("workedSeconds", 0L),
                        fixedServiceFee = obj.optDouble("fixedServiceFee", 0.0),
                        partsAndExpenses = obj.optDouble("partsAndExpenses", 0.0),
                        partsDescription = obj.optString("partsDescription", ""),
                        technicianNotes = obj.optString("technicianNotes", ""),
                        solutionNotes = obj.optString("solutionNotes", ""),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        startedAt = if (obj.has("startedAt") && !obj.isNull("startedAt")) obj.getLong("startedAt") else null,
                        completedAt = if (obj.has("completedAt") && !obj.isNull("completedAt")) obj.getLong("completedAt") else null,
                        isPaid = obj.optBoolean("isPaid", false),
                        paidAt = if (obj.has("paidAt") && !obj.isNull("paidAt")) obj.getLong("paidAt") else null,
                        photos = mutableListOf<String>().apply {
                            val arr = obj.optJSONArray("photos")
                            if (arr != null) {
                                for (p in 0 until arr.length()) {
                                    add(arr.getString(p))
                                }
                            }
                        },
                        sourceQuoteNumber = obj.optString("sourceQuoteNumber", "").takeIf { it.isNotBlank() },
                        quoteItems = mutableListOf<QuoteItem>().apply {
                            val qArr = obj.optJSONArray("quoteItems")
                            if (qArr != null) {
                                for (qIdx in 0 until qArr.length()) {
                                    val qObj = qArr.getJSONObject(qIdx)
                                    add(
                                        QuoteItem(
                                            id = qObj.optLong("id", System.currentTimeMillis() + qIdx),
                                            description = qObj.optString("description", ""),
                                            quantity = qObj.optDouble("quantity", 1.0),
                                            unitPrice = qObj.optDouble("unitPrice", 0.0)
                                        )
                                    )
                                }
                            }
                        },
                        quoteDiscount = obj.optDouble("quoteDiscount", 0.0),
                        fiscalNoteAttachments = parseAttachmentsArray(obj.optJSONArray("fiscalNoteAttachments")),
                        isDurationManuallyAdjusted = obj.optBoolean("isDurationManuallyAdjusted", false)
                    )
                )
            }
            _tickets.value = ticketsList

            // Quotes
            val quotesList = mutableListOf<Quote>()
            val quotesArray = root.optJSONArray("quotes") ?: JSONArray()
            for (i in 0 until quotesArray.length()) {
                val obj = quotesArray.getJSONObject(i)
                val itemsList = mutableListOf<QuoteItem>()
                val itemsArray = obj.optJSONArray("items") ?: JSONArray()
                for (j in 0 until itemsArray.length()) {
                    val itemObj = itemsArray.getJSONObject(j)
                    itemsList.add(
                        QuoteItem(
                            id = itemObj.optLong("id", System.currentTimeMillis() + j),
                            description = itemObj.optString("description", ""),
                            quantity = itemObj.optDouble("quantity", 1.0),
                            unitPrice = itemObj.optDouble("unitPrice", 0.0)
                        )
                    )
                }
                quotesList.add(
                    Quote(
                        id = obj.getLong("id"),
                        quoteNumber = obj.optString("quoteNumber", "#ORC-${1001 + i}"),
                        clientId = obj.optLong("clientId", 0L),
                        clientName = obj.optString("clientName", ""),
                        clientBranch = obj.optString("clientBranch", ""),
                        clientPhone = obj.optString("clientPhone", ""),
                        clientEmail = obj.optString("clientEmail", ""),
                        title = obj.optString("title", ""),
                        equipment = obj.optString("equipment", ""),
                        category = obj.optString("category", "Suporte Geral"),
                        items = itemsList,
                        discount = obj.optDouble("discount", 0.0),
                        validityDays = obj.optInt("validityDays", 5),
                        notes = obj.optString("notes", ""),
                        status = try {
                            QuoteStatus.valueOf(obj.optString("status", QuoteStatus.PENDENTE.name))
                        } catch (_: Exception) {
                            QuoteStatus.PENDENTE
                        },
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        approvedAt = if (obj.has("approvedAt") && !obj.isNull("approvedAt")) obj.getLong("approvedAt") else null,
                        convertedTicketId = if (obj.has("convertedTicketId") && !obj.isNull("convertedTicketId")) obj.getLong("convertedTicketId") else null,
                        convertedTicketNumber = obj.optString("convertedTicketNumber", "").takeIf { it.isNotBlank() },
                        convertedSaleId = if (obj.has("convertedSaleId") && !obj.isNull("convertedSaleId")) obj.getLong("convertedSaleId") else null,
                        convertedSaleNumber = obj.optString("convertedSaleNumber", "").takeIf { it.isNotBlank() }
                    )
                )
            }
            _quotes.value = quotesList

            // Backfill quote items onto any previously converted tickets that don't have them persisted yet
            if (quotesList.isNotEmpty() && ticketsList.isNotEmpty()) {
                _tickets.value = _tickets.value.map { t ->
                    if (t.quoteItems.isNotEmpty()) {
                        t
                    } else {
                        val linked = quotesList.firstOrNull { q ->
                            q.convertedTicketId == t.id ||
                                (!t.sourceQuoteNumber.isNullOrBlank() && q.quoteNumber == t.sourceQuoteNumber) ||
                                (!q.convertedTicketNumber.isNullOrBlank() && q.convertedTicketNumber == t.ticketNumber)
                        }
                        if (linked != null && linked.items.isNotEmpty()) {
                            t.copy(
                                sourceQuoteNumber = t.sourceQuoteNumber ?: linked.quoteNumber,
                                quoteItems = linked.items,
                                quoteDiscount = linked.discount
                            )
                        } else {
                            t
                        }
                    }
                }
            }

            // Company Profile
            if (root.has("companyProfile")) {
                val compObj = root.getJSONObject("companyProfile")
                val bank = when {
                    compObj.has("bankInfo") -> compObj.optString("bankInfo")
                    compObj.has("bankDetails") -> compObj.optString("bankDetails")
                    else -> "NuBank"
                }
                _companyProfile.value = CompanyProfile(
                    companyName = compObj.optString("companyName", "Belotto Informática"),
                    document = compObj.optString("document", "26.998.835/0001-76"),
                    phone = compObj.optString("phone", "(45) 99107-0534"),
                    email = compObj.optString("email", "luis@belottoinfo.com.br"),
                    address = compObj.optString("address", "Rua Wilmar Karvat, 319 - Vista Linda - Cascavel"),
                    technicianName = compObj.optString("technicianName", "Luis Belotto"),
                    defaultHourlyRate = compObj.optDouble("defaultHourlyRate", 120.0),
                    pixKey = compObj.optString("pixKey", "luis@belottoinfo.com.br"),
                    pixKeyType = compObj.optString("pixKeyType", "E-mail"),
                    bankInfo = bank,
                    invoiceNotes = compObj.optString("invoiceNotes", "Garantia legal de 90 dias sobre os serviços executados e peças instaladas."),
                    logoFilePath = compObj.optString("logoFilePath", "").takeIf { it.isNotBlank() },
                    website = compObj.optString("website", "www.belottoinfo.com.br")
                        .trim()
                        .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
                        .ifBlank { "www.belottoinfo.com.br" }
                )
            }

            // Notifications
            val notifsList = mutableListOf<AppNotification>()
            val notifsArray = root.optJSONArray("notifications") ?: JSONArray()
            for (i in 0 until notifsArray.length()) {
                val obj = notifsArray.getJSONObject(i)
                notifsList.add(
                    AppNotification(
                        id = obj.optLong("id", System.currentTimeMillis()),
                        title = obj.getString("title"),
                        message = obj.getString("message"),
                        timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                        isRead = obj.optBoolean("isRead", false)
                    )
                )
            }
            _notifications.value = notifsList

            // Contracts
            val contractsList = mutableListOf<ClientContract>()
            val contractsArray = root.optJSONArray("contracts") ?: JSONArray()
            for (i in 0 until contractsArray.length()) {
                val obj = contractsArray.getJSONObject(i)
                contractsList.add(
                    ClientContract(
                        id = obj.getLong("id"),
                        contractNumber = obj.optString("contractNumber", "#CTR-${1001 + i}"),
                        clientId = obj.optLong("clientId", 0L),
                        clientName = obj.optString("clientName", ""),
                        clientBranch = obj.optString("clientBranch", ""),
                        clientPhone = obj.optString("clientPhone", ""),
                        clientEmail = obj.optString("clientEmail", ""),
                        title = obj.optString("title", ""),
                        description = obj.optString("description", ""),
                        amount = obj.optDouble("amount", 0.0),
                        recurrence = try {
                            ContractRecurrence.valueOf(obj.optString("recurrence", ContractRecurrence.MENSAL.name))
                        } catch (_: Exception) {
                            ContractRecurrence.MENSAL
                        },
                        customIntervalValue = obj.optInt("customIntervalValue", 1).coerceAtLeast(1),
                        customIntervalUnit = try {
                            ContractIntervalUnit.valueOf(obj.optString("customIntervalUnit", ContractIntervalUnit.MESES.name))
                        } catch (_: Exception) {
                            ContractIntervalUnit.MESES
                        },
                        dueDay = obj.optInt("dueDay", 10).coerceIn(1, 31),
                        startDate = obj.optLong("startDate", System.currentTimeMillis()),
                        nextBillingDate = obj.optLong("nextBillingDate", System.currentTimeMillis()),
                        status = try {
                            ContractStatus.valueOf(obj.optString("status", ContractStatus.ATIVO.name))
                        } catch (_: Exception) {
                            ContractStatus.ATIVO
                        },
                        autoGenerateInvoices = obj.optBoolean("autoGenerateInvoices", true),
                        notes = obj.optString("notes", ""),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        lastBilledAt = if (obj.has("lastBilledAt") && !obj.isNull("lastBilledAt")) obj.getLong("lastBilledAt") else null
                    )
                )
            }
            _contracts.value = contractsList

            // Contract Invoices
            val contractInvoicesList = mutableListOf<ContractInvoice>()
            val invoicesArray = root.optJSONArray("contractInvoices") ?: JSONArray()
            for (i in 0 until invoicesArray.length()) {
                val obj = invoicesArray.getJSONObject(i)
                val parsedAmount = obj.optDouble("amount", 0.0)
                val parsedBaseAmount = if (obj.has("contractBaseAmount") && !obj.isNull("contractBaseAmount")) {
                    obj.optDouble("contractBaseAmount", parsedAmount)
                } else {
                    parsedAmount
                }
                val includedSalesList = mutableListOf<ContractInvoiceIncludedSale>()
                val includedSalesArr = obj.optJSONArray("includedSales")
                if (includedSalesArr != null) {
                    for (sIdx in 0 until includedSalesArr.length()) {
                        val sObj = includedSalesArr.getJSONObject(sIdx)
                        includedSalesList.add(
                            ContractInvoiceIncludedSale(
                                saleId = sObj.optLong("saleId", 0L),
                                saleNumber = sObj.optString("saleNumber", ""),
                                title = sObj.optString("title", ""),
                                amount = sObj.optDouble("amount", 0.0),
                                summary = sObj.optString("summary", ""),
                                installmentId = if (sObj.has("installmentId") && !sObj.isNull("installmentId")) sObj.getLong("installmentId") else null,
                                installmentNumber = if (sObj.has("installmentNumber") && !sObj.isNull("installmentNumber")) sObj.getInt("installmentNumber") else null,
                                totalInstallments = if (sObj.has("totalInstallments") && !sObj.isNull("totalInstallments")) sObj.getInt("totalInstallments") else null
                            )
                        )
                    }
                }
                contractInvoicesList.add(
                    ContractInvoice(
                        id = obj.getLong("id"),
                        invoiceNumber = obj.optString("invoiceNumber", "#FAT-${1001 + i}"),
                        contractId = obj.optLong("contractId", 0L),
                        contractNumber = obj.optString("contractNumber", ""),
                        clientId = obj.optLong("clientId", 0L),
                        clientName = obj.optString("clientName", ""),
                        clientBranch = obj.optString("clientBranch", ""),
                        clientPhone = obj.optString("clientPhone", ""),
                        clientEmail = obj.optString("clientEmail", ""),
                        title = obj.optString("title", ""),
                        description = obj.optString("description", ""),
                        referenceLabel = obj.optString("referenceLabel", ""),
                        periodStartAt = obj.optLong("periodStartAt", System.currentTimeMillis()),
                        periodEndAt = obj.optLong("periodEndAt", System.currentTimeMillis()),
                        dueDate = obj.optLong("dueDate", System.currentTimeMillis()),
                        amount = parsedAmount,
                        isPaid = obj.optBoolean("isPaid", false),
                        paidAt = if (obj.has("paidAt") && !obj.isNull("paidAt")) obj.getLong("paidAt") else null,
                        autoGenerated = obj.optBoolean("autoGenerated", false),
                        sentToClientAt = if (obj.has("sentToClientAt") && !obj.isNull("sentToClientAt")) obj.getLong("sentToClientAt") else null,
                        overdueAlertedAt = if (obj.has("overdueAlertedAt") && !obj.isNull("overdueAlertedAt")) obj.getLong("overdueAlertedAt") else null,
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        fiscalNoteAttachments = parseAttachmentsArray(obj.optJSONArray("fiscalNoteAttachments")),
                        contractBaseAmount = parsedBaseAmount,
                        includedSales = includedSalesList
                    )
                )
            }
            _contractInvoices.value = contractInvoicesList

            // Sales
            val salesList = mutableListOf<Sale>()
            val salesArray = root.optJSONArray("sales") ?: JSONArray()
            for (i in 0 until salesArray.length()) {
                val obj = salesArray.getJSONObject(i)
                val itemsList = mutableListOf<SaleItem>()
                val itemsArray = obj.optJSONArray("items") ?: JSONArray()
                for (j in 0 until itemsArray.length()) {
                    val itemObj = itemsArray.getJSONObject(j)
                    itemsList.add(
                        SaleItem(
                            id = itemObj.optLong("id", System.currentTimeMillis() + j),
                            description = itemObj.optString("description", ""),
                            quantity = itemObj.optDouble("quantity", 1.0),
                            unitPrice = itemObj.optDouble("unitPrice", 0.0)
                        )
                    )
                }
                val installmentsList = mutableListOf<SaleInstallment>()
                val instArray = obj.optJSONArray("installments") ?: JSONArray()
                for (k in 0 until instArray.length()) {
                    val instObj = instArray.getJSONObject(k)
                    installmentsList.add(
                        SaleInstallment(
                            id = instObj.optLong("id", System.currentTimeMillis() + k),
                            number = instObj.optInt("number", k + 1),
                            totalInstallments = instObj.optInt("totalInstallments", instArray.length().coerceAtLeast(1)),
                            amount = instObj.optDouble("amount", 0.0),
                            dueDate = instObj.optLong("dueDate", System.currentTimeMillis()),
                            isPaid = instObj.optBoolean("isPaid", false),
                            paidAt = if (instObj.has("paidAt") && !instObj.isNull("paidAt")) instObj.getLong("paidAt") else null,
                            paymentMethod = instObj.optString("paymentMethod", ""),
                            dueReminderSentAt = if (instObj.has("dueReminderSentAt") && !instObj.isNull("dueReminderSentAt")) instObj.getLong("dueReminderSentAt") else null,
                            overdueReminderSentAt = if (instObj.has("overdueReminderSentAt") && !instObj.isNull("overdueReminderSentAt")) instObj.getLong("overdueReminderSentAt") else null,
                            paidViaContractInvoiceId = if (instObj.has("paidViaContractInvoiceId") && !instObj.isNull("paidViaContractInvoiceId")) instObj.getLong("paidViaContractInvoiceId") else null
                        )
                    )
                }
                salesList.add(
                    Sale(
                        id = obj.getLong("id"),
                        saleNumber = obj.optString("saleNumber", "#VND-${1001 + i}"),
                        clientId = obj.optLong("clientId", 0L),
                        clientName = obj.optString("clientName", ""),
                        clientBranch = obj.optString("clientBranch", ""),
                        clientPhone = obj.optString("clientPhone", ""),
                        clientEmail = obj.optString("clientEmail", ""),
                        title = obj.optString("title", ""),
                        items = itemsList,
                        discount = obj.optDouble("discount", 0.0),
                        paymentType = try {
                            SalePaymentType.valueOf(obj.optString("paymentType", SalePaymentType.A_VISTA.name))
                        } catch (_: Exception) {
                            SalePaymentType.A_VISTA
                        },
                        paymentMethod = try {
                            SalePaymentMethod.valueOf(obj.optString("paymentMethod", SalePaymentMethod.PIX.name))
                        } catch (_: Exception) {
                            SalePaymentMethod.PIX
                        },
                        downPayment = obj.optDouble("downPayment", 0.0),
                        downPaymentPaid = obj.optBoolean("downPaymentPaid", true),
                        downPaymentPaidAt = if (obj.has("downPaymentPaidAt") && !obj.isNull("downPaymentPaidAt")) obj.getLong("downPaymentPaidAt") else null,
                        installmentCount = obj.optInt("installmentCount", 1),
                        firstDueDate = obj.optLong("firstDueDate", System.currentTimeMillis()),
                        remindersEnabled = obj.optBoolean("remindersEnabled", true),
                        reminderLeadDays = obj.optInt("reminderLeadDays", SaleBillingHelper.DEFAULT_REMINDER_LEAD_DAYS),
                        installments = installmentsList,
                        notes = obj.optString("notes", ""),
                        saleDate = obj.optLong("saleDate", System.currentTimeMillis()),
                        isCashPaid = obj.optBoolean("isCashPaid", false),
                        cashPaidAt = if (obj.has("cashPaidAt") && !obj.isNull("cashPaidAt")) obj.getLong("cashPaidAt") else null,
                        linkedContractId = if (obj.has("linkedContractId") && !obj.isNull("linkedContractId")) obj.getLong("linkedContractId") else null,
                        linkedContractNumber = obj.optString("linkedContractNumber", ""),
                        linkedContractTitle = obj.optString("linkedContractTitle", ""),
                        paidViaContractInvoiceId = if (obj.has("paidViaContractInvoiceId") && !obj.isNull("paidViaContractInvoiceId")) obj.getLong("paidViaContractInvoiceId") else null
                    )
                )
            }
            _sales.value = salesList

            // Financial Costs
            val costsList = mutableListOf<FinancialCost>()
            val costsArray = root.optJSONArray("costs") ?: JSONArray()
            for (i in 0 until costsArray.length()) {
                val obj = costsArray.getJSONObject(i)
                costsList.add(
                    FinancialCost(
                        id = obj.getLong("id"),
                        costNumber = obj.optString("costNumber", "#CST-${1001 + i}"),
                        category = try {
                            CostCategory.valueOf(obj.optString("category", CostCategory.OUTROS.name))
                        } catch (_: Exception) {
                            CostCategory.OUTROS
                        },
                        description = obj.optString("description", ""),
                        amount = obj.optDouble("amount", 0.0),
                        costDate = obj.optLong("costDate", System.currentTimeMillis()),
                        supplierOrProvider = obj.optString("supplierOrProvider", ""),
                        paymentMethod = try {
                            SalePaymentMethod.valueOf(obj.optString("paymentMethod", SalePaymentMethod.PIX.name))
                        } catch (_: Exception) {
                            SalePaymentMethod.PIX
                        },
                        linkedSaleId = if (obj.has("linkedSaleId") && !obj.isNull("linkedSaleId")) obj.getLong("linkedSaleId") else null,
                        linkedSaleNumber = obj.optString("linkedSaleNumber", ""),
                        linkedSaleTitle = obj.optString("linkedSaleTitle", ""),
                        linkedSaleClientName = obj.optString("linkedSaleClientName", ""),
                        notes = obj.optString("notes", ""),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
            _costs.value = costsList.sortedByDescending { it.costDate }

        } catch (e: Exception) {
            e.printStackTrace()
            seedInitialData()
            saveData()
        }
    }

    private fun seedInitialData() {
        val initialClients = listOf(
            Client(id = 1L, name = "Advocacia Silveira & Associados", document = "18.992.341/0001-20", phone = "(19) 99123-4567", email = "contato@silveiraadv.com.br", address = "Av. Brasil, 1200 - Sl 402", customHourlyRate = 140.0),
            Client(id = 2L, name = "Clínica Médica Santa Clara", document = "23.441.982/0001-55", phone = "(19) 98877-6655", email = "adm@clinicasantaclara.med.br", address = "Rua das Flores, 450", customHourlyRate = 130.0),
            Client(id = 3L, name = "Supermercado Nova Estrela", document = "04.551.229/0001-88", phone = "(19) 97766-5544", email = "ti@novaestrela.com.br", address = "Av. Central, 800", customHourlyRate = 120.0),
            Client(id = 4L, name = "Dr. Marcos Vinicius", document = "342.119.882-00", phone = "(19) 99654-3210", email = "marcos.med@gmail.com", address = "Rua Santos Dumont, 88")
        )
        _clients.value = initialClients

        val now = System.currentTimeMillis()
        val initialTickets = listOf(
            Ticket(
                id = 1L,
                ticketNumber = "#CH-1001",
                clientId = 1L,
                clientName = "Advocacia Silveira & Associados",
                clientPhone = "(19) 99123-4567",
                clientEmail = "contato@silveiraadv.com.br",
                title = "Servidor de Arquivos sem acesso na rede",
                description = "Usuários não conseguem acessar a pasta compartilhada de processos. O serviço SMB parou.",
                equipment = "Dell PowerEdge T140 (Serial: 8GTY12)",
                category = "Servidores",
                priority = TicketPriority.ALTA,
                status = TicketStatus.EM_ATENDIMENTO,
                hourlyRate = 140.0,
                workedSeconds = 2700L,
                fixedServiceFee = 50.0,
                technicianNotes = "Verificado serviço smbd inativo. Espaço em disco zerado na partição /var/log. Limpeza de logs realizada.",
                createdAt = now - 3600000L * 3
            ),
            Ticket(
                id = 2L,
                ticketNumber = "#CH-1002",
                clientId = 2L,
                clientName = "Clínica Médica Santa Clara",
                clientPhone = "(19) 98877-6655",
                clientEmail = "adm@clinicasantaclara.med.br",
                title = "Computador da Recepção muito lento / Travando",
                description = "Computador liga porém leva 15 minutos para abrir o sistema da clínica. HD com ruído.",
                equipment = "Desktop HP ProDesk 400 G6",
                category = "Hardware",
                priority = TicketPriority.MEDIA,
                status = TicketStatus.CONCLUIDO,
                hourlyRate = 130.0,
                workedSeconds = 5400L,
                fixedServiceFee = 80.0,
                partsAndExpenses = 280.0,
                partsDescription = "SSD Kingston NV2 500GB M.2 NVMe",
                solutionNotes = "Instalado novo SSD NVMe, clonagem realizada com sucesso e otimização de inicialização.",
                createdAt = now - 86400000L * 2,
                completedAt = now - 86400000L * 2 + 7200000L,
                isPaid = true
            ),
            Ticket(
                id = 3L,
                ticketNumber = "#CH-1003",
                clientId = 3L,
                clientName = "Supermercado Nova Estrela",
                clientPhone = "(19) 97766-5544",
                clientEmail = "ti@novaestrela.com.br",
                title = "Ponto de Rede do PDV 4 Rompido",
                description = "Cabo de rede foi danificado pelo carrinho de compras. Terminal sem comunicação com o PDV central.",
                equipment = "Cabo Cat6 Furukawa + Conector RJ45",
                category = "Redes & Wi-Fi",
                priority = TicketPriority.CRITICA,
                status = TicketStatus.ABERTO,
                hourlyRate = 120.0,
                workedSeconds = 0L,
                createdAt = now - 1800000L
            )
        )
        _tickets.value = initialTickets
        _companyProfile.value = CompanyProfile()
    }

    private fun saveData() {
        try {
            val root = JSONObject()

            // Clients
            val clientsArray = JSONArray()
            _clients.value.forEach { c ->
                val obj = JSONObject()
                obj.put("id", c.id)
                obj.put("name", c.name)
                obj.put("document", c.document)
                obj.put("phone", c.phone)
                obj.put("email", c.email)
                obj.put("address", c.address)
                val branchesArr = JSONArray()
                c.branches.forEach { branchesArr.put(it) }
                obj.put("branches", branchesArr)
                if (c.customHourlyRate != null) obj.put("customHourlyRate", c.customHourlyRate)
                obj.put("notes", c.notes)
                obj.put("createdAt", c.createdAt)
                if (!c.logoFilePath.isNullOrBlank()) obj.put("logoFilePath", c.logoFilePath)
                clientsArray.put(obj)
            }
            root.put("clients", clientsArray)

            // Tickets
            val ticketsArray = JSONArray()
            _tickets.value.forEach { t ->
                val obj = JSONObject()
                obj.put("id", t.id)
                obj.put("ticketNumber", t.ticketNumber)
                obj.put("clientId", t.clientId)
                obj.put("clientName", t.clientName)
                obj.put("clientBranch", t.clientBranch)
                obj.put("clientPhone", t.clientPhone)
                obj.put("clientEmail", t.clientEmail)
                obj.put("title", t.title)
                obj.put("description", t.description)
                obj.put("equipment", t.equipment)
                obj.put("category", t.category)
                obj.put("priority", t.priority.name)
                obj.put("status", t.status.name)
                obj.put("hourlyRate", t.hourlyRate)
                obj.put("workedSeconds", t.workedSeconds)
                obj.put("fixedServiceFee", t.fixedServiceFee)
                obj.put("partsAndExpenses", t.partsAndExpenses)
                obj.put("partsDescription", t.partsDescription)
                obj.put("technicianNotes", t.technicianNotes)
                obj.put("solutionNotes", t.solutionNotes)
                obj.put("createdAt", t.createdAt)
                if (t.startedAt != null) obj.put("startedAt", t.startedAt)
                if (t.completedAt != null) obj.put("completedAt", t.completedAt)
                obj.put("isPaid", t.isPaid)
                if (t.paidAt != null) obj.put("paidAt", t.paidAt)
                val photosArr = JSONArray()
                t.photos.forEach { photosArr.put(it) }
                obj.put("photos", photosArr)
                if (!t.sourceQuoteNumber.isNullOrBlank()) obj.put("sourceQuoteNumber", t.sourceQuoteNumber)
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
                    obj.put("quoteItems", qItemsArr)
                }
                if (t.quoteDiscount > 0.0) obj.put("quoteDiscount", t.quoteDiscount)
                if (t.fiscalNoteAttachments.isNotEmpty()) {
                    obj.put("fiscalNoteAttachments", serializeAttachmentsArray(t.fiscalNoteAttachments))
                }
                if (t.isDurationManuallyAdjusted) {
                    obj.put("isDurationManuallyAdjusted", true)
                }
                ticketsArray.put(obj)
            }
            root.put("tickets", ticketsArray)

            // Quotes
            val quotesArray = JSONArray()
            _quotes.value.forEach { q ->
                val obj = JSONObject()
                obj.put("id", q.id)
                obj.put("quoteNumber", q.quoteNumber)
                obj.put("clientId", q.clientId)
                obj.put("clientName", q.clientName)
                obj.put("clientBranch", q.clientBranch)
                obj.put("clientPhone", q.clientPhone)
                obj.put("clientEmail", q.clientEmail)
                obj.put("title", q.title)
                obj.put("equipment", q.equipment)
                obj.put("category", q.category)
                val itemsArr = JSONArray()
                q.items.forEach { item ->
                    val itemObj = JSONObject()
                    itemObj.put("id", item.id)
                    itemObj.put("description", item.description)
                    itemObj.put("quantity", item.quantity)
                    itemObj.put("unitPrice", item.unitPrice)
                    itemsArr.put(itemObj)
                }
                obj.put("items", itemsArr)
                obj.put("discount", q.discount)
                obj.put("validityDays", q.validityDays)
                obj.put("notes", q.notes)
                obj.put("status", q.status.name)
                obj.put("createdAt", q.createdAt)
                if (q.approvedAt != null) obj.put("approvedAt", q.approvedAt)
                if (q.convertedTicketId != null) obj.put("convertedTicketId", q.convertedTicketId)
                if (!q.convertedTicketNumber.isNullOrBlank()) obj.put("convertedTicketNumber", q.convertedTicketNumber)
                if (q.convertedSaleId != null) obj.put("convertedSaleId", q.convertedSaleId)
                if (!q.convertedSaleNumber.isNullOrBlank()) obj.put("convertedSaleNumber", q.convertedSaleNumber)
                quotesArray.put(obj)
            }
            root.put("quotes", quotesArray)

            // Company Profile
            val comp = _companyProfile.value
            val compObj = JSONObject()
            compObj.put("companyName", comp.companyName)
            compObj.put("document", comp.document)
            compObj.put("phone", comp.phone)
            compObj.put("email", comp.email)
            compObj.put("address", comp.address)
            compObj.put("technicianName", comp.technicianName)
            compObj.put("defaultHourlyRate", comp.defaultHourlyRate)
            compObj.put("pixKey", comp.pixKey)
            compObj.put("pixKeyType", comp.pixKeyType)
            compObj.put("bankInfo", comp.bankInfo)
            compObj.put("invoiceNotes", comp.invoiceNotes)
            compObj.put("logoFilePath", comp.logoFilePath ?: "")
            compObj.put(
                "website",
                comp.website.trim()
                    .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
                    .ifBlank { "www.belottoinfo.com.br" }
            )
            root.put("companyProfile", compObj)

            // Notifications
            val notifsArray = JSONArray()
            _notifications.value.forEach { n ->
                val obj = JSONObject()
                obj.put("id", n.id)
                obj.put("title", n.title)
                obj.put("message", n.message)
                obj.put("timestamp", n.timestamp)
                obj.put("isRead", n.isRead)
                notifsArray.put(obj)
            }
            root.put("notifications", notifsArray)

            // Contracts
            val contractsArray = JSONArray()
            _contracts.value.forEach { ctr ->
                val obj = JSONObject()
                obj.put("id", ctr.id)
                obj.put("contractNumber", ctr.contractNumber)
                obj.put("clientId", ctr.clientId)
                obj.put("clientName", ctr.clientName)
                obj.put("clientBranch", ctr.clientBranch)
                obj.put("clientPhone", ctr.clientPhone)
                obj.put("clientEmail", ctr.clientEmail)
                obj.put("title", ctr.title)
                obj.put("description", ctr.description)
                obj.put("amount", ctr.amount)
                obj.put("recurrence", ctr.recurrence.name)
                obj.put("customIntervalValue", ctr.customIntervalValue)
                obj.put("customIntervalUnit", ctr.customIntervalUnit.name)
                obj.put("dueDay", ctr.dueDay)
                obj.put("startDate", ctr.startDate)
                obj.put("nextBillingDate", ctr.nextBillingDate)
                obj.put("status", ctr.status.name)
                obj.put("autoGenerateInvoices", ctr.autoGenerateInvoices)
                obj.put("notes", ctr.notes)
                obj.put("createdAt", ctr.createdAt)
                if (ctr.lastBilledAt != null) obj.put("lastBilledAt", ctr.lastBilledAt)
                contractsArray.put(obj)
            }
            root.put("contracts", contractsArray)

            // Contract Invoices
            val contractInvoicesArray = JSONArray()
            _contractInvoices.value.forEach { inv ->
                val obj = JSONObject()
                obj.put("id", inv.id)
                obj.put("invoiceNumber", inv.invoiceNumber)
                obj.put("contractId", inv.contractId)
                obj.put("contractNumber", inv.contractNumber)
                obj.put("clientId", inv.clientId)
                obj.put("clientName", inv.clientName)
                obj.put("clientBranch", inv.clientBranch)
                obj.put("clientPhone", inv.clientPhone)
                obj.put("clientEmail", inv.clientEmail)
                obj.put("title", inv.title)
                obj.put("description", inv.description)
                obj.put("referenceLabel", inv.referenceLabel)
                obj.put("periodStartAt", inv.periodStartAt)
                obj.put("periodEndAt", inv.periodEndAt)
                obj.put("dueDate", inv.dueDate)
                obj.put("amount", inv.amount)
                obj.put("contractBaseAmount", inv.contractBaseAmount)
                obj.put("isPaid", inv.isPaid)
                if (inv.paidAt != null) obj.put("paidAt", inv.paidAt)
                obj.put("autoGenerated", inv.autoGenerated)
                if (inv.sentToClientAt != null) obj.put("sentToClientAt", inv.sentToClientAt)
                if (inv.overdueAlertedAt != null) obj.put("overdueAlertedAt", inv.overdueAlertedAt)
                obj.put("createdAt", inv.createdAt)
                if (inv.fiscalNoteAttachments.isNotEmpty()) {
                    obj.put("fiscalNoteAttachments", serializeAttachmentsArray(inv.fiscalNoteAttachments))
                }
                if (inv.includedSales.isNotEmpty()) {
                    val includedSalesArr = JSONArray()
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
                        includedSalesArr.put(sObj)
                    }
                    obj.put("includedSales", includedSalesArr)
                }
                contractInvoicesArray.put(obj)
            }
            root.put("contractInvoices", contractInvoicesArray)

            // Sales
            val salesArray = JSONArray()
            _sales.value.forEach { sale ->
                val obj = JSONObject()
                obj.put("id", sale.id)
                obj.put("saleNumber", sale.saleNumber)
                obj.put("clientId", sale.clientId)
                obj.put("clientName", sale.clientName)
                obj.put("clientBranch", sale.clientBranch)
                obj.put("clientPhone", sale.clientPhone)
                obj.put("clientEmail", sale.clientEmail)
                obj.put("title", sale.title)
                val itemsArr = JSONArray()
                sale.items.forEach { item ->
                    val itemObj = JSONObject()
                    itemObj.put("id", item.id)
                    itemObj.put("description", item.description)
                    itemObj.put("quantity", item.quantity)
                    itemObj.put("unitPrice", item.unitPrice)
                    itemsArr.put(itemObj)
                }
                obj.put("items", itemsArr)
                obj.put("discount", sale.discount)
                obj.put("paymentType", sale.paymentType.name)
                obj.put("paymentMethod", sale.paymentMethod.name)
                obj.put("downPayment", sale.downPayment)
                obj.put("downPaymentPaid", sale.downPaymentPaid)
                if (sale.downPaymentPaidAt != null) obj.put("downPaymentPaidAt", sale.downPaymentPaidAt)
                obj.put("installmentCount", sale.installmentCount)
                obj.put("firstDueDate", sale.firstDueDate)
                obj.put("remindersEnabled", sale.remindersEnabled)
                obj.put("reminderLeadDays", sale.reminderLeadDays)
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
                obj.put("installments", instArr)
                obj.put("notes", sale.notes)
                obj.put("saleDate", sale.saleDate)
                obj.put("isCashPaid", sale.isCashPaid)
                if (sale.cashPaidAt != null) obj.put("cashPaidAt", sale.cashPaidAt)
                if (sale.linkedContractId != null) obj.put("linkedContractId", sale.linkedContractId)
                if (sale.linkedContractNumber.isNotBlank()) obj.put("linkedContractNumber", sale.linkedContractNumber)
                if (sale.linkedContractTitle.isNotBlank()) obj.put("linkedContractTitle", sale.linkedContractTitle)
                if (sale.paidViaContractInvoiceId != null) obj.put("paidViaContractInvoiceId", sale.paidViaContractInvoiceId)
                salesArray.put(obj)
            }
            root.put("sales", salesArray)

            // Financial Costs
            val costsArray = JSONArray()
            _costs.value.forEach { cost ->
                val obj = JSONObject()
                obj.put("id", cost.id)
                obj.put("costNumber", cost.costNumber)
                obj.put("category", cost.category.name)
                obj.put("description", cost.description)
                obj.put("amount", cost.amount)
                obj.put("costDate", cost.costDate)
                obj.put("supplierOrProvider", cost.supplierOrProvider)
                obj.put("paymentMethod", cost.paymentMethod.name)
                if (cost.linkedSaleId != null) obj.put("linkedSaleId", cost.linkedSaleId)
                if (cost.linkedSaleNumber.isNotBlank()) obj.put("linkedSaleNumber", cost.linkedSaleNumber)
                if (cost.linkedSaleTitle.isNotBlank()) obj.put("linkedSaleTitle", cost.linkedSaleTitle)
                if (cost.linkedSaleClientName.isNotBlank()) obj.put("linkedSaleClientName", cost.linkedSaleClientName)
                obj.put("notes", cost.notes)
                obj.put("createdAt", cost.createdAt)
                costsArray.put(obj)
            }
            root.put("costs", costsArray)

            dataFile.writeText(root.toString(2))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun getNextTicketNumber(): String {
        val current = _tickets.value
        val maxSeq = current.mapNotNull { ticket ->
            Regex("""\d+""").findAll(ticket.ticketNumber).mapNotNull { it.value.toLongOrNull() }.maxOrNull()
        }.maxOrNull() ?: 1000L
        val nextSeq = maxSeq + 1
        return "#CH-$nextSeq"
    }

    suspend fun saveTicket(ticket: Ticket): Ticket = withContext(Dispatchers.IO) {
        val normalizedTicket = when {
            ticket.isPaid && ticket.paidAt == null -> ticket.copy(paidAt = System.currentTimeMillis())
            !ticket.isPaid && ticket.paidAt != null -> ticket.copy(paidAt = null)
            else -> ticket
        }
        val current = _tickets.value.toMutableList()
        val index = current.indexOfFirst { it.id == normalizedTicket.id }
        val saved = if (index >= 0) {
            current[index] = normalizedTicket
            normalizedTicket
        } else {
            val newId = if (normalizedTicket.id > 0L && current.none { it.id == normalizedTicket.id }) {
                normalizedTicket.id
            } else {
                nextEntityId(current.maxOfOrNull { it.id } ?: 0L)
            }
            val finalTicketNumber = if (normalizedTicket.ticketNumber.isBlank()) {
                getNextTicketNumber()
            } else {
                normalizedTicket.ticketNumber
            }
            val newTicket = normalizedTicket.copy(id = newId, ticketNumber = finalTicketNumber)
            current.add(0, newTicket)
            newTicket
        }
        _tickets.value = current
        saveData()
        saved
    }

    suspend fun deleteTicket(ticketId: Long) = withContext(Dispatchers.IO) {
        _tickets.value = _tickets.value.filter { it.id != ticketId }
        saveData()
    }

    suspend fun saveClient(client: Client): Client = withContext(Dispatchers.IO) {
        val current = _clients.value.toMutableList()
        val index = current.indexOfFirst { it.id == client.id }
        val saved = if (index >= 0) {
            current[index] = client
            client
        } else {
            val newId = if (client.id > 0L && current.none { it.id == client.id }) {
                client.id
            } else {
                nextEntityId(current.maxOfOrNull { it.id } ?: 0L)
            }
            val newClient = client.copy(id = newId)
            current.add(0, newClient)
            newClient
        }
        _clients.value = current
        saveData()
        saved
    }

    suspend fun deleteClient(clientId: Long) = withContext(Dispatchers.IO) {
        _clients.value = _clients.value.filter { it.id != clientId }
        saveData()
    }

    fun getNextQuoteNumber(): String {
        val current = _quotes.value
        val maxSeq = current.mapNotNull { quote ->
            Regex("""\d+""").findAll(quote.quoteNumber).mapNotNull { it.value.toLongOrNull() }.maxOrNull()
        }.maxOrNull() ?: 1000L
        val nextSeq = maxSeq + 1
        return "#ORC-$nextSeq"
    }

    suspend fun saveQuote(quote: Quote): Quote = withContext(Dispatchers.IO) {
        val current = _quotes.value.toMutableList()
        val index = current.indexOfFirst { it.id == quote.id }
        val saved = if (index >= 0) {
            current[index] = quote
            quote
        } else {
            val newId = if (quote.id > 0L && current.none { it.id == quote.id }) {
                quote.id
            } else {
                nextEntityId(current.maxOfOrNull { it.id } ?: 0L)
            }
            val finalQuoteNumber = if (quote.quoteNumber.isBlank()) {
                getNextQuoteNumber()
            } else {
                quote.quoteNumber
            }
            val newQuote = quote.copy(id = newId, quoteNumber = finalQuoteNumber)
            current.add(0, newQuote)
            newQuote
        }
        _quotes.value = current
        saveData()
        saved
    }

    suspend fun deleteQuote(quoteId: Long) = withContext(Dispatchers.IO) {
        _quotes.value = _quotes.value.filter { it.id != quoteId }
        saveData()
    }

    suspend fun convertQuoteToTicket(
        quote: Quote,
        companyProfile: CompanyProfile,
        transferTotalAsFixedFee: Boolean = true,
        startTimerImmediately: Boolean = false
    ): Pair<Quote, Ticket> = withContext(Dispatchers.IO) {
        val persistedQuote = if (quote.id == 0L) saveQuote(quote) else quote

        // If already converted, return existing ticket if present
        val existingTicketId = persistedQuote.convertedTicketId
        if (existingTicketId != null) {
            val existingTicket = _tickets.value.firstOrNull { it.id == existingTicketId }
            if (existingTicket != null) {
                return@withContext Pair(persistedQuote, existingTicket)
            }
        }

        // Resolve or auto-create client so the ticket stays linked
        val trimmedName = persistedQuote.clientName.trim()
        var resolvedClient = when {
            persistedQuote.clientId > 0L -> _clients.value.firstOrNull { it.id == persistedQuote.clientId }
            trimmedName.isNotBlank() -> _clients.value.firstOrNull { it.name.equals(trimmedName, ignoreCase = true) }
            else -> null
        }
        if (resolvedClient == null && trimmedName.isNotBlank()) {
            resolvedClient = saveClient(
                Client(
                    name = trimmedName,
                    phone = persistedQuote.clientPhone.trim(),
                    email = persistedQuote.clientEmail.trim(),
                    branches = persistedQuote.clientBranch.trim().takeIf { it.isNotBlank() }?.let { listOf(it) } ?: emptyList()
                )
            )
        }

        val currencyFmt = java.text.NumberFormat.getCurrencyInstance(java.util.Locale("pt", "BR"))
        val itemsSummary = if (persistedQuote.items.isNotEmpty()) {
            persistedQuote.items.joinToString("\n") { item ->
                val qtyStr = if (item.quantity % 1.0 == 0.0) {
                    item.quantity.toInt().toString()
                } else {
                    String.format(java.util.Locale("pt", "BR"), "%.2f", item.quantity)
                }
                "• ${qtyStr}x ${item.description} (${currencyFmt.format(item.unitPrice)} = ${currencyFmt.format(item.subtotal)})"
            }
        } else {
            "• Serviços conforme orçamento ${persistedQuote.quoteNumber}"
        }

        val descriptionText = buildString {
            append("Chamado gerado automaticamente após aprovação do orçamento ${persistedQuote.quoteNumber}.\n\n")
            append("Serviços e valores aprovados:\n")
            append(itemsSummary)
            if (persistedQuote.discount > 0.0) {
                append("\nDesconto: -${currencyFmt.format(persistedQuote.discount)}")
            }
            append("\nValor total aprovado: ${currencyFmt.format(persistedQuote.totalAmount)}")
            if (persistedQuote.notes.isNotBlank()) {
                append("\n\nObservações do orçamento:\n${persistedQuote.notes}")
            }
        }

        val now = System.currentTimeMillis()
        val newTicket = Ticket(
            ticketNumber = getNextTicketNumber(),
            clientId = resolvedClient?.id ?: persistedQuote.clientId,
            clientName = resolvedClient?.name ?: trimmedName.ifBlank { "Cliente Avulso" },
            clientBranch = persistedQuote.clientBranch.trim(),
            clientPhone = persistedQuote.clientPhone.ifBlank { resolvedClient?.phone ?: "" },
            clientEmail = persistedQuote.clientEmail.ifBlank { resolvedClient?.email ?: "" },
            title = persistedQuote.title.ifBlank {
                persistedQuote.items.firstOrNull()?.description?.take(60) ?: "Atendimento ${persistedQuote.quoteNumber}"
            },
            description = descriptionText,
            equipment = persistedQuote.equipment,
            category = persistedQuote.category.ifBlank { "Suporte Geral" },
            priority = TicketPriority.MEDIA,
            status = if (startTimerImmediately) TicketStatus.EM_ATENDIMENTO else TicketStatus.ABERTO,
            hourlyRate = resolvedClient?.customHourlyRate ?: companyProfile.defaultHourlyRate,
            workedSeconds = 0L,
            fixedServiceFee = if (transferTotalAsFixedFee) persistedQuote.totalAmount else 0.0,
            technicianNotes = "",
            solutionNotes = "",
            createdAt = now,
            startedAt = if (startTimerImmediately) now else null,
            sourceQuoteNumber = persistedQuote.quoteNumber,
            quoteItems = persistedQuote.items,
            quoteDiscount = persistedQuote.discount
        )

        val savedTicket = saveTicket(newTicket)
        val approvedQuote = saveQuote(
            persistedQuote.copy(
                clientId = savedTicket.clientId,
                status = QuoteStatus.APROVADO,
                approvedAt = persistedQuote.approvedAt ?: now,
                convertedTicketId = savedTicket.id,
                convertedTicketNumber = savedTicket.ticketNumber
            )
        )
        Pair(approvedQuote, savedTicket)
    }

    suspend fun convertQuoteToSale(
        quote: Quote,
        paymentType: SalePaymentType = SalePaymentType.A_VISTA,
        paymentMethod: SalePaymentMethod = SalePaymentMethod.PIX,
        isCashPaid: Boolean = false,
        downPayment: Double = 0.0,
        downPaymentPaid: Boolean = true,
        installmentCount: Int = 2,
        firstDueDate: Long = java.util.Calendar.getInstance().apply {
            add(java.util.Calendar.DAY_OF_MONTH, 30)
            set(java.util.Calendar.HOUR_OF_DAY, 9)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis,
        remindersEnabled: Boolean = true,
        reminderLeadDays: Int = SaleBillingHelper.DEFAULT_REMINDER_LEAD_DAYS
    ): Pair<Quote, Sale> = withContext(Dispatchers.IO) {
        val persistedQuote = if (quote.id == 0L) saveQuote(quote) else quote

        // If already converted to a sale, return existing sale if present
        val existingSaleId = persistedQuote.convertedSaleId
        if (existingSaleId != null) {
            val existingSale = _sales.value.firstOrNull { it.id == existingSaleId }
            if (existingSale != null) {
                return@withContext Pair(persistedQuote, existingSale)
            }
        }

        // Resolve or auto-create client so the sale stays linked
        val trimmedName = persistedQuote.clientName.trim()
        var resolvedClient = when {
            persistedQuote.clientId > 0L -> _clients.value.firstOrNull { it.id == persistedQuote.clientId }
            trimmedName.isNotBlank() -> _clients.value.firstOrNull { it.name.equals(trimmedName, ignoreCase = true) }
            else -> null
        }
        if (resolvedClient == null && trimmedName.isNotBlank()) {
            resolvedClient = saveClient(
                Client(
                    name = trimmedName,
                    phone = persistedQuote.clientPhone.trim(),
                    email = persistedQuote.clientEmail.trim(),
                    branches = persistedQuote.clientBranch.trim().takeIf { it.isNotBlank() }?.let { listOf(it) } ?: emptyList()
                )
            )
        }

        val now = System.currentTimeMillis()
        val saleItems = if (persistedQuote.items.isNotEmpty()) {
            persistedQuote.items.mapIndexed { idx, item ->
                SaleItem(
                    id = now + idx + 1L,
                    description = item.description,
                    quantity = item.quantity,
                    unitPrice = item.unitPrice
                )
            }
        } else {
            listOf(
                SaleItem(
                    id = now + 1L,
                    description = persistedQuote.title.ifBlank { "Venda conforme orçamento ${persistedQuote.quoteNumber}" },
                    quantity = 1.0,
                    unitPrice = persistedQuote.totalAmount
                )
            )
        }

        val safeDiscount = if (persistedQuote.items.isNotEmpty()) persistedQuote.discount.coerceAtLeast(0.0) else 0.0
        val saleTotal = (saleItems.sumOf { it.subtotal } - safeDiscount).coerceAtLeast(0.0)
        val safeDown = if (paymentType == SalePaymentType.PARCELADO) downPayment.coerceIn(0.0, saleTotal) else 0.0
        val safeInstallmentCount = if (paymentType == SalePaymentType.PARCELADO) installmentCount.coerceIn(2, 36) else 1

        val notesText = buildString {
            append("Venda gerada a partir do orçamento ${persistedQuote.quoteNumber}.")
            if (persistedQuote.equipment.isNotBlank()) {
                append("\nEquipamento: ${persistedQuote.equipment}")
            }
            if (persistedQuote.notes.isNotBlank()) {
                append("\n\nObservações do orçamento:\n${persistedQuote.notes}")
            }
        }

        val newSale = Sale(
            saleNumber = getNextSaleNumber(),
            clientId = resolvedClient?.id ?: persistedQuote.clientId,
            clientName = resolvedClient?.name ?: trimmedName.ifBlank { "Cliente Avulso" },
            clientBranch = persistedQuote.clientBranch.trim(),
            clientPhone = persistedQuote.clientPhone.ifBlank { resolvedClient?.phone ?: "" },
            clientEmail = persistedQuote.clientEmail.ifBlank { resolvedClient?.email ?: "" },
            title = persistedQuote.title.ifBlank {
                persistedQuote.items.firstOrNull()?.description?.take(60) ?: "Venda ${persistedQuote.quoteNumber}"
            },
            items = saleItems,
            discount = safeDiscount,
            paymentType = paymentType,
            paymentMethod = paymentMethod,
            downPayment = safeDown,
            downPaymentPaid = safeDown > 0.009 && downPaymentPaid,
            downPaymentPaidAt = if (safeDown > 0.009 && downPaymentPaid) now else null,
            installmentCount = safeInstallmentCount,
            firstDueDate = firstDueDate,
            remindersEnabled = remindersEnabled,
            reminderLeadDays = reminderLeadDays.coerceIn(0, 15),
            notes = notesText,
            saleDate = now,
            isCashPaid = paymentType == SalePaymentType.A_VISTA && isCashPaid,
            cashPaidAt = if (paymentType == SalePaymentType.A_VISTA && isCashPaid) now else null
        )

        val savedSale = saveSale(newSale)
        val approvedQuote = saveQuote(
            persistedQuote.copy(
                clientId = savedSale.clientId,
                status = QuoteStatus.APROVADO,
                approvedAt = persistedQuote.approvedAt ?: now,
                convertedSaleId = savedSale.id,
                convertedSaleNumber = savedSale.saleNumber
            )
        )
        Pair(approvedQuote, savedSale)
    }

    suspend fun updateCompanyProfile(profile: CompanyProfile) = withContext(Dispatchers.IO) {
        _companyProfile.value = profile
        saveData()
    }

    suspend fun addNotification(title: String, message: String) = withContext(Dispatchers.IO) {
        val notif = AppNotification(title = title, message = message)
        _notifications.value = listOf(notif) + _notifications.value
        saveData()
    }

    suspend fun markAllNotificationsRead() = withContext(Dispatchers.IO) {
        _notifications.value = _notifications.value.map { it.copy(isRead = true) }
        saveData()
    }

    suspend fun clearAllNotifications() = withContext(Dispatchers.IO) {
        _notifications.value = emptyList()
        saveData()
    }

    fun getNextContractNumber(): String {
        val current = _contracts.value
        val maxSeq = current.mapNotNull { ctr ->
            Regex("""\d+""").findAll(ctr.contractNumber).mapNotNull { it.value.toLongOrNull() }.maxOrNull()
        }.maxOrNull() ?: 1000L
        return "#CTR-${maxSeq + 1}"
    }

    fun getNextContractInvoiceNumber(): String {
        val current = _contractInvoices.value
        val maxSeq = current.mapNotNull { inv ->
            Regex("""\d+""").findAll(inv.invoiceNumber).mapNotNull { it.value.toLongOrNull() }.maxOrNull()
        }.maxOrNull() ?: 1000L
        return "#FAT-${maxSeq + 1}"
    }

    suspend fun saveContract(contract: ClientContract): ClientContract = withContext(Dispatchers.IO) {
        val current = _contracts.value.toMutableList()
        val index = current.indexOfFirst { it.id == contract.id && contract.id != 0L }
        val saved = if (index >= 0) {
            current[index] = contract
            contract
        } else {
            val newId = if (contract.id > 0L && current.none { it.id == contract.id }) {
                contract.id
            } else {
                nextEntityId(current.maxOfOrNull { it.id } ?: 0L)
            }
            val finalNumber = contract.contractNumber.ifBlank { getNextContractNumber() }
            val newContract = contract.copy(id = newId, contractNumber = finalNumber)
            current.add(0, newContract)
            newContract
        }
        _contracts.value = current
        saveData()
        saved
    }

    suspend fun deleteContract(contractId: Long) = withContext(Dispatchers.IO) {
        _contracts.value = _contracts.value.filter { it.id != contractId }
        saveData()
    }

    data class ContractInvoiceSettlementResult(
        val invoice: ContractInvoice,
        val settledSales: List<Sale>
    )

    suspend fun saveContractInvoice(invoice: ContractInvoice): ContractInvoice =
        saveContractInvoiceWithSettlement(invoice).invoice

    suspend fun saveContractInvoiceWithSettlement(invoice: ContractInvoice): ContractInvoiceSettlementResult =
        withContext(Dispatchers.IO) {
            val normalizedInvoice = when {
                invoice.isPaid && invoice.paidAt == null -> invoice.copy(paidAt = System.currentTimeMillis())
                !invoice.isPaid && invoice.paidAt != null -> invoice.copy(paidAt = null)
                else -> invoice
            }

            val currentInvoices = _contractInvoices.value.toMutableList()
            val index = currentInvoices.indexOfFirst { it.id == normalizedInvoice.id && normalizedInvoice.id != 0L }
            val previousInvoice = if (index >= 0) currentInvoices[index] else null
            val saved = if (index >= 0) {
                currentInvoices[index] = normalizedInvoice
                normalizedInvoice
            } else {
                val newId = if (normalizedInvoice.id > 0L && currentInvoices.none { it.id == normalizedInvoice.id }) {
                    normalizedInvoice.id
                } else {
                    nextEntityId(currentInvoices.maxOfOrNull { it.id } ?: 0L)
                }
                val finalNumber = normalizedInvoice.invoiceNumber.ifBlank { getNextContractInvoiceNumber() }
                val newInvoice = normalizedInvoice.copy(id = newId, invoiceNumber = finalNumber)
                currentInvoices.add(0, newInvoice)
                newInvoice
            }
            _contractInvoices.value = currentInvoices

            val newlySettledSales = mutableListOf<Sale>()
            val salesSnapshot = _sales.value
            var salesChanged = false

            if (saved.isPaid) {
                val effectivePaidAt = saved.paidAt ?: System.currentTimeMillis()
                val includedBySaleId = saved.includedSales.groupBy { it.saleId }
                val otherInvoices = currentInvoices.filter { it.id != saved.id }
                val otherInvoicedInstallmentIds = otherInvoices
                    .asSequence()
                    .flatMap { it.includedSales.asSequence() }
                    .mapNotNull { it.installmentId }
                    .toSet()
                val otherFullSaleIds = otherInvoices
                    .asSequence()
                    .flatMap { it.includedSales.asSequence() }
                    .filter { it.installmentId == null }
                    .map { it.saleId }
                    .toSet()

                val updatedSales = salesSnapshot.map { sale ->
                    val includedEntries = includedBySaleId[sale.id].orEmpty()
                    val wasSettledByThisInvoice = sale.paidViaContractInvoiceId == saved.id ||
                        sale.installments.any { it.paidViaContractInvoiceId == saved.id }

                    var targetSale = sale
                    var settledThisRound = false

                    if (includedEntries.isNotEmpty()) {
                        when (sale.paymentType) {
                            SalePaymentType.A_VISTA -> {
                                if (!sale.isCashPaid) {
                                    targetSale = settleSaleViaContractInvoice(sale, saved, effectivePaidAt, targetInstallmentIds = null)
                                    settledThisRound = true
                                }
                            }
                            SalePaymentType.PARCELADO -> {
                                val explicitInstIds = includedEntries.mapNotNull { it.installmentId }.toSet()
                                if (explicitInstIds.isNotEmpty()) {
                                    val hasOpenTargets = sale.installments.any { !it.isPaid && it.id in explicitInstIds }
                                    if (hasOpenTargets) {
                                        targetSale = settleSaleViaContractInvoice(sale, saved, effectivePaidAt, targetInstallmentIds = explicitInstIds)
                                        settledThisRound = true
                                    }
                                } else if (!sale.isFullyPaid) {
                                    targetSale = settleSaleViaContractInvoice(sale, saved, effectivePaidAt, targetInstallmentIds = null)
                                    settledThisRound = true
                                }
                            }
                        }
                    } else if (sale.linkedContractId == saved.contractId && !sale.isFullyPaid && sale.id !in otherFullSaleIds) {
                        when (sale.paymentType) {
                            SalePaymentType.A_VISTA -> {
                                targetSale = settleSaleViaContractInvoice(sale, saved, effectivePaidAt, targetInstallmentIds = null)
                                settledThisRound = true
                            }
                            SalePaymentType.PARCELADO -> {
                                val matchingInstIds = ContractBillingHelper.findMatchingOpenInstallmentsForInvoice(
                                    sale = sale,
                                    periodStartAt = saved.periodStartAt,
                                    periodEndAt = saved.periodEndAt,
                                    invoiceDueDate = saved.dueDate,
                                    excludedInstallmentIds = otherInvoicedInstallmentIds
                                ).map { it.id }.toSet()
                                if (matchingInstIds.isNotEmpty()) {
                                    targetSale = settleSaleViaContractInvoice(sale, saved, effectivePaidAt, targetInstallmentIds = matchingInstIds)
                                    settledThisRound = true
                                }
                            }
                        }
                    }

                    if (settledThisRound) {
                        salesChanged = true
                        newlySettledSales.add(targetSale)
                        targetSale
                    } else if (wasSettledByThisInvoice && previousInvoice?.paidAt != effectivePaidAt) {
                        val synced = syncSettledSalePaidDate(sale, saved, effectivePaidAt)
                        if (synced != sale) {
                            salesChanged = true
                        }
                        synced
                    } else {
                        sale
                    }
                }
                if (salesChanged) {
                    _sales.value = updatedSales
                }
            } else if (previousInvoice?.isPaid == true && !saved.isPaid) {
                val updatedSales = salesSnapshot.map { sale ->
                    if (sale.paidViaContractInvoiceId == saved.id || sale.installments.any { it.paidViaContractInvoiceId == saved.id }) {
                        val reverted = revertSaleSettlementFromContractInvoice(sale, previousInvoice)
                        if (reverted != sale) {
                            salesChanged = true
                        }
                        reverted
                    } else {
                        sale
                    }
                }
                if (salesChanged) {
                    _sales.value = updatedSales
                }
            }

            saveData()
            ContractInvoiceSettlementResult(invoice = saved, settledSales = newlySettledSales)
        }

    private fun settleSaleViaContractInvoice(
        sale: Sale,
        invoice: ContractInvoice,
        paidAtMillis: Long,
        targetInstallmentIds: Set<Long>?
    ): Sale {
        return when (sale.paymentType) {
            SalePaymentType.A_VISTA -> {
                sale.copy(
                    isCashPaid = true,
                    cashPaidAt = paidAtMillis,
                    paidViaContractInvoiceId = invoice.id
                )
            }
            SalePaymentType.PARCELADO -> {
                val baseInstallments = if (sale.installments.isEmpty()) {
                    SaleBillingHelper.generateInstallments(
                        totalAmount = sale.totalAmount,
                        downPayment = sale.downPayment,
                        installmentCount = sale.installmentCount,
                        firstDueDate = sale.firstDueDate
                    )
                } else {
                    sale.installments
                }
                val contractTag = "Contrato ${invoice.contractNumber}"
                val updatedInstallments = baseInstallments.map { inst ->
                    val shouldSettleInst = !inst.isPaid && (targetInstallmentIds == null || inst.id in targetInstallmentIds)
                    if (shouldSettleInst) {
                        inst.copy(
                            isPaid = true,
                            paidAt = paidAtMillis,
                            paymentMethod = contractTag,
                            paidViaContractInvoiceId = invoice.id
                        )
                    } else {
                        inst
                    }
                }
                val settleDown = targetInstallmentIds == null && sale.downPayment > 0.009 && !sale.downPaymentPaid
                sale.copy(
                    downPaymentPaid = if (settleDown) true else sale.downPaymentPaid,
                    downPaymentPaidAt = if (settleDown) paidAtMillis else sale.downPaymentPaidAt,
                    installments = updatedInstallments,
                    paidViaContractInvoiceId = if (targetInstallmentIds == null) invoice.id else sale.paidViaContractInvoiceId
                )
            }
        }
    }

    private fun syncSettledSalePaidDate(
        sale: Sale,
        invoice: ContractInvoice,
        paidAtMillis: Long
    ): Sale {
        return when (sale.paymentType) {
            SalePaymentType.A_VISTA -> {
                if (sale.isCashPaid && sale.paidViaContractInvoiceId == invoice.id) sale.copy(cashPaidAt = paidAtMillis) else sale
            }
            SalePaymentType.PARCELADO -> {
                val contractTag = "Contrato ${invoice.contractNumber}"
                val updatedInstallments = sale.installments.map { inst ->
                    val belongsToInvoice = inst.paidViaContractInvoiceId == invoice.id ||
                        (sale.paidViaContractInvoiceId == invoice.id && inst.isPaid && inst.paymentMethod == contractTag)
                    if (inst.isPaid && belongsToInvoice) {
                        inst.copy(paidAt = paidAtMillis)
                    } else {
                        inst
                    }
                }
                val syncDown = sale.paidViaContractInvoiceId == invoice.id && sale.downPaymentPaid && sale.downPaymentPaidAt != null
                sale.copy(
                    downPaymentPaidAt = if (syncDown) paidAtMillis else sale.downPaymentPaidAt,
                    installments = updatedInstallments
                )
            }
        }
    }

    private fun revertSaleSettlementFromContractInvoice(
        sale: Sale,
        previousInvoice: ContractInvoice
    ): Sale {
        return when (sale.paymentType) {
            SalePaymentType.A_VISTA -> {
                sale.copy(
                    isCashPaid = false,
                    cashPaidAt = null,
                    paidViaContractInvoiceId = null
                )
            }
            SalePaymentType.PARCELADO -> {
                val contractTag = "Contrato ${previousInvoice.contractNumber}"
                val prevPaidAt = previousInvoice.paidAt
                val updatedInstallments = sale.installments.map { inst ->
                    val settledByThisInvoice = inst.paidViaContractInvoiceId == previousInvoice.id ||
                        (sale.paidViaContractInvoiceId == previousInvoice.id &&
                            inst.isPaid &&
                            (inst.paymentMethod == contractTag || (prevPaidAt != null && inst.paidAt == prevPaidAt)))
                    if (settledByThisInvoice) {
                        inst.copy(
                            isPaid = false,
                            paidAt = null,
                            paymentMethod = "",
                            paidViaContractInvoiceId = null
                        )
                    } else {
                        inst
                    }
                }
                val revertDownPayment = sale.paidViaContractInvoiceId == previousInvoice.id &&
                    sale.downPayment > 0.009 &&
                    sale.downPaymentPaid &&
                    prevPaidAt != null &&
                    sale.downPaymentPaidAt == prevPaidAt
                sale.copy(
                    downPaymentPaid = if (revertDownPayment) false else sale.downPaymentPaid,
                    downPaymentPaidAt = if (revertDownPayment) null else sale.downPaymentPaidAt,
                    installments = updatedInstallments,
                    paidViaContractInvoiceId = if (sale.paidViaContractInvoiceId == previousInvoice.id) null else sale.paidViaContractInvoiceId
                )
            }
        }
    }

    suspend fun deleteContractInvoice(invoiceId: Long) = withContext(Dispatchers.IO) {
        _contractInvoices.value = _contractInvoices.value.filter { it.id != invoiceId }
        saveData()
    }

    suspend fun generateInvoiceForContract(
        contract: ClientContract,
        advanceCycle: Boolean = true,
        customAmount: Double? = null,
        customReferenceLabel: String? = null,
        customDueDate: Long? = null,
        autoGenerated: Boolean = false,
        includedSales: List<ContractInvoiceIncludedSale> = emptyList()
    ): Pair<ClientContract, ContractInvoice> = withContext(Dispatchers.IO) {
        val persistedContract = if (contract.id == 0L) saveContract(contract) else contract
        val targetDueDate = customDueDate ?: persistedContract.nextBillingDate
        val period = ContractBillingHelper.calculateBillingPeriod(
            billingDate = targetDueDate,
            recurrence = persistedContract.recurrence,
            customIntervalValue = persistedContract.customIntervalValue,
            customIntervalUnit = persistedContract.customIntervalUnit
        )
        val baseAmount = (customAmount ?: persistedContract.amount).coerceAtLeast(0.0)
        val salesSum = includedSales.sumOf { it.amount.coerceAtLeast(0.0) }
        val combinedTotal = (baseAmount + salesSum).coerceAtLeast(0.0)

        val newInvoice = saveContractInvoice(
            ContractInvoice(
                invoiceNumber = getNextContractInvoiceNumber(),
                contractId = persistedContract.id,
                contractNumber = persistedContract.contractNumber,
                clientId = persistedContract.clientId,
                clientName = persistedContract.clientName,
                clientBranch = persistedContract.clientBranch,
                clientPhone = persistedContract.clientPhone,
                clientEmail = persistedContract.clientEmail,
                title = persistedContract.title,
                description = persistedContract.description,
                referenceLabel = customReferenceLabel?.takeIf { it.isNotBlank() } ?: period.referenceLabel,
                periodStartAt = period.startAt,
                periodEndAt = period.endAt,
                dueDate = targetDueDate,
                amount = combinedTotal,
                isPaid = false,
                autoGenerated = autoGenerated,
                sentToClientAt = null,
                contractBaseAmount = baseAmount,
                includedSales = includedSales
            )
        )

        val now = System.currentTimeMillis()
        val updatedContract = if (advanceCycle) {
            val nextDate = ContractBillingHelper.calculateNextCycleBillingDate(
                currentBillingDate = targetDueDate,
                recurrence = persistedContract.recurrence,
                dueDay = persistedContract.dueDay,
                customIntervalValue = persistedContract.customIntervalValue,
                customIntervalUnit = persistedContract.customIntervalUnit
            )
            saveContract(
                persistedContract.copy(
                    nextBillingDate = nextDate,
                    lastBilledAt = now
                )
            )
        } else {
            saveContract(persistedContract.copy(lastBilledAt = now))
        }
        Pair(updatedContract, newInvoice)
    }

    suspend fun updateContractInvoiceIncludedSales(
        invoiceId: Long,
        includedSales: List<ContractInvoiceIncludedSale>,
        contractBaseAmountOverride: Double? = null
    ): ContractInvoice? = withContext(Dispatchers.IO) {
        val current = _contractInvoices.value.firstOrNull { it.id == invoiceId } ?: return@withContext null
        val baseAmount = (contractBaseAmountOverride ?: current.contractBaseAmount).coerceAtLeast(0.0)
        val salesSum = includedSales.sumOf { it.amount.coerceAtLeast(0.0) }
        val updated = current.copy(
            contractBaseAmount = baseAmount,
            includedSales = includedSales,
            amount = (baseAmount + salesSum).coerceAtLeast(0.0)
        )
        saveContractInvoice(updated)
    }

    suspend fun processDueContractInvoices(
        referenceNowMillis: Long = System.currentTimeMillis(),
        leadDays: Int = ContractBillingHelper.DEFAULT_AUTO_INVOICE_LEAD_DAYS
    ): List<ContractInvoice> =
        withContext(Dispatchers.IO) {
            val triggerCutoff = ContractBillingHelper.calculateAutoTriggerThreshold(referenceNowMillis, leadDays)
            val generated = mutableListOf<ContractInvoice>()

            val currentContracts = _contracts.value.toList()
            for (initialContract in currentContracts) {
                if (initialContract.status != ContractStatus.ATIVO || !initialContract.autoGenerateInvoices) {
                    continue
                }
                var workingContract = initialContract
                var guard = 0
                while (workingContract.nextBillingDate <= triggerCutoff && guard < 12) {
                    guard++
                    val dueDate = workingContract.nextBillingDate
                    val period = ContractBillingHelper.calculateBillingPeriod(
                        billingDate = dueDate,
                        recurrence = workingContract.recurrence,
                        customIntervalValue = workingContract.customIntervalValue,
                        customIntervalUnit = workingContract.customIntervalUnit
                    )
                    val alreadyExists = _contractInvoices.value.any { inv ->
                        inv.contractId == workingContract.id &&
                            (inv.referenceLabel == period.referenceLabel ||
                                ContractBillingHelper.startOfDay(inv.dueDate) == ContractBillingHelper.startOfDay(dueDate))
                    }
                    if (!alreadyExists) {
                        val allExistingInclusions = _contractInvoices.value
                            .asSequence()
                            .flatMap { it.includedSales.asSequence() }
                            .toList()
                        val alreadyFullInvoicedSaleIds = allExistingInclusions
                            .filter { it.installmentId == null }
                            .map { it.saleId }
                            .toSet()
                        val alreadyInvoicedInstallmentIds = allExistingInclusions
                            .mapNotNull { it.installmentId }
                            .toSet()
                        val autoLinkedSales = _sales.value
                            .filter { sale ->
                                sale.linkedContractId == workingContract.id &&
                                    !sale.isFullyPaid &&
                                    sale.id !in alreadyFullInvoicedSaleIds
                            }
                            .flatMap { sale ->
                                ContractBillingHelper.toAutoIncludedSalesForPeriod(
                                    sale = sale,
                                    periodStartAt = period.startAt,
                                    periodEndAt = period.endAt,
                                    invoiceDueDate = dueDate,
                                    excludedInstallmentIds = alreadyInvoicedInstallmentIds
                                )
                            }

                        val (updated, invoice) = generateInvoiceForContract(
                            contract = workingContract,
                            advanceCycle = true,
                            autoGenerated = true,
                            includedSales = autoLinkedSales
                        )
                        workingContract = updated
                        generated.add(invoice)
                    } else {
                        val nextDate = ContractBillingHelper.calculateNextCycleBillingDate(
                            currentBillingDate = dueDate,
                            recurrence = workingContract.recurrence,
                            dueDay = workingContract.dueDay,
                            customIntervalValue = workingContract.customIntervalValue,
                            customIntervalUnit = workingContract.customIntervalUnit
                        )
                        workingContract = saveContract(workingContract.copy(nextBillingDate = nextDate))
                    }
                }
            }
            generated
        }

    suspend fun processOverdueContractInvoices(
        referenceNowMillis: Long = System.currentTimeMillis(),
        overdueDays: Int = ContractBillingHelper.DEFAULT_OVERDUE_ALERT_DAYS
    ): List<ContractInvoice> =
        withContext(Dispatchers.IO) {
            val newlyOverdue = mutableListOf<ContractInvoice>()
            val snapshot = _contractInvoices.value.toList()
            snapshot.forEach { invoice ->
                if (!invoice.isPaid &&
                    invoice.overdueAlertedAt == null &&
                    ContractBillingHelper.isOverdueForAlert(invoice, referenceNowMillis, overdueDays)
                ) {
                    val flagged = invoice.copy(overdueAlertedAt = referenceNowMillis)
                    val saved = saveContractInvoice(flagged)
                    newlyOverdue.add(saved)
                }
            }
            newlyOverdue
        }

    fun getNextSaleNumber(): String {
        val current = _sales.value
        val maxSeq = current.mapNotNull { sale ->
            Regex("""\d+""").findAll(sale.saleNumber).mapNotNull { it.value.toLongOrNull() }.maxOrNull()
        }.maxOrNull() ?: 1000L
        return "#VND-${maxSeq + 1}"
    }

    suspend fun saveSale(sale: Sale): Sale = withContext(Dispatchers.IO) {
        val current = _sales.value.toMutableList()
        val index = current.indexOfFirst { it.id == sale.id && sale.id != 0L }
        val normalizedInstallments = if (sale.paymentType == SalePaymentType.PARCELADO && sale.installments.isEmpty()) {
            SaleBillingHelper.generateInstallments(
                totalAmount = sale.totalAmount,
                downPayment = sale.downPayment,
                installmentCount = sale.installmentCount,
                firstDueDate = sale.firstDueDate
            )
        } else {
            sale.installments
        }
        val normalizedDownPaidAt = when {
            sale.downPayment > 0.009 && sale.downPaymentPaid && sale.downPaymentPaidAt == null -> sale.saleDate
            !sale.downPaymentPaid -> null
            else -> sale.downPaymentPaidAt
        }
        val normalizedCashPaidAt = when {
            sale.paymentType == SalePaymentType.A_VISTA && sale.isCashPaid && sale.cashPaidAt == null -> System.currentTimeMillis()
            !sale.isCashPaid -> null
            else -> sale.cashPaidAt
        }
        val prepared = sale.copy(
            installments = normalizedInstallments,
            downPaymentPaidAt = normalizedDownPaidAt,
            cashPaidAt = normalizedCashPaidAt
        )

        val saved = if (index >= 0) {
            current[index] = prepared
            prepared
        } else {
            val newId = if (prepared.id > 0L && current.none { it.id == prepared.id }) {
                prepared.id
            } else {
                nextEntityId(current.maxOfOrNull { it.id } ?: 0L)
            }
            val finalNumber = prepared.saleNumber.ifBlank { getNextSaleNumber() }
            val newSale = prepared.copy(id = newId, saleNumber = finalNumber)
            current.add(0, newSale)
            newSale
        }
        _sales.value = current
        saveData()
        saved
    }

    suspend fun deleteSale(saleId: Long) = withContext(Dispatchers.IO) {
        _sales.value = _sales.value.filter { it.id != saleId }
        saveData()
    }

    fun getNextCostNumber(): String {
        val current = _costs.value
        val maxSeq = current.mapNotNull { cost ->
            Regex("""\d+""").findAll(cost.costNumber).mapNotNull { it.value.toLongOrNull() }.maxOrNull()
        }.maxOrNull() ?: 1000L
        return "#CST-${maxSeq + 1}"
    }

    suspend fun saveCost(cost: FinancialCost): FinancialCost = withContext(Dispatchers.IO) {
        val current = _costs.value.toMutableList()
        val index = current.indexOfFirst { it.id == cost.id && cost.id != 0L }
        val saved = if (index >= 0) {
            current[index] = cost
            cost
        } else {
            val newId = if (cost.id > 0L && current.none { it.id == cost.id }) {
                cost.id
            } else {
                nextEntityId(current.maxOfOrNull { it.id } ?: 0L)
            }
            val number = cost.costNumber.ifBlank { getNextCostNumber() }
            val created = cost.copy(id = newId, costNumber = number)
            current.add(0, created)
            created
        }
        _costs.value = current.sortedByDescending { it.costDate }
        saveData()
        saved
    }

    suspend fun deleteCost(costId: Long) = withContext(Dispatchers.IO) {
        _costs.value = _costs.value.filter { it.id != costId }
        saveData()
    }

    suspend fun toggleSaleCashPaid(sale: Sale, paid: Boolean): Sale = withContext(Dispatchers.IO) {
        val updated = sale.copy(
            isCashPaid = paid,
            cashPaidAt = if (paid) System.currentTimeMillis() else null
        )
        saveSale(updated)
    }

    suspend fun toggleSaleDownPaymentPaid(sale: Sale, paid: Boolean): Sale = withContext(Dispatchers.IO) {
        val updated = sale.copy(
            downPaymentPaid = paid,
            downPaymentPaidAt = if (paid) System.currentTimeMillis() else null
        )
        saveSale(updated)
    }

    suspend fun toggleSaleInstallmentPaid(
        sale: Sale,
        installmentId: Long,
        paid: Boolean,
        paymentMethodLabel: String = sale.paymentMethod.label
    ): Sale = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val updatedInstallments = sale.installments.map { inst ->
            if (inst.id == installmentId) {
                inst.copy(
                    isPaid = paid,
                    paidAt = if (paid) now else null,
                    paymentMethod = if (paid) paymentMethodLabel else ""
                )
            } else {
                inst
            }
        }
        saveSale(sale.copy(installments = updatedInstallments))
    }

    suspend fun updateReceivedPaymentDate(
        entryId: String,
        newPaidAtMillis: Long
    ): Boolean = withContext(Dispatchers.IO) {
        when {
            entryId.startsWith("ticket_") -> {
                val ticketId = entryId.removePrefix("ticket_").toLongOrNull() ?: return@withContext false
                val target = _tickets.value.firstOrNull { it.id == ticketId } ?: return@withContext false
                saveTicket(target.copy(isPaid = true, paidAt = newPaidAtMillis))
                true
            }
            entryId.startsWith("contract_") -> {
                val invoiceId = entryId.removePrefix("contract_").toLongOrNull() ?: return@withContext false
                val target = _contractInvoices.value.firstOrNull { it.id == invoiceId } ?: return@withContext false
                saveContractInvoice(target.copy(isPaid = true, paidAt = newPaidAtMillis))
                true
            }
            entryId.startsWith("sale_cash_") -> {
                val saleId = entryId.removePrefix("sale_cash_").toLongOrNull() ?: return@withContext false
                val target = _sales.value.firstOrNull { it.id == saleId } ?: return@withContext false
                saveSale(target.copy(isCashPaid = true, cashPaidAt = newPaidAtMillis))
                true
            }
            entryId.startsWith("sale_down_") -> {
                val saleId = entryId.removePrefix("sale_down_").toLongOrNull() ?: return@withContext false
                val target = _sales.value.firstOrNull { it.id == saleId } ?: return@withContext false
                saveSale(target.copy(downPaymentPaid = true, downPaymentPaidAt = newPaidAtMillis))
                true
            }
            entryId.startsWith("sale_inst_") -> {
                val parts = entryId.removePrefix("sale_inst_").split("_")
                if (parts.size != 2) return@withContext false
                val saleId = parts[0].toLongOrNull() ?: return@withContext false
                val instId = parts[1].toLongOrNull() ?: return@withContext false
                val target = _sales.value.firstOrNull { it.id == saleId } ?: return@withContext false
                if (target.installments.none { it.id == instId }) return@withContext false
                val updatedInstallments = target.installments.map { inst ->
                    if (inst.id == instId) inst.copy(isPaid = true, paidAt = newPaidAtMillis) else inst
                }
                saveSale(target.copy(installments = updatedInstallments))
                true
            }
            else -> false
        }
    }

    suspend fun processDueSaleReminders(
        referenceNowMillis: Long = System.currentTimeMillis()
    ): List<PendingSaleReminder> = withContext(Dispatchers.IO) {
        val triggered = mutableListOf<PendingSaleReminder>()
        val snapshot = _sales.value.toList()
        var anyModified = false

        val updatedSales = snapshot.map { sale ->
            if (sale.paymentType != SalePaymentType.PARCELADO || !sale.remindersEnabled) {
                return@map sale
            }
            var saleChanged = false
            val newInstallments = sale.installments.map { inst ->
                val kind = SaleBillingHelper.classifyInstallmentReminder(sale, inst, referenceNowMillis)
                when (kind) {
                    InstallmentReminderKind.DUE_SOON,
                    InstallmentReminderKind.DUE_TODAY -> {
                        if (inst.dueReminderSentAt == null) {
                            saleChanged = true
                            anyModified = true
                            val marked = inst.copy(dueReminderSentAt = referenceNowMillis)
                            triggered.add(
                                PendingSaleReminder(
                                    sale = sale,
                                    installment = marked,
                                    kind = kind,
                                    daysDelta = SaleBillingHelper.daysUntilDueExact(inst.dueDate, referenceNowMillis)
                                )
                            )
                            marked
                        } else {
                            inst
                        }
                    }
                    InstallmentReminderKind.OVERDUE -> {
                        if (inst.overdueReminderSentAt == null) {
                            saleChanged = true
                            anyModified = true
                            val marked = inst.copy(overdueReminderSentAt = referenceNowMillis)
                            triggered.add(
                                PendingSaleReminder(
                                    sale = sale,
                                    installment = marked,
                                    kind = kind,
                                    daysDelta = SaleBillingHelper.daysUntilDueExact(inst.dueDate, referenceNowMillis)
                                )
                            )
                            marked
                        } else {
                            inst
                        }
                    }
                    InstallmentReminderKind.NONE -> inst
                }
            }
            if (saleChanged) {
                val updated = sale.copy(installments = newInstallments)
                // Keep reminder objects referencing latest sale state
                updated
            } else {
                sale
            }
        }

        if (anyModified) {
            _sales.value = updatedSales
            saveData()
        }
        triggered.map { r ->
            val freshSale = updatedSales.firstOrNull { it.id == r.sale.id } ?: r.sale
            r.copy(sale = freshSale)
        }
    }

    private fun parseAttachmentsArray(arr: JSONArray?): List<InvoiceAttachment> {
        if (arr == null) return emptyList()
        val list = mutableListOf<InvoiceAttachment>()
        for (idx in 0 until arr.length()) {
            val item = arr.optJSONObject(idx) ?: continue
            val path = item.optString("localFilePath", "")
            val name = item.optString("displayName", "")
            if (path.isNotBlank() && name.isNotBlank()) {
                list.add(
                    InvoiceAttachment(
                        id = item.optLong("id", System.currentTimeMillis() + idx),
                        displayName = name,
                        localFilePath = path,
                        mimeType = item.optString("mimeType", "application/pdf"),
                        sizeBytes = item.optLong("sizeBytes", 0L),
                        addedAt = item.optLong("addedAt", System.currentTimeMillis())
                    )
                )
            }
        }
        return list
    }

    private fun serializeAttachmentsArray(attachments: List<InvoiceAttachment>): JSONArray {
        val arr = JSONArray()
        attachments.forEach { att ->
            val obj = JSONObject()
            obj.put("id", att.id)
            obj.put("displayName", att.displayName)
            obj.put("localFilePath", att.localFilePath)
            obj.put("mimeType", att.mimeType)
            obj.put("sizeBytes", att.sizeBytes)
            obj.put("addedAt", att.addedAt)
            arr.put(obj)
        }
        return arr
    }

    suspend fun restoreFromJsonString(jsonString: String): Boolean = withContext(Dispatchers.IO) {
        try {
            dataFile.writeText(jsonString)
            loadData()
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun snapshotForMigration(): LocalDatabaseSnapshot = LocalDatabaseSnapshot(
        clients = _clients.value.toList(),
        tickets = _tickets.value.toList(),
        quotes = _quotes.value.toList(),
        contracts = _contracts.value.toList(),
        contractInvoices = _contractInvoices.value.toList(),
        sales = _sales.value.toList(),
        costs = _costs.value.toList(),
        companyProfile = _companyProfile.value,
        notifications = _notifications.value.toList()
    )

    suspend fun applyCloudClients(items: List<Client>) = withContext(Dispatchers.IO) {
        _clients.value = items
        saveData()
    }

    suspend fun applyCloudTickets(items: List<Ticket>) = withContext(Dispatchers.IO) {
        _tickets.value = items
        saveData()
    }

    suspend fun applyCloudQuotes(items: List<Quote>) = withContext(Dispatchers.IO) {
        _quotes.value = items
        saveData()
    }

    suspend fun applyCloudNotifications(items: List<AppNotification>) = withContext(Dispatchers.IO) {
        _notifications.value = items
        saveData()
    }

    suspend fun applyCloudCompanyProfile(profile: CompanyProfile) = withContext(Dispatchers.IO) {
        _companyProfile.value = profile
        saveData()
    }

    suspend fun applyCloudContracts(items: List<ClientContract>) = withContext(Dispatchers.IO) {
        _contracts.value = items
        saveData()
    }

    suspend fun applyCloudContractInvoices(items: List<ContractInvoice>) = withContext(Dispatchers.IO) {
        _contractInvoices.value = items
        saveData()
    }

    suspend fun applyCloudSales(items: List<Sale>) = withContext(Dispatchers.IO) {
        _sales.value = items
        saveData()
    }

    suspend fun applyCloudCosts(items: List<FinancialCost>) = withContext(Dispatchers.IO) {
        _costs.value = items.sortedByDescending { it.costDate }
        saveData()
    }

    suspend fun clearRestrictedDataInMemory() = withContext(Dispatchers.IO) {
        _contracts.value = emptyList()
        _contractInvoices.value = emptyList()
        _sales.value = emptyList()
        _costs.value = emptyList()
    }
}
