package it.dellovo.calendario

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Impostazioni: permesso, scelta dei calendari della legenda, etichette e giorni da mostrare. */
class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private val righe = mutableListOf<Triple<Cal, CheckBox, EditText>>()
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            // il widget resta sulla Home anche se si esce senza salvare
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        }
        try { Raccolta.programma(this) } catch (e: Throwable) { erroreRaccolta = "programma: " + traccia(e) }
        disegna()
    }

    private var erroreRaccolta: String? = null
    private fun traccia(e: Throwable): String {
        val sw = java.io.StringWriter(); e.printStackTrace(java.io.PrintWriter(sw)); return sw.toString().take(3000)
    }

    override fun onResume() {
        super.onResume()
        if (Dati.permesso(this) && righe.isEmpty()) disegna()
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun testo(s: String, size: Float = 15f, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, dp(6), 0, dp(6))
    }

    private fun disegna() {
        righe.clear()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }
        col.addView(testo("Calendario con legenda", 22f, true))
        App.ultimoErrore(this)?.let { err ->
            col.addView(testo("⚠️ L'app si è chiusa per un errore. Copialo e mandalo a Claude:", 14f, true))
            col.addView(TextView(this).apply { text = err; textSize = 11f; setTextIsSelectable(true); setPadding(0, dp(4), 0, dp(4)) })
            val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            bar.addView(Button(this).apply { text = "Copia errore"; setOnClickListener {
                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(android.content.ClipData.newPlainText("errore", err))
                Toast.makeText(this@MainActivity, "Copiato", Toast.LENGTH_SHORT).show() } })
            bar.addView(Button(this).apply { text = "Cancella"; setOnClickListener { App.cancellaErrore(this@MainActivity); disegna() } })
            col.addView(bar)
        }

        if (!Dati.permesso(this)) {
            col.addView(testo("Per mostrare i tuoi eventi il widget deve poter leggere i calendari del telefono. " +
                    "I dati restano sul telefono."))
            col.addView(Button(this).apply {
                text = "Consenti accesso al calendario"
                setOnClickListener { requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 1) }
            })
            setContentView(ScrollView(this).apply { addView(col) })
            return
        }

        col.addView(testo("Scegli i calendari della legenda (al massimo ${Dati.MAX_LEGENDA}) e, se vuoi, " +
                "dai a ciascuno un nome corto. Sul widget tocca un nome per spegnere o riaccendere quel calendario."))

        val legenda = Dati.legenda(this).map { it.id }
        for (c in Dati.calendariScelta(this)) {
            val riga = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }
            val pallino = View(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c.colore) }
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(10) }
            }
            val box = CheckBox(this).apply { isChecked = c.id in legenda }
            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val nome = EditText(this).apply {
                setText(prefs.etichetta(c)); hint = c.nome
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                isSingleLine = true
            }
            info.addView(nome)
            info.addView(TextView(this).apply {
                text = if (c.id == Dati.RACCOLTA_ID) "🗑️ Carta, plastica, indifferenziato e verde insieme"
                    else "${c.nome} · ${c.account}" + if (c.visibile) "" else " · nascosto in Calendar"
                textSize = 12f; alpha = 0.7f
            })
            riga.addView(box); riga.addView(pallino); riga.addView(info)
            col.addView(riga)
            righe += Triple(c, box, nome)
        }

        try { sezioneRaccolta(col) } catch (e: Throwable) { erroreRaccolta = (erroreRaccolta ?: "") + "\nsezione: " + traccia(e) }
        erroreRaccolta?.let { err ->
            col.addView(testo("⚠️ Errore della raccolta (l'app non si è chiusa). Copialo e mandalo a Claude:", 14f, true))
            col.addView(TextView(this).apply { text = err; textSize = 11f; setTextIsSelectable(true) })
            col.addView(Button(this).apply { text = "Copia errore"; setOnClickListener {
                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(android.content.ClipData.newPlainText("errore", err))
                Toast.makeText(this@MainActivity, "Copiato", Toast.LENGTH_SHORT).show() } })
            col.addView(Button(this).apply { text = "Spegni la raccolta"; setOnClickListener {
                Raccolta.setAttiva(this@MainActivity, false); erroreRaccolta = null; disegna() } })
        }

        col.addView(testo("Quanti giorni mostrare", 16f, true))
        val opzioni = listOf(7, 14, 30, 60)
        val gruppo = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        for (g in opzioni) gruppo.addView(RadioButton(this).apply {
            id = View.generateViewId(); text = "$g"; tag = g; isChecked = g == prefs.giorni
        })
        col.addView(gruppo)

        col.addView(Button(this).apply {
            text = "Salva e aggiorna il widget"
            setOnClickListener {
                val scelti = righe.filter { it.second.isChecked }
                if (scelti.size > Dati.MAX_LEGENDA) {
                    Toast.makeText(this@MainActivity, "Al massimo ${Dati.MAX_LEGENDA} calendari", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                for ((c, _, nome) in righe) prefs.setEtichetta(c.id, if (nome.text.toString() == c.nome) "" else nome.text.toString())
                prefs.legenda = scelti.map { it.first.id }
                prefs.spenti = prefs.spenti.filter { id -> scelti.any { it.first.id == id } }.toSet()
                gruppo.findViewById<RadioButton>(gruppo.checkedRadioButtonId)?.let { prefs.giorni = it.tag as Int }
                prefs.configurato = true
                CalendarioWidget.aggiornaTutti(this@MainActivity)
                Toast.makeText(this@MainActivity, "Salvato", Toast.LENGTH_SHORT).show()
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) finish()
            }
        })

        col.addView(testo("Widget disponibili (tieni premuto su un punto vuoto della Home → Widget):\n" +
                "• \"${getString(R.string.widget_name)}\": agenda con legenda.\n" +
                "• \"${getString(R.string.mese_name)}\": il mese intero con gli eventi.\n" +
                "• \"${getString(R.string.pallini_name)}\": mese e agenda di un mese; tocca una settimana per andarci.", 13f))

        setContentView(ScrollView(this).apply { addView(col) })
    }

    /** Raccolta differenziata: calendari locali (uno per tipo) con l'evento la sera prima e l'avviso. */
    private fun sezioneRaccolta(col: LinearLayout) {
        col.addView(testo("🗑️ Raccolta differenziata", 16f, true))
        col.addView(testo("Geovest, Massa Finalese (zona 4). Crea sul telefono un calendario per ogni tipo, ognuno col suo " +
                "colore: l'evento è la sera prima alle 18:10 con un avviso 10 minuti prima. Si aggiorna da solo ogni giorno.", 13f))
        val attiva = Raccolta.attiva(this)
        col.addView(CheckBox(this).apply {
            text = "Mostra la raccolta nel calendario"; isChecked = attiva
            setOnCheckedChangeListener { _, v ->
                Raccolta.setAttiva(this@MainActivity, v)
                if (v && !Raccolta.permesso(this@MainActivity)) {
                    requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR), 2)
                } else if (v) sincronizzaRaccolta()
                else { Thread { Raccolta.eliminaTutto(this@MainActivity); runOnUiThread { CalendarioWidget.aggiornaTutti(this@MainActivity) } }.start() }
                try { Raccolta.programma(this@MainActivity) } catch (e: Throwable) { erroreRaccolta = "programma: " + traccia(e) }
                disegna()
            }
        })
        if (!attiva) return
        val scelti = Raccolta.tipi(this).toMutableSet()
        for (t in Raccolta.TIPI) {
            val riga = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(24), 0, 0, 0) }
            riga.addView(CheckBox(this).apply {
                isChecked = t.codice in scelti
                setOnCheckedChangeListener { _, v -> if (v) scelti += t.codice else scelti -= t.codice; Raccolta.setTipi(this@MainActivity, scelti.toSet()) }
            })
            riga.addView(View(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(t.colore) }
                layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(8) }
            })
            riga.addView(TextView(this).apply { text = "${t.emoji} ${t.nome}" + if (t.codice == "VL") " (solo se hai il bidone)" else ""; textSize = 15f })
            col.addView(riga)
        }
        Raccolta.centro(this).takeIf { it.isNotBlank() }?.let { c ->
            col.addView(testo("♻️ Centro di Raccolta di Massa Finalese", 15f, true))
            col.addView(testo(c, 14f).apply { setPadding(dp(24), 0, 0, dp(6)) })
        }
        col.addView(Button(this).apply { text = "Aggiorna la raccolta ora"; setOnClickListener { sincronizzaRaccolta() } })
        Raccolta.esito(this).takeIf { it.isNotEmpty() }?.let { col.addView(testo("Ultimo: $it", 13f).apply { alpha = 0.8f }) }
        col.addView(testo("I calendari compaiono anche in Google Calendar (solo su questo telefono) e nell'elenco qui sopra, " +
                "se vuoi metterli nella legenda del widget.", 12f).apply { alpha = 0.7f })
    }

    private fun sincronizzaRaccolta() {
        Toast.makeText(this, "Aggiorno la raccolta…", Toast.LENGTH_SHORT).show()
        Thread {
            val esito = try { Raccolta.sincronizza(this) } catch (e: Exception) { "errore: ${e.message}" }
            runOnUiThread {
                Toast.makeText(this, "Raccolta $esito", Toast.LENGTH_LONG).show()
                CalendarioWidget.aggiornaTutti(this)
                disegna()
            }
        }.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2) {
            if (Raccolta.permesso(this)) sincronizzaRaccolta()
            else { Raccolta.setAttiva(this, false); Toast.makeText(this, "Senza permesso non posso scrivere la raccolta nel calendario", Toast.LENGTH_LONG).show(); disegna() }
            return
        }
        if (Dati.permesso(this)) {
            CalendarioWidget.aggiornaTutti(this)
            disegna()
        } else {
            Toast.makeText(this, "Senza permesso il widget non può mostrare gli eventi", Toast.LENGTH_LONG).show()
        }
    }
}
