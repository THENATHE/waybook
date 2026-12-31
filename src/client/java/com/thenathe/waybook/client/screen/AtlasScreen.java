package com.thenathe.waybook.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.thenathe.waybook.client.ClientSettings;
import com.thenathe.waybook.client.WaybookKeys;
import com.thenathe.waybook.client.WaybookSettings;
import com.thenathe.waybook.client.hud.MapOnScreen;
import com.thenathe.waybook.client.map.AtlasView;
import com.thenathe.waybook.client.map.MapCanvas;
import com.thenathe.waybook.client.map.MapIcons;
import com.thenathe.waybook.item.AtlasItem;
import com.thenathe.waybook.item.Sharing;
import com.thenathe.waybook.item.WaybookItems;
import com.thenathe.waybook.mark.Mark;
import com.thenathe.waybook.network.WaybookPayloads.LockPayload;
import com.thenathe.waybook.network.WaybookPayloads.PrintPayload;
import com.thenathe.waybook.network.WaybookPayloads.QuillPayload;
import com.thenathe.waybook.network.WaybookPayloads.StoreMapsPayload;
import com.thenathe.waybook.network.WaybookPayloads.StoredMap;
import com.thenathe.waybook.network.WaybookPayloads.TakeFromLecternPayload;
import com.thenathe.waybook.network.WaybookPayloads.TakeMapPayload;
import com.thenathe.waybook.network.WaybookPayloads.TeleportPayload;
import com.thenathe.waybook.survey.TileKey;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** The world map: everything the atlas knows, its marks, the maps in it, and printing new ones. */
public final class AtlasScreen extends Screen implements MapOnScreen {
    private static final int BAR_HEIGHT = 24;
    private static final int BAR_COLOR = 0xE0261C12;
    private static final int TEXT_COLOR = 0xFFE8D4AE;
    private static final int OUTLINE_COLOR = 0xFFC03030;
    private static final double CLOSEST = 0.125;
    private static final double FARTHEST = 64;
    private static final double ZOOM_STEP = 1.25;
    private static final double MARK_REACH = 6;
    /** How far to the side of a mark the longest name can reach, in pixels. Marks farther outside the map aren't drawn. */
    private static final int NAME_REACH = 200;

    private enum Panel { NONE, MARKS, MAPS }

    /** The zoom stays as it was when the screen is opened again. */
    private static double blocksPerPixel = 1;

    private final UUID atlas;
    /** This and the next are only up to date for an atlas that the player has on them. On a lectern they stay as they were. */
    private UUID survey;
    private Sharing sharing;
    private Button quillButton;
    private int shownQuillWait;
    private final @Nullable BlockPos lectern;
    private final PrintSelection printSelection = new PrintSelection();
    private final SidePanel markPanel = new SidePanel(Component.translatable("waybook.marks"), Component.translatable("waybook.marks.empty"));
    private final SidePanel mapPanel = new SidePanel(Component.translatable("waybook.maps"), Component.translatable("waybook.maps.empty"));
    private MapPlace place;
    private double centerX;
    private double centerZ;
    private Panel panel = Panel.NONE;
    private boolean printing;
    private boolean dragging;
    private boolean hasDragged;
    /** Whether the lock button shows that the atlas is locked. */
    private boolean shownAsLocked;
    private Button printButton;
    /** An atlas can hold so many maps that their rows are only made again when something has changed. */
    private List<SidePanel.Row> mapRows = List.of();
    private @Nullable List<StoredMap> listedMaps;
    private int listedEmptyMaps;

    public AtlasScreen(UUID atlas, UUID survey, Sharing sharing, @Nullable BlockPos lectern, LocalPlayer player) {
        super(Component.translatable("item.waybook.atlas"));
        this.atlas = atlas;
        this.survey = survey;
        this.sharing = sharing;
        this.lectern = lectern;
        this.place = MapPlace.of(player);
        this.centerX = player.getX();
        this.centerZ = player.getZ();
        AtlasView.show(atlas, survey);
    }

    /** For an atlas that the player has on them. */
    public static AtlasScreen of(ItemStack atlas, LocalPlayer player) {
        return new AtlasScreen(atlas.get(WaybookItems.ATLAS_ID), AtlasItem.shownId(atlas), Sharing.of(atlas), null, player);
    }

    // Buttons

    @Override
    protected void init() {
        blocksPerPixel = Math.min(blocksPerPixel, farthest());
        int x = 2;
        x = addButton(x, 84, MapPlace.nameOf(place.dimension()), "dimension", this::nextDimension);
        Button down = addSmallButton(x, "-", () -> show(place.go(-1)));
        down.active = place.canGo(-1);
        Button layer = addRenderableWidget(Button.builder(place.layerName(), button -> centerOnPlayer()).pos(x + 18, 2).size(76, 20).build());
        layer.active = false;
        Button up = addSmallButton(x + 96, "+", () -> show(place.go(1)));
        up.active = place.canGo(1);
        x += 118;
        addButton(x, 50, Component.translatable("waybook.center"), "center", this::centerOnPlayer);

        int right = width - 2;
        right = addRightButton(right, 20, Component.literal("⚙"), "settings", () -> minecraft.gui.setScreen(WaybookSettings.create(this)));
        if (lectern != null) {
            right = addRightButton(right, 50, Component.translatable("waybook.take"), "take", this::takeFromLectern);
        } else {
            boolean locked = AtlasItem.find(minecraft.player, atlas).has(WaybookItems.LOCKED);
            shownAsLocked = locked;
            right = addRightButton(right, 50, Component.translatable(locked ? "waybook.locked" : "waybook.mapping"), locked ? "locked" : "mapping",
                    () -> ClientPlayNetworking.send(new LockPayload(atlas, !locked)));
        }
        right = addRightButton(right, 40, Component.translatable("waybook.print"), "print", this::togglePrinting);
        if (lectern == null) {
            right = addRightButton(right, 40, Component.translatable("waybook.maps"), "maps", () -> toggle(Panel.MAPS));
        }
        addRightButton(right, 40, Component.translatable("waybook.marks"), "marks", () -> toggle(Panel.MARKS));

        Component whoseMap = SharingText.nameOf(sharing);
        int labelWidth = Math.min(font.width(whoseMap) + 12, width - SidePanel.WIDTH - 8);
        quillButton = addRenderableWidget(Button.builder(whoseMap, button -> moveQuill()).pos(2, BAR_HEIGHT + 2).size(labelWidth, 16).build());
        quillButton.active = lectern == null;
        explainSharing(quillWait());

        markPanel.place(width - SidePanel.WIDTH, BAR_HEIGHT, height - BAR_HEIGHT);
        mapPanel.place(width - SidePanel.WIDTH, BAR_HEIGHT, height - BAR_HEIGHT - 24);
        if (panel == Panel.MAPS) {
            addRenderableWidget(Button.builder(Component.translatable("waybook.maps.store_all"), button -> ClientPlayNetworking.send(new StoreMapsPayload(atlas)))
                    .pos(width - SidePanel.WIDTH + 4, height - 22).size(SidePanel.WIDTH - 8, 20).build());
        }
        if (printing) {
            addPrintButtons();
        }
    }

    private int addButton(int x, int buttonWidth, Component name, String tooltip, Runnable action) {
        addRenderableWidget(Button.builder(name, button -> action.run()).pos(x, 2).size(buttonWidth, 20)
                .tooltip(Tooltip.create(Component.translatable("waybook.tooltip." + tooltip))).build());
        return x + buttonWidth + 2;
    }

    private Button addSmallButton(int x, String name, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(name), button -> action.run()).pos(x, 2).size(16, 20)
                .tooltip(Tooltip.create(Component.translatable("waybook.tooltip.layer"))).build());
    }

    private int addRightButton(int right, int buttonWidth, Component name, String tooltip, Runnable action) {
        addButton(right - buttonWidth, buttonWidth, name, tooltip, action);
        return right - buttonWidth - 2;
    }

    private void addPrintButtons() {
        int y = height - 46;
        int x = 4;
        for (int scale = 0; scale <= TileKey.COARSEST_SCALE; scale++) {
            int chosen = scale;
            Button button = addRenderableWidget(Button.builder(Component.literal("1:" + (1 << scale)), pressed -> {
                printSelection.setScale(chosen);
                rebuildWidgets();
            }).pos(x, y).size(32, 20).build());
            button.active = scale != printSelection.scale();
            x += 34;
        }
        printButton = addRenderableWidget(Button.builder(Component.empty(), button -> print(minecraft.hasShiftDown())).pos(x + 4, y).size(110, 20)
                .tooltip(Tooltip.create(Component.translatable("waybook.tooltip.print_now"))).build());
    }

    private void toggle(Panel toggled) {
        panel = panel == toggled ? Panel.NONE : toggled;
        rebuildWidgets();
    }

    private void togglePrinting() {
        printing = !printing;
        printSelection.clear();
        rebuildWidgets();
    }

    private void nextDimension() {
        List<ResourceKey<Level>> all = MapPlace.dimensions();
        ResourceKey<Level> next = all.get((all.indexOf(place.dimension()) + 1) % all.size());
        // A block in the Nether is worth eight elsewhere.
        if (place.dimension() == Level.OVERWORLD && next == Level.NETHER) {
            centerX /= 8;
            centerZ /= 8;
        } else if (place.dimension() == Level.NETHER) {
            centerX *= 8;
            centerZ *= 8;
        }
        show(next == minecraft.level.dimension() ? MapPlace.of(minecraft.player) : place.in(next));
    }

    private void show(MapPlace newPlace) {
        place = newPlace;
        printSelection.clear();
        rebuildWidgets();
    }

    private void centerOnPlayer() {
        centerX = minecraft.player.getX();
        centerZ = minecraft.player.getZ();
        show(MapPlace.of(minecraft.player));
    }

    private int quillWait() {
        return AtlasItem.quillWait(AtlasItem.find(minecraft.player, atlas), minecraft.level);
    }

    private void explainSharing(int wait) {
        shownQuillWait = wait;
        quillButton.setTooltip(Tooltip.create(SharingText.explanationOf(sharing, lectern == null, wait)));
    }

    /** Taking it out needs Shift, since it changes whose map this is. */
    private void moveQuill() {
        boolean hasQuill = sharing.kind() != Sharing.Kind.PERSONAL;
        if (!hasQuill || minecraft.hasShiftDown()) {
            ClientPlayNetworking.send(new QuillPayload(atlas, hasQuill));
        }
    }

    private void takeFromLectern() {
        ClientPlayNetworking.send(new TakeFromLecternPayload(lectern));
        onClose();
    }

    private void print(boolean finished) {
        if (printSelection.count() > 0) {
            ClientPlayNetworking.send(new PrintPayload(atlas, printSelection.first(place), printSelection.columns(), printSelection.rows(), finished));
            printSelection.clear();
        }
    }

    @Override
    public void tick() {
        ItemStack held = AtlasItem.find(minecraft.player, atlas);
        if (lectern == null && held.isEmpty()) {
            onClose();
        } else if (lectern == null) {
            Sharing current = Sharing.of(held);
            survey = AtlasItem.shownId(held);
            if (!current.equals(sharing) || held.has(WaybookItems.LOCKED) != shownAsLocked) {
                sharing = current;
                rebuildWidgets();
            }
            if (quillWait() != shownQuillWait) {
                explainSharing(quillWait());
            }
        }
    }

    // Input

    private double farthest() {
        return Math.min(FARTHEST, MapCanvas.farthestZoom(width, height - BAR_HEIGHT));
    }

    private MapCanvas canvas() {
        return new MapCanvas(0, BAR_HEIGHT, width, height - BAR_HEIGHT, place.dimension(), place.layer(), centerX, centerZ, blocksPerPixel, 0);
    }

    private @Nullable SidePanel panelAt(double x, double y) {
        SidePanel open = switch (panel) {
            case NONE -> null;
            case MARKS -> markPanel;
            case MAPS -> mapPanel;
        };
        return open != null && open.contains(x, y) ? open : null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick) || event.y() < BAR_HEIGHT) {
            return true;
        }
        SidePanel clicked = panelAt(event.x(), event.y());
        if (clicked != null) {
            clicked.click(event.x(), event.y(), event.button());
            return true;
        }
        double blockX = canvas().blockX(event.x(), event.y());
        double blockZ = canvas().blockZ(event.x(), event.y());
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            Mark mark = markAt(event.x(), event.y());
            if (mark != null && mark.kind() == Mark.Kind.BANNER) {
                return true;
            }
            Mark edited = mark != null ? mark : MarkScreen.newPin(place, (int) Math.floor(blockX), minecraft.player.getBlockY(), (int) Math.floor(blockZ));
            minecraft.gui.setScreen(new MarkScreen(this, atlas, sharing, edited, mark == null));
        } else if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (event.hasShiftDown() && mayTeleport()) {
                ClientPlayNetworking.send(new TeleportPayload(place.dimension(), place.layer(), (int) Math.floor(blockX), (int) Math.floor(blockZ)));
                onClose();
                return true;
            }
            dragging = true;
            hasDragged = false;
            if (printing) {
                printSelection.start(blockX, blockZ);
            }
        }
        return true;
    }

    private boolean mayTeleport() {
        return minecraft.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!dragging) {
            return super.mouseDragged(event, dx, dy);
        }
        hasDragged = true;
        if (printing) {
            printSelection.stretchTo(canvas().blockX(event.x(), event.y()), canvas().blockZ(event.x(), event.y()));
        } else {
            centerX -= dx * blocksPerPixel;
            centerZ -= dy * blocksPerPixel;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!dragging) {
            return super.mouseReleased(event);
        }
        dragging = false;
        Mark mark = markAt(event.x(), event.y());
        if (!hasDragged && !printing && mark != null) {
            ClientSettings.get().toggleTracked(mark.id());
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        SidePanel scrolled = panelAt(x, y);
        if (scrolled != null) {
            scrolled.scroll(scrollY);
            return true;
        }
        // What is under the pointer stays there.
        double blockX = canvas().blockX(x, y);
        double blockZ = canvas().blockZ(x, y);
        blocksPerPixel = Math.clamp(blocksPerPixel * Math.pow(ZOOM_STEP, -scrollY), CLOSEST, farthest());
        centerX += blockX - canvas().blockX(x, y);
        centerZ += blockZ - canvas().blockZ(x, y);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (WaybookKeys.isOpenKey(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    private @Nullable Mark markAt(double x, double y) {
        MapCanvas canvas = canvas();
        Mark nearest = null;
        double nearestDistance = MARK_REACH;
        for (Mark mark : AtlasView.marks()) {
            if (mark.dimension() == place.dimension()) {
                double distance = Math.hypot(canvas.screenX(mark.x() + 0.5, mark.z() + 0.5) - x, canvas.screenY(mark.x() + 0.5, mark.z() + 0.5) - y);
                if (distance < nearestDistance) {
                    nearest = mark;
                    nearestDistance = distance;
                }
            }
        }
        return nearest;
    }

    // Drawing

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        AtlasView.show(atlas, survey);
        MapCanvas canvas = canvas();
        canvas.draw(graphics);
        if (printing) {
            printSelection.draw(graphics, canvas, blocksPerPixel);
            printButton.setMessage(printSelection.count() == 1 ? Component.translatable("waybook.print.one")
                    : Component.translatable("waybook.print.count", printSelection.count()));
            printButton.active = printSelection.count() > 0;
        }
        if (panel == Panel.MAPS) {
            graphics.enableScissor(canvas.left, canvas.top, canvas.left + canvas.width, canvas.top + canvas.height);
            for (StoredMap map : AtlasView.storedMaps()) {
                if (map.dimension() == place.dimension()) {
                    outline(graphics, canvas, map);
                }
            }
            graphics.disableScissor();
        }
        drawMarks(graphics, canvas);
        drawPeople(graphics, canvas);
        graphics.nextStratum();
        graphics.fill(0, 0, width, BAR_HEIGHT, BAR_COLOR);
        if (panel == Panel.MARKS) {
            markPanel.draw(graphics, markRows());
        } else if (panel == Panel.MAPS) {
            graphics.fill(width - SidePanel.WIDTH, height - 24, width, height, BAR_COLOR);
            mapPanel.draw(graphics, mapRows());
        }
        drawBottomLine(graphics, canvas);
    }

    private static void outline(GuiGraphicsExtractor graphics, MapCanvas canvas, StoredMap map) {
        int half = TileKey.blocks(map.scale()) / 2;
        int left = (int) Math.round(canvas.screenX(map.centerX() - half, 0));
        int right = (int) Math.round(canvas.screenX(map.centerX() + half, 0));
        int top = (int) Math.round(canvas.screenY(0, map.centerZ() - half));
        int bottom = (int) Math.round(canvas.screenY(0, map.centerZ() + half));
        if (right < canvas.left || left > canvas.left + canvas.width || bottom < canvas.top || top > canvas.top + canvas.height) {
            return;
        }
        graphics.outline(left, top, right - left + 1, bottom - top + 1, OUTLINE_COLOR);
    }

    private void drawMarks(GuiGraphicsExtractor graphics, MapCanvas canvas) {
        Mark hovered = panelAt(graphics.mouseX(), graphics.mouseY()) == null ? markAt(graphics.mouseX(), graphics.mouseY()) : null;
        for (Mark mark : AtlasView.marks()) {
            if (mark.dimension() != place.dimension()) {
                continue;
            }
            double x = canvas.screenX(mark.x() + 0.5, mark.z() + 0.5);
            double y = canvas.screenY(mark.x() + 0.5, mark.z() + 0.5);
            if (x < canvas.left - NAME_REACH || x > canvas.left + canvas.width + NAME_REACH || y < canvas.top - MARK_REACH - font.lineHeight
                    || y > canvas.top + canvas.height + MARK_REACH) {
                continue;
            }
            boolean tracked = ClientSettings.get().isTracked(mark.id());
            MapIcons.draw(graphics, mark, x, y, tracked || mark == hovered ? 1.5F : 1);
            if (ClientSettings.get().markNames() && !mark.name().isEmpty() && mark != hovered) {
                String name = MapIcons.nameOf(mark).getString();
                graphics.pose().pushMatrix();
                graphics.pose().translate((float) x, (float) y + 6);
                graphics.pose().scale(0.75F, 0.75F);
                graphics.centeredText(font, name, 0, 0, tracked ? 0xFFFFE070 : 0xFFFFFFFF);
                graphics.pose().popMatrix();
            }
        }
        if (hovered != null) {
            graphics.setComponentTooltipForNextFrame(font, List.of(
                    MapIcons.nameOf(hovered),
                    Component.literal(hovered.x() + ", " + hovered.z()).withStyle(ChatFormatting.GRAY),
                    hintFor(hovered).withStyle(ChatFormatting.DARK_GRAY)),
                    graphics.mouseX(), graphics.mouseY());
        }
    }

    private static MutableComponent hintFor(Mark mark) {
        boolean isTracked = ClientSettings.get().isTracked(mark.id());
        if (mark.kind() == Mark.Kind.BANNER) {
            return Component.translatable(isTracked ? "waybook.mark.untrack_banner" : "waybook.mark.track_banner");
        }
        return Component.translatable(isTracked ? "waybook.mark.untrack" : "waybook.mark.track");
    }

    private void drawPeople(GuiGraphicsExtractor graphics, MapCanvas canvas) {
        AtlasView.holders().stream().filter(holder -> holder.dimension() == place.dimension()).forEach(holder -> {
            double x = canvas.screenX(holder.x(), holder.z());
            double y = canvas.screenY(holder.x(), holder.z());
            MapIcons.drawHead(graphics, holder, x, y);
            graphics.centeredText(font, holder.name(), (int) x, (int) y + 6, 0xFFA0D0FF);
        });
        LocalPlayer player = minecraft.player;
        if (player.level().dimension() == place.dimension()) {
            MapIcons.draw(graphics, MapIcons.PLAYER, 0xFFFFFF, canvas.screenX(player.getX(), player.getZ()), canvas.screenY(player.getX(), player.getZ()), 1.25F,
                    Math.toRadians(player.getYRot() + 180));
        }
    }

    private void drawBottomLine(GuiGraphicsExtractor graphics, MapCanvas canvas) {
        int blockX = (int) Math.floor(canvas.blockX(graphics.mouseX(), graphics.mouseY()));
        int blockZ = (int) Math.floor(canvas.blockZ(graphics.mouseX(), graphics.mouseY()));
        List<Component> parts = new ArrayList<>();
        parts.add(Component.literal(blockX + ", " + blockZ));
        if (printing) {
            Inventory inventory = minecraft.player.getInventory();
            parts.add(minecraft.player.hasInfiniteMaterials() ? Component.translatable("waybook.print.hint_free")
                    : Component.translatable("waybook.print.hint", inventory.countItem(Items.MAP) + (lectern == null ? AtlasView.emptyMaps() : 0)));
        } else {
            parts.add(Component.translatable(mayTeleport() ? "waybook.hint.teleport" : "waybook.hint"));
        }
        int right = panel == Panel.NONE ? width : width - SidePanel.WIDTH;
        graphics.fill(0, height - 14, right, height, 0xA0261C12);
        int x = 5;
        for (Component part : parts) {
            graphics.text(font, part, x, height - 11, TEXT_COLOR);
            x += Math.max(90, font.width(part) + 12);
        }
    }

    // Lists

    private void goTo(ResourceKey<Level> dimension, int x, int z) {
        centerX = x;
        centerZ = z;
        if (dimension != place.dimension()) {
            show(dimension == minecraft.level.dimension() ? MapPlace.of(minecraft.player) : place.in(dimension));
        }
    }

    private List<SidePanel.Row> markRows() {
        LocalPlayer player = minecraft.player;
        Comparator<Mark> hereFirst = Comparator.comparing(mark -> mark.dimension() != player.level().dimension());
        return AtlasView.marks().stream()
                .sorted(hereFirst.thenComparingDouble(mark -> Math.hypot(mark.x() - player.getX(), mark.z() - player.getZ())))
                .<SidePanel.Row>map(MarkRow::new).toList();
    }

    private final class MarkRow implements SidePanel.Row {
        private final Mark mark;

        private MarkRow(Mark mark) {
            this.mark = mark;
        }

        @Override
        public Component name() {
            return MapIcons.nameOf(mark);
        }

        @Override
        public Component detail() {
            String position = mark.x() + ", " + mark.z();
            if (mark.dimension() != minecraft.level.dimension()) {
                return Component.literal(position + " · ").append(MapPlace.nameOf(mark.dimension()));
            }
            long distance = Math.round(Math.hypot(mark.x() - minecraft.player.getX(), mark.z() - minecraft.player.getZ()));
            return Component.translatable("waybook.marks.distance", position, distance);
        }

        @Override
        public void drawIcon(GuiGraphicsExtractor graphics, int middleX, int middleY) {
            MapIcons.draw(graphics, mark, middleX, middleY, ClientSettings.get().isTracked(mark.id()) ? 1.75F : 1.25F);
        }

        @Override
        public void click(boolean secondary) {
            if (secondary && mark.kind() != Mark.Kind.BANNER) {
                minecraft.gui.setScreen(new MarkScreen(AtlasScreen.this, atlas, sharing, mark, false));
            } else if (!secondary) {
                goTo(mark.dimension(), mark.x(), mark.z());
            }
        }
    }

    private List<SidePanel.Row> mapRows() {
        if (listedMaps != AtlasView.storedMaps() || listedEmptyMaps != AtlasView.emptyMaps()) {
            listedMaps = AtlasView.storedMaps();
            listedEmptyMaps = AtlasView.emptyMaps();
            mapRows = new ArrayList<>();
            if (listedEmptyMaps > 0) {
                mapRows.add(new EmptyMapsRow(listedEmptyMaps));
            }
            listedMaps.forEach(map -> mapRows.add(new StoredMapRow(map)));
        }
        return mapRows;
    }

    private final class EmptyMapsRow implements SidePanel.Row {
        private final int count;

        private EmptyMapsRow(int count) {
            this.count = count;
        }

        @Override
        public Component name() {
            return Component.translatable("waybook.maps.blank");
        }

        @Override
        public Component detail() {
            return Component.literal("× " + count);
        }

        @Override
        public void drawIcon(GuiGraphicsExtractor graphics, int middleX, int middleY) {
            graphics.item(new ItemStack(Items.MAP), middleX - 8, middleY - 8);
        }

        @Override
        public void click(boolean secondary) {
            if (secondary) {
                ClientPlayNetworking.send(new TakeMapPayload(atlas, Optional.empty()));
            }
        }
    }

    private final class StoredMapRow implements SidePanel.Row {
        private final StoredMap map;

        private StoredMapRow(StoredMap map) {
            this.map = map;
        }

        @Override
        public Component name() {
            return Component.translatable("waybook.maps.entry", map.id().id(), 1 << map.scale());
        }

        @Override
        public Component detail() {
            return Component.literal(map.centerX() + ", " + map.centerZ() + " · ").append(MapPlace.nameOf(map.dimension()));
        }

        @Override
        public void drawIcon(GuiGraphicsExtractor graphics, int middleX, int middleY) {
            graphics.item(new ItemStack(Items.FILLED_MAP), middleX - 8, middleY - 8);
        }

        @Override
        public void click(boolean secondary) {
            if (secondary) {
                ClientPlayNetworking.send(new TakeMapPayload(atlas, Optional.of(map.number())));
            } else {
                goTo(map.dimension(), map.centerX(), map.centerZ());
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
