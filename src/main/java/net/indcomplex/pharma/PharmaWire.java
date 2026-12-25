/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import net.indcomplex.core.Hooks;
import net.indcomplex.security.SecBlocks;
import net.indcomplex.townlife.Plot;
import net.indcomplex.underworld.Underworld;
import net.indcomplex.underworld.StashCrateBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * ONE place that puts every pharma FUNCTION block into a building. A building (code shell now, hand-drawn template later) only has to produce a list of
 * marks (kind + local x,y,z + local facing); {@link #wire} turns them into blocks, NPCs and guards. The shell never places function blocks itself.
 * Kinds: counter desk dealer cabinet fridge safe till | fence_desk goods_crate cash_crate | vault_door siren camera | guard (post in text) | npc (text = "role|skin|name")
 */
public final class PharmaWire {
    private PharmaWire() {}
    public record Mark(String kind, int x, int y, int z, Direction f, String text) {}

    public static final class Marks {
        public final List<Mark> list = new ArrayList<>();
        public Marks add(String kind, int x, int y, int z, Direction f) { list.add(new Mark(kind, x, y, z, f, "")); return this; }
        public Marks add(String kind, int x, int y, int z, Direction f, String text) { list.add(new Mark(kind, x, y, z, f, text)); return this; }
        public List<Mark> of(String kind) { List<Mark> r = new ArrayList<>(); for (Mark m : list) if (m.kind.equals(kind)) r.add(m); return r; }
    }

    static BlockState state(String kind, Direction f) {
        Block b = switch (kind) {
            case "counter" -> PharmaBlocks.COUNTER.get();
            case "desk" -> PharmaBlocks.DESK.get();
            case "dealer" -> PharmaBlocks.DEALER.get();
            case "cabinet" -> PharmaBlocks.CABINET.get();
            case "fridge" -> PharmaBlocks.FRIDGE.get();
            case "safe" -> PharmaBlocks.SAFE.get();
            case "till" -> PharmaBlocks.TILL.get();
            case "fence_desk" -> SecBlocks.FENCE_DESK.get();
            case "goods_crate", "cash_crate" -> Underworld.CRATE.get();
            case "siren" -> SecBlocks.ALARM_SIREN.get();
            case "camera" -> SecBlocks.SECURITY_CAMERA.get();
            default -> null;
        };
        if (b == null) return null;
        BlockState s = b.defaultBlockState();
        if (s.hasProperty(HorizontalDirectionalBlock.FACING)) s = s.setValue(HorizontalDirectionalBlock.FACING, f);
        if (kind.equals("cash_crate") && s.hasProperty(StashCrateBlock.CASH)) s = s.setValue(StashCrateBlock.CASH, true);
        return s;
    }

    /** Guards with a site tag are topped up by their site (loose), the others stand at a place that stays. */
    private static net.minecraft.world.entity.Entity guard(ServerLevel lv, BlockPos pos, String text, String tag) {
        String post = text.isEmpty() ? "hq" : text;
        return tag != null ? net.indcomplex.security.LooseGuards.spawn(lv, pos, post) : Hooks.spawnGuard.spawn(lv, pos, null, post);
    }

    /** Place every mark. guardTag: applied to guards (labs use "uw_site_<id>"), may be null. Vault doors and guards go in the plot's after-build hook. */
    public static void wire(Plot p, Marks marks, String guardTag, Consumer<BlockPos> crateSink) {
        ServerLevel lv = p.lv;
        List<Runnable> late = new ArrayList<>();
        for (Mark m : marks.list) {
            Direction f = p.wd(m.f);
            BlockPos pos = p.wp(m.x, m.y, m.z);
            switch (m.kind) {
                case "vault_door" -> late.add(() -> {
                    if (!lv.getBlockState(pos).canBeReplaced()) lv.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                    lv.setBlock(pos, SecBlocks.VAULT_DOOR.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, f), 3);
                });
                case "guard" -> late.add(() -> {
                    try { var e = guard(lv, pos, m.text, guardTag); if (e != null && guardTag != null) e.addTag(guardTag); }
                    catch (Exception ignored) { }
                });
                case "npc" -> { String[] t = m.text.split("\\|"); p.npcs.add(new Plot.NpcSpec(pos, t[0], t.length > 1 && !t[1].isEmpty() ? t[1] : null, t.length > 2 ? t[2] : null, "shop")); }
                default -> {
                    BlockState s = state(m.kind, f);
                    if (s != null) { p.set(m.x, m.y, m.z, s); if (crateSink != null && m.kind.endsWith("_crate")) crateSink.accept(pos); }
                }
            }
        }
        p.then(() -> { for (Runnable r : late) { try { r.run(); } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("pharma wire failed", ex); } } });
    }

    /** A mark already in world coordinates (from a hand-drawn template's Placed.marks()). */
    public record WMark(String kind, BlockPos pos, Direction f, String text) {}

    /** Same as {@link #wire} but for world-space marks of a template placed straight into the plot's ops. Function blocks are appended AFTER the template ops, so they replace its cells. */
    public static void wireWorld(Plot p, java.util.List<WMark> marks, String guardTag, Consumer<BlockPos> crateSink) {
        ServerLevel lv = p.lv;
        List<Runnable> late = new ArrayList<>();
        for (WMark m : marks) {
            BlockPos pos = m.pos(); Direction f = m.f() == null ? Direction.SOUTH : m.f();
            switch (m.kind()) {
                case "vault_door" -> late.add(() -> {
                    for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 0; dy < 3; dy++) {   // clear a 3x3 opening (either axis) for the door frame
                        BlockPos q = pos.offset(dx, dy, dz);
                        boolean along = f.getAxis() == Direction.Axis.Z ? (dz == 0 && Math.abs(dx) <= 1) : (dx == 0 && Math.abs(dz) <= 1);
                        if (along) lv.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                    }
                    lv.setBlock(pos, SecBlocks.VAULT_DOOR.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, f), 3);
                });
                case "guard" -> late.add(() -> {
                    try { var e = guard(lv, pos, m.text(), guardTag); if (e != null && guardTag != null) e.addTag(guardTag); } catch (Exception ignored) { }
                });
                case "npc" -> { String[] t = m.text().split("\\|"); p.npcs.add(new Plot.NpcSpec(pos, t[0], t.length > 1 && !t[1].isEmpty() ? t[1] : null, t.length > 2 ? t[2] : null, "shop")); }
                default -> {
                    BlockState s = state(m.kind(), f);
                    if (s != null) { p.ops.add(new Plot.Op(pos, s, null)); if (crateSink != null && m.kind().endsWith("_crate")) crateSink.accept(pos); }
                }
            }
        }
        p.then(() -> { for (Runnable r : late) { try { r.run(); } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("pharma wire failed", ex); } } });
    }
}
