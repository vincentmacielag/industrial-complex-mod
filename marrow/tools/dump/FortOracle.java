package icdump;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.indcomplex.fort.FortGrid;
import net.neoforged.fml.common.Mod;

/** Rings round pieces of land and what may stand on them, computed by the original mod. The ground is the formula in `Hills`. */
@Mod("icfortoracle")
public class FortOracle {
   public FortOracle() {
      try {
         run();
         System.out.println("icfortoracle ok");
      } catch (Throwable t) {
         t.printStackTrace();
         System.out.println("icfortoracle failed " + t);
      }
      System.out.flush();
      Runtime.getRuntime().halt(0);
   }

   static PrintWriter open(String name, String head) throws Exception {
      Files.createDirectories(Path.of("oracle"));
      PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("oracle", name + ".tsv")));
      w.print(head.replace(' ', '\t') + "\n");
      return w;
   }

   static void line(PrintWriter w, Object... cells) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < cells.length; i++) b.append(i > 0 ? "\t" : "").append(cells[i]);
      w.print(b + "\n");
   }

   /** Slopes, a lake up to height 63 and things that stand about. */
   record Hills(int a, int b, int s, int rare) implements FortGrid.Terrain {
      public int bed(int x, int z) { return 64 + ((x * a + z * b) >> s); }
      public int water(int x, int z) { return Math.max(0, 63 - bed(x, z)); }
      int odd(int x, int z) { return Math.floorMod(x * 31 + z * 17 + a, rare); }
      public boolean busy(int x, int z) { return odd(x, z) == 1; }
      public boolean armed(int x, int z) { return odd(x, z) == 2; }
      public String building(int x, int z) { return odd(x, z) == 3 ? "small hangar" : null; }
      public int[] placed(int x, int z) { return odd(x, z) == 4 ? new int[]{x, bed(x, z) + 1, z} : null; }
   }

   static void run() throws Exception {
      Random r = new Random(46);
      try (PrintWriter w = open("fort_rings", "land depth rings"); PrintWriter c = open("fort_checks", "land depth a b s rare number x z choice floor why")) {
         for (int i = 0; i < 160; i++) {
            Set<FortGrid.Cell> owned = new LinkedHashSet<>();
            StringBuilder land = new StringBuilder();
            int many = 1 + r.nextInt(i < 40 ? 2 : 12), x = r.nextInt(9) - 4, z = r.nextInt(9) - 4;
            for (int k = 0; k < many; k++) {
               owned.addAll(FortGrid.cells(x * 16, z * 16, x * 16 + 15, z * 16 + 15));
               land.append(k > 0 ? ";" : "").append(x).append(',').append(z);
               if (r.nextBoolean()) x += r.nextBoolean() ? 1 : -1; else z += r.nextBoolean() ? 1 : -1;
               if (r.nextInt(12) == 0) x += 2;
            }
            int depth = r.nextInt(3);
            List<List<FortGrid.Spot>> rings = FortGrid.rings(owned, depth);
            StringBuilder out = new StringBuilder();
            Set<FortGrid.Cell> wall = new HashSet<>();
            for (var ring : rings) for (var s : ring) {
               wall.add(s.cell());
               out.append(out.length() > 0 ? ";" : "").append(s.number()).append(',').append(s.ring()).append(',').append(s.cell().x()).append(',').append(s.cell().z())
                       .append(',').append(s.from()).append(',').append(s.to());
            }
            line(w, land, depth, out);
            for (int k = 0; k < 14; k++) {
               Hills t = new Hills(r.nextInt(13) - 6, r.nextInt(13) - 6, 3 + r.nextInt(5), r.nextInt(3) == 0 ? 131 : 100003);
               FortGrid.Choice[] all = FortGrid.Choice.values();
               FortGrid.Choice ch = all[1 + r.nextInt(all.length - 1)];
               if (k % 3 != 0 && !rings.isEmpty()) {
                  var ring = rings.get(r.nextInt(rings.size()));
                  int at = r.nextInt(ring.size());
                  FortGrid.Spot s = ring.get(at);
                  int prev = FortGrid.floor(ring.get((at + ring.size() - 1) % ring.size()), t), next = FortGrid.floor(ring.get((at + 1) % ring.size()), t);
                  String no = FortGrid.check(s, ch, owned, wall, t, prev, next);
                  line(c, land, depth, t.a, t.b, t.s, t.rare, s.number(), s.cell().x(), s.cell().z(), ch, FortGrid.floor(s, t), no == null ? "" : no);
               } else {
                  List<FortGrid.Cell> cells = new ArrayList<>(owned);
                  FortGrid.Cell at = cells.get(r.nextInt(cells.size()));
                  int[] n = FortGrid.size(ch);
                  String no = FortGrid.checkInside(at, n[0], n[1], owned, wall, t);
                  line(c, land, depth, t.a, t.b, t.s, t.rare, 0, at.x(), at.z(), ch, t.bed(at.x0() + n[0] * 4, at.z0() + n[1] * 4), no == null ? "" : no);
               }
            }
         }
      }
      try (PrintWriter w = open("fort_open", "spots text")) {
         for (int i = 0; i < 30; i++) {
            Set<Integer> open = new TreeSet<>();
            for (int k = r.nextInt(9); k > 0; k--) open.add(1 + r.nextInt(14));
            StringBuilder b = new StringBuilder();
            for (int n : open) b.append(b.length() > 0 ? "," : "").append(n);
            line(w, b, FortGrid.openText(open));
         }
      }
   }
}