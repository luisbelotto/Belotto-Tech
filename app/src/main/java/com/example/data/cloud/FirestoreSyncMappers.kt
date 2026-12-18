package com.example.data.cloud

import com.example.data.model.*
import com.example.data.repository.AppNotification
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue

object FirestoreSyncMappers {

    private fun DocumentSnapshot.str(key: String, default: String = ""): String =
        getString(key) ?: default

    private fun DocumentSnapshot.optStr(key: String): String? =
        getString(key)?.takeIf { it.isNotBlank() }

    private fun DocumentSnapshot.lng(key: String, default: Long = 0L): Long =
        (get(key) as? Number)?.toLong() ?: default

    private fun DocumentSnapshot.optLng(key: String): Long? =
        (get(key) as? Number)?.toLong()

    private fun DocumentSnapshot.intVal(key: String, default: Int = 0): Int =
        (get(key) as? Number)?.toInt() ?: default

    private fun DocumentSnapshot.dbl(key: String, default: Double = 0.0): Double =
        (get(key) as? Number)?.toDouble() ?: default

    private fun DocumentSnapshot.optDbl(key: String): Double? =
        (get(key) as? Number)?.toDouble()

    private fun DocumentSnapshot.bool(key: String, default: Boolean = false): Boolean =
        getBoolean(key) ?: default

    private fun DocumentSnapshot.strList(key: String): List<String> =
        (get(key) as? List<*>)?.mapNotNull { it as? String } ?: emptyList()

    private fun DocumentSnapshot.mapList(key: String): List<Map<String, Any?>> =
        (get(key) as? List<*>)?.mapNotNull { item ->
            @Suppress("UNCHECKED_CAST")
            item as? Map<String, Any?>
        } ?: emptyList()

    private fun mapLong(map: Map<String, Any?>, key: String, default: Long = 0L): Long =
        (map[key] as? Number)?.toLong() ?: default

    private fun mapOptLong(map: Map<String, Any?>, key: String): Long? =
        (map[key] as? Number)?.toLong()

    private fun mapInt(map: Map<String, Any?>, key: String, default: Int = 0): Int =
        (map[key] as? Number)?.toInt() ?: default

    private fun mapOptInt(map: Map<String, Any?>, key: String): Int? =
        (map[key] as? Number)?.toInt()

    private fun mapDouble(map: Map<String, Any?>, key: String, default: Double = 0.0): Double =
        (map[key] as? Number)?.toDouble() ?: default

    private fun mapBool(map: Map<String, Any?>, key: String, default: Boolean = false): Boolean =
        (map[key] as? Boolean) ?: default

    private fun mapStr(map: Map<String, Any?>, key: String, default: String = ""): String =
        (map[key] as? String) ?: default

    private fun cleanMap(pairs: Map<String, Any?>): Map<String, Any> {
        @Suppress("UNCHECKED_CAST")
        return pairs.filterValues { it != null } as Map<String, Any>
    }

    private fun attachTimestamps(
        base: MutableMap<String, Any?>,
        isCreate: Boolean
    ): Map<String, Any> {
        if (isCreate) {
            base["createdAt"] = FieldValue.serverTimestamp()
        }
        base["updatedAt"] = FieldValue.serverTimestamp()
        return cleanMap(base)
    }

    private fun quoteItemToMap(item: QuoteItem): Map<String, Any> = cleanMap(
        mapOf(
            "localId" to item.id,
            "description" to item.description,
            "quantity" to item.quantity,
            "unitPrice" to item.unitPrice
        )
    )

    private fun mapToQuoteItem(map: Map<String, Any?>): QuoteItem = QuoteItem(
        id = mapLong(map, "localId", System.currentTimeMillis()),
        description = mapStr(map, "description"),
        quantity = mapDouble(map, "quantity", 1.0),
        unitPrice = mapDouble(map, "unitPrice", 0.0)
    )

    private fun attachmentToMap(att: InvoiceAttachment): Map<String, Any> = cleanMap(
        mapOf(
            "localId" to att.id,
            "displayName" to att.displayName,
            "localFilePath" to att.localFilePath,
            "mimeType" to att.mimeType,
            "sizeBytes" to att.sizeBytes,
            "addedAt" to att.addedAt
        )
    )

    private fun mapToAttachment(map: Map<String, Any?>): InvoiceAttachment? {
        val path = mapStr(map, "localFilePath")
        val name = mapStr(map, "displayName")
        if (path.isBlank() || name.isBlank()) return null
        return InvoiceAttachment(
            id = mapLong(map, "localId", System.currentTimeMillis()),
            displayName = name,
            localFilePath = path,
            mimeType = mapStr(map, "mimeType", "application/pdf"),
            sizeBytes = mapLong(map, "sizeBytes", 0L),
            addedAt = mapLong(map, "addedAt", System.currentTimeMillis())
        )
    }

    // ==================== CLIENT ====================
    fun clientToMap(client: Client, memberUids: List<String>, isCreate: Boolean): Map<String, Any> {
        val map = mutableMapOf<String, Any?>(
            "localId" to client.id,
            "name" to client.name.take(200),
            "document" to client.document.take(60),
            "phone" to client.phone.take(60),
            "email" to client.email.take(200),
            "address" to client.address.take(400),
            "branches" to client.branches,
            "customHourlyRate" to client.customHourlyRate,
            "notes" to client.notes.take(5000),
            "clientCreatedAt" to client.createdAt,
            "logoFilePath" to client.logoFilePath?.takeIf { it.isNotBlank() },
            "memberUids" to memberUids.distinct().take(25)
        )
        return attachTimestamps(map, isCreate)
    }

    fun snapshotToClient(doc: DocumentSnapshot): Client? {
        val localId = doc.optLng("localId") ?: return null
        return Client(
            id = localId,
            name = doc.str("name"),
            document = doc.str("document"),
            phone = doc.str("phone"),
            email = doc.str("email"),
            address = doc.str("address"),
            branches = doc.strList("branches"),
            customHourlyRate = doc.optDbl("customHourlyRate"),
            notes = doc.str("notes"),
            createdAt = doc.lng("clientCreatedAt", System.currentTimeMillis()),
            logoFilePath = doc.optStr("logoFilePath")
        )
    }

    // ==================== TICKET ====================
    fun ticketToMap(ticket: Ticket, memberUids: List<String>, isCreate: Boolean): Map<String, Any> {
        val map = mutableMapOf<String, Any?>(
            "localId" to ticket.id,
            "ticketNumber" to ticket.ticketNumber.take(40),
            "clientId" to ticket.clientId,
            "clientName" to ticket.clientName.take(200),
            "clientBranch" to ticket.clientBranch,
            "clientPhone" to ticket.clientPhone,
            "clientEmail" to ticket.clientEmail,
            "title" to ticket.title.take(300),
            "description" to ticket.description,
            "equipment" to ticket.equipment,
            "category" to ticket.category,
            "priority" to ticket.priority.name,
            "status" to ticket.status.name,
            "hourlyRate" to ticket.hourlyRate,
            "workedSeconds" to ticket.workedSeconds,
            "fixedServiceFee" to ticket.fixedServiceFee,
            "partsAndExpenses" to ticket.partsAndExpenses,
            "partsDescription" to ticket.partsDescription,
            "technicianNotes" to ticket.technicianNotes,
            "solutionNotes" to ticket.solutionNotes,
            "ticketCreatedAt" to ticket.createdAt,
            "startedAt" to ticket.startedAt,
            "completedAt" to ticket.completedAt,
            "isPaid" to ticket.isPaid,
            "paidAt" to ticket.paidAt,
            "photos" to ticket.photos,
            "sourceQuoteNumber" to ticket.sourceQuoteNumber?.takeIf { it.isNotBlank() },
            "quoteItems" to ticket.quoteItems.map(::quoteItemToMap),
            "quoteDiscount" to ticket.quoteDiscount,
            "fiscalNoteAttachments" to ticket.fiscalNoteAttachments.map(::attachmentToMap),
            "isDurationManuallyAdjusted" to ticket.isDurationManuallyAdjusted,
            "memberUids" to memberUids.distinct().take(25)
        )
        return attachTimestamps(map, isCreate)
    }

    fun snapshotToTicket(doc: DocumentSnapshot): Ticket? {
        val localId = doc.optLng("localId") ?: return null
        val priorityRaw = doc.str("priority", TicketPriority.MEDIA.name)
        val statusRaw = doc.str("status", TicketStatus.ABERTO.name)
        return Ticket(
            id = localId,
            ticketNumber = doc.str("ticketNumber"),
            clientId = doc.lng("clientId"),
            clientName = doc.str("clientName"),
            clientBranch = doc.str("clientBranch"),
            clientPhone = doc.str("clientPhone"),
            clientEmail = doc.str("clientEmail"),
            title = doc.str("title"),
            description = doc.str("description"),
            equipment = doc.str("equipment"),
            category = doc.str("category", "Suporte Geral"),
            priority = TicketPriority.entries.firstOrNull { it.name == priorityRaw } ?: TicketPriority.MEDIA,
            status = TicketStatus.entries.firstOrNull { it.name == statusRaw } ?: TicketStatus.ABERTO,
            hourlyRate = doc.dbl("hourlyRate", 120.0),
            workedSeconds = doc.lng("workedSeconds", 0L),
            fixedServiceFee = doc.dbl("fixedServiceFee", 0.0),
            partsAndExpenses = doc.dbl("partsAndExpenses", 0.0),
            partsDescription = doc.str("partsDescription"),
            technicianNotes = doc.str("technicianNotes"),
            solutionNotes = doc.str("solutionNotes"),
            createdAt = doc.lng("ticketCreatedAt", System.currentTimeMillis()),
            startedAt = doc.optLng("startedAt"),
            completedAt = doc.optLng("completedAt"),
            isPaid = doc.bool("isPaid", false),
            paidAt = doc.optLng("paidAt"),
            photos = doc.strList("photos"),
            sourceQuoteNumber = doc.optStr("sourceQuoteNumber"),
            quoteItems = doc.mapList("quoteItems").map(::mapToQuoteItem),
            quoteDiscount = doc.dbl("quoteDiscount", 0.0),
            fiscalNoteAttachments = doc.mapList("fiscalNoteAttachments").mapNotNull(::mapToAttachment),
            isDurationManuallyAdjusted = doc.bool("isDurationManuallyAdjusted", false)
        )
    }

    // ==================== QUOTE ====================
    fun quoteToMap(quote: Quote, memberUids: List<String>, isCreate: Boolean): Map<String, Any> {
        val map = mutableMapOf<String, Any?>(
            "localId" to quote.id,
            "quoteNumber" to quote.quoteNumber.take(40),
            "clientId" to quote.clientId,
            "clientName" to quote.clientName.take(200),
            "clientBranch" to quote.clientBranch,
            "clientPhone" to quote.clientPhone,
            "clientEmail" to quote.clientEmail,
            "title" to quote.title.take(300),
            "equipment" to quote.equipment,
            "category" to quote.category,
            "items" to quote.items.map(::quoteItemToMap),
            "discount" to quote.discount,
            "validityDays" to quote.validityDays,
            "notes" to quote.notes,
            "status" to quote.status.name,
            "quoteCreatedAt" to quote.createdAt,
            "approvedAt" to quote.approvedAt,
            "convertedTicketId" to quote.convertedTicketId,
            "convertedTicketNumber" to quote.convertedTicketNumber?.takeIf { it.isNotBlank() },
            "convertedSaleId" to quote.convertedSaleId,
            "convertedSaleNumber" to quote.convertedSaleNumber?.takeIf { it.isNotBlank() },
            "memberUids" to memberUids.distinct().take(25)
        )
        return attachTimestamps(map, isCreate)
    }

    fun snapshotToQuote(doc: DocumentSnapshot): Quote? {
        val localId = doc.optLng("localId") ?: return null
        val statusRaw = doc.str("status", QuoteStatus.PENDENTE.name)
        return Quote(
            id = localId,
            quoteNumber = doc.str("quoteNumber"),
            clientId = doc.lng("clientId"),
            clientName = doc.str("clientName"),
            clientBranch = doc.str("clientBranch"),
            clientPhone = doc.str("clientPhone"),
            clientEmail = doc.str("clientEmail"),
            title = doc.str("title"),
            equipment = doc.str("equipment"),
            category = doc.str("category", "Suporte Geral"),
            items = doc.mapList("items").map(::mapToQuoteItem),
            discount = doc.dbl("discount", 0.0),
            validityDays = doc.intVal("validityDays", 5),
            notes = doc.str("notes"),
            status = QuoteStatus.entries.firstOrNull { it.name == statusRaw } ?: QuoteStatus.PENDENTE,
            createdAt = doc.lng("quoteCreatedAt", System.currentTimeMillis()),
            approvedAt = doc.optLng("approvedAt"),
            convertedTicketId = doc.optLng("convertedTicketId"),
            convertedTicketNumber = doc.optStr("convertedTicketNumber"),
            convertedSaleId = doc.optLng("convertedSaleId"),
            convertedSaleNumber = doc.optStr("convertedSaleNumber")
        )
    }

    // ==================== NOTIFICATION ====================
    fun notificationToMap(
        notif: AppNotification,
        memberUids: List<String>,
        isCreate: Boolean
    ): Map<String, Any> {
        val map = mutableMapOf<String, Any?>(
            "localId" to notif.id,
            "title" to notif.title.take(200),
            "message" to notif.message.take(1000),
            "timestamp" to notif.timestamp,
            "isRead" to notif.isRead,
            "memberUids" to memberUids.distinct().take(25)
        )
        return attachTimestamps(map, isCreate)
    }

    fun snapshotToNotification(doc: DocumentSnapshot): AppNotification? {
        val localId = doc.optLng("localId") ?: return null
        return AppNotification(
            id = localId,
            title = doc.str("title"),
            message = doc.str("message"),
            timestamp = doc.lng("timestamp", System.currentTimeMillis()),
            isRead = doc.bool("isRead", false)
        )
    }

    // ==================== COMPANY SETTINGS (PUBLIC VS BILLING PRIVATE) ====================
    fun companyPublicToMap(
        profile: CompanyProfile,
        memberUids: List<String>,
        adminUids: List<String>,
        isCreate: Boolean
    ): Map<String, Any> {
        val map = mutableMapOf<String, Any?>(
            "companyName" to profile.companyName.ifBlank { "Belotto Informática" }.take(200),
            "document" to profile.document.take(60),
            "phone" to profile.phone.take(60),
            "email" to profile.email.take(200),
            "address" to profile.address.take(400),
            "technicianName" to profile.technicianName.take(200),
            "website" to profile.website.take(200),
            "logoFilePath" to profile.logoFilePath?.takeIf { it.isNotBlank() },
            "memberUids" to memberUids.distinct().take(25),
            "adminUids" to adminUids.distinct().take(25)
        )
        return attachTimestamps(map, isCreate)
    }

    fun billingPrivateToMap(
        profile: CompanyProfile,
        adminUids: List<String>,
        isCreate: Boolean
    ): Map<String, Any> {
        val map = mutableMapOf<String, Any?>(
            "defaultHourlyRate" to profile.defaultHourlyRate.coerceAtLeast(0.0),
            "pixKey" to profile.pixKey.take(200),
            "pixKeyType" to profile.pixKeyType.take(60),
            "bankInfo" to profile.bankInfo.take(200),
            "invoiceNotes" to profile.invoiceNotes.take(2000),
            "adminUids" to adminUids.distinct().take(25)
        )
        return attachTimestamps(map, isCreate)
    }

    fun mergeSnapshotsToCompanyProfile(
        publicDoc: DocumentSnapshot?,
        billingDoc: DocumentSnapshot?,
        includeBillingFields: Boolean
    ): CompanyProfile {
        val defaults = CompanyProfile()
        val companyName = publicDoc?.optStr("companyName") ?: defaults.companyName
        val document = if (publicDoc != null && publicDoc.exists()) publicDoc.str("document", defaults.document) else defaults.document
        val phone = if (publicDoc != null && publicDoc.exists()) publicDoc.str("phone", defaults.phone) else defaults.phone
        val email = if (publicDoc != null && publicDoc.exists()) publicDoc.str("email", defaults.email) else defaults.email
        val address = if (publicDoc != null && publicDoc.exists()) publicDoc.str("address", defaults.address) else defaults.address
        val technicianName = if (publicDoc != null && publicDoc.exists()) publicDoc.str("technicianName", defaults.technicianName) else defaults.technicianName
        val website = if (publicDoc != null && publicDoc.exists()) publicDoc.str("website", defaults.website) else defaults.website
        val logoFilePath = publicDoc?.optStr("logoFilePath")

        return if (includeBillingFields) {
            CompanyProfile(
                companyName = companyName,
                document = document,
                phone = phone,
                email = email,
                address = address,
                technicianName = technicianName,
                defaultHourlyRate = if (billingDoc != null && billingDoc.exists()) billingDoc.dbl("defaultHourlyRate", defaults.defaultHourlyRate) else defaults.defaultHourlyRate,
                pixKey = if (billingDoc != null && billingDoc.exists()) billingDoc.str("pixKey", defaults.pixKey) else defaults.pixKey,
                pixKeyType = if (billingDoc != null && billingDoc.exists()) billingDoc.str("pixKeyType", defaults.pixKeyType) else defaults.pixKeyType,
                bankInfo = if (billingDoc != null && billingDoc.exists()) billingDoc.str("bankInfo", defaults.bankInfo) else defaults.bankInfo,
                invoiceNotes = if (billingDoc != null && billingDoc.exists()) billingDoc.str("invoiceNotes", defaults.invoiceNotes) else defaults.invoiceNotes,
                logoFilePath = logoFilePath,
                website = website
            )
        } else {
            CompanyProfile(
                companyName = companyName,
                document = document,
                phone = phone,
                email = email,
                address = address,
                technicianName = technicianName,
                defaultHourlyRate = 0.0,
                pixKey = "",
                pixKeyType = "",
                bankInfo = "",
                invoiceNotes = "",
                logoFilePath = logoFilePath,
                website = website
            )
        }
    }

    // ==================== CONTRACTS (ADMIN ONLY) ====================
    fun contractToMap(
        contract: ClientContract,
        adminUids: List<String>,
        isCreate: Boolean
    ): Map<String, Any> {
        val map = mutableMapOf<String, Any?>(
            "localId" to contract.id,
            "contractNumber" to contract.contractNumber.take(40),
            "clientId" to contract.clientId,
            "clientName" to contract.clientName.take(200),
            "clientBranch" to contract.clientBranch,
            "clientPhone" to contract.clientPhone,
            "clientEmail" to contract.clientEmail,
            "title" to contract.title.take(300),
            "description" to contract.description,
            "amount" to contract.amount.coerceAtLeast(0.0),
            "recurrence" to contract.recurrence.name,
            "customIntervalValue" to contract.customIntervalValue,
            "customIntervalUnit" to contract.customIntervalUnit.name,
            "dueDay" to contract.dueDay,
            "startDate" to contract.startDate,
            "nextBillingDate" to contract.nextBillingDate,
            "status" to contract.status.name,
            "autoGenerateInvoices" to contract.autoGenerateInvoices,
            "notes" to contract.notes,
            "contractCreatedAt" to contract.createdAt,
            "lastBilledAt" to contract.lastBilledAt,
            "adminUids" to adminUids.distinct().take(25)
        )
        return attachTimestamps(map, isCreate)
    }

    fun snapshotToContract(doc: DocumentSnapshot): ClientContract? {
        val localId = doc.optLng("localId") ?: return null
        val recRaw = doc.str("recurrence", ContractRecurrence.MENSAL.name)
        val unitRaw = doc.str("customIntervalUnit", ContractIntervalUnit.MESES.name)
        val statusRaw = doc.str("status", ContractStatus.ATIVO.name)
        return ClientContract(
            id = localId,
            contractNumber = doc.str("contractNumber"),
            clientId = doc.lng("clientId"),
            clientName = doc.str("clientName"),
            clientBranch = doc.str("clientBranch"),
            clientPhone = doc.str("clientPhone"),
            clientEmail = doc.str("clientEmail"),
            title = doc.str("title"),
            description = doc.str("description"),
            amount = doc.dbl("amount"),
            recurrence = ContractRecurrence.entries.firstOrNull { it.name == recRaw } ?: ContractRecurrence.MENSAL,
            customIntervalValue = doc.intVal("customIntervalValue", 1).coerceAtLeast(1),
            customIntervalUnit = ContractIntervalUnit.entries.firstOrNull { it.name == unitRaw } ?: ContractIntervalUnit.MESES,
            dueDay = doc.intVal("dueDay", 10).coerceIn(1, 31),
            startDate = doc.lng("startDate", System.currentTimeMillis()),
            nextBillingDate = doc.lng("nextBillingDate", System.currentTimeMillis()),
            status = ContractStatus.entries.firstOrNull { it.name == statusRaw } ?: ContractStatus.ATIVO,
            autoGenerateInvoices = doc.bool("autoGenerateInvoices", true),
            notes = doc.str("notes"),
            createdAt = doc.lng("contractCreatedAt", System.currentTimeMillis()),
            lastBilledAt = doc.optLng("lastBilledAt")
        )
    }

    // ==================== CONTRACT INVOICES (ADMIN ONLY) ====================
    fun contractInvoiceToMap(
        inv: ContractInvoice,
        adminUids: List<String>,
        isCreate: Boolean
    ): Map<String, Any> {
        val includedSalesMaps = inv.includedSales.map { s ->
            cleanMap(
                mapOf(
                    "saleId" to s.saleId,
                    "saleNumber" to s.saleNumber,
                    "title" to s.title,
                    "amount" to s.amount,
                    "summary" to s.summary,
                    "installmentId" to s.installmentId,
                    "installmentNumber" to s.installmentNumber,
                    "totalInstallments" to s.totalInstallments
                )
            )
        }
        val map = mutableMapOf<String, Any?>(
            "localId" to inv.id,
            "invoiceNumber" to inv.invoiceNumber.take(40),
            "contractId" to inv.contractId,
            "contractNumber" to inv.contractNumber,
            "clientId" to inv.clientId,
            "clientName" to inv.clientName.take(200),
            "clientBranch" to inv.clientBranch,
            "clientPhone" to inv.clientPhone,
            "clientEmail" to inv.clientEmail,
            "title" to inv.title,
            "description" to inv.description,
            "referenceLabel" to inv.referenceLabel,
            "periodStartAt" to inv.periodStartAt,
            "periodEndAt" to inv.periodEndAt,
            "dueDate" to inv.dueDate,
            "amount" to inv.amount.coerceAtLeast(0.0),
            "contractBaseAmount" to inv.contractBaseAmount,
            "isPaid" to inv.isPaid,
            "paidAt" to inv.paidAt,
            "autoGenerated" to inv.autoGenerated,
            "sentToClientAt" to inv.sentToClientAt,
            "overdueAlertedAt" to inv.overdueAlertedAt,
            "invoiceCreatedAt" to inv.createdAt,
            "fiscalNoteAttachments" to inv.fiscalNoteAttachments.map(::attachmentToMap),
            "includedSales" to includedSalesMaps,
            "adminUids" to adminUids.distinct().take(25)
        )
        return attachTimestamps(map, isCreate)
    }

    fun snapshotToContractInvoice(doc: DocumentSnapshot): ContractInvoice? {
        val localId = doc.optLng("localId") ?: return null
        val includedSales = doc.mapList("includedSales").map { m ->
            ContractInvoiceIncludedSale(
                saleId = mapLong(m, "saleId"),
                saleNumber = mapStr(m, "saleNumber"),
                title = mapStr(m, "title"),
                amount = mapDouble(m, "amount"),
                summary = mapStr(m, "summary"),
                installmentId = mapOptLong(m, "installmentId"),
                installmentNumber = mapOptInt(m, "installmentNumber"),
                totalInstallments = mapOptInt(m, "totalInstallments")
            )
        }
        val parsedAmount = doc.dbl("amount")
        return ContractInvoice(
            id = localId,
            invoiceNumber = doc.str("invoiceNumber"),
            contractId = doc.lng("contractId"),
            contractNumber = doc.str("contractNumber"),
            clientId = doc.lng("clientId"),
            clientName = doc.str("clientName"),
            clientBranch = doc.str("clientBranch"),
            clientPhone = doc.str("clientPhone"),
            clientEmail = doc.str("clientEmail"),
            title = doc.str("title"),
            description = doc.str("description"),
            referenceLabel = doc.str("referenceLabel"),
            periodStartAt = doc.lng("periodStartAt"),
            periodEndAt = doc.lng("periodEndAt"),
            dueDate = doc.lng("dueDate"),
            amount = parsedAmount,
            isPaid = doc.bool("isPaid"),
            paidAt = doc.optLng("paidAt"),
            autoGenerated = doc.bool("autoGenerated"),
            sentToClientAt = doc.optLng("sentToClientAt"),
            overdueAlertedAt = doc.optLng("overdueAlertedAt"),
            createdAt = doc.lng("invoiceCreatedAt", System.currentTimeMillis()),
            fiscalNoteAttachments = doc.mapList("fiscalNoteAttachments").mapNotNull(::mapToAttachment),
            contractBaseAmount = doc.optDbl("contractBaseAmount") ?: parsedAmount,
            includedSales = includedSales
        )
    }

    // ==================== SALES (ADMIN ONLY) ====================
    fun saleToMap(sale: Sale, adminUids: List<String>, isCreate: Boolean): Map<String, Any> {
        val itemsMaps = sale.items.map { item ->
            cleanMap(
                mapOf(
                    "localId" to item.id,
                    "description" to item.description,
                    "quantity" to item.quantity,
                    "unitPrice" to item.unitPrice
                )
            )
        }
        val installmentsMaps = sale.installments.map { inst ->
            cleanMap(
                mapOf(
                    "localId" to inst.id,
                    "number" to inst.number,
                    "totalInstallments" to inst.totalInstallments,
                    "amount" to inst.amount,
                    "dueDate" to inst.dueDate,
                    "isPaid" to inst.isPaid,
                    "paidAt" to inst.paidAt,
                    "paymentMethod" to inst.paymentMethod,
                    "dueReminderSentAt" to inst.dueReminderSentAt,
                    "overdueReminderSentAt" to inst.overdueReminderSentAt,
                    "paidViaContractInvoiceId" to inst.paidViaContractInvoiceId
                )
            )
        }
        val map = mutableMapOf<String, Any?>(
            "localId" to sale.id,
            "saleNumber" to sale.saleNumber.take(40),
            "clientId" to sale.clientId,
            "clientName" to sale.clientName.take(200),
            "clientBranch" to sale.clientBranch,
            "clientPhone" to sale.clientPhone,
            "clientEmail" to sale.clientEmail,
            "title" to sale.title.take(300),
            "items" to itemsMaps,
            "discount" to sale.discount,
            "paymentType" to sale.paymentType.name,
            "paymentMethod" to sale.paymentMethod.name,
            "downPayment" to sale.downPayment,
            "downPaymentPaid" to sale.downPaymentPaid,
            "downPaymentPaidAt" to sale.downPaymentPaidAt,
            "installmentCount" to sale.installmentCount,
            "firstDueDate" to sale.firstDueDate,
            "remindersEnabled" to sale.remindersEnabled,
            "reminderLeadDays" to sale.reminderLeadDays,
            "installments" to installmentsMaps,
            "notes" to sale.notes,
            "saleDate" to sale.saleDate,
            "isCashPaid" to sale.isCashPaid,
            "cashPaidAt" to sale.cashPaidAt,
            "linkedContractId" to sale.linkedContractId,
            "linkedContractNumber" to sale.linkedContractNumber,
            "linkedContractTitle" to sale.linkedContractTitle,
            "paidViaContractInvoiceId" to sale.paidViaContractInvoiceId,
            "adminUids" to adminUids.distinct().take(25)
        )
        return attachTimestamps(map, isCreate)
    }

    fun snapshotToSale(doc: DocumentSnapshot): Sale? {
        val localId = doc.optLng("localId") ?: return null
        val payTypeRaw = doc.str("paymentType", SalePaymentType.A_VISTA.name)
        val payMethodRaw = doc.str("paymentMethod", SalePaymentMethod.PIX.name)
        val items = doc.mapList("items").map { m ->
            SaleItem(
                id = mapLong(m, "localId", System.currentTimeMillis()),
                description = mapStr(m, "description"),
                quantity = mapDouble(m, "quantity", 1.0),
                unitPrice = mapDouble(m, "unitPrice", 0.0)
            )
        }
        val installments = doc.mapList("installments").map { m ->
            SaleInstallment(
                id = mapLong(m, "localId", System.currentTimeMillis()),
                number = mapInt(m, "number", 1),
                totalInstallments = mapInt(m, "totalInstallments", 1),
                amount = mapDouble(m, "amount"),
                dueDate = mapLong(m, "dueDate", System.currentTimeMillis()),
                isPaid = mapBool(m, "isPaid"),
                paidAt = mapOptLong(m, "paidAt"),
                paymentMethod = mapStr(m, "paymentMethod"),
                dueReminderSentAt = mapOptLong(m, "dueReminderSentAt"),
                overdueReminderSentAt = mapOptLong(m, "overdueReminderSentAt"),
                paidViaContractInvoiceId = mapOptLong(m, "paidViaContractInvoiceId")
            )
        }
        return Sale(
            id = localId,
            saleNumber = doc.str("saleNumber"),
            clientId = doc.lng("clientId"),
            clientName = doc.str("clientName"),
            clientBranch = doc.str("clientBranch"),
            clientPhone = doc.str("clientPhone"),
            clientEmail = doc.str("clientEmail"),
            title = doc.str("title"),
            items = items,
            discount = doc.dbl("discount"),
            paymentType = SalePaymentType.entries.firstOrNull { it.name == payTypeRaw } ?: SalePaymentType.A_VISTA,
            paymentMethod = SalePaymentMethod.entries.firstOrNull { it.name == payMethodRaw } ?: SalePaymentMethod.PIX,
            downPayment = doc.dbl("downPayment"),
            downPaymentPaid = doc.bool("downPaymentPaid", true),
            downPaymentPaidAt = doc.optLng("downPaymentPaidAt"),
            installmentCount = doc.intVal("installmentCount", 1),
            firstDueDate = doc.lng("firstDueDate", System.currentTimeMillis()),
            remindersEnabled = doc.bool("remindersEnabled", true),
            reminderLeadDays = doc.intVal("reminderLeadDays", SaleBillingHelper.DEFAULT_REMINDER_LEAD_DAYS),
            installments = installments,
            notes = doc.str("notes"),
            saleDate = doc.lng("saleDate", System.currentTimeMillis()),
            isCashPaid = doc.bool("isCashPaid"),
            cashPaidAt = doc.optLng("cashPaidAt"),
            linkedContractId = doc.optLng("linkedContractId"),
            linkedContractNumber = doc.str("linkedContractNumber"),
            linkedContractTitle = doc.str("linkedContractTitle"),
            paidViaContractInvoiceId = doc.optLng("paidViaContractInvoiceId")
        )
    }

    // ==================== FINANCIAL COSTS (ADMIN ONLY) ====================
    fun costToMap(cost: FinancialCost, adminUids: List<String>, isCreate: Boolean): Map<String, Any> {
        val map = mutableMapOf<String, Any?>(
            "localId" to cost.id,
            "costNumber" to cost.costNumber.take(40),
            "category" to cost.category.name,
            "description" to cost.description.take(500),
            "amount" to cost.amount.coerceAtLeast(0.0),
            "costDate" to cost.costDate,
            "supplierOrProvider" to cost.supplierOrProvider,
            "paymentMethod" to cost.paymentMethod.name,
            "linkedSaleId" to cost.linkedSaleId,
            "linkedSaleNumber" to cost.linkedSaleNumber,
            "linkedSaleTitle" to cost.linkedSaleTitle,
            "linkedSaleClientName" to cost.linkedSaleClientName,
            "notes" to cost.notes,
            "costCreatedAt" to cost.createdAt,
            "adminUids" to adminUids.distinct().take(25)
        )
        return attachTimestamps(map, isCreate)
    }

    fun snapshotToCost(doc: DocumentSnapshot): FinancialCost? {
        val localId = doc.optLng("localId") ?: return null
        val catRaw = doc.str("category", CostCategory.OUTROS.name)
        val payMethodRaw = doc.str("paymentMethod", SalePaymentMethod.PIX.name)
        return FinancialCost(
            id = localId,
            costNumber = doc.str("costNumber"),
            category = CostCategory.entries.firstOrNull { it.name == catRaw } ?: CostCategory.OUTROS,
            description = doc.str("description"),
            amount = doc.dbl("amount"),
            costDate = doc.lng("costDate", System.currentTimeMillis()),
            supplierOrProvider = doc.str("supplierOrProvider"),
            paymentMethod = SalePaymentMethod.entries.firstOrNull { it.name == payMethodRaw } ?: SalePaymentMethod.PIX,
            linkedSaleId = doc.optLng("linkedSaleId"),
            linkedSaleNumber = doc.str("linkedSaleNumber"),
            linkedSaleTitle = doc.str("linkedSaleTitle"),
            linkedSaleClientName = doc.str("linkedSaleClientName"),
            notes = doc.str("notes"),
            createdAt = doc.lng("costCreatedAt", System.currentTimeMillis())
        )
    }

    // ==================== WORKSPACE / USER / REQUEST ====================
    fun snapshotToWorkspace(doc: DocumentSnapshot): WorkspaceInfo? {
        if (!doc.exists()) return null
        val membersRaw = doc.mapList("membersInfo").mapNotNull { m ->
            val uid = mapStr(m, "uid")
            if (uid.isBlank()) null
            else WorkspaceMemberInfo(
                uid = uid,
                name = mapStr(m, "name", "Integrante"),
                email = mapStr(m, "email"),
                role = TeamRole.fromRaw(mapStr(m, "role", "MEMBER"))
            )
        }
        return WorkspaceInfo(
            workspaceId = doc.id,
            name = doc.str("name", "Belotto Informática"),
            ownerUid = doc.str("ownerUid"),
            inviteCode = doc.str("inviteCode"),
            memberUids = doc.strList("memberUids"),
            adminUids = doc.strList("adminUids"),
            membersInfo = membersRaw
        )
    }

    fun snapshotToJoinRequest(doc: DocumentSnapshot): WorkspaceJoinRequest? {
        if (!doc.exists()) return null
        val requesterUid = doc.str("requesterUid").ifBlank { doc.id }
        return WorkspaceJoinRequest(
            requesterUid = requesterUid,
            email = doc.str("email"),
            displayName = doc.str("displayName"),
            inviteCode = doc.str("inviteCode"),
            status = doc.str("status", "PENDING"),
            adminUids = doc.strList("adminUids")
        )
    }
}
