package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.cloud.CloudSyncStatus
import com.example.data.cloud.FirestoreSyncMappers
import com.example.data.cloud.TeamRole
import com.example.data.cloud.WorkspaceInfo
import com.example.data.cloud.WorkspaceMemberInfo
import com.example.data.model.Client
import com.example.data.model.ClientContract
import com.example.data.model.CompanyProfile
import com.example.data.model.ContractInvoice
import com.example.data.model.CostCategory
import com.example.data.model.FinancialCost
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SalePaymentMethod
import com.example.data.model.SalePaymentType
import com.example.data.model.Ticket
import com.example.data.repository.TechDeskRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CloudSyncAndPermissionsTest {

    @Test
    fun `workspace role resolution grants ADMIN to owner or adminUids and MEMBER to team`() {
        val workspace = WorkspaceInfo(
            workspaceId = "ws_123",
            name = "Belotto Tech",
            ownerUid = "owner_1",
            inviteCode = "BLT-ABC123",
            memberUids = listOf("owner_1", "admin_2", "member_3"),
            adminUids = listOf("owner_1", "admin_2"),
            membersInfo = listOf(
                WorkspaceMemberInfo("owner_1", "Luis", "owner@belotto.com", TeamRole.ADMIN),
                WorkspaceMemberInfo("admin_2", "Socio", "admin@belotto.com", TeamRole.ADMIN),
                WorkspaceMemberInfo("member_3", "Tecnico", "tec@belotto.com", TeamRole.MEMBER)
            )
        )

        assertEquals(TeamRole.ADMIN, workspace.roleFor("owner_1"))
        assertTrue(workspace.roleFor("owner_1").isAdmin)
        assertEquals(TeamRole.ADMIN, workspace.roleFor("admin_2"))
        assertEquals(TeamRole.MEMBER, workspace.roleFor("member_3"))
        assertFalse(workspace.roleFor("member_3").isAdmin)
        assertEquals(TeamRole.ADMIN, TeamRole.fromRaw("admin"))
        assertEquals(TeamRole.MEMBER, TeamRole.fromRaw("unknown_role"))
    }

    @Test
    fun `firestore mappers produce valid rule-compliant payloads without DocumentId 'id' and enforce billing privacy`() {
        val members = listOf("uid_admin", "uid_member")
        val admins = listOf("uid_admin")

        val client = Client(id = 10L, name = "Mercado Sul", document = "12.345.678/0001-99")
        val clientMap = FirestoreSyncMappers.clientToMap(client, members, isCreate = true)
        assertFalse(clientMap.containsKey("id"))
        assertEquals(10L, clientMap["localId"])
        assertEquals(members, clientMap["memberUids"])
        assertTrue(clientMap.containsKey("createdAt"))
        assertTrue(clientMap.containsKey("updatedAt"))

        val clientUpdateMap = FirestoreSyncMappers.clientToMap(client, members, isCreate = false)
        assertFalse(clientUpdateMap.containsKey("createdAt"))
        assertTrue(clientUpdateMap.containsKey("updatedAt"))

        val ticket = Ticket(
            id = 20L,
            ticketNumber = "#CH-1020",
            clientId = 10L,
            clientName = "Mercado Sul",
            title = "Configurar Servidor",
            description = "Setup RAID",
            hourlyRate = 150.0,
            photos = listOf("/data/user/0/com.example/files/photo1.jpg")
        )
        val ticketMap = FirestoreSyncMappers.ticketToMap(ticket, members, isCreate = true)
        assertFalse(ticketMap.containsKey("id"))
        assertEquals("#CH-1020", ticketMap["ticketNumber"])
        assertEquals(members, ticketMap["memberUids"])

        val sale = Sale(
            id = 30L,
            saleNumber = "#VND-1030",
            clientId = 10L,
            clientName = "Mercado Sul",
            title = "Switch Gerenciavel",
            items = listOf(SaleItem(1L, "Switch 24p", 1.0, 1500.0)),
            paymentType = SalePaymentType.A_VISTA,
            paymentMethod = SalePaymentMethod.PIX
        )
        val saleMap = FirestoreSyncMappers.saleToMap(sale, admins, isCreate = true)
        assertFalse(saleMap.containsKey("id"))
        assertFalse(saleMap.containsKey("memberUids"))
        assertEquals(admins, saleMap["adminUids"])

        val cost = FinancialCost(
            id = 40L,
            costNumber = "#CST-1040",
            category = CostCategory.TRANSPORTE_APP,
            description = "Uber atendimento emergencial",
            amount = 28.5
        )
        val costMap = FirestoreSyncMappers.costToMap(cost, admins, isCreate = true)
        assertFalse(costMap.containsKey("id"))
        assertEquals(admins, costMap["adminUids"])

        val contract = ClientContract(
            id = 50L,
            contractNumber = "#CTR-1050",
            clientId = 10L,
            clientName = "Mercado Sul",
            title = "Suporte Mensal",
            amount = 900.0
        )
        val contractMap = FirestoreSyncMappers.contractToMap(contract, admins, isCreate = true)
        assertEquals(admins, contractMap["adminUids"])

        val invoice = ContractInvoice(
            id = 60L,
            invoiceNumber = "#FAT-1060",
            contractId = 50L,
            contractNumber = "#CTR-1050",
            clientId = 10L,
            clientName = "Mercado Sul",
            title = "Suporte Mensal",
            referenceLabel = "Dezembro/2026",
            periodStartAt = 1000L,
            periodEndAt = 2000L,
            dueDate = 3000L,
            amount = 900.0,
            isPaid = false
        )
        val invoiceMap = FirestoreSyncMappers.contractInvoiceToMap(invoice, admins, isCreate = true)
        assertEquals(admins, invoiceMap["adminUids"])

        val company = CompanyProfile(
            companyName = "Belotto Tech",
            document = "12.345.678/0001-99",
            pixKey = "chave-secreta-pix",
            bankInfo = "Banco Teste",
            defaultHourlyRate = 180.0,
            invoiceNotes = "Notas privadas"
        )
        val pubMap = FirestoreSyncMappers.companyPublicToMap(company, members, admins, isCreate = true)
        assertFalse(pubMap.containsKey("pixKey"))
        assertFalse(pubMap.containsKey("defaultHourlyRate"))
        assertEquals(members, pubMap["memberUids"])
        assertEquals(admins, pubMap["adminUids"])

        val privMap = FirestoreSyncMappers.billingPrivateToMap(company, admins, isCreate = true)
        assertEquals("chave-secreta-pix", privMap["pixKey"])
        assertEquals(180.0, privMap["defaultHourlyRate"] as Double, 0.01)
        assertEquals(admins, privMap["adminUids"])

        // When billing snapshots are withheld (MEMBER mode), private billing fields default to safe empty/zero values
        val memberProfile = FirestoreSyncMappers.mergeSnapshotsToCompanyProfile(
            publicDoc = null,
            billingDoc = null,
            includeBillingFields = false
        )
        assertEquals(0.0, memberProfile.defaultHourlyRate, 0.01)
        assertEquals("", memberProfile.pixKey)
        assertEquals("", memberProfile.bankInfo)
        assertEquals("", memberProfile.invoiceNotes)
    }

    @Test
    fun `repository clearRestrictedDataInMemory wipes financial and contract caches while keeping operational data and collision-safe IDs`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repo = TechDeskRepository(context)
        repo.useCollisionSafeIds = true

        val savedClient = repo.saveClient(Client(name = "Cliente Nuvem Test"))
        val savedTicket = repo.saveTicket(
            Ticket(
                ticketNumber = "#CH-9001",
                clientId = savedClient.id,
                clientName = savedClient.name,
                title = "Suporte Nuvem",
                description = "Teste"
            )
        )
        repo.saveContract(
            ClientContract(
                clientId = savedClient.id,
                clientName = savedClient.name,
                title = "Contrato Restrito",
                amount = 1000.0
            )
        )
        repo.saveSale(
            Sale(
                clientId = savedClient.id,
                clientName = savedClient.name,
                title = "Venda Restrita",
                items = listOf(SaleItem(1L, "Item", 1.0, 200.0))
            )
        )
        repo.saveCost(
            FinancialCost(
                category = CostCategory.EQUIPAMENTO_VENDA,
                description = "Custo Restrito",
                amount = 100.0
            )
        )

        val snapshot = repo.snapshotForMigration()
        assertTrue(snapshot.clients.any { it.id == savedClient.id })
        assertTrue(snapshot.tickets.any { it.id == savedTicket.id })
        assertTrue(snapshot.contracts.isNotEmpty())
        assertTrue(snapshot.sales.isNotEmpty())
        assertTrue(snapshot.costs.isNotEmpty())

        // Clearing restricted data in memory for MEMBER role wipes financial/contract flows
        repo.clearRestrictedDataInMemory()
        assertTrue(repo.contracts.value.isEmpty())
        assertTrue(repo.contractInvoices.value.isEmpty())
        assertTrue(repo.sales.value.isEmpty())
        assertTrue(repo.costs.value.isEmpty())

        // Operational data remains intact
        assertTrue(repo.clients.value.any { it.id == savedClient.id })
        assertTrue(repo.tickets.value.any { it.id == savedTicket.id })

        // Collision-safe IDs stay strictly distinct and monotonically above existing IDs
        val client2 = repo.saveClient(Client(name = "Segundo Cliente Nuvem"))
        assertTrue(client2.id > savedClient.id)
        assertNull(CloudSyncStatus.SYNCED.let { if (it == CloudSyncStatus.DISCONNECTED) "" else null })
    }
}
