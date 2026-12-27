package icdump;

import com.mojang.authlib.GameProfile;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.indcomplex.bigrides.LocoDrive;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.rail.RailNet;
import net.indcomplex.rail.Timetable;
import net.indcomplex.rail.Track;
import net.indcomplex.rail.TrainManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Expected railway tables from the original mod itself on the VPS; writes ./oracle/rail_*.tsv. Wants a normal world. */
@Mod("icrail")
public class RailOracle {
   public RailOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

   /** Doubles and floats go out as their raw bits, as numbers. */
   static String cell(Object o) {
      if (o instanceof Double d) return Long.toString(Double.doubleToRawLongBits(d));
      if (o instanceof Float f) return Long.toString(Float.floatToRawIntBits(f) & 0xffffffffL);
      if (o instanceof Boolean b) return b ? "1" : "0";
      return String.valueOf(o);
   }

   static void table(String name, String head, List<Object[]> rows) throws Exception {
      Files.createDirectories(Path.of("oracle"));
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("oracle", name + ".tsv")))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < r.length; i++) {
               if (i > 0) b.append('\t');
               b.append(cell(r[i]));
            }
            w.print(b + "\n");
         }
      }
      System.out.println("ICRAIL " + name + " rows " + rows.size());
   }

   static Method method(Class<?> c, String name, Class<?>... args) throws Exception {
      Method m = c.getDeclaredMethod(name, args);
      m.setAccessible(true);
      return m;
   }

   static Object get(Object from, String name) throws Exception {
      Field f = from.getClass().getDeclaredField(name);
      f.setAccessible(true);
      return f.get(from);
   }

   void started(ServerStartedEvent e) {
      try {
         ServerLevel lv = e.getServer().overworld();
         polylines();
         profiles(lv);
         tables();
         clocks(lv);
         boards(lv);
         driving(lv);
         System.out.println("ICRAIL ok");
      } catch (Throwable t) {
         t.printStackTrace();
         System.out.println("ICRAIL failed " + t);
      }
   }

   static List<double[]> points(double... v) {
      List<double[]> out = new ArrayList<>();
      for (int i = 0; i < v.length; i += 2) out.add(new double[]{v[i], v[i + 1]});
      return out;
   }

   static void polylines() throws Exception {
      Object[][] all = {
         {80.0, points(0, 0, 200, 0)},
         {80.0, points(0, 0, 200, 0, 200, 200)},
         {80.0, points(10.5, -3.25, 160, 40, 220, 190, 90, 260)},
         {30.0, points(0, 0, 50, 0, 60, 30, 20, 80, -60, 70)},
         {80.0, points(0, 0, 100, 0.5, 200, 0.9, 300, 60)},
         {80.0, points(-40, 12, -90, 80, -200, 100, -210, 220, -330, 230.75)}};
      List<Object[]> in = new ArrayList<>(), out = new ArrayList<>();
      for (int k = 0; k < all.length; k++) {
         double r = (Double)all[k][0];
         @SuppressWarnings("unchecked") List<double[]> p = (List<double[]>)all[k][1];
         for (double[] c : p) in.add(new Object[]{k, r, c[0], c[1]});
         Track t = Track.fromPolyline(p, r);
         for (int i = 0; i < t.n; i++) out.add(new Object[]{k, t.x[i], t.z[i]});
      }
      table("rail_corners", "line radius x z", in);
      table("rail_curves", "line x z", out);
   }

   static void profiles(ServerLevel lv) throws Exception {
      Method compute = method(Class.forName("net.indcomplex.rail.Profile"), "compute", ServerLevel.class, Track.class, int.class, int.class);
      List<Object[]> out = new ArrayList<>();
      int none = Integer.MIN_VALUE, k = 0;
      Object[][] all = {
         {points(0, 0, 420, 90, 900, 60), none, none},
         {points(0, 0, 420, 90, 900, 60), 70, none},
         {points(-700, 300, -300, 900, 200, 1300), none, 66},
         {points(1500, -900, 2300, -1000), 80, 68},
         {points(-2500, 100, -2500, 1300), none, none},
         {points(40, 40, 240, 80), none, none}};
      for (Object[] a : all) {
         @SuppressWarnings("unchecked") List<double[]> p = (List<double[]>)a[0];
         Track t = Track.fromPolyline(p, 80);
         int[] ground = new int[t.n];
         for (int i = 0; i < t.n; i++)
            ground[i] = ChunkGate.height(lv, Heightmap.Types.OCEAN_FLOOR_WG, (int)Math.floor(t.x[i]), (int)Math.floor(t.z[i]));
         int[] top = (int[])compute.invoke(null, lv, t, a[1], a[2]);
         for (int i = 0; i < t.n; i++)
            out.add(new Object[]{k, ChunkGate.sea(lv), a[1].equals(none) ? "" : a[1], a[2].equals(none) ? "" : a[2], ground[i], t.y[i], t.type[i], top[i]});
         k++;
      }
      table("rail_profile", "line sea pin_a pin_b ground y flag top", out);
   }

   static Track track() {
      int n = 300;
      float[] x = new float[n], y = new float[n], z = new float[n];
      for (int i = 0; i < n; i++) {
         x[i] = (float)(10.0 * Math.sin(i * 0.04) + 0.02 * i);
         y[i] = (float)(i * 0.02 + 0.5 * Math.sin(i * 0.07));
         z[i] = i;
      }
      return new Track(x, y, z, new byte[n]);
   }

   static Track straight(int n) {
      float[] x = new float[n], y = new float[n], z = new float[n];
      for (int i = 0; i < n; i++) { x[i] = i; y[i] = 64; }
      return new Track(x, y, z, new byte[n]);
   }

   static RailNet net(int id, Track t, double vmax, double a, double b) {
      RailNet n = new RailNet();
      RailNet.Line l = new RailNet.Line();
      l.id = id; l.name = "Test"; l.stA = 101; l.stB = 102; l.track = t; l.built = true; l.vmax = vmax;
      n.lines.put(id, l);
      RailNet.Station sa = new RailNet.Station(), sb = new RailNet.Station();
      sa.id = 101; sa.s = a; sa.line = id; sa.name = "West";
      sb.id = 102; sb.s = b; sb.line = id; sb.name = "East"; sb.endB = true;
      n.stations.put(101, sa);
      n.stations.put(102, sb);
      return n;
   }

   static void tables() throws Exception {
      Method ensure = method(Timetable.class, "ensure", RailNet.class, RailNet.Line.class);
      Method run = method(Timetable.class, "simRun", Track.class, double.class, double.class, int.class, double.class, double.class);
      Method next = method(Timetable.class, "next", RailNet.Line.class, boolean.class, double.class);
      List<Object[]> made = new ArrayList<>(), runs = new ArrayList<>(), slots = new ArrayList<>(), leave = new ArrayList<>();
      double[][] all = {{1, 300, 26, 0, 280}, {2, 300, 18, 21.5, 270.25}, {3, 1500, 26, 100, 1400}, {4, 4000, 26, 90, 3910}, {7, 9000, 22, 90, 8910}, {8, 20000, 26, 90, 19910}};
      for (double[] a : all) {
         Track t = a[1] == 300 ? track() : straight((int)a[1]);
         RailNet n = net((int)a[0], t, a[2], a[3], a[4]);
         RailNet.Line l = n.lines.get((int)a[0]);
         ensure.invoke(null, n, l);
         made.add(new Object[]{l.id, t.n, a[2], a[3], a[4], l.ttRun, l.ttCycle, l.ttK, l.ttT0, l.ttFreight});
         for (double len : new double[]{20.5, 147.1}) {
            runs.add(new Object[]{t.n, a[2], a[3], a[4], len, run.invoke(null, t, a[3], a[4], 1, len, a[2])});
            runs.add(new Object[]{t.n, a[2], a[4], a[3], len, run.invoke(null, t, a[4], a[3], -1, len, a[2])});
         }
         for (int end = 0; end < 2; end++) {
            for (int k = 0; k < Math.min(33, l.ttK + 1); k++) leave.add(new Object[]{l.id, end == 0, k, Timetable.depMin(l, end == 0, k), Timetable.isFreight(l, k)});
            for (double now = 0; now < 1440; now += 83.37) {
               Object x = next.invoke(null, l, end == 0, now);
               Method k = method(x.getClass(), "k"), off = method(x.getClass(), "off");
               slots.add(new Object[]{l.id, end == 0, now, k.invoke(x), off.invoke(x)});
            }
         }
      }
      table("rail_timetable", "line points vmax a b run cycle trips first freight", made);
      table("rail_run", "points vmax from to long seconds", runs);
      table("rail_leaves", "line at_a trip minute freight", leave);
      table("rail_next", "line at_a now trip off", slots);
   }

   static void clocks(ServerLevel lv) throws Exception {
      List<Object[]> out = new ArrayList<>();
      long before = lv.getDayTime();
      for (long t : new long[]{0, 1, 6000, 17999, 18000, 23999, 24000, 100001, 7654321, -5}) {
         lv.setDayTime(t);
         out.add(new Object[]{t, Timetable.clock(lv), Timetable.abs(lv), Timetable.fmt(Timetable.clock(lv))});
      }
      lv.setDayTime(before);
      table("rail_clock", "day_time clock minutes text", out);
   }

   /** What the departure board says, for a train at either end or between them. */
   static void boards(ServerLevel lv) throws Exception {
      List<Object[]> out = new ArrayList<>();
      long before = lv.getDayTime();
      RailNet n = net(3, straight(1500), 26, 100, 1400);
      RailNet.TrainRec r = new RailNet.TrainRec();
      r.id = 9; r.line = 3; r.cars = TrainManager.CONSIST.clone();
      n.trains.put(9, r);
      double[][] trains = {{RailNet.DWELL, 1, 100, 0}, {RailNet.DWELL, -1, 1400, 0}, {RailNet.RUN, 1, 400, 20}, {RailNet.RUN, -1, 900, 12}, {RailNet.HELD, 1, 1300, 0}, {RailNet.DISABLED, -1, 180, 0}};
      for (int k = 0; k < trains.length; k++) {
         r.state = (int)trains[k][0]; r.dir = (int)trains[k][1]; r.sc = trains[k][2]; r.v = trains[k][3];
         for (long t = 0; t < 24000; t += 613) {
            lv.setDayTime(t);
            for (int end = 101; end <= 102; end++) {
               int i = 0;
               for (Timetable.Row w : Timetable.rows(lv, n, n.stations.get(end), 3))
                  out.add(new Object[]{r.state, r.dir, r.sc, r.v, t, end == 101, i++, w.k(), w.minute(), w.status(), w.colour(), w.offMin(), w.freight()});
            }
         }
      }
      lv.setDayTime(before);
      table("rail_board", "state dir s v day_time at_a row trip minute status colour off freight", out);
   }

   /** A whole leg with somebody at the throttle, who asks for too much at the end. */
   static void driving(ServerLevel lv) throws Exception {
      Method seat = method(LocoDrive.class, "seatForCheck", RailNet.TrainRec.class, ServerPlayer.class, long.class);
      Field runs = LocoDrive.class.getDeclaredField("RUNS");
      runs.setAccessible(true);
      List<Object[]> out = new ArrayList<>();
      String[] names = {"steady", "coast", "rough"};
      for (int k = 0; k < names.length; k++) {
         RailNet n = net(3, straight(900), 26, 100, 800);
         RailNet.Line l = n.lines.get(3);
         RailNet.TrainRec r = new RailNet.TrainRec();
         r.id = 40 + k; r.line = 3; r.cars = TrainManager.CONSIST.clone(); r.state = RailNet.RUN; r.sc = 100; r.timer = 1.0e7;
         FakePlayer p = new FakePlayer(lv, new GameProfile(new UUID(7, k), "driver" + k));
         seat.invoke(null, r, p, 0L);
         for (int tick = 0; tick < 1600 && r.state == RailNet.RUN; tick++) {
            p.zza = switch (names[k]) {
               case "steady" -> tick < 60 ? 1 : 0;
               case "coast" -> tick < 20 ? 1 : tick > 300 && tick < 320 ? -1 : tick > 700 && tick < 720 ? 1 : 0;
               default -> tick % 400 < 200 ? 1 : -1;
            };
            // the original looks at the keys before it moves the train
            TrainManager.checkSim(lv, n, l, r, tick);
            Object run = ((Map<?, ?>)runs.get(null)).get(r.id);
            // on arrival the throttle is shut and the trip forgotten
            out.add(new Object[]{names[k], tick, p.zza > 0 ? 1 : p.zza < 0 ? -1 : 0, run == null ? "" : get(run, "notch"), r.sc, r.v, r.state,
               run == null ? "" : get(run, "driven"), run == null ? "" : get(run, "penalty")});
         }
      }
      LocoDrive.forget();
      table("rail_drive", "run tick key notch s v state driven penalty", out);
   }
}
