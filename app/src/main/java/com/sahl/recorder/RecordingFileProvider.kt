package com.sahl.recorder

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Pure-platform read-only ContentProvider for sharing .m4a recordings with other apps
 * (SahlNotes, WhatsApp, etc.) without any AndroidX dependency.
 */
class RecordingFileProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    private fun resolveSafeFile(uri: Uri): File {
        val ctx = context ?: throw FileNotFoundException("No context")
        val name = uri.lastPathSegment?.takeIf { it.isNotBlank() && it.endsWith(".m4a", ignoreCase = true) }
            ?: throw FileNotFoundException("Invalid recording URI")
        if (name.contains('/') || name.contains('\\') || name.contains("..")) {
            throw FileNotFoundException("Unsafe path")
        }
        val dir = RecordingStore.recordingsDir(ctx).canonicalFile
        val file = File(dir, name).canonicalFile
        if (file.parentFile != dir || !file.isFile) {
            throw FileNotFoundException("Recording not found")
        }
        return file
    }

    override fun getType(uri: Uri): String = "audio/mp4"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Read-only provider")
        return ParcelFileDescriptor.open(resolveSafeFile(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val file = resolveSafeFile(uri)
        val ctx = context ?: throw FileNotFoundException("No context")
        val meta = RecordingStore.getRecording(ctx, file.name)?.meta
        val displayName = if (meta != null) FilenameHelper.shareFileName(meta.title) else file.name
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols, 1)
        val row = Array<Any?>(cols.size) { i ->
            when (cols[i]) {
                OpenableColumns.DISPLAY_NAME -> displayName
                OpenableColumns.SIZE -> file.length()
                else -> null
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    companion object {
        fun uriFor(packageName: String, fileName: String): Uri =
            Uri.parse("content://$packageName.recordings/${Uri.encode(fileName)}")
    }
}
