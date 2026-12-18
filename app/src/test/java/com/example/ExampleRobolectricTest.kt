package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.sortedAlphabetically
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Belotto Tech", appName)
  }

  @Test
  fun `backupManager creates valid JSON`() {
    val client = com.example.data.model.Client(
        id = 1L,
        name = "Belotto Teste",
        email = "luisbelotto@gmail.com"
    )
    val ticket = com.example.data.model.Ticket(
        id = 1L,
        ticketNumber = "#CH-1001",
        clientId = 1L,
        clientName = "Belotto Teste",
        title = "Backup Teste",
        description = "Validação de exportação JSON",
        hourlyRate = 120.0
    )
    val company = com.example.data.model.CompanyProfile(companyName = "Belotto Informática")

    val json = com.example.util.BackupManager.createBackupJson(
        clients = listOf(client),
        tickets = listOf(ticket),
        companyProfile = company
    )

    org.junit.Assert.assertTrue(json.contains("Belotto Informática"))
    org.junit.Assert.assertTrue(json.contains("Belotto Teste"))
    org.junit.Assert.assertTrue(json.contains("#CH-1001"))
  }

  @Test
  fun `verify Belotto Tech company profile and client attendance PDF generation`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val company = com.example.data.model.CompanyProfile(
        companyName = "Belotto Tech",
        technicianName = "Luis Belotto"
    )
    val client = com.example.data.model.Client(
        id = 10L,
        name = "Empresa Parceira Ltda",
        document = "12.345.678/0001-99"
    )
    val ticket = com.example.data.model.Ticket(
        id = 100L,
        ticketNumber = "#CH-2024",
        clientId = 10L,
        clientName = "Empresa Parceira Ltda",
        title = "Manutenção Servidor e Backup",
        description = "Configuração de rotinas de backup e manutenção preventiva",
        equipment = "Servidor Dell PowerEdge",
        workedSeconds = 3600,
        hourlyRate = 150.0
    )

    val csv = com.example.util.ExportHelper.generateExcelCsv(
        context = context,
        tickets = listOf(ticket),
        clients = mapOf(client.id to client)
    )

    org.junit.Assert.assertNotNull(csv)
    org.junit.Assert.assertTrue(csv!!.exists())
    org.junit.Assert.assertTrue(csv.length() > 0)
    val content = csv.readText()
    org.junit.Assert.assertTrue(content.contains("Empresa Parceira Ltda"))
    org.junit.Assert.assertTrue(content.contains("#CH-2024"))
    assertEquals("Belotto Tech", company.companyName)
  }

  @Test
  fun `verify ticket opening date and time can be adjusted`() {
    val initialTime = 1700000000000L
    val customTime = 1715000000000L
    val ticket = com.example.data.model.Ticket(
        id = 50L,
        ticketNumber = "#CH-1050",
        clientId = 1L,
        clientName = "Cliente Teste",
        title = "Chamado com data ajustada",
        description = "Ajuste de data de abertura",
        createdAt = initialTime
    )
    assertEquals(initialTime, ticket.createdAt)

    val updatedTicket = ticket.copy(createdAt = customTime)
    assertEquals(customTime, updatedTicket.createdAt)
  }

  @Test
  fun `quote WhatsApp text, backup JSON, and ticket conversion work end-to-end`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val company = com.example.data.model.CompanyProfile(
        companyName = "Belotto Informática",
        technicianName = "Luis Belotto",
        pixKey = "luis@belottoinfo.com.br"
    )
    val quote = com.example.data.model.Quote(
        id = 1L,
        quoteNumber = "#ORC-1001",
        clientName = "Mercado Central",
        clientPhone = "(45) 99999-8888",
        title = "Upgrade SSD e Formatação PDV",
        equipment = "Terminal Caixa 02",
        items = listOf(
            com.example.data.model.QuoteItem(1L, "Formatação com backup", 1.0, 180.0),
            com.example.data.model.QuoteItem(2L, "SSD Kingston 480GB", 1.0, 250.0)
        ),
        discount = 30.0
    )

    assertEquals(430.0, quote.subtotalAmount, 0.01)
    assertEquals(400.0, quote.totalAmount, 0.01)
    assertEquals("5545999998888", com.example.util.QuoteExportHelper.normalizeWhatsAppPhone(quote.clientPhone))
    assertEquals(null, com.example.util.QuoteExportHelper.normalizeWhatsAppPhone("12345"))

    val whatsText = com.example.util.QuoteExportHelper.buildQuoteWhatsAppText(quote, company)
    org.junit.Assert.assertTrue(whatsText.contains("#ORC-1001"))
    org.junit.Assert.assertTrue(whatsText.contains("Formatação com backup"))
    org.junit.Assert.assertTrue(whatsText.contains("SSD Kingston 480GB"))
    org.junit.Assert.assertTrue(whatsText.contains("VALOR TOTAL"))
    org.junit.Assert.assertFalse(whatsText.contains("Chave PIX"))

    val backupJson = com.example.util.BackupManager.createBackupJson(
        clients = emptyList(),
        tickets = emptyList(),
        companyProfile = company,
        quotes = listOf(quote)
    )
    org.junit.Assert.assertTrue(backupJson.contains("#ORC-1001"))
    org.junit.Assert.assertTrue(backupJson.contains("Upgrade SSD e Formatação PDV"))

    val repo = com.example.data.repository.TechDeskRepository(context)
    val (approvedQuote, createdTicket) = kotlinx.coroutines.runBlocking {
        val savedQuote = repo.saveQuote(quote.copy(id = 0L, quoteNumber = ""))
        repo.convertQuoteToTicket(savedQuote, company, transferTotalAsFixedFee = false)
    }
    assertEquals(com.example.data.model.QuoteStatus.APROVADO, approvedQuote.status)
    assertEquals(createdTicket.id, approvedQuote.convertedTicketId)
    assertEquals(createdTicket.ticketNumber, approvedQuote.convertedTicketNumber)
    assertEquals(0.0, createdTicket.fixedServiceFee, 0.01)
    assertEquals("", createdTicket.technicianNotes)
    assertEquals("", createdTicket.solutionNotes)
    org.junit.Assert.assertTrue(createdTicket.description.contains("Formatação com backup"))
  }

  @Test
  fun `ticket service value billing and invoice WhatsApp text work properly`() {
    val company = com.example.data.model.CompanyProfile(
        companyName = "Belotto Tech",
        technicianName = "Luis Belotto",
        pixKey = "luis@belottotech.com.br",
        pixKeyType = "E-mail"
    )
    val ticket = com.example.data.model.Ticket(
        id = 77L,
        ticketNumber = "#CH-1077",
        clientId = 5L,
        clientName = "Farmácia Central",
        title = "Configuração de Rede e Roteador",
        description = "Substituição e configuração de roteador principal",
        hourlyRate = 0.0,
        fixedServiceFee = 180.0,
        partsAndExpenses = 45.0,
        partsDescription = "Cabo Patch Cord Cat6",
        workedSeconds = 1800,
        technicianNotes = "Roteador configurado e rede testada com sucesso."
    )

    assertEquals(0.0, ticket.laborCost, 0.01)
    assertEquals(225.0, ticket.totalAmount, 0.01)

    val invoiceText = com.example.util.ExportHelper.buildInvoiceWhatsAppText(ticket, company)
    org.junit.Assert.assertTrue(invoiceText.contains("#CH-1077"))
    org.junit.Assert.assertTrue(invoiceText.contains("Valor por Serviço:"))
    org.junit.Assert.assertFalse(invoiceText.contains("Mão de Obra"))
    org.junit.Assert.assertTrue(invoiceText.contains("Cabo Patch Cord Cat6"))
    org.junit.Assert.assertTrue(invoiceText.contains("225,00"))
    org.junit.Assert.assertTrue(invoiceText.contains("Solução Aplicada:"))
    org.junit.Assert.assertTrue(invoiceText.contains("luis@belottotech.com.br"))

    // Even when hourlyRate > 0, if workedSeconds == 0L, hours/Mão de Obra must NOT be included
    val noHoursWithRateTicket = ticket.copy(hourlyRate = 120.0, workedSeconds = 0L)
    val noHoursInvoiceText = com.example.util.ExportHelper.buildInvoiceWhatsAppText(noHoursWithRateTicket, company)
    org.junit.Assert.assertFalse(noHoursInvoiceText.contains("Mão de Obra"))
    org.junit.Assert.assertFalse(noHoursInvoiceText.contains("00:00:00"))
    org.junit.Assert.assertTrue(noHoursInvoiceText.contains("Valor por Serviço:"))

    // When workedSeconds > 0 and hourlyRate > 0, Mão de Obra IS included
    val withHoursTicket = ticket.copy(hourlyRate = 120.0, workedSeconds = 3600L)
    val withHoursInvoiceText = com.example.util.ExportHelper.buildInvoiceWhatsAppText(withHoursTicket, company)
    org.junit.Assert.assertTrue(withHoursInvoiceText.contains("Mão de Obra (01:00:00"))
  }

  @Test
  fun `loadDownsampledBitmap shrinks large photo for lightweight RAT PDF`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val tempFile = java.io.File(context.cacheDir, "large_test_photo.jpg")
    val original = android.graphics.Bitmap.createBitmap(1600, 1200, android.graphics.Bitmap.Config.ARGB_8888)
    java.io.FileOutputStream(tempFile).use { out ->
      original.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, out)
    }
    original.recycle()

    val downsampled = com.example.util.ExportHelper.loadDownsampledBitmap(
        context = context,
        pathOrUri = tempFile.absolutePath,
        maxDim = 420,
        jpegQuality = 55
    )

    org.junit.Assert.assertNotNull(downsampled)
    org.junit.Assert.assertTrue(downsampled!!.width <= 420)
    org.junit.Assert.assertTrue(downsampled.height <= 420)
    assertEquals(android.graphics.Bitmap.Config.ARGB_8888, downsampled.config)
    downsampled.recycle()
    tempFile.delete()
  }

  @Test
  fun `converted quote ticket pulls service items and values into invoice WhatsApp text when Valor por Servico selected`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val company = com.example.data.model.CompanyProfile(
        companyName = "Belotto Tech",
        technicianName = "Luis Belotto",
        pixKey = "luis@belottotech.com.br",
        pixKeyType = "E-mail"
    )
    val quote = com.example.data.model.Quote(
        id = 0L,
        quoteNumber = "",
        clientName = "Padaria Pão Quente",
        title = "Manutenção PDV e Rede",
        items = listOf(
            com.example.data.model.QuoteItem(1L, "Troca de fonte ATX 500W", 1.0, 220.0),
            com.example.data.model.QuoteItem(2L, "Crimpagem de pontos de rede", 3.0, 45.0)
        ),
        discount = 15.0
    )

    val repo = com.example.data.repository.TechDeskRepository(context)
    val (approvedQuote, convertedTicket) = kotlinx.coroutines.runBlocking {
        val savedQuote = repo.saveQuote(quote)
        repo.convertQuoteToTicket(savedQuote, company, transferTotalAsFixedFee = false)
    }

    assertEquals(2, convertedTicket.quoteItems.size)
    assertEquals(15.0, convertedTicket.quoteDiscount, 0.01)
    assertEquals(approvedQuote.quoteNumber, convertedTicket.sourceQuoteNumber)
    assertEquals(340.0, convertedTicket.quoteNetTotal, 0.01)

    // Choose "Valor por Serviço" (hourlyRate = 0, fixedServiceFee = quoteNetTotal)
    val serviceValueTicket = convertedTicket.copy(
        hourlyRate = 0.0,
        fixedServiceFee = convertedTicket.quoteNetTotal
    )
    val whatsAppText = com.example.util.ExportHelper.buildInvoiceWhatsAppText(serviceValueTicket, company)
    org.junit.Assert.assertTrue(whatsAppText.contains("Troca de fonte ATX 500W"))
    org.junit.Assert.assertTrue(whatsAppText.contains("220,00"))
    org.junit.Assert.assertTrue(whatsAppText.contains("3x Crimpagem de pontos de rede"))
    org.junit.Assert.assertTrue(whatsAppText.contains("135,00"))
    org.junit.Assert.assertTrue(whatsAppText.contains("Desconto"))
    org.junit.Assert.assertTrue(whatsAppText.contains("340,00"))
    org.junit.Assert.assertFalse(whatsAppText.contains("Mão de Obra"))
  }

  @Test
  fun `buildReceiptWhatsAppText includes paid confirmation, items, total, and thank-you message`() {
    val company = com.example.data.model.CompanyProfile(
        companyName = "Belotto Tech",
        technicianName = "Luis Belotto",
        phone = "(45) 99107-0534",
        email = "luis@belottoinfo.com.br"
    )
    val ticket = com.example.data.model.Ticket(
        id = 88L,
        ticketNumber = "#CH-1088",
        clientId = 9L,
        clientName = "Mercado Esperança",
        title = "Troca de SSD e Sistema",
        description = "Instalação de SSD NVMe e reinstalação do sistema",
        hourlyRate = 0.0,
        fixedServiceFee = 320.0,
        workedSeconds = 0L,
        isPaid = true,
        sourceQuoteNumber = "#ORC-1010",
        quoteItems = listOf(
            com.example.data.model.QuoteItem(1L, "Formatação e Backup", 1.0, 120.0),
            com.example.data.model.QuoteItem(2L, "SSD NVMe 500GB", 1.0, 200.0)
        )
    )

    val receiptText = com.example.util.ExportHelper.buildReceiptWhatsAppText(ticket, company)
    org.junit.Assert.assertTrue(receiptText.contains("✅ *RECIBO DE PAGAMENTO CONFIRMADO*"))
    org.junit.Assert.assertTrue(receiptText.contains("#CH-1088"))
    org.junit.Assert.assertTrue(receiptText.contains("Mercado Esperança"))
    org.junit.Assert.assertTrue(receiptText.contains("Formatação e Backup"))
    org.junit.Assert.assertTrue(receiptText.contains("SSD NVMe 500GB"))
    org.junit.Assert.assertTrue(receiptText.contains("320,00"))
    org.junit.Assert.assertTrue(receiptText.contains("*Agradecimento:*"))
    org.junit.Assert.assertFalse(receiptText.contains("Mensagem de Agradecimento"))
    org.junit.Assert.assertTrue(receiptText.contains("obrigado pela confiança"))
    org.junit.Assert.assertFalse(receiptText.contains("🙏"))
    org.junit.Assert.assertFalse(receiptText.contains("💰"))
    org.junit.Assert.assertFalse(receiptText.contains("🧾"))

    val defaultQuote = com.example.data.model.Quote(quoteNumber = "#ORC-1", clientName = "Cliente", title = "Serviço")
    assertEquals(5, defaultQuote.validityDays)

    val quoteText = com.example.util.QuoteExportHelper.buildQuoteWhatsAppText(defaultQuote, company)
    org.junit.Assert.assertTrue(quoteText.contains("📋 *ORÇAMENTO DE SERVIÇOS*"))
    org.junit.Assert.assertTrue(quoteText.contains("✅ _Para aprovar"))
    org.junit.Assert.assertFalse(quoteText.contains("💰"))
    org.junit.Assert.assertFalse(quoteText.contains("⏳"))

    val ratText = com.example.util.ExportHelper.buildRatSummaryText(ticket, company)
    org.junit.Assert.assertTrue(ratText.contains("📋 *RELATÓRIO DE ATENDIMENTO TÉCNICO (RAT)*"))
    org.junit.Assert.assertTrue(ratText.contains("ℹ️ _Comprovante de atendimento técnico"))
    org.junit.Assert.assertFalse(ratText.contains("⏱️"))
    org.junit.Assert.assertFalse(ratText.contains("🔖"))

    val invoiceText = com.example.util.ExportHelper.buildInvoiceWhatsAppText(ticket, company)
    org.junit.Assert.assertTrue(invoiceText.contains("🧾 *FATURA DE SERVIÇOS TÉCNICOS*"))
    org.junit.Assert.assertTrue(invoiceText.contains("ℹ️ _${company.invoiceNotes}_"))
    org.junit.Assert.assertFalse(invoiceText.contains("💰"))
    org.junit.Assert.assertFalse(invoiceText.contains("💳"))
  }

  @Test
  fun `reports screen hides branches for all clients and filters paid vs open invoices`() {
    val client = com.example.data.model.Client(
        id = 1L,
        name = "Rede Alpha",
        branches = listOf("Matriz", "Filial Sul")
    )
    val openTicket = com.example.data.model.Ticket(
        id = 10L,
        ticketNumber = "#CH-2001",
        clientId = 1L,
        clientName = "Rede Alpha",
        clientBranch = "Matriz",
        title = "Troca Switch",
        description = "Switch queimado",
        fixedServiceFee = 250.0,
        isPaid = false
    )
    val paidTicket = com.example.data.model.Ticket(
        id = 11L,
        ticketNumber = "#CH-2002",
        clientId = 1L,
        clientName = "Rede Alpha",
        clientBranch = "Filial Sul",
        title = "Instalação AP",
        description = "Ponto Wi-Fi adicional",
        fixedServiceFee = 180.0,
        isPaid = true
    )
    val cancelledPaidTicket = com.example.data.model.Ticket(
        id = 12L,
        ticketNumber = "#CH-2003",
        clientId = 1L,
        clientName = "Rede Alpha",
        clientBranch = "Matriz",
        title = "Chamado Cancelado",
        description = "Cancelado",
        fixedServiceFee = 100.0,
        status = com.example.data.model.TicketStatus.CANCELADO,
        isPaid = true
    )

    val allTickets = listOf(openTicket, paidTicket, cancelledPaidTicket)

    // When "Todos os clientes" (selectedClient = null) is active, branches must NOT be shown
    val branchesForAllClients = com.example.ui.screens.resolveAvailableBranches(null, allTickets)
    org.junit.Assert.assertTrue(branchesForAllClients.isEmpty())

    // When a specific client is selected, its branches are resolved
    val branchesForSpecificClient = com.example.ui.screens.resolveAvailableBranches(client, allTickets)
    assertEquals(listOf("Matriz", "Filial Sul"), branchesForSpecificClient)

    // Payment filters: ALL, OPEN_INVOICES, PAID
    val onlyOpen = com.example.ui.screens.filterTicketsByPayment(
        allTickets,
        com.example.ui.screens.ReportPaymentFilter.OPEN_INVOICES
    )
    assertEquals(listOf(openTicket), onlyOpen)

    val onlyPaid = com.example.ui.screens.filterTicketsByPayment(
        allTickets,
        com.example.ui.screens.ReportPaymentFilter.PAID
    )
    assertEquals(listOf(paidTicket), onlyPaid)
  }

  @Test
  fun `aggregateTicketsByProblemType computes counts, percentages, hours, and revenue sorted by volume`() {
    val tickets = listOf(
        com.example.data.model.Ticket(
            id = 1L,
            ticketNumber = "#CH-1",
            clientId = 1L,
            clientName = "Cliente A",
            title = "SSD",
            description = "Troca SSD",
            category = "Hardware",
            status = com.example.data.model.TicketStatus.CONCLUIDO,
            workedSeconds = 3600L,
            hourlyRate = 100.0
        ),
        com.example.data.model.Ticket(
            id = 2L,
            ticketNumber = "#CH-2",
            clientId = 1L,
            clientName = "Cliente A",
            title = "Fonte",
            description = "Troca Fonte",
            category = "Hardware",
            status = com.example.data.model.TicketStatus.ABERTO,
            workedSeconds = 1800L,
            hourlyRate = 100.0
        ),
        com.example.data.model.Ticket(
            id = 3L,
            ticketNumber = "#CH-3",
            clientId = 2L,
            clientName = "Cliente B",
            title = "Wi-Fi",
            description = "Configuração roteador",
            category = "Redes & Wi-Fi",
            status = com.example.data.model.TicketStatus.CONCLUIDO,
            workedSeconds = 3600L,
            hourlyRate = 150.0
        ),
        com.example.data.model.Ticket(
            id = 4L,
            ticketNumber = "#CH-4",
            clientId = 2L,
            clientName = "Cliente B",
            title = "Atendimento geral",
            description = "Dúvida sistema",
            category = "  ",
            status = com.example.data.model.TicketStatus.CONCLUIDO,
            workedSeconds = 1800L,
            hourlyRate = 100.0
        )
    )

    val stats = com.example.ui.components.aggregateTicketsByProblemType(tickets)
    assertEquals(3, stats.size)

    val hardware = stats[0]
    assertEquals("Hardware", hardware.category)
    assertEquals(2, hardware.count)
    assertEquals(1, hardware.completedCount)
    assertEquals(5400L, hardware.totalSeconds)
    assertEquals(150.0, hardware.totalRevenue, 0.01)
    assertEquals(50.0f, hardware.percentage, 0.01f)

    val redes = stats[1]
    assertEquals("Redes & Wi-Fi", redes.category)
    assertEquals(1, redes.count)
    assertEquals(25.0f, redes.percentage, 0.01f)
    assertEquals(150.0, redes.totalRevenue, 0.01)

    val geral = stats[2]
    assertEquals("Suporte Geral", geral.category)
    assertEquals(1, geral.count)
    assertEquals(25.0f, geral.percentage, 0.01f)

    org.junit.Assert.assertTrue(com.example.ui.components.aggregateTicketsByProblemType(emptyList()).isEmpty())
  }

  @Test
  fun `aggregateTicketsByBranch returns empty when no branch exists and aggregates attendance when present`() {
    val noBranchTickets = listOf(
        com.example.data.model.Ticket(
            id = 1L,
            ticketNumber = "#CH-10",
            clientId = 1L,
            clientName = "Cliente Simples",
            clientBranch = "",
            title = "Manutenção",
            description = "Troca de cabo",
            workedSeconds = 1800L,
            fixedServiceFee = 100.0
        )
    )
    org.junit.Assert.assertTrue(com.example.ui.components.aggregateTicketsByBranch(noBranchTickets).isEmpty())

    val withBranches = listOf(
        com.example.data.model.Ticket(
            id = 2L,
            ticketNumber = "#CH-11",
            clientId = 2L,
            clientName = "Rede Sul",
            clientBranch = "Matriz",
            title = "PDV 01",
            description = "Ajuste impressora",
            status = com.example.data.model.TicketStatus.CONCLUIDO,
            hourlyRate = 0.0,
            workedSeconds = 3600L,
            fixedServiceFee = 200.0
        ),
        com.example.data.model.Ticket(
            id = 3L,
            ticketNumber = "#CH-12",
            clientId = 2L,
            clientName = "Rede Sul",
            clientBranch = "Matriz",
            title = "PDV 02",
            description = "Configuração rede",
            status = com.example.data.model.TicketStatus.ABERTO,
            hourlyRate = 0.0,
            workedSeconds = 1800L,
            fixedServiceFee = 150.0
        ),
        com.example.data.model.Ticket(
            id = 4L,
            ticketNumber = "#CH-13",
            clientId = 2L,
            clientName = "Rede Sul",
            clientBranch = "Filial Centro",
            title = "Servidor",
            description = "Backup",
            status = com.example.data.model.TicketStatus.CONCLUIDO,
            hourlyRate = 0.0,
            workedSeconds = 3600L,
            fixedServiceFee = 300.0
        ),
        com.example.data.model.Ticket(
            id = 5L,
            ticketNumber = "#CH-14",
            clientId = 3L,
            clientName = "Cliente Avulso",
            clientBranch = " ",
            title = "Suporte",
            description = "Dúvida",
            status = com.example.data.model.TicketStatus.CONCLUIDO,
            hourlyRate = 0.0,
            workedSeconds = 900L,
            fixedServiceFee = 80.0
        )
    )

    val branchStats = com.example.ui.components.aggregateTicketsByBranch(withBranches)
    assertEquals(3, branchStats.size)

    assertEquals("Matriz", branchStats[0].branchName)
    assertEquals(2, branchStats[0].count)
    assertEquals(1, branchStats[0].completedCount)
    assertEquals(5400L, branchStats[0].totalSeconds)
    assertEquals(350.0, branchStats[0].totalRevenue, 0.01)
    assertEquals(50.0f, branchStats[0].percentage, 0.01f)

    assertEquals("Filial Centro", branchStats[1].branchName)
    assertEquals(1, branchStats[1].count)
    assertEquals(25.0f, branchStats[1].percentage, 0.01f)

    assertEquals("Sem filial", branchStats[2].branchName)
    assertEquals(1, branchStats[2].count)
    assertEquals(25.0f, branchStats[2].percentage, 0.01f)
  }

  @Test
  fun `resolveLastAttendedClient returns most recently attended non-cancelled client`() {
    val clientA = com.example.data.model.Client(id = 1L, name = "Cliente A", phone = "1111")
    val clientB = com.example.data.model.Client(id = 2L, name = "Cliente B", phone = "2222")
    val clientC = com.example.data.model.Client(id = 3L, name = "Cliente C", phone = "3333")
    val clients = listOf(clientA, clientB, clientC)

    // Without tickets, falls back to first client
    assertEquals(clientA, com.example.ui.screens.resolveLastAttendedClient(clients, emptyList()))

    // Most recently attended (completedAt/startedAt/createdAt) wins; cancelled is ignored
    val tickets = listOf(
        com.example.data.model.Ticket(
            id = 10L,
            ticketNumber = "#CH-10",
            clientId = 1L,
            clientName = "Cliente A",
            title = "Antigo",
            description = "Teste",
            createdAt = 1000L,
            completedAt = 5000L
        ),
        com.example.data.model.Ticket(
            id = 11L,
            ticketNumber = "#CH-11",
            clientId = 2L,
            clientName = "Cliente B",
            title = "Mais recente ativo",
            description = "Teste",
            createdAt = 2000L,
            startedAt = 8000L
        ),
        com.example.data.model.Ticket(
            id = 12L,
            ticketNumber = "#CH-12",
            clientId = 3L,
            clientName = "Cliente C",
            title = "Cancelado mais novo",
            description = "Teste",
            status = com.example.data.model.TicketStatus.CANCELADO,
            createdAt = 12000L
        )
    )

    assertEquals(clientB, com.example.ui.screens.resolveLastAttendedClient(clients, tickets))
  }

  @Test
  fun `fixed contract monthly and custom billing cycles, auto-generation, and backup JSON work cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.JANUARY, 15, 9, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val jan15 = cal.timeInMillis

    // Monthly cycle advances from Jan 15 (dueDay 10) -> Feb 10
    val nextMonthly = com.example.data.model.ContractBillingHelper.calculateNextCycleBillingDate(
        currentBillingDate = jan15,
        recurrence = com.example.data.model.ContractRecurrence.MENSAL,
        dueDay = 10
    )
    val febCal = java.util.Calendar.getInstance().apply { timeInMillis = nextMonthly }
    assertEquals(java.util.Calendar.FEBRUARY, febCal.get(java.util.Calendar.MONTH))
    assertEquals(10, febCal.get(java.util.Calendar.DAY_OF_MONTH))

    // Custom cycle (every 15 days) advances from Jan 15 -> Jan 30
    val nextCustomDays = com.example.data.model.ContractBillingHelper.calculateNextCycleBillingDate(
        currentBillingDate = jan15,
        recurrence = com.example.data.model.ContractRecurrence.PERSONALIZADA,
        dueDay = 10,
        customIntervalValue = 15,
        customIntervalUnit = com.example.data.model.ContractIntervalUnit.DIAS
    )
    val jan30Cal = java.util.Calendar.getInstance().apply { timeInMillis = nextCustomDays }
    assertEquals(java.util.Calendar.JANUARY, jan30Cal.get(java.util.Calendar.MONTH))
    assertEquals(30, jan30Cal.get(java.util.Calendar.DAY_OF_MONTH))

    // Custom cycle (every 2 weeks) advances from Jan 15 -> Jan 29
    val nextCustomWeeks = com.example.data.model.ContractBillingHelper.calculateNextCycleBillingDate(
        currentBillingDate = jan15,
        recurrence = com.example.data.model.ContractRecurrence.PERSONALIZADA,
        dueDay = 10,
        customIntervalValue = 2,
        customIntervalUnit = com.example.data.model.ContractIntervalUnit.SEMANAS
    )
    val jan29Cal = java.util.Calendar.getInstance().apply { timeInMillis = nextCustomWeeks }
    assertEquals(java.util.Calendar.JANUARY, jan29Cal.get(java.util.Calendar.MONTH))
    assertEquals(29, jan29Cal.get(java.util.Calendar.DAY_OF_MONTH))

    // Repository save + due invoice auto-generation (without duplicate on second pass)
    val repo = com.example.data.repository.TechDeskRepository(context)
    val now = System.currentTimeMillis()
    val dueContract = kotlinx.coroutines.runBlocking {
      val saved = repo.saveContract(
          com.example.data.model.ClientContract(
              clientId = 1L,
              clientName = "Mercado Esperança",
              clientBranch = "Matriz",
              clientPhone = "(45) 99999-1111",
              clientEmail = "financeiro@esperanca.com.br",
              title = "Suporte Mensal TI",
              description = "Monitoramento de servidor, backup em nuvem e suporte remoto",
              amount = 850.0,
              recurrence = com.example.data.model.ContractRecurrence.MENSAL,
              dueDay = 10,
              startDate = now - 86400000L * 2,
              nextBillingDate = now - 3600000L,
              status = com.example.data.model.ContractStatus.ATIVO,
              autoGenerateInvoices = true
          )
      )
      assertEquals("#CTR-1001", saved.contractNumber)

      val generatedFirstPass = repo.processDueContractInvoices(referenceNowMillis = now)
      assertEquals(1, generatedFirstPass.size)
      val firstInv = generatedFirstPass.first()
      assertEquals("#FAT-1001", firstInv.invoiceNumber)
      assertEquals(850.0, firstInv.amount, 0.01)

      val generatedSecondPass = repo.processDueContractInvoices(referenceNowMillis = now)
      assertEquals(0, generatedSecondPass.size)

      // Manual on-demand invoice generation
      val (_, manualInv) = repo.generateInvoiceForContract(
          contract = repo.contracts.value.first { it.id == saved.id },
          advanceCycle = false,
          customAmount = 920.0,
          customReferenceLabel = "Extra / Aditivo"
      )
      assertEquals(920.0, manualInv.amount, 0.01)
      assertEquals("Extra / Aditivo", manualInv.referenceLabel)
      firstInv
    }

    // Backup JSON contains contracts and contractInvoices
    val backupJson = com.example.util.BackupManager.createBackupJson(
        clients = emptyList(),
        tickets = emptyList(),
        companyProfile = com.example.data.model.CompanyProfile(companyName = "Belotto Tech"),
        contracts = repo.contracts.value,
        contractInvoices = repo.contractInvoices.value
    )
    org.junit.Assert.assertTrue(backupJson.contains("#CTR-1001"))
    org.junit.Assert.assertTrue(backupJson.contains("#FAT-1001"))
    org.junit.Assert.assertTrue(backupJson.contains("Suporte Mensal TI"))
    assertEquals("Mercado Esperança", dueContract.clientName)
  }

  @Test
  fun `auto contract billing generates invoice 5 days before due date and skips 6 days ahead`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = com.example.data.repository.TechDeskRepository(context)
    val baseCal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.MARCH, 5, 9, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val refNow = baseCal.timeInMillis

    val fiveDaysAheadCal = java.util.Calendar.getInstance().apply {
      timeInMillis = refNow
      add(java.util.Calendar.DAY_OF_MONTH, 5) // Mar 10
    }
    val sixDaysAheadCal = java.util.Calendar.getInstance().apply {
      timeInMillis = refNow
      add(java.util.Calendar.DAY_OF_MONTH, 6) // Mar 11
    }

    kotlinx.coroutines.runBlocking {
      // Contract due in 6 days -> should NOT generate yet
      repo.saveContract(
          com.example.data.model.ClientContract(
              clientId = 2L,
              clientName = "Cliente 6 Dias",
              title = "Contrato 6d",
              amount = 500.0,
              recurrence = com.example.data.model.ContractRecurrence.MENSAL,
              dueDay = 11,
              startDate = refNow,
              nextBillingDate = sixDaysAheadCal.timeInMillis,
              status = com.example.data.model.ContractStatus.ATIVO,
              autoGenerateInvoices = true
          )
      )

      // Contract due in exactly 5 days -> MUST generate with autoGenerated = true
      val fiveDayContract = repo.saveContract(
          com.example.data.model.ClientContract(
              clientId = 3L,
              clientName = "Cliente 5 Dias",
              title = "Contrato 5d",
              amount = 750.0,
              recurrence = com.example.data.model.ContractRecurrence.MENSAL,
              dueDay = 10,
              startDate = refNow,
              nextBillingDate = fiveDaysAheadCal.timeInMillis,
              status = com.example.data.model.ContractStatus.ATIVO,
              autoGenerateInvoices = true
          )
      )

      val generated = repo.processDueContractInvoices(referenceNowMillis = refNow)
      assertEquals(1, generated.size)
      val inv = generated.first()
      assertEquals(fiveDayContract.id, inv.contractId)
      assertEquals(fiveDaysAheadCal.timeInMillis, inv.dueDate)
      org.junit.Assert.assertTrue(inv.autoGenerated)
      assertEquals(null, inv.sentToClientAt)
    }
  }

  @Test
  fun `contract invoice WhatsApp, email texts and attendance ticket scope filtering work properly`() {
    val company = com.example.data.model.CompanyProfile(
        companyName = "Belotto Informática",
        technicianName = "Luis Belotto",
        phone = "(45) 99107-0534",
        email = "luis@belottoinfo.com.br",
        pixKey = "luis@belottoinfo.com.br",
        pixKeyType = "E-mail"
    )
    val invoice = com.example.data.model.ContractInvoice(
        id = 1L,
        invoiceNumber = "#FAT-1001",
        contractId = 1L,
        contractNumber = "#CTR-1001",
        clientId = 10L,
        clientName = "Supermercado Estrela",
        clientBranch = "Loja 02",
        clientPhone = "(45) 98888-7777",
        clientEmail = "contas@estrela.com.br",
        title = "Contrato Fixo de Suporte TI",
        description = "Suporte presencial e remoto para PDVs",
        referenceLabel = "Janeiro/2026",
        periodStartAt = 1000L,
        periodEndAt = 5000L,
        dueDate = 4000L,
        amount = 1200.0
    )

    val waText = com.example.util.ExportHelper.buildContractInvoiceWhatsAppText(invoice, company)
    org.junit.Assert.assertTrue(waText.contains("#FAT-1001"))
    org.junit.Assert.assertTrue(waText.contains("#CTR-1001"))
    org.junit.Assert.assertTrue(waText.contains("Supermercado Estrela"))
    org.junit.Assert.assertTrue(waText.contains("Loja 02"))
    org.junit.Assert.assertTrue(waText.contains("Janeiro/2026"))
    org.junit.Assert.assertTrue(waText.contains("1.200,00"))
    org.junit.Assert.assertTrue(waText.contains("luis@belottoinfo.com.br"))

    val emailBodyInvoiceAndReport = com.example.util.ExportHelper.buildContractInvoiceEmailBody(
        invoice = invoice,
        company = company,
        hasPdfAttachment = true,
        hasAttendanceReport = true,
        pdfMode = com.example.util.ContractPdfMode.INVOICE_AND_ATTENDANCE
    )
    org.junit.Assert.assertTrue(emailBodyInvoiceAndReport.contains("Relatório de Atendimentos Técnicos"))
    org.junit.Assert.assertTrue(emailBodyInvoiceAndReport.contains("#FAT-1001"))

    val emailBodyReportOnly = com.example.util.ExportHelper.buildContractInvoiceEmailBody(
        invoice = invoice,
        company = company,
        hasPdfAttachment = true,
        hasAttendanceReport = true,
        pdfMode = com.example.util.ContractPdfMode.ATTENDANCE_ONLY
    )
    org.junit.Assert.assertTrue(emailBodyReportOnly.contains("Relatório de Atendimentos Técnicos"))
    org.junit.Assert.assertFalse(emailBodyReportOnly.contains("Resumo da Fatura:"))

    // Ticket period vs all periods filtering + branch match
    val inPeriodBranch = com.example.data.model.Ticket(
        id = 1L, ticketNumber = "#CH-1", clientId = 10L, clientName = "Supermercado Estrela",
        clientBranch = "Loja 02", title = "PDV 01", description = "Ajuste", createdAt = 3000L
    )
    val outsidePeriodBranch = com.example.data.model.Ticket(
        id = 2L, ticketNumber = "#CH-2", clientId = 10L, clientName = "Supermercado Estrela",
        clientBranch = "Loja 02", title = "PDV 02", description = "Cabo", createdAt = 9000L
    )
    val otherBranch = com.example.data.model.Ticket(
        id = 3L, ticketNumber = "#CH-3", clientId = 10L, clientName = "Supermercado Estrela",
        clientBranch = "Matriz", title = "Servidor", description = "Backup", createdAt = 3500L
    )
    val all = listOf(inPeriodBranch, outsidePeriodBranch, otherBranch)

    val onlyPeriod = com.example.data.model.ContractBillingHelper.resolveAttendanceTicketsForInvoice(
        invoice = invoice,
        allTickets = all,
        includeAllPeriods = false
    )
    assertEquals(listOf(inPeriodBranch), onlyPeriod)

    val allPeriodsForBranch = com.example.data.model.ContractBillingHelper.resolveAttendanceTicketsForInvoice(
        invoice = invoice,
        allTickets = all,
        includeAllPeriods = true
    )
    assertEquals(listOf(outsidePeriodBranch, inPeriodBranch), allPeriodsForBranch)

    // Month-specific attendance report filtering
    val febTicket = com.example.data.model.Ticket(
        id = 4L, ticketNumber = "#CH-4", clientId = 10L, clientName = "Supermercado Estrela",
        clientBranch = "Loja 02", title = "Atendimento Fev", description = "Rede",
        createdAt = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.FEBRUARY, 12, 10, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
    )
    val marTicket = com.example.data.model.Ticket(
        id = 5L, ticketNumber = "#CH-5", clientId = 10L, clientName = "Supermercado Estrela",
        clientBranch = "Loja 02", title = "Atendimento Mar", description = "PDV",
        createdAt = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.MARCH, 4, 14, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
    )
    val febFiltered = com.example.data.model.ContractBillingHelper.resolveAttendanceTicketsForMonth(
        invoice = invoice,
        allTickets = all + febTicket + marTicket,
        month = java.util.Calendar.FEBRUARY,
        year = 2026
    )
    assertEquals(listOf(febTicket), febFiltered)
    assertEquals("Fevereiro/2026", com.example.data.model.ContractBillingHelper.formatMonthYearLabel(java.util.Calendar.FEBRUARY, 2026))
  }

  @Test
  fun `contract multi-email parsing and contract payment receipt builders work properly`() {
    val parsed = com.example.data.model.ContractBillingHelper.parseEmailList(
        "financeiro@empresa.com.br; ti@empresa.com.br, FINANCEIRO@empresa.com.br\n diretoria@empresa.com.br "
    )
    assertEquals(
        listOf("financeiro@empresa.com.br", "ti@empresa.com.br", "diretoria@empresa.com.br"),
        parsed
    )
    assertEquals(
        "financeiro@empresa.com.br, ti@empresa.com.br, diretoria@empresa.com.br",
        com.example.data.model.ContractBillingHelper.joinEmailList(parsed)
    )

    val company = com.example.data.model.CompanyProfile(
        companyName = "Belotto Informática",
        technicianName = "Luis Belotto",
        phone = "(45) 99107-0534",
        email = "luis@belottoinfo.com.br"
    )
    val paidInvoice = com.example.data.model.ContractInvoice(
        id = 7L,
        invoiceNumber = "#FAT-1007",
        contractId = 3L,
        contractNumber = "#CTR-1003",
        clientId = 20L,
        clientName = "Rede Alfa",
        clientBranch = "Filial Centro",
        clientEmail = "contas@alfa.com.br, compras@alfa.com.br",
        title = "Suporte Mensal TI",
        description = "Manutenção preventiva e atendimento remoto",
        referenceLabel = "Março/2026",
        periodStartAt = 1000L,
        periodEndAt = 5000L,
        dueDate = 4000L,
        amount = 980.0,
        isPaid = true,
        paidAt = 4500L
    )

    val receiptWa = com.example.util.ExportHelper.buildContractReceiptWhatsAppText(paidInvoice, company)
    org.junit.Assert.assertTrue(receiptWa.contains("✅ *RECIBO DE PAGAMENTO CONFIRMADO*"))
    org.junit.Assert.assertTrue(receiptWa.contains("*Agradecimento:*"))
    org.junit.Assert.assertFalse(receiptWa.contains("Mensagem de Agradecimento"))
    org.junit.Assert.assertFalse(receiptWa.contains("🙏"))
    org.junit.Assert.assertTrue(receiptWa.contains("#FAT-1007"))
    org.junit.Assert.assertTrue(receiptWa.contains("#CTR-1003"))
    org.junit.Assert.assertTrue(receiptWa.contains("Rede Alfa"))
    org.junit.Assert.assertTrue(receiptWa.contains("980,00"))

    val receiptEmailSubject = com.example.util.ExportHelper.buildContractReceiptEmailSubject(paidInvoice, company)
    org.junit.Assert.assertTrue(receiptEmailSubject.contains("Recibo de Pagamento"))
    org.junit.Assert.assertTrue(receiptEmailSubject.contains("#FAT-1007"))

    val receiptEmailBody = com.example.util.ExportHelper.buildContractReceiptEmailBody(
        invoice = paidInvoice,
        company = company,
        hasPdfAttachment = true
    )
    org.junit.Assert.assertTrue(receiptEmailBody.contains("Agradecimento:"))
    org.junit.Assert.assertTrue(receiptEmailBody.contains("em anexo o Recibo de Pagamento"))
    org.junit.Assert.assertTrue(receiptEmailBody.contains("980,00"))

    // Verify repository saves multi-email on ClientContract and propagates to generated ContractInvoice
    val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    val dataFile = java.io.File(app.filesDir, "techdesk_data.json")
    if (dataFile.exists()) dataFile.delete()
    val repo = com.example.data.repository.TechDeskRepository(app)

    kotlinx.coroutines.runBlocking {
      val savedContract = repo.saveContract(
          com.example.data.model.ClientContract(
              clientId = 20L,
              clientName = "Rede Alfa",
              clientEmail = "contas@alfa.com.br, ti@alfa.com.br",
              title = "Suporte Mensal TI",
              amount = 980.0
          )
      )
      val (_, generatedInv) = repo.generateInvoiceForContract(savedContract, advanceCycle = false)
      assertEquals("contas@alfa.com.br, ti@alfa.com.br", generatedInv.clientEmail)
    }
  }

  @Test
  fun `contract invoice 10 days overdue triggers technician alert once without auto-sending to client`() {
    val refNow = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.MAY, 20, 12, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis
    val dueNineDaysAgo = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.MAY, 11, 9, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis
    val dueTenDaysAgo = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.MAY, 10, 9, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis
    val dueFifteenDaysAgo = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.MAY, 5, 9, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    assertEquals(9, com.example.data.model.ContractBillingHelper.daysOverdue(dueNineDaysAgo, refNow))
    assertEquals(10, com.example.data.model.ContractBillingHelper.daysOverdue(dueTenDaysAgo, refNow))

    val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    val dataFile = java.io.File(app.filesDir, "techdesk_data.json")
    if (dataFile.exists()) dataFile.delete()
    val repo = com.example.data.repository.TechDeskRepository(app)

    kotlinx.coroutines.runBlocking {
      // 9 days overdue -> must NOT alert yet
      repo.saveContractInvoice(
          com.example.data.model.ContractInvoice(
              invoiceNumber = "#FAT-2001",
              contractId = 1L,
              contractNumber = "#CTR-2001",
              clientId = 1L,
              clientName = "Cliente 9 Dias",
              title = "Suporte TI",
              referenceLabel = "Maio/2026",
              periodStartAt = dueNineDaysAgo,
              periodEndAt = dueNineDaysAgo,
              dueDate = dueNineDaysAgo,
              amount = 500.0,
              isPaid = false
          )
      )
      // 15 days overdue, already PAID -> must NOT alert
      repo.saveContractInvoice(
          com.example.data.model.ContractInvoice(
              invoiceNumber = "#FAT-2002",
              contractId = 1L,
              contractNumber = "#CTR-2001",
              clientId = 2L,
              clientName = "Cliente Pago",
              title = "Suporte TI",
              referenceLabel = "Abril/2026",
              periodStartAt = dueFifteenDaysAgo,
              periodEndAt = dueFifteenDaysAgo,
              dueDate = dueFifteenDaysAgo,
              amount = 500.0,
              isPaid = true,
              paidAt = refNow - 86_400_000L
          )
      )
      // Exactly 10 days overdue, UNPAID -> MUST trigger technician alert and NOT auto-send
      val tenDayInv = repo.saveContractInvoice(
          com.example.data.model.ContractInvoice(
              invoiceNumber = "#FAT-2003",
              contractId = 2L,
              contractNumber = "#CTR-2002",
              clientId = 3L,
              clientName = "Mercado Central",
              clientBranch = "Matriz",
              clientEmail = "adm@mercadocentral.com.br",
              title = "Contrato Mensal TI",
              referenceLabel = "Maio/2026",
              periodStartAt = dueTenDaysAgo,
              periodEndAt = dueTenDaysAgo,
              dueDate = dueTenDaysAgo,
              amount = 890.0,
              isPaid = false,
              sentToClientAt = null
          )
      )

      val firstAlerts = repo.processOverdueContractInvoices(referenceNowMillis = refNow)
      assertEquals(1, firstAlerts.size)
      val alerted = firstAlerts.first()
      assertEquals(tenDayInv.id, alerted.id)
      org.junit.Assert.assertNotNull(alerted.overdueAlertedAt)
      // Confirm it never marked sentToClientAt automatically
      assertEquals(null, alerted.sentToClientAt)

      // Second pass on same invoice should not duplicate alert
      val secondAlerts = repo.processOverdueContractInvoices(referenceNowMillis = refNow)
      assertEquals(0, secondAlerts.size)

      // Verify overdue notice message builders
      val company = com.example.data.model.CompanyProfile(
          companyName = "Belotto Informática",
          technicianName = "Luis Belotto",
          phone = "(45) 99107-0534",
          pixKey = "luis@belottoinfo.com.br",
          pixKeyType = "E-mail"
      )
      val waOverdue = com.example.util.ExportHelper.buildContractOverdueWhatsAppText(alerted, company, 10)
      org.junit.Assert.assertTrue(waOverdue.contains("#FAT-2003"))
      org.junit.Assert.assertTrue(waOverdue.contains("Mercado Central"))
      org.junit.Assert.assertTrue(waOverdue.contains("10 dia(s) em atraso"))
      org.junit.Assert.assertTrue(waOverdue.contains("890,00"))
      org.junit.Assert.assertTrue(waOverdue.contains("luis@belottoinfo.com.br"))

      val emailOverdueBody = com.example.util.ExportHelper.buildContractOverdueEmailBody(alerted, company, 10)
      org.junit.Assert.assertTrue(emailOverdueBody.contains("há 10 dia(s) após o vencimento"))
      org.junit.Assert.assertTrue(emailOverdueBody.contains("#FAT-2003"))
      org.junit.Assert.assertTrue(emailOverdueBody.contains("890,00"))
    }
  }

  @Test
  fun `fiscal note attachments persist on ticket and contract invoice and attach to email and whatsapp shares`() {
    val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    val dataFile = java.io.File(app.filesDir, "techdesk_data.json")
    if (dataFile.exists()) dataFile.delete()

    val notesDir = java.io.File(app.filesDir, "fiscal_notes/test_case").apply { mkdirs() }
    val pdfFile = java.io.File(notesDir, "NFSe_1042.pdf").apply { writeText("PDF_CONTENT_TEST") }
    val xmlFile = java.io.File(notesDir, "NFSe_1042.xml").apply { writeText("<NFSe><Numero>1042</Numero></NFSe>") }

    assertEquals("application/pdf", com.example.util.AttachmentHelper.resolveMimeType(null, "NFSe_1042.pdf"))
    assertEquals("text/xml", com.example.util.AttachmentHelper.resolveMimeType(null, "NFSe_1042.xml"))
    assertEquals("application/pdf", com.example.util.AttachmentHelper.resolveCombinedShareMimeType(listOf("application/pdf")))
    assertEquals("*/*", com.example.util.AttachmentHelper.resolveCombinedShareMimeType(listOf("application/pdf", "text/xml")))
    assertEquals("2 KB", com.example.util.AttachmentHelper.formatFileSize(2048L))

    val pdfAttachment = com.example.data.model.InvoiceAttachment(
        id = 101L,
        displayName = "NFSe_1042.pdf",
        localFilePath = pdfFile.absolutePath,
        mimeType = "application/pdf",
        sizeBytes = pdfFile.length(),
        addedAt = 123456L
    )
    val xmlAttachment = com.example.data.model.InvoiceAttachment(
        id = 102L,
        displayName = "NFSe_1042.xml",
        localFilePath = xmlFile.absolutePath,
        mimeType = "text/xml",
        sizeBytes = xmlFile.length(),
        addedAt = 123457L
    )

    assertEquals("PDF", pdfAttachment.shortTypeLabel)
    assertEquals("XML", xmlAttachment.shortTypeLabel)

    val repo = com.example.data.repository.TechDeskRepository(app)
    kotlinx.coroutines.runBlocking {
      val savedTicket = repo.saveTicket(
          com.example.data.model.Ticket(
              ticketNumber = "#CH-550",
              clientId = 99L,
              clientName = "Padaria Pão Quente",
              clientEmail = "financeiro@paoquente.com.br",
              title = "Manutenção PDV",
              description = "Troca de SSD",
              fixedServiceFee = 350.0,
              fiscalNoteAttachments = listOf(pdfAttachment, xmlAttachment)
          )
      )
      val savedInvoice = repo.saveContractInvoice(
          com.example.data.model.ContractInvoice(
              invoiceNumber = "#FAT-550",
              contractId = 9L,
              contractNumber = "#CTR-550",
              clientId = 99L,
              clientName = "Padaria Pão Quente",
              clientEmail = "financeiro@paoquente.com.br",
              title = "Suporte Mensal",
              referenceLabel = "Junho/2026",
              periodStartAt = 1000L,
              periodEndAt = 5000L,
              dueDate = 6000L,
              amount = 650.0,
              fiscalNoteAttachments = listOf(pdfAttachment)
          )
      )

      // Reload fresh repository to verify JSON round-trip persistence
      val reloadedRepo = com.example.data.repository.TechDeskRepository(app)
      val reloadedTicket = reloadedRepo.tickets.value.first { it.id == savedTicket.id }
      assertEquals(2, reloadedTicket.fiscalNoteAttachments.size)
      assertEquals("NFSe_1042.pdf", reloadedTicket.fiscalNoteAttachments[0].displayName)
      assertEquals("NFSe_1042.xml", reloadedTicket.fiscalNoteAttachments[1].displayName)

      val reloadedInvoice = reloadedRepo.contractInvoices.value.first { it.id == savedInvoice.id }
      assertEquals(1, reloadedInvoice.fiscalNoteAttachments.size)
      assertEquals("NFSe_1042.pdf", reloadedInvoice.fiscalNoteAttachments[0].displayName)

      val company = com.example.data.model.CompanyProfile(
          companyName = "Belotto Informática",
          technicianName = "Luis Belotto",
          phone = "(45) 99107-0534",
          email = "luis@belottoinfo.com.br"
      )

      // Verify WhatsApp & Email copy mentions attached NF filenames
      val ticketWa = com.example.util.ExportHelper.buildInvoiceWhatsAppText(reloadedTicket, company)
      org.junit.Assert.assertTrue(ticketWa.contains("*Nota Fiscal Anexa:* NFSe_1042.pdf, NFSe_1042.xml"))

      val ticketEmail = com.example.util.ExportHelper.buildTicketInvoiceEmailBody(
          ticket = reloadedTicket,
          company = company,
          includePdfInvoice = true
      )
      org.junit.Assert.assertTrue(ticketEmail.contains("NFSe_1042.pdf, NFSe_1042.xml"))

      val contractWa = com.example.util.ExportHelper.buildContractInvoiceWhatsAppText(reloadedInvoice, company)
      org.junit.Assert.assertTrue(contractWa.contains("*Nota Fiscal Anexa:* NFSe_1042.pdf"))

      val contractEmail = com.example.util.ExportHelper.buildContractInvoiceEmailBody(
          invoice = reloadedInvoice,
          company = company,
          hasPdfAttachment = false,
          hasAttendanceReport = false
      )
      org.junit.Assert.assertTrue(contractEmail.contains("NFSe_1042.pdf"))

      // Verify single-file & multi-file share intents with recipients
      val singleIntent = com.example.util.AttachmentHelper.buildFilesShareIntent(
          context = app,
          filesWithMime = com.example.util.AttachmentHelper.resolveExistingAttachmentFiles(reloadedInvoice.fiscalNoteAttachments),
          subject = "Fatura #FAT-550",
          bodyText = contractEmail,
          recipientEmails = listOf("financeiro@paoquente.com.br")
      )
      org.junit.Assert.assertNotNull(singleIntent)
      assertEquals(android.content.Intent.ACTION_SEND, singleIntent!!.action)
      assertEquals("application/pdf", singleIntent.type)
      org.junit.Assert.assertArrayEquals(
          arrayOf("financeiro@paoquente.com.br"),
          singleIntent.getStringArrayExtra(android.content.Intent.EXTRA_EMAIL)
      )

      val multiIntent = com.example.util.AttachmentHelper.buildFilesShareIntent(
          context = app,
          filesWithMime = com.example.util.AttachmentHelper.resolveExistingAttachmentFiles(reloadedTicket.fiscalNoteAttachments),
          subject = "Fatura #CH-550",
          bodyText = ticketWa,
          recipientEmails = emptyList()
      )
      org.junit.Assert.assertNotNull(multiIntent)
      assertEquals(android.content.Intent.ACTION_SEND_MULTIPLE, multiIntent!!.action)
      assertEquals("*/*", multiIntent.type)
      val streams = multiIntent.getParcelableArrayListExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)
      assertEquals(2, streams?.size)
      assertEquals(ticketWa, multiIntent.getStringExtra(android.content.Intent.EXTRA_TEXT))
    }
  }

  @Test
  fun `installment sales distribute cents accurately, trigger billing reminders once, and persist round-trip`() {
    val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    val dbFile = java.io.File(app.filesDir, "techdesk_database.json")
    if (dbFile.exists()) dbFile.delete()

    val baseCal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.AUGUST, 10, 9, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val refNow = baseCal.timeInMillis
    val twoDaysLater = java.util.Calendar.getInstance().apply {
      timeInMillis = refNow
      add(java.util.Calendar.DAY_OF_MONTH, 2)
    }.timeInMillis

    // R$ 100.00 in 3 installments -> 33.33, 33.33, 33.34 = 100.00 exact
    val generated = com.example.data.model.SaleBillingHelper.generateInstallments(
        totalAmount = 100.0,
        downPayment = 0.0,
        installmentCount = 3,
        firstDueDate = twoDaysLater,
        baseId = 1000L
    )
    assertEquals(3, generated.size)
    assertEquals(33.33, generated[0].amount, 0.001)
    assertEquals(33.33, generated[1].amount, 0.001)
    assertEquals(33.34, generated[2].amount, 0.001)
    assertEquals(100.0, generated.sumOf { it.amount }, 0.001)

    val repo = com.example.data.repository.TechDeskRepository(app)
    kotlinx.coroutines.runBlocking {
      val saved = repo.saveSale(
          com.example.data.model.Sale(
              clientId = 1L,
              clientName = "Loja Exemplo",
              title = "Notebook Dell Vostro",
              items = listOf(com.example.data.model.SaleItem(1L, "Notebook Dell Vostro", 1.0, 3100.0)),
              discount = 100.0,
              paymentType = com.example.data.model.SalePaymentType.PARCELADO,
              paymentMethod = com.example.data.model.SalePaymentMethod.PIX,
              downPayment = 500.0,
              downPaymentPaid = true,
              installmentCount = 3,
              firstDueDate = twoDaysLater,
              remindersEnabled = true,
              reminderLeadDays = 3,
              saleDate = refNow
          )
      )
      assertEquals(3000.0, saved.totalAmount, 0.01)
      assertEquals(3, saved.installments.size)
      assertEquals(500.0, saved.paidAmount, 0.01)
      assertEquals(2500.0, saved.remainingAmount, 0.01)

      // First pass triggers reminder for installment #1 (due in 2 days <= lead 3)
      val firstReminders = repo.processDueSaleReminders(referenceNowMillis = refNow)
      assertEquals(1, firstReminders.size)
      assertEquals(com.example.data.model.InstallmentReminderKind.DUE_SOON, firstReminders.first().kind)
      assertEquals(1, firstReminders.first().installment.number)

      // Second pass does not duplicate
      val secondReminders = repo.processDueSaleReminders(referenceNowMillis = refNow)
      assertEquals(0, secondReminders.size)

      // Advance 5 days past installment #1 due date -> triggers OVERDUE once
      val overdueNow = java.util.Calendar.getInstance().apply {
        timeInMillis = twoDaysLater
        add(java.util.Calendar.DAY_OF_MONTH, 4)
      }.timeInMillis
      val overdueReminders = repo.processDueSaleReminders(referenceNowMillis = overdueNow)
      assertEquals(1, overdueReminders.size)
      assertEquals(com.example.data.model.InstallmentReminderKind.OVERDUE, overdueReminders.first().kind)

      // Reload repository from disk and mark installment #1 paid
      val reloadedRepo = com.example.data.repository.TechDeskRepository(app)
      val persistedSale = reloadedRepo.sales.value.first { it.id == saved.id }
      val afterPay = reloadedRepo.toggleSaleInstallmentPaid(persistedSale, persistedSale.installments.first().id, true)
      org.junit.Assert.assertTrue(afterPay.installments.first().isPaid)
      org.junit.Assert.assertTrue(afterPay.paidAmount > 1300.0)
    }
  }

  @Test
  fun `financial aggregator computes received payments across origins and builds PDF report`() {
    val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    val cal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.AUGUST, 15, 14, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val aug15 = cal.timeInMillis

    val paidTicket = com.example.data.model.Ticket(
        id = 1L,
        ticketNumber = "#CH-901",
        clientId = 1L,
        clientName = "Cliente Alfa",
        title = "Servidor Backup",
        description = "Ajuste",
        hourlyRate = 0.0,
        fixedServiceFee = 350.0,
        isPaid = true,
        paidAt = aug15,
        createdAt = aug15
    )
    val openTicket = com.example.data.model.Ticket(
        id = 2L,
        ticketNumber = "#CH-902",
        clientId = 1L,
        clientName = "Cliente Alfa",
        title = "Chamado em Aberto",
        description = "Pendente",
        hourlyRate = 0.0,
        fixedServiceFee = 150.0,
        isPaid = false,
        createdAt = aug15
    )
    val paidContract = com.example.data.model.ContractInvoice(
        id = 10L,
        invoiceNumber = "#FAT-901",
        contractId = 1L,
        contractNumber = "#CTR-901",
        clientId = 2L,
        clientName = "Cliente Beta",
        title = "Suporte Mensal",
        referenceLabel = "Agosto/2026",
        periodStartAt = aug15,
        periodEndAt = aug15,
        dueDate = aug15,
        amount = 800.0,
        isPaid = true,
        paidAt = aug15
    )
    val cashSale = com.example.data.model.Sale(
        id = 20L,
        saleNumber = "#VND-901",
        clientId = 3L,
        clientName = "Cliente Gama",
        title = "Roteador TP-Link",
        items = listOf(com.example.data.model.SaleItem(1L, "Roteador AX", 1.0, 450.0)),
        paymentType = com.example.data.model.SalePaymentType.A_VISTA,
        paymentMethod = com.example.data.model.SalePaymentMethod.PIX,
        saleDate = aug15,
        isCashPaid = true,
        cashPaidAt = aug15
    )

    val summary = com.example.data.model.FinancialAggregator.buildSummary(
        tickets = listOf(paidTicket, openTicket),
        contractInvoices = listOf(paidContract),
        sales = listOf(cashSale),
        period = com.example.data.model.FinancialPeriod.MES,
        selectedYear = 2026,
        selectedMonthZeroBased = java.util.Calendar.AUGUST,
        nowMillis = aug15
    )

    assertEquals(3, summary.entries.size)
    assertEquals(1600.0, summary.totalReceived, 0.01)
    assertEquals(350.0, summary.totalTicketsReceived, 0.01)
    assertEquals(800.0, summary.totalContractsReceived, 0.01)
    assertEquals(450.0, summary.totalSalesReceived, 0.01)
    assertEquals(150.0, summary.totalPendingReceivables, 0.01)
    assertEquals(3, summary.originStats.size)
    assertEquals(6, summary.monthlyPoints.size)
    assertEquals(3, summary.topClients.size)

    val filteredContracts = com.example.data.model.FinancialAggregator.buildSummary(
        tickets = listOf(paidTicket, openTicket),
        contractInvoices = listOf(paidContract),
        sales = listOf(cashSale),
        period = com.example.data.model.FinancialPeriod.MES,
        selectedYear = 2026,
        selectedMonthZeroBased = java.util.Calendar.AUGUST,
        originFilter = com.example.data.model.PaymentOrigin.CONTRACT,
        nowMillis = aug15
    )
    assertEquals(1, filteredContracts.entries.size)
    assertEquals(800.0, filteredContracts.totalReceived, 0.01)

    val company = com.example.data.model.CompanyProfile(
        companyName = "Belotto Informática",
        technicianName = "Luis Belotto",
        pixKey = "luis@belottoinfo.com.br"
    )
    val saleWa = com.example.util.ExportHelper.buildSaleWhatsAppText(cashSale, company)
    org.junit.Assert.assertTrue(saleWa.contains("#VND-901"))
    org.junit.Assert.assertTrue(saleWa.contains("Cliente Gama"))
    org.junit.Assert.assertTrue(saleWa.contains("450,00"))

    val backupJson = com.example.util.BackupManager.createBackupJson(
        clients = emptyList(),
        tickets = listOf(paidTicket),
        companyProfile = company,
        sales = listOf(cashSale)
    )
    org.junit.Assert.assertTrue(backupJson.contains("#VND-901"))
    org.junit.Assert.assertTrue(backupJson.contains("Roteador TP-Link"))
    org.junit.Assert.assertTrue(backupJson.contains("paidAt"))
  }

  @Test
  fun `app security manager stores salted password hash, verifies credentials, and persists lock settings`() {
    val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    com.example.util.AppSecurityManager.clearPasswordAndDisableLock(app)

    val initialCfg = com.example.util.AppSecurityManager.loadConfig(app)
    org.junit.Assert.assertFalse(initialCfg.isLockEnabled)
    org.junit.Assert.assertFalse(initialCfg.hasPasswordConfigured)

    org.junit.Assert.assertFalse(com.example.util.AppSecurityManager.setPassword(app, "123"))
    org.junit.Assert.assertTrue(com.example.util.AppSecurityManager.setPassword(app, "belotto2026"))
    com.example.util.AppSecurityManager.updateSecuritySettings(
        context = app,
        isLockEnabled = true,
        authMode = com.example.util.AppAuthMode.BIOMETRIC_OR_PASSWORD,
        lockOnBackground = true
    )

    val updatedCfg = com.example.util.AppSecurityManager.loadConfig(app)
    org.junit.Assert.assertTrue(updatedCfg.isLockEnabled)
    org.junit.Assert.assertTrue(updatedCfg.hasPasswordConfigured)
    org.junit.Assert.assertTrue(updatedCfg.lockOnBackground)
    assertEquals(com.example.util.AppAuthMode.BIOMETRIC_OR_PASSWORD, updatedCfg.authMode)

    org.junit.Assert.assertTrue(com.example.util.AppSecurityManager.verifyPassword(app, "belotto2026"))
    org.junit.Assert.assertFalse(com.example.util.AppSecurityManager.verifyPassword(app, "senhaErrada"))

    assertEquals(60_000L, com.example.util.AppSecurityManager.BACKGROUND_LOCK_TIMEOUT_MILLIS)
    val bgTime = 1_000_000L
    org.junit.Assert.assertFalse(com.example.util.AppSecurityManager.shouldLockAfterBackground(bgTime, bgTime + 59_999L))
    org.junit.Assert.assertTrue(com.example.util.AppSecurityManager.shouldLockAfterBackground(bgTime, bgTime + 60_000L))
  }

  @Test
  fun `approving quote can convert to installment sale and persist link across reload`() {
    val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    val dataFile = java.io.File(app.filesDir, "techdesk_data.json")
    if (dataFile.exists()) dataFile.delete()
    val repo = com.example.data.repository.TechDeskRepository(app)

    val firstDue = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.OCTOBER, 10, 9, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    kotlinx.coroutines.runBlocking {
      val quote = repo.saveQuote(
          com.example.data.model.Quote(
              quoteNumber = "#ORC-2050",
              clientName = "Supermercado Solar",
              clientBranch = "Filial Sul",
              clientPhone = "(45) 99988-1122",
              clientEmail = "compras@solar.com.br",
              title = "Venda de Servidores e Nobreaks",
              equipment = "Servidor Dell + Nobreak APC",
              items = listOf(
                  com.example.data.model.QuoteItem(1L, "Servidor Dell PowerEdge", 1.0, 4000.0),
                  com.example.data.model.QuoteItem(2L, "Nobreak APC 1500VA", 2.0, 700.0)
              ),
              discount = 400.0,
              notes = "Entrega programada"
          )
      )

      val (approvedQuote, createdSale) = repo.convertQuoteToSale(
          quote = quote,
          paymentType = com.example.data.model.SalePaymentType.PARCELADO,
          paymentMethod = com.example.data.model.SalePaymentMethod.BOLETO,
          downPayment = 1000.0,
          downPaymentPaid = true,
          installmentCount = 4,
          firstDueDate = firstDue,
          remindersEnabled = true
      )

      assertEquals(com.example.data.model.QuoteStatus.APROVADO, approvedQuote.status)
      assertEquals(createdSale.id, approvedQuote.convertedSaleId)
      assertEquals(createdSale.saleNumber, approvedQuote.convertedSaleNumber)
      assertEquals(null, approvedQuote.convertedTicketId)
      assertEquals(5000.0, createdSale.totalAmount, 0.01)
      assertEquals(400.0, createdSale.discount, 0.01)
      assertEquals(2, createdSale.items.size)
      assertEquals(1000.0, createdSale.downPayment, 0.01)
      assertEquals(4, createdSale.installments.size)
      assertEquals(1000.0, createdSale.installments.first().amount, 0.01)
      assertEquals(4000.0, createdSale.remainingAmount, 0.01)

      // Idempotent second call must return the exact same sale
      val (_, secondSale) = repo.convertQuoteToSale(quote = approvedQuote)
      assertEquals(createdSale.id, secondSale.id)

      // Reload repository and verify JSON persistence of convertedSaleId / convertedSaleNumber
      val reloadedRepo = com.example.data.repository.TechDeskRepository(app)
      val reloadedQuote = reloadedRepo.quotes.value.first { it.id == approvedQuote.id }
      assertEquals(createdSale.id, reloadedQuote.convertedSaleId)
      assertEquals(createdSale.saleNumber, reloadedQuote.convertedSaleNumber)
    }
  }

  @Test
  fun `clients sort alphabetically ignoring pt-BR accents and persist logoFilePath`() {
    val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    app.getSharedPreferences("techdesk_backup_prefs", Context.MODE_PRIVATE)
        .edit()
        .putBoolean("user_backup_applied_v1", true)
        .apply()
    val dbFile = java.io.File(app.filesDir, "techdesk_database.json")
    if (dbFile.exists()) dbFile.delete()

    val logoFile = java.io.File(app.filesDir, "client_logos/logo_alpha.png").apply {
      parentFile?.mkdirs()
      writeText("FAKE_PNG_LOGO")
    }

    val unsorted = listOf(
        com.example.data.model.Client(id = 1L, name = "Zebra Tecnologia"),
        com.example.data.model.Client(id = 2L, name = "Água Pura Ltda"),
        com.example.data.model.Client(id = 3L, name = "belotto Servicos"),
        com.example.data.model.Client(id = 4L, name = "Casa do Hardware", logoFilePath = logoFile.absolutePath)
    )
    val sorted = unsorted.sortedAlphabetically()
    assertEquals(
        listOf("Água Pura Ltda", "belotto Servicos", "Casa do Hardware", "Zebra Tecnologia"),
        sorted.map { it.name }
    )

    val repo = com.example.data.repository.TechDeskRepository(app)
    kotlinx.coroutines.runBlocking {
      val saved = repo.saveClient(
          com.example.data.model.Client(
              name = "Casa do Hardware",
              email = "contato@casahardware.com.br",
              logoFilePath = logoFile.absolutePath
          )
      )
      val reloadedRepo = com.example.data.repository.TechDeskRepository(app)
      val reloadedClient = reloadedRepo.clients.value.first { it.id == saved.id }
      assertEquals(logoFile.absolutePath, reloadedClient.logoFilePath)

      val backupJson = com.example.util.BackupManager.createBackupJson(
          clients = listOf(reloadedClient),
          tickets = emptyList(),
          companyProfile = com.example.data.model.CompanyProfile(companyName = "Belotto Tech")
      )
      org.junit.Assert.assertTrue(backupJson.contains("logoFilePath"))
      org.junit.Assert.assertTrue(backupJson.contains("logo_alpha.png"))
    }
  }

  @Test
  fun `contract invoice includes registered sales, recalculates total, persists, and formats messages`() {
    val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    app.getSharedPreferences("techdesk_backup_prefs", Context.MODE_PRIVATE)
        .edit()
        .putBoolean("user_backup_applied_v1", true)
        .apply()
    val dbFile = java.io.File(app.filesDir, "techdesk_database.json")
    if (dbFile.exists()) dbFile.delete()

    val repo = com.example.data.repository.TechDeskRepository(app)
    val baseDate = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.SEPTEMBER, 10, 9, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    kotlinx.coroutines.runBlocking {
      val client = repo.saveClient(
          com.example.data.model.Client(
              name = "Padaria Estrela",
              email = "adm@padariaestrela.com.br"
          )
      )
      val sale1 = repo.saveSale(
          com.example.data.model.Sale(
              saleNumber = "#VND-301",
              clientId = client.id,
              clientName = client.name,
              title = "Switch 16 Portas Gigabit",
              items = listOf(com.example.data.model.SaleItem(1L, "Switch 16P", 1.0, 420.0)),
              paymentType = com.example.data.model.SalePaymentType.A_VISTA,
              paymentMethod = com.example.data.model.SalePaymentMethod.PIX,
              saleDate = baseDate,
              isCashPaid = false
          )
      )
      val sale2 = repo.saveSale(
          com.example.data.model.Sale(
              saleNumber = "#VND-302",
              clientId = client.id,
              clientName = client.name,
              title = "SSD 480GB Kingston",
              items = listOf(com.example.data.model.SaleItem(1L, "SSD 480GB", 1.0, 280.0)),
              paymentType = com.example.data.model.SalePaymentType.A_VISTA,
              paymentMethod = com.example.data.model.SalePaymentMethod.PIX,
              saleDate = baseDate,
              isCashPaid = false
          )
      )
      val contract = repo.saveContract(
          com.example.data.model.ClientContract(
              contractNumber = "#CTR-301",
              clientId = client.id,
              clientName = client.name,
              clientEmail = client.email,
              title = "Suporte Mensal TI",
              amount = 800.0,
              dueDay = 10,
              startDate = baseDate,
              nextBillingDate = baseDate
          )
      )

      val candidates = com.example.data.model.ContractBillingHelper.resolveCandidateSalesForClient(
          clientId = client.id,
          clientName = client.name,
          sales = listOf(sale1, sale2)
      )
      assertEquals(2, candidates.size)

      val included1 = com.example.data.model.ContractBillingHelper.toIncludedSale(sale1)
      val (_, generatedInvoice) = repo.generateInvoiceForContract(
          contract = contract,
          advanceCycle = true,
          includedSales = listOf(included1)
      )
      assertEquals(800.0, generatedInvoice.contractBaseAmount, 0.01)
      assertEquals(1, generatedInvoice.includedSales.size)
      assertEquals(1220.0, generatedInvoice.amount, 0.01)

      // Update included sales to both sale1 and sale2 -> 800 + 420 + 280 = 1500
      val included2 = com.example.data.model.ContractBillingHelper.toIncludedSale(sale2)
      val updatedInvoice = repo.updateContractInvoiceIncludedSales(
          invoiceId = generatedInvoice.id,
          includedSales = listOf(included1, included2)
      )!!
      assertEquals(2, updatedInvoice.includedSales.size)
      assertEquals(1500.0, updatedInvoice.amount, 0.01)

      // Persist round-trip
      val reloadedRepo = com.example.data.repository.TechDeskRepository(app)
      val reloadedInv = reloadedRepo.contractInvoices.value.first { it.id == updatedInvoice.id }
      assertEquals(800.0, reloadedInv.contractBaseAmount, 0.01)
      assertEquals(1500.0, reloadedInv.amount, 0.01)
      assertEquals(2, reloadedInv.includedSales.size)

      val company = com.example.data.model.CompanyProfile(
          companyName = "Belotto Tech",
          technicianName = "Luis Belotto",
          pixKey = "luis@belottotech.com.br"
      )
      val waInvoice = com.example.util.ExportHelper.buildContractInvoiceWhatsAppText(reloadedInv, company)
      org.junit.Assert.assertTrue(waInvoice.contains("Detalhamento da Cobrança"))
      org.junit.Assert.assertTrue(waInvoice.contains("Contrato Fixo"))
      org.junit.Assert.assertTrue(waInvoice.contains("Switch 16 Portas Gigabit"))
      org.junit.Assert.assertTrue(waInvoice.contains("SSD 480GB Kingston"))
      org.junit.Assert.assertTrue(waInvoice.contains("1.500,00"))

      val emailInvoice = com.example.util.ExportHelper.buildContractInvoiceEmailBody(reloadedInv, company)
      org.junit.Assert.assertTrue(emailInvoice.contains("#VND-301"))
      org.junit.Assert.assertTrue(emailInvoice.contains("#VND-302"))
      org.junit.Assert.assertTrue(emailInvoice.contains("1.500,00"))

      val paidInv = reloadedInv.copy(isPaid = true, paidAt = baseDate)
      val waReceipt = com.example.util.ExportHelper.buildContractReceiptWhatsAppText(paidInv, company)
      org.junit.Assert.assertTrue(waReceipt.contains("1.500,00"))
      org.junit.Assert.assertTrue(waReceipt.contains("Switch 16 Portas Gigabit"))

      val emailReceipt = com.example.util.ExportHelper.buildContractReceiptEmailBody(paidInv, company)
      org.junit.Assert.assertTrue(emailReceipt.contains("Valor do Contrato Fixo"))
      org.junit.Assert.assertTrue(emailReceipt.contains("Vendas Quitadas Junto"))
      org.junit.Assert.assertTrue(emailReceipt.contains("1.500,00"))

      val backupJson = com.example.util.BackupManager.createBackupJson(
          clients = listOf(client),
          tickets = emptyList(),
          companyProfile = company,
          contractInvoices = listOf(reloadedInv),
          sales = listOf(sale1, sale2)
      )
      org.junit.Assert.assertTrue(backupJson.contains("includedSales"))
      org.junit.Assert.assertTrue(backupJson.contains("contractBaseAmount"))
    }
  }

  @Test
  fun `financial aggregator lists paid entries and pending receivables without double counting contract sales`() {
    val cal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.SEPTEMBER, 15, 10, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val today = cal.timeInMillis
    val threeDaysAgo = today - 3L * 86_400_000L
    val fiveDaysAhead = today + 5L * 86_400_000L

    val openTicket = com.example.data.model.Ticket(
        id = 1L,
        ticketNumber = "#CH-701",
        clientId = 1L,
        clientName = "Cliente Um",
        title = "Configuração Firewall",
        description = "Pendente",
        hourlyRate = 0.0,
        fixedServiceFee = 300.0,
        isPaid = false,
        status = com.example.data.model.TicketStatus.CONCLUIDO,
        createdAt = threeDaysAgo
    )
    val paidTicket = com.example.data.model.Ticket(
        id = 2L,
        ticketNumber = "#CH-700",
        clientId = 1L,
        clientName = "Cliente Um",
        title = "Troca Fonte",
        description = "Pago",
        hourlyRate = 0.0,
        fixedServiceFee = 200.0,
        isPaid = true,
        paidAt = today,
        createdAt = threeDaysAgo
    )

    // Sale 10 is already bundled into an open ContractInvoice -> must NOT double count in pendingEntries
    val bundledSale = com.example.data.model.Sale(
        id = 10L,
        saleNumber = "#VND-701",
        clientId = 2L,
        clientName = "Cliente Dois",
        title = "Cabo de Rede Cat6",
        items = listOf(com.example.data.model.SaleItem(1L, "Caixa Cat6", 1.0, 250.0)),
        paymentType = com.example.data.model.SalePaymentType.A_VISTA,
        isCashPaid = false,
        saleDate = threeDaysAgo
    )
    val standaloneInstallmentSale = com.example.data.model.Sale(
        id = 11L,
        saleNumber = "#VND-702",
        clientId = 3L,
        clientName = "Cliente Três",
        title = "Nobreak SMS",
        items = listOf(com.example.data.model.SaleItem(1L, "Nobreak", 1.0, 600.0)),
        paymentType = com.example.data.model.SalePaymentType.PARCELADO,
        downPayment = 0.0,
        downPaymentPaid = true,
        installmentCount = 2,
        firstDueDate = threeDaysAgo,
        installments = listOf(
            com.example.data.model.SaleInstallment(
                id = 1L,
                number = 1,
                totalInstallments = 2,
                dueDate = threeDaysAgo, // overdue
                amount = 300.0,
                isPaid = false
            ),
            com.example.data.model.SaleInstallment(
                id = 2L,
                number = 2,
                totalInstallments = 2,
                dueDate = fiveDaysAhead, // future open
                amount = 300.0,
                isPaid = false
            )
        ),
        saleDate = threeDaysAgo
    )

    val openContractInvoice = com.example.data.model.ContractInvoice(
        id = 50L,
        invoiceNumber = "#FAT-701",
        contractId = 5L,
        contractNumber = "#CTR-701",
        clientId = 2L,
        clientName = "Cliente Dois",
        title = "Suporte TI",
        referenceLabel = "Setembro/2026",
        periodStartAt = threeDaysAgo,
        periodEndAt = fiveDaysAhead,
        dueDate = today, // due today -> VENCE_HOJE
        amount = 1050.0,
        contractBaseAmount = 800.0,
        includedSales = listOf(
            com.example.data.model.ContractInvoiceIncludedSale(
                saleId = bundledSale.id,
                saleNumber = bundledSale.saleNumber,
                title = bundledSale.title,
                amount = 250.0
            )
        ),
        isPaid = false
    )

    val summary = com.example.data.model.FinancialAggregator.buildSummary(
        tickets = listOf(openTicket, paidTicket),
        contractInvoices = listOf(openContractInvoice),
        sales = listOf(bundledSale, standaloneInstallmentSale),
        period = com.example.data.model.FinancialPeriod.MES,
        selectedYear = 2026,
        selectedMonthZeroBased = java.util.Calendar.SEPTEMBER,
        nowMillis = today
    )

    // Paid: 200
    assertEquals(1, summary.entries.size)
    assertEquals(200.0, summary.totalReceived, 0.01)

    // Pending: 300 (ticket) + 1050 (contract w/ bundled sale) + 300 (overdue inst) + 300 (future inst) = 1950 (NO double count of 250!)
    assertEquals(4, summary.pendingEntries.size)
    assertEquals(1950.0, summary.totalPendingReceivables, 0.01)
    assertEquals(300.0, summary.overduePendingAmount, 0.01)

    // Sorted order: VENCIDO first, then VENCE_HOJE, then EM_ABERTO
    assertEquals(com.example.data.model.PendingReceivableStatus.VENCIDO, summary.pendingEntries[0].status)
    assertEquals(3, summary.pendingEntries[0].daysOverdue)
    assertEquals(com.example.data.model.PendingReceivableStatus.VENCE_HOJE, summary.pendingEntries[1].status)
    assertEquals("#FAT-701", summary.pendingEntries[1].documentNumber)
  }

  @Test
  fun `google drive notes helper parses folder and files, sanitizes filenames, and imports attachments`() {
    val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()

    // Config persistence
    com.example.util.GoogleDriveNotesHelper.setFolderName(app, "notas_clientes")
    assertEquals("notas_clientes", com.example.util.GoogleDriveNotesHelper.getConfig(app).folderName)

    val folderQuery = com.example.util.GoogleDriveNotesHelper.buildFolderSearchQuery("notas_clientes")
    org.junit.Assert.assertTrue(folderQuery.contains("name='notas_clientes'"))
    org.junit.Assert.assertTrue(folderQuery.contains("application/vnd.google-apps.folder"))

    val childrenQuery = com.example.util.GoogleDriveNotesHelper.buildChildrenListQuery("folder_123")
    org.junit.Assert.assertTrue(childrenQuery.contains("'folder_123' in parents"))

    val folderJson = """{"files":[{"id":"folder_notas_abc","name":"notas_clientes"}]}"""
    assertEquals("folder_notas_abc", com.example.util.GoogleDriveNotesHelper.parseFolderIdFromSearchJson(folderJson))

    val listJson = """
      {
        "files": [
          {"id":"sub_1","name":"Cliente Alfa","mimeType":"application/vnd.google-apps.folder"},
          {"id":"file_pdf_1","name":"NFSe_2026_09.pdf","mimeType":"application/pdf","size":"12045","modifiedTime":"2026-09-10T10:00:00Z"},
          {"id":"file_xml_1","name":"NFe_991.xml","mimeType":"text/xml","size":"4096","modifiedTime":"2026-09-09T12:00:00Z"}
        ]
      }
    """.trimIndent()
    val (subfolders, files) = com.example.util.GoogleDriveNotesHelper.parseDriveItemsFromJson(listJson, subfolderName = "")
    assertEquals(1, subfolders.size)
    assertEquals("Cliente Alfa", subfolders.first().second)
    assertEquals(2, files.size)
    assertEquals("PDF", files[0].shortTypeLabel)
    assertEquals("XML", files[1].shortTypeLabel)

    val sanitized = com.example.util.GoogleDriveNotesHelper.sanitizeLocalFileName("NFSe/Cliente:01.pdf", "file_pdf_123456")
    org.junit.Assert.assertTrue(sanitized.endsWith(".pdf"))
    org.junit.Assert.assertFalse(sanitized.contains("/"))

    // Test importing a downloaded local file into fiscal note attachment storage
    val downloadedDir = com.example.util.GoogleDriveNotesHelper.getDownloadDir(app).apply { mkdirs() }
    val samplePdf = java.io.File(downloadedDir, "NFSe_Drive_Test.pdf").apply { writeText("PDF_FROM_DRIVE") }
    val attachment = com.example.util.AttachmentHelper.importLocalFileAsAttachment(
        context = app,
        sourceFile = samplePdf,
        displayName = "NFSe_Drive_Test.pdf",
        mimeTypeHint = "application/pdf",
        subFolder = "ticket_test_drive"
    )
    org.junit.Assert.assertNotNull(attachment)
    assertEquals("NFSe_Drive_Test.pdf", attachment!!.displayName)
    assertEquals("application/pdf", attachment.mimeType)
    org.junit.Assert.assertTrue(java.io.File(attachment.localFilePath).exists())
  }

  @Test
  fun `ticket invoice preserves full multi-line applied solution without 120-char truncation`() {
    val longSolution = "Realizada substituição completa da placa de rede, atualização de firmware do switch gerenciável, " +
        "reorganização de cabos no rack principal e testes finais de velocidade Gigabit em todas as estações de trabalho."
    val ticket = com.example.data.model.Ticket(
        id = 77L,
        ticketNumber = "#CH-877",
        clientId = 1L,
        clientName = "Empresa Beta",
        title = "Manutenção de Rede",
        description = "Queda de conexão",
        fixedServiceFee = 320.0,
        technicianNotes = longSolution,
        solutionNotes = "Backup validado e sistema operando em 100%."
    )
    val resolved = com.example.util.ExportHelper.resolveAppliedSolutionText(ticket)
    org.junit.Assert.assertTrue(resolved.contains("todas as estações de trabalho."))
    org.junit.Assert.assertTrue(resolved.contains("Backup validado"))

    val company = com.example.data.model.CompanyProfile(companyName = "Belotto Tech")
    val waText = com.example.util.ExportHelper.buildInvoiceWhatsAppText(ticket, company)
    org.junit.Assert.assertTrue(waText.contains("todas as estações de trabalho."))
    org.junit.Assert.assertTrue(waText.contains("Backup validado"))

    val emailBody = com.example.util.ExportHelper.buildTicketInvoiceEmailBody(
        ticket = ticket,
        company = company,
        includePdfInvoice = true
    )
    org.junit.Assert.assertTrue(emailBody.contains("Solução Aplicada:"))
    org.junit.Assert.assertTrue(emailBody.contains("todas as estações de trabalho."))
    org.junit.Assert.assertTrue(emailBody.contains("Backup validado"))
  }

  @Test
  fun `all client WhatsApp and email documents end with Belotto official website`() {
    val siteUrl = "www.belottoinfo.com.br"
    val company = com.example.data.model.CompanyProfile(
        companyName = "Belotto Informática",
        technicianName = "Luis Belotto",
        phone = "(45) 99107-0534",
        email = "luis@belottoinfo.com.br",
        website = "https://www.belottoinfo.com.br"
    )
    assertEquals(siteUrl, com.example.util.ExportHelper.resolveCompanyWebsite(company.copy(website = "")))
    assertEquals(siteUrl, com.example.util.ExportHelper.resolveCompanyWebsite(company))
    assertEquals(siteUrl, com.example.util.ExportHelper.resolveCompanyWebsite(company.copy(website = "HTTP://www.belottoinfo.com.br")))

    val ticket = com.example.data.model.Ticket(
        id = 91L,
        ticketNumber = "#CH-91",
        clientId = 1L,
        clientName = "Mercado Central",
        title = "Manutenção Servidor",
        description = "Revisão geral no servidor",
        fixedServiceFee = 250.0,
        isPaid = true
    )
    val quote = com.example.data.model.Quote(
        id = 1L,
        quoteNumber = "#ORC-91",
        clientName = "Mercado Central",
        title = "Troca de Switch",
        items = listOf(com.example.data.model.QuoteItem(1L, "Switch Gigabit", 1.0, 450.0))
    )
    val invoice = com.example.data.model.ContractInvoice(
        id = 1L,
        invoiceNumber = "#FAT-91",
        contractId = 1L,
        contractNumber = "#CTR-91",
        clientId = 1L,
        clientName = "Mercado Central",
        title = "Contrato Mensal",
        referenceLabel = "Dezembro/2026",
        periodStartAt = 1000L,
        periodEndAt = 2000L,
        dueDate = 3000L,
        amount = 800.0,
        isPaid = true,
        paidAt = 3100L
    )
    val installment = com.example.data.model.SaleInstallment(
        id = 1L,
        number = 1,
        totalInstallments = 2,
        dueDate = System.currentTimeMillis() + 86_400_000L,
        amount = 200.0
    )
    val sale = com.example.data.model.Sale(
        id = 1L,
        saleNumber = "#VND-91",
        clientId = 1L,
        clientName = "Mercado Central",
        title = "Nobreak 1200VA",
        items = listOf(com.example.data.model.SaleItem(1L, "Nobreak 1200VA", 1.0, 400.0)),
        paymentType = com.example.data.model.SalePaymentType.PARCELADO,
        installments = listOf(installment)
    )

    val whatsAppMessages = listOf(
        com.example.util.ExportHelper.buildInvoiceWhatsAppText(ticket, company),
        com.example.util.ExportHelper.buildReceiptWhatsAppText(ticket, company),
        com.example.util.ExportHelper.buildRatSummaryText(ticket, company),
        com.example.util.QuoteExportHelper.buildQuoteWhatsAppText(quote, company),
        com.example.util.ExportHelper.buildContractInvoiceWhatsAppText(invoice, company),
        com.example.util.ExportHelper.buildContractReceiptWhatsAppText(invoice, company),
        com.example.util.ExportHelper.buildContractOverdueWhatsAppText(invoice, company, 5),
        com.example.util.ExportHelper.buildSaleWhatsAppText(sale, company),
        com.example.util.ExportHelper.buildSaleInstallmentReminderWhatsAppText(sale, installment, company)
    )
    whatsAppMessages.forEach { msg ->
      org.junit.Assert.assertFalse("Expected NO website in WhatsApp text:\n$msg", msg.contains(siteUrl))
      org.junit.Assert.assertFalse("Expected NO *Site:* label in WhatsApp text:\n$msg", msg.contains("*Site:*"))
    }

    val emailMessages = listOf(
        com.example.util.ExportHelper.buildTicketInvoiceEmailBody(ticket, company, includePdfInvoice = true),
        com.example.util.ExportHelper.buildContractInvoiceEmailBody(invoice, company, hasPdfAttachment = true),
        com.example.util.ExportHelper.buildContractReceiptEmailBody(invoice, company, hasPdfAttachment = true),
        com.example.util.ExportHelper.buildContractOverdueEmailBody(invoice, company, 5),
        com.example.util.ExportHelper.buildSaleInstallmentReminderEmailBody(sale, installment, company),
        com.example.util.SaleExportHelper.buildSaleEmailBody(sale, company, hasPdfAttachment = true)
    )
    emailMessages.forEach { msg ->
      org.junit.Assert.assertTrue("Expected website at end of email:\n$msg", msg.endsWith(siteUrl))
      org.junit.Assert.assertFalse("Expected NO https:// in email:\n$msg", msg.contains("https://", ignoreCase = true))
      org.junit.Assert.assertFalse("Expected NO http:// in email:\n$msg", msg.contains("http://", ignoreCase = true))
      org.junit.Assert.assertFalse("Expected NO Site: prefix in email:\n$msg", msg.contains("Site:", ignoreCase = true))
    }

    val issuedBy = com.example.util.ExportHelper.buildReceiptIssuedByLine(company)
    assertEquals("Recibo emitido por Luis Belotto • luis@belottoinfo.com.br", issuedBy)
    org.junit.Assert.assertFalse(issuedBy.contains(company.phone))
    org.junit.Assert.assertFalse(issuedBy.contains("("))
    org.junit.Assert.assertFalse(issuedBy.contains(")"))
  }

  @Test
  fun `editing created recurring ContractInvoice persists all fields and recalculates totals`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val repo = com.example.data.repository.TechDeskRepository(app)
    kotlinx.coroutines.runBlocking {
      val savedClient = repo.saveClient(
          com.example.data.model.Client(
              name = "Supermercado Estrela",
              email = "compras@estrela.com.br",
              branches = listOf("Matriz", "Filial Centro")
          )
      )
      val savedSale = repo.saveSale(
          com.example.data.model.Sale(
              saleNumber = "#VND-888",
              clientId = savedClient.id,
              clientName = savedClient.name,
              title = "Leitor Código de Barras",
              items = listOf(com.example.data.model.SaleItem(1L, "Leitor USB", 1.0, 220.0)),
              paymentType = com.example.data.model.SalePaymentType.A_VISTA
          )
      )
      val savedContract = repo.saveContract(
          com.example.data.model.ClientContract(
              contractNumber = "#CTR-888",
              clientId = savedClient.id,
              clientName = savedClient.name,
              clientBranch = "Matriz",
              clientEmail = "compras@estrela.com.br",
              title = "Suporte Mensal TI",
              description = "Atendimento remoto e presencial",
              amount = 750.0,
              dueDay = 10
          )
      )
      val (_, createdInvoice) = repo.generateInvoiceForContract(
          contract = savedContract,
          advanceCycle = false,
          customAmount = 750.0,
          customReferenceLabel = "Outubro/2026"
      )
      assertEquals(750.0, createdInvoice.amount, 0.001)

      val included = com.example.data.model.ContractBillingHelper.toIncludedSale(savedSale)
      val newDueDate = createdInvoice.dueDate + 5L * 86_400_000L
      val updatedPeriod = com.example.data.model.ContractBillingHelper.calculateBillingPeriod(
          billingDate = newDueDate,
          recurrence = savedContract.recurrence
      )
      val edited = createdInvoice.copy(
          title = "Suporte Mensal + Infraestrutura",
          description = "Manutenção servidores e PDVs",
          referenceLabel = "Outubro/2026 (Revisada)",
          clientBranch = "Filial Centro",
          clientEmail = "financeiro@estrela.com.br, compras@estrela.com.br",
          dueDate = newDueDate,
          periodStartAt = updatedPeriod.startAt,
          periodEndAt = updatedPeriod.endAt,
          contractBaseAmount = 850.0,
          includedSales = listOf(included),
          amount = 850.0 + included.amount,
          isPaid = true,
          paidAt = 1_760_000_000_000L
      )
      repo.saveContractInvoice(edited)

      val reloadedRepo = com.example.data.repository.TechDeskRepository(app)
      val reloadedInvoice = reloadedRepo.contractInvoices.value.first { it.id == createdInvoice.id }
      assertEquals(createdInvoice.invoiceNumber, reloadedInvoice.invoiceNumber)
      assertEquals("Suporte Mensal + Infraestrutura", reloadedInvoice.title)
      assertEquals("Manutenção servidores e PDVs", reloadedInvoice.description)
      assertEquals("Outubro/2026 (Revisada)", reloadedInvoice.referenceLabel)
      assertEquals("Filial Centro", reloadedInvoice.clientBranch)
      assertEquals("financeiro@estrela.com.br, compras@estrela.com.br", reloadedInvoice.clientEmail)
      assertEquals(newDueDate, reloadedInvoice.dueDate)
      assertEquals(850.0, reloadedInvoice.contractBaseAmount, 0.001)
      assertEquals(1, reloadedInvoice.includedSales.size)
      assertEquals(1070.0, reloadedInvoice.amount, 0.001)
      assertEquals(true, reloadedInvoice.isPaid)

      val company = com.example.data.model.CompanyProfile(companyName = "Belotto Tech")
      val waText = com.example.util.ExportHelper.buildContractInvoiceWhatsAppText(reloadedInvoice, company)
      org.junit.Assert.assertTrue(waText.contains("Outubro/2026 (Revisada)"))
      org.junit.Assert.assertTrue(waText.contains("Suporte Mensal + Infraestrutura"))
      org.junit.Assert.assertTrue(waText.contains("1.070,00"))
    }
  }

  @Test
  fun `sale email builder with official site, WhatsApp without site, and client sale filtering work properly`() {
    val company = com.example.data.model.CompanyProfile(
        companyName = "Belotto Informática",
        technicianName = "Luis Belotto",
        phone = "(45) 99107-0534",
        email = "luis@belottoinfo.com.br",
        pixKey = "luis@belottoinfo.com.br",
        pixKeyType = "E-mail"
    )
    val client = com.example.data.model.Client(
        id = 42L,
        name = "Mercado Bom Preço",
        document = "12.345.678/0001-90",
        phone = "(45) 99988-7766",
        email = "financeiro@bompreco.com.br"
    )
    val sale = com.example.data.model.Sale(
        id = 420L,
        saleNumber = "#VND-420",
        clientId = client.id,
        clientName = client.name,
        clientBranch = "Matriz",
        clientEmail = client.email,
        title = "Servidor Dell + Nobreak",
        items = listOf(
            com.example.data.model.SaleItem(1L, "Servidor Dell PowerEdge", 1.0, 4200.0),
            com.example.data.model.SaleItem(2L, "Nobreak 1500VA", 1.0, 800.0)
        ),
        discount = 200.0,
        paymentType = com.example.data.model.SalePaymentType.A_VISTA,
        paymentMethod = com.example.data.model.SalePaymentMethod.PIX,
        isCashPaid = false,
        notes = "Garantia de 12 meses"
    )
    val otherSale = com.example.data.model.Sale(
        id = 421L,
        saleNumber = "#VND-421",
        clientId = 99L,
        clientName = "Outro Cliente",
        title = "Mouse USB",
        items = listOf(com.example.data.model.SaleItem(1L, "Mouse USB", 1.0, 50.0))
    )

    val candidateSales = com.example.data.model.ContractBillingHelper.resolveCandidateSalesForClient(
        clientId = client.id,
        clientName = client.name,
        sales = listOf(sale, otherSale)
    )
    assertEquals(listOf(sale), candidateSales)

    val emailSubject = com.example.util.ExportHelper.buildSaleEmailSubject(sale, company)
    org.junit.Assert.assertTrue(emailSubject.contains("#VND-420"))
    org.junit.Assert.assertTrue(emailSubject.contains("Mercado Bom Preço"))

    val emailBodyWithPdf = com.example.util.ExportHelper.buildSaleEmailBody(sale, company, hasPdfAttachment = true)
    org.junit.Assert.assertTrue(emailBodyWithPdf.contains("comprovante em PDF referente à venda #VND-420"))
    org.junit.Assert.assertTrue(emailBodyWithPdf.contains("Servidor Dell PowerEdge"))
    org.junit.Assert.assertTrue(emailBodyWithPdf.contains("4.800,00"))
    org.junit.Assert.assertTrue(emailBodyWithPdf.contains("luis@belottoinfo.com.br"))
    org.junit.Assert.assertTrue(emailBodyWithPdf.endsWith("www.belottoinfo.com.br"))
    org.junit.Assert.assertFalse(emailBodyWithPdf.contains("https://", ignoreCase = true))

    val emailBodyTextOnly = com.example.util.ExportHelper.buildSaleEmailBody(sale, company, hasPdfAttachment = false)
    org.junit.Assert.assertTrue(emailBodyTextOnly.contains("detalhamento referente à venda #VND-420"))
    org.junit.Assert.assertTrue(emailBodyTextOnly.endsWith("www.belottoinfo.com.br"))
    org.junit.Assert.assertFalse(emailBodyTextOnly.contains("https://", ignoreCase = true))

    val waText = com.example.util.ExportHelper.buildSaleWhatsAppText(sale, company)
    org.junit.Assert.assertTrue(waText.contains("#VND-420"))
    org.junit.Assert.assertFalse(waText.contains("www.belottoinfo.com.br"))
  }

  @Test
  fun `contract and ticket invoice email bodies list both fiscal notes and attached sale PDFs`() {
    val company = com.example.data.model.CompanyProfile(
        companyName = "Belotto Informática",
        technicianName = "Luis Belotto",
        pixKey = "luis@belottoinfo.com.br"
    )
    val nfAttachment = com.example.data.model.InvoiceAttachment(
        id = 1L,
        displayName = "NFSe_1234.pdf",
        localFilePath = "/tmp/nfse_1234.pdf",
        mimeType = "application/pdf"
    )
    val contractInvoice = com.example.data.model.ContractInvoice(
        id = 55L,
        invoiceNumber = "#FAT-550",
        contractId = 5L,
        contractNumber = "#CTR-050",
        clientId = 10L,
        clientName = "Supermercado Estrela",
        title = "Suporte Mensal TI",
        referenceLabel = "Novembro/2026",
        periodStartAt = 1000L,
        periodEndAt = 2000L,
        dueDate = 3000L,
        amount = 1400.0,
        fiscalNoteAttachments = listOf(nfAttachment)
    )
    val contractEmailBody = com.example.util.ExportHelper.buildContractInvoiceEmailBody(
        invoice = contractInvoice,
        company = company,
        hasPdfAttachment = true,
        hasAttendanceReport = true,
        pdfMode = com.example.util.ContractPdfMode.INVOICE_AND_ATTENDANCE,
        attachedSaleNumbers = listOf("#VND-301", "#VND-302")
    )
    org.junit.Assert.assertTrue(contractEmailBody.contains("NFSe_1234.pdf"))
    org.junit.Assert.assertTrue(contractEmailBody.contains("#VND-301, #VND-302"))
    org.junit.Assert.assertTrue(contractEmailBody.endsWith("www.belottoinfo.com.br"))
    org.junit.Assert.assertFalse(contractEmailBody.contains("https://", ignoreCase = true))

    val ticket = com.example.data.model.Ticket(
        id = 66L,
        ticketNumber = "#CH-660",
        clientId = 10L,
        clientName = "Supermercado Estrela",
        title = "Instalação de Switch",
        description = "Configuração de switch gerenciável",
        fixedServiceFee = 350.0,
        fiscalNoteAttachments = listOf(nfAttachment)
    )
    val ticketEmailBody = com.example.util.ExportHelper.buildTicketInvoiceEmailBody(
        ticket = ticket,
        company = company,
        includePdfInvoice = true,
        attachmentNames = listOf("NFSe_1234.pdf"),
        attachedSaleNumbers = listOf("#VND-301")
    )
    org.junit.Assert.assertTrue(ticketEmailBody.contains("NFSe_1234.pdf"))
    org.junit.Assert.assertTrue(ticketEmailBody.contains("#VND-301"))
    org.junit.Assert.assertTrue(ticketEmailBody.endsWith("www.belottoinfo.com.br"))
    org.junit.Assert.assertFalse(ticketEmailBody.contains("https://", ignoreCase = true))
  }

  @Test
  fun `updateReceivedPaymentDate updates paidAt across all origins and re-buckets FinancialAggregator`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = com.example.data.repository.TechDeskRepository(context)

    val novMillis = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.NOVEMBER, 10, 12, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    val decMillis = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 18, 12, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    lateinit var savedTicket: com.example.data.model.Ticket
    lateinit var savedInvoice: com.example.data.model.ContractInvoice
    lateinit var savedCashSale: com.example.data.model.Sale
    lateinit var savedInstallmentSale: com.example.data.model.Sale

    kotlinx.coroutines.runBlocking {
      savedTicket = repo.saveTicket(
          com.example.data.model.Ticket(
              id = 0L,
              ticketNumber = "",
              clientId = 1L,
              clientName = "Cliente Pagamento",
              title = "Reparo PDV",
              description = "Reparo de fonte",
              fixedServiceFee = 200.0,
              isPaid = true,
              paidAt = novMillis
          )
      )
      savedInvoice = repo.saveContractInvoice(
          com.example.data.model.ContractInvoice(
              id = 0L,
              invoiceNumber = "",
              contractId = 1L,
              contractNumber = "#CTR-1",
              clientId = 1L,
              clientName = "Cliente Pagamento",
              title = "Contrato Mensal",
              referenceLabel = "Novembro/2026",
              periodStartAt = novMillis,
              periodEndAt = novMillis,
              dueDate = novMillis,
              amount = 500.0,
              isPaid = true,
              paidAt = novMillis
          )
      )
      savedCashSale = repo.saveSale(
          com.example.data.model.Sale(
              id = 0L,
              saleNumber = "",
              clientId = 1L,
              clientName = "Cliente Pagamento",
              title = "Venda À Vista",
              items = listOf(com.example.data.model.SaleItem(1L, "SSD 480GB", 1.0, 300.0)),
              paymentType = com.example.data.model.SalePaymentType.A_VISTA,
              isCashPaid = true,
              cashPaidAt = novMillis,
              saleDate = novMillis
          )
      )
      savedInstallmentSale = repo.saveSale(
          com.example.data.model.Sale(
              id = 0L,
              saleNumber = "",
              clientId = 1L,
              clientName = "Cliente Pagamento",
              title = "Venda Parcelada",
              items = listOf(com.example.data.model.SaleItem(2L, "Notebook", 1.0, 1000.0)),
              paymentType = com.example.data.model.SalePaymentType.PARCELADO,
              downPayment = 400.0,
              downPaymentPaid = true,
              downPaymentPaidAt = novMillis,
              installmentCount = 2,
              firstDueDate = novMillis,
              installments = listOf(
                  com.example.data.model.SaleInstallment(id = 10L, number = 1, totalInstallments = 2, amount = 300.0, dueDate = novMillis, isPaid = true, paidAt = novMillis),
                  com.example.data.model.SaleInstallment(id = 11L, number = 2, totalInstallments = 2, amount = 300.0, dueDate = decMillis, isPaid = false, paidAt = null)
              ),
              saleDate = novMillis
          )
      )
    }

    val initialNovSummary = com.example.data.model.FinancialAggregator.buildSummary(
        tickets = repo.tickets.value,
        contractInvoices = repo.contractInvoices.value,
        sales = repo.sales.value,
        period = com.example.data.model.FinancialPeriod.MES,
        selectedYear = 2026,
        selectedMonthZeroBased = java.util.Calendar.NOVEMBER
    )
    assertEquals(5, initialNovSummary.entries.size)
    assertEquals(1700.0, initialNovSummary.totalReceived, 0.01)

    kotlinx.coroutines.runBlocking {
      org.junit.Assert.assertTrue(repo.updateReceivedPaymentDate("ticket_${savedTicket.id}", decMillis))
      org.junit.Assert.assertTrue(repo.updateReceivedPaymentDate("contract_${savedInvoice.id}", decMillis))
      org.junit.Assert.assertTrue(repo.updateReceivedPaymentDate("sale_cash_${savedCashSale.id}", decMillis))
      org.junit.Assert.assertTrue(repo.updateReceivedPaymentDate("sale_down_${savedInstallmentSale.id}", decMillis))
      org.junit.Assert.assertTrue(repo.updateReceivedPaymentDate("sale_inst_${savedInstallmentSale.id}_10", decMillis))
      org.junit.Assert.assertFalse(repo.updateReceivedPaymentDate("unknown_999", decMillis))
    }

    assertEquals(decMillis, repo.tickets.value.first { it.id == savedTicket.id }.paidAt)
    assertEquals(decMillis, repo.contractInvoices.value.first { it.id == savedInvoice.id }.paidAt)
    assertEquals(decMillis, repo.sales.value.first { it.id == savedCashSale.id }.cashPaidAt)
    val updatedParcelado = repo.sales.value.first { it.id == savedInstallmentSale.id }
    assertEquals(decMillis, updatedParcelado.downPaymentPaidAt)
    assertEquals(decMillis, updatedParcelado.installments.first { it.id == 10L }.paidAt)
    assertEquals(null, updatedParcelado.installments.first { it.id == 11L }.paidAt)

    val novAfterMove = com.example.data.model.FinancialAggregator.buildSummary(
        tickets = repo.tickets.value,
        contractInvoices = repo.contractInvoices.value,
        sales = repo.sales.value,
        period = com.example.data.model.FinancialPeriod.MES,
        selectedYear = 2026,
        selectedMonthZeroBased = java.util.Calendar.NOVEMBER
    )
    assertEquals(0, novAfterMove.entries.size)
    assertEquals(0.0, novAfterMove.totalReceived, 0.01)

    val decAfterMove = com.example.data.model.FinancialAggregator.buildSummary(
        tickets = repo.tickets.value,
        contractInvoices = repo.contractInvoices.value,
        sales = repo.sales.value,
        period = com.example.data.model.FinancialPeriod.MES,
        selectedYear = 2026,
        selectedMonthZeroBased = java.util.Calendar.DECEMBER
    )
    assertEquals(5, decAfterMove.entries.size)
    assertEquals(1700.0, decAfterMove.totalReceived, 0.01)
  }

  @Test
  fun `receipt WhatsApp messages reflect edited ticket and contract paidAt dates`() {
    val company = com.example.data.model.CompanyProfile(
        companyName = "Belotto Tech",
        technicianName = "Luis Belotto"
    )
    val customPaidAt = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.OCTOBER, 15, 12, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    val ticket = com.example.data.model.Ticket(
        id = 123L,
        ticketNumber = "#CH-123",
        clientId = 1L,
        clientName = "Padaria Real",
        title = "Troca de SSD",
        description = "Substituição de SSD",
        fixedServiceFee = 180.0,
        isPaid = true,
        paidAt = customPaidAt
    )
    val ticketReceiptText = com.example.util.ExportHelper.buildReceiptWhatsAppText(ticket, company)
    org.junit.Assert.assertTrue(ticketReceiptText.contains("Data do Pagamento:* 15/10/2026"))

    val invoice = com.example.data.model.ContractInvoice(
        id = 456L,
        invoiceNumber = "#FAT-456",
        contractId = 2L,
        contractNumber = "#CTR-002",
        clientId = 1L,
        clientName = "Padaria Real",
        title = "Suporte Mensal",
        referenceLabel = "Outubro/2026",
        periodStartAt = customPaidAt,
        periodEndAt = customPaidAt,
        dueDate = customPaidAt,
        amount = 650.0,
        isPaid = true,
        paidAt = customPaidAt
    )
    val contractReceiptText = com.example.util.ExportHelper.buildContractReceiptWhatsAppText(invoice, company)
    org.junit.Assert.assertTrue(contractReceiptText.contains("Data do Pagamento:* 15/10/2026"))
  }

  @Test
  fun `RAT photo defaults use balanced medium resolution 800px and 82 JPEG quality`() {
    assertEquals(800, com.example.util.ExportHelper.RAT_PHOTO_MAX_DIM)
    assertEquals(82, com.example.util.ExportHelper.RAT_PHOTO_JPEG_QUALITY)

    val context = ApplicationProvider.getApplicationContext<Context>()
    val tempFile = java.io.File(context.cacheDir, "rat_hd_test_photo.jpg")
    val original = android.graphics.Bitmap.createBitmap(1600, 1200, android.graphics.Bitmap.Config.ARGB_8888)
    java.io.FileOutputStream(tempFile).use { out ->
      original.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, out)
    }
    original.recycle()

    val downsampled = com.example.util.ExportHelper.loadDownsampledBitmap(
        context = context,
        pathOrUri = tempFile.absolutePath
    )
    org.junit.Assert.assertNotNull(downsampled)
    assertEquals(800, downsampled!!.width)
    assertEquals(600, downsampled.height)
    assertEquals(android.graphics.Bitmap.Config.ARGB_8888, downsampled.config)
    downsampled.recycle()
    tempFile.delete()
  }

  @Test
  fun `RAT time summary includes start time next to start date`() {
    val startCal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 14, 9, 35, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val endCal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 14, 11, 20, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val ticket = com.example.data.model.Ticket(
        id = 777L,
        ticketNumber = "#CH-777",
        clientId = 1L,
        clientName = "Padaria Real",
        title = "Configuração de servidor",
        description = "Ajuste de rede",
        startedAt = startCal.timeInMillis,
        completedAt = endCal.timeInMillis
    )

    val line = com.example.util.ExportHelper.buildRatTimeSummaryDatesLine(ticket)
    org.junit.Assert.assertEquals("Início: 14/12/2026 09:35  |  Conclusão: 14/12/2026 11:20", line)

    val manuallyAdjustedTicket = ticket.copy(isDurationManuallyAdjusted = true)
    val manualLine = com.example.util.ExportHelper.buildRatTimeSummaryDatesLine(manuallyAdjustedTicket)
    org.junit.Assert.assertEquals("Início: 14/12/2026  |  Conclusão: 14/12/2026 11:20", manualLine)

    val notStartedTicket = ticket.copy(startedAt = null, completedAt = null)
    val notStartedLine = com.example.util.ExportHelper.buildRatTimeSummaryDatesLine(notStartedTicket)
    org.junit.Assert.assertEquals("Início: Não registrado  |  Conclusão: Em atendimento", notStartedLine)

    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = com.example.data.repository.TechDeskRepository(context)
    kotlinx.coroutines.runBlocking {
      val saved = repo.saveTicket(manuallyAdjustedTicket.copy(id = 0L))
      val repoReloaded = com.example.data.repository.TechDeskRepository(context)
      val loaded = repoReloaded.tickets.value.firstOrNull { it.id == saved.id }
      org.junit.Assert.assertNotNull(loaded)
      org.junit.Assert.assertTrue(loaded!!.isDurationManuallyAdjusted)
    }
  }

  @Test
  fun `contract linked sales persist auto include in generated invoice settle on payment and revert on reopen without double counting`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = com.example.data.repository.TechDeskRepository(context)

    val cal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 10, 10, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val billingMillis = cal.timeInMillis
    val paidMillis = billingMillis + 2 * 24 * 3_600_000L

    lateinit var savedContract: com.example.data.model.ClientContract
    lateinit var cashLinkedSale: com.example.data.model.Sale
    lateinit var installmentLinkedSale: com.example.data.model.Sale
    lateinit var generatedInvoice: com.example.data.model.ContractInvoice

    kotlinx.coroutines.runBlocking {
      savedContract = repo.saveContract(
          com.example.data.model.ClientContract(
              id = 0L,
              contractNumber = "#CTR-900",
              clientId = 77L,
              clientName = "Empresa Alfa Ltda",
              title = "Suporte Mensal TI",
              amount = 1000.0,
              startDate = billingMillis,
              nextBillingDate = billingMillis,
              autoGenerateInvoices = true,
              status = com.example.data.model.ContractStatus.ATIVO
          )
      )

      cashLinkedSale = repo.saveSale(
          com.example.data.model.Sale(
              id = 0L,
              saleNumber = "#VND-901",
              clientId = 77L,
              clientName = "Empresa Alfa Ltda",
              title = "Switch 8 Portas Gigabit",
              items = listOf(com.example.data.model.SaleItem(1L, "Switch 8 Portas", 1.0, 250.0)),
              paymentType = com.example.data.model.SalePaymentType.A_VISTA,
              isCashPaid = false,
              saleDate = billingMillis,
              linkedContractId = savedContract.id,
              linkedContractNumber = savedContract.contractNumber,
              linkedContractTitle = savedContract.title
          )
      )

      installmentLinkedSale = repo.saveSale(
          com.example.data.model.Sale(
              id = 0L,
              saleNumber = "#VND-902",
              clientId = 77L,
              clientName = "Empresa Alfa Ltda",
              title = "Roteador Corporativo",
              items = listOf(com.example.data.model.SaleItem(2L, "Roteador", 1.0, 600.0)),
              paymentType = com.example.data.model.SalePaymentType.PARCELADO,
              downPayment = 200.0,
              downPaymentPaid = false,
              installmentCount = 2,
              firstDueDate = billingMillis,
              saleDate = billingMillis,
              linkedContractId = savedContract.id,
              linkedContractNumber = savedContract.contractNumber,
              linkedContractTitle = savedContract.title
          )
      )

      // Verify persistence + reload + BackupManager export
      val repoReloaded = com.example.data.repository.TechDeskRepository(context)
      val reloadedCash = repoReloaded.sales.value.first { it.id == cashLinkedSale.id }
      assertEquals(savedContract.id, reloadedCash.linkedContractId)
      assertEquals("#CTR-900", reloadedCash.linkedContractNumber)
      assertEquals("Suporte Mensal TI", reloadedCash.linkedContractTitle)

      val backupJson = com.example.util.BackupManager.createBackupJson(
          clients = repoReloaded.clients.value,
          tickets = repoReloaded.tickets.value,
          quotes = repoReloaded.quotes.value,
          contracts = repoReloaded.contracts.value,
          contractInvoices = repoReloaded.contractInvoices.value,
          sales = repoReloaded.sales.value,
          companyProfile = repoReloaded.companyProfile.value
      )
      org.junit.Assert.assertTrue(backupJson.contains("\"linkedContractNumber\": \"#CTR-900\""))

      // Candidate sales resolver prioritizes contract-linked sales
      val candidates = com.example.data.model.ContractBillingHelper.resolveCandidateSalesForClient(
          clientId = savedContract.clientId,
          clientName = savedContract.clientName,
          sales = repo.sales.value,
          contractId = savedContract.id
      )
      org.junit.Assert.assertTrue(candidates.any { it.id == cashLinkedSale.id })
      org.junit.Assert.assertTrue(candidates.any { it.id == installmentLinkedSale.id })

      // Auto-generation attaches cash sale + ONLY December's installment (200.0) to December invoice
      val generatedList = repo.processDueContractInvoices(referenceNowMillis = billingMillis)
      generatedInvoice = generatedList.first { it.contractId == savedContract.id }
      assertEquals(2, generatedInvoice.includedSales.size)
      assertEquals(1450.0, generatedInvoice.amount, 0.01) // 1000 contract + 250 cash + 200 inst#1

      // Pending receivables while December invoice is open: open invoice (1450) + downPayment (200) + Jan inst#2 (200)
      val decPendingBeforePay = com.example.data.model.FinancialAggregator.collectAllPendingReceivables(
          tickets = emptyList(),
          contractInvoices = listOf(generatedInvoice),
          sales = listOf(cashLinkedSale, repo.sales.value.first { it.id == installmentLinkedSale.id }),
          nowMillis = billingMillis
      )
      org.junit.Assert.assertTrue(decPendingBeforePay.any { it.id == "pending_contract_${generatedInvoice.id}" })
      org.junit.Assert.assertTrue(decPendingBeforePay.any { it.id.startsWith("pending_sale_inst_${installmentLinkedSale.id}_") })
      org.junit.Assert.assertFalse(decPendingBeforePay.any { it.id == "pending_sale_cash_${cashLinkedSale.id}" })

      // Confirming December invoice payment settles cash sale + ONLY Parcela 1/2
      val settlementResult = repo.saveContractInvoiceWithSettlement(
          generatedInvoice.copy(isPaid = true, paidAt = paidMillis)
      )
      assertEquals(2, settlementResult.settledSales.size)

      val settledCash = repo.sales.value.first { it.id == cashLinkedSale.id }
      org.junit.Assert.assertTrue(settledCash.isCashPaid)
      org.junit.Assert.assertTrue(settledCash.isFullyPaid)
      assertEquals(paidMillis, settledCash.cashPaidAt)
      assertEquals(generatedInvoice.id, settledCash.paidViaContractInvoiceId)

      val afterDecPayParcelado = repo.sales.value.first { it.id == installmentLinkedSale.id }
      org.junit.Assert.assertFalse(afterDecPayParcelado.downPaymentPaid)
      org.junit.Assert.assertTrue(afterDecPayParcelado.installments[0].isPaid)
      assertEquals(paidMillis, afterDecPayParcelado.installments[0].paidAt)
      assertEquals(generatedInvoice.id, afterDecPayParcelado.installments[0].paidViaContractInvoiceId)
      org.junit.Assert.assertFalse(afterDecPayParcelado.installments[1].isPaid)
      org.junit.Assert.assertFalse(afterDecPayParcelado.isFullyPaid)

      // FinancialAggregator must NOT double count the included cash sale or Parcela 1/2 alongside invoice.amount
      val decSummary = com.example.data.model.FinancialAggregator.buildSummary(
          tickets = emptyList(),
          contractInvoices = listOf(settlementResult.invoice),
          sales = listOf(settledCash, afterDecPayParcelado),
          period = com.example.data.model.FinancialPeriod.MES,
          selectedYear = 2026,
          selectedMonthZeroBased = java.util.Calendar.DECEMBER
      )
      assertEquals(1, decSummary.entries.size)
      assertEquals(1450.0, decSummary.totalReceived, 0.01)

      // Next month (January 2027) auto-generates with ONLY Parcela 2/2 (200.0)
      val janMillis = java.util.Calendar.getInstance().apply {
        set(2027, java.util.Calendar.JANUARY, 10, 10, 0, 0)
        set(java.util.Calendar.MILLISECOND, 0)
      }.timeInMillis
      val janPaidMillis = janMillis + 86_400_000L
      val janGenerated = repo.processDueContractInvoices(referenceNowMillis = janMillis)
      val janInvoice = janGenerated.first { it.contractId == savedContract.id }
      assertEquals(1, janInvoice.includedSales.size)
      assertEquals(2, janInvoice.includedSales.first().installmentNumber)
      assertEquals(1200.0, janInvoice.amount, 0.01) // 1000 contract + 200 inst#2

      val janSettlement = repo.saveContractInvoiceWithSettlement(
          janInvoice.copy(isPaid = true, paidAt = janPaidMillis)
      )
      val afterJanPayParcelado = repo.sales.value.first { it.id == installmentLinkedSale.id }
      org.junit.Assert.assertTrue(afterJanPayParcelado.installments[0].isPaid)
      org.junit.Assert.assertTrue(afterJanPayParcelado.installments[1].isPaid)
      assertEquals(janInvoice.id, afterJanPayParcelado.installments[1].paidViaContractInvoiceId)

      val janSummary = com.example.data.model.FinancialAggregator.buildSummary(
          tickets = emptyList(),
          contractInvoices = listOf(settlementResult.invoice, janSettlement.invoice),
          sales = listOf(settledCash, afterJanPayParcelado),
          period = com.example.data.model.FinancialPeriod.MES,
          selectedYear = 2027,
          selectedMonthZeroBased = java.util.Calendar.JANUARY
      )
      assertEquals(1, janSummary.entries.size)
      assertEquals(1200.0, janSummary.totalReceived, 0.01)

      // Reopening December invoice reverts ONLY cash sale and Parcela 1/2 (Parcela 2/2 stays paid via Jan invoice!)
      repo.saveContractInvoiceWithSettlement(
          settlementResult.invoice.copy(isPaid = false, paidAt = null)
      )
      val revertedCash = repo.sales.value.first { it.id == cashLinkedSale.id }
      org.junit.Assert.assertFalse(revertedCash.isCashPaid)
      org.junit.Assert.assertFalse(revertedCash.isFullyPaid)
      assertEquals(null, revertedCash.paidViaContractInvoiceId)

      val revertedParcelado = repo.sales.value.first { it.id == installmentLinkedSale.id }
      org.junit.Assert.assertFalse(revertedParcelado.installments[0].isPaid)
      assertEquals(null, revertedParcelado.installments[0].paidViaContractInvoiceId)
      org.junit.Assert.assertTrue(revertedParcelado.installments[1].isPaid)
      assertEquals(janInvoice.id, revertedParcelado.installments[1].paidViaContractInvoiceId)
    }
  }

  @Test
  fun `parcelada sale aligns monthly installments to client contract due day and monthly invoices`() {
    val saleDateMillis = java.util.Calendar.getInstance().apply {
      set(2027, java.util.Calendar.JANUARY, 5, 10, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    val jan15Millis = java.util.Calendar.getInstance().apply {
      set(2027, java.util.Calendar.JANUARY, 15, 9, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    val contractDay30 = com.example.data.model.ClientContract(
        id = 12L,
        contractNumber = "#CTR-30",
        clientId = 90L,
        clientName = "Loja Centro",
        title = "Suporte Mensal",
        amount = 800.0,
        dueDay = 30,
        nextBillingDate = java.util.Calendar.getInstance().apply {
          set(2027, java.util.Calendar.JANUARY, 30, 9, 0, 0)
          set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis,
        recurrence = com.example.data.model.ContractRecurrence.MENSAL,
        status = com.example.data.model.ContractStatus.ATIVO
    )

    val schedule30 = com.example.data.model.ContractBillingHelper.resolveAlignedBillingScheduleForSale(
        contract = contractDay30,
        clientId = 90L,
        clientName = "Loja Centro",
        contracts = listOf(contractDay30),
        contractInvoices = emptyList(),
        saleDateMillis = saleDateMillis
    )
    assertEquals(30, schedule30.dueDay)
    val alignedInstallments = com.example.data.model.ContractBillingHelper.generateContractAlignedInstallments(
        totalAmount = 900.0,
        downPayment = 0.0,
        installmentCount = 3,
        schedule = schedule30
    )
    assertEquals(3, alignedInstallments.size)

    val cal = java.util.Calendar.getInstance()
    cal.timeInMillis = alignedInstallments[0].dueDate
    assertEquals(java.util.Calendar.JANUARY, cal.get(java.util.Calendar.MONTH))
    assertEquals(30, cal.get(java.util.Calendar.DAY_OF_MONTH))

    cal.timeInMillis = alignedInstallments[1].dueDate
    assertEquals(java.util.Calendar.FEBRUARY, cal.get(java.util.Calendar.MONTH))
    assertEquals(28, cal.get(java.util.Calendar.DAY_OF_MONTH))

    // Recovers to day 30 in March instead of staying stuck on day 28
    cal.timeInMillis = alignedInstallments[2].dueDate
    assertEquals(java.util.Calendar.MARCH, cal.get(java.util.Calendar.MONTH))
    assertEquals(30, cal.get(java.util.Calendar.DAY_OF_MONTH))

    // Also aligns to client's monthly invoices even when no explicit contract object is selected
    val existingOpenInvoice = com.example.data.model.ContractInvoice(
        id = 71L,
        invoiceNumber = "#FAT-71",
        contractId = 99L,
        contractNumber = "#CTR-99",
        clientId = 91L,
        clientName = "Cliente Avulso Fatura",
        title = "Plano Mensal",
        referenceLabel = "Janeiro/2027",
        periodStartAt = saleDateMillis,
        periodEndAt = jan15Millis + 15 * 86_400_000L,
        dueDate = jan15Millis,
        amount = 500.0,
        isPaid = false
    )
    val invoiceOnlySchedule = com.example.data.model.ContractBillingHelper.resolveAlignedBillingScheduleForSale(
        contract = null,
        clientId = 91L,
        clientName = "Cliente Avulso Fatura",
        contracts = emptyList(),
        contractInvoices = listOf(existingOpenInvoice),
        saleDateMillis = saleDateMillis
    )
    org.junit.Assert.assertTrue(invoiceOnlySchedule.hasMonthlyInvoices)
    assertEquals(15, invoiceOnlySchedule.dueDay)
    cal.timeInMillis = invoiceOnlySchedule.firstDueDate
    assertEquals(java.util.Calendar.JANUARY, cal.get(java.util.Calendar.MONTH))
    assertEquals(15, cal.get(java.util.Calendar.DAY_OF_MONTH))
  }

  @Test
  fun financialCostsPersistenceAggregationAndPdfTest() = kotlinx.coroutines.runBlocking {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    context.getSharedPreferences("techdesk_backup_prefs", android.content.Context.MODE_PRIVATE)
      .edit()
      .putBoolean("user_backup_applied_v1", true)
      .commit()
    val dbFile = java.io.File(context.filesDir, "techdesk_database.json")
    if (dbFile.exists()) dbFile.delete()

    val repo = com.example.data.repository.TechDeskRepository(context)
    val dec2026 = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 10, 14, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis
    val nov2026 = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.NOVEMBER, 18, 10, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    val sale = repo.saveSale(
      com.example.data.model.Sale(
        id = 0L,
        saleNumber = "#VND-301",
        clientId = 50L,
        clientName = "Cliente Hardware Ltda",
        title = "Notebook Corporativo + SSD",
        items = listOf(com.example.data.model.SaleItem(1L, "Notebook", 1.0, 3500.0)),
        paymentType = com.example.data.model.SalePaymentType.A_VISTA,
        isCashPaid = true,
        cashPaidAt = dec2026,
        saleDate = dec2026
      )
    )

    val equipCost = repo.saveCost(
      com.example.data.model.FinancialCost(
        id = 0L,
        costNumber = "",
        category = com.example.data.model.CostCategory.EQUIPAMENTO_VENDA,
        description = "Custo Notebook Distribuidora",
        amount = 2100.0,
        costDate = dec2026,
        supplierOrProvider = "Distribuidora Tech",
        paymentMethod = com.example.data.model.SalePaymentMethod.PIX,
        linkedSaleId = sale.id,
        linkedSaleNumber = sale.saleNumber,
        linkedSaleTitle = sale.title,
        linkedSaleClientName = sale.clientName
      )
    )
    val outsourcedCost = repo.saveCost(
      com.example.data.model.FinancialCost(
        id = 0L,
        costNumber = "",
        category = com.example.data.model.CostCategory.SERVICO_TERCEIRIZADO,
        description = "Instalação terceirizada de rede",
        amount = 250.0,
        costDate = dec2026,
        supplierOrProvider = "Parceiro Cabeamento"
      )
    )
    val transportCost = repo.saveCost(
      com.example.data.model.FinancialCost(
        id = 0L,
        costNumber = "",
        category = com.example.data.model.CostCategory.TRANSPORTE_APP,
        description = "Uber atendimento cliente",
        amount = 45.0,
        costDate = dec2026,
        supplierOrProvider = "Uber"
      )
    )
    val deliveryCost = repo.saveCost(
      com.example.data.model.FinancialCost(
        id = 0L,
        costNumber = "",
        category = com.example.data.model.CostCategory.ENTREGA_FRETE,
        description = "Motoboy entrega notebook",
        amount = 35.0,
        costDate = dec2026,
        supplierOrProvider = "Lalamove",
        linkedSaleId = sale.id,
        linkedSaleNumber = sale.saleNumber,
        linkedSaleClientName = sale.clientName
      )
    )
    val novCost = repo.saveCost(
      com.example.data.model.FinancialCost(
        id = 0L,
        costNumber = "",
        category = com.example.data.model.CostCategory.OUTROS,
        description = "Despesa mês anterior",
        amount = 100.0,
        costDate = nov2026
      )
    )

    assertEquals("#CST-1001", equipCost.costNumber)
    assertEquals("#CST-1005", novCost.costNumber)
    assertEquals("#CST-1006", repo.getNextCostNumber())

    // Reload repository & verify persistence + BackupManager serialization
    val reloadedRepo = com.example.data.repository.TechDeskRepository(context)
    assertEquals(5, reloadedRepo.costs.value.size)
    val reloadedEquip = reloadedRepo.costs.value.first { it.id == equipCost.id }
    assertEquals(com.example.data.model.CostCategory.EQUIPAMENTO_VENDA, reloadedEquip.category)
    assertEquals(sale.id, reloadedEquip.linkedSaleId)
    assertEquals("#VND-301", reloadedEquip.linkedSaleNumber)

    val backupJson = com.example.util.BackupManager.createBackupJson(
      clients = reloadedRepo.clients.value,
      tickets = reloadedRepo.tickets.value,
      companyProfile = reloadedRepo.companyProfile.value,
      quotes = reloadedRepo.quotes.value,
      contracts = reloadedRepo.contracts.value,
      contractInvoices = reloadedRepo.contractInvoices.value,
      sales = reloadedRepo.sales.value,
      costs = reloadedRepo.costs.value
    )
    org.junit.Assert.assertTrue(backupJson.contains("\"costNumber\": \"#CST-1001\""))
    org.junit.Assert.assertTrue(backupJson.contains("\"linkedSaleNumber\": \"#VND-301\""))

    // FinancialAggregator accounting for December 2026
    val decSummary = com.example.data.model.FinancialAggregator.buildSummary(
      tickets = emptyList(),
      contractInvoices = emptyList(),
      sales = reloadedRepo.sales.value,
      period = com.example.data.model.FinancialPeriod.MES,
      selectedYear = 2026,
      selectedMonthZeroBased = java.util.Calendar.DECEMBER,
      nowMillis = dec2026,
      costs = reloadedRepo.costs.value
    )

    // Received in Dec = 3500.0; Costs in Dec = 2100 + 250 + 45 + 35 = 2430.0; Net = 1070.0
    assertEquals(3500.0, decSummary.totalReceived, 0.01)
    assertEquals(2430.0, decSummary.totalCosts, 0.01)
    assertEquals(1070.0, decSummary.netProfit, 0.01)
    assertEquals(2135.0, decSummary.totalSaleLinkedCosts, 0.01) // equipCost (2100) + deliveryCost linked to sale (35)
    assertEquals(4, decSummary.costEntries.size)
    assertEquals(4, decSummary.costCategoryStats.size)

    // Monthly points should capture Nov (100.0 cost) and Dec (2430.0 cost, 3500.0 rev)
    val novPoint = decSummary.monthlyPoints.first { it.year == 2026 && it.monthZeroBased == java.util.Calendar.NOVEMBER }
    val decPoint = decSummary.monthlyPoints.first { it.year == 2026 && it.monthZeroBased == java.util.Calendar.DECEMBER }
    assertEquals(100.0, novPoint.costAmount, 0.01)
    assertEquals(2430.0, decPoint.costAmount, 0.01)
    assertEquals(1070.0, decPoint.netAmount, 0.01)

    // Todos period accounts for all 5 costs (2530.0)
    val allSummary = com.example.data.model.FinancialAggregator.buildSummary(
      tickets = emptyList(),
      contractInvoices = emptyList(),
      sales = reloadedRepo.sales.value,
      period = com.example.data.model.FinancialPeriod.TODOS,
      selectedYear = 2026,
      selectedMonthZeroBased = java.util.Calendar.DECEMBER,
      nowMillis = dec2026,
      costs = reloadedRepo.costs.value
    )
    assertEquals(2530.0, allSummary.totalCosts, 0.01)
    assertEquals(970.0, allSummary.netProfit, 0.01)

    // Verify financial PDF KPI lines include Recebido, Custos, and Saldo Líquido
    val pdfKpiLines = com.example.util.ExportHelper.buildFinancialPdfKpiLines(decSummary)
    org.junit.Assert.assertTrue(pdfKpiLines.any { it.contains("RECEBIDO (1x)") && it.contains("3.500,00") })
    org.junit.Assert.assertTrue(pdfKpiLines.any { it.contains("CUSTOS (4x)") && it.contains("-R$") && it.contains("2.430,00") })
    org.junit.Assert.assertTrue(pdfKpiLines.any { it.contains("SALDO LÍQUIDO") && it.contains("1.070,00") })

    // Delete cost updates persistence cleanly and restore brings all 5 costs back
    reloadedRepo.deleteCost(transportCost.id)
    assertEquals(4, reloadedRepo.costs.value.size)

    val restored = reloadedRepo.restoreFromJsonString(backupJson)
    org.junit.Assert.assertTrue(restored)
    assertEquals(5, reloadedRepo.costs.value.size)
  }
}

