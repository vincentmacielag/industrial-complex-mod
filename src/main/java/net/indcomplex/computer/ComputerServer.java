/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.computer;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.orders.Settings;
import net.indcomplex.orders.Task;
import net.indcomplex.ship.Method;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.ship.ShipData;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.storage.ExportDockBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class ComputerServer {
    private ComputerServer() {}

    public static final int MAX_QTY = 999;
    /** Never orderable by robots. */
    private static final Set<String> NEVER = Set.of("manpads_missile", "manpads");
    private static final List<String> METHODS = List.of("", "drone", "truck", "train", "heli", "ship");

    /** True when the item can be put in as a new order (also used by the screen to build its list). */
    public static boolean orderable(String id) {
        int i = id.indexOf(':');
        if (NEVER.contains(id.substring(i + 1))) return false;
        for (Job j : Jobs.all()) if (BuiltInRegistries.ITEM.getKey(j.output().get()).toString().equals(id)) return true;
        return false;
    }

    static void open(ServerPlayer sp, BlockPos pos) {
        if (!sp.connection.hasChannel(ComputerNet.Snap.TYPE)) return;
        ShopComputerBE be = use(sp, pos);
        if (be == null) { sp.displayClientMessage(Component.literal("This computer belongs to someone else."), true); return; }
        send(sp, be, "", true);
    }

    public static boolean at(ServerPlayer sp, BlockPos pos) { return use(sp, pos) != null; }

    /** The computer at pos, if this player stands at it and may use it. */
    private static ShopComputerBE use(ServerPlayer sp, BlockPos pos) {
        ServerLevel lv = sp.serverLevel();
        if (sp.isSpectator() || !sp.isAlive() || sp.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) > 8 * 8) return null;
        if (!net.indcomplex.core.ChunkGate.has(lv, pos) || !(lv.getBlockEntity(pos) instanceof ShopComputerBE be)) return null;
        if (be.owner == null) { be.owner = sp.getUUID(); be.setChanged(); }
        return sp.hasPermissions(2) || Computers.mayUse(lv, pos, sp.getUUID(), be.owner) ? be : null;
    }

    static void handle(ServerPlayer sp, BlockPos pos, String action, CompoundTag d) {
        if (action.equals("make")) {   // the button on a quick job in the Econ app: the player's own order, no computer needed
            sp.displayClientMessage(Component.literal(make(sp, d.getInt("cid"))), false);
            return;
        }
        ShopComputerBE be = use(sp, pos);
        if (be == null) return;
        String msg = act(sp, be, action, d);
        send(sp, be, msg, false);
    }

    private static String make(ServerPlayer sp, int cid) {
        ContractBoard.Contract c = ContractBoard.get(sp.server).find(cid);
        if (c == null || c.kind != ContractBoard.QUICK || c.state != ContractBoard.S_BIDDING) return "That quick job is gone.";
        OrderManager om = OrderManager.get(sp.server);
        for (Order o : om.orders(sp.getUUID())) if (o.contractId == cid && !o.state.over()) return "Your robots already have this job.";
        if (!orderable(c.item)) return "Robots can't make that.";
        Order o = om.create(sp.getUUID(), Order.QUICK, cid, c.item, c.qty);
        return o == null ? "Robots can't take this job (you need a robot for it)." : "Order " + o.id + " added: your robots will make it.";
    }

    private static Order mine(ServerPlayer sp, ShopComputerBE be, int id) {
        Order o = OrderManager.get(sp.server).order(id);
        return o != null && (o.owner.equals(be.owner) || o.owner.equals(sp.getUUID())) ? o : null;
    }

    private static String act(ServerPlayer sp, ShopComputerBE be, String action, CompoundTag d) {
        OrderManager om = OrderManager.get(sp.server);
        ServerLevel lv = sp.serverLevel();
        switch (action) {
            case "allauto" -> { return net.indcomplex.shop.AutoAssign.all(sp, "allauto"); }   // robotsany
            case "farauto" -> { return net.indcomplex.shop.ShopServer.farRobot(sp, d.getString("robot"), "auto"); }   // robotsany
            case "create" -> {
                String item = d.getString("item");
                int qty = d.getInt("qty");
                if (qty < 1 || qty > MAX_QTY || !orderable(item)) return "That can't be ordered.";
                Order o = om.create(be.owner, Order.MANUAL, -1, item, qty);
                return o == null ? "Not possible: you need a robot, and it must be a part your machines can make." : "Order " + o.id + " added.";
            }
            case "pause" -> { Order o = mine(sp, be, d.getInt("id")); if (o != null) { boolean next = !o.paused; if (!next && o.contractId >= 0) net.indcomplex.chain.ChainRun.releaseContract(sp.server, o.contractId); om.setPaused(o.id, next); } }
            case "cancel" -> { Order o = mine(sp, be, d.getInt("id")); if (o != null) { om.cancel(o.id); return "Order " + o.id + " cancelled."; } }
            case "ship" -> { Order o = mine(sp, be, d.getInt("id")); if (o != null) om.setShip(o.id, picked(d, o.shipMethod)); }
            case "set" -> {
                Settings s = om.settings(be.owner);
                switch (d.getString("what")) {
                    case "ship" -> s.shipMethod = picked(d, s.shipMethod);
                    case "buy" -> s.buyMissing = !s.buyMissing;
                    case "pause" -> s.pauseAll = !s.pauseAll;
                    default -> { return ""; }
                }
                om.setSettings(be.owner, s);
            }
            case "use" -> {   // which crate or dock: a found one, or none = pick by itself
                Settings s = om.settings(be.owner);
                boolean dock = d.getBoolean("dock");
                BlockPos want = d.contains("at") ? BlockPos.of(d.getLong("at")) : null;
                List<? extends BlockEntity> here = dock ? found(lv, be, ExportDockBE.class) : found(lv, be, ShipCrateBE.class);
                if (want != null && here.stream().noneMatch(x -> x.getBlockPos().equals(want)))
                    return "That is not on this property.";
                if (dock) s.dock = want; else s.crate = want;
                om.setSettings(be.owner, s);
            }
            case "link", "anywhere", "orders" -> {
                Entity e = lv.getEntity(d.getInt("id"));
                if (!(e instanceof AutomatonEntity a) || !a.mayControl(sp) || !Computers.sameProperty(lv, be.getBlockPos(), a.blockPosition()))
                    return "That robot isn't here or isn't yours.";
                if (action.equals("anywhere")) { relink(a, List.of()); return a.label() + " helps wherever it is needed."; }
                if (action.equals("orders")) {   // 7 = works on orders, 8 = keeps its chosen part running
                    a.applyAction(om.worksOnOrders(a.getUUID()) ? 8 : 7);
                    return "";
                }
                return toggle(sp, a, BlockPos.of(d.getLong("at")));
            }
            default -> { }
        }
        return "";
    }

    /** Add or take away one machine of a robot (1 to 3, an AGV 1). Also used by the Shop floor app. */
    public static String toggle(ServerPlayer sp, AutomatonEntity a, BlockPos at) {
        if (a.machines.contains(at)) {
            List<BlockPos> keep = new ArrayList<>(a.machines);
            keep.remove(at);
            relink(a, keep);
            return a.label() + ": machine removed.";
        }
        ShopRegistry reg = ShopRegistry.get(sp.server);
        ShopRegistry.Rec r = reg.recs.get(a.level().dimension().location() + "|" + at.asLong());
        if (r == null || !ShopRegistry.mayUse(sp.server, sp, r) || !net.indcomplex.core.ChunkGate.has((ServerLevel) a.level(), at)) return "That machine isn't yours.";
        return a.configure(sp, at, false).getString();
    }

    /** The robot's machine list replaced; its chests and dock stay. */
    private static void relink(AutomatonEntity a, List<BlockPos> machines) {
        BlockPos from = a.posA, to = a.posB;
        a.clearLinks();
        a.posA = from;
        a.posB = to;
        a.machines.addAll(machines);
    }

    private static String picked(CompoundTag d, String method) {
        if (d.contains("to") && METHODS.contains(d.getString("to"))) return d.getString("to");
        return METHODS.get((METHODS.indexOf(method) + 1) % METHODS.size());
    }

    private static <T extends BlockEntity> List<T> found(ServerLevel lv, ShopComputerBE be, Class<T> type) {
        return Computers.blockEntities(lv, be.getBlockPos(), type);
    }

    // ------------------------------------------------------------------ what the screen shows
    private static void send(ServerPlayer sp, ShopComputerBE be, String msg, boolean open) {
        CompoundTag t = snapshot(sp, be);
        t.putString("msg", msg);
        t.putBoolean("open", open);
        PacketDistributor.sendToPlayer(sp, new ComputerNet.Snap(be.getBlockPos(), t));
    }

    private static CompoundTag snapshot(ServerPlayer sp, ShopComputerBE be) {
        ServerLevel lv = sp.serverLevel();
        BlockPos here = be.getBlockPos();
        OrderManager om = OrderManager.get(sp.server);
        CompoundTag t = new CompoundTag();

        // machines on the property
        ShopRegistry reg = ShopRegistry.get(sp.server);
        String dim = lv.dimension().location().toString();
        ListTag ml = new ListTag();
        for (ShopRegistry.Rec r : reg.mine(sp.server, sp)) {
            if (ml.size() >= 64 || !r.dim.equals(dim) || !Computers.sameProperty(lv, here, r.pos)) continue;
            CompoundTag m = new CompoundTag();
            m.putLong("at", r.pos.asLong());
            m.putString("name", r.snap.getString("type"));
            m.putString("job", r.snap.getString("job"));
            ml.add(m);
        }
        t.put("machines", ml);

        // robots on the property
        int[] a = Computers.area(lv, here);
        List<AutomatonEntity> bots = lv.getEntitiesOfClass(AutomatonEntity.class,
                new AABB(a[0], here.getY() - 24, a[1], a[2] + 1, here.getY() + 48, a[3] + 1), x -> x.owner != null && x.mayControl(sp));
        ListTag rl = new ListTag();
        for (AutomatonEntity b : bots) {
            if (rl.size() >= 32) break;
            CompoundTag r = new CompoundTag();
            r.putInt("id", b.getId());
            r.putString("name", b.label());
            r.putString("status", b.statusText());
            r.putInt("max", b.maxMachines());
            r.putBoolean("orders", om.worksOnOrders(b.getUUID()));
            r.putLongArray("machines", b.machines.stream().mapToLong(BlockPos::asLong).toArray());
            rl.add(r);
        }
        for (var f : net.indcomplex.orders.RobotList.far(sp.server, r -> r.owner.equals(sp.getUUID()))) {
            if (rl.size() >= 64) break;
            CompoundTag r = new CompoundTag();
            r.putString("far", f.id.toString());
            r.putString("name", f.name);
            r.putString("status", f.farText(sp.server.overworld().getGameTime()));
            r.putBoolean("auto", f.auto || f.pending.equals("auto"));
            r.putInt("max", f.max);
            rl.add(r);
        }
        t.put("robots", rl);

        // orders: the computer owner's and the player's own
        Set<UUID> owners = new LinkedHashSet<>();
        owners.add(be.owner);
        owners.add(sp.getUUID());
        ListTag ol = new ListTag();
        for (UUID who : owners) {
            List<Task> tasks = om.tasks(who);
            for (Order o : om.orders(who)) {
                if (ol.size() >= 40) break;
                CompoundTag c = new CompoundTag();
                c.putInt("id", o.id);
                c.putInt("kind", o.kind);
                c.putString("item", o.item);
                c.putInt("qty", o.qty);
                c.putString("state", o.state.name());
                c.putString("note", o.note);
                c.putString("ship", o.shipMethod);
                c.putBoolean("paused", o.paused);
                c.putInt("left", o.deadline <= 0 ? -1 : (int) Math.max(0, (o.deadline - net.indcomplex.economy.Bank.now(sp.server)) / 20));
                ListTag steps = new ListTag();
                for (AutomatonEntity b : bots) {   // who is on which step
                    Task k = om.taskOf(b.getUUID());
                    if (k != null && k.order() == o.id && steps.size() < 8) steps.add(step(reg, dim, b.label(), k));
                }
                for (Task k : tasks) if (k.order() == o.id && steps.size() < 8) steps.add(step(reg, dim, "Next", k));
                c.put("steps", steps);
                ol.add(c);
            }
        }
        t.put("orders", ol);

        Settings s = om.settings(be.owner);
        t.putString("ship", s.shipMethod);
        t.putBoolean("buy", s.buyMissing);
        t.putBoolean("pause", s.pauseAll);
        t.putBoolean("noauto", om.noneOnAuto(sp.getUUID()) && om.orders(sp.getUUID()).stream().anyMatch(o -> !o.state.over()));   // robotsany
        t.put("crates", places(found(lv, be, ShipCrateBE.class), s.crate, sp));
        t.put("docks", places(found(lv, be, ExportDockBE.class), s.dock, sp));

        ListTag bl = new ListTag();
        ShipData ship = ShipData.get(sp.server);
        for (int i = ship.list.size() - 1; i >= 0 && bl.size() < 12; i--) {
            ShipData.Shipment sh = ship.list.get(i);
            if (sh.kind != 1 || !owners.contains(sh.owner)) continue;
            Method m = Method.of(sh.method);
            CompoundTag c = new CompoundTag();
            c.putString("title", sh.title);
            c.putString("how", (m == null ? sh.method : m.label) + (sh.insured ? "" : " (uninsured)"));
            c.putString("state", sh.stage == ShipData.HELD ? "waiting" : sh.stage == ShipData.TRANSIT ? "on the way" : sh.stage == ShipData.CARRY ? "carried by hand" : "arrived");
            bl.add(c);
        }
        t.put("bookings", bl);
        return t;
    }

    private static CompoundTag step(ShopRegistry reg, String dim, String who, Task k) {
        CompoundTag s = new CompoundTag();
        ShopRegistry.Rec r = reg.recs.get(dim + "|" + k.machine().asLong());
        s.putString("text", who + ": " + k.output().getCount() * k.sets() + "x " + k.output().getHoverName().getString() + " on the " + (r == null ? "machine" : r.snap.getString("type")));
        return s;
    }

    private static ListTag places(List<? extends BlockEntity> list, BlockPos chosen, ServerPlayer sp) {
        ListTag out = new ListTag();
        for (BlockEntity x : list) {
            if (out.size() >= 24) break;
            if (x instanceof ShipCrateBE c && !c.mayUse(sp)) continue;
            CompoundTag t = new CompoundTag();
            t.putLong("at", x.getBlockPos().asLong());
            t.putBoolean("used", x.getBlockPos().equals(chosen));
            out.add(t);
        }
        return out;
    }
}
