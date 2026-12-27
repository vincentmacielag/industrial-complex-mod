/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.people;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.biome.Biomes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class People {
    private People() {}

    public static final String[] REGIONS = {"ostrand", "valemont", "red_mesa", "verdant", "ironhaven", "brinehold", "saltmarsh", "tarnfell", "kaldera", "sunreach", "dust", "spawn"};
    /** how many base people each set has (files people/base/&lt;set&gt;_NN.png) */
    public static int baseCount(String set) { return set.equals("spawn") ? 16 : 14; }
    public static final Map<String, Integer> VARIANTS = Map.of("syndicate", 4, "bandit", 3, "insurgent", 4);

    /** client + server: entity id -> {region, job}. Written by the payload on the client, by look() on the server. */
    public static final Map<Integer, String[]> LOOK = new ConcurrentHashMap<>();

    public static String regionOfNation(String nation) {
        if (nation == null || nation.isEmpty()) return "spawn";
        if (nation.equals("dust_reckoning") || nation.equals("dust") || nation.startsWith("dust_") || nation.equals("sandreach")) return "dust";
        for (String r : REGIONS) if (r.equals(nation)) return r;
        return "spawn";
    }

    public static String jobOfRole(String role) {
        if (role == null) return "civilian";
        String r = role.toLowerCase();
        if (has(r, "thug", "enforcer", "lookout", "fixer", "fence", "launderer", "smuggler", "dealer")) return "syndicate";
        if (has(r, "banker", "teller")) return "banker";
        if (has(r, "clerk", "salesperson", "cashier")) return "clerk";
        if (has(r, "exec", "official", "mayor", "manager")) return "official";
        if (has(r, "miner")) return "miner";
        if (has(r, "machinist", "loader", "hauler", "worker", "engineer", "operator")) return "worker";
        if (has(r, "officer")) return "officer";
        if (has(r, "trooper", "soldier", "marine", "patrol")) return "trooper";
        if (has(r, "guard")) return "guard";
        if (has(r, "swat", "riot")) return "riot";
        if (has(r, "police", "cop")) return "police";
        if (has(r, "doctor", "medic", "nurse")) return "doctor";
        if (has(r, "chemist", "scientist", "lab")) return "lab";
        if (has(r, "atc", "controller", "radar", "tower")) return "navy_radar";
        if (has(r, "sailor", "harbor", "shipwright", "captain", "dock", "logistics")) return "sailor";
        if (has(r, "farmer", "rancher")) return "farmer";
        if (has(r, "merchant", "trader", "buyer", "vendor")) return "trader";
        return "civilian";
    }
    private static boolean has(String r, String... k) { for (String s : k) if (r.contains(s)) return true; return false; }

    /** job of any people-entity; null if the entity is not a person we dress. */
    public static String jobOf(Entity e) {
        String[] o = LOOK.get(e.getId());
        if (o != null && !o[1].isEmpty()) return o[1];
        return defaultJob(e);
    }

    public static String defaultJob(Entity e) {
        String p = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
        String role = roleOf(e);
        if (p.contains("insurgent")) return isDust(e) ? "insurgent" : "syndicate";
        if (p.contains("security_guard") || p.equals("hired_guard")) return "guard";
        if (p.contains("police")) return role.equals("2") ? "riot" : "police";
        if (p.contains("bandit")) return "bandit";
        return jobOfRole(role);
    }

    private static String roleOf(Entity e) {
        if (e instanceof net.indcomplex.townlife.TownNpc t) return t.role();
        if (e instanceof net.indcomplex.world.IndustrialNpc n) return n.role();
        if (e instanceof net.indcomplex.factions.Soldier s) return s.role();
        if (e instanceof net.indcomplex.law.PoliceOfficer o) return String.valueOf(o.role());
        return "";
    }

    private static boolean isDust(Entity e) {
        try { return (boolean) e.getClass().getMethod("isDust").invoke(e); } catch (Exception ex) { return true; }
    }

    /** Region of an entity on the client: Soldier has its nation synced; the rest come from the payload. */
    public static String regionOf(Entity e) {
        if (e instanceof net.indcomplex.factions.Soldier s) return regionOfNation(s.nation());
        String[] o = LOOK.get(e.getId());
        if (o != null) return o[0];
        String p = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
        if (p.contains("insurgent") && isDust(e)) return "dust";
        return "spawn";
    }

    /** Texture selection, pure function of (entity uuid, region, job): {baseSet, nn, outfitKey} */
    public static String[] pick(java.util.UUID id, String region, String job) {
        long h = id.getMostSignificantBits() * 0x9E3779B97F4A7C15L ^ id.getLeastSignificantBits();
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        int a = (int) (h & 0x7fffffff), b = (int) ((h >>> 31) & 0x7fffffff);
        String set = region;
        if (job.equals("insurgent")) set = "dust";
        else if (!region.equals("spawn") && a % 10 == 0) set = "spawn";      // about 1 in 10 comes from elsewhere
        int nn = 1 + (b % baseCount(set));
        String outfit = job;
        if (job.startsWith("gang_") || job.startsWith("navy_")) outfit = job;   // crimeguards and naval/ATC specialists: dedicated uniforms
        else if (VARIANTS.containsKey(job)) outfit = job + "_v" + (b / 7 % VARIANTS.get(job));
        else if (!job.equals("civilian")) outfit = job + "_" + region;
        return new String[]{set, String.format("%02d", nn), outfit};
    }

    // ------------------------------------------------------------------ server side
    /** Server: set (or keep) the look of an entity and tell everybody who sees it. nation / job may be null. Returns "region:job". */
    public static String look(Entity e, String nation, String job) {
        CompoundTag t = e.getPersistentData();
        if (nation != null && !nation.isEmpty()) t.putString("ppl_r", regionOfNation(nation));
        if (job != null && !job.isEmpty()) t.putString("ppl_j", job);
        String[] l = compute(e);
        LOOK.put(e.getId(), l);
        if (e.level() instanceof ServerLevel && !e.level().isClientSide)
            PacketDistributor.sendToPlayersTrackingEntity(e, new LookPayload(e.getId(), l[0], l[1]));
        return l[0] + ":" + l[1];
    }

    static String[] compute(Entity e) {
        CompoundTag t = e.getPersistentData();
        String region = t.getString("ppl_r");
        if (region.isEmpty()) {
            region = "spawn";
            if (e instanceof net.indcomplex.townlife.TownNpc tn && !tn.nationId().isEmpty()) region = regionOfNation(tn.nationId());
            else if (e instanceof net.indcomplex.factions.Soldier s) region = regionOfNation(s.nation());
            else if (e.level() instanceof ServerLevel sl) {
                String n = Hooks.nationAt.at(sl, e.blockPosition());
                if (n != null) region = regionOfNation(n);
                else if (sl.getBiome(e.blockPosition()).is(Biomes.DESERT)) region = "dust";
            }
            t.putString("ppl_r", region);
        }
        String job = t.getString("ppl_j");
        if (job.isEmpty()) job = defaultJob(e);
        return new String[]{region, job};
    }

    public record LookPayload(int entityId, String region, String job) implements CustomPacketPayload {
        public static final Type<LookPayload> TYPE = new Type<>(Reg.id("people_look"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LookPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, LookPayload::entityId, ByteBufCodecs.STRING_UTF8, LookPayload::region, ByteBufCodecs.STRING_UTF8, LookPayload::job, LookPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static boolean dressed(Entity e) {
        return e instanceof net.indcomplex.townlife.TownNpc || e instanceof net.indcomplex.world.IndustrialNpc || e instanceof net.indcomplex.security.SecurityGuard
                || e instanceof net.indcomplex.law.PoliceOfficer || e instanceof net.indcomplex.rail.RailBandit
                || e instanceof net.indcomplex.factions.Soldier && e.getPersistentData().contains(net.indcomplex.underworld.Gang.KEY)
                || BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().contains("insurgent");
    }

    static void onTrack(PlayerEvent.StartTracking ev) {
        Entity e = ev.getTarget();
        if (!(ev.getEntity() instanceof ServerPlayer sp) || !dressed(e)) return;
        String[] l = compute(e);
        PacketDistributor.sendToPlayer(sp, new LookPayload(e.getId(), l[0], l[1]));
    }

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(People::onTrack);
        modBus.addListener((RegisterPayloadHandlersEvent ev) ->
                ev.registrar("1").playToClient(LookPayload.TYPE, LookPayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> LOOK.put(p.entityId(), new String[]{p.region(), p.job()}))));
    }
}
