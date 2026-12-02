package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ui.theme.OledBlack
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.launch

private val FeedbackBg = Color(0xF2201630)
private val FeedbackBorder = Color(0xFFA855F7)
private val FeedbackText = Color(0xFFF5E9FF)

internal fun readOpenableMeta(context: Context, uri: Uri): Pair<String, String> {
    var name: String? = null
    var sizeBytes: Long = -1L
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (ni >= 0) name = c.getString(ni)
                if (si >= 0 && !c.isNull(si)) sizeBytes = c.getLong(si)
            }
        }
    } catch (_: Exception) { }
    if (name.isNullOrBlank()) {
        name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "file"
        if (name.startsWith("msf:") || name.all { it.isDigit() || it == '-' }) name = "attachment"
    }
    if (sizeBytes < 0L) {
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                }
                sizeBytes = total
            }
        } catch (_: Exception) { }
    }
    val sizeLabel = when {
        sizeBytes < 0L -> "—"
        sizeBytes < 1024L -> "$sizeBytes B"
        sizeBytes < 1024L * 1024L -> String.format("%.1f KB", sizeBytes / 1024.0)
        else -> String.format("%.1f MB", sizeBytes / (1024.0 * 1024.0))
    }
    return name!! to sizeLabel
}

internal fun createCameraImageUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    val file = File(dir, "cam_${System.currentTimeMillis()}.jpg")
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
    val snackbar = remember { SnackbarHostState() }

    fun showFb(msg: String) {
        scope.launch { snackbar.showSnackbar(msg) }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri?.let {
            try { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            pendingPhotoUri = it.toString()
            showFb("Photo ready — tap Send when you’re ready")
        }
    }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            try { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            val (name, sizeLabel) = readOpenableMeta(context, it)
            messages.add(ChatMessageUiModel(id = "f${System.currentTimeMillis()}", isFile = true, fileName = name, fileSize = sizeLabel, fileUri = it.toString(), isMine = true, time = "Now"))
            showFb("File attached: $name")
        }
    }
    var pendingCameraUri by rememberSaveable(chat.id) { mutableStateOf<Uri?>(null) }
    val takePictureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            pendingPhotoUri = uri.toString()
            showFb("Photo ready — tap Send when you’re ready")
        } else showFb("Camera capture cancelled")
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            try {
                val uri = createCameraImageUri(context)
                pendingCameraUri = uri
                takePictureLauncher.launch(uri)
            } catch (e: Exception) {
                e.printStackTrace()
                showFb("Could not open camera")
            }
        } else showFb("Camera permission denied")
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        messages.add(ChatMessageUiModel(id = "loc${System.currentTimeMillis()}", text = if (granted) "📍 Current location shared" else "📍 Location (permission denied — demo pin)", isMine = true, time = "Now"))
        showFb(if (granted) "Location shared" else "Location permission denied — demo message added")
    }
    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri: Uri? ->
        if (uri != null) {
            messages.add(ChatMessageUiModel(id = "ct${System.currentTimeMillis()}", text = "👤 Contact shared", isMine = true, time = "Now"))
            showFb("Contact attached")
        }
    }

    Box(Modifier.fillMaxSize()) {
        AnimatedMessagesBackground(animType, palette)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().background(Color(0xF216161E))
                    .border(1.dp, theme.nameColor.copy(alpha = 0.3f))
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary) }
                ColorfulAvatar(chat.name, 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(chat.name, color = theme.nameColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (chat.isOnline) "Online · ${chat.daysLeft}d left" else "${chat.daysLeft}d left", color = TextMuted, fontSize = 11.sp)
                }
                IconButton(onClick = onOpenBgPicker) { Icon(Icons.Default.Palette, "Background", tint = theme.nameColor) }
                IconButton(onClick = onAudioCall) { Icon(Icons.Default.Call, "Audio call", tint = theme.nameColor) }
                IconButton(onClick = onVideoCall) { Icon(Icons.Default.Videocam, "Video call", tint = theme.nameColor) }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                    items(messages, key = { it.id }) { msg ->
                        ChatMessageBubble(
                            msg = msg,
                            peerTheme = theme,
                            onSavePhoto = { m ->
                val saved = saveImageToGallery(context, m.photoUri)
                showFb(if (saved) "Saved to Phone ✓" else "Could not save photo")
                saved
            },
                            onOpenFile = { m -> openUri(context, m.fileUri, m.fileName); showFb("Opening ${m.fileName ?: "file"}…") },
                            onSaveFile = { m ->
                val saved = saveFileToDownloads(context, m.fileUri, m.fileName)
                showFb(if (saved) "Saved to Downloads ✓" else "Could not save file")
                saved
            },
                            onOpenPhoto = { uri -> fullscreenPhotoUri = uri }
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
                SnackbarHost(
                    hostState = snackbar,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 10.dp)
                ) { data ->
                    Snackbar(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .border(1.dp, FeedbackBorder.copy(alpha = 0.65f), RoundedCornerShape(14.dp)),
                        containerColor = FeedbackBg,
                        contentColor = FeedbackText,
                        actionContentColor = AccentPurple,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(data.visuals.message, color = FeedbackText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().background(Color(0xF516161E))
                    .border(1.dp, theme.nameColor.copy(alpha = 0.2f))
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                pendingPhotoUri?.let { draft ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF21172F)).border(1.dp, theme.nameColor.copy(alpha = 0.5f), RoundedCornerShape(14.dp)).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(model = Uri.parse(draft), contentDescription = "Photo draft",
                            modifier = Modifier.size(58.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Photo ready to send", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("Edit photo", color = theme.nameColor, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { showPhotoEditor = true }.padding(top = 5.dp))
                        }
                        IconButton(onClick = { pendingPhotoUri = null }) { Icon(Icons.Default.Close, "Remove photo", tint = Color.White) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .background(if (showAttach) theme.nameColor.copy(alpha = 0.25f) else PitchBlack)
                            .border(1.dp, theme.nameColor.copy(alpha = 0.45f), CircleShape)
                            .clickable { showAttach = !showAttach },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(if (showAttach) Icons.Default.Close else Icons.Default.Add, "Attach", tint = theme.nameColor, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(PitchBlack).border(1.dp, DarkBorder, CircleShape)
                            .clickable { galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.Image, "Gallery", tint = TextSecondary, modifier = Modifier.size(18.dp)) }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(PitchBlack).border(1.dp, DarkBorder, CircleShape)
                            .clickable { cameraPermission.launch(android.Manifest.permission.CAMERA) },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.PhotoCamera, "Camera", tint = TextSecondary, modifier = Modifier.size(18.dp)) }
                    Spacer(Modifier.width(6.dp))
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(PitchBlack)
                            .border(1.dp, theme.nameColor.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicTextField(
                            value = input, onValueChange = { input = it }, singleLine = true,
                            textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(theme.nameColor), modifier = Modifier.weight(1f),
                            decorationBox = { inner -> if (input.isEmpty()) Text("Message…", color = TextMuted, fontSize = 14.sp); inner() }
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    val canSend = input.isNotBlank() || pendingPhotoUri != null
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
                            when { canSend -> Icons.AutoMirrored.Filled.Send; isRecording -> Icons.Default.Stop; else -> Icons.Default.Mic },
                            if (canSend) "Send" else "Voice",
                            tint = if (canSend || isRecording) OledBlack else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (isRecording) {
                    Spacer(Modifier.height(6.dp))
                    Text("● Recording… tap stop (demo)", color = Color(0xFFEF4444), fontSize = 12.sp)
                }
            }
        }

        if (showAttach) {
            AttachmentSheet(theme = theme, onDismiss = { showAttach = false }, onPick = { kind ->
                showAttach = false
                when (kind) {
                    "gallery" -> galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    "camera" -> cameraPermission.launch(android.Manifest.permission.CAMERA)
                    "file" -> fileLauncher.launch(arrayOf("*/*"))
                    "audio" -> { isRecording = true; showFb("Voice note — demo UI") }
                    "location" -> locationPermission.launch(android.Manifest.permission.ACCESS_FINE_LOCATION)
                    "contacts" -> {
                        try { contactPicker.launch(null) } catch (e: Exception) {
                            messages.add(ChatMessageUiModel(id = "ct${System.currentTimeMillis()}", text = "👤 Contact shared (demo)", isMine = true, time = "Now"))
                            showFb("Contacts picker unavailable — demo item added")
                        }
                    }
                    "translate" -> showFb("Translate — UI only (coming soon)")
                }
            })
        }

        fullscreenPhotoUri?.let { uriStr ->
            FullScreenPhotoPreview(
                photoUri = uriStr,
                onDismiss = { fullscreenPhotoUri = null },
                onSave = { showFb(if (saveImageToGallery(context, uriStr)) "Saved to Phone ✓" else "Could not save photo") }
            )
        }
        if (showPhotoEditor && pendingPhotoUri != null) {
            PhotoEditOverlay(
                photoUri = pendingPhotoUri!!,
                onDismiss = { showPhotoEditor = false },
                onApply = { resultUri -> pendingPhotoUri = resultUri; showPhotoEditor = false; showFb("Photo edit applied") },
                onError = { showFb("Could not edit photo") }
            )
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
    val isMine: Boolean = false,
    val time: String = ""
)

internal fun saveImageToGallery(context: Context, uriStr: String?): Boolean {
    if (uriStr == null) return false
    return try {
        val src = Uri.parse(uriStr)
        val resolver = context.contentResolver
        val mime = resolver.getType(src) ?: "image/jpeg"
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Bbiso_${System.currentTimeMillis()}.$extension")
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val outUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        val input = resolver.openInputStream(src) ?: run {
            resolver.delete(outUri, null, null)
            return false
        }
        val output = resolver.openOutputStream(outUri) ?: run {
            input.close()
            resolver.delete(outUri, null, null)
            return false
        }
        input.use { source -> output.use { target -> source.copyTo(target) } }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val published = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            if (resolver.update(outUri, published, null, null) <= 0) {
                resolver.delete(outUri, null, null)
                return false
            }
        }
        true
    } catch (e: Exception) {
        e.printStackTrace()
        false
    }
}

internal fun saveFileToDownloads(context: Context, uriStr: String?, fileName: String?): Boolean {
    if (uriStr.isNullOrBlank()) return false
    val resolver = context.contentResolver
    var destination: Uri? = null
    return try {
        val source = Uri.parse(uriStr)
        val name = fileName?.takeIf { it.isNotBlank() && !it.startsWith("msf:") }
            ?: "Bbiso_${System.currentTimeMillis()}.bin"
        val mime = resolver.getType(source) ?: "application/octet-stream"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Downloads.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Files.getContentUri("external")
        }
        destination = resolver.insert(collection, values) ?: return false
        val input = resolver.openInputStream(source)
            ?: throw IllegalStateException("Unable to read selected file")
        val output = resolver.openOutputStream(destination!!)
            ?: throw IllegalStateException("Unable to write Downloads file")
        input.use { sourceStream -> output.use { targetStream -> sourceStream.copyTo(targetStream) } }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val publish = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            if (resolver.update(destination!!, publish, null, null) <= 0) {
                throw IllegalStateException("Unable to publish Downloads file")
            }
        }
        true
    } catch (e: Exception) {
        destination?.let { try { resolver.delete(it, null, null) } catch (_: Exception) { } }
        e.printStackTrace()
        false
    }
}

internal fun openUri(context: Context, uriStr: String?, fileName: String?) {
    if (uriStr == null) {
        Toast.makeText(context, "Sample ${fileName ?: "file"} — no real URI (demo)", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val uri = Uri.parse(uriStr)
        val mime = context.contentResolver.getType(uri) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open with"))
    } catch (e: Exception) {
        Toast.makeText(context, "No app can open this file", Toast.LENGTH_SHORT).show()
    }
}

@Composable
internal fun AttachmentSheet(theme: UserColorTheme, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val items = listOf(
        Triple("gallery", "Gallery", Icons.Default.Image),
        Triple("camera", "Camera", Icons.Default.PhotoCamera),
        Triple("file", "File", Icons.Default.InsertDriveFile),
        Triple("audio", "Audio", Icons.Default.Mic),
        Triple("location", "Location", Icons.Default.LocationOn),
        Triple("contacts", "Contacts", Icons.Default.Person),
        Triple("translate", "Translate", Icons.Default.Language)
    )
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable { onDismiss() }) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(Color(0xFF16161E))
                .border(1.dp, theme.nameColor.copy(alpha = 0.4f), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .clickable(enabled = false) {}
                .padding(20.dp)
                .navigationBarsPadding()
        ) {
            Text("Attach", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("Photos & files auto-delete after 7 days", color = TextMuted, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            items.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { (id, label, icon) ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(72.dp).clip(RoundedCornerShape(14.dp)).clickable { onPick(id) }.padding(vertical = 8.dp)
                        ) {
                            Box(
                                Modifier.size(52.dp).clip(CircleShape).background(PitchBlack)
                                    .border(1.dp, theme.nameColor.copy(alpha = 0.45f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) { Icon(icon, label, tint = theme.nameColor, modifier = Modifier.size(24.dp)) }
                            Spacer(Modifier.height(6.dp))
                            Text(label, color = TextSecondary, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.width(72.dp)) }
                }
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(PitchBlack)
                    .border(1.dp, DarkBorder, RoundedCornerShape(14.dp)).clickable { onDismiss() }.padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) { Text("Cancel", color = TextSecondary, fontSize = 14.sp) }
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
    val bg = if (msg.isMine) Color(0xE6A855F7) else Color(0xF216161E)
    val border = if (msg.isMine) AccentPurple else peerTheme.nameColor.copy(alpha = 0.5f)
    val context = LocalContext.current
    var photoSaved by remember(msg.id) { mutableStateOf(false) }
    var fileSaved by remember(msg.id) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth(), contentAlignment = align) {
        Column(
            Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(16.dp)).background(bg)
                .border(1.dp, border, RoundedCornerShape(16.dp)).padding(10.dp)
        ) {
            when {
                msg.isPhoto -> {
                    var photoLoadFailed by remember(msg.id, msg.photoUri) { mutableStateOf(false) }
                    Box(
                        Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF09090D))
                            .clickable { msg.photoUri?.takeIf { it.isNotBlank() }?.let { onOpenPhoto(it) } }
                    ) {
                        if (!msg.photoUri.isNullOrBlank() && !photoLoadFailed) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(Uri.parse(msg.photoUri))
                                    .crossfade(true)
                                    .allowHardware(true)
                                    .build(),
                                contentDescription = "Chat photo preview",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                                onError = { photoLoadFailed = true }
                            )
                        } else {
                            Box(
                                Modifier.fillMaxSize().background(Color(0xFF20202A)),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.BrokenImage, null, tint = Color(0xFFD8D8E2), modifier = Modifier.size(34.dp))
                                    Text(
                                        if (msg.photoUri.isNullOrBlank()) "Photo unavailable" else "Couldn’t load photo",
                                        color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium
                                    )
                                    Text("Tap to retry preview", color = Color(0xFFBFC0CC), fontSize = 11.sp)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.clip(RoundedCornerShape(8.dp))
                                .background(if (msg.isMine) Color.Black.copy(alpha = 0.25f) else peerTheme.nameColor.copy(alpha = 0.2f))
                                .border(1.dp, if (msg.isMine) Color.White.copy(alpha = 0.5f) else peerTheme.nameColor.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .clickable { if (!photoSaved) photoSaved = onSavePhoto(msg) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(if (photoSaved) "Saved to Phone ✓" else "Save to Phone", color = if (msg.isMine) Color.White else peerTheme.nameColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("7d auto-delete", color = if (msg.isMine) Color.White.copy(alpha = 0.75f) else TextMuted, fontSize = 11.sp)
                    }
                    msg.caption?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, color = Color.White, fontSize = 14.sp, lineHeight = 18.sp)
                    }
                }
                msg.isFile -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(PitchBlack)
                                .border(1.dp, if (msg.isMine) Color.White.copy(alpha = 0.35f) else peerTheme.nameColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.InsertDriveFile, null, tint = if (msg.isMine) Color.White else peerTheme.nameColor, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(msg.fileName ?: "File", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${msg.fileSize ?: "—"} · 7d auto-delete", color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.2f))
                                .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                .clickable { onOpenFile(msg) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text("Open", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                        Box(
                            Modifier.clip(RoundedCornerShape(8.dp)).background(PitchBlack)
                                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                                .clickable { if (!fileSaved) fileSaved = onSaveFile(msg) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text(if (fileSaved) "Saved to Downloads ✓" else "Save", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
                    }
                }
                else -> Text(msg.text.orEmpty(), color = Color.White, fontSize = 14.sp, lineHeight = 18.sp)
            }
            Spacer(Modifier.height(4.dp))
            Text(msg.time, color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp, modifier = Modifier.align(Alignment.End))
        }
    }
}

@Composable
private fun PhotoEditOverlay(
    photoUri: String,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit,
    onError: () -> Unit
) {
    val context = LocalContext.current
    var rotation by remember(photoUri) { mutableIntStateOf(0) }
    var squareCrop by remember(photoUri) { mutableStateOf(false) }
    var filter by remember(photoUri) { mutableIntStateOf(0) }
    var zoom by remember(photoUri) { mutableFloatStateOf(1f) }
    var pan by remember(photoUri) { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().background(Color(0xFF08080D)).statusBarsPadding().navigationBarsPadding()) {
        AsyncImage(
            model = Uri.parse(photoUri), contentDescription = "Photo editor preview",
            modifier = Modifier.fillMaxSize().padding(16.dp)
                .pointerInput(photoUri) {
                    detectTransformGestures { _, delta, factor, _ ->
                        zoom = (zoom * factor).coerceIn(1f, 4f)
                        pan = if (zoom == 1f) Offset.Zero else pan + delta
                    }
                }
                .graphicsLayer(scaleX = zoom, scaleY = zoom, translationX = pan.x, translationY = pan.y, rotationZ = rotation.toFloat()),
            contentScale = ContentScale.Fit
        )
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Cancel", color = Color.White, modifier = Modifier.clickable(onClick = onDismiss).padding(12.dp))
            Text("Photo Studio", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("Apply", color = Color(0xFFE9D5FF), fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(22.dp)).background(Color(0xFF54227B)).clickable {
                    val saved = exportChatPhoto(context, Uri.parse(photoUri), rotation, filter, squareCrop)
                    if (saved != null) onApply(saved) else onError()
                }.padding(horizontal = 18.dp, vertical = 10.dp))
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xEE171720)).padding(14.dp)) {
            Text("Pinch to zoom · drag to position", color = Color(0xFFBFC0CC), fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Text("↻ Rotate", color = Color.White, modifier = Modifier.clickable { rotation = (rotation + 90) % 360 }.padding(10.dp))
                Text(if (squareCrop) "□ Square ✓" else "□ Square crop", color = Color.White, modifier = Modifier.clickable { squareCrop = !squareCrop }.padding(10.dp))
                Text(when(filter) { 0 -> "Original"; 1 -> "B&W"; else -> "Warm" }, color = Color.White,
                    modifier = Modifier.clickable { filter = (filter + 1) % 3 }.padding(10.dp))
                Text("Reset", color = Color(0xFFD8B4FE), modifier = Modifier.clickable { rotation = 0; squareCrop = false; filter = 0; zoom = 1f; pan = Offset.Zero }.padding(10.dp))
            }
        }
    }
}

private fun exportChatPhoto(context: Context, source: Uri, rotation: Int, filter: Int, squareCrop: Boolean): String? {
    var bitmap: Bitmap? = null
    var filtered: Bitmap? = null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // Sample large photos to keep editing memory-safe on low-RAM phones.
        context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        var sample = 1
        while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        bitmap = context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        if (rotation % 360 != 0) {
            val rotated = Bitmap.createBitmap(bitmap!!, 0, 0, bitmap!!.width, bitmap!!.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
            if (rotated !== bitmap) bitmap!!.recycle()
            bitmap = rotated
        }
        if (squareCrop) {
            val edge = minOf(bitmap!!.width, bitmap!!.height)
            val cropped = Bitmap.createBitmap(bitmap!!, (bitmap!!.width-edge)/2, (bitmap!!.height-edge)/2, edge, edge)
            if (cropped !== bitmap) bitmap!!.recycle()
            bitmap = cropped
        }
        val output = if (filter == 0) bitmap!! else Bitmap.createBitmap(bitmap!!.width, bitmap!!.height, Bitmap.Config.ARGB_8888).also { target ->
            val cm = if (filter == 1) ColorMatrix().apply { setSaturation(0f) } else ColorMatrix(floatArrayOf(
                1.08f,0f,0f,0f,12f, 0f,1.02f,0f,0f,4f, 0f,0f,0.92f,0f,0f, 0f,0f,0f,1f,0f
            ))
            Canvas(target).drawBitmap(bitmap!!, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(cm) })
            filtered = target
        }
        val editDir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(editDir, "chat_edit_${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { if (!output.compress(Bitmap.CompressFormat.JPEG, 92, it)) return null }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file).toString()
    } catch (e: Exception) {
        e.printStackTrace()
        null
    } finally {
        filtered?.recycle()
        bitmap?.recycle()
    }
}

@Composable
internal fun FullScreenPhotoPreview(
    photoUri: String,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    val context = LocalContext.current
    var previewLoadFailed by remember(photoUri) { mutableStateOf(false) }
    var zoom by remember(photoUri) { mutableFloatStateOf(1f) }
    var pan by remember(photoUri) { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.97f))
            .statusBarsPadding().navigationBarsPadding()
    ) {
        if (!previewLoadFailed) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(Uri.parse(photoUri)).crossfade(true).build(),
                contentDescription = "Full-screen photo — pinch to zoom",
                modifier = Modifier.fillMaxSize().padding(8.dp)
                    .pointerInput(photoUri) {
                        detectTransformGestures { _, panChange, zoomChange, _ ->
                            zoom = (zoom * zoomChange).coerceIn(1f, 5f)
                            pan = if (zoom <= 1f) Offset.Zero else pan + panChange
                        }
                    }
                    .graphicsLayer(scaleX = zoom, scaleY = zoom, translationX = pan.x, translationY = pan.y),
                contentScale = ContentScale.Fit,
                onError = { previewLoadFailed = true }
            )
        } else {
            Text(
                "Couldn’t load this photo",
                color = Color.White,
                fontSize = 16.sp,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        Row(
            Modifier.align(Alignment.TopEnd).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.clip(RoundedCornerShape(12.dp)).background(FeedbackBg)
                    .border(1.dp, FeedbackBorder.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                    .clickable { onSave() }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text("Save to Phone", color = FeedbackText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(FeedbackBg)
                    .border(1.dp, FeedbackBorder.copy(alpha = 0.7f), CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Close, "Close", tint = FeedbackText)
            }
        }
        Text(
            "Pinch to zoom · drag to move",
            color = Color.White.copy(alpha = 0.5f),
            fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)
        )
    }
}
