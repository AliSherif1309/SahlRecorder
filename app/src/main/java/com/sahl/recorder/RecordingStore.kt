package com.sahl.recorder

import android.content.Context
import android.media.MediaMetadataRetriever
import java.io.File

/** Local filesystem store for AAC/M4A recordings and sidecar JSON metadata. */
object RecordingStore {
    private const val DIR_NAME = "recordings"

    fun recordingsDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    fun audioFile(context: Context, fileName: String): File =
        File(recordingsDir(context), fileName)

    fun metaFile(context: Context, audioFileName: String): File =
        File(recordingsDir(context), FilenameHelper.metaFileNameFor(audioFileName))

    fun saveMeta(context: Context, meta: RecordingMeta): Boolean = runCatching {
        val target = metaFile(context, meta.fileName)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(MetadataCodec.encode(meta), Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(MetadataCodec.encode(meta), Charsets.UTF_8)
            tmp.delete()
        }
        true
    }.getOrDefault(false)

    fun listRecordings(context: Context): List<RecordingItem> {
        val dir = recordingsDir(context)
        val audioFiles = dir.listFiles { f -> f.isFile && f.name.endsWith(".m4a", ignoreCase = true) }
            ?: return emptyList()

        return audioFiles.mapNotNull { file ->
            if (file.length() <= 0L) return@mapNotNull null
            val metaF = metaFile(context, file.name)
            val meta = if (metaF.isFile) {
                runCatching { MetadataCodec.decode(metaF.readText(Charsets.UTF_8)) }.getOrNull()
            } else null

            val resolvedMeta = meta ?: RecordingMeta(
                id = file.nameWithoutExtension,
                title = file.nameWithoutExtension,
                fileName = file.name,
                createdAtMs = file.lastModified(),
                durationMs = readDurationMs(file),
            )
            RecordingItem(
                meta = resolvedMeta,
                file = file,
                sizeBytes = file.length(),
            )
        }.sortedByDescending { it.meta.createdAtMs }
    }

    fun getRecording(context: Context, fileName: String): RecordingItem? {
        val file = audioFile(context, fileName)
        if (!file.isFile || file.length() <= 0L) return null
        val metaF = metaFile(context, fileName)
        val meta = if (metaF.isFile) {
            runCatching { MetadataCodec.decode(metaF.readText(Charsets.UTF_8)) }.getOrNull()
        } else null
        val resolved = meta ?: RecordingMeta(
            id = file.nameWithoutExtension,
            title = file.nameWithoutExtension,
            fileName = file.name,
            createdAtMs = file.lastModified(),
            durationMs = readDurationMs(file),
        )
        return RecordingItem(resolved, file, file.length())
    }

    fun rename(context: Context, fileName: String, newTitle: String): RecordingItem? {
        val item = getRecording(context, fileName) ?: return null
        val clean = FilenameHelper.sanitizeTitle(newTitle, item.meta.title)
        val updated = item.meta.copy(title = clean)
        saveMeta(context, updated)
        return item.copy(meta = updated)
    }

    fun updateBookmarks(context: Context, fileName: String, bookmarks: List<RecordingBookmark>): RecordingItem? {
        val item = getRecording(context, fileName) ?: return null
        val updated = item.meta.copy(bookmarks = BookmarkHelper.sort(bookmarks))
        saveMeta(context, updated)
        return item.copy(meta = updated)
    }

    fun updateCategory(context: Context, fileName: String, category: RecordingCategory): RecordingItem? {
        val item = getRecording(context, fileName) ?: return null
        val updated = item.meta.copy(category = category)
        saveMeta(context, updated)
        return item.copy(meta = updated)
    }

    fun toggleStarred(context: Context, fileName: String): RecordingItem? {
        val item = getRecording(context, fileName) ?: return null
        val updated = item.meta.copy(starred = !item.meta.starred)
        saveMeta(context, updated)
        return item.copy(meta = updated)
    }

    fun updateNote(context: Context, fileName: String, note: String): RecordingItem? {
        val item = getRecording(context, fileName) ?: return null
        val updated = item.meta.copy(note = note.trim().take(2000))
        saveMeta(context, updated)
        return item.copy(meta = updated)
    }

    fun delete(context: Context, fileName: String): Boolean {
        val audio = audioFile(context, fileName)
        val meta = metaFile(context, fileName)
        val audioDeleted = !audio.exists() || audio.delete()
        if (meta.exists()) meta.delete()
        return audioDeleted
    }

    fun readDurationMs(file: File): Long = runCatching {
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(file.absolutePath)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            runCatching { mmr.release() }
        }
    }.getOrDefault(0L)
}
