package com.zephy.zls.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.zephy.zls.TooltipScreenshot;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.Projection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GuiRenderer.class)
public abstract class GuiRendererMixin {
    @ModifyExpressionValue(
        method = "draw",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;mainRenderTarget()Lcom/mojang/blaze3d/pipeline/RenderTarget;"
        )
    )
    private RenderTarget captureTarget(RenderTarget original) {
        RenderTarget capture = TooltipScreenshot.captureTarget;
        return capture != null ? capture : original;
    }

    @WrapOperation(
        method = "draw",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/Projection;setupOrtho(FFFFZ)V"
        )
    )
    private void captureOrtho(
        Projection instance,
        float zNear,
        float zFar,
        float width,
        float height,
        boolean invertY,
        Operation<Void> original
    ) {
        RenderTarget capture = TooltipScreenshot.captureTarget;
        if (capture != null) {
            width = capture.width / TooltipScreenshot.captureScale;
            height = capture.height / TooltipScreenshot.captureScale;
        }
        original.call(instance, zNear, zFar, width, height, invertY);
    }
}
