/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.regions;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.datafixers.util.Pair;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Regions module: regional markets + biome industry, rumors / GPS / Trade Atlas discovery. */
public final class Regions {
    private Regions() {}

    public static final DeferredHolder<StructureType<?>, StructureType<RStructure>> STRUCTURE_TYPE =
            Reg.STRUCTURE_TYPES.register("regional_site", () -> () -> RStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> PIECE =
            Reg.STRUCTURE_PIECES.register("regional_site", () -> (StructurePieceType.ContextlessType) RPiece::new);
    public static DeferredItem<Item> GPS, ATLAS;

    static final ConcurrentLinkedQueue<RegData.Entry> PENDING = new ConcurrentLinkedQueue<>();
    static final ConcurrentLinkedQueue<Canvas.NpcSpawn> NPC_QUEUE = new ConcurrentLinkedQueue<>();
    private static final List<Canvas.NpcSpawn> WAITING = new ArrayList<>();
    /** Town centre for the 600-block rule; updated at server start. */
    public static volatile int townX = 0, townZ = 0;
    private static final Map<UUID, RegData.Entry> TRACK = new ConcurrentHashMap<>();
    private static final Random RND = new Random();

    public static void init(IEventBus modBus) {
        RegionShops.init();
        GPS = Reg.item("gps_unit", p -> new GpsItem(p.stacksTo(1)), Reg.Tab.ECONOMY);
        ATLAS = Reg.item("trade_atlas", p -> new AtlasItem(p.stacksTo(1)), Reg.Tab.ECONOMY);
        Shops.price("indcomplex:gps_unit", 400, Shops.GEAR);
        Shops.price("indcomplex:trade_atlas", 60, Shops.GEAR);
        for (String co : new String[]{"volt_wire", "bedrock_builders"}) {
            Shops.Factor old = Shops.SELLERS.get(co);
            Shops.SELLERS.put(co, (id, day) -> id.equals("indcomplex:gps_unit") && co.equals("volt_wire") ? 1.0
                    : id.equals("indcomplex:trade_atlas") ? 1.0 : old != null ? old.of(id, day) : 0.0);
        }
        Reg.addToTab(Reg.Tab.PARTS, Reg.ITEMS.registerSimpleBlockItem(Pumpjack.BLOCK));
        Industry.init(modBus);
        modBus.addListener(Regions::payloads);
        Hooks.structureFinders.add(Regions::nearby);
        Hooks.rumorSources.add(Regions::rumorList);
        NeoForge.EVENT_BUS.addListener(Regions::started);
        NeoForge.EVENT_BUS.addListener(Regions::tick);
        NeoForge.EVENT_BUS.addListener(Regions::commands);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Regions::interact);
    }

    // ------------------------------------------------------------------ network
    public record AtlasPayload(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<AtlasPayload> TYPE = new Type<>(Reg.id("regions_atlas"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AtlasPayload> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, AtlasPayload::tag, AtlasPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    private static void payloads(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(AtlasPayload.TYPE, AtlasPayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.regions.RegionsClient.openAtlas(p.tag())));
    }

    // ------------------------------------------------------------------ items
    static final class GpsItem extends Item {
        GpsItem(Properties p) { super(p); }
        @Override public InteractionResultHolder<ItemStack> use(Level level, Player pl, InteractionHand hand) {
            if (!level.isClientSide && pl instanceof ServerPlayer sp) gpsPing(sp);
            return InteractionResultHolder.sidedSuccess(pl.getItemInHand(hand), level.isClientSide);
        }
    }
    static final class AtlasItem extends Item {
        AtlasItem(Properties p) { super(p); }
        @Override public InteractionResultHolder<ItemStack> use(Level level, Player pl, InteractionHand hand) {
            if (!level.isClientSide && pl instanceof ServerPlayer sp) openAtlas(sp);
            return InteractionResultHolder.sidedSuccess(pl.getItemInHand(hand), level.isClientSide);
        }
    }

    // ------------------------------------------------------------------ locating
    private static final Map<String, ResourceKey<Structure>> KEYS = new HashMap<>();
    static ResourceKey<Structure> key(String id) { return KEYS.computeIfAbsent(id, i -> ResourceKey.create(Registries.STRUCTURE, Reg.id(i))); }

    /** Nearest generated-or-not instance of a place type to 'from' (vanilla locate), or null. */
    static BlockPos locate(ServerLevel level, String placeId, BlockPos from, int radiusBlocks) {
        var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Optional<Holder.Reference<Structure>> h = reg.getHolder(key(placeId));
        if (h.isEmpty()) return null;
        try {
            Pair<BlockPos, Holder<Structure>> r = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(h.get()), from, Math.max(8, radiusBlocks / 16), false);
            return r == null ? null : r.getFirst();
        } catch (Exception ex) { return null; }
    }
    /** Nearest instance of the type this player has not discovered yet (tries shifted origins when the nearest is already known). */
    static BlockPos locateNew(ServerLevel level, ServerPlayer p, RegData d, String placeId, int radius) {
        BlockPos from = p.blockPosition();
        BlockPos best = null;
        List<BlockPos> origins = new ArrayList<>(List.of(from));
        for (int pass = 0; pass < origins.size() && pass < 6; pass++) {
            BlockPos f = locate(level, placeId, origins.get(pass), radius);
            if (f == null) continue;
            double dist = Math.sqrt(f.distSqr(new BlockPos(from.getX(), f.getY(), from.getZ())));
            if (dist > radius) continue;
            if (!d.knows(p.getUUID(), placeId, f.getX(), f.getZ())) { if (best == null || dist < dist(best, from)) best = f; }
            else if (pass == 0) { // nearest is known: probe beyond it
                for (int[] o : new int[][]{{900, 0}, {-900, 0}, {0, 900}, {0, -900}}) origins.add(f.offset(o[0], 0, o[1]));
            }
        }
        return best;
    }
    static double dist(BlockPos a, BlockPos b) { return Math.sqrt((double) (a.getX() - b.getX()) * (a.getX() - b.getX()) + (double) (a.getZ() - b.getZ()) * (a.getZ() - b.getZ())); }
    static String compass(double dx, double dz) {
        double ang = Math.toDegrees(Math.atan2(dz, dx)); // 0 = east, 90 = south
        String[] names = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
        return names[(int) Math.floorMod(Math.round(ang / 45.0), 8)];
    }

    // ------------------------------------------------------------------ GPS
    public static boolean hasGpsPerk(ServerPlayer p) { return Hooks.hasPerk.has(p, "gps"); }

    static void gpsPing(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        RegData d = RegData.get(level.getServer().overworld());
        boolean perk = hasGpsPerk(p);
        int range = perk ? 4000 : 2000;
        if (!perk && !Hooks.charge.charge(p, 10, "GPS ping")) { p.displayClientMessage(Component.literal("GPS: a ping costs $10 and you can't afford it."), true); return; }
        BlockPos bestPos = null; String bestId = null;
        for (Places.Place pl : Places.ALL.values()) {
            if (!pl.market()) continue;
            BlockPos f = locateNew(level, p, d, pl.id(), range);
            if (f != null && (bestPos == null || dist(f, p.blockPosition()) < dist(bestPos, p.blockPosition()))) { bestPos = f; bestId = pl.id(); }
        }
        if (bestPos == null) {
            if (!perk) Hooks.deposit.deposit(p, 10, "GPS refund: nothing found");
            p.displayClientMessage(Component.literal("GPS: no undiscovered markets within " + range + " blocks."), true);
            return;
        }
        TRACK.put(p.getUUID(), new RegData.Entry(bestId, bestPos.getX(), bestPos.getZ()));
        p.displayClientMessage(trackLine(p, TRACK.get(p.getUUID())), true);
        p.sendSystemMessage(Component.literal("GPS: marked " + Places.get(bestId).name() + " - walk within 64 blocks to discover it. Hold the GPS to keep the arrow on screen.").withStyle(ChatFormatting.AQUA));
    }
    private static Component trackLine(ServerPlayer p, RegData.Entry t) {
        double dx = t.x() - p.getX(), dz = t.z() - p.getZ();
        // yaw: 0 -> +z, -90 -> +x. angle of target relative to facing:
        double yawToTarget = Math.toDegrees(Math.atan2(-dx, dz));
        double diff = ((yawToTarget - p.getYRot()) % 360 + 540) % 360 - 180;
        String[] arrows = {"\u2191", "\u2197", "\u2192", "\u2198", "\u2193", "\u2199", "\u2190", "\u2196"};
        int idx = (int) Math.floorMod(Math.round(diff / 45.0), 8);
        Places.Place pl = Places.get(t.id());
        return Component.literal(arrows[idx] + "  " + (pl == null ? t.id() : pl.name()) + "  " + Math.round(Math.sqrt(dx * dx + dz * dz)) + " m").withStyle(ChatFormatting.GOLD);
    }

    // ------------------------------------------------------------------ rumors
    private static void interact(PlayerInteractEvent.EntityInteract e) {
        if (e.getLevel().isClientSide || !(e.getEntity() instanceof ServerPlayer sp) || !sp.isShiftKeyDown() || e.getHand() != InteractionHand.MAIN_HAND) return;
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getTarget().getType());
        if (!id.getNamespace().equals("indcomplex") || !id.getPath().equals("industrial_npc")) return;
        CompoundTag t = e.getTarget().saveWithoutId(new CompoundTag());
        if (t.hasUUID("Owner")) return; // hired workers keep their normal sneak behaviour (fire)
        e.setCanceled(true);
        e.setCancellationResult(net.minecraft.world.InteractionResult.CONSUME);
        rumor(sp, t.getString("NpcName"));
    }
    static void rumor(ServerPlayer p, String npc) {
        ServerLevel level = p.serverLevel();
        RegData d = RegData.get(level.getServer().overworld());
        String who = npc == null || npc.isEmpty() ? "The local" : npc;
        List<Places.Place> order = new ArrayList<>(Places.ALL.values());
        Collections.shuffle(order, RND);
        // prefer markets first, then industry
        order.sort(Comparator.comparing(pl -> pl.market() ? 0 : 1));
        BlockPos found = null; Places.Place pick = null;
        for (Places.Place pl : order) {
            BlockPos f = locateNew(level, p, d, pl.id(), 3500);
            if (f != null) { found = f; pick = pl; break; }
        }
        if (pick == null) { p.sendSystemMessage(Component.literal(who + ": \"Nothing new I can tell you, friend. You've heard about everywhere near here.\"").withStyle(ChatFormatting.GRAY)); return; }
        if (!Hooks.charge.charge(p, 25, "Tip: rumor")) { p.sendSystemMessage(Component.literal(who + ": \"I might know something... for $25.\"").withStyle(ChatFormatting.GRAY)); return; }
        double dist = dist(found, p.blockPosition());
        long rounded = Math.max(50, Math.round(dist / 50.0) * 50);
        String where = compass(found.getX() - p.getX(), found.getZ() - p.getZ());
        d.discover(p.getUUID(), new RegData.Entry(pick.id(), found.getX(), found.getZ()));
        p.sendSystemMessage(Component.literal(who + ": \"Heard the " + pick.name() + " " + pick.rumor() + ". About " + String.format("%,d", rounded) + " blocks " + where + ".\"").withStyle(ChatFormatting.YELLOW));
        p.sendSystemMessage(Component.literal("[Atlas] Added " + pick.name() + " to your Trade Atlas ($25 tip paid).").withStyle(ChatFormatting.GREEN));
    }

    // ------------------------------------------------------------------ atlas
    static void openAtlas(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        RegData d = RegData.get(level.getServer().overworld());
        CompoundTag t = new CompoundTag();
        ListTag list = new ListTag();
        for (RegData.Entry e : d.of(p.getUUID())) {
            Places.Place pl = Places.get(e.id());
            if (pl == null) continue;
            CompoundTag c = new CompoundTag();
            c.putString("id", e.id()); c.putString("name", pl.name()); c.putString("biome", pl.biome()); c.putString("sells", pl.sells());
            c.putString("kind", pl.kind()); c.putInt("x", e.x()); c.putInt("z", e.z());
            list.add(c);
        }
        t.put("places", list);
        BlockPos town = Hooks.townCenter.get(level);
        t.putInt("tx", town.getX()); t.putInt("tz", town.getZ());
        // coarse terrain colours of loaded chunks around the player: 64x64 cells of 16 blocks
        int n = 64, px = Math.floorDiv(p.getBlockX(), 16), pz = Math.floorDiv(p.getBlockZ(), 16);
        int[] cols = new int[n * n];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
            int cx = px - n / 2 + i, cz = pz - n / 2 + j;
            var ch = level.getChunkSource().getChunkNow(cx, cz);
            if (ch == null) { cols[j * n + i] = 0; continue; }
            int bx = cx * 16 + 8, bz = cz * 16 + 8;
            int y = ch.getHeight(Heightmap.Types.WORLD_SURFACE, 8, 8);
            var st = ch.getBlockState(new BlockPos(bx, Math.max(level.getMinBuildHeight(), y - 1), bz));
            MapColor mc = st.getMapColor(level, new BlockPos(bx, y - 1, bz));
            cols[j * n + i] = mc == MapColor.NONE ? 0 : (0xFF000000 | mc.col);
        }
        t.putIntArray("map", cols); t.putInt("mapn", n); t.putInt("mx", px); t.putInt("mz", pz);
        PacketDistributor.sendToPlayer(p, new AtlasPayload(t));
    }

    // ------------------------------------------------------------------ discovery by proximity + tracking HUD
    private static void started(ServerStartedEvent e) {
        BlockPos c = Hooks.townCenter.get(e.getServer().overworld());
        townX = c.getX(); townZ = c.getZ();
    }

    private static void tick(ServerTickEvent.Post e) {
        var server = e.getServer();
        int tc = server.getTickCount();
        if (tc % 20 == 0) {
            ServerLevel ow = server.overworld();
            RegData d = RegData.get(ow);
            RegData.Entry en;
            while ((en = PENDING.poll()) != null) d.addPlace(en);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.level() != ow) continue;
                for (RegData.Entry pe : d.places) if (pe.dist(p.getX(), p.getZ()) < 64) discoverMsg(p, d, pe);
                RegData.Entry t = TRACK.get(p.getUUID());
                if (t != null && t.dist(p.getX(), p.getZ()) < 64) { discoverMsg(p, d, t); TRACK.remove(p.getUUID()); }
            }
            // NPCs queued by worldgen
            Canvas.NpcSpawn n;
            while ((n = NPC_QUEUE.poll()) != null) { if (WAITING.size() < 600) WAITING.add(n); }
            if (!WAITING.isEmpty()) {
                Iterator<Canvas.NpcSpawn> it = WAITING.iterator(); int spawned = 0;
                while (it.hasNext() && spawned < 8) {
                    Canvas.NpcSpawn s = it.next();
                    if (!net.indcomplex.core.ChunkGate.has(ow, s.pos()) || ow.getChunkSource().getChunkNow(s.pos().getX() >> 4, s.pos().getZ() >> 4) == null) continue;
                    it.remove(); spawned++;
                    spawnNpc(ow, s);
                }
            }
        }
        if (tc % 10 == 0) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                RegData.Entry t = TRACK.get(p.getUUID());
                if (t == null) continue;
                boolean holding = p.getMainHandItem().is(GPS.get()) || p.getOffhandItem().is(GPS.get());
                if (holding) p.displayClientMessage(trackLine(p, t), true);
            }
        }
    }
    static void spawnNpc(ServerLevel ow, Canvas.NpcSpawn s) {
        var box = new net.minecraft.world.phys.AABB(s.pos()).inflate(1.2);
        for (var en : ow.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, box)) {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(en.getType());
            if (id.getPath().equals("industrial_npc")) return;
        }
        Hooks.spawnNpc.spawn(ow, s.pos(), s.company(), s.role());
    }
    private static void discoverMsg(ServerPlayer p, RegData d, RegData.Entry e) {
        Places.Place pl = Places.get(e.id());
        if (pl == null) return;
        if (d.discover(p.getUUID(), e))
            p.sendSystemMessage(Component.literal("[Atlas] Discovered " + pl.name() + "! It is now in your Trade Atlas.").withStyle(ChatFormatting.GREEN));
    }

    // ------------------------------------------------------------------ structure finder hook (satellite / tablet)
    private static List<String> nearby(ServerLevel level, BlockPos from, int radius) {
        List<String> out = new ArrayList<>();
        RegData d = RegData.get(level.getServer().overworld());
        for (RegData.Entry e : d.places) {
            Places.Place pl = Places.get(e.id());
            double dist = e.dist(from.getX(), from.getZ());
            if (pl != null && dist <= radius) out.add(pl.name() + " (" + (pl.market() ? pl.biome().toLowerCase() + " market" : "industry") + ") at " + e.x() + ", " + e.z() + " (" + Math.round(dist) + " m)");
        }
        return out;
    }


    /** Townlife rumor source: vague gossip (free) and exact locations (paid, with a waypoint). */
    private static List<Hooks.Rumor> rumorList(ServerLevel level, BlockPos near, net.minecraft.server.level.ServerPlayer player) {
        List<Hooks.Rumor> out = new ArrayList<>();
        RegData d = RegData.get(level.getServer().overworld());
        List<RegData.Entry> pool = new ArrayList<>();
        for (RegData.Entry e : d.places) {
            if (Places.get(e.id()) == null) continue;
            if (player != null && d.knows(player.getUUID(), e.id(), e.x(), e.z())) continue;
            pool.add(e);
        }
        if (pool.isEmpty()) return out;
        java.util.Collections.shuffle(pool, new java.util.Random(level.getGameTime() / 200 + near.hashCode()));
        for (int i = 0; i < Math.min(3, pool.size()); i++) {
            RegData.Entry e = pool.get(i);
            Places.Place pl = Places.get(e.id());
            if (i == 0 || pool.size() == 1 && i == 0) out.add(new Hooks.Rumor("They say " + pl.name() + " " + pl.rumor() + ".", null, 0));
            else out.add(new Hooks.Rumor(pl.name() + " is at " + e.x() + ", " + e.z() + ". " + pl.name() + " " + pl.rumor() + ".", new BlockPos(e.x(), 64, e.z()), 150 + (int) (Math.abs((e.id().hashCode() >> 3) % 450))));
        }
        return out;
    }

    // ------------------------------------------------------------------ dev commands
    private static void commands(RegisterCommandsEvent e) {
        var root = Commands.literal("indcregions").requires(s -> s.hasPermission(2));
        root.then(Commands.literal("list").executes(c -> {
            var src = c.getSource();
            RegData d = RegData.get(src.getServer().overworld());
            src.sendSuccess(() -> Component.literal("Places: " + String.join(", ", Places.ALL.keySet())), false);
            for (RegData.Entry en : d.places) src.sendSuccess(() -> Component.literal(" generated: " + en.id() + " at " + en.x() + ", " + en.z()), false);
            return 1;
        }));
        var place = Commands.literal("place").then(Commands.argument("place", StringArgumentType.word())
                .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Places.ALL.keySet(), b))
                .executes(c -> place(c.getSource(), StringArgumentType.getString(c, "place"), BlockPos.containing(c.getSource().getPosition()), 0, null))
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(c -> place(c.getSource(), StringArgumentType.getString(c, "place"), BlockPosArgument.getBlockPos(c, "pos"), 0, null))
                        .then(Commands.argument("rot", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3))
                                .executes(c -> place(c.getSource(), StringArgumentType.getString(c, "place"), BlockPosArgument.getBlockPos(c, "pos"), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "rot"), null)))));
        root.then(place);
        root.then(Commands.literal("placeat").then(Commands.argument("place", StringArgumentType.word()).then(Commands.argument("pos", BlockPosArgument.blockPos())
                .executes(c -> {
                    BlockPos bp = BlockPosArgument.getBlockPos(c, "pos");
                    return place(c.getSource(), StringArgumentType.getString(c, "place"), bp, 0, bp.getY() - 1);
                }))));
        root.then(Commands.literal("atlas").executes(c -> { openAtlas(c.getSource().getPlayerOrException()); return 1; }));
        root.then(Commands.literal("gps").executes(c -> { gpsPing(c.getSource().getPlayerOrException()); return 1; }));
        root.then(Commands.literal("rumor").executes(c -> { rumor(c.getSource().getPlayerOrException(), "Old Pete"); return 1; }));
        root.then(Commands.literal("reveal").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            RegData d = RegData.get(c.getSource().getServer().overworld());
            int n = 0;
            for (RegData.Entry en : d.places) if (d.discover(p.getUUID(), en)) n++;
            int fn = n;
            c.getSource().sendSuccess(() -> Component.literal("Revealed " + fn + " known places."), false);
            return n;
        }));
        root.then(Commands.literal("fake").then(Commands.argument("place", StringArgumentType.word()).then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            BlockPos bp = BlockPosArgument.getBlockPos(c, "pos");
            RegData d = RegData.get(c.getSource().getServer().overworld());
            d.discover(p.getUUID(), new RegData.Entry(StringArgumentType.getString(c, "place"), bp.getX(), bp.getZ()));
            return 1;
        }))));
        e.getDispatcher().register(root);
    }

    static int place(net.minecraft.commands.CommandSourceStack src, String id, BlockPos at, int rot, Integer forcedBase) {
        Places.Place pl = Places.get(id);
        if (pl == null) { src.sendFailure(Component.literal("Unknown place " + id)); return 0; }
        BlockPos p = Build.placeLive(src.getLevel(), pl, at.getX(), at.getZ(), Rotation.values()[rot], src.getLevel().getSeed() + id.hashCode(), forcedBase);
        RegData.get(src.getServer().overworld()).addPlace(new RegData.Entry(id, p.getX(), p.getZ()));
        src.sendSuccess(() -> Component.literal("Built " + pl.name() + " at " + p.getX() + ", " + p.getY() + ", " + p.getZ()), true);
        return 1;
    }
}
