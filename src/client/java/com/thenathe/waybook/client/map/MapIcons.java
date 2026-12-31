package com.thenathe.waybook.client.map;

import com.thenathe.waybook.mark.Mark;
import com.thenathe.waybook.network.WaybookPayloads.Holder;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Draws the small pictures on the map: vanilla's own map icons and Waybook's, which are in the same texture atlas. */
public final class MapIcons {
    public static final Identifier PLAYER = Identifier.withDefaultNamespace("player");
    /** What a mark can look like. Players and frames are left out, since those stand for something real. */
    public static final List<Identifier> CHOICES = Stream.concat(
            Stream.of(Mark.PIN_ICON, Mark.DEATH_ICON),
            Stream.of("target_x", "red_x", "target_point", "plains_village", "desert_village", "savanna_village", "snowy_village", "taiga_village",
                    "woodland_mansion", "ocean_monument", "jungle_temple", "swamp_hut", "desert_pyramid", "ancient_city", "trial_chambers",
                    "mineshaft", "abandoned_camp", "warm_ocean_ruins").map(Identifier::withDefaultNamespace)).toList();
    private static final int SIZE = 8;
    private static final int HEAD_EDGE = 0xFF1C1C1C;

    private MapIcons() {
    }

    /** @param rotation clockwise, in radians */
    public static void draw(GuiGraphicsExtractor graphics, Identifier icon, int rgb, double x, double y, float scale, double rotation) {
        TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.MAP_DECORATIONS);
        graphics.pose().pushMatrix();
        graphics.pose().translate((float) x, (float) y);
        graphics.pose().rotate((float) rotation);
        graphics.pose().scale(scale, scale);
        graphics.blitSprite(GuiPipeline.TEXTURED, atlas.getSprite(icon), -SIZE / 2, -SIZE / 2, SIZE, SIZE, 0xFF000000 | rgb);
        graphics.pose().popMatrix();
    }

    public static void draw(GuiGraphicsExtractor graphics, Mark mark, double x, double y, float scale) {
        draw(graphics, mark.icon(), mark.icon().equals(Mark.PIN_ICON) ? mark.color() : 0xFFFFFF, x, y, scale, 0);
    }

    /** The face of someone else on the map, or an ordinary marker as long as the client doesn't know them. */
    public static void drawHead(GuiGraphicsExtractor graphics, Holder holder, double x, double y) {
        PlayerInfo player = Minecraft.getInstance().getConnection().getPlayerInfo(holder.player());
        if (player == null) {
            draw(graphics, PLAYER, 0xA0D0FF, x, y, 1, 0);
            return;
        }
        int left = (int) Math.round(x) - SIZE / 2;
        int top = (int) Math.round(y) - SIZE / 2;
        graphics.fill(left - 1, top - 1, left + SIZE + 1, top + SIZE + 1, HEAD_EDGE);
        PlayerFaceExtractor.extractRenderState(graphics, player.getSkin(), left, top, SIZE);
    }

    /** The name, or what the mark is if it has none. */
    public static Component nameOf(Mark mark) {
        if (mark.kind() == Mark.Kind.DEATH) {
            return Component.translatable("waybook.mark.death", mark.name());
        }
        if (!mark.name().isEmpty()) {
            return Component.literal(mark.name());
        }
        return switch (mark.kind()) {
            case BANNER -> Component.translatable("waybook.mark.banner");
            case FROM_MAP -> Component.translatable("waybook.mark.from_map");
            default -> Component.translatable("waybook.mark.pin");
        };
    }
}
