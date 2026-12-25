/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heavy;

import net.indcomplex.arsenal.ArsNet;
import net.indcomplex.core.ModSounds;
import net.indcomplex.defense.DefItems;
import net.indcomplex.defense.RpgLauncherItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

public class SamLauncherItem extends RpgLauncherItem {
    public static final int RELOAD = 100;
    public SamLauncherItem(Properties p) { super(p); }

    @Override
    public boolean fire(ServerPlayer sp, ItemStack st) {
        if (sp.getCooldowns().isOnCooldown(this)) return false;
        Sam.Lock l = Sam.lockOf(sp);
        if (l == null || !l.locked()) {
            sp.displayClientMessage(Component.literal("No lock: hold an aircraft in the box until the tone goes solid."), true);
            sp.level().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.6f, 1.4f);
            sp.getCooldowns().addCooldown(this, 10);
            return false;
        }
        ItemStack ammo = ItemStack.EMPTY;
        for (ItemStack s : sp.getInventory().items) if (s.is(DefItems.ITEMS.get("manpads_missile").get())) { ammo = s; break; }
        if (ammo.isEmpty() && !sp.isCreative()) { sp.displayClientMessage(Component.literal("No SAM missiles."), true); return false; }
        if (!sp.isCreative()) ammo.shrink(1);
        Vec3 look = sp.getLookAngle();
        Vec3 from = sp.getEyePosition().add(look.scale(1.2)).add(look.cross(new Vec3(0, 1, 0)).normalize().scale(0.25)).add(0, -0.15, 0);
        SamMissileEntity m = new SamMissileEntity(Heavy.SAM_MISSILE.get(), sp.level());
        m.launch(from, look.add(0, 0.12, 0).normalize(), sp.getUUID(), l.target());
        sp.level().addFreshEntity(m);
        sp.level().playSound(null, sp.blockPosition(), ModSounds.MISSILE_LAUNCH.get(), SoundSource.PLAYERS, 2.2f, 1.8f);
        sp.getCooldowns().addCooldown(this, RELOAD);
        Sam.clear(sp);
        PacketDistributor.sendToPlayer(sp, new ArsNet.Shot(-1, 8f, 0f, false));
        PacketDistributor.sendToPlayer(sp, new ArsNet.ReloadFx(RELOAD));
        return true;
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Shoulder-fired anti-air missile. Uses manpads_missile from your inventory.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Hold an aircraft in the box ~1.5 s for lock tone, then left-click. 5 s reload.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Big damage to helicopters and planes, weak against ground targets.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
