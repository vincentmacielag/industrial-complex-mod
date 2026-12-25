/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.crime;

import com.mojang.brigadier.CommandDispatcher;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;

public final class Crime {
    private Crime() {}
    public static final DeferredBlock<CaseBlock> CASE = Reg.BLOCKS.register("jewel_case",
            () -> new CaseBlock(Properties.of().strength(1.0f, 3f).sound(SoundType.GLASS).noOcclusion().noLootTable()));
    public static final DeferredBlock<CounterBlock> COUNTER = Reg.BLOCKS.register("buyer_counter",
            () -> new CounterBlock(Properties.of().strength(-1f, 3600000f).sound(SoundType.WOOD).noOcclusion().noLootTable()));
    public static final DeferredBlock<DealerBlock> DEALER = Reg.BLOCKS.register("dealer_table",
            () -> new DealerBlock(Properties.of().strength(-1f, 3600000f).sound(SoundType.WOOD).noOcclusion().noLootTable()));

    public static void init(IEventBus modBus) {
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, CrimeConfig.SPEC, "indcomplex-crime.toml");
        Jewelry.init();
        CrimeEntities.INSURGENT.getId();
        Reg.item("jewel_case", p -> new BlockItem(CASE.get(), p), Tab.ECONOMY);
        Reg.item("buyer_counter", p -> new BlockItem(COUNTER.get(), p), Tab.ECONOMY);
        Reg.item("dealer_table", p -> new BlockItem(DEALER.get(), p), Tab.ECONOMY);
        Reg.item("insurgent_spawn_egg", p -> new DeferredSpawnEggItem(CrimeEntities.INSURGENT, 0x8A6A3A, 0x3B2A18, p), Tab.DEFENSE);
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(CrimeEntities.INSURGENT.get(), Insurgent.attributes().build()));

        Camp.init();
        Shops.init();
        LootSpots.init();
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            var s = e.getServer(); long gt = s.overworld().getGameTime();
            Events.tick(s);
            if (gt % 100 == 7) { CaseBlock.restock(s.overworld()); Camp.tick(s); }
            if (gt % 40 == 11) Shops.discover(s);
            if (gt % 40 == 23) Frisk.tick(s);
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) Events.died(p); });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> commands(e.getDispatcher()));
        LedgerJobs.init();
    }

    static void commands(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("hideouts").executes(c -> { var pl = c.getSource().getPlayerOrException(); StringBuilder b = new StringBuilder("Syndicate hideouts you know:");
            long[] ks = pl.getPersistentData().getLongArray(Shops.KEY); if (ks.length == 0) b.append(" none yet. Ask a Black Ledger contact for a tip-off."); for (long l : ks) { BlockPos q = BlockPos.of(l); b.append(" [").append(q.getX()).append(' ').append(q.getZ()).append(']'); }
            c.getSource().sendSuccess(() -> Component.literal(b.toString()), false); return 1; }));
        d.register(Commands.literal("crime").requires(s -> s.hasPermission(2))
                .then(Commands.literal("status").executes(c -> { c.getSource().sendSuccess(() -> Component.literal(Events.status()), false); return 1; }))
                .then(Commands.literal("event").then(Commands.argument("kind", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                    boolean ok = Events.start(c.getSource().getServer(), com.mojang.brigadier.arguments.StringArgumentType.getString(c, "kind"));
                    c.getSource().sendSuccess(() -> Component.literal(ok ? "started: " + Events.status() : "could not start (one already running, bad kind, or no spot)"), false); return ok ? 1 : 0; }))
                        .executes(c -> { boolean ok = Events.start(c.getSource().getServer(), null); c.getSource().sendSuccess(() -> Component.literal(ok ? "started: " + Events.status() : "could not start"), false); return ok ? 1 : 0; }))
                .then(Commands.literal("buildat").then(Commands.argument("kind", com.mojang.brigadier.arguments.StringArgumentType.word()).then(Commands.argument("x", com.mojang.brigadier.arguments.IntegerArgumentType.integer()).then(Commands.argument("z", com.mojang.brigadier.arguments.IntegerArgumentType.integer()).executes(c -> {
                    var lv = c.getSource().getServer().overworld(); int x = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "x"), z = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "z");
                    var f = Hooks.siteBuilders.get(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "kind")); if (f == null) return 0;
                    lv.getChunk(x >> 4, z >> 4); int g = net.indcomplex.townlife.Builder.ground(lv, x, z); if (g == Integer.MIN_VALUE) { c.getSource().sendFailure(Component.literal("no ground")); return 0; }
                    f.build(lv, new BlockPos(x, g, z), net.minecraft.world.level.block.Rotation.NONE, "", ""); return 1; })))))
                .then(Commands.literal("frisk").executes(c -> { var pl = c.getSource().getPlayerOrException();
                    var ring = Jewelry.stolen(Jewelry.RING.get(), 1); pl.getInventory().add(ring);
                    String nat = Hooks.nationAt.at(pl.serverLevel(), pl.blockPosition()); if (nat == null) nat = "ostrand";
                    String nn = nat; StringBuilder sb = new StringBuilder();
                    for (String n : net.indcomplex.factions.Nation.ALL.keySet()) sb.append(n).append(String.format(" %.0f%% ", Frisk.chance(pl, n) * 100));
                    c.getSource().sendSuccess(() -> Component.literal("catch chances: " + sb), false);
                    Frisk.seize(pl, nn, 1800); return 1; }))
                .then(Commands.literal("job").then(Commands.argument("type", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                    var pl = c.getSource().getPlayerOrException(); String t = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "type");
                    pl.getPersistentData().remove("indc_cjob"); LedgerJobs.start(pl, t); return 1; })))
                .then(Commands.literal("fast").then(Commands.argument("minutes", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 60)).executes(c -> { CrimeConfig.fast = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "minutes"); return 1; })))
                .then(Commands.literal("selftest").then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> SelfTest.run(c.getSource(), com.mojang.brigadier.arguments.StringArgumentType.getString(c, "name")))))
                .then(Commands.literal("smash").executes(c -> { var pl = c.getSource().getPlayerOrException(); int n = 0;
                    for (BlockPos q : BlockPos.betweenClosed(pl.blockPosition().offset(-12, -3, -12), pl.blockPosition().offset(12, 5, 12))) { var bs = pl.level().getBlockState(q);
                        if (bs.getBlock() instanceof CaseBlock && !bs.getValue(CaseBlock.BROKEN)) { CaseBlock.smash(pl.serverLevel(), q.immutable(), bs, pl); n++; break; } }
                    int fn = n; c.getSource().sendSuccess(() -> Component.literal("smashed " + fn + " case"), false); return n; }))
                .then(Commands.literal("shop").then(Commands.argument("kind", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                    var pl = c.getSource().getPlayerOrException(); String k = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "kind");
                    BlockPos at = pl.blockPosition().relative(pl.getDirection(), 12); int g = net.indcomplex.townlife.Builder.ground(pl.serverLevel(), at.getX(), at.getZ());
                    if (g == Integer.MIN_VALUE) g = pl.getBlockY() - 1;
                    var f = Hooks.siteBuilders.get(k); if (f == null) { c.getSource().sendFailure(Component.literal("kinds: shop_jewelry, shop_electronics, shop_pawn, syndicate_house, insurgent_camp")); return 0; }
                    f.build(pl.serverLevel(), new BlockPos(at.getX(), g, at.getZ()), net.minecraft.world.level.block.Rotation.NONE, Hooks.nationAt.at(pl.serverLevel(), at) == null ? "" : Hooks.nationAt.at(pl.serverLevel(), at), "");
                    c.getSource().sendSuccess(() -> Component.literal("building " + k + " ahead of you"), false); return 1; }))));
    }
}
