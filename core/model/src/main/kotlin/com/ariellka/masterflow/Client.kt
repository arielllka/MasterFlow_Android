package com.ariellka.masterflow

data class Client(
    val id: Int,
    val name: String,
    val phone: String,
    val email: String,
    val notes: String = ""
)
