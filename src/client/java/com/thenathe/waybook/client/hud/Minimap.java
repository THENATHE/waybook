package com.thenathe.waybook.client.hud;

import com.thenathe.waybook.client.ClientSettings;
import com.thenathe.waybook.client.map.AtlasView;
import com.thenathe.waybook.client.map.MapCanvas;
import com.thenathe.waybook.client.map.MapIcons;
import com.thenathe.waybook.item.WaybookItems;
import com.thenathe.waybook.mark.Mark;
import com.thenathe.waybook.survey.Layers;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** The map in a corner of the screen while the player has an atlas. */
public final class Minimap implements HudElement {
    private static final int MARGIN = 6;
    private static final int FRAME_DARK = 0xFF3B2A1A;
    private static final int FRAME_LIGHT = 0xFF8A6844;
    private static final int HOSTILE = 0xFFE04040;
    private static final int PEACEFUL = 0xFF50C050;
    private static final int PLAYER_DOT = 0xFFFFFFFF;
    private static final int CREATURE_HEIGHT_RANGE = 24;
    private static final int EFFECT_ROW = 26;

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientSettings settings = ClientSettings.get();
        if (player == null || !settings.showsMinimap() || minecraft.gui.screen() instanceof MapOnScreen || minecraft.debugEntries.isOverlayVisible()) {
            return;
        }
        ItemStack atlas = settings.minimapWhen().findAtlas(player);
        if (!atlas.has(WaybookItems.ATLAS_ID)) {
            return;
        }
        AtlasView.show(atlas);

        int size = settings.minimapSize();
        int left = settings.minimapCorner().isRight() ? graphics.guiWidth() - size - MARGIN : MARGIN;
        int textLines = (settings.minimapCoordinates() ? 1 : 0) + (settings.minimapBiome() ? 1 : 0);
        int top = settings.minimapCorner().isTop()
                ? MARGIN + (settings.minimapCorner().isRight() ? effectRows(player) * EFFECT_ROW : 0)
                : graphics.guiHeight() - size - MARGIN - textLines * minecraft.font.lineHeight;
        float partialTicks = graphics.partialTicks();
        double x = player.getX(partialTicks);
        double z = player.getZ(partialTicks);
        double facing = Math.toRadians(player.getViewYRot(partialTicks) + 180);
        MapCanvas canvas = new MapCanvas(left, top, size, size, player.level().dimension(), Layers.at(player.level(), player.getBlockY()),
                x, z, settings.minimapBlocksPerPixel(), settings.minimapTurns() ? -facing : 0);

        graphics.fill(left - 3, top - 3, left + size + 3, top + size + 3, FRAME_DARK);
        graphics.fill(left - 2, top - 2, left + size + 2, top + size + 2, FRAME_LIGHT);
        graphics.fill(left - 1, top - 1, left + size + 1, top + size + 1, FRAME_DARK);
        canvas.draw(graphics);
        drawOnMap(graphics, canvas, player, settings);
        MapIcons.draw(graphics, MapIcons.PLAYER, 0xFFFFFF, left + size / 2.0, top + size / 2.0, 1, settings.minimapTurns() ? 0 : facing);
        drawTexts(graphics, player, settings, left + size / 2, top + size + 5);
    }

    /** Vanilla shows good effects in one row at the top right and bad ones in another below. */
    private static int effectRows(LocalPlayer player) {
        boolean good = false;
        boolean bad = false;
        for (MobEffectInstance effect : player.getActiveEffects()) {
            if (effect.showIcon()) {
                good |= effect.getEffect().value().isBeneficial();
                bad |= !effect.getEffect().value().isBeneficial();
            }
        }
        return bad ? 2 : good ? 1 : 0;
    }

    private static void drawOnMap(GuiGraphicsExtractor graphics, MapCanvas canvas, LocalPlayer player, ClientSettings settings) {
        graphics.enableScissor(canvas.left, canvas.top, canvas.left + canvas.width, canvas.top + canvas.height);
        if (settings.minimapCreatures()) {
            drawCreatures(graphics, canvas, player);
        }
        for (Mark mark : AtlasView.marks()) {
            if (mark.dimension() == player.level().dimension()) {
                drawMark(graphics, canvas, mark, settings);
            }
        }
        AtlasView.holders().stream().filter(holder -> holder.dimension() == player.level().dimension()).forEach(holder ->
                MapIcons.drawHead(graphics, holder, canvas.screenX(holder.x(), holder.z()), canvas.screenY(holder.x(), holder.z())));
        graphics.disableScissor();
    }

    /** A tracked mark that is off the map stays at its edge, in its direction. */
    private static void drawMark(GuiGraphicsExtractor graphics, MapCanvas canvas, Mark mark, ClientSettings settings) {
        double x = canvas.screenX(mark.x() + 0.5, mark.z() + 0.5);
        double y = canvas.screenY(mark.x() + 0.5, mark.z() + 0.5);
        double middleX = canvas.left + canvas.width / 2.0;
        double middleY = canvas.top + canvas.height / 2.0;
        double reach = canvas.width / 2.0 - 5;
        double distance = Math.max(Math.abs(x - middleX), Math.abs(y - middleY));
        if (settings.isTracked(mark.id())) {
            if (distance > reach) {
                x = middleX + (x - middleX) * reach / distance;
                y = middleY + (y - middleY) * reach / distance;
            }
            float pulse = 1 + 0.15F * (float) Math.sin(Util.getMillis() / 200.0);
            MapIcons.draw(graphics, mark, x, y, pulse);
        } else if (settings.minimapMarks() && distance < reach + 10) {
            MapIcons.draw(graphics, mark, x, y, 0.75F);
        }
    }

    private static void drawCreatures(GuiGraphicsExtractor graphics, MapCanvas canvas, LocalPlayer player) {
        for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
            if (entity instanceof LivingEntity creature && entity != player && !entity.isInvisibleTo(player)
                    && Math.abs(entity.getY() - player.getY()) < CREATURE_HEIGHT_RANGE) {
                int x = (int) Math.round(canvas.screenX(entity.getX(), entity.getZ()));
                int y = (int) Math.round(canvas.screenY(entity.getX(), entity.getZ()));
                int color = creature instanceof Player ? PLAYER_DOT : creature instanceof Enemy ? HOSTILE : PEACEFUL;
                graphics.fill(x - 1, y - 1, x + 1, y + 1, color);
            }
        }
    }

    private static void drawTexts(GuiGraphicsExtractor graphics, LocalPlayer player, ClientSettings settings, int middle, int top) {
        var font = Minecraft.getInstance().font;

        if (settings.minimapCoordinates()) {
            graphics.centeredText(font, player.getBlockX() + ", " + player.getBlockY() + ", " + player.getBlockZ(), middle, top, 0xFFFFFFFF);
        }
        if (settings.minimapBiome()) {
            player.level().getBiome(player.blockPosition()).unwrapKey().ifPresent(biome -> {
                String name = Util.makeDescriptionId("biome", biome.identifier());
                graphics.centeredText(font, Component.translatable(name), middle, top + (settings.minimapCoordinates() ? font.lineHeight : 0), 0xFFD8D8D8);
            });
        }
    }
}
