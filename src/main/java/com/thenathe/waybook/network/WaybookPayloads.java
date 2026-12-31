package com.thenathe.waybook.network;

import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.item.Sharing;
import com.thenathe.waybook.mark.Mark;
import com.thenathe.waybook.survey.Tile;
import com.thenathe.waybook.survey.TileKey;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapId;

/** The messages between the server, which has the surveys, and the clients that look at them. */
public final class WaybookPayloads {
    /** The most of one kind that go in a message, so that none gets too large. */
    public static final int MOST_PER_MESSAGE = 500;
    /** The most tiles that a client can watch at once. */
    public static final int MOST_WATCHED = 1000;

    private WaybookPayloads() {
    }

    // To the client

    /** Which world this is, so that clients can find what they kept of it. */
    public record WorldPayload(UUID world) implements CustomPacketPayload {
        public static final Type<WorldPayload> TYPE = new Type<>(Waybook.id("world"));
        static final StreamCodec<RegistryFriendlyByteBuf, WorldPayload> CODEC =
                UUIDUtil.STREAM_CODEC.<RegistryFriendlyByteBuf>cast().map(WorldPayload::new, WorldPayload::world);

        @Override
        public Type<WorldPayload> type() {
            return TYPE;
        }
    }

    /**
     * Rows of a tile that changed since the client last heard of it. None at all means that what the client kept is right.
     *
     * @param survey the one that the tile is of
     * @param firstRows a bit for each of the upper 64 rows that are included
     * @param lastRows the same for the lower 64
     * @param colors the included rows one after another
     */
    public record TilePayload(UUID survey, TileKey tile, int revision, long firstRows, long lastRows, byte[] colors) implements CustomPacketPayload {
        public static final Type<TilePayload> TYPE = new Type<>(Waybook.id("tile"));
        static final StreamCodec<RegistryFriendlyByteBuf, TilePayload> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, TilePayload::survey,
                TileKey.STREAM_CODEC, TilePayload::tile,
                ByteBufCodecs.VAR_INT, TilePayload::revision,
                ByteBufCodecs.LONG, TilePayload::firstRows,
                ByteBufCodecs.LONG, TilePayload::lastRows,
                ByteBufCodecs.byteArray(TileKey.SIZE * TileKey.SIZE), TilePayload::colors,
                TilePayload::new);

        public boolean hasRow(int row) {
            return ((row < Long.SIZE ? firstRows : lastRows) >>> row % Long.SIZE & 1) != 0;
        }

        @Override
        public Type<TilePayload> type() {
            return TYPE;
        }
    }

    /** @param reset whether everything that was sent before is void */
    public record MarksPayload(UUID atlas, boolean reset, List<UUID> removed, List<Mark> added) implements CustomPacketPayload {
        public static final Type<MarksPayload> TYPE = new Type<>(Waybook.id("marks"));
        static final StreamCodec<RegistryFriendlyByteBuf, MarksPayload> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, MarksPayload::atlas,
                ByteBufCodecs.BOOL, MarksPayload::reset,
                UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()), MarksPayload::removed,
                Mark.STREAM_CODEC.apply(ByteBufCodecs.list()), MarksPayload::added,
                MarksPayload::new);

        @Override
        public Type<MarksPayload> type() {
            return TYPE;
        }
    }

    /**
     * What a map that is kept in the atlas shows, which its item doesn't say.
     *
     * @param number tells it from other copies of the same map
     */
    public record StoredMap(int number, MapId id, ResourceKey<Level> dimension, int scale, int centerX, int centerZ, boolean locked) {
        static final StreamCodec<RegistryFriendlyByteBuf, StoredMap> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, StoredMap::number,
                MapId.STREAM_CODEC, StoredMap::id,
                ResourceKey.streamCodec(Registries.DIMENSION), StoredMap::dimension,
                ByteBufCodecs.VAR_INT, StoredMap::scale,
                ByteBufCodecs.INT, StoredMap::centerX,
                ByteBufCodecs.INT, StoredMap::centerZ,
                ByteBufCodecs.BOOL, StoredMap::locked,
                StoredMap::new);
    }

    /** @param reset whether everything that was sent before is void */
    public record StoredMapsPayload(UUID atlas, boolean reset, List<Integer> removed, List<StoredMap> added, int empty) implements CustomPacketPayload {
        public static final Type<StoredMapsPayload> TYPE = new Type<>(Waybook.id("stored_maps"));
        static final StreamCodec<RegistryFriendlyByteBuf, StoredMapsPayload> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, StoredMapsPayload::atlas,
                ByteBufCodecs.BOOL, StoredMapsPayload::reset,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), StoredMapsPayload::removed,
                StoredMap.CODEC.apply(ByteBufCodecs.list()), StoredMapsPayload::added,
                ByteBufCodecs.VAR_INT, StoredMapsPayload::empty,
                StoredMapsPayload::new);

        @Override
        public Type<StoredMapsPayload> type() {
            return TYPE;
        }
    }

    /** Someone else whose quill has the same name. */
    public record Holder(UUID player, String name, ResourceKey<Level> dimension, int x, int z) {
        static final StreamCodec<RegistryFriendlyByteBuf, Holder> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Holder::player,
                ByteBufCodecs.STRING_UTF8, Holder::name,
                ResourceKey.streamCodec(Registries.DIMENSION), Holder::dimension,
                ByteBufCodecs.INT, Holder::x,
                ByteBufCodecs.INT, Holder::z,
                Holder::new);
    }

    public record HoldersPayload(List<Holder> holders) implements CustomPacketPayload {
        public static final Type<HoldersPayload> TYPE = new Type<>(Waybook.id("holders"));
        static final StreamCodec<RegistryFriendlyByteBuf, HoldersPayload> CODEC =
                Holder.CODEC.apply(ByteBufCodecs.list()).map(HoldersPayload::new, HoldersPayload::holders);

        @Override
        public Type<HoldersPayload> type() {
            return TYPE;
        }
    }

    /**
     * @param survey the one that the atlas shows
     * @param lectern where the atlas lies, if the player doesn't have it on them
     */
    public record OpenPayload(UUID atlas, UUID survey, Sharing sharing, Optional<BlockPos> lectern) implements CustomPacketPayload {
        public static final Type<OpenPayload> TYPE = new Type<>(Waybook.id("open"));
        static final StreamCodec<RegistryFriendlyByteBuf, OpenPayload> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, OpenPayload::atlas,
                UUIDUtil.STREAM_CODEC, OpenPayload::survey,
                Sharing.STREAM_CODEC, OpenPayload::sharing,
                BlockPos.STREAM_CODEC.apply(ByteBufCodecs::optional), OpenPayload::lectern,
                OpenPayload::new);

        @Override
        public Type<OpenPayload> type() {
            return TYPE;
        }
    }

    // To the server

    /**
     * @param revision the newest that the client has of the tile, or 0
     * @param strips for a tile that the client kept from an earlier visit, {@link Tile#stripHashes} of it
     */
    public record Watched(int scale, int x, int z, int revision, Optional<List<Integer>> strips) {
        static final StreamCodec<RegistryFriendlyByteBuf, Watched> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Watched::scale,
                ByteBufCodecs.VAR_INT, Watched::x,
                ByteBufCodecs.VAR_INT, Watched::z,
                ByteBufCodecs.VAR_INT, Watched::revision,
                ByteBufCodecs.<ByteBuf, Integer>list(Tile.STRIPS).apply(ByteBufCodecs.INT).apply(ByteBufCodecs::optional), Watched::strips,
                Watched::new);
    }

    /**
     * All the tiles that the client shows now. The server sends them and what changes in them until the next such message.
     *
     * @param survey the one that the client takes the atlas to show
     * @param fresh whether the client has just begun with this atlas and knows none of its marks and maps
     */
    public record WatchPayload(UUID atlas, UUID survey, boolean fresh, ResourceKey<Level> dimension, int layer, List<Watched> tiles) implements CustomPacketPayload {
        /** A message to the server can only have 32 KB, which that many of these among {@link #MOST_WATCHED} tiles still fit in. */
        public static final int MOST_WITH_STRIPS = 200;
        public static final Type<WatchPayload> TYPE = new Type<>(Waybook.id("watch"));
        static final StreamCodec<RegistryFriendlyByteBuf, WatchPayload> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, WatchPayload::atlas,
                UUIDUtil.STREAM_CODEC, WatchPayload::survey,
                ByteBufCodecs.BOOL, WatchPayload::fresh,
                ResourceKey.streamCodec(Registries.DIMENSION), WatchPayload::dimension,
                ByteBufCodecs.VAR_INT, WatchPayload::layer,
                Watched.CODEC.apply(ByteBufCodecs.list(MOST_WATCHED)), WatchPayload::tiles,
                WatchPayload::new);

        @Override
        public Type<WatchPayload> type() {
            return TYPE;
        }
    }

    /** Adds a mark or changes the one with the same id. */
    public record PutMarkPayload(UUID atlas, Mark mark) implements CustomPacketPayload {
        public static final Type<PutMarkPayload> TYPE = new Type<>(Waybook.id("put_mark"));
        static final StreamCodec<RegistryFriendlyByteBuf, PutMarkPayload> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, PutMarkPayload::atlas,
                Mark.STREAM_CODEC, PutMarkPayload::mark,
                PutMarkPayload::new);

        @Override
        public Type<PutMarkPayload> type() {
            return TYPE;
        }
    }

    public record RemoveMarkPayload(UUID atlas, UUID mark) implements CustomPacketPayload {
        public static final Type<RemoveMarkPayload> TYPE = new Type<>(Waybook.id("remove_mark"));
        static final StreamCodec<RegistryFriendlyByteBuf, RemoveMarkPayload> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, RemoveMarkPayload::atlas,
                UUIDUtil.STREAM_CODEC, RemoveMarkPayload::mark,
                RemoveMarkPayload::new);

        @Override
        public Type<RemoveMarkPayload> type() {
            return TYPE;
        }
    }

    /** Takes a map that is kept in the atlas out of it, or empty ones if none is named. */
    public record TakeMapPayload(UUID atlas, Optional<Integer> number) implements CustomPacketPayload {
        public static final Type<TakeMapPayload> TYPE = new Type<>(Waybook.id("take_map"));
        static final StreamCodec<RegistryFriendlyByteBuf, TakeMapPayload> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, TakeMapPayload::atlas,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs::optional), TakeMapPayload::number,
                TakeMapPayload::new);

        @Override
        public Type<TakeMapPayload> type() {
            return TYPE;
        }
    }

    /** Puts every map that the player carries in the atlas. */
    public record StoreMapsPayload(UUID atlas) implements CustomPacketPayload {
        public static final Type<StoreMapsPayload> TYPE = new Type<>(Waybook.id("store_maps"));
        static final StreamCodec<RegistryFriendlyByteBuf, StoreMapsPayload> CODEC =
                UUIDUtil.STREAM_CODEC.<RegistryFriendlyByteBuf>cast().map(StoreMapsPayload::new, StoreMapsPayload::atlas);

        @Override
        public Type<StoreMapsPayload> type() {
            return TYPE;
        }
    }

    /**
     * Makes real maps of a rectangle of tiles.
     *
     * @param first the north-western tile
     * @param finished whether the maps stay as they are now instead of following the atlas
     */
    public record PrintPayload(UUID atlas, TileKey first, int columns, int rows, boolean finished) implements CustomPacketPayload {
        public static final Type<PrintPayload> TYPE = new Type<>(Waybook.id("print"));
        static final StreamCodec<RegistryFriendlyByteBuf, PrintPayload> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, PrintPayload::atlas,
                TileKey.STREAM_CODEC, PrintPayload::first,
                ByteBufCodecs.VAR_INT, PrintPayload::columns,
                ByteBufCodecs.VAR_INT, PrintPayload::rows,
                ByteBufCodecs.BOOL, PrintPayload::finished,
                PrintPayload::new);

        @Override
        public Type<PrintPayload> type() {
            return TYPE;
        }
    }

    public record LockPayload(UUID atlas, boolean locked) implements CustomPacketPayload {
        public static final Type<LockPayload> TYPE = new Type<>(Waybook.id("lock"));
        static final StreamCodec<RegistryFriendlyByteBuf, LockPayload> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, LockPayload::atlas,
                ByteBufCodecs.BOOL, LockPayload::locked,
                LockPayload::new);

        @Override
        public Type<LockPayload> type() {
            return TYPE;
        }
    }

    /** Takes the quill out of the atlas, or puts the first one from the inventory in. */
    public record QuillPayload(UUID atlas, boolean out) implements CustomPacketPayload {
        public static final Type<QuillPayload> TYPE = new Type<>(Waybook.id("quill"));
        static final StreamCodec<RegistryFriendlyByteBuf, QuillPayload> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, QuillPayload::atlas,
                ByteBufCodecs.BOOL, QuillPayload::out,
                QuillPayload::new);

        @Override
        public Type<QuillPayload> type() {
            return TYPE;
        }
    }

    /** For those who could use the teleport command. */
    public record TeleportPayload(ResourceKey<Level> dimension, int layer, int x, int z) implements CustomPacketPayload {
        public static final Type<TeleportPayload> TYPE = new Type<>(Waybook.id("teleport"));
        static final StreamCodec<RegistryFriendlyByteBuf, TeleportPayload> CODEC = StreamCodec.composite(
                ResourceKey.streamCodec(Registries.DIMENSION), TeleportPayload::dimension,
                ByteBufCodecs.VAR_INT, TeleportPayload::layer,
                ByteBufCodecs.INT, TeleportPayload::x,
                ByteBufCodecs.INT, TeleportPayload::z,
                TeleportPayload::new);

        @Override
        public Type<TeleportPayload> type() {
            return TYPE;
        }
    }

    public record TakeFromLecternPayload(BlockPos lectern) implements CustomPacketPayload {
        public static final Type<TakeFromLecternPayload> TYPE = new Type<>(Waybook.id("take_from_lectern"));
        static final StreamCodec<RegistryFriendlyByteBuf, TakeFromLecternPayload> CODEC =
                BlockPos.STREAM_CODEC.<RegistryFriendlyByteBuf>cast().map(TakeFromLecternPayload::new, TakeFromLecternPayload::lectern);

        @Override
        public Type<TakeFromLecternPayload> type() {
            return TYPE;
        }
    }

    public static void register() {
        var toClient = PayloadTypeRegistry.clientboundPlay();
        toClient.register(WorldPayload.TYPE, WorldPayload.CODEC);
        toClient.register(TilePayload.TYPE, TilePayload.CODEC);
        toClient.register(MarksPayload.TYPE, MarksPayload.CODEC);
        toClient.register(StoredMapsPayload.TYPE, StoredMapsPayload.CODEC);
        toClient.register(HoldersPayload.TYPE, HoldersPayload.CODEC);
        toClient.register(OpenPayload.TYPE, OpenPayload.CODEC);
        var toServer = PayloadTypeRegistry.serverboundPlay();
        toServer.register(WatchPayload.TYPE, WatchPayload.CODEC);
        toServer.register(PutMarkPayload.TYPE, PutMarkPayload.CODEC);
        toServer.register(RemoveMarkPayload.TYPE, RemoveMarkPayload.CODEC);
        toServer.register(TakeMapPayload.TYPE, TakeMapPayload.CODEC);
        toServer.register(StoreMapsPayload.TYPE, StoreMapsPayload.CODEC);
        toServer.register(PrintPayload.TYPE, PrintPayload.CODEC);
        toServer.register(LockPayload.TYPE, LockPayload.CODEC);
        toServer.register(QuillPayload.TYPE, QuillPayload.CODEC);
        toServer.register(TeleportPayload.TYPE, TeleportPayload.CODEC);
        toServer.register(TakeFromLecternPayload.TYPE, TakeFromLecternPayload.CODEC);
    }
}
