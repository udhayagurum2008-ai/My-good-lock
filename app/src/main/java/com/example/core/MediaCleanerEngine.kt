package com.example.core

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class ScannedMediaItem(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val sha256: String? = null,
    val canDeleteViaSaf: Boolean = false,
    val isMediaStoreItem: Boolean = false,
)

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val items: List<ScannedMediaItem>,
) {
    val reclaimableBytes: Long
        get() = sizeBytes * (items.size - 1).coerceAtLeast(0)
}

data class CompressionResult(
    val originalBytes: Long,
    val compressedBytes: Long,
    val savedDisplayName: String,
    val outputUri: Uri,
)

/**
 * Duplicate media scanner & OOM-safe image compressor.
 * Supports:
 * - Two-pass MediaStore gallery scan (deleted strictly via MediaStore.createDeleteRequest)
 * - Zero-permission SAF OpenDocumentTree scan
 * - Zero-permission Android Photo Picker read-only check
 * Stage 1: groups by exact SIZE. Stage 2: fast partial SHA-256 (first 64KB + last 64KB).
 */
class MediaCleanerEngine(private val context: Context) {

    suspend fun scanMediaStore(
        onProgress: (String) -> Unit,
    ): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        onProgress("Scanning gallery index (Stage 1: exact size)…")
        val collected = mutableListOf<ScannedMediaItem>()
        collectMediaStoreCollection(
            collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            out = collected,
        )
        collectMediaStoreCollection(
            collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            out = collected,
        )
        findDuplicates(collected, onProgress)
    }

    suspend fun scanSafTree(
        treeUri: Uri,
        onProgress: (String) -> Unit,
    ): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        onProgress("Listing files in folder…")
        val collected = mutableListOf<ScannedMediaItem>()
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        walkSafFolder(treeUri, rootDocId, collected, maxDepth = 3)
        findDuplicates(collected, onProgress)
    }

    suspend fun scanPickerUris(
        uris: List<Uri>,
        onProgress: (String) -> Unit,
    ): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        onProgress("Reading ${uris.size} selected item(s)…")
        val items = uris.mapNotNull { uri -> queryOpenableMeta(uri, canDelete = false) }
        findDuplicates(items, onProgress)
    }

    private fun collectMediaStoreCollection(
        collection: Uri,
        out: MutableList<ScannedMediaItem>,
    ) {
        if (out.size >= MAX_FILES_PER_SCAN) return
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.MIME_TYPE,
        )
        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        runCatching {
            context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { c ->
                val idIdx = c.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val mimeIdx = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                while (c.moveToNext() && out.size < MAX_FILES_PER_SCAN) {
                    val id = if (idIdx >= 0) c.getLong(idIdx) else continue
                    val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else -1L
                    if (size <= 0L) continue
                    val name = if (nameIdx >= 0 && !c.isNull(nameIdx)) c.getString(nameIdx) else "media_$id"
                    val mime = if (mimeIdx >= 0 && !c.isNull(mimeIdx)) c.getString(mimeIdx) else "application/octet-stream"
                    val itemUri = ContentUris.withAppendedId(collection, id)
                    out.add(
                        ScannedMediaItem(
                            uri = itemUri,
                            name = name,
                            sizeBytes = size,
                            mimeType = mime,
                            canDeleteViaSaf = false,
                            isMediaStoreItem = true,
                        ),
                    )
                }
            }
        }
    }

    private fun walkSafFolder(
        treeUri: Uri,
        parentDocId: String,
        out: MutableList<ScannedMediaItem>,
        maxDepth: Int,
    ) {
        if (maxDepth < 0 || out.size >= MAX_FILES_PER_SCAN) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
                val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (c.moveToNext() && out.size < MAX_FILES_PER_SCAN) {
                    val docId = if (idIdx >= 0) c.getString(idIdx) else continue
                    val mime = if (mimeIdx >= 0 && !c.isNull(mimeIdx)) c.getString(mimeIdx) else ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walkSafFolder(treeUri, docId, out, maxDepth - 1)
                    } else if (mime.startsWith("image/") || mime.startsWith("video/") || mime.isNotEmpty()) {
                        val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else -1L
                        if (size <= 0L) continue
                        val name = if (nameIdx >= 0 && !c.isNull(nameIdx)) c.getString(nameIdx) else docId
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        out.add(
                            ScannedMediaItem(
                                uri = docUri,
                                name = name,
                                sizeBytes = size,
                                mimeType = mime,
                                canDeleteViaSaf = true,
                                isMediaStoreItem = false,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun findDuplicates(
        items: List<ScannedMediaItem>,
        onProgress: (String) -> Unit,
    ): List<DuplicateGroup> {
        val collisionCount = items
            .filter { it.sizeBytes > 0L }
            .groupBy { it.sizeBytes }
            .count { it.value.size > 1 }
        if (collisionCount == 0) return emptyList()

        onProgress("Stage 2: partial SHA-256 on $collisionCount size-collision group(s)…")
        val candidates = items.map { DuplicateGrouper.Candidate(it, it.sizeBytes, it.name) }
        val grouped = DuplicateGrouper.groupDuplicates(candidates) { candidate ->
            DuplicateGrouper.computePartialSha256(
                sizeBytes = candidate.sizeBytes,
                openFirst = { context.contentResolver.openInputStream(candidate.key.uri) },
                openForTail = { context.contentResolver.openInputStream(candidate.key.uri) },
            )
        }
        return grouped.map { g ->
            DuplicateGroup(
                sha256 = g.hash,
                sizeBytes = g.sizeBytes,
                items = g.items.map { it.key.copy(sha256 = g.hash) },
            )
        }
    }

    fun buildMediaStoreDeleteIntentSender(uris: List<Uri>): IntentSender? {
        if (uris.isEmpty()) return null
        return runCatching {
            MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
        }.getOrNull()
    }

    suspend fun deleteSafDocuments(uris: List<Uri>): Pair<Int, Int> = withContext(Dispatchers.IO) {
        var deleted = 0
        var failed = 0
        for (uri in uris) {
            val ok = runCatching {
                DocumentsContract.deleteDocument(context.contentResolver, uri)
            }.getOrDefault(false)
            if (ok) deleted++ else failed++
        }
        deleted to failed
    }

    /**
     * OOM-safe two-pass decode (inJustDecodeBounds + inSampleSize) streaming JPEG straight
     * into MediaStore. NEVER deletes the original photo.
     */
    suspend fun compressImageToPictures(
        sourceUri: Uri,
        qualityPercent: Int,
        maxDimensionPx: Int?,
    ): CompressionResult? = withContext(Dispatchers.IO) {
        val meta = queryOpenableMeta(sourceUri, canDelete = false) ?: return@withContext null
        val targetCap = maxDimensionPx ?: 4096

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

        var sampleSize = 1
        while (
            bounds.outWidth / sampleSize > targetCap * 2 ||
            bounds.outHeight / sampleSize > targetCap * 2
        ) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return@withContext null

        val scaled = if (maxDimensionPx != null && maxOf(decoded.width, decoded.height) > maxDimensionPx) {
            val ratio = maxDimensionPx.toFloat() / maxOf(decoded.width, decoded.height).toFloat()
            val tw = (decoded.width * ratio).roundToInt().coerceAtLeast(1)
            val th = (decoded.height * ratio).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, tw, th, true).also {
                if (it != decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val baseName = meta.name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_-]"), "_")
        val displayName = "${baseName}_compressed_${System.currentTimeMillis() % 100000}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MyGoodLock/Compressed")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri == null) {
            scaled.recycle()
            return@withContext null
        }

        val writtenOk = try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, qualityPercent.coerceIn(30, 95), out)
            } == true
        } catch (t: Throwable) {
            AppLog.w("MediaCleaner", "JPEG compression write failed", t)
            false
        }
        scaled.recycle()

        if (!writtenOk) {
            try {
                context.contentResolver.delete(uri, null, null)
            } catch (t: Throwable) {
                AppLog.w("MediaCleaner", "cleanup failed compressed URI", t)
            }
            return@withContext null
        }

        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        try {
            context.contentResolver.update(uri, values, null, null)
        } catch (t: Throwable) {
            AppLog.w("MediaCleaner", "finalize IS_PENDING failed", t)
        }

        val compressedBytes = queryFileSize(uri)
        CompressionResult(
            originalBytes = meta.sizeBytes.coerceAtLeast(0L),
            compressedBytes = compressedBytes,
            savedDisplayName = displayName,
            outputUri = uri,
        )
    }

    private fun queryFileSize(uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (si >= 0 && !c.isNull(si)) c.getLong(si) else 0L
                } else 0L
            } ?: 0L
        }.getOrDefault(0L)
    }

    private fun queryOpenableMeta(uri: Uri, canDelete: Boolean): ScannedMediaItem? {
        return runCatching {
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            var name = uri.lastPathSegment ?: "file"
            var size = -1L
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
            if (size <= 0L) return@runCatching null
            ScannedMediaItem(uri, name, size, mime, canDeleteViaSaf = canDelete)
        }.getOrNull()
    }

    companion object {
        private const val MAX_FILES_PER_SCAN = 2_000
    }
}
