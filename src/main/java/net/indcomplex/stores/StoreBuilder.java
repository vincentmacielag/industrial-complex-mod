/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.stores;

import net.indcomplex.core.Hooks;
import net.indcomplex.world.Lamps;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.Plot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;

public final class StoreBuilder {
    private StoreBuilder() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;
    public static final int SIZE = 17;

    /** Palette of one nation. */
    record Pal(Block wall, Block wall2, Block base, Block trim, Block board, Block roof, Block floorA, Block floorB, Block planks, Block stairs, Block door, Block counter, Block fence, Block walk) {}
    static Pal pal(String nation) {
        String n = nation == null ? "" : nation;
        return switch (n) {
            case "ostrand" -> new Pal(Blocks.BRICKS, Blocks.GRAY_CONCRETE, Blocks.STONE_BRICKS, Blocks.POLISHED_ANDESITE, Blocks.BLACKSTONE, Blocks.STONE_BRICKS, Blocks.POLISHED_ANDESITE, Blocks.SMOOTH_STONE, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_DOOR, Blocks.STONE_BRICKS, Blocks.SPRUCE_FENCE, Blocks.POLISHED_ANDESITE);
            case "valemont" -> new Pal(Blocks.WHITE_CONCRETE, Blocks.LIGHT_BLUE_TERRACOTTA, Blocks.STONE_BRICKS, Blocks.QUARTZ_BLOCK, Blocks.DARK_PRISMARINE, Blocks.DARK_PRISMARINE, Blocks.QUARTZ_BLOCK, Blocks.SMOOTH_QUARTZ, Blocks.BIRCH_PLANKS, Blocks.BIRCH_STAIRS, Blocks.BIRCH_DOOR, Blocks.SMOOTH_QUARTZ, Blocks.BIRCH_FENCE, Blocks.SMOOTH_STONE);
            case "red_mesa" -> new Pal(Blocks.ORANGE_TERRACOTTA, Blocks.TERRACOTTA, Blocks.RED_SANDSTONE, Blocks.SMOOTH_RED_SANDSTONE, Blocks.DARK_OAK_PLANKS, Blocks.RED_SANDSTONE, Blocks.CUT_RED_SANDSTONE, Blocks.SMOOTH_RED_SANDSTONE, Blocks.ACACIA_PLANKS, Blocks.ACACIA_STAIRS, Blocks.ACACIA_DOOR, Blocks.SMOOTH_RED_SANDSTONE, Blocks.ACACIA_FENCE, Blocks.SMOOTH_RED_SANDSTONE);
            case "verdant" -> new Pal(Blocks.MUD_BRICKS, Blocks.JUNGLE_PLANKS, Blocks.COBBLESTONE, Blocks.STRIPPED_JUNGLE_LOG, Blocks.DARK_OAK_PLANKS, Blocks.JUNGLE_PLANKS, Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_STAIRS, Blocks.JUNGLE_DOOR, Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_FENCE, Blocks.PACKED_MUD);
            case "ironhaven" -> new Pal(Blocks.DEEPSLATE_BRICKS, Blocks.POLISHED_DEEPSLATE, Blocks.DEEPSLATE_TILES, Blocks.POLISHED_DEEPSLATE, Blocks.BLACKSTONE, Blocks.DEEPSLATE_TILES, Blocks.POLISHED_DEEPSLATE, Blocks.DEEPSLATE_TILES, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_DOOR, Blocks.POLISHED_BLACKSTONE, Blocks.DARK_OAK_FENCE, Blocks.POLISHED_DEEPSLATE);
            case "brinehold" -> new Pal(Blocks.DARK_OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.COBBLESTONE, Blocks.DARK_OAK_LOG, Blocks.BLACKSTONE, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_DOOR, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_FENCE, Blocks.OAK_PLANKS);
            case "saltmarsh" -> new Pal(Blocks.MANGROVE_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.MUD_BRICKS, Blocks.MANGROVE_LOG, Blocks.DARK_OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.MANGROVE_PLANKS, Blocks.MANGROVE_PLANKS, Blocks.MANGROVE_STAIRS, Blocks.MANGROVE_DOOR, Blocks.MANGROVE_PLANKS, Blocks.SPRUCE_FENCE, Blocks.PACKED_MUD);
            default -> new Pal(Blocks.WHITE_TERRACOTTA, Blocks.BRICKS, Blocks.STONE_BRICKS, Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_PLANKS, Blocks.STONE_BRICKS, Blocks.OAK_PLANKS, Blocks.BIRCH_PLANKS, Blocks.OAK_PLANKS, Blocks.OAK_STAIRS, Blocks.SPRUCE_DOOR, Blocks.QUARTZ_BLOCK, Blocks.OAK_FENCE, Blocks.POLISHED_ANDESITE);
        };
    }
    static final String[][] BAKERY_NAMES = {{"Golden", "Crust", "Bakery"}, {"Sunrise", "Bread &", "Pastry"}, {"Hearth &", "Loaf", "Bakery"}, {"The Rolling", "Pin", "Bakery"}};
    static final String[][] GROCERY_NAMES = {{"Fresh", "Mart", "Grocery"}, {"Corner", "Grocer", "& Deli"}, {"Green Basket", "Market", "Foods"}, {"Daily", "Needs", "Market"}};
    static final String[][] GUN_NAMES = {{"Iron Oak", "Arms", "Gun Shop"}, {"Lone Pine", "Firearms", "& Ammo"}, {"Marksman's", "Outfitters", "Guns"}, {"Sure Shot", "Guns", "& Range"}};
    static final Block[][] AWN_BAKERY = {{Blocks.RED_WOOL, Blocks.WHITE_WOOL}, {Blocks.PINK_WOOL, Blocks.WHITE_WOOL}, {Blocks.ORANGE_WOOL, Blocks.YELLOW_WOOL}, {Blocks.LIGHT_BLUE_WOOL, Blocks.WHITE_WOOL}};
    static final Block[][] AWN_GROCERY = {{Blocks.GREEN_WOOL, Blocks.WHITE_WOOL}, {Blocks.LIME_WOOL, Blocks.WHITE_WOOL}, {Blocks.RED_WOOL, Blocks.YELLOW_WOOL}, {Blocks.CYAN_WOOL, Blocks.WHITE_WOOL}};
    static final Block[][] AWN_GUNS = {{Blocks.BLACK_WOOL, Blocks.GRAY_WOOL}, {Blocks.GREEN_WOOL, Blocks.BLACK_WOOL}, {Blocks.BROWN_WOOL, Blocks.BLACK_WOOL}, {Blocks.GRAY_WOOL, Blocks.LIGHT_GRAY_WOOL}};

    static final String[] BREADS = {"minecraft:bread", "indcomplex:baguette", "indcomplex:croissant", "indcomplex:bagel", "minecraft:cookie", "minecraft:pumpkin_pie", "indcomplex:donut", "indcomplex:muffin", "indcomplex:cinnamon_roll", "indcomplex:pretzel", "indcomplex:apple_pie", "minecraft:cake"};
    static final String[] GOODS = {"minecraft:apple", "minecraft:carrot", "minecraft:potato", "minecraft:melon_slice", "minecraft:milk_bucket", "minecraft:egg", "indcomplex:canned_beans", "indcomplex:soda_can", "indcomplex:potato_chips", "indcomplex:sandwich", "indcomplex:coffee", "minecraft:bread", "minecraft:cooked_beef", "minecraft:cooked_chicken", "minecraft:honey_bottle", "minecraft:sweet_berries"};
    static final String[] GUNS = {"indcomplex:service_pistol", "indcomplex:heavy_revolver", "indcomplex:shotgun", "indcomplex:carbine", "indcomplex:marksman_rifle", "indcomplex:service_pistol", "indcomplex:carbine", "indcomplex:shotgun", "indcomplex:marksman_rifle", "indcomplex:heavy_revolver", "indcomplex:carbine"};
    static final String[] GEAR = {"indcomplex:pistol_ammo", "indcomplex:rifle_ammo", "indcomplex:shotgun_shells", "indcomplex:magnum_ammo", "indcomplex:red_dot_sight", "indcomplex:holo_sight", "indcomplex:scope_4x", "indcomplex:scope_8x", "indcomplex:extended_mag", "indcomplex:vertical_grip", "indcomplex:ballistic_vest", "indcomplex:ballistic_helmet"};

    // ------------------------------------------------------------------ the painter with an optional mirror (x -> 16 - x)
    static final class Q {
        final Plot p; final boolean m; final List<Runnable> later = new ArrayList<>();
        Q(Plot p, boolean m) { this.p = p; this.m = m; }
        int X(int x) { return m ? 16 - x : x; }
        Direction D(Direction d) { return m && (d == E || d == W) ? d.getOpposite() : d; }
        void set(int x, int y, int z, Block b) { p.set(X(x), y, z, b); }
        void set(int x, int y, int z, BlockState s) { p.set(X(x), y, z, s); }
        void fill(int x1, int y1, int z1, int x2, int y2, int z2, Block b) { p.fill(X(x1), y1, z1, X(x2), y2, z2, b); }
        void air(int x, int y, int z) { p.air(X(x), y, z); }
        void stair(int x, int y, int z, Block b, Direction f, boolean top) { p.stair(X(x), y, z, b, D(f), top); }
        void slab(int x, int y, int z, Block b, boolean top) { p.slab(X(x), y, z, b, top); }
        void face(int x, int y, int z, Block b, Direction f) { p.face(X(x), y, z, b, D(f)); }
        void lantern(int x, int y, int z, boolean hang) { p.lantern(X(x), y, z, hang); }
        void gate(int x, int y, int z, Direction f) { p.set(X(x), y, z, Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, D(f)).setValue(FenceGateBlock.OPEN, false)); }
        void door(int x, int y, int z, Block b, Direction f) { p.door(X(x), y, z, b, D(f), false); }
        void pane(int x, int y, int z) { p.set(X(x), y, z, Blocks.GLASS_PANE); }
        void table(int x, int y, int z, Block fence) { p.table(X(x), y, z, fence, Blocks.OAK_PRESSURE_PLATE); }
        void chair(int x, int y, int z, Block stairs, Direction looks) { p.chair(X(x), y, z, stairs, D(looks)); }
        /** a (fixed, invisible) item frame in the air cell (x,y,z) hung on the wall behind it; facing = the way the frame looks (away from the wall) */
        void frame(int x, int y, int z, Direction facing, String item) {
            BlockPos at = p.wp(X(x), y, z); Direction wd = p.wd(D(facing));
            later.add(() -> StoreBuilder.frame(p.lv, at, wd, item));
        }
        void frameUp(int x, int y, int z, String item) {
            BlockPos at = p.wp(X(x), y, z);
            later.add(() -> StoreBuilder.frame(p.lv, at, Direction.UP, item));
        }
        void stand(int x, int y, int z, Direction facing, String chest, String head) {
            BlockPos at = p.wp(X(x), y, z); Direction wd = p.wd(D(facing));
            later.add(() -> StoreBuilder.stand(p.lv, at, wd, chest, head));
        }
        void sign(int x, int y, int z, Direction f, DyeColor col, String... lines) {
            BlockState s = Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, D(f));
            BlockPos wpos = p.wp(X(x), y, z);
            p.set(X(x), y, z, s, lvl -> {
                if (lvl.getBlockEntity(wpos) instanceof SignBlockEntity be) {
                    SignText t = be.getFrontText();
                    for (int i = 0; i < 4 && i < lines.length; i++) t = t.setMessage(i, Component.literal(lines[i]));
                    t = t.setHasGlowingText(true).setColor(col);
                    be.setText(t, true); be.setChanged();
                    lvl.sendBlockUpdated(wpos, be.getBlockState(), be.getBlockState(), 3);
                }
            });
        }
    }

    /** A shop fixture: facing = the side the customer stands on (local), goods may be null. */
    static BlockState fx(Q q, String id, Direction facing, String goods) {
        BlockState st = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(net.indcomplex.IndComplex.MODID, id)).defaultBlockState();
        st = with(st, "facing", q.D(facing).getName());
        return goods == null ? st : with(st, "goods", goods);
    }
    static <T extends Comparable<T>> BlockState with(BlockState st, net.minecraft.world.level.block.state.properties.Property<T> p, String value) {
        return p.getValue(value).map(v -> st.setValue(p, v)).orElse(st);
    }
    static BlockState with(BlockState st, String name, String value) {
        var p = st.getBlock().getStateDefinition().getProperty(name);
        return p == null ? st : with(st, p, value);
    }
    /** One-block fixture. */
    static void put(Q q, int x, int y, int z, String id, Direction facing, String goods) { q.set(x, y, z, fx(q, id, facing, goods)); }
    /** Two-high fixture (shelf, fridge, wall display). */
    static void tall(Q q, int x, int z, String id, Direction facing, String goods) {
        BlockState st = fx(q, id, facing, goods);
        q.set(x, 1, z, with(st, "half", "lower")); q.set(x, 2, z, with(st, "half", "upper"));
    }
    /** Name board inside the shop, over the back wall behind the clerk, seen from the door; goods pictures at both ends. */
    static int signLeft(boolean range) { return range ? 3 : 5; }
    static String board(String kind) { return kind.equals("shop_bakery") ? "cream" : kind.equals("shop_grocery") ? "green" : "black"; }
    static void nameBoard(Q q, String kind, boolean range) {
        int a = signLeft(range), b = a + (range ? 4 : 6);
        int lo = Math.min(q.X(a), q.X(b)), hi = Math.max(q.X(a), q.X(b));
        for (int X = lo; X <= hi; X++) {   // left / right are as the reader (facing south) sees them: the reader's left is the higher x
            BlockState st = with(with(fx(q, "sign_board", N, null), "color", board(kind)), "part", X == hi ? "left" : X == lo ? "right" : "middle");
            q.p.set(X, 3, 11, st);
        }
        String icon = kind.equals("shop_guns") ? "arms" : "food";
        put(q, a - 1, 3, 11, "goods_sign", N, icon); put(q, b + 1, 3, 11, "goods_sign", N, icon);
    }

    static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)); }
    static void frame(ServerLevel lv, BlockPos at, Direction face, String id) {
        try {
            Item it = item(id); if (it == Items.AIR) return;
            ItemFrame f = new ItemFrame(lv, at, face);
            f.setItem(new ItemStack(it), false);
            CompoundTag t = new CompoundTag(); f.saveWithoutId(t); t.putBoolean("Fixed", true); t.putBoolean("Invisible", true); f.load(t);
            lv.addFreshEntity(f);
        } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("stores: frame failed {}", e.toString()); }
    }
    static void stand(ServerLevel lv, BlockPos at, Direction face, String chest, String head) {
        try {
            ArmorStand a = new ArmorStand(lv, at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            a.setYRot(face.toYRot());
            Item c = item(chest), h = item(head);
            if (c != Items.AIR) a.setItemSlot(EquipmentSlot.CHEST, new ItemStack(c));
            if (h != Items.AIR) a.setItemSlot(EquipmentSlot.HEAD, new ItemStack(h));
            CompoundTag t = new CompoundTag(); a.saveWithoutId(t); t.putInt("DisabledSlots", 4144959); t.putBoolean("Invulnerable", true); t.putBoolean("NoBasePlate", true); a.load(t);
            lv.addFreshEntity(a);
        } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("stores: armor stand failed {}", e.toString()); }
    }

    // ------------------------------------------------------------------ entry
    /** centre = middle of the 17 x 17 lot at ground level (top solid block). rot NONE = the front faces south. look < 0 = by position. */
    public static void build(ServerLevel lv, BlockPos centre, Rotation rot, String nation, String name, String kind, int look) {
        long seed = centre.getX() * 31L + centre.getZ() * 17L + kind.hashCode();
        if (look < 0) look = (int) ((seed >>> 3) & 3);
        look &= 3;
        int prot = switch (rot) { case NONE -> 2; case CLOCKWISE_90 -> 3; case CLOCKWISE_180 -> 0; default -> 1; };
        Plot probe = new Plot(lv, 0, 0, 0, prot, 0);
        int ox = centre.getX() - probe.wx(8, 8), oz = centre.getZ() - probe.wz(8, 8);
        Plot p = new Plot(lv, ox, centre.getY(), oz, prot, seed);
        Q q = new Q(p, (look & 1) == 1);
        Pal pal = pal(nation);
        layout(q, pal, kind, look, name);
        int ax = p.wx(0, 0), az = p.wz(0, 0), bx = p.wx(16, 16), bz = p.wz(16, 16);
        BoundingBox lot = new BoundingBox(Math.min(ax, bx), -64, Math.min(az, bz), Math.max(ax, bx), 320, Math.max(az, bz));
        final String fkind = kind; final int flook = look;
        BlockPos door = p.wp(8, 1, 2), till = p.wp(q.X(tillX(kind.equals("shop_guns") && look == 3)), 2, 9);
        p.then(() -> {
            for (Runnable r : q.later) { try { r.run(); } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("stores: decor failed", e); } }
            finish(lv, p, q, fkind, flook, door, till, name);
        });
        Builder.submit(lv, p, lot);
        net.indcomplex.IndComplex.LOG.info("stores: building {} look {} for '{}' at {} (front {})", kind, look, nation, centre.toShortString(), p.wd(N));
    }

    /** The clerk stands on one cell behind the counter: no AI (so it never wanders or gets pushed over the counter), saved in the entity NBT, re-pinned by Stores.pin. */
    static void pinClerk(net.indcomplex.world.IndustrialNpc n, BlockPos cell, float yaw) {
        n.getPersistentData().putLong("indc_pin", cell.asLong());
        n.getPersistentData().putFloat("indc_yaw", yaw);
        n.setNoAi(true);
        n.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        n.moveTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5, yaw, 0f);
        n.setYHeadRot(yaw); n.setYBodyRot(yaw);
    }

    static String shopName(String kind, int look, String name) {
        if (name != null && !name.isBlank()) return name;
        return (kind.equals("shop_bakery") ? BAKERY_NAMES : kind.equals("shop_grocery") ? GROCERY_NAMES : GUN_NAMES)[look][0] + " " + (kind.equals("shop_bakery") ? BAKERY_NAMES : kind.equals("shop_grocery") ? GROCERY_NAMES : GUN_NAMES)[look][1];
    }

    static void finish(ServerLevel lv, Plot p, Q q, String kind, int look, BlockPos door, BlockPos till, String name) {
        String company = kind.equals("shop_bakery") ? "stores_bakery" : kind.equals("shop_grocery") ? "stores_grocery" : "stores_guns";
        StoreData d = StoreData.get(lv);
        if (d.at(door.asLong()) == null) {
            StoreData.Store s = new StoreData.Store();
            s.kind = kind; s.door = door.asLong(); s.till = till.asLong();
            BlockState lo = lv.getBlockState(door), up = lv.getBlockState(door.above());
            if (lo.getBlock() instanceof DoorBlock) { s.lower = net.minecraft.nbt.NbtUtils.writeBlockState(lo); s.upper = net.minecraft.nbt.NbtUtils.writeBlockState(up); }
            d.stores.add(s); d.setDirty();
        }
        try {
            String big = kind.equals("shop_bakery") ? "BAKERY" : kind.equals("shop_grocery") ? "GROCERY" : "GUN STORE";
            int col = kind.equals("shop_bakery") ? 0xFFD75E : kind.equals("shop_grocery") ? 0xA8F070 : 0xFFFFFF;
            net.minecraft.world.phys.Vec3 c = net.minecraft.world.phys.Vec3.atCenterOf(p.wp(8, 6, 2));
            Direction out = p.wd(N);
            double ox = out.getStepX() * 0.56, oz = out.getStepZ() * 0.56;
            net.indcomplex.world.Sites.label(lv, c.x + ox, c.y + 0.35, c.z + oz, out, 4.6f, big, col);
            net.indcomplex.world.Sites.label(lv, c.x + ox, c.y - 0.95, c.z + oz, out, 1.7f, shopName(kind, look, name), 0xFFFFFF);
        } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("stores: label failed", e); }
        try {
            boolean range = kind.equals("shop_guns") && look == 3;
            var mid = net.minecraft.world.phys.Vec3.atBottomCenterOf(p.wp(q.X(signLeft(range) + (range ? 2 : 3)), 3, 11));
            Direction out = p.wd(N);
            String words = shopName(kind, look, name);
            float scale = words.length() > (range ? 14 : 20) ? 1.4f : 1.8f;
            net.indcomplex.world.Sites.label(lv, mid.x - out.getStepX() * 0.36, mid.y + 0.29, mid.z - out.getStepZ() * 0.36, out, scale, words, kind.equals("shop_bakery") ? 0x2B2118 : 0xFFFFFF);
        } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("stores: board text failed", e); }
        try {
            BlockPos at = p.wp(q.X(kind.equals("shop_guns") && look == 3 ? 6 : 8), 1, 10);
            float yaw = p.wd(N).toYRot();
            net.minecraft.world.entity.Entity e = null;
            for (var old : lv.getEntitiesOfClass(net.indcomplex.world.IndustrialNpc.class, new net.minecraft.world.phys.AABB(at).inflate(4, 3, 4)))
                if (company.equals(old.company())) { e = old; break; }          // building the lot twice must not give a second clerk
            if (e == null) e = Hooks.spawnNpc.spawn(lv, at, company, "clerk");
            if (e instanceof net.indcomplex.world.IndustrialNpc n) pinClerk(n, at, yaw);
            if (kind.equals("shop_guns")) {
                BlockPos g = p.wp(q.X(look == 3 ? 4 : 12), 1, 3);
                boolean have = !lv.getEntitiesOfClass(net.indcomplex.security.SecurityGuard.class, new net.minecraft.world.phys.AABB(g).inflate(5, 3, 5)).isEmpty();
                if (!have) Hooks.spawnGuard.spawn(lv, g, null, "property");
            }
        } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("stores: clerk failed", e); }
    }

    // ------------------------------------------------------------------ layout
    static Block roofStairs(Block r) {
        if (r == Blocks.STONE_BRICKS) return Blocks.STONE_BRICK_STAIRS;
        if (r == Blocks.DARK_PRISMARINE) return Blocks.DARK_PRISMARINE_STAIRS;
        if (r == Blocks.RED_SANDSTONE) return Blocks.RED_SANDSTONE_STAIRS;
        if (r == Blocks.JUNGLE_PLANKS) return Blocks.JUNGLE_STAIRS;
        if (r == Blocks.DEEPSLATE_TILES) return Blocks.DEEPSLATE_TILE_STAIRS;
        if (r == Blocks.DARK_OAK_PLANKS) return Blocks.DARK_OAK_STAIRS;
        if (r == Blocks.SPRUCE_PLANKS) return Blocks.SPRUCE_STAIRS;
        return Blocks.STONE_BRICK_STAIRS;
    }
    static int tillX(boolean range) { return range ? 7 : 10; }
    static final int[] LAMP_X = {4, 8, 12}, LAMP_Z = {4, 9};

    static void layout(Q q, Pal pal, String kind, int look, String nameOverride) {
        boolean bakery = kind.equals("shop_bakery"), grocery = kind.equals("shop_grocery"), guns = kind.equals("shop_guns");
        boolean range = guns && look == 3;
        Block wall = (look & 2) == 0 ? pal.wall : pal.wall2;
        Block[][] awn = bakery ? AWN_BAKERY : grocery ? AWN_GROCERY : AWN_GUNS;
        Block awA = awn[look][0], awB = awn[look][1];
        // floor / ceiling / counter in three materials that differ from the wall and from each other
        Block[][] FLOORS = {{Blocks.WHITE_TERRACOTTA, Blocks.LIGHT_GRAY_TERRACOTTA}, {Blocks.SMOOTH_STONE, Blocks.STONE}, {Blocks.POLISHED_ANDESITE, Blocks.ANDESITE}, {Blocks.BIRCH_PLANKS, Blocks.STRIPPED_BIRCH_LOG}, {Blocks.LIGHT_GRAY_CONCRETE, Blocks.GRAY_CONCRETE}};
        Block[] BASES = {Blocks.POLISHED_BLACKSTONE, Blocks.DEEPSLATE_TILES, Blocks.DARK_OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.GRAY_CONCRETE};
        Block fA = null, fB = null;
        for (int i = 0; i < FLOORS.length && fA == null; i++) { Block[] c = FLOORS[(i + look) % FLOORS.length]; if (c[0] != pal.wall && c[0] != pal.wall2 && c[0] != pal.roof && c[0] != pal.trim) { fA = c[0]; fB = c[1]; } }
        Block cBase = Blocks.POLISHED_BLACKSTONE;
        for (Block b : BASES) if (b != pal.wall && b != pal.wall2 && b != fA && b != fB) { cBase = b; break; }
        Block ceil = (pal.wall == Blocks.WHITE_CONCRETE || pal.wall2 == Blocks.WHITE_CONCRETE) ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.WHITE_CONCRETE;
        Block cTop = Blocks.WHITE_CARPET;
        // ---- ground: sidewalk, side strips, back yard
        q.fill(0, 0, 0, 16, 0, 16, Blocks.GRASS_BLOCK);
        q.fill(0, 0, 0, 16, 0, 1, pal.walk);
        q.fill(0, 0, 0, 16, 0, 0, Blocks.STONE_BRICKS);
        q.fill(0, 0, 16, 16, 0, 16, Blocks.GRAVEL);
        q.fill(0, 0, 2, 0, 0, 15, Blocks.GRAVEL); q.fill(16, 0, 2, 16, 0, 15, Blocks.GRAVEL);
        // ---- shell
        q.fill(1, 0, 2, 15, 0, 15, fA);
        q.fill(1, 1, 2, 15, 4, 15, wall);
        q.fill(2, 1, 3, 14, 3, 14, Blocks.AIR);
        q.fill(2, 4, 3, 14, 4, 14, ceil);
        q.fill(1, 1, 2, 15, 1, 2, pal.base); q.fill(1, 1, 2, 1, 1, 15, pal.base); q.fill(15, 1, 2, 15, 1, 15, pal.base); q.fill(1, 1, 15, 15, 1, 15, pal.base);
        for (int x : new int[]{1, 15}) for (int z : new int[]{2, 15}) q.fill(x, 1, z, x, 4, z, pal.trim);
        for (int z : new int[]{5, 9, 13}) { q.fill(1, 1, z, 1, 4, z, pal.trim); q.fill(15, 1, z, 15, 4, z, pal.trim); }   // side walls: pilasters, no blank wall
        for (int x : new int[]{4, 12}) q.fill(x, 1, 15, x, 4, 15, pal.trim);
        q.fill(1, 4, 2, 15, 4, 2, pal.trim); q.fill(1, 4, 15, 15, 4, 15, pal.trim); q.fill(1, 4, 2, 1, 4, 15, pal.trim); q.fill(15, 4, 2, 15, 4, 15, pal.trim);
        for (int z : new int[]{7, 11}) for (int x : new int[]{1, 15}) { q.set(x, 2, z, Blocks.GLASS_PANE); q.set(x, 3, z, Blocks.GLASS_PANE); }
        // ---- floor + ceiling/roof deck
        for (int z = 3; z <= 14; z++) for (int x = 2; x <= 14; x++) q.set(x, 0, z, ((x + z) & 1) == 0 ? fA : fB);
        q.fill(1, 5, 2, 15, 5, 15, pal.roof);
        // ---- front: pilasters, storefront windows, door
        for (int x : new int[]{3, 7, 9, 13}) q.fill(x, 2, 2, x, 3, 2, pal.trim);
        for (int x : new int[]{4, 5, 6, 10, 11, 12}) { q.fill(x, 2, 2, x, 3, 2, guns ? Blocks.IRON_BARS : Blocks.GLASS_PANE); if (guns) q.fill(x, 2, 3, x, 3, 3, Blocks.GLASS_PANE); }
        q.air(8, 1, 2); q.air(8, 2, 2); q.door(8, 1, 2, pal.door, N);
        q.set(8, 3, 2, Blocks.GLASS_PANE);
        q.set(7, 1, 2, pal.trim); q.set(9, 1, 2, pal.trim);
        // ---- sign board (big letters are added as text displays in finish())
        q.fill(1, 5, 2, 15, 7, 2, pal.board);
        q.fill(1, 5, 2, 15, 5, 2, pal.trim);
        q.fill(1, 7, 2, 15, 7, 2, pal.trim);
        q.fill(1, 6, 3, 15, 6, 3, pal.board);
        q.sign(9, 2, 1, N, DyeColor.WHITE, "OPEN", "6:00 - 20:00", "", "");
        // ---- awning (striped wool, 2 deep): lamps stand on its top
        for (int x = 2; x <= 14; x++) { Block b = (x & 1) == 0 ? awA : awB; q.set(x, 4, 1, b); q.set(x, 4, 0, b); }
        for (int x : new int[]{1, 15}) { q.fill(x, 1, 0, x, 3, 0, Blocks.COBBLESTONE_WALL); if (bakery) q.lantern(x, 4, 0, false); }
        q.set(2, 1, 1, Blocks.POTTED_FERN); q.set(14, 1, 1, Blocks.POTTED_FERN);
        q.stair(5, 1, 1, pal.stairs, S, false); q.stair(11, 1, 1, pal.stairs, S, false);
        // ---- roofs: flat with parapet (looks 0, 3), gable (look 1), hip (look 2)
        Block rs = roofStairs(pal.roof);
        if (look == 1) {
            for (int x = 1; x <= 15; x++) {
                for (int k = 0; k <= 4; k++) {
                    if (k > 0) { q.fill(x, 6, 3 + k, x, 5 + k, 3 + k, (x == 1 || x == 15) ? wall : pal.roof); q.fill(x, 6, 13 - k, x, 5 + k, 13 - k, (x == 1 || x == 15) ? wall : pal.roof); }
                    q.stair(x, 6 + k, 3 + k, rs, S, false);
                    q.stair(x, 6 + k, 13 - k, rs, N, false);
                }
                q.fill(x, 6, 8, x, 9, 8, (x == 1 || x == 15) ? wall : pal.roof); q.set(x, 10, 8, pal.roof);
            }
            q.fill(1, 6, 14, 15, 6, 15, pal.roof);
        } else if (look == 2) {
            for (int x = 2; x <= 14; x++) for (int z = 3; z <= 14; z++) {
                boolean t0 = true, t1 = x >= 4 && x <= 12 && z >= 5 && z <= 12, t2 = x >= 6 && x <= 10 && z >= 7 && z <= 10;
                if (t2) { q.set(x, 6, z, pal.roof); q.set(x, 7, z, pal.roof); q.set(x, 8, z, pal.roof); continue; }
                if (t1) {
                    q.set(x, 6, z, pal.roof);
                    boolean edge = x == 4 || x == 12 || z == 5 || z == 12;
                    if (edge) q.stair(x, 7, z, rs, x == 4 ? E : x == 12 ? W : z == 5 ? S : N, false); else q.set(x, 7, z, pal.roof);
                    continue;
                }
                q.stair(x, 6, z, rs, x == 2 ? E : x == 14 ? W : z == 3 ? S : N, false);
            }
            for (int x : new int[]{6, 10}) for (int z : new int[]{7, 10}) q.set(x, 9, z, Blocks.STONE_BRICK_WALL);
            q.fill(6, 9, 7, 10, 9, 10, Blocks.AIR); q.fill(7, 9, 8, 9, 9, 9, Blocks.GLASS);
        } else {
            q.fill(1, 6, 15, 15, 6, 15, pal.trim); q.fill(1, 6, 3, 1, 6, 14, pal.trim); q.fill(15, 6, 3, 15, 6, 14, pal.trim);
            for (int x = 2; x <= 14; x++) q.slab(x, 6, 14, Blocks.STONE_BRICK_SLAB, false);
            for (int z = 4; z <= 13; z++) for (int x = 2; x <= 14; x++) if (((x + z) & 3) == 0) q.set(x, 5, z, pal.trim);
            q.fill(4, 6, 5, 4, 6, 5, Blocks.IRON_BLOCK); q.set(4, 7, 5, Blocks.IRON_TRAPDOOR); q.fill(12, 6, 5, 12, 6, 5, Blocks.IRON_BLOCK); q.set(12, 7, 5, Blocks.IRON_TRAPDOOR);
            q.fill(7, 5, 8, 8, 5, 9, Blocks.GLASS); q.fill(7, 4, 8, 8, 4, 9, Blocks.GLASS);
            q.set(2, 6, 4, Blocks.POTTED_FERN); q.set(14, 6, 4, Blocks.POTTED_FERN);
            q.fill(10, 6, 9, 11, 7, 10, Blocks.IRON_BLOCK); q.set(10, 8, 9, Blocks.IRON_BARS);
            if (look == 3) for (int x : new int[]{1, 15}) { q.fill(x, 6, 2, x, 8, 2, pal.trim); q.set(x, 9, 2, Lamps.flood(N)); }
            if (bakery) q.fill(12, 6, 12, 13, 9, 13, Blocks.BRICKS);
        }
        // ---- lamps: flush with the ceiling (sea lanterns in the ceiling layer, grid 3 x 3 so every floor cell gets 9+)
        // electric lamps (net.indcomplex.world.Lamps): flush panels in the top air cell under the ceiling, one per ~4 x 5 cells; back room 2
        for (int x : LAMP_X) for (int z : LAMP_Z) if (z != 9 || x != 8) q.set(x, 3, z, Lamps.ceiling());   // (8,9) would hide the name board from the door
        q.set(5, 3, 13, Lamps.ceiling()); q.set(11, 3, 13, Lamps.ceiling());
        if (range) q.set(13, 3, 13, Lamps.ceiling());
        for (int x : new int[]{3, 7, 13}) q.set(x, 3, 1, Lamps.wall(N));
        q.set(8, 3, 16, Lamps.wall(S));                             // yard, over the back door
        // ---- counter (one block high, so the clerk is seen to the waist), partition, back room
        int cEnd = range ? 9 : grocery ? 11 : 13;
        for (int x = 2; x <= cEnd; x++) put(q, x, 1, 9, "checkout_counter", N, null);
        q.gate(cEnd + 1, 1, 9, N);
        if (grocery) q.fill(13, 1, 9, 14, 4, 9, Blocks.WHITE_CONCRETE);
        q.fill(2, 0, 10, 14, 0, 11, pal.planks);
        q.fill(2, 1, 12, 14, 4, 12, guns ? Blocks.LIGHT_GRAY_CONCRETE : wall);
        q.air(8, 1, 12); q.air(8, 2, 12); q.door(8, 1, 12, pal.door, N);
        // display cases let into the counter, the register on top
        String shown = guns ? "arms" : "food";
        for (int x : range ? new int[]{3, 5} : new int[]{4, 7, 12}) if (x <= cEnd) put(q, x, 1, 9, "display_case", N, shown);
        put(q, tillX(range), 2, 9, "cash_register", N, null);
        // back door + yard
        q.air(8, 1, 15); q.air(8, 2, 15); q.door(8, 1, 15, pal.door, S);
        q.set(8, 0, 16, pal.walk);
        q.fill(2, 1, 16, 4, 1, 16, Blocks.BARREL); q.set(14, 1, 16, Blocks.CAULDRON);
        q.fill(0, 1, 16, 0, 2, 16, pal.fence); q.fill(16, 1, 16, 16, 2, 16, pal.fence);
        q.fill(7, 1, 16, 7, 2, 16, pal.fence); q.fill(9, 1, 16, 9, 2, 16, pal.fence); 
        if (bakery) bakery(q, pal, look);
        else if (grocery) grocery(q, pal, look);
        else guns(q, pal, look, range);
        nameBoard(q, kind, range);
    }

    // ------------------------------------------------------------------ bakery
    static void bakery(Q q, Pal pal, int look) {
        for (int z = 4; z <= 7; z++) tall(q, 2, z, "store_shelf", E, "food");                  // bread shelves, west wall
        for (int x : new int[]{5, 11}) for (int z = 5; z <= 6; z++) put(q, x, 1, z, "goods_table", x == 5 ? E : W, "food");
        // cafe corner
        q.table(13, 1, 4, pal.fence); q.chair(12, 1, 4, pal.stairs, E);
        q.set(3, 1, 3, Blocks.POTTED_AZURE_BLUET); q.set(14, 1, 3, Blocks.POTTED_RED_TULIP);
        // oven wall behind the counter: furnaces + smokers, lit, with brick between
        Block[] oven = {Blocks.SMOKER, Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER, Blocks.FURNACE, Blocks.SMOKER};
        int[] ox = {3, 4, 5, 6, 10, 11, 12, 13};
        for (int i = 0; i < ox.length; i++) { lit(q, oven[i % oven.length], ox[i], 1, 11, N); q.set(ox[i], 2, 11, Blocks.BRICKS); }
        for (int x : new int[]{7, 9}) tall(q, x, 11, "store_shelf", N, "food");
        // back room: flour sacks, prep tables
        q.table(8, 1, 14, pal.fence); q.table(6, 1, 14, pal.fence); q.table(10, 1, 14, pal.fence);
        for (int x : new int[]{2, 14}) { q.set(x, 1, 14, Blocks.BARREL); q.set(x, 2, 14, Blocks.WHITE_WOOL); }
        for (int x : new int[]{3, 13}) { q.set(x, 1, 14, Blocks.HAY_BLOCK); q.set(x, 1, 13, Blocks.BARREL); }
    }
    static void lit(Q q, Block b, int x, int y, int z, Direction f) {
        q.set(x, y, z, b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, q.D(f)).setValue(BlockStateProperties.LIT, true));
    }

    // ------------------------------------------------------------------ grocery
    static void grocery(Q q, Pal pal, int look) {
        String[] crates = {"produce_crate_apples", "produce_crate_potatoes", "produce_crate_cabbage", "produce_crate_stack"};
        // two low islands, so the clerk and the name board are seen from the door
        for (int x : new int[]{5, 11}) for (int z = 4; z <= 7; z++) {
            if (z == 4 || z == 7) put(q, x, 1, z, crates[(z + x + look) & 3], x == 5 ? E : W, null);
            else put(q, x, 1, z, z == 5 ? "goods_table" : "goods_bin", x == 5 ? E : W, "food");
        }
        for (int z = 4; z <= 8; z++) tall(q, 2, z, "store_shelf", E, "food");                  // shelves, west wall
        for (int z = 4; z <= 8; z++) tall(q, 14, z, "fridge_case", W, (z + look) % 3 == 0 ? "food" : "drinks");   // coolers, east wall
        for (int x = 3; x <= 13; x++) if (x != 8) tall(q, x, 11, "store_shelf", N, (x + look) % 4 == 0 ? "boxes" : (x & 1) == 0 ? "food" : "drinks");
        for (int x : new int[]{2, 3, 4, 12, 13, 14}) put(q, x, 1, 14, "goods_stack", N, "boxes");
        q.table(8, 1, 14, pal.fence); q.chair(8, 1, 13, pal.stairs, S);
        q.fill(6, 1, 14, 6, 2, 14, Blocks.WHITE_CONCRETE); q.fill(10, 1, 14, 10, 2, 14, Blocks.WHITE_CONCRETE);
    }

    // ------------------------------------------------------------------ gun store
    static void guns(Q q, Pal pal, int look, boolean range) {
        // gun wall behind the counter
        for (int x = 3; x <= (range ? 9 : 13); x++) if (x != 8) tall(q, x, 11, "wall_display", N, "arms");
        for (int z = 4; z <= 7; z++) tall(q, 2, z, "wall_display", E, "arms");                 // optics, magazines and tools, west wall
        q.stand(5, 1, 4, S, "indcomplex:ballistic_vest", "indcomplex:ballistic_helmet");
        Block ammo = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("indcomplex:ammo_crate"));
        if (ammo == Blocks.AIR) ammo = Blocks.BARREL;
        if (!range) {
            q.stand(11, 1, 4, S, "indcomplex:tactical_carrier", "indcomplex:tactical_helmet");
            for (int z = 4; z <= 7; z++) tall(q, 14, z, "store_shelf", W, "boxes");            // ammunition
            q.set(12, 1, 7, ammo); q.set(12, 1, 6, ammo);
            for (int x : new int[]{13, 14}) { q.set(x, 1, 14, ammo); q.set(x, 1, 13, Blocks.IRON_BLOCK); }
        } else {
            q.fill(11, 1, 3, 11, 4, 14, Blocks.LIGHT_GRAY_CONCRETE);
            q.fill(11, 2, 6, 11, 3, 8, Blocks.IRON_BARS); q.fill(11, 1, 6, 11, 1, 8, Blocks.SMOOTH_STONE);
            q.air(11, 1, 4); q.air(11, 2, 4); q.door(11, 1, 4, pal.door, W);
            q.fill(12, 0, 3, 14, 0, 14, Blocks.SMOOTH_STONE);
            q.fill(12, 1, 9, 14, 1, 9, pal.fence);                                 // railing: shooters stay behind it
            q.fill(12, 2, 14, 14, 3, 14, Blocks.TARGET); q.fill(12, 1, 14, 14, 1, 14, Blocks.HAY_BLOCK);
            for (int x : new int[]{12, 14}) q.fill(x, 1, 5, x, 1, 5, Blocks.SMOOTH_STONE_SLAB);
            q.sign(13, 2, 3, S, DyeColor.WHITE, "SHOOTING", "LANE", "ear protection", "required");
        }
        for (int x : new int[]{2, 3}) { q.set(x, 1, 14, ammo); q.set(x, 1, 13, Blocks.IRON_BLOCK); }
        q.table(6, 1, 14, pal.fence); q.chair(6, 1, 13, pal.stairs, S);
        q.set(10, 1, 13, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, N));
    }
}
