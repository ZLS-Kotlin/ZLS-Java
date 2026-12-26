package com.zephy.zls

import com.mojang.blaze3d.pipeline.RenderTarget
import com.mojang.blaze3d.pipeline.TextureTarget
import com.mojang.blaze3d.systems.RenderSystem
import com.zephy.zls.mixins.AbstractContainerScreenAccessor
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.render.GuiRenderer
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import javax.imageio.ImageIO
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import net.minecraft.util.Util
import kotlin.math.ceil
import com.zephy.zls.clipboard.ClipboardProcess

//#if MC<26.3
//$$import com.mojang.blaze3d.GpuFormat
//#else
import com.mojang.renderpearl.api.GpuFormat
//#endif
import org.joml.Vector4f

//#if MC<26.4
//$$import net.minecraft.client.DeltaTracker
//#endif

object TooltipScreenshot {
    private val LAYER_ID = Identifier.fromNamespaceAndPath(MOD_ID, "tooltip_screenshot_capture")
    private const val BASE_PADDING = 4
    private const val TICKS_TO_WAIT = 1
    private const val MAX_TEXTURE_DIM = 8192
    private val CLEAR_VALUE = Vector4f(0f, 0f, 0f, 0f)

    private var registered = false
    private var pendingItem: ItemStack? = null
    private var lastExtractor: GuiGraphicsExtractor? = null
    private var boundsReady = false
    private var captureBounds: IntArray? = null
    private var ticksWaited = -1
    private var readyToCapture = false
    private var readbackTarget: RenderTarget? = null
    private var readbackTicksWaited = -1
    private var padding = BASE_PADDING

    @JvmField
    var captureTarget: RenderTarget? = null
    @JvmField
    var captureScale = 1f
    @JvmField
    var lastTooltipItem: ItemStack = ItemStack.EMPTY
    @JvmField
    var pendingTooltipItem: ItemStack = ItemStack.EMPTY

    private var offscreenBacking: TextureTarget? = null
    private var drawFont: Font? = null
    private var drawComponents: List<ClientTooltipComponent>? = null
    private var drawTooltipStyle: Identifier? = null

    fun takeScreenshot(itemStack: ItemStack) {
        reset()
        pendingItem = itemStack
        if (!registered) {
            registered = true
            HudElementRegistry.addLast(LAYER_ID, ::extract)
            ClientTickEvents.END_CLIENT_TICK.register(::onTick)
        }
    }

    fun takeScreenshotOfHoveredItem(): Boolean {
        val hoveredStack = getHoveredItemStack()
        if (hoveredStack != null) {
            takeScreenshot(hoveredStack)
            return true
        }
        return false
    }

    fun getHoveredSlot(): Slot? {
        val screen = Minecraft.getInstance().gui.screen()
        if (screen !is AbstractContainerScreen<*>) return null
        //#if MC<26.4
        //$$return (screen as AbstractContainerScreenAccessor).hoveredSlot
        //#else
        return (screen as AbstractContainerScreenAccessor).`zls$getHoveredSlot`()?.slot()
        //#endif
    }

    fun getHoveredItemStack(): ItemStack? {
        val slotStack = getHoveredSlot()?.item?.takeIf { !it.isEmpty }
        if (slotStack != null) return slotStack
        return lastTooltipItem.takeIf { !it.isEmpty }
    }

    private fun extract(
        graphics: GuiGraphicsExtractor,
        //#if MC<26.4
        //$$deltaTracker: DeltaTracker,
        //#endif
    ) {
        lastExtractor = graphics
        val itemStack = pendingItem ?: return
        if (boundsReady) return

        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        val font = mc.font

        val tooltipContext = Item.TooltipContext.of(mc.level)
        val tooltipFlag = if (mc.options.advancedItemTooltips) TooltipFlag.Default.ADVANCED else TooltipFlag.Default.NORMAL
        val textLines = itemStack.getTooltipLines(tooltipContext, player, tooltipFlag)

        val components = mutableListOf<ClientTooltipComponent>()
        textLines.forEach {
            components.add(ClientTooltipComponent.create(it.visualOrderText))
        }
        itemStack.tooltipImage.ifPresent {
            components.add(if (components.isEmpty()) 0 else 1, ClientTooltipComponent.create(it))
        }

        drawTooltipStyle = itemStack.get(DataComponents.TOOLTIP_STYLE)
        padding = if (drawTooltipStyle != null) BASE_PADDING + 4 else BASE_PADDING

        var textWidth = 0
        var tempHeight = if (components.size == 1) -2 else 0
        for (line in components) {
            val lineWidth = line.getWidth(font)
            if (lineWidth > textWidth) {
                textWidth = lineWidth
            }
            tempHeight += line.getHeight(font)
        }

        val guiScale = mc.window.guiScale.toDouble()
        val slack = 8 + if (drawTooltipStyle != null) 24 else 0
        val fullWidth = textWidth + padding * 2
        val fullHeight = tempHeight + padding * 2
        val scale = minOf(guiScale, (MAX_TEXTURE_DIM - slack - 1).toDouble() / maxOf(fullWidth, fullHeight, 1))
        val pw = (ceil(fullWidth * scale).toInt() + slack).coerceAtLeast(1)
        val ph = (ceil(fullHeight * scale).toInt() + slack).coerceAtLeast(1)
        captureScale = scale.toFloat()

        captureBounds = intArrayOf(pw, ph)
        drawFont = font
        drawComponents = components
        boundsReady = true
    }

    private fun ensureOffscreenTarget(w: Int, h: Int): TextureTarget {
        offscreenBacking?.let {
            if (it.width == w && it.height == h) return it
            it.destroyBuffers()
        }
        //#if MC<26.3
        //$$return TextureTarget("$MOD_ID tooltip capture", w, h, true, GpuFormat.RGBA8_UNORM).also { offscreenBacking = it }
        //#else
        return TextureTarget("$MOD_ID tooltip capture", w, h, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT).also { offscreenBacking = it }
        //#endif
    }

    private fun onTick(minecraft: Minecraft) {
        if (pendingItem == null) return

        if (readbackTarget != null) {
            if (readbackTicksWaited < TICKS_TO_WAIT) {
                readbackTicksWaited++
                return
            }
            finishCapture()
            return
        }

        if (!boundsReady) return
        if (readyToCapture) return

        if (ticksWaited < TICKS_TO_WAIT) {
            ticksWaited++
            return
        }
        readyToCapture = true
    }

    fun maybeCaptureTooltipOffscreen(guiRenderer: GuiRenderer) {
        if (!readyToCapture) return
        readyToCapture = false

        val extractor = lastExtractor ?: return reset()
        val font = drawFont ?: return reset()
        val components = drawComponents ?: return reset()
        val bounds = captureBounds ?: return reset()

        val target = ensureOffscreenTarget(bounds[0], bounds[1])

        val colorTexture = target.colorTextureView!!.texture()
        val depthTexture = target.depthTextureView?.texture()
        val encoder = RenderSystem.getDevice().createCommandEncoder()
        //#if MC<26.3
        //$$if (target.useDepth && depthTexture != null) {
        //#else
        if (target.hasDepth() && depthTexture != null) {
        //#endif
            encoder.clearColorAndDepthTextures(colorTexture, CLEAR_VALUE, depthTexture, 1.0)
        } else {
            encoder.clearColorTexture(colorTexture, CLEAR_VALUE)
        }

        extractor.tooltip(font, components, padding, padding, OffscreenTooltipPositioner, drawTooltipStyle,
            //#if MC<26.3
            //#elseif MC<26.4
            //$$true
            //#else
            1
            //#endif
        )
        captureTarget = target
        try {
            guiRenderer.render()
        } finally {
            captureTarget = null
        }

        readbackTarget = target
        readbackTicksWaited = 0
    }

    private fun finishCapture() {
        val target = readbackTarget
        reset()
        if (target == null) return

        readPixels(target) { pixels, width, height ->
            Util.ioPool().execute { copyToClipboard(pixels, width, height) }
        }
    }

    private fun copyToClipboard(pixels: IntArray, width: Int, height: Int) {
        try {
            ClipboardProcess.copyPng(encodePng(pixels, width, height))
        } catch (e: Exception) {
            System.err.println("[ZLS] Copying the tooltip screenshot to the clipboard failed.")
            e.printStackTrace()
            val minecraft = Minecraft.getInstance()
            minecraft.execute {
                minecraft.player?.sendSystemMessage(Component.literal("§c[ZLS] Copying the tooltip screenshot to the clipboard failed: ${e.message}"))
            }
        }
    }

    private fun encodePng(pixels: IntArray, width: Int, height: Int): ByteArray {
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (pixels[y * width + x] ushr 24 == 0) continue
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        if (maxX < 0) {
            minX = 0
            minY = 0
            maxX = width - 1
            maxY = height - 1
        }

        val imageWidth = maxX - minX + 1
        val imageHeight = maxY - minY + 1
        val image = BufferedImage(imageWidth, imageHeight, BufferedImage.TYPE_INT_ARGB)
        val row = IntArray(imageWidth)
        for (y in 0 until imageHeight) {
            val sourceRow = (maxY - y) * width + minX
            for (x in 0 until imageWidth) {
                val abgr = pixels[sourceRow + x]
                row[x] = (abgr and 0xFF00FF00.toInt()) or (abgr shr 16 and 0xFF) or (abgr and 0xFF shl 16)
            }
            image.setRGB(0, y, imageWidth, 1, row, 0, imageWidth)
        }

        val outputStream = ByteArrayOutputStream()
        ImageIO.write(image, "png", outputStream)
        return outputStream.toByteArray()
    }

    private fun readPixels(target: RenderTarget, callback: (IntArray, Int, Int) -> Unit) {
        val sourceTexture = target.colorTexture ?: throw IllegalStateException("Tried to capture screenshot of an incomplete framebuffer.")
        val width = target.width
        val height = target.height

        val pixelSize = sourceTexture.format.blockSize()

        val buffer = RenderSystem.getDevice().createBuffer(
            { "$MOD_ID tooltip screenshot buffer" },
            9,
            width.toLong() * height.toLong() * pixelSize,
        )

        val readback = Runnable {
            buffer.use { buffer ->
                buffer.map(true, false)
                    .use { read ->
                        val pixels = IntArray(width * height)
                        read.data().asIntBuffer().get(pixels)
                        callback(pixels, width, height)
                    }
            }
        }
        //#if MC<26.4
        //$$RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(sourceTexture, buffer, 0L, readback, 0)
        //#else
        RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(sourceTexture, buffer, 0L, 0)
        RenderSystem.queueFencedTask(readback)
        //#endif
    }

    fun reset() {
        pendingItem = null
        lastExtractor = null
        boundsReady = false
        captureBounds = null
        ticksWaited = -1
        readyToCapture = false
        readbackTarget = null
        readbackTicksWaited = -1
        drawFont = null
        drawComponents = null
        drawTooltipStyle = null
        padding = BASE_PADDING
    }
}
