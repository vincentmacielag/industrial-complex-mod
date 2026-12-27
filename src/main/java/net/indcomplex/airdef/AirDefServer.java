/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.airdef.AirContacts.Net;
import net.indcomplex.airdef.AirContacts.Seen;
import net.indcomplex.airdef.AirDefData.Rec;
import net.indcomplex.airdef.AirTypes.Contact;
import net.indcomplex.airdef.AirTypes.Mode;
import net.indcomplex.airdef.AirTypes.Side;
import net.indcomplex.airdef.AirTypes.State;
import net.indcomplex.airdef.AirTypes.Unit;
import net.indcomplex.airdef.AirTypes.View;
import net.indcomplex.business.Business;
import net.indcomplex.campus.Account;
import net.indcomplex.command.Site;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.military.Gear;
import net.indcomplex.military.Mil;
import net.indcomplex.power.PowerGrid;
import net.indcomplex.property.Claim;
import net.indcomplex.ship.heli.Heli;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class AirDefServer {
    private AirDefServer() {}
    private static final Map<UUID, long[]> RATE = new HashMap<>();
    /** What a unit needs while the server runs. Rebuilt after a restart. */
    static final class Live {
        long ready, load = -1, powerAt = Long.MIN_VALUE; boolean power;
        /** a round was ordered and waits until the box points at the target */
        boolean held;
        /** a hired loader works at it until this moment */
        long hands = Long.MIN_VALUE;
        /** it had a target until this moment: then it stays up, whoever is loading */
        long fight = Long.MIN_VALUE;
        /** where the small launcher looks while it is loaded: away from the loader */
        float loadYaw = Float.NaN;
        boolean loads(long now) { return now < hands && now >= fight; }
        /** where the box really points by now, turned at the speed the players see */
        private float boxYaw = Float.NaN, boxTilt = -50; private long boxAt;
        float cur = Float.NaN, yaw = Float.NaN, pitch = -60; private Vec3 eye;
        /** where it looks from and fires from: the middle of its top */
        Vec3 eye(Rec r) { return eye != null ? eye : Vec3.atBottomCenterOf(BlockPos.of(r.pos)).add(0, r.unit == Unit.DISH || r.unit == Unit.SAM ? 1.6 : 4.2, 0); }
        float facing(Rec r) { return Float.isNaN(cur) ? r.facing : cur; }
    }
    private static final Map<Long, Live> LIVE = new HashMap<>();
    /** stations used since the server started: the alarm sounds there */
    private static final Set<BlockPos> STATIONS = new LinkedHashSet<>();
    private static final Map<UUID, long[]> CONFIRM = new HashMap<>();
    /** self-check: stand-ins who are not on the player list */
    static final Map<UUID, ServerPlayer> TEST = new HashMap<>();

    static void init() {
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) -> { if (!e.getLevel().isClientSide()) AirContacts.joined(e.getEntity()); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent e) -> { if (!e.getLevel().isClientSide()) AirContacts.left(e.getEntity()); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> {
            RATE.clear(); LIVE.clear(); EACH.clear(); STATIONS.clear(); CONFIRM.clear(); TEST.clear(); AirCrew.clear(); AirContacts.clear(); AirShots.clear();
        });
        AirCrew.init();
        Checks.add(AirDef.LANE, AirDefCheck::run);
    }

    /** At most 8 packets a second for each player, spot pages included. */
    static boolean allow(ServerPlayer p) {
        long now = p.server.getTickCount();
        long[] r = RATE.computeIfAbsent(p.getUUID(), k -> new long[]{now, 0});
        if (now - r[0] >= 20) { r[0] = now; r[1] = 0; }
        return ++r[1] <= 8;
    }

    /** Where somebody sits at this station (feet, in front of its screens), empty when it is no station. The hired crew: AirCrew. */
    public static List<Vec3> seats(Level lv, BlockPos station) {
        BlockState s = lv.getBlockState(station);
        if (!s.is(AirDefBlocks.STATION.get())) return List.of();
        Direction f = s.getValue(AirBigBlock.FACING);
        boolean ns = f.getAxis() == Direction.Axis.Z;
        return List.of(new Vec3(station.getX() + (ns ? 1 : 0.5), station.getY(), station.getZ() + (ns ? 0.5 : 1)).add(f.getStepX(), 0, f.getStepZ()));
    }

    // ------------------------------------------------------------------ people
    static ServerPlayer online(MinecraftServer s, UUID who) {
        ServerPlayer p = who == null ? null : s.getPlayerList().getPlayer(who);
        return p != null ? p : TEST.get(who);
    }
    /** The owner, or a member of the company that holds it. Partners of one lot are not in here. */
    static boolean user(UUID who, String holder) {
        return holder.equals("p:" + who) || holder.startsWith("c:") && Business.isMember(holder.substring(2), who);
    }
    static List<ServerPlayer> members(MinecraftServer s, String holder) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) if (user(p.getUUID(), holder)) out.add(p);
        return out;
    }
    static void say(ServerPlayer p, String line, boolean bar) {
        p.displayClientMessage(bar ? Component.literal(line).withStyle(ChatFormatting.RED) : Component.literal("[Air defense] ").withStyle(ChatFormatting.GOLD).append(Component.literal(line).withStyle(ChatFormatting.WHITE)), bar);
    }

    // ------------------------------------------------------------------ called by blocks and block entities
    /** Empty = this player may put this unit here, else the sentence that says why not. Null player = the delivery crew. */
    public static String mayPlace(ServerLevel lv, BlockPos origin, Unit unit, Player by) {
        if (!AirDef.on()) return AirDef.OFF_TEXT;
        if (lv.dimension() != Level.OVERWORLD) return "This only works in the overworld.";
        Claim c = Site.claimAt(lv, origin.getX(), origin.getZ());
        if (c == null) return "It has to stand on your own land.";
        if (by != null && !c.isMember(by.getUUID())) return "This is not your land.";
        return full(lv, origin);
    }
    /** "" = there is room for one more on this land, or it is nobody's land. */
    public static String full(ServerLevel lv, BlockPos at) {
        if (!AirDef.on() || lv.dimension() != Level.OVERWORLD) return "";
        String h = holder(lv, at);
        return !h.isEmpty() && count(AirDefData.get(lv.getServer()), h) >= AirDef.MAX_UNITS ? "This land's owner already has " + AirDef.MAX_UNITS + " radars and launchers." : "";
    }
    private static int count(AirDefData d, String holder) { int n = 0; for (Rec r : d.units.values()) if (r.holder.equals(holder)) n++; return n; }

    /** A radar or launcher was placed (rounds 0, HOLD, linked by itself) or its block entity ticks for the first time in an old world. */
    public static void added(ServerLevel lv, BlockPos origin, Unit unit) { sign(lv, origin, unit, 0); }

    /** 043: place a nation-owned AirBigBlock (Patriot / Array / Stolb / Stolb Radar) on unclaimed military/naval land with fillers and active AUTO defense. */
    public static boolean placeNationUnit(ServerLevel lv, BlockPos origin, Direction facing, AirBigBlock block, String nation) {
        if (lv.dimension() != Level.OVERWORLD || block == null || block.what.unit() == null || nation == null || nation.isEmpty()) return false;
        for (BlockPos c : block.cells(origin, facing)) {
            if (!lv.isInWorldBounds(c) || Site.claimAt(lv, c.getX(), c.getZ()) != null) return false;
        }
        for (BlockPos c : block.cells(origin, facing)) {
            lv.setBlock(c, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        }
        lv.setBlock(origin, block.defaultBlockState().setValue(AirBigBlock.FACING, facing), 3);
        if (lv.getBlockEntity(origin) instanceof AirUnitBE u) {
            u.nation = nation;
            u.sync();
        }
        for (BlockPos c : block.cells(origin, facing)) if (!c.equals(origin)) {
            lv.setBlock(c, AirDefBlocks.FILLER.get().defaultBlockState(), 3);
            if (lv.getBlockEntity(c) instanceof AirFillerBlock.BE f) f.setController(origin);
        }
        return sign(lv, origin, block.what.unit(), max(block.what.unit()));
    }

    public static boolean sam(ServerLevel lv, BlockPos pos, boolean first) {
        AirDefData d = AirDefData.get(lv.getServer());
        Rec r = d.units.get(pos.asLong());
        if (r == null) return sign(lv, pos, Unit.SAM, first ? AirDef.SAM_ROUNDS : 0);
        if (first) { r.rounds = Math.max(r.rounds, AirDef.SAM_ROUNDS - r.queued); d.setDirty(); }
        return true;
    }

    private static boolean sign(ServerLevel lv, BlockPos origin, Unit unit, int rounds) {
        if (lv.dimension() != Level.OVERWORLD) return false;
        AirDefData d = AirDefData.get(lv.getServer());
        Rec had = d.units.get(origin.asLong());
        if (had != null && had.unit == unit) return true;
        String holder = holder(lv, origin);
        if ((unit == Unit.DISH || unit == Unit.SAM) && holder.isEmpty()) return false;   // what stands already always counts, also over the limit
        if (had != null) forget(lv, d, had);
        Rec r = new Rec();
        r.pos = origin.asLong(); r.unit = unit; r.holder = holder;
        boolean nat = holder.startsWith("n:");
        r.rounds = nat && !unit.radar() ? max(unit) : rounds;
        r.mode = nat && !unit.radar() ? Mode.AUTO : Mode.HOLD;
        r.checked = lv.getGameTime();
        BlockState s = lv.getBlockState(origin);
        if (s.hasProperty(AirBigBlock.FACING)) r.facing = s.getValue(AirBigBlock.FACING).toYRot();
        d.units.put(r.pos, r);
        LIVE.remove(r.pos);
        d.setDirty();
        refresh(lv, d, r);
        return true;
    }

    /** The unit's block is gone for good: forget it, drop loaded rounds as items, refund the paid rounds. */
    public static void removed(Level l, BlockPos origin) {
        if (!(l instanceof ServerLevel lv) || lv.dimension() != Level.OVERWORLD) return;
        AirDefData d = AirDefData.get(lv.getServer());
        Rec r = d.units.get(origin.asLong());
        if (r == null) return;
        if (!r.holder.startsWith("n:")) drop(lv, r, r.rounds, true);
        r.rounds = 0;
        forget(lv, d, r);
    }
    private static void forget(ServerLevel lv, AirDefData d, Rec r) {
        refund(lv, r);
        AirShots.cancel(r);
        AirCrew.gone(r.pos);
        d.units.remove(r.pos);
        LIVE.remove(r.pos);
        for (Rec o : d.units.values()) if (o.radar == r.pos) o.radar = 0;
        d.setDirty();
    }
    private static void drop(ServerLevel lv, Rec r, int n, boolean loaded) {
        for (int left = n; left > 0; ) {
            ItemStack st = new ItemStack(round(r.unit)); st.setCount(Math.min(left, st.getMaxStackSize())); left -= st.getCount();
            if (loaded) AirDef.used(st);   // bought ones too: no order may take them
            Block.popResource(lv, BlockPos.of(r.pos), st);
        }
    }

    // ------------------------------------------------------------------ rounds and money
    static int max(Unit u) { return u == Unit.BATTERY ? AirDef.BATTERY_ROUNDS : u == Unit.STOLB ? AirDef.STOLB_ROUNDS : u == Unit.SAM ? AirDef.SAM_ROUNDS : 0; }
    static String roundId(Unit u) { return Prices.ind(u == Unit.STOLB ? "interceptor_e" : u.longRange() ? AirDef.INTERCEPTOR : AirDef.SAM_ROUND_ITEM); }
    static Item round(Unit u) { return Prices.item(roundId(u)); }
    private static final Map<Unit, long[]> EACH = new HashMap<>();
    /**
     * Price of one bought round, always above what anybody pays for it in the next weeks: a loaded round comes out again as an item.
     * 0 = has no price, cannot be bought. Worked out once a day.
     */
    static long reloadEach(Unit u) {
        MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        long day = s == null ? 0 : net.indcomplex.economy.Bank.day(s), base = Prices.base(roundId(u));
        long[] had = EACH.get(u);
        if (had != null && had[0] == day && had[2] == base) return had[1];
        long each = Math.max(AirMake.readyMade(roundId(u)), Prices.spotPrice(roundId(u), day));   // interceptors: the ready-made price
        EACH.put(u, new long[]{day, each, base});
        return each;
    }

    /** The rounds that wait: own ones fall out as items, paid ones go back to the account that paid, whoever pressed. */
    private static long refund(ServerLevel lv, Rec r) {
        int n = r.queued; long money = 0;
        if (n > 0) {
            if (r.payer.getBoolean("own")) { int w = Math.min(r.worn, n); drop(lv, r, w, true); drop(lv, r, n - w, false); }
            else { money = n * r.paidEach; Account.load(r.payer).refund(lv.getServer(), money, "Missiles not loaded, money back"); }
        }
        r.queued = 0; r.worn = 0; r.payer = new CompoundTag(); r.paidEach = 0;
        AirDefData.get(lv.getServer()).setDirty();
        return money;
    }
    private static void queue(ServerLevel lv, Rec r, int n, CompoundTag payer, long each) {
        if (r.queued == 0) live(r).load = lv.getGameTime() + AirDef.RELOAD_TICKS;
        r.queued += n; r.payer = payer; r.paidEach = each;
        AirDefData.get(lv.getServer()).setDirty();
    }
    /** Room for rounds somebody carries here; none while bought ones go in, so nobody's money and nobody's stock get mixed. */
    static int room(ServerLevel lv, Rec r) {
        return !AirDef.on() || AirDefData.get(lv.getServer()).units.get(r.pos) != r || !awake(lv, r) || r.queued > 0 && !r.payer.getBoolean("own") ? 0 : Math.max(0, max(r.unit) - r.rounds - r.queued);
    }
    /** Takes up to n rounds out of an ammo dump; returns how many. */
    static int carry(ServerLevel lv, Rec r, int n) {
        int in = Math.min(n, room(lv, r));
        if (in <= 0) return 0;
        r.worn += in; queue(lv, r, in, own(), 0);   // a dump does not remember the mark: counts as used
        r.state = state(lv, AirDefData.get(lv.getServer()), r, live(r));
        return in;
    }
    static void hands(ServerLevel lv, Rec r, Vec3 from) {
        Live l = live(r);
        long now = lv.getGameTime();
        if (now >= l.hands && r.unit == Unit.SAM) {
            BlockPos o = BlockPos.of(r.pos);
            double dx = o.getX() + 0.5 - 30 / 16.0 - from.x, dz = o.getZ() + 0.5 - from.z;
            l.loadYaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        }
        l.hands = now + 40;
        show(lv, r, false);
    }
    /** A loader puts one missile straight into its tube. False = no room, nothing happened. */
    static boolean insert(ServerLevel lv, Rec r) {
        if (room(lv, r) <= 0) return false;
        r.rounds++;
        AirDefData d = AirDefData.get(lv.getServer());
        r.state = state(lv, d, r, live(r));
        d.setDirty();
        show(lv, r, false);
        lv.playSound(null, BlockPos.of(r.pos), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1.2f, r.unit.longRange() ? 0.55f : 0.75f);
        return true;
    }
    private static CompoundTag own() { CompoundTag t = new CompoundTag(); t.putBoolean("own", true); return t; }

    // ------------------------------------------------------------------ the clock
    static Live live(Rec r) { return LIVE.computeIfAbsent(r.pos, k -> new Live()); }
    private static void tick(MinecraftServer s) {
        ServerLevel lv = s.overworld();
        AirDefData d = AirDefData.get(s);
        if (d.units.isEmpty()) { if (!AirShots.SHOTS.isEmpty()) AirShots.tick(lv, d); return; }
        long now = lv.getGameTime();
        for (Rec r : List.copyOf(d.units.values())) if ((now + (r.pos * 31 >>> 7)) % 20 == 0) refresh(lv, d, r);
        AirContacts.tick(lv, d);
        AirShots.tick(lv, d);
        if (now % 20 == 10) {
            if (AirDef.on()) { AirCrew.watch(lv, d); AirShots.think(lv, d); }
            CONFIRM.values().removeIf(c -> now > c[2]);
        }
    }

    static boolean awake(ServerLevel lv, Rec r) {
        BlockPos p = BlockPos.of(r.pos);
        return ChunkGate.has(lv, p) && lv.shouldTickBlocksAt(ChunkPos.asLong(p));
    }
    private static boolean stands(ServerLevel lv, Rec r) {
        BlockState s = lv.getBlockState(BlockPos.of(r.pos));
        return s.is(switch (r.unit) {
            case DISH -> Mil.RADAR.get(); case SAM -> Mil.SAM.get();
            case ARRAY -> AirDefBlocks.ARRAY.get(); case BATTERY -> AirDefBlocks.BATTERY.get();
            case STATION -> RadarStation.CORE.get();
            case STOLB_RADAR -> AirDefBlocks.STOLB_RADAR.get(); case STOLB -> AirDefBlocks.STOLB.get();
        });
    }

    /** Once a second for each unit whose land is awake: holder, power, link, reload, state, picture. */
    static void refresh(ServerLevel lv, AirDefData d, Rec r) {
        Live l = live(r);
        long now = lv.getGameTime();
        if (!awake(lv, r)) { AirCrew.gone(r.pos); if (r.state != State.ASLEEP) { r.state = State.ASLEEP; d.setDirty(); } return; }
        if (!stands(lv, r)) { forget(lv, d, r); return; }
        BlockPos pos = BlockPos.of(r.pos);
        BlockState bs = lv.getBlockState(pos);
        if (r.unit == Unit.STATION && l.eye == null) {   // 043: over the roof of the whole building
            RadarForm form = bs.getValue(RadarStation.FORM); RadarForm.Data f = form.data();
            r.half = f.half; l.eye = form.world(pos, bs.getValue(AirBigBlock.FACING), f.eye.x, f.eye.y, f.eye.z);
        }
        if (l.eye == null) l.eye = bs.getBlock() instanceof AirBigBlock b
                ? new Vec3(pos.getX() + (bs.getValue(AirBigBlock.FACING).getAxis() == Direction.Axis.Z ? b.w() : b.d()) / 2.0, pos.getY() + b.h() + 0.2, pos.getZ() + (bs.getValue(AirBigBlock.FACING).getAxis() == Direction.Axis.Z ? b.d() : b.w()) / 2.0)
                : Vec3.atBottomCenterOf(pos).add(0, 1.6, 0);
        String holder = holder(lv, pos);
        if (!holder.equals(r.holder)) {
            refund(lv, r);
            AirShots.cancel(r);
            r.holder = holder; r.mode = holder.startsWith("n:") && !r.unit.radar() ? Mode.AUTO : Mode.HOLD; r.radar = 0; r.center = 0;
            if (holder.startsWith("n:") && !r.unit.radar()) r.rounds = max(r.unit);
        }
        if (r.holder.startsWith("n:") && !r.unit.radar()) {
            if (r.mode != Mode.AUTO) r.mode = Mode.AUTO;
            if (r.rounds < max(r.unit) && now % 600 == 0) r.rounds++;
        }
        r.checked = now;
        if (r.unit.arrayLike()) {
            if (Float.isNaN(l.cur)) l.cur = r.facing;
            float rate = r.unit == Unit.STOLB_RADAR ? 5 : 8;   // Eastern Stolb radar slews slower
            l.cur = Mth.wrapDegrees(l.cur + Mth.clamp(Mth.wrapDegrees(r.facing - l.cur), -rate, rate));
        }
        if (!r.unit.radar()) { link(d, r); load(lv, r, l); AirCrew.here(lv, r); }
        r.state = state(lv, d, r, l);
        d.setDirty();
        show(lv, r, false);
    }

    private static void load(ServerLevel lv, Rec r, Live l) {
        long now = lv.getGameTime();
        if (r.queued <= 0 || !AirDef.on()) return;
        if (l.load < 0) l.load = now + AirDef.RELOAD_TICKS;   // after a restart
        if (now < l.load) return;
        l.load = now + AirDef.RELOAD_TICKS;
        if (r.worn > 0) r.worn--;
        r.queued--; r.rounds = Math.min(max(r.unit), r.rounds + 1);
        if (r.queued == 0) { r.payer = new CompoundTag(); r.paidEach = 0; }
        lv.playSound(null, BlockPos.of(r.pos), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1f, 0.7f);
    }

    /** A radar this launcher can be led by: Western battery -> Array radar or Radar station; Eastern Stolb -> Stolb radar. */
    static boolean fits(Rec r, Rec radar) {
        if (radar == null || !radar.unit.radar() || radar.holder.isEmpty() || !radar.holder.equals(r.holder)) return false;
        if (r.unit == Unit.BATTERY && radar.unit != Unit.ARRAY && radar.unit != Unit.STATION) return false;
        if (r.unit == Unit.STOLB && radar.unit != Unit.STOLB_RADAR) return false;
        int reach = radar.unit == Unit.STATION ? RadarStation.LINK : r.unit == Unit.STOLB ? AirDef.STOLB_LINK : r.unit == Unit.BATTERY ? AirDef.BATTERY_LINK : AirDef.SAM_LINK;
        return BlockPos.of(r.pos).distSqr(BlockPos.of(radar.pos)) <= (double) reach * reach;
    }
    static boolean works(Rec radar) { return radar.state == State.READY; }
    /** Keeps the chosen radar while it stands; without one the nearest that works, else the nearest. */
    private static void link(AirDefData d, Rec r) {
        if (r.radar != 0 && fits(r, d.units.get(r.radar))) return;
        r.radar = 0;
        double best = 1e18;
        for (Rec o : d.units.values()) if (fits(r, o)) {
            double x = BlockPos.of(r.pos).distSqr(BlockPos.of(o.pos)) + (works(o) ? 0 : 1e12);
            if (x < best) { best = x; r.radar = o.pos; }
        }
    }

    private static State state(ServerLevel lv, AirDefData d, Rec r, Live l) {
        if (!AirDef.on() || r.off && r.unit.radar()) return State.OFF;
        long now = lv.getGameTime();
        if (r.unit.arrayLike()) return State.READY;
        if (r.unit == Unit.STATION && (!RadarStation.on() || !RadarStation.whole(lv, BlockPos.of(r.pos)))) return State.OFF;
        if (r.unit == Unit.DISH || r.unit == Unit.STATION) {
            if (l.powerAt == Long.MIN_VALUE || now - l.powerAt >= 60 || now < l.powerAt) { l.powerAt = now; l.power = PowerGrid.powered(lv, BlockPos.of(r.pos)); }
            return !l.power ? State.NO_POWER : r.unit == Unit.DISH || RadarStation.crew(lv, r.holder) ? State.READY : State.NO_CREW;
        }
        if (r.rounds <= 0) return r.queued > 0 || now < l.hands ? State.RELOADING : State.EMPTY;
        if (r.unit.longRange() && (r.radar == 0 || d.units.get(r.radar) == null || !works(d.units.get(r.radar)))) return State.NO_RADAR;
        return l.held || now < l.ready ? State.COOLING : State.READY;
    }

    /** Turns a launcher toward its target. fired = the round leaves now. */
    static void aim(ServerLevel lv, Rec r, Entity target, boolean fired) {
        Live l = live(r);
        turn(lv, r, l);
        l.fight = lv.getGameTime() + 200;
        Vec3 v = target.position().subtract(l.eye(r));
        l.yaw = r.unit == Unit.STOLB ? r.facing : (float) (Mth.atan2(-v.x, v.z) * Mth.RAD_TO_DEG);
        float up = (float) -(Mth.atan2(v.y, v.horizontalDistance()) * Mth.RAD_TO_DEG);
        l.pitch = r.unit == Unit.STOLB ? -90f : r.unit == Unit.BATTERY ? Mth.clamp(up, -65, -38) : Mth.clamp(up, -75, -30);   // Stolb launches straight vertical; others clear obstacles
        show(lv, r, fired);
    }
    /** Brings the box to where the players see it now: the same easing as on their screens (AirDefModels.ease, MilClient). */
    private static void turn(ServerLevel lv, Rec r, Live l) {
        long now = lv.getGameTime();
        boolean big = r.unit.longRange(), loads = l.loads(now), stow = big && (r.state == State.OFF || r.state == State.RELOADING || loads);
        float yaw = !big && loads ? l.loadYaw : stow || Float.isNaN(l.yaw) || r.unit == Unit.STOLB ? r.facing : l.yaw;
        float up = stow ? -4 : !big && loads ? -50 : r.unit == Unit.STOLB ? -90 : big ? Float.isNaN(l.yaw) ? -60 : l.pitch : l.pitch;
        if (Float.isNaN(l.boxYaw) || now - l.boxAt > 200 || now < l.boxAt) { l.boxYaw = yaw; l.boxTilt = up; l.boxAt = now; return; }
        for (; l.boxAt < now; l.boxAt++) {
            float d = Mth.wrapDegrees(yaw - l.boxYaw);
            if (!big) { l.boxYaw += d * 0.3f; l.boxTilt += (up - l.boxTilt) * 0.3f; continue; }
            float tilt = stow && Math.abs(d) >= 3 ? -50 : up;
            if (l.boxTilt < -19 || Math.abs(d) < 3) l.boxYaw += Mth.clamp(d * 0.25f, -3, 3);
            l.boxTilt += Mth.clamp((tilt - l.boxTilt) * 0.2f, -1.5f, 1.5f);
        }
    }
    /** The box points where it should. */
    static boolean aimed(ServerLevel lv, Rec r) {
        Live l = live(r);
        turn(lv, r, l);
        return Math.abs(Mth.wrapDegrees(l.yaw - l.boxYaw)) < 6 && Math.abs(l.pitch - l.boxTilt) < 6;
    }
    private static final float[] CX = {-17.1f, -5.7f, 5.7f, 17.1f}, CY = {48.2f, 59.6f};
    /** Mouth of this tube and the way it points, as the models are drawn (AirDefModels.smoke, sam_truck.py). */
    static Vec3[] mouth(ServerLevel lv, Rec r, int tube) {
        Live l = live(r);
        boolean big = r.unit == Unit.BATTERY;
        BlockPos o = BlockPos.of(r.pos);
        double yaw = l.boxYaw * Mth.DEG_TO_RAD, a = l.boxTilt * Mth.DEG_TO_RAD, lx = -Math.sin(yaw), lz = Math.cos(yaw), sin = Math.sin(a), cos = Math.cos(a);
        double cx = o.getX() + 0.5 - 30 / 16.0, cz = o.getZ() + 0.5, side = (tube % 2 == 0 ? -10.5 : 10.5) / 16, dy = (tube / 2 % 2 == 0 ? 66 : 87) - 56, z = (dy * sin + 147 * cos) / 16, y = o.getY() + (56 + dy * cos - 147 * sin) / 16;
        BlockState s = lv.getBlockState(o);
        if (r.unit == Unit.STOLB && s.getBlock() instanceof AirBigBlock b) {
            Direction f = s.getValue(AirBigBlock.FACING);
            boolean ns = f.getAxis() == Direction.Axis.Z;
            double mx = o.getX() + (ns ? b.w() : b.d()) / 2.0 - f.getStepX() * 2.2;
            double mz = o.getZ() + (ns ? b.d() : b.w()) / 2.0 - f.getStepZ() * 2.2;
            double off = ((tube % 4) - 1.5) * 0.65;
            double sx = ns ? off : 0, sz = ns ? 0 : off;
            return new Vec3[]{new Vec3(mx + sx, o.getY() + 8.4, mz + sz), new Vec3(0, 1, 0)};   // vertical cold-launch
        }
        if (big && s.getBlock() instanceof AirBigBlock b) {
            Direction f = s.getValue(AirBigBlock.FACING);
            boolean ns = f.getAxis() == Direction.Axis.Z;
            cx = o.getX() + (ns ? b.w() : b.d()) / 2.0 - f.getStepX() * 34 / 16.0; cz = o.getZ() + (ns ? b.d() : b.w()) / 2.0 - f.getStepZ() * 34 / 16.0;
            side = CX[tube % 4] / 16; dy = CY[tube / 4 % 2] - 40;
            z = (-34 + dy * sin + 100 * cos) / 16; y = o.getY() + (40 + dy * cos - 100 * sin) / 16;
        }
        return new Vec3[]{new Vec3(cx + lx * z + lz * side, y, cz + lz * z - lx * side), new Vec3(lx * cos, -sin, lz * cos)};
    }
    private static void show(ServerLevel lv, Rec r, boolean fired) {
        Live l = live(r);
        BlockPos p = BlockPos.of(r.pos);
        if (!ChunkGate.has(lv, p)) return;   // never loads anything
        if (!r.unit.radar()) turn(lv, r, l);
        boolean loads = !fired && l.loads(lv.getGameTime());
        if (r.unit == Unit.SAM) { Gear.TurretBE t = AirShots.turret(lv, r); if (t != null) t.show(r.holder.isEmpty() ? -1 : r.rounds, loads ? l.loadYaw : Float.isNaN(l.yaw) ? t.aimYaw : l.yaw, loads ? -50 : l.pitch, fired); }
        else if (lv.getBlockEntity(p) instanceof RadarStation.BE b) b.show(r.state);
        else if (lv.getBlockEntity(p) instanceof AirUnitBE b) {
            if (fired) { b.fired++; b.state = State.ASLEEP; }   // a changed state makes show() send it
            b.show(r.rounds, loads && r.unit.longRange() ? State.RELOADING : r.state, r.unit.arrayLike() ? l.facing(r) : Float.isNaN(l.yaw) ? r.facing : l.yaw, r.unit.arrayLike() ? 0 : l.pitch);
        }
    }

    // ------------------------------------------------------------------ words
    static String label(AirDefData d, Rec r) {
        int n = 1;
        for (Rec o : d.units.values()) { if (o == r) break; if (o.unit == r.unit && o.holder.equals(r.holder)) n++; }
        return switch (r.unit) {
            case DISH -> "Dish "; case ARRAY -> "Array radar "; case SAM -> "SAM "; case BATTERY -> "Battery ";
            case STATION -> "Radar station "; case STOLB_RADAR -> "Stolb radar "; case STOLB -> "Stolb ";
        } + n;
    }
    /** "" = this launcher can fire now, else the reason as a sentence. */
    static String refusal(Rec r) {
        return switch (r.state) {
            case READY -> "";
            case NO_POWER -> "It has no power.";
            case NO_RADAR -> r.unit == Unit.STOLB ? "The Stolb battery has no working Stolb radar within " + AirDef.STOLB_LINK + " blocks." : "The battery has no working array radar within " + AirDef.BATTERY_LINK + " blocks and no radar station within " + RadarStation.LINK + ".";
            case EMPTY -> "It is empty. Reload it first.";
            case RELOADING -> "It is being reloaded.";
            case COOLING -> live(r).held ? "It is turning to its target." : "It is getting ready for the next shot.";
            case OFF -> !AirDef.on() ? AirDef.OFF_TEXT : r.unit == Unit.STATION && !RadarStation.on() ? RadarStation.OFF_TEXT : "It is switched off.";
            case ASLEEP -> r.unit.radar() ? "Nobody is near it: that radar is asleep." : "Nobody is near it: that launcher is asleep.";
            case NO_CREW -> "No radar operator is at work. Sit down at a control station, press Crew and base and hire one.";
        };
    }
    private static String modeName(Mode m) { return m == Mode.HOLD ? "Hold" : m == Mode.ASK ? "Ask me" : "Automatic"; }

    /** First sight of an enemy or an incoming missile: a line and a horn, at most once a minute. */
    static void alarm(ServerLevel lv, Net n, Seen s) {
        AirDefData d = AirDefData.get(lv.getServer());
        long now = lv.getGameTime();
        if (d.quiet.contains(n.holder) || n.lastAlarm != Long.MIN_VALUE && now - n.lastAlarm < 1200) return;
        n.lastAlarm = now;
        String line = "ALARM: " + (s.t.missile ? "a missile is flying at your land" : s.c.name() + ", enemy, " + Math.round(n.landDist(lv, s.c.x(), s.c.z())) + " blocks from your land") + ".";
        UUID told = AirCrew.officer(lv, n.holder, "track", line);
        for (ServerPlayer p : members(lv.getServer(), n.holder)) {
            if (!p.getUUID().equals(told)) say(p, line, false);
            if (n.holder.equals(holder((ServerLevel) p.level(), p.blockPosition()))) p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 4f, 1.4f);
        }
        STATIONS.removeIf(b -> ChunkGate.has(lv, b) && !lv.getBlockState(b).is(AirDefBlocks.STATION.get()));
        for (BlockPos b : STATIONS) if (ChunkGate.has(lv, b) && n.holder.equals(holder(lv, b))) lv.playSound(null, b, SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 3f, 0.6f);
    }

    /** Right-click on a radar or launcher: says its state in one line; a launcher takes rounds from the hand. */
    public static void useUnit(ServerPlayer p, BlockPos origin) {
        ServerLevel lv = p.serverLevel();
        AirDefData d = AirDefData.get(p.server);
        Rec r = lv.dimension() == Level.OVERWORLD ? d.units.get(origin.asLong()) : null;
        if (r == null) {
            if (lv.dimension() == Level.OVERWORLD && !holder(lv, origin).isEmpty()) say(p, AirDef.on() ? "It is being connected. Try again in a moment." : AirDef.OFF_TEXT, true);
            return;
        }
        Claim c = Site.claimAt(lv, origin.getX(), origin.getZ());
        if (c == null || !c.isMember(p.getUUID()) && !user(p.getUUID(), Site.holding(c))) { say(p, "This belongs to somebody else.", true); return; }
        refresh(lv, d, r);
        if (d.units.get(r.pos) != r) return;
        ItemStack hand = p.getMainHandItem();
        String add = "";
        if (!r.unit.radar() && hand.is(round(r.unit))) {
            if (!AirDef.on()) add = " " + AirDef.OFF_TEXT;
            else if (r.rounds + r.queued >= max(r.unit)) add = " It is full.";
            else if (r.queued > 0 && !r.payer.getBoolean("own")) add = " Bought rounds are being loaded first.";
            else { if (AirDef.isUsed(hand)) r.worn++; hand.shrink(1); queue(lv, r, 1, own(), 0); r.state = state(lv, d, r, live(r)); add = " One missile goes in now."; }
        }
        String line = label(d, r) + ": ";
        if (r.unit.radar()) line += r.state == State.READY ? "working, sees " + AirContacts.range(r.unit) + " blocks" + (r.unit == Unit.STATION ? ", " + 2 * r.half + " degrees wide." : ".") : refusal(r);
        else line += r.rounds + " of " + max(r.unit) + " rounds" + (r.queued > 0 ? " (+" + r.queued + ")" : "") + ", " + modeName(r.mode) + ", " + (r.radar == 0 ? "no radar." : "radar linked.");
        p.displayClientMessage(Component.literal(line + add), true);
    }

    // ------------------------------------------------------------------ stations
    private record Desk(BlockPos at, Claim claim, String holder, boolean full, boolean boss, String error) {}
    private static Desk desk(ServerPlayer p, BlockPos station) {
        ServerLevel lv = p.serverLevel();
        String why = "";
        Claim c = null;
        if (lv.dimension() != Level.OVERWORLD || !ChunkGate.has(lv, station) || !lv.getBlockState(station).is(AirDefBlocks.STATION.get())) why = "The station is gone.";
        else if (!p.isAlive() || p.distanceToSqr(Vec3.atCenterOf(station)) > 64) why = "You are too far from the station.";
        else if ((c = Site.claimAt(lv, station.getX(), station.getZ())) == null) why = "The station has to stand on your own land.";
        else if (!c.isMember(p.getUUID()) && !user(p.getUUID(), Site.holding(c))) why = "This station belongs to somebody else.";
        else if (!PowerGrid.powered(lv, station)) why = "The station has no power.";
        if (!why.isEmpty()) return new Desk(station, c, "", false, false, why);
        String h = Site.holding(c);
        boolean full = user(p.getUUID(), h);
        return new Desk(station, c, h, full, full && Heli.boss(p, c), "");
    }
    private static boolean visible(ServerPlayer p, Desk k, Rec r) {
        if (!r.holder.equals(k.holder)) return false;
        if (k.full) return true;
        BlockPos b = BlockPos.of(r.pos);
        Claim c = Site.claimAt(p.serverLevel(), b.getX(), b.getZ());
        return c != null && c.isMember(p.getUUID());
    }

    /** Right-click on a station: rights, power, then a "scope" Snap with open = true. */
    public static void openStation(ServerPlayer p, BlockPos station) {
        Desk k = desk(p, station);
        if (!k.error.isEmpty()) { say(p, k.error, true); return; }
        STATIONS.add(station.immutable());
        send(p, station, k, true, AirDef.on() ? "" : AirDef.OFF_TEXT);
    }
    private static void send(ServerPlayer p, BlockPos station, Desk k, boolean open, String say) {
        CompoundTag t = scope(p, k, open, say);
        t.putLong("station", station.asLong());
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new AirDefNet.Snap("scope", t));
    }

    // ------------------------------------------------------------------ packets
    static void handle(ServerPlayer p, BlockPos station, String action, CompoundTag data) {
        Desk k = desk(p, station);
        if (!k.error.isEmpty()) { say(p, k.error, true); return; }
        STATIONS.add(station.immutable());
        send(p, station, k, action.equals("open"), act(p, k, action, data));
    }
    /** self-check: the same way in, but the answer comes back as text */
    static String ask(ServerPlayer p, BlockPos station, String action, CompoundTag data) {
        Desk k = desk(p, station);
        return k.error.isEmpty() ? act(p, k, action, data) : k.error;
    }
    static CompoundTag snapshot(ServerPlayer p, BlockPos station) { Desk k = desk(p, station); return k.error.isEmpty() ? scope(p, k, true, "") : null; }

    private static String act(ServerPlayer p, Desk k, String action, CompoundTag t) {
        if (action.equals("open") || action.equals("look")) return AirDef.on() ? "" : AirDef.OFF_TEXT;
        if (!AirDef.on() && !action.equals("stop")) return AirDef.OFF_TEXT;
        ServerLevel lv = p.serverLevel();
        AirDefData d = AirDefData.get(p.server);
        Net n = AirContacts.net(k.holder);
        switch (action) {
            case "alarm" -> {
                if (!k.full) return "Only the owner or the company can change the alarm.";
                boolean on = t.getBoolean("on");
                if (on) d.quiet.remove(k.holder); else d.quiet.add(k.holder);
                d.setDirty();
                return on ? "Alarm is on." : "Alarm is off.";
            }
            case "friend" -> { return friend(p, k, d, t.getString("name").trim(), t.getBoolean("add")); }
            default -> {}
        }
        Rec r = d.units.get(t.getLong("p"));
        if (r == null || !visible(p, k, r)) return "That radar or launcher is not in your network.";
        boolean radar = r.unit.radar();
        String name = label(d, r);
        switch (action) {
            case "mode" -> {
                if (radar) return "A radar does not shoot.";
                Mode m = t.contains("m", net.minecraft.nbt.Tag.TAG_STRING) ? t.getString("m").equals("AUTO") ? Mode.AUTO : t.getString("m").equals("ASK") ? Mode.ASK : Mode.HOLD
                        : t.getInt("m") >= 0 && t.getInt("m") < 3 ? Mode.values()[t.getInt("m")] : Mode.HOLD;
                if (m == Mode.AUTO && !k.boss) return "Only the owner or a partner of the company can choose Automatic.";
                BlockPos center = m == Mode.AUTO ? AirCrew.of(p, k.at) : null;
                if (m == Mode.AUTO && !AirCrew.onDuty(lv, k.holder, center)) return "Automatic needs a hired crew at work in this control center. " + AirCrew.missing(lv, center) + " Use Ask me until then.";
                r.mode = m;
                r.center = center == null ? 0 : center.asLong();
                if (m == Mode.HOLD) { if (n.ask != null && n.ask.rec == r.pos) n.ask = null; AirShots.cancel(r); }
                d.setDirty();
                return name + ": " + modeName(m) + ".";
            }
            case "fire" -> { return fire(p, d, n, r, t.getInt("e"), t.getBoolean("sure")); }
            case "answer" -> {
                long[] c = CONFIRM.get(p.getUUID());
                boolean yes = t.getBoolean("yes");
                if (c != null && c[0] == r.pos && c[1] == t.getInt("e")) {
                    if (yes) return fire(p, d, n, r, t.getInt("e"), true);
                    CONFIRM.remove(p.getUUID());
                    return "No shot.";
                }
                if (n.ask == null || n.ask.rec != r.pos || n.ask.entity != t.getInt("e") || lv.getGameTime() > n.ask.until) return "That question is over.";
                Seen s = n.seen.get(n.ask.entity);
                n.ask = null;
                if (!yes) { if (s != null) s.askAgain = Long.MAX_VALUE; return "No shot."; }
                return fire(p, d, n, r, t.getInt("e"), false);
            }
            case "reload" -> { return reload(p, k, lv, d, r, t.getInt("n"), t.getBoolean("own")); }
            case "stop" -> {
                if (r.queued <= 0) return "Nothing is waiting there.";
                if (!awake(lv, r)) return "Nobody is near it: that launcher is asleep.";
                boolean own = r.payer.getBoolean("own");
                long back = refund(lv, r);
                r.state = state(lv, d, r, live(r));
                return own ? "Stopped. The missiles lie beside the launcher." : "Stopped. " + Money.fmt(back) + " went back to the account that paid.";
            }
            case "link" -> {
                if (radar) return "That is a radar.";
                long to = t.getLong("r");
                Rec o = to == 0 ? null : d.units.get(to);
                if (to != 0 && (o == null || !visible(p, k, o) || !fits(r, o))) return r.unit == Unit.STOLB ? "The Stolb battery needs a Stolb radar within " + AirDef.STOLB_LINK + " blocks." : r.unit == Unit.BATTERY ? "The battery needs an array radar within " + AirDef.BATTERY_LINK + " blocks or a radar station within " + RadarStation.LINK + "." : "That radar is too far away.";
                r.radar = to;
                link(d, r);
                d.setDirty();
                return r.radar == 0 ? name + ": no radar in reach." : name + " follows " + label(d, d.units.get(r.radar)) + ".";
            }
            case "turn" -> {
                float f = t.getFloat("f");
                if (!r.unit.arrayLike() || !Float.isFinite(f)) return "Only a sector radar can be turned.";
                if (Float.isNaN(live(r).cur)) live(r).cur = r.facing;
                r.facing = Mth.wrapDegrees(f);
                d.setDirty();
                return name + " turns.";
            }
            case "off" -> {
                if (!radar) return "Set a launcher to Hold instead.";
                r.off = t.getBoolean("off");
                if (r.state != State.ASLEEP) r.state = state(lv, d, r, live(r));
                d.setDirty();
                return name + (r.off ? " is off." : " is on.");
            }
            default -> { return ""; }
        }
    }

    private static String fire(ServerPlayer p, AirDefData d, Net n, Rec r, int entity, boolean sure) {
        ServerLevel lv = p.serverLevel();
        if (r.unit.radar()) return "A radar does not shoot.";
        if (r.state != State.ASLEEP || awake(lv, r)) { refresh(lv, d, r); if (d.units.get(r.pos) != r) return "That launcher is gone."; }
        String why = refusal(r);
        if (!why.isEmpty()) return label(d, r) + ": " + why;
        Seen s = n.seen.get(entity);
        if (s == null || s.t.gone()) return "That contact is gone.";
        why = AirShots.mayFire(lv, n, s.t.e, p, true, false);
        if (why.isEmpty()) why = AirShots.reach(lv, r, s);
        if (!why.isEmpty()) return why;
        Side side = AirContacts.side(lv, n, s.t);
        if (side == Side.OTHER) {
            String pilot = pilot(s.t.e);
            long[] c = CONFIRM.get(p.getUUID());
            // "sure" only counts after the question was really shown for this craft
            if (!sure || c == null || c[0] != r.pos || c[1] != entity) {
                CONFIRM.put(p.getUUID(), new long[]{r.pos, entity, lv.getGameTime() + 400});
                return "This is not an enemy. " + (pilot.isEmpty() ? "Nobody is aboard." : pilot + " is flying it.") + " Really fire?";
            }
            CONFIRM.remove(p.getUUID());
            if (!pilot.isEmpty()) return AirShots.announce(lv, r, s.t.e, p);
        }
        why = AirShots.launch(lv, r, s.t.e, p, true);
        return why.isEmpty() ? AirShots.FIRED : why;
    }
    private static String pilot(Entity e) {
        for (Entity x : e.getIndirectPassengers()) if (x instanceof Player who) return who.getGameProfile().getName();
        return "";
    }

    private static String reload(ServerPlayer p, Desk k, ServerLevel lv, AirDefData d, Rec r, int want, boolean own) {
        if (r.unit.radar()) return "A radar needs no missiles.";
        if (!awake(lv, r)) return "Nobody is near it: that launcher is asleep.";
        refresh(lv, d, r);
        if (d.units.get(r.pos) != r || !r.holder.equals(k.holder)) return "That launcher is gone.";
        int n = Math.min(Math.max(1, want), max(r.unit) - r.rounds - r.queued);
        if (n <= 0) return r.queued > 0 ? "It is already being filled." : "It is full.";
        String what = r.unit.longRange() ? "interceptor" : "SAM";
        if (own) {
            if (r.queued > 0 && !r.payer.getBoolean("own")) return "Bought missiles are being loaded first.";
            Item it = round(r.unit);
            int have = 0;
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(it)) have += p.getInventory().getItem(i).getCount();
            n = Math.min(n, have);
            if (n <= 0) return "You carry no " + what + " missile.";
            int left = n;
            for (int i = 0; i < p.getInventory().getContainerSize() && left > 0; i++) {
                ItemStack st = p.getInventory().getItem(i);
                if (st.is(it)) { int x = Math.min(left, st.getCount()); if (AirDef.isUsed(st)) r.worn += x; st.shrink(x); left -= x; }
            }
            queue(lv, r, n, own(), 0);
        } else {
            long each = reloadEach(r.unit);
            if (each <= 0) return "Nobody sells that missile right now.";
            boolean company = k.holder.startsWith("c:");
            if (company && !k.boss) return "Only a partner of the company may spend its money. You can load missiles you carry.";
            if (r.queued > 0 && r.payer.getBoolean("own")) return "Missiles from your bag are being loaded first.";
            if (r.queued > 0 && r.paidEach != each) return "Wait until the missiles that are on the way are in.";
            // the waiting rounds have one payer: ask before anything is charged
            Account pays = new Account(p.getUUID(), company ? k.holder.substring(2) : Business.payerOf(p));
            Account was = r.queued > 0 ? Account.load(r.payer) : pays;
            if (!was.equals(pays) && (pays.bizId().isEmpty() || !was.bizId().equals(pays.bizId()))) return "Missiles somebody else paid for are still being loaded. Try again when they are in.";
            Heli.Paid paid = Heli.pay(p, company ? k.holder.substring(2) : "", each * n, n + " " + what + " missile" + (n == 1 ? "" : "s"));
            if (paid.error() != null) return paid.error();
            queue(lv, r, n, new Account(p.getUUID(), paid.biz()).save(), each);
            r.state = state(lv, d, r, live(r));
            return n + " missile" + (n == 1 ? "" : "s") + " bought for " + Money.fmt(each * n) + ". One goes in every " + AirDef.RELOAD_TICKS / 20 + " seconds.";
        }
        r.state = state(lv, d, r, live(r));
        return n + " missile" + (n == 1 ? "" : "s") + " taken from your bag. One goes in every " + AirDef.RELOAD_TICKS / 20 + " seconds.";
    }

    private static String friend(ServerPlayer p, Desk k, AirDefData d, String name, boolean add) {
        if (!k.boss) return "Only the owner or a partner of the company can change the friends list.";
        if (name.isEmpty() || name.length() > 16) return "Type the name of a player.";
        Set<UUID> who = d.friends.computeIfAbsent(k.holder, x -> new LinkedHashSet<>());
        String say;
        if (add) {
            ServerPlayer f = p.server.getPlayerList().getPlayerByName(name);
            if (f == null) for (ServerPlayer x : TEST.values()) if (x.getGameProfile().getName().equalsIgnoreCase(name)) f = x;
            if (f == null) say = name + " has to be online to be added.";
            else if (who.size() >= 64) say = "The list is full.";
            else { who.add(f.getUUID()); say = f.getGameProfile().getName() + " is a friend now: never a target."; }
        } else say = who.removeIf(u -> name(p.server, u).equalsIgnoreCase(name)) ? name + " is off the friends list." : name + " is not on the list.";
        if (who.isEmpty()) d.friends.remove(k.holder);
        d.setDirty();
        return say;
    }
    private static String name(MinecraftServer s, UUID u) {
        ServerPlayer p = online(s, u);
        if (p != null) return p.getGameProfile().getName();
        var cache = s.getProfileCache();
        return cache == null ? u.toString().substring(0, 8) : cache.get(u).map(com.mojang.authlib.GameProfile::getName).orElse(u.toString().substring(0, 8));   // never asks the web
    }

    private static CompoundTag scope(ServerPlayer p, Desk k, boolean open, String say) {
        AirDefData d = AirDefData.get(p.server);
        ServerLevel lv = p.serverLevel();
        long now = lv.getGameTime();
        CompoundTag t = new CompoundTag();
        t.putBoolean("open", open); t.putString("holder", k.holder);
        String label = k.claim.ownerLabel();
        t.putString("name", label.isEmpty() ? "Your land" : label);
        CompoundTag me = new CompoundTag(); me.putDouble("x", p.getX()); me.putDouble("z", p.getZ()); t.put("me", me);
        ListTag us = new ListTag(); Set<Long> mine = new LinkedHashSet<>();
        for (Rec r : d.units.values()) if (visible(p, k, r)) { us.add(view(r).save()); mine.add(r.pos); }
        t.put("units", us);
        Net n = AirContacts.net(k.holder);
        ListTag cs = new ListTag();
        for (Seen s : n.seen.values()) if (k.full || s.by.keySet().stream().anyMatch(mine::contains)) cs.add(s.c.save());
        t.put("contacts", cs);
        long[] c = CONFIRM.get(p.getUUID());
        if (c != null && now <= c[2] && mine.contains(c[0])) t.put("ask", question(c[0], (int) c[1], c[2], n, true));   // sure = answer with fire + sure (or answer + yes)
        else if (n.ask != null && mine.contains(n.ask.rec)) t.put("ask", question(n.ask.rec, n.ask.entity, n.ask.until, n, false));
        for (AirShots.Pending w : AirShots.PENDING) if (mine.contains(w.rec.pos)) { t.put("warn", question(w.rec.pos, w.entity, w.until, n, false)); break; }
        t.putBoolean("alarm", !d.quiet.contains(k.holder)); t.putBoolean("boss", k.boss);
        BlockPos center = AirCrew.of(p, k.at);
        boolean crew = AirCrew.onDuty(lv, k.holder, center);
        t.putBoolean("crew", crew);
        if (!crew) t.putString("crewWhy", AirCrew.missing(lv, center));
        var site = net.indcomplex.milbase.MilBase.on() ? net.indcomplex.garrison.GuardSites.at(p.server, p.getUUID(), k.at) : null;
        if (site != null) t.putString("site", site.key());   // the button Automation
        CompoundTag each = new CompoundTag();
        each.putLong("SAM", reloadEach(Unit.SAM)); each.putLong("BATTERY", reloadEach(Unit.BATTERY)); each.putLong("STOLB", reloadEach(Unit.STOLB));
        t.put("reloadEach", each);
        ListTag fs = new ListTag();
        if (k.full) for (UUID u : d.friends.getOrDefault(k.holder, Set.of())) fs.add(net.minecraft.nbt.StringTag.valueOf(name(p.server, u)));
        t.put("friends", fs);
        t.putString("say", say); t.putLong("now", now);
        return t;
    }
    private static CompoundTag question(long rec, int entity, long until, Net n, boolean sure) {
        CompoundTag q = new CompoundTag();
        q.putLong("p", rec); q.putInt("e", entity); q.putLong("until", until); q.putBoolean("sure", sure);
        Seen s = n.seen.get(entity);
        q.putString("pilot", s == null ? "" : pilot(s.t.e));
        return q;
    }

    // ------------------------------------------------------------------ read by screens, wall display and map (SCREENS); cached, no world access
    /** Holder of the land at pos, "" when nobody owns it; nation-owned base units use "n:<nation>" when unclaimed. */
    public static String holder(ServerLevel lv, BlockPos pos) {
        String h = Site.holding(Site.claimAt(lv, pos.getX(), pos.getZ()));
        if (!h.isEmpty()) return h;
        if (ChunkGate.has(lv, pos) && lv.getBlockEntity(pos) instanceof AirUnitBE u && u.nation != null && !u.nation.isEmpty()) return "n:" + u.nation;
        return "";
    }
    /** Every holder whose whole network this player may see (owner or company member). Partners of one lot use the station. */
    public static List<String> holders(ServerPlayer p) {
        Set<String> out = new LinkedHashSet<>();
        for (Rec r : AirDefData.get(p.server).units.values()) if (!r.holder.isEmpty() && !out.contains(r.holder) && user(p.getUUID(), r.holder)) out.add(r.holder);
        return List.copyOf(out);
    }
    private static View view(Rec r) { return new View(r.pos, r.unit, r.state, r.mode, r.rounds, r.unit == Unit.STATION ? r.half : max(r.unit), r.queued, r.radar, r.unit.arrayLike() ? live(r).facing(r) : r.facing, r.checked); }
    public static List<View> units(MinecraftServer s, String holder) {
        List<View> out = new ArrayList<>();
        if (!holder.isEmpty()) for (Rec r : AirDefData.get(s).units.values()) if (r.holder.equals(holder)) out.add(view(r));
        return out;
    }
    public static List<Contact> contacts(MinecraftServer s, String holder) {
        List<Contact> out = new ArrayList<>();
        Net n = AirContacts.NETS.get(holder);
        if (n != null) for (Seen x : n.seen.values()) out.add(x.c);
        return out;
    }
}
