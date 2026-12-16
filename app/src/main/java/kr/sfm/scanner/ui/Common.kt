package kr.sfm.scanner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.sfm.scanner.domain.EpmaCode

object C {
    val ink = Color(0xFF111418)
    val panel = Color(0xFF1B1F24)
    val ctrl = Color(0xFF262B31)
    val line = Color(0xFF2C3238)
    val muted = Color(0xFFAEB5BE)
    val muted2 = Color(0xFF8A929C)
    val ground = Color(0xFFEEF0F2)
    val white = Color.White
    val text2 = Color(0xFF5B6470)
    val border = Color(0xFFD5D9DE)
    val blue = Color(0xFF1F5EFF)
    val blueSoft = Color(0xFFEAF0FF)
    val green = Color(0xFF12A150)
    val greenText = Color(0xFF0E7A3C)
    val greenSoft = Color(0xFFE7F6EE)
    val red = Color(0xFFD92D3A)
    val redBright = Color(0xFFFF5C66)
    val redPanel = Color(0xFF3A1418)
    val redSoft = Color(0xFFFDECEE)
    val amber = Color(0xFFE8A600)
    val amberText = Color(0xFF8A5A00)
    val amberSoft = Color(0xFFFFF4D6)
    val yellow = Color(0xFFF5C518)
}

val Mono = FontFamily.Monospace

@Composable
fun SfmTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(primary = C.blue, background = C.ink, surface = C.panel),
        content = content,
    )
}

/** FM · F2M · 7C006 · A13 · 42 */
@Composable
fun CodeSegments(code: String, size: TextUnit = 24.sp, dark: Boolean = true, highlightIndex: Int? = null) {
    val segs = EpmaCode.segments(code)
    val base = if (dark) Color.White else C.ink
    val dot = if (dark) Color(0xFF5B6470) else Color(0xFF9AA1AA)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        segs.forEachIndexed { i, s ->
            if (i > 0) Text("·", color = dot, fontSize = size * 0.6f)
            val bad = !s.ok
            Text(
                s.text,
                color = when { bad -> C.redBright; i == highlightIndex -> C.blue; else -> base },
                fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = size,
                modifier = if (bad) Modifier.background(C.red.copy(alpha = 0.18f), RoundedCornerShape(6.dp)).padding(horizontal = 4.dp) else Modifier,
            )
        }
    }
}

@Composable
fun BigButton(
    text: String,
    modifier: Modifier = Modifier,
    bg: Color = C.ink,
    fg: Color = Color.White,
    icon: ImageVector? = null,
    height: Dp = 56.dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .height(height)
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) bg else bg.copy(alpha = 0.4f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun RowScope.ToolButton(icon: ImageVector, label: String, on: Boolean = false, dark: Boolean = true, onClick: () -> Unit) {
    val bg = if (on) C.yellow else if (dark) C.ctrl else C.ground
    val fg = if (on || !dark) C.ink else Color.White
    Column(
        Modifier
            .weight(1f)
            .height(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, label, tint = fg, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Chip(text: String, bg: Color, fg: Color) {
    Text(
        text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.background(bg, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
fun LightHeader(title: String, sub: String? = null, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = C.ink) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = C.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            if (sub != null) Text(sub, color = C.text2, fontSize = 12.sp)
        }
        trailing()
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, borderColor: Color? = null, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .then(if (borderColor != null) Modifier.border(2.dp, borderColor, RoundedCornerShape(16.dp)) else Modifier)
            .padding(14.dp),
    ) { content() }
}
