/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.kit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Kit {
    private Kit() {}
    public static final Map<String, DeferredBlock<? extends Block>> BLOCKS = new LinkedHashMap<>();
    private static final List<DeferredItem<?>> ITEMS = new ArrayList<>();

    // ---------- shape helpers (boxes are [x1,y1,z1,x2,y2,z2] in pixels) ----------
    private static double[][] boxes(JsonArray a) {
        double[][] r = new double[a.size()][6];
        for (int i = 0; i < a.size(); i++) for (int j = 0; j < 6; j++) r[i][j] = a.get(i).getAsJsonArray().get(j).getAsDouble();
        return r;
    }
    private static VoxelShape shape(double[][] bx) {
        VoxelShape s = Shapes.empty();
        for (double[] b : bx) s = Shapes.or(s, Block.box(Math.min(b[0], b[3]), Math.min(b[1], b[4]), Math.min(b[2], b[5]), Math.max(b[0], b[3]), Math.max(b[1], b[4]), Math.max(b[2], b[5])));
        return s;
    }
    /** rotate the boxes clockwise (seen from above) by 90 degrees * turns, around the block centre. */
    private static double[][] turn(double[][] bx, int turns) {
        double[][] r = new double[bx.length][];
        for (int i = 0; i < bx.length; i++) {
            double[] b = bx[i].clone();
            for (int t = 0; t < turns; t++) {
                // (dx,dz) -> (-dz,dx)
                double x1 = -(b[5] - 8) + 8, x2 = -(b[2] - 8) + 8, z1 = b[0], z2 = b[3];
                b = new double[]{Math.min(x1, x2), b[1], Math.min(z1, z2), Math.max(x1, x2), b[4], Math.max(z1, z2)};
            }
            r[i] = b;
        }
        return r;
    }
    private static double[][] swap(double[][] bx, int a, int c) {   // swap coordinate axes a and c (0=x,1=y,2=z)
        double[][] r = new double[bx.length][];
        for (int i = 0; i < bx.length; i++) {
            double[] b = bx[i].clone(); double t = b[a]; b[a] = b[c]; b[c] = t; t = b[a + 3]; b[a + 3] = b[c + 3]; b[c + 3] = t; r[i] = b;
        }
        return r;
    }

    // ---------- block classes ----------
    /** A block with a fixed outline/collision. */
    public static final class Shaped extends Block {
        private final VoxelShape shape;
        public Shaped(Properties p, VoxelShape s) { super(p); this.shape = s; }
        @Override protected VoxelShape getShape(BlockState st, BlockGetter l, BlockPos p, CollisionContext c) { return shape; }
    }
    /** Beam / girder: axis block, with a shape for each axis. */
    public static final class AxisShaped extends RotatedPillarBlock {
        private final VoxelShape[] shapes; private final boolean horizontal;
        public AxisShaped(Properties p, VoxelShape[] s, boolean horizontal) { super(p); this.shapes = s; this.horizontal = horizontal; }
        @Override protected VoxelShape getShape(BlockState st, BlockGetter l, BlockPos p, CollisionContext c) { return shapes[st.getValue(AXIS).ordinal()]; }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
            if (!horizontal) return super.getStateForPlacement(c);
            return defaultBlockState().setValue(AXIS, c.getHorizontalDirection().getAxis());
        }
    }
    /** Painted road block: axis follows the way the builder looks (x or z). */
    public static final class Paint extends RotatedPillarBlock {
        public Paint(Properties p) { super(p); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
            return defaultBlockState().setValue(AXIS, c.getHorizontalDirection().getAxis());
        }
    }
    /** A block with a front (facing) and per-facing shapes. place: wall = front is the clicked wall face; look = front is where the builder looks. */
    public static final class Facing extends Block {
        public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
        private final VoxelShape[] shapes = new VoxelShape[4]; private final String place;
        public Facing(Properties p, double[][] north, String place) {
            super(p); this.place = place;
            for (int i = 0; i < 4; i++) shapes[i] = shape(turn(north, i));
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
        private static int idx(Direction d) { return switch (d) { case NORTH -> 0; case EAST -> 1; case SOUTH -> 2; default -> 3; }; }
        @Override protected VoxelShape getShape(BlockState st, BlockGetter l, BlockPos p, CollisionContext c) { return shapes[idx(st.getValue(FACING))]; }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
            Direction d;
            if (place.equals("wall") && c.getClickedFace().getAxis().isHorizontal()) d = c.getClickedFace();
            else if (place.equals("look")) d = c.getHorizontalDirection();
            else d = c.getHorizontalDirection().getOpposite();
            return defaultBlockState().setValue(FACING, d);
        }
        @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
        @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    }

    private static MapColor color(String mat) {
        return switch (mat) { case "metal" -> MapColor.METAL; case "wood" -> MapColor.WOOD; case "wool" -> MapColor.COLOR_YELLOW; case "glass" -> MapColor.NONE; default -> MapColor.STONE; };
    }
    private static SoundType sound(String n) {
        return switch (n) {
            case "metal" -> SoundType.METAL; case "glass" -> SoundType.GLASS; case "gravel" -> SoundType.GRAVEL; case "wood" -> SoundType.WOOD;
            case "wool" -> SoundType.WOOL; case "grass" -> SoundType.GRASS; default -> SoundType.STONE;
        };
    }
    private static boolean never(BlockState s, BlockGetter l, BlockPos p) { return false; }

    public static void init(IEventBus modBus) {
        JsonObject root;
        try (var r = new InputStreamReader(Kit.class.getResourceAsStream("/assets/indcomplex/kit_blocks.json"), StandardCharsets.UTF_8)) {
            root = JsonParser.parseReader(r).getAsJsonObject();
        } catch (Exception e) { IndComplex.LOG.error("kit: block list failed", e); return; }
        for (JsonElement je : root.getAsJsonArray("blocks")) {
            try { register(je.getAsJsonObject()); } catch (Exception e) { IndComplex.LOG.error("kit: block {} failed", je.getAsJsonObject().get("id"), e); }
        }
        Reg.TABS.register("building", () -> CreativeModeTab.builder()
                .title(Component.literal(root.get("tab").getAsString()))
                .icon(() -> { DeferredBlock<? extends Block> b = BLOCKS.get("roof_tile_terracotta"); return b != null && b.isBound() ? new ItemStack(b.get()) : new ItemStack(net.minecraft.world.item.Items.BRICKS); })
                .displayItems((params, out) -> { for (DeferredItem<?> i : ITEMS) out.accept(i.get()); })
                .build());
        IndComplex.LOG.info("kit: {} building blocks registered", BLOCKS.size());
    }

    private static void register(JsonObject b) {
        String id = b.get("id").getAsString(), type = b.get("type").getAsString(), mat = b.get("mat").getAsString(), render = b.get("render").getAsString();
        int light = b.get("light").getAsInt();
        boolean glass = mat.equals("glass");
        float hard = switch (mat) { case "metal" -> 3.0f; case "wood" -> 1.8f; case "wool" -> 0.8f; case "glass" -> 0.5f; default -> 1.8f; };
        float res = switch (mat) { case "metal" -> 6.0f; case "wood" -> 3.0f; case "wool" -> 0.8f; case "glass" -> 0.5f; default -> 6.0f; };
        BlockBehaviour.Properties pr = BlockBehaviour.Properties.of().mapColor(color(mat)).sound(sound(b.get("sound").getAsString())).strength(hard, res);
        if (light > 0) pr = pr.lightLevel(s -> light);
        if ((mat.equals("stone") || mat.equals("metal"))) pr = pr.requiresCorrectToolForDrops();
        boolean fullBox = b.has("shape") && b.getAsJsonArray("shape").size() == 1 && java.util.Arrays.equals(boxes(b.getAsJsonArray("shape"))[0], new double[]{0, 0, 0, 16, 16, 16});
        boolean open = !render.equals("solid") || type.equals("facing") || type.equals("plain") && !fullBox;
        if (open || type.equals("pane")) pr = pr.noOcclusion().isValidSpawn((s, l, p, e) -> false).isRedstoneConductor(Kit::never).isSuffocating(Kit::never).isViewBlocking(Kit::never);
        final BlockBehaviour.Properties props = pr;
        double[][] bx = b.has("shape") ? boxes(b.getAsJsonArray("shape")) : null;
        DeferredBlock<? extends Block> blk = switch (type) {
            case "cube" -> render.equals("solid") ? Reg.BLOCKS.register(id, () -> new Block(props)) : Reg.BLOCKS.register(id, () -> new TransparentBlock(props));
            case "paint" -> Reg.BLOCKS.register(id, () -> new Paint(props));
            case "pane" -> Reg.BLOCKS.register(id, () -> new IronBarsBlock(props));
            case "axis" -> {
                String base = b.get("base_axis").getAsString(); boolean hz = b.has("horizontal") && b.get("horizontal").getAsBoolean();
                VoxelShape[] sh = new VoxelShape[3];   // index = Direction.Axis ordinal: X, Y, Z
                if (base.equals("y")) { sh[1] = shape(bx); sh[0] = shape(swap(bx, 0, 1)); sh[2] = shape(swap(bx, 2, 1)); }
                else { sh[2] = shape(bx); sh[0] = shape(swap(bx, 0, 2)); sh[1] = shape(swap(bx, 1, 2)); }
                yield Reg.BLOCKS.register(id, () -> new AxisShaped(props, sh, hz));
            }
            case "facing" -> { final double[][] f = bx; final String pl = b.get("place").getAsString(); yield Reg.BLOCKS.register(id, () -> new Facing(props, f, pl)); }
            case "plain" -> { final VoxelShape s = shape(bx); yield Reg.BLOCKS.register(id, () -> new Shaped(props, s)); }
            default -> throw new IllegalArgumentException("kit type " + type);
        };
        add(id, blk, mat);
        for (JsonElement ve : b.getAsJsonArray("variants")) {
            String v = ve.getAsString(), vid = id + "_" + v;
            DeferredBlock<? extends Block> vb = switch (v) {
                case "slab" -> Reg.BLOCKS.register(vid, () -> new SlabBlock(props));
                case "stairs" -> Reg.BLOCKS.register(vid, () -> new StairBlock(blk.get().defaultBlockState(), props));
                case "wall" -> Reg.BLOCKS.register(vid, () -> new WallBlock(props));
                default -> throw new IllegalArgumentException("kit variant " + v);
            };
            add(vid, vb, mat);
        }
    }

    private static void add(String id, DeferredBlock<? extends Block> blk, String mat) {
        BLOCKS.put(id, blk);
        DeferredItem<?> it = Reg.ITEMS.registerSimpleBlockItem(id, blk);
        ITEMS.add(it);
        Shops.price(Reg.MODID + ":" + id, switch (mat) { case "metal" -> 6; case "wool" -> 3; case "glass" -> 5; default -> 4; }, Shops.BLOCK);
    }

    /** The block for an id, or null. */
    public static Block get(String id) {
        DeferredBlock<? extends Block> b = BLOCKS.get(id);
        return b == null || !b.isBound() ? null : b.get();
    }
}
