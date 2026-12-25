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
import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;

/** World module: industrial NPCs, hired machinists, the Industrial Exchange spawn town, worldgen industrial sites. */
public final class World {
    private World() {}

    public static final DeferredHolder<EntityType<?>, EntityType<IndustrialNpc>> NPC = Reg.ENTITIES.register("industrial_npc",
            () -> EntityType.Builder.of(IndustrialNpc::new, MobCategory.MISC).sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(10).updateInterval(3).build("industrial_npc"));
    public static final DeferredItem<Item> CONTRACT = Reg.item("machinist_contract", MachinistContractItem::new, Reg.Tab.ECONOMY);
    public static final java.util.Map<String, DeferredItem<Item>> CONTRACTS = new java.util.LinkedHashMap<>();
    public static final DeferredItem<Item> CLIPBOARD = Reg.item("task_clipboard", TaskClipboardItem::new, Reg.Tab.ECONOMY);
    static {
        CONTRACTS.put("machinist", CONTRACT);
        for (String r : new String[]{"loader", "hauler", "salesperson", "guard"})
            CONTRACTS.put(r, Reg.item(r + "_contract", p -> new WorkerContractItem(p, r), Reg.Tab.ECONOMY));
    }
    public static final DeferredHolder<StructureType<?>, StructureType<IndStructure>> STRUCTURE_TYPE =
            Reg.STRUCTURE_TYPES.register("industrial_site", () -> () -> IndStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> PIECE =
            Reg.STRUCTURE_PIECES.register("industrial_site", () -> (StructurePieceType.ContextlessType) IndPiece::new);

    /** Worldgen threads queue structure records here; the server thread moves them into WorldData. */
    static final ConcurrentLinkedQueue<WorldData.Entry> PENDING = new ConcurrentLinkedQueue<>();
    private static volatile BlockPos townCenter;
    private static final int TOWN_HALF = 58;

    public static void init(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, WorldConfig.SPEC, "indcomplex-world.toml");
        FreshLand.init(); FreshCheck.init(); FreshGrade.init();   // mapjoin: update day, land outside the kept zone made again
        MapFix.init();
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(NPC.get(), IndustrialNpc.attributes().build()));
        Hooks.spawnNpc = (level, pos, company, role) -> {
            IndustrialNpc n = NPC.get().create(level);
            if (n == null) return null;
            n.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.random.nextInt(4) * 90f, 0);
            n.setup(company, role, role.equals("soldier") ? "soldier" : null, null, pos);
            level.addFreshEntity(n);
            return n;
        };
        Hooks.protectedArea = (level, pos) -> WorldConfig.PROTECT_SPAWN_TOWN.get() && inTown(pos);
        Hooks.structureFinders.add(World::nearby);
        Hooks.townCenter = lv -> townCenter != null ? townCenter : lv.getSharedSpawnPos();
        Hooks.services.put("machinist_union", World::hireMenu);
        NeoForge.EVENT_BUS.addListener(World::onStarted);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerAboutToStartEvent e) -> Hooks.reservedAreas.clear());   // boxes of the world played before
        NeoForge.EVENT_BUS.addListener(World::onTick);
        NeoForge.EVENT_BUS.addListener(World::onDetonate);
        NeoForge.EVENT_BUS.addListener(World::commands);
        NeoForge.EVENT_BUS.addListener(SiteMove::commands);
    }

    static int wageOf(String role) {
        return switch (role) { case "loader" -> WorldConfig.LOADER_WAGE.get(); case "hauler" -> WorldConfig.HAULER_WAGE.get();
            case "salesperson" -> WorldConfig.SALES_WAGE.get(); case "guard" -> WorldConfig.GUARD_WAGE.get(); default -> WorldConfig.MACHINIST_WAGE.get(); };
    }
    /** Machinists Hall: clickable hiring menu (signing fee = one day's wage). */
    static void hireMenu(ServerPlayer p) {
        p.sendSystemMessage(Component.literal("Machinists Hall - sign a contract (fee = first day's wage):").withStyle(net.minecraft.ChatFormatting.GOLD));
        String[][] rows = {{"machinist", "Machinist: tends a machine, feeds stock, stores parts"}, {"loader", "Loader: moves stock between chests and machines"},
                {"hauler", "Hauler: carries stacks over any distance"}, {"salesperson", "Salesperson: sells a chest's items at market price minus a cut"},
                {"guard", "Guard: defends your property"}};
        for (String[] r : rows) {
            int w = wageOf(r[0]);
            p.sendSystemMessage(Component.literal(" [Hire " + r[0] + " $" + w + "/day] ").withStyle(s -> s.withColor(net.minecraft.ChatFormatting.GREEN)
                    .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/indcwork contract " + r[0]))
                    .withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, Component.literal(r[1]))))
                    .append(Component.literal(r[1]).withStyle(net.minecraft.ChatFormatting.GRAY)));
        }
        p.sendSystemMessage(Component.literal(" [Task clipboard $20] ").withStyle(s -> s.withColor(net.minecraft.ChatFormatting.AQUA)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/indcwork contract clipboard"))));
    }

    /** East of spawn, x +120..+480 and |z| <= 230 stays free for the property module's Industrial Park (measured from world origin = default spawn). */
    /** Kept free around the town: Industrial Park (east), casino and houses (west), train station and its line (south). */
    static boolean inReservedZone(int x, int z) { return (x >= 40 && x <= 480 && Math.abs(z) <= 230) || (x >= -330 && x <= 0 && Math.abs(z) <= 90) || (Math.abs(x) <= 330 && z >= 40 && z <= 160) || (x >= -150 && x <= 56 && z >= -215 && z <= -50); }

    static boolean inTown(BlockPos p) {
        BlockPos c = townCenter;
        return c != null && (Math.abs(p.getX() - c.getX()) <= TOWN_HALF && Math.abs(p.getZ() - c.getZ()) <= TOWN_HALF
                || p.getX() >= c.getX() - 150 && p.getX() <= c.getX() + 56 && p.getZ() >= c.getZ() - 210 && p.getZ() <= c.getZ() - 54);
    }

    private static void onDetonate(ExplosionEvent.Detonate e) {
        if (!WorldConfig.PROTECT_SPAWN_TOWN.get()) return;
        e.getAffectedBlocks().removeIf(World::inTown);
    }

    private static List<String> nearby(ServerLevel level, BlockPos from, int radius) {
        List<String> out = new ArrayList<>();
        WorldData d = WorldData.get(level.getServer().overworld());
        if (d.townBuilt) add(out, "Industrial Exchange (town)", d.townCenter.getX(), d.townCenter.getZ(), from, radius);
        for (WorldData.Entry e : d.structures) add(out, e.name(), e.x(), e.z(), from, radius);
        return out;
    }
    private static void add(List<String> out, String name, int x, int z, BlockPos from, int radius) {
        double dist = Math.sqrt((double) (x - from.getX()) * (x - from.getX()) + (double) (z - from.getZ()) * (z - from.getZ()));
        if (dist <= radius) out.add(name + " at " + x + ", " + z + " (" + Math.round(dist) + " m)");
    }

    // ---------------------------------------------------------------- town + registry upkeep
    private static void onStarted(ServerStartedEvent e) {
        ServerLevel ow = e.getServer().overworld();
        WorldData d = WorldData.get(ow);
        if (d.townBuilt) townCenter = d.townCenter;
        if (!d.townBuilt && WorldConfig.BUILD_TOWN.get()) buildTown(ow, d, ow.getSharedSpawnPos());
        SpawnRoads.reserve(ow, !d.townBuilt && WorldConfig.BUILD_TOWN.get());
        MarketSwap.arm(ow);   // older market halls -> the current one, once per world
    }

    /** Build the Industrial Exchange at spawn, plus a steel mill and scrapyard a short walk away; move spawn to the plaza. */
    public static void buildTown(ServerLevel ow, WorldData d, BlockPos at) {
        Sites.placeSliced(ow, Sites.get("industrial_exchange"), at.getX(), at.getZ(), Rotation.NONE, ow.getSeed(), null, center -> {
            if (center == null) { net.indcomplex.IndComplex.LOG.error("town recording failed"); return; }
            d.townBuilt = true; d.layout = 2; SafeSwap.done(ow, "market", MarketSwap.VERSION); SafeSwap.done(ow, "plaza_shops", MarketSwap.PLAZA); d.townCenter = center; townCenter = center;
            d.add(new WorldData.Entry("industrial_exchange", "Industrial Exchange (town)", center.getX(), center.getZ()));
            ow.setDefaultSpawnPos(Town.spawnPoint(center), 0);
            ow.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_SPAWN_RADIUS).set(0, ow.getServer());   // everybody starts at the same spot, looking at the town
            // outlying sites 150-300 blocks away, at angles chosen from the world seed
            java.util.Random r = new java.util.Random(ow.getSeed() ^ 0x5eedL);
            double a0 = r.nextDouble() * Math.PI * 2;
            placeNear(ow, d, "steel_mill", center, a0, 190 + r.nextInt(50));
            placeNear(ow, d, "scrapyard", center, a0 + 2.2 + r.nextDouble(), 170 + r.nextInt(60));
            d.setDirty();
        });
    }
    private static void placeNear(ServerLevel ow, WorldData d, String id, BlockPos center, double angle, int dist) {
        for (int tries = 0; tries < 32; tries++) {
            int x = center.getX() + (int) Math.round(Math.cos(angle) * dist), z = center.getZ() + (int) Math.round(Math.sin(angle) * dist);
            if (!net.indcomplex.core.ChunkGate.ready(ow, x - 2, z - 2, x + 2, z + 2)) { final double ang = angle; final int far = dist; net.indcomplex.world.SpawnRoads.later(() -> placeNear(ow, d, id, center, ang, far)); return; }
            int h = ow.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (h <= net.indcomplex.core.ChunkGate.sea(ow) + 1 && ow.getBlockState(new BlockPos(x, h - 1, z)).getFluidState().isEmpty() == false) { angle += 0.5; continue; }
            if (!ow.getFluidState(new BlockPos(x, h - 1, z)).isEmpty() || ow.getBlockState(new BlockPos(x, h - 1, z)).is(net.minecraft.world.level.block.Blocks.WATER)) { angle += 0.5; continue; }
            if (inReservedZone(x, z) || (townCenter != null && inReservedZone(x - townCenter.getX(), z - townCenter.getZ()))) { angle += 0.7; continue; }
            Sites.Site s = Sites.get(id);
            if (tries < 24 && crossed(d, s, x, z)) { angle += 0.6; dist += tries % 8 == 7 ? 60 : 0; continue; }
            Sites.placeSliced(ow, s, x, z, Rotation.getRandom(ow.random), ow.getSeed() + id.hashCode(), null, p -> { });
            d.add(new WorldData.Entry(id, s.name(), x, z));
            return;
        }
    }

    private static boolean crossed(WorldData d, Sites.Site s, int x, int z) {
        if (!net.indcomplex.core.KeepOut.on()) return false;
        int h = Math.max(s.sx(), s.sz()) / 2;
        if (net.indcomplex.core.KeepOut.onRoad(x - h, z - h, x + h, z + h)) return true;
        for (WorldData.Entry e : d.structures) {
            Sites.Site o = Sites.get(e.id());
            if (o == null) continue;
            int reach = h + Math.max(o.sx(), o.sz()) / 2 + 4;
            if (Math.abs(e.x() - x) < reach && Math.abs(e.z() - z) < reach) return true;
        }
        return false;
    }

    private static int tickCounter;
    private static void onTick(ServerTickEvent.Post e) {
        if (++tickCounter % 100 != 0 || PENDING.isEmpty()) return;
        WorldData d = WorldData.get(e.getServer().overworld());
        WorldData.Entry en;
        while ((en = PENDING.poll()) != null) d.add(en);
    }

    // ---------------------------------------------------------------- dev / ops commands
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcwork").then(Commands.literal("fire").then(Commands.argument("id", StringArgumentType.word()).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            try {
                var ent = p.serverLevel().getEntity(java.util.UUID.fromString(StringArgumentType.getString(c, "id")));
                if (ent instanceof IndustrialNpc n && p.getUUID().equals(n.owner()) && n.distanceTo(p) < 12) { n.fire(p); return 1; }
            } catch (IllegalArgumentException ignored) {}
            return 0;
        }))).then(Commands.literal("contract").then(Commands.argument("role", StringArgumentType.word()).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            String role = StringArgumentType.getString(c, "role");
            boolean clip = role.equals("clipboard");
            if (!clip && !CONTRACTS.containsKey(role)) return 0;
            long fee = clip ? 20 : wageOf(role);
            if (!Hooks.charge.charge(p, fee, "Hall fee: " + role)) { p.sendSystemMessage(Component.literal("You can't afford $" + fee + ".")); return 0; }
            var stack = new net.minecraft.world.item.ItemStack(clip ? CLIPBOARD.get() : CONTRACTS.get(role).get());
            if (!p.getInventory().add(stack)) p.drop(stack, false);
            p.sendSystemMessage(Component.literal((clip ? "Task clipboard" : role + " contract") + " purchased for $" + fee + "."));
            return 1;
        }))));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2))
                .then(Commands.literal("town").executes(c -> town(c.getSource().getLevel(), BlockPos.containing(c.getSource().getPosition()), c.getSource()))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> town(c.getSource().getLevel(), BlockPosArgument.getLoadedBlockPos(c, "pos"), c.getSource()))))
                .then(Commands.literal("build").then(Commands.argument("site", StringArgumentType.word())
                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Sites.ALL.keySet(), b))
                        .executes(c -> build(c.getSource(), StringArgumentType.getString(c, "site"), BlockPos.containing(c.getSource().getPosition()), 0))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> build(c.getSource(), StringArgumentType.getString(c, "site"), BlockPosArgument.getBlockPos(c, "pos"), 0))
                                .then(Commands.argument("rot", IntegerArgumentType.integer(0, 3))
                                        .executes(c -> build(c.getSource(), StringArgumentType.getString(c, "site"), BlockPosArgument.getBlockPos(c, "pos"), IntegerArgumentType.getInteger(c, "rot")))))))
                .then(Commands.literal("npc").then(Commands.argument("company", StringArgumentType.word())
                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Companies.ALL.keySet(), b))
                        .executes(c -> npc(c.getSource(), StringArgumentType.getString(c, "company"), "clerk"))
                        .then(Commands.argument("role", StringArgumentType.word())
                                .executes(c -> npc(c.getSource(), StringArgumentType.getString(c, "company"), StringArgumentType.getString(c, "role")))))));
    }

    private static int town(ServerLevel level, BlockPos at, net.minecraft.commands.CommandSourceStack src) {
        Sites.placeLive(level, Sites.get("industrial_exchange"), at.getX(), at.getZ(), Rotation.NONE, level.getSeed(), null);
        src.sendSuccess(() -> Component.literal("Built the Industrial Exchange at " + at.getX() + ", " + at.getZ()), true);
        return 1;
    }
    private static int build(net.minecraft.commands.CommandSourceStack src, String id, BlockPos at, int rot) {
        Sites.Site s = Sites.get(id);
        if (s == null) { src.sendFailure(Component.literal("Unknown site " + id)); return 0; }
        // BlockPosArgument.getBlockPos with ~ ~ ~ gives the player's block; use ground level there unless a y was typed
        BlockPos p = Sites.placeLive(src.getLevel(), s, at.getX(), at.getZ(), Rotation.values()[rot], src.getLevel().getSeed() + id.hashCode(), null);
        src.sendSuccess(() -> Component.literal("Built " + s.name() + " at " + p.getX() + ", " + p.getY() + ", " + p.getZ()), true);
        return 1;
    }
    private static int npc(net.minecraft.commands.CommandSourceStack src, String company, String role) {
        if (Companies.get(company) == null) { src.sendFailure(Component.literal("Unknown company " + company)); return 0; }
        var n = Hooks.spawnNpc.spawn(src.getLevel(), BlockPos.containing(src.getPosition()), company, role);
        return n == null ? 0 : 1;
    }
}
