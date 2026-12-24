package com.traderlive.orion

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Cores e peças no estilo macOS (escuro). Sem desfoque real, que pesaria em TV Box fraca. */
object Cor {
    const val JANELA = 0xF2242426.toInt()
    const val LATERAL = 0xFF2E2E31.toInt()
    const val LINHA = 0x24FFFFFF
    const val CONTROLE = 0x1FFFFFFF
    const val AZUL = 0xFF0A6CDB.toInt()
    const val TEXTO = 0xFFF5F5F7.toInt()
    const val SUAVE = 0xFFB4B4BA.toInt()
    const val VERMELHO = 0xFFFF5F57.toInt()
    const val AMARELO = 0xFFFEBC2E.toInt()
    const val VERDE = 0xFF28C840.toInt()
}

object Letra {
    lateinit var normal: Typeface
    lateinit var forte: Typeface
    fun iniciar(c: Context) {
        normal = runCatching { fonte(c, R.font.inter_regular) }.getOrDefault(Typeface.DEFAULT)
        forte = runCatching { fonte(c, R.font.inter_semibold) }.getOrDefault(Typeface.DEFAULT_BOLD)
    }

    private fun fonte(c: Context, id: Int): Typeface =
        androidx.core.content.res.ResourcesCompat.getFont(c, id)!!
}

fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density + 0.5f).toInt()
fun View.dp(v: Number): Int = context.dp(v)

fun caixa(cor: Int, raio: Float, borda: Int = 0, larguraBorda: Int = 1): GradientDrawable = GradientDrawable().apply {
    setColor(cor)
    cornerRadius = raio
    if (borda != 0) setStroke(larguraBorda, borda)
}

fun View.fundoDeFoco(normal: Int, foco: Int = Cor.AZUL, raio: Int = 7) = StateListDrawable().apply {
    val r = dp(raio).toFloat()
    addState(intArrayOf(android.R.attr.state_focused), caixa(foco, r))
    addState(intArrayOf(android.R.attr.state_pressed), caixa(foco, r))
    addState(intArrayOf(), caixa(normal, r))
}

fun View.fundoFoco(normal: Int) { background = fundoDeFoco(normal) }

fun Context.texto(t: CharSequence = "", tam: Float = 15f, cor: Int = Cor.TEXTO, forte: Boolean = false) = TextView(this).apply {
    text = t
    textSize = tam
    setTextColor(cor)
    typeface = if (forte) Letra.forte else Letra.normal
    includeFontPadding = false
}

fun TextView.umaLinha() = apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

/** Nome comprido desce para a segunda linha em vez de aparecer cortado. */
fun TextView.ateDuasLinhas() = apply { isSingleLine = false; maxLines = 2; ellipsize = TextUtils.TruncateAt.END; includeFontPadding = false }

fun Context.botao(t: String, principal: Boolean = false, clique: () -> Unit) = texto(t, 15f, Cor.TEXTO, principal).apply {
    gravity = Gravity.CENTER
    setPadding(dp(16), 0, dp(16), 0)
    minHeight = dp(40)
    isFocusable = true
    isClickable = true
    // Foco sempre visível: contorno branco por cima do azul
    background = StateListDrawable().apply {
        val r = dp(7).toFloat()
        val base = if (principal) Cor.AZUL else Cor.CONTROLE
        addState(intArrayOf(android.R.attr.state_focused), caixa(Cor.AZUL, r, Color.WHITE, dp(2)))
        addState(intArrayOf(android.R.attr.state_pressed), caixa(Cor.AZUL, r))
        addState(intArrayOf(), caixa(base, r))
    }
    setOnClickListener { clique() }
}

fun coluna(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
fun linha(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

fun lp(w: Int = WRAP_CONTENT, h: Int = WRAP_CONTENT, peso: Float = 0f, topo: Int = 0, esq: Int = 0) =
    LinearLayout.LayoutParams(w, h, peso).apply { topMargin = topo; leftMargin = esq }

fun Context.campo(dica: String, senha: Boolean = false, valor: String = "") = EditText(this).apply {
    hint = dica
    setText(valor)
    textSize = 15f
    setTextColor(Cor.TEXTO)
    setHintTextColor(0xFF9A9AA0.toInt())
    setSingleLine()
    inputType = if (senha) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_URI
    typeface = Letra.normal
    imeOptions = EditorInfo.IME_ACTION_NEXT or EditorInfo.IME_FLAG_NO_EXTRACT_UI
    setPadding(dp(12), 0, dp(12), 0)
    minHeight = dp(40)
    background = StateListDrawable().apply {
        val r = dp(7).toFloat()
        addState(intArrayOf(android.R.attr.state_focused), caixa(0xFF1B1B1D.toInt(), r, Cor.AZUL, dp(2)))
        addState(intArrayOf(), caixa(0xFF1B1B1D.toInt(), r, Cor.LINHA, dp(1)))
    }
}

fun Context.barraTitulo(titulo: String) = linha(this).apply {
    setPadding(dp(18), 0, dp(18), 0)
    addView(texto(titulo, 15f, forte = true).umaLinha(), lp())
}

fun Context.janela() = coluna(this).apply {
    background = caixa(Cor.JANELA, dp(14).toFloat(), 0x33FFFFFF, dp(1))
    clipToOutline = true
    isClickable = true
    // Sem sombra: desenhar sombra por cima do vídeo pesa em TV Box fraca
}

/** Lista reciclada simples: só desenha as linhas que aparecem na tela. */
@SuppressLint("ViewConstructor")
class ListaView(c: Context) : RecyclerView(c) {
    init {
        layoutManager = LinearLayoutManager(c)
        itemAnimator = null
        setHasFixedSize(true)
        setItemViewCacheSize(10)
        recycledViewPool.setMaxRecycledViews(0, 24)
        isFocusable = false
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        clipToPadding = false
    }

    /** Altura de cada linha com o espaço dela. Informada, a lista só mostra linhas inteiras. */
    var passo = 0

    override fun onMeasure(w: Int, h: Int) {
        val cabe = if (passo > 0) MeasureSpec.getSize(h) / passo else 0
        super.onMeasure(w, if (cabe > 0) MeasureSpec.makeMeasureSpec(cabe * passo, MeasureSpec.EXACTLY) else h)
    }

    fun focar(pos: Int) {
        val lm = layoutManager as LinearLayoutManager
        val alvo = pos.coerceIn(0, ((adapter?.itemCount ?: 1) - 1).coerceAtLeast(0))
        // Já está na tela: foca na hora, sem tirar a lista do lugar
        lm.findViewByPosition(alvo)?.takeIf { it.top >= 0 && it.bottom <= height && !isLayoutRequested }?.let { it.requestFocus(); return }
        lm.scrollToPositionWithOffset(alvo, if (passo > 0) height / 3 / passo * passo else height / 3)
        post { findViewHolderForAdapterPosition(alvo)?.itemView?.requestFocus() ?: requestFocus() }
    }

    /**
     * Cima e baixo são tratados aqui. Deixando com o Android, o foco escapava da lista no fim dela e o
     * controle parecia travado. Embaixo do último volta ao primeiro.
     */
    override fun dispatchKeyEvent(e: KeyEvent?): Boolean {
        if (e == null) return false
        val sentido = when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> -1
            KeyEvent.KEYCODE_DPAD_DOWN -> 1
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> -8
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> 8
            else -> return super.dispatchKeyEvent(e)
        }
        val atual = posicaoFocada()
        val total = adapter?.itemCount ?: 0
        // No primeiro, para cima sai da lista para os botões do topo
        if (atual == NO_POSITION || total == 0 || (atual == 0 && sentido < 0)) return super.dispatchKeyEvent(e)
        if (e.action != KeyEvent.ACTION_DOWN) return true
        val alvo = if (atual == total - 1 && sentido > 0) 0 else (atual + sentido).coerceIn(0, total - 1)
        val lm = layoutManager as LinearLayoutManager
        if (lm.findViewByPosition(alvo) == null && kotlin.math.abs(alvo - atual) == 1) scrollBy(0, sentido * if (passo > 0) passo else focusedChild?.height ?: 0)
        val v = lm.findViewByPosition(alvo)
        if (v == null) { focar(alvo); return true }
        // Conta o espaço embaixo da linha, senão sobra um fiapo da vizinha no alto
        val fim = v.bottom + if (passo > 0) (v.layoutParams as MarginLayoutParams).bottomMargin else 0
        val fora = when {
            fim > height - paddingBottom -> fim - (height - paddingBottom)
            v.top < paddingTop -> v.top - paddingTop
            else -> 0
        }
        if (fora != 0) scrollBy(0, fora)
        v.requestFocus()
        return true
    }

    fun posicaoFocada(): Int = focusedChild?.let { getChildAdapterPosition(it) } ?: NO_POSITION
}

class Linhas<T>(
    private val altura: Int,
    private val criar: (Context) -> View,
    private val ligar: (View, T, Int) -> Unit,
    private val clique: (T, Int) -> Unit,
    private val longo: ((T, Int) -> Unit)? = null,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    var dados: List<T> = emptyList()
        @SuppressLint("NotifyDataSetChanged")
        set(v) { field = v; notifyDataSetChanged() }

    override fun getItemCount() = dados.size

    override fun onCreateViewHolder(p: ViewGroup, t: Int): RecyclerView.ViewHolder {
        val v = criar(p.context)
        v.layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, p.dp(altura)).apply { bottomMargin = p.dp(2) }
        val h = object : RecyclerView.ViewHolder(v) {}
        v.setOnClickListener { h.bindingAdapterPosition.let { if (it in dados.indices) clique(dados[it], it) } }
        if (longo != null) v.setOnLongClickListener {
            h.bindingAdapterPosition.let { if (it in dados.indices) longo.invoke(dados[it], it) }; true
        }
        return h
    }

    override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) = ligar(h.itemView, dados[pos], pos)
}

/** Linha padrão: texto à esquerda, detalhe à direita. */
class LinhaView(c: Context, comNumero: Boolean) : LinearLayout(c) {
    private val livre = fundoDeFoco(Color.TRANSPARENT)
    private val usada = fundoDeFoco(0x26FFFFFF)
    val logo = LogoView(c)
    val numero = c.texto(tam = 14f, cor = Cor.SUAVE)
    val nome = c.texto(tam = 16f).umaLinha()
    val detalhe = c.texto(tam = 13f, cor = Cor.SUAVE).umaLinha()

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        setPadding(dp(12), 0, dp(12), 0)
        if (comNumero) {
            addView(numero, lp(dp(50)))
            addView(logo, lp(dp(30), dp(30)).apply { rightMargin = dp(12) })
        }
        addView(nome, lp(0, peso = 1f))
        addView(detalhe, lp(esq = dp(8)))
        background = livre
        onFocusChangeListener = OnFocusChangeListener { _, f -> cores(f); aoFocar?.invoke(f) }
    }

    /** Chamado quando a linha ganha ou perde o foco. */
    var aoFocar: ((Boolean) -> Unit)? = null

    /** Destaca a linha em uso. Troca entre dois fundos prontos, sem criar nada durante a rolagem. */
    fun marcar(sim: Boolean) { val b = if (sim) usada else livre; if (background !== b) background = b }

    fun cores(foco: Boolean) {
        val s = if (foco) Color.WHITE else Cor.SUAVE
        numero.setTextColor(s)
        detalhe.setTextColor(s)
    }
}

/** Uma opção de menu: título, valor atual e o que fazer ao escolher. */
class Opcao(val titulo: String, val valor: String = "", val detalhe: String = "", val acao: () -> Unit)

/** Menu no estilo macOS, usado para tudo: 3 pontinhos, ajustes, áudio, legenda... */
class MenuView(c: Context, titulo: String?, opcoes: List<Opcao>) : FrameLayout(c) {
    private val col = coluna(c)

    init {
        val j = c.janela()
        if (titulo != null) j.addView(c.barraTitulo(titulo), lp(MATCH_PARENT, dp(44)))
        col.setPadding(dp(8), if (titulo == null) dp(8) else 0, dp(8), dp(8))
        opcoes.forEach { o ->
            val l = linha(c).apply {
                isFocusable = true
                isClickable = true
                minimumHeight = dp(46)
                setPadding(dp(12), dp(7), dp(12), dp(7))
                fundoFoco(Color.TRANSPARENT)
                setOnClickListener { o.acao() }
            }
            val t = coluna(c)
            t.addView(c.texto(o.titulo, 16f), lp())
            val d = c.texto(o.detalhe, 13f, Cor.SUAVE)
            if (o.detalhe.isNotEmpty()) t.addView(d, lp(topo = dp(4)))
            val v = c.texto(o.valor, 14f, Cor.SUAVE).umaLinha()
            l.addView(t, lp(0, peso = 1f))
            l.addView(v, lp(esq = dp(12)))
            l.setOnFocusChangeListener { _, f -> (if (f) Color.WHITE else Cor.SUAVE).let { d.setTextColor(it); v.setTextColor(it) } }
            col.addView(l, lp(MATCH_PARENT))
        }
        val rolagem = android.widget.ScrollView(c).apply { addView(col); isFocusable = false; isVerticalScrollBarEnabled = false }
        j.addView(rolagem, lp(MATCH_PARENT))
        addView(j, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    fun focar(i: Int = 0) { post { col.getChildAt(i.coerceIn(0, (col.childCount - 1).coerceAtLeast(0)))?.requestFocus() } }
    fun indiceFocado(): Int = col.focusedChild?.let { col.indexOfChild(it) } ?: 0
}
