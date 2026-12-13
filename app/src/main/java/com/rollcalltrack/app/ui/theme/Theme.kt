package com.rollcalltrack.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.rollcalltrack.app.R

object Civic {
    val Stone = Color(0xFFF7F6F2)
    val Card = Color(0xFFFFFFFF)
    val Line = Color(0xFFE6E2D8)
    val Navy = Color(0xFF152238)
    val NavySoft = Color(0xFFE7EDF6)
    val Muted = Color(0xFF6F6B64)
    val Faint = Color(0xFF8A867E)
    val Crimson = Color(0xFF9E1B32)
    val RejectedBg = Color(0xFFFBECEE)
    val ConfirmedBg = Color(0xFFE7F5EC)
    val ConfirmedFg = Color(0xFF1B7A43)
    val PassedBg = Color(0xFFE8EEF8)
    val AgreedBg = Color(0xFFE7F3EF)
    val AgreedFg = Color(0xFF0F6B56)
    val Gold = Color(0xFFC6A15B)
    val Live = Color(0xFF2FBF71)
    val Idle = Color(0xFFC8C3B8)
    val PayPill = Color(0xFFF4F2EC)
    val FailedBg = Color(0xFFFBECEE)
}

private val SourceSerif = FontFamily(
    Font(R.font.source_serif_4_semibold, FontWeight.SemiBold),
)

val SerifTitle = TextStyle(
    fontFamily = SourceSerif,
    fontWeight = FontWeight.SemiBold,
    fontSize = 17.sp,
    lineHeight = 22.sp,
    color = Civic.Navy,
)

val HeaderTitle = TextStyle(
    fontFamily = SourceSerif,
    fontWeight = FontWeight.SemiBold,
    fontSize = 20.sp,
    color = Color.White,
)

private val Colors = lightColorScheme(
    primary = Civic.Navy,
    onPrimary = Color.White,
    background = Civic.Stone,
    surface = Civic.Card,
    onBackground = Civic.Navy,
    onSurface = Civic.Navy,
)

@Composable
fun RollCallTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
