package it.dellovo.calendario

import android.Manifest
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Raccolta differenziata (Geovest, Massa Finalese zona 4) scritta in calendari locali del telefono:
 * un calendario per tipo, con il suo colore; ogni ritiro è un evento la sera prima alle 18:10
 * con avviso 10 minuti prima. Le date arrivano da date.json pubblicato su GitHub (calcio-cinema).
 */
object Raccolta {
    const val FONTE = "https://maurodellovo.github.io/calcio-cinema/raccolta/date.json"
    const val ACCOUNT = "Raccolta differenziata"
    /** Colore della voce unica "Differenziata" nella legenda. */
    const val COLORE_VOCE = 0xFF43A047.toInt()
    private const val TAG = "Raccolta"
    private val ZONA = TimeZone.getTimeZone("Europe/Rome")

    data class Tipo(val codice: String, val nome: String, val emoji: String, val colore: Int)

    val TIPI = listOf(
        Tipo("C", "Carta", "📦", 0xFF1E63B5.toInt()),
        Tipo("P", "Plastica", "🟡", 0xFFF2B705.toInt()),
        Tipo("I", "Indifferenziato", "⚫", 0xFF616161.toInt()),
        Tipo("VL", "Verde leggero", "🌿", 0xFF2E7D32.toInt()),
    )

    private val p = { ctx: Context -> ctx.getSharedPreferences("raccolta", Context.MODE_PRIVATE) }
    fun attiva(ctx: Context) = p(ctx).getBoolean("attiva", false)
    fun setAttiva(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("attiva", v).apply()
    fun tipi(ctx: Context): Set<String> = p(ctx).getStringSet("tipi", setOf("C", "P", "I")) ?: setOf("C", "P", "I")
    fun setTipi(ctx: Context, v: Set<String>) = p(ctx).edit().putStringSet("tipi", v).apply()
    fun esito(ctx: Context) = p(ctx).getString("esito", "") ?: ""
    /** Orari del Centro di Raccolta di Massa Finalese (righe di testo), salvati all'ultimo aggiornamento. */
    fun centro(ctx: Context) = p(ctx).getString("centro", "") ?: ""
    private fun setEsito(ctx: Context, s: String) = p(ctx).edit().putString("esito", s).apply()

    fun permesso(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
        ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun comeAdapter(u: Uri): Uri = u.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(Calendars.ACCOUNT_NAME, ACCOUNT)
        .appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL).build()

    /** id dei calendari già creati: codice tipo -> id */
    private fun calendari(ctx: Context): Map<String, Long> {
        val out = mutableMapOf<String, Long>()
        ctx.contentResolver.query(Calendars.CONTENT_URI, arrayOf(Calendars._ID, Calendars.CAL_SYNC1),
            "${Calendars.ACCOUNT_NAME}=? AND ${Calendars.ACCOUNT_TYPE}=?",
            arrayOf(ACCOUNT, CalendarContract.ACCOUNT_TYPE_LOCAL), null)?.use { c ->
            while (c.moveToNext()) c.getString(1)?.let { out[it] = c.getLong(0) }
        }
        return out
    }

    private fun creaCalendario(ctx: Context, t: Tipo): Long? {
        val v = ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, ACCOUNT)
            put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(Calendars.NAME, "raccolta_${t.codice}")
            put(Calendars.CALENDAR_DISPLAY_NAME, "${t.emoji} ${t.nome}")
            put(Calendars.CALENDAR_COLOR, t.colore)
            put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_READ)
            put(Calendars.OWNER_ACCOUNT, ACCOUNT)
            put(Calendars.VISIBLE, 1)
            put(Calendars.SYNC_EVENTS, 1)
            put(Calendars.CALENDAR_TIME_ZONE, ZONA.id)
            put(Calendars.CAL_SYNC1, t.codice)
            put(Calendars.ALLOWED_REMINDERS, "${Reminders.METHOD_ALERT}")
        }
        return ctx.contentResolver.insert(comeAdapter(Calendars.CONTENT_URI), v)?.lastPathSegment?.toLongOrNull()
    }

    private fun eliminaCalendario(ctx: Context, id: Long) {
        ctx.contentResolver.delete(comeAdapter(Calendars.CONTENT_URI), "${Calendars._ID}=?", arrayOf("$id"))
    }

    /** Toglie tutti i calendari della raccolta (opzione spenta). */
    fun eliminaTutto(ctx: Context) {
        if (!permesso(ctx)) return
        calendari(ctx).values.forEach { eliminaCalendario(ctx, it) }
    }

    private fun scaricaDate(ctx: Context): Map<String, List<String>> {
        val c = URL(FONTE).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        c.setRequestProperty("Cache-Control", "no-cache")
        if (c.responseCode != 200) throw IllegalStateException("risposta ${c.responseCode}")
        val tutto = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        tutto.optJSONObject("centro")?.let { cr ->
            val orari = cr.optJSONArray("orari")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            val testo = (listOf("📍 " + cr.optString("indirizzo")) + orari + listOfNotNull(cr.optString("nota").takeIf { it.isNotBlank() }))
                .joinToString("\n")
            p(ctx).edit().putString("centro", testo).apply()
        }
        val j = tutto.getJSONObject("anni")
        val out = mutableMapOf<String, List<String>>()
        for (anno in j.keys()) {
            val a = j.getJSONObject(anno)
            for (d in a.keys()) {
                val arr = a.getJSONArray(d)
                out[d] = (0 until arr.length()).map { arr.getString(it) }
            }
        }
        return out
    }

    /** Sera prima del ritiro alle 18:10 (ora italiana), in millisecondi. */
    private fun seraPrima(data: String): Long {
        val f = SimpleDateFormat("yyyy-MM-dd", Locale.ITALY).apply { timeZone = ZONA }
        return Calendar.getInstance(ZONA).apply {
            time = f.parse(data)!!
            add(Calendar.DAY_OF_MONTH, -1)
            set(Calendar.HOUR_OF_DAY, 18); set(Calendar.MINUTE, 10); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /** Scarica le date e allinea i calendari. Da chiamare fuori dal thread principale. */
    fun sincronizza(ctx: Context): String {
        if (!attiva(ctx)) return "spenta"
        if (!permesso(ctx)) return "manca il permesso del calendario".also { setEsito(ctx, it) }
        val date = try { scaricaDate(ctx) } catch (e: Exception) {
            Log.w(TAG, e)
            return "date non scaricate (${e.message ?: "rete"}): restano quelle di prima".also { setEsito(ctx, ora() + " · " + it) }
        }
        val scelti = tipi(ctx)
        var cal = calendari(ctx)
        // calendari dei tipi spenti: via; quelli accesi mancanti: creati
        cal.filterKeys { it !in scelti }.values.forEach { eliminaCalendario(ctx, it) }
        for (t in TIPI) if (t.codice in scelti && t.codice !in cal) creaCalendario(ctx, t)
        cal = calendari(ctx)
        val oggiMeno2 = System.currentTimeMillis() - 2 * 86_400_000L
        var nuovi = 0; var tolti = 0
        for (t in TIPI) {
            val calId = cal[t.codice] ?: continue
            val volute = date.filter { t.codice in it.value }.keys.filter { seraPrima(it) > oggiMeno2 }.toSet()
            // eventi già presenti: SYNC_DATA1 = data del ritiro
            val presenti = mutableMapOf<String, Long>()
            ctx.contentResolver.query(Events.CONTENT_URI, arrayOf(Events._ID, Events.SYNC_DATA1),
                "${Events.CALENDAR_ID}=?", arrayOf("$calId"), null)?.use { c ->
                while (c.moveToNext()) presenti[c.getString(1) ?: ""] = c.getLong(0)
            }
            for ((d, id) in presenti) if (d !in volute) {
                ctx.contentResolver.delete(comeAdapter(Events.CONTENT_URI), "${Events._ID}=?", arrayOf("$id")); tolti++
            }
            for (d in volute) if (d !in presenti) {
                val inizio = seraPrima(d)
                val giorno = d.split("-").let { "${it[2]}/${it[1]}" }
                val v = ContentValues().apply {
                    put(Events.CALENDAR_ID, calId)
                    put(Events.TITLE, "${t.emoji} ${t.nome}: esporre per domani")
                    put(Events.DESCRIPTION, "Ritiro ${t.nome.lowercase()} $giorno (Geovest, zona 4 Massa Finalese). Esporre la sera prima.")
                    put(Events.DTSTART, inizio)
                    put(Events.DTEND, inizio + 20 * 60_000L)
                    put(Events.EVENT_TIMEZONE, ZONA.id)
                    put(Events.HAS_ALARM, 1)
                    put(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
                    put(Events.SYNC_DATA1, d)
                }
                val id = ctx.contentResolver.insert(comeAdapter(Events.CONTENT_URI), v)?.lastPathSegment?.toLongOrNull() ?: continue
                ctx.contentResolver.insert(comeAdapter(Reminders.CONTENT_URI), ContentValues().apply {
                    put(Reminders.EVENT_ID, id); put(Reminders.MINUTES, 10); put(Reminders.METHOD, Reminders.METHOD_ALERT)
                })
                nuovi++
            }
        }
        val prossimi = date.keys.filter { d -> scelti.any { it in date[d]!! } && seraPrima(d) > System.currentTimeMillis() }.size
        val s = "aggiornata: $prossimi ritiri in arrivo" + (if (nuovi + tolti > 0) " (+$nuovi −$tolti)" else "")
        setEsito(ctx, ora() + " · " + s)
        return s
    }

    private fun ora() = SimpleDateFormat("dd/MM HH:mm", Locale.ITALY).format(java.util.Date())

    // ---- aggiornamento automatico una volta al giorno, quando c'è rete
    private const val JOB = 4712
    fun programma(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        if (!attiva(ctx)) { js.cancel(JOB); return }
        if (js.getPendingJob(JOB) != null) return
        js.schedule(JobInfo.Builder(JOB, ComponentName(ctx, RaccoltaJob::class.java))
            .setPeriodic(24 * 3_600_000L)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build())
    }
}

class RaccoltaJob : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        Thread {
            try { Raccolta.sincronizza(applicationContext) } catch (e: Exception) { Log.w("Raccolta", e) }
            jobFinished(params, false)
        }.start()
        return true
    }
    override fun onStopJob(params: JobParameters?) = true
}
