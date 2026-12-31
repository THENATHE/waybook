package com.thenathe.waybook.qa;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

/** Strongbox beside Waybook. It is only known here by the names of its blocks and items. */
final class StrongboxQa {
    private static final List<String> TIERS = List.of("iron", "gold", "diamond", "netherite");
    private static final int[] SIZES = {54, 81, 108, 108};

    private final WaybookQa qa;

    StrongboxQa(WaybookQa qa) {
        this.qa = qa;
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getValue(Identifier.parse(name));
    }

    void look() {
        qa.command("clear @p");
        blocks();
        recipes();
        placedUpgrades();
        bundles();
        screens();
    }

    private void blocks() {
        BlockPos base = new BlockPos(0, 250, 0);
        qa.command("tp @p 4.5 253 -4.5 0 30");
        qa.command("fill -3 249 -6 14 249 8 smooth_stone");
        for (int index = 0; index < TIERS.size(); index++) {
            String tier = TIERS.get(index);
            qa.command("setblock " + WaybookQa.at(base.offset(2 * index, 0, 0)) + " strongbox:" + tier + "_shulker_box");
            qa.command("setblock " + WaybookQa.at(base.offset(2 * index, 0, 2)) + " strongbox:" + tier + "_barrel");
            qa.command("setblock " + WaybookQa.at(base.offset(2 * index, 1, 2)) + " strongbox:blue_" + tier + "_shulker_box");
            qa.command("setblock " + WaybookQa.at(base.offset(2 * index, 0, 4)) + " strongbox:" + tier + "_chest[facing=north]");
        }
        qa.command("setblock 11 250 2 strongbox:diamond_chest[facing=north,type=left]");
        qa.command("setblock 12 250 2 strongbox:diamond_chest[facing=north,type=right]");
        qa.context.waitTicks(20);
        qa.shot("s1-blocks");
        int[] sizes = SIZES;
        qa.onServer(player -> {
            for (int index = 0; index < TIERS.size(); index++) {
                for (int z = 0; z <= 4; z += 2) {
                    Container container = (Container) player.level().getBlockEntity(base.offset(2 * index, 0, z));
                    qa.check(TIERS.get(index) + " container " + z + " has its size", container != null && container.getContainerSize() == sizes[index], container);
                    container.setItem(sizes[index] - 1, new ItemStack(Items.DIAMOND, 7));
                }
            }
            for (String old : List.of("reinfchest:iron_chest", "reinfbarrel:gold_barrel", "reinfshulker:red_diamond_shulker_box", "reinfchest:copper_chest", "strongbox:blue_copper_shulker_box")) {
                qa.check("the old name " + old + " still works", BuiltInRegistries.BLOCK.getValue(Identifier.parse(old)).getDescriptionId().startsWith("block.strongbox")
                        && item(old).getDescriptionId().startsWith("block.strongbox"), old);
            }
            BlockPos box = base.offset(4, 0, 0);
            player.level().destroyBlock(box, true, player);
        });
        qa.context.waitTicks(10);
        qa.onServer(player -> {
            List<net.minecraft.world.entity.item.ItemEntity> drops = player.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(base.offset(4, 0, 0)).inflate(2));
            boolean kept = drops.stream().map(net.minecraft.world.entity.item.ItemEntity::getItem).anyMatch(stack -> stack.is(item("strongbox:diamond_shulker_box"))
                    && stack.get(DataComponents.CONTAINER).nonEmptyItemCopyStream().anyMatch(content -> content.is(Items.DIAMOND) && content.getCount() == 7));
            qa.check("a broken box keeps what is in it, up to its last slot", kept, drops);
        });
    }

    private static List<ItemStack> ring(Item metal, ItemStack middle) {
        List<ItemStack> grid = new ArrayList<>();
        for (int slot = 0; slot < 9; slot++) {
            grid.add(slot == 4 ? middle : new ItemStack(metal));
        }
        return grid;
    }

    private void recipes() {
        qa.onServer(player -> {
            Item[] metals = {Items.IRON_INGOT, Items.GOLD_INGOT, Items.DIAMOND};
            ItemStack barrel = new ItemStack(Items.BARREL);
            ItemStack chest = new ItemStack(item("minecraft:copper_chest"));
            ItemStack box = new ItemStack(item("minecraft:red_shulker_box"));
            box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.EMERALD, 5))));
            ItemStack bundle = new ItemStack(item("minecraft:red_bundle"));
            ItemStack filler = new ItemStack(Items.EMERALD, 5);
            BundleContents.Mutable contents = new BundleContents.Mutable();
            contents.tryInsert(filler);
            bundle.set(DataComponents.BUNDLE_CONTENTS, contents.toImmutable());
            for (int index = 0; index < metals.length; index++) {
                barrel = expect(player, ring(metals[index], barrel), TIERS.get(index) + "_barrel");
                chest = expect(player, ring(metals[index], chest), TIERS.get(index) + "_chest");
                box = expect(player, ring(metals[index], box), "red_" + TIERS.get(index) + "_shulker_box");
                bundle = expect(player, ring(metals[index], bundle), "red_" + TIERS.get(index) + "_bundle");
            }
            qa.check("the box still has its contents", box.get(DataComponents.CONTAINER).nonEmptyItemCopyStream().anyMatch(stack -> stack.getCount() == 5), box);
            qa.check("the bundle still has its contents", bundle.get(DataComponents.BUNDLE_CONTENTS).size() == 1, bundle);
            ItemStack dyed = expect(player, List.of(box, new ItemStack(item("minecraft:blue_dye")), ItemStack.EMPTY), "blue_diamond_shulker_box");
            qa.check("dyeing keeps the contents", dyed.get(DataComponents.CONTAINER).nonEmptyItemCopyStream().findAny().isPresent(), dyed);
            expect(player, List.of(bundle, new ItemStack(item("minecraft:blue_dye")), ItemStack.EMPTY), "blue_diamond_bundle");
        });
    }

    private ItemStack expect(ServerPlayer player, List<ItemStack> grid, String result) {
        ItemStack crafted = WaybookQa.craft(player, grid);
        qa.check("crafting gives " + result, crafted.is(item("strongbox:" + result)) && !crafted.isEmpty(), crafted);
        return crafted;
    }

    private String blockAt(BlockPos pos) {
        String[] name = new String[1];
        qa.onServer(player -> name[0] = BuiltInRegistries.BLOCK.getKey(player.level().getBlockState(pos).getBlock()).toString());
        return name[0];
    }

    private void sneakAndUse(BlockPos pos, String mainHand, String offHand) {
        qa.command("item replace entity @p weapon.mainhand with " + mainHand);
        qa.command("item replace entity @p weapon.offhand with " + offHand);
        qa.context.getInput().holdKey(options -> options.keyShift);
        qa.context.waitTicks(5);
        qa.use(pos);
        qa.context.getInput().releaseKey(options -> options.keyShift);
        qa.context.waitTicks(3);
    }

    /** Containers that stand in the world and are upgraded there, with something in them. */
    private void placedUpgrades() {
        qa.command("gamemode survival @p");
        qa.command("clear @p");
        BlockPos chest = new BlockPos(0, 250, -2);
        BlockPos other = chest.offset(1, 0, 0);
        BlockPos box = chest.offset(3, 0, 0);
        qa.command("setblock " + WaybookQa.at(chest) + " chest[facing=north,type=left]");
        qa.command("setblock " + WaybookQa.at(other) + " chest[facing=north,type=right]");
        qa.command("setblock " + WaybookQa.at(box) + " red_shulker_box");
        qa.command("item replace block " + WaybookQa.at(chest) + " container.3 with emerald 9");
        qa.command("item replace block " + WaybookQa.at(other) + " container.26 with emerald 4");
        qa.command("item replace block " + WaybookQa.at(box) + " container.5 with emerald 2");
        qa.command("tp @p 2 250 -3.5 0 40");
        sneakAndUse(chest, "iron_ingot 15", "air");
        qa.check("too little metal changes nothing", blockAt(chest).equals("minecraft:chest"), blockAt(chest));
        sneakAndUse(chest, "gold_ingot 64", "air");
        qa.check("no tier can be skipped", blockAt(chest).equals("minecraft:chest"), blockAt(chest));
        sneakAndUse(chest, "iron_ingot 20", "air");
        qa.check("both halves are upgraded", blockAt(chest).equals("strongbox:iron_chest") && blockAt(other).equals("strongbox:iron_chest"), blockAt(chest) + ", " + blockAt(other));
        sneakAndUse(box, "stick", "iron_ingot 8");
        qa.check("metal in the other hand works", blockAt(box).equals("strongbox:red_iron_shulker_box"), blockAt(box));
        sneakAndUse(box, "gold_ingot 8", "air");
        sneakAndUse(box, "diamond 8", "air");
        sneakAndUse(box, "netherite_ingot", "air");
        qa.check("netherite needs a template", blockAt(box).equals("strongbox:red_diamond_shulker_box"), blockAt(box));
        qa.command("give @p netherite_upgrade_smithing_template 2");
        sneakAndUse(box, "netherite_ingot", "air");
        qa.check("which can be anywhere in the inventory", blockAt(box).equals("strongbox:red_netherite_shulker_box"), blockAt(box));
        qa.onServer(player -> {
            Container left = (Container) player.level().getBlockEntity(chest);
            Container right = (Container) player.level().getBlockEntity(other);
            Container shulker = (Container) player.level().getBlockEntity(box);
            qa.check("the contents stay where they were", left.getItem(3).getCount() == 9 && right.getItem(26).getCount() == 4 && shulker.getItem(5).getCount() == 2,
                    left.getItem(3) + ", " + right.getItem(26) + ", " + shulker.getItem(5));
            qa.check("one template is used", player.getInventory().countItem(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE) == 1, "");
            boolean dropped = !player.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(chest).inflate(5), item -> item.getItem().is(Items.EMERALD)).isEmpty();
            qa.check("nothing falls out", !dropped, "");
        });
        qa.shot("s4-placed-upgrades");
        qa.use(chest);
        qa.shot("s4-double-iron");
        qa.context.runOnClient(client -> client.player.closeContainer());
        qa.command("gamemode creative @p");
        qa.command("clear @p");
    }

    private void bundles() {
        qa.onServer(player -> {
            ItemStack bundle = new ItemStack(item("strongbox:iron_bundle"));
            SimpleContainer container = new SimpleContainer(3);
            container.setItem(0, new ItemStack(Items.STONE, 64));
            container.setItem(1, new ItemStack(Items.DIRT, 64));
            container.setItem(2, new ItemStack(Items.SAND, 64));
            for (int index = 0; index < 3; index++) {
                bundle.overrideStackedOnOther(new Slot(container, index, 0, 0, Slot.Section.CONTAINER), ClickAction.PRIMARY, player);
            }
            qa.check("an iron bundle takes two stacks", container.getItem(0).isEmpty() && container.getItem(1).isEmpty() && container.getItem(2).getCount() == 64, container.getItem(2));
            bundle.overrideStackedOnOther(new Slot(container, 0, 0, 0, Slot.Section.CONTAINER), ClickAction.SECONDARY, player);
            qa.check("a stack comes out whole and the rest stays", container.getItem(0).is(Items.DIRT) && container.getItem(0).getCount() == 64
                    && bundle.get(DataComponents.BUNDLE_CONTENTS).size() == 1, bundle);
            player.getInventory().setItem(0, bundle);
            player.getInventory().setItem(1, new ItemStack(item("strongbox:lime_diamond_bundle")));
            player.getInventory().setItem(2, new ItemStack(item("strongbox:gold_shulker_box")));
            player.getInventory().setItem(3, new ItemStack(item("strongbox:netherite_chest")));
            player.getInventory().setItem(4, new ItemStack(item("strongbox:iron_barrel")));
        });
        qa.context.waitTicks(5);
        qa.command("gamemode survival @p");
        qa.context.runOnClient(client -> client.gui.setScreen(new InventoryScreen(client.player)));
        qa.context.waitTicks(5);
        int left = qa.context.computeOnClient(client -> (client.gui.screen().width - 176) / 2);
        int top = qa.context.computeOnClient(client -> (client.gui.screen().height - 166) / 2);
        qa.cursor(left + 16, top + 250);
        qa.shot("s2-bundle-tooltip");
        qa.context.runOnClient(client -> client.gui.setScreen(null));
        qa.command("gamemode creative @p");
    }

    private void screens() {
        qa.command("tp @p 8.5 250 2.5 -90 10");
        BlockPos[] places = {new BlockPos(0, 250, 4), new BlockPos(2, 250, 4), new BlockPos(4, 250, 4), new BlockPos(11, 250, 2)};
        String[] names = {"iron", "gold", "diamond", "double-diamond"};
        for (int index = 0; index < places.length; index++) {
            qa.command("tp @p " + (places[index].getX() + 0.5) + " 251 " + (places[index].getZ() - 1.5));
            qa.use(places[index]);
            qa.shot("s3-" + names[index]);
            qa.context.runOnClient(client -> client.player.closeContainer());
            qa.context.waitTicks(5);
        }
        qa.context.getInput().resizeWindow(640, 480);
        qa.context.waitTicks(5);
        qa.use(places[3]);
        qa.cursor(250, 60);
        qa.context.getInput().scroll(-2);
        qa.shot("s3-double-diamond-small-window");
        qa.context.getInput().resizeWindow(1000, 640);
        qa.context.waitTicks(10);
        qa.shot("s3-double-diamond-resized");
        qa.context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        qa.context.waitTicks(5);
    }
}
