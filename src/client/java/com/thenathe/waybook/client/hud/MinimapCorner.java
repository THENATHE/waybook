package com.thenathe.waybook.client.hud;

public enum MinimapCorner {
    TOP_RIGHT,
    TOP_LEFT,
    BOTTOM_RIGHT,
    BOTTOM_LEFT;

    boolean isRight() {
        return this == TOP_RIGHT || this == BOTTOM_RIGHT;
    }

    boolean isTop() {
        return this == TOP_RIGHT || this == TOP_LEFT;
    }
}
