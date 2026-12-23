package it.dellovo.calendario

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class EventiService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Fabbrica(
        applicationContext,
        intent.getIntExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, -1),
        intent.getBooleanExtra("pallini", false)
    )
}

/** Primo giorno dell'elenco del widget mese e settimana: il lunedì della settimana toccata (o di questa). */
fun inizioElenco(ctx: Context, widgetId: Int): Long =
    Prefs(ctx).settimana(widgetId).takeIf { it > 0 } ?: Dati.lunedi(System.currentTimeMillis())

private class Fabbrica(private val ctx: Context, private val widgetId: Int, private val pallini: Boolean) : RemoteViewsService.RemoteViewsFactory {
    private var eventi: List<Evento> = emptyList()
    private val ora = SimpleDateFormat("HH:mm", Locale.ITALIAN)
    private val giorno = SimpleDateFormat("EEEE d MMMM", Locale.ITALIAN)

    override fun onCreate() {}
    override fun onDataSetChanged() {
        eventi = try {
            if (pallini) {
                // dal lunedì della settimana toccata, per un mese, passati compresi (in grigio)
                Dati.eventi(ctx, inizioElenco(ctx, widgetId), 31, escludiPassati = false)
            } else Dati.eventi(ctx)
        } catch (e: Exception) { emptyList() }
    }
    override fun onDestroy() {}
    override fun getCount() = eventi.size
    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount() = 1
    override fun getItemId(position: Int) = position.toLong()
    override fun hasStableIds() = false

    override fun getViewAt(position: Int): RemoteViews {
        val v = RemoteViews(ctx.packageName, R.layout.widget_evento)
        val e = eventi.getOrNull(position) ?: return v

        // Intestazione della settimana sul primo evento di ogni settimana
        val nuovaSettimana = position == 0 || lunedi(eventi[position - 1].giorno) != lunedi(e.giorno)
        if (nuovaSettimana) {
            v.setViewVisibility(R.id.settimana, View.VISIBLE)
            v.setTextViewText(R.id.settimana, nomeSettimana(e.giorno))
            v.setViewVisibility(R.id.separatore_settimana, if (position == 0) View.GONE else View.VISIBLE)
        } else {
            v.setViewVisibility(R.id.settimana, View.GONE)
            v.setViewVisibility(R.id.separatore_settimana, View.GONE)
        }

        // Intestazione del giorno sul primo evento di ogni giornata
        val nuovoGiorno = position == 0 || eventi[position - 1].giorno != e.giorno
        if (nuovoGiorno) {
            v.setViewVisibility(R.id.giorno, View.VISIBLE)
            v.setTextViewText(R.id.giorno, nomeGiorno(e.giorno))
            // linea sottile tra i giorni; al cambio di settimana c'è già quella spessa
            v.setViewVisibility(R.id.separatore, if (nuovaSettimana) View.GONE else View.VISIBLE)
        } else {
            v.setViewVisibility(R.id.giorno, View.GONE)
            v.setViewVisibility(R.id.separatore, View.GONE)
        }

        // eventi su più giorni: stesso colore del calendario, ma più scuro
        val suPiuGiorni = !(e.primo && e.ultimo)
        v.setInt(R.id.barra, "setColorFilter", if (suPiuGiorni) scurisci(e.colore) else e.colore)
        v.setTextViewText(R.id.ora, orario(e))
        v.setTextViewText(R.id.testo, e.titolo)
        // eventi già finiti: in grigio (sempre impostato, perché le righe vengono riutilizzate)
        val passato = e.fine <= System.currentTimeMillis()
        v.setTextColor(R.id.testo, if (passato) 0x80FFFFFF.toInt() else 0xFFFFFFFF.toInt())
        v.setTextColor(R.id.ora, if (passato) 0x66FFFFFF else 0xCCFFFFFF.toInt())
        v.setInt(R.id.barra, "setImageAlpha", if (passato) 90 else 255)

        val apri = Intent()
            .setData(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.inizio)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.fine)
        v.setOnClickFillInIntent(R.id.riga, apri)
        return v
    }

    private fun orario(e: Evento): String = when {
        e.intero -> "Tutto il g."
        e.primo && e.ultimo -> ora.format(e.inizio)
        e.primo -> ora.format(e.inizio) + " →"      // continua nei giorni dopo
        else -> "→ " + ora.format(e.fine)           // ultimo giorno: mostra la fine
    }

    private fun scurisci(c: Int, f: Float = 0.55f): Int {
        val r = ((c shr 16) and 0xFF) * f
        val g = ((c shr 8) and 0xFF) * f
        val b = (c and 0xFF) * f
        return (0xFF shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
    }

    private fun calIso(t: Long) = Calendar.getInstance(Locale.ITALIAN).apply {
        firstDayOfWeek = Calendar.MONDAY; minimalDaysInFirstWeek = 4; timeInMillis = t
    }

    private fun lunedi(t: Long): Long = calIso(t).apply {
        set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
    }.timeInMillis.let { Dati.mezzanotte(it) }

    private fun nomeSettimana(t: Long): String {
        val n = calIso(t).get(Calendar.WEEK_OF_YEAR)
        val lun = calIso(lunedi(t))
        val dom = calIso(lunedi(t)).apply { add(Calendar.DAY_OF_YEAR, 6) }
        val mese = SimpleDateFormat("MMMM", Locale.ITALIAN)
        val periodo = if (lun.get(Calendar.MONTH) == dom.get(Calendar.MONTH))
            "${lun.get(Calendar.DAY_OF_MONTH)}–${dom.get(Calendar.DAY_OF_MONTH)} ${mese.format(dom.time)}"
        else
            "${lun.get(Calendar.DAY_OF_MONTH)} ${mese.format(lun.time)} – ${dom.get(Calendar.DAY_OF_MONTH)} ${mese.format(dom.time)}"
        return "Settimana $n · $periodo"
    }

    private fun nomeGiorno(t: Long): String {
        val oggi = Dati.mezzanotte(System.currentTimeMillis())
        val domani = Calendar.getInstance().apply { timeInMillis = oggi; add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
        val testo = giorno.format(t)
        return when (t) {
            oggi -> "Oggi · $testo"
            domani -> "Domani · $testo"
            else -> testo.replaceFirstChar { it.uppercase() }
        }
    }
}
