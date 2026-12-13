package com.example

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.Ticket
import com.example.data.model.TicketPriority
import com.example.data.model.TicketStatus
import com.example.data.repository.TechDeskRepository
import com.example.util.BackupManager
import com.example.util.TimerService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TechDeskRobolectricTest {

    private lateinit var context: Application
    private lateinit var repository: TechDeskRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = TechDeskRepository(context)
    }

    @Test
    fun testTicketLaborCostCalculation() {
        val ticket = Ticket(
            ticketNumber = "#CH-TEST",
            clientId = 1L,
            clientName = "Cliente Teste",
            title = "Configuração de Rede",
            description = "Suporte",
            hourlyRate = 120.0,
            workedSeconds = 3600L, // 1 hour
            fixedServiceFee = 50.0,
            partsAndExpenses = 100.0
        )

        assertEquals(120.0, ticket.laborCost, 0.01)
        assertEquals(270.0, ticket.totalAmount, 0.01)
        assertEquals("01:00:00", ticket.formattedDuration)
    }

    @Test
    fun testCreateTicketWithImmediateTimerLaunch() = runBlocking {
        val customOpeningDate = System.currentTimeMillis() - 7200000L // 2 hours ago
        val newTicket = Ticket(
            ticketNumber = "#CH-9999",
            clientId = 1L,
            clientName = "Cliente Urgente",
            title = "Servidor Offline",
            description = "Iniciando atendimento imediato",
            priority = TicketPriority.CRITICA,
            status = TicketStatus.EM_ATENDIMENTO,
            createdAt = customOpeningDate,
            startedAt = System.currentTimeMillis(),
            workedSeconds = 0L
        )

        val saved = repository.saveTicket(newTicket)
        assertNotNull(saved)
        assertTrue(saved.id > 0)
        assertEquals(customOpeningDate, saved.createdAt)
        assertEquals(TicketStatus.EM_ATENDIMENTO, saved.status)

        // Verify timer service lifecycle in Robolectric
        val serviceController = Robolectric.buildService(TimerService::class.java)
        serviceController.create()

        val startIntent = Intent(context, TimerService::class.java).apply {
            action = TimerService.ACTION_START
            putExtra(TimerService.EXTRA_TICKET_ID, saved.id)
            putExtra(TimerService.EXTRA_TICKET_NUMBER, saved.ticketNumber)
            putExtra(TimerService.EXTRA_CLIENT_NAME, saved.clientName)
            putExtra(TimerService.EXTRA_INITIAL_SECONDS, saved.workedSeconds)
        }
        serviceController.get().onStartCommand(startIntent, 0, 1)

        val runningState = TimerService.timerState.value
        assertEquals(saved.id, runningState.ticketId)
        assertEquals("#CH-9999", runningState.ticketNumber)
        assertTrue(runningState.isRunning)

        // Pause timer
        val pauseIntent = Intent(context, TimerService::class.java).apply {
            action = TimerService.ACTION_PAUSE
        }
        serviceController.get().onStartCommand(pauseIntent, 0, 2)
        assertFalse(TimerService.timerState.value.isRunning)

        // Stop timer
        val stopIntent = Intent(context, TimerService::class.java).apply {
            action = TimerService.ACTION_STOP
        }
        serviceController.get().onStartCommand(stopIntent, 0, 3)
        assertNull(TimerService.timerState.value.ticketId)
    }

    @Test
    fun testPerformLocalBackup() = runBlocking {
        val (success, path) = BackupManager.performManualBackup(context)
        assertTrue(success)
        assertTrue(path.contains("belotto_tech_backup_"))
        assertTrue(path.endsWith(".json"))
    }

    @Test
    fun testWhatsAppRatSummaryTextFields() {
        val ticket = Ticket(
            id = 10L,
            ticketNumber = "#CH-1035",
            clientId = 1L,
            clientName = "Empresa Teste",
            title = "Troca de Roteador",
            description = "Rede instável",
            technicianNotes = "Roteador substituído e Wi-Fi reconfigurado.",
            workedSeconds = 1800L
        )
        val company = com.example.data.model.CompanyProfile(
            companyName = "Belotto Informática",
            technicianName = "Luis Belotto"
        )
        val ratText = com.example.util.ExportHelper.buildRatSummaryText(ticket, company)
        assertFalse(ratText.contains("Especializado"))
        assertTrue(ratText.contains("Descrição e solução:"))
        assertTrue(ratText.contains("Roteador substituído e Wi-Fi reconfigurado."))
        assertTrue(ratText.endsWith("Agradecemos a confiança!"))
        assertFalse(ratText.contains("www.belottoinfo.com.br"))
        assertFalse(ratText.contains("*Site:*"))
    }

    @Test
    fun testTimerServiceStickyRestartPreservesRunningTimer() {
        val serviceController = Robolectric.buildService(TimerService::class.java)
        serviceController.create()

        val startIntent = Intent(context, TimerService::class.java).apply {
            action = TimerService.ACTION_START
            putExtra(TimerService.EXTRA_TICKET_ID, 777L)
            putExtra(TimerService.EXTRA_TICKET_NUMBER, "#CH-1077")
            putExtra(TimerService.EXTRA_CLIENT_NAME, "Cliente Background")
            putExtra(TimerService.EXTRA_INITIAL_SECONDS, 120L)
        }
        serviceController.get().onStartCommand(startIntent, 0, 1)
        assertTrue(TimerService.timersMap.value[777L]?.isRunning == true)

        // Simulate Android START_STICKY restart with null intent
        serviceController.get().onStartCommand(null, 0, 2)
        val restored = TimerService.timersMap.value[777L]
        assertNotNull(restored)
        assertTrue(restored!!.isRunning)
        assertTrue(restored.seconds >= 120L)

        // Cleanup
        val stopIntent = Intent(context, TimerService::class.java).apply {
            action = TimerService.ACTION_STOP
            putExtra(TimerService.EXTRA_TICKET_ID, 777L)
        }
        serviceController.get().onStartCommand(stopIntent, 0, 3)
        assertFalse(TimerService.timersMap.value.containsKey(777L))
    }

    @Test
    fun testOpenInvoiceDetection() {
        val openWithValue = Ticket(
            ticketNumber = "#CH-2001",
            clientId = 1L,
            clientName = "Cliente A",
            title = "Manutenção",
            description = "Teste",
            hourlyRate = 120.0,
            workedSeconds = 3600L,
            isPaid = false,
            status = TicketStatus.CONCLUIDO
        )
        assertTrue(openWithValue.hasOpenInvoice)

        val paidTicket = openWithValue.copy(isPaid = true)
        assertFalse(paidTicket.hasOpenInvoice)

        val zeroValueTicket = openWithValue.copy(hourlyRate = 0.0, workedSeconds = 100L)
        assertFalse(zeroValueTicket.hasOpenInvoice)

        val cancelledTicket = openWithValue.copy(status = TicketStatus.CANCELADO)
        assertFalse(cancelledTicket.hasOpenInvoice)
    }

    @Test
    fun testClientBranchesPersistenceAndExports() = runBlocking {
        val client = com.example.data.model.Client(
            name = "Rede Supermercados Sul",
            document = "11.222.333/0001-44",
            branches = listOf("Loja 01 - Centro", "Filial 02 - Country")
        )
        val savedClient = repository.saveClient(client)
        assertEquals(listOf("Loja 01 - Centro", "Filial 02 - Country"), savedClient.branches)

        val ticket = Ticket(
            ticketNumber = "#CH-3001",
            clientId = savedClient.id,
            clientName = savedClient.name,
            clientBranch = "Filial 02 - Country",
            title = "Manutenção PDV",
            description = "Ajuste de impressora fiscal",
            technicianNotes = "Driver atualizado e testado.",
            workedSeconds = 1800L
        )
        val savedTicket = repository.saveTicket(ticket)

        // Reload repository from disk to confirm JSON round-trip
        val reloadedRepo = TechDeskRepository(context)
        val reloadedClient = reloadedRepo.clients.value.firstOrNull { it.id == savedClient.id }
        val reloadedTicket = reloadedRepo.tickets.value.firstOrNull { it.id == savedTicket.id }
        assertEquals(listOf("Loja 01 - Centro", "Filial 02 - Country"), reloadedClient?.branches)
        assertEquals("Filial 02 - Country", reloadedTicket?.clientBranch)

        val company = com.example.data.model.CompanyProfile()
        val ratText = com.example.util.ExportHelper.buildRatSummaryText(savedTicket, company)
        assertTrue(ratText.contains("Loja / Filial:* Filial 02 - Country"))

        val csv = com.example.util.ExportHelper.generateExcelCsv(context, listOf(savedTicket), mapOf(savedClient.id to savedClient))
        assertNotNull(csv)
        val csvContent = csv!!.readText()
        assertTrue(csvContent.contains("Loja_Filial"))
        assertTrue(csvContent.contains("Filial 02 - Country"))
    }

    @Test
    fun testWhatsAppShareIntentParsingAndClientMatching() {
        val clients = listOf(
            com.example.data.model.Client(
                id = 10L,
                name = "Mercado Central",
                phone = "(44) 99988-7766",
                branches = listOf("Loja 01 - Centro", "Loja 02 - Shopping"),
                customHourlyRate = 150.0
            ),
            com.example.data.model.Client(
                id = 20L,
                name = "Farmácia Saúde",
                phone = "(44) 98811-2233"
            )
        )

        // Case 1: Single WhatsApp text mentioning branch and printer issue
        val singleIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "Bom dia, na Loja 02 - Shopping a impressora fiscal travou e não imprime cupom"
            )
        }
        assertTrue(com.example.util.ShareIntentHelper.isShareIntent(singleIntent))
        val payload1 = com.example.util.ShareIntentHelper.extractPayloadAndMarkHandled(singleIntent)
        assertFalse(com.example.util.ShareIntentHelper.isShareIntent(singleIntent)) // Idempotent after mark handled

        val draft1 = com.example.util.ShareIntentHelper.buildDraft(
            rawText = payload1.rawText,
            subject = payload1.subject,
            clients = clients
        )
        assertEquals(10L, draft1.matchedClientId)
        assertEquals("Mercado Central", draft1.matchedClientName)
        assertEquals("Loja 02 - Shopping", draft1.matchedBranch)
        assertEquals(150.0, draft1.matchedHourlyRate ?: 0.0, 0.01)
        assertEquals("Impressoras & Periféricos", draft1.suggestedCategory)
        assertFalse(draft1.suggestedTitle.startsWith("Bom dia", ignoreCase = true))
        assertTrue(draft1.suggestedTitle.contains("impressora", ignoreCase = true))

        // Case 2: Multi-message WhatsApp forwarded thread with sender timestamp
        val multiText = """
            [14/11, 15:20] Farmácia Saúde: O computador do caixa não liga
            [14/11, 15:21] Farmácia Saúde: Precisamos com urgência
        """.trimIndent()
        val draft2 = com.example.util.ShareIntentHelper.buildDraft(
            rawText = multiText,
            clients = clients
        )
        assertEquals(20L, draft2.matchedClientId)
        assertEquals("Farmácia Saúde", draft2.matchedClientName)
        assertEquals("Hardware", draft2.suggestedCategory)
        assertTrue(draft2.suggestedTitle.contains("computador do caixa", ignoreCase = true))

        // Case 3: Image-only share without caption
        val draft3 = com.example.util.ShareIntentHelper.buildDraft(
            rawText = "",
            photoPaths = listOf("/tmp/photo1.jpg"),
            clients = clients
        )
        assertEquals("Chamado via WhatsApp (Foto anexa)", draft3.suggestedTitle)
        assertNull(draft3.matchedClientId)
        assertEquals(1, draft3.photoPaths.size)

        // Case 4: ACTION_PROCESS_TEXT (selecting text inside WhatsApp message)
        val processTextIntent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "Rede caiu na Loja 01 - Centro")
        }
        assertTrue(com.example.util.ShareIntentHelper.isShareIntent(processTextIntent))
        val payloadProcess = com.example.util.ShareIntentHelper.extractPayloadAndMarkHandled(processTextIntent, context)
        val draft4 = com.example.util.ShareIntentHelper.buildDraft(rawText = payloadProcess.rawText, clients = clients)
        assertEquals(10L, draft4.matchedClientId)
        assertEquals("Loja 01 - Centro", draft4.matchedBranch)
        assertEquals("Redes & Wi-Fi", draft4.suggestedCategory)

        // Case 5: ACTION_SEND_MULTIPLE with CharSequence ArrayList EXTRA_TEXT
        val multiSendIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putCharSequenceArrayListExtra(
                Intent.EXTRA_TEXT,
                arrayListOf("Boa tarde, servidor lento na Farmácia Saúde", "Sistema ERP travando")
            )
        }
        assertTrue(com.example.util.ShareIntentHelper.isShareIntent(multiSendIntent))
        val payloadMulti = com.example.util.ShareIntentHelper.extractPayloadAndMarkHandled(multiSendIntent, context)
        val draft5 = com.example.util.ShareIntentHelper.buildDraft(rawText = payloadMulti.rawText, clients = clients)
        assertEquals(20L, draft5.matchedClientId)
        assertEquals("Farmácia Saúde", draft5.matchedClientName)
    }

    @Test
    fun testGoogleDriveBackupFolderAndMultipartPayload() {
        assertEquals("Backup Belottotech", com.example.util.GoogleDriveBackupHelper.DRIVE_FOLDER_NAME)

        val query = com.example.util.GoogleDriveBackupHelper.buildFolderSearchQuery()
        assertTrue(query.contains("name='Backup Belottotech'"))
        assertTrue(query.contains("application/vnd.google-apps.folder"))
        assertTrue(query.contains("trashed=false"))

        val payloadBytes = com.example.util.GoogleDriveBackupHelper.buildMultipartUploadBody(
            fileName = "belotto_tech_backup_test.json",
            folderId = "folder_12345",
            fileBytes = """{"version":1}""".toByteArray(),
            boundary = "testboundary"
        )
        val payloadStr = String(payloadBytes)
        assertTrue(payloadStr.contains("--testboundary"))
        assertTrue(payloadStr.contains("\"name\":\"belotto_tech_backup_test.json\""))
        assertTrue(payloadStr.contains("\"parents\":[\"folder_12345\"]"))
        assertTrue(payloadStr.contains("""{"version":1}"""))

        com.example.util.GoogleDriveBackupHelper.setDriveEnabled(context, false)
        assertFalse(com.example.util.GoogleDriveBackupHelper.getStatus(context).isEnabled)
        com.example.util.GoogleDriveBackupHelper.setDriveEnabled(context, true)
        assertTrue(com.example.util.GoogleDriveBackupHelper.getStatus(context).isEnabled)
    }
}
