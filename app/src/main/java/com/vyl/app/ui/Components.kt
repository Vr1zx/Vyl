package com.vyl.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vyl.app.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** The Vyl mark: a gradient speech bubble with a bold V and voice dots. */
@Composable
fun VylLogoMark(modifier: Modifier = Modifier, size: Dp = 48.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val bubbleTop = h * 0.08f
        val bubbleLeft = w * 0.06f
        val bubbleW = w * 0.88f
        val bubbleH = h * 0.66f
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(VylColors.Teal, VylColors.DeepTeal, VylColors.Violet),
                start = Offset(0f, 0f),
                end = Offset(w, h),
            ),
            topLeft = Offset(bubbleLeft, bubbleTop),
            size = Size(bubbleW, bubbleH),
            cornerRadius = CornerRadius(w * 0.24f, w * 0.24f),
        )
        // Bubble tail
        val tail = Path().apply {
            moveTo(w * 0.26f, bubbleTop + bubbleH - 2f)
            lineTo(w * 0.20f, h * 0.96f)
            lineTo(w * 0.44f, bubbleTop + bubbleH - 2f)
            close()
        }
        drawPath(tail, brush = Brush.linearGradient(listOf(VylColors.DeepTeal, VylColors.Violet)))
        // V inside the bubble
        val v = Path().apply {
            moveTo(w * 0.27f, h * 0.28f)
            lineTo(w * 0.50f, h * 0.56f)
            lineTo(w * 0.73f, h * 0.28f)
        }
        drawPath(
            path = v,
            color = Color.White,
            style = Stroke(width = w * 0.10f, cap = StrokeCap.Round),
        )
        // Voice dots row at the bottom right of the mark
        listOf(0.58f, 0.70f, 0.82f).forEach { x ->
            drawCircle(Color.White, radius = w * 0.035f, center = Offset(w * x, h * 0.88f))
        }
    }
}

/** Expanding radar rings used while scanning and during calls. */
@Composable
fun PulsingRings(
    modifier: Modifier = Modifier,
    diameter: Dp = 180.dp,
    color: Color = VylColors.Teal,
) {
    val transition = rememberInfiniteTransition(label = "rings")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ringPhase",
    )
    Canvas(modifier = modifier.size(diameter)) {
        val center = Offset(size.width / 2, size.height / 2)
        listOf(0f, 0.33f, 0.66f).forEach { offset ->
            val p = (phase + offset) % 1f
            drawCircle(
                color = color.copy(alpha = (1f - p) * 0.55f),
                radius = size.minDimension / 2 * (0.35f + 0.62f * p),
                center = center,
                style = Stroke(width = 2.5f),
            )
        }
    }
}

fun initialsOf(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return "V"
    return if (parts.size == 1) {
        parts[0].take(1).uppercase(Locale.getDefault())
    } else {
        (parts[0].take(1) + parts[1].take(1)).uppercase(Locale.getDefault())
    }
}

@Composable
fun Avatar(
    name: String,
    seed: String,
    size: Dp = 52.dp,
    online: Boolean? = null,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(size)
                .background(VylColors.avatarBrushFor(seed), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initialsOf(name),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.36f).sp,
            )
        }
        if (online != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.30f)
                    .background(
                        color = if (online) Color(0xFF22C55E) else Color(0xFF9AA3AB),
                        shape = CircleShape,
                    )
                    .padding(1.dp),
            )
        }
    }
}

@Composable
fun SoftChip(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// --------------------------------------------------------------- time utils

private fun dayStart(ts: Long): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = ts
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
}

fun isSameDay(a: Long, b: Long): Boolean = dayStart(a) == dayStart(b)

fun isYesterday(ts: Long, now: Long = System.currentTimeMillis()): Boolean {
    val cal = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, -1) }
    return isSameDay(ts, cal.timeInMillis)
}

fun formatClock(ts: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(ts)

@Composable
fun formatListTime(ts: Long): String {
    val now = System.currentTimeMillis()
    return when {
        isSameDay(ts, now) -> formatClock(ts)
        isYesterday(ts, now) -> androidx.compose.ui.res.stringResource(R.string.yesterday)
        else -> SimpleDateFormat("dd MMM", Locale.getDefault()).format(ts)
    }
}

@Composable
fun formatDayLabel(ts: Long): String {
    val now = System.currentTimeMillis()
    return when {
        isSameDay(ts, now) -> androidx.compose.ui.res.stringResource(R.string.today)
        isYesterday(ts, now) -> androidx.compose.ui.res.stringResource(R.string.yesterday)
        else -> SimpleDateFormat("EEEE, dd MMM yyyy", Locale.getDefault()).format(ts)
    }
}

fun formatDuration(millis: Long): String {
    val totalSeconds = (millis / 1000).toInt()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return if (minutes >= 60) {
        String.format(Locale.US, "%d:%02d:%02d", minutes / 60, minutes % 60, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
