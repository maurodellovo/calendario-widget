package it.dellovo.calendario

import android.app.Application
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Salva l'ultimo errore che fa chiudere l'app, per mostrarlo nelle impostazioni alla riapertura. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val prima = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
                File(filesDir, "ultimo_errore.txt").writeText(
                    SimpleDateFormat("dd/MM HH:mm:ss", Locale.ITALY).format(Date()) + " [" + t.name + "]\n" + sw.toString().take(6000))
            } catch (_: Exception) {}
            prima?.uncaughtException(t, e)
        }
    }

    companion object {
        fun ultimoErrore(ctx: android.content.Context): String? =
            File(ctx.filesDir, "ultimo_errore.txt").takeIf { it.exists() }?.readText()
        fun cancellaErrore(ctx: android.content.Context) { File(ctx.filesDir, "ultimo_errore.txt").delete() }
    }
}
