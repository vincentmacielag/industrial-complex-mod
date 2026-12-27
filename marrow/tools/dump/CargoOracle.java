package iccargooracle;

import java.io.PrintWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.indcomplex.business.BizData;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.CargoEngine;
import net.indcomplex.cargo.DeskSnapshot;
import net.indcomplex.cargo.Env;
import net.indcomplex.cargo.LivingRoutes;
import net.indcomplex.cargo.Place;
import net.indcomplex.cargo.Places;
import net.indcomplex.cargo.Result;
import net.indcomplex.cargo.SeaLanes;
import net.indcomplex.cargo.VehicleType;
import net.indcomplex.cargo.port.PortData;
import net.indcomplex.economy.Money;
import net.indcomplex.map.NationMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** The original's shipping company: its places, and long random histories of two accounts, order by order. Never shipped. */
@Mod("iccargooracle")
public class CargoOracle {
   static final Path OUT = Path.of("oracle"), TABLES = Path.of("ships");
   static MinecraftServer server;
   interface Part { void run() throws Exception; }

   public CargoOracle() { NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, CargoOracle::started); }

   static void started(ServerStartedEvent e) {
      server = e.getServer();
      part("places", CargoOracle::places);
      part("sites", CargoOracle::sites);
      part("land", CargoOracle::land);
      part("ways", CargoOracle::ways);
      part("trace", CargoOracle::trace);
   }

   static void part(String name, Part p) {
      try { p.run(); System.out.println("iccargooracle " + name + " ok"); }
      catch (Throwable t) { t.printStackTrace(); System.out.println("iccargooracle " + name + " FAILED " + t); }
   }

   static void table(Path dir, String name, String head, List<Object[]> rows) throws Exception {
      Files.createDirectories(dir);
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(dir.resolve(name)))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < r.length; i++) b.append(i == 0 ? "" : "\t").append(r[i]);
            w.print(b + "\n");
         }
      }
   }

   static void places() throws Exception {
      Method hub = Places.class.getDeclaredMethod("landingHub", String.class);
      hub.setAccessible(true);
      List<Object[]> rows = new ArrayList<>();
      for (Place p : Places.all().values()) {
         Object h = hub.invoke(null, p.id());
         rows.add(new Object[] {p.id(), p.type(), p.name(), p.nation(), p.x(), p.z(), p.landmass(), p.issuer(), h == null ? "" : h});
      }
      table(TABLES, "places.tsv", "id kind name nation x z land issuer hub", rows);
   }

   static void sites() throws Exception {
      Class<?> isles = Class.forName("net.indcomplex.living.road.Islands");
      Method near = isles.getMethod("near", int.class, int.class);
      List<Object[]> rows = new ArrayList<>();
      for (NationMap.Site s : NationMap.get().sites)
         rows.add(new Object[] {s.id(), s.name(), s.nation() == null ? "" : s.nation(), s.x(), s.z(), NationMap.get().roadGroup(s.landmass()), near.invoke(null, s.x(), s.z())});
      table(TABLES, "road_groups.tsv", "id name nation x z land isle", rows);
   }

   static void land() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(3);
      List<Place> all = new ArrayList<>(Places.all().values());
      for (int i = 0; i < 1500; i++) {
         Place p = all.get(r.nextInt(all.size()));
         int wide = i % 3 == 0 ? 200 : 2500, x = p.x() + r.nextInt(2 * wide) - wide, z = p.z() + r.nextInt(2 * wide) - wide;
         rows.add(new Object[] {i, x, z, Places.bay(new BlockPos(x, 64, z)).landmass()});
      }
      table(OUT, "sea_bay_land.tsv", "id x z land", rows);
   }

   static void ways() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(4);
      List<Place> all = new ArrayList<>(Places.all().values()), ports = new ArrayList<>(Places.of(Place.Type.PORT));
      for (int i = 0; i < 1500; i++) {
         List<Place> l = i % 4 == 0 ? all : ports;
         String a = l.get(r.nextInt(l.size())).id(), b = l.get(r.nextInt(l.size())).id();
         double f = r.nextDouble();
         double[] at = SeaLanes.point(SeaLanes.path(a, b), f);
         rows.add(new Object[] {i, a, b, SeaLanes.length(a, b), f, at[0], at[1]});
      }
      table(OUT, "sea_ways.tsv", "id from to long part x z", rows);
   }

   // ---- histories

   static final UUID BOSS = new UUID(11, 1), MATE = new UUID(11, 2), HAND = new UUID(11, 3);
   static final UUID[] PEOPLE = {BOSS, MATE, HAND};

   static class Fake extends Env {
      final BizData.Biz firm = new BizData.Biz();
      final Map<UUID, Long> wallet = new LinkedHashMap<>();
      final Set<UUID> online = new HashSet<>();
      final Set<String> away = new HashSet<>();
      final List<String> told = new ArrayList<>();
      long clock = 1000;
      boolean closed;
      Fake(CargoData d) {
         super(CargoOracle.server, d);
         firm.id = "b1";
         firm.name = "Firm";
         firm.balance = 40_000_000;
         firm.members.put(BOSS, BizData.OWNER);
         firm.members.put(MATE, BizData.PARTNER);
         firm.members.put(HAND, BizData.EMPLOYEE);
         for (UUID u : PEOPLE) { wallet.put(u, 20_000_000L); online.add(u); }
      }
      @Override public long now() { return clock; }
      @Override public boolean online(UUID u) { return online.contains(u); }
      @Override public boolean on() { return true; }
      @Override public boolean minesOn() { return true; }
      @Override public List<String> mineSites(String account) { return new ArrayList<>(); }
      @Override public boolean airOpen(String id) { return true; }
      @Override public BizData.Biz biz(String account) { return !closed && bizId(account).equals("b1") ? firm : null; }
      @Override public boolean away(String account) { return away.contains(account) && !anyOnline(account); }
      @Override public double awayRate(String account) { return 0.5; }
      @Override public boolean onShift(String account) { return away(account); }
      @Override public boolean fits(String account, long amount) { return true; }
      @Override public void earned(String account, long amount) {}
      @Override public void wagesPaid(String account, long amount) {}
      @Override public long balance(String account) { return bizId(account).isEmpty() ? wallet.get(UUID.fromString(account)) : firm.balance; }
      @Override public String debit(String account, UUID actor, long amount, String why) {
         if (amount <= 0) return null;
         if (!bizId(account).isEmpty()) {
            if (closed) return "That business is closed.";
            if (firm.role(actor) < BizData.PARTNER) return "Only owners and partners can spend Firm's money on shipping.";
            if (firm.balance < amount) return "Firm only has " + Money.fmt(firm.balance) + ".";
            firm.balance -= amount;
            return null;
         }
         UUID u = UUID.fromString(account);
         if (wallet.get(u) < amount) return "You need " + Money.fmt(amount) + " and have " + Money.fmt(wallet.get(u)) + ".";
         wallet.merge(u, -amount, Long::sum);
         return null;
      }
      @Override public void credit(String account, long amount, String why) {
         if (amount <= 0) return;
         if (!bizId(account).isEmpty() && !closed) firm.balance += amount;
         else if (!bizId(account).isEmpty()) wallet.merge(data.closed.getOrDefault(account, data.owners.get(account)), amount, Long::sum);
         else wallet.merge(UUID.fromString(account), amount, Long::sum);
      }
      @Override public void tell(String account, String msg) { told.add(acc(account) + " " + msg); }
      @Override public void note(String account, String msg) { told.add(acc(account) + " " + msg); }
   }

   static String acc(String account) { return account.startsWith("biz:") ? "b:" + account.substring(4) : "p:" + who(UUID.fromString(account)); }
   static long who(UUID u) { return u == null ? 0 : u.getLeastSignificantBits(); }

   static final class History {
      final Random r;
      final CargoData data = new CargoData();
      final Fake env = new Fake(data);
      final CargoEngine g;
      final List<Object[]> rows;
      final int seed;
      final String[] accounts = {BOSS.toString(), "biz:b1"};
      final Map<String, List<ItemStack>> pocket = new LinkedHashMap<>();
      final List<Place> ports, airs, yards, all = new ArrayList<>();
      Set<String> before = new LinkedHashSet<>();
      final Method offers, move;
      /** The Port Office's side, for histories with ports of the players' own; else null. */
      final PortData own;
      final Object ops;

      History(int seed, List<Object[]> rows, boolean ownPorts) throws Exception {
         Places.clearAdded();
         this.seed = seed;
         this.rows = rows;
         r = new Random(seed * 977L);
         g = new CargoEngine(data, env, new Random(seed));
         ports = Places.of(Place.Type.PORT);
         airs = Places.of(Place.Type.AIRPORT);
         yards = Places.of(Place.Type.YARD);
         all.addAll(ports);
         all.addAll(airs);
         all.addAll(yards);
         for (String a : accounts) pocket.put(a, new ArrayList<>());
         offers = Class.forName("net.indcomplex.cargo.DeskServer").getDeclaredMethod("offers", CargoEngine.class, CargoData.Vehicle.class, int.class);
         offers.setAccessible(true);
         move = LivingRoutes.class.getDeclaredMethod("move", CargoEngine.class, String.class, UUID.class, int.class, String.class);
         move.setAccessible(true);
         own = ownPorts ? new PortData() : null;
         ops = ownPorts ? open(OPS.getDeclaredConstructor(CargoEngine.class, PortData.class)).newInstance(g, own) : null;
      }

      Object port(String name, Class<?>[] kinds, Object... with) {
         try { return open(OPS.getDeclaredMethod(name, kinds)).invoke(ops, with); }
         catch (ReflectiveOperationException x) { throw new RuntimeException(x); }
      }

      /** A port to go to: now and then one of the players' own. */
      Place aPort() {
         if (own != null && !own.ports.isEmpty() && r.nextInt(3) == 0) return Places.get(any(new ArrayList<>(own.ports.keySet())));
         return any(ports);
      }

      void portOrder(String a, UUID by) {
         if (r.nextInt(3) != 0) {
            Start s = any(STARTS);
            row("openport", by, a, s.id, "", "", "", (Result) port("open", new Class<?>[] {String.class, UUID.class, BlockPos.class, Map.class}, a, by, new BlockPos(s.x, 64, s.z), s.ways));
            return;
         }
         for (PortData.Port p : own.ports.values()) if (p.open) {
            port("close", new Class<?>[] {PortData.Port.class, String.class}, p, "the land is no longer yours");
            row("shutport", BOSS, p.account, p.id, "", "", "", null);
            return;
         }
      }

      <T> T any(List<T> l) { return l.get(r.nextInt(l.size())); }

      /** What there is, piece by piece; only what is new since the order before gets written. */
      Set<String> state() {
         Set<String> out = new LinkedHashSet<>();
         out.add("money " + env.wallet.get(BOSS) + " " + env.wallet.get(MATE) + " " + env.firm.balance);
         long held = 0;
         for (CargoData.Held h : data.held) held += h.amount;
         out.add("held " + data.held.size() + " " + held + " " + g.used(BOSS) + " " + g.capFor(BOSS));
         for (CargoData.Vehicle v : data.vehicles.values())
            out.add("v" + v.id + " " + acc(v.account) + " " + v.type.id + " " + v.place + " " + v.condition + " " + v.autoRepair + " " + v.hauling + " " + v.paid + " " + String.join(",", v.route) + " " + v.status);
         for (CargoData.Crew c : data.crew.values()) out.add("c" + c.id + " " + acc(c.account) + " " + c.role + " " + c.name + " " + g.jobOfCrew(c.id));
         for (CargoData.Job j : data.jobs.values())
            out.add("j" + j.id + " " + j.kind + " " + j.step + " " + j.stepStart + " " + j.stepEnd + " " + j.from + " " + j.to + " " + j.pay + " " + j.cost + " " + j.escrow + " " + j.arrives + " " + j.due
                  + " " + j.storm + " " + j.breakdown + " " + j.turned + " " + j.late + " " + j.aboard.size() + " " + j.loads + " " + j.doorFee + " " + j.carryFee + " via=" + j.via + " then=" + j.then + " " + j.cargo + " " + j.status);
         for (var a : data.stores.entrySet()) for (var s : a.getValue().entrySet()) {
            int used = 0, count = 0;
            for (ItemStack x : s.getValue()) if (!x.isEmpty()) { used++; count += x.getCount(); }
            String key = s.getKey();
            if (key.startsWith("bay@")) {
               String[] at = key.substring(4).split(",");
               key = "isle" + Places.bay(new BlockPos(Integer.parseInt(at[0]), 0, Integer.parseInt(at[1]))).landmass();
            }
            if (used > 0) out.add("s " + acc(a.getKey()) + " " + key + " " + used + " " + count);
         }
         if (own != null) for (PortData.Port p : own.ports.values()) {
            Place at = Places.get(p.id);
            out.add("p " + p.id + " " + acc(p.account) + " " + p.open + " " + p.licence + " " + at.landmass() + " " + at.nation() + " " + at.name() + " " + g.owns(p.account, p.id) + " " + g.capacity(p.account, p.id));
         }
         return out;
      }

      void row(String op, UUID by, String account, Object a, Object b, Object c, Object d, Result got) {
         Set<String> now = state();
         StringBuilder fresh = new StringBuilder();
         for (String x : now) if (!before.contains(x)) fresh.append(fresh.length() == 0 ? "" : " ; ").append(x);
         before = now;
         rows.add(new Object[] {seed, env.clock, op, who(by), acc(account), a, b, c, d, got == null ? "" : got.ok() ? "1" : "0", got == null ? "" : got.message(), now.size(), fresh, String.join(" ; ", env.told)});
         env.told.clear();
      }

      CargoData.Vehicle vehicle(String account) {
         List<CargoData.Vehicle> l = new ArrayList<>();
         for (CargoData.Vehicle v : data.vehicles.values()) if (v.account.equals(account) || r.nextInt(40) == 0) l.add(v);
         return l.isEmpty() ? null : any(l);
      }

      String place(String account) {
         List<BlockPos> bays = data.bayList(account);
         if (!bays.isEmpty() && r.nextInt(4) == 0) return Places.bayId(any(bays));
         return r.nextInt(3) == 0 ? aPort().id() : any(r.nextInt(2) == 0 ? airs : all).id();
      }

      /** Somewhere this account has goods, most of the time. */
      String full(String account) {
         List<String> l = new ArrayList<>();
         Map<String, List<ItemStack>> m = data.stores.get(account);
         if (m != null) for (var e : m.entrySet()) if (e.getValue().stream().anyMatch(s -> !s.isEmpty())) l.add(e.getKey());
         if (l.isEmpty() || r.nextInt(8) == 0) return place(account);
         String k = any(l);
         if (!k.startsWith("bay@")) return k;
         for (BlockPos b : data.bayList(account)) if (data.key(account, Places.bayId(b)).equals(k)) return Places.bayId(b);
         return place(account);
      }

      void bay(String account, int x, int z) {
         // As CargoBlocks does it: a block serves one account, the last that set it up.
         data.bays.values().forEach(b -> b.remove(new BlockPos(x, 64, z).asLong()));
         data.bays.computeIfAbsent(account, k -> new HashSet<>()).add(new BlockPos(x, 64, z).asLong());
         row("bay", BOSS, account, x, z, "", "", null);
      }

      void step(long ticks) {
         env.clock += ticks;
         g.tick();
         if (own != null) {
            port("handOver", new Class<?>[0]);
            port("calls", new Class<?>[0]);
         }
         row("tick", BOSS, accounts[0], data.jobs.isEmpty() ? "" : g.sentence(data.jobs.values().iterator().next()), "", "", "", null);
      }

      void run(int orders) throws Exception {
         for (String a : accounts) for (int i = 0; i < 2; i++) {
            Place p = any(ports);
            bay(a, p.x() + r.nextInt(200) - 100, p.z() + r.nextInt(200) - 100);
         }
         for (String a : accounts) for (String role : new String[] {"driver", "driver", "loader", "captain", "pilot"}) row("hire", BOSS, a, role, "", "", "", g.hire(a, BOSS, role));
         for (int i = 0; i < orders; i++) order();
         for (UUID u : PEOPLE) if (env.online.add(u)) row("online", u, accounts[0], 1, "", "", "", null);
         for (int i = 0; i < 15; i++) step(4000);
         env.closed = true;
         row("close", BOSS, accounts[1], "", "", "", "", null);
         for (int i = 0; i < 25; i++) step(4000);
      }

      CargoData.Vehicle of(String account, boolean truck) {
         List<CargoData.Vehicle> l = new ArrayList<>();
         for (CargoData.Vehicle v : data.vehicles.values()) if (v.account.equals(account) && (v.type.mode == net.indcomplex.cargo.Mode.TRUCK) == truck && g.jobOf(v.id) == null) l.add(v);
         return l.isEmpty() ? null : any(l);
      }

      void fill(String a, String p, String item, int n) {
         Result got = null;
         int size = 0, most = 0;
         for (int i = 0; i < n; i++) {
            ItemStack s = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)));
            most = s.getMaxStackSize();
            size = most == 16 ? 11 : most;
            s.setCount(size);
            got = g.put(a, BOSS, p, s);
         }
         row("put", BOSS, a, p, item + "*" + n, size, most, got);
      }

      /** An order somebody would give who knows what they are doing: goods from where they are to where they can go. */
      void sound(String a) throws Exception {
         boolean truck = r.nextInt(2) == 0;
         CargoData.Vehicle v = of(a, truck);
         if (v == null) return;
         if (r.nextInt(3) == 0) {
            v.condition = r.nextInt(80);
            row("worn", BOSS, a, v.id, v.condition, "", "", null);
         }
         String goods = any(List.of("minecraft:iron_ingot", "minecraft:ender_pearl", "minecraft:iron_sword"));
         if (truck) {
            Place at = Places.get(v.place);
            BlockPos bay = null;
            for (BlockPos b : data.bayList(a)) if (Places.bay(b).landmass() == at.landmass()) bay = b;
            if (bay == null) {
               if (data.bayList(a).size() > 5) return;
               bay(a, at.x() + 5, at.z() + 5);
               bay = new BlockPos(at.x() + 5, 64, at.z() + 5);
            }
            List<Place> to = new ArrayList<>(Places.of(Place.Type.PORT));
            to.addAll(airs);
            final int land = at.landmass();
            to.removeIf(p -> p.landmass() != land);
            if (to.isEmpty()) return;
            Place p = any(to);
            boolean back = r.nextInt(3) == 0;
            String from = back ? p.id() : Places.bayId(bay), there = back ? Places.bayId(bay) : p.id();
            fill(a, from, goods, 1 + r.nextInt(50));
            if (r.nextInt(3) == 0) fill(a, there, "minecraft:cobblestone", 54);
            int how = r.nextInt(4);
            if (how == 0) {
               String far = r.nextBoolean() ? aPort().id() : any(airs).id(), firm = far.startsWith("port:") ? "line" : "airfirm";
               row("ship", BOSS, a, from, far, firm, v.id, g.ship(a, BOSS, from, far, firm, v.id));
            } else row("bring", BOSS, a, v.id, p.id(), back, "", g.bring(a, BOSS, v.id, p.id(), back));
         } else {
            List<Place> l = v.type.mode == net.indcomplex.cargo.Mode.SEA ? ports : airs;
            boolean sea = l == ports;
            String from = r.nextInt(3) == 0 && Places.get(v.place) != null ? v.place : sea ? aPort().id() : any(l).id(), to = sea ? aPort().id() : any(l).id();
            fill(a, from, goods, 1 + r.nextInt(80));
            if (r.nextInt(3) == 0) fill(a, to, "minecraft:cobblestone", 54);
            if (r.nextInt(4) == 0) {
               String firm = from.startsWith("port:") ? "line" : "airfirm";
               List<BlockPos> bays = data.bayList(a);
               if (r.nextInt(2) == 0 && !bays.isEmpty()) to = Places.bayId(any(bays));
               row("ship", BOSS, a, from, to, firm, 0, g.ship(a, BOSS, from, to, firm, 0));
            } else row("transfer", BOSS, a, v.id, from, to, "", g.transfer(a, BOSS, v.id, from, to));
         }
      }

      /** Empties a warehouse something waits at, or sends what waits on. */
      void relieve() {
         for (CargoData.Job j : new ArrayList<>(data.jobs.values())) if (j.step == net.indcomplex.cargo.Step.WAIT) {
            String here = j.turned ? j.from : j.to;
            int how = r.nextInt(6);
            if (how == 0) for (int slot = 0; slot < 20; slot++) {
               List<ItemStack> out = new ArrayList<>();
               Result got = g.take(j.account, BOSS, here, slot, out);
               row("take", BOSS, j.account, here, slot, out.isEmpty() ? 0 : out.get(0).getCount(), "", got);
            } else if (how < 3) {
               String p = r.nextInt(4) == 0 ? "bay" : place(j.account);
               if (r.nextInt(2) == 0) for (Place q : r.nextBoolean() ? ports : airs) if (q.landmass() == Places.get(here).landmass() && !q.id().equals(here)) p = q.id();
               row("redirect", BOSS, j.account, j.id, p, "", "", g.redirect(j.account, BOSS, j.id, p));
            }
         }
      }

      void order() throws Exception {
         String a = accounts[r.nextInt(2)];
         UUID by = r.nextInt(15) == 0 ? HAND : a.startsWith("biz:") && r.nextInt(3) == 0 ? MATE : BOSS;
         CargoData.Vehicle v = vehicle(a);
         int id = v == null ? 0 : v.id;
         if (own != null && r.nextInt(14) == 0) {
            portOrder(a, by);
            return;
         }
         int k = r.nextInt(130);
         if (k >= 100) {
            if (k < 122) sound(a);
            else relieve();
            return;
         }
         if (k < 34) step(r.nextInt(3) == 0 ? 200 : r.nextInt(12) == 0 ? 30_000 : 400 + r.nextInt(3000));
         else if (k < 37) {
            String role = any(List.of("driver", "loader", "captain", "pilot", "cook"));
            row("hire", by, a, role, "", "", "", g.hire(a, by, role));
         } else if (k < 38) {
            int c = data.crew.isEmpty() ? 1 : any(new ArrayList<>(data.crew.keySet()));
            row("fire", by, a, c, "", "", "", g.fire(a, by, c));
         } else if (k < 43) {
            String t = any(List.of("semi", "semi", "semi", "freighter", "coaster", "coaster", "turboprop", "jet", "box_truck"));
            Place p = any(all);
            row("buy", by, a, t, p.x(), p.z(), "", g.buy(a, by, t, p.x(), p.z()));
         } else if (k < 45) {
            VehicleType t = any(List.of(VehicleType.BOX_TRUCK, VehicleType.BOX_TRUCK, VehicleType.FREIGHTER, VehicleType.JET));
            ItemStack s = null;
            for (ItemStack x : pocket.get(a)) if (s == null && CargoEngine.typeOfItem(x) == t) s = x;
            if (s == null) s = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(t.item)));
            Place p = any(all);
            Result got = g.register(a, by, s, p.x(), p.z());
            pocket.get(a).removeIf(ItemStack::isEmpty);
            row("register", by, a, t.id, p.x(), p.z(), "", got);
         } else if (k < 46) {
            List<ItemStack> out = new ArrayList<>();
            Result got = g.withdraw(a, by, id, out);
            pocket.get(a).addAll(out);
            row("withdraw", by, a, id, out.size(), "", "", got);
         } else if (k < 48) row("repair", by, a, id, "", "", "", g.repair(a, by, id));
         else if (k < 49) {
            boolean on = r.nextBoolean();
            row("autorepair", by, a, id, on, "", "", g.autoRepair(a, by, id, on));
         } else if (k < 50) {
            String p = place(a);
            if (r.nextInt(3) == 0) row("berth", by, a, p, "", "", "", g.ownBerth(a, by, p));
         } else if (k < 58) {
            String p = place(a);
            fill(a, p, any(List.of("minecraft:iron_ingot", "minecraft:ender_pearl", "minecraft:iron_sword")), 1 + r.nextInt(12));
         } else if (k < 60) {
            String p = full(a);
            int slot = r.nextInt(6);
            List<ItemStack> out = new ArrayList<>();
            Result got = g.take(a, by, p, slot, out);
            row("take", by, a, p, slot, out.isEmpty() ? 0 : out.get(0).getCount(), "", got);
         } else if (k < 70) {
            if (v == null) return;
            @SuppressWarnings("unchecked") List<DeskSnapshot.Offer> l = (List<DeskSnapshot.Offer>) offers.invoke(null, g, v, 40);
            String offer = l.isEmpty() || r.nextInt(12) == 0 ? "gone" : l.get(r.nextInt(Math.min(l.size(), 8))).id();
            boolean once = r.nextInt(3) == 0;
            row("book", by, a, id, offer, once, l.size(), g.book(a, by, id, offer, once));
         } else if (k < 74) {
            boolean back = r.nextInt(3) == 0;
            String p = back ? full(a) : place(a);
            row("bring", by, a, id, p, back, "", g.bring(a, by, id, p, back));
         } else if (k < 79) {
            String from = full(a), to = place(a);
            row("transfer", by, a, id, from, to, "", g.transfer(a, by, id, from, to));
         } else if (k < 86) {
            String from = full(a), to = place(a), firm = r.nextInt(3) == 0 ? "airfirm" : "line";
            int truck = r.nextInt(2) == 0 ? 0 : id;
            row("ship", by, a, from, to, firm, truck, g.ship(a, by, from, to, firm, truck));
         } else if (k < 88) {
            String to = place(a);
            row("move", by, a, id, to, "", "", (Result) move.invoke(null, g, a, by, id, to));
         } else if (k < 91) {
            int j = data.jobs.isEmpty() ? 0 : any(new ArrayList<>(data.jobs.keySet()));
            if (data.jobs.containsKey(j)) a = data.jobs.get(j).account;
            row("turnback", by, a, j, "", "", "", g.turnBack(a, by, j));
         } else if (k < 93) {
            relieve();
         } else if (k < 95) {
            boolean on = r.nextInt(3) != 0;
            row("hauling", by, a, id, on, "", "", g.hauling(a, by, id, on));
         } else if (k < 97) {
            List<String> l = new ArrayList<>();
            boolean sea = v != null && v.type.mode == net.indcomplex.cargo.Mode.SEA;
            for (int n = 1 + r.nextInt(4); n > 0; n--) l.add(r.nextInt(15) == 0 ? any(all).id() : sea ? aPort().id() : any(airs).id());
            boolean empty = r.nextBoolean();
            row("route", by, a, id, String.join(",", l), empty, "", g.route(a, by, id, l, empty));
         } else if (k < 98) row("routeoff", by, a, id, "", "", "", g.routeOff(a, by, id));
         else if (k < 99) {
            boolean on = r.nextInt(3) != 0;
            for (UUID u : PEOPLE) if (on ? env.online.add(u) : env.online.remove(u)) row("online", u, a, on ? 1 : 0, "", "", "", null);
            boolean works = r.nextBoolean();
            if (works ? env.away.add(a) : env.away.remove(a)) row("away", BOSS, a, works ? 1 : 0, "", "", "", null);
         } else {
            List<BlockPos> bays = data.bayList(a);
            if (bays.size() > 1) {
               BlockPos b = any(bays);
               data.bays.get(a).remove(b.asLong());
               row("nobay", BOSS, a, b.getX(), b.getZ(), "", "", null);
            } else {
               Place p = any(ports);
               bay(a, p.x() + r.nextInt(400) - 200, p.z() + r.nextInt(400) - 200);
            }
         }
      }
   }

   // ---- ports of the players' own

   static Class<?> OPS;
   static final List<Start> STARTS = new ArrayList<>();
   record Start(int id, int x, int z, Map<String, List<int[]>> ways) {}

   static <T extends java.lang.reflect.AccessibleObject> T open(T m) { m.setAccessible(true); return m; }

   /** Places in the water with the ways the Port Office finds from there; every other one lies close to a port. */
   @SuppressWarnings("unchecked")
   static void starts() throws Exception {
      OPS = Class.forName("net.indcomplex.cargo.port.PortOps");
      Class<?> route = Class.forName("net.indcomplex.cargo.port.SeaRoute"), module = Class.forName("net.indcomplex.cargo.port.PortModule");
      var make = open(route.getDeclaredConstructor(java.util.function.DoubleBinaryOperator.class, int.class, int.class, Map.class));
      Places.clearAdded();
      Object targets = open(module.getDeclaredMethod("lanesByPort")).invoke(null);
      List<Place> ports = Places.of(Place.Type.PORT);
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(21);
      while (STARTS.size() < 8) {
         Place p = ports.get(r.nextInt(ports.size()));
         int wide = STARTS.size() % 2 == 0 ? 700 : 3000, x = p.x() + r.nextInt(2 * wide) - wide, z = p.z() + r.nextInt(2 * wide) - wide;
         if (NationMap.get().heightAt(x, z) >= 62) continue;
         Object way = make.newInstance((java.util.function.DoubleBinaryOperator) NationMap.get()::heightAt, x, z, targets);
         while (!(boolean) open(route.getDeclaredMethod("done")).invoke(way)) open(route.getDeclaredMethod("step", long.class)).invoke(way, 1_000_000_000L);
         var found = (Map<String, List<int[]>>) open(route.getDeclaredMethod("result")).invoke(way);
         if (found == null) continue;
         Start s = new Start(STARTS.size(), x, z, found);
         STARTS.add(s);
         for (var e : found.entrySet()) {
            StringBuilder b = new StringBuilder();
            for (int[] at : e.getValue()) b.append(b.length() == 0 ? "" : ";").append(at[0]).append(',').append(at[1]);
            rows.add(new Object[] {s.id, x, z, e.getKey(), b});
         }
      }
      table(OUT, "sea_port_ways.tsv", "start x z port points", rows);
   }

   static void trace() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      starts();
      for (int seed = 1; seed <= 10; seed++) {
         try { new History(seed, rows, seed > 6).run(600); }
         catch (InvocationTargetException x) { throw new RuntimeException(x.getCause()); }
      }
      Places.clearAdded();
      table(OUT, "sea_company.tsv", "seed clock op by account a b c d ok says pieces state told", rows);
   }
}
