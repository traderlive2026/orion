package com.traderlive.orion

import android.app.Application

class App : Application() {
    val banco by lazy { Banco(this) }
    val ajustes by lazy { Ajustes(this) }
    val painel by lazy { Painel(this, banco, enderecoPainel) { catalogo.atualizar(it) } }
    val catalogo: Catalogo by lazy { Catalogo(banco) { painel.credencial(it) } }
    internal var enderecoPainel = BuildConfig.URL_PAINEL

    override fun onCreate() {
        super.onCreate()
        Letra.iniciar(this)
        Logos.iniciar(this)
        // Abre o banco enquanto a tela é montada
        Thread { runCatching { banco.readableDatabase } }.start()
    }
}
