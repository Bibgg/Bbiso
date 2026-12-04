package com.example

import com.example.data.firebase.OmniBackendRepository
import androidx.core.content.ContextCompat
import com.example.ui.viewmodel.ProfileViewModel
import com.example.ui.screens.EditProfileScreen
import com.example.ui.screens.UserProfileScreen
import com.example.ui.components.PeopleSearchSheet
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.collectAsState
import android.os.Bundle
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.CommentsBottomSheet
import com.example.ui.components.CreatePostBottomSheet
import com.example.ui.components.CreationStudioSheet
import com.example.ui.components.OmniBottomBar
import com.example.ui.components.OmniTopBar
import com.example.ui.components.StoryViewerDialog
import com.example.ui.components.auth.AuthScreen
import com.example.ui.screens.ChatterScreen
import com.example.ui.screens.ForumScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MediaUploadScreen
import com.example.ui.screens.UploadCategory
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SnapScreen
import com.example.ui.screens.TubeScreen
import com.example.ui.screens.MessagesScreen
import com.example.ui.player.KPlayerScreen
import com.example.ui.theme.OledBlack
import com.example.ui.theme.OmniBoxTheme
import com.example.ui.viewmodel.OmniEffect
import com.example.ui.viewmodel.OmniTab
import com.example.ui.viewmodel.OmniViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: OmniViewModel by viewModels()
    private val profileViewModel: ProfileViewModel by viewModels()
    private var incomingCallChatId by mutableStateOf<String?>(null)
    private var incomingCallKind by mutableStateOf("voice")
    private var openMessagesFromNotification by mutableStateOf(false)

    override fun onStart() {
        super.onStart()
        OmniBackendRepository.setAppForegrounded(true)
        viewModel.onAppForegrounded(true)
        profileViewModel.onAppForegrounded(true)
    }

    override fun onStop() {
        OmniBackendRepository.setAppForegrounded(false)
        viewModel.onAppForegrounded(false)
        profileViewModel.onAppForegrounded(false)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeCallIntent(intent)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7301)
        enableEdgeToEdge()

        // Launch dynamic welcome experience (Harmonic Chime + Voice Greeting)

        setContent {
            OmniBoxTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val notificationRepository = remember { OmniBackendRepository(this@MainActivity) }
                LaunchedEffect(uiState.isLoggedIn) {
                    if (uiState.isLoggedIn) runCatching {
                        val token = FirebaseMessaging.getInstance().token.await()
                        notificationRepository.registerFcmToken(token)
                    }
                }
                val snackbarHostState = remember { SnackbarHostState() }
                var isTubeControlsVisible by remember { mutableStateOf(true) }
                var activeKPlayerUrl by rememberSaveable { mutableStateOf<String?>(null) }
                var showCreationStudio by rememberSaveable { mutableStateOf(false) }
                var selectedUploadCategory by rememberSaveable { mutableStateOf(UploadCategory.TUBE.name) }
                var selectedMediaUri by rememberSaveable { mutableStateOf<String?>(null) }
                val creationMediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                    if (uri != null) {
                        selectedMediaUri = uri.toString()
                        viewModel.openMediaUploadScreen()
                    }
                }

                LaunchedEffect(Unit) {
                    viewModel.authRepository.attemptAutoSignIn()
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            is OmniEffect.ShowToast -> {
                                snackbarHostState.showSnackbar(effect.message)
                            }
                        }
                    }
                }

                // Reset controls visibility when leaving or returning to other tabs
                LaunchedEffect(uiState.activeTab) {
                    if (uiState.activeTab != OmniTab.TUBE) {
                        isTubeControlsVisible = true
                    }
                }

                val profileUiState by profileViewModel.uiState.collectAsState()
                var viewingUid by rememberSaveable { mutableStateOf<String?>(null) }
                var showPeopleSearch by rememberSaveable { mutableStateOf(false) }
                var showMessages by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(incomingCallChatId, openMessagesFromNotification) {
                    if (incomingCallChatId != null || openMessagesFromNotification) showMessages = true
                    openMessagesFromNotification = false
                }
                val openUser: (String) -> Unit = { uid -> if (uid.isNotBlank()) viewingUid = uid }

                // Messages overlay back handler
                BackHandler(enabled = showMessages) { showMessages = false }

                // K Player overlay back handler
                BackHandler(enabled = activeKPlayerUrl != null) { activeKPlayerUrl = null }

                // Hardware back handler for auth screen
                BackHandler(enabled = uiState.showAuthScreen) {
                    viewModel.closeAuthScreen()
                }

                // Hardware back handler for settings screen
                BackHandler(enabled = !uiState.showAuthScreen && uiState.showSettingsScreen) {
                    viewModel.closeSettingsScreen()
                }

                // Hardware back handler for media upload screen
                BackHandler(enabled = !uiState.showAuthScreen && !uiState.showSettingsScreen && uiState.showMediaUploadScreen) {
                    viewModel.closeMediaUploadScreen()
                }

                // Hardware back handler: return to Home tab if on sub-tab
                BackHandler(enabled = !uiState.showAuthScreen && !uiState.showSettingsScreen && !uiState.showMediaUploadScreen && uiState.activeTab != OmniTab.HOME) {
                    viewModel.onTabSelected(OmniTab.HOME)
                }

                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(OledBlack),
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        // Top bar is hidden on Tube full-screen shorts tab
                        if (uiState.activeTab != OmniTab.TUBE) {
                            OmniTopBar(
                                selectedFilter = uiState.selectedFilter,
                                onFilterSelected = { filter -> viewModel.onFilterSelected(filter) },
                                showFilterChips = uiState.activeTab == OmniTab.HOME,
                                userProfile = uiState.userProfile,
                                isLoggedIn = uiState.isLoggedIn,
                                onOpenAuth = { viewModel.openAuthScreen() },
                                onOpenSettings = { viewModel.openSettingsScreen() },
                                onSignOut = { viewModel.signOut() },
                                onOpenMessages = { showMessages = true }
                            )
                        }
                    },
                    bottomBar = {
                        // Bottom navigation bar toggles smoothly along with Tube reels fullscreen overlays
                        AnimatedVisibility(
                            visible = uiState.activeTab != OmniTab.TUBE || isTubeControlsVisible,
                            enter = fadeIn(tween(300)) + slideInVertically(tween(300)) { it },
                            exit = fadeOut(tween(300)) + slideOutVertically(tween(300)) { it }
                        ) {
                            OmniBottomBar(
                                currentTab = uiState.activeTab,
                                onTabSelected = { tab -> viewModel.onTabSelected(tab) },
                                onCreateClick = { showCreationStudio = true }
                            )
                        }
                    },
                    containerColor = OledBlack
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(if (uiState.activeTab == OmniTab.TUBE) PaddingValues(0.dp) else innerPadding)
                    ) {
                        AnimatedContent(
                            targetState = uiState.activeTab,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "tabContent"
                        ) { targetTab ->
                            when (targetTab) {
                                OmniTab.HOME -> HomeScreen(
                                    onAuthorClick = openUser,
                                    posts = uiState.posts,
                                    stories = uiState.stories,
                                    currentUser = uiState.currentUser,
                                    selectedFilter = uiState.selectedFilter,
                                    onStoryClick = { story -> viewModel.openStory(story) },
                                    onAddStoryClick = { viewModel.openStoryUploadScreen() },
                                    onLikeClick = { id -> viewModel.onToggleLike(id) },
                                    onVoteClick = { id, dir -> viewModel.onCastVote(id, dir) },
                                    onCommentClick = { id -> viewModel.openComments(id) },
                                    onBookmarkClick = { id -> viewModel.onToggleBookmark(id) },
                                    onRepostClick = { id -> viewModel.onRepost(id) },
                                    onPlayToggle = { id -> viewModel.onToggleVideoPlay(id) },
                                    onMuteToggle = { id -> viewModel.onToggleVideoMute(id) },
                                    onPostViewed = { id -> if (uiState.isLoggedIn) viewModel.onPostViewed(id) },
                                    onOpenKPlayer = { url -> activeKPlayerUrl = url }
                                )

                                OmniTab.TUBE -> TubeScreen(
                                    posts = uiState.posts,
                                    onLikeClick = { id -> viewModel.onToggleLike(id) },
                                    onCommentClick = { id -> viewModel.openComments(id) },
                                    onBookmarkClick = { id -> viewModel.onToggleBookmark(id) },
                                    onControlsVisibilityChanged = { visible -> isTubeControlsVisible = visible },
                                    onPostViewed = { id -> viewModel.onPostViewed(id) }
                                )

                                OmniTab.SNAP -> SnapScreen(
                                    onAuthorClick = openUser,
                                    posts = uiState.posts,
                                    stories = uiState.stories,
                                    currentUser = uiState.currentUser,
                                    onStoryClick = { story -> viewModel.openStory(story) },
                                    onAddStoryClick = { viewModel.openCreateModal() },
                                    onLikeClick = { id -> viewModel.onToggleLike(id) },
                                    onCommentClick = { id -> viewModel.openComments(id) },
                                    onBookmarkClick = { id -> viewModel.onToggleBookmark(id) },
                                    onPostViewed = { id -> viewModel.onPostViewed(id) }
                                )

                                OmniTab.CHATTER -> ChatterScreen(
                                    onAuthorClick = openUser,
                                    posts = uiState.posts,
                                    onLikeClick = { id -> viewModel.onToggleLike(id) },
                                    onCommentClick = { id -> viewModel.openComments(id) },
                                    onRepostClick = { id -> viewModel.onRepost(id) },
                                    onBookmarkClick = { id -> viewModel.onToggleBookmark(id) }
                                )

                                OmniTab.FORUM -> ForumScreen(
                                    onAuthorClick = openUser,
                                    posts = uiState.posts,
                                    communities = uiState.communities,
                                    currentSort = uiState.forumSort,
                                    onSortChange = { sort -> viewModel.setForumSort(sort) },
                                    onVote = { id, dir -> viewModel.onCastVote(id, dir) },
                                    onCommentClick = { id -> viewModel.openComments(id) },
                                    onBookmarkClick = { id -> viewModel.onToggleBookmark(id) }
                                )

                                OmniTab.PROFILE -> ProfileScreen(
                                    onOpenSettings = { viewModel.openSettingsScreen() },
                                    viewModel = profileViewModel,
                                    onOpenAuth = { viewModel.openAuthScreen() },
                                    onFindPeople = { showPeopleSearch = true }
                                )
                            }
                        }
                    }
                }

                // Creation chooser routes to the real native media picker and existing upload pipeline.
                if (showCreationStudio) {
                    CreationStudioSheet(
                        onDismiss = { showCreationStudio = false },
                        onSnap = {
                            showCreationStudio = false
                            selectedUploadCategory = UploadCategory.SNAP.name
                            creationMediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onTube = {
                            showCreationStudio = false
                            selectedUploadCategory = UploadCategory.TUBE.name
                            creationMediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                        },
                        onStory = {
                            showCreationStudio = false
                            selectedUploadCategory = UploadCategory.STORY.name
                            creationMediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                        },
                        onChat = {
                            showCreationStudio = false
                            viewModel.openCreateModal()
                        },
                        onForum = {
                            showCreationStudio = false
                            viewModel.openCreateModal()
                        }
                    )
                }

                // Comments Bottom Sheet
                uiState.activeCommentPost?.let { commentPost ->
                    CommentsBottomSheet(
                        post = commentPost,
                        onDismiss = { viewModel.closeComments() },
                        onSubmitComment = { text, parentId ->
                            viewModel.submitComment(commentPost.id, parentId, text)
                        }
                    )
                }

                // Create Post Modal Sheet
                if (uiState.showCreateModal) {
                    CreatePostBottomSheet(
                        communities = uiState.communities,
                        onDismiss = { viewModel.closeCreateModal() },
                        onSubmit = { format, title, body, mediaUrls, community, tags ->
                            viewModel.createNewPost(format, title, body, mediaUrls, community, tags)
                        },
                        onOpenStudioMediaUpload = {
                            viewModel.closeCreateModal()
                            showCreationStudio = true
                        }
                    )
                }

                // Studio Media Upload Screen (Full native picker, preview & chunk progress)
                if (uiState.showMediaUploadScreen) {
                    MediaUploadScreen(
                        onDismiss = {
                            selectedMediaUri = null
                            viewModel.closeMediaUploadScreen()
                        },
                        initialMediaUri = selectedMediaUri?.let(Uri::parse),
                        isUploading = uiState.isUploadingMedia,
                        uploadProgressPercent = uiState.uploadProgressPercent,
                        initialCategory = if (uiState.isStoryUploadMode) UploadCategory.STORY else UploadCategory.valueOf(selectedUploadCategory),
                        onPostCreated = { format, title, body, mediaUri, isVideo, isStory, tags ->
                            viewModel.uploadMediaAndPublish(
                                mediaUri = mediaUri,
                                isVideo = isVideo,
                                format = format,
                                title = title,
                                caption = body,
                                tags = tags,
                                isStory = isStory
                            )
                        }
                    )
                }

                // Fullscreen Story Viewer
                uiState.activeStory?.let { story ->
                    StoryViewerDialog(
                        story = story,
                        onDismiss = { viewModel.closeStory() }
                    )
                }

                if (showPeopleSearch) {
                    PeopleSearchSheet(
                        onDismiss = { showPeopleSearch = false },
                        onOpenUser = { uid ->
                            showPeopleSearch = false
                            openUser(uid)
                        }
                    )
                }

                // Visiting another user's profile
                viewingUid?.let { uid ->
                    UserProfileScreen(
                        uid = uid,
                        onBack = { viewingUid = null },
                        onEditOwnProfile = {
                            viewingUid = null
                            viewModel.onTabSelected(OmniTab.PROFILE)
                            profileViewModel.toggleEditProfile(true)
                        },
                        onOpenAuth = { viewModel.openAuthScreen() }
                    )
                }

                // Full-screen profile editor
                if (profileUiState.isEditingProfile) {
                    EditProfileScreen(
                        viewModel = profileViewModel,
                        onClose = { profileViewModel.toggleEditProfile(false) }
                    )
                }

                // Firebase Authentication & Handle Onboarding Screen
                if (uiState.showAuthScreen) {
                    AuthScreen(
                        authRepository = viewModel.authRepository,
                        onAuthSuccess = { profile ->
                            viewModel.onAuthSuccess(profile)
                        },
                        onDismiss = { viewModel.closeAuthScreen() }
                    )
                }

                // Comprehensive App Settings & Account Control Screen
                if (uiState.showSettingsScreen) {
                    SettingsScreen(
                        userProfile = uiState.userProfile,
                        isLoggedIn = uiState.isLoggedIn,
                        sessionManager = viewModel.sessionManager,
                        authRepository = viewModel.authRepository,
                        onBack = { viewModel.closeSettingsScreen() },
                        onOpenAuth = {
                            viewModel.closeSettingsScreen()
                            viewModel.openAuthScreen()
                        },
                        onProfileUpdated = { updatedProfile ->
                            viewModel.onProfileUpdated(updatedProfile)
                        },
                        onSignOut = {
                            viewModel.signOut()
                            viewModel.closeSettingsScreen()
                        }
                    )
                }

                // Messages / Chat UI (dummy data only)
                if (showMessages) {
                    MessagesScreen(onClose = { showMessages = false }, incomingCallChatId = incomingCallChatId, incomingCallKind = incomingCallKind, onIncomingCallHandled = { incomingCallChatId = null; incomingCallKind = "voice" })
                }

                // Full-screen K Player uses the existing post URL; no upload or copy is performed.
                activeKPlayerUrl?.let { url ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(OledBlack)
                    ) {
                        KPlayerScreen(videoUrl = url, onBack = { activeKPlayerUrl = null })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeCallIntent(intent)
    }

    private fun consumeCallIntent(source: Intent?) {
        when (source?.action) {
            ACTION_INCOMING_CALL -> { incomingCallChatId = source.getStringExtra(EXTRA_CHAT_ID); incomingCallKind = source.getStringExtra(EXTRA_CALL_KIND) ?: "voice" }
            ACTION_OPEN_MESSAGES -> openMessagesFromNotification = true
        }
    }

    override fun onDestroy() { super.onDestroy() }

    companion object {
        const val ACTION_INCOMING_CALL = "com.example.bbiso.INCOMING_CALL"
        const val ACTION_OPEN_MESSAGES = "com.example.bbiso.OPEN_MESSAGES"
        const val EXTRA_CHAT_ID = "bbiso_chat_id"
        const val EXTRA_CALL_KIND = "bbiso_call_kind"
    }
}
