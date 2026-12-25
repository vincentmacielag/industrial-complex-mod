/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minemgmt;

import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.Env;
import net.indcomplex.mining.MineBridge;
import net.indcomplex.mining.MineShow;
import net.indcomplex.mining.OreData;
import net.indcomplex.property.Claim;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

public final class Looks {
    private Looks() {}

    public static void label(MinecraftServer s, OreData.Plot p, IndustrialNpc npc) {
        if (!MineMgmt.on()) return;
        Claim c = MineBridge.claim(s, p.pad);
        if (c == null || c.owner == null) return;
        boolean robot = npc.role().equals(MineShow.ROBOT);
        String stop = p.status;
        boolean still = stop.equals(MineBridge.FULL) || stop.equals(MineBridge.LIMIT) || stop.equals(robot ? MineBridge.BATTERY : MineBridge.UNPAID);
        StringBuilder company = new StringBuilder("mine:");
        for (var u : new Env(s, CargoData.get(s)).members(p.account)) company.append(u).append(',');
        company.append(c.owner);
        company.append('|').append(!still ? "" : stop.equals(MineBridge.BATTERY) ? "Stopped: needs a battery pack" : "Stopped: " + stop);
        String name = c.ownerLabel() + "'s " + (robot ? "mining robot" : "miner");
        if (!company.toString().equals(npc.company()) || !name.equals(npc.npcName())) npc.setup(company.toString(), npc.role(), "machinist", name, npc.homePos());
    }

    /** It has been told to stand: its plot is stopped. */
    public static boolean idle(IndustrialNpc npc) { return npc.company().startsWith("mine:") && !npc.company().endsWith("|"); }

    /** Every half second at the face: the pick swings, dust flies. */
    public static void dig(ServerLevel ow, IndustrialNpc npc) {
        if (!MineMgmt.on()) return;
        npc.swing(InteractionHand.MAIN_HAND);
        BlockPos under = npc.blockPosition().below();
        BlockState b = ow.getBlockState(under);
        if (b.isAir()) return;
        var look = npc.getLookAngle();
        ow.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, b), npc.getX() + look.x * 0.7, npc.getY() + 0.3, npc.getZ() + look.z * 0.7, 10, 0.25, 0.15, 0.25, 0.05);
        if (npc.getRandom().nextInt(2) == 0) ow.playSound(null, under, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 0.5f, 0.8f + npc.getRandom().nextFloat() * 0.3f);
    }

    /** Ore in the hands on the way to the shed, the tool on the way back. */
    public static void carry(IndustrialNpc npc, boolean loaded) {
        if (!MineMgmt.on()) return;
        ItemStack want = loaded ? new ItemStack(Items.RAW_IRON_BLOCK) : new ItemStack(npc.role().equals(MineShow.ROBOT)
                && !Supply.tool().equals(Items.AIR) ? Supply.tool() : Items.IRON_PICKAXE);
        npc.setItemSlot(EquipmentSlot.MAINHAND, want);
    }
}
