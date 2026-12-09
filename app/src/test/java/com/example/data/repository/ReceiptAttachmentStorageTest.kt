package com.example.data.repository

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReceiptAttachmentStorageTest {

    private lateinit var context: Context
    private lateinit var storage: AndroidReceiptAttachmentStorage

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "receipts").deleteRecursively()
        File(context.cacheDir, "test_sources").deleteRecursively()
        storage = AndroidReceiptAttachmentStorage(context)
    }

    @After
    fun tearDown() {
        File(context.filesDir, "receipts").deleteRecursively()
        File(context.cacheDir, "test_sources").deleteRecursively()
    }

    @Test
    fun `UT-58 persists temporary receipt image and PDF into filesDir receipts and deletes managed copies only`() = runTest {
        val cacheDir = File(context.cacheDir, "test_sources").apply { mkdirs() }
        val tempImage = File(cacheDir, "camera_shot.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()))
        }
        val externalPdf = File(cacheDir, "invoice.pdf").apply {
            writeText("%PDF-1.4 sample content")
        }

        val savedImage = storage.persistAttachment(Uri.fromFile(tempImage).toString(), "image/jpeg")
        assertNotNull(savedImage)
        assertEquals("image/jpeg", savedImage!!.mimeType)
        val savedImageFile = File(Uri.parse(savedImage.uriString).path!!)
        assertTrue(savedImageFile.exists())
        assertTrue(savedImageFile.canonicalPath.startsWith(File(context.filesDir, "receipts").canonicalPath))
        assertTrue(AndroidReceiptAttachmentStorage.isAttachmentReadable(context, savedImage.uriString))

        // Calling persistAttachment again on a managed URI should keep the exact same file without duplicating
        val reusedImage = storage.persistAttachment(savedImage.uriString, savedImage.mimeType)
        assertEquals(savedImage.uriString, reusedImage?.uriString)

        val savedPdf = storage.persistAttachment(Uri.fromFile(externalPdf).toString(), null)
        assertNotNull(savedPdf)
        assertEquals("application/pdf", savedPdf!!.mimeType)
        assertTrue(AndroidReceiptAttachmentStorage.isPdfAttachment(context, savedPdf.uriString, savedPdf.mimeType))

        // Delete managed file works, while external cache file is never touched
        storage.deleteManagedAttachment(savedImage.uriString)
        assertFalse(savedImageFile.exists())

        storage.deleteManagedAttachment(Uri.fromFile(externalPdf).toString())
        assertTrue(externalPdf.exists())
    }
}
