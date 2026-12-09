package com.aura.mirror.phone.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import com.aura.mirror.phone.R

object MirrorColors {
    val VoidBlack = Color(0xFF060506)
    val Obsidian = Color(0xFF0D0B0D)
    val GlassSurface = Color(0xFF151114)
    val ElevatedSurface = Color(0xFF1E171B)

    val GoldChampagne = Color(0xFFE5B95C)
    val GoldBright = Color(0xFFF3D48A)
    val GoldDeep = Color(0xFFFF4D2E)
    val GoldHairline = Color(0x45FF4D2E)
    val GoldGlow = Color(0x28FF4D2E)

    val InkPrimary = Color(0xFFF8F4EE)
    val InkSecondary = Color(0xFFB8AFA8)
    val InkMuted = Color(0xFF7D7470)

    val Emerald = Color(0xFF2ECC8F)
    val Crimson = Color(0xFFFF4D2E)
}

val JakartaFontFamily = FontFamily(
    Font(R.font.jakarta_regular, FontWeight.Normal),
    Font(R.font.jakarta_semibold, FontWeight.SemiBold),
    Font(R.font.jakarta_bold, FontWeight.Bold)
)

private val MirrorDarkScheme = darkColorScheme(
    primary = MirrorColors.GoldChampagne,
    onPrimary = Color(0xFF0A0A0D),
    secondary = MirrorColors.GoldBright,
    background = MirrorColors.VoidBlack,
    onBackground = MirrorColors.InkPrimary,
    surface = MirrorColors.GlassSurface,
    onSurface = MirrorColors.InkPrimary,
    surfaceVariant = MirrorColors.ElevatedSurface,
    onSurfaceVariant = MirrorColors.InkSecondary,
    error = MirrorColors.Crimson
)

private val MirrorTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = JakartaFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        color = MirrorColors.InkPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = JakartaFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        color = MirrorColors.InkPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = JakartaFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        color = MirrorColors.InkSecondary
    ),
    labelMedium = TextStyle(
        fontFamily = JakartaFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        color = MirrorColors.InkPrimary
    )
)

@Composable
fun MirrorPhoneTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MirrorDarkScheme,
        typography = MirrorTypography,
        content = content
    )
}

@Composable
fun ObsidianCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = if (highlighted) MirrorColors.ElevatedSurface else MirrorColors.GlassSurface,
        border = BorderStroke(
            width = if (highlighted) 1.2.dp else 1.dp,
            color = if (highlighted) MirrorColors.GoldChampagne.copy(alpha = 0.55f) else MirrorColors.GoldHairline
        )
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.03f),
                            Color.Transparent
                        )
                    )
                )
                .padding(padding),
            content = content
        )
    }
}

@Composable
fun Modifier.springPressScale(
    enabled: Boolean = true,
    targetScale: Float = 0.96f,
    onClick: () -> Unit
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) targetScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pressScale"
    )
    return this
        .scale(scale)
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}
