package com.botillon.flowscribe.ui.components

import com.botillon.flowscribe.ui.theme.card
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.botillon.flowscribe.R
import com.botillon.flowscribe.ui.theme.LocalMotion

/** Grand titre en haut, contenu à portée de pouce : la mise en page d'One UI, pour toutes les pages. */
@Composable
fun Page(title: String, subtitle: String = "", onBack: (() -> Unit)? = null, list: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 720.dp).fillMaxSize().statusBarsPadding(), list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 128.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "title") {
                Column(Modifier.padding(top = if (onBack == null) 48.dp else 8.dp, bottom = 12.dp)) {
                    if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                    Text(title, Modifier.padding(horizontal = 8.dp).semantics { heading() }, style = MaterialTheme.typography.displaySmall)
                    if (subtitle.isNotBlank()) Text(subtitle, Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            content()
            item(key = "end") { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

/** Des réglages qui vont ensemble, sur une même carte. */
@Composable
fun Group(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) Text(title, Modifier.padding(start = 12.dp, top = 10.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Column(Modifier.fillMaxWidth().card().padding(vertical = 6.dp), content = content)
    }
}

/** Répond dès que le doigt se pose, et rebondit quand il part. */
fun Modifier.springy(source: MutableInteractionSource, depth: Float = 0.95f): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) depth else 1f, LocalMotion.current.fast(), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
fun Line(
    title: String, text: String = "", icon: ImageVector? = null, modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Badge(icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when { trailing != null -> trailing(); onClick != null -> Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
fun Badge(icon: ImageVector, size: Dp = 40.dp, color: Color = MaterialTheme.colorScheme.secondaryContainer, tint: Color = MaterialTheme.colorScheme.onSecondaryContainer) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.36f)).background(color), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(size * 0.55f), tint = tint) }
}

@Composable
fun Toggle(title: String, text: String = "", checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Line(title, text, modifier = Modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)) { Switch(checked, null, enabled = enabled) }
}

/** Choix parmi quelques valeurs. La sélection se voit à la forme et à la coche, pas à la seule couleur. */
@Composable
fun <T> Choice(title: String, values: List<T>, selected: T, name: @Composable (T) -> String, text: String = "", swatch: ((T) -> Color)? = null, onSelect: (T) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleMedium)
        if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            values.forEach { v -> Chip(name(v), v == selected, swatch?.invoke(v)) { onSelect(v) } }
        }
    }
}

@Composable
fun Chip(name: String, selected: Boolean, swatch: Color? = null, onClick: () -> Unit) {
    val motion = LocalMotion.current
    val scheme = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val corner by animateDpAsState(if (selected) 22.dp else 12.dp, motion.spatial(), label = "corner")
    val fill by animateColorAsState(if (selected) scheme.primary else scheme.surfaceContainerHighest, motion.effects(), label = "fill")
    val ink by animateColorAsState(if (selected) scheme.onPrimary else scheme.onSurface, motion.effects(), label = "ink")
    Row(
        Modifier.springy(source).heightIn(min = 44.dp).clip(RoundedCornerShape(corner.coerceAtLeast(0.dp))).background(fill)
            .selectable(selected, source, null, role = Role.RadioButton, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (swatch != null) Box(Modifier.size(16.dp).clip(RoundedCornerShape(8.dp)).background(swatch))
        AnimatedVisibility(selected) { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = ink) }
        Text(name, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Range(title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, show: (Float) -> String, onDone: (Float) -> Unit) {
    var now by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row { Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(show(now), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
        Slider(now, { now = it }, valueRange = range, steps = steps, onValueChangeFinished = { onDone(now) })
    }
}

/** Le bouton de toute l'application. */
@Composable
fun BigButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, filled: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val fill = if (filled) scheme.primary else scheme.surfaceContainerHighest
    val ink = if (filled) scheme.onPrimary else scheme.onSurface
    Row(
        modifier.springy(source).heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).background(if (enabled) fill else fill.copy(alpha = 0.4f))
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = ink)
        Text(text, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Reveal(visible: Boolean, content: @Composable () -> Unit) {
    val m = LocalMotion.current
    AnimatedVisibility(visible, enter = expandVertically(m.spatial()) + fadeIn(m.effects()), exit = shrinkVertically(m.effects()) + fadeOut(m.effects())) { content() }
}

/** La voix, telle qu'elle arrive. */
@Composable
fun Waves(levels: List<Float>, modifier: Modifier = Modifier, bars: Int = 28, from: Color = MaterialTheme.colorScheme.primary, to: Color = MaterialTheme.colorScheme.tertiary) {
    Canvas(modifier) {
        val gap = size.width / bars
        val brush = Brush.horizontalGradient(listOf(from, to))
        repeat(bars) { i ->
            val level = levels.getOrElse(levels.size - bars + i) { 0f }.coerceIn(0f, 1f)
            // Plus haut au centre : une vague plutôt qu'un mur.
            val shape = 0.55f + 0.45f * kotlin.math.sin(Math.PI * (i + 0.5) / bars).toFloat()
            val h = (size.height * (0.08f + 0.92f * level * shape)).coerceAtLeast(gap * 0.45f)
            val x = gap * (i + 0.5f)
            drawLine(brush, Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2), gap * 0.5f, StrokeCap.Round)
        }
    }
}
