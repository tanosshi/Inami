package com.tanos.inami.model

data class Genre(
    val id: Long,
    val name: String,
    val trackCount: Int = 0,
)
