package icdump;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.indcomplex.traffic.RoadNet;
import net.indcomplex.traffic.Route;
import net.indcomplex.traffic.Traffic;
import net.indcomplex.traffic.TrafficData;
import net.indcomplex.traffic.TrafficVehicle;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * The original's road map of the nations world, read from the server folder of SiteTour.java, and what drives on it.
 * Writes ./oracle/roads_*.tsv.
 */
@Mod("icroads")
public class RoadsOracle {
   public RoadsOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

   static void table(String name, String head, List<Object[]> rows) throws Exception {
      Files.createDirectories(Path.of("oracle"));
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("oracle", name + ".tsv")))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < r.length; i++) {
               Object v = r[i];
               b.append(i > 0 ? "\t" : "").append(v instanceof Double d ? Long.toString(Double.doubleToRawLongBits(d)) : v instanceof Float f ? Integer.toString(Float.floatToRawIntBits(f)) : v instanceof Boolean t ? (t ? "1" : "0") : String.valueOf(v));
            }
            w.print(b + "\n");
         }
      }
      System.out.println("ICROADS " + name + " rows " + rows.size());
   }

   static Field field(Class<?> c, String name) throws Exception { Field f = c.getDeclaredField(name); f.setAccessible(true); return f; }

   /** A way as numbers small enough for a table: its points summed with weights, and its ends. */
   static double mark(Route r) {
      double m = 0;
      int i = 0;
      for (double[] p : r.points()) { i++; m += p[0] * i + p[1] * 3 * i + p[2] * 7 * i; }
      return m;
   }

   void started(ServerStartedEvent e) {
      try {
         ServerLevel lv = e.getServer().overworld();
         CompoundTag tag = NbtIo.readCompressed(Path.of(System.getProperty("user.home"), "dev/indcomplex/orig38-sitetour/nations/data/indcomplex_roadnet.dat"), NbtAccounter.unlimitedHeap()).getCompound("data");
         RoadNet net = RoadNet.load(tag, e.getServer().registryAccess());
         System.out.println("ICROADS roads " + net.roads.size() + " metres " + net.totalLength());
         List<Object[]> links = new ArrayList<>(), near = new ArrayList<>(), ways = new ArrayList<>(), routes = new ArrayList<>(), aheads = new ArrayList<>(), cars = new ArrayList<>(), convoys = new ArrayList<>();
         for (RoadNet.Road r : net.roads) {
            int k = 0;
            for (RoadNet.Link l : net.links(r)) links.add(new Object[]{r.id, k++, l.d(), l.other(), l.otherD(), l.gap()});
         }
         Random rnd = new Random(5);
         List<double[]> spots = new ArrayList<>();
         for (int i = 0; i < 300; i++) {
            RoadNet.Road r = net.roads.get(rnd.nextInt(net.roads.size()));
            double[] p = new double[3];
            r.at(rnd.nextDouble() * r.len, p);
            double x = p[0] + rnd.nextInt(121) - 60, z = p[2] + rnd.nextInt(121) - 60;
            spots.add(new double[]{x, z});
            double far = 10 + rnd.nextInt(60);
            RoadNet.Hit h = net.nearest(x, z, far);
            near.add(new Object[]{x, z, far, h == null ? -1 : h.road(), h == null ? 0.0 : h.d(), h == null ? 0.0 : h.dist(), h == null ? 0.0 : h.y()});
            float yaw = rnd.nextInt(360) - 180;
            BlockPos a = net.ahead(x, z, yaw, 80);
            aheads.add(new Object[]{x, z, yaw, a != null, a == null ? 0 : a.getX(), a == null ? 0 : a.getY(), a == null ? 0 : a.getZ()});
         }
         for (int i = 0; i < 200; i++) {
            RoadNet.Road r = net.roads.get(rnd.nextInt(net.roads.size()));
            double d = rnd.nextDouble() * r.len;
            int dir = rnd.nextBoolean() ? 1 : -1;
            Random own = new Random(i);
            Route w = net.wander(r, d, dir, 450, own);
            ways.add(new Object[]{i, r.id, d, dir > 0, w.n, w.len, mark(w), own.nextInt(1000000)});
         }
         for (int i = 0; i < 160; i++) {
            double[] a = spots.get(rnd.nextInt(spots.size())), b = spots.get(rnd.nextInt(spots.size()));
            if (i % 4 != 0) {
               // most of them between roads that meet, up to six turns apart
               RoadNet.Road from = net.roads.get(rnd.nextInt(net.roads.size()));
               for (int tries = 0; tries < 400 && net.links(from).isEmpty(); tries++) from = net.roads.get(rnd.nextInt(net.roads.size()));
               RoadNet.Road to = from;
               for (int hop = 1 + rnd.nextInt(6); hop > 0 && !net.links(to).isEmpty(); hop--) to = net.roads.get(net.links(to).get(rnd.nextInt(net.links(to).size())).other());
               double[] p = new double[3], q = new double[3];
               from.at(rnd.nextDouble() * from.len, p);
               to.at(rnd.nextDouble() * to.len, q);
               a = new double[]{p[0] + rnd.nextInt(41) - 20, p[2] + rnd.nextInt(41) - 20};
               b = new double[]{q[0] + rnd.nextInt(41) - 20, q[2] + rnd.nextInt(41) - 20};
            }
            Route w = net.route(a[0], a[1], b[0], b[1], 120);
            routes.add(new Object[]{a[0], a[1], b[0], b[1], w != null, w == null ? 0 : w.n, w == null ? 0.0 : w.len, w == null ? 0.0 : mark(w)});
         }
         // cars that nobody is in the way of, on the server's own road map
         RoadNet live = RoadNet.get(lv);
         live.roads.clear();
         Method index = RoadNet.class.getDeclaredMethod("indexRoad", RoadNet.Road.class);
         index.setAccessible(true);
         field(RoadNet.class, "linksDirty").set(live, true);
         for (RoadNet.Road r : net.roads) { live.roads.add(r); index.invoke(live, r); }
         Random shared = (Random) field(TrafficData.class, "RNG").get(null);
         Method drive = TrafficVehicle.class.getDeclaredMethod("freeTick", ServerLevel.class), place = TrafficVehicle.class.getDeclaredMethod("place", boolean.class);
         drive.setAccessible(true);
         place.setAccessible(true);
         Field way = field(TrafficVehicle.class, "route"), s = field(TrafficVehicle.class, "s"), speed = field(TrafficVehicle.class, "speed"), personal = field(TrafficVehicle.class, "personal"),
            gap = field(TrafficVehicle.class, "gap"), living = field(TrafficVehicle.class, "gapIsLiving"), flee = field(TrafficVehicle.class, "fleeTicks"), hornCd = field(TrafficVehicle.class, "hornCd"),
            age = field(TrafficVehicle.class, "age"), blocked = field(TrafficVehicle.class, "blocked");
         for (int c = 0; c < 8; c++) {
            RoadNet.Road r = net.roads.get(c == 0 ? 5 : c == 1 ? 7 : rnd.nextInt(net.roads.size()));
            double d = r.len * rnd.nextDouble(), own = rnd.nextDouble();
            int dir = rnd.nextBoolean() ? 1 : -1;
            TrafficVehicle v = new TrafficVehicle(Traffic.TYPES[c].get(), lv, c);
            Route w = live.wander(r, d, dir, 450, new Random(100 + c));
            way.set(v, w); s.set(v, 0.0); personal.set(v, 0.92 + own * 0.16);
            shared.setSeed(500 + c);
            place.invoke(v, true);
            v.setYRot(w.yaw(0));
            for (int t = 0; t < 2400; t++) {
               age.set(v, 1); // never the tick in which it looks around
               boolean held = t >= 600 && t < 1200 && c % 2 == 0;
               gap.set(v, held ? Math.max(1.0, 40.0 - (t - 600) * 0.5) : 999.0);
               living.set(v, held);
               if (hornCd.getInt(v) > 0) hornCd.set(v, hornCd.getInt(v) - 1);
               flee.set(v, t >= 1500 && t < 1700 ? 5 : 0);
               drive.invoke(v, lv);
               if (v.isRemoved()) { cars.add(new Object[]{c, r.id, d, dir > 0, own, t, true, 0.0, 0.0, 0.0, 0.0, 0.0, 0f, 0}); break; }
               if (t % 20 == 0 || t > 2395) cars.add(new Object[]{c, r.id, d, dir > 0, own, t, false, s.getDouble(v), speed.getDouble(v), v.getX(), v.getY(), v.getZ(), v.getYRot(), blocked.getInt(v)});
            }
         }
         // convoys without raiders, seen and unseen
         TrafficData data = TrafficData.get(lv);
         for (int c = 0; c < 4; c++) {
            RoadNet.Road r = net.roads.get(c < 2 ? 5 + c * 2 : rnd.nextInt(net.roads.size()));
            TrafficData.Convoy k = new TrafficData.Convoy();
            Route w = new Route();
            RoadNet.append(w, r, 0, r.len);
            k.id = c + 1; k.nation = "ostrand"; k.route = w; k.s = 4; k.test = true; k.kind = new int[]{7, 6, 6}; k.hp = new float[]{260, 140, 140}; k.ambushS = -1;
            int dt = c % 2 == 0 ? 1 : 20;
            for (int t = 0; t < 300 && k.s < w.len - 40; t++) {
               k.gapT = lv.getGameTime();
               k.gap = t > 100 && t < 160 ? 5 + (t - 100) * 0.4 : 999;
               data.tickConvoy(lv, k, dt);
               convoys.add(new Object[]{c, r.id, dt, t, k.gap, k.s, k.speed});
            }
         }
         table("roads_links", "road nr d other other_d gap", links);
         table("roads_near", "x z far road d dist y", near);
         table("roads_ahead", "x z yaw found bx by bz", aheads);
         table("roads_ways", "seed road d up points length mark after", ways);
         table("roads_routes", "x1 z1 x2 z2 found points length mark", routes);
         table("roads_cars", "kind road d up own tick gone s speed x y z yaw blocked", cars);
         table("roads_convoys", "convoy road ticks tick gap s speed", convoys);
         System.out.println("ICROADS ok");
      } catch (Throwable x) {
         x.printStackTrace();
         System.out.println("ICROADS failed " + x);
      }
   }
}
