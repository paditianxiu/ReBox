package me.padi.rebox

import android.app.Application
import me.padi.rebox.di.appModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class ReBoxApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@ReBoxApplication)
            modules(appModule)
        }
    }
}
