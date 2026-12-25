/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class OilPlantBlocks {
    private OilPlantBlocks() {}

    private static InteractionResult use(Level level, BlockPos pos, Player player) {
        if (player instanceof ServerPlayer sp) OilPlant.click(sp, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Status lamp on the post at the front left of a marked spot: dark, green working, yellow waiting, red off. */
    public static final class Lamp extends Block {
        public static final IntegerProperty LAMP = IntegerProperty.create("lamp", 0, 3);
        private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 13, 12);

        public Lamp(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(LAMP, 0)); }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(LAMP); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult h) { return use(l, p, pl); }
    }

    /** A drum waiting in the barrel depot. Only a picture of the depot count: no item, cannot be broken. */
    public static final class DepotDrum extends Block {
        public static final IntegerProperty PRODUCT = IntegerProperty.create("product", 0, 4);
        private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 16, 14);

        public DepotDrum(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(PRODUCT, 0)); }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(PRODUCT); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
    }

    /** Where barrels are emptied into the tanks by hand. */
    public static final class Intake extends Block {
        public Intake(Properties p) { super(p); }

        @Override protected ItemInteractionResult useItemOn(ItemStack held, BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (player instanceof ServerPlayer sp) {
                OilPlots.Plot plot = OilPlots.at(pos.getX(), pos.getZ());
                RefinerySite site = plot == null ? null : OilSites.get(sp.server).sites.get(plot.id());
                OilPlant.say(sp, site == null || !OilStaff.member(sp, site) ? "That is not your refinery." : OilUnits.pour(sp, site, held));
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** collar colour of a pipe: 0 plain, 1 refined oil, 2 gasoline, 3 diesel, 4 jet fuel */
    public static final IntegerProperty LINE = IntegerProperty.create("product", 0, 4);

    /** A plant line the builders run between the spots and the pipe racks. Only a picture: nothing flows through the block. */
    public static final class Pipe extends net.minecraft.world.level.block.RotatedPillarBlock {
        public Pipe(Properties p) { super(p); registerDefaultState(defaultBlockState().setValue(LINE, 0)); }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { super.createBlockStateDefinition(b); b.add(LINE); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
            return switch (s.getValue(AXIS)) {
                case X -> Block.box(0, 4, 4, 16, 12, 12);
                case Z -> Block.box(4, 4, 0, 12, 12, 16);
                default -> Block.box(4, 0, 4, 12, 16, 12);
            };
        }
    }

    /** A bend or branch of a plant line. */
    public static final class Joint extends Block {
        public Joint(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(LINE, 0)); }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(LINE); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Block.box(3, 3, 3, 13, 13, 13); }
    }

    private abstract static class Hidden extends Block {
        Hidden(Properties p) { super(p); }
        @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.INVISIBLE; }
        @Override protected VoxelShape getVisualShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.empty(); }
        @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
        @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult h) { return use(l, p, pl); }
    }

    /** A solid cell of a unit's or tank's body. */
    public static final class Part extends Hidden {
        public Part(Properties p) { super(p); }
    }

    /** The one block that draws a unit or a tank. It removes itself when the record no longer has it (plot sold, unit taken while unloaded). */
    public static final class Core extends Hidden implements EntityBlock {
        public Core(Properties p) { super(p); }

        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new CoreBE(pos, state); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Block.box(0, 0, 0, 16, 16, 16); }

        @Override protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) {
            if (!level.isClientSide) level.scheduleTick(pos, this, 100);
        }

        @Override protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource r) {
            level.scheduleTick(pos, this, 100);
            OilPlots.Plot plot = OilPlots.at(pos.getX(), pos.getZ());
            OilPlots.Spot spot = plot == null ? null : OilUnits.spotAt(plot, pos.getX(), pos.getZ());
            if (spot == null) return;                                   // a test or a picture build: leave it
            RefinerySite site = OilSites.get(level.getServer()).sites.get(plot.id());
            boolean keep = site != null && (spot.kind() == UnitKind.TANK
                    ? site.tanks.containsKey(Integer.parseInt(spot.id().substring(4)) - 1) : site.units.containsKey(spot.id()));
            if (keep) OilPlant.sync(level, site);
            else {
                OilPlant.clear(level, plot, spot, pos.getY() - 1);
                if (site == null) OilPlantData.get(level.getServer()).forget(plot.id());   // sold: the next owner starts fresh
            }
        }
    }

    /** What the client needs to draw: kind, size, turn, state, tank product and level. Never stock of its own. */
    public static final class CoreBE extends BlockEntity {
        public String plot = "", spot = "";
        public UnitKind kind = UnitKind.TANK;
        public int rot, w = 15, d = 15, h = 13, state;
        /** -1 = a unit */
        public int product = -1;
        public float level;
        /** building look of the site: the trim colour of a tank */
        public String look = "steelworks";
        /** game time of the last word from the site: a site that stops (switched off, or offline share 0) has dark lamps */
        public long seen;
        /** client only: the fill level drawn, easing to the real one */
        public float shown = -1;

        public CoreBE(BlockPos pos, BlockState s) { super(OilPlant.CORE_BE.get(), pos, s); }

        void show(String plotId, OilPlots.Spot s, int turn, Product holds, float fill, OilUnits.State st, long now, String style) {
            int pr = holds == null ? -1 : holds.ordinal();
            boolean same = plot.equals(plotId) && spot.equals(s.id()) && state == st.ordinal() && product == pr && Math.abs(level - fill) < 0.002f && look.equals(style)
                    && (now < 0 ? seen == -100_000 : now - seen < 300);
            if (same) return;
            plot = plotId; spot = s.id(); kind = s.kind(); rot = turn; w = s.w(); d = s.d(); h = s.h();
            product = pr; level = fill; state = st.ordinal(); look = style;
            seen = now < 0 ? -100_000 : now;   // nobody there: already stale, so the unit stands with dark lamps
            setChanged();
            if (getLevel() != null) getLevel().sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 2);
        }

        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
            super.saveAdditional(t, r);
            t.putString("plot", plot); t.putString("spot", spot); t.putString("kind", kind.name());
            t.putInt("rot", rot); t.putInt("w", w); t.putInt("d", d); t.putInt("h", h);
            t.putInt("product", product); t.putFloat("level", level); t.putInt("state", state); t.putLong("seen", seen); t.putString("look", look);
        }

        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
            super.loadAdditional(t, r);
            plot = t.getString("plot"); spot = t.getString("spot");
            for (UnitKind k : UnitKind.values()) if (k.name().equals(t.getString("kind"))) kind = k;
            rot = t.getInt("rot");
            if (t.contains("w")) { w = t.getInt("w"); d = t.getInt("d"); h = t.getInt("h"); }
            product = t.contains("product") ? t.getInt("product") : -1;
            level = t.getFloat("level"); state = t.getInt("state"); seen = t.getLong("seen");
            if (t.contains("look")) look = t.getString("look");
        }

        @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveWithoutMetadata(r); }
        @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    }
}
