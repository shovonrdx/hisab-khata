package com.hisabkhata.app.model

data class Account(
    val id: Long,
    val name: String,
    val isDefault: Boolean = false
)
