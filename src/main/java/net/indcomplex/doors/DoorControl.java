/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.doors;

import net.indcomplex.business.Business;
import net.indcomplex.property.Claim;
import net.indcomplex.property.Property;
import net.indcomplex.property.PropertyData;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

/** Who may move a door, moving it, and not squashing anything. Server side. */
public final class DoorControl {
    private DoorControl() {}
    static final int STEP_TICKS = 6;           // one lift step; a whole run is 24 ticks = 1.2 s
    private static boolean breaking;

    // ------------------------------------------------------------------ rights

    /** Claim rules inside a claim (unsold = everybody); outside, the placer. A door nobody placed (world, town) is open for all. */
    public static java.util.function.BiPredicate<ServerLevel, BlockPos> HELD = (l, p) -> false;

    public static boolean mayUse(ServerLevel lv, Door d, UUID who, boolean admin) {
        if (admin) return true;
        if (HELD.test(lv, d.origin())) return false;
        if (lv.dimension() == Level.OVERWORLD) {
            PropertyData pd = PropertyData.get(lv.getServer().overworld());
            Claim c = pd.claimAt(d.origin().getX(), d.origin().getZ());
            if (c != null) return c.owner == null || c.isMember(who);
            if (pd.inPark(d.origin().getX(), d.origin().getZ())) return true;
        }
        DoorData data = DoorData.get(lv);
        boolean owned = false;
        for (BlockPos p : d.cells()) {
            UUID o = data.owner(p);
            if (o == null) continue;
            if (o.equals(who) || who != null && Business.canUse(who, o)) return true;
            owned = true;
        }
        return !owned;
    }

    public static boolean mayUse(ServerPlayer p, Door d) { return mayUse(p.serverLevel(), d, p.getUUID(), Property.admin(p)); }

    /** Standing behind the door, within its width: you may always let yourself out. */
    static boolean insideOf(Door d, Entity e) {
        double side = d.side(e.getX(), e.getZ());
        if (side > -0.05 || side < -6) return false;
        AABB b = d.bounds();
        boolean alongX = d.facing().getAxis() == Direction.Axis.Z;
        double across = alongX ? e.getX() : e.getZ(), lo = alongX ? b.minX : b.minZ, hi = alongX ? b.maxX : b.maxZ;
        return across >= lo && across <= hi && e.getY() >= b.minY - 1 && e.getY() < b.maxY;
    }

    // ------------------------------------------------------------------ moving

    public static boolean isOpenOrOpening(ServerLevel lv, Door d) {
        DoorData.Move m = DoorData.get(lv).moving.get(d.origin().asLong());
        return m != null ? m.to == 4 : d.lift(lv) == 4;
    }

    /** Opens a shut or closing door for a robot or worker going through, or extends an open passage timer; shuts again after 8 s. */
    public static void passage(ServerLevel lv, Door d) {
        DoorData data = DoorData.get(lv);
        long key = d.origin().asLong();
        DoorData.Move cur = data.moving.get(key);
        if (cur != null) {
            if (cur.to == 0) {
                move(lv, d, true);
                DoorData.Move m = data.moving.get(key);
                if (m != null) { m.closeAt = lv.getGameTime() + 24 + 160; data.setDirty(); }
            } else if (cur.from == cur.to && cur.to == 4) {
                cur.closeAt = Math.max(cur.closeAt, lv.getGameTime() + 160);
                data.setDirty();
            } else if (cur.to == 4 && cur.closeAt > 0) {
                cur.closeAt = Math.max(cur.closeAt, lv.getGameTime() + 24 + 160);
                data.setDirty();
            }
            return;
        }
        if (d.lift(lv) == 4) return;
        move(lv, d, true);
        DoorData.Move m = data.moving.get(key);
        if (m != null) { m.closeAt = lv.getGameTime() + 24 + 160; data.setDirty(); }
    }

    public static Component toggle(ServerLevel lv, Door d) { return move(lv, d, !isOpenOrOpening(lv, d)); }

    /** Start opening or closing. Returns a message when it can't. */
    public static Component move(ServerLevel lv, Door d, boolean open) {
        DoorData data = DoorData.get(lv);
        long key = d.origin().asLong();
        int lift = d.lift(lv), to = open ? 4 : 0;
        DoorData.Move old = data.moving.get(key);
        if (old != null && old.to == to) { old.closeAt = 0; return null; }
        if (old == null && lift == to) { setLift(lv, d, to); return null; }   // evens out a door with mixed panels
        if (!open && blocked(lv, d)) return Component.literal("Something is in the way.");
        data.moving.put(key, new DoorData.Move(lift, to));
        data.setDirty();
        setLift(lv, d, lift);
        start(lv, d, lift, to);
        lv.scheduleTick(d.origin(), lv.getBlockState(d.origin()).getBlock(), 2);
        return null;
    }

    private static void start(ServerLevel lv, Door d, int from, int to) {
        PacketDistributor.sendToPlayersTrackingChunk(lv, new net.minecraft.world.level.ChunkPos(d.origin()),
                new DoorNet.Anim(d.origin(), d.facing().get2DDataValue(), d.width(), d.height(), from / 4f, to / 4f, Math.abs(to - from) * STEP_TICKS));
        sound(lv, d, SoundEvents.IRON_TRAPDOOR_OPEN, 0.7f, 0.6f);
    }

    private static void sound(ServerLevel lv, Door d, net.minecraft.sounds.SoundEvent s, float vol, float pitch) {
        Vec3 c = d.bounds().getCenter();
        lv.playSound(null, c.x, c.y, c.z, s, SoundSource.BLOCKS, vol, pitch);
    }

    /** Same state change for every panel. Flag 2 + 16: tell clients, no neighbour updates (and the shape of the light stays the same). */
    static void setLift(ServerLevel lv, Door d, int lift) {
        for (BlockPos p : d.cells()) {
            BlockState s = lv.getBlockState(p);
            if (GarageDoors.isPanel(s.getBlock()) && s.getValue(DoorPanelBlock.LIFT) != lift)
                lv.setBlock(p, s.setValue(DoorPanelBlock.LIFT, lift), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    /** Somebody or something in the way of the curtain. */
    static boolean blocked(ServerLevel lv, Door d) {
        AABB slab = d.swept(0.15, 0.4), wide = d.swept(1.6, 1.8);
        for (Entity e : lv.getEntities((Entity) null, wide, x -> x.isAlive() && !x.isSpectator())) {
            if (e instanceof VehicleBase v) {
                // vehicle boxes are square; long ones stick out of them front and back
                if (v.getBoundingBox().inflate(0.9).intersects(slab)) return true;
            } else if ((e instanceof LivingEntity || e instanceof ItemEntity || e.canBeCollidedWith() || e.isPushable() || e instanceof net.neoforged.neoforge.entity.PartEntity<?>)
                    && e.getBoundingBox().intersects(slab)) return true;
        }
        return false;
    }

    static void tick(ServerLevel lv, BlockPos pos) {
        DoorData data = DoorData.get(lv);
        DoorData.Move m = data.moving.get(pos.asLong());
        if (m == null) return;
        Door d = Door.find(lv, pos);
        if (d == null) { data.moving.remove(pos.asLong()); data.setDirty(); return; }
        Block block = lv.getBlockState(pos).getBlock();
        if (m.from == m.to) {   // waiting to shut again
            if (lv.getGameTime() < m.closeAt) { lv.scheduleTick(pos, block, 10); return; }
            data.moving.remove(pos.asLong()); data.setDirty();
            if (move(lv, d, false) != null) wait(lv, d, 40);
            return;
        }
        if (m.to < m.from && blocked(lv, d)) {
            int now = d.lift(lv);
            DoorData.Move back = new DoorData.Move(now, 4);
            data.moving.put(pos.asLong(), back);
            data.setDirty();
            start(lv, d, now, 4);
            lv.scheduleTick(pos, block, 2);
            return;
        }
        m.t += 2;
        int steps = Math.min(Math.abs(m.to - m.from), m.t / STEP_TICKS);
        int lift = m.from + Integer.signum(m.to - m.from) * steps;
        data.setDirty();
        if (lift != d.lift(lv)) {
            setLift(lv, d, lift);
            sound(lv, d, SoundEvents.CHAIN_STEP, 0.8f, 0.55f);
        }
        if (lift == m.to) {
            sound(lv, d, m.to == 0 ? SoundEvents.IRON_DOOR_CLOSE : SoundEvents.IRON_TRAPDOOR_CLOSE, 0.6f, 0.6f);
            long closeAt = m.closeAt;
            data.moving.remove(pos.asLong());
            if (closeAt > 0 && m.to == 4) wait(lv, d, (int) Math.max(1, closeAt - lv.getGameTime()));
            return;
        }
        lv.scheduleTick(pos, block, 2);
    }

    /** Stay open for a while, then close. */
    static void wait(ServerLevel lv, Door d, int ticks) {
        DoorData data = DoorData.get(lv);
        DoorData.Move m = new DoorData.Move(4, 4);
        m.closeAt = lv.getGameTime() + ticks;
        data.moving.put(d.origin().asLong(), m);
        data.setDirty();
        lv.scheduleTick(d.origin(), lv.getBlockState(d.origin()).getBlock(), 10);
    }

    // ------------------------------------------------------------------ redstone

    static void redstone(ServerLevel lv, BlockPos pos) {
        DoorData data = DoorData.get(lv);
        if (!lv.hasNeighborSignal(pos) && data.powered.isEmpty()) return;
        Door d = Door.find(lv, pos);
        if (d == null) return;
        boolean on = false;
        for (BlockPos c : d.cells()) if (lv.hasNeighborSignal(c)) { on = true; break; }
        long key = d.origin().asLong();
        if (on == data.powered.contains(key)) return;
        if (on) data.powered.add(key); else data.powered.remove(key);
        data.setDirty();
        move(lv, d, on);
    }

    static void redstoneButton(ServerLevel lv, BlockPos pos) {
        DoorData data = DoorData.get(lv);
        boolean on = lv.hasNeighborSignal(pos);
        if (on == data.powered.contains(pos.asLong())) return;
        if (on) data.powered.add(pos.asLong()); else data.powered.remove(pos.asLong());
        data.setDirty();
        Door d = near(lv, pos);
        if (d != null) move(lv, d, on);
    }

    /** The door a button or keypad belongs to: the nearest panel within 4 cells. */
    public static Door near(ServerLevel lv, BlockPos pos) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-4, -3, -4), pos.offset(4, 3, 4))) {
            if (!GarageDoors.isPanel(lv.getBlockState(p).getBlock())) continue;
            double dd = p.distSqr(pos);
            if (dd < bd) { bd = dd; best = p.immutable(); }
        }
        return best == null ? null : Door.find(lv, best);
    }

    // ------------------------------------------------------------------ remote

    static void remote(ServerPlayer p) {
        ItemStack held = p.getMainHandItem().is(GarageDoors.REMOTE.get()) ? p.getMainHandItem() : p.getOffhandItem();
        if (p.getCooldowns().isOnCooldown(held.getItem())) return;
        p.getCooldowns().addCooldown(held.getItem(), 10);
        ServerLevel lv = p.serverLevel();
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        BlockPos at = p.blockPosition(), best = null;
        double bs = Double.MAX_VALUE;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-24, -8, -24), at.offset(24, 8, 24))) {
            if (!lv.isLoaded(q) || !GarageDoors.isPanel(lv.getBlockState(q).getBlock())) continue;
            Vec3 to = Vec3.atCenterOf(q).subtract(eye);
            double dist = to.length();
            if (dist > 24) continue;
            double score = dist + 40 * (1 - to.normalize().dot(look));   // what you point at wins over what is close
            if (score < bs) { bs = score; best = q.immutable(); }
        }
        Door d = best == null ? null : Door.find(lv, best);
        if (d == null) { p.displayClientMessage(Component.literal("No garage door in range."), true); return; }
        if (!mayUse(p, d)) { p.displayClientMessage(Component.literal("This remote doesn't work on that door: it isn't yours."), true); return; }
        boolean open = !isOpenOrOpening(lv, d);
        Component why = move(lv, d, open);
        p.displayClientMessage(why != null ? why : Component.literal(open ? "Garage door opening" : "Garage door closing"), true);
        lv.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.3f, 1.6f);
    }

    // ------------------------------------------------------------------ breaking: one piece

    /** Take the whole door down. {@code pos} is the panel being broken (left for the caller to remove). */
    static void breakDoor(ServerLevel lv, BlockPos pos, boolean drop) {
        if (breaking) return;
        Door d = Door.find(lv, pos);
        if (d == null) return;
        breaking = true;
        try {
            String style = ((DoorPanelBlock) lv.getBlockState(pos).getBlock()).builtInRegistryHolder().key().location().getPath().substring("garage_door_".length());
            DoorData data = DoorData.get(lv);
            for (BlockPos c : d.cells()) {
                data.forget(c);
                if (!c.equals(pos)) lv.setBlock(c, Blocks.AIR.defaultBlockState(), 3);
            }
            if (!drop) return;
            Item whole = null;
            for (GarageDoors.Size z : GarageDoors.SIZES)
                if (z.w() == d.width() && z.h() == d.height() && z.styles().contains(style) && d.cells().size() == z.w() * z.h()) whole = GarageDoors.DOOR_ITEMS.get(style + "_" + z.name()).get();
            if (whole != null) Block.popResource(lv, pos, new ItemStack(whole));
            else Block.popResource(lv, pos, new ItemStack(GarageDoors.PANELS.get(style).get(), d.cells().size()));
        } finally {
            breaking = false;
        }
    }

}
