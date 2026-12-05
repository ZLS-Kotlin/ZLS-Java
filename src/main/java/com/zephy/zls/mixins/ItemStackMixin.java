package com.zephy.zls.mixins;

import com.zephy.zls.containertooltip.ContentsTooltips;
import com.zephy.zls.containertooltip.TooltipHover;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Mixin(ItemStack.class)
abstract class ItemStackMixin {
    @Inject(
        method = "getTooltipImage",
        at = @At("HEAD"),
        cancellable = true
    )
    private void zls$getTooltipImage(CallbackInfoReturnable<Optional<TooltipComponent>> callback) {
        ContentsTooltips.create(ItemStack.class.cast(this)).ifPresent(c -> {
            TooltipHover.seen(ItemStack.class.cast(this));
            callback.setReturnValue(Optional.of(c));
        });
    }
}
