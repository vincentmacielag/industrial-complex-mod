/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.machine.Machines;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** The four company marks: checklist, fee, samples, audit. A passed mark is permanent. */
public final class Marks {
    private Marks() {}

    /** ring = how many of the last inspected parts are looked at, pct = how many of those must be A or B. */
    public record Mark(String id, String name, long fee, int level, List<String> tools, List<String> machines, int ring, int pct, int samples, int samplesA, String after) {}

    private static final List<String> CMM = List.of("quality_lab");
    private static final String FIVE = "five_axis_mill|five_axis_small|five_axis_large";
    public static final List<Mark> ALL = List.of(
            new Mark("quality", "Quality Mark", 5_000, 1, List.of("digital_caliper"), CMM, 20, 80, 3, 0, ""),
            new Mark("flight", "Flight Mark", 40_000, 3, List.of("digital_caliper", "micrometer", "dial_indicator"), List.of("quality_lab", FIVE), 50, 90, 3, 1, "quality"),
            new Mark("clinical", "Clinical Mark", 30_000, 3, List.of("digital_caliper", "micrometer"), List.of("quality_lab", "pharma_clean_room"), 40, 90, 3, 0, "quality"),
            new Mark("reactor", "Reactor Mark", 150_000, 4, List.of("digital_caliper", "micrometer", "dial_indicator"), List.of("quality_lab", "pharma_clean_room", "robot_weld_cell"), 100, 95, 4, 2, "flight"));

    static final Set<String> IMPLANTS = Set.of("indcomplex:knee_implant", "indcomplex:titanium_fixation_pin", "indcomplex:hip_implant");
    static final int AUDIT_TICKS = 1200;
    private static final String NPC_TAG = "indc_audit", STAMP = "indc_audit";

    public static Mark get(String id) { for (Mark m : ALL) if (m.id().equals(id)) return m; return null; }

    public static boolean has(MinecraftServer s, UUID u, String mark) {
        ProgressData d = ProgressData.get(s);
        for (UUID m : ProgressData.members(s, u)) if (d.player(m).getCompound("marks").contains(mark)) return true;
        return false;
    }

    static void grant(MinecraftServer s, Set<UUID> who, String mark) {
        ProgressData d = ProgressData.get(s);
        for (UUID u : who) {
            CompoundTag t = ProgressData.sub(d.player(u), "marks");
            if (!t.contains(mark)) t.putLong(mark, Bank.day(s));
        }
        d.setDirty();
    }

    /** One-time: a shop that already is a Factory or better starts with the Quality Mark. */
    static void backfill(MinecraftServer s) {
        ProgressData d = ProgressData.get(s);
        if (!d.root.getBoolean("backfill") || d.root.getBoolean("backfill_marks")) return;
        d.root.putBoolean("backfill_marks", true);
        d.setDirty();
        for (UUID u : new ArrayList<>(EconData.get(s).bal.keySet()))
            if (d.player(u).getLong("level") >= 3) grant(s, Set.of(u), "quality");
    }

    private static Set<String> machines(MinecraftServer s, Set<UUID> who) {
        Set<String> out = new HashSet<>();
        for (ShopRegistry.Rec r : ShopRegistry.get(s).recs.values()) if (r.owner != null && who.contains(r.owner)) out.add(r.snap.getString("typeId"));
        return out;
    }

    private static String niceMachine(String ids) {
        return switch (ids) { case "quality_lab" -> "a CMM Quality Lab"; case "pharma_clean_room" -> "a Pharma Clean Room"; case "robot_weld_cell" -> "a Robot Welding Cell"; default -> "a 5-axis mill"; };
    }

    /** {inspected parts looked at, percent A or B}: the best record among the members. */
    static int[] record(MinecraftServer s, Set<UUID> who, int last) {
        int[] best = {0, 0};
        for (UUID u : who) {
            int[] g = ProgressData.get(s).player(u).getIntArray("grades");
            int n = Math.min(last, g.length), ok = 0;
            for (int i = g.length - n; i < g.length; i++) if (g[i] >= 0 && g[i] <= 1) ok++;
            int pct = n == 0 ? 0 : ok * 100 / n;
            if (n > best[0] || n == best[0] && pct > best[1]) best = new int[] {n, pct};
        }
        return best;
    }

    /** What must be true before the fee can be paid. The cabinet may be null (none near): then the tool lines are open. */
    static List<Levels.Need> needs(MinecraftServer s, Set<UUID> who, Mark m, Cabinets.CabinetBE cab) {
        List<Levels.Need> out = new ArrayList<>();
        ProgressData d = ProgressData.get(s);
        if (m.level() > 1) out.add(new Levels.Need("Company level " + m.level(), d.best(who, "level") >= m.level()));
        if (!m.after().isEmpty()) out.add(new Levels.Need("The " + get(m.after()).name(), has(s, who.iterator().next(), m.after())));
        for (String tool : m.tools()) {
            if (!Lanes.on("tools")) break;
            boolean in = false;
            if (cab != null) for (int i = 0; i < cab.getContainerSize(); i++) in |= net.indcomplex.economy.Prices.idOf(cab.getItem(i).getItem()).equals("indcomplex:" + tool);
            out.add(new Levels.Need(net.indcomplex.economy.Prices.nice(tool) + " in your cabinet", in));
        }
        Set<String> mine = machines(s, who);
        for (String want : m.machines()) out.add(new Levels.Need("Own " + niceMachine(want), Arrays.stream(want.split("\\|")).anyMatch(mine::contains)));
        int[] r = record(s, who, m.ring());
        out.add(new Levels.Need("Last " + m.ring() + " inspected parts " + m.pct() + "% A or B (" + r[0] + " so far, " + r[1] + "%)", r[0] >= m.ring() && r[1] >= m.pct()));
        return out;
    }

    static String sampleText(Mark m) {
        return m.samples() + (m.id().equals("clinical") ? " implants" : " parts") + " grade B or better" + (m.samplesA() > 0 ? ", " + m.samplesA() + " of them A" : "") + ", inspected after you apply";
    }

    /** The application of this shop for a mark, or null. Stored under the player who paid. */
    static CompoundTag application(MinecraftServer s, Set<UUID> who, String mark) {
        CompoundTag all = ProgressData.sub(ProgressData.get(s).root, "audits");
        for (UUID u : who) if (all.contains(u + "|" + mark)) return all.getCompound(u + "|" + mark);
        return null;
    }

    static String apply(ServerPlayer p, String id) {
        Mark m = get(id);
        if (m == null) return "No such mark.";
        var s = p.server;
        Set<UUID> who = ProgressData.members(s, p.getUUID());
        var cab = Cabinets.near(p);
        if (cab == null) return "Stand at your Records Cabinet (right-click it) to apply.";
        if (has(s, p.getUUID(), id)) return "You already hold the " + m.name() + ".";
        if (application(s, who, id) != null) return "Already applied: put the samples in the cabinet and press Audit.";
        for (var n : needs(s, who, m, cab)) if (!n.ok()) return "Not yet: " + n.text() + ".";
        if (!Bank.charge(p, m.fee(), m.name() + " audit fee")) return "The fee is " + Money.fmt(m.fee()) + " and you can not pay it.";
        CompoundTag a = new CompoundTag();
        a.putString("key", p.getUUID() + "|" + id + "|" + Bank.now(s));
        ProgressData d = ProgressData.get(s);
        ProgressData.sub(d.root, "audits").put(p.getUUID() + "|" + id, a);
        d.setDirty();
        return "Applied. Now inspect " + sampleText(m) + ", and put them in the cabinet.";
    }

    /** Called by the CMM before the measured part leaves: stamp it for the applications it can serve. */
    static void stamp(MinecraftServer s, UUID owner, ItemStack out) {
        if (!Progress.on() || owner == null) return;
        Set<UUID> who = ProgressData.members(s, owner);
        ListTag keys = new ListTag();
        String item = net.indcomplex.economy.Prices.idOf(out.getItem());
        for (Mark m : ALL) {
            CompoundTag a = application(s, who, m.id());
            if (a == null || m.id().equals("clinical") && !IMPLANTS.contains(item)) continue;
            keys.add(StringTag.valueOf(a.getString("key")));
        }
        if (keys.isEmpty()) return;
        CompoundTag t = out.getOrDefault(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        t.put(STAMP, keys);
        out.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(t));
    }

    private static boolean stamped(ItemStack st, String key) {
        var c = st.get(DataComponents.CUSTOM_DATA);
        if (c == null) return false;
        for (var k : c.copyTag().getList(STAMP, 8)) if (k.getAsString().equals(key)) return true;
        return false;
    }

    private static void unstamp(ItemStack st) {
        var c = st.get(DataComponents.CUSTOM_DATA);
        if (c == null || !c.copyTag().contains(STAMP)) return;
        CompoundTag t = c.copyTag();
        t.remove(STAMP);
        if (t.isEmpty()) st.remove(DataComponents.CUSTOM_DATA);
        else st.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(t));
    }

    /** {sample parts that count, grade A among them}. */
    static int[] samples(Cabinets.CabinetBE cab, String key) {
        int n = 0, a = 0;
        for (int i = 0; i < cab.getContainerSize(); i++) {
            ItemStack st = cab.getItem(i);
            Integer g = st.get(Machines.GRADE.get());
            if (g == null || g > 1 || !Boolean.TRUE.equals(st.get(Machines.INSPECTED.get())) || !stamped(st, key)) continue;
            n += st.getCount();
            if (g == 0) a += st.getCount();
        }
        return new int[] {n, a};
    }

    static String startAudit(ServerPlayer p, String id) {
        Mark m = get(id);
        var s = p.server;
        var cab = Cabinets.near(p);
        if (m == null) return "No such mark.";
        if (cab == null) return "Stand at your Records Cabinet (right-click it) to start the audit.";
        CompoundTag a = application(s, ProgressData.members(s, p.getUUID()), id);
        if (a == null) return "Apply first.";
        if (a.contains("ends")) return "The auditor is already looking.";
        int[] n = samples(cab, a.getString("key"));
        if (n[0] < m.samples() || n[1] < m.samplesA()) return "The cabinet holds " + n[0] + " of " + m.samples() + " samples" + (m.samplesA() > 0 ? " (" + n[1] + " of " + m.samplesA() + " grade A)" : "") + ". Needed: " + sampleText(m) + ".";
        a.putLong("ends", Bank.now(s) + AUDIT_TICKS);
        a.putString("dim", p.level().dimension().location().toString());
        a.putLong("pos", cab.getBlockPos().asLong());
        a.putUUID("by", p.getUUID());
        BlockPos at = cab.getBlockPos().relative(cab.getBlockState().getValue(HorizontalDirectionalBlock.FACING));
        Entity npc = Hooks.spawnNpc.spawn(p.serverLevel(), at, "harrowgate_standards", "auditor");
        if (npc != null) { npc.addTag(NPC_TAG); a.putUUID("npc", npc.getUUID()); }
        ProgressData.get(s).setDirty();
        return "The auditor from Harrowgate Standards is here. Leave the cabinet as it is for about a minute.";
    }

    /** Every 40 ticks. An audit waits while its cabinet's chunk is not loaded. */
    static void pass(MinecraftServer s) {
        ProgressData d = ProgressData.get(s);
        CompoundTag all = d.root.getCompound("audits");
        for (String k : new ArrayList<>(all.getAllKeys())) {
            CompoundTag a = all.getCompound(k);
            if (!a.contains("ends") || Bank.now(s) < a.getLong("ends")) continue;
            ServerLevel level = null;
            for (ServerLevel l : s.getAllLevels()) if (l.dimension().location().toString().equals(a.getString("dim"))) level = l;
            BlockPos pos = BlockPos.of(a.getLong("pos"));
            if (level != null && !level.isLoaded(pos)) continue;
            UUID payer = UUID.fromString(k.substring(0, k.indexOf('|')));
            Mark m = get(k.substring(k.indexOf('|') + 1));
            if (level != null) for (Entity e : level.getEntities((Entity) null, new AABB(pos).inflate(8), e -> e.getTags().contains(NPC_TAG))) e.discard();
            a.remove("ends"); a.remove("npc");
            d.setDirty();
            if (m == null) continue;
            var cab = level != null && level.getBlockEntity(pos) instanceof Cabinets.CabinetBE c ? c : null;
            Set<UUID> who = ProgressData.members(s, payer);
            List<String> bad = new ArrayList<>();
            if (cab == null) bad.add("the cabinet is gone");
            else {
                for (var n : needs(s, who, m, cab)) if (!n.ok() && bad.size() < 3) bad.add(n.text());
                int[] n = samples(cab, a.getString("key"));
                if ((n[0] < m.samples() || n[1] < m.samplesA()) && bad.size() < 3) bad.add("samples missing: " + n[0] + " of " + m.samples());
            }
            UUID by = a.hasUUID("by") ? a.getUUID("by") : payer;
            if (!bad.isEmpty()) {
                a.putString("fail", String.join("; ", bad));
                Bank.tell(s, by, m.name() + " audit NOT passed: " + a.getString("fail") + ". The fee stays paid: fix it and press Audit again.", false);
                continue;
            }
            for (int i = 0; i < cab.getContainerSize(); i++) unstamp(cab.getItem(i));
            cab.setChanged();
            grant(s, who, m.id());
            all.remove(k);
            certificate(s, level, cab, m, by);
            Bank.tell(s, by, "Audit passed: your shop holds the " + m.name() + ". The certificate is in the cabinet; your samples are still yours.", true);
            Levels.refresh(s, payer, false);
        }
    }

    private static void certificate(MinecraftServer s, ServerLevel level, Cabinets.CabinetBE cab, Mark m, UUID by) {
        ItemStack st = new ItemStack(Cabinets.CERTIFICATE.get());
        st.set(DataComponents.CUSTOM_NAME, Component.literal(m.name() + " - " + EconData.get(s).names.getOrDefault(by, "A player")));
        for (int i = 0; i < cab.getContainerSize(); i++) if (cab.getItem(i).isEmpty()) { cab.setItem(i, st); return; }
        net.minecraft.world.level.block.Block.popResource(level, cab.getBlockPos().above(), st);
    }

    static void init() {
        Companies.ALL.putIfAbsent("harrowgate_standards", new Companies.Company("harrowgate_standards", "Harrowgate Standards", Companies.Kind.SERVICE,
                Companies.get("meridian_motors") == null ? "" : Companies.get("meridian_motors").skin(), "audits"));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) -> {
            if (!(e.getLevel() instanceof ServerLevel sl) || !e.loadedFromDisk() || !e.getEntity().getTags().contains(NPC_TAG)) return;
            CompoundTag all = ProgressData.get(sl.getServer()).root.getCompound("audits");
            for (String k : all.getAllKeys()) if (all.getCompound(k).hasUUID("npc") && all.getCompound(k).getUUID("npc").equals(e.getEntity().getUUID())) return;
            e.setCanceled(true);
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !e.getTarget().getTags().contains(NPC_TAG)) return;
            p.displayClientMessage(Component.literal("Auditor: I am going through your records. Give me a minute."), true);
            e.setCanceled(true);
        });
    }
}
