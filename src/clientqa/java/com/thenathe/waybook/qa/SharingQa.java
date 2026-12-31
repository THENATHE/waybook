package com.thenathe.waybook.qa;

import com.mojang.blaze3d.platform.InputConstants;
import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.WaybookConfig;
import com.thenathe.waybook.client.map.AtlasView;
import com.thenathe.waybook.item.AtlasItem;
import com.thenathe.waybook.item.AtlasStorage;
import com.thenathe.waybook.item.MapPrinter;
import com.thenathe.waybook.item.Sharing;
import com.thenathe.waybook.item.WaybookItems;
import com.thenathe.waybook.mark.Mark;
import com.thenathe.waybook.survey.Layers;
import com.thenathe.waybook.survey.StoredMaps;
import com.thenathe.waybook.survey.Survey;
import com.thenathe.waybook.survey.TileGroup;
import com.thenathe.waybook.survey.TileKey;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** Quills, banners, the maps in an atlas, keeping it on death, and what a client keeps of a server's map. */
final class SharingQa {
    private final WaybookQa qa;

    SharingQa(WaybookQa qa) {
        this.qa = qa;
    }

    void look() {
        qa.command("gamemode survival @p");
        qa.command("effect give @p minecraft:resistance infinite 255 true");
        qa.command("clear @p");
        qa.command("give @p waybook:atlas");
        qa.context.waitTicks(150);
        quill();
        banners();
        inventory();
        prints();
        fullAtlas();
        keptOnDeath();
    }

    private static ItemStack quill(String name) {
        ItemStack quill = new ItemStack(WaybookItems.QUILL_ITEM);
        if (!name.isEmpty()) {
            quill.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        }
        return quill;
    }

    private boolean hasButton(String label) {
        return qa.context.computeOnClient(client -> client.gui.screen() != null && client.gui.screen().children().stream()
                .anyMatch(child -> child instanceof Button button && button.getMessage().getString().equals(label)));
    }

    private void openMap() {
        qa.context.getInput().pressKey(InputConstants.KEY_M);
        qa.context.waitTicks(20);
    }

    private void closeScreen() {
        qa.context.runOnClient(client -> client.gui.setScreen(null));
        qa.context.waitTicks(3);
    }

    private static int explored(Survey survey) {
        int tiles = 0;
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) {
                tiles += survey.tile(new TileKey(Level.OVERWORLD, Layers.SURFACE, 0, x, z)) != null ? 1 : 0;
            }
        }
        return tiles;
    }

    private void quill() {
        qa.onServer(player -> {
            ItemStack crafted = WaybookQa.craft(player, List.of(new ItemStack(Items.FEATHER), new ItemStack(Items.INK_SAC), ItemStack.EMPTY));
            qa.check("a quill can be crafted", crafted.is(WaybookItems.QUILL_ITEM), crafted);
            // Someone else on the server who has the same quill, written differently.
            ItemStack other = new ItemStack(WaybookItems.ATLAS);
            AtlasItem.setQuill(other, quill("  the CREW"));
            AtlasStorage.settle(other, player.level());
            BlockPos pos = player.blockPosition();
            AtlasStorage.shown(other).putMark(new Mark(java.util.UUID.randomUUID(), Mark.Kind.PIN, player.level().dimension(), pos.getX() + 20, 64, pos.getZ() - 20,
                    Mark.PIN_ICON, 0x40A040, "Their base", true, new java.util.UUID(0, 5)));
            player.getInventory().add(quill("The Crew"));
        });
        openMap();
        qa.check("without a quill the map says Personal", hasButton("Personal"), "");
        qa.shot("q1-personal");
        qa.press("Personal");
        qa.context.waitTicks(60);
        qa.check("with a named one it says its name", hasButton("Private: The Crew"), "");
        qa.check("the others' public mark shows", AtlasView.marks().stream().anyMatch(mark -> mark.name().equals("Their base")), AtlasView.marks());
        qa.shot("q2-named");
        qa.cursor(250, 200);
        qa.context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        qa.context.waitTicks(5);
        qa.context.getInput().typeChars("Ours");
        qa.press("Private");
        qa.shot("q3-public-mark");
        qa.press("Save");
        qa.context.waitTicks(10);
        qa.onServer(player -> {
            ItemStack atlas = AtlasItem.findActive(player);
            Survey group = AtlasStorage.shown(atlas);
            qa.check("the atlas writes in the group's map", group != AtlasStorage.own(atlas) && explored(group) > 0, explored(group));
            qa.check("a public mark goes to the group", group.marks().stream().anyMatch(mark -> mark.name().equals("Ours") && mark.creator().equals(player.getUUID())), group.marks());
        });
        qa.press("Private: The Crew");
        qa.check("a click alone leaves the quill in", hasButton("Private: The Crew"), "");
        qa.onServer(player -> AtlasItem.findActive(player).set(WaybookItems.QUILL_MOVED, player.level().getGameTime()));
        qa.context.waitTicks(5);
        qa.context.getInput().holdShift();
        qa.press("Private: The Crew");
        qa.context.getInput().releaseShift();
        qa.context.waitTicks(20);
        qa.check("right after a change it stays in, even with Shift", hasButton("Private: The Crew"), "");
        qa.shot("q3-quill-wait");
        qa.context.waitTicks(200);
        qa.context.getInput().holdShift();
        qa.press("Private: The Crew");
        qa.context.getInput().releaseShift();
        qa.context.waitTicks(60);
        qa.check("with Shift it comes out", hasButton("Personal"), "");
        qa.onServer(player -> {
            ItemStack atlas = AtlasItem.findActive(player);
            Survey own = AtlasStorage.own(atlas);
            qa.check("the atlas keeps what the group knew", explored(own) > 0 && own.marks().stream().filter(mark -> Set.of("Ours", "Their base").contains(mark.name())).count() == 2, own.marks());
            qa.check("the quill is back in the inventory", player.getInventory().countItem(WaybookItems.QUILL_ITEM) == 1, "");
        });
        closeScreen();
    }

    private void banners() {
        BlockPos pos = qa.feet().offset(2, 0, 2);
        qa.command("setblock " + WaybookQa.at(pos) + " red_banner{CustomName:\"Lighthouse\"}");
        qa.command("setblock " + WaybookQa.at(pos.offset(2, 0, 0)) + " blue_banner");
        qa.context.waitTicks(20);
        openMap();
        qa.check("a named banner is on the map without doing anything", AtlasView.marks().stream().anyMatch(mark -> mark.name().equals("Lighthouse")), AtlasView.marks());
        qa.check("one without a name isn't", AtlasView.marks().stream().filter(mark -> mark.kind() == Mark.Kind.BANNER).count() == 1, "");
        qa.shot("q4-banner");
        closeScreen();
        qa.command("setblock " + WaybookQa.at(pos) + " air");
        qa.command("setblock " + WaybookQa.at(pos.offset(2, 0, 0)) + " air");
        qa.context.waitTicks(20);
        qa.onServer(player -> qa.check("it goes with the banner", Waybook.surveys().banners().marks().stream().noneMatch(mark -> mark.name().equals("Lighthouse")), ""));
    }

    /** The middle of a slot of the player's own screen, in slots from its first one. */
    private void pointAtHotbar(int slot) {
        int left = qa.context.computeOnClient(client -> (client.gui.screen().width - 176) / 2);
        int top = qa.context.computeOnClient(client -> (client.gui.screen().height - 166) / 2);
        qa.cursor(left + 16 + 18 * slot, top + 150);
    }

    private void click(int slot, int button) {
        pointAtHotbar(slot);
        qa.context.getInput().pressMouse(button);
        qa.context.waitTicks(6);
    }

    private void shiftRightClickAtlas() {
        qa.context.runOnClient(client -> client.gameMode.handleContainerInput(client.player.containerMenu.containerId, 36, 1, ContainerInput.QUICK_MOVE, client.player));
        qa.context.waitTicks(6);
    }

    private void inventory() {
        qa.onServer(player -> {
            ItemStack atlas = AtlasItem.findActive(player).copy();
            AtlasItem.setQuill(atlas, ItemStack.EMPTY);
            player.getInventory().clearContent();
            // Without its quill's group, and as if that was long ago.
            AtlasStorage.settle(atlas, player.level());
            atlas.remove(WaybookItems.QUILL_MOVED);
            player.getInventory().setItem(0, atlas);
            player.getInventory().setItem(1, quill(""));
            player.getInventory().setItem(2, new ItemStack(Items.MAP, 40));
            player.getInventory().setItem(3, net.minecraft.world.item.MapItem.create(player.level(), player.getBlockX(), player.getBlockZ(), (byte) 1, true, false));
        });
        qa.context.waitTicks(5);
        qa.context.runOnClient(client -> client.gui.setScreen(new InventoryScreen(client.player)));
        qa.context.waitTicks(5);
        for (int slot = 1; slot <= 3; slot++) {
            click(slot, InputConstants.MOUSE_BUTTON_LEFT);
            click(0, InputConstants.MOUSE_BUTTON_LEFT);
        }
        qa.shot("q5-atlas-tooltip");
        qa.onServer(player -> {
            ItemStack atlas = player.getInventory().getItem(0);
            AtlasMapsCheck count = AtlasMapsCheck.of(atlas);
            qa.check("clicking puts a quill, empty maps and a map in", atlas.has(WaybookItems.QUILL) && count.filled() == 1 && count.empty() == 40, count);
            qa.check("nothing is left over", player.getInventory().getItem(1).isEmpty() && player.getInventory().getItem(2).isEmpty()
                    && player.getInventory().getItem(3).isEmpty() && player.containerMenu.getCarried().isEmpty(), player.containerMenu.getCarried());
            qa.check("an unnamed quill is the public one", Sharing.of(atlas).kind() == Sharing.Kind.PUBLIC, "");
        });
        click(0, InputConstants.MOUSE_BUTTON_RIGHT);
        qa.onServer(player -> qa.check("a right click takes the last map out, not the quill", player.containerMenu.getCarried().is(Items.FILLED_MAP)
                && player.getInventory().getItem(0).has(WaybookItems.QUILL), player.containerMenu.getCarried()));
        qa.check("the client sees it on the pointer", qa.context.computeOnClient(client -> client.player.containerMenu.getCarried().is(Items.FILLED_MAP)), "");
        click(3, InputConstants.MOUSE_BUTTON_LEFT);
        // The test's mouse doesn't tell the screen about Shift, so this is what the screen would do.
        shiftRightClickAtlas();
        qa.onServer(player -> qa.check("it doesn't come out right after it went in", player.containerMenu.getCarried().isEmpty()
                && player.getInventory().getItem(0).has(WaybookItems.QUILL), player.containerMenu.getCarried()));
        qa.context.waitTicks(200);
        shiftRightClickAtlas();
        qa.onServer(player -> qa.check("Shift and a right click takes the quill out", player.containerMenu.getCarried().is(WaybookItems.QUILL_ITEM)
                && !player.getInventory().getItem(0).has(WaybookItems.QUILL), player.containerMenu.getCarried()));
        click(1, InputConstants.MOUSE_BUTTON_LEFT);
        closeScreen();
    }

    private record AtlasMapsCheck(int filled, int empty) {
        private static AtlasMapsCheck of(ItemStack atlas) {
            StoredMaps stored = AtlasStorage.own(atlas).storedMaps();
            return new AtlasMapsCheck(stored.maps().size(), stored.empty());
        }
    }

    private void prints() {
        qa.onServer(player -> {
            ItemStack atlas = AtlasItem.findActive(player);
            TileKey tile = TileKey.at(player.level().dimension(), Layers.SURFACE, 3, player.getBlockX(), player.getBlockZ());
            int before = AtlasMapsCheck.of(atlas).empty();
            for (int time = 0; time < 3; time++) {
                MapPrinter.print(player, atlas, tile, 1, 1, time == 2);
            }
            Set<Object> ids = new HashSet<>();
            int maps = 0;
            for (ItemStack stack : player.getInventory()) {
                if (stack.is(Items.FILLED_MAP) && player.level().getMapData(stack.get(DataComponents.MAP_ID)).scale == 3) {
                    ids.add(stack.get(DataComponents.MAP_ID));
                    maps += stack.getCount();
                }
            }
            qa.check("printing again gives the same map, and a finished one a new", maps == 3 && ids.size() == 2, maps + " maps, " + ids);
            qa.check("the empty maps in the atlas pay for it", AtlasMapsCheck.of(atlas).empty() == before - 3, AtlasMapsCheck.of(atlas));
        });
    }

    private void fullAtlas() {
        qa.onServer(player -> {
            ItemStack atlas = AtlasItem.findActive(player);
            StoredMaps stored = AtlasStorage.own(atlas).storedMaps();
            ItemStack map = net.minecraft.world.item.MapItem.create(player.level(), player.getBlockX() + 500, player.getBlockZ(), (byte) 0, true, false);
            while (stored.count() < StoredMaps.MOST - 1) {
                stored.add(com.thenathe.waybook.survey.MapImport.describe(net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(map), player.level()));
            }
            ItemStack two = map.copyWithCount(2);
            AtlasItem.putIn(atlas, two, player);
            qa.check("an atlas is full at 16383 maps", stored.isFull() && two.getCount() == 1, stored.count());
            long start = System.nanoTime();
            Waybook.surveys().saveWithPlayer(AtlasItem.ids(player));
            double milliseconds = (System.nanoTime() - start) / 1e6;
            qa.check("saving a full atlas takes less than a tick", milliseconds < 50, milliseconds + " ms");
        });
        openMap();
        qa.press("Maps");
        qa.context.waitTicks(60);
        qa.check("the client knows all of them", AtlasView.storedMaps().size() + AtlasView.emptyMaps() == StoredMaps.MOST, AtlasView.storedMaps().size());
        qa.shot("q6-full-atlas");
        qa.press("Maps");
        closeScreen();
    }

    void dieOften() {
        qa.command("gamemode survival @p");
        qa.command("gamerule keep_inventory false");
        qa.command("gamerule immediate_respawn true");
        qa.command("give @p waybook:atlas");
        WaybookConfig.get().keepAtlasOnDeath = true;
        for (int time = 1; time <= 12; time++) {
            qa.context.waitTicks(5);
            qa.command("kill @p");
            qa.context.waitTicks(30);
            int round = time;
            qa.onServer(player -> qa.check("the atlas stays, death " + round, !AtlasItem.findActive(player).isEmpty(), "health " + player.getHealth() + ", " + player.getInventory().getItem(0)));
        }
        WaybookConfig.get().keepAtlasOnDeath = false;
        diesWithoutTheAtlas();
    }

    /** The first death here drops the atlas, and the second is none of its business any more. */
    private void diesWithoutTheAtlas() {
        UUID[] atlas = new UUID[1];
        int[] marked = new int[1];
        qa.onServer(player -> atlas[0] = AtlasItem.findActive(player).get(WaybookItems.ATLAS_ID));
        qa.command("kill @p");
        qa.command("kill @e[type=item]");
        qa.context.waitTicks(30);
        qa.onServer(player -> marked[0] = deathMarks(atlas[0]));
        qa.command("kill @p");
        qa.context.waitTicks(30);
        qa.onServer(player -> qa.check("a death without the atlas isn't marked in it", marked[0] > 0 && deathMarks(atlas[0]) == marked[0],
                marked[0] + " before, " + deathMarks(atlas[0]) + " after"));
    }

    private static int deathMarks(UUID atlas) {
        return (int) Waybook.surveys().get(atlas).marks().stream().filter(mark -> mark.kind() == Mark.Kind.DEATH).count();
    }

    private void keptOnDeath() {
        WaybookConfig.get().keepAtlasOnDeath = true;
        qa.command("gamerule keep_inventory false");
        qa.command("gamerule immediate_respawn true");
        qa.command("give @p diamond");
        qa.command("kill @p");
        qa.context.waitTicks(60);
        qa.onServer(player -> {
            ItemStack atlas = AtlasItem.findActive(player);
            qa.check("the atlas stays after a death and other things don't", !atlas.isEmpty() && player.getInventory().countItem(Items.DIAMOND) == 0, atlas + ", health " + player.getHealth() + ", " + player.getInventory().getItem(0));
            qa.check("its maps are still in it", !atlas.isEmpty() && AtlasStorage.own(atlas).storedMaps().isFull(), "");
        });
        WaybookConfig.get().keepAtlasOnDeath = false;
        qa.command("kill @p");
        qa.context.waitTicks(60);
        qa.onServer(player -> qa.check("with the setting off it is lost like the rest", AtlasItem.findActive(player).isEmpty(), ""));
        qa.command("gamemode creative @p");
    }

    // On a server

    void server() {
        try (TestDedicatedServerContext server = qa.context.worldBuilder().createServer()) {
            try (TestDedicatedServerConnection connection = server.connect()) {
                qa.context.waitTicks(40);
                server.runCommand("give @a waybook:atlas");
                qa.context.waitTicks(250);
                qa.shot("q7-server-first-visit");
            }
            qa.context.waitTicks(20);
            List<Path> files = cacheFiles();
            qa.check("the client keeps the server's map in files", !files.isEmpty(), files.size());
            byte[] before = colorsIn(files.getFirst());
            spoil(files.getFirst());
            qa.check("one of them was changed for the test", !java.util.Arrays.equals(before, colorsIn(files.getFirst())), files.getFirst());
            try (TestDedicatedServerConnection connection = server.connect()) {
                qa.context.waitTicks(15);
                qa.shot("q8-server-second-visit");
                qa.context.waitTicks(220);
            }
            qa.context.waitTicks(20);
            byte[] after = colorsIn(files.getFirst());
            qa.check("only the rows that differ are sent again and the file is right again", differences(before, after) < 128 * 16, differences(before, after));
        }
    }

    private static List<Path> cacheFiles() {
        try (Stream<Path> paths = Files.walk(Path.of("waybook-cache"))) {
            return paths.filter(path -> path.toString().endsWith(".tiles") && path.toString().contains("scale0")).toList();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static byte[] colorsIn(Path file) {
        byte[] content = bytesOf(file);
        if (content[0] != 0x1f) {
            return content;
        }
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(content))) {
            return in.readAllBytes();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static byte[] bytesOf(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** Every other strip of every tile in the file gets the wrong color. */
    private static void spoil(Path file) {
        try {
            byte[] content = colorsIn(file);
            TileGroup group = TileGroup.read(content, 0);
            for (int index = 0; index < 16; index++) {
                var tile = group.get(index % 4, index / 4);
                for (int pixel = 0; tile != null && pixel < 128 * 128; pixel++) {
                    if (pixel / 1024 % 2 == 0) {
                        tile.colors()[pixel] = 114;
                    }
                }
            }
            Files.write(file, group.write());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static int differences(byte[] first, byte[] second) {
        int count = Math.abs(first.length - second.length);
        for (int index = 0; index < Math.min(first.length, second.length); index++) {
            count += first[index] != second[index] ? 1 : 0;
        }
        return count;
    }
}
