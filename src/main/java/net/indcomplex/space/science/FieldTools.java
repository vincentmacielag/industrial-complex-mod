/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** The three hand tools: core drill, scanner and camera. */
final class FieldTools {
    private FieldTools() {}

    static final int CORES_A_DAY = 24;

    /** One core from each 16 x 16 patch, 24 a day: which one depends on the country it is drilled in. */
    static final class CoreDrill extends Item {
        CoreDrill(Properties p) { super(p); }
        @Override public InteractionResult useOn(UseOnContext c) {
            if (!(c.getPlayer() instanceof ServerPlayer p)) return InteractionResult.sidedSuccess(c.getLevel().isClientSide);
            String said = core(p, p.serverLevel(), c.getClickedPos());
            p.displayClientMessage(Component.literal(said.isEmpty() ? "Core taken." : said), true);
            p.getCooldowns().addCooldown(this, said.isEmpty() ? 40 : 10);
            if (said.isEmpty()) {
                c.getItemInHand().hurtAndBreak(1, p, LivingEntity.getSlotForHand(c.getHand()));
                p.level().playSound(null, c.getClickedPos(), SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.8f, 0.7f);
            }
            return InteractionResult.CONSUME;
        }
        @Override public void appendHoverText(ItemStack st, TooltipContext c, List<Component> out, TooltipFlag f) {
            out.add(Component.translatable("item.indcomplex.core_drill.tip").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }
    static String core(ServerPlayer p, ServerLevel lv, BlockPos at) {
        if (!Science.on()) return Science.OFF;
        if (!Book.usable(p.server)) return "The space records could not be read.";
        if (lv.dimension() != MoonTravel.MOON || !PlaceBuilder.ground(lv.getBlockState(at))) return "Drill into Moon ground.";
        if (at.getY() < net.indcomplex.space.moon.terrain.MoonChunkGenerator.height(at.getX(), at.getZ()) - 12) return "Drill at the surface.";
        CompoundTag root = Book.root(p.server), cored = Book.map(root, "cored"), me = Book.map(Book.map(root, "coreDay"), p.getStringUUID());
        String chunk = Long.toString(new ChunkPos(at).toLong());
        if (cored.contains(chunk)) return "This patch has been drilled. Walk on 16 blocks.";
        long day = Book.day(p.server);
        int n = me.getLong("day") == day ? me.getInt("n") : 0;
        if (n >= CORES_A_DAY) return "You have drilled " + CORES_A_DAY + " cores today. The bit has to cool: more tomorrow.";
        cored.putBoolean(chunk, true);
        me.putLong("day", day);
        me.putInt("n", n + 1);
        Book.dirty(p.server);
        String id = MoonRegions.of(at.getX(), at.getZ()).sample;
        Explore.give(p, id, id.equals(Samples.SOIL_ID) ? 2 : 1);
        return "";
    }

    /** Points to the nearest place you have not found, a contract's spot, a new meteorite or your way home. */
    static final class Scanner extends Item {
        private static final String MODE = "indcMoonScan";
        private static final String[] ARROWS = {"\u2191", "\u2197", "\u2192", "\u2198", "\u2193", "\u2199", "\u2190", "\u2196"};
        Scanner(Properties p) { super(p); }

        private static int[] target(ServerPlayer p, int mode, String[] said) {
            switch (mode) {
                case 0 -> {
                    CompoundTag c = Places.unknown(p);
                    said[0] = "Unknown signal";
                    return c == null ? null : new int[] {c.getInt("x"), c.getInt("z")};
                }
                case 1 -> {
                    int[] best = null;
                    for (Board.Open o : Board.open(p, null)) {
                        int[] t = Board.target(p.server, o.c(), p.getX(), p.getZ());
                        if (t == null || best != null && Math.hypot(t[0] - p.getX(), t[1] - p.getZ()) >= Math.hypot(best[0] - p.getX(), best[1] - p.getZ())) continue;
                        best = t;
                        said[0] = o.t().title();
                    }
                    return best;
                }
                case 2 -> {
                    CompoundTag f = Book.root(p.server).getCompound("fresh");
                    said[0] = "New meteorite";
                    return f.isEmpty() ? null : new int[] {f.getInt("x"), f.getInt("z")};
                }
                default -> {
                    said[0] = "Landing site";
                    return new int[] {MoonTravel.SITE.getX(), MoonTravel.SITE.getZ()};
                }
            }
        }
        @Override public InteractionResultHolder<ItemStack> use(Level lv, Player pl, InteractionHand hand) {
            ItemStack st = pl.getItemInHand(hand);
            if (pl instanceof ServerPlayer p && Science.on() && Book.usable(p.server) && lv.dimension() == MoonTravel.MOON) {
                int mode = p.getPersistentData().getInt(MODE);
                for (int i = 0; i < 4; i++) {
                    mode = (mode + 1) % 4;
                    if (target(p, mode, new String[1]) != null) break;
                }
                p.getPersistentData().putInt(MODE, mode);
                p.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.4f, 1.6f);
                show(p);
            }
            return InteractionResultHolder.sidedSuccess(st, lv.isClientSide);
        }
        @Override public void inventoryTick(ItemStack st, Level lv, Entity e, int slot, boolean held) {
            if (held && e.tickCount % 10 == 0 && e instanceof ServerPlayer p) show(p);
        }
        private static void show(ServerPlayer p) {
            if (p.level().dimension() != MoonTravel.MOON) { p.displayClientMessage(Component.literal("The scanner works on the Moon."), true); return; }
            if (!Science.on() || !Book.usable(p.server)) return;
            String[] said = {""};
            int mode = p.getPersistentData().getInt(MODE);
            int[] t = target(p, mode, said);
            if (t == null) { mode = 3; t = target(p, mode, said); }
            p.displayClientMessage(Component.literal(said[0] + "  " + arrow(p.getYRot(), t[0] + 0.5 - p.getX(), t[1] + 0.5 - p.getZ()) + "  "
                    + Math.round(Math.hypot(t[0] + 0.5 - p.getX(), t[1] + 0.5 - p.getZ())) + " m"), true);
        }
        static String arrow(float yaw, double dx, double dz) {
            double to = Math.toDegrees(Math.atan2(-dx, dz));
            return ARROWS[Math.floorMod((int) Math.round(Mth.wrapDegrees(to - yaw) / 45), 8)];
        }
        @Override public void appendHoverText(ItemStack st, TooltipContext c, List<Component> out, TooltipFlag f) {
            out.add(Component.translatable("item.indcomplex.moon_scanner.tip").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    static final class Camera extends Item {
        Camera(Properties p) { super(p); }
        @Override public InteractionResultHolder<ItemStack> use(Level lv, Player pl, InteractionHand hand) {
            ItemStack st = pl.getItemInHand(hand);
            if (pl instanceof ServerPlayer p) {
                p.getCooldowns().addCooldown(this, 30);
                p.playNotifySound(SoundEvents.SPYGLASS_USE, SoundSource.PLAYERS, 1f, 1.4f);
                p.displayClientMessage(Component.literal(snap(p, p.getLookAngle())), true);
            }
            return InteractionResultHolder.sidedSuccess(st, lv.isClientSide);
        }
        @Override public void appendHoverText(ItemStack st, TooltipContext c, List<Component> out, TooltipFlag f) {
            out.add(Component.translatable("item.indcomplex.survey_camera.tip").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }
    static final int PHOTO_RANGE = 45;
    static String snap(ServerPlayer p, Vec3 look) {
        if (!Science.on()) return Science.OFF;
        if (!Book.usable(p.server) || p.level().dimension() != MoonTravel.MOON) return "Click. A nice picture of home.";
        CompoundTag c = Places.near(p.server, p.blockPosition(), PHOTO_RANGE);
        if (c == null) return "Click. Rocks and black sky.";
        double dx = c.getInt("x") + 0.5 - p.getX(), dz = c.getInt("z") + 0.5 - p.getZ(), d = Math.hypot(dx, dz), l = Math.hypot(look.x, look.z);
        // right in the middle of the place every direction shows it
        if (d > 7 && (l < 1e-3 || (dx * look.x + dz * look.z) / (d * l) < 0.75)) return Places.name(c) + " is not in the picture: point the camera at it.";
        boolean any = false;
        for (Board.Open o : Board.open(p, Contract.Type.PHOTO)) if (o.c().getInt("place") == c.getInt("id")) any |= Board.complete(p.server, o.owner(), o.c(), p);
        return any ? "Click. The paper has its picture." : "Click. " + Places.name(c) + ". No contract of yours asks for it.";
    }
}
