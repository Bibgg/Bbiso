package com.example.ui.components.auth

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.auth.AuthErrorMapper
import com.example.data.auth.AuthValidation
import com.example.data.auth.UsernameTakenException
import com.example.data.firebase.HandleValidationState
import com.example.data.firebase.OmniAuthRepository
import com.example.data.firebase.OmniStorageRepository
import com.example.data.model.UserProfile
import com.example.ui.components.UserAvatar
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.DarkBorder
import com.example.ui.theme.DarkSurfaceLow
import com.example.ui.theme.DarkSurfaceMedium
import com.example.ui.theme.LikeMagenta
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.OledBlack
import com.example.ui.theme.RepostGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.UpvoteOrange
import com.example.util.ImageCompressor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

/** Screens of the sign-in and "create your profile" flow. */
private enum class AuthStep { WELCOME, LOGIN, SIGNUP, FORGOT, CHECKING, NAME, USERNAME, PHOTO, BIO }

private val ONBOARDING_STEPS = listOf(AuthStep.NAME, AuthStep.USERNAME, AuthStep.PHOTO, AuthStep.BIO)

/**
 * Modern sign-in + onboarding:
 *  1. Welcome: Google one-tap or email
 *  2. Email login / sign-up with live validation, password strength and friendly errors
 *  3. Returning users with a profile go straight in; new users get a 4-step setup:
 *     name & birthday -> @username (live availability + suggestions) -> photo -> bio
 */
@Composable
fun AuthScreen(
    authRepository: OmniAuthRepository,
    onAuthSuccess: (UserProfile) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val storageRepository = remember { OmniStorageRepository(context) }

    var step by rememberSaveable {
        mutableStateOf(if (authRepository.getCurrentUser() != null) AuthStep.CHECKING else AuthStep.WELCOME)
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var showFieldErrors by remember { mutableStateOf(false) }

    // Credentials
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    // Profile being created
    var fullName by rememberSaveable { mutableStateOf("") }
    var dob by rememberSaveable { mutableStateOf("") }
    var handle by rememberSaveable { mutableStateOf("") }
    var handleState by remember { mutableStateOf<HandleValidationState>(HandleValidationState.Idle) }
    var handleSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var avatarUrl by rememberSaveable { mutableStateOf("") }
    var avatarPreview by remember { mutableStateOf<Uri?>(null) }
    var uploadingAvatar by remember { mutableStateOf(false) }
    var bio by rememberSaveable { mutableStateOf("") }
    var verificationSent by rememberSaveable { mutableStateOf(false) }

    fun go(next: AuthStep) {
        error = null
        info = null
        showFieldErrors = false
        step = next
    }

    fun prefillFromAccount() {
        val user = authRepository.getCurrentUser() ?: return
        if (fullName.isBlank()) fullName = user.displayName.orEmpty()
        if (handle.isBlank()) {
            handle = AuthValidation.handleFromText(user.displayName?.takeIf { it.isNotBlank() } ?: user.email.orEmpty())
        }
        if (avatarUrl.isBlank()) avatarUrl = user.photoUrl?.toString().orEmpty()
    }

    // After any successful sign-in: existing profile -> done, otherwise start onboarding.
    LaunchedEffect(step) {
        if (step != AuthStep.CHECKING) return@LaunchedEffect
        authRepository.fetchCurrentProfile()
            .onSuccess { profile ->
                if (profile != null && profile.username.isNotBlank()) {
                    onAuthSuccess(profile)
                } else {
                    prefillFromAccount()
                    go(AuthStep.NAME)
                }
            }
            .onFailure { e ->
                go(AuthStep.WELCOME)
                error = AuthErrorMapper.messageFor(e)
            }
    }

    // Debounced live username availability check
    LaunchedEffect(handle, step) {
        if (step != AuthStep.USERNAME) return@LaunchedEffect
        handleSuggestions = emptyList()
        if (handle.isBlank()) {
            handleState = HandleValidationState.Idle
            return@LaunchedEffect
        }
        delay(400)
        authRepository.validateHandleInRealTime(handle).collect { state ->
            handleState = state
            if (state is HandleValidationState.Taken) {
                handleSuggestions = authRepository.findAvailableHandles(fullName.ifBlank { state.handle })
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        avatarPreview = uri
        uploadingAvatar = true
        error = null
        scope.launch {
            val result = ImageCompressor.compressForAvatar(context, uri)
                .mapCatching { compressed -> storageRepository.uploadAvatarSync(compressed).getOrThrow() }
            uploadingAvatar = false
            result.onSuccess { url -> avatarUrl = url }
                .onFailure { e ->
                    avatarPreview = null
                    error = AuthErrorMapper.messageFor(e)
                }
        }
    }

    fun afterSignedIn() {
        busy = false
        password = ""
        confirmPassword = ""
        go(AuthStep.CHECKING)
    }

    fun signInWithGoogle() {
        val activity = context as? Activity ?: return
        busy = true
        error = null
        scope.launch {
            authRepository.signInWithGoogle(activity)
                .onSuccess { afterSignedIn() }
                .onFailure { e ->
                    busy = false
                    error = AuthErrorMapper.messageFor(e)
                }
        }
    }

    fun submitLogin() {
        showFieldErrors = true
        if (AuthValidation.emailError(email) != null || password.isEmpty()) return
        busy = true
        error = null
        scope.launch {
            authRepository.signInWithEmailAndPassword(email, password)
                .onSuccess { afterSignedIn() }
                .onFailure { e ->
                    busy = false
                    error = AuthErrorMapper.messageFor(e)
                }
        }
    }

    fun submitSignUp() {
        showFieldErrors = true
        if (AuthValidation.emailError(email) != null ||
            AuthValidation.newPasswordError(password) != null ||
            AuthValidation.confirmPasswordError(password, confirmPassword) != null
        ) return
        busy = true
        error = null
        scope.launch {
            authRepository.createUserWithEmailAndPassword(email, password)
                .onSuccess {
                    verificationSent = authRepository.sendEmailVerification().isSuccess
                    afterSignedIn()
                }
                .onFailure { e ->
                    busy = false
                    error = AuthErrorMapper.messageFor(e)
                }
        }
    }

    fun submitReset() {
        showFieldErrors = true
        if (AuthValidation.emailError(email) != null) return
        busy = true
        error = null
        scope.launch {
            val result = authRepository.sendPasswordResetEmail(email)
            busy = false
            result.onSuccess {
                info = "If an account exists for ${email.trim()}, a reset link is on its way. Check your inbox and spam."
            }.onFailure { e -> error = AuthErrorMapper.messageFor(e) }
        }
    }

    fun finishOnboarding() {
        if (AuthValidation.bioError(bio) != null) return
        busy = true
        error = null
        scope.launch {
            authRepository.registerUserProfileWithHandle(
                username = handle,
                fullName = fullName,
                dob = dob,
                avatarUrl = avatarUrl,
                bio = bio
            ).onSuccess { profile ->
                busy = false
                onAuthSuccess(profile)
            }.onFailure { e ->
                busy = false
                if (e is UsernameTakenException) {
                    go(AuthStep.USERNAME)
                }
                error = AuthErrorMapper.messageFor(e)
            }
        }
    }

    fun back() {
        when (step) {
            AuthStep.WELCOME -> onDismiss()
            AuthStep.LOGIN, AuthStep.SIGNUP -> go(AuthStep.WELCOME)
            AuthStep.FORGOT -> go(AuthStep.LOGIN)
            AuthStep.CHECKING -> Unit
            AuthStep.NAME -> {
                // Leaving setup signs out, so the person can pick a different account.
                scope.launch { authRepository.signOut() }
                go(AuthStep.WELCOME)
            }
            AuthStep.USERNAME -> go(AuthStep.NAME)
            AuthStep.PHOTO -> go(AuthStep.USERNAME)
            AuthStep.BIO -> go(AuthStep.PHOTO)
        }
    }

    BackHandler(enabled = !busy) { back() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OledBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopRow(
                step = step,
                onBack = { if (!busy) back() },
                onClose = { if (!busy) onDismiss() }
            )

            AnimatedContent(
                targetState = step,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "authStep",
                modifier = Modifier.weight(1f)
            ) { current ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 8.dp)
                ) {
                    when (current) {
                        AuthStep.WELCOME -> WelcomeStep(
                            busy = busy,
                            onGoogle = { signInWithGoogle() },
                            onEmailLogin = { go(AuthStep.LOGIN) },
                            onSignUp = { go(AuthStep.SIGNUP) }
                        )

                        AuthStep.LOGIN -> {
                            Title("Welcome back", "Log in with your email and password.")
                            EmailField(email, { email = it; error = null }, showFieldErrors, ImeAction.Next) {
                                focusManager.moveFocus(FocusDirection.Down)
                            }
                            Spacer(Modifier.height(12.dp))
                            PasswordField(
                                value = password,
                                onChange = { password = it; error = null },
                                label = "Password",
                                visible = passwordVisible,
                                onToggleVisible = { passwordVisible = !passwordVisible },
                                errorText = if (showFieldErrors && password.isEmpty()) "Enter your password" else null,
                                imeAction = ImeAction.Done,
                                onIme = { focusManager.clearFocus(); submitLogin() },
                                tag = "auth_password_field"
                            )
                            TextButton(onClick = { go(AuthStep.FORGOT) }, modifier = Modifier.align(Alignment.End)) {
                                Text("Forgot password?", color = CyberCyan, fontSize = 13.sp)
                            }
                            Messages(error, info)
                            PrimaryButton("Log in", busy, tag = "auth_email_submit_btn") { submitLogin() }
                            Spacer(Modifier.height(16.dp))
                            SwitchLink("Don't have an account?", "Sign up") { go(AuthStep.SIGNUP) }
                        }

                        AuthStep.SIGNUP -> {
                            Title("Create your account", "It only takes a minute.")
                            EmailField(email, { email = it; error = null }, showFieldErrors, ImeAction.Next) {
                                focusManager.moveFocus(FocusDirection.Down)
                            }
                            Spacer(Modifier.height(12.dp))
                            PasswordField(
                                value = password,
                                onChange = { password = it; error = null },
                                label = "Password",
                                visible = passwordVisible,
                                onToggleVisible = { passwordVisible = !passwordVisible },
                                errorText = if (showFieldErrors) AuthValidation.newPasswordError(password) else null,
                                imeAction = ImeAction.Next,
                                onIme = { focusManager.moveFocus(FocusDirection.Down) },
                                tag = "auth_password_field"
                            )
                            PasswordStrengthBar(password)
                            Spacer(Modifier.height(12.dp))
                            PasswordField(
                                value = confirmPassword,
                                onChange = { confirmPassword = it; error = null },
                                label = "Confirm password",
                                visible = passwordVisible,
                                onToggleVisible = { passwordVisible = !passwordVisible },
                                errorText = if (showFieldErrors) AuthValidation.confirmPasswordError(password, confirmPassword) else null,
                                imeAction = ImeAction.Done,
                                onIme = { focusManager.clearFocus(); submitSignUp() },
                                tag = "auth_confirm_password_field"
                            )
                            Spacer(Modifier.height(16.dp))
                            Messages(error, info)
                            PrimaryButton("Create account", busy, tag = "auth_signup_btn") { submitSignUp() }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "By signing up you agree to our Terms and Privacy Policy.",
                                color = TextMuted,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(16.dp))
                            SwitchLink("Already have an account?", "Log in") { go(AuthStep.LOGIN) }
                        }

                        AuthStep.FORGOT -> {
                            Title("Reset your password", "Enter your account email and we'll send you a reset link.")
                            EmailField(email, { email = it; error = null; info = null }, showFieldErrors, ImeAction.Done) {
                                focusManager.clearFocus(); submitReset()
                            }
                            Spacer(Modifier.height(16.dp))
                            Messages(error, info)
                            PrimaryButton("Send reset link", busy, tag = "auth_reset_btn") { submitReset() }
                        }

                        AuthStep.CHECKING -> Box(
                            modifier = Modifier.fillMaxWidth().padding(top = 120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = CyberCyan)
                                Spacer(Modifier.height(16.dp))
                                Text("Signing you in…", color = TextSecondary)
                            }
                        }

                        AuthStep.NAME -> {
                            if (verificationSent) {
                                InfoCard(
                                    Icons.Default.MarkEmailRead,
                                    "We sent a verification link to ${authRepository.getCurrentUser()?.email.orEmpty()}. You can keep going and verify later."
                                )
                                Spacer(Modifier.height(16.dp))
                            }
                            Title("What's your name?", "This is how people will see you on Bbiso.")
                            AppTextField(
                                value = fullName,
                                onChange = { fullName = it.take(AuthValidation.MAX_NAME_LENGTH) },
                                label = "Full name",
                                icon = Icons.Default.Person,
                                errorText = if (showFieldErrors) AuthValidation.nameError(fullName) else null,
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Done,
                                onIme = { focusManager.clearFocus() },
                                tag = "onboarding_name_field"
                            )
                            Spacer(Modifier.height(20.dp))
                            BirthdayField(dob = dob, onPicked = { dob = it }, errorText = if (showFieldErrors) AuthValidation.dobError(dob) else null)
                            Text(
                                "Your birthday stays private. It's used to confirm you're ${AuthValidation.MIN_AGE_YEARS} or older.",
                                color = TextMuted,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                            Spacer(Modifier.height(24.dp))
                            Messages(error, info)
                            PrimaryButton("Next", busy = false, tag = "onboarding_name_next") {
                                showFieldErrors = true
                                if (AuthValidation.nameError(fullName) == null && AuthValidation.dobError(dob) == null) {
                                    if (handle.isBlank()) handle = AuthValidation.handleFromText(fullName)
                                    go(AuthStep.USERNAME)
                                }
                            }
                        }

                        AuthStep.USERNAME -> {
                            Title("Choose a username", "You can change it later in Edit profile.")
                            UsernameField(
                                value = handle,
                                onChange = { handle = AuthValidation.normalizeHandle(it).take(AuthValidation.MAX_HANDLE_LENGTH) },
                                state = handleState
                            )
                            if (handleSuggestions.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Text("Available:", color = TextSecondary, fontSize = 12.sp)
                                SuggestionRow(handleSuggestions) { handle = it }
                            }
                            Spacer(Modifier.height(24.dp))
                            Messages(error, info)
                            PrimaryButton(
                                text = "Next",
                                busy = handleState is HandleValidationState.Checking,
                                enabled = handleState is HandleValidationState.Available,
                                tag = "onboarding_username_next"
                            ) { go(AuthStep.PHOTO) }
                        }

                        AuthStep.PHOTO -> {
                            Title("Add a profile photo", "Help friends recognise you. You can change it any time.")
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(150.dp)
                                        .clickable(enabled = !uploadingAvatar) {
                                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        }
                                ) {
                                    UserAvatar(
                                        imageUrl = avatarPreview?.toString() ?: avatarUrl,
                                        name = fullName,
                                        size = 150.dp,
                                        showBorder = true
                                    )
                                    if (uploadingAvatar) {
                                        Box(
                                            modifier = Modifier.size(150.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                                            contentAlignment = Alignment.Center
                                        ) { CircularProgressIndicator(color = CyberCyan) }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(CyberCyan)
                                            .border(3.dp, OledBlack, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.CameraAlt, contentDescription = "Choose photo", tint = OledBlack, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                            Messages(error, info)
                            if (avatarUrl.isBlank()) {
                                PrimaryButton("Choose from gallery", busy = uploadingAvatar, tag = "onboarding_pick_photo") {
                                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                                Spacer(Modifier.height(8.dp))
                                TextButton(onClick = { go(AuthStep.BIO) }, enabled = !uploadingAvatar, modifier = Modifier.fillMaxWidth()) {
                                    Text("Skip for now", color = TextSecondary)
                                }
                            } else {
                                PrimaryButton("Next", busy = uploadingAvatar, tag = "onboarding_photo_next") { go(AuthStep.BIO) }
                                Spacer(Modifier.height(8.dp))
                                TextButton(
                                    onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                    enabled = !uploadingAvatar,
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Change photo", color = CyberCyan) }
                            }
                        }

                        AuthStep.BIO -> {
                            Title("Tell people about yourself", "Optional. Add a short bio to your profile.")
                            OutlinedTextField(
                                value = bio,
                                onValueChange = { bio = it.take(AuthValidation.MAX_BIO_LENGTH) },
                                label = { Text("Bio") },
                                placeholder = { Text("Creator, traveller, coffee lover…", color = TextMuted) },
                                minLines = 3,
                                maxLines = 5,
                                supportingText = {
                                    Text("${bio.length}/${AuthValidation.MAX_BIO_LENGTH}", color = TextMuted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
                                },
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                modifier = Modifier.fillMaxWidth().testTag("onboarding_bio_field"),
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors()
                            )
                            Spacer(Modifier.height(20.dp))
                            ProfilePreviewCard(name = fullName, handle = handle, avatarUrl = avatarUrl, bio = bio)
                            Spacer(Modifier.height(20.dp))
                            Messages(error, info)
                            PrimaryButton("Finish", busy, tag = "onboarding_finish_btn") { finishOnboarding() }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Building blocks
// ---------------------------------------------------------------------------------------------

@Composable
private fun TopRow(step: AuthStep, onBack: () -> Unit, onClose: () -> Unit) {
    val onboardingIndex = ONBOARDING_STEPS.indexOf(step)
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            if (step != AuthStep.WELCOME && step != AuthStep.CHECKING) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
            } else {
                Spacer(Modifier.size(48.dp))
            }
            Spacer(Modifier.weight(1f))
            if (onboardingIndex >= 0) {
                Text("Step ${onboardingIndex + 1} of ${ONBOARDING_STEPS.size}", color = TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.size(48.dp))
            } else {
                IconButton(onClick = onClose, modifier = Modifier.testTag("auth_dismiss_btn")) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }
        }
        if (onboardingIndex >= 0) {
            LinearProgressIndicator(
                progress = { (onboardingIndex + 1f) / ONBOARDING_STEPS.size },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = CyberCyan,
                trackColor = DarkSurfaceMedium
            )
        }
    }
}

@Composable
private fun WelcomeStep(busy: Boolean, onGoogle: () -> Unit, onEmailLogin: () -> Unit, onSignUp: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(40.dp))
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(NeonPurple, CyberCyan))),
            contentAlignment = Alignment.Center
        ) {
            Text("B", color = OledBlack, fontSize = 44.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(24.dp))
        Text("Welcome to Bbiso", color = TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Share videos, photos and stories with friends.",
            color = TextSecondary,
            fontSize = 15.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(48.dp))

        Button(
            onClick = onGoogle,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("google_signin_button"),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
        ) {
            if (busy) {
                CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            } else {
                Text("G", fontWeight = FontWeight.Black, fontSize = 20.sp, color = Color(0xFF4285F4))
                Spacer(Modifier.width(12.dp))
                Text("Continue with Google", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = onSignUp,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("email_signup_button"),
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
        ) {
            Icon(Icons.Default.Email, contentDescription = null, tint = TextPrimary)
            Spacer(Modifier.width(12.dp))
            Text("Sign up with email", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        }
        Spacer(Modifier.height(28.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            HorizontalDivider(modifier = Modifier.weight(1f), color = DarkBorder)
            Text("  or  ", color = TextMuted, fontSize = 12.sp)
            HorizontalDivider(modifier = Modifier.weight(1f), color = DarkBorder)
        }
        Spacer(Modifier.height(16.dp))
        SwitchLink("Already have an account?", "Log in", onEmailLogin)
    }
}

@Composable
private fun Title(title: String, subtitle: String) {
    Spacer(Modifier.height(16.dp))
    Text(title, color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
    Text(subtitle, color = TextSecondary, fontSize = 14.sp)
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = CyberCyan,
    unfocusedBorderColor = DarkBorder,
    errorBorderColor = LikeMagenta,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = CyberCyan,
    unfocusedLabelColor = TextSecondary,
    cursorColor = CyberCyan,
    focusedContainerColor = DarkSurfaceLow,
    unfocusedContainerColor = DarkSurfaceLow
)

@Composable
private fun AppTextField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
    errorText: String?,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    imeAction: ImeAction = ImeAction.Next,
    onIme: () -> Unit = {},
    tag: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = TextSecondary) },
        isError = errorText != null,
        supportingText = errorText?.let { { Text(it, color = LikeMagenta) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization, imeAction = imeAction),
        keyboardActions = KeyboardActions(onAny = { onIme() }),
        modifier = Modifier.fillMaxWidth().testTag(tag),
        shape = RoundedCornerShape(14.dp),
        colors = fieldColors()
    )
}

@Composable
private fun EmailField(value: String, onChange: (String) -> Unit, showErrors: Boolean, imeAction: ImeAction, onIme: () -> Unit) {
    AppTextField(
        value = value,
        onChange = { onChange(it.trim()) },
        label = "Email",
        icon = Icons.Default.Email,
        errorText = if (showErrors) AuthValidation.emailError(value) else null,
        keyboardType = KeyboardType.Email,
        imeAction = imeAction,
        onIme = onIme,
        tag = "auth_email_field"
    )
}

@Composable
private fun PasswordField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    errorText: String?,
    imeAction: ImeAction,
    onIme: () -> Unit,
    tag: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary) },
        trailingIcon = {
            IconButton(onClick = onToggleVisible) {
                Icon(
                    if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (visible) "Hide password" else "Show password",
                    tint = TextSecondary
                )
            }
        },
        isError = errorText != null,
        supportingText = errorText?.let { { Text(it, color = LikeMagenta) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction),
        keyboardActions = KeyboardActions(onAny = { onIme() }),
        modifier = Modifier.fillMaxWidth().testTag(tag),
        shape = RoundedCornerShape(14.dp),
        colors = fieldColors()
    )
}

@Composable
private fun PasswordStrengthBar(password: String) {
    val strength = AuthValidation.passwordStrength(password)
    if (strength == AuthValidation.PasswordStrength.EMPTY) return
    val color = when (strength) {
        AuthValidation.PasswordStrength.WEAK -> LikeMagenta
        AuthValidation.PasswordStrength.FAIR -> UpvoteOrange
        AuthValidation.PasswordStrength.GOOD -> CyberCyan
        else -> RepostGreen
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        repeat(4) { index ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .padding(end = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (index < strength.score) color else DarkSurfaceMedium)
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(strength.label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BirthdayField(dob: String, onPicked: (String) -> Unit, errorText: String?) {
    var open by remember { mutableStateOf(false) }
    val currentYear = Calendar.getInstance().get(Calendar.YEAR)
    Box {
        OutlinedTextField(
            value = dob,
            onValueChange = {},
            readOnly = true,
            label = { Text("Birthday") },
            placeholder = { Text("YYYY-MM-DD") },
            leadingIcon = { Icon(Icons.Default.CalendarToday, contentDescription = null, tint = TextSecondary) },
            isError = errorText != null,
            supportingText = errorText?.let { { Text(it, color = LikeMagenta) } },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("onboarding_dob_field"),
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors()
        )
        // Transparent overlay so a tap anywhere on the field opens the calendar.
        Box(modifier = Modifier.matchParentSize().clickable { open = true })
    }
    if (open) {
        val pickerState = rememberDatePickerState(yearRange = (currentYear - 120)..currentYear)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { onPicked(AuthValidation.formatDob(it)) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun UsernameField(value: String, onChange: (String) -> Unit, state: HandleValidationState) {
    val (supporting, color) = when (state) {
        is HandleValidationState.Available -> "@${state.handle} is available" to RepostGreen
        is HandleValidationState.Taken -> "@${state.handle} is already taken" to LikeMagenta
        is HandleValidationState.Invalid -> state.reason to LikeMagenta
        HandleValidationState.Checking -> "Checking…" to TextSecondary
        HandleValidationState.Idle -> "Letters, numbers, _ and . only" to TextMuted
    }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text("Username") },
        prefix = { Text("@", color = TextSecondary) },
        trailingIcon = {
            when (state) {
                is HandleValidationState.Available -> Icon(Icons.Default.CheckCircle, contentDescription = "Available", tint = RepostGreen)
                is HandleValidationState.Taken, is HandleValidationState.Invalid ->
                    Icon(Icons.Default.Error, contentDescription = "Not available", tint = LikeMagenta)
                HandleValidationState.Checking -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = CyberCyan)
                HandleValidationState.Idle -> Unit
            }
        },
        isError = state is HandleValidationState.Taken || state is HandleValidationState.Invalid,
        supportingText = { Text(supporting, color = color) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth().testTag("onboarding_handle_field"),
        shape = RoundedCornerShape(14.dp),
        colors = fieldColors()
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionRow(suggestions: List<String>, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        suggestions.forEach { suggestion ->
            SuggestionChip(
                onClick = { onPick(suggestion) },
                label = { Text("@$suggestion") },
                colors = SuggestionChipDefaults.suggestionChipColors(containerColor = DarkSurfaceMedium, labelColor = CyberCyan)
            )
        }
    }
}

@Composable
private fun ProfilePreviewCard(name: String, handle: String, avatarUrl: String, bio: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DarkSurfaceLow)
            .border(1.dp, DarkBorder, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        UserAvatar(imageUrl = avatarUrl, name = name, size = 56.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name.ifBlank { "Your name" }, color = TextPrimary, fontWeight = FontWeight.Bold)
            Text("@$handle", color = TextSecondary, fontSize = 13.sp)
            if (bio.isNotBlank()) Text(bio, color = TextPrimary, fontSize = 13.sp, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun InfoCard(icon: ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CyberCyan.copy(alpha = 0.1f))
            .padding(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = CyberCyan)
        Spacer(Modifier.width(10.dp))
        Text(text, color = TextPrimary, fontSize = 13.sp)
    }
}

@Composable
private fun Messages(error: String?, info: String?) {
    if (error != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(LikeMagenta.copy(alpha = 0.12f))
                .padding(12.dp)
                .testTag("auth_error_message")
        ) {
            Icon(Icons.Default.Error, contentDescription = null, tint = LikeMagenta, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(error, color = TextPrimary, fontSize = 13.sp)
        }
    }
    if (info != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(RepostGreen.copy(alpha = 0.12f))
                .padding(12.dp)
        ) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = RepostGreen, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(info, color = TextPrimary, fontSize = 13.sp)
        }
    }
}

@Composable
private fun PrimaryButton(text: String, busy: Boolean, enabled: Boolean = true, tag: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = Modifier.fillMaxWidth().height(54.dp).testTag(tag),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = CyberCyan,
            contentColor = OledBlack,
            disabledContainerColor = DarkSurfaceMedium,
            disabledContentColor = TextMuted
        )
    ) {
        if (busy) {
            CircularProgressIndicator(color = OledBlack, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        } else {
            Text(text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Composable
private fun SwitchLink(prompt: String, action: String, onClick: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(prompt, color = TextSecondary, fontSize = 14.sp)
        TextButton(onClick = onClick) {
            Text(action, color = CyberCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

