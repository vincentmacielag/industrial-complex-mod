package icdump;

import java.io.PrintWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import net.indcomplex.oil.site.*;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Oil plots: what the units of the original make step by step, its pumpjack places, wages and prices. */
@Mod("icoracle")
public class RefineryOracle {
   static final Path OUT = Path.of("oracle");
   static final String[] SPOTS = {"cdu1", "cdu2", "gas1", "gas2", "dsl1", "dsl2", "jet1", "jet2", "filler1", "filler2"};

   public RefineryOracle() {
      NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
         try {
            steps();
            rest();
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

   static String csv(int[] a) { StringJoiner j = new StringJoiner(","); for (int x : a) j.add("" + x); return j.toString(); }
   static PrintWriter file(String name, String head) throws Exception {
      PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve(name + ".tsv")));
      w.print(head.replace(' ', '\t') + "\n");
      return w;
   }

   static void steps() throws Exception {
      Method step = null;
      for (Method m : OilUnits.class.getDeclaredMethods()) if (m.getName().equals("step")) step = m;
      step.setAccessible(true);
      Random r = new Random(38);
      Product[] ps = Product.values();
      int rows = 0;
      try (PrintWriter w = file("oracle_refinery", "case step units tanks operator filler off hand share limits barrel tank filled reserve states")) {
         for (int c = 0; c < 150; c++) {
            RefinerySite s = new RefinerySite("check", new UUID(0, c), "");
            OilPlantData.Plant pl = new OilPlantData.Plant();
            StringJoiner units = new StringJoiner(","), off = new StringJoiner(","), hand = new StringJoiner(","), tanks = new StringJoiner(",");
            for (String id : SPOTS) {
               if (r.nextInt(4) == 0) continue;
               s.units.put(id, OilUnits.spot(id).kind());
               units.add(id);
               if (r.nextInt(8) == 0) { pl.off.add(id); off.add(id); }
               if (r.nextInt(4) == 0) { long until = 360L * r.nextInt(30); s.handRun.put(id, until); hand.add(id + ":" + until); }
            }
            for (int i = 0; i < 8; i++) if (r.nextInt(6) == 0) { Product p = ps[r.nextInt(5)]; s.tanks.put(i, p); tanks.add(i + ":" + p.ordinal()); }
            boolean op = r.nextInt(3) != 0, fill = r.nextInt(3) != 0;
            if (op) s.staff.add(Role.REFINERY_OPERATOR);
            if (fill) s.staff.add(Role.BARREL_FILLER);
            s.jetShare = 10 * r.nextInt(11);
            for (int i = 0; i < 5; i++) if (r.nextInt(5) == 0) pl.limit[i] = new int[]{2000, 500, 100, 0}[r.nextInt(4)];
            pl.barrel = r.nextInt(3) == 0 ? r.nextInt(32) : 0b11110;
            for (Product p : ps) s.add(p, r.nextInt(3) == 0 ? 0 : (long) r.nextInt(700_000));
            for (int n = 0; n <= 24; n++) {
               if (n > 0) {
                  s.add(Product.CRUDE, 1000L * (c % 25));
                  if (n % 4 == 0) for (Product p : ps) s.toDepot(p, s.atFiller[p.ordinal()]);
                  step.invoke(null, s, pl, 360L * n, 360);
               }
               StringJoiner tank = new StringJoiner(","), st = new StringJoiner(",");
               for (Product p : ps) tank.add("" + s.amount(p));
               for (String id : SPOTS) if (s.units.containsKey(id)) st.add("" + pl.state.getOrDefault(id, 0));
               w.print(String.join("\t", "" + c, "" + n, units.toString(), tanks.toString(), "" + op, "" + fill, off.toString(), hand.toString(),
                  "" + s.jetShare, csv(pl.limit), "" + pl.barrel, tank.toString(), csv(s.atFiller), "" + pl.reserve, st.toString()) + "\n");
               rows++;
            }
         }
      }
      System.out.println("ICORACLE oracle_refinery rows " + rows + " bad 0");
   }

   static void rest() throws Exception {
      int rows = 0;
      try (PrintWriter w = file("oracle_oil_plots", "what a b value")) {
         for (OilPlots.Plot p : OilPlots.all()) {
            int i = 0;
            for (int[] at : PumpLayout.places(p.field())) { w.print("place\t" + p.id() + "\t" + i++ + "\t" + at[0] + "," + at[1] + "\n"); rows++; }
         }
         for (Role role : Role.values()) for (int n = 0; n < 45; n++) { w.print("wage\t" + role.ordinal() + "\t" + n + "\t" + OilStaff.charge(role, n) + "\n"); rows++; }
         for (Product p : Product.values()) for (int f = 20; f < 260; f += 7) { w.print("price\t" + p.ordinal() + "\t" + f + "\t" + OilStaff.unitPrice(p, f / 100.0) + "\n"); rows++; }
         for (int k = 0; k < OilInstall.KINDS; k++) { w.print("gear\t" + k + "\t0\t" + OilInstall.each(k) + "\n"); rows++; }
      }
      System.out.println("ICORACLE oracle_oil_plots rows " + rows + " bad 0");
   }
}