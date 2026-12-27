/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.garrison;

import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.security.GuardRadioItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Force screen / ammo dump screen: the client asks, the server checks owner, distance and money, then sends fresh state. */
public final class GarrisonNet {
    private GarrisonNet() {}

    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("garrison_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.TRUSTED_COMPOUND_TAG, State::tag, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("garrison_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Act::tag, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToServer(Act.TYPE, Act.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer sp) c.enqueueWork(() -> act(sp, p.tag())); });
        r.playToClient(State.TYPE, State.CODEC, (p, c) -> c.enqueueWork(() -> net.indcomplex.client.garrison.GarrisonClient.onState(p.tag())));
    }

    private static void say(ServerPlayer p, String s) { p.displayClientMessage(Component.literal(s).withStyle(ChatFormatting.GOLD), false); }

    /** The key of the site the Hire tab is to show, while one send is made ("" = leave the screen as it is). */
    private static String focused = "";
    private static void sendAt(ServerPlayer p, boolean open, String key) { focused = key; sendForce(p, open); focused = ""; }

    public static void sendForce(ServerPlayer p, boolean open) {
        ServerLevel ow = p.server.overworld();
        GarrisonData d = GarrisonData.get(ow);
        UUID me = p.getUUID();
        CompoundTag t = new CompoundTag();
        t.putString("view", "force"); t.putBoolean("open", open);
        t.putInt("cap", Garrison.cap(p)); t.putInt("count", d.staffCount(me)); t.putInt("wages", d.wagesPerDay(me));
        t.putInt("barracks", d.barracksCount(me)); t.putLong("money", Hooks.balance.balance(p));
        ListTag staff = new ListTag();
        for (var e : d.roster.entrySet()) {
            CompoundTag r = e.getValue();
            if (!me.equals(r.getUUID("o"))) continue;
            CompoundTag s = new CompoundTag();
            Entity en = ow.getEntity(e.getKey());
            s.putUUID("id", e.getKey()); s.putString("kind", r.getString("k")); s.putBoolean("here", en instanceof Staff);
            s.putString("line", en instanceof Staff st ? st.line() : r.getString("l") + " (away)");
            staff.add(s);
        }
        for (GarrisonData.Ticket k : d.tickets) if (me.equals(k.owner)) {
            CompoundTag s = new CompoundTag();
            GuardSites.Site waitSite = GuardSites.on() ? GuardSites.at(p.server, me, k.anchor()) : null;
            String siteName = waitSite != null ? waitSite.name() : "site";
            s.putString("kind", "wait"); s.putUUID("id", k.id); s.putString("line", k.paid > 0 ? k.name + " (" + GuardSites.title(k.kind, k.profile.getInt("tier")) + "): paid, waits for " + siteName + " to load. Dismiss = refund"   // sitesec
                    : k.name + " (" + GuardSites.title(k.kind, k.profile.getInt("tier")) + "): back in " + Math.max(0, (k.readyAt - ow.getGameTime()) / 20) + " s, fee $" + Respawns.fee(k.kind, k.profile));
            staff.add(s);
        }
        t.put("staff", staff);
        if (GuardSites.on()) {
            ListTag sites = new ListTag();
            for (GuardSites.Site x : GuardSites.of(p.server, me)) {
                CompoundTag s = new CompoundTag();
                s.putString("key", x.key()); s.putString("name", x.name());
                s.putInt("n", GuardSites.count(p.server, x)); s.putInt("cap", GuardSites.cap(p.server, x));
                s.putBoolean("barracks", GuardSites.barracks(p.server, x));
                int wages = 0;
                ListTag who = new ListTag();
                for (CompoundTag r : d.roster.values()) if (r.contains("s") && x.contains(BlockPos.of(r.getLong("s"))) && GuardSites.shares(x, r.getUUID("o"))) {
                    boolean own = me.equals(r.getUUID("o"));
                    if (own) wages += r.getInt("w");
                    who.add(net.minecraft.nbt.StringTag.valueOf(job(r.getString("k")) + " " + r.getString("n") + (own ? ", $" + r.getInt("w") + "/day" : " (a partner's)")));
                }
                for (GarrisonData.Ticket k : d.tickets) if (x.contains(k.anchor()) && GuardSites.shares(x, k.owner))
                    who.add(net.minecraft.nbt.StringTag.valueOf(job(k.kind) + " " + k.name + (k.paid > 0 ? ": reports when loaded" : ": replacement coming")));
                s.put("who", who); s.putInt("wages", wages);
                sites.add(s);
            }
            t.put("sites", sites);
            t.putString("focus", focused);
            t.putInt("max", GuardSites.PLAYER_MAX);
        }
        ListTag dev = new ListTag();
        for (CompoundDevice c : Compounds.owned(ow, me)) {
            CompoundTag s = new CompoundTag();
            String extra = c instanceof AmmoDumpBE b ? b.total() + " stored" : c.ammoTypes().isEmpty() ? "no ammo needed" : Math.round(c.ammoFill() * 100) + "% ammo";
            s.putString("line", c.kind().replace('_', ' ') + " at " + c.devicePos().toShortString() + ": " + extra + (c.working() ? "" : " (offline)"));
            s.putFloat("fill", c.ammoTypes().isEmpty() ? 1f : c.ammoFill());
            dev.add(s);
        }
        t.put("devices", dev);
        PacketDistributor.sendToPlayer(p, new State(t));
    }

    public static void sendDump(ServerPlayer p, AmmoDumpBE be, boolean open) {
        CompoundTag t = new CompoundTag();
        t.putString("view", "dump"); t.putBoolean("open", open); t.putLong("pos", be.getBlockPos().asLong()); t.putInt("total", be.total());
        ListTag l = new ListTag();
        for (var e : be.stock.entrySet()) { CompoundTag s = new CompoundTag(); s.putString("id", BuiltInRegistries.ITEM.getKey(e.getKey()).toString()); s.putInt("n", e.getValue()); l.add(s); }
        t.put("items", l);
        PacketDistributor.sendToPlayer(p, new State(t));
    }

    /** milbase: what the site list calls somebody. */
    private static String job(String kind) {
        net.indcomplex.milbase.CrewRole role = net.indcomplex.milbase.CrewRole.of(kind);
        return role != null ? role.label : kind.equals("runner") ? "Runner" : "Guard";
    }

    static void act(ServerPlayer p, CompoundTag a) {
        String what = a.getString("a");
        if (what.equals("deposit") || what.equals("withdraw")) { dumpAct(p, a, what); return; }
        ServerLevel ow = p.server.overworld();
        GarrisonData d = GarrisonData.get(ow);
        UUID me = p.getUUID();
        if (GuardSites.on() && what.equals("hire")) { if (tooSoon(me, ow.getGameTime())) return; hireAt(p, a.getString("site"), a.getBoolean("runner"), a.getInt("tier")); sendAt(p, false, a.getString("site")); return; }
        switch (what) {
            case "hire" -> hire(p, a.getBoolean("runner"), a.getInt("tier"));
            case "upgrade", "order", "dismiss" -> {
                if (what.equals("dismiss") && !a.getBoolean("all") && a.hasUUID("id") && Respawns.cancel(p, a.getUUID("id"))) break;
                // clicked on a waiting row: it only ever cancels a ticket, never dismisses whoever has arrived since
                if (what.equals("dismiss") && a.getBoolean("waiting")) { say(p, "[Garrison] That guard has already reported for duty. Nobody was dismissed."); break; }
                List<Map.Entry<UUID, CompoundTag>> targets = new ArrayList<>();
                for (var e : d.roster.entrySet())
                    if (me.equals(e.getValue().getUUID("o")) && (a.getBoolean("all") || (a.hasUUID("id") && a.getUUID("id").equals(e.getKey())))) targets.add(Map.entry(e.getKey(), e.getValue()));
                if (what.equals("dismiss") && a.getBoolean("all")) return;
                List<BlockPos> route = null;
                // 042: an order never ends in silence
                boolean order = what.equals("order");
                if (!what.equals("dismiss") && targets.isEmpty()) {
                    say(p, a.getBoolean("all") ? "[Garrison] No guard has reported for duty yet." : a.hasUUID("id") ? "[Garrison] That guard has not reported yet. He takes orders once he is at his site."
                            : "[Garrison] Pick a guard first: press the small box left of his name, or set it to ALL guards.");
                    break;
                }
                java.util.Set<BlockPos> used = new java.util.HashSet<>();
                for (var e : d.roster.entrySet())   // the spots others already stand on
                    if (order && targets.stream().noneMatch(x -> x.getKey().equals(e.getKey())) && ow.getEntity(e.getKey()) instanceof HiredGuard h && h.posted() && h.profile().contains("post"))
                        used.add(BlockPos.of(h.profile().getLong("post")));
                int obeyed = 0, away = 0, other = 0;
                String name = "";
                for (var e : targets) {
                    Entity en = ow.getEntity(e.getKey());
                    if (en == null && e.getValue().contains("s")) {
                        net.indcomplex.core.ChunkGate.loadBriefly(ow, BlockPos.of(e.getValue().getLong("s")));
                        en = ow.getEntity(e.getKey());
                    }
                    if (order && en == null) away++; else if (order && !(en instanceof HiredGuard)) other++;
                    if (what.equals("dismiss")) {
                        if (en instanceof Staff s) s.dismiss(); else { d.dismissed.add(e.getKey()); d.forget(e.getKey()); d.setDirty(); net.indcomplex.milbase.Posts.release(p.server, e.getKey()); }
                    } else if (en instanceof HiredGuard g && g.isAlive()) {
                        if (what.equals("upgrade")) { if (!upgrade(p, g, a.getString("what"))) break; }
                        else {
                            String o = a.getString("o");
                            if (GuardSites.on() && (o.equals("post") || o.equals("patrol"))) {
                                if (o.equals("patrol") && route == null) for (ItemStack s : p.getInventory().items) if (s.getItem() instanceof GuardRadioItem && GuardRadioItem.route(s).size() >= 2) { route = GuardRadioItem.route(s); break; }
                                boolean done;
                                if (o.equals("post")) {
                                    BlockPos spot = postSpot(ow, p.blockPosition(), used);
                                    done = p.level() == ow && g.orderStand(spot, p.getDirection());
                                    if (done) used.add(spot);
                                } else done = route != null && g.orderPatrol(route);
                                if (!done) { say(p, "[Garrison] " + (!g.orderRefused.isEmpty() ? g.orderRefused : o.equals("post") ? "Stand on your own land to set a post." : "Patrol: carry a Guard Radio with 2 to 8 points clicked on your own land.")); break; }
                                net.indcomplex.milbase.Posts.release(p.server, e.getKey());   // milbase
                                obeyed++; name = e.getValue().getString("n");
                                d.note(e.getKey(), g); continue;
                            }
                            if (o.equals("follow")) g.orderFollow();
                            else if (o.equals("crew")) g.orderCrew();
                            else if (o.equals("post")) { if (p.level() != ow || !g.orderGuard(Garrison.freeSpot(ow, p.blockPosition()))) { say(p, "[Garrison] Stand on your own deed land to set a post."); break; } }
                            else if (o.equals("patrol")) {
                                if (route == null) for (ItemStack s : p.getInventory().items) if (s.getItem() instanceof GuardRadioItem && GuardRadioItem.route(s).size() >= 2) { route = GuardRadioItem.route(s); break; }
                                if (route == null || !g.orderPatrol(route)) { say(p, "[Garrison] Patrol: carry a Guard Radio with 2 to 8 points clicked on your deed land."); break; }
                            }
                        }
                        if (what.equals("order") && !g.posted()) net.indcomplex.milbase.Posts.release(p.server, e.getKey());   // milbase
                        if (order) { obeyed++; name = e.getValue().getString("n"); }
                        d.note(e.getKey(), g);
                    }
                }
                if (order) {
                    String o = a.getString("o"), who = obeyed == 1 ? name : obeyed + " guards";
                    if (obeyed > 0) say(p, "[Garrison] " + who + ": " + switch (o) { case "post" -> "on the way to this spot"; case "patrol" -> "on patrol"; case "follow" -> "following you"; default -> "looking for a gun to man"; } + ".");
                    if (away > 0) say(p, "[Garrison] " + (away == 1 ? "One guard is" : away + " guards are") + " too far away to hear you. Go to the site first, then give the order.");
                    if (other > 0) say(p, "[Garrison] Ammo runners take no orders. They work on their own.");
                }
            }
            default -> {}
        }
        if (GuardSites.on()) { sendAt(p, a.getBoolean("open"), focus(p, a)); return; }
        sendForce(p, a.getBoolean("open"));
    }

    private static String focus(ServerPlayer p, CompoundTag a) {
        if (!GuardSites.on()) return "";
        if (a.contains("claim")) {
            var c = a.getString("claim").matches("LOT|DEED|EXT") ? net.indcomplex.property.PropertyData.get(p.server.overworld())
                    .find(net.indcomplex.property.Claim.Kind.valueOf(a.getString("claim")), a.getInt("claimId")) : null;
            if (c != null) for (GuardSites.Site x : GuardSites.of(p.server, p.getUUID())) if (x.land().contains(c)) return x.key();
        }
        if (a.contains("plot")) for (var plot : net.indcomplex.oil.site.OilPlots.all()) if (plot.id().equals(a.getString("plot"))) {
            var b = plot.box();
            GuardSites.Site x = GuardSites.at(p.server, p.getUUID(), new BlockPos((b.x0() + b.x1()) / 2, 64, (b.z0() + b.z1()) / 2));
            if (x != null) return x.key();
        }
        return "";
    }

    private static final java.util.Map<UUID, Long> lastHire = new java.util.HashMap<>();
    /** A double click is one hire, not two payments. */
    /** 042: the free spot nearest to the player that nobody else was just sent to. */
    static BlockPos postSpot(ServerLevel lv, BlockPos at, java.util.Set<BlockPos> used) {
        for (int r = 0; r <= 5; r++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            BlockPos q = Garrison.freeSpot(lv, at.offset(dx, 0, dz));
            if (!used.contains(q)) return q;
        }
        return Garrison.freeSpot(lv, at);
    }

    static boolean tooSoon(UUID who, long now) {
        Long was = lastHire.get(who);
        if (was != null && now >= was && now - was < 10) return true;
        lastHire.put(who, now);
        return false;
    }

    private static void hireAt(ServerPlayer p, String key, boolean runner, int tier) {
        for (GuardSites.Site x : GuardSites.of(p.server, p.getUUID())) if (x.key().equals(key)) { say(p, "[Garrison] " + GuardSites.hire(p, x, runner, tier)); return; }
        say(p, "[Garrison] Pick one of your sites first. You need to own or share land to post guards.");
    }

    /** The site a screen without a site list hires for: where the player stands, else one with a Barracks, else the first deed. */
    public static GuardSites.Site siteFor(ServerPlayer p) {
        List<GuardSites.Site> all = GuardSites.of(p.server, p.getUUID());
        if (p.level() == p.server.overworld()) for (GuardSites.Site x : all) if (x.contains(p.blockPosition())) return x;
        for (GuardSites.Site x : all) if (GuardSites.barracks(p.server, x)) return x;
        for (GuardSites.Site x : all) if (x.land().get(0).kind == net.indcomplex.property.Claim.Kind.DEED) return x;
        return all.isEmpty() ? null : all.get(0);
    }

    private static void hire(ServerPlayer p, boolean runner, int tier) {
        if (GuardSites.on()) { GuardSites.Site x = siteFor(p); hireAt(p, x == null ? "" : x.key(), runner, tier); return; }
        ServerLevel ow = p.server.overworld();
        GarrisonData d = GarrisonData.get(ow);
        BlockPos b = d.barracksFor(ow, p.getUUID(), p.blockPosition());
        if (b == null) { say(p, "[Garrison] Place a Barracks on your deed land first (and be near it)."); return; }
        int cap = Garrison.cap(p);
        if (d.staffCount(p.getUUID()) >= cap) { say(p, "[Garrison] Staff limit reached (" + cap + "). More deed land raises it."); return; }
        Tier t = Tier.of(tier);
        int price = runner ? Tier.RUNNER_HIRE : t.hire;
        if (!Hooks.charge.charge(p, price, "Hire " + (runner ? "ammo runner" : t.title + " guard"))) { say(p, "[Garrison] Not enough money: $" + price + "."); return; }
        BlockPos at = Garrison.freeSpot(ow, b.above());
        Staff s;
        if (runner) { AmmoRunner r = AmmoRunner.create(ow, at, p.getUUID(), null); if (r != null) d.note(r.getUUID(), r); s = r; }
        else { HiredGuard g = HiredGuard.create(ow, at, p.getUUID(), t.ordinal(), null); if (g != null) { g.home = b; d.note(g.getUUID(), g); } s = g; }
        if (s == null) Hooks.deposit.deposit(p, price, "Hire refund");
        else say(p, "[Garrison] " + s.rosterName() + " reported for duty.");
    }

    /** The same hire as the Security app's (same price, barracks and staff limit), for the Defenses screen. */
    public static void hireFor(ServerPlayer p, boolean runner, int tier) { hire(p, runner, tier); }

    /** One paid gear step for one guard. False when the money ran out. */
    private static boolean upgrade(ServerPlayer p, HiredGuard g, String what) {
        int price = switch (what) {
            case "armor" -> g.armor >= 3 ? -1 : Tier.ARMOR_PRICE[g.armor + 1];
            case "weapon" -> g.weapon >= 2 ? -1 : Tier.WEAPON_PRICE[g.weapon + 1];
            case "nvg" -> g.nvg ? -1 : Tier.NVG_PRICE;
            case "med" -> g.medkits >= Tier.MAX_MEDKITS ? -1 : Tier.MEDKIT_PRICE;
            default -> -1;
        };
        if (price < 0) return true;
        if (!Hooks.charge.charge(p, price, "Guard gear: " + g.rosterName())) { say(p, "[Garrison] Not enough money: $" + price + "."); return false; }
        switch (what) { case "armor" -> g.armor++; case "weapon" -> g.weapon++; case "nvg" -> g.nvg = true; default -> g.medkits++; }
        g.applyGear();
        return true;
    }

    private static void dumpAct(ServerPlayer p, CompoundTag a, String what) {
        BlockPos at = BlockPos.of(a.getLong("pos"));
        if (!p.level().isLoaded(at) || p.distanceToSqr(at.getX() + .5, at.getY() + .5, at.getZ() + .5) > 100 || !(p.level().getBlockEntity(at) instanceof AmmoDumpBE be) || !be.mayUse(p)) return;
        if (what.equals("deposit")) {
            int moved = 0;
            for (ItemStack s : p.getInventory().items) if (AmmoDumpBE.accepts(s)) { int k = be.putStack(s); s.shrink(k); moved += k; }
            say(p, moved == 0 ? "[Garrison] No ammo to store (or the dump is full)." : "[Garrison] Stored " + moved + ".");
        } else {
            Item it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(a.getString("item")));
            ItemStack s = be.takeStack(it, Math.min(64, it.getDefaultMaxStackSize()), false);
            if (!s.isEmpty()) { if (!p.getInventory().add(s) || !s.isEmpty()) p.drop(s, false); }
        }
        sendDump(p, be, false);
    }
}
