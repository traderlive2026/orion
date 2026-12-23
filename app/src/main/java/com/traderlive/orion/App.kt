package com.traderlive.orion

import android.app.Application

class App : Application() {
    val banco by lazy { Banco(this) }
    val ajustes by lazy { Ajustes(this) }
    val catalogo by lazy { Catalogo(banco) }

    override fun onCreate() {
        super.onCreate()
        Letra.iniciar(this)
    }
}
