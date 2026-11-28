package com.househunt.cleaner.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateFloatAsState
import com.househunt.cleaner.ui.theme.Coral
import com.househunt.cleaner.ui.theme.Line
import com.househunt.cleaner.ui.theme.Mint
import com.househunt.cleaner.ui.theme.MintDeep
import com.househunt.cleaner.ui.theme.Muted
import com.househunt.cleaner.ui.theme.Panel
import com.househunt.cleaner.ui.theme.PanelHigh
import com.househunt.cleaner.ui.theme.Paper
import com.househunt.cleaner.ui.theme.Sand

@Composable
fun Meter(fraction: Float, center: String, caption: String, color: Color) {
    val animated by animateFloatAsState(targetValue = fraction.coerceIn(0f, 1f), label = "meter")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(116.dp)) {
            Canvas(Modifier.size(116.dp)) {
                val stroke = 11.dp.toPx()
                val inset = stroke / 2f
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = Offset(inset, inset)
                drawArc(
                    color = Line,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(center, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(caption, style = MaterialTheme.typography.labelMedium, color = Muted)
            }
        }
    }
}

@Composable
fun PanelCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Panel)
            .border(1.dp, Line, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = { content() },
    )
}

@Composable
fun HeroCard(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PanelHigh)
            .border(1.dp, Color(0xFF245848), shape)
            .padding(18.dp),
        content = { content() },
    )
}

@Composable
fun SectionTitle(text: String, trailing: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelMedium, color = Mint)
        }
    }
}

@Composable
fun Pill(text: String, color: Color = Mint, ink: Color = MintDeep) {
    Text(
        text = text,
        color = color,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(ink)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
fun ActionButton(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = Mint,
    content: Color = Color(0xFF04281C),
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val background = if (enabled) container else PanelHigh
    val foreground = if (enabled) content else Muted
    Box(
        modifier = modifier
            .clip(shape)
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = foreground, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionButton(
        text = text,
        modifier = modifier,
        container = PanelHigh,
        content = Paper,
        onClick = onClick,
    )
}

@Composable
fun ProgressBlock(title: String, detail: String, fraction: Float?, eta: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(detail, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (fraction == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Mint, trackColor = Line)
        } else {
            LinearProgressIndicator(
                progress = { fraction.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = Mint,
                trackColor = Line,
            )
        }
        if (!eta.isNullOrBlank()) {
            Text(eta, color = Mint, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun SelectRow(
    title: String,
    subtitle: String,
    meta: String,
    checked: Boolean,
    badge: String? = null,
    badgeColor: Color = Mint,
    onChecked: () -> Unit,
    onOpen: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Panel)
            .clickable(onClick = onOpen)
            .padding(start = 6.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = { onChecked() },
            colors = CheckboxDefaults.colors(checkedColor = Mint, checkmarkColor = Color(0xFF04281C), uncheckedColor = Muted),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Muted, style = MaterialTheme.typography.labelMedium)
            if (badge != null) {
                Text(badge, color = badgeColor, style = MaterialTheme.typography.labelMedium)
            }
        }
        Text(meta, style = MaterialTheme.typography.labelLarge, color = Paper)
    }
}

@Composable
fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        color = if (selected) Color(0xFF04281C) else Paper,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (selected) Mint else PanelHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
fun Banner(text: String, danger: Boolean) {
    val color = if (danger) Coral else Sand
    Text(
        text = text,
        color = color,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (danger) Color(0xFF3A1820) else Color(0xFF3A2E16))
            .padding(14.dp),
    )
}
