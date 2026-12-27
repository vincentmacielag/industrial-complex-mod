/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aviation;

import net.indcomplex.IndComplex;
import net.indcomplex.airdef.AirBigBlock;
import net.indcomplex.airdef.AirDefBlocks;
import net.indcomplex.armor.Armor;
import net.indcomplex.armor.ArmorTier;
import net.indcomplex.core.Hooks;
import net.indcomplex.military.Mil;
import net.indcomplex.people.People;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.UUID;

/**
 * 043: Multi-story furnished Air Traffic Control (ATC) Tower builder for civilian airports, military airbases,
 * and faction naval bases. Includes ground operations lobby, continuous stairwell/ladder shaft, panoramic glass
 * control cab with illuminated radar & flight-strip consoles, rooftop rotating radar beacon & VHF/UHF antennas,
 * and an ATC Controller NPC wearing a comms headset.
 *
 * Strictly non-destructive to player-owned lots/claims and off-limits repair zones.
 */
public final class AtcTower {
    private AtcTower() {}

    public static final String CONTROLLER_TAG = "indc_atc_controller";
    public static final String HEADSET_NAME = "ATC Comms Headset";

    /** Off-limits world repair zones that must NEVER be touched by any tower, military base, or naval base. */
    private static final int[][] OFF_LIMITS = {
            {95, -34, 128, -5},
            {356, -475, 388, -446},
            {401, -246, 444, -203},
            {2762, -2200, 2777, -2185},
            {-7440, -1424, -7233, -1073},
            {8848, 11072, 8943, 11263}
    };

    public record Built(BlockPos base, BlockPos cabCenter, BlockPos radarPos, UUID controllerId) {}

    /** True if the XZ rectangle overlaps any protected off-limits world repair zone (with safety margin). */
    public static boolean inOffLimits(int x0, int z0, int x1, int z1) {
        int a0 = Math.min(x0, x1) - 4, a1 = Math.max(x0, x1) + 4;
        int b0 = Math.min(z0, z1) - 4, b1 = Math.max(z0, z1) + 4;
        for (int[] z : OFF_LIMITS) {
            if (a0 <= z[2] && a1 >= z[0] && b0 <= z[3] && b1 >= z[1]) return true;
        }
        return false;
    }

    /** True if the footprint around base is completely free of player-owned claims and off-limits zones. */
    public static boolean canPlace(ServerLevel lv, BlockPos base, int halfW, int halfD) {
        int x0 = base.getX() - halfW - 2, x1 = base.getX() + halfW + 2;
        int z0 = base.getZ() - halfD - 2, z1 = base.getZ() + halfD + 2;
        if (inOffLimits(x0, z0, x1, z1)) return false;
        if (Hooks.claimed.test(new BoundingBox(x0, lv.getMinBuildHeight(), z0, x1, lv.getMaxBuildHeight() - 1, z1))) return false;
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        for (int x = x0; x <= x1; x += 2) {
            for (int z = z0; z <= z1; z += 2) {
                Claim c = pd.claimAt(x, z);
                if (c != null && c.owner != null) return false;
            }
        }
        return true;
    }

    /**
     * Builds a complete multi-story furnished ATC Control Tower centered at {@code base} (y = ground slab level).
     * Returns null without modifying any block if the footprint touches a player claim or off-limits zone.
     */
    public static Built build(ServerLevel lv, BlockPos base, Direction facing, String nation, String facilityName, boolean compact) {
        if (facing == null || facing.getAxis().isVertical()) facing = Direction.SOUTH;
        int cabHalf = compact ? 3 : 4;
        if (!canPlace(lv, base, cabHalf + 1, cabHalf + 1)) return null;

        int cx = base.getX(), by = base.getY(), cz = base.getZ();
        int baseHalf = compact ? 2 : 3;
        int shaftHalf = 1;
        int shaftTop = compact ? 13 : 19;
        int cabY = shaftTop + 1;
        int cabH = 4;
        int roofY = cabY + cabH;

        BlockState wall = isEastern(nation) ? Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState() : Blocks.WHITE_CONCRETE.defaultBlockState();
        BlockState trim = isEastern(nation) ? Blocks.GREEN_TERRACOTTA.defaultBlockState() : Blocks.GRAY_CONCRETE.defaultBlockState();
        BlockState floor = Blocks.POLISHED_ANDESITE.defaultBlockState();
        BlockState dark = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        BlockState glass = Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
        BlockState tinted = Blocks.TINTED_GLASS.defaultBlockState();
        BlockState lamp = Blocks.SEA_LANTERN.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();

        // 1) Ground lobby foundation & 2-story equipment base (y = 0..4)
        for (int dx = -baseHalf; dx <= baseHalf; dx++) {
            for (int dz = -baseHalf; dz <= baseHalf; dz++) {
                // Solid foundation down 2 blocks if uneven
                for (int dy = -2; dy <= 0; dy++) {
                    BlockPos p = new BlockPos(cx + dx, by + dy, cz + dz);
                    if (dy == 0 || lv.getBlockState(p).isAir() || !lv.getBlockState(p).blocksMotion()) {
                        set(lv, p, dy == 0 ? floor : trim);
                    }
                }
                for (int dy = 1; dy <= 4; dy++) {
                    boolean edge = Math.abs(dx) == baseHalf || Math.abs(dz) == baseHalf;
                    boolean corner = Math.abs(dx) == baseHalf && Math.abs(dz) == baseHalf;
                    BlockPos p = new BlockPos(cx + dx, by + dy, cz + dz);
                    if (!edge) {
                        set(lv, p, dy == 4 ? trim : air);
                    } else if (corner) {
                        set(lv, p, trim);
                    } else if (dy == 2 || dy == 3) {
                        set(lv, p, glass);
                    } else {
                        set(lv, p, dy == 4 ? trim : wall);
                    }
                }
            }
        }
        // Lobby doorway facing outward
        BlockPos doorPos = new BlockPos(cx + facing.getStepX() * baseHalf, by + 1, cz + facing.getStepZ() * baseHalf);
        set(lv, doorPos, Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, facing.getOpposite()).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(lv, doorPos.above(), Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, facing.getOpposite()).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        // Lobby interior comms rack, desk, and lighting
        set(lv, new BlockPos(cx, by + 3, cz), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        Direction side = facing.getClockWise();
        set(lv, new BlockPos(cx + side.getStepX(), by + 1, cz + side.getStepZ()), Blocks.LECTERN.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing));
        set(lv, new BlockPos(cx - side.getStepX(), by + 1, cz - side.getStepZ()), AirDefBlocks.CABINET.get().defaultBlockState().setValue(AirBigBlock.FACING, facing));
        // Exterior ATC Tower sign
        BlockPos signPos = doorPos.above(2).relative(facing);
        placeSign(lv, signPos, facing, "ATC TOWER", clip(facilityName == null || facilityName.isEmpty() ? "AIRFIELD" : facilityName, 15), "FREQ 118.1 MHz", "CLEARANCE REQ");

        // 2) Vertical tower shaft with stairwell/ladder column (y = 5..shaftTop)
        Direction ladderFace = facing.getOpposite();
        BlockPos ladderWallOff = new BlockPos(ladderFace.getStepX(), 0, ladderFace.getStepZ());
        for (int dy = 5; dy <= shaftTop; dy++) {
            for (int dx = -shaftHalf; dx <= shaftHalf; dx++) {
                for (int dz = -shaftHalf; dz <= shaftHalf; dz++) {
                    BlockPos p = new BlockPos(cx + dx, by + dy, cz + dz);
                    boolean edge = Math.abs(dx) == shaftHalf || Math.abs(dz) == shaftHalf;
                    boolean corner = Math.abs(dx) == shaftHalf && Math.abs(dz) == shaftHalf;
                    if (!edge) {
                        set(lv, p, air);
                    } else if (corner) {
                        set(lv, p, trim);
                    } else if (dy % 4 == 2 && (dx == 0 || dz == 0) && (dx != ladderWallOff.getX() || dz != ladderWallOff.getZ())) {
                        set(lv, p, glass);
                    } else {
                        set(lv, p, wall);
                    }
                }
            }
            if (dy % 5 == 0) {
                set(lv, new BlockPos(cx - ladderWallOff.getX(), by + dy, cz - ladderWallOff.getZ()), lamp);
            }
        }
        // Continuous ladder shaft from lobby (y = 1) straight up through the cab floor (y = cabY)
        BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, facing);
        for (int dy = 1; dy <= cabY; dy++) {
            BlockPos lp = new BlockPos(cx, by + dy, cz);
            set(lv, lp, ladder);
            // Ensure solid backing block behind ladder inside shaft
            BlockPos back = lp.relative(ladderFace);
            if (dy >= 1 && dy <= shaftTop) set(lv, back, trim);
        }

        // 3) Panoramic glass control cab (y = cabY .. roofY - 1)
        for (int dx = -cabHalf; dx <= cabHalf; dx++) {
            for (int dz = -cabHalf; dz <= cabHalf; dz++) {
                set(lv, new BlockPos(cx + dx, by + cabY, cz + dz), dark);
                // Cantilevered exterior catwalk trim at cab floor - 1
                if (Math.abs(dx) == cabHalf || Math.abs(dz) == cabHalf) {
                    set(lv, new BlockPos(cx + dx, by + cabY - 1, cz + dz), trim);
                }
                for (int dy = 1; dy < cabH; dy++) {
                    BlockPos p = new BlockPos(cx + dx, by + cabY + dy, cz + dz);
                    boolean edge = Math.abs(dx) == cabHalf || Math.abs(dz) == cabHalf;
                    boolean corner = Math.abs(dx) == cabHalf && Math.abs(dz) == cabHalf;
                    if (!edge) {
                        set(lv, p, air);
                    } else if (corner) {
                        set(lv, p, trim);
                    } else if (dy == 1) {
                        set(lv, p, wall);
                    } else {
                        set(lv, p, dy == 2 ? glass : tinted);
                    }
                }
            }
        }
        // Re-open ladder hatch in cab floor
        set(lv, new BlockPos(cx, by + cabY, cz), ladder);

        // 4) Illuminated ATC radar & flight-strip consoles inside cab
        int consoleY = by + cabY + 1;
        BlockPos frontDesk = new BlockPos(cx + facing.getStepX() * (cabHalf - 1), consoleY, cz + facing.getStepZ() * (cabHalf - 1));
        for (int i = -1; i <= 1; i++) {
            BlockPos dp = frontDesk.offset(side.getStepX() * i, 0, side.getStepZ() * i);
            set(lv, dp, Blocks.SMOOTH_QUARTZ.defaultBlockState());
            set(lv, dp.above(), i == 0
                    ? Blocks.COMPARATOR.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing.getOpposite())
                    : Blocks.LECTERN.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing.getOpposite()));
        }
        // Side radar scope cabinets & illuminated floor strips
        BlockPos leftCab = new BlockPos(cx + side.getStepX() * (cabHalf - 1), consoleY, cz + side.getStepZ() * (cabHalf - 1));
        BlockPos rightCab = new BlockPos(cx - side.getStepX() * (cabHalf - 1), consoleY, cz - side.getStepZ() * (cabHalf - 1));
        set(lv, leftCab, AirDefBlocks.CABINET.get().defaultBlockState().setValue(AirBigBlock.FACING, side.getOpposite()));
        set(lv, rightCab, AirDefBlocks.CABINET.get().defaultBlockState().setValue(AirBigBlock.FACING, side));
        // Controller chair facing primary radar console
        BlockPos chairPos = new BlockPos(cx + facing.getStepX() * Math.max(1, cabHalf - 2), consoleY, cz + facing.getStepZ() * Math.max(1, cabHalf - 2));
        set(lv, chairPos, AirDefBlocks.CHAIR.get().defaultBlockState().setValue(AirBigBlock.FACING, facing));
        // Illuminated console backlight lanterns in cab corners
        for (int sx : new int[]{-(cabHalf - 1), cabHalf - 1}) {
            for (int sz : new int[]{-(cabHalf - 1), cabHalf - 1}) {
                set(lv, new BlockPos(cx + sx, by + cabY, cz + sz), lamp);
            }
        }
        // Frequency & operations board inside cab
        BlockPos cabSign = new BlockPos(cx - facing.getStepX() * (cabHalf - 1), consoleY + 1, cz - facing.getStepZ() * (cabHalf - 1));
        placeSign(lv, cabSign, facing, "ATC RADAR OPS", "TWR 118.1 MHz", "GND 121.9 MHz", "GUARD 121.5");

        // 5) Cab roof, rotating Mil.RADAR beacon, obstruction beacons, and VHF/UHF antennas
        for (int dx = -cabHalf - 1; dx <= cabHalf + 1; dx++) {
            for (int dz = -cabHalf - 1; dz <= cabHalf + 1; dz++) {
                boolean rim = Math.abs(dx) == cabHalf + 1 || Math.abs(dz) == cabHalf + 1;
                set(lv, new BlockPos(cx + dx, by + roofY, cz + dz), rim ? trim : floor);
            }
        }
        // Interior cab ceiling lights
        for (int dx : new int[]{-1, 1}) {
            for (int dz : new int[]{-1, 1}) {
                set(lv, new BlockPos(cx + dx, by + roofY - 1, cz + dz), lamp);
            }
        }
        // Central rotating radar beacon pedestal + Mil.RADAR rotating dish block entity
        set(lv, new BlockPos(cx, by + roofY + 1, cz), trim);
        BlockPos radarPos = new BlockPos(cx, by + roofY + 2, cz);
        set(lv, radarPos, Mil.RADAR.get().defaultBlockState());
        // Corner red/white aviation obstruction beacons & whip antennas
        for (int sx : new int[]{-cabHalf, cabHalf}) {
            for (int sz : new int[]{-cabHalf, cabHalf}) {
                set(lv, new BlockPos(cx + sx, by + roofY + 1, cz + sz), Blocks.OCHRE_FROGLIGHT.defaultBlockState());
                set(lv, new BlockPos(cx + sx, by + roofY + 2, cz + sz), Blocks.IRON_BARS.defaultBlockState());
                set(lv, new BlockPos(cx + sx, by + roofY + 3, cz + sz), Blocks.IRON_BARS.defaultBlockState());
                set(lv, new BlockPos(cx + sx, by + roofY + 4, cz + sz), Blocks.LIGHTNING_ROD.defaultBlockState());
            }
        }

        // 6) Spawn ATC Controller NPC wearing comms headset inside the control cab
        BlockPos npcPos = new BlockPos(cx + side.getStepX(), consoleY, cz + side.getStepZ());
        Entity controller = spawnController(lv, npcPos, facing, nation, facilityName);
        return new Built(base.immutable(), new BlockPos(cx, consoleY, cz), radarPos, controller == null ? null : controller.getUUID());
    }

    /**
     * Non-destructively staffs an existing landmark ATC tower (e.g. hand-built international airport tower)
     * with an ATC Controller NPC wearing a comms headset and ensures a rooftop radar beacon exists if safe.
     */
    public static Entity furnishExistingTower(ServerLevel lv, BlockPos npcPos, Direction facing, String nation, String facilityName) {
        if (!canPlace(lv, npcPos, 2, 2)) return null;
        return spawnController(lv, npcPos, facing, nation, facilityName);
    }

    /** Spawns an ATC Controller NPC wearing the navy_radar uniform and a named Tactical Comms Headset. */
    public static Entity spawnController(ServerLevel lv, BlockPos pos, Direction facing, String nation, String facilityName) {
        if (facing == null || facing.getAxis().isVertical()) facing = Direction.SOUTH;
        // Avoid duplicating an existing ATC controller at the same tower
        List<Entity> existing = lv.getEntities((Entity) null, new AABB(pos).inflate(4.0), e -> e.isAlive() && e.getTags().contains(CONTROLLER_TAG));
        if (!existing.isEmpty()) return existing.get(0);

        Entity e = null;
        try {
            e = Hooks.spawnNpc.spawn(lv, pos, "port_authority", "atc_controller");
        } catch (Exception ex) {
            IndComplex.LOG.warn("[atc] Hooks.spawnNpc failed: {}", ex.toString());
        }
        if (e == null) {
            try {
                var npc = net.indcomplex.world.World.NPC.get().create(lv);
                if (npc != null) {
                    npc.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, facing.toYRot(), 0f);
                    lv.addFreshEntity(npc);
                    e = npc;
                }
            } catch (Exception ex) {
                IndComplex.LOG.warn("[atc] fallback NPC spawn failed: {}", ex.toString());
            }
        }
        if (e == null) return null;

        float yaw = facing.toYRot();
        e.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0f);
        e.setYHeadRot(yaw);
        e.setYBodyRot(yaw);
        e.addTag(CONTROLLER_TAG);
        if (nation != null && !nation.isEmpty()) e.addTag("indc_atc_nation:" + nation);
        e.setCustomName(Component.literal("ATC Controller"));
        if (e instanceof Mob mob) {
            mob.setNoAi(true);
            mob.setPersistenceRequired();
        }
        // Dress in radar/comms uniform + equip comms headset helmet
        People.look(e, nation, "navy_radar");
        if (e instanceof LivingEntity le) {
            ItemStack headset = createCommsHeadset();
            if (!headset.isEmpty()) le.setItemSlot(EquipmentSlot.HEAD, headset);
        }
        return e;
    }

    /** Creates the ATC Controller's black tactical comms headset helmet stack. */
    public static ItemStack createCommsHeadset() {
        var tierMap = Armor.SETS.get(ArmorTier.TACTICAL);
        if (tierMap == null) return ItemStack.EMPTY;
        var helmet = tierMap.get(ArmorItem.Type.HELMET);
        if (helmet == null) return ItemStack.EMPTY;
        ItemStack st = new ItemStack(helmet.get());
        Armor.setCamo(st, "black");
        st.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(HEADSET_NAME));
        return st;
    }

    private static boolean isEastern(String nation) {
        return nation != null && net.indcomplex.factions.FactionDoctrine.isEastern(nation);
    }

    private static void set(ServerLevel lv, BlockPos pos, BlockState state) {
        if (lv.isInWorldBounds(pos)) lv.setBlock(pos, state, 2);
    }

    private static void placeSign(ServerLevel lv, BlockPos pos, Direction facing, String... lines) {
        if (!lv.isInWorldBounds(pos)) return;
        lv.setBlock(pos, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, facing), 2);
        if (lv.getBlockEntity(pos) instanceof SignBlockEntity sb) {
            Component[] m = new Component[4];
            for (int i = 0; i < 4; i++) m[i] = Component.literal(i < lines.length ? clip(lines[i], 15) : "");
            sb.setText(new SignText(m, m, DyeColor.WHITE, false), true);
            sb.setWaxed(true);
            sb.setChanged();
        }
    }

    private static String clip(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n);
    }
}
