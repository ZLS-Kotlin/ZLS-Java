package com.zephy.zls.containertooltip;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class ContentsTooltips {
    public static final int MAX_GRID_WIDTH = 9;

    private static final String ITEMS_KEY = "tooltip_items";

    private static final List<Provider> PROVIDERS = new CopyOnWriteArrayList<>();

    private record CachedContents(CustomData data, RegistryAccess registries, List<ItemStack> items) { }

    private static final Map<ItemStack, CachedContents> CACHE = new WeakHashMap<>();

    private ContentsTooltips() { }

    @FunctionalInterface
    public interface Provider {
        List<ItemStack> getItems(ItemStack stack);
    }

    public static void register(Provider provider) {
        PROVIDERS.add(provider);
    }

    public static Optional<TooltipComponent> create(ItemStack stack) {
        for (Provider provider : PROVIDERS) {
            List<ItemStack> items = provider.getItems(stack);
            if (items.isEmpty() || items.stream().allMatch(ItemStack::isEmpty)) continue;

            int width = Math.min(MAX_GRID_WIDTH, items.size());
            int height = Math.ceilDiv(items.size(), width);
            NonNullList<ItemStack> grid = NonNullList.withSize(width * height, ItemStack.EMPTY);
            for (int i = 0; i < items.size(); i++) grid.set(i, items.get(i));
            return Optional.of(new ItemContentsTooltip(grid, width, height, -1, -1));
        }

        return Optional.empty();
    }

    public static List<ItemStack> fromCustomData(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        ClientLevel level = Minecraft.getInstance().level;
        if (data == null || level == null) return List.of();

        RegistryAccess registries = level.registryAccess();
        CachedContents cached = CACHE.get(stack);
        if (cached == null || cached.data() != data || cached.registries() != registries) {
            cached = new CachedContents(data, registries, parse(data, registries));
            CACHE.put(stack, cached);
        }
        return cached.items();
    }

    private static List<ItemStack> parse(CustomData data, RegistryAccess registries) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        ListTag list = data.copyTag().getList(ITEMS_KEY).orElse(null);
        if (list == null) return List.of();

        List<ItemStack> out = new ArrayList<>();
        for (Tag entry : list) {
            out.add(ItemStack.OPTIONAL_CODEC.parse(ops, entry).result().orElse(ItemStack.EMPTY));
        }
        return out;
    }
}
