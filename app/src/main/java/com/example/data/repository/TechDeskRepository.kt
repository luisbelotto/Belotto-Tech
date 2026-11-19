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

class TechDeskRepository(private val context: Context) {
    private val dataFile = File(context.filesDir, "techdesk_database.json")

    private val _tickets = MutableStateFlow<List<Ticket>>(emptyList())
    val tickets: StateFlow<List<Ticket>> = _tickets.asStateFlow()

    private val _clients = MutableStateFlow<List<Client>>(emptyList())
    val clients: StateFlow<List<Client>> = _clients.asStateFlow()

    private val _quotes = MutableStateFlow<List<Quote>>(emptyList())
    val quotes: StateFlow<List<Quote>> = _quotes.asStateFlow()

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
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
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
                        quoteDiscount = obj.optDouble("quoteDiscount", 0.0)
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
                        convertedTicketNumber = obj.optString("convertedTicketNumber", "").takeIf { it.isNotBlank() }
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
                    logoFilePath = compObj.optString("logoFilePath", "").takeIf { it.isNotBlank() }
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
        val current = _tickets.value.toMutableList()
        val index = current.indexOfFirst { it.id == ticket.id }
        val saved = if (index >= 0) {
            current[index] = ticket
            ticket
        } else {
            val newId = if (current.isEmpty()) 1L else (current.maxOf { it.id } + 1)
            val finalTicketNumber = if (ticket.ticketNumber.isBlank()) {
                getNextTicketNumber()
            } else {
                ticket.ticketNumber
            }
            val newTicket = ticket.copy(id = newId, ticketNumber = finalTicketNumber)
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
            val newId = if (current.isEmpty()) 1L else (current.maxOf { it.id } + 1)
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
            val newId = if (current.isEmpty()) 1L else (current.maxOf { it.id } + 1)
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
}
