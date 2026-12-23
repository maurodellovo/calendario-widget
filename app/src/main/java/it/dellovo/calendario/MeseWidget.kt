package it.dellovo.calendario

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.view.View
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Mese intero con gli eventi (prova A). */
class MeseWidget : BaseMese(false) {
    companion object { fun aggiorna(ctx: Context) = MeseComune.aggiorna(ctx, MeseWidget::class.java, false) }
}

/** Mese a pallini + agenda della settimana toccata (prova C). */
class PalliniWidget : BaseMese(true) {
    companion object { fun aggiorna(ctx: Context) = MeseComune.aggiorna(ctx, PalliniWidget::class.java, true) }
}

open class BaseMese(private val pallini: Boolean) : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) =
        MeseComune.aggiorna(ctx, javaClass, pallini)

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, opz: android.os.Bundle?) =
        MeseComune.aggiorna(ctx, javaClass, pallini)

    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
        val prefs = Prefs(ctx)
        when (intent.action) {
            MeseComune.AZ_MESE -> {
                val delta = intent.getIntExtra("delta", 0)
                prefs.setScartoMese(id, if (delta == 0) 0 else prefs.scartoMese(id) + delta)
                prefs.setSettimana(id, 0L)
                MeseComune.aggiorna(ctx, javaClass, pallini)
            }
            MeseComune.AZ_SETT -> {
                prefs.setSettimana(id, intent.getLongExtra("lunedi", 0L))
                MeseComune.aggiorna(ctx, javaClass, pallini)
            }
            else -> super.onReceive(ctx, intent)
        }
    }
}

object MeseComune {
    const val AZ_MESE = "it.dellovo.calendario.MESE"
    const val AZ_SETT = "it.dellovo.calendario.SETT"
    private val FLAG = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    private val RIGHE = intArrayOf(R.id.r0, R.id.r1, R.id.r2, R.id.r3, R.id.r4, R.id.r5)
    private val CELLE = IntArray(42) { i ->
        intArrayOf(R.id.c0, R.id.c1, R.id.c2, R.id.c3, R.id.c4, R.id.c5, R.id.c6, R.id.c7, R.id.c8, R.id.c9,
            R.id.c10, R.id.c11, R.id.c12, R.id.c13, R.id.c14, R.id.c15, R.id.c16, R.id.c17, R.id.c18, R.id.c19,
            R.id.c20, R.id.c21, R.id.c22, R.id.c23, R.id.c24, R.id.c25, R.id.c26, R.id.c27, R.id.c28, R.id.c29,
            R.id.c30, R.id.c31, R.id.c32, R.id.c33, R.id.c34, R.id.c35, R.id.c36, R.id.c37, R.id.c38, R.id.c39,
            R.id.c40, R.id.c41)[i]
    }

    fun aggiorna(ctx: Context, classe: Class<*>, pallini: Boolean) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val ids = mgr.getAppWidgetIds(ComponentName(ctx, classe))
        if (ids.isEmpty()) return
        val layout = if (pallini) R.layout.widget_pallini else R.layout.widget_mese
        for (id in ids) {
            val v = try { costruisci(ctx, mgr, id, classe, pallini) } catch (e: Exception) {
                RemoteViews(ctx.packageName, layout).apply { setTextViewText(R.id.titolo, "Errore: $e") }
            }
            mgr.updateAppWidget(id, v)
            if (pallini) mgr.notifyAppWidgetViewDataChanged(id, R.id.lista)
        }
        AggiornaJob.programma(ctx)
        CalendarioWidget.programmaMezzanotte(ctx)
    }

    private fun costruisci(ctx: Context, mgr: AppWidgetManager, id: Int, classe: Class<*>, pallini: Boolean): RemoteViews {
        val v = RemoteViews(ctx.packageName, if (pallini) R.layout.widget_pallini else R.layout.widget_mese)
        val prefs = Prefs(ctx)
        val dens = ctx.resources.displayMetrics.density

        // Mese mostrato
        val primo = Calendar.getInstance().apply {
            timeInMillis = Dati.mezzanotte(System.currentTimeMillis())
            set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, prefs.scartoMese(id))
        }.timeInMillis
        val titolo = SimpleDateFormat("MMMM yyyy", Locale.ITALIAN).format(primo).replaceFirstChar { it.uppercase() }
        v.setTextViewText(R.id.titolo, titolo)

        fun broadcast(azione: String, codice: Int, extra: Intent.() -> Unit): PendingIntent {
            val i = Intent(ctx, classe).setAction(azione).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .setData(Uri.parse("w://$id/$azione/$codice"))
            i.extra()
            return PendingIntent.getBroadcast(ctx, id * 100 + codice, i, FLAG)
        }
        v.setOnClickPendingIntent(R.id.prec, broadcast(AZ_MESE, 1) { putExtra("delta", -1) })
        v.setOnClickPendingIntent(R.id.succ, broadcast(AZ_MESE, 2) { putExtra("delta", 1) })
        v.setOnClickPendingIntent(R.id.titolo, broadcast(AZ_MESE, 3) { putExtra("delta", 0) })
        v.setOnClickPendingIntent(R.id.impostazioni,
            PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java), FLAG))

        val legenda = CalendarioWidget.riempiLegenda(ctx, v)
        CalendarioWidget.nuovoEvento(ctx, v)

        // Dimensioni dell'immagine della griglia
        val opz = mgr.getAppWidgetOptions(id)
        // Android 12+: misure esatte del widget; in verticale è quella più alta
        @Suppress("DEPRECATION")
        val misura = if (android.os.Build.VERSION.SDK_INT >= 31)
            opz.getParcelableArrayList<android.util.SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)?.maxByOrNull { it.height }
        else null
        val wDp = misura?.width?.toInt()
            ?: opz.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 320
        val hDp = misura?.height?.toInt()
            ?: opz.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 420
        val testaDp = 20 + 32 + (if (legenda.isEmpty()) 0 else 44) + (if (legenda.size > 6) 38 else 0) + 18
        val grigliaWDp = (wDp - 20).coerceAtLeast(150)
        val grigliaHDp = if (pallini) 260 else (hDp - testaDp).coerceAtLeast(150)
        // limite di memoria delle immagini nei widget: non oltre ~1100 px di lato
        val scala = minOf(dens, 1100f / grigliaWDp, 1600f / grigliaHDp)
        val bw = (grigliaWDp * scala).toInt(); val bh = (grigliaHDp * scala).toInt()

        val sett = Disegno.settimane(primo)
        val istanze = Dati.istanze(ctx, sett.first(), Dati.piuGiorni(sett.last(), 7))

        // Settimana scelta (solo pallini): quella salvata, se è in questo mese; se no quella di oggi o la prima
        var scelta = prefs.settimana(id)
        if (pallini) {
            if (scelta !in sett) {
                val oggiLun = Dati.lunedi(System.currentTimeMillis())
                scelta = if (oggiLun in sett) oggiLun else sett.first()
                prefs.setSettimana(id, scelta)
            }
        }

        val bmp = if (pallini)
            Disegno.pallini(bw, bh, scala, primo, istanze, Dati.espandi(ctx, legenda.map { it.id }), scelta)
        else
            Disegno.mese(bw, bh, scala, primo, istanze)
        v.setImageViewBitmap(R.id.griglia, bmp)

        // Zone toccabili sopra l'immagine
        for (r in RIGHE.indices) v.setViewVisibility(RIGHE[r], if (r < sett.size) View.VISIBLE else View.GONE)
        for ((r, lun) in sett.withIndex()) {
            if (pallini) {
                v.setOnClickPendingIntent(RIGHE[r], broadcast(AZ_SETT, 10 + r) { putExtra("lunedi", lun) })
            } else for (c in 0 until 7) {
                val giorno = Dati.piuGiorni(lun, c) + 9 * 3_600_000L
                val apri = Intent(Intent.ACTION_VIEW).setData(
                    CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(giorno.toString()).build())
                v.setOnClickPendingIntent(CELLE[r * 7 + c], PendingIntent.getActivity(ctx, id * 100 + 20 + r * 7 + c, apri, FLAG))
            }
        }

        if (pallini) {
            val servizio = Intent(ctx, EventiService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra("pallini", true)
            servizio.data = Uri.parse(servizio.toUri(Intent.URI_INTENT_SCHEME))
            @Suppress("DEPRECATION")
            v.setRemoteAdapter(R.id.lista, servizio)
            v.setEmptyView(R.id.lista, R.id.vuoto)
            v.setTextViewText(R.id.vuoto, when {
                !Dati.permesso(ctx) -> "Tocca ⚙ per dare il permesso di leggere il calendario"
                legenda.isEmpty() -> "Tocca ⚙ per scegliere i calendari"
                else -> "Nessun evento nei 31 giorni da qui"
            })
            // l'elenco parte dal lunedì della settimana toccata; se c'è oggi, si apre già sul primo evento non finito
            val elenco = try { Dati.eventi(ctx, inizioElenco(ctx, id), 31, escludiPassati = false) } catch (e: Exception) { emptyList() }
            val adesso = System.currentTimeMillis()
            val primoFuturo = elenco.indexOfFirst { it.fine > adesso }
            v.setScrollPosition(R.id.lista, if (primoFuturo > 0) primoFuturo else 0)
            v.setPendingIntentTemplate(R.id.lista, PendingIntent.getActivity(ctx, 3,
                Intent(ctx, ApriEvento::class.java), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        return v
    }
}
