/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.sentry;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.defense.GunType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;

/** /indc sentry give|mode|ammo|list|test (ops). */
final class SentryCommands {
    private SentryCommands() {}
    static void register(RegisterCommandsEvent e) {
        var give = Commands.literal("give").then(Commands.argument("kind", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("light", "heavy", "robot", "rifle", "sniper", "cram", "bofors", "five"), b))
                .executes(c -> give(c.getSource(), StringArgumentType.getString(c, "kind"), 1))
                .then(Commands.argument("n", IntegerArgumentType.integer(1, 16)).executes(c -> give(c.getSource(), StringArgumentType.getString(c, "kind"), IntegerArgumentType.getInteger(c, "n")))));
        var mode = Commands.literal("mode").then(Commands.argument("mode", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("off", "hostile", "trespass", "everyone", "police_on", "police_off", "ground_on", "ground_off"), b))
                .executes(c -> mode(c.getSource(), StringArgumentType.getString(c, "mode"))));
        var ammo = Commands.literal("ammo").then(Commands.argument("n", IntegerArgumentType.integer(1, 256)).executes(c -> ammo(c.getSource(), IntegerArgumentType.getInteger(c, "n"))));
        var list = Commands.literal("list").executes(c -> list(c.getSource()));
        var test = Commands.literal("test").executes(c -> test(c.getSource()))
                .then(Commands.argument("kind", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("light", "rifle", "sniper", "cram", "bofors", "five"), b))
                        .executes(c -> testKind(c.getSource(), StringArgumentType.getString(c, "kind"))));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2))
                .then(Commands.literal("sentry").then(give).then(mode).then(ammo).then(list).then(test)));
    }

    static int give(CommandSourceStack s, String kind, int n) {
        ServerPlayer p; try { p = s.getPlayerOrException(); } catch (Exception ex) { return 0; }
        ItemStack st = switch (kind) { case "heavy" -> new ItemStack(Sentry.HEAVY_ITEM.get(), n); case "rifle" -> new ItemStack(Sentry.RIFLE_ITEM.get(), n); case "sniper", "50" -> new ItemStack(Sentry.S50_ITEM.get(), n);
            case "cram" -> new ItemStack(Sentry.CRAM_ITEM.get(), n); case "bofors" -> new ItemStack(Sentry.BOFORS_ITEM.get(), n); case "five" -> new ItemStack(Sentry.FIVE_ITEM.get(), n); case "robot" -> new ItemStack(net.indcomplex.printing.Printing.SENTRY_ROBOT.get(), n);
            default -> new ItemStack(Sentry.LIGHT_ITEM.get(), n); };
        if (!p.getInventory().add(st)) p.drop(st, false);
        s.sendSuccess(() -> Component.literal("Gave " + n + " " + kind + " sentry."), false);
        return 1;
    }

    static SentryBE nearest(CommandSourceStack s, double r) {
        SentryBE best = null; double bd = r * r;
        for (SentryBE b : SentryBE.LIVE) {
            if (b.getLevel() != s.getLevel()) continue;
            double d = b.getBlockPos().distToCenterSqr(s.getPosition());
            if (d < bd) { bd = d; best = b; }
        }
        return best;
    }
    static int mode(CommandSourceStack s, String m) {
        SentryBE be = nearest(s, 12);
        if (be == null) { s.sendFailure(Component.literal("No sentry within 12 blocks.")); return 0; }
        switch (m) {
            case "off" -> be.mode = Sentry.OFF; case "hostile" -> be.mode = Sentry.HOSTILE; case "trespass" -> be.mode = Sentry.TRESPASS; case "everyone" -> be.mode = Sentry.EVERYONE;
            case "police_on" -> be.police = true; case "police_off" -> be.police = false; case "ground_on" -> be.ground = true; case "ground_off" -> be.ground = false;
            default -> { s.sendFailure(Component.literal("off | hostile | trespass | everyone | police_on | police_off")); return 0; }
        }
        be.setChanged();
        s.sendSuccess(() -> Component.literal(be.type().title + " at " + be.getBlockPos().toShortString() + ": " + Sentry.MODE_NAMES[be.mode] + (be.police ? " + police" : "")), false);
        return 1;
    }
    static int ammo(CommandSourceStack s, int n) {
        SentryBE be = nearest(s, 12);
        if (be == null) { s.sendFailure(Component.literal("No sentry within 12 blocks.")); return 0; }
        if (be.type().stores()) be.addAmmo(be.type().can(), n);
        else { ItemStack st = new ItemStack(GunType.ASSAULT.ammo(), n); for (int i = 0; i < 4 && !st.isEmpty(); i++) st = be.inv.insertItem(i, st, false); }
        s.sendSuccess(() -> Component.literal("Rounds now: " + be.rounds()), false);
        return 1;
    }
    static int list(CommandSourceStack s) {
        int n = 0;
        for (SentryBE b : SentryBE.LIVE) {
            if (b.getLevel() != s.getLevel() || b.getBlockPos().distToCenterSqr(s.getPosition()) > 64 * 64) continue;
            n++;
            final SentryBE f = b;
            s.sendSuccess(() -> Component.literal(f.type().title + " " + f.getBlockPos().toShortString() + " owner " + f.ownerName + " | " + Sentry.MODE_NAMES[f.mode]
                    + (f.effectiveMode() != f.mode ? " (acts as " + Sentry.MODE_NAMES[f.effectiveMode()] + ")" : "") + (f.police ? " +police" : "") + " | rounds " + f.rounds()
                    + " | range " + f.maxRange() + " | friends " + f.friends.size() + (f.engaged ? " | ENGAGED" : "")), false);
        }
        final int total = n;
        s.sendSuccess(() -> Component.literal(total + " sentries within 64 blocks."), false);
        return n;
    }

    /** A light sentry in Hostile mode with 64 rifle rounds, two zombies (no AI, pumpkin helmets so the sun leaves them alone) and a villager dummy it must NOT shoot. */
    static int test(CommandSourceStack s) {
        ServerPlayer p; try { p = s.getPlayerOrException(); } catch (Exception ex) { return 0; }
        ServerLevel lv = p.serverLevel();
        Direction d = p.getDirection();
        BlockPos base = p.blockPosition().relative(d, 4);
        BlockPos at = lv.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, base);
        lv.setBlock(at, Sentry.LIGHT.get().defaultBlockState(), 3);
        if (lv.getBlockEntity(at) instanceof SentryBE be) {
            be.setOwner(p); be.mode = Sentry.HOSTILE;
            be.inv.setStackInSlot(0, new ItemStack(GunType.ASSAULT.ammo(), 64));
        }
        BlockPos z1 = lv.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.relative(d, 9).relative(d.getClockWise(), 2));
        BlockPos z2 = lv.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.relative(d, 13).relative(d.getCounterClockWise(), 3));
        BlockPos dm = lv.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.relative(d, 7).relative(d.getCounterClockWise(), 3));
        int[] ok = {0};
        for (BlockPos q : new BlockPos[]{z1, z2}) {
            Mob z = EntityType.ZOMBIE.create(lv);
            if (z == null) continue;
            z.moveTo(q.getX() + .5, q.getY(), q.getZ() + .5, 0, 0); z.setNoAi(true); z.setPersistenceRequired();
            z.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
            if (lv.addFreshEntity(z)) ok[0]++;
        }
        Mob v = EntityType.VILLAGER.create(lv);
        if (v != null) { v.moveTo(dm.getX() + .5, dm.getY(), dm.getZ() + .5, 0, 0); v.setNoAi(true); v.setPersistenceRequired(); v.setCustomName(Component.literal("Dummy")); lv.addFreshEntity(v); }
        s.sendSuccess(() -> Component.literal("Test set: light sentry at " + at.toShortString() + " (Hostile, 64 rounds), zombies at " + z1.toShortString() + " " + z2.toShortString() + " (" + ok[0] + " spawned), villager dummy at " + dm.toShortString() + " (it should be ignored)."), false);
        return 1;
    }

    /** One calibre sentry in Hostile mode with a big load, and targets it suits: zombies (rifle, sniper), or an unmanned attack helicopter hovering over the field (CRAM, gun turrets) plus a zombie. */
    static int testKind(CommandSourceStack s, String kind) {
        if (kind.equals("light")) return test(s);
        ServerPlayer p; try { p = s.getPlayerOrException(); } catch (Exception ex) { return 0; }
        ServerLevel lv = p.serverLevel();
        Direction d = p.getDirection();
        BlockPos at = lv.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.blockPosition().relative(d, 5));
        var blk = switch (kind) { case "rifle" -> Sentry.RIFLE.get(); case "sniper" -> Sentry.S50.get(); case "cram" -> Sentry.CRAM.get(); case "five" -> Sentry.FIVE.get(); default -> Sentry.BOFORS.get(); };
        lv.setBlock(at, blk.defaultBlockState(), 3);
        if (!(lv.getBlockEntity(at) instanceof SentryBE be)) return 0;
        be.setOwner(p); be.mode = Sentry.HOSTILE; be.fitNow();
        be.addAmmo(be.type().can(), 3);
        int n = 0;
        int[][] zs = kind.equals("sniper") ? new int[][]{{30, 3}, {45, -4}} : new int[][]{{9, 2}, {14, -3}};
        for (int[] z : zs) {
            BlockPos q = lv.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.relative(d, z[0]).relative(d.getClockWise(), z[1]));
            Mob m = EntityType.ZOMBIE.create(lv);
            if (m == null) continue;
            m.moveTo(q.getX() + .5, q.getY(), q.getZ() + .5, 0, 0); m.setNoAi(true); m.setPersistenceRequired();
            m.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
            if (lv.addFreshEntity(m)) n++;
        }
        String extra = "";
        if (be.type().aa()) {
            var heli = net.indcomplex.vehicles.Vehicles.ATTACK_HELI.get().create(lv);
            if (heli != null) {
                BlockPos q = at.relative(d, 20).above(14);
                heli.moveTo(q.getX() + .5, q.getY(), q.getZ() + .5, 0, 0); heli.setNoGravity(true);
                if (lv.addFreshEntity(heli)) extra = ", unmanned attack helicopter at " + q.toShortString() + " (" + (int) heli.health() + " hp)";
            }
        }
        final String ex2 = extra; final int zn = n;
        s.sendSuccess(() -> Component.literal("Test set: " + be.type().title + " at " + at.toShortString() + " (Hostile, " + be.rounds() + " rounds), " + zn + " zombies" + ex2 + (kind.equals("cram") ? " (CRAM ignores ground targets)" : "") + "."), false);
        return 1;
    }
}
