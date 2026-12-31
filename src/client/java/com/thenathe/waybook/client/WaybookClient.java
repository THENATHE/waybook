package com.thenathe.waybook.client;

import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.client.hud.Minimap;
import com.thenathe.waybook.client.map.AtlasView;
import com.thenathe.waybook.client.map.TileCache;
import com.thenathe.waybook.client.screen.AtlasScreen;
import com.thenathe.waybook.network.WaybookPayloads.HoldersPayload;
import com.thenathe.waybook.network.WaybookPayloads.MarksPayload;
import com.thenathe.waybook.network.WaybookPayloads.OpenPayload;
import com.thenathe.waybook.network.WaybookPayloads.StoredMapsPayload;
import com.thenathe.waybook.network.WaybookPayloads.TilePayload;
import com.thenathe.waybook.network.WaybookPayloads.WorldPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;

public final class WaybookClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        WaybookKeys.register();
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Waybook.id("minimap"), new Minimap());
        ClientTickEvents.END_CLIENT_TICK.register(client -> AtlasView.tick());

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            AtlasView.leaveWorld();
            TileCache.closeFiles();
        });
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> AtlasTooltip.addTo(stack, lines));

        ClientPlayNetworking.registerGlobalReceiver(WorldPayload.TYPE, (payload, context) -> AtlasView.enterWorld(payload.world()));
        ClientPlayNetworking.registerGlobalReceiver(TilePayload.TYPE, (payload, context) -> AtlasView.receive(payload));
        ClientPlayNetworking.registerGlobalReceiver(MarksPayload.TYPE, (payload, context) -> AtlasView.receive(payload));
        ClientPlayNetworking.registerGlobalReceiver(HoldersPayload.TYPE, (payload, context) -> AtlasView.receiveHolders(payload.holders()));
        ClientPlayNetworking.registerGlobalReceiver(StoredMapsPayload.TYPE, (payload, context) -> AtlasView.receive(payload));
        ClientPlayNetworking.registerGlobalReceiver(OpenPayload.TYPE, (payload, context) ->
                context.client().gui.setScreen(new AtlasScreen(payload.atlas(), payload.survey(), payload.sharing(), payload.lectern().orElse(null), context.player())));
    }
}
