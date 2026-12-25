/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.routines;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.function.Consumer;

public final class Routines {
    private Routines() {}
    public static DeferredBlock<LampBlock> LAMP;
    public static DeferredBlock<LitWindowBlock> LIT_WINDOW;
    public static DeferredBlock<LitWindowPaneBlock> LIT_PANE;
    public static DeferredItem<Item> LAMP_ITEM, WINDOW_ITEM, PANE_ITEM;
    public static DeferredHolder<SoundEvent, SoundEvent> WHISTLE;

    public static void init(IEventBus modBus) {
        LAMP = Reg.BLOCKS.register("street_lamp", () -> new LampBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2f, 6f).sound(SoundType.METAL).noOcclusion()
                .lightLevel(s -> s.getValue(LampBlock.PART) == LampBlock.Part.HEAD && s.getValue(LampBlock.LIT) ? 15 : 0)));
        LIT_WINDOW = Reg.BLOCKS.register("lit_window", () -> new LitWindowBlock(BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(0.3f).sound(SoundType.GLASS).noOcclusion()
                .isValidSpawn((s, g, p, t) -> false).isRedstoneConductor((s, g, p) -> false).isSuffocating((s, g, p) -> false).isViewBlocking((s, g, p) -> false)
                .lightLevel(s -> s.getValue(LitWindowBlock.LIT) ? 13 : 0)));
        LIT_PANE = Reg.BLOCKS.register("lit_window_pane", () -> new LitWindowPaneBlock(BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(0.3f).sound(SoundType.GLASS).noOcclusion()
                .lightLevel(s -> s.getValue(LitWindowPaneBlock.LIT) ? 12 : 0)));
        LAMP_ITEM = Reg.item("street_lamp", p -> new BlockItem(LAMP.get(), p), Reg.Tab.PARTS);
        WINDOW_ITEM = Reg.item("lit_window", p -> new BlockItem(LIT_WINDOW.get(), p), Reg.Tab.PARTS);
        PANE_ITEM = Reg.item("lit_window_pane", p -> new BlockItem(LIT_PANE.get(), p), Reg.Tab.PARTS);
        WHISTLE = Reg.sound("shift_whistle");

        Hooks.townNight = Hours::isNight;
        Hooks.settlementBuilt.add(Zones::onSettlement);
        // NPC shops: closed at night. The online market (Tablet / Market Terminal) calls the economy directly and never passes through here.
        final Hooks.MarketOpener prev = Hooks.openMarket;
        Hooks.openMarket = (p, company, inPerson) -> {
            if (inPerson && !Hours.companyOpen(p.level(), company)) { Hours.sayClosed(p, Hours.displayName(company)); return; }
            prev.open(p, company, inPerson);
        };
        NeoForge.EVENT_BUS.addListener(Routines::onTick);
        NeoForge.EVENT_BUS.addListener(Routines::onStarted);
        NeoForge.EVENT_BUS.addListener(Routines::onCommands);
    }

    static void onStarted(ServerStartedEvent e) {
        for (String id : new String[]{"cornerstone_realty", "machinist_union"}) {
            Consumer<ServerPlayer> old = Hooks.services.get(id);
            if (old == null || old instanceof Wrapped) continue;
            final String fid = id;
            Hooks.services.put(id, new Wrapped(old, fid));
        }
        ServerLevel ow = e.getServer().overworld();
        BlockPos c = Hooks.townCenter.get(ow);
        if (c != null) RoutData.get(ow).addZone(c.getX(), c.getZ(), 130);
    }
    record Wrapped(Consumer<ServerPlayer> inner, String id) implements Consumer<ServerPlayer> {
        @Override public void accept(ServerPlayer p) {
            if (!Hours.companyOpen(p.level(), id)) { Hours.sayClosed(p, Hours.displayName(id)); return; }
            inner.accept(p);
        }
    }

    static void onTick(ServerTickEvent.Post e) {
        ServerLevel ow = e.getServer().overworld();
        long gt = ow.getGameTime();
        Switcher.tick(ow, gt);
        Whistle.tick(ow);
        if (gt % 100 == 7) for (ServerPlayer p : ow.players()) Zones.learn(ow, p);
    }

    // ------------------------------------------------------------------ dev commands
    static int[] count(ServerLevel lv, int cx, int cz) {
        int[] r = new int[4];     // lamp heads, lamp heads lit, windows, windows lit
        LevelChunk ch = lv.getChunkSource().getChunkNow(cx, cz);
        if (ch == null) return r;
        for (var sec : ch.getSections()) {
            if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(Switcher::isMine)) continue;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                var s = sec.getBlockState(x, y, z);
                if (s.is(LAMP.get())) { if (s.getValue(LampBlock.PART) == LampBlock.Part.HEAD) { r[0]++; if (s.getValue(LampBlock.LIT)) r[1]++; } }
                else if (s.is(LIT_WINDOW.get())) { r[2]++; if (s.getValue(LitWindowBlock.LIT)) r[3]++; }
                else if (s.is(LIT_PANE.get())) { r[2]++; if (s.getValue(LitWindowPaneBlock.LIT)) r[3]++; }
            }
        }
        return r;
    }

    static void onCommands(RegisterCommandsEvent e) {
        var root = Commands.literal("indc").requires(c -> c.hasPermission(2));
        var rt = Commands.literal("routines");
        rt.then(Commands.literal("status").executes(c -> {
            var src = c.getSource(); ServerLevel lv = src.getLevel();
            int[] tot = new int[4];
            BlockPos at = BlockPos.containing(src.getPosition());
            for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) { int[] q = count(lv, (at.getX() >> 4) + dx, (at.getZ() >> 4) + dz); for (int i = 0; i < 4; i++) tot[i] += q[i]; }
            RoutData rd = RoutData.get(lv);
            String line1 = "routines: time " + Hours.clock(lv) + " (tick " + Hours.tod(lv) + ") night=" + Hooks.townNight.test(lv) + " shopsOpen=" + Hours.isOpen(lv, "shop") + " casinoOpen=" + Hours.isOpen(lv, "casino");
            String line2 = "lamps lit " + tot[1] + "/" + tot[0] + ", windows lit " + tot[3] + "/" + tot[2] + " (within 5 chunks); zones " + rd.zones.size() + ", inZone=" + rd.inZone(at.getX(), at.getZ()) + ", chunks done " + rd.done.size();
            String line3 = "stats: chunk passes " + Switcher.statChunks + ", converted " + Switcher.statConv + " (lamps " + Switcher.statLamps + "), flips " + Switcher.statFlips + ", walkers " + Routine.statWalkers + ", whistles " + Whistle.blown;
            for (String s : new String[]{line1, line2, line3}) { src.sendSuccess(() -> Component.literal(s), false); net.indcomplex.IndComplex.LOG.info(s); }
            return 1;
        }));
        rt.then(Commands.literal("relight").executes(c -> relight(c.getSource(), 3))
                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 8)).executes(c -> relight(c.getSource(), IntegerArgumentType.getInteger(c, "radius")))));
        rt.then(Commands.literal("zone").then(Commands.argument("r", IntegerArgumentType.integer(8, 400)).executes(c -> {
            BlockPos p = BlockPos.containing(c.getSource().getPosition());
            RoutData.get(c.getSource().getLevel()).addZone(p.getX(), p.getZ(), IntegerArgumentType.getInteger(c, "r"));
            c.getSource().sendSuccess(() -> Component.literal("routines: town zone added at " + p.toShortString()), false); return 1; })));
        rt.then(Commands.literal("lamp").executes(c -> {
            var pl = c.getSource().getPlayerOrException();
            BlockPos p = pl.blockPosition().relative(pl.getDirection(), 3);
            boolean ok = Lamps.place(pl.serverLevel(), p, pl.getDirection().getOpposite(), LampBlock.HEIGHT);
            c.getSource().sendSuccess(() -> Component.literal("routines: lamp " + (ok ? "placed at " + p.toShortString() : "blocked")), false); return 1; }));
        rt.then(Commands.literal("whistle").executes(c -> {
            int n = Whistle.blow(c.getSource().getLevel(), "dev");
            c.getSource().sendSuccess(() -> Component.literal("routines: whistle blown at " + n + " industrial sites"), false); return n; }));
        rt.then(Commands.literal("whistle").then(Commands.literal("here").executes(c -> {
            var pl = c.getSource().getPlayerOrException();
            pl.serverLevel().playSeededSound(null, pl.getX(), pl.getY() + 10, pl.getZ(), WHISTLE.get(), net.minecraft.sounds.SoundSource.AMBIENT, 4.0f, 1.0f, 1L);
            net.indcomplex.IndComplex.LOG.info("routines: shift whistle (dev) at {}", pl.blockPosition().toShortString());
            c.getSource().sendSuccess(() -> Component.literal("routines: whistle played here"), false); return 1; })));
        rt.then(Commands.literal("goto").executes(c -> {
            var pl = c.getSource().getPlayerOrException();
            BlockPos t = Hooks.townCenter.get(pl.serverLevel());
            if (t == null) { c.getSource().sendFailure(Component.literal("routines: no town center")); return 0; }
            int y = pl.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, t.getX(), t.getZ());
            pl.teleportTo(t.getX() + 0.5, y + 1, t.getZ() + 0.5);
            c.getSource().sendSuccess(() -> Component.literal("routines: at town center " + t.toShortString()), false); return 1; }));
        rt.then(Commands.literal("hours").executes(c -> {
            ServerLevel lv = c.getSource().getLevel();
            String s = "routines: " + Hours.clock(lv) + " shop=" + Hours.isOpen(lv, "shop") + " online=" + Hours.isOpen(lv, "online") + " casino=" + Hours.isOpen(lv, "casino") + " gas=" + Hours.isOpen(lv, "gas") + " bar=" + Hours.isOpen(lv, "bar");
            c.getSource().sendSuccess(() -> Component.literal(s), false); net.indcomplex.IndComplex.LOG.info(s); return 1; }));
        rt.then(Commands.literal("clerk").executes(c -> {
            var pl = c.getSource().getPlayerOrException();
            BlockPos p = pl.blockPosition().relative(pl.getDirection(), 2);
            var en = Hooks.spawnNpc.spawn(pl.serverLevel(), p, "keystone_steel", "clerk");
            c.getSource().sendSuccess(() -> Component.literal("routines: clerk " + (en == null ? "not spawned" : "spawned at " + p.toShortString())), false); return 1; }));
        rt.then(Commands.literal("talk").then(Commands.argument("company", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
            var pl = c.getSource().getPlayerOrException();
            Hooks.openMarket.open(pl, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "company"), true); return 1; })));
        rt.then(Commands.literal("npcs").executes(c -> {
            var pl = c.getSource().getPlayerOrException(); int n = 0, moving = 0, home = 0, shown = 0;
            for (var t : pl.serverLevel().getEntitiesOfClass(net.indcomplex.townlife.TownNpc.class, pl.getBoundingBox().inflate(100, 60, 100))) {
                n++; boolean mv = !t.getNavigation().isDone(); if (mv) moving++;
                double d = Math.sqrt(t.distanceToSqr(t.homePos().getX() + 0.5, t.homePos().getY(), t.homePos().getZ() + 0.5)); if (d < 4) home++;
                if (shown++ < 12) net.indcomplex.IndComplex.LOG.info("routines: npc {} role={} group='{}' dHome={} moving={} at {}", t.npcName(), t.role(), t.groupName(), (int) d, mv, t.blockPosition().toShortString());
            }
            final int fn = n, fm = moving, fh = home; String tm = Hours.clock(pl.serverLevel());
            c.getSource().sendSuccess(() -> Component.literal("routines: " + fn + " residents near, " + fm + " walking, " + fh + " at home (" + tm + ")"), false);
            net.indcomplex.IndComplex.LOG.info("routines: {} residents near, {} walking, {} at home ({})", fn, fm, fh, tm);
            return 1; }));
        root.then(rt);
        e.getDispatcher().register(root);
    }

    static int relight(net.minecraft.commands.CommandSourceStack src, int r) {
        ServerLevel lv = src.getLevel(); BlockPos at = BlockPos.containing(src.getPosition());
        int ep = Glow.epoch(lv), changed = 0;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) changed += Switcher.visit(lv, (at.getX() >> 4) + dx, (at.getZ() >> 4) + dz, ep, true);
        final int ch = changed;
        src.sendSuccess(() -> Component.literal("routines: relight changed " + ch + " blocks in " + (2 * r + 1) + "x" + (2 * r + 1) + " chunks"), false);
        net.indcomplex.IndComplex.LOG.info("routines: relight changed {} blocks", ch);
        return changed;
    }
}
