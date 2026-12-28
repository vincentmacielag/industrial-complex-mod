/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import net.indcomplex.chips.ChipJobs;
import net.indcomplex.chips.FabCrew;
import net.indcomplex.chips.FabRole;
import net.indcomplex.chips.FabRole.Plant;
import net.indcomplex.manage.AwayChunks;
import net.indcomplex.manage.ManageData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.orders.Triggers;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.*;

public final class Floor {
    private Floor() {}

    public static boolean on() { return FabCrew.on(); }

    record Member(UUID id, UUID owner, String name, IndustrialNpc npc) {}

    private static final net.minecraft.server.level.TicketType<ChunkPos> REACH =
            net.minecraft.server.level.TicketType.create("indcomplex_floor_reach", Comparator.comparingLong(ChunkPos::toLong), 600);

    /** Loads the chunks holding these machines (30 s) so viewing and hiring crew from the tablet works from anywhere. */
    private static void reach(net.minecraft.server.MinecraftServer s, List<ShopRegistry.Rec> at) {
        if (at.isEmpty()) return;
        ServerLevel ow = s.overworld();
        Set<Long> seen = new LinkedHashSet<>();
        for (ShopRegistry.Rec r : at) seen.add(ChunkPos.asLong(r.pos));
        for (long k : seen) {
            ChunkPos cp = new ChunkPos(k);
            ow.getChunkSource().addRegionTicket(REACH, cp, 1, cp);
            ow.getChunk(cp.x, cp.z);
        }
    }

    /** Maps a building label (or piece id) to its factory crew Plant, or null for non-factory buildings. */
    static Plant plantOfBuilding(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        String s = raw.toLowerCase(Locale.ROOT);
        if (s.contains("chip fab") || s.contains("chip factory") || s.contains("chip_fab")) return Plant.CHIP;
        if (s.contains("computer factory") || s.contains("computer plant") || s.contains("computer_factory")) return Plant.COMPUTER;
        if (s.contains("medicine") || s.contains("pharma") || s.contains("calloway") || s.contains("kestrel") || s.contains("meridian") || s.contains("halvorsen")) return Plant.PHARMA;
        if (s.contains("jet engine") || s.contains("jet factory") || s.contains("aircraft") || s.contains("aerospace") || s.contains("hangar") || s.contains("engine test") || s.contains("estate_jet") || s.contains("estate_aircraft")) return Plant.JET;
        if (s.contains("rocket factory") || s.contains("rocket_factory")) return Plant.ROCKET;
        if (s.contains("satellite")) return Plant.SATELLITE;
        if (s.contains("armor plant") || s.contains("armor_plant")) return Plant.ARMOR;
        if (s.contains("weapons") || s.contains("munitions")) return Plant.WEAPONS;
        if (s.contains("plate mill")) return Plant.MILL;
        if (s.contains("ingot mill")) return Plant.INGOT;
        return null;
    }

    /** Matches a facility's building labels to its factory crew kind (e.g. Jet Engine Plant -> JET, Calloway Works -> PHARMA). */
    private static boolean matchesBuilding(Places.Place q, Plant plant) {
        if (q.plant != null) return q.plant == plant;
        if (q.label.equals(plant.title)) return true;
        List<String> names = new ArrayList<>();
        if (!q.label.isEmpty()) names.add(q.label);
        names.addAll(q.buildings);
        for (String raw : names) {
            if (plantOfBuilding(raw) == plant) return true;
        }
        return false;
    }

    /** The machines of this kind of factory here that this player may use. */
    static List<ShopRegistry.Rec> machines(ServerPlayer p, Places.Place q, Plant plant) {
        if (!on() || q.shop != null) return List.of();
        // a factory split over several claims shows on each that holds a machine, and on the one named after the building
        if (!matchesBuilding(q, plant) && FabCrew.machines(p.server, plant, q.x0, q.z0, q.x1, q.z1).isEmpty()) return List.of();
        int[] l = land(p, q);
        return FabCrew.machines(p.server, plant, l[0], l[1], l[2], l[3]).stream().filter(r -> ShopRegistry.mayUse(p.server, p, r)).toList();
    }

    static Map<FabRole, Member> team(ServerPlayer p, Places.Place q, Plant plant) {
        Map<FabRole, Member> out = new EnumMap<>(FabRole.class);
        if (q.shop != null || !on()) return out;
        int[] l = land(p, q);
        Set<UUID> here = new HashSet<>();
        for (IndustrialNpc n : Triggers.hired(p.server)) {
            here.add(n.getUUID());
            FabRole r = FabRole.of(n.role());
            if (r == null || r.plant != plant || !FabCrew.worksAt(n, l[0], l[1], l[2], l[3])) continue;
            CompoundTag off = ShopRegistry.get(p.server).crews.get(n.getStringUUID());
            if (off != null && off.getBoolean("gone")) continue;   // let go while away, not yet left
            boolean own = p.getUUID().equals(n.owner());
            if (own) FabCrew.grow(n, l[0], l[1], l[2], l[3]);
            if (own || !out.containsKey(r)) out.put(r, new Member(n.getUUID(), n.owner(), n.npcName(), n));
        }
        for (var e : ShopRegistry.get(p.server).crews.entrySet()) {
            CompoundTag t = e.getValue();
            UUID id = UUID.fromString(e.getKey());
            FabRole r = FabRole.of(t.getString("role"));
            int[] s = t.getIntArray("site");
            if (here.contains(id) || t.getBoolean("gone") || r == null || r.plant != plant
                    || s.length != 4 || s[0] > l[2] || s[2] < l[0] || s[1] > l[3] || s[3] < l[1]) continue;
            UUID owner = t.getUUID("own");
            if (p.getUUID().equals(owner) || !out.containsKey(r)) out.put(r, new Member(id, owner, t.getString("name"), null));
        }
        return out;
    }

    /** The loaded members of a crew. */
    static Map<FabRole, IndustrialNpc> crew(ServerPlayer p, Places.Place q, Plant plant) {
        Map<FabRole, IndustrialNpc> out = new EnumMap<>(FabRole.class);
        team(p, q, plant).forEach((r, m) -> { if (m.npc() != null) out.put(r, m.npc()); });
        return out;
    }

    static Map<FabRole, IndustrialNpc> crew(ServerPlayer p, Places.Place q) { return crew(p, q, Plant.CHIP); }

    /** A crew works on orders of the player who hired them, or any partner/owner on a company facility. */
    static boolean mine(ServerPlayer p, Map<FabRole, Member> crew) {
        return crew.values().stream().anyMatch(m -> p.getUUID().equals(m.owner()));
    }

    static boolean canControl(ServerPlayer p, Places.Place q, UUID owner) {
        if (owner == null) return false;
        if (p.getUUID().equals(owner)) return true;
        return q != null && q.account.startsWith("b:")
                && net.indcomplex.manage.Crew.role(p.server, q.account, p.getUUID()) >= net.indcomplex.business.BizData.PARTNER
                && net.indcomplex.manage.Crew.role(p.server, q.account, owner) >= net.indcomplex.business.BizData.EMPLOYEE;
    }

    static boolean mine(ServerPlayer p, Places.Place q, Map<FabRole, Member> crew) {
        return crew.values().stream().anyMatch(m -> canControl(p, q, m.owner()));
    }

    private static String crewName(Plant plant) { return plant.title.charAt(0) + plant.title.substring(1).toLowerCase(Locale.ROOT) + " crew"; }

    /** Are all fab machines and the people by them in the world? Only then is it known who is hired. */
    private static boolean loaded(ServerPlayer p, List<ShopRegistry.Rec> at) {
        ServerLevel ow = p.server.overworld();
        for (ShopRegistry.Rec r : at) if (!ChunkGate.has(ow, r.pos) || !ow.areEntitiesLoaded(ChunkPos.asLong(r.pos))) return false;
        return true;
    }

    private static Row row(String key, String title, String detail, Action... a) { return new Row(Places.BUY, key, title, detail, "", List.of(a)); }

    /** A button that costs money; without the money it is grey and says why. */
    private static Action pay(ServerPlayer p, String id, String label, long total, CompoundTag args) {
        if (Hooks.balance.balance(p) >= total) return new Action(id, label, args, true);
        CompoundTag why = new CompoundTag();
        why.putString("why", "Not enough money: that needs " + Money.fmt(total) + ".");
        return new Action("client:why", label, why, false);
    }

    /** The crews of the factories that stand here, one section each. */
    static Map<String, List<Row>> sections(ServerPlayer p, Places.Place q) {
        Map<String, List<Row>> out = new LinkedHashMap<>();
        Plant[] list = q.plant != null ? new Plant[]{q.plant} : Plant.values();
        for (Plant plant : list) {
            List<Row> r = rows(p, q, plant);
            if (!r.isEmpty()) out.put(crewName(plant), r);
        }
        return out;
    }

    static List<Row> rows(ServerPlayer p, Places.Place q) {
        List<Row> out = new ArrayList<>();
        sections(p, q).values().forEach(out::addAll);
        return out;
    }

    private static List<Row> rows(ServerPlayer p, Places.Place q, Plant plant) {
        List<Row> out = new ArrayList<>();
        List<ShopRegistry.Rec> at = machines(p, q, plant);
        Map<FabRole, Member> crew = team(p, q, plant);
        String key = plant == Plant.CHIP ? "" : "_" + plant.name().toLowerCase(Locale.ROOT);
        String lower = plant.title.toLowerCase(Locale.ROOT);
        if (at.isEmpty() && crew.isEmpty()) {
            if (on() && q.shop == null && matchesBuilding(q, plant))
                out.add(row("floornone" + key, "No " + plant.word + " machines here yet",
                        "Order them on the Machines tab, then hire the " + lower + " crew right here.",
                        PlantDesk.page("MACHINES", "Open Machines")));
            return out;
        }
        if (!loaded(p, at)) reach(p.server, at);
        if (!loaded(p, at)) {
            out.add(row("floorfar" + key, "Loading crew area...", "Reopen Staff in a moment to hire or manage the " + lower + " crew."));
            return out;
        }
        List<FabRole> roles = plant.roles();
        long day = 0, missing = 0;
        for (FabRole r : roles) if (crew.containsKey(r)) day += r.wage; else missing += r.wage;
        String payer = net.indcomplex.business.Business.payerName(p);
        int open = roles.size() - crew.size();
        CompoundTag all = new CompoundTag();
        all.putString("plant", plant.name());
        all.putLong("shown", missing);
        all.putString("ask", (crew.isEmpty() ? "Hire all " + open : "Hire the other " + open) + "? " + Money.fmt(missing) + " now, then "
                + Money.fmt(missing) + " a game day. Paid from " + payer + ".");
        String hired = crew.size() + " of " + roles.size() + " hired, ";
        if (at.isEmpty()) out.add(row("floorall" + key, hired + "not paid", "No " + plant.word + " machine of yours stands here, so the crew does nothing and costs nothing. Buy machines, or let them go."));
        else out.add(row("floorall" + key, hired + Money.fmt(day) + " a game day",
                missing > 0 ? "All the others: " + Money.fmt(missing) + " now (the first day), then " + Money.fmt(missing) + " a game day. Paid from " + payer + "."
                        : mine(p, q, crew) ? plant == Plant.INGOT ? "The crew is complete. They melt what you pick on Make and sell." : "The crew is complete. They work on your open " + plant.word + " orders."
                        : "The crew is complete. They work only for the player who hired them.",
                missing == 0 ? new Action[0] : new Action[]{pay(p, "floor:all", "Hire all - " + payer, missing, all)}));
        for (FabRole r : roles) {
            Member m = crew.get(r);
            CompoundTag a = new CompoundTag();
            a.putString("role", r.id);
            if (m == null) {
                if (at.isEmpty()) continue;
                a.putLong("shown", r.wage);
                a.putString("ask", "Hire a " + r.title + "? " + Money.fmt(r.wage) + " now, then " + Money.fmt(r.wage) + " a game day. Paid from " + payer + ".");
                out.add(row("floor" + r.id, r.title, r.does + ". Without one " + r.without + ". " + Money.fmt(r.wage) + " a game day.",
                        pay(p, "floor:hire", "Hire " + Money.fmt(r.wage) + " - " + payer, r.wage, a)));
                continue;
            }
            a.putString("ask", "Let " + m.name() + " (" + r.title + ") go?");
            String d = m.name() + ": " + (m.npc() != null ? FabCrew.status(m.npc()).replaceAll("\\.+$", "") : "Away from the loaded area") + ". " + r.does + ". " + Money.fmt(r.wage) + " a game day.";
            if (canControl(p, q, m.owner())) out.add(row("floor" + r.id, r.title, d, new Action("floor:fire", "Let go", a, true)));
            else out.add(row("floor" + r.id, r.title, d + " Hired by another player: only they can let them go."));
        }
        out.add(row("flooraway" + key, "While you are away", plant == Plant.INGOT ? "The furnaces need a Manager (further down) and only work while this land is loaded: somebody near it, or a machine beside them with an open order."
                : away(p, q, at, crew)));
        return out;
    }

    private static String away(ServerPlayer p, Places.Place q, List<ShopRegistry.Rec> at, Map<FabRole, Member> crew) {
        String account = net.indcomplex.manage.Away.of(p.getUUID(), q.claim != null && q.claim.company() ? q.claim.biz : "");
        var a = ManageData.get(p.server).accounts.get(account);
        if (a == null || a.staff.stream().noneMatch(h -> h.role.equals(StaffRole.MANAGER.name())))
            return "Without a Manager (further down) the crew stands still when nobody is near.";
        if (OrderManager.get(p.server).orders(p.getUUID()).stream().noneMatch(o -> !o.state.over() && !o.paused))
            return "Your Manager keeps the crew's machines loaded while an order is open.";
        Map<BlockPos, String> all = new LinkedHashMap<>();
        for (ShopRegistry.Rec r : at) all.put(r.pos, r.snap.getString("type"));
        for (Member m : crew.values()) if (m.npc() != null) for (BlockPos b : m.npc().fab.keySet()) {
            var rec = ShopRegistry.get(p.server).recs.get(p.server.overworld().dimension().location() + "|" + b.asLong());
            if (rec != null) all.put(b, rec.snap.getString("type"));
        }
        Set<ChunkPos> held = AwayChunks.planForCheck(p.server);
        List<String> still = new ArrayList<>();
        all.forEach((b, name) -> { if (!held.contains(new ChunkPos(b))) still.add(name + " at " + b.getX() + " " + b.getZ()); });
        if (still.isEmpty()) return "Your Manager keeps all " + all.size() + " machines here loaded while an order is open.";
        return still.size() + " of " + all.size() + " machines here stand still while you are away (only so much land can be kept loaded): "
                + String.join(", ", still.subList(0, Math.min(6, still.size()))) + (still.size() > 6 ? " and " + (still.size() - 6) + " more" : "") + ".";
    }

    /** What can be ordered here: the job and how many one press orders. */
    static List<Job> products(Plant plant) {
        List<Job> out = new ArrayList<>();
        if (plant == Plant.CHIP) {
            for (ChipJobs.Family f : ChipJobs.FAMILIES) {
                Job j = Jobs.get(ChipJobs.chipId(f.id()));
                if (j != null) out.add(j);
            }
            for (String path : net.indcomplex.clients.avionics.Avionics.CHIPS) {
                Job j = Jobs.get(path);
                if (j != null) out.add(j);
            }
        }
        for (String path : plant.products)
            Jobs.producing(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", path))).ifPresent(out::add);
        return out;
    }

    static boolean makesItem(String item, Plant plant) {
        String id = Prices.path(item);
        if (plant != Plant.CHIP) return plant.products.contains(id);
        return id.equals("silicon_wafer")
                || ChipJobs.FAMILIES.stream().anyMatch(f -> id.equals(ChipJobs.chipId(f.id())))
                || net.indcomplex.economy.FabMade.CHIPS.contains(id);
    }

    static boolean plantOrder(Order o, Plant plant) {
        return !o.state.over() && makesItem(o.item, plant);
    }

    private static String line(Order o) {
        return "Order #" + o.id + ": " + o.qty + " " + Prices.nice(o.item) + (o.paused ? " (paused)" : "");
    }

    static List<Row> orders(ServerPlayer p, Places.Place q) {
        List<Row> out = new ArrayList<>();
        Plant[] list = q.plant != null ? new Plant[]{q.plant} : Plant.values();
        for (Plant plant : list) orders(p, q, plant, out);
        return out;
    }

    private static void orders(ServerPlayer p, Places.Place q, Plant plant, List<Row> out) {
        if (machines(p, q, plant).isEmpty()) return;
        Map<FabRole, Member> crew = team(p, q, plant);
        if (crew.isEmpty()) return;
        String key = plant == Plant.CHIP ? "" : "_" + plant.name().toLowerCase(Locale.ROOT);
        if (!mine(p, q, crew)) {
            out.add(row("floorother" + key, "The crew works for another player", "Only the player who hired them can order from them."));
            return;
        }
        for (Order o : OrderManager.get(p.server).openOrders()) {
            if (!plantOrder(o, plant) || !canControl(p, q, o.owner)) continue;
            CompoundTag a = new CompoundTag();
            a.putInt("order", o.id);
            a.putString("plant", plant.name());
            CompoundTag toggle = a.copy();
            a.putString("ask", "Cancel order #" + o.id + ": " + o.qty + " " + Prices.nice(o.item) + "?");
            Action pauseAct = o.paused ? new Action("floor:resume", "Resume", toggle, false) : new Action("floor:pause", "Pause", toggle, false);
            out.add(row("floororder" + o.id, line(o), o.note.isEmpty() ? "Being planned." : o.note, pauseAct, new Action("floor:cancel", "Cancel", a, true)));
        }
        for (Job j : products(plant)) {
            String id = Prices.idOf(j.output().get());
            int qty = j.outCount() * plant.batch;
            CompoundTag a = new CompoundTag();
            a.putString("item", id);
            a.putInt("qty", qty);
            a.putString("plant", plant.name());
            out.add(row("floormake" + j.id(), Prices.nice(id), "Put them on the order list. Finished goods go to your shipping crate. Accepted contracts for them are worked on the same way.",
                    new Action("floor:make", "Make " + qty, a, false)));
        }
    }

    /** The Overview: what is being made and what is missing. */
    static List<Row> overview(ServerPlayer p, Places.Place q) {
        List<Row> out = new ArrayList<>();
        Plant[] list = q.plant != null ? new Plant[]{q.plant} : Plant.values();
        for (Plant plant : list) overview(p, q, plant, out);
        return out;
    }

    private static void overview(ServerPlayer p, Places.Place q, Plant plant, List<Row> out) {
        List<ShopRegistry.Rec> at = machines(p, q, plant);
        if (at.isEmpty() || !loaded(p, at)) return;
        Action staff = new Action("client:staff", "Open Staff", new CompoundTag(), false);
        Map<FabRole, Member> crew = team(p, q, plant);
        int hired = crew.size();
        boolean making = false;
        Set<String> waits = new LinkedHashSet<>();   // why nothing is made, from the crew themselves
        for (Member m : crew.values()) {
            if (m.npc() == null || !canControl(p, q, m.owner())) continue;
            String now = FabCrew.status(m.npc());
            if (now.startsWith("Making") || now.startsWith("Finish")) making = true;
            else if (now.equals("Paused")) waits.add(FabRole.title(m.npc().role()) + " is paused");
            else if (now.startsWith("Waiting") && !now.equals("Waiting: no open " + plant.word + " order")) waits.add(now.substring(now.startsWith("Waiting: ") ? 9 : 0));
        }
        String key = plant == Plant.CHIP ? "" : "_" + plant.name().toLowerCase(Locale.ROOT);
        if (hired < plant.roles().size()) out.add(row("floorbare" + key, crewName(plant) + ": " + hired + " of " + plant.roles().size() + " hired", "", staff));
        Action goMake = PlantDesk.on() ? PlantDesk.page("MAKE", "Open Production") : staff;
        int orders = 0;
        for (Order o : OrderManager.get(p.server).openOrders()) {
            boolean ours = o.owner != null && (p.getUUID().equals(o.owner)
                    || (q.account.startsWith("b:") && net.indcomplex.manage.Crew.role(p.server, q.account, o.owner) >= net.indcomplex.business.BizData.EMPLOYEE));
            if (!ours || !plantOrder(o, plant)) continue;
            orders++;
            boolean runs = making && !o.paused;
            String state = !mine(p, q, crew) ? "" : runs ? "Making: " : "Waiting: ";
            String detail = runs || waits.isEmpty() ? PlantDesk.brief(o.note) : waits.stream().filter(w -> !w.isEmpty()).map(w -> Character.toUpperCase(w.charAt(0)) + w.substring(1)).distinct().collect(java.util.stream.Collectors.joining(". ")) + ".";
            if (PlantDesk.on()) out.add(row("floornow" + o.id, state + line(o), detail, goMake));
            else out.add(row("floornow" + o.id, state + line(o), detail));
        }
        if (orders == 0 && hired > 0 && plant != Plant.INGOT) out.add(row("floorwait" + key, "The crew has no " + plant.word + " order",
                PlantDesk.on() ? "Choose what to make on the Production tab." : "Choose what to make on the Staff tab.", goMake));
    }

    /** One fab can lie over several claims (a land grant makes one per chunk): the box of the claim and all of the same owner's that touch it. */
    static int[] land(ServerPlayer p, Places.Place q) {
        int[] box = {q.x0, q.z0, q.x1, q.z1};
        if (q.claim == null) return box;
        PropertyData pd = PropertyData.get(p.server.overworld());
        List<Claim> rest = new ArrayList<>(), found = new ArrayList<>(List.of(q.claim));
        String qb = q.claim.company() ? q.claim.biz : "";
        for (Collection<Claim> all : List.of(pd.lots.values(), pd.deeds, pd.exts))
            for (Claim c : all) {
                String cb = c.company() ? c.biz : "";
                if (c != q.claim && (qb.isEmpty() ? Objects.equals(c.owner, q.claim.owner) && cb.isEmpty() : qb.equals(cb))) rest.add(c);
            }
        for (int i = 0; i < found.size(); i++) {
            Claim a = found.get(i);
            for (var it = rest.iterator(); it.hasNext(); ) {
                Claim b = it.next();
                if (b.x0 > a.x1 + 1 || b.x1 < a.x0 - 1 || b.z0 > a.z1 + 1 || b.z1 < a.z0 - 1) continue;
                found.add(b); it.remove();
                box = new int[]{Math.min(box[0], b.x0), Math.min(box[1], b.z0), Math.max(box[2], b.x1), Math.max(box[3], b.z1)};
            }
        }
        return box;
    }

    private static String hire(ServerPlayer p, Places.Place q, FabRole role, List<ShopRegistry.Rec> at) {
        if (team(p, q, role.plant).containsKey(role)) return "This " + role.plant.title.toLowerCase(Locale.ROOT) + " already has a " + role.title + ".";
        ServerLevel ow = p.server.overworld();
        net.indcomplex.machine.MultiblockBlockEntity spot = null;   // 040 parity2: also a furnace
        boolean own = false;
        for (ShopRegistry.Rec r : at) {
            if (!(ow.getBlockEntity(r.pos) instanceof net.indcomplex.machine.MultiblockBlockEntity pm)) continue;
            boolean his = role == FabRole.ING_FURNACE || !role.porter && pm instanceof ProductionMachineBlockEntity x && FabCrew.ownMachine(role, x);
            if (spot == null || his && !own) { spot = pm; own = his; }
        }
        if (spot == null) return "No " + role.plant.word + " machine stands here.";
        if (!Hooks.charge.charge(p, role.wage, "Hire " + role.title)) return "Not enough money: the " + role.title + " needs " + Money.fmt(role.wage) + ".";
        IndustrialNpc n = net.indcomplex.world.World.NPC.get().create(ow);
        if (n == null) return "Nobody came.";
        BlockPos front = free(p.server, spot, own ? 1 : 2);
        n.moveTo(front.getX() + 0.5, front.getY(), front.getZ() + 0.5, spot.facing().toYRot(), 0);
        n.setup("machinist_union", role.id, role.skin, null, front);
        n.hireWorker(p.getUUID(), net.indcomplex.core.Days.of(ow), front);
        int[] land = land(p, q);
        FabCrew.site(n, land[0], land[1], land[2], land[3]);
        ow.addFreshEntity(n);
        if (FabCrew.station(n)) FabCrew.work(n, ow);
        FabCrew.note(n);
        return null;
    }

    /** A place to stand in front of the machine with nobody of a fab crew next to it, so every name can be read. */
    private static BlockPos free(net.minecraft.server.MinecraftServer server, net.indcomplex.machine.MultiblockBlockEntity pm, int from) {
        ServerLevel ow = server.overworld();
        List<IndustrialNpc> people = Triggers.hired(server).stream().filter(n -> FabRole.of(n.role()) != null).toList();
        int mid = pm.machineType().w / 2;
        for (int out = from; out <= from + 3; out++) for (int dx : new int[]{0, 2, -2, 4, -4}) {
            BlockPos c = Multiblock.cell(pm.getBlockPos(), pm.facing(), mid + dx, 0, -out);
            if (!ChunkGate.has(ow, c) || !ow.getBlockState(c).getCollisionShape(ow, c).isEmpty()
                    || !ow.getBlockState(c.above()).getCollisionShape(ow, c.above()).isEmpty()
                    || ow.getBlockState(c.below()).getCollisionShape(ow, c.below()).isEmpty()) continue;
            if (people.stream().noneMatch(n -> n.distanceToSqr(c.getX() + 0.5, c.getY(), c.getZ() + 0.5) < 3)) return c;
        }
        return Multiblock.cell(pm.getBlockPos(), pm.facing(), mid, 0, -1);
    }

    static Outcome press(ServerPlayer p, Places.Place q, String action, CompoundTag a) {
        if (!on()) return Outcome.no("This is switched off on this server.");
        FabRole asked = FabRole.of(a.getString("role"));
        Plant plant = asked != null ? asked.plant : Arrays.stream(Plant.values()).filter(x -> x.name().equals(a.getString("plant"))).findFirst().orElse(Plant.CHIP);
        List<ShopRegistry.Rec> at = machines(p, q, plant);
        if (at.isEmpty() && !action.equals("floor:fire")) return Outcome.no("No " + plant.word + " machine of yours stands here.");
        OrderManager om = OrderManager.get(p.server);
        if (action.equals("floor:cancel")) {
            Order o = om.order(a.getInt("order"));
            if (o == null || !canControl(p, q, o.owner) || !plantOrder(o, plant)) return Outcome.no("That order is not yours to cancel.");
            om.cancel(o.id);
            if (o.contractId >= 0) net.indcomplex.chain.ChainRun.cancelContractOrder(p.server, o.contractId);
            return Outcome.yes("Order #" + o.id + " cancelled.");
        }
        if (action.equals("floor:resume") || action.equals("floor:pause")) {
            Order o = om.order(a.getInt("order"));
            if (o == null || o.state.over() || !canControl(p, q, o.owner) || !plantOrder(o, plant)) return Outcome.no("That order is not yours.");
            boolean resume = action.equals("floor:resume");
            om.setPaused(o.id, !resume);
            if (resume) {
                om.setBuyMissing(o.id, true);
                if (o.contractId >= 0) net.indcomplex.chain.ChainRun.releaseContract(p.server, o.contractId);
                for (DeskData.Desk dk : DeskData.get(p.server).desks) dk.held.remove(o.id);
                DeskData.get(p.server).setDirty();
            }
            return Outcome.yes(resume ? "Order #" + o.id + " resumed." : "Order #" + o.id + " paused.");
        }
        if (action.equals("floor:make")) {
            int qty = a.getInt("qty");
            String item = a.getString("item");
            if (qty < 1 || qty > 640 || products(plant).stream().noneMatch(j -> Prices.idOf(j.output().get()).equals(item)))
                return Outcome.no("That cannot be ordered here.");
            DeskData.Desk desk = PlantDesk.on() ? PlantDesk.peek(p.server, q) : null;
            if (desk != null && desk.paused) return Outcome.no("This facility is paused. Start it again first.");
            Map<FabRole, Member> crew = team(p, q, plant);
            if (!crew.isEmpty() && !mine(p, q, crew)) return Outcome.no("The crew here works only for the player who hired them.");
            UUID maker = crew.values().stream().map(Member::owner).filter(u -> p.getUUID().equals(u)).findFirst()
                    .orElseGet(() -> crew.values().stream().map(Member::owner).filter(u -> canControl(p, q, u)).findFirst().orElse(p.getUUID()));
            Order o = om.create(maker, Order.MANUAL, -1, item, qty);
            PlantDesk.made(p, q, o);   // 040 parity: its parts are paid by the facility
            if (o == null) return Outcome.no("Hire the crew first: an order needs someone of your own to work on it.");
            return Outcome.yes(line(o) + " is on the list.");
        }
        if (!loaded(p, at)) reach(p.server, at);
        if (!loaded(p, at)) return Outcome.no("Still loading the " + plant.title.toLowerCase(Locale.ROOT) + ": try again in a second.");
        if (action.equals("floor:fire")) {
            Member m = asked == null ? null : team(p, q, plant).get(asked);
            if (m == null) return Outcome.no("That person does not work here any more.");
            if (!canControl(p, q, m.owner())) return Outcome.no("Only the one who hired them can let them go.");
            ShopRegistry reg = ShopRegistry.get(p.server);
            if (m.npc() != null) m.npc().fire(p);
            else {
                CompoundTag t = reg.crews.get(m.id().toString());
                if (t != null) t.putBoolean("gone", true);
                reg.setDirty();
            }
            var seen = reg.last.get(p.getUUID());
            if (seen != null) seen.remove(m.id().toString());
            return Outcome.yes(m.name() + " let go.");
        }
        if (action.equals("floor:hire")) {
            if (asked == null) return Outcome.no("No such job.");
            if (asked.wage > a.getLong("shown")) return Outcome.no("The wage changed. Look at the list again.");
            String why = hire(p, q, asked, at);
            return why == null ? Outcome.yes(asked.title + " hired.") : Outcome.no(why);
        }
        if (action.equals("floor:all")) {
            Map<FabRole, Member> crew = team(p, q, plant);
            List<FabRole> open = plant.roles().stream().filter(r -> !crew.containsKey(r)).toList();
            long total = open.stream().mapToLong(r -> r.wage).sum();
            if (open.isEmpty()) return Outcome.no("The crew is complete.");
            if (total > a.getLong("shown")) return Outcome.no("The list changed. Look at it again.");
            if (Hooks.balance.balance(p) < total) return Outcome.no("Not enough money: that needs " + Money.fmt(total) + ". Nobody was hired.");
            if (open.stream().anyMatch(r -> !Payer.within(p, r.wage))) return Outcome.no("That is over what you may spend at a time for this company. Nobody was hired.");
            for (FabRole r : open) {
                String why = hire(p, q, r, at);
                if (why != null) return Outcome.no(why);
            }
            return Outcome.yes(open.size() + " hired for " + Money.fmt(total) + ".");
        }
        return Outcome.no("That button does nothing here.");
    }
}
