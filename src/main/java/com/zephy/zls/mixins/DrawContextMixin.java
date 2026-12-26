package com.zephy.zls.mixins;

import com.zephy.zls.DarkHexColorReadabilityOptions;
import com.zephy.zls.containertooltip.ClientItemContentsTooltip;
import com.zephy.zls.containertooltip.TooltipHover;
import com.zephy.zls.TooltipScreenshot;
import com.zephy.zls.TooltipScroll;
import com.zephy.zls.TooltipText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector2ic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
@Mixin(GuiGraphicsExtractor.class)
abstract class DrawContextMixin {
    private static final String CONTENTS_MARKER = "[tooltip_contents]";

    @Shadow private Runnable deferredTooltip;
    @Shadow private Style hoveredTextStyle;

    @Shadow
    public abstract void fill(int i, int j, int k, int l, int m);
    @Shadow
    public abstract int guiWidth();
    @Shadow
    public abstract int guiHeight();

    @Inject(
        method = "tooltip",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/inventory/tooltip/TooltipRenderUtil;extractTooltipBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIIILnet/minecraft/resources/Identifier;)V",
            shift = At.Shift.AFTER
        ),
        locals = LocalCapture.CAPTURE_FAILHARD
    )
    private void preRenderTooltip(
        Font font,
        List<ClientTooltipComponent> list,
        int x,
        int y,
        ClientTooltipPositioner clientTooltipPositioner,
        Identifier identifier,
        //#if MC<26.3
        //#elseif MC<26.4
        //$$boolean extraSpaceAfterFirstLine,
        //#else
        int titleLineCount,
        //#endif
        CallbackInfo ci
    ) {
        if (!DarkHexColorReadabilityOptions.GetIsEnabled()) return;
        int width = 0;
        //#if MC<26.3
        //$$int gapIndex = list.size() == 1 ? -1 : 0;
        //#elseif MC<26.4
        //$$int gapIndex = extraSpaceAfterFirstLine && list.size() != 1 ? 0 : -1;
        //#else
        int gapIndex = titleLineCount < list.size() ? titleLineCount - 1 : -1;
        //#endif
        int height = gapIndex < 0 ? -2 : 0;

        for (ClientTooltipComponent component : list) {
            int w = component.getWidth(font);
            if (w > width) width = w;
            height += component.getHeight(font);
        }

        Vector2ic pos = clientTooltipPositioner.positionTooltip(
            this.guiWidth(),
            this.guiHeight(),
            x,
            y,
            width,
            height
        );

        int px = pos.x();
        int py = pos.y();
        int lineY = py;

        for (int i = 0; i < list.size(); i++) {
            ClientTooltipComponent component = list.get(i);

            if (component instanceof ClientTextTooltipAccessor accessor && TooltipText.hasDarkHexColor(accessor.getText())) {
                int padding = 1;
                this.fill(
                    px - (2 * padding),
                    lineY - padding,
                    px + width + (2 * padding),
                    lineY + component.getHeight(font) - padding,
                    DarkHexColorReadabilityOptions.GetBackgroundColorInt()
                );
            }
            lineY += component.getHeight(font) + (i == gapIndex ? 2 : 0);
        }
    }

    @Inject(
        method = "<init>(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/renderer/state/gui/GuiRenderState;II)V",
        at = @At("RETURN")
    )
    private void swapTooltipItemFrame(Minecraft minecraft, GuiRenderState guiRenderState, int mouseX, int mouseY, CallbackInfo ci) {
        TooltipScreenshot.lastTooltipItem = TooltipScreenshot.pendingTooltipItem;
        TooltipScreenshot.pendingTooltipItem = ItemStack.EMPTY;
        TooltipScroll.beginFrame();
    }

    @ModifyVariable(
        method = "tooltip",
        at = @At("HEAD"),
        argsOnly = true
    )
    private ClientTooltipPositioner scrollTooltip(ClientTooltipPositioner positioner, Font font, List<ClientTooltipComponent> list) {
        return TooltipScroll.wrap(positioner, list, this.hoveredTextStyle);
    }

    @ModifyVariable(
        method = "tooltip",
        at = @At("HEAD"),
        argsOnly = true
    )
    private List<ClientTooltipComponent> placeContentsTooltip(List<ClientTooltipComponent> list) {
        int contentsIdx = -1;
        int markerIdx = -1;
        for (int i = 0; i < list.size(); i++) {
            ClientTooltipComponent c = list.get(i);
            if (c instanceof ClientItemContentsTooltip) {
                contentsIdx = i;
            } else if (markerIdx < 0 && c instanceof ClientTextTooltipAccessor accessor) {
                if (TooltipText.contains(accessor.getText(), CONTENTS_MARKER)) markerIdx = i;
            }
        }
        if (contentsIdx < 0 && markerIdx < 0) return list;

        List<ClientTooltipComponent> out = new ArrayList<>(list);
        if (contentsIdx < 0) {
            out.remove(markerIdx);
            return out;
        }

        ClientTooltipComponent contents = out.remove(contentsIdx);

        int finalIdx;
        if (markerIdx >= 0) {
            int target = contentsIdx < markerIdx ? markerIdx - 1 : markerIdx;
            out.set(target, contents);
            finalIdx = target;
        } else {
            out.add(contents);
            finalIdx = out.size() - 1;
        }

        ((ClientItemContentsTooltip) contents).setAfterTitle(finalIdx == 1);
        return out;
    }

    @Inject(
        method = "extractDeferredElements",
        at = @At("HEAD")
    )
    private void zls$extractDeferredTooltipHead(
        //#if MC<26.4
        //$$int mx, int my, float a,
        //#endif
        CallbackInfo ci
    ) {
        GuiGraphicsExtractor self = (GuiGraphicsExtractor)(Object)this;
        if (TooltipHover.isPaused() && !TooltipHover.busy) {
            this.deferredTooltip = null;
        }
        //#if MC<26.4
        //$$TooltipHover.head(self, mx, my);
        //#else
        TooltipHover.head(self, self.mouseX(), self.mouseY());
        //#endif
    }

    @Inject(
        method = "extractDeferredElements",
        at = @At("RETURN")
    )
    private void zls$extractDeferredTooltipTail(
        //#if MC<26.4
        //$$int mx, int my, float a,
        //#endif
        CallbackInfo ci
    ) {
        GuiGraphicsExtractor self = (GuiGraphicsExtractor)(Object)this;
        //#if MC<26.4
        //$$TooltipHover.tail(self, mx, my, a);
        //#else
        TooltipHover.tail(self, self.mouseX(), self.mouseY(), self.partialTicks());
        //#endif
    }

    @Inject(
        method = "setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;II)V",
        at = @At("HEAD")
    )
    private void captureTooltipItem(Font font, ItemStack itemStack, int x, int y, CallbackInfo ci) {
        TooltipScreenshot.pendingTooltipItem = itemStack;
    }
}
