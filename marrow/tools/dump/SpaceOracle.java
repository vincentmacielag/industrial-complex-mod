package icspaceoracle;

import java.io.PrintWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.indcomplex.machine.Machines;
import net.indcomplex.space.Big;
import net.indcomplex.space.Flight;
import net.indcomplex.space.Kits;
import net.indcomplex.space.MissionProfile;
import net.indcomplex.space.Pose;
import net.indcomplex.space.Profiles;
import net.indcomplex.space.SiteRec;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.Vehicle;
import net.indcomplex.space.flight.FlightTick;
import net.indcomplex.space.flight.HeronPath;
import net.indcomplex.space.flight.Outcome;
import net.indcomplex.space.flight.big.BigOutcome;
import net.indcomplex.space.flight.big.CatchRules;
import net.indcomplex.space.site.Assembly;
import net.indcomplex.space.site.AssemblyCost;
import net.indcomplex.space.site.TowerDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Expected results of the original's space code, written by calling it; every double is its raw bits. */
@Mod("icspaceoracle")
public class SpaceOracle {
   static final Path OUT = Path.of("oracle");
   static final String[] PLANS = {Profiles.HOP, Profiles.STATIC_FIRE, Profiles.ORBIT, Big.ASCENT, Big.RETURN};
   static MinecraftServer server;

   public SpaceOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

   interface Part { void run() throws Exception; }

   void started(ServerStartedEvent e) {
      server = e.getServer();
      part("heron", SpaceOracle::heron);
      part("flights", SpaceOracle::flights);
      part("odds", SpaceOracle::odds);
      part("steps", SpaceOracle::steps);
      part("sites", SpaceOracle::sites);
      part("mounts", SpaceOracle::mounts);
      part("jobs", SpaceOracle::jobs);
   }

   static void part(String name, Part p) {
      try { p.run(); System.out.println("icspaceoracle " + name + " ok"); }
      catch (Throwable t) { t.printStackTrace(); System.out.println("icspaceoracle " + name + " FAILED " + t); }
   }

   static String cell(Object o) {
      if (o instanceof Double d) return Long.toString(Double.doubleToRawLongBits(d));
      if (o instanceof Float f) return Integer.toString(Float.floatToRawIntBits(f));
      if (o instanceof Boolean b) return b ? "1" : "0";
      return String.valueOf(o);
   }

   static void table(String name, String head, List<Object[]> rows) throws Exception {
      Files.createDirectories(OUT);
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve(name)))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) {
            StringBuilder b = new StringBuilder();
            for (Object o : r) b.append(b.length() == 0 ? "" : "\t").append(cell(o));
            w.print(b + "\n");
         }
      }
   }

   static Object call(Class<?> c, String name, Object... args) throws Exception {
      for (Method m : c.getDeclaredMethods()) {
         if (!m.getName().equals(name) || m.getParameterCount() != args.length || !Modifier.isStatic(m.getModifiers())) continue;
         m.setAccessible(true);
         return m.invoke(null, args);
      }
      throw new NoSuchMethodException(c + "." + name);
   }

   static void heron() throws Exception {
      HeronPath p = HeronPath.get();
      List<Object[]> rows = new ArrayList<>();
      for (var f : HeronPath.class.getFields())
         if (!Modifier.isStatic(f.getModifiers())) rows.add(new Object[] {f.getName(), f.get(p)});
      table("space_heron.tsv", "name value", rows);
      rows = new ArrayList<>();
      for (double t = 0; t <= 660; t += 1.37) {
         double[] a = p.booster(t), b = p.upper(t);
         rows.add(new Object[] {t, a[0], a[1], a[2], a[3], b[0], b[1], b[2], b[3], p.mission(t * 5.6)});
      }
      table("space_heron_path.tsv", "t bx bh bvx bvh ux uh uvx uvh mission", rows);
   }

   static Flight flight(int k, String profile, String fail, int failAt, int out, int outAt) {
      Flight f = new Flight();
      f.id = new UUID(7, k);
      f.owner = "p:" + new UUID(1, 2);
      f.profile = profile;
      f.mountPos = new BlockPos(100 + k, 64, -200);
      boolean big = Big.isProfile(profile);
      f.padPos = profile.equals(Profiles.STATIC_FIRE) ? f.mountPos : big ? f.mountPos.offset(k % 2 == 0 ? -9 : 6, k % 3 - 1, k % 2 == 0 ? 3 : -8) : f.mountPos.offset(31, k % 3, 12);
      if (!fail.isEmpty()) { f.reveal.putString("fail", fail); f.reveal.putInt("failAt", failAt); }
      if (out > 0) { f.reveal.putInt("out", out); f.reveal.putInt("outAt", outAt); }
      f.reveal.putString("vehicle", big ? Big.ANVIL : profile.equals(Profiles.ORBIT) ? Kits.HERON : Kits.CRICKET);
      if (!big) f.reveal.putDouble("padTop", k % 2 == 0 ? 1 : 0.125);
      if (profile.equals(Big.RETURN) && k % 2 == 0) f.reveal.putBoolean("onBooster", true);
      if (profile.equals(Big.ASCENT) && k % 2 == 0) f.reveal.putBoolean("capsule", true);
      if (profile.equals(Profiles.STATIC_FIRE)) {
         f.reveal.putString("vehicle", new String[] {Kits.CRICKET, Kits.HERON, Big.ANVIL}[k % 3]);
         f.reveal.putBoolean("upper", k % 2 == 0);
         f.reveal.putBoolean("onMount", k % 4 < 2);
         f.reveal.putFloat("yaw", k * 7.5f);
      }
      return f;
   }

   /** {profile, fail, failAt, out, outAt}: every way a flight can go, with ticks the original can draw. */
   static List<Object[]> cases() {
      HeronPath h = HeronPath.get();
      List<Object[]> c = new ArrayList<>();
      for (int i = 0; i < 2; i++) c.add(new Object[] {Profiles.HOP, "", 0, -1, 0});
      for (int i = 0; i < 6; i++) c.add(new Object[] {Profiles.STATIC_FIRE, "", 0, -1, 0});
      c.add(new Object[] {Profiles.ORBIT, "", 0, -1, 0});
      c.add(new Object[] {Profiles.ORBIT, "", 0, 4, 211});
      c.add(new Object[] {Profiles.ORBIT, "abort", 20, -1, 0});
      c.add(new Object[] {Profiles.ORBIT, "ascent", h.maxQTick + 77, 7, 180});
      c.add(new Object[] {Profiles.ORBIT, "hard", h.touchTick, 3, 300});
      c.add(new Object[] {Profiles.ORBIT, "miss", h.landTick, -1, 0});
      for (int i = 0; i < 2; i++) {
         c.add(new Object[] {Big.ASCENT, "", 0, -1, 0});
         c.add(new Object[] {Big.ASCENT, "", 0, 17, 333});
         c.add(new Object[] {Big.ASCENT, "abort", 40, -1, 0});
         c.add(new Object[] {Big.ASCENT, "ascent", 650, 20, 400});
         c.add(new Object[] {Big.ASCENT, "miss", 2350, -1, 0});
         c.add(new Object[] {Big.ASCENT, "hard", 2770, -1, 0});
         c.add(new Object[] {Big.RETURN, "", 0, -1, 0});
         c.add(new Object[] {Big.RETURN, "ascent", 812, -1, 0});
         c.add(new Object[] {Big.RETURN, "miss", 1700, -1, 0});
         c.add(new Object[] {Big.RETURN, "hard", 2070, -1, 0});
         c.add(new Object[] {Big.RETURN, "", 0, -1, 0});
      }
      return c;
   }

   static void flights() throws Exception {
      List<Object[]> cs = new ArrayList<>(), ev = new ArrayList<>(), poses = new ArrayList<>(), arms = new ArrayList<>();
      int k = 0;
      for (Object[] c : cases()) {
         Flight f = flight(k, (String) c[0], (String) c[1], (int) c[2], (int) c[3], (int) c[4]);
         MissionProfile p = Profiles.get(f.profile);
         cs.add(new Object[] {k, f.profile, c[1], c[2], c[3], c[4], f.mountPos.getX(), f.mountPos.getY(), f.mountPos.getZ(), f.padPos.getX(), f.padPos.getY(),
            f.padPos.getZ(), f.reveal.getString("vehicle"), f.reveal.contains("padTop") ? f.reveal.getDouble("padTop") : 0.0, f.reveal.getBoolean("onBooster"),
            f.reveal.getBoolean("capsule"), f.reveal.getBoolean("upper"), f.reveal.getBoolean("onMount"), f.reveal.getFloat("yaw"), p.bodies(f)});
         for (MissionProfile.Event e : p.events(f)) ev.add(new Object[] {k, e.tick(), e.name(), e.label()});
         int end = p.durationTicks(f) + 60;
         for (double t = -40; t < end; t += end > 1000 ? 23.5 : 9.5) {
            for (int b = 0; b < p.bodies(f); b++) {
               Pose o = p.poseAt(f, b, t);
               poses.add(new Object[] {k, b, t, p.model(f, b), o.x(), o.y(), o.z(), o.yaw(), o.pitch(), o.lit(), o.legs(), o.gridFins(), o.flaps(), o.visible(), o.altM(), o.speedMs()});
            }
            if (Big.isProfile(f.profile)) arms.add(new Object[] {k, t, CatchRules.armDeg(f, t), CatchRules.armY(f, t)});
         }
         k++;
      }
      table("space_cases.tsv", "id plan fail fail_at out out_at mx my mz px py pz vehicle pad_top on_booster capsule upper on_mount yaw bodies", cs);
      table("space_events.tsv", "id tick name label", ev);
      table("space_poses.tsv", "id body t model x y z yaw pitch lit legs fins flaps visible alt speed", poses);
      table("space_arms.tsv", "id t deg y", arms);
   }

   static void odds() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Class<?> launch = Class.forName("net.indcomplex.space.flight.BigLaunch");
      Random r = new Random(99);
      for (int i = 0; i < 1500; i++) {
         Outcome.Odds o = new Outcome.Odds(i % 25 != 0, r.nextInt(3), r.nextBoolean(), r.nextBoolean(), r.nextInt(4) == 0, r.nextInt(8), i % 2 == 0 ? 0 : r.nextInt(8));
         long seed = r.nextLong();
         CompoundTag a = Outcome.draw(o, seed), b = BigOutcome.ascent(o, seed), c = BigOutcome.descent(o, seed);
         List<Object> row = new ArrayList<>(List.of(o.heron(), o.grade(), o.staticFired(), o.serviced(), o.thunder(), o.goodLandings(), o.tech(), seed,
            o.landing(), o.engineFailure(), String.join("|", o.lines())));
         for (CompoundTag t : new CompoundTag[] {a, b, c}) { row.add(t.getString("fail")); row.add(t.getInt("failAt")); row.add(t.getInt("out")); row.add(t.getInt("outAt")); }
         for (boolean home : new boolean[] {false, true}) row.add(String.join("|", (List<String>) call(launch, "oddsLines", o, home)));
         rows.add(row.toArray());
      }
      table("space_odds.tsv", "heron grade fired serviced thunder landings tech seed landing engine lines h_fail h_at h_out h_out_at a_fail a_at a_out a_out_at r_fail r_at r_out r_out_at stack_lines home_lines", rows);
   }

   static Vehicle vehicle(String type, String owner, BlockPos at, int n) {
      Vehicle v = new Vehicle();
      v.id = new UUID(9, n); v.type = type; v.owner = owner; v.mountPos = at; v.state = Vehicle.State.FLYING;
      v.oxygen = 40; v.kerosene = 5; v.serviced = true; v.staticFired = true; v.extra.putInt("methane", 13);
      return v;
   }

   static String said(Flight f) {
      List<String> l = new ArrayList<>();
      for (Tag t : f.reveal.getList("report", Tag.TAG_STRING)) l.add(t.getAsString());
      return String.join("|", l);
   }

   /** Whole flights through FlightTick, at uneven steps, with what they do to the rockets' records. */
   static void steps() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      int k = 0;
      for (Object[] c : cases()) {
         for (int pace : new int[] {1, 37, 900}) {
            Flight f = flight(k, (String) c[0], "", 0, -1, 0);
            f.outcome.putString("fail", (String) c[1]); f.outcome.putInt("failAt", (int) c[2]);
            f.outcome.putInt("out", (int) c[3]); f.outcome.putInt("outAt", (int) c[4]);
            f.extra.putString("before", "READY");
            CompoundTag odds = new CompoundTag();
            odds.putBoolean("heron", true); odds.putInt("grade", k % 3); odds.putBoolean("fired", k % 2 == 0); odds.putBoolean("serviced", k % 4 != 0);
            odds.putBoolean("thunder", k % 5 == 0); odds.putInt("landings", k % 7); odds.putInt("tech", 0);
            f.extra.put("odds", odds);
            f.extra.putDouble("chance", new Outcome.Odds(true, k % 3, k % 2 == 0, k % 4 != 0, k % 5 == 0, k % 7, 0).landing());
            SpaceData d = new SpaceData();
            d.flights.put(f.id, f);
            boolean big = Big.isProfile(f.profile);
            if (!f.profile.equals(Big.RETURN)) {
               Vehicle v = vehicle(f.reveal.getString("vehicle"), f.owner, f.mountPos, 1);
               d.vehicles.put(v.id, v); f.vehicleIds.add(v.id);
            }
            if (big) { Vehicle v = vehicle(Big.ARGOSY, f.owner, f.mountPos, 2); d.vehicles.put(v.id, v); f.vehicleIds.add(v.id); }
            String last = "";
            for (long t = 0; t < 4000; t += pace) {
               FlightTick.replay(d, f, t);
               StringBuilder b = new StringBuilder(f.state.name() + "\t" + f.fired + "\t" + f.reveal.getString("fail") + "\t" + (f.reveal.contains("out") ? f.reveal.getInt("out") : -1) + "\t");
               for (UUID u : f.vehicleIds) {
                  Vehicle v = d.vehicles.get(u);
                  if (v == null) b.append("gone;");
                  else b.append(v.type + "," + v.state + "," + v.oxygen + "," + v.kerosene + "," + Big.methane(v) + "," + v.flights + "," + v.goodLandings + "," + cell(v.serviced) + ","
                     + cell(v.staticFired) + "," + cell(v.restPos != null) + "," + cell(Big.inOrbit(v)) + ";");
               }
               b.append("\t" + said(f));
               if (!b.toString().equals(last)) rows.add(new Object[] {k, pace, t, last = b.toString()});
               if (!f.active()) break;
            }
         }
         k++;
      }
      table("space_steps.tsv", "id pace t state fired fail out vehicles report", rows);
   }

   // ------------------------------------------------------------------ launch sites
   static final String ME = "p:00000000-0000-0007-0000-000000000001", OTHER = "p:00000000-0000-0007-0000-000000000002";
   static final BlockPos MOUNT = new BlockPos(10, 64, -20);
   static final String SITE = "net.indcomplex.space.site.", MONEY = "net.indcomplex.space.contracts.";

   static Class<?> cls(String name) throws Exception { return Class.forName(name); }

   static String at(BlockPos p) { return p == null ? "" : p.getX() + "," + p.getY() + "," + p.getZ(); }

   static void put(SpaceData d, String piece, BlockPos p, Random r) {
      d.addPiece(p, piece, Direction.NORTH, r.nextInt(14) == 0 ? OTHER : ME);
   }

   static BlockPos around(Random r, int reach, int high) {
      return MOUNT.offset(r.nextInt(reach * 2 + 1) - reach, r.nextInt(high * 2 + 1) - high, r.nextInt(reach * 2 + 1) - reach);
   }

   static String pieces(SpaceData d) {
      StringBuilder b = new StringBuilder();
      for (SiteRec s : d.pieces()) b.append(b.length() == 0 ? "" : ";").append(s.piece() + "," + at(s.pos()) + "," + (s.owner().equals(ME) ? 1 : 0));
      return b.toString();
   }

   static BlockPos tower(SpaceData d, Random r, boolean good) {
      BlockPos base = good ? MOUNT.offset(9, r.nextInt(5) - 2, 2) : around(r, 17, 8);
      int n = good ? 8 : 5 + r.nextInt(6), gap = good || r.nextInt(3) > 0 ? -1 : r.nextInt(n);
      for (int i = 0; i < n; i++) if (i != gap) put(d, "tower_section", base.above(i), r);
      int arms = good ? 2 : r.nextInt(4);
      for (Direction side : Direction.Plane.HORIZONTAL) if (arms-- > 0) put(d, "catch_arm", base.above(7).relative(side), r);
      return base;
   }

   static void bend(SpaceData d, BlockPos base) throws Exception { call(cls(SITE + "TowerDamage"), "damage", d, base, ME); }

   static Vehicle stand(SpaceData d, String type, Random r, boolean good) {
      Vehicle v = new Vehicle();
      v.type = type; v.owner = ME; v.mountPos = MOUNT;
      Vehicle.State[] all = Vehicle.State.values();
      v.state = good || r.nextInt(3) > 0 ? Vehicle.State.READY : all[r.nextInt(all.length)];
      v.readyAt = v.state == Vehicle.State.BUILDING || v.state == Vehicle.State.NEEDS_SERVICE ? r.nextInt(2) * 500 : 0;
      if (good || r.nextInt(8) > 0) Kits.reusable(type).forEach(v.bought::putInt);
      if (good || r.nextInt(8) > 0) Kits.expended(type).forEach(v.upperBought::putInt);
      if (type.equals(Kits.HERON) && r.nextInt(8) == 0) v.upperBought.putInt("indcomplex:gps_satellite", 1);
      v.oxygen = r.nextInt(6) == 0 ? 1 : 36; v.kerosene = r.nextInt(6) == 0 ? 0 : 4;
      Big.setMethane(v, r.nextInt(6) == 0 ? 3 : 10);
      v.staticFired = r.nextInt(4) > 0;
      if (type.equals(Big.ARGOSY) && r.nextInt(6) == 0) Big.setInOrbit(v, true);
      d.vehicles.put(v.id, v);
      return v;
   }

   static String brief(Vehicle v) {
      if (v == null) return "";
      return v.type + "," + v.state + "," + v.readyAt + "," + cell(Assembly.boosterComplete(v)) + "," + cell(Assembly.upperComplete(v)) + ","
         + Assembly.stackedSatellite(v).replace("indcomplex:", "") + "," + v.oxygen + "," + v.kerosene + "," + Big.methane(v) + "," + cell(v.staticFired) + "," + cell(Big.inOrbit(v));
   }

   static void sites() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(5);
      for (int i = 0; i < 600; i++) {
         SpaceData d = new SpaceData();
         boolean good = i % 3 == 0;
         d.addPiece(MOUNT, "launch_mount", Direction.NORTH, ME);
         for (int k = good ? 2 : r.nextInt(3); k > 0; k--) put(d, "landing_pad", around(r, 90, 3), r);
         for (int k = good ? 3 : r.nextInt(4); k > 0; k--) put(d, "flight_console", around(r, good ? 20 : 45, 3), r);
         for (int k = good ? 3 : r.nextInt(4); k > 0; k--) put(d, "tracking_dish", around(r, good ? 20 : 45, 3), r);
         for (int k = good ? 6 : r.nextInt(7); k > 0; k--) put(d, "propellant_tank", around(r, good ? 20 : 45, 3), r);
         for (int k = r.nextInt(4); k > 0; k--) put(d, "flame_deflector", around(r, 9, 2), r);
         BlockPos bent = null;
         for (int k = good ? 1 : r.nextInt(3); k > 0; k--) {
            BlockPos base = tower(d, r, good);
            if (r.nextInt(7) == 0) { bent = base; bend(d, base); }
         }
         String[] types = {"", Kits.CRICKET, Kits.HERON, Kits.HERON, Big.ANVIL, Big.ANVIL, Big.ANVIL};
         String type = types[r.nextInt(types.length)];
         Vehicle v = type.isEmpty() ? null : stand(d, type, r, i % 2 == 0);
         Vehicle ship = type.equals(Big.ANVIL) ? r.nextInt(8) == 0 ? null : stand(d, Big.ARGOSY, r, i % 2 == 0) : type.isEmpty() && r.nextInt(2) == 0 ? stand(d, Big.ARGOSY, r, true) : null;
         Object t = call(cls(SITE + "Tower"), "find", d, MOUNT, ME);
         SiteRec last = null, hot = null;
         for (SiteRec s : d.pieces()) { last = s; if (s.piece().equals("flame_deflector") && s.owner().equals(ME)) hot = s; }
         List<String> need = new ArrayList<>();
         for (String x : new String[] {Kits.CRICKET, Kits.HERON, Big.ANVIL})
            for (Assembly.Need n : Assembly.needs(d, MOUNT, ME, x)) need.add(n.label() + ":" + n.need() + ":" + n.have() + ":" + n.text());
         BlockPos partner = hot == null ? null : (BlockPos) call(cls(SITE + "TestSite"), "partner", d, hot.pos(), ME);
         rows.add(new Object[] {i, pieces(d), at(bent), brief(v), brief(ship), Assembly.launchProblem(null, d, MOUNT, ME), t == null ? "" : t.toString().replaceAll("BlockPos|MutableBlockPos", ""),
            call(cls(SITE + "Tower"), "problem", d, MOUNT, ME), String.join("|", need), at((BlockPos) call(cls("net.indcomplex.space.flight.LaunchControl"), "pad", d, ME, MOUNT)),
            call(cls(SITE + "Tower"), "placed", d, last.pos(), last.owner()), hot == null ? "" : at(hot.pos()), at(partner),
            partner == null ? "" : at((BlockPos) call(cls(SITE + "TestSite"), "spot", hot.pos(), partner)), hot == null ? "" : call(cls(SITE + "TestSite"), "problem", d, hot.pos(), ME)});
      }
      table("space_sites.tsv", "id pieces bent rocket ship problem tower tower_problem needs pad placed deflector partner spot test_problem", rows);
   }

   // ------------------------------------------------------------------ building at the mount
   static String counts(ListTag list, CompoundTag bought, Map<String, Integer> kit) {
      List<String> l = new ArrayList<>();
      for (String id : kit.keySet()) l.add("" + Assembly.have(list, bought, id));
      return String.join("/", l);
   }

   static String record(SpaceData d, long now) {
      StringBuilder b = new StringBuilder();
      for (String type : new String[] {Kits.CRICKET, Kits.HERON, Big.ANVIL, Big.ARGOSY})
         for (Vehicle v : d.vehicles.values())
            if (v.type.equals(type)) b.append(type + "," + v.state + "," + cell(Assembly.built(v)) + "," + Math.max(0, v.readyAt - now) + "," + v.oxygen + "," + (Big.isBig(type) ? Big.methane(v) : v.kerosene) + ","
               + cell(v.serviced) + "," + cell(v.staticFired) + "," + v.flights + "," + counts(v.delivered, v.bought, Kits.reusable(type)) + "," + counts(v.upper, v.upperBought, Kits.expended(type)) + ","
               + Assembly.worstGrade(v) + "," + Assembly.boughtValue(v) + "," + AssemblyCost.due(v) + ";");
      return b.toString();
   }

   static final String[] SMALL = {"deliver", "deliver", "deliver", "order", "order", "build", "build", "load", "load", "service", "service", "finish", "finish", "flown", "fired"};
   static final String[] LARGE = {"deliver", "deliver", "deliver", "order", "order", "order", "build", "build", "load", "load", "service", "service", "finish", "finish", "flown", "fired", "bend", "repair", "repair", "apart"};

   static void mounts() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(17);
      long now = server.overworld().getGameTime();
      Class<?> menu = cls(SITE + "MountMenu");
      Constructor<?> make = null;
      for (Constructor<?> c : cls(SITE + "Hands").getDeclaredConstructors()) if (c.getParameterCount() == 5) make = c;
      make.setAccessible(true);
      for (int s = 0; s < 90; s++) {
         SpaceData d = new SpaceData();
         d.addPiece(MOUNT, "launch_mount", Direction.NORTH, ME);
         String type = new String[] {Kits.CRICKET, Kits.HERON, Big.ANVIL}[s % 3];
         boolean big = s % 3 == 2;
         BlockPos base = tower(d, new Random(1), true);
         Set<String> want = new LinkedHashSet<>(Kits.reusable(type).keySet());
         want.addAll(Kits.expended(type).keySet());
         if (big) { want.addAll(Big.ARGOSY_KIT.keySet()); want.addAll(TowerDamage.REPAIR.keySet()); }
         want.addAll(Kits.SERVICE.keySet());
         want.addAll(List.of(Kits.OXYGEN, Kits.KEROSENE, Big.METHANE));
         List<String> ids = new ArrayList<>(want);
         for (int k = 0; k < 60; k++) {
            String op = big ? LARGE[r.nextInt(LARGE.length)] : SMALL[r.nextInt(SMALL.length)];
            SimpleContainer inv = new SimpleContainer(80);
            List<String> stock = new ArrayList<>();
            int slot = 0;
            boolean rich = k > 6 && r.nextInt(3) > 0;
            for (String id : ids) {
               if (!rich && r.nextInt(3) > 0) continue;
               int n = rich ? 24 : 1 + r.nextInt(9), grade = r.nextInt(4) - 1;
               ItemStack st = new ItemStack(Assembly.item(id), Math.min(n, new ItemStack(Assembly.item(id)).getMaxStackSize()));
               if (id.equals(Kits.ENGINE) && grade >= 0) st.set(Machines.GRADE.get(), grade); else grade = -1;
               inv.setItem(slot++, st);
               stock.add(id.substring(11) + ":" + st.getCount() + ":" + grade);
            }
            boolean pays = r.nextInt(5) > 0, person = r.nextInt(6) > 0;
            long[] charged = {0};
            java.util.function.BiPredicate<Long, String> pay = (n, why) -> { if (pays) charged[0] += n; return pays; };
            Object hands = make.newInstance(server, inv, pay, person ? new UUID(3, 4) : null, "");
            Vehicle v = Assembly.claim(d, MOUNT, ME);
            Vehicle booster = big ? (Vehicle) call(menu, "anvil", v, MOUNT, ME) : v, ship = big ? (Vehicle) call(menu, "argosy", d, MOUNT, ME) : null;
            String item = "", stage = "", said = "";
            long shown = 0;
            switch (op) {
               case "order" -> {
                  item = ids.get(r.nextInt(ids.size()));
                  if (r.nextInt(3) > 0) item = big ? Big.ATLAS.get(r.nextInt(2)) : "indcomplex:" + new String[] {"rocket_engine", "fuel_tank", "payload_fairing"}[r.nextInt(3)];
                  stage = big ? r.nextBoolean() ? "ship" : "kit" : r.nextBoolean() ? "upper" : "kit";
                  Vehicle into = big ? stage.equals("ship") ? ship : booster : v != null ? v : (Vehicle) call(menu, "orNew", v, MOUNT, ME, type);
                  shown = Assembly.atlasPrice(item) * (int) call(menu, "missing", hands, into, item, big ? "kit" : stage) + (r.nextInt(6) == 0 ? 1 : 0);
                  said = (String) (big ? call(menu, "bigOrder", hands, d, MOUNT, into, booster, item, shown) : call(menu, "order", hands, d, MOUNT, ME, v, type, item, stage, shown));
               }
               case "deliver" -> said = (String) (big ? call(menu, "bigDeliver", hands, d, MOUNT, booster, ship) : call(menu, "deliver", hands, d, MOUNT, ME, v, type));
               case "build" -> said = (String) (big ? call(menu, "bigBuild", hands, d, booster, ship) : call(menu, "build", hands, d, v));
               case "load" -> said = (String) (big ? call(menu, "bigLoad", hands, d, booster) : call(menu, "load", hands, d, MOUNT, v));
               case "service" -> said = (String) (big ? call(menu, "bigService", hands, d, booster, ship) : call(menu, "service", hands, d, v));
               case "repair" -> said = (String) call(menu, "repair", hands, d, MOUNT, ME);
               case "bend" -> bend(d, base);
               case "finish" -> Assembly.finishDue(d, now + 1_000_000);
               case "fired" -> { for (Vehicle x : d.vehicles.values()) x.staticFired = true; }
               case "flown" -> {
                  for (Vehicle x : d.vehicles.values()) {
                     if (x.state != Vehicle.State.READY) continue;
                     x.state = Vehicle.State.NEEDS_SERVICE; x.flights++; x.goodLandings++; x.serviced = false; x.staticFired = false;
                     x.oxygen = 0; x.kerosene = 0; Big.setMethane(x, 0); x.upper = new ListTag(); x.upperBought = new CompoundTag();
                  }
               }
               case "apart" -> call(menu, "removeApart", d, call(menu, "apart", d, booster, ship), booster, ship);
               default -> {}
            }
            List<String> left = new ArrayList<>();
            for (int i = 0; i < slot; i++) left.add("" + inv.getItem(i).getCount());
            String apart = "";
            v = Assembly.find(d, MOUNT, ME);
            if (big && v != null) {
               ship = (Vehicle) call(menu, "argosy", d, MOUNT, ME);
               List<Vehicle> taken = (List<Vehicle>) call(menu, "apart", d, v, ship);
               long back = 0, atlas = 0, then = now + 3000;
               for (Vehicle x : taken) { back += AssemblyCost.unbuilt(x, then); atlas += Assembly.boughtValue(x); }
               apart = call(menu, "mask", taken, v, ship) + "," + call(menu, "buildCost", d, v, ship) + "," + AssemblyCost.confirm(back, AssemblyCost.lost(taken, then), atlas,
                  (boolean) call(menu, "onlyOne", d, taken, v, ship) ? Assembly.typeName(taken.get(0).type) : "");
            }
            rows.add(new Object[] {s, k, type, op, item.replace("indcomplex:", ""), stage, shown, String.join(";", stock), pays, person, said, charged[0], String.join(";", left), record(d, now), apart,
               Assembly.launchProblem(null, d, MOUNT, ME)});
         }
      }
      table("space_mounts.tsv", "session step type op item stage shown stock pays person said charged left rockets apart problem", rows);
   }

   // ------------------------------------------------------------------ jobs and pay
   static String offers(CompoundTag bag, String owner) throws Exception {
      List<String> l = new ArrayList<>();
      for (Tag t : (ListTag) call(cls(MONEY + "Offers"), "list", bag, owner)) {
         CompoundTag e = (CompoundTag) t;
         l.add(String.join("~", "" + e.getInt("id"), e.getString("kind"), e.getString("nation"), e.getString("customer"), e.getString("vehicle"), "" + e.getLong("fee"), "" + e.getLong("expended"),
            "" + e.getLong("propellant"), "" + e.getLong("pay"), e.getString("sat").replace("indcomplex:", ""), e.getString("state"), "" + e.getLong("day"), e.getString("supply")));
      }
      return String.join("|", l);
   }

   static void jobs() throws Exception {
      Class<?> c = cls(MONEY + "Offers");
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(23);
      String[][] all = {{"meridia", "Meridia"}, {"norhaven", "Norhaven"}, {"kestrel", "Kestrel"}, {"solvane", "Solvane"}, {"tarn", "Tarn"}};
      for (int k = 0; k < 120; k++) {
         CompoundTag bag = new CompoundTag();
         String owner = k % 4 == 0 ? "b:company_" + k : "p:" + new UUID(r.nextLong(), r.nextLong());
         int day = r.nextInt(500), count = 1 + r.nextInt(5);
         for (int step = 0; step < 8; step++) {
            day += r.nextInt(3) / 2;
            List<String[]> nations = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (String[] n : all) if (r.nextInt(4) > 0) { nations.add(n); names.add(n[0]); }
            if (r.nextInt(8) == 0) { nations.clear(); names.clear(); }
            int has = r.nextInt(16);
            call(c, "refresh", bag, owner, (long) day, nations, count);
            call(c, "heavy", bag, owner, (long) day, nations, (has & 1) != 0);
            call(c, "crew", bag, owner, (long) day, nations, "crew_orbit", (has & 2) != 0);
            call(c, "crew", bag, owner, (long) day, nations, "crew_moon", (has & 4) != 0);
            call(c, "crew", bag, owner, (long) day, nations, "moon_cargo", (has & 8) != 0);
            String list = offers(bag, owner);
            ListTag l = (ListTag) call(c, "list", bag, owner);
            int take = 0;
            CompoundTag held = (CompoundTag) call(c, "accepted", bag, owner);
            boolean counted = false;
            if (held != null && r.nextInt(2) == 0) call(c, "remove", bag, owner, take = held.getInt("id"));
            else if (held == null && !l.isEmpty() && r.nextInt(2) == 0) {
               CompoundTag o = (CompoundTag) l.get(r.nextInt(l.size()));
               take = o.getInt("id");
               counted = (boolean) call(c, "count", bag, "p:me", (long) day, 2);
               if (counted) o.putString("state", "ACCEPTED");
            }
            rows.add(new Object[] {k, step, owner, day, count, String.join(",", names), has, list, take, held != null, counted});
         }
      }
      table("space_offers.tsv", "case step owner day count nations has list take was_held counted", rows);
      rows = new ArrayList<>();
      c = cls(MONEY + "Ledger");
      for (int k = 0; k < 40; k++) {
         CompoundTag owed = new CompoundTag(), window = new CompoundTag();
         long now = 1_000_000_000L;
         for (int step = 0; step < 25; step++) {
            now += r.nextInt(1_500_000);
            String owner = r.nextBoolean() ? "b:one" : "p:one";
            long add = r.nextInt(3) == 0 ? 0 : r.nextInt(900_000);
            call(c, "add", owed, owner, add);
            long paid = (long) call(c, "take", owed, window, owner, "p:one", now, 1_000_000L);
            rows.add(new Object[] {k, step, now, owner, add, paid, call(c, "owed", owed, owner), call(c, "used", window, "p:one", now)});
         }
      }
      table("space_ledger.tsv", "case step now owner add paid owed used", rows);
   }
}
