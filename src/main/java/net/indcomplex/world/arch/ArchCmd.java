/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world.arch;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.world.Arch;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Dev: /indcarch street NATION [pos] (8 houses on both sides of a street plus a square with props), /indcarch props [pos]. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class ArchCmd {
    private ArchCmd() {}
    static final String[] PROPS = {"fountain", "fountain_small", "stall", "cafe", "planter_tree", "statue", "bench", "bunting", "well", "boat", "pier", "bridge", "steps", "signpost", "water_tank", "billboard", "fire_escape", "palm", "blossom_tree", "snowy_spruce", "firewood", "stone_lantern", "clay_pots", "hammock", "drying_rack", "mailbox", "vending"};
    static final String[] USES = {"home", "shop", "cafe", "flat", "office", "inn", "workshop", "warehouse", "home_corner", "rural_home"};

    @SubscribeEvent
    public static void cmds(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcarch").requires(s -> s.hasPermission(2))
            .then(Commands.literal("capture").then(Commands.argument("nation", StringArgumentType.word()).then(Commands.argument("use", StringArgumentType.word()).then(Commands.argument("name", StringArgumentType.word())
                .then(Commands.argument("from", BlockPosArgument.blockPos()).then(Commands.argument("to", BlockPosArgument.blockPos()).executes(c -> capture(c.getSource().getLevel(), StringArgumentType.getString(c, "nation"), StringArgumentType.getString(c, "use"), StringArgumentType.getString(c, "name"), BlockPosArgument.getBlockPos(c, "from"), BlockPosArgument.getBlockPos(c, "to"), c.getSource())))))))) 
            .then(Commands.literal("fronts").then(Commands.argument("nation", StringArgumentType.word()).then(Commands.argument("use", StringArgumentType.word()).then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                ServerLevel l = c.getSource().getLevel(); BlockPos o = BlockPosArgument.getBlockPos(c, "pos"); Arch.Put p = put(l); String n = StringArgumentType.getString(c, "nation"), u = StringArgumentType.getString(c, "use");
                for (int x = -2; x < 80; x++) for (int z = -2; z < 80; z++) for (int y = -1; y <= 30; y++) p.set(o.getX() + x, o.getY() + y, o.getZ() + z, y < 0 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
                Direction[] ds = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
                for (int i = 0; i < 4; i++) { boolean ns = i % 2 == 0; int w = 9, d = 12; Arch.house(p, n, u, o.getX() + (i % 2) * 30, o.getY(), o.getZ() + (i / 2) * 30, w, d, 3, ds[i], 5); }
                return 1; }))))) 
            .then(Commands.literal("landmark").then(Commands.argument("group", StringArgumentType.word()).then(Commands.argument("name", StringArgumentType.word()).then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                // one finished landmark building with its lettering, front south: for looking at it in game
                ServerLevel l = c.getSource().getLevel(); BlockPos o = BlockPosArgument.getBlockPos(c, "pos");
                var r = Arch.landmark(put(l), StringArgumentType.getString(c, "group"), StringArgumentType.getString(c, "name"), o.getX(), o.getY(), o.getZ(), Direction.SOUTH);
                if (r == null) { c.getSource().sendFailure(Component.literal("no such landmark")); return 0; }
                for (var t : r.labels()) net.indcomplex.world.Sites.label(l, t.x(), t.y(), t.z(), t.facing(), t.scale(), t.text(), t.color());
                return 1; })))))
            .then(Commands.literal("dumpblocks").then(Commands.argument("file", StringArgumentType.greedyString()).executes(c -> {
                try { java.util.List<String> l = new java.util.ArrayList<>(); for (var id : net.minecraft.core.registries.BuiltInRegistries.BLOCK.keySet()) l.add(id.toString()); java.util.Collections.sort(l);
                    java.nio.file.Files.write(java.nio.file.Path.of(StringArgumentType.getString(c, "file")), l); c.getSource().sendSuccess(() -> Component.literal("wrote " + l.size() + " block ids"), false); return 1;
                } catch (Exception ex) { c.getSource().sendFailure(Component.literal("" + ex)); return 0; } })))
            .then(Commands.literal("selftest").then(Commands.argument("nation", StringArgumentType.word()).then(Commands.argument("use", StringArgumentType.word()).then(Commands.argument("name", StringArgumentType.word()).then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                // 8 orientations: row 0 not mirrored, row 1 mirrored; fronts S W N E 40 apart. Used by tools/arch_selftest.py
                ServerLevel l = c.getSource().getLevel(); BlockPos o = BlockPosArgument.getBlockPos(c, "pos"); Arch.Put p = put(l); String n = StringArgumentType.getString(c, "nation"), u = StringArgumentType.getString(c, "use"), nm = StringArgumentType.getString(c, "name");
                for (int x = -2; x < 170; x++) for (int z = -2; z < 90; z++) for (int y = -1; y <= 60; y++) p.set(o.getX() + x, o.getY() + y, o.getZ() + z, y < 0 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
                Direction[] ds = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
                for (int m = 0; m < 2; m++) for (int i = 0; i < 4; i++) { var r = Tpl.placeNamed(p, n, u, nm, o.getX() + i * 40, o.getY(), o.getZ() + m * 45, ds[i], m == 1); if (r == null) { c.getSource().sendFailure(Component.literal("no such template")); return 0; } }
                return 1; }))))))
            .then(Commands.literal("time").then(Commands.argument("nation", StringArgumentType.word()).then(Commands.argument("use", StringArgumentType.word()).executes(c -> {
                String n = StringArgumentType.getString(c, "nation"), u = StringArgumentType.getString(c, "use"); long[] cnt = {0}; Arch.Put p = (x, y, z, s) -> cnt[0]++;
                Arch.house(p, n, u, 0, 0, 0, 12, 14, 3, Direction.SOUTH, 1); long t0 = System.nanoTime(); int k = 200; for (int i = 0; i < k; i++) Arch.house(p, n, u, 0, 0, 0, 12, 14, 3, Direction.values()[2 + i % 4], i);
                double ms = (System.nanoTime() - t0) / 1e6 / k; String msg = "indcarch time " + n + " " + u + ": " + String.format("%.3f", ms) + " ms per house (cached, " + (cnt[0] / (k + 1)) + " blocks, template=" + Arch.last().template() + ")"; System.out.println(msg);
                c.getSource().sendSuccess(() -> Component.literal(msg), false); return 1; }))))
            .then(Commands.literal("street").then(Commands.argument("nation", StringArgumentType.word())
                .executes(c -> street(c.getSource().getLevel(), BlockPos.containing(c.getSource().getPosition()).below(), StringArgumentType.getString(c, "nation"), c.getSource()))
                .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> street(c.getSource().getLevel(), BlockPosArgument.getBlockPos(c, "pos"), StringArgumentType.getString(c, "nation"), c.getSource())))))
            .then(Commands.literal("props").executes(c -> props(c.getSource().getLevel(), BlockPos.containing(c.getSource().getPosition()).below(), "spawn", c.getSource()))
                .then(Commands.argument("nation", StringArgumentType.word()).executes(c -> props(c.getSource().getLevel(), BlockPos.containing(c.getSource().getPosition()).below(), StringArgumentType.getString(c, "nation"), c.getSource()))
                    .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> props(c.getSource().getLevel(), BlockPosArgument.getBlockPos(c, "pos"), StringArgumentType.getString(c, "nation"), c.getSource()))))));
    }

    static Arch.Put put(ServerLevel l) { return (x, y, z, s) -> l.setBlock(new BlockPos(x, y, z), s, 2 | 16); }

    static int props(ServerLevel l, BlockPos o, String nation, net.minecraft.commands.CommandSourceStack src) {
        Arch.Put p = put(l); St st = St.of(nation); BlockState pave = st.paving;
        for (int x = -2; x < 100; x++) for (int z = -2; z < 60; z++) for (int y = -1; y <= 30; y++) p.set(o.getX() + x, o.getY() + y, o.getZ() + z, y < 0 ? pave : Blocks.AIR.defaultBlockState());
        int cx = 0, cz = 0, rowH = 0, n = 0;
        for (String k : PROPS) { int[] s = Arch.size(k); if (cx + s[0] > 96) { cx = 0; cz += rowH + 4; rowH = 0; }
            if (k.equals("boat") || k.equals("pier")) { for (int i = 0; i < s[0]; i++) for (int j = 0; j < s[1]; j++) for (int y = -1; y <= 0; y++) p.set(o.getX() + cx + i, o.getY() + y, o.getZ() + cz + j, y == -1 ? Blocks.WATER.defaultBlockState() : Blocks.WATER.defaultBlockState()); }
            Arch.prop(p, nation, k, o.getX() + cx, o.getY(), o.getZ() + cz, Direction.SOUTH, 7 + n++);
            cx += s[0] + 3; rowH = Math.max(rowH, s[1]); }
        src.sendSuccess(() -> Component.literal("indcarch props at " + o.toShortString() + " nation " + nation), false);
        return 1;
    }

    static int street(ServerLevel l, BlockPos o, String nation, net.minecraft.commands.CommandSourceStack src) {
        Arch.Put p = put(l); St st = St.of(nation); BlockState pave = st.paving, pave2 = st.paving2, air = Blocks.AIR.defaultBlockState();
        int X = o.getX(), Y = o.getY(), Z = o.getZ(); long t0 = System.nanoTime();
        for (int x = -2; x < 150; x++) for (int z = -20; z < 48; z++) for (int y = -1; y <= 40; y++) p.set(X + x, Y + y, Z + z, y < 0 ? pave2 : air);
        // road z 0..6 : sidewalks z 0 and 6, road 1..5
        for (int x = -2; x < 150; x++) for (int z = 0; z <= 6; z++) p.set(X + x, Y, Z + z, z == 0 || z == 6 ? pave2 : pave);
        long total = 0; int hs = 0;
        for (int side = 0; side < 2; side++) { long a = System.nanoTime();
            for (Arch.Slot sl : Arch.row(nation, side == 0 ? java.util.List.of("shop") : java.util.List.of("cafe", "inn"), java.util.List.of("shop", "home", "flat", "office"), 52, 18, 100 + side)) {
                Arch.Choice c = sl.c(); Arch.place(p, nation, c, X + sl.at(), Y, side == 0 ? Z - c.d() : Z + 7, side == 0 ? Direction.SOUTH : Direction.NORTH, 100 + hs, null); hs++; }
            total += System.nanoTime() - a; }
        // rural variants behind: one row
        int rx = 0; for (int i = 0; i < 4; i++) { int w = 9; Arch.house(p, nation, "rural_home", X + rx, Y, Z + 28, w + 6, 16, 2, Direction.NORTH, 300 + i); rx += w + 8; }
        // square
        int sx = 58; for (int x = sx; x < sx + 0; x++) {}
        int ox = X + 40 + 4, oz = Z + 7 + 2;
        Arch.prop(p, nation, "fountain", ox, Y, oz, Direction.SOUTH, 1);
        String[] ring = {"planter_tree", "bench", "stall", "cafe", "statue", "bunting", "well", "signpost", "palm", "snowy_spruce", "vending", "mailbox"};
        int px = 0; for (String k : ring) { int[] s = Arch.size(k); Arch.prop(p, nation, k, ox + 15 + px, Y, oz + 1, Direction.SOUTH, 3); px += s[0] + 2; if (px > 40) break; }
        final long ms = total / 1000;
        src.sendSuccess(() -> Component.literal("indcarch street " + nation + " at " + o.toShortString() + "; " + (ms / 8) + " us avg per house"), false);
        return 1;
    }

    /** Saves the blocks between two corners (street built with front SOUTH) as a structure template into src/main/resources of the mod dir (dev only). */
    static int capture(ServerLevel l, String nation, String use, String name, BlockPos a, BlockPos b, net.minecraft.commands.CommandSourceStack src) {
        BlockPos lo = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())), hi = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate t = new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate();
        t.fillFromWorld(l, lo, hi.subtract(lo).offset(1, 1, 1), false, Blocks.STRUCTURE_VOID);
        java.io.File dir = new java.io.File(new java.io.File("").getAbsoluteFile().getParentFile(), "src/main/resources/data/indcomplex/structure/arch/" + nation + "/" + use);
        try { dir.mkdirs(); net.minecraft.nbt.CompoundTag tag = t.save(new net.minecraft.nbt.CompoundTag()); net.minecraft.nbt.NbtIo.writeCompressed(tag, new java.io.File(dir, name + ".nbt").toPath());
            src.sendSuccess(() -> Component.literal("captured " + name + " " + (hi.getX() - lo.getX() + 1) + "x" + (hi.getY() - lo.getY() + 1) + "x" + (hi.getZ() - lo.getZ() + 1) + " to " + dir), false); return 1;
        } catch (Exception ex) { src.sendFailure(Component.literal("capture failed " + ex)); return 0; }
    }
}
