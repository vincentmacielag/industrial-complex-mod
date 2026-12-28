/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.chips;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.automation.Links;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.metals.SmeltRecipe;
import net.indcomplex.metals.SmelterBlockEntity;
import net.indcomplex.metals.Smelters;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.orders.Triggers;
import net.indcomplex.orders.WorkerJob;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;

import java.util.*;

public final class FabCrew {
    private FabCrew() {}

    private static final String SITE = "FabSite", JOBS = "FabJobs";

    public static boolean on() { return Lanes.on("fabstaff"); }

    /** A crew member who stands at machines (the handler carries, like a hauler). */
    public static boolean station(IndustrialNpc n) {
        FabRole r = FabRole.of(n.role());
        return r != null && !r.porter && n.isHired() && on();
    }

    public static boolean unread(IndustrialNpc n) { return station(n) && (!n.fabSeen || n.fabFar); }

    public static UUID stationId(UUID worker, BlockPos at) { return UUID.nameUUIDFromBytes((worker + "/" + at.asLong()).getBytes()); }

    public static void site(IndustrialNpc n, int x0, int z0, int x1, int z1) { n.getPersistentData().putIntArray(SITE, new int[]{x0, z0, x1, z1}); }

    /** Is this crew member's fab inside the box? */
    public static boolean worksAt(IndustrialNpc n, int x0, int z0, int x1, int z1) {
        int[] s = n.getPersistentData().getIntArray(SITE);
        return s.length == 4 && s[0] <= x1 && s[2] >= x0 && s[1] <= z1 && s[3] >= z0;
    }

    /** Do both places lie in the factory one hired crew member of this owner (or their company) works in? */
    public static boolean together(MinecraftServer server, UUID owner, BlockPos a, BlockPos b) {
        return on() && Triggers.hired(server).stream().anyMatch(n -> FabRole.of(n.role()) != null && n.owner() != null
                && (owner.equals(n.owner()) || net.indcomplex.business.Business.canUse(owner, n.owner()))
                && worksAt(n, a.getX(), a.getZ(), a.getX(), a.getZ()) && worksAt(n, b.getX(), b.getZ(), b.getX(), b.getZ()));
    }

    public static void grow(IndustrialNpc n, int x0, int z0, int x1, int z1) {
        int[] s = n.getPersistentData().getIntArray(SITE);
        if (s.length == 4) site(n, Math.min(s[0], x0), Math.min(s[1], z0), Math.max(s[2], x1), Math.max(s[3], z1));
    }

    public static boolean hasMachine(IndustrialNpc n) {
        int[] s = n.getPersistentData().getIntArray(SITE);
        FabRole role = FabRole.of(n.role());
        if (role == null || s.length != 4 || n.level().getServer() == null) return false;
        OrderManager om = OrderManager.get(n.level().getServer());
        return machines(n.level().getServer(), role.plant, s[0], s[1], s[2], s[3]).stream().anyMatch(r -> om.usable(n.owner(), r));
    }

    private static final Map<String, MachineType> BY_NAME = new HashMap<>();

    /** 040 parity2: the furnaces of an ingot mill; the arc furnace of a chip fab belongs to its Crystal Grower. */
    private static List<ShopRegistry.Rec> furnaces(MinecraftServer server, int x0, int z0, int x1, int z1) {
        if (!net.indcomplex.core.Lanes.on("parity2")) return List.of();
        List<ShopRegistry.Rec> out = net.indcomplex.metals.Furnaces.in(server, x0, z0, x1, z1);
        String arc = Smelters.Kind.ARC.display;
        if (out.stream().anyMatch(r -> arc.equals(r.snap.getString("type"))) && !machines(server, FabRole.Plant.CHIP, x0, z0, x1, z1).isEmpty())
            out.removeIf(r -> arc.equals(r.snap.getString("type")));
        return out;
    }

    /** 040 parity2: what one of the ingot mill does, told by the desk that runs it. */
    public static java.util.function.Function<IndustrialNpc, String> ingot = n -> "";

    /** The machines of one kind of factory on the register inside the box, loaded or not. */
    public static List<ShopRegistry.Rec> machines(MinecraftServer server, FabRole.Plant plant, int x0, int z0, int x1, int z1) {
        if (plant == FabRole.Plant.INGOT) return furnaces(server, x0, z0, x1, z1);   // 040 parity2
        if (BY_NAME.isEmpty()) for (MachineType t : MachineType.values()) BY_NAME.put(t.display, t);
        List<ShopRegistry.Rec> out = new ArrayList<>();
        if (x1 <= x0) return out;
        for (ShopRegistry.Rec r : ShopRegistry.get(server).recs.values()) {
            if (!"minecraft:overworld".equals(r.dim) || r.pos.getX() < x0 || r.pos.getX() > x1 || r.pos.getZ() < z0 || r.pos.getZ() > z1) continue;
            MachineType t = BY_NAME.get(r.snap.getString("type"));
            if (t != null && plant.has(t)) out.add(r);
        }
        return out;
    }

    private static final Map<FabRole.Plant, Set<String>> CHAINS = new EnumMap<>(FabRole.Plant.class);

    /** Every job on the way to the plant's products: its own, and those of the parts they take. Never anything for weapons. */
    public static Set<String> chain(FabRole.Plant plant) {
        return CHAINS.computeIfAbsent(plant, p -> {
            Map<Item, List<Job>> makes = new HashMap<>();
            for (Job j : Jobs.all()) makes.computeIfAbsent(j.output().get().asItem(), k -> new ArrayList<>()).add(j);
            Deque<Item> todo = new ArrayDeque<>();
            for (String path : p.products) todo.add(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", path)));
            Set<Item> seen = new HashSet<>();
            Set<String> out = new HashSet<>();
            if (p == FabRole.Plant.CHIP) {
                for (ChipJobs.Family f : ChipJobs.FAMILIES) todo.add(ChipJobs.lookup(ChipJobs.chipId(f.id())));
                todo.add(ChipJobs.lookup("silicon_wafer"));
                todo.add(ChipJobs.lookup("accelerator_card"));
                for (String cid : net.indcomplex.clients.avionics.Avionics.CHIPS) todo.add(ChipJobs.lookup(cid));
                for (FabRole r : FabRole.Plant.CHIP.roles()) {
                    for (String ex : r.extra) {
                        out.add(ex);
                        Job ej = Jobs.get(ex);
                        if (ej != null) todo.add(ej.output().get().asItem());
                    }
                }
            }
            while (!todo.isEmpty()) {
                Item item = todo.pop();
                if (!seen.add(item)) continue;
                for (Job j : makes.getOrDefault(item, List.of())) {
                    out.add(j.id());
                    for (Job.Input in : j.inputs()) for (ItemStack s : in.ingredient().getItems()) todo.add(s.getItem());
                }
            }
            return Set.copyOf(out);
        });
    }

    public static boolean ownMachine(FabRole r, ProductionMachineBlockEntity pm) {
        if (r.plant != FabRole.Plant.CHIP) return r.owns(pm.machineType());
        return r.kinds.contains(pm.machineType().kind) || r == FabRole.TEST && pm.isLab();
    }

    public static Set<String> takes(FabRole r, ProductionMachineBlockEntity pm) {
        if (r.porter) return null;
        if (r.plant == FabRole.Plant.CHIP) {
            if (ownMachine(r, pm)) return Set.of();
            if (Chips.fabKind(pm.machineType().kind)) return null;
            for (Job j : pm.jobs()) if (r.extra.contains(j.id())) return r.extra;
            return null;
        }
        boolean own = r.owns(pm.machineType());
        if (!own && !r.helps(pm.machineType().kind)) return null;
        if (!own && r.plant.roles().stream().anyMatch(o -> o.owns(pm.machineType()))) return null;   // a colleague's own machine is never anyone's side job
        if (own) return Set.of();   // plant specialists run every valid job on their dedicated machines
        if (r == FabRole.WP_TEST && pm.isLab()) return Set.of();
        Set<String> chain = chain(r.plant);
        for (Job j : pm.jobs()) if (chain.contains(j.id())) return chain;
        return null;
    }

    private static final int YARD_GAP = 8;   // matches Share.ROAD

    /** Periodically expands FabSite to cover newly bought/connected claims in the owner's yard. */
    private static int[] refreshSite(IndustrialNpc n, ServerLevel sl, int[] s) {
        if (n.owner() == null || sl.dimension() != net.minecraft.world.level.Level.OVERWORLD) return s;
        net.indcomplex.property.PropertyData pd = net.indcomplex.property.PropertyData.get(sl);
        BlockPos anchor = n.homePos() != null ? n.homePos() : n.blockPosition();
        net.indcomplex.property.Claim seed = pd.claimAt(anchor.getX(), anchor.getZ());
        if (seed == null || seed.owner == null || !(seed.isMember(n.owner()) || net.indcomplex.business.Business.canUse(n.owner(), seed.owner))) {
            seed = pd.claimAt(n.blockPosition().getX(), n.blockPosition().getZ());
        }
        if (seed == null || seed.owner == null || !(seed.isMember(n.owner()) || net.indcomplex.business.Business.canUse(n.owner(), seed.owner))) return s;
        List<net.indcomplex.property.Claim> rest = new ArrayList<>();
        for (Collection<net.indcomplex.property.Claim> all : List.of(pd.lots.values(), pd.deeds, pd.exts))
            for (net.indcomplex.property.Claim c : all)
                if (c != seed && c.owner != null && (seed.company() && c.company() && seed.biz.equals(c.biz)
                        || Objects.equals(c.owner, seed.owner) && Objects.equals(c.biz, seed.biz))) rest.add(c);
        List<net.indcomplex.property.Claim> found = new ArrayList<>(List.of(seed));
        int x0 = Math.min(s[0], seed.x0), z0 = Math.min(s[1], seed.z0), x1 = Math.max(s[2], seed.x1), z1 = Math.max(s[3], seed.z1);
        for (int i = 0; i < found.size(); i++) {
            net.indcomplex.property.Claim a = found.get(i);
            for (var it = rest.iterator(); it.hasNext(); ) {
                net.indcomplex.property.Claim b = it.next();
                if (a.x0 - YARD_GAP <= b.x1 && b.x0 - YARD_GAP <= a.x1 && a.z0 - YARD_GAP <= b.z1 && b.z0 - YARD_GAP <= a.z1) {
                    found.add(b); it.remove();
                    x0 = Math.min(x0, b.x0); z0 = Math.min(z0, b.z0); x1 = Math.max(x1, b.x1); z1 = Math.max(z1, b.z1);
                }
            }
        }
        if (x0 < s[0] || z0 < s[1] || x1 > s[2] || z1 > s[3]) {
            grow(n, x0, z0, x1, z1);
            return n.getPersistentData().getIntArray(SITE);
        }
        return s;
    }

    public static void work(IndustrialNpc n, ServerLevel sl) {
        FabRole role = FabRole.of(n.role());
        int[] s = n.getPersistentData().getIntArray(SITE);
        if (role == null || s.length != 4 || !on()) { gone(n); n.fabSeen = true; return; }
        if (n.tickCount % 400 < 40) s = refreshSite(n, sl, s);
        boolean far = false;
        OrderManager om = OrderManager.get(sl.getServer());
        List<IndustrialNpc> others = Triggers.hired(sl.getServer());
        List<AutomatonEntity> robots = Triggers.robotsNow(sl.getServer(), n.owner()).stream()
                .filter(a -> a.mode() == AutomatonEntity.Mode.TEND && om.worksOnOrders(a.getUUID())).toList();
        Set<BlockPos> his = new LinkedHashSet<>();
        Set<Object> support = new HashSet<>();   // one support machine is enough (other plants: one of each type)
        CompoundTag saved = n.getPersistentData().getCompound(JOBS);
        CompoundTag keep = new CompoundTag();
        BlockPos origin = n.homePos() != null ? n.homePos() : n.blockPosition();
        List<ShopRegistry.Rec> recs = new ArrayList<>();
        for (ShopRegistry.Rec r : ShopRegistry.get(sl.getServer()).recs.values()) {
            BlockPos at = r.pos;
            if ("minecraft:overworld".equals(r.dim) && at.getX() >= s[0] && at.getZ() >= s[1] && at.getX() <= s[2] && at.getZ() <= s[3]) recs.add(r);
        }
        recs.sort(Comparator.comparingDouble(r -> r.pos.distSqr(origin)));
        for (ShopRegistry.Rec r : recs) {
            BlockPos at = r.pos;
            if (!ChunkGate.has(sl, at)) {
                String key = Long.toString(at.asLong());
                if (n.fab.containsKey(at)) his.add(at);
                else if (saved.contains(key)) { keep.put(key, saved.getCompound(key)); far = true; }
                continue;
            }
            if (!(sl.getBlockEntity(at) instanceof ProductionMachineBlockEntity pm)) continue;
            Set<String> only = takes(role, pm);
            if (only == null || !om.usable(n.owner(), r)) continue;
            boolean own = ownMachine(role, pm);
            if (others.stream().anyMatch(o -> at.equals(o.machinePos()))
                    || robots.stream().anyMatch(a -> own ? a.machines.contains(at) : a.machines.contains(at) || a.covers(at))) continue;
            if (others.stream().anyMatch(o -> o != n && o.fab.containsKey(at))) continue;
            if (!own && others.stream().anyMatch(o -> {
                if (o == n || o.owner() == null || !(n.owner().equals(o.owner()) || net.indcomplex.business.Business.canUse(n.owner(), o.owner())) || !worksAt(o, at.getX(), at.getZ(), at.getX(), at.getZ())) return false;
                FabRole or = FabRole.of(o.role());
                return or != null && !or.porter && ownMachine(or, pm);
            })) continue;
            if (role.plant == FabRole.Plant.CHIP && !own && !support.add(pm.machineType().kind)) continue;
            his.add(at);
            if (!n.fab.containsKey(at)) {
                WorkerJob w = new WorkerJob(n, at, only.isEmpty() ? null : only);
                w.load(saved.getCompound(Long.toString(at.asLong())));
                n.fab.put(at, w);
            }
        }
        for (var it = n.fab.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (!his.contains(e.getKey())) { e.getValue().gone(); it.remove(); }
        }
        n.fabSeen = true; n.fabFar = far;
        ProductionMachineBlockEntity visit = null;
        for (var e : n.fab.entrySet()) {
            if (ChunkGate.has(sl, e.getKey()) && sl.getBlockEntity(e.getKey()) instanceof ProductionMachineBlockEntity pm) {
                e.getValue().operate(sl, pm);
                if (visit == null || pm.running() && !visit.running()) visit = pm;
            }
            CompoundTag t = new CompoundTag();
            e.getValue().save(t);
            keep.put(Long.toString(e.getKey().asLong()), t);
        }
        n.getPersistentData().put(JOBS, keep);
        if (role == FabRole.CRYSTAL && n.tickCount % 200 < 40) silicon(n, sl, s);
        if (visit != null && n.order.walk() == null && !n.order.busy() && !n.order.fetches(sl) && n.getMainHandItem().isEmpty()) walk(n, sl, visit, s);
    }

    private static FabRole.Plant plantOf(IndustrialNpc n) {
        FabRole r = FabRole.of(n.role());
        return r == null ? null : r.plant;
    }

    private static final String SILICON = "IcSiliconWhy";
    private static final SmeltRecipe.In COAL_FUEL = new SmeltRecipe.In(() -> List.of(net.minecraft.world.item.Items.COAL, net.minecraft.world.item.Items.CHARCOAL), 1);

    private static boolean isSiliconInput(ItemStack st, List<SmeltRecipe> mgRecipes) {
        if (st.isEmpty()) return false;
        for (SmeltRecipe r : mgRecipes)
            for (SmeltRecipe.In in : r.inputs())
                if (in.matches(st)) return true;
        return false;
    }

    static void silicon(IndustrialNpc n, ServerLevel sl, int[] s) {
        List<SmelterBlockEntity> furnaces = arcs(sl, n.owner(), s);
        Item mg = ChipJobs.lookup("metallurgical_silicon");
        List<SmeltRecipe> arcRecipes = Smelters.forKind(Smelters.Kind.ARC);
        List<SmeltRecipe> mgRecipes = arcRecipes.stream().filter(r -> r.icon().is(mg)).toList();
        var short_ = OrderManager.get(sl.getServer()).shortage(n.owner(), Map.of(), i -> false);
        int need = 0;
        BlockPos to = null;
        if (short_ != null) {
            for (var lack : short_.orders()) need += lack.missing().getOrDefault(mg, 0);
            to = short_.orders().stream().filter(l -> l.chest() != null && l.missing().containsKey(mg)).map(OrderManager.Lack::chest).findFirst().orElse(short_.chest());
        }
        Set<BlockPos> chests = new LinkedHashSet<>();
        if (to != null && net.indcomplex.orders.Share.walk(sl, n.owner(), n.blockPosition(), to)) { chests.add(to); chests.addAll(net.indcomplex.managerbuy.Supplies.stores(sl.getServer(), n.owner(), sl, to)); }   // bought material goes there when the first is full; 043 share: never into a chest of a place far away
        List<BlockPos> near = new ArrayList<>(n.fab.keySet());
        for (SmelterBlockEntity f : furnaces) near.add(f.getBlockPos());
        for (BlockPos m : near)
            for (BlockPos b : BlockPos.betweenClosed(m.offset(-4, -1, -4), m.offset(4, 1, 4)))
                if (ChunkGate.has(sl, b) && OrderManager.keepsSupplies(sl.getBlockEntity(b)) && net.indcomplex.orders.Sites.mayUse(sl, n.owner(), b)) chests.add(b.immutable());
        for (BlockPos b : OrderManager.get(sl.getServer()).spare(n.owner(), sl, n.blockPosition()))   // 043 crew: any box or rack on the connected yard
            if (ChunkGate.has(sl, b) && OrderManager.keepsSupplies(sl.getBlockEntity(b))
                    && (b.getX() >= s[0] && b.getX() <= s[2] && b.getZ() >= s[1] && b.getZ() <= s[3]
                        || net.indcomplex.orders.Share.walk(sl, n.owner(), n.blockPosition(), b))) chests.add(b);
        for (SmelterBlockEntity f : furnaces) {
            // out first
            ItemStack out = f.items.getStackInSlot(SmelterBlockEntity.OUT);
            if (out.is(mg)) {
                ItemStack rest = out.copy();
                for (BlockPos c : chests) {
                    IItemHandler h = Links.handler(sl, c);
                    if (h != null) rest = ItemHandlerHelper.insertItemStacked(h, rest, false);
                    if (rest.isEmpty()) break;
                }
                f.items.setStackInSlot(SmelterBlockEntity.OUT, rest);
            }
            if (f.items.getStackInSlot(SmelterBlockEntity.OUT).is(mg)) need -= f.items.getStackInSlot(SmelterBlockEntity.OUT).getCount();   // no chest had room
        }
        String why = furnaces.isEmpty() && need > 0 ? "no Electric Arc Furnace on this land" : "";
        for (SmelterBlockEntity f : furnaces) if (need > 0 && f.items.getStackInSlot(SmelterBlockEntity.OUT).is(mg)) why = "no chest has room for the silicon";
        for (SmelterBlockEntity f : furnaces) {
            // Skip furnaces holding non-silicon output or actively smelting a non-silicon metal
            ItemStack outSlot = f.items.getStackInSlot(SmelterBlockEntity.OUT);
            if (!outSlot.isEmpty() && !outSlot.is(mg)) continue;
            boolean smeltingSilicon = f.units > 0 && f.active >= 0 && f.active < arcRecipes.size() && arcRecipes.get(f.active).icon().is(mg);
            if (f.units > 0 && !smeltingSilicon) continue;
            boolean hasNonSiliconIn = false, hasAnyIn = false;
            for (int i = SmelterBlockEntity.IN0; i < SmelterBlockEntity.IN0 + 3; i++) {
                ItemStack st = f.items.getStackInSlot(i);
                if (st.isEmpty()) continue;
                hasAnyIn = true;
                if (!isSiliconInput(st, mgRecipes)) { hasNonSiliconIn = true; break; }
            }
            if (hasNonSiliconIn) continue;
            // 043 share: what is left of an uneven silicon load goes back to a chest, or it stops the furnace for ever (never disrupt non-silicon metal smelts)
            if (f.units == 0 && hasAnyIn && mgRecipes.stream().noneMatch(r -> r.inputs().stream().allMatch(in -> {
                int have = 0;
                for (int i = SmelterBlockEntity.IN0; i < SmelterBlockEntity.IN0 + 3; i++)
                    if (in.matches(f.items.getStackInSlot(i))) have += f.items.getStackInSlot(i).getCount();
                return have >= in.count;
            }))) {
                for (int i = SmelterBlockEntity.IN0; i < SmelterBlockEntity.IN0 + 3; i++) {
                    if (f.items.getStackInSlot(i).isEmpty()) continue;
                    for (BlockPos c : chests) {
                        IItemHandler h = Links.handler(sl, c);
                        if (h != null && !f.items.getStackInSlot(i).isEmpty()) f.items.setStackInSlot(i, ItemHandlerHelper.insertItemStacked(h, f.items.getStackInSlot(i).copy(), false));
                    }
                }
                hasAnyIn = false;
                for (int i = SmelterBlockEntity.IN0; i < SmelterBlockEntity.IN0 + 3; i++)
                    if (!f.items.getStackInSlot(i).isEmpty()) { hasAnyIn = true; break; }
            }
            if (!f.grid() && f.heat < f.kind().heatPerUnit && f.items.getStackInSlot(SmelterBlockEntity.FUEL).isEmpty() && (need > 0 || hasAnyIn)) {
                int coalWant = Math.max(1, (Math.min(f.kind().batch, Math.max(1, need)) * f.kind().heatPerUnit + 1599) / 1600);
                load(sl, chests, COAL_FUEL, f, SmelterBlockEntity.FUEL, coalWant);
            }
            boolean cold = !f.grid() && f.heat < f.kind().heatPerUnit && f.items.getStackInSlot(SmelterBlockEntity.FUEL).isEmpty();
            if (need > 0 && f.units == 0 && cold) why = "the arc furnace has no power or fuel";
            boolean busy = smeltingSilicon || hasAnyIn;
            if (busy) {
                if (smeltingSilicon || !cold) need -= f.kind().batch;
                continue;
            }
            if (need <= 0 || cold) continue;
            for (SmeltRecipe r : mgRecipes) {
                int units = Math.min(f.kind().batch, (need + r.outCount() - 1) / r.outCount());
                for (SmeltRecipe.In in : r.inputs()) units = Math.min(units, Math.min(64, held(sl, chests, in)) / in.count);   // 043 share: one slot holds 64
                if (units <= 0) { why = "put quartz and coal in a chest by the arc furnace"; continue; }
                for (int k = 0; k < r.inputs().size(); k++) load(sl, chests, r.inputs().get(k), f, SmelterBlockEntity.IN0 + k, r.inputs().get(k).count * units);
                need -= units * r.outCount();
                break;
            }
        }
        n.getPersistentData().putString(SILICON, need > 0 ? why : "");
    }

    private static boolean mayUseArc(ServerLevel sl, UUID owner, BlockPos pos) {
        if (owner == null) return false;
        net.indcomplex.property.Claim c = net.indcomplex.property.PropertyData.get(sl).claimAt(pos.getX(), pos.getZ());
        return c != null && c.owner != null && (c.isMember(owner) || net.indcomplex.business.Business.canUse(owner, c.owner));
    }

    /** The loaded arc furnaces of this owner inside the box. */
    private static List<SmelterBlockEntity> arcs(ServerLevel sl, UUID owner, int[] s) {
        List<SmelterBlockEntity> furnaces = new ArrayList<>();
        if (s.length != 4) return furnaces;
        for (int x = s[0] >> 4; x <= s[2] >> 4; x++)
            for (int z = s[1] >> 4; z <= s[3] >> 4; z++) {
                var chunk = sl.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (var be : chunk.getBlockEntities().values())
                    if (be instanceof SmelterBlockEntity f && f.kind() == Smelters.Kind.ARC && f.handler() != null
                            && f.getBlockPos().getX() >= s[0] && f.getBlockPos().getX() <= s[2] && f.getBlockPos().getZ() >= s[1] && f.getBlockPos().getZ() <= s[3]
                            && mayUseArc(sl, owner, f.getBlockPos())) furnaces.add(f);
            }
        return furnaces;
    }

    /** For buying silicon's raw material: made = the silicon already in this owner's arc furnaces, lacks = who or what is missing to melt it ("" = nothing); cold = silicon whose material lies in a furnace without power. */
    public record Melt(int made, String lacks, int cold) {}
    public static Melt melt(MinecraftServer server, UUID owner) {
        Item mg = ChipJobs.lookup("metallurgical_silicon");
        Map<BlockPos, SmelterBlockEntity> all = new HashMap<>();
        boolean grower = false, warm = false;
        for (IndustrialNpc n : Triggers.hired(server)) {
            if (FabRole.of(n.role()) != FabRole.CRYSTAL || n.owner() == null || !(owner.equals(n.owner()) || net.indcomplex.business.Business.canUse(owner, n.owner())) || !(n.level() instanceof ServerLevel sl)) continue;
            grower = true;
            for (SmelterBlockEntity f : arcs(sl, owner, n.getPersistentData().getIntArray(SITE))) all.put(f.getBlockPos(), f);
        }
        int made = 0, done = 0;
        List<SmeltRecipe> rs = Smelters.forKind(Smelters.Kind.ARC);
        for (SmelterBlockEntity f : all.values()) {
            warm |= f.grid() || f.units > 0 || f.heat >= f.kind().heatPerUnit || !f.items.getStackInSlot(SmelterBlockEntity.FUEL).isEmpty();
            ItemStack out = f.items.getStackInSlot(SmelterBlockEntity.OUT);
            if (out.is(mg)) { made += out.getCount(); done += out.getCount(); }
            if (f.units > 0 && f.active >= 0 && f.active < rs.size() && rs.get(f.active).output().get() == mg) made += f.units * rs.get(f.active).outCount();
            for (SmeltRecipe r : rs) {
                if (r.output().get() != mg) continue;
                int units = Integer.MAX_VALUE;
                for (SmeltRecipe.In in : r.inputs()) {
                    int have = 0;
                    for (int i = SmelterBlockEntity.IN0; i < SmelterBlockEntity.IN0 + 3; i++) if (in.matches(f.items.getStackInSlot(i))) have += f.items.getStackInSlot(i).getCount();
                    units = Math.min(units, have / in.count);
                }
                if (units > 0) { made += units * r.outCount(); break; }
            }
        }
        return new Melt(warm ? made : done, !grower ? "hire a Crystal Grower on the Staff page of the Chip Fab" : all.isEmpty() ? "put an Electric Arc Furnace on the land of the Chip Fab (Machines page)"
                : !warm ? "give the Electric Arc Furnace power, or coal in its fuel slot" : "", warm ? 0 : made - done);
    }

    /** Most abundant single-item variant matching {@code in} across {@code chests} (matches load()'s single-slot stacking rule). */
    private static Map.Entry<Item, Integer> bestHeld(ServerLevel sl, Set<BlockPos> chests, SmeltRecipe.In in) {
        Map<Item, Integer> byItem = new LinkedHashMap<>();
        for (BlockPos c : chests) {
            IItemHandler h = Links.handler(sl, c);
            if (h == null) continue;
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack st = h.getStackInSlot(i);
                if (in.matches(st)) byItem.merge(st.getItem(), st.getCount(), Integer::sum);
            }
        }
        Map.Entry<Item, Integer> best = null;
        for (var e : byItem.entrySet()) if (best == null || e.getValue() > best.getValue()) best = e;
        return best;
    }

    private static int held(ServerLevel sl, Set<BlockPos> chests, SmeltRecipe.In in) {
        var best = bestHeld(sl, chests, in);
        return best == null ? 0 : best.getValue();
    }

    /** Up to {@code want} of the input, one item type, into one empty furnace slot. */
    private static void load(ServerLevel sl, Set<BlockPos> chests, SmeltRecipe.In in, SmelterBlockEntity f, int slot, int want) {
        want = Math.min(want, 64);
        Item pick = f.items.getStackInSlot(slot).isEmpty() ? null : f.items.getStackInSlot(slot).getItem();
        if (pick == null) {
            var best = bestHeld(sl, chests, in);
            if (best == null) return;
            pick = best.getKey();
        }
        for (BlockPos c : chests) {
            IItemHandler h = Links.handler(sl, c);
            if (h == null) continue;
            for (int i = 0; i < h.getSlots() && want > 0; i++) {
                ItemStack in_ = h.getStackInSlot(i), now = f.items.getStackInSlot(slot);
                if (!in.matches(in_) || !in_.is(pick) || !now.isEmpty() && !ItemStack.isSameItemSameComponents(now, in_)) continue;
                ItemStack got = h.extractItem(i, want, false);
                if (got.isEmpty()) continue;
                want -= got.getCount();
                if (now.isEmpty()) f.items.setStackInSlot(slot, got); else { now.grow(got.getCount()); f.items.setStackInSlot(slot, now); }
            }
        }
    }


    public static boolean letGo(IndustrialNpc n) {
        if (FabRole.of(n.role()) == null || n.level().getServer() == null) return false;
        ShopRegistry reg = ShopRegistry.get(n.level().getServer());
        CompoundTag old = reg.crews.get(n.getStringUUID());
        if (old == null || !old.getBoolean("gone")) return false;
        n.discard();
        reg.crews.remove(n.getStringUUID());
        reg.setDirty();
        return true;
    }

    public static boolean note(IndustrialNpc n) {
        if (FabRole.of(n.role()) == null || !n.isHired() || n.level().getServer() == null) return false;
        if (letGo(n)) return true;
        ShopRegistry reg = ShopRegistry.get(n.level().getServer());
        String key = n.getUUID().toString();
        CompoundTag old = reg.crews.get(key);
        CompoundTag t = entry(n);
        if (!t.equals(old)) { reg.crews.put(key, t); reg.setDirty(); }
        return false;
    }

    private static CompoundTag entry(IndustrialNpc n) {
        CompoundTag t = new CompoundTag();
        t.putUUID("own", n.owner());
        t.putString("role", n.role());
        t.putString("name", n.npcName());
        t.putIntArray("site", n.getPersistentData().getIntArray(SITE));
        t.putLong("pos", n.blockPosition().asLong());
        t.putLongArray("at", n.fab.keySet().stream().mapToLong(BlockPos::asLong).toArray());
        return t;
    }

    /** Dead, fired or left: off the roster. */
    public static void forget(IndustrialNpc n) {
        if (FabRole.of(n.role()) == null || n.level().getServer() == null) return;
        ShopRegistry reg = ShopRegistry.get(n.level().getServer());
        if (reg.crews.remove(n.getUUID().toString()) != null) reg.setDirty();
    }

    /** Where this owner's crews stand and work, for the Manager's shift. */
    public static List<BlockPos> anchors(MinecraftServer server, UUID owner) {
        List<BlockPos> out = new ArrayList<>();
        if (!on()) return out;
        for (CompoundTag t : ShopRegistry.get(server).crews.values()) {
            if (t.getBoolean("gone") || !t.hasUUID("own") || !(owner.equals(t.getUUID("own")) || net.indcomplex.business.Business.canUse(owner, t.getUUID("own")))) continue;
            for (long at : t.getLongArray("at")) out.add(BlockPos.of(at));
            out.add(BlockPos.of(t.getLong("pos")));
        }
        return out;
    }

    private static void walk(IndustrialNpc n, ServerLevel sl, ProductionMachineBlockEntity pm, int[] s) {
        var range = n.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE);
        if (range != null && range.getBaseValue() < 96) range.setBaseValue(96);
        BlockPos to = n.standNear(pm.getBlockPos());
        BlockPos front = Multiblock.cell(pm.getBlockPos(), pm.facing(), pm.machineType().w / 2, 0, -1);
        if (ChunkGate.has(sl, front)) {
            var f0 = sl.getBlockState(front);
            var f1 = sl.getBlockState(front.above());
            var fBelow = sl.getBlockState(front.below());
            if (f0.getCollisionShape(sl, front).isEmpty() && f0.getFluidState().isEmpty()
                    && f1.getCollisionShape(sl, front.above()).isEmpty() && f1.getFluidState().isEmpty()
                    && !fBelow.getCollisionShape(sl, front.below()).isEmpty()) {
                to = front;
            }
        }
        if (n.distanceToSqr(to.getX() + 0.5, to.getY(), to.getZ() + 0.5) <= 4) { if (pm.running()) n.swing(InteractionHand.MAIN_HAND); return; }
        var path = n.getNavigation().createPath(to, 0);
        boolean canWalk = path != null && path.canReach() && n.stillSecs() < 4;
        if (canWalk && n.getNavigation().moveTo(path, 1.1)) return;
        if (s.length == 4 && to.getX() >= s[0] && to.getX() <= s[2] && to.getZ() >= s[1] && to.getZ() <= s[3] && ChunkGate.has(sl, to)) {
            var box = n.getBoundingBox().move(to.getX() + 0.5 - n.getX(), to.getY() - n.getY(), to.getZ() + 0.5 - n.getZ());
            if (sl.noCollision(n, box.deflate(0.05))) {
                n.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
                n.getNavigation().stop();
            }
        }
    }

    /** Fired, unpaid, paused or switched off: every task goes back and every machine gets its own part again. */
    public static void gone(IndustrialNpc n) {
        CompoundTag saved = n.getPersistentData().getCompound(JOBS);
        for (String key : saved.getAllKeys()) {   // a task saved for a machine that has not been loaded since goes back too
            BlockPos at = BlockPos.of(Long.parseLong(key));
            if (n.fab.containsKey(at)) continue;
            WorkerJob w = new WorkerJob(n, at, null);
            w.load(saved.getCompound(key));
            w.gone();
        }
        for (WorkerJob w : n.fab.values()) w.gone();
        n.fab.clear();
        n.fabSeen = n.fabFar = false;
        if (!n.level().isClientSide) n.getPersistentData().remove(JOBS);
    }

    private static String why(IndustrialNpc n) {
        FabRole role = FabRole.of(n.role());
        int[] s = n.getPersistentData().getIntArray(SITE);
        if (role == null || s.length != 4 || !(n.level() instanceof ServerLevel sl)) return "nothing to do here yet";
        String taken = "", crew = "", usable = "";
        boolean far = false;
        OrderManager om = OrderManager.get(sl.getServer());
        List<IndustrialNpc> others = Triggers.hired(sl.getServer());
        List<AutomatonEntity> robots = Triggers.robotsNow(sl.getServer(), n.owner()).stream()
                .filter(a -> a.mode() == AutomatonEntity.Mode.TEND && om.worksOnOrders(a.getUUID())).toList();
        for (ShopRegistry.Rec r : ShopRegistry.get(sl.getServer()).recs.values()) {
            BlockPos at = r.pos;
            if (!"minecraft:overworld".equals(r.dim) || at.getX() < s[0] || at.getZ() < s[1] || at.getX() > s[2] || at.getZ() > s[3]) continue;
            if (!ChunkGate.has(sl, at)) { far = true; continue; }
            if (!(sl.getBlockEntity(at) instanceof ProductionMachineBlockEntity pm) || takes(role, pm) == null) continue;
            String name = pm.machineType().display;
            boolean own = ownMachine(role, pm);
            if (others.stream().anyMatch(o -> at.equals(o.machinePos()))) taken = "a machinist already runs the " + name + ". Let the machinist go, or let this worker go";
            else if (robots.stream().anyMatch(a -> own ? a.machines.contains(at) : a.machines.contains(at) || a.covers(at))) taken = "a robot already runs the " + name + ". Give the robot other work, or let this worker go";
            else if (others.stream().anyMatch(o -> o != n && o.fab.containsKey(at))) crew = "another worker already runs the " + name + ". One of the two is enough";
            else usable = !om.usable(n.owner(), r) ? "the " + name + " belongs to somebody else. Buy one for this place" : "about to start at the " + name;
        }
        if (!usable.isEmpty()) return usable;
        if (!taken.isEmpty()) return taken;
        if (!crew.isEmpty()) return crew;
        return far ? "part of the building is too far away from everybody to work. Go there and it goes on" : "there is no machine for this job here yet. Get one on the Machines tab";
    }

    public static String brief(IndustrialNpc n) {
        if (!on() || n.isPaused()) return n.isPaused() ? "Paused" : "";
        if (plantOf(n) == FabRole.Plant.INGOT) return "";
        if (FabRole.porter(n.role())) return n.order.brief();
        if (n.fab.isEmpty()) { String w = why(n); int cut = w.indexOf(". "); return "Waits: " + (cut < 0 ? w : w.substring(0, cut)); }
        if (n.order.walk() != null || !n.getMainHandItem().isEmpty()) return n.order.brief();
        String line = "", late = "";
        for (WorkerJob w : n.fab.values()) {
            if (w.brief().isEmpty() && !w.status().isEmpty()) return "";
            if (w.brief().startsWith("Waits for") || w.brief().startsWith("No open")) late = w.brief();
            else if (line.isEmpty()) line = w.brief();
        }
        String silicon = n.getPersistentData().getString(SILICON);
        return !silicon.isEmpty() ? "Needs metallurgical silicon: " + silicon : line.isEmpty() ? late : line;
    }

    public static String status(IndustrialNpc n) {
        if (!on()) return "Stopped: switched off on this server";
        if (n.isPaused()) return "Paused";
        if (plantOf(n) == FabRole.Plant.INGOT) return ingot.apply(n);   // 040 parity2
        if (FabRole.porter(n.role())) return n.order.status().isEmpty() ? "No open order needs anything carried" : n.order.status();
        if (n.fab.isEmpty()) return "Waiting: " + why(n);
        String idle = "";
        for (WorkerJob w : n.fab.values()) if (w.status().startsWith("Making")) return w.status();
        if (n.order.walk() != null || !n.getMainHandItem().isEmpty()) return n.order.status();
        String silicon = n.getPersistentData().getString(SILICON);
        if (!silicon.isEmpty()) return "Waiting: metallurgical silicon is missing, " + silicon;
        for (WorkerJob w : n.fab.values()) {
            if (w.status().startsWith("Waiting")) return w.status();
            if (!w.status().isEmpty()) idle = w.status();
        }
        return idle.isEmpty() ? "Waiting: no open " + plantOf(n).word + " order" : idle;
    }
}
