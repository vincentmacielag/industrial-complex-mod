/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.moonbase;

import net.indcomplex.core.CalmTeleport;
import net.indcomplex.economy.Bank;
import net.indcomplex.space.Big;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.Vehicle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Cargo, the build queue, crew and the placing of modules. The record is the only truth. */
public final class Base {
    private Base() {}

    public static final int CENTRE = 100000;
    /** the base stands north of the site centre, clear of where a lander comes down */
    static final int NORTH = -18;
    /** site offsets from the centre; the sixth owner is refused */
    static final int[][] SLOTS = {{0, 0}, {300, 0}, {-300, 0}, {0, 300}, {0, -300}};
    public static final int STEPS = 10, STEP_TICKS = 600, MODULE_TICKS = STEPS * STEP_TICKS;
    static final int FLIGHT_TICKS = 20 * 60 * 8, MANIFEST_SLOTS = 12, MAX_HELPERS = 2;
    public static final long CHARTER_FEE = 25000, OWN_SHIP_FEE = 8960, CREW_WAGE = 1500;
    static final int SHIFT_TICKS = 24000;
    /** ground a module may replace, besides air */
    public static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("indcomplex", "moon_ground"));

    /** done modules that have had their repair pass since the server started */
    private static final Set<String> CHECKED = new HashSet<>();

    public static List<String> owners(MinecraftServer s) {
        List<String> out = new ArrayList<>();
        CompoundTag all = BaseData.get(s).bases();
        for (String k : all.getAllKeys()) if (all.getCompound(k).contains("slot")) out.add(k);
        return out;
    }
    static boolean inGarage(ServerLevel lv, BlockPos pos) {
        if (lv.dimension() != Moonbase.MOON) return false;
        ModulePlans.Type t = ModulePlans.type("garage");
        for (String key : owners(lv.getServer())) {
            CompoundTag b = record(lv.getServer(), key);
            if (!b.contains("y") || !powered(b)) continue;
            for (Tag x : list(b, "modules")) {
                CompoundTag m = (CompoundTag) x;
                if (m.getString("type").equals("garage") && done(m) && ModulePlans.outer(t, origin(b, t, m.getInt("n"))).isInside(pos)) return true;
            }
        }
        return false;
    }
    public static CompoundTag record(MinecraftServer s, String owner) { return BaseData.get(s).bases().getCompound(owner); }

    static void init() {
        NeoForge.EVENT_BUS.addListener(Base::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> CHECKED.clear());
        // a company that closes or changes hands takes its base along
        OwnerKey.RENAMES.add((from, to) -> {
            MinecraftServer s = ServerLifecycleHooks.getCurrentServer();
            if (s == null) return;
            BaseData d = BaseData.get(s);
            if (!d.bases().contains(from) || d.bases().contains(to)) return;
            d.bases().put(to, d.bases().getCompound(from));
            d.bases().remove(from);
            d.setDirty();
        });
    }

    // ------------------------------------------------------------------ where
    public static BlockPos site(CompoundTag b) {
        int slot = b.getInt("slot");
        return new BlockPos(CENTRE + SLOTS[slot][0], b.contains("y") ? b.getInt("y") : 64, CENTRE + SLOTS[slot][1] + NORTH);
    }
    static BlockPos origin(CompoundTag b, ModulePlans.Type t, int n) {
        return site(b).offset(t.spots()[n][0], 0, t.spots()[n][1]);
    }
    /** the base whose site is within 128 blocks, or "" */
    public static String ownerNear(MinecraftServer s, BlockPos pos) {
        CompoundTag all = BaseData.get(s).bases();
        for (String key : all.getAllKeys()) {
            CompoundTag b = all.getCompound(key);
            if (!b.contains("slot")) continue;
            BlockPos at = site(b);
            if (Math.abs(at.getX() - pos.getX()) <= 128 && Math.abs(at.getZ() - pos.getZ()) <= 128) return key;
        }
        return "";
    }
    static boolean takeSlot(BaseData d, CompoundTag b) {
        if (b.contains("slot")) return true;
        Set<Integer> used = new HashSet<>();
        for (String k : d.bases().getAllKeys()) if (d.bases().getCompound(k).contains("slot")) used.add(d.bases().getCompound(k).getInt("slot"));
        for (int i = 0; i < SLOTS.length; i++) if (!used.contains(i)) { b.putInt("slot", i); d.setDirty(); return true; }
        return false;
    }

    // ------------------------------------------------------------------ the record
    public static ListTag list(CompoundTag b, String key) {
        if (!b.contains(key)) b.put(key, new ListTag());
        return b.getList(key, Tag.TAG_COMPOUND);
    }
    static CompoundTag kits(CompoundTag b) {
        if (!b.contains("kits")) b.put("kits", new CompoundTag());
        return b.getCompound("kits");
    }
    static int count(CompoundTag b, String type) {
        int n = 0;
        for (Tag m : list(b, "modules")) if (((CompoundTag) m).getString("type").equals(type)) n++;
        return n;
    }
    static boolean done(CompoundTag m) { return m.getInt("ticks") >= MODULE_TICKS; }
    public static boolean powered(CompoundTag b) {
        for (Tag m : list(b, "modules")) if (((CompoundTag) m).getString("type").equals("power") && done((CompoundTag) m)) return true;
        return false;
    }
    static boolean pending(CompoundTag b) {
        for (Tag m : list(b, "modules")) if (!done((CompoundTag) m)) return true;
        return false;
    }

    // ------------------------------------------------------------------ queue
    static String build(CompoundTag b, String type) {
        ModulePlans.Type t = ModulePlans.type(type);
        if (t == null) return "Unknown module.";
        int have = count(b, type);
        if (have >= t.spots().length) return "This base has all the " + t.name() + " spots filled.";
        String kit = ModulePlans.kit(t);
        if (kits(b).getInt(kit) < 1) return "No " + t.name() + " kit at the base. Send one as cargo.";
        kits(b).putInt(kit, kits(b).getInt(kit) - 1);
        CompoundTag m = new CompoundTag();
        m.putString("type", type);
        m.putInt("n", have);
        list(b, "modules").add(m);
        return t.name() + " queued.";
    }
    /** only a module nothing has been done on; the kit goes back to the base */
    static String cancel(CompoundTag b, int i) {
        ListTag all = list(b, "modules");
        if (i < 0 || i >= all.size() || i != all.size() - 1 && all.getCompound(i).getString("type").equals(all.getCompound(all.size() - 1).getString("type")))
            return "Cancel the last one of that kind first.";
        CompoundTag m = all.getCompound(i);
        if (m.getInt("ticks") > 0) return "Work has started on it.";
        String kit = m.getString("type") + "_kit";
        kits(b).putInt(kit, kits(b).getInt(kit) + 1);
        all.remove(i);
        return "Cancelled, the kit is back in the base store.";
    }
    /** one step of 100 ticks of work by so many builders */
    static void work(CompoundTag b, int builders, long seed) {
        for (Tag x : list(b, "modules")) {
            if (builders <= 0) return;
            CompoundTag m = (CompoundTag) x;
            if (done(m)) continue;
            if (m.getInt("stall") > 0) { m.putInt("stall", m.getInt("stall") - 100); builders--; continue; }
            int before = m.getInt("ticks");
            m.putInt("ticks", before + 100);
            builders--;
            // once per module a robot can jam half way (15 in 100)
            if (before < MODULE_TICKS / 2 && before + 100 >= MODULE_TICKS / 2
                    && new java.util.Random(seed ^ m.getString("type").hashCode() * 31L + m.getInt("n")).nextInt(100) < 15) m.putInt("stall", 6000);
        }
    }

    /** 041 moon2: after a change to a record from outside */
    public static void changed(MinecraftServer s) { BaseData.get(s).setDirty(); }
    // 040 moonsci: the base store as the scientists use it
    public static final int STORE_MOST = 60;
    /** puts as much of the stack away as fits and shrinks it by that */
    public static void stash(CompoundTag b, ItemStack st, MinecraftServer s) {
        ListTag all = list(b, "store");
        for (int i = 0; i < all.size() && !st.isEmpty(); i++) {
            ItemStack has = ItemStack.parse(s.registryAccess(), all.getCompound(i)).orElse(ItemStack.EMPTY);
            if (has.isEmpty() || !ItemStack.isSameItemSameComponents(has, st) || has.getCount() >= has.getMaxStackSize()) continue;
            int n = Math.min(st.getCount(), has.getMaxStackSize() - has.getCount());
            has.grow(n);
            st.shrink(n);
            all.set(i, has.save(s.registryAccess()));
        }
        while (!st.isEmpty() && all.size() < STORE_MOST) all.add(st.split(st.getMaxStackSize()).save(s.registryAccess()));
    }
    public static int stored(CompoundTag b, net.minecraft.world.item.Item item) {
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString();
        int n = 0;
        for (Tag x : list(b, "store")) if (((CompoundTag) x).getString("id").equals(id)) n += Math.max(1, ((CompoundTag) x).getInt("count"));
        return n;
    }
    /** takes up to n out of the store and says how many it got */
    public static int draw(CompoundTag b, net.minecraft.world.item.Item item, int n, MinecraftServer s) {
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString();
        ListTag all = list(b, "store");
        int got = 0;
        for (int i = all.size() - 1; i >= 0 && got < n; i--) {
            if (!all.getCompound(i).getString("id").equals(id)) continue;
            ItemStack has = ItemStack.parse(s.registryAccess(), all.getCompound(i)).orElse(ItemStack.EMPTY);
            if (has.isEmpty()) continue;
            int k = Math.min(n - got, has.getCount());
            got += k;
            has.shrink(k);
            if (has.isEmpty()) all.remove(i); else all.set(i, has.save(s.registryAccess()));
        }
        return got;
    }
    public static boolean finished(CompoundTag b, String type) {
        for (Tag m : list(b, "modules")) if (((CompoundTag) m).getString("type").equals(type) && done((CompoundTag) m)) return true;
        return false;
    }

    // ------------------------------------------------------------------ cargo
    /** put a stack on the manifest; false = the hold is full */
    static boolean load(CompoundTag b, ItemStack st, ServerPlayer p) {
        ListTag m = list(b, "manifest");
        if (st.isEmpty() || m.size() >= MANIFEST_SLOTS) return false;
        m.add(st.save(p.registryAccess()));
        return true;
    }
    static boolean ownShip(MinecraftServer s, String owner) {
        for (Vehicle v : SpaceData.get(s).vehiclesOf(owner)) if (Big.ARGOSY.equals(v.type) && v.state == Vehicle.State.READY) return true;
        return false;
    }
    public static long fee(MinecraftServer s, String owner) { return ownShip(s, owner) ? OWN_SHIP_FEE : CHARTER_FEE; }
    /** the manifest becomes a flight; the fee is paid by the caller first */
    static void depart(CompoundTag b) {
        CompoundTag f = new CompoundTag();
        f.putInt("left", FLIGHT_TICKS);
        f.put("items", list(b, "manifest").copy());
        list(b, "transit").add(f);
        b.put("manifest", new ListTag());
    }
    static void land(CompoundTag b, ListTag items, MinecraftServer s) {
        for (Tag x : items) {
            CompoundTag raw = (CompoundTag) x;
            ItemStack st = ItemStack.parse(s.registryAccess(), raw).orElse(ItemStack.EMPTY);
            if (st.isEmpty()) { list(b, "store").add(raw.copy()); continue; }   // unknown item: keep it as written
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
            if (Moonbase.KITS.contains(id)) { kits(b).putInt(id, kits(b).getInt(id) + st.getCount()); continue; }
            if (st.is(Moonbase.BUILDER.get())) {
                int take = Math.min(st.getCount(), MAX_HELPERS - b.getInt("robots"));
                b.putInt("robots", b.getInt("robots") + take);
                st.shrink(take);
                if (st.isEmpty()) continue;
            }
            list(b, "store").add(st.save(s.registryAccess()));
        }
    }

    // ------------------------------------------------------------------ ticking
    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer s = e.getServer();
        int t = s.getTickCount();
        if (!Moonbase.on() || t % 10 != 0) return;
        BaseData d = BaseData.get(s);
        ServerLevel moon = s.getLevel(Moonbase.MOON);
        for (String key : d.bases().getAllKeys()) {
            CompoundTag b = d.bases().getCompound(key);
            if (!b.contains("slot")) continue;
            boolean online = !OwnerKey.online(s, key).isEmpty();
            if (t % 100 == 0 && online) advance(s, d, key, b);
            if (moon != null) visit(s, moon, d, key, b);
        }
    }
    /** 100 ticks of the base while a member is online */
    static void advance(MinecraftServer s, BaseData d, String key, CompoundTag b) {
        ListTag transit = list(b, "transit");
        for (int i = transit.size() - 1; i >= 0; i--) {
            CompoundTag f = transit.getCompound(i);
            f.putInt("left", f.getInt("left") - 100);
            d.setDirty();
            if (f.getInt("left") > 0) continue;
            land(b, f.getList("items", Tag.TAG_COMPOUND), s);
            net.indcomplex.prog3.Projects.moonCargo(s, key);
            transit.remove(i);
            net.indcomplex.moon2.Firsts.cargoLanded(s, key, f);
            for (ServerPlayer p : OwnerKey.online(s, key)) p.sendSystemMessage(net.minecraft.network.chat.Component.literal("Moon cargo has landed at your base."));
        }
        // 040 moonsci: below
        net.indcomplex.space.lab.Scientists.work(s, key, b);
        if (b.getInt("sci") > 0) d.setDirty();   // the store, the pay and the clock belong in one save, also when nothing is being built
        if (!pending(b)) return;
        int builders = b.getInt("robots");
        int crew = b.getInt("crew");
        if (crew > 0) {
            if (b.getInt("paid") <= 0 && b.hasUUID("hirer")) {   // a shift is paid in advance, and only when there is work
                ServerPlayer boss = s.getPlayerList().getPlayer(b.getUUID("hirer"));
                if (boss != null && Bank.charge(boss, CREW_WAGE * crew, "Moon base crew, one day")) b.putInt("paid", SHIFT_TICKS);
            }
            if (b.getInt("paid") > 0) { b.putInt("paid", b.getInt("paid") - 100); builders += crew; }
        }
        work(b, builders, key.hashCode());
        d.setDirty();
    }
    /** a member is near on the moon: put up what has been built */
    private static void visit(MinecraftServer s, ServerLevel moon, BaseData d, String key, CompoundTag b) {
        BlockPos at = site(b);
        boolean near = false;
        for (ServerPlayer p : OwnerKey.online(s, key))
            if (p.level() == moon && Math.abs(p.getX() - at.getX()) < 160 && Math.abs(p.getZ() - at.getZ()) < 160) near = true;
        Crew.show(moon, b, key, near);
        if (!near || list(b, "modules").isEmpty()) return;
        if (!b.contains("y")) {
            if (!moon.hasChunkAt(at)) return;
            int y = moon.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) - 1;
            if (y <= moon.getMinBuildHeight()) y = 64;
            b.putInt("y", y);
            d.setDirty();
        }
        for (Tag x : list(b, "modules")) {
            CompoundTag m = (CompoundTag) x;
            ModulePlans.Type type = ModulePlans.type(m.getString("type"));
            if (type == null || m.getInt("n") >= type.spots().length) continue;
            BlockPos o = origin(b, type, m.getInt("n"));
            BoundingBox box = ModulePlans.outer(type, o);
            if (!moon.hasChunksAt(box.minX() - 1, box.minZ() - 1, box.maxX() + 1, box.maxZ() + 1)) continue;
            if (place(moon, type, o, m, key + "/" + m.getString("type") + m.getInt("n"))) { d.setDirty(); return; }   // one module per pass
        }
    }
    /** 040 moonsci: one of our own parts that should be another part by now */
    static boolean swap(BlockState now, BlockState want) { return now != want && ModulePlans.ours(now); }
    static boolean free(ServerLevel lv, BlockPos p) {
        BlockState at = lv.getBlockState(p);
        return at.isAir() || at.is(GROUND) || at.is(Moonbase.ROBOT.get());
    }
    /** brings one module in the world up to its progress; only air and moon ground are ever replaced. True = it changed something. */
    static boolean place(ServerLevel lv, ModulePlans.Type type, BlockPos o, CompoundTag m, String id) {
        List<ModulePlans.Piece> pieces = ModulePlans.pieces(type, o);
        int want = done(m) ? STEPS : m.getInt("ticks") / STEP_TICKS;
        int have = m.getInt("placed");
        BlockPos robot = o.offset(type.half() + 1, 1, type.half());
        if (!done(m) && free(lv, robot)) lv.setBlock(robot, Moonbase.ROBOT.get().defaultBlockState(), 3);
        if (done(m) && lv.getBlockState(robot).is(Moonbase.ROBOT.get())) lv.removeBlock(robot, false);
        boolean repair = done(m) && have >= STEPS && CHECKED.add(id);
        if (have >= want && !repair) return false;
        if (have == 0) {   // level the inside once, moon ground only
            BoundingBox box = ModulePlans.outer(type, o);
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY() + 1, box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
                if (lv.getBlockState(p).is(GROUND)) lv.removeBlock(p, false);
        }
        int to = pieces.size() * want / STEPS;
        for (int i = repair ? 0 : pieces.size() * have / STEPS; i < to; i++) {
            ModulePlans.Piece pc = pieces.get(i);
            if (free(lv, pc.at()) || repair && swap(lv.getBlockState(pc.at()), pc.state())) lv.setBlock(pc.at(), pc.state(), 2);
        }
        if (repair) {   // 040 moonsci: hull of an older layout that has no place in this one
            java.util.Set<BlockPos> kept = new HashSet<>();
            for (ModulePlans.Piece pc : pieces) kept.add(pc.at());
            BoundingBox box = ModulePlans.outer(type, o);
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY() + 1, box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
                if (!kept.contains(p) && ModulePlans.ours(lv.getBlockState(p))) lv.removeBlock(p, false);
        }
        m.putInt("placed", want);
        return true;
    }

    // ------------------------------------------------------------------ console
    /** whose base this console shows: the claim's owner on Earth, the site's owner on the moon */
    static String ownerAt(ServerPlayer p, BlockPos pos) {
        return p.level().dimension() == Moonbase.MOON ? ownerNear(p.server, pos) : OwnerKey.of(p.serverLevel(), pos);
    }
    private static String refuse(ServerPlayer p, BlockPos pos, String owner) {
        if (!Moonbase.on()) return Moonbase.OFF;
        if (!p.level().getBlockState(pos).is(Moonbase.CONSOLE.get()) || p.blockPosition().distSqr(pos) > 100) return "Stand at the console.";
        if (owner.isEmpty()) return "Put the console on land you own (or in a base on the moon).";
        if (!OwnerKey.isMember(owner, p.getUUID())) return "This base belongs to " + OwnerKey.name(p.server, owner) + "; only its members can use it.";
        return null;
    }
    public static void open(ServerPlayer p, BlockPos pos) {
        String owner = ownerAt(p, pos);
        String no = refuse(p, pos, owner);
        if (no != null) { p.sendSystemMessage(net.minecraft.network.chat.Component.literal(no)); return; }
        send(p, pos, owner, "");
    }
    static void act(ServerPlayer p, BlockPos pos, String act, String arg) {
        if (net.indcomplex.space.lab.LabScreen.act(p, pos, act, arg)) return;   // 040 moonsci: a lab machine uses the same screen
        String owner = ownerAt(p, pos);
        String no = refuse(p, pos, owner);
        if (no != null) { p.sendSystemMessage(net.minecraft.network.chat.Component.literal(no)); return; }
        if (act.equals("moonjobs")) { net.indcomplex.space.science.ScienceNet.open(p); return; }   // 040 moonmis
        BaseData d = BaseData.get(p.server);
        CompoundTag b = d.base(owner);
        boolean moon = p.level().dimension() == Moonbase.MOON;
        int i = arg.isEmpty() || !arg.matches("\\d{1,4}") ? -1 : Integer.parseInt(arg);
        String said = switch (act) {
            case "load_hand" -> {
                ItemStack st = p.getMainHandItem();
                if (moon) yield "Cargo is loaded on Earth.";
                if (st.isEmpty()) yield "Hold the stack you want to send.";
                if (!load(b, st.copy(), p)) yield "The hold is full (" + MANIFEST_SLOTS + " stacks).";
                st.setCount(0);
                yield "Loaded.";
            }
            case "load_kits" -> {
                if (moon) yield "Cargo is loaded on Earth.";
                int n = 0;
                for (int k = 0; k < p.getInventory().items.size(); k++) {
                    ItemStack st = p.getInventory().items.get(k);
                    String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
                    if (st.isEmpty() || !(Moonbase.KITS.contains(id) || st.is(Moonbase.BUILDER.get()))) continue;
                    if (!load(b, st.copy(), p)) break;
                    p.getInventory().items.set(k, ItemStack.EMPTY);
                    n++;
                }
                yield n == 0 ? "You carry no module kits or robots, or the hold is full." : "Loaded " + n + " stacks.";
            }
            case "unload" -> {
                ListTag m = list(b, "manifest");
                if (moon || i < 0 || i >= m.size()) yield "Nothing to unload.";
                give(p, m.getCompound(i));
                m.remove(i);
                yield "Unloaded.";
            }
            case "launch" -> {
                if (moon) yield "Cargo is launched from Earth.";
                var job = net.indcomplex.space.SpaceApi.money.accepted(p.server, owner);
                boolean gov = net.indcomplex.moon2.Kinds.MOON_CARGO.equals(job.getString("kind")) && !job.getBoolean("flying");
                if (list(b, "manifest").isEmpty() && !gov) yield "Load something first.";
                if (!list(b, "transit").isEmpty()) yield "One cargo flight at a time.";
                boolean had = b.contains("slot");
                if (!takeSlot(d, b)) yield "All five moon sites are taken.";
                long fee = fee(p.server, owner);
                if (!Bank.charge(p, fee, "Moon cargo flight")) {
                    if (!had) b.remove("slot");
                    yield "You need $" + fee + ".";
                }
                depart(b);
                CompoundTag flight = list(b, "transit").getCompound(list(b, "transit").size() - 1);
                flight.putUUID("by", p.getUUID());
                if (net.indcomplex.progress.Effects.ofKey(p.server, owner, "l4c")) flight.putInt("left", FLIGHT_TICKS / 2);
                if (gov && net.indcomplex.space.contracts.Payouts.board(p.server, owner)) flight.putBoolean("gov", true);
                yield "Launched. It lands after " + flight.getInt("left") / 1200 + " minutes with a member online.";
            }
            case "take" -> {
                ListTag st = list(b, "store");
                if (!moon || i < 0 || i >= st.size()) yield "Take stored goods at the base.";
                give(p, st.getCompound(i));
                st.remove(i);
                yield "Taken.";
            }
            case "build" -> build(b, arg);
            case "starter" -> {
                StringBuilder sb = new StringBuilder();
                for (String k : new String[]{"power", "hab", "pad", "hab"}) sb.append(build(b, k)).append(' ');
                yield sb.toString().trim();
            }
            case "cancel" -> cancel(b, i);
            case "recover" -> {
                ListTag m = list(b, "modules");
                if (i < 0 || i >= m.size() || m.getCompound(i).getInt("stall") <= 600) yield "Nothing is stuck there.";
                m.getCompound(i).putInt("stall", 600);
                yield "Recovery command sent; it carries on in 30 seconds.";
            }
            case "hire" -> {
                if (b.getInt("crew") >= MAX_HELPERS) yield "The base has its full crew.";
                b.putInt("crew", b.getInt("crew") + 1);
                b.putUUID("hirer", p.getUUID());
                yield "Hired. You pay $" + CREW_WAGE + " a day for each, only on days with building to do.";
            }
            case "fire" -> {
                if (b.getInt("crew") <= 0) yield "No crew to let go.";
                b.putInt("crew", b.getInt("crew") - 1);
                yield "Let go.";
            }
            // 040 moonsci: below
            case "sci_hire", "sci_fire" -> net.indcomplex.space.lab.Scientists.staff(p, b, act.equals("sci_hire"));
            case "stash" -> {
                ItemStack st = p.getMainHandItem();
                if (!moon) yield "The base store is on the moon.";
                if (st.isEmpty()) yield "Hold the stack you want to store.";
                int before = st.getCount();
                stash(b, st, p.server);
                yield st.getCount() == before ? "The base store is full." : "Stored.";
            }
            case "home" -> {
                if (!moon) yield "You are on Earth.";
                Life.home(p);
                yield "Coming home.";
            }
            default -> "";
        };
        d.setDirty();
        if (!act.equals("home")) send(p, pos, owner, said);
    }
    private static void give(ServerPlayer p, CompoundTag raw) {
        ItemStack st = ItemStack.parse(p.registryAccess(), raw).orElse(ItemStack.EMPTY);
        if (!st.isEmpty() && !p.getInventory().add(st)) p.drop(st, false);
    }

    // ------------------------------------------------------------------ view
    /** 040 moonsci: a heading between the lines */
    private static void head(ListTag out, String text) {
        CompoundTag t = new CompoundTag();
        t.putString("t", text);
        t.putBoolean("h", true);
        out.add(t);
    }
    private static void line(ListTag out, String text, String... buttons) {
        CompoundTag t = new CompoundTag();
        t.putString("t", text);
        ListTag bs = new ListTag();
        for (int i = 0; i + 2 < buttons.length; i += 3) {
            CompoundTag c = new CompoundTag();
            c.putString("l", buttons[i]); c.putString("a", buttons[i + 1]); c.putString("g", buttons[i + 2]);
            bs.add(c);
        }
        t.put("b", bs);
        out.add(t);
    }
    private static String stackName(MinecraftServer s, CompoundTag raw) {
        ItemStack st = ItemStack.parse(s.registryAccess(), raw).orElse(ItemStack.EMPTY);
        return st.isEmpty() ? raw.getString("id") : st.getCount() + " x " + st.getHoverName().getString();
    }
    static CompoundTag view(ServerPlayer p, String owner, boolean moon) {
        CompoundTag b = BaseData.get(p.server).base(owner);
        ListTag out = new ListTag();
        line(out, b.contains("slot") ? "Site " + (b.getInt("slot") + 1) + " of 5. Power: " + (powered(b) ? "on" : "none, no air until a solar array is up")
                : "No site yet. Your first cargo flight takes one.");
        line(out, "Robots " + b.getInt("robots") + "/2. Crew " + b.getInt("crew") + "/2 at $" + CREW_WAGE + " a day each"
                + (b.getInt("crew") > 0 && b.getInt("paid") <= 0 && pending(b) ? " (waiting for pay)" : ""), "Hire", "hire", "", "Let go", "fire", "");
        // 040 moonsci: below
        line(out, net.indcomplex.space.lab.Scientists.text(p.server, b), "Hire", "sci_hire", "", "Let go", "sci_fire", "");
        if (moon) line(out, "Base store: " + list(b, "store").size() + "/" + STORE_MOST + " stacks.", "Put held in", "stash", "");
        if (net.indcomplex.space.science.Science.on()) line(out, "Missions for countries, the chart and what you found.", "Moon contracts", "moonjobs", "");   // 040 moonmis
        if (moon) line(out, "Return to Earth (free).", "Go home", "home", "");
        else {
            head(out, "Cargo");
            line(out, "Flight $" + fee(p.server, owner) + (ownShip(p.server, owner) ? " (your own ship)" : " (chartered)") + ", " + FLIGHT_TICKS / 1200 + " min.",
                    "Load held", "load_hand", "", "Load kits", "load_kits", "", "Launch", "launch", "");
            ListTag m = list(b, "manifest");
            for (int i = 0; i < m.size(); i++) line(out, "  In the hold: " + stackName(p.server, m.getCompound(i)), "Unload", "unload", "" + i);
        }
        for (Tag x : list(b, "transit")) line(out, "Cargo on the way: " + (((CompoundTag) x).getInt("left") / 20 + 59) / 60 + " min left.");
        head(out, "Build");
        line(out, "Each module takes 5 minutes per builder.", "Starter base", "starter", "");
        for (ModulePlans.Type t : ModulePlans.TYPES)
            line(out, t.name() + ": " + count(b, t.id()) + "/" + t.spots().length + " placed, kits there: " + kits(b).getInt(ModulePlans.kit(t)), "Build", "build", t.id());
        ListTag mods = list(b, "modules");
        for (int i = 0; i < mods.size(); i++) {
            CompoundTag m = mods.getCompound(i);
            ModulePlans.Type t = ModulePlans.type(m.getString("type"));
            String name = (t == null ? m.getString("type") : t.name()) + " " + (m.getInt("n") + 1);
            if (done(m)) { line(out, "  " + name + ": finished"); continue; }
            String step = "  " + name + ": step " + m.getInt("ticks") / STEP_TICKS + "/10";
            if (m.getInt("stall") > 0) line(out, step + " STUCK", "Recover", "recover", "" + i);
            else if (b.getInt("robots") + b.getInt("crew") == 0) line(out, step + " NO BUILDER (send a robot or hire)", "Cancel", "cancel", "" + i);
            else line(out, step, m.getInt("ticks") == 0 ? new String[]{"Cancel", "cancel", "" + i} : new String[0]);
        }
        ListTag st = list(b, "store");
        if (!st.isEmpty()) head(out, "Base store");
        for (int i = 0; i < st.size(); i++) line(out, "  " + stackName(p.server, st.getCompound(i)), moon ? new String[]{"Take", "take", "" + i} : new String[0]);
        CompoundTag v = new CompoundTag();
        v.putString("title", "Moon base of " + OwnerKey.name(p.server, owner));
        v.put("lines", out);
        return v;
    }
    private static void send(ServerPlayer p, BlockPos pos, String owner, String said) {
        CompoundTag v = view(p, owner, p.level().dimension() == Moonbase.MOON);
        v.putString("said", said);
        PacketDistributor.sendToPlayer(p, new BaseNet.View(pos, v));
    }
}
