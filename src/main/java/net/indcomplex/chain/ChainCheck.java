/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.chain;

import com.mojang.authlib.GameProfile;
import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.chain.ChainData.Line;
import net.indcomplex.chain.ChainData.Load;
import net.indcomplex.chain.ChainData.Plan;
import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shipyard.DockData;
import net.indcomplex.shipyard.YardChain;
import net.indcomplex.shipyard.ShipTypes;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * "/indc check chain": a chip fab, an electronics shop and a shipyard of one player build a Warden frigate: on one site, on two sites, without the
 * electronics shop, with a restart half way, and with the order lost half way. Every piece and every dollar is counted. In these the MACHINE TIME
 * is a stand-in: the check itself takes the parts out of the maker's chests and puts the product into its crate. The last part is a contract
 * that is no ship, made for real by a hired machinist at a real machine.
 */
public final class ChainCheck {
    private static final String SHIP = "ffg_w", DOCK = "chain_check";
    private static final String[] FAB = {"power_chip", "memory_chip", "processor_chip", "ai_chip"}, SHOP = {"circuit_board", "combat_computer"}, YARD = {"naval_radar_face"};
    private final Checks.Report r;
    private final ServerLevel lv;
    private final ServerPlayer p;
    private final BlockPos o;
    private final List<Claim> claims = new ArrayList<>();
    private final List<BlockPos> machines = new ArrayList<>(), placed = new ArrayList<>();
    private String fab = "", shop = "";
    private final Map<String, Integer> made = new HashMap<>(), eaten = new HashMap<>(), bought = new HashMap<>();
    private final Set<Load> known = Collections.newSetFromMap(new IdentityHashMap<>());
    private int orders;
    private String trouble = "";
    private final List<String> memo = new ArrayList<>();

    private final net.minecraft.server.MinecraftServer s;
    /** Test games only: "/chaindemo 1..7" puts the test land up for a real player and opens the page in one state. */
    static void demo(net.neoforged.neoforge.event.RegisterCommandsEvent e) {
        if (net.neoforged.fml.loading.FMLEnvironment.production) return;
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("chaindemo").then(net.minecraft.commands.Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 7)).executes(c -> {
            if (demo != null) demo.clear(); else demo = new ChainCheck(c.getSource().getPlayerOrException());
            demo.show(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "n"));
            return 1;
        })));
    }
    private static ChainCheck demo;
    private ChainCheck(ServerPlayer who) {
        r = null; s = who.server; lv = s.overworld(); p = who;
        BlockPos at = lv.getSharedSpawnPos();
        o = new BlockPos(at.getX() + 1600, 200, at.getZ() + 1600);
        chunks(true); set(me(), 50_000_000);
        BizOps.create(EconData.get(s), BizData.get(s), p.getUUID(), "Dev", "Check Chips", 1, Bank.day(s)); fab = "b:" + BizOps.lastOpenedId;
        BizOps.create(EconData.get(s), BizData.get(s), p.getUUID(), "Dev", "Check Electronics", 1, Bank.day(s)); shop = "b:" + BizOps.lastOpenedId;
        EconData.get(s).rep.put(p.getUUID(), 100_000);
    }
    /** 1 before the start, 2 half way, 3 limit too small, 4 no crew, 5 without the electronics shop, 6 a contract that is no ship, 7 not started ship with goods. */
    private void show(int n) {
        ChainRun.noCrewNeeded = n != 4; OrderManager.handsForCheck = p.getUUID();
        claim(0, fab, "Check Chips"); furnish(0, 5, FAB);
        claim(48, n == 5 ? "" : shop, n == 5 ? "Empty lot" : "Check Electronics"); if (n != 5) furnish(48, 14, SHOP);
        claim(96, "", "Check Yard"); furnish(96, 8, YARD);
        ContractBoard.Contract c = n == 6 ? contract("indcomplex:combat_computer", 2, 900_000, false) : contract("indcomplex:" + SHIP, 1, 13_500_000, true);
        DockData.State st = new DockData.State();
        if (n != 6 && n != 7) {
            YardChain.dockForCheck(DOCK, o.offset(120, 0, 20));
            st.built = true; st.owner = p.getUUID().toString(); st.ship = SHIP; st.deal = c.id; st.stage = n == 1 ? 0 : 3;
            DockData.get(lv).docks.put(DOCK, st);
        }
        set(me(), 12_000_000); set(fab, 5_000); set(shop, 200_000);
        CompoundTag go = new CompoundTag(); go.putInt("cid", c.id); go.putLong("limit", n == 3 ? 300_000 : 9_000_000);
        if (n == 4) for (String i : new String[]{"naval_radar_face", "combat_computer", "circuit_board", "processor_chip", "ai_chip"}) { go.putString("item", "indcomplex:" + i); go.putString("to", "make"); ChainNet.press(p, "mode", go); }
        if (n != 1) ChainNet.press(p, "start", go);
        Plan plan = ChainNet.plan(p, c);
        if (n != 1) for (int i = 0; i < (n == 5 || n == 7 ? 3 : 7); i++) {
            for (Line l : plan.lines.values()) l.retry = 0;
            ChainRun.round(p, plan);
            if (i == 6 || n != 2 && n != 6 && n != 7) continue;
            work(plan);
            if (i < 5) for (Load l : plan.loads) l.arrive = Math.min(l.arrive, Bank.now(s));
        }
        ChainNet.open(p, c.id);
    }

    private ChainCheck(Checks.Report r) {
        this.r = r; s = r.server; lv = s.overworld();
        BlockPos at = lv.getSharedSpawnPos();
        o = new BlockPos(at.getX() + 1600, 200, at.getZ() + 1600);
        p = FakePlayerFactory.get(lv, new GameProfile(UUID.nameUUIDFromBytes("chaincheck".getBytes()), "chaincheck"));
    }

    static void run(Checks.Report r) {
        if (!ChainNet.on()) { r.check("switched off on this server, not run", true); r.done(); return; }
        ChainCheck k = new ChainCheck(r);
        r.limit(60_000);
        k.chunks(true);
        k.step(60, k::all);
    }
    private void step(int ticks, Runnable next) {
        r.after(ticks, () -> { try { next.run(); } catch (RuntimeException ex) { end(); throw ex; } });
    }
    private void chunks(boolean on) {
        for (int[] b : new int[][]{{-8, 158}, {600, 660}}) for (int x = (o.getX() + b[0]) >> 4; x <= (o.getX() + b[1]) >> 4; x++) for (int z = (o.getZ() - 8) >> 4; z <= (o.getZ() + 64) >> 4; z++) lv.setChunkForced(x, z, on);
    }

    private long cash(String a) { return Crew.balance(s, a); }
    private void set(String a, long n) {
        if (a.startsWith("p:")) { EconData.get(s).add(p.getUUID(), n - cash(a), "check", Bank.day(s)); return; }
        var b = BizData.get(s).biz.get(a.substring(2)); b.balance = b.startTotal = n;
    }
    private String me() { return "p:" + p.getUUID(); }
    private long money() { return cash(me()) + cash(fab) + cash(shop); }

    private void all() {
        var bd = BizData.get(s);
        set(me(), 50_000_000);
        String a = BizOps.create(EconData.get(s), bd, p.getUUID(), "chaincheck", "Check Chips", 1, Bank.day(s)); fab = "b:" + BizOps.lastOpenedId;
        String b = BizOps.create(EconData.get(s), bd, p.getUUID(), "chaincheck", "Check Electronics", 1, Bank.day(s)); shop = "b:" + BizOps.lastOpenedId;
        if (!r.check("two companies of one player", a == null && b == null, a + " " + b)) { end(); return; }
        EconData.get(s).rep.put(p.getUUID(), 100_000);
        ChainRun.noCrewNeeded = true; OrderManager.handsForCheck = p.getUUID();
        ship("one site", 0, true, 0);
        ship("two sites", 600, true, 0);
        ship("electronics shop missing", 0, false, 0);
        ship("restart half way", 0, true, 1);
        ship("order lost half way", 0, true, 2);
        partialIntegration();
        page();
        ChainRun.noCrewNeeded = false; OrderManager.handsForCheck = null;
        real();
    }

    // ------------------------------------------------------------------ the test land
    private Claim claim(int dx, String biz, String name) {
        Claim c = new Claim(Claim.Kind.DEED, PropertyData.get(lv).nextDeed++);
        c.x0 = o.getX() + dx; c.z0 = o.getZ(); c.x1 = c.x0 + 47; c.z1 = c.z0 + 60; c.owner = p.getUUID(); c.ownerName = "chaincheck"; c.business = name; c.biz = biz.startsWith("b:") ? biz.substring(2) : "";
        PropertyData.get(lv).deeds.add(0, c); claims.add(c);
        return c;
    }
    /** The machine for it and, for a chip, the machines for its wafers and trays. */
    private static void needs(Item item, Set<Item> out) {
        if (!out.add(item)) return;
        for (Job.Input i : OrderManager.jobs(item).get(0).inputs()) {
            Item x = i.ingredient().getItems().length == 1 ? i.ingredient().getItems()[0].getItem() : null;
            if (x != null && !OrderManager.jobs(x).isEmpty() && !net.indcomplex.managerbuy.Supplies.usable(x)) needs(x, out);
        }
    }
    private void furnish(int dx, int chests, String... items) {
        int x = 2, row = 14;
        Set<Item> all = new java.util.LinkedHashSet<>();
        for (String i : items) needs(Prices.item("indcomplex:" + i), all);
        Set<MachineType> have = new java.util.HashSet<>();
        for (Item i : all) {
            Job j = OrderManager.jobs(i).get(0);
            if (have.stream().anyMatch(m -> m.canRun(j))) continue;
            MachineType t = java.util.Arrays.stream(MachineType.values()).filter(m -> m.canRun(j) && Machines.PRODUCTION.containsKey(m)).findFirst().orElseThrow();
            have.add(t);
            BlockPos at = o.offset(dx + x, 0, row);
            DevCommands.place(lv, at, Direction.SOUTH, t);
            if (lv.getBlockEntity(at) instanceof ProductionMachineBlockEntity be) ShopRegistry.touchNow(be);
            machines.add(at); x += 11; if (x > 38) { x = 2; row += 11; }
        }
        for (int i = 0; i <= chests; i++) {
            BlockPos at = o.offset(dx + 2 + 2 * i, 0, 4);
            lv.setBlock(at, i == 0 ? Ship.CRATE.get().defaultBlockState() : Blocks.CHEST.defaultBlockState(), 3);
            if (lv.getBlockEntity(at) instanceof ShipCrateBE k) k.owner = p.getUUID();
            placed.add(at);
        }
    }
    private void clear() {
        for (BlockPos b : placed) { if (lv.getBlockEntity(b) instanceof Container k) k.clearContent(); lv.removeBlock(b, false); }
        for (BlockPos b : machines) {
            if (lv.getBlockEntity(b) instanceof ProductionMachineBlockEntity m) { for (int s = 0; s < m.inv.getSlots(); s++) m.inv.setStackInSlot(s, ItemStack.EMPTY); for (BlockPos q : net.indcomplex.machine.Multiblock.cells(b, m.facing(), m.machineType())) lv.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); }
            ShopRegistry.get(s).recs.remove("minecraft:overworld|" + b.asLong());
        }
        placed.clear(); machines.clear();
        PropertyData.get(lv).deeds.removeAll(claims); claims.clear();
        DockData.get(lv).docks.remove(DOCK); YardChain.dockForCheck(DOCK, null);
        ContractBoard.get(s).contracts.removeIf(c -> p.getUUID().equals(c.winner));
        ChainData.get(s).plans.values().removeIf(x -> x.owner.equals(p.getUUID()));
        for (Order x : OrderManager.get(s).orders(p.getUUID())) if (!x.state.over()) OrderManager.get(s).cancel(x.id);
    }

    // ------------------------------------------------------------------ a ship
    private void ship(String name, int away, boolean electronics, int twist) {
        made.clear(); eaten.clear(); bought.clear(); known.clear(); orders = 0; trouble = "";
        try {
            claim(away, fab, "Check Chips"); furnish(away, 5, FAB);
            if (electronics) { claim(48, shop, "Check Electronics"); furnish(48, 14, SHOP); }
            claim(96, "", "Check Yard"); furnish(96, 8, YARD);
            if (!electronics) claim(48, "", "Empty lot");
            YardChain.dockForCheck(DOCK, o.offset(120, 0, 20));
            ContractBoard.Contract c = contract("indcomplex:" + SHIP, 1, 13_500_000, true);
            DockData.State st = new DockData.State(); st.built = true; st.owner = p.getUUID().toString(); st.ship = SHIP; st.deal = c.id;
            DockData.get(lv).docks.put(DOCK, st);
            set(me(), 12_000_000); set(fab, 5_000); set(shop, 200_000);
            long before = money();
            CompoundTag view = ChainNet.state(p, c.id, "", true);
            r.check(name + ": the page shows the plan before anything is spent", money() == before && view.getLong("todo") > 0 && view.getLong("limit") >= view.getLong("todo"), view.getLong("todo"));
            CompoundTag go = new CompoundTag(); go.putInt("cid", c.id); go.putLong("limit", view.getLong("limit") + 3_000_000);
            r.check(name + ": started", ChainNet.press(p, "start", go).ok());
            Plan plan = ChainData.get(s).plans.get(c.id);
            long spent = 0; boolean lost = false;
            for (int i = 0; i < 90 && ChainData.get(s).plans.containsKey(c.id); i++) {
                plan = ChainData.get(s).plans.get(c.id);
                for (Line l : plan.lines.values()) l.retry = 0;
                ChainRun.round(p, plan);
                spent = plan.spent;
                for (Line l : plan.lines.values()) if (!l.why.isEmpty()) memo.add(name + " " + l.item.substring(11) + ": " + l.why);
                watch(plan);
                if (twist == 1 && i == 5) {   // everything the chain knows goes through a save
                    ChainData d = ChainData.get(s);
                    ChainData back = ChainData.load(d.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
                    r.check(name + ": orders and goods on the way survive the save", back.plans.get(c.id).loads.size() == plan.loads.size() && back.plans.get(c.id).lines.values().stream().filter(l -> l.order >= 0).count() == plan.lines.values().stream().filter(l -> l.order >= 0).count(), plan.loads.size() + " loads");
                    d.plans.clear(); d.plans.putAll(back.plans);
                    plan = d.plans.get(c.id); known.clear(); known.addAll(plan.loads);
                }
                if (twist == 2 && i == 5) { c.state = ContractBoard.S_FAILED; lost = true; }
                if (!lost) work(plan);
                for (Load l : plan.loads) l.arrive = Math.min(l.arrive, Bank.now(s));
                if (!lost && st.stage < ShipTypes.STAGES && ShipTypes.get(SHIP).stages().get(st.stage).need().entrySet().stream().allMatch(e -> st.delivered.getOrDefault(e.getKey(), 0) >= e.getValue())) {
                    st.delivered.forEach((k, n) -> eaten.merge(k, n, Integer::sum));
                    st.stage++; st.delivered.clear();
                    if (st.stage == ShipTypes.STAGES) c.state = ContractBoard.S_DONE;
                }
            }
            if (twist == 2) r.check(name + ": the page closes itself, no order stays open", !ChainData.get(s).plans.containsKey(c.id) && OrderManager.get(s).orders(p.getUUID()).stream().allMatch(x -> x.state.over()));
            else {
                r.check(name + ": the ship got all her parts and the chain closed", st.stage == ShipTypes.STAGES && !ChainData.get(s).plans.containsKey(c.id), "stage " + st.stage + " " + state(c));
                r.check(name + ": radars made here, 3 of them", made.getOrDefault("indcomplex:naval_radar_face", 0) == 3, made.get("indcomplex:naval_radar_face"));
                r.check(name + (electronics ? ": 6 computers made here" : ": the computers were bought"), electronics ? made.getOrDefault("indcomplex:combat_computer", 0) == 6 : bought.getOrDefault("indcomplex:combat_computer", 0) == 6, made + " " + bought.get("indcomplex:combat_computer"));
                if (electronics) r.check(name + ": the chips came from the own fab", made.getOrDefault("indcomplex:processor_chip", 0) >= 288 && !bought.containsKey("indcomplex:processor_chip"), made.get("indcomplex:processor_chip") + " " + bought.get("indcomplex:processor_chip"));
            }
            if (twist != 2) r.check(name + ": no company of his ends poorer for its work", cash(fab) >= 5_000 && cash(shop) >= 200_000, cash(fab) + " " + cash(shop));
            r.check(name + ": every order found its parts", trouble.isEmpty(), trouble);
            Map<String, Integer> there = goods(st);
            String wrong = "";
            Set<String> ids = new java.util.TreeSet<>(made.keySet()); ids.addAll(bought.keySet());
            for (String i : ids) { int in = made.getOrDefault(i, 0) + bought.getOrDefault(i, 0), out = eaten.getOrDefault(i, 0) + there.getOrDefault(i, 0); if (in != out) wrong += i + " in " + in + " used or left " + out + "; "; }
            r.check(name + ": no piece lost or doubled, " + ids.size() + " kinds", wrong.isEmpty(), wrong);
            r.check(name + ": no dollar lost or doubled", before - money() == spent, (before - money()) + " gone, " + spent + " on the books");
            net.indcomplex.IndComplex.LOG.info("[chain] {}: {} orders, spent {}, fab {} shop {}, plan said {}", name, orders, spent, cash(fab), cash(shop), view.getLong("todo"));
        } finally { clear(); }
    }

    /**
     * Partial vertical integration: Shipyard + Computer/Electronics Company + Machine Shop, with NO Chip Fab.
     * Proves the pipeline buys missing chips automatically, makes computers & machined naval parts in-house across
     * separate companies, ships them to the shipyard, buys remaining unmakeable parts, and saves real cost.
     */
    private void partialIntegration() {
        made.clear(); eaten.clear(); bought.clear(); known.clear(); orders = 0; trouble = "";
        var bd = BizData.get(s);
        String msErr = BizOps.create(EconData.get(s), bd, p.getUUID(), "chaincheck", "Check Machine Shop", 1, Bank.day(s));
        String mshop = msErr == null ? "b:" + BizOps.lastOpenedId : "";
        try {
            if (!r.check("partial integration: machine shop company opened", msErr == null && !mshop.isEmpty(), msErr)) return;
            // Machine shop makes hull blocks & armor panels; Electronics makes computers & circuit boards; Yard makes radars; NO Chip Fab!
            claim(0, mshop, "Check Machine Shop"); furnish(0, 12, "naval_hull_block", "naval_armor_panel");
            claim(48, shop, "Check Electronics"); furnish(48, 14, SHOP);
            claim(96, "", "Check Yard"); furnish(96, 8, YARD);
            YardChain.dockForCheck(DOCK, o.offset(120, 0, 20));
            ContractBoard.Contract c = contract("indcomplex:" + SHIP, 1, 13_500_000, true);
            DockData.State st = new DockData.State(); st.built = true; st.owner = p.getUUID().toString(); st.ship = SHIP; st.deal = c.id;
            DockData.get(lv).docks.put(DOCK, st);
            set(me(), 12_000_000); set(shop, 200_000); set(mshop, 200_000);
            long before = money() + cash(mshop);
            CompoundTag view = ChainNet.state(p, c.id, "", true);
            r.check("partial integration: plans before spending", money() + cash(mshop) == before && view.getLong("todo") > 0, view.getLong("todo"));
            CompoundTag go = new CompoundTag(); go.putInt("cid", c.id); go.putLong("limit", view.getLong("limit") + 4_000_000);
            r.check("partial integration: started", ChainNet.press(p, "start", go).ok());
            long spent = 0;
            for (int i = 0; i < 100 && ChainData.get(s).plans.containsKey(c.id); i++) {
                Plan plan = ChainData.get(s).plans.get(c.id);
                for (Line l : plan.lines.values()) l.retry = 0;
                ChainRun.round(p, plan);
                spent = plan.spent;
                watch(plan);
                work(plan);
                for (Load l : plan.loads) l.arrive = Math.min(l.arrive, Bank.now(s));
                if (st.stage < ShipTypes.STAGES && ShipTypes.get(SHIP).stages().get(st.stage).need().entrySet().stream().allMatch(e -> st.delivered.getOrDefault(e.getKey(), 0) >= e.getValue())) {
                    st.delivered.forEach((k, n) -> eaten.merge(k, n, Integer::sum));
                    st.stage++; st.delivered.clear();
                    if (st.stage == ShipTypes.STAGES) c.state = ContractBoard.S_DONE;
                }
            }
            long allDockCost = 0;
            for (var stg : ShipTypes.get(SHIP).stages()) for (var e : stg.need().entrySet()) allDockCost += YardChain.price(s, c, e.getKey()) * e.getValue();
            r.check("partial integration: ship got all parts and chain closed", st.stage == ShipTypes.STAGES && !ChainData.get(s).plans.containsKey(c.id), "stage " + st.stage + " " + state(c));
            r.check("partial integration: computers made at Electronics without Chip Fab", made.getOrDefault("indcomplex:combat_computer", 0) == 6, made.get("indcomplex:combat_computer"));
            r.check("partial integration: chips bought automatically (no Chip Fab)", bought.getOrDefault("indcomplex:processor_chip", 0) >= 288 && !made.containsKey("indcomplex:processor_chip"), bought.get("indcomplex:processor_chip"));
            r.check("partial integration: hull blocks & armor made at Machine Shop", made.getOrDefault("indcomplex:naval_hull_block", 0) > 0 && made.getOrDefault("indcomplex:naval_armor_panel", 0) > 0, made);
            r.check("partial integration: radars made at Yard, unmakeable parts bought", made.getOrDefault("indcomplex:naval_radar_face", 0) == 3 && bought.getOrDefault("indcomplex:naval_gas_turbine", 0) > 0, made.get("indcomplex:naval_radar_face") + " / " + bought.get("indcomplex:naval_gas_turbine"));
            r.check("partial integration: supplier companies do not lose money", cash(shop) >= 200_000 && cash(mshop) >= 200_000, cash(shop) + " / " + cash(mshop));
            r.check("partial integration: saves money vs buying everything at dock", spent > 0 && spent < allDockCost, "spent=" + spent + " allDock=" + allDockCost);
            r.check("partial integration: every order found its parts", trouble.isEmpty(), trouble);
            Map<String, Integer> there = goods(st);
            String wrong = "";
            Set<String> ids = new java.util.TreeSet<>(made.keySet()); ids.addAll(bought.keySet());
            for (String i : ids) { int in = made.getOrDefault(i, 0) + bought.getOrDefault(i, 0), out = eaten.getOrDefault(i, 0) + there.getOrDefault(i, 0); if (in != out) wrong += i + " in " + in + " out " + out + "; "; }
            r.check("partial integration: no piece lost or doubled", wrong.isEmpty(), wrong);
            r.check("partial integration: no dollar lost or doubled", before - (money() + cash(mshop)) == spent, (before - (money() + cash(mshop))) + " gone, " + spent + " spent");
            net.indcomplex.IndComplex.LOG.info("[chain] partial integration: {} orders, spent {} vs all-dock {}, saved {}", orders, spent, allDockCost, allDockCost - spent);
        } finally {
            clear();
            if (!mshop.isEmpty()) bd.biz.remove(mshop.substring(2));
        }
    }

    private ContractBoard.Contract contract(String item, int qty, long pay, boolean launch) {
        ContractBoard b = ContractBoard.get(s);
        ContractBoard.Contract c = new ContractBoard.Contract();
        c.id = b.nextId++; c.kind = ContractBoard.BID; c.tier = 1; c.qty = qty; c.issuer = launch ? "navy_valemont" : "ironclad_security"; c.item = item;
        c.budget = c.winBid = pay; c.state = ContractBoard.S_AWARDED; c.launchOnly = launch; c.winner = p.getUUID(); c.winnerName = "chaincheck";
        c.closeAt = Bank.now(s); c.deliverBy = c.closeAt + 40L * ContractBoard.DAY;
        b.contracts.add(c); ManageData.get(s).contracts.put(c.id, me());
        return c;
    }
    private String state(ContractBoard.Contract c) {
        StringBuilder b = new StringBuilder();
        for (var t : ChainNet.state(p, c.id, "", true).getList("rows", 10)) { CompoundTag x = (CompoundTag) t; if (x.getInt("have") < x.getInt("need")) b.append(x.getString("item").replace("indcomplex:", "")).append(' ').append(x.getInt("have")).append('/').append(x.getInt("need")).append(' ').append(x.getString("state")).append(" | "); }
        return b.length() > 900 ? b.substring(0, 900) : b.toString();
    }
    private void watch(Plan plan) { for (Load l : plan.loads) if (known.add(l) && l.bought) bought.merge(l.item, l.count(), Integer::sum); }

    /** The stand-in for the machines: the parts of each open order leave the maker's chests, the product lies in the crate. */
    private void work(Plan plan) {
        for (Line l : plan.lines.values()) {
            Order x = l.order < 0 ? null : OrderManager.get(s).order(l.order);
            if (x == null || x.state.over()) continue;
            Container box = (Container) lv.getBlockEntity(BlockPos.of(l.crate));
            int room = 0;
            for (int s = 0; s < box.getContainerSize(); s++) if (box.getItem(s).isEmpty()) room += Prices.item(l.item).getDefaultMaxStackSize();
            if (room < x.qty) continue;   // as real workers: the crate is full, the order waits
            orders++;
            Claim c = claims.stream().filter(k -> l.maker.equals("c:DEED:" + k.id)).findFirst().orElse(null);
            Job j = OrderManager.jobs(Prices.item(l.item)).get(0);
            for (Job.Input i : j.inputs()) {
                Item it = i.ingredient().getItems()[0].getItem();
                String id = Prices.idOf(it);
                if (!plan.lines.containsKey(key(plan, l) + ">" + id)) continue;   // plain material: not the chain's own goods
                int left = i.count() * l.inputs;
                for (BlockPos b : placed) if (c != null && c.contains(b.getX(), b.getZ()) && !(lv.getBlockEntity(b) instanceof ShipCrateBE) && lv.getBlockEntity(b) instanceof Container k)
                    for (int s = 0; s < k.getContainerSize() && left > 0; s++) if (k.getItem(s).is(it)) left -= k.removeItem(s, left).getCount();
                eaten.merge(id, i.count() * l.inputs - left, Integer::sum);
                if (left > 0) trouble += l.item + " lacked " + left + " " + id + "; ";
            }
            int n = x.qty;
            Container k = box;
            for (int s = 0; s < k.getContainerSize() && n > 0; s++) if (k.getItem(s).isEmpty()) { ItemStack y = new ItemStack(Prices.item(l.item)); y.setCount(Math.min(n, y.getMaxStackSize())); n -= y.getCount(); k.setItem(s, y); }
            if (n > 0) trouble += "no room in the crate for " + n + " " + l.item + "; ";
            made.merge(l.item, x.qty - n, Integer::sum);
            x.state = Order.State.DONE;
        }
    }
    private static String key(Plan plan, Line l) { for (var e : plan.lines.entrySet()) if (e.getValue() == l) return e.getKey(); return ""; }

    private Map<String, Integer> goods(DockData.State st) {
        Map<String, Integer> m = new HashMap<>();
        for (BlockPos b : placed) if (lv.getBlockEntity(b) instanceof Container k) for (int s = 0; s < k.getContainerSize(); s++) if (!k.getItem(s).isEmpty()) m.merge(Prices.idOf(k.getItem(s).getItem()), k.getItem(s).getCount(), Integer::sum);
        st.delivered.forEach((i, n) -> m.merge(i, n, Integer::sum));
        st.back.values().forEach(x -> x.forEach((i, n) -> m.merge(i, n, Integer::sum)));
        for (Plan x : ChainData.get(s).plans.values()) for (Load l : x.loads) m.merge(l.item, l.count(), Integer::sum);
        return m;
    }

    // ------------------------------------------------------------------ the page's buttons
    private void page() {
        try {
            claim(96, "", "Check Yard"); furnish(96, 4, YARD);
            ContractBoard.Contract c = contract("indcomplex:" + SHIP, 1, 13_500_000, true);
            CompoundTag t = ChainNet.state(p, c.id, "", true), a = new CompoundTag();
            long one = t.getLong("todo");
            a.putInt("cid", c.id); a.putString("item", "indcomplex:naval_radar_face"); a.putString("to", "buy");
            r.check("Buy instead of Make changes what he keeps", ChainNet.press(p, "mode", a).ok() && ChainNet.state(p, c.id, "", true).getLong("todo") != one, one + " -> " + ChainNet.state(p, c.id, "", true).getLong("todo"));
            a.putLong("to", 5); r.check("a silly limit is refused", !ChainNet.press(p, "limit", a).ok());
            c.winner = UUID.randomUUID();
            r.check("another player's contract: every button is refused", !ChainNet.press(p, "start", a).ok() && !ChainNet.press(p, "mode", a).ok() && ChainNet.button(p, c).isEmpty());
            c.winner = p.getUUID();
            // a limit that is too small: nothing is spent, the line says so
            YardChain.dockForCheck(DOCK, o.offset(120, 0, 20));
            DockData.State st = new DockData.State(); st.built = true; st.owner = p.getUUID().toString(); st.ship = SHIP; st.deal = c.id;
            DockData.get(lv).docks.put(DOCK, st);
            a.putLong("to", 1_000); ChainNet.press(p, "limit", a);
            long had = money(); ChainNet.press(p, "start", a);
            ChainRun.round(p, ChainData.get(s).plans.get(c.id));
            CompoundTag v = ChainNet.state(p, c.id, "", true);
            r.check("limit too small: nothing is spent and the line offers to raise it", money() == had && v.getList("rows", 10).stream().anyMatch(x -> ((CompoundTag) x).getString("fix").equals("limit")), v.getInt("stuck") + " stuck");
            // switching to buy clears ready count so a stuck/over-water line unblocks cleanly
            Plan pl = ChainData.get(s).plans.get(c.id);
            Line rl = pl.lines.get("indcomplex:naval_radar_face");
            if (rl != null) rl.ready = 2;
            a.putString("item", "indcomplex:naval_radar_face"); a.putString("to", "buy");
            ChainNet.press(p, "mode", a);
            r.check("Buy instead of Make clears waiting finished pieces", rl == null || rl.ready == 0, rl == null ? -1 : rl.ready);
            var bd = BizData.get(s);
            String friendBiz = "chain_friend_biz";
            var fb = new BizData.Biz(); fb.id = friendBiz; fb.name = "Friend Radar Co"; fb.balance = fb.startTotal = 100_000;
            UUID friend = UUID.nameUUIDFromBytes("chainfriend".getBytes());
            fb.members.put(friend, BizData.OWNER); fb.members.put(p.getUUID(), BizData.PARTNER);
            bd.biz.put(friendBiz, fb);
            Claim fc = claim(0, "b:" + friendBiz, "Friend Radar"); fc.owner = friend;
            furnish(0, 2, "combat_computer");
            try {
                ChainRun probe = new ChainRun(p, pl, false);
                r.check("a friend's company is never pulled into his supply chain", probe.sites.values().stream().noneMatch(site -> site.account.equals("b:" + friendBiz)), probe.sites.size());
            } finally { bd.biz.remove(friendBiz); }
        } finally { clear(); }
    }

    // ------------------------------------------------------------------ for real: no ship, one machine, one machinist
    private ContractBoard.Contract keys;
    private long had;
    private final Map<String, Integer> seen = new java.util.TreeMap<>();
    private void real() {
        for (int x = 0; x < 48; x++) for (int z = 0; z < 41; z++) lv.setBlock(o.offset(48 + x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
        claim(48, "", "Check Electronics");
        BlockPos at = o.offset(60, 0, 20);
        DevCommands.place(lv, at, Direction.SOUTH, MachineType.ASSEMBLY_BAY);
        ProductionMachineBlockEntity be = (ProductionMachineBlockEntity) lv.getBlockEntity(at);
        ShopRegistry.touchNow(be); machines.add(at);
        List<BlockPos> side = new ArrayList<>();   // chests and crate touch the machine, as the machinist's own help text says
        var cells = net.indcomplex.machine.Multiblock.cells(at, be.facing(), be.machineType());
        for (BlockPos q : cells) if (q.getY() == at.getY()) for (Direction d : new Direction[]{Direction.WEST, Direction.EAST}) { BlockPos b = q.relative(d); if (!cells.contains(b) && !side.contains(b)) side.add(b); }
        for (int i = 0; i < 6; i++) { BlockPos b = side.get(i); lv.setBlock(b, i == 0 ? Ship.CRATE.get().defaultBlockState() : Blocks.CHEST.defaultBlockState(), 3); if (lv.getBlockEntity(b) instanceof ShipCrateBE k) k.owner = p.getUUID(); placed.add(b); }
        p.moveTo(at.getX(), at.getY(), at.getZ() - 4);
        set(me(), 500_000);
        String said = net.indcomplex.shop.ShopServer.hire(p, "machinist", ShopRegistry.get(s).recs.get("minecraft:overworld|" + at.asLong()));
        step(20, () -> {
            r.check("real: a machinist works at the machine", OrderManager.get(s).hasHands(p.getUUID()), said);
            keys = contract("indcomplex:network_key", 4, 60_000, false);
            had = money();
            CompoundTag go = new CompoundTag(); go.putInt("cid", keys.id); go.putLong("limit", 40_000);
            r.check("real: the chain of a contract that is no ship starts", ChainNet.press(p, "start", go).ok(), state(keys));
            s.tickRateManager().requestGameToSprint(60_000);
            real(0);
        });
    }
    private void real(int ticks) {
        Plan plan = ChainData.get(s).plans.get(keys.id);
        if (ticks % 100 == 0 && plan != null) ChainRun.round(p, plan);
        Order x = OrderManager.get(s).orders(p.getUUID()).stream().filter(q -> q.contractId == keys.id).findFirst().orElse(null);
        for (Order q : OrderManager.get(s).orders(p.getUUID())) seen.merge(q.item.substring(11) + " " + q.state, 1, Integer::sum);
        boolean done = keys.state == ContractBoard.S_DONE || x != null && (x.state == Order.State.LOADING && x.note.startsWith("Ready in the crate") || x.state == Order.State.SHIPPING || x.state == Order.State.DONE);
        if (ticks == 8_000 || ticks == 16_000) net.indcomplex.IndComplex.LOG.info("[chain] real at {}: {}", ticks, problem());
        if (done || ticks >= 40_000) {
            s.tickRateManager().stopSprinting();
            r.check("real: 4 network keys made from own circuit boards and bought housings, ready to ship in the crate", done, (x == null ? "no order" : x.state + " " + x.note) + " | " + state(keys) + problem());
            r.check("real: boards came from an order of the chain", seen.keySet().stream().anyMatch(k -> k.startsWith("circuit_board DONE")), seen);
            if (plan != null) net.indcomplex.IndComplex.LOG.info("[chain] real: {} ticks, spent {}, money {} -> {}, {}", ticks, plan.spent, had, money(), seen.keySet());
            end();
            return;
        }
        step(20, () -> real(ticks + 20));
    }

    private String problem() {
        StringBuilder b = new StringBuilder();
        for (Order q : OrderManager.get(s).orders(p.getUUID())) if (!q.state.over()) b.append(q.item.substring(11)).append(' ').append(q.qty).append(' ').append(q.state).append(' ').append(q.note).append("; ");
        for (BlockPos m : machines) if (lv.getBlockEntity(m) instanceof ProductionMachineBlockEntity be) b.append("machine: ").append(ShopRegistry.problem(be)).append(" job ").append(be.jobId()).append(" running ").append(be.inProcess());
        for (var n : lv.getEntitiesOfClass(net.indcomplex.world.IndustrialNpc.class, new net.minecraft.world.phys.AABB(o).inflate(160, 20, 60))) b.append("; ").append(n.role()).append(" at ").append(n.blockPosition().subtract(o)).append(" holds ").append(n.getMainHandItem()).append(" takes ").append(n.takesOrders());
        for (BlockPos q : placed) if (lv.getBlockEntity(q) instanceof Container k) for (int s = 0; s < k.getContainerSize(); s++) if (!k.getItem(s).isEmpty()) b.append("; ").append(k.getItem(s));
        return b.toString();
    }

    private void end() {
        for (String m : new java.util.LinkedHashSet<>(memo)) net.indcomplex.IndComplex.LOG.info("[chain] said: {}", m);
        ChainRun.noCrewNeeded = false; OrderManager.handsForCheck = null;
        s.tickRateManager().stopSprinting();
        clear();
        for (var n : lv.getEntitiesOfClass(net.indcomplex.world.IndustrialNpc.class, new net.minecraft.world.phys.AABB(o).inflate(160, 20, 60))) if (p.getUUID().equals(n.owner())) n.discard();
        for (int x = 0; x < 48; x++) for (int z = 0; z < 41; z++) lv.setBlock(o.offset(48 + x, -1, z), Blocks.AIR.defaultBlockState(), 2);
        var bd = BizData.get(s);
        for (String b : new String[]{fab, shop}) if (!b.isEmpty()) bd.biz.remove(b.substring(2));
        bd.memberOf.remove(p.getUUID()); bd.setDirty();
        set(me(), 0); EconData.get(s).rep.remove(p.getUUID());
        chunks(false);
        r.done();
    }
}
