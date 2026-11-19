package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.data.model.Client
import com.example.data.model.CompanyProfile
import com.example.data.model.Ticket
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExportHelper {

    private val currencyFormat = NumberFormat.getCurrencyInstance(Locale("pt", "BR"))
    private val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))
    private val shortDateFormat = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR"))

    fun formatMoney(amount: Double): String = currencyFormat.format(amount)

    private fun formatQuoteQty(qty: Double): String = if (qty % 1.0 == 0.0) {
        qty.toInt().toString()
    } else {
        String.format(Locale("pt", "BR"), "%.2f", qty)
    }

    /**
     * Loads the company logo in highest resolution with anti-aliasing and filter flags enabled.
     */
    fun getHighResLogoBitmap(context: Context, company: CompanyProfile): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inDither = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        company.logoFilePath?.let { path ->
            val logoFile = File(path)
            if (logoFile.exists()) {
                try {
                    val bmp = BitmapFactory.decodeFile(logoFile.absolutePath, options)
                    if (bmp != null) return bmp
                } catch (_: Exception) {}
            }
        }

        return try {
            BitmapFactory.decodeResource(context.resources, com.example.R.drawable.logo_belotto_horizontal, options)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Generates a professional PDF Invoice for a Ticket with custom logo, header, breakdown, PIX details.
     */
    fun generateInvoicePdf(
        context: Context,
        ticket: Ticket,
        client: Client?,
        company: CompanyProfile
    ): File? {
        return try {
            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            var page = document.startPage(pageInfo)
            var canvas: Canvas = page.canvas

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
                letterSpacing = 0f
                isLinearText = true
                isSubpixelText = true
            }
            var currentY = 40f
            val marginX = 40f
            val contentWidth = pageWidth - (marginX * 2)

            fun drawInvoiceTableHeader(c: Canvas, y: Float) {
                paint.color = Color.rgb(226, 232, 240)
                c.drawRect(marginX, y, marginX + contentWidth, y + 20f, paint)
                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 9f
                c.drawText("DESCRIÇÃO DO ITEM", marginX + 10f, y + 14f, paint)
                c.drawText("QTD / HORAS", marginX + 260f, y + 14f, paint)
                c.drawText("VALOR UNIT.", marginX + 370f, y + 14f, paint)
                c.drawText("TOTAL", marginX + 450f, y + 14f, paint)
                paint.typeface = Typeface.DEFAULT
                paint.color = Color.rgb(51, 65, 85)
            }

            fun startNewInvoicePage(withTableHeader: Boolean = false) {
                paint.color = Color.rgb(148, 163, 184)
                paint.textSize = 8f
                paint.typeface = Typeface.DEFAULT
                canvas.drawText("Fatura ${ticket.ticketNumber} • Página $pageNumber", marginX, pageHeight - 28f, paint)
                document.finishPage(page)

                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                currentY = 40f

                paint.color = Color.rgb(0, 119, 182)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 11f
                canvas.drawText("FATURA DE SERVIÇOS TÉCNICOS • OS: ${ticket.ticketNumber} (Continuação)", marginX, currentY + 12f, paint)
                currentY += 26f

                if (withTableHeader) {
                    drawInvoiceTableHeader(canvas, currentY)
                    currentY += 20f
                }
            }

            // 1. Company Logo (High-Res)
            var logoDrawn = false
            val logoBitmap: Bitmap? = getHighResLogoBitmap(context, company)
            var headerOffset = 0f

            if (logoBitmap != null) {
                try {
                    val targetHeight = 54f
                    val aspectRatio = logoBitmap.width.toFloat() / logoBitmap.height.toFloat()
                    val targetWidth = (targetHeight * aspectRatio).coerceIn(40f, 150f)
                    val destRect = RectF(marginX, currentY, marginX + targetWidth, currentY + targetHeight)
                    val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(logoBitmap, null, destRect, logoPaint)
                    logoDrawn = true
                    headerOffset = targetWidth + 14f
                } catch (_: Exception) {}
            }

            val headerTextX = if (logoDrawn) marginX + headerOffset else marginX

            paint.color = Color.rgb(0, 119, 182) // Belotto Blue Primary
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 15f
            canvas.drawText(company.companyName.uppercase(), headerTextX, currentY + 16f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("CNPJ/CPF: ${company.document} | Tel: ${company.phone}", headerTextX, currentY + 30f, paint)
            canvas.drawText("${company.email} | ${company.address}", headerTextX, currentY + 42f, paint)
            canvas.drawText("Responsável Técnico: ${company.technicianName}", headerTextX, currentY + 54f, paint)

            currentY += 78f

            // Dividing Brand Accent Bar
            paint.color = Color.rgb(0, 180, 216) // Belotto Cyan Accent
            paint.strokeWidth = 2f
            canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)

            currentY += 20f

            // 2. Invoice Document Header Box
            paint.color = Color.rgb(240, 249, 255) // Light Blue 50
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 52f, 6f, 6f, paint)

            paint.color = Color.rgb(0, 119, 182) // Belotto Blue Primary
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 13f
            canvas.drawText("FATURA DE SERVIÇOS TÉCNICOS • OS: ${ticket.ticketNumber}", marginX + 14f, currentY + 22f, paint)

            paint.color = Color.rgb(71, 85, 105)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            canvas.drawText("Emissão: ${dateFormat.format(Date())} | Status: ${ticket.status.label.uppercase()} | Pagamento: ${if (ticket.isPaid) "PAGO" else "PENDENTE"}", marginX + 14f, currentY + 38f, paint)

            currentY += 66f

            // 3. Client & Equipment Information
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 11f
            canvas.drawText("DADOS DO CLIENTE & EQUIPAMENTO", marginX, currentY, paint)

            currentY += 14f
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("Cliente: ${client?.name ?: ticket.clientName}", marginX, currentY, paint)
            client?.document?.let { if (it.isNotBlank()) canvas.drawText("CPF/CNPJ: $it", marginX + 260f, currentY, paint) }

            if (ticket.clientBranch.isNotBlank()) {
                currentY += 12f
                canvas.drawText("Loja / Filial: ${ticket.clientBranch}", marginX, currentY, paint)
            }

            currentY += 12f
            canvas.drawText("Telefone: ${client?.phone ?: ticket.clientPhone} | E-mail: ${client?.email ?: ticket.clientEmail}", marginX, currentY, paint)

            currentY += 12f
            val equipStr = if (ticket.equipment.isNotBlank()) ticket.equipment else "Não informado"
            canvas.drawText("Equipamento: $equipStr | Categoria: ${ticket.category}", marginX, currentY, paint)

            currentY += 12f
            canvas.drawText("Problema: ${ticket.title}", marginX, currentY, paint)

            currentY += 24f

            // 4. Financial Breakdown Table
            drawInvoiceTableHeader(canvas, currentY)
            currentY += 20f

            // Row 1: Labor (only when hours are recorded on the ticket)
            if (ticket.workedSeconds > 0L && (ticket.hourlyRate > 0.0 || ticket.laborCost > 0.0 || ticket.fixedServiceFee <= 0.0)) {
                val hours = ticket.workedSeconds / 3600.0
                val laborDesc = "Mão de Obra Especializada TI"
                val laborQty = String.format(Locale("pt", "BR"), "%.2fh (%s)", hours, ticket.formattedDuration)
                canvas.drawText(laborDesc, marginX + 10f, currentY + 14f, paint)
                canvas.drawText(laborQty, marginX + 260f, currentY + 14f, paint)
                canvas.drawText(formatMoney(ticket.hourlyRate) + "/h", marginX + 370f, currentY + 14f, paint)
                canvas.drawText(formatMoney(ticket.laborCost), marginX + 450f, currentY + 14f, paint)
                currentY += 20f
            }

            // Row 2: Service Value (pull individual Quote service items when available)
            if (ticket.fixedServiceFee > 0.0) {
                if (ticket.quoteItems.isNotEmpty()) {
                    ticket.quoteItems.forEach { item ->
                        val textPaint = TextPaint(paint).apply {
                            isAntiAlias = true
                            isSubpixelText = true
                            isLinearText = true
                            letterSpacing = 0f
                            textSize = 9f
                            color = Color.rgb(51, 65, 85)
                        }
                        val descText = item.description.ifBlank { "Serviço técnico" }
                        val layout = StaticLayout.Builder.obtain(descText, 0, descText.length, textPaint, 238)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setLineSpacing(1.0f, 1.1f)
                            .setIncludePad(false)
                            .build()
                        val rowHeight = maxOf(20f, layout.height + 10f)
                        if (currentY + rowHeight > pageHeight - 75f) {
                            startNewInvoicePage(withTableHeader = true)
                        }
                        canvas.save()
                        canvas.translate(marginX + 10f, currentY + 5f)
                        layout.draw(canvas)
                        canvas.restore()

                        paint.typeface = Typeface.DEFAULT
                        paint.textSize = 9f
                        paint.color = Color.rgb(51, 65, 85)
                        canvas.drawText("${formatQuoteQty(item.quantity)} un", marginX + 260f, currentY + 14f, paint)
                        canvas.drawText(formatMoney(item.unitPrice), marginX + 370f, currentY + 14f, paint)
                        canvas.drawText(formatMoney(item.subtotal), marginX + 450f, currentY + 14f, paint)
                        currentY += rowHeight
                    }
                    if (ticket.quoteDiscount > 0.0) {
                        if (currentY + 20f > pageHeight - 75f) startNewInvoicePage(withTableHeader = true)
                        paint.color = Color.rgb(100, 116, 139)
                        canvas.drawText("Desconto (${ticket.sourceQuoteNumber ?: "Orçamento"})", marginX + 10f, currentY + 14f, paint)
                        canvas.drawText("-", marginX + 260f, currentY + 14f, paint)
                        canvas.drawText("-", marginX + 370f, currentY + 14f, paint)
                        paint.color = Color.rgb(220, 38, 38)
                        canvas.drawText("-${formatMoney(ticket.quoteDiscount)}", marginX + 450f, currentY + 14f, paint)
                        paint.color = Color.rgb(51, 65, 85)
                        currentY += 20f
                    }
                    val diff = ticket.fixedServiceFee - ticket.quoteNetTotal
                    if (kotlin.math.abs(diff) > 0.01) {
                        if (currentY + 20f > pageHeight - 75f) startNewInvoicePage(withTableHeader = true)
                        canvas.drawText("Ajuste Valor por Serviço", marginX + 10f, currentY + 14f, paint)
                        canvas.drawText("1 un", marginX + 260f, currentY + 14f, paint)
                        canvas.drawText(formatMoney(diff), marginX + 370f, currentY + 14f, paint)
                        canvas.drawText(formatMoney(diff), marginX + 450f, currentY + 14f, paint)
                        currentY += 20f
                    }
                } else {
                    if (currentY + 20f > pageHeight - 75f) startNewInvoicePage(withTableHeader = true)
                    canvas.drawText("Valor por Serviço (${ticket.title.take(26)})", marginX + 10f, currentY + 14f, paint)
                    canvas.drawText("1 un", marginX + 260f, currentY + 14f, paint)
                    canvas.drawText(formatMoney(ticket.fixedServiceFee), marginX + 370f, currentY + 14f, paint)
                    canvas.drawText(formatMoney(ticket.fixedServiceFee), marginX + 450f, currentY + 14f, paint)
                    currentY += 20f
                }
            }

            // Row 3: Parts & Expenses (if any)
            if (ticket.partsAndExpenses > 0) {
                if (currentY + 20f > pageHeight - 75f) startNewInvoicePage(withTableHeader = true)
                val partsDesc = if (ticket.partsDescription.isNotBlank()) "Peças: ${ticket.partsDescription}" else "Peças e Insumos Substituídos"
                canvas.drawText(partsDesc, marginX + 10f, currentY + 14f, paint)
                canvas.drawText("1 un", marginX + 260f, currentY + 14f, paint)
                canvas.drawText(formatMoney(ticket.partsAndExpenses), marginX + 370f, currentY + 14f, paint)
                canvas.drawText(formatMoney(ticket.partsAndExpenses), marginX + 450f, currentY + 14f, paint)
                currentY += 20f
            }

            // Table Bottom Line
            paint.color = Color.rgb(203, 213, 225)
            canvas.drawLine(marginX, currentY + 4f, marginX + contentWidth, currentY + 4f, paint)

            currentY += 24f
            if (currentY + 150f > pageHeight - 50f) {
                startNewInvoicePage(withTableHeader = false)
            }

            // 5. Total Amount Highlight Card
            paint.color = Color.rgb(240, 249, 255) // Light Blue 50
            canvas.drawRoundRect(marginX + 280f, currentY, marginX + contentWidth, currentY + 46f, 8f, 8f, paint)

            paint.color = Color.rgb(3, 105, 161)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("VALOR TOTAL DA FATURA:", marginX + 295f, currentY + 18f, paint)

            paint.color = Color.rgb(2, 132, 199)
            paint.textSize = 18f
            canvas.drawText(formatMoney(ticket.totalAmount), marginX + 295f, currentY + 38f, paint)

            currentY += 60f

            // 6. PIX & Payment Details Box
            paint.color = Color.rgb(248, 250, 252)
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 68f, 8f, 8f, paint)

            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("DADOS PARA PAGAMENTO VIA PIX / TRANSFERÊNCIA", marginX + 14f, currentY + 18f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("Chave PIX (${company.pixKeyType}): ${company.pixKey}", marginX + 14f, currentY + 34f, paint)
            canvas.drawText("Favorecido: ${company.companyName} | Banco: ${company.bankInfo}", marginX + 14f, currentY + 48f, paint)
            canvas.drawText("Envie o comprovante para: ${company.phone} ou ${company.email}", marginX + 14f, currentY + 60f, paint)

            currentY += 86f

            // 7. Solução Aplicada (if any)
            if (ticket.technicianNotes.isNotBlank() || ticket.solutionNotes.isNotBlank()) {
                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 9f
                canvas.drawText("SOLUÇÃO APLICADA:", marginX, currentY, paint)

                currentY += 12f
                paint.typeface = Typeface.DEFAULT
                paint.color = Color.rgb(71, 85, 105)
                val notes = listOfNotNull(
                    ticket.technicianNotes.takeIf { it.isNotBlank() },
                    ticket.solutionNotes.takeIf { it.isNotBlank() && it != ticket.technicianNotes }
                ).joinToString(" | ")
                canvas.drawText(notes.take(120), marginX, currentY, paint)
                currentY += 24f
            }

            // 8. Footer & Warranty Terms
            paint.color = Color.rgb(148, 163, 184)
            paint.textSize = 8f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText(company.invoiceNotes, marginX, pageHeight - 40f, paint)
            canvas.drawText("Documento gerado eletronicamente por Belotto Tech em ${dateFormat.format(Date())}", marginX, pageHeight - 28f, paint)

            document.finishPage(page)

            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val invoiceFile = File(exportDir, "Fatura_${ticket.ticketNumber.replace("#", "")}.pdf")
            FileOutputStream(invoiceFile).use { out ->
                document.writeTo(out)
            }
            document.close()
            invoiceFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Generates a Productivity & Services PDF Report.
     */
    fun generateProductivityPdf(
        context: Context,
        tickets: List<Ticket>,
        company: CompanyProfile,
        periodLabel: String
    ): File? {
        return try {
            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            var page = document.startPage(pageInfo)
            var canvas: Canvas = page.canvas

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
                letterSpacing = 0f
                isLinearText = true
                isSubpixelText = true
            }
            var currentY = 40f
            val marginX = 40f
            val contentWidth = pageWidth - (marginX * 2)

            fun drawFooter(c: Canvas, pNum: Int) {
                paint.color = Color.rgb(148, 163, 184)
                paint.textSize = 8f
                paint.typeface = Typeface.DEFAULT
                c.drawLine(marginX, pageHeight - 32f, marginX + contentWidth, pageHeight - 32f, paint)
                c.drawText("Belotto Informática • Relatório de Produtividade • $periodLabel", marginX, pageHeight - 20f, paint)
                val pStr = "Página $pNum"
                val pWidth = paint.measureText(pStr)
                c.drawText(pStr, marginX + contentWidth - pWidth, pageHeight - 20f, paint)
            }

            fun drawTableHeader(c: Canvas, y: Float) {
                paint.color = Color.rgb(226, 232, 240)
                c.drawRect(marginX, y, marginX + contentWidth, y + 18f, paint)

                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 8f
                c.drawText("CHAMADO", marginX + 6f, y + 12f, paint)
                c.drawText("CLIENTE", marginX + 65f, y + 12f, paint)
                c.drawText("CATEGORIA", marginX + 210f, y + 12f, paint)
                c.drawText("TEMPO", marginX + 300f, y + 12f, paint)
                c.drawText("STATUS", marginX + 360f, y + 12f, paint)
                c.drawText("TOTAL", marginX + 440f, y + 12f, paint)
            }

            // 1. Company Logo (High-Res)
            var logoDrawn = false
            val logoBitmap: Bitmap? = getHighResLogoBitmap(context, company)
            var headerOffset = 0f

            if (logoBitmap != null) {
                try {
                    val targetHeight = 54f
                    val aspectRatio = logoBitmap.width.toFloat() / logoBitmap.height.toFloat()
                    val targetWidth = (targetHeight * aspectRatio).coerceIn(40f, 150f)
                    val destRect = RectF(marginX, currentY, marginX + targetWidth, currentY + targetHeight)
                    val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(logoBitmap, null, destRect, logoPaint)
                    logoDrawn = true
                    headerOffset = targetWidth + 14f
                } catch (_: Exception) {}
            }

            val headerTextX = if (logoDrawn) marginX + headerOffset else marginX

            // Header
            paint.color = Color.rgb(0, 119, 182) // Belotto Blue Primary
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 14f
            canvas.drawText("RELATÓRIO DE PRODUTIVIDADE & SERVIÇOS", headerTextX, currentY + 16f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(71, 85, 105)
            canvas.drawText("${company.companyName.uppercase()} | Técnico: ${company.technicianName}", headerTextX, currentY + 30f, paint)
            canvas.drawText("Período: $periodLabel", headerTextX, currentY + 42f, paint)
            canvas.drawText("Gerado em: ${dateFormat.format(Date())}", headerTextX, currentY + 53f, paint)

            currentY += 66f

            // Dividing Brand Accent Bar
            paint.color = Color.rgb(0, 180, 216)
            paint.strokeWidth = 2f
            canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)

            currentY += 16f

            // Metrics Summary Cards
            val totalTickets = tickets.size
            val completedTickets = tickets.count { it.status.name == "CONCLUIDO" }
            val inProgressTickets = tickets.count { it.status.name == "EM_ATENDIMENTO" }
            val totalSeconds = tickets.sumOf { it.workedSeconds }
            val totalLabor = tickets.sumOf { it.laborCost }
            val totalParts = tickets.sumOf { it.partsAndExpenses }
            val totalRevenue = tickets.sumOf { it.totalAmount }

            val totalHours = totalSeconds / 3600
            val totalMinutes = (totalSeconds % 3600) / 60

            paint.color = Color.rgb(241, 245, 249)
            canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 54f, paint)

            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("Total Chamados: $totalTickets", marginX + 14f, currentY + 20f, paint)
            canvas.drawText("Concluídos: $completedTickets", marginX + 140f, currentY + 20f, paint)
            canvas.drawText("Em Andamento: $inProgressTickets", marginX + 240f, currentY + 20f, paint)
            canvas.drawText("Horas TI: ${totalHours}h ${totalMinutes}m", marginX + 370f, currentY + 20f, paint)

            paint.color = Color.rgb(2, 132, 199)
            canvas.drawText("Mão de Obra: ${formatMoney(totalLabor)}", marginX + 14f, currentY + 40f, paint)
            canvas.drawText("Peças: ${formatMoney(totalParts)}", marginX + 180f, currentY + 40f, paint)
            canvas.drawText("Faturamento Total: ${formatMoney(totalRevenue)}", marginX + 320f, currentY + 40f, paint)

            currentY += 70f

            // Table Header on Page 1
            drawTableHeader(canvas, currentY)
            currentY += 18f

            tickets.forEachIndexed { index, ticket ->
                val hasBranch = ticket.clientBranch.isNotBlank()
                val rowHeight = if (hasBranch) 25f else 18f
                if (currentY + rowHeight > pageHeight - 45f) {
                    drawFooter(canvas, pageNumber)
                    document.finishPage(page)

                    pageNumber++
                    pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                    page = document.startPage(pageInfo)
                    canvas = page.canvas
                    currentY = 40f

                    // Continuation header
                    paint.color = Color.rgb(0, 119, 182)
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 11f
                    canvas.drawText("RELATÓRIO DE PRODUTIVIDADE & SERVIÇOS (Continuação)", marginX, currentY + 12f, paint)

                    paint.typeface = Typeface.DEFAULT
                    paint.textSize = 8.5f
                    paint.color = Color.rgb(71, 85, 105)
                    canvas.drawText("${company.companyName.uppercase()} • Período: $periodLabel", marginX, currentY + 24f, paint)

                    currentY += 32f

                    paint.color = Color.rgb(0, 180, 216)
                    paint.strokeWidth = 1.5f
                    canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)

                    currentY += 10f
                    drawTableHeader(canvas, currentY)
                    currentY += 18f
                }

                if (index % 2 == 1) {
                    paint.color = Color.rgb(248, 250, 252)
                    canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + rowHeight, paint)
                }

                val line1Y = currentY + 13f
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8f
                paint.color = Color.rgb(51, 65, 85)
                canvas.drawText(ticket.ticketNumber, marginX + 6f, line1Y, paint)
                canvas.drawText(ticket.clientName.take(24), marginX + 65f, line1Y, paint)
                canvas.drawText(ticket.category.take(16), marginX + 210f, line1Y, paint)
                canvas.drawText(ticket.formattedDuration, marginX + 300f, line1Y, paint)
                canvas.drawText(ticket.status.label, marginX + 360f, line1Y, paint)
                canvas.drawText(formatMoney(ticket.totalAmount), marginX + 440f, line1Y, paint)
                if (hasBranch) {
                    paint.color = Color.rgb(2, 132, 199)
                    paint.textSize = 7f
                    canvas.drawText("Loja/Filial: ${ticket.clientBranch.take(36)}", marginX + 65f, currentY + 22f, paint)
                }
                currentY += rowHeight
            }

            drawFooter(canvas, pageNumber)
            document.finishPage(page)

            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val reportFile = File(exportDir, "Relatorio_Produtividade_${System.currentTimeMillis()}.pdf")
            FileOutputStream(reportFile).use { out ->
                document.writeTo(out)
            }
            document.close()
            reportFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Generates a detailed Client Attendance PDF Report with multi-page support.
     * Prevents text truncation or clipping across page boundaries.
     */
    fun generateClientAttendancePdf(
        context: Context,
        client: Client,
        tickets: List<Ticket>,
        company: CompanyProfile,
        periodLabel: String
    ): File? {
        return try {
            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            var page = document.startPage(pageInfo)
            var canvas: Canvas = page.canvas

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
                letterSpacing = 0f
                isLinearText = true
                isSubpixelText = true
            }
            var currentY = 40f
            val marginX = 40f
            val contentWidth = pageWidth - (marginX * 2)

            fun drawFooter(c: Canvas, pNum: Int) {
                paint.color = Color.rgb(148, 163, 184)
                paint.textSize = 8f
                paint.typeface = Typeface.DEFAULT
                c.drawLine(marginX, pageHeight - 32f, marginX + contentWidth, pageHeight - 32f, paint)
                c.drawText("Belotto Informática • Relatório de Atendimentos • Cliente: ${client.name}", marginX, pageHeight - 20f, paint)
                val pStr = "Página $pNum"
                val pWidth = paint.measureText(pStr)
                c.drawText(pStr, marginX + contentWidth - pWidth, pageHeight - 20f, paint)
            }

            fun drawTableHeader(c: Canvas, y: Float) {
                paint.color = Color.rgb(226, 232, 240)
                c.drawRect(marginX, y, marginX + contentWidth, y + 18f, paint)

                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 8f
                c.drawText("DATA", marginX + 6f, y + 12f, paint)
                c.drawText("OS / TÍTULO DO ATENDIMENTO", marginX + 65f, y + 12f, paint)
                c.drawText("EQUIPAMENTO", marginX + 240f, y + 12f, paint)
                c.drawText("TEMPO", marginX + 350f, y + 12f, paint)
                c.drawText("STATUS", marginX + 410f, y + 12f, paint)
                c.drawText("VALOR", marginX + 465f, y + 12f, paint)
            }

            // 1. Company Logo (High-Res)
            var logoDrawn = false
            val logoBitmap: Bitmap? = getHighResLogoBitmap(context, company)
            var headerOffset = 0f

            if (logoBitmap != null) {
                try {
                    val targetHeight = 54f
                    val aspectRatio = logoBitmap.width.toFloat() / logoBitmap.height.toFloat()
                    val targetWidth = (targetHeight * aspectRatio).coerceIn(40f, 150f)
                    val destRect = RectF(marginX, currentY, marginX + targetWidth, currentY + targetHeight)
                    val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(logoBitmap, null, destRect, logoPaint)
                    logoDrawn = true
                    headerOffset = targetWidth + 14f
                } catch (_: Exception) {}
            }

            val headerTextX = if (logoDrawn) marginX + headerOffset else marginX

            paint.color = Color.rgb(0, 119, 182) // Belotto Blue Primary
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 14f
            canvas.drawText("RELATÓRIO DE ATENDIMENTOS TÉCNICOS", headerTextX, currentY + 16f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(71, 85, 105)
            canvas.drawText("${company.companyName.uppercase()} | Técnico: ${company.technicianName}", headerTextX, currentY + 30f, paint)
            canvas.drawText("Tel: ${company.phone} • ${company.email}", headerTextX, currentY + 42f, paint)
            canvas.drawText("Período: $periodLabel", headerTextX, currentY + 54f, paint)
            canvas.drawText("Emissão: ${dateFormat.format(Date())}", headerTextX, currentY + 65f, paint)

            currentY += 78f

            // Dividing Brand Accent Bar
            paint.color = Color.rgb(0, 180, 216)
            paint.strokeWidth = 2f
            canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)

            currentY += 16f

            // 2. Client Profile Card
            val hasRegisteredBranches = client.branches.isNotEmpty()
            val profileCardHeight = if (hasRegisteredBranches) 60f else 46f
            paint.color = Color.rgb(241, 245, 249)
            canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + profileCardHeight, paint)

            paint.color = Color.rgb(2, 132, 199)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 11f
            canvas.drawText("CLIENTE: ${client.name.uppercase()}", marginX + 12f, currentY + 18f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(71, 85, 105)
            canvas.drawText("CPF/CNPJ: ${client.document} | Telefone: ${client.phone} | E-mail: ${client.email}", marginX + 12f, currentY + 34f, paint)

            if (hasRegisteredBranches) {
                paint.color = Color.rgb(2, 132, 199)
                paint.textSize = 8.5f
                canvas.drawText("Lojas / Filiais: ${client.branches.joinToString(" • ").take(85)}", marginX + 12f, currentY + 49f, paint)
            }

            currentY += profileCardHeight + 14f

            // 3. Client Financial Summary
            val clientTicketsCount = tickets.size
            val clientSeconds = tickets.sumOf { it.workedSeconds }
            val clientHours = clientSeconds / 3600
            val clientMinutes = (clientSeconds % 3600) / 60
            val clientTotalRevenue = tickets.sumOf { it.totalAmount }
            val clientTotalPaid = tickets.filter { it.isPaid }.sumOf { it.totalAmount }
            val clientTotalPending = clientTotalRevenue - clientTotalPaid

            paint.color = Color.rgb(248, 250, 252)
            canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 40f, paint)

            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 9f
            canvas.drawText("Total de Chamados: $clientTicketsCount", marginX + 12f, currentY + 16f, paint)
            canvas.drawText("Tempo Total em Atendimento: ${clientHours}h ${clientMinutes}m", marginX + 180f, currentY + 16f, paint)

            paint.color = Color.rgb(16, 185, 129)
            canvas.drawText("Total Pago: ${formatMoney(clientTotalPaid)}", marginX + 12f, currentY + 32f, paint)
            paint.color = if (clientTotalPending > 0) Color.rgb(239, 68, 68) else Color.rgb(71, 85, 105)
            canvas.drawText("Total Pendente: ${formatMoney(clientTotalPending)}", marginX + 180f, currentY + 32f, paint)
            paint.color = Color.rgb(2, 132, 199)
            canvas.drawText("Valor Total: ${formatMoney(clientTotalRevenue)}", marginX + 350f, currentY + 32f, paint)

            currentY += 54f

            // 4. Ticket Breakdown List Header
            drawTableHeader(canvas, currentY)
            currentY += 18f

            // Loop through all tickets without truncation and break pages gracefully
            tickets.forEachIndexed { index, ticket ->
                val hasSecondaryLine = ticket.clientBranch.isNotBlank() || ticket.title.length > 32 || ticket.solutionNotes.isNotBlank() || ticket.description.isNotBlank()
                val rowHeight = if (hasSecondaryLine) 24f else 18f

                if (currentY + rowHeight > pageHeight - 50f) {
                    drawFooter(canvas, pageNumber)
                    document.finishPage(page)

                    pageNumber++
                    pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                    page = document.startPage(pageInfo)
                    canvas = page.canvas
                    currentY = 40f

                    // Continuation header
                    paint.color = Color.rgb(0, 119, 182)
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 11f
                    canvas.drawText("RELATÓRIO DE ATENDIMENTOS TÉCNICOS (Continuação)", marginX, currentY + 12f, paint)

                    paint.typeface = Typeface.DEFAULT
                    paint.textSize = 8.5f
                    paint.color = Color.rgb(71, 85, 105)
                    canvas.drawText("Cliente: ${client.name.uppercase()} • Período: $periodLabel", marginX, currentY + 24f, paint)

                    currentY += 32f

                    paint.color = Color.rgb(0, 180, 216)
                    paint.strokeWidth = 1.5f
                    canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)

                    currentY += 10f
                    drawTableHeader(canvas, currentY)
                    currentY += 18f
                }

                if (index % 2 == 1) {
                    paint.color = Color.rgb(248, 250, 252)
                    canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + rowHeight, paint)
                }

                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8f
                paint.color = Color.rgb(51, 65, 85)

                val line1Y = currentY + 12f
                canvas.drawText(shortDateFormat.format(Date(ticket.createdAt)), marginX + 6f, line1Y, paint)
                canvas.drawText("${ticket.ticketNumber} - ${ticket.title.take(32)}", marginX + 65f, line1Y, paint)
                canvas.drawText(ticket.equipment.ifBlank { "-" }.take(18), marginX + 240f, line1Y, paint)
                canvas.drawText(ticket.formattedDuration, marginX + 350f, line1Y, paint)
                canvas.drawText(ticket.status.label, marginX + 410f, line1Y, paint)
                canvas.drawText(formatMoney(ticket.totalAmount), marginX + 465f, line1Y, paint)

                if (hasSecondaryLine) {
                    val branchPrefix = if (ticket.clientBranch.isNotBlank()) "Loja/Filial: ${ticket.clientBranch}" else ""
                    val extraDetail = when {
                        ticket.title.length > 32 -> ticket.title.drop(32).take(26)
                        ticket.solutionNotes.isNotBlank() -> "Solução: ${ticket.solutionNotes.take(28)}"
                        ticket.description.isNotBlank() -> "Obs: ${ticket.description.take(28)}"
                        else -> ""
                    }
                    val detail = listOf(branchPrefix, extraDetail).filter { it.isNotBlank() }.joinToString(" • ").take(64)
                    paint.color = if (ticket.clientBranch.isNotBlank()) Color.rgb(2, 132, 199) else Color.rgb(100, 116, 139)
                    paint.textSize = 7f
                    canvas.drawText(detail, marginX + 65f, currentY + 21f, paint)
                }

                currentY += rowHeight
            }

            // Summary row at the end of the table
            val summaryRowHeight = 24f
            if (currentY + summaryRowHeight > pageHeight - 50f) {
                drawFooter(canvas, pageNumber)
                document.finishPage(page)

                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                currentY = 40f
            }

            currentY += 6f
            paint.color = Color.rgb(241, 245, 249)
            canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 20f, paint)
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 8.5f
            canvas.drawText("TOTAL GERAL: ${tickets.size} Chamados | Horas: ${clientHours}h ${clientMinutes}m", marginX + 8f, currentY + 14f, paint)
            canvas.drawText(formatMoney(clientTotalRevenue), marginX + 460f, currentY + 14f, paint)

            drawFooter(canvas, pageNumber)
            document.finishPage(page)

            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val safeName = client.name.replace(Regex("[^a-zA-Z0-9]"), "_").take(20)
            val reportFile = File(exportDir, "Atendimentos_${safeName}_${System.currentTimeMillis()}.pdf")
            FileOutputStream(reportFile).use { out ->
                document.writeTo(out)
            }
            document.close()
            reportFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Generates a CSV file compatible with Excel.
     */
    fun generateExcelCsv(
        context: Context,
        tickets: List<Ticket>,
        clients: Map<Long, Client>
    ): File? {
        return try {
            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val csvFile = File(exportDir, "relatorio_chamados_${System.currentTimeMillis()}.csv")

            val sb = StringBuilder()
            // UTF-8 BOM for Excel compatibility
            sb.append('\uFEFF')
            sb.append("Numero;Cliente;Loja_Filial;CPF_CNPJ;Telefone;Titulo;Equipamento;Categoria;Prioridade;Status;DataAbertura;HorasTrabalhadas;ValorHora;TaxaFixa;Pecas;Total;Pago\n")

            tickets.forEach { t ->
                val client = clients[t.clientId]
                val doc = client?.document ?: ""
                val tel = client?.phone ?: t.clientPhone
                val dateStr = shortDateFormat.format(Date(t.createdAt))
                val hoursStr = String.format(Locale("pt", "BR"), "%.2f", t.workedSeconds / 3600.0)
                val rateStr = String.format(Locale("pt", "BR"), "%.2f", t.hourlyRate)
                val feeStr = String.format(Locale("pt", "BR"), "%.2f", t.fixedServiceFee)
                val partsStr = String.format(Locale("pt", "BR"), "%.2f", t.partsAndExpenses)
                val totalStr = String.format(Locale("pt", "BR"), "%.2f", t.totalAmount)
                val paidStr = if (t.isPaid) "Sim" else "Nao"

                sb.append("${t.ticketNumber};\"${t.clientName}\";\"${t.clientBranch}\";\"$doc\";\"$tel\";\"${t.title}\";\"${t.equipment}\";\"${t.category}\";\"${t.priority.label}\";\"${t.status.label}\";$dateStr;$hoursStr;$rateStr;$feeStr;$partsStr;$totalStr;$paidStr\n")
            }

            csvFile.writeText(sb.toString(), Charsets.UTF_8)
            csvFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun buildInvoiceWhatsAppText(ticket: Ticket, company: CompanyProfile): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val sb = StringBuilder()

        sb.append("*${compName.uppercase()}*\n")
        sb.append("_Soluções em TI & Suporte_\n")
        sb.append("🧾 *FATURA DE SERVIÇOS TÉCNICOS*\n")
        sb.append("*OS:* ${ticket.ticketNumber}\n")
        sb.append("*Emissão:* ${shortDateFormat.format(Date())}\n")
        sb.append("*Status:* ${if (ticket.isPaid) "PAGO" else "PAGAMENTO PENDENTE"}\n")
        sb.append("────────────────────────────\n")
        sb.append("*Cliente:* ${ticket.clientName}\n")
        if (ticket.clientBranch.isNotBlank()) {
            sb.append("*Loja / Filial:* ${ticket.clientBranch}\n")
        }
        if (ticket.equipment.isNotBlank()) {
            sb.append("*Equipamento:* ${ticket.equipment}\n")
        }
        sb.append("*Serviço:* ${ticket.title}\n")
        sb.append("────────────────────────────\n")
        sb.append("*DISCRIMINAÇÃO DOS VALORES:*\n")

        if (ticket.workedSeconds > 0L && (ticket.hourlyRate > 0.0 || ticket.laborCost > 0.0 || ticket.fixedServiceFee <= 0.0)) {
            sb.append("*Mão de Obra (${ticket.formattedDuration} @ ${formatMoney(ticket.hourlyRate)}/h):* ${formatMoney(ticket.laborCost)}\n")
        }
        if (ticket.fixedServiceFee > 0.0) {
            if (ticket.quoteItems.isNotEmpty()) {
                val quoteTitle = if (!ticket.sourceQuoteNumber.isNullOrBlank()) {
                    "*Serviços (Orçamento ${ticket.sourceQuoteNumber}):*\n"
                } else {
                    "*Serviços Executados:*\n"
                }
                sb.append(quoteTitle)
                ticket.quoteItems.forEach { item ->
                    sb.append("• *${formatQuoteQty(item.quantity)}x ${item.description}:* ${formatMoney(item.subtotal)}")
                    if (item.quantity != 1.0) {
                        sb.append(" _(${formatMoney(item.unitPrice)}/un)_")
                    }
                    sb.append("\n")
                }
                if (ticket.quoteDiscount > 0.0) {
                    sb.append("*Desconto:* -${formatMoney(ticket.quoteDiscount)}\n")
                }
                val diff = ticket.fixedServiceFee - ticket.quoteNetTotal
                if (kotlin.math.abs(diff) > 0.01) {
                    sb.append("*Ajuste Valor por Serviço:* ${formatMoney(diff)}\n")
                }
            } else {
                sb.append("*Valor por Serviço:* ${formatMoney(ticket.fixedServiceFee)}\n")
            }
        }
        if (ticket.partsAndExpenses > 0.0) {
            val partsLabel = if (ticket.partsDescription.isNotBlank()) " (${ticket.partsDescription})" else ""
            sb.append("*Peças/Insumos$partsLabel:* ${formatMoney(ticket.partsAndExpenses)}\n")
        }

        sb.append("\n*VALOR TOTAL: ${formatMoney(ticket.totalAmount)}*\n")

        val solution = listOfNotNull(
            ticket.technicianNotes.takeIf { it.isNotBlank() },
            ticket.solutionNotes.takeIf { it.isNotBlank() && it != ticket.technicianNotes }
        ).joinToString(" | ")
        if (solution.isNotBlank()) {
            sb.append("\n*Solução Aplicada:* $solution\n")
        }

        if (company.pixKey.isNotBlank()) {
            sb.append("────────────────────────────\n")
            sb.append("*PAGAMENTO VIA PIX*\n")
            sb.append("*Chave (${company.pixKeyType}):* ${company.pixKey}\n")
            sb.append("*Favorecido:* $compName")
            if (company.bankInfo.isNotBlank()) {
                sb.append(" • *Banco:* ${company.bankInfo}")
            }
            sb.append("\n")
        }

        sb.append("────────────────────────────\n")
        sb.append("*Responsável:* $techName\n")
        if (company.phone.isNotBlank()) {
            sb.append("*WhatsApp:* ${company.phone}\n")
        }
        if (company.invoiceNotes.isNotBlank()) {
            sb.append("ℹ️ _${company.invoiceNotes}_\n")
        }
        sb.append("Agradecemos a preferência!")
        return sb.toString()
    }

    fun copyInvoiceTextToClipboard(context: Context, ticket: Ticket, company: CompanyProfile) {
        val text = buildInvoiceWhatsAppText(ticket, company)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Fatura ${ticket.ticketNumber}", text))
    }

    fun shareInvoiceWhatsAppText(context: Context, ticket: Ticket, company: CompanyProfile) {
        val text = buildInvoiceWhatsAppText(ticket, company)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Fatura ${ticket.ticketNumber} - ${ticket.clientName}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Enviar Fatura via WhatsApp"))
    }

    fun shareInvoice(context: Context, ticket: Ticket, company: CompanyProfile) {
        val pdf = generateInvoicePdf(context, ticket, null, company)
        if (pdf != null) {
            shareFile(context, pdf, "application/pdf", "Compartilhar Fatura ${ticket.ticketNumber}")
        }
    }

    fun buildReceiptWhatsAppText(ticket: Ticket, company: CompanyProfile): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val sb = StringBuilder()

        sb.append("*${compName.uppercase()}*\n")
        sb.append("_Soluções em TI & Suporte_\n")
        sb.append("✅ *RECIBO DE PAGAMENTO CONFIRMADO*\n")
        sb.append("*Referente à OS:* ${ticket.ticketNumber}\n")
        sb.append("*Data do Pagamento:* ${dateFormat.format(Date())}\n")
        sb.append("*Status:* PAGO\n")
        sb.append("────────────────────────────\n")
        sb.append("*Recebemos de:* ${ticket.clientName}\n")
        if (ticket.clientBranch.isNotBlank()) {
            sb.append("*Loja / Filial:* ${ticket.clientBranch}\n")
        }
        if (ticket.equipment.isNotBlank()) {
            sb.append("*Equipamento:* ${ticket.equipment}\n")
        }
        sb.append("*Serviço:* ${ticket.title}\n")
        sb.append("────────────────────────────\n")
        sb.append("*ITENS QUITADOS:*\n")

        if (ticket.workedSeconds > 0L && (ticket.hourlyRate > 0.0 || ticket.laborCost > 0.0 || ticket.fixedServiceFee <= 0.0)) {
            sb.append("*Mão de Obra (${ticket.formattedDuration} @ ${formatMoney(ticket.hourlyRate)}/h):* ${formatMoney(ticket.laborCost)}\n")
        }
        if (ticket.fixedServiceFee > 0.0) {
            if (ticket.quoteItems.isNotEmpty()) {
                ticket.quoteItems.forEach { item ->
                    sb.append("• *${formatQuoteQty(item.quantity)}x ${item.description}:* ${formatMoney(item.subtotal)}\n")
                }
                if (ticket.quoteDiscount > 0.0) {
                    sb.append("*Desconto:* -${formatMoney(ticket.quoteDiscount)}\n")
                }
                val diff = ticket.fixedServiceFee - ticket.quoteNetTotal
                if (kotlin.math.abs(diff) > 0.01) {
                    sb.append("*Ajuste Valor por Serviço:* ${formatMoney(diff)}\n")
                }
            } else {
                sb.append("*Valor por Serviço:* ${formatMoney(ticket.fixedServiceFee)}\n")
            }
        }
        if (ticket.partsAndExpenses > 0.0) {
            val partsLabel = if (ticket.partsDescription.isNotBlank()) " (${ticket.partsDescription})" else ""
            sb.append("*Peças/Insumos$partsLabel:* ${formatMoney(ticket.partsAndExpenses)}\n")
        }

        sb.append("\n*VALOR TOTAL RECEBIDO: ${formatMoney(ticket.totalAmount)}*\n")
        sb.append("────────────────────────────\n")
        sb.append("*Agradecimento:*\n")
        sb.append("Confirmamos o recebimento do seu pagamento! Muito obrigado pela confiança e preferência no nosso trabalho. Sempre que precisar de suporte, manutenção ou consultoria em TI, conte com a *$compName*!\n")
        sb.append("────────────────────────────\n")
        sb.append("*Responsável:* $techName\n")
        if (company.phone.isNotBlank()) {
            sb.append("*WhatsApp:* ${company.phone}\n")
        }
        if (company.email.isNotBlank()) {
            sb.append("*E-mail:* ${company.email}")
        }
        return sb.toString().trimEnd()
    }

    fun copyReceiptTextToClipboard(context: Context, ticket: Ticket, company: CompanyProfile) {
        val text = buildReceiptWhatsAppText(ticket, company)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Recibo ${ticket.ticketNumber}", text))
    }

    fun shareReceiptWhatsAppText(context: Context, ticket: Ticket, company: CompanyProfile) {
        val text = buildReceiptWhatsAppText(ticket, company)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Recibo de Pagamento ${ticket.ticketNumber} - ${ticket.clientName}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Enviar Recibo via WhatsApp"))
    }

    fun generateReceiptPdf(
        context: Context,
        ticket: Ticket,
        client: Client?,
        company: CompanyProfile
    ): File? {
        return try {
            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            var page = document.startPage(pageInfo)
            var canvas: Canvas = page.canvas

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
                letterSpacing = 0f
                isLinearText = true
                isSubpixelText = true
            }
            var currentY = 40f
            val marginX = 40f
            val contentWidth = pageWidth - (marginX * 2)

            fun drawReceiptTableHeader(c: Canvas, y: Float) {
                paint.color = Color.rgb(209, 250, 229)
                c.drawRect(marginX, y, marginX + contentWidth, y + 20f, paint)
                paint.color = Color.rgb(6, 95, 70)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 9f
                c.drawText("DESCRIÇÃO DO ITEM QUITADO", marginX + 10f, y + 14f, paint)
                c.drawText("QTD / HORAS", marginX + 260f, y + 14f, paint)
                c.drawText("VALOR UNIT.", marginX + 370f, y + 14f, paint)
                c.drawText("TOTAL", marginX + 450f, y + 14f, paint)
                paint.typeface = Typeface.DEFAULT
                paint.color = Color.rgb(51, 65, 85)
            }

            fun startNewReceiptPage(withTableHeader: Boolean = false) {
                paint.color = Color.rgb(148, 163, 184)
                paint.textSize = 8f
                paint.typeface = Typeface.DEFAULT
                canvas.drawText("Recibo ${ticket.ticketNumber} • Página $pageNumber", marginX, pageHeight - 28f, paint)
                document.finishPage(page)

                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                currentY = 40f

                paint.color = Color.rgb(4, 120, 87)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 11f
                canvas.drawText("RECIBO DE PAGAMENTO • OS: ${ticket.ticketNumber} (Continuação)", marginX, currentY + 12f, paint)
                currentY += 26f

                if (withTableHeader) {
                    drawReceiptTableHeader(canvas, currentY)
                    currentY += 20f
                }
            }

            // 1. Company Logo & Info
            var logoDrawn = false
            val logoBitmap: Bitmap? = getHighResLogoBitmap(context, company)
            var headerOffset = 0f
            if (logoBitmap != null) {
                try {
                    val targetHeight = 54f
                    val aspectRatio = logoBitmap.width.toFloat() / logoBitmap.height.toFloat()
                    val targetWidth = (targetHeight * aspectRatio).coerceIn(40f, 150f)
                    val destRect = RectF(marginX, currentY, marginX + targetWidth, currentY + targetHeight)
                    val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(logoBitmap, null, destRect, logoPaint)
                    logoDrawn = true
                    headerOffset = targetWidth + 14f
                } catch (_: Exception) {}
            }
            val headerTextX = if (logoDrawn) marginX + headerOffset else marginX

            paint.color = Color.rgb(0, 119, 182)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 15f
            canvas.drawText(company.companyName.uppercase(), headerTextX, currentY + 16f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("CNPJ/CPF: ${company.document} | Tel: ${company.phone}", headerTextX, currentY + 30f, paint)
            canvas.drawText("${company.email} | ${company.address}", headerTextX, currentY + 42f, paint)
            canvas.drawText("Responsável Técnico: ${company.technicianName}", headerTextX, currentY + 54f, paint)

            currentY += 78f

            paint.color = Color.rgb(16, 185, 129)
            paint.strokeWidth = 2f
            canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)
            currentY += 20f

            // 2. Receipt Header Box (Emerald Paid Theme)
            paint.color = Color.rgb(236, 253, 245)
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 54f, 6f, 6f, paint)

            paint.color = Color.rgb(4, 120, 87)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 13f
            canvas.drawText("RECIBO DE PAGAMENTO CONFIRMADO • OS: ${ticket.ticketNumber}", marginX + 14f, currentY + 22f, paint)

            paint.color = Color.rgb(6, 95, 70)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            canvas.drawText("Data do Pagamento: ${dateFormat.format(Date())} | Situação: PAGO / QUITADO", marginX + 14f, currentY + 39f, paint)

            currentY += 68f

            // 3. Payer Info
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10.5f
            canvas.drawText("RECEBEMOS DE:", marginX, currentY, paint)

            currentY += 14f
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("Cliente: ${client?.name ?: ticket.clientName}", marginX, currentY, paint)
            client?.document?.let { if (it.isNotBlank()) canvas.drawText("CPF/CNPJ: $it", marginX + 260f, currentY, paint) }
            if (ticket.clientBranch.isNotBlank()) {
                currentY += 12f
                canvas.drawText("Loja / Filial: ${ticket.clientBranch}", marginX, currentY, paint)
            }
            currentY += 12f
            canvas.drawText("Referente ao serviço: ${ticket.title}", marginX, currentY, paint)
            if (ticket.equipment.isNotBlank()) {
                currentY += 12f
                canvas.drawText("Equipamento: ${ticket.equipment}", marginX, currentY, paint)
            }

            currentY += 22f

            // 4. Items Table
            drawReceiptTableHeader(canvas, currentY)
            currentY += 20f

            if (ticket.workedSeconds > 0L && (ticket.hourlyRate > 0.0 || ticket.laborCost > 0.0 || ticket.fixedServiceFee <= 0.0)) {
                val hours = ticket.workedSeconds / 3600.0
                val laborQty = String.format(Locale("pt", "BR"), "%.2fh (%s)", hours, ticket.formattedDuration)
                canvas.drawText("Mão de Obra Especializada TI", marginX + 10f, currentY + 14f, paint)
                canvas.drawText(laborQty, marginX + 260f, currentY + 14f, paint)
                canvas.drawText(formatMoney(ticket.hourlyRate) + "/h", marginX + 370f, currentY + 14f, paint)
                canvas.drawText(formatMoney(ticket.laborCost), marginX + 450f, currentY + 14f, paint)
                currentY += 20f
            }

            if (ticket.fixedServiceFee > 0.0) {
                if (ticket.quoteItems.isNotEmpty()) {
                    ticket.quoteItems.forEach { item ->
                        val textPaint = TextPaint(paint).apply {
                            isAntiAlias = true
                            isSubpixelText = true
                            isLinearText = true
                            letterSpacing = 0f
                            textSize = 9f
                            color = Color.rgb(51, 65, 85)
                        }
                        val descText = item.description.ifBlank { "Serviço técnico" }
                        val layout = StaticLayout.Builder.obtain(descText, 0, descText.length, textPaint, 238)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setLineSpacing(1.0f, 1.1f)
                            .setIncludePad(false)
                            .build()
                        val rowHeight = maxOf(20f, layout.height + 10f)
                        if (currentY + rowHeight > pageHeight - 75f) {
                            startNewReceiptPage(withTableHeader = true)
                        }
                        canvas.save()
                        canvas.translate(marginX + 10f, currentY + 5f)
                        layout.draw(canvas)
                        canvas.restore()

                        paint.typeface = Typeface.DEFAULT
                        paint.textSize = 9f
                        paint.color = Color.rgb(51, 65, 85)
                        canvas.drawText("${formatQuoteQty(item.quantity)} un", marginX + 260f, currentY + 14f, paint)
                        canvas.drawText(formatMoney(item.unitPrice), marginX + 370f, currentY + 14f, paint)
                        canvas.drawText(formatMoney(item.subtotal), marginX + 450f, currentY + 14f, paint)
                        currentY += rowHeight
                    }
                    if (ticket.quoteDiscount > 0.0) {
                        if (currentY + 20f > pageHeight - 75f) startNewReceiptPage(withTableHeader = true)
                        paint.color = Color.rgb(100, 116, 139)
                        canvas.drawText("Desconto (${ticket.sourceQuoteNumber ?: "Orçamento"})", marginX + 10f, currentY + 14f, paint)
                        canvas.drawText("-", marginX + 260f, currentY + 14f, paint)
                        canvas.drawText("-", marginX + 370f, currentY + 14f, paint)
                        paint.color = Color.rgb(220, 38, 38)
                        canvas.drawText("-${formatMoney(ticket.quoteDiscount)}", marginX + 450f, currentY + 14f, paint)
                        paint.color = Color.rgb(51, 65, 85)
                        currentY += 20f
                    }
                    val diff = ticket.fixedServiceFee - ticket.quoteNetTotal
                    if (kotlin.math.abs(diff) > 0.01) {
                        if (currentY + 20f > pageHeight - 75f) startNewReceiptPage(withTableHeader = true)
                        canvas.drawText("Ajuste Valor por Serviço", marginX + 10f, currentY + 14f, paint)
                        canvas.drawText("1 un", marginX + 260f, currentY + 14f, paint)
                        canvas.drawText(formatMoney(diff), marginX + 370f, currentY + 14f, paint)
                        canvas.drawText(formatMoney(diff), marginX + 450f, currentY + 14f, paint)
                        currentY += 20f
                    }
                } else {
                    if (currentY + 20f > pageHeight - 75f) startNewReceiptPage(withTableHeader = true)
                    canvas.drawText("Valor por Serviço (${ticket.title.take(26)})", marginX + 10f, currentY + 14f, paint)
                    canvas.drawText("1 un", marginX + 260f, currentY + 14f, paint)
                    canvas.drawText(formatMoney(ticket.fixedServiceFee), marginX + 370f, currentY + 14f, paint)
                    canvas.drawText(formatMoney(ticket.fixedServiceFee), marginX + 450f, currentY + 14f, paint)
                    currentY += 20f
                }
            }

            if (ticket.partsAndExpenses > 0) {
                if (currentY + 20f > pageHeight - 75f) startNewReceiptPage(withTableHeader = true)
                val partsDesc = if (ticket.partsDescription.isNotBlank()) "Peças: ${ticket.partsDescription}" else "Peças e Insumos Substituídos"
                canvas.drawText(partsDesc, marginX + 10f, currentY + 14f, paint)
                canvas.drawText("1 un", marginX + 260f, currentY + 14f, paint)
                canvas.drawText(formatMoney(ticket.partsAndExpenses), marginX + 370f, currentY + 14f, paint)
                canvas.drawText(formatMoney(ticket.partsAndExpenses), marginX + 450f, currentY + 14f, paint)
                currentY += 20f
            }

            paint.color = Color.rgb(203, 213, 225)
            canvas.drawLine(marginX, currentY + 4f, marginX + contentWidth, currentY + 4f, paint)
            currentY += 24f

            if (currentY + 170f > pageHeight - 50f) {
                startNewReceiptPage(withTableHeader = false)
            }

            // 5. Total Paid Card
            paint.color = Color.rgb(236, 253, 245)
            canvas.drawRoundRect(marginX + 270f, currentY, marginX + contentWidth, currentY + 46f, 8f, 8f, paint)

            paint.color = Color.rgb(6, 95, 70)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("VALOR TOTAL RECEBIDO:", marginX + 285f, currentY + 18f, paint)

            paint.color = Color.rgb(4, 120, 87)
            paint.textSize = 18f
            canvas.drawText(formatMoney(ticket.totalAmount), marginX + 285f, currentY + 38f, paint)

            currentY += 62f

            // 6. Thank-You Message Box
            paint.color = Color.rgb(248, 250, 252)
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 76f, 8f, 8f, paint)

            paint.color = Color.rgb(4, 120, 87)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("AGRADECIMENTO", marginX + 14f, currentY + 18f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            val compDisplay = company.companyName.ifBlank { "Belotto Tech" }
            drawWrappedText(
                canvas = canvas,
                text = "Recebemos com sucesso o pagamento referente aos serviços prestados acima. Muito obrigado pela confiança e preferência! Conte sempre com a $compDisplay para suporte e soluções em TI.",
                x = marginX + 14f,
                startY = currentY + 26f,
                maxWidth = contentWidth - 28f,
                paint = paint,
                extraSpacingAfter = 4f
            )

            // 7. Footer
            paint.color = Color.rgb(148, 163, 184)
            paint.textSize = 8f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("Recibo emitido por ${company.technicianName} (${company.phone}) • ${company.email}", marginX, pageHeight - 40f, paint)
            canvas.drawText("Documento gerado eletronicamente por Belotto Tech em ${dateFormat.format(Date())}", marginX, pageHeight - 28f, paint)

            document.finishPage(page)

            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val receiptFile = File(exportDir, "Recibo_${ticket.ticketNumber.replace("#", "")}.pdf")
            FileOutputStream(receiptFile).use { out ->
                document.writeTo(out)
            }
            document.close()
            receiptFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun shareReceiptPdf(context: Context, ticket: Ticket, company: CompanyProfile) {
        val pdf = generateReceiptPdf(context, ticket, null, company)
        if (pdf != null) {
            shareFile(context, pdf, "application/pdf", "Compartilhar Recibo ${ticket.ticketNumber}")
        }
    }

    fun shareGeneralReport(context: Context, tickets: List<Ticket>, periodLabel: String, company: CompanyProfile) {
        val pdf = generateProductivityPdf(context, tickets, company, periodLabel)
        if (pdf != null) {
            shareFile(context, pdf, "application/pdf", "Compartilhar Relatório de Serviços")
        }
    }

    /**
     * Loads a photo bitmap downscaled and JPEG-compressed for lightweight PDF embedding,
     * from either a local file path or a content Uri.
     */
    fun loadDownsampledBitmap(
        context: Context,
        pathOrUri: String,
        maxDim: Int = 420,
        jpegQuality: Int = 55
    ): Bitmap? {
        return try {
            val file = File(pathOrUri)
            val isLocalFile = file.exists() && file.isFile
            val uri = if (isLocalFile) null else Uri.parse(pathOrUri)

            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (isLocalFile) {
                BitmapFactory.decodeFile(file.absolutePath, boundsOptions)
            } else if (uri != null) {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOptions)
                }
            }

            var sampleSize = 1
            if (boundsOptions.outWidth > maxDim || boundsOptions.outHeight > maxDim) {
                val halfW = boundsOptions.outWidth / 2
                val halfH = boundsOptions.outHeight / 2
                while ((halfW / sampleSize) >= maxDim || (halfH / sampleSize) >= maxDim) {
                    sampleSize *= 2
                }
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }

            val decoded = if (isLocalFile) {
                BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
            } else if (uri != null) {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOptions)
                }
            } else {
                null
            } ?: return null

            val maxCurrentDim = maxOf(decoded.width, decoded.height)
            val scaled = if (maxCurrentDim > maxDim && maxCurrentDim > 0) {
                val ratio = maxDim.toFloat() / maxCurrentDim.toFloat()
                val targetW = (decoded.width * ratio).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it != decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            if (jpegQuality in 1..99) {
                val baos = ByteArrayOutputStream()
                val compressedOk = scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos)
                if (compressedOk) {
                    val bytes = baos.toByteArray()
                    val redecoded = BitmapFactory.decodeByteArray(
                        bytes,
                        0,
                        bytes.size,
                        BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
                    )
                    if (redecoded != null) {
                        scaled.recycle()
                        return redecoded
                    }
                }
            }

            scaled
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Helper to draw text wrapped at maxWidth with accurate glyph layout and line spacing,
     * completely eliminating kerning and letter-spacing gaps on Android PdfDocument canvas.
     * Returns the next Y position after the last line.
     */
    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        x: Float,
        startY: Float,
        maxWidth: Float,
        paint: Paint,
        extraSpacingAfter: Float = 4f
    ): Float {
        if (text.isBlank()) return startY
        val textPaint = TextPaint(paint).apply {
            isAntiAlias = true
            isSubpixelText = true
            isLinearText = true
            letterSpacing = 0f
        }
        val safeWidth = maxWidth.coerceAtLeast(40f).toInt()
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, safeWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(1.5f, 1.15f)
            .setIncludePad(false)
            .build()
        canvas.save()
        canvas.translate(x, startY)
        layout.draw(canvas)
        canvas.restore()
        return startY + layout.height + extraSpacingAfter
    }

    /**
     * Generates a RAT (Relatório de Atendimento Técnico) PDF without monetary values.
     * Contains ticket info, duration, equipment, technician diary, solution notes and client sign area.
     * Formats all text cleanly across the page without clipping or overflow.
     */
    fun generateRatPdf(
        context: Context,
        ticket: Ticket,
        company: CompanyProfile
    ): File? {
        return try {
            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            var page = document.startPage(pageInfo)
            var canvas: Canvas = page.canvas

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
                letterSpacing = 0f
                isLinearText = true
                isSubpixelText = true
            }
            var currentY = 40f
            val marginX = 40f
            val contentWidth = pageWidth - (marginX * 2)

            // 1. Company Logo (High-Res)
            var logoDrawn = false
            val logoBitmap: Bitmap? = getHighResLogoBitmap(context, company)
            var headerOffset = 0f

            if (logoBitmap != null) {
                try {
                    val targetHeight = 50f
                    val aspectRatio = logoBitmap.width.toFloat() / logoBitmap.height.toFloat()
                    val targetWidth = (targetHeight * aspectRatio).coerceIn(40f, 140f)
                    val destRect = RectF(marginX, currentY, marginX + targetWidth, currentY + targetHeight)
                    val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(logoBitmap, null, destRect, logoPaint)
                    logoDrawn = true
                    headerOffset = targetWidth + 14f
                } catch (_: Exception) {}
            }

            val headerTextX = if (logoDrawn) marginX + headerOffset else marginX

            paint.color = Color.rgb(0, 119, 182) // Belotto Blue Primary
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 14f
            canvas.drawText(company.companyName.uppercase(), headerTextX, currentY + 15f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 8.5f
            paint.color = Color.rgb(71, 85, 105)
            canvas.drawText("CNPJ/CPF: ${company.document} | Tel: ${company.phone}", headerTextX, currentY + 28f, paint)
            canvas.drawText("${company.email} • ${company.address}", headerTextX, currentY + 40f, paint)
            canvas.drawText("Técnico Responsável: ${company.technicianName}", headerTextX, currentY + 52f, paint)

            currentY += 70f

            // Dividing Brand Accent Bar
            paint.color = Color.rgb(0, 180, 216) // Belotto Cyan Accent
            paint.strokeWidth = 2f
            canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)

            currentY += 16f

            // 2. RAT Document Header Box (Without Prices)
            paint.color = Color.rgb(240, 249, 255) // Light Blue 50
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 46f, 6f, 6f, paint)

            paint.color = Color.rgb(0, 119, 182)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 12f
            canvas.drawText("RAT • RELATÓRIO DE ATENDIMENTO TÉCNICO • OS: ${ticket.ticketNumber}", marginX + 12f, currentY + 20f, paint)

            paint.color = Color.rgb(71, 85, 105)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 8.5f
            val dtStr = dateFormat.format(Date(ticket.createdAt))
            canvas.drawText("Status: ${ticket.status.label.uppercase()}  |  Abertura: $dtStr  |  Emissão: ${dateFormat.format(Date())}", marginX + 12f, currentY + 36f, paint)

            currentY += 58f

            // 3. Client & Equipment Information Box
            val hasBranch = ticket.clientBranch.isNotBlank()
            val clientBoxHeight = if (hasBranch) 68f else 54f
            paint.color = Color.rgb(248, 250, 252)
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + clientBoxHeight, 6f, 6f, paint)

            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 9f
            canvas.drawText("DADOS DO CLIENTE & EQUIPAMENTO", marginX + 12f, currentY + 16f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 8.5f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("Cliente: ${ticket.clientName}    •    Contato: ${ticket.clientPhone.ifBlank { "Não informado" }}", marginX + 12f, currentY + 32f, paint)
            if (hasBranch) {
                paint.color = Color.rgb(2, 132, 199)
                canvas.drawText("Loja / Filial: ${ticket.clientBranch}", marginX + 12f, currentY + 46f, paint)
                paint.color = Color.rgb(51, 65, 85)
                val equipStr = if (ticket.equipment.isNotBlank()) ticket.equipment else "Equipamento não especificado"
                canvas.drawText("Equipamento: $equipStr    •    Categoria: ${ticket.category}    •    Prioridade: ${ticket.priority.label}", marginX + 12f, currentY + 60f, paint)
            } else {
                val equipStr = if (ticket.equipment.isNotBlank()) ticket.equipment else "Equipamento não especificado"
                canvas.drawText("Equipamento: $equipStr    •    Categoria: ${ticket.category}    •    Prioridade: ${ticket.priority.label}", marginX + 12f, currentY + 46f, paint)
            }

            currentY += clientBoxHeight + 14f

            // 4. Ticket Description & Details (Wrapped cleanly)
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 9.5f
            canvas.drawText("SOLICITAÇÃO & DURAÇÃO DO ATENDIMENTO", marginX, currentY, paint)

            currentY += 15f
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 8.5f
            paint.color = Color.rgb(30, 41, 59)
            currentY = drawWrappedText(canvas, "Título do Chamado: ${ticket.title}", marginX, currentY, contentWidth, paint, 12f)

            if (ticket.description.isNotBlank()) {
                currentY += 2f
                paint.color = Color.rgb(71, 85, 105)
                currentY = drawWrappedText(canvas, "Problema Relatado: ${ticket.description}", marginX, currentY, contentWidth, paint, 12f)
            }

            currentY += 8f

            // Time & Execution Summary Card (Sem valores monetários)
            paint.color = Color.rgb(241, 245, 249)
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 40f, 6f, 6f, paint)

            paint.color = Color.rgb(2, 132, 199)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 9.5f
            canvas.drawText("TEMPO TOTAL TRABALHADO:", marginX + 12f, currentY + 16f, paint)

            paint.textSize = 13f
            canvas.drawText(ticket.formattedDuration, marginX + 12f, currentY + 32f, paint)

            paint.color = Color.rgb(71, 85, 105)
            paint.textSize = 8.5f
            paint.typeface = Typeface.DEFAULT
            val startedDateStr = ticket.startedAt?.let { shortDateFormat.format(Date(it)) } ?: "Não registrado"
            val completedDateStr = ticket.completedAt?.let { dateFormat.format(Date(it)) } ?: "Em atendimento"
            canvas.drawText("Início: $startedDateStr  |  Conclusão: $completedDateStr", marginX + 210f, currentY + 24f, paint)

            currentY += 52f

            // 5. Parts & Replacements (Listed without price, wrapped cleanly)
            if (ticket.partsDescription.isNotBlank()) {
                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 9.5f
                canvas.drawText("PEÇAS & COMPONENTES APLICADOS:", marginX, currentY, paint)

                currentY += 14f
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8.5f
                paint.color = Color.rgb(51, 65, 85)
                currentY = drawWrappedText(canvas, "• ${ticket.partsDescription}", marginX + 8f, currentY, contentWidth - 16f, paint, 12f)
                currentY += 8f
            }

            // 6. Solution Applied (Pulled from technicianNotes / Notas Internas do Técnico)
            val solutionText = when {
                ticket.technicianNotes.isNotBlank() -> ticket.technicianNotes
                ticket.solutionNotes.isNotBlank() -> ticket.solutionNotes
                else -> "Serviço executado conforme procedimento técnico padrão."
            }
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 9.5f
            canvas.drawText("Solução Aplicada:", marginX, currentY, paint)
            currentY += 14f

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 8.5f
            paint.color = Color.rgb(51, 65, 85)
            currentY = drawWrappedText(canvas, solutionText, marginX + 8f, currentY, contentWidth - 16f, paint, 12f)

            // 7. Photos & Visual Evidence (if attached)
            if (ticket.photos.isNotEmpty()) {
                currentY += 12f
                if (currentY > pageHeight - 160f) {
                    paint.color = Color.rgb(148, 163, 184)
                    paint.textSize = 8f
                    paint.typeface = Typeface.DEFAULT
                    canvas.drawText("RAT ${ticket.ticketNumber} • Página $pageNumber", marginX, pageHeight - 24f, paint)
                    document.finishPage(page)

                    pageNumber++
                    pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                    page = document.startPage(pageInfo)
                    canvas = page.canvas
                    currentY = 40f

                    paint.color = Color.rgb(0, 119, 182)
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 11f
                    canvas.drawText("RAT • REGISTROS FOTOGRÁFICOS (Continuação)", marginX, currentY + 12f, paint)
                    paint.typeface = Typeface.DEFAULT
                    paint.textSize = 8.5f
                    paint.color = Color.rgb(71, 85, 105)
                    val ratClientLabel = if (ticket.clientBranch.isNotBlank()) "${ticket.clientName} (${ticket.clientBranch})" else ticket.clientName
                    canvas.drawText("OS: ${ticket.ticketNumber} • Cliente: $ratClientLabel", marginX, currentY + 24f, paint)
                    currentY += 40f
                }

                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 9.5f
                canvas.drawText("REGISTROS FOTOGRÁFICOS / EVIDÊNCIAS (${ticket.photos.size}):", marginX, currentY, paint)
                currentY += 14f

                val colGap = 15f
                val colWidth = (contentWidth - colGap) / 2f
                val photoBoxHeight = 135f
                val totalRowHeight = photoBoxHeight + 22f

                var photoIdx = 0
                val photos = ticket.photos
                while (photoIdx < photos.size) {
                    if (currentY + totalRowHeight > pageHeight - 95f) {
                        paint.color = Color.rgb(148, 163, 184)
                        paint.textSize = 8f
                        paint.typeface = Typeface.DEFAULT
                        canvas.drawText("RAT ${ticket.ticketNumber} • Página $pageNumber", marginX, pageHeight - 24f, paint)
                        document.finishPage(page)

                        pageNumber++
                        pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                        page = document.startPage(pageInfo)
                        canvas = page.canvas
                        currentY = 40f

                        paint.color = Color.rgb(0, 119, 182)
                        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        paint.textSize = 11f
                        canvas.drawText("RAT • REGISTROS FOTOGRÁFICOS (Continuação)", marginX, currentY + 12f, paint)
                        paint.typeface = Typeface.DEFAULT
                        paint.textSize = 8.5f
                        paint.color = Color.rgb(71, 85, 105)
                        val ratClientLabel = if (ticket.clientBranch.isNotBlank()) "${ticket.clientName} (${ticket.clientBranch})" else ticket.clientName
                    canvas.drawText("OS: ${ticket.ticketNumber} • Cliente: $ratClientLabel", marginX, currentY + 24f, paint)
                        currentY += 40f
                    }

                    for (col in 0..1) {
                        val currIdx = photoIdx + col
                        if (currIdx < photos.size) {
                            val path = photos[currIdx]
                            val colX = marginX + (col * (colWidth + colGap))
                            val boxRect = RectF(colX, currentY, colX + colWidth, currentY + photoBoxHeight)

                            // Card background & border
                            paint.style = Paint.Style.FILL
                            paint.color = Color.rgb(248, 250, 252)
                            canvas.drawRoundRect(boxRect, 6f, 6f, paint)

                            paint.style = Paint.Style.STROKE
                            paint.strokeWidth = 1f
                            paint.color = Color.rgb(226, 232, 240)
                            canvas.drawRoundRect(boxRect, 6f, 6f, paint)
                            paint.style = Paint.Style.FILL

                            val bmp = loadDownsampledBitmap(context, path, maxDim = 420, jpegQuality = 55)
                            if (bmp != null) {
                                try {
                                    val pad = 4f
                                    val availW = colWidth - (pad * 2)
                                    val availH = photoBoxHeight - (pad * 2)
                                    val bmpAspect = bmp.width.toFloat() / bmp.height.toFloat()
                                    val boxAspect = availW / availH
                                    val (drawW, drawH) = if (bmpAspect > boxAspect) {
                                        availW to (availW / bmpAspect)
                                    } else {
                                        (availH * bmpAspect) to availH
                                    }
                                    val left = colX + pad + (availW - drawW) / 2f
                                    val top = currentY + pad + (availH - drawH) / 2f
                                    val imgRect = RectF(left, top, left + drawW, top + drawH)
                                    val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                                    canvas.drawBitmap(bmp, null, imgRect, imgPaint)
                                } finally {
                                    bmp.recycle()
                                }
                            } else {
                                paint.color = Color.rgb(148, 163, 184)
                                paint.textSize = 8.5f
                                paint.typeface = Typeface.DEFAULT
                                canvas.drawText("Imagem indisponível", colX + 16f, currentY + (photoBoxHeight / 2f), paint)
                            }

                            // Caption
                            paint.color = Color.rgb(71, 85, 105)
                            paint.textSize = 8f
                            paint.typeface = Typeface.DEFAULT
                            canvas.drawText("Evidência / Foto ${currIdx + 1}", colX + 4f, currentY + photoBoxHeight + 12f, paint)
                        }
                    }

                    currentY += totalRowHeight
                    photoIdx += 2
                }
            }

            // 8. Signatures Area (Break page if not enough room)
            if (pageHeight - currentY < 105f) {
                paint.color = Color.rgb(148, 163, 184)
                paint.textSize = 8f
                paint.typeface = Typeface.DEFAULT
                canvas.drawText("RAT ${ticket.ticketNumber} • Página $pageNumber", marginX, pageHeight - 24f, paint)
                document.finishPage(page)

                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                currentY = 40f

                paint.color = Color.rgb(0, 119, 182)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 11f
                canvas.drawText("RAT • ASSINATURAS DE CONCLUSÃO", marginX, currentY + 12f, paint)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8.5f
                paint.color = Color.rgb(71, 85, 105)
                val ratClientLabel = if (ticket.clientBranch.isNotBlank()) "${ticket.clientName} (${ticket.clientBranch})" else ticket.clientName
                    canvas.drawText("OS: ${ticket.ticketNumber} • Cliente: $ratClientLabel", marginX, currentY + 24f, paint)
                currentY += 40f
            }

            val signatureY = if (pageHeight - currentY > 105f) pageHeight - 95f else currentY + 28f

            paint.color = Color.rgb(203, 213, 225)
            paint.strokeWidth = 1f
            // Tech Signature Line
            canvas.drawLine(marginX + 15f, signatureY, marginX + 215f, signatureY, paint)
            // Client Signature Line
            canvas.drawLine(marginX + 285f, signatureY, marginX + contentWidth - 15f, signatureY, paint)

            paint.color = Color.rgb(71, 85, 105)
            paint.textSize = 8.5f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("Técnico: ${company.technicianName}", marginX + 45f, signatureY + 14f, paint)
            canvas.drawText("Cliente / Responsável do Local", marginX + 300f, signatureY + 14f, paint)

            // Footer
            paint.color = Color.rgb(148, 163, 184)
            paint.textSize = 8f
            canvas.drawText("Documento de comprovação de atendimento técnico sem valor fiscal ou de cobrança.", marginX, pageHeight - 34f, paint)
            canvas.drawText("Agradecemos a confiança! • Emitido eletronicamente em ${dateFormat.format(Date())}", marginX, pageHeight - 22f, paint)

            document.finishPage(page)

            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val ratFile = File(exportDir, "RAT_${ticket.ticketNumber.replace("#", "")}.pdf")
            FileOutputStream(ratFile).use { out ->
                document.writeTo(out)
            }
            document.close()
            ratFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun shareRatReport(context: Context, ticket: Ticket, company: CompanyProfile) {
        val pdf = generateRatPdf(context, ticket, company)
        if (pdf != null) {
            shareFile(context, pdf, "application/pdf", "Compartilhar RAT ${ticket.ticketNumber}")
        }
    }

    fun shareRatSummaryText(context: Context, ticket: Ticket, company: CompanyProfile) {
        val text = buildRatSummaryText(ticket, company)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "RAT - Resumo Técnico ${ticket.ticketNumber}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Enviar Resumo RAT (WhatsApp)"))
    }

    fun buildRatSummaryText(ticket: Ticket, company: CompanyProfile): String {
        val compName = if (company.companyName.isNotBlank()) company.companyName else "Belotto Informática"
        val techName = if (company.technicianName.isNotBlank()) company.technicianName else "Técnico Belotto"
        val sb = StringBuilder()

        sb.append("*${compName.uppercase()}*\n")
        sb.append("_Soluções em TI & Suporte_\n")
        sb.append("📋 *RELATÓRIO DE ATENDIMENTO TÉCNICO (RAT)*\n")
        sb.append("*OS:* ${ticket.ticketNumber}\n")
        sb.append("────────────────────────────\n")
        sb.append("*Cliente:* ${ticket.clientName}\n")
        if (ticket.clientBranch.isNotBlank()) {
            sb.append("*Loja / Filial:* ${ticket.clientBranch}\n")
        }
        if (ticket.clientPhone.isNotBlank()) {
            sb.append("*Contato:* ${ticket.clientPhone}\n")
        }
        if (ticket.equipment.isNotBlank()) {
            sb.append("*Equipamento:* ${ticket.equipment}\n")
        }
        sb.append("*Título do Chamado:* ${ticket.title}\n")
        if (ticket.description.isNotBlank()) {
            sb.append("*Problema Relatado:* ${ticket.description}\n")
        }
        sb.append("*Tempo de Atendimento:* ${ticket.formattedDuration}\n")
        sb.append("*Status:* ${ticket.status.label}\n")

        if (ticket.partsDescription.isNotBlank()) {
            sb.append("*Peças & Materiais:* ${ticket.partsDescription}\n")
        }
        val descSolucao = when {
            ticket.technicianNotes.isNotBlank() -> ticket.technicianNotes
            ticket.solutionNotes.isNotBlank() -> ticket.solutionNotes
            else -> ""
        }
        if (descSolucao.isNotBlank()) {
            sb.append("*Descrição e solução:* $descSolucao\n")
        }
        if (ticket.technicianNotes.isNotBlank() && ticket.solutionNotes.isNotBlank() && ticket.solutionNotes != ticket.technicianNotes) {
            sb.append("*Solução Executada:* ${ticket.solutionNotes}\n")
        }

        val dateStr = SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", Locale("pt", "BR")).format(Date(ticket.createdAt))
        sb.append("*Data de Abertura:* $dateStr\n")
        ticket.completedAt?.let { compTime ->
            val compStr = SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", Locale("pt", "BR")).format(Date(compTime))
            sb.append("*Finalizado em:* $compStr\n")
        }

        sb.append("────────────────────────────\n")
        sb.append("*Técnico Responsável:* $techName\n")
        if (company.phone.isNotBlank()) {
            sb.append("*Contato / WhatsApp:* ${company.phone}\n")
        }
        if (company.email.isNotBlank()) {
            sb.append("*E-mail:* ${company.email}\n")
        }
        sb.append("ℹ️ _Comprovante de atendimento técnico sem valores discriminados._\n")
        sb.append("Agradecemos a confiança!")
        return sb.toString()
    }

    fun shareWorkOrderReport(context: Context, ticket: Ticket, company: CompanyProfile) {
        val pdf = generateInvoicePdf(context, ticket, null, company)
        if (pdf != null) {
            shareFile(context, pdf, "application/pdf", "Compartilhar Ordem de Serviço ${ticket.ticketNumber}")
        }
    }

    fun shareClientAttendanceReport(
        context: Context,
        tickets: List<Ticket>,
        client: Client,
        periodLabel: String,
        company: CompanyProfile
    ) {
        val pdf = generateClientAttendancePdf(context, client, tickets, company, periodLabel)
        if (pdf != null) {
            shareFile(context, pdf, "application/pdf", "Compartilhar Relatório de Atendimentos - ${client.name}")
        }
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }
}
