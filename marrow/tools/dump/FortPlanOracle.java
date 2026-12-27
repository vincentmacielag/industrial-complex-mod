package icdump;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.Plans;
import net.indcomplex.fort.FortGrid;
import net.indcomplex.fort.FortOrders;
import net.indcomplex.fort.FortPieces;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Forts block by block: the templates of the builders and whole mixed forts on sloping ground, planned by the original mod. */
@Mod("icfortplans")
public class FortPlanOracle {
   public FortPlanOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

   void started(ServerStartedEvent e) {
      try {
         templates();
         forts();
         prices();
         ground();
         System.out.println("icfortplans ok");
      } catch (Throwable t) {
         t.printStackTrace();
         System.out.println("icfortplans failed " + t);
      }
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

   static String at(BlockPos q) { return q.getX() + "," + q.getY() + "," + q.getZ(); }

   /** How a block joins its neighbours: bars or fence, wall, stairs, chain, full block, other. */
   static String kind(BlockState s) {
      Block b = s.getBlock();
      return b instanceof IronBarsBlock || b instanceof FenceBlock ? "b" : b instanceof WallBlock ? "w" : b instanceof StairBlock ? "s" : b instanceof ChainBlock ? "c"
            : s.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) ? "f" : "o";
   }

   static final List<Comparator<BlockPos>> BY = List.of(Comparator.comparingInt(BlockPos::getY), Comparator.comparingInt(BlockPos::getZ), Comparator.comparingInt(BlockPos::getX));
   static List<BlockPos> sorted(Collection<BlockPos> all) {
      List<BlockPos> l = new ArrayList<>(all);
      l.sort(BY.get(0).thenComparing(BY.get(1)).thenComparing(BY.get(2)));
      return l;
   }

   static void templates() throws Exception {
      Map<String, String> kinds = new TreeMap<>();
      try (PrintWriter w = open("fort_templates", "id tier w d gate marks palette blocks")) {
         for (String id : new String[]{"fence_segment", "twall_segment", "hesco_segment", "fence_gate", "twall_gate", "hesco_gate", "watchtower", "bunker",
               "command_post", "barracks", "ammo_dump", "pit_sandbag", "pit_concrete"}) for (int t = 0; t < 3; t++) {
            Plans.FortTemplate f = Plans.fortTemplate(id, t);
            if (f == null) { System.out.println("icfortplans none " + id + " " + t); continue; }
            Map<BlockState, Integer> pal = new LinkedHashMap<>();
            StringBuilder b = new StringBuilder();
            // runs along x: x,y,z,count,number
            BlockPos from = null; int many = 0, was = -1;
            for (BlockPos q : sorted(f.blocks().keySet())) {
               Integer n = pal.get(f.blocks().get(q));
               if (n == null) pal.put(f.blocks().get(q), n = pal.size());
               if (from != null && was == n && q.equals(from.offset(many, 0, 0))) { many++; continue; }
               if (from != null) b.append(at(from)).append(',').append(many).append(',').append(was).append(';');
               from = q; many = 1; was = n;
            }
            b.append(at(from)).append(',').append(many).append(',').append(was);
            List<String> gate = f.gate().stream().map(FortPlanOracle::at).toList(), marks = new ArrayList<>();
            f.marks().forEach((k, q) -> marks.add(k + "," + at(q)));
            for (BlockState s : pal.keySet()) kinds.put(BlockStateParser.serialize(s), kind(s));
            line(w, id, t, f.w(), f.d(), String.join(";", gate), String.join(";", marks), String.join("|", pal.keySet().stream().map(BlockStateParser::serialize).toList()), b);
         }
      }
      try (PrintWriter w = open("fort_kinds", "state kind")) { kinds.forEach((s, k) -> line(w, s, k)); }
   }

   // The same in the port: FNV-1a over "x y z state\n".
   static String hash(Map<BlockPos, String> m) {
      long h = 0xcbf29ce484222325L;
      for (BlockPos q : sorted(m.keySet())) {
         String s = q.getX() + " " + q.getY() + " " + q.getZ() + " " + m.get(q) + "\n";
         for (int i = 0; i < s.length(); i++) h = (h ^ s.charAt(i)) * 0x100000001b3L;
      }
      return Long.toHexString(h);
   }

   /** What the builders ask, and their price list for forts (war/fort_prices.tsv). */
   static void prices() throws Exception {
      String[] walls = {"fence", "twall", "hesco"};
      try (PrintWriter w = open("fort_prices", "choice wall tier ring price")) {
         for (FortGrid.Choice c : FortGrid.Choice.values()) for (String wall : walls) for (int t = 0; t < 3; t++) for (int ring = 0; ring < 2; ring++)
            line(w, c, wall, t, ring, FortOrders.price(c, wall, t, ring == 1));
      }
      Catalogue.Firm f = Catalogue.firm("bastion_works");
      Files.createDirectories(Path.of("war"));
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("war", "fort_prices.tsv")))) {
         w.print("id\tbasic\tstrong\tfortress\n");
         for (String wall : walls) line(w, wall, Catalogue.wall(wall).perCell()[0] * f.mult(), Catalogue.wall(wall).perCell()[1] * f.mult(), Catalogue.wall(wall).perCell()[2] * f.mult());
         line(w, "gate", Catalogue.gatePrice(f, 0), Catalogue.gatePrice(f, 1), Catalogue.gatePrice(f, 2));
         for (String id : new String[]{"watchtower", "pit_sandbag", "pit_concrete", "bunker", "command_post", "ammo_dump", "barracks"}) {
            Catalogue.Piece p = Catalogue.piece(id);
            line(w, id, Catalogue.price(f, p, 0), Catalogue.price(f, p, Math.min(1, p.tiers() - 1)), Catalogue.price(f, p, Math.min(2, p.tiers() - 1)));
         }
      }
   }

   /** Small boxes of the kinds of blocks a crew knows, and what the original takes for ground or a tree in them. */
   static void ground() throws Exception {
      Class<?> cells = Class.forName("net.indcomplex.fort.FortGround$Cells");
      var isGround = Class.forName("net.indcomplex.fort.FortGround").getDeclaredMethod("ground", cells, int.class, int.class, int.class);
      var isTree = Class.forName("net.indcomplex.fort.FortGround").getDeclaredMethod("tree", cells, int.class, int.class, int.class);
      isGround.setAccessible(true);
      isTree.setAccessible(true);
      Random r = new Random(77);
      try (PrintWriter w = open("fort_ground", "box ground tree")) {
         for (int i = 0; i < 120; i++) {
            char[] box = new char[7 * 9 * 7];   // x fastest, then z, then y
            int mix = i % 4;
            for (int y = 0; y < 9; y++) for (int z = 0; z < 7; z++) for (int x = 0; x < 7; x++) {
               int hill = 3 + (x + z + i) / 5;
               int k = y < hill ? (r.nextInt(6) == 0 ? 4 : 3) : y == hill ? (mix == 0 ? 3 : 2) : 0;
               if (mix == 1 && r.nextInt(8) == 0) k = r.nextInt(9);
               if (mix == 2 && y > hill && x == 3 && z == 3) k = y == 8 ? 6 : 5;
               if (mix == 2 && y > hill && r.nextInt(40) == 0) k = r.nextBoolean() ? 8 : 6;
               if (mix == 3 && y > hill && (x == 2 || z == 5)) k = r.nextInt(3) == 0 ? 8 : 3;
               box[(y * 7 + z) * 7 + x] = (char)('0' + k);
            }
            Object c = java.lang.reflect.Proxy.newProxyInstance(cells.getClassLoader(), new Class<?>[]{cells}, (p, m, a) -> {
               int x = (int)a[0], y = (int)a[1], z = (int)a[2];
               return x < 0 || y < 0 || z < 0 || x > 6 || y > 8 || z > 6 ? 0 : box[(y * 7 + z) * 7 + x] - '0';
            });
            StringBuilder g = new StringBuilder(), t = new StringBuilder();
            for (int k = 0; k < box.length; k++) {
               int x = k % 7, z = k / 7 % 7, y = k / 49;
               g.append((boolean)isGround.invoke(null, c, x, y, z) ? '1' : '0');
               t.append(box[k] == '5' && (boolean)isTree.invoke(null, c, x, y, z) ? '1' : '0');
            }
            line(w, new String(box), g, t);
         }
      }
   }

   static void forts() throws Exception {
      String[] lands = {"0,0;1,0;0,1;1,1", "0,0;1,0;2,0;0,1;0,2;1,1;2,1", "-2,-1;-1,-1;-2,0;-1,0;0,0;0,1;-1,1;-2,1"};
      Random r = new Random(1945);
      try (PrintWriter w = open("fort_plans", "fort land depth a b s number x z choice wall tier floor face blocks gate marks hash"); PrintWriter full = new PrintWriter(Files.newBufferedWriter(Path.of("fort_blocks.txt")))) {
         for (int i = 0; i < 24; i++) {
            String land = lands[i % 3];
            int depth = i % 6 == 4 ? 1 : 0, a = r.nextInt(9) - 4, b = r.nextInt(9) - 4, s = 4 + r.nextInt(3);
            FortPieces.Ground ground = (x, z) -> 64 + ((x * a + z * b) >> s);
            Set<FortGrid.Cell> owned = new LinkedHashSet<>();
            for (String c : land.split(";")) {
               int x = Integer.parseInt(c.split(",")[0]) * 16, z = Integer.parseInt(c.split(",")[1]) * 16;
               owned.addAll(FortGrid.cells(x, z, x + 15, z + 15));
            }
            String[] walls = {"fence", "twall", "hesco"};
            List<List<FortPieces.RingSpot>> rings = new ArrayList<>();
            List<Object[]> rows = new ArrayList<>();
            Set<FortGrid.Cell> wall = new HashSet<>();
            for (var ring : FortGrid.rings(owned, depth)) {
               List<FortPieces.RingSpot> out = new ArrayList<>();
               for (var q : ring) {
                  wall.add(q.cell());
                  boolean straight = q.shape() == FortGrid.Shape.STRAIGHT;
                  FortGrid.Choice[] can = straight ? new FortGrid.Choice[]{FortGrid.Choice.NONE, FortGrid.Choice.WALL, FortGrid.Choice.WALL, FortGrid.Choice.VEHICLE_GATE, FortGrid.Choice.CHECKPOINT,
                        FortGrid.Choice.WATCHTOWER, FortGrid.Choice.GUN, FortGrid.Choice.FLOODLIGHT, FortGrid.Choice.CAMERA}
                        : new FortGrid.Choice[]{FortGrid.Choice.WALL, FortGrid.Choice.CORNER_TOWER, FortGrid.Choice.CORNER_TOWER, FortGrid.Choice.GUN, FortGrid.Choice.CAMERA};
                  // whole forts of one wall first, then all of them mixed
                  int kind = i < 9 ? i / 3 : r.nextInt(3), tier = i < 9 ? i % 3 : r.nextInt(3);
                  List<Integer> tops = new ArrayList<>();
                  for (int[] p : q.centreline()) tops.add(ground.bed(p[0], p[1]));
                  Collections.sort(tops);
                  var spot = new FortPieces.RingSpot(q, can[r.nextInt(can.length)], walls[kind], tier, tops.get(tops.size() / 2));
                  out.add(spot);
                  rows.add(new Object[]{q.number(), q.cell().x(), q.cell().z(), spot.choice(), spot.wall(), tier, spot.floor(), 0});
               }
               rings.add(out);
            }
            List<FortPieces.Inside> inside = new ArrayList<>();
            FortGrid.Choice[] can = {FortGrid.Choice.WATCHTOWER, FortGrid.Choice.GUN, FortGrid.Choice.BUNKER, FortGrid.Choice.COMMAND_POST, FortGrid.Choice.AMMO_DUMP, FortGrid.Choice.BARRACKS};
            for (FortGrid.Cell c : owned) {
               if (wall.contains(c) || r.nextInt(4) != 0) continue;
               FortGrid.Choice ch = can[r.nextInt(can.length)];
               int tier = r.nextInt(3), face = r.nextInt(4), floor = ground.bed(c.x0() + 4, c.z0() + 4);
               inside.add(new FortPieces.Inside(c, ch, tier, floor, face));
               rows.add(new Object[]{0, c.x(), c.z(), ch, "", tier, floor, face});
            }
            var plan = FortPieces.plan(rings, inside, ground);
            for (int k = 0; k < plan.size(); k++) {
               var p = plan.get(k);
               Object[] o = rows.get(k);
               List<String> marks = new ArrayList<>();
               p.marks.forEach((n, l) -> l.forEach(q -> marks.add(n + "," + at(q))));
               line(w, i, land, depth, a, b, s, o[0], o[1], o[2], o[3], o[4], o[5], o[6], o[7], p.blocks.size(),
                     String.join(";", sorted(new HashSet<>(p.gate)).stream().map(FortPlanOracle::at).toList()), String.join(";", marks), hash(p.blocks));
               for (BlockPos q : sorted(p.blocks.keySet())) full.println(i + " " + k + " " + at(q) + " " + p.blocks.get(q));
            }
         }
      }
   }
}