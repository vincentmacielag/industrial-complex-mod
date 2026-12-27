package icportoracle;

import java.io.PrintWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.DoubleBinaryOperator;
import net.indcomplex.cargo.Place;
import net.indcomplex.cargo.Places;
import net.indcomplex.map.NationMap;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** The sea ways the original's Port Office finds, from many places on the nations map. Never shipped. */
@Mod("icportoracle")
public class PortOracle {
   public PortOracle() { NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PortOracle::started); }

   static void started(ServerStartedEvent e) {
      try { ways(); System.out.println("icportoracle ways ok"); }
      catch (Throwable t) { t.printStackTrace(); System.out.println("icportoracle ways FAILED " + t); }
      e.getServer().halt(false);
   }

   @SuppressWarnings("unchecked")
   static void ways() throws Exception {
      Class<?> route = Class.forName("net.indcomplex.cargo.port.SeaRoute"), module = Class.forName("net.indcomplex.cargo.port.PortModule");
      Method lanes = open(module.getDeclaredMethod("lanesByPort")), step = open(route.getDeclaredMethod("step", long.class)), done = open(route.getDeclaredMethod("done")),
         result = open(route.getDeclaredMethod("result")), problem = open(route.getDeclaredMethod("problem"));
      Constructor<?> make = route.getDeclaredConstructor(DoubleBinaryOperator.class, int.class, int.class, Map.class);
      make.setAccessible(true);
      Object targets = lanes.invoke(null);
      List<Place> ports = Places.of(Place.Type.PORT);
      Random r = new Random(11);
      Path out = Path.of("oracle");
      Files.createDirectories(out);
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(out.resolve("sea_own_ways.tsv")))) {
         w.println("start\tx\tz\tproblem\tport\tpoints\tlong\thash\tfirst");
         int id = 0;
         while (id < 24) {
            Place p = ports.get(r.nextInt(ports.size()));
            boolean far = id % 4 == 3;
            int x = far ? r.nextInt(30000) - 15000 : p.x() + r.nextInt(3000) - 1500, z = far ? r.nextInt(30000) - 15000 : p.z() + r.nextInt(3000) - 1500;
            if (NationMap.get().heightAt(x, z) >= 62) continue;
            Object way = make.newInstance((DoubleBinaryOperator) NationMap.get()::heightAt, x, z, targets);
            while (!(boolean) done.invoke(way)) step.invoke(way, 1_000_000_000L);
            Map<String, List<int[]>> found = (Map<String, List<int[]>>) result.invoke(way);
            if (found == null) w.println(id + "\t" + x + "\t" + z + "\t" + problem.invoke(way) + "\t\t0\t0\t0\t");
            else for (var e : found.entrySet()) {
               double len = 0;
               int hash = 0;
               StringBuilder first = new StringBuilder();
               List<int[]> l = e.getValue();
               for (int i = 0; i < l.size(); i++) {
                  int[] a = l.get(i);
                  if (i > 0) len += Math.hypot(a[0] - l.get(i - 1)[0], a[1] - l.get(i - 1)[1]);
                  hash = 31 * (31 * hash + a[0]) + a[1];
                  if (i < 8) first.append(i > 0 ? ";" : "").append(a[0]).append(',').append(a[1]);
               }
               w.println(id + "\t" + x + "\t" + z + "\t\t" + e.getKey() + "\t" + l.size() + "\t" + len + "\t" + hash + "\t" + first);
            }
            id++;
         }
      }
      Files.writeString(Path.of("written.txt"), "oracle/sea_own_ways.tsv\n");
   }

   static Method open(Method m) { m.setAccessible(true); return m; }
}
