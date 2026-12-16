package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.theme.AvatarGradients
import com.example.ui.theme.LiquidEmerald
import com.example.ui.theme.LiquidRose
import com.example.ui.theme.LocalGlassTokens

enum class LiquidButtonStyle {
    PRIMARY, GLASS, DESTRUCTIVE, EMERALD
}

/**
 * Ambient atmospheric canvas that breathes slowly behind translucent glass layers,
 * giving liquid glass surfaces subtle luminous refraction without visual clutter.
 */
@Composable
fun AmbientGlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val glass = LocalGlassTokens.current
    val bgColor = MaterialTheme.colorScheme.background
    val transition = rememberInfiniteTransition(label = "ambient_backdrop")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ambient_drift"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glass.ambientOrbPrimary, Color.Transparent),
                    center = Offset(w * (0.18f + drift * 0.14f), h * (0.12f + drift * 0.06f)),
                    radius = w * 0.85f
                ),
                center = Offset(w * (0.18f + drift * 0.14f), h * (0.12f + drift * 0.06f)),
                radius = w * 0.85f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glass.ambientOrbSecondary, Color.Transparent),
                    center = Offset(w * (0.85f - drift * 0.12f), h * (0.82f - drift * 0.08f)),
                    radius = w * 0.9f
                ),
                center = Offset(w * (0.85f - drift * 0.12f), h * (0.82f - drift * 0.08f)),
                radius = w * 0.9f
            )
        }
        content()
    }
}

/**
 * Frosted glass container with specular top-left rim lighting and subtle depth.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    elevated: Boolean = false,
    accented: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val glass = LocalGlassTokens.current
    val baseFill = when {
        accented -> glass.accentTint
        elevated -> glass.surfaceFillElevated
        else -> glass.surfaceFill
    }
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            if (accented) glass.accentBorder else glass.borderTop,
            glass.borderBottom,
            if (accented) glass.accentBorder.copy(alpha = 0.35f) else glass.borderTop.copy(alpha = 0.2f)
        )
    )
    val specularBrush = Brush.verticalGradient(
        colors = listOf(
            glass.specularSheen.copy(alpha = if (glass.isDark) 0.18f else 0.55f),
            Color.Transparent
        )
    )

    Box(
        modifier = modifier
            .clip(shape)
            .background(baseFill)
            .background(specularBrush)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Signature tactile Liquid Glass Button with spring press physics,
 * translucent specular refraction, hairline glass rim, and ripple feedback.
 */
@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: LiquidButtonStyle = LiquidButtonStyle.PRIMARY,
    enabled: Boolean = true,
    loading: Boolean = false,
    shape: Shape = RoundedCornerShape(22.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 22.dp, vertical = 14.dp),
    content: @Composable RowScope.() -> Unit
) {
    val glass = LocalGlassTokens.current
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !loading) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "liquid_btn_scale"
    )
    val sheenAlpha by animateFloatAsState(
        targetValue = if (pressed) 0.42f else 0.24f,
        animationSpec = tween(180),
        label = "liquid_btn_sheen"
    )

    val (fillBrush, borderBrush, contentColor) = when (style) {
        LiquidButtonStyle.PRIMARY -> Triple(
            Brush.linearGradient(
                colors = if (glass.isDark) {
                    listOf(
                        colorScheme.primary.copy(alpha = 0.38f),
                        Color(0xFF2563EB).copy(alpha = 0.32f)
                    )
                } else {
                    listOf(
                        colorScheme.primary.copy(alpha = 0.90f),
                        Color(0xFF2563EB).copy(alpha = 0.86f)
                    )
                }
            ),
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (glass.isDark) 0.65f else 0.85f),
                    colorScheme.primary.copy(alpha = 0.55f),
                    Color.White.copy(alpha = 0.22f)
                )
            ),
            Color.White
        )
        LiquidButtonStyle.GLASS -> Triple(
            Brush.linearGradient(
                colors = listOf(glass.surfaceFillElevated, glass.surfaceFill)
            ),
            Brush.linearGradient(
                colors = listOf(glass.borderTop, glass.borderBottom)
            ),
            colorScheme.onSurface
        )
        LiquidButtonStyle.DESTRUCTIVE -> Triple(
            Brush.linearGradient(
                colors = listOf(
                    LiquidRose.copy(alpha = if (glass.isDark) 0.32f else 0.88f),
                    Color(0xFFBE123C).copy(alpha = if (glass.isDark) 0.24f else 0.86f)
                )
            ),
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.55f),
                    LiquidRose.copy(alpha = 0.5f)
                )
            ),
            Color.White
        )
        LiquidButtonStyle.EMERALD -> Triple(
            Brush.linearGradient(
                colors = listOf(
                    LiquidEmerald.copy(alpha = if (glass.isDark) 0.36f else 0.92f),
                    Color(0xFF059669).copy(alpha = if (glass.isDark) 0.28f else 0.90f)
                )
            ),
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.6f),
                    LiquidEmerald.copy(alpha = 0.55f)
                )
            ),
            Color.White
        )
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.48f
            }
            .clip(shape)
            .background(fillBrush)
            .drawBehind {
                // Top liquid specular capsule highlight
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = sheenAlpha),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height * 0.58f
                    ),
                    cornerRadius = CornerRadius(22.dp.toPx(), 22.dp.toPx())
                )
            }
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = Color.White.copy(alpha = 0.28f)),
                enabled = enabled && !loading,
                role = Role.Button,
                onClick = onClick
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = contentColor,
                    strokeWidth = 2.dp
                )
            } else {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    content = content
                )
            }
        }
    }
}

/**
 * Circular Liquid Glass Orb Icon Button (enforces 48.dp accessible target).
 */
@Composable
fun LiquidGlassIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    style: LiquidButtonStyle = LiquidButtonStyle.GLASS,
    size: Dp = 48.dp,
    iconSize: Dp = 22.dp,
    enabled: Boolean = true
) {
    val glass = LocalGlassTokens.current
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.90f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "glass_icon_scale"
    )

    val (bg, border, tint) = when (style) {
        LiquidButtonStyle.PRIMARY -> Triple(
            if (glass.isDark) colorScheme.primary.copy(alpha = 0.32f) else colorScheme.primary,
            Color.White.copy(alpha = 0.55f),
            Color.White
        )
        LiquidButtonStyle.GLASS -> Triple(
            glass.surfaceFillElevated,
            glass.borderTop,
            colorScheme.onSurface
        )
        LiquidButtonStyle.DESTRUCTIVE -> Triple(
            if (glass.isDark) LiquidRose.copy(alpha = 0.34f) else LiquidRose,
            Color.White.copy(alpha = 0.55f),
            Color.White
        )
        LiquidButtonStyle.EMERALD -> Triple(
            if (glass.isDark) LiquidEmerald.copy(alpha = 0.34f) else Color(0xFF059669),
            Color.White.copy(alpha = 0.55f),
            Color.White
        )
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(CircleShape)
            .background(bg)
            .drawBehind {
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                        startY = 0f,
                        endY = this.size.height * 0.55f
                    )
                )
            }
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(border, glass.borderBottom)),
                shape = CircleShape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = Color.White.copy(alpha = 0.3f)),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Floating Liquid Glass Pill Bottom Navigation Bar with spring-animated active pill
 * and mandatory navigationBarsPadding() so it never overlaps gesture/system nav bars.
 */
data class NavDestinationItem(
    val id: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val badgeCount: Int = 0
)

@Composable
fun LiquidGlassBottomDock(
    items: List<NavDestinationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(32.dp),
            elevated = true,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) {
                            if (glass.isDark) colorScheme.primary.copy(alpha = 0.24f)
                            else colorScheme.primary.copy(alpha = 0.14f)
                        } else Color.Transparent,
                        animationSpec = tween(220),
                        label = "dock_pill_color"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) colorScheme.primary else colorScheme.onSurfaceVariant,
                        animationSpec = tween(220),
                        label = "dock_content_color"
                    )
                    val horizontalPad by animateDpAsState(
                        targetValue = if (selected) 16.dp else 10.dp,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                        label = "dock_pad"
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("nav_${item.id}")
                            .clip(RoundedCornerShape(24.dp))
                            .background(pillColor)
                            .then(
                                if (selected) {
                                    Modifier.border(
                                        width = 0.8.dp,
                                        color = colorScheme.primary.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(24.dp)
                                    )
                                } else Modifier
                            )
                            .clickable(
                                role = Role.Tab,
                                onClick = { onSelect(index) }
                            )
                            .padding(horizontal = horizontalPad, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box {
                                Icon(
                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = item.label,
                                    tint = contentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                                if (item.badgeCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(LiquidRose)
                                    )
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = contentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Minimalist gradient avatar with optional photo URL and pulsing emerald online dot.
 */
@Composable
fun PostmanAvatar(
    name: String,
    colorIndex: Long,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    photoUrl: String? = null,
    online: Boolean = false,
    isGroup: Boolean = false
) {
    val pair = AvatarGradients[(colorIndex.toInt().coerceAtLeast(0)) % AvatarGradients.size]
    val initials = remember(name) {
        name.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "P" }
    }

    val decodedBitmap = remember(photoUrl) {
        if (!photoUrl.isNullOrBlank() && photoUrl.startsWith("data:image")) {
            val commaIdx = photoUrl.indexOf(',')
            if (commaIdx > 0 && commaIdx < photoUrl.length - 1) {
                try {
                    val bytes = Base64.decode(photoUrl.substring(commaIdx + 1), Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                } catch (_: Exception) {
                    null
                }
            } else null
        } else null
    }

    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(pair.first, pair.second)))
                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (!isGroup && decodedBitmap != null) {
                Image(
                    bitmap = decodedBitmap,
                    contentDescription = "$name avatar",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (!photoUrl.isNullOrBlank() && !photoUrl.startsWith("data:image") && !isGroup) {
                AsyncImage(
                    model = photoUrl,
                    contentDescription = "$name avatar",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = (size.value * 0.34f).sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White
                )
            }
        }
        if (online) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size.value * 0.28f).dp.coerceAtLeast(11.dp))
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(LiquidEmerald)
            )
        }
    }
}

/**
 * Compact liquid glass chip/pill for filters, privacy badges, and quick reactions.
 */
@Composable
fun LiquidGlassPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val glass = LocalGlassTokens.current
    val colorScheme = MaterialTheme.colorScheme
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            if (glass.isDark) colorScheme.primary.copy(alpha = 0.28f) else colorScheme.primary
        } else glass.surfaceFill,
        animationSpec = tween(200),
        label = "pill_bg"
    )
    val txtColor by animateColorAsState(
        targetValue = if (selected) {
            if (glass.isDark) Color.White else Color.White
        } else colorScheme.onSurfaceVariant,
        animationSpec = tween(200),
        label = "pill_txt"
    )

    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (selected) colorScheme.primary.copy(alpha = 0.6f) else glass.borderTop.copy(alpha = 0.45f),
                shape = RoundedCornerShape(50)
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = txtColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = txtColor,
            maxLines = 1
        )
    }
}
