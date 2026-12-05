package com.zephy.zls.containertooltip;

import net.minecraft.core.NonNullList;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;

public record ItemContentsTooltip(
    NonNullList<ItemStack> items,
    int gridWidth,
    int gridHeight,
    int selected,
    int tint
) implements TooltipComponent { }
