package com.example.data.model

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
    val createdAt: Long = System.currentTimeMillis()
)
