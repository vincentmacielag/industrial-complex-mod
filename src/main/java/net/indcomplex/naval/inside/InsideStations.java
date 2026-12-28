/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval.inside;

import net.indcomplex.naval.CargoFreighter;
import net.indcomplex.naval.DeckPhysics;
import net.indcomplex.naval.FleetGeo;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.InsideHook;
import net.indcomplex.naval.NpcShip;
import net.indcomplex.naval.PatrolBoat;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.naval.ShipOps;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** What the things aboard do when somebody uses them: treatment, beds, food, the ship's storage, repair, rounds, and the station pages of ShipOps. The caller has checked the rights. */
public final class InsideStations {
    private final Inside in;
    InsideStations(Inside i) { in = i; }
    private ShipBase ship() { return in.ship; }
    private FleetShip fleetShip() { return in.fleetShip(); }

    static void say(Player p, String key, Object... with) { p.displayClientMessage(Component.translatable("msg.indcomplex.inside." + key, with), true); }

    /** Clean HUD label for a station prompt (handles submarine torpedo rooms and civilian ships). */
    public static String label(ShipBase s, String use) {
        if ("gunammo".equals(use) && s instanceof FleetShip fs && fs.cls().isSub()) return "Torpedoes: load";
        if (s instanceof NpcShip) {
            return switch (use) {
                case "helm" -> "Wheelhouse Helm (Bluewater Shipping)";
                case "map" -> "Navigation Chart";
                case "radar" -> "Marine Radar";
                case "radio" -> "Ship Radio";
                case "crew" -> "Cargo Manifest";
                case "engine" -> "Main Engine Panel";
                case "storage" -> "Force Cargo Hold";
                default -> Component.translatable("screen.indcomplex.inside." + use).getString();
            };
        }
        if (s instanceof CargoFreighter) {
            return switch (use) {
                case "helm" -> "Take Helm";
                case "map" -> "Navigation Chart";
                case "radar" -> "Marine Radar";
                case "engine" -> "Engine & Hold Status";
                case "storage" -> "Open Cargo Hold";
                default -> Component.translatable("screen.indcomplex.inside." + use).getString();
            };
        }
        if (s instanceof PatrolBoat) {
            return switch (use) {
                case "helm" -> "Take Helm";
                case "map" -> "Navigation Chart";
                case "radar" -> "Marine Radar";
                default -> Component.translatable("screen.indcomplex.inside." + use).getString();
            };
        }
        return Component.translatable("screen.indcomplex.inside." + use).getString();
    }

    // ---------------------------------------------------------------- the ship's storage: one chest, many doors to it
    private final class Store extends SimpleContainer {
        private final Map<UUID, int[]> ok = new HashMap<>();
        Store() { super(54); }
        @Override public boolean stillValid(Player p) {
            if (ship().isRemoved() || ship().sinking() || !near(p)) return false;
            int[] v = ok.computeIfAbsent(p.getUUID(), k -> new int[]{-100, 0});
            if (ship().tickCount - v[0] > 20 || ship().tickCount < v[0]) { v[0] = ship().tickCount; v[1] = net.indcomplex.naval.NavyRules.mayUse(ship(), p) ? 1 : 0; }   // looks through the land list: once a second
            return v[1] == 1;
        }
        private boolean near(Player p) { return aboard(p); }
    }
    final SimpleContainer store = new Store();
    boolean aboard(Player p) {
        if (p.level() != ship().level() || !p.isAlive() || ship().geo() == null) return false;
        Vec3 l = DeckPhysics.local(ship(), p.position());
        return p.getVehicle() == ship() || InsideHook.aboard(ship().geo(), new double[]{l.x, l.y, l.z});
    }

    void save(CompoundTag t) { ContainerHelper.saveAllItems(t, store.getItems(), ship().registryAccess()); }
    void load(CompoundTag t) { store.getItems().clear(); ContainerHelper.loadAllItems(t, store.getItems(), ship().registryAccess()); }

    // ---------------------------------------------------------------- treatment and beds
    private static final class Patient { Player who; boolean bed; int next; Vec3 at; }
    private final Map<UUID, Patient> patients = new HashMap<>();
    private static final class Lying { Player who; Vec3 at, from; }
    private final Map<UUID, Lying> lying = new HashMap<>();
    private int fireWait;

    /** Lying people are held at their bed. */
    boolean lies(Entity e, double[] p) {
        if (lying.isEmpty()) return false;
        Lying l = lying.get(e.getUUID());
        if (l == null) return false;
        p[0] = l.at.x; p[1] = l.at.y; p[2] = l.at.z;
        return true;
    }
    double[] stoodAt(Entity e) { Lying l = lying.get(e.getUUID()); return l == null ? null : new double[]{l.from.x, l.from.y, l.from.z}; }
    public boolean lies(Entity e) { return lying.containsKey(e.getUUID()); }

    void use(ServerPlayer p, InsidePlan.Station s) {
        ItemStack held = p.getMainHandItem();
        switch (s.use()) {
            case "helm" -> {
                if (fleetShip() != null) page(p, ShipOps.HELM);
                else if (ship() instanceof CargoFreighter || ship() instanceof PatrolBoat) p.startRiding(ship());
                else if (ship() instanceof NpcShip ns) {
                    sound(p, SoundEvents.UI_BUTTON_CLICK.value(), 1.0f);
                    p.displayClientMessage(Component.literal("Bluewater Shipping automated helm — status: " + NpcShip.PHASE_NAME[Math.max(0, Math.min(NpcShip.PHASE_NAME.length - 1, ns.phase))] + "."), true);
                }
            }
            case "map" -> {
                if (fleetShip() != null) page(p, ShipOps.HELM);
                else showNavChart(p);
            }
            case "combat", "radar" -> {
                if (fleetShip() != null) page(p, ShipOps.COMBAT);
                else showCivilianRadar(p);
            }
            case "radio" -> {
                if (fleetShip() != null) page(p, ShipOps.PATROL);
                else showCivilianRadio(p);
            }
            case "crew" -> {
                if (fleetShip() != null) page(p, ShipOps.CREW);
                else showCivilianManifest(p);
            }
            case "engine" -> {
                if (fleetShip() != null) page(p, ShipOps.SUPPLY);
                else showCivilianEngine(p);
            }
            case "cells", "gunammo" -> {
                FleetShip f = fleetShip();
                if (f == null) break;
                boolean gun = s.use().equals("gunammo");
                String got = InsideHook.load(f, store, gun ? ShipOps.BOW : ShipOps.ASM, gun ? ShipOps.CLOSE : ShipOps.LAUNCHER);
                page(p, ShipOps.SUPPLY);
                if (!got.isEmpty()) { say(p, "loaded", got); sound(p, SoundEvents.IRON_DOOR_CLOSE, 1.2f); }
            }
            case "repair" -> repair(p, held);
            case "damage" -> {
                int[] n = in.shutAll();
                int fires = fleetShip() != null ? InsideHook.fires(fleetShip()) : 0;
                say(p, n[1] > 0 ? "damage_left" : "damage", n[0], n[1], Math.round(ship().healthFrac() * 100), fires);
            }
            case "fire_gear" -> fireGear(p);
            case "storage" -> {
                if (ship() instanceof CargoFreighter cf) {
                    p.openMenu(new SimpleMenuProvider((id, inv, q) -> ChestMenu.sixRows(id, inv, cf.hold),
                            Component.translatableWithFallback("entity.indcomplex.cargo_freighter.hold", "Freighter Hold")));
                } else if (ship() instanceof NpcShip ns) {
                    ns.forceHold(p);
                } else {
                    p.openMenu(new SimpleMenuProvider((id, inv, q) -> ChestMenu.sixRows(id, inv, store), Component.translatable("screen.indcomplex.ship_storage")));
                }
            }
            case "workbench" -> p.openMenu(new SimpleMenuProvider((id, inv, q) -> new CraftingMenu(id, inv, ContainerLevelAccess.create(p.level(), p.blockPosition())) {
                @Override public boolean stillValid(Player x) { return aboard(x); }
            }, Component.translatable("container.crafting")));
            case "lathe" -> p.openMenu(new SimpleMenuProvider((id, inv, q) -> new net.minecraft.world.inventory.AnvilMenu(id, inv, ContainerLevelAccess.create(p.level(), p.blockPosition())) {
                @Override public boolean stillValid(Player x) { return aboard(x); }
            }, Component.translatable("screen.indcomplex.inside.lathe")));
            case "welder" -> weld(p, held);
            case "food" -> food(p, held);
            case "med" -> treat(p, held);
            case "bed" -> lie(p, s, true);
            case "rest" -> { lie(p, s, false); InsidePeople.berth(in, p); }
            case "hangar", "boat" -> gear(p, s);
            default -> {}
        }
    }
    private void page(ServerPlayer p, int tab) {
        FleetShip f = fleetShip();
        if (f == null) return;
        Vec3 l = DeckPhysics.local(f, p.position());
        in.stand(p, l);
        InsideHook.open(f, p, tab);
    }
    private void sound(Player p, net.minecraft.sounds.SoundEvent e, float pitch) { p.level().playSound(null, p.getX(), p.getY(), p.getZ(), e, SoundSource.PLAYERS, 0.7f, pitch); }

    private void showNavChart(ServerPlayer p) {
        ShipBase sh = ship();
        int hdg = Math.floorMod(Math.round(sh.getYRot()), 360);
        String msg = String.format(java.util.Locale.ROOT, "Chart: Pos (%d, %d) | Heading %03d°", (int) Math.round(sh.getX()), (int) Math.round(sh.getZ()), hdg);
        if (sh.level() instanceof net.minecraft.server.level.ServerLevel sl) {
            var port = net.indcomplex.naval.NavalData.get(sl).nearest(sh.blockPosition(), 4000);
            if (port != null) {
                int dist = (int) Math.round(Math.hypot(port.pos.getX() - sh.getX(), port.pos.getZ() - sh.getZ()));
                msg += " | Nearest port: " + port.name + " (" + dist + "m)";
            }
        }
        sound(p, SoundEvents.BOOK_PAGE_TURN, 1.0f);
        p.displayClientMessage(Component.literal(msg), true);
    }

    private void showCivilianRadar(ServerPlayer p) {
        ShipBase sh = ship();
        double range = sh instanceof PatrolBoat ? 400.0 : 500.0;
        var nearby = sh.level().getEntitiesOfClass(ShipBase.class, sh.getBoundingBox().inflate(range), o -> o != sh && o.isAlive());
        sound(p, SoundEvents.UI_BUTTON_CLICK.value(), 1.3f);
        if (nearby.isEmpty()) {
            p.displayClientMessage(Component.literal("Marine Radar (" + (int) range + "m): Clear waters — no vessels detected."), true);
            return;
        }
        ShipBase nearest = null;
        double best = Double.MAX_VALUE;
        for (ShipBase o : nearby) {
            double d = o.distanceToSqr(sh);
            if (d < best) { best = d; nearest = o; }
        }
        int dist = (int) Math.round(Math.sqrt(best));
        int brg = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(-(nearest.getX() - sh.getX()), nearest.getZ() - sh.getZ()))), 360);
        p.displayClientMessage(Component.literal("Marine Radar: " + nearby.size() + " vessel(s) — nearest " + nearest.getName().getString() + " at " + dist + "m, brg " + String.format(java.util.Locale.ROOT, "%03d°", brg)), true);
    }

    private void showCivilianRadio(ServerPlayer p) {
        sound(p, SoundEvents.UI_BUTTON_CLICK.value(), 1.15f);
        if (ship() instanceof NpcShip ns) {
            String phase = NpcShip.PHASE_NAME[Math.max(0, Math.min(NpcShip.PHASE_NAME.length - 1, ns.phase))];
            String cargo = ns.looted() ? "Hold emptied" : "Cargo sealed";
            p.displayClientMessage(Component.literal("VHF Ch 16 — Bluewater Shipping: " + phase + " | " + cargo + "."), true);
        } else {
            p.displayClientMessage(Component.literal("VHF Ch 16: Maritime guard channel active — all stations clear."), true);
        }
    }

    private void showCivilianManifest(ServerPlayer p) {
        sound(p, SoundEvents.BOOK_PAGE_TURN, 1.0f);
        if (ship() instanceof NpcShip ns) {
            String status = ns.looted() ? "Cargo hold already raided." : "36 container stacks aboard — cargo hold sealed on main deck.";
            p.displayClientMessage(Component.literal("Bluewater Manifest: " + status), true);
        } else if (ship() instanceof CargoFreighter cf) {
            int used = 0;
            for (int i = 0; i < cf.hold.getContainerSize(); i++) if (!cf.hold.getItem(i).isEmpty()) used++;
            p.displayClientMessage(Component.literal("Freighter Manifest: " + used + "/54 hold slots loaded (" + cf.stacks() + " deck container stacks)."), true);
        } else {
            p.displayClientMessage(Component.literal("Vessel status: Hull " + Math.round(ship().healthFrac() * 100) + "%."), true);
        }
    }

    private void showCivilianEngine(ServerPlayer p) {
        ShipBase sh = ship();
        sound(p, SoundEvents.UI_BUTTON_CLICK.value(), 0.9f);
        int hp = Math.round(sh.healthFrac() * 100);
        if (sh instanceof CargoFreighter cf) {
            int used = 0;
            for (int i = 0; i < cf.hold.getContainerSize(); i++) if (!cf.hold.getItem(i).isEmpty()) used++;
            p.displayClientMessage(Component.literal("Main Diesel: Hull " + hp + "% | Cargo Hold " + used + "/54 slots (" + cf.stacks() + " stacks)."), true);
        } else if (sh instanceof NpcShip ns) {
            String phase = NpcShip.PHASE_NAME[Math.max(0, Math.min(NpcShip.PHASE_NAME.length - 1, ns.phase))];
            p.displayClientMessage(Component.literal("Main Propulsion: " + phase + " | Hull " + hp + "% | Automated marine diesel nominal."), true);
        } else {
            p.displayClientMessage(Component.literal("Engine Status: Hull " + hp + "% | Propulsion nominal."), true);
        }
    }

    private void repair(ServerPlayer p, ItemStack held) {
        if (ship().health() >= ship().maxHealth()) { say(p, "repair_none"); return; }
        var plates = net.indcomplex.machine.Parts.get("hull_plate");
        if (plates == null) return;
        boolean hand = held.is(plates.get());
        ItemStack from = hand ? held : ItemStack.EMPTY;
        if (!hand) for (int i = 0; i < store.getContainerSize(); i++) if (store.getItem(i).is(plates.get())) { from = store.getItem(i); break; }
        if (from.isEmpty()) { say(p, "repair_plate"); return; }
        if (!hand || !p.getAbilities().instabuild) from.shrink(1);
        store.setChanged();
        ship().setHealth(ship().health() + ship().maxHealth() * 0.25f);   // as a plate held against the hull
        sound(p, SoundEvents.ANVIL_USE, 1.2f);
        say(p, "repair", Math.round(ship().healthFrac() * 100));
    }
    /** Shipboard workshop welder: repairs damaged held tool/weapon/armor, or patches the ship hull with a Hull Plate. */
    private void weld(ServerPlayer p, ItemStack held) {
        if (!held.isEmpty() && held.isDamageableItem() && held.isDamaged()) {
            held.setDamageValue(0);
            sound(p, SoundEvents.ANVIL_USE, 1.4f);
            p.displayClientMessage(Component.literal("Welded & restored " + held.getHoverName().getString() + " to full durability."), true);
            return;
        }
        repair(p, held);
    }
    private void fireGear(ServerPlayer p) {
        int n = 0;
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(6))) if (e.isOnFire()) { e.clearFire(); n++; }
        FleetShip f = fleetShip();
        int fires = f != null ? InsideHook.fires(f) : 0;
        if (f != null && fires > 0 && ship().tickCount >= fireWait) { InsideHook.lessFire(f); fireWait = ship().tickCount + 200; fires--; say(p, "fire_ship", fires); }
        else if (fires > 0) say(p, "fire_wait", (fireWait - ship().tickCount) / 20 + 1);
        else say(p, n > 0 ? "fire_out" : "fire_none");
        if (n > 0 || fires > 0) sound(p, SoundEvents.FIRE_EXTINGUISH, 1f);
    }
    private void food(ServerPlayer p, ItemStack held) {
        if (held.has(DataComponents.FOOD)) {
            int had = held.getCount();
            ItemStack rest = store.addItem(held.copy());
            held.setCount(rest.getCount());
            say(p, rest.getCount() == had ? "food_full" : "food_in", had - rest.getCount());
            return;
        }
        if (!p.canEat(false)) { say(p, "food_enough"); return; }
        for (int i = 0; i < store.getContainerSize(); i++) {
            ItemStack st = store.getItem(i);
            if (!st.has(DataComponents.FOOD)) continue;
            ItemStack one = store.removeItem(i, 1);
            Component name = one.getHoverName();
            ItemStack left = one.finishUsingItem(p.level(), p);
            if (!left.isEmpty() && !p.getInventory().add(left)) p.drop(left, false);
            sound(p, SoundEvents.PLAYER_BURP, 1f);
            say(p, "food_eaten", name);
            return;
        }
        say(p, "food_empty");
    }
    private void treat(ServerPlayer p, ItemStack held) {
        if (p.getHealth() >= p.getMaxHealth()) { say(p, "med_well"); return; }
        if (held.is(InsideInit.FIRST_AID_KIT.get())) {
            if (p.getCooldowns().isOnCooldown(held.getItem())) { say(p, "med_wait"); return; }
            p.heal(8);
            p.getCooldowns().addCooldown(held.getItem(), 400);
            held.consume(1, p);
            sound(p, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.3f);
            say(p, "med_kit");
            return;
        }
        boolean medic = fleetShip() != null && InsideHook.hasMedic(fleetShip());
        patient(p, false, medic ? 30 : 60);
        say(p, "med");
    }
    private void patient(ServerPlayer p, boolean bed, int first) { Patient a = new Patient(); a.who = p; a.bed = bed; a.next = ship().tickCount + first; a.at = DeckPhysics.local(ship(), p.position()); patients.put(p.getUUID(), a); }

    /** Lies down on the free bed nearest to the station. */
    private void lie(ServerPlayer p, InsidePlan.Station s, boolean sick) {
        InsidePlan plan = in.plan();
        InsidePlan.Room r = plan.rooms.get(s.room());
        Vec3 best = null, me = DeckPhysics.local(ship(), p.position());
        double d = 1e9;
        for (InsidePlan.Fit f : r.fits) {
            if (!f.name().startsWith("bunk") && !f.name().equals("bed") && !f.name().equals("sofa")) continue;
            float[] b = f.box();
            boolean along = b[5] - b[2] >= b[3] - b[0];
            float y = f.name().startsWith("bunk") ? b[1] + 0.5f : f.name().equals("sofa") ? b[1] + 0.45f : b[4];
            Vec3 at = along ? new Vec3((b[0] + b[3]) / 2, y, b[2] + 0.1) : new Vec3(b[0] + 0.1, y, (b[2] + b[5]) / 2);
            double q = Math.hypot((b[0] + b[3]) / 2 - me.x, (b[2] + b[5]) / 2 - me.z) + Math.hypot((b[0] + b[3]) / 2 - s.x(), (b[2] + b[5]) / 2 - s.z());
            if (q < d && lying.values().stream().noneMatch(l -> l.at.distanceToSqr(at) < 0.5)) { d = q; best = at; }
        }
        if (best == null) { say(p, "bed_taken"); return; }
        patients.remove(p.getUUID());
        hold(p, best, me);
        PacketDistributor.sendToPlayer(p, new InsideNet.Lie(ship().getId(), (float) best.x, (float) best.y, (float) best.z, true));
        if (sick) patient(p, true, 40);
        say(p, sick ? "bed" : "rest");
    }
    /** Both sides: down on the bed. */
    void hold(Player p, Vec3 at, Vec3 from) {
        Lying l = new Lying(); l.who = p; l.at = at; l.from = from;
        lying.put(p.getUUID(), l);
        p.setForcedPose(Pose.SLEEPING);
        Vec3 w = DeckPhysics.world(ship(), at.x, at.y, at.z);
        p.setPos(w.x, w.y, w.z);
    }
    void rise(Player p) {
        Lying l = lying.remove(p.getUUID());
        patients.remove(p.getUUID());
        if (l == null) return;
        p.setForcedPose(null);
        if (ship().isRemoved()) return;
        Vec3 w = DeckPhysics.world(ship(), l.from.x, l.from.y + 0.02, l.from.z);
        if (p instanceof ServerPlayer sp) {
            if (p.isAlive() && p.level() == ship().level()) sp.teleportTo(sp.serverLevel(), w.x, w.y, w.z, p.getYRot(), p.getXRot());
            p.setPos(w.x, w.y, w.z);
            PacketDistributor.sendToPlayer(sp, new InsideNet.Lie(ship().getId(), 0, 0, 0, false));
        } else p.setPos(w.x, w.y, w.z);
    }
    void riseAll() { for (UUID u : lying.keySet().toArray(UUID[]::new)) rise(lying.get(u).who); lying.clear(); patients.clear(); }

    private void gear(ServerPlayer p, InsidePlan.Station s) {
        FleetShip f = fleetShip();
        if (f == null) return;
        InsidePlan plan = in.plan();
        int i = -1;
        for (InsidePlan.Door d : plan.doors) if (d.type().equals("big") && d.a() == s.room()) i = in.roller(d);
        if (i < 0) for (int k = 0; k < f.fleet().doors.size(); k++) { FleetGeo.Door d = f.fleet().doors.get(k); if (d.name().startsWith("crane") || d.name().startsWith("boat")) i = k; }
        if (i < 0) return;
        InsideHook.stepDoor(f, i);
        boolean open = f.door(i) > 0;
        sound(p, SoundEvents.PISTON_EXTEND, 0.6f);
        say(p, s.use().equals("hangar") ? open ? "hangar_open" : "hangar_shut" : open ? "boat_out" : "boat_in");
    }

    void tick() {
        int t = ship().tickCount;
        boolean medic = fleetShip() != null && InsideHook.hasMedic(fleetShip());
        for (Iterator<Map.Entry<UUID, Patient>> it = patients.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Patient a = e.getValue();
            if (t < a.next) continue;
            Player p = a.who;
            if (p.isRemoved() || !p.isAlive() || !aboard(p)) { it.remove(); continue; }
            Vec3 l = DeckPhysics.local(ship(), p.position());
            if (!a.bed && l.distanceTo(a.at) > 2) { it.remove(); say(p, "med_left"); continue; }
            p.heal(medic ? 2f : 1f);
            ((net.minecraft.server.level.ServerLevel) ship().level()).sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX(), p.getY() + 1, p.getZ(), 3, 0.3, 0.4, 0.3, 0);
            a.next = t + (a.bed ? (medic ? 25 : 40) : (medic ? 30 : 60));
            if (p.getHealth() >= p.getMaxHealth()) { it.remove(); say(p, "med_done"); }
        }
        // Ship's Corpsman / Medic automatically attends injured friendly players aboard (faster in Medbay!)
        if (medic && t % 40 == 0 && ship().level() instanceof net.minecraft.server.level.ServerLevel sl) {
            for (ServerPlayer p : sl.players()) medicHeal(p, t);
        }
        if (!lying.isEmpty()) for (UUID u : lying.keySet().toArray(UUID[]::new)) {
            Player p = lying.get(u).who;
            if (p.isRemoved()) { lying.remove(u); patients.remove(u); }
            else if (!p.isAlive() || p.isShiftKeyDown() || p.isPassenger()) rise(p);
        }
    }

    /** Ship's Corpsman / Medic auto-heal pass for one friendly player aboard. Returns true if healed. */
    boolean medicHeal(ServerPlayer p, int t) {
        if (fleetShip() == null || !InsideHook.hasMedic(fleetShip()) || !p.isAlive() || p.getHealth() >= p.getMaxHealth()) return false;
        if (p.distanceToSqr(ship()) > 160 * 160 || !aboard(p) || !net.indcomplex.naval.NavyRules.mayUse(ship(), p)) return false;
        InsidePlan plan = in.plan();
        int room = in.roomOf(p);
        boolean inMed = plan != null && room >= 0 && "med".equals(plan.rooms.get(room).kind);
        if (!inMed && t % 80 != 0) return false;
        p.heal(inMed ? 2.0f : 1.0f);
        if (ship().level() instanceof net.minecraft.server.level.ServerLevel sl) {
            sl.sendParticles(inMed ? ParticleTypes.HEART : ParticleTypes.HAPPY_VILLAGER, p.getX(), p.getY() + 1.2, p.getZ(), inMed ? 3 : 2, 0.3, 0.4, 0.3, 0);
        }
        return true;
    }
}
