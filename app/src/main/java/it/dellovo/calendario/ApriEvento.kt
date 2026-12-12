package it.dellovo.calendario

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** Riceve il tocco su un evento del widget e lo apre nell'app Calendario. */
class ApriEvento : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val apri = Intent(Intent.ACTION_VIEW, intent.data)
        intent.extras?.let { apri.putExtras(it) }
        apri.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { startActivity(apri) } catch (_: Exception) { }
        finish()
    }
}
