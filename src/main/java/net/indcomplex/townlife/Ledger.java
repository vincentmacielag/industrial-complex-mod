/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.townlife;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;

/** The Black Ledger: fronts, secret doors, transfer pads, lockers, hideouts, jobs, rep. */
public final class Ledger {
    private Ledger() {}
    public static DeferredBlock<LedgerDoorBlock> DOOR;
    public static DeferredBlock<PadBlock> PAD;
    public static DeferredBlock<LockerBlock> LOCKER;
    public static DeferredItem<Item> PACKAGE;
    public static final Set<String> ROLES = Set.of("clerk", "fixer", "fence", "launderer", "dealer", "smuggler", "enforcer", "lookout", "thug");
    public static boolean isLedgerRole(String r) { return ROLES.contains(r); }

    record Hop(long at, UUID who, int loc) {}
    static final List<Hop> hops = new ArrayList<>();
    static final Set<UUID> onPad = new HashSet<>();
    static final Map<UUID, Long> padCool = new HashMap<>();
    static final ArrayDeque<Runnable> siteTasks = new ArrayDeque<>();

    public static void init(IEventBus modBus) {
        BlockBehaviour.Properties pr = BlockBehaviour.Properties.of().strength(3f, 12f).sound(SoundType.WOOD).noOcclusion();
        DOOR = Reg.BLOCKS.register("ledger_door", () -> new LedgerDoorBlock(pr));
        Reg.item("ledger_door", p -> new BlockItem(DOOR.get(), p), Reg.Tab.ECONOMY);
        PAD = Reg.BLOCKS.register("transfer_pad", () -> new PadBlock(BlockBehaviour.Properties.of().strength(4f, 20f).sound(SoundType.METAL)));
        Reg.item("transfer_pad", p -> new BlockItem(PAD.get(), p), Reg.Tab.ECONOMY);
        LOCKER = Reg.BLOCKS.register("ledger_locker", () -> new LockerBlock(BlockBehaviour.Properties.of().strength(4f, 20f).noOcclusion().sound(SoundType.METAL)));
        Reg.item("ledger_locker", p -> new BlockItem(LOCKER.get(), p), Reg.Tab.ECONOMY);
        PACKAGE = Reg.item("sealed_package", p -> new Item(p.stacksTo(1)), Reg.Tab.ECONOMY);

        Companies.register("ledger_arms", "Back-room Dealer", Companies.Kind.TRADER, "salvage_dealer", "pistols, SMGs, shotguns, bolt cutters, breaching charges, vests");
        Companies.register("ledger_elite", "Made-man Dealer", Companies.Kind.TRADER, "salvage_dealer", "rifles, rockets, grenades, thermal drills (made members only)");
        Shops.IN_PERSON_ONLY.add("ledger_arms"); Shops.IN_PERSON_ONLY.add("ledger_elite");
        Shops.SELLERS.put("ledger_arms", (id, day) -> id.matches(".*(pistol|smg|shotgun|bolt_cutters|lockpick|breaching_charge|vest|ammo|shells).*") ? 1.35 : 0);
        Shops.SELLERS.put("ledger_elite", (id, day) -> id.matches(".*(rifle|carbine|rpg|rocket|grenade|thermal_drill|rail).*") ? 1.6 : 0);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { hops.clear(); onPad.clear(); padCool.clear(); siteTasks.clear(); });
        Hooks.settlementBuilt.add((lv, center, nation, kind, radius) -> {
            if (kind.equals("capital")) {
                queueFront(lv, center, nation, kind);
            } else if (kind.equals("town") || kind.equals("port")) {
                String key = "ledger_mini_" + (center.getX() >> 4) + "_" + (center.getZ() >> 4);
                TownData td = TownData.get(lv);
                if (!td.flag(key)) { td.setFlag(key); siteTasks.add(new HideoutTask(lv, center, nation, 120, 320, 0)); }
            }
        });
    }

    // ------------------------------------------------------------------ blocks
    public static final class LedgerDoorBlock extends Block {
        public static final MapCodec<LedgerDoorBlock> CODEC = simpleCodec(LedgerDoorBlock::new);
        public static final BooleanProperty OPEN = BlockStateProperties_OPEN();
        static BooleanProperty BlockStateProperties_OPEN() { return net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN; }
        public LedgerDoorBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(OPEN, false)); }
        @Override protected MapCodec<? extends Block> codec() { return CODEC; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(OPEN); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return s.getValue(OPEN) ? Shapes.empty() : Shapes.block(); }
        @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return s.getValue(OPEN) ? Shapes.empty() : Shapes.block(); }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level lv, BlockPos pos, Player pl, BlockHitResult hit) {
            if (lv.isClientSide) return InteractionResult.SUCCESS;
            ServerPlayer sp = (ServerPlayer) pl;
            if (s.getValue(OPEN)) return InteractionResult.PASS;
            if (!NetworkData.get(sp.server).member(sp.getUUID()) && !sp.isCreative()) { sp.displayClientMessage(Component.literal("Just a bookshelf."), true); return InteractionResult.SUCCESS; }
            setOpen(lv, pos, true);
            lv.playSound(null, pos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.7f, 1.4f);
            return InteractionResult.SUCCESS;
        }
        static void setOpen(Level lv, BlockPos pos, boolean open) {
            for (int dy = -1; dy <= 1; dy++) {
                BlockPos q = pos.above(dy);
                BlockState st = lv.getBlockState(q);
                if (st.getBlock() instanceof LedgerDoorBlock && st.getValue(OPEN) != open) {
                    lv.setBlock(q, st.setValue(OPEN, open), 3);
                    if (open) lv.scheduleTick(q, st.getBlock(), 60);
                }
            }
        }
        @Override protected void tick(BlockState s, net.minecraft.server.level.ServerLevel lv, BlockPos pos, net.minecraft.util.RandomSource r) {
            if (!s.getValue(OPEN)) return;
            if (!lv.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(0.3)).isEmpty()) { lv.scheduleTick(pos, this, 20); return; }
            s = lv.getBlockState(pos);
            lv.setBlock(pos, s.setValue(OPEN, false), 3);
        }
    }

    public static final class PadBlock extends Block {
        public static final MapCodec<PadBlock> CODEC = simpleCodec(PadBlock::new);
        public PadBlock(Properties p) { super(p); }
        @Override protected MapCodec<? extends Block> codec() { return CODEC; }
    }

    public static final class LockerBlock extends HorizontalDirectionalBlock {
        public static final MapCodec<LockerBlock> CODEC = simpleCodec(LockerBlock::new);
        public LockerBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH)); }
        @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level lv, BlockPos pos, Player pl, BlockHitResult hit) {
            if (lv.isClientSide) return InteractionResult.SUCCESS;
            ServerPlayer sp = (ServerPlayer) pl;
            NetworkData nd = NetworkData.get(sp.server);
            if (!nd.member(sp.getUUID())) { sp.displayClientMessage(Component.literal("Locked. Members only."), true); return InteractionResult.SUCCESS; }
            NetworkData.Loc here = nd.at(pos, 60);
            int hid = here == null ? 0 : here.id();
            int last = nd.lastLocker.getOrDefault(sp.getUUID(), 0);
            if (last != 0 && hid != last) {
                if (!Hooks.charge.charge(sp, 25, "ledger locker transfer")) { sp.displayClientMessage(Component.literal("The locker moved your stash here for $25. You can't cover it."), true); return InteractionResult.SUCCESS; }
                sp.displayClientMessage(Component.literal("Stash moved to this location: $25."), true);
            }
            nd.lastLocker.put(sp.getUUID(), hid); nd.setDirty();
            sp.openMenu(new SimpleMenuProvider((id, inv, p2) -> ChestMenu.threeRows(id, inv, nd.container(sp.getUUID())), Component.literal("Ledger locker")));
            return InteractionResult.SUCCESS;
        }
    }

    // ------------------------------------------------------------------ building
    public static void queueFront(ServerLevel lv, BlockPos center, String nation, String kind) {
        TownData td = TownData.get(lv);
        String key = "ledger_front_" + (center.getX() >> 4) + "_" + (center.getZ() >> 4);
        if (td.flag(key)) return;
        td.setFlag(key);
        TownLife.delayed.add(new TownLife.Delayed(TownLife.tick + 120, () -> siteTasks.add(new FrontTask(lv, center, nation)), Unfinished.site("front", center, nation)));
        int n = 2 + new Random(center.asLong()).nextInt(2);
        boolean spawn = kind.equals("spawn");
        for (int i = 0; i < n; i++) { int idx = i; siteTasks.add(new HideoutTask(lv, center, nation, spawn ? 400 : 250, spawn ? 900 : 700, idx)); }
    }

    /** Finds a spot next to the city for the front building by walking the district's reserved claims: tries a ring around the center. */
    static final class FrontTask implements Runnable {
        final ServerLevel lv; final BlockPos c; final String nation; int tries = 0;
        BlockPos pend; int waits = 0;
        FrontTask(ServerLevel lv, BlockPos c, String nation) { this.lv = lv; this.c = c; this.nation = nation; }
        public void run() {
            if (pend == null) {
                // try a ring of lots around the centre; the front is oriented to face the centre
                for (int k = 0; k < 6 && pend == null && tries < 120; k++) {
                    Random r = new Random(c.asLong() * 3 + tries * 7919L);
                    // ring 0 (tries 0-39) is the original 82-112 blocks out; then 40 and 80 blocks further, because a capital's own
                    // districts, air base and water can fill the inner ring (Ostrand found no lot in a test world)
                    double ang = r.nextDouble() * Math.PI * 2; int dist = (nation == null ? 66 : 82) + (tries / 40) * 40 + r.nextInt(30);
                    int x = c.getX() + (int) (Math.cos(ang) * dist), z = c.getZ() + (int) (Math.sin(ang) * dist);
                    tries++;
                    BoundingBox box = frontBox(lv, new BlockPos(x, 0, z), c);
                    if (quickSite(lv, box.minX(), box.minZ(), box.maxX(), box.maxZ(), 3)) { pend = new BlockPos(x, 0, z); waits = 0; }
                }
                if (pend == null) { requeue(); return; }
            }
            BoundingBox box = frontBox(lv, pend, c);
            if (!net.indcomplex.core.ChunkGate.ready(lv, box.minX(), box.minZ(), box.maxX(), box.maxZ()) && ++waits < 400) { siteTasks.add(this); return; }
            BlockPos at = pend; pend = null;
            if (waits < 400 && buildFrontAt(lv, at, nation, c)) return;
            requeue();
        }
        void requeue() { if (tries < 120) siteTasks.add(this); else net.indcomplex.IndComplex.LOG.warn("ledger front: no site found near {}", c); }
    }
    static final class HideoutTask implements Runnable {
        final ServerLevel lv; final BlockPos c; final String nation; final int min, max, idx; int tries = 0;
        int px, pz, waits = -1;
        HideoutTask(ServerLevel lv, BlockPos c, String nation, int min, int max, int idx) { this.lv = lv; this.c = c; this.nation = nation; this.min = min; this.max = max; this.idx = idx; }
        public void run() {
            if (waits < 0) {
                for (int k = 0; k < 8 && waits < 0 && tries < 40; k++) {
                    Random r = new Random(c.asLong() * 7 + idx * 131 + tries);
                    double ang = r.nextDouble() * Math.PI * 2; int dist = min + r.nextInt(max - min);
                    int x = c.getX() + (int) (Math.cos(ang) * dist), z = c.getZ() + (int) (Math.sin(ang) * dist);
                    tries++;
                    if (quickSite(lv, x - 16, z - 16, x + 16, z + 16, 3)) { px = x; pz = z; waits = 0; }
                }
                if (waits < 0) { if (tries < 40) siteTasks.add(this); return; }
            }
            if (!net.indcomplex.core.ChunkGate.ready(lv, px - 16, pz - 16, px + 16, pz + 16) && ++waits < 400) { siteTasks.add(this); return; }
            boolean ok = waits < 400 && buildHideoutAt(lv, px, pz, nation);
            waits = -1;
            if (ok) return;
            if (tries < 40) siteTasks.add(this);
        }
    }

    static boolean quickSite(ServerLevel lv, int x1, int z1, int x2, int z2, int maxSlope) {
        BoundingBox box = new BoundingBox(x1, -64, z1, x2, 320, z2);
        if (Hooks.reserved(box) || net.indcomplex.core.Planned.taken(lv, box) || TownData.get(lv).overlaps(box)) return false;
        var cs = lv.getChunkSource();
        int sea = net.indcomplex.core.ChunkGate.sea(lv), lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int a = 0; a < 3; a++) for (int b = 0; b < 3; b++) {
            int x = x1 + (x2 - x1) * a / 2, z = z1 + (z2 - z1) * b / 2, g;
            if (cs.getChunkNow(x >> 4, z >> 4) != null) {
                g = Builder.ground(lv, x, z);
                if (g == Integer.MIN_VALUE) return false;
            } else {
                int h = cs.getGenerator().getBaseHeight(x, z, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, lv, cs.randomState());
                if (h < sea) return false;                  // top block below the water line: sea, lake or river bed
                g = h - 1;
            }
            lo = Math.min(lo, g); hi = Math.max(hi, g);
            if (hi - lo > maxSlope + 2) return false;       // noise heights are close to, not exactly, the real ground
        }
        return true;
    }
    /** The front's footprint + yard for a spot, facing the centre (same box buildFrontAt checks). */
    static BoundingBox frontBox(ServerLevel lv, BlockPos at, BlockPos center) {
        int dx = at.getX() - center.getX(), dz = at.getZ() - center.getZ();
        int rot = Math.abs(dz) >= Math.abs(dx) ? (dz > 0 ? 0 : 2) : (dx < 0 ? 1 : 3);
        Plot probe = new Plot(lv, at.getX(), 0, at.getZ(), rot, 1);
        int[] a = {probe.wx(-2, -4), probe.wz(-2, -4)}, b = {probe.wx(18, 23), probe.wz(18, 23)};
        return new BoundingBox(Math.min(a[0], b[0]), -64, Math.min(a[1], b[1]), Math.max(a[0], b[0]), 320, Math.max(a[1], b[1]));
    }

    public static void buildFront(ServerLevel lv, BlockPos at, String nation, String name, boolean unused) {
        Style.init();
        Style.Set set = Style.forNation(nation, District.biomeStyle(lv, at));
        Builder.Site s = Builder.checkRect(lv, at.getX() - 4, at.getZ() - 6, at.getX() + 22, at.getZ() + 26, 8);
        int by = s != null ? s.baseY() : lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ()) - 1;
        placeFront(lv, at.getX(), at.getZ(), by, 0, set, nation, 0);
    }
    static boolean buildFrontAt(ServerLevel lv, BlockPos at, String nation, BlockPos center) {
        Style.init();
        Style.Set set = Style.forNation(nation, District.biomeStyle(lv, at));
        // face the centre: pick the rotation whose "+z" points away from it
        int dx = at.getX() - center.getX(), dz = at.getZ() - center.getZ();
        int rot = Math.abs(dz) >= Math.abs(dx) ? (dz > 0 ? 0 : 2) : (dx < 0 ? 1 : 3);
        // footprint 17 wide x 19 deep + yard
        Plot probe = new Plot(lv, at.getX(), 0, at.getZ(), rot, 1);
        int[] a = {probe.wx(-2, -4), probe.wz(-2, -4)}, b = {probe.wx(18, 23), probe.wz(18, 23)};
        BoundingBox box = new BoundingBox(Math.min(a[0], b[0]), -64, Math.min(a[1], b[1]), Math.max(a[0], b[0]), 320, Math.max(a[1], b[1]));
        if (Hooks.reserved(box) || net.indcomplex.core.Planned.taken(lv, box) || TownData.get(lv).overlaps(box)) return false;
        Builder.Site s = Builder.checkRect(lv, box.minX(), box.minZ(), box.maxX(), box.maxZ(), 3);
        if (s == null) return false;
        TownData.get(lv).addBox(box);
        placeFront(lv, at.getX(), at.getZ(), s.baseY(), rot, set, nation, 0);
        Plot dummy = null;
        return true;
    }

    static final String[] FRONT_NAMES = {"Pawn Shop", "Laundromat", "Auto Garage", "Nightclub"};
    static void placeFront(ServerLevel lv, int ox, int oz, int baseY, int rot, Style.Set set, String nation, int typeHint) {
        net.minecraft.nbt.CompoundTag spec = new net.minecraft.nbt.CompoundTag();
        spec.putString("t", "front"); spec.putInt("ox", ox); spec.putInt("oz", oz); spec.putInt("by", baseY); spec.putInt("rot", rot);
        if (nation != null) spec.putString("nation", nation);
        Plot p = frontPlot(lv, spec);
        Builder.submit(lv, p, boxFor(p, -2, -4, 18, 23), spec);
    }
    static Plot frontPlot(ServerLevel lv, net.minecraft.nbt.CompoundTag s) {
        Style.init();
        int ox = s.getInt("ox"), oz = s.getInt("oz");
        String nation = Unfinished.nation(s);
        Style.Set set = Style.forNation(nation, District.biomeStyle(lv, new BlockPos(ox, 0, oz)));
        Plot p = new Plot(lv, ox, s.getInt("by"), oz, s.getInt("rot"), ox * 31L + oz);
        int type = Math.floorMod(p.h(1, 1), 4);
        String nm = nation == null ? "Spawn Town" : cap(nation);
        String locName = nm + " " + FRONT_NAMES[type];
        LedgerSites.front(p, set, type, nm);
        BlockPos pad = p.wp(11, 0, 15);
        p.then(() -> {
            NetworkData nd = NetworkData.get(lv.getServer());
            for (NetworkData.Loc l : nd.locs) if (l.pad().equals(pad)) return;
            String uniq = locName; int k = 1;
            for (boolean clash = true; clash; ) { clash = false; for (NetworkData.Loc l : nd.locs) if (l.name().equals(uniq)) { clash = true; uniq = locName + " " + (++k); break; } }
            nd.add(uniq, "front", nation, pad);
        });
        return p;
    }
    static BoundingBox boxFor(Plot p, int x1, int z1, int x2, int z2) {
        int ax = p.wx(x1, z1), az = p.wz(x1, z1), bx = p.wx(x2, z2), bz = p.wz(x2, z2);
        return new BoundingBox(Math.min(ax, bx), -64, Math.min(az, bz), Math.max(ax, bx), 320, Math.max(az, bz));
    }
    static String cap(String s) { StringBuilder b = new StringBuilder(); for (String w : s.split("_")) b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' '); return b.toString().trim(); }

    public static void buildHideout(ServerLevel lv, BlockPos at, String nation) {
        Builder.Site s = Builder.checkRect(lv, at.getX() - 14, at.getZ() - 14, at.getX() + 14, at.getZ() + 14, 12);
        int by = s != null ? s.baseY() : lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ()) - 1;
        placeHideout(lv, at.getX(), at.getZ(), by, nation);
    }
    static boolean buildHideoutAt(ServerLevel lv, int cx, int cz, String nation) {
        BoundingBox box = new BoundingBox(cx - 16, -64, cz - 16, cx + 16, 320, cz + 16);
        if (Hooks.reserved(box) || net.indcomplex.core.Planned.taken(lv, box) || TownData.get(lv).overlaps(box) || net.indcomplex.underworld.KeepOut.near(lv, box)) return false;
        Builder.Site s = Builder.checkRect(lv, cx - 15, cz - 15, cx + 15, cz + 15, 3);
        if (s == null) return false;
        TownData.get(lv).addBox(box);
        placeHideout(lv, cx, cz, s.baseY(), nation);
        return true;
    }
    static void placeHideout(ServerLevel lv, int cx, int cz, int baseY, String nation) {
        int n = NetworkData.get(lv.getServer()).nextId();
        net.minecraft.nbt.CompoundTag spec = new net.minecraft.nbt.CompoundTag();
        spec.putString("t", "hideout"); spec.putInt("cx", cx); spec.putInt("cz", cz); spec.putInt("by", baseY);
        spec.putString("name", "Hideout " + (nation == null ? "Spawn" : cap(nation)) + " " + n);
        if (nation != null) spec.putString("nation", nation);
        Builder.submit(lv, hideoutPlot(lv, spec), new BoundingBox(cx - 16, -64, cz - 16, cx + 16, 320, cz + 16), spec);
    }
    /** The hideout at this pad drawn again, not built (underworld/KeepOut). The pad is at local 13, 0, 13 of a plot that starts 14 before the centre. */
    public static Plot hideoutDrawing(ServerLevel lv, NetworkData.Loc l) {
        BlockPos pad = l.pad();
        Plot p = new Plot(lv, pad.getX() - 13, pad.getY(), pad.getZ() - 13, 0, (pad.getX() + 1) * 7L + pad.getZ() + 1);
        LedgerSites.hideout(p);
        return p;
    }
    static Plot hideoutPlot(ServerLevel lv, net.minecraft.nbt.CompoundTag s) {
        int cx = s.getInt("cx"), cz = s.getInt("cz");
        String nation = Unfinished.nation(s), name = s.getString("name");
        Plot p = new Plot(lv, cx - 14, s.getInt("by"), cz - 14, 0, cx * 7L + cz);
        LedgerSites.hideout(p);
        BlockPos pad = p.wp(13, 0, 13);
        p.then(() -> {
            NetworkData nd = NetworkData.get(lv.getServer());
            for (NetworkData.Loc l : nd.locs) if (l.pad().equals(pad)) return;
            nd.add(name, "hideout", nation, pad);
        });
        return p;
    }

    static void snapshot(net.minecraft.nbt.ListTag out) {
        for (Runnable r : siteTasks) {
            if (r instanceof FrontTask f) out.add(Unfinished.site("front", f.c, f.nation));
            else if (r instanceof HideoutTask h) {
                net.minecraft.nbt.CompoundTag t = Unfinished.site("hideout", h.c, h.nation);
                t.putInt("min", h.min); t.putInt("max", h.max); t.putInt("idx", h.idx);
                out.add(t);
            }
        }
    }
    static void resume(ServerLevel lv, net.minecraft.nbt.CompoundTag t) {
        BlockPos c = BlockPos.of(t.getLong("c"));
        if (t.getString("t").equals("front")) siteTasks.add(new FrontTask(lv, c, Unfinished.nation(t)));
        else siteTasks.add(new HideoutTask(lv, c, Unfinished.nation(t), t.getInt("min"), t.getInt("max"), t.getInt("idx")));
    }

    // ------------------------------------------------------------------ ticking
    public static void tick(MinecraftServer s, long tick) {
        if (tick % 5 == 0 && !siteTasks.isEmpty() && !Builder.busy()) { try { siteTasks.poll().run(); } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("ledger site task failed", e); } }
        for (int i = 0; i < hops.size(); i++) if (hops.get(i).at <= tick) { Hop h = hops.remove(i--); doHop(s, h); }
        if (tick % 10 != 3) return;
        NetworkData nd = NetworkData.get(s);
        if (nd.locs.isEmpty()) return;
        if (tick % 200 == 3) dropGone(s.overworld(), nd);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            BlockState below = p.level().getBlockState(p.blockPosition().below());
            boolean on = below.is(PAD.get());
            if (!on) { onPad.remove(p.getUUID()); continue; }
            if (!onPad.add(p.getUUID())) continue;
            if (padCool.getOrDefault(p.getUUID(), 0L) > tick) continue;
            NetworkData.Loc here = nd.at(p.blockPosition().below(), 6);
            if (here == null) continue;
            if (!nd.member(p.getUUID())) { p.displayClientMessage(Component.literal("The pad hums. You have no business here."), true); continue; }
            nd.learn(p.getUUID(), here.id());
            openTransfer(p, here, nd);
        }
    }

    /** A hideout whose building is gone (levelled, blown away) comes off the list, so nobody is sent or driven to an empty place.
     *  Only looked at where the ground is loaded. The pad alone is not enough to judge by: it has to be the fence too. */
    private static void dropGone(ServerLevel lv, NetworkData nd) {
        for (NetworkData.Loc l : new ArrayList<>(nd.locs)) {
            if (!l.kind().equals("hideout")) continue;
            BlockPos at = l.pad();
            boolean loaded = true;
            for (int cx = (at.getX() - 16) >> 4; cx <= (at.getX() + 16) >> 4; cx++)
                for (int cz = (at.getZ() - 16) >> 4; cz <= (at.getZ() + 16) >> 4; cz++) loaded &= net.indcomplex.core.ChunkGate.hasChunk(lv, cx, cz);
            if (!loaded || lv.getBlockState(at).is(PAD.get())) continue;
            int bars = 0;   // the yard fence has about ninety
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-16, -2, -16), at.offset(16, 6, 16)))
                if (lv.hasChunk(p.getX() >> 4, p.getZ() >> 4) && lv.getBlockState(p).is(net.minecraft.world.level.block.Blocks.IRON_BARS)) bars++;
            if (bars >= 20) continue;
            nd.remove(l);
            net.indcomplex.IndComplex.LOG.info("ledger: {} at {} {} {} is gone, taken off the list", l.name(), at.getX(), at.getY(), at.getZ());
        }
    }

    static int fee(NetworkData nd, ServerPlayer p, NetworkData.Loc from, NetworkData.Loc to) {
        double dist = Math.sqrt(from.pad().distSqr(to.pad()));
        double f = 200 + dist / 20.0;
        int rep = nd.rep(p.getUUID());
        if (rep >= 70) f *= 0.6; else if (rep >= 30) f *= 0.8;
        return (int) Math.round(f);
    }
    static void openTransfer(ServerPlayer p, NetworkData.Loc here, NetworkData nd) {
        Talk.Page pg = new Talk.Page("The van idles in the bay. Driver: \"Where to? The ride's $200 plus a bit for distance. Cheaper the better they know you.\"");
        pg.kind = 1;
        int rep = nd.rep(p.getUUID()); boolean any = false;
        for (int id : nd.known(p.getUUID())) {
            NetworkData.Loc to = nd.loc(id);
            if (to == null || to.id() == here.id()) continue;
            if (to.kind().equals("hideout") && rep < 30) continue;
            int f = fee(nd, p, here, to);
            pg.add(to.name() + " - $" + f + " (" + (int) Math.sqrt(here.pad().distSqr(to.pad())) + " m)", pl -> travel(pl, here, to, f, nd));
            any = true;
        }
        if (!any) pg = new Talk.Page("\"Nowhere I can take you yet. Visit another front, or buy a tip from an informant.\"");
        pg.add("Never mind", Talk::close);
        Talk.open(p, -1, "Van driver", "Transfer", pg);
    }
    static void travel(ServerPlayer p, NetworkData.Loc from, NetworkData.Loc to, int fee, NetworkData nd) {
        if (!Hooks.charge.charge(p, fee, "ledger transfer")) { p.displayClientMessage(Component.literal("You can't cover the $" + fee + " fare."), true); return; }
        Talk.close(p);
        TownNet.send(p, new TownNet.FadePayload(80, "riding in the back of the van..."));
        hops.add(new Hop(TownLife.tick + 38, p.getUUID(), to.id()));
        padCool.put(p.getUUID(), TownLife.tick + 120);
    }
    static void doHop(MinecraftServer s, Hop h) {
        ServerPlayer p = s.getPlayerList().getPlayer(h.who);
        NetworkData nd = NetworkData.get(s);
        NetworkData.Loc to = nd.loc(h.loc);
        if (p == null || to == null) return;
        ServerLevel lv = s.overworld();
        lv.getChunk(to.pad().getX() >> 4, to.pad().getZ() >> 4);
        p.teleportTo(lv, to.pad().getX() + 0.5, to.pad().getY() + 1, to.pad().getZ() + 0.5, p.getYRot(), 0);
        nd.learn(p.getUUID(), to.id());
        onPad.add(p.getUUID());
        padCool.put(p.getUUID(), TownLife.tick + 100);
        p.displayClientMessage(Component.literal("Arrived: " + to.name()), true);
    }

    // ------------------------------------------------------------------ rumors
    public static List<Hooks.Rumor> rumors(ServerLevel lv, BlockPos near, ServerPlayer pl) {
        List<Hooks.Rumor> out = new ArrayList<>();
        NetworkData nd = NetworkData.get(lv.getServer());
        out.add(new Hooks.Rumor("The Black Ledger is hiring. Ask at a pawn shop, laundromat, garage or nightclub. Bring five hundred.", null, 0));
        for (NetworkData.Loc l : nd.locs) {
            if (pl != null && nd.known(pl.getUUID()).contains(l.id())) continue;
            int d = (int) Math.sqrt(l.pad().distSqr(near));
            if (d > 1500) continue;
            if (l.kind().equals("hideout")) out.add(new Hooks.Rumor("There's a Ledger hideout out there: " + l.name() + ". Armed people. Members only.", l.pad(), Math.max(100, Math.min(2000, 200 + d / 2))));
            else out.add(new Hooks.Rumor("The " + l.name() + " is a Ledger front. Quiet people, back room, ask politely.", l.pad(), Math.max(100, Math.min(2000, 150 + d / 4))));
        }
        return out;
    }
    public static void learnNearest(ServerPlayer p, BlockPos target) {
        NetworkData nd = NetworkData.get(p.server);
        NetworkData.Loc l = nd.at(target, 8);
        if (l != null) nd.learn(p.getUUID(), l.id());
    }

    // ------------------------------------------------------------------ people
    public static void guardTick(TownNpc n, ServerLevel lv) {
        NetworkData nd = NetworkData.get(lv.getServer());
        ServerPlayer near = null; double bd = 15 * 15;
        for (ServerPlayer p : lv.players()) { double d = p.distanceToSqr(n); if (d < bd && !p.isCreative() && !p.isSpectator()) { bd = d; near = p; } }
        if (near == null) { n.warnTicks = 0; if (n.getTarget() != null && n.getTarget().distanceToSqr(n) > 30 * 30) n.setTarget(null); return; }
        boolean member = nd.member(near.getUUID());
        if (member && !n.provoked) { if (n.getTarget() == near) n.setTarget(null); return; }
        if (n.provoked) { n.setTarget(near); return; }
        n.warnTicks += 10;
        if (n.warnTicks - n.lastWarn >= 80 && n.warnTicks < 200) {
            n.lastWarn = n.warnTicks;
            near.sendSystemMessage(Component.literal("<" + n.npcName() + "> " + Lines.THUG_WARN.get(Math.min(2, n.warnTicks / 80))));
        }
        if (n.warnTicks >= 200) n.setTarget(near);
    }

    static boolean has(ServerPlayer p, Item it, int n) { int c = 0; for (ItemStack s : p.getInventory().items) if (s.is(it)) c += s.getCount(); return c >= n; }
    static void take(ServerPlayer p, Item it, int n) { for (ItemStack s : p.getInventory().items) { if (n <= 0) break; if (s.is(it)) { int k = Math.min(n, s.getCount()); s.shrink(k); n -= k; } } }

    public static void talk(ServerPlayer p, TownNpc n) {
        NetworkData nd = NetworkData.get(p.server);
        String role = n.role();
        int rep = nd.rep(p.getUUID());
        String title = Dialogue.roleTitle(role);
        Talk.Page pg;
        NetworkData.Loc here = nd.nearest(n.blockPosition());
        switch (role) {
            case "clerk" -> {
                if (rep < 10) {
                    pg = new Talk.Page("Help you? We buy, we sell, we don't ask. ...If you're looking for something less ordinary, it takes an introduction. Five hundred, and a name I can vouch for.");
                    pg.add("Pay $500 for an introduction", pl -> {
                        if (!Hooks.charge.charge(pl, 500, "ledger introduction")) { Talk.next(pl, new Talk.Page("Come back with the money.").add("OK", Talk::close)); return; }
                        nd.setRep(pl.getUUID(), 10);
                        if (here != null) nd.learn(pl.getUUID(), here.id());
                        Talk.next(pl, new Talk.Page("Welcome to the Ledger. The bookshelf wall at the back: touch the third shelf from the right. It'll open for you now. Pad's in the back, the driver goes where you pay.").add("Thanks", Talk::close));
                    });
                    pg.add("Just browsing", Talk::close);
                } else {
                    pg = new Talk.Page("Back again. The door knows you. " + (rep >= 70 ? "A made man doesn't need to ask." : "Rep's " + rep + ". Do jobs, it goes up."));
                    pg.add("Business?", pl -> Talk.next(pl, jobs(pl, n, nd, here)));
                    pg.add("Goodbye", Talk::close);
                }
            }
            case "fixer" -> pg = jobs(p, n, nd, here);
            case "fence" -> {
                boolean outFence = rep < 10 && !n.blockPosition().equals(BlockPos.ZERO) && here != null && here.kind().equals("front");
                if (outFence) { pg = new Talk.Page("Who let you back here? Out.").add("Leave", Talk::close); break; }
                pg = new Talk.Page("Stolen goods? Gold, bonds, plaques, whatever fell off a truck. Seventy cents on the dollar, no questions. Goods lifted from a crew are hotter: fifty cents. I don't haggle.");
                pg.add("Sell all my stolen loot", pl -> {
                    long total = 0, hot = 0; int cnt = 0;
                    for (ItemStack st : pl.getInventory().items) {
                        if (net.indcomplex.underworld.Hot.is(st)) {   // crew goods; their cash goes to the launderer
                            if (net.indcomplex.underworld.Hot.type(st).equals("cash")) continue;
                            hot += net.indcomplex.underworld.Hot.unit(st) * st.getCount(); cnt += st.getCount(); st.setCount(0); continue;
                        }
                        if (st.isEmpty() || !isLoot(st) || BuiltInRegistries.ITEM.getKey(st.getItem()).getPath().equals("cash_bundle")) continue;
                        total += stackValue(st); cnt += st.getCount(); st.setCount(0);
                    }
                    if (cnt == 0) { Talk.next(pl, new Talk.Page("Nothing I'd buy on you. (Cash goes to the launderer.)").add("OK", Talk::close)); return; }
                    long pay = (long) (total * 0.70) + (long) (hot * net.indcomplex.underworld.Fences.BASE);
                    Hooks.deposit.deposit(pl, pay, "fence sale");
                    Talk.next(pl, new Talk.Page(cnt + " items, $" + pay + " to your account. Pleasure.").add("Thanks", Talk::close));
                });
                pg.add("Goodbye", Talk::close);
            }
            case "launderer" -> pg = launder(p, nd);
            case "dealer" -> {
                pg = new Talk.Page(rep < 10 ? "Not your counter." : rep >= 70 ? "For you, the good shelf too." : "I've got the plain hardware. The good shelf is for made men.");
                if (rep >= 10) {
                    pg.add("Browse the back-room arms", pl -> { Talk.close(pl); Hooks.openMarket.open(pl, "ledger_arms", true); });
                    if (rep >= 70) pg.add("Show me the elite shelf", pl -> { Talk.close(pl); Hooks.openMarket.open(pl, "ledger_elite", true); });
                }
                pg.add("Goodbye", Talk::close);
            }
            case "smuggler" -> {
                pg = new Talk.Page(rep < 10 ? "I don't know you." : "I move things the legal way, only slower. I know a place or two off the roads. Three hundred and I'll mark one for you.");
                if (rep >= 10) pg.add("Buy a hideout location ($300)", pl -> {
                    List<NetworkData.Loc> unknown = new ArrayList<>();
                    for (NetworkData.Loc l : nd.locs) if (!nd.known(pl.getUUID()).contains(l.id())) unknown.add(l);
                    if (unknown.isEmpty()) { Talk.next(pl, new Talk.Page("You know them all.").add("OK", Talk::close)); return; }
                    if (!Hooks.charge.charge(pl, 300, "smuggler tip")) { Talk.next(pl, new Talk.Page("Not enough.").add("OK", Talk::close)); return; }
                    NetworkData.Loc l = unknown.get(pl.getRandom().nextInt(unknown.size()));
                    nd.learn(pl.getUUID(), l.id());
                    ItemStack note = Residents.TipNote.make(l.name(), l.pad().getX(), l.pad().getZ());
                    if (!pl.getInventory().add(note)) pl.drop(note, false);
                    Talk.next(pl, new Talk.Page(l.name() + " is yours now. Use its pad when you get there.").add("Thanks", Talk::close));
                });
                pg.add("Goodbye", Talk::close);
            }
            default -> {   // enforcer / lookout / thug: only talk when friendly
                if (rep >= 10) pg = new Talk.Page(role.equals("lookout") ? "Eyes open. Nothing coming. You're good." : "You're with us. Go on in.");
                else pg = new Talk.Page("Keep walking.");
                pg.add("OK", Talk::close);
            }
        }
        Talk.open(p, n.getId(), n.npcName(), title, pg);
    }

    static Talk.Page jobs(ServerPlayer p, TownNpc n, NetworkData nd, NetworkData.Loc here) {
        int rep = nd.rep(p.getUUID());
        Talk.Page pg = new Talk.Page("Rank: " + nd.rank(p.getUUID()) + " (rep " + rep + "). What do you need?");
        long[] job = nd.jobs.get(p.getUUID());
        if (job != null) {
            NetworkData.Loc dest = nd.loc((int) job[0]);
            if (dest != null && here != null && dest.id() == here.id()) {
                pg.add("Deliver the package", pl -> {
                    if (!has(pl, PACKAGE.get(), 1)) { nd.jobs.remove(pl.getUUID()); nd.addRep(pl.getUUID(), -3); Talk.next(pl, new Talk.Page("No package? Then you've cost us. Rep down.").add("Sorry", Talk::close)); return; }
                    if (pl.serverLevel().getGameTime() > job[1]) { take(pl, PACKAGE.get(), 1); nd.jobs.remove(pl.getUUID()); Talk.next(pl, new Talk.Page("Late. The buyer walked. No pay.").add("Sorry", Talk::close)); return; }
                    take(pl, PACKAGE.get(), 1); nd.jobs.remove(pl.getUUID()); nd.setDirty();
                    long pay = job[2]; Hooks.deposit.deposit(pl, pay, "ledger delivery"); nd.addRep(pl.getUUID(), 8);
                    Talk.next(pl, new Talk.Page("Right on time. $" + pay + " to your account, and the Ledger remembers.").add("Thanks", Talk::close));
                });
            } else if (dest != null) pg.add("(Job: package to " + dest.name() + ", " + Math.max(0, (job[1] - p.serverLevel().getGameTime()) / 1200) + " min left)", Talk::close);
        } else if (rep >= 10 && here != null) {
            pg.add("Take a smuggling run", pl -> {
                List<NetworkData.Loc> dests = new ArrayList<>();
                for (NetworkData.Loc l : nd.locs) if (l.id() != here.id() && l.kind().equals("front")) dests.add(l);
                if (dests.isEmpty()) { Talk.next(pl, new Talk.Page("No other front is set up yet. Nothing to run.").add("OK", Talk::close)); return; }
                NetworkData.Loc d = dests.get(0);
                for (NetworkData.Loc l : dests) if (l.pad().distSqr(here.pad()) < d.pad().distSqr(here.pad())) d = l;   // nearest other front
                double dist = Math.sqrt(here.pad().distSqr(d.pad()));
                long pay = 400 + (long) (dist / 4), limit = (long) ((dist / 3.0 + 120) * 20);
                nd.jobs.put(pl.getUUID(), new long[]{d.id(), pl.serverLevel().getGameTime() + limit, pay}); nd.setDirty();
                nd.learn(pl.getUUID(), d.id());
                ItemStack pk = new ItemStack(PACKAGE.get());
                pk.set(DataComponents.CUSTOM_NAME, Component.literal("Sealed package for " + d.name()).withStyle(ChatFormatting.GOLD));
                if (!pl.getInventory().add(pk)) pl.drop(pk, false);
                Talk.next(pl, new Talk.Page("Take this sealed package to " + d.name() + " within " + (limit / 1200) + " minutes. Pays $" + pay + ". Lose it or die, and it's gone. Use the pad if you like; the fare's yours.").add("On it", Talk::close));
            });
        }
        net.indcomplex.crime.LedgerJobs.add(pg, p, rep);
        if (rep >= 10 && Hooks.isWanted.is(p)) {
            int price = rep >= 70 ? 2500 : 5000;
            pg.add("Clean slate: wipe my wanted status ($" + price + ")", pl -> {
                if (!Hooks.charge.charge(pl, price, "ledger clean slate")) { Talk.next(pl, new Talk.Page("Not enough, friend.").add("OK", Talk::close)); return; }
                Hooks.clearWanted.accept(pl);
                Talk.next(pl, new Talk.Page("Done. Your name's off every list that matters. For now.").add("Thanks", Talk::close));
            });
        }
        pg.add("Goodbye", Talk::close);
        return pg;
    }

    static boolean isLoot(ItemStack st) { if (net.indcomplex.crime.Jewelry.isStolen(st)) return true; for (Class<?> c = st.getItem().getClass(); c != null; c = c.getSuperclass()) if (c.getSimpleName().equals("LootItem")) return true; return false; }
    static java.lang.reflect.Method VALUE;
    /** Total value of a loot stack (count included), via the security module's own accessor (reflection, no import). */
    static long stackValue(ItemStack st) {
        try {
            if (VALUE == null) VALUE = Class.forName("net.indcomplex.security.SecItems").getMethod("value", ItemStack.class);
            return (Long) VALUE.invoke(null, st);
        } catch (Exception e) { return 1000L * st.getCount(); }
    }
    /** 0362 fencerun: share paid for marked cash; 0 = the launderer does not know you. */
    public static double launderRate(int rep) { return rep >= 70 ? 0.85 : rep >= 30 ? 0.72 : rep >= 10 ? 0.60 : 0; }
    static Talk.Page launder(ServerPlayer p, NetworkData nd) {
        int rep = nd.rep(p.getUUID());
        if (rep < 10) return new Talk.Page("I don't know you.").add("OK", Talk::close);
        double rate = launderRate(rep);
        Talk.Page pg = new Talk.Page("Marked cash comes in, clean money goes out. My rate for you is " + (int) (rate * 100) + "%.");
        pg.add("Launder all my cash (marked bundles and hot cash)", pl -> {
            Item bundle = BuiltInRegistries.ITEM.get(ResourceLocation.parse("indcomplex:cash_bundle"));
            long total = 0; int n = 0;
            for (ItemStack st : pl.getInventory().items) {
                if (st.isEmpty()) continue;
                if (st.is(bundle)) total += stackValue(st);
                else if (net.indcomplex.underworld.Hot.type(st).equals("cash")) total += net.indcomplex.underworld.Hot.unit(st) * st.getCount();
                else continue;
                n += st.getCount(); st.setCount(0);
            }
            if (n == 0) { Talk.next(pl, new Talk.Page("No bundles on you.").add("OK", Talk::close)); return; }
            long pay = (long) (total * rate);
            Hooks.deposit.deposit(pl, pay, "laundered cash");
            Talk.next(pl, new Talk.Page(n + " bundles, $" + total + " dirty, $" + pay + " clean. Deposited.").add("Thanks", Talk::close));
        });
        pg.add("Goodbye", Talk::close);
        return pg;
    }
}
