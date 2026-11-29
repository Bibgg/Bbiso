package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.auth.AuthValidation
import com.example.data.firebase.HandleValidationState
import com.example.ui.components.UserAvatar
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.DarkBorder
import com.example.ui.theme.DarkSurfaceLow
import com.example.ui.theme.DarkSurfaceMedium
import com.example.ui.theme.LikeMagenta
import com.example.ui.theme.OledBlack
import com.example.ui.theme.RepostGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.ProfileViewModel
import kotlinx.coroutines.delay

/**
 * Full-screen "Edit profile" in the style of Instagram/Threads:
 * photo (change / remove), name, @username with live availability, bio counter and private account.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileScreen(
    viewModel: ProfileViewModel,
    onClose: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val profile = state.userProfile

    var name by rememberSaveable(profile.uid) { mutableStateOf(profile.getEffectiveDisplayName()) }
    var username by rememberSaveable(profile.uid) { mutableStateOf(profile.username) }
    var bio by rememberSaveable(profile.uid) { mutableStateOf(profile.bio) }
    var privateAccount by rememberSaveable(profile.uid) { mutableStateOf(profile.private_account) }
    var handleState by remember { mutableStateOf<HandleValidationState>(HandleValidationState.Idle) }
    var showPhotoSheet by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    val hasChanges = name.trim() != profile.getEffectiveDisplayName() ||
        AuthValidation.normalizeHandle(username) != profile.username ||
        bio.trim() != profile.bio ||
        privateAccount != profile.private_account
    val usernameChanged = AuthValidation.normalizeHandle(username) != profile.username
    val canSave = hasChanges && !state.isSaving &&
        AuthValidation.nameError(name) == null &&
        AuthValidation.bioError(bio) == null &&
        (!usernameChanged || handleState is HandleValidationState.Available)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) viewModel.uploadProfilePhoto(uri)
    }

    LaunchedEffect(username) {
        if (!usernameChanged) {
            handleState = HandleValidationState.Idle
            return@LaunchedEffect
        }
        delay(400)
        viewModel.validateHandle(username).collect { handleState = it }
    }

    fun requestClose() {
        if (hasChanges) confirmDiscard = true else onClose()
    }

    BackHandler { requestClose() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            IconButton(onClick = { requestClose() }) {
                Icon(Icons.Default.Close, contentDescription = "Cancel", tint = TextPrimary)
            }
            Text("Edit profile", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (state.isSaving) {
                CircularProgressIndicator(color = CyberCyan, modifier = Modifier.padding(end = 16.dp).size(22.dp), strokeWidth = 2.dp)
            } else {
                TextButton(
                    onClick = { viewModel.saveProfile(name, username, bio, privateAccount, onDone = onClose) },
                    enabled = canSave,
                    modifier = Modifier.testTag("edit_profile_save")
                ) {
                    Text("Save", color = if (canSave) CyberCyan else TextMuted, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }
        HorizontalDivider(color = DarkBorder)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(20.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.clickable { showPhotoSheet = true }) {
                    UserAvatar(imageUrl = profile.avatar_url, name = name, size = 104.dp, showBorder = true)
                    if (state.isUploadingAvatar) {
                        Box(
                            modifier = Modifier.size(104.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator(color = CyberCyan) }
                    }
                }
                TextButton(onClick = { showPhotoSheet = true }, enabled = !state.isUploadingAvatar) {
                    Text("Edit picture", color = CyberCyan, fontWeight = FontWeight.SemiBold)
                }
            }

            state.errorMessage?.let { Banner(it, isError = true) }
            state.message?.let { Banner(it, isError = false) }

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(AuthValidation.MAX_NAME_LENGTH) },
                label = { Text("Name") },
                isError = AuthValidation.nameError(name) != null,
                supportingText = AuthValidation.nameError(name)?.let { { Text(it, color = LikeMagenta) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth().testTag("edit_display_name_input"),
                shape = RoundedCornerShape(14.dp),
                colors = editFieldColors()
            )
            Spacer(Modifier.height(8.dp))
            val (usernameHint, usernameColor) = when (val s = handleState) {
                is HandleValidationState.Available -> "@${s.handle} is available" to RepostGreen
                is HandleValidationState.Taken -> "@${s.handle} is already taken" to LikeMagenta
                is HandleValidationState.Invalid -> s.reason to LikeMagenta
                HandleValidationState.Checking -> "Checking…" to TextSecondary
                HandleValidationState.Idle -> "Your profile link: bbiso.app/@${AuthValidation.normalizeHandle(username)}" to TextMuted
            }
            OutlinedTextField(
                value = username,
                onValueChange = { username = AuthValidation.normalizeHandle(it).take(AuthValidation.MAX_HANDLE_LENGTH) },
                label = { Text("Username") },
                prefix = { Text("@", color = TextSecondary) },
                trailingIcon = {
                    when (handleState) {
                        is HandleValidationState.Available -> Icon(Icons.Default.CheckCircle, null, tint = RepostGreen)
                        is HandleValidationState.Taken, is HandleValidationState.Invalid -> Icon(Icons.Default.Error, null, tint = LikeMagenta)
                        HandleValidationState.Checking -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = CyberCyan)
                        HandleValidationState.Idle -> Unit
                    }
                },
                isError = handleState is HandleValidationState.Taken || handleState is HandleValidationState.Invalid,
                supportingText = { Text(usernameHint, color = usernameColor) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth().testTag("edit_username_input"),
                shape = RoundedCornerShape(14.dp),
                colors = editFieldColors()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it.take(AuthValidation.MAX_BIO_LENGTH) },
                label = { Text("Bio") },
                minLines = 3,
                maxLines = 5,
                supportingText = {
                    Text("${bio.length}/${AuthValidation.MAX_BIO_LENGTH}", color = TextMuted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().testTag("edit_bio_input"),
                shape = RoundedCornerShape(14.dp),
                colors = editFieldColors()
            )
            Spacer(Modifier.height(16.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(DarkSurfaceLow)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Private account", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Only your followers can see your posts", color = TextMuted, fontSize = 12.sp)
                }
                Switch(
                    checked = privateAccount,
                    onCheckedChange = { privateAccount = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = OledBlack, checkedTrackColor = CyberCyan),
                    modifier = Modifier.testTag("edit_private_switch")
                )
            }
            Spacer(Modifier.height(40.dp))
        }
    }

    if (showPhotoSheet) {
        ModalBottomSheet(onDismissRequest = { showPhotoSheet = false }, containerColor = DarkSurfaceMedium) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text(
                    "Profile picture",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                )
                SheetAction(Icons.Default.Image, "Choose from gallery", TextPrimary) {
                    showPhotoSheet = false
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                if (profile.avatar_url.isNotBlank()) {
                    SheetAction(Icons.Default.Delete, "Remove current picture", LikeMagenta) {
                        showPhotoSheet = false
                        viewModel.removeProfilePhoto()
                    }
                }
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?", color = TextPrimary) },
            text = { Text("Your edits won't be saved.", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onClose() }) { Text("Discard", color = LikeMagenta) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing", color = TextPrimary) }
            },
            containerColor = DarkSurfaceLow
        )
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Icon(icon, contentDescription = null, tint = color)
        Spacer(Modifier.width(16.dp))
        Text(label, color = color, fontSize = 16.sp)
    }
}

@Composable
private fun Banner(text: String, isError: Boolean) {
    val color = if (isError) LikeMagenta else RepostGreen
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(12.dp)
    ) {
        Icon(if (isError) Icons.Default.Error else Icons.Default.CheckCircle, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = TextPrimary, fontSize = 13.sp)
    }
}

@Composable
private fun editFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = CyberCyan,
    unfocusedBorderColor = DarkBorder,
    errorBorderColor = LikeMagenta,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = CyberCyan,
    unfocusedLabelColor = TextSecondary,
    cursorColor = CyberCyan
)
