package com.gplroute.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Couleurs de l'appli : vert GPL, accent orange (moins cher / plein conseillé), bleu itinéraire. */
object Brand {
    val Green = Color(0xFF138A4A)
    val GreenDark = Color(0xFF0B5E31)
    val Orange = Color(0xFFF08A00)
    val Blue = Color(0xFF1976D2)
    val OpenGreen = Color(0xFF1E8E3E)
}

private val Light = lightColorScheme(
    primary = Brand.Green,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC9F0D6),
    onPrimaryContainer = Color(0xFF00210E),
    secondary = Brand.Orange,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE2BF),
    onSecondaryContainer = Color(0xFF2B1700),
    tertiary = Brand.Blue,
    background = Color(0xFFF3F6F4),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE6ECE8),
    onSurfaceVariant = Color(0xFF4A5650),
    outline = Color(0xFFB8C4BD),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF6FDB98),
    onPrimary = Color(0xFF00391B),
    primaryContainer = Color(0xFF0B5E31),
    onPrimaryContainer = Color(0xFFC9F0D6),
    secondary = Color(0xFFFFB866),
    onSecondary = Color(0xFF462A00),
    secondaryContainer = Color(0xFF6A4000),
    onSecondaryContainer = Color(0xFFFFE2BF),
    tertiary = Color(0xFF90CAF9),
    background = Color(0xFF0F1512),
    surface = Color(0xFF18201B),
    surfaceVariant = Color(0xFF26302A),
    onSurfaceVariant = Color(0xFFBCC9C1),
    outline = Color(0xFF4F5B54),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val AppTypography = Typography().let { t ->
    t.copy(
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 21.sp),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        shapes = AppShapes,
        typography = AppTypography,
    ) {
        // Couleur de texte par défaut lisible sur le fond, en clair comme en sombre.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            content = content,
        )
    }
}
