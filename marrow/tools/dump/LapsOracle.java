package icdump;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.indcomplex.karts.LapRules;
import net.indcomplex.karts.TrackData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** The original's lap rules and record lists, with made-up drivers; writes ./oracle/laps_*.tsv. */
@Mod("iclaps")
public class LapsOracle {
   public LapsOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

   static void table(String name, String head, List<Object[]> rows) throws Exception {
      Files.createDirectories(Path.of("oracle"));
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("oracle", name + ".tsv")))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < r.length; i++) b.append(i > 0 ? "\t" : "").append(r[i] instanceof Double d ? Long.toString(Double.doubleToRawLongBits(d)) : r[i] instanceof Boolean t ? (t ? "1" : "0") : String.valueOf(r[i]));
            w.print(b + "\n");
         }
      }
      System.out.println("ICLAPS " + name + " rows " + rows.size());
   }

   void started(ServerStartedEvent e) {
      try {
         Random rnd = new Random(11);
         List<Object[]> cross = new ArrayList<>(), text = new ArrayList<>(), rec = new ArrayList<>(), gates = new ArrayList<>(), longs = new ArrayList<>();
         for (int run = 0; run < 12; run++) {
            int n = run == 0 ? 1 : 2 + rnd.nextInt(5);
            long least = 2000 + rnd.nextInt(4000), now = rnd.nextInt(100000);
            LapRules r = new LapRules(n, least);
            int at = 0;
            for (int i = 0; i < 90; i++) {
               now += 100 + rnd.nextInt(1800);
               int g = rnd.nextInt(7) == 0 ? rnd.nextInt(n + 1) : at;
               at = (g + 1) % n;
               LapRules.Event ev = r.cross(g, now);
               cross.add(new Object[]{run, n, least, g, now, ev.ordinal(), r.next, r.valid, r.startedAt, r.lastLap, r.laps});
            }
         }
         for (int i = 0; i < 60; i++) { long ms = i < 20 ? i * 5003L : rnd.nextInt(700000); text.add(new Object[]{ms, LapRules.time(ms)}); }
         ServerLevel lv = e.getServer().overworld();
         TrackData data = TrackData.get(e.getServer());
         for (int k = 0; k < 6; k++) {
            TrackData.Track t = data.make(lv, new BlockPos(k, 100, 0));
            int n = 2 + rnd.nextInt(5);
            for (int g = 0; g < n; g++) {
               long[] row = new long[1 + rnd.nextInt(6)];
               int x = rnd.nextInt(200) - 100, y = 60 + rnd.nextInt(10), z = rnd.nextInt(200) - 100;
               for (int i = 0; i < row.length; i++) { row[i] = new BlockPos(x + i, y, z).asLong(); gates.add(new Object[]{k, g, x + i, y, z}); }
               t.gates.add(row);
            }
            longs.add(new Object[]{k, t.loopLength()});
         }
         TrackData.Track t = data.make(lv, new BlockPos(99, 100, 0));
         for (int i = 0; i < 160; i++) {
            int who = rnd.nextInt(14);
            String car = new String[]{"kart", "race", "bike"}[rnd.nextInt(3)];
            long ms = 20000 + rnd.nextInt(60) * 250L;
            boolean top = t.record(car, new UUID(0, who), "D" + who, ms);
            StringBuilder list = new StringBuilder();
            for (TrackData.Rec r : t.best.get(car)) list.append(list.isEmpty() ? "" : "|").append(r.name()).append('=').append(r.millis());
            rec.add(new Object[]{car, who, ms, top, list});
         }
         table("laps_cross", "run gates least gate now event next counts from last laps", cross);
         table("laps_text", "ms text", text);
         table("laps_gates", "track gate x y z", gates);
         table("laps_length", "track length", longs);
         table("laps_best", "vehicle driver ms top list", rec);
         System.out.println("ICLAPS ok");
      } catch (Throwable x) {
         x.printStackTrace();
         System.out.println("ICLAPS failed " + x);
      }
   }
}
