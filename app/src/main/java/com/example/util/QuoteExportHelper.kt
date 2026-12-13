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
import com.example.data.model.Client
import com.example.data.model.CompanyProfile
import com.example.data.model.Quote
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object QuoteExportHelper {

    private val currencyFormat = NumberFormat.getCurrencyInstance(Locale("pt", "BR"))
    private val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))
    private val shortDateFormat = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR"))

    fun formatMoney(amount: Double): String = currencyFormat.format(amount)

    fun formatQuantity(qty: Double): String {
        return if (qty % 1.0 == 0.0) {
            qty.toInt().toString()
        } else {
            String.format(Locale("pt", "BR"), "%.2f", qty)
        }
    }

    fun normalizeWhatsAppPhone(rawPhone: String): String? {
        val digits = rawPhone.filter { it.isDigit() }
        if (digits.length < 10) return null
        return if (digits.length in 10..11) "55$digits" else digits
    }

    fun buildQuoteWhatsAppText(quote: Quote, company: CompanyProfile): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val sb = StringBuilder()

        sb.append("*${compName.uppercase()}*\n")
        sb.append("_Soluções em TI & Suporte Técnico_\n")
        sb.append("📋 *ORÇAMENTO DE SERVIÇOS*\n")
        sb.append("*Proposta:* ${quote.quoteNumber}\n")
        sb.append("*Data:* ${shortDateFormat.format(Date(quote.createdAt))}\n")
        sb.append("────────────────────────────\n")

        if (quote.clientName.isNotBlank()) {
            sb.append("*Cliente:* ${quote.clientName}\n")
        }
        if (quote.clientBranch.isNotBlank()) {
            sb.append("*Loja / Filial:* ${quote.clientBranch}\n")
        }
        if (quote.equipment.isNotBlank()) {
            sb.append("*Equipamento:* ${quote.equipment}\n")
        }
        sb.append("*Assunto:* ${quote.title}\n")
        sb.append("────────────────────────────\n")
        sb.append("*DESCRIÇÃO DOS SERVIÇOS E VALORES:*\n\n")

        quote.items.forEachIndexed { index, item ->
            sb.append("${index + 1}. *${item.description}*\n")
            sb.append("   Qtd: ${formatQuantity(item.quantity)} x ${formatMoney(item.unitPrice)} = *${formatMoney(item.subtotal)}*\n")
        }

        sb.append("\n────────────────────────────\n")
        if (quote.discount > 0.0) {
            sb.append("Subtotal: ${formatMoney(quote.subtotalAmount)}\n")
            sb.append("Desconto: -${formatMoney(quote.discount)}\n")
        }
        sb.append("*VALOR TOTAL: ${formatMoney(quote.totalAmount)}*\n")
        sb.append("*Validade da proposta:* ${quote.validityDays} dia(s)\n")

        if (quote.notes.isNotBlank()) {
            sb.append("\n*Observações / Condições:*\n${quote.notes}\n")
        }

        sb.append("────────────────────────────\n")
        sb.append("*Responsável:* $techName\n")
        if (company.phone.isNotBlank()) {
            sb.append("*WhatsApp:* ${company.phone}\n")
        }
        sb.append("\n✅ _Para aprovar este orçamento e abrirmos o chamado de atendimento, responda esta mensagem confirmando!_")
        return sb.toString()
    }

    fun copyQuoteTextToClipboard(context: Context, quote: Quote, company: CompanyProfile) {
        val text = buildQuoteWhatsAppText(quote, company)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Orçamento ${quote.quoteNumber}", text))
    }

    fun shareQuoteWhatsAppText(
        context: Context,
        quote: Quote,
        company: CompanyProfile,
        preferDirectContact: Boolean = false
    ) {
        val text = buildQuoteWhatsAppText(quote, company)
        if (preferDirectContact) {
            val normalizedPhone = normalizeWhatsAppPhone(quote.clientPhone)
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
            putExtra(Intent.EXTRA_SUBJECT, "Orçamento ${quote.quoteNumber} - ${quote.title}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Enviar Orçamento via WhatsApp"))
    }

    fun generateQuotePdf(
        context: Context,
        quote: Quote,
        client: Client?,
        company: CompanyProfile
    ): File? {
        return try {
            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val marginX = 40f
            val contentWidth = pageWidth - (marginX * 2)
            var pageNumber = 1
            var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            var canvas: Canvas = page.canvas

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
                letterSpacing = 0f
                isLinearText = true
                isSubpixelText = true
            }

            fun startNextPage(): Float {
                val siteStr = ExportHelper.resolveCompanyWebsite(company)
                paint.color = Color.rgb(148, 163, 184)
                paint.textSize = 8f
                paint.typeface = Typeface.DEFAULT
                canvas.drawText("Orçamento ${quote.quoteNumber} • Página $pageNumber", marginX, pageHeight - 24f, paint)
                paint.color = Color.rgb(2, 132, 199)
                canvas.drawText(siteStr, marginX + contentWidth - paint.measureText(siteStr), pageHeight - 24f, paint)
                document.finishPage(page)
                pageNumber++
                page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas

                paint.color = Color.rgb(0, 119, 182)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 10f
                canvas.drawText(
                    "ORÇAMENTO ${quote.quoteNumber} • ${quote.clientName} (Continuação - Pág. $pageNumber)",
                    marginX,
                    36f,
                    paint
                )
                paint.color = Color.rgb(203, 213, 225)
                paint.strokeWidth = 1f
                canvas.drawLine(marginX, 44f, marginX + contentWidth, 44f, paint)
                return 62f
            }

            var currentY = 40f

            // 1. Company Logo & Info
            var logoDrawn = false
            val logoBitmap = ExportHelper.getHighResLogoBitmap(context, company)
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
            canvas.drawText(company.companyName.ifBlank { "Belotto Informática" }.uppercase(), headerTextX, currentY + 16f, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("CNPJ/CPF: ${company.document} | Tel: ${company.phone}", headerTextX, currentY + 30f, paint)
            canvas.drawText("${company.email} | ${company.address}", headerTextX, currentY + 42f, paint)
            canvas.drawText("Responsável Técnico: ${company.technicianName}", headerTextX, currentY + 54f, paint)

            currentY += 76f

            // Accent divider
            paint.color = Color.rgb(0, 180, 216)
            paint.strokeWidth = 2f
            canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)
            currentY += 18f

            // 2. Document Title Box
            paint.color = Color.rgb(240, 249, 255)
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 52f, 6f, 6f, paint)

            paint.color = Color.rgb(0, 119, 182)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 13f
            canvas.drawText("ORÇAMENTO DE SERVIÇOS • ${quote.quoteNumber}", marginX + 14f, currentY + 22f, paint)

            paint.color = Color.rgb(71, 85, 105)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            val validUntilMillis = quote.createdAt + (quote.validityDays.coerceAtLeast(1) * 86_400_000L)
            canvas.drawText(
                "Emissão: ${shortDateFormat.format(Date(quote.createdAt))} | Validade: ${quote.validityDays} dia(s) (até ${shortDateFormat.format(Date(validUntilMillis))}) | Status: ${quote.status.label.uppercase()}",
                marginX + 14f,
                currentY + 38f,
                paint
            )
            currentY += 66f

            // 3. Client & Equipment Info
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 11f
            canvas.drawText("DADOS DO CLIENTE & PROPOSTA", marginX, currentY, paint)

            currentY += 8f
            val quoteLogoTop = currentY
            val quoteLogoOffsetX = ExportHelper.drawClientLogoLeftOfName(canvas, client, marginX, quoteLogoTop, boxSize = 40f)
            val quoteClientTextX = marginX + quoteLogoOffsetX

            currentY += 12f
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("Cliente: ${quote.clientName.ifBlank { client?.name ?: "Não informado" }}", quoteClientTextX, currentY, paint)
            val doc = client?.document.orEmpty()
            if (doc.isNotBlank()) {
                canvas.drawText("CPF/CNPJ: $doc", maxOf(marginX + 280f, quoteClientTextX + 220f), currentY, paint)
            }

            if (quote.clientBranch.isNotBlank()) {
                currentY += 13f
                canvas.drawText("Loja / Filial: ${quote.clientBranch}", quoteClientTextX, currentY, paint)
            }

            val phone = quote.clientPhone.ifBlank { client?.phone ?: "" }
            val email = quote.clientEmail.ifBlank { client?.email ?: "" }
            if (phone.isNotBlank() || email.isNotBlank()) {
                currentY += 13f
                canvas.drawText("Telefone: ${phone.ifBlank { "-" }} | E-mail: ${email.ifBlank { "-" }}", quoteClientTextX, currentY, paint)
            }

            currentY += 13f
            canvas.drawText("Assunto: ${quote.title}", quoteClientTextX, currentY, paint)

            currentY += 13f
            val equipStr = quote.equipment.ifBlank { "Não especificado" }
            canvas.drawText("Equipamento: $equipStr | Categoria: ${quote.category}", quoteClientTextX, currentY, paint)

            currentY = maxOf(currentY + 20f, if (quoteLogoOffsetX > 0f) quoteLogoTop + 52f else currentY + 20f)

            // 4. Services & Values Table
            fun drawTableHeader(yPos: Float): Float {
                paint.color = Color.rgb(226, 232, 240)
                canvas.drawRect(marginX, yPos, marginX + contentWidth, yPos + 22f, paint)
                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 9f
                canvas.drawText("DESCRIÇÃO DO SERVIÇO / ITEM", marginX + 8f, yPos + 15f, paint)
                canvas.drawText("QTD", marginX + 305f, yPos + 15f, paint)
                canvas.drawText("VALOR UNIT.", marginX + 355f, yPos + 15f, paint)
                canvas.drawText("SUBTOTAL", marginX + 440f, yPos + 15f, paint)
                return yPos + 22f
            }

            currentY = drawTableHeader(currentY)

            val descTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(30, 41, 59)
                textSize = 9f
                typeface = Typeface.DEFAULT
            }

            quote.items.forEachIndexed { index, item ->
                val itemTitle = "${index + 1}. ${item.description}"
                val descLayout = StaticLayout.Builder.obtain(
                    itemTitle,
                    0,
                    itemTitle.length,
                    descTextPaint,
                    285
                )
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(2f, 1f)
                    .build()

                val rowHeight = (descLayout.height + 12f).coerceAtLeast(24f)
                if (currentY + rowHeight > pageHeight - 130f) {
                    currentY = startNextPage()
                    currentY = drawTableHeader(currentY)
                }

                if (index % 2 == 1) {
                    paint.color = Color.rgb(248, 250, 252)
                    canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + rowHeight, paint)
                }

                canvas.save()
                canvas.translate(marginX + 8f, currentY + 6f)
                descLayout.draw(canvas)
                canvas.restore()

                paint.typeface = Typeface.DEFAULT
                paint.textSize = 9f
                paint.color = Color.rgb(51, 65, 85)
                canvas.drawText(formatQuantity(item.quantity), marginX + 305f, currentY + 16f, paint)
                canvas.drawText(formatMoney(item.unitPrice), marginX + 355f, currentY + 16f, paint)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.color = Color.rgb(15, 23, 42)
                canvas.drawText(formatMoney(item.subtotal), marginX + 440f, currentY + 16f, paint)

                currentY += rowHeight
                paint.color = Color.rgb(226, 232, 240)
                paint.strokeWidth = 0.7f
                canvas.drawLine(marginX, currentY, marginX + contentWidth, currentY, paint)
            }

            currentY += 16f

            if (currentY + 180f > pageHeight - 50f) {
                currentY = startNextPage()
            }

            // 5. Totals Box
            if (quote.discount > 0.0) {
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 9.5f
                paint.color = Color.rgb(71, 85, 105)
                canvas.drawText("Subtotal dos itens: ${formatMoney(quote.subtotalAmount)}", marginX + 280f, currentY + 10f, paint)
                currentY += 15f
                paint.color = Color.rgb(220, 38, 38)
                canvas.drawText("Desconto concedido: -${formatMoney(quote.discount)}", marginX + 280f, currentY + 10f, paint)
                currentY += 18f
            }

            paint.color = Color.rgb(240, 249, 255)
            canvas.drawRoundRect(marginX + 260f, currentY, marginX + contentWidth, currentY + 48f, 8f, 8f, paint)

            paint.color = Color.rgb(3, 105, 161)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("VALOR TOTAL DO ORÇAMENTO:", marginX + 275f, currentY + 18f, paint)

            paint.color = Color.rgb(2, 132, 199)
            paint.textSize = 17f
            canvas.drawText(formatMoney(quote.totalAmount), marginX + 275f, currentY + 39f, paint)

            currentY += 64f

            // 6. Notes & Conditions
            if (quote.notes.isNotBlank()) {
                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 10f
                canvas.drawText("OBSERVAÇÕES & CONDIÇÕES COMERCIAIS", marginX, currentY, paint)
                currentY += 12f

                val notesLayout = StaticLayout.Builder.obtain(
                    quote.notes,
                    0,
                    quote.notes.length,
                    descTextPaint,
                    contentWidth.toInt()
                )
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(2f, 1f)
                    .build()

                canvas.save()
                canvas.translate(marginX, currentY)
                notesLayout.draw(canvas)
                canvas.restore()
                currentY += notesLayout.height + 16f
            }

            // 7. Footer
            val siteUrl = ExportHelper.resolveCompanyWebsite(company)
            paint.color = Color.rgb(148, 163, 184)
            paint.textSize = 8f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText(company.invoiceNotes, marginX, pageHeight - 42f, paint)
            canvas.drawText(
                "Orçamento gerado por Belotto Tech em ${dateFormat.format(Date())}",
                marginX,
                pageHeight - 30f,
                paint
            )
            paint.color = Color.rgb(2, 132, 199)
            canvas.drawText(siteUrl, marginX, pageHeight - 17f, paint)

            document.finishPage(page)

            val safeNum = quote.quoteNumber.replace("#", "").replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "Orcamento_${safeNum}_${System.currentTimeMillis()}.pdf")
            FileOutputStream(file).use { out ->
                document.writeTo(out)
            }
            document.close()
            file
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun shareQuotePdf(
        context: Context,
        quote: Quote,
        client: Client?,
        company: CompanyProfile
    ): Boolean {
        val pdf = generateQuotePdf(context, quote, client, company) ?: return false
        ExportHelper.shareFile(context, pdf, "application/pdf", "Enviar Orçamento ${quote.quoteNumber} em PDF")
        return true
    }
}
