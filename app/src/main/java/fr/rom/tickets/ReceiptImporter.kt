package fr.rom.tickets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Copie le résultat du scanner dans l'historique et renvoie l'id du ticket créé. */
object ReceiptImporter {

    fun import(context: Context, scan: GmsDocumentScanningResult): String {
        val pages = scan.pages.orEmpty()
        require(pages.isNotEmpty()) { "Aucune page scannée" }

        val now = System.currentTimeMillis()
        val id = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date(now))
        val folder = ReceiptStore.folder(id).apply { mkdirs() }

        pages.forEachIndexed { i, page ->
            copy(context, page.imageUri, File(folder, "page_${i + 1}.jpg"))
        }

        // 1 page -> on envoie le JPEG ; plusieurs pages (facture d'hôtel...) -> un seul PDF
        val pdf = scan.pdf
        val attachment = if (pages.size > 1 && pdf != null) {
            copy(context, pdf.uri, File(folder, "ticket.pdf"))
            "ticket.pdf"
        } else {
            "page_1.jpg"
        }

        makeThumbnail(File(folder, "page_1.jpg"), File(folder, "thumb.jpg"))

        ReceiptStore.add(
            Receipt(
                id = id,
                createdAt = now,
                pages = pages.size,
                attachment = attachment,
                status = Status.PENDING,
            )
        )
        return id
    }

    /**
     * Importe un PDF (facture Hotels.com, Fulli, SNCF...) ou une image existante.
     * Renvoie l'id du ticket créé.
     */
    fun importUri(context: Context, uri: Uri): String {
        val mime = context.contentResolver.getType(uri)
            ?: when {
                uri.toString().endsWith(".pdf", ignoreCase = true) -> "application/pdf"
                else -> "image/jpeg"
            }
        val now = System.currentTimeMillis()
        val id = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date(now))
        val folder = ReceiptStore.folder(id).apply { mkdirs() }

        try {
            val attachment: String
            val pages: Int
            when {
                mime == "application/pdf" -> {
                    val pdf = File(folder, "ticket.pdf")
                    copy(context, uri, pdf)
                    pages = renderPdfPages(pdf, folder)
                    attachment = "ticket.pdf"
                }
                mime.startsWith("image/") -> {
                    val dst = File(folder, "page_1.jpg")
                    if (mime == "image/jpeg") {
                        copy(context, uri, dst)
                    } else {
                        // PNG, HEIC, WebP... -> converti en JPEG
                        val tmp = File(folder, "source.tmp")
                        copy(context, uri, tmp)
                        val bmp = BitmapFactory.decodeFile(tmp.path)
                            ?: error("Image illisible")
                        FileOutputStream(dst).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                        bmp.recycle()
                        tmp.delete()
                    }
                    pages = 1
                    attachment = "page_1.jpg"
                }
                else -> error("Format non pris en charge ($mime)")
            }

            val first = File(folder, "page_1.jpg")
            if (first.exists()) makeThumbnail(first, File(folder, "thumb.jpg"))

            ReceiptStore.add(
                Receipt(
                    id = id,
                    createdAt = now,
                    pages = pages,
                    attachment = attachment,
                    status = Status.PENDING,
                )
            )
            return id
        } catch (e: Exception) {
            folder.deleteRecursively()
            throw e
        }
    }

    /**
     * Rend les pages du PDF en JPEG (aperçu dans l'historique).
     * Renvoie le nombre de pages du PDF, ou 1 si le rendu échoue (PDF protégé...) :
     * le PDF est envoyé quand même.
     */
    private fun renderPdfPages(pdf: File, folder: File, maxPages: Int = 10): Int {
        return try {
            val fd = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(fd)
            try {
                val count = renderer.pageCount
                for (i in 0 until minOf(count, maxPages)) {
                    val page = renderer.openPage(i)
                    try {
                        val scale = 1400f / page.width.coerceAtLeast(1)
                        val w = (page.width * scale).toInt().coerceAtLeast(1)
                        val h = (page.height * scale).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        FileOutputStream(File(folder, "page_${i + 1}.jpg")).use {
                            bmp.compress(Bitmap.CompressFormat.JPEG, 85, it)
                        }
                        bmp.recycle()
                    } finally {
                        page.close()
                    }
                }
                minOf(count, maxPages).coerceAtLeast(1)
            } finally {
                renderer.close()
                fd.close()
            }
        } catch (e: Exception) {
            1
        }
    }

    private fun copy(context: Context, uri: Uri, dst: File) {
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Impossible de lire $uri")
        input.use { inp -> FileOutputStream(dst).use { inp.copyTo(it) } }
    }

    private fun makeThumbnail(src: File, dst: File, target: Int = 320) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(src.path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) {
                sample *= 2
            }
            val bmp = BitmapFactory.decodeFile(src.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return
            FileOutputStream(dst).use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            bmp.recycle()
        }
    }
}
