package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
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
import com.example.data.model.ContractBillingHelper
import com.example.data.model.ContractInvoice
import com.example.data.model.FinancialSummary
import com.example.data.model.PaymentOrigin
import com.example.data.model.PendingReceivableStatus
import com.example.data.model.Sale
import com.example.data.model.SaleBillingHelper
import com.example.data.model.SaleInstallment
import com.example.data.model.SalePaymentType
import com.example.data.model.Ticket
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ContractSendChannel {
    WHATSAPP,
    EMAIL
}

enum class ContractPdfMode(val label: String) {
    INVOICE_ONLY("Somente Fatura"),
    INVOICE_AND_ATTENDANCE("Fatura + Relatório de Atendimentos"),
    ATTENDANCE_ONLY("Relatório de Atendimentos")
}

enum class ContractAttendanceScope(val label: String) {
    INVOICE_PERIOD("Período da fatura"),
    SELECTED_MONTH("Escolher mês"),
    ALL_CLIENT_TICKETS("Todos os atendimentos")
}

object ExportHelper {

    private val currencyFormat = NumberFormat.getCurrencyInstance(Locale("pt", "BR"))
    private val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))
    private val shortDateFormat = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR"))

    const val DEFAULT_COMPANY_WEBSITE = "www.belottoinfo.com.br"
    internal const val RAT_PHOTO_MAX_DIM = 800
    internal const val RAT_PHOTO_JPEG_QUALITY = 82

    fun resolveCompanyWebsite(company: CompanyProfile): String {
        val cleaned = company.website
            .trim()
            .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
            .trim()
        return cleaned.ifBlank { DEFAULT_COMPANY_WEBSITE }
    }

    internal fun buildReceiptIssuedByLine(company: CompanyProfile): String {
        val tech = company.technicianName.trim().ifBlank { "Luis Belotto" }
        val email = company.email.trim()
        return if (email.isNotBlank()) {
            "Recibo emitido por $tech • $email"
        } else {
            "Recibo emitido por $tech"
        }
    }

    internal fun buildRatTimeSummaryDatesLine(ticket: Ticket): String {
        val startedDateStr = ticket.startedAt?.let { startedMillis ->
            if (ticket.isDurationManuallyAdjusted) {
                shortDateFormat.format(Date(startedMillis))
            } else {
                dateFormat.format(Date(startedMillis))
            }
        } ?: "Não registrado"
        val completedDateStr = ticket.completedAt?.let { dateFormat.format(Date(it)) } ?: "Em atendimento"
        return "Início: $startedDateStr  |  Conclusão: $completedDateStr"
    }

    fun formatMoney(amount: Double): String = currencyFormat.format(amount)

    private fun buildSalePdfAttachments(
        context: Context,
        attachedSales: List<Sale>,
        clients: List<Client>,
        fallbackClient: Client?,
        company: CompanyProfile
    ): List<Pair<File, String>> {
        if (attachedSales.isEmpty()) return emptyList()
        return attachedSales
            .distinctBy { it.id }
            .mapNotNull { sale ->
                val resolvedClient = clients.firstOrNull { c ->
                    (sale.clientId > 0L && c.id == sale.clientId) ||
                        (sale.clientName.isNotBlank() && c.name.equals(sale.clientName.trim(), ignoreCase = true))
                } ?: fallbackClient
                SaleExportHelper.generateSalePdf(context, sale, resolvedClient, company)?.let { pdf ->
                    pdf to "application/pdf"
                }
            }
    }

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

    fun getClientLogoBitmap(client: Client?): Bitmap? {
        val path = client?.logoFilePath?.takeIf { it.isNotBlank() } ?: return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        return try {
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
                inScaled = false
                inDither = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            })
        } catch (_: Exception) {
            null
        }
    }

    fun resolveAppliedSolutionText(ticket: Ticket): String {
        return listOfNotNull(
            ticket.technicianNotes.trim().takeIf { it.isNotBlank() },
            ticket.solutionNotes.trim().takeIf { it.isNotBlank() && it != ticket.technicianNotes.trim() }
        ).joinToString("\n")
    }

    fun hasClientLogo(client: Client?): Boolean {
        val path = client?.logoFilePath?.takeIf { it.isNotBlank() } ?: return false
        val file = File(path)
        return file.exists() && file.isFile
    }

    fun drawClientLogoLeftOfName(
        canvas: Canvas,
        client: Client?,
        leftX: Float,
        topY: Float,
        boxSize: Float = 40f
    ): Float {
        val bmp = getClientLogoBitmap(client) ?: return 0f
        return try {
            val boxRight = leftX + boxSize
            val boxBottom = topY + boxSize
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(248, 250, 252)
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
                color = Color.rgb(226, 232, 240)
            }
            canvas.drawRoundRect(leftX, topY, boxRight, boxBottom, 6f, 6f, bgPaint)
            canvas.drawRoundRect(leftX, topY, boxRight, boxBottom, 6f, 6f, borderPaint)

            val pad = 4f
            val innerMax = (boxSize - pad * 2).coerceAtLeast(10f)
            val safeW = bmp.width.coerceAtLeast(1).toFloat()
            val safeH = bmp.height.coerceAtLeast(1).toFloat()
            val scale = minOf(innerMax / safeW, innerMax / safeH)
            val drawW = safeW * scale
            val drawH = safeH * scale
            val offsetX = leftX + pad + (innerMax - drawW) / 2f
            val offsetY = topY + pad + (innerMax - drawH) / 2f

            val destRect = RectF(offsetX, offsetY, offsetX + drawW, offsetY + drawH)
            val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bmp, null, destRect, logoPaint)
            boxSize + 10f
        } catch (_: Exception) {
            0f
        } finally {
            try {
                if (!bmp.isRecycled) bmp.recycle()
            } catch (_: Exception) {}
        }
    }

    fun drawClientLogoOnHeader(
        canvas: Canvas,
        client: Client?,
        rightEdgeX: Float,
        topY: Float,
        maxHeight: Float = 46f,
        maxWidth: Float = 84f
    ) {
        val bmp = getClientLogoBitmap(client) ?: return
        try {
            val safeW = bmp.width.coerceAtLeast(1).toFloat()
            val safeH = bmp.height.coerceAtLeast(1).toFloat()
            val scale = minOf(maxWidth / safeW, maxHeight / safeH)
            val drawW = (safeW * scale).coerceAtLeast(18f)
            val drawH = (safeH * scale).coerceAtLeast(18f)
            val boxPad = 4f
            val boxLeft = rightEdgeX - drawW - boxPad * 2
            val boxRight = rightEdgeX
            val boxBottom = topY + drawH + boxPad * 2

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(248, 250, 252)
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
                color = Color.rgb(226, 232, 240)
            }
            canvas.drawRoundRect(boxLeft, topY, boxRight, boxBottom, 6f, 6f, bgPaint)
            canvas.drawRoundRect(boxLeft, topY, boxRight, boxBottom, 6f, 6f, borderPaint)

            val destRect = RectF(
                boxLeft + boxPad,
                topY + boxPad,
                boxRight - boxPad,
                boxBottom - boxPad
            )
            val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bmp, null, destRect, logoPaint)
        } catch (_: Exception) {
        } finally {
            try {
                if (!bmp.isRecycled) bmp.recycle()
            } catch (_: Exception) {}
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
                val siteStr = resolveCompanyWebsite(company)
                paint.color = Color.rgb(148, 163, 184)
                paint.textSize = 8f
                paint.typeface = Typeface.DEFAULT
                canvas.drawText("Fatura ${ticket.ticketNumber} • Página $pageNumber", marginX, pageHeight - 28f, paint)
                paint.color = Color.rgb(2, 132, 199)
                canvas.drawText(siteStr, marginX + contentWidth - paint.measureText(siteStr), pageHeight - 28f, paint)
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

            currentY += 8f
            val invoiceClientLogoTop = currentY
            val invoiceLogoOffsetX = drawClientLogoLeftOfName(canvas, client, marginX, invoiceClientLogoTop, boxSize = 42f)
            val invoiceClientTextX = marginX + invoiceLogoOffsetX
            currentY += 12f
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("Cliente: ${client?.name ?: ticket.clientName}", invoiceClientTextX, currentY, paint)
            client?.document?.let {
                if (it.isNotBlank()) canvas.drawText("CPF/CNPJ: $it", maxOf(marginX + 275f, invoiceClientTextX + 220f), currentY, paint)
            }

            if (ticket.clientBranch.isNotBlank()) {
                currentY += 12f
                canvas.drawText("Loja / Filial: ${ticket.clientBranch}", invoiceClientTextX, currentY, paint)
            }

            currentY += 12f
            canvas.drawText("Telefone: ${client?.phone ?: ticket.clientPhone} | E-mail: ${client?.email ?: ticket.clientEmail}", invoiceClientTextX, currentY, paint)

            currentY += 12f
            val equipStr = if (ticket.equipment.isNotBlank()) ticket.equipment else "Não informado"
            canvas.drawText("Equipamento: $equipStr | Categoria: ${ticket.category}", invoiceClientTextX, currentY, paint)

            currentY += 12f
            canvas.drawText("Problema: ${ticket.title}", invoiceClientTextX, currentY, paint)

            currentY = maxOf(currentY + 22f, if (invoiceLogoOffsetX > 0f) invoiceClientLogoTop + 54f else currentY + 22f)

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
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 56f, 8f, 8f, paint)

            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("DADOS PARA PAGAMENTO VIA PIX / TRANSFERÊNCIA", marginX + 14f, currentY + 18f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("Chave PIX (${company.pixKeyType}): ${company.pixKey}", marginX + 14f, currentY + 34f, paint)
            canvas.drawText("Favorecido: ${company.companyName} | Banco: ${company.bankInfo}", marginX + 14f, currentY + 48f, paint)

            currentY += 74f

            // 7. Solução Aplicada (if any) - full wrapped text with automatic page continuation
            val appliedSolution = resolveAppliedSolutionText(ticket)
            if (appliedSolution.isNotBlank()) {
                if (currentY + 40f > pageHeight - 56f) {
                    startNewInvoicePage(withTableHeader = false)
                }
                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 9.5f
                canvas.drawText("SOLUÇÃO APLICADA:", marginX, currentY, paint)
                currentY += 12f

                val notesPaint = TextPaint(paint).apply {
                    typeface = Typeface.DEFAULT
                    textSize = 9f
                    color = Color.rgb(51, 65, 85)
                    isAntiAlias = true
                    isSubpixelText = true
                    isLinearText = true
                    letterSpacing = 0f
                }
                val notesLayout = StaticLayout.Builder.obtain(
                    appliedSolution,
                    0,
                    appliedSolution.length,
                    notesPaint,
                    contentWidth.toInt()
                )
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(1.5f, 1.15f)
                    .setIncludePad(false)
                    .build()

                for (lineIdx in 0 until notesLayout.lineCount) {
                    val lineTop = notesLayout.getLineTop(lineIdx)
                    val lineBottom = notesLayout.getLineBottom(lineIdx)
                    val lineHeight = (lineBottom - lineTop).toFloat().coerceAtLeast(11f)
                    if (currentY + lineHeight > pageHeight - 56f) {
                        startNewInvoicePage(withTableHeader = false)
                        paint.color = Color.rgb(15, 23, 42)
                        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        paint.textSize = 9.5f
                        canvas.drawText("SOLUÇÃO APLICADA (Continuação):", marginX, currentY, paint)
                        currentY += 14f
                    }
                    val startOff = notesLayout.getLineStart(lineIdx)
                    val endOff = notesLayout.getLineEnd(lineIdx)
                    val lineText = appliedSolution.substring(startOff, endOff).trimEnd('\n', '\r')
                    val baselineOffset = (notesLayout.getLineBaseline(lineIdx) - lineTop).toFloat()
                    canvas.drawText(lineText, marginX, currentY + baselineOffset, notesPaint)
                    currentY += lineHeight
                }
                currentY += 12f
            }

            // 8. Footer & Warranty Terms
            val siteUrl = resolveCompanyWebsite(company)
            paint.color = Color.rgb(148, 163, 184)
            paint.textSize = 8f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText(company.invoiceNotes, marginX, pageHeight - 42f, paint)
            canvas.drawText("Documento gerado eletronicamente por Belotto Tech em ${dateFormat.format(Date())}", marginX, pageHeight - 30f, paint)
            paint.color = Color.rgb(2, 132, 199)
            canvas.drawText(siteUrl, marginX, pageHeight - 17f, paint)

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

    private fun estimateBranchAttendancePdfHeight(
        branchStats: List<com.example.ui.components.BranchStat>
    ): Float {
        if (branchStats.isEmpty()) return 0f
        val displayedCount = minOf(branchStats.size, 8)
        val extraNoteHeight = if (branchStats.size > 8) 14f else 0f
        val chartCardHeight = maxOf(120f, (displayedCount * 18f) + 22f + extraNoteHeight)
        return 8f + chartCardHeight + 14f
    }

    private fun drawBranchAttendancePdfCard(
        canvas: Canvas,
        paint: Paint,
        tickets: List<Ticket>,
        branchStats: List<com.example.ui.components.BranchStat>,
        startY: Float,
        marginX: Float,
        contentWidth: Float,
        includeValues: Boolean
    ): Float {
        var y = startY
        val displayedBranches = branchStats.take(8)
        val extraNoteHeight = if (branchStats.size > 8) 14f else 0f
        val chartCardHeight = maxOf(120f, (displayedBranches.size * 18f) + 22f + extraNoteHeight)

        paint.color = Color.rgb(15, 23, 42)
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 10f
        canvas.drawText("GRÁFICO DE ATENDIMENTOS POR FILIAL", marginX, y, paint)
        y += 8f

        paint.color = Color.rgb(248, 250, 252)
        canvas.drawRoundRect(marginX, y, marginX + contentWidth, y + chartCardHeight, 8f, 8f, paint)

        // Left Donut Chart
        val cx = marginX + 64f
        val cy = y + chartCardHeight / 2f
        val outerR = 44f
        val innerR = 23f
        val oval = RectF(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
        val slicePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        var startAngle = -90f
        branchStats.forEach { stat ->
            val sweep = (stat.percentage / 100f) * 360f
            slicePaint.color = stat.colorHex.toInt()
            canvas.drawArc(oval, startAngle, sweep, true, slicePaint)
            startAngle += sweep
        }
        val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(248, 250, 252)
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, innerR, holePaint)

        paint.color = Color.rgb(15, 23, 42)
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 11.5f
        val totalStr = "${tickets.size}"
        canvas.drawText(totalStr, cx - paint.measureText(totalStr) / 2f, cy + 2f, paint)
        paint.color = Color.rgb(100, 116, 139)
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 6.5f
        val chLabel = if (tickets.size == 1) "chamado" else "chamados"
        canvas.drawText(chLabel, cx - paint.measureText(chLabel) / 2f, cy + 11f, paint)

        // Right Horizontal Bars + Counts (+ Revenue if includeValues)
        val maxBranchCount = (displayedBranches.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1).toFloat()
        val labelX = marginX + 128f
        val barX = marginX + 240f
        val barMaxW = if (includeValues) 122f else 155f
        var rowY = y + 18f

        displayedBranches.forEach { stat ->
            slicePaint.color = stat.colorHex.toInt()
            canvas.drawRoundRect(labelX, rowY - 7f, labelX + 8f, rowY + 1f, 2f, 2f, slicePaint)

            paint.color = Color.rgb(30, 41, 59)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 8f
            canvas.drawText(stat.branchName.take(18), labelX + 12f, rowY, paint)

            paint.color = Color.rgb(226, 232, 240)
            canvas.drawRoundRect(barX, rowY - 7f, barX + barMaxW, rowY + 2f, 3f, 3f, paint)

            val barW = ((stat.count.toFloat() / maxBranchCount) * barMaxW).coerceAtLeast(6f)
            paint.color = stat.colorHex.toInt()
            canvas.drawRoundRect(barX, rowY - 7f, barX + barW, rowY + 2f, 3f, 3f, paint)

            val pctStr = String.format(Locale("pt", "BR"), "%.0f%%", stat.percentage)
            val rightLabel = if (includeValues) {
                "${stat.count} ($pctStr) • ${formatMoney(stat.totalRevenue)}"
            } else {
                val bh = stat.totalSeconds / 3600
                val bm = (stat.totalSeconds % 3600) / 60
                "${stat.count} ($pctStr) • ${bh}h${bm}m"
            }
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 7.5f
            val rWidth = paint.measureText(rightLabel)
            canvas.drawText(rightLabel, marginX + contentWidth - 10f - rWidth, rowY, paint)

            rowY += 18f
        }

        if (branchStats.size > 8) {
            paint.color = Color.rgb(100, 116, 139)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 7f
            canvas.drawText("+ ${branchStats.size - 8} outra(s) filial(is) no detalhamento abaixo", labelX, rowY + 2f, paint)
        }

        return y + chartCardHeight + 14f
    }

    /**
     * Generates a Productivity & Services PDF Report.
     */
    fun generateProductivityPdf(
        context: Context,
        tickets: List<Ticket>,
        company: CompanyProfile,
        periodLabel: String,
        includeValues: Boolean = true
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
                c.drawLine(marginX, pageHeight - 36f, marginX + contentWidth, pageHeight - 36f, paint)
                c.drawText("Belotto Informática • Relatório de Produtividade • $periodLabel", marginX, pageHeight - 24f, paint)
                val pStr = "Página $pNum"
                val pWidth = paint.measureText(pStr)
                c.drawText(pStr, marginX + contentWidth - pWidth, pageHeight - 24f, paint)
                paint.color = Color.rgb(2, 132, 199)
                c.drawText(resolveCompanyWebsite(company), marginX, pageHeight - 12f, paint)
            }

            fun drawTableHeader(c: Canvas, y: Float) {
                paint.color = Color.rgb(226, 232, 240)
                c.drawRect(marginX, y, marginX + contentWidth, y + 18f, paint)

                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 8f
                if (includeValues) {
                    c.drawText("CHAMADO", marginX + 6f, y + 12f, paint)
                    c.drawText("CLIENTE", marginX + 65f, y + 12f, paint)
                    c.drawText("CATEGORIA", marginX + 210f, y + 12f, paint)
                    c.drawText("TEMPO", marginX + 300f, y + 12f, paint)
                    c.drawText("STATUS", marginX + 360f, y + 12f, paint)
                    c.drawText("TOTAL", marginX + 440f, y + 12f, paint)
                } else {
                    c.drawText("CHAMADO", marginX + 6f, y + 12f, paint)
                    c.drawText("CLIENTE", marginX + 70f, y + 12f, paint)
                    c.drawText("CATEGORIA", marginX + 235f, y + 12f, paint)
                    c.drawText("TEMPO", marginX + 345f, y + 12f, paint)
                    c.drawText("STATUS", marginX + 415f, y + 12f, paint)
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

            if (includeValues) {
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

                currentY += 68f
            } else {
                paint.color = Color.rgb(241, 245, 249)
                canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 34f, paint)

                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 10f
                canvas.drawText("Total Chamados: $totalTickets", marginX + 14f, currentY + 21f, paint)
                canvas.drawText("Concluídos: $completedTickets", marginX + 145f, currentY + 21f, paint)
                canvas.drawText("Em Andamento: $inProgressTickets", marginX + 250f, currentY + 21f, paint)
                canvas.drawText("Horas TI: ${totalHours}h ${totalMinutes}m", marginX + 380f, currentY + 21f, paint)

                currentY += 48f
            }

            // Problem Type Chart inside General Attendance Report
            val problemStats = com.example.ui.components.aggregateTicketsByProblemType(tickets)
            if (problemStats.isNotEmpty()) {
                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 10f
                canvas.drawText("GRÁFICO POR TIPO DE PROBLEMAS", marginX, currentY, paint)
                currentY += 8f

                val topStats = problemStats.take(6)
                val chartCardHeight = maxOf(120f, (topStats.size * 18f) + 22f)
                paint.color = Color.rgb(248, 250, 252)
                canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + chartCardHeight, 8f, 8f, paint)

                // Left Donut Chart
                val cx = marginX + 64f
                val cy = currentY + chartCardHeight / 2f
                val outerR = 44f
                val innerR = 23f
                val oval = RectF(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
                val slicePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
                var startAngle = -90f
                problemStats.forEach { stat ->
                    val sweep = (stat.percentage / 100f) * 360f
                    slicePaint.color = stat.colorHex.toInt()
                    canvas.drawArc(oval, startAngle, sweep, true, slicePaint)
                    startAngle += sweep
                }
                val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(248, 250, 252)
                    style = Paint.Style.FILL
                }
                canvas.drawCircle(cx, cy, innerR, holePaint)

                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 11.5f
                val totalStr = "${tickets.size}"
                canvas.drawText(totalStr, cx - paint.measureText(totalStr) / 2f, cy + 2f, paint)
                paint.color = Color.rgb(100, 116, 139)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 6.5f
                val chLabel = if (tickets.size == 1) "chamado" else "chamados"
                canvas.drawText(chLabel, cx - paint.measureText(chLabel) / 2f, cy + 11f, paint)

                // Right Horizontal Bars + Labels
                val maxCatCount = (topStats.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1).toFloat()
                val labelX = marginX + 132f
                val barX = marginX + 265f
                val barMaxW = 145f
                var rowY = currentY + 18f

                topStats.forEach { stat ->
                    slicePaint.color = stat.colorHex.toInt()
                    canvas.drawRoundRect(labelX, rowY - 7f, labelX + 8f, rowY + 1f, 2f, 2f, slicePaint)

                    paint.color = Color.rgb(30, 41, 59)
                    paint.typeface = Typeface.DEFAULT
                    paint.textSize = 8f
                    canvas.drawText(stat.category.take(21), labelX + 12f, rowY, paint)

                    paint.color = Color.rgb(226, 232, 240)
                    canvas.drawRoundRect(barX, rowY - 7f, barX + barMaxW, rowY + 2f, 3f, 3f, paint)

                    val barW = ((stat.count.toFloat() / maxCatCount) * barMaxW).coerceAtLeast(6f)
                    paint.color = stat.colorHex.toInt()
                    canvas.drawRoundRect(barX, rowY - 7f, barX + barW, rowY + 2f, 3f, 3f, paint)

                    val pctStr = String.format(Locale("pt", "BR"), "%.0f%%", stat.percentage)
                    val rightLabel = "${stat.count} ($pctStr)"
                    paint.color = Color.rgb(15, 23, 42)
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 8f
                    val rWidth = paint.measureText(rightLabel)
                    canvas.drawText(rightLabel, marginX + contentWidth - 10f - rWidth, rowY, paint)

                    rowY += 18f
                }

                currentY += chartCardHeight + 14f
            }

            // Attendance by Branch Chart (only when branches exist)
            val branchStats = com.example.ui.components.aggregateTicketsByBranch(tickets)
            if (branchStats.isNotEmpty()) {
                val neededHeight = estimateBranchAttendancePdfHeight(branchStats)
                if (currentY + neededHeight > pageHeight - 50f) {
                    drawFooter(canvas, pageNumber)
                    document.finishPage(page)

                    pageNumber++
                    pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                    page = document.startPage(pageInfo)
                    canvas = page.canvas
                    currentY = 40f

                    paint.color = Color.rgb(0, 119, 182)
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 11f
                    canvas.drawText("RELATÓRIO DE PRODUTIVIDADE & SERVIÇOS (Continuação)", marginX, currentY + 12f, paint)
                    currentY += 32f
                }
                currentY = drawBranchAttendancePdfCard(
                    canvas = canvas,
                    paint = paint,
                    tickets = tickets,
                    branchStats = branchStats,
                    startY = currentY,
                    marginX = marginX,
                    contentWidth = contentWidth,
                    includeValues = includeValues
                )
            }

            if (currentY + 45f > pageHeight - 45f) {
                drawFooter(canvas, pageNumber)
                document.finishPage(page)

                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                currentY = 40f

                paint.color = Color.rgb(0, 119, 182)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 11f
                canvas.drawText("RELATÓRIO DE PRODUTIVIDADE & SERVIÇOS (Continuação)", marginX, currentY + 12f, paint)
                currentY += 32f
            }

            // Table Header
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
                if (includeValues) {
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
                } else {
                    canvas.drawText(ticket.ticketNumber, marginX + 6f, line1Y, paint)
                    canvas.drawText(ticket.clientName.take(28), marginX + 70f, line1Y, paint)
                    canvas.drawText(ticket.category.take(19), marginX + 235f, line1Y, paint)
                    canvas.drawText(ticket.formattedDuration, marginX + 345f, line1Y, paint)
                    canvas.drawText(ticket.status.label, marginX + 415f, line1Y, paint)
                    if (hasBranch) {
                        paint.color = Color.rgb(2, 132, 199)
                        paint.textSize = 7f
                        canvas.drawText("Loja/Filial: ${ticket.clientBranch.take(40)}", marginX + 70f, currentY + 22f, paint)
                    }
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
        periodLabel: String,
        includeValues: Boolean = true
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
                c.drawLine(marginX, pageHeight - 36f, marginX + contentWidth, pageHeight - 36f, paint)
                c.drawText("Belotto Informática • Relatório de Atendimentos • Cliente: ${client.name}", marginX, pageHeight - 24f, paint)
                val pStr = "Página $pNum"
                val pWidth = paint.measureText(pStr)
                c.drawText(pStr, marginX + contentWidth - pWidth, pageHeight - 24f, paint)
                paint.color = Color.rgb(2, 132, 199)
                c.drawText(resolveCompanyWebsite(company), marginX, pageHeight - 12f, paint)
            }

            fun drawTableHeader(c: Canvas, y: Float) {
                paint.color = Color.rgb(226, 232, 240)
                c.drawRect(marginX, y, marginX + contentWidth, y + 18f, paint)

                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 8f
                if (includeValues) {
                    c.drawText("DATA", marginX + 6f, y + 12f, paint)
                    c.drawText("OS / TÍTULO DO ATENDIMENTO", marginX + 65f, y + 12f, paint)
                    c.drawText("EQUIPAMENTO", marginX + 240f, y + 12f, paint)
                    c.drawText("TEMPO", marginX + 350f, y + 12f, paint)
                    c.drawText("STATUS", marginX + 410f, y + 12f, paint)
                    c.drawText("VALOR", marginX + 465f, y + 12f, paint)
                } else {
                    c.drawText("DATA", marginX + 6f, y + 12f, paint)
                    c.drawText("OS / TÍTULO DO ATENDIMENTO", marginX + 65f, y + 12f, paint)
                    c.drawText("EQUIPAMENTO", marginX + 265f, y + 12f, paint)
                    c.drawText("TEMPO", marginX + 385f, y + 12f, paint)
                    c.drawText("STATUS", marginX + 445f, y + 12f, paint)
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
            val hasClientLogo = hasClientLogo(client)
            val profileCardHeight = when {
                hasRegisteredBranches -> 60f
                hasClientLogo -> 54f
                else -> 46f
            }
            paint.color = Color.rgb(241, 245, 249)
            canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + profileCardHeight, paint)

            val attendanceLogoOffsetX = drawClientLogoLeftOfName(canvas, client, marginX + 10f, currentY + 7f, boxSize = 40f)
            val attendanceTextX = marginX + 12f + attendanceLogoOffsetX

            paint.color = Color.rgb(2, 132, 199)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 11f
            canvas.drawText("CLIENTE: ${client.name.uppercase()}", attendanceTextX, currentY + 18f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(71, 85, 105)
            canvas.drawText("CPF/CNPJ: ${client.document} | Telefone: ${client.phone} | E-mail: ${client.email}", attendanceTextX, currentY + 34f, paint)

            if (hasRegisteredBranches) {
                paint.color = Color.rgb(2, 132, 199)
                paint.textSize = 8.5f
                canvas.drawText("Lojas / Filiais: ${client.branches.joinToString(" • ").take(75)}", attendanceTextX, currentY + 49f, paint)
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

            if (includeValues) {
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
            } else {
                paint.color = Color.rgb(248, 250, 252)
                canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 28f, paint)

                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 9f
                canvas.drawText("Total de Chamados: $clientTicketsCount", marginX + 12f, currentY + 18f, paint)
                canvas.drawText("Concluídos: ${tickets.count { it.status.name == "CONCLUIDO" }}", marginX + 180f, currentY + 18f, paint)
                canvas.drawText("Tempo Total: ${clientHours}h ${clientMinutes}m", marginX + 320f, currentY + 18f, paint)

                currentY += 42f
            }

            // Attendance by Branch Chart (only when branches exist)
            val branchStats = com.example.ui.components.aggregateTicketsByBranch(tickets)
            if (branchStats.isNotEmpty()) {
                val neededHeight = estimateBranchAttendancePdfHeight(branchStats)
                if (currentY + neededHeight > pageHeight - 50f) {
                    drawFooter(canvas, pageNumber)
                    document.finishPage(page)

                    pageNumber++
                    pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                    page = document.startPage(pageInfo)
                    canvas = page.canvas
                    currentY = 40f

                    paint.color = Color.rgb(0, 119, 182)
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 11f
                    canvas.drawText("RELATÓRIO DE ATENDIMENTOS TÉCNICOS (Continuação)", marginX, currentY + 12f, paint)
                    currentY += 32f
                }
                currentY = drawBranchAttendancePdfCard(
                    canvas = canvas,
                    paint = paint,
                    tickets = tickets,
                    branchStats = branchStats,
                    startY = currentY,
                    marginX = marginX,
                    contentWidth = contentWidth,
                    includeValues = includeValues
                )
            }

            if (currentY + 45f > pageHeight - 50f) {
                drawFooter(canvas, pageNumber)
                document.finishPage(page)

                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                currentY = 40f

                paint.color = Color.rgb(0, 119, 182)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 11f
                canvas.drawText("RELATÓRIO DE ATENDIMENTOS TÉCNICOS (Continuação)", marginX, currentY + 12f, paint)
                currentY += 32f
            }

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
                if (includeValues) {
                    canvas.drawText("${ticket.ticketNumber} - ${ticket.title.take(32)}", marginX + 65f, line1Y, paint)
                    canvas.drawText(ticket.equipment.ifBlank { "-" }.take(18), marginX + 240f, line1Y, paint)
                    canvas.drawText(ticket.formattedDuration, marginX + 350f, line1Y, paint)
                    canvas.drawText(ticket.status.label, marginX + 410f, line1Y, paint)
                    canvas.drawText(formatMoney(ticket.totalAmount), marginX + 465f, line1Y, paint)
                } else {
                    canvas.drawText("${ticket.ticketNumber} - ${ticket.title.take(36)}", marginX + 65f, line1Y, paint)
                    canvas.drawText(ticket.equipment.ifBlank { "-" }.take(20), marginX + 265f, line1Y, paint)
                    canvas.drawText(ticket.formattedDuration, marginX + 385f, line1Y, paint)
                    canvas.drawText(ticket.status.label, marginX + 445f, line1Y, paint)
                }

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
            if (includeValues) {
                canvas.drawText(formatMoney(clientTotalRevenue), marginX + 460f, currentY + 14f, paint)
            }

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

        val solution = resolveAppliedSolutionText(ticket)
        if (solution.isNotBlank()) {
            sb.append("\n*Solução Aplicada:*\n$solution\n")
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

        if (ticket.fiscalNoteAttachments.isNotEmpty()) {
            sb.append("────────────────────────────\n")
            sb.append("*Nota Fiscal Anexa:* ${ticket.fiscalNoteAttachments.joinToString(", ") { it.displayName }}\n")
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

    fun shareInvoiceWhatsAppText(
        context: Context,
        ticket: Ticket,
        company: CompanyProfile,
        attachedSales: List<Sale> = emptyList(),
        clients: List<Client> = emptyList(),
        client: Client? = null
    ) {
        val text = buildInvoiceWhatsAppText(ticket, company)
        val attachedFiles = AttachmentHelper.resolveExistingAttachmentFiles(ticket.fiscalNoteAttachments) +
            buildSalePdfAttachments(context, attachedSales, clients, client, company)
        if (attachedFiles.isNotEmpty()) {
            val intentWithFiles = AttachmentHelper.buildFilesShareIntent(
                context = context,
                filesWithMime = attachedFiles,
                subject = "Fatura ${ticket.ticketNumber} - ${ticket.clientName}",
                bodyText = text
            )
            if (intentWithFiles != null) {
                val chooserTitle = when {
                    ticket.fiscalNoteAttachments.isNotEmpty() && attachedSales.isNotEmpty() ->
                        "Enviar Fatura + Nota Fiscal + PDF da Venda via WhatsApp"
                    attachedSales.isNotEmpty() ->
                        "Enviar Fatura + PDF da Venda via WhatsApp"
                    else ->
                        "Enviar Fatura + Nota Fiscal via WhatsApp"
                }
                context.startActivity(Intent.createChooser(intentWithFiles, chooserTitle))
                return
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Fatura ${ticket.ticketNumber} - ${ticket.clientName}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Enviar Fatura via WhatsApp"))
    }

    fun shareInvoice(
        context: Context,
        ticket: Ticket,
        company: CompanyProfile,
        client: Client? = null,
        attachedSales: List<Sale> = emptyList(),
        clients: List<Client> = emptyList()
    ) {
        val pdf = generateInvoicePdf(context, ticket, client, company) ?: return
        val fiscalFiles = AttachmentHelper.resolveExistingAttachmentFiles(ticket.fiscalNoteAttachments)
        val salePdfFiles = buildSalePdfAttachments(context, attachedSales, clients, client, company)
        val attachedFiles = fiscalFiles + salePdfFiles
        if (attachedFiles.isEmpty()) {
            shareFile(context, pdf, "application/pdf", "Compartilhar Fatura ${ticket.ticketNumber}")
            return
        }
        val allFiles = listOf(pdf to "application/pdf") + attachedFiles
        val extraParts = buildList {
            if (fiscalFiles.isNotEmpty()) add("Nota Fiscal")
            if (salePdfFiles.isNotEmpty()) add("PDF da(s) Venda(s)")
        }
        val extraSummary = extraParts.joinToString(" e ")
        val multiIntent = AttachmentHelper.buildFilesShareIntent(
            context = context,
            filesWithMime = allFiles,
            subject = buildTicketInvoiceEmailSubject(ticket, company),
            bodyText = "Segue em anexo a Fatura ${ticket.ticketNumber} (${ticket.title}) acompanhada de $extraSummary."
        )
        if (multiIntent != null) {
            context.startActivity(Intent.createChooser(multiIntent, "Compartilhar Fatura + ${extraParts.joinToString(" + ")}"))
        }
    }

    fun buildTicketInvoiceEmailSubject(ticket: Ticket, company: CompanyProfile): String {
        val compName = company.companyName.ifBlank { "Belotto Tech" }
        return "Fatura ${ticket.ticketNumber} - ${ticket.title} | $compName"
    }

    fun buildTicketInvoiceEmailBody(
        ticket: Ticket,
        company: CompanyProfile,
        includePdfInvoice: Boolean,
        attachmentNames: List<String> = ticket.fiscalNoteAttachments.map { it.displayName },
        attachedSaleNumbers: List<String> = emptyList()
    ): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val sb = StringBuilder()

        sb.append("Olá, ${ticket.clientName}!\n\n")
        val extras = buildList {
            if (attachmentNames.isNotEmpty()) add("Nota Fiscal (${attachmentNames.joinToString(", ")})")
            if (attachedSaleNumbers.isNotEmpty()) add("PDF da(s) venda(s) (${attachedSaleNumbers.joinToString(", ")})")
        }
        when {
            includePdfInvoice && extras.isNotEmpty() ->
                sb.append("Segue em anexo a fatura de serviços (${ticket.ticketNumber}) acompanhada de ${extras.joinToString(" e ")}.\n\n")
            extras.isNotEmpty() ->
                sb.append("Segue em anexo ${extras.joinToString(" e ")} referente à fatura de serviços ${ticket.ticketNumber}.\n\n")
            includePdfInvoice ->
                sb.append("Segue em anexo o PDF da fatura de serviços ${ticket.ticketNumber}.\n\n")
            else ->
                sb.append("Segue abaixo o detalhamento da fatura de serviços ${ticket.ticketNumber}.\n\n")
        }

        sb.append("Resumo da Fatura:\n")
        sb.append("- Ordem de Serviço: ${ticket.ticketNumber}\n")
        sb.append("- Serviço: ${ticket.title}\n")
        if (ticket.clientBranch.isNotBlank()) {
            sb.append("- Loja / Filial: ${ticket.clientBranch}\n")
        }
        sb.append("- Status: ${if (ticket.isPaid) "PAGO" else "PAGAMENTO PENDENTE"}\n")
        sb.append("- Valor Total: ${formatMoney(ticket.totalAmount)}\n\n")

        val appliedSolution = resolveAppliedSolutionText(ticket)
        if (appliedSolution.isNotBlank()) {
            sb.append("Solução Aplicada:\n$appliedSolution\n\n")
        }

        if (!ticket.isPaid && company.pixKey.isNotBlank()) {
            sb.append("Dados para Pagamento (PIX):\n")
            sb.append("- Chave (${company.pixKeyType}): ${company.pixKey}\n")
            sb.append("- Favorecido: $compName\n")
            if (company.bankInfo.isNotBlank()) {
                sb.append("- Banco: ${company.bankInfo}\n")
            }
            sb.append("\n")
        }

        sb.append("Atenciosamente,\n")
        sb.append("$techName • $compName\n")
        if (company.phone.isNotBlank()) sb.append("Telefone/WhatsApp: ${company.phone}\n")
        if (company.email.isNotBlank()) sb.append("E-mail: ${company.email}\n")
        sb.append(resolveCompanyWebsite(company))
        return sb.toString().trimEnd()
    }

    fun shareTicketInvoiceEmail(
        context: Context,
        ticket: Ticket,
        company: CompanyProfile,
        recipientEmailsOverride: List<String>? = null,
        attachInvoicePdf: Boolean = true,
        client: Client? = null,
        attachedSales: List<Sale> = emptyList(),
        clients: List<Client> = emptyList()
    ): Boolean {
        val recipients = ContractBillingHelper.parseEmailList(
            recipientEmailsOverride?.joinToString(",") ?: ticket.clientEmail
        )
        val filesWithMime = mutableListOf<Pair<File, String>>()
        var pdfIncluded = false
        if (attachInvoicePdf) {
            generateInvoicePdf(context, ticket, client, company)?.let {
                filesWithMime.add(it to "application/pdf")
                pdfIncluded = true
            }
        }
        val fiscalAttachments = AttachmentHelper.resolveExistingAttachmentFiles(ticket.fiscalNoteAttachments)
        filesWithMime.addAll(fiscalAttachments)
        val salePdfAttachments = buildSalePdfAttachments(context, attachedSales, clients, client, company)
        filesWithMime.addAll(salePdfAttachments)

        val subject = buildTicketInvoiceEmailSubject(ticket, company)
        val body = buildTicketInvoiceEmailBody(
            ticket = ticket,
            company = company,
            includePdfInvoice = pdfIncluded,
            attachmentNames = ticket.fiscalNoteAttachments.map { it.displayName },
            attachedSaleNumbers = if (salePdfAttachments.isNotEmpty()) attachedSales.distinctBy { it.id }.map { it.saleNumber } else emptyList()
        )

        val fileIntent = AttachmentHelper.buildFilesShareIntent(
            context = context,
            filesWithMime = filesWithMime,
            subject = subject,
            bodyText = body,
            recipientEmails = recipients
        )
        if (fileIntent != null) {
            context.startActivity(Intent.createChooser(fileIntent, "Enviar Fatura por E-mail"))
            return true
        }

        val mailtoTarget = if (recipients.size == 1) Uri.encode(recipients.first()) else ""
        try {
            val emailIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$mailtoTarget")).apply {
                if (recipients.isNotEmpty()) putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray())
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(emailIntent, "Enviar Fatura por E-mail"))
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                if (recipients.isNotEmpty()) putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray())
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(fallback, "Enviar Fatura por E-mail"))
        }
        return true
    }

    fun buildReceiptWhatsAppText(ticket: Ticket, company: CompanyProfile): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val sb = StringBuilder()

        sb.append("*${compName.uppercase()}*\n")
        sb.append("_Soluções em TI & Suporte_\n")
        sb.append("✅ *RECIBO DE PAGAMENTO CONFIRMADO*\n")
        sb.append("*Referente à OS:* ${ticket.ticketNumber}\n")
        sb.append("*Data do Pagamento:* ${shortDateFormat.format(Date(ticket.paidAt ?: System.currentTimeMillis()))}\n")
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
                val siteStr = resolveCompanyWebsite(company)
                paint.color = Color.rgb(148, 163, 184)
                paint.textSize = 8f
                paint.typeface = Typeface.DEFAULT
                canvas.drawText("Recibo ${ticket.ticketNumber} • Página $pageNumber", marginX, pageHeight - 28f, paint)
                paint.color = Color.rgb(2, 132, 199)
                canvas.drawText(siteStr, marginX + contentWidth - paint.measureText(siteStr), pageHeight - 28f, paint)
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
            canvas.drawText("Data do Pagamento: ${dateFormat.format(Date(ticket.paidAt ?: System.currentTimeMillis()))} | Situação: PAGO / QUITADO", marginX + 14f, currentY + 39f, paint)

            currentY += 68f

            // 3. Payer Info
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10.5f
            canvas.drawText("RECEBEMOS DE:", marginX, currentY, paint)

            currentY += 8f
            val receiptLogoTop = currentY
            val receiptLogoOffsetX = drawClientLogoLeftOfName(canvas, client, marginX, receiptLogoTop, boxSize = 40f)
            val receiptClientTextX = marginX + receiptLogoOffsetX

            currentY += 12f
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("Cliente: ${client?.name ?: ticket.clientName}", receiptClientTextX, currentY, paint)
            client?.document?.let {
                if (it.isNotBlank()) canvas.drawText("CPF/CNPJ: $it", maxOf(marginX + 275f, receiptClientTextX + 220f), currentY, paint)
            }
            if (ticket.clientBranch.isNotBlank()) {
                currentY += 12f
                canvas.drawText("Loja / Filial: ${ticket.clientBranch}", receiptClientTextX, currentY, paint)
            }
            currentY += 12f
            canvas.drawText("Referente ao serviço: ${ticket.title}", receiptClientTextX, currentY, paint)
            if (ticket.equipment.isNotBlank()) {
                currentY += 12f
                canvas.drawText("Equipamento: ${ticket.equipment}", receiptClientTextX, currentY, paint)
            }

            currentY = maxOf(currentY + 20f, if (receiptLogoOffsetX > 0f) receiptLogoTop + 52f else currentY + 20f)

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
            val siteUrl = resolveCompanyWebsite(company)
            paint.color = Color.rgb(148, 163, 184)
            paint.textSize = 8f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText(buildReceiptIssuedByLine(company), marginX, pageHeight - 42f, paint)
            canvas.drawText("Documento gerado eletronicamente por Belotto Tech em ${dateFormat.format(Date())}", marginX, pageHeight - 30f, paint)
            paint.color = Color.rgb(2, 132, 199)
            canvas.drawText(siteUrl, marginX, pageHeight - 17f, paint)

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

    fun shareReceiptPdf(
        context: Context,
        ticket: Ticket,
        company: CompanyProfile,
        client: Client? = null
    ) {
        val pdf = generateReceiptPdf(context, ticket, client, company)
        if (pdf != null) {
            shareFile(context, pdf, "application/pdf", "Compartilhar Recibo ${ticket.ticketNumber}")
        }
    }

    fun shareGeneralReport(
        context: Context,
        tickets: List<Ticket>,
        periodLabel: String,
        company: CompanyProfile,
        includeValues: Boolean = true
    ) {
        val pdf = generateProductivityPdf(context, tickets, company, periodLabel, includeValues)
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
        maxDim: Int = RAT_PHOTO_MAX_DIM,
        jpegQuality: Int = RAT_PHOTO_JPEG_QUALITY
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
                inScaled = false
                inDither = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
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
                        BitmapFactory.Options().apply {
                            inScaled = false
                            inDither = false
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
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
        company: CompanyProfile,
        client: Client? = null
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
            val hasRatClientLogo = hasClientLogo(client)
            val clientBoxHeight = when {
                hasBranch && hasRatClientLogo -> 72f
                hasBranch -> 68f
                hasRatClientLogo -> 64f
                else -> 54f
            }
            paint.color = Color.rgb(248, 250, 252)
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + clientBoxHeight, 6f, 6f, paint)

            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 9f
            canvas.drawText("DADOS DO CLIENTE & EQUIPAMENTO", marginX + 12f, currentY + 16f, paint)

            val ratLogoOffsetX = drawClientLogoLeftOfName(canvas, client, marginX + 12f, currentY + 22f, boxSize = 36f)
            val ratClientTextX = marginX + 12f + ratLogoOffsetX

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 8.5f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("Cliente: ${ticket.clientName}    •    Contato: ${ticket.clientPhone.ifBlank { "Não informado" }}", ratClientTextX, currentY + 32f, paint)
            if (hasBranch) {
                paint.color = Color.rgb(2, 132, 199)
                canvas.drawText("Loja / Filial: ${ticket.clientBranch}", ratClientTextX, currentY + 46f, paint)
                paint.color = Color.rgb(51, 65, 85)
                val equipStr = if (ticket.equipment.isNotBlank()) ticket.equipment else "Equipamento não especificado"
                canvas.drawText("Equipamento: $equipStr    •    Categoria: ${ticket.category}    •    Prioridade: ${ticket.priority.label}", ratClientTextX, currentY + 60f, paint)
            } else {
                val equipStr = if (ticket.equipment.isNotBlank()) ticket.equipment else "Equipamento não especificado"
                canvas.drawText("Equipamento: $equipStr    •    Categoria: ${ticket.category}    •    Prioridade: ${ticket.priority.label}", ratClientTextX, currentY + 46f, paint)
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
            canvas.drawText(buildRatTimeSummaryDatesLine(ticket), marginX + 210f, currentY + 24f, paint)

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
                    val ratSiteStr = resolveCompanyWebsite(company)
                    paint.color = Color.rgb(148, 163, 184)
                    paint.textSize = 8f
                    paint.typeface = Typeface.DEFAULT
                    canvas.drawText("RAT ${ticket.ticketNumber} • Página $pageNumber", marginX, pageHeight - 24f, paint)
                    paint.color = Color.rgb(2, 132, 199)
                    canvas.drawText(ratSiteStr, marginX + contentWidth - paint.measureText(ratSiteStr), pageHeight - 24f, paint)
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
                        val ratSiteStr = resolveCompanyWebsite(company)
                        paint.color = Color.rgb(148, 163, 184)
                        paint.textSize = 8f
                        paint.typeface = Typeface.DEFAULT
                        canvas.drawText("RAT ${ticket.ticketNumber} • Página $pageNumber", marginX, pageHeight - 24f, paint)
                        paint.color = Color.rgb(2, 132, 199)
                        canvas.drawText(ratSiteStr, marginX + contentWidth - paint.measureText(ratSiteStr), pageHeight - 24f, paint)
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

                            val bmp = loadDownsampledBitmap(
                                context = context,
                                pathOrUri = path,
                                maxDim = RAT_PHOTO_MAX_DIM,
                                jpegQuality = RAT_PHOTO_JPEG_QUALITY
                            )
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
                val ratSiteStr = resolveCompanyWebsite(company)
                paint.color = Color.rgb(148, 163, 184)
                paint.textSize = 8f
                paint.typeface = Typeface.DEFAULT
                canvas.drawText("RAT ${ticket.ticketNumber} • Página $pageNumber", marginX, pageHeight - 24f, paint)
                paint.color = Color.rgb(2, 132, 199)
                canvas.drawText(ratSiteStr, marginX + contentWidth - paint.measureText(ratSiteStr), pageHeight - 24f, paint)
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
            val siteUrl = resolveCompanyWebsite(company)
            paint.color = Color.rgb(148, 163, 184)
            paint.textSize = 8f
            canvas.drawText("Documento de comprovação de atendimento técnico sem valor fiscal ou de cobrança.", marginX, pageHeight - 40f, paint)
            canvas.drawText("Agradecemos a confiança! • Emitido eletronicamente em ${dateFormat.format(Date())}", marginX, pageHeight - 28f, paint)
            paint.color = Color.rgb(2, 132, 199)
            canvas.drawText(siteUrl, marginX, pageHeight - 15f, paint)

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

    fun shareRatReport(
        context: Context,
        ticket: Ticket,
        company: CompanyProfile,
        client: Client? = null
    ) {
        val pdf = generateRatPdf(context, ticket, company, client)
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

    fun shareWorkOrderReport(
        context: Context,
        ticket: Ticket,
        company: CompanyProfile,
        client: Client? = null
    ) {
        val pdf = generateInvoicePdf(context, ticket, client, company)
        if (pdf != null) {
            shareFile(context, pdf, "application/pdf", "Compartilhar Ordem de Serviço ${ticket.ticketNumber}")
        }
    }

    fun shareClientAttendanceReport(
        context: Context,
        tickets: List<Ticket>,
        client: Client,
        periodLabel: String,
        company: CompanyProfile,
        includeValues: Boolean = true
    ) {
        val pdf = generateClientAttendancePdf(context, client, tickets, company, periodLabel, includeValues)
        if (pdf != null) {
            shareFile(context, pdf, "application/pdf", "Compartilhar Relatório de Atendimentos - ${client.name}")
        }
    }

    fun generateProblemTypeChartPdf(
        context: Context,
        tickets: List<Ticket>,
        client: Client?,
        company: CompanyProfile,
        periodLabel: String,
        includeValues: Boolean = true
    ): File? {
        if (tickets.isEmpty()) return null
        return try {
            val stats = com.example.ui.components.aggregateTicketsByProblemType(tickets)
            if (stats.isEmpty()) return null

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
                c.drawLine(marginX, pageHeight - 36f, marginX + contentWidth, pageHeight - 36f, paint)
                c.drawText("Belotto Tech • Relatório com Gráficos por Tipo de Problema • $periodLabel", marginX, pageHeight - 24f, paint)
                val pStr = "Página $pNum"
                val pWidth = paint.measureText(pStr)
                c.drawText(pStr, marginX + contentWidth - pWidth, pageHeight - 24f, paint)
                paint.color = Color.rgb(2, 132, 199)
                c.drawText(resolveCompanyWebsite(company), marginX, pageHeight - 12f, paint)
            }

            fun startNewPage(sectionSubtitle: String) {
                drawFooter(canvas, pageNumber)
                document.finishPage(page)

                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                currentY = 40f

                paint.color = Color.rgb(0, 119, 182)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 11f
                canvas.drawText("GRÁFICOS POR TIPO DE PROBLEMA ($sectionSubtitle)", marginX, currentY + 12f, paint)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8.5f
                paint.color = Color.rgb(71, 85, 105)
                canvas.drawText("${company.companyName.uppercase()} • $periodLabel", marginX, currentY + 24f, paint)
                currentY += 32f
                paint.color = Color.rgb(0, 180, 216)
                paint.strokeWidth = 1.5f
                canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)
                currentY += 14f
            }

            fun drawProblemTableHeader(c: Canvas, y: Float) {
                paint.color = Color.rgb(226, 232, 240)
                c.drawRect(marginX, y, marginX + contentWidth, y + 20f, paint)
                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 8f
                if (includeValues) {
                    c.drawText("TIPO DE PROBLEMA", marginX + 8f, y + 13f, paint)
                    c.drawText("QTD", marginX + 195f, y + 13f, paint)
                    c.drawText("%", marginX + 245f, y + 13f, paint)
                    c.drawText("CONCLUÍDOS", marginX + 295f, y + 13f, paint)
                    c.drawText("HORAS", marginX + 370f, y + 13f, paint)
                    c.drawText("FATURAMENTO", marginX + 435f, y + 13f, paint)
                } else {
                    c.drawText("TIPO DE PROBLEMA", marginX + 8f, y + 13f, paint)
                    c.drawText("QTD", marginX + 235f, y + 13f, paint)
                    c.drawText("%", marginX + 295f, y + 13f, paint)
                    c.drawText("CONCLUÍDOS", marginX + 355f, y + 13f, paint)
                    c.drawText("HORAS", marginX + 440f, y + 13f, paint)
                }
            }

            // 1. Company Logo & Info
            var logoDrawn = false
            val logoBitmap: Bitmap? = getHighResLogoBitmap(context, company)
            var headerOffset = 0f
            if (logoBitmap != null) {
                try {
                    val targetHeight = 52f
                    val aspectRatio = logoBitmap.width.toFloat() / logoBitmap.height.toFloat()
                    val targetWidth = (targetHeight * aspectRatio).coerceIn(40f, 145f)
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
            paint.textSize = 14f
            canvas.drawText("RELATÓRIO POR TIPO DE PROBLEMA", headerTextX, currentY + 15f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 8.5f
            paint.color = Color.rgb(71, 85, 105)
            canvas.drawText("${company.companyName.uppercase()} | Técnico: ${company.technicianName}", headerTextX, currentY + 29f, paint)
            canvas.drawText("Período / Filtros: $periodLabel", headerTextX, currentY + 41f, paint)
            canvas.drawText("Cliente: ${client?.name ?: "Todos os Clientes"} | Emissão: ${dateFormat.format(Date())}", headerTextX, currentY + 53f, paint)

            currentY += 68f
            paint.color = Color.rgb(0, 180, 216)
            paint.strokeWidth = 2f
            canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)
            currentY += 16f

            if (client != null) {
                paint.color = Color.rgb(241, 245, 249)
                canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 42f, 6f, 6f, paint)
                val chartLogoOffsetX = drawClientLogoLeftOfName(canvas, client, marginX + 8f, currentY + 5f, boxSize = 32f)
                val chartClientTextX = marginX + 10f + chartLogoOffsetX
                paint.color = Color.rgb(2, 132, 199)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 10.5f
                canvas.drawText("CLIENTE: ${client.name.uppercase()}", chartClientTextX, currentY + 19f, paint)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8.5f
                paint.color = Color.rgb(71, 85, 105)
                val docLine = buildString {
                    if (client.document.isNotBlank()) append("CPF/CNPJ: ${client.document}")
                    if (client.phone.isNotBlank()) {
                        if (isNotEmpty()) append(" | ")
                        append("Tel: ${client.phone}")
                    }
                    if (isEmpty()) append("Relatório filtrado por cliente")
                }
                canvas.drawText(docLine, chartClientTextX, currentY + 33f, paint)
                currentY += 52f
            }

            // 2. KPI Summary Box
            val totalSeconds = tickets.sumOf { it.workedSeconds }
            val totalHours = totalSeconds / 3600
            val totalMinutes = (totalSeconds % 3600) / 60
            val totalRevenue = tickets.sumOf { it.totalAmount }
            val totalCompleted = tickets.count { it.status.name == "CONCLUIDO" }

            paint.color = Color.rgb(241, 245, 249)
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 46f, 6f, 6f, paint)

            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 9.5f
            canvas.drawText("Chamados: ${tickets.size} ($totalCompleted ok)", marginX + 12f, currentY + 19f, paint)
            canvas.drawText("Tipos de Problema: ${stats.size}", marginX + 175f, currentY + 19f, paint)
            canvas.drawText("Horas: ${totalHours}h ${totalMinutes}m", marginX + 335f, currentY + 19f, paint)

            if (includeValues) {
                paint.color = Color.rgb(2, 132, 199)
                canvas.drawText("Faturamento Total: ${formatMoney(totalRevenue)}", marginX + 12f, currentY + 36f, paint)
                paint.color = Color.rgb(71, 85, 105)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8.5f
                canvas.drawText("Principal categoria: ${stats.first().category} (${stats.first().count}x)", marginX + 225f, currentY + 36f, paint)
            } else {
                paint.color = Color.rgb(71, 85, 105)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8.5f
                canvas.drawText("Principal categoria: ${stats.first().category} (${stats.first().count}x)", marginX + 12f, currentY + 36f, paint)
            }

            currentY += 62f

            // 3. Vector Donut Chart + Color Legend
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10.5f
            canvas.drawText("DISTRIBUIÇÃO PERCENTUAL POR TIPO DE PROBLEMA", marginX, currentY, paint)
            currentY += 14f

            val chartCenterX = marginX + 74f
            val chartCenterY = currentY + 68f
            val outerRadius = 58f
            val innerRadius = 31f
            val oval = RectF(
                chartCenterX - outerRadius,
                chartCenterY - outerRadius,
                chartCenterX + outerRadius,
                chartCenterY + outerRadius
            )

            val slicePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            var startAngle = -90f
            stats.forEach { stat ->
                val sweep = (stat.percentage / 100f) * 360f
                slicePaint.color = stat.colorHex.toInt()
                canvas.drawArc(oval, startAngle, sweep, true, slicePaint)
                startAngle += sweep
            }

            // White separator ring lines + inner hole
            val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            canvas.drawCircle(chartCenterX, chartCenterY, innerRadius, holePaint)

            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 14f
            val countStr = "${tickets.size}"
            val countWidth = paint.measureText(countStr)
            canvas.drawText(countStr, chartCenterX - countWidth / 2f, chartCenterY + 2f, paint)

            paint.color = Color.rgb(100, 116, 139)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 7.5f
            val subLabel = if (tickets.size == 1) "chamado" else "chamados"
            val subWidth = paint.measureText(subLabel)
            canvas.drawText(subLabel, chartCenterX - subWidth / 2f, chartCenterY + 13f, paint)

            // Legend right beside donut chart
            val legendX = marginX + 170f
            var legendY = currentY + 16f
            val maxLegendItems = stats.take(8)
            maxLegendItems.forEach { stat ->
                slicePaint.color = stat.colorHex.toInt()
                canvas.drawRoundRect(legendX, legendY - 8f, legendX + 10f, legendY + 2f, 2f, 2f, slicePaint)

                paint.color = Color.rgb(30, 41, 59)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8.5f
                canvas.drawText(stat.category.take(26), legendX + 16f, legendY, paint)

                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                val pctStr = String.format(Locale("pt", "BR"), "%.1f%%", stat.percentage)
                val rightStr = "${stat.count} ($pctStr)"
                val rightW = paint.measureText(rightStr)
                canvas.drawText(rightStr, marginX + contentWidth - rightW, legendY, paint)

                legendY += 17f
            }

            currentY += maxOf(148f, (maxLegendItems.size * 17f) + 20f)

            // 4. Horizontal Bar Chart
            if (currentY + 60f > pageHeight - 45f) {
                startNewPage("Continuação")
            }

            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10.5f
            canvas.drawText("GRÁFICO DE BARRAS POR CATEGORIA (VOLUME & PARTICIPAÇÃO)", marginX, currentY, paint)
            currentY += 16f

            val maxCount = (stats.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1).toFloat()
            val barStartX = marginX + 145f
            val barMaxWidth = 235f

            stats.forEach { stat ->
                if (currentY + 24f > pageHeight - 45f) {
                    startNewPage("Gráfico de Barras")
                }

                paint.color = Color.rgb(51, 65, 85)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 8.5f
                canvas.drawText(stat.category.take(24), marginX, currentY + 10f, paint)

                // Track background
                paint.color = Color.rgb(241, 245, 249)
                canvas.drawRoundRect(barStartX, currentY + 1f, barStartX + barMaxWidth, currentY + 13f, 4f, 4f, paint)

                // Colored bar
                val barW = ((stat.count.toFloat() / maxCount) * barMaxWidth).coerceAtLeast(8f)
                paint.color = stat.colorHex.toInt()
                canvas.drawRoundRect(barStartX, currentY + 1f, barStartX + barW, currentY + 13f, 4f, 4f, paint)

                // Right value label
                val pctStr = String.format(Locale("pt", "BR"), "%.1f%%", stat.percentage)
                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8f
                val barSummary = if (includeValues) {
                    "${stat.count} ch. ($pctStr) • ${formatMoney(stat.totalRevenue)}"
                } else {
                    "${stat.count} ch. ($pctStr)"
                }
                canvas.drawText(barSummary, barStartX + barMaxWidth + 8f, currentY + 10f, paint)

                currentY += 22f
            }

            currentY += 14f

            // 5. Detailed Summary Table
            if (currentY + 55f > pageHeight - 45f) {
                startNewPage("Tabela Analítica")
            }

            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10.5f
            canvas.drawText("DETALHAMENTO NUMÉRICO POR TIPO DE PROBLEMA", marginX, currentY, paint)
            currentY += 12f

            drawProblemTableHeader(canvas, currentY)
            currentY += 20f

            stats.forEachIndexed { index, stat ->
                if (currentY + 20f > pageHeight - 45f) {
                    startNewPage("Tabela Analítica")
                    drawProblemTableHeader(canvas, currentY)
                    currentY += 20f
                }

                if (index % 2 == 1) {
                    paint.color = Color.rgb(248, 250, 252)
                    canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 19f, paint)
                }

                val h = stat.totalSeconds / 3600
                val m = (stat.totalSeconds % 3600) / 60
                val pctStr = String.format(Locale("pt", "BR"), "%.1f%%", stat.percentage)

                paint.color = stat.colorHex.toInt()
                canvas.drawRoundRect(marginX + 6f, currentY + 5f, marginX + 13f, currentY + 12f, 2f, 2f, paint)

                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8f
                paint.color = Color.rgb(30, 41, 59)
                if (includeValues) {
                    canvas.drawText(stat.category.take(28), marginX + 18f, currentY + 13f, paint)
                    canvas.drawText("${stat.count}", marginX + 195f, currentY + 13f, paint)
                    canvas.drawText(pctStr, marginX + 245f, currentY + 13f, paint)
                    canvas.drawText("${stat.completedCount}", marginX + 305f, currentY + 13f, paint)
                    canvas.drawText("${h}h ${m}m", marginX + 370f, currentY + 13f, paint)
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.color = Color.rgb(2, 132, 199)
                    canvas.drawText(formatMoney(stat.totalRevenue), marginX + 435f, currentY + 13f, paint)
                } else {
                    canvas.drawText(stat.category.take(32), marginX + 18f, currentY + 13f, paint)
                    canvas.drawText("${stat.count}", marginX + 235f, currentY + 13f, paint)
                    canvas.drawText(pctStr, marginX + 295f, currentY + 13f, paint)
                    canvas.drawText("${stat.completedCount}", marginX + 365f, currentY + 13f, paint)
                    canvas.drawText("${h}h ${m}m", marginX + 440f, currentY + 13f, paint)
                }

                currentY += 19f
            }

            // Summary footer row
            if (currentY + 26f > pageHeight - 45f) {
                startNewPage("Totais")
            }
            currentY += 4f
            paint.color = Color.rgb(241, 245, 249)
            canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 20f, paint)
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 8.5f
            if (includeValues) {
                canvas.drawText("TOTAL GERAL", marginX + 8f, currentY + 13f, paint)
                canvas.drawText("${tickets.size}", marginX + 195f, currentY + 13f, paint)
                canvas.drawText("100%", marginX + 245f, currentY + 13f, paint)
                canvas.drawText("$totalCompleted", marginX + 305f, currentY + 13f, paint)
                canvas.drawText("${totalHours}h ${totalMinutes}m", marginX + 370f, currentY + 13f, paint)
                canvas.drawText(formatMoney(totalRevenue), marginX + 435f, currentY + 13f, paint)
            } else {
                canvas.drawText("TOTAL GERAL", marginX + 8f, currentY + 13f, paint)
                canvas.drawText("${tickets.size}", marginX + 235f, currentY + 13f, paint)
                canvas.drawText("100%", marginX + 295f, currentY + 13f, paint)
                canvas.drawText("$totalCompleted", marginX + 365f, currentY + 13f, paint)
                canvas.drawText("${totalHours}h ${totalMinutes}m", marginX + 440f, currentY + 13f, paint)
            }

            drawFooter(canvas, pageNumber)
            document.finishPage(page)

            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val reportFile = File(exportDir, "Relatorio_Graficos_Problemas_${System.currentTimeMillis()}.pdf")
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

    fun shareProblemTypeChartReport(
        context: Context,
        tickets: List<Ticket>,
        client: Client?,
        periodLabel: String,
        company: CompanyProfile,
        includeValues: Boolean = true
    ): Boolean {
        val pdf = generateProblemTypeChartPdf(context, tickets, client, company, periodLabel, includeValues) ?: return false
        shareFile(context, pdf, "application/pdf", "Compartilhar Gráficos por Tipo de Problema")
        return true
    }

    fun buildContractInvoiceWhatsAppText(invoice: ContractInvoice, company: CompanyProfile): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val sb = StringBuilder()

        sb.append("*${compName.uppercase()}*\n")
        sb.append("_Soluções em TI & Suporte Técnico_\n")
        sb.append("🧾 *FATURA DE CONTRATO FIXO*\n")
        sb.append("*Fatura:* ${invoice.invoiceNumber} | *Contrato:* ${invoice.contractNumber}\n")
        sb.append("*Referência:* ${invoice.referenceLabel}\n")
        sb.append("*Vencimento:* ${shortDateFormat.format(Date(invoice.dueDate))}\n")
        sb.append("*Status:* ${if (invoice.isPaid) "PAGO" else "EM ABERTO"}\n")
        sb.append("────────────────────────────\n")
        sb.append("*Cliente:* ${invoice.clientName}\n")
        if (invoice.clientBranch.isNotBlank()) {
            sb.append("*Loja / Filial:* ${invoice.clientBranch}\n")
        }
        sb.append("*Plano / Serviço:* ${invoice.title}\n")
        if (invoice.description.isNotBlank()) {
            sb.append("*Descrição:* ${invoice.description}\n")
        }
        sb.append("────────────────────────────\n")
        if (invoice.includedSales.isNotEmpty()) {
            sb.append("*Detalhamento da Cobrança:*\n")
            sb.append("• Contrato Fixo (${invoice.contractNumber}): ${formatMoney(invoice.contractBaseAmount)}\n")
            invoice.includedSales.forEach { s ->
                val summarySuffix = if (s.summary.isNotBlank()) " (${s.summary})" else ""
                sb.append("• Venda ${s.saleNumber} - ${s.title}$summarySuffix: ${formatMoney(s.amount)}\n")
            }
            sb.append("────────────────────────────\n")
        }
        sb.append("*VALOR TOTAL: ${formatMoney(invoice.amount)}*\n")

        if (!invoice.isPaid && company.pixKey.isNotBlank()) {
            sb.append("────────────────────────────\n")
            sb.append("*Dados para Pagamento (PIX):*\n")
            sb.append("Chave (${company.pixKeyType}): ${company.pixKey}\n")
            sb.append("Favorecido: $compName\n")
            if (company.bankInfo.isNotBlank()) {
                sb.append("Banco: ${company.bankInfo}\n")
            }
        }

        if (invoice.fiscalNoteAttachments.isNotEmpty()) {
            sb.append("────────────────────────────\n")
            sb.append("*Nota Fiscal Anexa:* ${invoice.fiscalNoteAttachments.joinToString(", ") { it.displayName }}\n")
        }

        sb.append("────────────────────────────\n")
        val notes = company.invoiceNotes.ifBlank { "Em caso de dúvidas, estamos à disposição." }
        sb.append("ℹ️ _${notes}_\n")
        sb.append("*Responsável:* $techName\n")
        if (company.phone.isNotBlank()) {
            sb.append("*WhatsApp:* ${company.phone}\n")
        }
        if (company.email.isNotBlank()) {
            sb.append("*E-mail:* ${company.email}")
        }
        return sb.toString().trimEnd()
    }

    fun buildContractInvoiceEmailSubject(
        invoice: ContractInvoice,
        company: CompanyProfile,
        pdfMode: ContractPdfMode? = null
    ): String {
        val compName = company.companyName.ifBlank { "Belotto Tech" }
        return when (pdfMode) {
            ContractPdfMode.ATTENDANCE_ONLY ->
                "Relatório de Atendimentos - ${invoice.clientName} (${invoice.referenceLabel}) | $compName"
            ContractPdfMode.INVOICE_AND_ATTENDANCE ->
                "Fatura ${invoice.invoiceNumber} + Relatório de Atendimentos (${invoice.referenceLabel}) | $compName"
            else ->
                "Fatura ${invoice.invoiceNumber} - ${invoice.title} (${invoice.referenceLabel}) | $compName"
        }
    }

    fun buildContractInvoiceEmailBody(
        invoice: ContractInvoice,
        company: CompanyProfile,
        hasPdfAttachment: Boolean = false,
        hasAttendanceReport: Boolean = false,
        pdfMode: ContractPdfMode = ContractPdfMode.INVOICE_ONLY,
        attachedSaleNumbers: List<String> = emptyList()
    ): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val sb = StringBuilder()

        sb.append("Olá, ${invoice.clientName}!\n\n")
        when {
            hasPdfAttachment && (pdfMode == ContractPdfMode.INVOICE_AND_ATTENDANCE || hasAttendanceReport && pdfMode != ContractPdfMode.ATTENDANCE_ONLY) -> {
                sb.append("Segue em anexo a fatura de contrato recorrente (${invoice.invoiceNumber}) acompanhada do Relatório de Atendimentos Técnicos referente ao período ${invoice.referenceLabel}.\n\n")
            }
            hasPdfAttachment && pdfMode == ContractPdfMode.ATTENDANCE_ONLY -> {
                sb.append("Segue em anexo o Relatório de Atendimentos Técnicos referente ao período ${invoice.referenceLabel}.\n\n")
            }
            hasPdfAttachment -> {
                sb.append("Segue em anexo a fatura de contrato recorrente (${invoice.invoiceNumber}) referente ao período ${invoice.referenceLabel}.\n\n")
            }
            else -> {
                sb.append("Segue abaixo o detalhamento da fatura de contrato recorrente referente ao período ${invoice.referenceLabel}.\n\n")
            }
        }

        if (pdfMode != ContractPdfMode.ATTENDANCE_ONLY || !hasPdfAttachment) {
            sb.append("Resumo da Fatura:\n")
            sb.append("- Fatura: ${invoice.invoiceNumber}\n")
            sb.append("- Contrato: ${invoice.contractNumber}\n")
            sb.append("- Referência: ${invoice.referenceLabel}\n")
            sb.append("- Serviço: ${invoice.title}\n")
            if (invoice.clientBranch.isNotBlank()) {
                sb.append("- Loja / Filial: ${invoice.clientBranch}\n")
            }
            if (invoice.description.isNotBlank()) {
                sb.append("- Descrição: ${invoice.description}\n")
            }
            sb.append("- Vencimento: ${shortDateFormat.format(Date(invoice.dueDate))}\n")
            sb.append("- Status: ${if (invoice.isPaid) "PAGO" else "EM ABERTO"}\n")
            if (invoice.includedSales.isNotEmpty()) {
                sb.append("- Valor do Contrato Fixo: ${formatMoney(invoice.contractBaseAmount)}\n")
                sb.append("- Vendas Incluídas (${invoice.includedSales.size}):\n")
                invoice.includedSales.forEach { s ->
                    sb.append("  • Venda ${s.saleNumber} - ${s.title}: ${formatMoney(s.amount)}\n")
                }
            }
            sb.append("- Valor Total: ${formatMoney(invoice.amount)}\n\n")

            if (!invoice.isPaid && company.pixKey.isNotBlank()) {
                sb.append("Dados para Pagamento (PIX):\n")
                sb.append("- Chave (${company.pixKeyType}): ${company.pixKey}\n")
                sb.append("- Favorecido: $compName\n")
                if (company.bankInfo.isNotBlank()) {
                    sb.append("- Banco: ${company.bankInfo}\n")
                }
                sb.append("\n")
            }
        }

        if (invoice.fiscalNoteAttachments.isNotEmpty()) {
            sb.append("Nota Fiscal Anexa: ${invoice.fiscalNoteAttachments.joinToString(", ") { it.displayName }}\n\n")
        }
        if (attachedSaleNumbers.isNotEmpty()) {
            sb.append("PDF(s) da(s) Venda(s) em Anexo: ${attachedSaleNumbers.joinToString(", ")}\n\n")
        }

        sb.append("Atenciosamente,\n")
        sb.append("$techName • $compName\n")
        if (company.phone.isNotBlank()) sb.append("Telefone/WhatsApp: ${company.phone}\n")
        if (company.email.isNotBlank()) sb.append("E-mail: ${company.email}\n")
        sb.append(resolveCompanyWebsite(company))
        return sb.toString().trimEnd()
    }

    fun generateContractInvoicePdf(
        context: Context,
        invoice: ContractInvoice,
        client: Client?,
        company: CompanyProfile
    ): File? {
        return try {
            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
            val page = document.startPage(pageInfo)
            val canvas: Canvas = page.canvas

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
                letterSpacing = 0f
                isLinearText = true
                isSubpixelText = true
            }
            var currentY = 40f
            val marginX = 40f
            val contentWidth = pageWidth - (marginX * 2)

            // 1. Company Logo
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
            paint.color = Color.rgb(0, 180, 216)
            paint.strokeWidth = 2f
            canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)
            currentY += 18f

            // 2. Invoice Header Banner
            paint.color = Color.rgb(240, 249, 255)
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 60f, 6f, 6f, paint)

            paint.color = Color.rgb(0, 119, 182)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 13f
            canvas.drawText("FATURA DE CONTRATO FIXO • ${invoice.invoiceNumber}", marginX + 14f, currentY + 21f, paint)

            paint.color = Color.rgb(71, 85, 105)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            canvas.drawText(
                "Contrato: ${invoice.contractNumber} | Referência: ${invoice.referenceLabel} | Emissão: ${shortDateFormat.format(Date(invoice.createdAt))}",
                marginX + 14f,
                currentY + 37f,
                paint
            )
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.color = if (invoice.isPaid) Color.rgb(16, 185, 129) else Color.rgb(2, 132, 199)
            canvas.drawText(
                "Vencimento: ${shortDateFormat.format(Date(invoice.dueDate))} | Status: ${if (invoice.isPaid) "PAGO" else "EM ABERTO"}",
                marginX + 14f,
                currentY + 51f,
                paint
            )

            currentY += 76f

            // 3. Client Information
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 11f
            canvas.drawText("DADOS DO CLIENTE", marginX, currentY, paint)

            currentY += 8f
            val contractInvLogoTop = currentY
            val contractInvLogoOffsetX = drawClientLogoLeftOfName(canvas, client, marginX, contractInvLogoTop, boxSize = 40f)
            val contractInvTextX = marginX + contractInvLogoOffsetX

            currentY += 12f
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("Cliente: ${client?.name ?: invoice.clientName}", contractInvTextX, currentY, paint)
            client?.document?.takeIf { it.isNotBlank() }?.let { doc ->
                canvas.drawText("CPF/CNPJ: $doc", maxOf(marginX + 275f, contractInvTextX + 220f), currentY, paint)
            }

            if (invoice.clientBranch.isNotBlank()) {
                currentY += 13f
                canvas.drawText("Loja / Filial: ${invoice.clientBranch}", contractInvTextX, currentY, paint)
            }

            currentY += 13f
            val phoneDisplay = (client?.phone?.takeIf { it.isNotBlank() } ?: invoice.clientPhone).ifBlank { "-" }
            val emailDisplay = (client?.email?.takeIf { it.isNotBlank() } ?: invoice.clientEmail).ifBlank { "-" }
            canvas.drawText("Telefone: $phoneDisplay | E-mail: $emailDisplay", contractInvTextX, currentY, paint)

            currentY = maxOf(currentY + 22f, if (contractInvLogoOffsetX > 0f) contractInvLogoTop + 52f else currentY + 22f)

            // 4. Service Breakdown Table
            paint.color = Color.rgb(226, 232, 240)
            canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 20f, paint)
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 9f
            canvas.drawText("DESCRIÇÃO DO CONTRATO / SERVIÇO", marginX + 10f, currentY + 14f, paint)
            canvas.drawText("REFERÊNCIA", marginX + 310f, currentY + 14f, paint)
            canvas.drawText("VALOR", marginX + 445f, currentY + 14f, paint)
            currentY += 20f

            val descFull = buildString {
                append(invoice.title)
                if (invoice.description.isNotBlank()) {
                    append("\n")
                    append(invoice.description)
                }
            }
            val textPaint = TextPaint(paint).apply {
                isAntiAlias = true
                isSubpixelText = true
                isLinearText = true
                letterSpacing = 0f
                textSize = 9f
                color = Color.rgb(51, 65, 85)
            }
            val descLayout = StaticLayout.Builder.obtain(descFull, 0, descFull.length, textPaint, 285)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(1.0f, 1.15f)
                .setIncludePad(false)
                .build()
            val rowHeight = maxOf(28f, descLayout.height + 14f)

            canvas.save()
            canvas.translate(marginX + 10f, currentY + 7f)
            descLayout.draw(canvas)
            canvas.restore()

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText(invoice.referenceLabel.take(22), marginX + 310f, currentY + 17f, paint)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            val baseAmtToDraw = if (invoice.includedSales.isNotEmpty()) invoice.contractBaseAmount else invoice.amount
            canvas.drawText(formatMoney(baseAmtToDraw), marginX + 445f, currentY + 17f, paint)
            currentY += rowHeight

            if (invoice.includedSales.isNotEmpty()) {
                invoice.includedSales.forEach { s ->
                    if (currentY + 26f > pageHeight - 160f) {
                        // Draw subtle separator at bottom before overflow margin
                        paint.color = Color.rgb(203, 213, 225)
                        canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)
                    }
                    paint.color = Color.rgb(248, 250, 252)
                    canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 26f, paint)

                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 8.5f
                    paint.color = Color.rgb(15, 23, 42)
                    val saleLabel = "Venda ${s.saleNumber} • ${s.title}".take(54)
                    canvas.drawText(saleLabel, marginX + 10f, currentY + 16f, paint)

                    paint.typeface = Typeface.DEFAULT
                    paint.color = Color.rgb(71, 85, 105)
                    canvas.drawText("Venda Avulsa", marginX + 310f, currentY + 16f, paint)

                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.color = Color.rgb(2, 132, 199)
                    canvas.drawText(formatMoney(s.amount), marginX + 445f, currentY + 16f, paint)
                    currentY += 26f
                }
            }

            paint.color = Color.rgb(203, 213, 225)
            canvas.drawLine(marginX, currentY + 4f, marginX + contentWidth, currentY + 4f, paint)
            currentY += 24f

            // 5. Total Amount Box
            paint.color = Color.rgb(240, 249, 255)
            canvas.drawRoundRect(marginX + 275f, currentY, marginX + contentWidth, currentY + 48f, 8f, 8f, paint)

            paint.color = Color.rgb(3, 105, 161)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("VALOR TOTAL DA FATURA:", marginX + 290f, currentY + 18f, paint)

            paint.color = Color.rgb(2, 132, 199)
            paint.textSize = 18f
            canvas.drawText(formatMoney(invoice.amount), marginX + 290f, currentY + 39f, paint)
            currentY += 66f

            // 6. PIX / Payment Info Box
            paint.color = Color.rgb(248, 250, 252)
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 56f, 8f, 8f, paint)

            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("DADOS PARA PAGAMENTO VIA PIX / TRANSFERÊNCIA", marginX + 14f, currentY + 18f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            val pixStr = if (company.pixKey.isNotBlank()) "Chave PIX (${company.pixKeyType}): ${company.pixKey}" else "Consulte o técnico responsável para dados de pagamento."
            canvas.drawText(pixStr, marginX + 14f, currentY + 34f, paint)
            canvas.drawText("Favorecido: ${company.companyName} | Banco: ${company.bankInfo.ifBlank { "-" }}", marginX + 14f, currentY + 48f, paint)

            // 7. Footer
            val siteUrl = resolveCompanyWebsite(company)
            paint.color = Color.rgb(148, 163, 184)
            paint.textSize = 8f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText(company.invoiceNotes, marginX, pageHeight - 42f, paint)
            canvas.drawText("Documento gerado eletronicamente por Belotto Tech em ${dateFormat.format(Date())}", marginX, pageHeight - 30f, paint)
            paint.color = Color.rgb(2, 132, 199)
            canvas.drawText(siteUrl, marginX, pageHeight - 17f, paint)

            document.finishPage(page)

            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val safeNum = invoice.invoiceNumber.replace("#", "").replace("/", "-")
            val file = File(exportDir, "Fatura_Contrato_$safeNum.pdf")
            FileOutputStream(file).use { out -> document.writeTo(out) }
            document.close()
            file
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun copyContractInvoiceTextToClipboard(
        context: Context,
        invoice: ContractInvoice,
        company: CompanyProfile
    ) {
        val text = buildContractInvoiceWhatsAppText(invoice, company)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Fatura ${invoice.invoiceNumber}", text))
    }

    fun shareContractInvoiceWhatsAppText(
        context: Context,
        invoice: ContractInvoice,
        company: CompanyProfile,
        preferDirectContact: Boolean = true,
        attachedSales: List<Sale> = emptyList(),
        clients: List<Client> = emptyList(),
        client: Client? = null
    ) {
        val text = buildContractInvoiceWhatsAppText(invoice, company)
        val attachedFiles = AttachmentHelper.resolveExistingAttachmentFiles(invoice.fiscalNoteAttachments) +
            buildSalePdfAttachments(context, attachedSales, clients, client, company)
        if (attachedFiles.isNotEmpty()) {
            val intentWithFiles = AttachmentHelper.buildFilesShareIntent(
                context = context,
                filesWithMime = attachedFiles,
                subject = buildContractInvoiceEmailSubject(invoice, company),
                bodyText = text
            )
            if (intentWithFiles != null) {
                val chooserTitle = when {
                    invoice.fiscalNoteAttachments.isNotEmpty() && attachedSales.isNotEmpty() ->
                        "Enviar Fatura + Nota Fiscal + PDF da Venda via WhatsApp"
                    attachedSales.isNotEmpty() ->
                        "Enviar Fatura + PDF da Venda via WhatsApp"
                    else ->
                        "Enviar Fatura + Nota Fiscal via WhatsApp"
                }
                context.startActivity(Intent.createChooser(intentWithFiles, chooserTitle))
                return
            }
        }
        if (preferDirectContact) {
            val normalizedPhone = QuoteExportHelper.normalizeWhatsAppPhone(invoice.clientPhone)
            if (normalizedPhone != null) {
                try {
                    val waUri = Uri.parse("https://api.whatsapp.com/send?phone=$normalizedPhone&text=${Uri.encode(text)}")
                    val directIntent = Intent(Intent.ACTION_VIEW, waUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(directIntent)
                    return
                } catch (_: Exception) {
                    // Fallback to standard share chooser below
                }
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, buildContractInvoiceEmailSubject(invoice, company))
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Enviar Fatura via WhatsApp"))
    }

    fun shareContractInvoiceEmailText(
        context: Context,
        invoice: ContractInvoice,
        company: CompanyProfile,
        recipientEmailsOverride: List<String>? = null,
        attachedSales: List<Sale> = emptyList(),
        clients: List<Client> = emptyList(),
        client: Client? = null
    ) {
        val salePdfFiles = buildSalePdfAttachments(context, attachedSales, clients, client, company)
        val attachedSaleNums = if (salePdfFiles.isNotEmpty()) {
            attachedSales.distinctBy { it.id }.map { it.saleNumber }
        } else {
            emptyList()
        }
        val subject = buildContractInvoiceEmailSubject(invoice, company)
        val body = buildContractInvoiceEmailBody(
            invoice = invoice,
            company = company,
            hasPdfAttachment = false,
            hasAttendanceReport = false,
            pdfMode = ContractPdfMode.INVOICE_ONLY,
            attachedSaleNumbers = attachedSaleNums
        )
        val recipients = ContractBillingHelper.parseEmailList(
            recipientEmailsOverride?.joinToString(",") ?: invoice.clientEmail
        )
        val attachedFiles = AttachmentHelper.resolveExistingAttachmentFiles(invoice.fiscalNoteAttachments) + salePdfFiles
        if (attachedFiles.isNotEmpty()) {
            val fileEmailIntent = AttachmentHelper.buildFilesShareIntent(
                context = context,
                filesWithMime = attachedFiles,
                subject = subject,
                bodyText = body,
                recipientEmails = recipients
            )
            if (fileEmailIntent != null) {
                context.startActivity(Intent.createChooser(fileEmailIntent, "Enviar Fatura + Anexos por E-mail"))
                return
            }
        }
        val mailtoTarget = if (recipients.size == 1) Uri.encode(recipients.first()) else ""
        try {
            val mailtoUri = Uri.parse("mailto:$mailtoTarget")
            val emailIntent = Intent(Intent.ACTION_SENDTO, mailtoUri).apply {
                if (recipients.isNotEmpty()) {
                    putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray())
                }
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(emailIntent, "Enviar Fatura por E-mail"))
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                if (recipients.isNotEmpty()) {
                    putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray())
                }
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(fallback, "Enviar Fatura por E-mail"))
        }
    }

    fun shareContractInvoicePdf(
        context: Context,
        invoice: ContractInvoice,
        client: Client?,
        company: CompanyProfile,
        channel: ContractSendChannel,
        pdfMode: ContractPdfMode,
        attendanceTickets: List<Ticket>,
        attendancePeriodLabel: String,
        includeAttendanceValues: Boolean = true,
        recipientEmailsOverride: List<String>? = null,
        attachedSales: List<Sale> = emptyList(),
        clients: List<Client> = emptyList()
    ): Boolean {
        val filesWithMime = mutableListOf<Pair<File, String>>()

        if (pdfMode == ContractPdfMode.INVOICE_ONLY || pdfMode == ContractPdfMode.INVOICE_AND_ATTENDANCE) {
            generateContractInvoicePdf(context, invoice, client, company)?.let {
                filesWithMime.add(it to "application/pdf")
            }
        }

        if (pdfMode == ContractPdfMode.INVOICE_AND_ATTENDANCE || pdfMode == ContractPdfMode.ATTENDANCE_ONLY) {
            val resolvedClient = client ?: Client(
                id = invoice.clientId,
                name = invoice.clientName,
                phone = invoice.clientPhone,
                email = invoice.clientEmail,
                branches = listOfNotNull(invoice.clientBranch.takeIf { it.isNotBlank() })
            )
            generateClientAttendancePdf(
                context = context,
                client = resolvedClient,
                tickets = attendanceTickets,
                company = company,
                periodLabel = attendancePeriodLabel,
                includeValues = includeAttendanceValues
            )?.let { filesWithMime.add(it to "application/pdf") }
        }

        val fiscalAttachments = AttachmentHelper.resolveExistingAttachmentFiles(invoice.fiscalNoteAttachments)
        filesWithMime.addAll(fiscalAttachments)

        val salePdfAttachments = buildSalePdfAttachments(context, attachedSales, clients, client, company)
        filesWithMime.addAll(salePdfAttachments)

        if (filesWithMime.isEmpty()) return false

        val recipients = ContractBillingHelper.parseEmailList(
            recipientEmailsOverride?.joinToString(",") ?: invoice.clientEmail
        )
        val subject = buildContractInvoiceEmailSubject(invoice, company, pdfMode)
        val attachedSaleNums = if (salePdfAttachments.isNotEmpty()) {
            attachedSales.distinctBy { it.id }.map { it.saleNumber }
        } else {
            emptyList()
        }
        val extraParts = buildList {
            if (fiscalAttachments.isNotEmpty()) add("Nota Fiscal")
            if (salePdfAttachments.isNotEmpty()) add("PDF da(s) Venda(s)")
        }
        val extraSuffix = if (extraParts.isNotEmpty()) " + ${extraParts.joinToString(" + ")}" else ""
        val bodyText = if (channel == ContractSendChannel.EMAIL) {
            buildContractInvoiceEmailBody(
                invoice = invoice,
                company = company,
                hasPdfAttachment = true,
                hasAttendanceReport = pdfMode != ContractPdfMode.INVOICE_ONLY,
                pdfMode = pdfMode,
                attachedSaleNumbers = attachedSaleNums
            )
        } else {
            when (pdfMode) {
                ContractPdfMode.INVOICE_ONLY ->
                    "Segue em anexo a Fatura ${invoice.invoiceNumber} (${invoice.referenceLabel})$extraSuffix no valor de ${formatMoney(invoice.amount)}."
                ContractPdfMode.INVOICE_AND_ATTENDANCE ->
                    "Seguem em anexo a Fatura ${invoice.invoiceNumber} (${invoice.referenceLabel}), o Relatório de Atendimentos$extraSuffix."
                ContractPdfMode.ATTENDANCE_ONLY ->
                    "Segue em anexo o Relatório de Atendimentos Técnicos (${attendancePeriodLabel})$extraSuffix."
            }
        }

        val shareIntent = AttachmentHelper.buildFilesShareIntent(
            context = context,
            filesWithMime = filesWithMime,
            subject = subject,
            bodyText = bodyText,
            recipientEmails = if (channel == ContractSendChannel.EMAIL) recipients else emptyList()
        ) ?: return false

        val chooserTitle = when (channel) {
            ContractSendChannel.EMAIL -> "Enviar PDF por E-mail"
            ContractSendChannel.WHATSAPP -> "Enviar PDF via WhatsApp"
        }
        context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
        return true
    }

    fun buildContractReceiptWhatsAppText(
        invoice: ContractInvoice,
        company: CompanyProfile
    ): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val paidDateText = shortDateFormat.format(Date(invoice.paidAt ?: System.currentTimeMillis()))
        val sb = StringBuilder()

        sb.append("*${compName.uppercase()}*\n")
        sb.append("_Soluções em TI & Suporte_\n")
        sb.append("✅ *RECIBO DE PAGAMENTO CONFIRMADO*\n")
        sb.append("*Recibo Fatura:* ${invoice.invoiceNumber} | *Contrato:* ${invoice.contractNumber}\n")
        sb.append("*Referência:* ${invoice.referenceLabel}\n")
        sb.append("*Data do Pagamento:* $paidDateText\n")
        sb.append("*Status:* PAGO\n")
        sb.append("────────────────────────────\n")
        sb.append("*Recebemos de:* ${invoice.clientName}\n")
        if (invoice.clientBranch.isNotBlank()) {
            sb.append("*Loja / Filial:* ${invoice.clientBranch}\n")
        }
        sb.append("*Plano / Serviço:* ${invoice.title}\n")
        if (invoice.description.isNotBlank()) {
            sb.append("*Descrição:* ${invoice.description}\n")
        }
        sb.append("────────────────────────────\n")
        if (invoice.includedSales.isNotEmpty()) {
            sb.append("*Composição do Recebimento:*\n")
            sb.append("• Contrato (${invoice.contractNumber}): ${formatMoney(invoice.contractBaseAmount)}\n")
            invoice.includedSales.forEach { s ->
                sb.append("• Venda ${s.saleNumber} - ${s.title}: ${formatMoney(s.amount)}\n")
            }
            sb.append("────────────────────────────\n")
        }
        sb.append("*VALOR TOTAL RECEBIDO: ${formatMoney(invoice.amount)}*\n")
        sb.append("────────────────────────────\n")
        sb.append("*Agradecimento:*\n")
        sb.append("Confirmamos o recebimento do seu pagamento referente ao contrato ${invoice.contractNumber} (${invoice.referenceLabel})! Muito obrigado pela confiança e preferência no nosso trabalho. Sempre que precisar de suporte, manutenção ou consultoria em TI, conte com a *$compName*!\n")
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

    fun buildContractReceiptEmailSubject(
        invoice: ContractInvoice,
        company: CompanyProfile
    ): String {
        val compName = company.companyName.ifBlank { "Belotto Tech" }
        return "Recibo de Pagamento - Fatura ${invoice.invoiceNumber} (${invoice.referenceLabel}) | $compName"
    }

    fun buildContractReceiptEmailBody(
        invoice: ContractInvoice,
        company: CompanyProfile,
        hasPdfAttachment: Boolean = false
    ): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val paidDateText = shortDateFormat.format(Date(invoice.paidAt ?: System.currentTimeMillis()))
        val sb = StringBuilder()

        sb.append("Olá, ${invoice.clientName}!\n\n")
        if (hasPdfAttachment) {
            sb.append("Segue em anexo o Recibo de Pagamento confirmado referente à fatura ${invoice.invoiceNumber} (${invoice.referenceLabel}).\n\n")
        } else {
            sb.append("Confirmamos o recebimento do seu pagamento referente à fatura ${invoice.invoiceNumber} (${invoice.referenceLabel}).\n\n")
        }
        sb.append("Resumo do Recibo:\n")
        sb.append("- Fatura: ${invoice.invoiceNumber}\n")
        sb.append("- Contrato: ${invoice.contractNumber}\n")
        sb.append("- Referência: ${invoice.referenceLabel}\n")
        sb.append("- Plano / Serviço: ${invoice.title}\n")
        if (invoice.clientBranch.isNotBlank()) {
            sb.append("- Loja / Filial: ${invoice.clientBranch}\n")
        }
        sb.append("- Data do Pagamento: $paidDateText\n")
        sb.append("- Status: PAGO\n")
        if (invoice.includedSales.isNotEmpty()) {
            sb.append("- Valor do Contrato Fixo: ${formatMoney(invoice.contractBaseAmount)}\n")
            sb.append("- Vendas Quitadas Junto (${invoice.includedSales.size}):\n")
            invoice.includedSales.forEach { s ->
                sb.append("  • Venda ${s.saleNumber} - ${s.title}: ${formatMoney(s.amount)}\n")
            }
        }
        sb.append("- Valor Recebido: ${formatMoney(invoice.amount)}\n\n")
        sb.append("Agradecimento:\n")
        sb.append("Muito obrigado pela confiança e preferência no nosso trabalho! Sempre que precisar de suporte, manutenção ou consultoria em TI, conte com a $compName.\n\n")
        sb.append("Atenciosamente,\n")
        sb.append("$techName • $compName\n")
        if (company.phone.isNotBlank()) sb.append("Telefone/WhatsApp: ${company.phone}\n")
        if (company.email.isNotBlank()) sb.append("E-mail: ${company.email}\n")
        sb.append(resolveCompanyWebsite(company))
        return sb.toString().trimEnd()
    }

    fun generateContractReceiptPdf(
        context: Context,
        invoice: ContractInvoice,
        client: Client?,
        company: CompanyProfile
    ): File? {
        return try {
            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
            val page = document.startPage(pageInfo)
            val canvas: Canvas = page.canvas

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
                letterSpacing = 0f
                isLinearText = true
                isSubpixelText = true
            }
            var currentY = 40f
            val marginX = 40f
            val contentWidth = pageWidth - (marginX * 2)
            val paidDateText = shortDateFormat.format(Date(invoice.paidAt ?: System.currentTimeMillis()))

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

            // 2. Emerald Paid Receipt Banner
            paint.color = Color.rgb(236, 253, 245)
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 56f, 6f, 6f, paint)

            paint.color = Color.rgb(4, 120, 87)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 13f
            canvas.drawText("RECIBO DE PAGAMENTO CONFIRMADO • ${invoice.invoiceNumber}", marginX + 14f, currentY + 22f, paint)

            paint.color = Color.rgb(6, 95, 70)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            canvas.drawText(
                "Contrato: ${invoice.contractNumber} | Data do Pagamento: $paidDateText | Situação: PAGO / QUITADO",
                marginX + 14f,
                currentY + 40f,
                paint
            )
            currentY += 72f

            // 3. Payer Info
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10.5f
            canvas.drawText("RECEBEMOS DE:", marginX, currentY, paint)

            currentY += 8f
            val contractRecLogoTop = currentY
            val contractRecLogoOffsetX = drawClientLogoLeftOfName(canvas, client, marginX, contractRecLogoTop, boxSize = 40f)
            val contractRecTextX = marginX + contractRecLogoOffsetX

            currentY += 12f
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("Cliente: ${client?.name ?: invoice.clientName}", contractRecTextX, currentY, paint)
            client?.document?.takeIf { it.isNotBlank() }?.let { doc ->
                canvas.drawText("CPF/CNPJ: $doc", maxOf(marginX + 275f, contractRecTextX + 220f), currentY, paint)
            }
            if (invoice.clientBranch.isNotBlank()) {
                currentY += 13f
                canvas.drawText("Loja / Filial: ${invoice.clientBranch}", contractRecTextX, currentY, paint)
            }
            currentY += 13f
            canvas.drawText("Referência: ${invoice.referenceLabel} | Vencimento original: ${shortDateFormat.format(Date(invoice.dueDate))}", contractRecTextX, currentY, paint)
            currentY = maxOf(currentY + 22f, if (contractRecLogoOffsetX > 0f) contractRecLogoTop + 52f else currentY + 22f)

            // 4. Contract Service Table
            paint.color = Color.rgb(209, 250, 229)
            canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 20f, paint)
            paint.color = Color.rgb(6, 95, 70)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 9f
            canvas.drawText("DESCRIÇÃO DO CONTRATO / SERVIÇO QUITADO", marginX + 10f, currentY + 14f, paint)
            canvas.drawText("REFERÊNCIA", marginX + 310f, currentY + 14f, paint)
            canvas.drawText("VALOR PAGO", marginX + 440f, currentY + 14f, paint)
            currentY += 20f

            val descFull = buildString {
                append(invoice.title)
                if (invoice.description.isNotBlank()) {
                    append("\n")
                    append(invoice.description)
                }
            }
            val textPaint = TextPaint(paint).apply {
                isAntiAlias = true
                isSubpixelText = true
                isLinearText = true
                letterSpacing = 0f
                textSize = 9f
                color = Color.rgb(51, 65, 85)
            }
            val descLayout = StaticLayout.Builder.obtain(descFull, 0, descFull.length, textPaint, 285)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(1.0f, 1.15f)
                .setIncludePad(false)
                .build()
            val rowHeight = maxOf(28f, descLayout.height + 14f)

            canvas.save()
            canvas.translate(marginX + 10f, currentY + 7f)
            descLayout.draw(canvas)
            canvas.restore()

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText(invoice.referenceLabel.take(22), marginX + 310f, currentY + 17f, paint)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            val baseReceiptAmt = if (invoice.includedSales.isNotEmpty()) invoice.contractBaseAmount else invoice.amount
            canvas.drawText(formatMoney(baseReceiptAmt), marginX + 440f, currentY + 17f, paint)
            currentY += rowHeight

            if (invoice.includedSales.isNotEmpty()) {
                invoice.includedSales.forEach { s ->
                    paint.color = Color.rgb(248, 250, 252)
                    canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 26f, paint)

                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 8.5f
                    paint.color = Color.rgb(15, 23, 42)
                    canvas.drawText("Venda ${s.saleNumber} • ${s.title}".take(54), marginX + 10f, currentY + 16f, paint)

                    paint.typeface = Typeface.DEFAULT
                    paint.color = Color.rgb(71, 85, 105)
                    canvas.drawText("Venda Avulsa", marginX + 310f, currentY + 16f, paint)

                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.color = Color.rgb(4, 120, 87)
                    canvas.drawText(formatMoney(s.amount), marginX + 440f, currentY + 16f, paint)
                    currentY += 26f
                }
            }

            paint.color = Color.rgb(203, 213, 225)
            canvas.drawLine(marginX, currentY + 4f, marginX + contentWidth, currentY + 4f, paint)
            currentY += 24f

            // 5. Total Paid Box
            paint.color = Color.rgb(236, 253, 245)
            canvas.drawRoundRect(marginX + 270f, currentY, marginX + contentWidth, currentY + 46f, 8f, 8f, paint)

            paint.color = Color.rgb(6, 95, 70)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("VALOR TOTAL RECEBIDO:", marginX + 285f, currentY + 18f, paint)

            paint.color = Color.rgb(4, 120, 87)
            paint.textSize = 18f
            canvas.drawText(formatMoney(invoice.amount), marginX + 285f, currentY + 38f, paint)
            currentY += 64f

            // 6. Thank-You Message Box
            paint.color = Color.rgb(248, 250, 252)
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 78f, 8f, 8f, paint)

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
                text = "Recebemos com sucesso o pagamento referente ao contrato ${invoice.contractNumber} (${invoice.referenceLabel}). Muito obrigado pela confiança e preferência! Conte sempre com a $compDisplay para suporte e soluções em TI.",
                x = marginX + 14f,
                startY = currentY + 28f,
                maxWidth = contentWidth - 28f,
                paint = paint,
                extraSpacingAfter = 4f
            )

            // 7. Footer
            val siteUrl = resolveCompanyWebsite(company)
            paint.color = Color.rgb(148, 163, 184)
            paint.textSize = 8f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText(buildReceiptIssuedByLine(company), marginX, pageHeight - 42f, paint)
            canvas.drawText("Documento gerado eletronicamente por Belotto Tech em ${dateFormat.format(Date())}", marginX, pageHeight - 30f, paint)
            paint.color = Color.rgb(2, 132, 199)
            canvas.drawText(siteUrl, marginX, pageHeight - 17f, paint)

            document.finishPage(page)

            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val safeNum = invoice.invoiceNumber.replace("#", "").replace("/", "-")
            val receiptFile = File(exportDir, "Recibo_Contrato_$safeNum.pdf")
            FileOutputStream(receiptFile).use { out -> document.writeTo(out) }
            document.close()
            receiptFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun copyContractReceiptTextToClipboard(
        context: Context,
        invoice: ContractInvoice,
        company: CompanyProfile
    ) {
        val text = buildContractReceiptWhatsAppText(invoice, company)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Recibo ${invoice.invoiceNumber}", text))
    }

    fun shareContractReceiptWhatsAppText(
        context: Context,
        invoice: ContractInvoice,
        company: CompanyProfile,
        preferDirectContact: Boolean = true
    ) {
        val text = buildContractReceiptWhatsAppText(invoice, company)
        if (preferDirectContact) {
            val normalizedPhone = QuoteExportHelper.normalizeWhatsAppPhone(invoice.clientPhone)
            if (normalizedPhone != null) {
                try {
                    val waUri = Uri.parse("https://api.whatsapp.com/send?phone=$normalizedPhone&text=${Uri.encode(text)}")
                    val directIntent = Intent(Intent.ACTION_VIEW, waUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(directIntent)
                    return
                } catch (_: Exception) {
                    // Fallback to standard share chooser below
                }
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, buildContractReceiptEmailSubject(invoice, company))
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Enviar Recibo via WhatsApp"))
    }

    fun shareContractReceiptPdf(
        context: Context,
        invoice: ContractInvoice,
        client: Client?,
        company: CompanyProfile
    ): Boolean {
        val pdf = generateContractReceiptPdf(context, invoice, client, company) ?: return false
        shareFile(context, pdf, "application/pdf", "Compartilhar Recibo ${invoice.invoiceNumber}")
        return true
    }

    fun shareContractReceiptEmail(
        context: Context,
        invoice: ContractInvoice,
        client: Client?,
        company: CompanyProfile,
        recipientEmailsOverride: List<String>? = null,
        attachPdf: Boolean = true
    ): Boolean {
        val recipients = ContractBillingHelper.parseEmailList(
            recipientEmailsOverride?.joinToString(",") ?: invoice.clientEmail
        )
        val subject = buildContractReceiptEmailSubject(invoice, company)
        val pdfFile = if (attachPdf) generateContractReceiptPdf(context, invoice, client, company) else null
        val body = buildContractReceiptEmailBody(
            invoice = invoice,
            company = company,
            hasPdfAttachment = pdfFile != null
        )

        return if (pdfFile != null) {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("Recibo PDF", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                if (recipients.isNotEmpty()) {
                    putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray())
                }
            }
            context.startActivity(Intent.createChooser(intent, "Enviar Recibo por E-mail"))
            true
        } else {
            val mailtoTarget = if (recipients.size == 1) Uri.encode(recipients.first()) else ""
            try {
                val emailIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$mailtoTarget")).apply {
                    if (recipients.isNotEmpty()) {
                        putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray())
                    }
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    putExtra(Intent.EXTRA_TEXT, body)
                }
                context.startActivity(Intent.createChooser(emailIntent, "Enviar Recibo por E-mail"))
            } catch (_: Exception) {
                val fallback = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    if (recipients.isNotEmpty()) {
                        putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray())
                    }
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    putExtra(Intent.EXTRA_TEXT, body)
                }
                context.startActivity(Intent.createChooser(fallback, "Enviar Recibo por E-mail"))
            }
            true
        }
    }

    fun buildContractOverdueWhatsAppText(
        invoice: ContractInvoice,
        company: CompanyProfile,
        daysOverdue: Int = ContractBillingHelper.daysOverdue(invoice.dueDate)
    ): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val safeDays = daysOverdue.coerceAtLeast(1)
        val sb = StringBuilder()

        sb.append("*${compName.uppercase()}*\n")
        sb.append("_Soluções em TI & Suporte Técnico_\n")
        sb.append("*AVISO DE FATURA EM ABERTO (VENCIDA)*\n")
        sb.append("*Fatura:* ${invoice.invoiceNumber} | *Contrato:* ${invoice.contractNumber}\n")
        sb.append("*Referência:* ${invoice.referenceLabel}\n")
        sb.append("*Vencimento:* ${shortDateFormat.format(Date(invoice.dueDate))} ($safeDays dia(s) em atraso)\n")
        sb.append("*Valor:* ${formatMoney(invoice.amount)}\n")
        sb.append("────────────────────────────\n")
        sb.append("Olá, *${invoice.clientName}*!\n")
        if (invoice.clientBranch.isNotBlank()) {
            sb.append("*Loja / Filial:* ${invoice.clientBranch}\n")
        }
        sb.append("Notamos que a fatura *${invoice.invoiceNumber}* (${invoice.title}) consta em aberto após o vencimento. Caso o pagamento já tenha sido efetuado, por favor desconsidere este aviso e nos envie o comprovante.\n")
        if (company.pixKey.isNotBlank()) {
            sb.append("────────────────────────────\n")
            sb.append("*Dados para Pagamento (PIX):*\n")
            sb.append("Chave (${company.pixKeyType}): ${company.pixKey}\n")
            sb.append("Favorecido: $compName\n")
            if (company.bankInfo.isNotBlank()) {
                sb.append("Banco: ${company.bankInfo}\n")
            }
        }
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

    fun buildContractOverdueEmailSubject(
        invoice: ContractInvoice,
        company: CompanyProfile
    ): String {
        val compName = company.companyName.ifBlank { "Belotto Tech" }
        return "Aviso de Vencimento - Fatura ${invoice.invoiceNumber} (${invoice.referenceLabel}) | $compName"
    }

    fun buildContractOverdueEmailBody(
        invoice: ContractInvoice,
        company: CompanyProfile,
        daysOverdue: Int = ContractBillingHelper.daysOverdue(invoice.dueDate)
    ): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val safeDays = daysOverdue.coerceAtLeast(1)
        val sb = StringBuilder()

        sb.append("Olá, ${invoice.clientName}!\n\n")
        sb.append("Identificamos que a fatura de contrato recorrente abaixo consta em aberto há $safeDays dia(s) após o vencimento:\n\n")
        sb.append("- Fatura: ${invoice.invoiceNumber}\n")
        sb.append("- Contrato: ${invoice.contractNumber}\n")
        sb.append("- Referência: ${invoice.referenceLabel}\n")
        sb.append("- Plano / Serviço: ${invoice.title}\n")
        if (invoice.clientBranch.isNotBlank()) {
            sb.append("- Loja / Filial: ${invoice.clientBranch}\n")
        }
        sb.append("- Vencimento Original: ${shortDateFormat.format(Date(invoice.dueDate))}\n")
        sb.append("- Valor: ${formatMoney(invoice.amount)}\n\n")
        sb.append("Caso o pagamento já tenha sido realizado, por gentileza desconsidere esta mensagem e encaminhe o comprovante para darmos baixa no sistema.\n\n")
        if (company.pixKey.isNotBlank()) {
            sb.append("Dados para Pagamento (PIX):\n")
            sb.append("- Chave (${company.pixKeyType}): ${company.pixKey}\n")
            sb.append("- Favorecido: $compName\n")
            if (company.bankInfo.isNotBlank()) {
                sb.append("- Banco: ${company.bankInfo}\n")
            }
            sb.append("\n")
        }
        sb.append("Atenciosamente,\n")
        sb.append("$techName • $compName\n")
        if (company.phone.isNotBlank()) sb.append("Telefone/WhatsApp: ${company.phone}\n")
        if (company.email.isNotBlank()) sb.append("E-mail: ${company.email}\n")
        sb.append(resolveCompanyWebsite(company))
        return sb.toString().trimEnd()
    }

    fun copyContractOverdueTextToClipboard(
        context: Context,
        invoice: ContractInvoice,
        company: CompanyProfile,
        daysOverdue: Int = ContractBillingHelper.daysOverdue(invoice.dueDate)
    ) {
        val text = buildContractOverdueWhatsAppText(invoice, company, daysOverdue)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Aviso de Vencimento ${invoice.invoiceNumber}", text))
    }

    fun shareContractOverdueWhatsAppText(
        context: Context,
        invoice: ContractInvoice,
        company: CompanyProfile,
        daysOverdue: Int = ContractBillingHelper.daysOverdue(invoice.dueDate),
        preferDirectContact: Boolean = true
    ) {
        val text = buildContractOverdueWhatsAppText(invoice, company, daysOverdue)
        if (preferDirectContact) {
            val normalizedPhone = QuoteExportHelper.normalizeWhatsAppPhone(invoice.clientPhone)
            if (normalizedPhone != null) {
                try {
                    val waUri = Uri.parse("https://api.whatsapp.com/send?phone=$normalizedPhone&text=${Uri.encode(text)}")
                    val directIntent = Intent(Intent.ACTION_VIEW, waUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(directIntent)
                    return
                } catch (_: Exception) {
                    // Fallback to standard share chooser below
                }
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, buildContractOverdueEmailSubject(invoice, company))
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Enviar Aviso de Vencimento via WhatsApp"))
    }

    fun shareContractOverdueEmail(
        context: Context,
        invoice: ContractInvoice,
        company: CompanyProfile,
        daysOverdue: Int = ContractBillingHelper.daysOverdue(invoice.dueDate),
        recipientEmailsOverride: List<String>? = null
    ) {
        val recipients = ContractBillingHelper.parseEmailList(
            recipientEmailsOverride?.joinToString(",") ?: invoice.clientEmail
        )
        val subject = buildContractOverdueEmailSubject(invoice, company)
        val body = buildContractOverdueEmailBody(invoice, company, daysOverdue)
        val mailtoTarget = if (recipients.size == 1) Uri.encode(recipients.first()) else ""
        try {
            val emailIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$mailtoTarget")).apply {
                if (recipients.isNotEmpty()) {
                    putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray())
                }
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(emailIntent, "Enviar Aviso de Vencimento por E-mail"))
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                if (recipients.isNotEmpty()) {
                    putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray())
                }
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(fallback, "Enviar Aviso de Vencimento por E-mail"))
        }
    }

    fun buildSaleWhatsAppText(sale: Sale, company: CompanyProfile): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val sb = StringBuilder()

        sb.append("*${compName.uppercase()}*\n")
        sb.append("_Comprovante de Venda & Pedido_\n")
        sb.append("*Venda:* ${sale.saleNumber} • *Data:* ${shortDateFormat.format(Date(sale.saleDate))}\n")
        sb.append("*Cliente:* ${sale.clientName}\n")
        if (sale.clientBranch.isNotBlank()) {
            sb.append("*Loja / Filial:* ${sale.clientBranch}\n")
        }
        sb.append("────────────────────────────\n")
        if (sale.title.isNotBlank()) {
            sb.append("*Descrição:* ${sale.title}\n")
        }
        sb.append("*Itens:*\n")
        sale.items.forEach { item ->
            sb.append("• ${SaleBillingHelper.formatQuantity(item.quantity)}x ${item.description} (${formatMoney(item.subtotal)})\n")
        }
        if (sale.discount > 0.009) {
            sb.append("Desconto: -${formatMoney(sale.discount)}\n")
        }
        sb.append("*Total:* ${formatMoney(sale.totalAmount)}\n")
        sb.append("*Pagamento:* ${sale.paymentSummaryLabel} (${sale.paymentMethod.label})\n")
        if (sale.paymentType == SalePaymentType.PARCELADO) {
            if (sale.downPayment > 0.009) {
                sb.append("• Entrada: ${formatMoney(sale.downPayment)} (${if (sale.downPaymentPaid) "Paga" else "Pendente"})\n")
            }
            sale.installments.forEach { inst ->
                val statusStr = if (inst.isPaid) "Paga" else "Em aberto"
                sb.append("• Parcela ${inst.number}/${inst.totalInstallments}: ${formatMoney(inst.amount)} • Venc. ${shortDateFormat.format(Date(inst.dueDate))} ($statusStr)\n")
            }
        } else {
            sb.append("*Status:* ${if (sale.isCashPaid) "PAGO" else "PAGAMENTO PENDENTE"}\n")
        }
        if (company.pixKey.isNotBlank() && !sale.isFullyPaid) {
            sb.append("────────────────────────────\n")
            sb.append("*Chave PIX (${company.pixKeyType}):* ${company.pixKey}\n")
        }
        sb.append("────────────────────────────\n")
        sb.append("$techName • $compName")
        return sb.toString().trimEnd()
    }

    fun shareSaleWhatsAppText(
        context: Context,
        sale: Sale,
        company: CompanyProfile,
        preferDirectContact: Boolean = true
    ) {
        val text = buildSaleWhatsAppText(sale, company)
        if (preferDirectContact) {
            val normalizedPhone = QuoteExportHelper.normalizeWhatsAppPhone(sale.clientPhone)
            if (normalizedPhone != null) {
                try {
                    val waUri = Uri.parse("https://api.whatsapp.com/send?phone=$normalizedPhone&text=${Uri.encode(text)}")
                    val directIntent = Intent(Intent.ACTION_VIEW, waUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(directIntent)
                    return
                } catch (_: Exception) {
                }
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Venda ${sale.saleNumber} - ${sale.clientName}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar Venda"))
    }

    fun copySaleTextToClipboard(context: Context, sale: Sale, company: CompanyProfile) =
        SaleExportHelper.copySaleTextToClipboard(context, sale, company)

    fun buildSaleEmailSubject(sale: Sale, company: CompanyProfile): String =
        SaleExportHelper.buildSaleEmailSubject(sale, company)

    fun buildSaleEmailBody(
        sale: Sale,
        company: CompanyProfile,
        hasPdfAttachment: Boolean = false
    ): String = SaleExportHelper.buildSaleEmailBody(sale, company, hasPdfAttachment)

    fun generateSalePdf(
        context: Context,
        sale: Sale,
        client: Client?,
        company: CompanyProfile
    ): File? = SaleExportHelper.generateSalePdf(context, sale, client, company)

    fun shareSalePdf(
        context: Context,
        sale: Sale,
        company: CompanyProfile,
        client: Client? = null
    ): Boolean = SaleExportHelper.shareSalePdf(context, sale, company, client)

    fun shareSaleEmail(
        context: Context,
        sale: Sale,
        company: CompanyProfile,
        recipientEmailsOverride: List<String>? = null,
        attachSalePdf: Boolean = true,
        client: Client? = null
    ): Boolean = SaleExportHelper.shareSaleEmail(
        context = context,
        sale = sale,
        company = company,
        recipientEmailsOverride = recipientEmailsOverride,
        attachSalePdf = attachSalePdf,
        client = client
    )

    fun buildSaleInstallmentReminderWhatsAppText(
        sale: Sale,
        installment: SaleInstallment,
        company: CompanyProfile
    ): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val delta = SaleBillingHelper.daysUntilDueExact(installment.dueDate)
        val statusHeadline = when {
            delta < 0 -> "LEMBRETE DE PARCELA EM ATRASO (${kotlin.math.abs(delta)} dia(s))"
            delta == 0 -> "LEMBRETE: PARCELA COM VENCIMENTO HOJE"
            else -> "LEMBRETE DE PARCELA A VENCER EM $delta DIA(S)"
        }
        val sb = StringBuilder()
        sb.append("*${compName.uppercase()}*\n")
        sb.append("_${statusHeadline}_\n")
        sb.append("────────────────────────────\n")
        sb.append("Olá, *${sale.clientName}*!\n")
        sb.append("Passando para lembrar sobre a parcela *${installment.number}/${installment.totalInstallments}* referente à venda *${sale.saleNumber}*")
        if (sale.title.isNotBlank()) {
            sb.append(" (${sale.title})")
        }
        sb.append(".\n\n")
        sb.append("*Valor da Parcela:* ${formatMoney(installment.amount)}\n")
        sb.append("*Vencimento:* ${shortDateFormat.format(Date(installment.dueDate))}\n")
        sb.append("*Forma de Pagamento:* ${sale.paymentMethod.label}\n")
        if (company.pixKey.isNotBlank()) {
            sb.append("────────────────────────────\n")
            sb.append("*Dados PIX para Pagamento:*\n")
            sb.append("Chave (${company.pixKeyType}): ${company.pixKey}\n")
            sb.append("Favorecido: $compName\n")
            if (company.bankInfo.isNotBlank()) {
                sb.append("Banco: ${company.bankInfo}\n")
            }
        }
        sb.append("────────────────────────────\n")
        sb.append("Caso já tenha efetuado o pagamento, por favor desconsidere e nos envie o comprovante.\n")
        sb.append("Atenciosamente, *$techName*")
        return sb.toString().trimEnd()
    }

    fun shareSaleInstallmentReminderWhatsApp(
        context: Context,
        sale: Sale,
        installment: SaleInstallment,
        company: CompanyProfile,
        preferDirectContact: Boolean = true
    ) {
        val text = buildSaleInstallmentReminderWhatsAppText(sale, installment, company)
        if (preferDirectContact) {
            val normalizedPhone = QuoteExportHelper.normalizeWhatsAppPhone(sale.clientPhone)
            if (normalizedPhone != null) {
                try {
                    val waUri = Uri.parse("https://api.whatsapp.com/send?phone=$normalizedPhone&text=${Uri.encode(text)}")
                    val directIntent = Intent(Intent.ACTION_VIEW, waUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(directIntent)
                    return
                } catch (_: Exception) {
                }
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Lembrete de Cobrança - ${sale.saleNumber} (${installment.number}/${installment.totalInstallments})")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Enviar Lembrete de Cobrança"))
    }

    fun buildSaleInstallmentReminderEmailSubject(
        sale: Sale,
        installment: SaleInstallment,
        company: CompanyProfile
    ): String {
        val compName = company.companyName.ifBlank { "Belotto Tech" }
        return "Lembrete de Pagamento - Venda ${sale.saleNumber} Parcela ${installment.number}/${installment.totalInstallments} | $compName"
    }

    fun buildSaleInstallmentReminderEmailBody(
        sale: Sale,
        installment: SaleInstallment,
        company: CompanyProfile
    ): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val delta = SaleBillingHelper.daysUntilDueExact(installment.dueDate)
        val statusNote = when {
            delta < 0 -> "em atraso há ${kotlin.math.abs(delta)} dia(s)"
            delta == 0 -> "com vencimento hoje"
            else -> "com vencimento em $delta dia(s)"
        }
        val sb = StringBuilder()
        sb.append("Olá, ${sale.clientName}!\n\n")
        sb.append("Este é um lembrete referente à parcela ${installment.number}/${installment.totalInstallments} da venda ${sale.saleNumber}")
        if (sale.title.isNotBlank()) sb.append(" (${sale.title})")
        sb.append(", $statusNote:\n\n")
        sb.append("- Valor: ${formatMoney(installment.amount)}\n")
        sb.append("- Vencimento: ${shortDateFormat.format(Date(installment.dueDate))}\n")
        sb.append("- Forma de Pagamento: ${sale.paymentMethod.label}\n\n")
        if (company.pixKey.isNotBlank()) {
            sb.append("Dados PIX para pagamento:\n")
            sb.append("- Chave (${company.pixKeyType}): ${company.pixKey}\n")
            sb.append("- Favorecido: $compName\n")
            if (company.bankInfo.isNotBlank()) sb.append("- Banco: ${company.bankInfo}\n")
            sb.append("\n")
        }
        sb.append("Caso já tenha realizado o pagamento, desconsidere este aviso e encaminhe o comprovante.\n\n")
        sb.append("Atenciosamente,\n$techName • $compName")
        if (company.phone.isNotBlank()) sb.append("\nTelefone/WhatsApp: ${company.phone}")
        sb.append("\n${resolveCompanyWebsite(company)}")
        return sb.toString().trimEnd()
    }

    fun shareSaleInstallmentReminderEmail(
        context: Context,
        sale: Sale,
        installment: SaleInstallment,
        company: CompanyProfile
    ) {
        val recipients = ContractBillingHelper.parseEmailList(sale.clientEmail)
        val subject = buildSaleInstallmentReminderEmailSubject(sale, installment, company)
        val body = buildSaleInstallmentReminderEmailBody(sale, installment, company)
        val mailtoTarget = if (recipients.size == 1) Uri.encode(recipients.first()) else ""
        try {
            val emailIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$mailtoTarget")).apply {
                if (recipients.isNotEmpty()) {
                    putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray())
                }
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(emailIntent, "Enviar Lembrete por E-mail"))
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                if (recipients.isNotEmpty()) {
                    putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray())
                }
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(fallback, "Enviar Lembrete por E-mail"))
        }
    }

    fun buildFinancialPdfKpiLines(summary: FinancialSummary): List<String> {
        return buildList {
            add("RECEBIDO (${summary.entries.size}x): ${formatMoney(summary.totalReceived)}")
            add("A RECEBER (${summary.pendingEntries.size}x): ${formatMoney(summary.totalPendingReceivables)}")
            add("CUSTOS (${summary.costEntries.size}x): -${formatMoney(summary.totalCosts)}")
            add("SALDO LÍQUIDO: ${formatMoney(summary.netProfit)}")
        }
    }

    fun generateFinancialReceivedPdf(
        context: Context,
        summary: FinancialSummary,
        company: CompanyProfile,
        periodLabel: String,
        originFilterLabel: String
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
            val marginX = 36f
            val contentWidth = pageWidth - (marginX * 2)
            var currentY = 38f

            fun drawFooter(c: Canvas, pNum: Int) {
                paint.color = Color.rgb(148, 163, 184)
                paint.textSize = 8f
                paint.typeface = Typeface.DEFAULT
                c.drawLine(marginX, pageHeight - 36f, marginX + contentWidth, pageHeight - 36f, paint)
                c.drawText("${company.companyName} • Relatório Financeiro de Recebimentos", marginX, pageHeight - 24f, paint)
                val pStr = "Página $pNum"
                c.drawText(pStr, marginX + contentWidth - paint.measureText(pStr), pageHeight - 24f, paint)
                paint.color = Color.rgb(2, 132, 199)
                c.drawText(resolveCompanyWebsite(company), marginX, pageHeight - 12f, paint)
            }

            fun startNewPage(withTableHeader: Boolean = false) {
                drawFooter(canvas, pageNumber)
                document.finishPage(page)
                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                currentY = 38f

                paint.color = Color.rgb(0, 119, 182)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 11f
                canvas.drawText("RELATÓRIO FINANCEIRO DE RECEBIMENTOS (Continuação)", marginX, currentY + 12f, paint)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8.5f
                paint.color = Color.rgb(71, 85, 105)
                canvas.drawText("Período: $periodLabel • Origem: $originFilterLabel", marginX, currentY + 24f, paint)
                currentY += 32f
                paint.color = Color.rgb(0, 180, 216)
                paint.strokeWidth = 1.5f
                canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)
                currentY += 10f

                if (withTableHeader) {
                    paint.color = Color.rgb(226, 232, 240)
                    canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 18f, paint)
                    paint.color = Color.rgb(15, 23, 42)
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 8f
                    canvas.drawText("DATA", marginX + 6f, currentY + 12f, paint)
                    canvas.drawText("ORIGEM", marginX + 64f, currentY + 12f, paint)
                    canvas.drawText("DOC / CLIENTE", marginX + 122f, currentY + 12f, paint)
                    canvas.drawText("DESCRIÇÃO / FORMA", marginX + 295f, currentY + 12f, paint)
                    canvas.drawText("VALOR", marginX + 462f, currentY + 12f, paint)
                    currentY += 18f
                }
            }

            // Header with logo
            val logoBitmap: Bitmap? = getHighResLogoBitmap(context, company)
            var headerOffset = 0f
            if (logoBitmap != null) {
                try {
                    val targetHeight = 50f
                    val aspectRatio = logoBitmap.width.toFloat() / logoBitmap.height.toFloat()
                    val targetWidth = (targetHeight * aspectRatio).coerceIn(38f, 140f)
                    val destRect = RectF(marginX, currentY, marginX + targetWidth, currentY + targetHeight)
                    canvas.drawBitmap(logoBitmap, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    headerOffset = targetWidth + 14f
                } catch (_: Exception) {}
            }
            val textX = marginX + headerOffset
            paint.color = Color.rgb(0, 119, 182)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 13.5f
            canvas.drawText("RELATÓRIO FINANCEIRO • RECEITAS, CUSTOS E A RECEBER", textX, currentY + 15f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(71, 85, 105)
            canvas.drawText("${company.companyName.uppercase()} • ${company.technicianName}", textX, currentY + 29f, paint)
            canvas.drawText("Período Recebidos: $periodLabel • Origem: $originFilterLabel", textX, currentY + 41f, paint)
            canvas.drawText("Emissão: ${dateFormat.format(Date())}", textX, currentY + 53f, paint)
            currentY += 66f

            paint.color = Color.rgb(0, 180, 216)
            paint.strokeWidth = 2f
            canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)
            currentY += 14f

            // KPI Summary Box (Recebidos, A Receber, Custos e Saldo Líquido)
            val kpiLines = buildFinancialPdfKpiLines(summary)
            paint.color = Color.rgb(241, 245, 249)
            canvas.drawRoundRect(RectF(marginX, currentY, marginX + contentWidth, currentY + 86f), 8f, 8f, paint)
            paint.color = Color.rgb(5, 150, 105)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText(kpiLines[0], marginX + 12f, currentY + 19f, paint)
            paint.color = Color.rgb(217, 119, 6)
            canvas.drawText(kpiLines[1], marginX + 275f, currentY + 19f, paint)

            paint.color = Color.rgb(220, 38, 38)
            canvas.drawText(kpiLines[2], marginX + 12f, currentY + 37f, paint)
            paint.color = if (summary.netProfit >= 0.0) Color.rgb(0, 119, 182) else Color.rgb(220, 38, 38)
            canvas.drawText(kpiLines[3], marginX + 275f, currentY + 37f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 8.5f
            paint.color = Color.rgb(2, 132, 199)
            canvas.drawText("Chamados: ${formatMoney(summary.totalTicketsReceived)}", marginX + 12f, currentY + 58f, paint)
            paint.color = Color.rgb(124, 58, 237)
            canvas.drawText("Contratos: ${formatMoney(summary.totalContractsReceived)}", marginX + 180f, currentY + 58f, paint)
            paint.color = Color.rgb(16, 185, 129)
            canvas.drawText("Vendas: ${formatMoney(summary.totalSalesReceived)}", marginX + 350f, currentY + 58f, paint)
            if (summary.overduePendingAmount > 0.009) {
                paint.color = Color.rgb(220, 38, 38)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 8f
                canvas.drawText("Em atraso: ${formatMoney(summary.overduePendingAmount)}", marginX + 275f, currentY + 74f, paint)
            }
            currentY += 98f

            // Origin Donut & Breakdown Card
            if (summary.originStats.isNotEmpty() && summary.totalReceived > 0.0) {
                val cardH = 128f
                paint.color = Color.rgb(255, 255, 255)
                canvas.drawRoundRect(RectF(marginX, currentY, marginX + contentWidth, currentY + cardH), 8f, 8f, paint)
                paint.style = Paint.Style.STROKE
                paint.color = Color.rgb(226, 232, 240)
                paint.strokeWidth = 1f
                canvas.drawRoundRect(RectF(marginX, currentY, marginX + contentWidth, currentY + cardH), 8f, 8f, paint)
                paint.style = Paint.Style.FILL

                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 9.5f
                canvas.drawText("DISTRIBUIÇÃO POR ORIGEM", marginX + 12f, currentY + 18f, paint)

                val donutCenterX = marginX + 64f
                val donutCenterY = currentY + 74f
                val donutRadius = 34f
                val arcRect = RectF(
                    donutCenterX - donutRadius,
                    donutCenterY - donutRadius,
                    donutCenterX + donutRadius,
                    donutCenterY + donutRadius
                )
                var startAngle = -90f
                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 15f
                }
                summary.originStats.forEach { st ->
                    val sweep = ((st.percentage / 100f) * 360f).coerceAtLeast(2f)
                    strokePaint.color = st.origin.colorHex.toInt()
                    canvas.drawArc(arcRect, startAngle, sweep - 1.5f, false, strokePaint)
                    startAngle += sweep
                }

                var legY = currentY + 42f
                summary.originStats.forEach { st ->
                    paint.color = st.origin.colorHex.toInt()
                    canvas.drawRect(marginX + 126f, legY - 7f, marginX + 134f, legY + 1f, paint)
                    paint.color = Color.rgb(30, 41, 59)
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 8.5f
                    canvas.drawText("${st.origin.label} (${st.count}x)", marginX + 142f, legY, paint)
                    val amtText = "${formatMoney(st.totalAmount)} (${String.format(Locale("pt", "BR"), "%.1f", st.percentage)}%)"
                    canvas.drawText(amtText, marginX + 275f, legY, paint)

                    val barX = marginX + 142f
                    val barW = contentWidth - 156f
                    paint.color = Color.rgb(241, 245, 249)
                    canvas.drawRect(barX, legY + 4f, barX + barW, legY + 9f, paint)
                    paint.color = st.origin.colorHex.toInt()
                    canvas.drawRect(barX, legY + 4f, barX + barW * (st.percentage / 100f).coerceIn(0f, 1f), legY + 9f, paint)
                    legY += 26f
                }
                currentY += cardH + 12f
            }

            // Cost Category Breakdown Card
            if (summary.costCategoryStats.isNotEmpty() && summary.totalCosts > 0.0) {
                val catCardH = 34f + (summary.costCategoryStats.size * 22f)
                if (currentY + catCardH > pageHeight - 50f) startNewPage(false)

                paint.color = Color.rgb(255, 255, 255)
                canvas.drawRoundRect(RectF(marginX, currentY, marginX + contentWidth, currentY + catCardH), 8f, 8f, paint)
                paint.style = Paint.Style.STROKE
                paint.color = Color.rgb(254, 202, 202)
                paint.strokeWidth = 1f
                canvas.drawRoundRect(RectF(marginX, currentY, marginX + contentWidth, currentY + catCardH), 8f, 8f, paint)
                paint.style = Paint.Style.FILL

                paint.color = Color.rgb(153, 27, 27)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 9.5f
                canvas.drawText("DISTRIBUIÇÃO DE CUSTOS POR CATEGORIA", marginX + 12f, currentY + 18f, paint)

                var costLegY = currentY + 34f
                summary.costCategoryStats.forEach { st ->
                    paint.color = st.category.colorHex.toInt()
                    canvas.drawRect(marginX + 12f, costLegY - 7f, marginX + 20f, costLegY + 1f, paint)
                    paint.color = Color.rgb(30, 41, 59)
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 8.3f
                    canvas.drawText("${st.category.label} (${st.count}x)", marginX + 28f, costLegY, paint)
                    val amtText = "${formatMoney(st.totalAmount)} (${String.format(Locale("pt", "BR"), "%.1f", st.percentage)}%)"
                    canvas.drawText(amtText, marginX + 285f, costLegY, paint)

                    val barX = marginX + 28f
                    val barW = contentWidth - 40f
                    paint.color = Color.rgb(241, 245, 249)
                    canvas.drawRect(barX, costLegY + 4f, barX + barW, costLegY + 8.5f, paint)
                    paint.color = st.category.colorHex.toInt()
                    canvas.drawRect(barX, costLegY + 4f, barX + barW * (st.percentage / 100f).coerceIn(0f, 1f), costLegY + 8.5f, paint)
                    costLegY += 22f
                }
                currentY += catCardH + 12f
            }

            // Monthly Bar Chart Card (6 Months)
            if (summary.monthlyPoints.isNotEmpty()) {
                val chartH = 128f
                if (currentY + chartH > pageHeight - 50f) startNewPage(false)

                val hasAnyMonthlyCosts = summary.monthlyPoints.any { it.costAmount > 0.009 }
                paint.color = Color.rgb(255, 255, 255)
                canvas.drawRoundRect(RectF(marginX, currentY, marginX + contentWidth, currentY + chartH), 8f, 8f, paint)
                paint.style = Paint.Style.STROKE
                paint.color = Color.rgb(226, 232, 240)
                paint.strokeWidth = 1f
                canvas.drawRoundRect(RectF(marginX, currentY, marginX + contentWidth, currentY + chartH), 8f, 8f, paint)
                paint.style = Paint.Style.FILL

                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 9.5f
                canvas.drawText(
                    if (hasAnyMonthlyCosts) {
                        "EVOLUÇÃO MENSAL: RECEBIMENTOS x CUSTOS (6 MESES)"
                    } else {
                        "EVOLUÇÃO MENSAL DE RECEBIMENTOS (6 MESES)"
                    },
                    marginX + 12f,
                    currentY + 18f,
                    paint
                )

                val maxMonthVal = (summary.monthlyPoints.maxOfOrNull { maxOf(it.totalAmount, it.costAmount) } ?: 0.0)
                    .coerceAtLeast(100.0)
                val barBottom = currentY + 104f
                val maxBarHeight = 68f
                val slotWidth = (contentWidth - 40f) / summary.monthlyPoints.size.coerceAtLeast(1)

                summary.monthlyPoints.forEachIndexed { idx, mp ->
                    val cx = marginX + 20f + idx * slotWidth + slotWidth / 2f
                    val revW = if (hasAnyMonthlyCosts) 16f else 24f
                    val revLeft = if (hasAnyMonthlyCosts) cx - 17f else cx - revW / 2f
                    val revRight = revLeft + revW

                    paint.color = Color.rgb(241, 245, 249)
                    canvas.drawRect(revLeft, barBottom - maxBarHeight, revRight, barBottom, paint)

                    var topCursor = barBottom
                    val segs = listOf(
                        mp.ticketAmount to PaymentOrigin.TICKET.colorHex.toInt(),
                        mp.contractAmount to PaymentOrigin.CONTRACT.colorHex.toInt(),
                        mp.saleAmount to PaymentOrigin.SALE.colorHex.toInt()
                    )
                    segs.forEach { (amt, col) ->
                        if (amt > 0.0) {
                            val h = ((amt / maxMonthVal).toFloat() * maxBarHeight).coerceAtLeast(2f)
                            val newTop = (topCursor - h).coerceAtLeast(barBottom - maxBarHeight)
                            paint.color = col
                            canvas.drawRect(revLeft, newTop, revRight, topCursor, paint)
                            topCursor = newTop
                        }
                    }

                    if (hasAnyMonthlyCosts) {
                        val costLeft = revRight + 2f
                        val costRight = costLeft + 12f
                        paint.color = Color.rgb(254, 226, 226)
                        canvas.drawRect(costLeft, barBottom - maxBarHeight, costRight, barBottom, paint)
                        if (mp.costAmount > 0.009) {
                            val ch = ((mp.costAmount / maxMonthVal).toFloat() * maxBarHeight).coerceAtLeast(2f)
                            paint.color = Color.rgb(220, 38, 38)
                            canvas.drawRect(costLeft, (barBottom - ch).coerceAtLeast(barBottom - maxBarHeight), costRight, barBottom, paint)
                        }
                    }

                    paint.color = Color.rgb(51, 65, 85)
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 7.5f
                    val lblW = paint.measureText(mp.label)
                    canvas.drawText(mp.label, cx - lblW / 2f, currentY + 118f, paint)

                    if (mp.totalAmount > 0.0) {
                        val valStr = if (mp.totalAmount >= 1000.0) {
                            "R$${String.format(Locale("pt", "BR"), "%.1fk", mp.totalAmount / 1000.0)}"
                        } else {
                            "R$${mp.totalAmount.toInt()}"
                        }
                        val vw = paint.measureText(valStr)
                        canvas.drawText(valStr, cx - vw / 2f, (topCursor - 3f).coerceAtLeast(currentY + 31f), paint)
                    }
                }
                currentY += chartH + 14f
            }

            // Section 1: Paid Receipts Table
            if (currentY + 62f > pageHeight - 50f) startNewPage(false)
            paint.color = Color.rgb(5, 150, 105)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("1. PAGAMENTOS RECEBIDOS (${summary.entries.size})", marginX, currentY + 12f, paint)
            currentY += 18f

            paint.color = Color.rgb(226, 232, 240)
            canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 18f, paint)
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 8f
            canvas.drawText("DATA", marginX + 6f, currentY + 12f, paint)
            canvas.drawText("ORIGEM", marginX + 64f, currentY + 12f, paint)
            canvas.drawText("DOC / CLIENTE", marginX + 122f, currentY + 12f, paint)
            canvas.drawText("DESCRIÇÃO / FORMA", marginX + 295f, currentY + 12f, paint)
            canvas.drawText("VALOR", marginX + 462f, currentY + 12f, paint)
            currentY += 18f

            summary.entries.forEachIndexed { idx, entry ->
                val rowHeight = 20f
                if (currentY + rowHeight > pageHeight - 50f) {
                    startNewPage(withTableHeader = true)
                }
                if (idx % 2 == 1) {
                    paint.color = Color.rgb(248, 250, 252)
                    canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + rowHeight, paint)
                }
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 7.8f
                paint.color = Color.rgb(51, 65, 85)
                val lineY = currentY + 13f
                canvas.drawText(shortDateFormat.format(Date(entry.paymentDate)), marginX + 6f, lineY, paint)
                paint.color = entry.origin.colorHex.toInt()
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                canvas.drawText(entry.origin.label, marginX + 64f, lineY, paint)
                paint.typeface = Typeface.DEFAULT
                paint.color = Color.rgb(15, 23, 42)
                canvas.drawText("${entry.documentNumber} • ${entry.clientName}".take(30), marginX + 122f, lineY, paint)
                paint.color = Color.rgb(71, 85, 105)
                canvas.drawText("${entry.description} (${entry.paymentMethodLabel})".take(31), marginX + 295f, lineY, paint)
                paint.color = Color.rgb(5, 150, 105)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                canvas.drawText(formatMoney(entry.amount), marginX + 462f, lineY, paint)
                currentY += rowHeight
            }

            // Total Received Row
            if (currentY + 26f > pageHeight - 50f) startNewPage(false)
            currentY += 6f
            paint.color = Color.rgb(236, 253, 245)
            canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 20f, paint)
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 8.5f
            canvas.drawText("TOTAL RECEBIDO (${summary.entries.size} lançamento(s))", marginX + 8f, currentY + 13.5f, paint)
            paint.color = Color.rgb(5, 150, 105)
            canvas.drawText(formatMoney(summary.totalReceived), marginX + 455f, currentY + 13.5f, paint)
            currentY += 32f

            // Section 2: Open / Pending Receivables Table
            fun drawPendingTableHeader() {
                paint.color = Color.rgb(254, 243, 199)
                canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 18f, paint)
                paint.color = Color.rgb(146, 64, 14)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 8f
                canvas.drawText("VENC./DATA", marginX + 6f, currentY + 12f, paint)
                canvas.drawText("ORIGEM", marginX + 64f, currentY + 12f, paint)
                canvas.drawText("DOC / CLIENTE", marginX + 122f, currentY + 12f, paint)
                canvas.drawText("DESCRIÇÃO / SITUAÇÃO", marginX + 288f, currentY + 12f, paint)
                canvas.drawText("VALOR", marginX + 462f, currentY + 12f, paint)
                currentY += 18f
            }

            if (currentY + 62f > pageHeight - 50f) startNewPage(withTableHeader = false)
            paint.color = Color.rgb(217, 119, 6)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("2. VALORES A RECEBER EM ABERTO (${summary.pendingEntries.size})", marginX, currentY + 12f, paint)
            currentY += 18f

            if (summary.pendingEntries.isEmpty()) {
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8.5f
                paint.color = Color.rgb(100, 116, 139)
                canvas.drawText("Nenhum título em aberto no momento.", marginX + 8f, currentY + 12f, paint)
                currentY += 20f
            } else {
                drawPendingTableHeader()
                summary.pendingEntries.forEachIndexed { idx, pending ->
                    val rowHeight = 20f
                    if (currentY + rowHeight > pageHeight - 50f) {
                        startNewPage(withTableHeader = false)
                        drawPendingTableHeader()
                    }
                    if (idx % 2 == 1) {
                        paint.color = Color.rgb(255, 251, 235)
                        canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + rowHeight, paint)
                    }
                    val dateShown = pending.dueDateMillis ?: pending.createdDateMillis
                    val statusTag = when (pending.status) {
                        PendingReceivableStatus.VENCIDO -> "Venc. +${pending.daysOverdue.coerceAtLeast(1)}d"
                        PendingReceivableStatus.VENCE_HOJE -> "Hoje"
                        PendingReceivableStatus.EM_ABERTO -> "Aberto"
                    }
                    val statusColor = when (pending.status) {
                        PendingReceivableStatus.VENCIDO -> Color.rgb(220, 38, 38)
                        PendingReceivableStatus.VENCE_HOJE -> Color.rgb(217, 119, 6)
                        PendingReceivableStatus.EM_ABERTO -> Color.rgb(2, 132, 199)
                    }
                    val lineY = currentY + 13f
                    paint.typeface = Typeface.DEFAULT
                    paint.textSize = 7.8f
                    paint.color = Color.rgb(51, 65, 85)
                    canvas.drawText(shortDateFormat.format(Date(dateShown)), marginX + 6f, lineY, paint)
                    paint.color = pending.origin.colorHex.toInt()
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    canvas.drawText(pending.origin.label, marginX + 64f, lineY, paint)
                    paint.typeface = Typeface.DEFAULT
                    paint.color = Color.rgb(15, 23, 42)
                    canvas.drawText("${pending.documentNumber} • ${pending.clientName}".take(29), marginX + 122f, lineY, paint)
                    paint.color = Color.rgb(71, 85, 105)
                    canvas.drawText("${pending.description} [$statusTag]".take(32), marginX + 288f, lineY, paint)
                    paint.color = statusColor
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    canvas.drawText(formatMoney(pending.amount), marginX + 462f, lineY, paint)
                    currentY += rowHeight
                }

                if (currentY + 26f > pageHeight - 50f) startNewPage(false)
                currentY += 6f
                paint.color = Color.rgb(254, 243, 199)
                canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 20f, paint)
                paint.color = Color.rgb(146, 64, 14)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 8.5f
                canvas.drawText("TOTAL A RECEBER (${summary.pendingEntries.size} título(s))", marginX + 8f, currentY + 13.5f, paint)
                paint.color = Color.rgb(217, 119, 6)
                canvas.drawText(formatMoney(summary.totalPendingReceivables), marginX + 455f, currentY + 13.5f, paint)
                currentY += 32f
            }

            // Section 3: Costs & Expenses Table + Net Profit Result
            fun drawCostsTableHeader() {
                paint.color = Color.rgb(254, 226, 226)
                canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 18f, paint)
                paint.color = Color.rgb(153, 27, 27)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 8f
                canvas.drawText("DATA", marginX + 6f, currentY + 12f, paint)
                canvas.drawText("CATEGORIA", marginX + 64f, currentY + 12f, paint)
                canvas.drawText("DESCRIÇÃO / FORNECEDOR", marginX + 146f, currentY + 12f, paint)
                canvas.drawText("VÍNCULO / FORMA", marginX + 324f, currentY + 12f, paint)
                canvas.drawText("VALOR", marginX + 462f, currentY + 12f, paint)
                currentY += 18f
            }

            if (currentY + 70f > pageHeight - 50f) startNewPage(withTableHeader = false)
            paint.color = Color.rgb(220, 38, 38)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("3. CUSTOS E DESPESAS LANÇADAS (${summary.costEntries.size})", marginX, currentY + 12f, paint)
            currentY += 18f

            if (summary.costEntries.isEmpty()) {
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8.5f
                paint.color = Color.rgb(100, 116, 139)
                canvas.drawText("Nenhum custo lançado neste período.", marginX + 8f, currentY + 12f, paint)
                currentY += 22f
            } else {
                drawCostsTableHeader()
                summary.costEntries.forEachIndexed { idx, cost ->
                    val rowHeight = 20f
                    if (currentY + rowHeight > pageHeight - 50f) {
                        startNewPage(withTableHeader = false)
                        drawCostsTableHeader()
                    }
                    if (idx % 2 == 1) {
                        paint.color = Color.rgb(254, 242, 242)
                        canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + rowHeight, paint)
                    }
                    val lineY = currentY + 13f
                    paint.typeface = Typeface.DEFAULT
                    paint.textSize = 7.8f
                    paint.color = Color.rgb(51, 65, 85)
                    canvas.drawText(shortDateFormat.format(Date(cost.costDate)), marginX + 6f, lineY, paint)
                    paint.color = cost.category.colorHex.toInt()
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    canvas.drawText(cost.category.shortLabel.take(14), marginX + 64f, lineY, paint)
                    paint.typeface = Typeface.DEFAULT
                    paint.color = Color.rgb(15, 23, 42)
                    val descSup = listOf(cost.description, cost.supplierOrProvider)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    canvas.drawText(descSup.take(31), marginX + 146f, lineY, paint)
                    paint.color = Color.rgb(71, 85, 105)
                    val linkInfo = buildString {
                        if (cost.linkedSaleNumber.isNotBlank()) {
                            append(cost.linkedSaleNumber)
                            append(" • ")
                        }
                        append(cost.paymentMethod.label)
                    }
                    canvas.drawText(linkInfo.take(24), marginX + 324f, lineY, paint)
                    paint.color = Color.rgb(220, 38, 38)
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    canvas.drawText("-${formatMoney(cost.amount)}", marginX + 455f, lineY, paint)
                    currentY += rowHeight
                }

                if (currentY + 26f > pageHeight - 50f) startNewPage(false)
                currentY += 6f
                paint.color = Color.rgb(254, 226, 226)
                canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + 20f, paint)
                paint.color = Color.rgb(153, 27, 27)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 8.5f
                canvas.drawText("TOTAL DE CUSTOS (${summary.costEntries.size} lançamento(s))", marginX + 8f, currentY + 13.5f, paint)
                paint.color = Color.rgb(220, 38, 38)
                canvas.drawText("-${formatMoney(summary.totalCosts)}", marginX + 452f, currentY + 13.5f, paint)
                currentY += 26f
            }

            // Final Net Profit Summary Bar
            if (currentY + 30f > pageHeight - 50f) startNewPage(false)
            currentY += 4f
            val isProfit = summary.netProfit >= 0.0
            paint.color = if (isProfit) Color.rgb(240, 249, 255) else Color.rgb(254, 242, 242)
            canvas.drawRoundRect(RectF(marginX, currentY, marginX + contentWidth, currentY + 24f), 6f, 6f, paint)
            paint.color = if (isProfit) Color.rgb(0, 119, 182) else Color.rgb(220, 38, 38)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 9.5f
            canvas.drawText("RESULTADO LÍQUIDO (RECEBIDO - CUSTOS)", marginX + 10f, currentY + 15.5f, paint)
            canvas.drawText(formatMoney(summary.netProfit), marginX + 448f, currentY + 15.5f, paint)

            drawFooter(canvas, pageNumber)
            document.finishPage(page)

            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val outFile = File(exportDir, "Financeiro_Recebimentos_${System.currentTimeMillis()}.pdf")
            FileOutputStream(outFile).use { out -> document.writeTo(out) }
            document.close()
            outFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun shareFinancialReceivedPdf(
        context: Context,
        summary: FinancialSummary,
        company: CompanyProfile,
        periodLabel: String,
        originFilterLabel: String
    ): Boolean {
        val file = generateFinancialReceivedPdf(
            context = context,
            summary = summary,
            company = company,
            periodLabel = periodLabel,
            originFilterLabel = originFilterLabel
        ) ?: return false
        shareFile(context, file, "application/pdf", "Compartilhar Relatório Financeiro")
        return true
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
