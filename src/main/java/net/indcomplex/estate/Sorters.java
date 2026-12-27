/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.estate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.hq.Outcome;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineItems;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.storage.StorageBE;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

public final class Sorters {
    private Sorters() {}
    /** Work limit: each pass looks at this many containers and moves at most this many stacks per sorter. */
    public static final int EVERY_TICKS = 20, SCAN = 64, MOVES = 8;
    /** Sorters on one site. */
    public static final int MAX = 8;
    /** A facility gets supplies for this many runs of each machine's job. */
    static final int SETS = 8;

    private static final Map<UUID, String> STATUS = new HashMap<>();
    private static final Map<Integer, Integer> CURSOR = new HashMap<>();                  // site id -> next box
    private static final Map<Integer, Ingredient> INSERTS = new HashMap<>();              // insert level -> any insert that good

    /** One container that may be sorted. handler = this block's own slots (a double chest is two of these). */
    static final class Box {
        final BlockPos pos; final BlockEntity be; final IItemHandler inv;
        Box(BlockEntity be) { this.be = be; this.pos = be.getBlockPos(); this.inv = new InvWrapper((Container) be); }
    }
    /** One facility of a site with what may be sorted in it. */
    static final class Building {
        String label, company; boolean warehouse;
        ConstructData.Site at;
        final List<Box> boxes = new ArrayList<>();
        final List<ProductionMachineBlockEntity> machines = new ArrayList<>();
    }

    // ------------------------------------------------------------------ hiring
    static IndustrialNpc npc(ServerLevel ow, UUID id) { return ow.getEntity(id) instanceof IndustrialNpc n && !n.isRemoved() ? n : null; }

    public static boolean listed(IndustrialNpc n) {
        if (!(n.level() instanceof ServerLevel sl)) return true;
        for (EstateData.Site s : EstateData.get(sl.getServer()).sites.values()) if (s.sorters.contains(n.getUUID())) return true;
        return false;
    }

    /** The land owner of a site, null when none of its claims is owned. */
    static UUID owner(MinecraftServer s, EstateData.Site site) {
        PropertyData pd = PropertyData.get(s.overworld());
        for (int id : site.claims) { Claim c = pd.find(Claim.Kind.DEED, id); if (c != null && c.owner != null) return c.owner; }   // the first piece's
        return null;
    }

    public static Outcome hireHere(ServerPlayer p) {
        if (!Estate.on()) return Outcome.no("Sorters are switched off on this server.");
        ServerLevel ow = p.server.overworld();
        PropertyData pd = PropertyData.get(ow);
        Claim here = p.serverLevel() == ow ? pd.claimAt(p.blockPosition().getX(), p.blockPosition().getZ()) : null;
        if (here != null && p.getUUID().equals(here.owner)) {
            EstateData.Site site = Estate.siteOf(ow, here);
            if (site != null) return hire(p, site.id);
        }
        for (Claim c : pd.ownedBy(p.getUUID())) {
            if (!p.getUUID().equals(c.owner)) continue;
            EstateData.Site site = Estate.siteOf(ow, c);
            if (site == null) continue;
            for (Building b : buildings(ow, site, false))
                if (ChunkGate.hasChunk(ow, (b.at.x0b + b.at.x1b) >> 5, (b.at.z0b + b.at.z1b) >> 5)) return hire(p, site.id);
        }
        return Outcome.no("Stand on your own plot with a facility on it, then hire.");
    }

    public static Outcome hire(ServerPlayer p, int siteId) {
        if (!Estate.on()) return Outcome.no("Sorters are switched off on this server.");
        ServerLevel ow = p.server.overworld();
        EstateData d = EstateData.get(p.server);
        EstateData.Site site = d.sites.get(siteId);
        if (site == null || !p.getUUID().equals(owner(p.server, site))) return Outcome.no("That is not your plot.");
        if (site.sorters.size() >= MAX) return Outcome.no("This plot already has " + MAX + " sorters.");
        List<Building> all = buildings(ow, site, false);
        if (all.isEmpty()) return Outcome.no("Order a facility with Build here first: sorters work inside builder-made buildings.");
        all.sort(Comparator.comparing((Building b) -> !b.warehouse));
        BlockPos at = null;
        for (Building b : all) {
            at = standIn(ow, b.at, p.serverLevel() == ow ? p.blockPosition() : null);
            if (at != null) break;
        }
        if (at == null) return Outcome.no("Go to your plot first: it isn't loaded.");
        IndustrialNpc n = net.indcomplex.world.World.NPC.get().create(ow);
        if (n == null) return Outcome.no("Could not hire right now.");
        int fee = net.indcomplex.shop.ShopServer.wage("sorter");
        if (!Hooks.charge.charge(p, fee, "Hire sorter")) return Outcome.no("You need $" + fee + " for the signing fee.");
        n.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        n.setup("property", "sorter", "machinist", null, at);
        n.hireWorker(p.getUUID(), net.indcomplex.core.Days.of(ow), at);
        ow.addFreshEntity(n);
        site.sorters.add(n.getUUID());
        d.setDirty();
        return Outcome.yes(n.npcName() + " hired as sorter ($" + fee + "/day) and working on " + (site.name.isEmpty() ? "your plot" : site.name) + ". Sneak + empty hand on a chest to have it left alone.");
    }

    private static BlockPos standIn(ServerLevel lv, ConstructData.Site b, BlockPos player) {
        if (player != null && inside(b, player)) return player;
        int cx = (b.x0b + b.x1b) / 2, cz = (b.z0b + b.z1b) / 2;
        ChunkGate.loadBriefly(lv, new BlockPos(cx, b.floorY, cz));
        for (int r = 0; r <= 8; r++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            if (!ChunkGate.hasChunk(lv, (cx + dx) >> 4, (cz + dz) >> 4)) continue;
            for (int y = b.floorY; y <= b.floorY + 4; y++) {
                BlockPos q = new BlockPos(cx + dx, y, cz + dz);
                if (lv.getBlockState(q).getCollisionShape(lv, q).isEmpty() && lv.getBlockState(q.above()).getCollisionShape(lv, q.above()).isEmpty()
                        && !lv.getBlockState(q.below()).getCollisionShape(lv, q.below()).isEmpty()) return q;
            }
        }
        return null;
    }

    /** IndustrialNpc: fired, quit, unpaid or killed. */
    public static void gone(IndustrialNpc n) {
        if (!(n.level() instanceof ServerLevel sl)) return;
        EstateData d = EstateData.get(sl.getServer());
        for (EstateData.Site s : d.sites.values()) if (s.sorters.remove(n.getUUID())) d.setDirty();
        STATUS.remove(n.getUUID());
    }

    /** What the sorter is doing, in plain words (worker list, crew tab, right click). */
    public static String status(IndustrialNpc n) {
        if (!Estate.on()) return "Stopped: sorting is switched off on this server.";
        if (n.isPaused()) return "Paused.";
        return STATUS.getOrDefault(n.getUUID(), "Starting.");
    }

    // ------------------------------------------------------------------ what is on a site
    static boolean inside(ConstructData.Site b, BlockPos p) {
        return p.getX() >= b.x0b && p.getX() <= b.x1b && p.getZ() >= b.z0b && p.getZ() <= b.z1b && p.getY() >= b.floorY - 6 && p.getY() <= b.floorY + 40;
    }

    private static boolean container(BlockEntity be) {
        return be instanceof StorageBE || be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity || be instanceof ShulkerBoxBlockEntity;
    }

    /** The finished buildings inside the site's claims; with fill, also what is in their loaded chunks. */
    static List<Building> buildings(ServerLevel ow, EstateData.Site site, boolean fill) {
        List<Building> out = new ArrayList<>();
        for (ConstructData.Site cs : Estate.buildings(ow, site)) {
            if (!cs.done) continue;
            Building b = new Building();
            b.at = cs;
            b.warehouse = cs.what.contains("warehouse");
            b.label = label(cs.what);
            b.company = site.company.getOrDefault(cs.id, "");
            // a company that was sold or closed since: the building is left alone
            Claim land = PropertyData.get(ow).claimAt((cs.x0b + cs.x1b) / 2, (cs.z0b + cs.z1b) / 2);
            if (!b.company.isEmpty() && (land == null || !Estate.companyAllowed(ow.getServer(), land, b.company))) continue;
            if (fill) fill(ow, b);
            out.add(b);
        }
        return out;
    }

    private static String label(String what) {
        for (Facility f : Facility.values()) {
            String stem = f.piece.endsWith("_a") ? f.piece.substring(0, f.piece.length() - 2) : f.piece;
            if (what.equals(f.piece) || what.startsWith(stem)) return f.label;
        }
        return what.contains("warehouse") ? "Warehouse" : what.replace('_', ' ');
    }

    private static void fill(ServerLevel lv, Building b) {
        for (int cx = b.at.x0b >> 4; cx <= b.at.x1b >> 4; cx++) for (int cz = b.at.z0b >> 4; cz <= b.at.z1b >> 4; cz++) {
            if (!ChunkGate.hasChunk(lv, cx, cz)) continue;
            for (BlockEntity be : lv.getChunk(cx, cz).getBlockEntities().values()) {
                if (be.isRemoved() || !inside(b.at, be.getBlockPos())) continue;
                if (be instanceof ProductionMachineBlockEntity m) { if (!net.indcomplex.npclaunch.Company.owned(m.getBlockState())) b.machines.add(m); }
                else if (container(be)) b.boxes.add(new Box(be));
            }
        }
        b.boxes.sort(Comparator.comparingLong(x -> x.pos.asLong()));
    }

    /** "keep" or "private" as a word of the container's own name. */
    static boolean keepName(String name) {
        for (String w : name.toLowerCase(Locale.ROOT).split("[^a-z]+")) if (w.equals("keep") || w.equals("private")) return true;
        return false;
    }

    static boolean leftAlone(EstateData.Site site, Box b) {
        if (site.keep.contains(b.pos.asLong())) return true;
        return b.be instanceof BaseContainerBlockEntity c && c.getCustomName() != null && keepName(c.getCustomName().getString());
    }

    private static boolean open(ServerLevel lv, Box b) {
        for (ServerPlayer p : lv.players())
            for (var slot : p.containerMenu.slots)
                if (slot.container == b.be || slot.container instanceof CompoundContainer cc && cc.contains((Container) b.be)) return true;
        return false;
    }

    // ------------------------------------------------------------------ one safe move
    /**
     * Moves up to max of one slot into another container, whole within this call: first ask what fits, take only that, and
     * whatever is refused after all goes back. Returns how many arrived.
     */
    static int move(IItemHandler from, int slot, IItemHandler to, int max) {
        ItemStack seen = from.extractItem(slot, max, true);
        if (seen.isEmpty()) return 0;
        int n = seen.getCount() - ItemHandlerHelper.insertItemStacked(to, seen.copy(), true).getCount();
        if (n <= 0) return 0;
        ItemStack got = from.extractItem(slot, n, false);
        if (got.isEmpty()) return 0;
        int took = got.getCount();
        ItemStack left = ItemHandlerHelper.insertItemStacked(to, got, false);
        int moved = took - left.getCount();
        if (!left.isEmpty()) left = from.insertItem(slot, left, false);
        if (!left.isEmpty()) ItemHandlerHelper.insertItemStacked(from, left, false);
        return moved;
    }

    static int count(IItemHandler h, Item item) {
        int n = 0;
        for (int i = 0; i < h.getSlots(); i++) if (h.getStackInSlot(i).is(item)) n += h.getStackInSlot(i).getCount();
        return n;
    }

    private static boolean takes(Box dst, ItemStack st) {
        return !(dst.be instanceof ShulkerBoxBlockEntity) || st.getItem().canFitInsideContainerItems();
    }

    // ------------------------------------------------------------------ the work
    static void tick(MinecraftServer s) {
        EstateData d = EstateData.get(s);
        ServerLevel ow = s.overworld();
        Set<Long> workers = null;
        for (EstateData.Site site : d.sites.values()) {
            if (site.sorters.isEmpty()) continue;
            UUID boss = owner(s, site);
            List<IndustrialNpc> crew = new ArrayList<>();
            for (UUID id : new ArrayList<>(site.sorters)) {
                IndustrialNpc n = npc(ow, id);
                if (n == null) continue;                                   // unloaded: no work, no catch-up later
                if (boss == null || !boss.equals(n.owner())) { n.fire(null); continue; }
                if (!n.isPaused() && ChunkGate.hasChunk(ow, n.blockPosition().getX() >> 4, n.blockPosition().getZ() >> 4)) crew.add(n);
            }
            if (crew.isEmpty()) continue;
            prune(ow, site);
            if (workers == null) workers = workerChests(ow);
            String said = work(s, ow, site, buildings(ow, site, true), crew, workers);
            for (IndustrialNpc n : crew) STATUS.put(n.getUUID(), said);
        }
    }

    /** The pickup, delivery and sales chests of every other hired worker: the player set those, sorters stay out. */
    private static Set<Long> workerChests(ServerLevel ow) {
        Set<Long> out = new HashSet<>();
        for (IndustrialNpc n : ow.getEntities(net.indcomplex.world.World.NPC.get(), x -> !x.isRemoved() && !x.role().equals("sorter")))
            for (BlockPos p : new BlockPos[]{n.srcPos(), n.dstPos()})
                if (p != null && ChunkGate.hasChunk(ow, p.getX() >> 4, p.getZ() >> 4)) out.addAll(cells(ow, p));
        return out;
    }

    /** A container's cells: both halves of a double chest. */
    private static List<Long> cells(ServerLevel ow, BlockPos pos) {
        List<Long> cells = new ArrayList<>(List.of(pos.asLong()));
        BlockState st = ow.getBlockState(pos);
        if (st.getBlock() instanceof ChestBlock && st.getValue(ChestBlock.TYPE) != ChestType.SINGLE)
            cells.add(pos.relative(ChestBlock.getConnectedDirection(st)).asLong());
        return cells;
    }

    /** Marks whose chest is gone are dropped, and with a "ship out" mark what it was sending. */
    static void prune(ServerLevel ow, EstateData.Site site) {
        boolean changed = false;
        for (Set<Long> marks : List.of(site.keep, site.ship))
            changed |= marks.removeIf(at -> {
                BlockPos p = BlockPos.of(at);
                if (!ChunkGate.hasChunk(ow, p.getX() >> 4, p.getZ() >> 4)) return false;
                BlockEntity be = ow.getBlockEntity(p);
                return be == null || !container(be);
            });
        changed |= site.sent.values().removeIf(at -> !site.ship.contains(at));
        if (changed) EstateData.get(ow.getServer()).setDirty();
    }

    /** May goods go between these two? The building's own switch keeps it to its own company's warehouse. */
    private static boolean shares(EstateData.Site site, Building b, Building w) {
        return w.company.equals(b.company) || !site.apart.contains(b.at.id) && !site.apart.contains(w.at.id);
    }

    private static void index(Map<Item, Set<Box>> index, Item item, Box x) { index.computeIfAbsent(item, i -> new LinkedHashSet<>()).add(x); }

    /** One pass for one site: the sorters on duty add up to one move and scan budget. */
    private static String work(MinecraftServer s, ServerLevel ow, EstateData.Site site, List<Building> all, List<IndustrialNpc> crew,
                               Set<Long> workers) {
        List<Box> boxes = new ArrayList<>(), stockBoxes = new ArrayList<>();
        Map<Box, Building> in = new HashMap<>();
        Map<Item, Set<Box>> index = new HashMap<>();   // item -> boxes holding it
        for (Building b : all) for (Box x : b.boxes) {
            if (leftAlone(site, x) || workers.contains(x.pos.asLong()) || open(ow, x)) continue;
            boxes.add(x); in.put(x, b);
            if (b.warehouse && !site.ship.contains(x.pos.asLong())) stockBoxes.add(x);
            for (int i = 0; i < x.inv.getSlots(); i++) if (!x.inv.getStackInSlot(i).isEmpty()) index(index, x.inv.getStackInSlot(i).getItem(), x);
        }
        if (all.isEmpty()) return "Waiting: there is no finished facility on this plot.";
        if (boxes.isEmpty()) return "Waiting: no chests, shelves or racks to sort inside any building (marked ones are left alone).";
        int moves = MOVES * crew.size(), scan = Math.min(SCAN * crew.size(), boxes.size()), turn = 0;
        String did = null, stuck = null;
        Map<Building, Map<Ingredient, Integer>> wanted = new LinkedHashMap<>();
        Map<Building, Set<Box>> feeds = new HashMap<>();   // chests touching a machine: the machine is fed from these
        Set<Box> hold = new HashSet<>();                   // at a lab or an idle machine: nothing is hauled out of these
        for (Building b : all) { wanted.put(b, wanted(b)); feeds.put(b, touching(b, hold)); }

        // 1. supplies: to the chests of the facility whose machines need them, from the warehouse or from elsewhere in it
        for (Building b : all) {
            if (b.warehouse) continue;
            Set<Box> feed = feeds.get(b);
            for (var want : wanted.get(b).entrySet()) {
                if (moves <= 0) break;
                Ingredient ing = want.getKey();
                int have = 0;
                for (Box x : feed.isEmpty() ? b.boxes : feed) have += count(x.inv, ing);
                for (ProductionMachineBlockEntity m : b.machines) have += count(m.inv, ing);
                int need = want.getValue() - have;
                if (need <= 0) continue;
                Set<Box> from = new LinkedHashSet<>();
                for (ItemStack o : ing.getItems()) from.addAll(index.getOrDefault(o.getItem(), Set.of()));
                for (Box src : from) {
                    if (need <= 0 || moves <= 0) break;
                    Building w = in.get(src);
                    boolean stock = w.warehouse && shares(site, b, w) && !site.ship.contains(src.pos.asLong());
                    if (!stock && !(w == b && !feed.isEmpty() && !feed.contains(src) && !hold.contains(src))) continue;
                    for (int i = 0; i < src.inv.getSlots() && need > 0 && moves > 0; i++) {
                        ItemStack st = src.inv.getStackInSlot(i);
                        if (st.isEmpty() || !ing.test(st)) continue;
                        Box dst = supplyBox(b, feed, in, st);
                        if (dst == null) { stuck = "Waiting: the chests at " + b.label + " are full."; break; }
                        String what = st.getHoverName().getString();
                        Item item = st.getItem();
                        int got = move(src.inv, i, dst.inv, need);
                        if (got > 0) { need -= got; moves--; index(index, item, dst); did = "Took " + got + " " + what + (stock ? " from the warehouse to " : " to the machines in ") + b.label + "."; walk(crew.get(turn++ % crew.size()), dst); }
                    }
                }
            }
        }

        // 2. finished goods: facility -> a warehouse it shares with
        boolean hasWarehouse = all.stream().anyMatch(b -> b.warehouse);
        int at = CURSOR.getOrDefault(site.id, 0);
        for (int k = 0; k < scan && moves > 0; k++) {
            Box src = boxes.get((at + k) % boxes.size());
            Building b = in.get(src);
            if (b.warehouse || hold.contains(src)) continue;
            for (int i = 0; i < src.inv.getSlots() && moves > 0; i++) {
                ItemStack st = src.inv.getStackInSlot(i);
                if (st.isEmpty() || needed(wanted.get(b), st) || Jobs.producing(st.getItem()).isEmpty()) continue;
                boolean ships = site.sent.containsKey(BuiltInRegistries.ITEM.getKey(st.getItem()).toString());
                Box dst = null;
                boolean any = false;
                // marked "ship out" chests take what they have sent before; everything else goes to the ordinary ones
                for (int pass = ships ? 0 : 1; pass < 2 && dst == null; pass++)
                    for (Box x : pass == 0 ? boxes : stockBoxes) {
                        Building w = in.get(x);
                        if (!w.warehouse || !shares(site, b, w) || pass == 0 && !site.ship.contains(x.pos.asLong())) continue;
                        any = true;
                        if (takes(x, st) && ItemHandlerHelper.insertItemStacked(x.inv, st.copy(), true).getCount() < st.getCount()
                                && (dst == null || count(x.inv, st.getItem()) > count(dst.inv, st.getItem()))) dst = x;
                    }
                if (dst == null) { if (any) stuck = "Waiting: the warehouse is full."; continue; }
                String what = st.getHoverName().getString();
                Item item = st.getItem();
                int got = move(src.inv, i, dst.inv, st.getCount());
                if (got > 0) { moves--; index(index, item, dst); did = "Carried " + got + " " + what + " from " + b.label + " to the warehouse."; walk(crew.get(turn++ % crew.size()), dst); }
            }
        }

        // 3. warehouse <-> shipping company
        Warehouse.Run run = Warehouse.move(s, site, all, boxes, in, moves);
        moves -= run.moved();
        if (run.did() != null) did = run.did();
        if (run.stuck() != null) stuck = run.stuck();

        // 4. tidy inside one building: an item type goes to the container that already holds the most of it
        for (int k = 0; k < scan && moves > 0; k++) {
            Box src = boxes.get((at + k) % boxes.size());
            if (site.ship.contains(src.pos.asLong()) || hold.contains(src)) continue;
            Building b = in.get(src);
            merge(src.inv);
            for (int i = 0; i < src.inv.getSlots() && moves > 0; i++) {
                ItemStack st = src.inv.getStackInSlot(i);
                if (st.isEmpty() || feeds.get(b).contains(src) && needed(wanted.get(b), st)) continue;
                Box dst = tidyTarget(site, b, src, st, index.getOrDefault(st.getItem(), Set.of()), in);
                if (dst == null) continue;
                String what = st.getHoverName().getString();
                int got = move(src.inv, i, dst.inv, st.getCount());
                if (got > 0) { moves--; if (did == null) did = "Tidying " + b.label + ": put " + what + " with the rest."; walk(crew.get(turn++ % crew.size()), dst); }
            }
        }
        CURSOR.put(site.id, boxes.size() <= scan ? 0 : (at + scan) % boxes.size());

        String no = hasWarehouse ? "" : " No warehouse on this plot, so only sorting inside each building.";
        if (did != null) return did + no;
        if (stuck != null) return stuck;
        return "Nothing to sort: everything is where it belongs." + no;
    }

    private static void walk(IndustrialNpc n, Box to) { n.sorterGoTo(to.pos); }

    /** What this building should hold for its machines' current jobs (SETS runs each), and a cutting insert where one is missing. */
    private static Map<Ingredient, Integer> wanted(Building b) {
        Map<Ingredient, Integer> out = new LinkedHashMap<>();
        for (ProductionMachineBlockEntity m : b.machines) {
            Job j = m.isLab() || m.moved() ? null : m.job();
            if (j == null) continue;
            for (Job.Input in : j.inputs()) out.merge(in.ingredient(), in.count() * SETS, Integer::sum);
            int level = j.insertLevel();
            if (level > 0 && m.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT).isEmpty())
                out.merge(INSERTS.computeIfAbsent(level, v -> Ingredient.of(BuiltInRegistries.ITEM.stream()
                        .filter(i -> i instanceof MachineItems.InsertItem x && x.level >= v).map(ItemStack::new))), 1, Integer::sum);
        }
        return out;
    }

    private static boolean needed(Map<Ingredient, Integer> wanted, ItemStack st) {
        for (Ingredient i : wanted.keySet()) if (i.test(st)) return true;
        return false;
    }

    static int count(IItemHandler h, Ingredient ing) {
        int n = 0;
        for (int i = 0; i < h.getSlots(); i++) if (!h.getStackInSlot(i).isEmpty() && ing.test(h.getStackInSlot(i))) n += h.getStackInSlot(i).getCount();
        return n;
    }

    /** The chests touching any machine; those at a lab or an idle machine also go into hold. */
    private static Set<Box> touching(Building b, Set<Box> hold) {
        Set<Box> out = new LinkedHashSet<>();
        for (ProductionMachineBlockEntity m : b.machines) {
            Set<BlockPos> cells = new HashSet<>(Multiblock.neighbors(m.getBlockPos(), m.facing(), m.machineType()));
            boolean idle = m.isLab() || m.moved() || m.job() == null;
            for (Box x : b.boxes) if (cells.contains(x.pos)) { out.add(x); if (idle) hold.add(x); }
        }
        return out;
    }

    /** Where supplies go: a chest touching a machine, else the one holding most of the item. */
    private static Box supplyBox(Building b, Set<Box> feed, Map<Box, Building> usable, ItemStack st) {
        Box best = null;
        int most = -1;
        for (Box x : feed.isEmpty() ? b.boxes : feed) {
            if (!usable.containsKey(x) || !takes(x, st) || ItemHandlerHelper.insertItemStacked(x.inv, st.copyWithCount(1), true).getCount() > 0) continue;
            int c = count(x.inv, st.getItem());
            if (c > most) { best = x; most = c; }
        }
        return best;
    }

    /**
     * Ranked by how many of the item each holds, then by position: only ever move to a container ranked above the source,
     * so two sorters or two passes can never pass the same goods back and forth.
     */
    private static Box tidyTarget(EstateData.Site site, Building b, Box src, ItemStack st, Set<Box> holding, Map<Box, Building> in) {
        int mine = count(src.inv, st.getItem());
        Box best = null;
        int most = 0;
        for (Box x : holding) {
            if (x == src || in.get(x) != b || site.ship.contains(x.pos.asLong())) continue;
            int c = count(x.inv, st.getItem());
            if (c == 0 || !outranks(c, x.pos.asLong(), mine, src.pos.asLong()) || c <= most) continue;
            if (!takes(x, st) || ItemHandlerHelper.insertItemStacked(x.inv, st.copy(), true).getCount() >= st.getCount()) continue;
            best = x;
            most = c;
        }
        return best;
    }

    static boolean outranks(int count, long pos, int overCount, long overPos) { return count > overCount || count == overCount && pos < overPos; }

    /** Joins part stacks inside one container. */
    static void merge(IItemHandler h) {
        for (int j = 1; j < h.getSlots(); j++) {
            ItemStack late = h.getStackInSlot(j);
            if (late.isEmpty() || late.getCount() >= late.getMaxStackSize()) continue;
            for (int i = 0; i < j; i++) {
                ItemStack early = h.getStackInSlot(i);
                if (early.isEmpty() || early.getCount() >= early.getMaxStackSize() || !ItemStack.isSameItemSameComponents(early, late)) continue;
                ItemStack got = h.extractItem(j, early.getMaxStackSize() - early.getCount(), false);
                ItemStack left = h.insertItem(i, got, false);
                if (!left.isEmpty()) h.insertItem(j, left, false);
                late = h.getStackInSlot(j);
                if (late.isEmpty()) break;
            }
        }
    }

    // ------------------------------------------------------------------ the "leave alone" / "ship out" mark
    public static void listen() { NeoForge.EVENT_BUS.addListener(Sorters::click); }

    private static void click(PlayerInteractEvent.RightClickBlock e) {
        if (!Estate.on() || !(e.getEntity() instanceof ServerPlayer p) || e.getHand() != InteractionHand.MAIN_HAND
                || !p.isShiftKeyDown() || !p.getMainHandItem().isEmpty() || !p.getOffhandItem().isEmpty()) return;
        ServerLevel ow = p.server.overworld();
        if (e.getLevel() != ow) return;
        BlockPos pos = e.getPos();
        BlockEntity be = ow.getBlockEntity(pos);
        if (be == null || !container(be)) return;
        Claim c = PropertyData.get(ow).claimAt(pos.getX(), pos.getZ());
        if (c == null || !p.getUUID().equals(c.owner)) return;
        EstateData.Site site = Estate.siteOf(ow, c);
        if (site == null) return;
        ConstructData.Site building = null;
        for (ConstructData.Site cs : ConstructData.get(ow).sites.values()) if (cs.done && !cs.wall && inside(cs, pos)) building = cs;
        if (building == null) return;
        String msg = cycle(p.server, site, pos, building.what.contains("warehouse"));
        p.displayClientMessage(Component.literal(msg), true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        e.setCanceled(true);
    }

    /** Sorted -> left alone -> (warehouse only) ship out -> sorted. Both halves of a double chest together. */
    public static String cycle(MinecraftServer s, EstateData.Site site, BlockPos pos, boolean warehouse) {
        List<Long> cells = cells(s.overworld(), pos);
        String msg;
        if (site.keep.contains(pos.asLong())) {
            site.keep.removeAll(cells);
            if (warehouse) { site.ship.addAll(cells); msg = "Ship out: your shipping company collects what you put here."; }
            else msg = "Sorters use this one again.";
        } else if (site.ship.contains(pos.asLong())) {
            site.ship.removeAll(cells);
            site.sent.values().removeIf(cells::contains);   // what this chest was sending goes to the warehouse again
            msg = "Sorters use this one again.";
        } else {
            site.keep.addAll(cells);
            msg = "Leave alone: sorters will not touch this one.";
        }
        EstateData.get(s).setDirty();
        return msg;
    }

    // ------------------------------------------------------------------ self-check
    static void check(net.indcomplex.core.Checks.Report r) {
        ItemStackHandler a = new ItemStackHandler(2), b = new ItemStackHandler(1);
        a.setStackInSlot(0, new ItemStack(Items.IRON_INGOT, 64));
        b.setStackInSlot(0, new ItemStack(Items.IRON_INGOT, 60));
        int got = move(a, 0, b, 64);
        r.check("sort_move_into_nearly_full", got == 4 && a.getStackInSlot(0).getCount() == 60 && b.getStackInSlot(0).getCount() == 64);
        r.check("sort_move_into_full_takes_nothing", move(a, 0, b, 64) == 0 && a.getStackInSlot(0).getCount() == 60);
        a.setStackInSlot(1, new ItemStack(Items.IRON_INGOT, 30));
        merge(a);
        r.check("sort_merge_keeps_count", a.getStackInSlot(0).getCount() == 64 && a.getStackInSlot(1).getCount() == 26);
        r.check("sort_rank_one_way", outranks(5, 1, 5, 2) && !outranks(5, 2, 5, 1) && outranks(6, 2, 5, 1) && !outranks(5, 1, 5, 1));
        r.check("sort_keep_names", keepName("Keep") && keepName("my private stash") && !keepName("Keepsakes") && !keepName("Bolts"));
        EstateData.Site t = new EstateData.Site();
        Warehouse.note(t, "a", 1L, new ItemStack(Items.IRON_INGOT), 40);
        Warehouse.note(t, "a", 1L, new ItemStack(Items.IRON_INGOT), 24);
        Warehouse.note(t, "a", 2L, new ItemStack(Items.IRON_INGOT), 5);
        r.check("sort_deliveries_per_bay", t.inbox.size() == 2 && t.inbox.get(0).count == 64 && t.inbox.get(1).count == 5);
        r.check("sort_wage_is_loader_wage", net.indcomplex.shop.ShopServer.wage("sorter") == net.indcomplex.world.WorldConfig.LOADER_WAGE.get());
    }
}
