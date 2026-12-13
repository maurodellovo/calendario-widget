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

    fun inverti(id: Long) {
        val s = spenti.toMutableSet()
        if (!s.remove(id)) s.add(id)
        spenti = s
    }
}

object Dati {
    const val MAX_LEGENDA = 6

    fun permesso(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun permessoScrittura(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Mette o toglie la spunta del calendario in Android (la stessa del menu di Google Calendar). */
    fun impostaVisibile(ctx: Context, id: Long, visibile: Boolean): Boolean = try {
        val valori = android.content.ContentValues().apply {
            put(CalendarContract.Calendars.VISIBLE, if (visibile) 1 else 0)
        }
        ctx.contentResolver.update(
            ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, id), valori, null, null) > 0
    } catch (e: Exception) { false }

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

    /** La legenda salvata; se vuota, i calendari visibili (al massimo MAX_LEGENDA). */
    fun legenda(ctx: Context): List<Cal> {
        val tutti = calendari(ctx)
        val scelti = Prefs(ctx).legenda
        if (scelti.isEmpty() && !Prefs(ctx).configurato) return tutti.filter { it.visibile }.take(MAX_LEGENDA)
        return scelti.mapNotNull { id -> tutti.firstOrNull { it.id == id } }
    }

    fun mezzanotte(t: Long): Long = Calendar.getInstance().apply {
        timeInMillis = t
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Gli eventi dei calendari accesi, da oggi per N giorni. */
    fun eventi(ctx: Context): List<Evento> {
        if (!permesso(ctx)) return emptyList()
        val prefs = Prefs(ctx)
        val accesi = legenda(ctx).map { it.id }.filter { it !in prefs.spenti }
        if (accesi.isEmpty()) return emptyList()

        val ora = System.currentTimeMillis()
        val oggi = mezzanotte(ora)
        val fineFinestra = Calendar.getInstance().apply {
            timeInMillis = oggi; add(Calendar.DAY_OF_YEAR, prefs.giorni)
        }.timeInMillis

        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            // margine di un giorno per gli eventi "tutto il giorno", salvati in UTC
            ContentUris.appendId(it, oggi - 86_400_000L)
            ContentUris.appendId(it, fineFinestra + 86_400_000L)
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
        val out = mutableListOf<Evento>()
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
                if (fine <= ora) continue
                if (inizio >= fineFinestra) continue
                // un evento su più giorni compare in ognuno dei suoi giorni
                val primoGiorno = mezzanotte(inizio)
                val ultimoGiorno = mezzanotte(maxOf(inizio, fine - 1))
                var g = maxOf(primoGiorno, oggi)
                while (g <= ultimoGiorno && g < fineFinestra) {
                    out += Evento(
                        c.getLong(0), inizio, fine, c.getString(3)?.takeIf { it.isNotBlank() } ?: "(senza titolo)",
                        allDay, c.getLong(5), c.getInt(6) or 0xFF000000.toInt(), g,
                        primo = g == primoGiorno, ultimo = g == ultimoGiorno
                    )
                    g = Calendar.getInstance().apply { timeInMillis = g; add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
                }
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
