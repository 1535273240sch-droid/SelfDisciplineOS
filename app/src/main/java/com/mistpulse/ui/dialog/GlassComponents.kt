package com.mistpulse.ui.dialog

import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mistpulse.ui.theme.MistIcons
import com.mistpulse.ui.theme.mist
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun DialogFrame(
    dismiss: () -> Unit,
    aurora: Boolean = false,
    focused: Boolean = false,
    warning: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = mist
    val shape = RoundedCornerShape(30.dp)
    val background = remember(c) { c.gradient }
    val movement = if (aurora) {
        val transition = rememberInfiniteTransition(label = "新建事项流动玻璃")
        transition.animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(9500, easing = LinearEasing)), label = "雾面光斑",
        )
    } else null
    val glow = if (focused) {
        val transition = rememberInfiniteTransition(label = "输入焦点")
        transition.animateFloat(
            -1f, 2f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "流光边缘",
        )
    } else null
    Box(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.matchParentSize().clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = dismiss,
        ).clearAndSetSemantics { })
        Box(
            Modifier.widthIn(max = 432.dp).fillMaxWidth().clip(shape).background(background)
                .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
                .drawWithCache {
                    val light = Brush.radialGradient(
                        listOf(Color.White.copy(alpha = if (c.dark) .06f else .28f), Color.Transparent),
                        center = Offset(size.width * .13f, 0f), radius = size.width * .92f,
                    )
                    val outline = shape.createOutline(size, layoutDirection, this)
                    val edge = if (warning) SolidColor(c.warning) else c.rim
                    onDrawWithContent {
                        drawRect(light)
                        drawContent()
                        drawOutline(outline, edge, style = Stroke((if (warning) 3.dp else 2.dp).toPx()))
                        if (glow != null) {
                            val x = glow.value * size.width
                            val stream = Brush.linearGradient(
                                listOf(Color.Transparent, c.accentEnd, c.rimLight, c.accent, Color.Transparent),
                                Offset(x - size.width * .5f, 0f), Offset(x + size.width * .5f, 0f),
                            )
                            drawOutline(outline, stream, style = Stroke(4.dp.toPx()))
                        }
                    }
                },
        ) {
            if (movement != null) {
                val radius = with(LocalDensity.current) { 42.dp.toPx() }
                val blur = remember(radius) {
                    RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP).asComposeRenderEffect()
                }
                Canvas(Modifier.matchParentSize().graphicsLayer { renderEffect = blur }) {
                    val t = (movement.value * PI * 2).toFloat()
                    drawCircle(c.accentEnd.copy(alpha = .21f), size.width * .35f,
                        Offset(size.width * (.76f + cos(t) * .21f), size.height * (.18f + sin(t) * .17f)))
                    drawCircle(c.dots[1].copy(alpha = .10f), size.width * .45f,
                        Offset(size.width * (.25f + sin(t) * .24f), size.height * (.82f + cos(t) * .15f)))
                }
            }
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                content = content,
            )
        }
    }
}

@Composable
fun GlassPane(
    modifier: Modifier = Modifier,
    checked: Boolean = false,
    radius: Int = 18,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(if (checked) mist.checked else mist.inner)
            .border(1.dp, mist.rim, shape), content = content,
    )
}

@Composable
fun SheetHeader(title: String, back: () -> Unit, end: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RoundAction(Icons.AutoMirrored.Rounded.ArrowBack, "返回", back)
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        end()
    }
    Spacer(Modifier.height(20.dp))
}

@Composable
fun RoundAction(icon: ImageVector, description: String, onClick: () -> Unit, danger: Boolean = false) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(mist.inner).border(1.dp, mist.rim, CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, Modifier.size(20.dp), tint = if (danger) mist.warning else mist.text)
    }
}

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = mist.button, contentColor = mist.onAccent,
            disabledContainerColor = mist.secondary.copy(alpha = .14f), disabledContentColor = mist.secondary,
        ),
        shape = RoundedCornerShape(17.dp),
    ) { Text(text, color = if (enabled) mist.onAccent else mist.secondary,
        fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
}

@Composable
fun Footnote(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    Text(text, modifier, color = if (error) mist.warning else mist.secondary, fontSize = 12.sp, lineHeight = 19.sp)
}

@Composable
fun FieldTitle(label: String) {
    Text(label, color = mist.secondary, fontSize = 13.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(top = 19.dp, bottom = 10.dp))
}

@Composable
fun Dot(color: Color, size: Int = 8) {
    Box(Modifier.size(size.dp).background(color, CircleShape))
}

@Composable
fun SelectChip(label: String, active: Boolean, tint: Color? = null, onClick: () -> Unit) {
    val c = mist
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.clip(shape).background(if (active) c.button.copy(alpha = .14f) else c.inner)
            .border(1.dp, if (active) c.accent else c.rimLight, shape)
            .semantics { selected = active }.clickable(role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tint != null) {
            Dot(tint)
            Spacer(Modifier.width(7.dp))
        }
        Text(label, color = if (active) c.button else c.secondary, fontSize = 14.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun EditorInput(
    value: String, hint: String, limit: Int, modifier: Modifier = Modifier, numeric: Boolean = false,
    secret: Boolean = false, large: Boolean = false, onFocus: (Boolean) -> Unit = {}, onValue: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    val size = if (large) 21.sp else 16.sp
    val c = mist
    BasicTextField(
        value = value,
        onValueChange = { typed ->
            val cleaned = typed.replace("\n", "").replace("\r", "")
            if (cleaned.length <= limit && (!(numeric || secret) || cleaned.all { it in '0'..'9' })) onValue(cleaned)
        },
        singleLine = true, cursorBrush = SolidColor(c.accent),
        textStyle = TextStyle(
            color = c.text, fontSize = size, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum",
            letterSpacing = if (secret) 6.sp else 0.sp,
        ),
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                secret -> KeyboardType.NumberPassword
                numeric -> KeyboardType.Number
                else -> KeyboardType.Text
            },
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = modifier.semantics { contentDescription = hint }.onFocusChanged { onFocus(it.isFocused) },
        decorationBox = { input ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = if (large) 62.dp else 50.dp)
                    .background(c.inner, RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Text(hint, fontSize = size, color = c.secondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                input()
            }
        },
    )
}

@Composable
fun NumberStepper(label: String, value: String, max: Int, focus: (Boolean) -> Unit = {}, change: (String) -> Unit) {
    val current = value.toIntOrNull() ?: 0
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RoundAction(MistIcons.Remove, "减少$label", { change((current - 1).coerceAtLeast(1).toString()) })
        EditorInput(value, label, max.toString().length, Modifier.weight(1f), numeric = true, onFocus = focus, onValue = change)
        Text("次", fontSize = 14.sp, color = mist.secondary)
        RoundAction(Icons.Rounded.Add, "增加$label", { change((current + 1).coerceAtMost(max).toString()) })
    }
}

@Composable
fun CheckRing(checked: Boolean, description: String, onClick: () -> Unit) {
    val c = mist
    Box(
        Modifier.size(48.dp).clip(CircleShape).semantics { stateDescription = if (checked) "已完成" else "未完成" }
            .clickable(role = Role.Checkbox, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(24.dp).semantics { contentDescription = description }.then(
                if (checked) Modifier.background(c.primaryBrush, CircleShape)
                else Modifier.border(2.dp, c.primaryBrush, CircleShape),
            ), contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = c.onAccent)
        }
    }
}

@Composable
fun Confirmation(title: String, message: String, confirmText: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss, title = { Text(title, fontSize = 19.sp) },
        text = { Text(message, lineHeight = 23.sp) },
        confirmButton = { TextButton(onClick = confirm) { Text(confirmText) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
    )
}

@Composable
fun CloseAction(close: () -> Unit) = RoundAction(Icons.Rounded.Close, "关闭", close)
