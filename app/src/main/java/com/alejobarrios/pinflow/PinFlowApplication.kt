package com.alejobarrios.pinflow

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.alejobarrios.pinflow.di.PinFlowContainer
import com.alejobarrios.pinflow.domain.contract.HlsCacheProvider
import com.alejobarrios.pinflow.domain.contract.PinFlowAppGraphProvider
import com.alejobarrios.pinflow.domain.contract.WallpaperConfigRepository
import com.alejobarrios.pinflow.domain.contract.WallpaperLibraryDataSource
import com.alejobarrios.pinflow.domain.model.AppLanguage

/**
 * Application entry point exposing PinFlow's manual DI graph to services and UI components.
 */
class PinFlowApplication : Application(), PinFlowAppGraphProvider {

    val container: PinFlowContainer by lazy { PinFlowContainer(this) }

    override val configRepository: WallpaperConfigRepository
        get() = container.configRepository

    override val libraryRepository: WallpaperLibraryDataSource
        get() = container.libraryRepository

    override val hlsCacheProvider: HlsCacheProvider
        get() = container.hlsCacheProvider

    override fun onCreate() {
        super.onCreate()
        if (AppCompatDelegate.getApplicationLocales().isEmpty) {
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(AppLanguage.SPANISH.tag),
            )
        }
    }
}
