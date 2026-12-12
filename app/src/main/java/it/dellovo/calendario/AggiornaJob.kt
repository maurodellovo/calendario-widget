package it.dellovo.calendario

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.provider.CalendarContract

/** Si risveglia quando cambia qualcosa nei calendari del telefono e ridisegna il widget. */
class AggiornaJob : JobService() {

    companion object {
        private const val ID = 4711

        fun programma(ctx: Context, forza: Boolean = false) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (!forza && js.getPendingJob(ID) != null) return
            val job = JobInfo.Builder(ID, ComponentName(ctx, AggiornaJob::class.java))
                .addTriggerContentUri(JobInfo.TriggerContentUri(
                    CalendarContract.CONTENT_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                .setTriggerContentUpdateDelay(1_000)
                .setTriggerContentMaxDelay(5_000)
                .build()
            js.schedule(job)
        }

        fun annulla(ctx: Context) {
            ctx.getSystemService(JobScheduler::class.java)?.cancel(ID)
        }
    }

    override fun onStartJob(params: JobParameters?): Boolean {
        CalendarioWidget.aggiornaTutti(applicationContext)
        // un job "a contenuto" vale una volta sola: si riprogramma per la prossima modifica
        programma(applicationContext, forza = true)
        return false
    }

    override fun onStopJob(params: JobParameters?) = false
}
