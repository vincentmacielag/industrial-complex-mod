/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import net.indcomplex.economy.Bank;
import net.minecraft.server.level.ServerPlayer;
import java.util.Set;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.HashSet;
import java.util.ArrayList;
import net.indcomplex.business.BizData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Where robots may work. A site is one claim, or 32 blocks on free land; chests of other people are left alone. */
@EventBusSubscriber(modid = "indcomplex")
public final class Sites {
    private Sites() {}

    private static Claim claim(ServerLevel lv, BlockPos p) {
        if (lv.dimension() != Level.OVERWORLD) return null;
        Claim c = PropertyData.get(lv).claimAt(p.getX(), p.getZ());
        return c == null || c.owner == null ? null : c;
    }

    /** Two claims are two sites; with free land on either side they belong together within 32 blocks. */
    public static boolean same(ServerLevel lv, BlockPos a, BlockPos b) {
        if (!net.indcomplex.core.Lanes.on("robots")) return true;
        Claim x = claim(lv, a), y = claim(lv, b);
        if (x != null && y != null) return x == y;
        return a.closerThan(b, OrderManager.RANGE);
    }

    private static BlockPos otherHalf(ServerLevel lv, BlockPos p) {
        if (!net.indcomplex.core.ChunkGate.has(lv, p)) return null;
        var s = lv.getBlockState(p);
        if (s.getBlock() instanceof net.minecraft.world.level.block.ChestBlock
                && s.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE)
            return p.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(s));
        return null;
    }

    /** May this owner's robots and workers use the container: never another person's, on a shared lot only their own. */
    public static boolean mayUse(ServerLevel lv, UUID owner, BlockPos p) {
        if (!net.indcomplex.core.Lanes.on("robots")) return true;
        var rack = net.indcomplex.storage.StorageBlock.unitAt(lv, p, lv.getBlockState(p));
        if (rack != null) p = rack.getBlockPos();   // 043 crew: every cell of a rack belongs to who put it down
        Placed d = lv.dimension() == Level.OVERWORLD ? Placed.get(lv) : null;
        UUID by = d == null ? null : d.by.get(p.asLong());
        if (by == null && d != null) {
            BlockPos other = otherHalf(lv, p);
            if (other != null) by = d.by.get(other.asLong());
        }
        if (lv.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity r && r.getLootTable() != null) return false;   // treasure nobody opened yet
        Claim c = claim(lv, p);
        if (c == null) return by == null || by.equals(owner);
        BizData.Biz b = null;
        if (c.isMember(owner)) {
            if (c.company()) b = BizData.get(lv.getServer()).biz.get(c.biz);
        } else {
            String eb = net.indcomplex.estate.Estate.companyAt(lv, p);
            if (eb.isEmpty()) return false;
            b = BizData.get(lv.getServer()).biz.get(eb);
            if (b == null || b.role(owner) < 0) return false;
        }
        boolean shared = shared(lv, c, owner);
        if (!shared) return by == null || by.equals(owner);
        if (by == null) return b != null;   // company claims & estates allow Construction Crew / turnkey chests for any company member; personal shared lots still need /robots mine
        if (owner.equals(by)) return true;
        return b != null && b.role(by) >= 0;
    }

    private static boolean shared(ServerLevel lv, Claim c, UUID owner) {
        if (!c.owner.equals(owner) || !c.partners.isEmpty()) return true;
        if (c.kind == Claim.Kind.DEED)   // the owner's company mates may use a personal deed too
            for (BizData.Biz m : BizData.get(lv.getServer()).biz.values()) if (m.role(c.owner) >= 0 && m.members.size() > 1) return true;
        if (!c.company()) return false;
        BizData.Biz b = BizData.get(lv.getServer()).biz.get(c.biz);
        return b != null && b.members.size() > 1;
    }

    static boolean old(ServerLevel lv, UUID owner, BlockPos p) {
        Claim c = claim(lv, p);
        return c != null && !c.company() && c.isMember(owner) && shared(lv, c, owner) && !Placed.get(lv).by.containsKey(p.asLong())
                && !(lv.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity r && r.getLootTable() != null);
    }

    /** 040 leadfix: a container a page put down for this player; null = it is gone again. */
    public static void put(ServerLevel lv, BlockPos p, UUID who) {
        Placed d = Placed.get(lv);
        BlockPos other = otherHalf(lv, p);
        if (who == null) {
            d.by.remove(p.asLong());
            if (other != null) d.by.remove(other.asLong());
        } else {
            d.by.put(p.asLong(), who);
            if (other != null) d.by.putIfAbsent(other.asLong(), who);
        }
        d.bulk.remove(p.asLong());
        if (other != null) d.bulk.remove(other.asLong());
        d.setDirty();
        OrderManager.get(lv.getServer()).forgetStores();
    }

    /** Hired movers: container ownership records follow relocated chests and shelves. */
    public static void moved(ServerLevel lv, Map<BlockPos, BlockPos> to) {
        if (lv == null || to == null || to.isEmpty()) return;
        Placed d = Placed.get(lv);
        Map<Long, UUID> addBy = new HashMap<>();
        Set<Long> addBulk = new HashSet<>();
        boolean changed = false;
        for (var e : to.entrySet()) {
            long from = e.getKey().asLong(), dst = e.getValue().asLong();
            if (from == dst) continue;
            UUID u = d.by.remove(from);
            if (u != null) { addBy.put(dst, u); changed = true; }
            if (d.bulk.remove(from)) { addBulk.add(dst); changed = true; }
        }
        if (!changed) return;
        d.by.putAll(addBy);
        d.bulk.addAll(addBulk);
        d.setDirty();
        OrderManager.get(lv.getServer()).forgetStores();
    }

    public record Mark(boolean ok, String text) {}

    public static Mark markLot(ServerLevel lv, UUID who, BlockPos stand) {
        Claim c = claim(lv, stand);
        if (c == null || !c.isMember(who)) return new Mark(false, "Stand on a lot you belong to first.");
        Placed d = Placed.get(lv);
        List<BlockPos> done = new ArrayList<>();
        for (int cx = c.x0 >> 4; cx <= c.x1 >> 4; cx++) for (int cz = c.z0 >> 4; cz <= c.z1 >> 4; cz++) {
            if (!net.indcomplex.core.ChunkGate.hasChunk(lv, cx, cz)) continue;
            for (BlockEntity be : java.util.List.copyOf(lv.getChunk(cx, cz).getBlockEntities().values())) {
                BlockPos p = be.getBlockPos();
                if (!OrderManager.storage(be) || claim(lv, p) != c || !old(lv, who, p)) continue;
                d.by.put(p.asLong(), who);
                d.bulk.add(p.asLong());   // another member of the lot may undo this one
                done.add(p.immutable());
            }
        }
        int n = done.size();
        if (n == 0) return new Mark(false, "No chest here is waiting to be marked.");
        d.setDirty();
        OrderManager.get(lv.getServer()).forgetStores();
        String chests = n == 1 ? "1 old chest" : n + " old chests";
        tellOthers(lv, d, c, who, chests);
        String at = done.stream().limit(8).map(p -> p.getX() + " " + p.getY() + " " + p.getZ()).collect(java.util.stream.Collectors.joining(", "));
        return new Mark(true, "Marked " + chests + " as yours, at " + at + (n > 8 ? " and " + (n - 8) + " more" : "") + ". If one is somebody else's, look at it and type /robots notmine.");
    }

    /** Everybody else with rights on the lot gets one line, now or at their next login. */
    private static void tellOthers(ServerLevel lv, Placed d, Claim c, UUID who, String chests) {
        Set<UUID> others = new LinkedHashSet<>(c.partners.keySet());
        if (c.owner != null) others.add(c.owner);
        for (BizData.Biz b : BizData.get(lv.getServer()).biz.values())
            if (b.id.equals(c.biz) || c.kind == Claim.Kind.DEED && b.role(c.owner) >= 0) others.addAll(b.members.keySet());
        others.remove(who);
        ServerPlayer me = lv.getServer().getPlayerList().getPlayer(who);
        String name = me != null ? me.getGameProfile().getName() : who.equals(c.owner) ? c.ownerName : c.partners.getOrDefault(who, "A member");
        String lot = c.kind == Claim.Kind.LOT ? "lot " + c.id : "the land at " + c.x0 + " " + c.z0;
        String line = name + " marked " + chests + " on " + lot + " for their robots. Look at yours and type /robots notmine to take it back.";
        for (UUID u : others) {
            if (lv.getServer().getPlayerList().getPlayer(u) != null) Bank.tell(lv.getServer(), u, line, false);
            else { d.tell.computeIfAbsent(u, k -> new ArrayList<>()).add(line); d.setDirty(); }
        }
    }

    @SubscribeEvent
    public static void login(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Placed d = Placed.get(p.server.overworld());
        List<String> lines = d.tell.remove(p.getUUID());
        if (lines == null) return;
        d.setDirty();
        for (String line : lines) Bank.tell(p.server, p.getUUID(), line, false);
    }

    public static Mark mark(ServerLevel lv, UUID who, BlockPos at, boolean mine) {
        var state = lv.getBlockState(at);
        var unit = net.indcomplex.storage.StorageBlock.unitAt(lv, at, state);
        BlockPos p = unit != null ? unit.getBlockPos() : at;
        BlockEntity be = lv.getBlockEntity(p);
        if (lv.dimension() != Level.OVERWORLD || be == null || !OrderManager.storage(be)) return new Mark(false, "Look at a chest or shelf first.");
        Claim c = claim(lv, p);
        if (c == null || !c.isMember(who)) return new Mark(false, "That is not on a lot you belong to.");
        java.util.List<BlockPos> all = new java.util.ArrayList<>(java.util.List.of(p));
        var s = lv.getBlockState(p);
        if (s.getBlock() instanceof net.minecraft.world.level.block.ChestBlock
                && s.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE)
            all.add(p.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(s)));
        Placed d = Placed.get(lv);
        for (BlockPos q : all) {
            UUID by = d.by.get(q.asLong());
            if (mine && by != null && !by.equals(who)) return new Mark(false, "Somebody else is on record for that one.");
            if (!mine && !who.equals(by) && !(by != null && d.bulk.contains(q.asLong()))) return new Mark(false, "That one is not on record as yours.");
        }
        for (BlockPos q : all) { if (mine) d.by.put(q.asLong(), who); else d.by.remove(q.asLong()); d.bulk.remove(q.asLong()); }
        d.setDirty();
        OrderManager.get(lv.getServer()).forgetStores();
        return new Mark(true, mine ? "Marked as yours: your robots and workers may use it now." : "Not marked as yours any more.");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void placed(BlockEvent.EntityPlaceEvent e) {
        if (e.isCanceled() || !(e.getLevel() instanceof ServerLevel lv) || lv.dimension() != Level.OVERWORLD) return;
        BlockEntity be = lv.getBlockEntity(e.getPos());
        if (be == null || !OrderManager.storage(be)) return;
        Placed d = Placed.get(lv);
        BlockPos other = otherHalf(lv, e.getPos());
        if (e.getEntity() instanceof Player p) {
            d.by.put(e.getPos().asLong(), p.getUUID());
            d.bulk.remove(e.getPos().asLong());
            if (other != null) d.by.putIfAbsent(other.asLong(), p.getUUID());
        } else d.by.remove(e.getPos().asLong());
        d.setDirty();
        OrderManager.get(lv.getServer()).forgetStores();
    }

    /** Who put this container down, null when nobody is on record. */
    public static UUID placedBy(ServerLevel lv, BlockPos p) { return lv.dimension() == Level.OVERWORLD ? Placed.get(lv).by.get(p.asLong()) : null; }
    /** Every recorded container that passes the test. */
    public static List<BlockPos> placed(ServerLevel overworld, java.util.function.BiPredicate<BlockPos, UUID> want) {
        List<BlockPos> out = new java.util.ArrayList<>();
        Placed.get(overworld).by.forEach((k, v) -> { BlockPos p = BlockPos.of(k); if (want.test(p, v)) out.add(p); });
        return out;
    }

    /** Who put down which chest, from this version on. */
    static final class Placed extends SavedData {
        final Map<Long, UUID> by = new HashMap<>();
        final Set<Long> bulk = new HashSet<>();                   // marked by "/robots mine all"
        final Map<UUID, List<String>> tell = new HashMap<>();     // lines for members who were away

        static Placed get(ServerLevel lv) {
            return lv.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Placed::new, Placed::load, null), "indc_placed");
        }

        private static Placed load(CompoundTag t, net.minecraft.core.HolderLookup.Provider reg) {
            Placed d = new Placed();
            CompoundTag m = t.getCompound("by");
            for (String k : m.getAllKeys()) d.by.put(Long.parseLong(k), m.getUUID(k));
            for (long p : t.getLongArray("bulk")) d.bulk.add(p);
            CompoundTag w = t.getCompound("tell");
            for (String k : w.getAllKeys()) for (var line : w.getList(k, net.minecraft.nbt.Tag.TAG_STRING))
                d.tell.computeIfAbsent(UUID.fromString(k), x -> new ArrayList<>()).add(line.getAsString());
            return d;
        }

        @Override public CompoundTag save(CompoundTag t, net.minecraft.core.HolderLookup.Provider reg) {
            CompoundTag m = new CompoundTag();
            by.forEach((k, v) -> m.putUUID(Long.toString(k), v));
            t.put("by", m);
            t.putLongArray("bulk", bulk.stream().mapToLong(Long::longValue).toArray());
            CompoundTag w = new CompoundTag();
            tell.forEach((u, lines) -> {
                net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
                lines.forEach(x -> l.add(net.minecraft.nbt.StringTag.valueOf(x)));
                w.put(u.toString(), l);
            });
            t.put("tell", w);
            return t;
        }
    }
}
