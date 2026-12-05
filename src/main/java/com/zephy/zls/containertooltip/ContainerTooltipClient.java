package com.zephy.zls.containertooltip;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback;

public class ContainerTooltipClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientTooltipComponentCallback.EVENT.register(data -> {
            if (data instanceof ItemContentsTooltip tooltip) {
                return new ClientItemContentsTooltip(tooltip);
            }
            return null;
        });

        ContentsTooltips.register(ContentsTooltips::fromCustomData);
    }
}
