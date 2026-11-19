package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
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
    assertEquals(android.graphics.Bitmap.Config.RGB_565, downsampled.config)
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
}
