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

val Bg = Color(0xFF0A0C12)
val Surface1 = Color(0xFF121621)
val Surface2 = Color(0xFF1A2030)
val Surface3 = Color(0xFF222A3D)
val Stroke = Color(0xFF2A3348)
val TextPrimary = Color(0xFFF4F7FC)
val TextSecondary = Color(0xFF9AA5BC)
val TextMuted = Color(0xFF6E7A92)
val Accent = Color(0xFF5B8CFF)
val AccentSoft = Color(0xFF1B2A4A)
val Mint = Color(0xFF62E2C5)
val Amber = Color(0xFFFFB454)
val Danger = Color(0xFFFF6B6B)

@Composable
fun PocketTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Color.White,
            background = Bg,
            onBackground = TextPrimary,
            surface = Surface1,
            onSurface = TextPrimary,
            surfaceVariant = Surface2,
            onSurfaceVariant = TextSecondary,
            outline = Stroke,
            secondary = Mint,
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
