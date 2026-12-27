package icdump;

import java.util.Arrays;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** What it costs to ask the generator for the height of land nobody has been to. Writes nothing but its log. Wants a normal world. */
@Mod("icheight")
public class HeightCost {
   public HeightCost() { NeoForge.EVENT_BUS.addListener(this::started); }

   void started(ServerStartedEvent e) {
      try {
         ServerLevel lv = e.getServer().overworld();
         ServerChunkCache cs = lv.getChunkSource();
         var gen = cs.getGenerator();
         var rs = cs.randomState();
         // three rounds, so that the last ones are of warm code; places 20 m apart, as the search looks
         for (int round = 0; round < 3; round++) {
            for (int what = 0; what < 2; what++) {
               int n = 2000;
               long[] ns = new long[n];
               for (int i = 0; i < n; i++) {
                  int x = 40000 + round * 9000 + what * 3000 + i % 50 * 20, z = 40000 + i / 50 * 20;
                  long t = System.nanoTime();
                  int h = gen.getFirstFreeHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, lv, rs);
                  if (what == 1) gen.getBiomeSource().getNoiseBiome(x >> 2, h >> 2, z >> 2, rs.sampler());
                  ns[i] = System.nanoTime() - t;
               }
               long sum = Arrays.stream(ns).sum();
               Arrays.sort(ns);
               System.out.println("ICHEIGHT round " + round + (what == 0 ? " height" : " height and biome") + " mean " + sum / n / 1000 + " us, median " + ns[n / 2] / 1000
                  + ", p95 " + ns[n * 95 / 100] / 1000 + ", p99 " + ns[n * 99 / 100] / 1000 + ", most " + ns[n - 1] / 1000);
            }
         }
         System.out.println("ICHEIGHT ok");
      } catch (Throwable t) {
         t.printStackTrace();
         System.out.println("ICHEIGHT failed " + t);
      }
   }
}