package com.example.budgetapp.miuix.record

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max

/**
 * 与资产模块 `@drawable/ripple_stat_item`（Android 原生 RippleDrawable，#331677FF）同步的扩散水波纹效果。
 */
internal data class RecordSummaryIndication(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        SummaryRippleNode(color, interactionSource)

    private class RippleWave(val origin: Offset) {
        val alpha = Animatable(0f)
        val radiusProgress = Animatable(0f)
        val centerProgress = Animatable(0f)
        @Volatile
        var finished = false
    }

    private class SummaryRippleNode(
        private val color: Color,
        private val interactions: InteractionSource,
    ) : Modifier.Node(), DrawModifierNode {
        private val waves = mutableStateListOf<RippleWave>()
        private val stateOverlayAlpha = Animatable(0f)
        private val activeRipples = LinkedHashMap<PressInteraction.Press, RippleWave>()

        override fun onAttach() {
            coroutineScope.launch {
                var focused = false
                var hovered = false
                interactions.interactions.collect { interaction ->
                    when (interaction) {
                        is PressInteraction.Press -> startRipple(interaction)
                        is PressInteraction.Release -> finishRipple(interaction.press)
                        is PressInteraction.Cancel -> finishRipple(interaction.press)
                        is FocusInteraction.Focus -> {
                            focused = true
                            updateStateOverlay(focused, hovered)
                        }
                        is FocusInteraction.Unfocus -> {
                            focused = false
                            updateStateOverlay(focused, hovered)
                        }
                        is HoverInteraction.Enter -> {
                            hovered = true
                            updateStateOverlay(focused, hovered)
                        }
                        is HoverInteraction.Exit -> {
                            hovered = false
                            updateStateOverlay(focused, hovered)
                        }
                    }
                }
            }
        }

        private fun updateStateOverlay(focused: Boolean, hovered: Boolean) {
            val target = when {
                focused -> color.alpha * 0.6f
                hovered -> color.alpha * 0.4f
                else -> 0f
            }
            coroutineScope.launch {
                stateOverlayAlpha.animateTo(target, tween(durationMillis = 120, easing = LinearEasing))
                invalidateDraw()
            }
        }

        private fun startRipple(press: PressInteraction.Press) {
            val wave = RippleWave(press.pressPosition)
            activeRipples[press] = wave
            waves.add(wave)
            invalidateDraw()
            coroutineScope.launch {
                coroutineScope {
                    launch {
                        wave.alpha.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 75, easing = LinearEasing)
                        )
                    }
                    launch {
                        wave.radiusProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 225, easing = FastOutSlowInEasing)
                        )
                    }
                    launch {
                        wave.centerProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 225, easing = FastOutSlowInEasing)
                        )
                    }
                }
            }
        }

        private fun finishRipple(press: PressInteraction.Press) {
            val wave = activeRipples.remove(press) ?: return
            coroutineScope.launch {
                // 等待扩散基本展开再淡出，保持原生 RippleDrawable 的流畅水波纹观感
                if (wave.radiusProgress.value < 0.85f) {
                    val remainingMs = ((1f - wave.radiusProgress.value) * 180f).toInt().coerceIn(60, 180)
                    coroutineScope {
                        launch {
                            wave.alpha.animateTo(1f, tween(durationMillis = 45, easing = LinearEasing))
                        }
                        launch {
                            wave.radiusProgress.animateTo(1f, tween(durationMillis = remainingMs, easing = FastOutSlowInEasing))
                        }
                        launch {
                            wave.centerProgress.animateTo(1f, tween(durationMillis = remainingMs, easing = FastOutSlowInEasing))
                        }
                    }
                }
                wave.alpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 150, easing = LinearEasing)
                )
                wave.finished = true
                waves.remove(wave)
                invalidateDraw()
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            val baseColor = color.copy(alpha = 1f)
            val overlay = stateOverlayAlpha.value
            if (overlay > 0f) {
                drawRect(color = baseColor, alpha = overlay)
            }
            if (waves.isEmpty()) return

            val startRadius = 10.dp.toPx()
            val targetRadius = computeTargetRadius(size)
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val maxAlpha = color.alpha

            for (i in waves.indices) {
                val wave = waves[i]
                val a = wave.alpha.value * maxAlpha
                if (a <= 0.001f) continue
                val radius = lerp(startRadius, targetRadius, wave.radiusProgress.value)
                val cx = lerp(wave.origin.x, center.x, wave.centerProgress.value)
                val cy = lerp(wave.origin.y, center.y, wave.centerProgress.value)
                drawCircle(
                    color = baseColor,
                    radius = radius,
                    center = Offset(cx, cy),
                    alpha = a
                )
            }
        }

        private fun ContentDrawScope.computeTargetRadius(size: Size): Float {
            val halfW = size.width * 0.5f
            val halfH = size.height * 0.5f
            return max(hypot(halfW, halfH) + 10.dp.toPx(), 1f)
        }
    }
}
