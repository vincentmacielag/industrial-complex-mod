/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.business;

import net.indcomplex.business.BizData.Biz;
import net.indcomplex.business.ShopCounterBE.Listing;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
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
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;

/** Packets for the Business tablet app and the shop counter screen. The server sends snapshots; the client sends small actions. */
public final class BizNet {
    private BizNet() {}

    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("biz_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::tag, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(String action, CompoundTag args) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("biz_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Act::action, ByteBufCodecs.COMPOUND_TAG, Act::args, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.business.BizClient.state(p.tag())));
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p.action(), p.args())); });
    }

    private static final String SHOP_PREFIX = "shop_";

    static void act(ServerPlayer p, String a, CompoundTag args) {
        try {
            if (a.startsWith(SHOP_PREFIX)) shopAct(p, a, args); else bizAct(p, a, args);
        } catch (Exception ex) { p.sendSystemMessage(Component.literal("[Company] Something went wrong: " + ex.getMessage())); }
    }

    // ------------------------------------------------------------------ business app

    private static void bizAct(ServerPlayer p, String a, CompoundTag g) {
        BizData bd = BizData.get(p.server); EconData ed = EconData.get(p.server);
        UUID me = p.getUUID(); long day = Bank.day(p.server); String msg = "", pn = p.getGameProfile().getName();
        String r = null;
        boolean newco = g.getBoolean("newco");   // the founding pages, also for someone who already has a company
        if (g.contains("cid") && !g.getString("cid").equals(bd.memberOf.getOrDefault(me, "")) && !a.equals("refresh") && !a.equals("select")) {
            PacketDistributor.sendToPlayer(p, new State(bizSnapshot(p, "That page showed another company. Nothing was done. Check the name and press again.")));
            return;
        }
        String off = null;   // company features switched off: no founding or signing up for a second one
        if (a.equals("create") || a.equals("draft")) off = net.indcomplex.company.CompanyModule.refuseExtra(bd, me);
        if (a.equals("sign") && bd.drafts.get(g.getString("id")) != null && bd.drafts.get(g.getString("id")).amend.isEmpty())
            off = net.indcomplex.company.CompanyModule.refuseExtra(bd, me);
        if (off != null) { PacketDistributor.sendToPlayer(p, new State(bizSnapshot(p, off, false))); return; }
        switch (a) {
            case "refresh" -> { }
            case "select" -> { r = BizOps.select(bd, me, g.getString("id")); msg = r == null ? "Now showing " + bd.biz.get(g.getString("id")).name + ". Who pays has not changed." : r; }
            case "amend" -> {
                String[] rr = {null};
                java.util.List<BizOps.PartIn> parts = parseParts(p, g, rr);
                r = rr[0];
                if (r == null) r = BizOps.amend(bd, me, bd.memberOf.get(me), g.getBoolean("weekly"), parts, day);
                if (r == null) for (BizOps.PartIn pi : parts) {
                    ServerPlayer o = p.server.getPlayerList().getPlayer(pi.u());
                    if (o != null && o != p) o.sendSystemMessage(papersLine(pn + " drew up an amendment to " + bd.biz.get(bd.memberOf.get(me)).name + " with you."));
                }
                msg = r == null ? "Amendment sent. Nothing changes until every partner signs it." : r;
            }
            case "draft" -> {
                String[] rr = {null};
                java.util.List<BizOps.PartIn> parts = parseParts(p, g, rr);
                r = rr[0];
                if (r == null) r = BizOps.draft(bd, me, g.getString("name"), g.getInt("color"), g.getBoolean("weekly"), parts, day);
                if (r == null) for (BizOps.PartIn pi : parts) {
                    ServerPlayer o = p.server.getPlayerList().getPlayer(pi.u());
                    if (o != null && o != p) o.sendSystemMessage(papersLine(pn + " drew up a Partnership Agreement with you."));
                }
                msg = r == null ? "Agreement sent. Everyone must sign; the company opens when the last partner signs." : r;
                if (r == null && parts.size() == 1) {                      // a sole business: the one page is signed right away
                    CompoundTag s2 = new CompoundTag(); s2.putString("id", new java.util.ArrayList<>(bd.drafts.keySet()).get(bd.drafts.size() - 1));
                    bizAct(p, "sign", s2); return;
                }
            }
            case "sign" -> {
                String did = g.getString("id");
                BizData.Draft dd = bd.drafts.get(did);
                BizOps.lastOpened = false;
                r = BizOps.sign(ed, bd, me, did, day);
                if (r == null) pen(p);
                if (r == null && BizOps.lastOpened && dd != null) {          // that was the last signature: it is in force
                    Biz nb = bd.biz.get(BizOps.lastOpenedId);   // the company that paper was about, whatever is selected
                    boolean am = !dd.amend.isEmpty();
                    Business.issueCopies(p.server, bd, nb, dd, am, day);
                    msg = am ? "Signed. The amendment is now in force." : "Signed. " + nb.name + " is open!";
                } else msg = r == null ? "Signed. Waiting for the other partners." : r;
            }
            case "cancel" -> { r = BizOps.cancel(ed, bd, me, g.getString("id"), day); msg = r == null ? "Agreement cancelled. Everything was paid back." : r; }
            case "create" -> { r = BizOps.create(ed, bd, me, pn, g.getString("name"), g.getInt("color"), day); msg = r == null ? "Company founded. " + BizOps.FEE + " fee paid." : r; }
            case "deposit" -> { r = BizOps.deposit(ed, bd, me, g.getLong("n"), day); msg = r == null ? "Deposited." : r; }
            case "withdraw" -> { r = BizOps.withdraw(ed, bd, me, g.getLong("n"), day); msg = r == null ? "Withdrawn to your own account." : r; }
            case "payas" -> { r = setPayAs(p, g.getBoolean("biz")); msg = r == null ? (g.getBoolean("biz") ? "Now paying with the company account." : "Now paying with your own money.") : r; }
            case "invite" -> {
                ServerPlayer t = p.server.getPlayerList().getPlayerByName(g.getString("name"));
                if (t == null) r = "That player is not online.";
                else {
                    r = BizOps.invite(bd, me, t.getUUID(), t.getGameProfile().getName());
                    if (r == null) { t.sendSystemMessage(papersLine(pn + " offered you a job.")); sendTo(t, "Invite from " + pn + "."); }
                }
                msg = r == null ? "Invite sent to " + g.getString("name") + "." : r;
            }
            case "accept" -> { r = BizOps.accept(bd, me, g.getString("id"), pn, day); msg = r == null ? "You joined the company." : r; }
            case "decline" -> { BizOps.decline(bd, me, g.getString("id")); msg = "Invite declined."; }
            case "leave" -> { r = BizOps.leave(ed, bd, me, day); msg = r == null ? "You left the company." : r; }
            case "remove" -> { r = BizOps.remove(ed, bd, me, g.getUUID("u"), day); msg = r == null ? "Removed." : r; }
            case "role" -> { r = BizOps.setRole(bd, me, g.getUUID("u"), g.getInt("r"), day); msg = r == null ? "Role changed." : r; }
            case "transfer" -> { r = BizOps.transfer(bd, me, g.getUUID("u"), day); msg = r == null ? "Ownership handed over (you are now a partner)." : r; }
            case "close" -> { r = BizOps.close(ed, bd, me, day); msg = r == null ? "Company closed. The balance was split among the owners." : r; }
            case "settings" -> { r = BizOps.settings(bd, me, g.getString("name"), g.getInt("color"), g.getBoolean("income"), g.getLong("limit")); msg = r == null ? "Saved." : r; }
            default -> { }
        }
        PacketDistributor.sendToPlayer(p, new State(bizSnapshot(p, msg, newco && r != null || newco && a.equals("refresh"))));
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) sendBadge(o);
    }

    static void sendTo(ServerPlayer t, String msg) { }

    /** Names are looked up among online players, then the server's profile cache. */
    private static java.util.List<BizOps.PartIn> parseParts(ServerPlayer p, CompoundTag g, String[] err) {
        java.util.List<BizOps.PartIn> parts = new java.util.ArrayList<>();
        for (net.minecraft.nbt.Tag x : g.getList("parts", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x; String nm = c.getString("n");
            UUID u = null; String real = nm;
            BizData bd = BizData.get(p.server);
            ServerPlayer o = p.server.getPlayerList().getPlayerByName(nm);
            if (o != null) { u = o.getUUID(); real = o.getGameProfile().getName(); }
            else {
                for (var e : bd.biz.values()) for (var en : e.names.entrySet()) if (en.getValue().equalsIgnoreCase(nm)) { u = en.getKey(); real = en.getValue(); }
                if (u == null) { var gp = p.server.getProfileCache() == null ? java.util.Optional.<com.mojang.authlib.GameProfile>empty() : p.server.getProfileCache().get(nm); if (gp.isPresent()) { u = gp.get().getId(); real = gp.get().getName(); } }
            }
            if (u == null) { err[0] = "Nobody called " + nm + " has played here."; return parts; }
            parts.add(new BizOps.PartIn(u, real, c.getInt("s"), c.getLong("st"), c.getLong("l")));
        }
        return parts;
    }

    /** One light-blue chat line; a click opens the Papers page. */
    static Component papersLine(String text) {
        return Component.literal("[Company] " + text + " ").withStyle(net.minecraft.ChatFormatting.AQUA)
                .append(Component.literal("[Open papers]").withStyle(st -> st.withColor(net.minecraft.ChatFormatting.GREEN).withUnderlined(true)
                        .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/indcbiz papers"))));
    }
    static void pen(ServerPlayer p) {
        p.level().playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, net.minecraft.sounds.SoundSource.PLAYERS, 0.9f, 1.3f);
    }
    static void stamp(ServerPlayer p) {
        p.level().playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.BONE_BLOCK_PLACE, net.minecraft.sounds.SoundSource.PLAYERS, 1.0f, 0.7f);
    }
    /** Tiny packet content: how many papers wait for this player's signature (drives the Tablet badge). */
    public static void sendBadge(ServerPlayer p) {
        CompoundTag t = new CompoundTag(); t.putString("kind", "badge"); t.putInt("n", BizOps.pending(BizData.get(p.server), p.getUUID()));
        PacketDistributor.sendToPlayer(p, new State(t));
    }

    public static String setPayAs(ServerPlayer p, boolean biz) {
        BizData bd = BizData.get(p.server);
        if (!biz) { bd.payAs.remove(p.getUUID()); bd.setDirty(); return null; }
        String id = bd.memberOf.get(p.getUUID());
        if (id == null) return "You are not in a company.";
        bd.payAs.put(p.getUUID(), id); bd.setDirty();
        return null;
    }

    public static void openPapers(ServerPlayer p) { CompoundTag t = bizSnapshot(p, ""); t.putBoolean("papers", true); PacketDistributor.sendToPlayer(p, new State(t)); }
    public static void openBiz(ServerPlayer p) { PacketDistributor.sendToPlayer(p, new State(bizSnapshot(p, ""))); }

    static CompoundTag bizSnapshot(ServerPlayer p, String msg) { return bizSnapshot(p, msg, false); }
    static CompoundTag bizSnapshot(ServerPlayer p, String msg, boolean newco) {
        BizData bd = BizData.get(p.server);
        CompoundTag t = new CompoundTag();
        t.putString("kind", "biz"); t.putString("msg", msg);
        t.putLong("own", EconData.get(p.server).balance(p.getUUID()));
        t.putLong("fee", BizOps.FEE);
        Biz b = newco ? null : bd.biz.get(bd.memberOf.get(p.getUUID()));
        t.putBoolean("in", b != null); t.putInt("pend", BizOps.pending(bd, p.getUUID()));
        t.putBoolean("newco", newco);
        t.putString("cid", b == null ? "" : b.id);
        Biz paying = Business.active(p);
        t.putString("paying", paying == null ? "your own money" : paying.name);
        ListTag mine = new ListTag();
        for (Biz x : bd.of(p.getUUID())) { CompoundTag c = new CompoundTag(); c.putString("id", x.id); c.putString("n", x.name); mine.add(c); }
        t.put("mine", mine);
        t.putBoolean("full", bd.full(p.getUUID()));
        t.putBoolean("payBiz", b != null && b.id.equals(bd.payAs.get(p.getUUID())));
        if (b != null) {
            t.putString("name", b.name); t.putInt("color", b.color); t.putLong("bal", b.balance); t.putInt("role", b.role(p.getUUID()));
            t.putInt("myShare", b.share.getOrDefault(p.getUUID(), 0)); t.putBoolean("weekly", b.weekly);
            t.putBoolean("income", b.incomeToBiz); t.putLong("limit", b.empLimit);
            ListTag ml = new ListTag();
            for (var e : b.members.entrySet()) {
                CompoundTag c = new CompoundTag(); c.putUUID("u", e.getKey()); c.putString("n", b.nameOf(e.getKey())); c.putInt("r", e.getValue()); c.putInt("sh", b.share.getOrDefault(e.getKey(), 0)); c.putLong("lim", b.limit.getOrDefault(e.getKey(), 0L));
                ServerPlayer o = p.server.getPlayerList().getPlayer(e.getKey()); c.putBoolean("on", o != null);
                ml.add(c);
            }
            t.put("members", ml);
            ListTag ll = new ListTag(); for (String s : b.log) ll.add(StringTag.valueOf(s)); t.put("log", ll);
            ListTag pl = new ListTag();
            for (ServerPlayer o : p.server.getPlayerList().getPlayers()) if (b.role(o.getUUID()) < 0 && !bd.full(o.getUUID())) pl.add(StringTag.valueOf(o.getGameProfile().getName()));
            t.put("online", pl);
        }
        ListTag dl = new ListTag();
        for (BizData.Draft d : bd.drafts.values()) {
            if (d.part(p.getUUID()) == null) continue;
            CompoundTag c = new CompoundTag();
            c.putString("id", d.id); c.putString("n", d.name); c.putBoolean("weekly", d.weekly); c.putLong("day", d.day); c.putString("by", d.part(d.proposer) == null ? "" : d.part(d.proposer).name);
            c.putBoolean("mine", d.proposer.equals(p.getUUID())); c.putLong("fee", d.amend.isEmpty() ? BizOps.FEE : 0); c.putBoolean("am", !d.amend.isEmpty());
            ListTag pl = new ListTag();
            for (BizData.Draft.Part q : d.parts) { CompoundTag x = new CompoundTag(); x.putString("n", q.name); x.putInt("s", q.share); x.putLong("st", q.start); x.putLong("l", q.limit); x.putBoolean("sg", q.signed); x.putBoolean("nw", q.nw); x.putBoolean("me", q.u.equals(p.getUUID())); pl.add(x); }
            c.put("parts", pl); dl.add(c);
        }
        t.put("drafts", dl);
        ListTag onl = new ListTag();
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) if (!bd.full(o.getUUID()) && o != p) onl.add(StringTag.valueOf(o.getGameProfile().getName()));
        if (b == null) t.put("online", onl);
        ListTag iv = new ListTag();
        var inv = bd.invites.get(p.getUUID());
        if (inv != null) for (String id : inv) { Biz x = bd.biz.get(id); if (x != null) { CompoundTag c = new CompoundTag(); c.putString("id", id); c.putString("n", x.name); iv.add(c); } }
        t.put("invites", iv);
        return t;
    }

    // ------------------------------------------------------------------ shop counter

    static void openShop(ServerPlayer p, ShopCounterBE be) { PacketDistributor.sendToPlayer(p, new State(shopSnapshot(p, be, ""))); }

    static CompoundTag shopSnapshot(ServerPlayer p, ShopCounterBE be, String msg) {
        CompoundTag t = new CompoundTag();
        t.putString("kind", "shop"); t.putString("msg", msg);
        BlockPos pos = be.getBlockPos();
        t.putInt("x", pos.getX()); t.putInt("y", pos.getY()); t.putInt("z", pos.getZ());
        int lv = be.level(p);
        t.putInt("lv", lv); t.putString("name", be.displayName()); t.putBoolean("open", be.open); t.putLong("total", be.totalSales);
        Biz mine = Business.active(p);
        t.putString("pay", mine != null ? mine.name : "You"); t.putLong("bal", mine != null ? mine.balance : EconData.get(p.server).balance(p.getUUID()));
        t.putBoolean("bizOwned", !be.bizId.isEmpty()); t.putBoolean("canBiz", BizData.get(p.server).memberOf.containsKey(p.getUUID()));
        String counterCo = Business.nameOf(be.bizId), shownCo = Business.nameOf(BizData.get(p.server).memberOf.get(p.getUUID()));
        t.putString("salesTo", counterCo == null ? "me" : counterCo); t.putString("showing", shownCo == null ? "" : shownCo);
        ListTag ll = new ListTag();
        for (Listing l : be.listings) {
            CompoundTag c = new CompoundTag();
            c.put("item", l.sample.save(p.registryAccess())); c.putInt("stock", l.stock); c.putLong("price", l.price);
            c.putLong("ref", net.indcomplex.economy.PriceRules.suggested(Prices.idOf(l.sample.getItem()), Prices.base(Prices.idOf(l.sample.getItem())), net.indcomplex.economy.Bank.day(p.server)));
            ll.add(c);
        }
        t.put("list", ll);
        t.putBoolean("used", CounterLimit.get(p.server).usedUp(CounterLimit.ownerOf(p.server, be), p.serverLevel().getGameTime() / 24000L));
        if (lv > 0) { ListTag sl = new ListTag(); for (String s : be.sales) sl.add(StringTag.valueOf(s)); t.put("sales", sl); }
        ItemStack hand = p.getMainHandItem();
        if (!hand.isEmpty()) t.put("hand", hand.copyWithCount(1).save(p.registryAccess()));
        t.putInt("handN", hand.getCount());
        return t;
    }

    /** Moves every stack of the shelf's item from the player's bag and off hand onto the shelf, up to the shelf limit. */
    public static int stockFromBag(ServerPlayer p, Listing l) {
        int moved = 0;
        for (var list : java.util.List.of(p.getInventory().items, p.getInventory().offhand))
            for (ItemStack st : list) {
                if (st.isEmpty() || !ItemStack.isSameItemSameComponents(l.sample, st)) continue;
                int n = Math.min(st.getCount(), ShopCounterBE.MAX_STOCK - l.stock);
                if (n <= 0) continue;
                l.stock += n; st.shrink(n); moved += n;
            }
        return moved;
    }

    private static void shopAct(ServerPlayer p, String a, CompoundTag g) {
        BlockPos pos = new BlockPos(g.getInt("x"), g.getInt("y"), g.getInt("z"));
        if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 100) return;
        if (!(p.level().getBlockEntity(pos) instanceof ShopCounterBE be)) return;
        int lv = be.level(p), i = g.getInt("i"); String msg = "";
        boolean valid = i >= 0 && i < be.listings.size();
        switch (a) {
            case "shop_refresh" -> { }
            case "shop_stock" -> {
                if (lv < 1) { msg = "Only the shop's people can stock it."; break; }
                ItemStack hand = p.getMainHandItem();
                if (hand.isEmpty()) { msg = "Hold the item you want to sell in your hand."; break; }
                int n = g.getBoolean("one") ? 1 : hand.getCount();
                Listing l = null;
                for (Listing x : be.listings) if (ItemStack.isSameItemSameComponents(x.sample, hand)) l = x;
                if (l == null) {
                    if (be.listings.size() >= ShopCounterBE.MAX_LISTINGS) { msg = "The counter holds " + ShopCounterBE.MAX_LISTINGS + " different items."; break; }
                    l = new Listing(); l.sample = hand.copyWithCount(1);
                    long ref = Prices.base(Prices.idOf(hand.getItem()));
                    l.price = ref > 0 ? net.indcomplex.economy.PriceRules.suggested(Prices.idOf(hand.getItem()), Math.max(1, Math.round(ref * 1.1)), net.indcomplex.economy.Bank.day(p.server)) : 10;
                    be.listings.add(l);
                }
                if (g.getBoolean("all")) {   // every matching stack in the bag, the hand included
                    int moved = stockFromBag(p, l);
                    msg = moved == 0 ? "That shelf is full." : "Stocked " + moved + "x " + l.sample.getHoverName().getString() + ".";
                    if (moved > 0) be.changed();
                    break;
                }
                n = Math.min(n, ShopCounterBE.MAX_STOCK - l.stock);
                if (n <= 0) { msg = "That shelf is full."; break; }
                l.stock += n; hand.shrink(n);
                msg = "Stocked " + n + "x " + l.sample.getHoverName().getString() + ". Set the price with the - and + buttons.";
                be.changed();
            }
            case "shop_restock" -> {
                // it empties the bag into every shelf, and only partners can take stock back out
                if (lv < 2) { msg = "Only partners and owners restock every shelf at once."; break; }
                int moved = 0;
                for (Listing l : be.listings) moved += stockFromBag(p, l);
                msg = moved == 0 ? "Nothing in your inventory fits a shelf here." : "Put " + moved + " more items on the shelves.";
                if (moved > 0) be.changed();
            }
            case "shop_price" -> {
                if (lv < 2 || !valid) { msg = lv < 2 ? "Only partners and owners set prices." : ""; break; }
                be.listings.get(i).price = Math.max(1, Math.min(ShopCounterBE.MAX_PRICE, g.getLong("price")));
                be.changed();
            }
            case "shop_take" -> {
                if (lv < 2 || !valid) { msg = lv < 2 ? "Only partners and owners take stock out." : ""; break; }
                Listing l = be.listings.get(i);
                int n = Math.min(l.stock, Math.min(l.sample.getMaxStackSize(), Math.max(1, g.getInt("n"))));
                if (n > 0) { l.stock -= n; Bank.give(p, l.sample.copyWithCount(n)); msg = "Took " + n + "."; }
                be.changed();
            }
            case "shop_del" -> {
                if (lv < 2 || !valid) break;
                Listing l = be.listings.get(i);
                if (l.stock > 0) { msg = "Take the stock out first."; break; }
                be.listings.remove(i); be.changed();
            }
            case "shop_buy" -> {
                if (!valid) break;
                if (lv > 0) { msg = "You run this shop. Take stock out instead."; break; }
                if (!be.open) { msg = "The shop is closed."; break; }
                Listing l = be.listings.get(i);
                int n = Math.max(1, Math.min(64, g.getInt("n")));
                if (l.stock < n) { msg = "Only " + l.stock + " left."; break; }
                long total = l.price * n;
                if (!Bank.charge(p, total, "Shop: " + n + "x " + l.sample.getHoverName().getString())) { msg = "Not enough money: " + Money.fmt(total) + " needed."; break; }
                l.stock -= n;
                ItemStack out = l.sample.copyWithCount(n);
                // a stack bigger than the max stack size is split by the inventory add
                while (!out.isEmpty()) { int k = Math.min(out.getCount(), out.getMaxStackSize()); Bank.give(p, out.split(k)); }
                be.pay((net.minecraft.server.level.ServerLevel) p.level(), total, n + "x " + l.sample.getHoverName().getString(), p.getGameProfile().getName());
                Bank.cash(p);
                msg = "Bought " + n + "x " + l.sample.getHoverName().getString() + " for " + Money.fmt(total) + ".";
                be.changed();
            }
            case "shop_open" -> { if (lv < 2) { msg = "Only partners and owners open and close the shop."; break; } be.open = g.getBoolean("open"); be.changed(); }
            case "shop_name" -> {
                if (lv < 2) break;
                String nm = g.getString("name").trim();
                if (nm.length() > 24) nm = nm.substring(0, 24);
                be.customName = nm; be.refreshSign(); msg = "Sign updated.";
            }
            case "shop_owner" -> {
                if (lv < 2) break;
                BizData bd = BizData.get(p.server);
                if (g.getBoolean("biz")) {
                    String id = bd.memberOf.get(p.getUUID());
                    if (id == null) { msg = "You are not in a company."; break; }
                    be.bizId = id; msg = "Sales now go to " + bd.biz.get(id).name + ".";
                } else { be.bizId = ""; be.owner = p.getUUID(); be.ownerName = p.getGameProfile().getName(); msg = "Sales now go to you."; }
                be.refreshSign();
            }
            default -> { }
        }
        PacketDistributor.sendToPlayer(p, new State(shopSnapshot(p, be, msg)));
    }
}
