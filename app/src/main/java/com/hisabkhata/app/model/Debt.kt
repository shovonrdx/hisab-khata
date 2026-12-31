package com.hisabkhata.app.model

data class Debt(
    val id: Long,
    val accountId: Long,
    val type: Type,
    val person: String,
    val amount: Double,
    val note: String,
    val timestamp: Long
) {
    enum class Type { PAYABLE, RECEIVABLE }
}
