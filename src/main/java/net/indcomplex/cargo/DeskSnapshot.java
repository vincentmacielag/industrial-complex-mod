/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Everything the Dispatch Desk screen shows, for one player. Sent when the desk opens (open = true: show the screen), after
 * every action and every 2 s while open (open = false: only update a screen that is up).
 * note = "" or why shipping does not work here. message = the answer to the last action (ok says if it worked).
 * account / vehicle = what is selected (actions "account" and "select"); offers are sized for the selected vehicle.
 */
public record DeskSnapshot(BlockPos desk, boolean open, long time, String note, String message, boolean ok, String account, int vehicle,
                           Cap cap, List<Account> accounts, List<PlaceRow> places, List<Offer> offers, List<VehicleRow> vehicles,
                           List<CrewRow> crew, List<JobRow> jobs, List<Store> stores, List<ShopRow> shop, List<CarrierRow> carriers) {

    /** Hired-crew income limit this real hour: used + free = perHour. later = pay held for coming hours. warning = "" or one sentence. */
    public record Cap(long perHour, long used, long free, long later, String warning) {}
    public record Account(String id, String name, String role, long balance, boolean canDispatch) {}
    /** type = PORT, YARD, AIRPORT or BAY. open = false: cannot be used, why says so. own = berth or stand bought (or own port).
     *  ownPrice = price to buy a berth here (0 = not for sale). near = the player is within 48 blocks (goods can be moved by hand). */
    public record PlaceRow(String id, String type, String name, String nation, int x, int z, int landmass, boolean open, String why,
                           int stacks, int capStacks, boolean own, long ownPrice, boolean near) {}
    /** Book with action "book" {offer, vehicle, once}. pay and cost are for the selected vehicle; emptyKm > 0 = a paid empty leg first. */
    public record Offer(String id, String kind, String from, String to, String cargo, String issuer, int loads, long pay, long cost,
                        double km, double emptyKm, double minutes, String problem) {}
    /** type = VehicleType id. job = 0 when idle. route = places of a repeating route. status = one sentence. sellFor = 0: it is handed back as an item. */
    public record VehicleRow(int id, String type, String name, String place, int condition, int job, long sellFor, boolean autoRepair,
                             boolean hauling, List<String> route, boolean sailEmpty, String status) {}
    /** role = driver, loader, captain or pilot. */
    public record CrewRow(int id, String role, String name, int job) {}
    /** kind = JobKind name. vehicleType = VehicleType id, or Carrier id for goods with an NPC firm. step = Step name. */
    public record JobRow(int id, String kind, int vehicle, String vehicleType, String crew, String step, long stepStart, long stepEnd,
                         String from, String to, String cargo, int loads, int stacks, long pay, long cost, long arrives, long due,
                         String status, boolean canTurnBack) {}
    /** Own goods: a warehouse (place = a port: or air: id) or the Loading Bay (place = "bay"). */
    public record Store(String place, String name, int capStacks, List<ItemStack> items) {}
    /** A button of the fleet shop: send action with data {type=key} (or {dock=key} for "fromdock"). */
    public record ShopRow(String action, String key, String label, long price, String note, boolean enabled) {}
    /** Goods with an NPC firm: send action "send" {from, to, by, vehicle}. from = "bay" or a warehouse; problem = "" when it can be booked. */
    public record CarrierRow(String by, String from, String to, int stacks, long fee, double minutes, String problem, String way) {}

    public static final StreamCodec<RegistryFriendlyByteBuf, DeskSnapshot> CODEC = StreamCodec.of(DeskSnapshot::write, DeskSnapshot::read);

    private static <T> void list(RegistryFriendlyByteBuf b, List<T> l, BiConsumer<RegistryFriendlyByteBuf, T> w) {
        b.writeVarInt(l.size());
        for (T t : l) w.accept(b, t);
    }
    private static <T> List<T> list(RegistryFriendlyByteBuf b, Function<RegistryFriendlyByteBuf, T> r) {
        int n = b.readVarInt();
        List<T> l = new ArrayList<>(Math.min(n, 1024));
        for (int i = 0; i < n; i++) l.add(r.apply(b));
        return l;
    }

    private static void write(RegistryFriendlyByteBuf b, DeskSnapshot s) {
        b.writeBlockPos(s.desk); b.writeBoolean(s.open); b.writeLong(s.time); b.writeUtf(s.note); b.writeUtf(s.message); b.writeBoolean(s.ok); b.writeUtf(s.account); b.writeVarInt(s.vehicle);
        b.writeLong(s.cap.perHour); b.writeLong(s.cap.used); b.writeLong(s.cap.free); b.writeLong(s.cap.later); b.writeUtf(s.cap.warning);
        list(b, s.accounts, (x, a) -> { x.writeUtf(a.id); x.writeUtf(a.name); x.writeUtf(a.role); x.writeLong(a.balance); x.writeBoolean(a.canDispatch); });
        list(b, s.places, (x, p) -> {
            x.writeUtf(p.id); x.writeUtf(p.type); x.writeUtf(p.name); x.writeUtf(p.nation); x.writeInt(p.x); x.writeInt(p.z); x.writeVarInt(p.landmass);
            x.writeBoolean(p.open); x.writeUtf(p.why); x.writeVarInt(p.stacks); x.writeVarInt(p.capStacks); x.writeBoolean(p.own); x.writeLong(p.ownPrice); x.writeBoolean(p.near);
        });
        list(b, s.offers, (x, o) -> {
            x.writeUtf(o.id); x.writeUtf(o.kind); x.writeUtf(o.from); x.writeUtf(o.to); x.writeUtf(o.cargo); x.writeUtf(o.issuer); x.writeVarInt(o.loads);
            x.writeLong(o.pay); x.writeLong(o.cost); x.writeDouble(o.km); x.writeDouble(o.emptyKm); x.writeDouble(o.minutes); x.writeUtf(o.problem);
        });
        list(b, s.vehicles, (x, v) -> {
            x.writeVarInt(v.id); x.writeUtf(v.type); x.writeUtf(v.name); x.writeUtf(v.place); x.writeVarInt(v.condition); x.writeVarInt(v.job); x.writeLong(v.sellFor);
            x.writeBoolean(v.autoRepair); x.writeBoolean(v.hauling); x.writeCollection(v.route, (y, q) -> y.writeUtf(q)); x.writeBoolean(v.sailEmpty); x.writeUtf(v.status);
        });
        list(b, s.crew, (x, c) -> { x.writeVarInt(c.id); x.writeUtf(c.role); x.writeUtf(c.name); x.writeVarInt(c.job); });
        list(b, s.jobs, (x, j) -> {
            x.writeVarInt(j.id); x.writeUtf(j.kind); x.writeVarInt(j.vehicle); x.writeUtf(j.vehicleType); x.writeUtf(j.crew); x.writeUtf(j.step);
            x.writeLong(j.stepStart); x.writeLong(j.stepEnd); x.writeUtf(j.from); x.writeUtf(j.to); x.writeUtf(j.cargo); x.writeVarInt(j.loads); x.writeVarInt(j.stacks);
            x.writeLong(j.pay); x.writeLong(j.cost); x.writeLong(j.arrives); x.writeLong(j.due); x.writeUtf(j.status); x.writeBoolean(j.canTurnBack);
        });
        list(b, s.stores, (x, t) -> { x.writeUtf(t.place); x.writeUtf(t.name); x.writeVarInt(t.capStacks); list(x, t.items, (y, i) -> ItemStack.OPTIONAL_STREAM_CODEC.encode(y, i)); });
        list(b, s.shop, (x, r) -> { x.writeUtf(r.action); x.writeUtf(r.key); x.writeUtf(r.label); x.writeLong(r.price); x.writeUtf(r.note); x.writeBoolean(r.enabled); });
        list(b, s.carriers, (x, r) -> { x.writeUtf(r.by); x.writeUtf(r.from); x.writeUtf(r.to); x.writeVarInt(r.stacks); x.writeLong(r.fee); x.writeDouble(r.minutes); x.writeUtf(r.problem); x.writeUtf(r.way); });
    }

    private static DeskSnapshot read(RegistryFriendlyByteBuf b) {
        BlockPos desk = b.readBlockPos(); boolean open = b.readBoolean(); long time = b.readLong(); String note = b.readUtf(), msg = b.readUtf(); boolean ok = b.readBoolean(); String acc = b.readUtf(); int veh = b.readVarInt();
        Cap cap = new Cap(b.readLong(), b.readLong(), b.readLong(), b.readLong(), b.readUtf());
        return new DeskSnapshot(desk, open, time, note, msg, ok, acc, veh, cap,
                list(b, x -> new Account(x.readUtf(), x.readUtf(), x.readUtf(), x.readLong(), x.readBoolean())),
                list(b, x -> new PlaceRow(x.readUtf(), x.readUtf(), x.readUtf(), x.readUtf(), x.readInt(), x.readInt(), x.readVarInt(),
                        x.readBoolean(), x.readUtf(), x.readVarInt(), x.readVarInt(), x.readBoolean(), x.readLong(), x.readBoolean())),
                list(b, x -> new Offer(x.readUtf(), x.readUtf(), x.readUtf(), x.readUtf(), x.readUtf(), x.readUtf(), x.readVarInt(),
                        x.readLong(), x.readLong(), x.readDouble(), x.readDouble(), x.readDouble(), x.readUtf())),
                list(b, x -> new VehicleRow(x.readVarInt(), x.readUtf(), x.readUtf(), x.readUtf(), x.readVarInt(), x.readVarInt(), x.readLong(),
                        x.readBoolean(), x.readBoolean(), x.readList(y -> y.readUtf()), x.readBoolean(), x.readUtf())),
                list(b, x -> new CrewRow(x.readVarInt(), x.readUtf(), x.readUtf(), x.readVarInt())),
                list(b, x -> new JobRow(x.readVarInt(), x.readUtf(), x.readVarInt(), x.readUtf(), x.readUtf(), x.readUtf(), x.readLong(), x.readLong(),
                        x.readUtf(), x.readUtf(), x.readUtf(), x.readVarInt(), x.readVarInt(), x.readLong(), x.readLong(), x.readLong(), x.readLong(), x.readUtf(), x.readBoolean())),
                list(b, x -> new Store(x.readUtf(), x.readUtf(), x.readVarInt(), list(x, y -> ItemStack.OPTIONAL_STREAM_CODEC.decode(y)))),
                list(b, x -> new ShopRow(x.readUtf(), x.readUtf(), x.readUtf(), x.readLong(), x.readUtf(), x.readBoolean())),
                list(b, x -> new CarrierRow(x.readUtf(), x.readUtf(), x.readUtf(), x.readVarInt(), x.readLong(), x.readDouble(), x.readUtf(), x.readUtf())));
    }
}
