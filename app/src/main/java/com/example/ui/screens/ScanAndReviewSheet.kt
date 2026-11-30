package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.CurrencyCatalog
import com.example.data.model.ExpenseCategory
import com.example.data.model.ExpenseDraftInput
import com.example.data.repository.ExpenseDataSupport
import com.example.data.repository.ReceiptAiRepository
import com.example.ui.components.icon
import com.example.ui.theme.HeroAmberGlow
import com.example.ui.viewmodel.ScanUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanAndReviewSheet(
    scanState: ScanUiState,
    favoriteCurrencies: Set<String> = emptySet(),
    onDismiss: () -> Unit,
    onImageSelected: (Uri) -> Unit,
    onStartManual: () -> Unit,
    onSaveDraft: (ExpenseDraftInput, String?, Uri?) -> Unit
) {
    if (scanState is ScanUiState.Idle) return

    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraPermissionDenied by remember { mutableStateOf(false) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUriString?.let { Uri.parse(it) }
        pendingCameraUriString = null
        if (success && uri != null) {
            onImageSelected(uri)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraPermissionDenied = false
            val uri = createTempReceiptUri(context)
            pendingCameraUriString = uri.toString()
            takePictureLauncher.launch(uri)
        } else {
            cameraPermissionDenied = true
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onImageSelected(uri)
        }
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImageSelected(uri)
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (scanState !is ScanUiState.Saving) {
                onDismiss()
            }
        },
        sheetState = sheetState,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false)
    ) {
        val sheetView = LocalView.current
        val density = LocalDensity.current
        val imeBottom = WindowInsets.ime.getBottom(density)
        val keyboardController = LocalSoftwareKeyboardController.current

        BackHandler(enabled = true) {
            val rootImeVisible = ViewCompat.getRootWindowInsets(sheetView)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            resolveSheetBackAction(
                isImeVisible = imeBottom > 0 || rootImeVisible,
                isSaving = scanState is ScanUiState.Saving,
                onHideKeyboard = { keyboardController?.hide() },
                onDismissSheet = onDismiss
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            when (scanState) {
                ScanUiState.Idle -> Unit

                ScanUiState.PickingSource -> {
                    Text(
                        text = stringResource(R.string.scan_sheet_title),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Captura o elige un ticket para que la IA extraiga los datos al instante.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))

                    if (cameraPermissionDenied) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.padding(bottom = 12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.camera_permission_denied),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SourceActionCard(
                            icon = Icons.Rounded.CameraAlt,
                            title = stringResource(R.string.scan_option_camera),
                            subtitle = stringResource(R.string.scan_option_camera_desc),
                            highlighted = true,
                            testTag = "source_camera_button",
                            onClick = {
                                val hasPermission = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPermission) {
                                    val uri = createTempReceiptUri(context)
                                    pendingCameraUriString = uri.toString()
                                    takePictureLauncher.launch(uri)
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            }
                        )
                        SourceActionCard(
                            icon = Icons.Rounded.PhotoLibrary,
                            title = stringResource(R.string.scan_option_gallery),
                            subtitle = stringResource(R.string.scan_option_gallery_desc),
                            highlighted = false,
                            testTag = "source_gallery_button",
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                        SourceActionCard(
                            icon = Icons.Rounded.PictureAsPdf,
                            title = stringResource(R.string.scan_option_pdf),
                            subtitle = stringResource(R.string.scan_option_pdf_desc),
                            highlighted = false,
                            testTag = "source_pdf_button",
                            onClick = {
                                pdfPickerLauncher.launch(arrayOf("application/pdf"))
                            }
                        )
                        SourceActionCard(
                            icon = Icons.Rounded.EditNote,
                            title = stringResource(R.string.scan_option_manual),
                            subtitle = stringResource(R.string.scan_option_manual_desc),
                            highlighted = false,
                            testTag = "source_manual_button",
                            onClick = onStartManual
                        )
                    }
                }

                is ScanUiState.Analyzing -> {
                    AnalyzingReceiptView(previewUri = scanState.previewUri)
                }

                is ScanUiState.Error -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No se pudo completar el análisis",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Text(
                                text = scanState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onStartManual,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Carga manual")
                            }
                            if (scanState.previewUri != null) {
                                Button(
                                    onClick = { onImageSelected(scanState.previewUri) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_retry))
                                }
                            }
                        }
                    }
                }

                is ScanUiState.Reviewing -> {
                    ReceiptReviewForm(
                        initialDraft = scanState.draft,
                        previewUri = scanState.previewUri,
                        isEditing = scanState.editingExpenseId != null,
                        isSaving = false,
                        favoriteCurrencies = favoriteCurrencies,
                        onSave = { updated ->
                            onSaveDraft(updated, scanState.editingExpenseId, scanState.previewUri)
                        }
                    )
                }

                is ScanUiState.Saving -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Guardando en la nube...",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    highlighted: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (highlighted) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (highlighted) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (highlighted) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AnalyzingReceiptView(previewUri: Uri) {
    val infiniteTransition = rememberInfiniteTransition(label = "scan_beam")
    val beamProgress by infiniteTransition.animateFloat(
        initialValue = 0.1f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "beam_y"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            ReceiptPreviewMedia(
                previewUri = previewUri,
                contentDescription = "Vista previa del recibo",
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val y = size.height * beamProgress
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            HeroAmberGlow.copy(alpha = 0.45f),
                            Color.Transparent
                        ),
                        startY = (y - 36f).coerceAtLeast(0f),
                        endY = (y + 36f).coerceAtMost(size.height)
                    )
                )
                drawLine(
                    color = HeroAmberGlow,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 6f
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
            Text(
                text = stringResource(R.string.scan_analyzing),
                style = MaterialTheme.typography.titleMedium
            )
        }
        Text(
            text = stringResource(R.string.scan_analyzing_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ReceiptReviewForm(
    initialDraft: ExpenseDraftInput,
    previewUri: Uri?,
    isEditing: Boolean,
    isSaving: Boolean,
    favoriteCurrencies: Set<String> = emptySet(),
    onSave: (ExpenseDraftInput) -> Unit
) {
    var merchantName by remember(initialDraft) { mutableStateOf(initialDraft.merchantName) }
    var totalText by remember(initialDraft) {
        mutableStateOf(
            if (initialDraft.totalAmount > 0.0) String.format(Locale.US, "%.2f", initialDraft.totalAmount) else ""
        )
    }
    var taxText by remember(initialDraft) {
        mutableStateOf(
            if (initialDraft.taxAmount > 0.0) String.format(Locale.US, "%.2f", initialDraft.taxAmount) else ""
        )
    }
    var subtotalText by remember(initialDraft) {
        mutableStateOf(
            if (initialDraft.subtotalAmount > 0.0) String.format(Locale.US, "%.2f", initialDraft.subtotalAmount) else ""
        )
    }
    var currency by remember(initialDraft) {
        mutableStateOf(
            CurrencyCatalog.normalizeCode(initialDraft.currency)
                .ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE }
        )
    }
    var receiptDate by remember(initialDraft) { mutableStateOf(initialDraft.receiptDate) }
    var selectedCategory by remember(initialDraft) { mutableStateOf(initialDraft.category) }
    var projectTag by remember(initialDraft) { mutableStateOf(initialDraft.projectTag) }
    var deductible by remember(initialDraft) { mutableStateOf(initialDraft.deductible) }
    var notes by remember(initialDraft) { mutableStateOf(initialDraft.notes) }
    val lineItems = remember(initialDraft) {
        mutableStateListOf<String>().apply { addAll(initialDraft.lineItemsSummary) }
    }
    var newLineItem by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (isEditing) "Editar gasto" else "Verificar recibo",
            style = MaterialTheme.typography.headlineSmall
        )

        if (previewUri != null) {
            ReceiptPreviewMedia(
                previewUri = previewUri,
                contentDescription = "Vista previa del recibo escaneado",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(MaterialTheme.shapes.medium)
            )
        }

        if (!initialDraft.confidenceNote.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.small
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = initialDraft.confidenceNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        OutlinedTextField(
            value = merchantName,
            onValueChange = { merchantName = it.take(120) },
            label = { Text("Comercio o proveedor *") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("form_merchant_input")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = totalText,
                onValueChange = { totalText = it },
                label = { Text("Total *") },
                placeholder = { Text("0.00") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("form_total_input")
            )
            OutlinedTextField(
                value = taxText,
                onValueChange = { taxText = it },
                label = { Text("IVA / Imp.") },
                placeholder = { Text("0.00") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("form_tax_input")
            )
        }

        CurrencyDropdownField(
            selectedCurrency = currency,
            favoriteCurrencies = favoriteCurrencies,
            onCurrencySelected = { currency = it }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = receiptDate,
                onValueChange = { receiptDate = it.take(10) },
                label = { Text("Fecha (AAAA-MM-DD) *") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("form_date_input")
            )
            OutlinedTextField(
                value = projectTag,
                onValueChange = { projectTag = it.take(60) },
                label = { Text("Proyecto / Cliente") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("form_project_input")
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Categoría",
                style = MaterialTheme.typography.titleSmall
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ExpenseCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.labelEs) },
                        leadingIcon = {
                            Icon(
                                imageVector = cat.icon(),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("form_category_${cat.name}")
                    )
                }
            }
            val selectedExamples = selectedCategory.examplesEs
            Text(
                text = if (selectedExamples != null) {
                    "Incluye: $selectedExamples"
                } else {
                    "Tip: Servicios incluye UTE, Antel, agua e internet"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (selectedExamples != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.testTag("form_category_hint")
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            shape = MaterialTheme.shapes.small
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gasto deducible de impuestos",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Se incluirá en el resumen deducible",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = deductible,
                    onCheckedChange = { deductible = it },
                    modifier = Modifier.testTag("form_deductible_switch")
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Conceptos (${lineItems.size}/25)",
                style = MaterialTheme.typography.titleSmall
            )
            lineItems.forEachIndexed { index, item ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { lineItems.removeAt(index) }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Quitar concepto",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            if (lineItems.size < 25) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newLineItem,
                        onValueChange = { newLineItem = it.take(120) },
                        placeholder = { Text("Agregar concepto (ej. Cable 10m • $15)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val trimmed = newLineItem.trim()
                            if (trimmed.isNotEmpty()) {
                                lineItems.add(trimmed)
                                newLineItem = ""
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Agregar concepto")
                    }
                }
            }
        }

        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it.take(500) },
            label = { Text("Notas opcionales") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("form_notes_input")
        )

        if (!validationError.isNullOrBlank()) {
            Text(
                text = validationError.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        Button(
            onClick = {
                val parsedTotal = ExpenseDataSupport.parseDecimalAmount(totalText)
                val parsedTax = if (taxText.isBlank()) {
                    0.0
                } else {
                    ExpenseDataSupport.parseDecimalAmount(taxText)
                }
                val parsedSubtotal = ExpenseDataSupport.parseDecimalAmount(subtotalText)
                    ?: ((parsedTotal ?: 0.0) - (parsedTax ?: 0.0)).coerceAtLeast(0.0)

                when {
                    merchantName.isBlank() -> {
                        validationError = "Ingresa el nombre del comercio."
                    }
                    parsedTotal == null || !parsedTotal.isFinite() || parsedTotal < 0.0 || parsedTotal > 10_000_000.0 -> {
                        validationError = "Ingresa un importe total válido."
                    }
                    parsedTax == null || !parsedTax.isFinite() || parsedTax < 0.0 || parsedTax > 10_000_000.0 -> {
                        validationError = "El impuesto no puede ser negativo."
                    }
                    !ExpenseDataSupport.isValidIsoDate(receiptDate) -> {
                        validationError = "La fecha debe seguir el formato AAAA-MM-DD."
                    }
                    else -> {
                        validationError = null
                        onSave(
                            ExpenseDraftInput(
                                merchantName = merchantName.trim(),
                                totalAmount = parsedTotal,
                                taxAmount = parsedTax,
                                subtotalAmount = parsedSubtotal,
                                currency = currency.ifBlank { CurrencyCatalog.DEFAULT_CURRENCY_CODE },
                                category = selectedCategory,
                                receiptDate = receiptDate.trim(),
                                projectTag = projectTag.trim(),
                                deductible = deductible,
                                notes = notes.trim(),
                                lineItemsSummary = lineItems.toList(),
                                source = initialDraft.source,
                                confidenceNote = initialDraft.confidenceNote
                            )
                        )
                    }
                }
            },
            enabled = !isSaving,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("form_save_button")
        ) {
            Text(
                text = if (isEditing) stringResource(R.string.action_update) else stringResource(R.string.action_save)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CurrencyDropdownField(
    selectedCurrency: String,
    favoriteCurrencies: Set<String>,
    onCurrencySelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val partitioned = remember(favoriteCurrencies, selectedCurrency) {
        CurrencyCatalog.partitionForDropdown(favoriteCurrencies, selectedCurrency)
    }
    val selectedOption = CurrencyCatalog.findByCode(selectedCurrency)
    val displayText = if (selectedOption != null) {
        "${selectedOption.code} — ${selectedOption.nameEs}"
    } else {
        "$selectedCurrency — Código conservado"
    }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = displayText,
            onValueChange = {},
            readOnly = true,
            label = { Text("Moneda") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            singleLine = true,
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
                .testTag("form_currency_dropdown")
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            if (partitioned.outsideCatalogCode != null) {
                val outsideCode = partitioned.outsideCatalogCode
                Text(
                    text = "Código actual",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                DropdownMenuItem(
                    text = { Text("$outsideCode — Código conservado") },
                    onClick = {
                        onCurrencySelected(outsideCode)
                        expanded = false
                    },
                    modifier = Modifier.testTag("currency_option_$outsideCode")
                )
                HorizontalDivider()
            }

            if (partitioned.favorites.isNotEmpty()) {
                Text(
                    text = "Favoritas",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("currency_dropdown_favorites_header")
                )
                partitioned.favorites.forEach { option ->
                    DropdownMenuItem(
                        text = { Text("${option.code} — ${option.nameEs}") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            onCurrencySelected(option.code)
                            expanded = false
                        },
                        modifier = Modifier.testTag("currency_option_${option.code}")
                    )
                }
                HorizontalDivider()
            }

            if (partitioned.remainingAll.isNotEmpty()) {
                Text(
                    text = "Todas",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("currency_dropdown_all_header")
                )
                partitioned.remainingAll.forEach { option ->
                    DropdownMenuItem(
                        text = { Text("${option.code} — ${option.nameEs}") },
                        onClick = {
                            onCurrencySelected(option.code)
                            expanded = false
                        },
                        modifier = Modifier.testTag("currency_option_${option.code}")
                    )
                }
            }
        }
    }
}

internal fun resolveSheetBackAction(
    isImeVisible: Boolean,
    isSaving: Boolean,
    onHideKeyboard: () -> Unit,
    onDismissSheet: () -> Unit
) {
    when {
        isImeVisible -> onHideKeyboard()
        !isSaving -> onDismissSheet()
    }
}

private sealed interface PreviewMediaResult {
    data object Loading : PreviewMediaResult
    data object ImageUri : PreviewMediaResult
    data class PdfPreview(val bitmap: Bitmap?) : PreviewMediaResult
}

@Composable
private fun ReceiptPreviewMedia(
    previewUri: Uri,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val previewState by produceState<PreviewMediaResult>(
        initialValue = PreviewMediaResult.Loading,
        key1 = previewUri
    ) {
        value = withContext(Dispatchers.IO) {
            if (ReceiptAiRepository.isPdfUri(context, previewUri)) {
                PreviewMediaResult.PdfPreview(renderPdfFirstPage(context, previewUri))
            } else {
                PreviewMediaResult.ImageUri
            }
        }
    }

    when (val state = previewState) {
        PreviewMediaResult.Loading,
        PreviewMediaResult.ImageUri -> {
            AsyncImage(
                model = previewUri,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = modifier
            )
        }

        is PreviewMediaResult.PdfPreview -> {
            Box(
                modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (state.bitmap != null) {
                    Image(
                        bitmap = state.bitmap.asImageBitmap(),
                        contentDescription = contentDescription,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureAsPdf,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "Factura PDF",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureAsPdf,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "PDF",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}

private fun renderPdfFirstPage(context: Context, uri: Uri): Bitmap? {
    return try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount <= 0) return null
                renderer.openPage(0).use { page ->
                    val maxWidth = 960
                    val scale = if (page.width > 0) (maxWidth.toFloat() / page.width).coerceAtMost(2f) else 1f
                    val width = (page.width * scale).toInt().coerceAtLeast(1)
                    val height = (page.height * scale).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    android.graphics.Canvas(bitmap).drawColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    } catch (_: Exception) {
        null
    }
}

private fun createTempReceiptUri(context: Context): Uri {
    val capturesDir = File(context.cacheDir, "captures").apply { mkdirs() }
    val imageFile = File(capturesDir, "receipt_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        imageFile
    )
}
