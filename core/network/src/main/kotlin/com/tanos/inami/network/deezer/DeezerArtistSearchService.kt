package com.tanos.inami.network.deezer

import com.tanos.inami.network.ArtistSearchService
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeezerArtistSearchService @Inject constructor(
    okHttpClient: OkHttpClient,
) : ArtistSearchService by SharedDeezerArtistSearchService(okHttpClient)
