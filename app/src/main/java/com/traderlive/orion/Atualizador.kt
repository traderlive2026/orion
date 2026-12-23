package com.traderlive.orion

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

data class Versao(val codigo: Int, val nome: String, val apk: String, val sha256: String, val novidades: String)

/** Procura versões novas no GitHub. O Android só aceita o APK se tiver a mesma assinatura deste. */
object Atualizador {

    internal var url = BuildConfig.URL_VERSAO

    /** Recebe o andamento da instalação enquanto a janela de atualização está aberta. */
    @Volatile var ouvinte: ((Int, String?, Intent?) -> Unit)? = null

    fun procurar(): Versao? {
        val j = JSONObject(Rede.abrir("$url?t=${System.currentTimeMillis() / 60_000}") { it.bufferedReader().readText() })
        val v = Versao(j.getInt("codigo"), j.getString("nome"), j.getString("apk"), j.getString("sha256"), j.optString("novidades"))
        return v.takeIf { it.codigo > BuildConfig.VERSION_CODE }
    }

    private fun soma(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i ->
            val b = ByteArray(64 * 1024)
            while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Baixa e confere. Se a internet cair no meio, continua de onde parou; se já estiver baixado, usa o que tem. */
    @Synchronized
    fun baixar(ctx: Context, v: Versao, andamento: (Long, Long) -> Unit = { _, _ -> }): File {
        val pasta = File(ctx.cacheDir, "atualizacao").apply { mkdirs() }
        val f = File(pasta, "orion-${v.sha256.take(12)}.apk")
        val parte = File(pasta, f.name + ".parte")
        pasta.listFiles()?.forEach { if (it != f && it != parte) it.delete() }
        if (f.exists() && soma(f).equals(v.sha256, true)) return f
        f.delete()
        var tentativa = 0
        while (true) try {
            trazer(v.apk, parte, andamento)
            if (soma(parte).equals(v.sha256, true)) { parte.renameTo(f); return f }
            parte.delete()
            throw java.io.IOException("O arquivo veio incompleto.")
        } catch (e: java.io.IOException) {
            if (++tentativa >= 5) throw ErroLista(if (pasta.usableSpace < 8_000_000) "Falta espaço no aparelho." else "A internet falhou durante o download.")
            Thread.sleep(1_000L * tentativa)
        }
    }

    private fun trazer(url: String, parte: File, andamento: (Long, Long) -> Unit) {
        val tem = parte.length()
        val pedido = okhttp3.Request.Builder().url(url).header("User-Agent", Rede.AGENTE)
        if (tem > 0) pedido.header("Range", "bytes=$tem-")
        Rede.cliente.newCall(pedido.build()).execute().use { r ->
            // O pedaço guardado já era o arquivo inteiro
            if (r.code == 416) return
            if (!r.isSuccessful) throw java.io.IOException("Servidor respondeu ${r.code}")
            val continua = r.code == 206
            var feito = if (continua) tem else 0L
            val total = r.body.contentLength().let { if (it < 0) -1 else it + feito }
            var avisado = -1_000L
            r.body.byteStream().use { i ->
                java.io.FileOutputStream(parte, continua).use { o ->
                    val b = ByteArray(64 * 1024)
                    while (true) {
                        val n = i.read(b)
                        if (n < 0) break
                        o.write(b, 0, n)
                        feito += n
                        val agora = android.os.SystemClock.elapsedRealtime()
                        if (agora - avisado > 200) { avisado = agora; andamento(feito, total) }
                    }
                }
            }
            if (total > 0 && feito < total) throw java.io.IOException("Conexão interrompida")
        }
    }

    /** Outro caminho, para aparelho que recusa o primeiro: a tela comum de abrir um APK. */
    fun instalarPelaTela(ctx: Context, apk: File): Boolean = Build.VERSION.SDK_INT >= 24 && runCatching {
        val u = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.arquivos", apk)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    fun podeInstalar(ctx: Context) = if (Build.VERSION.SDK_INT >= 26) ctx.packageManager.canRequestPackageInstalls()
    else @Suppress("DEPRECATION") (runCatching { Settings.Secure.getInt(ctx.contentResolver, Settings.Secure.INSTALL_NON_MARKET_APPS) }.getOrDefault(1) == 1)

    /**
     * O Android 12 ou mais novo deixa o app se atualizar sem confirmação, desde que a versão
     * atual já tenha sido instalada por ele mesmo. Por isso a primeira vez é sempre confirmada.
     */
    fun podeSozinho(ctx: Context): Boolean = Build.VERSION.SDK_INT >= 31 && podeInstalar(ctx) && runCatching {
        ctx.packageManager.getInstallSourceInfo(ctx.packageName).installingPackageName == ctx.packageName
    }.getOrDefault(false)

    /** Abre a tela do Android onde se permite que este app instale atualizações. */
    fun pedirPermissao(ctx: Context): Boolean = runCatching {
        ctx.startActivity(if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")) else Intent(Settings.ACTION_SECURITY_SETTINGS))
    }.isSuccess

    /** Com [sozinha] maior que zero, é a versão instalada em silêncio: se o Android pedir confirmação, desiste. */
    fun instalar(ctx: Context, apk: File, sozinha: Int = 0) {
        val inst = ctx.packageManager.packageInstaller
        val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        p.setAppPackageName(ctx.packageName)
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        // Tentativas antigas que ficaram pela metade ocupam espaço e podem atrapalhar
        inst.mySessions.forEach { runCatching { inst.abandonSession(it.sessionId) } }
        val id = inst.createSession(p)
        inst.openSession(id).use { s ->
            s.openWrite("app", 0, apk.length()).use { o ->
                apk.inputStream().use { it.copyTo(o) }
                s.fsync(o)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(ctx, id, Intent(ctx, InstalacaoReceiver::class.java).putExtra("sozinha", sozinha), flags).intentSender)
        }
    }
}

class InstalacaoReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val estado = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val sozinha = i.getIntExtra("sozinha", 0)
        if (sozinha > 0) {
            // Nunca mostra nada na tela: a atualização continua disponível no menu
            if (estado != PackageInstaller.STATUS_SUCCESS) {
                Ajustes(ctx).versaoRecusada = sozinha
                runCatching { ctx.packageManager.packageInstaller.abandonSession(i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, 0)) }
            }
            return
        }
        val ouvinte = Atualizador.ouvinte
        when (estado) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val tela = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                tela.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { ctx.startActivity(tela) }
                ouvinte?.invoke(estado, null, tela)
            }
            else -> if (ouvinte != null) ouvinte(estado, i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), null)
            else if (estado != PackageInstaller.STATUS_SUCCESS && estado != PackageInstaller.STATUS_FAILURE_ABORTED)
                Toast.makeText(ctx, "Não foi possível instalar a atualização.", Toast.LENGTH_LONG).show()
        }
    }
}
