package com.zephy.zls.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zephy.zls.TooltipScroll;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
    @WrapOperation(
        method = "onScroll",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/Screen;mouseScrolled(DDDD)Z"
        )
    )
    private boolean scrollTooltip(
        Screen screen,
        double mouseX,
        double mouseY,
        double scrollX,
        double scrollY,
        Operation<Boolean> original
    ) {
        if (TooltipScroll.scroll(scrollY)) return true;
        return original.call(screen, mouseX, mouseY, scrollX, scrollY);
    }
}
