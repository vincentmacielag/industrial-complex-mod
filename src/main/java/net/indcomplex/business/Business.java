/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.business;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.business.BizData.Biz;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;

public final class Business {
    private Business() {}

    public static final DeferredBlock<ShopCounterBlock> COUNTER = Reg.BLOCKS.register("shop_counter",
            () -> new ShopCounterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.0f).sound(SoundType.WOOD).noOcclusion().lightLevel(s -> 10)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ShopCounterBE>> COUNTER_BE = Reg.BLOCK_ENTITIES.register("shop_counter",
            () -> BlockEntityType.Builder.of(ShopCounterBE::new, COUNTER.get()).build(null));
    public static final DeferredItem<BlockItem> COUNTER_ITEM = Reg.item("shop_counter", p -> new BlockItem(COUNTER.get(), p), Reg.Tab.ECONOMY);

    public static final DeferredItem<net.minecraft.world.item.Item> AGREEMENT = Reg.item("partnership_agreement", p -> new net.minecraft.world.item.Item(p.stacksTo(16)) {
        @Override public net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level l, net.minecraft.world.entity.player.Player pl, net.minecraft.world.InteractionHand h) {
            if (!l.isClientSide && pl instanceof ServerPlayer sp) BizNet.openPapers(sp);
            return net.minecraft.world.InteractionResultHolder.sidedSuccess(pl.getItemInHand(h), l.isClientSide);
        }
    }, Reg.Tab.ECONOMY);
    public static final DeferredBlock<CertificateBlock> CERT_BLOCK = Reg.BLOCKS.register("certificate_frame",
            () -> new CertificateBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(0.5f).sound(SoundType.WOOD).noOcclusion().noCollission()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CertificateBE>> CERT_BE = Reg.BLOCK_ENTITIES.register("certificate_frame",
            () -> BlockEntityType.Builder.of(CertificateBE::new, CERT_BLOCK.get()).build(null));
    /** The framed certificate: use it on the side of a block to hang it on a wall. */
    public static final DeferredItem<BlockItem> CERTIFICATE = Reg.item("business_certificate", p -> new BlockItem(CERT_BLOCK.get(), p.stacksTo(1)), Reg.Tab.ECONOMY);

    public static ItemStack certificate(String bizName) {
        ItemStack st = new ItemStack(CERTIFICATE.get());
        if (bizName != null && !bizName.isEmpty()) {
            st.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Certificate: " + bizName));
            CompoundTag t = new CompoundTag(); t.putString("bizname", bizName);
            st.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(t));
        }
        return st;
    }

    static CompoundTag specFor(String name) {   // dev sample for the tooltip
        CompoundTag t = new CompoundTag(); t.putString("name", name); t.putLong("day", 3);
        net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag(), g = new net.minecraft.nbt.ListTag();
        l.add(net.minecraft.nbt.StringTag.valueOf("Dev  50%  puts in $1,000")); l.add(net.minecraft.nbt.StringTag.valueOf("Friend  50%  puts in $1,000, spends up to $500"));
        g.add(net.minecraft.nbt.StringTag.valueOf("Dev")); g.add(net.minecraft.nbt.StringTag.valueOf("Friend"));
        t.put("lines", l); t.put("sig", g); return t;
    }

    /** A signed copy of the paper: names, shares and an italic blue signature for every partner. */
    public static ItemStack signedCopy(CompoundTag spec) {
        ItemStack st = new ItemStack(AGREEMENT.get());
        st.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal((spec.getBoolean("am") ? "Amendment: " : "Partnership Agreement: ") + spec.getString("name")).withStyle(net.minecraft.ChatFormatting.GOLD));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.literal("Signed copy, day " + spec.getLong("day")).withStyle(net.minecraft.ChatFormatting.GRAY));
        for (net.minecraft.nbt.Tag x : spec.getList("lines", net.minecraft.nbt.Tag.TAG_STRING)) lore.add(Component.literal(x.getAsString()).withStyle(net.minecraft.ChatFormatting.WHITE));
        lore.add(Component.empty());
        for (net.minecraft.nbt.Tag x : spec.getList("sig", net.minecraft.nbt.Tag.TAG_STRING))
            lore.add(Component.literal("~ " + x.getAsString()).withStyle(net.minecraft.ChatFormatting.ITALIC, net.minecraft.ChatFormatting.BLUE));
        st.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(lore));
        st.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 1);
        return st;
    }

    /** The paper is in force: every partner gets a signed copy (and a wall certificate for a new business). Offline partners get theirs at login. */
    static void issueCopies(MinecraftServer srv, BizData bd, Biz b, BizData.Draft d, boolean amend, long day) {
        CompoundTag spec = new CompoundTag();
        spec.putString("name", b.name); spec.putLong("day", day); spec.putBoolean("am", amend);
        net.minecraft.nbt.ListTag lines = new net.minecraft.nbt.ListTag(), sig = new net.minecraft.nbt.ListTag();
        for (BizData.Draft.Part p : d.parts) {
            lines.add(net.minecraft.nbt.StringTag.valueOf(p.name + ": " + p.share + "%" + (p.start > 0 ? ", puts in " + Money.fmt(p.start) : "") + (p.limit > 0 ? ", spends up to " + Money.fmt(p.limit) : "")));
            sig.add(net.minecraft.nbt.StringTag.valueOf(p.name));
        }
        lines.add(net.minecraft.nbt.StringTag.valueOf(d.weekly ? "Profit paid out weekly by share." : "Profit stays in the account."));
        spec.put("lines", lines); spec.put("sig", sig);
        for (BizData.Draft.Part p : d.parts) {
            List<CompoundTag> items = new ArrayList<>();
            items.add(kind(spec, "agr"));
            if (!amend) items.add(kind(spec, "cert"));
            ServerPlayer o = srv.getPlayerList().getPlayer(p.u);
            if (o != null) {
                for (CompoundTag it : items) giveSpec(o, it);
                o.sendSystemMessage(Component.literal("[Company] " + (amend ? "The amendment to " : "") + b.name + (amend ? " is in force. Your signed copy is in your inventory." : " is open! Your signed copy and the wall certificate are in your inventory.")).withStyle(net.minecraft.ChatFormatting.AQUA));
                BizNet.stamp(o);
            } else bd.owed.computeIfAbsent(p.u, k -> new ArrayList<>()).addAll(items);
        }
        bd.setDirty();
    }
    private static CompoundTag kind(CompoundTag spec, String k) { CompoundTag c = spec.copy(); c.putString("k", k); return c; }
    /** An item for a player who may be away: into the inventory now, else kept and handed over at the next login. */
    public static void handTo(net.minecraft.server.MinecraftServer srv, UUID who, ItemStack stack) {
        ServerPlayer o = srv.getPlayerList().getPlayer(who);
        if (o != null && o.isAlive()) { Bank.give(o, stack); return; }
        CompoundTag c = new CompoundTag();
        c.putString("k", "item");
        c.put("item", stack.save(srv.registryAccess()));
        BizData bd = BizData.get(srv);
        bd.owed.computeIfAbsent(who, k -> new ArrayList<>()).add(c);
        bd.setDirty();
    }
    private static void giveSpec(ServerPlayer o, CompoundTag it) {
        if (it.getString("k").equals("item")) { Bank.give(o, ItemStack.parseOptional(o.registryAccess(), it.getCompound("item"))); return; }
        Bank.give(o, it.getString("k").equals("cert") ? certificate(it.getString("name")) : signedCopy(it));
    }
    static void deliverOwed(ServerPlayer p) {
        BizData bd = BizData.get(p.server);
        List<CompoundTag> l = bd.owed.remove(p.getUUID());
        if (l == null) return;
        for (CompoundTag it : l) giveSpec(p, it);
        bd.setDirty();
        boolean items = l.stream().anyMatch(it -> it.getString("k").equals("item")), papers = l.stream().anyMatch(it -> !it.getString("k").equals("item"));
        if (papers) p.sendSystemMessage(Component.literal("[Company] Your signed papers from while you were away are in your inventory.").withStyle(net.minecraft.ChatFormatting.AQUA));
        if (items) p.sendSystemMessage(Component.literal("Things packed up for you while you were away are in your inventory.").withStyle(net.minecraft.ChatFormatting.AQUA));
    }


    /** True when the player may use something owned by ownerUuid: they own it, or they are in the same business as the owner (the business owns it). */
    public static boolean canUse(ServerPlayer p, UUID ownerUuid) { return p != null && canUse(p.getUUID(), ownerUuid); }
    public static boolean canUse(UUID player, UUID ownerUuid) {
        if (player == null || ownerUuid == null) return false;
        return player.equals(ownerUuid) || sameBiz(player, ownerUuid);
    }
    /** The business id the player pays with right now ("" = their own money). */
    public static String payerOf(ServerPlayer p) { Biz b = active(p); return b == null ? "" : b.id; }
    public static String payerName(ServerPlayer p) { Biz b = active(p); return b == null ? "your own money" : b.name; }

    public static void init(IEventBus modBus) {
        modBus.addListener(BizNet::register);
        NeoForge.EVENT_BUS.addListener(Business::commands);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> {
            if (e.getServer().getTickCount() % 1200 != 7) return;
            BizOps.weekly(EconData.get(e.getServer()), BizData.get(e.getServer()), Bank.day(e.getServer()));
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            BizData bd = BizData.get(p.server);
            List<String> inv = bd.invites.get(p.getUUID());
            deliverOwed(p);
            int n = BizOps.pending(bd, p.getUUID());
            if (n > 0) p.sendSystemMessage(BizNet.papersLine(n == 1 ? "You have a paper waiting for your signature." : "You have " + n + " papers waiting for your signature."));
            BizNet.sendBadge(p);
        });
    }

    // ------------------------------------------------------------------ payment routing (called from economy/Bank)

    private static final String[] PERSONAL = {"Withdrew", "Deposited", "Police fine", "Bail", "Bribe", "Casino", "Admin grant", "Hall fee", "ledger", "rumor", "Tip:", "smuggler", "laundered", "fence", "Fence", "Paid into", "Taken from", "Founded"};
    private static boolean personalReason(String r) { for (String s : PERSONAL) if (r != null && r.startsWith(s)) return true; return false; }
    private static final Map<UUID, String> LAST_PAID = new HashMap<>();

    public static Biz active(ServerPlayer p) {
        BizData bd = BizData.get(p.server);
        String id = bd.payAs.get(p.getUUID());
        if (id == null) return null;
        Biz b = bd.biz.get(id);
        if (b == null || b.role(p.getUUID()) < 0) { bd.payAs.remove(p.getUUID()); bd.setDirty(); return null; }
        return b;
    }

    /** 0 = not a business payment (caller pays from the personal account), 1 = the business paid, -1 = refused (player was told). */
    public static int charge(ServerPlayer p, long amt, String reason) {
        if (personalReason(reason)) return 0;
        Biz b = active(p);
        if (b == null) return 0;
        String[] out = {""};
        BizData bd = BizData.get(p.server);
        if (!BizOps.spend(bd, b, p.getUUID(), amt, reason == null ? "" : reason, Bank.day(p.server), out)) {
            p.sendSystemMessage(Component.literal("[Company] " + out[0] + (net.indcomplex.hq.my.Payer.active() ? " Nothing was bought: the company that has this facility pays for it."
                    : " Switch back to your own money in the Tablet > Company bank.")));
            return -1;
        }
        if (amt > 0) LAST_PAID.put(p.getUUID(), b.id + "|" + p.server.overworld().getGameTime());
        return 1;
    }

    public static boolean deposit(ServerPlayer p, long amt, String reason) {
        if (personalReason(reason)) return false;
        Biz b = active(p);
        if (b == null || !b.incomeToBiz || amt <= 0) return false;
        BizOps.income(BizData.get(p.server), b, p.getUUID(), amt, reason == null ? "" : reason, Bank.day(p.server));
        return true;
    }

    /** Balance shown while paying as the business, or -1 for the personal one. */
    public static long balance(ServerPlayer p) { Biz b = active(p); return b == null ? -1 : b.balance; }

    /** Money from selling something the company owns: into its account, whoever sells and however they are paying. False when there is no such company. */
    public static boolean payCompany(String bizId, ServerPlayer by, long amt, String reason) {
        BizData bd = BizData.get(by.server);
        Biz b = bd.biz.get(bizId);
        if (b == null) return false;
        BizOps.income(bd, b, by.getUUID(), amt, reason, Bank.day(by.server));
        return true;
    }

    /** Property modules call this right after a successful purchase: the business id the buyer just paid with, or "". */
    public static String takePaid(ServerPlayer p) {
        String s = LAST_PAID.remove(p.getUUID());
        if (s == null) return "";
        int i = s.indexOf('|');
        return Long.parseLong(s.substring(i + 1)) == p.server.overworld().getGameTime() ? s.substring(0, i) : "";   // only a payment made this very tick counts
    }

    /** The company's name right now, or null when there is no such company (never founded, or closed). */
    public static String nameOf(String bizId) {
        if (bizId == null || bizId.isEmpty()) return null;
        MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (s == null) return null;
        Biz b = BizData.get(s).biz.get(bizId);
        return b == null ? null : b.name;
    }
    public static boolean isMember(String bizId, UUID u) {
        if (bizId == null || bizId.isEmpty() || u == null) return false;
        MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (s == null) return false;
        Biz b = BizData.get(s).biz.get(bizId);
        return b != null && b.role(u) >= 0;
    }
    public static boolean sameBiz(UUID a, UUID b) {
        if (a == null || b == null) return false;
        MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (s == null) return false;
        return BizData.get(s).together(a, b);   // any company that holds both, not only the selected one
    }

    // ------------------------------------------------------------------ commands

    private static void say(net.minecraft.commands.CommandSourceStack c, String s) { c.sendSuccess(() -> Component.literal(s), false); }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcbiz")
            .then(Commands.literal("selftest").requires(s -> s.hasPermission(2))
                .executes(c -> selfTest(c.getSource(), 20000))
                .then(Commands.argument("moves", IntegerArgumentType.integer(10, 500000)).executes(c -> selfTest(c.getSource(), IntegerArgumentType.getInteger(c, "moves")))))
            .then(Commands.literal("create").then(Commands.argument("name", StringArgumentType.greedyString()).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                String r = net.indcomplex.company.CompanyModule.refuseExtra(BizData.get(p.server), p.getUUID());
                if (r == null) r = BizOps.create(EconData.get(p.server), BizData.get(p.server), p.getUUID(), p.getGameProfile().getName(), StringArgumentType.getString(c, "name"), 0x2563EB, Bank.day(p.server));
                say(c.getSource(), r == null ? "Company founded." : r); return 1; })))
            .then(Commands.literal("testadd").requires(s -> s.hasPermission(2)).then(Commands.argument("name", StringArgumentType.word()).executes(c -> {   // dev: put an offline-mode test player in my company
                ServerPlayer p = c.getSource().getPlayerOrException(); BizData bd = BizData.get(p.server); String n = StringArgumentType.getString(c, "name");
                UUID u = UUID.nameUUIDFromBytes(("OfflinePlayer:" + n).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                String r = BizOps.invite(bd, p.getUUID(), u, n);
                if (r == null) r = BizOps.accept(bd, u, bd.memberOf.get(p.getUUID()), n, Bank.day(p.server));
                say(c.getSource(), r == null ? n + " is in." : r); return 1; })))
            .then(Commands.literal("testpartner").requires(s -> s.hasPermission(2)).then(Commands.argument("name", StringArgumentType.word()).executes(c -> {   // dev: make that test member a partner (no spending limit)
                ServerPlayer p = c.getSource().getPlayerOrException(); BizData bd = BizData.get(p.server);
                String r = BizOps.setRole(bd, p.getUUID(), UUID.nameUUIDFromBytes(("OfflinePlayer:" + StringArgumentType.getString(c, "name")).getBytes(java.nio.charset.StandardCharsets.UTF_8)), BizData.PARTNER, Bank.day(p.server));
                say(c.getSource(), r == null ? "Partner." : r); return 1; })))
            .then(Commands.literal("testrename").requires(s -> s.hasPermission(2)).then(Commands.argument("name", StringArgumentType.greedyString()).executes(c -> {   // dev: the Settings "rename" of my company
                ServerPlayer p = c.getSource().getPlayerOrException(); BizData bd = BizData.get(p.server); Biz b = bd.biz.get(bd.memberOf.get(p.getUUID()));
                String r = b == null ? "You are not in a company." : BizOps.settings(bd, p.getUUID(), StringArgumentType.getString(c, "name"), b.color, b.incomeToBiz, b.empLimit);
                say(c.getSource(), r == null ? "Renamed." : r); return 1; })))
            .then(Commands.literal("testdraft").requires(s -> s.hasPermission(2)).executes(c -> {   // dev: a draft agreement with an imaginary second partner
                ServerPlayer p = c.getSource().getPlayerOrException();
                List<BizOps.PartIn> ps = List.of(new BizOps.PartIn(p.getUUID(), p.getGameProfile().getName(), 60, 1000, 0), new BizOps.PartIn(new UUID(9, 9), "Mara Quinn", 40, 500, 750));
                String r = BizOps.draft(BizData.get(p.server), p.getUUID(), "Quinn & Dev Fabrication", 0x16A34A, true, ps, Bank.day(p.server));
                say(c.getSource(), r == null ? "Draft made." : r); BizNet.openPapers(p); return 1; }))
            .then(Commands.literal("test6draft").requires(s -> s.hasPermission(2)).executes(c -> {   // dev: a draft with six partners and long names
                ServerPlayer p = c.getSource().getPlayerOrException();
                String[] nm = {"Maximilian_Fenwick", "Wilhelmina_Okafor", "Bartholomew_Li", "Anastasia_Petrov", "Cornelius_Reyes"};
                List<BizOps.PartIn> ps = new ArrayList<>(); ps.add(new BizOps.PartIn(p.getUUID(), p.getGameProfile().getName(), 20, 1000, 0));
                for (int i = 0; i < 5; i++) ps.add(new BizOps.PartIn(new UUID(8, i), nm[i], 16, 500 * (i + 1), 1000L * i));
                String r = BizOps.draft(BizData.get(p.server), p.getUUID(), "Longhorn Machine Works", 0xEA8A0C, true, ps, Bank.day(p.server));
                say(c.getSource(), r == null ? "Draft made." : r); BizNet.openPapers(p); BizNet.sendBadge(p); return 1; }))
            .then(Commands.literal("test6biz").requires(s -> s.hasPermission(2)).executes(c -> {   // dev: a running business with six members and long names
                ServerPlayer p = c.getSource().getPlayerOrException();
                BizData bd = BizData.get(p.server);
                String r = BizOps.create(EconData.get(p.server), bd, p.getUUID(), p.getGameProfile().getName(), "Longhorn Machine Works", 0xEA8A0C, Bank.day(p.server));
                Biz b = bd.biz.get(bd.memberOf.get(p.getUUID()));
                if (b != null) {
                    String[] nm = {"Maximilian_Fenwick", "Wilhelmina_Okafor", "Bartholomew_Li", "Anastasia_Petrov", "Cornelius_Reyes"};
                    for (int i = 0; i < 5; i++) { UUID u = new UUID(8, i); b.members.put(u, i % 3 == 0 ? BizData.EMPLOYEE : BizData.PARTNER); b.names.put(u, nm[i]); bd.memberOf.put(u, b.id); if (i % 3 != 0) b.share.put(u, 10); }
                    for (int i = 0; i < 12; i++) b.note("D" + i + "  " + nm[i % 5] + " bought a very long item name for $" + (100 + i));
                    bd.setDirty();
                }
                say(c.getSource(), r == null ? "Company with six members made." : r); BizNet.openBiz(p); return 1; }))
            .then(Commands.literal("view").requires(s -> s.hasPermission(2)).then(Commands.argument("tab", IntegerArgumentType.integer(0, 5)).executes(c -> {   // dev: open the business screen on a tab (5 = amendment builder)
                ServerPlayer p = c.getSource().getPlayerOrException(); int t = IntegerArgumentType.getInteger(c, "tab");
                CompoundTag s = BizNet.bizSnapshot(p, ""); s.putInt("tab", t == 5 ? 4 : t); s.putInt("sub", t == 5 ? 2 : 0);
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new BizNet.State(s)); return 1; })))
            .then(Commands.literal("cancelall").requires(s -> s.hasPermission(2)).executes(c -> {   // dev: cancel every open paper that includes me
                ServerPlayer p = c.getSource().getPlayerOrException(); BizData bd = BizData.get(p.server);
                for (String id : new ArrayList<>(bd.drafts.keySet())) if (bd.drafts.get(id).part(p.getUUID()) != null) BizOps.cancel(EconData.get(p.server), bd, p.getUUID(), id, Bank.day(p.server));
                BizNet.openBiz(p); return 1; }))
            .then(Commands.literal("signall").requires(s -> s.hasPermission(2)).executes(c -> {   // dev: sign every open paper that includes me
                ServerPlayer p = c.getSource().getPlayerOrException();
                for (String id : new ArrayList<>(BizData.get(p.server).drafts.keySet())) { CompoundTag t = new CompoundTag(); t.putString("id", id); BizNet.act(p, "sign", t); }
                return 1; }))
            .then(Commands.literal("closebiz").requires(s -> s.hasPermission(2)).executes(c -> {   // dev: close my business
                ServerPlayer p = c.getSource().getPlayerOrException();
                say(c.getSource(), String.valueOf(BizOps.close(EconData.get(p.server), BizData.get(p.server), p.getUUID(), Bank.day(p.server)))); BizNet.openBiz(p); return 1; }))
            .then(Commands.literal("shopdev").requires(s -> s.hasPermission(2)).then(Commands.argument("what", StringArgumentType.word()).executes(c -> {   // dev: stock | nobody for the nearest shop counter
                ServerPlayer p = c.getSource().getPlayerOrException(); String w = StringArgumentType.getString(c, "what");
                if (w.equals("place")) {   // dev: put a counter 2 blocks in front of the player, owned by the player (same as placing the item)
                    net.minecraft.core.Direction f = p.getDirection(); BlockPos q = p.blockPosition().relative(f, 2);
                    var st = COUNTER.get().defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, f.getOpposite());
                    p.level().setBlock(q, st, 3); st.getBlock().setPlacedBy(p.level(), q, st, p, new ItemStack(st.getBlock()));
                    say(c.getSource(), "counter placed at " + q.toShortString()); return 1;
                }
                if (w.equals("cert")) {   // dev: a small stone wall 4 blocks ahead with the business certificate on the side facing the player
                    net.minecraft.core.Direction f = p.getDirection(); BlockPos base = p.blockPosition().relative(f, 4);
                    for (int dx = -2; dx <= 2; dx++) for (int dy = 0; dy <= 3; dy++) p.level().setBlock(base.relative(f.getClockWise(), dx).above(dy), net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState(), 3);
                    BlockPos q = base.above(1).relative(f.getOpposite());
                    var st = CERT_BLOCK.get().defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, f.getOpposite());
                    p.level().setBlock(q, st, 3); ItemStack it = certificate("Twin Forge Works"); st.getBlock().setPlacedBy(p.level(), q, st, p, it);
                    p.getInventory().add(signedCopy(specFor("Twin Forge Works")));
                    say(c.getSource(), "certificate placed at " + q.toShortString()); return 1;
                }
                if (w.equals("npc")) {
                    for (BlockPos q : BlockPos.betweenClosed(p.blockPosition().offset(-6, -3, -6), p.blockPosition().offset(6, 3, 6))) if (p.level().getBlockEntity(q) instanceof ShopCounterBE be && p.level() instanceof net.minecraft.server.level.ServerLevel sl) {
                        int n = 0; for (int i = 0; i < 4; i++) if (ShopCounterBE.npcSale(sl, be)) n++;
                        say(c.getSource(), "NPC customers bought " + n + " items; company now " + (be.bizId.isEmpty() ? "(own money)" : Money.fmt(BizData.get(p.server).biz.get(be.bizId).balance))); return 1; }
                    return 0;
                }
                for (BlockPos q : BlockPos.betweenClosed(p.blockPosition().offset(-6, -3, -6), p.blockPosition().offset(6, 3, 6))) {
                    if (!(p.level().getBlockEntity(q) instanceof ShopCounterBE be)) continue;
                    if (w.equals("nobody")) { be.owner = null; be.ownerName = "Old Marta"; be.bizId = ""; be.refreshSign(); }
                    else {
                        be.listings.clear();
                        net.minecraft.world.item.Item[] its = {net.minecraft.world.item.Items.IRON_INGOT, net.minecraft.world.item.Items.COPPER_INGOT, net.minecraft.world.item.Items.BREAD, net.minecraft.world.item.Items.COAL};
                        long[] pr = {12, 8, 5, 6};
                        for (int i = 0; i < its.length; i++) { ShopCounterBE.Listing l = new ShopCounterBE.Listing(); l.sample = new ItemStack(its[i]); l.stock = 40 + i; l.price = pr[i]; be.listings.add(l); }
                        be.changed();
                    }
                    return 1;
                }
                return 0; })))
            .then(Commands.literal("propose").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("name", StringArgumentType.greedyString()).executes(c -> {   // 50/50 agreement with another player (same path as the Tablet form)
                ServerPlayer p = c.getSource().getPlayerOrException(), o = EntityArgument.getPlayer(c, "player");
                CompoundTag g = new CompoundTag(); g.putString("name", StringArgumentType.getString(c, "name")); g.putInt("color", 0x16A34A); g.putBoolean("weekly", true);
                net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
                CompoundTag a1 = new CompoundTag(); a1.putString("n", p.getGameProfile().getName()); a1.putInt("s", 50); a1.putLong("st", 1000); a1.putLong("l", 0); l.add(a1);
                CompoundTag a2 = new CompoundTag(); a2.putString("n", o.getGameProfile().getName()); a2.putInt("s", 50); a2.putLong("st", 1000); a2.putLong("l", 500); l.add(a2);
                g.put("parts", l); BizNet.act(p, "draft", g); return 1; }))))
            .then(Commands.literal("sign").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                for (String id : new ArrayList<>(BizData.get(p.server).drafts.keySet())) { BizData.Draft d = BizData.get(p.server).drafts.get(id); if (d != null && d.part(p.getUUID()) != null && !d.part(p.getUUID()).signed) { CompoundTag t = new CompoundTag(); t.putString("id", id); BizNet.act(p, "sign", t); } }
                return 1; }))
            .then(Commands.literal("testspend").requires(s -> s.hasPermission(2)).then(Commands.argument("amount", LongArgumentType.longArg(1)).executes(c -> {   // dev: one purchase through the normal payment routing
                ServerPlayer p = c.getSource().getPlayerOrException();
                int r = charge(p, LongArgumentType.getLong(c, "amount"), "Test purchase");
                say(c.getSource(), "testspend " + LongArgumentType.getLong(c, "amount") + " -> " + (r == 1 ? "PAID by company" : r == -1 ? "REFUSED" : "personal")); return 1; })))
            .then(Commands.literal("canuse").requires(s -> s.hasPermission(2)).then(Commands.argument("owner", EntityArgument.player()).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException(), o = EntityArgument.getPlayer(c, "owner");
                say(c.getSource(), "canUse(" + p.getGameProfile().getName() + ", owner " + o.getGameProfile().getName() + ") = " + canUse(p, o.getUUID()) + "  payerOf=" + payerOf(p)); return 1; })))
            .then(Commands.literal("fake").requires(s -> s.hasPermission(2)).then(Commands.argument("phase", IntegerArgumentType.integer(1, 2)).executes(c -> {   // dev: two fake players, phase 1 = half-signed paper, (restart), phase 2 = rest
                MinecraftServer sv = c.getSource().getServer(); BizData bd = BizData.get(sv); EconData ed = EconData.get(sv); long day = sv.overworld().getGameTime() / 24000;
                UUID A = UUID.fromString("00000000-0000-0000-0000-00000000a001"), B = UUID.fromString("00000000-0000-0000-0000-00000000b002");
                int ph = IntegerArgumentType.getInteger(c, "phase"); List<String> out = new ArrayList<>();
                java.util.function.BiConsumer<String, Boolean> chk = (n, ok) -> out.add((ok ? "FAKE-PASS " : "FAKE-FAIL ") + n);
                if (ph == 1) {
                    ed.add(A, 20000, "fake", day); ed.add(B, 20000, "fake", day);
                    long t0 = BizOps.total(ed, bd);
                    String er = BizOps.draft(bd, A, "Fake Partners", 0x16A34A, true, List.of(new BizOps.PartIn(A, "FakeA", 50, 1000, 0), new BizOps.PartIn(B, "FakeB", 50, 1000, 500)), day);
                    chk.accept("draft made", er == null);
                    String id = bd.drafts.values().stream().filter(d -> d.name.equals("Fake Partners")).map(d -> d.id).findFirst().orElse("");
                    chk.accept("A signs", BizOps.sign(ed, bd, A, id, day) == null);
                    chk.accept("A start money + fee held (own balance 20000-1000-500)", ed.balance(A) == 18500);
                    chk.accept("company NOT open yet", bd.biz.values().stream().noneMatch(b -> b.name.equals("Fake Partners")));
                    chk.accept("money total kept (before=" + t0 + ", now=" + BizOps.total(ed, bd) + ")", BizOps.total(ed, bd) == t0);
                    bd.setDirty(); ed.setDirty();
                    out.add("FAKE-STATE paper " + id + " half signed, escrow held. Now stop and start the server, then run phase 2.");
                } else {
                    BizData.Draft d = bd.drafts.values().stream().filter(x -> x.name.equals("Fake Partners")).findFirst().orElse(null);
                    chk.accept("after restart: paper still there", d != null);
                    if (d == null) { for (String l : out) say(c.getSource(), l); return 0; }
                    chk.accept("after restart: A's signature and escrow kept", d.part(A).signed && d.part(A).escrow == 1000 && d.fee == 500 && ed.balance(A) == 18500);
                    long t0 = BizOps.total(ed, bd);
                    chk.accept("B (offline until now) signs", BizOps.sign(ed, bd, B, d.id, day) == null);
                    Biz b = bd.biz.values().stream().filter(x -> x.name.equals("Fake Partners")).findFirst().orElse(null);
                    chk.accept("company opens with both start moneys (2000)", b != null && b.balance == 2000);
                    chk.accept("total after opening = before minus the 500 founding fee (before=" + t0 + ", now=" + BizOps.total(ed, bd) + ")", BizOps.total(ed, bd) == t0 - 500);
                    if (b != null) {
                        chk.accept("both deposit", BizOps.deposit(ed, bd, A, 300, day) == null && BizOps.deposit(ed, bd, B, 200, day) == null && b.balance == 2500);
                        String[] o = new String[1];
                        chk.accept("B spends 400 (limit 500): allowed", BizOps.spend(bd, b, B, 400, "fake", day, o));
                        boolean over = BizOps.spend(bd, b, B, 600, "fake", day, o);
                        chk.accept("B spends 600 (limit 500): refused [" + o[0] + "]", !over);
                        chk.accept("A (owner) spends 600: allowed", BizOps.spend(bd, b, A, 600, "fake", day, o));
                        chk.accept("land: Business.isMember(biz, B) and (biz, A)", isMember(b.id, B) && isMember(b.id, A));
                        chk.accept("machines/shop: sameBiz(A,B) and not sameBiz(A, stranger)", sameBiz(A, B) && !sameBiz(A, UUID.randomUUID()));
                        long bb = ed.balance(B), bal = b.balance;
                        chk.accept("B leaves", BizOps.leave(ed, bd, B, day) == null);
                        chk.accept("B got a payout of his share (50% of " + bal + " = " + (bal / 2) + ")", ed.balance(B) - bb == bal / 2);
                        chk.accept("B no longer member", !isMember(b.id, B) && !sameBiz(A, B));
                        chk.accept("total kept after leaving (expected " + (t0 - 1500) + " = fee 500 + spends 1000, now=" + BizOps.total(ed, bd) + ")", BizOps.total(ed, bd) == t0 - 1500);   // spends leave the system
                    }
                }
                for (String l : out) say(c.getSource(), l);
                return 1; })))
            .then(Commands.literal("dump").requires(s -> s.hasPermission(2)).executes(c -> {   // dev: money in drafts and businesses (works from the console)
                MinecraftServer sv = c.getSource().getServer(); BizData bd = BizData.get(sv); long esc = 0, fee = 0;
                for (BizData.Draft d : bd.drafts.values()) { fee += d.fee; for (BizData.Draft.Part p : d.parts) esc += p.escrow; }
                long bal = 0; for (Biz b : bd.biz.values()) bal += b.balance;
                say(c.getSource(), "BIZDUMP drafts=" + bd.drafts.size() + " escrow=" + esc + " fee=" + fee + " companies=" + bd.biz.size() + " bizBalance=" + bal + " total=" + BizOps.total(EconData.get(sv), bd) + " names=" + bd.drafts.values().stream().map(d -> d.name).toList());
                return 1; }))
            .then(Commands.literal("open").executes(c -> { BizNet.openBiz(c.getSource().getPlayerOrException()); return 1; }))
            .then(Commands.literal("papers").executes(c -> { BizNet.openPapers(c.getSource().getPlayerOrException()); return 1; }))
            .then(Commands.literal("info").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                BizData bd = BizData.get(p.server); Biz b = bd.biz.get(bd.memberOf.get(p.getUUID()));
                if (b == null) say(c.getSource(), "You are not in a company."); else { say(c.getSource(), b.name + ": " + Money.fmt(b.balance) + ", " + b.members.size() + " members"); for (String l : b.log) say(c.getSource(), "  " + l); }
                return 1; }))
            .then(Commands.literal("leave").executes(c -> {   // dev/test: leave the business (same as the Settings button)
                ServerPlayer p = c.getSource().getPlayerOrException();
                long before = EconData.get(p.server).balance(p.getUUID());
                String r = BizOps.leave(EconData.get(p.server), BizData.get(p.server), p.getUUID(), Bank.day(p.server));
                say(c.getSource(), r == null ? "Left. Payout " + Money.fmt(EconData.get(p.server).balance(p.getUUID()) - before) : r); BizNet.sendBadge(p); return 1; }))
            .then(Commands.literal("deposit").then(Commands.argument("amount", LongArgumentType.longArg(1)).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                String r = BizOps.deposit(EconData.get(p.server), BizData.get(p.server), p.getUUID(), LongArgumentType.getLong(c, "amount"), Bank.day(p.server));
                say(c.getSource(), r == null ? "Deposited." : r); return 1; })))
            .then(Commands.literal("withdraw").then(Commands.argument("amount", LongArgumentType.longArg(1)).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                String r = BizOps.withdraw(EconData.get(p.server), BizData.get(p.server), p.getUUID(), LongArgumentType.getLong(c, "amount"), Bank.day(p.server));
                say(c.getSource(), r == null ? "Withdrawn." : r); return 1; })))
            .then(Commands.literal("payas").then(Commands.argument("who", StringArgumentType.word()).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                String r = BizNet.setPayAs(p, StringArgumentType.getString(c, "who").equals("business"));
                say(c.getSource(), r == null ? "OK" : r); return 1; })))
            .then(Commands.literal("invite").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException(), t = EntityArgument.getPlayer(c, "player");
                String r = BizOps.invite(BizData.get(p.server), p.getUUID(), t.getUUID(), t.getGameProfile().getName());
                if (r == null) t.sendSystemMessage(Component.literal("[Company] " + p.getGameProfile().getName() + " invited you to a company. Open the Tablet > Company bank."));
                say(c.getSource(), r == null ? "Invited." : r); return 1; })))
            .then(Commands.literal("accept").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                List<String> l = BizData.get(p.server).invites.get(p.getUUID());
                if (l == null || l.isEmpty()) { say(c.getSource(), "No invites."); return 0; }
                String r = BizOps.accept(BizData.get(p.server), p.getUUID(), l.get(0), p.getGameProfile().getName(), Bank.day(p.server));
                say(c.getSource(), r == null ? "Joined." : r); return 1; })));
    }

    /** Thousands of random moves between personal accounts and businesses on scratch data; the total must never change. */
    private static int selfTest(net.minecraft.commands.CommandSourceStack src, int moves) {
        EconData ed = new EconData(); BizData bd = new BizData();
        Random rnd = new Random(42);
        UUID[] pl = new UUID[8];
        for (int i = 0; i < pl.length; i++) { pl[i] = new UUID(7, i); ed.bal.put(pl[i], 50_000L); }
        long start = BizOps.total(ed, bd), expectSunk = 0;
        int ok = 0, refused = 0; String dbg = "";
        for (int i = 0; i < moves; i++) {
            UUID u = pl[rnd.nextInt(pl.length)], v = pl[rnd.nextInt(pl.length)];
            long amt = 1 + rnd.nextInt(3000);
            String r = null;
            int kase = rnd.nextInt(16);
            switch (kase) {
                case 0 -> {
                    int n = 1 + rnd.nextInt(3);
                    List<BizOps.PartIn> ps = new ArrayList<>(); ps.add(new BizOps.PartIn(u, "P" + u.getLeastSignificantBits(), n == 1 ? 100 : 100 / n, rnd.nextInt(2000), rnd.nextInt(3) * 500L));
                    for (int k = 1; k < n; k++) { UUID w = pl[rnd.nextInt(pl.length)]; if (w.equals(u)) continue; ps.add(new BizOps.PartIn(w, "P" + w.getLeastSignificantBits(), 0, rnd.nextInt(2000), 0)); }
                    int sum = 0; for (int k = 0; k < ps.size(); k++) { int sh = k == ps.size() - 1 ? 100 - sum : 100 / ps.size(); sum += sh; var o = ps.get(k); ps.set(k, new BizOps.PartIn(o.u(), o.name(), sh, o.start(), o.limit())); }
                    r = BizOps.draft(bd, u, "Biz" + rnd.nextInt(6) + " co", 0x2563EB, rnd.nextBoolean(), ps, i);
                }
                case 11 -> { dbg = ""; String id = bd.drafts.isEmpty() ? "" : new ArrayList<>(bd.drafts.keySet()).get(rnd.nextInt(bd.drafts.size())); { BizData.Draft dx = bd.drafts.get(id); if (dx != null) { StringBuilder sb = new StringBuilder("draft " + id + " amend=" + dx.amend + " fee=" + dx.fee + " proposer=" + dx.proposer.getLeastSignificantBits() + " u=" + u.getLeastSignificantBits() + " parts:"); for (var q : dx.parts) sb.append(" [" + q.u.getLeastSignificantBits() + " sg=" + q.signed + " nw=" + q.nw + " st=" + q.start + " esc=" + q.escrow + " bal=" + ed.balance(q.u) + " inBiz=" + bd.memberOf.get(q.u) + "]"); dbg = sb.toString(); } }
                    r = rnd.nextInt(5) == 0 ? BizOps.cancel(ed, bd, u, id, i) : BizOps.sign(ed, bd, u, id, i); if (r == null && rnd.nextInt(3) == 0) BizOps.weekly(ed, bd, i * 3L); }
                case 1, 2 -> r = BizOps.deposit(ed, bd, u, amt, i);
                case 3 -> r = BizOps.withdraw(ed, bd, u, amt, i);
                case 4 -> { r = BizOps.invite(bd, u, v, "x"); }
                case 5 -> { List<String> l = bd.invites.get(u); r = l == null || l.isEmpty() ? "none" : BizOps.accept(bd, u, l.get(0), "P" + u.getLeastSignificantBits(), i); }
                case 6 -> r = BizOps.leave(ed, bd, u, i);
                case 7 -> r = BizOps.remove(ed, bd, u, v, i);
                case 8 -> r = BizOps.setRole(bd, u, v, rnd.nextInt(3), i);
                case 9 -> r = rnd.nextInt(8) == 0 ? BizOps.close(ed, bd, u, i) : BizOps.transfer(bd, u, v, i);
                case 10 -> { Biz b = bd.biz.get(bd.memberOf.get(u)); if (b == null) r = "none"; else { String[] out = {""}; r = BizOps.spend(bd, b, u, amt, "buy", i, out) ? null : out[0]; if (r == null) { expectSunk += amt; } } }
                case 13 -> {
                    Biz b = bd.biz.get(bd.memberOf.get(u));
                    if (b == null) r = "none";
                    else {
                        List<UUID> hold = new ArrayList<>(); for (UUID m : b.members.keySet()) if (b.share.getOrDefault(m, 0) > 0) hold.add(m);
                        if (rnd.nextBoolean() && !hold.contains(v)) hold.add(v);
                        if (hold.size() > 6) hold = hold.subList(0, 6);
                        List<BizOps.PartIn> ps = new ArrayList<>(); int sum = 0;
                        for (int k = 0; k < hold.size(); k++) { int sh = k == hold.size() - 1 ? 100 - sum : 100 / hold.size(); sum += sh; UUID w = hold.get(k); ps.add(new BizOps.PartIn(w, "P" + w.getLeastSignificantBits(), sh, rnd.nextInt(1500), rnd.nextInt(3) * 500L)); }
                        r = BizOps.amend(bd, u, b.id, rnd.nextBoolean(), ps, i);
                    }
                }
                case 14 -> { BizOps.weekly(ed, bd, i / 2L); r = null; }
                case 15 -> { List<Biz> mine = bd.of(v); r = mine.isEmpty() ? "none" : BizOps.select(bd, v, mine.get(rnd.nextInt(mine.size())).id); }
                case 12 -> { Biz b = bd.biz.get(bd.memberOf.get(u)); if (b == null) r = "none"; else { BizOps.income(bd, b, u, amt, "sale", i); start += amt; } }
            }
            if (r == null) ok++; else refused++;
            // total must equal start - sunk fees - money spent on goods; check every move
            long want = start - bd.sunk - expectSunk;
            long have = BizOps.total(ed, bd);
            if (have != want) { say(src, "MONEY MISMATCH at move " + i + " (move type " + kase + ", answer " + r + "): have " + have + " want " + want + " :: " + dbg); return 0; }
            for (Biz b : bd.biz.values()) if (b.balance < 0) { say(src, "NEGATIVE company balance at move " + i); return 0; }
            for (Biz b : bd.biz.values()) for (UUID m : b.members.keySet()) if (!bd.inBiz(m, bd.memberOf.get(m)) || bd.of(m).size() > BizData.MAX_PER_PLAYER) { say(src, "INCONSISTENT MEMBERSHIP at move " + i + " (move type " + kase + ")"); return 0; }
            for (Biz b : bd.biz.values()) if (BizOps.owners(b) == 0) { say(src, "BUSINESS WITHOUT OWNER at move " + i + " (move type " + kase + ", answer " + r + ") " + b.id + " " + dbg); return 0; }
            for (long v2 : ed.bal.values()) if (v2 < 0) { say(src, "NEGATIVE personal balance at move " + i); return 0; }
            for (var en : bd.memberOf.entrySet()) { Biz b = bd.biz.get(en.getValue()); if (b == null || b.role(en.getKey()) < 0) { say(src, "BAD MEMBERSHIP at move " + i); return 0; } }
        }
        say(src, "Company money check PASSED: " + moves + " random moves (" + ok + " done, " + refused + " refused), total kept exact, " + bd.biz.size() + " companies, fees sunk " + Money.fmt(bd.sunk));
        return 1;
    }
}
