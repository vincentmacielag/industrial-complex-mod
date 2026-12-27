/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Checks;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Outcome;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.heli.FlightData;
import net.indcomplex.ship.heli.Heli;
import net.indcomplex.ship.heli.PadBuy;
import net.indcomplex.ship.heli.PadJob;
import net.indcomplex.turnkey.Spots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

public final class AirSpots {
    private AirSpots() {}
    public static final String KIND = "air:";
    /** what can be put on a spot, in the order of the page */
    public static final List<String> ITEMS = List.of("radar_dish", AirDef.ARRAY_RADAR, "sam_launcher", AirDef.BATTERY, AirDef.STOLB_RADAR, AirDef.STOLB);
    /** land without a control center needs this much ground each way */
    static final int BIG = 64;
    /** how far around the hall (or the middle of the land) spots are looked for, blocks */
    private static final int LOOK = 80;
    private static final int WAIT = 1200, AGAIN = 1200, FRESH = 40;
    /** numbers kept for one holding, blocked and lost ones included; SPOTS of them are of use at a time */
    private static final int KEEP = 24;
    /** milliseconds one slice of measuring may take: natural heights are slow the first time and remembered after */
    private static final int SLICE = 30;

    /** a player waiting for the ground to be loaded and searched */
    record Look(int claim, int since, int q) {}
    static final Map<UUID, Look> LOOKS = new LinkedHashMap<>();
    /** claim -> tick of the last full search, so a full plot is not searched at every press */
    private static final Map<Integer, Integer> SEARCHED = new HashMap<>();
    private record Seen(int tick, List<PadBuy.Quote> quotes) {}
    private static final Map<Integer, Seen> SEEN = new HashMap<>();
    private static final Map<Long, int[]> FETCHED = new HashMap<>();

    static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { if (!LOOKS.isEmpty() && e.getServer().getTickCount() % 3 == 0) look(e.getServer()); });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> clear());
        Checks.add("airspots", AirSpotsCheck::run);
    }
    static void clear() { LOOKS.clear(); SEARCHED.clear(); SEEN.clear(); FETCHED.clear(); why.clear(); }

    // ------------------------------------------------------------------ the job's kind: air:<item>|<land kind>|<levelling>
    static String kind(String item, Claim.Kind land, long work) { return KIND + item + "|" + land.name() + "|" + work; }
    public static boolean ours(String kind) { return kind.startsWith(KIND); }
    private static String part(String kind, int i) { String[] s = kind.substring(KIND.length()).split("\\|"); return i < s.length ? s[i] : ""; }
    public static String item(String kind) { return part(kind, 0); }
    public static String land(String kind) { return part(kind, 1); }
    public static long work(String kind) { try { return Long.parseLong(part(kind, 2)); } catch (NumberFormatException e) { return 0; } }

    // ------------------------------------------------------------------ units
    static AirTypes.Unit unit(String item) {
        return switch (item) {
            case "radar_dish" -> AirTypes.Unit.DISH; case "sam_launcher" -> AirTypes.Unit.SAM;
            case AirDef.ARRAY_RADAR -> AirTypes.Unit.ARRAY; case AirDef.STOLB_RADAR -> AirTypes.Unit.STOLB_RADAR;
            case AirDef.STOLB -> AirTypes.Unit.STOLB; default -> AirTypes.Unit.BATTERY;
        };
    }
    static String item(AirTypes.Unit u) {
        return switch (u) {
            case DISH -> "radar_dish";
            case ARRAY -> AirDef.ARRAY_RADAR;
            case SAM -> "sam_launcher";
            case BATTERY -> AirDef.BATTERY;
            case STATION -> "radar_core";
            case STOLB_RADAR -> AirDef.STOLB_RADAR;
            case STOLB -> AirDef.STOLB;
        };
    }
    private static Block block(String item) { return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("indcomplex", item)); }
    public static String name(String item) { return block(item).getName().getString(); }
    static long list(String item) { return Prices.base("indcomplex:" + item); }
    /** List price + 10%, and always above what anybody pays for it in the next weeks: no buying here to sell it there. */
    static long price(String item) {
        MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        long day = s == null ? 0 : net.indcomplex.economy.Bank.day(s), base = list(item);
        long[] had = PRICE.get(item);
        if (had == null || had[0] != day || had[1] != base) PRICE.put(item, had = new long[]{day, base, Math.max(AirMake.ASK.getOrDefault(item, 0L), Prices.spotPrice("indcomplex:" + item, day))});
        return had[2];
    }
    private static final java.util.Map<String, long[]> PRICE = new java.util.HashMap<>();
    /** Control room things cost this many times their list price when bought and installed. */
    public static final int ROOM_FACTOR = 8;
    private static final java.util.Set<String> ROOM = java.util.Set.of("indcomplex:" + AirDef.STATION, "indcomplex:" + AirDef.WALL, "indcomplex:" + AirDef.CHAIR, "indcomplex:" + AirDef.CABINET);
    public static long roomPrice(String id, long list) { return ROOM.contains(id) ? list * ROOM_FACTOR : list; }

    /** What the screens call one unit: "Battery 2" = the second battery of the list the server sent. */
    public static String label(List<AirTypes.View> all, AirTypes.View v) {
        int n = 1;
        for (AirTypes.View o : all) { if (o.pos() == v.pos()) break; if (o.unit() == v.unit()) n++; }
        return switch (v.unit()) {
            case DISH -> "Dish "; case ARRAY -> "Array radar "; case SAM -> "SAM "; case BATTERY -> "Battery ";
            case STATION -> "Radar station "; case STOLB_RADAR -> "Stolb radar "; case STOLB -> "Stolb ";
        } + n;
    }

    /** The wall display hangs on a wall; the furnishing crew asks. */
    public static boolean hangs(Block b) { return b instanceof AirBigBlock a && a.what == AirBigBlock.What.WALL; }

    /** Ground no road, helipad or building may use: every radar and launcher that stands, one block around; five numbers = a guard's place at a door of the control center. */
    public static List<int[]> areas(MinecraftServer sv) {
        List<int[]> out = new ArrayList<>();
        ServerLevel ow = sv.overworld();
        for (AirDefData.Rec u : AirDefData.get(sv).units.values()) {
            BlockPos p = BlockPos.of(u.pos);
            if (u.unit == AirTypes.Unit.STATION) { out.add(RadarForm.ofHalf(u.half).plot(p, Direction.fromYRot(u.facing))); continue; }   // 043: the whole building
            int w = 1, d = 1;
            if (block(item(u.unit)) instanceof AirTypes.ManyCells m) {
                w = d = Math.max(m.w(), m.d());   // which way it stands is only known where it is loaded
                BlockState s = ChunkGate.has(ow, p) ? ow.getBlockState(p) : null;
                if (s != null && s.getBlock() instanceof AirBigBlock) {
                    boolean ns = s.getValue(HorizontalDirectionalBlock.FACING).getAxis() == Direction.Axis.Z;
                    w = ns ? m.w() : m.d(); d = ns ? m.d() : m.w();
                }
            }
            out.add(new int[]{p.getX() - 1, p.getZ() - 1, p.getX() + w, p.getZ() + d});
        }
        if (net.indcomplex.milbase.MilBase.on()) for (ConstructData.Site s : ConstructData.get(ow).sites.values()) if (s.done && s.what.equals(AirDef.CENTER))
            for (BlockPos p : net.indcomplex.milbase.BaseSpots.outside(s)) out.add(new int[]{p.getX() - 1, p.getZ() - 1, p.getX() + 1, p.getZ() + 1, 1});
        return out;
    }

    // ------------------------------------------------------------------ the finished pad
    static BlockState hardstandState(boolean edge) { return (edge ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.GRAY_CONCRETE).defaultBlockState(); }
    public static BlockState hardstand(int dx, int dz) { return hardstandState(Math.max(Math.abs(dx), Math.abs(dz)) == 6); }

    /** The concrete a destroyed or removed unit left on its number: the crew builds on it again. dx, dz from the middle of the spot. */
    public static boolean oldStand(BlockState s, int dx, int dz) { return Math.abs(dx) <= 6 && Math.abs(dz) <= 6 && s.equals(hardstand(dx, dz)); }
    private static String a(String name) { return ("AEIOU".indexOf(name.charAt(0)) >= 0 ? "an " : "a ") + name; }

    /** Away from the control center, else away from the middle of the land. */
    static Direction facing(ServerLevel ow, BlockPos base) {
        Claim c = PropertyData.get(ow).claimAt(base.getX(), base.getZ());
        if (c == null) return Direction.SOUTH;
        List<Claim> hold = PadBuy.holding(PropertyData.get(ow), c);
        BlockPos from = anchor(ow, hold);
        int dx = base.getX() - from.getX(), dz = base.getZ() - from.getZ();
        return Math.abs(dx) > Math.abs(dz) ? dx > 0 ? Direction.EAST : Direction.WEST : dz < 0 ? Direction.NORTH : Direction.SOUTH;
    }
    private static BlockPos origin(BlockPos base, String item, Direction f) {
        if (!(block(item) instanceof AirTypes.ManyCells m)) return base.above();
        boolean ns = f.getAxis() == Direction.Axis.Z;
        return base.offset(-(ns ? m.w() : m.d()) / 2, 1, -(ns ? m.d() : m.w()) / 2);
    }
    private static List<BlockPos> cells(BlockPos base, String item, Direction f) {
        BlockPos o = origin(base, item, f);
        return block(item) instanceof AirTypes.ManyCells m ? m.cells(o, f) : List.of(o);
    }
    /** The space the unit will fill: nobody may stand there when it is set down. */
    public static AABB room(ServerLevel ow, BlockPos base, String item) {
        List<BlockPos> c = cells(base, item, facing(ow, base));
        return AABB.encapsulatingFullBlocks(c.get(0), c.get(c.size() - 1));
    }
    /** A paid job far away: loads the ground for the crew, a few times at most. False = somebody has to go there. */
    public static boolean fetch(ServerLevel ow, BlockPos base) {
        int now = ow.getServer().getTickCount();
        int[] f = FETCHED.computeIfAbsent(base.asLong(), k -> new int[]{now - 1000, 0});
        if (now - f[0] >= 600) { if (f[1] >= 10) return false; f[0] = now; f[1]++; }
        if ((now - f[0]) % 20 == 0) near(ow, base);
        return true;
    }
    private static boolean near(ServerLevel ow, BlockPos p) { return ChunkGate.ready(ow, p.getX() - 12, p.getZ() - 12, p.getX() + 12, p.getZ() + 12); }

    /** PadJob.done for a Build whose kind starts with KIND: puts the unit on the finished pad. Not empty = could not, PadJob.fail refunds. */
    public static String delivered(MinecraftServer s, BlockPos base, String item) {
        ServerLevel ow = s.overworld();
        if (!ITEMS.contains(item)) return "nobody knows what was ordered";
        Direction f = facing(ow, base);
        BlockPos o = origin(base, item, f);
        for (BlockPos c : cells(base, item, f)) {
            BlockState there = ow.getBlockState(c);
            if (!ow.isInWorldBounds(c)) return "it does not fit in the world there";
            if (!there.isAir() && !(there.canBeReplaced() && there.getFluidState().isEmpty()))
                return there.getBlock().getName().getString() + " at " + c.toShortString() + " is in the way";
        }
        String no = AirDefServer.mayPlace(ow, o, unit(item), null);
        if (!no.isEmpty()) return no.endsWith(".") ? no.substring(0, no.length() - 1) : no;
        FlightData.Build b = FlightData.get(s).builds.get(base.asLong());
        Player by = b == null ? null : Heli.player(s, b.payer());
        if (by == null) by = FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(b == null ? new UUID(0, 42) : b.payer(), "crew"));
        Block block = block(item);
        BlockState st = block.defaultBlockState();
        if (st.hasProperty(HorizontalDirectionalBlock.FACING)) st = st.setValue(HorizontalDirectionalBlock.FACING, f);
        ow.setBlock(o, st, Block.UPDATE_ALL);
        block.setPlacedBy(ow, o, st, by, new ItemStack(block));
        if (!(block instanceof AirBigBlock)) AirDefServer.added(ow, o, unit(item));   // the big ones say so themselves
        FETCHED.remove(base.asLong());
        SEEN.clear();
        return "";
    }
    public static String finished(ServerLevel ow, BlockPos base, String item) {
        String at = "The " + name(item) + " at " + base.getX() + ", " + base.getZ() + " is ready. ";
        return at + switch (unit(item)) {
            case DISH -> "It needs power: put a generator near it or connect the land to town power.";
            case ARRAY, STOLB_RADAR -> "It runs on its own generator and looks one way. A control station can turn it.";
            case STATION -> "It needs power and a radar operator.";   // comes from the builders, not from here
            case SAM, BATTERY, STOLB -> "It is empty and on Hold: use a control station to reload it and to choose when it fires.";
        };
    }

    // ------------------------------------------------------------------ which land
    static Claim claim(MinecraftServer sv, int id) {
        PropertyData pd = PropertyData.get(sv.overworld());
        for (Claim c : pd.deeds) if (c.id == id) return c;
        for (Claim c : pd.exts) if (c.id == id) return c;
        return null;
    }
    private static ConstructData.Site hall(ServerLevel ow, List<Claim> hold) {
        for (ConstructData.Site b : ConstructData.get(ow).sites.values())
            if (b.done && !b.wall && b.what.equals(AirDef.CENTER) && hold.stream().anyMatch(h -> h.contains((b.x0b + b.x1b) / 2, (b.z0b + b.z1b) / 2))) return b;
        return null;
    }
    private static int[] box(List<Claim> hold) {
        int[] o = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Claim h : hold) { o[0] = Math.min(o[0], h.x0); o[1] = Math.min(o[1], h.z0); o[2] = Math.max(o[2], h.x1); o[3] = Math.max(o[3], h.z1); }
        return o;
    }
    private static BlockPos anchor(ServerLevel ow, List<Claim> hold) {
        ConstructData.Site b = hall(ow, hold);
        int[] o = box(hold);
        return b != null ? new BlockPos((b.x0b + b.x1b) / 2, b.floorY, (b.z0b + b.z1b) / 2) : new BlockPos((o[0] + o[2]) / 2, 64, (o[1] + o[3]) / 2);
    }
    /** "" = this land gets numbered spots. */
    static String eligible(ServerLevel ow, Claim c, List<Claim> hold) {
        if (c.kind == Claim.Kind.LOT) return "Park lots have no open ground for this: the building fills the lot. Buy a piece of land (Sites app) and build there.";
        int[] o = box(hold);
        int w = o[2] - o[0] + 1, d = o[3] - o[1] + 1;
        if (hall(ow, hold) != null || w >= BIG && d >= BIG) return "";
        return "This land is " + w + " x " + d + " blocks. Air defense needs a finished " + AirDef.CENTER_NAME + " (Builders app) or land of at least " + BIG + " x " + BIG + ". Touching pieces count together.";
    }
    /** The claim whose id the numbers of this holding are kept under: the one that has some, else its first piece. */
    static int key(AirDefData d, List<Claim> hold) {
        int best = Integer.MAX_VALUE, first = Integer.MAX_VALUE;
        for (Claim h : hold) { first = Math.min(first, h.id); if (d.spots.containsKey(h.id)) best = Math.min(best, h.id); }
        return best != Integer.MAX_VALUE ? best : first;
    }
    static List<BlockPos> spots(AirDefData d, int key) {
        List<BlockPos> out = new ArrayList<>();
        for (long l : d.spots.getOrDefault(key, new long[0])) out.add(BlockPos.of(l));
        return out;
    }

    // ------------------------------------------------------------------ finding
    /** self-check: nanoseconds of the longest slice */
    static long slowest;
    static void look(MinecraftServer sv) { long t = System.nanoTime(); slice(sv); slowest = Math.max(slowest, System.nanoTime() - t); }
    private static void slice(MinecraftServer sv) {
        for (var it = new ArrayList<>(LOOKS.entrySet()).iterator(); it.hasNext(); ) {
            var e = it.next();
            ServerPlayer p = Heli.player(sv, e.getKey());
            Claim c = claim(sv, e.getValue().claim());
            if (p == null || c == null || c.owner == null) { LOOKS.remove(e.getKey()); continue; }
            ServerLevel ow = sv.overworld();
            List<Claim> hold = PadBuy.holding(PropertyData.get(ow), c);
            boolean late = sv.getTickCount() - e.getValue().since() > WAIT;
            if (!loaded(ow, hold) && !late) continue;
            if (!late && !ChunkGate.within(System.nanoTime() + SLICE * 1_000_000L, () -> find(ow, c, hold))) return;   // goes on in the next slice
            LOOKS.remove(e.getKey());
            send(p, page(p, c, late ? "The ground could not be looked at just now. Go there, or press Look again." : "", !late, false, e.getValue().q()));
            return;   // one slice in 3 ticks
        }
    }
    private static boolean loaded(ServerLevel ow, List<Claim> hold) {
        BlockPos a = anchor(ow, hold);
        int[] o = box(hold);
        boolean all = ChunkGate.ready(ow, Math.max(o[0], a.getX() - LOOK), Math.max(o[1], a.getZ() - LOOK), Math.min(o[2], a.getX() + LOOK), Math.min(o[3], a.getZ() + LOOK));
        AirDefData d = AirDefData.get(ow.getServer());
        for (BlockPos p : spots(d, key(d, hold))) all &= near(ow, p);
        return all;
    }
    /** Adds new numbers after the old ones, up to SPOTS. A number that was given out never moves and is never given to another place. */
    static void find(ServerLevel ow, Claim c, List<Claim> hold) {
        AirDefData d = AirDefData.get(ow.getServer());
        int key = key(d, hold), now = ow.getServer().getTickCount();
        List<BlockPos> have = spots(d, key);
        List<PadBuy.Quote> quotes = new ArrayList<>(PadBuy.checkAll(ow, c, have));
        int need = Math.min(AirDef.SPOTS - (int) states(ow, hold, have, quotes).stream().filter(AirSpots::useful).count(), KEEP - have.size());
        PadBuy.Found f = need <= 0 ? null : PadBuy.search(ow, c, anchor(ow, hold), need - 1, have);
        SEARCHED.put(key, now);
        if (f != null) {
            for (PadBuy.Quote q : f.spots()) if (need-- > 0) { have.add(q.base()); quotes.add(q); }
            why.put(key, f.spots().isEmpty() ? f.why().replace("a helipad", "a spot") : "");
        }
        SEEN.put(key, new Seen(now, quotes));
        if (have.size() == spots(d, key).size()) return;
        d.spots.put(key, have.stream().mapToLong(BlockPos::asLong).toArray());
        d.setDirty();
    }
    private static final Map<Integer, String> why = new HashMap<>();

    /** what one spot is right now. state: free, taken, building, blocked, gone, unknown */
    record Spot(int n, BlockPos at, String state, String why, long work) {}

    private static boolean near(BlockPos spot, BlockPos x) { return Math.abs(x.getX() - spot.getX()) <= PadBuy.HALF && Math.abs(x.getZ() - spot.getZ()) <= PadBuy.HALF; }
    private static FlightData.Build job(MinecraftServer sv, BlockPos at) {
        for (FlightData.Build b : FlightData.get(sv).builds.values()) {
            BlockPos q = BlockPos.of(b.base());
            if (Math.abs(q.getX() - at.getX()) <= 2 * PadBuy.HALF && Math.abs(q.getZ() - at.getZ()) <= 2 * PadBuy.HALF) return b;
        }
        return null;
    }
    private static final String BESIDE = "A crew is working right beside it. Wait until it is done.", MEASURING = "The ground there is still being measured. Press again in a moment. Nothing was charged.";
    /** A blocked or lost number is of no use now: it does not keep a new one from being found. */
    private static boolean useful(Spot s) { return !s.state().equals("gone") && (!s.state().equals("blocked") || s.why().equals(BESIDE)); }
    static List<Spot> state(ServerLevel ow, Claim c, List<Claim> hold, boolean fresh) {
        MinecraftServer sv = ow.getServer();
        AirDefData d = AirDefData.get(sv);
        int key = key(d, hold), now = sv.getTickCount();
        List<BlockPos> at = spots(d, key);
        Seen seen = SEEN.get(key);
        if (fresh || seen == null || now - seen.tick() > FRESH || seen.quotes().size() != at.size()) {
            List<PadBuy.Quote> q = new ArrayList<>();
            if (ChunkGate.within(System.nanoTime() + SLICE * 1_000_000L, () -> q.addAll(PadBuy.checkAll(ow, c, at)))) SEEN.put(key, seen = new Seen(now, q));
            else if (fresh || seen != null && seen.quotes().size() != at.size()) seen = null;   // else the last picture stays a little longer
        }
        return states(ow, hold, at, seen == null ? null : seen.quotes());
    }
    /** quotes = null: not measured yet */
    private static List<Spot> states(ServerLevel ow, List<Claim> hold, List<BlockPos> at, List<PadBuy.Quote> quotes) {
        MinecraftServer sv = ow.getServer();
        AirDefData d = AirDefData.get(sv);
        List<Spot> out = new ArrayList<>();
        for (int i = 0; i < at.size(); i++) {
            BlockPos p = at.get(i);
            PadBuy.Quote q = quotes == null ? null : quotes.get(i);
            AirDefData.Rec u = d.units.values().stream().filter(r -> near(p, BlockPos.of(r.pos))).findFirst().orElse(null);
            FlightData.Build b = job(sv, p);
            int e = PadBuy.HALF + PadBuy.EDGE;
            String state, say = "";
            long work = 0;
            if (!PadBuy.covered(hold, p.getX() - e, p.getZ() - e, p.getX() + e, p.getZ() + e)) { state = "gone"; say = "This ground is not yours any more."; }
            else if (u != null) { state = "taken"; say = "Your " + name(item(u.unit)) + " stands here."; }
            else if (b != null && ours(b.kind()) && BlockPos.of(b.base()).getX() == p.getX() && BlockPos.of(b.base()).getZ() == p.getZ()) {
                String w = PadJob.waiting(b.base());
                state = "building"; say = "The crew is putting up " + a(name(item(b.kind()))) + ": " + PadJob.percent(b) + " %." + (w == null ? "" : " " + w);
            }
            else if (b != null) { state = "blocked"; say = BESIDE; }
            else if (!there(ow, p)) { state = "unknown"; say = "The ground there has not been looked at yet. Press Look again."; }
            else if (q == null) { state = "unknown"; say = MEASURING; }
            else if (q.base() == null) { state = "blocked"; say = "This spot is not free: " + q.why() + " Clear it, or pick another number."; }
            else { state = "free"; work = q.work(); }
            out.add(new Spot(i + 1, state.equals("free") ? q.base() : p, state, say, work));
        }
        return out;
    }
    private static boolean there(ServerLevel ow, BlockPos p) {
        for (int dx = -12; dx <= 12; dx += 12) for (int dz = -12; dz <= 12; dz += 12) if (!ChunkGate.hasBlock(ow, p.getX() + dx, p.getZ() + dz)) return false;
        return true;
    }

    // ------------------------------------------------------------------ the page
    static void handle(ServerPlayer p, String action, CompoundTag data) {
        Claim c = data.contains("x") ? PropertyData.get(p.server.overworld()).claimAt(data.getInt("x"), data.getInt("z"))
                : data.getInt("claim") != 0 ? claim(p.server, data.getInt("claim"))
                : p.level() == p.server.overworld() ? PropertyData.get(p.server.overworld()).claimAt(p.getBlockX(), p.getBlockZ()) : null;
        int q = data.getInt("q");
        switch (action) {
            case "spots" -> { if (data.getBoolean("again")) forget(p, c); send(p, page(p, c, "", true, true, q)); }
            case "spotbuy" -> {
                Outcome o = buy(p, c, data.getInt("n"), data.getString("item"), data.getString("biz"), data.getLong("price"));
                send(p, page(p, c, o.say(), o.ok(), false, q));
            }
            case "spotstop" -> {
                Outcome o = stop(p, data.getLong("base"));
                send(p, page(p, c, o.say(), o.ok(), false, q));
            }
            default -> {}
        }
    }
    private static void send(ServerPlayer p, CompoundTag t) { PacketDistributor.sendToPlayer(p, new AirDefNet.Snap("spots", t)); }
    private static void forget(ServerPlayer p, Claim c) {
        if (c == null || !Heli.boss(p, c)) return;
        int key = key(AirDefData.get(p.server), PadBuy.holding(PropertyData.get(p.server.overworld()), c));
        // at most one new search in 10 seconds, however often it is pressed
        if (p.server.getTickCount() - SEARCHED.getOrDefault(key, -100000) > 200) { SEARCHED.remove(key); SEEN.remove(key); }
    }

    /** look = also queue a search when numbers are missing or the ground is not loaded. */
    static CompoundTag page(ServerPlayer p, Claim c, String say, boolean ok, boolean look) { return page(p, c, say, ok, look, 0); }
    static CompoundTag page(ServerPlayer p, Claim c, String say, boolean ok, boolean look, int q) {
        CompoundTag t = new CompoundTag();
        ServerLevel ow = p.server.overworld();
        t.putString("say", say); t.putBoolean("ok", ok); t.putInt("q", q);
        t.putInt("claim", c == null ? 0 : c.id);
        String no = !AirDef.on() ? AirDef.OFF_TEXT : c == null || c.owner == null ? "You are not on land of your own. Go to your land, or open Sites and press Air defense there."
                : !Heli.boss(p, c) ? "Only the land's owner or a company partner may buy air defense here." : "";
        List<Claim> hold = no.isEmpty() ? PadBuy.holding(PropertyData.get(ow), c) : List.of();
        if (no.isEmpty()) no = eligible(ow, c, hold);
        t.putString("why", no);
        if (!no.isEmpty()) return t;
        AirDefData d = AirDefData.get(p.server);
        int key = key(d, hold), now = p.server.getTickCount();
        List<Spot> spots = state(ow, c, hold, false);
        boolean unknown = spots.stream().anyMatch(s -> s.state().equals("unknown"));
        Look had = LOOKS.get(p.getUUID());
        boolean mine = had != null && hold.stream().anyMatch(h -> h.id == had.claim());
        long useful = spots.stream().filter(AirSpots::useful).count();
        if (look && (mine || unknown || useful < AirDef.SPOTS && spots.size() < KEEP && now - SEARCHED.getOrDefault(key, -100000) > AGAIN)) {
            LOOKS.put(p.getUUID(), new Look(c.id, mine ? had.since() : now, q));
            mine = true;
        }
        t.putBoolean("busy", mine);
        String none = "";
        if (!mine && spots.stream().noneMatch(s -> s.state().equals("free") || s.state().equals("unknown"))) {
            String said = why.getOrDefault(key, "");
            none = useful >= AirDef.SPOTS ? "All " + AirDef.SPOTS + " numbers are in use." : spots.size() >= KEEP ? "This land has had " + KEEP + " numbers. Clear a blocked one." : said.isEmpty() ? "No free ground was found." : said;
        }
        t.putString("none", none);
        ConstructData.Site room = hall(ow, hold);
        t.putInt("hall", room == null ? 0 : room.id);
        t.putString("name", c.ownerLabel());
        ListTag l = new ListTag();
        for (Spot s : spots) {
            CompoundTag x = new CompoundTag();
            x.putInt("n", s.n()); x.putInt("x", s.at().getX()); x.putInt("z", s.at().getZ()); x.putInt("y", s.at().getY()); x.putInt("f", facing(ow, s.at()).get2DDataValue());
            x.putString("state", s.state()); x.putString("why", s.why()); x.putLong("work", s.work());
            FlightData.Build b = s.state().equals("building") ? job(p.server, s.at()) : null;
            if (b != null) { x.putLong("base", b.base()); x.putLong("back", PadJob.refundable(b)); }
            l.add(x);
        }
        t.put("list", l);
        ListTag prices = new ListTag();
        for (String item : ITEMS) {
            CompoundTag x = new CompoundTag();
            x.putString("item", item); x.putLong("list", list(item)); x.putLong("fee", price(item) - list(item));
            prices.add(x);
        }
        t.put("prices", prices);
        ListTag pay = new ListTag();
        String as = Business.payerOf(p), asName = Business.nameOf(as);
        pay(pay, "", asName == null ? "My own money" : asName, asName == null ? Bank.balance(p) : BizData.get(p.server).biz.get(as).balance);
        for (BizData.Biz b : BizData.get(p.server).biz.values())
            if (!b.id.equals(as) && b.role(p.getUUID()) >= BizData.PARTNER) pay(pay, b.id, b.name, b.balance);
        t.put("pay", pay);
        List<Integer> land = new ArrayList<>(), built = new ArrayList<>(), units = new ArrayList<>();
        for (Claim h : hold) land.addAll(List.of(h.x0, h.z0, h.x1, h.z1));
        for (ConstructData.Site b : ConstructData.get(ow).sites.values())
            if (!b.wall && hold.stream().anyMatch(h -> h.contains((b.x0b + b.x1b) / 2, (b.z0b + b.z1b) / 2)))
                built.addAll(List.of(Math.min(b.x0b, b.x1b), Math.min(b.z0b, b.z1b), Math.max(b.x0b, b.x1b), Math.max(b.z0b, b.z1b), b.done && b.what.equals(AirDef.CENTER) ? 1 : 0));
        for (AirDefData.Rec u : d.units.values()) {
            BlockPos o = BlockPos.of(u.pos);
            if (hold.stream().anyMatch(h -> h.contains(o.getX(), o.getZ()))) units.addAll(List.of(o.getX(), o.getZ()));
        }
        t.putIntArray("land", land); t.putIntArray("built", built); t.putIntArray("units", units);
        return t;
    }
    private static void pay(ListTag l, String id, String name, long has) {
        CompoundTag x = new CompoundTag();
        x.putString("id", id); x.putString("name", name); x.putLong("has", has);
        l.add(x);
    }

    // ------------------------------------------------------------------ buying
    /** Every answer that is not ok has charged nothing. */
    static Outcome buy(ServerPlayer p, Claim c, int n, String item, String biz, long shown) {
        MinecraftServer sv = p.server;
        ServerLevel ow = sv.overworld();
        if (!AirDef.on()) return Outcome.no(AirDef.OFF_TEXT);
        if (c == null || c.owner == null) return Outcome.no("This is not land of yours.");
        if (!Heli.boss(p, c)) return Outcome.no("Only the land's owner or a company partner may buy air defense here.");
        if (!ITEMS.contains(item) || list(item) <= 0) return Outcome.no("Pick what you want to buy first.");
        List<Claim> hold = PadBuy.holding(PropertyData.get(ow), c);
        String no = eligible(ow, c, hold);
        if (!no.isEmpty()) return Outcome.no(no);
        AirDefData d = AirDefData.get(sv);
        List<BlockPos> at = spots(d, key(d, hold));
        if (n < 1 || n > at.size()) return Outcome.no("There is no spot " + n + " here. Press Look again.");
        if (!there(ow, at.get(n - 1))) { near(ow, at.get(n - 1)); return Outcome.no("The crew is looking at the ground there. Press again in a moment. Nothing was charged."); }
        Spot s = state(ow, c, hold, true).get(n - 1);
        if (!s.state().equals("free")) return Outcome.no(s.why());
        BlockPos base = s.at();
        Claim on = PropertyData.get(ow).claimAt(base.getX(), base.getZ());   // it may reach over two touching pieces: it belongs to the one its middle is on
        if (on == null || !Heli.boss(p, on)) return Outcome.no("Only the land's owner or a company partner may buy air defense here.");
        String holder = AirDefServer.holder(ow, base);
        long units = d.units.values().stream().filter(u -> u.holder.equals(holder)).count()
                + FlightData.get(sv).builds.values().stream().filter(b -> ours(b.kind()) && AirDefServer.holder(ow, BlockPos.of(b.base())).equals(holder)).count();
        if (units >= AirDef.MAX_UNITS) return Outcome.no("You have " + units + " radars and launchers. " + AirDef.MAX_UNITS + " is the most one owner can run. Take one down first.");
        no = AirDefServer.mayPlace(ow, origin(base, item, facing(ow, base)), unit(item), p);
        if (!no.isEmpty()) return Outcome.no(no);
        long price = price(item) + s.work();
        if (shown != price) return Outcome.no("The price is now " + Money.fmt(price) + ". Press again to pay it.");
        Heli.Paid paid = Heli.pay(p, biz, price, name(item) + " installed");
        if (paid.error() != null) return Outcome.no(paid.error());
        FlightData f = FlightData.get(sv);
        f.builds.put(base.asLong(), new FlightData.Build(base.asLong(), kind(item, on.kind, s.work()), on.id, on.owner, on.biz, p.getUUID(), paid.biz(), price, s.work() > 0, 0,
                s.work() > 0 ? PadJob.heights(ow, base) : new int[0]));
        f.setDirty();
        SEEN.clear(); FETCHED.remove(base.asLong());
        return Outcome.yes("Paid " + Money.fmt(price) + ". The crew is " + (s.work() > 0 ? "levelling the ground and " : "") + "putting up your " + name(item) + " on spot " + n + ".");
    }
    static Outcome stop(ServerPlayer p, long base) {
        FlightData.Build b = FlightData.get(p.server).builds.get(base);
        if (b == null || !ours(b.kind())) return Outcome.no("No crew is working there.");
        Claim c = PropertyData.get(p.server.overworld()).claimAt(BlockPos.of(base).getX(), BlockPos.of(base).getZ());
        if (!Heli.boss(p, c) && !p.getUUID().equals(b.payer())) return Outcome.no("Only the land's owner, a company partner or whoever paid may call the crew off.");
        long back = PadJob.refundable(b);
        PadJob.fail(p.server, b, "the crew was called off", false);
        SEEN.clear();
        return Outcome.yes("The crew is called off. " + Money.fmt(back) + " went back to the account that paid.");
    }
}
