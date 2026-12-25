/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.indcomplex.IndComplex;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Prices;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.UUID;

/** Test only (op commands): a fake player so shipping can be tested on a windowless server. /indcship bot start | run <cmd> | pos x y z | tpdest | give <item> <n> | money <n> | status */
final class DevBot {
    static final UUID ID = UUID.nameUUIDFromBytes("indc_ship_bot".getBytes());
    private static BotPlayer bot;
    private DevBot() {}

    static final class BotPlayer extends FakePlayer {
        BotPlayer(net.minecraft.server.level.ServerLevel lv) { super(lv, new GameProfile(ID, "ShipBot")); }
        @Override public void sendSystemMessage(Component c) { IndComplex.LOG.info("[bot<-] {}", c.getString()); }
        @Override public void displayClientMessage(Component c, boolean bar) { IndComplex.LOG.info("[bot<-{}] {}", bar ? "bar" : "chat", c.getString()); }
    }

    /** the online owner of a shipment: a real player, or the test bot */
    static ServerPlayer who(MinecraftServer sv, UUID id) {
        ServerPlayer p = sv.getPlayerList().getPlayer(id);
        if (p == null && bot != null && ID.equals(id) && bot.level() == sv.overworld()) return bot;
        return p;
    }

    /** the test bot, made at spawn if there is none (the console command and the self-check) */
    static ServerPlayer start(MinecraftServer sv) {
        if (bot == null || bot.level() != sv.overworld()) { bot = new BotPlayer(sv.overworld()); var sp = sv.overworld().getSharedSpawnPos(); bot.setPos(sp.getX() + .5, sp.getY(), sp.getZ() + .5); }
        return bot;
    }

    static void tick() { if (bot != null) bot.tickCount++; }   // a fake player is not ticked by the server: give it a clock so fight timers run

    static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> command() {
        return Commands.literal("bot")
                .then(Commands.literal("start").executes(c -> {
                    MinecraftServer sv = c.getSource().getServer();
                    start(sv);
                    Bank.deposit(bot, 0, "bot");
                    c.getSource().sendSuccess(() -> Component.literal("bot at " + bot.blockPosition().toShortString()), false); return 1; }))
                .then(Commands.literal("run").then(Commands.argument("cmd", StringArgumentType.greedyString()).executes(c -> {
                    if (bot == null) { c.getSource().sendFailure(Component.literal("no bot")); return 0; }
                    String cmd = StringArgumentType.getString(c, "cmd");
                    IndComplex.LOG.info("[bot->] {}", cmd);
                    bot.server.getCommands().performPrefixedCommand(bot.createCommandSourceStack().withPermission(4), cmd);
                    return 1; })))
                .then(Commands.literal("pos").then(Commands.argument("p", StringArgumentType.greedyString()).executes(c -> {
                    String[] a = StringArgumentType.getString(c, "p").split(" ");
                    bot.setPos(Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2]));
                    return 1; })))
                .then(Commands.literal("tpdest").executes(c -> {
                    for (ShipData.Shipment x : ShipData.get(c.getSource().getServer()).list) if (x.stage == ShipData.CARRY && x.destPos() != null) {
                        var b = x.destPos(); bot.setPos(b.getX() + .5, b.getY() + 1, b.getZ() + 2.5);
                        IndComplex.LOG.info("[bot] moved to the drop-off of #{} {} {}", x.id, x.destName, b.toShortString()); return 1; }
                    IndComplex.LOG.info("[bot] no carry shipment"); return 0; }))
                .then(Commands.literal("give").then(Commands.argument("g", StringArgumentType.greedyString()).executes(c -> {
                    String[] a = StringArgumentType.getString(c, "g").split(" ");
                    Bank.give(bot, new ItemStack(Prices.item(a[0]), Integer.parseInt(a[1]))); return 1; })))
                .then(Commands.literal("money").then(Commands.argument("n", StringArgumentType.word()).executes(c -> {
                    Bank.deposit(bot, Long.parseLong(StringArgumentType.getString(c, "n")), "bot"); return 1; })))
                .then(Commands.literal("hurt").executes(c -> {
                    var z = net.minecraft.world.entity.EntityType.ZOMBIE.create(bot.serverLevel());
                    z.setPos(bot.getX() + 1, bot.getY(), bot.getZ()); bot.serverLevel().addFreshEntity(z);
                    bot.setLastHurtByMob(z);   // what LivingEntity.hurt does on a real mob hit (the fake player itself is invulnerable)
                    IndComplex.LOG.info("[bot] hit by a zombie at tick {} inFight={}", bot.tickCount, Travel.inFight(bot)); return 1; }))
                .then(Commands.literal("fight").executes(c -> { IndComplex.LOG.info("[bot] tick {} inFight={}", bot.tickCount, Travel.inFight(bot)); return 1; }))
                .then(Commands.literal("toport").executes(c -> {
                    for (var port : net.indcomplex.naval.NavalData.get(bot.serverLevel()).ports.values()) if (port.hasLayout()) {
                        var b = port.dockBlock(); bot.serverLevel().getChunk(b); bot.setPos(b.getX() + .5, b.getY() + 1, b.getZ() + .5);
                        IndComplex.LOG.info("[bot] at port {} {}", port.name, b.toShortString()); return 1; }
                    IndComplex.LOG.info("[bot] no port with a layout yet: {}", net.indcomplex.naval.NavalData.get(bot.serverLevel()).ports.size()); return 0; }))
                .then(Commands.literal("count").executes(c -> {
                    String[] ids = {"minecraft:iron_ingot", "minecraft:gold_ingot", "minecraft:copper_ingot", "minecraft:coal", "minecraft:redstone", "minecraft:cobblestone"};
                    StringBuilder sb = new StringBuilder();
                    for (String id : ids) {
                        int inv = countItem(id), box = 0; var it = Prices.item(id);
                        var lv = bot.serverLevel(); var bp = bot.blockPosition();
                        for (int x = -12; x <= 12; x++) for (int y = -3; y <= 3; y++) for (int z = -12; z <= 12; z++)
                            if (lv.getBlockEntity(bp.offset(x, y, z)) instanceof net.minecraft.world.Container ct) for (int i = 0; i < ct.getContainerSize(); i++) if (ct.getItem(i).is(it)) box += ct.getItem(i).getCount();
                        sb.append(' ').append(id.substring(10)).append('=').append(inv).append('+').append(box);
                    }
                    IndComplex.LOG.info("[bot] COUNT (inventory+crates within 12 blocks){}", sb); return 1; }))
                .then(Commands.literal("status").executes(c -> {
                    MinecraftServer sv = c.getSource().getServer();
                    int tagged = 0;
                    for (var lv : sv.getAllLevels()) for (Entity e : lv.getAllEntities()) if (e.getTags().contains("indc_ship")) tagged++;
                    int parcels = 0; for (ShipData.Shipment s : ShipData.get(sv).list) if (s.stage == ShipData.CARRY && bot != null) parcels += Ship.parcelsHeld(bot, s.id);
                    ShipData d = ShipData.get(sv);
                    StringBuilder sb = new StringBuilder();
                    for (ShipData.Shipment s : d.list) sb.append(" #").append(s.id).append(":").append(s.method).append("/st").append(s.stage);
                    IndComplex.LOG.info("[bot] STATUS balance={} shipments={}{} parcelsHeld={} indc_ship_entities={} ironIngots={} pos={}", bot == null ? -1 : Bank.balance(bot), d.list.size(), sb,
                            parcels, tagged, bot == null ? -1 : countItem("minecraft:iron_ingot"), bot == null ? "-" : bot.blockPosition().toShortString());
                    return 1; }));
    }
    private static int countItem(String id) {
        int n = 0; var it = Prices.item(id);
        for (ItemStack s : bot.getInventory().items) if (s.is(it)) n += s.getCount();
        return n;
    }
}
