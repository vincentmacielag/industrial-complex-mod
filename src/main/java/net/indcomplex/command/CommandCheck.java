/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.command;

import net.indcomplex.core.Checks;
import net.indcomplex.machine.Jobs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.UUID;

/** "/indc check command": builds a console and a chest high in the air over unowned spawn ground, looks, and takes them away again. */
final class CommandCheck {
    private CommandCheck() {}

    static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        BlockPos at = spot(lv);
        if (!r.check("found empty air over unowned ground for the test console", at != null)) { r.done(); return; }
        BlockPos side = null, chestAt = at.offset(0, 0, 3);
        net.indcomplex.property.PropertyData property = net.indcomplex.property.PropertyData.get(lv);
        // claims that exist only while this runs (no setDirty, taken out again below)
        UUID owner = UUID.nameUUIDFromBytes("indcomplex command check".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        net.indcomplex.property.Claim mine = claim(999_901, owner, at.getX() - 4, at.getZ() - 2, at.getX() + 2, at.getZ() + 5);
        net.indcomplex.property.Claim theirs = claim(999_902, UUID.randomUUID(), at.getX() + 3, at.getZ() - 2, at.getX() + 4, at.getZ() + 5);
        try {
            BlockState main = Command.CONSOLE.get().defaultBlockState().setValue(CommandConsoleBlock.FACING, Direction.NORTH);
            side = at.relative(CommandConsoleBlock.toOther(main));
            lv.setBlock(at, main, 2);
            lv.setBlock(side, main.setValue(CommandConsoleBlock.HALF, CommandConsoleBlock.Half.SIDE), 2);
            lv.setBlock(chestAt, Blocks.CHEST.defaultBlockState(), 2);
            // taking the console apart gives back exactly one, whichever half is broken
            for (BlockPos broken : new BlockPos[]{at, side}) {
                clearItems(lv, at);
                lv.setBlock(at, main, 2);
                lv.setBlock(side, main.setValue(CommandConsoleBlock.HALF, CommandConsoleBlock.Half.SIDE), 2);
                lv.destroyBlock(broken, true);
                int n = 0;
                for (var item : lv.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(4)))
                    if (item.getItem().is(Command.CONSOLE.get().asItem())) n += item.getItem().getCount();
                r.check("breaking the " + (broken == at ? "left" : "right") + " half gives one console", n == 1 && lv.getBlockState(at).isAir() && lv.getBlockState(side).isAir(), n);
                clearItems(lv, at);
            }
            lv.setBlock(at, main, 2);
            lv.setBlock(side, main.setValue(CommandConsoleBlock.HALF, CommandConsoleBlock.Half.SIDE), 2);
            r.check("both halves of the console stand", lv.getBlockState(at).is(Command.CONSOLE.get()) && lv.getBlockState(side).is(Command.CONSOLE.get()));
            r.check("only the main half holds the data", lv.getBlockEntity(at) instanceof CommandConsoleBE && lv.getBlockEntity(side) == null);
            if (lv.getBlockEntity(at) instanceof CommandConsoleBE be) be.owner = owner;
            if (lv.getBlockEntity(chestAt) instanceof ChestBlockEntity c) c.setItem(0, new ItemStack(Items.IRON_INGOT, 37));
            ServerPlayer viewer = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(owner, "[command check]"));
            Site open = Site.of(lv, at, owner);
            String nothing = text(CommandStatus.snapshot(viewer, open, 3, true));
            r.check("off your own land the console shows no stock, only a hint", !open.contains(chestAt) && nothing.contains("own land") && !nothing.contains("37 x "), nothing);
            property.deeds.add(mine);
            Site site = Site.of(lv, at, owner);
            r.check("on your land it covers that land and no further", site.contains(chestAt) && !site.contains(at.offset(3, 0, 0)));
            r.check("the owner may use it, a stranger may not", site.member(owner) && !site.member(UUID.randomUUID()));
            r.check("without power the screen says so", CommandServer.powered(site) || text(CommandStatus.snapshot(viewer, site, 0)).contains("No power."));
            for (int page = 0; page < CommandStatus.PAGES.length; page++) {
                CompoundTag t = CommandStatus.snapshot(viewer, site, page, true);
                r.check("the " + CommandStatus.PAGES[page] + " page builds", !t.getList("lines", 10).isEmpty(), text(t));
            }
            String stock = text(CommandStatus.snapshot(viewer, site, java.util.Arrays.asList(CommandStatus.PAGES).indexOf("Stock"), true));
            r.check("the stock page counts the chest", stock.contains("37 x "), stock);
            int[] points = CommandStatus.snapshot(viewer, site, java.util.Arrays.asList(CommandStatus.PAGES).indexOf("Map"), true).getCompound("map").getIntArray("points");
            r.check("the map shows the console and nothing else here", points.length == 3 && points[2] == CommandMap.CONSOLE, points.length);
            r.check("the console has a job and a recipe", Jobs.get("command_console") != null);
            for (String part : new String[]{"display_panel", "control_deck"})
                r.check("the console part " + part + " is in the game", net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(net.indcomplex.core.Reg.id(part)));

            // lockdown with a fence gate and a siren; the land next door is a stranger's
            BlockPos gate = at.offset(-2, 0, 3), siren = at.offset(2, 0, 3), other = at.offset(3, 0, 3);
            CommandData data = CommandData.get(r.server);
            // the "switched off" point below ends every lockdown: command_restart's one is put back afterwards
            var others = data.posts.values().stream().filter(p -> p.locked && !p.pos.equals(at)).toList();
            try {
                BlockState openGate = Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN, true);
                lv.setBlock(gate, openGate, 2);
                lv.setBlock(other, openGate, 2);
                lv.setBlock(siren, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.indcomplex.core.Reg.id("alarm_siren")).defaultBlockState(), 2);
                property.deeds.add(theirs);
                if (lv.getBlockEntity(siren) instanceof net.indcomplex.security.AlarmSirenBlockEntity be) be.onLoad();   // placed this very tick: the game would tell it only next tick
                Site own = Site.of(lv, at, owner);
                r.check("a gate on your own land can be linked, a neighbour's cannot", Lockdown.usable(own, gate) && !Lockdown.usable(own, other));
                CommandData.Post post = data.post(lv, at);
                post.links.add(new CommandData.Link(gate, CommandData.DOOR, "Test gate"));
                post.links.add(new CommandData.Link(other, CommandData.DOOR, "Neighbour gate"));
                post.links.add(new CommandData.Link(siren, CommandData.SIREN, "Test siren"));
                Lockdown.start(own, "the check");
                r.check("lockdown shuts your linked gate", post.locked && !Lockdown.isOpen(lv, gate));
                r.check("a neighbour's gate does not react", Lockdown.isOpen(lv, other));
                var sirenState = lv.getBlockState(siren);
                r.check("lockdown sounds a linked siren", sirenState.hasProperty(net.indcomplex.security.AlarmSirenBlock.ACTIVE) && sirenState.getValue(net.indcomplex.security.AlarmSirenBlock.ACTIVE), sirenState);
                CompoundTag saved = data.save(new CompoundTag(), lv.registryAccess());
                CommandData.Post again = CommandData.load(saved, lv.registryAccess()).find(lv, at);
                r.check("links, holder and lockdown survive saving", again != null && again.locked && again.links.size() == 3 && again.holding.equals(own.holding()));
                r.check("lifting works without power", CommandServer.powered(own) || "Lockdown lifted. Doors stay shut.".equals(CommandServer.act(viewer, own, "lift", new CompoundTag())));
                Lockdown.lift(own, "the check");
                r.check("lifting leaves the gate shut and ends the lockdown", !post.locked && !Lockdown.isOpen(lv, gate));

                Lockdown.start(own, "the check");
                Lockdown.keep(r.server, false);
                r.check("switched off, a running lockdown ends and the links stay", !post.locked && post.links.size() == 3);

                Lockdown.start(own, "the check");
                mine.owner = UUID.randomUUID();   // the land is sold
                Lockdown.keep(r.server, true);
                r.check("when the land changes hands the lockdown ends and the links go", !post.locked && post.links.isEmpty());
                mine.owner = owner;

                // rights: a partner of the lot, a company, a stranger
                UUID partner = UUID.randomUUID(), buyer = owner, mate = UUID.randomUUID(), stranger = UUID.randomUUID();
                net.indcomplex.property.Claim second = claim(999_903, owner, at.getX() + 10, at.getZ(), at.getX() + 12, at.getZ() + 2);
                BlockPos there = new BlockPos(at.getX() + 11, at.getY(), at.getZ() + 1);
                property.deeds.add(second);
                try {
                    mine.partners.put(partner, "Partner");
                    Site all = Site.of(lv, at, owner), half = all.forViewer(partner, false);
                    r.check("the owner reaches both of their lots", all.forViewer(buyer, false).contains(there));
                    r.check("a lot partner reaches only the shared lot", all.member(partner) && !all.isOwner(partner) && half.contains(gate) && !half.contains(there));
                    r.check("a stranger reaches nothing", !all.member(stranger) && !all.isOwner(stranger));
                    mine.partners.clear();
                    var companies = net.indcomplex.business.BizData.get(r.server);
                    var firm = new net.indcomplex.business.BizData.Biz();
                    firm.id = "command_check";
                    firm.name = "Command Check Co";
                    firm.members.put(buyer, 0);
                    firm.members.put(mate, 0);
                    companies.biz.put(firm.id, firm);
                    try {
                        mine.biz = firm.id;
                        Site company = Site.of(lv, at, owner);
                        r.check("on company land another member has the buyer's rights", company.member(mate) && company.isOwner(mate) && company.forViewer(mate, false).contains(gate));
                        r.check("but not on the buyer's private lot", !company.contains(there) && !company.forViewer(mate, false).contains(there));
                        r.check("and a stranger has none on company land", !company.member(stranger) && !company.isOwner(stranger));
                        mine.biz = "";
                        Site privately = Site.of(lv, at, owner);
                        r.check("a company member has nothing on a private lot", !privately.member(mate) && !privately.isOwner(mate));
                    } finally {
                        mine.biz = "";
                        companies.biz.remove(firm.id);
                    }
                } finally {
                    mine.partners.clear();
                    property.deeds.remove(second);
                }
                r.check("the chest still holds 37 after the lockdowns", lv.getBlockEntity(chestAt) instanceof ChestBlockEntity c && c.getItem(0).getCount() == 37);
            } finally {
                property.deeds.remove(theirs);
                CommandData.Post post = data.find(lv, at);
                if (post != null) data.remove(post);
                others.forEach(p -> p.locked = true);
                data.setDirty();
                for (BlockPos p : new BlockPos[]{gate, siren, other}) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
            }

            // two panels side by side make one picture
            BlockPos w1 = at.offset(1, 0, 3), w2 = w1.west();
            try {
                lv.setBlock(w1, Command.WALL.get().defaultBlockState(), 2);
                lv.setBlock(w2, Command.WALL.get().defaultBlockState(), 2);
                if (lv.getBlockEntity(w1) instanceof VideoWallBE a && lv.getBlockEntity(w2) instanceof VideoWallBE b) {
                    a.console = at; b.console = at;
                    int[] pa = a.picture(), pb = b.picture();
                    r.check("two wall panels make one picture, drawn once", pa != null && pa[0] == 2 && pa[1] == 1 && pb == null);
                    CompoundTag view = a.look(lv);
                    r.check("the wall shows the status or says why not", view.contains("title") || view.contains("off"), view);
                } else r.check("wall panels stand", false);
            } finally {
                for (BlockPos p : new BlockPos[]{w1, w2}) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
            }

        } finally {
            property.deeds.remove(mine);
            if (lv.getBlockEntity(chestAt) instanceof ChestBlockEntity c) c.clearContent();
            for (BlockPos p : new BlockPos[]{chestAt, side, at}) if (p != null) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
        }
        r.check("the test blocks are gone again", lv.getBlockState(at).isAir() && lv.getBlockState(chestAt).isAir());
        r.done();
    }

    private static net.indcomplex.property.Claim claim(int id, UUID owner, int x0, int z0, int x1, int z1) {
        var c = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.DEED, id);
        c.x0 = x0; c.z0 = z0; c.x1 = x1; c.z1 = z1; c.owner = owner;
        return c;
    }

    /**
     * "/indc check command_restart", for a test world only, run twice: the first run builds a locked down console with a chest and a
     * shut gate and leaves them; after a restart the second run looks that nothing changed, lifts it and takes everything away.
     */
    static void restart(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        BlockPos s = lv.getSharedSpawnPos(), at = new BlockPos(s.getX() - 6, lv.getMaxBuildHeight() - 12, s.getZ() - 6);
        lv.getChunkAt(at);
        BlockState main = Command.CONSOLE.get().defaultBlockState().setValue(CommandConsoleBlock.FACING, Direction.NORTH);
        BlockPos side = at.relative(CommandConsoleBlock.toOther(main)), chest = at.offset(0, 0, 3), gate = at.offset(-2, 0, 3);
        for (BlockPos p : new BlockPos[]{side, chest, gate}) lv.getChunkAt(p);
        CommandData data = CommandData.get(r.server);
        CommandData.Post post = data.find(lv, at);
        UUID owner = UUID.nameUUIDFromBytes("indcomplex command restart".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (post == null) {
            lv.setBlock(at, main, 2);
            lv.setBlock(side, main.setValue(CommandConsoleBlock.HALF, CommandConsoleBlock.Half.SIDE), 2);
            lv.setBlock(chest, Blocks.CHEST.defaultBlockState(), 2);
            lv.setBlock(gate, Blocks.OAK_FENCE_GATE.defaultBlockState(), 2);
            if (lv.getBlockEntity(at) instanceof CommandConsoleBE be) { be.owner = owner; be.setChanged(); }
            if (lv.getBlockEntity(chest) instanceof ChestBlockEntity c) c.setItem(0, new ItemStack(Items.IRON_INGOT, 37));
            post = data.post(lv, at);
            post.links.add(new CommandData.Link(gate, CommandData.DOOR, "Restart gate"));
            post.locked = true;
            data.setDirty();
            r.check("set up, now restart the server and run it again", lv.getBlockState(at).is(Command.CONSOLE.get()));
        } else {
            r.check("after the restart the chest holds 37", lv.getBlockEntity(chest) instanceof ChestBlockEntity c && c.getItem(0).getCount() == 37);
            r.check("after the restart the console and its owner are there", lv.getBlockEntity(at) instanceof CommandConsoleBE be && owner.equals(be.owner) && lv.getBlockState(side).is(Command.CONSOLE.get()));
            r.check("after the restart the lockdown and its link are there", post.locked && post.links.size() == 1);
            r.check("after the restart the gate is still shut", lv.getBlockState(gate).is(Blocks.OAK_FENCE_GATE) && !Lockdown.isOpen(lv, gate));
            data.remove(post);
            if (lv.getBlockEntity(chest) instanceof ChestBlockEntity c) c.clearContent();
            for (BlockPos p : new BlockPos[]{chest, gate, side, at}) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
        }
        r.done();
    }

    private static void clearItems(ServerLevel lv, BlockPos at) {
        lv.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(4)).forEach(net.minecraft.world.entity.Entity::discard);
    }

    private static String text(CompoundTag t) {
        ListTag l = t.getList("lines", 10);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.size(); i++) b.append(l.getCompound(i).getString("s")).append(" | ");
        return b.toString();
    }

    private static BlockPos spot(ServerLevel lv) {
        BlockPos s = lv.getSharedSpawnPos();
        for (int i = 0; i < 40; i++) {
            BlockPos p = new BlockPos(s.getX() + i % 8 * 2, lv.getMaxBuildHeight() - 20, s.getZ() + i / 8 * 4);
            lv.getChunkAt(p);
            boolean free = Site.claimAt(lv, p.getX(), p.getZ()) == null;
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-3, -1, -1), p.offset(3, 2, 4))) if (!lv.getBlockState(q).isAir()) free = false;
            if (free) return p;
        }
        return null;
    }
}
