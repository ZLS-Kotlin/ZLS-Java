package com.zephy.zls.containertooltip;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;
import java.util.List;

public final class TooltipHover {
    public static boolean busy;
    public static int mouseX;
    public static int mouseY;
    private static ItemStack candidate = ItemStack.EMPTY;
    private static ItemStack live = ItemStack.EMPTY;
    private static ItemStack pinned = ItemStack.EMPTY;
    private static ItemStack hovered = ItemStack.EMPTY;
    private static int pinX;
    private static int pinY;
    private static Screen pinScreen;

    public static boolean isPaused() {
        return !pinned.isEmpty();
    }

    public static boolean pause() {
        if (isPaused()) return true;
        if (live.isEmpty()) return false;
        pinned = live;
        pinX = mouseX;
        pinY = mouseY;
        //#if MC<26.2
        //$$pinScreen = Minecraft.getInstance().screen;
        //#else
        pinScreen = Minecraft.getInstance().gui.screen();
        //#endif
        return true;
    }

    public static void unpause() {
        pinned = ItemStack.EMPTY;
    }

    public static void togglePause() {
        if (isPaused()) {
            unpause();
            return;
        }
        pause();
    }

    public static void seen(ItemStack s) {
        if (!busy) {
            candidate = s;
        }
    }

    public static int hover(int gridX, int gridY, int cols, int rows, List<ItemStack> items) {
        if (!isPaused() || busy) return -1;
        var rx = mouseX - gridX;
        var ry = mouseY - gridY;
        var c = rx / 18;
        var r = ry / 18;
        var i = r * cols + c;
        if (rx < 0 || ry < 0 || c >= cols || r >= rows) return -1;
        if (i < items.size()) {
            hovered = items.get(i);
        }
        return i;
    }

    public static void head(net.minecraft.client.gui.GuiGraphicsExtractor g, int mx, int my) {
        if (busy) return;
        mouseX = mx;
        mouseY = my;
        live = candidate;
        candidate = ItemStack.EMPTY;
        hovered = ItemStack.EMPTY;
        if (!isPaused()) return;
        //#if MC<26.2
        //$$if (Minecraft.getInstance().screen != pinScreen) {
        //#else
        if (Minecraft.getInstance().gui.screen() != pinScreen) {
        //#endif
            pinned = ItemStack.EMPTY;
            return;
        }
        busy = true;
        try {
            g.setTooltipForNextFrame(Minecraft.getInstance().font, pinned, pinX, pinY);
        } finally {
            busy = false;
        }
    }

    public static void tail(net.minecraft.client.gui.GuiGraphicsExtractor g, int mx, int my, float a) {
        if (busy || hovered.isEmpty()) return;
        ItemStack h = hovered;
        hovered = ItemStack.EMPTY;
        busy = true;
        try {
            g.setTooltipForNextFrame(Minecraft.getInstance().font, h, mx, my);
            //#if MC<26.4
            //$$g.extractDeferredElements(mx, my, a);
            //#else
            g.extractDeferredElements();
            //#endif
        } finally {
            busy = false;
        }
    }
}
