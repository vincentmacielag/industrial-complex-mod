/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.aviation.Airports;
import net.indcomplex.aviation.Ap;
import net.indcomplex.aviation.AtcTower;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.factions.FactionDoctrine;
import net.indcomplex.factions.Sides;
import net.indcomplex.map.NationMap;
import net.indcomplex.military.Mil;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

/**
 * 043: Faction-Styled Naval Bases & Small Coastal Patrol Stations across every country's coastline.
 *
 * Doctrine inventory:
 * - Valemont (US, WESTERN): 5 Large Naval Bases + 3 Small Patrol Stations — EVERY base has LRASM/JASSM
 *   land-based anti-ship missile launchers, 500-block high-power phased-array naval radars, Patriot + CRAM
 *   air defense (plus Laser Sentry on Large bases), helicopter hangars, deep-water repair piers, and munitions bunkers.
 * - Eastern (ostrand 3+2, ironhaven 4+2, kaldera 2+2, EASTERN): Stolb SAMs, anti-air guns, helicopter hangars,
 *   repair & munitions docks, Eastern coastal ASM launchers on major fleet bases — strictly ZERO lasers.
 * - All other countries (sunreach, verdant, red_mesa, saltmarsh, tarnfell, brinehold): 2–3 Large Naval Bases +
 *   Small Patrol Stations in regional styles — air defense at every base, helicopter hangars, docks, and coastal
 *   anti-ship missiles selectively on primary fleet bases (Large tier, not minor patrol stations).
 */
public final class NavalBases {
    private NavalBases() {}

    public enum Tier { LARGE, PATROL }
    public enum Style { WESTERN, EASTERN, MIDDLE }

    public record Site(
            String id,
            String name,
            String nation,
            Tier tier,
            Style style,
            BlockPos origin,
            Direction sea,
            int deckY,
            BlockPos pierPos,
            BlockPos heliPadPos,
            BlockPos radarPos,
            boolean hasLrasm,
            boolean hasCoastalAsm,
            int radarRange
    ) {
        public boolean isLarge() { return tier == Tier.LARGE; }
        public boolean hasLaserDefense() { return isLarge() && FactionDoctrine.usesLaserSentry(nation); }
    }

    public static final String[] ALL_NATIONS = {
            "valemont", "ostrand", "ironhaven", "kaldera",
            "sunreach", "verdant", "red_mesa", "saltmarsh", "tarnfell", "brinehold"
    };

    private static final Map<String, String[]> LARGE_NAMES = Map.of(
            "valemont", new String[]{"Naval Station Valemont", "NSB Harbor Point", "NSB Liberty Sound", "NSB Pacific Reach", "NSB Eagle Bay"},
            "ostrand", new String[]{"Ostrand Northern Fleet Base", "Severny Naval Station", "Kola Sound Fleet Base"},
            "ironhaven", new String[]{"Ironhaven First Fleet Base", "Port Vostok Naval Base", "Red Star Naval Yard", "Steel Bay Fleet Base"},
            "kaldera", new String[]{"Kaldera Caldera Fleet Base", "Ashpoint Naval Station"},
            "sunreach", new String[]{"Sunreach Royal Naval Base", "Golden Shoals Fleet Base", "Solstice Naval Yard"},
            "verdant", new String[]{"Verdant Emerald Naval Base", "Canopy Sound Fleet Base"},
            "red_mesa", new String[]{"Red Mesa Gulf Naval Base", "Canyon Shoals Fleet Base"},
            "saltmarsh", new String[]{"Saltmarsh Delta Naval Base", "Bayou Sound Fleet Base"},
            "tarnfell", new String[]{"Tarnfell Fjord Naval Base", "Highwatch Fleet Base"},
            "brinehold", new String[]{"Brinehold Coral Naval Base", "Trident Quay Fleet Base", "Saltwind Fleet Base"}
    );

    private static final Map<String, String[]> PATROL_NAMES = Map.of(
            "valemont", new String[]{"USCG Station North Point", "USCG Station Cape Valemont", "USCG Station South Shoal"},
            "ostrand", new String[]{"Ostrand Coastal Watch Alpha", "Ostrand Icewatch Station"},
            "ironhaven", new String[]{"Ironhaven Patrol Post East", "Ironhaven Patrol Post West"},
            "kaldera", new String[]{"Kaldera Patrol Post North", "Kaldera Patrol Post South"},
            "sunreach", new String[]{"Sunreach Patrol Station East", "Sunreach Patrol Station West"},
            "verdant", new String[]{"Verdant Coastal Patrol Post"},
            "red_mesa", new String[]{"Red Mesa Coastal Patrol Post"},
            "saltmarsh", new String[]{"Saltmarsh Marsh Patrol North", "Saltmarsh Marsh Patrol South"},
            "tarnfell", new String[]{"Tarnfell Coastal Patrol Post"},
            "brinehold", new String[]{"Brinehold Reef Patrol East", "Brinehold Reef Patrol West"}
    );

    private static final Map<String, Long> ASM_CD = new HashMap<>();

    // ------------------------------------------------------------------ SavedData
    public static final class Data extends SavedData {
        public final List<Site> sites = new ArrayList<>();
        public final Set<String> built = new LinkedHashSet<>();
        public boolean planned;

        public static Data get(ServerLevel any) {
            return any.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Data::new, Data::load), "indcomplex_naval_bases");
        }

        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            t.putBoolean("planned", planned);
            ListTag sl = new ListTag();
            for (Site s : sites) {
                CompoundTag c = new CompoundTag();
                c.putString("id", s.id); c.putString("name", s.name); c.putString("nation", s.nation);
                c.putInt("tier", s.tier.ordinal()); c.putInt("style", s.style.ordinal());
                c.putLong("origin", s.origin.asLong()); c.putInt("sea", s.sea.get2DDataValue()); c.putInt("deckY", s.deckY);
                c.putLong("pier", s.pierPos.asLong()); c.putLong("heli", s.heliPadPos.asLong()); c.putLong("radar", s.radarPos.asLong());
                c.putBoolean("lrasm", s.hasLrasm); c.putBoolean("asm", s.hasCoastalAsm); c.putInt("range", s.radarRange);
                sl.add(c);
            }
            t.put("sites", sl);
            ListTag bl = new ListTag();
            for (String b : built) bl.add(StringTag.valueOf(b));
            t.put("built", bl);
            return t;
        }

        public static Data load(CompoundTag t, HolderLookup.Provider reg) {
            Data d = new Data();
            d.planned = t.getBoolean("planned");
            ListTag sl = t.getList("sites", Tag.TAG_COMPOUND);
            for (int i = 0; i < sl.size(); i++) {
                CompoundTag c = sl.getCompound(i);
                d.sites.add(new Site(
                        c.getString("id"), c.getString("name"), c.getString("nation"),
                        Tier.values()[Math.max(0, Math.min(Tier.values().length - 1, c.getInt("tier")))],
                        Style.values()[Math.max(0, Math.min(Style.values().length - 1, c.getInt("style")))],
                        BlockPos.of(c.getLong("origin")), Direction.from2DDataValue(c.getInt("sea")), c.getInt("deckY"),
                        BlockPos.of(c.getLong("pier")), BlockPos.of(c.getLong("heli")), BlockPos.of(c.getLong("radar")),
                        c.getBoolean("lrasm"), c.getBoolean("asm"), c.getInt("range")
                ));
            }
            ListTag bl = t.getList("built", Tag.TAG_STRING);
            for (int i = 0; i < bl.size(); i++) d.built.add(bl.getString(i));
            return d;
        }
    }

    public static void init(IEventBus modBus) {
        NavalBaseLogistics.init();
        NeoForge.EVENT_BUS.addListener(NavalBases::onTick);
        NeoForge.EVENT_BUS.addListener(NavalBases::commands);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> ASM_CD.clear());
        net.indcomplex.core.Checks.add("atc_naval_bases", AtcNavalBasesCheck::run);
    }

    public static Style styleOf(String nation) {
        return switch (FactionDoctrine.of(nation)) {
            case WESTERN -> Style.WESTERN;
            case EASTERN -> Style.EASTERN;
            case MIDDLE -> Style.MIDDLE;
        };
    }

    /** Ensures the coastline naval base plan exists for this overworld and returns all sites. */
    public static List<Site> allSites(ServerLevel any) {
        ServerLevel ow = any.getServer().overworld();
        Data d = Data.get(ow);
        if (!d.planned || d.sites.isEmpty()) planAll(ow, d);
        return Collections.unmodifiableList(d.sites);
    }

    public static List<Site> sitesOf(ServerLevel any, String nation) {
        List<Site> out = new ArrayList<>();
        for (Site s : allSites(any)) if (s.nation.equals(nation)) out.add(s);
        return out;
    }

    public static Site byId(ServerLevel any, String id) {
        for (Site s : allSites(any)) if (s.id.equalsIgnoreCase(id)) return s;
        return null;
    }

    public static Site nearest(ServerLevel any, BlockPos pos, int maxDist) {
        Site best = null;
        double bd = (double) maxDist * maxDist;
        for (Site s : allSites(any)) {
            double dx = s.pierPos.getX() - pos.getX(), dz = s.pierPos.getZ() - pos.getZ();
            double d2 = dx * dx + dz * dz;
            if (d2 <= bd) { bd = d2; best = s; }
        }
        return best;
    }

    public static boolean isBuilt(ServerLevel any, String id) {
        return Data.get(any).built.contains(id);
    }

    // ------------------------------------------------------------------ Coastline discovery & planning
    private record CoastCand(int x, int z, Direction sea, double score) {}

    private static void planAll(ServerLevel ow, Data d) {
        d.sites.clear();
        boolean onMap = NationMap.active(ow);
        Map<String, List<CoastCand>> candidates = onMap ? scanNationMapCoasts() : Map.of();

        int nationIdx = 0;
        for (String nation : ALL_NATIONS) {
            int wantLarge = FactionDoctrine.navalLargeCount(nation);
            int wantPatrol = FactionDoctrine.navalPatrolCount(nation);
            Style style = styleOf(nation);
            List<CoastCand> picked = pickCoasts(candidates.getOrDefault(nation, List.of()), wantLarge + wantPatrol, nationIdx);

            String[] lNames = LARGE_NAMES.getOrDefault(nation, new String[]{title(nation) + " Naval Base"});
            String[] pNames = PATROL_NAMES.getOrDefault(nation, new String[]{title(nation) + " Patrol Station"});

            for (int i = 0; i < wantLarge; i++) {
                CoastCand c = picked.get(i);
                String id = nation + "_nb_" + (i + 1);
                String name = i < lNames.length ? lNames[i] : title(nation) + " Naval Base " + (i + 1);
                d.sites.add(makeSite(id, name, nation, Tier.LARGE, style, c.x, c.z, c.sea, 64));
            }
            for (int i = 0; i < wantPatrol; i++) {
                CoastCand c = picked.get(wantLarge + i);
                String id = nation + "_ps_" + (i + 1);
                String name = i < pNames.length ? pNames[i] : title(nation) + " Patrol Station " + (i + 1);
                d.sites.add(makeSite(id, name, nation, Tier.PATROL, style, c.x, c.z, c.sea, 64));
            }
            nationIdx++;
        }
        d.planned = true;
        d.setDirty();
        IndComplex.LOG.info("[navalbase] planned {} faction naval bases & patrol stations across {} nations (mapMode={})",
                d.sites.size(), ALL_NATIONS.length, onMap);
    }

    public static Site makeSite(String id, String name, String nation, Tier tier, Style style, int x, int z, Direction sea, int deckY) {
        BlockPos origin = new BlockPos(x, deckY, z);
        int pierLen = tier == Tier.LARGE ? 28 : 16;
        BlockPos pierPos = origin.relative(sea, pierLen / 2);
        Direction right = sea.getClockWise();
        BlockPos heliPadPos = origin.relative(sea.getOpposite(), tier == Tier.LARGE ? 14 : 10).relative(right, tier == Tier.LARGE ? 12 : 6);
        BlockPos radarPos = origin.relative(sea.getOpposite(), tier == Tier.LARGE ? 22 : 14).relative(right.getOpposite(), tier == Tier.LARGE ? 12 : 6);
        boolean allLrasm = FactionDoctrine.hasAllBaseLrasm(nation);
        boolean hasLrasm = allLrasm;
        // Selective coastal ASM: EVERY Valemont base (large + patrol) gets LRASM/JASSM; other nations get coastal ASM on LARGE fleet bases only (not minor patrol stations)
        boolean hasCoastalAsm = allLrasm || tier == Tier.LARGE;
        int radarRange = FactionDoctrine.navalRadarRange(nation, tier == Tier.LARGE);
        return new Site(id, name, nation, tier, style, origin, sea, deckY, pierPos, heliPadPos, radarPos, hasLrasm, hasCoastalAsm, radarRange);
    }

    private static Map<String, List<CoastCand>> scanNationMapCoasts() {
        Map<String, List<CoastCand>> byNation = new HashMap<>();
        NationMap map;
        try {
            map = NationMap.get();
        } catch (Exception ex) {
            return byNation;
        }
        Direction[] dirs = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        // Step every 64 blocks across the active nations map for fast, clean coastline discovery
        for (int z = -14000; z <= 14000; z += 64) {
            for (int x = -14000; x <= 14000; x += 64) {
                String nat = map.nationAt(x, z);
                if (nat == null) continue;
                double h = map.heightAt(x, z);
                if (h < 63.0 || h > 73.0) continue;
                if (AtcTower.inOffLimits(x - 45, z - 45, x + 45, z + 45)) continue;
                if (tooCloseToMapFeature(map, x, z)) continue;

                for (Direction d : dirs) {
                    int sx = d.getStepX(), sz = d.getStepZ();
                    double seaNear = map.heightAt(x + sx * 24, z + sz * 24);
                    double seaFar = map.heightAt(x + sx * 56, z + sz * 56);
                    double landBack = map.heightAt(x - sx * 28, z - sz * 28);
                    if (seaNear <= 59.0 && seaFar <= 54.0 && landBack >= 63.5 && landBack <= 76.0) {
                        double flatness = Math.abs(landBack - h);
                        double score = (62.0 - seaFar) * 2.0 - flatness * 3.0;
                        byNation.computeIfAbsent(nat, k -> new ArrayList<>()).add(new CoastCand(x, z, d, score));
                        break;
                    }
                }
            }
        }
        for (List<CoastCand> list : byNation.values()) {
            list.sort(Comparator.comparingDouble(CoastCand::score).reversed());
        }
        return byNation;
    }

    private static boolean tooCloseToMapFeature(NationMap map, int x, int z) {
        if (Math.hypot(x - map.spawnX, z - map.spawnZ) < 260) return true;
        for (NationMap.Site s : map.sites) {
            if (Math.abs(s.x() - x) < 170 && Math.abs(s.z() - z) < 170) return true;
            if (s.harbour() != null && Math.abs(s.harbour()[0] - x) < 140 && Math.abs(s.harbour()[1] - z) < 140) return true;
        }
        for (Ap a : Airports.all()) {
            if (x >= a.fp[0] - 80 && x <= a.fp[2] + 80 && z >= a.fp[1] - 80 && z <= a.fp[3] + 80) return true;
        }
        return false;
    }

    private static List<CoastCand> pickCoasts(List<CoastCand> pool, int count, int nationIdx) {
        List<CoastCand> chosen = new ArrayList<>();
        for (int minDist : new int[]{420, 260, 140}) {
            for (CoastCand c : pool) {
                if (chosen.size() >= count) break;
                boolean far = true;
                for (CoastCand prev : chosen) {
                    if (Math.hypot(prev.x - c.x, prev.z - c.z) < minDist) { far = false; break; }
                }
                if (far) chosen.add(c);
            }
        }
        // Deterministic safe fallback for flat / non-map worlds or tiny coastlines
        int slot = 0;
        while (chosen.size() < count) {
            int fx = 1600 + nationIdx * 480;
            int fz = 2200 + slot * 240;
            slot++;
            if (AtcTower.inOffLimits(fx - 50, fz - 50, fx + 50, fz + 50)) fz += 400;
            chosen.add(new CoastCand(fx, fz, Direction.SOUTH, 0));
        }
        return chosen;
    }

    // ------------------------------------------------------------------ Server Tick: lazy build + LRASM/ASM coastal defense
    private static void onTick(ServerTickEvent.Post ev) {
        MinecraftServer sv = ev.getServer();
        int tc = sv.getTickCount();
        if (tc % 20 != 13) return;
        ServerLevel ow = sv.overworld();
        Data d = Data.get(ow);
        if (!d.planned || d.sites.isEmpty()) planAll(ow, d);

        // 1) Lazy chunk-safe build when any player approaches an unbuilt naval base on the Nations Map
        if (NationMap.active(ow)) {
            for (Site s : d.sites) {
                if (d.built.contains(s.id)) continue;
                boolean near = false;
                for (ServerPlayer p : ow.players()) {
                    if (Math.hypot(p.getX() - s.origin.getX(), p.getZ() - s.origin.getZ()) <= 200) { near = true; break; }
                }
                if (!near) continue;
                int r = s.isLarge() ? 48 : 30;
                if (ChunkGate.ready(ow, s.origin.getX() - r, s.origin.getZ() - r, s.origin.getX() + r, s.origin.getZ() + r)) {
                    buildSite(ow, s);
                    break; // at most one base build per second
                }
            }
        }

        // 2) Live coastal anti-ship missile launchers (LRASM/JASSM on all US bases; coastal ASM on major fleet bases)
        if (tc % 40 == 13) tickCoastalMissiles(ow, d);
    }

    /** Builds a naval base safely (checking player claims & off-limits zones) and records it in SavedData + NavalData. */
    public static boolean buildSite(ServerLevel lv, Site s) {
        Data d = Data.get(lv);
        if (d.built.contains(s.id)) return true;
        boolean ok = NavalBaseBuilder.build(lv, s);
        if (ok) {
            d.built.add(s.id);
            d.setDirty();
        }
        return ok;
    }

    /** Fires land-based LRASM/JASSM (Valemont, 500m phased-array radar) or coastal ASM against hostile ships in range. */
    private static void tickCoastalMissiles(ServerLevel lv, Data d) {
        if (!ShipMissiles.on() || d.built.isEmpty()) return;
        long now = lv.getGameTime();
        for (Site s : d.sites) {
            if (!s.hasCoastalAsm || !d.built.contains(s.id)) continue;
            if (!ChunkGate.has(lv, s.origin)) continue;
            long cd = ASM_CD.getOrDefault(s.id, 0L);
            if (now < cd) continue;

            int range = s.radarRange;
            AABB box = new AABB(s.origin).inflate(range, 80, range);
            List<ShipBase> ships = lv.getEntitiesOfClass(ShipBase.class, box, sh -> sh.isAlive() && isHostileShip(lv, sh, s.nation));
            if (ships.isEmpty()) continue;

            ShipBase target = null;
            double best = 1e18;
            for (ShipBase sh : ships) {
                double dist = sh.position().distanceTo(Vec3.atCenterOf(s.origin));
                if (dist >= 35 && dist <= range && dist < best) { best = dist; target = sh; }
            }
            if (target == null) continue;

            Vec3 from = Vec3.atCenterOf(s.radarPos).add(0, 4.0, 0);
            Vec3 dir = target.position().subtract(from).normalize();
            dir = new Vec3(dir.x, Math.max(0.28, dir.y + 0.25), dir.z).normalize();
            ShipMissileEntity m = ShipMissiles.fire(lv, from, dir, s.nation, null, null, target, true);
            if (m != null) {
                if (s.hasLrasm) m.setDoctrine(1.35f, 1.22, 0.72f); // US LRASM/JASSM: stealthy, fast, high-lethality stand-off missile
                else m.setDoctrine(1.05f, 1.05, 0.95f);
                ASM_CD.put(s.id, now + (s.hasLrasm ? 140 : 200));
                String wName = s.hasLrasm ? "LRASM/JASSM" : "Coastal ASM";
                for (Entity pass : target.getIndirectPassengers()) {
                    if (pass instanceof ServerPlayer sp) {
                        sp.displayClientMessage(Component.literal("[WARNING] " + s.name + " launched " + wName + " (" + Math.round(best) + "m)!").withStyle(ChatFormatting.RED), true);
                    }
                }
            }
        }
    }

    private static boolean isHostileShip(ServerLevel lv, ShipBase sh, String nation) {
        if (sh instanceof WarShip ws) {
            if (ws.sinking()) return false;
            if (ShipOps.RAIDER.equals(ws.faction())) return true;
            if (ws.playerShip()) {
                UUID owner = ws.owner();
                if (owner != null) {
                    ServerPlayer sp = lv.getServer().getPlayerList().getPlayer(owner);
                    if (sp != null) return NavalBaseLogistics.isHostile(sp, nation);
                }
                for (Entity pass : ws.getIndirectPassengers()) {
                    if (pass instanceof ServerPlayer sp && NavalBaseLogistics.isHostile(sp, nation)) return true;
                }
                return false;
            }
            String f = ws.faction();
            if (f == null || f.isEmpty() || nation.equals(f)) return false;
            int myBloc = Sides.bloc(nation), theirBloc = Sides.bloc(f);
            return myBloc == 0 || myBloc != theirBloc;
        }
        return false;
    }

    // ------------------------------------------------------------------ /navalbase commands
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("navalbase")
                .then(Commands.literal("list")
                        .executes(c -> listCmd(c.getSource().getLevel(), c.getSource(), ""))
                        .then(Commands.argument("nation", StringArgumentType.word())
                                .executes(c -> listCmd(c.getSource().getLevel(), c.getSource(), StringArgumentType.getString(c, "nation")))))
                .then(Commands.literal("service").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    NavalBaseLogistics.servicePlayerFleet(sp, null);
                    return 1;
                }))
                .then(Commands.literal("status").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    Site s = nearest(sp.serverLevel(), sp.blockPosition(), 600);
                    if (s == null) {
                        sp.sendSystemMessage(Component.literal("[Naval Base] No naval base within 600 blocks. Use /navalbase list.").withStyle(ChatFormatting.GRAY));
                        return 0;
                    }
                    double dist = Math.hypot(s.pierPos.getX() - sp.getX(), s.pierPos.getZ() - sp.getZ());
                    boolean host = NavalBaseLogistics.isHostile(sp, s.nation);
                    double mult = NavalBaseLogistics.priceMultiplier(sp, s.nation);
                    sp.sendSystemMessage(Component.literal("[Naval Base] " + s.name + " (" + s.nation + ", " + s.tier + ", " + s.style + ") "
                            + Math.round(dist) + "m | Radar " + s.radarRange + "m"
                            + (s.hasLrasm ? " | LRASM/JASSM" : s.hasCoastalAsm ? " | Coastal ASM" : "")
                            + (host ? " | HOSTILE (Service Refused)" : " | Logistics Rate " + Math.round(mult * 100) + "%"))
                            .withStyle(host ? ChatFormatting.RED : ChatFormatting.AQUA));
                    return 1;
                }))
                .then(Commands.literal("build").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("id", StringArgumentType.word()).executes(c -> {
                            ServerLevel lv = c.getSource().getServer().overworld();
                            Site s = byId(lv, StringArgumentType.getString(c, "id"));
                            if (s == null) { c.getSource().sendFailure(Component.literal("Unknown naval base id.")); return 0; }
                            boolean ok = buildSite(lv, s);
                            if (ok) c.getSource().sendSuccess(() -> Component.literal("Built " + s.name + " at " + s.origin.toShortString()), false);
                            else c.getSource().sendFailure(Component.literal("Could not build " + s.name + " (player claim or off-limits zone)."));
                            return ok ? 1 : 0;
                        })))
                .then(Commands.literal("tp").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("id", StringArgumentType.word()).executes(c -> {
                            ServerPlayer sp = c.getSource().getPlayerOrException();
                            Site s = byId(sp.serverLevel(), StringArgumentType.getString(c, "id"));
                            if (s == null) { c.getSource().sendFailure(Component.literal("Unknown naval base id.")); return 0; }
                            sp.teleportTo(sp.server.overworld(), s.pierPos.getX() + 0.5, s.deckY + 1.5, s.pierPos.getZ() + 0.5, s.sea.toYRot(), 0);
                            return 1;
                        })))
        );
    }

    private static int listCmd(ServerLevel lv, net.minecraft.commands.CommandSourceStack src, String nationFilter) {
        List<Site> list = nationFilter.isEmpty() ? allSites(lv) : sitesOf(lv, nationFilter.toLowerCase(Locale.ROOT));
        src.sendSuccess(() -> Component.literal("Faction Naval Bases (" + list.size() + "):").withStyle(ChatFormatting.GOLD), false);
        for (Site s : list) {
            String tags = s.tier + "/" + s.style + " R=" + s.radarRange + "m"
                    + (s.hasLrasm ? " [LRASM/JASSM]" : s.hasCoastalAsm ? " [ASM]" : "")
                    + (s.hasLaserDefense() ? " [LASER]" : "")
                    + (isBuilt(lv, s.id) ? " [BUILT]" : "");
            src.sendSuccess(() -> Component.literal(" - " + s.id + ": " + s.name + " (" + s.nation + ") @ "
                    + s.origin.getX() + "," + s.origin.getZ() + " " + tags).withStyle(ChatFormatting.WHITE), false);
        }
        return list.size();
    }

    private static String title(String n) {
        if (n == null || n.isEmpty()) return "Regional";
        return Character.toUpperCase(n.charAt(0)) + n.substring(1).replace('_', ' ');
    }
}
