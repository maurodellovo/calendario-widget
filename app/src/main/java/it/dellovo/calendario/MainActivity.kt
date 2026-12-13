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
        disegna()
    }

    override fun onResume() {
        super.onResume()
        if (Dati.permesso(this) && Dati.permessoScrittura(this) && righe.isEmpty()) disegna()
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

        if (!Dati.permesso(this) || !Dati.permessoScrittura(this)) {
            col.addView(testo("Per mostrare i tuoi eventi il widget deve poter leggere i calendari del telefono; " +
                    "la striscia \"Legenda Calendar\" deve anche poter mettere o togliere la spunta ai calendari. " +
                    "I dati restano sul telefono: l'app non usa Internet."))
            col.addView(Button(this).apply {
                text = "Consenti accesso al calendario"
                setOnClickListener { requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR), 1) }
            })
            setContentView(ScrollView(this).apply { addView(col) })
            return
        }

        col.addView(testo("Scegli i calendari della legenda (al massimo ${Dati.MAX_LEGENDA}) e, se vuoi, " +
                "dai a ciascuno un nome corto. Sul widget tocca un nome per spegnere o riaccendere quel calendario."))

        val legenda = Dati.legenda(this).map { it.id }
        for (c in Dati.calendari(this)) {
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
                text = "${c.nome} · ${c.account}" + if (c.visibile) "" else " · nascosto in Calendar"
                textSize = 12f; alpha = 0.7f
            })
            riga.addView(box); riga.addView(pallino); riga.addView(info)
            col.addView(riga)
            righe += Triple(c, box, nome)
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
                "• \"${getString(R.string.widget_name)}\": agenda con legenda, spegne i calendari solo nel widget.\n" +
                "• \"${getString(R.string.mese_name)}\": il mese intero con gli eventi.\n" +
                "• \"${getString(R.string.pallini_name)}\": mese a pallini; tocca una settimana per vederne gli eventi.\n" +
                "• \"${getString(R.string.legenda_name)}\": solo la striscia; mette o toglie la spunta in Google Calendar, " +
                "così cambia anche il widget di Google.", 13f))

        setContentView(ScrollView(this).apply { addView(col) })
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (Dati.permesso(this)) {
            CalendarioWidget.aggiornaTutti(this)
            disegna()
        } else {
            Toast.makeText(this, "Senza permesso il widget non può mostrare gli eventi", Toast.LENGTH_LONG).show()
        }
    }
}
