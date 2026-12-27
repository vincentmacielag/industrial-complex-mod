/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.war;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.compound.Compounds;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.FortBlocks;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.*;

public final class Repair {
    private Repair() {}

    static final int EVERY = 5;
    private static final String FREE = "#free", STOCK = "#stock";
    private static final long[] AUTO_STEPS = {0, 500, 2000, 10000, Long.MAX_VALUE};

    static boolean on() { return Lanes.on("threat"); }

    // ------------------------------------------------------------------ packets
    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("damage_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::tag, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(String action, String key, long value) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("damage_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Act::action, ByteBufCodecs.STRING_UTF8, Act::key, ByteBufCodecs.VAR_LONG, Act::value, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Set by the client at start; nothing on a dedicated server. */
    public static java.util.function.Consumer<CompoundTag> client = t -> {};

    public static void init(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> {
            var r = e.registrar("1");
            r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> client.accept(p.tag())));
            r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p.action(), p.key(), p.value())); });
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Repair::placed);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Repair::broken);
        RepairCrew.init();
        ThreatHooks.covered = Repair::covered;
        ThreatHooks.coveredAt = Repair::coveredAt;
        net.indcomplex.hq.Hq.register(new DamageProvider());
        net.indcomplex.core.Checks.add("repair", RepairCheck::run);
    }

    // ------------------------------------------------------------------ intake
    /**
     * Director.lose: what this raid broke goes on the damage list (and an unpaid bill from before with it).
     * Switched off: nothing is done, so the old bill in Director.lose applies.
     */
    static void takeOver(MinecraftServer s, UUID owner, Raid r) {
        if (!on()) return;
        WarData.P d = WarData.get(s).of(owner);
        if (d.mark < 0) return;
        int mark = Math.min(d.mark, d.ledger.size());
        List<WarData.Entry> old = new ArrayList<>(d.ledger.subList(0, mark)), now = new ArrayList<>(d.ledger.subList(mark, d.ledger.size()));
        d.ledger.clear(); d.mark = -1;
        long day = s.overworld().getGameTime() / Director.DAY;
        if (!old.isEmpty()) add(s, owner, old, "old bill", day, d.repairBill);
        d.repairBill = 0;
        WarData.get(s).setDirty();
        if (now.isEmpty()) return;
        List<DamageData.Item> items = add(s, owner, now, r.name, day, Long.MAX_VALUE);
        long cost = cost(s, items);
        DamageData.Owner o = DamageData.get(s).of(owner);
        boolean byItself = o.autoLimit > 0 && !items.isEmpty() && cost <= o.autoLimit;
        String no = byItself ? queue(s, owner, owner, items, false) : null;
        ServerPlayer p = s.getPlayerList().getPlayer(owner);
        if (p == null || items.isEmpty()) return;
        if (byItself && no == null) say(p, items.size() + " broken blocks. The builders fix them by themselves for " + Money.fmt(cost) + " once the fight is over.", ChatFormatting.GREEN);
        else say(p, items.size() + " broken blocks are on the damage list (" + Money.fmt(cost) + "). War Room, Damage." + (no == null ? "" : " " + no), ChatFormatting.GOLD);
    }

    /** An unpaid bill (or a ledger left over) from before the damage list: move it in once, never asking more than the old bill. */
    static void migrate(MinecraftServer s, UUID owner) {
        WarData data = WarData.get(s); WarData.P d = data.of(owner);
        if (d.mark >= 0 || Director.raid(owner) != null || d.ledger.isEmpty() && d.repairBill == 0) return;
        List<WarData.Entry> old = new ArrayList<>(d.ledger);
        long bill = d.repairBill;
        d.ledger.clear(); d.repairBill = 0; data.setDirty();
        if (!old.isEmpty()) add(s, owner, old, "old bill", s.overworld().getGameTime() / Director.DAY, bill);
    }

    static List<DamageData.Item> add(MinecraftServer s, UUID owner, List<WarData.Entry> ledger, String who, long day, long cap) {
        return addCheap(s, owner, ledger, who, day, cap, 0);
    }

    /** 043 milbases: new entries with optional cheap repair rate override (pct > 0, e.g. 15%). Blocks above cap are free. */
    static List<DamageData.Item> addCheap(MinecraftServer s, UUID owner, List<WarData.Entry> ledger, String who, long day, long cap, int pct) {
        DamageData data = DamageData.get(s);
        DamageData.Owner o = data.of(owner);
        PropertyData land = PropertyData.get(s.overworld());
        long fight = data.nextFight++;
        o.fights.put(fight, new DamageData.Fight(fight, who, day));
        Set<Long> again = new HashSet<>();
        for (WarData.Entry e : ledger) again.add(e.pos());
        for (DamageData.Item i : new ArrayList<>(o.items)) if (again.contains(i.pos)) dropEntry(s, owner, i);   // never listed or charged twice
        List<DamageData.Item> out = new ArrayList<>();
        long asked = 0;
        for (WarData.Entry e : ledger) {
            DamageData.Item i = new DamageData.Item();
            i.pos = e.pos(); i.state = e.state(); i.fight = fight; i.pct = pct;
            BlockPos p = BlockPos.of(i.pos);
            i.onClaim = land.claimAt(p.getX(), p.getZ()) != null;
            long price = price(s, i);
            if (price == 0 || price > cap - asked) i.payer = FREE; else asked += price;
            o.items.add(i);
            out.add(i);
        }
        data.setDirty();
        return out;
    }

    // ------------------------------------------------------------------ prices
    static BlockState state(MinecraftServer s, DamageData.Item i) {
        return NbtUtils.readBlockState(s.overworld().holderLookup(Registries.BLOCK), i.state);
    }
    /** repairPercent of the new price, rounded up. The upper half of a two-high block is part of the lower one. */
    static long price(MinecraftServer s, DamageData.Item i) {
        if (FREE.equals(i.payer) || WarConfig.REPAIR_PER_BLOCK.get() == 0) return 0;
        BlockState st = state(s, i);
        if (st.isAir() || st.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return 0;
        int rate = i.pct > 0 ? i.pct : WarConfig.repairPercent();
        return (FortBlocks.price(st.getBlock()) * rate + 99) / 100;
    }
    static long newPrice(MinecraftServer s, DamageData.Item i) { return FortBlocks.price(state(s, i).getBlock()); }
    /** What choosing these would cost now. An entry that is already paid for costs nothing. */
    static long cost(MinecraftServer s, List<DamageData.Item> items) {
        long n = 0;
        for (DamageData.Item i : items) if (i.status != DamageData.Status.QUEUED && i.paid == 0) n += price(s, i);
        return n;
    }

    // ------------------------------------------------------------------ money
    private static Claim claimAt(MinecraftServer s, DamageData.Item i) {
        BlockPos p = BlockPos.of(i.pos);
        return PropertyData.get(s.overworld()).claimAt(p.getX(), p.getZ());
    }
    /** Whose account pays for this spot: the company that holds the land, else the player whose list it is. */
    private static String payer(MinecraftServer s, DamageData.Item i) {
        Claim c = claimAt(s, i);
        return c != null && c.company() ? c.biz : "";
    }
    private static UUID person(UUID owner, String payer) {
        if (payer.startsWith("u:")) try { return UUID.fromString(payer.substring(2)); } catch (IllegalArgumentException ignored) { }
        return owner;
    }
    private static boolean isCompany(String payer) { return !payer.isEmpty() && !payer.startsWith("u:") && !payer.startsWith("#"); }
    private static void refund(MinecraftServer s, UUID owner, String payer, long amount) {
        if (amount <= 0) return;
        long day = s.overworld().getGameTime() / Director.DAY;
        if (isCompany(payer)) {
            BizData bd = BizData.get(s);
            BizData.Biz b = bd.biz.get(payer);
            if (b != null) {
                b.balance += amount; b.book(day, "spending", -amount);
                b.note("D" + day + "  +" + Money.fmt(amount) + "  Wall repairs not needed");
                bd.setDirty();
                return;
            }
        }
        EconData.get(s).add(person(owner, payer), amount, "Wall repairs not needed", day);   // a closed company's money goes to the player
    }
    /** Money from one payer. null = taken, else one sentence and nothing taken. */
    private static String take(MinecraftServer s, UUID by, UUID owner, String payer, long amount) {
        if (amount <= 0) return null;
        long day = s.overworld().getGameTime() / Director.DAY;
        if (isCompany(payer)) {
            BizData bd = BizData.get(s);
            BizData.Biz b = bd.biz.get(payer);
            if (b == null) return "That company does not exist any more.";
            String[] why = {""};
            return BizOps.spend(bd, b, by, amount, "Wall repairs", day, why) ? null : why[0];
        }
        UUID who = person(owner, payer);
        EconData ed = EconData.get(s);
        if (ed.balance(who) < amount) return "That costs " + Money.fmt(amount) + " and you have " + Money.fmt(ed.balance(who)) + ".";
        ed.add(who, -amount, "Wall repairs", day);
        return null;
    }

    /** Take the money once and put the entries in the builders' line. null = done, else why not (then nothing was taken). */
    static String queue(MinecraftServer s, UUID by, UUID owner, List<DamageData.Item> items, boolean pressed) {
        DamageData data = DamageData.get(s);
        DamageData.Owner o = data.of(owner);
        Map<Item, Integer> stock = o.ownBlocks ? stock(s, owner, o) : Map.of();
        Map<String, Long> due = new LinkedHashMap<>();
        Map<DamageData.Item, String> who = new IdentityHashMap<>();
        for (DamageData.Item i : items) {
            if (i.status == DamageData.Status.QUEUED || i.paid > 0) continue;
            long price = price(s, i);
            if (price == 0) continue;
            Item it = state(s, i).getBlock().asItem();
            if (stock.getOrDefault(it, 0) > 0) { stock.merge(it, -1, Integer::sum); who.put(i, STOCK); continue; }
            String payer = payer(s, i);
            who.put(i, payer);
            due.merge(payer, price, Long::sum);
        }
        List<Map.Entry<String, Long>> taken = new ArrayList<>();
        for (var e : due.entrySet()) {
            String no = take(s, by, owner, e.getKey(), e.getValue());
            if (no != null) { for (var t : taken) refund(s, owner, t.getKey(), t.getValue()); return no; }
            taken.add(e);
        }
        for (DamageData.Item i : items) {
            if (i.status == DamageData.Status.QUEUED) continue;
            String payer = who.get(i);
            if (payer != null) { long price = price(s, i); i.payer = payer; i.paid = STOCK.equals(payer) ? 0 : price; }
            i.status = DamageData.Status.QUEUED;
        }
        data.setDirty();
        return null;
    }

    /** The one way out of the list without being built: whatever was paid goes back. */
    static void dropEntry(MinecraftServer s, UUID owner, DamageData.Item i) {
        DamageData data = DamageData.get(s);
        if (!data.of(owner).items.remove(i)) return;
        refund(s, owner, i.payer, i.paid);
        i.paid = 0;
        data.setDirty();
    }
    private static void tidy(DamageData.Owner o) {
        if (o.fights.isEmpty()) return;
        Set<Long> used = new HashSet<>();
        for (DamageData.Item i : o.items) used.add(i.fight);
        o.fights.keySet().retainAll(used);
    }

    private static List<Container> stores(MinecraftServer s, UUID owner) {
        List<Container> out = new ArrayList<>();
        ServerPlayer p = s.getPlayerList().getPlayer(owner);
        if (p != null) out.add(p.getInventory());
        ServerLevel lv = s.overworld();
        for (Claim c : Compounds.territory(s, owner)) for (int x = c.x0 >> 4; x <= c.x1 >> 4; x++) for (int z = c.z0 >> 4; z <= c.z1 >> 4; z++) {
            var chunk = lv.getChunkSource().getChunkNow(x, z);
            if (chunk == null) continue;
            for (BlockEntity be : chunk.getBlockEntities().values()) if (be instanceof Container k && c.contains(be.getBlockPos().getX(), be.getBlockPos().getZ())) out.add(k);
        }
        return out;
    }
    private static Map<Item, Integer> stock(MinecraftServer s, UUID owner, DamageData.Owner o) {
        Map<Item, Integer> out = new HashMap<>();
        for (Container k : stores(s, owner)) for (int n = 0; n < k.getContainerSize(); n++) {
            ItemStack st = k.getItem(n);
            if (!st.isEmpty() && st.getComponentsPatch().isEmpty()) out.merge(st.getItem(), st.getCount(), Integer::sum);
        }
        for (DamageData.Item i : o.items) if (STOCK.equals(i.payer) && i.status == DamageData.Status.QUEUED) out.merge(state(s, i).getBlock().asItem(), -1, Integer::sum);
        return out;
    }
    private static boolean takeBlock(MinecraftServer s, UUID owner, Item it) {
        for (Container k : stores(s, owner)) for (int n = 0; n < k.getContainerSize(); n++) {
            ItemStack st = k.getItem(n);
            if (st.getItem() != it || !st.getComponentsPatch().isEmpty()) continue;
            k.removeItem(n, 1);
            k.setChanged();
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ safety
    /** A builder's order in progress covers this spot. */
    private static boolean underWork(ServerLevel lv, BlockPos p) {
        for (ConstructData.Site t : ConstructData.get(lv).sites.values())
            if (!t.done && p.getX() >= t.x0b && p.getX() <= t.x1b && p.getZ() >= t.z0b && p.getZ() <= t.z1b && (!t.wall || t.pos.contains(p))) return true;
        return false;
    }
    private static boolean gateOpen(ServerLevel lv, BlockPos p) {
        for (ConstructData.Site t : ConstructData.get(lv).sites.values()) if (t.gateOpen.contains(p)) return true;
        return false;
    }
    /** Land sold or given up, spot filled, a builder order on it: that entry can never be built. */
    private static boolean gone(MinecraftServer s, UUID owner, DamageData.Item i) {
        ServerLevel lv = s.overworld();
        BlockPos p = BlockPos.of(i.pos);
        if (state(s, i).isAir()) return true;
        if (i.onClaim) { Claim c = claimAt(s, i); if (c == null || !c.isMember(owner)) return true; }
        if (underWork(lv, p)) return true;
        return ChunkGate.has(lv, p) && !lv.getBlockState(p).canBeReplaced();   // never loads a chunk
    }
    static void sweep(MinecraftServer s, UUID owner) {
        DamageData.Owner o = DamageData.get(s).of(owner);
        if (o.items.isEmpty()) return;
        for (DamageData.Item i : new ArrayList<>(o.items)) if (gone(s, owner, i)) dropEntry(s, owner, i);
        tidy(o);
    }
    /** ThreatHooks.covered: a builder order took this box. */
    static void covered(ServerLevel lv, BoundingBox box) {
        MinecraftServer s = lv.getServer();
        if (lv != s.overworld()) return;
        for (var e : new ArrayList<>(DamageData.get(s).owners.entrySet())) {
            for (DamageData.Item i : new ArrayList<>(e.getValue().items)) if (box.isInside(BlockPos.of(i.pos))) dropEntry(s, e.getKey(), i);
            tidy(e.getValue());
        }
    }
    /** ThreatHooks.coveredAt: a fort order took exactly these spots. */
    static void coveredAt(ServerLevel lv, Set<BlockPos> at) {
        MinecraftServer s = lv.getServer();
        if (lv != s.overworld() || at.isEmpty()) return;
        for (var e : new ArrayList<>(DamageData.get(s).owners.entrySet())) {
            for (DamageData.Item i : new ArrayList<>(e.getValue().items)) if (at.contains(BlockPos.of(i.pos))) dropEntry(s, e.getKey(), i);
            tidy(e.getValue());
        }
    }
    private static void placed(BlockEvent.EntityPlaceEvent e) {
        if (e.isCanceled() || !(e.getEntity() instanceof Player) || !(e.getLevel() instanceof ServerLevel lv) || lv != lv.getServer().overworld()) return;
        Set<Long> at = new HashSet<>();
        if (e instanceof BlockEvent.EntityMultiPlaceEvent m) m.getReplacedBlockSnapshots().forEach(b -> at.add(b.getPos().asLong()));
        else at.add(e.getPos().asLong());
        for (var o : new ArrayList<>(DamageData.get(lv.getServer()).owners.entrySet()))
            for (DamageData.Item i : new ArrayList<>(o.getValue().items)) if (at.contains(i.pos)) dropEntry(lv.getServer(), o.getKey(), i);
    }
    private static void broken(BlockEvent.BreakEvent e) {
        if (e.isCanceled() || !(e.getLevel() instanceof ServerLevel lv) || lv != lv.getServer().overworld() || e.getState().canBeReplaced()) return;
        changed(lv.getServer(), e.getPos());
    }
    static void changed(MinecraftServer s, BlockPos at) {
        Set<Long> next = new HashSet<>();
        for (Direction d : Direction.values()) next.add(at.relative(d).asLong());
        DamageData data = DamageData.get(s);
        for (DamageData.Owner o : data.owners.values()) {
            Deque<DamageData.Item> open = new ArrayDeque<>();
            for (DamageData.Item i : o.items) if (i.status != DamageData.Status.HELD && next.contains(i.pos)) open.add(i);
            if (open.isEmpty()) continue;
            Map<Long, DamageData.Item> all = new HashMap<>();
            for (DamageData.Item i : o.items) all.put(i.pos, i);
            while (!open.isEmpty()) {
                DamageData.Item i = open.poll();
                if (i.status == DamageData.Status.HELD) continue;
                i.status = DamageData.Status.HELD;
                for (Direction d : Direction.values()) {
                    DamageData.Item n = all.get(BlockPos.of(i.pos).relative(d).asLong());
                    if (n != null && n.fight == i.fight && n.status != DamageData.Status.HELD) open.add(n);
                }
            }
            data.setDirty();
        }
    }

    // ------------------------------------------------------------------ building
    /** The spot the builders work on next: paid, loaded, free, lowest first. */
    static DamageData.Item nextSpot(MinecraftServer s, DamageData.Owner o) {
        ServerLevel lv = s.overworld();
        DamageData.Item best = null;
        int low = Integer.MAX_VALUE;
        for (DamageData.Item i : o.items) {
            if (i.status != DamageData.Status.QUEUED) continue;
            BlockPos p = BlockPos.of(i.pos);
            if (p.getY() >= low || !ChunkGate.has(lv, p) || !ChunkGate.around(lv, p)) continue;
            if (gateOpen(lv, p) || !lv.getEntitiesOfClass(LivingEntity.class, new AABB(p), x -> !RepairCrew.ours(x)).isEmpty()) continue;
            best = i; low = p.getY();
        }
        return best;
    }
    private static void tick(MinecraftServer s) {
        long now = s.overworld().getGameTime();
        if (now % 100 == 0) for (UUID id : new ArrayList<>(DamageData.get(s).owners.keySet())) sweep(s, id);
        if (now % 100 == 0 && !on()) freeAll(s);
        if (now % 20 == 0 && on()) for (ServerPlayer p : s.getPlayerList().getPlayers()) migrate(s, p.getUUID());
        if (now % 10 == 0) RepairCrew.tick(s);
        if (now % EVERY != 0) return;
        for (var e : DamageData.get(s).owners.entrySet()) build(s, e.getKey(), e.getValue());   // paid blocks are built even when switched off
    }
    /** Switched off: the screen is closed, so whatever still waits is built for nothing instead of staying broken. */
    private static void freeAll(MinecraftServer s) {
        DamageData data = DamageData.get(s);
        for (DamageData.Owner o : data.owners.values()) for (DamageData.Item i : o.items) {
            if (i.status != DamageData.Status.OPEN) continue;
            if (i.paid == 0) i.payer = FREE;
            i.status = DamageData.Status.QUEUED;
            data.setDirty();
        }
    }
    static boolean build(MinecraftServer s, UUID owner, DamageData.Owner o) {
        if (o.items.isEmpty() || Director.raid(owner) != null) return false;
        DamageData.Item i = nextSpot(s, o);
        if (i == null) return false;
        if (gone(s, owner, i)) { dropEntry(s, owner, i); return false; }
        ServerLevel lv = s.overworld();
        BlockPos p = BlockPos.of(i.pos);
        BlockState st = state(s, i);
        if (STOCK.equals(i.payer) && !takeBlock(s, owner, st.getBlock().asItem())) {
            i.status = DamageData.Status.OPEN; i.payer = "";
            DamageData.get(s).setDirty();
            return false;
        }
        lv.setBlock(p, st, 2 | 16);
        lv.playSound(null, p, st.getSoundType().getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 0.9f);
        o.items.remove(i);
        DamageData.get(s).setDirty();
        if (o.items.stream().noneMatch(x -> x.status == DamageData.Status.QUEUED)) {
            tidy(o);
            ServerPlayer pl = s.getPlayerList().getPlayer(owner);
            if (pl != null) say(pl, "Your repairs are finished.", ChatFormatting.GREEN);
        }
        return true;
    }

    // ------------------------------------------------------------------ the screen
    /** One line of the damage screen: the same fight, the same part of the same structure, held or not. */
    record Group(String key, String title, boolean held, List<DamageData.Item> items) {}

    static List<Group> groups(MinecraftServer s, UUID owner) {
        DamageData.Owner o = DamageData.get(s).of(owner);
        Collection<ConstructData.Site> sites = ConstructData.get(s.overworld()).sites.values();
        Map<String, Group> out = new LinkedHashMap<>();
        for (DamageData.Item i : o.items) {
            if (i.status == DamageData.Status.QUEUED) continue;
            BlockPos p = BlockPos.of(i.pos);
            ConstructData.Site in = null;
            for (ConstructData.Site t : sites) {
                if (p.getX() < t.x0b || p.getX() > t.x1b || p.getZ() < t.z0b || p.getZ() > t.z1b) continue;
                if (in == null || (long) (t.x1b - t.x0b) * (t.z1b - t.z0b) < (long) (in.x1b - in.x0b) * (in.z1b - in.z0b)) in = t;
            }
            Claim c = claimAt(s, i);
            String name = in != null ? label(in) : state(s, i).getBlock().getName().getString();
            String side = c != null ? side(p, (c.x0 + c.x1) / 2, (c.z0 + c.z1) / 2) : in != null ? side(p, (in.x0b + in.x1b) / 2, (in.z0b + in.z1b) / 2) : "";
            boolean held = i.status == DamageData.Status.HELD;
            String title = name + (side.isEmpty() ? "" : ", " + side + " side");
            String key = i.fight + "|" + title + "|" + (held ? 1 : 0);
            out.computeIfAbsent(key, k -> new Group(k, title, held, new ArrayList<>())).items().add(i);
        }
        return new ArrayList<>(out.values());
    }
    private static String label(ConstructData.Site t) {
        if (t.what.equals("campus_fence")) return "Site fence";
        Catalogue.Wall w = Catalogue.wall(t.what);
        Catalogue.Piece x = Catalogue.piece(t.what);
        return t.wall && w != null ? w.label() : x != null ? x.label() : "Wall";
    }
    static String side(BlockPos p, int cx, int cz) {
        int dx = p.getX() - cx, dz = p.getZ() - cz;
        return Math.abs(dx) > Math.abs(dz) ? dx > 0 ? "east" : "west" : dz > 0 ? "south" : "north";
    }

    // ------------------------------------------------------------------ 043 milbases: cheap one-button repair everything
    public record Summary(int openBlocks, int queuedBlocks, int brokenMachines, long blockCost, long machineCost, long totalCost) {}

    public static Summary summary(ServerPlayer p) {
        if (!on()) return new Summary(0, 0, 0, 0, 0, 0);
        MinecraftServer s = p.server;
        UUID id = p.getUUID();
        migrate(s, id);
        sweep(s, id);
        DamageData.Owner o = DamageData.get(s).of(id);
        List<DamageData.Item> open = new ArrayList<>();
        int queued = 0;
        for (DamageData.Item i : o.items) {
            if (i.status == DamageData.Status.OPEN) open.add(i);
            else if (i.status == DamageData.Status.QUEUED) queued++;
        }
        long blockCost = cost(s, open);
        List<ThreatHooks.Broken> machines = ThreatHooks.machines == null ? List.of() : ThreatHooks.machines.list(p);
        long machineCost = 0;
        for (ThreatHooks.Broken b : machines) machineCost += b.price();
        return new Summary(open.size(), queued, machines.size(), blockCost, machineCost, blockCost + machineCost);
    }

    /**
     * One-button repair: server-validated shown price, atomic across all open blocks + knocked-out machines/buried chests.
     * Refunds everything if any charge fails. Never overwrites player-placed blocks (Repair.placed / Repair.gone still guard every slot).
     */
    public static net.indcomplex.hq.Outcome repairEverything(ServerPlayer p, long shown) {
        if (!on()) return net.indcomplex.hq.Outcome.no("Base repair is switched off on this server.");
        MinecraftServer s = p.server;
        UUID id = p.getUUID();
        Summary sum = summary(p);
        if (sum.openBlocks() == 0 && sum.brokenMachines() == 0) return net.indcomplex.hq.Outcome.no("Nothing needs repair right now.");
        if (sum.totalCost() > shown) {
            return net.indcomplex.hq.Outcome.no("The repair price is now " + Money.fmt(sum.totalCost()) + ". Nothing was paid. Press again.");
        }
        DamageData data = DamageData.get(s);
        DamageData.Owner o = data.of(id);
        List<DamageData.Item> open = new ArrayList<>();
        for (DamageData.Item i : o.items) if (i.status == DamageData.Status.OPEN) open.add(i);
        List<ThreatHooks.Broken> machines = ThreatHooks.machines == null ? List.of() : ThreatHooks.machines.list(p);

        // 1. Charge & queue open blocks (already atomic across company/personal payers)
        if (!open.isEmpty()) {
            String no = queue(s, id, id, open, true);
            if (no != null) return net.indcomplex.hq.Outcome.no(no);
        }
        // 2. Charge knocked-out machines & buried chests atomically; if it fails, roll back queued blocks + refund!
        if (sum.machineCost() > 0 && !net.indcomplex.economy.Bank.charge(p, sum.machineCost(), "Base repair: machines & storage")) {
            for (DamageData.Item i : open) {
                if (i.status == DamageData.Status.QUEUED) {
                    refund(s, id, i.payer, i.paid);
                    i.paid = 0;
                    i.payer = "";
                    i.status = DamageData.Status.OPEN;
                }
            }
            data.setDirty();
            return net.indcomplex.hq.Outcome.no("You need " + Money.fmt(sum.totalCost()) + " to repair everything. Nothing was paid.");
        }
        if (!machines.isEmpty()) {
            List<BlockPos> pos = new ArrayList<>();
            for (ThreatHooks.Broken b : machines) pos.add(b.pos());
            Threat.clearRepaired(s, pos);
        }
        return net.indcomplex.hq.Outcome.yes("Paid " + Money.fmt(sum.totalCost()) + ". "
                + (open.isEmpty() ? "" : open.size() + " blocks queued for rebuild. ")
                + (machines.isEmpty() ? "" : machines.size() + " machines/storage restored."));
    }

    static void sync(ServerPlayer p, boolean open, String msg) {
        MinecraftServer s = p.server;
        UUID id = p.getUUID();
        CompoundTag t = new CompoundTag();
        t.putBoolean("open", open);
        t.putString("msg", msg);
        t.putBoolean("on", on());
        if (on()) {
            DamageData.Owner o = DamageData.get(s).of(id);
            ListTag rows = new ListTag();
            long total = 0;
            for (Group g : groups(s, id)) {
                CompoundTag c = new CompoundTag();
                long cost = cost(s, g.items()), fresh = 0;
                for (DamageData.Item i : g.items()) fresh += newPrice(s, i);
                DamageData.Fight f = o.fights.get(g.items().get(0).fight);
                c.putString("k", g.key()); c.putString("t", g.title()); c.putString("who", f == null ? "" : f.who());
                c.putInt("n", g.items().size()); c.putLong("cost", cost); c.putLong("new", fresh); c.putBoolean("held", g.held());
                rows.add(c);
                if (!g.held()) total += cost;
            }
            t.put("rows", rows);
            t.putLong("total", total);
            t.putInt("queued", (int) o.items.stream().filter(i -> i.status == DamageData.Status.QUEUED).count());
            t.putInt("count", o.items.size());
            t.putLong("auto", o.autoLimit);
            t.putBoolean("own", o.ownBlocks);
            t.putBoolean("fight", Director.raid(id) != null);
            ListTag machines = new ListTag();
            if (ThreatHooks.machines != null) for (ThreatHooks.Broken b : ThreatHooks.machines.list(p)) {
                CompoundTag c = new CompoundTag();
                c.putLong("pos", b.pos().asLong()); c.putString("t", b.name()); c.putLong("cost", b.price());
                machines.add(c);
            }
            t.put("machines", machines);
            long mTotal = 0;
            for (int k = 0; k < machines.size(); k++) mTotal += machines.getCompound(k).getLong("cost");
            t.putLong("everythingTotal", total + mTotal);
            t.putInt("brokenCount", machines.size());
            t.putInt("guards", (int) GarrisonData.get(p.serverLevel()).tickets.stream().filter(k -> id.equals(k.owner)).count());
        }
        PacketDistributor.sendToPlayer(p, new State(t));
    }

    /** Every button of the screen. The packet can be forged: everything is read again from the player's own list. */
    static void act(ServerPlayer p, String action, String key, long value) {
        if (!on()) { sync(p, false, ""); return; }
        MinecraftServer s = p.server;
        UUID id = p.getUUID();
        DamageData data = DamageData.get(s);
        DamageData.Owner o = data.of(id);
        migrate(s, id);
        sweep(s, id);
        String msg = "";
        switch (action) {
            case "row", "forget" -> {
                Group g = null;
                for (Group x : groups(s, id)) if (x.key().equals(key)) g = x;
                if (g == null) msg = "The list changed. Look again.";
                else if (action.equals("forget")) { for (DamageData.Item i : g.items()) dropEntry(s, id, i); }
                else msg = press(s, id, g.items(), value);
                tidy(o);
            }
            case "all" -> {
                List<DamageData.Item> items = new ArrayList<>();
                for (DamageData.Item i : o.items) if (i.status == DamageData.Status.OPEN) items.add(i);
                if (!items.isEmpty()) msg = press(s, id, items, value);
            }
            case "everything" -> {
                var res = repairEverything(p, value);
                msg = res.say();
            }
            case "auto" -> {
                int k = 0;
                for (int n = 0; n < AUTO_STEPS.length; n++) if (AUTO_STEPS[n] == o.autoLimit) k = n;
                o.autoLimit = AUTO_STEPS[(k + 1) % AUTO_STEPS.length];
                data.setDirty();
            }
            case "own" -> { o.ownBlocks = !o.ownBlocks; data.setDirty(); }
            case "machine" -> {
                if (ThreatHooks.machines != null) msg = ThreatHooks.machines.repair(p, BlockPos.of(value));
            }
            default -> {}
        }
        sync(p, false, msg);
    }
    /** shown = the price the player saw on the button: never take more than that. */
    private static String press(MinecraftServer s, UUID id, List<DamageData.Item> items, long shown) {
        if (cost(s, items) > shown) return "The price changed. Look again.";
        String no = queue(s, id, id, items, true);
        return no != null ? no : "";
    }

    static void say(ServerPlayer p, String s, ChatFormatting c) { p.sendSystemMessage(Component.literal("[Builders] " + s).withStyle(c)); }
}
