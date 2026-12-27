/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.business.BizData;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Jobs;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Days;
import net.indcomplex.defense.Defense;
import net.indcomplex.economy.EconData;
import net.indcomplex.fort.FortData;
import net.indcomplex.fort.FortGrid;
import net.indcomplex.fort.FortOrders;
import net.indcomplex.fortify.Emplaced;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.garrison.GarrisonNet;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.garrison.HiredGuard;
import net.indcomplex.hq.Outcome;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.sentry.Sentry;
import net.indcomplex.sentry.SentryBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** "/indc check basespots": weapons and sentries on designated spots, with real buildings, money, a company, other people's land and an unloaded site. */
public final class MountsCheck {
    private MountsCheck() {}
    private static final UUID ID = new UUID(0x0420L, 11), OTHER = new UUID(0x0420L, 12);
    private static final String FIRM = "basespots-check";
    private static final int AT = 32000, RICH = 5_000_000;

    public static void register() { Checks.add("basespots", r -> new Run(r).start()); }

    private static final class Run {
        final Checks.Report r;
        final ServerLevel lv;
        final PropertyData pd;
        final BizData bd;
        final EconData ed;
        final BaseData d;
        final ConstructData cd;
        final FakePlayer p, q;
        final BizData.Biz firm = new BizData.Biz();
        final Claim home, other, far;
        String bunker, fort, farGun;
        long firmPaid;
        HiredGuard guard;
        BlockPos crewed;

        Run(Checks.Report r) {
            this.r = r; lv = r.server.overworld(); pd = PropertyData.get(lv); bd = BizData.get(r.server); ed = EconData.get(r.server); d = BaseData.get(r.server); cd = ConstructData.get(lv);
            p = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(ID, "BaseSpots")); q = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(OTHER, "BaseStranger"));
            home = claim(-4201, AT, AT, 96, ID); other = claim(-4202, AT + 160, AT, 64, OTHER); far = claim(-4203, AT + 1600, AT, 48, ID);
        }
        Claim claim(int id, int x, int z, int size, UUID owner) {
            Claim c = new Claim(Claim.Kind.DEED, id);
            c.x0 = x; c.z0 = z; c.x1 = x + size - 1; c.z1 = z + size - 1; c.owner = owner; c.ownerName = "check"; c.key = "basespots" + id;
            return c;
        }
        void force(Claim c, boolean on) { for (int x = c.x0 - 16 >> 4; x <= c.x1 + 16 >> 4; x++) for (int z = c.z0 - 16 >> 4; z <= c.z1 + 16 >> 4; z++) lv.setChunkForced(x, z, on); }
        void cash(long v) { ed.add(ID, v - ed.balance(ID), "check", 0); }
        long cash() { return ed.balance(ID); }
        GuardSites.Site site(Claim c) { return GuardSites.at(r.server, ID, new BlockPos((c.x0 + c.x1) / 2, 0, (c.z0 + c.z1) / 2)); }
        Outcome act(ServerPlayer who, GuardSites.Site s, String a, String key, Weapon w, boolean load, long price) {
            CompoundTag t = new CompoundTag();
            t.putString("spot", key); t.putString("weapon", w == null ? "" : w.name()); t.putBoolean("load", load); t.putLong("price", price);
            return Mounts.act(who, s, a, t);
        }
        long price(Weapon w, boolean load) { long day = Days.of(lv); return w.price(day) + (load ? w.loadPrice(day) : 0); }
        Emplaced gun(BlockPos at) { for (Emplaced e : lv.getEntitiesOfClass(Emplaced.class, new AABB(at))) if (e.isAlive()) return e; return null; }
        CompoundTag row(GuardSites.Site s, BaseSpot x) {
            CompoundTag t = new CompoundTag(), c = new CompoundTag();
            ListTag l = new ListTag();
            c.putString("key", x.key()); l.add(c); t.put("spots", l);
            Mounts.view(p, s, List.of(x), t);
            return c;
        }
        int have(Item it) { int n = 0; for (ItemStack s : p.getInventory().items) if (s.is(it)) n += s.getCount(); return n; }
        Item item(String path) { return BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", path)); }

        void start() {
            if (!r.check("the lane is on", MilBase.on())) { r.done(); return; }
            pd.deeds.add(home); pd.deeds.add(other); pd.deeds.add(far);
            firm.id = FIRM; firm.name = "Base Spots Check"; firm.balance = RICH; firm.members.put(ID, BizData.OWNER);
            bd.biz.put(FIRM, firm);
            force(home, true); force(other, true); force(far, true);
            r.after(80, () -> guarded(this::first));
        }
        void guarded(Runnable x) {
            try { x.run(); } catch (Throwable e) { r.check("ran without an error", false, e + " at " + (e.getStackTrace().length > 0 ? e.getStackTrace()[0] : "")); clean(); }
        }

        void first() {
            p.setPos(home.x0 + 30, -60, home.z0 + 30);
            p.getInventory().clearContent();
            cash(RICH);
            var tower = Jobs.order(p, "bastion_works", "watchtower", 0, 0, 0, home.x0 + 16, home.z0 + 16, true, true);
            if (!r.check("a watchtower stands", tower.error() == null, tower.error())) { clean(); return; }
            GuardSites.Site s = site(home);
            String key = Mounts.key(tower.site());
            BaseSpot g = BaseSpots.find(r.server, s, key + "/gun"), roof = BaseSpots.find(r.server, s, key + "/roof");
            if (!r.check("it has a gun mount and a roof sentry spot", g != null && roof != null)) { clean(); return; }
            r.check("both show as free", row(s, g).getString("state").equals("free") && row(s, roof).getString("state").equals("free"), row(s, g) + " " + row(s, roof));

            // money
            Weapon w = Weapon.MG50;
            long sum = price(w, true);
            cash(100);
            Outcome o = act(p, s, "mount.buy", g.key(), w, true, sum);
            r.check("too little money: refused, nothing taken, nothing there", !o.ok() && cash() == 100 && d.mounts.get(g.key()) == null && gun(g.at()) == null, o.say());
            cash(RICH);
            o = act(p, s, "mount.buy", g.key(), w, true, sum - 1);
            r.check("another price than shown: refused, nothing taken", !o.ok() && cash() == RICH, o.say());
            o = act(p, s, "mount.buy", g.key(), Weapon.SENTRY_LIGHT, false, price(Weapon.SENTRY_LIGHT, false));
            r.check("a sentry does not go on a gun mount", !o.ok() && cash() == RICH, o.say());
            o = act(p, s, "mount.buy", g.key(), w, true, sum);
            Emplaced e = gun(g.at());
            r.check("the gun is bought for $" + sum + " and stands at once: his, loaded, facing out", o.ok() && cash() == RICH - sum && e != null && ID.equals(e.owner()) && e.ammo() == e.per(item(w.ammo)) * w.load
                    && Math.abs(net.minecraft.util.Mth.wrapDegrees(e.getYRot() - g.facing().toYRot())) < 1 && e.raised() && e.blockPosition().equals(g.at()), o.say() + " " + cash() + " " + (e == null ? "no gun" : e.ammo() + " " + e.getYRot()));
            r.check("a gunner can be sent to it", g.at().equals(Mounts.gunAt(r.server, g)));

            // twice
            o = act(p, s, "mount.buy", g.key(), w, true, sum);
            r.check("buying twice: refused, one gun, paid once", !o.ok() && cash() == RICH - sum && lv.getEntitiesOfClass(Emplaced.class, new AABB(g.at())).size() == 1, o.say());
            o = act(p, s, "mount.cancel", g.key(), null, false, 0);
            r.check("what stands is not paid back in money", !o.ok() && cash() == RICH - sum && d.mounts.containsKey(g.key()), o.say());
            o = act(q, s, "mount.remove", g.key(), null, false, 0);
            r.check("a stranger cannot take it down", !o.ok() && gun(g.at()) != null, o.say());
            o = act(p, s, "mount.remove", g.key(), null, false, 0);
            ItemStack back = ItemStack.EMPTY;
            for (ItemStack x : p.getInventory().items) if (x.is(item(w.item))) back = x;
            r.check("removed: the gun comes back as an item with its rounds, no money", o.ok() && gun(g.at()) == null && !d.mounts.containsKey(g.key()) && cash() == RICH - sum && back.getOrDefault(Defense.MAG.get(), 0) == 1000, o.say() + " " + back);

            lv.setBlock(roof.at(), Blocks.STONE.defaultBlockState(), 3);
            long m0 = cash();
            o = act(p, s, "mount.buy", roof.key(), Weapon.SENTRY_LIGHT, true, price(Weapon.SENTRY_LIGHT, true));
            r.check("a block on the spot: refused, block and money stay", !o.ok() && o.say().startsWith(Mounts.BLOCKED) && lv.getBlockState(roof.at()).is(Blocks.STONE) && cash() == m0, o.say());
            lv.removeBlock(roof.at(), false);

            // every kind once
            List<String> bad = new ArrayList<>();
            long m5 = cash();
            o = act(p, s, "mount.buy", roof.key(), Weapon.SENTRY_5IN, true, price(Weapon.SENTRY_5IN, true));
            r.check("the 5-inch turret on a tower roof with too little room: refused, nothing paid", !o.ok() && o.say().contains("room") && cash() == m5 && lv.getBlockState(roof.at()).isAir(), o.say());
            for (Weapon k : Weapon.values()) if (k != Weapon.NONE && k != Weapon.SENTRY_5IN) {
                p.getInventory().clearContent();
                BaseSpot x = k.spot == SpotKind.MOUNT ? g : roof;
                long before = cash(), cost = price(k, true);
                o = act(p, s, "mount.buy", x.key(), k, true, cost);
                boolean right;
                if (k.gun != null) { e = gun(x.at()); right = e != null && e.gun() == k.gun && e.ammo() == e.per(item(k.ammo)) * k.load; }
                else right = lv.getBlockEntity(x.at()) instanceof SentryBE be && ID.equals(be.owner) && be.mode == Sentry.HOSTILE && be.kind().equals(k.item) && be.rounds() == k.load * (be.type().stores() ? be.type().per : 1);
                CompoundTag c = row(s, x);
                right &= c.getString("state").equals("standing") && c.getString("weapon").equals(k.name()) && c.getInt("ammo") > 0;
                Outcome off = act(p, s, "mount.remove", x.key(), null, false, 0);
                right &= off.ok() && have(item(k.item)) == 1 && cash() == before - cost && (k.gun != null || have(item(k.ammo)) == k.load);
                if (!o.ok() || !right) bad.add(k + " " + o.say() + " " + off.say() + " " + c);
            }
            r.check("all " + (Weapon.values().length - 2) + " weapons install with their full first load and come back whole", bad.isEmpty(), bad);
            p.getInventory().clearContent();

            // sight from every mount over its own building
            sight(g, "watchtower 1");

            // limits: waiting lines count too
            List<String> dummies = new ArrayList<>();
            for (int i = 0; i < Mounts.MAX_GUNS; i++) dummies.add(dummy(i, Weapon.MG30));
            m0 = cash();
            o = act(p, s, "mount.buy", g.key(), w, false, price(w, false));
            r.check("the " + (Mounts.MAX_GUNS + 1) + "th gun of a site is refused", !o.ok() && cash() == m0, o.say());
            dummies.forEach(d.mounts::remove); dummies.clear();
            for (int i = 0; i < Mounts.MAX_BIG; i++) dummies.add(dummy(i, Weapon.SENTRY_CRAM));
            o = act(p, s, "mount.buy", roof.key(), Weapon.SENTRY_BOFORS, false, price(Weapon.SENTRY_BOFORS, false));
            r.check("the third of the biggest sentries is refused", !o.ok() && cash() == m0, o.say());
            dummies.forEach(d.mounts::remove);

            // somebody else's building
            var theirs = Jobs.order(q, "bastion_works", "watchtower", 0, 0, 0, other.x0 + 32, other.z0 + 32, true, true);
            String tk = theirs.site() == null ? "?" : Mounts.key(theirs.site());
            o = act(p, s, "mount.buy", tk + "/gun", w, false, price(w, false));
            String direct = Mounts.withBuilding(p, tk, Map.of("gun", w), false);
            r.check("on other people's land nothing is sold, also not with a forged order", theirs.error() == null && !o.ok() && !direct.isEmpty() && cash() == m0 && !d.mounts.containsKey(tk + "/gun"), o.say() + " / " + direct);
            r.check("he owns no site there", GuardSites.at(r.server, ID, new BlockPos(other.x0 + 32, 0, other.z0 + 32)) == null);

            // what the order screens offer is what stands there later
            StringBuilder odd = new StringBuilder();
            for (String hall : new String[]{"command_center_hall", "gatehouse"}) {
                var hp = net.indcomplex.construct.Catalogue.piece(hall);
                for (int tier = 0; hp != null && tier < hp.tiers(); tier++) for (int style = 0; style < Math.max(1, hp.styles().size()); style++) {
                    java.util.Set<String> has = new java.util.HashSet<>();
                    HallSpots.of(hp, tier, style).forEach(l -> { if (l.kind() != SpotKind.GUARD) has.add(l.id()); });
                    for (net.minecraft.nbt.Tag t : Mounts.offer(hall, tier)) if (!has.contains(((CompoundTag) t).getString("id"))) odd.append(hall).append(' ').append(tier).append('/').append(style).append(' ').append(t).append("; ");
                }
            }
            r.check("hall and gatehouse: every offered sentry spot is there in every style", odd.isEmpty() && Mounts.offer("command_center_hall", 0).size() == 5 && !Mounts.offer("gatehouse", 0).isEmpty(), odd + " hall " + Mounts.offer("command_center_hall", 0).size() + " gatehouse " + Mounts.offer("gatehouse", 0).size());
            StringBuilder gates = new StringBuilder();
            int none = 0;
            for (var c : new net.indcomplex.fort.FortGrid.Choice[]{net.indcomplex.fort.FortGrid.Choice.VEHICLE_GATE, net.indcomplex.fort.FortGrid.Choice.CHECKPOINT}) for (String wall : new String[]{"fence", "twall", "hesco"}) for (int tier = 0; tier < 3; tier++) {
                int k = Mounts.offer(c, wall, tier).size();
                gates.append(c).append(' ').append(wall).append(tier + 1).append('=').append(k).append(' ');
                if (k != 2) none++;
            }
            r.check("ring gates of every wall kind offer their two sentry posts", none == 0, gates.toString());

            // the higher towers and the pits, for the line of sight; taken away again by the clean-up
            int n = 0;
            for (String what : new String[]{"bunker", "pit_sandbag", "pit_concrete", "watchtower"}) for (int tier = 0; tier < 3; tier++) {
                if (what.startsWith("pit") && tier > 0 || what.equals("watchtower") && tier == 0) continue;
                var b = Jobs.order(q, "bastion_works", what, tier, 0, n % 4, other.x0 + 8 + n % 4 * 16, other.z0 + (n / 4 == 0 ? 10 : 54), true, true);
                n++;
                if (b.error() != null) { net.indcomplex.IndComplex.LOG.info("basespots: {} {} not built here: {}", what, tier + 1, b.error()); continue; }
                for (BaseSpot x : BaseSpots.of(r.server, GuardSites.at(r.server, OTHER, new BlockPos(other.x0 + 32, 0, other.z0 + 32))))
                    if (x.building().equals(Mounts.key(b.site())) && x.kind() == SpotKind.MOUNT) sight(x, what + " " + (tier + 1));
            }

            bd.payAs.put(ID, FIRM);
            var bk = Jobs.order(p, "bastion_works", "bunker", 0, 0, 1, home.x0 + 48, home.z0 + 16, true, false);
            bunker = bk.site() == null ? "?" : Mounts.key(bk.site());
            Map<String, Weapon> picks = new LinkedHashMap<>();
            picks.put("gun", Weapon.RECOILLESS); picks.put("roof", Weapon.SENTRY_LIGHT);
            firmPaid = price(Weapon.RECOILLESS, true) + price(Weapon.SENTRY_LIGHT, true);
            String no = Mounts.withBuilding(p, bunker, picks, true);
            r.check("ordered with a bunker: the company pays once, both wait for the building", bk.error() == null && no.isEmpty() && firm.balance == RICH - firmPaid && cash() == m0 && waits(bunker + "/gun") && waits(bunker + "/roof"), bk.error() + " " + no + " " + firm.balance);
            no = Mounts.withBuilding(p, bunker, picks, true);
            r.check("the same order again: refused, not charged", !no.isEmpty() && firm.balance == RICH - firmPaid, no);
            Mounts.tick(r.server);
            r.check("while the crew works they wait and say so", waits(bunker + "/gun") && d.mounts.get(bunker + "/gun").why.equals(Mounts.BUILDING_YET));
            if (d.mounts.containsKey(bunker + "/roof")) lv.setBlock(d.mounts.get(bunker + "/roof").at, Blocks.STONE.defaultBlockState(), 3);
            var stop = Jobs.order(p, "bastion_works", "watchtower", 1, 0, 0, home.x0 + 16, home.z0 + 48, true, false);
            String sk = stop.site() == null ? "?" : Mounts.key(stop.site());
            no = Mounts.withBuilding(p, sk, Map.of("gun", Weapon.TOW), false);
            long after = firm.balance;
            bd.payAs.remove(ID);
            r.check("a second building with a launcher is paid", no.isEmpty() && after == RICH - firmPaid - price(Weapon.TOW, false), no + " " + stop.error());
            r.check("the lines survive a save", BaseData.load(d.save(new CompoundTag(), lv.registryAccess()), lv.registryAccess()).save(new CompoundTag(), lv.registryAccess()).equals(d.save(new CompoundTag(), lv.registryAccess())));
            if (stop.site() != null) Jobs.cancel(p, stop.site().id);
            r.check("building cancelled: the price goes back to the company, not to him", firm.balance == RICH - firmPaid && cash() == m0 && !d.mounts.containsKey(sk + "/gun"), firm.balance + " " + cash());

            // the Defenses screen
            for (FortGrid.Choice big : List.of(FortGrid.Choice.BUNKER, FortGrid.Choice.COMMAND_POST, FortGrid.Choice.BARRACKS, FortGrid.Choice.WATCHTOWER)) {
                long had = cash();
                var no2 = FortOrders.order(p, home.id, 0, List.of(new FortOrders.Pick(big, (home.x0 >> 3) + 8, (home.z0 >> 3) + 8, "fence", 0)), false);
                r.check("the Defenses screen sends him to the Builders app for a new " + FortOrders.label(big) + ", nothing paid", no2.error() != null && no2.error().contains("Builders app") && cash() == had, no2.error());
            }
            fort = fortTower(new int[]{8, 9, 7, 6, 10}, 8);
            if (r.check("the defense builders take a tower", fort != null)) {
                CompoundTag t = packet(fort + "/gun", Weapon.SPIKE, true);
                t.putLong("mountPrice", 1);
                String say = Mounts.fromPacket(p, null, t);
                r.check("wrong total in the order: no weapon, no money", say.contains("not the weapons") && cash() == m0, say);
                t.putLong("mountPrice", price(Weapon.SPIKE, true));
                say = Mounts.fromPacket(p, null, t);
                r.check("right total: paid and waiting", say.startsWith("Weapons bought") && cash() == m0 - price(Weapon.SPIKE, true) && waits(fort + "/gun"), say);
            }

            // a site that will be unloaded, with one weapon that cannot be placed yet
            var ft = Jobs.order(p, "bastion_works", "watchtower", 0, 0, 0, far.x0 + 24, far.z0 + 24, true, true);
            farGun = ft.site() == null ? "?" : Mounts.key(ft.site());
            BaseSpot fg = BaseSpots.find(r.server, site(far), farGun + "/gun");
            if (fg != null) lv.setBlock(fg.at(), Blocks.STONE.defaultBlockState(), 3);
            Mounts.withBuilding(p, farGun, Map.of("gun", Weapon.MG30), false);
            for (int i = 0; i < 3; i++) Mounts.tick(r.server);
            r.check("blocked after paying: it waits, says why, the block stays", fg != null && waits(farGun + "/gun") && d.mounts.get(farGun + "/gun").why.equals(Mounts.BLOCKED) && lv.getBlockState(fg.at()).is(Blocks.STONE), d.mounts.containsKey(farGun + "/gun") ? d.mounts.get(farGun + "/gun").why : "no line");
            force(far, false);

            // the player digs the floor away under a standing gun
            cash(RICH);
            act(p, s, "mount.buy", g.key(), w, false, price(w, false));
            lv.removeBlock(g.at().below(), false);
            r.after(60, () -> guarded(() -> dug(g, s)));
        }

        boolean waits(String k) { BaseData.Mount m = d.mounts.get(k); return m != null && m.state == BaseData.Mount.State.WAITING; }
        String dummy(int i, Weapon w) {
            BaseData.Mount m = new BaseData.Mount();
            m.owner = ID; m.account = new net.indcomplex.campus.Account(ID, ""); m.weapon = w; m.at = new BlockPos(home.x0 + 2 + i, 0, home.z0 + 2);
            d.mounts.put("b:none@" + i + ",0/x", m);
            return "b:none@" + i + ",0/x";
        }
        CompoundTag packet(String spot, Weapon w, boolean load) {
            CompoundTag t = new CompoundTag(), c = new CompoundTag();
            ListTag l = new ListTag();
            c.putString("spot", spot); c.putString("weapon", w.name()); l.add(c);
            t.put("mounts", l); t.putBoolean("load", load);
            return t;
        }
        void sight(BaseSpot x, String what) {
            Vec3 eye = new Vec3(x.at().getX() + 0.5, x.at().getY() + 0.95 + (Mounts.sees(lv, x) ? 0 : Emplaced.STAND), x.at().getZ() + 0.5), out = Vec3.atLowerCornerOf(x.facing().getNormal());
            StringBuilder line = new StringBuilder();
            int seen = 0;
            for (int m : new int[]{12, 20, 30, 45, 60}) {
                Vec3 to = eye.add(out.scale(m)).with(net.minecraft.core.Direction.Axis.Y, -59);
                var hit = lv.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
                boolean ok = hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceTo(eye) > 7;
                if (ok) seen++; else line.append(m).append(": ").append(BuiltInRegistries.BLOCK.getKey(lv.getBlockState(hit.getBlockPos()).getBlock()).getPath()).append(" at ").append(hit.getBlockPos().subtract(x.at()).toShortString()).append("; ");
            }
            r.check("the gun on " + what + " sees out over its own building (" + seen + " of 5 distances)", seen >= 3, line);
        }
        String fortTower(int[] cells, int row) {
            for (int c : cells) {
                int x = (home.x0 >> 3) + c, z = (home.z0 >> 3) + row;
                var res = FortOrders.order(p, home.id, 0, List.of(new FortOrders.Pick(FortGrid.Choice.WATCHTOWER, x, z, "fence", 0)), true);
                if (res.error() == null) return "f:" + x + "," + z;
                net.indcomplex.IndComplex.LOG.info("basespots: no tower at {} {}: {}", x, z, res.error());
            }
            return null;
        }

        void dug(BaseSpot g, GuardSites.Site s) {
            boolean item = !lv.getEntitiesOfClass(ItemEntity.class, new AABB(g.at()).inflate(8, 14, 8), i -> i.getItem().is(item(Weapon.MG50.item))).isEmpty();
            CompoundTag c = row(s, g);
            r.check("floor dug away: the gun lies there as an item, the row says so", gun(g.at()) == null && item && c.getString("state").equals("destroyed"), c + " item " + item);
            long m0 = cash();
            Outcome o = act(p, s, "mount.buy", g.key(), Weapon.MG30, false, price(Weapon.MG30, false));
            r.check("no floor: nothing is sold", !o.ok() && cash() == m0, o.say());
            lv.setBlock(g.at().below(), Blocks.STONE.defaultBlockState(), 3);
            o = act(p, s, "mount.buy", g.key(), Weapon.MG30, true, price(Weapon.MG30, true));
            r.check("repaired: a new one is sold and stands", o.ok() && gun(g.at()) != null && cash() == m0 - price(Weapon.MG30, true), o.say());
            crewed = g.at();
            // a real hired gunner
            GarrisonNet.hireFor(p, false, 0);
            for (var e : GarrisonData.get(lv).roster.entrySet()) if (ID.equals(e.getValue().getUUID("o")) && lv.getEntity(e.getKey()) instanceof HiredGuard h) guard = h;
            if (r.check("a guard is hired", guard != null)) { guard.moveTo(g.at().getX() + 1.5, g.at().getY(), g.at().getZ() + 0.5, 0, 0); guard.orderCrew(Mounts.gunAt(r.server, g)); }
            r.after(200, () -> guarded(() -> {
                Emplaced e = gun(crewed);
                r.check("the hired gunner mans it and the page names him", e != null && guard != null && e.crew() == guard && row(s, g).getString("gunner").equals(guard.getName().getString()), e == null ? "no gun" : e.crew() + " guard at " + (guard == null ? "" : guard.blockPosition().toShortString()));
                r.check("the Defenses tower stands with its launcher", fort != null && d.mounts.containsKey(fort + "/gun") && !waits(fort + "/gun") && gun(d.mounts.get(fort + "/gun").at) != null, d.mounts.containsKey(fort + "/gun") ? d.mounts.get(fort + "/gun").why : "no line");
                String two = fortTower(new int[]{8, 9, 7, 6, 10}, 10);
                long had = cash();
                String say = two == null ? "" : Mounts.fromPacket(p, null, packet(two + "/roof", Weapon.SENTRY_RIFLE, false));
                boolean paid = cash() == had - price(Weapon.SENTRY_RIFLE, false);
                FortOrders.cancel(p);
                r.check("Defenses order cancelled: the sentry is paid back", two != null && paid && cash() == had && !d.mounts.containsKey(two + "/roof"), say + " " + two + " " + (cash() - had));
            }));
            r.after(1400, () -> guarded(this::last));
        }

        void last() {
            BaseData.Mount g = d.mounts.get(bunker + "/gun"), roof = d.mounts.get(bunker + "/roof");
            r.check("bunker finished: the launcher stands, loaded", g != null && !waits(bunker + "/gun") && gun(g.at) != null && gun(g.at).ammo() == Weapon.RECOILLESS.load, g == null ? "no line" : g.why);
            r.check("his block on the other spot stayed, the sentry waits", roof != null && waits(bunker + "/roof") && lv.getBlockState(roof.at).is(Blocks.STONE) && roof.why.equals(Mounts.BLOCKED), roof == null ? "no line" : roof.why);
            if (roof != null) {
                lv.removeBlock(roof.at, false);
                for (int i = 0; i < 3; i++) Mounts.tick(r.server);
                r.check("block taken away: the sentry is put up", !waits(bunker + "/roof") && lv.getBlockEntity(roof.at) instanceof SentryBE be && be.rounds() == 128, roof.why);
            }
            // the unloaded site
            BlockPos fat = d.mounts.containsKey(farGun + "/gun") ? d.mounts.get(farGun + "/gun").at : new BlockPos(far.x0 + 24, 0, far.z0 + 24);
            r.check("the far site is unloaded", !lv.hasChunk(fat.getX() >> 4, fat.getZ() >> 4));
            GuardSites.Site fs = site(far);
            BaseSpot fr = BaseSpots.find(r.server, fs, farGun + "/roof");
            long m0 = cash();
            Outcome o = act(p, fs, "mount.buy", farGun + "/roof", Weapon.SENTRY_LIGHT, false, price(Weapon.SENTRY_LIGHT, false));
            String shown = fr == null ? "" : row(fs, fr).getString("state");
            for (int i = 0; i < 6; i++) Mounts.tick(r.server);
            r.check("far away: not sold, shown as far, and nothing was loaded for it", !o.ok() && o.say().startsWith(Mounts.FAR) && shown.equals("far") && cash() == m0 && waits(farGun + "/gun") && !lv.hasChunk(fat.getX() >> 4, fat.getZ() >> 4), o.say() + " " + shown);
            o = act(q, fs, "mount.cancel", farGun + "/gun", null, false, 0);
            r.check("a stranger cannot cancel it", !o.ok() && waits(farGun + "/gun") && cash() == m0, o.say());
            long paid = waits(farGun + "/gun") ? d.mounts.get(farGun + "/gun").paid : 0;
            far.owner = OTHER;
            for (int i = 0; i < 6; i++) Mounts.tick(r.server);
            r.check("land sold with a waiting weapon: he is paid back in full", paid > 0 && cash() == m0 + paid && !d.mounts.containsKey(farGun + "/gun"), cash() - m0);
            String key = null;
            for (ConstructData.Site s : cd.sites.values()) if (s.owner.equals(ID) && s.what.equals("watchtower") && s.cx == home.x0 + 16) key = Mounts.key(s);
            String k = key;
            cd.sites.values().removeIf(s -> k != null && k.equals(Mounts.key(s)));
            m0 = cash();
            for (int i = 0; i < 6; i++) Mounts.tick(r.server);
            r.check("building gone: no money for what stands, the gun is still his", k != null && !d.mounts.containsKey(k + "/gun") && gun(crewed) != null && cash() == m0);
            for (String wall : new String[]{"fence", "twall", "hesco"}) for (int tier = 0; tier < 3; tier++) wall(wall, tier);
            clean();
        }

        void wall(String what, int tier) {
            String name = what + " " + (tier + 1);
            int x = home.x0 + 64, z = home.z0 + 84;
            var w = Jobs.orderWall(p, "bastion_works", what, tier, x, z, x + 20, z, null, true, true);
            if (!r.check(name + ": built", w.error() == null, w.error())) return;
            GuardSites.Site s = site(home);
            String key = Mounts.key(w.site());
            BaseSpot top = null;
            for (BaseSpot t : BaseSpots.of(r.server, s)) if (t.building().equals(key) && t.kind() == SpotKind.SENTRY && top == null) top = t;
            if (!r.check(name + ": has a sentry spot on top", top != null)) return;
            Weapon g = Weapon.SENTRY_LIGHT;
            int before = Mounts.count(r.server, s)[1];
            long c0 = cash();
            Outcome o;
            if (tier == 1) {   // the way of an order: paid first, placed by the tick
                String no = Mounts.withBuilding(p, key, Map.of(BaseSpot.idOf(top.key()), g), false);
                o = no.isEmpty() ? Outcome.yes("") : Outcome.no(no);
            } else o = act(p, s, "mount.buy", top.key(), g, false, price(g, false));
            for (int i = 0; i < 6; i++) Mounts.tick(r.server);
            SentryBE be = lv.getBlockEntity(top.at()) instanceof SentryBE b ? b : null;
            r.check(name + ": the sentry stands on a full block, its line is kept and counts", o.ok() && be != null && ID.equals(be.owner()) && lv.getBlockState(top.at().below()).isFaceSturdy(lv, top.at().below(), net.minecraft.core.Direction.UP)
                    && d.mounts.containsKey(top.key()) && Mounts.count(r.server, s)[1] == before + 1 && cash() == c0 - price(g, false), o.say() + " " + top.at().toShortString() + " " + lv.getBlockState(top.at().below()) + " " + d.mounts.containsKey(top.key()));
            CompoundTag row = row(s, top);
            long ask = row.getLong("reload");
            c0 = cash();
            o = act(p, s, "mount.load", top.key(), null, false, ask - 1);
            boolean cheap = !o.ok() && cash() == c0;
            Outcome o2 = act(p, s, "mount.load", top.key(), null, false, ask);
            r.check(name + ": empty it shows as his and is loaded for exactly $" + ask, row.getBoolean("service") && ask == g.loadPrice(Days.of(lv)) && cheap && o2.ok() && cash() == c0 - ask && be != null && be.rounds() > 0, row + " " + o.say() + " / " + o2.say());
            o = act(p, s, "mount.remove", top.key(), null, false, 0);
            r.check(name + ": taken down, the spot is free again", o.ok() && lv.getBlockState(top.at()).isAir() && row(s, top).getString("state").equals("free") && !d.mounts.containsKey(top.key()), o.say() + " " + row(s, top));
            for (BlockPos q : w.site().pos) if (Math.abs(q.getX() - top.at().getX()) < 4 && q.getY() < top.at().getY() && q.getY() > top.at().getY() - 4) lv.setBlock(q, Blocks.AIR.defaultBlockState(), 18);
            c0 = cash();
            o = act(p, s, "mount.buy", top.key(), g, false, price(g, false));
            r.check(name + ": a wall shot to pieces takes no sentry and no money", !o.ok() && cash() == c0, o.say());
            for (BlockPos q : BlockPos.betweenClosed(x - 4, lv.getMinBuildHeight() + 4, z - 6, x + 24, -40, z + 6)) if (!lv.getBlockState(q).isAir()) lv.setBlock(q, Blocks.AIR.defaultBlockState(), 18);
            cd.sites.remove(w.site().id);
        }

        void clean() {
            for (var e : new ArrayList<>(GarrisonData.get(lv).roster.entrySet())) if (ID.equals(e.getValue().getUUID("o"))) {
                Entity x = lv.getEntity(e.getKey());
                GarrisonData.get(lv).roster.remove(e.getKey());
                if (x != null) x.discard();
            }
            GarrisonData.get(lv).tickets.removeIf(t -> ID.equals(t.owner));
            GarrisonData.get(lv).setDirty();
            FortOrders.cancel(p);
            d.mounts.keySet().removeIf(k -> ID.equals(d.mounts.get(k).owner)); d.setDirty();
            for (Claim c : new Claim[]{home, other}) {
                for (Entity x : lv.getEntitiesOfClass(Entity.class, new AABB(c.x0, -64, c.z0, c.x1 + 1, 320, c.z1 + 1), x -> x instanceof Emplaced || x instanceof ItemEntity)) x.discard();
                for (BlockPos b : BlockPos.betweenClosed(c.x0, -60, c.z0, c.x1, -30, c.z1)) if (!lv.getBlockState(b).isAir()) {
                    if (lv.getBlockEntity(b) instanceof SentryBE be) be.noDrop = true;
                    lv.setBlock(b, Blocks.AIR.defaultBlockState(), 18);
                }
            }
            cd.sites.values().removeIf(s -> ID.equals(s.owner) || OTHER.equals(s.owner)); cd.setDirty();
            FortData.get(lv).orders.values().removeIf(o -> ID.equals(o.owner)); FortData.get(lv).setDirty();
            pd.deeds.remove(home); pd.deeds.remove(other); pd.deeds.remove(far); pd.setDirty();
            bd.payAs.remove(ID); bd.biz.remove(FIRM); bd.setDirty();
            ed.bal.remove(ID); ed.setDirty();
            p.getInventory().clearContent();
            force(home, false); force(other, false); force(far, false);
            r.done();
        }
    }
}
