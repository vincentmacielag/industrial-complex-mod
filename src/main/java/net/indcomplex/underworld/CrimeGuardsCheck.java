/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.underworld;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.crime.CrimeEntities;
import net.indcomplex.crime.Insurgent;
import net.indcomplex.factions.Factions;
import net.indcomplex.factions.Nation;
import net.indcomplex.factions.Soldier;
import net.indcomplex.law.LawEntities;
import net.indcomplex.rail.Rail;
import net.indcomplex.rules.Rules;
import net.indcomplex.security.Alarms;
import net.indcomplex.security.LooseGuards;
import net.indcomplex.security.SecurityGuard;
import net.indcomplex.security.Wanted;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/** /indc check crimeguards: who costs nation standing when they kill you or die by you, and old hideout guards changing over. */
final class CrimeGuardsCheck {
    private CrimeGuardsCheck() {}
    private static final String N = "verdant";

    static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        BlockPos at = lv.getSharedSpawnPos().offset(3000, 0, 3000);
        int cx = at.getX() >> 4, cz = at.getZ() >> 4;
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) lv.setChunkForced(cx + x, cz + z, true);
        r.after(100, () -> {
            BlockPos p = new BlockPos(at.getX(), lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()), at.getZ());
            UwData d = UwData.get(r.server);
            UwData.Site site = new UwData.Site();
            site.id = 987654; site.faction = "castellan"; site.radius = 9; site.centre = p.asLong(); site.guards = 1;
            d.sites.add(site);
            // an older world's hideout guard: the company guard with a site tag, saved and loaded again
            SecurityGuard old = (SecurityGuard) LooseGuards.spawn(lv, p.offset(0, 0, 3), "stash");
            old.addTag(Underworld.tag(site));
            CompoundTag save = new CompoundTag();
            old.save(save);
            UUID id = old.getUUID();
            r.check("old guard is saved with no group", !old.getPersistentData().contains(Gang.KEY));
            old.discard();
            r.after(10, () -> {
                lv.addFreshEntity(EntityType.loadEntityRecursive(save, lv, e -> e));
                r.after(10, () -> {
                    List<SecurityGuard> have = Underworld.guards(lv, site);
                    r.check("old guard: still one guard after loading", have.size() == 1, have.size());
                    SecurityGuard g = have.isEmpty() ? null : have.get(0);
                    r.check("old guard: same entity, now Castellan by name", g != null && g.getUUID().equals(id) && "castellan".equals(g.getPersistentData().getString(Gang.KEY))
                            && g.getName().getString().contains("Castellan"), g == null ? "none" : g.getName().getString());
                    r.check("old guard: Castellan clothes", g != null && "gang_castellan".equals(g.getPersistentData().getString("ppl_j")));
                    Underworld.spawnGuards(lv, site, List.of(p.offset(2, 0, 3)));
                    r.check("old guard: the site adds no second one", Underworld.guards(lv, site).size() == 1);
                    // a player's hired guard and a gang guard that hit each other keep fighting with their own AI
                    SecurityGuard mine = SecurityGuard.create(lv, p.offset(14, 0, 0), UUID.randomUUID(), "home");
                    SecurityGuard foe = gangGuard(lv, p.offset(14, 0, 6), "castellan");
                    mine.hurt(lv.damageSources().mobAttack(foe), 1);
                    foe.hurt(lv.damageSources().mobAttack(mine), 1);
                    mine.invulnerableTime = 0; foe.invulnerableTime = 0;
                    float mh = mine.getHealth(), fh = foe.getHealth();
                    r.after(80, () -> {
                    r.check("hired guard fights a gang guard", foe.getHealth() < fh, fh + " -> " + foe.getHealth());
                    r.check("gang guard fights a hired guard back", mine.getHealth() < mh, mh + " -> " + mine.getHealth());
                    mine.discard(); foe.discard();
                    try { fight(r, lv, p, site); }
                    finally {
                        d.sites.remove(site); d.setDirty();
                        for (Entity e : lv.getEntities((Entity) null, new AABB(p).inflate(40), e -> !(e instanceof ServerPlayer))) e.discard();
                        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) lv.setChunkForced(cx + x, cz + z, false);
                        r.done();
                    }
                    });
                });
            });
        });
    }

    private static Map<String, Integer> standings(ServerPlayer p) {
        Map<String, Integer> m = new TreeMap<>();
        for (Nation n : Nation.list()) m.put(n.id(), Hooks.standing.get(p, n.id()));
        return m;
    }

    private static <T extends Entity> T place(ServerLevel lv, T e, BlockPos p) {
        e.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
        lv.addFreshEntity(e);
        return e;
    }
    private static SecurityGuard gangGuard(ServerLevel lv, BlockPos p, String f) {
        SecurityGuard g = (SecurityGuard) LooseGuards.spawn(lv, p, "stash");
        Gang.join(g, f);
        return g;
    }
    private static Insurgent insurgent(ServerLevel lv, BlockPos p, String f) {
        Insurgent i = CrimeEntities.INSURGENT.get().create(lv);
        i.setup(f, "raider", p);
        return place(lv, i, p);
    }
    private static Soldier soldier(ServerLevel lv, BlockPos p, String gang) {
        Soldier s = Factions.SOLDIER.get().create(lv);
        s.setup(N, "patrol", p, List.of(p), -1);
        if (gang != null) Gang.join(s, gang);
        return place(lv, s, p);
    }

    private static void fight(Checks.Report r, ServerLevel lv, BlockPos p, UwData.Site site) {
        ServerPlayer fp = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("crimeguards".getBytes()), "[crimeguards]"));
        fp.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
        Wanted.clear(fp); Alarms.forget(fp);
        var oldNationAt = Hooks.nationAt;
        Hooks.nationAt = (l, q) -> N;   // every spot here is that nation's land
        try {
            Map<String, LivingEntity> crooks = new LinkedHashMap<>();
            int i = 0;
            for (String f : Fac.ids()) crooks.put(Fac.get(f).name() + " guard", gangGuard(lv, p.offset(-9 + 3 * i++, 0, -4), f));
            crooks.put("Dust insurgent", insurgent(lv, p.offset(-6, 0, -7), Insurgent.DUST));
            crooks.put("Syndicate thug", insurgent(lv, p.offset(-3, 0, -7), Insurgent.SYNDICATE));
            crooks.put("rail bandit", place(lv, Rail.BANDIT.get().create(lv), p.offset(0, 0, -7)));
            crooks.put("war gunman of a gang", soldier(lv, p.offset(3, 0, -7), "castellan"));
            SecurityGuard company = (SecurityGuard) LooseGuards.spawn(lv, p.offset(6, 0, 0), "shop");
            SecurityGuard hired = SecurityGuard.create(lv, p.offset(-6, 0, 0), UUID.randomUUID(), "home");
            Soldier real = soldier(lv, p.offset(8, 0, -7), null);

            for (var c : crooks.entrySet()) deathCost(r, lv, fp, c.getValue(), c.getKey(), 0);
            deathCost(r, lv, fp, company, "company guard", 0);
            deathCost(r, lv, fp, hired, "hired guard", 0);
            deathCost(r, lv, fp, place(lv, EntityType.WOLF.create(lv), p), "wild animal", 0);
            deathCost(r, lv, fp, place(lv, EntityType.ZOMBIE.create(lv), p), "monster", 0);
            deathCost(r, lv, fp, net.indcomplex.vehicles.Vehicles.PICKUP.get().create(lv), "vehicle", 0);
            int loss = net.indcomplex.rules.RulesConfig.deathLoss();
            deathCost(r, lv, fp, real, "soldier", loss);
            deathCost(r, lv, fp, LawEntities.OFFICER.get().create(lv), "police officer", loss);

            for (var c : crooks.entrySet()) {
                Map<String, Integer> before = standings(fp);
                c.getValue().hurt(lv.damageSources().playerAttack(fp), 1);
                c.getValue().invulnerableTime = 0;
                boolean realCalm = real.getTarget() != fp;
                c.getValue().hurt(lv.damageSources().playerAttack(fp), 10000);
                r.check("kill " + c.getKey() + ": died", !c.getValue().isAlive());
                r.check("kill " + c.getKey() + ": no nation standing, stars or alarm", before.equals(standings(fp)) && Wanted.level(fp) == 0 && Alarms.alertUntil(fp) == 0,
                        "stars " + Wanted.level(fp) + " " + before + " -> " + standings(fp));
                r.check("kill " + c.getKey() + ": company guard and soldier stay calm", realCalm && real.getTarget() != fp && !company.isHostileTo(fp));
            }
            SecurityGuard inDen = gangGuard(lv, p.offset(0, 0, 2), "castellan");
            Alarms.raise(lv, p, fp, 40, true, 2);
            r.check("alarm in a gang site: no stars, the gang turns, the company guard does not", Wanted.level(fp) == 0 && inDen.isHostileTo(fp) && !company.isHostileTo(fp));

            // what still counts
            company.hurt(lv.damageSources().playerAttack(fp), 1);
            r.check("hurting a company guard still raises stars", Wanted.level(fp) > 0);
            Map<String, Integer> before = standings(fp);
            real.hurt(lv.damageSources().playerAttack(fp), 10000);
            r.check("killing a soldier still costs standing", standings(fp).get(N) < before.get(N), before.get(N) + " -> " + standings(fp).get(N));
        } finally {
            Hooks.nationAt = oldNationAt;
            Wanted.clear(fp); Alarms.forget(fp);
        }
    }

    private static void deathCost(Checks.Report r, ServerLevel lv, ServerPlayer fp, Entity killer, String who, int loss) {
        Map<String, Integer> want = standings(fp);
        if (loss > 0) want.merge(N, -loss, Integer::sum);
        Rules.standingLoss(fp, lv, new DamageSource(lv.damageSources().generic().typeHolder(), killer));
        r.check("killed by " + who + ": " + (loss > 0 ? N + " -" + loss : "no nation standing"), want.equals(standings(fp)), want + " got " + standings(fp));
    }
}
