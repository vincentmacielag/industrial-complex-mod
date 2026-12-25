/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.underworld;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.indcomplex.security.SecurityGuard;
import net.indcomplex.townlife.NetworkData;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.*;

public final class Underworld {
    private Underworld() {}
    public static final DeferredBlock<StashCrateBlock> CRATE = Reg.BLOCKS.register("stash_crate",
            () -> new StashCrateBlock(Properties.of().strength(-1f, 3600000f).sound(SoundType.NETHERITE_BLOCK).noOcclusion().noLootTable()));

    // ------------------------------------------------------------------ net
    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("uw_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::tag, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(String action, String arg) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("uw_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Act::action, ByteBufCodecs.STRING_UTF8, Act::arg, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    private static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.underworld.UwClient.state(p.tag())));
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> sync(sp, true)); });
    }

    public static void init(IEventBus modBus) {
        Hot.init();
        Reg.item("stash_crate", p -> new BlockItem(CRATE.get(), p), Tab.ECONOMY);
        modBus.addListener(Underworld::register);
        Sites.init();
        NeoForge.EVENT_BUS.addListener(Underworld::tick);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) sync(p, false); });
        NeoForge.EVENT_BUS.addListener(UwCommands::register);
        Hooks.rumorSources.add(Underworld::rumors);
        net.indcomplex.core.Checks.add("crimeguards", CrimeGuardsCheck::run);
    }

    // ------------------------------------------------------------------ standing / heat
    /** Effective standing: what the player earned with the faction, plus (Black Ledger only) half of their old Ledger rep. */
    public static int standing(MinecraftServer s, UUID u, String f) {
        int v = UwData.get(s).stored(u, f);
        if (f.equals("black_ledger")) { try { v += NetworkData.get(s).rep(u) / 2; } catch (Exception ignored) { } }
        return Fac.clamp(v);
    }
    public static int standing(ServerPlayer p, String f) { return standing(p.getServer(), p.getUUID(), f); }
    public static void addStanding(ServerPlayer p, String f, int d, String why) {
        if (d == 0 || Fac.get(f) == null) return;
        UwData data = UwData.get(p.getServer());
        int before = standing(p, f);
        data.setStored(p.getUUID(), f, data.stored(p.getUUID(), f) + d);
        int after = standing(p, f);
        Fac fac = Fac.get(f);
        String tb = Fac.tier(before), ta = Fac.tier(after);
        p.sendSystemMessage(Component.literal(fac.name() + " standing " + (d > 0 ? "+" : "") + d + " (" + why + "): " + after + " " + ta + (tb.equals(ta) ? "" : "  <- was " + tb)).withStyle(d > 0 ? ChatFormatting.GREEN : ChatFormatting.RED));
        sync(p, false);
    }
    public static void addHeat(ServerPlayer p, String f, int d) { UwData data = UwData.get(p.getServer()); data.setHeat(p.getUUID(), f, data.heat(p.getUUID(), f) + d); }
    public static int heat(ServerPlayer p, String f) { return UwData.get(p.getServer()).heat(p.getUUID(), f); }

    // ------------------------------------------------------------------ guards
    static String tag(UwData.Site s) { return "uw_site_" + s.id; }
    static List<SecurityGuard> guards(ServerLevel lv, UwData.Site s) {
        BlockPos c = s.pos(); int r = s.radius + 16;
        return lv.getEntitiesOfClass(SecurityGuard.class, new AABB(c).inflate(r, 14, r), g -> g.getTags().contains(tag(s)));
    }
    static void provokeSite(ServerLevel lv, UwData.Site s, ServerPlayer p) { for (SecurityGuard g : guards(lv, s)) { if (g.isAlive()) g.provoke(p); } }
    static void spawnGuards(ServerLevel lv, UwData.Site s, List<BlockPos> posts) {
        List<SecurityGuard> have = guards(lv, s);
        int missing = s.guards - have.size();
        for (int i = 0; i < missing && i < posts.size(); i++) {
            try {
                var e = net.indcomplex.security.LooseGuards.spawn(lv, posts.get(i), "stash");
                if (e != null) e.addTag(tag(s));
            } catch (Exception ex) { IndComplex.LOG.warn("underworld: guard spawn failed", ex); }
        }
    }

    // ------------------------------------------------------------------ discovery + sync
    public static void discover(ServerPlayer p, UwData.Site s) {
        UwData d = UwData.get(p.getServer());
        if (!d.known(p.getUUID()).add(s.id)) return;
        d.setDirty();
        Fac f = Fac.get(s.faction);
        BlockPos c = s.pos();
        p.sendSystemMessage(Component.literal("You found a " + (f == null ? "" : f.name()) + " site at " + c.getX() + " " + c.getZ() + ". It is now on your map.").withStyle(ChatFormatting.GOLD));
        p.level().playSound(null, p.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.5f, 1.2f);
        sync(p, false);
    }
    /** Right-click on a stash / fence / door of a site counts as finding it. */
    public static void touch(ServerLevel lv, BlockPos pos, ServerPlayer p) {
        UwData.Site s = UwData.get(lv.getServer()).siteNear(pos, 40);
        if (s != null) discover(p, s);
    }

    /** Pins this player may see on the maps. */
    public record Pin(int id, String faction, String name, int x, int y, int z, int color, String glyph, String kind) {}
    public static List<Pin> pins(MinecraftServer srv, UUID u) {
        UwData d = UwData.get(srv); List<Pin> out = new ArrayList<>();
        for (int id : d.known(u)) {
            UwData.Site s = d.site(id); if (s == null) continue; Fac f = Fac.get(s.faction); if (f == null) continue;
            BlockPos c = s.pos();
            out.add(new Pin(id, f.id(), s.name, c.getX(), c.getY(), c.getZ(), f.color(), f.glyph(), s.kind));
        }
        return out;
    }

    public static void sync(ServerPlayer p, boolean open) {
        MinecraftServer srv = p.getServer(); UwData d = UwData.get(srv); UUID u = p.getUUID();
        long gt = srv.overworld().getGameTime();
        CompoundTag t = new CompoundTag(); t.putBoolean("open", open);
        ListTag fl = new ListTag();
        for (Fac f : Fac.ALL.values()) {
            CompoundTag c = new CompoundTag(); int st = standing(srv, u, f.id());
            c.putString("id", f.id()); c.putString("name", f.name()); c.putInt("color", f.color()); c.putString("glyph", f.glyph()); c.putString("blurb", f.blurb());
            c.putInt("st", st); c.putString("tier", Fac.tier(st)); c.putInt("heat", d.heat(u, f.id()));
            ListTag home = new ListTag(); for (String h : f.home()) { var n = net.indcomplex.factions.Nation.get(h); home.add(StringTag.valueOf(n == null ? h : n.name())); } c.put("home", home);
            ListTag riv = new ListTag(); for (String r : f.rivals()) { Fac rf = Fac.get(r); riv.add(StringTag.valueOf(rf == null ? r : rf.name())); } c.put("rivals", riv);
            List<String> wl = new ArrayList<>(f.wants().keySet()); wl.sort((a, b) -> Double.compare(f.want(b), f.want(a)));
            ListTag wn = new ListTag(); for (String k : wl) wn.add(StringTag.valueOf(Hot.LABEL.getOrDefault(k, k) + "  x" + String.format("%.2f", f.want(k)))); c.put("wants", wn);
            fl.add(c);
        }
        t.put("f", fl);
        ListTag sl = new ListTag();
        for (int id : d.known(u)) {
            UwData.Site s = d.site(id); if (s == null) continue; Fac f = Fac.get(s.faction); if (f == null) continue;
            CompoundTag c = new CompoundTag(); BlockPos q = s.pos();
            c.putInt("id", id); c.putString("f", f.id()); c.putString("n", s.name); c.putString("k", s.kind); c.putInt("tier", s.tier);
            c.putInt("x", q.getX()); c.putInt("y", q.getY()); c.putInt("z", q.getZ()); c.putInt("color", f.color()); c.putString("glyph", f.glyph());
            int looted = 0; for (UwData.Crate k : s.crates) if (k.looted) looted++;
            c.putString("status", s.crates.isEmpty() ? "no stash" : looted == 0 ? "full" : looted >= s.crates.size() ? (s.nextRestock > gt ? "emptied, restock in " + Math.max(1, (s.nextRestock - gt) / 1200) + " min" : "restocking") : "partly looted");
            sl.add(c);
        }
        t.put("s", sl);
        CompoundTag job = d.job(u);
        if (job != null) t.putString("job", jobText(srv, job, gt));
        PacketDistributor.sendToPlayer(p, new State(t));
    }
    static String jobText(MinecraftServer srv, CompoundTag job, long gt) {
        Fac f = Fac.get(job.getString("f")), tg = Fac.get(job.getString("t"));
        long left = (net.indcomplex.manage.AwayClock.due(srv, job) - gt) / 1200;
        return "Job for " + (f == null ? "?" : f.name()) + ": rob a " + (tg == null ? "?" : tg.name()) + " stash. $" + String.format("%,d", job.getLong("pay")) + ", " + Math.max(0, left) + " min left.";
    }

    // ------------------------------------------------------------------ robbery
    /** Right-click with bolt cutters / thermal drill. */
    public static void crack(ServerLevel lv, BlockPos pos, ServerPlayer p) {
        UwData d = UwData.get(lv.getServer());
        UwData.Site s = d.siteOfCrate(pos);
        if (s == null) { p.displayClientMessage(Component.literal("Empty. This crate belongs to no one.").withStyle(ChatFormatting.GRAY), true); return; }
        UwData.Crate cr = d.crateAt(s, pos); Fac f = Fac.get(s.faction);
        discover(p, s);
        long gt = lv.getGameTime();
        if (cr.looted) {
            long left = Math.max(1, (s.nextRestock - gt) / 1200);
            p.displayClientMessage(Component.literal("Already emptied. They restock in about " + left + " min.").withStyle(ChatFormatting.GRAY), true); return;
        }
        BlockState st = lv.getBlockState(pos);
        if (st.getBlock() instanceof StashCrateBlock) lv.setBlock(pos, st.setValue(StashCrateBlock.OPEN, true), 3);
        cr.looted = true;
        if (s.nextRestock <= gt) s.nextRestock = gt + 36000 + lv.random.nextInt(36000);
        d.setDirty();
        Random rnd = new Random(lv.random.nextLong());
        lv.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.2f, 0.6f);
        long haul;
        if (cr.cash) {
            long cash = Math.round(s.cashPot / (double) s.cashCrates() * (0.85 + rnd.nextDouble() * 0.3));
            Hooks.deposit.deposit(p, cash, "Stash safe: " + (f == null ? "" : f.name())); haul = cash;
            lv.playSound(null, pos, ModSounds.CASH_REGISTER.get(), SoundSource.BLOCKS, 1f, 1f);
            p.displayClientMessage(Component.literal("Safe cracked: $" + String.format("%,d", cash) + " clean cash.").withStyle(ChatFormatting.GREEN), true);
        } else {
            long val = Math.round(s.goodsPot / (double) s.goodsCrates() * (0.85 + rnd.nextDouble() * 0.3));
            List<ItemStack> loot = "drug_lab".equals(s.kind) ? net.indcomplex.pharma.PharmaLabs.loot(f, val, rnd) : Hot.roll(f == null ? Fac.get("black_ledger") : f, val, rnd);   // pharma hook
            long worth = 0; for (ItemStack it : loot) { worth += Hot.unit(it) * it.getCount(); Block.popResource(lv, pos.above(), it); }
            haul = worth;
            p.displayClientMessage(Component.literal("Stash cracked: " + loot.size() + " stacks of hot goods (about $" + String.format("%,d", worth) + "). Take them to a fence that is not " + (f == null ? "theirs" : f.name()) + ".").withStyle(ChatFormatting.GOLD), true);
        }
        // consequences
        if (f != null) {
            addStanding(p, f.id(), -10, "robbed their stash");
            for (String r : f.rivals()) if (Fac.get(r) != null) addStanding(p, r, 3, "you hit their rival");
            addHeat(p, f.id(), 25);
        }
        provokeSite(lv, s, p);
        try { if (haul > 20000) Hooks.postNews.post(lv, "crime", Component.literal((f == null ? "A crime family" : f.name()) + " stash robbed: about $" + String.format("%,d", haul) + " gone"), s.pos()); } catch (Exception ignored) { }
        // job
        CompoundTag job = d.job(p.getUUID());
        if (job != null && f != null && job.getString("t").equals(f.id()) && net.indcomplex.manage.AwayClock.due(p.server, job) > gt) {
            Hooks.deposit.deposit(p, job.getLong("pay"), "Underworld job");
            addStanding(p, job.getString("f"), 15, "job done");
            p.sendSystemMessage(Component.literal("Job done: $" + String.format("%,d", job.getLong("pay")) + " from " + Fac.get(job.getString("f")).name() + ".").withStyle(ChatFormatting.GREEN));
            d.jobs.remove(p.getUUID()); d.setDirty();
        }
        sync(p, false);
    }

    static void restock(ServerLevel lv, UwData.Site s) {
        for (UwData.Crate c : s.crates) {
            c.looted = false;
            BlockPos q = BlockPos.of(c.pos);
            if (ChunkGate.has(lv, q)) { BlockState st = lv.getBlockState(q); if (st.getBlock() instanceof StashCrateBlock) lv.setBlock(q, st.setValue(StashCrateBlock.OPEN, false), 3); }
        }
        s.nextRestock = 0;
        UwData.get(lv.getServer()).setDirty();
    }
    /** Make the block show closed again when a looted crate's chunk comes back and the data says restocked. */
    static void fixBlocks(ServerLevel lv, UwData.Site s) {
        for (UwData.Crate c : s.crates) {
            BlockPos q = BlockPos.of(c.pos);
            if (!ChunkGate.has(lv, q)) continue;
            BlockState st = lv.getBlockState(q);
            if (st.getBlock() instanceof StashCrateBlock && st.getValue(StashCrateBlock.OPEN) != c.looted) lv.setBlock(q, st.setValue(StashCrateBlock.OPEN, c.looted), 3);
        }
    }

    // ------------------------------------------------------------------ tick
    private static long SCAN_NS, SCAN_N, SCAN_MAX;
    private static final Map<UUID, Long> WARNED = new HashMap<>();
    private static final Map<Integer, Long> GUARD_COOL = new HashMap<>();

    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer srv = e.getServer(); int t = srv.getTickCount();
        ServerLevel lv = srv.overworld();
        if (t % 20 == 5) {
            UwData d = UwData.get(srv);
            if (!d.sites.isEmpty()) for (ServerPlayer p : lv.players()) {
                if (p.isSpectator()) continue;
                BlockPos pp = p.blockPosition();
                for (UwData.Site s : d.sites) {
                    BlockPos c = s.pos(); double dx = c.getX() - pp.getX(), dz = c.getZ() - pp.getZ(); double dd = dx * dx + dz * dz;
                    if (dd > 80 * 80 || Math.abs(c.getY() - pp.getY()) > 24) continue;
                    if (dd <= (double) (s.radius + 18) * (s.radius + 18) && !d.known(p.getUUID()).contains(s.id)) discover(p, s);   // seen from outside the yard counts
                    if (dd <= (double) (s.radius + 26) * (s.radius + 26)) {
                        int st = standing(srv, p.getUUID(), s.faction);
                        if (st <= Fac.HOSTILE || d.heat(p.getUUID(), s.faction) >= 60) {
                            provokeSite(lv, s, p);
                            Long w = WARNED.get(p.getUUID());
                            if (w == null || lv.getGameTime() - w > 600) { WARNED.put(p.getUUID(), lv.getGameTime()); Fac f = Fac.get(s.faction); p.displayClientMessage(Component.literal((f == null ? "They" : f.name()) + " know your face. Guards are coming for you.").withStyle(ChatFormatting.RED), true); }
                        }
                    }
                }
            }
        }
        if (t % 200 == 41) {
            long t0 = System.nanoTime(); try { upkeep(srv, lv); Sites.scan(srv, lv); SCAN_NS += System.nanoTime() - t0; SCAN_N++; SCAN_MAX = Math.max(SCAN_MAX, System.nanoTime() - t0); if (SCAN_N % 10 == 0) IndComplex.LOG.info("underworld: tick cost over {} scans: avg {} us, max {} us", SCAN_N, SCAN_NS / SCAN_N / 1000, SCAN_MAX / 1000); } catch (Exception ex) { IndComplex.LOG.warn("underworld: scan failed", ex); }
        }
        if (t % 1200 == 600) {
            UwData d = UwData.get(srv); boolean ch = false;
            for (var m : d.heat.values()) for (var en : m.entrySet()) if (en.getValue() > 0) { en.setValue(Math.max(0, en.getValue() - 2)); ch = true; }
            if (ch) d.setDirty();
        }
    }

    private static void upkeep(MinecraftServer srv, ServerLevel lv) {
        UwData d = UwData.get(srv); long gt = lv.getGameTime();
        for (UwData.Site s : d.sites) {
            BlockPos c = s.pos();
            if (!ChunkGate.hasChunk(lv, c.getX() >> 4, c.getZ() >> 4)) continue;
            boolean near = false; double nd = 1e18;
            for (ServerPlayer p : lv.players()) { double dd = p.distanceToSqr(c.getX(), c.getY(), c.getZ()); nd = Math.min(nd, dd); }
            if (nd > 140 * 140) continue;
            if (s.nextRestock > 0 && gt >= s.nextRestock) restock(lv, s);
            fixBlocks(lv, s);
            if (s.guards > 0 && nd > 22 * 22 && gt >= GUARD_COOL.getOrDefault(s.id, 0L)) {
                if (guards(lv, s).size() < s.guards) { GUARD_COOL.put(s.id, gt + 6000); Sites.topUpGuards(lv, s); }
            }
        }
    }

    // ------------------------------------------------------------------ rumors (townlife NPCs pass these on)
    private static List<Hooks.Rumor> rumors(ServerLevel lv, BlockPos near, ServerPlayer pl) {
        UwData d = UwData.get(lv.getServer()); List<Hooks.Rumor> out = new ArrayList<>();
        UwData.Site best = null; double bd = 1e18;
        for (UwData.Site s : d.sites) { if (d.known(pl.getUUID()).contains(s.id)) continue; double dd = s.pos().distSqr(near); if (dd < bd && dd < 900.0 * 900.0) { bd = dd; best = s; } }
        if (best != null) {
            Fac f = Fac.get(best.faction); BlockPos c = best.pos();
            BlockPos rough = new BlockPos(Math.round(c.getX() / 64f) * 64, c.getY(), Math.round(c.getZ() / 64f) * 64);
            String kind = best.city ? "a back-street stash house" : "a warehouse out in the open country";
            out.add(new Hooks.Rumor("They say " + (f == null ? "a crew" : f.name()) + " keeps hot goods in " + kind + " somewhere around " + rough.getX() + ", " + rough.getZ() + ". Guards, a locked crate and a fence inside.", rough, 0));
        }
        if (Fac.ALL.size() > 0 && lv.random.nextInt(3) == 0) {
            List<Fac> fl = new ArrayList<>(Fac.ALL.values()); Fac f = fl.get(lv.random.nextInt(fl.size()));
            Fac r = Fac.get(f.rivals()[0]);
            out.add(new Hooks.Rumor("If you hold goods you took from " + (r == null ? "someone" : r.name()) + ", " + f.name() + " pays extra for them. Never offer them their own goods back.", null, 0));
        }
        return out;
    }
}
