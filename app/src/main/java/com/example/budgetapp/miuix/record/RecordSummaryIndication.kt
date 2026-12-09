package com.example.budgetapp.miuix.record

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class RecordSummaryIndication(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        SummaryPressNode(color, interactionSource)

    private class SummaryPressNode(
        private val color: Color,
        private val interactions: InteractionSource,
    ) : Modifier.Node(), DrawModifierNode {
        private val highlight = Animatable(0f)

        override fun onAttach() {
            coroutineScope.launch {
                highlight.snapTo(0f)
                var pressed = false
                var focused = false
                var hovered = false
                var previousTarget = 0f
                var animation: Job? = null
                interactions.interactions.collect { interaction ->
                    when (interaction) {
                        is PressInteraction.Press -> pressed = true
                        is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                        is FocusInteraction.Focus -> focused = true
                        is FocusInteraction.Unfocus -> focused = false
                        is HoverInteraction.Enter -> hovered = true
                        is HoverInteraction.Exit -> hovered = false
                        else -> return@collect
                    }
                    val target = (if (pressed) 0.10f else 0f) +
                        (if (focused) 0.08f else 0f) + (if (hovered) 0.06f else 0f)
                    if (target == previousTarget) return@collect
                    val duration = if (target > previousTarget) 145 else 155
                    previousTarget = target
                    val previousAnimation = animation
                    // Let a quick tap finish its fade-in before starting the fade-out.
                    if (interaction !is PressInteraction.Release) previousAnimation?.cancel()
                    animation = coroutineScope.launch {
                        previousAnimation?.join()
                        highlight.animateTo(target, tween(durationMillis = duration, easing = LinearEasing))
                    }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            val alpha = highlight.value
            if (alpha > 0f) drawRect(color = color, alpha = alpha)
        }
    }
}
