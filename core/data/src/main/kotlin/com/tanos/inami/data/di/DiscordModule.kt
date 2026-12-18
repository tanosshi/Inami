package com.tanos.inami.data.di

import com.tanos.inami.data.DiscordPresenceRepository
import com.tanos.inami.data.discord.DiscordPresenceRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface DiscordModule {
    @Binds
    @Singleton
    fun bindDiscordPresenceRepository(impl: DiscordPresenceRepositoryImpl): DiscordPresenceRepository
}
