package com.traderlive.orion

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.ProgressBar

/** Janela única da atualização: procura, baixa mostrando o andamento, instala e explica qualquer problema. */
@SuppressLint("ViewConstructor")
class TelaAtualizacao(private val m: MainActivity, pronta: Versao?, comecar: Boolean) : FrameLayout(m) {
    private val titulo = m.texto(tam = 24f, forte = true).apply { gravity = Gravity.CENTER }
    private val texto = m.texto(tam = 16f, cor = Cor.SUAVE).apply { gravity = Gravity.CENTER; setLineSpacing(m.dp(5).toFloat(), 1f) }
    private val barra = ProgressBar(m, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progressTintList = ColorStateList.valueOf(Cor.AZUL)
        indeterminateTintList = ColorStateList.valueOf(Cor.AZUL)
    }
    private var acao: () -> Unit = {}
    private val botao = m.botao("", principal = true) { acao() }
    private val depois = m.botao("Depois") { if (System.currentTimeMillis() > travadoAte) m.fecharTopo() }
    /** Apertar OK duas vezes sem querer não pode cancelar o download que acabou de começar. */
    private var travadoAte = 0L

    private var versao = pronta
    private var esperandoPermissao = false
    private var falhou = false
    private var pausou = false
    @Volatile private var fechada = false
    private val ouvinte: (Int, String?, Intent?) -> Unit = ::resultado

    init {
        val j = m.janela()
        j.addView(m.barraTitulo("Atualização do Órion") { m.voltar() }, lp(MATCH_PARENT, dp(44)))
        val c = coluna(m).apply { setPadding(dp(28), dp(16), dp(28), dp(24)) }
        c.addView(titulo, lp(MATCH_PARENT))
        c.addView(texto, lp(MATCH_PARENT, topo = dp(12)))
        c.addView(barra, lp(MATCH_PARENT, dp(16), topo = dp(16)))
        c.addView(botao, lp(MATCH_PARENT, dp(46), topo = dp(20)))
        c.addView(depois, lp(MATCH_PARENT, dp(46), topo = dp(8)))
        j.addView(c, lp(MATCH_PARENT))
        addView(j, LayoutParams(MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val v = pronta
        if (v == null) procurar() else if (comecar) baixar() else oferecer(v)
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); Atualizador.ouvinte = ouvinte }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        fechada = true
        if (Atualizador.ouvinte === ouvinte) Atualizador.ouvinte = null
        if (pausou) m.continuarVideo()
    }

    /** [andamento]: nulo esconde a barra, negativo gira sem porcentagem. */
    private fun mostrar(t: String, d: String, andamento: Int? = null, b: String? = null, outro: String? = null, a: () -> Unit = {}) {
        titulo.text = t
        texto.text = d
        texto.visibility = if (d.isEmpty()) View.GONE else View.VISIBLE
        barra.visibility = if (andamento == null) View.GONE else View.VISIBLE
        barra.isIndeterminate = andamento != null && andamento < 0
        if (andamento != null && andamento >= 0) barra.progress = andamento
        botao.visibility = if (b == null) View.GONE else View.VISIBLE
        botao.text = b.orEmpty()
        acao = a
        depois.visibility = if (outro == null) View.GONE else View.VISIBLE
        depois.text = outro.orEmpty()
        val foco = if (b != null) botao else depois
        foco.post { foco.requestFocus() }
    }

    private fun procurar() {
        mostrar("Procurando versão nova…", "Versão instalada: ${BuildConfig.VERSION_NAME}", -1, outro = "Fechar")
        m.fundo({ Atualizador.procurar() }, { if (!fechada) mostrar("Não consegui procurar", "$it\nConfira a internet e tente de novo.", b = "Tentar de novo", outro = "Fechar") { procurar() } }) { v ->
            m.anotarVersao(v)
            if (fechada) return@fundo
            versao = v
            if (v == null) mostrar("Você já está na última versão", "Órion ${BuildConfig.VERSION_NAME}", b = "Fechar") { m.fecharTopo() } else oferecer(v)
        }
    }

    private fun oferecer(v: Versao) = mostrar("Versão ${v.nome} disponível", "Você tem a ${BuildConfig.VERSION_NAME}.\n${v.novidades}", b = "Atualizar agora", outro = "Depois") { baixar() }

    private fun baixar() {
        val v = versao ?: return procurar()
        if (!Atualizador.podeInstalar(m)) {
            esperandoPermissao = true
            mostrar("Falta uma permissão", "Na próxima tela, ligue a opção do Órion e aperte Voltar.\nÉ só desta vez. Depois a atualização continua sozinha.", b = "Abrir a permissão", outro = "Depois") {
                if (!Atualizador.pedirPermissao(m)) mostrar("Libere nos Ajustes da TV", "Procure por “Apps desconhecidos” ou “Fontes desconhecidas”, ligue o Órion e volte aqui.", b = "Já liberei", outro = "Fechar") { baixar() }
            }
            return
        }
        esperandoPermissao = false
        // O vídeo para enquanto baixa: a internet fica toda para a atualização
        if (!pausou) { pausou = true; m.pausarVideo() }
        mostrar("Baixando a versão ${v.nome}", "Começando…", 0, outro = "Cancelar")
        travadoAte = System.currentTimeMillis() + 1_200
        m.fundo({
            val apk = Atualizador.baixar(m, v) { feito, total ->
                if (fechada) throw ErroLista("Cancelado")
                post { if (!fechada) andou(feito, total) }
            }
            if (!fechada) {
                post { if (!fechada) mostrar("Preparando a instalação…", "Não desligue a TV.", -1, outro = "Fechar") }
                if (falhou && Atualizador.instalarPelaTela(m, apk)) post { if (!fechada) confirmar(null) } else Atualizador.instalar(m, apk)
            }
        }, { if (!fechada) { falhou = false; mostrar("A atualização não terminou", "$it\nO que já baixou fica guardado.", b = "Tentar de novo", outro = "Depois") { baixar() } } }) {}
    }

    private fun andou(feito: Long, total: Long) {
        val pct = if (total > 0) (feito * 100 / total).toInt() else 0
        barra.progress = pct
        fun mb(n: Long) = String.format(java.util.Locale("pt", "BR"), "%.1f", n / 1_048_576.0)
        texto.text = if (total > 0) "$pct%  ·  ${mb(feito)} de ${mb(total)} MB" else "${mb(feito)} MB"
    }

    private fun confirmar(tela: Intent?) = mostrar("Confirme na tela do aparelho", "Escolha Atualizar ou Instalar.\nQuando terminar, abra o Órion de novo.", b = "Abrir a instalação de novo", outro = "Depois") {
        if (tela == null || runCatching { m.startActivity(tela) }.isFailure) { falhou = tela != null; baixar() }
    }

    private fun resultado(estado: Int, mensagem: String?, tela: Intent?) {
        if (fechada) return
        when (estado) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> confirmar(tela)
            PackageInstaller.STATUS_SUCCESS -> mostrar("Pronto!", "Versão nova instalada.", b = "Fechar") { m.fecharTopo() }
            PackageInstaller.STATUS_FAILURE_ABORTED -> mostrar("A instalação foi cancelada", "Nada mudou no aparelho.", b = "Tentar de novo", outro = "Depois") { baixar() }
            PackageInstaller.STATUS_FAILURE_STORAGE -> mostrar("Falta espaço no aparelho", "Apague algum app que não usa e tente de novo.", b = "Tentar de novo", outro = "Depois") { baixar() }
            else -> {
                // Na próxima tentativa usa o outro caminho, o mesmo de abrir um arquivo baixado
                falhou = true
                mostrar("O aparelho não aceitou a instalação", "Tente de novo: vou usar outro jeito de instalar." + if (mensagem.isNullOrEmpty()) "" else "\n($mensagem)", b = "Tentar de novo", outro = "Depois") { baixar() }
            }
        }
    }

    /** A pessoa voltou da tela de permissão. */
    fun voltou() { if (esperandoPermissao && Atualizador.podeInstalar(m)) baixar() }
}
