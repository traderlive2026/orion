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

    fun procurar(url: String = BuildConfig.URL_VERSAO): Versao? {
        val j = JSONObject(Rede.abrir("$url?t=${System.currentTimeMillis() / 60_000}") { it.bufferedReader().readText() })
        val v = Versao(j.getInt("codigo"), j.getString("nome"), j.getString("apk"), j.getString("sha256"), j.optString("novidades"))
        return v.takeIf { it.codigo > BuildConfig.VERSION_CODE }
    }

    fun baixar(ctx: Context, v: Versao): File {
        val f = File(ctx.cacheDir, "atualizacao.apk")
        val md = MessageDigest.getInstance("SHA-256")
        Rede.abrir(v.apk) { i ->
            f.outputStream().use { o ->
                val b = ByteArray(64 * 1024)
                while (true) {
                    val n = i.read(b)
                    if (n < 0) break
                    md.update(b, 0, n)
                    o.write(b, 0, n)
                }
            }
        }
        val soma = md.digest().joinToString("") { "%02x".format(it) }
        if (!soma.equals(v.sha256, true)) {
            f.delete()
            throw ErroLista("O arquivo da atualização veio incompleto. Tente de novo.")
        }
        return f
    }

    fun podeInstalar(ctx: Context) = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /**
     * O Android 12 ou mais novo deixa o app se atualizar sem confirmação, desde que a versão
     * atual já tenha sido instalada por ele mesmo. Por isso a primeira vez é sempre confirmada.
     */
    fun podeSozinho(ctx: Context): Boolean = Build.VERSION.SDK_INT >= 31 && podeInstalar(ctx) && runCatching {
        ctx.packageManager.getInstallSourceInfo(ctx.packageName).installingPackageName == ctx.packageName
    }.getOrDefault(false)

    /** Abre a tela do Android onde se permite que este app instale atualizações. */
    fun pedirPermissao(ctx: Context): Boolean = Build.VERSION.SDK_INT >= 26 && runCatching {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
    }.isSuccess

    /** Com [sozinha] maior que zero, é a versão instalada em silêncio: se o Android pedir confirmação, desiste. */
    fun instalar(ctx: Context, apk: File, sozinha: Int = 0) {
        val inst = ctx.packageManager.packageInstaller
        val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        p.setAppPackageName(ctx.packageName)
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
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
        when (estado) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val tela = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                ctx.startActivity(tela.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            else -> Toast.makeText(ctx, "Não foi possível instalar a atualização.", Toast.LENGTH_LONG).show()
        }
    }
}
