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
import java.util.TreeSet;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.rail.RailNet;
import net.indcomplex.rail.Track;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** How the original finds the way of a new line and builds it and its stations; writes ./oracle/line_*.tsv. Wants a normal world. */
@Mod("icline")
public class LineOracle {
   public LineOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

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
         for (Object[] r : rows) w.print(String.join("\t", Arrays.stream(r).map(LineOracle::cell).toList()) + "\n");
      }
      System.out.println("ICLINE " + name + " rows " + rows.size());
   }

   static Class<?> rail(String name) throws Exception { return Class.forName("net.indcomplex.rail." + name); }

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
         lv.setDayTime(6000);
         ways(lv);
         works(lv);
         System.out.println("ICLINE ok");
      } catch (Throwable t) {
         t.printStackTrace();
         System.out.println("ICLINE failed " + t);
      }
   }

   /** The noise heights the original has asked for since they were forgotten last: all a search needs. */
   @SuppressWarnings("unchecked")
   static Long2IntOpenHashMap asked(ServerLevel lv) throws Exception {
      Field f = ChunkGate.class.getDeclaredField("CACHES");
      f.setAccessible(true);
      Long2IntOpenHashMap[] all = ((Map<ServerLevel, Long2IntOpenHashMap[]>)f.get(null)).get(lv);
      return all == null ? null : all[Heightmap.Types.OCEAN_FLOOR_WG.ordinal()];
   }

   @SuppressWarnings("unchecked")
   static void ways(ServerLevel lv) throws Exception {
      Constructor<?> make = rail("Planner").getDeclaredConstructor(ServerLevel.class, int.class, int.class, int.class, int.class, List.class, List.class);
      make.setAccessible(true);
      Method step = method(rail("Planner"), "step", long.class), finish = method(rail("Planner"), "finish"), measure = method(rail("Planner"), "measure", List.class);
      Method relax = method(rail("LineJob"), "relax", List.class);
      // the ends, then the corners of land that is kept, then points of another line
      int[][][] all = {
         {{3000, 2000, 4210, 2330}, {}, {}},
         {{3000, 2000, 4210, 2330}, {3500, 2050, 3700, 2260}, {}},
         {{-5200, 4100, -5150, 5300}, {}, {-5600, 4700, -5300, 4700}},
         {{6000, -7000, 5105, -7990}, {5500, -7600, 5620, -7480, 5700, -7400, 5760, -7000}, {}},
         {{-9000, -3000, -7490, -3010}, {}, {}},
         {{12000, 9000, 12600, 9700}, {12100, 8700, 12160, 9900, 12000, 9200, 12800, 9260}, {}},
         {{-3000, -12000, -3700, -11400}, {}, {}}};
      List<Object[]> in = new ArrayList<>(), kept = new ArrayList<>(), ground = new ArrayList<>(), out = new ArrayList<>(), ends = new ArrayList<>();
      for (int k = 0; k < all.length; k++) {
         int[] p = all[k][0], b = all[k][1], o = all[k][2];
         List<BoundingBox> avoid = new ArrayList<>();
         for (int i = 0; i < b.length; i += 4) {
            avoid.add(new BoundingBox(b[i], -64, b[i + 1], b[i + 2], 320, b[i + 3]));
            kept.add(new Object[]{k, "land", b[i], b[i + 1], b[i + 2], b[i + 3]});
         }
         List<int[]> others = new ArrayList<>();
         for (int i = 0; i < o.length; i += 4)
            for (int x = o[i]; x <= o[i + 2]; x += 8) {
               others.add(new int[]{x, o[i + 1]});
               kept.add(new Object[]{k, "line", x, o[i + 1], x, o[i + 1]});
            }
         if (asked(lv) != null) asked(lv).clear();
         Object way = make.newInstance(lv, p[0], p[1], p[2], p[3], avoid, others);
         while (!(Boolean)step.invoke(way, System.nanoTime() + 1_000_000_000L)) { }
         finish.invoke(way);
         in.add(new Object[]{k, p[0], p[1], p[2], p[3], ChunkGate.sea(lv)});
         List<double[]> found = (List<double[]>)get(way, "result");
         for (double[] c : found) out.add(new Object[]{k, "way", c[0], c[1]});
         // as LineJob puts the stations before and after it
         List<double[]> whole = new ArrayList<>();
         for (int i : new int[]{-180, -90, 0}) whole.add(new double[]{p[0] + i + 0.5, p[1] + 0.5});
         for (int i = 1; i < found.size() - 1; i++) whole.add(found.get(i));
         for (int i : new int[]{0, -90, -180}) whole.add(new double[]{p[2] + i + 0.5, p[3] + 0.5});
         List<double[]> eased = (List<double[]>)relax.invoke(null, whole);
         for (double[] c : eased) out.add(new Object[]{k, "eased", c[0], c[1]});
         measure.invoke(way, eased);
         ends.add(new Object[]{k, get(way, "failed"), get(way, "wetFrac"), get(way, "wetRun")});
         for (var h : asked(lv).long2IntEntrySet()) ground.add(new Object[]{k, (int)(h.getLongKey() >> 32), (int)h.getLongKey(), h.getIntValue()});
      }
      ground.sort((x, y) -> Arrays.compare(new int[]{(int)x[0], (int)x[1], (int)x[2]}, new int[]{(int)y[0], (int)y[1], (int)y[2]}));
      table("line_ways", "line ax az bx bz sea", in);
      table("line_kept", "line what x0 z0 x1 z1", kept);
      table("line_ground", "line x z height", ground);
      table("line_routes", "line what x z", out);
      table("line_water", "line failed part longest", ends);
   }

   // ---- blocks ----

   /** What each number of a column stands for: name, kind, whether it stops a body. */
   static final Map<List<Object>, Integer> STATES = new LinkedHashMap<>();

   static final Map<BlockState, Integer> KNOWN = new java.util.HashMap<>();

   /** Blocks of the wild count as one when the builders see no difference between them; everything else goes by its name. */
   static int number(BlockState s) {
      return KNOWN.computeIfAbsent(s, k -> {
         String what = s.isAir() ? "air" : s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) ? "tree" : s.canBeReplaced() ? "loose" : road(s) ? "road" : "other";
         boolean stops = Heightmap.Types.OCEAN_FLOOR.isOpaque().test(s);
         String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
         boolean wild = s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(BlockTags.BASE_STONE_OVERWORLD) || id.endsWith("_ore") || s.canBeReplaced() && !s.isAir() || s.is(BlockTags.FLOWERS) || id.contains("mushroom");
         return STATES.computeIfAbsent(List.of(wild ? "wild " + what + (stops ? "" : " open") : name(s), what, stops), l -> STATES.size());
      });
   }

   static <T extends Comparable<T>> String value(BlockState s, Property<T> p) { return p.getName(s.getValue(p)); }

   /** The block's name with the properties that are not as usual. */
   static String name(BlockState s) {
      List<String> odd = new ArrayList<>();
      for (Property<?> p : s.getProperties()) if (!s.getValue(p).equals(s.getBlock().defaultBlockState().getValue(p))) odd.add(p.getName() + "=" + value(s, p));
      return BuiltInRegistries.BLOCK.getKey(s.getBlock()) + (odd.isEmpty() ? "" : "[" + String.join(",", odd) + "]");
   }

   /** A column from below up: how many of which state. */
   static String column(ServerLevel lv, int x, int z, int y0, int y1) {
      StringBuilder b = new StringBuilder();
      BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
      int run = 0, last = -1;
      for (int y = y0; y <= y1; y++) {
         int s = y == y1 ? -1 : number(lv.getBlockState(at.set(x, y, z)));
         if (s != last && run > 0) { b.append(b.isEmpty() ? "" : " ").append(last).append('*').append(run); run = 0; }
         last = s;
         run++;
      }
      return b.toString();
   }

   interface Work { void run() throws Exception; }

   static final List<Object[]> COLUMNS = new ArrayList<>(), SITES = new ArrayList<>();

   /** Notes the land in some columns, builds, and notes what became of it; `gone` columns outside the build tell when it reached too far. */
   static void watch(ServerLevel lv, int site, TreeSet<Long> where, int y0, int y1, Work work) throws Exception {
      for (long k : where) lv.getChunk((int)(k >> 32) >> 4, (int)k >> 4);
      Map<Long, String> before = new LinkedHashMap<>();
      for (long k : where) before.put(k, column(lv, (int)(k >> 32), (int)k, y0, y1));
      work.run();
      for (long k : where) {
         String now = column(lv, (int)(k >> 32), (int)k, y0, y1);
         COLUMNS.add(new Object[]{site, (int)(k >> 32), (int)k, before.get(k), now.equals(before.get(k)) ? "" : now});
      }
      SITES.add(new Object[]{site, y0});
   }

   static long key(int x, int z) { return ((long)x << 32) | (z & 0xffffffffL); }

   static List<double[]> points(double... v) {
      List<double[]> out = new ArrayList<>();
      for (int i = 0; i < v.length; i += 2) out.add(new double[]{v[i], v[i + 1]});
      return out;
   }

   static Track part(Track t, int from, int n) {
      return new Track(Arrays.copyOfRange(t.x, from, from + n), Arrays.copyOfRange(t.y, from, from + n), Arrays.copyOfRange(t.z, from, from + n), Arrays.copyOfRange(t.type, from, from + n));
   }

   static void works(ServerLevel lv) throws Exception {
      Method compute = method(rail("Profile"), "compute", ServerLevel.class, Track.class, int.class, int.class);
      Track[] lines = {Track.fromPolyline(points(0, 0, 420, 90, 900, 60), 80), Track.fromPolyline(points(-700, 300, -300, 900, 200, 1300), 80),
         Track.fromPolyline(points(-2500, 100, -2500, 1300), 80), Track.fromPolyline(points(1500, -900, 2300, -1000), 80)};
      List<Object[]> tracks = new ArrayList<>(), crossings = new ArrayList<>(), stations = new ArrayList<>();
      int site = 0;
      // the first stretch of every kind on each line: half before it begins and half on it
      for (Track t : lines) {
         compute.invoke(null, lv, t, Integer.MIN_VALUE, Integer.MIN_VALUE);
         for (int kind = 0; kind < 3; kind++) {
            int at = -1;
            for (int i = 200; i + 60 < t.n && at < 0; i++) if (t.type[i] == kind && (kind == 0 || t.type[i - 1] != kind)) at = i;
            if (at < 0) continue;
            Track p = part(t, at - (kind == 0 ? 0 : 20), 56);
            line(lv, site++, p, kind == 0, tracks, crossings);
         }
      }
      int[][] ends = {{3400, 3400, 1, 0, 1}, {-3300, 3500, 0, -1, 1}, {3500, -3600, -1, 0, -1}};
      Constructor<?> make = rail("StationBuilder").getDeclaredConstructor(ServerLevel.class, RailNet.Station.class, int.class);
      make.setAccessible(true);
      Method step = method(rail("StationBuilder"), "step");
      for (int[] s : ends) {
         RailNet.Station st = new RailNet.Station();
         st.id = 900 + site; st.name = "Test"; st.x = s[0]; st.z = s[1]; st.ux = s[2]; st.uz = s[3]; st.side = s[4];
         st.y = lv.getChunk(st.x >> 4, st.z >> 4).getHeight(Heightmap.Types.OCEAN_FLOOR, st.x & 15, st.z & 15) + 2;
         Object b = make.newInstance(lv, st, st.y);
         BoundingBox box = (BoundingBox)get(b, "box");
         TreeSet<Long> where = new TreeSet<>();
         for (int x = box.minX() - 1; x <= box.maxX() + 1; x++) for (int z = box.minZ() - 1; z <= box.maxZ() + 1; z++) where.add(key(x, z));
         for (int x = box.minX() - 20; x <= box.maxX() + 20; x += 16) for (int z = box.minZ() - 20; z <= box.maxZ() + 20; z += 16) lv.getChunk(x >> 4, z >> 4);
         watch(lv, site, where, st.y - 45, st.y + 45, () -> { int guard = 0; while (!(Boolean)step.invoke(b)) if (guard++ > 9000) throw new IllegalStateException("station never done"); });
         stations.add(new Object[]{site++, st.x, st.y, st.z, st.ux, st.uz, st.side});
      }
      List<Object[]> names = new ArrayList<>();
      STATES.forEach((s, k) -> names.add(new Object[]{k, s.get(0), s.get(1), s.get(2)}));
      table("line_blocks", "number name what stops", names);
      table("line_sites", "site low", SITES);
      table("line_columns", "site x z before after", COLUMNS);
      table("line_tracks", "site x y z flag", tracks);
      table("line_crossings", "site at x y z", crossings);
      table("line_stations", "site x y z ux uz side", stations);
   }

   static boolean road(BlockState s) throws RuntimeException {
      try { return (Boolean)method(rail("LineBuilder"), "road", BlockState.class).invoke(null, s); } catch (Exception e) { throw new RuntimeException(e); }
   }

   static void line(ServerLevel lv, int site, Track p, boolean crossed, List<Object[]> tracks, List<Object[]> crossings) throws Exception {
      TreeSet<Long> where = new TreeSet<>();
      double low = 1e9, high = -1e9;
      for (int i = 0; i < p.n; i++) {
         tracks.add(new Object[]{site, p.x[i], p.y[i], p.z[i], p.type[i]});
         low = Math.min(low, p.y[i]);
         high = Math.max(high, p.y[i]);
         for (int dx = -24; dx <= 24; dx++) for (int dz = -24; dz <= 24; dz++) if (dx * dx + dz * dz <= 24 * 24) where.add(key((int)Math.floor(p.x[i]) + dx, (int)Math.floor(p.z[i]) + dz));
      }
      for (long k : where) for (int d = -16; d <= 16; d += 16) for (int e = -16; e <= 16; e += 16) lv.getChunk(((int)(k >> 32) + d) >> 4, ((int)k + e) >> 4);
      // a road as high as the rails, five wide
      if (crossed) for (int i = 26; i < 31; i++) {
         double dx = p.x[i + 1] - p.x[i - 1], dz = p.z[i + 1] - p.z[i - 1], l = Math.hypot(dx, dz);
         for (double o = -14; o <= 14; o += 0.5) {
            int x = (int)Math.floor(p.x[i] - dz / l * o), z = (int)Math.floor(p.z[i] + dx / l * o), top = (int)Math.floor(p.y[i] - 0.2) - 1;
            for (int y = lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) + 12; y > top; y--) lv.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            lv.setBlock(new BlockPos(x, top, z), Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
         }
      }
      RailNet.Line l = new RailNet.Line();
      l.id = 500 + site; l.stA = -5; l.stB = -5; l.track = p;
      Constructor<?> make = rail("LineBuilder").getDeclaredConstructor(ServerLevel.class, Track.class, RailNet.Line.class, int[].class, int.class);
      make.setAccessible(true);
      Object b = make.newInstance(lv, p, l, new int[p.n], 0);
      Method step = method(rail("LineBuilder"), "step"), finished = method(rail("LineBuilder"), "finished");
      watch(lv, site, where, (int)Math.floor(low) - 52, (int)Math.ceil(high) + 60, () -> { int guard = 0; while (!(Boolean)finished.invoke(b)) { step.invoke(b); if (guard++ > 9000) throw new IllegalStateException("line never done"); } });
      for (int[] c : l.crossings) crossings.add(new Object[]{site, c[0], c[1], c[2], c[3]});
   }
}
