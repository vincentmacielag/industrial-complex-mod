/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.power;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Two small payloads: the server sends a snapshot (generator or town power), the client sends actions. */
public final class PowerNet {
    private PowerNet() {}

    public record Snap(String kind, CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("power_snap"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Snap> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Snap::kind, ByteBufCodecs.COMPOUND_TAG, Snap::tag, Snap::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(String action, CompoundTag args) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("power_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Act::action, ByteBufCodecs.COMPOUND_TAG, Act::args, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.power.PowerClient.snapshot(p.kind(), p.tag())));
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) act(sp, p.action(), p.args());
        }));
    }

    public static String timeText(int ticks) {
        int s = ticks / 20;
        return s >= 3600 ? (s / 3600) + " h " + (s / 60 % 60) + " min" : (s / 60) + ":" + String.format("%02d", s % 60) + " min";
    }

    static CompoundTag genTag(ServerPlayer p, GeneratorBE be) {
        ServerLevel l = (ServerLevel) be.getLevel();
        CompoundTag t = new CompoundTag();
        t.putLong("pos", be.getBlockPos().asLong());
        t.putString("name", be.gen.type.display); t.putInt("tier", be.gen.ordinal());
        t.putBoolean("on", be.running); t.putBoolean("enabled", be.enabled); t.putBoolean("free", be.gen.free);
        t.putInt("fuel", be.fuel); t.putInt("water", be.water); t.putInt("charge", be.charge); t.putInt("cap", be.gen == Gen.SOLAR ? be.cap() : be.gen.cap);
        t.putInt("bat", be.batteries);
        t.putInt("range", be.range()); t.putString("fuelText", be.gen.fuelText);
        t.putInt("lights", PowerGrid.countLights(l, be.getBlockPos(), be.range()));
        t.putBoolean("mine", Hooks.canBuild.can(p, be.getBlockPos()));
        String why = "";
        if (be.enabled && !be.running) {
            why = switch (be.gen) {
                case SOLAR -> "No sun and the battery is empty";
                case WIND -> "No open sky above, or a thunderstorm";
                case STEAM -> be.fuel <= 0 && be.water <= 0 ? "Needs fuel and water" : be.water <= 0 ? "Needs water (bucket or pump)" : "Needs fuel";
                default -> "Out of fuel";
            };
        }
        t.putString("why", why);
        var site = net.indcomplex.turnkey.power.SiteData.get(p.server.overworld()).gens.containsKey(be.getBlockPos().asLong()) && l == p.server.overworld()
                && net.indcomplex.turnkey.power.SiteKw.supply(be.gen.ordinal()) > 0
                ? net.indcomplex.property.PropertyData.get(l).claimAt(be.getBlockPos().getX(), be.getBlockPos().getZ()) : null;
        t.putString("site", net.indcomplex.turnkey.power.SitePower.line(p.server, site));
        t.putBoolean("covered", site != null && net.indcomplex.turnkey.power.SitePower.covered(p.server.overworld(), site));
        TurbinePump.tag(p, be, t);
        return t;
    }

    public static void openGen(ServerPlayer p, GeneratorBE be) {
        TurbinePump.forget(p);
        net.indcomplex.IndComplex.LOG.info("power: open generator screen for {} at {}", p.getName().getString(), be.getBlockPos().toShortString());
        PacketDistributor.sendToPlayer(p, new Snap("gen_open", genTag(p, be)));
    }

    static void act(ServerPlayer p, String action, CompoundTag a) {
        ServerLevel l = p.serverLevel();
        switch (action) {
            case "gen_toggle", "gen_refresh" -> {
                BlockPos pos = BlockPos.of(a.getLong("pos"));
                if (pos.distSqr(p.blockPosition()) > 12 * 12 || !net.indcomplex.core.ChunkGate.has(l, pos) || !(l.getBlockEntity(pos) instanceof GeneratorBE be)) return;
                if (action.equals("gen_toggle")) {
                    if (!Hooks.canBuild.can(p, pos)) { p.displayClientMessage(Component.literal("This generator is on someone else's property."), true); return; }
                    be.enabled = !be.enabled; be.sync();
                    if (!be.enabled && be.running) { be.running = false; PowerGrid.genChanged(l, be); }
                }
                PacketDistributor.sendToPlayer(p, new Snap("gen", genTag(p, be)));
            }
            case "pump_one", "pump_all" -> {
                BlockPos pos = BlockPos.of(a.getLong("pos"));
                if (pos.distSqr(p.blockPosition()) > 12 * 12 || !net.indcomplex.core.ChunkGate.has(l, pos) || !(l.getBlockEntity(pos) instanceof GeneratorBE be)) return;
                String why = TurbinePump.install(p, l, pos, action.equals("pump_all"), a.getLong("shown"));
                TurbinePump.forget(p);
                if (why.isEmpty()) l.playSound(null, pos, net.minecraft.sounds.SoundEvents.ANVIL_USE, net.minecraft.sounds.SoundSource.BLOCKS, 0.5f, 1.4f);
                CompoundTag t = genTag(p, be);
                t.putBoolean("pumpOk", why.isEmpty());
                t.putString("pumpSay", why.isEmpty() ? "Installed. Paid " + net.indcomplex.economy.Money.fmt(a.getLong("shown")) + "." : why);
                PacketDistributor.sendToPlayer(p, new Snap("gen", t));
            }
            case "town_refresh" -> PacketDistributor.sendToPlayer(p, new Snap("town", TownPower.snapshot(p)));
            case "town_sub" -> {
                TownPower.setSubscribed(p, a.getString("key"), a.getBoolean("sub"));
                PacketDistributor.sendToPlayer(p, new Snap("town", TownPower.snapshot(p)));
            }
            default -> {}
        }
    }
}
