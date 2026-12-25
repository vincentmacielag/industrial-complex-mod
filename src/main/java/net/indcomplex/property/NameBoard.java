/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * The one name board on a park building: a single text display centred on a dark panel of the front wall, letters sized to fill it.
 * The lot remembers the board as its two opposite front cells (claim signs, both air). Old lots keep their two small wall signs.
 */
final class NameBoard {
    private NameBoard() {}
    private static final String TAG = "indc_board_";

    /** Two sign spots at least 5 blocks apart are a board's corners; the old wall signs stand 1 to 3 apart. */
    static boolean is(List<BlockPos> cells) {
        if (cells.size() != 2) return false;
        BlockPos a = cells.get(0), b = cells.get(1);
        return Math.abs(a.getX() - b.getX()) + Math.abs(a.getZ() - b.getZ()) >= 5;
    }

    /** The lines shown for a name: two, broken at a space or hyphen, only when the letters come out bigger; never inside a word. */
    static String[] lines(String name, int wide, int high) {
        String[] best = {name};
        for (int i = 1; i < name.length(); i++) if (name.charAt(i - 1) == ' ' || name.charAt(i - 1) == '-') {
            String[] two = {name.substring(0, i).trim(), name.substring(i).trim()};
            if (size(two, wide, high) > size(best, wide, high)) best = two;
        }
        return best;
    }

    /** The text scale that fills the board. 1 font pixel of a text display = 0.025 block at scale 1; capitals are 7 px high, a line 10 px. */
    private static double size(String[] l, int wide, int high) {
        int longest = 1;
        for (String s : l) longest = Math.max(longest, px(s));
        return Math.min((wide - 0.5) / (longest * 0.025), high * 0.7 / ((l.length * 10 - 3) * 0.025));
    }

    /** Width of bold default-font text in font pixels (the server has no font, so by letter class). */
    static int px(String s) {
        int n = 0;
        for (char ch : s.toCharArray()) n += "i.,:;!|'".indexOf(ch) >= 0 ? 3 : ch == 'l' ? 4 : "It []".indexOf(ch) >= 0 ? 5 : "fk<>\"()*".indexOf(ch) >= 0 ? 6 : 7;
        return Math.max(n, 1);
    }

    /**
     * How far under the board's centre the text display stands so the capitals are centred. The client draws the lines above the entity:
     * 10 px each, top down, capitals in the upper 7. Their middle is (10n + 3) / 2 px above the entity.
     */
    static double drop(int lines, double scale) { return (lines * 10 + 3) * 0.025 * scale / 2; }

    static void write(ServerLevel lv, List<BlockPos> cells, Direction out, String name, String tag) { write(lv, cells, out, name, tag, 0xF4F1E4); }

    static void write(ServerLevel lv, List<BlockPos> cells, Direction out, String name, String tag, int color) {
        BlockPos a = cells.get(0), b = cells.get(1);
        if (!lv.areEntitiesLoaded(ChunkPos.asLong(a))) return;
        int wide = Math.abs(a.getX() - b.getX()) + Math.abs(a.getZ() - b.getZ()) + 1, high = Math.abs(a.getY() - b.getY()) + 1;
        String[] lines = lines(name, wide, high);
        float scale = (float) size(lines, wide, high);
        String text = String.join("\n", lines);
        List<Display.TextDisplay> old = lv.getEntitiesOfClass(Display.TextDisplay.class, around(a, b), e -> e.getTags().contains(TAG + tag));
        String json = Component.Serializer.toJson(Component.literal(text).withStyle(s -> s.withBold(true).withColor(color & 0xFFFFFF)), lv.registryAccess());
        double y = (a.getY() + b.getY()) / 2.0 + 0.5 - drop(lines.length, scale);
        // a standing board is kept only when it says the same AND hangs at the right height, so boards of older builds move too
        if (old.size() == 1 && Math.abs(old.get(0).getY() - y) < 1.0e-3 && old.get(0).saveWithoutId(new CompoundTag()).getString("text").equals(json)) return;
        old.forEach(Display.TextDisplay::discard);
        try {
            Display.TextDisplay e = EntityType.TEXT_DISPLAY.create(lv);
            if (e == null) return;
            var t = TagParser.parseTag("{background:0,billboard:\"fixed\",alignment:\"center\",shadow:1b,line_width:4000,view_range:3f,brightness:{sky:15,block:15},"
                    + "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[" + scale + "f," + scale + "f," + scale + "f]}}");
            t.putString("text", json);
            e.load(t);
            double x = (a.getX() + b.getX()) / 2.0 + 0.5 - out.getStepX() * 0.48, z = (a.getZ() + b.getZ()) / 2.0 + 0.5 - out.getStepZ() * 0.48;
            e.moveTo(x, y, z, out.toYRot(), 0f);
            e.addTag(TAG + tag);
            lv.addFreshEntity(e);
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("name board failed: {}", tag, ex); }
    }

    static void clear(ServerLevel lv, List<BlockPos> cells, String tag) {
        if (cells.size() == 2) lv.getEntitiesOfClass(Display.TextDisplay.class, around(cells.get(0), cells.get(1)), e -> e.getTags().contains(TAG + tag)).forEach(Display.TextDisplay::discard);
    }

    private static AABB around(BlockPos a, BlockPos b) { return new AABB(a).minmax(new AABB(b)).inflate(1, 2, 1); }
}
