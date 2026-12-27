package com.example.core

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.math.roundToInt

data class ScannedMediaItem(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val sha256: String? = null,
    val canDeleteViaSaf: Boolean = false,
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
 * Zero-broad-permission duplicate media scanner and local image compressor.
 * Uses Android's SAF OpenDocumentTree (deletable via DocumentsContract.deleteDocument)
 * and Android Photo Picker (compression or read-only duplicate preview).
 */
class MediaCleanerEngine(private val context: Context) {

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
        val sizeBuckets = items.groupBy { it.sizeBytes }.filter { it.key > 0 && it.value.size > 1 }
        if (sizeBuckets.isEmpty()) return emptyList()

        val candidates = sizeBuckets.values.flatten()
        onProgress("Hashing ${candidates.size} size-matched file(s) with SHA-256…")

        val hashed = candidates.mapNotNull { item ->
            val hash = computeSha256(item.uri) ?: return@mapNotNull null
            item.copy(sha256 = hash)
        }

        return hashed
            .groupBy { it.sha256!! }
            .filter { it.value.size > 1 }
            .map { (hash, groupItems) ->
                DuplicateGroup(
                    sha256 = hash,
                    sizeBytes = groupItems.first().sizeBytes,
                    items = groupItems.sortedBy { it.name.lowercase() },
                )
            }
            .sortedByDescending { it.reclaimableBytes }
    }

    private fun computeSha256(uri: Uri): String? {
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            } ?: return null
            md.digest().joinToString("") { "%02x".format(it) }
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

    suspend fun compressImageToPictures(
        sourceUri: Uri,
        qualityPercent: Int,
        maxDimensionPx: Int?,
    ): CompressionResult? = withContext(Dispatchers.IO) {
        val meta = queryOpenableMeta(sourceUri, canDelete = false) ?: return@withContext null
        val decoded = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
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

        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, qualityPercent.coerceIn(30, 95), baos)
        val compressedBytes = baos.toByteArray()
        scaled.recycle()

        val baseName = meta.name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_-]"), "_")
        val displayName = "${baseName}_compressed_${System.currentTimeMillis() % 10000}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MyGoodLock")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext null

        val written = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(compressedBytes)
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            true
        }.getOrDefault(false)

        if (!written) {
            runCatching { context.contentResolver.delete(uri, null, null) }
            return@withContext null
        }

        CompressionResult(
            originalBytes = meta.sizeBytes.coerceAtLeast(0L),
            compressedBytes = compressedBytes.size.toLong(),
            savedDisplayName = displayName,
            outputUri = uri,
        )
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
        private const val MAX_FILES_PER_SCAN = 1_500
    }
}
