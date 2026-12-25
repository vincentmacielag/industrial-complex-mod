/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fencerun;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.orders.Sites;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.security.FenceDeskBlock;
import net.indcomplex.security.SecItems;
import net.indcomplex.townlife.Ledger;
import net.indcomplex.townlife.NetworkData;
import net.indcomplex.underworld.Fac;
import net.indcomplex.underworld.Fences;
import net.indcomplex.underworld.Hot;
import net.indcomplex.underworld.Underworld;
import net.indcomplex.underworld.UwData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.*;

/**
 * 0362 fencerun: the courier takes stolen and marked goods and sells them for a cut.
 * The price is what the player could get by hand right now (the fences' own functions). Goods leave at the press and stay
 * in this saved record; the money comes once, at the end. A trip counts down while its owner is online, or on a hired Manager's shifts (manage.Away); the money comes when the owner is back.
 */
public final class FenceRun {
    private FenceRun() {}
    public static final int COURIER_CUT = 20, RUNNER_CUT = 30;
    /** A pawn back room or a launderer has no known spot: counted as this far (4 minutes). */
    private static final int PAWN_BLOCKS = 1200;

    public static boolean on() { return Lanes.on("fencerun"); }
    public static long cut(long sale, int pct) { return (sale * pct + 99) / 100; }
    public static int seconds(double blocks) { return (int) Math.max(120, Math.min(480, 120 + blocks / 10)); }

    // ------------------------------------------------------------------ net
    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("fencerun_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::tag, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** "open", or "send" with the ticked keys and the sum the screen showed (only compared, never paid from). */
    public record Act(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("fencerun_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Act::tag, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.fencerun.FenceRunScreen.state(p.tag())));
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p.tag())); });
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(FenceRun::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        net.indcomplex.core.Checks.add("fencerun", FenceRunCheck::run);
    }

    private static void act(ServerPlayer p, CompoundTag t) {
        if (!on()) { p.sendSystemMessage(Component.literal("The fence courier is switched off on this server.")); return; }
        if (!p.isAlive() || p.isSpectator()) return;
        String msg = "";
        if (t.getString("a").equals("send")) {
            Set<String> keys = new HashSet<>();
            for (Tag k : t.getList("k", Tag.TAG_STRING)) keys.add(k.getAsString());
            msg = send(p, keys, t.getLong("get"));
        }
        sync(p, msg);
    }

    // ------------------------------------------------------------------ what can be sold, and where
    public static final class Goods {
        public String key, where, fac = "";
        public int site, seconds;
        public long sale;
        public ItemStack stack;
        boolean boxed;
        Container box; int slot; BlockEntity be;
    }

    /** Only what a fence desk or a pawn back room takes by hand. */
    public static boolean sellable(ItemStack s) { return !s.isEmpty() && (Hot.is(s) || SecItems.isLoot(s)); }

    /** Every sellable stack: the inventory, then the storages on the player's own land (loaded chunks). */
    public static List<Goods> list(ServerPlayer p) {
        List<Goods> out = new ArrayList<>();
        Set<ItemStack> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) add(p, out, seen, inv.getItem(i), "i|" + i, inv, i, null);
        ServerLevel ow = p.server.overworld();
        PropertyData land = PropertyData.get(ow);
        List<Claim> mine = new ArrayList<>(land.lots.values());
        mine.addAll(land.deeds); mine.addAll(land.exts);
        Set<Long> done = new HashSet<>();
        for (Claim c : mine) {
            if (!p.getUUID().equals(c.owner) || c.company()) continue;
            for (int cx = c.x0 >> 4; cx <= c.x1 >> 4; cx++) for (int cz = c.z0 >> 4; cz <= c.z1 >> 4; cz++) {
                if (!ChunkGate.hasChunk(ow, cx, cz)) continue;
                for (BlockEntity be : List.copyOf(ow.getChunk(cx, cz).getBlockEntities().values())) {
                    BlockPos at = be.getBlockPos();
                    if (!c.contains(at.getX(), at.getZ()) || !(be instanceof BaseContainerBlockEntity box) || !done.add(at.asLong()) || !own(ow, p.getUUID(), c, box)) continue;
                    for (int i = 0; i < box.getContainerSize(); i++) add(p, out, seen, box.getItem(i), "c|" + at.asLong() + "|" + i, box, i, box);
                }
            }
        }
        return out;
    }

    private static boolean own(ServerLevel ow, UUID u, Claim c, BlockEntity be) {
        if (be instanceof AbstractFurnaceBlockEntity || be instanceof HopperBlockEntity || be instanceof BrewingStandBlockEntity || be instanceof DispenserBlockEntity) return false;
        if (be instanceof RandomizableContainerBlockEntity r && r.getLootTable() != null) return false;
        if (!c.partners.isEmpty() && !u.equals(Sites.placedBy(ow, be.getBlockPos()))) return false;
        return Sites.mayUse(ow, u, be.getBlockPos());
    }

    private static void add(ServerPlayer p, List<Goods> out, Set<ItemStack> seen, ItemStack s, String key, Container box, int slot, BlockEntity be) {
        if (!sellable(s) || !seen.add(s)) return;
        Goods g = price(p, s);
        if (g.sale <= 0) return;
        g.key = key + "|" + BuiltInRegistries.ITEM.getKey(s.getItem()) + "|" + s.getCount();
        g.box = box; g.slot = slot; g.be = be; g.boxed = be != null;
        out.add(g);
    }

    /** The best a sale by hand would pay for this stack now. */
    public static Goods price(ServerPlayer p, ItemStack s) {
        Goods g = new Goods();
        g.stack = s;
        UwData d = UwData.get(p.server);
        double blocks = PAWN_BLOCKS;
        if (Hot.is(s)) {
            g.sale = Fences.pay(null, 0, s);
            g.where = "Pawn back room";
            for (int id : d.known(p.getUUID())) {
                UwData.Site site = d.site(id);
                Fac f = site == null ? null : Fac.get(site.faction);
                if (f == null || Hot.from(s).equals(f.id()) || !Fences.deals(p, f)) continue;
                long pay = Fences.pay(f, Underworld.standing(p, f.id()), s);
                double far = far(p, site.pos());
                if (pay > g.sale || pay == g.sale && g.site != 0 && far < blocks) { g.sale = pay; g.site = id; g.fac = f.id(); g.where = f.name() + " fence"; blocks = far; }
            }
        } else {
            double rate = FenceDeskBlock.RATE;
            g.where = "Fence desk";
            if (s.is(SecItems.CASH_BUNDLE.get())) {
                double wash = Ledger.launderRate(NetworkData.get(p.server).rep(p.getUUID()));
                if (wash > rate) { rate = wash; g.where = "Launderer"; }
            }
            g.sale = (long) Math.floor(SecItems.value(s) * rate + 1e-6);   // rounded down: never more than by hand
        }
        g.seconds = seconds(blocks);
        return g;
    }

    private static double far(ServerPlayer p, BlockPos at) { return Math.hypot(at.getX() - p.getX(), at.getZ() - p.getZ()); }

    // ------------------------------------------------------------------ who goes
    public static String account(UUID u) { return "p:" + u; }

    public static boolean busy(MinecraftServer s, int hire) { return Data.get(s).trips.stream().anyMatch(t -> t.hire == hire); }

    private static boolean hired(MinecraftServer s, UUID u, int hire) {
        return Crew.on() && ManageData.get(s).peek(account(u)).staff.stream().anyMatch(h -> h.id == hire && h.role.equals(StaffRole.COURIER.name()));
    }

    private record Who(int hire, String name, int pct, boolean ok, String text) {}

    private static Who who(ServerPlayer p) {
        Data d = Data.get(p.server);
        ManageData.Account a = ManageData.get(p.server).peek(account(p.getUUID()));
        boolean any = false;
        if (Crew.on()) for (ManageData.Hire h : a.staff) {
            if (!h.role.equals(StaffRole.COURIER.name())) continue;
            any = true;
            if (!busy(p.server, h.id) && a.runs.stream().noneMatch(r -> r.hire == h.id))
                return new Who(h.id, h.name, COURIER_CUT, true, "Your courier " + h.name + " takes " + COURIER_CUT + "%.");
        }
        if (d.trips.stream().anyMatch(t -> t.hire == 0 && t.owner.equals(p.getUUID())))
            return new Who(0, "", RUNNER_CUT, false, any ? "Your courier and a runner are out. Wait for one." : "Your runner is still out. Wait for him.");
        return new Who(0, "A runner", RUNNER_CUT, true, any ? "Your courier is busy. A one-time runner takes " + RUNNER_CUT + "%."
                : "No courier hired. A one-time runner takes " + RUNNER_CUT + "%. A hired courier (Staff page) takes " + COURIER_CUT + "%.");
    }

    // ------------------------------------------------------------------ send, travel, settle
    /** Takes the ticked goods and starts the trip. Returns the line to show on the screen. */
    public static String send(ServerPlayer p, Set<String> keys, long shown) {
        if (!on()) return "The fence courier is switched off.";
        Who w = who(p);
        if (!w.ok) return w.text;
        List<Goods> take = new ArrayList<>();
        for (Goods g : list(p)) if (keys.contains(g.key)) take.add(g);
        if (take.isEmpty()) return "Tick something to sell first.";
        long sale = 0;
        int secs = 0;
        for (Goods g : take) { sale += g.sale; secs = Math.max(secs, g.seconds); }
        if (take.size() != keys.size() || sale - cut(sale, w.pct) != shown) return "Your goods or the prices changed. Check the list and press again.";
        Trip t = new Trip();
        t.owner = p.getUUID(); t.hire = w.hire; t.name = w.name; t.pct = w.pct; t.left = secs * 20L;
        for (Goods g : take) {
            Item i = new Item();
            i.stack = g.box.getItem(g.slot).copy(); i.sale = g.sale; i.site = g.site; i.fac = g.fac;
            t.items.add(i);
            g.box.setItem(g.slot, ItemStack.EMPTY);
            if (g.be != null) g.be.setChanged();
        }
        Data d = Data.get(p.server);
        d.trips.add(t);
        d.setDirty();
        return w.name + " left with your goods. About " + (secs + 59) / 60 + " min.";
    }

    private static void tick(MinecraftServer s) {
        if (s.getTickCount() % 20 != 11) return;
        Data d = Data.get(s);
        if (d.trips.isEmpty()) return;
        for (ServerPlayer p : s.getPlayerList().getPlayers()) if (p.isAlive()) advance(p, 20);   // goods given to a dead player would be lost
        for (Trip t : d.trips)
            if (s.getPlayerList().getPlayer(t.owner) == null) travelAway(s, t, 20);
    }

    /** The owner is offline: with a hired Manager the courier travels on. Nothing is sold or given back until the owner is there. */
    static void travelAway(MinecraftServer s, Trip t, long ticks) {
        if (t.back || t.left <= 0 || !on() || !net.indcomplex.manage.Away.on() || !net.indcomplex.manage.Away.onShift(s, account(t.owner))) return;
        if (t.left <= ticks) {
            long sale = 0;
            for (Item i : t.items) sale += i.sale;
            long get = sale - cut(sale, t.pct);
            if (!net.indcomplex.manage.AwayCap.fits(s, account(t.owner), get)) return;
            net.indcomplex.manage.AwayCap.count(s, account(t.owner), get);
        }
        t.left = Math.max(0, t.left - ticks);
        Data.get(s).setDirty();
    }

    /** Time passes for this player's trips. */
    public static void advance(ServerPlayer p, long ticks) {
        Data d = Data.get(p.server);
        for (Trip t : List.copyOf(d.trips)) {
            if (!t.owner.equals(p.getUUID())) continue;
            d.setDirty();
            if (!t.back && (!on() || t.hire != 0 && !hired(p.server, t.owner, t.hire))) t.back = true;
            if (!t.back) {
                t.left -= ticks;
                if (t.left > 0) continue;
                settle(p, d, t);
            }
            if (t.back) giveBack(p, d, t);
        }
    }

    private static void settle(ServerPlayer p, Data d, Trip t) {
        UwData u = UwData.get(p.server);
        Map<String, Long> totals = new LinkedHashMap<>();
        Map<String, Set<String>> origins = new HashMap<>();
        long sale = 0;
        int sold = 0;
        for (var it = t.items.iterator(); it.hasNext(); ) {
            Item i = it.next();
            Fac f = i.fac.isEmpty() ? null : Fac.get(i.fac);
            if (i.site != 0 && (f == null || u.site(i.site) == null || !Fences.deals(p, f))) continue;   // that fence is gone or will not deal
            it.remove();   // out of the record before anything is paid
            sale += i.sale;
            sold += i.stack.getCount();
            if (Hot.is(i.stack)) {
                totals.merge(i.fac, i.sale, Long::sum);
                if (!Hot.from(i.stack).isEmpty()) origins.computeIfAbsent(i.fac, k -> new HashSet<>()).add(Hot.from(i.stack));
            }
        }
        if (t.items.isEmpty()) d.trips.remove(t); else t.back = true;
        d.setDirty();
        if (sold == 0) return;
        long get = sale - cut(sale, t.pct);
        Hooks.deposit.deposit(p, get, "Fence courier");
        p.sendSystemMessage(Component.literal("[Courier] " + t.name + " sold " + sold + " item" + (sold == 1 ? "" : "s") + " for " + Money.fmt(sale) + " and kept "
                + t.pct + "%. You got " + Money.fmt(get) + ".").withStyle(ChatFormatting.GREEN));
        totals.forEach((fac, total) -> Fences.after(p, fac.isEmpty() ? null : Fac.get(fac), total, origins.getOrDefault(fac, Set.of())));
        Underworld.sync(p, false);
    }

    /** What could not be sold goes back into the inventory; what does not fit waits here. */
    private static void giveBack(ServerPlayer p, Data d, Trip t) {
        for (var it = t.items.iterator(); it.hasNext(); ) {
            Item i = it.next();
            stow(p, i.stack);   // shrinks the stack by what fitted
            if (i.stack.isEmpty()) it.remove();
        }
        if (t.items.isEmpty()) {
            d.trips.remove(t);
            p.sendSystemMessage(Component.literal("[Courier] The sale fell through. Your goods are back in your inventory.").withStyle(ChatFormatting.YELLOW));
        } else if (!t.told) {
            t.told = true;
            p.sendSystemMessage(Component.literal("[Courier] The sale fell through. Make room in your inventory to get your goods back.").withStyle(ChatFormatting.YELLOW));
        }
        d.setDirty();
    }

    /** Not Inventory.add(): in creative that deletes whatever does not fit. */
    private static void stow(ServerPlayer p, ItemStack s) {
        var inv = p.getInventory();
        while (!s.isEmpty()) {
            int slot = inv.getSlotWithRemainingSpace(s);
            if (slot < 0) slot = inv.getFreeSlot();
            if (slot < 0) return;
            ItemStack have = inv.getItem(slot);
            if (have.isEmpty()) inv.setItem(slot, s.split(Math.min(s.getCount(), s.getMaxStackSize())));
            else {
                int n = Math.min(s.getCount(), have.getMaxStackSize() - have.getCount());
                if (n <= 0) return;
                have.grow(n); s.shrink(n);
            }
        }
    }

    // ------------------------------------------------------------------ screen
    public static void sync(ServerPlayer p, String msg) {
        CompoundTag t = new CompoundTag();
        Who w = who(p);
        t.putString("who", w.text); t.putBoolean("can", w.ok); t.putInt("pct", w.pct); t.putString("msg", msg);
        ListTag l = new ListTag();
        for (Goods g : list(p)) {
            if (l.size() >= 200) break;
            CompoundTag c = new CompoundTag();
            c.putString("k", g.key); c.putString("n", g.stack.getHoverName().getString()); c.putInt("c", g.stack.getCount());
            c.putLong("s", g.sale); c.putString("w", g.where + (g.boxed ? ", from storage" : "")); c.putInt("t", g.seconds);
            l.add(c);
        }
        t.put("l", l);
        ListTag out = new ListTag();
        for (Trip trip : Data.get(p.server).trips) {
            if (!trip.owner.equals(p.getUUID())) continue;
            long sale = 0;
            for (Item i : trip.items) sale += i.sale;
            out.add(net.minecraft.nbt.StringTag.valueOf(trip.back ? trip.name + ": bringing your goods back" : trip.name + ": " + Money.fmt(sale - cut(sale, trip.pct)) + " due in about " + (trip.left + 1199) / 1200 + " min"));
        }
        t.put("o", out);
        PacketDistributor.sendToPlayer(p, new State(t));
    }

    // ------------------------------------------------------------------ saved
    static final class Item { ItemStack stack; long sale; int site; String fac = ""; }
    static final class Trip {
        UUID owner; int hire, pct; String name = ""; long left; boolean back, told;
        final List<Item> items = new ArrayList<>();
    }

    static final class Data extends SavedData {
        final List<Trip> trips = new ArrayList<>();

        static Data get(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "indc_fencerun");
        }

        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag l = new ListTag();
            for (Trip t : trips) {
                CompoundTag c = new CompoundTag();
                c.putUUID("owner", t.owner); c.putInt("hire", t.hire); c.putInt("pct", t.pct); c.putString("name", t.name);
                c.putLong("left", t.left); c.putBoolean("back", t.back); c.putBoolean("told", t.told);
                ListTag items = new ListTag();
                for (Item i : t.items) {
                    if (i.stack.isEmpty()) continue;
                    CompoundTag x = new CompoundTag();
                    x.put("stack", i.stack.save(reg)); x.putLong("sale", i.sale); x.putInt("site", i.site); x.putString("fac", i.fac);
                    items.add(x);
                }
                c.put("items", items);
                l.add(c);
            }
            tag.put("trips", l);
            return tag;
        }

        static Data load(CompoundTag tag, HolderLookup.Provider reg) {
            Data d = new Data();
            for (Tag e : tag.getList("trips", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) e;
                if (!c.hasUUID("owner")) continue;
                Trip t = new Trip();
                t.owner = c.getUUID("owner"); t.hire = c.getInt("hire"); t.pct = c.getInt("pct"); t.name = c.getString("name");
                t.left = c.getLong("left"); t.back = c.getBoolean("back"); t.told = c.getBoolean("told");
                for (Tag y : c.getList("items", Tag.TAG_COMPOUND)) {
                    CompoundTag x = (CompoundTag) y;
                    Item i = new Item();
                    i.stack = ItemStack.parseOptional(reg, x.getCompound("stack"));
                    if (i.stack.isEmpty()) { IndComplex.LOG.warn("fencerun: an item in a trip could not be read: {}", x); continue; }
                    i.sale = x.getLong("sale"); i.site = x.getInt("site"); i.fac = x.getString("fac");
                    t.items.add(i);
                }
                if (!t.items.isEmpty()) d.trips.add(t);
            }
            return d;
        }
    }
}
