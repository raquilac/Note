package fr.rom.tickets

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private lateinit var settings: AppSettings

    private val scanLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
            if (res.resultCode != Activity.RESULT_OK) return@registerForActivityResult
            val scan = GmsDocumentScanningResult.fromActivityResultIntent(res.data)
                ?: return@registerForActivityResult
            lifecycleScope.launch {
                try {
                    val id = withContext(Dispatchers.IO) {
                        ReceiptImporter.import(applicationContext, scan)
                    }
                    SendWorker.enqueue(applicationContext, id)
                    toast("Ticket enregistré, envoi en cours")
                } catch (e: Exception) {
                    toast("Erreur : ${e.message}")
                }
            }
        }

    // Sélecteur de fichiers : PDF ou images, plusieurs à la fois
    private val pickLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            importUris(uris)
        }

    fun startImport() = pickLauncher.launch(arrayOf("application/pdf", "image/*"))

    /** Chaque fichier devient un ticket distinct, envoyé séparément à ExpenseIt. */
    private fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        lifecycleScope.launch {
            var ok = 0
            var lastError: String? = null
            for (uri in uris) {
                try {
                    val id = withContext(Dispatchers.IO) {
                        ReceiptImporter.importUri(applicationContext, uri)
                    }
                    SendWorker.enqueue(applicationContext, id)
                    ok++
                } catch (e: Exception) {
                    lastError = e.message
                }
            }
            toast(
                when {
                    lastError == null && ok == 1 -> "Document enregistré, envoi en cours"
                    lastError == null -> "$ok documents enregistrés, envoi en cours"
                    else -> "$ok/${uris.size} importés. Erreur : $lastError"
                }
            )
        }
    }

    /** « Partager › Noté » depuis Gmail, Fichiers, l'app Hotels.com... */
    private fun handleShare(intent: Intent?): Boolean {
        if (intent == null) return false
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            )
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    .orEmpty()
            else -> return false
        }
        importUris(uris)
        return true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ReceiptStore.init(this)
        settings = AppSettings(this)
        enableEdgeToEdge()

        // Relance les envois restés en attente (sans créer de doublon)
        ReceiptStore.items.value
            .filter { it.status == Status.PENDING }
            .forEach { SendWorker.enqueue(applicationContext, it.id, replace = false) }

        setContent {
            TicketsTheme {
                TicketsApp(
                    settings = settings,
                    onScan = { startScan() },
                    onImport = { startImport() },
                )
            }
        }

        // Ouverture directe du scanner : 1 tap sur l'icône = appareil photo prêt
        if (savedInstanceState == null) {
            val shared = handleShare(intent)
            if (!shared && intent?.action == Intent.ACTION_MAIN &&
                settings.isConfigured && settings.autoScan
            ) {
                startScan()
            }
        }
    }

    // App déjà ouverte en arrière-plan + tap sur l'icône -> scanner direct aussi
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (handleShare(intent)) return
        if (intent.action == Intent.ACTION_MAIN && settings.isConfigured && settings.autoScan) {
            startScan()
        }
    }

    fun startScan() {
        val options = GmsDocumentScannerOptions.Builder()
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .setGalleryImportAllowed(true)
            .setPageLimit(10)
            .setResultFormats(
                GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,
                GmsDocumentScannerOptions.RESULT_FORMAT_PDF,
            )
            .build()
        GmsDocumentScanning.getClient(options)
            .getStartScanIntent(this)
            .addOnSuccessListener { sender ->
                scanLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }
            .addOnFailureListener { e ->
                toast("Scanner indisponible : ${e.message}")
            }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
