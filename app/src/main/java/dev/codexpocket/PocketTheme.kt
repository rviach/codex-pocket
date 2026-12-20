package dev.codexpocket

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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

@Composable
fun PocketTheme(content: @Composable () -> Unit) {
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
        )
    ) {
        Surface(color = Bg, contentColor = TextPrimary, content = content)
    }
}

val Mono = FontFamily.Monospace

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
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            androidx.compose.material3.IconButton(onClick = onBack) {
                androidx.compose.material3.Icon(
                    painter = androidx.compose.ui.res.painterResource(R.drawable.ic_back),
                    contentDescription = "Back",
                    tint = TextPrimary
                )
            }
        } else {
            Spacer(Modifier.width(8.dp))
        }
        androidx.compose.material3.Text(
            text = title,
            color = TextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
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
