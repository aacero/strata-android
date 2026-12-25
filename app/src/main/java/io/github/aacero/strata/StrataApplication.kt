package io.github.aacero.strata

import android.app.Application
import io.github.aacero.strata.data.config.ServerRepository

class StrataApplication : Application() {
    lateinit var repository: ServerRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = ServerRepository(this)
    }
}
