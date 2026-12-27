/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.strategic;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.FactionDoctrine;
import net.indcomplex.factions.Nation;
import net.indcomplex.news.News;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Diplomatic fallout, global news alerts, and ultra-rare nuclear retaliation escalation.
 * AI nations NEVER launch nuclear weapons unprovoked (0% chance in normal wars).
 * ONLY after a player launches a nuclear weapon first does a nuclear-armed rival have a rare 25%
 * chance (max 1 retaliatory strike per 2 real hours, with a 3-minute DEFCON 1 warning) to retaliate.
 */
public final class StrategicDiplomacy {
    private StrategicDiplomacy() {}

    /** Nuclear-capable major powers in the world. */
    private static final Set<String> NUCLEAR_POWERS = Set.of("valemont", "ostrand", "ironhaven", "verdant", "kaldera");
    private static final double RETALIATION_CHANCE = 0.25;
    private static final long RETALIATION_WARNING_TICKS = 3_600L; // 3 real minutes

    /** Standard wartime diplomatic consequences for a heavy conventional MIRV impact. */
    public static void onConventionalImpact(ServerLevel sl, BlockPos impactPos, UUID launcherUuid, String launcherName) {
        String nationId = resolveNationAt(sl, impactPos);
        if (nationId == null || nationId.isEmpty()) return;

        Nation nat = Nation.get(nationId);
        if (nat == null) return;

        MinecraftServer server = sl.getServer();
        ServerPlayer sp = launcherUuid == null ? null : server.getPlayerList().getPlayer(launcherUuid);
        if (sp != null) {
            Hooks.standing.add(sp, nationId, -25, "SLBM conventional strike");
            FactionDoctrine.Bloc targetBloc = FactionDoctrine.of(nationId);
            for (Nation other : Nation.list()) {
                if (other.id().equals(nationId)) continue;
                if (FactionDoctrine.of(other.id()) == targetBloc && targetBloc != FactionDoctrine.Bloc.MIDDLE) {
                    Hooks.standing.add(sp, other.id(), -8, "Struck bloc ally " + nat.name());
                }
            }
        }

        News.post(sl, "war",
                "Ballistic missile strike hits " + nat.name() + " territory",
                "A conventional SLBM reentry vehicle launched by " + safeName(launcherName)
                        + " detonated near (" + impactPos.getX() + ", " + impactPos.getZ() + "). Regional forces are on high alert.",
                impactPos, nationId, safeName(launcherName), true,
                "slbm_conv:" + nationId + ":" + (sl.getGameTime() / 200L), 0L);
    }

    /**
     * Apocalyptic diplomatic & global-alert consequences for a strategic nuclear strike.
     * Drops standing heavily worldwide and rolls the ultra-rare nuclear retaliation check.
     */
    public static void onNuclearImpact(ServerLevel sl, BlockPos impactPos, UUID launcherUuid, String launcherName) {
        MinecraftServer server = sl.getServer();
        ServerLevel ow = server.overworld();
        long now = ow.getGameTime();
        String nationId = resolveNationAt(sl, impactPos);
        Nation struck = nationId == null ? null : Nation.get(nationId);
        String struckLabel = struck != null ? struck.name() : "open territory";

        ServerPlayer sp = launcherUuid == null ? null : server.getPlayerList().getPlayer(launcherUuid);
        if (sp != null) {
            for (Nation n : Nation.list()) {
                boolean direct = n.id().equals(nationId);
                Hooks.standing.add(sp, n.id(), direct ? -85 : -60,
                        direct ? "Strategic nuclear strike on " + n.name() : "Global nuclear taboo violated");
            }
        } else if (launcherUuid != null) {
            FactionData fd = FactionData.get(ow);
            for (Nation n : Nation.list()) {
                boolean direct = n.id().equals(nationId);
                fd.addStanding(launcherUuid, n.id(), direct ? -85 : -60);
            }
        }

        // Global Emergency Broadcast + Breaking News
        String who = safeName(launcherName);
        Component alert = Component.literal("[EMERGENCY BROADCAST] NUCLEAR DETONATION CONFIRMED in " + struckLabel
                + " at (" + impactPos.getX() + ", " + impactPos.getZ() + ")! Launched by " + who
                + ". Global diplomatic relations shattered! (Area auto-rebuilds in 1 real hour.)")
                .withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD);

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.sendSystemMessage(alert);
            p.connection.send(new ClientboundSetTitleTextPacket(
                    Component.literal("NUCLEAR DETONATION").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD)));
            p.connection.send(new ClientboundSetSubtitleTextPacket(
                    Component.literal(struckLabel + " (" + impactPos.getX() + ", " + impactPos.getZ() + ")").withStyle(ChatFormatting.RED)));
            p.playNotifySound(SoundEvents.WITHER_SPAWN, SoundSource.MASTER, 0.7f, 0.6f);
        }

        News.post(sl, "war",
                "NUCLEAR STRIKE: " + who + " detonates thermonuclear weapon in " + struckLabel,
                "A strategic thermonuclear warhead struck (" + impactPos.getX() + ", " + impactPos.getZ() + "). "
                        + "Nations worldwide have condemned the attack (-85 target standing, -60 global standing). "
                        + "Automated reconstruction crews will restore the blast zone in 1 real-time hour.",
                impactPos, nationId == null ? "" : nationId, who, true,
                "slbm_nuke:" + (now / 120L), 0L);

        // Escalation state + ultra-rare retaliation roll (ONLY triggered by player nuclear first-use)
        NukeRebuildData data = NukeRebuildData.get(ow);
        data.nuclearTabooBroken = true;
        data.setDirty();

        maybeScheduleRetaliation(ow, data, struck, launcherUuid, who);
    }

    private static void maybeScheduleRetaliation(ServerLevel ow, NukeRebuildData data, Nation struck, UUID launcherUuid, String launcherName) {
        long now = ow.getGameTime();
        if (data.pendingRetaliation != null) return;
        if (now - data.lastRetaliationTick < NukeRebuildData.RETALIATION_COOLDOWN_TICKS) return;

        // Pick a nuclear-armed rival nation capable of responding
        String retaliatorId = null;
        if (struck != null && NUCLEAR_POWERS.contains(struck.id())) {
            retaliatorId = struck.id();
        } else {
            List<String> pool = new ArrayList<>();
            for (String np : NUCLEAR_POWERS) {
                if (Nation.get(np) != null) pool.add(np);
            }
            if (!pool.isEmpty()) {
                retaliatorId = pool.get(new Random(now ^ 0x5EEDL).nextInt(pool.size()));
            }
        }
        if (retaliatorId == null) return;
        Nation retNat = Nation.get(retaliatorId);
        if (retNat == null) return;

        // Rare 25% retaliation roll
        if (ow.random.nextDouble() >= RETALIATION_CHANCE) return;

        int[] targetXZ = chooseRetaliationTarget(ow, launcherUuid);
        NukeRebuildData.PendingRetaliation pr = new NukeRebuildData.PendingRetaliation();
        pr.nation = retNat.id();
        pr.nationName = retNat.name();
        pr.targetPlayerUuid = launcherUuid;
        pr.targetPlayerName = launcherName;
        pr.targetX = targetXZ[0];
        pr.targetZ = targetXZ[1];
        pr.launchAtTick = now + RETALIATION_WARNING_TICKS;
        data.pendingRetaliation = pr;
        data.lastRetaliationTick = now;
        data.setDirty();

        Component warn = Component.literal("[DEFCON 1 — EARLY WARNING] " + retNat.name().toUpperCase()
                + " HAS AUTHORIZED A RETALIATORY NUCLEAR LAUNCH! Inbound warhead targeting ("
                + pr.targetX + ", " + pr.targetZ + ") in 3 MINUTES! Evacuate the impact zone! (Auto-rebuilds in 1 hour.)")
                .withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
        for (ServerPlayer p : ow.getServer().getPlayerList().getPlayers()) {
            p.sendSystemMessage(warn);
            p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.MASTER, 1.0f, 0.7f);
        }
        News.post(ow, "war",
                "DEFCON 1: " + retNat.name() + " launches retaliatory nuclear strike",
                "Strategic early-warning radars detected a ballistic launch from " + retNat.name()
                        + " following the nuclear first strike by " + launcherName + ". Impact projected near ("
                        + pr.targetX + ", " + pr.targetZ + ") in 3 minutes.",
                new BlockPos(pr.targetX, 70, pr.targetZ), retNat.id(), launcherName, true, null, 0L);
    }

    /** Picks a non-essential / outer military coordinate (never inside protected spawn town). */
    private static int[] chooseRetaliationTarget(ServerLevel ow, UUID launcherUuid) {
        BlockPos town = Hooks.townCenter.get(ow);
        // Prefer an owned claim outer edge (not spawn town) if the player has one
        if (launcherUuid != null) {
            try {
                List<Claim> claims = PropertyData.get(ow).ownedBy(launcherUuid);
                for (Claim c : claims) {
                    int cx = (c.x0 + c.x1) / 2;
                    int cz = (c.z0 + c.z1) / 2;
                    BlockPos test = new BlockPos(cx, 70, cz);
                    if (!Hooks.protectedArea.is(ow, test)) {
                        return new int[]{cx, cz};
                    }
                }
            } catch (Exception ignored) {}
        }
        // Fallback: safe non-essential coordinate 220 blocks offset from launcher or town
        ServerPlayer sp = launcherUuid == null ? null : ow.getServer().getPlayerList().getPlayer(launcherUuid);
        double baseX = sp != null ? sp.getX() : (town != null ? town.getX() : 0);
        double baseZ = sp != null ? sp.getZ() : (town != null ? town.getZ() : 0);
        for (int attempt = 0; attempt < 12; attempt++) {
            double ang = ow.random.nextDouble() * Math.PI * 2.0;
            int tx = (int) Math.round(baseX + Math.cos(ang) * (200 + attempt * 25));
            int tz = (int) Math.round(baseZ + Math.sin(ang) * (200 + attempt * 25));
            if (!Hooks.protectedArea.is(ow, new BlockPos(tx, 70, tz))) {
                return new int[]{tx, tz};
            }
        }
        return new int[]{(int) baseX + 260, (int) baseZ + 260};
    }

    /** ServerTickEvent.Post handler: counts down and launches any pending rare nuclear retaliation. */
    public static void tick(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        NukeRebuildData data = NukeRebuildData.get(ow);
        NukeRebuildData.PendingRetaliation pr = data.pendingRetaliation;
        if (pr == null) return;

        long now = ow.getGameTime();
        long rem = pr.launchAtTick - now;

        if (!pr.warnedOneMin && rem <= 1_200L && rem > 200L) {
            pr.warnedOneMin = true;
            data.setDirty();
            Component msg = Component.literal("[DEFCON 1] 60 SECONDS TO IMPACT: Retaliatory nuclear warhead from "
                    + pr.nationName + " inbound to (" + pr.targetX + ", " + pr.targetZ + ")!")
                    .withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) p.sendSystemMessage(msg);
        } else if (!pr.warnedTenSec && rem <= 200L && rem > 0L) {
            pr.warnedTenSec = true;
            data.setDirty();
            Component msg = Component.literal("[DEFCON 1] 10 SECONDS TO NUCLEAR IMPACT at (" + pr.targetX + ", " + pr.targetZ + ")!")
                    .withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) p.sendSystemMessage(msg);
        }

        if (rem <= 0L) {
            data.pendingRetaliation = null;
            data.setDirty();

            ChunkGate.loadBriefly(ow, new BlockPos(pr.targetX, 80, pr.targetZ));
            int groundY = ChunkGate.height(ow, Heightmap.Types.WORLD_SURFACE_WG, pr.targetX, pr.targetZ);
            MirvEntity mirv = StrategicModule.MIRV.get().create(ow);
            if (mirv != null) {
                mirv.configureRetaliation(pr.targetX + 0.5, groundY, pr.targetZ + 0.5, pr.nationName);
                ow.addFreshEntity(mirv);
            }
        }
    }

    public static String resolveNationAt(ServerLevel sl, BlockPos pos) {
        try {
            String n = Hooks.nationAt.at(sl, pos);
            if (n != null && !n.isEmpty()) return n;
        } catch (Exception ignored) {}
        // Fallback: check nearest nation capital within 500 blocks
        try {
            FactionData fd = FactionData.get(sl.getServer().overworld());
            String best = null;
            double bestDist = 500.0 * 500.0;
            for (FactionData.Site s : fd.sites) {
                double dx = pos.getX() - s.x(), dz = pos.getZ() - s.z();
                double d2 = dx * dx + dz * dz;
                if (d2 < bestDist) {
                    bestDist = d2;
                    best = s.nation();
                }
            }
            return best;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String safeName(String s) {
        return s == null || s.isBlank() ? "Unknown Commander" : s;
    }
}
