package it.dellovo.calendario

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.util.Calendar

/** Disegna la griglia del mese su un'immagine (le RemoteViews non sanno fare barre su più colonne). */
object Disegno {
    private const val GIORNO = 86_400_000L
    private val SEP = Color.parseColor("#34353B")
    private val TESTO = Color.parseColor("#E8E8EA")
    private val ALTRO_MESE = Color.parseColor("#6A6A70")
    private val OGGI = Color.parseColor("#8AB4F8")
    private val WEEKEND = Color.argb(10, 255, 255, 255)
    private val SELEZIONE = Color.argb(46, 138, 180, 248)

    /** Le settimane (lunedì) che coprono il mese che contiene il giorno [primo]. */
    fun settimane(primo: Long): List<Long> {
        val c = Calendar.getInstance().apply { timeInMillis = primo; set(Calendar.DAY_OF_MONTH, 1) }
        val inizio = Dati.lunedi(c.timeInMillis)
        c.set(Calendar.DAY_OF_MONTH, c.getActualMaximum(Calendar.DAY_OF_MONTH))
        val fine = Dati.lunedi(c.timeInMillis)
        val out = mutableListOf<Long>()
        var l = inizio
        while (l <= fine) { out += l; l = Dati.piuGiorni(l, 7) }
        return out
    }

    private fun pennello(dp: Float, size: Float, colore: Int, grassetto: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size * dp; color = colore
        typeface = Typeface.create("sans-serif-medium", if (grassetto) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun sfondo(cv: Canvas, w: Float, h: Float, righe: Int, dp: Float) {
        val colW = w / 7
        val p = Paint().apply { color = WEEKEND }
        cv.drawRect(colW * 5, 0f, w, h, p)
        val linea = Paint().apply { color = SEP; strokeWidth = dp }
        for (r in 0 until righe) cv.drawLine(0f, h / righe * r, w, h / righe * r, linea)
    }

    private fun numero(cv: Canvas, g: Long, mese: Int, cx: Float, y: Float, dp: Float, size: Float) {
        val c = Calendar.getInstance().apply { timeInMillis = g }
        val oggi = g == Dati.mezzanotte(System.currentTimeMillis())
        val p = pennello(dp, size, if (c.get(Calendar.MONTH) == mese) TESTO else ALTRO_MESE, true)
        p.textAlign = Paint.Align.CENTER
        val testo = c.get(Calendar.DAY_OF_MONTH).toString()
        if (oggi) {
            val tw = maxOf(p.measureText(testo) + 12 * dp, (size + 8) * dp)
            val r = RectF(cx - tw / 2, y - size * dp - 2 * dp, cx + tw / 2, y + 5 * dp)
            cv.drawRoundRect(r, r.height() / 2, r.height() / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = OGGI })
            p.color = Color.parseColor("#111111")
        }
        cv.drawText(testo, cx, y, p)
    }

    // ---------------------------------------------------------------- A: mese con gli eventi

    fun mese(larg: Int, alt: Int, dp: Float, primo: Long, istanze: List<Istanza>): Bitmap {
        val bmp = Bitmap.createBitmap(larg, alt, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val sett = settimane(primo)
        val w = larg.toFloat(); val h = alt.toFloat()
        val colW = w / 7; val rigaH = h / sett.size
        val mese = Calendar.getInstance().apply { timeInMillis = primo }.get(Calendar.MONTH)
        sfondo(cv, w, h, sett.size, dp)

        val numSett = pennello(dp, 8.5f, ALTRO_MESE)
        val testoEv = pennello(dp, 11f, Color.WHITE)
        val piu = pennello(dp, 11f, Color.parseColor("#AAAABB"), true).apply { textAlign = Paint.Align.CENTER }
        val testaH = 21 * dp
        val corsiaH = 17 * dp
        val gap = 2 * dp
        val corsieMax = maxOf(1, ((rigaH - testaH - gap) / (corsiaH + gap)).toInt())

        for ((r, lun) in sett.withIndex()) {
            val top = rigaH * r
            val n = Calendar.getInstance(java.util.Locale.ITALIAN).apply {
                firstDayOfWeek = Calendar.MONDAY; minimalDaysInFirstWeek = 4; timeInMillis = lun
            }.get(Calendar.WEEK_OF_YEAR)
            cv.drawText(n.toString(), 2 * dp, top + 10 * dp, numSett)
            for (c in 0 until 7) numero(cv, Dati.piuGiorni(lun, c), mese, colW * c + colW / 2, top + 16 * dp, dp, 13f)

            val dom = Dati.piuGiorni(lun, 6)
            val evs = istanze.filter { it.primoGiorno <= dom && it.ultimoGiorno >= lun }
                .sortedWith(compareBy<Istanza>(
                    { -(minOf(it.ultimoGiorno, dom) - maxOf(it.primoGiorno, lun)) },
                    { maxOf(it.primoGiorno, lun) }, { !it.tuttoIlGiorno }, { it.inizio }))

            fun piazza(limite: Int): Pair<List<Triple<Istanza, IntRange, Int>>, IntArray> {
                val occ = mutableListOf<BooleanArray>()
                val dentro = mutableListOf<Triple<Istanza, IntRange, Int>>()
                val fuori = IntArray(7)
                for (e in evs) {
                    val c0 = ((maxOf(e.primoGiorno, lun) - lun + GIORNO / 2) / GIORNO).toInt()
                    val c1 = ((minOf(e.ultimoGiorno, dom) - lun + GIORNO / 2) / GIORNO).toInt()
                    val cols = c0..c1
                    var corsia = occ.indexOfFirst { o -> cols.none { o[it] } }
                    if (corsia < 0) { occ += BooleanArray(7); corsia = occ.size - 1 }
                    if (corsia >= limite) { for (c in cols) fuori[c]++; continue }
                    for (c in cols) occ[corsia][c] = true
                    dentro += Triple(e, cols, corsia)
                }
                return dentro to fuori
            }
            var (dentro, fuori) = piazza(corsieMax)
            val traboccano = fuori.any { it > 0 }
            if (traboccano) { val p = piazza(corsieMax - 1); dentro = p.first; fuori = p.second }

            for ((e, cols, corsia) in dentro) {
                val y = top + testaH + corsia * (corsiaH + gap)
                val rect = RectF(colW * cols.first + 2 * dp, y, colW * (cols.last + 1) - 2 * dp, y + corsiaH)
                val f = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = (e.colore and 0x00FFFFFF) or 0x40000000 }
                cv.drawRoundRect(rect, 4 * dp, 4 * dp, f)
                f.color = e.colore
                cv.drawRoundRect(RectF(rect.left, rect.top, rect.left + 3 * dp, rect.bottom), 1.5f * dp, 1.5f * dp, f)
                cv.save()
                cv.clipRect(rect.left + 5 * dp, rect.top, rect.right - 2 * dp, rect.bottom)
                cv.drawText(e.titolo, rect.left + 6 * dp, rect.bottom - 4.5f * dp, testoEv)
                cv.restore()
            }
            if (traboccano) for (c in 0 until 7) if (fuori[c] > 0) {
                val y = top + testaH + (corsieMax - 1) * (corsiaH + gap)
                cv.drawText("+${fuori[c]}", colW * c + colW / 2, y + corsiaH - 4.5f * dp, piu)
            }
        }
        return bmp
    }

    // ---------------------------------------------------------------- C: mese a pallini

    fun pallini(larg: Int, alt: Int, dp: Float, primo: Long, istanze: List<Istanza>, ordine: List<Long>, scelta: Long): Bitmap {
        val bmp = Bitmap.createBitmap(larg, alt, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val sett = settimane(primo)
        val w = larg.toFloat(); val h = alt.toFloat()
        val colW = w / 7; val rigaH = h / sett.size
        val mese = Calendar.getInstance().apply { timeInMillis = primo }.get(Calendar.MONTH)
        sfondo(cv, w, h, sett.size, dp)

        val pallino = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((r, lun) in sett.withIndex()) {
            val top = rigaH * r
            if (lun == scelta) {
                val rr = RectF(1 * dp, top + 1 * dp, w - 1 * dp, top + rigaH - 1 * dp)
                cv.drawRoundRect(rr, 10 * dp, 10 * dp, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SELEZIONE })
            }
            val numY = top + rigaH * 0.52f
            for (c in 0 until 7) {
                val g = Dati.piuGiorni(lun, c)
                val cx = colW * c + colW / 2
                numero(cv, g, mese, cx, numY, dp, 14f)
                // un pallino per ogni calendario con eventi quel giorno, nell'ordine della legenda
                val colori = istanze.filter { it.primoGiorno <= g && it.ultimoGiorno >= g }
                    .sortedBy { ordine.indexOf(it.calId) }.map { it.calId to it.colore }.distinctBy { it.first }
                    .take(4).map { it.second }
                val d = 5.5f * dp; val spazio = 3 * dp
                var x = cx - (colori.size * d + (colori.size - 1) * spazio) / 2 + d / 2
                for (col in colori) {
                    pallino.color = col
                    cv.drawCircle(x, numY + 9 * dp, d / 2, pallino)
                    x += d + spazio
                }
            }
        }
        return bmp
    }
}
