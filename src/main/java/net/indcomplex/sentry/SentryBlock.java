/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.sentry;

import net.indcomplex.printing.Printing;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** One block for every sentry kind; the two gun turrets fill the cells round it with {@link GunPart}. The turret is drawn by a block entity renderer. Health = the block's hardness: anyone can break it, only the owner picks it up with its ammo. */
public final class SentryBlock extends Block implements EntityBlock {
    public final Sentry.Kind kind;
    public static final net.minecraft.world.level.block.state.properties.EnumProperty<GunFit> FIT = net.minecraft.world.level.block.state.properties.EnumProperty.create("fit", GunFit.class);
    public SentryBlock(Sentry.Kind k, Properties p) { super(p); kind = k; registerDefaultState(defaultBlockState().setValue(FIT, GunFit.SMALL)); }
    @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) { b.add(FIT); }
    /** 043: the 5-inch turret is not put down where it has no room; the 50 mm then starts on its small mount. */
    @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext c) {
        if (kind.isFive()) {
            String no = GunRoom.why(c.getLevel(), c.getClickedPos(), GunRoom.Form.FIVE, c.getPlayer() == null ? null : c.getPlayer().getUUID(), true);
            if (!no.isEmpty()) { if (c.getPlayer() instanceof ServerPlayer p) p.displayClientMessage(Component.literal("No room for the turret: " + no + "."), true); return null; }
        }
        return super.getStateForPlacement(c);
    }

    @Override public RenderShape getRenderShape(BlockState s) { return RenderShape.ENTITYBLOCK_ANIMATED; }
    @Override public VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) {
        GunRoom.Form f = GunRoom.form(kind, s.getValue(FIT));
        if (f != null) return f.cell(0, 0, 0);
        return !kind.isLight() && !kind.isRobot() ? Shapes.box(0.12, 0, 0.12, 0.88, 1.0, 0.88) : Shapes.box(0.2, 0, 0.2, 0.8, 0.9, 0.8);
    }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new SentryBE(p, s); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        if (l.isClientSide) return (lv, pos, st, be) -> { if (be instanceof SentryBE sb) sb.clientTick(); };
        return (lv, pos, st, be) -> { if (be instanceof SentryBE sb) sb.serverTick((ServerLevel) lv); };
    }

    @Override public void setPlacedBy(Level l, BlockPos pos, BlockState s, LivingEntity who, ItemStack st) {
        if (!l.isClientSide && who instanceof ServerPlayer p && l.getBlockEntity(pos) instanceof SentryBE be) {
            be.setOwner(p);
            be.defenseOrigin = net.indcomplex.defense.industry.DefenseOrigin.originOf(st);
            be.facing(p.getYRot());
            be.fitNow();
            boolean ok = be.onOwnProperty((ServerLevel) l);
            p.displayClientMessage(Component.literal(ok ? kind.title + " placed on your property. Right-click it to load ammo and pick a mode."
                    : kind.title + " placed outside your property: it will only shoot hostile mobs."), true);
        }
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player pl, BlockHitResult hit) {
        if (l.isClientSide) return InteractionResult.SUCCESS;
        if (!(pl instanceof ServerPlayer sp) || !(l.getBlockEntity(pos) instanceof SentryBE be)) return InteractionResult.PASS;
        if (sp.isShiftKeyDown()) {
            if (!be.isOwner(sp)) { sp.displayClientMessage(Component.literal("Only " + be.ownerName + " can pick this sentry up (or break it)."), true); return InteractionResult.CONSUME; }
            be.pickUp(sp);
            return InteractionResult.CONSUME;
        }
        if (!be.canOpen(sp)) { sp.displayClientMessage(Component.literal("This sentry belongs to " + be.ownerName + "."), true); return InteractionResult.CONSUME; }
        sp.openMenu(be, buf -> { buf.writeBlockPos(pos); buf.writeInt(kind.ordinal()); buf.writeBoolean(be.isOwner(sp)); });
        SentryNet.sendFriends(sp, be);
        if (kind.isBofors() && s.getValue(FIT) == GunFit.SMALL) sp.displayClientMessage(Component.literal("This turret stands on its small mount: " + be.small() + ". It shoots just as well."), false);
        return InteractionResult.CONSUME;
    }

    @Override public BlockState playerWillDestroy(Level l, BlockPos pos, BlockState s, Player p) {
        if (!l.isClientSide && l.getBlockEntity(pos) instanceof SentryBE be) be.noDrop = p.isCreative();
        return super.playerWillDestroy(l, pos, s, p);
    }

    /** Broken (or blown up): the turret item and its ammo spill out. Picked-up sentries already gave both to the owner. */
    @Override protected void onRemove(BlockState s, Level l, BlockPos pos, BlockState n, boolean moved) {
        if (!s.is(n.getBlock()) && !l.isClientSide && l.getBlockEntity(pos) instanceof SentryBE be && !be.noDrop) {
            net.minecraft.world.Containers.dropItemStack(l, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, be.itemFor());
            for (ItemStack a : be.ammoStacks())
                net.minecraft.world.Containers.dropItemStack(l, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, a);
        }
        super.onRemove(s, l, pos, n, moved);
        GunRoom.Form f = GunRoom.form(kind, s.getValue(FIT));
        if (f != null && !l.isClientSide && !s.is(n.getBlock())) GunRoom.clear(l, pos, f);
    }
}
