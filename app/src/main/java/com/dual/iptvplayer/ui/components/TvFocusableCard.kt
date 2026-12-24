package com.dual.iptvplayer.ui.components

import android.view.KeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dual.iptvplayer.ui.theme.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TvFocusableCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(14.dp),
    unfocusedBackground: Color = TvGlassCard,
    focusedBackground: Color = TvGlassCardFocused,
    unfocusedBorder: Color = TvBorderNormal,
    focusedBorder: Color = TvBorderFocused,
    scaleOnFocus: Float = 1.04f,
    unfocusedElevation: Dp = 0.dp,
    focusedElevation: Dp = 4.dp,
    content: @Composable BoxScope.(isFocused: Boolean) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val coroutineScope = rememberCoroutineScope()

    var isLongPressHandled by remember { mutableStateOf(false) }
    var longPressJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(isFocused) {
        if (!isFocused) {
            longPressJob?.cancel()
            isLongPressHandled = false
        }
    }

    val scale = if (scaleOnFocus != 1.0f) {
        val animatedScale by animateFloatAsState(
            targetValue = if (isFocused) scaleOnFocus else 1.0f,
            animationSpec = tween(durationMillis = 60),
            label = "tvCardScale"
        )
        animatedScale
    } else {
        1.0f
    }

    val bgColor by animateColorAsState(
        targetValue = if (isFocused) focusedBackground else unfocusedBackground,
        animationSpec = tween(durationMillis = 60),
        label = "tvCardBg"
    )

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) focusedBorder else unfocusedBorder,
        animationSpec = tween(durationMillis = 60),
        label = "tvCardBorder"
    )

    val elevation: Dp = if (isFocused) focusedElevation else unfocusedElevation

    Box(
        modifier = modifier
            .then(if (scale != 1.0f) Modifier.scale(scale) else Modifier)
            .then(if (elevation > 0.dp) Modifier.shadow(elevation = elevation, shape = shape, spotColor = Color.Black) else Modifier)
            .clip(shape)
            .background(bgColor)
            .then(
                if (borderColor != Color.Transparent) {
                    Modifier.border(
                        width = if (isFocused) 2.dp else 1.dp,
                        color = borderColor,
                        shape = shape
                    )
                } else Modifier
            )
            .then(
                if (onLongClick != null) {
                    @OptIn(ExperimentalFoundationApi::class)
                    Modifier
                        .onPreviewKeyEvent { keyEvent ->
                            val native = keyEvent.nativeKeyEvent
                            val isCenterKey = native.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                                    native.keyCode == KeyEvent.KEYCODE_ENTER ||
                                    native.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER

                            if (!isCenterKey) {
                                if (native.action == KeyEvent.ACTION_DOWN) {
                                    longPressJob?.cancel()
                                    isLongPressHandled = false
                                }
                                return@onPreviewKeyEvent false
                            }

                            when (native.action) {
                                KeyEvent.ACTION_DOWN -> {
                                    if (native.repeatCount == 0) {
                                        isLongPressHandled = false
                                        longPressJob?.cancel()
                                        longPressJob = coroutineScope.launch {
                                            delay(550)
                                            isLongPressHandled = true
                                            onLongClick()
                                        }
                                        true
                                    } else {
                                        if (native.isLongPress && !isLongPressHandled) {
                                            longPressJob?.cancel()
                                            isLongPressHandled = true
                                            onLongClick()
                                        }
                                        true
                                    }
                                }
                                KeyEvent.ACTION_UP -> {
                                    longPressJob?.cancel()
                                    if (isLongPressHandled) {
                                        isLongPressHandled = false
                                        true
                                    } else {
                                        onClick()
                                        true
                                    }
                                }
                                else -> false
                            }
                        }
                        .combinedClickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick,
                            onLongClick = onLongClick
                        )
                } else {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                }
            ),
        content = { content(isFocused) }
    )
}

