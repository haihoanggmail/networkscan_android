package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

object HachihiColors {
    val Bg = Color(0xFF0F172A)
    val Deep = Color(0xFF0B1120)
    val Panel = Color(0xFF1E293B)
    val PanelHover = Color(0xFF283549)
    val Card = Color(0xFF1E293B)
    val InputBg = Color(0xFF0F172A)
    val Border = Color(0xFF334155)
    val BorderLight = Color(0xFF475569)

    val TextMain = Color(0xFFF1F5F9)
    val TextSub = Color(0xFFCBD5E1)
    val TextMuted = Color(0xFF94A3B8)

    val Accent = Color(0xFF38BDF8)
    val Primary = Color(0xFF2563EB)
    val Success = Color(0xFF22C55E)
    val Warning = Color(0xFFFBBF24)
    val Danger = Color(0xFFEF4444)
    val Purple = Color(0xFFA855F7)
}

val DisplayFont = FontFamily(Font(R.font.space_grotesk, FontWeight.Bold))
val BodyFont = FontFamily(Font(R.font.inter, FontWeight.Normal))
val MonoFont = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Medium))

private val HachihiDarkScheme = darkColorScheme(
    primary = HachihiColors.Accent,
    onPrimary = HachihiColors.Deep,
    primaryContainer = HachihiColors.Primary,
    onPrimaryContainer = Color.White,
    secondary = HachihiColors.Success,
    onSecondary = HachihiColors.Deep,
    secondaryContainer = Color(0xFF14532D),
    onSecondaryContainer = Color(0xFFBBF7D0),
    tertiary = HachihiColors.Purple,
    background = HachihiColors.Bg,
    onBackground = HachihiColors.TextMain,
    surface = HachihiColors.Panel,
    onSurface = HachihiColors.TextMain,
    surfaceVariant = HachihiColors.PanelHover,
    onSurfaceVariant = HachihiColors.TextSub,
    outline = HachihiColors.Border,
    outlineVariant = HachihiColors.BorderLight,
    error = HachihiColors.Danger,
    onError = Color.White
)

private val HachihiTypography = Typography(
    headlineLarge = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
    headlineMedium = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelSmall = TextStyle(fontFamily = MonoFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)
)

private val HachihiShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp)
)

@Composable
fun HachihiTheme(content: @Composable () -> Unit) {
    androidx.compose.material3.MaterialTheme(
        colorScheme = HachihiDarkScheme,
        typography = HachihiTypography,
        shapes = HachihiShapes,
        content = content
    )
}
