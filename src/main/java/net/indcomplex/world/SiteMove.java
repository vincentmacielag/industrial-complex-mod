/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Operator only: {@code /indc sitemove <site> <fromX> <fromZ> <toX> <toZ>} moves the map marker of a site and the home of its staff. Does nothing unless typed. */
final class SiteMove {
    private SiteMove() {}

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(Commands.literal("sitemove")
                .then(Commands.argument("site", StringArgumentType.word())
                .then(Commands.argument("fromX", IntegerArgumentType.integer()).then(Commands.argument("fromZ", IntegerArgumentType.integer())
                .then(Commands.argument("toX", IntegerArgumentType.integer()).then(Commands.argument("toZ", IntegerArgumentType.integer())
                        .executes(c -> move(c.getSource(), StringArgumentType.getString(c, "site"),
                                IntegerArgumentType.getInteger(c, "fromX"), IntegerArgumentType.getInteger(c, "fromZ"),
                                IntegerArgumentType.getInteger(c, "toX"), IntegerArgumentType.getInteger(c, "toZ"))))))))));
    }

    private static int move(CommandSourceStack src, String id, int fx, int fz, int tx, int tz) {
        Sites.Site s = Sites.get(id);
        if (s == null) return refuse(src, "no site called " + id);
        var level = src.getServer().overworld();
        WorldData d = WorldData.get(level);
        int at = -1;
        for (int i = 0; i < d.structures.size(); i++) {
            WorldData.Entry o = d.structures.get(i);
            if (o.id().equals(id) && Math.abs(o.x() - fx) <= 16 && Math.abs(o.z() - fz) <= 16) { at = i; break; }
        }
        if (at < 0) return refuse(src, "there is no " + id + " marker at " + fx + " " + fz);
        for (int i = 0; i < d.structures.size(); i++) {
            WorldData.Entry o = d.structures.get(i);
            if (i != at && Math.abs(o.x() - tx) <= 64 && Math.abs(o.z() - tz) <= 64) return refuse(src, o.name() + " already stands at " + o.x() + " " + o.z());
        }
        WorldData.Entry old = d.structures.get(at);
        d.structures.set(at, new WorldData.Entry(old.id(), old.name(), tx, tz));
        d.setDirty();
        int half = Math.max(s.sx(), s.sz()) / 2 + 2, staff = 0;
        for (IndustrialNpc n : level.getEntities(EntityTypeTest.forClass(IndustrialNpc.class), n -> !n.isHired()
                && Math.abs(n.homePos().getX() - fx) <= half && Math.abs(n.homePos().getZ() - fz) <= half)) {
            BlockPos h = n.homePos().offset(tx - fx, 0, tz - fz);
            n.setup(n.company(), n.role(), n.skin(), n.npcName(), h);
            staff++;
        }
        final int moved = staff;
        src.sendSuccess(() -> Component.literal("Moved the " + old.name() + " marker to " + tx + " " + tz + " (" + moved + " staff homes moved)"), true);
        return 1;
    }

    private static int refuse(CommandSourceStack src, String why) {
        src.sendFailure(Component.literal("sitemove refused: " + why + ". Nothing changed."));
        return 0;
    }
}
