package fr.rgld.firenet.diagnostics

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.core.net.toUri
import fr.rgld.firenet.BuildConfig
import fr.rgld.firenet.FirenetApp
import java.io.File
import java.io.FileNotFoundException

/**
 * Gives the diagnostic report to the app chosen when sharing it, and to a computer connected with adb:
 * `adb shell content read --uri content://fr.rgld.firenet.diagnostics/report`.
 * Other apps are kept out by the DUMP permission, which Android only gives to adb and to itself.
 */
class DiagnosticsProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (uri != REPORT || mode != "r") throw FileNotFoundException("$uri")
        val app = context!!.applicationContext as FirenetApp
        // One file per reader, removed at once: it stays readable through the descriptor.
        val file = File.createTempFile("report", ".txt", app.cacheDir)
        try {
            file.writeText(app.report())
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } finally {
            file.delete()
        }
    }

    override fun getType(uri: Uri) = "text/plain"

    override fun query(
        uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?,
    ): Cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(FILE_NAME)) }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0

    companion object {
        private const val FILE_NAME = "rika-firenet-diagnostic.txt"
        private val REPORT: Uri = "content://${BuildConfig.APPLICATION_ID}.diagnostics/report".toUri()

        fun share(context: Context) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, REPORT)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = android.content.ClipData.newRawUri(FILE_NAME, REPORT)
            context.startActivity(Intent.createChooser(send, null))
        }
    }
}
