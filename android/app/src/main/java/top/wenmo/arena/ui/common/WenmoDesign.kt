package top.wenmo.arena.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.state.ToggleableState
import top.wenmo.arena.ui.theme.DesignStyle
import top.wenmo.arena.ui.theme.LocalDesignStyle
import top.wenmo.arena.ui.theme.LocalHapticEnabled
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.theme.WenmoDimens
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 严格双设计体系适配层：
 * - [DesignStyle.MIUI]：只调用 Miuix 组件
 * - [DesignStyle.MATERIAL_YOU]：只调用 Material 3 组件
 * 业务代码一律通过这里的组件，不再直接 import 任何一侧的具体控件。
 */

private val WCardColorUnspecified = Color.Unspecified

data class WCardColors(val container: Color)

object WCardDefaults {
    @Composable
    fun defaultColors(color: Color = LocalWenmoColors.current.card): WCardColors = WCardColors(color)
}

/** 文本原语（按体系选用对应 Text，样式参数完全一致） */
@Composable
fun WText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = TextStyle.Default
) {
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        androidx.compose.material3.Text(
            text = text, modifier = modifier, color = color, fontSize = fontSize,
            fontStyle = fontStyle, fontWeight = fontWeight, fontFamily = fontFamily,
            letterSpacing = letterSpacing, textDecoration = textDecoration,
            textAlign = textAlign, lineHeight = lineHeight, overflow = overflow,
            softWrap = softWrap, maxLines = maxLines, minLines = minLines,
            onTextLayout = onTextLayout, style = style
        )
    } else {
        top.yukonga.miuix.kmp.basic.Text(
            text = text, modifier = modifier, color = color, fontSize = fontSize,
            fontStyle = fontStyle, fontWeight = fontWeight, fontFamily = fontFamily,
            letterSpacing = letterSpacing, textDecoration = textDecoration,
            textAlign = textAlign, lineHeight = lineHeight, overflow = overflow,
            softWrap = softWrap, maxLines = maxLines, minLines = minLines,
            onTextLayout = onTextLayout, style = style
        )
    }
}

/** 矢量图标原语 */
@Composable
fun WIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified
) {
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        androidx.compose.material3.Icon(imageVector, contentDescription, modifier, tint)
    } else {
        top.yukonga.miuix.kmp.basic.Icon(imageVector, contentDescription, modifier, tint)
    }
}

@Composable
fun WCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = WenmoDimens.cardRadius.dp,
    insideMargin: PaddingValues = PaddingValues(0.dp),
    colors: WCardColors = WCardDefaults.defaultColors(),
    content: @Composable ColumnScope.() -> Unit
) {
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        androidx.compose.material3.Card(
            modifier = modifier,
            shape = RoundedCornerShape(cornerRadius),
            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = colors.container),
            elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(insideMargin), content = content)
        }
    } else {
        top.yukonga.miuix.kmp.basic.Card(
            modifier = modifier,
            cornerRadius = cornerRadius,
            insideMargin = insideMargin,
            colors = top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(color = colors.container),
            content = content
        )
    }
}

@Composable
fun WButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    mPrimary: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val mClick = hapticClick(WenmoHapticType.CONFIRM, onClick)
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        if (mPrimary) {
            androidx.compose.material3.Button(
                onClick = mClick, modifier = modifier, enabled = enabled,
                shape = CircleShape, content = content
            )
        } else {
            androidx.compose.material3.FilledTonalButton(
                onClick = mClick, modifier = modifier, enabled = enabled,
                shape = CircleShape, content = content
            )
        }
    } else {
        val mColors = if (mPrimary) {
            top.yukonga.miuix.kmp.basic.ButtonDefaults.buttonColorsPrimary()
        } else {
            top.yukonga.miuix.kmp.basic.ButtonDefaults.buttonColors()
        }
        top.yukonga.miuix.kmp.basic.Button(
            onClick = mClick, modifier = modifier, enabled = enabled, colors = mColors, content = content
        )
    }
}

@Composable
fun WTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val mClick = hapticClick(WenmoHapticType.LIGHT, onClick)
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        androidx.compose.material3.TextButton(onClick = mClick, modifier = modifier, enabled = enabled) {
            androidx.compose.material3.Text(text = text, fontWeight = FontWeight.Medium)
        }
    } else {
        top.yukonga.miuix.kmp.basic.TextButton(text, mClick, modifier, enabled)
    }
}

@Composable
fun WIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val mClick = hapticClick(WenmoHapticType.LIGHT, onClick)
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        androidx.compose.material3.IconButton(onClick = mClick, modifier = modifier, enabled = enabled, content = content)
    } else {
        top.yukonga.miuix.kmp.basic.IconButton(mClick, modifier, enabled) { content() }
    }
}

@Composable
fun WTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    cornerRadius: Dp = 16.dp,
    singleLine: Boolean = false,
    leadingIcon: @Composable (() -> Unit)? = null
) {
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        androidx.compose.material3.OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            label = if (label.isEmpty()) null else { { androidx.compose.material3.Text(label) } },
            leadingIcon = leadingIcon,
            singleLine = singleLine,
            shape = RoundedCornerShape(cornerRadius)
        )
    } else {
        top.yukonga.miuix.kmp.basic.TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            cornerRadius = cornerRadius,
            label = label,
            singleLine = singleLine,
            leadingIcon = { leadingIcon?.invoke() }
        )
    }
}

@Composable
fun WSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0
) {
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        androidx.compose.material3.Slider(value, onValueChange, modifier, true, valueRange, steps)
    } else {
        top.yukonga.miuix.kmp.basic.Slider(value, onValueChange, modifier, true, valueRange, steps)
    }
}

@Composable
fun WSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val mView = LocalView.current
    val mEnabledHaptic = LocalHapticEnabled.current
    val mWrapped: (Boolean) -> Unit = { mNew ->
        performViewHaptic(mView, WenmoHapticType.TOGGLE, mEnabledHaptic)
        onCheckedChange(mNew)
    }
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = mWrapped, modifier = modifier)
    } else {
        top.yukonga.miuix.kmp.basic.Switch(checked, mWrapped, modifier)
    }
}

@Composable
fun WCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val mView = LocalView.current
    val mEnabledHaptic = LocalHapticEnabled.current
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        androidx.compose.material3.Checkbox(
            checked = checked,
            onCheckedChange = { mNew ->
                performViewHaptic(mView, WenmoHapticType.TOGGLE, mEnabledHaptic)
                onCheckedChange(mNew)
            },
            modifier = modifier
        )
    } else {
        top.yukonga.miuix.kmp.basic.Checkbox(
            ToggleableState(checked),
            {
                performViewHaptic(mView, WenmoHapticType.TOGGLE, mEnabledHaptic)
                onCheckedChange(!checked)
            },
            modifier
        )
    }
}

@Composable
fun WCircularProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = WCardColorUnspecified
) {
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        if (color != Color.Unspecified) {
            androidx.compose.material3.CircularProgressIndicator(modifier = modifier, color = color)
        } else {
            androidx.compose.material3.CircularProgressIndicator(modifier = modifier)
        }
    } else {
        top.yukonga.miuix.kmp.basic.CircularProgressIndicator(modifier)
    }
}

@Composable
fun WSmallTitle(text: String, modifier: Modifier = Modifier) {
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        androidx.compose.material3.Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialThemePrimary(),
            modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
        )
    } else {
        top.yukonga.miuix.kmp.basic.SmallTitle(text = text, modifier = modifier)
    }
}

@Composable
private fun MaterialThemePrimary(): Color = androidx.compose.material3.MaterialTheme.colorScheme.primary

/** 通用行容器：MIUI 用 Miuix BasicComponent，MD3 用 Material 3 排版行 */
@Composable
fun WBasicComponent(
    modifier: Modifier = Modifier,
    title: String = "",
    summary: String? = null,
    startAction: @Composable (() -> Unit)? = null,
    endActions: (@Composable RowScope.() -> Unit)? = null,
    insideMargin: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    onClick: (() -> Unit)? = null
) {
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        val mHapticView = LocalView.current
        val mHapticEnabled = LocalHapticEnabled.current
        Row(
            modifier = modifier
                .fillMaxWidth()
                .then(
                    if (onClick != null) Modifier.clickable {
                        performViewHaptic(mHapticView, WenmoHapticType.LIGHT, mHapticEnabled)
                        onClick()
                    } else Modifier
                )
                .padding(insideMargin),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (startAction != null) startAction()
            Column(Modifier.weight(1f)) {
                if (title.isNotEmpty()) {
                    androidx.compose.material3.Text(
                        text = title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                    )
                }
                if (!summary.isNullOrEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    androidx.compose.material3.Text(
                        text = summary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (endActions != null) {
                Spacer(Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) { endActions() }
            }
        }
    } else {
        top.yukonga.miuix.kmp.basic.BasicComponent(
            modifier = modifier,
            title = title,
            summary = summary,
            startAction = startAction,
            endActions = { endActions?.invoke(this) },
            insideMargin = insideMargin,
            onClick = onClick
        )
    }
}

@Composable
fun WSwitchPreference(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    startAction: @Composable (() -> Unit)? = null
) {
    val mView = LocalView.current
    val mHapticEnabled = LocalHapticEnabled.current
    val mCb: (Boolean) -> Unit = { mNew ->
        performViewHaptic(mView, WenmoHapticType.TOGGLE, mHapticEnabled)
        onCheckedChange(mNew)
    }
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        WBasicComponent(
            modifier = modifier,
            title = title,
            summary = summary,
            startAction = startAction,
            endActions = {
                androidx.compose.material3.Switch(checked = checked, onCheckedChange = mCb)
            },
            onClick = { mCb(!checked) }
        )
    } else {
        top.yukonga.miuix.kmp.preference.SwitchPreference(
            checked = checked,
            onCheckedChange = mCb,
            title = title,
            modifier = modifier,
            summary = summary,
            startAction = startAction
        )
    }
}

@Composable
fun WArrowPreference(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    startAction: @Composable (() -> Unit)? = null,
    endActions: (@Composable RowScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        WBasicComponent(
            modifier = modifier,
            title = title,
            summary = summary,
            startAction = startAction,
            endActions = {
                endActions?.invoke(this)
                if (onClick != null) {
                    androidx.compose.material3.Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            },
            onClick = onClick
        )
    } else {
        if (onClick != null) {
            val mClick = hapticClick(WenmoHapticType.LIGHT, onClick)
            top.yukonga.miuix.kmp.preference.ArrowPreference(
                title = title,
                summary = summary,
                modifier = modifier,
                startAction = startAction,
                endActions = { endActions?.invoke(this) },
                onClick = mClick
            )
        } else {
            top.yukonga.miuix.kmp.preference.ArrowPreference(
                title = title,
                summary = summary,
                modifier = modifier,
                startAction = startAction,
                endActions = { endActions?.invoke(this) }
            )
        }
    }
}

@Composable
fun WRadioButtonPreference(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null
) {
    val mClick = hapticClick(WenmoHapticType.LIGHT, onClick)
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        WBasicComponent(
            modifier = modifier,
            title = title,
            summary = summary,
            endActions = {
                androidx.compose.material3.RadioButton(selected = selected, onClick = null)
            },
            onClick = onClick
        )
    } else {
        top.yukonga.miuix.kmp.preference.RadioButtonPreference(
            title = title,
            selected = selected,
            onClick = mClick,
            modifier = modifier,
            summary = summary
        )
    }
}

@Composable
fun WOverlayDialog(
    show: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    content: @Composable () -> Unit
) {
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        if (show) {
            Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties()) {
                androidx.compose.material3.Surface(
                    modifier = modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp
                ) {
                    Column(Modifier.fillMaxWidth().padding(24.dp)) {
                        androidx.compose.material3.Text(
                            text = title,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Medium,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                        )
                        if (!summary.isNullOrEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            androidx.compose.material3.Text(
                                text = summary,
                                fontSize = 14.sp,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        content()
                    }
                }
            }
        }
    } else {
        top.yukonga.miuix.kmp.overlay.OverlayDialog(
            show = show,
            title = title,
            summary = summary,
            onDismissRequest = onDismissRequest,
            content = content
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WOverlayBottomSheet(
    show: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit
) {
    if (LocalDesignStyle.current == DesignStyle.MATERIAL_YOU) {
        if (show) {
            androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismissRequest) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 32.dp)
                ) {
                    androidx.compose.material3.Text(
                        text = title,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 14.dp)
                    )
                    content()
                }
            }
        }
    } else {
        top.yukonga.miuix.kmp.overlay.OverlayBottomSheet(
            show = show,
            title = title,
            onDismissRequest = onDismissRequest
        ) { content() }
    }
}

/** 对话框窗口容器：内部控件已全部走 WCard/WButton 等适配组件，按当前体系渲染 */
@Composable
fun WDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit
) {
    Dialog(onDismissRequest = onDismissRequest, properties = properties, content = content)
}
