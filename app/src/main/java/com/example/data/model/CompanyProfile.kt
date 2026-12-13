package com.example.data.model

data class CompanyProfile(
    val companyName: String = "Belotto Informática",
    val document: String = "26.998.835/0001-76",
    val phone: String = "(45) 99107-0534",
    val email: String = "luis@belottoinfo.com.br",
    val address: String = "Rua Wilmar Karvat, 319 - Vista Linda - Cascavel",
    val technicianName: String = "Luis Belotto",
    val defaultHourlyRate: Double = 120.0,
    val pixKey: String = "luis@belottoinfo.com.br",
    val pixKeyType: String = "E-mail",
    val bankInfo: String = "Nubank 0260 / Agência 0001 / Conta 44254566-2",
    val invoiceNotes: String = "Garantia legal de 90 dias sobre os serviços executados e peças instaladas.",
    val logoFilePath: String? = null,
    val website: String = "www.belottoinfo.com.br"
)
