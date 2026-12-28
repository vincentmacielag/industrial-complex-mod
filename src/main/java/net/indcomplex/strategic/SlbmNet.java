/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.strategic;

import net.indcomplex.business.Business;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Nation;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.NavyRules;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.naval.inside.InsideStations;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Networking for the Interactive MIRV Target Selection & SLBM Launch Control Console.
 */
public final class SlbmNet {
    private SlbmNet() {}

    public static final int RANGE_TRIDENT = 12_000;
    public static final int RANGE_BULAVA = 8_000;
    public static final int MAX_MIRV_TRIDENT = 4;
    public static final int MAX_MIRV_BULAVA = 3;

    public record OpenReq(int shipId) implements CustomPacketPayload {
        public static final Type<OpenReq> TYPE = new Type<>(Reg.id("slbm_open"));
        public static final StreamCodec<FriendlyByteBuf, OpenReq> CODEC = StreamCodec.of(
                (b, v) -> b.writeVarInt(v.shipId),
                b -> new OpenReq(b.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** S2C: Live snapshot of SSBN status, ammo, nations, and launch response note. */
    public record Sync(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(Reg.id("slbm_sync"));
        public static final StreamCodec<FriendlyByteBuf, Sync> CODEC = StreamCodec.of(
                (b, v) -> b.writeNbt(v.data),
                b -> new Sync(safeNbt(b.readNbt())));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** C2S: Authorize and launch an SLBM with 1..4 MIRV target coordinates. */
    public record Launch(int shipId, boolean nuclear, int[] targetXs, int[] targetZs) implements CustomPacketPayload {
        public static final Type<Launch> TYPE = new Type<>(Reg.id("slbm_launch"));
        public static final StreamCodec<FriendlyByteBuf, Launch> CODEC = StreamCodec.of(
                (b, v) -> {
                    b.writeVarInt(v.shipId);
                    b.writeBoolean(v.nuclear);
                    int n = Math.min(4, Math.min(v.targetXs.length, v.targetZs.length));
                    b.writeVarInt(n);
                    for (int i = 0; i < n; i++) {
                        b.writeVarInt(v.targetXs[i]);
                        b.writeVarInt(v.targetZs[i]);
                    }
                },
                b -> {
                    int sid = b.readVarInt();
                    boolean nuk = b.readBoolean();
                    int n = Math.max(0, Math.min(4, b.readVarInt()));
                    int[] xs = new int[n];
                    int[] zs = new int[n];
                    for (int i = 0; i < n; i++) {
                        xs[i] = b.readVarInt();
                        zs[i] = b.readVarInt();
                    }
                    return new Launch(sid, nuk, xs, zs);
                });
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** S2C: Triggers client-side War Thunder nuclear flash, expanding 3D mushroom cloud, shockwave & camera shake. */
    public record NukeDetonation(double x, double y, double z, int blastRadius, int durationTicks) implements CustomPacketPayload {
        public static final Type<NukeDetonation> TYPE = new Type<>(Reg.id("nuke_detonation"));
        public static final StreamCodec<FriendlyByteBuf, NukeDetonation> CODEC = StreamCodec.of(
                (b, v) -> {
                    b.writeDouble(v.x);
                    b.writeDouble(v.y);
                    b.writeDouble(v.z);
                    b.writeVarInt(v.blastRadius);
                    b.writeVarInt(v.durationTicks);
                },
                b -> new NukeDetonation(b.readDouble(), b.readDouble(), b.readDouble(), b.readVarInt(), b.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    @FunctionalInterface
    public interface NukeDetonationHandler {
        void onDetonation(double x, double y, double z, int blastRadius, int durationTicks);
    }

    private static CompoundTag safeNbt(CompoundTag t) { return t == null ? new CompoundTag() : t; }

    /** Wired on client setup by StrategicClient. */
    public static Consumer<CompoundTag> clientHandler = t -> {};
    /** Wired on client setup by StrategicClient for nuclear flash + 3D mushroom cloud VFX. */
    public static NukeDetonationHandler nukeDetonationHandler = (x, y, z, r, dur) -> {};

    public static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1").optional();
        r.playToServer(OpenReq.TYPE, OpenReq.CODEC, (pkt, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) sendSync(sp, pkt.shipId(), true, "");
        }));
        r.playToServer(Launch.TYPE, Launch.CODEC, (pkt, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) handleLaunch(sp, pkt);
        }));
        r.playToClient(Sync.TYPE, Sync.CODEC, (pkt, ctx) -> ctx.enqueueWork(() -> clientHandler.accept(pkt.data())));
        r.playToClient(NukeDetonation.TYPE, NukeDetonation.CODEC, (pkt, ctx) -> ctx.enqueueWork(() ->
                nukeDetonationHandler.onDetonation(pkt.x(), pkt.y(), pkt.z(), pkt.blastRadius(), pkt.durationTicks())));
    }

    /** Broadcasts nuclear detonation VFX (blinding white flash, 3D mushroom cloud, shockwave) to all players within 2,400 blocks. */
    public static void sendNukeDetonation(ServerLevel sl, double x, double y, double z, int blastRadius, int durationTicks) {
        NukeDetonation pkt = new NukeDetonation(x, y, z, blastRadius, durationTicks);
        for (ServerPlayer sp : sl.players()) {
            if (sp.distanceToSqr(x, y, z) <= 2400.0 * 2400.0) {
                PacketDistributor.sendToPlayer(sp, pkt);
            }
        }
    }

    /** Server helper (e.g. from /indc slbm) to open the SLBM Launch Console for a player. */
    public static void openForPlayer(ServerPlayer sp, int shipId) {
        sendSync(sp, shipId, true, "");
    }

    // ------------------------------------------------------------------ Ship resolution & validation
    private record SubContext(FleetShip ship, int variant, int maxMirv, int cep, int maxRange, String label, String error) {}

    private static SubContext resolveSub(ServerPlayer sp, int requestedShipId) {
        ServerLevel sl = sp.serverLevel();
        FleetShip ship = null;
        if (requestedShipId > 0) {
            Entity e = sl.getEntity(requestedShipId);
            if (e instanceof FleetShip fs && !fs.isRemoved() && !fs.sinking()) ship = fs;
        }
        if (ship == null && sp.getVehicle() instanceof FleetShip fs && !fs.isRemoved() && !fs.sinking()) {
            ship = fs;
        }
        if (ship == null) {
            // Find nearest owned SSBN within 160 blocks
            double bestD = 160.0 * 160.0;
            for (FleetShip cand : sl.getEntitiesOfClass(FleetShip.class, sp.getBoundingBox().inflate(160.0))) {
                if (cand.isRemoved() || cand.sinking()) continue;
                String cid = cand.cls().id.toLowerCase(Locale.ROOT);
                if (!isColumbia(cid) && !isBorei(cid)) continue;
                if (!NavyRules.mayUse(cand, sp)) continue;
                double d = cand.distanceToSqr(sp);
                if (d < bestD) { bestD = d; ship = cand; }
            }
        }

        if (ship != null) {
            if (!checkAllowed(ship, sp)) {
                return new SubContext(ship, SlbmEntity.VARIANT_TRIDENT, MAX_MIRV_TRIDENT, 4, RANGE_TRIDENT,
                        "ACCESS DENIED", "You do not have launch authority on this vessel.");
            }
            String cid = ship.cls().id.toLowerCase(Locale.ROOT);
            if (isColumbia(cid)) {
                return new SubContext(ship, SlbmEntity.VARIANT_TRIDENT, MAX_MIRV_TRIDENT, 4, RANGE_TRIDENT,
                        "COLUMBIA-CLASS SSBN (TRIDENT II D5LE)", "");
            }
            if (isBorei(cid)) {
                return new SubContext(ship, SlbmEntity.VARIANT_BULAVA, MAX_MIRV_BULAVA, 14, RANGE_BULAVA,
                        "BOREI-CLASS SSBN (RSM-56 BULAVA)", "");
            }
            // Non-SSBN ship
            return new SubContext(ship, SlbmEntity.VARIANT_TRIDENT, MAX_MIRV_TRIDENT, 4, RANGE_TRIDENT,
                    ship.getDisplayName().getString(),
                    "SLBM launch requires a Columbia-class (sub_columbia) or Borei-class (sub_borei) SSBN.");
        }

        // No SSBN nearby: allow OP/Creative Strategic Command Simulator for testing, deny in normal survival
        if (sp.getAbilities().instabuild || sp.hasPermissions(2)) {
            boolean preferBulava = countItem(sp, null, StrategicItems.BULAVA_SLBM.get()) > 0
                    && countItem(sp, null, StrategicItems.TRIDENT_SLBM.get()) == 0;
            int variant = preferBulava ? SlbmEntity.VARIANT_BULAVA : SlbmEntity.VARIANT_TRIDENT;
            return new SubContext(null, variant,
                    variant == SlbmEntity.VARIANT_TRIDENT ? MAX_MIRV_TRIDENT : MAX_MIRV_BULAVA,
                    variant == SlbmEntity.VARIANT_TRIDENT ? 4 : 14,
                    variant == SlbmEntity.VARIANT_TRIDENT ? RANGE_TRIDENT : RANGE_BULAVA,
                    variant == SlbmEntity.VARIANT_TRIDENT
                            ? "STRATEGIC TEST COMMAND (TRIDENT II D5LE)"
                            : "STRATEGIC TEST COMMAND (RSM-56 BULAVA)",
                    "");
        }

        return new SubContext(null, SlbmEntity.VARIANT_TRIDENT, MAX_MIRV_TRIDENT, 4, RANGE_TRIDENT,
                "NO SSBN CONNECTED", "Board or stand near an owned Columbia-class or Borei-class SSBN to launch SLBMs.");
    }

    private static boolean isColumbia(String clsId) {
        return "sub_columbia".equals(clsId) || clsId.contains("columbia");
    }

    private static boolean isBorei(String clsId) {
        return "sub_borei".equals(clsId) || clsId.contains("borei");
    }

    private static boolean checkAllowed(ShipBase ship, ServerPlayer p) {
        if (NavyRules.mayUse(ship, p)) return true;
        String co = Business.nameOf(ship.company());
        p.displayClientMessage(Component.translatable("msg.indcomplex.navy.stranger",
                co != null ? co : NavyRules.name(p.getServer(), ship.owner())), true);
        return false;
    }

    // ------------------------------------------------------------------ Sync state builder
    public static void sendSync(ServerPlayer sp, int requestedShipId, boolean open, String note) {
        SubContext ctx = resolveSub(sp, requestedShipId);
        CompoundTag t = new CompoundTag();
        t.putBoolean("open", open);
        t.putInt("shipId", ctx.ship != null ? ctx.ship.getId() : -1);
        t.putInt("variant", ctx.variant);
        t.putInt("maxMirv", ctx.maxMirv);
        t.putInt("cep", ctx.cep);
        t.putInt("maxRange", ctx.maxRange);
        t.putString("label", ctx.label);
        t.putString("err", ctx.error);
        t.putString("note", note == null ? "" : note);
        t.putBoolean("canLaunch", ctx.error.isEmpty());
        t.putBoolean("creative", sp.getAbilities().instabuild);

        double sx = ctx.ship != null ? ctx.ship.getX() : sp.getX();
        double sz = ctx.ship != null ? ctx.ship.getZ() : sp.getZ();
        t.putDouble("subX", sx);
        t.putDouble("subZ", sz);

        // Inventory + onboard SSBN cargo hold + loaded VLS/SLBM silo tubes
        int loadedTubes = ctx.ship != null ? ctx.ship.ops.rounds(net.indcomplex.naval.ShipOps.CELLS) : 0;
        int invTrident = countItem(sp, ctx.ship, StrategicItems.TRIDENT_SLBM.get());
        int invBulava = countItem(sp, ctx.ship, StrategicItems.BULAVA_SLBM.get());
        t.putInt("cTrident", ctx.variant == SlbmEntity.VARIANT_TRIDENT ? invTrident + loadedTubes : invTrident);
        t.putInt("cBulava", ctx.variant == SlbmEntity.VARIANT_BULAVA ? invBulava + loadedTubes : invBulava);
        t.putInt("cConv", countItem(sp, ctx.ship, StrategicItems.CONVENTIONAL_RV.get()) + loadedTubes * ctx.maxMirv);
        t.putInt("cNuke", countItem(sp, ctx.ship, StrategicItems.NUCLEAR_WARHEAD.get()));

        // Active nations + capitals for the strategic map
        ServerLevel ow = sp.server.overworld();
        FactionData fd = FactionData.get(ow);
        ListTag nations = new ListTag();
        for (Nation n : Nation.list()) {
            CompoundTag nt = new CompoundTag();
            nt.putString("id", n.id());
            nt.putString("name", n.name());
            nt.putInt("color", Hooks.factionColor.argb(n.id()));
            nt.putInt("standing", fd.getStanding(sp.getUUID(), n.id()));
            FactionData.Site cap = fd.capital(n.id());
            if (cap != null) {
                nt.putInt("cx", cap.x());
                nt.putInt("cz", cap.z());
            }
            nations.add(nt);
        }
        t.put("nations", nations);

        NukeRebuildData rd = NukeRebuildData.get(ow);
        t.putInt("pendingRebuilds", rd.records.size());
        t.putBoolean("defcon1", rd.pendingRetaliation != null);

        PacketDistributor.sendToPlayer(sp, new Sync(t));
    }

    // ------------------------------------------------------------------ Launch handler
    private static void handleLaunch(ServerPlayer sp, Launch pkt) {
        SubContext ctx = resolveSub(sp, pkt.shipId());
        if (!ctx.error.isEmpty()) {
            sendSync(sp, pkt.shipId(), false, ctx.error);
            return;
        }

        int n = Math.min(pkt.targetXs().length, pkt.targetZs().length);
        if (n <= 0 || n > ctx.maxMirv) {
            sendSync(sp, pkt.shipId(), false, "Assign between 1 and " + ctx.maxMirv + " MIRV target coordinates.");
            return;
        }

        double originX = ctx.ship != null ? ctx.ship.getX() : sp.getX();
        double originY = ctx.ship != null ? ctx.ship.getY() + 2.5 : sp.getY() + 1.5;
        double originZ = ctx.ship != null ? ctx.ship.getZ() : sp.getZ();

        List<int[]> validTargets = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int tx = pkt.targetXs()[i];
            int tz = pkt.targetZs()[i];
            double dist = Math.hypot(tx - originX, tz - originZ);
            if (dist > ctx.maxRange) {
                sendSync(sp, pkt.shipId(), false, "Warhead #" + (i + 1) + " exceeds max range (" + (int) dist + "m > " + ctx.maxRange + "m).");
                return;
            }
            if (dist < 40.0) {
                sendSync(sp, pkt.shipId(), false, "Warhead #" + (i + 1) + " is too close to the submarine (minimum 40m safety range).");
                return;
            }
            validTargets.add(new int[]{tx, tz});
        }

        Item slbmItem = ctx.variant == SlbmEntity.VARIANT_TRIDENT
                ? StrategicItems.TRIDENT_SLBM.get()
                : StrategicItems.BULAVA_SLBM.get();
        Item warheadItem = pkt.nuclear()
                ? StrategicItems.NUCLEAR_WARHEAD.get()
                : StrategicItems.CONVENTIONAL_RV.get();

        if (!sp.getAbilities().instabuild) {
            boolean hasItemMissile = countItem(sp, ctx.ship, slbmItem) >= 1;
            boolean hasTubeMissile = ctx.ship != null && ctx.ship.ops.rounds(net.indcomplex.naval.ShipOps.CELLS) >= 1;
            if (!hasItemMissile && !hasTubeMissile) {
                String need = ctx.variant == SlbmEntity.VARIANT_TRIDENT ? "Trident II D5LE SLBM" : "RSM-56 Bulava SLBM";
                sendSync(sp, pkt.shipId(), false, "Missing missile: load SLBM tubes or carry 1x " + need + ".");
                return;
            }
            if (pkt.nuclear()) {
                if (countItem(sp, ctx.ship, warheadItem) < n) {
                    sendSync(sp, pkt.shipId(), false, "Missing nuclear warheads: requires " + n + "x Strategic Thermonuclear Warhead in hold or inventory.");
                    return;
                }
                consumeItem(sp, ctx.ship, warheadItem, n);
            } else if (countItem(sp, ctx.ship, warheadItem) >= n) {
                consumeItem(sp, ctx.ship, warheadItem, n);
            } else if (!hasTubeMissile) {
                sendSync(sp, pkt.shipId(), false, "Missing warheads: requires " + n + "x Heavy Conventional MIRV Warhead (or loaded SLBM silo tube).");
                return;
            }
            if (hasItemMissile) consumeItem(sp, ctx.ship, slbmItem, 1);
            else ctx.ship.ops.consumeCell();
        }

        ServerLevel sl = sp.serverLevel();
        SlbmEntity slbm = StrategicModule.SLBM.get().create(sl);
        if (slbm == null) {
            sendSync(sp, pkt.shipId(), false, "Launch tube fault: could not spawn SLBM entity.");
            return;
        }

        slbm.configure(
                ctx.variant,
                pkt.nuclear(),
                sp.getUUID(),
                sp.getGameProfile().getName(),
                new Vec3(originX, originY, originZ),
                validTargets);
        sl.addFreshEntity(slbm);

        String missileName = ctx.variant == SlbmEntity.VARIANT_TRIDENT ? "Trident II D5LE" : "RSM-56 Bulava";
        String payloadName = pkt.nuclear() ? "THERMONUCLEAR MIRV" : "HEAVY CONVENTIONAL MIRV";
        sp.sendSystemMessage(Component.literal("[SILO LAUNCH] " + missileName + " away! Payload: " + n + "x " + payloadName + " (CEP " + ctx.cep + "m).")
                .withStyle(pkt.nuclear() ? ChatFormatting.RED : ChatFormatting.GREEN));

        sendSync(sp, pkt.shipId(), false, "MISSILE AWAY! " + missileName + " climbing to apogee with " + n + " warhead(s).");
    }

    // ------------------------------------------------------------------ Ship storage + inventory helpers
    private static Field storeField;
    private static boolean storeFieldChecked;

    private static Container shipStore(FleetShip ship) {
        if (ship == null || ship.inside == null || ship.inside.stations == null) return null;
        if (!storeFieldChecked) {
            storeFieldChecked = true;
            try {
                Field f = InsideStations.class.getDeclaredField("store");
                f.setAccessible(true);
                storeField = f;
            } catch (Throwable ignored) {
                storeField = null;
            }
        }
        if (storeField == null) return null;
        try {
            Object val = storeField.get(ship.inside.stations);
            return val instanceof Container c ? c : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static int countItem(ServerPlayer sp, FleetShip ship, Item item) {
        int total = 0;
        Container hold = shipStore(ship);
        if (hold != null) {
            for (int i = 0; i < hold.getContainerSize(); i++) {
                ItemStack s = hold.getItem(i);
                if (s.is(item)) total += s.getCount();
            }
        }
        for (ItemStack s : sp.getInventory().items) {
            if (s.is(item)) total += s.getCount();
        }
        return total;
    }

    private static void consumeItem(ServerPlayer sp, FleetShip ship, Item item, int count) {
        int left = count;
        Container hold = shipStore(ship);
        if (hold != null) {
            for (int i = 0; i < hold.getContainerSize() && left > 0; i++) {
                ItemStack s = hold.getItem(i);
                if (s.is(item)) {
                    int take = Math.min(left, s.getCount());
                    s.shrink(take);
                    left -= take;
                }
            }
            hold.setChanged();
        }
        for (ItemStack s : sp.getInventory().items) {
            if (left <= 0) break;
            if (s.is(item)) {
                int take = Math.min(left, s.getCount());
                s.shrink(take);
                left -= take;
            }
        }
        sp.getInventory().setChanged();
    }
}
