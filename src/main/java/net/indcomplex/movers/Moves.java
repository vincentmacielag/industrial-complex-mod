/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.movers;

import net.indcomplex.IndComplex;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.economy.Bank;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.property.Claim;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** Hire, cancel, pick up, deliver. Every change goes through {@link Tx}. All on the server thread. */
public final class Moves {
    private Moves() {}

    // ---------------------------------------------------------------- hire and cancel
    static CompoundTag job(CompoundTag state, int id) {
        for (var t : Store.jobs(state)) if (((CompoundTag) t).getInt("id") == id) return (CompoundTag) t;
        return null;
    }

    /** Why the claim cannot be sold or handed over: a move is waiting for pickup. */
    static String busy(MinecraftServer s, Claim c) {
        String ref = Survey.claimRef(c);
        for (var t : Store.jobs(Store.state(s))) {
            CompoundTag j = (CompoundTag) t;
            if (ref.equals(j.getString("from")) || ref.equals(j.getString("to"))) return "Cancel your movers first.";
        }
        return null;
    }

    /** Null = hired. ticked = the unit keys to take. */
    static String hire(MinecraftServer s, UUID hirer, Claim from, Claim to, Set<String> ticked) {
        if (!Survey.may(s, hirer, from) || !Survey.may(s, hirer, to)) return "Only the owner can hire movers (for company property, the company's Owner).";
        if (from == to) return "Pick another property to move to.";
        if (!Survey.ownerKey(from).equals(Survey.ownerKey(to))) return "Nothing moves between personal and company property.";
        String why = Survey.notReady(from) != null ? Survey.notReady(from) : Survey.notReady(to);
        if (why != null) return "Not yet: " + why + ".";
        if (to.kind == Claim.Kind.DEED) return "Wilderness land has no building: hire to another property, or use Set down here from the truck.";
        for (var t : Store.jobs(Store.state(s))) {
            CompoundTag j = (CompoundTag) t;
            if (j.getUUID("hirer").equals(hirer)) return "You already have movers waiting. One job at a time.";
        }
        if (busy(s, from) != null || busy(s, to) != null) return "Movers are already booked for that property.";
        String held = net.indcomplex.landsale.Busy.why(from) != null ? net.indcomplex.landsale.Busy.why(from) : net.indcomplex.landsale.Busy.why(to);
        if (held != null) return held;
        if (!Survey.ready(s.overworld(), from) || !Survey.ready(s.overworld(), to)) return "Checking... try again in a moment.";
        List<CompoundTag> units = chosen(Survey.scan(s, from, hirer), ticked);
        if (units.isEmpty()) return "Nothing ticked that the movers can take.";
        BlockPos a = from.center(0), b = to.center(0);
        long[] price = Survey.price(units, Math.sqrt(a.distSqr(b)));
        String account = Survey.ownerKey(from);
        long have = Tx.balance(s, account);
        if (have < price[0]) return "Not enough money: the movers cost " + money(price[0]) + ".";
        CompoundTag after = Store.state(s).copy();
        CompoundTag j = new CompoundTag();
        int id = after.getInt("nextId") + 1;
        after.putInt("nextId", id);
        j.putInt("id", id);
        j.putUUID("hirer", hirer);
        j.putString("ownerKey", account);
        j.putString("from", Survey.claimRef(from));
        j.putString("to", Survey.claimRef(to));
        ListTag keys = new ListTag();
        for (CompoundTag u : units) keys.add(net.minecraft.nbt.StringTag.valueOf(u.getString("key")));
        j.put("ticked", keys);
        j.putLong("fee", price[0]);
        j.putLong("readyAt", s.overworld().getGameTime() + price[1] * 20);
        Store.jobs(after).add(j);
        if (!Tx.run(s, List.of(Tx.money(account, have - price[0], "Movers")), after)) return reason(s);
        return null;
    }

    private static String reason(MinecraftServer s) { String b = Tx.blocked(s); return b != null ? b : "The movers could not start. Nothing was charged."; }

    static String money(long v) { return "$" + String.format("%,d", v); }

    /** Full refund, to the account that paid; a closed company's goes to whoever hired. */
    static boolean cancel(MinecraftServer s, int id) {
        CompoundTag after = Store.state(s).copy();
        CompoundTag j = job(after, id);
        if (j == null) return false;
        String account = j.getString("ownerKey");
        if (account.startsWith("biz:") && !net.indcomplex.business.BizData.get(s).biz.containsKey(account.substring(4))) account = "p:" + j.getUUID("hirer");
        Store.jobs(after).remove(j);
        return Tx.run(s, List.of(Tx.money(account, Tx.balance(s, account) + j.getLong("fee"), "Movers refund")), after);
    }

    /** The ticked units that can still go; a linked group goes whole. */
    static List<CompoundTag> chosen(List<Survey.Found> found, Set<String> ticked) {
        Set<Integer> groups = new HashSet<>();
        for (Survey.Found f : found) if (ticked.contains(f.key()) && f.stay == null) groups.add(f.group);
        List<CompoundTag> out = new ArrayList<>();
        for (Survey.Found f : found) if (groups.contains(f.group) && f.stay == null) out.add(f.unit);
        return out;
    }

    /** A company that closed: its load on the truck passes to whoever hired. */
    static void inherit(MinecraftServer s) {
        var biz = net.indcomplex.business.BizData.get(s).biz;
        CompoundTag after = null;
        var truck = Store.truck(Store.state(s));
        for (int i = 0; i < truck.size(); i++) {
            CompoundTag u = truck.getCompound(i);
            String key = u.getString("ownerKey");
            if (!key.startsWith("biz:") || biz.containsKey(key.substring(4))) continue;
            if (after == null) after = Store.state(s).copy();
            Store.truck(after).getCompound(i).putString("ownerKey", "p:" + u.getUUID("hirer"));
        }
        if (after != null) Tx.run(s, List.of(), after);
    }

    // ---------------------------------------------------------------- pickup
    /** False: not now (chunks loading, server saving): try again. */
    static boolean pickup(MinecraftServer s, int id) {
        ServerLevel lv = s.overworld();
        CompoundTag j = job(Store.state(s), id);
        if (j == null) return true;
        Claim from = Survey.claim(s, j.getString("from")), to = Survey.claim(s, j.getString("to"));
        UUID hirer = j.getUUID("hirer");
        String key = j.getString("ownerKey");
        if (!Survey.may(s, hirer, from) || !Survey.may(s, hirer, to) || !Survey.ownerKey(from).equals(key) || !Survey.ownerKey(to).equals(key)) {
            if (cancel(s, id)) { Bank.tell(s, hirer, "Movers cancelled and refunded: the property changed hands.", false); return true; }
            return false;
        }
        if (!Survey.ready(lv, from) || Tx.blocked(s) != null) return false;
        Set<String> ticked = new HashSet<>();
        for (var t : j.getList("ticked", 8)) ticked.add(t.getAsString());
        // workers and robots let go of what they are doing first, so what travels is what they really hold
        for (CompoundTag u : chosen(Survey.scan(s, from, hirer), ticked)) {
            if (!u.hasUUID("id")) continue;
            Entity e = lv.getEntity(u.getUUID("id"));
            if (e instanceof IndustrialNpc w) w.order.gone();
            else if (e instanceof AutomatonEntity a) a.moveRelease();
        }
        for (var p : s.getPlayerList().getPlayers()) if (p.containerMenu != p.inventoryMenu) p.closeContainer();
        List<CompoundTag> units = chosen(Survey.scan(s, from, hirer), ticked);
        if (units.isEmpty()) {
            if (cancel(s, id)) { Bank.tell(s, hirer, "Movers cancelled and refunded: there was nothing left to take.", false); return true; }
            return false;
        }
        CompoundTag after = Store.state(s).copy();
        List<CompoundTag> ops = new ArrayList<>(), rest = new ArrayList<>();
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        for (CompoundTag u : units) {
            for (BlockPos p : Survey.cellsOf(u)) { minX = Math.min(minX, p.getX()); minY = Math.min(minY, p.getY()); minZ = Math.min(minZ, p.getZ()); }
            BlockPos at = BlockPos.of(u.getLong("pos"));
            if (u.getString("kind").equals("entity")) {
                UUID e = u.getUUID("id");
                ops.add(Tx.entityGone(e, after.getCompound("gens").getInt(e.toString()) + 1));
            } else {
                // the controller, and part 0 of a storage unit, goes first
                for (var t : u.getList("cells", 10)) ops.add(Tx.air(BlockPos.of(((CompoundTag) t).getLong("p"))));
                if (u.contains("shop")) rest.add(Tx.shop(lv.dimension().location() + "|" + at.asLong(), null));
                if (u.hasUUID("lic")) rest.add(Tx.licence(Survey.licKey(lv, at), null));
                if (u.hasUUID("pad")) rest.add(Tx.pad(u.getUUID("pad"), at, false));
            }
            int uid = after.getInt("nextUid") + 1;
            after.putInt("nextUid", uid);
            CompoundTag load = u.copy();
            load.putInt("uid", uid);
            load.putInt("job", id);
            load.putString("ownerKey", key);
            load.putUUID("hirer", hirer);
            Store.truck(after).add(load);
        }
        ops.addAll(rest);
        CompoundTag meta = new CompoundTag();
        int floor = Survey.floor(s, from);
        meta.putLong("base", new BlockPos(minX, floor == Integer.MIN_VALUE ? minY : floor, minZ).asLong());
        meta.putLongArray("from", new long[0]);
        meta.putLongArray("to", new long[0]);
        meta.putString("target", j.getString("to"));
        meta.putBoolean("auto", true);
        Store.sub(after, "maps").put(String.valueOf(id), meta);
        Store.jobs(after).remove(job(after, id));
        if (!Tx.run(s, ops, after)) return false;
        Bank.tell(s, hirer, "Movers: " + units.size() + " things are on the truck.", true);
        return true;
    }

    // ---------------------------------------------------------------- where things land
    static BlockPos turn(BlockPos p, Rotation r) { return p.rotate(r); }

    static BlockState turn(BlockState st, Rotation r) {
        if (st.hasProperty(BlockStateProperties.HORIZONTAL_FACING))
            return st.setValue(BlockStateProperties.HORIZONTAL_FACING, r.rotate(st.getValue(BlockStateProperties.HORIZONTAL_FACING)));
        return st.rotate(r);
    }

    /** dst = turned(src - base) + at */
    record Xf(BlockPos base, Rotation r, BlockPos at) {
        BlockPos apply(BlockPos p) { return turn(p.subtract(base), r).offset(at); }
    }

    private static final class Placing {
        final ServerLevel lv;
        final Claim c;
        final Set<BlockPos> taken = new HashSet<>();
        /** the world does not change during one search: each spot is looked at once */
        final Map<BlockPos, Boolean> free;
        Placing(ServerLevel lv, Claim c) { this(lv, c, new HashMap<>()); }
        Placing(ServerLevel lv, Claim c, Map<BlockPos, Boolean> free) { this.lv = lv; this.c = c; this.free = free; }

        private boolean clear(BlockPos p) {
            return !taken.contains(p) && free.computeIfAbsent(p, this::open);
        }

        private boolean open(BlockPos p) {
            if (!Survey.inside(c, p) || !lv.getBlockState(p).isAir()) return false;
            for (Direction d : Direction.Plane.HORIZONTAL)
                for (int n = 1; n <= 2; n++) if (lv.getBlockState(p.relative(d, n)).getBlock() instanceof DoorBlock) return false;
            return lv.getEntitiesOfClass(LivingEntity.class, new AABB(p)).isEmpty();
        }

        /** Where this unit's cells end up, or null if it does not fit there. */
        List<BlockPos> fits(CompoundTag u, Xf x) {
            List<BlockPos> out = new ArrayList<>();
            int low = Integer.MAX_VALUE;
            for (var t : u.getList("cells", 10)) {
                BlockPos p = x.apply(BlockPos.of(((CompoundTag) t).getLong("p")));
                if (!clear(p)) return null;
                low = Math.min(low, p.getY());
                out.add(p);
            }
            if (u.getInt("facing") >= 0 && out.size() == 1 && u.getList("cells", 10).getCompound(0).getCompound("state").getString("Name").equals("indcomplex:wall_shelf")) {
                Direction back = x.r().rotate(Direction.from2DDataValue(u.getInt("facing"))).getOpposite();
                BlockPos wall = out.get(0).relative(back);
                if (lv.getBlockState(wall).isFaceSturdy(lv, wall, back.getOpposite())) return out;   // hangs on a wall
            }
            for (BlockPos p : out) {
                if (p.getY() != low) continue;
                BlockPos below = p.below();
                if (!taken.contains(below) && !lv.getBlockState(below).isFaceSturdy(lv, below, Direction.UP)) return null;
            }
            return out;
        }

        boolean standable(BlockPos p) {
            return Survey.inside(c, p) && lv.getBlockState(p).getCollisionShape(lv, p).isEmpty() && lv.getBlockState(p.above()).getCollisionShape(lv, p.above()).isEmpty()
                    && !taken.contains(p) && !taken.contains(p.above()) && (taken.contains(p.below()) || lv.getBlockState(p.below()).isFaceSturdy(lv, p.below(), Direction.UP));
        }

        BlockPos standAnywhere(int floor) {
            if (floor == Integer.MIN_VALUE) return null;
            for (int y : new int[]{floor, floor + 1})
                for (int x = c.x0; x <= c.x1; x++)
                    for (int z = c.z0; z <= c.z1; z++) { BlockPos p = new BlockPos(x, y, z); if (standable(p)) return p; }
            return null;
        }

        BlockPos standNear(BlockPos want) {
            for (int r = 0; r <= 6; r++)
                for (int dy : new int[]{0, 1, -1})
                    for (int dx = -r; dx <= r; dx++)
                        for (int dz = -r; dz <= r; dz++) {
                            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                            BlockPos p = want.offset(dx, dy, dz);
                            if (standable(p)) return p;
                        }
            return null;
        }
    }

    /** A chosen spot for each block unit that fits: uid -> transform. */
    private static Map<Integer, Xf> lay(MinecraftServer s, Claim to, List<CompoundTag> units, BlockPos base, Rotation forced) {
        ServerLevel lv = s.overworld();
        List<CompoundTag> blocks = new ArrayList<>();
        for (CompoundTag u : units) if (u.getString("kind").equals("block")) blocks.add(u);
        Map<Integer, Xf> best = new HashMap<>();
        if (blocks.isEmpty()) return best;
        int floor = Survey.floor(s, to) == Integer.MIN_VALUE ? to.center(0).getY() : Survey.floor(s, to);
        long bestScore = -1;
        Map<BlockPos, Boolean> free = new HashMap<>();
        long deadline = System.nanoTime() + 750_000_000L;   // never hold the server for long: the best spot found by then is used
        outer:
        for (Rotation r : forced != null ? new Rotation[]{forced} : Rotation.values()) {
            // the turned footprint
            int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
            for (CompoundTag u : blocks) for (BlockPos p : Survey.cellsOf(u)) {
                BlockPos q = turn(p.subtract(base), r);
                x0 = Math.min(x0, q.getX()); x1 = Math.max(x1, q.getX()); z0 = Math.min(z0, q.getZ()); z1 = Math.max(z1, q.getZ());
            }
            for (int ty : new int[]{floor, floor + 1, floor - 1}) {
                for (int tx = to.x0 - x0; tx <= to.x1 - x0; tx++)
                    for (int tz = to.z0 - z0; tz <= to.z1 - z0; tz++) {
                        Xf x = new Xf(base, r, new BlockPos(tx, ty, tz));
                        if (bestScore > 0 && System.nanoTime() > deadline) break outer;
                        Placing pl = new Placing(lv, to, free);
                        Map<Integer, Xf> got = new HashMap<>();
                        long score = 0;
                        for (CompoundTag u : blocks) {
                            List<BlockPos> cells = pl.fits(u, x);
                            if (cells == null) continue;
                            pl.taken.addAll(cells);
                            got.put(u.getInt("uid"), x);
                            int covered = 0;
                            for (BlockPos p : cells) if (!lv.canSeeSky(p.above(4))) covered++;
                            score += 1000 + covered;
                        }
                        if (score > bestScore) { bestScore = score; best = got; }
                        if (got.size() == blocks.size() && score == blocks.size() * 1000L + blocks.stream().mapToInt(u -> u.getList("cells", 10).size()).sum()) break outer;
                    }
                if (best.size() == blocks.size()) break;
            }
        }
        // the ones left over, one at a time (never one that points at another thing on the truck: its links need the shared layout)
        Placing pl = new Placing(lv, to);
        for (CompoundTag u : blocks) {
            Xf x = best.get(u.getInt("uid"));
            if (x != null) for (BlockPos p : Survey.cellsOf(u)) pl.taken.add(x.apply(p));
        }
        Rotation r = forced != null ? forced : best.isEmpty() ? Rotation.NONE : best.values().iterator().next().r();
        for (CompoundTag u : blocks) {
            if (best.containsKey(u.getInt("uid")) || !Survey.refs(u).isEmpty()) continue;
            BlockPos own = BlockPos.of(u.getLong("pos"));
            // first at the height it had, then with its lowest block on the floor (it stood on something that is not here)
            int lowest = Survey.cellsOf(u).stream().mapToInt(BlockPos::getY).min().orElse(own.getY());
            int high = own.getY() - base.getY(), ground = own.getY() - lowest;
            find:
            for (int ty : new int[]{floor + high, floor + 1 + high, floor + ground, floor + 1 + ground})
                for (int x = to.x0; x <= to.x1; x++)
                    for (int z = to.z0; z <= to.z1; z++) {
                        Xf xf = new Xf(own, r, new BlockPos(x, ty, z));
                        List<BlockPos> cells = pl.fits(u, xf);
                        if (cells == null) continue;
                        pl.taken.addAll(cells);
                        best.put(u.getInt("uid"), xf);
                        break find;
                    }
        }
        return best;
    }

    // ---------------------------------------------------------------- delivery
    /** Delivers what fits of one job's load to a claim. Returns how many things went down; -1 = not now. */
    static int deliver(MinecraftServer s, UUID who, int jobId, Claim to, Rotation forced) {
        List<CompoundTag> units = new ArrayList<>();
        for (var t : Store.truck(Store.state(s))) if (((CompoundTag) t).getInt("job") == jobId) units.add((CompoundTag) t);
        if (units.isEmpty()) return 0;
        if (!Survey.may(s, who, to) || !Survey.ownerKey(to).equals(units.get(0).getString("ownerKey")) || Survey.notReady(to) != null) return 0;
        if (!Survey.ready(s.overworld(), to) || Tx.blocked(s) != null) return -1;
        BlockPos base = BlockPos.of(Store.state(s).getCompound("maps").getCompound(String.valueOf(jobId)).getLong("base"));
        return put(s, jobId, to, units, lay(s, to, units, base, forced), null, base);
    }

    static String setDown(MinecraftServer s, UUID who, int uid, BlockPos feet, Direction look) {
        CompoundTag u = null;
        for (var t : Store.truck(Store.state(s))) if (((CompoundTag) t).getInt("uid") == uid) u = (CompoundTag) t;
        if (u == null) return "That is not on the truck.";
        ServerLevel lv = s.overworld();
        BlockPos front = feet.relative(look);
        Claim to = null;
        for (Claim c : Survey.claimsOf(s, who)) if (Survey.inside(c, front) && Survey.ownerKey(c).equals(u.getString("ownerKey"))) to = c;
        if (to == null) return "Stand on your own property and look into it.";
        if (!Survey.ready(lv, to)) return "Checking... try again in a moment.";
        int jobId = u.getInt("job");
        Set<BlockPos> waiting = new HashSet<>();
        for (var t : Store.truck(Store.state(s))) {
            CompoundTag o = (CompoundTag) t;
            if (o != u && o.getInt("job") == jobId) waiting.addAll(Survey.cellsOf(o));
        }
        for (BlockPos p : Survey.refs(u)) if (waiting.contains(p)) return "Set down the things it works with first.";
        Map<Integer, Xf> spot = new HashMap<>();
        if (u.getString("kind").equals("block")) {
            int f = u.getInt("facing");
            Rotation r = Rotation.NONE;
            if (f >= 0) for (Rotation x : Rotation.values()) if (x.rotate(Direction.from2DDataValue(f)) == look.getOpposite()) r = x;
            BlockPos own = BlockPos.of(u.getLong("pos"));
            int near = Integer.MAX_VALUE, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, low = Integer.MAX_VALUE;
            Direction side = look.getClockWise();
            for (BlockPos p : Survey.cellsOf(u)) {
                BlockPos q = turn(p.subtract(own), r);
                near = Math.min(near, q.getX() * look.getStepX() + q.getZ() * look.getStepZ());
                int a = q.getX() * side.getStepX() + q.getZ() * side.getStepZ();
                lo = Math.min(lo, a); hi = Math.max(hi, a); low = Math.min(low, q.getY());
            }
            BlockPos at = feet.relative(look, 1 - near).relative(side, -(lo + hi) / 2).above(-low);
            Xf xf = new Xf(own, r, at);
            if (new Placing(lv, to).fits(u, xf) == null) return "It does not fit there. It needs clear floor in front of you, away from doors.";
            spot.put(uid, xf);
        }
        int n = put(s, jobId, to, List.of(u), spot, front, null);
        return n == 1 ? null : n < 0 ? Tx.blocked(s) != null ? Tx.blocked(s) : "Try again in a moment." : "It does not fit there.";
    }

    private static int put(MinecraftServer s, int jobId, Claim to, List<CompoundTag> units, Map<Integer, Xf> spot, BlockPos entitySpot, BlockPos base) {
        ServerLevel lv = s.overworld();
        CompoundTag state = Store.state(s);
        CompoundTag meta = state.getCompound("maps").getCompound(String.valueOf(jobId));
        // old position -> new position, everything of this job already down and going down now
        Map<BlockPos, BlockPos> map = new HashMap<>();
        long[] from = meta.getLongArray("from"), dest = meta.getLongArray("to");
        for (int i = 0; i < from.length; i++) map.put(BlockPos.of(from[i]), BlockPos.of(dest[i]));
        Set<BlockPos> onTruck = new HashSet<>();
        for (var t : Store.truck(state)) if (((CompoundTag) t).getInt("job") == jobId) onTruck.addAll(Survey.cellsOf((CompoundTag) t));
        // drop what points at something that is not going down
        for (boolean again = true; again; ) {
            again = false;
            Set<BlockPos> going = new HashSet<>();
            for (CompoundTag u : units) if (spot.containsKey(u.getInt("uid"))) going.addAll(Survey.cellsOf(u));
            for (CompoundTag u : units) {
                if (!spot.containsKey(u.getInt("uid"))) continue;
                for (BlockPos p : Survey.refs(u)) if (onTruck.contains(p) && !going.contains(p)) { spot.remove(u.getInt("uid")); again = true; break; }
            }
        }
        Placing pl = new Placing(lv, to);
        for (CompoundTag u : units) {
            Xf x = spot.get(u.getInt("uid"));
            if (x == null) continue;
            for (BlockPos p : Survey.cellsOf(u)) { map.put(p, x.apply(p)); pl.taken.add(x.apply(p)); }
        }
        Xf shared = spot.isEmpty() ? null : spot.values().iterator().next();
        // workers and robots
        Map<Integer, BlockPos> stand = new HashMap<>();
        for (CompoundTag u : units) {
            if (!u.getString("kind").equals("entity")) continue;
            boolean waits = false;
            for (BlockPos p : Survey.refs(u)) if (onTruck.contains(p) && !map.containsKey(p)) waits = true;
            if (waits) continue;
            BlockPos want = entitySpot != null ? entitySpot : shared != null ? shared.apply(BlockPos.of(u.getLong("pos"))) : null;
            if (want == null || !Survey.inside(to, want)) {
                int fl = Survey.floor(s, to);
                want = map.isEmpty() ? to.center(fl == Integer.MIN_VALUE ? 0 : fl) : map.values().iterator().next();
            }
            BlockPos at = pl.standNear(want);
            if (at == null && entitySpot == null) at = pl.standAnywhere(Survey.floor(s, to));
            if (at != null) { pl.taken.add(at); pl.taken.add(at.above()); }   // one body per spot
            if (at != null) stand.put(u.getInt("uid"), at);
        }
        if (spot.isEmpty() && stand.isEmpty()) return 0;

        CompoundTag after = state.copy();
        List<CompoundTag> ops = new ArrayList<>(), rest = new ArrayList<>();
        var blocks = lv.holderLookup(Registries.BLOCK);
        Set<Integer> gone = new HashSet<>();
        for (CompoundTag u : units) {
            int uid = u.getInt("uid");
            Xf x = spot.get(uid);
            if (x != null) {
                BlockPos at = x.apply(BlockPos.of(u.getLong("pos")));
                for (var t : u.getList("cells", 10)) {
                    CompoundTag cell = (CompoundTag) t;
                    BlockPos p = x.apply(BlockPos.of(cell.getLong("p")));
                    BlockState st = turn(NbtUtils.readBlockState(blocks, cell.getCompound("state")), x.r());
                    CompoundTag be = cell.contains("be") ? cell.getCompound("be").copy() : null;
                    if (be != null) {
                        be.putInt("x", p.getX()); be.putInt("y", p.getY()); be.putInt("z", p.getZ());
                        if (cell.getBoolean("part")) { be.putInt("cx", at.getX() - p.getX()); be.putInt("cy", at.getY() - p.getY()); be.putInt("cz", at.getZ() - p.getZ()); }
                        for (String k : new String[]{"src", "tgt"}) relink(be, k, map);
                    }
                    ops.add(Tx.cell(p, st, be));
                }
                if (u.contains("shop")) {
                    CompoundTag r = u.getCompound("shop").copy();
                    r.putLong("pos", at.asLong());
                    r.putString("dim", lv.dimension().location().toString());
                    rest.add(Tx.shop(lv.dimension().location() + "|" + at.asLong(), r));
                }
                if (u.hasUUID("lic")) rest.add(Tx.licence(Survey.licKey(lv, at), u.getUUID("lic")));
                if (u.hasUUID("pad")) rest.add(Tx.pad(u.getUUID("pad"), at, true));
                gone.add(uid);
            } else if (stand.containsKey(uid)) {
                BlockPos at = stand.get(uid);
                UUID id = u.getUUID("id");
                CompoundTag n = u.getCompound("nbt").copy();
                ListTag pos = new ListTag();
                for (double d : new double[]{at.getX() + .5, at.getY(), at.getZ() + .5}) pos.add(net.minecraft.nbt.DoubleTag.valueOf(d));
                n.put("Pos", pos);
                for (String k : new String[]{"a", "b", "dock", "autoAt", "Machine", "Src", "Dst", "From", "HiredAt"}) relink(n, k, map);
                for (String k : new String[]{"home", "Home"}) if (n.contains(k)) n.putLong(k, map.getOrDefault(BlockPos.of(n.getLong(k)), at).asLong());
                if (n.contains("machines")) {
                    ListTag l = new ListTag();
                    for (var t : n.getList("machines", 4)) {
                        BlockPos m = map.get(BlockPos.of(((LongTag) t).getAsLong()));
                        if (m != null) l.add(LongTag.valueOf(m.asLong()));
                    }
                    n.put("machines", l);
                }
                n.remove("orderJob");
                n.remove("trueLevel");   // indicating does not survive a move
                if (n.contains("LastPay")) n.putLong("LastPay", Bank.day(s));   // the days on the truck are not billed
                ops.add(Tx.entityPut(id, after.getCompound("gens").getInt(id.toString()) + 1, n));
                gone.add(uid);
            }
        }
        ops.addAll(rest);
        ListTag truck = Store.truck(after);
        truck.removeIf(t -> gone.contains(((CompoundTag) t).getInt("uid")));
        CompoundTag maps = Store.sub(after, "maps");
        if (truck.stream().noneMatch(t -> ((CompoundTag) t).getInt("job") == jobId)) maps.remove(String.valueOf(jobId));
        else {
            CompoundTag m = maps.getCompound(String.valueOf(jobId));
            m.putLongArray("from", map.keySet().stream().mapToLong(BlockPos::asLong).toArray());
            m.putLongArray("to", map.keySet().stream().mapToLong(p -> map.get(p).asLong()).toArray());
            m.putBoolean("auto", false);
        }
        if (!Tx.run(s, ops, after)) return -1;
        net.indcomplex.orders.OrderManager.get(s).moved(map);   // orders keep using the same crate at its new place
        return gone.size();
    }

    private static void relink(CompoundTag n, String k, Map<BlockPos, BlockPos> map) {
        if (!n.contains(k)) return;
        BlockPos to = map.get(BlockPos.of(n.getLong(k)));
        if (to == null) n.remove(k);   // it stayed behind
        else n.putLong(k, to.asLong());
    }
}
