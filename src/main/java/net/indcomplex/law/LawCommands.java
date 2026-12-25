/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.law;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.indcomplex.security.Wanted;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** /indc police ... (op level 2): dev + test helpers. */
public final class LawCommands {
    private LawCommands() {}
    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(Commands.literal("police")
            .then(Commands.literal("station")
                .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> station(c.getSource(), BlockPosArgument.getBlockPos(c, "pos"), 0))
                    .then(Commands.argument("rot", IntegerArgumentType.integer(0, 3)).executes(c -> station(c.getSource(), BlockPosArgument.getBlockPos(c, "pos"), IntegerArgumentType.getInteger(c, "rot"))))))
            .then(Commands.literal("jail").executes(c -> jail(c.getSource())))
            .then(Commands.literal("release").executes(c -> { Arrest.release(c.getSource().getPlayerOrException(), false); return 1; }))
            .then(Commands.literal("poster").executes(c -> { PoliceDirector.forcePosters(c.getSource().getServer()); c.getSource().sendSuccess(() -> Component.literal("posters sent"), false); return 1; }))
            .then(Commands.literal("status").executes(c -> status(c.getSource())))
            .then(Commands.literal("spawn")
                .then(Commands.literal("cruiser").executes(c -> spawn(c.getSource(), 0)))
                .then(Commands.literal("van").executes(c -> spawn(c.getSource(), 1)))
                .then(Commands.literal("heli").executes(c -> spawn(c.getSource(), 2)))
                .then(Commands.literal("officer").executes(c -> spawn(c.getSource(), 3)))
                .then(Commands.literal("swat").executes(c -> spawn(c.getSource(), 4)))
                .then(Commands.literal("board").executes(c -> spawn(c.getSource(), 5))))));
    }
    private static int station(CommandSourceStack s, BlockPos at, int rot) {
        Stations.devBuild(s.getLevel(), at, rot, false);
        s.sendSuccess(() -> Component.literal("Police station queued at " + at.toShortString() + " rot " + rot + " (builds in slices once chunks are ready)"), true);
        return 1;
    }
    private static int jail(CommandSourceStack s) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        p.getPersistentData().putBoolean("indc_force_bust", true);
        if (Wanted.level(p) < 3) Wanted.raise(p, 3, 0);
        Arrest.bust(p, null);
        p.getPersistentData().remove("indc_force_bust");
        return 1;
    }
    private static int status(CommandSourceStack s) {
        LawData d = LawData.get(s.getServer());
        int cars = 0, helis = 0, cops = 0;
        for (var u : Law.UNITS) { if (u instanceof PoliceCar) cars++; else if (u instanceof PoliceHeli) helis++; else cops++; }
        String m = "stations=" + d.stations.size() + " jailed=" + d.jailed.size() + " cars=" + cars + " helis=" + helis + " officers=" + cops + " squads=" + PoliceDirector.squadCount() + " barriers=" + d.barriers.size() + " last=" + PoliceDirector.lastStatus;
        for (var st : d.stations) m += "\n  #" + st.id + " " + st.name + " front=" + st.front.toShortString() + " cells=" + st.cells.size() + " bays=" + st.bays.size();
        final String mm = m;
        s.sendSuccess(() -> Component.literal(mm), false);
        return 1;
    }
    private static int spawn(CommandSourceStack s, int what) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException(); ServerLevel l = p.serverLevel();
        var f = p.getLookAngle().multiply(1, 0, 1).normalize().scale(7);
        double x = p.getX() + f.x, z = p.getZ() + f.z, y = p.getY();
        switch (what) {
            case 0, 1 -> PoliceCar.spawn(l, x, y, z, p.getYRot() + 90, what, PoliceCar.BLOCK);
            case 2 -> { PoliceHeli h = PoliceHeli.spawn(l, x, y + 12, z, p.getYRot() + 180, true); if (h != null) h.dispatch(p, l.getGameTime()); }
            case 3 -> PoliceOfficer.spawn(l, x, y, z, PoliceOfficer.PATROL);
            case 4 -> PoliceOfficer.spawn(l, x, y, z, PoliceOfficer.SWAT);
            default -> l.setBlock(BlockPos.containing(x, y, z), LawBlocks.BOARD.get().defaultBlockState().setValue(LawBlocks.WantedBoardBlock.FACING, p.getDirection().getOpposite()), 3);
        }
        return 1;
    }
}
