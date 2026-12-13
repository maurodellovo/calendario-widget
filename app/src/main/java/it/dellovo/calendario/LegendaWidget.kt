package it.dellovo.calendario

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast

/**
 * Striscia con la sola legenda: ogni tocco mette o toglie la spunta del calendario
 * in Android, la stessa che si vede nel menu di Google Calendar.
 */
class LegendaWidget : AppWidgetProvider() {

    companion object {
        const val AZIONE = "it.dellovo.calendario.SPUNTA"
        private val CHIP = intArrayOf(R.id.chip0, R.id.chip1, R.id.chip2, R.id.chip3, R.id.chip4, R.id.chip5)
        private val PALLINO = intArrayOf(R.id.pallino0, R.id.pallino1, R.id.pallino2, R.id.pallino3, R.id.pallino4, R.id.pallino5)
        private val NOME = intArrayOf(R.id.nome0, R.id.nome1, R.id.nome2, R.id.nome3, R.id.nome4, R.id.nome5)

        fun aggiorna(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, LegendaWidget::class.java))
            if (ids.isEmpty()) return
            val v = try { costruisci(ctx) } catch (e: Exception) {
                RemoteViews(ctx.packageName, R.layout.widget_legenda).apply {
                    setViewVisibility(R.id.avviso, View.VISIBLE); setTextViewText(R.id.avviso, e.toString())
                }
            }
            for (id in ids) mgr.updateAppWidget(id, v)
            AggiornaJob.programma(ctx)
        }

        private fun costruisci(ctx: Context): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_legenda)
            val prefs = Prefs(ctx)
            val legenda = if (Dati.permesso(ctx)) Dati.legenda(ctx) else emptyList()
            val impostazioni = PendingIntent.getActivity(ctx, 20, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

            if (legenda.isEmpty() || !Dati.permessoScrittura(ctx)) {
                v.setViewVisibility(R.id.avviso, View.VISIBLE)
                v.setTextViewText(R.id.avviso, "Tocca qui per dare i permessi e scegliere i calendari")
                v.setOnClickPendingIntent(R.id.avviso, impostazioni)
                for (c in CHIP) v.setViewVisibility(c, View.GONE)
                return v
            }
            v.setViewVisibility(R.id.avviso, View.GONE)
            for (i in CHIP.indices) {
                val cal = legenda.getOrNull(i)
                if (cal == null) { v.setViewVisibility(CHIP[i], View.GONE); continue }
                v.setViewVisibility(CHIP[i], View.VISIBLE)
                v.setImageViewResource(PALLINO[i], if (cal.visibile) R.drawable.pallino_pieno else R.drawable.pallino_vuoto)
                v.setInt(PALLINO[i], "setColorFilter", cal.colore)
                v.setTextViewText(NOME[i], prefs.etichetta(cal))
                v.setTextColor(NOME[i], if (cal.visibile) 0xFFFFFFFF.toInt() else 0x66FFFFFF)
                val tocco = Intent(ctx, LegendaWidget::class.java).setAction(AZIONE)
                    .putExtra(CalendarioWidget.EXTRA_CAL, cal.id)
                    .putExtra("visibile", cal.visibile)
                    .setData(Uri.parse("spunta://${cal.id}"))
                v.setOnClickPendingIntent(CHIP[i], PendingIntent.getBroadcast(ctx, 1000 + cal.id.toInt(), tocco,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
            return v
        }
    }

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = aggiorna(ctx)

    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == AZIONE) {
            val id = intent.getLongExtra(CalendarioWidget.EXTRA_CAL, -1)
            if (id < 0) return
            // fissa la legenda, così un calendario nascosto non ne esce
            val prefs = Prefs(ctx)
            if (!prefs.configurato) { prefs.legenda = Dati.legenda(ctx).map { it.id }; prefs.configurato = true }
            val attuale = Dati.calendari(ctx).firstOrNull { it.id == id }?.visibile ?: intent.getBooleanExtra("visibile", true)
            if (!Dati.impostaVisibile(ctx, id, !attuale)) {
                Toast.makeText(ctx, "Non riesco a cambiare la spunta di questo calendario", Toast.LENGTH_SHORT).show()
            }
            CalendarioWidget.aggiornaTutti(ctx)
            aggiorna(ctx)
        } else super.onReceive(ctx, intent)
    }
}
