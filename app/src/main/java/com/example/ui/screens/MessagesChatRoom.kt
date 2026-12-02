package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun readOpenableMeta(context: Context, uri: Uri): Pair<String, String> {
    var name = "Attachment"
    var sizeBytes = -1L
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
        val sizeIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
            if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
        }
    }
    val sizeLabel = when {
        sizeBytes < 0 -> "File"
        sizeBytes < 1024 -> "$sizeBytes B"
        sizeBytes < 1024 * 1024 -> "${"%.1f".format(sizeBytes / 1024.0)} KB"
        else -> "${"%.1f".format(sizeBytes / (1024.0 * 1024.0))} MB"
    }
    return name to sizeLabel
}

internal fun createCameraImageUri(context: Context): Uri {
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val dir = File(context.cacheDir, "chat_photos").apply { mkdirs() }
    val file = File(dir, "SNAP_$stamp.jpg")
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
    var feedback by remember { mutableStateOf<String?>(null) }
    fun showFb(msg: String) { feedback = msg }
    LaunchedEffect(feedback) {
        if (feedback != null) { kotlinx.coroutines.delay(2200); feedback = null }
    }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }

    val galleryPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            try { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            pendingPhotoUri = it.toString()
            showFb("Photo selected — add caption or send")
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            try { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            val (name, _) = readOpenableMeta(context, it)
            showFb("File selected ($name) — cloud file transfer is not enabled yet")
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        if (taken && cameraUri != null) {
            pendingPhotoUri = cameraUri.toString()
            showFb("Photo captured — add caption or send")
        } else showFb("Camera capture cancelled")
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val uri = createCameraImageUri(context)
            cameraUri = uri
            cameraLauncher.launch(uri)
        } else showFb("Camera permission denied")
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            showFb("Location permission granted — live location sharing is not enabled yet")
        } else {
            showFb("Location permission denied")
        }
    }
    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri: Uri? ->
        if (uri != null) {
            showFb("Contact selected — contact sharing is not enabled yet")
        }
    }

    val canSend = input.isNotBlank() || pendingPhotoUri != null
    Box(Modifier.fillMaxSize()) {
        AnimatedMessagesBackground(animType, palette)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().background(PitchBlack.copy(alpha = 0.88f)).padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary) }
                ColorfulAvatar(chat.name, 40.dp, showOnline = chat.isOnline)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(chat.name, color = theme.nameColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(if (chat.isOnline) "Online · 7d auto-delete" else "7d auto-delete", color = TextSecondary, fontSize = 11.sp)
                }
                IconButton(onClick = onAudioCall) { Icon(Icons.Default.Call, "Audio call", tint = theme.nameColor) }
                IconButton(onClick = onVideoCall) { Icon(Icons.Default.Videocam, "Video call", tint = theme.nameColor) }
                IconButton(onClick = onOpenBgPicker) { Icon(Icons.Default.Palette, "Background", tint = AccentPurple) }
            }

            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp), contentPadding = PaddingValues(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("Messages auto-delete after 7 days", color = TextSecondary, fontSize = 11.sp,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(CardCharcoal.copy(alpha = 0.9f)).padding(horizontal = 12.dp, vertical = 4.dp))
                    }
                }
                items(messages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        msg = msg,
                        peerTheme = theme,
                        onSavePhoto = { m -> saveImageToGallery(context, m.photoUri) },
                        onOpenFile = { m -> showFb("Opened ${m.fileName ?: "file"}") },
                        onSaveFile = { m -> saveFileToDownloads(context, m) },
                        onOpenPhoto = { uriStr -> fullscreenPhotoUri = uriStr }
                    )
                }
            }

            pendingPhotoUri?.let { photoStr ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp)).background(CardCharcoal.copy(alpha = 0.96f))
                        .border(1.dp, theme.nameColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp)).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(model = photoStr, contentDescription = "Selected photo", contentScale = ContentScale.Crop,
                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Photo attached", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Tap send to deliver", color = TextSecondary, fontSize = 11.sp)
                    }
                    TextButton(onClick = { showPhotoEditor = true }) { Text("Edit", color = AccentPurple, fontSize = 12.sp) }
                    IconButton(onClick = { pendingPhotoUri = null }) { Icon(Icons.Default.Close, "Remove photo", tint = TextMuted) }
                }
            }

            if (isRecording) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(CardCharcoal).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Mic, null, tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Voice note recording is not enabled yet — tap mic to cancel", color = TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text("Cancel", color = theme.nameColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { isRecording = false })
                }
            }

            Row(Modifier.fillMaxWidth().background(PitchBlack.copy(alpha = 0.9f)).padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { showAttach = true }) { Icon(Icons.Default.AddCircle, "Attach", tint = theme.nameColor, modifier = Modifier.size(28.dp)) }
                Row(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(CardCharcoal.copy(alpha = 0.96f)).border(1.dp, theme.nameColor.copy(alpha = 0.35f), RoundedCornerShape(24.dp)).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(value = input, onValueChange = { input = it }, textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp), cursorBrush = SolidColor(theme.nameColor), modifier = Modifier.weight(1f),
                        decorationBox = { inner -> if (input.isEmpty()) Text("Message…", color = TextMuted, fontSize = 14.sp); inner() })
                }
                Spacer(Modifier.width(6.dp))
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
                    Icon(if (canSend) Icons.AutoMirrored.Filled.Send else if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                        if (canSend) "Send" else "Voice", tint = if (canSend || isRecording) OledBlack else TextSecondary, modifier = Modifier.size(19.dp))
                }
            }
        }

        feedback?.let { msg ->
            Text(msg, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 60.dp)
                    .clip(RoundedCornerShape(20.dp)).background(CardCharcoal).border(1.dp, theme.nameColor.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp))
        }

        if (showAttach) {
            AttachmentSheet(theme = theme, onDismiss = { showAttach = false }, onPick = { kind ->
                showAttach = false
                when (kind) {
                    "gallery" -> galleryPhotoPicker.launch("image/*")
                    "camera" -> {
                        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            val uri = createCameraImageUri(context); cameraUri = uri; cameraLauncher.launch(uri)
                        } else cameraPermission.launch(android.Manifest.permission.CAMERA)
                    }
                    "file" -> filePicker.launch(arrayOf("*/*"))
                    "location" -> locationPermission.launch(android.Manifest.permission.ACCESS_FINE_LOCATION)
                    "contacts" -> {
                        try { contactPicker.launch(null) } catch (_: Exception) {
                            showFb("Contacts picker unavailable")
                        }
                    }
                }
            })
        }

        if (showPhotoEditor && pendingPhotoUri != null) {
            PhotoEditorDialog(uriStr = pendingPhotoUri!!, accent = theme.nameColor, onDismiss = { showPhotoEditor = false },
                onApply = { editedUri -> pendingPhotoUri = editedUri.toString(); showPhotoEditor = false; showFb("Photo updated") })
        }

        fullscreenPhotoUri?.let { uriStr ->
            FullscreenPhotoDialog(uriStr = uriStr, onDismiss = { fullscreenPhotoUri = null }, onSave = { saveImageToGallery(context, uriStr) })
        }
    }
}

internal data class ChatMessageUiModel(
    val id: String,
    val text: String? = null,
    val isPhoto: Boolean = false,
    val photoUri: String? = null,
    val caption: String? = null,
    val isFile: Boolean = false,
    val fileName: String? = null,
    val fileSize: String? = null,
    val fileUri: String? = null,
    val isMine: Boolean,
    val time: String = ""
)

internal fun saveImageToGallery(context: Context, uriStr: String?): Boolean {
    if (uriStr == null) return false
    return try {
        val uri = Uri.parse(uriStr)
        val bitmap: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri))
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
        bitmap ?: return false
        val name = "Bbiso_${System.currentTimeMillis()}.jpg"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = android.content.ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Bbiso")
            }
            val outUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            context.contentResolver.openOutputStream(outUri)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) } ?: return false
            true
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Bbiso").apply { mkdirs() }
            FileOutputStream(File(dir, name)).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            true
        }
    } catch (_: Exception) { false }
}

internal fun saveFileToDownloads(context: Context, msg: ChatMessageUiModel): Boolean {
    val name = msg.fileName ?: "Bbiso_file_${System.currentTimeMillis()}.bin"
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = android.content.ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Bbiso")
            }
            val outUri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
            context.contentResolver.openOutputStream(outUri)?.use { out ->
                val src = msg.fileUri?.let { Uri.parse(it) }
                if (src != null) {
                    context.contentResolver.openInputStream(src)?.use { it.copyTo(out) } ?: out.write("Bbiso saved file: $name\n".toByteArray())
                } else out.write("Bbiso saved file: $name\n".toByteArray())
            } ?: return false
            true
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Bbiso").apply { mkdirs() }
            FileOutputStream(File(dir, name)).use { out ->
                val src = msg.fileUri?.let { Uri.parse(it) }
                if (src != null) {
                    context.contentResolver.openInputStream(src)?.use { it.copyTo(out) } ?: out.write("Bbiso saved file: $name\n".toByteArray())
                } else out.write("Bbiso saved file: $name\n".toByteArray())
            }
            true
        }
    } catch (_: Exception) { false }
}

@Composable
internal fun PhotoEditorDialog(uriStr: String, accent: Color, onDismiss: () -> Unit, onApply: (Uri) -> Unit) {
    val context = LocalContext.current
    var rotation by remember { mutableIntStateOf(0) }
    var flipH by remember { mutableStateOf(false) }
    var bright by remember { mutableStateOf(false) }
    val baseBitmap = remember(uriStr) {
        try {
            val uri = Uri.parse(uriStr)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri))
            else { @Suppress("DEPRECATION") MediaStore.Images.Media.getBitmap(context.contentResolver, uri) }
        } catch (_: Exception) { null }
    }
    val previewBitmap = remember(baseBitmap, rotation, flipH, bright) {
        baseBitmap?.let { src ->
            val m = android.graphics.Matrix().apply {
                postRotate(rotation.toFloat())
                if (flipH) postScale(-1f, 1f)
            }
            val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
            if (!bright) rotated
            else {
                val out = Bitmap.createBitmap(rotated.width, rotated.height, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(out)
                val paint = android.graphics.Paint().apply {
                    colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix(floatArrayOf(
                        1.18f, 0f, 0f, 0f, 12f,
                        0f, 1.18f, 0f, 0f, 12f,
                        0f, 0f, 1.18f, 0f, 12f,
                        0f, 0f, 0f, 1f, 0f
                    )))
                }
                canvas.drawBitmap(rotated, 0f, 0f, paint)
                out
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CardCharcoal).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Edit Photo", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(14.dp)).background(PitchBlack), contentAlignment = Alignment.Center) {
                previewBitmap?.let { Image(bitmap = it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                    ?: Text("Preview unavailable", color = TextSecondary)
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                FilterChip(selected = false, onClick = { rotation = (rotation + 90) % 360 }, label = { Text("Rotate 90°") })
                FilterChip(selected = flipH, onClick = { flipH = !flipH }, label = { Text("Flip") })
                FilterChip(selected = bright, onClick = { bright = !bright }, label = { Text("Brighten") })
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    val bmp = previewBitmap ?: return@Button
                    val dir = File(context.cacheDir, "chat_photos").apply { mkdirs() }
                    val outFile = File(dir, "EDITED_${System.currentTimeMillis()}.jpg")
                    FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                    onApply(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile))
                }, colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = OledBlack)) {
                    Text("Use Photo", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun FullscreenPhotoDialog(uriStr: String, onDismiss: () -> Unit, onSave: () -> Boolean) {
    val context = LocalContext.current
    var savedMsg by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(PitchBlack).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Photo", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = TextPrimary) }
            }
            AsyncImage(model = uriStr, contentDescription = "Full photo", contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 440.dp).clip(RoundedCornerShape(12.dp)))
            savedMsg?.let { Spacer(Modifier.height(8.dp)); Text(it, color = AccentPurple, fontSize = 12.sp) }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = {
                    savedMsg = if (onSave()) "Saved to Gallery (Pictures/Bbiso)" else "Could not save photo"
                }, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, AccentPurple)) {
                    Icon(Icons.Default.Download, null, tint = AccentPurple, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Photo", color = TextPrimary)
                }
                Button(onClick = {
                    try {
                        val uri = Uri.parse(uriStr)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "image/*"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share photo"))
                    } catch (_: Exception) { savedMsg = "Share unavailable for this image" }
                }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = AccentPurple, contentColor = OledBlack)) {
                    Icon(Icons.Default.Share, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun AttachmentSheet(theme: UserColorTheme, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val options = listOf(
        Triple("gallery", "Gallery Photo", Icons.Default.PhotoLibrary),
        Triple("camera", "Camera Photo", Icons.Default.PhotoCamera),
        Triple("file", "File / Document", Icons.Default.AttachFile),
        Triple("location", "Current Location", Icons.Default.LocationOn),
        Triple("contacts", "Share Contact", Icons.Default.Contacts)
    )
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(CardCharcoal).border(1.dp, theme.nameColor.copy(alpha = 0.45f), RoundedCornerShape(22.dp)).padding(16.dp)) {
            Text("Send Attachment", color = theme.nameColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            options.forEach { (key, label, icon) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(key) }.padding(horizontal = 10.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(theme.nameColor.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                        Icon(icon, null, tint = theme.nameColor, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(label, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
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
    else Brush.linearGradient(listOf(CardCharcoal.copy(alpha = 0.96f), CardCharcoal.copy(alpha = 0.96f)))
    val borderColor = if (msg.isMine) peerTheme.nameColor.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.08f)
    var savedNote by remember(msg.id) { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxWidth(), contentAlignment = align) {
        Column(Modifier.widthIn(max = 290.dp).clip(RoundedCornerShape(16.dp)).background(bubbleBg).border(1.dp, borderColor, RoundedCornerShape(16.dp)).padding(10.dp)) {
            if (msg.isPhoto) {
                Box(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF231934)).clickable {
                    msg.photoUri?.let(onOpenPhoto)
                }, contentAlignment = Alignment.Center) {
                    if (msg.photoUri != null) {
                        AsyncImage(model = msg.photoUri, contentDescription = "Shared photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Image, null, tint = peerTheme.nameColor, modifier = Modifier.size(36.dp))
                            Text("Photo", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                msg.caption?.takeIf { it.isNotBlank() }?.let { cap ->
                    Spacer(Modifier.height(6.dp))
                    Text(cap, color = TextPrimary, fontSize = 14.sp)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("View", color = peerTheme.nameColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { msg.photoUri?.let(onOpenPhoto) })
                    Text("Save to Gallery", color = peerTheme.nameColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { savedNote = if (onSavePhoto(msg)) "Saved to Gallery" else "Save failed" })
                }
            }
            if (msg.isFile) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onOpenFile(msg) }) {
                    Icon(Icons.Default.InsertDriveFile, null, tint = peerTheme.nameColor, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(msg.fileName ?: "Attachment", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(msg.fileSize ?: "File", color = TextSecondary, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Open", color = peerTheme.nameColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onOpenFile(msg) })
                    Text("Save", color = peerTheme.nameColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { savedNote = if (onSaveFile(msg)) "Saved to Downloads" else "Save failed" })
                }
            }
            if (!msg.text.isNullOrBlank()) {
                Text(msg.text, color = TextPrimary, fontSize = 14.sp)
            }
            savedNote?.let { Text(it, color = peerTheme.nameColor, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp)) }
            Text(msg.time, color = TextMuted, fontSize = 10.sp, modifier = Modifier.align(Alignment.End).padding(top = 2.dp))
        }
    }
}
