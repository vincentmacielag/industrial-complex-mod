package icdump;

import com.mojang.authlib.GameProfile;
import java.io.PrintWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.indcomplex.core.Hooks;
import net.indcomplex.law.Arrest;
import net.indcomplex.law.Law;
import net.indcomplex.law.LawBlocks;
import net.indcomplex.law.LawData;
import net.indcomplex.law.LawItems;
import net.indcomplex.law.LawNet;
import net.indcomplex.law.PoliceCar;
import net.indcomplex.law.PoliceDirector;
import net.indcomplex.law.PoliceHeli;
import net.indcomplex.law.PoliceOfficer;
import net.indcomplex.law.Stations;
import net.indcomplex.security.SecItems;
import net.indcomplex.security.Wanted;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ServerLevelData;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Police, arrest and station rows computed by the original mod. */
@Mod("icrealmlaworacle")
public class RealmLawOracle {
   static int ticks = 0;
   static final List<String> CHARGES = new ArrayList<>();
   static final List<String> NEWS = new ArrayList<>();
   static boolean afford = true;

   public RealmLawOracle() {
      NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
         ServerLevel level = e.getServer().overworld();
         ticks++;
         if (ticks > 1) return;
         for (int x = -11; x <= 11; x++) for (int z = -11; z <= 11; z++) level.setChunkForced(x, z, true);
         try {
            run(level);
            System.out.println("icrealmlaworacle ok");
            System.out.flush();
            Runtime.getRuntime().halt(0);
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("icrealmlaworacle failed " + t);
         }
      });
   }

   static class Player extends FakePlayer {
      final List<String> said = new ArrayList<>();
      boolean creative, spectator, dead;
      float hurtBy = 0f;

      Player(ServerLevel level, int id, String name) { super(level, new GameProfile(new UUID(0L, id), name)); }
      @Override public void displayClientMessage(Component m, boolean bar) { said.add(m.getString()); }
      @Override public void sendSystemMessage(Component m) { said.add(m.getString()); }
      @Override public boolean isCreative() { return creative; }
      @Override public boolean isSpectator() { return spectator; }
      @Override public boolean isAlive() { return !dead; }
      @Override public boolean hurt(DamageSource s, float a) { hurtBy = a; return true; }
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

   static CompoundTag tag(Object entity) {
      try {
         return (CompoundTag)entity.getClass().getMethod("getPersistentData").invoke(entity);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   static void stars(net.minecraft.world.entity.player.Player p, int n) {
      CompoundTag t = new CompoundTag();
      t.putInt("l", n);
      t.putInt("t", n == 0 ? 0 : 480);
      tag(p).put("indc_wanted", t);
   }

   @SuppressWarnings("unchecked")
   static void join(ServerLevel level, ServerPlayer p) throws Exception {
      ((List<ServerPlayer>)field(ServerLevel.class, "players").get(level)).add(p);
      Class<?> pl = Class.forName("net.minecraft.server.players.PlayerList");
      Object list = level.getServer().getPlayerList();
      ((List<ServerPlayer>)field(pl, "players").get(list)).add(p);
      ((Map<UUID, ServerPlayer>)field(pl, "playersByUUID").get(list)).put(p.getUUID(), p);
   }

   @SuppressWarnings("unchecked")
   static void leave(ServerLevel level, ServerPlayer p) throws Exception {
      ((List<ServerPlayer>)field(ServerLevel.class, "players").get(level)).remove(p);
      Class<?> pl = Class.forName("net.minecraft.server.players.PlayerList");
      Object list = level.getServer().getPlayerList();
      ((List<ServerPlayer>)field(pl, "players").get(list)).remove(p);
      ((Map<UUID, ServerPlayer>)field(pl, "playersByUUID").get(list)).remove(p.getUUID());
   }

   static void run(ServerLevel level) throws Exception {
      Hooks.charge = (p, amount, why) -> {
         if (afford) CHARGES.add(amount + "@" + why);
         return afford;
      };
      Hooks.postNews = (l, kind, text, at) -> NEWS.add(text.getString());
      stationTries(level);
      policeSteps(level);
      jailOps(level);
      hits(level);
      picks(level);
   }

   // ---- where a new station is tried ----
   static void stationTries(ServerLevel level) throws Exception {
      Method rot = method(Stations.class, "rotFor", BlockPos.class, BlockPos.class);
      try (PrintWriter w = open("realm_station_rot", "x z rot")) {
         for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++)
            line(w, x, z, rot.invoke(null, new BlockPos(x, 0, z), BlockPos.ZERO));
      }
      Class<?> task = Class.forName("net.indcomplex.law.Stations$StationTask");
      Constructor<?> make = task.getDeclaredConstructor(ServerLevel.class, BlockPos.class, String.class, int.class);
      make.setAccessible(true);
      Random r = new Random(41);
      try (PrintWriter w = open("realm_station_try", "x y z base tries out_tries out_x out_z extra")) {
         for (int i = 0; i < 400; i++) {
            BlockPos c = new BlockPos(3000 + r.nextInt(20000), 40 + r.nextInt(100), -3000 - r.nextInt(20000));
            int base = 60 + r.nextInt(120), tries = r.nextInt(470);
            Object t = make.newInstance(level, c, null, base);
            field(task, "tries").setInt(t, tries);
            method(task, "run").invoke(t);
            BlockPos at = (BlockPos)field(task, "pend").get(t);
            if (at != null) line(w, c.getX(), c.getY(), c.getZ(), base, tries, field(task, "tries").getInt(t), at.getX(), at.getZ(), field(task, "extra").getInt(t));
         }
      }
      ((java.util.Collection<?>)field(Stations.class, "TASKS").get(null)).clear();
   }

   // ---- the wanted response ----
   @SuppressWarnings("unchecked")
   static void policeSteps(ServerLevel level) throws Exception {
      Map<UUID, Object> squads = (Map<UUID, Object>)field(PoliceDirector.class, "SQUADS").get(null);
      Map<UUID, Long> seen = (Map<UUID, Long>)field(Law.class, "SEEN").get(null);
      Class<?> sc = Class.forName("net.indcomplex.law.PoliceDirector$Squad");
      ServerLevel nether = level.getServer().getLevel(Level.NETHER);
      LawData data = LawData.get(level.getServer());
      try (PrintWriter w = open("realm_police_steps", "run time stars x z sees place cars vans heli block barriers units"
         + " there created next_spawn next_block cooldown block_expire speed cars_after vans_after heli_after block_after peak last said")) {
         for (int run = 0; run < 4; run++) {
            Random r = new Random(100 + run);
            Player p = new Player(level, 7000 + run, "Runner" + run);
            join(level, p);
            long time = 20003 + run * 100000L;
            int stars = 3, place = 0, visible = 1;
            double x = 0, z = 0;
            for (int step = 0; step < 700; step++) {
               if (r.nextInt(12) == 0) stars = r.nextInt(5) == 0 ? r.nextInt(3) : 3 + r.nextInt(3);
               if (r.nextInt(40) == 0) place = 1 + r.nextInt(4); else if (place > 0 && r.nextInt(3) == 0) place = 0;
               if (r.nextInt(25) == 0) visible = 1 - visible;
               double speed = r.nextInt(3) == 0 ? 0 : r.nextDouble() * 9;
               double angle = r.nextDouble() * Math.PI * 2;
               x = Math.max(-50, Math.min(50, x + Math.cos(angle) * speed));
               z = Math.max(-50, Math.min(50, z + Math.sin(angle) * speed));
               clock(level, time);
               p.creative = place == 1; p.spectator = place == 2; p.dead = place == 3;
               p.setServerLevel(place == 4 ? nether : level);
               p.setPos(x, 125, z);
               stars(p, stars);
               if (visible == 1 && r.nextInt(3) > 0) seen.put(p.getUUID(), time - r.nextInt(20));
               Object sq = squads.get(p.getUUID());
               List<PoliceCar> cars = sq == null ? List.of() : (List<PoliceCar>)field(sc, "cars").get(sq);
               List<PoliceCar> block = sq == null ? List.of() : (List<PoliceCar>)field(sc, "block").get(sq);
               List<PoliceOfficer> cops = sq == null ? List.of() : (List<PoliceOfficer>)field(sc, "blockCops").get(sq);
               List<Long> barriers = sq == null ? List.of() : (List<Long>)field(sc, "blockBarriers").get(sq);
               PoliceHeli heli = sq == null ? null : (PoliceHeli)field(sc, "heli").get(sq);
               if (r.nextInt(15) == 0 && !cars.isEmpty()) cars.get(r.nextInt(cars.size())).discard();
               if (r.nextInt(30) == 0 && heli != null) heli.discard();
               if (r.nextInt(40) == 0) for (PoliceCar c : block) c.discard();
               if (r.nextInt(4) == 0) for (Entity u : new ArrayList<>(Law.UNITS))
                  if (!cars.contains(u) && !block.contains(u) && !cops.contains(u) && u != heli) u.discard();
               if (r.nextInt(30) == 0) for (int i = 0; i < 38 + r.nextInt(10); i++) PoliceOfficer.spawn(level, 0.5, 125, 0.5, PoliceOfficer.DESK);
               if (heli != null && heli.isRemoved()) heli = null;
               long live = cars.stream().filter(c -> !c.isRemoved()).count(), vans = cars.stream().filter(c -> !c.isRemoved() && c.isVan()).count();
               long blocked = block.stream().filter(c -> !c.isRemoved()).count();
               int units = Law.UNITS.size(), walls = barriers.size();
               long at = seen.getOrDefault(p.getUUID(), -1L);
               PoliceDirector.tick(level.getServer());
               sq = squads.get(p.getUUID());
               LawData.Crime crime = data.crimes.get(p.getUUID());
               List<Object> out = new ArrayList<>(List.of(run, time, stars, x, z, at, place, live, vans, heli != null, blocked, walls, units, sq != null));
               if (sq != null) {
                  cars = (List<PoliceCar>)field(sc, "cars").get(sq);
                  block = (List<PoliceCar>)field(sc, "block").get(sq);
                  for (String f : new String[]{"created", "nextSpawn", "nextBlock", "cooldown", "blockExpire", "speed"}) out.add(field(sc, f).get(sq));
                  out.addAll(List.of(cars.size(), cars.stream().filter(PoliceCar::isVan).count(), field(sc, "heli").get(sq) != null, block.size()));
               } else out.addAll(List.of(0, 0, 0, 0, 0, 0.0, 0, 0, false, 0));
               out.add(crime == null ? 0 : crime.peak);
               out.add(crime == null ? 0 : crime.last);
               p.said.addAll(NEWS);
               NEWS.clear();
               out.add(p.take());
               line(w, out.toArray());
               time += r.nextInt(50) == 0 ? 20L * (1 + r.nextInt(120)) : 20;
            }
            p.setServerLevel(level);
            leave(level, p);
            squads.clear();
            for (Entity u : new ArrayList<>(Law.UNITS)) u.discard();
         }
      }
      seen.clear();
      data.crimes.clear();
   }

   // ---- arrest, cells, bail, bribes and breakouts ----
   static LawData.Station station(int id, int x, int cells) {
      LawData.Station s = new LawData.Station();
      s.id = id; s.name = "Station " + id; s.front = new BlockPos(x, 125, 0); s.desk = new BlockPos(x + 1, 125, 9);
      for (int i = 0; i < cells; i++) {
         LawData.Cell c = new LawData.Cell();
         c.spawn = new BlockPos(x + i * 4, 125, 20);
         c.doors.add(new BlockPos(x + i * 4, 125, 23));
         s.cells.add(c);
      }
      return s;
   }

   static void jailOps(ServerLevel level) throws Exception {
      LawData d = LawData.get(level.getServer());
      d.stations.clear(); d.jailed.clear();
      d.stations.add(station(3, 0, 2));
      d.stations.add(station(8, 100, 3));
      Method act = method(LawNet.class, "menuAct", ServerPlayer.class, String.class, BlockPos.class);
      List<Player> ps = new ArrayList<>();
      for (int i = 0; i < 5; i++) { Player p = new Player(level, 1 + i, "P" + (i + 1)); ps.add(p); join(level, p); }
      Random r = new Random(77);
      long time = 500000;
      try (PrintWriter w = open("realm_jail_ops", "time op who other stars rich x loot charges said jails wanted")) {
         for (int step = 0; step < 2500; step++) {
            time += 20L * r.nextInt(30);
            clock(level, time);
            Player p = ps.get(r.nextInt(5)), q = ps.get(r.nextInt(5));
            int n = r.nextInt(6), x = r.nextInt(140) - 20, loot = r.nextInt(3) == 0 ? 1 + r.nextInt(4) : 0;
            afford = r.nextInt(5) > 0;
            String op = new String[]{"bust", "bust", "bust", "fine", "bail", "bribe", "tick", "tick", "stray", "stars"}[r.nextInt(10)];
            for (Player each : ps) {
               LawData.Jail j = d.jailed.get(each.getUUID());
               if (j == null) { each.setPos(x + 0.5, 125, 0.5); continue; }
               BlockPos s = Stations.byId(d, j.station).cells.get(j.cell).spawn;
               each.setPos(s.getX() + 0.5, s.getY(), s.getZ() + 0.5);
            }
            switch (op) {
               case "bust" -> {
                  if (!Arrest.isJailed(p)) stars(p, n);
                  p.getInventory().clearContent();
                  for (int i = 0; i < loot; i++) p.getInventory().setItem(i * 3, new ItemStack(SecItems.THERMAL_DRILL.get()));
                  Arrest.bust(p, null);
               }
               case "stars" -> { if (!Arrest.isJailed(p)) stars(p, n); }
               case "fine" -> act.invoke(null, p, "fine", p.blockPosition());
               case "bail" -> act.invoke(null, p, "bail:" + q.getUUID(), p.blockPosition());
               case "bribe" -> act.invoke(null, p, "bribe:" + q.getUUID(), p.blockPosition());
               case "stray" -> { p.setPos(p.getX() + 21 + n * 0.5, p.getY(), p.getZ()); Arrest.tick(level.getServer()); }
               default -> Arrest.tick(level.getServer());
            }
            StringBuilder said = new StringBuilder(), jails = new StringBuilder(), wanted = new StringBuilder();
            for (int i = 0; i < 5; i++) {
               Player each = ps.get(i);
               each.said.removeIf(s -> s.startsWith("WANTED "));
               String s = each.take();
               if (!s.isEmpty()) said.append(said.isEmpty() ? "" : "|").append(i + 1).append(":").append(s);
               LawData.Jail j = d.jailed.get(each.getUUID());
               if (j != null) jails.append(jails.isEmpty() ? "" : "|").append(i + 1).append(":").append(j.station).append(":").append(j.cell).append(":").append(j.stars).append(":").append(j.release);
               wanted.append(Wanted.level(each));
            }
            line(w, time, op, p.getId() == 0 ? 0 : ps.indexOf(p) + 1, ps.indexOf(q) + 1, n, afford, x, loot, String.join("|", CHARGES), said, jails, wanted);
            CHARGES.clear();
         }
      }
      afford = true;
      for (Player p : ps) leave(level, p);
      d.jailed.clear();
      NEWS.clear();
   }

   // ---- being shot, and shooting back ----
   @SuppressWarnings("unchecked")
   static void hits(ServerLevel level) throws Exception {
      LawData d = LawData.get(level.getServer());
      Random r = new Random(9);
      clock(level, 900000);
      try (PrintWriter w = open("realm_law_hits", "health amount lethal stars bust damage")) {
         float[] amounts = {3f, 4f, 4.5f};
         for (int i = 0; i < 400; i++) {
            Player p = new Player(level, 8000 + i, "Hit" + i);
            float health = r.nextInt(41) * 0.5f, amount = amounts[r.nextInt(3)];
            if (health == 0) health = 0.5f;
            int stars = r.nextInt(6);
            boolean lethal = r.nextBoolean();
            p.setPos(0.5, 125, 0.5); p.setHealth(health); stars(p, stars);
            Law.hit(p, null, amount, lethal);
            line(w, health, amount, lethal, stars, Arrest.isJailed(p), p.hurtBy);
            d.jailed.clear();
         }
      }
      EntityDataAccessor<Float> carHp = (EntityDataAccessor<Float>)field(PoliceCar.class, "HP").get(null);
      EntityDataAccessor<Float> heliHp = (EntityDataAccessor<Float>)field(PoliceHeli.class, "HP").get(null);
      try (PrintWriter w = open("realm_unit_hits", "unit idle target health amount player stars stars_after health_after gone sent")) {
         for (int i = 0; i < 600; i++) {
            Player p = new Player(level, 8500, "Shooter");
            p.setPos(0.5, 125, 0.5);
            int stars = r.nextInt(6), unit = r.nextInt(3);
            boolean idle = r.nextBoolean(), target = !idle && r.nextBoolean(), by = r.nextInt(4) > 0;
            float health = 1 + r.nextInt(120), amount = 1 + r.nextInt(60);
            stars(p, stars);
            DamageSource src = by ? level.damageSources().playerAttack(p) : level.damageSources().generic();
            Entity u;
            float after;
            boolean sent;
            if (unit == 0) {
               PoliceCar c = PoliceCar.spawn(level, 5.5, 125, 5.5, 0, 0, idle ? PoliceCar.PARKED : PoliceCar.RESPOND);
               if (target) field(PoliceCar.class, "target").set(c, new UUID(5, 5));
               c.getEntityData().set(carHp, health);
               c.hurt(src, amount);
               u = c; after = c.hp(); sent = p.getUUID().equals(field(PoliceCar.class, "target").get(c));
            } else if (unit == 1) {
               PoliceHeli h = PoliceHeli.spawn(level, 5.5, 125, 5.5, 0, !idle);
               if (target) field(PoliceHeli.class, "target").set(h, new UUID(5, 5));
               h.getEntityData().set(heliHp, health);
               h.hurt(src, amount);
               u = h; after = h.hp(); sent = p.getUUID().equals(field(PoliceHeli.class, "target").get(h));
            } else {
               PoliceOfficer o = PoliceOfficer.spawn(level, 5.5, 125, 5.5, PoliceOfficer.PATROL);
               boolean kill = amount > 30;
               o.hurt(src, kill ? 1000f : 0.5f);
               u = o; after = kill ? 0 : 1; health = 0; sent = false; idle = false; target = false;
               amount = kill ? 1000 : 0.5f;
            }
            line(w, unit, idle, target, health, amount, by, stars, Wanted.level(p), after, unit == 2 ? after == 0 : u.isRemoved(), sent);
            u.discard();
         }
      }
      try (PrintWriter w = open("realm_tase", "time until free")) {
         Player p = new Player(level, 8600, "Tased");
         long time = 1000000;
         for (int i = 0; i < 200; i++) {
            time += r.nextInt(70);
            clock(level, time);
            Law.tase(p, null);
            line(w, time, tag(p).getLong("indc_tased"), tag(p).getLong("indc_tase_free"));
         }
      }
   }

   // ---- picking and drilling a cell door ----
   static void picks(ServerLevel level) throws Exception {
      LawData d = LawData.get(level.getServer());
      Method start = method(Arrest.class, "startPick", ServerPlayer.class, BlockPos.class);
      Method done = method(Arrest.class, "pickDone", ServerPlayer.class, BlockPos.class, boolean.class);
      Method drill = method(Arrest.class, "startDrill", ServerPlayer.class, BlockPos.class, ItemStack.class);
      BlockPos door = new BlockPos(0, 125, 23);
      Player p = new Player(level, 8700, "Picker");
      join(level, p);
      Random r = new Random(5);
      try (PrintWriter w = open("realm_picks", "seed ok ticks away picks picks_after open said")) {
         for (int i = 0; i < 1500; i++) {
            boolean ok = r.nextInt(3) > 0;
            int after = 25 + r.nextInt(40), picks = 1 + r.nextInt(3);
            double away = r.nextInt(8) == 0 ? 5.5 + r.nextDouble() : r.nextDouble() * 5;
            level.setBlock(door, LawBlocks.CELL_DOOR.get().defaultBlockState(), 2);
            clock(level, 1200000);
            p.setPos(0.5, 125.5, 23.5 - away);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LawItems.LOCKPICK.get(), picks));
            start.invoke(null, p, door);
            clock(level, 1200000 + after);
            level.random.setSeed(i);
            done.invoke(null, p, door, ok);
            boolean open = level.getBlockState(door).getValue(LawBlocks.CellDoorBlock.OPEN);
            line(w, i, ok, after, away, picks, p.getMainHandItem().getCount(), open, p.take());
         }
      }
      try (PrintWriter w = open("realm_drill", "run step away open said")) {
         for (int run = 0; run < 6; run++) {
            level.setBlock(door, LawBlocks.CELL_DOOR.get().defaultBlockState(), 2);
            ItemStack tool = new ItemStack(SecItems.THERMAL_DRILL.get());
            p.setItemInHand(InteractionHand.MAIN_HAND, tool);
            p.setPos(0.5, 125.5, 23.5);
            drill.invoke(null, p, door, tool);
            p.take();
            for (int step = 0; step < 30; step++) {
               double away = run > 2 && step == run * 3 ? 5.01 : run == 2 ? 5.0 : 1;
               p.setPos(0.5, 125.5, 23.5 - away);
               clock(level, 1300005 + run * 1000L + step * 5L);
               Arrest.tick(level.getServer());
               line(w, run, step, away, level.getBlockState(door).getValue(LawBlocks.CellDoorBlock.OPEN), p.take());
            }
         }
      }
      leave(level, p);
      d.stations.clear();
   }
}
