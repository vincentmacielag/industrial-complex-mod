/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.war;

import net.indcomplex.airdef.AirBigBlock;
import net.indcomplex.airdef.AirFillerBlock;
import net.indcomplex.business.Business;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.factions.ShoreBattery;
import net.indcomplex.factions.ShoreBatteryPart;
import net.indcomplex.machine.MachinePartBlock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.sentry.GunPart;
import net.indcomplex.sentry.SentryBlock;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 043 milbases: tracked combat damage to base buildings, machines and chests, paired with cheap one-button repair.
 * - Never destroys or drops block entities, machines, chests, air defense units, turrets, rails, beds, pipes, or natural terrain.
 * - Removes structural building blocks with zero item drops (no duplication) and records them at WarConfig.baseRepairPercent() (default 15%).
 * - Caps damage per strike (40 blocks / $5,000) and per owner per game day (150 blocks / $10,000).
 * - Knocks out nearby machines (up to 3) and buries nearby chests ($50 each, contents untouched, auto-repairs in 60 min).
 */
public final class BaseDamage {
    private BaseDamage() {}

    public static final int MAX_BLOCKS_PER_STRIKE = 40;
    public static final int MAX_BLOCKS_PER_DAY = 150;
    public static final int MAX_MACHINES_PER_STRIKE = 3;
    public static final long CHEST_REPAIR_COST = 50L;
    public static final long MACHINE_REPAIR_CAP = 500L;

    /** "owner|day" -> {blocksBroken, dollarsBilled} */
    private static final Map<String, long[]> DAILY = new HashMap<>();

    static void init() {
        NeoForge.EVENT_BUS.addListener(BaseDamage::onRightClick);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> DAILY.clear());
    }

    /** Prevent opening a chest while it is buried in rubble (items are preserved untouched). */
    private static void onRightClick(PlayerInteractEvent.RightClickBlock e) {
        if (e.isCanceled() || e.getLevel().isClientSide() || !(e.getLevel() instanceof ServerLevel lv) || lv != lv.getServer().overworld()) return;
        if (!Threat.lane()) return;
        BlockPos canon = canonicalContainer(lv, e.getPos());
        ThreatData.P owner = ThreatData.get(lv.getServer()).damagedAt(canon.asLong());
        if (owner == null) return;
        ThreatData.Damage dmg = owner.damaged.get(canon.asLong());
        if (dmg == null || !dmg.chest) return;
        e.setCanceled(true);
        e.getEntity().displayClientMessage(Component.literal("Buried in rubble. Repair for " + Money.fmt(dmg.price) + " in Base or War Room (or wait 60 min).").withStyle(ChatFormatting.YELLOW), true);
    }

    /** Canonical position for double chests so a double chest is only tracked and charged once. */
    public static BlockPos canonicalContainer(ServerLevel lv, BlockPos pos) {
        BlockState st = lv.getBlockState(pos);
        if (st.getBlock() instanceof ChestBlock && st.hasProperty(ChestBlock.TYPE)) {
            ChestType type = st.getValue(ChestBlock.TYPE);
            if (type != ChestType.SINGLE) {
                BlockPos other = pos.relative(ChestBlock.getConnectedDirection(st));
                if (other.compareTo(pos) < 0) return other;
            }
        }
        return pos;
    }

    /** Natural terrain & protected infrastructure that combat base damage NEVER removes. */
    public static boolean isBreakableBuildingBlock(ServerLevel lv, BlockPos pos, BlockState st) {
        if (st.isAir() || st.canBeReplaced() || !st.getFluidState().isEmpty()) return false;
        if (st.getDestroySpeed(lv, pos) < 0) return false;   // bedrock / unbreakable
        if (st.hasBlockEntity()) return false;
        Block b = st.getBlock();
        if (b instanceof MachinePartBlock || b instanceof AirBigBlock || b instanceof AirFillerBlock
                || b instanceof GunPart || b instanceof ShoreBattery || b instanceof ShoreBatteryPart
                || b instanceof net.indcomplex.naval.CoastalAsmBlock || b instanceof net.indcomplex.naval.HeavyNavalRadarBlock || b instanceof net.indcomplex.naval.CoastalDefPart
                || b instanceof SentryBlock || b instanceof BedBlock || b instanceof BaseRailBlock) return false;
        if (st.is(BlockTags.DIRT) || st.is(BlockTags.SAND) || st.is(BlockTags.LOGS) || st.is(BlockTags.LEAVES)
                || st.is(BlockTags.BASE_STONE_OVERWORLD) || st.is(BlockTags.ICE) || st.is(BlockTags.SNOW)) return false;
        if (b == Blocks.GRAVEL || b == Blocks.CLAY || b == Blocks.MUD || b == Blocks.GRASS_BLOCK || b == Blocks.PODZOL || b == Blocks.MYCELIUM) return false;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
        String path = id.getPath();
        if (path.contains("pipe") || path.contains("cable") || path.contains("wire") || path.contains("conduit")
                || path.contains("shore_battery") || path.contains("coastal_asm") || path.contains("heavy_naval_radar")
                || path.contains("sam_") || path.contains("radar_") || path.contains("airdef")) return false;
        return true;
    }

    private static boolean isHanging(BlockState st) {
        Block b = st.getBlock();
        return b instanceof DoorBlock || st.is(BlockTags.CLIMBABLE) || st.is(BlockTags.BUTTONS)
                || st.is(BlockTags.DOORS) || st.is(BlockTags.WOOL_CARPETS) || st.is(BlockTags.WALL_SIGNS)
                || b == Blocks.TORCH || b == Blocks.WALL_TORCH || b == Blocks.LANTERN || b == Blocks.SOUL_LANTERN;
    }

    public record Result(int blocksBroken, int machinesHit, int chestsBuried, long repairCost) {}

    /**
     * Apply capped, tracked, zero-drop combat damage centered at {@code center} on an owned claim.
     * Friendly attackers (owner/claim member/same company) cause zero damage.
     */
    public static Result strike(ServerLevel lv, BlockPos center, String source, @Nullable UUID attacker, float radius) {
        if (lv.dimension() != Level.OVERWORLD || !WarConfig.baseDamage() || !Repair.on()) return new Result(0, 0, 0, 0);
        Claim claim = PropertyData.get(lv).claimAt(center.getX(), center.getZ());
        if (claim == null || claim.owner == null) return new Result(0, 0, 0, 0);
        if (attacker != null && (claim.isMember(attacker) || Business.sameBiz(claim.owner, attacker))) {
            return new Result(0, 0, 0, 0);
        }

        long day = lv.getGameTime() / Director.DAY;
        String capKey = claim.owner + "|" + day;
        long[] used = DAILY.computeIfAbsent(capKey, k -> new long[2]);
        long remBlocksDay = Math.max(0, MAX_BLOCKS_PER_DAY - used[0]);
        long remDollarsDay = Math.max(0, WarConfig.baseDailyCap() - used[1]);
        long strikeCap = Math.min(WarConfig.baseStrikeCap(), remDollarsDay);
        int blockLimit = (int) Math.min(MAX_BLOCKS_PER_STRIKE, remBlocksDay);

        int r = Math.max(2, Math.min(6, Math.round(radius)));
        double r2 = r * r + 0.5;

        // 1. Collect eligible building blocks within sphere inside the claim
        List<BlockPos> hanging = new ArrayList<>();
        List<BlockPos> structural = new ArrayList<>();
        for (int dy = -r; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) continue;
                    BlockPos p = center.offset(dx, dy, dz);
                    if (!claim.contains(p.getX(), p.getZ()) || !lv.isInWorldBounds(p)) continue;
                    BlockState st = lv.getBlockState(p);
                    if (!isBreakableBuildingBlock(lv, p, st)) continue;
                    if (isHanging(st)) hanging.add(p.immutable());
                    else structural.add(p.immutable());
                }
            }
        }
        Comparator<BlockPos> nearest = Comparator.comparingDouble(p -> p.distSqr(center));
        hanging.sort(nearest);
        structural.sort(nearest);

        List<WarData.Entry> ledger = new ArrayList<>();
        List<BlockPos> toBreak = new ArrayList<>();
        for (BlockPos p : hanging) { if (toBreak.size() >= blockLimit) break; toBreak.add(p); }
        for (BlockPos p : structural) { if (toBreak.size() >= blockLimit) break; toBreak.add(p); }

        for (BlockPos p : toBreak) {
            BlockState st = lv.getBlockState(p);
            if (!isBreakableBuildingBlock(lv, p, st)) continue;
            ledger.add(new WarData.Entry(p.asLong(), NbtUtils.writeBlockState(st)));
            // UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE -> zero drops, no item duplication, no neighbor cascade drops
            lv.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        long blockCost = 0;
        if (!ledger.isEmpty()) {
            List<DamageData.Item> added = Repair.addCheap(lv.getServer(), claim.owner, ledger, source, day, strikeCap, WarConfig.baseRepairPercent());
            blockCost = Repair.cost(lv.getServer(), added);
            used[0] += added.size();
            used[1] += blockCost;
        }

        // 2. Knock out up to 3 nearby machines & bury nearby chests (contents preserved, never dropped)
        int machinesHit = 0, chestsBuried = 0;
        long extraCost = 0;
        ThreatData td = ThreatData.get(lv.getServer());
        ThreatData.P tp = td.of(claim.owner);
        Set<Long> seenContainers = new HashSet<>();
        int er = r + 2;
        for (int dy = -er; dy <= er; dy++) {
            for (int dx = -er; dx <= er; dx++) {
                for (int dz = -er; dz <= er; dz++) {
                    BlockPos p = center.offset(dx, dy, dz);
                    if (!claim.contains(p.getX(), p.getZ()) || !lv.isLoaded(p)) continue;
                    BlockEntity be = lv.getBlockEntity(p);
                    if (be instanceof ProductionMachineBlockEntity && machinesHit < MAX_MACHINES_PER_STRIKE) {
                        if (td.damagedAt(p.asLong()) == null) {
                            long mCost = Math.min(MACHINE_REPAIR_CAP, Math.max(100L, Math.min(strikeCap - blockCost - extraCost, 250L)));
                            if (mCost < 0) mCost = 0;
                            ThreatData.Damage dmg = new ThreatData.Damage();
                            dmg.price = mCost;
                            dmg.left = Threat.SELF_REPAIR;
                            dmg.name = be.getBlockState().getBlock().getName().getString();
                            dmg.chest = false;
                            tp.damaged.put(p.asLong(), dmg);
                            machinesHit++;
                            extraCost += mCost;
                            used[1] += mCost;
                        }
                    } else if ((be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity) && be instanceof Container) {
                        BlockPos canon = canonicalContainer(lv, p);
                        if (!seenContainers.add(canon.asLong())) continue;
                        if (td.damagedAt(canon.asLong()) == null) {
                            long cCost = Math.min(CHEST_REPAIR_COST, Math.max(0L, strikeCap - blockCost - extraCost));
                            ThreatData.Damage dmg = new ThreatData.Damage();
                            dmg.price = cCost;
                            dmg.left = Threat.SELF_REPAIR;
                            dmg.name = "Buried " + lv.getBlockState(canon).getBlock().getName().getString();
                            dmg.chest = true;
                            tp.damaged.put(canon.asLong(), dmg);
                            chestsBuried++;
                            extraCost += cCost;
                            used[1] += cCost;
                        }
                    }
                }
            }
        }
        if (machinesHit > 0 || chestsBuried > 0) td.setDirty();

        long total = blockCost + extraCost;
        if (!ledger.isEmpty() || machinesHit > 0 || chestsBuried > 0) {
            ServerPlayer ownerPlayer = lv.getServer().getPlayerList().getPlayer(claim.owner);
            if (ownerPlayer != null) {
                ownerPlayer.sendSystemMessage(Component.literal("[Base Damage] " + source + " damaged "
                        + ledger.size() + " blocks"
                        + (machinesHit > 0 ? ", " + machinesHit + " machine" + (machinesHit == 1 ? "" : "s") : "")
                        + (chestsBuried > 0 ? ", " + chestsBuried + " buried storage" : "")
                        + ". Repair all for " + Money.fmt(total) + " in Base or War Room.").withStyle(ChatFormatting.GOLD));
            }
        }
        return new Result(ledger.size(), machinesHit, chestsBuried, total);
    }
}
