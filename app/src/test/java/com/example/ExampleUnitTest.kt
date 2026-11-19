package com.example

import com.example.data.model.Ticket
import com.example.data.model.TicketPriority
import com.example.data.model.TicketStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun ticket_financial_and_duration_calculation_isCorrect() {
        val ticket = Ticket(
            ticketNumber = "#CH-1001",
            clientId = 1L,
            clientName = "Cliente Teste",
            title = "Manutenção",
            description = "Troca de HD por SSD",
            hourlyRate = 120.0,
            workedSeconds = 5400L, // 1h 30m
            fixedServiceFee = 50.0,
            partsAndExpenses = 200.0,
            priority = TicketPriority.ALTA,
            status = TicketStatus.EM_ATENDIMENTO
        )

        // 1.5 hours * 120.0 = 180.0
        assertEquals(180.0, ticket.laborCost, 0.001)

        // 180.0 + 50.0 + 200.0 = 430.0
        assertEquals(430.0, ticket.totalAmount, 0.001)

        // 5400 seconds = 01:30:00
        assertEquals("01:30:00", ticket.formattedDuration)
    }
}
