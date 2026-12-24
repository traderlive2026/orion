package com.traderlive.orion

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
import android.widget.ScrollView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.ui.PlayerView

/** O gravador de câmeras Intelbras. Fica só neste aparelho: não vai para o painel nem para o GitHub. */
class Dvr(c: Context) {
    private val p = c.getSharedPreferences("dvr", Context.MODE_PRIVATE)
    val endereco get() = p.getString("endereco", "") ?: ""
    val porta get() = p.getInt("porta", 554)
    val usuario get() = p.getString("usuario", "") ?: ""
    val senha get() = p.getString("senha", "") ?: ""
    val cameras get() = p.getInt("cameras", 4)
    val cadastrado get() = endereco.isNotEmpty()

    fun salvar(endereco: String, porta: Int, usuario: String, senha: String, cameras: Int) =
        p.edit().putString("endereco", endereco).putInt("porta", porta).putString("usuario", usuario).putString("senha", senha).putInt("cameras", cameras).apply()

    fun apagar() = p.edit().clear().apply()

    /** [fluxo] 0 = principal (resolução máxima), 1 = extra (leve). */
    fun url(camera: Int, fluxo: Int = 0) =
        "rtsp://${Uri.encode(usuario)}:${Uri.encode(senha)}@$endereco:$porta/cam/realmonitor?channel=$camera&subtype=$fluxo"

    companion object {
        /** Aceita o que a pessoa costuma digitar: com http://, com barra no fim ou com a porta junto. */
        fun endereco(digitado: String): Pair<String, Int?> {
            val t = digitado.trim().substringAfter("://").substringBefore('/').substringAfterLast('@')
            val porta = t.substringAfterLast(':', "").toIntOrNull()
            return (if (porta != null) t.substringBeforeLast(':') else t) to porta
        }
    }
}

/** Cadastro do DVR. */
@SuppressLint("ViewConstructor")
class FormularioDvr(private val m: MainActivity, private val pronto: () -> Unit) : FrameLayout(m) {
    private val dvr = Dvr(m)
    private val endereco = m.campo("Ex.: 192.168.1.108", valor = dvr.endereco)
    private val porta = m.campo("554", valor = "${dvr.porta}")
    private val usuario = m.campo("Ex.: admin", valor = dvr.usuario)
    private val senha = m.campo("Senha do DVR", senha = true, valor = dvr.senha)
    private val cameras = m.campo("4", valor = "${dvr.cameras}")
    private val estado = m.texto(tam = 14f, cor = 0xFFFF8A80.toInt())

    init {
        val j = m.janela()
        j.addView(m.barraTitulo("DVR das câmeras"), lp(MATCH_PARENT, dp(44)))
        val c = coluna(m).apply { setPadding(dp(20), dp(4), dp(20), dp(18)) }
        fun par(r: String, v: View) { c.addView(m.texto(r, 13f, Cor.SUAVE), lp(topo = dp(9))); c.addView(v, lp(MATCH_PARENT, topo = dp(5))) }
        par("Endereço (IP) do DVR na rede", endereco)
        par("Porta RTSP", porta)
        par("Usuário do DVR", usuario)
        par("Senha do DVR", senha)
        par("Quantas câmeras", cameras)
        c.addView(m.botao("Salvar", principal = true) { salvar() }, lp(MATCH_PARENT, dp(44), topo = dp(16)))
        if (dvr.cadastrado) c.addView(m.botao("Apagar este DVR") { dvr.apagar(); m.fecharTopo() }, lp(MATCH_PARENT, dp(44), topo = dp(8)))
        c.addView(estado, lp(MATCH_PARENT, topo = dp(10)))
        j.addView(ScrollView(m).apply { addView(c); isFocusable = false }, lp(MATCH_PARENT))
        addView(j, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        post { endereco.requestFocus() }
    }

    private fun salvar() {
        val (host, portaJunto) = Dvr.endereco(endereco.text.toString())
        val p = portaJunto ?: porta.text.toString().trim().toIntOrNull()
        val n = cameras.text.toString().trim().toIntOrNull()
        estado.text = when {
            host.isEmpty() || host.any { it.isWhitespace() } -> "Falta o endereço do DVR."
            p == null || p !in 1..65535 -> "A porta costuma ser 554."
            usuario.text.isBlank() || senha.text.isEmpty() -> "Faltam o usuário e a senha."
            n == null || n !in 1..64 -> "Diga quantas câmeras são (1 a 64)."
            else -> {
                dvr.salvar(host, p, usuario.text.toString().trim(), senha.text.toString(), n)
                pronto()
                return
            }
        }
    }
}

/** Uma câmera em tela cheia. Setas (ou os botões) trocam de câmera. */
@SuppressLint("ViewConstructor")
class TelaCameras(private val m: MainActivity, primeira: Int) : FrameLayout(m) {
    private val dvr = Dvr(m)
    private var camera = primeira
    private var fluxo = 0
    private var resolucao = ""
    private val nome = m.texto(tam = 20f, forte = true)
    private val estado = m.texto(tam = 15f, cor = Cor.SUAVE)
    private var player: ExoPlayer? = ExoPlayer.Builder(m)
        // Pouco vídeo guardado, para a imagem chegar quase ao vivo
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(1_000, 3_000, 400, 800).build())
        .build()

    init {
        setBackgroundColor(Color.BLACK)
        isFocusable = true
        isFocusableInTouchMode = true
        keepScreenOn = true
        val video = PlayerView(m).apply { useController = false; isFocusable = false; player = this@TelaCameras.player }
        addView(video, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val barra = linha(m).apply { setPadding(dp(20), dp(10), dp(20), dp(14)); setBackgroundColor(0x99000000.toInt()) }
        val textos = coluna(m).apply { addView(nome, lp()); addView(estado, lp(topo = dp(2))) }
        fun seta(t: String, passo: Int) = m.botao(t) { trocar(passo) }.apply { isFocusable = false }
        barra.addView(seta("‹", -1), lp(dp(64), dp(48)))
        barra.addView(textos, lp(0, WRAP_CONTENT, 1f, esq = dp(16)))
        barra.addView(seta("›", 1), lp(dp(64), dp(48)))
        addView(barra, LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        player?.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(v: VideoSize) {
                if (v.width > 0) { resolucao = "${v.width} × ${v.height}"; mostrar() }
            }
            override fun onRenderedFirstFrame() = mostrar()
            override fun onPlayerError(e: PlaybackException) = falhou(e)
        })
        abrir()
        post { requestFocus() }
    }

    private fun mostrar(aviso: String? = null) {
        nome.text = "Câmera $camera de ${dvr.cameras}"
        estado.text = aviso ?: listOf(resolucao.ifEmpty { "Abrindo…" }, if (fluxo == 0) "" else "imagem leve").filter { it.isNotEmpty() }.joinToString("  ·  ")
    }

    private fun abrir() {
        val p = player ?: return
        resolucao = ""
        mostrar()
        p.stop()
        p.setMediaSource(RtspMediaSource.Factory().setForceUseRtpTcp(true).setTimeoutMs(8_000).createMediaSource(MediaItem.fromUri(dvr.url(camera, fluxo))))
        p.prepare()
        p.playWhenReady = true
    }

    private fun falhou(e: PlaybackException) {
        val motivo = generateSequence<Throwable>(e) { it.cause }.joinToString(" ") { it.message.orEmpty() }
        // Senha errada não se repete sozinha: o DVR bloqueia o usuário depois de várias tentativas
        if ("401" in motivo) return mostrar("O DVR recusou o usuário ou a senha. Confira em Menu → Câmeras.")
        // Se o aparelho não abre a imagem cheia, tenta a leve uma vez
        if (fluxo == 0) { fluxo = 1; abrir(); return }
        mostrar("Não abriu. Confira o endereço e se está na mesma rede do DVR. OK tenta de novo.")
    }

    private fun trocar(passo: Int) {
        camera = (camera - 1 + passo + dvr.cameras) % dvr.cameras + 1
        fluxo = 0
        abrir()
    }

    override fun onKeyDown(k: Int, e: KeyEvent): Boolean {
        when (k) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> trocar(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> trocar(1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (e.repeatCount == 0) { fluxo = 0; abrir() }
            else -> return super.onKeyDown(k, e)
        }
        return true
    }

    fun soltar() { player?.release(); player = null }
}
