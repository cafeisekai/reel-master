package com.kerneldroid.karchiver.text.theme

import android.app.Activity
import android.os.Build
import androidx.core.graphics.drawable.toDrawable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.kerneldroid.karchiver.text.api.TextAppearanceState
import com.kerneldroid.karchiver.text.api.TextThemeMode
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.rememberDynamicColorScheme

private val DefaultSeedColor = Color(0xFF6750A4)

val LocalTextAppearance = staticCompositionLocalOf { TextAppearanceState() }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private object InstantTextMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}

val KArchiverTextTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = 0.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = 0.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = 0.2.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.15.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.25.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val KArchiverTextShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
    largeIncreased = RoundedCornerShape(20.dp),
    extraLargeIncreased = RoundedCornerShape(32.dp),
    extraExtraLarge = RoundedCornerShape(48.dp)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val EqualTextShapes = Shapes(
    extraSmall = RoundedCornerShape(16.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(16.dp),
    largeIncreased = RoundedCornerShape(16.dp),
    extraLargeIncreased = RoundedCornerShape(16.dp),
    extraExtraLarge = RoundedCornerShape(16.dp)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun KArchiverTextTheme(
    appearance: TextAppearanceState,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val darkTheme = when (appearance.themeMode) {
        TextThemeMode.LIGHT -> false
        TextThemeMode.DARK, TextThemeMode.OLED -> true
        TextThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val amoled = appearance.themeMode == TextThemeMode.OLED
    val seedColor = appearance.seedColor?.let { raw ->
        if ((raw ushr 32) != 0L) Color(raw.toULong()) else Color(raw)
    }
    val useSystemDynamic = appearance.dynamicColor && seedColor == null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val colorScheme = if (useSystemDynamic) {
        val base = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (amoled) base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color.Black,
            surfaceContainer = Color(0xFF0B0B0B),
            surfaceContainerHigh = Color(0xFF121212),
            surfaceContainerHighest = Color(0xFF1A1A1A)
        ) else base
    } else {
        rememberDynamicColorScheme(
            seedColor = seedColor ?: DefaultSeedColor,
            isDark = darkTheme,
            isAmoled = amoled,
            style = PaletteStyle.TonalSpot,
            specVersion = ColorSpec.SpecVersion.SPEC_2025,
            contrastLevel = 0.0
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        val surfaceArgb = colorScheme.surface.toArgb()
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.setBackgroundDrawable(surfaceArgb.toDrawable())
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalTextAppearance provides appearance) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = if (appearance.microAnimations) MotionScheme.expressive() else InstantTextMotionScheme,
            typography = KArchiverTextTypography,
            shapes = if (appearance.equalShapes) EqualTextShapes else KArchiverTextShapes,
            content = content
        )
    }
}
