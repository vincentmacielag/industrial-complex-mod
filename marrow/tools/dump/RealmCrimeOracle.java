package icdump;

import com.mojang.authlib.GameProfile;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.indcomplex.core.Hooks;
import net.indcomplex.crime.Jewelry;
import net.indcomplex.fencerun.FenceRun;
import net.indcomplex.pharma.PharmaLabs;
import net.indcomplex.security.SecItems;
import net.indcomplex.townlife.Ledger;
import net.indcomplex.townlife.NetworkData;
import net.indcomplex.townlife.Talk;
import net.indcomplex.underworld.Fac;
import net.indcomplex.underworld.Fences;
import net.indcomplex.underworld.Hot;
import net.indcomplex.underworld.Underworld;
import net.indcomplex.underworld.UwData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ServerLevelData;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Crime groups, their fences and stashes, the launderer and the courier, computed by the original mod. */
@Mod("icrealmcrimeoracle")
public class RealmCrimeOracle {
   static int ticks = 0;
   static final List<String> PAID = new ArrayList<>();
   static final List<String> NEWS = new ArrayList<>();

   public RealmCrimeOracle() {
      NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
         ServerLevel level = e.getServer().overworld();
         ticks++;
         if (ticks > 1) return;
         for (int x = -11; x <= 11; x++) for (int z = -11; z <= 11; z++) { level.setChunkForced(x, z, true); level.getChunk(x, z); }
         try {
            Hooks.deposit = (p, amount, why) -> PAID.add(amount + "@" + why);
            Hooks.charge = (p, amount, why) -> { PAID.add("-" + amount + "@" + why); return true; };
            Hooks.postNews = (l, kind, text, at) -> NEWS.add(text.getString());
            goods();
            rolls();
            underworld(level);
            launderer(level);
            courier(level);
            System.out.println("icrealmcrimeoracle ok");
            System.out.flush();
            Runtime.getRuntime().halt(0);
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("icrealmcrimeoracle failed " + t);
         }
      });
   }

   static class Player extends FakePlayer {
      final List<String> said = new ArrayList<>();
      boolean sneak;

      Player(ServerLevel level, int id) { super(level, new GameProfile(new UUID(0L, id), "P" + id)); }
      @Override public void displayClientMessage(Component m, boolean bar) { said.add(m.getString()); }
      @Override public void sendSystemMessage(Component m) { said.add(m.getString()); }
      @Override public boolean isShiftKeyDown() { return sneak; }
      @Override public boolean isAlive() { return true; }
      String take() { String s = String.join("|", said); said.clear(); return s; }
   }

   static Field field(Class<?> c, String name) throws Exception {
      Field f = c.getDeclaredField(name);
      f.setAccessible(true);
      return f;
   }

   static Method method(Class<?> c, String name, Class<?>... types) throws Exception {
      Method m = c.getDeclaredMethod(name, types);
      m.setAccessible(true);
      return m;
   }

   static PrintWriter open(String name, String head) throws Exception {
      Files.createDirectories(Path.of("oracle"));
      PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("oracle", name + ".tsv")));
      w.print(head.replace(' ', '\t') + "\n");
      return w;
   }

   static void line(PrintWriter w, Object... cells) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < cells.length; i++) b.append(i > 0 ? "\t" : "").append(cells[i]);
      w.print(b + "\n");
   }

   static void clock(ServerLevel level, long time) { ((ServerLevelData)level.getLevelData()).setGameTime(time); }

   @SuppressWarnings("unchecked")
   static void join(ServerLevel level, ServerPlayer p) throws Exception {
      ((List<ServerPlayer>)field(ServerLevel.class, "players").get(level)).add(p);
      Class<?> pl = Class.forName("net.minecraft.server.players.PlayerList");
      Object list = level.getServer().getPlayerList();
      ((List<ServerPlayer>)field(pl, "players").get(list)).add(p);
      ((Map<UUID, ServerPlayer>)field(pl, "playersByUUID").get(list)).put(p.getUUID(), p);
   }

   static String paid() { String s = String.join("|", PAID); PAID.clear(); return s; }

   // ---- a pack written as item:count:mark, the mark being a crime group or "stolen" ----
   static String pack(ServerPlayer p) {
      List<String> out = new ArrayList<>();
      for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
         ItemStack s = p.getInventory().getItem(i);
         if (!s.isEmpty()) out.add(show(s));
      }
      return String.join("|", out);
   }

   static String show(ItemStack s) {
      String mark = Hot.is(s) ? Hot.from(s) : Jewelry.isStolen(s) ? "stolen" : "";
      Long v = s.get(SecItems.LOOT_VALUE.get());
      return BuiltInRegistries.ITEM.getKey(s.getItem()).getPath() + ":" + s.getCount() + ":" + (v != null ? v : mark);
   }

   static ItemStack random(Random r) {
      List<String> kinds = new ArrayList<>(Hot.VALUE.keySet()), groups = Fac.ids();
      int what = r.nextInt(10);
      if (what < 6) return Hot.make(kinds.get(r.nextInt(kinds.size())), 1 + r.nextInt(16), r.nextInt(5) == 0 ? "" : groups.get(r.nextInt(groups.size())));
      if (what == 6) return SecItems.cash(100 + r.nextInt(5000));
      if (what == 7) return new ItemStack(r.nextBoolean() ? SecItems.GOLD_BAR.get() : SecItems.BEARER_BOND.get(), 1 + r.nextInt(8));
      Item jewel = List.of(Jewelry.RING.get(), Jewelry.NECKLACE.get(), Jewelry.WATCH.get(), Jewelry.GEM.get(), Jewelry.PHONE.get()).get(r.nextInt(5));
      return what == 8 ? Jewelry.stolen(jewel, 1 + r.nextInt(16)) : new ItemStack(jewel, 1 + r.nextInt(16));
   }

   static void fill(ServerPlayer p, Random r) {
      p.getInventory().clearContent();
      int n = r.nextInt(7);
      for (int i = 0; i < n; i++) p.getInventory().setItem(i * 3, random(r));
   }

   static void goods() throws Exception {
      try (PrintWriter w = open("realm_uw_goods", "type item label value")) {
         for (String k : Hot.VALUE.keySet())
            line(w, k, BuiltInRegistries.ITEM.getKey(Hot.ITEMS.get(k).get()).getPath(), Hot.LABEL.get(k), Hot.VALUE.get(k));
      }
      try (PrintWriter w = open("realm_uw_wants", "faction good want rank")) {
         for (Fac f : Fac.ALL.values()) {
            List<String> ks = new ArrayList<>(f.wants().keySet());
            ks.sort((a, b) -> Double.compare(f.want(b), f.want(a)));
            for (String k : ks) line(w, f.id(), k, f.want(k), ks.indexOf(k));
         }
      }
   }

   static void rolls() throws Exception {
      try (PrintWriter w = open("realm_uw_rolls", "lab faction value seed loot")) {
         Random r = new Random(3);
         List<String> groups = Fac.ids();
         for (int i = 0; i < 900; i++) {
            boolean lab = i % 3 == 0;
            Fac f = Fac.get(groups.get(r.nextInt(6)));
            long value = r.nextInt(i % 7 == 0 ? 3000 : 60000), seed = r.nextLong();
            List<ItemStack> out = lab ? PharmaLabs.loot(f, value, new Random(seed)) : Hot.roll(f, value, new Random(seed));
            List<String> cells = new ArrayList<>();
            for (ItemStack s : out) cells.add(show(s));
            line(w, lab, f.id(), value, seed, String.join("|", cells));
         }
      }
   }

   // ---- sites, robberies, fences, jobs, being found and being warned ----
   static final int[][] AT = {{0, 0}, {90, 10}, {-80, 60}, {20, -110}, {-90, -90}, {110, 110}, {60, 58}};

   static void site(UwData d, int i, Random r) throws Exception {
      UwData.Site s = new UwData.Site();
      s.id = d.newId();
      s.faction = Fac.ids().get(i % 6);
      s.tier = 1 + i % 3;
      s.kind = i == 6 ? "drug_lab" : new String[]{"stash_house", "warehouse", "compound"}[i % 3];
      s.centre = new BlockPos(AT[i][0], 125, AT[i][1]).asLong();
      s.radius = 9 + r.nextInt(12);
      s.goodsPot = 20000 + r.nextInt(120000);
      s.cashPot = 4000 + r.nextInt(80000);
      s.guards = 0;
      s.city = i % 2 == 0;
      s.name = "Site " + s.id;
      for (int k = 0; k < (i == 4 ? 0 : 2 + i % 3); k++) {
         UwData.Crate c = new UwData.Crate();
         c.pos = new BlockPos(AT[i][0] + k, 125, AT[i][1] + 2).asLong();
         c.cash = k == 1;
         s.crates.add(c);
      }
      d.sites.add(s);
   }

   static String players(UwData d, List<Player> ps) {
      List<String> out = new ArrayList<>();
      for (Player p : ps) {
         StringBuilder b = new StringBuilder();
         for (String f : Fac.ids()) b.append(d.stored(p.getUUID(), f)).append(",").append(d.heat(p.getUUID(), f)).append(",");
         CompoundTag j = d.job(p.getUUID());
         b.append(d.known(p.getUUID()).stream().map(String::valueOf).reduce("", (a, c) -> a + c)).append(",");
         b.append(j == null ? "" : j.getString("f") + "/" + j.getString("t") + "/" + j.getLong("dl") + "/" + j.getLong("pay"));
         out.add(b.toString());
      }
      return String.join("|", out);
   }

   static void underworld(ServerLevel level) throws Exception {
      MinecraftServer server = level.getServer();
      UwData d = UwData.get(server);
      NetworkData ledger = NetworkData.get(server);
      d.sites.clear();
      Random r = new Random(1234);
      for (int i = 0; i < AT.length; i++) site(d, i, r);
      try (PrintWriter w = open("realm_uw_sites", "id faction tier kind name x y z radius city goods_pot cash_pot crates")) {
         for (UwData.Site s : d.sites) {
            List<String> cs = new ArrayList<>();
            for (UwData.Crate c : s.crates) { BlockPos q = BlockPos.of(c.pos); cs.add(q.getX() + "," + q.getY() + "," + q.getZ() + "," + c.cash); }
            line(w, s.id, s.faction, s.tier, s.kind, s.name, s.pos().getX(), s.pos().getY(), s.pos().getZ(), s.radius, s.city, s.goodsPot, s.cashPot, String.join("|", cs));
         }
      }
      List<Player> ps = List.of(new Player(level, 1), new Player(level, 2), new Player(level, 3));
      Method tick = method(Underworld.class, "tick", ServerTickEvent.Post.class);
      Method upkeep = method(Underworld.class, "upkeep", MinecraftServer.class, ServerLevel.class);
      Method rumors = method(Underworld.class, "rumors", ServerLevel.class, BlockPos.class, ServerPlayer.class);
      Field count = field(MinecraftServer.class, "tickCount");
      ServerTickEvent.Post event = new ServerTickEvent.Post(() -> true, server);
      long time = 100000;
      String[] ops = {"sell", "sell", "sell", "talk", "talk", "take", "crack", "crack", "crack", "walk", "walk", "decay", "restock", "standing", "heat", "ledger", "rumour"};
      try (PrintWriter w = open("realm_uw_ops", "time op who a b c seed rep pack x y z said paid news pack_after players sites")) {
         for (int step = 0; step < 4000; step++) {
            time += r.nextInt(12) == 0 ? r.nextInt(30000) : r.nextInt(700);
            clock(level, time);
            Player p = ps.get(r.nextInt(3));
            String op = ops[r.nextInt(ops.length)];
            int a = r.nextInt(7), b = 0, c = 0;
            long seed = r.nextInt();
            int[] at = AT[a];
            int x = at[0] + r.nextInt(100) - 50, y = 125 + (r.nextInt(6) == 0 ? r.nextInt(60) - 30 : 0), z = at[1] + r.nextInt(100) - 50;
            boolean trades = op.equals("sell") || op.equals("talk") || op.equals("take");
            if (trades) { x = at[0] + r.nextInt(24) - 8; y = 126; z = at[1] + r.nextInt(16) - 8; }
            p.setPos(x + 0.5, y, z + 0.5);
            fill(p, r);
            String before = pack(p);
            level.random.setSeed(seed);
            BlockPos desk = new BlockPos(x, y, z);
            p.sneak = op.equals("take");
            switch (op) {
               case "sell" -> Fences.sell(p, level, desk);
               case "talk", "take" -> Fences.talk(p, level, desk);
               case "crack" -> { b = r.nextInt(4); Underworld.crack(level, new BlockPos(at[0] + b, 125, at[1] + 2), p); }
               case "walk" -> {
                  level.players().clear();
                  level.players().add(p);
                  count.setInt(server, 20 * r.nextInt(50) + 5);
                  if (count.getInt(server) % 200 == 41 || count.getInt(server) % 1200 == 600) throw new IllegalStateException();
                  tick.invoke(null, event);
                  level.players().clear();
               }
               case "decay" -> { count.setInt(server, 600); tick.invoke(null, event); }
               case "restock" -> {
                  p.setPos(at[0] + 0.5, 126, at[1] + 0.5);
                  x = at[0]; y = 126; z = at[1];
                  level.players().clear();
                  level.players().add(p);
                  upkeep.invoke(null, server, level);
                  level.players().clear();
               }
               case "standing" -> { a = r.nextInt(6); b = r.nextInt(61) - 25; Underworld.addStanding(p, Fac.ids().get(a), b, "a test"); }
               case "heat" -> { a = r.nextInt(6); b = r.nextInt(70) - 20; Underworld.addHeat(p, Fac.ids().get(a), b); }
               case "ledger" -> { b = r.nextInt(121) - 10; ledger.setRep(p.getUUID(), b); }
               default -> {
                  for (Hooks.Rumor one : (List<Hooks.Rumor>)rumors.invoke(null, level, desk, p)) p.said.add(one.text());
               }
            }
            List<String> sites = new ArrayList<>();
            for (UwData.Site s : d.sites) {
               StringBuilder m = new StringBuilder();
               for (UwData.Crate k : s.crates) m.append(k.looted ? 1 : 0);
               sites.add(m + ":" + s.nextRestock);
            }
            List<String> dropped = new ArrayList<>();
            line(w, time, op, ps.indexOf(p) + 1, a, b, c, seed, ledger.rep(p.getUUID()), before, x, y, z, p.take(), paid(), String.join("|", NEWS), pack(p), players(d, ps), String.join("|", sites));
            NEWS.clear();
         }
      }
   }

   // ---- the Ledger's fence and launderer ----
   static void launderer(ServerLevel level) throws Exception {
      NetworkData ledger = NetworkData.get(level.getServer());
      Method launder = method(Ledger.class, "launder", ServerPlayer.class, NetworkData.class);
      Map<UUID, Object> sessions = (Map<UUID, Object>)field(Talk.class, "sessions").get(null);
      Random r = new Random(55);
      Player p = new Player(level, 9);
      try (PrintWriter w = open("realm_launder", "rep pack text answer paid pack_after")) {
         for (int i = 0; i < 400; i++) {
            ledger.setRep(p.getUUID(), i < 101 ? i : r.nextInt(101));
            fill(p, r);
            String before = pack(p);
            Talk.Page page = (Talk.Page)launder.invoke(null, p, ledger);
            String answer = "";
            if (page.choices.size() > 1) {
               Talk.open(p, 1, "L", "Launderer", page);
               page.choices.get(0).act().accept(p);
               Object s = sessions.get(p.getUUID());
               answer = ((Talk.Page)field(s.getClass(), "page").get(s)).text;
            }
            line(w, ledger.rep(p.getUUID()), before, page.text, answer, paid(), pack(p));
         }
      }
   }

   // ---- the courier who sells for a cut ----
   static void courier(ServerLevel level) throws Exception {
      MinecraftServer server = level.getServer();
      UwData d = UwData.get(server);
      NetworkData ledger = NetworkData.get(server);
      Random r = new Random(88);
      List<Player> ps = List.of(new Player(level, 1), new Player(level, 2), new Player(level, 3));
      for (Player p : ps) join(level, p);
      Class<?> dc = Class.forName("net.indcomplex.fencerun.FenceRun$Data");
      Object data = method(dc, "get", MinecraftServer.class).invoke(null, server);
      List<?> trips = (List<?>)field(dc, "trips").get(data);
      try (PrintWriter w = open("realm_courier", "op who a b x z pack rep list said paid pack_after trips players")) {
         for (int step = 0; step < 2500; step++) {
            Player p = ps.get(r.nextInt(3));
            String op = new String[]{"send", "send", "send", "wait", "wait", "wait", "standing", "heat", "ledger", "learn"}[r.nextInt(10)];
            int a = 0, b = 0;
            int x = r.nextInt(3000) - 1500, z = r.nextInt(3000) - 1500;
            p.setPos(x, 125, z);
            if (!op.equals("wait") || r.nextInt(4) > 0) fill(p, r);
            if (op.equals("wait") && r.nextInt(6) == 0) for (int i = 0; i < 41; i++) p.getInventory().setItem(i, new ItemStack(Jewelry.RING.get(), 16));
            String before = pack(p), list = "", said = "";
            switch (op) {
               case "send" -> {
                  List<FenceRun.Goods> all = FenceRun.list(p);
                  Set<String> keys = new HashSet<>();
                  long sale = 0;
                  a = r.nextInt(1 << 7);
                  List<String> cells = new ArrayList<>();
                  for (int i = 0; i < all.size(); i++) {
                     FenceRun.Goods g = all.get(i);
                     cells.add(g.sale + ":" + g.where + ":" + g.site + ":" + g.fac + ":" + g.seconds);
                     if ((a >> i & 1) == 1) { keys.add(g.key); sale += g.sale; }
                  }
                  list = String.join("|", cells);
                  b = r.nextInt(8) == 0 ? 1 : 0;
                  said = FenceRun.send(p, keys, sale - FenceRun.cut(sale, FenceRun.RUNNER_CUT) + b);
               }
               case "wait" -> { a = 20 * (1 + r.nextInt(400)); FenceRun.advance(p, a); }
               case "standing" -> { a = r.nextInt(6); b = r.nextInt(101) - 50; Underworld.addStanding(p, Fac.ids().get(a), b, "a test"); }
               case "heat" -> { a = r.nextInt(6); b = r.nextInt(120) - 60; Underworld.addHeat(p, Fac.ids().get(a), b); }
               case "ledger" -> { a = r.nextInt(101); ledger.setRep(p.getUUID(), a); }
               default -> { a = 1 + r.nextInt(7); if (r.nextBoolean()) d.known(p.getUUID()).add(a); else { d.known(p.getUUID()).remove(a); a = -a; } }
            }
            if (!said.isEmpty()) p.said.add(0, said);
            List<String> out = new ArrayList<>();
            for (Object t : trips) {
               UUID owner = (UUID)field(t.getClass(), "owner").get(t);
               out.add(owner.getLeastSignificantBits() + ":" + field(t.getClass(), "left").get(t) + ":" + field(t.getClass(), "back").get(t) + ":" + ((List<?>)field(t.getClass(), "items").get(t)).size());
            }
            line(w, op, ps.indexOf(p) + 1, a, b, x, z, before, ledger.rep(p.getUUID()), list, p.take(), paid(), pack(p), String.join("|", out), players(d, ps));
         }
      }
   }
}
