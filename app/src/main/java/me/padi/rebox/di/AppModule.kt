package me.padi.rebox.di

import me.padi.rebox.feature.hex.HexEditorViewModel
import me.padi.rebox.feature.hex.SafHexFileRepository
import me.padi.rebox.feature.hex.HexFileRepository
import me.padi.rebox.feature.home.HomeViewModel
import me.padi.rebox.feature.so.LiefSoFileParser
import me.padi.rebox.feature.so.SoInspectorViewModel
import me.padi.rebox.feature.so.SoFileParser
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val appModule = module {
    single<HexFileRepository> { SafHexFileRepository(androidContext()) }
    viewModelOf(::HexEditorViewModel)
    viewModelOf(::HomeViewModel)
    single<SoFileParser> { LiefSoFileParser() }
    viewModelOf(::SoInspectorViewModel)
}
