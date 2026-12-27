/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.command;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.automation.PartBinBE;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.garrison.AmmoDumpBE;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.power.GeneratorBE;
import net.indcomplex.power.PowerGrid;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.storage.StorageBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.entity.EntityTypeTest;

import java.util.*;

/** The status pages. Read-only: nothing here may change the world (an unopened loot chest is never looked into). */
public final class CommandStatus {
    private CommandStatus() {}

    public static final String[] PAGES = {"Overview", "Map", "Power", "Stock", "Machines", "Robots", "Orders", "Security", "Doors", "Log"};
    public static final int TEXT = 0, DIM = 1, GOOD = 2, BAD = 3, WARN = 4, HEAD = 5;
    private static final int MAX_LINES = 120;

    /** One page's lines. */
    static final class Page {
        final ListTag lines = new ListTag();
        void add(int color, String s) {
            if (lines.size() >= MAX_LINES) return;
            CompoundTag t = new CompoundTag();
            t.putString("s", s); t.putByte("c", (byte) color);
            lines.add(t);
        }
        void head(String s) { add(HEAD, s); }
        /** Buttons under the last line: pairs of label and action; at = the linked block they are about. */
        void buttons(BlockPos at, String... pairs) {
            ListTag l = new ListTag();
            for (int i = 0; i < pairs.length; i += 2) {
                CompoundTag b = new CompoundTag();
                b.putString("l", pairs[i]); b.putString("a", pairs[i + 1]);
                if (at != null) b.putLong("at", at.asLong());
                l.add(b);
            }
            CompoundTag t = new CompoundTag();
            t.put("b", l);
            lines.add(t);
        }
    }

    static CompoundTag snapshot(ServerPlayer sp, Site site, int page) { return snapshot(sp, site, page, CommandServer.powered(site)); }
    /** on: whether the console has power (the self-check builds every page without a generator). */
    static CompoundTag snapshot(ServerPlayer sp, Site site, int page, boolean on) {
        CompoundTag t = new CompoundTag();
        t.putString("site", site.name());
        t.putBoolean("powered", on);
        ListTag tabs = new ListTag();
        List<String> names = new ArrayList<>(List.of(PAGES));
        List<SiteFeed> feeds = SiteFeed.ALL.stream().filter(f -> on && !f.lines(site).isEmpty()).toList();
        feeds.forEach(f -> names.add(f.title()));
        names.forEach(n -> tabs.add(net.minecraft.nbt.StringTag.valueOf(n)));
        t.put("tabs", tabs);
        if (page < 0 || page >= names.size()) page = 0;
        t.putInt("page", page);
        Page p = new Page();
        if (site.claim == null) {
            p.add(BAD, "The console has to stand on your own land.");
            p.add(DIM, "Off your own property it shows nothing and locks nothing.");
        } else if (!on) {
            p.add(BAD, "No power.");
            p.add(DIM, "Run a generator close enough to the console, or subscribe this property to town power.");
            CommandData.Post post = CommandData.get(site.level.getServer()).find(site.level, site.console);
            if (post != null && post.locked) {
                p.add(BAD, "LOCKDOWN. It can be lifted without power.");
                p.buttons(null, "Lift lockdown", "lift");
            }
        } else if (page >= PAGES.length) feeds.get(page - PAGES.length).lines(site).forEach(s -> p.add(TEXT, s));
        else switch (names.get(page)) {
            case "Map" -> map(site, p, t);
            case "Power" -> power(site, p);
            case "Stock" -> stock(sp, site, p);
            case "Machines" -> machines(sp, site, p);
            case "Robots" -> robots(sp, site, p);
            case "Orders" -> orders(sp, site, p);
            case "Security" -> security(site, p);
            case "Doors" -> doors(sp, site, p);
            case "Log" -> log(site, p);
            default -> overview(sp, site, p);
        }
        t.put("lines", p.lines);
        return t;
    }

    private static String count(int n, String what) { return n + " " + what + (n == 1 ? "" : "s"); }
    private static String itemName(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id.indexOf(':') >= 0 ? id : "indcomplex:" + id))).getHoverName().getString();
    }
    private static String at(BlockPos p) { return p.getX() + ", " + p.getY() + ", " + p.getZ(); }

    // ------------------------------------------------------------------ overview
    private static void overview(ServerPlayer sp, Site site, Page p) {
        List<String> alerts = new ArrayList<>();
        List<GeneratorBE> gens = site.blockEntities(GeneratorBE.class);
        int running = (int) gens.stream().filter(g -> g.running).count();
        List<ShopRegistry.Rec> ms = machinesOf(sp, site);
        int busy = 0;
        for (ShopRegistry.Rec r : ms) {
            if (r.snap.getBoolean("run") || r.snap.getBoolean("proc")) busy++;
            String problem = r.snap.getString("problem");
            if (!problem.isEmpty() && !problem.equals("Pick a part to make")) alerts.add(r.snap.getString("type") + ": " + problem);
        }
        List<AutomatonEntity> bots = robotsOf(sp, site);
        for (AutomatonEntity b : bots) if (b.batteryFrac() < .15f) alerts.add(b.label() + ": battery " + Math.round(b.batteryFrac() * 100) + "%");
        int open = 0;
        for (Order o : ordersOf(site, sp.getUUID())) {
            if (o.state.over()) continue;
            open++;
            if (o.state == Order.State.BLOCKED) alerts.add("Order " + o.id + " is stuck: " + o.note);
        }
        for (CompoundDevice d : devicesOf(site)) {
            if (!d.working()) alerts.add(kind(d) + " at " + at(d.devicePos()) + " is offline");
            else if (!d.ammoTypes().isEmpty() && d.ammoFill() < .1f) alerts.add(kind(d) + " at " + at(d.devicePos()) + " is out of ammunition");
        }
        CommandData.Post post = CommandData.get(site.level.getServer()).find(site.level, site.console);
        if (post != null && post.locked) p.add(BAD, "LOCKDOWN");
        p.head("Site");
        p.add(TEXT, "Land: " + count(site.boxes.size(), "area") + (site.narrowed ? " (the lot shared with you)" : ""));
        p.add(running > 0 || PowerGrid.townPowered(site.level, site.console) ? GOOD : WARN,
                "Power: " + (PowerGrid.townPowered(site.level, site.console) ? "town power on; " : "") + running + " of " + count(gens.size(), "generator") + " running");
        p.add(TEXT, "Machines: " + busy + " of " + ms.size() + " working");
        p.add(TEXT, "Robots here: " + bots.size());
        p.add(TEXT, "Open orders: " + open);
        p.add(TEXT, "Guards here: " + guardsOf(site).size() + ", defences: " + devicesOf(site).size());
        p.head(alerts.isEmpty() ? "Nothing needs attention" : "Needs attention (" + alerts.size() + ")");
        alerts.forEach(a -> p.add(WARN, a));
    }

    // ------------------------------------------------------------------ power
    private static void power(Site site, Page p) {
        BlockPos c = site.console;
        PowerGrid.GenInfo g = PowerGrid.generatorFor(site.level, c);
        p.head("Console");
        if (g != null) p.add(GOOD, "Powered by the generator at " + at(g.pos()));
        else p.add(GOOD, "Powered by town power");
        p.head("Town power");
        p.add(PowerGrid.townPowered(site.level, c) ? GOOD : DIM, PowerGrid.townPowered(site.level, c) ? "On at the console" : "Not supplied at the console");
        List<GeneratorBE> gens = site.blockEntities(GeneratorBE.class);
        p.head(count(gens.size(), "generator"));
        for (GeneratorBE be : gens) {
            String tank = be.gen.cap <= 0 && be.gen != net.indcomplex.power.Gen.SOLAR ? ""
                    : be.gen == net.indcomplex.power.Gen.SOLAR ? ", battery " + be.charge / 1200 + " min"
                    : ", fuel " + be.fuel / 1200 + " min" + (be.gen == net.indcomplex.power.Gen.STEAM ? be.pump ? ", water by pump" : ", water " + be.water / 1200 + " min" : "");
            boolean low = be.gen.cap > 0 && be.gen != net.indcomplex.power.Gen.SOLAR && be.fuel < 2400;
            p.add(!be.running ? DIM : low ? WARN : GOOD, be.getBlockState().getBlock().getName().getString() + " at " + at(be.getBlockPos()) + ": "
                    + (be.running ? "running" : "off") + tank);
        }
    }

    // ------------------------------------------------------------------ stock
    private static void stock(ServerPlayer sp, Site site, Page p) {
        Map<Item, Long> have = new HashMap<>();
        List<RandomizableContainerBlockEntity> boxes = new ArrayList<>();
        boxes.addAll(site.blockEntities(ChestBlockEntity.class));
        boxes.addAll(site.blockEntities(BarrelBlockEntity.class));
        boxes.addAll(site.blockEntities(PartBinBE.class));
        for (ShipCrateBE crate : site.blockEntities(ShipCrateBE.class)) if (crate.mayUse(sp)) boxes.add(crate);
        int read = 0;
        for (RandomizableContainerBlockEntity box : boxes) {
            if (box.getLootTable() != null) continue;   // looking inside would fill it
            read++;
            for (int i = 0; i < box.getContainerSize(); i++) add(have, box.getItem(i));
        }
        for (StorageBE box : site.blockEntities(StorageBE.class)) {
            read++;
            for (int i = 0; i < box.getContainerSize(); i++) add(have, box.getItem(i));
        }
        p.head("In " + count(read, "container") + " (loaded parts of the site)");
        have.entrySet().stream().sorted(Map.Entry.<Item, Long>comparingByValue().reversed()).limit(60)
                .forEach(e -> p.add(TEXT, e.getValue() + " x " + new ItemStack(e.getKey()).getHoverName().getString()));
        if (have.size() > 60) p.add(DIM, "and " + (have.size() - 60) + " more kinds");
        if (have.isEmpty()) p.add(DIM, "Nothing stored.");
        List<AmmoDumpBE> dumps = site.blockEntities(AmmoDumpBE.class).stream().filter(d -> d.owner() != null && site.member(d.owner())).toList();
        if (!dumps.isEmpty()) p.head("Ammunition dumps");
        dumps.forEach(d -> p.add(d.total() > 0 ? TEXT : WARN, "Dump at " + at(d.getBlockPos()) + ": " + d.total() + " rounds and shells"));
    }
    private static void add(Map<Item, Long> have, ItemStack s) { if (!s.isEmpty()) have.merge(s.getItem(), (long) s.getCount(), Long::sum); }

    // ------------------------------------------------------------------ machines
    static List<ShopRegistry.Rec> machinesOf(ServerPlayer sp, Site site) {
        String dim = site.level.dimension().location().toString();
        return ShopRegistry.get(sp.server).mine(sp.server, sp).stream().filter(r -> r.dim.equals(dim) && site.contains(r.pos)).toList();
    }
    private static void machines(ServerPlayer sp, Site site, Page p) {
        List<ShopRegistry.Rec> ms = machinesOf(sp, site);
        p.head(count(ms.size(), "machine"));
        for (ShopRegistry.Rec r : ms) {
            CompoundTag s = r.snap;
            String problem = s.getString("problem"), job = s.getString("job");
            boolean busy = s.getBoolean("run") || s.getBoolean("proc");
            String state = r.paused ? "paused" : busy ? "making " + job + (s.getBoolean("proc") ? " (" + s.getInt("left") + " s left)" : "")
                    : problem.isEmpty() ? (job.isEmpty() ? "idle" : "idle, set to " + job) : problem;
            boolean loaded = net.indcomplex.core.ChunkGate.has(site.level, r.pos);
            p.add(!loaded ? DIM : busy ? GOOD : problem.isEmpty() ? TEXT : WARN,
                    s.getString("type") + ": " + state + (r.queue.isEmpty() ? "" : ", " + r.queue.size() + " queued") + (loaded ? "" : " (not loaded, last seen)"));
        }
        if (ms.isEmpty()) p.add(DIM, "No machines of yours on this site.");
    }

    // ------------------------------------------------------------------ robots
    static List<AutomatonEntity> robotsOf(ServerPlayer sp, Site site) {
        List<AutomatonEntity> out = new ArrayList<>();
        for (AutomatonEntity a : site.level.getEntities(EntityTypeTest.forClass(AutomatonEntity.class),
                a -> a.isAlive() && a.owner != null && site.contains(a.blockPosition()) && site.member(a.owner) && a.mayControl(sp))) out.add(a);
        out.sort(Comparator.comparingInt(AutomatonEntity::number));
        return out;
    }
    private static void robots(ServerPlayer sp, Site site, Page p) {
        List<AutomatonEntity> bots = robotsOf(sp, site);
        List<net.indcomplex.orders.RobotList.Rec> far = net.indcomplex.orders.RobotList.far(site.level.getServer(), r -> r.dim.equals(site.level.dimension().location().toString())
                && site.contains(r.pos) && site.member(r.owner));   // robotsany
        p.head(count(bots.size() + far.size(), "robot") + " on the site");
        for (var f : far) p.add(TEXT, f.name + " (battery " + f.battery + "%): " + f.farText(site.level.getServer().overworld().getGameTime()));
        for (AutomatonEntity b : bots) {
            int pct = Math.round(b.batteryFrac() * 100);
            p.add(pct < 15 ? WARN : TEXT, b.label() + " (battery " + pct + "%): " + b.statusText());
        }
        if (bots.isEmpty() && far.isEmpty()) p.add(DIM, "None of your robots is on this site.");
    }

    // ------------------------------------------------------------------ orders
    /** Orders are a person's own, not the land's: the viewer's. */
    static List<Order> ordersOf(Site site, UUID who) {
        return who == null ? List.of() : OrderManager.get(site.level.getServer()).orders(who);
    }
    private static void orders(ServerPlayer sp, Site site, Page p) {
        List<Order> os = ordersOf(site, sp.getUUID()).stream().filter(o -> !o.state.over()).toList();
        p.head(count(os.size(), "open order") + " of yours");
        for (Order o : os) {
            String state = o.paused ? "paused" : o.state.name().toLowerCase(Locale.ROOT);
            p.add(o.state == Order.State.BLOCKED ? WARN : TEXT, "#" + o.id + "  " + o.qty + " x " + itemName(o.item) + ": " + state);
            if (!o.note.isEmpty()) p.add(DIM, "    " + o.note);
        }
        if (os.isEmpty()) p.add(DIM, "No open orders.");
    }

    // ------------------------------------------------------------------ security
    /** {line, ...} of the owner's hired people who are on the site right now. */
    static List<String> guardsOf(Site site) {
        List<String> out = new ArrayList<>();
        if (site.owner == null) return out;
        var ow = site.level.getServer().overworld();
        if (site.level != ow) return out;
        for (var e : GarrisonData.get(ow).roster.entrySet()) {
            CompoundTag r = e.getValue();
            if (!site.owner.equals(r.getUUID("o"))) continue;
            Entity en = ow.getEntity(e.getKey());
            if (en != null && site.contains(en.blockPosition())) out.add(en instanceof net.indcomplex.garrison.Staff s ? s.line() : r.getString("l"));
        }
        return out;
    }
    static List<BlockPos> guardSpots(Site site) {
        List<BlockPos> out = new ArrayList<>();
        if (site.owner == null || site.level != site.level.getServer().overworld()) return out;
        for (var e : GarrisonData.get(site.level).roster.entrySet()) {
            if (!site.owner.equals(e.getValue().getUUID("o"))) continue;
            Entity en = site.level.getEntity(e.getKey());
            if (en != null && site.contains(en.blockPosition())) out.add(en.blockPosition());
        }
        return out;
    }
    private static void map(Site site, Page p, CompoundTag t) {
        t.put("map", CommandMap.build(site));
        p.add(DIM, "North is up. Only your own things on this site are shown.");
    }
    static List<CompoundDevice> devicesOf(Site site) {
        List<CompoundDevice> out = new ArrayList<>();
        for (CompoundDevice d : Compounds.all(site.level)) {
            String k = d.kind();
            if (k.startsWith("radar") || k.startsWith("sam") || k.startsWith("console_") || k.equals("camera") || k.equals("ammo_dump")) continue;
            if (d.owner() != null && site.member(d.owner()) && site.contains(d.devicePos())) out.add(d);
        }
        out.sort(Comparator.comparingDouble((CompoundDevice d) -> d.devicePos().distSqr(site.console)));
        return out;
    }
    static String kind(CompoundDevice d) {
        String k = d.kind().replace('_', ' ');
        if (k.startsWith("mg ")) k = "." + k.substring(3).replace("30", "30 machine gun").replace("50", "50 machine gun");
        return k.isEmpty() ? "Device" : Character.toUpperCase(k.charAt(0)) + k.substring(1);
    }
    private static void security(Site site, Page p) {
        List<String> guards = guardsOf(site);
        p.head("Hired people here: " + guards.size());
        guards.forEach(g -> p.add(TEXT, g));
        if (guards.isEmpty()) p.add(DIM, "None on this site.");
        List<CompoundDevice> dev = devicesOf(site);
        p.head("Air defense");
        p.add(DIM, "Crew, missile loaders, store and restock on one page.");
        p.buttons(null, "Automation", "automation");
        p.head("Sentries and guns: " + dev.size() + " (status only)");
        for (CompoundDevice d : dev) {
            String ammo = d.ammoTypes().isEmpty() ? "needs no ammunition" : Math.round(d.ammoFill() * 100) + "% ammunition";
            p.add(!d.working() ? BAD : !d.ammoTypes().isEmpty() && d.ammoFill() < .1f ? WARN : TEXT,
                    kind(d) + " at " + at(d.devicePos()) + ": " + (d.working() ? "ready" : "offline") + ", " + ammo);
        }
        if (dev.isEmpty()) p.add(DIM, "None on this site.");
    }

    // ------------------------------------------------------------------ doors, sirens, lockdown
    private static void doors(ServerPlayer sp, Site site, Page p) {
        CommandData.Post post = CommandData.get(site.level.getServer()).find(site.level, site.console);
        boolean locked = post != null && post.locked;
        boolean owner = site.isOwner(sp.getUUID()) || sp.hasPermissions(2);
        p.head("Lockdown");
        p.add(locked ? BAD : GOOD, locked ? "LOCKDOWN. Linked doors stay shut, sirens sound, guards are called to barracks." : "No lockdown.");
        if (!locked) p.buttons(null, "Lock down", "lockdown");
        else p.buttons(null, "Lift lockdown", "lift");
        List<CommandData.Link> links = post == null ? List.of() : post.links;
        p.head(links.size() == 1 ? "1 linked door or siren" : links.size() + " linked doors and sirens");
        if (links.isEmpty()) p.add(DIM, "Right-click this console with a Network Key, then the door, gate or siren.");
        for (CommandData.Link l : links) {
            if (!site.contains(l.pos)) continue;
            boolean loaded = net.indcomplex.core.ChunkGate.has(site.level, l.pos);
            boolean gone = loaded && (l.type == CommandData.DOOR ? !Lockdown.isDoor(site.level, l.pos)
                    : !(site.level.getBlockState(l.pos).getBlock() instanceof net.indcomplex.security.AlarmSirenBlock));
            boolean open = loaded && !gone && l.type == CommandData.DOOR && Lockdown.isOpen(site.level, l.pos);
            String state = !loaded ? "not loaded" : gone ? "gone" : l.type == CommandData.SIREN ? (locked ? "sounding" : "ready") : open ? "open" : "shut";
            p.add(gone ? BAD : open ? WARN : loaded ? TEXT : DIM, l.name + " (" + at(l.pos) + "): " + state);
            List<String> b = new ArrayList<>();
            if (l.type == CommandData.DOOR && loaded && !gone && !locked) { b.add(open ? "Close" : "Open"); b.add(open ? "close" : "open"); }
            if (owner && !locked) { b.add("Unlink"); b.add("unlink"); }
            if (!b.isEmpty()) p.buttons(l.pos, b.toArray(String[]::new));
        }
    }

    private static void log(Site site, Page p) {
        CommandData.Post post = CommandData.get(site.level.getServer()).find(site.level, site.console);
        p.head("Latest events");
        if (post == null || post.log.isEmpty()) p.add(DIM, "Nothing yet.");
        else post.log.forEach(s -> p.add(TEXT, s));
    }
}
