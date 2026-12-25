/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moonbase;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * A space station module: a pressurised cylinder with solar wings, set down in front of you. It goes up only where
 * every spot is free, gives air on the moon, and packs back into the item (sneak and right-click its core).
 */
public class StationItem extends Item {
    public static final int LENGTH = 9;
    public StationItem(Properties p) { super(p); }

    /** the blocks of a module whose near end is at o (floor centre), running toward f */
    static List<ModulePlans.Piece> pieces(BlockPos o, Direction f) {
        List<ModulePlans.Piece> out = new ArrayList<>();
        Direction r = f.getClockWise();
        for (int a = 0; a < LENGTH; a++) {
            for (int x = -2; x <= 2; x++) for (int y = 0; y <= 4; y++) {
                if (Math.abs(x) == 2 && (y == 0 || y == 4)) continue;
                boolean cap = a == 0 || a == LENGTH - 1;
                boolean skin = cap || y == 0 || y == 4 || Math.abs(x) == 2 || Math.abs(x) == 2 && (y == 1 || y == 3);
                if (!skin) continue;
                BlockState s = Moonbase.HULL.get().defaultBlockState();
                if (a == 0 && x == 0 && (y == 1 || y == 2)) s = Moonbase.AIRLOCK.get().defaultBlockState();
                else if (!cap && Math.abs(x) == 2 && y == 2 && a % 2 == 0) s = Moonbase.WINDOW.get().defaultBlockState();
                else if (!cap && x == 0 && y == 4 && a % 3 == 2) s = Moonbase.LAMP.get().defaultBlockState();
                out.add(new ModulePlans.Piece(o.relative(f, a).relative(r, x).above(y), s));
            }
            if (a >= 3 && a <= 5) for (int x = 3; x <= 5; x++) for (int side : new int[]{-1, 1})
                out.add(new ModulePlans.Piece(o.relative(f, a).relative(r, side * x).above(2), Moonbase.SOLAR.get().defaultBlockState()));
        }
        out.add(new ModulePlans.Piece(core(o, f), Moonbase.STATION_CORE.get().defaultBlockState()));
        return out;
    }
    static BlockPos core(BlockPos o, Direction f) { return o.relative(f, LENGTH - 2).above(); }

    static ListTag rooms(BaseData d) { return Base.list(d.rooms(), "list"); }

    /** true inside a module set down in this dimension */
    static boolean inside(ServerLevel lv, BlockPos p) {
        for (Tag t : rooms(BaseData.get(lv.getServer()))) {
            CompoundTag m = (CompoundTag) t;
            if (!m.getString("dim").equals(lv.dimension().location().toString())) continue;
            BlockPos o = BlockPos.of(m.getLong("o"));
            Direction f = Direction.from2DDataValue(m.getInt("f"));
            int dx = p.getX() - o.getX(), dz = p.getZ() - o.getZ(), dy = p.getY() - o.getY();
            int a = dx * f.getStepX() + dz * f.getStepZ(), x = dx * f.getClockWise().getStepX() + dz * f.getClockWise().getStepZ();
            if (a >= 1 && a <= LENGTH - 2 && Math.abs(x) <= 1 && dy >= 1 && dy <= 3) return true;
        }
        return false;
    }

    /** null = it went up; otherwise why not, with nothing changed */
    static String setUp(ServerLevel lv, BlockPos o, Direction f, java.util.UUID who) {
        List<ModulePlans.Piece> all = pieces(o, f);
        for (ModulePlans.Piece p : all)
            if (lv.isOutsideBuildHeight(p.at()) || !lv.getBlockState(p.at()).canBeReplaced() || !lv.getFluidState(p.at()).isEmpty())
                return "No room: something is in the way at " + p.at().getX() + " " + p.at().getY() + " " + p.at().getZ() + ".";
        // the hollow inside must be empty too
        for (int a = 1; a < LENGTH - 1; a++) for (int x = -1; x <= 1; x++) for (int y = 1; y <= 3; y++) {
            BlockPos p = o.relative(f, a).relative(f.getClockWise(), x).above(y);
            if (!lv.getBlockState(p).canBeReplaced()) return "No room: something is inside the space it needs.";
        }
        for (ModulePlans.Piece p : all) lv.setBlock(p.at(), p.state(), 2);
        BaseData d = BaseData.get(lv.getServer());
        CompoundTag m = new CompoundTag();
        m.putString("dim", lv.dimension().location().toString());
        m.putLong("o", o.asLong());
        m.putInt("f", f.get2DDataValue());
        m.putUUID("who", who);
        rooms(d).add(m);
        d.setDirty();
        return null;
    }

    /** takes the module at this core down; the item comes back only for a recorded module, so only once */
    static boolean packUp(ServerLevel lv, BlockPos at, ServerPlayer p) {
        BaseData d = BaseData.get(lv.getServer());
        ListTag all = rooms(d);
        for (int i = 0; i < all.size(); i++) {
            CompoundTag m = all.getCompound(i);
            BlockPos o = BlockPos.of(m.getLong("o"));
            Direction f = Direction.from2DDataValue(m.getInt("f"));
            if (!m.getString("dim").equals(lv.dimension().location().toString()) || !core(o, f).equals(at)) continue;
            java.util.UUID who = m.getUUID("who");
            var land = lv == lv.getServer().overworld() ? net.indcomplex.property.PropertyData.get(lv).claimAt(at.getX(), at.getZ()) : null;
            if (p != null && !p.getUUID().equals(who) && !(land != null && p.getUUID().equals(land.owner)) && !p.hasPermissions(2)) {
                p.displayClientMessage(Component.literal("Only whoever set it up, or the owner of this land, can pack it."), true);
                return false;
            }
            for (ModulePlans.Piece pc : pieces(o, f)) if (lv.getBlockState(pc.at()).is(pc.state().getBlock())) lv.setBlock(pc.at(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            all.remove(i);
            d.setDirty();
            if (p != null) {
                // the module goes back to whoever set it up, now or at their next login
                net.indcomplex.business.Business.handTo(lv.getServer(), who, new ItemStack(Moonbase.STATION.get()));
                if (!p.getUUID().equals(who)) p.displayClientMessage(Component.literal("Packed up. The module went back to whoever set it up."), true);
            }
            return true;
        }
        return false;
    }

    @Override public InteractionResult useOn(UseOnContext c) {
        if (!(c.getLevel() instanceof ServerLevel lv) || !(c.getPlayer() instanceof ServerPlayer p)) return InteractionResult.sidedSuccess(c.getLevel().isClientSide);
        if (!Moonbase.on()) { p.displayClientMessage(Component.literal(Moonbase.OFF), true); return InteractionResult.FAIL; }
        Direction f = p.getDirection();
        BlockPos o = c.getClickedPos().above().relative(f);
        // every corner of it must be yours to build on
        for (ModulePlans.Piece pc : pieces(o, f))
            if (!lv.mayInteract(p, pc.at()) || !p.mayUseItemAt(pc.at(), Direction.UP, c.getItemInHand()) || !net.indcomplex.property.Protection.canBuild(p, pc.at())) {
                p.displayClientMessage(Component.literal("You can't build on all of that ground."), true);
                return InteractionResult.FAIL;
            }
        String no = setUp(lv, o, f, p.getUUID());
        if (no != null) { p.displayClientMessage(Component.literal(no), true); return InteractionResult.FAIL; }
        if (!p.getAbilities().instabuild) c.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }
}
