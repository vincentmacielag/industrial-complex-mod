package icdump;

import java.io.PrintWriter;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.indcomplex.machine.*;
import net.indcomplex.metrology.*;
import net.indcomplex.pharmalab.BatchData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Measuring (drawings, sizes, readings, verdicts, the setup dial) and the lot records of the medicine lab, step by step. */
@Mod("icoracle")
public class LabOracle {
   static final Path OUT = Path.of("oracle");
   static int rows;

   public LabOracle() {
      NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
         try {
            measure();
            setups();
            lots();
            System.out.println("ICORACLE ok");
            System.out.flush();
            Thread.sleep(1000L);
            Runtime.getRuntime().halt(0);
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("ICORACLE failed " + t);
         }
      });
   }

   static PrintWriter file(String name, String head) throws Exception {
      PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve(name + ".tsv")));
      w.print(head.replace(' ', '\t') + "\n");
      rows = 0;
      return w;
   }
   static void row(PrintWriter w, Object... c) { StringJoiner j = new StringJoiner("\t"); for (Object o : c) j.add("" + o); w.print(j + "\n"); rows++; }
   static void done(String name) { System.out.println("ICORACLE " + name + " rows " + rows + " bad 0"); }

   static void measure() throws Exception {
      Random r = new Random(38);
      try (PrintWriter w = file("oracle_measure", "kind item tol nominal label grade seed true cal cal_verdict mic mic_verdict")) {
         Set<String> seen = new HashSet<>();
         for (Job job : Jobs.all()) {
            String item = BuiltInRegistries.ITEM.getKey(job.output().get().asItem()).toString();
            if (!item.startsWith("indcomplex:") || !seen.add(job.kind().name() + item)) continue;
            Drawing.Spec s = Drawing.of(job, item);
            for (int grade = 0; grade < 3; grade++) {
               long seed = r.nextLong();
               int size = Drawing.trueSize(s, grade, seed);
               int cal = Drawing.reading(size, 20, 10, seed * 7 + 20), mic = Drawing.reading(size, 2, 1, seed * 7 + 2);
               row(w, job.kind().name(), item.substring(11), s.tol(), s.nominal(), s.label(), grade, seed, size,
                  cal, Drawing.verdict(s, cal, 20), mic, Drawing.verdict(s, mic, 2));
            }
         }
      }
      done("oracle_measure");
   }

   static void setups() throws Exception {
      Constructor<?> make = Setup.class.getDeclaredConstructors()[0];
      make.setAccessible(true);
      Method adjust = Setup.class.getDeclaredMethod("adjust", int.class, int.class), within = Setup.class.getDeclaredMethod("within");
      Field x = Setup.class.getDeclaredField("x"), y = Setup.class.getDeclaredField("y");
      for (AccessibleObject o : new AccessibleObject[]{adjust, within, x, y}) o.setAccessible(true);
      Random r = new Random(39);
      try (PrintWriter w = file("oracle_setup", "lathe seed jaw step x y ok")) {
         for (int c = 0; c < 60; c++) {
            boolean lathe = r.nextBoolean();
            long seed = r.nextLong();
            Object s = make.newInstance(BlockPos.ZERO, "shaft", lathe, seed);
            row(w, lathe, seed, 0, 0, x.get(s), y.get(s), within.invoke(s));
            for (int i = 0; i < 12; i++) {
               int jaw = r.nextInt(6), step = r.nextInt(7);
               adjust.invoke(s, jaw, step);
               row(w, lathe, seed, jaw, step, x.get(s), y.get(s), within.invoke(s));
            }
         }
      }
      done("oracle_setup");
   }

   static void lots() throws Exception {
      Method add = null, release = null;
      for (Method m : BatchData.class.getDeclaredMethods()) { if (m.getName().equals("add")) add = m; if (m.getName().equals("release")) release = m; }
      add.setAccessible(true);
      release.setAccessible(true);
      Random r = new Random(40);
      String[] products = {"allergy_tablets", "saline_vials", "vaccine_vials"};
      try (PrintWriter w = file("oracle_lots", "step what product quantity grade owner day lots")) {
         BatchData d = new BatchData();
         for (int i = 0; i < 700; i++) {
            String p = products[r.nextInt(3)];
            int n = 1 + r.nextInt(12), grade = r.nextInt(3), who = r.nextInt(3);
            UUID owner = who == 0 ? null : new UUID(0, who);
            boolean pack = r.nextInt(5) < 3;
            if (pack) add.invoke(d, p, n, owner, (long) i / 9); else release.invoke(d, p, n, grade, owner, (long) i / 9);
            StringJoiner all = new StringJoiner("|");
            // the whole list now and then, else the last ones: enough to catch any step that goes wrong
            int from = i % 50 == 49 ? 0 : Math.max(0, d.lots.size() - 6);
            for (BatchData.Lot l : d.lots.subList(from, d.lots.size()))
               all.add(l.number + ":" + l.product + ":" + l.quantity + ":" + l.grade + ":" + l.state + ":" + l.day + ":" + (l.owner == null ? 0 : l.owner.getLeastSignificantBits()));
            row(w, i, pack ? "pack" : "check", p, n, grade, who, i / 9, all);
         }
      }
      done("oracle_lots");
   }
}