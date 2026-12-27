/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import net.indcomplex.core.Reg;
import net.indcomplex.property.PropertyData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Builders app and planners: the client asks, the server checks and answers with the price list and the player's jobs. */
public final class ConstructNet {
    private ConstructNet() {}
    private static final int REACH = 200;

    public record Req(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("construct_req"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Req> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Req::tag, Req::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("construct_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.TRUSTED_COMPOUND_TAG, State::tag, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** Set by the client; the server never touches them. */
    public static volatile Consumer<CompoundTag> clientState = t -> {};
    public static volatile Consumer<String> openPlanner = t -> {};

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> clientState.accept(p.tag())));
        net.indcomplex.campus.Flat.build = ConstructNet::again;
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> handle(sp, p.tag())); });
    }

    private static boolean queued;
    static void again(ServerPlayer p, CompoundTag t) {
        queued = true;
        try { handle(p, t); } finally { queued = false; }
    }

    static void handle(ServerPlayer p, CompoundTag t) {
        String a = t.getString("a");
        Jobs.Result r = null;
        String ok = "";
        switch (a) {
            case "build" -> {
                if (t.getString("what").startsWith("launch_") && !net.indcomplex.turnkey.Turnkey.on()) r = Jobs.Result.no(net.indcomplex.turnkey.Turnkey.OFF);
                else if (queued || near(p, t.getInt("x"), t.getInt("z"))) try {
                    Jobs.request = t;
                    Jobs.sure = t.getBoolean("sure");
                    Jobs.later = () -> { if (!p.hasDisconnected()) again(p, t); };
                    r = Jobs.order(p, t.getString("firm"), t.getString("what"), t.getInt("tier"), t.getInt("style"), t.getInt("rot"), t.getInt("x"), t.getInt("z"), false, false);
                } finally { Jobs.sure = false; Jobs.later = null; Jobs.request = null; }
                if (r != null && r.error() == null && t.getBoolean("equip")) net.indcomplex.turnkey.install.InstallNet.withBuilding(p, r.site(), t.getString("set"), t.getBoolean("gens"));
                // 042 milbase: below (weapons chosen for its mounts and sentry spots: a second payment with its own line)
                if (r != null && r.error() == null) {
                    String arms = net.indcomplex.milbase.Mounts.fromPacket(p, r.site(), t);
                    if (!arms.isEmpty()) p.sendSystemMessage(Component.literal("[Construction] " + arms));
                }
                ok = "Work has started";
            }
            case "wall" -> {
                if (near(p, t.getInt("x"), t.getInt("z")) && near(p, t.getInt("x2"), t.getInt("z2")))
                    r = Jobs.orderWall(p, t.getString("firm"), t.getString("what"), t.getInt("tier"), t.getInt("x"), t.getInt("z"), t.getInt("x2"), t.getInt("z2"),
                            t.contains("gate") ? BlockPos.of(t.getLong("gate")) : null, false, false);
                ok = "Work has started";
            }
            case "upgrade" -> { try { Jobs.sure = t.getBoolean("sure"); r = Jobs.upgrade(p, t.getInt("id"), false); } finally { Jobs.sure = false; } ok = "Upgrade started"; }
            case "cancel" -> { r = Jobs.cancel(p, t.getInt("id")); ok = r.site() != null && RadarBuild.is(r.site().what) ? "Cancelled. The whole site is cleared. Refund" : "Cancelled. What is built stays. Refund"; }
            case "clean" -> { r = Jobs.clean(p, t.getInt("id")); ok = "The crew cleans up the ground now. It is free"; }
            default -> {}
        }
        String msg = r == null ? "" : r.error() != null ? r.error() : ok + (r.price() > 0 ? ": " + Jobs.money(r.price()) : "") + "." + r.note();
        boolean wait = r != null && "wait".equals(r.ask());
        if (r != null) p.sendSystemMessage(Component.literal("[Construction] " + msg).withStyle(wait ? ChatFormatting.YELLOW : r.error() != null ? ChatFormatting.RED : ChatFormatting.GREEN));
        if (!a.equals("open") && r == null) return;
        CompoundTag out = state(p, msg);
        if (r != null && r.ask() != null && !wait) {
            CompoundTag again = t.copy();
            again.putBoolean("sure", true);
            out.putString("ask", r.ask());
            out.put("again", again);
        }
        PacketDistributor.sendToPlayer(p, new State(out));
    }

    private static boolean near(ServerPlayer p, int x, int z) {
        boolean ok = Math.abs(x - p.getBlockX()) <= REACH && Math.abs(z - p.getBlockZ()) <= REACH;
        if (!ok) p.sendSystemMessage(Component.literal("[Construction] Too far away: stand closer to the site.").withStyle(ChatFormatting.RED));
        return ok;
    }

    /** {width, depth, height} of every piece, tier and style, measured once from the plans. */
    private static final Map<String, int[]> SIZES = new HashMap<>();
    static int[] size(Catalogue.Piece p, int tier, int asked) {
        int style = Plans.styleNow(p, asked);
        return SIZES.computeIfAbsent(p.id() + "/" + tier + "/" + style, k -> {
            Plans.Local l = Plans.local(p, tier, style);
            if (l == null || l.b.isEmpty()) return new int[]{1, 1, 1};
            int ax = 999, ay = 999, az = 999, bx = -999, by = -999, bz = -999;
            for (BlockPos q : l.b.keySet()) {
                ax = Math.min(ax, q.getX()); ay = Math.min(ay, q.getY()); az = Math.min(az, q.getZ());
                bx = Math.max(bx, q.getX()); by = Math.max(by, q.getY()); bz = Math.max(bz, q.getZ());
            }
            boolean hall = Halls.is(p.id());   // a hall's footprint is its whole template, empty edge rows included
            return new int[]{hall ? l.w : bx - ax + 1, hall ? l.d : bz - az + 1, Math.max(3, by)};
        });
    }

    static CompoundTag state(ServerPlayer p, String msg) {
        CompoundTag t = new CompoundTag();
        t.putString("msg", msg);
        ListTag firms = new ListTag();
        for (Catalogue.Firm f : Catalogue.firms()) {
            CompoundTag c = new CompoundTag(); c.putString("id", f.id()); c.putString("name", f.name()); c.putString("blurb", f.blurb());
            c.putBoolean("fac", f.facilities()); c.putBoolean("fort", f.fort()); c.putDouble("mult", f.mult()); firms.add(c);
        }
        t.put("firms", firms);
        ListTag pieces = new ListTag();
        for (Catalogue.Piece x : Catalogue.pieces()) {
            if (x.id().equals("barracks") && !net.indcomplex.core.Lanes.on("sitesec")) continue;
            if (!Catalogue.offered(x.id())) continue;
            if (x.id().startsWith("launch_") && !net.indcomplex.turnkey.Turnkey.on()) continue;
            CompoundTag c = new CompoundTag(); c.putString("id", x.id()); c.putString("label", x.label()); c.putString("group", x.group()); c.putBoolean("fort", x.fort());
            ListTag names = new ListTag(); for (String s : x.tierNames()) names.add(StringTag.valueOf(s)); c.put("tiers", names);
            c.putLongArray("base", x.base());
            ListTag styles = new ListTag(); for (String s : x.styles()) styles.add(StringTag.valueOf(s)); c.put("styles", styles);
            ListTag sizes = new ListTag();
            for (int tier = 0; tier < x.tiers(); tier++) for (int s = 0; s < Math.max(1, x.styles().size()); s++) sizes.add(new net.minecraft.nbt.IntArrayTag(size(x, tier, s)));
            c.put("sizes", sizes);
            c.put("eq", net.indcomplex.turnkey.install.InstallNet.offer(p.server.overworld(), x.id()));
            // 042 milbase: below (per tier the weapon spots that can be filled with the order)
            ListTag mounts = new ListTag();
            for (int tier = 0; tier < x.tiers(); tier++) { CompoundTag m = new CompoundTag(); m.put("spots", net.indcomplex.milbase.Mounts.offer(x.id(), tier)); mounts.add(m); }
            c.put("mounts", mounts);
            pieces.add(c);
        }
        t.put("pieces", pieces);
        if (net.indcomplex.milbase.MilBase.on()) t.put("weapons", net.indcomplex.milbase.Mounts.shop(p.server));   // 042 milbase
        ListTag walls = new ListTag();
        for (Catalogue.Wall w : Catalogue.walls()) {
            CompoundTag c = new CompoundTag(); c.putString("id", w.id()); c.putString("label", w.label());
            ListTag names = new ListTag(); for (String s : w.tiers()) names.add(StringTag.valueOf(s)); c.put("tiers", names);
            c.putLongArray("base", w.perCell()); c.putIntArray("h", w.heights()); walls.add(c);
        }
        t.put("walls", walls);
        ListTag grounds = new ListTag();
        for (ConstructData.Site s : ConstructData.get(p.server.overworld()).sites.values())
            if (s.done && s.what.equals("launch_ground") && p.getUUID().equals(s.owner)) grounds.add(new net.minecraft.nbt.IntArrayTag(new int[]{s.x0b, s.z0b, s.x1b, s.z1b, s.cx, s.cz, s.rot}));
        t.put("grounds", grounds);
        t.putLongArray("gatePrice", Catalogue.gatePrice.clone());
        ListTag jobs = new ListTag();
        java.util.Set<String> fit = new java.util.HashSet<>();
        if (net.indcomplex.turnkey.Turnkey.on()) for (var at : net.indcomplex.turnkey.install.Install.targets(p)) fit.add(at.key());
        for (ConstructData.Site s : ConstructData.get(p.server.overworld()).sites.values()) {
            if (!s.owner.equals(p.getUUID())) continue;
            if (s.what.startsWith("fort_")) continue;
            CompoundTag c = new CompoundTag(); c.putInt("id", s.id);
            Catalogue.Piece x = Catalogue.piece(s.what); Catalogue.Wall w = Catalogue.wall(s.what);
            c.putString("label", s.what.equals("campus_fence") ? "Site fence" : s.wall && w != null ? w.label() : BuildMenu.title(s.what) != null ? BuildMenu.title(s.what) : x != null ? x.label() : s.what);
            c.putInt("tier", s.tier); c.putBoolean("done", s.done); c.putInt("pct", s.progress()); c.putInt("x", s.cx); c.putInt("z", s.cz);
            if (!s.done && RadarBuild.is(s.what)) c.putLong("clears", RadarBuild.back(p.server.overworld(), s));   // 043 radarstation: Cancel takes all of it away
            c.putLong("up", Jobs.upgradeCost(s)); c.putBoolean("fit", fit.contains("s" + s.id));
            c.putString("noclean", GroundWork.cannot(p.server.overworld(), s)); jobs.add(c);
        }
        t.put("jobs", jobs);
        t.putInt("claims", net.indcomplex.compound.Compounds.territory(p.server, p.getUUID()).size());
        return t;
    }
}
