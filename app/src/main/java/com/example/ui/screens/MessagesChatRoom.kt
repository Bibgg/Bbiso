package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.ui.theme.AccentPurple
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun createCameraImageUri(context: Context): Uri {
    val dir = File(context.cacheDir, "bbiso_chat_photos").apply { mkdirs() }
    val file = File(dir, "photo_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

@Composable
internal fun ChatRoomScreen(
    chat: ChatUiModel,
    messages: androidx.compose.runtime.snapshots.SnapshotStateList<ChatMessageUiModel>,
    animType: BgAnimType,
    palette: BgPalette,
    onBack: () -> Unit,
    onAudioCall: () -> Unit,
    onVideoCall: () -> Unit,
    onOpenBgPicker: () -> Unit,
    onSendText: suspend (String) -> Unit,
    onSendPhoto: suspend (String, String) -> Unit
) {
    var input by rememberSaveable(chat.id) { mutableStateOf("") }
    var showAttach by rememberSaveable(chat.id) { mutableStateOf(false) }
    var isRecording by rememberSaveable(chat.id) { mutableStateOf(false) }
    var fullscreenPhotoUri by rememberSaveable(chat.id) { mutableStateOf<String?>(null) }
    var pendingPhotoUri by rememberSaveable(chat.id) { mutableStateOf<String?>(null) }
    var sendingPhoto by rememberSaveable(chat.id) { mutableStateOf(false) }
    var showPhotoEditor by rememberSaveable(chat.id) { mutableStateOf(false) }
    val theme = themeFor(chat.name)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var feedback by remember(chat.id) { mutableStateOf<String?>(null) }
    var cameraTempUri by remember(chat.id) { mutableStateOf<Uri?>(null) }

    fun showFb(msg: String) { feedback = msg }

    LaunchedEffect(feedback) {
        if (feedback != null) { delay(2200); feedback = null }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            try { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            pendingPhotoUri = it.toString(); showFb("Photo ready to send")
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            try { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            val (name, _) = readOpenableMeta(context, it)
            showFb("File sharing is not supported in chat yet ($name)")
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = cameraTempUri
        if (taken && uri != null) { pendingPhotoUri = uri.toString(); showFb("Photo captured") }
        else showFb("Photo not captured")
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val uri = createCameraImageUri(context); cameraTempUri = uri; cameraLauncher.launch(uri)
        } else showFb("Camera permission denied")
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            scope.launch {
                runCatching { onSendText("📍 Current location shared") }
                    .onSuccess { showFb("Location shared") }
                    .onFailure { showFb(it.message ?: "Location could not be sent") }
            }
        } else showFb("Location permission denied")
    }
    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching { onSendText("👤 Contact shared") }
                    .onSuccess { showFb("Contact shared") }
                    .onFailure { showFb(it.message ?: "Contact could not be sent") }
            }
        }
    }

    val canSend = input.isNotBlank() || pendingPhotoUri != null

    Box(Modifier.fillMaxSize()) {
        AnimatedMessagesBackground(animType, palette)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.22f)))

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Surface(color = PitchBlack.copy(alpha = 0.94f), shadowElevation = 4.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary) }
                    ColorfulAvatar(chat.name, 40.dp, showOnline = chat.isOnline)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(chat.name, color = theme.nameColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (chat.isOnline) "Online · Auto-deletes in ${chat.daysLeft}d" else "Auto-deletes in ${chat.daysLeft}d",
                            color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onAudioCall) { Icon(Icons.Default.Call, "Audio call", tint = theme.nameColor) }
                    IconButton(onClick = onVideoCall) { Icon(Icons.Default.Videocam, "Video call", tint = theme.nameColor) }
                    IconButton(onClick = onOpenBgPicker) { Icon(Icons.Default.Palette, "Background", tint = AccentPurple) }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        msg = msg,
                        peerTheme = theme,
                        onSavePhoto = { saveImageToGallery(context, it.photoUri) },
                        onOpenFile = { showFb("Opening ${it.fileName ?: "file"}…") },
                        onSaveFile = { saveAttachmentToDownloads(context, it) },
                        onOpenPhoto = { fullscreenPhotoUri = it }
                    )
                }
            }

            AnimatedVisibility(visible = feedback != null, enter = fadeIn(), exit = fadeOut()) {
                feedback?.let { text ->
                    Box(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
                        Text(text, color = TextPrimary, fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(CardCharcoal.copy(alpha = 0.95f))
                                .border(1.dp, theme.nameColor.copy(alpha = 0.45f), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 6.dp))
                    }
                }
            }

            pendingPhotoUri?.let { uriStr ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp)).background(CardCharcoal.copy(alpha = 0.96f))
                        .border(1.dp, theme.nameColor.copy(alpha = 0.5f), RoundedCornerShape(14.dp)).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(model = uriStr, contentDescription = "Selected photo",
                        modifier = Modifier.size(54.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Photo attached", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Tap Edit or add a caption below", color = TextSecondary, fontSize = 11.sp)
                    }
                    Text("Edit", color = theme.nameColor, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(theme.nameColor.copy(alpha = 0.14f))
                            .clickable { showPhotoEditor = true }.padding(horizontal = 10.dp, vertical = 6.dp))
                    Spacer(Modifier.width(6.dp))
                    IconButton(onClick = { pendingPhotoUri = null }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, "Remove photo", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (isRecording) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp)).background(Color(0xFF3B1219).copy(alpha = 0.95f))
                    .border(1.dp, Color(0xFFFB7185).copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFB7185)))
                    Spacer(Modifier.width(8.dp))
                    Text("Voice recording is not supported in chat yet", color = Color(0xFFFDA4AF), fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text("Cancel", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { isRecording = false }.padding(horizontal = 6.dp))
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(CardCharcoal.copy(alpha = 0.95f))
                        .border(1.dp, theme.nameColor.copy(alpha = 0.45f), CircleShape)
                        .clickable { showAttach = !showAttach },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (showAttach) Icons.Default.Close else Icons.Default.Add, "Attach", tint = theme.nameColor)
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(24.dp))
                        .background(CardCharcoal.copy(alpha = 0.95f))
                        .border(1.dp, theme.nameColor.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
                        cursorBrush = SolidColor(theme.nameColor),
                        maxLines = 4,
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (input.isEmpty()) Text(if (pendingPhotoUri != null) "Add a caption…" else "Message…", color = TextMuted, fontSize = 14.sp)
                            inner()
                        }
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(if (canSend || isRecording) Brush.linearGradient(listOf(theme.avatarStart, theme.avatarEnd)) else Brush.linearGradient(listOf(CardCharcoal, CardCharcoal)))
                        .border(1.dp, theme.nameColor.copy(alpha = 0.4f), CircleShape)
                        .clickable(enabled = !sendingPhoto) {
                            if (canSend) {
                                val photo = pendingPhotoUri
                                val caption = input.trim()
                                if (photo != null && !sendingPhoto) {
                                    scope.launch {
                                        sendingPhoto = true
                                        runCatching { onSendPhoto(photo, caption) }
                                            .onSuccess { pendingPhotoUri = null; input = ""; showFb("Photo sent") }
                                            .onFailure { showFb(it.message ?: "Photo could not be sent") }
                                        sendingPhoto = false
                                    }
                                } else if (caption.isNotBlank()) {
                                    scope.launch {
                                        runCatching { onSendText(caption) }
                                            .onSuccess { input = "" }
                                            .onFailure { showFb(it.message ?: "Message could not be sent") }
                                    }
                                }
                            } else isRecording = !isRecording
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (canSend) Icons.AutoMirrored.Filled.Send else if (isRecording) Icons.AutoMirrored.Filled.Send else Icons.Default.Mic,
                        if (canSend) "Send" else "Voice message",
                        tint = if (canSend || isRecording) Color.Black else theme.nameColor,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        if (showAttach) {
            AttachmentSheet(
                theme = theme,
                onDismiss = { showAttach = false },
                onPick = { kind ->
                    showAttach = false
                    when (kind) {
                        "gallery" -> photoPicker.launch("image/*")
                        "camera" -> cameraPermission.launch(android.Manifest.permission.CAMERA)
                        "file" -> filePicker.launch(arrayOf("*/*"))
                        "location" -> locationPermission.launch(android.Manifest.permission.ACCESS_FINE_LOCATION)
                        "contacts" -> {
                            try { contactPicker.launch(null) } catch (e: Exception) {
                                showFb("Contacts picker unavailable")
                            }
                        }
                    }
                }
            )
        }
        if (showPhotoEditor && pendingPhotoUri != null) {
            PhotoEditorSheet(photoUri = pendingPhotoUri!!, accent = theme.nameColor,
                onDismiss = { showPhotoEditor = false },
                onApply = { editedUri -> pendingPhotoUri = editedUri; showPhotoEditor = false; showFb("Photo updated") })
        }
        if (fullscreenPhotoUri != null) {
            FullscreenPhotoViewer(uriStr = fullscreenPhotoUri!!, accent = theme.nameColor, onClose = { fullscreenPhotoUri = null },
                onSave = { if (saveImageToGallery(context, fullscreenPhotoUri)) showFb("Saved to gallery") else showFb("Could not save photo") })
        }
    }
}

internal data class ChatMessageUiModel(
    val id: String,
    val text: String? = null,
    val isPhoto: Boolean = false,
    val photoUri: String? = null,
    val isFile: Boolean = false,
    val fileName: String? = null,
    val fileSize: String? = null,
    val isMine: Boolean,
    val time: String = ""
)

internal fun saveImageToGallery(context: Context, uriStr: String?): Boolean {
    if (uriStr == null) return false
    return try {
        val uri = Uri.parse(uriStr)
        val bitmap = if (uri.scheme == "http" || uri.scheme == "https") {
            val bytes = java.net.URL(uriStr).openStream().use { it.readBytes() }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } else {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        } ?: return false
        val values = android.content.ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "bbiso_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/Bbiso")
            }
        }
        val outUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        context.contentResolver.openOutputStream(outUri)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        true
    } catch (_: Exception) { false }
}

internal fun readOpenableMeta(context: Context, uri: Uri): Pair<String, String> {
    var name = uri.lastPathSegment ?: "attachment"
    var sizeBytes = -1L
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                if (si >= 0 && !c.isNull(si)) sizeBytes = c.getLong(si)
            }
        }
    } catch (_: Exception) { }
    val sizeLabel = when {
        sizeBytes <= 0L -> "File"
        sizeBytes < 1024L -> "$sizeBytes B"
        sizeBytes < 1024L * 1024L -> "${sizeBytes / 1024L} KB"
        else -> String.format("%.1f MB", sizeBytes / (1024f * 1024f))
    }
    return name to sizeLabel
}

internal fun saveAttachmentToDownloads(context: Context, msg: ChatMessageUiModel): Boolean {
    val raw = msg.fileUri ?: return false
    val fileName = msg.fileName ?: "bbiso_file_${System.currentTimeMillis()}"
    return try {
        val uri = Uri.parse(raw)
        val input = if (uri.scheme == "http" || uri.scheme == "https") java.net.URL(raw).openStream()
        else context.contentResolver.openInputStream(uri) ?: return false
        input.use { inp ->
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val values = android.content.ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/Bbiso")
                }
                val dst = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
                context.contentResolver.openOutputStream(dst)?.use { out -> inp.copyTo(out) }
            } else {
                val dir = File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "Bbiso").apply { mkdirs() }
                FileOutputStream(File(dir, fileName)).use { out -> inp.copyTo(out) }
            }
        }
        true
    } catch (_: Exception) { false }
}

private suspend fun loadBitmapForEdit(context: Context, uriStr: String): Bitmap? = withContext(Dispatchers.IO) {
    try {
        val uri = Uri.parse(uriStr)
        val raw = if (uri.scheme == "http" || uri.scheme == "https") {
            val bytes = java.net.URL(uriStr).openStream().use { it.readBytes() }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } else {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        } ?: return@withContext null
        val maxDim = 1280
        val scale = minOf(1f, maxDim.toFloat() / maxOf(raw.width, raw.height).coerceAtLeast(1))
        if (scale < 1f) Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true) else raw
    } catch (_: Exception) { null }
}

private fun renderEditedBitmap(source: Bitmap, rotationDeg: Float, brightness: Float, caption: String): Bitmap {
    val matrix = android.graphics.Matrix().apply { postRotate(rotationDeg) }
    val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    val out = rotated.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = android.graphics.Canvas(out)
    if (kotlin.math.abs(brightness) > 0.01f) {
        val delta = brightness * 90f
        val cm = android.graphics.ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, delta, 0f, 1f, 0f, 0f, delta, 0f, 0f, 1f, 0f, delta, 0f, 0f, 0f, 1f, 0f))
        canvas.drawPaint(android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(cm) })
    }
    if (caption.isNotBlank()) {
        val textSize = (out.width * 0.045f).coerceIn(28f, 64f)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE; this.textSize = textSize; setShadowLayer(6f, 0f, 3f, android.graphics.Color.BLACK)
        }
        canvas.drawText(caption, textSize * 0.6f, out.height - textSize * 0.9f, paint)
    }
    return out
}

private suspend fun saveEditedToCache(context: Context, bmp: Bitmap): String? = withContext(Dispatchers.IO) {
    try {
        val dir = File(context.cacheDir, "bbiso_chat_photos").apply { mkdirs() }
        val file = File(dir, "edited_${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file).toString()
    } catch (_: Exception) { null }
}

@Composable
internal fun PhotoEditorSheet(photoUri: String, accent: Color, onDismiss: () -> Unit, onApply: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var baseBmp by remember(photoUri) { mutableStateOf<Bitmap?>(null) }
    var rotation by remember(photoUri) { mutableFloatStateOf(0f) }
    var brightness by remember(photoUri) { mutableFloatStateOf(0f) }
    var overlayText by remember(photoUri) { mutableStateOf("") }
    LaunchedEffect(photoUri) { baseBmp = loadBitmapForEdit(context, photoUri) }
    val previewImg: ImageBitmap? = remember(baseBmp, rotation, brightness, overlayText) {
        baseBmp?.let { renderEditedBitmap(it, rotation, brightness, overlayText).asImageBitmap() }
    }
    Box(Modifier.fillMaxSize().background(Color(0xF209090D)).clickable(onClick = onDismiss)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(16.dp).clickable(enabled = false) {},
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Edit photo", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("Cancel", color = TextSecondary, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
                Spacer(Modifier.width(6.dp))
                Text("Done", color = accent, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                    val src = baseBmp ?: return@clickable
                    scope.launch { saveEditedToCache(context, renderEditedBitmap(src, rotation, brightness, overlayText))?.let(onApply) }
                }.padding(8.dp))
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                if (previewImg != null) Image(bitmap = previewImg, contentDescription = "Preview", modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Fit)
                else Text("Loading preview…", color = TextSecondary)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Rotate 90°", color = TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .background(CardCharcoal).clickable { rotation = (rotation + 90f) % 360f }.padding(vertical = 10.dp))
                Text("Brighter", color = TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .background(CardCharcoal).clickable { brightness = (brightness + 0.25f).coerceAtMost(0.75f) }.padding(vertical = 10.dp))
                Text("Reset", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    .background(CardCharcoal).clickable { rotation = 0f; brightness = 0f; overlayText = "" }.padding(horizontal = 12.dp, vertical = 10.dp))
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = overlayText, onValueChange = { overlayText = it }, singleLine = true,
                placeholder = { Text("Text on photo (optional)", color = TextMuted) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun FullscreenPhotoViewer(uriStr: String, accent: Color, onClose: () -> Unit, onSave: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onClose)) {
        AsyncImage(model = uriStr, contentDescription = "Photo", modifier = Modifier.fillMaxSize().clickable(enabled = false) {}, contentScale = ContentScale.Fit)
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = onClose, modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))) {
                Icon(Icons.Default.Close, "Close", tint = Color.White)
            }
            Button(onClick = onSave, colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.Black)) {
                Icon(Icons.Default.Download, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Save", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun AttachmentSheet(theme: UserColorTheme, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onDismiss), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp).clip(RoundedCornerShape(24.dp))
            .background(CardCharcoal).border(1.dp, theme.nameColor.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
            .padding(18.dp).clickable(enabled = false) {}) {
            Text("Share in chat", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                AttachTile(Icons.Default.PhotoLibrary, "Gallery", theme.nameColor) { onPick("gallery") }
                AttachTile(Icons.Default.Videocam, "Camera", theme.nameColor) { onPick("camera") }
                AttachTile(Icons.Default.AttachFile, "File", theme.nameColor) { onPick("file") }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                AttachTile(Icons.Default.LocationOn, "Location", theme.nameColor) { onPick("location") }
                AttachTile(Icons.Default.Contacts, "Contacts", theme.nameColor) { onPick("contacts") }
            }
        }
    }
}

@Composable
private fun AttachTile(icon: ImageVector, label: String, accent: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(8.dp)) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)).border(1.dp, accent.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center) { Icon(icon, label, tint = accent) }
        Spacer(Modifier.height(6.dp)); Text(label, color = TextSecondary, fontSize = 12.sp)
    }
}

@Composable
internal fun ChatMessageBubble(
    msg: ChatMessageUiModel,
    peerTheme: UserColorTheme,
    onSavePhoto: (ChatMessageUiModel) -> Boolean,
    onOpenFile: (ChatMessageUiModel) -> Unit,
    onSaveFile: (ChatMessageUiModel) -> Boolean,
    onOpenPhoto: (String) -> Unit = {}
) {
    val align = if (msg.isMine) Alignment.CenterEnd else Alignment.CenterStart
    val bubbleBg = if (msg.isMine) Brush.linearGradient(listOf(peerTheme.avatarStart.copy(alpha = 0.34f), peerTheme.avatarEnd.copy(alpha = 0.24f)))
    else Brush.linearGradient(listOf(CardCharcoal.copy(alpha = 0.94f), CardCharcoal.copy(alpha = 0.88f)))
    val borderColor = if (msg.isMine) peerTheme.nameColor.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f)
    val context = LocalContext.current
    var savedNote by remember(msg.id) { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxWidth(), contentAlignment = align) {
        Column(Modifier.widthIn(max = 290.dp).clip(RoundedCornerShape(16.dp)).background(bubbleBg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp)).padding(10.dp)) {
            if (msg.isPhoto) {
                if (msg.photoUri != null) {
                    AsyncImage(model = msg.photoUri, contentDescription = "Photo",
                        modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(10.dp)).clickable { onOpenPhoto(msg.photoUri) },
                        contentScale = ContentScale.Crop)
                } else {
                    Box(Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(listOf(peerTheme.avatarStart.copy(alpha = 0.45f), peerTheme.avatarEnd.copy(alpha = 0.35f)))),
                        contentAlignment = Alignment.Center) { Text("Photo attachment", color = TextPrimary, fontWeight = FontWeight.SemiBold) }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(savedNote ?: "Photo", color = TextSecondary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Text("Save", color = peerTheme.nameColor, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(peerTheme.nameColor.copy(alpha = 0.15f))
                            .clickable { savedNote = if (onSavePhoto(msg)) "Saved to gallery" else "Save failed" }.padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
            if (msg.isFile) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onOpenFile(msg) }) {
                    Icon(Icons.Default.Description, null, tint = peerTheme.nameColor, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(msg.fileName ?: "attachment.bin", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(savedNote ?: (msg.fileSize ?: "File"), color = TextSecondary, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Open", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.1f))
                            .clickable { onOpenFile(msg) }.padding(horizontal = 8.dp, vertical = 3.dp))
                    Text("Save", color = peerTheme.nameColor, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(peerTheme.nameColor.copy(alpha = 0.15f))
                            .clickable { savedNote = if (onSaveFile(msg)) "Saved to Downloads" else "Save failed" }.padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
            msg.text?.let { Text(it, color = TextPrimary, fontSize = 14.sp) }
            Spacer(Modifier.height(3.dp))
            Text(msg.time, color = TextMuted, fontSize = 10.sp, modifier = Modifier.align(Alignment.End))
        }
    }
}

@Composable
internal fun BgStylePicker(animType: BgAnimType, palette: BgPalette, onAnimChange: (BgAnimType) -> Unit, onPaletteChange: (BgPalette) -> Unit, onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(onClick = onDismiss), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp).clip(RoundedCornerShape(24.dp))
            .background(CardCharcoal).border(1.dp, AccentPurple.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
            .padding(18.dp).clickable(enabled = false) {}) {
            Text("Chat background", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text("Motion", color = TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(BgAnimType.RAINBOW_FLOW to "Flow", BgAnimType.AURORA_WAVE to "Wave", BgAnimType.SOFT_PULSE to "Pulse").forEach { (type, label) ->
                    val selected = animType == type
                    Text(label, color = if (selected) Color.Black else TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (selected) AccentPurple else PitchBlack.copy(alpha = 0.7f))
                            .clickable { onAnimChange(type) }.padding(vertical = 9.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Colors", color = TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BgPalette.entries.forEach { pal ->
                    val selected = palette == pal
                    Text(pal.name.lowercase().replaceFirstChar { it.uppercase() },
                        color = if (selected) Color.Black else TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (selected) AccentPurple else PitchBlack.copy(alpha = 0.7f))
                            .clickable { onPaletteChange(pal) }.padding(vertical = 9.dp))
                }
            }
        }
    }
}

@Composable
internal fun AnimatedMessagesBackground(animType: BgAnimType, palette: BgPalette) {
    val colors = paletteColors(palette)
    Canvas(Modifier.fillMaxSize()) {
        drawRect(PitchBlack)
        val w = size.width
        val h = size.height
        val base = when (animType) {
            BgAnimType.RAINBOW_FLOW -> 0.35f
            BgAnimType.AURORA_WAVE -> 0.55f
            BgAnimType.SOFT_PULSE -> 0.25f
        }
        colors.forEachIndexed { idx, col ->
            val angle = base + idx * 1.4f
            val cx = w * (0.25f + 0.5f * ((cos(angle.toDouble()).toFloat() + 1f) * 0.5f))
            val cy = h * (0.2f + 0.6f * ((sin((angle * 0.8f).toDouble()).toFloat() + 1f) * 0.5f))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(col.copy(alpha = 0.28f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = maxOf(w, h) * 0.55f
                ),
                radius = maxOf(w, h) * 0.55f,
                center = Offset(cx, cy)
            )
        }
    }
}
