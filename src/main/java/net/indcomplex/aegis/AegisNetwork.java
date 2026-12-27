/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aegis;

import net.indcomplex.business.Business;
import net.indcomplex.military.Mil;
import net.indcomplex.naval.FleetData;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.NavalHeli;
import net.indcomplex.naval.NavyRules;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.naval.ShipMissiles;
import net.indcomplex.naval.WarClass;
import net.indcomplex.naval.WarShip;
import net.indcomplex.turnkey.aegis.AegisAshoreData;
import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Aegis Cooperative Engagement Capability (CEC) Datalink Network (up to 1,500 blocks!).
 * Links US/Western Aegis warships (CG_W Zumwalt, DDG_W Burke Flight III, FFG_W Constellation),
 * Aegis Ashore Stations (SPY-6), shipboard Naval Helicopters, and US stealth/strike fighters (F-22 / F-35)
 * into a shared real-time air & surface picture per owner/company (and for Valemont's US forces).
 * Any linked Aegis ship or Aegis Ashore battery can lock & fire SM-6 / LRASM / JASSM-ER / Harpoon / Tomahawk
 * at targets detected by ANY other linked node — even 800-1,200 blocks (50-75 chunks) apart!
 */
public final class AegisNetwork {
    private AegisNetwork() {}

    public static final double CEC_LINK_RANGE = 1500.0;

    public record SensorNode(
            String id,
            String networkKey,
            UUID owner,
            String company,
            String faction,
            BvrRadar.SensorKind kind,
            String label,
            String sourceTag,
            double x, double y, double z,
            int radarRange,
            boolean usSensor,
            boolean canFireSm6,
            boolean canFireLrasm,
            boolean canFireJassm,
            boolean canFireHarpoon,
            UUID entityUuid,
            String stationId
    ) {}

    public static final class Track {
        public final int trackId;
        public final UUID entityUuid;
        public final int bvrMissileId;
        public final BvrRadar.Category category;
        public final String classLabel;
        public final BvrRadar.Iff iff;
        public final double x, y, z;
        public final double vx, vy, vz;
        public final float heading;
        public final float speed;
        public final int hullPct;
        public final double stealth;
        public final String sourceTag;
        public final String sensorId;
        public final long lastSeenTick;
        public final float etaSec;
        public final List<double[]> trail;

        public Track(int trackId, UUID entityUuid, int bvrMissileId, BvrRadar.Category category, String classLabel,
                     BvrRadar.Iff iff, double x, double y, double z, double vx, double vy, double vz,
                     float heading, float speed, int hullPct, double stealth, String sourceTag, String sensorId,
                     long lastSeenTick, float etaSec, List<double[]> trail) {
            this.trackId = trackId;
            this.entityUuid = entityUuid;
            this.bvrMissileId = bvrMissileId;
            this.category = category;
            this.classLabel = classLabel;
            this.iff = iff;
            this.x = x; this.y = y; this.z = z;
            this.vx = vx; this.vy = vy; this.vz = vz;
            this.heading = heading;
            this.speed = speed;
            this.hullPct = hullPct;
            this.stealth = stealth;
            this.sourceTag = sourceTag;
            this.sensorId = sensorId;
            this.lastSeenTick = lastSeenTick;
            this.etaSec = etaSec;
            this.trail = trail == null ? List.of() : trail;
        }
    }

    /** Optional synthetic/remote BVR contact (e.g. unloaded distant warship/aircraft or test target across 60+ chunks). */
    public static final class SyntheticContact {
        public final int trackId;
        public final BvrRadar.Category category;
        public final String classLabel;
        public final String faction;
        public final UUID owner;
        public double x, y, z;
        public double vx, vy, vz;
        public float heading;
        public int hullPct = 100;
        public double stealth;
        public float shipRcs = 1.0f;
        public boolean alive = true;

        public SyntheticContact(int trackId, BvrRadar.Category category, String classLabel, String faction, UUID owner,
                                double x, double y, double z, double stealth, float shipRcs) {
            this.trackId = trackId;
            this.category = category;
            this.classLabel = classLabel;
            this.faction = faction == null ? "ostrand" : faction;
            this.owner = owner;
            this.x = x; this.y = y; this.z = z;
            this.stealth = stealth;
            this.shipRcs = shipRcs;
        }
    }

    private static final List<SensorNode> ALL_SENSORS = new ArrayList<>();
    private static final Map<Integer, SyntheticContact> SYNTHETIC = new LinkedHashMap<>();
    private static int nextSynthId = 900_000;
    private static long lastRefreshTick = -1000;

    public static void clear() {
        ALL_SENSORS.clear();
        SYNTHETIC.clear();
        nextSynthId = 900_000;
        lastRefreshTick = -1000;
    }

    public static SyntheticContact registerSynthetic(BvrRadar.Category category, String classLabel, String faction, UUID owner,
                                                     double x, double y, double z, double stealth, float shipRcs) {
        int id = nextSynthId++;
        SyntheticContact sc = new SyntheticContact(id, category, classLabel, faction, owner, x, y, z, stealth, shipRcs);
        SYNTHETIC.put(id, sc);
        return sc;
    }

    public static void removeSynthetic(int trackId) { SYNTHETIC.remove(trackId); }
    public static SyntheticContact syntheticByTrackId(int trackId) { return SYNTHETIC.get(trackId); }

    public static void tick(MinecraftServer server) {
        ServerLevel lv = server.overworld();
        if (lv == null) return;
        long gt = lv.getGameTime();
        if (gt - lastRefreshTick >= 10) {
            refreshSensors(lv);
        }
        // Valemont automated Aegis CEC BVR air-defense against hostile incoming BVR missiles
        if (gt % 20 == 0) {
            autoValemontDefend(lv);
        }
    }

    /** Rebuilds the live table of all Aegis CEC sensor nodes (loaded entities, FleetData, and Aegis Ashore stations). */
    public static void refreshSensors(ServerLevel lv) {
        lastRefreshTick = lv.getGameTime();
        ALL_SENSORS.clear();
        Map<UUID, Boolean> seenShipUuids = new HashMap<>();

        // 1. Aegis Ashore Coastal Defense Stations (both player-owned and Valemont)
        AegisAshoreData ashore = AegisAshoreData.get(lv.getServer());
        for (AegisAshoreData.Station st : ashore.stations.values()) {
            if (!st.radarActive) continue;
            ALL_SENSORS.add(new SensorNode(
                    "ashore:" + st.id,
                    st.networkKey(),
                    st.owner,
                    st.company,
                    st.faction,
                    BvrRadar.SensorKind.AEGIS_ASHORE,
                    st.name,
                    "[AEGIS ASHORE]",
                    st.deckhousePos.getX() + 0.5, st.deckhousePos.getY() + 12.0, st.deckhousePos.getZ() + 0.5,
                    BvrRadar.AEGIS_ASHORE_RANGE,
                    true,
                    st.sm6Ammo > 0,
                    st.lrasmAmmo > 0,
                    st.jassmAmmo > 0,
                    st.lrasmAmmo > 0,
                    null,
                    st.id
            ));
        }

        // 2. Live loaded entities: Aegis Warships, Shipboard Helicopters, US Stealth/Strike Fighters
        for (Entity e : lv.getAllEntities()) {
            if (e.isRemoved()) continue;
            if (e instanceof WarShip w && !w.sinking()) {
                WarClass c = w.cls();
                boolean aegis = BvrRadar.isAegisShip(c);
                boolean valemont = "valemont".equalsIgnoreCase(w.faction());
                if (!aegis && !w.owned()) continue;
                String netKey = w.owned()
                        ? (w.company() != null && !w.company().isEmpty() ? "c:" + w.company() : "p:" + w.owner())
                        : (valemont ? "nation:valemont" : "nation:" + w.faction());
                seenShipUuids.put(w.getUUID(), true);
                boolean canVls = c == WarClass.CG_W || c == WarClass.DDG_W || c == WarClass.FFG_W;
                ALL_SENSORS.add(new SensorNode(
                        "ship:" + w.getUUID(),
                        netKey,
                        w.owner(),
                        w.company(),
                        w.faction(),
                        aegis ? BvrRadar.SensorKind.AEGIS_SHIP : BvrRadar.SensorKind.OTHER_SHIP,
                        BvrRadar.classifyWarClass(c) + " (" + c.id.toUpperCase() + "-" + w.hullNumber() + ")",
                        BvrRadar.cecSourceTag(aegis ? BvrRadar.SensorKind.AEGIS_SHIP : BvrRadar.SensorKind.OTHER_SHIP, w, c.id.toUpperCase()),
                        w.getX(), w.getY() + c.deck + 8.0, w.getZ(),
                        BvrRadar.shipRadarRange(c),
                        c.isUS(),
                        canVls,
                        aegis,
                        c == WarClass.CG_W || c == WarClass.DDG_W,
                        aegis || w.missiles() > 0,
                        w.getUUID(),
                        ""
                ));
            } else if (e instanceof NavalHeli h && h.health() > 0) {
                UUID own = h.owner();
                if (own == null) continue;
                String netKey = "p:" + own;
                FleetShip parent = h.parentShip(lv);
                if (parent != null && parent.company() != null && !parent.company().isEmpty()) netKey = "c:" + parent.company();
                ALL_SENSORS.add(new SensorNode(
                        "heli:" + h.getUUID(),
                        netKey,
                        own,
                        parent != null ? parent.company() : "",
                        "player",
                        BvrRadar.SensorKind.NAVAL_HELI,
                        BvrRadar.classify(h).classLabel(),
                        "[HELI LINK]",
                        h.getX(), h.getY(), h.getZ(),
                        BvrRadar.airRadarRange("naval_heli", h),
                        h.kind() == net.indcomplex.naval.ShipHangar.HeliKind.WEST,
                        false, false, false, false,
                        h.getUUID(),
                        ""
                ));
            } else if (e instanceof Fighter f && !f.display() && f.health() > 0) {
                String path = BvrRadar.entityPath(f);
                if (!BvrRadar.isCecAircraft(path)) continue;
                UUID own = aircraftOwner(f);
                boolean valemont = "valemont".equalsIgnoreCase(f.faction());
                if (own == null && !valemont) continue;
                String netKey = own != null ? "p:" + own : "nation:valemont";
                boolean stealth = "stealth_jet".equals(path) || "jet_strike_w".equals(path);
                ALL_SENSORS.add(new SensorNode(
                        "air:" + f.getUUID(),
                        netKey,
                        own,
                        "",
                        valemont ? "valemont" : "player",
                        stealth ? BvrRadar.SensorKind.STEALTH_FIGHTER : BvrRadar.SensorKind.AIRCRAFT,
                        BvrRadar.classifyJetId(path),
                        BvrRadar.cecSourceTag(stealth ? BvrRadar.SensorKind.STEALTH_FIGHTER : BvrRadar.SensorKind.AIRCRAFT, f, ""),
                        f.getX(), f.getY(), f.getZ(),
                        BvrRadar.airRadarRange(path, f),
                        true,
                        false, false, false, false,
                        f.getUUID(),
                        ""
                ));
            }
        }

        // 3. Unloaded player Aegis ships persisted in FleetData (allows true 50-75 chunk BVR links without chunk loading!)
        FleetData fd = FleetData.get(lv.getServer());
        for (FleetData.Row row : fd.ships.values()) {
            if (seenShipUuids.containsKey(row.id())) continue;
            WarClass c = WarClass.byId(row.cls());
            if (!BvrRadar.isAegisShip(c)) continue;
            String netKey = row.company() != null && !row.company().isEmpty() ? "c:" + row.company() : "p:" + row.owner();
            int hullNum = Math.abs(row.id().hashCode() % 90) + 10;
            String prefix = switch (c) { case CG_W -> "CG"; case DDG_W -> "DDG"; case FFG_W -> "FFG"; default -> "LCS"; };
            ALL_SENSORS.add(new SensorNode(
                    "ship:" + row.id(),
                    netKey,
                    row.owner(),
                    row.company(),
                    "player",
                    BvrRadar.SensorKind.AEGIS_SHIP,
                    BvrRadar.classifyWarClass(c) + " (" + prefix + "-" + hullNum + ")",
                    "[CEC LINK: " + prefix + "-" + hullNum + "]",
                    row.x(), lv.getSeaLevel() + c.deck + 8.0, row.z(),
                    BvrRadar.shipRadarRange(c),
                    c.isUS(),
                    c == WarClass.CG_W || c == WarClass.DDG_W || c == WarClass.FFG_W,
                    true,
                    c == WarClass.CG_W || c == WarClass.DDG_W,
                    true,
                    row.id(),
                    ""
            ));
        }
    }

    public static UUID aircraftOwner(Entity e) {
        for (Entity p : e.getIndirectPassengers()) if (p instanceof Player pl) return pl.getUUID();
        CompoundTag pd = e.getPersistentData();
        if (pd.hasUUID(net.indcomplex.ship.heli.Heli.PLACER)) return pd.getUUID(net.indcomplex.ship.heli.Heli.PLACER);
        return null;
    }

    public static boolean canAccessNode(MinecraftServer s, UUID viewer, SensorNode node) {
        if (viewer == null || node == null) return false;
        if (node.owner != null && (node.owner.equals(viewer) || NavyRules.friend(s, node.owner, viewer))) return true;
        if (node.company != null && !node.company.isEmpty() && Business.isMember(node.company, viewer)) return true;
        return false;
    }

    /** Returns all CEC sensor nodes linked to this viewer/console (within CEC_LINK_RANGE = 1,500 blocks, chained across CEC nodes). */
    public static List<SensorNode> linkedSensors(ServerLevel lv, UUID viewer, String nationFilter, double cx, double cz) {
        if (lv.getGameTime() - lastRefreshTick >= 10 || ALL_SENSORS.isEmpty()) refreshSensors(lv);
        MinecraftServer srv = lv.getServer();
        List<SensorNode> eligible = new ArrayList<>();
        for (SensorNode n : ALL_SENSORS) {
            boolean match = nationFilter != null && !nationFilter.isEmpty()
                    ? nationFilter.equalsIgnoreCase(n.faction)
                    : canAccessNode(srv, viewer, n);
            if (match) eligible.add(n);
        }
        // Include every eligible node within 1,500 blocks of the console/viewer, plus transitive CEC relay links within 1,500 blocks
        List<SensorNode> linked = new ArrayList<>();
        for (SensorNode n : eligible) {
            if (Math.hypot(n.x - cx, n.z - cz) <= CEC_LINK_RANGE) linked.add(n);
        }
        boolean added = true;
        while (added) {
            added = false;
            for (SensorNode n : eligible) {
                if (linked.contains(n)) continue;
                for (SensorNode existing : linked) {
                    if (Math.hypot(n.x - existing.x, n.z - existing.z) <= CEC_LINK_RANGE) {
                        linked.add(n);
                        added = true;
                        break;
                    }
                }
            }
        }
        return linked;
    }

    /** Compute the fused Aegis CEC Tactical Picture for a viewer/console at (cx, cz). */
    public static List<Track> fusedPicture(ServerLevel lv, UUID viewer, String nationFilter, double cx, double cz) {
        List<SensorNode> sensors = linkedSensors(lv, viewer, nationFilter, cx, cz);
        // Always include local console sensor (350m) if viewer is a player
        SensorNode localConsole = new SensorNode(
                "console:local", viewer != null ? "p:" + viewer : "nation:" + nationFilter,
                viewer, "", nationFilter != null ? nationFilter : "player",
                BvrRadar.SensorKind.CONSOLE, "Local Console", "[OWN SPY-6]",
                cx, lv.getSeaLevel() + 10.0, cz,
                sensors.stream().anyMatch(s -> s.kind == BvrRadar.SensorKind.AEGIS_ASHORE && Math.hypot(s.x - cx, s.z - cz) < 40)
                        ? BvrRadar.AEGIS_ASHORE_RANGE : BvrRadar.STANDALONE_CONSOLE_RANGE,
                true, false, false, false, false, null, ""
        );
        List<SensorNode> active = new ArrayList<>(sensors);
        active.add(localConsole);

        Map<Integer, Track> tracks = new LinkedHashMap<>();
        long now = lv.getGameTime();
        Map<UUID, Boolean> seenLiveUuids = new HashMap<>();

        // A. Live loaded entities (ships, aircraft, physical missiles)
        for (Entity e : lv.getAllEntities()) {
            BvrRadar.Classification cls = BvrRadar.classify(e);
            if (cls == null) continue;
            seenLiveUuids.put(e.getUUID(), true);
            SensorNode best = bestDetectingSensor(active, e.getX(), e.getZ(), cls.stealth(), cls.shipRcs(),
                    cls.category() == BvrRadar.Category.MISSILE, false);
            if (best == null) continue;
            BvrRadar.Iff iff = classifyIff(lv, viewer, nationFilter, e);
            Vec3 vel = e.getDeltaMovement();
            float head = vel.horizontalDistanceSqr() > 1e-4 ? (float) (Mth.atan2(-vel.x, vel.z) * Mth.RAD_TO_DEG) : e.getYRot();
            String src = sourceTagFor(best, cx, cz);
            int tid = e.getId();
            tracks.put(tid, new Track(tid, e.getUUID(), 0, cls.category(), cls.classLabel(), iff,
                    e.getX(), e.getY(), e.getZ(), vel.x, vel.y, vel.z,
                    head, (float) vel.length(), cls.hullPct(), cls.stealth(), src, best.id, now, 0f, List.of()));
        }

        // B. Unloaded FleetData ships (true BVR across 50-75 chunks!)
        for (FleetData.Row row : FleetData.get(lv.getServer()).ships.values()) {
            if (seenLiveUuids.containsKey(row.id())) continue;
            WarClass wc = WarClass.byId(row.cls());
            SensorNode best = bestDetectingSensor(active, row.x(), row.z(), 0.0, wc.rcs, false, false);
            if (best == null) continue;
            BvrRadar.Iff iff = BvrRadar.Iff.NEUTRAL;
            if (viewer != null && (viewer.equals(row.owner()) || NavyRules.friend(lv.getServer(), viewer, row.owner()))) {
                iff = BvrRadar.Iff.FRIENDLY;
            }
            int tid = 500_000 + Math.abs(row.id().hashCode() % 300_000);
            tracks.put(tid, new Track(tid, row.id(), 0, BvrRadar.Category.SEA, BvrRadar.classifyWarClass(wc), iff,
                    row.x(), lv.getSeaLevel() + 2.0, row.z(), 0, 0, 0,
                    0f, 0f, row.hull(), 0.0, sourceTagFor(best, cx, cz), best.id, now, 0f, List.of()));
        }

        // C. Synthetic / remote BVR contacts
        for (SyntheticContact sc : SYNTHETIC.values()) {
            if (!sc.alive) continue;
            SensorNode best = bestDetectingSensor(active, sc.x, sc.z, sc.stealth, sc.shipRcs,
                    sc.category == BvrRadar.Category.MISSILE, false);
            if (best == null) continue;
            BvrRadar.Iff iff = classifySyntheticIff(lv, viewer, nationFilter, sc);
            tracks.put(sc.trackId, new Track(sc.trackId, null, 0, sc.category, sc.classLabel, iff,
                    sc.x, sc.y, sc.z, sc.vx, sc.vy, sc.vz, sc.heading,
                    (float) Math.sqrt(sc.vx * sc.vx + sc.vy * sc.vy + sc.vz * sc.vz),
                    sc.hullPct, sc.stealth, sourceTagFor(best, cx, cz), best.id, now, 0f, List.of()));
        }

        // D. All live in-flight BVR missiles (friendly always shown on friendly CEC; hostile subject to stealth RCS!)
        for (BvrMissile.Flight fl : BvrMissile.active()) {
            boolean friendlyMissile = isFriendlyFlight(lv.getServer(), viewer, nationFilter, fl);
            SensorNode best;
            if (friendlyMissile) {
                best = active.isEmpty() ? localConsole : active.get(0);
            } else {
                best = bestDetectingSensor(active, fl.x, fl.z, fl.type.stealth, 1.0f, true, fl.type.eastern);
            }
            if (best == null) continue;
            int tid = 800_000 + fl.id;
            List<double[]> trailCopy = new ArrayList<>(fl.trail);
            String src = friendlyMissile ? "[CEC DATALINK]" : sourceTagFor(best, cx, cz);
            tracks.put(tid, new Track(tid, null, fl.id, BvrRadar.Category.MISSILE, fl.type.label,
                    friendlyMissile ? BvrRadar.Iff.FRIENDLY : BvrRadar.Iff.HOSTILE,
                    fl.x, fl.y, fl.z, fl.vx, fl.vy, fl.vz, fl.headingDeg(), (float) fl.speedBpt(),
                    100, fl.type.stealth, src, best.id, now, fl.etaSeconds(), trailCopy));
        }

        return new ArrayList<>(tracks.values());
    }

    private static SensorNode bestDetectingSensor(List<SensorNode> sensors, double tx, double tz,
                                                  double stealth, float shipRcs, boolean isMissile, boolean isEastMissile) {
        SensorNode best = null;
        double bestScore = Double.MAX_VALUE;
        for (SensorNode s : sensors) {
            double dist = Math.hypot(tx - s.x, tz - s.z);
            double eff = BvrRadar.effectiveDetectRange(s.radarRange, s.usSensor, stealth, shipRcs, isMissile, isEastMissile);
            if (dist <= eff) {
                // Prefer actual Aegis ships / Aegis Ashore / Heli / F-35 over fallback standalone console
                double score = dist + (s.kind == BvrRadar.SensorKind.CONSOLE ? 5000.0 : 0.0);
                if (score < bestScore) { bestScore = score; best = s; }
            }
        }
        return best;
    }

    private static String sourceTagFor(SensorNode s, double cx, double cz) {
        if (s.kind == BvrRadar.SensorKind.CONSOLE) return "[OWN SPY-6]";
        if (s.kind == BvrRadar.SensorKind.AEGIS_ASHORE && Math.hypot(s.x - cx, s.z - cz) < 48.0) return "[OWN SPY-6]";
        if (s.kind == BvrRadar.SensorKind.AEGIS_SHIP && Math.hypot(s.x - cx, s.z - cz) < 60.0) return "[OWN SPY-6]";
        return s.sourceTag;
    }

    private static boolean isFriendlyFlight(MinecraftServer srv, UUID viewer, String nationFilter, BvrMissile.Flight fl) {
        if (nationFilter != null && !nationFilter.isEmpty()) return nationFilter.equalsIgnoreCase(fl.shooterFaction);
        if (viewer == null) return false;
        if (fl.owner != null && (viewer.equals(fl.owner) || NavyRules.friend(srv, viewer, fl.owner))) return true;
        return false;
    }

    private static BvrRadar.Iff classifyIff(ServerLevel lv, UUID viewer, String nationFilter, Entity e) {
        MinecraftServer srv = lv.getServer();
        if (nationFilter != null && !nationFilter.isEmpty()) {
            String ef = e instanceof WarShip w ? w.faction() : e instanceof VehicleBase v ? v.faction() : "";
            if (nationFilter.equalsIgnoreCase(ef)) return BvrRadar.Iff.FRIENDLY;
            if ("raider".equalsIgnoreCase(ef) || e.getTags().contains("indc_raider")) return BvrRadar.Iff.HOSTILE;
            if (!ef.isEmpty() && !"player".equalsIgnoreCase(ef) && !"valemont".equalsIgnoreCase(ef)
                    && !"sunreach".equalsIgnoreCase(ef) && !"verdant".equalsIgnoreCase(ef)) return BvrRadar.Iff.HOSTILE;
            return BvrRadar.Iff.NEUTRAL;
        }
        if (viewer == null) return BvrRadar.Iff.NEUTRAL;
        if (e.getTags().contains("indc_raider")) return BvrRadar.Iff.HOSTILE;
        if (e instanceof WarShip w) {
            if ("raider".equalsIgnoreCase(w.faction()) || "target".equalsIgnoreCase(w.faction())) return BvrRadar.Iff.HOSTILE;
            if (w.owned()) return viewer.equals(w.owner()) || NavyRules.friend(srv, viewer, w.owner()) ? BvrRadar.Iff.FRIENDLY : BvrRadar.Iff.NEUTRAL;
            ServerPlayer sp = srv.getPlayerList().getPlayer(viewer);
            if (sp != null && !w.faction().isEmpty() && Mil.hostile(sp, w.faction())) return BvrRadar.Iff.HOSTILE;
            if ("ostrand".equalsIgnoreCase(w.faction()) || "ironhaven".equalsIgnoreCase(w.faction())) return BvrRadar.Iff.NEUTRAL;
            return BvrRadar.Iff.NEUTRAL;
        }
        if (e instanceof NavalHeli h && h.owner() != null) {
            return viewer.equals(h.owner()) || NavyRules.friend(srv, viewer, h.owner()) ? BvrRadar.Iff.FRIENDLY : BvrRadar.Iff.NEUTRAL;
        }
        if (e instanceof ShipBase sb && sb.owned()) {
            return viewer.equals(sb.owner()) || NavyRules.friend(srv, viewer, sb.owner()) ? BvrRadar.Iff.FRIENDLY : BvrRadar.Iff.NEUTRAL;
        }
        if (e instanceof Fighter f) {
            UUID own = aircraftOwner(f);
            if (own != null && (viewer.equals(own) || NavyRules.friend(srv, viewer, own))) return BvrRadar.Iff.FRIENDLY;
            ServerPlayer sp = srv.getPlayerList().getPlayer(viewer);
            if (sp != null && !f.faction().isEmpty() && Mil.hostile(sp, f.faction())) return BvrRadar.Iff.HOSTILE;
        }
        if (e instanceof net.indcomplex.naval.ShipMissileEntity sm) {
            if (sm.shooter != null && (viewer.equals(sm.shooter) || NavyRules.friend(srv, viewer, sm.shooter))) return BvrRadar.Iff.FRIENDLY;
            return BvrRadar.Iff.HOSTILE;
        }
        return BvrRadar.Iff.NEUTRAL;
    }

    private static BvrRadar.Iff classifySyntheticIff(ServerLevel lv, UUID viewer, String nationFilter, SyntheticContact sc) {
        if ("raider".equalsIgnoreCase(sc.faction) || "hostile".equalsIgnoreCase(sc.faction)
                || "ostrand".equalsIgnoreCase(sc.faction) || "ironhaven".equalsIgnoreCase(sc.faction)) {
            if (nationFilter != null && nationFilter.equalsIgnoreCase(sc.faction)) return BvrRadar.Iff.FRIENDLY;
            return BvrRadar.Iff.HOSTILE;
        }
        if (viewer != null && sc.owner != null && (viewer.equals(sc.owner) || NavyRules.friend(lv.getServer(), viewer, sc.owner))) {
            return BvrRadar.Iff.FRIENDLY;
        }
        if (nationFilter != null && nationFilter.equalsIgnoreCase(sc.faction)) return BvrRadar.Iff.FRIENDLY;
        return BvrRadar.Iff.NEUTRAL;
    }

    /** 1-Click BVR Fire / Intercept from the Tactical Radar Console via any linked Aegis Ashore battery or Aegis ship! */
    public static String fireAtTrack(ServerLevel lv, ServerPlayer sp, int trackId, BvrMissile.Type weapon, double cx, double cz) {
        List<Track> tracks = fusedPicture(lv, sp.getUUID(), null, cx, cz);
        Track target = null;
        for (Track t : tracks) if (t.trackId == trackId) { target = t; break; }
        if (target == null) return "Track lost or no longer on CEC radar.";
        if (target.iff == BvrRadar.Iff.FRIENDLY) return "SAFETY INTERLOCK: Cannot fire at a FRIENDLY track.";
        if (!weapon.canTarget(target.category)) {
            return weapon == BvrMissile.Type.SM_6
                    ? "SM-6 only engages AIR and MISSILE contacts."
                    : weapon.label + " only engages SEA/surface contacts.";
        }

        List<SensorNode> linked = linkedSensors(lv, sp.getUUID(), null, cx, cz);
        SensorNode bestShooter = null;
        double bestDist = Double.MAX_VALUE;
        for (SensorNode s : linked) {
            boolean armed = switch (weapon) {
                case SM_6 -> s.canFireSm6;
                case LRASM -> s.canFireLrasm;
                case JASSM_ER, TOMAHAWK -> s.canFireJassm || s.canFireLrasm;
                case HARPOON, ASM_E -> s.canFireHarpoon || s.canFireLrasm;
            };
            if (!armed) continue;
            double d = Math.hypot(target.x - s.x, target.z - s.z);
            if (d <= weapon.maxRange && d < bestDist) { bestDist = d; bestShooter = s; }
        }
        if (bestShooter == null) {
            return "No linked Aegis ship or Aegis Ashore battery in " + weapon.label + " range (" + weapon.maxRange + "m).";
        }

        // Deduct ammo from Aegis Ashore magazine, or player inventory (creative is free)
        if (!consumeBatteryAmmo(lv, sp, bestShooter, weapon)) {
            return bestShooter.label + " is out of " + weapon.label + " rounds (reload station or carry rounds).";
        }

        Vec3 from = new Vec3(bestShooter.x, bestShooter.y + 4.0, bestShooter.z);
        Vec3 to = new Vec3(target.x, target.y, target.z);
        BvrMissile.Flight fl = BvrMissile.launch(lv, weapon, sp.getUUID(), bestShooter.networkKey, "player",
                bestShooter.label, from, target.trackId, target.entityUuid, target.bvrMissileId, target.category, to);
        if (fl == null) return "Airspace congested: too many live BVR missiles.";
        return String.format("%s AWAY from %s -> %s (%dm, ETA %.1fs)",
                weapon.label, bestShooter.label, target.classLabel, (int) bestDist, fl.etaSeconds());
    }

    private static boolean consumeBatteryAmmo(ServerLevel lv, ServerPlayer sp, SensorNode shooter, BvrMissile.Type weapon) {
        if (sp.getAbilities().instabuild) return true;
        if (shooter.kind == BvrRadar.SensorKind.AEGIS_ASHORE && !shooter.stationId.isEmpty()) {
            AegisAshoreData data = AegisAshoreData.get(lv.getServer());
            AegisAshoreData.Station st = data.stations.get(shooter.stationId);
            if (st != null) {
                if (weapon == BvrMissile.Type.SM_6 && st.sm6Ammo > 0) { st.sm6Ammo--; data.setDirty(); return true; }
                if ((weapon == BvrMissile.Type.LRASM || weapon == BvrMissile.Type.HARPOON) && st.lrasmAmmo > 0) { st.lrasmAmmo--; data.setDirty(); return true; }
                if ((weapon == BvrMissile.Type.JASSM_ER || weapon == BvrMissile.Type.TOMAHAWK) && st.jassmAmmo > 0) { st.jassmAmmo--; data.setDirty(); return true; }
            }
        }
        // Fallback: consume matching missile item from player inventory or ship magazine
        if (shooter.entityUuid != null && lv.getEntity(shooter.entityUuid) instanceof FleetShip fs && fs.missiles() > 0) {
            return true; // ship carries onboard VLS/ASM cells
        }
        Item need = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", weapon.itemPath)).orElse(null);
        if (need != null) {
            for (int i = 0; i < sp.getInventory().getContainerSize(); i++) {
                ItemStack stack = sp.getInventory().getItem(i);
                if (stack.is(need) && stack.getCount() > 0) {
                    stack.shrink(1);
                    return true;
                }
            }
        }
        // Shipboard Aegis VLS ready stock if unloaded FleetData ship has ammoPct > 0
        if (shooter.entityUuid != null) {
            FleetData.Row row = FleetData.get(lv.getServer()).ships.get(shooter.entityUuid);
            if (row != null && row.ammoPct() > 0) return true;
        }
        return false;
    }

    /** Valemont's US Aegis Ashore & Aegis ships automatically fire SM-6 BVR interceptors at detected hostile BVR missiles. */
    private static void autoValemontDefend(ServerLevel lv) {
        List<SensorNode> valNodes = new ArrayList<>();
        for (SensorNode s : ALL_SENSORS) if ("valemont".equalsIgnoreCase(s.faction) && s.canFireSm6) valNodes.add(s);
        if (valNodes.isEmpty()) return;
        for (BvrMissile.Flight incoming : BvrMissile.active()) {
            if ("valemont".equalsIgnoreCase(incoming.shooterFaction) || incoming.type == BvrMissile.Type.SM_6) continue;
            // Check if already targeted by an SM-6
            boolean alreadyTargeted = false;
            for (BvrMissile.Flight other : BvrMissile.active()) {
                if (other.type == BvrMissile.Type.SM_6 && other.targetBvrMissileId == incoming.id) { alreadyTargeted = true; break; }
            }
            if (alreadyTargeted) continue;
            for (SensorNode s : valNodes) {
                double d = Math.hypot(incoming.x - s.x, incoming.z - s.z);
                double detect = BvrRadar.effectiveDetectRange(s.radarRange, true, incoming.type.stealth, 1.0f, true, incoming.type.eastern);
                if (d <= detect && d <= BvrMissile.Type.SM_6.maxRange) {
                    BvrMissile.launch(lv, BvrMissile.Type.SM_6, null, "nation:valemont", "valemont", s.label,
                            new Vec3(s.x, s.y + 4, s.z), 800_000 + incoming.id, null, incoming.id,
                            BvrRadar.Category.MISSILE, new Vec3(incoming.x, incoming.y, incoming.z));
                    break;
                }
            }
        }
    }

    /** Serialize a complete Tactical Radar Console snapshot to NBT for the client GUI. */
    public static CompoundTag snapshot(ServerLevel lv, ServerPlayer sp, double cx, double cz, String title) {
        CompoundTag out = new CompoundTag();
        out.putString("title", title == null ? "AEGIS CEC TACTICAL SCOPE" : title);
        out.putDouble("cx", cx);
        out.putDouble("cz", cz);
        out.putLong("tick", lv.getGameTime());

        List<SensorNode> sensors = linkedSensors(lv, sp.getUUID(), null, cx, cz);
        List<Track> tracks = fusedPicture(lv, sp.getUUID(), null, cx, cz);

        int ships = 0, ashoreCount = 0, airNodes = 0, sm6Tot = 0, lrasmTot = 0, jassmTot = 0;
        AegisAshoreData ashoreData = AegisAshoreData.get(lv.getServer());
        ListTag sensorList = new ListTag();
        for (SensorNode s : sensors) {
            CompoundTag st = new CompoundTag();
            st.putString("id", s.id);
            st.putString("kind", s.kind.name());
            st.putString("label", s.label);
            st.putString("tag", s.sourceTag);
            st.putDouble("x", s.x);
            st.putDouble("z", s.z);
            st.putInt("range", s.radarRange);
            sensorList.add(st);
            if (s.kind == BvrRadar.SensorKind.AEGIS_SHIP || s.kind == BvrRadar.SensorKind.OTHER_SHIP) { ships++; sm6Tot += 16; lrasmTot += 8; }
            else if (s.kind == BvrRadar.SensorKind.AEGIS_ASHORE) {
                ashoreCount++;
                AegisAshoreData.Station as = ashoreData.stations.get(s.stationId);
                if (as != null) { sm6Tot += as.sm6Ammo; lrasmTot += as.lrasmAmmo; jassmTot += as.jassmAmmo; }
            } else if (s.kind == BvrRadar.SensorKind.NAVAL_HELI || s.kind == BvrRadar.SensorKind.STEALTH_FIGHTER || s.kind == BvrRadar.SensorKind.AIRCRAFT) {
                airNodes++;
            }
        }
        out.put("sensors", sensorList);
        out.putInt("nShips", ships);
        out.putInt("nAshore", ashoreCount);
        out.putInt("nAir", airNodes);
        out.putInt("sm6Ammo", sm6Tot);
        out.putInt("lrasmAmmo", lrasmTot);
        out.putInt("jassmAmmo", jassmTot);

        ListTag trackList = new ListTag();
        for (Track tr : tracks) {
            CompoundTag tt = new CompoundTag();
            tt.putInt("id", tr.trackId);
            tt.putInt("cat", tr.category.ordinal());
            tt.putInt("iff", tr.iff.ordinal());
            tt.putString("cls", tr.classLabel);
            tt.putDouble("x", tr.x);
            tt.putDouble("y", tr.y);
            tt.putDouble("z", tr.z);
            tt.putFloat("hdg", tr.heading);
            tt.putFloat("spd", tr.speed);
            tt.putInt("hull", tr.hullPct);
            tt.putDouble("stl", tr.stealth);
            tt.putString("src", tr.sourceTag);
            tt.putFloat("eta", tr.etaSec);
            if (!tr.trail.isEmpty()) {
                ListTag pts = new ListTag();
                for (double[] p : tr.trail) {
                    CompoundTag pt = new CompoundTag();
                    pt.putDouble("x", p[0]);
                    pt.putDouble("z", p[1]);
                    pts.add(pt);
                }
                tt.put("trail", pts);
            }
            trackList.add(tt);
        }
        out.put("tracks", trackList);
        return out;
    }
}
