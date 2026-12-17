package fr.rom.tickets

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.mail.AuthenticationFailedException

/**
 * Envoie un ticket à ExpenseIt. Attend le réseau tout seul et réessaie
 * (zone blanche, parking souterrain...) jusqu'à ce que ça passe.
 */
class SendWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        ReceiptStore.init(applicationContext)
        val id = inputData.getString(KEY_ID) ?: return@withContext Result.failure()
        val r = ReceiptStore.get(id) ?: return@withContext Result.success()
        if (r.status == Status.SENT) return@withContext Result.success()

        val cfg = AppSettings(applicationContext).mail
        if (!cfg.isComplete) {
            ReceiptStore.update(id) { it.copy(status = Status.FAILED, error = "Réglages e-mail incomplets") }
            return@withContext Result.failure()
        }

        val file = File(ReceiptStore.folder(id), r.attachment)
        if (!file.exists()) {
            ReceiptStore.update(id) { it.copy(status = Status.FAILED, error = "Fichier introuvable") }
            return@withContext Result.failure()
        }

        val stamp = Date(r.createdAt)
        val nameStamp = SimpleDateFormat("yyyy-MM-dd_HH'h'mm", Locale.FRANCE).format(stamp)
        val isPdf = r.attachment.endsWith(".pdf")
        val attachment = Attachment(
            file = file,
            name = "ticket_$nameStamp." + if (isPdf) "pdf" else "jpg",
            mimeType = if (isPdf) "application/pdf" else "image/jpeg",
        )
        val subject = "Ticket du " +
            SimpleDateFormat("dd/MM/yyyy 'à' HH:mm", Locale.FRANCE).format(stamp)

        try {
            Mailer.send(cfg, cfg.toEmail, subject, "Envoyé avec Noté.", listOf(attachment))
            ReceiptStore.update(id) {
                it.copy(status = Status.SENT, sentAt = System.currentTimeMillis(), error = null)
            }
            ReceiptStore.purge()
            Result.success()
        } catch (e: AuthenticationFailedException) {
            ReceiptStore.update(id) {
                it.copy(status = Status.FAILED, error = "Identifiant ou mot de passe refusé")
            }
            Result.failure()
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            if (runAttemptCount < MAX_ATTEMPTS) {
                ReceiptStore.update(id) { it.copy(status = Status.PENDING, error = msg) }
                Result.retry()
            } else {
                ReceiptStore.update(id) { it.copy(status = Status.FAILED, error = msg) }
                Result.failure()
            }
        }
    }

    companion object {
        private const val KEY_ID = "id"
        private const val MAX_ATTEMPTS = 10

        /** replace = true pour un renvoi manuel ; false pour relancer sans doublon. */
        fun enqueue(context: Context, id: String, replace: Boolean = true) {
            val request = OneTimeWorkRequestBuilder<SendWorker>()
                .setInputData(workDataOf(KEY_ID to id))
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "send-$id",
                if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
}
