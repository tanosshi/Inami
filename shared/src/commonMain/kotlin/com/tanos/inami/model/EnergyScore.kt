package com.tanos.inami.model

data class EnergyScore(
    val localDate: String,
    val energy: Int,
    val mainstream: Int,
    val topGenres: List<String> = emptyList(),
)
