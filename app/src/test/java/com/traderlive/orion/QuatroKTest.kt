package com.traderlive.orion

import androidx.media3.common.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class QuatroKTest {
    @Test fun opcao4kNaoLimitaPelaTela() {
        val app = RuntimeEnvironment.getApplication() as App
        val tela = object : Reprodutor.Tela {
            override fun aviso(texto: String?) = Unit
            override fun qualidade(texto: String) = Unit
            override fun proporcao(largura: Int, altura: Int, pixel: Float) = Unit
            override fun legenda(c: androidx.media3.common.text.CueGroup) = Unit
            override fun tocando(sim: Boolean) = Unit
            override fun imagem(sim: Boolean) = Unit
        }
        val r = Reprodutor(app, app.catalogo, app.ajustes, tela)
        fun ver(q: Int) = r.run { app.ajustes.qualidade = q; aplicarQualidade(); player.trackSelectionParameters }
        ver(1).let { assertEquals(Int.MAX_VALUE, it.viewportWidth); assertFalse(it.isViewportSizeLimitedByPhysicalDisplaySize); assertTrue(it.forceHighestSupportedBitrate); assertEquals(Int.MAX_VALUE, it.maxVideoHeight) }
        ver(1080).let { assertTrue(it.isViewportSizeLimitedByPhysicalDisplaySize); assertFalse(it.forceHighestSupportedBitrate); assertEquals(1080, it.maxVideoHeight) }
        ver(0).let { assertTrue(it.isViewportSizeLimitedByPhysicalDisplaySize); assertFalse(it.forceHighestSupportedBitrate); assertEquals(Int.MAX_VALUE, it.maxVideoHeight) }
        r.liberar()
    }
}
