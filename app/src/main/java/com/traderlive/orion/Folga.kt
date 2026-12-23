package com.traderlive.orion

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator

/**
 * Quanto vídeo guardar antes de tocar. Abre rápido, e a cada travada passa a guardar mais: em internet
 * fraca, é melhor uma pausa um pouco maior do que várias seguidas. Volta ao normal em outro canal.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class Folga private constructor(private val memoria: DefaultAllocator, bytes: Int) : DefaultLoadControl(
    memoria,
    MINIMO, MINIMO, MAXIMO, MAXIMO, INICIO, INICIO, DEPOIS, DEPOIS, bytes, false, false, 0, false,
) {
    constructor(bytes: Int) : this(DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE), bytes)

    @Volatile private var travadas = 0
    fun travou() { travadas++ }
    @Volatile private var instavel = false

    /** [ja]: travadas deste canal antes de reabrir. [instavel]: outro canal deste servidor já travou hoje. */
    fun novoCanal(ja: Int, instavel: Boolean) { travadas = ja; this.instavel = instavel }

    /** Milissegundos de vídeo que precisa ter para começar ou voltar a tocar. */
    fun meta(): Int = exigida(travadas, instavel)

    override fun shouldStartPlayback(p: LoadControl.Parameters): Boolean {
        var precisa = meta() * 1000L
        // Canal ao vivo não tem mais vídeo do que a distância até o "agora"
        if (p.targetLiveOffsetUs != C.TIME_UNSET) precisa = minOf(precisa, p.targetLiveOffsetUs / 2)
        return p.bufferedDurationUs / p.playbackSpeed >= precisa || memoria.totalBytesAllocated >= BYTES_BASTANTE
    }

    companion object {
        const val MINIMO = 25_000
        const val MAXIMO = 60_000
        const val INICIO = 2_000
        const val DEPOIS = 6_000
        private const val BYTES_BASTANTE = 20 * 1024 * 1024

        /**
         * Sem travar: 2 segundos (4 em servidor que já falhou). Depois da primeira travada, 6, 10 e 14.
         * Subir de uma vez dá uma pausa só; subir devagar dava várias.
         */
        fun exigida(n: Int, instavel: Boolean = false) = when {
            n > 0 -> minOf(2_000 + n * 4_000, 14_000)
            instavel -> 4_000
            else -> INICIO
        }
    }
}
