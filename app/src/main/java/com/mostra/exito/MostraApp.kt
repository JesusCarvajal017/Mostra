package com.mostra.exito

import android.app.Application
import com.mostra.exito.data.MostraRepository

class MostraApp : Application() {

    lateinit var repository: MostraRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = MostraRepository(this)
    }
}
