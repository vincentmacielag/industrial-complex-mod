/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.kits;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.oil.OilData;
import net.indcomplex.oil.OilField;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.bus.api.SubscribeEvent;

import java.util.ArrayDeque;
import java.util.UUID;

/** "Build your own" kits: Oil Field Kit and Power Plant Kit. Sold online by Frontier Industrial Outfitters; built over several ticks. */
public final class Kits {
    private Kits() {}

    public enum Kind {
        OIL("oil_field_kit", "Oil Field Kit", 60000, OilKit.W, OilKit.D, new String[]{
                "Builds a working oil field: fenced gravel yard, 3 pumpjacks each with a storage tank, header pipe, shed.",
                "Footprint: 29 wide x 24 deep, 10 high. Starts 1 block ahead of where you click, builds away from you.",
                "Needs flat, dry, open land you may build on.",
                "Needs OIL underground: use an Oil Survey Kit first. Pumpjacks only go where oil is.",
                "Pumpjacks need no fuel: crude fills the tanks (take barrels out, sell to Pioneer Petroleum).",
                "Takes about 20 seconds to build. Right-click the ground."}),
        POWER("power_plant_kit", "Power Plant Kit", 150000, PowerKit.W, PowerKit.D, new String[]{
                "Builds a working power plant: fenced yard, gas turbine (96-block range), 8 battery banks,",
                "fuel store (2 tanks of gasoline barrels + drum rack), control shed, floodlights.",
                "Footprint: 27 wide x 22 deep, 9 high. Starts 1 block ahead of where you click, builds away from you.",
                "Needs flat, dry, open land you may build on.",
                "Turbine starts with a full tank (about 2 hours). Refuel by right-clicking it with gasoline barrels or jet fuel.",
                "Takes about 20 seconds to build. Right-click the ground."});
        public final String id, title; public final int price, w, d; public final String[] tooltip;
        Kind(String id, String title, int price, int w, int d, String[] tooltip) { this.id = id; this.title = title; this.price = price; this.w = w; this.d = d; this.tooltip = tooltip; }
    }

    public static final DeferredItem<KitItem> OIL_KIT = Reg.item(Kind.OIL.id, p -> new KitItem(p, Kind.OIL), new Item.Properties().stacksTo(1), Reg.Tab.MACHINES);
    public static final DeferredItem<KitItem> POWER_KIT = Reg.item(Kind.POWER.id, p -> new KitItem(p, Kind.POWER), new Item.Properties().stacksTo(1), Reg.Tab.MACHINES);

    static final String COMPANY = "frontier_outfitters";

    /** Called once from Oil.init. */
    public static void init() {
        Companies.register(COMPANY, "Frontier Industrial Outfitters", Companies.Kind.SUPPLIER, "salesperson", "build-it-yourself oil field and power plant kits");
        Shops.SELLERS.put(COMPANY, (id, day) -> id.equals("indcomplex:" + Kind.OIL.id) || id.equals("indcomplex:" + Kind.POWER.id) ? 1.0 : 0);
        Shops.price("indcomplex:" + Kind.OIL.id, Kind.OIL.price, Shops.GEAR);
        Shops.price("indcomplex:" + Kind.POWER.id, Kind.POWER.price, Shops.GEAR);
        NeoForge.EVENT_BUS.register(Kits.class);
    }

    // ------------------------------------------------------------------ build queue
    private static final class Job {
        final ServerLevel lv; final Site s; final UUID who; final Kind kind; final String done; int idx, stall;
        Job(ServerLevel lv, Site s, UUID who, Kind k, String done) { this.lv = lv; this.s = s; this.who = who; this.kind = k; this.done = done; }
    }
    private static final ArrayDeque<Job> Q = new ArrayDeque<>();

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post e) {
        Job j = Q.peek();
        if (j == null) return;
        long end = System.nanoTime() + 3_000_000L;
        int n = 0;
        while (j.idx < j.s.steps.size() && System.nanoTime() < end && n < 800) {
            BlockPos probe = j.s.pos(j.s.w / 2, j.s.d / 2, 0);
            if (!j.lv.hasChunkAt(probe)) { if (++j.stall > 2400) { Q.poll(); IndComplex.LOG.warn("kits: {} abandoned, chunks unloaded", j.kind.id); } return; }
            try { j.s.steps.get(j.idx).accept(j.lv); } catch (RuntimeException ex) { IndComplex.LOG.warn("kits: step {} failed: {}", j.idx, ex.toString()); }
            j.idx++; n++;
        }
        if (j.idx >= j.s.steps.size()) {
            Q.poll();
            ServerPlayer p = j.who == null ? null : e.getServer().getPlayerList().getPlayer(j.who);
            if (p != null) p.displayClientMessage(Component.literal("Your " + j.kind.title + " is finished" + (j.done.isEmpty() ? "." : " (" + j.done + ").")), false);
            IndComplex.LOG.info("kits: finished {} at {}", j.kind.id, j.s.origin.toShortString());
        }
    }
    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent e) { Q.clear(); }

    // ------------------------------------------------------------------ start
    /** Checks and queues a build. Returns null on success or the refusal reason. dev = op test: skip ownership, ground and oil checks. */
    static String start(ServerLevel lv, ServerPlayer p, BlockPos click, Direction f, Kind kind, boolean dev) {
        Site s = new Site(click, f, kind.w, kind.d, kind == Kind.OIL ? OilKit.MAXH : PowerKit.MAXH);
        if (dev) s.scanLoose(lv);
        else {
            String err = s.scan(lv);
            if (err != null) return err;
            err = s.ownership(p);
            if (err != null) return err;
        }
        String done = "";
        if (kind == Kind.OIL) {
            if (dev) {
                BlockPos c = s.pos(kind.w / 2, kind.d / 2, 0);
                OilData.get(lv.getServer()).addForced(new OilField.Deposit(c.getX(), c.getZ(), 30, 1.0)); OilField.clearCache();
            }
            boolean[] ok = OilKit.rich(lv, s);
            int n = 0; for (boolean b : ok) if (b) n++;
            if (n == 0) {
                OilField.Deposit d = OilField.nearest(lv, click, 700);
                return "there is no oil under this site" + (d == null ? " and no known deposit within 700 blocks (use an Oil Survey Kit to look elsewhere)"
                        : "; the nearest known deposit is about " + (int) Math.hypot(d.x() - click.getX(), d.z() - click.getZ()) + " blocks " + compass(d.x() - click.getX(), d.z() - click.getZ()) + " (use an Oil Survey Kit to pin it down)");
            }
            OilKit.plan(s, ok);
            done = n + " of 3 wells on oil" + (n < 3 ? ", the rest are capped dry holes" : "");
        } else PowerKit.plan(s);
        Q.add(new Job(lv, s, p == null ? null : p.getUUID(), kind, done));
        if (p != null) p.displayClientMessage(Component.literal("Crew is building your " + kind.title + " (" + kind.w + " x " + kind.d + ")... stay nearby, about 20 seconds."), false);
        return null;
    }

    static String compass(double dx, double dz) {
        String[] n = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
        return n[(int) Math.floorMod(Math.round(Math.toDegrees(Math.atan2(dz, dx)) / 45.0), 8L)];
    }

    // ------------------------------------------------------------------ /indc kit oil|power
    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        var kit = Commands.literal("kit")
                .then(Commands.literal("oil").executes(c -> dev(c.getSource(), Kind.OIL)))
                .then(Commands.literal("power").executes(c -> dev(c.getSource(), Kind.POWER)));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(kit));
    }
    private static int dev(net.minecraft.commands.CommandSourceStack src, Kind k) {
        ServerPlayer p = src.getPlayer();
        if (p == null) { src.sendFailure(Component.literal("Run this as a player.")); return 0; }
        BlockPos click = p.blockPosition().below();
        String err = start(src.getLevel(), p, click, p.getDirection(), k, true);
        if (err != null) { src.sendFailure(Component.literal(err)); return 0; }
        src.sendSuccess(() -> Component.literal("Queued " + k.title + " (dev: no ownership/ground/money checks), floor y=" + click.getY() + ", builds away from you"), true);
        return 1;
    }
}
