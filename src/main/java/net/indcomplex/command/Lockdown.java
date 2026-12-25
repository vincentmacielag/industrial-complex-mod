/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.command;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.doors.Door;
import net.indcomplex.doors.DoorControl;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.garrison.HiredGuard;
import net.indcomplex.power.LightBlock;
import net.indcomplex.power.LightData;
import net.indcomplex.power.PowerGrid;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.indcomplex.security.AlarmSirenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

/**
 * Lockdown: linked doors and gates shut and stay shut, linked sirens sound, the owner's guards on the site go to their barracks.
 * Lifting it gives the guards their old order back and leaves the doors shut. Sentries and guns are never touched.
 */
public final class Lockdown {
    private Lockdown() {}

    /** A door somebody let themselves out through gets this long before it shuts again. */
    private static final int GRACE = 100;
    private static final Map<String, Long> OPEN_SINCE = new HashMap<>();

    // ------------------------------------------------------------------ doors

    public static boolean isOpen(ServerLevel lv, BlockPos pos) {
        BlockState s = lv.getBlockState(pos);
        Door d = Door.find(lv, pos);
        if (d != null) return DoorControl.isOpenOrOpening(lv, d);
        return s.hasProperty(BlockStateProperties.OPEN) && s.getValue(BlockStateProperties.OPEN);
    }

    /** Null when done; else why not. */
    public static String setDoor(ServerLevel lv, BlockPos pos, boolean open) {
        Door d = Door.find(lv, pos);
        if (d != null) {
            Component why = DoorControl.move(lv, d, open);
            return why == null ? null : why.getString();
        }
        BlockState s = lv.getBlockState(pos);
        if (!s.hasProperty(BlockStateProperties.OPEN)) return "That door is gone.";
        if (s.getValue(BlockStateProperties.OPEN) == open) return null;
        if (s.getBlock() instanceof DoorBlock door) door.setOpen(null, lv, s, pos, open);
        else lv.setBlock(pos, s.setValue(BlockStateProperties.OPEN, open), 3);
        return null;
    }

    public static boolean isDoor(ServerLevel lv, BlockPos pos) {
        return Door.find(lv, pos) != null || lv.getBlockState(pos).hasProperty(BlockStateProperties.OPEN);
    }

    /** May this link be worked on this site? Only on the site's own land, looked at again every time: land changes hands. */
    public static boolean usable(Site site, BlockPos pos) {
        Door d = Door.find(site.level, pos);
        return site.contains(d != null ? d.origin() : pos);
    }

    /** Does the lockdown of this post act on pos right now? Same holder as when it started, on the site, inside a partner's reach. */
    private static boolean acts(Site now, CommandData.Post p, BlockPos pos) {
        if (!p.holding.equals(now.holding()) || !usable(now, pos)) return false;
        return p.scope.length < 4 || pos.getX() >= p.scope[0] && pos.getX() <= p.scope[2] && pos.getZ() >= p.scope[1] && pos.getZ() <= p.scope[3];
    }

    public static boolean holds(ServerLevel lv, BlockPos origin) {
        if (!Command.on()) return false;
        for (CommandData.Post p : CommandData.get(lv.getServer()).posts.values()) {
            if (!p.locked || p.dim != lv.dimension()) continue;
            for (CommandData.Link l : p.links) {
                if (l.type != CommandData.DOOR) continue;
                Door d = l.pos.equals(origin) ? null : l.pos.distSqr(origin) < 32 * 32 && ChunkGate.has(lv, l.pos) ? Door.find(lv, l.pos) : null;
                if (!l.pos.equals(origin) && (d == null || !d.origin().equals(origin))) continue;
                if (acts(Site.of(lv, p.pos, null), p, l.pos)) return true;
            }
        }
        return false;
    }

    /** Someone with the owner's rights right-clicks a door the lockdown keeps shut: it opens (also an iron door), and shuts again by itself. */
    static void ownerClick(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer sp) || sp.isShiftKeyDown() || sp.isSpectator() || !(e.getLevel() instanceof ServerLevel lv)) return;
        BlockPos pos = e.getPos();
        BlockState s = lv.getBlockState(pos);
        if (s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) pos = pos.below();
        Door d = Door.find(lv, pos);
        if (d != null) pos = d.origin();
        else if (!s.hasProperty(BlockStateProperties.OPEN)) return;
        for (CommandData.Post p : CommandData.get(sp.server).posts.values()) {
            if (!p.locked || p.dim != lv.dimension()) continue;
            CommandData.Link l = p.link(pos);
            if (l == null || l.type != CommandData.DOOR) continue;
            if (!(sp.hasPermissions(2) || Site.of(lv, p.pos, null).isOwner(sp.getUUID()))) continue;
            if (isOpen(lv, pos)) return;
            String why = setDoor(lv, pos, true);
            sp.displayClientMessage(Component.literal(why == null ? "Your door. It shuts again in a few seconds." : why), true);
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
    }

    // ------------------------------------------------------------------ lights

    /** Site lights somebody had switched off come on for the lockdown. They still need power. */
    private static void lightsOn(Site site, CommandData.Post p) {
        for (long k : LightData.get(site.level).snapshot()) {
            BlockPos q = BlockPos.of(k);
            if (!site.contains(q) || !ChunkGate.around(site.level, q)) continue;
            BlockState s = site.level.getBlockState(q);
            if (!s.hasProperty(LightBlock.OFF) || !s.getValue(LightBlock.OFF)) continue;
            site.level.setBlock(q, s.setValue(LightBlock.OFF, false), 3);
            PowerGrid.evalLight(site.level, q);
            p.lights.add(k);
        }
    }

    /** Lights in chunks that are not loaded stay in the list and go off when they are. */
    private static void lightsBack(ServerLevel lv, CommandData.Post p) {
        for (Iterator<Long> it = p.lights.iterator(); it.hasNext(); ) {
            BlockPos q = BlockPos.of(it.next());
            if (!ChunkGate.around(lv, q)) continue;
            BlockState s = lv.getBlockState(q);
            if (s.hasProperty(LightBlock.OFF)) {
                lv.setBlock(q, s.setValue(LightBlock.OFF, true), 3);
                PowerGrid.evalLight(lv, q);
            }
            it.remove();
            CommandData.get(lv.getServer()).setDirty();
        }
    }

    // ------------------------------------------------------------------ start and lift

    public static void start(Site site, String who) {
        CommandData data = CommandData.get(site.level.getServer());
        CommandData.Post p = data.post(site.level, site.console);
        // the owner's lockdown widens one that a partner started
        if (p.locked && !(p.scope.length > 0 && !site.narrowed)) return;
        p.locked = true;
        p.holding = site.holding();
        p.scope = site.narrowed ? site.boxes.get(0).clone() : new int[0];
        p.log(site.level.getGameTime(), "Lockdown started by " + who);
        for (CommandData.Link l : p.links) {   // the first shut is at once; only doors opened afterwards get the grace time
            if (l.type != CommandData.DOOR || !ChunkGate.has(site.level, l.pos) || !acts(site, p, l.pos) || !isOpen(site.level, l.pos)) continue;
            String why = setDoor(site.level, l.pos, false);
            if (why != null) p.log(site.level.getGameTime(), l.name + " could not shut: " + why);
        }
        sendGuards(site, p);
        lightsOn(site, p);
        data.setDirty();
        hold(site, p);
        tell(site, "Lockdown: " + site.name());
    }

    public static void lift(Site site, String who) {
        CommandData data = CommandData.get(site.level.getServer());
        CommandData.Post p = data.find(site.level, site.console);
        if (p == null || !p.locked) return;
        release(site.level, p, "Lockdown lifted by " + who);
        tell(site, "Lockdown lifted: " + site.name());
    }

    /** Doors are free again, guards get their old orders, lights go back. Needs no power, no console and nobody. */
    private static void release(ServerLevel lv, CommandData.Post p, String why) {
        CommandData data = CommandData.get(lv.getServer());
        p.locked = false;
        p.scope = new int[0];
        p.log(lv.getGameTime(), why);
        data.setDirty();
        restore(lv.getServer(), p);
        lightsBack(lv, p);
    }

    private static void tell(Site site, String msg) {
        if (site.owner == null) return;
        ServerPlayer o = site.level.getServer().getPlayerList().getPlayer(site.owner);
        if (o != null) o.displayClientMessage(Component.literal(msg), false);
    }

    // ------------------------------------------------------------------ guards

    private static void sendGuards(Site site, CommandData.Post p) {
        ServerLevel ow = site.level.getServer().overworld();
        if (site.level != ow || site.owner == null) return;
        GarrisonData garrison = GarrisonData.get(ow);
        for (var e : garrison.roster.entrySet()) {
            UUID boss = e.getValue().getUUID("o");
            if (!site.isOwner(boss)) continue;   // on company land every member's guards
            if (!(ow.getEntity(e.getKey()) instanceof HiredGuard g) || !g.isAlive() || !site.contains(g.blockPosition())) continue;
            BlockPos home = garrison.barracksFor(ow, boss, g.blockPosition());
            if (home == null) continue;
            // already called in by another console: that one holds the old order
            if (CommandData.get(ow.getServer()).posts.values().stream().anyMatch(o -> o != p && o.guards.containsKey(e.getKey()))) continue;
            CompoundTag was = g.profile().copy();
            if (g.orderGuard(net.indcomplex.garrison.Garrison.freeSpot(ow, home))) p.guards.putIfAbsent(e.getKey(), was);
        }
        if (!p.guards.isEmpty()) p.log(site.level.getGameTime(), p.guards.size() + " guards sent to barracks");
    }

    /** Guards that are not loaded keep their entry and get their order back when they are. */
    private static void restore(MinecraftServer server, CommandData.Post p) {
        ServerLevel ow = server.overworld();
        GarrisonData garrison = GarrisonData.get(ow);
        for (Iterator<Map.Entry<UUID, CompoundTag>> it = p.guards.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (!garrison.roster.containsKey(e.getKey())) { it.remove(); CommandData.get(server).setDirty(); continue; }
            if (!(ow.getEntity(e.getKey()) instanceof HiredGuard g) || !g.isAlive()) continue;
            CompoundTag was = e.getValue();
            boolean done = false;
            switch (was.getInt("order")) {
                case HiredGuard.O_FOLLOW -> { g.orderFollow(); done = true; }
                case HiredGuard.O_CREW -> done = g.orderCrew();
                case HiredGuard.O_PATROL -> {
                    List<BlockPos> route = new ArrayList<>();
                    for (long l : was.getLongArray("route")) route.add(BlockPos.of(l));
                    done = g.orderPatrol(route);
                }
                default -> { }
            }
            if (!done) done = g.orderGuard(was.contains("post") ? BlockPos.of(was.getLong("post")) : g.blockPosition());
            if (!done) g.orderFollow();
            it.remove();
            CommandData.get(server).setDirty();
        }
    }

    // ------------------------------------------------------------------ keeping it

    static void tick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 20 == 7) keep(e.getServer(), Command.on());
    }

    /** Once a second. Switched off, nothing is held: a running lockdown ends and guards and lights go back. */
    static void keep(MinecraftServer server, boolean on) {
        CommandData data = CommandData.get(server);
        for (CommandData.Post p : List.copyOf(data.posts.values())) {
            ServerLevel lv = server.getLevel(p.dim);
            if (lv == null) continue;
            if (ChunkGate.has(lv, p.pos) && !(lv.getBlockEntity(p.pos) instanceof CommandConsoleBE)) {   // the console was taken away
                if (p.locked) release(lv, p, "The console was taken away");
                else { restore(server, p); lightsBack(lv, p); }
                if (p.guards.isEmpty() && p.lights.isEmpty()) data.remove(p);
                continue;
            }
            Site now = Site.of(lv, p.pos, null);
            if (!p.holding.isEmpty() && !p.holding.equals(now.holding())) {   // the land changed hands
                if (p.locked) release(lv, p, "The land changed hands: lockdown ended");
                p.links.clear();
                p.holding = "";
                data.setDirty();
            }
            if (p.locked && !on) release(lv, p, "Switched off on this server: lockdown ended");
            if (p.locked) hold(now, p);
            else {
                if (!p.guards.isEmpty()) restore(server, p);
                if (!p.lights.isEmpty()) lightsBack(lv, p);
            }
        }
    }

    private static void hold(Site site, CommandData.Post p) {
        ServerLevel lv = site.level;
        long now = lv.getGameTime();
        for (CommandData.Link l : p.links) {
            if (!ChunkGate.has(lv, l.pos) || !acts(site, p, l.pos)) continue;
            if (l.type == CommandData.SIREN) { AlarmSirenBlockEntity.trigger(lv, l.pos, 0, 40); continue; }
            String k = p.dim.location() + "@" + l.pos.asLong();
            if (!isOpen(lv, l.pos)) { OPEN_SINCE.remove(k); continue; }
            Long since = OPEN_SINCE.get(k);
            if (since == null) { OPEN_SINCE.put(k, now); since = now; }
            if (now - since >= GRACE && setDoor(lv, l.pos, false) == null) OPEN_SINCE.remove(k);
        }
    }
}
