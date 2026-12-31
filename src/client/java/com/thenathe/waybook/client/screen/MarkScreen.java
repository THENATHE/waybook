package com.thenathe.waybook.client.screen;

import com.thenathe.waybook.client.ClientSettings;
import com.thenathe.waybook.client.hud.MapOnScreen;
import com.thenathe.waybook.client.map.MapIcons;
import com.thenathe.waybook.item.Sharing;
import com.thenathe.waybook.mark.Mark;
import com.thenathe.waybook.network.WaybookPayloads.PutMarkPayload;
import com.thenathe.waybook.network.WaybookPayloads.RemoveMarkPayload;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.Util;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.material.MapColor;

/** Names a mark and gives it its icon and color, or takes it away. */
final class MarkScreen extends Screen implements MapOnScreen {
    private static final int WIDTH = 220;
    private static final int CELL = 20;
    private static final int ICONS_PER_ROW = 11;
    private static final int COLORS_PER_ROW = 8;
    private static final int PANEL_COLOR = 0xF0261C12;
    private static final int PANEL_EDGE = 0xFF8A6844;
    private static final int LABEL_COLOR = 0xFFE8D4AE;

    private final Screen parent;
    private final UUID atlas;
    private final Mark mark;
    private final boolean isNew;
    private final Sharing sharing;
    private boolean isPublic;
    private Identifier icon;
    private int color;
    private String name;
    private Button save;
    private int left;
    private int top;

    MarkScreen(Screen parent, UUID atlas, Sharing sharing, Mark mark, boolean isNew) {
        super(Component.translatable(isNew ? "waybook.mark.add" : "waybook.mark.edit"));
        this.parent = parent;
        this.atlas = atlas;
        this.mark = mark;
        this.isNew = isNew;
        this.sharing = sharing;
        this.isPublic = mark.isPublic();
        this.icon = mark.icon();
        this.color = mark.color();
        this.name = mark.name();
    }

    static int defaultColor() {
        return rgb(DyeColor.RED);
    }

    private static int rgb(DyeColor dye) {
        return MapColor.DYE_TO_DEFAULT_COLOR.pick(dye).col;
    }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = Math.max(4, (height - 192) / 2);
        EditBox nameBox = addRenderableWidget(new EditBox(font, left + 8, top + 22, WIDTH - 82, 20, Component.translatable("waybook.mark.name")));
        nameBox.setMaxLength(Mark.LONGEST_NAME);
        nameBox.setHint(Component.translatable("waybook.mark.name"));
        nameBox.setValue(name);
        nameBox.setResponder(value -> name = value);
        setInitialFocus(nameBox);

        LocalPlayer player = minecraft.player;
        boolean mayChange = isNew || mark.mayBeChangedBy(player.getUUID(), player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER), sharing);
        Button whoSees = addRenderableWidget(Button.builder(whoSeesText(), button -> {
            isPublic = !isPublic;
            button.setMessage(whoSeesText());
        }).pos(left + WIDTH - 70, top + 22).size(62, 20).tooltip(Tooltip.create(Component.translatable("waybook.tooltip.who_sees"))).build());
        whoSees.active = mayChange && (isNew || mark.mayBeHiddenBy(player.getUUID(), sharing));
        nameBox.setEditable(mayChange);

        int buttonTop = top + 166;
        int buttonWidth = (WIDTH - 24) / 3;
        save = addRenderableWidget(Button.builder(Component.translatable("waybook.mark.save"), button -> save())
                .pos(left + 8, buttonTop).size(buttonWidth, 20).build());
        save.active = mayChange;
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .pos(left + 12 + buttonWidth, buttonTop).size(buttonWidth, 20).build());
        Button delete = addRenderableWidget(Button.builder(Component.translatable("waybook.mark.delete"), button -> delete())
                .pos(left + 16 + 2 * buttonWidth, buttonTop).size(buttonWidth, 20).build());
        delete.active = !isNew && mayChange;
    }

    private Component whoSeesText() {
        return Component.translatable(isPublic ? "waybook.mark.public" : "waybook.mark.private");
    }

    private int iconsTop() {
        return top + 60;
    }

    private int colorsTop() {
        return iconsTop() + 2 * CELL + 16;
    }

    private void save() {
        if (isNew) {
            ClientSettings.get().setNewMarksPublic(isPublic);
        }
        ClientPlayNetworking.send(new PutMarkPayload(atlas, mark.withLook(Mark.shorten(name), icon, color).sharedBy(isPublic, mark.creator())));
        onClose();
    }

    private void delete() {
        ClientPlayNetworking.send(new RemoveMarkPayload(atlas, mark.id()));
        onClose();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isConfirmation() && save.active) {
            save();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!save.active) {
            return super.mouseClicked(event, doubleClick);
        }
        for (int index = 0; index < MapIcons.CHOICES.size(); index++) {
            if (isInCell(event.x(), event.y(), iconX(index), iconY(index))) {
                icon = MapIcons.CHOICES.get(index);
                return true;
            }
        }
        for (DyeColor dye : DyeColor.values()) {
            if (icon.equals(Mark.PIN_ICON) && isInCell(event.x(), event.y(), colorX(dye), colorY(dye))) {
                color = rgb(dye);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private static boolean isInCell(double x, double y, int cellLeft, int cellTop) {
        return x >= cellLeft && x < cellLeft + CELL && y >= cellTop && y < cellTop + CELL;
    }

    private int iconX(int index) {
        return left + index % ICONS_PER_ROW * CELL;
    }

    private int iconY(int index) {
        return iconsTop() + index / ICONS_PER_ROW * CELL;
    }

    private int colorX(DyeColor dye) {
        return left + (WIDTH - COLORS_PER_ROW * CELL) / 2 + dye.ordinal() % COLORS_PER_ROW * CELL;
    }

    private int colorY(DyeColor dye) {
        return colorsTop() + dye.ordinal() / COLORS_PER_ROW * CELL;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        graphics.extractWithoutMouse(() -> {
            parent.extractBackground(graphics);
            parent.extractRenderState(graphics);
        });
        graphics.nextStratum();
        graphics.fill(0, 0, width, height, 0x80000000);
        graphics.fill(left - 1, top - 1, left + WIDTH + 1, top + 193, PANEL_EDGE);
        graphics.fill(left, top, left + WIDTH, top + 192, PANEL_COLOR);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.text(font, title, left + 8, top + 8, LABEL_COLOR);
        String place = mark.x() + ", " + mark.z();
        graphics.text(font, place, left + WIDTH - 8 - font.width(place), top + 8, 0xFFB09C78);
        graphics.text(font, Component.translatable("waybook.mark.icon"), left + 8, iconsTop() - 11, LABEL_COLOR);
        for (int index = 0; index < MapIcons.CHOICES.size(); index++) {
            Identifier choice = MapIcons.CHOICES.get(index);
            drawCell(graphics, iconX(index), iconY(index), choice.equals(icon));
            MapIcons.draw(graphics, choice, choice.equals(Mark.PIN_ICON) ? color : 0xFFFFFF, iconX(index) + CELL / 2.0, iconY(index) + CELL / 2.0, 1.5F, 0);
        }
        if (icon.equals(Mark.PIN_ICON)) {
            graphics.text(font, Component.translatable("waybook.mark.color"), left + 8, colorsTop() - 11, LABEL_COLOR);
            for (DyeColor dye : DyeColor.values()) {
                drawCell(graphics, colorX(dye), colorY(dye), rgb(dye) == color);
                graphics.fill(colorX(dye) + 4, colorY(dye) + 4, colorX(dye) + CELL - 4, colorY(dye) + CELL - 4, 0xFF000000 | rgb(dye));
            }
        }
    }

    private static void drawCell(GuiGraphicsExtractor graphics, int x, int y, boolean chosen) {
        boolean hovered = isInCell(graphics.mouseX(), graphics.mouseY(), x, y);
        if (chosen || hovered) {
            graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, chosen ? 0x90FFFFFF : 0x40FFFFFF);
        }
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    static Mark newPin(MapPlace place, int x, int y, int z) {
        return new Mark(UUID.randomUUID(), Mark.Kind.PIN, place.dimension(), x, y, z, Mark.PIN_ICON, defaultColor(), "")
                .sharedBy(ClientSettings.get().newMarksPublic(), Util.NIL_UUID);
    }
}
