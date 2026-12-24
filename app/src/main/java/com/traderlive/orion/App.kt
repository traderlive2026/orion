package com.traderlive.orion

import android.app.Application

class App : Application() {
    val banco by lazy { Banco(this) }
    val ajustes by lazy { Ajustes(this) }
    val painel by lazy { Painel(this, banco, enderecoPainel) { catalogo.atualizar(it) } }
    val catalogo: Catalogo by lazy { Catalogo(banco) { painel.credencial(it) } }
    /** Aparelho virtual (testes) não se apresenta ao painel de verdade. */
    internal var enderecoPainel = if (android.os.Build.HARDWARE in setOf("ranchu", "goldfish")) "" else BuildConfig.URL_PAINEL

    @Suppress("DEPRECATION")
    override fun onTrimMemory(nivel: Int) { super.onTrimMemory(nivel); if (nivel >= TRIM_MEMORY_RUNNING_LOW) Logos.soltar() }

    override fun onCreate() {
        super.onCreate()
        Letra.iniciar(this)
        Logos.iniciar(this)
        Repetidos.lembrarEm(getSharedPreferences("resolucoes", MODE_PRIVATE))
        runCatching { if (enderecoPainel.startsWith("http")) BuscaDeLista.agendar(this) }
        // Abre o banco enquanto a tela é montada
        Thread { runCatching { banco.readableDatabase } }.start()
    }

    companion object {
        /** A tela do app está aberta. */
        @Volatile var naTela = false
        /** Chegou lista com o app fechado; a tela precisa carregar de novo. */
        @Volatile var listaNova = false
    }
}
