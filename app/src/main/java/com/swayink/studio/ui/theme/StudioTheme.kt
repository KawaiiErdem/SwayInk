package com.swayink.studio.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.swayink.studio.core.engine.AdaptiveLayoutClassifier
import com.swayink.studio.core.engine.AppLanguage
import com.swayink.studio.core.engine.StudioLayoutMetrics
import com.swayink.studio.core.engine.StudioThemePreset
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.i18n.stringsFor

data class StudioSemanticColors(
    val success: Color,
    val warning: Color,
    val isDark: Boolean
)

val LocalStudioSemanticColors = staticCompositionLocalOf {
    StudioSemanticColors(
        success = Color(0xFF7AD9A3),
        warning = Color(0xFFF2C172),
        isDark = true
    )
}

val LocalStudioLayout = staticCompositionLocalOf<StudioLayoutMetrics> {
    AdaptiveLayoutClassifier.classify(1280, 800)
}

val TabularLabelStyle: TextStyle
    @Composable
    get() = TextStyle(
        fontFeatureSettings = "tnum",
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

@Composable
fun SwayInkTheme(
    preset: StudioThemePreset = StudioThemePreset.SAKURA,
    darkTheme: Boolean = true,
    language: AppLanguage = AppLanguage.TR,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val layoutMetrics = remember(config.screenWidthDp, config.screenHeightDp) {
        AdaptiveLayoutClassifier.classify(config.screenWidthDp, config.screenHeightDp)
    }
    val scheme = when {
        preset == StudioThemePreset.SISTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        preset == StudioThemePreset.SISTEM -> buildColorScheme(StudioThemePreset.OKYANUS, darkTheme)
        else -> buildColorScheme(preset, darkTheme)
    }

    val semantic = if (darkTheme) {
        StudioSemanticColors(
            success = Color(0xFF7AD9A3),
            warning = Color(0xFFF2C172),
            isDark = true
        )
    } else {
        StudioSemanticColors(
            success = Color(0xFF217A4B),
            warning = Color(0xFF9F6200),
            isDark = false
        )
    }

    CompositionLocalProvider(
        LocalStudioSemanticColors provides semantic,
        LocalStudioLayout provides layoutMetrics,
        LocalStrings provides stringsFor(language)
    ) {
        MaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}

fun buildColorScheme(preset: StudioThemePreset, darkTheme: Boolean): ColorScheme {
    return when (preset) {
        StudioThemePreset.SAKURA -> if (darkTheme) {
            darkColorScheme(
                primary = Color(0xFFFFB0C8),
                onPrimary = Color(0xFF541D32),
                primaryContainer = Color(0xFF703349),
                onPrimaryContainer = Color(0xFFFFD9E2),
                secondary = Color(0xFFE3BDC7),
                onSecondary = Color(0xFF422931),
                secondaryContainer = Color(0xFF5A3F47),
                onSecondaryContainer = Color(0xFFFFD9E2),
                tertiary = Color(0xFFEFBD94),
                onTertiary = Color(0xFF48290C),
                tertiaryContainer = Color(0xFF623F20),
                onTertiaryContainer = Color(0xFFFFDCC1),
                background = Color(0xFF171214),
                onBackground = Color(0xFFECE0E2),
                surface = Color(0xFF171214),
                onSurface = Color(0xFFECE0E2),
                onSurfaceVariant = Color(0xFFD5C2C6),
                surfaceContainerLowest = Color(0xFF110D0F),
                surfaceContainerLow = Color(0xFF1F191C),
                surfaceContainer = Color(0xFF241D20),
                surfaceContainerHigh = Color(0xFF2F282B),
                surfaceContainerHighest = Color(0xFF3A3236),
                outline = Color(0xFF514347),
                error = Color(0xFFFFB4AB),
                onError = Color(0xFF690005)
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF8C4A60),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFFFD9E2),
                onPrimaryContainer = Color(0xFF3A071D),
                secondary = Color(0xFF74565F),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFFFD9E2),
                onSecondaryContainer = Color(0xFF2B151C),
                tertiary = Color(0xFF7C5635),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFFFFDCC1),
                onTertiaryContainer = Color(0xFF2E1500),
                background = Color(0xFFFFF8F8),
                onBackground = Color(0xFF22191C),
                surface = Color(0xFFFFF8F8),
                onSurface = Color(0xFF22191C),
                onSurfaceVariant = Color(0xFF514347),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFFAF0F2),
                surfaceContainer = Color(0xFFF4E9EC),
                surfaceContainerHigh = Color(0xFFEEE3E6),
                surfaceContainerHighest = Color(0xFFE8DCE0),
                outline = Color(0xFF837377),
                error = Color(0xFFBA1A1A),
                onError = Color(0xFFFFFFFF)
            )
        }

        StudioThemePreset.SU_YESILI -> if (darkTheme) {
            darkColorScheme(
                primary = Color(0xFF78D9C8),
                onPrimary = Color(0xFF003730),
                primaryContainer = Color(0xFF005047),
                onPrimaryContainer = Color(0xFF96F5E4),
                secondary = Color(0xFFB1CCC6),
                onSecondary = Color(0xFF1C3530),
                secondaryContainer = Color(0xFF334B47),
                onSecondaryContainer = Color(0xFFCDE8E2),
                tertiary = Color(0xFFADCAE5),
                onTertiary = Color(0xFF153349),
                tertiaryContainer = Color(0xFF2D4960),
                onTertiaryContainer = Color(0xFFCBE6FF),
                background = Color(0xFF0F1513),
                onBackground = Color(0xFFDFE4E1),
                surface = Color(0xFF0F1513),
                onSurface = Color(0xFFDFE4E1),
                onSurfaceVariant = Color(0xFFBEC9C5),
                surfaceContainerLowest = Color(0xFF0A0F0E),
                surfaceContainerLow = Color(0xFF171D1B),
                surfaceContainer = Color(0xFF1B211F),
                surfaceContainerHigh = Color(0xFF252B29),
                surfaceContainerHighest = Color(0xFF303634),
                outline = Color(0xFF3F4946),
                error = Color(0xFFFFB4AB),
                onError = Color(0xFF690005)
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF006A5E),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFF96F5E4),
                onPrimaryContainer = Color(0xFF00201B),
                secondary = Color(0xFF4A635E),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFCDE8E2),
                onSecondaryContainer = Color(0xFF06201B),
                tertiary = Color(0xFF456179),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFFCBE6FF),
                onTertiaryContainer = Color(0xFF001E31),
                background = Color(0xFFF4FBF8),
                onBackground = Color(0xFF171D1B),
                surface = Color(0xFFF4FBF8),
                onSurface = Color(0xFF171D1B),
                onSurfaceVariant = Color(0xFF3F4946),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFEEF5F2),
                surfaceContainer = Color(0xFFE8EFEC),
                surfaceContainerHigh = Color(0xFFE2EAE6),
                surfaceContainerHighest = Color(0xFFDCE4E1),
                outline = Color(0xFF6F7976),
                error = Color(0xFFBA1A1A),
                onError = Color(0xFFFFFFFF)
            )
        }

        StudioThemePreset.ORMAN_YESILI -> if (darkTheme) {
            darkColorScheme(
                primary = Color(0xFF9CD69E),
                onPrimary = Color(0xFF063914),
                primaryContainer = Color(0xFF1F5028),
                onPrimaryContainer = Color(0xFFB7F2B8),
                secondary = Color(0xFFB8CCB5),
                onSecondary = Color(0xFF243424),
                secondaryContainer = Color(0xFF3A4B3A),
                onSecondaryContainer = Color(0xFFD4E8D1),
                tertiary = Color(0xFFA1CED6),
                onTertiary = Color(0xFF00363D),
                tertiaryContainer = Color(0xFF1F4D54),
                onTertiaryContainer = Color(0xFFBDEAF3),
                background = Color(0xFF101510),
                onBackground = Color(0xFFE0E4DD),
                surface = Color(0xFF101510),
                onSurface = Color(0xFFE0E4DD),
                onSurfaceVariant = Color(0xFFC1C9BF),
                surfaceContainerLowest = Color(0xFF0B0F0B),
                surfaceContainerLow = Color(0xFF181D18),
                surfaceContainer = Color(0xFF1C211C),
                surfaceContainerHigh = Color(0xFF262B26),
                surfaceContainerHighest = Color(0xFF313631),
                outline = Color(0xFF424940),
                error = Color(0xFFFFB4AB),
                onError = Color(0xFF690005)
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF37693E),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFB7F2B8),
                onPrimaryContainer = Color(0xFF002107),
                secondary = Color(0xFF516350),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFD4E8D1),
                onSecondaryContainer = Color(0xFF0F1F10),
                tertiary = Color(0xFF39656C),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFFBDEAF3),
                onTertiaryContainer = Color(0xFF001F24),
                background = Color(0xFFF6FBF3),
                onBackground = Color(0xFF181D18),
                surface = Color(0xFFF6FBF3),
                onSurface = Color(0xFF181D18),
                onSurfaceVariant = Color(0xFF424940),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFF0F5ED),
                surfaceContainer = Color(0xFFEBEFE7),
                surfaceContainerHigh = Color(0xFFE5EAE1),
                surfaceContainerHighest = Color(0xFFDFE4DC),
                outline = Color(0xFF727970),
                error = Color(0xFFBA1A1A),
                onError = Color(0xFFFFFFFF)
            )
        }

        StudioThemePreset.OKYANUS -> if (darkTheme) {
            darkColorScheme(
                primary = Color(0xFFA2C9FF),
                onPrimary = Color(0xFF00315B),
                primaryContainer = Color(0xFF1B4876),
                onPrimaryContainer = Color(0xFFD3E4FF),
                secondary = Color(0xFFBBC7DB),
                onSecondary = Color(0xFF253140),
                secondaryContainer = Color(0xFF3C4758),
                onSecondaryContainer = Color(0xFFD7E3F8),
                tertiary = Color(0xFFD7BEE4),
                onTertiary = Color(0xFF3B2948),
                tertiaryContainer = Color(0xFF523F5F),
                onTertiaryContainer = Color(0xFFF3DAFF),
                background = Color(0xFF111418),
                onBackground = Color(0xFFE1E2E9),
                surface = Color(0xFF111418),
                onSurface = Color(0xFFE1E2E9),
                onSurfaceVariant = Color(0xFFC3C6CF),
                surfaceContainerLowest = Color(0xFF0B0E12),
                surfaceContainerLow = Color(0xFF191C21),
                surfaceContainer = Color(0xFF1D2025),
                surfaceContainerHigh = Color(0xFF272A30),
                surfaceContainerHighest = Color(0xFF32353B),
                outline = Color(0xFF43474E),
                error = Color(0xFFFFB4AB),
                onError = Color(0xFF690005)
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF355F90),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFD3E4FF),
                onPrimaryContainer = Color(0xFF001C38),
                secondary = Color(0xFF535F70),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFD7E3F8),
                onSecondaryContainer = Color(0xFF101C2B),
                tertiary = Color(0xFF6B5778),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFFF3DAFF),
                onTertiaryContainer = Color(0xFF251432),
                background = Color(0xFFF8F9FF),
                onBackground = Color(0xFF191C20),
                surface = Color(0xFFF8F9FF),
                onSurface = Color(0xFF191C20),
                onSurfaceVariant = Color(0xFF43474E),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFF2F3FA),
                surfaceContainer = Color(0xFFECEEF4),
                surfaceContainerHigh = Color(0xFFE6E8EE),
                surfaceContainerHighest = Color(0xFFE1E2E9),
                outline = Color(0xFF73777F),
                error = Color(0xFFBA1A1A),
                onError = Color(0xFFFFFFFF)
            )
        }

        StudioThemePreset.LAVANTA -> if (darkTheme) {
            darkColorScheme(
                primary = Color(0xFFCFBDFE),
                onPrimary = Color(0xFF36265D),
                primaryContainer = Color(0xFF4C3D75),
                onPrimaryContainer = Color(0xFFE9DDFF),
                secondary = Color(0xFFCBC2DC),
                onSecondary = Color(0xFF332D41),
                secondaryContainer = Color(0xFF494358),
                onSecondaryContainer = Color(0xFFE7DEF8),
                tertiary = Color(0xFFEFB8C8),
                onTertiary = Color(0xFF4A2532),
                tertiaryContainer = Color(0xFF633B48),
                onTertiaryContainer = Color(0xFFFFD9E3),
                background = Color(0xFF141218),
                onBackground = Color(0xFFE6E1E9),
                surface = Color(0xFF141218),
                onSurface = Color(0xFFE6E1E9),
                onSurfaceVariant = Color(0xFFCAC4D0),
                surfaceContainerLowest = Color(0xFF0F0D13),
                surfaceContainerLow = Color(0xFF1C1B21),
                surfaceContainer = Color(0xFF211F25),
                surfaceContainerHigh = Color(0xFF2B2930),
                surfaceContainerHighest = Color(0xFF36343B),
                outline = Color(0xFF49454E),
                error = Color(0xFFFFB4AB),
                onError = Color(0xFF690005)
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF64558F),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFE9DDFF),
                onPrimaryContainer = Color(0xFF200F47),
                secondary = Color(0xFF625B71),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFE7DEF8),
                onSecondaryContainer = Color(0xFF1E192B),
                tertiary = Color(0xFF7D5260),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFFFFD9E3),
                onTertiaryContainer = Color(0xFF31101D),
                background = Color(0xFFFEF7FF),
                onBackground = Color(0xFF1D1B20),
                surface = Color(0xFFFEF7FF),
                onSurface = Color(0xFF1D1B20),
                onSurfaceVariant = Color(0xFF49454E),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFF7F2FA),
                surfaceContainer = Color(0xFFF2ECF4),
                surfaceContainerHigh = Color(0xFFECE6EE),
                surfaceContainerHighest = Color(0xFFE6E1E9),
                outline = Color(0xFF7A757F),
                error = Color(0xFFBA1A1A),
                onError = Color(0xFFFFFFFF)
            )
        }

        StudioThemePreset.SEFTALI -> if (darkTheme) {
            darkColorScheme(
                primary = Color(0xFFFFB599),
                onPrimary = Color(0xFF571E07),
                primaryContainer = Color(0xFF73351C),
                onPrimaryContainer = Color(0xFFFFDBCE),
                secondary = Color(0xFFE6BDB0),
                onSecondary = Color(0xFF442A21),
                secondaryContainer = Color(0xFF5D4036),
                onSecondaryContainer = Color(0xFFFFDBCE),
                tertiary = Color(0xFFD6C68E),
                onTertiary = Color(0xFF393005),
                tertiaryContainer = Color(0xFF50461A),
                onTertiaryContainer = Color(0xFFF3E2A8),
                background = Color(0xFF1A110E),
                onBackground = Color(0xFFF0DFDA),
                surface = Color(0xFF1A110E),
                onSurface = Color(0xFFF0DFDA),
                onSurfaceVariant = Color(0xFFD8C2BA),
                surfaceContainerLowest = Color(0xFF140C09),
                surfaceContainerLow = Color(0xFF221916),
                surfaceContainer = Color(0xFF271D1A),
                surfaceContainerHigh = Color(0xFF322724),
                surfaceContainerHighest = Color(0xFF3E322E),
                outline = Color(0xFF53433E),
                error = Color(0xFFFFB4AB),
                onError = Color(0xFF690005)
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF904C31),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFFFDBCE),
                onPrimaryContainer = Color(0xFF380D00),
                secondary = Color(0xFF77574C),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFFFDBCE),
                onSecondaryContainer = Color(0xFF2C150D),
                tertiary = Color(0xFF695E2F),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFFF3E2A8),
                onTertiaryContainer = Color(0xFF221B00),
                background = Color(0xFFFFF8F6),
                onBackground = Color(0xFF231916),
                surface = Color(0xFFFFF8F6),
                onSurface = Color(0xFF231916),
                onSurfaceVariant = Color(0xFF53433E),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFFFF1EC),
                surfaceContainer = Color(0xFFFCEAE4),
                surfaceContainerHigh = Color(0xFFF6E4DE),
                surfaceContainerHighest = Color(0xFFF0DFDA),
                outline = Color(0xFF85736C),
                error = Color(0xFFBA1A1A),
                onError = Color(0xFFFFFFFF)
            )
        }

        StudioThemePreset.KOMUR, StudioThemePreset.SISTEM -> if (darkTheme) {
            darkColorScheme(
                primary = Color(0xFFE0DDD9),
                onPrimary = Color(0xFF1F1E1D),
                primaryContainer = Color(0xFF3B3937),
                onPrimaryContainer = Color(0xFFF3F1EC),
                secondary = Color(0xFFC8C5C0),
                onSecondary = Color(0xFF2E2D2B),
                secondaryContainer = Color(0xFF454341),
                onSecondaryContainer = Color(0xFFE5E2DC),
                tertiary = Color(0xFFE0B88A),
                onTertiary = Color(0xFF3F2910),
                tertiaryContainer = Color(0xFF573E23),
                onTertiaryContainer = Color(0xFFFFDDBA),
                background = Color(0xFF121214),
                onBackground = Color(0xFFE6E4E0),
                surface = Color(0xFF121214),
                onSurface = Color(0xFFE6E4E0),
                onSurfaceVariant = Color(0xFFBDBAB4),
                surfaceContainerLowest = Color(0xFF0C0C0E),
                surfaceContainerLow = Color(0xFF1A1A1D),
                surfaceContainer = Color(0xFF202024),
                surfaceContainerHigh = Color(0xFF2A2A2F),
                surfaceContainerHighest = Color(0xFF35353B),
                outline = Color(0xFF48484F),
                error = Color(0xFFFFB4AB),
                onError = Color(0xFF690005)
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF4E4C4A),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFE5E2DC),
                onPrimaryContainer = Color(0xFF1B1A19),
                secondary = Color(0xFF605E5B),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFE6E4E0),
                onSecondaryContainer = Color(0xFF1D1C1A),
                tertiary = Color(0xFF7A5934),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFFFFDDBA),
                onTertiaryContainer = Color(0xFF2B1700),
                background = Color(0xFFFBF9F6),
                onBackground = Color(0xFF1C1C1B),
                surface = Color(0xFFFBF9F6),
                onSurface = Color(0xFF1C1C1B),
                onSurfaceVariant = Color(0xFF484644),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFF4F2EE),
                surfaceContainer = Color(0xFFEEECE7),
                surfaceContainerHigh = Color(0xFFE8E6E1),
                surfaceContainerHighest = Color(0xFFE2E0DA),
                outline = Color(0xFF797774),
                error = Color(0xFFBA1A1A),
                onError = Color(0xFFFFFFFF)
            )
        }
    }
}

@Composable
fun StudioSurfaceButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    accent: Color? = null,
    height: Dp = 38.dp,
    contentPaddingHorizontal: Dp = 12.dp,
    icon: ImageVector? = null,
    label: String? = null
) {
    val cs = MaterialTheme.colorScheme
    val bgColor = when {
        !enabled -> cs.surfaceContainerHigh.copy(alpha = 0.42f)
        selected && accent != null -> accent.copy(alpha = 0.24f)
        selected -> cs.primaryContainer
        else -> cs.surfaceContainerHigh
    }
    val fgColor = when {
        !enabled -> cs.onSurfaceVariant.copy(alpha = 0.42f)
        selected && accent != null -> accent
        selected -> cs.onPrimaryContainer
        else -> cs.onSurfaceVariant
    }

    Surface(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = bgColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = contentPaddingHorizontal),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = fgColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (!label.isNullOrEmpty()) {
                Text(
                    text = label,
                    color = fgColor,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun StudioSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    accent: Color? = null
) {
    val cs = MaterialTheme.colorScheme
    val trackColor = accent ?: cs.primary
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = cs.onSurfaceVariant,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = valueText,
                style = TabularLabelStyle.copy(color = cs.onSurface, fontWeight = FontWeight.SemiBold)
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = trackColor,
                activeTrackColor = trackColor,
                inactiveTrackColor = cs.surfaceContainerHighest
            ),
            modifier = Modifier.height(28.dp)
        )
    }
}

@Composable
fun StudioSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp
        )
        if (trailing != null) trailing()
    }
}

@Composable
fun StudioHairlineDivider(modifier: Modifier = Modifier) {
    Spacer(modifier = modifier.height(2.dp))
}

@Composable
fun StudioBadge(
    text: String,
    color: Color? = null,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val bg = color?.copy(alpha = 0.18f) ?: cs.tertiaryContainer
    val fg = color ?: cs.onTertiaryContainer
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
fun ThemePickerDialog(
    currentPreset: StudioThemePreset,
    darkTheme: Boolean,
    onSelectTheme: (StudioThemePreset, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .heightIn(max = (layout.heightDp * 0.92f).dp)
                .padding(if (layout.isPhone) 12.dp else 20.dp),
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .padding(if (layout.isPhone) 16.dp else 22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = s.studioThemeTitle,
                            color = cs.onSurface,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = s.studioThemeSubtitle,
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, s.close, tint = cs.onSurfaceVariant)
                    }
                }

                // Dark / Light mode toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(cs.surfaceContainer)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val modes = listOf(true to s.darkMode, false to s.lightMode)
                    modes.forEach { (isDark, label) ->
                        val sel = darkTheme == isDark
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (sel) cs.primaryContainer else Color.Transparent)
                                .clickable { onSelectTheme(currentPreset, isDark) }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isDark) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                                contentDescription = label,
                                tint = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = label,
                                color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                fontSize = 13.sp,
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                    }
                }

                // 2-column theme grid
                val rows = StudioThemePreset.entries.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { preset ->
                                val selected = preset == currentPreset
                                val previewScheme = buildColorScheme(preset, darkTheme)
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { onSelectTheme(preset, darkTheme) },
                                    shape = RoundedCornerShape(18.dp),
                                    color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        // 3-tone swatch pill
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(previewScheme.primary)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .size(14.dp)
                                                    .clip(CircleShape)
                                                    .background(previewScheme.tertiary)
                                            )
                                        }
                                        Text(
                                            text = s.themeName(preset),
                                            color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                            fontSize = 13.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Outlined.Check,
                                                contentDescription = null,
                                                tint = cs.onPrimaryContainer,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LanguagePickerDialog(
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 380.dp)
                .heightIn(max = (layout.heightDp * 0.92f).dp)
                .padding(if (layout.isPhone) 12.dp else 20.dp),
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .padding(if (layout.isPhone) 16.dp else 22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = s.languageTitle,
                            color = cs.onSurface,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = s.languageSubtitle,
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, s.close, tint = cs.onSurfaceVariant)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        val selected = lang == currentLanguage
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onSelectLanguage(lang)
                                    onDismiss()
                                },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = lang.nativeName,
                                    color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = cs.onPrimaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
