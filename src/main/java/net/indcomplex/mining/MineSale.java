/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.factions.SiteScan;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.*;

/**
 * Buying a mine or quarry plot: two different answers for "the ground is still loading" and "something stands there", the look over the
 * site in slices, one chat line when a waiting look is done (the player presses Buy again, nothing is charged by itself), and the op
 * command /indmine check over all sites. Nothing here places or changes a block.
 */
@EventBusSubscriber(modid = IndComplex.MODID)
public final class MineSale {
    private MineSale() {}

    public static final String LOADING = "Getting the mine ready: your purchase goes through by itself in a few seconds. Nothing is charged before that.";
    public static final String BLOCKED_SHORT = "Not for sale: something is built there. See the chat.";
    private static final long SLICE_NANOS = 10_000_000L;
    private static final int LOAD_TICKS = 1200, FREE_TICKS = 1200;

    /** site id to what the last look found there */
    private static final Map<String, String> WHY = new HashMap<>();
    /** site id to the game time of a "free" look: a purchase in the next minute does not look again */
    private static final Map<String, Long> FREE = new HashMap<>();
    private static final Map<UUID, Wait> WAITING = new LinkedHashMap<>();
    /** a press that waits for other land of a site (the warehouse lot): what to ask, and what to do then */
    private static final Map<UUID, Later> LATER = new LinkedHashMap<>();
    private record Later(ServerPlayer player, java.util.function.BooleanSupplier ready, java.util.function.Consumer<ServerPlayer> then, int until) {}

    static void later(ServerPlayer p, java.util.function.BooleanSupplier ready, java.util.function.Consumer<ServerPlayer> then) {
        LATER.put(p.getUUID(), new Later(p, ready, then, p.server.getTickCount() + LOAD_TICKS));
    }

    /** After a {@link #LOADING} answer: what to do, once, when the land has been looked at and is free. So one press is enough. */
    public static void whenReady(ServerPlayer p, java.util.function.Consumer<ServerPlayer> then) {
        Wait w = WAITING.get(p.getUUID());
        if (w != null) w.then = then;
    }
    private static Check check;

    private static final class Wait {
        final MineSites.Site site; final ServerPlayer player; int age; SiteScan scan; java.util.function.Consumer<ServerPlayer> then;
        Wait(MineSites.Site site, ServerPlayer player) { this.site = site; this.player = player; }
    }

    static void note(String siteId, String at) { if (at == null) WHY.remove(siteId); else WHY.put(siteId, at); }

    /** Our own boards on the site's claim pads. */
    static Set<Long> boards(ServerLevel ow, MineSites.Site s) {
        Set<Long> boards = new HashSet<>();
        for (var c : net.indcomplex.property.PropertyData.get(ow).exts) for (MineSites.Pad p : s.pads()) if (c.key.equals(p.id())) {
            if (c.signPlaced) boards.add(c.signPos);
            boards.addAll(c.signs);
        }
        return boards;
    }

    private static SiteScan scan(ServerLevel ow, MineSites.Site s, boolean all) {
        int[] b = s.bounds();
        return new SiteScan(ow, b[0], b[1], b[2], b[3], s.y - 1, () -> boards(ow, s), all, s.boulders);
    }

    /** The whole look at once (the builder's own check): what stands there, null when free. */
    static String lookNow(ServerLevel ow, MineSites.Site s) {
        SiteScan scan = scan(ow, s, false);
        scan.step(Long.MAX_VALUE);
        return scan.at();
    }

    private static boolean ready(ServerLevel ow, MineSites.Site s) {
        int[] b = s.bounds();
        return ChunkGate.ready(ow, b[0], b[1], b[2], b[3]);
    }

    /** A site moved in mine_sites.json: its saved pad claim moves with it, while the pad is unsold and nothing of the site is built. */
    static void follow(ServerLevel ow, MineSites.Site s, MineSites.Pad pad) {
        MineBuilder.Data data = MineBuilder.Data.get(ow);
        if (data.complete.contains(s.id) || !data.done.getOrDefault(s.id, Set.of()).isEmpty()) return;
        PropertyData d = PropertyData.get(ow);
        for (Claim c : d.exts) {
            if (!c.key.equals(pad.id()) || c.owner != null || c.x0 == pad.x0() && c.z0 == pad.z0() && c.y0 == pad.y() - 6) continue;
            c.x0 = pad.x0(); c.x1 = pad.x1(); c.z0 = pad.z0(); c.z1 = pad.z1(); c.y0 = pad.y() - 6; c.y1 = pad.y() + 40;
            if (c.signPlaced) {   // take the old board down, or it stands on at the old spot (PropertyExt.tick puts the new one up)
                net.minecraft.core.BlockPos old = net.minecraft.core.BlockPos.of(c.signPos);
                ow.getChunk(old.getX() >> 4, old.getZ() >> 4);
                if (ow.getBlockState(old).is(net.indcomplex.property.Property.FOR_SALE_SIGN.get()))
                    ow.setBlock(old, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            }
            c.signPlaced = false; c.signPos = 0L; c.signs.clear();   // the board goes up again on the new spot
            d.setDirty();
            IndComplex.LOG.info("mining: unsold claim {} moved with its site to {} {}", c.key, c.x0, c.z0);
        }
    }

    /** At a purchase, before any charge: null = go on, else the line to show. A long reason goes to the chat too. */
    static String refuse(ServerPlayer p, ServerLevel ow, Claim c) {
        MineBuilder.Data data = MineBuilder.Data.get(ow);
        MineSites.Site s = MineBuilder.unbuilt(data, c);
        if (s == null) return null;
        Long free = FREE.get(s.id);
        if (free != null && ow.getGameTime() - free >= 0 && ow.getGameTime() - free < FREE_TICKS) return null;
        Wait w = WAITING.get(p.getUUID());
        if (w == null || w.site != s) w = new Wait(s, p);
        if (ready(ow, s)) {
            if (w.scan == null) w.scan = scan(ow, s, false);
            if (w.scan.step(System.nanoTime() + SLICE_NANOS)) {
                WAITING.remove(p.getUUID());
                if (verdict(ow, s, w.scan)) return null;
                IndComplex.LOG.info("mining: plot purchase by {} at {} refused: {}", p.getGameProfile().getName(), s.id, WHY.get(s.id));
                p.sendSystemMessage(Component.literal(s.name + ": " + reason(ow, p, s)));
                return BLOCKED_SHORT;
            }
        }
        WAITING.put(p.getUUID(), w);
        IndComplex.LOG.info("mining: plot purchase by {} at {} refused: the ground is still loading", p.getGameProfile().getName(), s.id);
        return LOADING;
    }

    /** Records a finished look. True = free. */
    private static boolean verdict(ServerLevel ow, MineSites.Site s, SiteScan scan) {
        MineBuilder.Data data = MineBuilder.Data.get(ow);
        if (scan.clear()) {
            if (data.stopped.remove(s.id)) data.setDirty(); WHY.remove(s.id); FREE.put(s.id, ow.getGameTime());
            return true;
        }
        WHY.put(s.id, scan.at()); FREE.remove(s.id);
        if (data.stopped.add(s.id)) { data.setDirty(); IndComplex.LOG.warn("mining: {} stopped, {} stands on its land, nothing changed", s.id, scan.at()); }
        return false;
    }

    /** What the tablet and a refusal say about a claim whose site is blocked. */
    public static String shutReason(ServerLevel ow, ServerPlayer p, Claim c) {
        MineSites.Site s = MineBuilder.unbuilt(MineBuilder.Data.get(ow), c);
        return s == null ? null : reason(ow, p, s);
    }

    private static String reason(ServerLevel ow, ServerPlayer p, MineSites.Site blocked) {
        String at = WHY.getOrDefault(blocked.id, "");
        int i = at.lastIndexOf(" at ");
        String what = i < 0 ? "something is built on its land" : "something is built on its land (" + at.substring(0, i) + " at " + at.substring(i + 4).replace(" ", ", ") + ")";
        return "Not for sale: " + what + ". " + nearest(ow, p, blocked);
    }

    /** The nearest unsold mine or quarry plot of another site that is not known to be blocked. */
    private static String nearest(ServerLevel ow, ServerPlayer p, MineSites.Site not) {
        MineBuilder.Data data = MineBuilder.Data.get(ow);
        Map<String, Claim> unsold = new HashMap<>();
        for (Claim c : PropertyData.get(ow).exts) if (c.owner == null && ("mine_claim".equals(c.lotKind) || "quarry_claim".equals(c.lotKind))) unsold.put(c.key, c);
        Claim best = null; MineSites.Site site = null; double bd = Double.MAX_VALUE, bx = 0, bz = 0;
        for (MineSites.Site s : MineSites.all()) {
            if (s == not || data.stopped.contains(s.id)) continue;
            for (MineSites.Pad pad : s.pads()) {
                Claim c = unsold.get(pad.id());
                if (c == null) continue;
                double dx = (pad.x0() + pad.x1()) / 2.0 - p.getX(), dz = (pad.z0() + pad.z1()) / 2.0 - p.getZ(), d = Math.sqrt(dx * dx + dz * dz);
                if (d < bd) { bd = d; bx = dx; bz = dz; best = c; site = s; }
            }
        }
        if (best == null) return "No other mine plot is open right now.";
        String[] dirs = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
        String dir = dirs[Math.floorMod(Math.round((float) (Math.atan2(bx, -bz) / (Math.PI / 4))), 8)];
        String far = bd < 1000 ? Math.round(bd) + " m" : String.format(java.util.Locale.ROOT, "%.1f km", bd / 1000);
        return "Nearest open plot: " + site.name + ", " + far + " " + dir + ", " + String.format("$%,d", best.price) + ".";
    }

    static void tick(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        boolean second = server.getTickCount() % 20 == 0;
        long deadline = System.nanoTime() + SLICE_NANOS;
        try {
            List<Runnable> go = new ArrayList<>();
            if (!LATER.isEmpty() && server.getTickCount() % 10 == 3) for (var it = LATER.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next(); Later l = e.getValue();
                ServerPlayer now = server.getPlayerList().getPlayer(e.getKey());
                ServerPlayer p = now != null ? now : l.player();
                if (p.hasDisconnected()) { it.remove(); continue; }
                if (server.getTickCount() > l.until()) { it.remove(); p.sendSystemMessage(Component.literal("The land did not load in time. Nothing was charged: press Buy again later.")); continue; }
                if (!l.ready().getAsBoolean()) continue;
                it.remove();
                go.add(() -> l.then().accept(p));
            }
            for (var it = WAITING.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next(); Wait w = e.getValue();
                ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
                if (p == null) p = w.player;
                if (p.hasDisconnected()) { it.remove(); continue; }   // left: dropped
                if (++w.age > LOAD_TICKS) {
                    it.remove();
                    p.sendSystemMessage(Component.literal(w.site.name + " did not load in time. Nothing was charged: press Buy again later."));
                    continue;
                }
                if (second) { if (ready(ow, w.site) && w.scan == null) w.scan = scan(ow, w.site, false); }   // also keeps the chunks
                if (w.scan == null || System.nanoTime() >= deadline || !w.scan.step(deadline)) continue;
                it.remove();
                boolean free = verdict(ow, w.site, w.scan);
                if (free && w.then != null) { ServerPlayer who = p; var then = w.then; go.add(() -> then.accept(who)); continue; }   // the press goes through by itself
                String line = free ? w.site.name + " is ready. You can buy the plot now." : w.site.name + ": " + reason(ow, p, w.site);
                IndComplex.LOG.info("mining: told {}: {}", p.getGameProfile().getName(), line);
                p.sendSystemMessage(Component.literal(line));
            }
            for (Runnable r : go) r.run();   // after the loops: a purchase may ask this class again
            if (check != null && check.step(ow, second)) check = null;
        } catch (Exception e) { IndComplex.LOG.warn("mining: sale check failed", e); WAITING.clear(); LATER.clear(); check = null; }
    }

    /** /indmine check: every site, one after the other. Reads only; changes nothing, not even what is known as blocked. */
    private static final class Check {
        final CommandSourceStack to; int i, age; SiteScan scan;
        Check(CommandSourceStack to) { this.to = to; }

        boolean step(ServerLevel ow, boolean second) {
            MineSites.Site s = MineSites.all().get(i);
            MineBuilder.Data data = MineBuilder.Data.get(ow);
            String said = null;
            if (scan == null && (data.complete.contains(s.id) || !data.done.getOrDefault(s.id, Set.of()).isEmpty())) said = "already built";
            else {
                if (age % 20 == 0 && ready(ow, s) && scan == null) scan = scan(ow, s, true);
                if (++age > LOAD_TICKS && scan == null) said = "did not load in 60 s";
                else if (scan != null && scan.step(System.nanoTime() + SLICE_NANOS)) {
                    said = scan.clear() ? "free" : "blocked by " + scan.at();
                    for (String line : scan.tally()) IndComplex.LOG.info("mining check: {}   {}", s.id, line);
                }
            }
            if (said == null) return false;
            say(s.id + " (" + s.name + "): " + said);
            age = 0; scan = null;
            if (++i < MineSites.all().size()) return false;
            say("Mine check done.");
            return true;
        }

        void say(String line) {
            IndComplex.LOG.info("mining check: {}", line);
            to.sendSystemMessage(Component.literal(line));
        }
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indmine").then(Commands.literal("check").requires(s -> s.hasPermission(2)).executes(c -> {
            if (check != null) { c.getSource().sendSystemMessage(Component.literal("A mine check is already running.")); return 0; }
            check = new Check(c.getSource());
            c.getSource().sendSystemMessage(Component.literal("Looking at " + MineSites.all().size() + " mine sites, one after the other."));
            return 1;
        })));
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) { WHY.clear(); FREE.clear(); WAITING.clear(); LATER.clear(); check = null; }
}
