/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.garrison;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.indcomplex.compound.Compounds;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.property.Claim;
import net.indcomplex.sentry.Sentry;
import net.indcomplex.sentry.SentryBE;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;
import java.util.Set;

public final class Garrison {
    private Garrison() {}
    public static final String COMPANY = "bulwark_security";

    public static final DeferredBlock<BarracksBlock> BARRACKS = Reg.BLOCKS.register("barracks",
            () -> new BarracksBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).strength(3f, 8f).noOcclusion().sound(SoundType.METAL)));
    public static final DeferredBlock<AmmoDumpBlock> AMMO_DUMP = Reg.BLOCKS.register("ammo_dump",
            () -> new AmmoDumpBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4f, 10f).noOcclusion().sound(SoundType.METAL)));
    public static final DeferredItem<BlockItem> BARRACKS_ITEM = Reg.item("barracks", p -> new BlockItem(BARRACKS.get(), p), Reg.Tab.DEFENSE);
    public static final DeferredItem<BlockItem> AMMO_DUMP_ITEM = Reg.item("ammo_dump", p -> new BlockItem(AMMO_DUMP.get(), p), Reg.Tab.DEFENSE);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AmmoDumpBE>> DUMP_BE =
            Reg.BLOCK_ENTITIES.register("ammo_dump", () -> BlockEntityType.Builder.of(AmmoDumpBE::new, AMMO_DUMP.get()).build(null));
    public static final DeferredHolder<EntityType<?>, EntityType<HiredGuard>> GUARD = Reg.ENTITIES.register("hired_guard",
            () -> EntityType.Builder.<HiredGuard>of(HiredGuard::new, MobCategory.MISC).sized(0.6f, 1.95f).clientTrackingRange(10).build("hired_guard"));
    public static final DeferredHolder<EntityType<?>, EntityType<AmmoRunner>> RUNNER = Reg.ENTITIES.register("ammo_runner",
            () -> EntityType.Builder.<AmmoRunner>of(AmmoRunner::new, MobCategory.MISC).sized(0.6f, 1.95f).clientTrackingRange(10).build("ammo_runner"));

    public static void init(IEventBus modBus) {
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, GarrisonConfig.SPEC, "indcomplex-garrison.toml");
        modBus.addListener((EntityAttributeCreationEvent e) -> { e.put(GUARD.get(), HiredGuard.attributes().build()); e.put(RUNNER.get(), AmmoRunner.attributes().build()); });
        modBus.addListener((RegisterCapabilitiesEvent e) -> e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, DUMP_BE.get(), (be, side) -> be.input()));
        modBus.addListener(GarrisonNet::register);
        SiteSecCheck.register();   // sitesec
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> Respawns.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener(Garrison::commands);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { Compounds.clear(); AmmoRunner.clear(); AmmoStores.clear(); });
        Set<String> sold = Set.of("indcomplex:barracks", "indcomplex:ammo_dump");
        Companies.register(COMPANY, "Bulwark Security", Companies.Kind.SUPPLIER, "salesperson", "barracks and ammo dumps for your own guard force");
        Shops.price("indcomplex:barracks", 18000, Shops.ARMS);
        Shops.price("indcomplex:ammo_dump", 12000, Shops.ARMS);
        Shops.SELLERS.put(COMPANY, (id, day) -> sold.contains(id) ? 1.0 : 0);
        Shops.BUYERS.put(COMPANY, (id, day) -> sold.contains(id) ? 0.6 : 0);
    }

    /** Staff limit: a base number plus one per N square blocks of deed land, capped. */
    public static int cap(ServerPlayer p) {
        long area = 0;
        for (Claim c : Compounds.territory(p.server, p.getUUID())) area += (long) (c.x1 - c.x0 + 1) * (c.z1 - c.z0 + 1);
        if (area == 0) return 0;
        return (int) Math.min(GarrisonConfig.MAX_CAP.get(), GarrisonConfig.MIN_CAP.get() + area / GarrisonConfig.BLOCKS_PER_GUARD.get());
    }

    /** A standable spot at or next to p. */
    public static BlockPos freeSpot(ServerLevel lv, BlockPos p) {
        for (int r = 0; r <= 4; r++)
            for (int dy : new int[]{0, -1, 1, -2, 2})
                for (int dx = -r; dx <= r; dx++)
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        BlockPos q = p.offset(dx, dy, dz);
                        if (lv.getBlockState(q).getCollisionShape(lv, q).isEmpty() && lv.getBlockState(q.above()).getCollisionShape(lv, q.above()).isEmpty()
                                && !lv.getBlockState(q.below()).getCollisionShape(lv, q.below()).isEmpty()) return q;
                    }
        return p;
    }

    // ------------------------------------------------------------------ operator commands
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(Commands.literal("garrison").requires(s -> s.hasPermission(2))
                .then(Commands.literal("demo").then(Commands.argument("n", IntegerArgumentType.integer(0, 24)).executes(c -> demo(c.getSource(), IntegerArgumentType.getInteger(c, "n")))))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("open").executes(c -> { GarrisonNet.sendForce(c.getSource().getPlayerOrException(), true); return 1; }))
                .then(Commands.literal("dump").executes(c -> openDump(c.getSource())))));
    }

    private static BlockPos ground(ServerLevel lv, BlockPos p) { return freeSpot(lv, p); }

    private static int demo(CommandSourceStack src, int n) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        ServerLevel lv = p.serverLevel();
        BlockPos o = p.blockPosition();
        BlockPos b = ground(lv, o.offset(-3, 0, 4)), d = ground(lv, o.offset(3, 0, 4)), s = ground(lv, o.offset(0, 0, 9));
        lv.setBlockAndUpdate(b, BARRACKS.get().defaultBlockState());
        GarrisonData.get(lv).addBarracks(p.getUUID(), b);
        lv.setBlockAndUpdate(d, AMMO_DUMP.get().defaultBlockState());
        if (lv.getBlockEntity(d) instanceof AmmoDumpBE be) {
            be.setOwner(p.getUUID());
            be.put(Sentry.CAN_762.get(), 40);
            be.put(net.indcomplex.defense.GunType.ASSAULT.ammo(), 2000);
        }
        lv.setBlockAndUpdate(s, Sentry.RIFLE.get().defaultBlockState());
        if (lv.getBlockEntity(s) instanceof SentryBE be) be.setOwner(p);
        for (int i = 0; i < n; i++) {
            HiredGuard g = HiredGuard.create(lv, freeSpot(lv, o.offset((i % 6) * 2 - 5, 0, 6 + i / 6 * 2)), p.getUUID(), i % 3, null);
            if (g == null) continue;
            g.free = true; g.home = b; g.armor = i % 4; g.weapon = i % 3; g.nvg = i % 4 == 1; g.medkits = 1;
            g.applyGear(); GarrisonData.get(lv).note(g.getUUID(), g);
        }
        for (int i = 0; i < 2; i++) {
            AmmoRunner r = AmmoRunner.create(lv, freeSpot(lv, d.offset(i, 0, -1)), p.getUUID(), null);
            if (r != null) GarrisonData.get(lv).note(r.getUUID(), r);
        }
        src.sendSuccess(() -> Component.literal("[garrison] demo: barracks " + b.toShortString() + ", dump " + d.toShortString() + ", sentry " + s.toShortString() + ", " + n + " guards, 2 runners"), true);
        return 1;
    }

    private static int status(CommandSourceStack src) {
        ServerLevel lv = src.getLevel();
        GarrisonData d = GarrisonData.get(lv);
        StringBuilder sb = new StringBuilder("[garrison] staff=" + d.roster.size() + " pending=" + d.tickets.size() + " barracks=" + d.barracks.values().stream().mapToInt(Set::size).sum());
        for (var t : d.roster.values()) sb.append("\n[garrison] ").append(t.getString("l"));
        for (var dev : Compounds.all(lv)) {
            sb.append("\n[garrison] device ").append(dev.kind()).append(" fill=").append(String.format("%.2f", dev.ammoFill()));
            if (dev instanceof AmmoDumpBE b) sb.append(" stored=").append(b.total());
        }
        String out = sb.toString();
        org.slf4j.LoggerFactory.getLogger("garrison").info(out);
        src.sendSuccess(() -> Component.literal(out), false);
        return 1;
    }

    private static int openDump(CommandSourceStack src) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        for (var d : Compounds.near(p.serverLevel(), p.blockPosition(), 32)) if (d instanceof AmmoDumpBE be) { GarrisonNet.sendDump(p, be, true); return 1; }
        return 0;
    }
}
