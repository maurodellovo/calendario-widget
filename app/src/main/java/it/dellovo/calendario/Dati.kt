package it.dellovo.calendario

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import java.util.Calendar
import java.util.TimeZone

data class Cal(val id: Long, val nome: String, val account: String, val colore: Int, val visibile: Boolean)

data class Evento(
    val id: Long,
    val inizio: Long,       // ms, ora locale per gli eventi a orario
    val fine: Long,
    val titolo: String,
    val tuttoIlGiorno: Boolean,
    val calId: Long,
    val colore: Int,
    val giorno: Long,       // mezzanotte locale del giorno in cui mostrarlo
    val primo: Boolean = true,   // per gli eventi su più giorni: è il giorno di inizio?
    val ultimo: Boolean = true   // è il giorno di fine?
) {
    /** In questo giorno occupa tutta la giornata (tutto il giorno, o giorno intermedio). */
    val intero get() = tuttoIlGiorno || (!primo && !ultimo)
}

data class Istanza(
    val id: Long, val inizio: Long, val fine: Long, val titolo: String, val tuttoIlGiorno: Boolean,
    val calId: Long, val colore: Int, val primoGiorno: Long, val ultimoGiorno: Long
) {
    val giorni get() = ((ultimoGiorno - primoGiorno + 43_200_000L) / 86_400_000L).toInt() + 1
}

/** Preferenze: quali calendari stanno nella legenda, quali sono spenti, etichette e giorni. */
class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE)

    var configurato: Boolean
        get() = p.getBoolean("configurato", false)
        set(v) = p.edit().putBoolean("configurato", v).apply()

    /** Calendari nella legenda, nell'ordine scelto. */
    var legenda: List<Long>
        get() = p.getString("legenda", "")!!.split(",").mapNotNull { it.toLongOrNull() }
        set(v) = p.edit().putString("legenda", v.joinToString(",")).apply()

    var spenti: Set<Long>
        get() = p.getString("spenti", "")!!.split(",").mapNotNull { it.toLongOrNull() }.toSet()
        set(v) { p.edit().putString("spenti", v.joinToString(",")).commit() }

    var giorni: Int
        get() = p.getInt("giorni", 14)
        set(v) = p.edit().putInt("giorni", v).apply()

    fun etichetta(c: Cal): String = p.getString("nome_${c.id}", null)?.takeIf { it.isNotBlank() } ?: c.nome
    fun setEtichetta(id: Long, s: String) = p.edit().putString("nome_$id", s.trim()).apply()

    /** Mese mostrato da un widget, come scarto rispetto al mese corrente. */
    fun scartoMese(w: Int) = p.getInt("mese_$w", 0)
    fun setScartoMese(w: Int, v: Int) = p.edit().putInt("mese_$w", v).commit()
    /** Lunedì della settimana scelta in un widget a pallini (0 = nessuna). */
    fun settimana(w: Int) = p.getLong("sett_$w", 0L)
    fun setSettimana(w: Int, v: Long) = p.edit().putLong("sett_$w", v).commit()

    fun inverti(id: Long) {
        val s = spenti.toMutableSet()
        if (!s.remove(id)) s.add(id)
        spenti = s
    }
}

object Dati {
    const val MAX_LEGENDA = 12
    /** Voce unica della legenda che accende/spegne insieme tutti i calendari della raccolta differenziata. */
    const val RACCOLTA_ID = -100L

    fun permesso(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendari(ctx: Context): List<Cal> {
        if (!permesso(ctx)) return emptyList()
        val out = mutableListOf<Cal>()
        val proj = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.VISIBLE
        )
        ctx.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, proj, null, null,
            CalendarContract.Calendars.ACCOUNT_NAME + "," + CalendarContract.Calendars.CALENDAR_DISPLAY_NAME
        )?.use { c ->
            while (c.moveToNext()) {
                out += Cal(
                    c.getLong(0), c.getString(1) ?: "?", c.getString(2) ?: "",
                    c.getInt(3) or 0xFF000000.toInt(), c.getInt(4) == 1
                )
            }
        }
        return out
    }

    /** Id dei calendari della raccolta differenziata (creati dall'app). */
    fun idRaccolta(ctx: Context): List<Long> = calendari(ctx).filter { it.account == Raccolta.ACCOUNT }.map { it.id }

    /** Calendari tra cui scegliere la legenda: quelli della raccolta sono riuniti nella voce "Differenziata". */
    fun calendariScelta(ctx: Context): List<Cal> {
        val tutti = calendari(ctx)
        val altri = tutti.filter { it.account != Raccolta.ACCOUNT }
        return if (tutti.any { it.account == Raccolta.ACCOUNT })
            listOf(Cal(RACCOLTA_ID, "Differenziata", "4 calendari della raccolta", Raccolta.COLORE_VOCE, true)) + altri
        else altri
    }

    /** La legenda salvata; se vuota, i calendari visibili (al massimo MAX_LEGENDA). */
    fun legenda(ctx: Context): List<Cal> {
        val tutti = calendariScelta(ctx)
        val scelti = Prefs(ctx).legenda
        if (scelti.isEmpty() && !Prefs(ctx).configurato) return tutti.filter { it.visibile && it.id != RACCOLTA_ID }.take(MAX_LEGENDA)
        return scelti.mapNotNull { id -> tutti.firstOrNull { it.id == id } }
    }

    /** Sostituisce la voce "Differenziata" con i calendari veri della raccolta. */
    fun espandi(ctx: Context, ids: List<Long>): List<Long> =
        if (RACCOLTA_ID in ids) ids.flatMap { if (it == RACCOLTA_ID) idRaccolta(ctx) else listOf(it) } else ids

    fun mezzanotte(t: Long): Long = Calendar.getInstance().apply {
        timeInMillis = t
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun piuGiorni(t: Long, n: Int): Long =
        Calendar.getInstance().apply { timeInMillis = t; add(Calendar.DAY_OF_YEAR, n) }.timeInMillis

    /** Lunedì (mezzanotte) della settimana che contiene t. */
    fun lunedi(t: Long): Long = Calendar.getInstance(java.util.Locale.ITALIAN).apply {
        firstDayOfWeek = Calendar.MONDAY; minimalDaysInFirstWeek = 4
        timeInMillis = mezzanotte(t); set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
    }.timeInMillis.let { mezzanotte(it) }

    /** Le istanze (non divise per giorno) dei calendari accesi che toccano [da, a). */
    fun istanze(ctx: Context, da: Long, a: Long): List<Istanza> {
        if (!permesso(ctx)) return emptyList()
        val prefs = Prefs(ctx)
        val accesi = espandi(ctx, legenda(ctx).map { it.id }.filter { it !in prefs.spenti })
        if (accesi.isEmpty()) return emptyList()

        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            // margine di un giorno per gli eventi "tutto il giorno", salvati in UTC
            ContentUris.appendId(it, da - 86_400_000L)
            ContentUris.appendId(it, a + 86_400_000L)
        }.build()
        val proj = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.DISPLAY_COLOR
        )
        val sel = CalendarContract.Instances.CALENDAR_ID + " IN (" + accesi.joinToString(",") + ")"
        val utc = TimeZone.getTimeZone("UTC")
        val out = mutableListOf<Istanza>()
        ctx.contentResolver.query(uri, proj, sel, null, CalendarContract.Instances.BEGIN + " ASC")?.use { c ->
            while (c.moveToNext()) {
                val allDay = c.getInt(4) == 1
                var inizio = c.getLong(1)
                var fine = c.getLong(2)
                if (allDay) {
                    // da mezzanotte UTC a mezzanotte locale dello stesso giorno di calendario
                    inizio = locale(inizio, utc)
                    fine = locale(fine, utc)
                }
                if (fine <= da || inizio >= a) continue
                out += Istanza(
                    c.getLong(0), inizio, fine, c.getString(3)?.takeIf { it.isNotBlank() } ?: "(senza titolo)",
                    allDay, c.getLong(5), c.getInt(6) or 0xFF000000.toInt(),
                    mezzanotte(inizio), mezzanotte(maxOf(inizio, fine - 1))
                )
            }
        }
        return out
    }

    /**
     * Gli eventi divisi per giorno. Senza argomenti: da oggi per i giorni scelti nelle impostazioni,
     * senza quelli già finiti.
     */
    fun eventi(ctx: Context, da: Long? = null, giorni: Int? = null, escludiPassati: Boolean = true): List<Evento> {
        val ora = System.currentTimeMillis()
        val inizioFin = da ?: mezzanotte(ora)
        val fineFin = piuGiorni(inizioFin, giorni ?: Prefs(ctx).giorni)
        val out = mutableListOf<Evento>()
        for (i in istanze(ctx, inizioFin, fineFin)) {
            if (escludiPassati && i.fine <= ora) continue
            // un evento su più giorni compare in ognuno dei suoi giorni
            var g = maxOf(i.primoGiorno, inizioFin)
            while (g <= i.ultimoGiorno && g < fineFin) {
                out += Evento(i.id, i.inizio, i.fine, i.titolo, i.tuttoIlGiorno, i.calId, i.colore, g,
                    primo = g == i.primoGiorno, ultimo = g == i.ultimoGiorno)
                g = piuGiorni(g, 1)
            }
        }
        // per giorno; nello stesso giorno prima quelli "tutto il giorno", poi per orario
        return out.sortedWith(compareBy<Evento>({ it.giorno }, { !it.intero }, { it.inizio }, { it.titolo }))
    }

    private fun locale(tUtc: Long, utc: TimeZone): Long {
        val u = Calendar.getInstance(utc).apply { timeInMillis = tUtc }
        return Calendar.getInstance().apply {
            clear()
            set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
        }.timeInMillis
    }
}
