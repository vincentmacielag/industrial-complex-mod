/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.war;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Lanes;
import net.indcomplex.datacenter.DcData;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.factions.Diplo;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Nation;
import net.indcomplex.garrison.HiredGuard;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.rules.Rules;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.underworld.Fac;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.*;

public final class Threat {
    private Threat() {}

    static final int STEP = 20, MINUTE = 1200, HOUR = 72000;
    static final long HOLD_TICKS = 3L * HOUR, SELF_REPAIR = HOUR;
    static final long CAP = 50_000;
    static final int GRACE = 2 * MINUTE;   // least warning left after logging in again
    private static final Map<UUID, List<Facilities.Facility>> SHARED = new HashMap<>();
    /** 043 navy: under the first hours of play a player is left alone. */
    public static boolean isNew(ServerPlayer p) { return p.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) < MIN_PLAY; }
    public static int minPlayHours() { return MIN_PLAY / HOUR; }
    static final int NEAR = 96, MIN_PLAY = 5 * HOUR, AFTER_LOGIN = 15 * MINUTE, PLAYER_WAR_GAP_DAYS = 5;

    /** Online tick at which this player's session was first seen. */
    private static final Map<UUID, Long> SESSION = new HashMap<>();
    private static final Map<UUID, List<Facilities.Facility>> SITES = new HashMap<>();
    private static final Random RNG = new Random();

    static boolean lane() { return Lanes.on("threat"); }
    static boolean attacksOn() { return lane() && WarConfig.raids() && WarConfig.threatStrength() > 0; }

    // ------------------------------------------------------------------ wiring
    static void init() {
        ThreatCheck.register();
        Facilities.defences(new Rings());
        ThreatHooks.alerts.add(Warnings.STORE);   // join2: shown on the map and at headquarters
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(Threat::keepDamaged);
        ThreatHooks.damaged = (lv, pos) -> lane() && lv.dimension() == net.minecraft.world.level.Level.OVERWORLD
                && ThreatData.get(lv.getServer()).damagedAt(pos.asLong()) != null;
        ThreatHooks.machines = new ThreatHooks.Machines() {
            @Override public List<ThreatHooks.Broken> list(ServerPlayer p) { return broken(p); }
            @Override public String repair(ServerPlayer p, BlockPos pos) { return Threat.repair(p, pos.asLong()); }
        };
        Facilities.source(new Facilities.Source() {   // headquarters, warehouses and data halls
            @Override public Facilities.Type typeOf(MinecraftServer s, Facilities.Facility f) {
                for (ConstructData.Site x : ConstructData.get(s.overworld()).sites.values()) {
                    if (!x.done || x.wall || !f.contains(x.cx, x.cz)) continue;
                    if (x.what.startsWith("hq_")) return Facilities.Type.HQ;
                    if (x.what.equals("warehouse")) return Facilities.Type.WAREHOUSE;
                }
                // join2: launch sites, own ports, firm headquarters and mine plots
                if (Lanes.on("space")) for (net.indcomplex.space.SiteRec r : net.indcomplex.space.SpaceData.get(s).pieces())
                    if (r.piece().equals("launch_mount") && f.contains(r.pos().getX(), r.pos().getZ())) return Facilities.Type.LAUNCH_SITE;
                if (Lanes.on("cargo")) for (var port : net.indcomplex.cargo.port.PortData.get(s).ports.values())
                    if (port.open && f.contains(port.office.getX(), port.office.getZ())) return Facilities.Type.PORT;
                for (var q : net.indcomplex.pharma.PharmaData.get(s).placed)
                    if (q.kind.equals("hq") && f.contains(q.pos().getX(), q.pos().getZ())) return Facilities.Type.HQ;
                if (Lanes.on("mines") && f.claim() != null && ("mine_claim".equals(f.claim().lotKind) || "quarry_claim".equals(f.claim().lotKind)))
                    return Facilities.Type.MINE;
                for (long n : DcData.get(s).nodes.keySet()) {
                    BlockPos q = BlockPos.of(n);
                    if (f.contains(q.getX(), q.getZ())) return Facilities.Type.DATA_HALL;
                }
                return null;
            }
        });
    }

    static void stopping() { SESSION.clear(); SITES.clear(); SHARED.clear(); Warnings.clearAll(); }

    /** A damaged machine cannot be taken down and set up again for a free repair. */
    private static void keepDamaged(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) {
        if (e.isCanceled() || !lane() || e.getPlayer().isCreative() || !(e.getLevel() instanceof ServerLevel lv) || lv != lv.getServer().overworld()) return;
        BlockPos at = net.indcomplex.machine.MachinePartBlock.controllerOf(lv, e.getPos());
        BlockPos check = at == null ? BaseDamage.canonicalContainer(lv, e.getPos()) : at;
        ThreatData.P owner = ThreatData.get(lv.getServer()).damagedAt(check.asLong());
        if (owner == null) return;
        ThreatData.Damage d = owner.damaged.get(check.asLong());
        e.setCanceled(true);
        e.getPlayer().displayClientMessage(Component.literal(d != null && d.chest
                ? "Buried storage — repair it first (Base or War Room) so nothing is lost."
                : "Repair this machine first (Base or War Room), then you can take it down.").withStyle(ChatFormatting.RED), true);
    }

    // ------------------------------------------------------------------ the clock
    static void tick(MinecraftServer s) {
        if (s.getTickCount() % STEP != 7) return;
        ThreatData data = ThreatData.get(s);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) step(p, data);
    }

    private static void step(ServerPlayer p, ThreatData data) {
        UUID id = p.getUUID();
        ThreatData.P t = data.players.get(id);
        boolean fresh = !SESSION.containsKey(id);
        if (t == null) {
            if (!attacksOn()) return;
            t = data.of(id);
        }
        t.online += STEP; data.setDirty();
        if (fresh) {
            SESSION.put(id, t.online);
            if (t.coming != null && t.coming.warn > 0) {
                t.coming.warn = Math.max(t.coming.warn, GRACE);   // logging out does not call it off
                Facilities.Facility f = site(p, t.coming.site);   // after a restart the map and headquarters learn of it again
                if (f != null) for (ThreatHooks.Alerts a : ThreatHooks.alerts) a.warn(p, f, "", p.server.overworld().getGameTime() + t.coming.warn);
            }
        }
        selfRepair(p, t);
        returnGoods(p, t, false);
        Campaign.step(p, t, SESSION.get(id));   // 043 war

        Raid r = Director.raid(id);
        if (!attacksOn()) {
            if (r != null && r.site != null) Director.abort(r, p.server);
            if (t.coming != null) { clearAlerts(p, t.coming.site); t.coming = null; }
            t.next = -1;
            return;
        }
        boolean slow = t.online % 100 == 0;
        if (slow && r == null) snapshot(p, data, t);
        if (r != null) return;

        ThreatData.Coming c = t.coming;
        WarData.P d = WarData.get(p.server).of(id);
        if (c != null) {
            if (d.truce.getOrDefault(c.source, 0L) > p.server.overworld().getGameTime()) { forget(p, t); return; }
            if (c.warn < 0) {
                if (t.online - SESSION.get(id) < MINUTE / 2) return;
                Facilities.Facility f = site(p, c.site);
                if (f == null) forget(p, t); else byNumbers(p, t, c, f);
                return;
            }
            if (c.warn > 0) {
                c.warn -= STEP;
                Facilities.Facility f = site(p, c.site);
                if (f == null) { forget(p, t); return; }
                if (c.warn <= 0) { attack(p, t, c, f); return; }
                int secs = c.warn / 20;
                if (secs == 300 || secs == 60) warnAgain(p, c, f, secs);
                else p.displayClientMessage(Component.literal(Director.nameOf(c.source) + " reaches your " + f.type().words + " in " + clock(secs)).withStyle(ChatFormatting.GOLD), true);
            } else if (slow && d.war == null && t.online - SESSION.get(id) >= AFTER_LOGIN) {
                Facilities.Facility f = site(p, c.site);
                if (f == null) forget(p, t);
                else warn(p, data, t, c.source, f, WarConfig.threatWarningSeconds(), c.test);
            }
            return;
        }
        if (t.online % MINUTE != 0 || d.war != null) return;
        if (t.next >= 0 && t.online < t.next) return;
        if (t.online - SESSION.get(id) < AFTER_LOGIN || Rules.isSpared(p) || p.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) < MIN_PLAY) return;
        List<Facilities.Facility> mine = new ArrayList<>(sites(p, true));
        mine.removeIf(f -> !Facilities.attackable(f));
        if (mine.isEmpty()) return;
        if (t.next < 0) { t.next = t.online + gap(p, mine); return; }
        Collections.shuffle(mine, RNG);
        for (Facilities.Facility f : mine) {
            List<String> who = attackers(p, f);
            if (who.isEmpty()) continue;
            warn(p, data, t, who.get(RNG.nextInt(who.size())), f, WarConfig.threatWarningSeconds(), false);
            return;
        }
        t.next = t.online + 30 * MINUTE;
    }

    // ------------------------------------------------------------------ sites, attackers, numbers
    static List<Facilities.Facility> sites(ServerPlayer p, boolean fresh) {
        List<Facilities.Facility> l = SITES.get(p.getUUID());
        if (l == null || fresh) SITES.put(p.getUUID(), l = Facilities.of(p.server, p.getUUID()));
        return l;
    }
    static Facilities.Facility site(ServerPlayer p, String key) {
        for (Facilities.Facility f : sites(p, false)) if (f.key().equals(key)) return f;
        for (Facilities.Facility f : sites(p, true)) if (f.key().equals(key)) return f;
        return null;
    }

    /** Ticks of online time to the next attack. */
    static long gapTicks(long worth, int worstStanding, double spread) {
        double g = worth < 1_000_000 ? 4 * HOUR : worth <= 5_000_000 ? 3 * HOUR : 2 * HOUR;
        if (worstStanding <= -50) g *= 0.7;
        else if (worstStanding >= 0) g *= 1.5;
        return Math.max(90L * MINUTE, Math.round(g * spread));
    }
    private static long gap(ServerPlayer p, List<Facilities.Facility> mine) {
        long worth = 0;
        for (Facilities.Facility f : mine) worth = Math.max(worth, f.worth());
        int worst = 0;
        for (String src : Director.sources()) worst = Math.min(worst, Director.standing(p, src));
        return gapTicks(worth, worst, 0.8 + RNG.nextDouble() * 0.4);
    }

    static List<String> attackers(ServerPlayer p, Facilities.Facility f) {
        WarData.P d = WarData.get(p.server).of(p.getUUID());
        long now = p.server.overworld().getGameTime();
        FactionData world = FactionData.get(p.server.overworld());
        String enemy = f.nation() == null ? "" : world.enemyOf(f.nation());
        List<String> out = new ArrayList<>();
        for (String src : Director.sources()) {
            if (Campaign.on() && Campaign.country(src)) continue;   // 043 war: countries come through war/Campaign
            if (d.truce.getOrDefault(src, 0L) > now || d.cooldown.getOrDefault(src, 0L) > now) continue;
            int st = Director.standing(p, src);
            if (Fac.get(src) != null) { if (st <= -20 || f.worth() >= 1_000_000) out.add(src); }
            else if (st < 40 && !net.indcomplex.factions.Embassy.isCitizen(p, src) && (st <= -40 || src.equals(enemy) || Director.raidSource(p, src))) out.add(src);
        }
        return out;
    }

    /** Attack strength of this attack on this site, with the server's factor. Half on city and industrial lots, where no guard can be posted. */
    static int strength(Facilities.Facility f) {
        int level = WarConfig.threatStrength();
        double factor = level <= 1 ? 0.5 : level == 2 ? 1 : 1.5;
        double s = Facilities.strength(f.worth()) * factor;
        if (f.claim() != null && f.claim().kind != Claim.Kind.DEED) s /= 2;
        return (int) Math.max(1, Math.round(s));
    }

    /** Whether the country the site stands in sends soldiers against this attacker: 0, 3 or 4 of them. */
    static int hostHelp(ServerPlayer p, Facilities.Facility f, String source) {
        Camp k = Campaign.camp(p);   // 043 war: a friendly country sends five, an ally of the enemy none
        if (k != null && k.enemy.equals(source) && !k.helper.isEmpty()) return 5;
        if (f.nation() == null || f.nation().equals(source) || Nation.get(f.nation()) == null || k != null && k.against(f.nation())) return 0;
        int st = Director.standing(p, f.nation());
        return st <= -40 ? 0 : st >= 40 ? 4 : 3;
    }

    static int defence(ServerPlayer p, ThreatData.P t, Facilities.Facility f, String source) {
        int sum = 0;
        for (long[] v : t.seen.getOrDefault(f.key(), Map.of()).values()) sum += (int) v[0];
        Facilities.Defence d = new Facilities.Defence(sum, 0, 0, 0, 0, 0).plus(Facilities.recorded(p.server, f));
        return d.value() + (hostHelp(p, f, source) > 0 ? 4 : 0);
    }

    /** 0 = beaten off, 1 = half damage, 2 = full damage. */
    static int outcome(int defence, int strength) { return defence >= strength ? 0 : defence * 2 >= strength ? 1 : 2; }

    private static void snapshot(ServerPlayer p, ThreatData data, ThreatData.P mine) {
        ServerLevel ow = p.server.overworld();
        if (p.serverLevel() != ow) return;
        boolean fresh = mine.online % MINUTE == 0;
        List<Facilities.Facility> look = new ArrayList<>(sites(p, fresh));
        List<Facilities.Facility> others = SHARED.get(p.getUUID());
        if (others == null || fresh) SHARED.put(p.getUUID(), others = Facilities.shared(p.server, p.getUUID()));
        look.addAll(others);
        for (Facilities.Facility f : look) {
            if (f.claim() == null || away(f, p.getX(), p.getZ()) > 256) continue;
            ThreatData.P t = data.of(f.owner());
            Map<String, long[]> seen = t.seen.computeIfAbsent(f.key(), k -> new HashMap<>());
            Set<String> found = new HashSet<>();
            for (CompoundDevice d : Compounds.all(ow)) {
                BlockPos q = d.devicePos();
                if (!f.contains(q.getX(), q.getZ()) || !d.working() || !Facilities.counts(d) || d.defenseValue() <= 0) continue;
                String k = "d:" + q.asLong();
                found.add(k); seen.put(k, new long[]{Math.round(d.defenseValue()), q.asLong()});
            }
            for (HiredGuard g : ow.getEntitiesOfClass(HiredGuard.class, new AABB(f.x0(), ow.getMinBuildHeight(), f.z0(), f.x1() + 1, ow.getMaxBuildHeight(), f.z1() + 1), HiredGuard::isAlive)) {
                if (g.getOwnerId() == null || !f.member(g.getOwnerId()) || !f.contains(g.getBlockX(), g.getBlockZ())) continue;
                String k = "g:" + g.getUUID();
                found.add(k); seen.put(k, new long[]{g.tier <= 0 ? 2 : g.tier == 1 ? 3 : 5, g.blockPosition().asLong()});
            }
            seen.entrySet().removeIf(e -> !found.contains(e.getKey()) && ow.isPositionEntityTicking(BlockPos.of(e.getValue()[1])));
        }
    }

    /** Blocks between a point and the site's box (0 inside). */
    static double away(Facilities.Facility f, double x, double z) {
        double dx = Math.max(0, Math.max(f.x0() - x, x - f.x1() - 1)), dz = Math.max(0, Math.max(f.z0() - z, z - f.z1() - 1));
        return Math.sqrt(dx * dx + dz * dz);
    }

    // ------------------------------------------------------------------ warning
    static void warn(ServerPlayer p, ThreatData data, ThreatData.P t, String source, Facilities.Facility f, int seconds, boolean test) {
        ThreatData.Coming c = new ThreatData.Coming();
        c.source = source; c.site = f.key(); c.warn = seconds * 20; c.test = test;
        t.coming = c; data.setDirty();
        String name = Director.nameOf(source);
        // 043 war: below
        c.strength = Campaign.on() && Campaign.country(source) ? Campaign.strength(p, t, f, source) : strength(f);
        if (!test) { WarData.get(p.server).of(p.getUUID()).lastAttack = t.online; WarData.get(p.server).setDirty(); }
        int def = defence(p, t, f, source), str = c.strength;
        String odds = switch (outcome(def, str)) {
            case 0 -> "your defences should hold even if you are away.";
            case 1 -> "you will lose a little unless you go there or pay them off.";
            default -> "you will lose unless you go there or pay them off.";
        };
        if (Director.peaceCost(p, source) <= 0) odds = odds.replace(" or pay them off", "");   // 043 war
        BlockPos at = new BlockPos(f.centreX(), p.getBlockY(), f.centreZ());
        String text = name + " is coming for your " + f.type().words + " at " + f.centreX() + ", " + f.centreZ() + " (" + Director.compass(p.blockPosition(), at)
                + " of you) in " + (seconds >= 60 ? seconds / 60 + " min" : seconds + " s") + ". Your defence " + def + " against their " + str + ": " + odds;
        Director.title(p, "ATTACK WARNING", name + " in " + (seconds >= 60 ? seconds / 60 + " min" : seconds + " s"));
        say(p, text, ChatFormatting.RED);
        offer(p, source);
        for (ServerPlayer m : team(p, f)) { Director.title(m, "ATTACK WARNING", name + " at a site you share"); say(m, text, ChatFormatting.RED); }
        if (!test && hostWar(p, data, source, f)) say(p, "An attack on land in " + Nation.get(f.nation()).name() + " starts a war: " + name + " against " + Nation.get(f.nation()).name() + ".", ChatFormatting.GOLD);
        for (ThreatHooks.Alerts a : ThreatHooks.alerts) {
            long when = p.server.overworld().getGameTime() + seconds * 20L;
            a.warn(p, f, text, when);
            for (ServerPlayer m : team(p, f)) a.warn(m, f, text, when);
        }
        Director.sync(p, false);
    }
    private static void warnAgain(ServerPlayer p, ThreatData.Coming c, Facilities.Facility f, int secs) {
        Director.title(p, "ATTACK WARNING", Director.nameOf(c.source) + " in " + clock(secs));
        say(p, Director.nameOf(c.source) + " reaches your " + f.type().words + " at " + f.centreX() + ", " + f.centreZ() + " in " + clock(secs) + ".", ChatFormatting.RED);
        for (ServerPlayer m : team(p, f)) say(m, Director.nameOf(c.source) + " reaches the " + f.type().words + " you share at " + f.centreX() + ", " + f.centreZ() + " in " + clock(secs) + ".", ChatFormatting.RED);
        offer(p, c.source);
    }
    /** The other online members of this site. */
    static List<ServerPlayer> team(ServerPlayer p, Facilities.Facility f) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer m : p.server.getPlayerList().getPlayers()) if (m != p && f.member(m.getUUID())) out.add(m);
        return out;
    }
    private static void offer(ServerPlayer p, String source) {
        if (Director.peaceCost(p, source) <= 0) return;   // 043 war: a full war ends by treaty
        p.sendSystemMessage(button("[Pay them off: " + Money.fmt(Director.peaceCost(p, source)) + "]", "/indcthreat pay")
                .append(Component.literal(" or go there and fight.").withStyle(ChatFormatting.GRAY)));
    }

    /** A nation attacking land in another country: the two go to war (at most one war caused by players every 5 game days). */
    private static boolean hostWar(ServerPlayer p, ThreatData data, String source, Facilities.Facility f) {
        if (!WarConfig.wars() || Fac.get(source) != null || f.nation() == null || f.nation().equals(source) || Nation.get(f.nation()) == null) return false;
        long day = net.indcomplex.core.Days.of(p.server.overworld());
        if (day - data.lastPlayerWarDay < PLAYER_WAR_GAP_DAYS && day >= data.lastPlayerWarDay) return false;
        if (!Diplo.playerWar(p.server, source, f.nation())) return false;
        data.lastPlayerWarDay = day; data.setDirty();
        return true;
    }

    // ------------------------------------------------------------------ zero hour
    private static void attack(ServerPlayer p, ThreatData.P t, ThreatData.Coming c, Facilities.Facility f) {
        for (Raid r : Director.raids()) if (r.site != null) { c.warn = 30 * 20; return; }   // one attack on a site at a time on the server
        if (WarData.get(p.server).of(p.getUUID()).war != null) { c.warn = 0; return; }
        String off = Campaign.on() ? Campaign.callOff(p, t, c, f) : "";   // 043 war: both conditions again, now
        if (!off.isEmpty()) {
            Camp k = Campaign.camp(p);
            if (k != null) k.next = t.online + 30L * MINUTE;
            say(p, "The attack is called off. " + off, ChatFormatting.GREEN);
            done(p, t); Director.sync(p, false);
            return;
        }
        List<ServerPlayer> all = new ArrayList<>(team(p, f));
        all.add(p);
        boolean there = all.stream().anyMatch(m -> m.serverLevel() == m.server.overworld() && m.isAlive() && !m.isSpectator() && away(f, m.getX(), m.getZ()) <= NEAR);
        c.warn = 0;
        if (there && f.claim() != null && Director.startSite(p, c.source, f, c.strength > 0 ? c.strength : strength(f), objective(p, f), c.test)) return;
        byNumbers(p, t, c, f);
    }

    static void byNumbers(ServerPlayer p, ThreatData.P t, ThreatData.Coming c, Facilities.Facility f) {
        WarData war = WarData.get(p.server); WarData.P d = war.of(p.getUUID());
        String name = Director.nameOf(c.source);
        int def = defence(p, t, f, c.source), str = c.strength > 0 ? c.strength : strength(f), out = outcome(def, str);
        long now = p.server.overworld().getGameTime();
        d.lastRaid.put(c.source, now);
        if (!c.test) d.cooldown.put(c.source, now + (long) WarConfig.COOLDOWN_DAYS.get() * Director.DAY);
        if (out == 0) {
            d.wins++; Director.history(d, "Held: " + name + " at your " + f.type().words);
            say(p, name + " reached your " + f.type().words + " and was beaten off (your defence " + def + " against " + str + "). Nothing lost.", ChatFormatting.GREEN);
            beaten(p, c.source);
        } else {
            d.losses++;
            String cost = lost(p, f, c.source, out == 2);
            Director.history(d, "Lost: " + name + " at your " + f.type().words);
            Director.title(p, "Site raided", name);
            say(p, name + " broke into your " + f.type().words + " while you were away (your defence " + def + " against " + str + "). " + cost, ChatFormatting.RED);
            buttons(p);
        }
        for (ServerPlayer m : team(p, f)) say(m, name + (out == 0 ? " was beaten off at the " : " raided the ") + f.type().words + " you share.", out == 0 ? ChatFormatting.GREEN : ChatFormatting.RED);
        done(p, t);
        war.setDirty(); ThreatData.get(p.server).setDirty();
        Director.sync(p, false);
    }

    /** The attack is over and was beaten off: what the same group still holds comes back now. */
    static void beaten(ServerPlayer p, String source) {
        ThreatData data = ThreatData.get(p.server); ThreatData.P t = data.of(p.getUUID());
        Campaign.siteResult(p, source, true, t.coming == null ? null : site(p, t.coming.site));   // 043 war
        for (ThreatData.Held h : t.held) if (h.source.equals(source)) h.left = 0;
        returnGoods(p, t, true);
        done(p, t);
        data.setDirty();
    }
    /** No attack is coming any more; the next one is a full gap away. */
    static void done(ServerPlayer p, ThreatData.P t) {
        if (t.coming != null) clearAlerts(p, t.coming.site);
        t.coming = null; t.next = -1;
    }
    private static void forget(ServerPlayer p, ThreatData.P t) { done(p, t); Director.sync(p, false); }
    private static void clearAlerts(ServerPlayer p, String key) {
        Facilities.Facility f = site(p, key);
        if (f == null) return;
        for (ThreatHooks.Alerts a : ThreatHooks.alerts) { a.clear(p, f); for (ServerPlayer m : team(p, f)) a.clear(m, f); }
    }

    /** True when this attacker is on the way to (or at) one of the player's sites. */
    static boolean coming(ServerPlayer p, String source) {
        ThreatData.P t = ThreatData.get(p.server).players.get(p.getUUID());
        return t != null && t.coming != null && t.coming.source.equals(source);
    }
    static void paidOff(ServerPlayer p, String source) {
        ThreatData data = ThreatData.get(p.server); ThreatData.P t = data.of(p.getUUID());
        if (t.coming != null && t.coming.source.equals(source)) { done(p, t); data.setDirty(); }
    }
    static void loggedOut(ServerPlayer p, boolean fighting) {
        SESSION.remove(p.getUUID()); SITES.remove(p.getUUID()); SHARED.remove(p.getUUID());
        ThreatData data = ThreatData.get(p.server); ThreatData.P t = data.players.get(p.getUUID());
        Camp k = WarData.get(p.server).of(p.getUUID()).camp;
        if (fighting && t != null && t.coming != null && k != null && k.enemy.equals(t.coming.source) && Campaign.on() && ++k.paused < 3) { t.coming.warn = GRACE; WarData.get(p.server).setDirty(); data.setDirty(); return; }
        if (fighting && t != null && t.coming != null) { t.coming.warn = -1; data.setDirty(); }
    }

    static BlockPos objective(ServerPlayer p, Facilities.Facility f) {
        ServerLevel ow = p.server.overworld();
        for (long l : WarData.get(p.server).of(p.getUUID()).posts) {
            BlockPos q = BlockPos.of(l);
            if (f.contains(q.getX(), q.getZ())) return q;
        }
        BlockPos center = net.indcomplex.fort.CommandPlaces.target(p.server, p.getUUID(), q -> f.contains(q.getX(), q.getZ()));
        if (center != null) return center;
        for (BlockPos q : machines(p.server, f)) return q;
        int x = f.centreX(), z = f.centreZ();
        if (!f.contains(x, z)) { x = (f.claim().x0 + f.claim().x1) / 2; z = (f.claim().z0 + f.claim().z1) / 2; }
        ow.getChunk(x >> 4, z >> 4);
        return new BlockPos(x, ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    private static List<BlockPos> machines(MinecraftServer s, Facilities.Facility f) {
        List<BlockPos> out = new ArrayList<>();
        String dim = s.overworld().dimension().location().toString();
        for (ShopRegistry.Rec r : ShopRegistry.get(s).recs.values())
            if (r.dim.equals(dim) && f.contains(r.pos.getX(), r.pos.getZ())) out.add(r.pos);
        return out;
    }

    // ------------------------------------------------------------------ losses
    static long budget(long worth) { return Math.max(0, Math.min(CAP, worth / 50)); }
    static long repairPrice(long machinePrice) { return Math.max(1, Math.round(machinePrice * 0.02)); }
    static long buyBack(long unit, int count) { return unit <= 0 ? 0 : Math.max(1, Math.round(unit * (double) count * 0.2)); }

    /** Damage machines and take goods. Returns the sentence about what it cost. No money is taken, nothing is destroyed. */
    static String lost(ServerPlayer p, Facilities.Facility f, String source, boolean full) {
        MinecraftServer s = p.server;
        ThreatData data = ThreatData.get(s); ThreatData.P t = data.of(p.getUUID());
        boolean country = Campaign.on() && Campaign.country(source);   // 043 war: a country breaks machines, it never takes goods or money
        if (country) Campaign.siteResult(p, source, false, f);
        if (country && !WarConfig.countryDamage()) return "Nothing is broken: damage by countries is switched off here.";
        long left = budget(f.worth());
        List<BlockPos> all = machines(s, f);
        Collections.shuffle(all, RNG);
        int hurt = 0, max = full ? 3 : 1;
        ShopRegistry reg = ShopRegistry.get(s);
        String dim = s.overworld().dimension().location().toString();
        for (BlockPos q : all) {
            if (hurt >= max || left <= 0) break;
            if (data.damagedAt(q.asLong()) != null) continue;
            ShopRegistry.Rec rec = reg.recs.get(dim + "|" + q.asLong());
            if (rec == null) continue;
            ThreatData.Damage x = new ThreatData.Damage();
            x.price = Math.min(left, repairPrice(net.indcomplex.machine.ListPaid.worth(rec.snap.getString("typeId"), rec.snap.getLong("listPaid"), Prices.base(Prices.ind(rec.snap.getString("typeId"))))));
            x.left = SELF_REPAIR; x.name = rec.snap.getString("type");
            left -= x.price;
            t.damaged.put(q.asLong(), x);
            hurt++;
        }
        if (country) { data.setDirty(); return hurt == 0 ? "No machine was hit." : hurt + (hurt == 1 ? " machine is" : " machines are") + " out of order (repair it, or it mends itself after 60 minutes of play). No goods and no money are lost."; }
        // containers in the chunks that hold the machines (and the middle of the site): at most nine chunks are touched
        Set<Long> chunks = new LinkedHashSet<>();
        chunks.add(ChunkPos.asLong(f.centreX() >> 4, f.centreZ() >> 4));
        for (BlockPos q : all) { if (chunks.size() >= 9) break; chunks.add(ChunkPos.asLong(q.getX() >> 4, q.getZ() >> 4)); }
        List<BlockEntity> boxes = new ArrayList<>();
        for (long c : chunks)
            for (BlockEntity be : s.overworld().getChunk(ChunkPos.getX(c), ChunkPos.getZ(c)).getBlockEntities().values())
                if (be instanceof Container && f.contains(be.getBlockPos().getX(), be.getBlockPos().getZ())) boxes.add(be);
        long items = 0;
        for (BlockEntity be : boxes) { Container c = (Container) be; for (int i = 0; i < c.getContainerSize(); i++) items += c.getItem(i).getCount(); }
        int most = items == 0 ? 0 : (int) Math.max(1, items / 20);
        int taken = take(t, boxes, source, full ? 3 : 1, most, left);
        data.setDirty();
        if (hurt == 0 && taken == 0) return "They found nothing to damage or take.";
        return (hurt > 0 ? hurt + (hurt == 1 ? " machine is" : " machines are") + " damaged (repair it, or it mends itself after 60 minutes of play). " : "")
                + (taken > 0 ? "They carried off " + taken + (taken == 1 ? " item" : " items") + ": buy them back, or the police return them after 3 hours of play." : "");
    }

    /**
     * Move up to 'stacks' stacks of at most 16 (and at most 'most' items together) out of the containers into the held list,
     * as far as their buy back price fits into 'money' (less than 0 = no price limit). Each item is in one place at all times.
     */
    static int take(ThreatData.P t, List<BlockEntity> boxes, String source, int stacks, int most, long money) {
        int taken = 0, done = 0;
        Collections.shuffle(boxes, RNG);
        for (BlockEntity be : boxes) {
            Container c = (Container) be;
            for (int i = 0; i < c.getContainerSize() && done < stacks && taken < most; i++) {
                ItemStack there = c.getItem(i);
                if (there.isEmpty()) continue;
                long unit = net.indcomplex.machine.ListPaid.base(there, Prices.base(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(there.getItem()).toString()));
                int n = Math.min(Math.min(16, there.getCount()), most - taken);
                if (money >= 0) while (n > 0 && buyBack(unit, n) > money) n--;
                if (n <= 0) continue;
                ItemStack got = c.removeItem(i, n);
                if (got.isEmpty()) continue;
                ThreatData.Held h = new ThreatData.Held();
                h.stack = got; h.source = source; h.price = buyBack(unit, got.getCount()); h.left = HOLD_TICKS;
                t.held.add(h);
                if (money >= 0) money -= h.price;
                taken += got.getCount(); done++;
                be.setChanged();
            }
        }
        return taken;
    }

    /** Lost War Room raids (war/Director): the same "held, not deleted" instead of items gone for good. */
    static int holdFromObjective(Raid r) {
        ThreatData data = ThreatData.get(r.level.getServer()); ThreatData.P t = data.of(r.owner);
        List<BlockEntity> boxes = new ArrayList<>();
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            var chunk = r.level.getChunkSource().getChunkNow((r.objective.getX() >> 4) + a, (r.objective.getZ() >> 4) + b);
            if (chunk == null) continue;
            for (BlockEntity be : chunk.getBlockEntities().values())
                if (be instanceof Container && Compounds.ownTerritory(r.level, be.getBlockPos(), r.owner)) boxes.add(be);
        }
        int n = take(t, boxes, r.source, 3, 48, -1);
        data.setDirty();
        return n;
    }

    // ------------------------------------------------------------------ getting it back
    /** Whole stack or nothing: a full inventory never drops it on the ground. */
    private static boolean hand(ServerPlayer p, ItemStack stack) {
        var inv = p.getInventory();
        int room = 0;
        for (ItemStack s : inv.items) {
            if (s.isEmpty()) room += stack.getMaxStackSize();
            else if (ItemStack.isSameItemSameComponents(s, stack)) room += Math.max(0, s.getMaxStackSize() - s.getCount());
        }
        return room >= stack.getCount() && inv.add(stack.copy());
    }

    /** The police bring back what is due. Waits for room in the inventory. */
    private static void returnGoods(ServerPlayer p, ThreatData.P t, boolean now) {
        if (!p.isAlive()) return;
        int back = 0;
        for (Iterator<ThreatData.Held> it = t.held.iterator(); it.hasNext(); ) {
            ThreatData.Held h = it.next();
            if (h.left > 0 && !now) h.left = Math.max(0, h.left - STEP);
            if (h.left > 0 || h.stack.isEmpty() || p.isSpectator() || !hand(p, h.stack)) continue;
            back += h.stack.getCount();
            it.remove();
        }
        if (back > 0) { say(p, "The police returned " + back + " stolen " + (back == 1 ? "item" : "items") + " to you.", ChatFormatting.GREEN); ThreatData.get(p.server).setDirty(); }
    }

    static String buy(ServerPlayer p) {
        ThreatData data = ThreatData.get(p.server); ThreatData.P t = data.players.get(p.getUUID());
        if (t == null || t.held.isEmpty()) return "Nobody is holding any of your goods.";
        int got = 0, kept = 0; long paid = 0;
        for (Iterator<ThreatData.Held> it = t.held.iterator(); it.hasNext(); ) {
            ThreatData.Held h = it.next();
            if (h.stack.isEmpty()) continue;
            if (!fits(p, h.stack) || h.price > 0 && !Bank.charge(p, h.price, "Goods bought back")) { kept++; continue; }
            if (!hand(p, h.stack)) { Bank.deposit(p, h.price, "Goods not handed over"); kept++; continue; }
            got += h.stack.getCount(); paid += h.price;
            it.remove();
        }
        data.setDirty();
        return "Bought back " + got + (got == 1 ? " item" : " items") + " for " + Money.fmt(paid) + "."
                + (kept > 0 ? " " + kept + " stacks are still held: make room or bring more money." : "");
    }
    private static boolean fits(ServerPlayer p, ItemStack stack) {
        int room = 0;
        for (ItemStack s : p.getInventory().items) {
            if (s.isEmpty()) room += stack.getMaxStackSize();
            else if (ItemStack.isSameItemSameComponents(s, stack)) room += Math.max(0, s.getMaxStackSize() - s.getCount());
        }
        return room >= stack.getCount();
    }

    private static boolean mayRepair(ServerPlayer p, ThreatData.P owner, long pos) {
        if (owner == ThreatData.get(p.server).players.get(p.getUUID())) return true;
        BlockPos q = BlockPos.of(pos);
        Claim c = PropertyData.get(p.server.overworld()).claimAt(q.getX(), q.getZ());
        return c != null && c.isMember(p.getUUID());
    }
    static List<ThreatHooks.Broken> broken(ServerPlayer p) {
        List<ThreatHooks.Broken> out = new ArrayList<>();
        for (ThreatData.P t : ThreatData.get(p.server).players.values())
            t.damaged.forEach((pos, x) -> { if (mayRepair(p, t, pos)) out.add(new ThreatHooks.Broken(BlockPos.of(pos), x.name, x.price)); });
        return out;
    }
    /** "" = repaired, else why not. */
    static String repair(ServerPlayer p, long pos) {
        ThreatData data = ThreatData.get(p.server); ThreatData.P t = data.damagedAt(pos);
        if (t == null || !mayRepair(p, t, pos)) return "Nothing to repair there.";
        ThreatData.Damage x = t.damaged.get(pos);
        if (!Bank.charge(p, x.price, "Repair: " + x.name)) return "The repair costs " + Money.fmt(x.price) + ". You can't afford it.";
        t.damaged.remove(pos); data.setDirty();
        Campaign.repaired(p, x.price);   // 043 war
        return "";
    }
    static String repairAll(ServerPlayer p) {
        List<ThreatHooks.Broken> list = broken(p);
        if (list.isEmpty()) return "No machine is damaged.";
        int n = 0; long paid = 0; String why = "";
        for (ThreatHooks.Broken b : list) {
            String no = repair(p, b.pos().asLong());
            if (no.isEmpty()) { n++; paid += b.price(); } else why = " " + no;
        }
        return "Repaired " + n + (n == 1 ? " machine" : " machines") + " for " + Money.fmt(paid) + "." + why;
    }

    /** Package helper for atomic one-button repair in Repair.repairEverything (payment already taken). */
    static int clearRepaired(MinecraftServer s, List<BlockPos> positions) {
        ThreatData data = ThreatData.get(s);
        int cleared = 0;
        for (BlockPos p : positions) {
            ThreatData.P owner = data.damagedAt(p.asLong());
            if (owner != null && owner.damaged.remove(p.asLong()) != null) cleared++;
        }
        if (cleared > 0) data.setDirty();
        return cleared;
    }

    private static void selfRepair(ServerPlayer p, ThreatData.P t) {
        if (t.damaged.isEmpty()) return;
        ServerLevel ow = p.server.overworld();
        for (Iterator<Map.Entry<Long, ThreatData.Damage>> it = t.damaged.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            BlockPos q = BlockPos.of(e.getKey());
            if (net.indcomplex.core.ChunkGate.has(ow, q)) {
                BlockEntity be = ow.getBlockEntity(q);
                boolean ok = e.getValue().chest ? be instanceof Container : be instanceof ProductionMachineBlockEntity;
                if (!ok) { it.remove(); continue; }
            }
            e.getValue().left -= STEP;
            if (e.getValue().left <= 0) { say(p, "Your " + e.getValue().name + " is mended and running again.", ChatFormatting.GREEN); it.remove(); }
        }
    }

    // ------------------------------------------------------------------ War Room
    /** Extra fields of the War Room state (war/Director.sync). */
    static void sync(ServerPlayer p, CompoundTag tag) {
        ThreatData.P t = ThreatData.get(p.server).players.get(p.getUUID());
        String incoming = "";
        ListTag held = new ListTag(), dmg = new ListTag();
        long back = 0, fix = 0;
        if (t != null && t.coming != null && t.coming.warn > 0) {
            Facilities.Facility f = site(p, t.coming.site);
            if (f != null) incoming = Director.nameOf(t.coming.source) + " reaches your " + f.type().words + " in " + clock(t.coming.warn / 20);
        }
        if (t != null) for (ThreatData.Held h : t.held) {
            if (h.stack.isEmpty()) continue;
            CompoundTag c = new CompoundTag();
            c.putString("n", h.stack.getHoverName().getString()); c.putInt("c", h.stack.getCount()); c.putLong("price", h.price); c.putLong("left", h.left / 20);
            held.add(c); back += h.price;
        }
        for (ThreatHooks.Broken b : broken(p)) {
            CompoundTag c = new CompoundTag();
            c.putLong("pos", b.pos().asLong()); c.putString("n", b.name()); c.putLong("price", b.price());
            dmg.add(c); fix += b.price();
        }
        tag.putString("incoming", incoming);
        tag.put("held", held); tag.putLong("heldPrice", back);
        tag.put("broken", dmg); tag.putLong("brokenPrice", fix);
    }

    // ------------------------------------------------------------------ chat and commands
    private static void say(ServerPlayer p, String msg, ChatFormatting c) { Director.say(p, msg, c); }
    private static MutableComponent button(String label, String command) {
        return Component.literal(label).withStyle(s -> s.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }
    /** The clickable offers for what is damaged or held right now. */
    static void buttons(ServerPlayer p) {
        ThreatData.P t = ThreatData.get(p.server).players.get(p.getUUID());
        long back = 0, fix = 0;
        if (t != null) for (ThreatData.Held h : t.held) back += h.price;
        List<ThreatHooks.Broken> dmg = broken(p);
        for (ThreatHooks.Broken b : dmg) fix += b.price();
        if (!dmg.isEmpty()) p.sendSystemMessage(button("[Repair the machines: " + Money.fmt(fix) + "]", "/indcthreat repair"));
        if (t != null && !t.held.isEmpty()) p.sendSystemMessage(button("[Buy the goods back: " + Money.fmt(back) + "]", "/indcthreat buy"));
    }
    static String clock(int secs) { return secs / 60 + ":" + String.format("%02d", secs % 60); }

    private static String status(ServerPlayer p) {
        ThreatData.P t = ThreatData.get(p.server).players.get(p.getUUID());
        CompoundTag tag = new CompoundTag();
        sync(p, tag);
        String in = tag.getString("incoming");
        return (in.isEmpty() ? "No attack is on the way." : in + ".") + " Damaged machines: " + broken(p).size()
                + ". Held stacks: " + (t == null ? 0 : t.held.size()) + ".";
    }

    /** /indcthreat for every player; "/indc war threat ..." (operators) is added by WarCommands. */
    static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcthreat")
                .executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); say(p, status(p), ChatFormatting.GOLD); buttons(p); return 1; })
                .then(Commands.literal("pay").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    ThreatData.P t = ThreatData.get(p.server).players.get(p.getUUID());
                    if (t == null || t.coming == null) say(p, "No attack is on the way.", ChatFormatting.GOLD);
                    else Director.act(p, "peace", t.coming.source);
                    return 1;
                }))
                .then(Commands.literal("repair").executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); say(p, repairAll(p), ChatFormatting.GOLD); Director.sync(p, false); return 1; }))
                .then(Commands.literal("buy").executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); say(p, buy(p), ChatFormatting.GOLD); Director.sync(p, false); return 1; })));
    }

    /** /indc war threat now [source] | status */
    static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> admin() {
        return Commands.literal("threat")
                .then(Commands.literal("status").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    ThreatData.P t = ThreatData.get(p.server).of(p.getUUID());
                    StringBuilder b = new StringBuilder("[war] threat online=" + t.online / MINUTE + "min next=" + (t.next < 0 ? "-" : (t.next - t.online) / MINUTE + "min") + " " + status(p));
                    for (Facilities.Facility f : sites(p, true)) b.append(" | ").append(f.type().words).append(' ').append(f.centreX()).append(',').append(f.centreZ())
                            .append(" worth=").append(f.worth()).append(" machines=").append(f.machines()).append(" strength=").append(strength(f)).append(" defence=").append(defence(p, t, f, ""));
                    com.mojang.logging.LogUtils.getLogger().info(b.toString());
                    c.getSource().sendSuccess(() -> Component.literal(b.toString()), false);
                    return 1;
                }))
                .then(Commands.literal("now").executes(c -> now(c.getSource().getPlayerOrException(), "black_ledger"))
                        .then(Commands.argument("source", StringArgumentType.word())
                                .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Director.sources(), b))
                                .executes(c -> now(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "source")))));
    }
    /** Operator test: a 60 s warning for one of the player's sites, however small. Otherwise a real attack. */
    static int now(ServerPlayer p, String source) {
        if (!attacksOn()) { say(p, "Attacks are switched off on this server.", ChatFormatting.RED); return 0; }
        if (Director.kindOf(source) == null) { say(p, "Unknown source: " + source, ChatFormatting.RED); return 0; }
        if (Director.raid(p.getUUID()) != null) { say(p, "A raid is already running.", ChatFormatting.RED); return 0; }
        List<Facilities.Facility> mine = new ArrayList<>(sites(p, true));
        if (mine.isEmpty()) { say(p, "You have no site: land you own with a production machine on it.", ChatFormatting.RED); return 0; }
        mine.sort(Comparator.comparingDouble(f -> away(f, p.getX(), p.getZ())));
        ThreatData data = ThreatData.get(p.server); ThreatData.P t = data.of(p.getUUID());
        if (!SESSION.containsKey(p.getUUID())) SESSION.put(p.getUUID(), t.online);
        snapshot(p, data, t);
        warn(p, data, t, source, mine.get(0), 60, true);
        return 1;
    }
}
