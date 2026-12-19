package com.shahsara.segaclub

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val assetImageBitmapCache = mutableMapOf<String, ImageBitmap?>()

@Composable
fun rememberAssetImageBitmap(assetPath: String): ImageBitmap? {
    val context = LocalContext.current
    return remember(assetPath) {
        if (assetPath.isBlank()) return@remember null
        if (assetImageBitmapCache.containsKey(assetPath)) {
            return@remember assetImageBitmapCache[assetPath]
        }
        val bmp = try {
            context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        } catch (_: Exception) {
            null
        }
        assetImageBitmapCache[assetPath] = bmp
        bmp
    }
}

@Composable
fun rememberResolvedPhotoBitmap(photoUrl: String): ImageBitmap? {
    val context = LocalContext.current
    return remember(photoUrl) {
        val raw = photoUrl.trim()
        if (raw.isBlank()) return@remember null
        if (assetImageBitmapCache.containsKey(raw)) {
            return@remember assetImageBitmapCache[raw]
        }
        val decoded: ImageBitmap? = try {
            when {
                raw.startsWith("data:image") -> {
                    val commaIndex = raw.indexOf(',')
                    if (commaIndex > 0) {
                        val b64 = raw.substring(commaIndex + 1)
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    } else null
                }
                else -> {
                    val fileName = raw.substringAfterLast('/')
                    val assetPath = when {
                        raw.startsWith("avatars/") || raw.startsWith("game_icons/") -> raw
                        raw.startsWith("asset://") -> raw.removePrefix("asset://")
                        SHAHSARA_AVATARS.contains(fileName) -> "avatars/$fileName"
                        else -> "avatars/$fileName"
                    }
                    context.assets.open(assetPath).use { stream ->
                        BitmapFactory.decodeStream(stream)?.asImageBitmap()
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
        if (!raw.startsWith("data:image")) {
            assetImageBitmapCache[raw] = decoded
        }
        decoded
    }
}

@Composable
fun ShahsaraAssetImage(
    assetPath: String,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val bitmap = rememberAssetImageBitmap(assetPath)
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale
        )
    } else {
        Box(modifier = modifier.background(SegaColors.SurfaceInteractive))
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 1. SEMANTIC COLOR PALETTE (Dynamic Dark & Light Theme Support)
// ─────────────────────────────────────────────────────────────────────────────
object SegaColors {
    var isDark by mutableStateOf(true)

    private fun tone(night: Long, day: Long) = Color(if (isDark) night else day)

    val BackgroundDeep get() = tone(0xFF171425, 0xFFF4F7F1)
    val BackgroundElevated get() = tone(0xFF201C32, 0xFFDFEDE6)
    val SurfacePrimary get() = tone(0xFF242034, 0xFFFFFFFA)
    val SurfaceElevated get() = tone(0xFF302A42, 0xFFEFF6F0)
    val SurfaceInteractive get() = tone(0xFF40334F, 0xFFD3EAE4)
    val SurfaceGlass get() = tone(0xF3282339, 0xF9F4FAF4)

    val SegaBlue get() = tone(0xFF70438C, 0xFF125D5B)
    val SegaBlueLight get() = tone(0xFFB88CDA, 0xFF1B746E)
    val SegaBlueGlow get() = tone(0xFFE4B9FF, 0xFF135C58)
    val SegaCyan get() = tone(0xFF80DED8, 0xFF245D83)
    val GenesisGold get() = tone(0xFFFFC884, 0xFF84571D)
    val GenesisGoldSoft get() = GenesisGold.copy(alpha = .16f)
    val EmeraldSuccess get() = tone(0xFF85D5B0, 0xFF20623F)
    val EmeraldDark = Color(0xFF27694F)
    val EmeraldSoft get() = EmeraldSuccess.copy(alpha = .15f)
    val PurpleAccent get() = SegaBlueGlow
    val RubyDanger get() = tone(0xFFDF6674, 0xFFAC3048)
    val RubySoft get() = RubyDanger.copy(alpha = .15f)
    val BorderSubtle get() = tone(0xFF484053, 0xFFC2D3C8)
    val BorderStrong get() = tone(0xFF726077, 0xFF79968B)
    val BorderActive get() = SegaBlueLight
    val TextPrimary get() = tone(0xFFFFF4E1, 0xFF182F32)
    val TextSecondary get() = tone(0xFFE1D1DE, 0xFF415C59)
    val TextMuted get() = tone(0xFFBDAEBE, 0xFF506961)
    val HeroGradient get() = Brush.linearGradient(listOf(tone(0xFF352448, 0xFF174749), tone(0xFF73477D, 0xFF206D68)))
    val EmeraldGradient = Brush.linearGradient(listOf(Color(0xFF14403B), Color(0xFF30725F)))
    val CanvasGradient get() = Brush.verticalGradient(listOf(BackgroundElevated, BackgroundDeep))

}

// ─────────────────────────────────────────────────────────────────────────────
// 2. TYPOGRAPHY TOKENS (Reactive to Dark/Light Theme)
// ─────────────────────────────────────────────────────────────────────────────
object SegaTypography {
    val HeroBrand: TextStyle
        get() = TextStyle(
            fontSize = 19.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.6.sp,
            color = Color.White
        )
    val Headline: TextStyle
        get() = TextStyle(
            fontSize = 17.sp,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = 24.sp,
            color = SegaColors.TextPrimary
        )
    val Title: TextStyle
        get() = TextStyle(
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 20.sp,
            color = SegaColors.TextPrimary
        )
    val Subtitle: TextStyle
        get() = TextStyle(
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 17.sp,
            color = SegaColors.TextSecondary
        )
    val Body: TextStyle
        get() = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.Normal,
            lineHeight = 19.sp,
            color = SegaColors.TextPrimary
        )
    val BodyBold: TextStyle
        get() = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 19.sp,
            color = SegaColors.TextPrimary
        )
    val Caption: TextStyle
        get() = TextStyle(
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 15.sp,
            color = SegaColors.TextSecondary
        )
    val Micro: TextStyle
        get() = TextStyle(
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 13.sp,
            color = SegaColors.TextSecondary
        )
}

// ─────────────────────────────────────────────────────────────────────────────
// 3. SPACING & SHAPE TOKENS (4dp Grid)
// ─────────────────────────────────────────────────────────────────────────────
object SegaDimens {
    val xxs = 4.dp
    val xs = 6.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp

    val ShapeSm = RoundedCornerShape(11.dp)
    val ShapeMd = RoundedCornerShape(16.dp)
    val ShapeLg = RoundedCornerShape(21.dp)
    val ShapeXl = RoundedCornerShape(28.dp)
    val ShapePill = RoundedCornerShape(50)
}

// ─────────────────────────────────────────────────────────────────────────────
// 4. REUSABLE DESIGN SYSTEM COMPONENTS
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Elevated surface card with subtle 1dp specular border and optional click feedback.
 */
@Composable
fun SegaSurfaceCard(
    modifier: Modifier = Modifier,
    containerColor: Color = SegaColors.SurfacePrimary,
    borderColor: Color = SegaColors.BorderSubtle,
    borderWidth: Dp = 1.dp,
    shape: Shape = SegaDimens.ShapeLg,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(SegaDimens.md),
    content: @Composable ColumnScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && onClick != null) 0.98f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "cardScale"
    )

    Surface(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                } else Modifier
            ),
        color = containerColor,
        shape = shape,
        border = if (focused) BorderStroke(2.dp, SegaColors.SegaBlueGlow) else BorderStroke(borderWidth, borderColor)
    ) {
        Column(
            modifier = Modifier.background(panelLight()).padding(contentPadding),
            content = content
        )
    }
}

internal fun arcadeInk(fill: Color): Color =
    if (fill.luminance() > .179f) Color(0xFF171425) else Color.White

private fun panelLight() = Brush.verticalGradient(
    0f to Color.White.copy(alpha = if (SegaColors.isDark) .085f else .65f),
    .35f to Color.Transparent, 1f to Color.Black.copy(alpha = .045f)
)

// A fixed hit box surrounds the moving cap. Its rim, lip and face share the same outline.
@Composable
internal fun Modifier.arcadeKey(
    fill: Color, rim: Color, shape: Shape = SegaDimens.ShapeMd,
    enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit
): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val travel by animateFloatAsState(if (down && enabled) 1f else 0f,
        tween(if (down) 55 else 115), label = "keyTravel")
    val face = if (enabled) fill else SegaColors.SurfaceInteractive
    val edge = if (enabled) rim else SegaColors.BorderSubtle
    val focusColor = SegaColors.SegaCyan
    val lift = if (enabled) 3.dp else 1.dp
    return this.clip(shape)
        .clickable(interactionSource = source, indication = null, enabled = enabled,
            role = role, onClick = onClick)
        .drawWithCache {
            val depth = minOf(lift.toPx(), size.height / 6f)
            val shell = shape.createOutline(size, layoutDirection, this)
            val cap = shape.createOutline(size.copy(height = size.height - depth), layoutDirection, this)
            val dark = lerp(face, Color.Black, .45f)
            val enamel = Brush.verticalGradient(
                0f to lerp(face, Color.White, .27f), .18f to lerp(face, Color.White, .095f),
                .52f to face, 1f to lerp(face, Color.Black, .15f))
            val bevel = Brush.verticalGradient(
                0f to lerp(edge, Color.White, .58f), .4f to edge,
                1f to lerp(edge, Color.Black, .25f))
            onDrawBehind {
                drawOutline(shell, dark)
                translate(top = depth * travel) {
                    drawOutline(cap, enamel)
                    drawOutline(cap, bevel, style = Stroke(1.7.dp.toPx()))
                }
                if (focused && !down) drawOutline(shell, focusColor, style = Stroke(4.dp.toPx()))
            }
        }
        .padding(top = lift * travel, bottom = lift * (1f - travel))
}

@Composable
internal fun Modifier.arcadeTab(active: Boolean, select: () -> Unit): Modifier =
    semantics { selected = active }.arcadeKey(
        if (active) SegaColors.SegaBlue else SegaColors.SurfaceElevated,
        if (active) SegaColors.SegaBlueLight else SegaColors.BorderSubtle,
        SegaDimens.ShapeSm, role = Role.Tab, onClick = select
    )

@Composable
fun SegaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    containerColor: Color = SegaColors.SegaBlue,
    contentColor: Color = arcadeInk(containerColor),
    enabled: Boolean = true,
    isLoading: Boolean = false,
    height: Dp = 46.dp,
    shape: Shape = SegaDimens.ShapeMd,
    fontSize: androidx.compose.ui.unit.TextUnit = 13.sp
) {
    val active = enabled && !isLoading
    val ink = if (active) contentColor else SegaColors.TextMuted
    Row(modifier.heightIn(min = height)
        .arcadeKey(containerColor, lerp(containerColor, contentColor, .34f), shape, active, onClick = onClick)
        .padding(horizontal = if (height <= 40.dp) 7.dp else 11.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (isLoading) CircularProgressIndicator(color = ink, strokeWidth = 2.dp, modifier = Modifier.size(19.dp))
        else {
            if (icon != null) {
                Icon(icon, null, tint = ink, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(text, color = ink, fontSize = fontSize, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun SegaOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accentColor: Color = SegaColors.SegaBlueGlow,
    enabled: Boolean = true,
    height: Dp = 40.dp,
    fontSize: androidx.compose.ui.unit.TextUnit = 12.sp
) {
    SegaButton(text, onClick, modifier, icon, lerp(SegaColors.SurfacePrimary, accentColor, .075f),
        accentColor, enabled, height = height, fontSize = fontSize)
}

@Composable
fun SegaIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    containerColor: Color = SegaColors.SurfaceElevated,
    contentColor: Color = SegaColors.TextPrimary,
    borderColor: Color = SegaColors.BorderSubtle,
    size: Dp = 38.dp,
    enabled: Boolean = true
) {
    Box(modifier.size(size).arcadeKey(containerColor, borderColor, RoundedCornerShape(36), enabled, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription, tint = if (enabled) contentColor else SegaColors.TextMuted,
            modifier = Modifier.size(size * .52f))
    }
}

/**
 * User Avatar with outer ring, Shahsara avatar / uploaded photo support, and optional live status dot.
 */
@Composable
fun SegaAvatar(
    displayName: String,
    avatarColorHex: String,
    modifier: Modifier = Modifier,
    photoUrl: String = "",
    size: Dp = 42.dp,
    isOnline: Boolean? = null,
    inRoom: Boolean = false,
    ringColor: Color = SegaColors.BorderStrong
) {
    val baseColor = remember(avatarColorHex) { parseHexColor(avatarColorHex, SegaColors.SegaBlue) }
    val photoBitmap = rememberResolvedPhotoBitmap(photoUrl)

    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(baseColor, baseColor.copy(alpha = 0.72f))
                    )
                )
                .border(1.5.dp, ringColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (photoBitmap != null) {
                Image(
                    bitmap = photoBitmap,
                    contentDescription = displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            } else {
                Text(
                    text = (displayName.trim().take(1).ifEmpty { "S" }).uppercase(),
                    color = Color.White,
                    fontWeight = FontWeight.Black,
                    fontSize = (size.value * 0.42f).sp
                )
            }
        }

        if (isOnline != null) {
            val dotColor = when {
                inRoom -> SegaColors.GenesisGold
                isOnline -> SegaColors.EmeraldSuccess
                else -> SegaColors.TextMuted
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size.value * 0.28f).coerceAtLeast(9f).dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(1.5.dp, SegaColors.SurfacePrimary, CircleShape)
            )
        }
    }
}

/**
 * Status Pill / Chip with optional pulsing dot or leading vector icon.
 */
@Composable
fun SegaStatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    showDot: Boolean = false
) {
    Row(
        modifier = modifier
            .clip(SegaDimens.ShapePill)
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), SegaDimens.ShapePill)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (showDot) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(12.dp)
            )
        }
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * Unified TextField styled for dark gaming surfaces with leading icon.
 */
@Composable
fun SegaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
    onSend: (() -> Unit)? = null
) {
    OutlinedTextField(
        keyboardOptions = if (onSend != null) KeyboardOptions(imeAction = ImeAction.Send) else KeyboardOptions.Default,
        keyboardActions = KeyboardActions(onSend = { onSend?.invoke() }),
        value = value,
        onValueChange = onValueChange,
        placeholder = {
            Text(
                text = placeholder,
                color = SegaColors.TextMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = if (leadingIcon != null) {
            {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = SegaColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else null,
        visualTransformation = visualTransformation,
        singleLine = singleLine,
        textStyle = SegaTypography.Body,
        shape = SegaDimens.ShapeMd,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = SegaColors.SurfacePrimary,
            unfocusedContainerColor = SegaColors.BackgroundDeep,
            focusedBorderColor = SegaColors.SegaBlueLight,
            unfocusedBorderColor = SegaColors.BorderSubtle,
            focusedTextColor = SegaColors.TextPrimary,
            unfocusedTextColor = SegaColors.TextPrimary,
            cursorColor = SegaColors.SegaBlueLight
        ),
        modifier = modifier
    )
}

/**
 * Setting row with leading vector icon, label, optional subtitle, and M3 Switch.
 */
@Composable
fun SegaSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector,
    iconTint: Color = SegaColors.SegaBlueGlow
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SegaDimens.ShapeMd)
            .background(SegaColors.SurfacePrimary)
            .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(SegaDimens.ShapeSm)
                    .background(iconTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = title,
                style = SegaTypography.BodyBold,
                fontSize = 12.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = SegaColors.SegaBlue,
                uncheckedThumbColor = SegaColors.TextSecondary,
                uncheckedTrackColor = SegaColors.SurfaceInteractive
            )
        )
    }
}

/**
 * Unified Dialog Modal Card with header, close icon button, and RTL support.
 */
@Composable
fun SegaModalDialog(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(0.94f)
                    .shadow(24.dp, SegaDimens.ShapeXl),
                shape = SegaDimens.ShapeXl,
                color = SegaColors.SurfaceElevated,
                border = BorderStroke(1.5.dp, SegaColors.BorderStrong)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(panelLight())
                        .verticalScroll(rememberScrollState())
                        .padding(SegaDimens.lg),
                    verticalArrangement = Arrangement.spacedBy(SegaDimens.md)
                ) {
                    // Modal Header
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
                            if (icon != null) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(SegaDimens.ShapeSm)
                                        .background(SegaColors.SegaBlue.copy(alpha = 0.18f))
                                        .border(1.dp, SegaColors.SegaBlueLight.copy(alpha = 0.4f), SegaDimens.ShapeSm),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = SegaColors.SegaBlueGlow,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column {
                                Text(text = title, style = SegaTypography.Headline, fontSize = 15.sp)
                                if (!subtitle.isNullOrBlank()) {
                                    Text(text = subtitle, style = SegaTypography.Caption)
                                }
                            }
                        }
                        SegaIconButton(
                            icon = Icons.Default.Close,
                            onClick = onDismiss,
                            contentDescription = "بستن",
                            size = 32.dp,
                            containerColor = SegaColors.SurfacePrimary
                        )
                    }

                    HorizontalDivider(color = SegaColors.BorderSubtle)

                    content()
                }
            }
        }
    }
}

/**
 * Beautiful In-App Popup Notification Banner (Replaces default Android Toast across the entire app).
 */
@Composable
fun SegaPopupNotification(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = androidx.compose.animation.slideInVertically(initialOffsetY = { -it }) +
            androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.slideOutVertically(targetOffsetY = { -it }) +
            androidx.compose.animation.fadeOut(),
        modifier = modifier
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .widthIn(max = 440.dp)
                    .shadow(20.dp, SegaDimens.ShapeLg)
                    .clickable { onDismiss() },
                shape = SegaDimens.ShapeLg,
                color = SegaColors.SurfaceElevated,
                border = BorderStroke(1.5.dp, SegaColors.SegaBlueLight)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(SegaColors.SegaBlue.copy(alpha = 0.2f))
                            .border(1.dp, SegaColors.SegaBlueLight, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✨",
                            fontSize = 15.sp
                        )
                    }
                    Text(
                        text = message ?: "",
                        style = SegaTypography.BodyBold,
                        color = SegaColors.TextPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    SegaIconButton(
                        icon = Icons.Default.Close,
                        onClick = onDismiss,
                        size = 28.dp,
                        containerColor = SegaColors.SurfacePrimary
                    )
                }
            }
        }
    }
}
