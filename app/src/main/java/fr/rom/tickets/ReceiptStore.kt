package fr.rom.tickets

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

enum class Status { PENDING, SENT, FAILED }

data class Receipt(
    val id: String,
    val createdAt: Long,
    val pages: Int,
    /** Fichier envoyé (page_1.jpg pour 1 page, ticket.pdf sinon). */
    val attachment: String,
    val status: Status,
    val sentAt: Long? = null,
    val error: String? = null,
) {
    fun toJson() = JSONObject().apply {
        put("id", id)
        put("createdAt", createdAt)
        put("pages", pages)
        put("attachment", attachment)
        put("status", status.name)
        sentAt?.let { put("sentAt", it) }
        error?.let { put("error", it) }
    }

    companion object {
        fun fromJson(o: JSONObject) = Receipt(
            id = o.getString("id"),
            createdAt = o.getLong("createdAt"),
            pages = o.optInt("pages", 1),
            attachment = o.getString("attachment"),
            status = runCatching { Status.valueOf(o.getString("status")) }.getOrDefault(Status.PENDING),
            sentAt = if (o.has("sentAt")) o.getLong("sentAt") else null,
            error = if (o.has("error")) o.getString("error") else null,
        )
    }
}

/**
 * Historique local : un dossier par ticket (pages JPEG, PDF, miniature)
 * + un index JSON. Les tickets envoyés de plus de 2 mois sont supprimés.
 */
object ReceiptStore {
    val RETENTION_MS: Long = TimeUnit.DAYS.toMillis(62)

    private lateinit var root: File
    private lateinit var index: File
    private val _items = MutableStateFlow<List<Receipt>>(emptyList())
    val items: StateFlow<List<Receipt>> = _items

    @Synchronized
    fun init(context: Context) {
        if (::root.isInitialized) return
        val base = context.applicationContext.filesDir
        root = File(base, "receipts").apply { mkdirs() }
        index = File(base, "receipts.json")
        _items.value = load()
        purge()
    }

    fun folder(id: String) = File(root, id)
    fun page(r: Receipt, n: Int) = File(folder(r.id), "page_$n.jpg")
    fun thumb(r: Receipt) = File(folder(r.id), "thumb.jpg")

    fun get(id: String): Receipt? = _items.value.find { it.id == id }

    @Synchronized
    fun add(r: Receipt) = commit(listOf(r) + _items.value.filter { it.id != r.id })

    @Synchronized
    fun update(id: String, transform: (Receipt) -> Receipt) =
        commit(_items.value.map { if (it.id == id) transform(it) else it })

    @Synchronized
    fun delete(id: String) {
        folder(id).deleteRecursively()
        commit(_items.value.filter { it.id != id })
    }

    /** Supprime les tickets ENVOYÉS de plus de 2 mois (on ne jette jamais un ticket non envoyé). */
    @Synchronized
    fun purge() {
        val limit = System.currentTimeMillis() - RETENTION_MS
        val (old, keep) = _items.value.partition { it.status == Status.SENT && it.createdAt < limit }
        if (old.isEmpty()) return
        old.forEach { folder(it.id).deleteRecursively() }
        commit(keep)
    }

    private fun commit(list: List<Receipt>) {
        val sorted = list.sortedByDescending { it.createdAt }
        val arr = JSONArray().apply { sorted.forEach { put(it.toJson()) } }
        val tmp = File(index.parentFile, "receipts.json.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(index)) {
            index.writeText(arr.toString())
            tmp.delete()
        }
        _items.value = sorted
    }

    private fun load(): List<Receipt> = runCatching {
        if (!index.exists()) return emptyList()
        val arr = JSONArray(index.readText())
        (0 until arr.length()).map { Receipt.fromJson(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())
}
