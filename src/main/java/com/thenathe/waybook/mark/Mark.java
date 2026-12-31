package com.thenathe.waybook.mark;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.item.Sharing;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;

/**
 * Something marked on the map.
 *
 * @param icon a sprite among the game's map icons, or {@link #PIN_ICON}
 * @param color of the pin, as RGB; the other icons have their own colors
 * @param isPublic whether everyone with the same quill sees it, once there is one in the atlas
 * @param creator who made it, or {@link Util#NIL_UUID} if nobody knows
 */
public record Mark(UUID id, Kind kind, ResourceKey<Level> dimension, int x, int y, int z, Identifier icon, int color, String name,
                   boolean isPublic, UUID creator) {
    public static final Identifier PIN_ICON = Waybook.id("pin");
    public static final Identifier DEATH_ICON = Waybook.id("grave");
    public static final int LONGEST_NAME = 64;

    public static final Codec<Mark> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.STRING_CODEC.fieldOf("id").forGetter(Mark::id),
            Kind.CODEC.fieldOf("kind").forGetter(Mark::kind),
            Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Mark::dimension),
            Codec.INT.fieldOf("x").forGetter(Mark::x),
            Codec.INT.fieldOf("y").forGetter(Mark::y),
            Codec.INT.fieldOf("z").forGetter(Mark::z),
            Identifier.CODEC.fieldOf("icon").forGetter(Mark::icon),
            Codec.INT.fieldOf("color").forGetter(Mark::color),
            Codec.STRING.fieldOf("name").forGetter(Mark::name),
            Codec.BOOL.optionalFieldOf("public", false).forGetter(Mark::isPublic),
            UUIDUtil.STRING_CODEC.optionalFieldOf("creator", Util.NIL_UUID).forGetter(Mark::creator)
    ).apply(instance, Mark::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, Mark> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Mark::id,
            ByteBufCodecs.VAR_INT.map(index -> Kind.values()[Math.clamp(index, 0, Kind.values().length - 1)], Kind::ordinal), Mark::kind,
            ResourceKey.streamCodec(Registries.DIMENSION), Mark::dimension,
            ByteBufCodecs.INT, Mark::x,
            ByteBufCodecs.VAR_INT, Mark::y,
            ByteBufCodecs.INT, Mark::z,
            Identifier.STREAM_CODEC, Mark::icon,
            ByteBufCodecs.INT, Mark::color,
            ByteBufCodecs.stringUtf8(4 * LONGEST_NAME), Mark::name,
            ByteBufCodecs.BOOL, Mark::isPublic,
            UUIDUtil.STREAM_CODEC, Mark::creator,
            Mark::new);

    public enum Kind implements StringRepresentable {
        /** Set by hand. */
        PIN("pin"),
        /** Stands for a banner in the world and goes when that does. */
        BANNER("banner"),
        /** Came with a map that was put in, such as a buried treasure. */
        FROM_MAP("map"),
        DEATH("death");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public Mark(UUID id, Kind kind, ResourceKey<Level> dimension, int x, int y, int z, Identifier icon, int color, String name) {
        this(id, kind, dimension, x, y, z, icon, color, name, false, Util.NIL_UUID);
    }

    public Mark withLook(String newName, Identifier newIcon, int newColor) {
        return new Mark(id, kind, dimension, x, y, z, newIcon, newColor, newName, isPublic, creator);
    }

    public Mark sharedBy(boolean shared, UUID newCreator) {
        return new Mark(id, kind, dimension, x, y, z, icon, color, name, shared, newCreator);
    }

    /**
     * Banners change only with the banner. What is public under a quill without a name belongs to who made it; under a quill
     * with a name, everyone who has it is trusted with everything.
     */
    public boolean mayBeChangedBy(UUID player, boolean isOperator, Sharing sharing) {
        if (kind == Kind.BANNER) {
            return false;
        }
        return !isPublic || sharing.kind() != Sharing.Kind.PUBLIC || isOperator || creator.equals(player);
    }

    /** Only who made it can take a mark back from the others, or anyone could take it for themselves. */
    public boolean mayBeHiddenBy(UUID player, Sharing sharing) {
        return !isPublic || sharing.kind() == Sharing.Kind.PERSONAL || creator.equals(player);
    }

    public static String shorten(String name) {
        String trimmed = name.strip();
        return trimmed.length() <= LONGEST_NAME ? trimmed : trimmed.substring(0, LONGEST_NAME);
    }
}
