/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.site;

import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.SpaceData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.Predicate;

/** A facility piece: has a facing, and adds and removes itself from the site list, so pieces placed by a builder count too. */
public class PieceBlock extends Block implements EntityBlock, net.indcomplex.construct.SoldPiece {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** Set by the client: true when the piece there cannot be broken just now (so no break animation is shown). */
    public static volatile Predicate<BlockPos> clientHolds = p -> false;
    public final String piece;

    public PieceBlock(String piece, Properties p) {
        super(p);
        this.piece = piece;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(net.indcomplex.npclaunch.Company.OWNED, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, net.indcomplex.npclaunch.Company.OWNED); }
    /** An NPC company's piece yields nothing. */
    @Override protected java.util.List<net.minecraft.world.item.ItemStack> getDrops(BlockState s, net.minecraft.world.level.storage.loot.LootParams.Builder p) {
        return net.indcomplex.npclaunch.Company.owned(s) ? java.util.List.of() : super.getDrops(s, p);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PieceBE(pos, state); }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
        return PieceShapes.of(piece, s.getValue(FACING));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (net.indcomplex.npclaunch.Company.owned(state)) return;   // not a player site's piece: never in the space records
        if (level instanceof ServerLevel lv && lv == lv.getServer().overworld())
            SpaceData.get(lv.getServer()).addPiece(pos, piece, state.getValue(FACING), OwnerKey.of(lv, pos));
    }
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        if (!now.is(this) && level instanceof ServerLevel lv && lv == lv.getServer().overworld()) SpaceData.get(lv.getServer()).removePiece(pos);
        super.onRemove(state, level, pos, now, moving);
    }

    /** Says at once whether a tower section or catch arm counts, and why not. */
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity by, net.minecraft.world.item.ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (!(level instanceof ServerLevel lv) || lv != lv.getServer().overworld() || !(by instanceof ServerPlayer p)) return;
        String owner = OwnerKey.of(lv, pos);
        if (owner.isEmpty()) return;
        String s = Tower.placed(SpaceData.get(lv.getServer()), pos, owner);
        if (!s.isEmpty()) say(p, s);
    }

    // ------------------------------------------------------------------ a mount that holds a rocket
    private boolean holds(BlockGetter level, BlockPos pos) {
        if (piece.equals(net.indcomplex.space.Big.TOWER) || piece.equals(net.indcomplex.space.Big.ARM)) {
            if (level instanceof ServerLevel lv) return lv == lv.getServer().overworld() && inFlight(SpaceData.get(lv.getServer()), pos);
            return level instanceof Level l && l.isClientSide && clientHolds.test(pos);
        }
        if (!piece.equals("launch_mount")) return false;
        if (level instanceof ServerLevel lv)
            return lv == lv.getServer().overworld() && Assembly.holds(SpaceData.get(lv.getServer()), pos, OwnerKey.of(lv, pos));
        return level instanceof Level l && l.isClientSide && clientHolds.test(pos);
    }
    private boolean inFlight(SpaceData d, BlockPos pos) {
        var rec = d.piece(pos);
        if (rec == null) return false;
        for (var f : d.flights.values())
            if (f.owner.equals(rec.owner()) && TowerDamage.inUse(f, pos, piece.equals(net.indcomplex.space.Big.ARM))) return true;
        return false;
    }
    @Override protected float getDestroyProgress(BlockState s, Player player, BlockGetter level, BlockPos pos) {
        if (net.indcomplex.npclaunch.Company.owned(s) && !player.isCreative()) return 0;
        return holds(level, pos) ? 0 : super.getDestroyProgress(s, player, level, pos);
    }
    @Override public boolean onDestroyedByPlayer(BlockState s, Level level, BlockPos pos, Player player, boolean willHarvest, FluidState fluid) {
        if (holds(level, pos)) {
            if (!level.isClientSide) player.displayClientMessage(Component.literal(piece.equals("launch_mount")
                    ? "This launch mount holds a rocket: open it and take the rocket apart first."
                    : "A rocket is flying from this tower: take it down when the flight is over."), true);
            return false;
        }
        return super.onDestroyedByPlayer(s, level, pos, player, willHarvest, fluid);
    }
    @Override public boolean canEntityDestroy(BlockState s, BlockGetter level, BlockPos pos, Entity entity) {
        return !holds(level, pos) && super.canEntityDestroy(s, level, pos, entity);
    }
    @Override public float getExplosionResistance(BlockState s, BlockGetter level, BlockPos pos, Explosion explosion) {
        return holds(level, pos) ? 3_600_000f : super.getExplosionResistance(s, level, pos, explosion);
    }

    // ------------------------------------------------------------------ right click
    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide || !(player instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
        if (net.indcomplex.npclaunch.Company.owned(s)) return InteractionResult.CONSUME;
        use(p, (ServerLevel) level, pos, piece);
        return InteractionResult.CONSUME;
    }

    /** A right click on a drawn part that lies outside the block (client/space/site/HullClient); the console's own click never comes here. */
    static void useDrawn(ServerPlayer p, BlockPos pos) {
        ServerLevel lv = p.serverLevel();
        if (lv != p.server.overworld() || !lv.isLoaded(pos) || p.blockPosition().atY(pos.getY()).distSqr(pos) > 16 * 16 || Math.abs(p.getY() - pos.getY()) > 90) return;
        BlockState s = lv.getBlockState(pos);
        if (!(s.getBlock() instanceof PieceBlock b) || net.indcomplex.npclaunch.Company.owned(s)) return;
        if (b.piece.equals("flight_console")) net.indcomplex.space.console.ConsoleServer.open(p, pos, "fleet");
        else use(p, lv, pos, b.piece);
    }

    private static void use(ServerPlayer p, ServerLevel level, BlockPos pos, String piece) {
        switch (piece) {
            case "launch_mount", "flame_deflector" -> MountMenu.handle(p, pos, "open", new net.minecraft.nbt.CompoundTag());
            case "tower_section", "catch_arm" -> say(p, Tower.placed(SpaceData.get(p.server), pos, OwnerKey.of(level, pos)));
            case "flight_console" -> { }   // the console screen is opened by the console code
            case "landing_pad" -> say(p, "Landing Pad: it serves your Launch Mounts " + SiteNumbers.PAD_MIN + " to " + SiteNumbers.PAD_MAX + " blocks away.");
            case "tracking_dish" -> say(p, "Tracking Dish: a Heron needs one within " + SiteNumbers.RANGE + " blocks of its Launch Mount.");
            default -> say(p, "Propellant Tank: a Heron needs one within " + SiteNumbers.RANGE + " blocks of its mount; a test site needs one too.");
        }
    }
    private static void say(ServerPlayer p, String s) { p.displayClientMessage(Component.literal(s), true); }
}
