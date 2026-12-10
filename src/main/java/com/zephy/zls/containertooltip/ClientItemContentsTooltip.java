package com.zephy.zls.containertooltip;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.item.ItemStack;

//#if MC<26.4
//$$import net.minecraft.client.renderer.RenderPipelines;
//#else
import net.minecraft.client.gui.GuiPipeline;
//#endif

public class ClientItemContentsTooltip implements ClientTooltipComponent {
    private static final Identifier BACKGROUND = Identifier.fromNamespaceAndPath("zls", "container/background");
    private static final Identifier SLOT = Identifier.fromNamespaceAndPath("zls", "container/slot");
    private static final Identifier SELECTION = Identifier.fromNamespaceAndPath("zls", "container/slot_selection");
    private static final int BORDER = 4;
    private static final int SLOT_SIZE = 18;
    private static final int TOP_PAD_AFTER_TITLE = -2;
    private static final int TOP_PAD_AFTER_LINE = 0;
    private static final int BOTTOM_PAD = 2;

    private final NonNullList<ItemStack> items;
    private final int gridWidth;
    private final int gridHeight;
    private final int selected;
    private final int tint;
    private int topPad = TOP_PAD_AFTER_TITLE;

    public ClientItemContentsTooltip(ItemContentsTooltip tooltip) {
        this.items = tooltip.items();
        this.gridWidth = tooltip.gridWidth();
        this.gridHeight = tooltip.gridHeight();
        this.selected = tooltip.selected();
        this.tint = tooltip.tint();
    }

    public void setAfterTitle(boolean afterTitle) {
        this.topPad = afterTitle ? TOP_PAD_AFTER_TITLE : TOP_PAD_AFTER_LINE;
    }

    @Override
    public int getWidth(Font font) {
        return this.gridWidth * SLOT_SIZE + 2 * BORDER;
    }

    @Override
    public int getHeight(Font font) {
        return this.gridHeight * SLOT_SIZE + 2 * BORDER + this.topPad + BOTTOM_PAD;
    }

    @Override
    public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor graphics) {
        int startX = x + (width - this.getWidth(font)) / 2;
        int startY = y + this.topPad;

        //#if MC<26.4
        //$$var pipeline = RenderPipelines.GUI_TEXTURED;
        //#else
        var pipeline = GuiPipeline.TEXTURED;
        //#endif

        int color = this.tint == -1 ? -1 : ARGB.opaque(this.tint);
        graphics.blitSprite(pipeline,
            BACKGROUND,
            startX,
            startY,
            this.getWidth(font),
            this.gridHeight * SLOT_SIZE + 2 * BORDER,
            color
        );

        for (int row = 0; row < this.gridHeight; row++) {
            for (int col = 0; col < this.gridWidth; col++) {
                int slotX = startX + BORDER + col * SLOT_SIZE;
                int slotY = startY + BORDER + row * SLOT_SIZE;
                graphics.blitSprite(pipeline, SLOT, slotX, slotY, SLOT_SIZE, SLOT_SIZE);

                int index = row * this.gridWidth + col;
                if (index < this.items.size()) {
                    ItemStack stack = this.items.get(index);
                    if (!stack.isEmpty()) {
                        graphics.item(stack, slotX + 1, slotY + 1, index);
                        graphics.itemDecorations(font, stack, slotX + 1, slotY + 1);
                    }
                }
            }
        }

        int hov = TooltipHover.hover(startX + BORDER, startY + BORDER, gridWidth, gridHeight, items);
        int selected = hov >= 0 ? hov : this.selected;

        if (selected >= 0 && selected < this.gridWidth * this.gridHeight) {
            int col = selected % this.gridWidth;
            int row = selected / this.gridWidth;
            int slotX = startX + BORDER + col * SLOT_SIZE;
            int slotY = startY + BORDER + row * SLOT_SIZE;
            graphics.blitSprite(pipeline, SELECTION, slotX - 3, slotY - 3, 24, 24);
        }
    }
}
