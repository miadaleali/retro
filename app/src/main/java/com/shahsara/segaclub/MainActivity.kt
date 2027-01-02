package com.shahsara.segaclub

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.Manifest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException

class MainActivity : ComponentActivity() {

    private lateinit var connection: ClubConnection
    private var alertId by androidx.compose.runtime.mutableStateOf<String?>(null)
    private lateinit var appController: SegaAppController

    companion object {
        const val GOOGLE_WEB_CLIENT_ID = "758013541-ampa0s7sn4gb0giabim4hi082h4aj3l3.apps.googleusercontent.com"
    }

    private var choosingGoogleAccount = false
    private var offerGoogleAlternative by androidx.compose.runtime.mutableStateOf(false)
    private val googleSignInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        choosingGoogleAccount = false
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            val token = account.idToken
            if (token.isNullOrBlank()) appController.showToast("تأیید هویت گوگل انجام نشد")
            else submitGoogleToken(token)
        } catch (error: ApiException) {
            appController.showToast(googleDeviceError(error.statusCode))
        }
    }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        appController = SegaAppController(applicationContext)

        connection = ClubConnection(this, appController)
        ClubAlerts.createChannels(this)
        handleIncomingIntent(intent)
        val missing = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        val consent = getSharedPreferences("permission_prompts", MODE_PRIVATE)
        val pending = missing.filter { !consent.getBoolean(it, false) }
        if (pending.isNotEmpty()) {
            consent.edit().apply { pending.forEach { putBoolean(it, true) } }.apply()
            permissions.launch(pending.toTypedArray())
        }

        setContent {
            val segaColorScheme = if (SegaColors.isDark) {
                darkColorScheme(
                    primary = SegaColors.SegaBlue,
                    secondary = SegaColors.EmeraldSuccess,
                    tertiary = SegaColors.SegaCyan,
                    background = SegaColors.BackgroundDeep,
                    surface = SegaColors.SurfacePrimary,
                    onPrimary = Color.White,
                    onSecondary = arcadeInk(SegaColors.EmeraldSuccess),
                    onTertiary = arcadeInk(SegaColors.SegaCyan),
                    surfaceVariant = SegaColors.SurfaceElevated,
                    onSurfaceVariant = SegaColors.TextSecondary,
                    outline = SegaColors.BorderStrong,
                    onBackground = SegaColors.TextPrimary,
                    onSurface = SegaColors.TextPrimary
                )
            } else {
                androidx.compose.material3.lightColorScheme(
                    primary = SegaColors.SegaBlue,
                    secondary = SegaColors.EmeraldSuccess,
                    tertiary = SegaColors.SegaCyan,
                    background = SegaColors.BackgroundDeep,
                    surface = SegaColors.SurfacePrimary,
                    onPrimary = Color.White,
                    onSecondary = arcadeInk(SegaColors.EmeraldSuccess),
                    onTertiary = arcadeInk(SegaColors.SegaCyan),
                    surfaceVariant = SegaColors.SurfaceElevated,
                    onSurfaceVariant = SegaColors.TextSecondary,
                    outline = SegaColors.BorderStrong,
                    onBackground = SegaColors.TextPrimary,
                    onSurface = SegaColors.TextPrimary
                )
            }

            LaunchedEffect(appController.currentScreen, SegaColors.isDark) {
                window.statusBarColor = SegaColors.BackgroundDeep.toArgb()
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !SegaColors.isDark
                applySystemBarsAndOrientation(appController.currentScreen)
            }

            LaunchedEffect(appController.toastMessage) {
                val msg = appController.toastMessage
                if (!msg.isNullOrBlank()) {
                    kotlinx.coroutines.delay(3000)
                    if (appController.toastMessage == msg) {
                        appController.toastMessage = null
                    }
                }
            }

            BackHandler(enabled = appController.currentScreen != AppScreen.AUTH && appController.currentScreen != AppScreen.CONSOLE_HUB && appController.currentScreen != AppScreen.PROFILE_ONBOARDING) {
                when (appController.currentScreen) {
                    AppScreen.IN_GAME -> appController.exitConsoleGame()
                    AppScreen.ROOM_LOBBY -> appController.leaveRoom()
                    AppScreen.SEGA_LOBBY -> appController.currentScreen = AppScreen.CONSOLE_HUB
                    AppScreen.HOKM_GAME, AppScreen.HOKM_WAITING_ROOM -> appController.leaveHokmRoom()
                    AppScreen.HOKM_LOBBY -> appController.currentScreen = AppScreen.CONSOLE_HUB
                    else -> {}
                }
            }

            MaterialTheme(colorScheme = segaColorScheme) {
                UpdateNotice(appController.currentScreen)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SegaColors.BackgroundDeep)
                        .then(
                            if (appController.currentScreen == AppScreen.IN_GAME) {
                                Modifier
                            } else {
                                Modifier.safeDrawingPadding()
                            }
                        )
                ) {
                    when (appController.currentScreen) {
                        AppScreen.AUTH -> AuthScreen(
                            controller = appController,
                            onGoogleSignInClick = { startGoogleSignIn() },
                            offerGoogleAlternative = offerGoogleAlternative,
                            onAlternativeGoogleClick = { startPlayServicesSignIn() }
                        )
                        AppScreen.PROFILE_ONBOARDING -> ProfileOnboardingScreen(
                            controller = appController,
                            isEditMode = false
                        )
                        AppScreen.CONSOLE_HUB -> ConsoleHubScreen(controller = appController)
                        AppScreen.BACKGAMMON, AppScreen.BACKGAMMON_GAME -> BackgammonScreen(appController)
                        AppScreen.SEGA_LOBBY -> SegaLobbyScreen(controller = appController)
                        AppScreen.ROOM_LOBBY -> RoomLobbyScreen(controller = appController)
                        AppScreen.IN_GAME -> androidx.compose.runtime.key(appController.currentRoom?.id, appController.myController) {
                            SegaGameplayScreen(controller = appController)
                        }
                        AppScreen.HOKM_LOBBY -> if (appController.chessLobby || appController.checkersLobby || appController.dominoLobby || appController.doozLobby || appController.pasurLobby || appController.menchLobby) SocialTableLobby(appController) else HokmLobbyScreen(controller = appController)
                        AppScreen.HOKM_WAITING_ROOM -> HokmWaitingRoomScreen(controller = appController)
                        AppScreen.HOKM_GAME -> when {
                            appController.currentHokmRoom?.domino == true -> DominoScreen(appController)
                            appController.currentHokmRoom?.dooz != null -> DoozScreen(appController)
                            appController.currentHokmRoom?.pasur == true -> PasurScreen(appController)
                            appController.currentHokmRoom?.mench == true -> MenchScreen(appController)
                            appController.currentHokmRoom?.shelem != null -> ShelemTableScreen(appController)
                            else -> HokmGameplayScreen(controller = appController)
                        }
                    }

                    MatchResultDialog(appController)

                    // Edit Own Profile Modal (Accessible anytime from User Section in Top Bar or Profile Dialog)
                    if (appController.showEditProfileModal) {
                        ProfileEditModalDialog(
                            controller = appController,
                            onDismiss = { appController.showEditProfileModal = false }
                        )
                    }

                    // Friends List & Private Chat Modal (Accessible from Top Bar Friends Icon)
                    if (appController.showFriendsModal) {
                        FriendsAndPrivateChatModalDialog(
                            controller = appController,
                            onDismiss = { appController.showFriendsModal = false }
                        )
                    }

                    // Incoming Hokm Room Invite Modal
                    val hokmInvite = appController.incomingHokmInvite
                    if (hokmInvite != null) {
                        SegaModalDialog(
                            title = "دعوت به میز ${hokmInvite.second.gameName} شاه‌سرا",
                            subtitle = "دعوت‌نامه مستقیم از طرف دوست شما",
                            icon = Icons.Default.SportsEsports,
                            onDismiss = { appController.incomingHokmInvite = null }
                        ) {
                            SegaSurfaceCard(
                                containerColor = SegaColors.SurfacePrimary,
                                borderColor = SegaColors.SegaBlueLight.copy(alpha = 0.4f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    SegaAvatar(
                                        displayName = hokmInvite.first.displayName,
                                        avatarColorHex = hokmInvite.first.avatarColor,
                                        photoUrl = hokmInvite.first.photoUrl,
                                        size = 46.dp,
                                        isOnline = true
                                    )
                                    Column {
                                        Text(
                                            text = hokmInvite.first.displayName,
                                            style = SegaTypography.Title
                                        )
                                        Text(
                                            text = "شما را به میز ${hokmInvite.second.gameName} «${hokmInvite.second.name}» (${hokmInvite.second.targetLabel}) دعوت کرده است.",
                                            style = SegaTypography.Caption,
                                            color = SegaColors.SegaBlueGlow
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SegaOutlinedButton(
                                    text = "رد کردن",
                                    onClick = { appController.incomingHokmInvite = null },
                                    accentColor = SegaColors.TextSecondary,
                                    modifier = Modifier.weight(1f),
                                    height = 44.dp
                                )
                                SegaButton(
                                    text = "ورود به میز ${hokmInvite.second.gameName}",
                                    icon = Icons.Default.Check,
                                    containerColor = SegaColors.SegaBlue,
                                    onClick = {
                                        val roomId = hokmInvite.second.id
                                        val pwd = appController.incomingHokmInvitePassword
                                        appController.incomingHokmInvite = null
                                        appController.joinHokmRoom(roomId, pwd)
                                    },
                                    modifier = Modifier.weight(1.4f),
                                    height = 44.dp
                                )
                            }
                        }
                    }

                    // Player Profile Dialog (from Right Sidebar or Chat)
                    val prof = appController.selectedProfile
                    if (prof != null) {
                        UserProfileDialog(
                            profile = prof,
                            controller = appController,
                            onDismiss = { appController.selectedProfile = null }
                        )
                    }

                    // Incoming Friend Room Invite Modal (Redesigned with SegaModalDialog)
                    val invite = appController.incomingRoomInvite
                    if (invite != null) {
                        SegaModalDialog(
                            title = if (invite.second.isNard) "دعوت به تخته‌نرد" else "دعوت به بازی دو نفره سگا",
                            subtitle = "دعوت‌نامه مستقیم از طرف دوست شما",
                            icon = Icons.Default.SportsEsports,
                            onDismiss = { appController.incomingRoomInvite = null }
                        ) {
                            SegaSurfaceCard(
                                containerColor = SegaColors.SurfacePrimary,
                                borderColor = SegaColors.SegaBlueLight.copy(alpha = 0.4f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    SegaAvatar(
                                        displayName = invite.first.displayName,
                                        avatarColorHex = invite.first.avatarColor,
                                        photoUrl = invite.first.photoUrl,
                                        size = 46.dp,
                                        isOnline = true
                                    )
                                    Column {
                                        Text(
                                            text = invite.first.displayName,
                                            style = SegaTypography.Title
                                        )
                                        Text(
                                            text = "شما را به میز «${if (invite.second.isNard) "تخته‌نرد" else invite.second.game.titleFa}» دعوت کرده است.",
                                            style = SegaTypography.Caption,
                                            color = SegaColors.SegaBlueGlow
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SegaOutlinedButton(
                                    text = "رد کردن",
                                    onClick = { appController.incomingRoomInvite = null },
                                    accentColor = SegaColors.TextSecondary,
                                    modifier = Modifier.weight(1f),
                                    height = 44.dp
                                )
                                SegaButton(
                                    text = "نشستن روی صندلی ۲",
                                    icon = Icons.Default.Check,
                                    containerColor = SegaColors.EmeraldSuccess,
                                    onClick = {
                                        val roomId = invite.second.id
                                        val pwd = appController.incomingInvitePassword
                                        appController.joinRoom(roomId, pwd)
                                        appController.incomingRoomInvite = null
                                    },
                                    modifier = Modifier.weight(1.4f),
                                    height = 44.dp
                                )
                            }
                        }
                    }

                    appController.preparingGame?.let { game ->
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = appController::cancelCartridge,
                            title = { Text(game.titleFa) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    if (appController.cartridgeError) Text("کارتریج آماده نشد. اینترنت و فضای خالی دستگاه را بررسی کنید.")
                                    else {
                                        val progress = appController.cartridgeProgress
                                        Text(if (progress < 0) "در حال آماده‌سازی کارتریج…" else "دانلود کارتریج · $progress٪")
                                        if (progress < 0) androidx.compose.material3.LinearProgressIndicator()
                                        else androidx.compose.material3.LinearProgressIndicator(progress = { progress / 100f })
                                    }
                                }
                            },
                            confirmButton = {
                                if (appController.cartridgeError) SegaOutlinedButton("تلاش دوباره", appController::retryDownload)
                            },
                            dismissButton = { SegaOutlinedButton("انصراف", appController::cancelCartridge) }
                        )
                    }

                    // Beautiful In-App Popup Notification Banner (Replaces ugly system Toast)
                    SegaPopupNotification(
                        message = appController.toastMessage,
                        onDismiss = { appController.toastMessage = null },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                    val prompt = connectionPrompt(appController.currentScreen, connection.internet, appController.roomConnectionReady)
                    LaunchedEffect(alertId, connection.internet, appController.roomConnectionReady, appController.currentUser?.id) {
                        if (connection.internet == InternetState.ONLINE && appController.roomConnectionReady && appController.currentUser != null) {
                            alertId?.let(appController::openAlert)
                            alertId = null
                        }
                    }
                    if (prompt == ConnectionPrompt.SYNC_BANNER) {
                        androidx.compose.material3.Surface(modifier = Modifier.align(Alignment.BottomCenter),
                            shape = SegaDimens.ShapeMd, color = SegaColors.SurfaceElevated) {
                            Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("در حال اتصال به باشگاه…", style = SegaTypography.Caption)
                                SegaOutlinedButton("تلاش دوباره", connection::retry)
                            }
                        }
                    } else if (prompt != ConnectionPrompt.NONE) {
                        androidx.compose.ui.window.Dialog(onDismissRequest = {}, properties = androidx.compose.ui.window.DialogProperties(
                            dismissOnBackPress = false, dismissOnClickOutside = false)) {
                            androidx.compose.material3.Surface(shape = SegaDimens.ShapeLg, color = SegaColors.SurfacePrimary) {
                                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    androidx.compose.material3.CircularProgressIndicator(color = SegaColors.SegaBlueGlow)
                                    Text(when (prompt) {
                                        ConnectionPrompt.OFFLINE -> "اتصال به اینترنت برقرار نیست"
                                        ConnectionPrompt.SYNC_ROOM -> "در حال اتصال دوباره به اتاق"
                                        else -> "در حال بررسی اتصال اینترنت…"
                                    },
                                        style = SegaTypography.Title)
                                    SegaOutlinedButton("تلاش دوباره", connection::retry)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        appController.dispose()
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        connection.start()
    }

    override fun onResume() {
        super.onResume()
        if (::appController.isInitialized) {
            appController.notifyAppForegroundState(true)
        }
    }

    override fun onStop() {
        connection.stop()
        super.onStop()
        if (::appController.isInitialized) {
            appController.notifyAppForegroundState(false)
        }
    }

    private fun applySystemBarsAndOrientation(screen: AppScreen) {
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (screen == AppScreen.BACKGAMMON_GAME ||
            (screen == AppScreen.HOKM_GAME && (appController.currentHokmRoom?.domino == true || appController.currentHokmRoom?.dooz != null || appController.currentHokmRoom?.mench == true || appController.currentHokmRoom?.pasur == true))) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else if (screen == AppScreen.IN_GAME) {
            if (requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            if (requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            insetsController.hide(WindowInsetsCompat.Type.navigationBars())
            insetsController.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        intent?.getStringExtra("club_alert")?.takeIf { it.matches(Regex("[a-fA-F0-9]{24}")) }?.let {
            alertId = it
            intent.removeExtra("club_alert")
        }
    }

    private fun submitGoogleToken(token: String) {
        offerGoogleAlternative = false
        appController.loginWithGoogleNative(token)
    }

    private fun startGoogleSignIn() {
        if (choosingGoogleAccount || appController.isLoading) return
        choosingGoogleAccount = true
        lifecycleScope.launch {
            try {
                val option = GetSignInWithGoogleOption.Builder(GOOGLE_WEB_CLIENT_ID).build()
                val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
                val credential = CredentialManager.create(this@MainActivity)
                    .getCredential(context = this@MainActivity, request = request).credential
                if (credential !is CustomCredential ||
                    credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    appController.showToast("پاسخ حساب گوگل معتبر نیست (G-ID)")
                    return@launch
                }
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                if (token.isBlank()) appController.showToast("توکن ورود گوگل دریافت نشد (G-ID)")
                else submitGoogleToken(token)
            } catch (_: GetCredentialCancellationException) {
                // Providers may return cancellation even when the user chose an account.
                // Never re-open a consent prompt without a new user gesture.
                offerGoogleAlternative = true
                appController.showToast("ورود گوگل کامل نشد (G-CANCEL)")
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: GetCredentialException) {
                offerGoogleAlternative = true
                appController.showToast("روش دوم ورود گوگل را امتحان کنید (G-PROVIDER)")
            } catch (_: Exception) {
                appController.showToast("پاسخ ورود گوگل قابل خواندن نیست (G-ID)")
            } finally {
                choosingGoogleAccount = false
            }
        }
    }

    private fun startPlayServicesSignIn() {
        if (choosingGoogleAccount || appController.isLoading || isFinishing || isDestroyed) return
        choosingGoogleAccount = true
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail().requestIdToken(GOOGLE_WEB_CLIENT_ID).build()
        runCatching { googleSignInLauncher.launch(GoogleSignIn.getClient(this, options).signInIntent) }
            .onFailure {
                choosingGoogleAccount = false
                appController.showToast("سرویس ورود گوگل در دسترس نیست (G-PLAY)")
            }
    }
}
