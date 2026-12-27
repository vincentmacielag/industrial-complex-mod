/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.law;

import net.indcomplex.core.Hooks;
import net.indcomplex.security.Alarms;
import net.indcomplex.security.SecItems;
import net.indcomplex.security.Wanted;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import java.util.*;

/** Busted -> cell -> bail / sentence / breakout. */
public final class Arrest {
    private Arrest() {}
    private record Pick(BlockPos door, long start) {}
    private static final class Drill { BlockPos door; int prog; }
    private static final Map<UUID, Pick> PICKS = new HashMap<>();
    private static final Map<UUID, Drill> DRILLS = new HashMap<>();

    public static boolean isJailed(Player p) {
        if (!(p instanceof ServerPlayer sp) || sp.getServer() == null) return false;
        return LawData.get(sp.getServer()).jailed.containsKey(p.getUUID());
    }

    // ------------------------------------------------------------------ bust
    public static void bust(ServerPlayer p, Entity by) {
        if (isJailed(p) || !p.isAlive() || p.isSpectator()) return;
        if (p.isCreative() && !p.getPersistentData().getBoolean("indc_force_bust")) return;
        MinecraftServer srv = p.server; ServerLevel ow = srv.overworld();
        LawData d = LawData.get(srv);
        int stars = Math.max(2, Wanted.level(p));
        // confiscate hot loot + break-in tools (lockpicks are kept so a breakout is possible)
        int taken = 0; var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            if (SecItems.isLoot(s) || s.getItem() == SecItems.THERMAL_DRILL.get() || s.getItem() == SecItems.BOLT_CUTTERS.get() || s.getItem() == SecItems.BREACHING_CHARGE.get()) { taken += s.getCount(); inv.setItem(i, ItemStack.EMPTY); }
        }
        Wanted.clear(p); Alarms.forget(p);
        Law.SEEN.remove(p.getUUID());
        d.crimes.remove(p.getUUID());
        p.getPersistentData().remove("indc_tased");
        p.removeAllEffects(); p.stopRiding(); p.clearFire();
        p.setHealth(Math.max(p.getHealth(), 10f));
        LawData.Station st = Stations.stationFor(ow, p);
        int cell = freeCell(d, st);
        LawData.Cell c = st.cells.get(cell);
        LawData.Jail j = new LawData.Jail();
        j.station = st.id; j.cell = cell; j.stars = stars; j.start = ow.getGameTime();
        int secs = LawConfig.sentenceSecs(stars);
        j.release = j.start + secs * 20L;
        j.prevMode = p.gameMode.getGameModeForPlayer().getId();
        d.jailed.put(p.getUUID(), j); d.setDirty();
        p.setGameMode(GameType.ADVENTURE);
        BlockPos sp = c.spawn;
        net.indcomplex.core.CalmTeleport.teleport(p, ow, sp.getX() + 0.5, sp.getY(), sp.getZ() + 0.5, 0f, 0f);
        ow.playSound(null, sp, LawSounds.BUSTED.get(), SoundSource.PLAYERS, 1.0f, 1.0f);
        LawNet.send(p, new LawNet.Busted(stars, secs, LawConfig.bail(stars), st.name));
        LawNet.send(p, new LawNet.JailSync(secs, LawConfig.bail(stars)));
        p.sendSystemMessage(Component.literal("BUSTED! " + (taken > 0 ? taken + " stolen items confiscated. " : "") + "Sentence " + secs + " s. Pay bail at the cell intercom ($" + LawConfig.bail(stars) + "), or break out.").withStyle(ChatFormatting.RED));
        Hooks.postNews.post(ow, "police", Component.literal("ARREST: " + p.getGameProfile().getName() + " busted by police (" + stars + " stars), held at " + st.name), st.front);
    }

    private static int freeCell(LawData d, LawData.Station st) {
        for (int i = 0; i < st.cells.size(); i++) {
            boolean used = false;
            for (var j : d.jailed.values()) if (j.station == st.id && j.cell == i) used = true;
            if (!used) return i;
        }
        return 0;
    }

    // ------------------------------------------------------------------ release / breakout
    private static void free(ServerPlayer p, LawData d, LawData.Jail j) {
        d.jailed.remove(p.getUUID()); d.setDirty();
        p.setGameMode(GameType.byId(j.prevMode));
        LawNet.send(p, new LawNet.JailSync(-1, 0));
    }
    /** Sentence served or bail paid: walk out the front door of the station. */
    public static void release(ServerPlayer p, boolean bail) {
        LawData d = LawData.get(p.server); LawData.Jail j = d.jailed.get(p.getUUID());
        if (j == null) return;
        LawData.Station st = Stations.byId(d, j.station);
        free(p, d, j);
        ServerLevel ow = p.server.overworld();
        if (st != null && st.front != null) net.indcomplex.core.CalmTeleport.teleport(p, ow, st.front.getX() + 0.5, st.front.getY(), st.front.getZ() + 0.5, p.getYRot(), 0f);
        ow.playSound(null, p.blockPosition(), LawSounds.CELL_DOOR.get(), SoundSource.PLAYERS, 0.8f, 1.2f);
        p.sendSystemMessage(Component.literal(bail ? "Bail posted. You are free to go." : "Sentence served. You are free to go.").withStyle(ChatFormatting.GREEN));
        if (st != null && st.temp) Stations.removeTemp(ow, d, st);
    }
    public static void breakout(ServerPlayer p, Entity opener, String how) {
        LawData d = LawData.get(p.server); LawData.Jail j = d.jailed.get(p.getUUID());
        if (j == null) return;
        LawData.Station st = Stations.byId(d, j.station);
        free(p, d, j);
        ServerLevel ow = p.server.overworld();
        Wanted.raise(p, 3, 0, "you broke out of jail");
        p.sendSystemMessage(Component.literal("BREAKOUT via " + how + "! You are wanted again. Run.").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
        Hooks.postNews.post(ow, "police", Component.literal("BREAKOUT: " + p.getGameProfile().getName() + " escaped" + (st == null ? "" : " from " + st.name) + " (" + how + ")"), p.blockPosition());
        if (opener instanceof ServerPlayer o && o != p) Wanted.raise(o, 2, 0, "you helped a prisoner escape");
    }

    // ------------------------------------------------------------------ door actions
    static LawData.Station stationWithDoor(LawData d, BlockPos low) {
        for (var s : d.stations) for (var c : s.cells) for (var dp : c.doors) if (dp.equals(low)) return s;
        return null;
    }
    public static void openCell(ServerLevel sl, BlockPos low, Entity opener, String how) {
        LawBlocks.CellDoorBlock.setOpen(sl, low, true);
        LawData d = LawData.get(sl.getServer());
        for (var e : new ArrayList<>(d.jailed.entrySet())) {
            LawData.Station st = Stations.byId(d, e.getValue().station);
            if (st == null || e.getValue().cell >= st.cells.size()) continue;
            LawData.Cell c = st.cells.get(e.getValue().cell);
            boolean mine = false;
            for (var dp : c.doors) if (dp.equals(low)) mine = true;
            if (!mine) continue;
            ServerPlayer q = sl.getServer().getPlayerList().getPlayer(e.getKey());
            if (q != null) breakout(q, opener, how);
        }
    }
    static void startPick(ServerPlayer p, BlockPos low) {
        PICKS.put(p.getUUID(), new Pick(low, p.level().getGameTime()));
        LawNet.send(p, new LawNet.OpenPick(low));
    }
    static void pickDone(ServerPlayer p, BlockPos door, boolean ok) {
        Pick pk = PICKS.remove(p.getUUID());
        if (pk == null || !pk.door.equals(door) || p.distanceToSqr(Vec3.atCenterOf(door)) > 36) return;
        ItemStack hand = p.getMainHandItem().is(LawItems.LOCKPICK.get()) ? p.getMainHandItem() : p.getOffhandItem().is(LawItems.LOCKPICK.get()) ? p.getOffhandItem() : ItemStack.EMPTY;
        if (hand.isEmpty()) return;
        ServerLevel sl = p.serverLevel();
        if (!ok) {
            if (sl.random.nextFloat() < 0.3f) { hand.shrink(1); p.displayClientMessage(Component.literal("The lockpick snapped."), true); }
            return;
        }
        if (sl.getGameTime() - pk.start < 40) return;   // anti-cheat: a pick takes a moment
        if (sl.random.nextFloat() < 0.4f) hand.shrink(1);
        sl.playSound(null, door, LawSounds.PICK_OPEN.get(), SoundSource.BLOCKS, 1f, 1f);
        openCell(sl, door, p, "a lockpick");
    }
    static void startDrill(ServerPlayer p, BlockPos low, ItemStack drill) {
        Drill d = DRILLS.computeIfAbsent(p.getUUID(), k -> new Drill());
        if (d.door == null || !d.door.equals(low)) { d.door = low; d.prog = 0; }
        p.displayClientMessage(Component.literal("Drilling the lock... hold the drill near the door."), true);
    }

    public static void onExplosion(ExplosionEvent.Detonate e) {
        if (!(e.getLevel() instanceof ServerLevel sl) || sl.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
        LawData d = LawData.get(sl.getServer());
        if (d.stations.isEmpty()) return;
        Vec3 c = e.getExplosion().center();
        for (var s : d.stations) for (var cell : s.cells) for (var dp : cell.doors) {
            if (dp.distToCenterSqr(c) > 8 * 8) continue;
            Entity src = e.getExplosion().getIndirectSourceEntity();
            if (sl.getBlockState(dp).getBlock() instanceof LawBlocks.CellDoorBlock cd && !sl.getBlockState(dp).getValue(LawBlocks.CellDoorBlock.OPEN))
                openCell(sl, dp, src, "explosives");
        }
    }

    // ------------------------------------------------------------------ ticking
    public static void tick(MinecraftServer srv) {
        long gt = srv.overworld().getGameTime();
        if (!DRILLS.isEmpty() && gt % 5 == 0) {
            for (var it = DRILLS.entrySet().iterator(); it.hasNext(); ) {
                var en = it.next(); ServerPlayer p = srv.getPlayerList().getPlayer(en.getKey()); Drill dr = en.getValue();
                boolean holding = p != null && (p.getMainHandItem().getItem() == SecItems.THERMAL_DRILL.get() || p.getOffhandItem().getItem() == SecItems.THERMAL_DRILL.get());
                if (!holding || p.distanceToSqr(Vec3.atCenterOf(dr.door)) > 25 || !(p.level().getBlockState(dr.door).getBlock() instanceof LawBlocks.CellDoorBlock)) { it.remove(); continue; }
                if (p.level().getBlockState(dr.door).getValue(LawBlocks.CellDoorBlock.OPEN)) { it.remove(); continue; }
                dr.prog += 5;
                ServerLevel sl = p.serverLevel();
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, dr.door.getX() + 0.5, dr.door.getY() + 1.0, dr.door.getZ() + 0.5, 6, 0.4, 0.5, 0.4, 0.2);
                sl.sendParticles(ParticleTypes.FLAME, dr.door.getX() + 0.5, dr.door.getY() + 1.0, dr.door.getZ() + 0.5, 2, 0.2, 0.3, 0.2, 0.01);
                if (dr.prog % 20 == 0) { sl.playSound(null, dr.door, net.minecraft.sounds.SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.6f, 1.5f); p.displayClientMessage(Component.literal("Drilling... " + dr.prog * 100 / 120 + "%"), true); }
                if (dr.prog >= 120) { it.remove(); openCell(sl, dr.door, p, "a thermal drill"); }
            }
        }
        if (gt % 20 != 0) return;
        LawData d = LawData.get(srv);
        if (d.jailed.isEmpty()) return;
        for (var e : new ArrayList<>(d.jailed.entrySet())) {
            ServerPlayer p = srv.getPlayerList().getPlayer(e.getKey());
            if (p == null) continue;
            LawData.Jail j = e.getValue();
            long left = j.release - gt;
            if (left <= 0) { release(p, false); continue; }
            LawData.Station st = Stations.byId(d, j.station);
            if (st != null && j.cell < st.cells.size()) {
                BlockPos sp = st.cells.get(j.cell).spawn;
                if (!net.indcomplex.core.CalmTeleport.pending(p) && p.distanceToSqr(sp.getX() + 0.5, sp.getY(), sp.getZ() + 0.5) > 22 * 22) { breakout(p, null, "a way out"); continue; }
            }
            LawNet.send(p, new LawNet.JailSync((int) (left / 20), LawConfig.bail(j.stars)));
            if (p.getHealth() < 10f) p.setHealth(10f);
            p.getFoodData().setFoodLevel(20);
        }
    }
    public static void onLogin(ServerPlayer p) {
        LawData d = LawData.get(p.server); LawData.Jail j = d.jailed.get(p.getUUID());
        if (j == null) return;
        LawData.Station st = Stations.byId(d, j.station);
        if (st == null || j.cell >= st.cells.size()) { free(p, d, j); return; }
        BlockPos sp = st.cells.get(j.cell).spawn;
        p.setGameMode(GameType.ADVENTURE);
        net.indcomplex.core.CalmTeleport.teleport(p, p.server.overworld(), sp.getX() + 0.5, sp.getY(), sp.getZ() + 0.5, 0f, 0f);
        long left = Math.max(1, (j.release - p.server.overworld().getGameTime()) / 20);
        LawNet.send(p, new LawNet.JailSync((int) left, LawConfig.bail(j.stars)));
    }
    public static void onRespawn(ServerPlayer p) { onLogin(p); }
    public static void onDeath(ServerPlayer p) { d(p); }
    private static void d(ServerPlayer p) { PICKS.remove(p.getUUID()); DRILLS.remove(p.getUUID()); }
}
