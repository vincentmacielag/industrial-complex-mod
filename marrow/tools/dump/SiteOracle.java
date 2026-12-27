package icdump;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.indcomplex.map.NationMap;
import net.indcomplex.property.LandDeedItem;
import net.indcomplex.property.LotPrice;
import net.indcomplex.property.ParkLayout;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.Tier;
import net.indcomplex.world.Blend;
import net.indcomplex.world.WorldData;
import net.indcomplex.world.plan.Plan;
import net.indcomplex.world.plan.PlanBuilder;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Expected site tables from the original mod itself on the VPS; writes ./oracle/site_*.tsv. */
@Mod("icoracle")
public class SiteOracle {
   static final Path OUT = Path.of("oracle");
   static final String[] NATIONS = {"ostrand", "valemont", "red_mesa", "verdant", "ironhaven", "brinehold", "saltmarsh", "tarnfell", "kaldera", "sunreach", "dust_reckoning", "neutral"};
   static final String[] KINDS = {"shop", "office", "workshop", "warehouse", "factory", "house", "complex", "hangar"};
   static final int[] AREAS = {90, 144, 156, 320, 672, 780, 840, 1280, 3072};
   static ServerLevel level;
   static boolean placementsDone;

   public SiteOracle() {
      NeoForge.EVENT_BUS.addListener(this::started);
      NeoForge.EVENT_BUS.addListener(this::tick);
   }

   static String fmt(Object o) {
      if (o instanceof Double || o instanceof Float) {
         String s = String.format(Locale.ROOT, "%.6f", ((Number)o).doubleValue()).replaceAll("0+$", "").replaceAll("\\.$", "");
         return s.isEmpty() || s.equals("-0") ? "0" : s;
      }
      return String.valueOf(o);
   }

   static void table(String name, String head, List<Object[]> rows) throws Exception {
      Files.createDirectories(OUT);
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve(name)))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < r.length; i++) {
               if (i > 0) b.append('\t');
               b.append(fmt(r[i]));
            }
            w.print(b + "\n");
         }
      }
      System.out.println("ICSITEORACLE " + name + " rows " + rows.size());
   }

   static long jround(double v) { return (long)Math.floor(v + 0.5); }

   void started(ServerStartedEvent e) {
      try {
         run(e.getServer().overworld());
         System.out.println("ICSITEORACLE started ok");
      } catch (Throwable t) {
         t.printStackTrace();
         System.out.println("ICSITEORACLE failed " + t);
      }
   }

   void tick(ServerTickEvent.Post e) {
      if (placementsDone || level == null) return;
      try {
         WorldData d = WorldData.get(level);
         if (!d.townBuilt || d.townCenter == null) return;
         boolean steel = false, scrapyard = false;
         List<Object[]> rows = new ArrayList<>();
         for (WorldData.Entry en : d.structures) {
            rows.add(new Object[]{level.getSeed(), d.townCenter.getX(), d.townCenter.getZ(), en.id(), en.x(), en.z()});
            if (en.id().equals("steel_mill")) steel = true;
            if (en.id().equals("scrapyard")) scrapyard = true;
         }
         if (steel && scrapyard) {
            table("site_placements.tsv", "seed center_x center_z id x z", rows);
            placementsDone = true;
         }
      } catch (Throwable t) {
         t.printStackTrace();
         placementsDone = true;
      }
   }

   static void run(ServerLevel ow) throws Exception {
      level = ow;
      List<Object[]> rows = new ArrayList<>();
      for (String n : NATIONS) for (String k : KINDS) for (int a : AREAS) for (double f : new double[]{0.3, 1.0})
         rows.add(new Object[]{n, k, a, f, LotPrice.of(n, k, a, f)});
      table("site_lot_prices.tsv", "nation kind area finish price", rows);

      rows = new ArrayList<>();
      Tier[] tiers = Tier.values();
      for (int ti = 0; ti < tiers.length; ti++) {
         for (int i = 0; i < 19; i++) {
            double m = Math.round((0.6 + i * 0.05) * 100.0) / 100.0;
            PropertyData pd = new PropertyData();
            pd.mult[ti] = m;
            rows.add(new Object[]{ti, tiers[ti].id, tiers[ti].basePrice, m, pd.priceOf(tiers[ti])});
         }
      }
      table("site_tier_prices.tsv", "tier id base mult price", rows);

      rows = new ArrayList<>();
      for (ParkLayout.LotSpec l : ParkLayout.LOTS) {
         rows.add(new Object[]{l.id, l.tier.ordinal(), l.px0, l.pz0, l.px1, l.pz1, l.bx0, l.bz0,
            l.front == Direction.SOUTH ? 2 : (l.front == Direction.EAST ? 1 : (l.front == Direction.WEST ? 3 : 0))});
      }
      table("site_park_lots.tsv", "id tier x0 z0 x1 z1 bx0 bz0 front", rows);

      rows = new ArrayList<>();
      List<Integer> dists = new ArrayList<>();
      for (int d = 0; d <= 1600; d += 100) dists.add(d);
      dists.add(140); dists.add(1000); dists.add(1550);
      for (int d : dists) rows.add(new Object[]{d, LandDeedItem.landPrice(d)});
      table("site_land_prices.tsv", "dist price", rows);

      Field forced = PlanBuilder.class.getDeclaredField("forced");
      forced.setAccessible(true);
      forced.set(null, null);
      rows = new ArrayList<>();
      String[] kinds = {"capital", "town", "colony", "hamlet"};
      for (String n : NATIONS) {
         if (n.equals("dust_reckoning") || n.equals("neutral")) continue;
         for (String k : kinds) {
            int size = switch (k) { case "capital" -> 208; case "town" -> 104; case "colony" -> 128; default -> 56; };
            for (int seed = 0; seed < 5; seed++) {
               for (int h = 0; h < 2; h++) {
                  Plan p = PlanBuilder.find(n, k, size, seed, h == 1);
                  rows.add(new Object[]{n, k, seed, size, h, p == null ? "" : p.variant});
               }
            }
         }
      }
      table("site_plan_select.tsv", "nation kind seed size harbour variant", rows);

      rows = new ArrayList<>();
      for (String n : NATIONS) {
         if (n.equals("dust_reckoning") || n.equals("neutral")) continue;
         for (String k : kinds) {
            for (Plan p : Plan.variants(n, k)) {
               rows.add(new Object[]{n, k, p.variant, p.w, p.d, p.grows.length, p.cells.length / 4, p.fills.length / 7, p.buildings.size(), p.gates.size()});
            }
         }
      }
      rows.sort((a, b) -> Arrays.toString(a).compareTo(Arrays.toString(b)));
      table("site_plan_rows.tsv", "nation kind variant w d rows cells fills buildings gates", rows);

      rows = new ArrayList<>();
      Method index = Class.forName("net.indcomplex.world.arch.Tpl").getDeclaredMethod("index", String.class);
      index.setAccessible(true);
      for (String n : NATIONS) {
         if (n.equals("neutral")) continue;
         List<?> es = (List<?>)index.invoke(null, n);
         if (es.isEmpty()) continue;
         int corner = 0, labels = 0, marks = 0;
         for (Object e : es) {
            if ((Boolean)call(e, "corner")) corner++;
            labels += ((List<?>)call(e, "labels")).size();
            marks += ((List<?>)call(e, "marks")).size();
         }
         rows.add(new Object[]{n, es.size(), corner, labels, marks});
      }
      rows.sort((a, b) -> ((String)a[0]).compareTo((String)b[0]));
      table("site_arch_counts.tsv", "nation entries corner labels marks", rows);

      rows = new ArrayList<>();
      NationMap map = NationMap.get();
      for (NationMap.Site st : map.sites) {
         for (NationMap.Gate g : map.gates(st.id())) {
            boolean track = g.w() == 5;
            int dx = g.x() - st.x();
            int dz = g.z() - st.z();
            int side = g.side().equals("east") ? 1 : (g.side().equals("south") ? 2 : (g.side().equals("west") ? 3 : 0));
            rows.add(new Object[]{st.id(), st.w(), st.d(), dx, dz, track ? 1 : 0, side, g.at(), g.w()});
         }
      }
      table("site_map_gates.tsv", "site w d dx dz track side at gate_w", rows);

      Method width = Blend.class.getDeclaredMethod("width", Blend.Spec.class, int.class);
      width.setAccessible(true);
      Method family = Blend.class.getDeclaredMethod("family", BlockState.class, boolean.class);
      family.setAccessible(true);
      rows = new ArrayList<>();
      for (int dy : new int[]{0, 1, 2, 4, 8, 12, 20, 40, 80}) {
         for (int[] mm : new int[][]{{6, 56}, {2, 20}, {8, 48}}) {
            for (double flat : new double[]{0.5, 1.0, 1.5}) {
               Blend.Spec sp = new Blend.Spec("x", 0, 0, 10, 10, 60).width(mm[0], mm[1]);
               sp.flatness = flat;
               rows.add(new Object[]{dy, mm[0], mm[1], flat, width.invoke(null, sp, dy)});
            }
         }
      }
      table("site_blend_width.tsv", "dy min_w max_w flatness width", rows);

      rows = new ArrayList<>();
      BlockState[] states = {Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.PODZOL.defaultBlockState(), Blocks.SAND.defaultBlockState(),
         Blocks.RED_SAND.defaultBlockState(), Blocks.DIRT.defaultBlockState(), Blocks.DIRT_PATH.defaultBlockState(), Blocks.GRAVEL.defaultBlockState(),
         Blocks.STONE.defaultBlockState(), Blocks.DEEPSLATE.defaultBlockState(), Blocks.ICE.defaultBlockState(), Blocks.SNOW_BLOCK.defaultBlockState(),
         Blocks.TERRACOTTA.defaultBlockState(), Blocks.SANDSTONE.defaultBlockState(), Blocks.OAK_PLANKS.defaultBlockState()};
      for (BlockState s : states) {
         BlockState[] fam = (BlockState[])family.invoke(null, s, false);
         rows.add(new Object[]{s.getBlock().builtInRegistryHolder().key().location().toString(),
            fam[0].getBlock().builtInRegistryHolder().key().location().toString(),
            fam[1].getBlock().builtInRegistryHolder().key().location().toString(),
            Blend.natural(s) ? 1 : 0});
      }
      table("site_blend_family.tsv", "source top fill natural", rows);

      rows = new ArrayList<>();
      List<int[]> pts = new ArrayList<>();
      for (int x = -16896; x <= 16896; x += 1536)
         for (int z = -16896; z <= 16896; z += 1536) pts.add(new int[]{x, z});
      for (NationMap.Site s : map.sites) pts.add(new int[]{s.x(), s.z()});
      for (NationMap.Line r : map.roads) {
         int[][] rp = r.pts();
         int stride = Math.max(1, rp.length / 8);
         for (int i = 0; i < rp.length; i += stride) pts.add(new int[]{rp[i][0], rp[i][1]});
      }
      for (int[] p : pts) {
         int x = p[0], z = p[1];
         double h = map.heightAt(x, z);
         String nat = map.nationAt(x, z);
         NationMap.Site site = map.siteAt(x, z, 2);
         rows.add(new Object[]{x, z, nat == null ? "" : nat, fmt(h), h < 63.0 ? 1 : 0,
            roadAt(map, x, z) ? 1 : 0, site == null ? "" : site.id()});
      }
      table("site_natmap_samples.tsv", "x z nation height water road site", rows);
   }

   static boolean roadAt(NationMap m, int x, int z) {
      for (NationMap.Line r : m.roads) {
         int[][] pts = r.pts();
         for (int j = 0; j < pts.length; j++) if (pts[j][0] == x && pts[j][1] == z) return true;
         for (int j = 0; j + 1 < pts.length; j++) {
            double ax = pts[j][0], az = pts[j][1], bx = pts[j + 1][0], bz = pts[j + 1][1];
            double vx = bx - ax, vz = bz - az;
            double len2 = vx * vx + vz * vz;
            double t0 = len2 == 0.0 ? 0.0 : ((x - ax) * vx + (z - az) * vz) / len2;
            double t = Math.max(0.0, Math.min(1.0, t0));
            double dx = x - (ax + vx * t), dz = z - (az + vz * t);
            if (dx * dx + dz * dz <= 4.0) return true;
         }
      }
      return false;
   }

   static Object call(Object o, String name) throws Exception {
      Method m = o.getClass().getMethod(name);
      m.setAccessible(true);
      return m.invoke(o);
   }
}
