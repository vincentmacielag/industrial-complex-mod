package icdump;

import com.mojang.authlib.GameProfile;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.indcomplex.arms.ArmsData;
import net.indcomplex.arms.DefCo;
import net.indcomplex.arms.Runs;
import net.indcomplex.arms.Trade;
import net.indcomplex.core.Hooks;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Nation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Orders of the defense companies, gun runs and the chance of being caught, computed by the original mod. */
@Mod("icarmsoracle")
public class ArmsOracle {
   static boolean done;

   public ArmsOracle() {
      NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
         if (done) return;
         done = true;
         try {
            run(e.getServer());
            System.out.println("icarmsoracle ok");
            System.out.flush();
            Runtime.getRuntime().halt(0);
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("icarmsoracle failed " + t);
         }
      });
   }

   static Object call(Class<?> c, String name, Object... args) throws Exception {
      for (var m : c.getDeclaredMethods()) {
         if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
         m.setAccessible(true);
         return m.invoke(null, args);
      }
      throw new NoSuchMethodException(name);
   }

   static PrintWriter open(String name, String head) throws Exception {
      java.nio.file.Files.createDirectories(java.nio.file.Path.of("oracle"));
      PrintWriter w = new PrintWriter(java.nio.file.Files.newBufferedWriter(java.nio.file.Path.of("oracle", name + ".tsv")));
      w.print(head.replace(' ', '\t') + "\n");
      return w;
   }

   static void line(PrintWriter w, Object... cells) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < cells.length; i++) b.append(i > 0 ? "\t" : "").append(cells[i]);
      w.print(b + "\n");
   }

   static void war(String a, String b) throws Exception {
      var f = Trade.class.getDeclaredField("testWars");
      f.setAccessible(true);
      f.set(null, a.isEmpty() ? Set.of() : Set.of(a + "|" + b));
   }

   static String bare(String id) { return id.replace("indcomplex:", ""); }

   static void run(MinecraftServer server) throws Exception {
      ServerLevel lv = server.overworld();
      Random r = new Random(32);
      List<Nation> nations = Nation.list();
      long seed = lv.getSeed();
      try (PrintWriter w = open("arms_guess", "item guess list")) {
         for (DefCo.Cat c : DefCo.Cat.values()) for (String id : c.items) line(w, bare(id), call(Trade.class, "fallback", id), Trade.listPrice(id));
      }
      ArmsData data = new ArmsData();
      try (PrintWriter w = open("arms_orders", "seed day company standing a b orders")) {
         for (int i = 0; i < 400; i++) {
            List<DefCo.Co> all = new ArrayList<>(DefCo.ALL.values());
            DefCo.Co co = all.get(i % all.size());
            long day = i < 200 ? i / 20 : r.nextInt(5000);
            int standing = r.nextInt(131) - 30;
            boolean fight = r.nextInt(3) == 0;
            String a = fight ? co.nation() : "", b = fight ? nations.get(r.nextInt(nations.size())).id() : "";
            if (a.equals(b)) { a = ""; b = ""; }
            war(a, b);
            StringBuilder out = new StringBuilder();
            for (Trade.Order o : Trade.orders(server, data, co, day, standing))
               out.append(out.length() > 0 ? ";" : "").append(bare(o.item())).append(',').append(o.qty()).append(',').append(o.unit()).append(',').append(o.premium() ? 1 : 0);
            line(w, seed, day, co.id(), standing, a, b, out);
         }
      }
      FactionData fd = FactionData.get(lv);
      fd.sites.clear();
      StringBuilder sites = new StringBuilder();
      for (int k = 0; k < 2; k++) for (Nation n : nations) {
         int x = r.nextInt(16000) - 8000, z = r.nextInt(16000) - 8000;
         fd.sites.add(new FactionData.Site(n.id(), k == 0, x, 64, z, "S" + k));
         sites.append(sites.length() > 0 ? ";" : "").append(n.id()).append(',').append(x).append(',').append(z);
      }
      BlockPos spawn = lv.getSharedSpawnPos();
      try (PrintWriter w = open("arms_offers", "seed day a b spawn_x spawn_z sites at source buyer goods value crate own night x z")) {
         for (int i = 0; i < 40; i++) {
            long day = i < 20 ? i : r.nextInt(5000);
            Nation a = nations.get(r.nextInt(nations.size())), b = nations.get(r.nextInt(nations.size()));
            boolean fight = i % 2 == 0 && a != b;
            war(fight ? a.id() : "", fight ? b.id() : "");
            int at = 0;
            for (Runs.Offer o : Runs.offers(lv, day))
               line(w, seed, day, fight ? a.id() : "", fight ? b.id() : "", spawn.getX(), spawn.getZ(), i == 0 && at == 0 ? sites : "", at++, o.source(), o.buyer(),
                       bare(String.join(";", o.goods())), o.value(), o.crateReward(), o.ownReward(), o.night() ? 1 : 0, o.x(), o.z());
         }
      }
      try (PrintWriter w = open("arms_anger", "buyer enemy value gain anger")) {
         for (int i = 0; i < 200; i++) {
            List<DefCo.Co> all = new ArrayList<>(DefCo.ALL.values());
            DefCo.Co co = all.get(r.nextInt(all.size()));
            String foe = nations.get(r.nextInt(nations.size())).id();
            boolean fight = r.nextBoolean() && !foe.equals(co.nation());
            war(fight ? co.nation() : "", fight ? foe : "");
            long v = (long) Math.pow(10, 1 + r.nextDouble() * 4);
            line(w, co.nation(), fight ? foe : "", v, Trade.gainFor(co, v), fight ? Trade.penaltyFor(foe, v) : 0);
         }
      }
      ServerPlayer p = new FakePlayer(lv, new GameProfile(new UUID(0L, 7L), "Ann"));
      try (PrintWriter w = open("arms_catch", "side a b heat looks seen lands walked patrols night past catcher chance")) {
         for (int i = 0; i < 300; i++) {
            ArmsData.P pd = new ArmsData.P();
            ArmsData.Run q = new ArmsData.Run();
            q.side = nations.get(r.nextInt(nations.size())).id();
            String foe = nations.get(r.nextInt(nations.size())).id();
            boolean fight = r.nextBoolean() && !foe.equals(q.side);
            war(fight ? q.side : "", fight ? foe : "");
            long now = lv.getGameTime();
            pd.heat = r.nextInt(101); pd.heatStamp = now;
            q.samples = r.nextInt(12);
            StringBuilder lands = new StringBuilder();
            for (int k = 0; k < Math.min(3, q.samples); k++) {
               String n = nations.get(r.nextInt(nations.size())).id();
               double much = 1 + r.nextInt(300) / 100.0;
               if (q.terr.containsKey(n)) continue;
               q.terr.put(n, much); q.expo += much;
               lands.append(lands.length() > 0 ? ";" : "").append(n).append(',').append(much);
            }
            q.patrol = r.nextInt(4);
            int patrols = r.nextInt(7);
            boolean night = r.nextBoolean();
            Hooks.townNight = l -> night;
            String past = "";
            if (r.nextInt(3) == 0) { past = r.nextBoolean() ? foe : q.side; pd.hist.add(new ArmsData.Hist(past, now)); }
            line(w, q.side, fight ? q.side : "", fight ? foe : "", pd.heat, q.samples, q.expo, lands, q.patrol, patrols, night ? 1 : 0, past, Runs.catcher(q), Runs.catchChance(p, pd, q, patrols, null));
         }
      }
   }
}