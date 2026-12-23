package com.shahsara.segaclub

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.ByteArrayOutputStream

fun parseHexColor(hex: String, fallback: Color = SegaColors.SegaBlue): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        fallback
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 1. AUTH SCREEN (Flagship Gaming Sign-In / Sign-Up + Native In-App Google Auth)
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun AuthScreen(
    controller: SegaAppController,
    onGoogleSignInClick: () -> Unit
) {
    var isRegister by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SegaColors.CanvasGradient)
                .padding(horizontal = SegaDimens.lg, vertical = SegaDimens.md),
            contentAlignment = Alignment.Center
        ) {
            SegaSurfaceCard(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                containerColor = SegaColors.SurfacePrimary,
                borderColor = SegaColors.BorderStrong,
                borderWidth = 1.5.dp,
                shape = SegaDimens.ShapeXl,
                contentPadding = PaddingValues(SegaDimens.xl)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SegaDimens.md)
                ) {
                    Box {
                        PalaceBanner("باشگاه شاه‌سرا", "آرکید و بازی‌های کارتی")
                        SegaIconButton(
                            icon = if (SegaColors.isDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                            onClick = controller::toggleTheme,
                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                            contentDescription = if (SegaColors.isDark) "حالت روز" else "حالت شب"
                        )
                    }
                    // Segmented Tab Switcher (Login vs Register)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(SegaDimens.ShapeMd)
                            .background(SegaColors.BackgroundDeep)
                            .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd)
                            .padding(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .arcadeTab(!isRegister) { isRegister = false }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "ورود به حساب",
                                color = if (!isRegister) Color.White else SegaColors.TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .arcadeTab(isRegister) { isRegister = true }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "ثبت‌نام بازیکن جدید",
                                color = if (isRegister) Color.White else SegaColors.TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }

                    // Input Fields with Leading Vector Icons
                    SegaTextField(
                        value = email,
                        onValueChange = { email = it },
                        placeholder = if (isRegister) "آدرس ایمیل (جهت دریافت کد فعال‌سازی)" else "ایمیل یا نام کاربری",
                        leadingIcon = Icons.Default.AlternateEmail,
                        modifier = Modifier.fillMaxWidth()
                    )

                    AnimatedVisibility(visible = isRegister) {
                        SegaTextField(
                            value = username,
                            onValueChange = {
                                username = it
                                displayName = it
                            },
                            placeholder = "نام کاربری (در بازی و چت)",
                            leadingIcon = Icons.Default.Person,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    SegaTextField(
                        value = password,
                        onValueChange = { password = it },
                        placeholder = "رمز عبور حساب",
                        leadingIcon = Icons.Default.Lock,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    SegaButton(
                        text = if (isRegister) "ایجاد حساب و دریافت کد فعال‌سازی" else "ورود به باشگاه",
                        icon = if (isRegister) Icons.Default.PersonAdd else Icons.AutoMirrored.Filled.Login,
                        onClick = {
                            if (isRegister) {
                                controller.registerWithEmail(email, username, displayName, password)
                            } else {
                                controller.loginWithEmail(email, password)
                            }
                        },
                        isLoading = controller.isLoading,
                        containerColor = if (isRegister) SegaColors.EmeraldDark else SegaColors.SegaBlue,
                        height = 48.dp,
                        fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Divider with "یا" label
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(modifier = Modifier.weight(1f), color = SegaColors.BorderSubtle)
                        Text("یا ورود سریع درون‌برنامه‌ای", style = SegaTypography.Caption, color = SegaColors.TextMuted)
                        HorizontalDivider(modifier = Modifier.weight(1f), color = SegaColors.BorderSubtle)
                    }

                    Box(Modifier.fillMaxWidth().height(48.dp)
                        .arcadeKey(Color.White, SegaColors.BorderStrong, onClick = onGoogleSignInClick)) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = Color(0xFFDB4437),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "انتخاب حساب گوگل (ورود و ثبت‌نام آنی)",
                                color = Color(0xFF0F172A),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 1.5. MULTI-STEP PROFILE ONBOARDING & EDIT PROFILE MODAL
//      Step 1: Username / Display Name, Age, Gender
//      Step 2: Choose from 27 Official Shahsara Avatars OR Upload Custom Photo -> Save
// ─────────────────────────────────────────────────────────────────────────────
fun encodeUriToBase64DataUrl(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val original = BitmapFactory.decodeStream(input) ?: return null
            val targetSize = 220
            val scaled = Bitmap.createScaledBitmap(original, targetSize, targetSize, true)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            "data:image/jpeg;base64,$b64"
        }
    } catch (_: Exception) {
        null
    }
}

fun formatGenderFa(gender: String): String = when (gender.lowercase()) {
    "male", "آقا", "مرد" -> "آقا"
    "female", "خانم", "زن" -> "خانم"
    "other", "سایر" -> "سایر"
    else -> ""
}

@Composable
fun ProfileOnboardingScreen(
    controller: SegaAppController,
    isEditMode: Boolean = false,
    onDismissEdit: (() -> Unit)? = null
) {
    val user = controller.currentUser
    var step by remember { mutableIntStateOf(1) }
    val initialName = user?.displayName?.ifBlank { user.username } ?: ""
    var username by remember(initialName) {
        mutableStateOf(initialName)
    }
    var displayName by remember(initialName) {
        mutableStateOf(initialName)
    }
    var ageText by remember(user?.age) {
        mutableStateOf(if ((user?.age ?: 0) > 0) user!!.age.toString() else "22")
    }
    var selectedGender by remember(user?.gender) {
        mutableStateOf(
            when (user?.gender?.lowercase()) {
                "female", "خانم" -> "female"
                "other", "سایر" -> "other"
                else -> "male"
            }
        )
    }
    var selectedPhotoUrl by remember(user?.photoUrl) {
        mutableStateOf(
            if (!user?.photoUrl.isNullOrBlank()) user!!.photoUrl
            else "avatars/${SHAHSARA_AVATARS.first()}"
        )
    }

    val context = LocalContext.current
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val dataUrl = encodeUriToBase64DataUrl(context, uri)
            if (dataUrl != null) {
                selectedPhotoUrl = dataUrl
                controller.showToast("تصویر دلخواه شما از گالری بارگذاری شد ✨")
            } else {
                controller.showToast("خطا در خواندن تصویر انتخاب‌شده")
            }
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SegaColors.CanvasGradient)
                .padding(horizontal = SegaDimens.lg, vertical = SegaDimens.md),
            contentAlignment = Alignment.Center
        ) {
            SegaSurfaceCard(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                containerColor = SegaColors.SurfacePrimary,
                borderColor = SegaColors.BorderStrong,
                borderWidth = 1.5.dp,
                shape = SegaDimens.ShapeXl,
                contentPadding = PaddingValues(SegaDimens.lg)
            ) {
                ProfileWizardContent(
                    controller = controller,
                    isEditMode = isEditMode,
                    step = step,
                    onStepChange = { step = it },
                    username = username,
                    onUsernameChange = {
                        username = it
                        if (displayName.isBlank() || displayName == username.dropLast(1)) {
                            displayName = it
                        }
                    },
                    displayName = displayName,
                    onDisplayNameChange = { displayName = it },
                    ageText = ageText,
                    onAgeTextChange = { ageText = it.filter { ch -> ch.isDigit() }.take(3) },
                    selectedGender = selectedGender,
                    onGenderChange = { selectedGender = it },
                    selectedPhotoUrl = selectedPhotoUrl,
                    onPhotoUrlChange = { selectedPhotoUrl = it },
                    onPickFromGallery = { galleryLauncher.launch("image/*") },
                    onDismissEdit = onDismissEdit
                )
            }
        }
    }
}

@Composable
fun ProfileEditModalDialog(
    controller: SegaAppController,
    onDismiss: () -> Unit
) {
    val user = controller.currentUser
    var step by remember { mutableIntStateOf(1) }
    val initialEditName = user?.displayName?.ifBlank { user.username } ?: ""
    var username by remember(initialEditName) { mutableStateOf(initialEditName) }
    var displayName by remember(initialEditName) { mutableStateOf(initialEditName) }
    var ageText by remember(user?.age) {
        mutableStateOf(if ((user?.age ?: 0) > 0) user!!.age.toString() else "22")
    }
    var selectedGender by remember(user?.gender) {
        mutableStateOf(
            when (user?.gender?.lowercase()) {
                "female", "خانم" -> "female"
                "other", "سایر" -> "other"
                else -> "male"
            }
        )
    }
    var selectedPhotoUrl by remember(user?.photoUrl) {
        mutableStateOf(
            if (!user?.photoUrl.isNullOrBlank()) user!!.photoUrl
            else "avatars/${SHAHSARA_AVATARS.first()}"
        )
    }

    val context = LocalContext.current
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val dataUrl = encodeUriToBase64DataUrl(context, uri)
            if (dataUrl != null) {
                selectedPhotoUrl = dataUrl
                controller.showToast("تصویر جدید از گالری انتخاب شد ✨")
            }
        }
    }

    SegaModalDialog(
        title = "ویرایش پروفایل کاربری",
        subtitle = "نام کاربری، سن، جنسیت و تصویر پروفایل شاه‌سرا خود را ویرایش کنید",
        icon = Icons.Default.ManageAccounts,
        onDismiss = onDismiss
    ) {
        ProfileWizardContent(
            controller = controller,
            isEditMode = true,
            step = step,
            onStepChange = { step = it },
            username = username,
            onUsernameChange = { username = it },
            displayName = displayName,
            onDisplayNameChange = { displayName = it },
            ageText = ageText,
            onAgeTextChange = { ageText = it.filter { ch -> ch.isDigit() }.take(3) },
            selectedGender = selectedGender,
            onGenderChange = { selectedGender = it },
            selectedPhotoUrl = selectedPhotoUrl,
            onPhotoUrlChange = { selectedPhotoUrl = it },
            onPickFromGallery = { galleryLauncher.launch("image/*") },
            onDismissEdit = onDismiss
        )
    }
}

@Composable
private fun ProfileWizardContent(
    controller: SegaAppController,
    isEditMode: Boolean,
    step: Int,
    onStepChange: (Int) -> Unit,
    username: String,
    onUsernameChange: (String) -> Unit,
    displayName: String,
    onDisplayNameChange: (String) -> Unit,
    ageText: String,
    onAgeTextChange: (String) -> Unit,
    selectedGender: String,
    onGenderChange: (String) -> Unit,
    selectedPhotoUrl: String,
    onPhotoUrlChange: (String) -> Unit,
    onPickFromGallery: () -> Unit,
    onDismissEdit: (() -> Unit)?
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SegaDimens.md)
    ) {
        // Header Banner (Only in full-screen Onboarding mode)
        if (!isEditMode) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(SegaDimens.ShapeLg)
                    .background(SegaColors.HeroGradient)
                    .border(1.dp, SegaColors.SegaBlueGlow.copy(alpha = 0.45f), SegaDimens.ShapeLg)
                    .padding(vertical = 14.dp, horizontal = 16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SegaAvatar(
                        displayName = displayName.ifBlank { username.ifBlank { "S" } },
                        avatarColorHex = controller.currentUser?.avatarColor ?: "#2563EB",
                        photoUrl = selectedPhotoUrl,
                        size = 54.dp,
                        ringColor = Color.White
                    )
                    Column {
                        Text(
                            text = "کارت بازیکن شاه‌سرا",
                            color = Color.White,
                            style = SegaTypography.Headline,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "مرحله $step از ۲ • اطلاعات اولیه خود را برای ورود به باشگاه تنظیم کنید",
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        // Stepper Tabs Indicator (Step 1 vs Step 2 vs Step 3 Change Password in Edit Mode)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(SegaDimens.ShapeMd)
                .background(SegaColors.BackgroundDeep)
                .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val step1Active = step == 1
            val step2Active = step == 2
            val step3Active = step == 3
            Box(
                modifier = Modifier
                    .weight(1f)
                    .arcadeTab(step1Active) { onStepChange(1) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "۱. مشخصات",
                    color = if (step1Active) Color.White else SegaColors.TextSecondary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .arcadeTab(step2Active) { onStepChange(2) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "۲. تصویر پروفایل",
                    color = if (step2Active) Color.White else SegaColors.TextSecondary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp
                )
            }
            if (isEditMode) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .arcadeTab(step3Active) { onStepChange(3) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "۳. تغییر رمز",
                        color = if (step3Active) Color.White else SegaColors.TextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp
                    )
                }
            }
        }

        if (step == 1) {
            // ─── STEP 1: SINGLE USERNAME, AGE, GENDER ───────────────────────
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "نام کاربری شما چیست؟",
                    style = SegaTypography.BodyBold,
                    color = SegaColors.SegaBlueGlow,
                    fontSize = 12.sp
                )

                SegaTextField(
                    value = username,
                    onValueChange = {
                        onUsernameChange(it)
                        onDisplayNameChange(it)
                    },
                    placeholder = "نام کاربری در بازی و چت (مثال: امیر شاه‌سرا)",
                    leadingIcon = Icons.Default.Person,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "سن شما چند سال است؟",
                    style = SegaTypography.BodyBold,
                    color = SegaColors.SegaBlueGlow,
                    fontSize = 12.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SegaIconButton(
                        icon = Icons.Default.Remove,
                        onClick = {
                            val current = ageText.toIntOrNull() ?: 20
                            onAgeTextChange((current - 1).coerceAtLeast(5).toString())
                        },
                        size = 44.dp
                    )
                    SegaTextField(
                        value = ageText,
                        onValueChange = onAgeTextChange,
                        placeholder = "سن (مثال: ۲۲)",
                        leadingIcon = Icons.Default.Cake,
                        modifier = Modifier.weight(1f)
                    )
                    SegaIconButton(
                        icon = Icons.Default.Add,
                        onClick = {
                            val current = ageText.toIntOrNull() ?: 20
                            onAgeTextChange((current + 1).coerceAtMost(99).toString())
                        },
                        size = 44.dp
                    )
                }

                Text(
                    text = "جنسیت خود را انتخاب کنید:",
                    style = SegaTypography.BodyBold,
                    color = SegaColors.SegaBlueGlow,
                    fontSize = 12.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val genders = listOf(
                        Triple("male", "آقا", Icons.Default.Male),
                        Triple("female", "خانم", Icons.Default.Female),
                        Triple("other", "سایر", Icons.Default.Person)
                    )
                    genders.forEach { (key, label, icon) ->
                        val isSelected = selectedGender == key
                        Box(Modifier.weight(1f).height(44.dp)
                            .arcadeTab(isSelected) { onGenderChange(key) }) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label,
                                    tint = if (isSelected) Color.White else SegaColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = label,
                                    color = if (isSelected) Color.White else SegaColors.TextSecondary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isEditMode && onDismissEdit != null) {
                        SegaOutlinedButton(
                            text = "انصراف",
                            onClick = onDismissEdit,
                            accentColor = SegaColors.TextSecondary,
                            modifier = Modifier.weight(1f),
                            height = 46.dp
                        )
                    }
                    SegaButton(
                        text = "مرحله بعد: انتخاب تصویر پروفایل",
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        onClick = {
                            if (username.trim().length < 2) {
                                controller.showToast("لطفاً نام کاربری معتبر (حداقل ۲ حرف) وارد کنید")
                            } else {
                                onStepChange(2)
                            }
                        },
                        containerColor = SegaColors.SegaBlue,
                        modifier = Modifier.weight(1.6f),
                        height = 46.dp
                    )
                }
            }
        } else if (step == 2) {
            // ─── STEP 2: SHAHSARA AVATARS + UPLOAD FROM GALLERY ─────────────
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Live Selected Avatar Preview + Custom Upload CTA
                SegaSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = SegaColors.SurfaceElevated,
                    borderColor = SegaColors.SegaBlueLight.copy(alpha = 0.45f),
                    contentPadding = PaddingValues(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            SegaAvatar(
                                displayName = displayName.ifBlank { username.ifBlank { "S" } },
                                avatarColorHex = controller.currentUser?.avatarColor ?: "#2563EB",
                                photoUrl = selectedPhotoUrl,
                                size = 54.dp,
                                ringColor = SegaColors.EmeraldSuccess
                            )
                            Column {
                                Text(
                                    text = displayName.ifBlank { username },
                                    style = SegaTypography.Title,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "${ageText.ifBlank { "22" }} ساله • ${formatGenderFa(selectedGender)}",
                                    style = SegaTypography.Caption,
                                    color = SegaColors.EmeraldSuccess
                                )
                            }
                        }

                        SegaOutlinedButton(
                            text = "آپلود از گالری",
                            icon = Icons.Default.AddPhotoAlternate,
                            onClick = onPickFromGallery,
                            accentColor = SegaColors.GenesisGold,
                            height = 38.dp
                        )
                    }
                }

                Text(
                    text = "یا یکی از ۲۷ تصویر پروفایل رسمی شاه‌سرا را انتخاب کنید:",
                    style = SegaTypography.Caption,
                    color = SegaColors.TextSecondary
                )

                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(215.dp)
                        .clip(SegaDimens.ShapeMd)
                        .background(SegaColors.BackgroundDeep)
                        .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(SHAHSARA_AVATARS) { avatarFile ->
                        val assetUrl = "avatars/$avatarFile"
                        val isSelected = selectedPhotoUrl.endsWith(avatarFile)
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) SegaColors.EmeraldSuccess.copy(alpha = 0.25f)
                                    else SegaColors.SurfaceElevated
                                )
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) SegaColors.EmeraldSuccess else SegaColors.BorderSubtle,
                                    shape = CircleShape
                                )
                                .clickable { onPhotoUrlChange(assetUrl) }
                                .padding(2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            ShahsaraAssetImage(
                                assetPath = assetUrl,
                                contentDescription = avatarFile,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SegaOutlinedButton(
                        text = "مرحله قبل",
                        onClick = { onStepChange(1) },
                        accentColor = SegaColors.TextSecondary,
                        modifier = Modifier.weight(1f),
                        height = 46.dp
                    )
                    SegaButton(
                        text = if (isEditMode) "ذخیره تغییرات پروفایل" else "ذخیره و ورود به باشگاه",
                        icon = Icons.Default.CheckCircle,
                        isLoading = controller.isLoading,
                        containerColor = SegaColors.EmeraldDark,
                        onClick = {
                            val parsedAge = ageText.toIntOrNull() ?: 22
                            val unifiedName = username.trim()
                            controller.saveUserProfile(
                                username = unifiedName,
                                displayName = unifiedName,
                                age = parsedAge,
                                gender = selectedGender,
                                photoUrl = selectedPhotoUrl,
                                onComplete = { onDismissEdit?.invoke() }
                            )
                        },
                        modifier = Modifier.weight(1.7f),
                        height = 46.dp
                    )
                }
            }
        } else {
            // ─── STEP 3: CHANGE PASSWORD (IN EDIT PROFILE MODAL) ────────────
            var currentPassword by remember { mutableStateOf("") }
            var newPassword by remember { mutableStateOf("") }
            var confirmPassword by remember { mutableStateOf("") }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "تغییر رمز عبور حساب کاربری:",
                    style = SegaTypography.BodyBold,
                    color = SegaColors.SegaBlueGlow,
                    fontSize = 12.sp
                )

                SegaTextField(
                    value = currentPassword,
                    onValueChange = { currentPassword = it },
                    placeholder = "رمز عبور فعلی (در صورت ورود با گوگل خالی بگذارید)",
                    leadingIcon = Icons.Default.LockOpen,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )

                SegaTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    placeholder = "رمز عبور جدید (حداقل ۴ کاراکتر)",
                    leadingIcon = Icons.Default.Lock,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )

                SegaTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    placeholder = "تکرار رمز عبور جدید",
                    leadingIcon = Icons.Default.CheckCircleOutline,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (onDismissEdit != null) {
                        SegaOutlinedButton(
                            text = "بستن",
                            onClick = onDismissEdit,
                            accentColor = SegaColors.TextSecondary,
                            modifier = Modifier.weight(1f),
                            height = 46.dp
                        )
                    }
                    SegaButton(
                        text = "ذخیره رمز جدید",
                        icon = Icons.Default.Save,
                        isLoading = controller.isLoading,
                        containerColor = SegaColors.SegaBlue,
                        onClick = {
                            if (newPassword.trim().length < 4) {
                                controller.showToast("رمز عبور جدید باید حداقل ۴ کاراکتر باشد")
                            } else if (newPassword != confirmPassword) {
                                controller.showToast("رمز عبور جدید و تکرار آن یکسان نیستند")
                            } else {
                                controller.changePassword(currentPassword, newPassword) {
                                    onDismissEdit?.invoke()
                                }
                            }
                        },
                        modifier = Modifier.weight(1.6f),
                        height = 46.dp
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 2. LANDING PAGE AFTER MULTI-STEP FORM (ConsoleHubScreen)
//    - Top User Profile Bar (Avatar + Name + Age/Gender + Edit Profile Button)
//    - 2 Vertically Stacked Accordion Tabs:
//        1) بازی‌های قدیمی و نوستالژی (Shahsara Icons: Sega, Super Nintendo, NES, PS1)
//        2) بازی‌های کارتی و فکری شاه‌سرا (10 Shahsara Card/Board Games with official icons)
//    - Public Chat Section directly below the 2 Accordion Tabs!
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun ConsoleHubScreen(controller: SegaAppController) {
    var chatSelected by rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = chatSelected) { chatSelected = false }
    var publicChatInput by rememberSaveable { mutableStateOf("") }
    var otpInput by remember { mutableStateOf("") }
    var showVerifyBanner by remember { mutableStateOf(false) }

    val user = controller.currentUser

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SegaColors.CanvasGradient)
                .padding(horizontal = SegaDimens.md, vertical = SegaDimens.sm),
            verticalArrangement = Arrangement.spacedBy(SegaDimens.sm)
        ) {
            // ─── 1. TOP USER PROFILE HEADER BAR (CLICK TO EDIT PROFILE) ──────
            SegaSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = SegaColors.SurfaceElevated,
                borderColor = SegaColors.BorderStrong,
                shape = SegaDimens.ShapeMd,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { controller.showEditProfileModal = true }
                    ) {
                        SegaAvatar(
                            displayName = user?.displayName?.ifBlank { user.username } ?: "S",
                            avatarColorHex = user?.avatarColor ?: "#2563EB",
                            photoUrl = user?.photoUrl ?: "",
                            size = 42.dp,
                            ringColor = SegaColors.SegaBlueLight
                        )
                        Text(
                            text = user?.displayName?.ifBlank { user.username } ?: "بازیکن",
                            style = SegaTypography.Title,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Dark / Light Theme Toggle Icon Button (Persisted across login/logout)
                        SegaIconButton(
                            icon = if (SegaColors.isDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                            onClick = { controller.toggleTheme() },
                            contentDescription = if (SegaColors.isDark) "حالت روشن" else "حالت تیره",
                            containerColor = SegaColors.SurfacePrimary,
                            contentColor = SegaColors.SegaBlueGlow,
                            borderColor = SegaColors.BorderStrong,
                            size = 38.dp
                        )

                        // Friends List Icon Button (with badge dot if pending requests exist)
                        Box {
                            SegaIconButton(
                                icon = Icons.Default.People,
                                onClick = {
                                    controller.fetchFriends()
                                    controller.activePrivateChatFriend = null
                                    controller.showFriendsModal = true
                                },
                                contentDescription = "لیست دوستان",
                                containerColor = SegaColors.SurfacePrimary,
                                contentColor = SegaColors.SegaBlueGlow,
                                borderColor = SegaColors.BorderStrong,
                                size = 38.dp
                            )
                            if (controller.friendRequests.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(SegaColors.RubyDanger)
                                )
                            }
                        }

                        if (user?.emailVerified == false) {
                            SegaIconButton(icon = Icons.Default.MarkEmailUnread,
                                onClick = { showVerifyBanner = !showVerifyBanner },
                                contentDescription = "تأیید ایمیل", size = 38.dp)
                        }

                        // Logout Icon Button
                        SegaIconButton(
                            icon = Icons.AutoMirrored.Filled.Logout,
                            onClick = { controller.logout() },
                            contentDescription = "خروج از حساب",
                            containerColor = SegaColors.RubySoft,
                            contentColor = SegaColors.RubyDanger,
                            borderColor = SegaColors.RubyDanger.copy(alpha = 0.35f),
                            size = 38.dp
                        )
                    }
                }
            }

            // Optional Email Verification Banner
            AnimatedVisibility(visible = user?.emailVerified == false && showVerifyBanner) {
                SegaSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = SegaColors.SurfaceElevated,
                    borderColor = SegaColors.GenesisGold.copy(alpha = 0.45f),
                    contentPadding = PaddingValues(SegaDimens.sm)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SegaTextField(
                            value = otpInput,
                            onValueChange = { otpInput = it },
                            placeholder = "کد ۶ رقمی ایمیل",
                            leadingIcon = Icons.Default.Key,
                            modifier = Modifier.weight(1f)
                        )
                        SegaButton(
                            text = "تایید",
                            onClick = { controller.verifyOtpCode(otpInput) },
                            containerColor = SegaColors.SegaBlue,
                            height = 42.dp
                        )
                        SegaIconButton(
                            icon = Icons.Default.Close,
                            onClick = { showVerifyBanner = false },
                            size = 32.dp
                        )
                    }
                }
            }

            ClubNavigation(chat = chatSelected, selectChat = { chatSelected = it })
            if (!chatSelected) {
                ArcadeLibrary(controller, Modifier.fillMaxWidth().weight(1f))
            } else {
                ClubChatPanel(controller, Modifier.weight(1f), publicChatInput, { publicChatInput = it }) { controller.joinHokmRoom(it) }
            }
        }
    }
}

@Composable
internal fun ClubChatPanel(
    controller: SegaAppController,
    modifier: Modifier,
    publicChatInput: String,
    onInput: (String) -> Unit,
    onInvite: (String) -> Unit
) {
    SegaSurfaceCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = SegaColors.SurfacePrimary,
        borderColor = SegaColors.BorderStrong,
        shape = SegaDimens.ShapeLg,
        contentPadding = PaddingValues(10.dp)
    ) {
        // Chat Header + Horizontal Online Players Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = talkIcon,
                    contentDescription = null,
                    tint = SegaColors.SegaBlueGlow,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "گفت‌وگوی باشگاه",
                    style = SegaTypography.BodyBold,
                    fontSize = 16.sp
                )
            }
            SegaStatusPill(
                text = "${controller.onlineUsers.size} آنلاین",
                color = SegaColors.EmeraldSuccess,
                showDot = true
            )
        }

        // Compact Horizontal Online Players Strip
        if (controller.onlineUsers.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(controller.onlineUsers) { onlineUser ->
                    Row(
                        modifier = Modifier
                            .clip(SegaDimens.ShapePill)
                            .background(SegaColors.SurfaceElevated)
                            .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapePill)
                            .clickable { controller.openUserProfile(onlineUser.id) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        SegaAvatar(
                            displayName = onlineUser.displayName,
                            avatarColorHex = onlineUser.avatarColor,
                            photoUrl = onlineUser.photoUrl,
                            size = 20.dp,
                            isOnline = true,
                            inRoom = onlineUser.inRoom
                        )
                        Text(
                            text = onlineUser.displayName,
                            color = SegaColors.TextPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Chat Messages List
        val visibleMessages = controller.publicChat.filter { !controller.blockedUserIds.contains(it.senderId) }
        LazyColumn(
            reverseLayout = true,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(SegaDimens.ShapeMd)
                .background(SegaColors.BackgroundDeep)
                .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (visibleMessages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "اولین پیام باشگاه را بنویسید.",
                            style = SegaTypography.Caption,
                            color = SegaColors.TextMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                items(visibleMessages.asReversed()) { msg ->
                    val isMine = msg.senderId == controller.currentUser?.id
                    MessageBubble(isMine) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.clickable { controller.openUserProfile(msg.senderId) }
                        ) {
                            SegaAvatar(
                                displayName = msg.senderName,
                                avatarColorHex = msg.avatarColor,
                                photoUrl = if (isMine && msg.senderPhotoUrl.isBlank()) (controller.currentUser?.photoUrl ?: "") else msg.senderPhotoUrl,
                                size = 22.dp
                            )
                            Text(
                                text = msg.senderName,
                                color = if (isMine) SegaColors.SegaBlueGlow else SegaColors.GenesisGold,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                        Text(
                            text = msg.text,
                            style = SegaTypography.Body,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        if (msg.roomInvite != null) {
                            Spacer(Modifier.height(6.dp))
                            SegaButton(
                                text = "ورود به میز «${msg.roomInvite.gameTitle}»",
                                icon = cabinetIcon,
                                onClick = { onInvite(msg.roomInvite.roomId) },
                                containerColor = SegaColors.EmeraldDark,
                                height = 34.dp,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Chat Input Row
        fun submitChat() {
            if (publicChatInput.isBlank()) return
            controller.sendPublicChat(publicChatInput)
            onInput("")
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SegaTextField(
                value = publicChatInput,
                onValueChange = onInput,
                placeholder = "پیام خود را در چت عمومی بنویسید...",
                onSend = ::submitChat,
                modifier = Modifier.weight(1f)
            )
            SegaIconButton(
                icon = Icons.AutoMirrored.Filled.Send,
                onClick = ::submitChat,
                enabled = publicChatInput.isNotBlank(),
                contentDescription = "ارسال پیام",
                containerColor = SegaColors.SegaBlue,
                contentColor = Color.White,
                borderColor = SegaColors.SegaBlueLight,
                size = 46.dp
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 3. SEGA MAIN LOBBY (Active Rooms Upper Panel + Public Chat & Live Players Sidebar)
// ─────────────────────────────────────────────────────────────────────────────
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SegaLobbyScreen(controller: SegaAppController) {
    val console = controller.retroConsole
    val segaRooms=controller.activeRooms.filter { !it.isNard && it.game.console == console }
    var showCreateRoomDialog by remember { mutableStateOf(false) }
    var passwordPromptRoom by remember { mutableStateOf<GameRoom?>(null) }
    var roomPasswordInput by remember { mutableStateOf("") }
    var publicChatInput by rememberSaveable { mutableStateOf("") }

    var chatSelected by rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = chatSelected) { chatSelected = false }

    var tab by rememberSaveable(console.key) { mutableIntStateOf(0) }
    var pickedGame by remember(console) { mutableStateOf<SegaGame?>(null) }
    val libraryEnabled = console == RetroConsole.SEGA
    fun openCreate() {
        if (libraryEnabled) tab = 1 else showCreateRoomDialog = true
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SegaColors.CanvasGradient)
                .padding(SegaDimens.md),
            verticalArrangement = Arrangement.spacedBy(SegaDimens.sm)
        ) {
            if (!WindowInsets.isImeVisible || !(chatSelected || tab == 3)) LobbyMarquee(false, segaRooms.size, controller.onlineUsers.size, consoleTitle = console.titleFa,
                back = { controller.currentScreen = AppScreen.CONSOLE_HUB }, create = ::openCreate)
            if (libraryEnabled) {
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("اتاق‌ها", "بازی‌ها", "تاریخچه", "گفت‌وگو").forEachIndexed { index, label ->
                        Box(Modifier.weight(1f).height(44.dp).arcadeTab(index == tab) { tab = index },
                            contentAlignment = Alignment.Center) {
                            Text(label, fontSize = 12.sp, maxLines = 1, fontWeight = FontWeight.Bold,
                                color = if (tab == index) Color.White else SegaColors.TextSecondary)
                        }
                    }
                }
            } else ClubNavigation(chatSelected, { chatSelected = it }, libraryLabel = "اتاق‌ها")
            if (libraryEnabled && tab in 1..2) {
                CartridgeLibrary(controller, history = tab == 2) { game ->
                    controller.prepareGame(game) {
                        controller.rememberCartridge(game)
                        pickedGame = game
                        showCreateRoomDialog = true
                    }
                }
            } else if (if (libraryEnabled) tab == 3 else chatSelected) {
                ClubChatPanel(controller, Modifier.weight(1f), publicChatInput, { publicChatInput = it }) { controller.joinRoom(it) }
            } else {
                SegaSurfaceCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    containerColor = SegaColors.SurfacePrimary,
                    borderColor = SegaColors.BorderSubtle,
                    shape = SegaDimens.ShapeLg,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = cabinetIcon,
                                contentDescription = null,
                                tint = SegaColors.SegaBlueGlow,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "میزهای بازی فعال (روی صندلی خالی کلیک کنید و بنشینید)",
                                style = SegaTypography.BodyBold,
                                fontSize = 12.sp
                            )
                        }
                        SegaStatusPill(
                            text = "${segaRooms.size} میز",
                            color = SegaColors.SegaBlueGlow
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    if (segaRooms.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(SegaDimens.ShapeMd)
                                .background(SegaColors.BackgroundDeep.copy(alpha = 0.6f))
                                .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VideogameAsset,
                                    contentDescription = null,
                                    tint = SegaColors.TextMuted,
                                    modifier = Modifier.size(34.dp)
                                )
                                Text(
                                    text = "هنوز هیچ میز بازی فعالی ساخته نشده است",
                                    style = SegaTypography.Subtitle
                                )
                                SegaOutlinedButton(
                                    text = "اولین اتاق ${console.titleFa} را بسازید",
                                    icon = Icons.Default.Add,
                                    onClick = ::openCreate,
                                    accentColor = SegaColors.SegaBlueGlow
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(segaRooms) { room ->
                                RoomRowCard(
                                    room = room,
                                    onJoinClick = {
                                        if (room.isPrivate) {
                                            roomPasswordInput = ""
                                            passwordPromptRoom = room
                                        } else {
                                            controller.joinRoom(room.id)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Create Room Modal
    if (showCreateRoomDialog) {
        CreateRoomDialog(
            controller = controller,
            fixedGame = pickedGame,
            onDismiss = { showCreateRoomDialog = false }
        )
    }

    // Private Room Password Modal (Redesigned with SegaModalDialog)
    if (passwordPromptRoom != null) {
        SegaModalDialog(
            title = "میز بازی خصوصی است",
            subtitle = "برای نشستن روی صندلی ۲ رمز عبور میز را وارد کنید",
            icon = Icons.Default.Lock,
            onDismiss = { passwordPromptRoom = null }
        ) {
            SegaTextField(
                value = roomPasswordInput,
                onValueChange = { roomPasswordInput = it },
                placeholder = "رمز عبور اتاق...",
                leadingIcon = Icons.Default.Key,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SegaOutlinedButton(
                    text = "انصراف",
                    onClick = { passwordPromptRoom = null },
                    accentColor = SegaColors.TextSecondary,
                    modifier = Modifier.weight(1f),
                    height = 44.dp
                )
                SegaButton(
                    text = "ورود به میز",
                    icon = Icons.AutoMirrored.Filled.Login,
                    onClick = {
                        val r = passwordPromptRoom
                        passwordPromptRoom = null
                        if (r != null) controller.joinRoom(r.id, roomPasswordInput)
                    },
                    modifier = Modifier.weight(1.3f),
                    height = 44.dp
                )
            }
        }
    }
}

@Composable
fun RoomRowCard(room: GameRoom, onJoinClick: () -> Unit) {
    val seat2Empty = room.seat2 == null
    val gameColor = remember(room.game.coverColor) {
        parseHexColor(room.game.coverColor, SegaColors.RubyDanger)
    }

    SegaSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = SegaColors.SurfaceElevated,
        borderColor = if (seat2Empty) SegaColors.SegaBlueLight.copy(alpha = 0.45f) else SegaColors.BorderSubtle,
        shape = SegaDimens.ShapeMd,
        contentPadding = PaddingValues(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                // Game Cover Emblem
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(SegaDimens.ShapeSm)
                        .background(
                            Brush.linearGradient(listOf(gameColor, gameColor.copy(alpha = 0.65f)))
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.25f), SegaDimens.ShapeSm),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = cabinetIcon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "16-BIT",
                            color = Color.White,
                            fontWeight = FontWeight.Black,
                            fontSize = 8.sp
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = room.game.titleFa,
                            style = SegaTypography.BodyBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (room.isPrivate) {
                            SegaStatusPill(
                                text = "رمزدار",
                                color = SegaColors.GenesisGold,
                                icon = Icons.Default.Lock
                            )
                        }
                        if (room.voiceEnabled) {
                            SegaStatusPill(
                                text = "صوتی",
                                color = SegaColors.EmeraldSuccess,
                                icon = Icons.Default.Mic
                            )
                        }
                    }

                    // Visual Seat 1 & Seat 2 Occupancy Pills
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "دسته ۱: ${room.seat1?.displayName ?: "-"}",
                            color = SegaColors.EmeraldSuccess,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text("•", color = SegaColors.TextMuted, fontSize = 11.sp)
                        Text(
                            text = if (room.solo) "در حال بازی تک‌نفره" else if (seat2Empty) "دسته ۲: صندلی خالی" else "دسته ۲: ${room.seat2?.displayName}",
                            color = if (seat2Empty) SegaColors.SegaBlueGlow else SegaColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            SegaButton(
                text = if (room.solo) "تک‌نفره" else if (seat2Empty) "نشستن (صندلی ۲)" else "تکمیل",
                icon = if (seat2Empty) Icons.Default.EventSeat else null,
                onClick = onJoinClick,
                enabled = seat2Empty && !room.solo,
                containerColor = if (seat2Empty) SegaColors.SegaBlue else SegaColors.SurfaceInteractive,
                height = 38.dp,
                fontSize = 11.sp
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 4. CREATE ROOM DIALOG (Redesigned with SegaModalDialog & Game Cover Cards)
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun CreateRoomDialog(
    controller: SegaAppController,
    fixedGame: SegaGame? = null,
    onDismiss: () -> Unit
) {
    val console = controller.retroConsole
    val sessionGames = fixedGame?.let { listOf(it) } ?: controller.gamesCatalog.filter { it.console == console }
    val sessionReady = controller.roomConnectionReady
    var attempt by remember(console) { mutableIntStateOf(0) }
    var fetched by remember(console, sessionReady, attempt) { mutableStateOf<List<SegaGame>?>(null) }
    var finished by remember(console, sessionReady, attempt) { mutableStateOf(false) }
    LaunchedEffect(console, sessionReady, sessionGames.isEmpty(), attempt) {
        if (sessionGames.isEmpty()) {
            finished = false
            fetched = controller.fetchRetroCatalog()
            finished = true
        }
    }
    val games = sessionGames.ifEmpty { fetched.orEmpty().filter { it.console == console } }
    var selectedGame by remember(games) {
        mutableStateOf(
            games.find { it.id == controller.savedSegaGameId } ?: games.firstOrNull()
        )
    }
    var roomName by remember { mutableStateOf("میز ${controller.currentUser?.displayName ?: "سگا"}") }
    var chatEnabled by remember { mutableStateOf(controller.savedSegaChatEnabled) }
    var voiceEnabled by remember { mutableStateOf(controller.savedSegaVoiceEnabled) }
    var isPrivate by remember { mutableStateOf(controller.savedSegaIsPrivate) }
    var password by remember { mutableStateOf(controller.savedSegaPassword) }

    SegaModalDialog(
        title = "ساخت اتاق ${console.titleFa}",
        subtitle = "بازی، تنظیمات گفتگو و رمز میز خود را مشخص کنید",
        icon = Icons.Default.AddBox,
        onDismiss = onDismiss
    ) {
        Text(
            text = "انتخاب کارتریج",
            style = SegaTypography.BodyBold,
            color = SegaColors.SegaBlueGlow,
            fontSize = 12.sp
        )

        if (games.isEmpty()) {
            val message = when {
                !finished -> "در حال دریافت فهرست بازی‌های ${console.titleFa}…"
                fetched == null -> "دریافت فهرست بازی‌ها از سرور ناموفق بود."
                console != RetroConsole.SEGA && fetched.orEmpty().isNotEmpty() &&
                    fetched.orEmpty().all { it.console == RetroConsole.SEGA } ->
                    "سرور فعلاً فقط بازی‌های سگا را برگرداند. برای بازی ${console.titleFa}، سرویس نینتندو باید روی سرور فعال باشد."
                else -> "سرور برای ${console.titleFa} بازی‌ای در فهرست ندارد."
            }
            Text(message, style = SegaTypography.Caption)
            if (finished) SegaOutlinedButton(text = "تلاش دوباره", icon = Icons.Default.Refresh,
                onClick = { attempt++; controller.retrySession() })
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(games, key = { it.id }) { game ->
                val selected = selectedGame?.id == game.id
                val accent = if (selected) SegaColors.SegaBlueGlow else SegaColors.BorderStrong
                Column(
                    Modifier.width(146.dp).clip(SegaDimens.ShapeMd)
                        .background(if (selected) SegaColors.SurfaceInteractive else SegaColors.BackgroundDeep)
                        .border(if (selected) 2.dp else 1.dp, accent, SegaDimens.ShapeMd)
                        .selectable(selected, role = Role.RadioButton) { selectedGame = game }
                        .padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(if (selected) Icons.Default.Check else cabinetIcon, null,
                            tint = accent, modifier = Modifier.size(20.dp))
                        Text(game.players, style = SegaTypography.Caption)
                    }
                    Text(game.titleFa, style = SegaTypography.Title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${game.title} · ${game.genre}", style = SegaTypography.Caption,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.fillMaxWidth().height(4.dp).background(parseHexColor(game.coverColor)))
                }
            }
        }

        SegaButton(
            text = "بازی تک‌نفره",
            icon = Icons.Default.PlayCircleFilled,
            enabled = selectedGame != null && sessionReady,
            onClick = {
                val game = selectedGame ?: return@SegaButton
                onDismiss()
                controller.startLocalSolo(game)
            },
            modifier = Modifier.fillMaxWidth(),
            height = 46.dp
        )

        SegaTextField(
            value = roomName,
            onValueChange = { roomName = it },
            placeholder = "عنوان اتاق بازی",
            leadingIcon = Icons.Default.MeetingRoom,
            modifier = Modifier.fillMaxWidth()
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SegaSwitchRow(
                title = "چت متنی حین بازی فعال باشد",
                checked = chatEnabled,
                onCheckedChange = { chatEnabled = it },
                icon = talkIcon,
                iconTint = SegaColors.SegaBlueGlow
            )
            SegaSwitchRow(
                title = "صحبت صوتی (میکروفون) حین بازی",
                checked = voiceEnabled,
                onCheckedChange = { voiceEnabled = it },
                icon = Icons.Default.Mic,
                iconTint = SegaColors.EmeraldSuccess
            )
            SegaSwitchRow(
                title = "اتاق خصوصی با رمز عبور",
                checked = isPrivate,
                onCheckedChange = { isPrivate = it },
                icon = Icons.Default.Lock,
                iconTint = SegaColors.GenesisGold
            )
        }

        AnimatedVisibility(visible = isPrivate) {
            SegaTextField(
                value = password,
                onValueChange = { password = it },
                placeholder = "رمز عبور دلخواه برای ورود همبازی...",
                leadingIcon = Icons.Default.Key,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SegaOutlinedButton(
                text = "انصراف",
                onClick = onDismiss,
                accentColor = SegaColors.TextSecondary,
                modifier = Modifier.weight(1f),
                height = 46.dp
            )
            SegaButton(
                text = "ساخت اتاق و ورود به میز",
                enabled = selectedGame != null && sessionReady,
                icon = Icons.Default.PlayArrow,
                containerColor = SegaColors.EmeraldDark,
                onClick = {
                    val gId = selectedGame?.id ?: return@SegaButton
                    controller.createRoom(
                        gameId = gId,
                        roomName = roomName,
                        chatEnabled = chatEnabled,
                        voiceEnabled = voiceEnabled,
                        password = if (isPrivate) password else ""
                    )
                    onDismiss()
                },
                modifier = Modifier.weight(1.6f),
                height = 46.dp
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 5. ROOM LOBBY SCREEN (Arcade VS Matchup Seats + Invite Bar + Room Chat + Start CTA)
// ─────────────────────────────────────────────────────────────────────────────
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoomLobbyScreen(controller: SegaAppController) {
    val room = controller.currentRoom ?: return
    val isHost = controller.myController == 1
    var showInviteFriendsModal by remember { mutableStateOf(false) }
    var roomChatInput by rememberSaveable(room.id) { mutableStateOf("") }
    val typing = WindowInsets.isImeVisible || WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    fun sendMessage() {
        if (roomChatInput.isBlank()) return
        controller.sendRoomChat(roomChatInput)
        roomChatInput = ""
    }
    val ctx = LocalContext.current

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
            val available = maxHeight
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SegaColors.CanvasGradient)
                    .padding(SegaDimens.md),
                verticalArrangement = Arrangement.spacedBy(SegaDimens.sm)
            ) {
                // The chat panel keeps its identity and focus while the IME animates.
                if (!typing) {
                    Column(Modifier.fillMaxWidth()
                        .heightIn(max = (available - 266.dp).coerceAtLeast(70.dp))
                        .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(SegaDimens.sm)) {
                        // Top Room Header Bar
                        SegaSurfaceCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = SegaColors.SurfaceElevated,
                            borderColor = SegaColors.BorderStrong,
                            shape = SegaDimens.ShapeMd,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(SegaDimens.ShapeSm)
                                            .background(parseHexColor(room.game.coverColor, SegaColors.SegaBlue)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = cabinetIcon,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = room.game.titleFa, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            style = SegaTypography.Title,
                                            fontSize = 15.sp
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            SegaStatusPill(
                                                text = room.id,
                                                color = SegaColors.SegaBlueGlow
                                            )
                                            SegaStatusPill(
                                                text = "دسته ${controller.myController}",
                                                color = if (isHost) SegaColors.EmeraldSuccess else SegaColors.SegaCyan
                                            )
                                        }
                                    }
                                }

                                SegaOutlinedButton(
                                    text = "ترک میز",
                                    icon = Icons.AutoMirrored.Filled.ExitToApp,
                                    onClick = { controller.leaveRoom() },
                                    accentColor = SegaColors.RubyDanger,
                                    height = 38.dp
                                )
                            }
                        }

                        // TWO SEATS ARCADE MATCHUP (Seat 1 Host vs Seat 2 Guest)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SeatCard(
                                modifier = Modifier.weight(1f),
                                seatNumber = 1,
                                controllerLabel = "دسته ۱ (میزبان)",
                                seat = room.seat1,
                                isMe = controller.myController == 1
                            )

                            // Center VS Badge
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(SegaColors.SurfaceElevated)
                                    .border(1.5.dp, SegaColors.GenesisGold.copy(alpha = 0.6f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "VS",
                                    color = SegaColors.GenesisGold,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 11.sp
                                )
                            }

                            SeatCard(
                                modifier = Modifier.weight(1f),
                                seatNumber = 2,
                                controllerLabel = "دسته ۲ (همبازی)",
                                seat = room.seat2,
                                isMe = controller.myController == 2
                            )
                        }

                        // INVITE & SHARE BAR
                        SegaSurfaceCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = SegaColors.SurfacePrimary,
                            borderColor = SegaColors.BorderSubtle,
                            shape = SegaDimens.ShapeMd,
                            contentPadding = PaddingValues(10.dp)
                        ) {
                            Text(
                                text = "دعوت از همبازی برای نشستن روی صندلی دوم:",
                                style = SegaTypography.Caption,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SegaButton(
                                    text = "دوستان",
                                    icon = Icons.Default.GroupAdd,
                                    onClick = {
                                        controller.fetchFriends()
                                        showInviteFriendsModal = true
                                    },
                                    containerColor = SegaColors.SegaBlue,
                                    height = 38.dp,
                                    fontSize = 11.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                SegaButton(
                                    text = "چت لابی",
                                    icon = Icons.Default.Campaign,
                                    onClick = { controller.shareRoomToPublicChat() },
                                    containerColor = SegaColors.PurpleAccent,
                                    height = 38.dp,
                                    fontSize = 11.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                SegaButton(
                                    text = "اشتراک",
                                    icon = Icons.Default.Share,
                                    onClick = {
                                        val shareText = "بیا با هم در کلوپ سگا شاه‌سرا بازی «${room.game.titleFa}» رو آنلاین دونفره بازی کنیم!\nکد اتاق: ${room.id}\nورود: https://shahsara.com"
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, shareText)
                                        }
                                        ctx.startActivity(Intent.createChooser(sendIntent, "اشتراک‌گذاری دعوت‌نامه بازی"))
                                    },
                                    containerColor = SegaColors.EmeraldDark,
                                    height = 38.dp,
                                    fontSize = 11.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                    }
                }

                // ROOM CHAT & VOICE PANEL
                SegaSurfaceCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    containerColor = SegaColors.SurfacePrimary,
                    borderColor = SegaColors.BorderSubtle,
                    shape = SegaDimens.ShapeLg,
                    contentPadding = PaddingValues(10.dp)
                ) {
                    if (available >= 190.dp) Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = talkIcon,
                                contentDescription = null,
                                tint = SegaColors.SegaBlueGlow,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "گفتگوی داخل میز",
                                style = SegaTypography.BodyBold,
                                color = SegaColors.SegaBlueGlow,
                                fontSize = 12.sp
                            )
                        }

                        if (room.voiceEnabled) {
                            SegaOutlinedButton(
                                text = if (controller.isVoiceActive) "میکروفون روشن" else "اتصال صوتی",
                                icon = if (controller.isVoiceActive) Icons.Default.Mic else Icons.Default.MicOff,
                                onClick = { controller.toggleVoiceChat(!controller.isVoiceActive) },
                                accentColor = if (controller.isVoiceActive) SegaColors.EmeraldSuccess else SegaColors.TextSecondary,
                                height = 32.dp,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    LazyColumn(
                        reverseLayout = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(SegaDimens.ShapeMd)
                            .background(SegaColors.BackgroundDeep)
                            .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(controller.roomChat.asReversed()) { msg ->
                            PlayerMessage(msg, controller.currentUser?.id, showSeat = true)
                        }
                    }

                    if (room.chatEnabled) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SegaTextField(
                                value = roomChatInput,
                                onValueChange = { roomChatInput = it },
                                placeholder = "پیام به همبازی...",
                                onSend = ::sendMessage,
                                modifier = Modifier.weight(1f)
                            )
                            SegaButton(
                                text = "ارسال",
                                icon = Icons.AutoMirrored.Filled.Send,
                                enabled = roomChatInput.isNotBlank(),
                                onClick = ::sendMessage,
                                height = 48.dp
                            )
                        }
                    }
                }

                // START MULTIPLAYER GAME CTA
                val readyToStart = isHost && controller.roomConnectionReady && !controller.leavingForSolo
                if (!typing) SegaButton(
                    text = when {
                        controller.leavingForSolo -> "در حال شروع بازی…"
                        room.seat2 == null && isHost && !room.supportsSolo -> "خروج از اتاق و بازی تک‌نفره"
                        room.seat2 == null && isHost -> "شروع بازی تک‌نفره"
                        room.seat2 == null -> "منتظر میزبان"
                        isHost -> "شروع بازی با ${room.seat2.displayName}"
                        else -> "در انتظار شروع بازی توسط میزبان"
                    },
                    icon = if (readyToStart) Icons.Default.PlayCircleFilled else Icons.Default.HourglassEmpty,
                    onClick = { controller.startConsoleGame(solo = room.seat2 == null) },
                    enabled = readyToStart,
                    containerColor = SegaColors.EmeraldDark,
                    height = 52.dp,
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    // Invite Friends Dialog (Redesigned with SegaModalDialog)
    if (showInviteFriendsModal) {
        SegaModalDialog(
            title = "دعوت از لیست دوستان",
            subtitle = "دوستان آنلاین خود را به صندلی ۲ این میز دعوت کنید",
            icon = Icons.Default.People,
            onDismiss = { showInviteFriendsModal = false }
        ) {
            if (controller.friendsList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PersonAddDisabled,
                            contentDescription = null,
                            tint = SegaColors.TextMuted,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "دوستان شما هنوز خالی است. می‌توانید از سایدبار بازیکنان در لابی روی نام افراد کلیک کرده و درخواست دوستی ارسال کنید.",
                            style = SegaTypography.Caption,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(controller.friendsList) { friend ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(SegaDimens.ShapeMd)
                                .background(SegaColors.SurfacePrimary)
                                .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SegaAvatar(
                                    displayName = friend.displayName,
                                    avatarColorHex = friend.avatarColor,
                                    photoUrl = friend.photoUrl,
                                    size = 36.dp,
                                    isOnline = friend.online
                                )
                                Column {
                                    Text(friend.displayName, style = SegaTypography.BodyBold)
                                    Text(
                                        text = if (friend.online) "آنلاین" else "آفلاین",
                                        color = if (friend.online) SegaColors.EmeraldSuccess else SegaColors.TextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            SegaButton(
                                text = "ارسال دعوت",
                                icon = Icons.AutoMirrored.Filled.Send,
                                onClick = {
                                    controller.inviteFriendToRoom(friend.id)
                                    showInviteFriendsModal = false
                                },
                                height = 36.dp,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SeatCard(
    modifier: Modifier = Modifier,
    seatNumber: Int,
    controllerLabel: String,
    seat: RoomSeat?,
    isMe: Boolean
) {
    val accentColor = if (seatNumber == 1) SegaColors.EmeraldSuccess else SegaColors.SegaCyan

    SegaSurfaceCard(
        modifier = modifier.height(142.dp),
        containerColor = if (seat != null) SegaColors.SurfaceElevated else SegaColors.SurfacePrimary,
        borderColor = if (seat != null) accentColor else SegaColors.BorderSubtle,
        borderWidth = if (seat != null) 1.8.dp else 1.dp,
        shape = SegaDimens.ShapeLg,
        contentPadding = PaddingValues(12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            SegaStatusPill(
                text = "صندلی $seatNumber • $controllerLabel",
                color = accentColor,
                icon = Icons.Default.Gamepad
            )

            if (seat != null) {
                SegaAvatar(
                    displayName = seat.displayName,
                    avatarColorHex = seat.avatarColor,
                    photoUrl = seat.photoUrl,
                    size = 46.dp,
                    isOnline = true,
                    ringColor = accentColor
                )
                Text(
                    text = if (isMe) "${seat.displayName} (شما)" else seat.displayName,
                    style = SegaTypography.BodyBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Icon(
                    imageVector = Icons.Default.EventSeat,
                    contentDescription = null,
                    tint = SegaColors.TextMuted,
                    modifier = Modifier.size(34.dp)
                )
                Text(
                    text = "صندلی خالی (منتظر همبازی...)",
                    style = SegaTypography.Caption,
                    color = SegaColors.TextMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 6. PLAYER PROFILE MODAL (Redesigned with SegaModalDialog, Stats Cards & Actions)
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun UserProfileDialog(
    profile: UserProfile,
    controller: SegaAppController,
    onDismiss: () -> Unit,
    bot: Boolean = false
) {
    val isMe = profile.id == controller.currentUser?.id

    SegaModalDialog(
        title = "پروفایل بازیکن",
        subtitle = if (bot) "ربات میز ${controller.currentHokmRoom?.gameName ?: "حکم"}" else "@${profile.username}",
        icon = Icons.Default.Person,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SegaAvatar(
                displayName = profile.displayName,
                avatarColorHex = profile.avatarColor,
                photoUrl = profile.photoUrl,
                size = 96.dp,
                isOnline = profile.online,
                ringColor = SegaColors.SegaBlueLight
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(profile.displayName, style = SegaTypography.Headline, fontSize = 18.sp)
                val metaParts = mutableListOf<String>()
                if (profile.age > 0) metaParts.add("${profile.age} ساله")
                val gFa = formatGenderFa(profile.gender)
                if (gFa.isNotBlank()) metaParts.add(gFa)
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = SegaTypography.Caption,
                        color = SegaColors.SegaBlueGlow,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                Text(profile.bio, style = SegaTypography.Caption, modifier = Modifier.padding(top = 2.dp))
            }

            if (bot) return@Column
            Text("امتیاز ترک میز حکم  ${profile.hokmPoints}", style = SegaTypography.Caption)
            // Stats Row Cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SegaSurfaceCard(
                    modifier = Modifier.weight(1f),
                    containerColor = SegaColors.SurfacePrimary,
                    borderColor = SegaColors.EmeraldSuccess.copy(alpha = 0.35f),
                    shape = SegaDimens.ShapeMd
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.EmojiEvents,
                            contentDescription = null,
                            tint = SegaColors.GenesisGold,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "${profile.wins}",
                            style = SegaTypography.Headline,
                            color = SegaColors.EmeraldSuccess
                        )
                        Text("تعداد بردها", style = SegaTypography.Caption)
                    }
                }

                SegaSurfaceCard(
                    modifier = Modifier.weight(1f),
                    containerColor = SegaColors.SurfacePrimary,
                    borderColor = SegaColors.SegaBlueLight.copy(alpha = 0.35f),
                    shape = SegaDimens.ShapeMd
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = cabinetIcon,
                            contentDescription = null,
                            tint = SegaColors.SegaBlueGlow,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "${profile.gamesPlayed}",
                            style = SegaTypography.Headline,
                            color = SegaColors.SegaBlueGlow
                        )
                        Text("مسابقات انجام‌شده", style = SegaTypography.Caption)
                    }
                }
            }

            if (isMe) {
                SegaButton(
                    text = "ویرایش اطلاعات پروفایل من",
                    icon = Icons.Default.Edit,
                    onClick = {
                        onDismiss()
                        controller.showEditProfileModal = true
                    },
                    containerColor = SegaColors.SegaBlue,
                    modifier = Modifier.fillMaxWidth(),
                    height = 44.dp
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SegaButton(
                        text = when {
                            profile.isFriend -> "دوست شما"
                            profile.requestSent -> "درخواست ارسال شده"
                            profile.requestReceived -> "پذیرفتن دوستی"
                            else -> "درخواست دوستی"
                        },
                        icon = if (profile.isFriend) Icons.Default.Check else Icons.Default.PersonAdd,
                        onClick = { controller.sendFriendRequest(profile.id) },
                        enabled = !profile.isFriend && !profile.requestSent,
                        containerColor = SegaColors.EmeraldDark,
                        modifier = Modifier.weight(1f),
                        height = 44.dp
                    )

                    SegaOutlinedButton(
                        text = if (profile.isBlocked) "رفع مسدودیت" else "مسدودسازی بازیکن",
                        icon = Icons.Default.Block,
                        onClick = { controller.toggleBlockUser(profile.id) },
                        accentColor = if (profile.isBlocked) SegaColors.EmeraldSuccess else SegaColors.RubyDanger,
                        modifier = Modifier.weight(1f),
                        height = 44.dp
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 7. FRIENDS LIST & PRIVATE CHAT MODAL (Accessible from Top Bar Friends Icon)
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun FriendsAndPrivateChatModalDialog(
    controller: SegaAppController,
    onDismiss: () -> Unit
) {
    val activeFriend = controller.activePrivateChatFriend
    var dmInput by remember { mutableStateOf("") }
    var friendPendingDelete by remember { mutableStateOf<UserProfile?>(null) }

    SegaModalDialog(
        title = if (activeFriend != null) "گفتگوی خصوصی با ${activeFriend.displayName}" else "دوستان شما",
        subtitle = if (activeFriend != null) {
            if (activeFriend.online) "آنلاین • پیام مستقیم" else "آفلاین"
        } else {
            "برای گفتگو روی نام دوست خود بزنید یا لیست دوستان را مدیریت کنید"
        },
        icon = if (activeFriend != null) Icons.Default.Forum else Icons.Default.People,
        onDismiss = {
            controller.activePrivateChatFriend = null
            onDismiss()
        }
    ) {
        if (activeFriend != null) {
            // ─── PRIVATE CHAT VIEW WITH SELECTED FRIEND ─────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SegaOutlinedButton(
                    text = "بازگشت به لیست دوستان",
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    onClick = { controller.activePrivateChatFriend = null },
                    accentColor = SegaColors.SegaBlueGlow,
                    height = 36.dp
                )
                SegaOutlinedButton(
                    text = "حذف دوست",
                    icon = Icons.Default.PersonRemove,
                    onClick = { friendPendingDelete = activeFriend },
                    accentColor = SegaColors.RubyDanger,
                    height = 36.dp
                )
            }

            LazyColumn(
                reverseLayout = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .clip(SegaDimens.ShapeMd)
                    .background(SegaColors.BackgroundDeep)
                    .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (controller.privateChatMessages.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "هنوز پیامی رد و بدل نشده است. اولین پیام را برای ${activeFriend.displayName} بنویسید!",
                                style = SegaTypography.Caption,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    items(controller.privateChatMessages.asReversed()) { msg ->
                        val isMe = msg.senderId == controller.currentUser?.id
                        MessageBubble(isMe) {
                            Text(
                                text = if (isMe) "شما" else msg.senderName,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isMe) SegaColors.SegaBlueGlow else SegaColors.TextSecondary
                            )
                            Text(
                                text = msg.text,
                                style = SegaTypography.Body,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SegaTextField(
                    value = dmInput,
                    onValueChange = { dmInput = it },
                    placeholder = "پیام خصوصی به ${activeFriend.displayName}...",
                    modifier = Modifier.weight(1f)
                )
                SegaIconButton(
                    icon = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "ارسال پیام",
                    onClick = {
                        if (dmInput.isNotBlank()) {
                            controller.sendPrivateChat(activeFriend.id, dmInput)
                            dmInput = ""
                        }
                    },
                    containerColor = SegaColors.SegaBlue,
                    contentColor = Color.White,
                    borderColor = SegaColors.SegaBlueLight,
                    size = 46.dp
                )
            }
        } else {
            // ─── FRIENDS & REQUESTS LIST VIEW ───────────────────────────────
            if (controller.friendRequests.isNotEmpty()) {
                Text(
                    text = "درخواست‌های دوستی دریافتی (${controller.friendRequests.size}):",
                    style = SegaTypography.BodyBold,
                    color = SegaColors.SegaBlueGlow,
                    fontSize = 12.sp
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    controller.friendRequests.forEach { reqUser ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(SegaDimens.ShapeMd)
                                .background(SegaColors.SurfacePrimary)
                                .border(1.dp, SegaColors.SegaBlueLight.copy(alpha = 0.4f), SegaDimens.ShapeMd)
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SegaAvatar(
                                    displayName = reqUser.displayName,
                                    avatarColorHex = reqUser.avatarColor,
                                    photoUrl = reqUser.photoUrl,
                                    size = 34.dp
                                )
                                Text(reqUser.displayName, style = SegaTypography.BodyBold)
                            }
                            SegaButton(
                                text = "تایید دوستی",
                                icon = Icons.Default.Check,
                                onClick = { controller.acceptFriendRequest(reqUser.id) },
                                containerColor = SegaColors.SegaBlue,
                                height = 34.dp,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
                HorizontalDivider(color = SegaColors.BorderSubtle)
            }

            if (controller.friendsList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Group,
                            contentDescription = null,
                            tint = SegaColors.TextMuted,
                            modifier = Modifier.size(38.dp)
                        )
                        Text(
                            text = "دوستان شما هنوز خالی است.\nمی‌توانید در چت عمومی یا سر میز بازی روی نام بازیکنان بزنید و درخواست دوستی ارسال کنید.",
                            style = SegaTypography.Caption,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 270.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(controller.friendsList) { friend ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(SegaDimens.ShapeMd)
                                .background(SegaColors.SurfacePrimary)
                                .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd)
                                .clickable { controller.openPrivateChat(friend) }
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                SegaAvatar(
                                    displayName = friend.displayName,
                                    avatarColorHex = friend.avatarColor,
                                    photoUrl = friend.photoUrl,
                                    size = 38.dp,
                                    isOnline = friend.online
                                )
                                Column {
                                    Text(friend.displayName, style = SegaTypography.BodyBold)
                                    Text(
                                        text = if (friend.online) "آنلاین • ضربه بزنید برای چت" else "آفلاین • ضربه بزنید برای پیام",
                                        color = if (friend.online) SegaColors.EmeraldSuccess else SegaColors.TextMuted,
                                        fontSize = 10.5.sp
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                SegaIconButton(
                                    icon = Icons.Default.ChatBubbleOutline,
                                    onClick = { controller.openPrivateChat(friend) },
                                    contentDescription = "چت با دوست",
                                    containerColor = SegaColors.SegaBlue,
                                    contentColor = Color.White,
                                    borderColor = SegaColors.SegaBlueLight,
                                    size = 36.dp
                                )
                                SegaIconButton(
                                    icon = Icons.Default.PersonRemove,
                                    onClick = { friendPendingDelete = friend },
                                    contentDescription = "حذف دوست",
                                    containerColor = SegaColors.RubySoft,
                                    contentColor = SegaColors.RubyDanger,
                                    borderColor = SegaColors.RubyDanger.copy(alpha = 0.35f),
                                    size = 36.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Confirmation Dialog Before Removing a Friend
    val targetToDelete = friendPendingDelete
    if (targetToDelete != null) {
        SegaModalDialog(
            title = "حذف از لیست دوستان",
            subtitle = "آیا از حذف «${targetToDelete.displayName}» از لیست دوستان خود مطمئن هستید؟",
            icon = Icons.Default.PersonRemove,
            onDismiss = { friendPendingDelete = null }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SegaOutlinedButton(
                    text = "انصراف",
                    onClick = { friendPendingDelete = null },
                    accentColor = SegaColors.TextSecondary,
                    modifier = Modifier.weight(1f),
                    height = 44.dp
                )
                SegaButton(
                    text = "بله، حذف شود",
                    icon = Icons.Default.Delete,
                    containerColor = SegaColors.RubyDanger,
                    onClick = {
                        val id = targetToDelete.id
                        friendPendingDelete = null
                        controller.removeFriend(id)
                    },
                    modifier = Modifier.weight(1.2f),
                    height = 44.dp
                )
            }
        }
    }
}
