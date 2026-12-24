package com.traderlive.orion

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.SurfaceView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import java.util.concurrent.Executors

/** Toca os canais usando o decodificador do próprio aparelho (H.264, H.265, até 4K). */
@androidx.annotation.OptIn(UnstableApi::class)
class Reprodutor(ctx: Context, private val catalogo: Catalogo, private val ajustes: Ajustes, private val tela: Tela) {

    interface Tela {
        fun aviso(texto: String?)
        fun qualidade(texto: String)
        fun proporcao(largura: Int, altura: Int, pixel: Float)
        fun legenda(c: CueGroup)
        fun tocando(sim: Boolean)
        /** Falso ao trocar de canal, verdadeiro quando a primeira imagem do novo aparece. */
        fun imagem(sim: Boolean)
    }

    private val mao = Handler(Looper.getMainLooper())
    private val fundo = Executors.newSingleThreadExecutor()
    /** Total de bytes recebidos; a tela calcula a velocidade a partir dele. */
    private val recebidos = java.util.concurrent.atomic.AtomicLong()
    private val contador = object : TransferListener {
        override fun onTransferInitializing(s: DataSource, d: DataSpec, rede: Boolean) = Unit
        override fun onTransferStart(s: DataSource, d: DataSpec, rede: Boolean) = Unit
        override fun onTransferEnd(s: DataSource, d: DataSpec, rede: Boolean) = Unit
        override fun onBytesTransferred(s: DataSource, d: DataSpec, rede: Boolean, n: Int) { if (rede) recebidos.addAndGet(n.toLong()) }
    }
    private val http = OkHttpDataSource.Factory(Rede.cliente.newBuilder().readTimeout(12, java.util.concurrent.TimeUnit.SECONDS).build())
        .setTransferListener(contador)
    private val folga = Folga(reserva(ctx))

    val player: ExoPlayer = ExoPlayer.Builder(ctx)
        .setRenderersFactory(DefaultRenderersFactory(ctx).setEnableDecoderFallback(true))
        .setMediaSourceFactory(DefaultMediaSourceFactory(http).setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6)))
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setLoadControl(folga)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        .build()

    var atual: Item? = null
        private set
    private var transmissao: Transmissao? = null
    private var pedido = 0
    private var falhas = 0
    /** Qual cópia do canal está tocando: 0 é a principal, as outras são as de reserva. */
    private var copia = 0
    private fun alvo() = atual?.let { if (copia == 0) it else it.outros.getOrNull(copia - 1) ?: it }
    private fun copias() = 1 + (atual?.outros?.size ?: 0)

    /** O canal que já está tocando passa a conhecer as suas cópias. */
    fun reservas(i: Item) {
        val a = atual ?: return
        if (a.outros.isEmpty() && i.tem(a.chave)) atual = a.copy(outros = (listOf(i) + i.outros).filter { it.chave != a.chave })
    }
    private var comoHls = false
    private var naReserva = false
    private var retomarEm = 0L
    private var abriu = false
    private var semDecodificador = 0
    private var liberado = false

    /** Quantas vezes o canal atual parou para carregar, e desde quando ele está aberto. */
    var travadas = 0
        private set
    var desde = 0L
        private set

    // O que funcionou em cada servidor, para o próximo canal já abrir do jeito certo
    private val usaReserva = HashSet<Long>()
    private val usaHls = HashSet<String>()
    private val instaveis = HashSet<String>()
    private fun servidor(url: String) = url.substringAfter("://").substringBefore('/')

    init {
        aplicarQualidade()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setPreferredAudioLanguages("pt", "por", "pt-BR")
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(s: Int) {
                when (s) {
                    Player.STATE_READY -> { mao.removeCallbacks(vigia); falhas = 0; tela.aviso(null); lembrar(); abriu = true }
                    Player.STATE_BUFFERING -> {
                        // Com vídeo guardado, a pausa é do decodificador e passa sozinha: guardar mais não ajudaria
                        if (abriu && player.totalBufferedDuration < 1_000) { travadas++; folga.travou(); transmissao?.let { instaveis += servidor(it.url) } }
                        vigiar()
                    }
                    Player.STATE_ENDED -> if (aoVivo()) falhou(null) else tela.tocando(false)
                    else -> Unit
                }
            }

            override fun onRenderedFirstFrame() = tela.imagem(true)
            override fun onIsPlayingChanged(p: Boolean) = tela.tocando(p)
            override fun onPlayerError(e: PlaybackException) = falhou(e)
            override fun onCues(c: CueGroup) = tela.legenda(c)
            override fun onVideoSizeChanged(v: VideoSize) {
                if (v.width == 0) return
                tela.proporcao(v.width, v.height, v.pixelWidthHeightRatio)
                tela.qualidade(nomeQualidade(v.width, v.height))
                medir(v.width, v.height)
            }
        })
    }

    /** Guarda a maior resolução que o canal oferece, mesmo que o ajuste de qualidade esteja tocando uma menor. */
    private fun medir(largura: Int, altura: Int) {
        var w = largura
        var h = altura
        for (g in player.currentTracks.groups) if (g.type == C.TRACK_TYPE_VIDEO)
            for (n in 0 until g.length) g.getTrackFormat(n).let { if (it.width > w) w = it.width; if (it.height > h) h = it.height }
        alvo()?.let { Repetidos.medir(it, w, h) }
    }

    /** Falso depois de duas tentativas sem conseguir abrir o canal. */
    val comSinal get() = falhas < 1 + copias()

    fun bytesRecebidos() = recebidos.get()

    /** Ex.: "1920 × 1080  ·  H.265  ·  50 fps". Vazio enquanto o vídeo não abriu. */
    fun detalhes(): String {
        val f = player.videoFormat ?: return ""
        val v = player.videoSize
        val w = if (v.width > 0) v.width else f.width
        val h = if (v.height > 0) v.height else f.height
        if (w <= 0) return ""
        return listOfNotNull("$w × $h", nomeCodec(f.sampleMimeType), f.frameRate.takeIf { it > 0 }?.let { "${Math.round(it)} fps" }).joinToString("  ·  ")
    }

    fun superficie(s: SurfaceView) = player.setVideoSurfaceView(s)

    fun aoVivo() = atual?.tipo == CANAL

    /** [espera] evita abrir todos os canais do caminho quando a pessoa segura a seta. */
    fun tocar(i: Item, espera: Long = 0) {
        if (liberado) return
        atual = i
        falhas = 0
        copia = 0
        comoHls = false
        naReserva = i.fonte in usaReserva
        retomarEm = 0
        mao.removeCallbacksAndMessages(null)
        // Segurando a seta, só o primeiro passo precisa parar o vídeo
        if (player.mediaItemCount > 0) { player.stop(); player.clearMediaItems() }
        tela.qualidade("")
        tela.aviso(null)
        tela.imagem(false)
        abriu = false
        travadas = 0
        congeladas = 0
        semDecodificador = 0
        desde = System.currentTimeMillis()
        val n = ++pedido
        mao.postDelayed({ if (n == pedido) buscar(n) }, espera)
    }

    private fun buscar(n: Int) {
        val i = alvo() ?: return
        if (liberado) return
        fundo.execute {
            val r = runCatching { catalogo.transmissao(i) }
            mao.post {
                if (n != pedido) return@post
                r.onSuccess { transmissao = it; abrir() }
                    .onFailure { tentarDeNovo(Catalogo.explicar(it)) }
            }
        }
    }

    private fun abrir() {
        val t = transmissao ?: return
        val url = if (naReserva) t.reserva ?: t.url else t.url
        folga.novoCanal(travadas, servidor(url) in instaveis)
        val agente = t.cabecalhos.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: Rede.AGENTE
        http.setUserAgent(agente)
        http.setDefaultRequestProperties(t.cabecalhos.filterKeys { !it.equals("User-Agent", true) })
        val m = MediaItem.Builder().setUri(url)
        if (servidor(url) in usaHls && !Regex("\\.(ts|mp4|mkv|avi)(\\?|$)").containsMatchIn(url)) comoHls = true
        if (comoHls || ".m3u8" in url) m.setMimeType(MimeTypes.APPLICATION_M3U8)
        if (retomarEm > 0) player.setMediaItem(m.build(), retomarEm) else player.setMediaItem(m.build())
        // Canal direto (sem ser HLS): se o servidor fechar a conexão, já abre outra enquanto toca o que está guardado
        player.repeatMode = if (aoVivo() && !comoHls && ".m3u8" !in url) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        player.prepare()
        player.playWhenReady = true
        vigiar()
        mao.removeCallbacks(pulso)
        paradoDesde = SystemClock.elapsedRealtime()
        mao.postDelayed(pulso, 500)
    }

    /**
     * Imagem congelada com vídeo guardado: o decodificador do aparelho engasgou, comum em emendas de
     * propaganda. Só limpar não resolve (testado): precisa soltar o decodificador e abrir o canal de novo.
     */
    private var quadros = 0L
    private var posicao = 0L
    private var paradoDesde = 0L
    /** Quantas vezes a imagem congelou no canal atual e foi preciso destravar. */
    var congeladas = 0
        private set
    private val pulso = object : Runnable {
        override fun run() {
            val agora = SystemClock.elapsedRealtime()
            val c = player.videoDecoderCounters
            c?.ensureUpdated()
            val q = if (c == null) 0L else c.renderedOutputBufferCount.toLong() + c.droppedBufferCount + c.skippedOutputBufferCount
            val pos = player.currentPosition
            val andou = if (player.videoFormat != null) q != quadros else pos != posicao
            quadros = q
            posicao = pos
            val temVideo = player.totalBufferedDuration >= (if (player.playbackState == Player.STATE_READY) 1_000 else folga.meta())
            val deviaTocar = abriu && player.playWhenReady && player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
            if (andou || !temVideo || !deviaTocar) paradoDesde = agora
            // Carregando com vídeo de sobra nunca é normal; tocando, uma imagem parada pode ser só um canal de poucos quadros
            else if (agora - paradoDesde >= (if (player.playbackState == Player.STATE_READY) 3_000 else 1_300)) {
                congeladas++
                if (!aoVivo()) retomarEm = pos
                player.stop()
                abriu = false
                abrir()
                return
            }
            mao.postDelayed(this, 500)
        }
    }

    /**
     * Acompanha o carregamento. Internet lenta não é queda: enquanto chegar vídeo, espera e mostra o andamento.
     * Só reabre o canal se nada chegar por 15 segundos (servidor que aceita a conexão e não manda nada).
     */
    private var esperaDesde = 0L
    private var chegouEm = 0L
    private var chegaram = 0L
    private val vigia = object : Runnable {
        override fun run() {
            if (player.playbackState != Player.STATE_BUFFERING) return
            val agora = SystemClock.elapsedRealtime()
            val b = recebidos.get()
            if (b != chegaram) { chegaram = b; chegouEm = agora }
            if (agora - chegouEm > 15_000 || agora - esperaDesde > 90_000) { falhas++; falhou(null); return }
            if (abriu && agora - esperaDesde > 1_500 && player.totalBufferedDuration < folga.meta()) {
                val p = (player.totalBufferedDuration * 100 / folga.meta()).coerceIn(0, 99)
                tela.aviso("Internet lenta. Carregando… $p%")
            }
            mao.postDelayed(this, 500)
        }
    }

    private fun vigiar() {
        mao.removeCallbacks(vigia)
        esperaDesde = SystemClock.elapsedRealtime()
        chegouEm = esperaDesde
        chegaram = recebidos.get()
        mao.postDelayed(vigia, 500)
    }

    private fun falhou(e: PlaybackException?) {
        if (liberado) return
        mao.removeCallbacks(vigia)
        when (e?.errorCode) {
            PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> { player.seekToDefaultPosition(); player.prepare(); return }
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
                // Endereço sem extensão pode ser HLS
                if (!comoHls) { comoHls = true; abrir(); return }
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> {
                // Logo depois de trocar de canal, o decodificador anterior pode ainda não ter sido solto: insiste antes de desistir
                if (semDecodificador++ < 2) {
                    val n = pedido
                    player.stop()
                    mao.postDelayed({ if (n == pedido) abrir() }, 700)
                    return
                }
                // Tem outra cópia do canal (em geral uma qualidade menor): tenta ela
                if (falhas < copias() - 1) { player.stop(); tentarDeNovo("Sem sinal neste canal"); return }
                tela.aviso("Este aparelho não consegue abrir esse vídeo."); return }
        }
        if (!naReserva && transmissao?.reserva != null) { naReserva = true; abrir(); return }
        tentarDeNovo("Sem sinal neste canal")
    }

    private fun lembrar() {
        val t = transmissao ?: return
        val f = atual?.fonte ?: return
        if (naReserva) usaReserva += f else usaReserva -= f
        if (comoHls) usaHls += servidor(t.url)
    }

    private fun tentarDeNovo(motivo: String) {
        falhas++
        abriu = false
        if (!aoVivo() && falhas > 3) { tela.aviso(motivo); return }
        if (falhas > copias()) tela.aviso("$motivo\nTentando de novo…")
        // Passa para a próxima cópia do mesmo canal
        if (copias() > 1) { copia = (copia + 1) % copias(); semDecodificador = 0; naReserva = false }
        val n = pedido
        if (!aoVivo() && player.currentPosition > 0) retomarEm = player.currentPosition
        mao.postDelayed({
            if (n != pedido) return@postDelayed
            // Alterna entre o endereço principal e o reserva a cada tentativa
            naReserva = atual?.fonte in usaReserva && (falhas / copias()) % 2 == 0
            comoHls = false
            buscar(n)
        }, if (falhas == 1 || falhas < copias()) 100L else minOf(400L shl minOf(falhas, 6), 15_000L))
    }

    fun tentarJa() { if (!liberado && aoVivo()) atual?.let { tocar(it) } }

    fun parar() {
        pedido++
        mao.removeCallbacksAndMessages(null)
        player.stop()
        mao.removeCallbacksAndMessages(null)
    }

    fun retomar() { if (liberado) return; atual?.let { if (aoVivo()) tocar(it) else { player.prepare(); player.play() } } }

    fun esquecer() { parar(); atual = null }

    fun liberar() {
        if (liberado) return
        liberado = true
        parar()
        fundo.shutdown()
        player.release()
        mao.removeCallbacksAndMessages(null)
    }

    fun aplicarQualidade() {
        val q = ajustes.qualidade
        val b = player.trackSelectionParameters.buildUpon().clearVideoSizeConstraints().setForceHighestSupportedBitrate(q == 1)
        // Muito aparelho 4K informa tela de 1080p, porque só os menus são 1080p. Na opção 4K, esse limite não vale
        if (q == 1) b.clearViewportSizeConstraints() else b.setViewportSizeToPhysicalDisplaySize(true)
        if (q > 1) b.setMaxVideoSize(Int.MAX_VALUE, q)
        player.trackSelectionParameters = b.build()
    }

    // ---- áudio e legenda ----

    fun faixas(tipo: Int): List<Pair<Tracks.Group, Int>> = player.currentTracks.groups.filter { it.type == tipo }
        .flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { g to it } }

    fun escolher(tipo: Int, faixa: Pair<Tracks.Group, Int>?) {
        val b = player.trackSelectionParameters.buildUpon().clearOverridesOfType(tipo).setTrackTypeDisabled(tipo, faixa == null)
        if (faixa != null) b.setOverrideForType(TrackSelectionOverride(faixa.first.mediaTrackGroup, faixa.second))
        player.trackSelectionParameters = b.build()
    }

    companion object {
        /** Memória para guardar vídeo: menor em aparelho fraco, para o sistema não ficar sem espaço. */
        private fun reserva(c: Context): Int {
            val am = c.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            return if (am.isLowRamDevice || am.memoryClass <= 128) 24 * 1024 * 1024 else 48 * 1024 * 1024
        }

        fun nomeCodec(mime: String?) = when (mime) {
            MimeTypes.VIDEO_H264 -> "H.264"
            MimeTypes.VIDEO_H265 -> "H.265"
            MimeTypes.VIDEO_AV1 -> "AV1"
            MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
            MimeTypes.VIDEO_VP9 -> "VP9"
            MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
            else -> null
        }

        /** Bits por segundo em texto: "6,2 Mb/s" ou "480 kb/s". */
        fun velocidade(bps: Long): String =
            if (bps >= 1_000_000) String.format(java.util.Locale("pt", "BR"), "%.1f Mb/s", bps / 1_000_000.0) else "${bps / 1000} kb/s"

        fun nomeQualidade(w: Int, h: Int) = when {
            w >= 3200 || h >= 2000 -> "4K"
            w >= 1800 || h >= 1000 -> "Full HD"
            w >= 1200 || h >= 700 -> "HD"
            else -> "SD"
        }
    }
}
