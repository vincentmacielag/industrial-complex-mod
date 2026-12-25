/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.arsenal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.defense.DefItems;
import net.indcomplex.defense.Defense;
import net.indcomplex.defense.GunItem;
import net.indcomplex.defense.GunType;
import net.indcomplex.defense.Gunplay;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Dev / test commands: /ars give|equip|ads|shoot|burst|reload|bench|rack (op level 2). */
public final class ArsCommands {
    private ArsCommands() {}
    public static void register(RegisterCommandsEvent e) { reg(e.getDispatcher()); }

    private static GunType find(String id) {
        for (GunType g : GunType.values()) if (g.id.equals(id)) return g;
        return null;
    }
    static ItemStack make(GunType g, Attach a) {
        ItemStack st = new ItemStack(DefItems.GUNS.get(g).get());
        st.set(Arsenal.ATTACH.get(), a);
        st.set(Defense.MAG.get(), GunItem.capacity(st));
        return st;
    }
    private static String dash(String s) { return s.equals("-") ? "" : s; }

    static void reg(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("ars").requires(s -> s.hasPermission(2))
            .then(Commands.literal("give").then(Commands.argument("gun", StringArgumentType.word()).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                GunType g = find(StringArgumentType.getString(c, "gun"));
                if (g == null) { c.getSource().sendFailure(Component.literal("unknown gun")); return 0; }
                p.getInventory().placeItemBackInInventory(make(g, Attach.NONE));
                return 1;
            })))
            .then(Commands.literal("equip").then(Commands.argument("gun", StringArgumentType.word())
                .then(Commands.argument("optic", StringArgumentType.word()).then(Commands.argument("muzzle", StringArgumentType.word())
                .then(Commands.argument("under", StringArgumentType.word()).then(Commands.argument("ext", BoolArgumentType.bool())
                .then(Commands.argument("camo", StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    GunType g = find(StringArgumentType.getString(c, "gun"));
                    if (g == null && StringArgumentType.getString(c, "gun").equals("rpg_launcher")) { p.getInventory().setItem(p.getInventory().selected, new ItemStack(DefItems.RPG_LAUNCHER.get())); return 1; }
                    if (g == null) return 0;
                    Attach a = new Attach(dash(StringArgumentType.getString(c, "optic")), dash(StringArgumentType.getString(c, "muzzle")), dash(StringArgumentType.getString(c, "under")),
                            BoolArgumentType.getBool(c, "ext"), StringArgumentType.getString(c, "camo"));
                    p.getInventory().setItem(p.getInventory().selected, make(g, a));
                    return 1;
                }))))))))
            .then(Commands.literal("ads").then(Commands.argument("on", BoolArgumentType.bool()).executes(c -> {
                PacketDistributor.sendToPlayer(c.getSource().getPlayerOrException(), new ArsNet.ForceAds(BoolArgumentType.getBool(c, "on")));
                return 1;
            })))
            .then(Commands.literal("shoot").executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); Gunplay.fire(p, p.getMainHandItem(), false); return 1; }))
            .then(Commands.literal("burst").then(Commands.argument("ticks", IntegerArgumentType.integer(1, 400)).then(Commands.argument("ads", BoolArgumentType.bool()).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                Arsenal.BURSTS.put(p.getUUID(), new int[]{IntegerArgumentType.getInteger(c, "ticks"), BoolArgumentType.getBool(c, "ads") ? 1 : 0});
                return 1;
            }))))
            .then(Commands.literal("reload").executes(c -> { Gunplay.startReload(c.getSource().getPlayerOrException()); return 1; }))
            .then(Commands.literal("bench").executes(c -> { PacketDistributor.sendToPlayer(c.getSource().getPlayerOrException(), new ArsNet.BenchOpen()); return 1; }))
            .then(Commands.literal("rack").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                ServerLevel l = c.getSource().getLevel();
                BlockPos p = BlockPosArgument.getLoadedBlockPos(c, "pos");
                GunType[] all = GunType.values();
                int gi = 0;
                for (int r = 0; r < 6; r++) {
                    BlockPos bp = p.east(r);
                    BlockState bs = ArsItems.RACK.get().defaultBlockState().setValue(GunRackBlock.FACING, Direction.SOUTH);
                    l.setBlock(bp, bs, 3);
                    if (l.getBlockEntity(bp) instanceof GunRackBlockEntity be)
                        for (int i = 0; i < 2 && gi < 12; i++, gi++) {
                            ItemStack st = gi < all.length ? make(all[gi], gi == 7 ? new Attach("", "", "", false, "none") : Attach.NONE) : new ItemStack(DefItems.RPG_LAUNCHER.get());
                            be.hang(st);
                        }
                }
                return 1;
            }))));
    }
}
