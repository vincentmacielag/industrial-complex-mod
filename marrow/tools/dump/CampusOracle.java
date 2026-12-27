package icdump;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.indcomplex.campus.Account;
import net.indcomplex.campus.Campus;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.campus.Preset;
import net.indcomplex.campus.Presets;
import net.indcomplex.campus.Slot;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Looks;
import net.indcomplex.construct.Plans;
import net.indcomplex.hq.Outcome;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.Placed;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.turnkey.install.Install;
import net.indcomplex.turnkey.install.InstallData;
import net.indcomplex.turnkey.install.Rooms;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * Whole campuses and the equipment of buildings, by the original itself: the layouts (building/campuses.tsv), every place for
 * equipment with the room the original finds for it (building/spots.tsv), and expected results (oracle/campus_*, turnkey_*.tsv).
 */
@Mod("icoracle")
public class CampusOracle {
   static ServerLevel level;
   static final int X = 1000, Z = -2000;
   /** The flat world's top block, and a height with nothing but air round it. */
   static final int GROUND = 60, SKY = 200;
   static final String FIRM = "ironbridge_construction", WORK = "net.indcomplex.campus.Work", CREW = "net.indcomplex.campus.Crew";
   static final String ORDER_HEAD = "what firm front look x0 z0 x1 z1 total deposit slots";
   static final String[] SINGLES = {"hq_small", "hq_medium", "hq_large", "warehouse", "gatehouse"};
   static final List<Object[]> cranes = new ArrayList<>();

   public CampusOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

   void started(ServerStartedEvent e) {
      level = e.getServer().overworld();
      step("layouts", CampusOracle::layouts);
      step("spots", CampusOracle::spots);
      step("places", CampusOracle::places);
      step("packs", CampusOracle::packs);
      for (int x = X - 32; x <= X + 352; x += 16) for (int z = Z - 32; z <= Z + 352; z += 16) level.getChunk(x >> 4, z >> 4);
      step("orders", CampusOracle::orders);
      step("special", CampusOracle::special);
      step("kept", CampusOracle::kept);
      step("stamps", CampusOracle::stamps);
      step("cells", CampusOracle::cells);
      step("launch", CampusOracle::launch);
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

   static void table(String name, String head, List<Object[]> rows) throws Exception {
      Path p = Path.of(name);
      Files.createDirectories(p.getParent());
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(p))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) w.print(String.join("\t", Arrays.stream(r).map(String::valueOf).toList()) + "\n");
      }
      System.out.println("ICORACLE " + name + " rows " + rows.size());
   }

   static Method hidden(String type, String name, Class<?>... with) throws Exception {
      Method m = Class.forName(type).getDeclaredMethod(name, with);
      m.setAccessible(true);
      return m;
   }

   static int flag(boolean b) { return b ? 1 : 0; }

   static String rects(List<int[]> all) { return String.join("|", all.stream().map(r -> r[0] + "," + r[1] + "," + r[2] + "," + r[3]).toList()); }

   static void layouts() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      for (Preset p : Presets.all())
         rows.add(new Object[]{p.id(), p.label(), p.parcel().side, flag(p.water()), flag(p.fence()), p.gate(),
               String.join("|", p.pieces().stream().map(q -> q.piece() + "," + q.x() + "," + q.z() + "," + q.rot() + "," + flag(q.decoration())).toList()),
               rects(p.roads()), rects(p.parking()), rects(p.power())});
      table("building/campuses.tsv", "id label side water fence gate pieces roads parking power", rows);
   }

   /** The standard building in each national style that has spots, then its looks. */
   static List<Integer> stylesOf(Catalogue.Piece p) {
      List<Integer> out = new ArrayList<>();
      for (int i = 0; i < Math.max(1, p.styles().size()); i++) out.add(i);
      out.addAll(Looks.of(p.id()));
      return out;
   }

   static void spots() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      for (Catalogue.Piece p : Catalogue.pieces()) for (int style : stylesOf(p)) for (Spot s : Rooms.spots(level, p.id(), 0, style))
         rows.add(new Object[]{p.id(), style, s.id(), s.item(), Install.itemName(s.item()), s.u(), s.y(), s.v(), s.w(), s.d(), s.h(), s.facing(),
               flag(s.needed()), s.set(), String.join("|", s.any()), Install.price(s)});
      table("building/spots.tsv", "piece style id item name u y v w d h facing needed set any price", rows);
   }

   static void places() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      for (Catalogue.Piece p : Catalogue.pieces()) for (int style : stylesOf(p)) for (int rot = 0; rot < 4; rot++)
         for (Spot s : Rooms.spots(level, p.id(), 0, style)) {
            if (s.auto()) continue;
            Placed at = Spots.place(p, 0, 0, style, rot, 100, -200, 70, s);
            if (at == null) continue;
            rows.add(new Object[]{p.id(), style, rot, s.id(), at.min().getX(), at.min().getY(), at.min().getZ(), at.max().getX(), at.max().getY(), at.max().getZ(), at.facing()});
         }
      table("oracle/turnkey_places.tsv", "piece style rot id x0 y0 z0 x1 y1 z1 facing", rows);
   }

   static void packs() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      for (Catalogue.Piece p : Catalogue.pieces()) for (int style : stylesOf(p)) {
         List<Spot> all = Rooms.spots(level, p.id(), 0, style);
         if (all.isEmpty()) continue;
         for (String set : Install.sets(all)) for (int gens = 0; gens < 2; gens++) {
            List<Spot> pack = Install.pack(all, set, gens == 1).stream().filter(s -> !s.auto()).toList();
            rows.add(new Object[]{p.id(), style, set, Install.setName(set), gens, pack.size(), pack.stream().mapToLong(Install::price).sum(), pack.stream().mapToLong(Install::total).sum()});
         }
      }
      table("oracle/turnkey_packs.tsv", "piece style set name gens items list total", rows);
   }

   // The same in the port: FNV-1a over the bytes of a text.
   static long add(long h, String s) {
      for (int i = 0; i < s.length(); i++) h = (h ^ s.charAt(i)) * 0x100000001b3L;
      return h;
   }
   static final long START = 0xcbf29ce484222325L;

   /** A hill both sides can work out: the generator's ground of the test land. */
   static int hill(int x, int z) { return 60 + Math.floorMod(Math.floorDiv(x, 5) * 7 + Math.floorDiv(z, 6) * 3, 9); }

   static Claim land(Claim.Kind kind, int id, FakePlayer who) {
      Claim c = new Claim(kind, id);
      c.x0 = X; c.z0 = Z; c.x1 = X + 319; c.z1 = Z + 309; c.owner = who.getUUID(); c.ownerName = "oracle";
      return c;
   }

   static void orders() throws Exception {
      FakePlayer who = FakePlayerFactory.getMinecraft(level);
      Claim c = land(Claim.Kind.DEED, 990001, who);
      PropertyData.get(level).deeds.add(c);
      CampusData data = CampusData.get(level.getServer());
      List<Object[]> rows = new ArrayList<>(), ground = new ArrayList<>();
      for (Preset p : Presets.all()) for (Catalogue.Firm f : Campus.firms()) for (int front = 0; front < 4; front++) for (int look : new int[]{0, 101, 106})
         order(rows, ground, p.id(), f.id(), front, look, Campus.survey(who, c.id, p.id(), f.id(), front, look), data);
      for (String id : SINGLES) for (int rot = 0; rot < 4; rot++) for (int look : new int[]{0, 101})
         order(rows, ground, id, FIRM, rot, look, Campus.surveySingle(who, c.kind, c.id, id, FIRM, X + 100, Z + 90, rot, look), data);
      table("oracle/campus_orders.tsv", ORDER_HEAD, rows);
      table("oracle/campus_cranes.tsv", "what front x z blocks hash", cranes);
      table("oracle/campus_ground.tsv", "what front kind x0 z0 x1 z1 gate columns blocks hash", ground);
      PropertyData.get(level).deeds.remove(c);
   }

   static void order(List<Object[]> rows, List<Object[]> ground, String what, String firm, int front, int look, Outcome said, CampusData data) throws Exception {
      if (!said.ok()) { rows.add(new Object[]{what, firm, front, look, 0, 0, 0, 0, 0, 0, said.say()}); return; }
      Order o = data.orders.remove(data.nextId - 1);
      List<String> slots = new ArrayList<>();
      for (Slot s : o.slots) slots.add(String.join(",", Arrays.stream(new Object[]{s.kind, s.piece, s.style, s.rot, s.cx, s.cz, s.x0, s.z0, s.x1, s.z1, s.price}).map(String::valueOf).toList()));
      rows.add(new Object[]{what, firm, front, look, o.x0, o.z0, o.x1, o.z1, o.total, Campus.deposit(o), String.join("|", slots)});
      if (look != 0 || !firm.equals(FIRM)) return;
      o.floorY = 64;
      o.gen = new int[(o.x1 - o.x0 + 1) * (o.z1 - o.z0 + 1)];
      for (int i = 0; i < o.gen.length; i++) o.gen[i] = hill(i % (o.x1 - o.x0 + 1), i / (o.x1 - o.x0 + 1));
      Method columns = hidden(WORK, "columns", Slot.class), target = hidden(WORK, "target", Order.class, int.class, int.class);
      Method pieces = hidden(WORK, "pieces", Order.class, Slot.class, int.class, int.class);
      for (Slot s : o.slots) {
         if (s.kind.equals("building") || s.kind.equals("foundation") || s.kind.equals("block")) continue;
         long h = START;
         int blocks = 0;
         List<int[]> cols = new ArrayList<>((List<int[]>)columns.invoke(null, s));
         cols.sort((a, b) -> a[1] != b[1] ? Integer.compare(a[1], b[1]) : Integer.compare(a[0], b[0]));
         for (int[] at : cols) {
            int t = (int)target.invoke(null, o, at[0], at[1]);
            if (s.kind.equals("level")) h = add(h, at[0] + " " + at[1] + " " + t + "\n");
            for (Object e : (List<?>)pieces.invoke(null, o, s, at[0], at[1])) {
               Map.Entry<Integer, BlockState> b = (Map.Entry<Integer, BlockState>)e;
               h = add(h, at[0] + " " + (t + b.getKey()) + " " + at[1] + " " + BlockStateParser.serialize(b.getValue()).replaceAll("\\[.*", "") + "\n");
               blocks++;
            }
         }
         ground.add(new Object[]{what, front, s.kind, s.x0, s.z0, s.x1, s.z1, s.rot, cols.size(), blocks, Long.toHexString(h)});
      }
      if (!o.preset.isEmpty()) crane(o, what, front);
   }

   /** The crane as the original puts it up over this site: its mast first, the places of its hook last. */
   static void crane(Order o, String what, int front) throws Exception {
      o.floorY = SKY;
      for (Slot s : o.slots) s.floorY = SKY;
      hidden(CREW, "putUp", ServerLevel.class, Order.class).invoke(null, level, o);
      long h = START;
      for (long l : o.crane) h = add(h, BlockPos.getX(l) + " " + (BlockPos.getY(l) - SKY) + " " + BlockPos.getZ(l) + "\n");
      boolean up = o.crane.length > 0;
      cranes.add(new Object[]{what, front, up ? BlockPos.getX(o.crane[0]) : 0, up ? BlockPos.getZ(o.crane[0]) : 0, o.crane.length, Long.toHexString(h)});
      hidden(CREW, "takeDown", ServerLevel.class, Order.class).invoke(null, level, o);
   }

   /** Ground kept for the Anvil pad, finished, in the middle of the test land. */
   static ConstructData.Site keptGround(FakePlayer who, int look, int rot, Plans.Plan plan) {
      ConstructData.Site g = new ConstructData.Site();
      g.id = 990000; g.owner = who.getUUID(); g.firm = FIRM; g.what = "launch_ground"; g.done = true;
      g.style = look; g.rot = rot; g.cx = X + 160; g.cz = Z + 150; g.floorY = GROUND;
      g.x0b = plan.x0; g.z0b = plan.z0; g.x1b = plan.x1; g.z1b = plan.z1;
      plan.blocks.forEach((q, s) -> { g.pos.add(q); g.state.add(s); });
      return g;
   }

   static Plans.Plan launchPlan(String piece, int look, int rot) { return Plans.piece(level, Catalogue.piece(piece), 0, look, rot, X + 160, Z + 150, GROUND); }

   /** Orders of another kind: a headquarters on a dock lot with what is refused there, and the Anvil pad added later. */
   static void special() throws Exception {
      FakePlayer who = FakePlayerFactory.getMinecraft(level);
      CampusData data = CampusData.get(level.getServer());
      List<Object[]> rows = new ArrayList<>(), none = new ArrayList<>();
      Claim dock = land(Claim.Kind.EXT, 990002, who), c = land(Claim.Kind.DEED, 990003, who);
      dock.lotKind = "drydock";
      PropertyData.get(level).exts.add(dock);
      for (String id : SINGLES) for (int rot = 0; rot < 4; rot++)
         order(rows, none, "dock/" + id, FIRM, rot, 0, Campus.surveySingle(who, dock.kind, dock.id, id, FIRM, X + 100, Z + 90, rot, 0), data);
      PropertyData.get(level).exts.remove(dock);
      PropertyData.get(level).deeds.add(c);
      Map<Integer, ConstructData.Site> sites = ConstructData.get(level).sites;
      for (int look : Looks.of("launch_anvil")) for (int rot = 0; rot < 4; rot++) {
         ConstructData.Site g = keptGround(who, look, rot, launchPlan("launch_ground", look, rot));
         sites.put(g.id, g);
         order(rows, none, "addon/launch_anvil", FIRM, rot, look, Campus.addon(who, c.id, g.id, "launch_anvil", FIRM, look), data);
         sites.remove(g.id);
      }
      PropertyData.get(level).deeds.remove(c);
      table("oracle/campus_special.tsv", ORDER_HEAD, rows);
   }

   /** How many blocks of the kept ground the original's own crew takes for the owner's once it has cleared and levelled it. */
   static void kept() throws Exception {
      FakePlayer who = FakePlayerFactory.getMinecraft(level);
      CampusData data = CampusData.get(level.getServer());
      Claim c = land(Claim.Kind.DEED, 990004, who);
      int look = Looks.of("launch_anvil").get(0);
      Plans.Plan ground = launchPlan("launch_ground", look, 0);
      ConstructData.Site g = keptGround(who, look, 0, ground);
      ground.blocks.forEach((q, s) -> level.setBlock(q, s, 2 | 16));
      PropertyData.get(level).deeds.add(c);
      ConstructData.get(level).sites.put(g.id, g);
      Outcome said = Campus.addon(who, c.id, g.id, "launch_anvil", FIRM, look);
      ConstructData.get(level).sites.remove(g.id);
      PropertyData.get(level).deeds.remove(c);
      if (!said.ok()) throw new IllegalStateException(said.say());
      Order o = data.orders.remove(data.nextId - 1);
      o.floorY = GROUND;
      o.gen = new int[(o.x1 - o.x0 + 1) * (o.z1 - o.z0 + 1)];
      Arrays.fill(o.gen, GROUND);
      LongOpenHashSet logs = new LongOpenHashSet();
      for (String step : new String[]{"clear", "level"}) {
         Method m = hidden(WORK, step, ServerLevel.class, Order.class, LongOpenHashSet.class, int.class, int.class);
         for (int z = o.z0; z <= o.z1; z++) for (int x = o.x0; x <= o.x1; x++) m.invoke(null, level, o, logs, x, z);
      }
      Class<?> cell = Class.forName(WORK + "$Cell");
      Method cells = hidden(WORK, "cells", Plans.Plan.class, boolean.class, boolean.class);
      Method blocked = hidden(WORK, "blocked", ServerLevel.class, Order.class, LongOpenHashSet.class, cell);
      List<Object[]> rows = new ArrayList<>();
      for (boolean low : new boolean[]{true, false}) {
         List<?> all = (List<?>)cells.invoke(null, launchPlan("launch_anvil", look, 0), low, false);
         int n = 0;
         for (Object at : all) if ((boolean)blocked.invoke(null, level, o, logs, at)) n++;
         rows.add(new Object[]{look, flag(low), all.size(), n, o.hard.cardinality(), o.tall.cardinality()});
      }
      table("oracle/campus_kept.tsv", "look low cells blocked hard tall", rows);
   }

   /** The price a machine keeps when the installer sets it down: every item of the spots, one after the other on a floor in the air. */
   static void stamps() throws Exception {
      String install = "net.indcomplex.turnkey.install.Install";
      Method place = hidden(install, "place", ServerLevel.class, Placed.class, InstallData.Line.class);
      Method origin = hidden(install, "origin", BlockPos.class, Direction.class, MachineType.class), type = hidden("net.indcomplex.turnkey.install.Rooms", "type", String.class);
      Map<String, Spot> items = new TreeMap<>();
      for (Catalogue.Piece p : Catalogue.pieces()) for (int style : stylesOf(p)) for (Spot s : Rooms.spots(level, p.id(), 0, style)) if (Install.price(s) > 0) items.putIfAbsent(s.item(), s);
      BlockPos low = new BlockPos(X + 40, SKY, Z + 40);
      List<Object[]> rows = new ArrayList<>();
      for (Spot s : items.values()) {
         for (BlockPos q : BlockPos.betweenClosed(low.offset(-24, -1, -24), low.offset(24, 16, 24)))
            level.setBlock(q, (q.getY() < SKY ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 2 | 16);
         InstallData.Line l = new InstallData.Line();
         l.item = s.item(); l.paid = Install.total(s); l.account = new Account(new UUID(0, 7), "");
         Object why = place.invoke(null, level, new Placed(0, s, low, low.offset(s.w() - 1, s.h() - 1, s.d() - 1), Direction.SOUTH), l);
         MachineType t = (MachineType)type.invoke(null, s.item());
         BlockPos at = t == null ? low : (BlockPos)origin.invoke(null, low, Direction.SOUTH, t);
         rows.add(new Object[]{s.item(), Install.price(s), l.paid, level.getBlockEntity(at) instanceof MultiblockBlockEntity m ? m.listPaid() : 0, why});
      }
      table("oracle/turnkey_stamps.tsv", "item price paid kept why", rows);
   }

   /** Which blocks belong to a foundation (0), to the building on it (1), and to the foundation of a headquarters on a dock (2). */
   static void cells() throws Exception {
      Method cells = hidden(WORK, "cells", Plans.Plan.class, boolean.class, boolean.class);
      List<Object[]> rows = new ArrayList<>();
      int turn = 0;
      for (Catalogue.Piece p : Catalogue.pieces()) for (int style : stylesOf(p)) {
         int rot = turn++ & 3;
         Plans.Plan plan = Plans.piece(level, p, 0, style, rot, 100, -200, 64);
         if (plan == null) continue;
         for (int part = 0; part < (p.id().startsWith("hq_") ? 3 : 2); part++) {
            List<?> all = (List<?>)cells.invoke(null, plan, part != 1, part == 2);
            Map<BlockPos, String> at = new HashMap<>();
            int earth = 0;
            for (Object o : all) {
               Method pos = o.getClass().getDeclaredMethod("pos"), want = o.getClass().getDeclaredMethod("want"), footing = o.getClass().getDeclaredMethod("footing");
               for (Method m : new Method[]{pos, want, footing}) m.setAccessible(true);
               at.put((BlockPos)pos.invoke(o), BlockStateParser.serialize((BlockState)want.invoke(o)));
               if ((boolean)footing.invoke(o)) earth++;
            }
            List<BlockPos> l = new ArrayList<>(at.keySet());
            l.sort((a, b) -> a.getY() != b.getY() ? Integer.compare(a.getY(), b.getY()) : a.getZ() != b.getZ() ? Integer.compare(a.getZ(), b.getZ()) : Integer.compare(a.getX(), b.getX()));
            long h = START;
            for (BlockPos q : l) h = add(h, q.getX() + " " + q.getY() + " " + q.getZ() + " " + at.get(q) + "\n");
            rows.add(new Object[]{p.id(), style, rot, part, plan.x0, plan.z0, plan.x1, plan.z1, all.size(), earth, Long.toHexString(h)});
         }
      }
      table("oracle/campus_cells.tsv", "piece style rot part x0 z0 x1 z1 cells earth hash", rows);
   }

   static void launch() throws Exception {
      String type = "net.indcomplex.turnkey.launch.LaunchOrder";
      Method buildings = hidden(type, "buildings", Catalogue.Firm.class, boolean.class), equipment = hidden(type, "equipment", int.class, boolean.class, boolean.class);
      List<Object[]> rows = new ArrayList<>();
      for (Catalogue.Firm f : Campus.firms()) for (int look : Looks.of("launch_control")) for (int n = 0; n < 4; n++)
         rows.add(new Object[]{f.id(), look, n & 1, n >> 1, buildings.invoke(null, f, (n & 1) == 1), equipment.invoke(null, look, (n & 1) == 1, n > 1)});
      table("oracle/turnkey_launch.tsv", "firm look anvil gens buildings equipment", rows);
   }
}
