package com.example.data.model

import java.text.Collator
import java.util.Locale

data class Client(
    val id: Long = 0,
    val name: String,
    val document: String = "", // CPF or CNPJ
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val branches: List<String> = emptyList(),
    val customHourlyRate: Double? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val logoFilePath: String? = null
)

fun List<Client>.sortedAlphabetically(): List<Client> {
    if (size <= 1) return this
    val collator = Collator.getInstance(Locale("pt", "BR")).apply {
        strength = Collator.PRIMARY
    }
    return sortedWith { a, b ->
        val cmp = collator.compare(a.name.trim(), b.name.trim())
        if (cmp != 0) cmp else a.id.compareTo(b.id)
    }
}

