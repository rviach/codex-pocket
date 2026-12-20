package dev.codexpocket

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF161616)
val Surface1 = Color(0xFF1C1C1C)
val Surface2 = Color(0xFF2E2E2E)
val Surface3 = Color(0xFF3A3A3A)
val UserBubbleColor = Color(0xFF2E2E2E)
val Stroke = Color(0xFF2D2D2D)
val TextPrimary = Color(0xFFEDEDED)
val TextSecondary = Color(0xFFAEAEAE)
val TextMuted = Color(0xFF8A8A8A)
val Accent = Color(0xFFDBDBDB)
val AccentSoft = Color(0xFF2E2E2E)
val Link = Color(0xFFA2BCFF)
val Mint = Color(0xFF96E3A6)
val Amber = Color(0xFFF5C77E)
val Danger = Color(0xFFF17471)

val InterFont = FontFamily(Font(R.font.inter))
val Mono = FontFamily(
    Font(R.font.openmono_regular, weight = FontWeight.Normal),
    Font(R.font.openmono_bold, weight = FontWeight.Bold)
)

@Composable
fun PocketTheme(content: @Composable () -> Unit) {
    val base = Typography()
    val typography = Typography(
        displayLarge = base.displayLarge.copy(fontFamily = InterFont),
        displayMedium = base.displayMedium.copy(fontFamily = InterFont),
        displaySmall = base.displaySmall.copy(fontFamily = InterFont),
        headlineLarge = base.headlineLarge.copy(fontFamily = InterFont),
        headlineMedium = base.headlineMedium.copy(fontFamily = InterFont),
        headlineSmall = base.headlineSmall.copy(fontFamily = InterFont),
        titleLarge = base.titleLarge.copy(fontFamily = InterFont),
        titleMedium = base.titleMedium.copy(fontFamily = InterFont),
        titleSmall = base.titleSmall.copy(fontFamily = InterFont),
        bodyLarge = base.bodyLarge.copy(fontFamily = InterFont),
        bodyMedium = base.bodyMedium.copy(fontFamily = InterFont),
        bodySmall = base.bodySmall.copy(fontFamily = InterFont),
        labelLarge = base.labelLarge.copy(fontFamily = InterFont),
        labelMedium = base.labelMedium.copy(fontFamily = InterFont),
        labelSmall = base.labelSmall.copy(fontFamily = InterFont)
    )
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Bg,
            background = Bg,
            onBackground = TextPrimary,
            surface = Surface1,
            onSurface = TextPrimary,
            surfaceVariant = Surface2,
            onSurfaceVariant = TextSecondary,
            outline = Stroke,
            secondary = Link,
            error = Danger
        ),
        typography = typography
    ) {
        CompositionLocalProvider(LocalTextStyle provides TextStyle(fontFamily = InterFont, color = TextPrimary)) {
            Surface(color = Bg, contentColor = TextPrimary, content = content)
        }
    }
}

@Composable
fun Pill(
    text: String,
    background: Color = Surface2,
    foreground: Color = TextSecondary,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        androidx.compose.material3.Text(
            text = text,
            color = foreground,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    androidx.compose.material3.Text(
        text = text.uppercase(),
        color = TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = modifier.padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
fun DividerLine(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Stroke.copy(alpha = .6f)))
}

@Composable
fun ScreenHeader(
    title: String,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Box(modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp)) {
        if (onBack != null) {
            androidx.compose.material3.IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                androidx.compose.material3.Icon(
                    painter = androidx.compose.ui.res.painterResource(R.drawable.ic_arrow_back_clean),
                    contentDescription = "Back",
                    tint = TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        androidx.compose.material3.Text(
            text = title,
            color = TextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 56.dp)
        )
        if (trailing != null) {
            Box(Modifier.align(Alignment.CenterEnd)) { trailing() }
        }
    }
}

@Composable
fun RoundedPanel(
    modifier: Modifier = Modifier,
    color: Color = Surface1,
    border: Boolean = true,
    corner: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(color)
            .then(if (border) Modifier.border(1.dp, Stroke.copy(alpha = .7f), RoundedCornerShape(corner)) else Modifier)
            .padding(14.dp),
        content = content
    )
}
