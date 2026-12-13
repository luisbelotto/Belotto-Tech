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
import com.example.data.model.ContractBillingHelper
import com.example.data.model.Sale
import com.example.data.model.SaleBillingHelper
import com.example.data.model.SalePaymentType
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SaleExportHelper {

    private val currencyFormat = NumberFormat.getCurrencyInstance(Locale("pt", "BR"))
    private val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))
    private val shortDateFormat = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR"))

    private fun formatMoney(amount: Double): String = currencyFormat.format(amount)

    fun copySaleTextToClipboard(context: Context, sale: Sale, company: CompanyProfile) {
        val text = ExportHelper.buildSaleWhatsAppText(sale, company)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Venda ${sale.saleNumber}", text))
    }

    fun buildSaleEmailSubject(sale: Sale, company: CompanyProfile): String {
        val compName = company.companyName.ifBlank { "Belotto Tech" }
        val titleSuffix = if (sale.title.isNotBlank()) " - ${sale.title}" else ""
        return "Venda ${sale.saleNumber}$titleSuffix (${sale.clientName}) | $compName"
    }

    fun buildSaleEmailBody(
        sale: Sale,
        company: CompanyProfile,
        hasPdfAttachment: Boolean = false
    ): String {
        val compName = company.companyName.ifBlank { "Belotto Informática" }
        val techName = company.technicianName.ifBlank { "Luis Belotto" }
        val sb = StringBuilder()

        sb.append("Olá, ${sale.clientName}!\n\n")
        if (hasPdfAttachment) {
            sb.append("Segue em anexo o comprovante em PDF referente à venda ${sale.saleNumber}.\n\n")
        } else {
            sb.append("Segue abaixo o detalhamento referente à venda ${sale.saleNumber}.\n\n")
        }

        sb.append("Resumo da Venda:\n")
        sb.append("- Número: ${sale.saleNumber}\n")
        sb.append("- Data: ${shortDateFormat.format(Date(sale.saleDate))}\n")
        if (sale.clientBranch.isNotBlank()) {
            sb.append("- Loja / Filial: ${sale.clientBranch}\n")
        }
        if (sale.title.isNotBlank()) {
            sb.append("- Descrição: ${sale.title}\n")
        }
        sb.append("- Itens:\n")
        sale.items.forEach { item ->
            sb.append("  • ${SaleBillingHelper.formatQuantity(item.quantity)}x ${item.description}: ${formatMoney(item.subtotal)}\n")
        }
        if (sale.discount > 0.009) {
            sb.append("- Desconto: -${formatMoney(sale.discount)}\n")
        }
        sb.append("- Valor Total: ${formatMoney(sale.totalAmount)}\n")
        sb.append("- Pagamento: ${sale.paymentSummaryLabel} (${sale.paymentMethod.label})\n")

        if (sale.paymentType == SalePaymentType.PARCELADO) {
            if (sale.downPayment > 0.009) {
                sb.append("- Entrada: ${formatMoney(sale.downPayment)} (${if (sale.downPaymentPaid) "Paga" else "Pendente"})\n")
            }
            sale.installments.forEach { inst ->
                val statusStr = if (inst.isPaid) "Paga" else "Em aberto"
                sb.append("  • Parcela ${inst.number}/${inst.totalInstallments}: ${formatMoney(inst.amount)} • Venc. ${shortDateFormat.format(Date(inst.dueDate))} ($statusStr)\n")
            }
        } else {
            sb.append("- Status: ${if (sale.isCashPaid) "PAGO" else "PAGAMENTO PENDENTE"}\n")
        }

        if (sale.notes.isNotBlank()) {
            sb.append("- Observações / Garantia: ${sale.notes}\n")
        }
        sb.append("\n")

        if (!sale.isFullyPaid && company.pixKey.isNotBlank()) {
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
        sb.append(ExportHelper.resolveCompanyWebsite(company))
        return sb.toString().trimEnd()
    }

    fun generateSalePdf(
        context: Context,
        sale: Sale,
        client: Client?,
        company: CompanyProfile
    ): File? {
        val document = PdfDocument()
        return try {
            val pageWidth = 595
            val pageHeight = 842
            val marginX = 40f
            val contentWidth = pageWidth - (marginX * 2)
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

            fun drawFooter(targetCanvas: Canvas, pNum: Int) {
                val siteUrl = ExportHelper.resolveCompanyWebsite(company)
                paint.color = Color.rgb(148, 163, 184)
                paint.textSize = 8f
                paint.typeface = Typeface.DEFAULT
                if (company.invoiceNotes.isNotBlank()) {
                    targetCanvas.drawText(company.invoiceNotes, marginX, pageHeight - 42f, paint)
                }
                targetCanvas.drawText(
                    "Documento gerado eletronicamente por Belotto Tech em ${dateFormat.format(Date())} • Página $pNum",
                    marginX,
                    pageHeight - 30f,
                    paint
                )
                paint.color = Color.rgb(2, 132, 199)
                targetCanvas.drawText(siteUrl, marginX, pageHeight - 17f, paint)
            }

            fun startNewPage() {
                drawFooter(canvas, pageNumber)
                document.finishPage(page)
                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                currentY = 40f
            }

            fun drawItemsTableHeader(y: Float): Float {
                paint.color = Color.rgb(226, 232, 240)
                canvas.drawRect(marginX, y, marginX + contentWidth, y + 20f, paint)
                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 9f
                canvas.drawText("PRODUTO / DESCRIÇÃO", marginX + 10f, y + 14f, paint)
                canvas.drawText("QTD", marginX + 290f, y + 14f, paint)
                canvas.drawText("UNITÁRIO", marginX + 350f, y + 14f, paint)
                canvas.drawText("SUBTOTAL", marginX + 440f, y + 14f, paint)
                return y + 20f
            }

            // 1. Company Header
            var logoDrawn = false
            val logoBitmap = ExportHelper.getHighResLogoBitmap(context, company)
            var headerOffset = 0f
            if (logoBitmap != null) {
                try {
                    val targetHeight = 54f
                    val aspectRatio = logoBitmap.width.toFloat() / logoBitmap.height.coerceAtLeast(1).toFloat()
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
            canvas.drawText(company.companyName.ifBlank { "Belotto Tech" }.uppercase(), headerTextX, currentY + 16f, paint)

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

            // 2. Sale Banner
            paint.color = Color.rgb(240, 249, 255)
            canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 58f, 6f, 6f, paint)

            paint.color = Color.rgb(0, 119, 182)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 13f
            canvas.drawText("COMPROVANTE DE VENDA • ${sale.saleNumber}", marginX + 14f, currentY + 21f, paint)

            paint.color = Color.rgb(71, 85, 105)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            canvas.drawText(
                "Data da Venda: ${shortDateFormat.format(Date(sale.saleDate))} | Pagamento: ${sale.paymentSummaryLabel} (${sale.paymentMethod.label})",
                marginX + 14f,
                currentY + 36f,
                paint
            )
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.color = if (sale.isFullyPaid) Color.rgb(16, 185, 129) else Color.rgb(217, 119, 6)
            canvas.drawText(
                "Status: ${if (sale.isFullyPaid) "QUITADA" else "EM ABERTO (Saldo: ${formatMoney(sale.remainingAmount)})"}",
                marginX + 14f,
                currentY + 50f,
                paint
            )

            currentY += 74f

            // 3. Client Details
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 11f
            canvas.drawText("DADOS DO CLIENTE", marginX, currentY, paint)

            currentY += 8f
            val clientLogoTop = currentY
            val clientLogoOffset = ExportHelper.drawClientLogoLeftOfName(canvas, client, marginX, clientLogoTop, boxSize = 40f)
            val clientTextX = marginX + clientLogoOffset

            currentY += 12f
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            paint.color = Color.rgb(51, 65, 85)
            canvas.drawText("Cliente: ${client?.name ?: sale.clientName}", clientTextX, currentY, paint)
            client?.document?.takeIf { it.isNotBlank() }?.let { doc ->
                canvas.drawText("CPF/CNPJ: $doc", maxOf(marginX + 275f, clientTextX + 220f), currentY, paint)
            }

            if (sale.clientBranch.isNotBlank()) {
                currentY += 13f
                canvas.drawText("Loja / Filial: ${sale.clientBranch}", clientTextX, currentY, paint)
            }

            currentY += 13f
            val phoneDisplay = (sale.clientPhone.takeIf { it.isNotBlank() } ?: client?.phone.orEmpty()).ifBlank { "-" }
            val emailDisplay = (sale.clientEmail.takeIf { it.isNotBlank() } ?: client?.email.orEmpty()).ifBlank { "-" }
            canvas.drawText("Telefone: $phoneDisplay | E-mail: $emailDisplay", clientTextX, currentY, paint)

            currentY = maxOf(currentY + 20f, if (clientLogoOffset > 0f) clientLogoTop + 50f else currentY + 20f)

            if (sale.title.isNotBlank()) {
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 9.5f
                paint.color = Color.rgb(30, 41, 59)
                canvas.drawText("Resumo: ${sale.title}", marginX, currentY, paint)
                currentY += 16f
            }

            // 4. Items Table
            currentY = drawItemsTableHeader(currentY)
            val textPaint = TextPaint(paint).apply {
                isAntiAlias = true
                isSubpixelText = true
                isLinearText = true
                letterSpacing = 0f
                textSize = 9f
                color = Color.rgb(51, 65, 85)
            }

            sale.items.forEachIndexed { idx, item ->
                val desc = item.description.ifBlank { "Produto / Equipamento" }
                val descLayout = StaticLayout.Builder.obtain(desc, 0, desc.length, textPaint, 270)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(1.0f, 1.15f)
                    .setIncludePad(false)
                    .build()
                val rowHeight = maxOf(24f, descLayout.height + 12f)
                if (currentY + rowHeight > pageHeight - 90f) {
                    startNewPage()
                    currentY = drawItemsTableHeader(currentY)
                }

                if (idx % 2 == 1) {
                    paint.color = Color.rgb(248, 250, 252)
                    canvas.drawRect(marginX, currentY, marginX + contentWidth, currentY + rowHeight, paint)
                }

                canvas.save()
                canvas.translate(marginX + 10f, currentY + 6f)
                descLayout.draw(canvas)
                canvas.restore()

                paint.typeface = Typeface.DEFAULT
                paint.textSize = 9f
                paint.color = Color.rgb(51, 65, 85)
                canvas.drawText(SaleBillingHelper.formatQuantity(item.quantity), marginX + 290f, currentY + 15f, paint)
                canvas.drawText(formatMoney(item.unitPrice), marginX + 350f, currentY + 15f, paint)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                canvas.drawText(formatMoney(item.subtotal), marginX + 440f, currentY + 15f, paint)

                currentY += rowHeight
            }

            paint.color = Color.rgb(203, 213, 225)
            canvas.drawLine(marginX, currentY + 4f, marginX + contentWidth, currentY + 4f, paint)
            currentY += 18f

            // 5. Discount & Total Box
            if (currentY + 75f > pageHeight - 60f) {
                startNewPage()
            }

            if (sale.discount > 0.009) {
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 9.5f
                paint.color = Color.rgb(71, 85, 105)
                canvas.drawText("Subtotal:", marginX + 290f, currentY, paint)
                canvas.drawText(formatMoney(sale.subtotalAmount), marginX + 430f, currentY, paint)
                currentY += 14f
                paint.color = Color.rgb(220, 38, 38)
                canvas.drawText("Desconto:", marginX + 290f, currentY, paint)
                canvas.drawText("-${formatMoney(sale.discount)}", marginX + 430f, currentY, paint)
                currentY += 16f
            }

            paint.color = Color.rgb(240, 249, 255)
            canvas.drawRoundRect(marginX + 265f, currentY, marginX + contentWidth, currentY + 46f, 8f, 8f, paint)
            paint.color = Color.rgb(3, 105, 161)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("VALOR TOTAL DA VENDA:", marginX + 280f, currentY + 17f, paint)
            paint.color = Color.rgb(2, 132, 199)
            paint.textSize = 17f
            canvas.drawText(formatMoney(sale.totalAmount), marginX + 280f, currentY + 37f, paint)
            currentY += 62f

            // 6. Installments schedule (if Parcelado)
            if (sale.paymentType == SalePaymentType.PARCELADO) {
                if (currentY + 50f > pageHeight - 70f) startNewPage()
                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 10f
                canvas.drawText("DETALHAMENTO DO PARCELAMENTO", marginX, currentY, paint)
                currentY += 14f

                if (sale.downPayment > 0.009) {
                    paint.typeface = Typeface.DEFAULT
                    paint.textSize = 9f
                    paint.color = if (sale.downPaymentPaid) Color.rgb(5, 150, 105) else Color.rgb(180, 83, 9)
                    canvas.drawText(
                        "• Entrada: ${formatMoney(sale.downPayment)} (${if (sale.downPaymentPaid) "Paga" else "Pendente"})",
                        marginX + 8f,
                        currentY,
                        paint
                    )
                    currentY += 14f
                }

                sale.installments.forEach { inst ->
                    if (currentY + 18f > pageHeight - 60f) startNewPage()
                    paint.typeface = Typeface.DEFAULT
                    paint.textSize = 9f
                    paint.color = if (inst.isPaid) Color.rgb(5, 150, 105) else Color.rgb(51, 65, 85)
                    val st = if (inst.isPaid) "Paga" else "Em aberto"
                    canvas.drawText(
                        "• Parcela ${inst.number}/${inst.totalInstallments} — Venc. ${shortDateFormat.format(Date(inst.dueDate))} — ${formatMoney(inst.amount)} ($st)",
                        marginX + 8f,
                        currentY,
                        paint
                    )
                    currentY += 14f
                }
                currentY += 8f
            }

            // 7. Notes
            if (sale.notes.isNotBlank()) {
                val notesLayout = StaticLayout.Builder.obtain(
                    "Observações / Garantia: ${sale.notes}",
                    0,
                    "Observações / Garantia: ${sale.notes}".length,
                    textPaint,
                    contentWidth.toInt() - 16
                ).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(1.0f, 1.15f)
                    .setIncludePad(false)
                    .build()
                val boxH = notesLayout.height + 16f
                if (currentY + boxH > pageHeight - 70f) startNewPage()
                paint.color = Color.rgb(248, 250, 252)
                canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + boxH, 6f, 6f, paint)
                canvas.save()
                canvas.translate(marginX + 8f, currentY + 8f)
                notesLayout.draw(canvas)
                canvas.restore()
                currentY += boxH + 12f
            }

            // 8. PIX Box
            if (!sale.isFullyPaid && company.pixKey.isNotBlank()) {
                if (currentY + 76f > pageHeight - 55f) startNewPage()
                paint.color = Color.rgb(248, 250, 252)
                canvas.drawRoundRect(marginX, currentY, marginX + contentWidth, currentY + 68f, 8f, 8f, paint)
                paint.color = Color.rgb(15, 23, 42)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 10f
                canvas.drawText("DADOS PARA PAGAMENTO VIA PIX", marginX + 14f, currentY + 18f, paint)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 9f
                paint.color = Color.rgb(51, 65, 85)
                canvas.drawText("Chave PIX (${company.pixKeyType}): ${company.pixKey}", marginX + 14f, currentY + 34f, paint)
                canvas.drawText("Favorecido: ${company.companyName} | Banco: ${company.bankInfo.ifBlank { "-" }}", marginX + 14f, currentY + 48f, paint)
                canvas.drawText("Comprovante: ${company.phone} / ${company.email}", marginX + 14f, currentY + 61f, paint)
            }

            drawFooter(canvas, pageNumber)
            document.finishPage(page)

            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val safeNum = sale.saleNumber.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "${sale.id}" }
            val file = File(exportDir, "Venda_$safeNum.pdf")
            FileOutputStream(file).use { out -> document.writeTo(out) }
            file
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            try {
                document.close()
            } catch (_: Exception) {}
        }
    }

    fun shareSalePdf(
        context: Context,
        sale: Sale,
        company: CompanyProfile,
        client: Client? = null
    ): Boolean {
        val pdf = generateSalePdf(context, sale, client, company) ?: return false
        ExportHelper.shareFile(context, pdf, "application/pdf", "Compartilhar Venda ${sale.saleNumber}")
        return true
    }

    fun shareSaleEmail(
        context: Context,
        sale: Sale,
        company: CompanyProfile,
        recipientEmailsOverride: List<String>? = null,
        attachSalePdf: Boolean = true,
        client: Client? = null
    ): Boolean {
        val recipients = ContractBillingHelper.parseEmailList(
            recipientEmailsOverride?.joinToString(",") ?: sale.clientEmail
        )
        val pdfFile = if (attachSalePdf) {
            generateSalePdf(context, sale, client, company)
        } else {
            null
        }
        val subject = buildSaleEmailSubject(sale, company)
        val body = buildSaleEmailBody(
            sale = sale,
            company = company,
            hasPdfAttachment = pdfFile != null
        )

        if (pdfFile != null) {
            val fileIntent = AttachmentHelper.buildFilesShareIntent(
                context = context,
                filesWithMime = listOf(pdfFile to "application/pdf"),
                subject = subject,
                bodyText = body,
                recipientEmails = recipients
            )
            if (fileIntent != null) {
                context.startActivity(Intent.createChooser(fileIntent, "Enviar Venda por E-mail"))
                return true
            }
        }

        val mailtoTarget = if (recipients.size == 1) Uri.encode(recipients.first()) else ""
        try {
            val emailIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$mailtoTarget")).apply {
                if (recipients.isNotEmpty()) {
                    putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray())
                }
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(emailIntent, "Enviar Venda por E-mail"))
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                if (recipients.isNotEmpty()) {
                    putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray())
                }
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(fallback, "Enviar Venda por E-mail"))
        }
        return true
    }
}
