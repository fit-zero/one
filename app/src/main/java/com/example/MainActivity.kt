package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.configureAppCheck
import com.example.auth.AuthScreen
import com.example.data.SecurityUtils
import com.example.data.UiState
import com.example.data.VideoAsset
import com.example.data.VideoSourceType
import com.example.data.VideoVaultRepository
import com.example.media.VideoTranscoder
import com.example.media.VideoVaultStorage
import com.example.ui.VaultViewModel
import com.example.ui.components.ShareAccessSheet
import com.example.ui.components.UploadVideoSheet
import com.example.ui.components.VideoPlayerScreen
import com.example.ui.screens.AccountSecurityScreen
import com.example.ui.screens.ExploreSharedScreen
import com.example.ui.screens.VaultHomeScreen
import com.example.ui.theme.CinemaElevated
import com.example.ui.theme.CinemaSlate
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.StreamVaultTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import java.util.Locale

private data class NavDestination(
    val titleTh: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val VAULT_DESTINATIONS = listOf(
    NavDestination(
        titleTh = "คลังวิดีโอ",
        selectedIcon = Icons.Filled.VideoLibrary,
        unselectedIcon = Icons.Outlined.VideoLibrary,
        testTag = "nav_vault"
    ),
    NavDestination(
        titleTh = "สำรวจ & แชร์",
        selectedIcon = Icons.Filled.Explore,
        unselectedIcon = Icons.Outlined.Explore,
        testTag = "nav_explore"
    ),
    NavDestination(
        titleTh = "บัญชี & ความปลอดภัย",
        selectedIcon = Icons.Filled.Security,
        unselectedIcon = Icons.Outlined.Security,
        testTag = "nav_security"
    )
)

class MainActivity : ComponentActivity() {

    private var pendingDeepLinkCode by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        extractDeepLinkCode(intent)

        setContent {
            StreamVaultTheme {
                StreamVaultRoot(
                    pendingDeepLinkCode = pendingDeepLinkCode,
                    onDeepLinkConsumed = { pendingDeepLinkCode = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractDeepLinkCode(intent)
    }

    private fun extractDeepLinkCode(intent: Intent?) {
        val data = intent?.data ?: return
        val code = SecurityUtils.extractShareCode(data.toString())
        if (code.length >= 6) {
            pendingDeepLinkCode = code
        }
    }
}

@Composable
private fun StreamVaultRoot(
    pendingDeepLinkCode: String?,
    onDeepLinkConsumed: () -> Unit
) {
    var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val auth = Firebase.auth
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose {
            auth.removeAuthStateListener(listener)
        }
    }

    val user = currentUser
    if (user == null || user.uid.isBlank()) {
        val notice = pendingDeepLinkCode?.let {
            "กรุณาเข้าสู่ระบบด้วย Google เพื่อเปิดดูวิดีโอจากลิงก์แชร์ ($it)"
        }
        AuthScreen(
            pendingShareNotice = notice,
            onAuthSuccess = {
                currentUser = Firebase.auth.currentUser
            }
        )
    } else {
        key(user.uid) {
            AuthenticatedVaultShell(
                user = user,
                pendingDeepLinkCode = pendingDeepLinkCode,
                onDeepLinkConsumed = onDeepLinkConsumed
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedVaultShell(
    user: FirebaseUser,
    pendingDeepLinkCode: String?,
    onDeepLinkConsumed: () -> Unit
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }

    val viewModel: VaultViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val storage = VideoVaultStorage(appContext)
                VaultViewModel(
                    appContext = appContext,
                    repository = VideoVaultRepository(appContext),
                    vaultStorage = storage,
                    transcoder = VideoTranscoder(appContext, storage),
                    currentUserId = user.uid,
                    currentUserEmail = user.email?.lowercase(Locale.ROOT)?.trim().orEmpty()
                )
            }
        }
    )

    val myVideosState by viewModel.myVideosState.collectAsStateWithLifecycle()
    val sharedWithMeState by viewModel.sharedWithMeState.collectAsStateWithLifecycle()
    val publicVideosState by viewModel.publicVideosState.collectAsStateWithLifecycle()
    val selectedVideoLogs by viewModel.selectedVideoLogs.collectAsStateWithLifecycle()
    val shareGate by viewModel.shareGate.collectAsStateWithLifecycle()
    val activePlayerVideo by viewModel.activePlayerVideo.collectAsStateWithLifecycle()
    val vaultBytes by viewModel.vaultBytes.collectAsStateWithLifecycle()
    val activeTranscodeJobs by viewModel.activeTranscodeJobs.collectAsStateWithLifecycle()
    val videoAiState by viewModel.videoAiState.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var showUploadSheet by remember { mutableStateOf(false) }
    var shareSheetVideoId by remember { mutableStateOf<String?>(null) }
    var deleteCandidate by remember { mutableStateOf<VideoAsset?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(pendingDeepLinkCode) {
        if (!pendingDeepLinkCode.isNullOrBlank()) {
            selectedTab = 1
            viewModel.resolveShareInput(pendingDeepLinkCode)
            onDeepLinkConsumed()
        }
    }

    LaunchedEffect(shareSheetVideoId) {
        viewModel.observeLogsForVideo(shareSheetVideoId)
    }

    val currentVideos = (myVideosState as? UiState.Success)?.data.orEmpty()
    val shareSheetVideo = shareSheetVideoId?.let { id ->
        currentVideos.firstOrNull { it.id == id }
            ?: activePlayerVideo?.takeIf { it.id == id }
    }

    Box(modifier = Modifier.fillMaxSize().background(ObsidianBlack)) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (useRail) {
                    NavigationRail(
                        containerColor = CinemaSlate,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.size(16.dp))
                        VAULT_DESTINATIONS.forEachIndexed { index, dest ->
                            val selected = selectedTab == index
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = index },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.titleTh
                                    )
                                },
                                label = { Text(dest.titleTh, maxLines = 1) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ElectricCyan,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = CinemaElevated,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Scaffold(
                    containerColor = ObsidianBlack,
                    contentWindowInsets = WindowInsets.statusBars,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "StreamVault",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = ElectricCyan
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = VAULT_DESTINATIONS[selectedTab].titleTh,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = CinemaSlate,
                                titleContentColor = MaterialTheme.colorScheme.onSurface
                            )
                        )
                    },
                    floatingActionButton = {
                        if (selectedTab == 0) {
                            ExtendedFloatingActionButton(
                                onClick = { showUploadSheet = true },
                                containerColor = ElectricCyan,
                                contentColor = ObsidianBlack,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = "อัปโหลดวิดีโอ"
                                    )
                                },
                                text = {
                                    Text(
                                        text = "อัปโหลดวิดีโอ",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                },
                                modifier = Modifier.testTag("upload_video_fab")
                            )
                        }
                    },
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar(
                                containerColor = CinemaSlate,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                VAULT_DESTINATIONS.forEachIndexed { index, dest ->
                                    val selected = selectedTab == index
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { selectedTab = index },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = dest.titleTh
                                            )
                                        },
                                        label = { Text(dest.titleTh, maxLines = 1) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = ElectricCyan,
                                            selectedTextColor = ElectricCyan,
                                            indicatorColor = CinemaElevated,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag(dest.testTag)
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    when (selectedTab) {
                        0 -> VaultHomeScreen(
                            myVideosState = myVideosState,
                            activeTranscodeJobs = activeTranscodeJobs,
                            vaultBytes = vaultBytes,
                            resolveThumbnail = viewModel::resolveThumbnailFile,
                            onUploadClick = { showUploadSheet = true },
                            onPlayVideo = { video -> viewModel.openVideoForPlayback(video) },
                            onShareVideo = { video -> shareSheetVideoId = video.id },
                            onDeleteVideo = { video -> deleteCandidate = video },
                            onDownloadVideo = { video -> viewModel.downloadVideo(video) },
                            onCancelTranscode = viewModel::cancelTranscode,
                            modifier = Modifier.padding(innerPadding)
                        )

                        1 -> ExploreSharedScreen(
                            publicVideosState = publicVideosState,
                            sharedWithMeState = sharedWithMeState,
                            shareGate = shareGate,
                            currentUserId = user.uid,
                            resolveThumbnail = viewModel::resolveThumbnailFile,
                            onResolveShareInput = { raw -> viewModel.resolveShareInput(raw) },
                            onSubmitSharePassword = { video, pass -> viewModel.submitSharePassword(video, pass) },
                            onDismissShareGate = { viewModel.dismissShareGate() },
                            onPlayVideo = { video -> viewModel.openVideoForPlayback(video) },
                            onDownloadVideo = { video -> viewModel.downloadVideo(video) },
                            modifier = Modifier.padding(innerPadding)
                        )

                        else -> AccountSecurityScreen(
                            displayName = user.displayName.orEmpty(),
                            email = user.email.orEmpty(),
                            photoUrl = user.photoUrl?.toString(),
                            myVideosState = myVideosState,
                            vaultBytes = vaultBytes,
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }
            }
        }

        // Fullscreen Cinema Player Overlay
        activePlayerVideo?.let { playingVideo ->
            val canDownload = playingVideo.ownerId == user.uid || playingVideo.allowDownload
            VideoPlayerScreen(
                video = playingVideo,
                isOwner = playingVideo.ownerId == user.uid,
                canDownload = canDownload,
                resolvePlayableUri = viewModel::resolvePlayableUri,
                prepareLocalResolution = { vid, res, onPct ->
                    viewModel.prepareViewerChosenResolution(vid, res, onPct)
                },
                onResolutionSwitched = { resLabel ->
                    viewModel.recordResolutionSwitch(playingVideo, resLabel)
                },
                onDownloadClick = if (canDownload) {
                    { resolution -> viewModel.downloadVideo(playingVideo, resolution) }
                } else null,
                onOpenShareSettings = if (playingVideo.ownerId == user.uid) {
                    { shareSheetVideoId = playingVideo.id }
                } else null,
                onClose = { viewModel.closePlayer() }
            )
        }
    }

    if (showUploadSheet) {
        UploadVideoSheet(
            aiState = videoAiState,
            onAnalyzeWithAi = { title, ext, mode, hasPass, hasExp, allowDl ->
                viewModel.generateAiShareBriefing(
                    title = title,
                    extension = ext,
                    accessMode = mode,
                    passwordProtected = hasPass,
                    hasExpiration = hasExp,
                    allowDownload = allowDl,
                    shareLink = null
                )
            },
            onResetAi = { viewModel.resetAiState() },
            onDismiss = {
                viewModel.resetAiState()
                showUploadSheet = false
            },
            validateVideo = { uri -> viewModel.validatePickedVideo(appContext, uri) },
            onStartLocalUpload = { upload, title, desc, mode, emails, pass, expiry, allowDl ->
                viewModel.uploadLocalVideo(
                    upload = upload,
                    title = title,
                    description = desc,
                    accessMode = mode,
                    allowedEmails = emails,
                    password = pass,
                    expiryMillis = expiry,
                    allowDownload = allowDl
                )
            },
            onAddRemoteStream = { title, url, desc, mode, emails, pass, expiry, allowDl ->
                viewModel.addRemoteVideoLink(
                    title = title,
                    streamUrl = url,
                    description = desc,
                    accessMode = mode,
                    allowedEmails = emails,
                    password = pass,
                    expiryMillis = expiry,
                    allowDownload = allowDl
                )
            }
        )
    }

    if (shareSheetVideo != null) {
        ShareAccessSheet(
            video = shareSheetVideo,
            accessLogs = selectedVideoLogs,
            aiState = videoAiState,
            onAnalyzeShareWithAi = { title, mode, hasPass, hasExp, allowDl ->
                viewModel.generateAiShareBriefing(
                    title = title,
                    extension = shareSheetVideo.originalExtension,
                    accessMode = mode,
                    passwordProtected = hasPass,
                    hasExpiration = hasExp,
                    allowDownload = allowDl,
                    shareLink = shareSheetVideo.shareWebLink(),
                    videoIdForThumb = shareSheetVideo.id
                )
            },
            onResetAi = { viewModel.resetAiState() },
            onDismiss = {
                viewModel.resetAiState()
                shareSheetVideoId = null
            },
            onSave = { title, mode, emails, passEnabled, newPass, expiryMs, clearExp, revoked, allowDl ->
                viewModel.updateAccessSettings(
                    video = shareSheetVideo,
                    title = title,
                    accessMode = mode,
                    allowedEmails = emails,
                    passwordEnabled = passEnabled,
                    newPassword = newPass,
                    newExpiryMillis = expiryMs,
                    clearExpiry = clearExp,
                    linkRevoked = revoked,
                    allowDownload = allowDl,
                    onComplete = { ok ->
                        if (ok) {
                            viewModel.resetAiState()
                            shareSheetVideoId = null
                        }
                    }
                )
            },
            onToggleRevoked = { viewModel.toggleLinkRevoked(shareSheetVideo) },
            onRotateLink = { viewModel.rotateShareLink(shareSheetVideo) },
            onRequeueTranscode = if (shareSheetVideo.parsedSourceType == VideoSourceType.LOCAL_VAULT) {
                { viewModel.requeueTranscode(shareSheetVideo) }
            } else null,
            onCopiedMessage = { msg -> viewModel.notifyMessage(msg) }
        )
    }

    deleteCandidate?.let { victim ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = CinemaSlate,
            title = { Text("ลบวิดีโอออกจาก Cloud Vault?") },
            text = {
                Text(
                    text = "วิดีโอ \"${victim.title}\" และลิงก์แชร์ที่เกี่ยวข้องจะถูกลบอย่างถาวร",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteVideo(victim)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonAlert,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_video_button")
                ) {
                    Text("ลบวิดีโอ")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("ยกเลิก")
                }
            }
        )
    }
}
