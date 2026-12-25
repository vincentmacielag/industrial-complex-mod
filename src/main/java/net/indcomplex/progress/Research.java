/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/** The research tree: Machining (faster machines) and Materials (new alloys in the vacuum furnace). Timers use real time and finish offline. */
public final class Research {
    private Research() {}

    public record Part(String item, int count) {}
    public record Node(String id, String name, int tier, int level, List<String> after, List<Part> parts, int branch, int speed, String alloy, String gives) {}
    /** Branches; each has its own test block: tester, rig, propulsion cell, plasma cell, vacuum chamber. */
    static final String[] BRANCHES = {"Materials", "Machining", "Rockets", "Energy", "Moon"};
    private static final int MAT = 0, MACH = 1, ROCKET = 2, ENERGY = 3, MOON = 4;

    private static Part p(String path, int n) { return new Part("indcomplex:" + path, n); }

    public static final List<Node> ALL = List.of(
            new Node("m1", "Rigid setups", 1, 2, List.of(), List.of(p("carbide_insert", 4)), MACH, 5, "", "Your machines run 5% faster"),
            new Node("m2", "In-process gauging", 2, 2, List.of("m1"), List.of(p("circuit_board", 8), p("hardened_shaft", 4)), MACH, 5, "", "5% faster again"),
            new Node("m3", "Linear drives", 3, 3, List.of("m2"), List.of(p("bearing_ring", 8), p("servo_pack", 2)), MACH, 10, "", "10% faster again"),
            new Node("m4", "Adaptive control", 4, 4, List.of("m3"), List.of(p("cbn_insert", 8), p("sensor_suite", 2)), MACH, 10, "", "10% faster again"),
            new Node("a1", "Aluminum-lithium", 1, 2, List.of(), List.of(p("aluminum_plate", 16)), MAT, 0, "al_li_ingot", "Al-Li ingot in the vacuum furnace"),
            new Node("a2", "Maraging steel", 2, 2, List.of("a1"), List.of(p("steel_plate", 32)), MAT, 0, "maraging_steel_ingot", "Maraging steel in the vacuum furnace"),
            new Node("a2b", "Chamber liner alloy", 2, 3, List.of("a1"), List.of(p("nickel_ingot", 16)), MAT, 0, "liner_alloy_ingot", "Liner alloy in the vacuum furnace"),
            new Node("a3", "Blade alloy", 3, 3, List.of("a2"), List.of(p("inconel_plate", 16)), MAT, 0, "blade_alloy_ingot", "Blade alloy in the vacuum furnace"),
            new Node("a3b", "Superconductor wire", 3, 4, List.of("a2b"), List.of(p("titanium_plate", 16)), MAT, 0, "superconductor_wire", "Superconductor wire in the vacuum furnace"),
            new Node("a4", "Reusable tiles", 4, 4, List.of("a3"), List.of(p("heat_shield_panel", 8)), MAT, 0, "reusable_tile", "Reusable tiles in the vacuum furnace"),
            new Node("r2", "Throttling engines", 2, 4, List.of("a2b"), List.of(p("nozzle", 4), p("combustion_chamber", 2)), ROCKET, 0, "",
                    "Heron engine failures half as likely, landings and catches 1.5% surer"),
            new Node("r3", "Landing guidance and legs", 3, 4, List.of("r2"), List.of(p("avionics_bay", 2), p("titanium_plate", 16)), ROCKET, 0, "",
                    "A booster landing or catch fails half as often"),
            new Node("r3b", "Reusable heat shield", 3, 4, List.of("r2", "a4"), List.of(p("composite_panel", 4)), ROCKET, 0, "",
                    "The big ship's catch fails half as often"),
            new Node("r4a", "Booster recovery", 4, 4, List.of("r3"), List.of(p("turbopump_housing", 4), p("fuel_tank", 4)), ROCKET, 0, "",
                    "Servicing a landed booster takes no parts"),
            new Node("r4b", "Full reuse", 4, 5, List.of("r4a", "r3b"), List.of(p("blisk_rotor", 4), p("fuel_tank", 6)), ROCKET, 0, "",
                    "Service takes half the time and a landed rocket keeps its static fire"),
            new Node("e3", "Reactor engineering", 3, 4, List.of("a2"), List.of(p("pressure_vessel", 2)), ENERGY, 0, "",
                    "Your Small Modular Reactor burns 20% less fuel"),
            new Node("e3b", "Superconducting magnets", 3, 4, List.of("a3b"), List.of(p("inconel_plate", 16)), ENERGY, 0, "",
                    "Your Fusion Reactor burns 20% less fuel"),
            new Node("e4", "Plasma confinement", 4, 4, List.of("e3", "e3b"), List.of(p("power_cell", 8)), ENERGY, 0, "",
                    "Your reactors power half as far again"),
            new Node("e4b", "Fusion output", 4, 5, List.of("e4"), List.of(p("ai_chip", 4)), ENERGY, 0, "",
                    "Your Fusion Reactor gives a site 3000 kW instead of 2000"),
            new Node("l4", "Life support", 4, 5, List.of("r4a"), List.of(p("pressure_vessel", 4)), MOON, 0, "",
                    "Your moon suit air lasts half as long again"),
            new Node("l4b", "Orbital refueling", 4, 5, List.of("r4b"), List.of(p("fuel_tank", 8)), MOON, 0, "",
                    "Your Moon flights load a quarter less propellant"),
            new Node("l4c", "Moon logistics", 4, 5, List.of("l4", "l4b"), List.of(p("sensor_suite", 4)), MOON, 0, "",
                    "Your moon cargo flights arrive in half the time"));

    /** Rockets, energy and moon projects have their own off switch. */
    static boolean shown(Node n) { return n.branch() < ROCKET || net.indcomplex.core.Lanes.on("labs"); }

    static final long[] CASH = {0, 5_000, 25_000, 90_000, 300_000};
    static final int[] MINUTES = {0, 10, 30, 60, 120};
    static final int[] TESTS = {0, 2, 3, 4, 5};
    static final long TEST_MS = 180_000;
    private static final Set<String> PLATES = Set.of("indcomplex:aluminum_plate", "indcomplex:steel_plate", "indcomplex:titanium_plate", "indcomplex:inconel_plate",
            "indcomplex:ground_plate", "indcomplex:aluminum_bar_blanks", "indcomplex:steel_bar_blanks");

    public static Node get(String id) { for (Node n : ALL) if (n.id().equals(id)) return n; return null; }

    public static boolean has(MinecraftServer s, UUID u, String node) {
        ProgressData d = ProgressData.get(s);
        for (UUID m : ProgressData.members(s, u)) if (d.player(m).getCompound("research").contains(node)) return true;
        return false;
    }

    /** True when this shop has researched any alloy. */
    public static boolean anyAlloy(MinecraftServer s, UUID u) {
        for (Node n : ALL) if (!n.alloy().isEmpty() && has(s, u, n.id())) return true;
        return false;
    }

    /** Is this furnace recipe open to the player who runs the furnace? Plain recipes always are. */
    public static boolean mayMelt(MinecraftServer s, UUID researcher, String recipe) {
        for (Node n : ALL) if (!n.alloy().isEmpty() && recipe.equals(n.alloy())) return Progress.on() && researcher != null && has(s, researcher, n.id());
        return true;
    }

    static int bonus(MinecraftServer s, UUID u) {
        int pct = 0;
        for (Node n : ALL) if (n.speed() > 0 && has(s, u, n.id())) pct += n.speed();
        return Math.min(50, pct);
    }

    private record Cached(float speed, long at) {}
    private static final Map<ProductionMachineBlockEntity, Cached> SPEED = new WeakHashMap<>();

    /** Factor on a machine's speed from its owner's research, looked up at most every 100 ticks. */
    public static float speed(ProductionMachineBlockEntity be) {
        if (!(be.getLevel() instanceof ServerLevel sl) || !Progress.on()) return 1f;
        Cached c = SPEED.get(be);
        if (c != null && sl.getGameTime() - c.at() < 100 && sl.getGameTime() >= c.at()) return c.speed();
        var r = ShopRegistry.get(sl.getServer()).recs.get(sl.dimension().location() + "|" + be.getBlockPos().asLong());
        float f = r == null || r.owner == null ? 1f : 1f + bonus(sl.getServer(), r.owner) / 100f;
        SPEED.put(be, new Cached(f, sl.getGameTime()));
        return f;
    }

    static int slots(long level) { return level >= 5 ? 3 : level >= 3 ? 2 : 1; }

    private static CompoundTag labs(MinecraftServer s) { return ProgressData.sub(ProgressData.get(s).root, "labs"); }

    /** The running project of this shop for a node (keyed by who paid), or null. */
    static String key(MinecraftServer s, Set<UUID> who, String node) {
        for (UUID u : who) if (labs(s).contains(u + "|" + node)) return u + "|" + node;
        return null;
    }
    static CompoundTag project(MinecraftServer s, Set<UUID> who, String node) {
        String k = key(s, who, node);
        return k == null ? null : labs(s).getCompound(k);
    }

    /** null = can be started. */
    static String locked(MinecraftServer s, Set<UUID> who, Node n) {
        ProgressData d = ProgressData.get(s);
        if (d.best(who, "level") < n.level()) return "needs company level " + n.level();
        UUID any = who.iterator().next();
        for (String a : n.after()) if (!has(s, any, a)) return "needs " + get(a).name();
        int running = 0;
        for (String k : labs(s).getAllKeys()) if (who.contains(UUID.fromString(k.substring(0, k.indexOf('|'))))) running++;
        if (running >= slots(d.best(who, "level"))) return "your project slots are full";
        return null;
    }

    private static boolean atDesk(ServerPlayer p) {
        CompoundTag t = ProgressData.get(p.server).player(p.getUUID());
        if (!t.contains("desk")) return false;
        BlockPos pos = BlockPos.of(t.getLong("desk"));
        return t.getString("deskDim").equals(p.level().dimension().location().toString()) && pos.distToCenterSqr(p.position()) <= 100
                && p.level().getBlockState(pos).is(Benches.DESK.get());
    }

    static String start(ServerPlayer p, String id) {
        Node n = get(id);
        if (n == null || !shown(n)) return "No such project.";
        if (!atDesk(p)) return "Stand at a Research Desk (right-click it) to start a project.";
        var s = p.server;
        Set<UUID> who = ProgressData.members(s, p.getUUID());
        if (has(s, p.getUUID(), id)) return "Already researched.";
        if (project(s, who, id) != null) return "Already running.";
        String why = locked(s, who, n);
        if (why != null) return "Not yet: " + why + ".";
        String biz = net.indcomplex.business.Business.balance(p) >= 0 ? net.indcomplex.business.BizData.get(s).payAs.get(p.getUUID()) : null;
        if (!Bank.charge(p, CASH[n.tier()], "Research: " + n.name())) return "It costs " + Money.fmt(CASH[n.tier()]) + " and you can not pay it.";
        CompoundTag t = new CompoundTag();
        t.putLong("paid", CASH[n.tier()]);
        if (biz != null) t.putString("biz", biz);   // company money goes back to the company
        labs(s).put(p.getUUID() + "|" + id, t);
        ProgressData.get(s).setDirty();
        return "Started. Now press Give with the parts in your inventory, and run " + TESTS[n.tier()] + " tests.";
    }

    static String give(ServerPlayer p, String id) {
        Node n = get(id);
        var s = p.server;
        CompoundTag t = n == null ? null : project(s, Set.of(p.getUUID()), id);
        if (t == null) return "Only who paid for the project can hand in its parts.";
        CompoundTag parts = ProgressData.sub(t, "parts");
        int given = 0;
        for (Part part : n.parts()) {
            int left = part.count() - parts.getInt(part.item());
            for (int i = 0; i < p.getInventory().getContainerSize() && left > 0; i++) {
                ItemStack st = p.getInventory().getItem(i);
                if (st.isEmpty() || !Prices.idOf(st.getItem()).equals(part.item())) continue;
                int k = Math.min(left, st.getCount());
                st.shrink(k);
                left -= k;
                given += k;
                parts.putInt(part.item(), parts.getInt(part.item()) + k);
            }
        }
        ProgressData.get(s).setDirty();
        pass(s);
        return given > 0 ? "Handed in " + given + " parts." : "You carry none of the parts it still needs.";
    }

    /** Cash and parts go back to the payer. Test coupons were used up in the tests. */
    static String cancel(ServerPlayer p, String id) {
        var s = p.server;
        CompoundTag t = project(s, Set.of(p.getUUID()), id);
        if (t == null) return "Only who paid for the project can cancel it.";
        labs(s).remove(p.getUUID() + "|" + id);
        ProgressData.get(s).setDirty();
        var bd = net.indcomplex.business.BizData.get(s);
        var company = t.contains("biz") ? bd.biz.get(t.getString("biz")) : null;
        if (company != null) { net.indcomplex.business.BizOps.income(bd, company, p.getUUID(), t.getLong("paid"), "Research cancelled", Bank.day(s)); bd.setDirty(); }
        else Bank.pay(s, p.getUUID(), t.getLong("paid"), "Research cancelled");
        CompoundTag parts = t.getCompound("parts");
        for (String item : parts.getAllKeys()) for (int left = parts.getInt(item); left > 0; ) {
            ItemStack st = new ItemStack(Prices.item(item), 1);
            st.setCount(Math.min(left, st.getMaxStackSize()));
            left -= st.getCount();
            Bank.give(p, st);
        }
        return "Cancelled: " + Money.fmt(t.getLong("paid")) + " and your parts are back.";
    }

    static boolean coupon(int block, ItemStack st) {
        String id = Prices.idOf(st.getItem());
        return switch (block) {
            case MAT -> PLATES.contains(id);
            case MACH -> st.get(net.indcomplex.machine.Machines.GRADE.get()) != null && (id.endsWith("shaft") || id.endsWith("gear"));
            case ROCKET -> id.equals("indcomplex:nozzle") || id.equals("indcomplex:inconel_injector");
            case ENERGY -> id.equals("indcomplex:power_cell");
            case MOON -> id.equals("indcomplex:sensor_suite") || id.equals("indcomplex:solar_panel_frame");
            default -> false;
        };
    }

    /** Tests of a project: {finished, running, on the branch's own block}. */
    static int[] tests(CompoundTag t, Node n, long now) {
        int done = 0, run = 0, own = 0;
        for (var x : t.getList("tests", 10)) {
            CompoundTag c = (CompoundTag) x;
            if (c.getLong("end") <= now) done++; else run++;
            if ((c.contains("k") ? c.getInt("k") : c.getBoolean("rig") ? MACH : MAT) == n.branch()) own++;
        }
        return new int[] {done, run, own};
    }

    /** One coupon used on a test block. Returns what to tell the player; the coupon shrinks only when a test starts. */
    static String test(ServerPlayer p, BlockPos pos, int block, ItemStack held) {
        var s = p.server;
        long now = System.currentTimeMillis();
        String at = p.level().dimension().location() + "|" + pos.asLong();
        CompoundTag labs = labs(s);
        for (String k : labs.getAllKeys()) for (var x : labs.getCompound(k).getList("tests", 10)) {
            CompoundTag c = (CompoundTag) x;
            if (c.getString("at").equals(at) && c.getLong("end") > now) return "A test is running: " + ((c.getLong("end") - now + 999) / 1000) + " s left.";
        }
        Set<UUID> who = ProgressData.members(s, p.getUUID());
        for (Node n : ALL) {
            CompoundTag t = project(s, who, n.id());
            if (t == null || !shown(n)) continue;
            int[] c = tests(t, n, now);
            int left = TESTS[n.tier()] - c[0] - c[1];
            if (left <= 0 || left == 1 && c[2] == 0 && block != n.branch()) continue;   // the last one must be on the branch's own block
            ListTag list = t.getList("tests", 10);
            CompoundTag x = new CompoundTag();
            x.putLong("end", now + TEST_MS);
            x.putInt("k", block);
            x.putString("at", at);
            list.add(x);
            t.put("tests", list);
            if (!p.getAbilities().instabuild) held.shrink(1);
            ProgressData.get(s).setDirty();
            return "Test " + (c[0] + c[1] + 1) + " of " + TESTS[n.tier()] + " for " + n.name() + " is running (3 minutes).";
        }
        return "No project of your shop needs a test on this block. Start one at a Research Desk.";
    }

    /** Every 40 ticks: a project with its parts and tests starts its timer; a finished timer gives the node. */
    static void pass(MinecraftServer s) {
        CompoundTag labs = labs(s);
        long now = System.currentTimeMillis();
        for (String k : new ArrayList<>(labs.getAllKeys())) {
            CompoundTag t = labs.getCompound(k);
            Node n = get(k.substring(k.indexOf('|') + 1));
            if (n == null) continue;
            UUID payer = UUID.fromString(k.substring(0, k.indexOf('|')));
            long length = MINUTES[n.tier()] * 60_000L;
            if (!t.contains("ends")) {
                boolean parts = n.parts().stream().allMatch(part -> t.getCompound("parts").getInt(part.item()) >= part.count());
                if (parts && tests(t, n, now)[0] >= TESTS[n.tier()]) {
                    t.putLong("ends", now + length);
                    ProgressData.get(s).setDirty();
                    Progress.tell(s, payer, n.name() + ": parts and tests done, ready in " + MINUTES[n.tier()] + " minutes.");
                }
                continue;
            }
            if (t.getLong("ends") - now > length) { t.putLong("ends", now + length); ProgressData.get(s).setDirty(); }
            if (now < t.getLong("ends")) continue;
            labs.remove(k);
            ProgressData d = ProgressData.get(s);
            for (UUID u : ProgressData.members(s, payer)) ProgressData.sub(d.player(u), "research").putBoolean(n.id(), true);
            d.setDirty();
            Bank.tell(s, payer, "Research done: " + n.name() + ". " + n.gives() + ".", true);
        }
    }
}
