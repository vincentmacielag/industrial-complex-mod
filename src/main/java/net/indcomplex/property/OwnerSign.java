/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import java.util.ArrayList;
import java.util.List;
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

/**
 * The owner's name on the street front of a bought building (every sold nation / city lot without a workshop board):
 * a framed panel flat on a solid piece of wall, else the SOLD board alone. Block and text displays only,
 * no block is placed or removed, and it never covers a window, a door or the building's own sign.
 */
public final class OwnerSign {
    private OwnerSign() {}
    private static final String PANEL = "indc_board_ext";
    private static final float FRAME = 0.12f;

    /** at: the air cell at the panel's low left end as seen from the street; cells x rows: the wall it takes. */
    record Spot(BlockPos at, Direction out, int cells, int rows, boolean roof, List<String> lines, float scale, BlockState wall, BlockState trim) {}

    static void tick(ServerLevel ow, Claim c) {
        if ("workshop".equals(c.lotKind) && c.signs.size() == 2) return;   // has its own wide board
        boolean sold = c.owner != null && !PropertyExt.land(c);
        if (!sold && c.nameSpot.isEmpty()) return;
        if (!loaded(ow, c)) return;
        String name = sold ? BuildQueue.boardName(c).trim() : "";
        AABB box = new AABB(c.x0 - 3, c.y0 - 2, c.z0 - 3, c.x1 + 4, c.y0 + 48, c.z1 + 4);
        List<Display> mine = ow.getEntitiesOfClass(Display.class, box, e -> e.getTags().contains(PANEL + c.id));
        boolean stands = sold && c.nameSpot.startsWith(name + "|") && (!mine.isEmpty() || c.nameSpot.endsWith("|none"));
        // looked at again every 10 s: a building swapped or a bigger front name put up after the panel moves the panel, never the other way
        if (stands && ow.getGameTime() - LOOKED.getOrDefault(c.key, 0L) < 200) return;
        // a panel made for this name keeps the rule it was made with, also when its displays are not found (it is put back as it was);
        // a new name may also be broken in two and tuck under an eave
        boolean roomy = !c.nameSpot.startsWith(name + "|") || c.nameSpot.endsWith(ROOMY);
        Spot s = sold ? find(ow, c, name, box, roomy) : null;
        LOOKED.put(c.key, ow.getGameTime());
        String want = !sold ? "" : name + "|" + (s == null ? "none" : describe(s) + (roomy ? ROOMY : ""));
        if (stands && want.equals(c.nameSpot)) return;
        mine.forEach(Entity::discard);
        c.nameSpot = want;
        if (s != null) put(ow, c, s);
        if (sold) net.indcomplex.IndComplex.LOG.info("owner sign: {} \"{}\" {}", c.key, name, want.substring(name.length() + 1));
        PropertyData.get(ow).setDirty();
    }

    private static final java.util.Map<String, Long> LOOKED = new java.util.HashMap<>();

    static boolean loaded(ServerLevel ow, Claim c) {
        for (int x = (c.x0 - 3) >> 4; x <= (c.x1 + 3) >> 4; x++)
            for (int z = (c.z0 - 3) >> 4; z <= (c.z1 + 3) >> 4; z++)
                if (!ChunkGate.has(ow, new BlockPos(x << 4, c.y0, z << 4)) || !ow.areEntitiesLoaded(ChunkPos.asLong(x, z))) return false;
        return true;
    }

    // ---------------------------------------------------------------- where
    private static boolean air(ServerLevel ow, BlockPos p) { return ow.getBlockState(p).isAir(); }
    private static String id(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(); }
    private static boolean door(BlockState s) { return s.getBlock() instanceof DoorBlock || id(s).contains("door"); }
    private static boolean solidWall(BlockState s) { return !door(s) && !id(s).contains("window") && s.getLightEmission() == 0 && s.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO); }

    /** The drawings' own text signs near the lot, as boxes. */
    private static List<AABB> ownSigns(ServerLevel ow, AABB box) {
        List<AABB> r = new ArrayList<>();
        for (Display.TextDisplay e : ow.getEntitiesOfClass(Display.TextDisplay.class, box, e -> e.getTags().stream().noneMatch(t -> t.startsWith("indc_board_ext")))) {
            CompoundTag t = e.saveWithoutId(new CompoundTag());
            float sc = t.getCompound("transformation").getList("scale", 5).getFloat(0);
            if (sc == 0) sc = 1;
            Component text = Component.Serializer.fromJson(t.getString("text"), ow.registryAccess());
            String[] lines = (text == null ? "" : text.getString()).split("\n");
            int n = 1;
            for (String s : lines) n = Math.max(n, s.length());
            double half = Math.max(0.5, n * 6 * 0.025 * sc / 2), tall = lines.length * 0.25 * sc;
            Direction d = Direction.fromYRot(e.getYRot());
            double wx = d.getAxis() == Direction.Axis.Z ? half : 0.15, wz = d.getAxis() == Direction.Axis.X ? half : 0.15;
            r.add(new AABB(e.getX() - wx, e.getY() - 0.1, e.getZ() - wz, e.getX() + wx, e.getY() + tall + 0.1, e.getZ() + wz));
        }
        return r;
    }

    private static final String ROOMY = " w2";

    /** The street front of a lot: the outside door (or, with none, the first wall from that edge) and the way out of it. */
    record Front(BlockPos at, Direction out) {}
    static Front front(ServerLevel ow, Claim c) { return front(ow, c, true); }
    /** byBoard false: the entrance by the doors alone, whatever side the board stands on; null when the lot has no outside door. */
    static Front front(ServerLevel ow, Claim c, boolean byBoard) {
        // where the board stands outside the lot, else the side with the nearest outside door
        BlockPos board = byBoard && (c.signPlaced || c.presetSign) ? BlockPos.of(c.signPos) : null;
        Direction boardSide = board == null ? null : board.getZ() < c.z0 ? Direction.NORTH : board.getZ() > c.z1 ? Direction.SOUTH
                : board.getX() < c.x0 ? Direction.WEST : board.getX() > c.x1 ? Direction.EAST : null;
        BlockPos at = null; Direction out = null; int best = Integer.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(c.x0, c.y0, c.z0, c.x1, c.y0 + 4, c.z1)) {
            BlockState s = ow.getBlockState(p);
            if (!door(s) || id(s).contains("button") || s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) continue;
            if (id(ow.getBlockState(p.below())).contains("door")) continue;
            next:
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int dist = d == Direction.NORTH ? p.getZ() - c.z0 : d == Direction.SOUTH ? c.z1 - p.getZ() : d == Direction.WEST ? p.getX() - c.x0 : c.x1 - p.getX();
                for (int k = 1; k <= dist + 1; k++) {
                    BlockPos q = p.relative(d, k).above();
                    if (!ow.getBlockState(q).getCollisionShape(ow, q).isEmpty()) continue next;
                }
                int score = dist * 4 + (d == boardSide ? -1000 : 0) + (d == Direction.NORTH ? 0 : 1) + (p.getY() - c.y0);
                if (score < best) { best = score; out = d; at = p.immutable(); }
            }
        }
        if (out == null) {   // no door found: the board's side, else north; the first wall met from that edge
            if (!byBoard) return null;
            out = boardSide != null ? boardSide : Direction.NORTH;
            int depth = out.getAxis() == Direction.Axis.Z ? c.z1 - c.z0 : c.x1 - c.x0;
            int midX = (c.x0 + c.x1) / 2, midZ = (c.z0 + c.z1) / 2, floor = c.y0 + 1;
            for (int k = 0; k <= depth && at == null; k++) {
                BlockPos p = out == Direction.NORTH ? new BlockPos(midX, floor, c.z0 + k) : out == Direction.SOUTH ? new BlockPos(midX, floor, c.z1 - k)
                        : out == Direction.WEST ? new BlockPos(c.x0 + k, floor, midZ) : new BlockPos(c.x1 - k, floor, midZ);
                if (!air(ow, p.above(3))) at = p;
            }
            if (at == null) return null;
        }
        return new Front(at, out);
    }

    static Spot find(ServerLevel ow, Claim c, String name, AABB box, boolean roomy) {
        BlockPos board = c.signPlaced || c.presetSign ? BlockPos.of(c.signPos) : null;
        Front front = front(ow, c);
        if (front == null) return null;
        BlockPos at = front.at(); Direction out = front.out();
        Direction right = out.getCounterClockWise();   // text runs this way for someone looking at the front
        boolean zFront = out.getAxis() == Direction.Axis.Z;
        int lo = zFront ? c.x0 : c.z0, hi = zFront ? c.x1 : c.z1, width = hi - lo + 1, door = zFront ? at.getX() : at.getZ(), mid = (lo + hi) / 2;
        int plane = zFront ? at.getZ() : at.getX(), step = zFront ? out.getStepZ() : out.getStepX(), floor = at.getY();
        List<AABB> signs = ownSigns(ow, box);
        // only a solid piece of wall: first one with 4 blocks of open air before it, then 2; capitals 0.3 block at least.
        // No wall: no panel, the SOLD board by the door carries the name (ForSaleSignRenderer draws it large).
        // a long name that fits nowhere at 0.3 goes down to 0.22 block capitals
        float[][] passes = roomy ? new float[][]{{4, 3f, 1.75f}, {2, 3f, 1.75f}, {4, 1.5f, 1.25f}, {2, 1.5f, 1.25f}, {1, 3f, 1.25f}}
                : new float[][]{{4, 3f, 1.75f}, {2, 3f, 1.75f}, {4, 1.5f, 1.25f}, {2, 1.5f, 1.25f}};
        for (float[] pass : passes) {
            int deep = (int) pass[0];
            for (float scale = pass[1]; scale >= pass[2] - 0.01f; scale -= 0.25f) {
                // the fewest lines that fit the lot may not fit any piece of wall: a new panel tries the other breaks too
                for (List<String> lines : wraps(name, width - 1 - 2 * FRAME, scale, roomy)) {
                int cells = Math.max(1, (int) Math.ceil(wide(lines, scale) + 2 * FRAME)), rows = (int) Math.ceil(high(lines, scale) + 2 * FRAME);
                List<Integer> starts = new ArrayList<>();
                for (int centre : new int[]{door, mid}) for (int off = 0; off <= width; off++)
                    for (int a : new int[]{centre - (cells - 1) / 2 + off, centre - (cells - 1) / 2 - off})
                        if (a >= lo && a + cells - 1 <= hi && !starts.contains(a) && (off <= 3 || centre == mid)) starts.add(a);
                for (int y = floor + 2; y <= floor + 24; y++)
                    for (int k = 2; k >= 0; k--)
                        for (int a : starts) {
                            boolean ok = true;
                            BlockState wall = null;
                            for (int i = 0; i < cells && ok; i++) for (int j = 0; j < rows && ok; j++) {
                                BlockPos w = zFront ? new BlockPos(a + i, y + j, plane + step * k) : new BlockPos(plane + step * k, y + j, a + i);
                                wall = ow.getBlockState(w);
                                ok = open(ow, w, out) && solidWall(wall);
                            }
                            if (!ok) continue;
                            BlockPos first = cell(zFront, a, y, plane + step * (k + 1), right, cells);
                            if (frontOpen(ow, first, out, right, cells, rows, deep) && clear(signs, first, right, cells, rows)) return new Spot(first, out, cells, rows, false, lines, scale, wall, trim(ow, zFront, a, plane + step * k, floor, wall));
                        }
                }
            }
        }
        if (!c.nameSpot.endsWith("|none")) net.indcomplex.IndComplex.LOG.info("owner sign: {} no wall: front {} door/wall {} board {}", c.key, out, at.toShortString(), board == null ? "-" : board.toShortString());
        return null;
    }
    private static boolean open(ServerLevel ow, BlockPos wall, Direction out) { return air(ow, wall.relative(out)); }
    /** Nothing hangs or juts out before the panel (washing, a balcony, an awning) as far as 4 blocks, nor just above it. */
    private static boolean frontOpen(ServerLevel ow, BlockPos first, Direction out, Direction right, int cells, int rows, int deep) {
        for (int i = 0; i < cells; i++) for (int j = 0; j < rows; j++) for (int k = 0; k < deep; k++)
            if (!air(ow, first.relative(right, i).above(j).relative(out, k))) return false;
        return true;
    }
    private static boolean clear(List<AABB> signs, BlockPos first, Direction right, int cells, int rows) {
        AABB a = new AABB(first).minmax(new AABB(first.relative(right, cells - 1).above(rows - 1)));
        return signs.stream().noneMatch(a::intersects);
    }
    /** The building's own trim: the highest full block of that wall column (roof edge / parapet). */
    private static BlockState trim(ServerLevel ow, boolean zFront, int a, int plane, int floor, BlockState else_) {
        for (int y = floor + 30; y > floor; y--) {
            BlockPos p = zFront ? new BlockPos(a, y, plane) : new BlockPos(plane, y, a);
            BlockState s = ow.getBlockState(p);
            if (!s.isAir() && solidWall(s)) return s;
        }
        return else_;
    }
    /** The leftmost cell (as seen from the street) of the run starting at coordinate a. */
    private static BlockPos cell(boolean zFront, int a, int y, int plane, Direction right, int cells) {
        int first = (zFront ? right.getStepX() : right.getStepZ()) > 0 ? a : a + cells - 1;
        return zFront ? new BlockPos(first, y, plane) : new BlockPos(plane, y, first);
    }

    // ---------------------------------------------------------------- text
    private static float wide(List<String> l, float scale) {
        int n = 1;
        for (String s : l) n = Math.max(n, NameBoard.px(s));
        return n * 0.025f * scale + 0.7f;
    }
    private static float high(List<String> l, float scale) { return (l.size() * 10 - 1) * 0.025f * scale + 0.25f; }
    /** The ways to break the name (at spaces or hyphens) that fit in max blocks, fewest lines first; three lines only for small letters.
     * all = false: only the best one, as panels made before were laid out. */
    private static List<List<String>> wraps(String name, float max, float scale, boolean all) {
        List<List<String>> tries = new ArrayList<>();
        tries.add(List.of(name));
        List<Integer> br = new ArrayList<>();
        for (int i = 1; i < name.length(); i++) if (name.charAt(i - 1) == ' ' || name.charAt(i - 1) == '-') br.add(i);
        for (int i : br) tries.add(List.of(name.substring(0, i).trim(), name.substring(i).trim()));
        if (scale <= 2f) for (int i : br) for (int j : br) if (j > i) tries.add(List.of(name.substring(0, i).trim(), name.substring(i, j).trim(), name.substring(j).trim()));
        List<List<String>> fit = new ArrayList<>();
        for (List<String> t : tries) if (wide(t, scale) <= max) fit.add(t);
        fit.sort(java.util.Comparator.<List<String>>comparingInt(List::size).thenComparingDouble(t -> wide(t, scale)));
        return all || fit.isEmpty() ? fit : fit.subList(0, 1);
    }

    // ---------------------------------------------------------------- entities
    private static String describe(Spot s) {
        float w = wide(s.lines, s.scale), h = high(s.lines, s.scale);
        Direction out = s.out, right = out.getCounterClockWise();
        double back = s.roof ? 0.0 : -0.5;
        double x = s.at.getX() + 0.5 + right.getStepX() * (s.cells - 1) / 2.0 + out.getStepX() * back, z = s.at.getZ() + 0.5 + right.getStepZ() * (s.cells - 1) / 2.0 + out.getStepZ() * back;
        double y = s.at.getY() + (s.roof ? FRAME : (s.rows - h) / 2);
        return (s.roof ? "roof " : "wall ") + (float) x + " " + (float) y + " " + (float) z + " " + out.getName() + " " + w + "x" + h + " capitals " + 7 * 0.025f * s.scale;
    }
    private static void put(ServerLevel ow, Claim c, Spot s) {
        float w = wide(s.lines, s.scale), h = high(s.lines, s.scale);
        Direction out = s.out, right = out.getCounterClockWise();
        double cx = s.at.getX() + 0.5 + right.getStepX() * (s.cells - 1) / 2.0, cz = s.at.getZ() + 0.5 + right.getStepZ() * (s.cells - 1) / 2.0;
        double back = s.roof ? 0.0 : -0.5, y = s.at.getY() + (s.roof ? FRAME : (s.rows - h) / 2);   // on the roof the frame rests on the blocks
        double x = cx + out.getStepX() * back, z = cz + out.getStepZ() * back;
        double lift = s.roof ? 0 : 0.05;
        boolean lightWall = net.indcomplex.world.arch.Tpl.wallLum(s.wall.getBlock()) > 115;
        String panel = lightWall ? "minecraft:black_concrete" : "minecraft:white_concrete", frame = id(s.trim);
        // a frame the eye can tell from the panel: the building's trim when it differs enough, else stone
        if (Math.abs(net.indcomplex.world.arch.Tpl.wallLum(s.trim.getBlock()) - (lightWall ? 10 : 240)) < 70) frame = lightWall ? "minecraft:smooth_stone" : "minecraft:gray_concrete";
        block(ow, c, x + out.getStepX() * lift, y, z + out.getStepZ() * lift, out, -w / 2, 0, w, h, 0.07f, panel);
        block(ow, c, x + out.getStepX() * lift, y, z + out.getStepZ() * lift, out, -w / 2 - FRAME, -FRAME, w + 2 * FRAME, FRAME, 0.12f, frame);
        block(ow, c, x + out.getStepX() * lift, y, z + out.getStepZ() * lift, out, -w / 2 - FRAME, h, w + 2 * FRAME, FRAME, 0.12f, frame);
        block(ow, c, x + out.getStepX() * lift, y, z + out.getStepZ() * lift, out, -w / 2 - FRAME, 0, FRAME, h, 0.12f, frame);
        block(ow, c, x + out.getStepX() * lift, y, z + out.getStepZ() * lift, out, w / 2, 0, FRAME, h, 0.12f, frame);
        String json = Component.Serializer.toJson(Component.literal(String.join("\n", s.lines)).withStyle(st -> st.withBold(true).withColor(lightWall ? 0xF4F1E4 : 0x151515)), ow.registryAccess());
        try {
            Display.TextDisplay e = EntityType.TEXT_DISPLAY.create(ow);
            if (e == null) return;
            CompoundTag t = TagParser.parseTag("{background:0,billboard:\"fixed\",alignment:\"center\",shadow:" + (lightWall ? "1b" : "0b") + ",line_width:4000,view_range:3f,brightness:{sky:15,block:15},width:" + (w + 1) + "f,height:" + (h + 1) + "f,"
                    + "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[" + s.scale + "f," + s.scale + "f," + s.scale + "f]}}");
            t.putString("text", json);
            e.load(t);
            e.moveTo(x + out.getStepX() * 0.085, y + (h - (s.lines.size() * 10 - 1) * 0.025 * s.scale) / 2, z + out.getStepZ() * 0.085, out.toYRot(), 0f);
            e.addTag(PANEL + c.id);
            ow.addFreshEntity(e);
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("owner sign failed: {}", c.key, ex); }
    }
    private static void block(ServerLevel ow, Claim c, double x, double y, double z, Direction out, float dx, float dy, float w, float h, float deep, String id) {
        try {
            Display.BlockDisplay e = EntityType.BLOCK_DISPLAY.create(ow);
            if (e == null) return;
            e.load(TagParser.parseTag("{view_range:3f,width:" + (Math.abs(dx) * 2 + w + 1) + "f,height:" + (h + 1) + "f,block_state:{Name:\"" + id + "\"},"
                    + "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[" + dx + "f," + dy + "f,-0.05f],scale:[" + w + "f," + h + "f," + deep + "f]}}"));
            e.moveTo(x, y, z, out.toYRot(), 0f);
            e.addTag(PANEL + c.id);
            ow.addFreshEntity(e);
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("owner sign failed: {}", c.key, ex); }
    }
}
