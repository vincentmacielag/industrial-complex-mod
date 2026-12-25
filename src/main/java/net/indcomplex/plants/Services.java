/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.plants;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.automation.RobotItem;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.machine.MultiblockItem;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Services {
    private Services() {}

    public static final long SERVICE_FEE = 400, CALL_FEE = 150, MACHINE_FEE = 250, ROBOT_FEE = 150, AUTO_FEE = 100;
    public static final float BOOST = 1.08f;
    public static final int DAY = 24000, REACH = 32;

    /** dimension + position of a serviced machine -> game time the service wears off. */
    public static class Data extends SavedData {
        final Map<String, Long> until = new HashMap<>();
        static Data get(net.minecraft.server.MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Data::new, Data::load), "indcomplex_plants_service");
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            CompoundTag m = new CompoundTag();
            until.forEach(m::putLong);
            t.put("until", m);
            return t;
        }
        static Data load(CompoundTag t, HolderLookup.Provider reg) {
            Data d = new Data();
            CompoundTag m = t.getCompound("until");
            for (String k : m.getAllKeys()) d.until.put(k, m.getLong(k));
            return d;
        }
    }

    private static String key(net.minecraft.world.level.Level l, BlockPos p) { return l.dimension().location() + "@" + p.asLong(); }

    /** The speed factor of this machine from a service visit. */
    public static float boost(ProductionMachineBlockEntity be) {
        if (!(be.getLevel() instanceof ServerLevel l) || !Lanes.on("plants")) return 1f;
        var serviced = Data.get(l.getServer()).until;
        if (serviced.isEmpty()) return 1f;
        Long u = serviced.get(key(l, be.getBlockPos()));
        return u != null && u > l.getServer().overworld().getGameTime() ? BOOST : 1f;
    }

    // ---------- Bellwether ----------
    /** Production machines near the player that they may work on and that have no service running. Loaded chunks only. */
    static List<ProductionMachineBlockEntity> due(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        List<ProductionMachineBlockEntity> out = new ArrayList<>();
        BlockPos c = p.blockPosition();
        for (int cx = (c.getX() - REACH) >> 4; cx <= (c.getX() + REACH) >> 4; cx++)
            for (int cz = (c.getZ() - REACH) >> 4; cz <= (c.getZ() + REACH) >> 4; cz++) {
                var chunk = l.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var be : chunk.getBlockEntities().values())
                    if (be instanceof ProductionMachineBlockEntity m && m.getBlockPos().closerThan(c, REACH) && Hooks.canBuild.can(p, m.getBlockPos()) && boost(m) == 1f)
                        out.add(m);
            }
        return out;
    }
    static String service(ServerPlayer p) {
        var list = due(p);
        if (list.isEmpty()) return "No machine of yours near here needs a service.";
        long fee = SERVICE_FEE * list.size();
        if (!Hooks.charge.charge(p, fee, "Bellwether Machine Service, " + list.size() + " machines")) return "You cannot pay $" + String.format("%,d", fee) + ".";
        Data d = Data.get(p.server);
        long now = p.server.overworld().getGameTime();
        d.until.values().removeIf(u -> u <= now);
        for (var m : list) d.until.put(key(p.level(), m.getBlockPos()), now + DAY);
        d.setDirty();
        return "Serviced " + list.size() + " machines: 8% faster for one game day.";
    }

    // ---------- Civic Health ----------
    public static boolean needsCare(ServerPlayer p) {
        return p.getHealth() < p.getMaxHealth() || p.getActiveEffects().stream().anyMatch(e -> e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL);
    }
    public static String houseCall(ServerPlayer p) {
        if (!needsCare(p)) return "You are healthy. No charge.";
        if (!Hooks.charge.charge(p, CALL_FEE, "Civic Health house call")) return "You cannot pay $" + CALL_FEE + ".";
        p.setHealth(p.getMaxHealth());
        for (var e : List.copyOf(p.getActiveEffects()))
            if (e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) p.removeEffect(e.getEffect());
        return "Patched up.";
    }

    // ---------- Cogwright installers ----------
    static boolean isMachine(ItemStack s) { return s.getItem() instanceof MultiblockItem b && b.getBlock() instanceof MultiblockControllerBlock; }
    static boolean isRobot(ItemStack s) { return s.getItem() instanceof RobotItem; }
    static int count(ServerPlayer p, java.util.function.Predicate<ItemStack> what) {
        int n = 0;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (what.test(inv.getItem(i))) n += inv.getItem(i).getCount();
        return n;
    }
    private static ItemStack first(ServerPlayer p, java.util.function.Predicate<ItemStack> what) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (what.test(inv.getItem(i))) return inv.getItem(i);
        return ItemStack.EMPTY;
    }
    /** Open floor, empty, theirs. */
    private static boolean free(ServerPlayer p, BlockPos q, boolean floor) {
        ServerLevel l = p.serverLevel();
        BlockState s = l.getBlockState(q);
        if (!(s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty()) || !Hooks.canBuild.can(p, q)) return false;
        if (floor && !l.getBlockState(q.below()).isFaceSturdy(l, q.below(), Direction.UP)) return false;
        return l.getEntitiesOfClass(LivingEntity.class, new AABB(q)).isEmpty();
    }
    /** Uses the stack on the floor under "at", exactly as if the player had clicked there. True when it was used. */
    private static boolean use(ServerPlayer p, ItemStack stack, BlockPos at) {
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at.below()).add(0, 0.5, 0), Direction.UP, at.below(), false);
        return stack.useOn(new UseOnContext(p.level(), p, InteractionHand.MAIN_HAND, stack, hit) {}).consumesAction();
    }

    /** Places the carried machines in a row in front of the player (a supply chest beside each, if carried), then the robots. */
    static String install(ServerPlayer p) {
        Direction f = p.getDirection(), right = f.getClockWise();
        BlockPos base = p.blockPosition().relative(f, 3);
        int machines = 0, chests = 0, robots = 0, offset = 0;
        String stopped = "";
        for (int guard = 0, have = Math.min(24, count(p, Services::isMachine)); guard < have; guard++) {
            ItemStack stack = first(p, Services::isMachine);
            if (stack.isEmpty()) break;
            var type = ((MultiblockControllerBlock) ((MultiblockItem) stack.getItem()).getBlock()).type;
            BlockPos origin = null;
            for (; offset < 40 && origin == null; offset++) {
                BlockPos o = base.relative(right, offset);
                boolean ok = true;
                for (BlockPos q : Multiblock.cells(o, f.getOpposite(), type)) if (!free(p, q, q.getY() == o.getY())) { ok = false; break; }
                if (ok) origin = o;
            }
            if (origin == null) { stopped = !Hooks.canBuild.can(p, p.blockPosition()) ? "You may not build here." : "No clear floor left for the " + stack.getHoverName().getString() + "."; break; }
            if (!Hooks.charge.charge(p, MACHINE_FEE, "Cogwright installation")) { stopped = "You cannot pay the next fee."; break; }
            if (!use(p, stack, origin)) {
                Hooks.deposit.deposit(p, MACHINE_FEE, "Cogwright installation refund");
                stopped = "The " + stack.getHoverName().getString() + " cannot be placed here.";
                break;
            }
            machines++;
            // the chest goes just right of the machine, where it feeds it
            BlockPos beside = origin.relative(right, type.w);
            ItemStack chest = first(p, s -> s.is(Items.CHEST));
            if (!chest.isEmpty() && free(p, beside, true) && use(p, chest, beside)) chests++;
            offset += type.w + 1;
        }
        BlockPos row = p.blockPosition().relative(f, 1);
        for (int i = 0, spot = 0, have = Math.min(8, count(p, Services::isRobot)); i < have; i++) {
            ItemStack stack = first(p, Services::isRobot);
            if (stack.isEmpty()) break;
            BlockPos at = null;
            for (; spot < 12 && at == null; spot++) if (free(p, row.relative(right, spot), true) && free(p, row.relative(right, spot).above(), false)) at = row.relative(right, spot);
            if (at == null) { stopped = !Hooks.canBuild.can(p, p.blockPosition()) ? "You may not build here." : "No clear floor left for a robot."; break; }
            if (!Hooks.charge.charge(p, ROBOT_FEE, "Cogwright robot setup")) { stopped = "You cannot pay the next fee."; break; }
            ItemStack dock = first(p, s -> s.is(net.indcomplex.automation.Automation.DOCK_ITEM.get()));
            if (!dock.isEmpty()) use(p, dock, at);
            if (!use(p, stack, at)) {
                Hooks.deposit.deposit(p, ROBOT_FEE, "Cogwright robot setup refund");
                stopped = "A robot could not be set down.";
                break;
            }
            robots++;
        }
        if (machines + robots == 0 && stopped.isEmpty()) return "You are not carrying any machine or robot.";
        return "Installed " + machines + " machines, " + chests + " chests, " + robots + " robots. " + stopped;
    }

    static List<AutomatonEntity> idle(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(AutomatonEntity.class, p.getBoundingBox().inflate(REACH),
                a -> p.getUUID().equals(a.owner) && a.maxMachines() > 0 && !a.isAuto());
    }
    static String autoAll(ServerPlayer p) {
        var list = idle(p);
        if (list.isEmpty()) return "No stopped robot of yours is near here.";
        if (!net.indcomplex.shop.Crew.on()) return "Automatic robots are switched off on this server.";
        if (!Hooks.charge.charge(p, AUTO_FEE, "Cogwright robot programming")) return "You cannot pay $" + AUTO_FEE + ".";
        for (var a : list) net.indcomplex.shop.AutoAssign.run(p, a);
        return "Programmed " + list.size() + " robots.";
    }

    static final PlantsNet.Handler MENU = new PlantsNet.Handler() {
        @Override public PlantsNet.Menu menu(ServerPlayer p, BlockPos pos) {
            var m = new PlantsNet.Menu("Services");
            int due = due(p).size(), mach = count(p, Services::isMachine), bots = count(p, Services::isRobot), idle = idle(p).size();
            m.text("Bellwether Machine Service");
            m.text("  Greases your machines within " + REACH + " blocks. 8% faster for a game day.");
            m.row("  " + due + (due == 1 ? " machine: $" : " machines: $") + String.format("%,d", SERVICE_FEE * due), "service", "Service", due > 0);
            m.text("Cogwright Automation (installers)");
            m.text("  Sets down what you carry, in front of you. Carry chests and docks too.");
            m.row("  " + mach + (mach == 1 ? " machine, " : " machines, ") + bots + (bots == 1 ? " robot: $" : " robots: $") + String.format("%,d", MACHINE_FEE * mach + ROBOT_FEE * bots), "install", "Install", mach + bots > 0);
            m.row("  Program " + idle + (idle == 1 ? " stopped robot: $" : " stopped robots: $") + AUTO_FEE, "auto", "Program", idle > 0);
            m.text("Civic Health");
            m.row("  House call, full health: $" + CALL_FEE, "call", "Call", needsCare(p));
            return m;
        }
        @Override public String act(ServerPlayer p, BlockPos pos, String action) {
            return switch (action) {
                case "service" -> service(p);
                case "install" -> install(p);
                case "auto" -> autoAll(p);
                case "call" -> houseCall(p);
                default -> "";
            };
        }
    };
}
