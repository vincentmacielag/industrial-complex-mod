/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.campus.Account;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.compound.Mannable;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Days;
import net.indcomplex.fort.FortData;
import net.indcomplex.fort.FortGrid;
import net.indcomplex.fort.FortOrders;
import net.indcomplex.fortify.Emplaced;
import net.indcomplex.fortify.Fortify;
import net.indcomplex.fortify.Gun;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.garrison.HiredGuard;
import net.indcomplex.hq.Outcome;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.sentry.SentryBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Mounted weapons and sentries on designated spots (DESIGN_BASE.md 5). A bought weapon is one line in {@link BaseData#mounts}: WAITING (paid, can be
 * paid back) until it is placed, STANDING afterwards. Nothing is loaded for it and no block is ever overwritten.
 */
public final class Mounts {
    private Mounts() {}
    /** Installed or waiting on one site through this service. */
    public static final int MAX_GUNS = 8, MAX_SENTRIES = 12, MAX_BIG = 2;
    static final String FAR = "Far away: go there", BLOCKED = "Blocked by your blocks", DAMAGED = "Building is damaged", GONE = "Destroyed or taken away. Install a new one.",
            BUILDING_YET = "Installed when the building is finished", NEAR = "Installed when you are near", CHANGED = "The price changed. Look at the new price and press again.";
    /** lines looked at and weapons placed per second over the whole server */
    private static final int LOOK = 20, PLACE = 2;
    private static final String TAG = "indc_mount:";

    // ------------------------------------------------------------------ the buildings, from saved records
    private enum Stand { GONE, BUILDING, STANDING }

    private static ConstructData.Site built(MinecraftServer s, String building) {
        if (building.startsWith("b:")) for (ConstructData.Site b : ConstructData.get(s.overworld()).sites.values())
            if (building.equals(key(b))) return b;
        return null;
    }
    /** The building key of a Builders order, as BaseSpots makes it. */
    public static String key(ConstructData.Site b) { return BaseSpots.keyOf(b); }
    public static String key(FortData.Item it) { return "f:" + it.cellX + "," + it.cellZ; }

    private record Piece(FortData.Order order, FortData.Item item) {}
    private static Piece fort(MinecraftServer s, String building) {
        if (building.startsWith("f:")) for (FortData.Order o : FortData.get(s.overworld()).orders.values()) for (FortData.Item it : o.items)
            if (it.choice != FortGrid.Choice.NONE && (it.built || o.state == FortData.State.BUILDING) && building.equals(key(it))) return new Piece(o, it);
        return null;
    }
    private static Stand stand(MinecraftServer s, String building) {
        ConstructData.Site b = built(s, building);
        if (b != null) return b.done ? Stand.STANDING : Stand.BUILDING;
        Piece f = fort(s, building);
        return f == null ? Stand.GONE : f.item.built ? Stand.STANDING : Stand.BUILDING;
    }

    private static List<BaseSpot> planned(ServerPlayer p, String building) {
        ConstructData.Site b = built(p.server, building);
        Piece f = b == null ? fort(p.server, building) : null;
        UUID owner = b != null ? b.owner : f != null ? f.order.owner : null;
        if (!p.getUUID().equals(owner)) return List.of();
        BlockPos mid = b != null ? new BlockPos(b.cx, b.floorY, b.cz) : new BlockPos(f.item.cellX * FortGrid.CELL + FortGrid.MID, f.item.floorY, f.item.cellZ * FortGrid.CELL + FortGrid.MID);
        GuardSites.Site site = GuardSites.at(p.server, p.getUUID(), mid);
        if (site == null) return List.of();
        boolean was = b != null ? b.done : f.item.built;
        try {
            if (b != null) b.done = true; else f.item.built = true;
            return BaseSpots.of(p.server, site).stream().filter(x -> x.building().equals(building)).toList();
        } finally {
            if (b != null) b.done = was; else f.item.built = was;
        }
    }

    private static Map<BlockPos, BlockState> recorded(MinecraftServer s, BaseSpot spot) {
        Map<BlockPos, BlockState> out = new HashMap<>();
        ConstructData.Site b = built(s, spot.building());
        if (b != null) { for (int i = 0; i < Math.min(b.pos.size(), b.state.size()); i++) if (!b.state.get(i).isAir()) out.put(b.pos.get(i), b.state.get(i)); }
        else if (spot.building().startsWith("f:")) {
            BlockPos a = spot.at();
            for (FortOrders.Finished f : FortOrders.finished(s.overworld(), a.getX() - 8, a.getZ() - 8, a.getX() + 8, a.getZ() + 8)) out.putAll(f.solid());
        }
        return out;
    }

    // ------------------------------------------------------------------ the world, loaded chunks only
    private static boolean loaded(ServerLevel lv, BlockPos at, SpotKind k) {
        return ChunkGate.has(lv, at) && (k != SpotKind.MOUNT || lv.areEntitiesLoaded(ChunkPos.asLong(at)));   // a gun is an entity and comes later than its chunk
    }
    /** The gun or sentry in this cell, whoever put it there; null = none. Ask only when loaded. */
    private static CompoundDevice thing(ServerLevel lv, BlockPos at, SpotKind k) {
        if (k == SpotKind.SENTRY) return lv.getBlockEntity(at) instanceof SentryBE be ? be : null;
        for (Emplaced e : lv.getEntitiesOfClass(Emplaced.class, new AABB(at))) if (e.isAlive() && e.blockPosition().equals(at)) return e;
        return null;
    }
    /** "" = a weapon can go here now. Never moves a block out of the way. */
    private static String blocked(ServerLevel lv, BaseSpot spot, Map<BlockPos, BlockState> record) {
        BlockPos at = spot.at();
        BlockState here = lv.getBlockState(at), up = lv.getBlockState(at.above()), under = lv.getBlockState(at.below());
        boolean free = here.getFluidState().isEmpty() && (spot.kind() == SpotKind.SENTRY ? here.isAir() || here.is(Blocks.SNOW) : here.getCollisionShape(lv, at).isEmpty());
        if (!free || !up.getCollisionShape(lv, at.above()).isEmpty()) return BLOCKED;
        if (!under.isFaceSturdy(lv, at.below(), Direction.UP) && foot(lv, spot) == null) return DAMAGED;
        int all = 0, left = 0;
        for (var e : record.entrySet()) {
            BlockPos q = e.getKey();
            if (Math.abs(q.getX() - at.getX()) > 3 || Math.abs(q.getY() - at.getY()) > 3 || Math.abs(q.getZ() - at.getZ()) > 3 || !ChunkGate.has(lv, q)) continue;
            all++;
            if (lv.getBlockState(q).getBlock() == e.getValue().getBlock()) left++;
        }
        return left * 10 < all * 6 ? DAMAGED : "";
    }
    static boolean halfSlab(BlockState s) { return s.getBlock() instanceof SlabBlock && s.getValue(SlabBlock.TYPE) == SlabType.BOTTOM; }
    static boolean post(BlockState s) { return s.getBlock() instanceof WallBlock || s.getBlock() instanceof IronBarsBlock; }
    /** What is set under a sentry on a wall without a full top: the wall's own half slab made whole, or a block on its post or bars where nothing is. Null = not needed or not possible. It stays when the sentry goes. */
    static BlockState foot(ServerLevel lv, BaseSpot spot) {
        if (spot.kind() != SpotKind.SENTRY || !BaseSpot.idOf(spot.key()).startsWith("top")) return null;
        BlockPos q = spot.at().below();
        BlockState s = lv.getBlockState(q);
        if (halfSlab(s)) return s.getFluidState().isEmpty() ? s.setValue(SlabBlock.TYPE, SlabType.DOUBLE) : null;
        return (s.isAir() || s.is(Blocks.SNOW)) && post(lv.getBlockState(q.below())) ? Blocks.POLISHED_ANDESITE.defaultBlockState() : null;
    }
    /** A line that still uses up its spot and the limit: a waiting one, or one whose weapon is not known to be gone. */
    private static boolean holds(ServerLevel lv, BaseData.Mount m) {
        return m.state == BaseData.Mount.State.WAITING || m.weapon.spot == null || !loaded(lv, m.at, m.weapon.spot) || thing(lv, m.at, m.weapon.spot) != null;
    }

    /** What one spot shows. states: free, blocked, far, waiting, standing, destroyed. */
    private record Look(String state, String why, CompoundDevice thing) {}
    private static Look look(MinecraftServer s, BaseSpot spot, BaseData.Mount m, Map<String, Map<BlockPos, BlockState>> records) {
        ServerLevel lv = s.overworld();
        if (m != null && m.state == BaseData.Mount.State.WAITING) return new Look("waiting", m.why, null);
        BlockPos at = m == null ? spot.at() : m.at;
        if (!loaded(lv, at, spot.kind()) || !loaded(lv, spot.at(), spot.kind())) return new Look(m == null ? "far" : "standing", m == null ? FAR : "Far away: as last seen", null);
        CompoundDevice d = thing(lv, at, spot.kind());
        if (d == null && !at.equals(spot.at())) d = thing(lv, spot.at(), spot.kind());
        if (d != null) return new Look("standing", d.ammoFill() <= 0 ? "Empty" : "", d);
        String no = blocked(lv, spot, records.computeIfAbsent(spot.building(), k -> recorded(s, spot)));
        if (m != null) return new Look("destroyed", no.isEmpty() ? GONE : no, null);
        return new Look(no.isEmpty() ? "free" : "blocked", no, null);
    }

    // ------------------------------------------------------------------ buying
    /** {guns, sentries, big} on this site through this service, of everybody. */
    static int[] count(MinecraftServer s, GuardSites.Site site) {
        int[] n = new int[3];
        for (BaseData.Mount m : BaseData.get(s).mounts.values()) if (site.contains(m.at) && holds(s.overworld(), m)) add(n, m.weapon);
        return n;
    }
    private static void add(int[] n, Weapon w) { if (w.gun != null) n[0]++; else n[1]++; if (w.big()) n[2]++; }
    private static String over(int[] n) {
        return n[0] > MAX_GUNS ? "One site takes " + MAX_GUNS + " mounted weapons." : n[1] > MAX_SENTRIES ? "One site takes " + MAX_SENTRIES + " sentries."
                : n[2] > MAX_BIG ? "One site takes " + MAX_BIG + " of the biggest sentries (rapid fire and gun turrets)." : "";
    }

    /** Charges one sum and saves a waiting line per spot; "" or why nothing was bought. expect = what the screen showed, below 0 = not shown. */
    private static String buy(ServerPlayer p, Map<BaseSpot, Weapon> picks, boolean load, long expect, String reason) {
        MinecraftServer s = p.server;
        BaseData d = BaseData.get(s);
        long day = Days.of(s.overworld()), sum = 0;
        Map<Weapon, long[]> price = new HashMap<>();
        Map<String, int[]> counts = new HashMap<>();
        for (var e : picks.entrySet()) {
            BaseSpot spot = e.getKey();
            Weapon w = e.getValue();
            if (w == Weapon.SENTRY_5IN && thing(s.overworld(), spot.at(), spot.kind()) == null) { String no = room(s.overworld(), spot, p.getUUID()); if (!no.isEmpty()) return no; }
            if (w.spot != spot.kind()) return w.label + " does not fit on " + spot.label() + ".";
            BaseData.Mount old = d.mounts.get(spot.key());
            if (old != null && holds(s.overworld(), old)) return spot.label() + " already has a weapon.";
            GuardSites.Site site = GuardSites.at(s, p.getUUID(), spot.at());
            if (site == null) return "That spot is not on your land.";
            int[] n = counts.computeIfAbsent(site.key(), k -> count(s, site));
            add(n, w);
            String no = over(n);
            if (!no.isEmpty()) return no;
            long[] c = price.computeIfAbsent(w, k -> new long[]{k.price(day), k.loadPrice(day)});
            if (c[0] <= 0) return w.label + " is not sold at the moment.";
            sum += c[0] + (load ? c[1] : 0);
        }
        if (expect >= 0 && expect != sum) return CHANGED;
        Account payer = Account.charge(p, sum, reason);
        if (payer == null) return "That costs " + money(sum) + ". You can't afford it.";
        picks.forEach((spot, w) -> {
            BaseData.Mount m = new BaseData.Mount();
            m.owner = p.getUUID(); m.account = payer; m.weapon = w; m.at = spot.at(); m.facing = spot.facing();
            m.paid = price.get(w)[0]; m.paidLoad = load ? price.get(w)[1] : 0; m.why = NEAR;
            d.mounts.put(spot.key(), m);
        });
        d.setDirty();
        return "";
    }
    private static String room(ServerLevel lv, BaseSpot spot, UUID owner) {
        if (!loaded(lv, spot.at(), spot.kind())) return "The " + Weapon.SENTRY_5IN.label + " is installed when the building stands and you are there: it needs 5 x 5 free blocks.";
        String no = net.indcomplex.sentry.GunRoom.five(lv, spot.at(), owner);
        return no.isEmpty() ? "" : "Too little room for the " + Weapon.SENTRY_5IN.label + ". " + no + ".";
    }
    private static String money(long v) { return "$" + String.format("%,d", v); }

    /**
     * Weapons chosen while ordering a building (Builders app: building = "b:what@cx,cz"; Defenses screen: "f:cellX,cellZ").
     * picks: spot id -> weapon. Charged now as one sum, saved WAITING, placed when the building stands; paid back when the building is cancelled.
     * Returns "" or why nothing was bought.
     */
    public static String withBuilding(ServerPlayer p, String building, Map<String, Weapon> picks, boolean load) {
        Map<String, Weapon> full = new LinkedHashMap<>();
        picks.forEach((id, w) -> full.put(building + "/" + id, w));
        return withOrder(p, full, load, -1);
    }
    /** The same for several buildings of one order, as one payment. picks: full spot key -> weapon. */
    static String withOrder(ServerPlayer p, Map<String, Weapon> picks, boolean load, long expect) {
        if (!MilBase.on()) return MilBase.OFF;
        Map<String, List<BaseSpot>> spots = new HashMap<>();
        Map<BaseSpot, Weapon> want = new LinkedHashMap<>();
        for (var e : picks.entrySet()) {
            if (e.getValue() == null) return "No such weapon.";
            if (e.getValue() == Weapon.NONE) continue;
            BaseSpot spot = null;
            for (BaseSpot x : spots.computeIfAbsent(BaseSpot.buildingOf(e.getKey()), k -> planned(p, k))) if (x.key().equals(e.getKey())) spot = x;
            if (spot == null) return "This building has no such weapon spot.";
            want.put(spot, e.getValue());
        }
        return want.isEmpty() ? "" : buy(p, want, load, expect, "Weapons for a new building");
    }
    /**
     * The purchase screens' packet part: mounts [{spot, weapon}], load, mountPrice (the sum shown; left out = not compared).
     * spot = the id alone for a Builders order (site given), the full key "f:cellX,cellZ/id" for the Defenses screen.
     * Returns the sentence for the player, "" when no weapon was chosen.
     */
    public static String fromPacket(ServerPlayer p, ConstructData.Site site, CompoundTag t) {
        ListTag l = t.getList("mounts", Tag.TAG_COMPOUND);
        Map<String, Weapon> picks = new LinkedHashMap<>();
        if (l.size() > 64) return "";
        for (int i = 0; i < l.size(); i++) {
            Weapon w = Weapon.of(l.getCompound(i).getString("weapon"));
            if (w != Weapon.NONE) picks.put((site == null ? "" : key(site) + "/") + l.getCompound(i).getString("spot"), w);
        }
        if (picks.isEmpty()) return "";
        String no = withOrder(p, picks, t.getBoolean("load"), t.contains("mountPrice") ? t.getLong("mountPrice") : -1);
        if (!no.isEmpty()) return "The building is ordered, but not the weapons: " + no;
        long sum = 0;
        for (String k : picks.keySet()) { BaseData.Mount m = BaseData.get(p.server).mounts.get(k); if (m != null) sum += m.paid + m.paidLoad; }
        return "Weapons bought too for " + money(sum) + ": they are installed when the building stands.";
    }

    // ------------------------------------------------------------------ the page
    /** mount.buy, mount.cancel, mount.remove. */
    static Outcome act(ServerPlayer p, GuardSites.Site site, String action, CompoundTag data) {
        BaseData d = BaseData.get(p.server);
        ServerLevel lv = p.server.overworld();
        String key = data.getString("spot");
        BaseData.Mount m = d.mounts.get(key);
        if (action.equals("mount.buy")) {
            Weapon w = Weapon.of(data.getString("weapon"));
            BaseSpot spot = BaseSpots.find(p.server, site, key);
            if (spot == null) return Outcome.no("That spot is not there any more.");
            if (w == null || w == Weapon.NONE || w.spot != spot.kind()) return Outcome.no("That does not fit on this spot.");
            Look now = look(p.server, spot, m, new HashMap<>());
            if (now.state.equals("waiting")) return Outcome.no("A weapon for this spot is already paid and waits.");
            if (now.state.equals("standing")) return Outcome.no("A weapon already stands there. Remove it first.");
            if (now.state.equals("far")) return Outcome.no(FAR + ".");
            if (now.state.equals("blocked") || now.state.equals("destroyed") && !now.why.equals(GONE)) return Outcome.no(now.why + ". Clear or repair the spot first.");
            String no = buy(p, Map.of(spot, w), data.getBoolean("load"), data.getLong("price"), "Installed: " + w.label);
            if (!no.isEmpty()) return Outcome.no(no);
            BaseData.Mount bought = d.mounts.get(key);
            return Outcome.yes(place(lv, spot, bought) ? w.label + " installed on " + spot.label() + "." : w.label + " paid. " + bought.why + ".");
        }
        if (action.equals("mount.load")) {
            BaseSpot spot = BaseSpots.find(p.server, site, key);
            if (spot == null || spot.kind() != SpotKind.MOUNT && spot.kind() != SpotKind.SENTRY) return Outcome.no("That spot is not there any more.");
            if (!loaded(lv, spot.at(), spot.kind())) return Outcome.no(FAR + ".");
            CompoundDevice t = thing(lv, spot.at(), spot.kind());
            if (t == null) return Outcome.no("No weapon stands there.");
            if (!p.getUUID().equals(t.owner())) return Outcome.no("That belongs to somebody else.");
            Weapon w = of(t);
            int n = refill(t, w);
            if (n <= 0) return Outcome.no("It has no room for more ammo.");
            long cost = w.loadPrice(Days.of(lv)) / w.load * n;
            if (cost <= 0 || cost != data.getLong("price")) return Outcome.no(CHANGED);
            Account payer = Account.charge(p, cost, "Ammo: " + w.label);
            if (payer == null) return Outcome.no("That costs " + money(cost) + ". You can't afford it.");
            int in = t.addAmmo(item(w.ammoId()), n);
            if (in < n) payer.refund(p.server, cost / n * (n - in), "Ammo that did not fit");
            return Outcome.yes(w.label + " loaded for " + money(cost / n * in) + ".");
        }
        if (m == null || !site.contains(m.at)) return Outcome.no("Nothing was installed on that spot by this service.");
        if (!m.owner.equals(p.getUUID()) && !landOwner(lv, m.at, p.getUUID())) return Outcome.no("That belongs to somebody else.");
        if (action.equals("mount.cancel")) {
            if (m.state != BaseData.Mount.State.WAITING) return Outcome.no("It is already installed. Use Remove: you get it back as an item.");
            long back = m.paid + m.paidLoad;
            refund(p.server, key, "Weapon order cancelled");
            return Outcome.yes("Cancelled. " + money(back) + " went back to whoever paid.");
        }
        if (action.equals("mount.remove")) {
            if (m.state == BaseData.Mount.State.WAITING) return Outcome.no("It is not installed yet. Use Cancel.");
            if (!loaded(lv, m.at, m.weapon.spot)) return Outcome.no(FAR + " to remove it.");
            CompoundDevice t = thing(lv, m.at, m.weapon.spot);
            if (t != null) {
                // the weapon goes to the one it belongs to, also when the land owner takes it down
                ServerPlayer to = t.owner() == null || t.owner().equals(p.getUUID()) ? p : p.server.getPlayerList().getPlayer(t.owner());
                if (to == null) return Outcome.no("Its owner is offline and would lose it. Try again when he is here.");
                if (t instanceof Emplaced e) {
                    if (!e.getPassengers().isEmpty()) return Outcome.no("Somebody is using it.");
                    e.setCrew(null);
                    e.pickUp(to);
                    if (!e.isRemoved()) return Outcome.no("It can't be taken down now.");
                } else if (t instanceof SentryBE be) be.pickUp(to);
            }
            d.mounts.remove(key);
            d.setDirty();
            return Outcome.yes(t == null ? "The spot is free again." : m.weapon.label + " taken down, with its ammo.");
        }
        return Outcome.no("Unknown order.");
    }
    /** Ammo items a paid load puts in now: the first load, or what still fits. */
    private static int refill(CompoundDevice t, Weapon w) { return w == Weapon.NONE ? 0 : Math.min(w.load, t.ammoSpace(item(w.ammoId()))); }
    private static boolean landOwner(ServerLevel lv, BlockPos at, UUID who) {
        Claim c = PropertyData.get(lv).claimAt(at.getX(), at.getZ());
        return c != null && who.equals(c.owner);
    }

    /** Takes the line out first, then pays its account back. */
    private static void refund(MinecraftServer s, String key, String why) {
        BaseData d = BaseData.get(s);
        BaseData.Mount m = d.mounts.get(key);
        if (m == null || m.state != BaseData.Mount.State.WAITING) return;
        d.mounts.remove(key);
        d.setDirty();
        m.account.refund(s, m.paid + m.paidLoad, why);
        ServerPlayer p = s.getPlayerList().getPlayer(m.owner);
        if (p != null) p.sendSystemMessage(Component.literal("[Base] " + why + ": " + m.weapon.label + ", " + money(m.paid + m.paidLoad) + " back."));
    }
    public static void cancelled(MinecraftServer s, String building) {
        for (String k : new ArrayList<>(BaseData.get(s).mounts.keySet())) if (BaseSpot.buildingOf(k).equals(building)) refund(s, k, "Building cancelled");
    }

    // ------------------------------------------------------------------ installing
    private static int turn;

    /** Once a second: places waiting weapons in loaded chunks, never over a block; refunds the ones whose building is gone. */
    static void tick(MinecraftServer s) {
        BaseData d = BaseData.get(s);
        if (d.mounts.isEmpty()) return;
        ServerLevel lv = s.overworld();
        List<String> keys = new ArrayList<>(d.mounts.keySet());
        int placed = 0;
        for (int i = 0; i < Math.min(LOOK, keys.size()) && placed < PLACE; i++) {
            String key = keys.get(Math.floorMod(turn++, keys.size()));
            BaseData.Mount m = d.mounts.get(key);
            if (m == null) continue;
            Stand st = stand(s, BaseSpot.buildingOf(key));
            if (m.state == BaseData.Mount.State.STANDING) {
                if (st == Stand.GONE) { d.mounts.remove(key); d.setDirty(); }
                continue;
            }
            if (st == Stand.GONE) { refund(s, key, "The building is gone"); continue; }
            if (!GuardSites.owns(lv, m.at, m.owner)) { refund(s, key, "The land is not yours any more"); continue; }
            if (st == Stand.BUILDING) { why(d, m, BUILDING_YET); continue; }
            if (!loaded(lv, m.at, m.weapon.spot)) { why(d, m, NEAR); continue; }
            GuardSites.Site site = GuardSites.at(s, m.owner, m.at);
            BaseSpot spot = site == null ? null : BaseSpots.find(s, site, key);
            if (spot == null || spot.kind() != m.weapon.spot) { refund(s, key, "The spot is not there any more"); continue; }
            if (!loaded(lv, spot.at(), spot.kind())) { why(d, m, NEAR); continue; }
            if (place(lv, spot, m)) placed++;
        }
    }
    private static void why(BaseData d, BaseData.Mount m, String w) { if (!m.why.equals(w)) { m.why = w; d.setDirty(); } }

    /** Places one waiting weapon and marks it STANDING in the same call; false = it still waits and says why. */
    private static boolean place(ServerLevel lv, BaseSpot spot, BaseData.Mount m) {
        BaseData d = BaseData.get(lv.getServer());
        if (m == null || m.state != BaseData.Mount.State.WAITING) return false;
        BlockPos at = spot.at();
        CompoundDevice there = thing(lv, at, spot.kind());
        boolean ours = there instanceof Emplaced e && e.getTags().contains(TAG + spot.key()) && m.owner.equals(e.owner());
        if (!ours) {
            if (there != null) { why(d, m, "Another weapon stands on the spot"); return false; }
            String no = blocked(lv, spot, recorded(lv.getServer(), spot));
            if (!no.isEmpty()) { why(d, m, no); return false; }
            int load = m.paidLoad > 0 ? m.weapon.load : 0;
            String link = link(lv, m.owner, at);
            if (m.weapon.gun != null) {
                if (!Fortify.install(m.weapon.gun, lv, at, spot.facing(), m.owner, item(m.weapon.ammoId()), load, link, TAG + spot.key(), !sees(lv, spot))) { why(d, m, NEAR); return false; }
            } else {
                if (!(item(m.weapon.itemId()) instanceof BlockItem b)) return false;
                BlockState st = b.getBlock().defaultBlockState();
                if (m.weapon == Weapon.SENTRY_5IN) { String big = room(lv, spot, m.owner); if (!big.isEmpty()) { why(d, m, big); return false; } }
                BlockState foot = lv.getBlockState(at.below()).isFaceSturdy(lv, at.below(), Direction.UP) ? null : foot(lv, spot);
                if (!lv.isUnobstructed(st, at, CollisionContext.empty()) || foot != null && !lv.isUnobstructed(foot, at.below(), CollisionContext.empty())) { why(d, m, "Somebody stands on the spot"); return false; }
                if (foot != null) lv.setBlock(at.below(), foot, 3);
                if (!lv.setBlock(at, st, 3) || !(lv.getBlockEntity(at) instanceof SentryBE be)) return false;
                be.install(m.owner, spot.facing(), link);
                if (load > 0) be.addAmmo(item(m.weapon.ammoId()), load);
            }
        }
        m.state = BaseData.Mount.State.STANDING; m.at = at; m.facing = spot.facing(); m.why = "";
        d.setDirty();
        return true;
    }
    /** Does a barrel without a stand (0.95 high) clear the building's own parapet: level on the ground, 1 down in 4 from a tower? If not the gun gets a stand. */
    static boolean sees(ServerLevel lv, BaseSpot spot) {
        BlockPos at = spot.at();
        Direction out = spot.facing();
        net.minecraft.world.phys.Vec3 eye = new net.minecraft.world.phys.Vec3(at.getX() + 0.5, at.getY() + 0.95, at.getZ() + 0.5);
        var hit = lv.clip(new net.minecraft.world.level.ClipContext(eye, eye.add(out.getStepX() * 3, spot.raised() ? -0.75 : 0, out.getStepZ() * 3), net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }
    private static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)); }

    /** The link of the owner's devices on this land, "" = none is linked. */
    private static String link(ServerLevel lv, UUID owner, BlockPos at) {
        GuardSites.Site site = GuardSites.at(lv.getServer(), owner, at);
        if (site != null) for (CompoundDevice d : Compounds.owned(lv, owner)) if (!d.linkId().isEmpty() && site.contains(d.devicePos())) return d.linkId();
        return "";
    }

    // ------------------------------------------------------------------ for the screens
    private static ListTag shop = new ListTag();
    private static long shopAt = Long.MIN_VALUE;
    private static MinecraftServer shopOf;

    public static ListTag shop(MinecraftServer s) {
        long now = s.overworld().getGameTime(), day = Days.of(s.overworld());
        if (shopOf != s || now < shopAt || now - shopAt > 100) {
            ListTag out = new ListTag();
            for (Weapon w : Weapon.values()) if (w != Weapon.NONE) {
                CompoundTag c = new CompoundTag();
                c.putString("weapon", w.name()); c.putString("label", w.label); c.putString("spot", w.spot.name()); c.putLong("price", w.price(day)); c.putLong("load", w.loadPrice(day));
                c.putString("item", w.itemId()); c.putString("ammo", w.ammoId()); c.putInt("count", w.load);
                out.add(c);
            }
            shop = out; shopAt = now; shopOf = s;
        }
        return shop.copy();
    }
    public static ListTag offer(String what, int tier) {
        ListTag out = new ListTag();
        if (MilBase.on()) for (SpotTable.Local l : BaseSpots.table(what, tier)) if (l.kind() == SpotKind.MOUNT || l.kind() == SpotKind.SENTRY) out.add(offer(l.id(), l.label(), l.kind()));
        return out;
    }
    /** The same for a piece of the Defenses screen: also gun positions and the two posts of a ring gate. Wall tops are left out (one row per 8 blocks); they are bought later on the Base page. */
    public static ListTag offer(FortGrid.Choice c, String wall, int tier) {
        ListTag out = new ListTag();
        if (!MilBase.on()) return out;
        if (c == FortGrid.Choice.GUN) out.add(offer("gun", "Gun Pit", SpotKind.MOUNT));
        else if (c == FortGrid.Choice.VEHICLE_GATE || c == FortGrid.Choice.CHECKPOINT) BaseSpots.gatePosts(c, wall, tier).forEach((id, label) -> out.add(offer(id, label, SpotKind.SENTRY)));
        else return offer(BaseSpots.piece(c), tier);
        return out;
    }
    private static CompoundTag offer(String id, String label, SpotKind kind) {
        CompoundTag c = new CompoundTag();
        c.putString("id", id); c.putString("label", label); c.putString("kind", kind.name());
        return c;
    }

    /**
     * Adds to each entry of "spots": {weapon, state, why, ammo (0..100, -1 = none there), reload (price of a load now, 0 = not offered), gunner} and "shop" (see {@link #shop}).
     * Also "waiting" [{key, weapon, label, why, paid, mine}]: everything paid and not placed, also for buildings that are not finished and so not in "spots".
     */
    static void view(ServerPlayer p, GuardSites.Site site, List<BaseSpot> spots, CompoundTag t) {
        BaseData d = BaseData.get(p.server);
        Map<String, CompoundTag> rows = new HashMap<>();
        for (Tag x : t.getList("spots", Tag.TAG_COMPOUND)) rows.put(((CompoundTag) x).getString("key"), (CompoundTag) x);
        Map<String, Map<BlockPos, BlockState>> records = new HashMap<>();
        Map<String, Long> loads = new HashMap<>();
        for (Tag x : shop(p.server)) loads.put(((CompoundTag) x).getString("weapon"), ((CompoundTag) x).getLong("load"));
        for (BaseSpot spot : spots) {
            CompoundTag c = rows.get(spot.key());
            if (c == null || spot.kind() != SpotKind.MOUNT && spot.kind() != SpotKind.SENTRY) continue;
            BaseData.Mount m = d.mounts.get(spot.key());
            Look l = look(p.server, spot, m, records);
            c.putString("state", l.state); c.putString("why", l.why);
            Weapon w = l.thing == null ? m == null ? Weapon.NONE : m.weapon : of(l.thing);
            c.putString("weapon", w.name()); c.putString("weaponLabel", w.label);
            c.putInt("ammo", l.thing == null ? -1 : Math.round(l.thing.ammoFill() * 100));
            c.putLong("reload", l.thing != null && w != Weapon.NONE && l.thing.ammoFill() <= 0.5f && p.getUUID().equals(l.thing.owner()) ? loads.getOrDefault(w.name(), 0L) / w.load * refill(l.thing, w) : 0);
            c.putString("gunner", l.thing instanceof Mannable g && g.crew() != null ? g.crew().getName().getString() : "");
            c.putBoolean("service", m != null);   // false: placed by hand, Remove is not offered
        }
        ListTag waiting = new ListTag();
        d.mounts.forEach((k, m) -> {
            if (m.state != BaseData.Mount.State.WAITING || !site.contains(m.at)) return;
            CompoundTag c = new CompoundTag();
            c.putString("key", k); c.putString("weapon", m.weapon.name()); c.putString("label", m.weapon.label); c.putString("why", m.why); c.putLong("paid", m.paid + m.paidLoad); c.putBoolean("mine", m.owner.equals(p.getUUID()));
            waiting.add(c);
        });
        t.put("waiting", waiting);
        t.put("shop", shop(p.server));
    }
    private static Weapon of(CompoundDevice d) {
        if (d instanceof Emplaced e) { for (Weapon w : Weapon.values()) if (w.gun == e.gun()) return w; }
        else for (Weapon w : Weapon.values()) if (w.spot == SpotKind.SENTRY && w.item.equals(d.kind())) return w;
        return Weapon.NONE;
    }

    // ------------------------------------------------------------------ gunners
    /** The gun standing on this mount, for a gunner; null while none stands or its chunk is not loaded. */
    public static BlockPos gunAt(MinecraftServer s, BaseSpot spot) {
        if (spot == null || spot.kind() != SpotKind.MOUNT || !loaded(s.overworld(), spot.at(), SpotKind.MOUNT)) return null;
        CompoundDevice d = thing(s.overworld(), spot.at(), SpotKind.MOUNT);
        return d == null ? null : d.devicePos();
    }
    /**
     * The Defenses buttons "man the guns" and "post the guards": free guards get the empty mounts (kind MOUNT) or guard posts (kind GUARD) as their saved post.
     * Used guards are taken out of the list; returns how many were sent.
     */
    public static int fill(ServerPlayer p, List<HiredGuard> free, SpotKind kind) {
        if (!MilBase.on()) return 0;
        BaseData d = BaseData.get(p.server);
        int n = 0;
        for (GuardSites.Site site : GuardSites.of(p.server, p.getUUID())) for (BaseSpot spot : BaseSpots.of(p.server, site)) {
            if (free.isEmpty()) return n;
            if (spot.kind() != kind || d.posts.containsKey(spot.key())) continue;
            if (kind == SpotKind.MOUNT) {
                if (gunAt(p.server, spot) == null || !(thing(p.server.overworld(), spot.at(), kind) instanceof Emplaced e) || !p.getUUID().equals(e.owner()) || e.crew() != null || e.gun() == Gun.SPIKE && e.auto()) continue;
            } else if (!loaded(p.server.overworld(), spot.at(), kind)) continue;
            HiredGuard best = null;
            for (HiredGuard g : free) if (site.contains(g.blockPosition()) && (best == null || g.blockPosition().distSqr(spot.at()) < best.blockPosition().distSqr(spot.at()))) best = g;
            if (best == null) continue;
            CompoundTag t = new CompoundTag();
            t.putString("spot", spot.key()); t.putUUID("staff", best.getUUID());
            Outcome o = Posts.act(p, site, "post.assign", t);
            if (o == null || !o.ok()) continue;
            free.remove(best);
            n++;
        }
        return n;
    }
    public static boolean posted(MinecraftServer s, UUID staff) { return BaseData.get(s).postOf(staff) != null; }
    /** Is this place held by somebody through the base page? */
    public static boolean taken(MinecraftServer s, BlockPos at) { for (BaseData.Post x : BaseData.get(s).posts.values()) if (x.at.closerThan(at, 3)) return true; return false; }
}
