package net.indcomplex.fixtures;

import net.minecraft.util.StringRepresentable;

/** What a fixture has on show. Scenery only: fixtures hold nothing. */
public enum Goods implements StringRepresentable {
    EMPTY, TOOLS, PARTS, STEEL, FOOD, DRINKS, BOXES, PAINT, ELECTRONICS, CLOTHING, OUTDOOR, MEDICINE, BOOKS, ARMS, JEWELRY;
    private final String key = name().toLowerCase(java.util.Locale.ROOT);
    @Override public String getSerializedName() { return key; }
}
