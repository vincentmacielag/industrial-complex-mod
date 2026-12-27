/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.security;

import net.indcomplex.core.Hooks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class SecurityCameraBlockEntity extends BlockEntity {
    private static final Set<String> WATCHED = Set.of("service_pistol", "carbine", "battle_rifle", "shotgun", "rail_rifle", "guard_rifle", "bullpup_rifle", "anti_materiel_rifle", "grenade_launcher", "combat_shotgun", "minigun", "manpads", "heavy_mg_50cal", "thermal_drill", "bolt_cutters", "breaching_charge");
    private final Map<UUID, Long> cooldown = new HashMap<>();
    public int alertTicks;       // client LED flash
    public float sweepPrev, sweep;

    public SecurityCameraBlockEntity(BlockPos p, BlockState s) { super(SecBlocks.CAMERA_BE.get(), p, s); }

    /** Sweep angle in degrees relative to facing (same formula server + client). */
    public static float sweepAngle(long gt, BlockPos p) { return (float) Math.sin((gt + (p.asLong() & 255) * 7) * 0.035) * 50f; }

    private static boolean armed(ServerPlayer p) {
        for (InteractionHand h : InteractionHand.values()) {
            ItemStack s = p.getItemInHand(h);
            if (s.isEmpty()) continue;
            var id = BuiltInRegistries.ITEM.getKey(s.getItem());
            if (id.getNamespace().equals("indcomplex") && WATCHED.contains(id.getPath())) return true;
        }
        return false;
    }

    public static void tick(Level l, BlockPos pos, BlockState st, SecurityCameraBlockEntity be) {
        if (l.isClientSide) { be.sweepPrev = be.sweep; be.sweep = sweepAngle(l.getGameTime(), pos); if (be.alertTicks > 0) be.alertTicks--; return; }
        if (be.alertTicks > 0) be.alertTicks--;
        long gt = l.getGameTime();
        if ((gt + pos.getX()) % 10 != 0) return;
        ServerLevel sl = (ServerLevel) l;
        Direction f = st.getValue(HorizontalDirectionalBlock.FACING);
        Vec3 lens = Vec3.atCenterOf(pos).add(f.getStepX() * 0.4, st.getValue(SecurityCameraBlock.CEILING) ? -0.2 : 0.1, f.getStepZ() * 0.4);
        for (ServerPlayer p : sl.getEntitiesOfClass(ServerPlayer.class, new AABB(pos).inflate(10))) {
            if (p.isSpectator() || !armed(p)) continue;
            if (be.cooldown.getOrDefault(p.getUUID(), 0L) > gt) continue;
            Vec3 d = p.getEyePosition().subtract(lens);
            double dot = (d.x * f.getStepX() + d.z * f.getStepZ()) / Math.max(0.001, Math.hypot(d.x, d.z));
            if (dot < Math.cos(Math.toRadians(80))) continue;
            if (sl.clip(new ClipContext(lens, p.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.BLOCK) continue;
            boolean guarded = Hooks.protectedArea.is(sl, pos) || !sl.getEntitiesOfClass(SecurityGuard.class, new AABB(pos).inflate(48), g -> g.getOwnerId() == null).isEmpty();
            if (!guarded) continue;
            be.cooldown.put(p.getUUID(), gt + 600);
            be.alertTicks = 100;
            sl.sendBlockUpdated(pos, st, st, 3);
            p.displayClientMessage(Component.literal("A camera spotted your gear. ALARM!").withStyle(ChatFormatting.RED), true);
            Wanted.because(p, "a camera saw your weapon or tools");
            Alarms.raise(sl, pos, p, 40, true, 1);
        }
    }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) { super.saveAdditional(t, r); t.putInt("Alert", alertTicks); }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { super.loadAdditional(t, r); alertTicks = t.getInt("Alert"); }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { CompoundTag t = new CompoundTag(); saveAdditional(t, r); return t; }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
