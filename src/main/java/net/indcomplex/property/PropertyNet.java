/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.property;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.*;

/** Packets between the realty screen and the server. Everything is server-authoritative; the client only asks. */
public final class PropertyNet {
    private PropertyNet() {}
    public static final long DEED_PRICE = 250;

    public record Open(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(Reg.id("realty_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = ByteBufCodecs.COMPOUND_TAG.map(Open::new, Open::tag).cast();
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("realty_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = ByteBufCodecs.COMPOUND_TAG.map(Act::new, Act::tag).cast();
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** A shipyard was given up: an open list or map drops it. */
    public record YardGone(String id) implements CustomPacketPayload {
        public static final Type<YardGone> TYPE = new Type<>(Reg.id("realty_yard_gone"));
        public static final StreamCodec<RegistryFriendlyByteBuf, YardGone> CODEC = ByteBufCodecs.STRING_UTF8.map(YardGone::new, YardGone::id).cast();
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public static void yardGone(ServerLevel ow, String id) {
        for (ServerPlayer p : ow.getServer().getPlayerList().getPlayers())
            if (p.connection.hasChannel(YardGone.TYPE)) PacketDistributor.sendToPlayer(p, new YardGone(id));
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        e.registrar("1").optional().playToClient(YardGone.TYPE, YardGone.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.property.RealtyScreen.yardGone(p.id())));
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(Open.TYPE, Open.CODEC, (p, ctx) -> net.indcomplex.client.property.RealtyClient.open(p.tag()));
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) handle(sp, p.tag()); });
    }

    // ---------------------------------------------------------------- actions
    static void handle(ServerPlayer p, CompoundTag t) {
        ServerLevel ow = p.server.overworld();
        PropertyData d = PropertyData.get(ow);
        String op = t.getString("op");
        int kc = t.getInt("kind");
        Claim.Kind kind = kc == 1 ? Claim.Kind.DEED : kc == 2 ? Claim.Kind.EXT : Claim.Kind.LOT;
        int id = t.getInt("id");
        String arg = t.getString("arg").strip();
        String msg = "";
        if (kc == 3) { sendSnapshot(p, ""); return; }   // a shipyard that is not built yet: nothing to do with it from here
        switch (op) {
            case "buy" -> msg = kind == Claim.Kind.EXT ? buyExt(p, ow, d, d.find(kind, id)) : buy(p, ow, d, id);
            case "sell" -> msg = sell(p, ow, d, d.find(kind, id));
            case "peek" -> { peek(p, ow, d, d.find(kind, id)); return; }
            case "partnerAdd" -> msg = partner(p, d, d.find(kind, id), arg, true);
            case "partnerDel" -> msg = partner(p, d, d.find(kind, id), arg, false);
            case "rename" -> {
                Claim c = d.find(kind, id);
                if (!mayManage(p, c)) msg = "Only the owner or a company partner can rename.";
                else {
                    c.business = arg.length() > 28 ? arg.substring(0, 28) : arg;
                    d.setDirty();
                    BuildQueue.refreshSigns(ow, c);
                    msg = "Shop sign updated.";
                }
            }
            case "deed" -> {
                if (Hooks.charge.charge(p, DEED_PRICE, "Land deed")) {
                    ItemStack s = new ItemStack(Property.LAND_DEED.get());
                    if (!p.getInventory().add(s)) p.drop(s, false);
                    msg = "Land deed purchased. Right-click it in the wilderness to claim the chunk.";
                } else msg = "Not enough money (" + String.format("$%,d", DEED_PRICE) + ").";
            }
            case "toCompany" -> msg = move(p, ow, d, d.find(kind, id), true);
            case "toPerson" -> msg = move(p, ow, d, d.find(kind, id), false);
            case "open" -> { sendSnapshot(p, "", 1); return; }
            default -> { }
        }
        sendSnapshot(p, msg);
    }

    public static String buyExt(ServerPlayer p, ServerLevel ow, PropertyData d, Claim c) {
        if (c == null) return "That lot is not available.";
        if (c.owner != null) return "That lot has already been sold.";
        String mine = net.indcomplex.mining.MineBuilder.refuseSale(p, ow, c);   // before any charge
        if (net.indcomplex.mining.MineSale.LOADING.equals(mine)) {   // one press is enough: it is bought as soon as the land has been looked at
            String payer = net.indcomplex.business.Business.payerOf(p);
            long price = c.price;
            net.indcomplex.mining.MineSale.whenReady(p, now -> now.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Property] "
                    + (payer.equals(net.indcomplex.business.Business.payerOf(now)) && price == c.price ? buyExt(now, ow, d, c) : "Who pays or the price changed: press Buy again. Nothing was charged."))));
        }
        if (mine != null) return mine;
        String why = PropertyExt.blocked(ow, p, c);
        if (why != null) return why;
        why = net.indcomplex.mining.OreWork.gate(p, c);
        if (why != null) return why;
        if (!Hooks.charge.charge(p, c.price, "Property: " + PropertyExt.title(c) + ", " + c.region)) return "Not enough money (" + String.format("$%,d", c.price) + ").";
        boolean land = PropertyExt.bare(c);
        c.owner = p.getUUID(); c.ownerName = p.getGameProfile().getName(); c.business = ""; c.paid = c.price; c.partners.clear(); c.biz = net.indcomplex.business.Business.takePaid(p);
        d.setDirty();
        PropertyExt.refresh(ow, c);
        net.indcomplex.news.News.propertySold(p, c.ownerLabel(), land ? "a plot of " + PropertyExt.label(c.lotKind).toLowerCase() + " land" : "a " + PropertyExt.title(c).toLowerCase(), c.region, c.price);
        return "Purchased the " + PropertyExt.title(c) + ", " + (land ? (c.x1 - c.x0 + 1) + "x" + (c.z1 - c.z0 + 1) : PropertyExt.size(c)) + ", in " + net.indcomplex.factions.Nation.shortName(c.region) + " for " + String.format("$%,d", c.price) + (land ? ". Land only: build it yourself." : ".");
    }

    /** Right-click on a FOR SALE board: open the screen on that lot. */
    public static void openForSign(ServerPlayer p, BlockPos pos) {
        ServerLevel ow = p.server.overworld();
        PropertyData d = PropertyData.get(ow);
        int fk = -1, fid = 0;
        for (Claim c : d.exts) if (c.signPlaced && c.signPos == pos.asLong()) { fk = 2; fid = c.id; }
        if (fk < 0 && d.parkState != PropertyData.STATE_NONE) for (Claim c : d.lots.values()) if (BuildQueue.forSalePos(d, ParkLayout.lot(c.id)).equals(pos)) { fk = 0; fid = c.id; }
        BuildQueue.ensurePark(ow);
        sendSnapshot(p, "", 0, fk, fid);
    }

    static String buy(ServerPlayer p, ServerLevel ow, PropertyData d, int id) {
        Claim c = d.lots.get(id);
        if (c == null || d.parkState == PropertyData.STATE_NONE) return "That lot is not available.";
        if (c.owner != null) return "That lot has already been sold.";
        if (d.parkState == PropertyData.STATE_GROUND) return "The park ground is still being laid. Try again in a minute.";
        long price = d.priceOf(c);
        ParkLayout.LotSpec spec = ParkLayout.lot(id);
        if (!Hooks.charge.charge(p, price, "Property: " + spec.name())) return "Not enough money (" + String.format("$%,d", price) + ").";
        assign(ow, d, c, p, price);
        net.indcomplex.news.News.propertySold(p, c.ownerLabel(), spec.name(), "", price);
        return "Purchased " + spec.name() + " for " + String.format("$%,d", price) + ". The builders are on it.";
    }

    /** Give a lot to a player and queue its building (also used by the dev command). */
    public static void assign(ServerLevel ow, PropertyData d, Claim c, Player p, long paid) {
        c.owner = p.getUUID(); c.ownerName = p.getGameProfile().getName(); c.business = ""; c.paid = paid; c.partners.clear(); c.biz = p instanceof ServerPlayer sp0 ? net.indcomplex.business.Business.takePaid(sp0) : "";
        d.setDirty();
        BuildQueue.requestBuild(ow, d, c);
    }

    public static String sell(ServerPlayer p, ServerLevel ow, PropertyData d, Claim c) {
        if (!mayManage(p, c)) return "You don't own that.";
        String both = net.indcomplex.campus.SiteSale.sell(p, ow, d, c); if (both != null) return both;   // 042 milsite: a building across the border
        String racks = net.indcomplex.datacenter.DataCenter.handover(p.server, c);
        if (racks != null) return racks;
        String held = net.indcomplex.landsale.Busy.why(c); if (held != null) return held;
        String site = net.indcomplex.campus.SiteSale.together() ? null : net.indcomplex.estate.Estate.sellRefusal(ow, c); if (site != null) return site;
        long back = d.sellBack(c);
        String bizId = c.company() ? c.biz : "", co = c.company() ? c.ownerLabel() : "";   // read before the claim is cleared
        var heirs = new java.util.LinkedHashMap<>(c.heirs);   // a closed company's members: the money is theirs even after a move to another company
        String closed = c.heirsOf, what = c.kind == Claim.Kind.EXT ? "the " + PropertyExt.title(c).toLowerCase() + " in " + net.indcomplex.factions.Nation.shortName(c.region) : c.kind == Claim.Kind.LOT ? ParkLayout.lot(c.id).name() : "a land claim";
        c.heirs.clear(); c.heirsOf = "";
        int stay = c.kind == Claim.Kind.EXT ? stocked(ow, c, c.y0 - 64, true).size() : 0;   // a town building stays, with whatever is in it
        if (c.kind == Claim.Kind.EXT) {
            net.indcomplex.mining.OreWork.sold(p, c);
            c.owner = null; c.ownerName = ""; c.business = ""; c.biz = ""; c.paid = 0; c.partners.clear();
            if (LotPrice.priced(c.lotKind)) c.price = PropertyExt.listPrice(c);   // back on the market at today's price; "back" above is from what they paid
            PropertyExt.refresh(ow, c);
        } else if (c.kind == Claim.Kind.LOT) {
            c.owner = null; c.ownerName = ""; c.business = ""; c.biz = ""; c.paid = 0; c.partners.clear();
            BuildQueue.queueClear(ow, d, c);
        } else d.deeds.remove(c);
        d.setDirty();
        net.indcomplex.landsale.Land.sold(ow, c);
        net.indcomplex.estate.Estate.sold(ow, c);
        String said;   // short: it is one line in the app
        if (!heirs.isEmpty()) said = split(p, back, heirs, closed, what);
        else if (!bizId.isEmpty() && net.indcomplex.business.Business.payCompany(bizId, p, back, "Property sale"))
            said = "Sold back. " + String.format("$%,d", back) + " to " + co + ".";
        else {
            net.indcomplex.economy.Bank.pay(p.server, p.getUUID(), back, "Property sale");   // the owner's own account, whatever the Tablet pays with
            said = "Sold back. " + String.format("$%,d", back) + " to your own account.";
        }
        p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Property] " + said));
        if (stay > 0) p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Property] " + (stay == 1 ? "1 container with items stays inside. The next owner can open it, you can't." : stay + " containers with items stay inside. The next owner can open them, you can't.")));
        return said;
    }

    private static final net.minecraft.server.level.TicketType<ChunkPos> PEEK = net.minecraft.server.level.TicketType.create("indc_sale_check", Comparator.comparingLong(ChunkPos::toLong), 200);

    private static void peek(ServerPlayer p, ServerLevel ow, PropertyData d, Claim c) {
        if (!mayManage(p, c)) return;
        CompoundTag q = new CompoundTag();
        q.putInt("kind", c.kind == Claim.Kind.DEED ? 1 : c.kind == Claim.Kind.EXT ? 2 : 0); q.putInt("id", c.id);
        var joint = net.indcomplex.campus.SiteSale.look(p, ow, d, c);   // 042 milsite: every plot that goes with it
        if (joint != null) { q.putString("with", joint.say()); q.putLong("total", joint.total()); }
        List<BlockPos> found = joint != null ? joint.ready() ? joint.inside() : null : net.indcomplex.landsale.Land.isParcel(ow, c) ? net.indcomplex.landsale.ChunkLook.stocked(ow, net.indcomplex.landsale.Area.of(c)).waiting() ? null : net.indcomplex.landsale.ChunkLook.stocked(ow, net.indcomplex.landsale.Area.of(c)).hits() : stocked(ow, c, c.kind == Claim.Kind.LOT ? d.groundY : ow.getMinBuildHeight(), false);
        if (found == null) q.putBoolean("wait", true);
        else {
            q.putInt("n", found.size());
            if (!found.isEmpty()) q.putString("at", found.get(0).getX() + ", " + found.get(0).getY() + ", " + found.get(0).getZ());
        }
        CompoundTag t = new CompoundTag();
        t.put("peek", q);
        PacketDistributor.sendToPlayer(p, new Open(t));
    }

    /** Containers with something in them on a claim, from minY up; null = not loaded yet (load=false). Only looks: nothing is moved, and a loot chest nobody opened stays unrolled. */
    private static List<BlockPos> stocked(ServerLevel ow, Claim c, int minY, boolean load) {
        List<BlockPos> found = new ArrayList<>();
        boolean missing = false;
        for (int cx = c.x0 >> 4; cx <= c.x1 >> 4; cx++)
            for (int cz = c.z0 >> 4; cz <= c.z1 >> 4; cz++) {
                var chunk = load ? ow.getChunk(cx, cz) : ow.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    missing = true;
                    ChunkPos cp = new ChunkPos(cx, cz);
                    ow.getChunkSource().addRegionTicket(PEEK, cp, 0, cp);
                    continue;
                }
                for (BlockPos q : chunk.getBlockEntitiesPos()) {
                    if (q.getX() < c.x0 || q.getX() > c.x1 || q.getZ() < c.z0 || q.getZ() > c.z1 || q.getY() < minY) continue;
                    var be = chunk.getBlockEntity(q);
                    if (be == null || be instanceof net.minecraft.world.RandomizableContainer r && r.getLootTable() != null) continue;
                    if (be instanceof net.minecraft.world.Container box) { if (!box.isEmpty()) found.add(q); continue; }
                    var items = ow.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, q, null);
                    for (int i = 0; items != null && i < items.getSlots(); i++) if (!items.getStackInSlot(i).isEmpty()) { found.add(q); break; }
                }
            }
        return missing ? null : found;
    }

    static String partner(ServerPlayer p, PropertyData d, Claim c, String name, boolean add) {
        if (!mayManage(p, c)) return "Only the owner or a company partner can manage partners.";
        if (name.isBlank()) return "Type a player name first.";
        if (add) {
            UUID u = null; String real = name;
            ServerPlayer online = p.server.getPlayerList().getPlayerByName(name);
            if (online != null) { u = online.getUUID(); real = online.getGameProfile().getName(); }
            else {
                var prof = p.server.getProfileCache() == null ? Optional.<com.mojang.authlib.GameProfile>empty() : p.server.getProfileCache().get(name);
                if (prof.isPresent()) { u = prof.get().getId(); real = prof.get().getName(); }
            }
            if (u == null) return "Never heard of a player called " + name + ".";
            if (u.equals(p.getUUID())) return "You are the owner already.";
            if (c.partners.size() >= 8) return "Maximum 8 partners.";
            c.partners.put(u, real);
            d.setDirty();
            return real + " can now build and use machines here.";
        }
        UUID rem = null;
        for (var e : c.partners.entrySet()) if (e.getValue().equalsIgnoreCase(name)) rem = e.getKey();
        if (rem == null) return name + " is not a partner.";
        c.partners.remove(rem);
        d.setDirty();
        return name + " removed.";
    }

    /** The company that held this is gone: equal shares to the people who were in it when it closed, straight to their own accounts (never a new company's). What does not divide goes to the seller. */
    private static String split(ServerPlayer p, long back, java.util.Map<java.util.UUID, String> heirs, String co, String what) {
        int n = heirs.size();
        long share = back / n, mine = heirs.containsKey(p.getUUID()) ? share : 0;
        mine += back - share * n;
        for (var h : heirs.keySet()) {
            if (h.equals(p.getUUID()) || share <= 0) continue;
            net.indcomplex.economy.Bank.pay(p.server, h, share, "Property sale: " + co);
            net.indcomplex.economy.Bank.tell(p.server, h, p.getGameProfile().getName() + " sold " + what + " of the closed company " + co + ". Your share: " + String.format("$%,d", share) + ".", true);
        }
        if (mine > 0) net.indcomplex.economy.Bank.pay(p.server, p.getUUID(), mine, "Property sale: " + co);
        return "Sold back. " + String.format("$%,d", back) + " split between " + n + " of " + co + ": you got " + String.format("$%,d", mine) + ".";
    }

    /** Called while the company still exists: return solo founder's land cleanly to personal, or record heirs and clear dead biz id. */
    public static void companyClosed(net.minecraft.server.MinecraftServer s, net.indcomplex.business.BizData.Biz b) {
        for (var m : b.members.keySet()) if (b.role(m) == net.indcomplex.business.BizData.OWNER) { net.indcomplex.mining.OreWork.companyClosed(s, b.id, m); break; }
        PropertyData d = PropertyData.get(s.overworld());
        java.util.List<Claim> all = new java.util.ArrayList<>(d.lots.values());
        all.addAll(d.deeds); all.addAll(d.exts);
        boolean solo = b.members.size() == 1;
        UUID soleHeir = solo ? b.members.keySet().iterator().next() : null;
        String soleName = solo ? b.nameOf(soleHeir) : "";
        for (Claim c : all) {
            if (c.owner == null || !b.id.equals(c.biz)) continue;
            c.biz = "";
            if (solo) {
                c.owner = soleHeir;
                if (soleName != null && !soleName.isEmpty()) c.ownerName = soleName;
                c.heirs.clear();
                c.heirsOf = "";
            } else if (c.heirs.isEmpty()) {   // a first list stays
                c.heirsOf = b.name;
                for (var m : b.members.keySet()) c.heirs.put(m, b.nameOf(m));
            }
            d.setDirty();
        }
    }

    /** True when p owns c personally, or is an owner/partner of the active company holding c. */
    private static boolean mayManage(ServerPlayer p, Claim c) {
        if (c == null || c.owner == null) return false;
        if (p.getUUID().equals(c.owner)) return true;
        if (!c.company()) return false;
        var co = net.indcomplex.business.BizData.get(p.server).biz.get(c.biz);
        return co != null && co.role(p.getUUID()) >= net.indcomplex.business.BizData.PARTNER;
    }

    // ---------------------------------------------------------------- person <-> company
    /** The company p is in (a player is in one at most), or null. */
    private static net.indcomplex.business.BizData.Biz companyOf(ServerPlayer p) {
        var bd = net.indcomplex.business.BizData.get(p.server);
        String b = bd.memberOf.get(p.getUUID());
        var co = b == null ? null : bd.biz.get(b);
        return co != null && co.role(p.getUUID()) >= 0 ? co : null;
    }
    static boolean canMove(ServerPlayer p, Claim c) {
        var co = companyOf(p);
        return c != null && p.getUUID().equals(c.owner) && !c.company() && co != null && co.role(p.getUUID()) >= net.indcomplex.business.BizData.OWNER;
    }
    /** Back to a person: only a boss (role Owner) of the company that holds it. */
    static boolean canTakeBack(ServerPlayer p, Claim c) {
        var co = c == null ? null : net.indcomplex.business.BizData.get(p.server).biz.get(c.biz);
        return c != null && c.owner != null && c.company() && co != null && co.role(p.getUUID()) >= net.indcomplex.business.BizData.OWNER;
    }
    /** Everything is checked here again: the screen is only the front. Nothing on the land is touched and nothing is charged. */
    static String move(ServerPlayer p, ServerLevel ow, PropertyData d, Claim c, boolean toCompany) {
        if (c == null || c.owner == null) return "That property is not there any more.";
        String mineNo = p.getUUID().equals(c.owner) || canTakeBack(p, c) ? net.indcomplex.mining.OreWork.mayMove(p, c, toCompany) : null;
        if (mineNo != null) return mineNo;
        String to;
        if (toCompany) {
            if (!p.getUUID().equals(c.owner)) return "You don't own that.";
            if (c.company()) return "It already belongs to " + c.ownerLabel() + ".";
            var co = companyOf(p);
            if (co == null) return "You are not in a company.";
            to = "b:" + co.id;
        } else {
            if (!c.company()) return "That property does not belong to a company.";
            if (!canTakeBack(p, c)) return "Only a boss of " + c.ownerLabel() + " can move it back to a person.";
            to = "p:" + p.getUUID();
        }
        String no = net.indcomplex.hq.my.Assign.land(p.server, p.getUUID(), net.indcomplex.hq.my.Assign.whole(ow, java.util.List.of(c)), to);
        if (no != null) return no;
        return toCompany ? "Moved to the company." : "Moved back to you.";
    }

    // ---------------------------------------------------------------- snapshot
    public static void sendSnapshot(ServerPlayer p, String msg) { sendSnapshot(p, msg, 0); }
    public static void sendSnapshot(ServerPlayer p, String msg, int tab) { sendSnapshot(p, msg, tab, -1, 0); }
    public static void sendSnapshot(ServerPlayer p, String msg, int tab, int focusKind, int focusId) {
        ServerLevel ow = p.server.overworld();
        PropertyData d = PropertyData.get(ow);
        CompoundTag t = new CompoundTag();
        t.putLong("bal", Hooks.balance.balance(p));
        t.putString("msg", msg); t.putInt("tab", tab); if (focusKind >= 0) t.putInt("fk", focusKind * 100000 + focusId);
        t.putBoolean("ready", d.parkState != PropertyData.STATE_NONE || !d.exts.isEmpty());
        t.putInt("parkState", d.parkState);
        BlockPos town = Hooks.townCenter.get(ow);
        ListTag mult = new ListTag();
        for (Tier ti : Tier.values()) mult.add(net.minecraft.nbt.DoubleTag.valueOf(d.mult[ti.ordinal()]));
        t.put("mult", mult);
        ListTag lots = new ListTag();
        if (d.parkState != PropertyData.STATE_NONE) for (Claim c : d.lots.values()) {
            ParkLayout.LotSpec s = ParkLayout.lot(c.id);
            CompoundTag l = new CompoundTag();
            l.putInt("id", c.id); l.putInt("kind", 0); l.putInt("tier", s.tier.ordinal()); l.putString("region", ""); l.putString("label", s.tier.label); l.putString("block", "");
            l.putInt("cat", PropertyExt.filter(s.tier.id)); l.putString("size", s.tier.w + "x" + s.tier.d + " building");
            l.putInt("w", s.tier.w); l.putInt("d", s.tier.d); l.putInt("wh", s.tier.wh);
            l.putLong("price", d.priceOf(c));
            l.putString("owner", c.owner == null ? "" : c.ownerLabel());
            l.putBoolean("mine", c.owner != null && c.isMember(p.getUUID()));
            BlockPos ctr = ParkLayout.centerOf(s, new BlockPos(d.ox, d.groundY, d.oz));
            l.putInt("x", ctr.getX()); l.putInt("y", d.groundY + 1); l.putInt("z", ctr.getZ());
            l.putInt("front", s.front.get2DDataValue());
            l.putInt("dist", (int) Math.sqrt(Math.pow(ctr.getX() - town.getX(), 2) + Math.pow(ctr.getZ() - town.getZ(), 2)));
            lots.add(l);
        }
        for (Claim c : d.exts) {
            CompoundTag l = new CompoundTag();
            l.putInt("id", c.id); l.putInt("kind", 2); l.putInt("tier", PropertyExt.tierIdx(c.lotKind)); l.putString("region", c.region);
            boolean land = PropertyExt.bare(c);
            l.putString("label", PropertyExt.title(c)); l.putBoolean("land", land);
            l.putInt("cat", PropertyExt.filter(c.lotKind)); l.putString("size", PropertyExt.size(c)); l.putBoolean("wait", c.owner == null && PropertyExt.waiting(ow, c));
            l.putInt("w", c.x1 - c.x0 + 1); l.putInt("d", c.z1 - c.z0 + 1); l.putInt("wh", land ? 0 : PropertyExt.wallHeight(c.lotKind));
            l.putLong("price", c.price);
            l.putString("owner", c.owner == null ? "" : c.ownerLabel());
            l.putBoolean("mine", c.owner != null && c.isMember(p.getUUID()));
            String why = c.owner == null ? PropertyExt.blocked(ow, p, c) : null;
            l.putString("block", why == null ? "" : why);
            l.putBoolean("shut", PropertyExt.shut(ow, c));
            int cx = (c.x0 + c.x1) / 2, cz = (c.z0 + c.z1) / 2;
            l.putInt("x", cx); l.putInt("y", c.y0 + 1); l.putInt("z", cz); l.putInt("front", 2);
            l.putInt("dist", (int) Math.sqrt(Math.pow(cx - town.getX(), 2) + Math.pow(cz - town.getZ(), 2)));
            var yard = "drydock".equals(c.lotKind) ? net.indcomplex.shipyard.DockDef.get(c.key) : null;
            if (yard != null) yardTag(ow, p, l, yard);
            lots.add(l);
        }
        addPaperYards(ow, p, d, lots);
        t.put("lots", lots);
        ListTag mine = new ListTag();
        for (Claim c : d.lots.values()) if (c.owner != null && c.isMember(p.getUUID())) mine.add(mineTag(d, c, p));
        for (Claim c : d.deeds) if (c.isMember(p.getUUID())) mine.add(mineTag(d, c, p));
        for (Claim c : d.exts) if (c.isMember(p.getUUID())) mine.add(mineTag(d, c, p));
        t.put("mine", mine);
        ChunkPos cp = new ChunkPos(p.blockPosition());
        CompoundTag land = new CompoundTag();
        double dist = LandDeedItem.distToTown(ow, cp.x, cp.z);
        String why = p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD ? LandDeedItem.check(ow, d, p, cp.x, cp.z) : "Land deeds only work in the overworld.";
        land.putInt("cx", cp.x); land.putInt("cz", cp.z); land.putInt("dist", (int) dist);
        land.putLong("price", LandDeedItem.landPrice(dist)); land.putLong("deed", DEED_PRICE);
        land.putString("why", why == null ? "" : why);
        int n = 0; for (Claim c : d.deeds) if (p.getUUID().equals(c.owner) && !net.indcomplex.landsale.Land.isParcel(ow, c)) n++;
        land.putInt("held", n); land.putInt("max", LandDeedItem.maxDeeds());
        t.put("land", land);
        PacketDistributor.sendToPlayer(p, new Open(t));
    }

    /** What every shipyard entry carries, built or not. */
    private static void yardTag(ServerLevel ow, ServerPlayer p, CompoundTag l, net.indcomplex.shipyard.DockDef yard) {
        l.putString("yard", yard.id); l.putString("label", yard.name); l.putString("size", yard.sizeLabel() + " shipyard");
        l.putString("fits", net.indcomplex.shipyard.DockData.fitsText(yard));
        BlockPos at = net.indcomplex.shipyard.DockData.boardSpot(ow, yard);
        l.putInt("dist", p.level() == ow ? (int) Math.hypot(at.getX() - p.getX(), at.getZ() - p.getZ()) : -1);
    }

    /** Shipyards with no lot yet (nobody has been near): listed from the start, with no buy button. Loads nothing, starts nothing. */
    private static void addPaperYards(ServerLevel ow, ServerPlayer p, PropertyData d, ListTag lots) {
        java.util.Set<String> listed = new java.util.HashSet<>();
        for (Claim c : d.exts) if ("drydock".equals(c.lotKind)) listed.add(c.key);
        var all = net.indcomplex.shipyard.DockDef.list();
        var data = net.indcomplex.shipyard.DockData.get(ow);
        for (var yard : net.indcomplex.shipyard.DockData.offered(ow)) {
            if (listed.contains(yard.id)) continue;
            CompoundTag l = new CompoundTag();
            int[] b = yard.bounds();
            BlockPos at = net.indcomplex.shipyard.DockData.boardSpot(ow, yard);
            String note = data.stands(yard.id) ? "Go there once to put it up for sale" : "Gets built when you arrive";
            String standing = PropertyExt.standingShort(p, yard.nation);
            if (standing != null) note += ".\n" + standing;
            l.putInt("id", all.indexOf(yard) + 1); l.putInt("kind", 3); l.putInt("tier", PropertyExt.tierIdx("drydock")); l.putString("region", yard.nation);
            l.putInt("cat", PropertyExt.filter("drydock"));
            l.putInt("w", b[2] - b[0] + 1); l.putInt("d", b[3] - b[1] + 1); l.putInt("wh", PropertyExt.wallHeight("drydock"));
            l.putLong("price", yard.price); l.putString("owner", ""); l.putBoolean("mine", false);
            l.putString("note", note); l.putString("block", note);   // "block" keeps the buy button of an older client off
            l.putInt("x", at.getX()); l.putInt("y", at.getY()); l.putInt("z", at.getZ()); l.putInt("front", 2);
            yardTag(ow, p, l, yard);
            lots.add(l);
        }
    }

    private static CompoundTag mineTag(PropertyData d, Claim c, ServerPlayer p) {
        CompoundTag m = new CompoundTag();
        boolean lot = c.kind == Claim.Kind.LOT;
        boolean ext = c.kind == Claim.Kind.EXT;
        m.putInt("kind", lot ? 0 : ext ? 2 : 1); m.putInt("id", c.id);
        m.putString("name", ext ? PropertyExt.title(c) + ", " + net.indcomplex.factions.Nation.shortName(c.region) : lot ? ParkLayout.lot(c.id).name() : "Land claim " + new ChunkPos(new BlockPos(c.x0, 0, c.z0)).x + ", " + new ChunkPos(new BlockPos(c.x0, 0, c.z0)).z);
        m.putInt("tier", lot ? ParkLayout.lot(c.id).tier.ordinal() : -1);
        BlockPos ctr = c.center(lot ? d.groundY + 1 : ext ? c.y0 + 1 : 0);
        m.putInt("x", ctr.getX()); m.putInt("y", ctr.getY()); m.putInt("z", ctr.getZ());
        m.putInt("w", c.x1 - c.x0 + 1); m.putInt("d", c.z1 - c.z0 + 1);
        m.putBoolean("bare", ext && PropertyExt.bare(c) || c.kind == Claim.Kind.DEED);
        m.putString("size", lot ? ParkLayout.lot(c.id).tier.w + "x" + ParkLayout.lot(c.id).tier.d + " building" : ext ? PropertyExt.size(c) : (c.x1 - c.x0 + 1) + "x" + (c.z1 - c.z0 + 1) + " land");
        m.putLong("value", lot ? d.priceOf(c) : ext ? c.price : c.paid);
        m.putLong("sell", d.sellBack(c));
        m.putLong("paid", c.paid);
        m.putString("biz", c.business == null ? "" : c.business);
        m.putString("owner", c.ownerLabel()); m.putBoolean("company", c.company()); m.putInt("split", c.heirs.size()); m.putString("splitOf", c.heirsOf); m.putBoolean("canMove", canMove(p, c)); m.putBoolean("canBack", canTakeBack(p, c));
        var co = companyOf(p); m.putString("myCompany", co == null ? "" : co.name);
        m.putBoolean("isOwner", mayManage(p, c));
        m.putBoolean("built", c.built || ext);
        ListTag pl = new ListTag();
        for (String n : c.partners.values()) pl.add(StringTag.valueOf(n));
        m.put("partners", pl);
        return m;
    }
}
