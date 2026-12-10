package com.zephy.zls.mixins;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

//#if MC<26.4
//$$import org.spongepowered.asm.mixin.gen.Accessor;
//$$import net.minecraft.world.inventory.Slot;
//#else
import org.spongepowered.asm.mixin.gen.Invoker;
import net.minecraft.client.gui.components.inventory.SlotWidget;
//#endif

@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    //#if MC<26.4
    //$$@Accessor("hoveredSlot")
    //$$@Nullable
    //$$Slot getHoveredSlot();
    //#else
    @Invoker("getHoveredSlot")
    @Nullable
    SlotWidget zls$getHoveredSlot();
    //#endif
}
