package com.thenathe.waybook;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.thenathe.waybook.item.AtlasItem;
import com.thenathe.waybook.item.KeptAtlases;
import com.thenathe.waybook.item.Sharing;
import com.thenathe.waybook.item.WaybookItems;
import com.thenathe.waybook.network.AtlasLecterns;
import com.thenathe.waybook.network.Explorers;
import com.thenathe.waybook.network.Requests;
import com.thenathe.waybook.network.WaybookPayloads;
import com.thenathe.waybook.network.WaybookPayloads.OpenPayload;
import com.thenathe.waybook.network.WaybookPayloads.WorldPayload;
import com.thenathe.waybook.survey.SurveyStore;
import java.util.Objects;
import java.util.Optional;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ClientboundPlayChannelEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Waybook implements ModInitializer {
    public static final String MOD_ID = "waybook";
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final Logger LOGGER = LoggerFactory.getLogger("Waybook");

    private static @Nullable SurveyStore surveys;
    private static Explorers explorers = new Explorers();

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    /** The surveys of the world that runs. */
    public static SurveyStore surveys() {
        return Objects.requireNonNull(surveys, "no world is running");
    }

    public static Explorers explorers() {
        return explorers;
    }

    @Override
    public void onInitialize() {
        WaybookItems.register();
        WaybookPayloads.register();
        Requests.register();
        AtlasLecterns.register();
        KeptAtlases.register();

        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            surveys = new SurveyStore(server);
            explorers = new Explorers();
        });
        ServerLifecycleEvents.BEFORE_SAVE.register((server, flush, force) -> surveys().saveWithPlayers());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            if (surveys != null) {
                surveys.close();
                surveys = null;
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            server.getPlayerList().getPlayers().forEach(KeptAtlases::giveBack);
            explorers.tick(server);
            surveys().tick();
            surveys().banners().tick(server);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> {
            explorers.forget(listener.player);
            if (surveys != null) {
                surveys.saveWithPlayer(AtlasItem.ids(listener.player));
            }
        });
        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> {
            if (ServerPlayNetworking.canSend(listener, WorldPayload.TYPE)) {
                sender.sendPacket(new WorldPayload(surveys().worldId()));
            }
        });
        ClientboundPlayChannelEvents.REGISTER.register((listener, sender, server, channels) -> {
            if (channels.contains(WorldPayload.TYPE.id())) {
                sender.sendPacket(new WorldPayload(surveys().worldId()));
            }
        });
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register(Waybook::checkBanner);
        ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register(Waybook::checkBanner);
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer player) {
                explorers.markDeath(player);
            }
        });
    }

    private static void checkBanner(BlockEntity block, ServerLevel level) {
        if (block instanceof BannerBlockEntity && surveys != null) {
            surveys.banners().checkSoon(level, block.getBlockPos());
        }
    }

    /** Shows an atlas to a player, who has it on them unless a lectern is given. It must have been settled. */
    public static void open(ServerPlayer player, ItemStack atlas, @Nullable BlockPos lectern) {
        if (!ServerPlayNetworking.canSend(player, OpenPayload.TYPE)) {
            player.sendOverlayMessage(Component.literal("You need Waybook installed to read this"));
            return;
        }
        explorers.of(player).readAt(lectern);
        ServerPlayNetworking.send(player, new OpenPayload(atlas.get(WaybookItems.ATLAS_ID), AtlasItem.shownId(atlas), Sharing.of(atlas), Optional.ofNullable(lectern)));
    }
}
