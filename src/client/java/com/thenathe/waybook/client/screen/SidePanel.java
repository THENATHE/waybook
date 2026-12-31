package com.thenathe.waybook.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** A list at the right side of the atlas screen. */
final class SidePanel {
    static final int WIDTH = 168;
    private static final int ROW_HEIGHT = 24;
    private static final int TITLE_HEIGHT = 16;
    private static final int BACKGROUND = 0xE0261C12;
    private static final int HOVERED = 0x40FFFFFF;
    private static final int TITLE_COLOR = 0xFFE8D4AE;
    private static final int DETAIL_COLOR = 0xFFB09C78;

    /** One line of the list. */
    interface Row {
        Component name();

        Component detail();

        void drawIcon(GuiGraphicsExtractor graphics, int middleX, int middleY);

        void click(boolean secondary);
    }

    private final Component title;
    private final Component emptyText;
    private int left;
    private int top;
    private int height;
    private int scroll;
    private List<Row> rows = List.of();

    SidePanel(Component title, Component emptyText) {
        this.title = title;
        this.emptyText = emptyText;
    }

    void place(int newLeft, int newTop, int newHeight) {
        left = newLeft;
        top = newTop;
        height = newHeight;
    }

    boolean contains(double x, double y) {
        return x >= left && x < left + WIDTH && y >= top && y < top + height;
    }

    void scroll(double steps) {
        int most = Math.max(0, rows.size() * ROW_HEIGHT + TITLE_HEIGHT - height);
        scroll = Math.clamp(scroll - Math.round(steps * ROW_HEIGHT), 0, most);
    }

    private int rowAt(double x, double y) {
        if (!contains(x, y) || y < top + TITLE_HEIGHT) {
            return -1;
        }
        int row = (int) (y - top - TITLE_HEIGHT + scroll) / ROW_HEIGHT;
        return row < rows.size() ? row : -1;
    }

    void click(double x, double y, int button) {
        int row = rowAt(x, y);
        if (row >= 0) {
            rows.get(row).click(button == InputConstants.MOUSE_BUTTON_RIGHT);
        }
    }

    void draw(GuiGraphicsExtractor graphics, List<Row> newRows) {
        rows = newRows;
        scroll(0);
        Font font = Minecraft.getInstance().font;
        graphics.fill(left, top, left + WIDTH, top + height, BACKGROUND);
        graphics.text(font, title, left + 6, top + 4, TITLE_COLOR);
        if (rows.isEmpty()) {
            graphics.textWithWordWrap(font, emptyText, left + 6, top + TITLE_HEIGHT + 4, WIDTH - 12, DETAIL_COLOR);
            return;
        }
        graphics.enableScissor(left, top + TITLE_HEIGHT, left + WIDTH, top + height);
        int hovered = rowAt(graphics.mouseX(), graphics.mouseY());
        for (int index = scroll / ROW_HEIGHT; index < rows.size(); index++) {
            int y = top + TITLE_HEIGHT + index * ROW_HEIGHT - scroll;
            if (y >= top + height) {
                break;
            }
            Row row = rows.get(index);
            if (index == hovered) {
                graphics.fill(left, y, left + WIDTH, y + ROW_HEIGHT, HOVERED);
            }
            row.drawIcon(graphics, left + 12, y + ROW_HEIGHT / 2);
            graphics.text(font, font.plainSubstrByWidth(row.name().getString(), WIDTH - 28), left + 24, y + 3, 0xFFFFFFFF);
            graphics.text(font, font.plainSubstrByWidth(row.detail().getString(), WIDTH - 28), left + 24, y + 13, DETAIL_COLOR);
        }
        graphics.disableScissor();
    }
}
