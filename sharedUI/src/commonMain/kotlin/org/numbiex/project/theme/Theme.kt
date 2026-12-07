package org.numbiex.project.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object NumbiexColors {
    val Paper = Color(0xFFF6F4EE)
    val Surface = Color(0xFFFFFFFF)
    val Well = Color(0xFFEDE9DF)
    val Ink = Color(0xFF181D20)
    val Muted = Color(0xFF5E676E)
    val Teal = Color(0xFF0D6E6B)
    val Blue = Color(0xFF2A57B8)
    val Alert = Color(0xFFC85A17)
    val Fault = Color(0xFFB9382C)
    val Border = Color(0xFFE2DDD2)
    val TealWash = Color(0xFFDCEBE7)
    val BlueWash = Color(0xFFE2E9F7)
    val AlertWash = Color(0xFFF5E5D8)
    val FaultWash = Color(0xFFF4E1DC)
    val Forest = Color(0xFF1E6B52)
    val ForestWash = Color(0xFFE1ECE3)
    val Ochre = Color(0xFFB86B1A)
    val ArcadeCream = Color(0xFFF0E8D8)
    val ArcadeLeaf = Color(0xFF79A77F)
    val ArcadeSky = Color(0xFFA7D7D1)
    val ArcadeRed = Color(0xFFB9382C)
    val White = Color(0xFFFFFFFF)
}

object NumbiexTypography {
    val Micro = 10.sp
    val Caption = 11.sp
    val Label = 12.sp
    val BodySmall = 13.sp
    val Body = 14.sp
    val BodyLarge = 16.sp
    val TitleSmall = 17.sp
    val Title = 18.sp
    val TitleLarge = 20.sp
    val HeadlineSmall = 22.sp
    val Headline = 25.sp
    val HeadlineLarge = 28.sp
    val Display = 34.sp
    val Tabular = TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")

    val material =
        Typography(
            headlineMedium =
                TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    letterSpacing = (-.3).sp,
                ),
            titleMedium =
                TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                ),
            bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 21.sp),
            labelMedium =
                TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                ),
        )
}

object NumbiexShapes {
    val Card = RoundedCornerShape(16.dp)
    val Control = RoundedCornerShape(10.dp)
    val Well = RoundedCornerShape(12.dp)
}

@Composable
fun NumbiexTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme =
            lightColorScheme(
                primary = NumbiexColors.Teal,
                onPrimary = NumbiexColors.White,
                secondary = NumbiexColors.Blue,
                onSecondary = NumbiexColors.White,
                tertiary = NumbiexColors.Alert,
                background = NumbiexColors.Paper,
                onBackground = NumbiexColors.Ink,
                surface = NumbiexColors.Surface,
                onSurface = NumbiexColors.Ink,
                surfaceVariant = NumbiexColors.Well,
                onSurfaceVariant = NumbiexColors.Muted,
                outline = NumbiexColors.Border,
                error = NumbiexColors.Fault,
            ),
        typography = NumbiexTypography.material,
        content = content,
    )
}
