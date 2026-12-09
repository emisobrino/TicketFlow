package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.data.repository.AndroidReceiptAttachmentStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private sealed interface AttachmentViewerState {
    data object Loading : AttachmentViewerState
    data object Missing : AttachmentViewerState
    data class Image(val uri: Uri) : AttachmentViewerState
    data class PdfPages(val pages: List<Bitmap>) : AttachmentViewerState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptAttachmentViewerDialog(
    attachmentUri: String,
    attachmentMimeType: String?,
    title: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var zoomScale by remember(attachmentUri) { mutableFloatStateOf(1f) }
    var panOffset by remember(attachmentUri) { mutableStateOf(Offset.Zero) }

    val initialState = remember(attachmentUri, attachmentMimeType) {
        val parsedUri = runCatching { Uri.parse(attachmentUri) }.getOrNull()
        if (parsedUri == null) {
            AttachmentViewerState.Missing
        } else if (parsedUri.scheme == "file") {
            if (!AndroidReceiptAttachmentStorage.isAttachmentReadable(context, attachmentUri)) {
                AttachmentViewerState.Missing
            } else if (!AndroidReceiptAttachmentStorage.isPdfAttachment(context, attachmentUri, attachmentMimeType)) {
                AttachmentViewerState.Image(parsedUri)
            } else {
                AttachmentViewerState.Loading
            }
        } else {
            AttachmentViewerState.Loading
        }
    }

    val viewerState by produceState<AttachmentViewerState>(
        initialValue = initialState,
        key1 = attachmentUri,
        key2 = attachmentMimeType,
        key3 = initialState
    ) {
        if (initialState != AttachmentViewerState.Loading) {
            value = initialState
            return@produceState
        }
        val parsedUri = runCatching { Uri.parse(attachmentUri) }.getOrNull()
        value = if (parsedUri == null) {
            AttachmentViewerState.Missing
        } else {
            val resolved = runCatching {
                withContext(Dispatchers.IO) {
                    if (!AndroidReceiptAttachmentStorage.isAttachmentReadable(context, attachmentUri)) {
                        AttachmentViewerState.Missing
                    } else if (AndroidReceiptAttachmentStorage.isPdfAttachment(context, attachmentUri, attachmentMimeType)) {
                        val rendered = renderAllPdfPages(context, parsedUri)
                        if (rendered.isEmpty()) AttachmentViewerState.Missing else AttachmentViewerState.PdfPages(rendered)
                    } else {
                        AttachmentViewerState.Image(parsedUri)
                    }
                }
            }
            resolved.getOrElse { throwable ->
                if (throwable is kotlinx.coroutines.CancellationException) throw throwable
                AttachmentViewerState.Missing
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("attachment_viewer_dialog"),
            color = Color(0xFF0E1412),
            contentColor = Color.White
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    modifier = Modifier.statusBarsPadding(),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color(0xFF141D1A),
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White,
                        actionIconContentColor = Color.White
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("attachment_viewer_close_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cerrar visor")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = title.ifBlank { "Comprobante" },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when (val s = viewerState) {
                                    is AttachmentViewerState.PdfPages -> "PDF • ${s.pages.size} ${if (s.pages.size == 1) "página" else "páginas"}"
                                    is AttachmentViewerState.Image -> "Zoom ${(zoomScale * 100).roundToInt()}%"
                                    AttachmentViewerState.Loading -> "Cargando..."
                                    AttachmentViewerState.Missing -> "No disponible"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.72f)
                            )
                        }
                    },
                    actions = {
                        if (viewerState is AttachmentViewerState.Image) {
                            IconButton(
                                onClick = {
                                    zoomScale = (zoomScale - 0.5f).coerceIn(1f, 4f)
                                    if (zoomScale == 1f) panOffset = Offset.Zero
                                },
                                modifier = Modifier.testTag("attachment_viewer_zoom_out")
                            ) {
                                Icon(Icons.Rounded.ZoomOut, contentDescription = "Alejar")
                            }
                            TextButton(
                                onClick = {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                },
                                modifier = Modifier.testTag("attachment_viewer_zoom_reset")
                            ) {
                                Text("${(zoomScale * 100).roundToInt()}%", color = Color.White)
                            }
                            IconButton(
                                onClick = { zoomScale = (zoomScale + 0.5f).coerceIn(1f, 4f) },
                                modifier = Modifier.testTag("attachment_viewer_zoom_in")
                            ) {
                                Icon(Icons.Rounded.ZoomIn, contentDescription = "Acercar")
                            }
                        }
                    }
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    when (val state = viewerState) {
                        AttachmentViewerState.Loading -> {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("attachment_viewer_loading")
                            )
                        }

                        AttachmentViewerState.Missing -> {
                            Column(
                                modifier = Modifier
                                    .padding(32.dp)
                                    .testTag("attachment_viewer_missing_state"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BrokenImage,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.75f),
                                    modifier = Modifier.size(48.dp)
                                )
                                Text(
                                    text = stringResource(R.string.attachment_missing_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White
                                )
                                Text(
                                    text = stringResource(R.string.attachment_missing_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.75f),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        is AttachmentViewerState.Image -> {
                            var imageLoadFailed by remember(state.uri) { mutableStateOf(false) }
                            if (imageLoadFailed) {
                                Column(
                                    modifier = Modifier
                                        .padding(32.dp)
                                        .testTag("attachment_viewer_missing_state"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.BrokenImage,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.75f),
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.attachment_missing_title),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = Color.White
                                    )
                                    Text(
                                        text = stringResource(R.string.attachment_missing_subtitle),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.75f),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(Unit) {
                                            detectTransformGestures { _, pan, zoom, _ ->
                                                val newScale = (zoomScale * zoom).coerceIn(1f, 4f)
                                                zoomScale = newScale
                                                panOffset = if (newScale > 1f) {
                                                    panOffset + pan
                                                } else {
                                                    Offset.Zero
                                                }
                                            }
                                        }
                                        .pointerInput(Unit) {
                                            detectTapGestures(
                                                onDoubleTap = {
                                                    if (zoomScale > 1.2f) {
                                                        zoomScale = 1f
                                                        panOffset = Offset.Zero
                                                    } else {
                                                        zoomScale = 2.2f
                                                    }
                                                }
                                            )
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = state.uri,
                                        contentDescription = "Comprobante original de $title",
                                        contentScale = ContentScale.Fit,
                                        onError = { imageLoadFailed = true },
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                scaleX = zoomScale
                                                scaleY = zoomScale
                                                translationX = panOffset.x
                                                translationY = panOffset.y
                                            }
                                            .testTag("attachment_viewer_image")
                                    )
                                }
                            }
                        }

                        is AttachmentViewerState.PdfPages -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("attachment_viewer_pdf_pages"),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                itemsIndexed(state.pages) { index, bitmap ->
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Surface(
                                            color = Color.White.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(50)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PictureAsPdf,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "Página ${index + 1} de ${state.pages.size}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = MaterialTheme.shapes.medium,
                                            color = Color.White
                                        ) {
                                            Image(
                                                bitmap = bitmap.asImageBitmap(),
                                                contentDescription = "Página ${index + 1} de $title",
                                                contentScale = ContentScale.FillWidth,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun renderAllPdfPages(context: Context, uri: Uri, maxPages: Int = 12): List<Bitmap> {
    return try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val count = renderer.pageCount.coerceAtMost(maxPages)
                (0 until count).map { idx ->
                    renderer.openPage(idx).use { page ->
                        val targetWidth = 1200
                        val scale = if (page.width > 0) (targetWidth.toFloat() / page.width).coerceAtMost(2f) else 1f
                        val width = (page.width * scale).toInt().coerceAtLeast(1)
                        val height = (page.height * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        android.graphics.Canvas(bitmap).drawColor(android.graphics.Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        }.orEmpty()
    } catch (_: Exception) {
        emptyList()
    }
}
