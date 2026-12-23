package com.traderlive.orion

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.StatFs
import org.json.JSONObject

/** Situação do aparelho para o painel: rede, memória e espaço. São leituras rápidas, feitas a cada 30 segundos. */
object Aparelho {
    fun medidas(c: Context, j: JSONObject) {
        val m = ActivityManager.MemoryInfo()
        (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(m)
        j.put("mem", "${gb(m.availMem)} de ${gb(m.totalMem)} GB")
        val d = StatFs(c.filesDir.path)
        j.put("disco", "${gb(d.availableBytes)} de ${gb(d.totalBytes)} GB")
        j.put("rede", rede(c))
    }

    private fun gb(b: Long) = String.format(java.util.Locale("pt", "BR"), "%.1f", b / 1e9)

    private fun rede(c: Context): String {
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val n = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Sem rede"
        return when {
            n.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Cabo"
            n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi" + sinal(n)
            n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Dados móveis"
            else -> "Outra"
        }
    }

    private fun sinal(n: NetworkCapabilities): String {
        if (Build.VERSION.SDK_INT < 29) return ""
        val dbm = n.signalStrength
        return if (dbm in -120..-1) ", sinal ${((dbm + 100) * 2).coerceIn(0, 100)}%" else ""
    }
}
