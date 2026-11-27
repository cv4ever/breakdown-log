package ao.ceramica.ocorrencias

import android.app.Application
import ao.ceramica.ocorrencias.data.Backups
import ao.ceramica.ocorrencias.data.LogbookDatabase
import ao.ceramica.ocorrencias.data.PhotoStore
import ao.ceramica.ocorrencias.data.Repository
import ao.ceramica.ocorrencias.speech.AudioCapture
import ao.ceramica.ocorrencias.speech.AudioFiles
import ao.ceramica.ocorrencias.speech.ModelStore
import ao.ceramica.ocorrencias.speech.SpeechEngine
import ao.ceramica.ocorrencias.ui.AppUpdates
import ao.ceramica.ocorrencias.ui.RecordingOutcome

/** The app's single instances, built once at start. */
class Graph(app: Application) {
    val photos = PhotoStore(app)
    val audio = AudioFiles(app)
    val repo = Repository(LogbookDatabase.open(app)) { edition.sync?.requestNow() }
    val models = ModelStore(app)
    val speech = SpeechEngine(models, app.cacheDir)
    val capture = AudioCapture(app)
    val updates = AppUpdates(app)
    val backups = Backups(app, repo, photos, audio)
    val edition: Edition = createEdition(app, this)

    /** A recording's result, handed from the recording screen to the form that reviews it. */
    var pendingRecording: RecordingOutcome? = null
}

class App : Application() {
    lateinit var graph: Graph
        private set

    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(L10n.wrap(base))

    override fun onCreate() {
        super.onCreate()
        L10n.init(this)
        graph = Graph(this)
        graph.edition.sync?.start()
    }
}
