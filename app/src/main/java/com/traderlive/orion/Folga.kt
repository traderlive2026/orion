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
    fun novoCanal() { travadas = 0 }

    override fun shouldStartPlayback(p: LoadControl.Parameters): Boolean {
        // Memória cheia ou fim do arquivo: a regra original sabe liberar
        if (travadas == 0) return super.shouldStartPlayback(p)
        var precisa = exigida(travadas) * 1000L
        // Canal ao vivo não tem mais vídeo do que a distância até o "agora"
        if (p.targetLiveOffsetUs != C.TIME_UNSET) precisa = minOf(precisa, p.targetLiveOffsetUs / 2)
        return p.bufferedDurationUs / p.playbackSpeed >= precisa || memoria.totalBytesAllocated >= BYTES_BASTANTE
    }

    companion object {
        const val MINIMO = 25_000
        const val MAXIMO = 60_000
        const val INICIO = 1_500
        const val DEPOIS = 3_000
        private const val BYTES_BASTANTE = 20 * 1024 * 1024

        /** Milissegundos exigidos depois de [n] travadas: 3, 5, 7... até 12 segundos. */
        fun exigida(n: Int) = minOf(1_000 + n * 2_000, 12_000)
    }
}
