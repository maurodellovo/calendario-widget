package it.dellovo.calendario

import android.app.AlarmManager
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

class CalendarioWidget : AppWidgetProvider() {

    companion object {
        const val AZIONE_INVERTI = "it.dellovo.calendario.INVERTI"
        const val AZIONE_AGGIORNA = "it.dellovo.calendario.AGGIORNA"
        const val EXTRA_CAL = "cal"

        val CHIP = intArrayOf(R.id.chip0, R.id.chip1, R.id.chip2, R.id.chip3, R.id.chip4, R.id.chip5,
            R.id.chip6, R.id.chip7, R.id.chip8, R.id.chip9, R.id.chip10, R.id.chip11)
        val PALLINO = intArrayOf(R.id.pallino0, R.id.pallino1, R.id.pallino2, R.id.pallino3, R.id.pallino4, R.id.pallino5,
            R.id.pallino6, R.id.pallino7, R.id.pallino8, R.id.pallino9, R.id.pallino10, R.id.pallino11)
        val NOME = intArrayOf(R.id.nome0, R.id.nome1, R.id.nome2, R.id.nome3, R.id.nome4, R.id.nome5,
            R.id.nome6, R.id.nome7, R.id.nome8, R.id.nome9, R.id.nome10, R.id.nome11)

        /** Ridisegna tutti i widget: legenda subito, elenco eventi ricaricato. */
        fun aggiornaTutti(ctx: Context) {
            MeseWidget.aggiorna(ctx)
            PalliniWidget.aggiorna(ctx)
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, CalendarioWidget::class.java))
            if (ids.isEmpty()) return
            for (id in ids) {
                val v = try { costruisci(ctx, id) } catch (e: Exception) {
                    RemoteViews(ctx.packageName, R.layout.widget).apply {
                        setTextViewText(R.id.titolo, "Errore")
                        setTextViewText(R.id.vuoto, e.toString())
                        setViewVisibility(R.id.lista, View.GONE)
                    }
                }
                mgr.updateAppWidget(id, v)
            }
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.lista)
            AggiornaJob.programma(ctx)
            programmaMezzanotte(ctx)
        }

        /** Il pulsante + apre l'app Calendario sulla creazione di un nuovo evento. */
        fun nuovoEvento(ctx: Context, v: RemoteViews) {
            val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
            v.setOnClickPendingIntent(R.id.nuovo,
                PendingIntent.getActivity(ctx, 4, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }

        /** Riempie la legenda (chip0..5 sulla prima riga, chip6..11 sulla seconda); il tocco spegne/accende il calendario. */
        fun riempiLegenda(ctx: Context, v: RemoteViews): List<Cal> {
        val prefs = Prefs(ctx)
        val legenda = Dati.legenda(ctx)
        val spenti = prefs.spenti
        for (i in CHIP.indices) {
            val cal = legenda.getOrNull(i)
            if (cal == null) { v.setViewVisibility(CHIP[i], View.GONE); continue }
            val acceso = cal.id !in spenti
            v.setViewVisibility(CHIP[i], View.VISIBLE)
            v.setImageViewResource(PALLINO[i], if (acceso) R.drawable.pallino_pieno else R.drawable.pallino_vuoto)
            v.setInt(PALLINO[i], "setColorFilter", cal.colore)
            v.setTextViewText(NOME[i], prefs.etichetta(cal))
            v.setTextColor(NOME[i], if (acceso) 0xFFFFFFFF.toInt() else 0x66FFFFFF)
            val inverti = Intent(ctx, CalendarioWidget::class.java)
                .setAction(AZIONE_INVERTI)
                .putExtra(EXTRA_CAL, cal.id)
                .setData(Uri.parse("cal://${cal.id}"))   // rende unico il PendingIntent
            v.setOnClickPendingIntent(CHIP[i],
                PendingIntent.getBroadcast(ctx, (cal.id and 0x7FFFFFFF).toInt(), inverti,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        v.setViewVisibility(R.id.legenda, if (legenda.isEmpty()) View.GONE else View.VISIBLE)
        v.setViewVisibility(R.id.legenda2, if (legenda.size > 6) View.VISIBLE else View.GONE)
        return legenda
        }

        private fun costruisci(ctx: Context, widgetId: Int): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget)
            val prefs = Prefs(ctx)

            // Intestazione: data di oggi, tocco = apre il calendario
            val oggi = SimpleDateFormat("EEEE d MMMM", Locale.ITALIAN).format(System.currentTimeMillis())
                .replaceFirstChar { it.uppercase() }
            v.setTextViewText(R.id.titolo, oggi)
            val apriCal = Intent(Intent.ACTION_VIEW).setData(
                CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
                    .appendPath(System.currentTimeMillis().toString()).build()
            )
            v.setOnClickPendingIntent(R.id.titolo,
                PendingIntent.getActivity(ctx, 1, apriCal, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            v.setOnClickPendingIntent(R.id.impostazioni,
                PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))

            val legenda = riempiLegenda(ctx, v)
            nuovoEvento(ctx, v)
            val spenti = prefs.spenti

            // Elenco eventi
            val servizio = Intent(ctx, EventiService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            servizio.data = Uri.parse(servizio.toUri(Intent.URI_INTENT_SCHEME))
            @Suppress("DEPRECATION")
            v.setRemoteAdapter(R.id.lista, servizio)
            v.setEmptyView(R.id.lista, R.id.vuoto)
            v.setTextViewText(R.id.vuoto, when {
                !Dati.permesso(ctx) -> "Tocca ⚙ per dare il permesso di leggere il calendario"
                legenda.isEmpty() -> "Tocca ⚙ per scegliere i calendari"
                legenda.all { it.id in spenti } -> "Tutti i calendari sono spenti"
                else -> "Nessun evento nei prossimi ${prefs.giorni} giorni"
            })
            // Android 14 vieta i PendingIntent modificabili "impliciti": passa da una nostra activity
            val apriEvento = Intent(ctx, ApriEvento::class.java)
            v.setPendingIntentTemplate(R.id.lista,
                PendingIntent.getActivity(ctx, 3, apriEvento, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            return v
        }

        /** Un aggiornamento poco dopo mezzanotte, perché "oggi" cambi giorno. */
        fun programmaMezzanotte(ctx: Context) {
            val am = ctx.getSystemService(AlarmManager::class.java) ?: return
            val domani = Calendar.getInstance().apply {
                timeInMillis = Dati.mezzanotte(System.currentTimeMillis())
                add(Calendar.DAY_OF_YEAR, 1); add(Calendar.MINUTE, 1)
            }.timeInMillis
            val pi = PendingIntent.getBroadcast(ctx, 9,
                Intent(ctx, CalendarioWidget::class.java).setAction(AZIONE_AGGIORNA),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            am.set(AlarmManager.RTC, domani, pi)
        }
    }

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = aggiornaTutti(ctx)

    override fun onEnabled(ctx: Context) = aggiornaTutti(ctx)

    override fun onDisabled(ctx: Context) = AggiornaJob.annulla(ctx)

    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            AZIONE_INVERTI -> {
                val id = intent.getLongExtra(EXTRA_CAL, Long.MIN_VALUE)
                if (id >= 0 || id == Dati.RACCOLTA_ID) Prefs(ctx).inverti(id)
                aggiornaTutti(ctx)
            }
            AZIONE_AGGIORNA,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_LOCALE_CHANGED -> aggiornaTutti(ctx)
            else -> super.onReceive(ctx, intent)
        }
    }
}
