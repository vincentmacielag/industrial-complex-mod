/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.war;

import net.indcomplex.arms.ArmsData;
import net.indcomplex.arms.DefCo;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Prices;
import net.indcomplex.factions.Factions;
import net.indcomplex.factions.Nation;
import net.indcomplex.factions.Policy;
import net.indcomplex.factions.Soldier;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.security.SecurityGuard;
import net.indcomplex.tank.Tank;
import net.indcomplex.tank.TankEntity;
import net.indcomplex.underworld.Fac;
import net.indcomplex.underworld.Underworld;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

public final class Director {
    private Director() {}
    private static final Map<UUID, Raid> RAIDS = new HashMap<>();
    private static final String RAIDER = "indc_raider";
    static final int DAY = 24000, FULL_DROPS = 8;

    // ------------------------------------------------------------------ lookups
    static Raid raid(UUID owner) { return RAIDS.get(owner); }
    static void clear() { RAIDS.clear(); }
    static Collection<Raid> raids() { return RAIDS.values(); }
    static Raid raidNear(ServerLevel lv, Vec3 at) {
        for (Raid r : RAIDS.values()) if (r.level == lv && r.phase == Raid.WAVE && r.center != null && r.center.getCenter().distanceToSqr(at) < 160 * 160) return r;
        return null;
    }
    static UUID ownerOf(Entity e) { for (Raid r : RAIDS.values()) if (r.units.contains(e.getUUID())) return r.owner; return null; }
    static boolean knowsRaider(Entity e) { return ownerOf(e) != null || Battles.knows(e); }   // 043 war: or of a fight at sea or in the air
    static boolean defender(UUID owner, LivingEntity e) {
        if (e.getTags().contains(ALLY)) return true;
        if (e instanceof ServerPlayer m && !m.isCreative() && !m.isSpectator()) {
            Raid q = RAIDS.get(owner);
            if (q != null && q.site != null && q.site.member(m.getUUID()) && Threat.away(q.site, m.getX(), m.getZ()) <= Threat.NEAR) return true;
        }
        if (e instanceof ServerPlayer p) {
            if (p.isCreative() || p.isSpectator()) return false;
            if (p.getUUID().equals(owner)) return true;
            Raid r = RAIDS.get(owner);
            return r != null && r.center != null && Compounds.ownTerritory(p.serverLevel(), r.center, p.getUUID()) && p.distanceToSqr(r.center.getCenter()) < 96 * 96;
        }
        return e instanceof SecurityGuard g && owner.equals(g.getOwnerId());
    }
    static boolean isOffline(ServerLevel lv, BlockPos p) {
        for (WarData.P d : WarData.get(lv.getServer()).players.values()) if (d.offline.contains(p.asLong())) return true;
        return false;
    }
    static void deviceOffline(ServerLevel lv, UUID owner, BlockPos p) {
        WarData data = WarData.get(lv.getServer()); WarData.P d = data.of(owner);
        if (!d.offline.contains(p.asLong())) { d.offline.add(p.asLong()); data.setDirty(); }
    }
    static void left(Entity e) {
        Battles.left(e);   // 043 war
        if (e.getRemovalReason() == null || !e.getRemovalReason().shouldDestroy()) return;
        for (Raid r : RAIDS.values()) if (r.units.contains(e.getUUID()) && r.down.add(e.getUUID())) r.kills++;
    }

    // ------------------------------------------------------------------ damage ledger
    static void breakBlock(ServerLevel lv, UUID owner, BlockPos p) {
        BlockState st = lv.getBlockState(p);
        if (st.isAir() || !st.is(Compounds.FORTIFICATION) || st.hasBlockEntity()) return;
        net.indcomplex.property.Claim land = PropertyData.get(lv).claimAt(p.getX(), p.getZ());
        if (land != null && !land.isMember(owner)) return;
        if (!lv.getEntitiesOfClass(net.indcomplex.fortify.Emplaced.class, new net.minecraft.world.phys.AABB(p.above()).inflate(0.5), g -> g.blockPosition().below().equals(p)).isEmpty()) return;
        WarData data = WarData.get(lv.getServer()); WarData.P d = data.of(owner);
        BlockPos other = st.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                ? (st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? p.above() : p.below()) : null;
        BlockState ost = other == null ? null : lv.getBlockState(other);
        d.ledger.add(new WarData.Entry(p.asLong(), NbtUtils.writeBlockState(st)));
        if (ost != null && ost.is(st.getBlock())) { d.ledger.add(new WarData.Entry(other.asLong(), NbtUtils.writeBlockState(ost))); lv.setBlock(other, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16); }
        lv.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
        data.setDirty();
    }
    /** Put ledger entries from index 'from' back. Only into air or replaceable space, so nothing built since is overwritten. */
    static void restore(MinecraftServer s, WarData.P d, int from) {
        ServerLevel lv = s.overworld();
        var lookup = lv.holderLookup(Registries.BLOCK);
        from = Math.max(0, Math.min(from, d.ledger.size()));
        List<WarData.Entry> part = d.ledger.subList(from, d.ledger.size());
        for (int i = part.size() - 1; i >= 0; i--) {
            BlockPos p = BlockPos.of(part.get(i).pos());
            if (lv.getBlockState(p).canBeReplaced()) lv.setBlock(p, NbtUtils.readBlockState(lookup, part.get(i).state()), 2 | 16);
        }
        part.clear();
    }

    // ------------------------------------------------------------------ territory and objective
    static BlockPos objective(MinecraftServer s, UUID owner) {
        ServerLevel lv = s.overworld();
        List<Claim> land = Compounds.territory(s, owner);
        if (land.isEmpty()) return null;
        for (long l : WarData.get(s).of(owner).posts) {
            BlockPos p = BlockPos.of(l);
            if (Compounds.ownTerritory(lv, p, owner)) {
                lv.getChunk(p.getX() >> 4, p.getZ() >> 4);
                if (BuiltInRegistries.BLOCK.getKey(lv.getBlockState(p).getBlock()).getPath().equals("command_post")) return p;
            }
        }
        BlockPos center = net.indcomplex.fort.CommandPlaces.target(s, owner, q -> Compounds.ownTerritory(lv, q, owner));
        if (center != null) { lv.getChunk(center.getX() >> 4, center.getZ() >> 4); return center; }
        for (CompoundDevice d : Compounds.owned(lv, owner)) if ("ammo_dump".equals(d.kind()) && Compounds.ownTerritory(lv, d.devicePos(), owner)) return d.devicePos();
        int scanned = 0;
        for (Claim c : land) {
            if (scanned++ > 64) break;
            var chunk = lv.getChunkSource().getChunkNow(c.x0 >> 4, c.z0 >> 4);
            if (chunk != null) for (var be : chunk.getBlockEntities().entrySet()) if (BuiltInRegistries.BLOCK.getKey(be.getValue().getBlockState().getBlock()).getPath().endsWith("safe")) return be.getKey();
        }
        long x = 0, z = 0;
        for (Claim c : land) { x += (c.x0 + c.x1) / 2; z += (c.z0 + c.z1) / 2; }
        int ax = (int) (x / land.size()), az = (int) (z / land.size());
        Claim best = land.get(0); long bd = Long.MAX_VALUE;
        for (Claim c : land) { long dx = (c.x0 + c.x1) / 2 - ax, dz = (c.z0 + c.z1) / 2 - az, q = dx * dx + dz * dz; if (q < bd) { bd = q; best = c; } }
        int cx = (best.x0 + best.x1) / 2, cz = (best.z0 + best.z1) / 2;
        lv.getChunk(cx >> 4, cz >> 4);
        return new BlockPos(cx, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz), cz);
    }

    // ------------------------------------------------------------------ names and standing
    static String kindOf(String source) { return Fac.get(source) != null ? "crime" : Nation.get(source) != null ? "nation" : null; }
    static String nameOf(String source) { Fac f = Fac.get(source); if (f != null) return f.name(); Nation n = Nation.get(source); return n == null ? source : n.name(); }
    static int standing(ServerPlayer p, String source) { return Fac.get(source) != null ? Underworld.standing(p, source) : Hooks.standing.get(p, source); }
    static List<String> sources() {
        List<String> out = new ArrayList<>();
        for (Nation n : Nation.list()) out.add(n.id());
        for (String f : new String[]{"black_ledger", "sol_negro", "castellan", "iron_street", "tidewater", "dust_reckoning"}) if (Fac.get(f) != null) out.add(f);
        return out;
    }
    private static void neutral(ServerPlayer p, String source, String why) {
        int cur = standing(p, source);
        if (cur >= 0) return;
        if (Fac.get(source) != null) Underworld.addStanding(p, source, -cur, why);
        else Hooks.addStanding.add(p, source, -cur, why);
    }
    /** Aggressive nation at war with a nation this player has sold arms to. */
    static boolean armedTheirEnemy(ServerPlayer p, String nation) {
        String f = Policy.of(nation).foreign();
        if (!(f.equals("Aggressive") || f.equals("Expansionist") || f.equals("Company power"))) return false;
        ArmsData.P a = ArmsData.get(p.server).of(p.getUUID());
        Set<String> buyers = new HashSet<>();
        for (String co : a.soldTo.keySet()) { DefCo.Co c = DefCo.get(co); if (c != null) buyers.add(c.nation()); }
        for (ArmsData.Hist h : a.hist) buyers.add(h.side());
        for (String b : buyers) if (!b.equals(nation) && Nation.get(b) != null && Factions.atWar(nation, b)) return true;
        return false;
    }
    static boolean raidSource(ServerPlayer p, String source) {
        if (Campaign.on() && Campaign.country(source)) return Campaign.attacks() && Campaign.anger(p, source) != null;   // 043 war
        return Fac.get(source) != null ? standing(p, source) <= -50 : armedTheirEnemy(p, source);
    }
    static boolean canDeclare(ServerPlayer p, WarData.P d, String source) {
        long now = p.server.overworld().getGameTime();
        if (Campaign.on() && Campaign.country(source)) return false;   // 043 war: on the Country war page
        if (d.war != null || d.truce.getOrDefault(source, 0L) > now || kindOf(source) == null) return false;
        Long raided = d.lastRaid.get(source);
        return standing(p, source) <= (Fac.get(source) != null ? -50 : -40) || (raided != null && now - raided < 7L * DAY);
    }
    static long peaceCost(ServerPlayer p, String source) {
        if (Campaign.on() && Campaign.country(source)) { Camp k = Campaign.camp(p); return k == null || k.war() || !k.enemy.equals(source) ? 0 : Campaign.price(p, k); }   // 043 war
        return 5000 + 100L * Math.max(0, -standing(p, source));
    }

    // ------------------------------------------------------------------ messages
    static void say(ServerPlayer p, String msg, ChatFormatting c) { p.sendSystemMessage(Component.literal("[War] " + msg).withStyle(c)); com.mojang.logging.LogUtils.getLogger().info("[war] {}", msg); }
    static void title(ServerPlayer p, String t, String sub) {
        p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(t).withStyle(ChatFormatting.RED)));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(sub).withStyle(ChatFormatting.GOLD)));
        p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 64f, 1f);
    }
    static void history(WarData.P d, String s) { d.history.add(0, s); while (d.history.size() > 10) d.history.remove(d.history.size() - 1); }
    static String compass(BlockPos from, BlockPos to) {
        String[] n = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
        double a = Math.toDegrees(Math.atan2(to.getX() - from.getX(), -(to.getZ() - from.getZ())));
        return n[(int) Math.floor(((a + 360 + 22.5) % 360) / 45) % 8];
    }

    // ------------------------------------------------------------------ starting
    /** Returns null on success, else why not. warnSeconds < 0 = the normal warning. */
    static String start(ServerPlayer p, String source, boolean war, boolean test, int stage, int warnSeconds) {
        MinecraftServer s = p.server;
        String kind = kindOf(source);
        if (kind == null) return "Unknown source: " + source;
        if (RAIDS.containsKey(p.getUUID())) return "A raid is already running.";
        BlockPos obj = objective(s, p.getUUID());
        if (obj == null) return "You own no deed territory.";
        ServerLevel lv = s.overworld();
        Raid r = new Raid(p.getUUID(), lv, source, nameOf(source), kind, war, test);
        r.objective = obj; r.center = obj;
        r.stage = Math.max(1, Math.min(kind.equals("crime") ? 2 : 4, stage));
        WarData data = WarData.get(s); WarData.P d = data.of(p.getUUID());
        d.mark = d.ledger.size(); data.setDirty();
        int secs = warnSeconds >= 0 ? warnSeconds : war ? 300 : 180;
        r.phaseEnd = lv.getGameTime() + secs * 20L;
        RAIDS.put(p.getUUID(), r);
        title(p, war ? "WAR" : "RAID WARNING", r.name + " attacks in " + (secs >= 60 ? secs / 60 + " min" : secs + " s"));
        say(p, r.name + " is coming for your compound at " + obj.getX() + ", " + obj.getZ() + " (" + compass(p.blockPosition(), obj) + " of you). Man your defences.", ChatFormatting.RED);
        sync(p, false);
        return null;
    }

    private static final String ALLY = "indc_ally";
    /** The fight at a site, after Threat's warning ran out with the owner there. False = no fight (use the numbers). */
    static boolean startSite(ServerPlayer p, String source, Facilities.Facility f, int strength, BlockPos objective, boolean test) {
        if (RAIDS.containsKey(p.getUUID()) || kindOf(source) == null) return false;
        ServerLevel lv = p.server.overworld();
        Raid r = new Raid(p.getUUID(), lv, source, nameOf(source), kindOf(source), false, test);
        r.site = f; r.strength = strength; r.objective = objective; r.center = objective; r.stage = 1;
        WarData data = WarData.get(p.server); WarData.P d = data.of(p.getUUID());
        d.mark = d.ledger.size(); data.setDirty();
        r.phaseEnd = lv.getGameTime() + 100;
        RAIDS.put(p.getUUID(), r);
        title(p, "ATTACK", r.name + " is at your " + f.type().words);
        say(p, r.name + " is at your " + f.type().words + ". Hold them off!", ChatFormatting.RED);
        for (ServerPlayer m : Threat.team(p, f)) say(m, r.name + " is at the " + f.type().words + " you share. Hold them off!", ChatFormatting.RED);
        sync(p, false);
        return true;
    }

    /** A dry, unclaimed spot 24 to 60 blocks outside the site, or null. */
    private static BlockPos siteSpot(ServerLevel lv, Facilities.Facility f, Random rnd) {
        for (int tries = 0; tries < 12; tries++) {
            double a = rnd.nextDouble() * Math.PI * 2, cos = Math.cos(a), sin = Math.sin(a);
            double hx = (f.x1() - f.x0() + 1) / 2.0, hz = (f.z1() - f.z0() + 1) / 2.0;
            double edge = Math.min(hx / Math.max(1e-6, Math.abs(cos)), hz / Math.max(1e-6, Math.abs(sin)));
            double dist = edge + 24 + rnd.nextInt(37);
            int x = f.centreX() + (int) (cos * dist), z = f.centreZ() + (int) (sin * dist);
            if (Threat.away(f, x, z) < 20 || PropertyData.get(lv).claimAt(x, z) != null) continue;
            lv.getChunk(x >> 4, z >> 4);
            int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos p = new BlockPos(x, y, z);
            if (!lv.getFluidState(p).isEmpty() || !lv.getFluidState(p.below()).isEmpty()) continue;
            if (!lv.getBlockState(p.below()).isSolid() || !lv.getBlockState(p).canBeReplaced() || !lv.getBlockState(p.above()).canBeReplaced()) continue;
            return p;
        }
        return null;
    }

    static void siteWave(Raid r, ServerPlayer p, long now) {
        Random rnd = new Random();
        BlockPos from = siteSpot(r.level, r.site, rnd);
        WarData data = WarData.get(r.level.getServer()); WarData.P d = data.of(r.owner);
        if (from == null) {
            if (++r.spawnFails < 5) { r.phaseEnd = now + 40; return; }
            // nowhere for them to come from: the result is worked out by numbers and the fight ends
            d.mark = -1; finish(r, d); data.setDirty();
            ThreatData threat = ThreatData.get(p.server); ThreatData.P t = threat.of(r.owner);
            if (t.coming != null) Threat.byNumbers(p, t, t.coming, r.site);
            Threat.done(p, t); threat.setDirty();
            return;
        }
        force(r.level, d, r.center, from); data.setDirty();
        r.units.clear(); r.down.clear(); r.lastPos.clear(); r.stalled.clear(); r.missing.clear(); r.stuckFar.clear();
        r.kills = 0; r.dropped = 0; r.salvageDropped = 0; r.breaches = 0; r.hold = 0;
        r.waveNo = 1; r.phase = Raid.WAVE; r.waveStart = now;
        boolean crime = r.kind.equals("crime");
        String nation = crime ? Fac.get(r.source).home()[0] : r.source;
        if (Nation.get(nation) == null) nation = "red_mesa";
        int s = r.strength;
        int room = Math.max(4, WarConfig.maxUnits() - Battles.active() - 5);   // 043 war: cap for the whole server
        int inf = (s <= 6 ? 4 : s <= 10 ? 5 : s <= 18 ? 8 : s <= 34 ? 12 : 16) + (WarConfig.difficulty() >= 3 ? 2 : 0);
        int cars = s >= 64 ? 3 : s >= 32 ? 2 : s >= 6 ? 1 : 0;
        inf = Math.max(3, Math.min(inf, room - cars));
        for (int i = 0; i < inf; i++) soldier(r, nation, from, rnd);
        for (int i = 0, n = s >= 64 ? 3 : s >= 32 ? 2 : s >= 6 ? 1 : 0; i < n; i++)
            vehicle(r, crime ? Vehicles.PICKUP.get() : Vehicles.APC.get(), nation, from, 0, rnd);
        String dir = compass(r.center, from);
        title(p, "They are here", r.name + " from the " + dir);
        say(p, r.name + " coming from the " + dir + ", " + (int) Math.sqrt(from.distSqr(r.center)) + " m from your " + r.site.type().words + ".", ChatFormatting.RED);
        sync(p, false);
    }

    /** Soldiers of the country the site stands in, 30 s after the attackers. */
    private static void allies(Raid r, ServerPlayer p) {
        r.allied = true;
        int n = Threat.hostHelp(p, r.site, r.source);
        if (n == 0) return;
        Camp k = Campaign.camp(p);   // 043 war
        String host = k != null && k.enemy.equals(r.source) && !k.helper.isEmpty() ? k.helper : r.site.nation();
        Random rnd = new Random();
        for (int i = 0; i < n; i++) {
            Soldier so = Factions.SOLDIER.get().create(r.level);
            if (so == null) return;
            BlockPos at = near(r.level, r.objective, rnd, 9);
            so.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, rnd.nextFloat() * 360, 0);
            so.setup(host, "patrol", r.objective, List.of(r.objective), 6000);
            so.addTag(ALLY);
            if (r.level.addFreshEntity(so)) r.allies.add(so.getUUID());
        }
        say(p, Nation.get(host).name() + " sent " + r.allies.size() + " soldiers to help you.", ChatFormatting.GREEN);
    }

    // ------------------------------------------------------------------ ticking
    static void tick(MinecraftServer s) {
        long now = s.overworld().getGameTime();
        if (now % 10 != 0) return;
        WarData data = WarData.get(s);
        Battles.tick(s);   // 043 war
        for (Raid r : new ArrayList<>(RAIDS.values())) {
            ServerPlayer p = s.getPlayerList().getPlayer(r.owner);
            if (p != null && r.phase != Raid.ENDED) tickRaid(r, p, now);
        }
        if (now % 100 != 0) return;
        for (ServerPlayer p : s.getPlayerList().getPlayers()) if (!net.indcomplex.moon2.Guards.offEarth(p)) idle(p, data, now);
    }

    /** Once every 5 s per online player: restart recovery, pending war, daily threat roll. */
    private static void idle(ServerPlayer p, WarData data, long now) {
        WarData.P d = data.of(p.getUUID());
        if (RAIDS.containsKey(p.getUUID())) return;
        if (d.mark >= 0 || !d.forced.isEmpty()) {   // a raid was cut off (restart): undo its damage for free
            release(p.server, d);
            if (d.mark >= 0) restore(p.server, d, d.mark);
            d.mark = -1; d.offline.clear(); data.setDirty();
        }
        if (d.war != null) {
            if (d.war.state != 2 && WarConfig.wars()) start(p, d.war.source, true, false, stageOf(d.war), -1);
            return;
        }
        if (d.proposals.removeIf(q -> q.expires() < now)) data.setDirty();
        long day = now / DAY;
        if (d.lastRollDay == day) return;
        boolean first = d.lastRollDay < 0;
        d.lastRollDay = day; data.setDirty();
        if (first || !Compounds.hasTerritory(p.server, p.getUUID())) return;
        Random rnd = new Random();
        List<String> all = sources();
        Collections.shuffle(all, rnd);
        for (String src : all) {
            if (Campaign.on() && Campaign.country(src)) continue;   // 043 war
            if (d.truce.getOrDefault(src, 0L) > now || d.cooldown.getOrDefault(src, 0L) > now) continue;
            int st = standing(p, src);
            if (WarConfig.wars() && d.proposals.isEmpty() && (st <= -60 || raidSource(p, src)) && rnd.nextInt(100) < 10) {
                d.proposals.add(new WarData.Proposal(src, kindOf(src), now + DAY));
                say(p, nameOf(src) + " declares it wants war. Answer in the War Room app within a day.", ChatFormatting.GOLD);
                sync(p, false);
                return;
            }
            if (!Threat.lane() && WarConfig.raids() && raidSource(p, src) && rnd.nextInt(100) < WarConfig.CHANCE_PERCENT.get() * WarConfig.difficulty() / 2) {
                if (start(p, src, false, false, 1 + rnd.nextInt(Fac.get(src) != null ? 2 : 4), -1) == null) return;
            }
        }
    }

    private static int stageOf(WarData.War w) { return 1 + w.stageIdx % (w.kind.equals("crime") ? 2 : 4); }

    private static void tickRaid(Raid r, ServerPlayer p, long now) {
        if (r.phase == Raid.WARN || r.phase == Raid.BREAK) {
            long left = (r.phaseEnd - now) / 20;
            if (now % 20 == 0) {
                p.displayClientMessage(Component.literal(r.name + (r.phase == Raid.WARN ? " attacks in " : " next wave in ") + left / 60 + ":" + String.format("%02d", left % 60)).withStyle(ChatFormatting.GOLD), true);
                if (left == 60 || left == 30) say(p, "Attack in " + left + " seconds.", ChatFormatting.RED);
            }
            if (now >= r.phaseEnd) spawnWave(r, p, now);
            return;
        }
        if (r.site != null && !r.allied && now - r.waveStart >= 600) allies(r, p);
        int alive = 0; boolean onObjective = false;
        Entity nearestRaider = null; double nearestDistSq = Double.MAX_VALUE;
        for (UUID id : r.units) {
            if (r.down.contains(id)) continue;
            Entity e = r.level.getEntity(id);
            if (e == null) {
                // Missing/despawned/voided entity: give forced chunks 5 seconds to load, then retire so waves never stall on ghosts
                int miss = r.missing.merge(id, 10, Integer::sum);
                if (miss >= 100) {
                    r.down.add(id); r.kills++; r.missing.remove(id);
                } else {
                    alive++;
                }
                continue;
            }
            r.missing.remove(id);
            if (!e.isAlive() || e.isRemoved()) {
                r.down.add(id); r.kills++;
                continue;
            }
            if (e instanceof TankEntity t && t.isWrecked()) {
                r.down.add(id); r.kills++;
                if (r.salvageDropped++ < 4) t.spawnAtLocation(new ItemStack(War.SALVAGE.get(), 8));
                continue;
            }
            alive++;
            double pDistSq = e.distanceToSqr(p);
            if (pDistSq < nearestDistSq) { nearestDistSq = pDistSq; nearestRaider = e; }
            if (e instanceof VehicleBase v && (v.getControllingPassenger() != null || v.isStolen() || net.indcomplex.military.Gear.isAircraft(v))) continue;
            double dx = e.getX() - r.objective.getX() - 0.5, dz = e.getZ() - r.objective.getZ() - 0.5;
            double reach = e instanceof VehicleBase ? 20 : 7;
            if (r.site != null && e instanceof VehicleBase) continue;
            if (dx * dx + dz * dz < reach * reach && Math.abs(e.getY() - r.objective.getY()) < 8 && (r.site == null || clear(r, e))) onObjective = true;
            else if (now % 100 == 0 && e instanceof Soldier so && so.getTarget() == null) {
                breach(r, so);
                if (dx * dx + dz * dz > 40 * 40) rescueFarStraggler(r, so);
            }
        }
        // Highlight remaining stragglers with Glowing so players can always find the last raiders
        if (alive > 0 && (alive <= 8 || now - r.waveStart >= 900) && now % 40 == 0) {
            for (UUID id : r.units) {
                if (r.down.contains(id)) continue;
                Entity e = r.level.getEntity(id);
                if (e instanceof LivingEntity le && le.isAlive()) {
                    le.addEffect(new MobEffectInstance(MobEffects.GLOWING, 80, 0, false, false));
                }
            }
        }
        if (onObjective && !r.level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(r.objective).inflate(7, 6, 7), e -> e.isAlive() && defender(r.owner, e)).isEmpty())
            onObjective = false;   // contested: a defender on the objective (player or hired guard) stops the clock
        r.hold = onObjective ? r.hold + 10 : Math.max(0, r.hold - 10);
        if (r.hold >= WarConfig.holdTicks()) { lose(r, p, "They held your objective."); return; }
        if (now % 40 == 0) {
            String hint = "";
            if (nearestRaider != null) {
                int dist = (int) Math.round(Math.sqrt(nearestDistSq));
                hint = " · nearest " + compass(p.blockPosition(), nearestRaider.blockPosition()) + " " + dist + "m";
            }
            p.displayClientMessage(Component.literal(r.name + " wave " + r.waveNo + " (stage " + r.stage + "): " + alive + " left" + hint
                    + (r.hold > 0 ? "  |  OBJECTIVE " + r.hold / 20 + "/" + WarConfig.holdTicks() / 20 + " s" : "")).withStyle(r.hold > 0 ? ChatFormatting.RED : ChatFormatting.YELLOW), true);
        }
        if (alive == 0 || now - r.waveStart >= WarConfig.waveTicks()) waveOver(r, p, now, alive == 0 || r.kills * 2 >= r.units.size());
    }

    private static boolean clear(Raid r, Entity e) {
        Vec3 from = e.getEyePosition(), to = r.objective.getCenter().add(0, 0.5, 0);
        int steps = (int) Math.ceil(from.distanceTo(to) * 2);
        for (int i = 1; i < steps; i++) {
            BlockPos at = BlockPos.containing(from.lerp(to, i / (double) steps));
            if (!at.equals(r.objective) && r.level.getBlockState(at).is(Compounds.FORTIFICATION)) return false;
        }
        return true;
    }

    /** Relocates a distant raider trapped in trees/caves/water >40m out onto clean ground along its approach angle. */
    private static void rescueFarStraggler(Raid r, Soldier so) {
        int ticks = r.stuckFar.merge(so.getUUID(), 1, Integer::sum);
        if (ticks < 3) return;
        Vec3 last = r.lastPos.get(so.getUUID());
        if (last != null && last.distanceToSqr(so.position()) > 9.0) {
            r.stuckFar.remove(so.getUUID());
            return;
        }
        double ang = Math.atan2(so.getZ() - r.objective.getZ(), so.getX() - r.objective.getX());
        for (int tries = 0; tries < 6; tries++) {
            double a = ang + (tries - 2.5) * 0.25;
            int x = r.objective.getX() + (int) Math.round(Math.cos(a) * 42.0);
            int z = r.objective.getZ() + (int) Math.round(Math.sin(a) * 42.0);
            if (!r.level.hasChunk(x >> 4, z >> 4)) continue;
            int y = r.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos p = new BlockPos(x, y, z);
            if (!r.level.getFluidState(p).isEmpty() || !r.level.getFluidState(p.below()).isEmpty()) continue;
            if (!r.level.getBlockState(p.below()).isSolid() || !r.level.getBlockState(p).canBeReplaced() || !r.level.getBlockState(p.above()).canBeReplaced()) continue;
            so.teleportTo(x + 0.5, y + 0.1, z + 0.5);
            r.stuckFar.remove(so.getUUID());
            return;
        }
    }

    private static void breach(Raid r, Soldier so) {
        if (Campaign.on() && Campaign.country(r.source) && !WarConfig.countryDamage()) return;   // 043 war: damage switched off
        Vec3 last = r.lastPos.put(so.getUUID(), so.position());
        if (last == null || last.distanceToSqr(so.position()) > 4) { r.stalled.remove(so.getUUID()); return; }
        int most = r.site == null || r.strength <= 16 ? 3 : r.strength <= 32 ? 5 : 6;
        int waited = r.stalled.merge(so.getUUID(), 1, Integer::sum);
        if (waited < 4 || r.breaches >= most) return;
        Vec3 to = new Vec3(r.objective.getX() + 0.5 - so.getX(), 0, r.objective.getZ() + 0.5 - so.getZ()).normalize();
        for (int i = 1; i <= 3; i++) {
            BlockPos at = BlockPos.containing(so.getX() + to.x * i, so.getY() + 0.5, so.getZ() + to.z * i);
            if (!r.level.getBlockState(at).is(Compounds.FORTIFICATION)) continue;
            if (r.site != null && !r.site.contains(at.getX(), at.getZ())) continue;
            if (r.site != null && waited < 8 && r.level.getBlockState(at).getBlock().getExplosionResistance() >= 6f) return;
            boolean alongX = Math.abs(to.z) > Math.abs(to.x);
            for (int w = 0; w < 2; w++) for (int h = 0; h < 4; h++) for (int depth = 0; depth < 3; depth++)
                breakBlock(r.level, r.owner, at.offset(alongX ? w : depth * (to.x > 0 ? 1 : -1), h, alongX ? depth * (to.z > 0 ? 1 : -1) : w));
            r.level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.getX(), at.getY() + 1, at.getZ(), 1, 0, 0, 0, 0);
            r.level.playSound(null, at, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 3f, 1f);
            r.breaches++; r.stalled.remove(so.getUUID());
            return;
        }
    }

    // ------------------------------------------------------------------ waves
    private static BlockPos spawnSpot(ServerLevel lv, BlockPos center, double angle, Random rnd) {
        for (int tries = 0; tries < 12; tries++) {
            double a = angle + (rnd.nextDouble() - 0.5) * 0.8, dist = 122 + rnd.nextInt(70);
            int x = center.getX() + (int) (Math.cos(a) * dist), z = center.getZ() + (int) (Math.sin(a) * dist);
            lv.getChunk(x >> 4, z >> 4);
            int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos p = new BlockPos(x, y, z);
            if (PropertyData.get(lv).claimAt(x, z) != null) continue;
            if (!lv.getFluidState(p).isEmpty() || !lv.getFluidState(p.below()).isEmpty()) continue;
            if (!lv.getBlockState(p.below()).isSolid() || !lv.getBlockState(p).canBeReplaced() || !lv.getBlockState(p.above()).canBeReplaced()) continue;
            return p;
        }
        return null;
    }

    /** Keep the way in loaded: a strip from the spawn to the objective and the ground around the objective. */
    private static void force(ServerLevel lv, WarData.P d, BlockPos center, BlockPos from) {
        Set<Long> want = new LinkedHashSet<>();
        for (int i = 0; i <= 14; i++) {
            int x = (center.getX() + (from.getX() - center.getX()) * i / 14) >> 4, z = (center.getZ() + (from.getZ() - center.getZ()) * i / 14) >> 4;
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) want.add(ChunkPos.asLong(x + a, z + b));
        }
        for (int a = -3; a <= 3; a++) for (int b = -3; b <= 3; b++) want.add(ChunkPos.asLong((center.getX() >> 4) + a, (center.getZ() >> 4) + b));
        for (long c : want) {
            if (lv.getForcedChunks().contains(c)) continue;
            lv.setChunkForced(ChunkPos.getX(c), ChunkPos.getZ(c), true);
            d.forced.add(c);
        }
    }
    private static void release(MinecraftServer s, WarData.P d) {
        for (long c : d.forced) s.overworld().setChunkForced(ChunkPos.getX(c), ChunkPos.getZ(c), false);
        d.forced.clear();
    }

    private static void spawnWave(Raid r, ServerPlayer p, long now) {
        if (r.site != null) { siteWave(r, p, now); return; }
        Random rnd = new Random();
        double angle = rnd.nextDouble() * Math.PI * 2;
        BlockPos from = spawnSpot(r.level, r.center, angle, rnd);
        if (from == null) { r.phaseEnd = now + 100; return; }   // water or cliffs that way: try another direction shortly
        WarData data = WarData.get(r.level.getServer()); WarData.P d = data.of(r.owner);
        force(r.level, d, r.center, from); data.setDirty();
        r.units.clear(); r.down.clear(); r.lastPos.clear(); r.stalled.clear(); r.missing.clear(); r.stuckFar.clear();
        r.kills = 0; r.dropped = 0; r.salvageDropped = 0; r.breaches = 0; r.hold = 0;
        r.waveNo++; r.phase = Raid.WAVE; r.waveStart = now;
        boolean crime = r.kind.equals("crime");
        Fac fac = Fac.get(r.source);
        String nation = crime ? fac.home()[0] : r.source;
        if (Nation.get(nation) == null) nation = "red_mesa";
        int rating = Compounds.defenseRating(r.level, r.owner);
        int inf = Math.max(4, Math.min(WarConfig.MAX_INFANTRY.get(), 3 + rating / 4 + WarConfig.difficulty()));
        if (r.stage == 2) inf = Math.max(3, inf / 2);
        if (r.stage >= 3) inf = Math.max(3, inf / 2);
        for (int i = 0; i < inf; i++) soldier(r, nation, from, rnd);
        boolean strong = rating >= 25;
        switch (r.stage) {
            case 1 -> { vehicle(r, crime ? Vehicles.PICKUP.get() : Vehicles.APC.get(), nation, from, 0, rnd);
                        if (strong) vehicle(r, crime ? Vehicles.PICKUP.get() : Vehicles.APC.get(), nation, from, 0, rnd); }
            case 2 -> { vehicle(r, Vehicles.ATTACK_HELI.get(), nation, from, 30, rnd);
                        if (strong) vehicle(r, crime ? Vehicles.TRANSPORT_HELI.get() : Vehicles.ATTACK_HELI.get(), nation, from, 34, rnd); }
            case 3 -> { vehicle(r, Vehicles.JET.get(), nation, from, 50, rnd); if (strong) vehicle(r, Vehicles.JET.get(), nation, from, 60, rnd); }
            default -> { tank(r, nation, from, rnd); if (strong) tank(r, nation, from, rnd); vehicle(r, Vehicles.APC.get(), nation, from, 0, rnd); }
        }
        String dir = compass(r.center, from);
        int dist = (int) Math.sqrt(from.distSqr(r.center));
        title(p, "Wave " + r.waveNo, r.name + " from the " + dir);
        say(p, "Wave " + r.waveNo + " (stage " + r.stage + ") coming from the " + dir + ", " + dist + " m out.", ChatFormatting.RED);
        for (CompoundDevice dev : Compounds.owned(r.level, r.owner)) if ("radar".equals(dev.kind()) && dev.working()) {
            Compounds.alert(r.level.getServer(), r.owner, "war_radar", Component.literal("[Radar] Contact: " + r.units.size() + " hostiles, " + dir + ", " + dist + " m"), 200);
            break;
        }
        sync(p, false);
    }

    private static BlockPos near(ServerLevel lv, BlockPos p, Random rnd, int spread) {
        int x = p.getX() + rnd.nextInt(spread * 2 + 1) - spread, z = p.getZ() + rnd.nextInt(spread * 2 + 1) - spread;
        return new BlockPos(x, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }
    private static void add(Raid r, Entity e) {
        e.addTag(RAIDER);
        r.units.add(e.getUUID());   // before adding: the join filter must know it
        if (!r.level.addFreshEntity(e)) r.units.remove(e.getUUID());
    }
    private static void soldier(Raid r, String nation, BlockPos from, Random rnd) {
        Soldier so = Factions.SOLDIER.get().create(r.level);
        if (so == null) return;
        BlockPos at = near(r.level, from, rnd, 5);
        if (!r.level.getFluidState(at.below()).isEmpty()) at = from;
        so.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, rnd.nextFloat() * 360, 0);
        so.setup(nation, "patrol", r.objective, List.of(r.objective), -1);
        if (r.kind.equals("crime")) { net.indcomplex.underworld.Gang.join(so, r.source); so.setCustomName(Component.literal(net.indcomplex.underworld.Gang.name(r.source) + " gunman").withStyle(ChatFormatting.RED)); }
        add(r, so);
    }
    private static void vehicle(Raid r, EntityType<? extends VehicleBase> type, String nation, BlockPos from, int height, Random rnd) {
        VehicleBase v = type.create(r.level);
        if (v == null) return;
        if (!r.kind.equals("crime")) {
            boolean east = net.indcomplex.factions.Sides.defaultBloc(nation) < 0;
            String mid = "";
            if (type == Vehicles.APC.get()) {
                int roll = rnd.nextInt(3);
                mid = east ? (roll == 0 ? "ifv_e" : roll == 1 ? "mrap_e" : "carrier_e")
                           : (roll == 0 ? "ifv_w" : roll == 1 ? "mrap_w" : "shorad_w");
            } else if (type == Vehicles.JET.get()) {
                mid = east ? (rnd.nextBoolean() ? "jet_medium_e" : "jet_light_e") : "jet_light_w";
            } else if (type == Vehicles.ATTACK_HELI.get() && east) {
                mid = "heli_attack_e";
            } else if (type == Vehicles.TRANSPORT_HELI.get() && east) {
                mid = "heli_transport_e";
            }
            if (!mid.isEmpty()) {
                v.addTag((type == Vehicles.APC.get() ? "indc_ground:" : "indc_air:") + mid);
                v.setModelId(mid);
            }
        }
        BlockPos at = near(r.level, from, rnd, 8).above(height);
        float yaw = (float) Math.toDegrees(Math.atan2(-(r.center.getX() - at.getX()), r.center.getZ() - at.getZ()));
        v.moveTo(at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5, yaw, 0);
        v.setFaction(nation, 100 + rnd.nextInt(900));
        if (r.kind.equals("crime")) net.indcomplex.underworld.Gang.mark(v, r.source);
        v.setFuel(1.0e9f);
        v.rearmAll();
        add(r, v);
        v.warOrders(Vec3.atBottomCenterOf(r.objective), e -> defender(r.owner, e));
    }
    private static void tank(Raid r, String nation, BlockPos from, Random rnd) {
        TankEntity t = Tank.TANK.get().create(r.level);
        if (t == null) return;
        if (!r.kind.equals("crime") && net.indcomplex.factions.Sides.defaultBloc(nation) < 0) {
            t.addTag("indc_ground:tank_e");
            t.setModelId("tank_e");
        }
        BlockPos at = near(r.level, from, rnd, 8);
        t.moveTo(at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5, 0, 0);
        t.makeNpc(nation, true, r.objective);
        t.setFuel(1.0e9f);
        add(r, t);
        t.warOrders(Vec3.atBottomCenterOf(r.objective), e -> defender(r.owner, e));
    }

    private static void removeUnits(Raid r) {
        for (UUID id : r.units) {
            Entity e = r.level.getEntity(id);
            if (e == null) continue;
            if (e instanceof VehicleBase v && (v.isStolen() || v.getControllingPassenger() instanceof ServerPlayer)) { v.removeTag(RAIDER); continue; }
            e.discard();
        }
        r.units.clear(); r.down.clear();
        for (UUID id : r.allies) { Entity e = r.level.getEntity(id); if (e != null) e.discard(); }
        r.allies.clear();
    }

    private static void waveOver(Raid r, ServerPlayer p, long now, boolean beaten) {
        removeUnits(r);
        if (!r.war) { win(r, p, beaten ? "Raid defeated." : "The raiders gave up and pulled back."); return; }
        WarData data = WarData.get(r.level.getServer()); WarData.P d = data.of(r.owner);
        WarData.War w = d.war;
        if (w == null) { win(r, p, "Wave over."); return; }
        if (beaten) {
            w.wavesDone++;
            if (r.stage == 3) w.stage3Beaten = true;
            w.stageIdx++;
            boolean offer = w.kind.equals("crime") ? w.wavesDone >= 5 : w.wavesDone >= 3 && w.stage3Beaten;
            if (offer) {
                w.state = 2; w.offerAt = now;
                d.surrenderCash = w.kind.equals("crime") ? 5000 : Math.min(30000, 9000 + 150L * Compounds.defenseRating(r.level, r.owner));
                d.surrenderText = r.name + " offers to surrender: " + net.indcomplex.economy.Money.fmt(d.surrenderCash) + ", a crate of gear, neutral standing and a 7 day truce.";
                win(r, p, "You broke them.");
                title(p, "Surrender offered", "Answer in the War Room");
                say(p, d.surrenderText, ChatFormatting.GREEN);
                return;
            }
            say(p, "Wave beaten (" + w.wavesDone + " so far). Regroup.", ChatFormatting.GREEN);
        } else say(p, "They pulled back to regroup. That one does not count.", ChatFormatting.YELLOW);
        r.stage = stageOf(w); r.phase = Raid.BREAK; r.phaseEnd = now + 90 * 20; r.hold = 0;
        data.setDirty();
        sync(p, false);
    }

    // ------------------------------------------------------------------ endings
    private static void finish(Raid r, WarData.P d) {
        r.phase = Raid.ENDED;
        removeUnits(r);
        release(r.level.getServer(), d);
        d.offline.clear();
        RAIDS.remove(r.owner);
    }
    private static void cool(Raid r, WarData.P d) {
        long now = r.level.getGameTime();
        d.lastRaid.put(r.source, now);
        if (!r.test) d.cooldown.put(r.source, now + (long) WarConfig.COOLDOWN_DAYS.get() * DAY);
    }
    static void win(Raid r, ServerPlayer p, String why) {
        WarData data = WarData.get(p.server); WarData.P d = data.of(r.owner);
        restore(p.server, d, d.mark < 0 ? d.ledger.size() : d.mark);
        d.mark = -1; d.wins++; cool(r, d);
        history(d, "Won: " + r.name + (r.war ? " (war, wave " + r.waveNo + ")" : " raid"));
        if (r.site != null) Threat.beaten(p, r.source);
        finish(r, d); data.setDirty();
        say(p, why + " Damaged fortifications are repaired.", ChatFormatting.GREEN);
        sync(p, false);
    }
    static void lose(Raid r, ServerPlayer p, String why) {
        WarData data = WarData.get(p.server); WarData.P d = data.of(r.owner);
        boolean country = Campaign.on() && Campaign.country(r.source);
        long take = r.site != null || country ? 0 : Math.min(25000, Math.max(0, Bank.balance(p)) / 10);
        if (take > 0 && !Bank.charge(p, take, "Raided by " + r.name)) take = 0;
        String cost = r.site == null ? "" : Threat.lost(p, r.site, r.source, true);
        int goods = r.site != null || country ? 0 : Threat.holdFromObjective(r);
        if (Campaign.on() && Campaign.country(r.source) && !WarConfig.countryDamage()) restore(p.server, d, d.mark < 0 ? d.ledger.size() : d.mark);   // 043 war
        Repair.takeOver(p.server, r.owner, r);
        int broken = d.mark < 0 ? 0 : Math.max(0, d.ledger.size() - d.mark);
        d.repairBill += (long) broken * WarConfig.REPAIR_PER_BLOCK.get();
        if (d.repairBill == 0) restore(p.server, d, 0);
        d.mark = -1; d.losses++; cool(r, d);
        history(d, "Lost: " + r.name + (r.war ? " (war)" : " raid") + ", " + net.indcomplex.economy.Money.fmt(take));
        if (r.war) { d.war = null; d.truce.put(r.source, r.level.getGameTime() + 2L * DAY); }
        finish(r, d); data.setDirty();
        if (r.site != null) {
            for (ServerPlayer m : Threat.team(p, r.site)) say(m, r.name + " raided the " + r.site.type().words + " you share.", ChatFormatting.RED);
            ThreatData threat = ThreatData.get(p.server); Threat.done(p, threat.of(r.owner)); threat.setDirty();
            title(p, "Site raided", why);
            say(p, why + " " + cost + (d.repairBill > 0 ? " Wall repair bill: " + net.indcomplex.economy.Money.fmt(d.repairBill) + " (War Room)." : ""), ChatFormatting.RED);
            Threat.buttons(p); sync(p, false);
            return;
        }
        title(p, "Compound raided", why);
        say(p, why + " They took " + net.indcomplex.economy.Money.fmt(take) + (goods > 0 ? " and " + goods + " items from storage (buy them back, or the police return them later)" : "") + (d.repairBill > 0 ? ". Repair bill: " + net.indcomplex.economy.Money.fmt(d.repairBill) + " (War Room)." : "."), ChatFormatting.RED);
        sync(p, false);
    }
    /** End without a result (logout, operator): damage is undone for free; a war restarts with a new warning. */
    static void abort(Raid r, MinecraftServer s) {
        WarData data = WarData.get(s); WarData.P d = data.of(r.owner);
        restore(s, d, d.mark < 0 ? d.ledger.size() : d.mark);
        d.mark = -1;
        finish(r, d); data.setDirty();
    }
    static void abortAll(ServerPlayer p) { Raid r = RAIDS.get(p.getUUID()); if (r != null) abort(r, p.server); }   // 043 war
    static void loggedOut(ServerPlayer p) { Raid r = RAIDS.get(p.getUUID()); if (r != null) abort(r, p.server); Battles.stop(p.getUUID()); Threat.loggedOut(p, r != null && r.site != null); }
    static void ownerDied(ServerPlayer p) {
        Raid r = RAIDS.get(p.getUUID());
        if (r == null || r.site != null) return;
        if (r.phase == Raid.WAVE) lose(r, p, "You fell.");
    }
    static void stopping(MinecraftServer s) { for (Raid r : new ArrayList<>(RAIDS.values())) abort(r, s); Battles.clear(); }

    // ------------------------------------------------------------------ loot
    static List<ItemStack> loot(Soldier s) {
        List<ItemStack> out = new ArrayList<>();
        Raid r = null;
        for (Raid x : RAIDS.values()) if (x.units.contains(s.getUUID())) r = x;
        if (r == null || r.dropped++ >= FULL_DROPS) return out;   // no drop farming
        var rnd = s.getRandom();
        boolean crime = r.kind.equals("crime");
        drop(out, crime ? (rnd.nextBoolean() ? "smg" : "service_pistol") : (rnd.nextInt(5) == 0 ? "battle_rifle" : "assault_rifle"), 1);
        drop(out, crime ? "pistol_ammo" : "rifle_ammo", 6 + rnd.nextInt(14));
        if (rnd.nextFloat() < 0.3f) drop(out, "ballistic_vest", 1);
        if (rnd.nextFloat() < 0.3f) drop(out, crime ? "steel_helmet" : "ballistic_helmet", 1);
        return out;
    }
    private static void drop(List<ItemStack> out, String id, int n) {
        var it = Prices.item("indcomplex:" + id);
        if (it != net.minecraft.world.item.Items.AIR) out.add(new ItemStack(it, n));
    }

    // ------------------------------------------------------------------ app
    static void act(ServerPlayer p, String action, String arg) {
        WarData data = WarData.get(p.server); WarData.P d = data.of(p.getUUID());
        long now = p.server.overworld().getGameTime();
        switch (action) {
            case "declare" -> {
                if (!WarConfig.wars()) say(p, "Wars are turned off on this server.", ChatFormatting.RED);
                else if (RAIDS.containsKey(p.getUUID()) || !canDeclare(p, d, arg)) say(p, "You can't declare war on them now.", ChatFormatting.RED);
                else if (!Compounds.hasTerritory(p.server, p.getUUID())) say(p, "Claim land with a deed first: wars are fought on your own territory.", ChatFormatting.RED);
                else begin(p, d, arg);
            }
            case "accept" -> {
                if (Campaign.on() && Campaign.country(arg)) { d.proposals.removeIf(q -> q.source().equals(arg)); say(p, "Countries now fight by new rules. See Country war.", ChatFormatting.GOLD); break; }
                if (WarConfig.wars() && d.war == null && !RAIDS.containsKey(p.getUUID()) && Compounds.hasTerritory(p.server, p.getUUID()) && d.proposals.removeIf(q -> q.source().equals(arg))) begin(p, d, arg);
            }
            case "decline" -> {
                if (d.proposals.removeIf(q -> q.source().equals(arg))) {
                    if (Fac.get(arg) != null) Underworld.addStanding(p, arg, -5, "You declined their war"); else Hooks.addStanding.add(p, arg, -5, "You declined their war");
                    say(p, "Declined. They may still raid you.", ChatFormatting.YELLOW);
                }
            }
            case "peace" -> {
                if (Campaign.on() && Campaign.country(arg)) { String no = Campaign.pay(p, arg); if (!no.isEmpty()) say(p, no, ChatFormatting.GOLD); break; }   // 043 war
                Raid r = RAIDS.get(p.getUUID());
                boolean atWar = d.war != null && d.war.source.equals(arg);
                boolean threat = atWar || Threat.coming(p, arg) || d.proposals.stream().anyMatch(q -> q.source().equals(arg)) || (kindOf(arg) != null && standing(p, arg) < 0);
                if (threat) {
                    long cost = peaceCost(p, arg);
                    if (!Bank.charge(p, cost, "Peace with " + nameOf(arg))) say(p, "Peace costs " + net.indcomplex.economy.Money.fmt(cost) + ". You can't afford it.", ChatFormatting.RED);
                    else {
                        if (r != null && r.source.equals(arg)) abort(r, p.server);
                        if (atWar) d.war = null;
                        d.proposals.removeIf(q -> q.source().equals(arg));
                        d.truce.put(arg, now + 7L * DAY);
                        Threat.paidOff(p, arg);
                        neutral(p, arg, "Peace paid");
                        history(d, "Peace bought: " + nameOf(arg) + ", " + net.indcomplex.economy.Money.fmt(cost));
                        say(p, "Peace with " + nameOf(arg) + " for 7 days.", ChatFormatting.GREEN);
                    }
                }
            }
            case "surrender" -> {
                if (d.war != null && d.war.state == 2) {
                    String src = d.war.source;
                    d.war = null;
                    d.truce.put(src, now + 7L * DAY);
                    Bank.deposit(p, d.surrenderCash, "Surrender payment from " + nameOf(src));
                    crate(p);
                    neutral(p, src, "Surrender");
                    history(d, "Surrender: " + nameOf(src) + ", " + net.indcomplex.economy.Money.fmt(d.surrenderCash));
                    say(p, nameOf(src) + " surrendered and paid " + net.indcomplex.economy.Money.fmt(d.surrenderCash) + ".", ChatFormatting.GREEN);
                    d.surrenderCash = 0; d.surrenderText = "";
                }
            }
            case "repair" -> {
                if (d.repairBill > 0 && !RAIDS.containsKey(p.getUUID())) {
                    if (!Bank.charge(p, d.repairBill, "Fortification repairs")) say(p, "Repairs cost " + net.indcomplex.economy.Money.fmt(d.repairBill) + ". You can't afford it.", ChatFormatting.RED);
                    else { d.repairBill = 0; restore(p.server, d, 0); say(p, "Fortifications repaired.", ChatFormatting.GREEN); }
                }
            }
            case "t_buy" -> say(p, Threat.buy(p), ChatFormatting.GOLD);
            case "t_repair" -> {
                String why = arg.isEmpty() ? Threat.repairAll(p) : null;
                if (why == null) try { why = Threat.repair(p, Long.parseLong(arg)); } catch (NumberFormatException e) { why = "Nothing to repair there."; }
                if (!why.isEmpty()) say(p, why, ChatFormatting.GOLD);
            }
            default -> { if (action.startsWith("c_")) Campaign.act(p, action, arg); }   // 043 war
        }
        data.setDirty();
        sync(p, false);
    }
    private static void begin(ServerPlayer p, WarData.P d, String source) {
        WarData.War w = new WarData.War();
        w.source = source; w.kind = kindOf(source);
        d.war = w;
        d.proposals.removeIf(q -> q.source().equals(source));
        start(p, source, true, false, 1, -1);
    }
    private static void crate(ServerPlayer p) {
        String[] items = {"assault_rifle:2", "rifle_ammo:64", "sniper_ammo:24", "ballistic_vest:2", "steel_plate:32", "circuit_board:16", "military_salvage:12"};
        for (String s : items) {
            String[] q = s.split(":");
            List<ItemStack> l = new ArrayList<>();
            drop(l, q[0], Integer.parseInt(q[1]));
            for (ItemStack st : l) {
                int left = st.getCount();
                while (left > 0) { int n = Math.min(left, st.getMaxStackSize()); Bank.give(p, st.copyWithCount(n)); left -= n; }
            }
        }
    }

    /** This player is in a war with this nation right now. */
    public static boolean warWith(ServerPlayer p, String nation) {
        WarData.P d = WarData.get(p.server).of(p.getUUID());
        return d.war != null && d.war.source.equals(nation) || d.camp != null && d.camp.against(nation);   // 043 war
    }

    // ------------------------------------------------------------------ sync
    static void sync(ServerPlayer p, boolean open) {
        MinecraftServer s = p.server;
        WarData.P d = WarData.get(s).of(p.getUUID());
        long now = s.overworld().getGameTime();
        CompoundTag t = new CompoundTag();
        t.putBoolean("land", Compounds.hasTerritory(s, p.getUUID()));
        ListTag list = new ListTag();
        for (String src : sources()) {
            CompoundTag c = new CompoundTag();
            int st = standing(p, src);
            boolean atWar = d.war != null && d.war.source.equals(src);
            boolean proposed = d.proposals.stream().anyMatch(q -> q.source().equals(src));
            c.putString("id", src); c.putString("name", nameOf(src)); c.putInt("st", st);
            c.putBoolean("threat", raidSource(p, src));
            c.putBoolean("war", atWar); c.putBoolean("prop", proposed);
            c.putBoolean("declare", !proposed && canDeclare(p, d, src));
            c.putLong("peace", atWar || proposed || st <= -40 || Threat.coming(p, src) ? peaceCost(p, src) : 0);
            c.putLong("truce", Math.max(0, d.truce.getOrDefault(src, 0L) - now) / DAY);
            list.add(c);
        }
        t.put("src", list);
        Raid r = RAIDS.get(p.getUUID());
        String status = "All quiet.";
        if (r != null) {
            if (r.phase == Raid.WAVE) status = r.name + ": wave " + r.waveNo + " (stage " + r.stage + "), " + (r.units.size() - r.down.size()) + " left";
            else { long left = Math.max(0, r.phaseEnd - now) / 20; status = r.name + (r.phase == Raid.WARN ? " attacks in " : ": next wave in ") + left / 60 + ":" + String.format("%02d", left % 60); }
        } else if (d.war != null) status = "At war with " + nameOf(d.war.source) + (d.war.state == 2 ? " (they want to surrender)" : "");
        Threat.sync(p, t);
        if (r == null && !t.getString("incoming").isEmpty()) status = t.getString("incoming");
        t.putString("status", status);
        t.putString("terms", d.war != null && d.war.state == 2 ? d.surrenderText : "");
        t.putLong("bill", d.repairBill);
        t.putString("record", d.wins + " won, " + d.losses + " lost");
        ListTag h = new ListTag();
        for (String x : d.history) h.add(net.minecraft.nbt.StringTag.valueOf(x));
        t.put("hist", h);
        Campaign.sync(p, t);   // 043 war
        if (d.camp != null && r == null && t.getString("incoming").isEmpty()) t.putString("status", (d.camp.war() ? "At war with " : "Trouble with ") + nameOf(d.camp.enemy) + ": see Country war");
        t.putBoolean("open", open);
        PacketDistributor.sendToPlayer(p, new War.State(t));
    }
}
