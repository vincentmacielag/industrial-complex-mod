package icseaoracle;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.indcomplex.naval.FreightJobs;
import net.indcomplex.naval.Naval;
import net.indcomplex.naval.NavalData;
import net.indcomplex.naval.NpcShip;
import net.indcomplex.naval.PortBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Expected results of the original's ports, freight jobs and container ship, written by calling them. */
@Mod("icseaoracle")
public class SeaOracle {
   static final Path OUT = Path.of("oracle");
   static ServerLevel level;

   public SeaOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

   interface Part { void run() throws Exception; }

   void started(ServerStartedEvent e) {
      level = e.getServer().overworld();
      part("ports", SeaOracle::ports);
      part("offers", SeaOracle::offers);
      part("missing", SeaOracle::missing);
      part("visit", SeaOracle::visit);
   }

   static void part(String name, Part p) {
      try { p.run(); System.out.println("icseaoracle " + name + " ok"); }
      catch (Throwable t) { t.printStackTrace(); System.out.println("icseaoracle " + name + " FAILED " + t); }
   }

   static void table(String name, String head, List<Object[]> rows) throws Exception {
      Files.createDirectories(OUT);
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve(name)))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) {
            StringBuilder b = new StringBuilder();
            for (Object o : r) b.append(b.length() == 0 ? "" : "\t").append(o);
            w.print(b + "\n");
         }
      }
   }

   static BlockPos place(Random r, int i) {
      int wide = i % 2 == 0 ? 3000 : 200000;
      return new BlockPos(r.nextInt(wide * 2 + 1) - wide, 40 + r.nextInt(60), r.nextInt(wide * 2 + 1) - wide);
   }

   /** Name, hour of the ship, and where the standard port's things lie. */
   static void ports() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(11);
      for (int i = 0; i < 400; i++) {
         BlockPos o = i == 0 ? new BlockPos(-5448, 63, -1580) : place(r, i);
         Direction d = Direction.from2DDataValue(i == 0 ? 3 : i % 4);
         BlockPos dock = PortBuilder.worldPos(o, d, 5, 6, 1, o.getY()), desk = PortBuilder.worldPos(o, d, -15, -10, 1, o.getY());
         Vec3 berth = PortBuilder.berthCenter(o, d, o.getY()), crane = PortBuilder.craneBase(o, d, PortBuilder.CRANE_A, o.getY());
         rows.add(new Object[] {i, o.getX(), o.getY(), o.getZ(), d.get2DDataValue(), NavalData.nameFor(o), 1500 + (Math.abs(o.hashCode()) % 3000),
               dock.getX(), dock.getY(), dock.getZ(), desk.getX(), desk.getY(), desk.getZ(), berth.x, berth.z, crane.x, crane.y, crane.z});
      }
      table("sea_ports.tsv", "i x y z side name hour dock_x dock_y dock_z desk_x desk_y desk_z berth_x berth_z crane_x crane_y crane_z", rows);
   }

   /** Three sets of ports, their first port's offers over many days. */
   static void offers() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(12);
      for (int set = 0; set < 3; set++) {
         NavalData data = new NavalData();
         List<NavalData.Port> made = new ArrayList<>();
         for (int k = 0; k < 2 + set * 3; k++) made.add(data.ensurePort(place(r, k + set)));
         StringBuilder where = new StringBuilder();
         for (NavalData.Port p : data.ports.values()) where.append(where.length() == 0 ? "" : ",").append(p.pos.getX()).append(':').append(p.pos.getY()).append(':').append(p.pos.getZ());
         Field days = net.indcomplex.core.Days.class.getDeclaredField("day");
         days.setAccessible(true);
         net.indcomplex.core.Days.of(level);
         Object d = null;
         for (Field f : net.minecraft.world.level.storage.DimensionDataStorage.class.getDeclaredFields())
            if (java.util.Map.class.isAssignableFrom(f.getType())) {
               f.setAccessible(true);
               Object got = ((java.util.Map<?, ?>) f.get(level.getServer().overworld().getDataStorage())).get("indc_days");
               if (got != null) d = got;
            }
         for (long day : new long[] {0, 1, 2, 7, 30, 365, 5000}) {
            days.setLong(d, day);
            int n = 0;
            for (FreightJobs.Offer o : FreightJobs.offers(level, data, made.get(0)))
               rows.add(new Object[] {set + "_" + day + "_" + n, where, day, n++, net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(o.item()),
                     o.count(), o.dest().getX(), o.dest().getZ(), o.destName(), o.reward(), o.distance()});
         }
      }
      table("sea_offers.tsv", "id ports day n item count dest_x dest_z dest_name reward distance", rows);
   }

   /** What missing cargo costs, with the two prices it comes from. */
   static void missing() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      String[] goods = {"coal", "iron_ingot", "copper_ingot", "oak_log", "wheat", "sand", "cobblestone", "redstone", "clay_ball", "gunpowder"};
      for (String g : goods) for (long day : new long[] {0, 3, 50}) {
         String id = "minecraft:" + g;
         double list = Math.max(1, Math.max(net.indcomplex.economy.Prices.base(id), net.indcomplex.economy.Prices.vanillaValue(id)));
         long shop = 0;
         for (String s : net.indcomplex.economy.Catalog.suppliers()) {
            long u = net.indcomplex.economy.Catalog.unit(s, id, day, 64);
            if (u > 0 && (shop == 0 || u < shop)) shop = u;
         }
         for (int n : new int[] {0, 1, 64, 777, 2048}) rows.add(new Object[] {g + "_" + day + "_" + n, id, day, n, list, shop, FreightJobs.marketCost(id, n, day)});
      }
      table("sea_missing.tsv", "id item day count list shop cost", rows);
   }

   static Object field(Object o, String name, Object to) throws Exception {
      for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
         try {
            Field f = c.getDeclaredField(name);
            f.setAccessible(true);
            if (to != null) f.set(o, to);
            return f.get(o);
         } catch (NoSuchFieldException x) { /* in a parent */ }
      }
      throw new NoSuchFieldException(name);
   }

   /** Whole visits to a berth on each side. There is no water, so the ship keeps its height. */
   static void visit() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Method drive = NpcShip.class.getDeclaredMethod("drive", float.class, float.class);
      drive.setAccessible(true);
      for (int side = 0; side < 4; side++) {
         BlockPos o = new BlockPos(100 - side * 37, 63, -200 + side * 91);
         Direction d = Direction.from2DDataValue(side);
         Vec3 b = PortBuilder.berthCenter(o, d, 63);
         NpcShip s = Naval.NPC_SHIP.get().create(level);
         field(s, "crewSpawned", true);
         s.setVisit(new Vec3(b.x, 200, b.z), d);
         for (int t = 1; t < 9000 && !s.isRemoved(); t++) {
            int before = s.phase;
            drive.invoke(s, 0f, 0f);
            boolean gone = s.isRemoved();
            Vec3 v = s.getDeltaMovement();
            if (!gone) s.setPos(s.getX() + v.x, s.getY() + v.y, s.getZ() + v.z);
            if (t % 25 == 0 && before != 2 || before != s.phase || gone)
               rows.add(new Object[] {side + "_" + t, o.getX(), o.getZ(), side, t, s.phase, gone ? 1 : 0, s.getX(), s.getZ(), s.getYRot(), field(s, "pathT", null)});
         }
      }
      table("sea_visit.tsv", "id x z side t phase gone at_x at_z yaw path", rows);
   }
}
