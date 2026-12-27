package icdump;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.io.PrintWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** How the original finds the way of a road, how high it runs and what lies in its columns; writes ./oracle/road_*.tsv. Wants a normal world. */
@Mod("icroad")
public class RoadOracle {
   public RoadOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

   static void table(String name, String head, List<Object[]> rows) throws Exception {
      Files.createDirectories(Path.of("oracle"));
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("oracle", name + ".tsv")))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) w.print(String.join("\t", Arrays.stream(r).map(o -> o instanceof Boolean b ? (b ? "1" : "0") : String.valueOf(o)).toList()) + "\n");
      }
      System.out.println("ICROAD " + name + " rows " + rows.size());
   }

   static Class<?> roads(String inner) throws Exception { return Class.forName("net.indcomplex.factions.Roads" + inner); }

   static Method method(Class<?> c, String name, Class<?>... args) throws Exception {
      Method m = c.getDeclaredMethod(name, args);
      m.setAccessible(true);
      return m;
   }

   static Field field(Class<?> c, String name) throws Exception {
      Field f = c.getDeclaredField(name);
      f.setAccessible(true);
      return f;
   }

   void started(ServerStartedEvent e) {
      try {
         dump(e.getServer().overworld());
         System.out.println("ICROAD ok");
      } catch (Throwable t) {
         t.printStackTrace();
         System.out.println("ICROAD failed " + t);
      }
   }

   /** The noise heights the original has asked for since they were forgotten last: all a search needs. */
   @SuppressWarnings("unchecked")
   static Long2IntOpenHashMap asked(ServerLevel lv) throws Exception {
      Long2IntOpenHashMap[] all = ((Map<ServerLevel, Long2IntOpenHashMap[]>)field(ChunkGate.class, "CACHES").get(null)).get(lv);
      return all == null ? null : all[Heightmap.Types.OCEAN_FLOOR_WG.ordinal()];
   }

   @SuppressWarnings("unchecked")
   static void dump(ServerLevel lv) throws Exception {
      Class<?> r = roads(""), planner = roads("$Planner");
      Constructor<?> make = planner.getDeclaredConstructor(ServerLevel.class, int.class, int.class, int.class, int.class, double.class);
      make.setAccessible(true);
      Method step = method(planner, "step", long.class), raster = method(r, "raster", List.class), profile = method(r, "profile", ServerLevel.class, boolean.class);
      Method probe = method(r, "probe", ServerLevel.class, int.class, int.class), house = method(r, "house", ServerLevel.class, int.class, int.class), natural = method(r, "natural", ServerLevel.class, int.class, int.class);
      Method lamp = method(r, "lampSpot", int.class), surface = method(r, "surface", int.class, int.class);
      int sea = ChunkGate.sea(lv);
      // the ends, then the corners of kept land; the last ones have an end in kept land or are shut in
      int[][][] all = {
         {{3000, 2000, 3610, 2230}, {}},
         {{3000, 2000, 3610, 2230}, {3200, 1980, 3330, 2160}},
         {{-5200, 4100, -5150, 4800}, {}},
         {{6000, -7000, 5505, -7490}, {5700, -7300, 5790, -7180}},
         {{-9000, -3000, -8290, -3010}, {}},
         {{12000, 9000, 12500, 9400}, {11960, 8940, 12020, 9020, 12480, 9380, 12560, 9460}},
         {{-3000, -12000, -3500, -11600}, {-3060, -12060, -2940, -11940}},
         {{800, 800, 1300, 900}, {1000, -2000, 1040, 4000}}};
      List<Object[]> ways = new ArrayList<>(), kept = new ArrayList<>(), ground = new ArrayList<>(), routes = new ArrayList<>(), tiles = new ArrayList<>(), columns = new ArrayList<>(), tops = new ArrayList<>();
      List<BoundingBox> before = new ArrayList<>(Hooks.reservedAreas);
      // a search reads other heights where chunks are loaded, so the land is loaded after all of them
      Map<Integer, List<int[]>> laid = new LinkedHashMap<>();
      int road = 0;
      for (int[][] one : all) {
         int[] p = one[0], b = one[1];
         Hooks.reservedAreas.clear();
         for (int i = 0; i < b.length; i += 4) Hooks.reservedAreas.add(new BoundingBox(b[i], -64, b[i + 1], b[i + 2], 320, b[i + 3]));
         field(r, "A").set(null, new int[]{p[0], p[1]});
         field(r, "B").set(null, new int[]{p[2], p[3]});
         // as the original widens a search that found nothing
         for (double widen = 1.0; ; widen *= 1.8) {
            if (asked(lv) != null) asked(lv).clear();
            Object way = make.newInstance(lv, p[0], p[1], p[2], p[3], widen);
            while (!(Boolean)step.invoke(way, System.nanoTime() + 1_000_000_000L)) { }
            boolean failed = field(planner, "failed").getBoolean(way);
            List<int[]> found = (List<int[]>)field(planner, "result").get(way);
            ways.add(new Object[]{road, Double.doubleToRawLongBits(widen), p[0], p[1], p[2], p[3], sea, failed});
            for (int i = 0; i < b.length; i += 4) kept.add(new Object[]{road, b[i], b[i + 1], b[i + 2], b[i + 3]});
            for (int[] c : found) routes.add(new Object[]{road, c[0], c[1]});
            for (var h : asked(lv).long2IntEntrySet()) ground.add(new Object[]{road, (int)(h.getLongKey() >> 32), (int)h.getLongKey(), h.getIntValue()});
            boolean last = !failed || widen >= 3.5;
            if (last) laid.put(road, (List<int[]>)raster.invoke(null, found));
            road++;
            if (last) break;
         }
      }
      Hooks.reservedAreas.clear();
      Hooks.reservedAreas.addAll(before);
      for (var one : laid.entrySet()) lay(lv, r, one.getKey(), one.getValue(), sea, profile, probe, house, natural, lamp, tiles, columns);
      for (int x = -40; x < 40; x++) for (int z = -30; z < 30; z++) {
         int px = x * 37, pz = z * 53;
         tops.add(new Object[]{px, pz, BuiltInRegistries.BLOCK.getKey(((BlockState)surface.invoke(null, px, pz)).getBlock())});
      }
      ground.sort((x, y) -> Arrays.compare(new int[]{(int)x[0], (int)x[1], (int)x[2]}, new int[]{(int)y[0], (int)y[1], (int)y[2]}));
      table("road_ways", "road widen ax az bx bz sea failed", ways);
      table("road_kept", "road x0 z0 x1 z1", kept);
      table("road_ground", "road x z height", ground);
      table("road_routes", "road x z", routes);
      table("road_tiles", "road x z ground wet level lampx lampz", tiles);
      table("road_columns", "road x z level kind", columns);
      table("road_tops", "x z block", tops);
   }

   /** The levels and columns the original gives a road on the land as it stands there. Roads over ponds or with a wet end are left out: ours are planned from the land without ponds. */
   @SuppressWarnings("unchecked")
   static void lay(ServerLevel lv, Class<?> r, int road, List<int[]> t, int sea, Method profile, Method probe, Method house, Method natural, Method lamp, List<Object[]> tiles, List<Object[]> columns) throws Exception {
      for (int[] c : t) for (int dx = -16; dx <= 16; dx += 16) for (int dz = -16; dz <= 16; dz += 16) lv.getChunk((c[0] + dx) >> 4, (c[1] + dz) >> 4);
      field(r, "tiles").set(null, t);
      field(r, "profAt").setInt(null, 0);
      while (!(Boolean)profile.invoke(null, lv, false)) { }
      int n = t.size();
      int[] ground = new int[n], lev = (int[])field(r, "lev").get(null);
      boolean[] wet = (boolean[])field(r, "wetT").get(null);
      for (int i = 0; i < n; i++) {
         int x = t.get(i)[0], z = t.get(i)[1];
         int[] at = (int[])probe.invoke(null, lv, x, z);
         ground[i] = (Boolean)house.invoke(null, lv, x, z) ? (Integer)natural.invoke(null, lv, x, z) : at[0];
         if (wet[i] && at[1] + 1 != sea || !wet[i] && ground[i] + 1 < sea) { System.out.println("ICROAD road " + road + " crosses a pond or a hollow at " + x + " " + z); return; }
      }
      if (wet[0] || wet[n - 1]) { System.out.println("ICROAD road " + road + " has a wet end"); return; }
      for (int i = 0; i < n; i++) {
         int[] l = i % 24 == 12 && i > 4 && i < n - 4 ? (int[])lamp.invoke(null, i) : new int[]{0, 0};
         tiles.add(new Object[]{road, t.get(i)[0], t.get(i)[1], ground[i], wet[i], lev[i], l[0], l[1]});
      }
      for (List<int[]> c : (List<List<int[]>>)field(r, "cols").get(null)) for (int[] s : c) columns.add(new Object[]{road, s[0], s[1], s[2], s[3]});
   }
}
