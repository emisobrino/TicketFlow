package com.example.data.repository

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

data class PersistedAttachment(
    val uriString: String,
    val mimeType: String
)

interface AttachmentStorage {
    suspend fun persistAttachment(sourceUriString: String, preferredMimeType: String? = null): PersistedAttachment?
    suspend fun deleteManagedAttachment(uriString: String?)
}

object NoOpAttachmentStorage : AttachmentStorage {
    override suspend fun persistAttachment(
        sourceUriString: String,
        preferredMimeType: String?
    ): PersistedAttachment? {
        val trimmed = sourceUriString.trim()
        if (trimmed.isEmpty()) return null
        val mime = preferredMimeType?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (trimmed.lowercase(Locale.US).endsWith(".pdf")) "application/pdf" else "image/jpeg"
        return PersistedAttachment(trimmed, mime)
    }

    override suspend fun deleteManagedAttachment(uriString: String?) = Unit
}

class AndroidReceiptAttachmentStorage(
    context: Context
) : AttachmentStorage {

    private val appContext = context.applicationContext
    private val receiptsDir: File
        get() = File(appContext.filesDir, RECEIPTS_FOLDER).apply { mkdirs() }

    override suspend fun persistAttachment(
        sourceUriString: String,
        preferredMimeType: String?
    ): PersistedAttachment? = withContext(Dispatchers.IO) {
        val trimmed = sourceUriString.trim()
        if (trimmed.isEmpty()) return@withContext null
        val sourceUri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return@withContext null

        val mimeType = resolveMimeType(appContext, sourceUri, preferredMimeType)
        if (isManagedReceiptUri(sourceUri)) {
            val file = sourceUri.path?.let(::File)
            if (file != null && file.exists()) {
                return@withContext PersistedAttachment(
                    uriString = Uri.fromFile(file).toString(),
                    mimeType = mimeType
                )
            }
        }

        val extension = extensionForMimeType(mimeType)
        val destFile = File(receiptsDir, "receipt_${UUID.randomUUID()}.$extension")
        val copied = runCatching {
            val input = if (sourceUri.scheme == "file" && !sourceUri.path.isNullOrBlank()) {
                File(sourceUri.path!!).takeIf { it.exists() }?.inputStream()
            } else {
                appContext.contentResolver.openInputStream(sourceUri)
            }
            input?.use { stream ->
                destFile.outputStream().use { output ->
                    stream.copyTo(output)
                }
                true
            } ?: false
        }.getOrDefault(false)

        if (!copied || !destFile.exists() || destFile.length() <= 0L) {
            runCatching { destFile.delete() }
            return@withContext null
        }

        PersistedAttachment(
            uriString = Uri.fromFile(destFile).toString(),
            mimeType = mimeType
        )
    }

    override suspend fun deleteManagedAttachment(uriString: String?) {
        withContext(Dispatchers.IO) {
            if (uriString.isNullOrBlank()) return@withContext
            val parsed = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext
            if (!isManagedReceiptUri(parsed)) return@withContext
            val file = parsed.path?.let(::File) ?: return@withContext
            runCatching {
                if (file.exists()) {
                    file.delete()
                }
            }
        }
    }

    private fun isManagedReceiptUri(uri: Uri): Boolean {
        if (uri.scheme != "file") return false
        val path = uri.path ?: return false
        val targetCanonical = runCatching { File(path).canonicalPath }.getOrNull() ?: return false
        val rootCanonical = runCatching { receiptsDir.canonicalPath }.getOrNull() ?: return false
        return targetCanonical.startsWith(rootCanonical)
    }

    companion object {
        private const val RECEIPTS_FOLDER = "receipts"

        fun isPdfAttachment(context: Context, uriString: String, mimeType: String?): Boolean {
            if (mimeType.equals("application/pdf", ignoreCase = true)) return true
            if (mimeType?.startsWith("image/", ignoreCase = true) == true) return false
            val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
            return ReceiptAiRepository.isPdfUri(context, uri)
        }

        fun isAttachmentReadable(context: Context, uriString: String?): Boolean {
            if (uriString.isNullOrBlank()) return false
            val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
            if (uri.scheme == "file") {
                val path = uri.path ?: return false
                val file = File(path)
                return file.exists() && file.canRead() && file.length() > 0L
            }
            return runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { true }
                    ?: context.contentResolver.openInputStream(uri)?.use { true }
                    ?: false
            }.getOrDefault(false)
        }

        private fun resolveMimeType(
            context: Context,
            uri: Uri,
            preferredMimeType: String?
        ): String {
            if (!preferredMimeType.isNullOrBlank()) {
                return preferredMimeType.trim().lowercase(Locale.US)
            }
            if (ReceiptAiRepository.isPdfUri(context, uri)) {
                return "application/pdf"
            }
            val resolverMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            if (!resolverMime.isNullOrBlank()) {
                return resolverMime.trim().lowercase(Locale.US)
            }
            val lower = uri.toString().lowercase(Locale.US)
            return when {
                lower.endsWith(".png") -> "image/png"
                lower.endsWith(".webp") -> "image/webp"
                lower.endsWith(".pdf") -> "application/pdf"
                else -> "image/jpeg"
            }
        }

        private fun extensionForMimeType(mimeType: String): String = when {
            mimeType.contains("pdf") -> "pdf"
            mimeType.contains("png") -> "png"
            mimeType.contains("webp") -> "webp"
            else -> "jpg"
        }
    }
}
