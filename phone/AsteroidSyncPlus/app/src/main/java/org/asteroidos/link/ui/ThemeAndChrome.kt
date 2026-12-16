package org.asteroidos.link.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object LinkColors {
    val BgObsidian = Color(0xFF09080A)
    val CardSurface = Color(0xFF151315)
    val CardBorder = Color(0x14FFFFFF)
    val AccentIndigo = Color(0xFFEA580C) // Primary warm Solar Ember orange
    val AccentSoft = Color(0xFFFB923C)   // Warm amber-orange icon & highlight
    val AccentText = Color(0xFFFDBA74)   // Soft peach-amber text tint
    val Emerald = Color(0xFF34D399)
    val DangerBg = Color(0x1FEF4444)
    val DangerBorder = Color(0x4DEF4444)
    val DangerText = Color(0xFFF87171)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0x99FFFFFF)
    val TextMuted = Color(0x66FFFFFF)

    val EmberGradient = Brush.horizontalGradient(
        colors = listOf(Color(0xFFF59E0B), Color(0xFFEA580C), Color(0xFFDC2626))
    )
}

/** Smoky obsidian-glass card surface: translucent gradient + delicate top-edge glass sheen (no hard white wireframe). */
fun Modifier.smokyGlass(shape: Shape = RoundedCornerShape(18.dp)): Modifier = this
    .clip(shape)
    .background(
        Brush.verticalGradient(
            colors = listOf(
                Color(0xC9252022),
                Color(0xBA120F11)
            )
        )
    )
    .border(
        width = 1.dp,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color(0x28FFD7B4),
                Color(0x09FFFFFF),
                Color(0x04000000)
            )
        ),
        shape = shape
    )

@Composable
fun ObsidianSilkBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(LinkColors.BgObsidian)

        // Warm Solar Ember ambient glow behind hero watch
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0x56EA580C),
                    Color(0x299A3412),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.5f, size.height * 0.28f),
                radius = size.width * 0.85f
            )
        )

        // Subtle diagonal warm amber light beam
        val ray = Path().apply {
            moveTo(-size.width * 0.12f, size.height * 0.36f)
            lineTo(size.width * 1.08f, size.height * 0.14f)
            lineTo(size.width * 1.08f, size.height * 0.34f)
            lineTo(-size.width * 0.12f, size.height * 0.55f)
            close()
        }
        drawPath(
            path = ray,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0x38DC2626),
                    Color(0x2DF59E0B),
                    Color.Transparent
                ),
                start = Offset(0f, size.height * 0.2f),
                end = Offset(size.width, size.height * 0.52f)
            )
        )

        // Delicate sweeping crimson -> amber orbital arc
        val orbitBrush = Brush.linearGradient(
            colors = listOf(
                Color(0xB8EF4444),
                Color(0xDDF59E0B),
                Color.Transparent
            ),
            start = Offset(0f, size.height * 0.22f),
            end = Offset(size.width, size.height * 0.48f)
        )
        val arc1 = Path().apply {
            moveTo(-size.width * 0.06f, size.height * 0.46f)
            cubicTo(
                size.width * 0.18f, size.height * 0.18f,
                size.width * 0.82f, size.height * 0.18f,
                size.width * 1.06f, size.height * 0.45f
            )
        }
        drawPath(arc1, brush = orbitBrush, style = Stroke(width = 1.6.dp.toPx()), alpha = 0.58f)

        val arc2 = Path().apply {
            moveTo(-size.width * 0.03f, size.height * 0.51f)
            cubicTo(
                size.width * 0.26f, size.height * 0.28f,
                size.width * 0.78f, size.height * 0.28f,
                size.width * 1.04f, size.height * 0.49f
            )
        }
        drawPath(arc2, brush = orbitBrush, style = Stroke(width = 1.dp.toPx()), alpha = 0.28f)
    }
}

@Composable
fun AsteroidLogoImage(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap = remember {
        runCatching {
            context.assets.open("logo.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "AsteroidSync+",
            modifier = modifier,
            contentScale = ContentScale.Fit
        )
    }
}

@Composable
fun AsteroidBrandWordmark(fontSize: TextUnit = 16.sp) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold)) {
                append("AsteroidSync")
            }
            withStyle(SpanStyle(color = LinkColors.AccentSoft, fontWeight = FontWeight.Bold)) {
                append("+")
            }
        },
        fontSize = fontSize
    )
}

@Composable
fun WatchAssetImage(modelSlug: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap = remember(modelSlug) {
        val candidates = listOf("watches/$modelSlug.png", "watches/skipjack.png")
        candidates.firstNotNullOfOrNull { path ->
            runCatching {
                context.assets.open(path).use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
            }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = modelSlug,
            modifier = modifier,
            contentScale = ContentScale.Fit
        )
    }
}

@Composable
fun BatteryVectorBadge(level: Int, modifier: Modifier = Modifier) {
    val pct = level.coerceIn(0, 100)
    val label = if (level in 0..100) "$pct%" else "--%"
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Canvas(modifier = Modifier.size(width = 24.dp, height = 14.dp)) {
            val bodyW = size.width - 3.dp.toPx()
            val strokePx = 1.5.dp.toPx()
            drawRoundRect(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                size = Size(bodyW - strokePx, size.height - strokePx),
                cornerRadius = CornerRadius(3.dp.toPx()),
                style = Stroke(width = strokePx)
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset(bodyW + 0.8.dp.toPx(), size.height * 0.28f),
                size = Size(2.dp.toPx(), size.height * 0.44f),
                cornerRadius = CornerRadius(1.dp.toPx())
            )
            if (level in 1..100) {
                val pad = 2.5.dp.toPx()
                val fillW = ((bodyW - pad * 2f) * (pct / 100f)).coerceAtLeast(1.5.dp.toPx())
                drawRoundRect(
                    color = if (pct <= 15) LinkColors.DangerText else Color.White.copy(alpha = 0.9f),
                    topLeft = Offset(pad, pad),
                    size = Size(fillW, size.height - pad * 2f),
                    cornerRadius = CornerRadius(1.2.dp.toPx())
                )
            }
        }
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun ScreenTopBar(
    title: String,
    onBack: () -> Unit,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = LucideIcons.ChevronLeft,
                contentDescription = "Back",
                tint = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = title,
            color = LinkColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        Box(
            modifier = Modifier.size(36.dp),
            contentAlignment = Alignment.Center
        ) {
            if (trailing != null) trailing()
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        color = Color.White.copy(alpha = 0.84f),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp)
    )
}

@Composable
fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .smokyGlass(RoundedCornerShape(18.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = LinkColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = LinkColors.TextSecondary, fontSize = 11.sp, lineHeight = 14.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = LinkColors.AccentIndigo,
                uncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.14f),
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

@Composable
fun ActionRow(
    title: String,
    subtitle: String,
    icon: ImageVector? = null,
    subtitleColor: Color = LinkColors.TextSecondary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .smokyGlass(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = LinkColors.AccentSoft,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column {
                Text(title, color = LinkColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(subtitle, color = subtitleColor, fontSize = 11.sp)
            }
        }
        Icon(
            imageVector = LucideIcons.ChevronRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.35f),
            modifier = Modifier.size(18.dp)
        )
    }
}
