package icdump;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.zip.DeflaterOutputStream;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Jobs;
import net.indcomplex.construct.Looks;
import net.indcomplex.construct.Plans;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * The builders of the original: every plan they can put up (building/plans.tsv, packed by tools/build_pack.py), their
 * price list (building/catalogue.tsv) and expected numbers for the tests (oracle/build_*.tsv).
 */
@Mod("icoracle")
public class BuildOracle {
   static ServerLevel level;

   public BuildOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

   void started(ServerStartedEvent e) {
      level = e.getServer().overworld();
      step("catalogue", BuildOracle::catalogue);
      step("plans", BuildOracle::plans);
      step("prices", BuildOracle::prices);
      step("walls", BuildOracle::walls);
      step("orders", BuildOracle::orders);
   }

   interface Step { void run() throws Exception; }

   static void step(String name, Step s) {
      try {
         s.run();
         System.out.println("ICORACLE " + name + " ok");
      } catch (Throwable t) {
         t.printStackTrace();
         System.out.println("ICORACLE " + name + " failed " + t);
      }
   }

   static String fmt(Object o) {
      if (o instanceof Double || o instanceof Float) {
         String s = String.format(Locale.ROOT, "%.6f", ((Number)o).doubleValue()).replaceAll("0+$", "").replaceAll("\\.$", "");
         return s.isEmpty() || s.equals("-0") ? "0" : s;
      }
      return String.valueOf(o);
   }

   static void table(String name, String head, List<Object[]> rows) throws Exception {
      Path p = Path.of(name);
      Files.createDirectories(p.getParent());
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(p))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < r.length; i++) b.append(i > 0 ? "\t" : "").append(fmt(r[i]));
            w.print(b + "\n");
         }
      }
      System.out.println("ICORACLE " + name + " rows " + rows.size());
   }

   static Object field(Object o, String name) throws Exception {
      Field f = o.getClass().getDeclaredField(name);
      f.setAccessible(true);
      return f.get(o);
   }

   static String states(List<Integer> l) { return String.join(",", l.stream().map(String::valueOf).toList()); }

   /** The looks of a piece: its nations' styles by number, then the ones of Looks (100 and up). */
   static List<Integer> stylesOf(Catalogue.Piece p) {
      List<Integer> out = new ArrayList<>();
      for (int i = 0; i < Math.max(1, p.styles().size()); i++) out.add(i);
      out.addAll(Looks.of(p.id()));
      return out;
   }

   static void catalogue() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      for (Catalogue.Piece p : Catalogue.pieces())
         rows.add(new Object[]{"piece", p.id(), p.label(), p.group(), p.fort() ? 1 : 0, String.join("|", p.tierNames()),
               String.join("|", Arrays.stream(p.base()).mapToObj(String::valueOf).toList()), String.join("|", p.styles()), states(stylesOf(p))});
      for (Catalogue.Wall w : Catalogue.walls())
         rows.add(new Object[]{"wall", w.id(), w.label(), "Walls", 1, String.join("|", w.tiers()),
               String.join("|", Arrays.stream(w.perCell()).mapToObj(String::valueOf).toList()),
               String.join("|", Arrays.stream(w.heights()).mapToObj(String::valueOf).toList()), ""});
      for (Catalogue.Firm f : Catalogue.firms())
         rows.add(new Object[]{"firm", f.id(), f.name(), f.skin(), f.fort() ? 1 : 0, f.blurb(), f.mult(), f.speed(), f.facilities() ? 1 : 0});
      table("building/catalogue.tsv", "kind id label group fort tiers base styles looks", rows);
   }

   @SuppressWarnings("unchecked")
   static Object[] packed(String kind, String id, int tier, int style, Object local) throws Exception {
      Map<BlockPos, BlockState> b = (Map<BlockPos, BlockState>)field(local, "b");
      if (b.isEmpty()) return null;
      List<BlockPos> gate = (List<BlockPos>)field(local, "gate");
      Map<String, BlockPos> marks = (Map<String, BlockPos>)field(local, "marks");
      int ax = 9999, ay = 9999, az = 9999, bx = -9999, by = -9999, bz = -9999;
      for (BlockPos q : b.keySet()) {
         ax = Math.min(ax, q.getX()); ay = Math.min(ay, q.getY()); az = Math.min(az, q.getZ());
         bx = Math.max(bx, q.getX()); by = Math.max(by, q.getY()); bz = Math.max(bz, q.getZ());
      }
      Map<BlockState, Integer> pal = new LinkedHashMap<>();
      ByteArrayOutputStream raw = new ByteArrayOutputStream();
      try (DataOutputStream d = new DataOutputStream(new DeflaterOutputStream(raw))) {
         for (int y = ay; y <= by; y++) for (int z = az; z <= bz; z++) for (int x = ax; x <= bx; x++) {
            BlockState s = b.get(new BlockPos(x, y, z));
            if (s == null) { d.writeShort(0xffff); continue; }
            Integer n = pal.get(s);
            if (n == null) pal.put(s, n = pal.size());
            d.writeShort(n);
         }
      }
      List<String> names = pal.keySet().stream().map(BlockStateParser::serialize).toList();
      List<String> gates = new ArrayList<>(), spots = new ArrayList<>();
      for (BlockPos q : gate) gates.add((q.getX() - ax) + "," + q.getY() + "," + (q.getZ() - az));
      marks.forEach((k, q) -> spots.add(k + "," + (q.getX() - bx0(b)) + "," + q.getY() + "," + (q.getZ() - bz0(b))));
      return new Object[]{kind, id, tier, style, field(local, "w"), field(local, "d"), ax, az, bx - ax + 1, by - ay + 1, bz - az + 1, ay,
            String.join("|", gates), String.join("|", spots), String.join("|", names), Base64.getEncoder().encodeToString(raw.toByteArray())};
   }

   static int bx0(Map<BlockPos, BlockState> b) { return b.keySet().stream().mapToInt(BlockPos::getX).min().orElse(0); }

   static int bz0(Map<BlockPos, BlockState> b) { return b.keySet().stream().mapToInt(BlockPos::getZ).min().orElse(0); }

   static void plans() throws Exception {
      Method local = Plans.class.getDeclaredMethod("local", Catalogue.Piece.class, int.class, int.class);
      Method template = Plans.class.getDeclaredMethod("template", String.class, int.class);
      local.setAccessible(true);
      template.setAccessible(true);
      List<Object[]> rows = new ArrayList<>();
      for (Catalogue.Piece p : Catalogue.pieces()) for (int t = 0; t < p.tiers(); t++) for (int s : stylesOf(p)) {
         Object l = local.invoke(null, p, t, s);
         Object[] r = l == null ? null : packed("piece", p.id(), t, s, l);
         if (r != null) rows.add(r);
         else System.out.println("ICORACLE no plan " + p.id() + " " + t + " " + s);
      }
      for (Catalogue.Wall w : Catalogue.walls()) for (int t = 0; t < 3; t++) for (String part : new String[]{"segment", "gate", "end", "corner"}) {
         Object l = template.invoke(null, w.id() + "_" + part, t);
         Object[] r = l == null ? null : packed(part, w.id(), t, 0, l);
         if (r != null) rows.add(r);
         else System.out.println("ICORACLE no template " + w.id() + "_" + part + " " + t);
      }
      table("building/plans.tsv", "kind id tier style tw td x0 z0 w h d y0 gate marks palette cells", rows);
   }

   static void prices() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      for (Catalogue.Firm f : Catalogue.firms()) for (Catalogue.Piece p : Catalogue.pieces()) for (int t = 0; t < p.tiers(); t++)
         rows.add(new Object[]{f.id(), p.id(), t, Catalogue.price(f, p, t), t + 1 < p.tiers() ? Catalogue.upgradePrice(f, p, t, t + 1) : -1L});
      table("oracle/build_prices.tsv", "firm piece tier price upgrade", rows);
      rows = new ArrayList<>();
      for (Catalogue.Firm f : Catalogue.firms()) for (Catalogue.Wall w : Catalogue.walls()) for (int t = 0; t < 3; t++) for (int len : new int[]{4, 17, 64, 255, 256}) {
         ConstructData.Site s = new ConstructData.Site();
         s.wall = s.done = true; s.what = w.id(); s.firm = f.id(); s.tier = t; s.x2 = len - 1;
         rows.add(new Object[]{f.id(), w.id(), t, len, Jobs.wallPrice(f, w, t, len), Jobs.upgradeCost(s)});
      }
      table("oracle/build_wall_prices.tsv", "firm wall tier length price upgrade", rows);
      rows = new ArrayList<>();
      for (long paid : new long[]{0, 10, 1234, 37800, 249200, 14000000}) for (int steps : new int[]{0, 1, 7, 1000, 40321}) for (int part = 0; part <= 4; part++)
         for (long kept : new long[]{0, 5000}) {
            int done = (int)((long)steps * part / 4);
            rows.add(new Object[]{paid, done, steps, kept, Catalogue.refund(paid, done, steps, kept)});
         }
      table("oracle/build_refunds.tsv", "paid done steps kept refund", rows);
   }

   // The same in the port: FNV-1a over "x y z state\n", places in order of y, then z, then x.
   static String hash(Map<BlockPos, BlockState> m) {
      List<BlockPos> l = new ArrayList<>(m.keySet());
      l.sort((a, b) -> a.getY() != b.getY() ? Integer.compare(a.getY(), b.getY()) : a.getZ() != b.getZ() ? Integer.compare(a.getZ(), b.getZ()) : Integer.compare(a.getX(), b.getX()));
      Map<BlockState, String> names = new HashMap<>();
      long h = 0xcbf29ce484222325L;
      for (BlockPos q : l) {
         String s = q.getX() + " " + q.getY() + " " + q.getZ() + " " + names.computeIfAbsent(m.get(q), BlockStateParser::serialize) + "\n";
         for (int i = 0; i < s.length(); i++) h = (h ^ s.charAt(i)) * 0x100000001b3L;
      }
      return Long.toHexString(h);
   }

   /** Uneven ground both sides can work out: 60 to 63. */
   static int hill(int x, int z) { return 60 + Math.floorMod(Math.floorDiv(x, 5) * 7 + Math.floorDiv(z, 6) * 3, 4); }

   static void walls() throws Exception {
      int[][] runs = {{0, 0, 30, 0}, {30, 0, 0, 0}, {0, 0, 0, 25}, {0, 25, 0, 0}, {0, 0, 40, 30}, {0, 0, -40, 30}, {0, 0, 40, -30}, {0, 0, -40, -30},
            {5, 5, 17, 60}, {5, 5, 8, 5}, {5, 5, 9, 8}, {-7, 3, 3, 3}, {0, 0, 200, 50}};
      Map<Long, Integer> known = new HashMap<>();
      for (int x = -80; x <= 260; x++) for (int z = -80; z <= 100; z++) known.put(BlockPos.asLong(x, 0, z), hill(x, z));
      List<Object[]> rows = new ArrayList<>();
      for (Catalogue.Wall w : Catalogue.walls()) for (int t = 0; t < 3; t++) for (int[] r : runs) for (int g = 0; g < 2; g++) {
         if (g == 1 && r[0] + r[1] != 0) continue;
         BlockPos at = g == 0 ? null : new BlockPos(r[2], 64, r[3] / 2);
         Plans.Plan p = Plans.wall(level, w, t, r[0], r[1], r[2], r[3], at, known);
         rows.add(new Object[]{w.id(), t, r[0], r[1], r[2], r[3], at == null ? "" : at.getX() + "," + at.getZ(), p.blocks.size(), p.x0, p.y0, p.z0, p.x1, p.y1, p.z1,
               p.floorY, p.gate.size(), hash(p.blocks)});
      }
      table("oracle/build_walls.tsv", "wall tier x1 z1 x2 z2 gate blocks x0 y0 z0 bx1 by1 bz1 floor gates hash", rows);
   }

   static void orders() throws Exception {
      FakePlayer who = FakePlayerFactory.getMinecraft(level);
      UUID id = who.getUUID();
      Claim c = new Claim(Claim.Kind.DEED, 990001);
      c.x0 = c.z0 = 0; c.x1 = c.z1 = 399; c.owner = id; c.ownerName = "oracle";
      PropertyData.get(level).deeds.add(c);
      ConstructData data = ConstructData.get(level);
      List<Object[]> rows = new ArrayList<>();
      int turn = 0;
      for (Catalogue.Piece p : Catalogue.pieces()) for (int t = 0; t < p.tiers(); t++) for (int style : stylesOf(p)) {
         if (style != 0 && turn % 3 != 0) { turn++; continue; }
         int rot = turn++ & 3;
         String firm = p.fort() ? "bastion_works" : turn % 2 == 0 ? "summit_heavy_industrial" : "ironbridge_construction";
         Jobs.Result r = Jobs.order(who, firm, p.id(), t, style, rot, 200, 201, true, false);
         ConstructData.Site s = r.site();
         if (s == null) { rows.add(new Object[]{firm, p.id(), t, style, rot, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, r.error()}); continue; }
         Map<BlockPos, BlockState> ops = new HashMap<>();
         int air = 0;
         for (int i = 0; i < s.pos.size(); i++) { ops.put(s.pos.get(i), s.state.get(i)); if (s.state.get(i).isAir()) air++; }
         rows.add(new Object[]{firm, p.id(), t, style, rot, s.x0b, s.z0b, s.x1b, s.z1b, s.floorY, s.pos.size(), air, s.duration, s.scaffold.size(), s.crew.size(), s.gate.size(), hash(ops)});
         Jobs.cancel(who, s.id);
         data.sites.remove(s.id);
      }
      table("oracle/build_orders.tsv", "firm piece tier style rot x0 z0 x1 z1 floor steps air ticks scaffold crew gates hash", rows);
      PropertyData.get(level).deeds.remove(c);
   }
}
