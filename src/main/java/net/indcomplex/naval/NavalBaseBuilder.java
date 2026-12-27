/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.IndComplex;
import net.indcomplex.airdef.AirDefBlocks;
import net.indcomplex.airdef.AirDefServer;
import net.indcomplex.aviation.AtcTower;
import net.indcomplex.core.Hooks;
import net.indcomplex.factions.FactionDoctrine;
import net.indcomplex.factions.Factions;
import net.indcomplex.factions.ShoreBatteryBE;
import net.indcomplex.military.Mil;
import net.indcomplex.people.People;
import net.indcomplex.sentry.Sentry;
import net.indcomplex.sentry.SentryBE;
import net.indcomplex.vehicles2.FuelPumpBlock;
import net.indcomplex.vehicles2.Vehicles2;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * 043: Faction-styled Naval Base & Coastal Patrol Station block builder.
 *
 * Architectural styles:
 * - WESTERN (US/Valemont/Sunreach/Verdant/Tarnfell): clean white/gray concrete, navy-blue steel trim, radomes, arched heli hangars.
 * - EASTERN (Ostrand/Ironhaven/Kaldera): heavy grey-green fortified bunkers, angular dark concrete piers, blast walls, ZERO lasers.
 * - MIDDLE (Red Mesa/Saltmarsh/Brinehold): coastal stone-brick & steel docks, timber-and-steel boathouses, lantern quays, ZERO lasers.
 *
 * Strictly checks player claims & off-limits zones before modifying any block, and registers every pier into {@link NavalData}.
 */
public final class NavalBaseBuilder {
    private NavalBaseBuilder() {}

    public static final String LOGISTICS_TAG = "indc_naval_logistics";

    private record Palette(BlockState deck, BlockState wall, BlockState trim, BlockState roof, BlockState accent, BlockState bunker) {}

    private static Palette palette(NavalBases.Style style) {
        return switch (style) {
            case WESTERN -> new Palette(
                    Blocks.POLISHED_ANDESITE.defaultBlockState(),
                    Blocks.WHITE_CONCRETE.defaultBlockState(),
                    Blocks.BLUE_CONCRETE.defaultBlockState(),
                    Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(),
                    Blocks.GRAY_CONCRETE.defaultBlockState(),
                    Blocks.SMOOTH_STONE.defaultBlockState()
            );
            case EASTERN -> new Palette(
                    Blocks.GRAY_CONCRETE.defaultBlockState(),
                    Blocks.GREEN_TERRACOTTA.defaultBlockState(),
                    Blocks.DEEPSLATE_BRICKS.defaultBlockState(),
                    Blocks.POLISHED_DEEPSLATE.defaultBlockState(),
                    Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(),
                    Blocks.COBBLED_DEEPSLATE.defaultBlockState()
            );
            case MIDDLE -> new Palette(
                    Blocks.STONE_BRICKS.defaultBlockState(),
                    Blocks.SMOOTH_SANDSTONE.defaultBlockState(),
                    Blocks.POLISHED_ANDESITE.defaultBlockState(),
                    Blocks.SPRUCE_PLANKS.defaultBlockState(),
                    Blocks.GRAY_CONCRETE.defaultBlockState(),
                    Blocks.BRICKS.defaultBlockState()
            );
        };
    }

    /**
     * Builds the naval base or coastal patrol station safely.
     * Returns false without modifying a single block if any part touches a player claim or off-limits zone.
     */
    public static boolean build(ServerLevel lv, NavalBases.Site site) {
        boolean large = site.isLarge();
        int halfW = large ? 28 : 16;
        int landBack = large ? 32 : 20;
        int seaFwd = large ? 32 : 20;

        // 1) Strict player-claim & off-limits check across entire footprint
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int a : new int[]{-landBack, seaFwd}) {
            for (int r : new int[]{-halfW, halfW}) {
                BlockPos p = local(site, a, r, 0);
                minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
                minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
            }
        }
        BlockPos mid = new BlockPos((minX + maxX) / 2, site.deckY(), (minZ + maxZ) / 2);
        if (!AtcTower.canPlace(lv, mid, (maxX - minX) / 2 + 2, (maxZ - minZ) / 2 + 2)) {
            IndComplex.LOG.warn("[navalbase] skipped {} at {}: overlaps player claim or off-limits zone", site.id(), site.origin().toShortString());
            return false;
        }

        Palette pal = palette(site.style());
        Direction sea = site.sea();
        Direction inland = sea.getOpposite();
        Direction right = sea.getClockWise();

        // 2) Paved coastal quay & foundation apron (along = -landBack..0, across = -halfW..halfW)
        for (int along = -landBack; along <= 0; along++) {
            for (int across = -halfW; across <= halfW; across++) {
                boolean border = along == -landBack || along == 0 || Math.abs(across) == halfW;
                for (int dy = -4; dy <= 0; dy++) {
                    BlockPos p = local(site, along, across, dy);
                    if (dy == 0) set(lv, p, border ? pal.trim : pal.deck);
                    else if (lv.getBlockState(p).isAir() || !lv.getBlockState(p).blocksMotion()) set(lv, p, pal.bunker);
                }
                for (int dy = 1; dy <= 14; dy++) set(lv, local(site, along, across, dy), Blocks.AIR.defaultBlockState());
            }
        }

        // 3) Deep-water repair pier extending seaward (along = 1..seaFwd, across = -4..4) + dredged deep-water ship berths
        int pierHalf = large ? 4 : 3;
        for (int along = 1; along <= seaFwd; along++) {
            for (int across = -pierHalf - 8; across <= pierHalf + 8; across++) {
                boolean onPier = Math.abs(across) <= pierHalf && along <= seaFwd - 2;
                if (onPier) {
                    boolean edge = Math.abs(across) == pierHalf || along == seaFwd - 2;
                    set(lv, local(site, along, across, 0), edge ? pal.trim : pal.deck);
                    if (edge && along % 5 == 0) {
                        for (int dy = -6; dy <= -1; dy++) set(lv, local(site, along, across, dy), pal.bunker);
                        set(lv, local(site, along, across, 1), Blocks.IRON_BARS.defaultBlockState());
                        set(lv, local(site, along, across, 2), Blocks.LANTERN.defaultBlockState());
                    }
                    for (int dy = 1; dy <= 8; dy++) {
                        if (!(edge && along % 5 == 0 && dy <= 2)) set(lv, local(site, along, across, dy), Blocks.AIR.defaultBlockState());
                    }
                } else {
                    // Dredge deep-water slipways alongside pier so warships & player fleets dock cleanly
                    for (int dy = -6; dy <= -1; dy++) set(lv, local(site, along, across, dy), Blocks.WATER.defaultBlockState());
                    for (int dy = 0; dy <= 8; dy++) set(lv, local(site, along, across, dy), Blocks.AIR.defaultBlockState());
                }
            }
        }
        // Harbor Master block, fuel pumps & repair crates on the pier
        set(lv, local(site, 4, 0, 1), Naval.HARBOR_MASTER.get().defaultBlockState());
        BlockState pump = Vehicles2.FUEL_PUMP.get().defaultBlockState().setValue(FuelPumpBlock.AVIATION, false).setValue(HorizontalDirectionalBlock.FACING, sea);
        BlockState crate = Vehicles2.AMMO_CRATE.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, sea);
        set(lv, local(site, 8, -pierHalf + 1, 1), pump);
        set(lv, local(site, 8, pierHalf - 1, 1), crate);
        set(lv, local(site, 12, pierHalf - 1, 1), crate);
        placeSign(lv, local(site, 2, -pierHalf, 2), sea, "NAVAL REPAIR", "REARM & REFIT", clip(site.name(), 15), "/navalbase service");

        // 4) Munitions Bunker & Logistics Depot (along = -12..-4, across = -halfW+2..-halfW+10)
        buildMunitionsBunker(lv, site, pal, -11, -halfW + 3, sea);

        // 5) Helipad & Helicopter Hangar (right flank)
        int heliAlong = large ? -14 : -10;
        int heliAcross = large ? 12 : 6;
        buildHelipadAndHangar(lv, site, pal, heliAlong, heliAcross, large, sea);

        // 6) Naval Radar Complex (500m high-power phased-array dome for Valemont; coastal radar mast for others)
        int radAlong = large ? -22 : -14;
        int radAcross = large ? -12 : -6;
        buildRadarTower(lv, site, pal, radAlong, radAcross, site.hasLrasm());

        // 7) Coastal Anti-Ship Missile Launcher Pad (LRASM/JASSM on ALL Valemont bases; Coastal ASM on major fleet bases)
        if (site.hasCoastalAsm()) {
            buildCoastalAsmPad(lv, site, pal, large ? -6 : -4, large ? -16 : -10, sea);
        }

        // 8) Bloc Air Defense (Patriot + CRAM + Valemont Laser on Large; Stolb + AA/Bofors ZERO lasers on East; Regional on Middle)
        buildAirDefenses(lv, site, large, sea, inland);

        // 9) Multi-story furnished ATC Control Tower on Large Naval Bases
        if (large) {
            BlockPos towerBase = local(site, -24, 16, 0);
            AtcTower.build(lv, towerBase, sea, site.nation(), site.name(), true);
        }

        // 10) Spawn NPC Naval Logistics Sailors (`sailor` uniform) on the Repair Pier & Munitions Depot
        spawnLogisticsSailor(lv, local(site, 6, 0, 1), sea, site, "Naval Logistics Officer");
        spawnLogisticsSailor(lv, local(site, -3, -halfW + 6, 1), sea, site, "Munitions Chief");

        // 11) Register deep-water pier into NavalData so PORT_REPAIR, harbor refit & heli charter recognize this base
        registerNavalDataPort(lv, site);
        IndComplex.LOG.info("[navalbase] built {} ({} {}, radar {}m, LRASM={}, ASM={}) at {}",
                site.name(), site.nation(), site.tier(), site.radarRange(), site.hasLrasm(), site.hasCoastalAsm(), site.origin().toShortString());
        return true;
    }

    private static void buildMunitionsBunker(ServerLevel lv, NavalBases.Site site, Palette pal, int a0, int r0, Direction facing) {
        int len = 7, wid = 7, h = 4;
        for (int da = 0; da < len; da++) {
            for (int dr = 0; dr < wid; dr++) {
                boolean wall = da == 0 || da == len - 1 || dr == 0 || dr == wid - 1;
                for (int dy = 1; dy <= h; dy++) {
                    BlockPos p = local(site, a0 + da, r0 + dr, dy);
                    if (dy == h) set(lv, p, pal.bunker);
                    else if (wall) set(lv, p, dy == 1 ? pal.bunker : pal.wall);
                    else set(lv, p, Blocks.AIR.defaultBlockState());
                }
            }
        }
        // Entrance facing the pier (+along)
        set(lv, local(site, a0 + len - 1, r0 + wid / 2, 1), Blocks.AIR.defaultBlockState());
        set(lv, local(site, a0 + len - 1, r0 + wid / 2, 2), Blocks.AIR.defaultBlockState());
        // Interior munitions crates, barrels & lighting
        set(lv, local(site, a0 + 1, r0 + 1, 1), Vehicles2.AMMO_CRATE.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing));
        set(lv, local(site, a0 + 1, r0 + 3, 1), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
        set(lv, local(site, a0 + 1, r0 + 5, 1), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing));
        set(lv, local(site, a0 + 3, r0 + 3, 3), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        placeSign(lv, local(site, a0 + len, r0 + wid / 2, 3), facing, "MUNITIONS DEPOT", "FLEET RESTOCK", site.nation().toUpperCase());
    }

    private static void buildHelipadAndHangar(ServerLevel lv, NavalBases.Site site, Palette pal, int ca, int cr, boolean large, Direction facing) {
        int rad = large ? 5 : 4;
        // Helipad with H mark and perimeter sea lanterns
        for (int da = -rad; da <= rad; da++) {
            for (int dr = -rad; dr <= rad; dr++) {
                boolean border = Math.abs(da) == rad || Math.abs(dr) == rad;
                boolean hBar = (Math.abs(dr) == 2 && Math.abs(da) <= 2) || (da == 0 && Math.abs(dr) <= 2);
                BlockState st = border ? Blocks.YELLOW_CONCRETE.defaultBlockState()
                        : hBar ? Blocks.WHITE_CONCRETE.defaultBlockState() : Blocks.GRAY_CONCRETE.defaultBlockState();
                set(lv, local(site, ca + da, cr + dr, 0), st);
            }
        }
        for (int s1 : new int[]{-rad, rad}) for (int s2 : new int[]{-rad, rad}) {
            set(lv, local(site, ca + s1, cr + s2, 0), Blocks.SEA_LANTERN.defaultBlockState());
        }
        // Helicopter Hangar immediately behind the helipad (-along)
        int hLen = large ? 9 : 7, hWid = large ? 11 : 7, hTop = large ? 7 : 5;
        int ha0 = ca - rad - hLen;
        int hr0 = cr - hWid / 2;
        for (int da = 0; da < hLen; da++) {
            for (int dr = 0; dr < hWid; dr++) {
                boolean sideWall = dr == 0 || dr == hWid - 1;
                boolean backWall = da == 0;
                boolean frontOpen = da == hLen - 1 && dr > 0 && dr < hWid - 1;
                for (int dy = 1; dy <= hTop; dy++) {
                    BlockPos p = local(site, ha0 + da, hr0 + dr, dy);
                    if (dy == hTop) set(lv, p, site.style() == NavalBases.Style.WESTERN ? pal.roof : pal.bunker);
                    else if (sideWall || backWall) set(lv, p, dy == 1 ? pal.trim : pal.wall);
                    else if (frontOpen && dy == hTop - 1) set(lv, p, pal.trim);
                    else set(lv, p, Blocks.AIR.defaultBlockState());
                }
            }
        }
        set(lv, local(site, ha0 + hLen / 2, cr, hTop - 1), Blocks.SEA_LANTERN.defaultBlockState());
        set(lv, local(site, ha0 + 1, cr, 1), Vehicles2.FUEL_PUMP.get().defaultBlockState().setValue(FuelPumpBlock.AVIATION, true).setValue(HorizontalDirectionalBlock.FACING, facing));
    }

    private static void buildRadarTower(ServerLevel lv, NavalBases.Site site, Palette pal, int ca, int cr, boolean phasedArrayDome) {
        int baseH = phasedArrayDome ? 7 : 5;
        for (int da = -2; da <= 2; da++) {
            for (int dr = -2; dr <= 2; dr++) {
                boolean edge = Math.abs(da) == 2 || Math.abs(dr) == 2;
                for (int dy = 1; dy <= baseH; dy++) {
                    BlockPos p = local(site, ca + da, cr + dr, dy);
                    set(lv, p, edge || dy == baseH ? (dy == 1 || dy == baseH ? pal.trim : pal.wall) : Blocks.AIR.defaultBlockState());
                }
            }
        }
        if (phasedArrayDome) {
            // Valemont 500-block High-Power Phased-Array Naval Radar radome + rotating radar dish
            for (int da = -2; da <= 2; da++) for (int dr = -2; dr <= 2; dr++) {
                if (Math.abs(da) == 2 && Math.abs(dr) == 2) continue;
                boolean shell = Math.abs(da) == 2 || Math.abs(dr) == 2;
                set(lv, local(site, ca + da, cr + dr, baseH + 1), shell ? Blocks.WHITE_CONCRETE.defaultBlockState() : Blocks.SEA_LANTERN.defaultBlockState());
                set(lv, local(site, ca + da, cr + dr, baseH + 2), shell ? Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState() : Blocks.AIR.defaultBlockState());
            }
            for (int da = -1; da <= 1; da++) for (int dr = -1; dr <= 1; dr++) {
                set(lv, local(site, ca + da, cr + dr, baseH + 3), Blocks.WHITE_CONCRETE.defaultBlockState());
            }
            set(lv, local(site, ca, cr, baseH + 4), Mil.RADAR.get().defaultBlockState());
            placeSign(lv, local(site, ca + 3, cr, 2), site.sea(), "NAVAL RADAR", "PHASED ARRAY", "RANGE 500M", "LRASM LINKED");
        } else {
            set(lv, local(site, ca, cr, baseH + 1), Mil.RADAR.get().defaultBlockState());
            placeSign(lv, local(site, ca + 3, cr, 2), site.sea(), "COASTAL RADAR", "RANGE " + site.radarRange() + "M", site.nation().toUpperCase());
        }
    }

    private static void buildCoastalAsmPad(ServerLevel lv, NavalBases.Site site, Palette pal, int ca, int cr, Direction sea) {
        for (int da = -3; da <= 3; da++) {
            for (int dr = -3; dr <= 3; dr++) {
                boolean rim = Math.abs(da) == 3 || Math.abs(dr) == 3;
                set(lv, local(site, ca + da, cr + dr, 0), rim ? Blocks.YELLOW_CONCRETE.defaultBlockState() : pal.bunker);
                if (rim && (Math.abs(da) != 3 || Math.abs(dr) != 3)) {
                    set(lv, local(site, ca + da, cr + dr, 1), pal.bunker);
                }
            }
        }
        // ShoreBattery block entity + launcher rail props
        BlockPos batPos = local(site, ca, cr, 1);
        set(lv, batPos, Factions.BATTERY.get().defaultBlockState());
        if (lv.getBlockEntity(batPos) instanceof ShoreBatteryBE sb) {
            sb.nation = site.nation();
            sb.setChanged();
        }
        set(lv, local(site, ca - 1, cr - 1, 1), Blocks.IRON_BLOCK.defaultBlockState());
        set(lv, local(site, ca - 1, cr + 1, 1), Blocks.IRON_BLOCK.defaultBlockState());
        set(lv, local(site, ca - 1, cr - 1, 2), Blocks.ANVIL.defaultBlockState());
        set(lv, local(site, ca - 1, cr + 1, 2), Blocks.ANVIL.defaultBlockState());
        String label = site.hasLrasm() ? "LRASM / JASSM" : "COASTAL ASM";
        placeSign(lv, local(site, ca + 4, cr, 1), sea, label, "ANTI-SHIP", "AUTO BATTERY", site.nation().toUpperCase());
    }

    private static void buildAirDefenses(ServerLevel lv, NavalBases.Site site, boolean large, Direction sea, Direction inland) {
        String nat = site.nation();
        boolean west = FactionDoctrine.isWestern(nat);
        boolean east = FactionDoctrine.isEastern(nat);
        boolean laser = site.hasLaserDefense();

        // Short-range CIWS / AA sentries on quay flanks
        BlockPos leftTurret = local(site, -2, large ? -10 : -6, 1);
        BlockPos rightTurret = local(site, -2, large ? 10 : 6, 1);
        if (west) {
            placeSentry(lv, leftTurret, Sentry.CRAM.get(), sea, nat, false);
            placeSentry(lv, rightTurret, Sentry.CRAM.get(), sea, nat, false);
            if (laser) {
                // Valemont Large Naval Bases get an active Laser Sentry overlooking the pier & airspace
                placeSentry(lv, local(site, -6, 0, 1), Sentry.CRAM.get(), sea, nat, true);
            }
        } else if (east) {
            // Strictly ZERO lasers on Eastern bases: Bofors AA + Mil.AA
            placeSentry(lv, leftTurret, Sentry.BOFORS.get(), sea, nat, false);
            set(lv, rightTurret, Mil.AA.get().defaultBlockState());
        } else {
            // Middle / regional mix: Bofors AA + Mil.AA, ZERO lasers
            placeSentry(lv, leftTurret, Sentry.BOFORS.get(), sea, nat, false);
            set(lv, rightTurret, Mil.AA.get().defaultBlockState());
        }

        // Long-range SAM systems
        if (large) {
            BlockPos samOrigin = minCorner(local(site, -26, -4, 1), local(site, -16, -2, 1));
            BlockPos radOrigin = minCorner(local(site, -26, 2, 1), local(site, -17, 4, 1));
            if (west) {
                AirDefServer.placeNationUnit(lv, samOrigin, sea, AirDefBlocks.BATTERY.get(), nat);
                AirDefServer.placeNationUnit(lv, radOrigin, sea, AirDefBlocks.ARRAY.get(), nat);
            } else if (east) {
                AirDefServer.placeNationUnit(lv, samOrigin, sea, AirDefBlocks.STOLB.get(), nat);
                AirDefServer.placeNationUnit(lv, radOrigin, sea, AirDefBlocks.STOLB_RADAR.get(), nat);
            } else {
                set(lv, local(site, -18, 0, 1), Mil.SAM.get().defaultBlockState());
            }
        } else {
            // Small Coastal Patrol Stations still have point SAM air defense
            set(lv, local(site, -14, 0, 1), Mil.SAM.get().defaultBlockState());
        }
    }

    private static void placeSentry(ServerLevel lv, BlockPos p, net.minecraft.world.level.block.Block blk, Direction facing, String nation, boolean laser) {
        if (!lv.isInWorldBounds(p) || net.indcomplex.command.Site.claimAt(lv, p.getX(), p.getZ()) != null) return;
        lv.setBlock(p, blk.defaultBlockState(), 3);
        if (lv.getBlockEntity(p) instanceof SentryBE be) {
            be.installNation(nation, facing, laser);
        }
    }

    private static void spawnLogisticsSailor(ServerLevel lv, BlockPos pos, Direction facing, NavalBases.Site site, String title) {
        List<Entity> existing = lv.getEntities((Entity) null, new AABB(pos).inflate(3.5), e -> e.isAlive() && e.getTags().contains(LOGISTICS_TAG));
        if (!existing.isEmpty()) return;

        Entity e = null;
        try {
            e = Hooks.spawnNpc.spawn(lv, pos, "port_authority", "sailor");
        } catch (Exception ignored) {}
        if (e == null) {
            try {
                var npc = net.indcomplex.world.World.NPC.get().create(lv);
                if (npc != null) {
                    npc.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, facing.toYRot(), 0f);
                    lv.addFreshEntity(npc);
                    e = npc;
                }
            } catch (Exception ignored) {}
        }
        if (e == null) return;
        float yaw = facing.toYRot();
        e.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0f);
        e.setYHeadRot(yaw); e.setYBodyRot(yaw);
        e.addTag(LOGISTICS_TAG);
        e.addTag("indc_nb:" + site.id());
        e.addTag("indc_nb_nation:" + site.nation());
        e.setCustomName(Component.literal(title));
        if (e instanceof Mob mob) { mob.setNoAi(true); mob.setPersistenceRequired(); }
        People.look(e, site.nation(), "sailor");
    }

    /** Registers this Naval Base's deep-water pier into NavalData so PORT_REPAIR, refit, and heli charter see it automatically. */
    public static NavalData.Port registerNavalDataPort(ServerLevel lv, NavalBases.Site site) {
        NavalData nd = NavalData.get(lv);
        BlockPos p = site.pierPos();
        NavalData.Port existing = nd.nearest(p, 24);
        if (existing != null) {
            existing.origin = site.origin();
            existing.dir = site.sea();
            existing.deckY = site.deckY();
            existing.pos = p;
            nd.setDirty();
            return existing;
        }
        NavalData.Port port = new NavalData.Port(p, site.name());
        port.origin = site.origin();
        port.dir = site.sea();
        port.deckY = site.deckY();
        nd.ports.put(p.asLong(), port);
        nd.setDirty();
        return port;
    }

    /** Local (along seaward, across right, dy above deckY) to world BlockPos. */
    public static BlockPos local(NavalBases.Site site, int along, int across, int dy) {
        Direction f = site.sea();
        Direction r = f.getClockWise();
        return new BlockPos(
                site.origin().getX() + f.getStepX() * along + r.getStepX() * across,
                site.deckY() + dy,
                site.origin().getZ() + f.getStepZ() * along + r.getStepZ() * across
        );
    }

    private static BlockPos minCorner(BlockPos a, BlockPos b) {
        return new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
    }

    private static void set(ServerLevel lv, BlockPos p, BlockState st) {
        if (lv.isInWorldBounds(p)) lv.setBlock(p, st, 2);
    }

    private static void placeSign(ServerLevel lv, BlockPos pos, Direction facing, String... lines) {
        if (!lv.isInWorldBounds(pos)) return;
        lv.setBlock(pos, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, facing), 2);
        if (lv.getBlockEntity(pos) instanceof SignBlockEntity sb) {
            Component[] m = new Component[4];
            for (int i = 0; i < 4; i++) m[i] = Component.literal(i < lines.length ? clip(lines[i], 15) : "");
            sb.setText(new SignText(m, m, DyeColor.WHITE, false), true);
            sb.setWaxed(true); sb.setChanged();
        }
    }

    private static String clip(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n);
    }
}
