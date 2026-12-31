package com.hisabkhata.app.model

data class Transaction(
    val id: Long,
    val accountId: Long,
    val type: Type,
    val amount: Double,
    val note: String,
    val timestamp: Long
) {
    enum class Type { INCOME, EXPENSE }
}
