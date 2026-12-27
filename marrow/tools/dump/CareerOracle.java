package icdump;

import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.indcomplex.economy.ContractBoard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** The original's careers: what a cycle teaches, who sits behind sealed bids, project values and site plans; writes ./oracle/career_*.tsv. */
@Mod("iccareer")
public class CareerOracle {
   public CareerOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

   static void table(String name, String head, List<Object[]> rows) throws Exception {
      Files.createDirectories(Path.of("oracle"));
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("oracle", name + ".tsv")))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < r.length; i++) b.append(i > 0 ? "\t" : "").append(r[i]);
            w.print(b + "\n");
         }
      }
      System.out.println("ICCAREER " + name + " rows " + rows.size());
   }

   static Method method(String cls, String name, Class<?>... args) throws Exception {
      Method m = Class.forName("net.indcomplex.prog3." + cls).getDeclaredMethod(name, args);
      m.setAccessible(true);
      return m;
   }

   void started(ServerStartedEvent e) {
      try {
         List<Object[]> xp = new ArrayList<>(), bids = new ArrayList<>(), plans = new ArrayList<>(), worth = new ArrayList<>();
         Method value = method("Skills", "value", int.class, int.class);
         for (int tier = 0; tier <= 5; tier++) for (int ticks : new int[]{1, 60, 100, 120, 199, 200, 333, 450, 800, 1200, 2400, 9000, 60000}) xp.add(new Object[]{ticks, tier, value.invoke(null, ticks, tier)});
         var f = Class.forName("net.indcomplex.prog3.Rivals").getDeclaredField("SIZE");
         f.setAccessible(true);
         int[] size = (int[]) f.get(null), grown = {1, 3, 5, 2, 4};
         String[] items = {"military_ammo_crate", "loaded_server_rack", "logic_device_wafer", "night_eye_drops", "inconel_turbopump_impeller", "helicopter", "hardened_gear", "marine_engine", "mini_tank"};
         for (int big = 0; big < 2; big++) {
            if (big == 1) System.arraycopy(grown, 0, size, 0, 5);
            for (int id = 1; id <= 150; id++) {
               ContractBoard.Contract c = new ContractBoard.Contract();
               c.id = id; c.qty = 4; c.budget = 500 + id * 137L; c.item = "indcomplex:" + items[id % items.length];
               StringBuilder b = new StringBuilder();
               for (var x : ContractBoard.rivalBids(c).entrySet()) b.append(b.length() > 0 ? "|" : "").append(x.getKey()).append(':').append(x.getValue());
               bids.add(new Object[]{big, id, items[id % items.length], c.budget, b});
            }
         }
         java.util.Arrays.fill(size, 1);
         Method plan = method("Designs", "plan", int.class, int.class), worthOf = method("Projects", "value", int.class);
         for (int type = 0; type < 3; type++) {
            worth.add(new Object[]{type, worthOf.invoke(null, type)});
            for (int stage = 0; stage <= 4; stage++) {
               Object p = plan.invoke(null, type, stage);
               var bf = p.getClass().getDeclaredField("blocks");
               bf.setAccessible(true);
               Map<String, long[]> sums = new TreeMap<>();
               for (var x : ((Map<BlockPos, BlockState>) bf.get(p)).entrySet()) {
                  long[] s = sums.computeIfAbsent(BuiltInRegistries.BLOCK.getKey(x.getValue().getBlock()).toString(), k -> new long[5]);
                  int bx = x.getKey().getX(), by = x.getKey().getY(), bz = x.getKey().getZ();
                  s[0]++; s[1] += bx; s[2] += by; s[3] += bz; s[4] += (bx + 3L) * (by * 7L + 5) * (bz * bz + 11L);
               }
               for (var x : sums.entrySet()) plans.add(new Object[]{type, stage, x.getKey(), x.getValue()[0], x.getValue()[1], x.getValue()[2], x.getValue()[3], x.getValue()[4]});
            }
         }
         table("career_xp", "ticks tier xp", xp);
         table("career_rivals", "grown id item budget bids", bids);
         table("career_plans", "type stage block count sum_x sum_y sum_z mix", plans);
         table("career_projects", "type value", worth);
      } catch (Exception x) { x.printStackTrace(); }
      e.getServer().halt(false);
   }
}
