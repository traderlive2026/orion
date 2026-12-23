package com.traderlive.orion

import android.annotation.SuppressLint
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Teclado de 4 números, para controle remoto e toque. [digitou] recebe a senha e responde nulo se serviu
 * (e então cuida de fechar a janela) ou o texto do erro. [desistir]: fechou sem acertar.
 */
@SuppressLint("ViewConstructor")
class TelaSenha(private val m: MainActivity, titulo: String, frase: String, private val digitou: (String) -> String?, private val desistir: () -> Unit) : FrameLayout(m) {
    private var senha = ""
    private var serviu = false
    private val pontos = m.texto(tam = 30f).apply { gravity = Gravity.CENTER; letterSpacing = .35f }
    private val recado = m.texto(frase, 15f, Cor.SUAVE).apply { gravity = Gravity.CENTER }
    private val teclas = ArrayList<TextView>()

    init {
        val j = m.janela()
        j.addView(m.barraTitulo(titulo) { m.voltar() }, lp(MATCH_PARENT, dp(44)))
        val c = coluna(m).apply { setPadding(dp(20), dp(6), dp(20), dp(20)) }
        c.addView(recado, lp(MATCH_PARENT))
        c.addView(pontos, lp(MATCH_PARENT, dp(48), topo = dp(6)))
        for (fila in listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("Apagar", "0", "Cancelar"))) {
            val l = linha(m)
            fila.forEachIndexed { k, t ->
                val b = m.botao(t) { if (t == "Apagar") apagar() else if (t == "Cancelar") m.voltar() else numero(t) }
                b.setPadding(0, 0, 0, 0)
                teclas += b
                l.addView(b, lp(0, dp(48), 1f, esq = if (k == 0) 0 else dp(8)))
            }
            c.addView(l, lp(MATCH_PARENT, WRAP_CONTENT, topo = dp(8)))
        }
        j.addView(c, lp(MATCH_PARENT))
        addView(j, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        mostrar()
    }

    fun focar() { teclas[4].requestFocus() }

    private fun mostrar() { pontos.text = "●".repeat(senha.length) + "○".repeat(4 - senha.length) }

    private fun apagar() { senha = senha.dropLast(1); mostrar() }

    private fun numero(d: String) {
        if (serviu) return
        val espera = bloqueada - SystemClock.elapsedRealtime()
        if (espera > 0) { recado.text = "Muitas tentativas. Espere ${espera / 1000 + 1} segundos."; return }
        senha += d
        mostrar()
        if (senha.length < 4) return
        val s = senha
        senha = ""
        serviu = true
        val erro = digitou(s)
        if (erro == null) { erros = 0; return }
        serviu = false
        if (++erros % 5 == 0) bloqueada = SystemClock.elapsedRealtime() + 30_000
        recado.text = erro
        recado.setTextColor(0xFFFFB3AE.toInt())
        mostrar()
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val d = when (e.keyCode) {
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> e.keyCode - KeyEvent.KEYCODE_0
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> e.keyCode - KeyEvent.KEYCODE_NUMPAD_0
            else -> return super.dispatchKeyEvent(e)
        }
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) numero("$d")
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (!serviu) { serviu = true; desistir() }
    }

    companion object {
        // Fechar e abrir a janela não zera a contagem
        private var erros = 0
        private var bloqueada = 0L
        internal fun zerar() { erros = 0; bloqueada = 0 }
    }
}
