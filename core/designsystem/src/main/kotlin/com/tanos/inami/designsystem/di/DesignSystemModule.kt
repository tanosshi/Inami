package com.tanos.inami.designsystem.di

import com.tanos.inami.designsystem.theme.ResolvedThemePreset
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.model.ThemePresetId
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class BuiltInPresets

@Module
@InstallIn(SingletonComponent::class)
object DesignSystemModule {

    @Provides
    @Singleton
    @BuiltInPresets
    fun provideBuiltInPresets(): Map<ThemePresetId, ResolvedThemePreset> = ThemePresets.builtIns
}
