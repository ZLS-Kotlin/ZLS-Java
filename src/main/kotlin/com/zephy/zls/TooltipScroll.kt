package com.zephy.zls

import com.zephy.zls.containertooltip.TooltipHover
import com.zephy.zls.mixins.ClientTextTooltipAccessor
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner
import net.minecraft.network.chat.Style
import org.joml.Vector2i

object TooltipScroll {
    private const val SCREEN_MARGIN = 4
    private const val PIXELS_PER_NOTCH = 30

    private class ScrollState {
        var key: Any? = null
        var offset = 0.0
        var maxOffset = 0
        var drawn = false

        fun endFrame() {
            if (!drawn) {
                key = null
                offset = 0.0
                maxOffset = 0
            }
            drawn = false
        }
    }

    private val mainTooltip = ScrollState()
    private val nestedTooltip = ScrollState()

    @JvmStatic
    fun beginFrame() {
        mainTooltip.endFrame()
        nestedTooltip.endFrame()
    }

    @JvmStatic
    fun wrap(
        positioner: ClientTooltipPositioner,
        components: List<ClientTooltipComponent>,
        hoveredStyle: Style?,
    ): ClientTooltipPositioner {
        if (positioner !is DefaultTooltipPositioner) return positioner
        return ClientTooltipPositioner { screenWidth, screenHeight, x, y, tooltipWidth, tooltipHeight ->
            val position = positioner.positionTooltip(screenWidth, screenHeight, x, y, tooltipWidth, tooltipHeight)
            val maxOffset = tooltipHeight + SCREEN_MARGIN * 2 - screenHeight
            if (maxOffset <= 0 || !isEnabled(hoveredStyle)) {
                position
            } else {
                Vector2i(position.x(), SCREEN_MARGIN - updateOffset(components, hoveredStyle, maxOffset))
            }
        }
    }

    @JvmStatic
    fun scroll(amount: Double): Boolean {
        val state = if (nestedTooltip.maxOffset > 0) nestedTooltip else mainTooltip
        if (state.maxOffset <= 0 || amount == 0.0) return false
        state.offset = (state.offset - amount * PIXELS_PER_NOTCH).coerceIn(0.0, state.maxOffset.toDouble())
        return true
    }

    private fun isEnabled(hoveredStyle: Style?): Boolean {
        if (isChatTooltip(hoveredStyle)) return TooltipScrollOptions.GetIsChatEnabled()
        return TooltipScrollOptions.GetIsItemEnabled()
    }

    private fun isChatTooltip(hoveredStyle: Style?): Boolean {
        if (TooltipHover.busy || TooltipHover.isPaused()) return false
        if (TooltipScreenshot.getHoveredSlot()?.hasItem() == true) return false
        return hoveredStyle?.hoverEvent != null
    }

    private fun updateOffset(components: List<ClientTooltipComponent>, hoveredStyle: Style?, maxOffset: Int): Int {
        val state = if (TooltipHover.busy) nestedTooltip else mainTooltip
        val keepsPinnedOffset = state === mainTooltip && TooltipHover.isPaused() && state.key != null
        if (!keepsPinnedOffset) {
            val key = Pair(findSource(hoveredStyle), readTitle(components))
            if (key != state.key) {
                state.key = key
                state.offset = 0.0
            }
        }
        state.maxOffset = maxOffset
        state.offset = state.offset.coerceAtMost(maxOffset.toDouble())
        state.drawn = true
        return state.offset.toInt()
    }

    private fun findSource(hoveredStyle: Style?): Any? {
        if (TooltipHover.busy) return System.identityHashCode(TooltipScreenshot.pendingTooltipItem)
        val slot = TooltipScreenshot.getHoveredSlot()
        if (slot != null && slot.hasItem()) return slot
        return hoveredStyle?.hoverEvent
    }

    private fun readTitle(components: List<ClientTooltipComponent>): String {
        val title = components.firstOrNull() as? ClientTextTooltipAccessor ?: return ""
        val builder = StringBuilder()
        title.text.accept { _, _, codePoint ->
            builder.appendCodePoint(codePoint)
            true
        }
        return builder.toString()
    }
}
