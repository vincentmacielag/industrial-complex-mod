/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tech.office;

import com.mojang.authlib.GameProfile;
import net.indcomplex.business.BizData;
import net.indcomplex.core.Checks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.List;
import java.util.UUID;

/** The office part of /indc check tech. Uses one empty block high above spawn and a company list that is never saved. */
final class OfficeCheck {
    private OfficeCheck() {}

    static void run(Checks.Report r, Runnable done) {
        ServerLevel lv = r.server.overworld();
        BlockPos spawn = lv.getSharedSpawnPos(), pos = new BlockPos(spawn.getX(), lv.getMaxBuildHeight() - 6, spawn.getZ());
        if (!r.check("office: an empty block above spawn to test in", lv.getBlockState(pos).isAir(), pos)) { done.run(); return; }
        for (OfficeBlock.Kind k : OfficeBlock.Kind.values())
            r.check("office: item for the " + k.label.toLowerCase(java.util.Locale.ROOT) + " exists",
                    BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("indcomplex:" + k.item)));

        UUID owner = UUID.nameUUIDFromBytes("indc_check_office_owner".getBytes());
        UUID partner = UUID.nameUUIDFromBytes("indc_check_office_partner".getBytes());
        ServerPlayer stranger = FakePlayerFactory.get(lv, new GameProfile(UUID.nameUUIDFromBytes("indc_check_stranger".getBytes()), "indc_stranger"));
        stranger.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5);
        try {
            for (OfficeBlock.Kind k : OfficeBlock.Kind.values()) {
                ItemStack s = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("indcomplex:" + k.item)));
                s.set(DataComponents.CUSTOM_NAME, Component.literal("check " + k.id));
                boolean placed = TechOffice.put(lv, pos, Direction.NORTH, s, owner, "Checker");
                lv.removeBlock(pos, false);
                List<ItemEntity> out = lv.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3));
                r.check("office: " + k.id + " set down and broken gives back the same item once",
                        placed && s.getCount() == 1 && out.size() == 1 && ItemStack.matches(out.get(0).getItem(), s), out.size() + " items");
                out.forEach(ItemEntity::discard);
            }

            ItemStack desk = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("indcomplex:desktop_computer")));
            TechOffice.put(lv, pos, Direction.NORTH, desk, owner, "Checker");
            for (String action : new String[]{"refresh", "signin", "pick", "open"}) {
                String said = OfficeNet.handle(stranger, pos, action, "");
                r.check("office: a stranger is refused '" + action + "'", said.startsWith("This computer belongs to") || stranger.hasPermissions(2), said);
            }
            r.check("office: a stranger is not signed in", !OfficeNet.atSignedInComputer(stranger));
            stranger.setPos(pos.getX() + 40, pos.getY(), pos.getZ());
            r.check("office: nothing works from far away", "Stand at the computer to use it.".equals(OfficeNet.handle(stranger, pos, "refresh", "")));
        } finally {
            lv.removeBlock(pos, false);
            lv.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3)).forEach(ItemEntity::discard);
            OfficeNet.signOut(stranger.getUUID());
        }
        r.check("office: the test block is empty again", lv.getBlockState(pos).is(Blocks.AIR));

        BizData bd = new BizData();   // never handed to the world, so never saved
        BizData.Biz b = new BizData.Biz();
        b.id = "check"; b.name = "Check Co";
        b.members.put(owner, BizData.OWNER);
        b.members.put(partner, BizData.EMPLOYEE);
        bd.biz.put(b.id, b);
        r.check("office: the owner may use his computer", TechOffice.mayUse(bd, null, owner, owner));
        r.check("office: someone in his company may use it", TechOffice.mayUse(bd, null, partner, owner));
        r.check("office: a stranger may not", !TechOffice.mayUse(bd, null, stranger.getUUID(), owner));
        r.check("office: someone in his company may not take it", !TechOffice.mayTake(null, partner, owner));
        r.check("office: the owner may take it", TechOffice.mayTake(null, owner, owner));
        r.check("office: only his own companies are listed", OfficeNet.companies(bd, stranger.getUUID()).isEmpty() && OfficeNet.companies(bd, owner).size() == 1);
        r.check("office: a company he is not in cannot be picked", !OfficeNet.member(bd, stranger.getUUID(), "check"));
        bd.biz.remove("check");
        r.check("office: a closed company falls back to all together", OfficeNet.validPick(bd, owner, "check").isEmpty());
        r.check("office: a desktop needs power, a laptop does not",
                !TechOffice.runs(OfficeBlock.Kind.DESKTOP, false) && TechOffice.runs(OfficeBlock.Kind.LAPTOP, false));
        done.run();
    }
}
