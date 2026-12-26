package com.zephy.zls.mixins;

import com.zephy.zls.TooltipScreenshot;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow
    @Final
    private GuiRenderer guiRenderer;

    @Inject(
        //#if MC<26.3
        //$$method = "render(Lnet/minecraft/client/DeltaTracker;Z)V",
        //#else
        method = "render()V",
        //#endif
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V",
            shift = At.Shift.AFTER
        )
    )
    private void afterGuiRender(
        //#if MC<26.3
        //$$DeltaTracker deltaTracker, boolean advanceGameTime,
        //#endif
        CallbackInfo ci
    ) {
        TooltipScreenshot.INSTANCE.maybeCaptureTooltipOffscreen(this.guiRenderer);
    }
}
