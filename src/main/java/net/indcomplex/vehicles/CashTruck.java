/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.vehicles;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.machine.Parts;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Armored cash truck: not buildable. Drives itself between waypoints with two guards aboard. Rear doors need a breaching charge. */
public class CashTruck extends LandVehicle {
    public final VehicleContainer vault = new VehicleContainer(this, 27);
    public final List<Vec3> route = new ArrayList<>();
    public int routeIdx, waitTicks, stuckTicks, age;
    private Vec3 lastPos = Vec3.ZERO;
    private Vec3 dest;                  // where the run ends; the route follows the roads toward it
    private int advancedAt, backTicks, backSide = 1;
    private boolean provoked, returning;

    public CashTruck(EntityType<?> type, Level level) { super(type, level); }

    @Override public float maxHealth() { return 160; }
    @Override public float armor() { return 0.3f; }
    @Override public double maxSpeed() { return 0.42; }
    @Override public double accel() { return 0.012; }
    @Override public double turnRate() { return 3.3; }
    @Override public float wheelRadiusPx() { return 7f; }
    @Override public int maxSeats() { return 2; }
    private boolean isHeistConvoy() { return !route.isEmpty() || dest != null || isLocked(); }
    @Override public boolean boardable() { return !isHeistConvoy(); }
    @Override public boolean controlsByPlayer() { return !isHeistConvoy(); }
    @Override public Item vehicleItem() { return isHeistConvoy() ? Items_NONE : net.indcomplex.defense.industry.DefenseItems.ARMORED_TRUCK.get(); }
    private static final Item Items_NONE = net.minecraft.world.item.Items.AIR;
    @Override public ItemStack getPickResult() { return isHeistConvoy() ? ItemStack.EMPTY : new ItemStack(net.indcomplex.defense.industry.DefenseItems.ARMORED_TRUCK.get()); }
    @Override protected ItemStack wreckStack() { return isHeistConvoy() ? ItemStack.EMPTY : super.wreckStack(); }
    @Override protected boolean packUp(Player p) { return !isHeistConvoy() && super.packUp(p); }
    @Override public Container storage() { return vault; }
    @Override public float engineSoundPitch() { return 0.55f; }
    @Override public float hornPitch() { return 1.1f; }
    @Override public double cullRadius() { return 4.0; }
    @Override protected Vec3 seatOffset(int i) { return new Vec3(i == 0 ? 0.4 : -0.4, 0.2, 1.3); }
    @Override protected boolean aiDriven() { return !route.isEmpty() && waitTicks <= 0 && routeIdx < route.size(); }

    @Override protected net.minecraft.network.chat.Component getTypeName() { return Component.translatableWithFallback("entity.indcomplex.armored_truck", "Armored Cash Truck"); }

    // ---------------------------------------------------------------- loot + heist
    public void fillLoot(net.minecraft.util.RandomSource r) {
        Item cash = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("indcomplex:cash_bundle")).orElse(null);
        if (cash == null) return;
        int n = 3 + r.nextInt(4);
        for (int i = 0; i < n; i++) vault.setItem(r.nextInt(vault.getContainerSize()), new ItemStack(cash, 4 + r.nextInt(13)));
    }

    private static final String[] TOOL_WORDS = {"breach", "thermite", "torch", "drill", "crowbar", "lockpick", "c4", "cutting", "cutter", "explosive_charge"};
    private boolean isBreachTool(ItemStack s) {
        if (s.isEmpty()) return false;
        if (Parts.EXPLOSIVE_CHARGE != null && s.is(Parts.EXPLOSIVE_CHARGE.get())) return true;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(s.getItem());
        if (!id.getNamespace().equals("indcomplex")) return false;
        for (String w : TOOL_WORDS) if (id.getPath().contains(w)) return true;
        return false;
    }

    @Override protected void onAttackedBy(Player p) { provoke(p); }
    private void provoke(Player p) {
        provoked = true;
        if (!(level() instanceof ServerLevel sl)) return;
        if (p instanceof net.minecraft.server.level.ServerPlayer sp) net.indcomplex.security.Wanted.because(sp, "you attacked a cash truck");
        Hooks.alarm.raise(sl, blockPosition(), p, 48);
    }

    @Override protected InteractionResult useVehicle(Player player, InteractionHand hand, Vec3 local) {
        if (local.z < -1.7 && Math.abs(local.x) < 1.4) { // rear doors
            if (flag(F_DOORS)) {
                if (!level().isClientSide) player.openMenu(new SimpleMenuProvider((id, inv, p) -> new ChestMenu(MenuType.GENERIC_9x3, id, inv, vault, 3),
                        Component.translatableWithFallback("container.indcomplex.cash_vault", "Cash Vault")));
                return InteractionResult.sidedSuccess(level().isClientSide);
            }
            ItemStack held = player.getItemInHand(hand);
            if (isBreachTool(held)) {
                if (!level().isClientSide) {
                    if (!player.getAbilities().instabuild) held.shrink(1);
                    setFlag(F_DOORS, true);
                    waitTicks = Math.max(waitTicks, 600);
                    if (level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 1.2, getZ() - 2.7, 2, 0.3, 0.3, 0.3, 0);
                        sl.playSound(null, getX(), getY(), getZ(), ModSounds.EXPLOSION_BIG.get(), SoundSource.NEUTRAL, 0.9f, 1.6f);
                    }
                    provoke(player);
                    if (level() instanceof ServerLevel nsl && player instanceof net.minecraft.server.level.ServerPlayer nsp) net.indcomplex.news.News.truckBreached(nsl, nsp, blockPosition());
                }
                return InteractionResult.sidedSuccess(level().isClientSide);
            }
            if (!level().isClientSide) player.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.truck_locked",
                    "Rear doors are locked. A breaching charge will open them (and the guards will notice)."), true);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (!level().isClientSide) player.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.truck_armored", "Armored cab. Try the rear doors."), true);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    // ---------------------------------------------------------------- route AI
    /** pts: the straight line to the target, as Convoys makes it. The truck drives the roads toward its end; without a way there it keeps the line. */
    public void setRoute(List<Vec3> pts) {
        route.clear(); routeIdx = 0; advancedAt = age;
        if (pts.isEmpty()) return;
        dest = pts.get(pts.size() - 1);
        List<Vec3> way = plan(dest);
        route.addAll(way.isEmpty() ? pts : way);
    }

    @Override protected void aiUpdate() {
        if (route.isEmpty()) { curFwd = aiFwd; curSteer = aiSteer; return; }
        age++;
        if (waitTicks > 0) {
            waitTicks--; curFwd = 0; curSteer = 0; advancedAt = age;
            if (waitTicks == 0 && routeIdx >= route.size()) {
                if (!returning && !flag(F_DOORS) && !provoked) { returning = true; java.util.Collections.reverse(route); routeIdx = 0; }
                else finish();
            }
            return;
        }
        if (age - advancedAt > 400) { finish(); return; }   // no way on for 20 seconds: the run ends
        if (backTicks > 0) {   // backing away from whatever stopped it, wheels turned; then a new way
            curFwd = -1; curSteer = backSide;
            if (--backTicks == 0 && !returning) replan();
            return;
        }
        if (routeIdx >= route.size()) {
            if (!returning && dest != null && flat(dest) > 8 && replan()) return;   // the rest of the way is loaded by now
            waitTicks = flag(F_DOORS) ? 1200 : 300; return;
        }
        Vec3 t = route.get(routeIdx);
        double dist = flat(t);
        boolean passed = routeIdx + 1 < route.size() && dist < 8 && flat(route.get(routeIdx + 1)) < dist;
        if (dist < 3 || passed) { routeIdx++; advancedAt = age; return; }
        float want = (float) (Mth.atan2(-(t.x - getX()), t.z - getZ()) * Mth.RAD_TO_DEG);
        float diff = Mth.wrapDegrees(want - getYRot());
        curSteer = Mth.clamp(-diff / 18f, -1f, 1f);
        Vec3 v = getDeltaMovement();
        double cap = Math.abs(diff) > 25 || routeIdx >= route.size() - 3 ? 0.18 : maxSpeed();   // slow into corners and at the end
        curFwd = v.x * v.x + v.z * v.z > cap * cap ? 0 : 1;
        // water ahead: stop and finish (don't drive into the sea)
        double ahead = 3.0;
        net.minecraft.core.BlockPos ap = net.minecraft.core.BlockPos.containing(getX() - Math.sin(getYRot() * Mth.DEG_TO_RAD) * ahead, getY(), getZ() + Math.cos(getYRot() * Mth.DEG_TO_RAD) * ahead);
        if (level().getFluidState(ap).is(net.minecraft.tags.FluidTags.WATER) || level().getFluidState(ap.below()).is(net.minecraft.tags.FluidTags.WATER)) { routeIdx = route.size(); dest = null; waitTicks = 200; return; }
        // stuck handling
        if (position().distanceToSqr(lastPos) < 0.0004) stuckTicks++; else stuckTicks = 0;
        lastPos = position();
        if (stuckTicks > 40) unstick(diff);
    }

    private double flat(Vec3 t) { return Math.hypot(t.x - getX(), t.z - getZ()); }

    /** A new way from here to the destination, joined to the part already driven (the return run goes back along all of it). */
    private boolean replan() {
        if (dest == null) return false;
        List<Vec3> way = plan(dest);
        if (way.isEmpty() || Math.hypot(way.get(way.size() - 1).x - dest.x, way.get(way.size() - 1).z - dest.z) > flat(dest) - 4) return false;
        while (route.size() > routeIdx) route.remove(route.size() - 1);
        route.addAll(way);
        return true;
    }

    /** Never through anything: a short push forward only when the truck's whole box fits all the way there, else back up and turn. */
    private void unstick(float diff) {
        stuckTicks = 0;
        double yr = getYRot() * Mth.DEG_TO_RAD, ux = -Math.sin(yr), uz = Math.cos(yr);
        double x = getX(), y = getY(), z = getZ();
        boolean clear = true;
        for (double d = 0.25; clear && d <= 1.5; d += 0.25)
            clear = level().noCollision(this, getBoundingBox().move(ux * d, 0.05, uz * d));
        if (clear) {
            clear = level().getBlockCollisions(this, getBoundingBox().move(ux * 1.5, -0.6, uz * 1.5)).iterator().hasNext();   // ground there
            if (clear) { setPos(x + ux * 1.5, y + 0.05, z + uz * 1.5); return; }
        }
        backTicks = 30;
        backSide = diff > 1 ? 1 : diff < -1 ? -1 : -backSide;
    }

    // ---------------------------------------------------------------- road finding
    private static final int REACH = 80, TRIES = 9000;
    private record Node(int x, int y, int z, double cost, double rank, Node from) {}

    /**
     * A way for the truck's box over loaded ground, block by block: roads are cheap, open ground dear, walls and water closed. It ends as close to
     * {@code to} as can be reached; empty when the truck cannot move at all. Nothing is loaded for this.
     */
    private List<Vec3> plan(Vec3 to) {
        int sx = Mth.floor(getX()), sy = Mth.floor(getY() + 0.5), sz = Mth.floor(getZ()), tx = Mth.floor(to.x), tz = Mth.floor(to.z);
        java.util.PriorityQueue<Node> open = new java.util.PriorityQueue<>(java.util.Comparator.comparingDouble(Node::rank));
        it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap seen = new it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap();
        seen.defaultReturnValue(Double.MAX_VALUE);
        Node start = new Node(sx, sy, sz, 0, Math.hypot(tx - sx, tz - sz), null), best = start;
        double bestLeft = start.rank();
        open.add(start); seen.put(net.minecraft.world.level.ChunkPos.asLong(sx, sz), 0);
        for (int n = 0; n < TRIES && !open.isEmpty(); n++) {
            Node at = open.poll();
            double left = Math.hypot(tx - at.x, tz - at.z);
            if (left < bestLeft) { bestLeft = left; best = at; }
            if (left < 3) break;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                int x = at.x + dx, z = at.z + dz;
                if (Math.abs(x - sx) > REACH || Math.abs(z - sz) > REACH) continue;
                long key = net.minecraft.world.level.ChunkPos.asLong(x, z);
                double step = dx != 0 && dz != 0 ? 1.41 : 1;
                if (seen.get(key) <= at.cost + step) continue;
                int y = stand(x, at.y, z);
                if (y == Integer.MIN_VALUE) continue;
                if (dx != 0 && dz != 0 && (stand(x, at.y, at.z) == Integer.MIN_VALUE || stand(at.x, at.y, z) == Integer.MIN_VALUE)) continue;   // no corner cutting
                double cost = at.cost + step * (road(x, y, z) ? 1 : 4);
                if (cost >= seen.get(key)) continue;
                seen.put(key, cost);
                open.add(new Node(x, y, z, cost, cost + Math.hypot(tx - x, tz - z), at));
            }
        }
        List<Vec3> way = new ArrayList<>();
        for (Node at = best; at != null && at != start; at = at.from) way.add(new Vec3(at.x + 0.5, 0, at.z + 0.5));
        java.util.Collections.reverse(way);
        List<Vec3> thin = new ArrayList<>();
        for (int i = 2; i < way.size(); i += 3) thin.add(way.get(i));
        if (!way.isEmpty() && (thin.isEmpty() || thin.get(thin.size() - 1) != way.get(way.size() - 1))) thin.add(way.get(way.size() - 1));
        return thin;
    }

    /** The height the truck stands at over this block coming from height y (one up, two down), or MIN_VALUE: wall, hole, water or not loaded. */
    private int stand(int x, int y, int z) {
        for (int cx = (x - 1) >> 4; cx <= (x + 1) >> 4; cx++) for (int cz = (z - 1) >> 4; cz <= (z + 1) >> 4; cz++)
            if (!net.indcomplex.core.ChunkGate.hasChunk(level(), cx, cz)) return Integer.MIN_VALUE;
        for (int dy : new int[]{0, 1, -1, -2}) {
            int h = y + dy;
            net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(x - 0.75, h + 0.02, z - 0.75, x + 1.75, h + 2.8, z + 1.75);
            if (level().getBlockCollisions(this, box).iterator().hasNext()) continue;
            if (!level().getBlockCollisions(this, new net.minecraft.world.phys.AABB(x, h - 0.6, z, x + 1, h, z + 1)).iterator().hasNext()) continue;
            net.minecraft.core.BlockPos p = new net.minecraft.core.BlockPos(x, h, z);
            if (level().getFluidState(p).is(net.minecraft.tags.FluidTags.WATER) || level().getFluidState(p.below()).is(net.minecraft.tags.FluidTags.WATER)) return Integer.MIN_VALUE;
            return h;
        }
        return Integer.MIN_VALUE;
    }

    private boolean road(int x, int y, int z) {
        net.minecraft.core.BlockPos p = new net.minecraft.core.BlockPos(x, y, z);
        return net.indcomplex.law.Law.isRoad(level().getBlockState(p.below())) || net.indcomplex.law.Law.isRoad(level().getBlockState(p));
    }
    private void finish() {
        if (!(level() instanceof ServerLevel)) return;
        for (Entity p : new ArrayList<>(getPassengers())) if (!(p instanceof Player)) p.discard();
        discard();
    }

    @Override protected void serverTick() {
        super.serverTick();
        if (route.isEmpty() && aiFwd == 0 && getPassengers().isEmpty() && tickCount > 6000 && !flag(F_DOORS)) { /* parked test trucks stay */ }
    }

    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.put("Vault", vault.createTag(registryAccess()));
        ListTag l = new ListTag();
        for (Vec3 v : route) { CompoundTag c = new CompoundTag(); c.putDouble("x", v.x); c.putDouble("z", v.z); l.add(c); }
        t.put("Route", l); t.putInt("Idx", routeIdx);
        if (dest != null) { t.putDouble("DestX", dest.x); t.putDouble("DestZ", dest.z); }
        t.putBoolean("Returning", returning);
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("Vault")) vault.fromTag(t.getList("Vault", Tag.TAG_COMPOUND), registryAccess());
        route.clear();
        for (Tag c : t.getList("Route", Tag.TAG_COMPOUND)) route.add(new Vec3(((CompoundTag) c).getDouble("x"), 0, ((CompoundTag) c).getDouble("z")));
        routeIdx = t.getInt("Idx");
        returning = t.getBoolean("Returning");
        dest = t.contains("DestX") ? new Vec3(t.getDouble("DestX"), 0, t.getDouble("DestZ")) : route.isEmpty() ? null : route.get(route.size() - 1);
    }
}
