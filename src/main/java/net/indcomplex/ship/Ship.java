/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.ship;

import net.indcomplex.automation.Delivery;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.*;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;
import com.mojang.brigadier.arguments.IntegerArgumentType;

public final class Ship {
    private Ship() {}

    // ---- content
    public static final DeferredBlock<ShipCrateBlock> CRATE = Reg.BLOCKS.register("ship_crate", () -> new ShipCrateBlock(BlockBehaviour.Properties.of()
            .strength(2.0f, 6.0f).noOcclusion().sound(SoundType.WOOD)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ShipCrateBE>> CRATE_BE = Reg.BLOCK_ENTITIES.register("ship_crate",
            () -> BlockEntityType.Builder.of(ShipCrateBE::new, CRATE.get()).build(null));
    public static final DeferredItem<Item> CRATE_ITEM = Reg.item("ship_crate", p -> new BlockItem(CRATE.get(), p), Reg.Tab.ECONOMY);
    public static final DeferredItem<Item> HELIPAD_KIT = Reg.item("helipad_kit", p -> new HelipadKitItem(p.stacksTo(4)), Reg.Tab.ECONOMY);

    public static final DeferredItem<Item> PARCEL = Reg.item("shipping_parcel", p -> new ParcelItem(p.stacksTo(1)), Reg.Tab.ECONOMY);

    public static final long HELIPAD_PRICE = 12000;
    /** dev: 1 = real time, 20 = 20 times faster */
    static int speedUp = 1;
    private static final Random RNG = new Random();
    private static final Set<Integer> TOLD = new HashSet<>();

    public static void init(IEventBus modBus) {
        modBus.addListener(ShipNet::register);
        modBus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent e) ->
                e.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, CRATE_BE.get(), (be, side) -> new net.neoforged.neoforge.items.wrapper.InvWrapper(be)));
        NeoForge.EVENT_BUS.addListener(Ship::onTick);
        NeoForge.EVENT_BUS.addListener(Ship::onLogin);
        NeoForge.EVENT_BUS.addListener(Ship::commands);
        net.indcomplex.core.Checks.add("airfreight", AirCheck::run);
        net.indcomplex.core.Checks.add("sendall", SendAllCheck::run);
        NeoForge.EVENT_BUS.addListener(Scenes::onJoin);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> Scenes.stopAll());
        Travel.init(modBus);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { TOLD.clear(); Scenes.clear(); });
        Hooks.Deliver prev = Hooks.deliver;
        Hooks.deliver = (p, stacks, from) -> {
            if (isBig(stacks)) bigOrder(p, stacks, from); else prev.deliver(p, stacks, from);
        };
    }

    // ------------------------------------------------------------------ big purchases
    static boolean isBig(List<ItemStack> stacks) {
        int n = 0; for (ItemStack s : stacks) n += s.getCount();
        return stacks.size() >= 4 || n >= 256;
    }

    static void giveNow(ServerPlayer p, List<ItemStack> stacks) {
        List<ItemStack> rest = new ArrayList<>();
        for (ItemStack s : stacks) { ItemStack c = s.copy(); p.getInventory().add(c); if (!c.isEmpty()) rest.add(c); }   // add() leaves what did not fit in c
        if (rest.isEmpty()) return;
        // inventory full: the rest goes into a labelled crate beside the player, never onto the floor (items on the floor despawn)
        BlockPos spot = DropSpots.place(p.serverLevel(), p.blockPosition(), rest, p.getUUID(), p.getGameProfile().getName());
        int n = 0; for (ItemStack r : rest) n += r.getCount();
        net.indcomplex.IndComplex.LOG.info("[ship] inventory full: {} items went into a crate at {}", n, spot.toShortString());
        p.sendSystemMessage(Component.literal("[Shipping] Your inventory is full: " + n + " items are in a crate at " + spot.getX() + ", " + spot.getY() + ", " + spot.getZ() + ".").withStyle(ChatFormatting.YELLOW));
    }

    static long valueOf(List<ItemStack> stacks) {
        long v = 0;
        for (ItemStack s : stacks) v += Prices.base(Prices.idOf(s.getItem())) * (long) s.getCount();
        return v;
    }

    static void bigOrder(ServerPlayer p, List<ItemStack> stacks, String from) {
        ShipData d = ShipData.get(p.server);
        ShipData.Shipment s = new ShipData.Shipment();
        s.id = d.nextId++; s.stage = ShipData.HELD; s.kind = 0; s.owner = p.getUUID(); s.ownerName = p.getGameProfile().getName();
        s.from = from == null ? "the supplier" : from;
        for (ItemStack st : stacks) s.items.add(st.copy());
        s.created = Bank.now(p.server); s.value = valueOf(stacks);
        Reach.Place mk = Reach.market(p.serverLevel(), p.blockPosition());
        s.origin = mk.pos().asLong(); s.originName = mk.name(); s.dist = (int) Reach.dist(mk.pos(), p.blockPosition());
        s.title = "Order from " + s.from + ": " + s.count() + " items";
        d.list.add(s); d.setDirty();
        String auto = d.auto.getOrDefault(p.getUUID(), "");
        if (!auto.isEmpty()) {
            String err = bookPurchase(p, s, auto);
            if (err == null) return;
            p.sendSystemMessage(Component.literal("[Shipping] Your default method (" + auto + ") isn't possible right now: " + err).withStyle(ChatFormatting.GOLD));
        }
        Component link = Component.literal("[Choose delivery]").withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/ship")));
        p.sendSystemMessage(Component.literal("[Shipping] Big order paid: " + s.count() + " items from " + s.from + " are waiting at the depot. Pick how they get to you: ")
                .withStyle(ChatFormatting.YELLOW).append(link).append(Component.literal(" (or Tablet > Shipping)").withStyle(ChatFormatting.GRAY)));
    }

    // ------------------------------------------------------------------ options
    public record Opt(String key, String label, long fee, int secs, double bonus, boolean ok, String why, String note) {}

    static String clip(String x, int n) { return x.length() <= n ? x : x.substring(0, n - 1) + "."; }
    static long round5(double v) { return Math.max(5, Math.round(v / 5.0) * 5L); }

    /** Where a shipment starts and ends: purchases go market -> you, contracts go your pickup spot -> the customer. */
    record Route(Reach.Place from, Reach.Place to, boolean contract, long pay) {
        int dist() { return (int) Reach.dist(from.pos(), to.pos()); }
    }
    static Route purchaseRoute(ServerPlayer p, ShipData.Shipment s) {
        BlockPos o = s.originPos();
        Reach.Place from = o == null ? Reach.market(p.serverLevel(), p.blockPosition()) : new Reach.Place(o, s.originName);
        return new Route(from, new Reach.Place(p.blockPosition(), "you"), false, 0);
    }
    static Route contractRoute(ServerPlayer p, ContractBoard.Contract c) { return contractRoute(p.serverLevel(), p.blockPosition(), c); }
    static Route contractRoute(ServerLevel lv, BlockPos at, ContractBoard.Contract c) {
        return new Route(new Reach.Place(at, "your pickup spot"), Reach.siteOf(lv, c.issuer, at), true, c.winBid > 0 ? c.winBid : c.budget);
    }

    /** All delivery options for a load (kind 0 = purchase, 1 = contract; leftTicks = time to the contract deadline). */
    static List<Opt> options(ServerPlayer p, int n, Route r, long leftTicks) { return options(p, n, r, leftTicks, p.serverLevel(), p.blockPosition()); }
    /** The same, with the goods standing at `at` (a shipping crate) instead of where the player is. */
    static List<Opt> options(ServerPlayer p, int n, Route r, long leftTicks, ServerLevel lv, BlockPos at) {
        List<Opt> out = new ArrayList<>();
        boolean contract = r.contract();
        int dist = r.dist();
        out.add(new Opt("self", "Do it yourself", 0, Math.max(30, (int) (dist / 5.0)), 0, true, "", contract ? "free: carry the crate to " + clip(r.to().name(), 30) : "free: pick it up at " + clip(r.from().name(), 28)));
        // drone: owned, free, short range, small loads
        String dw = ""; boolean dok = true;
        int ds = Delivery.padStatus(lv, p.getUUID(), at);
        BlockPos dpad = Delivery.anyPad(lv, p.getUUID(), at);
        if (n > 128) { dok = false; dw = "max 128 items per drone"; }
        else if (ds == 0) { dok = false; dw = "needs one of your drone pads within 500 blocks"; }
        else if (ds == 1) { dok = false; dw = "needs a Cargo Drone: buy or craft one, then right-click your drone pad with it"; }
        else if (ds == 2) { dok = false; dw = "your drone is busy: it is still flying"; }
        else {
            BlockPos far = contract ? r.to().pos() : r.from().pos();
            if (Reach.dist(far, dpad) > Reach.DRONE_RANGE) { dok = false; dw = "too far for a drone (max " + Reach.DRONE_RANGE + " blocks)"; }
            else if (!Reach.sameLand(lv, far, dpad)) { dok = false; dw = "a drone cannot cross the sea"; }
        }
        out.add(opt("drone", "Cargo drone", 0, 60 + dist / 12, contract, dok, dw, "free, small loads", leftTicks));
        // truck: only over land
        boolean land = Reach.sameLand(lv, r.from().pos(), r.to().pos());
        String lw = land ? "" : "the sea is in the way: use a ship or helicopter";
        out.add(opt("truck", "Truck pickup", round5(80 + 0.5 * n + 0.04 * dist), 75 + dist / 8, contract, land, lw, "insured", leftTicks));
        out.add(opt("truck_u", "Truck, uninsured", round5((80 + 0.5 * n + 0.04 * dist) * 0.6), 75 + dist / 8, contract, land, lw, "6% chance it is robbed", leftTicks));
        // train: a station at each end, same landmass
        String tw = "";
        net.indcomplex.rail.RailNet.Station near = stationNear(lv, contract ? at : r.to().pos());
        net.indcomplex.rail.RailNet.Station far = stationNear(lv, contract ? r.to().pos() : r.from().pos());
        if (near == null) tw = "needs a train station within 800 blocks of you";
        else if (far == null) tw = "no train station near " + (contract ? r.to().name() : r.from().name());
        else if (!land) tw = "trains stay on their own landmass: use a ship or helicopter";
        int trainRun = 240 + dist / 3;
        TrainLink.Ride ride = TrainLink.ride(lv, trainRun, contract ? near : far, contract ? far : near);   // r6 link: real timetable
        TrainLink.Plan tp = ride.plan(); trainRun = ride.runSecs();
        out.add(opt("train", "Train freight", round5(40 + 0.15 * n), trainRun + (int) (tp.waitTicks() / 20), contract, tw.isEmpty(), tw, tw.isEmpty() ? tp.text() : "", leftTicks));
        // helicopter: pad of yours, range
        BlockPos pad = padFor(p, at);
        String hw = ""; boolean hok = pad != null;
        if (pad == null) hw = "needs a helipad (factory, complex or Helipad Kit)";
        else if (Reach.dist(contract ? pad : r.from().pos(), contract ? r.to().pos() : pad) > Reach.HELI_RANGE) { hok = false; hw = "too far for a helicopter (max " + Reach.HELI_RANGE + " blocks)"; }
        out.add(opt("heli", "Helicopter", round5(400 + 2.0 * n + 0.25 * dist), 30 + dist / 30, contract, hok, hw, "fastest, express bonus", leftTicks));
        // cargo ship: harbour near you and a harbour at the other end
        Reach.Place h1 = contract ? Reach.contractHarbour(lv, at, Reach.HARBOUR_NEAR_CONTRACT) : Reach.harbourNear(lv, at, Reach.HARBOUR_NEAR);
        Reach.Place h2 = h1 == null ? null : contract ? Reach.contractHarbour(lv, r.to().pos(), 2500) : Reach.harbourNear(lv, r.from().pos(), 2500);
        String sw = h1 == null ? "needs a harbour within " + (contract ? Reach.HARBOUR_NEAR_CONTRACT : Reach.HARBOUR_NEAR) + " blocks of you" : h2 == null ? "no harbour near " + (contract ? r.to().name() : r.from().name()) : "";
        int hd = h1 == null || h2 == null ? dist : (int) Reach.dist(h1.pos(), h2.pos());
        out.add(opt("ship", "Cargo ship", round5(25 + 0.08 * n + 0.006 * hd), 150 + hd / 5, contract, sw.isEmpty(), sw, "cheapest overseas, slowest", leftTicks));
        // air freight: only when nothing above can do a contract in time, so there is always one way. Never more than 15% of the pay.
        if (contract && leftTicks > 0 && out.stream().noneMatch(x -> x.ok() && !x.key().equals("self"))) {
            long fee = Math.min(round5(400 + 2.0 * n + 0.25 * dist), r.pay() * 15 / 100 / 5 * 5);
            int secs = (int) Math.max(1, Math.min(60 + dist / 40, leftTicks * speedUp * 3 / 4 / 20));   // lands with a quarter of the time to spare
            out.add(1, opt("air", "Air freight", fee, secs, true, true, "", "by plane, no pad needed", leftTicks));
        }
        return out;
    }
    /** The best express bonus there is, as a share of the pay. */
    public static final double BEST_BONUS = 0.12;
    private static Opt opt(String key, String label, long fee, int secs, boolean contract, boolean ok, String why, String note, long leftTicks) {
        // express: contracts only, and only when the goods really arrive early (within half the time left). Bonus = the fee back + a share of the contract pay.
        boolean early = contract && secs * 20L / speedUp <= leftTicks / 2;
        double bonus = !early ? 0 : switch (key) { case "heli" -> BEST_BONUS; case "truck", "truck_u" -> 0.08; case "drone" -> 0.07; case "train" -> 0.05; default -> 0; };
        if (ok && contract && secs * 20L / speedUp > leftTicks) { ok = false; why = "too slow for the deadline"; }
        return new Opt(key, label, fee, secs, bonus, ok, why, note);
    }

    // ------------------------------------------------------------------ ownership
    public static java.util.function.BiPredicate<UUID, UUID> CAN_USE = null;
    private static java.lang.reflect.Method bizCanUse; private static boolean bizTried;
    public static boolean canUse(ServerPlayer p, UUID owner) {
        if (p == null || owner == null) return false;
        if (p.getUUID().equals(owner)) return true;
        if (CAN_USE != null) return CAN_USE.test(p.getUUID(), owner);
        if (!bizTried) { bizTried = true; try { bizCanUse = Class.forName("net.indcomplex.business.Business").getMethod("canUse", UUID.class, UUID.class); } catch (Throwable ignored) { } }
        if (bizCanUse != null) { try { return (Boolean) bizCanUse.invoke(null, p.getUUID(), owner); } catch (Throwable ignored) { } }
        return false;
    }

    // ------------------------------------------------------------------ places
    /** nearest built train station within 800 blocks of pos (on its landmass), or null. The dev station counts everywhere. */
    static net.indcomplex.rail.RailNet.Station devStation;   // test only (/indcship fakestation), never saved
    static boolean forceRob;
    static net.indcomplex.rail.RailNet.Station stationNear(ServerLevel lv, BlockPos pos) {
        net.indcomplex.rail.RailNet n = net.indcomplex.rail.RailNet.get(lv.getServer().overworld());
        net.indcomplex.rail.RailNet.Station best = null; double bd = 800;
        for (var st : n.stations.values()) {
            if (!st.built) continue;
            double d = Math.hypot(st.x - pos.getX(), st.z - pos.getZ());
            if (d < bd && Reach.sameLand(lv, pos, new BlockPos(st.x, st.y, st.z))) { bd = d; best = st; }
        }
        if (best == null && devStation != null) return devStation;
        return best;
    }
    static net.indcomplex.rail.RailNet.Station nearestStation(ServerPlayer p) { return stationNear(p.serverLevel(), p.blockPosition()); }

    /** the helipad this player can use (nearest first), as the landing spot (block above the pad), or null */
    public static BlockPos padFor(ServerPlayer p) { return padFor(p, p.blockPosition()); }
    static BlockPos padFor(ServerPlayer p, BlockPos at) {
        ShipData d = ShipData.get(p.server);
        BlockPos best = null; double bd = Double.MAX_VALUE;
        for (ShipData.Pad pad : d.pads) {
            if (!net.indcomplex.business.Business.canUse(p.getUUID(), pad.owner())) continue;
            BlockPos b = BlockPos.of(pad.pos()); double dd = b.distSqr(at);
            if (dd < bd) { bd = dd; best = b; }
        }
        for (BlockPos b : Helipads.lotPads(p.server, p.getUUID())) {
            double dd = b.distSqr(at);
            if (dd < bd) { bd = dd; best = b; }
        }
        return best;
    }

    // ------------------------------------------------------------------ booking: purchases
    /** @return null when booked, else the reason */
    static String bookPurchase(ServerPlayer p, ShipData.Shipment s, String key) {
        boolean uninsured = key.equals("truck_u");
        Method m = Method.of(key.equals("truck_u") ? "truck" : key);
        if (m == null) return "unknown method";
        Route r = purchaseRoute(p, s);
        Opt o = null;
        for (Opt x : options(p, s.count(), r, Long.MAX_VALUE)) if (x.key().equals(key)) o = x;
        if (o == null) return "unknown method";
        if (!o.ok()) return o.why();
        ShipData d = ShipData.get(p.server);
        if (m == Method.SELF) {
            s.method = m.id; s.stage = ShipData.CARRY; s.fee = 0; s.dist = r.dist();
            s.dest = r.from().pos().asLong(); s.destName = r.from().name(); s.eta = Bank.now(p.server); d.setDirty();
            p.sendSystemMessage(Component.literal("[Shipping] Your order waits for you at " + r.from().name() + " (" + r.from().pos().getX() + ", " + r.from().pos().getZ() + "). Go there to pick it up.").withStyle(ChatFormatting.GREEN));
            return null;
        }
        if (m == Method.DRONE) {
            BlockPos pad = Delivery.findPad(p);
            if (pad == null || !Delivery.launch(p.serverLevel(), pad, s.items, false)) return "the drone could not take off (pad area not loaded)";
            d.list.remove(s); d.setDirty();
            Delivery.said(p, s.count(), pad);
            return null;
        }
        BlockPos dest; String dn;
        ServerLevel lv = p.serverLevel();
        switch (m) {
            case TRUCK -> { dest = p.blockPosition(); dn = "your loading spot"; }
            case TRAIN -> { var st = stationNear(lv, p.blockPosition()); dest = new BlockPos(st.x - st.uz * 5 * st.side, st.y + 1, st.z + st.ux * 5 * st.side); dn = st.name + " station"; }
            case HELI -> { dest = padFor(p); dn = "your helipad"; }
            default -> { Reach.Place h = Reach.harbourNear(lv, p.blockPosition(), Reach.HARBOUR_NEAR); dest = h.pos(); dn = h.name() + " harbour"; }
        }
        if (o.fee() > 0 && !Hooks.charge.charge(p, o.fee(), "Shipping: " + o.label())) return "you need " + Money.fmt(o.fee()) + " for the fee";
        s.method = m.id; s.fee = o.fee(); s.secs = o.secs(); s.insured = !uninsured; s.dist = r.dist();
        s.stage = ShipData.TRANSIT; s.created = Bank.now(p.server);
        s.eta = s.created + Math.max(40L, o.secs() * 20L / speedUp);
        if (m == Method.TRAIN) s.depart = s.created + TrainLink.ride(p.serverLevel(), 240 + r.dist() / 3, stationNear(p.serverLevel(), r.from().pos()), stationNear(p.serverLevel(), p.blockPosition())).plan().waitTicks();
        s.robbed = uninsured && (forceRob || RNG.nextDouble() < 0.06);
        s.dest = dest.asLong(); s.destName = dn;
        d.setDirty();
        p.sendSystemMessage(Component.literal("[Shipping] " + m.label + (uninsured ? " (uninsured)" : "") + " booked for " + s.count() + " items from " + s.originName + ", fee " + Money.fmt(o.fee())
                + ". Arrives in about " + fmtSecs(o.secs()) + " at " + dn + ".").withStyle(ChatFormatting.GREEN));
        return null;
    }

    static String fmtSecs(int s) { return s >= 90 ? (s + 30) / 60 + " min" : s + " s"; }

    // ------------------------------------------------------------------ booking: contracts
    static List<ShipCrateBE> cratesNear(ServerPlayer p, int r) {
        List<ShipCrateBE> out = new ArrayList<>();
        ServerLevel lv = p.serverLevel();
        int cx0 = (p.blockPosition().getX() - r) >> 4, cx1 = (p.blockPosition().getX() + r) >> 4, cz0 = (p.blockPosition().getZ() - r) >> 4, cz1 = (p.blockPosition().getZ() + r) >> 4;
        for (int cx = cx0; cx <= cx1; cx++) for (int cz = cz0; cz <= cz1; cz++) {
            var ch = lv.getChunkSource().getChunkNow(cx, cz);
            if (ch == null) continue;
            for (BlockEntity be : ch.getBlockEntities().values())
                if (be instanceof ShipCrateBE c && (c.owner == null || canUse(p, c.owner)) && c.getBlockPos().distSqr(p.blockPosition()) <= (double) r * r) out.add(c);
        }
        return out;
    }

    private static void addCrate(Map<BlockPos, ShipCrateBE> found, ServerLevel lv, ServerPlayer p, BlockPos pos) {
        if (lv == null || pos == null || found.containsKey(pos) || !net.indcomplex.core.ChunkGate.has(lv, pos)) return;
        if (lv.getBlockEntity(pos) instanceof ShipCrateBE c && (c.owner == null || canUse(p, c.owner) || net.indcomplex.property.CompanyLand.member(lv, pos, p.getUUID()))) {
            found.put(pos.immutable(), c);
        }
    }

    /** All loaded Shipping Crates usable by p: nearby first, plus those tracked by OrderManager and on owned/shared facilities. */
    static List<ShipCrateBE> cratesFor(ServerPlayer p) {
        Map<BlockPos, ShipCrateBE> found = new LinkedHashMap<>();
        for (ShipCrateBE c : cratesNear(p, 24)) found.put(c.getBlockPos().immutable(), c);
        ServerLevel ow = p.server.overworld();
        var om = net.indcomplex.orders.OrderManager.get(p.server);
        addCrate(found, ow, p, om.crateOf(p.getUUID()));
        addCrate(found, ow, p, om.settings(p.getUUID()).crate);
        for (var o : om.orders(p.getUUID())) {
            if (!o.state.over()) addCrate(found, ow, p, om.target(o));
        }
        for (BlockPos q : om.spare(p.getUUID(), ow, p.blockPosition())) addCrate(found, ow, p, q);
        net.indcomplex.property.PropertyData pd = net.indcomplex.property.PropertyData.get(ow);
        Set<Long> scanned = new HashSet<>();
        for (Collection<net.indcomplex.property.Claim> col : List.of(pd.lots.values(), pd.deeds, pd.exts)) {
            for (net.indcomplex.property.Claim k : col) {
                if (k.owner == null || (!canUse(p, k.owner) && !k.isMember(p.getUUID()))) continue;
                for (int cx = k.x0 >> 4; cx <= k.x1 >> 4; cx++) {
                    for (int cz = k.z0 >> 4; cz <= k.z1 >> 4; cz++) {
                        long ck = net.minecraft.world.level.ChunkPos.asLong(cx, cz);
                        if (!scanned.add(ck)) continue;
                        var ch = ow.getChunkSource().getChunkNow(cx, cz);
                        if (ch == null) continue;
                        for (BlockEntity be : ch.getBlockEntities().values()) {
                            if (be instanceof ShipCrateBE c && (c.owner == null || canUse(p, c.owner) || net.indcomplex.property.CompanyLand.member(ow, be.getBlockPos(), p.getUUID()))) {
                                found.putIfAbsent(be.getBlockPos().immutable(), c);
                            }
                        }
                    }
                }
            }
        }
        return new ArrayList<>(found.values());
    }

    /** Primary crate plus any sibling owned/usable loaded crates on the same facility or walkable yard. */
    static List<ShipCrateBE> cratesOnFacility(ServerPlayer p, ServerLevel lv, BlockPos at, ShipCrateBE primary) {
        Map<BlockPos, ShipCrateBE> out = new LinkedHashMap<>();
        if (primary != null) out.put(primary.getBlockPos().immutable(), primary);
        if (lv != null && at != null) {
            int r = 96;
            int cx0 = (at.getX() - r) >> 4, cx1 = (at.getX() + r) >> 4, cz0 = (at.getZ() - r) >> 4, cz1 = (at.getZ() + r) >> 4;
            for (int cx = cx0; cx <= cx1; cx++) for (int cz = cz0; cz <= cz1; cz++) {
                var ch = lv.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) continue;
                for (BlockEntity be : ch.getBlockEntities().values()) {
                    if (!(be instanceof ShipCrateBE c)) continue;
                    BlockPos pos = c.getBlockPos();
                    if (pos.closerThan(at, r) && (c.owner == null || canUse(p, c.owner) || net.indcomplex.property.CompanyLand.member(lv, pos, p.getUUID()))) {
                        out.putIfAbsent(pos.immutable(), c);
                    }
                }
            }
        }
        for (ShipCrateBE c : cratesFor(p)) {
            if (c.getLevel() != lv) continue;
            BlockPos pos = c.getBlockPos();
            if (pos.closerThan(at, 96) || net.indcomplex.orders.Sites.same(lv, at, pos) || net.indcomplex.orders.Share.walk(lv, p.getUUID(), at, pos)) {
                out.putIfAbsent(pos.immutable(), c);
            }
        }
        return new ArrayList<>(out.values());
    }

    /** Finds the best loaded Shipping Crate for an active order (loading its target chunk briefly if needed). */
    public static ShipCrateBE crateForOrder(ServerPlayer p, net.indcomplex.orders.Order o) {
        if (p == null || o == null) return null;
        ServerLevel ow = p.server.overworld();
        var om = net.indcomplex.orders.OrderManager.get(p.server);
        BlockPos pos = om.target(o);
        if (pos == null) pos = om.crateOf(o.owner);
        if (pos != null) {
            if (!net.indcomplex.core.ChunkGate.has(ow, pos)) net.indcomplex.core.ChunkGate.loadBriefly(ow, pos);
            if (ow.getBlockEntity(pos) instanceof ShipCrateBE be) return be;
        }
        List<ShipCrateBE> all = cratesFor(p);
        for (ShipCrateBE be : all) {
            for (int i = 0; i < be.getContainerSize(); i++) {
                if (Contracts.matches(be.getItem(i), o.item, o.minGrade)) return be;
            }
        }
        return all.isEmpty() ? null : all.get(0);
    }

    static int haveFor(ServerPlayer p, ContractBoard.Contract c) {
        return haveFor(p, c, cratesFor(p));
    }
    static int haveFor(ServerPlayer p, ContractBoard.Contract c, List<ShipCrateBE> crates) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (matchesContract(p.getInventory().getItem(i), c)) n += p.getInventory().getItem(i).getCount();
        for (ShipCrateBE be : crates) for (int i = 0; i < be.getContainerSize(); i++) if (matchesContract(be.getItem(i), c)) n += be.getItem(i).getCount();
        return n;
    }

    private static boolean matchesContract(ItemStack s, ContractBoard.Contract c) {
        if (!Contracts.matches(s, c.item, c.minGrade)) return false;
        return !net.indcomplex.defense.industry.DefenseContracts.ours(c)
                || net.indcomplex.defense.industry.DefenseOrigin.isCompanyBuilt(s);
    }

    /** removes qty goods (crates first, then inventory) and returns them */
    static List<ItemStack> takeFor(ServerPlayer p, ContractBoard.Contract c, ShipCrateBE only) {
        return takeFor(p, c, only, only != null && only.getLevel() instanceof ServerLevel sl ? sl : p.serverLevel(), only != null ? only.getBlockPos() : p.blockPosition());
    }
    static List<ItemStack> takeFor(ServerPlayer p, ContractBoard.Contract c, ShipCrateBE only, ServerLevel lv, BlockPos at) {
        List<ItemStack> got = new ArrayList<>();
        int need = c.qty;
        List<ShipCrateBE> src = only != null ? cratesOnFacility(p, lv, at, only) : cratesFor(p);
        for (ShipCrateBE be : src) for (int i = 0; i < be.getContainerSize() && need > 0; i++) {
            ItemStack s = be.getItem(i);
            if (!matchesContract(s, c)) continue;
            int t = Math.min(need, s.getCount());
            got.add(s.copyWithCount(t)); s.shrink(t); need -= t; be.setChanged();
        }
        if (need > 0 && only == null) {
            for (int i = 0; i < p.getInventory().getContainerSize() && need > 0; i++) {
                ItemStack s = p.getInventory().getItem(i);
                if (!matchesContract(s, c)) continue;
                int t = Math.min(need, s.getCount());
                got.add(s.copyWithCount(t)); s.shrink(t); need -= t;
            }
        }
        c.own = got.stream().filter(net.indcomplex.clients.ClientMath::own).mapToInt(ItemStack::getCount).sum();
        return got;
    }

    public static boolean inTransit(MinecraftServer s, int contractId) {
        for (ShipData.Shipment x : ShipData.get(s).list) if (x.kind == 1 && x.contractId == contractId) return true;
        return false;
    }

    static boolean shippable(ContractBoard.Contract c, ServerPlayer p) {
        return c.state == ContractBoard.S_AWARDED && (c.kind == ContractBoard.BID || c.kind == ContractBoard.QUICK)
                && !c.launchOnly && c.mark.isEmpty()
                && c.winner != null && canUse(p, c.winner);
    }

    /** @return null when booked / done, else the reason */
    static String bookContract(ServerPlayer p, int cid, String key, ShipCrateBE crate) { return bookContract(p, cid, key, crate, p.serverLevel(), p.blockPosition()); }
    /** The same, picked up at `at` in `lv`: the robots book from the crate, wherever the owner stands. */
    static String bookContract(ServerPlayer p, int cid, String key, ShipCrateBE crate, ServerLevel lv, BlockPos at) {
        MinecraftServer sv = p.server;
        ContractBoard b = ContractBoard.get(sv);
        ContractBoard.Contract c = b.find(cid);
        if (c == null || !shippable(c, p)) return "that contract is not open for shipping";
        if (inTransit(sv, cid)) return "a shipment for it is already on its way";
        boolean defense = net.indcomplex.defense.industry.DefenseContracts.ours(c);
        int have = crate != null ? 0 : haveFor(p, c);
        int unBuilt = 0;
        boolean old = Contracts.onlyUsed(p, c.item, c.minGrade, c.qty);
        if (crate != null) {
            for (ShipCrateBE box : cratesOnFacility(p, lv, at, crate)) {
                for (int i = 0; i < box.getContainerSize(); i++) {
                    ItemStack st = box.getItem(i);
                    if (matchesContract(st, c)) have += st.getCount();
                    else if (defense && Contracts.matches(st, c.item, c.minGrade)) unBuilt += st.getCount();
                    old |= Contracts.refused(st) && Prices.idOf(st.getItem()).equals(c.item);
                }
            }
        } else if (defense && have < c.qty) {
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                ItemStack st = p.getInventory().getItem(i);
                if (Contracts.matches(st, c.item, c.minGrade) && !net.indcomplex.defense.industry.DefenseOrigin.isCompanyBuilt(st)) unBuilt += st.getCount();
            }
        }
        if (have < c.qty && old) return Contracts.USED;
        if (have < c.qty && defense && unBuilt > 0) return "Must be built by your company (dealer-bought, captured or older-pattern units are refused).";
        if (have < c.qty) return "you have " + have + " of " + c.qty + " " + Prices.nice(c.item)
                + (net.indcomplex.economy.PharmaOrders.medicine(c.item) ? " that count. " + net.indcomplex.economy.PharmaOrders.ONLY_NEW : "");
        boolean uninsured = key.equals("truck_u");
        Method m = Method.of(uninsured ? "truck" : key);
        if (m == null) return "unknown method";
        long now = Bank.now(sv);
        Route r = contractRoute(lv, at, c);
        int dist = r.dist();
        Opt o = null;
        for (Opt x : options(p, c.qty, r, c.deliverBy - now, lv, at)) if (x.key().equals(key)) o = x;
        if (o == null) return "unknown method";
        if (!o.ok()) return o.why();
        if (m == Method.SELF) {
            List<ItemStack> goods = takeFor(p, c, crate, lv, at);
            ShipData d = ShipData.get(sv);
            ShipData.Shipment s = new ShipData.Shipment();
            s.id = d.nextId++; s.stage = ShipData.CARRY; s.kind = 1; s.owner = p.getUUID(); s.ownerName = p.getGameProfile().getName();
            s.method = m.id; s.insured = true; s.dist = dist; s.contractId = c.id; s.contractDeliverBy = c.deliverBy; s.pay = c.winBid;
            s.items.addAll(goods);
            int cnt = 0; for (ItemStack g : goods) cnt += g.getCount();
            s.secs = Math.max(1, (cnt + 127) / 128);   // crates to carry
            s.title = "Contract #" + c.id + ": " + c.qty + "x " + Prices.nice(c.item);
            s.from = r.to().name();
            s.origin = at.asLong(); s.originName = "your pickup spot";
            s.dest = r.to().pos().asLong(); s.destName = r.to().name();
            s.created = now; s.eta = now;
            c.deliverBy = Math.max(c.deliverBy, now + ContractBoard.DAY); b.setDirty();
            d.list.add(s); d.setDirty();
            giveParcels(p, s, s.secs);
            p.sendSystemMessage(Component.literal("[Shipping] " + s.secs + (s.secs == 1 ? " crate is" : " crates are") + " in your inventory. Carry them to " + s.from + " (" + s.destPos().getX() + ", " + s.destPos().getZ() + "): handing them over pays the contract.").withStyle(ChatFormatting.GREEN));
            return null;
        }
        BlockPos dpad = null;
        if (m == Method.DRONE) { dpad = Delivery.findPad(lv, p.getUUID(), at); if (dpad == null) return "no free drone"; }
        long pay = Math.max(c.winBid, c.kind == ContractBoard.QUICK ? c.budget : 0);
        boolean cod = o.fee() > 0 && !net.indcomplex.manage.Crew.orderFee(p, c.id, o.fee(), "Shipping: " + o.label());
        // insured contract methods can deduct the shipping fee from payout on delivery (COD), up to half the contract pay
        if (cod && (uninsured || m != Method.AIR && (pay <= 0 || o.fee() > pay / 2))) return "you need " + Money.fmt(o.fee()) + " for the fee";
        List<ItemStack> goods = takeFor(p, c, crate, lv, at);
        ShipData d = ShipData.get(sv);
        ShipData.Shipment s = new ShipData.Shipment();
        s.id = d.nextId++; s.stage = ShipData.TRANSIT; s.kind = 1; s.owner = p.getUUID(); s.ownerName = p.getGameProfile().getName();
        double bonus = c.kind == ContractBoard.QUICK ? 0 : o.bonus();   // a quick job has no express bonus
        s.method = m.id; s.insured = !uninsured; s.fee = o.fee(); s.secs = o.secs(); s.bonus = bonus; s.dist = dist; s.cod = cod;
        s.contractId = c.id; s.contractDeliverBy = c.deliverBy; s.pay = c.winBid;
        s.items.addAll(goods);
        s.title = "Contract #" + c.id + ": " + c.qty + "x " + Prices.nice(c.item);
        s.from = r.to().name();
        s.origin = at.asLong(); s.originName = "your pickup spot";
        s.dest = r.to().pos().asLong(); s.destName = r.to().name();
        s.created = now; s.eta = now + Math.max(40L, o.secs() * 20L / speedUp);
        if (m == Method.TRAIN) s.depart = now + TrainLink.ride(lv, 240 + dist / 3, stationNear(lv, at), stationNear(lv, r.to().pos())).plan().waitTicks();
        s.robbed = uninsured && (forceRob || RNG.nextDouble() < 0.06);
        c.deliverBy = Math.max(c.deliverBy, s.eta + ContractBoard.DAY);
        b.setDirty();
        d.list.add(s); d.setDirty();
        net.indcomplex.freight.Freight.leaving(lv, p, m.id, s.count(), at);
        if (m != Method.TRAIN) Scenes.pickup(p, m, s, dpad, lv, at, at.equals(p.blockPosition()) ? p.position() : net.minecraft.world.phys.Vec3.atBottomCenterOf(at));   // the freight train shows up at its departure time (see onTick)
        p.sendSystemMessage(Component.literal("[Shipping] " + m.label + (uninsured ? " (uninsured)" : "") + " is taking " + c.qty + "x " + Prices.nice(c.item) + " to " + s.from + ". Fee "
                + Money.fmt(o.fee()) + ", arrives in about " + fmtSecs(o.secs()) + (cod ? ", taken from the pay when it arrives." : bonus > 0 ? ", express bonus: fee back + " + Math.round(bonus * 100) + "% of the pay." : ".")).withStyle(ChatFormatting.GREEN));
        return null;
    }

    /** a loading crate with auto-ship on: ships when it (or sibling facility crates) holds a whole awarded contract */
    static void crateAuto(ShipCrateBE be) {
        if (!(be.getLevel() instanceof ServerLevel lv)) return;
        UUID owner = be.owner;
        if (owner == null) {
            net.indcomplex.property.Claim claim = net.indcomplex.property.PropertyData.get(lv).claimAt(be.getBlockPos().getX(), be.getBlockPos().getZ());
            if (claim != null) owner = claim.owner;
        }
        if (owner == null) return;
        ServerPlayer p = DevBot.who(lv.getServer(), owner);
        if (p == null) p = net.indcomplex.manage.Away.standInFor(lv.getServer(), owner);
        if (p == null) return;
        ContractBoard b = ContractBoard.get(lv.getServer());
        List<ShipCrateBE> crates = null;
        for (ContractBoard.Contract c : b.contracts) {
            if (!shippable(c, p) || inTransit(lv.getServer(), c.id)) continue;
            if (crates == null) crates = cratesOnFacility(p, lv, be.getBlockPos(), be);
            int have = 0;
            for (ShipCrateBE box : crates) for (int i = 0; i < box.getContainerSize(); i++) if (matchesContract(box.getItem(i), c)) have += box.getItem(i).getCount();
            if (have < c.qty) {
                if (net.indcomplex.economy.PharmaOrders.medicine(c.item) && heldUnmarked(be, c.item) >= c.qty)   // say why the crate stays put
                    p.displayClientMessage(Component.literal("Shipping crate: " + net.indcomplex.economy.PharmaOrders.ONLY_NEW).withStyle(ChatFormatting.RED), true);
                continue;
            }
            String err = AutoShip.bookWay(p, c, be.method, be, lv, be.getBlockPos());
            if (err == null) return;
            p.displayClientMessage(Component.literal("Shipping crate: " + err).withStyle(ChatFormatting.RED), true);
        }
    }

    private static int heldUnmarked(ShipCrateBE be, String item) {
        int n = 0;
        for (int i = 0; i < be.getContainerSize(); i++) if (Contracts.matches(be.getItem(i), item, -1)) n += be.getItem(i).getCount();
        return n;
    }

    // ------------------------------------------------------------------ carrying it yourself (parcels)
    /** the goods stay in the saved shipment; the labelled crates in your inventory are only the proof you carry. Lose them and the pickup spot gives them again. */
    static ItemStack parcel(ShipData.Shipment s, int i, int of) {
        ItemStack st = new ItemStack(PARCEL.get());
        CompoundTag t = new CompoundTag(); t.putInt("ship", s.id);
        st.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(t));
        st.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Crate " + i + "/" + of + ": " + s.title).withStyle(net.minecraft.network.chat.Style.EMPTY.withItalic(false).withColor(ChatFormatting.GOLD)));
        st.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(
                Component.literal("Deliver to " + s.destName).withStyle(ChatFormatting.GRAY), Component.literal("Hand it over by standing at the drop-off.").withStyle(ChatFormatting.DARK_GRAY))));
        return st;
    }
    static int parcelId(ItemStack st) {
        if (!st.is(PARCEL.get())) return -1;
        var cd = st.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        return cd == null ? -1 : cd.copyTag().getInt("ship");
    }
    static int parcelsHeld(ServerPlayer p, int id) {
        int n = 0; var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (parcelId(inv.getItem(i)) == id) n += inv.getItem(i).getCount();
        return n;
    }
    static void takeParcels(ServerPlayer p, int id, int n) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize() && n > 0; i++) if (parcelId(inv.getItem(i)) == id) { int t = Math.min(n, inv.getItem(i).getCount()); inv.getItem(i).shrink(t); n -= t; }
    }
    static void giveParcels(ServerPlayer p, ShipData.Shipment s, int n) {
        for (int i = 1; i <= n; i++) { ItemStack c = parcel(s, i, s.secs); if (!p.getInventory().add(c)) p.drop(c, false); }
    }
    static String compass(BlockPos from, BlockPos to) {
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        String[] n = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
        int i = (int) Math.round(((Math.toDegrees(Math.atan2(dz, dx)) + 360) % 360) / 45.0) % 8;
        return (int) Math.hypot(dx, dz) + " blocks " + n[i];
    }

    private static void carryTick(MinecraftServer sv, ShipData d, ShipData.Shipment s) {
        ServerPlayer p = DevBot.who(sv, s.owner);
        BlockPos dest = s.destPos();
        if (p == null || dest == null || p.level() != sv.overworld()) return;
        double dd = Math.hypot(p.getX() - dest.getX(), p.getZ() - dest.getZ());
        boolean there = dd <= 7 && Math.abs(p.getY() - dest.getY()) < 12;
        if (s.kind == 0) {
            if (there) {
                giveNow(p, s.items); d.list.remove(s); d.setDirty();
                p.sendSystemMessage(Component.literal("[Shipping] " + s.count() + " items picked up at " + s.destName + ".").withStyle(ChatFormatting.GREEN));
                Bank.sound(p, net.indcomplex.core.ModSounds.CASH_REGISTER.get());
            } else if (sv.getTickCount() % 100 == 7) p.displayClientMessage(Component.literal("Pick up your order at " + s.destName + ": " + compass(p.blockPosition(), dest)).withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        int held = parcelsHeld(p, s.id);
        BlockPos o = s.originPos();
        if (held < s.secs && o != null && Math.hypot(p.getX() - o.getX(), p.getZ() - o.getZ()) <= 8) {   // lost a crate: the pickup spot hands it out again
            giveParcels(p, s, s.secs - held);
            p.sendSystemMessage(Component.literal("[Shipping] Your crates were given out again at the pickup spot.").withStyle(ChatFormatting.YELLOW));
            held = s.secs;
        }
        if (there && held >= s.secs) {
            takeParcels(p, s.id, s.secs);
            finishContract(sv, d, s, p);
        } else if (sv.getTickCount() % 100 == 7) {
            String m = there ? "You need all " + s.secs + " crates here (you carry " + held + ")" : "Drop-off " + s.destName + ": " + compass(p.blockPosition(), dest) + (held < s.secs ? "  |  crates " + held + "/" + s.secs : "");
            p.displayClientMessage(Component.literal(m).withStyle(there ? ChatFormatting.RED : ChatFormatting.YELLOW), true);
        }
    }

    // ------------------------------------------------------------------ tick
    static void onTick(ServerTickEvent.Post e) {
        MinecraftServer sv = e.getServer();
        Scenes.tick(sv);
        DevBot.tick();
        if (sv.getTickCount() % 20 != 7) return;
        ShipData d = ShipData.get(sv);
        if (d.list.isEmpty() && sv.getTickCount() % 200 != 7) return;
        long now = Bank.now(sv);
        for (ShipData.Shipment s : new ArrayList<>(d.list)) {
            try {
                if (s.stage == ShipData.TRANSIT && s.depart > 0 && !s.sceneDone && now >= s.depart) {
                    s.sceneDone = true; d.setDirty();
                    ServerPlayer op = DevBot.who(sv, s.owner);
                    if (op != null) Scenes.pickup(op, Method.TRAIN, s, null);
                }
                if (s.stage == ShipData.TRANSIT && now >= s.eta) arrive(sv, d, s);
                else if (s.stage == ShipData.ARRIVED) handOut(sv, d, s);
                else if (s.stage == ShipData.CARRY) carryTick(sv, d, s);
            } catch (Exception ex) { net.indcomplex.IndComplex.LOG.error("[ship] shipment {} failed", s.id, ex); }
        }
        if (sv.getTickCount() % 200 == 7) Helipads.scan(sv);
    }

    private static void arrive(MinecraftServer sv, ShipData d, ShipData.Shipment s) {
        if (s.robbed) {
            s.stage = -1; d.list.remove(s); d.setDirty();
            ServerPlayer p = DevBot.who(sv, s.owner);
            if (s.kind == 1) {
                ContractBoard b = ContractBoard.get(sv); var c = b.find(s.contractId);
                if (c != null && c.state == ContractBoard.S_AWARDED) { c.deliverBy = s.contractDeliverBy; b.setDirty(); }
            }
            String msg = "Your uninsured " + s.title + " was robbed on the road. The goods are gone. Insured shipping would have covered it.";
            if (p != null) p.sendSystemMessage(Component.literal("[Shipping] " + msg).withStyle(ChatFormatting.RED));
            else EconData.get(sv).notice(s.owner, msg);
            ServerLevel ow = sv.overworld();
            Hooks.postNews.post(ow, "crime", Component.literal("Freight truck robbed on the road: " + s.ownerName + "'s load is gone"), null);
            return;
        }
        s.stage = ShipData.ARRIVED; d.setDirty();
        handOut(sv, d, s);
    }

    /** The goods of this contract are at the other end and only wait for their owner to come online: it was delivered in time. */
    public static boolean arrivedFor(MinecraftServer sv, int contractId) {
        for (ShipData.Shipment s : ShipData.get(sv).list) if (s.kind == 1 && s.contractId == contractId && s.stage == ShipData.ARRIVED) return true;
        return false;
    }

    /** contract shipments finish when the owner is online; purchases wait until the owner is near the drop spot */
    private static void handOut(MinecraftServer sv, ShipData d, ShipData.Shipment s) {
        ServerPlayer p = DevBot.who(sv, s.owner);
        if (p == null && s.kind == 1) {
            var c = ContractBoard.get(sv).find(s.contractId);
            if (c != null && c.state == ContractBoard.S_AWARDED) p = net.indcomplex.manage.Away.standInFor(sv, s.owner);
            if (p != null) {   // the offline limit: the goods wait at the other end, the pay is never cut
                long basePay = net.indcomplex.defense.industry.DefenseContracts.ours(c) ? Math.max(0, c.winBid - c.advanced) : c.winBid;
                long pay = basePay + net.indcomplex.clients.ClientOrders.extra(sv, c) + (s.bonus > 0 ? s.fee + Math.round(c.winBid * s.bonus) : 0);
                String account = net.indcomplex.manage.ManageData.get(sv).contracts.getOrDefault(c.id, "p:" + s.owner);
                if (!net.indcomplex.manage.AwayCap.fits(sv, account, pay)) p = null;
            }
        }
        if (p == null) return;
        if (s.kind == 1) { finishContract(sv, d, s, p); return; }
        BlockPos dest = s.destPos();
        if (dest == null) { giveNow(p, s.items); d.list.remove(s); d.setDirty(); return; }
        ServerLevel ow = sv.overworld();
        if (p.level() != ow) { tellOnce(p, s, "[Shipping] Your delivery (" + s.title + ") arrived at " + s.destName + " (" + dest.getX() + ", " + dest.getZ() + "). Go there to collect it."); return; }
        double dd = Math.hypot(p.getX() - dest.getX(), p.getZ() - dest.getZ());
        if (dd > 70 || !net.indcomplex.core.ChunkGate.has(ow, dest)) {
            tellOnce(p, s, "[Shipping] Your delivery (" + s.title + ") arrived at " + s.destName + " (" + dest.getX() + ", " + dest.getY() + ", " + dest.getZ() + "), "
                    + (int) dd + " blocks away. Go there and the crate appears.");
            return;
        }
        if (Method.of(s.method) == Method.HELI) dest = dest.offset(5, 0, 4);   // beside the landing spot, not under the helicopter
        else if (Method.of(s.method) == Method.SHIP) dest = dest.offset(4, 0, 0);   // on the quay beside the berth
        Scenes.delivery(ow, Method.of(s.method), s.destPos(), s, p);
        BlockPos spot = DropSpots.place(ow, dest, s.items, s.owner, s.ownerName);
        d.list.remove(s); d.setDirty();
        net.indcomplex.freight.Freight.arrived(ow, p, s.method, s.count(), spot);
        p.sendSystemMessage(Component.literal("[Shipping] Your delivery arrived: crate at " + spot.getX() + ", " + spot.getY() + ", " + spot.getZ() + ".").withStyle(ChatFormatting.GREEN));
        Bank.sound(p, net.indcomplex.core.ModSounds.CASH_REGISTER.get());
    }

    private static void tellOnce(ServerPlayer p, ShipData.Shipment s, String msg) {
        if (TOLD.add(s.id)) p.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.YELLOW));
    }

    private static void finishContract(MinecraftServer sv, ShipData d, ShipData.Shipment s, ServerPlayer p) {
        ContractBoard b = ContractBoard.get(sv);
        var c = b.find(s.contractId);
        d.list.remove(s); d.setDirty();
        if (c == null || c.state != ContractBoard.S_AWARDED) { giveNow(p, s.items); p.sendSystemMessage(Component.literal("[Shipping] Contract #" + s.contractId + " is no longer open: your goods came back to you.").withStyle(ChatFormatting.GOLD)); return; }
        long base = c.winBid;
        long extra = s.bonus > 0 ? s.fee + Math.round(base * s.bonus) : 0;
        long pay = net.indcomplex.defense.industry.DefenseContracts.ours(c)
                ? net.indcomplex.defense.industry.DefenseContracts.completeShipped(p, c, extra - (s.cod ? s.fee : 0), s.originPos())
                : Contracts.complete(p, c, extra - (s.cod ? s.fee : 0), s.originPos());
        c.winBid = base + extra;
        b.setDirty();
        p.sendSystemMessage(Component.literal("[Shipping] Delivered " + s.title + " to " + s.from + ". " + (extra > 0 ? "Express bonus +" + Money.fmt(extra) + ". " : "")
                + "Fee paid " + Money.fmt(s.fee) + ", you net " + Money.fmt(s.cod ? pay : Math.max(0, pay - s.fee)) + ".").withStyle(ChatFormatting.GREEN));
        Hooks.postNews.post(sv.overworld(), "contract", Component.literal(s.ownerName + " delivered " + s.title + " by " + Method.of(s.method).label.toLowerCase()), null);
    }

    static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        ShipData d = ShipData.get(p.server);
        int held = 0, tr = 0;
        for (ShipData.Shipment s : d.list) if (s.owner.equals(p.getUUID())) { if (s.stage == ShipData.HELD) held++; else tr++; }
        if (held > 0) p.sendSystemMessage(Component.literal("[Shipping] " + held + " paid order(s) wait at the depot: type /ship to choose how they reach you.").withStyle(ChatFormatting.YELLOW));
        if (tr > 0) p.sendSystemMessage(Component.literal("[Shipping] " + tr + " shipment(s) in transit. /ship shows where they are.").withStyle(ChatFormatting.GRAY));
        TOLD.removeIf(i -> true);
    }

    // ------------------------------------------------------------------ commands
    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("ship").requires(s -> s.hasPermission(0)).executes(c -> { ShipNet.open(c.getSource().getPlayerOrException()); return 1; }));
        e.getDispatcher().register(Commands.literal("indcship").requires(s -> s.hasPermission(2))
                .then(Commands.literal("speed").then(Commands.argument("x", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 100)).executes(c -> {
                    speedUp = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "x"); c.getSource().sendSuccess(() -> Component.literal("shipping speed x" + speedUp), false); return 1; })))
                .then(Commands.literal("order").executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); testOrder(p); return 1; }))
                .then(Commands.literal("contract").executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); testContract(p); return 1; }))
                .then(Commands.literal("book").then(Commands.argument("what", com.mojang.brigadier.arguments.StringArgumentType.word()).then(Commands.argument("opt", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    String what = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "what"), opt = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "opt");
                    CompoundTag a = new CompoundTag(); String key = null;
                    if (what.equals("order")) { for (ShipData.Shipment x : ShipData.get(p.server).list) if (x.stage == ShipData.HELD && x.owner.equals(p.getUUID())) { key = "s" + x.id; break; } }
                    else { for (ContractBoard.Contract k : ContractBoard.get(p.server).contracts) if (shippable(k, p) && !inTransit(p.server, k.id)) { key = "c" + k.id; break; } }
                    if (key == null) { c.getSource().sendFailure(Component.literal("nothing to book")); return 0; }
                    a.putString("key", key); a.putString("opt", opt);
                    String err = null;
                    try { err = key.startsWith("s") ? bookPurchase(p, ShipData.get(p.server).find(Integer.parseInt(key.substring(1))), opt) : bookContract(p, Integer.parseInt(key.substring(1)), opt, null); } catch (Exception ex) { err = "error"; }
                    if (err != null) { p.sendSystemMessage(Component.literal("[Shipping] Could not ship: " + err + ".").withStyle(ChatFormatting.RED)); return 0; }
                    return 1; }))))
                .then(DevBot.command())
                .then(Commands.literal("canuse").then(Commands.argument("owner", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    ServerPlayer o = p.server.getPlayerList().getPlayerByName(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "owner"));
                    if (o == null) { c.getSource().sendFailure(Component.literal("owner not online")); return 0; }
                    boolean ok = canUse(p, o.getUUID());
                    String m = "canUse(" + p.getGameProfile().getName() + ", owner " + o.getGameProfile().getName() + ") = " + ok;
                    net.indcomplex.IndComplex.LOG.info("[ship] {}", m); c.getSource().sendSuccess(() -> Component.literal(m), false); return 1; })))
                .then(Commands.literal("rob").executes(c -> { forceRob = !forceRob; c.getSource().sendSuccess(() -> Component.literal("forced robbery " + forceRob), false); return 1; }))
                .then(Commands.literal("fakestation").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    var st = new net.indcomplex.rail.RailNet.Station(); st.name = "Test Junction"; st.built = true; st.ux = 1; st.uz = 0;
                    st.x = p.getBlockX() + 40; st.y = p.getBlockY(); st.z = p.getBlockZ(); devStation = st;
                    c.getSource().sendSuccess(() -> Component.literal("fake station at " + st.x + " " + st.z), false); return 1; }))
                .then(Commands.literal("pad").executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); Helipads.build(p.serverLevel(), p.blockPosition().below(), p.getUUID(), p.getGameProfile().getName()); return 1; }))
                .then(Commands.literal("dronepad").then(Commands.argument("n", IntegerArgumentType.integer(0, 3)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); ServerLevel lv = p.serverLevel();
                    BlockPos at = p.blockPosition().offset(4, 0, 0);
                    lv.setBlock(at, net.indcomplex.automation.Automation.DRONE_PAD.get().defaultBlockState(), 3);
                    if (lv.getBlockEntity(at) instanceof net.indcomplex.automation.DronePadBE be) { be.owner = p.getUUID(); be.ownerName = p.getGameProfile().getName(); be.drones = IntegerArgumentType.getInteger(c, "n"); be.sync(); }
                    net.indcomplex.automation.PadRegistry.get(lv).add(p.getUUID(), at);
                    c.getSource().sendSuccess(() -> Component.literal("drone pad at " + at.toShortString() + " with " + IntegerArgumentType.getInteger(c, "n") + " drone(s)"), false); return 1; })))
                .then(Commands.literal("crate").then(Commands.argument("method", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); ServerLevel lv = p.serverLevel();
                    BlockPos at = p.blockPosition().offset(0, 0, 4);
                    lv.setBlock(at, CRATE.get().defaultBlockState(), 3);
                    if (lv.getBlockEntity(at) instanceof ShipCrateBE be) { be.owner = p.getUUID(); be.ownerName = p.getGameProfile().getName(); be.method = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "method").equals("off") ? "" : com.mojang.brigadier.arguments.StringArgumentType.getString(c, "method"); be.setChanged(); }
                    c.getSource().sendSuccess(() -> Component.literal("crate at " + at.toShortString()), false); return 1; })))
                .then(Commands.literal("feedcrate").then(Commands.argument("n", IntegerArgumentType.integer(1, 64)).executes(c -> {
                    // what a conveyor does: push items in through the block's item handler
                    ServerPlayer p = c.getSource().getPlayerOrException(); ServerLevel lv = p.serverLevel();
                    BlockPos at = p.blockPosition().offset(0, 0, 4);
                    var h = lv.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, at, null);
                    if (h == null) { c.getSource().sendFailure(Component.literal("no item handler at the crate")); return 0; }
                    int n = IntegerArgumentType.getInteger(c, "n");
                    ItemStack rest = net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(h, new ItemStack(Prices.item("minecraft:iron_ingot"), n), false);
                    c.getSource().sendSuccess(() -> Component.literal("fed " + (n - rest.getCount()) + " iron ingots through the handler"), false); return 1; })))
                .then(Commands.literal("tpdest").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    for (ShipData.Shipment x : ShipData.get(p.server).list) if (x.stage == ShipData.CARRY && x.destPos() != null) {
                        BlockPos b = x.destPos(); p.teleportTo(p.serverLevel(), b.getX() + .5, b.getY() + 1, b.getZ() + 2.5, 0f, 0f);
                        c.getSource().sendSuccess(() -> Component.literal("at the drop-off of #" + x.id + " " + x.destName + " " + b.toShortString()), false); return 1; }
                    c.getSource().sendFailure(Component.literal("no carry shipment")); return 0; }))
                .then(Commands.literal("status").executes(c -> {
                    ShipData d = ShipData.get(c.getSource().getServer());
                    c.getSource().sendSuccess(() -> Component.literal("shipments " + d.list.size() + ", pads " + d.pads.size()), false);
                    for (ShipData.Shipment s : d.list) c.getSource().sendSuccess(() -> Component.literal("#" + s.id + " " + s.title + " stage " + s.stage + " " + s.method + " eta " + s.eta), false);
                    return 1; })));
    }

    private static void testOrder(ServerPlayer p) {
        List<ItemStack> l = new ArrayList<>();
        for (String id : new String[]{"minecraft:iron_ingot", "minecraft:gold_ingot", "minecraft:copper_ingot", "minecraft:coal", "minecraft:redstone"}) l.add(new ItemStack(Prices.item(id), 64));
        Hooks.deliver.deliver(p, l, "Test Supplier");
    }
    private static void testContract(ServerPlayer p) {
        ContractBoard b = ContractBoard.get(p.server);
        ContractBoard.Contract c = new ContractBoard.Contract();
        c.id = b.nextId++; c.kind = ContractBoard.BID; c.state = ContractBoard.S_AWARDED; c.item = "minecraft:iron_ingot"; c.qty = 32; c.minGrade = -1;
        c.issuer = "greenfield_farms"; c.budget = 6000; c.winBid = 5000; c.winner = p.getUUID(); c.winnerName = p.getGameProfile().getName();
        c.deliverBy = Bank.now(p.server) + 3 * ContractBoard.DAY; c.closeAt = Bank.now(p.server);
        b.contracts.add(c); b.setDirty();
        Bank.give(p, new ItemStack(Prices.item("minecraft:iron_ingot"), 32));
        p.sendSystemMessage(Component.literal("test contract #" + c.id + ": 32 iron ingots, pays $5,000"));
    }
}
