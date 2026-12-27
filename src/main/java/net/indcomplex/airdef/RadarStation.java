/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.property.Claim;
import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class RadarStation {
    private RadarStation() {}
    public static final String LANE = "radarstation", OFF_TEXT = "Radar stations are switched off on this server right now.";
    public static final int RANGE = 1600, LINK = 640;

    /** set by the self-check only */
    static boolean testOff;
    static Boolean testCrew;
    static boolean testNoCrews;
    /** With crews switched off on this server nobody can be hired, so the station works without one. */
    public static boolean crewNeeded() { return !testNoCrews && net.indcomplex.milbase.MilBase.on(); }
    public static boolean on() { return !testOff && net.indcomplex.core.Lanes.on(LANE); }

    public static final EnumProperty<RadarForm> FORM = EnumProperty.create("form", RadarForm.class);
    private static BlockBehaviour.Properties props() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 1200f).sound(SoundType.METAL).noOcclusion().noLootTable().dynamicShape()
                .pushReaction(PushReaction.BLOCK).isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false).isValidSpawn((s, l, p, e) -> false).isRedstoneConductor((s, l, p) -> false);
    }
    public static final DeferredBlock<Core> CORE = Reg.BLOCKS.register("radar_core", () -> new Core(props().lightLevel(s -> 7)));
    public static final DeferredBlock<Shell> SHELL = Reg.BLOCKS.register("radar_shell", () -> new Shell(props().randomTicks()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BE>> BE_TYPE = Reg.BLOCK_ENTITIES.register("radar_core",
            () -> BlockEntityType.Builder.of(BE::new, CORE.get()).build(null));

    static void init() {   // loads this class before the registries fill
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload e) -> { if (e.getLevel() instanceof Level l) RadarForm.forget(l); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { SURE.clear(); testOff = testNoCrews = false; testCrew = null; });
        RadarStationCheck.register();
    }

    /** A paid radar operator of this owner sits at a control station: in the station's own operations room or in the command center. */
    static boolean crew(ServerLevel lv, String holder) { return testCrew != null ? testCrew : !crewNeeded() || net.indcomplex.milbase.CrewLink.radarCrew(lv, holder); }

    /** "" = ready to look; else what is wrong, before power and crew: walls that are not there. */
    static boolean whole(ServerLevel lv, BlockPos core) { return lv.getBlockEntity(core) instanceof BE b && b.bands >= b.form().data().bands.length; }

    // ------------------------------------------------------------------ the wall cells
    public static final class Shell extends Block {
        Shell(Properties p) { super(p); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return RadarForm.shape(l, p); }
        @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.INVISIBLE; }
        @Override protected int getLightBlock(BlockState s, BlockGetter l, BlockPos p) { return 15; }
        @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return false; }
        @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
        @Override protected boolean isPathfindable(BlockState s, PathComputationType t) { return false; }
        /** Its station is gone (a world edit, an old copy): nobody could see or break it, so it goes too. */
        @Override protected void randomTick(BlockState s, ServerLevel lv, BlockPos p, RandomSource r) {
            if (RadarForm.at(lv, p) != null) return;
            for (int x = -48; x <= 48; x += 16) for (int z = -48; z <= 48; z += 16) if (!ChunkGate.has(lv, p.offset(x, 0, z))) return;
            lv.removeBlock(p, false);
        }
    }

    // ------------------------------------------------------------------ the radar itself
    private static final Map<UUID, long[]> SURE = new HashMap<>();
    public static final class Core extends HorizontalDirectionalBlock implements EntityBlock {
        Core(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(FORM, RadarForm.PYRAMID)); }
        @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return MapCodec.unit(() -> this); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, FORM); }
        @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
        @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
        @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.ENTITYBLOCK_ANIMATED; }
        @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
        @Override protected boolean isPathfindable(BlockState s, PathComputationType t) { return false; }
        @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new BE(p, s); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l.isClientSide ? null : (lv, p, st, be) -> { if (be instanceof BE b) b.serverTick((ServerLevel) lv); };
        }
        @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState now, boolean moved) {
            boolean gone = !s.is(now.getBlock());
            if (gone && l instanceof ServerLevel lv) {
                AirDefServer.removed(l, p);
                clear(lv, new RadarForm.Stand(p.immutable(), s.getValue(FORM), s.getValue(FACING)));
            }
            super.onRemove(s, l, p, now, moved);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player by, BlockHitResult hit) {
            if (by instanceof ServerPlayer sp) { if (sp.isShiftKeyDown()) down(sp, p); else AirDefServer.useUnit(sp, p); }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }
    /** Takes this station's walls away, nothing else. */
    private static void clear(ServerLevel lv, RadarForm.Stand s) {
        for (long k : s.form().data().cells.keySet()) {
            BlockPos q = s.cell(BlockPos.of(k));
            if (ChunkGate.has(lv, q) && lv.getBlockState(q).is(SHELL.get())) lv.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
        }
    }
    /** Sneak and right-click twice: nothing in the station can be broken by hand, so this is how its owner takes it down. */
    private static void down(ServerPlayer p, BlockPos at) {
        ServerLevel lv = p.serverLevel();
        String said = take(p, at, lv.getGameTime());
        p.displayClientMessage(Component.literal(said), false);
    }
    static String take(ServerPlayer p, BlockPos at, long now) {
        ServerLevel lv = p.serverLevel();
        Claim c = net.indcomplex.command.Site.claimAt(lv, at.getX(), at.getZ());
        if (c == null || !AirDefServer.user(p.getUUID(), net.indcomplex.command.Site.holding(c)) || !net.indcomplex.ship.heli.Heli.boss(p, c)) return "Only the owner can take the radar station down.";
        long[] w = SURE.get(p.getUUID());
        if (w == null || w[0] != at.asLong() || now > w[1] || now < w[2]) {
            SURE.put(p.getUUID(), new long[]{at.asLong(), now + 200, now});
            return "This takes the whole radar station down for good. You get no money back. Sneak and right-click again within 10 seconds to do it.";
        }
        SURE.remove(p.getUUID());
        lv.removeBlock(at, false);
        return "The radar station is down. Floors, inside walls and furniture stay: you can break them by hand.";
    }

    public static final class BE extends BlockEntity {
        public AirTypes.State state = AirTypes.State.ASLEEP;
        /** how many courses of the walls stand, from below */
        public int bands;
        private int age;
        public BE(BlockPos p, BlockState s) { super(BE_TYPE.get(), p, s); }
        public RadarForm form() { return getBlockState().getValue(FORM); }
        public Direction facing() { return getBlockState().getValue(HorizontalDirectionalBlock.FACING); }
        private void sign() { if (level != null) RadarForm.stands(level, new RadarForm.Stand(worldPosition.immutable(), form(), facing())); }
        @Override public void setLevel(Level l) { super.setLevel(l); sign(); }
        @Override public void clearRemoved() { super.clearRemoved(); sign(); }
        @Override public void setRemoved() { if (level != null) RadarForm.gone(level, worldPosition); super.setRemoved(); }
        @Override public void onChunkUnloaded() { if (level != null) RadarForm.gone(level, worldPosition); super.onChunkUnloaded(); }

        void serverTick(ServerLevel lv) {
            if (age++ % 20 != 0) return;
            int all = form().data().bands.length;
            if (bands < all || age % 200 == 1) {
                RadarForm.Stand s = new RadarForm.Stand(worldPosition, form(), facing());
                int n = 0;
                loop: for (var top : form().data().tops) {
                    for (BlockPos o : top) {
                        BlockPos q = s.cell(o);
                        if (!ChunkGate.has(lv, q)) return;   // not all of it is here: keep what is known
                        if (!lv.getBlockState(q).is(SHELL.get())) break loop;
                    }
                    n++;
                }
                if (n != bands) { bands = n; sync(); }
            }
            if (bands >= all) AirDefServer.added(lv, worldPosition, AirTypes.Unit.STATION);
        }
        void show(AirTypes.State now) { if (now != state) { state = now; sync(); } }
        private void sync() { setChanged(); if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2); }

        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) { super.saveAdditional(t, r); t.putInt("b", bands); }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { super.loadAdditional(t, r); bands = t.getInt("b"); if (t.contains("s")) state = AirTypes.at(AirTypes.State.values(), t.getInt("s")); }
        @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { CompoundTag t = new CompoundTag(); t.putInt("b", bands); t.putInt("s", state.ordinal()); return t; }
        @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    }
}
