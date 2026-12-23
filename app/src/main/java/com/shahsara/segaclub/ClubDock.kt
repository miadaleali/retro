package com.shahsara.segaclub

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

// Start is the right edge in the club's RTL layout.
internal enum class ClubTab(val title: String, val icon: ImageVector) {
    Games("بازی‌ها", Icons.Rounded.SportsEsports),
    Friends("دوستان", Icons.Rounded.People),
    Home("خانه", Icons.Rounded.Home),
    Settings("تنظیمات", Icons.Rounded.Settings),
    Profile("پروفایل", Icons.Rounded.Person)
}

@Composable
internal fun ClubDock(selected: ClubTab, pending: Boolean, select: (ClubTab) -> Unit) {
    val position by animateFloatAsState(
        selected.ordinal.toFloat(), spring(dampingRatio = .76f, stiffness = 330f), label = "club bubble"
    )
    val tabs = ClubTab.entries
    val accent = if (SegaColors.isDark) Color(0xFF9953C8) else Color(0xFF15897D)
    BoxWithConstraints(Modifier.fillMaxWidth().height(86.dp).selectableGroup()) {
        val slot = maxWidth / tabs.size
        val diameter = minOf(56.dp, slot - 2.dp)
        Box(Modifier.fillMaxWidth().height(72.dp).align(Alignment.BottomCenter)
            .background(SegaColors.SurfacePrimary, RoundedCornerShape(32.dp)))
        // A single spring drives the moving highlight, including rapid changes of direction.
        val stretch = abs(position - selected.ordinal).coerceAtMost(1f)
        Box(Modifier.offset(x = slot * (position + .5f) - diameter / 2, y = 3.dp)
            .size(diameter).graphicsLayer {
                scaleX = 1f + .18f * stretch
                scaleY = 1f - .12f * stretch
            }
            .shadow(7.dp, CircleShape, ambientColor = accent, spotColor = accent)
            .background(Brush.verticalGradient(listOf(accent, SegaColors.SegaBlue)), CircleShape)
            .border(1.dp, Color.White.copy(alpha = .32f), CircleShape))
        Row(Modifier.fillMaxSize()) {
            tabs.forEach { tab ->
                val active = tab == selected
                val focus = (1f - abs(position - tab.ordinal)).coerceIn(0f, 1f)
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(28.dp))
                    .selectable(active, role = Role.Tab, onClick = { select(tab) }),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(62.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.offset(y = 9.dp * (1f - focus)).size(38.dp)
                            .background(SegaColors.SurfaceElevated.copy(alpha = 1f - focus), CircleShape),
                            contentAlignment = Alignment.Center) {
                            Icon(tab.icon, null, Modifier.size(23.dp).graphicsLayer {
                                scaleX = 1f + .28f * focus
                                scaleY = scaleX
                            }, tint = if (focus > .5f) Color.White else SegaColors.TextSecondary)
                            if (pending && tab == ClubTab.Friends) {
                                Box(Modifier.align(Alignment.TopEnd).size(10.dp)
                                    .background(SegaColors.RubyDanger, CircleShape))
                            }
                        }
                    }
                    Text(tab.title, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 1,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) SegaColors.SegaBlueGlow else SegaColors.TextSecondary)
                }
            }
        }
    }
}
