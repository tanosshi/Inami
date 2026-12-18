package com.tanos.inami.data

import com.tanos.inami.model.RecapStory

interface RecapRepository {
    suspend fun years(): List<Int>

    suspend fun story(year: Int): RecapStory
}
