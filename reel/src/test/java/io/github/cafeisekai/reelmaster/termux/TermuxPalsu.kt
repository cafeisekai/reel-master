package io.github.cafeisekai.reelmaster.termux

import android.content.pm.ProviderInfo
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import java.io.File
import org.robolectric.Robolectric

/** Meniru TermuxDocumentsProvider: id = jalur penuh, tanpa ganti nama, hapus hanya folder kosong. */
class TermuxPalsu : DocumentsProvider() {
    lateinit var rumah: File

    fun berkas(id: String) = File(rumah, id.removePrefix(RUMAH_TERMUX).removePrefix("/"))

    override fun onCreate() = true
    override fun queryRoots(projection: Array<out String>?) = MatrixCursor(arrayOf(Root.COLUMN_ROOT_ID))

    private fun baris(k: MatrixCursor, id: String) {
        val f = berkas(id)
        k.newRow()
            .add(Document.COLUMN_DOCUMENT_ID, id)
            .add(Document.COLUMN_DISPLAY_NAME, id.substringAfterLast('/'))
            .add(Document.COLUMN_MIME_TYPE, if (f.isDirectory) Document.MIME_TYPE_DIR else "application/octet-stream")
            .add(Document.COLUMN_SIZE, f.length())
            .add(Document.COLUMN_LAST_MODIFIED, 1_790_000_000_000L)
            .add(Document.COLUMN_FLAGS, if (f.isDirectory) Document.FLAG_DIR_SUPPORTS_CREATE else Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_WRITE)
    }

    private fun kursor() = MatrixCursor(
        arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )
    )

    override fun queryDocument(documentId: String, projection: Array<out String>?) = kursor().also { baris(it, documentId) }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?) =
        kursor().also { k -> berkas(parentDocumentId).list().orEmpty().forEach { baris(k, "$parentDocumentId/$it") } }

    override fun isChildDocument(parentDocumentId: String, documentId: String) = documentId.startsWith(parentDocumentId)

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
        ParcelFileDescriptor.open(berkas(documentId), ParcelFileDescriptor.parseMode(mode))

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        val id = "$parentDocumentId/$displayName"
        if (mimeType == Document.MIME_TYPE_DIR) berkas(id).mkdir() else berkas(id).createNewFile()
        return id
    }

    override fun deleteDocument(documentId: String) {
        check(berkas(documentId).delete())
    }

    companion object {
        fun pasang(rumah: File): TermuxPalsu {
            val info = ProviderInfo().apply {
                authority = OTORITAS_TERMUX
                exported = true
                grantUriPermissions = true
                readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
                writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
            }
            return Robolectric.buildContentProvider(TermuxPalsu::class.java).create(info).get().also { it.rumah = rumah }
        }
    }
}
