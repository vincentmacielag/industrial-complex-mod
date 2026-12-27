package icdump;

import com.mojang.authlib.GameProfile;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.StringJoiner;
import java.util.UUID;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.EconData;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.prog3.Workers;
import net.indcomplex.world.IndustrialNpc;
import net.indcomplex.world.World;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.ServerLevelData;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Expected values for training, office staff and movers, computed by the original mod on the VPS. */
@Mod("icstafforacle")
public class StaffOracle {
   static int ticks = 0;

   public StaffOracle() {
      NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
         if (++ticks != 40) return;
         try {
            run(e.getServer());
            System.out.println("ICSTAFFORACLE ok");
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("ICSTAFFORACLE failed " + t);
         }
      });
   }

   static PrintWriter open(String name, String head) throws Exception { return open("oracle", name, head); }

   static PrintWriter open(String dir, String name, String head) throws Exception {
      Files.createDirectories(Path.of(dir));
      PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of(dir, name + ".tsv")));
      w.print(head.replace(' ', '\t') + "\n");
      return w;
   }

   static void line(PrintWriter w, Object... cells) {
      StringJoiner j = new StringJoiner("\t");
      for (Object o : cells) j.add(o instanceof Double d ? String.format(Locale.ROOT, "%.4f", d) : o == null ? "" : o.toString());
      w.print(j + "\n");
   }

   static Field field(Class<?> c, String name) throws Exception {
      Field f = c.getDeclaredField(name);
      f.setAccessible(true);
      return f;
   }

   static Method method(Class<?> c, String name, Class<?>... args) throws Exception {
      Method m = c.getDeclaredMethod(name, args);
      m.setAccessible(true);
      return m;
   }

   static final class Player extends FakePlayer {
      final List<String> chat = new ArrayList<>();
      Player(ServerLevel level, long id, String name) { super(level, new GameProfile(new UUID(0L, id), name)); }
      public void sendSystemMessage(Component c) { chat.add(c.getString()); }
      public void sendSystemMessage(Component c, boolean overlay) { chat.add(c.getString()); }
   }

   static final class Purse implements Hooks.Money {
      boolean allow;
      long amount;
      public boolean charge(ServerPlayer p, long a, String r) { amount = a; return allow; }
   }

   @SuppressWarnings("unchecked")
   static void join(ServerLevel level, Player p) throws Exception {
      PlayerList pl = level.getServer().getPlayerList();
      ((List<ServerPlayer>)field(PlayerList.class, "players").get(pl)).add(p);
      ((Map<UUID, ServerPlayer>)field(PlayerList.class, "playersByUUID").get(pl)).put(p.getUUID(), p);
   }

   @SuppressWarnings("unchecked")
   static void leave(ServerLevel level, Player p) throws Exception {
      PlayerList pl = level.getServer().getPlayerList();
      ((List<ServerPlayer>)field(PlayerList.class, "players").get(pl)).remove(p);
      ((Map<UUID, ServerPlayer>)field(PlayerList.class, "playersByUUID").get(pl)).remove(p.getUUID());
   }

   static void run(MinecraftServer s) throws Exception {
      ServerLevel level = s.overworld();
      ServerLevelData clock = (ServerLevelData)level.getLevelData();
      Random r = new Random(0x57AFFL);

      try (PrintWriter w = open("people", "staff", "key title wage skin most")) {
         for (StaffRole x : StaffRole.values()) line(w, x.name(), x.title, x.wage, x.skin, Crew.max(x));
      }
      try (PrintWriter w = open("people", "staff_names", "name")) {
         for (String x : (String[])field(Crew.class, "NAMES").get(null)) line(w, x);
      }
      try (PrintWriter w = open("people", "grades", "name units course_price")) {
         int[] units = (int[])field(Workers.class, "UNITS").get(null);
         long[] prices = (long[])field(Workers.class, "COURSE").get(null);
         for (int i = 0; i < units.length; i++) line(w, Workers.GRADES[i], units[i], prices[i]);
      }
      try (PrintWriter w = open("people", "staff_rules", "rule value")) {
         line(w, "course_ticks", field(Workers.class, "COURSE_TICKS").getLong(null));
         line(w, "foreman_fee", field(Workers.class, "FOREMAN_FEE").getLong(null));
         line(w, "section", field(Workers.class, "SECTION").getInt(null));
         line(w, "section_reach", field(Workers.class, "RANGE").getInt(null));
         line(w, "spending_limit", ManageData.DEFAULT_LIMIT);
      }

      Method gradeFor = method(Workers.class, "gradeFor", double.class, int.class);
      try (PrintWriter w = open("staff_grade", "units course grade")) {
         for (double units : new double[]{0, 1, 199.5, 200, 599, 600, 1499.5, 1500, 2999, 3000, 9000})
            for (int course = 0; course <= 5; course++) line(w, units, course, gradeFor.invoke(null, units, course));
      }

      Class<?> survey = Class.forName("net.indcomplex.movers.Survey");
      Method price = method(survey, "price", List.class, double.class);
      try (PrintWriter w = open("staff_move_price", "machines storage crew distance fee seconds")) {
         for (int i = 0; i < 400; i++) {
            int m = r.nextInt(i % 4 == 0 ? 120 : 12), st = r.nextInt(30), c = r.nextInt(12);
            double distance = i % 5 == 0 ? r.nextInt(400) * 25.0 : r.nextInt(80000) / 8.0;
            List<CompoundTag> units = new ArrayList<>();
            for (int k = 0; k < m + st + c; k++) {
               CompoundTag u = new CompoundTag();
               u.putString("type", k < m ? "machine" : k < m + st ? (k % 2 == 0 ? "storage" : "other") : "crew");
               units.add(u);
            }
            long[] out = (long[])price.invoke(null, units, distance);
            line(w, m, st, c, distance, out[0], out[1]);
         }
      }

      // one worker through work, courses and being foreman
      Method tag = method(Workers.class, "tag", IndustrialNpc.class);
      Method work = method(Workers.class, "work", IndustrialNpc.class, int.class);
      Method course = method(Workers.class, "course", ServerPlayer.class, String.class);
      Method promote = method(Workers.class, "promote", ServerPlayer.class, String.class);
      Hooks.Money before = Hooks.charge;
      Purse purse = new Purse();
      long game = clock.getGameTime();
      level.getChunk(0, 0);
      try (PrintWriter w = open("staff_training", "run role op arg can_pay now result charged units grade foreman trip round wage note chat")) {
         String[] roles = {"machinist", "loader", "hauler", "salesperson", "welder", "aircraft_tech", "guard"};
         for (int run = 0; run < 14; run++) {
            String role = roles[run % roles.length];
            Player owner = new Player(level, 8100 + run, "Boss" + run);
            join(level, owner);
            IndustrialNpc n = (IndustrialNpc)World.NPC.get().create(level);
            n.setup("machinist_union", role, "machinist", "Tess", new BlockPos(4, 125, 4));
            n.hireWorker(owner.getUUID(), 0, new BlockPos(4, 125, 4));
            n.moveTo(4.5, 125, 4.5, 0, 0);
            level.addFreshEntity(n);
            long now = game;
            Hooks.charge = purse;
            for (int i = 0; i < 40; i++) {
               purse.allow = r.nextInt(5) != 0;
               purse.amount = 0;
               owner.chat.clear();
               String op = new String[]{"work", "work", "course", "promote", "time"}[r.nextInt(5)], result = "";
               int arg = 0;
               switch (op) {
                  case "work" -> { arg = r.nextInt(500); work.invoke(null, n, arg); }
                  case "course" -> result = (String)course.invoke(null, owner, n.getStringUUID());
                  case "promote" -> result = (String)promote.invoke(null, owner, n.getStringUUID());
                  default -> { arg = r.nextInt(30000); now += arg; clock.setGameTime(now); Workers.tick(n, level); }
               }
               CompoundTag t = (CompoundTag)tag.invoke(null, n);
               line(w, run, role, op, arg, purse.allow, now, result, purse.amount, t.getDouble("units"), Workers.grade(n), Workers.foreman(n),
                  Workers.trip(n), Workers.round(n), n.wage(), Workers.note(n), String.join("|", owner.chat));
            }
            clock.setGameTime(game);
            n.discard();
            leave(level, owner);
         }
      } finally { Hooks.charge = before; clock.setGameTime(game); }

      // office staff of one person: hired, paid, not paid, let go, spending
      Method wages = method(Crew.class, "wages", MinecraftServer.class, String.class);
      Object days = level.getDataStorage().get(new net.minecraft.world.level.saveddata.SavedData.Factory<net.indcomplex.core.Days>(
         () -> { throw new IllegalStateException(); }, (t, g) -> { throw new IllegalStateException(); }, null), "indc_days");
      if (days == null) { net.indcomplex.core.Days.of(level); days = level.getDataStorage().get(new net.minecraft.world.level.saveddata.SavedData.Factory<net.indcomplex.core.Days>(
         () -> { throw new IllegalStateException(); }, (t, g) -> { throw new IllegalStateException(); }, null), "indc_days"); }
      Field day = field(net.indcomplex.core.Days.class, "day");
      try (PrintWriter w = open("staff_roster", "run op role amount day result balance room staff log chat")) {
         for (int run = 0; run < 30; run++) {
            Player owner = new Player(level, 8300 + run, "Chief" + run);
            join(level, owner);
            String account = "p:" + owner.getUUID();
            ManageData data = ManageData.get(s);
            data.nextId = 1 + run * 5;
            long today = 10;
            EconData.get(s).add(owner.getUUID(), 0, "x", 0);
            for (int i = 0; i < 60; i++) {
               day.setLong(days, today);
               owner.chat.clear();
               StaffRole role = StaffRole.values()[r.nextInt(7)];
               String op = new String[]{"money", "hire", "hire", "fire", "day", "day", "spend"}[r.nextInt(7)], result = "";
               long amount = 0;
               switch (op) {
                  case "money" -> { amount = r.nextInt(3000); EconData.get(s).add(owner.getUUID(), amount, "gift", 0); }
                  case "hire" -> result = Roster.api.hire(owner, account, role);
                  case "fire" -> result = Roster.api.fire(owner, account, role);
                  case "spend" -> { amount = r.nextInt(400); result = "" + Roster.api.spend(s, account, amount, "Parts"); }
                  default -> { today++; day.setLong(days, today); wages.invoke(null, s, account); }
               }
               StringJoiner staff = new StringJoiner("|");
               for (ManageData.Hire h : data.peek(account).staff) staff.add(h.id + "," + h.name + "," + h.role + "," + h.lastDay + "," + h.owed + "," + h.warned);
               line(w, run, op, role.name(), amount, today, result, EconData.get(s).balance(owner.getUUID()), Crew.room(s, account), staff,
                  String.join("|", data.peek(account).log), String.join("|", owner.chat));
            }
            leave(level, owner);
         }
      } finally { day.setLong(days, -1); }
   }
}
