/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import net.indcomplex.core.ModSounds;
import net.indcomplex.moonbase.Moonbase;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * People in space suits and what flies: the crew of a rescue pod, explorers walking off, and rockets that light, throw up dust and
 * climb. All of it is show: nothing here is saved, and no pay hangs on it.
 */
final class Suits {
    private Suits() {}

    static final String ROLE = "mine_show_suit", RISING = "indc_sample_rocket";
    private static final int NEAR = 64, BOARD_MOST = 240, IGNITION = 45, CLIMB = 300;
    private static final String[] NAMES = {"Commander Vale", "Pilot Oduya", "Engineer Sato", "Surveyor Lind", "Geologist Marsh"};

    /** the people at one pod; until = the tick they have to be aboard, 0 = still waiting for help */
    private static final class Crew { final List<IndustrialNpc> men = new ArrayList<>(); int seen, until; ServerLevel lv; }
    private static final Map<BlockPos, Crew> PODS = new HashMap<>();
    /** walkers on their way out: they are gone again after some seconds */
    private static final Map<IndustrialNpc, Object[]> OUT = new HashMap<>();
    /** its own clock: an entity stands still in time where no player is near */
    private static final class Flight { final Entity body, flame; final double x, y, z; int age; Flight(Entity b, Entity f, double x, double y, double z) { body = b; flame = f; this.x = x; this.y = y; this.z = z; } }
    private static final List<Flight> UP = new ArrayList<>();

    static void forget() { PODS.clear(); OUT.clear(); UP.clear(); }

    // ------------------------------------------------------------------ people

    private static IndustrialNpc man(ServerLevel lv, int who, double x, double y, double z) {
        IndustrialNpc npc = net.indcomplex.world.World.NPC.get().create(lv);
        if (npc == null) return null;
        npc.moveTo(x, y, z, who * 120, 0);
        npc.setup("", ROLE, "engineer", NAMES[who % NAMES.length], BlockPos.containing(x, y, z));
        npc.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Moonbase.HELMET.get()));
        npc.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Moonbase.TORSO.get()));
        npc.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Moonbase.LEGS.get()));
        npc.setItemSlot(EquipmentSlot.FEET, new ItemStack(Moonbase.BOOTS.get()));
        lv.addFreshEntity(npc);
        return npc;
    }
    private static int ground(ServerLevel lv, int x, int z) { return lv.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z); }

    /** three people stand at the pod while somebody is near; called once a second */
    static void wait(ServerLevel lv, BlockPos pod) {
        if (!lv.isPositionEntityTicking(pod)) return;
        Crew c = PODS.computeIfAbsent(pod.immutable(), k -> new Crew());
        c.lv = lv;
        if (c.until > 0) return;
        c.seen = lv.getServer().getTickCount();
        c.men.removeIf(Entity::isRemoved);
        while (c.men.size() < 3) {
            int i = c.men.size();
            int x = pod.getX() + (i == 0 ? 4 : i == 1 ? -3 : 1), z = pod.getZ() + (i == 0 ? 1 : i == 1 ? 3 : -4);
            IndustrialNpc npc = man(lv, i, x + 0.5, ground(lv, x, z), z + 0.5);
            if (npc == null) return;
            c.men.add(npc);
        }
    }
    static boolean near(ServerPlayer p, BlockPos pod) { return p.distanceToSqr(pod.getX(), pod.getY(), pod.getZ()) < NEAR * NEAR; }
    static int people(BlockPos pod) { Crew c = PODS.get(pod); return c == null ? 0 : c.men.size(); }
    static boolean boarding(BlockPos pod) { Crew c = PODS.get(pod); return c != null && c.until > 0; }

    /** help is here: they walk to the pod, climb in, and it lifts off */
    static void board(ServerLevel lv, BlockPos pod) {
        wait(lv, pod);
        Crew c = PODS.computeIfAbsent(pod.immutable(), k -> new Crew());
        c.lv = lv;
        c.until = lv.getServer().getTickCount() + BOARD_MOST;
        for (IndustrialNpc n : c.men) n.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
    }

    static void tick(net.minecraft.server.MinecraftServer s) {
        int now = s.getTickCount();
        if (!UP.isEmpty()) rise();
        if (now % 5 != 0) return;
        for (var it = PODS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            BlockPos pod = e.getKey();
            Crew c = e.getValue();
            if (c.until == 0) {
                if (now - c.seen <= 60) continue;
                c.men.forEach(Entity::discard);
                it.remove();
                continue;
            }
            for (var m = c.men.iterator(); m.hasNext(); ) {
                IndustrialNpc npc = m.next();
                if (npc.isRemoved()) { m.remove(); continue; }
                if (npc.distanceToSqr(pod.getX() + 0.5, npc.getY(), pod.getZ() + 0.5) < 5) {
                    c.lv.playSound(null, pod, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.7f, 1.3f);
                    npc.discard();
                    m.remove();
                } else if (npc.getNavigation().isDone()) npc.getNavigation().moveTo(pod.getX() + 0.5, pod.getY(), pod.getZ() + 0.5, 0.6);
            }
            if (!c.men.isEmpty() && now < c.until) continue;
            c.men.forEach(Entity::discard);
            it.remove();
            liftOff(c.lv, pod);
        }
        if (OUT.isEmpty()) return;
        for (var it = OUT.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            IndustrialNpc npc = e.getKey();
            BlockPos to = (BlockPos) e.getValue()[0];
            if (npc.isRemoved() || now > (Integer) e.getValue()[1]) { npc.discard(); it.remove(); }
            else if (npc.getNavigation().isDone()) npc.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.7);
        }
    }
    /** the pod leaves the ground, if its ground is loaded; else the clean-up takes the block when somebody comes by */
    static void liftOff(ServerLevel lv, BlockPos pod) {
        if (!lv.hasChunkAt(pod) || !lv.getBlockState(pod).is(Science.relic(RelicBlock.Kind.POD).get())) return;
        lv.removeBlock(pod, false);
        launch(lv, pod, "rescue_pod");
    }

    /** a hired team walks off from the base */
    static void walkOff(ServerLevel lv, BlockPos from, double angle) {
        for (int i = 0; i < 2; i++) {
            int x = 0, z = 0, d = 10;
            for (; d <= 40; d += 2) {       // past the modules: nobody starts on a roof
                x = from.getX() + (int) (Math.cos(angle) * d) + i * 2;
                z = from.getZ() + (int) (Math.sin(angle) * d) + i;
                if (!lv.hasChunkAt(new BlockPos(x, from.getY(), z))) return;
                if (ground(lv, x, z) <= from.getY() + 2) break;
            }
            if (d > 40) return;
            BlockPos to = new BlockPos(x + (int) (Math.cos(angle) * 28), 0, z + (int) (Math.sin(angle) * 28));
            if (!lv.isPositionEntityTicking(new BlockPos(x, from.getY(), z)) || !lv.hasChunkAt(to)) return;
            IndustrialNpc npc = man(lv, 3 + i, x + 0.5, ground(lv, x, z), z + 0.5);
            if (npc != null) OUT.put(npc, new Object[] {to.atY(ground(lv, to.getX(), to.getZ())), lv.getServer().getTickCount() + 300});
        }
    }

    // ------------------------------------------------------------------ flight

    private static Entity display(ServerLevel lv, String block, String props, double x, double y, double z) {
        Entity e = EntityType.BLOCK_DISPLAY.create(lv);
        if (e == null) return null;
        CompoundTag t = new CompoundTag(), st = new CompoundTag();
        st.putString("Name", "indcomplex:" + block);
        if (props != null) {
            CompoundTag p = new CompoundTag(), light = new CompoundTag();
            p.putString("kind", props);
            st.put("Properties", p);
            light.putInt("sky", 15);
            light.putInt("block", 15);
            t.put("brightness", light);
        }
        t.put("block_state", st);
        t.putInt("teleport_duration", 2);
        t.put("view_range", FloatTag.valueOf(5f));
        e.load(t);
        e.addTag(RISING);
        e.moveTo(x, y, z);
        return lv.addFreshEntity(e) ? e : null;
    }
    /** two seconds of fire and dust on the ground, then it climbs until it is out of sight */
    static void launch(ServerLevel lv, BlockPos pos, String block) {
        Entity body = display(lv, block, null, pos.getX(), pos.getY(), pos.getZ());
        if (body == null) return;
        UP.add(new Flight(body, display(lv, "moon_scene", "plume", pos.getX(), pos.getY() - 1, pos.getZ()), pos.getX(), pos.getY(), pos.getZ()));
        lv.playSound(null, pos, ModSounds.ROCKET_LAUNCH.get(), SoundSource.BLOCKS, 5f, 1.25f);
    }
    static int flying() { return UP.size(); }
    /** for the checks: nothing stays in the air */
    static void clearSky() { for (Flight f : UP) { f.body.discard(); if (f.flame != null) f.flame.discard(); } UP.clear(); }
    /** height over the pad, so many ticks after the start */
    static double height(int age) { double t = Math.max(0, age - IGNITION); return t * t * 0.0035 * Math.min(1, 0.35 + t / 200); }

    private static void rise() {
        for (var it = UP.iterator(); it.hasNext(); ) {
            Flight f = it.next();
            int age = f.age++;
            if (f.body.isRemoved() || age > IGNITION + CLIMB || !(f.body.level() instanceof ServerLevel lv)) {
                f.body.discard();
                if (f.flame != null) f.flame.discard();
                it.remove();
                continue;
            }
            double up = height(age), cx = f.x + 0.5, cz = f.z + 0.5, y = f.y + up;
            f.body.setPos(f.x, y, f.z);
            if (f.flame != null) f.flame.setPos(f.x, y - 1, f.z);
            if (up < 14) for (int i = 0; i < 5; i++) {       // the ground blows away in a ring
                double a = lv.random.nextDouble() * Math.PI * 2, d = 0.8 + up * 0.1;
                far(lv, ParticleTypes.CAMPFIRE_COSY_SMOKE, cx + Math.cos(a) * d, f.y + 0.15, cz + Math.sin(a) * d, 0, Math.cos(a), 0.12, Math.sin(a), 0.16);
                far(lv, ParticleTypes.CLOUD, cx + Math.cos(a) * d, f.y + 0.1, cz + Math.sin(a) * d, 0, Math.cos(a), 0.03, Math.sin(a), 0.55);
            }
            far(lv, ParticleTypes.FLAME, cx, y - 0.4, cz, 5, 0.09, 0.3, 0.09, 0.03);
            if (up > 0) far(lv, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, cx, y - 1.4, cz, 1, 0.12, 0.3, 0.12, 0.004);
        }
    }
    /** seen from far off as well */
    private static void far(ServerLevel lv, ParticleOptions o, double x, double y, double z, int n, double dx, double dy, double dz, double v) {
        for (ServerPlayer p : lv.players()) if (p.distanceToSqr(x, p.getY(), z) < 200 * 200) lv.sendParticles(p, o, true, x, y, z, n, dx, dy, dz, v);
    }
}
