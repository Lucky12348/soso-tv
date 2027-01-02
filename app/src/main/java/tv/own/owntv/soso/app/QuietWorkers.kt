package tv.own.owntv.soso.app

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.Worker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import tv.own.owntv.core.download.DownloadWorker
import tv.own.owntv.core.recording.RecordingWorker
import tv.own.owntv.core.sports.MatchAlertWorker
import tv.own.owntv.core.sync.work.EpgSyncWorker
import tv.own.owntv.core.sync.work.KoinWorkerFactory

/**
 * The jobs of the core library, less those that show a notification. It starts its downloads each time a
 * channel is left, even with nothing to download, and the television then shows a card that says "soso tv".
 * soso tv has no downloads and no recordings, reads its guide by itself and tells about matches in its pages.
 */
class QuietWorkers : WorkerFactory() {
    private val core = KoinWorkerFactory()

    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? =
        if (workerClassName in NOISY) Nothing(appContext, workerParameters) else core.createWorker(appContext, workerClassName, workerParameters)

    private class Nothing(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
        override fun doWork(): Result = Result.success()
    }

    companion object {
        val NOISY: Set<String> = setOf(DownloadWorker::class.java.name, RecordingWorker::class.java.name, EpgSyncWorker::class.java.name, MatchAlertWorker::class.java.name)
    }
}
