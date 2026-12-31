package com.thenathe.waybook.qa;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.WaybookConfig;
import com.thenathe.waybook.client.ClientSettings;
import com.thenathe.waybook.client.WaybookSettings;
import com.thenathe.waybook.client.map.AtlasView;
import com.thenathe.waybook.client.screen.AtlasScreen;
import com.thenathe.waybook.item.AtlasItem;
import com.thenathe.waybook.item.AtlasStorage;
import com.thenathe.waybook.item.WaybookItems;
import com.thenathe.waybook.mark.Mark;
import com.thenathe.waybook.survey.Layers;
import com.thenathe.waybook.survey.Sampler;
import com.thenathe.waybook.survey.TileKey;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** One walk through everything Waybook does, in a real world, and through Strongbox if it is there as well. */
public final class WaybookQa implements FabricClientGameTest {
    private final JsonArray checks = new JsonArray();
    ClientGameTestContext context;
    TestSingleplayerContext world;
    private TestWorldSave save;
    private int marksBefore;
    private boolean passed = true;

    @Override
    public void runTest(ClientGameTestContext context) {
        this.context = context;
        context.runOnClient(client -> client.options.pauseOnLostFocus = false);
        context.getInput().resizeWindow(1000, 640);
        String only = System.getProperty("waybook.qa.part", "");
        if (only.isEmpty() || only.equals("server")) {
            part("A server", () -> new SharingQa(this).server());
        }
        if (only.equals("server")) {
            return;
        }
        try (TestSingleplayerContext opened = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
            settings.setAllowCommands(true);
            settings.setSeed("waybook");
        }).create()) {
            world = opened;
            context.waitTicks(60);
            command("gamemode creative @a");
            command("time set noon");
            context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
            if (only.isEmpty() || only.equals("map")) {
                part("The map", this::map);
            }
            if (only.isEmpty() || only.equals("travel")) {
                part("Travel", this::travel);
            }
            if (only.isEmpty() || only.equals("sharing")) {
                part("Sharing", () -> new SharingQa(this).look());
            }
            if (only.equals("death")) {
                part("Dying often", () -> new SharingQa(this).dieOften());
            }
            if ((only.isEmpty() || only.equals("strongbox")) && FabricLoader.getInstance().isModLoaded("strongbox")) {
                part("Strongbox", () -> new StrongboxQa(this).look());
            }
            save = only.equals("strongbox") || only.equals("sharing") || only.equals("death") ? null : opened.getWorldSave();
        } catch (Throwable failure) {
            check("closed the world without an exception", false, failure);
            failure.printStackTrace();
        }
        if (save != null) {
            try (TestSingleplayerContext opened = save.open()) {
                world = opened;
                context.waitTicks(40);
                part("Coming back", this::comeBack);
            }
        }
    }

    private void part(String name, Runnable run) {
        try {
            run.run();
        } catch (Throwable failure) {
            check(name + " finished without an exception", false, failure);
            failure.printStackTrace();
        }
        context.runOnClient(client -> client.gui.setScreen(null));
    }

    void check(String name, boolean ok, Object detail) {
        JsonObject check = new JsonObject();
        check.addProperty("name", name);
        check.addProperty("passed", ok);
        check.addProperty("detail", String.valueOf(detail));
        checks.add(check);
        passed &= ok;
        JsonObject result = new JsonObject();
        result.addProperty("passed", passed);
        result.add("checks", checks);
        try {
            Files.writeString(Path.of("qa-result.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    void command(String command) {
        world.getServer().runCommand(command);
        context.waitTicks(2);
    }

    void onServer(Consumer<ServerPlayer> action) {
        world.getServer().runOnServer(server -> action.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    void fly() {
        context.runOnClient(client -> {
            client.player.getAbilities().flying = true;
            client.player.onUpdateAbilities();
        });
    }

    void shot(String name) {
        context.waitTicks(3);
        context.takeScreenshot(name);
    }

    BlockPos feet() {
        return context.computeOnClient(client -> client.player.blockPosition());
    }

    static String at(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    void use(BlockPos pos) {
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        context.runOnClient(client -> client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hit));
        context.waitTicks(10);
    }

    void press(String label) {
        AbstractWidget widget = context.computeOnClient(client -> client.gui.screen().children().stream()
                .filter(child -> child instanceof Button button && button.getMessage().getString().equals(label))
                .map(AbstractWidget.class::cast).findFirst().orElseThrow(() -> new AssertionError("no button says " + label)));
        cursor(widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(5);
    }

    void cursor(double x, double y) {
        double scale = context.computeOnClient(client -> (double) client.getWindow().getGuiScale());
        context.getInput().setCursorPos(x * scale, y * scale);
        context.waitTicks(2);
    }

    static ItemStack craft(ServerPlayer player, List<ItemStack> grid) {
        CraftingInput input = CraftingInput.of(3, grid.size() / 3, grid);
        RecipeHolder<CraftingRecipe> recipe = player.level().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, player.level()).orElse(null);
        return recipe == null ? ItemStack.EMPTY : recipe.value().assemble(input);
    }

    // Waybook

    private void map() {
        crafting();
        mapping();
        bigMap();
        marks();
        printing();
        storedMaps();
        rememberMarks();
    }

    private void travel() {
        command("give @p waybook:atlas");
        nether();
        lectern();
        death();
        settings();
        rememberMarks();
    }

    private void rememberMarks() {
        onServer(player -> marksBefore = Waybook.surveys().get(AtlasItem.findActive(player).get(WaybookItems.ATLAS_ID)).marks().size());
    }

    private void comeBack() {
        onServer(player -> {
            var survey = Waybook.surveys().get(AtlasItem.findActive(player).get(WaybookItems.ATLAS_ID));
            check("the marks are still there after loading the world again", marksBefore > 0 && survey.marks().size() == marksBefore, survey.marks());
        });
        context.getInput().pressKey(InputConstants.KEY_M);
        context.waitTicks(30);
        shot("w9-after-loading");
    }

    private void crafting() {
        onServer(player -> {
            ItemStack blank = craft(player, List.of(new ItemStack(Items.BOOK), new ItemStack(Items.MAP), new ItemStack(Items.SLIME_BALL)));
            check("an atlas can be crafted", blank.is(WaybookItems.ATLAS), blank);
            ItemStack map = net.minecraft.world.item.MapItem.create(player.level(), player.getBlockX(), player.getBlockZ(), (byte) 2, true, false);
            ItemStack withMap = craft(player, List.of(new ItemStack(Items.BOOK), map, new ItemStack(Items.HONEY_BOTTLE)));
            check("an atlas can be crafted around a map", withMap.get(WaybookItems.MAPS).maps().size() == 1, withMap);
            AtlasStorage.settle(blank, player.level());
            AtlasStorage.settle(withMap, player.level());
            check("the map is in it", withMap.get(WaybookItems.STORED).filled() == 1 && withMap.get(WaybookItems.MAPS).maps().isEmpty(), withMap);
            ItemStack copy = craft(player, List.of(blank, new ItemStack(Items.BOOK), ItemStack.EMPTY));
            check("a copy starts from the original and is its own", copy.get(WaybookItems.COPY_OF).equals(List.of(blank.get(WaybookItems.ATLAS_ID))) && !copy.has(WaybookItems.ATLAS_ID), copy);
            ItemStack both = craft(player, List.of(blank, withMap, ItemStack.EMPTY));
            check("two atlases combine", both.has(WaybookItems.TO_ABSORB), both);
            AtlasStorage.settle(both, player.level());
            check("the maps of both are in it", both.get(WaybookItems.STORED).filled() == 1, both);
        });
        command("give @p waybook:atlas");
    }

    private void mapping() {
        context.waitTicks(200);
        shot("w1-minimap");
        long tiles = AtlasView.marks().size();
        check("the server knows the surface", known(TileKey.COARSEST_SCALE), tiles);
        onServer(player -> {
            long start = System.nanoTime();
            int sampled = 0;
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    sampled += Sampler.sample(player.level(), Layers.SURFACE, player.chunkPosition().x() + x, player.chunkPosition().z() + z) == null ? 0 : 1;
                }
            }
            double each = (System.nanoTime() - start) / 1e6 / Math.max(1, sampled);
            check("reading a chunk takes well under a millisecond", sampled > 20 && each < 0.5, sampled + " chunks, " + each + " ms each");
        });
    }

    private boolean known(int scale) {
        boolean[] known = new boolean[1];
        onServer(player -> {
            UUID atlas = AtlasItem.findActive(player).get(WaybookItems.ATLAS_ID);
            var tile = Waybook.surveys().get(atlas).tile(TileKey.at(player.level().dimension(), Layers.at(player.level(), player.getBlockY()), scale, player.getBlockX(), player.getBlockZ()));
            for (int index = 0; tile != null && index < 128 * 128; index++) {
                known[0] |= tile.get(index % 128, index / 128) != 0;
            }
        });
        return known[0];
    }

    private void bigMap() {
        BlockPos start = feet();
        for (int[] move : new int[][] {{120, 0}, {120, 120}, {0, 0}}) {
            command("tp @p " + (start.getX() + move[0]) + " 140 " + (start.getZ() + move[1]));
            fly();
            context.waitTicks(90);
        }
        context.getInput().pressKey(InputConstants.KEY_M);
        context.waitTicks(20);
        check("the key opens the atlas", context.computeOnClient(client -> client.gui.screen() instanceof AtlasScreen), "");
        shot("w2-big-map");
        cursor(250, 160);
        for (int step = 0; step < 4; step++) {
            context.getInput().scroll(-1);
            context.waitTicks(2);
        }
        context.waitTicks(20);
        shot("w2-big-map-zoomed-out");
        for (int step = 0; step < 10; step++) {
            context.getInput().scroll(1);
            context.waitTicks(2);
        }
        context.waitTicks(20);
        shot("w2-big-map-zoomed-in");
        for (int step = 0; step < 4; step++) {
            context.getInput().scroll(-1);
        }
        context.waitTicks(5);
    }

    private void marks() {
        cursor(300, 120);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTicks(10);
        context.getInput().typeChars("Home");
        shot("w3-new-mark");
        press("Save");
        context.waitTicks(10);
        check("a mark is added", AtlasView.marks().size() == 1 && AtlasView.marks().getFirst().name().equals("Home"), AtlasView.marks());
        cursor(300, 120);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(5);
        check("a click tracks it", ClientSettings.get().isTracked(AtlasView.marks().getFirst().id()), "");
        shot("w3-tracked");
        press("Marks");
        shot("w3-mark-list");
        press("Marks");
    }

    private void printing() {
        press("Print");
        press("1:2");
        cursor(80, 80);
        context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        cursor(330, 200);
        context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        shot("w4-print-area");
        String label = context.computeOnClient(client -> client.gui.screen().children().stream().filter(Button.class::isInstance)
                .map(child -> ((Button) child).getMessage().getString()).filter(text -> text.startsWith("Print ") && (text.endsWith("maps") || text.endsWith("map"))).findFirst().orElse(""));
        press(label);
        context.waitTicks(20);
        press("Print");
        onServer(player -> {
            int maps = 0;
            boolean filled = false;
            for (int slot = 0; slot < 36; slot++) {
                ItemStack stack = player.getInventory().getItem(slot);
                if (stack.is(Items.FILLED_MAP)) {
                    maps++;
                    MapItemSavedData data = player.level().getMapData(stack.get(DataComponents.MAP_ID));
                    check("a printed map has the picked scale", data.scale == 1, data.scale);
                    for (byte color : data.colors) {
                        filled |= color != 0;
                    }
                }
            }
            check("maps are printed", maps > 0 && label.equals(maps == 1 ? "Print 1 map" : "Print " + maps + " maps"), label + " / " + maps);
            check("they show something", filled, "");
        });
    }

    private void storedMaps() {
        press("Maps");
        press("Put in all my maps");
        context.waitTicks(15);
        int stored = AtlasView.storedMaps().size();
        check("the maps go in the atlas", stored > 0, stored);
        shot("w5-stored-maps");
        MapId first = AtlasView.storedMaps().getFirst().id();
        cursor(context.computeOnClient(client -> client.gui.screen().width) - 100, 50);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTicks(10);
        check("one comes out again", AtlasView.storedMaps().size() == stored - 1, first);
        press("Maps");
        context.runOnClient(client -> client.gui.setScreen(null));
        BlockPos wall = feet().offset(0, 0, 3);
        command("fill " + at(wall.offset(-1, -1, 0)) + " " + at(wall.offset(1, 2, 0)) + " oak_planks");
        command("summon item_frame " + at(wall.offset(0, 1, -1)) + " {Facing:2b,Item:{id:\"minecraft:filled_map\",count:1,components:{\"minecraft:map_id\":" + first.id() + "}}}");
        context.getInput().lookAt(wall.above());
        context.waitTicks(30);
        shot("w5-item-frame");
    }

    private void nether() {
        command("execute in minecraft:the_nether run tp @p 0 70 0");
        fly();
        context.waitTicks(250);
        check("the Nether is mapped", known(0), "");
        shot("w6-nether-minimap");
        context.getInput().pressKey(InputConstants.KEY_M);
        context.waitTicks(30);
        shot("w6-nether-map");
        press("The Nether");
        context.waitTicks(10);
        shot("w6-next-world");
        context.runOnClient(client -> client.gui.setScreen(null));
        onServer(player -> {
            byte lava = MapColor.FIRE.getPackedId(MapColor.Brightness.NORMAL);
            byte[] colors = Sampler.sample(player.level(), 0, 0, 0);
            int lavaColumns = 0;
            for (byte color : colors) {
                lavaColumns += color == lava ? 1 : 0;
            }
            check("the lava sea shows on the layer it fills", lavaColumns > 0, lavaColumns);
        });
        caves();
        command("execute in minecraft:overworld run tp @p 0 250 0");
        fly();
        context.waitTicks(40);
    }

    private void caves() {
        WaybookConfig.get().mapCaves = true;
        command("execute in minecraft:overworld run tp @p 0 20 0");
        fly();
        context.waitTicks(80);
        command("execute in minecraft:overworld run fill -8 18 -8 8 24 8 air");
        command("execute in minecraft:overworld run fill -8 18 -8 8 18 8 gold_block");
        context.waitTicks(200);
        onServer(player -> {
            UUID atlas = AtlasItem.findActive(player).get(WaybookItems.ATLAS_ID);
            var tile = Waybook.surveys().get(atlas).tile(TileKey.at(player.level().dimension(), Layers.band(player.level(), 20), 0, 0, 0));
            check("a cave is mapped on its own layer", tile != null, tile);
        });
        shot("w6-cave-minimap");
        context.getInput().pressKey(InputConstants.KEY_M);
        context.waitTicks(20);
        press("+");
        press("-");
        shot("w6-cave-map");
        context.runOnClient(client -> client.gui.setScreen(null));
        WaybookConfig.get().mapCaves = false;
    }

    private void lectern() {
        BlockPos lectern = feet().offset(1, 0, 1);
        command("setblock " + at(lectern) + " lectern");
        command("item replace entity @p weapon.mainhand with air");
        command("clear @p waybook:atlas");
        command("give @p waybook:atlas");
        context.waitTicks(5);
        onServer(player -> {
            for (int slot = 0; slot < 36; slot++) {
                if (player.getInventory().getItem(slot).is(WaybookItems.ATLAS)) {
                    ItemStack atlas = player.getInventory().removeItemNoUpdate(slot);
                    player.getInventory().setItem(player.getInventory().getSelectedSlot(), atlas);
                }
            }
        });
        context.waitTicks(5);
        use(lectern);
        use(lectern);
        context.waitTicks(20);
        check("a lectern opens the atlas", context.computeOnClient(client -> client.gui.screen() instanceof AtlasScreen), context.computeOnClient(client -> String.valueOf(client.gui.screen())));
        shot("w7-lectern");
        press("Take");
        context.waitTicks(10);
        onServer(player -> check("the atlas can be taken back", !AtlasItem.findActive(player).isEmpty(), ""));
    }

    private void death() {
        command("gamemode survival @p");
        command("gamerule keep_inventory true");
        command("gamerule immediate_respawn true");
        context.waitTicks(10);
        command("kill @p");
        context.waitTicks(60);
        onServer(player -> {
            UUID atlas = AtlasItem.findActive(player).get(WaybookItems.ATLAS_ID);
            check("a death is marked", atlas != null && Waybook.surveys().get(atlas).marks().stream().anyMatch(mark -> mark.kind() == Mark.Kind.DEATH), atlas);
        });
        command("gamemode creative @p");
    }

    private void settings() {
        context.runOnClient(client -> client.gui.setScreen(WaybookSettings.create(null)));
        context.waitTicks(10);
        shot("w8-settings");
        context.runOnClient(client -> client.gui.setScreen(null));
    }
}
