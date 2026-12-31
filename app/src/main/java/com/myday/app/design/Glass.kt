package com.myday.app.design

import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import kotlin.math.ceil
import kotlin.math.roundToInt

/** A sheet of glass: see-through fill, with an edge that catches light at the top. */
@Composable
fun Modifier.glass(shape: androidx.compose.ui.graphics.Shape = Shape.pane): Modifier = this
    .glassShadow(shape, Day.colors.shadow)
    .clip(shape)
    .background(Day.colors.glassFill)
    .border(1.dp, Brush.verticalGradient(listOf(Day.colors.glassEdgeTop, Day.colors.glassEdgeBottom)), shape)

/**
 * A soft shadow around the glass only. Drawn normally it would show through and dirty the pane.
 * Blurring it anew for every pane in every frame makes scrolling stutter, so it is painted once
 * into a small picture whose straight middle parts are stretched to the size of the pane.
 */
private fun Modifier.glassShadow(shape: androidx.compose.ui.graphics.Shape, color: Color): Modifier = drawWithCache {
    val blur = 14.dp.toPx()
    val radius = (shape.createOutline(size, layoutDirection, this) as? Outline.Rounded)
        ?.roundRect?.topLeftCornerRadius?.x ?: 0f
    val width = size.width.roundToInt()
    val height = size.height.roundToInt()
    if (width <= 0 || height <= 0) return@drawWithCache onDrawBehind { }
    // From here inwards along an edge the shadow no longer changes.
    val corner = ceil(radius + 2 * blur).toInt()
    val key = ShadowKey(
        minOf(width, 2 * corner + 1), minOf(height, 2 * corner + 1), radius, blur, 4.dp.toPx(), color.toArgb(),
    )
    val picture = shadows[key] ?: paintShadow(key).also { shadows.put(key, it) }
    val columns = slices(key.width, width, corner, key.margin)
    val rows = slices(key.height, height, corner, key.margin)
    onDrawBehind {
        for (row in rows) for (column in columns) {
            // The very middle is the pane itself and is empty in the picture.
            if (row === rows[rows.size / 2] && column === columns[columns.size / 2] && rows.size * columns.size == 9) continue
            drawImage(
                picture,
                srcOffset = IntOffset(column.from, row.from),
                srcSize = IntSize(column.size, row.size),
                dstOffset = IntOffset(column.to, row.to),
                dstSize = IntSize(column.drawn, row.drawn),
            )
        }
    }
}

private data class ShadowKey(
    val width: Int, val height: Int, val radius: Float, val blur: Float, val drop: Float, val color: Int,
) {
    val margin: Int get() = ceil(2 * blur + drop).toInt()
}

private val shadows = LruCache<ShadowKey, ImageBitmap>(24)

private fun paintShadow(key: ShadowKey): ImageBitmap {
    val bitmap = createBitmap(key.width + 2 * key.margin, key.height + 2 * key.margin)
    val pane = android.graphics.Path().apply {
        val left = key.margin.toFloat()
        addRoundRect(
            left, left, left + key.width, left + key.height, key.radius, key.radius, android.graphics.Path.Direction.CW,
        )
    }
    android.graphics.Canvas(bitmap).run {
        clipOutPath(pane)
        drawPath(
            pane,
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = key.color or (0xFF shl 24)
                setShadowLayer(key.blur, 0f, key.drop, key.color)
            },
        )
    }
    return bitmap.asImageBitmap()
}

private class Slice(val from: Int, val size: Int, val to: Int, val drawn: Int)

/** Start, stretched middle and end along one side, or all of it in one piece if it is short. */
private fun slices(painted: Int, wanted: Int, corner: Int, margin: Int): List<Slice> {
    val end = margin + corner
    return if (painted == wanted) {
        listOf(Slice(0, painted + 2 * margin, -margin, painted + 2 * margin))
    } else {
        listOf(
            Slice(0, end, -margin, end),
            Slice(end, 1, corner, wanted - 2 * corner),
            Slice(end + 1, end, wanted - corner, end),
        )
    }
}

/**
 * Glass that floats above moving content. It is nearly solid instead of blurring what is behind it:
 * a live blur draws the whole page a second time in every frame of a scroll.
 */
@Composable
fun Modifier.floatingGlass(shape: androidx.compose.ui.graphics.Shape): Modifier = this
    .glassShadow(shape, Day.colors.shadow)
    .clip(shape)
    .background(Day.colors.menu.copy(alpha = 0.98f))
    .border(1.dp, Brush.verticalGradient(listOf(Day.colors.glassEdgeTop, Day.colors.glassEdgeBottom)), shape)

@Composable
fun Pane(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(Space.l),
    content: @Composable ColumnScope.() -> Unit,
) = Column(modifier.fillMaxWidth().glass().padding(padding), content = content)

@Composable
fun PaneTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = Type.title, color = Day.colors.ink)
        trailing()
    }
}

@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = Day.colors.inkMuted) =
    Text(text, modifier, style = Type.note, color = color)

@Composable
fun Reading(text: String, modifier: Modifier = Modifier, color: Color = Day.colors.inkMuted) =
    Text(text, modifier, style = Type.reading, color = color)

/** Progress towards a limit. Past the limit it turns to the alert colour; the text beside it says so too. */
@Composable
fun Meter(value: Float, over: Boolean, modifier: Modifier = Modifier) {
    val filled by animateFloatAsState(value.coerceIn(0f, 1f), label = "meter")
    Box(modifier.fillMaxWidth().height(6.dp).clip(Shape.control).background(Day.colors.track)) {
        Box(
            Modifier.fillMaxHeight().fillMaxWidth(filled).clip(Shape.control)
                .background(if (over) Day.colors.alert else Day.colors.bar),
        )
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) = Text(
    text,
    modifier
        .fillMaxWidth()
        .clip(Shape.control)
        .background(Day.colors.accent)
        .clickable(role = Role.Button, onClick = onClick)
        .padding(vertical = 14.dp, horizontal = Space.l),
    style = Type.label,
    color = Day.colors.onAccent,
    textAlign = TextAlign.Center,
)

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) = Text(
    text,
    modifier
        .fillMaxWidth()
        .glass(Shape.control)
        .clickable(role = Role.Button, onClick = onClick)
        .padding(vertical = 14.dp, horizontal = Space.l),
    style = Type.label,
    color = Day.colors.ink,
    textAlign = TextAlign.Center,
)

@Composable
fun GlassIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Day.colors.ink,
) {
    Box(
        modifier.size(48.dp).clip(Shape.control).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), description, tint = if (enabled) tint else tint.copy(alpha = 0.38f))
    }
}

/** A chip that is on or off. */
@Composable
fun ToggleChip(text: String, on: Boolean, onChange: (Boolean) -> Unit) = Text(
    text,
    Modifier
        .clip(Shape.control)
        .background(if (on) Day.colors.accent else Day.colors.tileFill)
        .selectable(selected = on, role = Role.Checkbox) { onChange(!on) }
        .padding(horizontal = 14.dp, vertical = 11.dp),
    style = Type.label,
    color = if (on) Day.colors.onAccent else Day.colors.ink,
)

/** Lets a short label shrink before it is cut off, for narrow phones and large text. */
val OneLine = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = Type.label.fontSize, stepSize = 0.5.sp)

/** One choice out of a few, all in view. */
@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(Shape.control).background(Day.colors.tileFill).padding(Space.xs).selectableGroup(),
    ) {
        for ((value, label) in options) {
            val on = value == selected
            Text(
                label,
                Modifier
                    .weight(1f)
                    .clip(Shape.control)
                    .background(if (on) Day.colors.accent else Color.Transparent)
                    .selectable(selected = on, role = Role.RadioButton) { onSelect(value) }
                    .padding(vertical = 13.dp, horizontal = Space.xs),
                style = Type.label,
                color = if (on) Day.colors.onAccent else Day.colors.ink,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = OneLine,
            )
        }
    }
}

@Composable
fun RoundCheck(checked: Boolean) {
    val colors = Day.colors
    Box(
        Modifier.size(26.dp).clip(Shape.control).then(
            if (checked) Modifier.background(colors.accent) else Modifier.border(2.dp, colors.inkMuted, Shape.control),
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(painterResource(com.myday.app.R.drawable.ic_check), null, Modifier.size(18.dp), tint = colors.onAccent)
        }
    }
}

@Composable
fun GlassField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    focus: FocusRequester = remember { FocusRequester() },
    trailing: @Composable () -> Unit = {},
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = label },
        singleLine = true,
        textStyle = Type.body.copy(color = Day.colors.ink),
        cursorBrush = SolidColor(Day.colors.accent),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        decorationBox = { field ->
            Row(
                Modifier.clip(Shape.tile).background(Day.colors.tileFill)
                    .defaultMinSize(minHeight = 52.dp).padding(start = Space.l, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(label, style = Type.body, color = Day.colors.inkMuted)
                    field()
                }
                trailing()
            }
        },
    )
}
