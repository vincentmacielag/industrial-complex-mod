/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.fort;

import net.indcomplex.IndComplex;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.compound.Mannable;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Catalog;
import net.indcomplex.fortify.Emplaced;
import net.indcomplex.fortify.Fortify;
import net.indcomplex.fortify.Gun;
import net.indcomplex.garrison.AmmoDumpBE;
import net.indcomplex.garrison.Garrison;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.garrison.GarrisonNet;
import net.indcomplex.garrison.HiredGuard;
import net.indcomplex.garrison.Tier;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.sentry.Sentry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.*;
import java.util.function.BiConsumer;

public final class FortNet {
    private FortNet() {}

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("indcomplex", "fort_req"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Req> CODEC =
                StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Req::action, ByteBufCodecs.COMPOUND_TAG, Req::data, Req::new);
        @Override public Type<Req> type() { return TYPE; }
    }
    public record Snap(String kind, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("indcomplex", "fort_snap"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Snap> CODEC =
                StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Snap::kind, ByteBufCodecs.TRUSTED_COMPOUND_TAG, Snap::data, Snap::new);
        @Override public Type<Snap> type() { return TYPE; }
    }

    public static BiConsumer<String, CompoundTag> clientHandler = (k, d) -> {};

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD)
    static final class Setup {
        @SubscribeEvent static void packets(RegisterPayloadHandlersEvent e) { register(e); }
        @SubscribeEvent static void checks(FMLCommonSetupEvent e) { e.enqueueWork(() -> Checks.add("fortpeople", FortNet::check)); }
    }

    private static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToServer(Req.TYPE, Req.CODEC, FortNet::handle);
        r.playToClient(Snap.TYPE, Snap.CODEC, (pl, ctx) -> ctx.enqueueWork(() -> clientHandler.accept(pl.kind(), pl.data())));
    }

    private static void handle(Req pl, IPayloadContext ctx) {
        ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p && !tooFast(p)) act(p, pl.action(), pl.data()); });
    }

    private static final Map<UUID, long[]> ASKED = new HashMap<>();   // {second, count}
    private static boolean tooFast(ServerPlayer p) {
        long second = p.server.getTickCount() / 20;
        long[] a = ASKED.computeIfAbsent(p.getUUID(), k -> new long[2]);
        if (a[0] != second) { a[0] = second; a[1] = 0; }
        return ++a[1] > 12;
    }

    private record Out(String say, boolean ok) {
        static final Out NONE = new Out("", true);
        static Out yes(String s) { return new Out(s, true); }
        static Out no(String s) { return new Out(s, false); }
    }

    private static void act(ServerPlayer p, String action, CompoundTag in) {
        // the Wall Planner falls back to drawing by hand when this screen has nothing to offer
        if (action.equals("open") && in.getBoolean("planner")
                && (!Lanes.on("fort") || p.level().dimension() != Level.OVERWORLD || !Compounds.hasTerritory(p.server, p.getUUID()))) {
            PacketDistributor.sendToPlayer(p, new Snap("byhand", new CompoundTag()));
            return;
        }
        // switched off: a running order can still be looked at and cancelled
        if (!Lanes.on("fort") && FortData.get(p.server.overworld()).running(p.getUUID()) == null) { tell(p, "The defense builders are not taking orders."); return; }
        if (!Lanes.on("fort") && !action.equals("open") && !action.equals("cancel") && !action.equals("draft") && !action.equals("progress")) {
            tell(p, "The defense builders are not taking orders."); return;
        }
        if (action.equals("progress")) { progress(p); return; }
        if (!p.isAlive() || p.isSpectator()) return;
        if (p.level().dimension() != Level.OVERWORLD) { tell(p, "Defenses are run from the overworld."); return; }
        List<Claim> mine = Compounds.territory(p.server, p.getUUID());
        if (mine.isEmpty()) {
            if (action.equals("open") && Lanes.on("menus")) { CompoundTag why = new CompoundTag(); why.putString("why", "Defenses: you need deed land first. Buy a lot in the Buy land app."); PacketDistributor.sendToPlayer(p, new Snap("noland", why)); }
            else tell(p, "You need deed land before anything can be defended.");
            return;
        }
        int claim = in.getInt("claim");
        int at = index(mine, claim);
        if (at < 0) { claim = FortOrders.claimFor(p); at = Math.max(0, index(mine, claim)); claim = mine.get(at).id; }
        if (in.contains("step")) { at = (at + 1) % mine.size(); claim = mine.get(at).id; }
        int depth = Math.max(0, Math.min(1, in.getInt("depth")));
        int tier = Math.max(0, Math.min(2, in.getInt("tier")));
        String wall = switch (in.getString("wall")) { case "twall" -> "twall"; case "hesco" -> "hesco"; default -> "fence"; };
        boolean fresh = action.equals("open") || in.contains("step");
        ListTag ringPicks = fresh ? new ListTag() : in.getList("picks", Tag.TAG_COMPOUND);
        ListTag insidePicks = fresh ? new ListTag() : in.getList("inside", Tag.TAG_COMPOUND);
        if (ringPicks.size() + insidePicks.size() > 600) return;

        Out out = Out.NONE;
        switch (action) {
            case "level" -> {
                int level = Math.max(0, Math.min(2, in.getInt("level")));
                List<FortOrders.Pick> picks = FortLevels.picks(p, claim, depth, level);
                FortOrders.View v = FortOrders.view(p, claim, depth, "fence", 0);
                tier = level;
                wall = level == 0 ? "fence" : level == 1 ? "twall" : "hesco";
                ringPicks = new ListTag(); insidePicks = new ListTag();
                for (FortOrders.Pick k : picks) put(v, k, ringPicks, insidePicks);
                if (picks.isEmpty()) out = Out.no("No free spot here takes that. Clear or change spots one at a time.");
                else if (level > 0 && !FortOrders.hasCommandPost(p.server, p.getUUID())) out = Out.yes("Walls, towers and guns are filled in. Order a Security Office in the Builders app too: guards and arms are sold once it stands.");
            }
            case "order" -> {
                FortOrders.forget(p.getUUID());   // money moves: read the world again
                List<FortOrders.Pick> picks = picks(p, claim, depth, wall, tier, ringPicks, insidePicks);
                FortOrders.Result q = FortOrders.quote(p, claim, depth, picks);
                if (q.error() != null) out = Out.no(q.error());
                else if (q.money() != in.getLong("price")) out = Out.no("The price changed. Look at the new total and press Order again.");
                else {
                    FortOrders.Result r = FortOrders.order(p, claim, depth, picks, false);
                    if (r.error() != null) out = Out.no(r.error());
                    else {
                        ringPicks = new ListTag(); insidePicks = new ListTag();
                        out = Out.yes(r.money() >= 0 ? "Ordered. Bastion Works starts now." : "Done. You got $" + String.format("%,d", -r.money()) + " back.");
                        // 042 milbase: below (weapons for the new towers and bunkers: a second payment)
                        String arms = net.indcomplex.milbase.Mounts.fromPacket(p, null, in);
                        if (!arms.isEmpty()) out = new Out(out.say() + " " + arms, out.ok() && arms.startsWith("Weapons bought"));
                    }
                }
            }
            case "cancel" -> {
                FortData.Order run = FortData.get(p.server.overworld()).running(p.getUUID());
                if (run == null || run.id != in.getInt("id")) out = Out.no("That order is already finished.");
                else {
                    FortOrders.Result r = FortOrders.cancel(p);
                    out = r.error() != null ? Out.no(r.error()) : Out.yes("Cancelled. $" + String.format("%,d", r.money()) + " paid back.");
                }
            }
            case "post" -> out = post(p);
            case "man" -> out = man(p);
            case "buy" -> out = buy(p, in.getString("item"));
            case "guest_add" -> out = guest(p, in.getString("name"), true);
            case "guest_del" -> out = guest(p, in.getString("name"), false);
            case "opts" -> {
                options(p, claim, depth, wall, tier, in.getInt("x"), in.getInt("z"));
                return;
            }
            default -> {}
        }
        snapshot(p, action.equals("open") && !in.contains("step") ? "open" : "snap", mine, claim, depth, wall, tier, ringPicks, insidePicks, out);
    }

    /** While a crew works the screen asks only how far it is; the land is not read for this. */
    private static void progress(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        FortData.Order run = FortData.get(p.server.overworld()).running(p.getUUID());
        if (run != null) t.put("run", run(run));
        PacketDistributor.sendToPlayer(p, new Snap("progress", t));
    }

    private static CompoundTag run(FortData.Order o) {
        CompoundTag r = new CompoundTag();
        r.putInt("id", o.id); r.putInt("done", o.next); r.putInt("all", o.items.size()); r.putLong("back", o.unbuilt());
        return r;
    }

    private static void tell(ServerPlayer p, String s) { p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Defenses] " + s)); }

    private static int index(List<Claim> l, int id) {
        for (int i = 0; i < l.size(); i++) if (l.get(i).id == id) return i;
        return -1;
    }

    // ------------------------------------------------------------------ picks
    private static FortGrid.Choice choice(String s) {
        for (FortGrid.Choice c : FortGrid.Choice.values()) if (c.name().equals(s)) return c;
        return null;
    }

    /** The client's picks as orders: unknown names and spots that do not exist are dropped. */
    private static List<FortOrders.Pick> picks(ServerPlayer p, int claim, int depth, String wall, int tier, ListTag ring, ListTag inside) {
        List<FortOrders.Pick> out = new ArrayList<>();
        if (ring.isEmpty() && inside.isEmpty()) return out;
        FortOrders.View v = FortOrders.view(p, claim, depth, wall, tier);
        Map<Integer, FortOrders.SpotView> spots = new HashMap<>();
        for (FortOrders.SpotView s : v.spots()) spots.put(s.number(), s);
        for (int i = 0; i < ring.size(); i++) {
            CompoundTag t = ring.getCompound(i);
            FortOrders.SpotView s = spots.get(t.getInt("n"));
            FortGrid.Choice c = choice(t.getString("c"));
            if (s != null && c != null) out.add(new FortOrders.Pick(c, s.cellX(), s.cellZ(), wall, tier));
        }
        for (int i = 0; i < inside.size(); i++) {
            CompoundTag t = inside.getCompound(i);
            FortGrid.Choice c = choice(t.getString("c"));
            if (c != null) out.add(new FortOrders.Pick(c, t.getInt("x"), t.getInt("z"), wall, tier));
        }
        return out;
    }

    private static void put(FortOrders.View v, FortOrders.Pick k, ListTag ring, ListTag inside) {
        CompoundTag t = new CompoundTag();
        t.putString("c", k.choice().name());
        for (FortOrders.SpotView s : v.spots()) if (s.cellX() == k.cellX() && s.cellZ() == k.cellZ()) { t.putInt("n", s.number()); ring.add(t); return; }
        t.putInt("x", k.cellX()); t.putInt("z", k.cellZ());
        inside.add(t);
    }

    private static void options(ServerPlayer p, int claim, int depth, String wall, int tier, int x, int z) {
        FortOrders.View v = FortOrders.view(p, claim, depth, wall, tier);
        List<FortOrders.SpotView> all = new ArrayList<>(v.spots());
        all.addAll(v.inside());
        for (FortOrders.SpotView s : all) {
            if (s.cellX() != x || s.cellZ() != z) continue;
            boolean built = s.built() != FortGrid.Choice.NONE;
            CompoundTag t = new CompoundTag();
            t.putInt("n", s.number()); t.putInt("x", x); t.putInt("z", z); t.putBoolean("built", built);
            t.putString("title", (s.number() > 0 ? "Spot " + s.number() + (s.shape() == FortGrid.Shape.STRAIGHT ? "" : ", corner") : "Inside your land")
                    + (built ? ": " + FortOrders.label(s.built()) : ""));
            ListTag list = new ListTag();
            for (FortOrders.Option o : s.options()) {
                CompoundTag e = new CompoundTag();
                boolean none = o.choice() == FortGrid.Choice.NONE;
                e.putString("c", o.choice().name());
                e.putString("label", none ? built ? "Take it down" : "Leave it empty" : FortOrders.label(o.choice()));
                e.putString("no", none || o.why() == null ? "" : o.why());
                e.putLong("price", none ? 0 : o.price());
                list.add(e);
            }
            t.put("list", list);
            PacketDistributor.sendToPlayer(p, new Snap("opts", t));
            return;
        }
    }

    // ------------------------------------------------------------------ the whole screen
    private static void snapshot(ServerPlayer p, String kind, List<Claim> mine, int claim, int depth, String wall, int tier,
                                 ListTag ringPicks, ListTag insidePicks, Out out) {
        ServerLevel lv = p.server.overworld();
        FortOrders.View v = FortOrders.view(p, claim, depth, wall, tier);
        CompoundTag t = new CompoundTag();
        t.putInt("claim", claim); t.putInt("depth", depth); t.putInt("tier", tier); t.putString("wall", wall);
        t.put("picks", ringPicks.copy()); t.put("inside", insidePicks.copy());
        int at = index(mine, claim);
        Claim c = mine.get(at);
        t.putInt("lands", mine.size());
        t.putString("land", "Land " + (at + 1) + " of " + mine.size() + ", " + (c.x1 - c.x0 + 1) + " x " + (c.z1 - c.z0 + 1));
        t.putLong("bal", Hooks.balance.balance(p));
        t.putDouble("px", p.getX()); t.putDouble("pz", p.getZ());

        List<FortOrders.SpotView> all = new ArrayList<>(v.spots());
        all.addAll(v.inside());
        ListTag spots = new ListTag(), built = new ListTag();
        if (!all.isEmpty()) {
            int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
            for (FortOrders.SpotView s : all) { x0 = Math.min(x0, s.cellX()); z0 = Math.min(z0, s.cellZ()); x1 = Math.max(x1, s.cellX()); z1 = Math.max(z1, s.cellZ()); }
            int w = Math.min(64, x1 - x0 + 1), h = Math.min(64, z1 - z0 + 1);
            byte[] cells = new byte[w * h];
            for (FortOrders.SpotView s : all) if (s.cellX() - x0 < w && s.cellZ() - z0 < h) cells[(s.cellZ() - z0) * w + s.cellX() - x0] = (byte) (s.number() > 0 ? 2 : 1);
            t.putInt("x0", x0); t.putInt("z0", z0); t.putInt("w", w); t.putInt("h", h); t.putByteArray("cells", cells);
        }
        for (FortOrders.SpotView s : all) {
            if (s.number() > 0) {
                CompoundTag e = new CompoundTag();
                e.putInt("x", s.cellX()); e.putInt("z", s.cellZ()); e.putInt("n", s.number()); e.putBoolean("built", s.built() != FortGrid.Choice.NONE);
                String no = "";
                for (FortOrders.Option o : s.options()) if (o.choice() == FortGrid.Choice.WALL && o.why() != null) no = o.why();
                e.putString("no", s.built() != FortGrid.Choice.NONE ? "" : no);
                spots.add(e);
            }
            if (s.built() == FortGrid.Choice.NONE) continue;
            int[] n = s.number() > 0 ? new int[]{1, 1} : FortGrid.size(s.built());
            for (int dz = 0; dz < n[1]; dz++) for (int dx = 0; dx < n[0]; dx++) {
                CompoundTag e = new CompoundTag();
                e.putInt("x", s.cellX() + dx); e.putInt("z", s.cellZ() + dz); e.putString("c", s.built().name());
                built.add(e);
            }
        }
        t.put("spots", spots);
        t.put("built", built);
        t.putString("open", v.open());

        // the total, always the server's own
        ListTag info = new ListTag();
        List<FortOrders.Pick> picks = picks(p, claim, depth, wall, tier, ringPicks, insidePicks);
        String bad = v.error() == null ? "" : v.error();
        if (!picks.isEmpty() && bad.isEmpty()) {
            FortOrders.Result q = FortOrders.quote(p, claim, depth, picks);
            if (q.error() != null) bad = q.error(); else t.putLong("total", q.money());
            for (int i = 0; i < Math.min(4, q.notes().size()); i++) info.add(StringTag.valueOf(q.notes().get(i)));
        }
        t.putString("bad", bad);
        if (!bad.isEmpty()) info.add(0, StringTag.valueOf(bad));
        t.put("info", info);

        if (v.building()) {
            FortData.Order run = FortData.get(lv).running(p.getUUID());
            if (run != null) t.put("run", run(run));
        }

        ListTag warn = new ListTag();
        for (String s : warnings(p)) warn.add(StringTag.valueOf(s));
        if (v.open().startsWith("Ring open")) warn.add(StringTag.valueOf(v.open()));
        t.put("warn", warn);

        // 042 milbase: below (the weapon spots of each piece at this height, and what can be installed)
        if (net.indcomplex.milbase.MilBase.on()) {
            CompoundTag mounts = new CompoundTag();
            for (FortGrid.Choice k : FortGrid.Choice.values()) {
                ListTag m = net.indcomplex.milbase.Mounts.offer(k, wall, tier);
                if (!m.isEmpty()) mounts.put(k.name(), m);
            }
            t.put("mounts", mounts);
            t.put("weapons", net.indcomplex.milbase.Mounts.shop(p.server));
        }
        boolean command = FortOrders.hasCommandPost(p.server, p.getUUID());
        t.putBoolean("command", command);
        ListTag shop = new ListTag();
        if (command) shop(p, shop);
        t.put("shop", shop);
        ListTag guests = new ListTag();
        for (String s : FortData.get(lv).guests.getOrDefault(p.getUUID(), Set.of())) guests.add(StringTag.valueOf(s));
        t.put("guests", guests);
        t.putString("say", out.say()); t.putBoolean("ok", out.ok());
        PacketDistributor.sendToPlayer(p, new Snap(kind, t));
    }

    // ------------------------------------------------------------------ people
    private static List<HiredGuard> guards(ServerPlayer p) {
        ServerLevel lv = p.server.overworld();
        List<HiredGuard> out = new ArrayList<>();
        for (var e : GarrisonData.get(lv).roster.entrySet())
            if (p.getUUID().equals(e.getValue().getUUID("o")) && lv.getEntity(e.getKey()) instanceof HiredGuard g && g.isAlive()) out.add(g);
        return out;
    }

    private static List<CompoundDevice> guns(ServerPlayer p) {
        List<CompoundDevice> out = new ArrayList<>();
        for (CompoundDevice d : Compounds.owned(p.server.overworld(), p.getUUID()))
            if (d instanceof Mannable && !(d instanceof Emplaced e && e.gun() == Gun.SPIKE && e.auto())) out.add(d);
        return out;
    }

    private static boolean manned(CompoundDevice d, List<HiredGuard> guards) {
        if (((Mannable) d).crew() != null) return true;
        for (HiredGuard g : guards) if (d.devicePos().equals(g.gunPost())) return true;
        return false;
    }

    private static List<String> warnings(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        List<HiredGuard> guards = guards(p);
        int lonely = 0, empty = 0;
        for (CompoundDevice d : guns(p)) if (!manned(d, guards)) lonely++;
        for (CompoundDevice d : Compounds.owned(p.server.overworld(), p.getUUID())) if (d instanceof AmmoDumpBE a && a.total() == 0) empty++;
        if (lonely > 0) out.add(lonely == 1 ? "1 gun without a gunner." : lonely + " guns without a gunner.");
        if (empty > 0) out.add(empty == 1 ? "An ammo dump is empty." : empty + " ammo dumps are empty.");
        return out;
    }

    /** One crew order per free gun. Up to four guards posted at the Security Office or Command Center stay there. */
    private static Out man(ServerPlayer p) {
        List<HiredGuard> guards = guards(p);
        List<BlockPos> command = CommandPlaces.posts(p.server, p.getUUID());
        List<HiredGuard> free = new ArrayList<>();
        int kept = 0;
        for (HiredGuard g : guards) {
            if (g.gunPost() != null) continue;
            if (net.indcomplex.milbase.Mounts.posted(p.server, g.getUUID())) continue;
            BlockPos at = g.crewingAt();
            if (at != null) { g.orderCrew(at); continue; }
            if (kept < 4 && command.stream().anyMatch(c -> g.blockPosition().closerThan(c, 12))) { kept++; continue; }
            free.add(g);
        }
        int sent = net.indcomplex.milbase.Mounts.fill(p, free, net.indcomplex.milbase.SpotKind.MOUNT), left = 0;   // 042 milbase: guns on a numbered spot get a lasting gunner
        for (CompoundDevice d : guns(p)) {
            if (manned(d, guards)) continue;
            HiredGuard best = null;
            for (HiredGuard g : free) if (best == null || g.blockPosition().distSqr(d.devicePos()) < best.blockPosition().distSqr(d.devicePos())) best = g;
            if (best == null || !best.orderCrew(d.devicePos())) { left++; continue; }
            free.remove(best);
            sent++;
        }
        if (sent == 0 && left == 0) return Out.yes("Every gun already has a gunner.");
        if (left > 0) return Out.no(sent + " guards sent to guns, " + left + " guns still without one. Hire more guards.");
        return Out.yes(sent == 1 ? "1 guard sent to his gun." : sent + " guards sent to their guns.");
    }

    /** Spreads the guards that have no gun over the posts of the finished pieces: Security Office and Command Center first. */
    private static Out post(ServerPlayer p) {
        List<BlockPos> spots = new ArrayList<>();
        for (BlockPos c : CommandPlaces.posts(p.server, p.getUUID())) for (int i = 0; i < 4; i++) spots.add(c);
        spots.addAll(FortOrders.marks(p.server, p.getUUID(), "guard"));
        // 042 milbase: below (numbered posts first: they are kept after a fight, a respawn and a restart)
        List<HiredGuard> idle = new ArrayList<>();
        for (HiredGuard g : guards(p)) if (g.gunPost() == null && g.crewingAt() == null && !net.indcomplex.milbase.Mounts.posted(p.server, g.getUUID())) idle.add(g);
        int fixed = net.indcomplex.milbase.Mounts.fill(p, idle, net.indcomplex.milbase.SpotKind.GUARD);
        spots.removeIf(q -> net.indcomplex.milbase.Mounts.taken(p.server, q));
        if (spots.isEmpty() && fixed > 0) return Out.yes(fixed == 1 ? "1 guard posted." : fixed + " guards posted.");
        if (spots.isEmpty()) return Out.no("No guard posts yet: build a Security Office, a checkpoint or a tower first.");
        int n = 0;
        for (HiredGuard g : idle) {
            if (n >= spots.size()) break;
            if (g.orderGuard(spots.get(n))) n++;
        }
        n += fixed;
        if (n == 0) return Out.no("No guard is free to post. Hire guards, or they are all on guns.");
        return Out.yes(n == 1 ? "1 guard posted." : n + " guards posted.");
    }

    // ------------------------------------------------------------------ arms and guards
    private static final String[] ARMS = {"sentry_light", "sentry_rifle", "sentry_heavy", "sentry_50", "sentry_cram", "sentry_bofors", "sentry_5in",
            "mg_30cal", "recoilless_rifle", "tow_launcher", "spike_launcher",
            "rifle_ammo", "ammo_762_box", "ammo_50bmg_can", "ammo_20mm_belt", "ammo_50mm_flak_can", "ammo_5in_shell",
            "ammo_30cal_can", "recoilless_shell", "tow_missile", "spike_missile"};

    private static String company(String id) {
        for (String c : new String[]{Sentry.COMPANY, Fortify.COMPANY})
            if (Companies.ALL.containsKey(c) && Catalog.sells(c, "indcomplex:" + id, day)) return c;
        return null;
    }
    private static long day;

    /** The market's own price at the company that makes it; no price of our own. */
    private static void shop(ServerPlayer p, ListTag out) {
        day = net.indcomplex.core.Days.of(p.server.overworld());
        int have = GarrisonData.get(p.server.overworld()).staffCount(p.getUUID()), cap = Garrison.cap(p);
        // sitesec: the count and limit of the site a hire from here goes to
        if (net.indcomplex.garrison.GuardSites.on()) {
            var x = GarrisonNet.siteFor(p);
            have = x == null ? 0 : net.indcomplex.garrison.GuardSites.count(p.server, x);
            cap = x == null ? 0 : net.indcomplex.garrison.GuardSites.cap(p.server, x);
        }
        for (Tier t : Tier.values()) out.add(row("guard:" + t.ordinal(), t.title + " guard, " + have + " of " + cap, t.hire));
        out.add(row("runner", "Ammo runner", Tier.RUNNER_HIRE));
        for (String id : ARMS) {
            String c = company(id);
            if (c != null) out.add(row("indcomplex:" + id, "", Catalog.unit(c, "indcomplex:" + id, day, 1)));
        }
    }
    private static CompoundTag row(String id, String label, long price) {
        CompoundTag t = new CompoundTag();
        t.putString("id", id); t.putString("label", label); t.putLong("price", price);
        return t;
    }

    private static Out buy(ServerPlayer p, String id) {
        if (!FortOrders.hasCommandPost(p.server, p.getUUID())) return Out.no("Sold here once your Security Office or Command Center stands.");
        if (id.equals("runner")) { GarrisonNet.hireFor(p, true, 0); return Out.NONE; }
        for (Tier t : Tier.values()) if (id.equals("guard:" + t.ordinal())) { GarrisonNet.hireFor(p, false, t.ordinal()); return Out.NONE; }
        for (String a : ARMS) {
            if (!id.equals("indcomplex:" + a)) continue;
            day = net.indcomplex.core.Days.of(p.server.overworld());
            String c = company(a);
            var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElse(null);
            if (c == null || item == null) return Out.no("Not sold at the moment.");
            long price = Catalog.unit(c, id, day, 1);
            if (price <= 0 || !Hooks.charge.charge(p, price, "Defenses: " + a)) return Out.no("Not enough money.");
            Hooks.deliver.deliver(p, List.of(new ItemStack(item)), "Bastion Works");
            return Out.yes("Bought. It is on its way to you.");
        }
        return Out.no("Not sold here.");
    }

    // ------------------------------------------------------------------ /indc check fortpeople
    private static void check(Checks.Report r) {
        r.check("a guest is matched whatever the capitals", FortGate.guest(Set.of("Steve_1"), "steve_1") && !FortGate.guest(Set.of("Steve_1"), "Alex"));
        ServerLevel lv = r.server.overworld();
        r.check("a gate with nobody near stays shut", !FortGate.mayOpen(lv, new UUID(1, 2), new net.minecraft.world.phys.AABB(0, 250, 0, 6, 254, 1), null));
        day = net.indcomplex.core.Days.of(lv);
        for (String id : ARMS) {
            String c = company(id);
            r.check("arms list: " + id + " is sold and priced", BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath("indcomplex", id))
                    && c != null && Catalog.unit(c, "indcomplex:" + id, day, 1) > 0);
        }
        r.done();
    }

    // ------------------------------------------------------------------ guests
    private static Out guest(ServerPlayer p, String name, boolean add) {
        FortData data = FortData.get(p.server.overworld());
        if (!name.matches("[A-Za-z0-9_]{3,16}")) return Out.no("That is not a player name.");
        Set<String> names = data.guests.computeIfAbsent(p.getUUID(), k -> new LinkedHashSet<>());
        boolean changed = false;
        if (!add) changed = names.removeIf(n -> n.equalsIgnoreCase(name));
        else if (names.size() >= 32) return Out.no("The guest list is full.");
        else if (!FortGate.guest(names, name)) changed = names.add(name);
        if (names.isEmpty()) data.guests.remove(p.getUUID());
        if (changed) data.setDirty();
        return Out.yes(add ? name + " is a guest: gates open and guards hold fire." : name + " is off the guest list.");
    }
}
