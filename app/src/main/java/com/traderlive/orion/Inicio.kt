package com.traderlive.orion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings

/** Abrir o app sozinho quando a TV liga. */
object Inicio {
    /** Do Android 10 em diante, só abre sozinho o app que pode aparecer sobre os outros. */
    fun liberado(c: Context) = Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(c)

    /** Leva à tela do Android que libera. A Fire TV não tem essa tela. */
    fun pedir(c: Context): Boolean = !fireTv(c) && runCatching {
        c.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}")))
    }.isSuccess

    fun fireTv(c: Context) = Build.MANUFACTURER.equals("Amazon", true) || c.packageManager.hasSystemFeature("amazon.hardware.fire_tv")

    /** Deixa o vigia ligado ou desligado, conforme o ajuste. */
    fun arrumar(c: Context) {
        val i = Intent(c, VigiaDaTv::class.java)
        runCatching {
            if (!Ajustes(c).abrirAoLigar) c.stopService(i)
            else if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
        }
    }

    fun abrir(c: Context) {
        if (App.naTela || !Ajustes(c).abrirAoLigar) return
        runCatching { c.startActivity(Intent(c, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/** O aparelho terminou de ligar, ou o app acabou de ser atualizado. */
class InicioReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (!Ajustes(c).abrirAoLigar) return
        Inicio.arrumar(c)
        if (i.action == Intent.ACTION_BOOT_COMPLETED) Inicio.abrir(c)
    }
}

/**
 * Quase toda TV não desliga de verdade, só dorme. O aviso de que a tela acendeu só chega a quem está
 * funcionando, por isso este serviço, que não faz mais nada, fica ligado enquanto a opção estiver ligada.
 */
class VigiaDaTv : Service() {
    private val mao = Handler(Looper.getMainLooper())
    private val acendeu = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            mao.removeCallbacksAndMessages(null)
            // Espera a tela inicial da TV aparecer, senão ela cobriria o app
            if (i.action == Intent.ACTION_SCREEN_ON) mao.postDelayed({ Inicio.abrir(this@VigiaDaTv) }, 1_500)
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(acendeu, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
        val b = if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CANAL_AVISO, "Abrir ao ligar a TV", NotificationManager.IMPORTANCE_MIN))
            Notification.Builder(this, CANAL_AVISO)
        } else @Suppress("DEPRECATION") Notification.Builder(this).setPriority(Notification.PRIORITY_MIN)
        val n = b.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("Órion pronto para abrir com a TV").build()
        runCatching { if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n) }
            .onFailure { stopSelf() }
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int) = START_STICKY
    override fun onDestroy() { unregisterReceiver(acendeu); mao.removeCallbacksAndMessages(null); super.onDestroy() }
    override fun onBind(i: Intent?): IBinder? = null

    private companion object { const val CANAL_AVISO = "inicio" }
}

/** Com o app fechado, vê de tempos em tempos se chegou lista nova do painel, para ela já estar pronta ao abrir. */
class BuscaDeLista : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        val app = application as App
        if (App.naTela || !app.painel.disponivel) return false
        Thread {
            runCatching { app.painel.sincronizar(fundo = true).fonte }.getOrNull()?.let { app.ajustes.fonte = it; App.listaNova = true }
            jobFinished(p, false)
        }.start()
        return true
    }

    override fun onStopJob(p: JobParameters) = false

    companion object {
        fun agendar(c: Context) {
            val s = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (s.allPendingJobs.any { it.id == 1 }) return
            s.schedule(
                JobInfo.Builder(1, ComponentName(c, BuscaDeLista::class.java)).setPeriodic(15 * 60_000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build(),
            )
        }
    }
}
