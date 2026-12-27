/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.tech.office;

import net.indcomplex.business.BizData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Reg;
import net.indcomplex.tech.OfficeLinks;
import net.indcomplex.tech.Tech;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

public final class OfficeNet {
    private OfficeNet() {}

    static final double REACH = 8;
    /** Set by the client at startup; stays a no-op on a dedicated server. */
    public static Consumer<CompoundTag> clientHandler = d -> {};

    /** action: refresh, signin, signout, pick (arg = company id, "" = all), open. */
    public record Req(BlockPos pos, String action, String arg) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("office_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeBlockPos(v.pos); b.writeUtf(v.action, 16); b.writeUtf(v.arg, 64); },
                b -> new Req(b.readBlockPos(), b.readUtf(16), b.readUtf(64)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("office_state"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of((b, v) -> b.writeNbt(v.data), b -> new Snap(b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1").optional();
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.data() == null ? new CompoundTag() : p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> handle(sp, p.pos(), p.action(), p.arg()));
        });
    }

    // ------------------------------------------------------------------ signing in (memory only: a restart signs everyone out)

    private record Session(ResourceKey<Level> dim, BlockPos pos) {}
    private static final Map<UUID, Session> SIGNED = new HashMap<>();

    static void signOut(UUID u) { SIGNED.remove(u); }
    static void clear() { SIGNED.clear(); }

    private static boolean signed(ServerPlayer p, BlockPos pos) {
        Session s = SIGNED.get(p.getUUID());
        return s != null && s.pos.equals(pos) && s.dim == p.level().dimension();
    }

    public static boolean atSignedInComputer(ServerPlayer p) {
        Session s = SIGNED.get(p.getUUID());
        return s != null && s.dim == p.level().dimension() && refuse(p, s.pos) == null;
    }

    /** Why this player cannot use the computer at pos right now, or null. */
    static String refuse(ServerPlayer p, BlockPos pos) {
        ServerLevel lv = p.serverLevel();
        if (!Tech.on()) return TechOffice.OFF;
        if (p.isSpectator() || !p.isAlive() || p.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) > REACH * REACH)
            return "Stand at the computer to use it.";
        if (!ChunkGate.has(lv, pos) || !(lv.getBlockEntity(pos) instanceof OfficeBE be)) return "That computer is gone.";
        if (!TechOffice.mayUse(p, lv, pos, be)) return TechOffice.belongs(be);
        if (!TechOffice.runs(be.getBlockState().getValue(OfficeBlock.KIND), TechOffice.powered(lv, pos)))
            return "The computer has no power. Run a generator near it, or order town power for this property in the tablet's Town power app. A laptop works without power.";
        return null;
    }

    static void open(ServerPlayer p, BlockPos pos) {
        String why = refuse(p, pos);
        if (why != null) { p.displayClientMessage(Component.literal(why), false); return; }
        OfficeBlock.refresh(p.serverLevel(), pos, p.serverLevel().getBlockState(pos));
        CompoundTag t = state(p, pos, "");
        t.putBoolean("open", true);
        send(p, t);
    }

    private static void send(ServerPlayer p, CompoundTag t) {
        if (!(p instanceof net.neoforged.neoforge.common.util.FakePlayer) && p.connection != null && p.connection.hasChannel(Snap.TYPE)) PacketDistributor.sendToPlayer(p, new Snap(t));
    }

    /** Runs one action and returns the sentence that was shown ("" = nothing to say). */
    static String handle(ServerPlayer p, BlockPos pos, String action, String arg) {
        String why = refuse(p, pos);
        if (why != null) {
            signOut(p.getUUID());
            CompoundTag t = new CompoundTag();
            t.putLong("pos", pos.asLong()); t.putBoolean("close", true);
            send(p, t);
            p.displayClientMessage(Component.literal(why), false);
            return why;
        }
        OfficeBE be = (OfficeBE) p.serverLevel().getBlockEntity(pos);
        BizData bd = BizData.get(p.server);
        String msg = "";
        switch (action) {
            case "refresh" -> {}
            case "signin" -> SIGNED.put(p.getUUID(), new Session(p.level().dimension(), pos.immutable()));
            case "signout" -> signOut(p.getUUID());
            case "pick", "open" -> {
                if (!signed(p, pos)) msg = "Sign in first.";
                else if (action.equals("pick")) {
                    if (!arg.isEmpty() && !bd.biz.containsKey(arg)) msg = "That company is closed.";
                    else if (!arg.isEmpty() && !member(bd, p.getUUID(), arg)) msg = "You are not in that company.";
                    else be.pick(p.getUUID(), arg);
                } else {
                    String pick = validPick(bd, p.getUUID(), be.pick(p.getUUID()));
                    if (openControls(p, bd, pick)) return "";
                    CompoundTag t = state(p, pos, "");
                    t.putBoolean("business", true);
                    send(p, t);
                    return "";
                }
            }
            default -> msg = "";
        }
        send(p, state(p, pos, msg));
        return msg;
    }

    static boolean member(BizData bd, UUID u, String bizId) {
        BizData.Biz b = bd.biz.get(bizId);
        return b != null && b.members.containsKey(u);
    }

    static String validPick(BizData bd, UUID u, String pick) { return !pick.isEmpty() && member(bd, u, pick) ? pick : ""; }

    static List<BizData.Biz> companies(BizData bd, UUID u) {
        List<BizData.Biz> l = new ArrayList<>();
        for (BizData.Biz b : bd.biz.values()) if (b.members.containsKey(u)) l.add(b);
        return l;
    }

    /**
     * The headquarters screens when they are linked, else the Companies app. False = neither exists here: the client opens
     * the Business app. Picking one company only changes which one the screens show, never who pays.
     */
    private static boolean openControls(ServerPlayer p, BizData bd, String pick) {
        var hq = OfficeLinks.open;
        if (hq != null) { hq.accept(p, pick); return true; }
        if (!pick.isEmpty() && !pick.equals(bd.memberOf.get(p.getUUID()))) { bd.memberOf.put(p.getUUID(), pick); bd.setDirty(); }
        var cmds = p.server.getCommands();
        if (cmds.getDispatcher().getRoot().getChild("companies") == null) return false;
        cmds.performPrefixedCommand(p.createCommandSourceStack().withSuppressedOutput(), "companies");
        return true;
    }

    private static CompoundTag state(ServerPlayer p, BlockPos pos, String msg) {
        BizData bd = BizData.get(p.server);
        OfficeBE be = (OfficeBE) p.serverLevel().getBlockEntity(pos);
        OfficeBlock.Kind kind = be.getBlockState().getValue(OfficeBlock.KIND);
        CompoundTag t = new CompoundTag();
        t.putLong("pos", pos.asLong());
        t.putString("kind", kind.label);
        t.putString("power", !TechOffice.powered(p.serverLevel(), pos) ? "Running on battery" : kind == OfficeBlock.Kind.LAPTOP ? "Plugged in, battery full" : "Power on");
        t.putString("user", p.getGameProfile().getName());
        t.putString("msg", msg);
        boolean in = signed(p, pos);
        t.putBoolean("signed", in);
        if (!in) return t;   // nothing about money before signing in
        String pick = validPick(bd, p.getUUID(), be.pick(p.getUUID()));
        t.putString("pick", pick);
        ListTag l = new ListTag();
        for (BizData.Biz b : companies(bd, p.getUUID())) {
            CompoundTag c = new CompoundTag();
            c.putString("id", b.id); c.putString("name", b.name); c.putLong("bal", b.balance); c.putInt("color", b.color);
            c.putString("role", BizData.ROLE[Math.max(0, Math.min(2, b.role(p.getUUID())))]);
            l.add(c);
        }
        t.put("list", l);
        t.put("pipe", net.indcomplex.chips.FabPipeline.snapshot(p.server, p.getUUID(), pick));
        return t;
    }
}
