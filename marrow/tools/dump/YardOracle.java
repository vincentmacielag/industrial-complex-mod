package icyardoracle;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;
import net.indcomplex.shipyard.DockDef;
import net.indcomplex.shipyard.ShipModel;
import net.indcomplex.shipyard.ShipTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Expected results of the original's shipyards: every hull block of every stage, what each is made of, and where the docks lie. */
@Mod("icyardoracle")
public class YardOracle {
   static final Path OUT = Path.of("oracle");

   public YardOracle() { NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::started); }

   interface Part { void run() throws Exception; }

   void started(ServerStartedEvent e) {
      part("hulls", YardOracle::hulls);
      part("blocks", YardOracle::blocks);
      part("docks", YardOracle::docks);
   }

   static void part(String name, Part p) {
      try { p.run(); System.out.println("icyardoracle " + name + " ok"); }
      catch (Throwable t) { t.printStackTrace(); System.out.println("icyardoracle " + name + " FAILED " + t); }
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

   /** One line per stage: its blocks in order as a checksum, the first and last of them, its work and parts. */
   static void hulls() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      for (ShipTypes.Type t : ShipTypes.ALL.values()) for (int s = 0; s < ShipTypes.STAGES; s++) {
         List<int[]> cells = ShipModel.cells(t, s);
         CRC32 c = new CRC32();
         for (int[] x : cells) c.update((x[0] + "," + x[1] + "," + x[2] + "," + x[3] + ";").getBytes());
         int[] a = cells.get(0), z = cells.get(cells.size() - 1);
         StringBuilder need = new StringBuilder(), fits = new StringBuilder();
         t.stages().get(s).need().forEach((k, n) -> need.append(need.length() == 0 ? "" : "|").append(k.substring(k.indexOf(':') + 1)).append(':').append(n));
         ShipTypes.fitouts(t.id()).forEach((k, n) -> fits.append(fits.length() == 0 ? "" : "|").append(k.substring(k.indexOf(':') + 1)).append(':').append(n));
         rows.add(new Object[] {t.id() + "_" + s, t.id(), s, cells.size(), c.getValue(), a[0] + "," + a[1] + "," + a[2] + "," + a[3], z[0] + "," + z[1] + "," + z[2] + "," + z[3],
               t.stages().get(s).name(), t.stages().get(s).work(), need, t.payout(), t.keep(), ShipTypes.buyer(t.id()), fits.length() == 0 ? "-" : fits});
      }
      table("sea_hulls.tsv", "id ship stage blocks crc first last name work need payout keep buyer fits", rows);
   }

   static String text(BlockState s) {
      String all = s.toString();
      return all.substring(all.indexOf('{') + 1).replace("}", "");
   }

   /** What a number in a hull becomes, on a dock facing each way, turned over or not. */
   static void blocks() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      for (DockDef d : DockDef.list()) for (String ship : new String[] {"patrol_boat", "cargo_freighter", "corvette", "coastal_tanker", "car_ferry"})
         for (int p = 1; p <= 39; p++) {
            if (!ship.equals("patrol_boat") && p != ShipModel.TOP) continue;
            rows.add(new Object[] {d.id + "_" + ship + "_" + p, d.id, d.dir.get2DDataValue(), d.mirror, ship, p, text(ShipModel.state(p, d, ShipTypes.get(ship)))});
         }
      table("sea_hull_blocks.tsv", "id dock side mirror ship number block", rows);
   }

   /** Where each dock lies in a new world, its corners, and which ships fit. */
   static void docks() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      for (DockDef d : DockDef.list()) {
         int[] b = d.bounds();
         BlockPos m = d.center(64), q = d.basinCentre(64), one = d.at(-31, 9, 64);
         StringBuilder fits = new StringBuilder();
         for (ShipTypes.Type t : ShipTypes.ALL.values()) if (ShipTypes.fits(t, d)) fits.append(fits.length() == 0 ? "" : "|").append(t.id());
         rows.add(new Object[] {d.id, d.name, d.nation, d.size, d.price, d.x, d.z, d.dir.get2DDataValue(), d.mirror, d.L, d.hw, d.HL, d.HW, d.maxWelders,
               b[0], b[1], b[2], b[3], m.getX(), m.getZ(), q.getX(), q.getZ(), one.getX(), one.getZ(), fits});
      }
      table("sea_docks.tsv", "id name nation size price x z side mirror long half hall_long hall_wide welders x0 z0 x1 z1 mid_x mid_z basin_x basin_z at_x at_z fits", rows);
   }
}
