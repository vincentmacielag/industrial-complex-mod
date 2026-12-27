package icdump;

import com.mojang.authlib.GameProfile;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.indcomplex.core.Hooks;
import net.indcomplex.law.Arrest;
import net.indcomplex.law.Law;
import net.indcomplex.law.LawData;
import net.indcomplex.law.LawEntities;
import net.indcomplex.law.PoliceCar;
import net.indcomplex.law.PoliceOfficer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.storage.ServerLevelData;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** The original's police officer, one thinking tick at a time: sight, walking and seeds are given, what it does is written down. */
@Mod("icfightofficeroracle")
public class FightOfficerOracle {
   static int ticks = 0;

   public FightOfficerOracle() {
      NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
         ServerLevel level = e.getServer().overworld();
         if (++ticks > 1) return;
         for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) level.setChunkForced(x, z, true);
         try {
            Hooks.postNews = (l, kind, text, at) -> {};
            roles(level);
            crews(level);
            steps(level);
            System.out.println("icfightofficeroracle ok");
            System.out.flush();
            Runtime.getRuntime().halt(0);
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("icfightofficeroracle failed " + t);
         }
      });
   }

   static class Player extends FakePlayer {
      final List<String> said = new ArrayList<>();
      boolean creative;
      float hurtBy = 0f;

      Player(ServerLevel level, int id) { super(level, new GameProfile(new UUID(0L, id), "Runner" + id)); }
      @Override public void displayClientMessage(Component m, boolean bar) { said.add(m.getString()); }
      @Override public void sendSystemMessage(Component m) { said.add(m.getString()); }
      @Override public boolean isCreative() { return creative; }
      @Override public boolean isSpectator() { return false; }
      @Override public boolean isAlive() { return true; }
      @Override public boolean hurt(DamageSource s, float a) { hurtBy = a; return true; }
   }

   /** Remembers where it was sent instead of looking for a path. */
   static class Feet extends GroundPathNavigation {
      String told = "keep";
      Vec3 to = Vec3.ZERO;
      double pace;
      boolean idle;

      Feet(Mob m, ServerLevel l) { super(m, l); }
      @Override public boolean moveTo(Entity e, double speed) { return moveTo(e.getX(), e.getY(), e.getZ(), speed); }
      @Override public boolean moveTo(double x, double y, double z, double speed) { told = "go"; to = new Vec3(x, y, z); pace = speed; return true; }
      @Override public void stop() { told = "stop"; }
      @Override public boolean isDone() { return idle; }
   }

   static class Cop extends PoliceOfficer {
      boolean los;

      Cop(ServerLevel l) { super(LawEntities.OFFICER.get(), l); }
      @Override public boolean hasLineOfSight(Entity e) { return los; }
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

   static CompoundTag tag(Object entity) {
      try {
         return (CompoundTag)entity.getClass().getMethod("getPersistentData").invoke(entity);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   static void stars(ServerPlayer p, int n) {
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

   static String item(net.minecraft.world.item.ItemStack s) { return s.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(s.getItem()).getPath(); }

   static void roles(ServerLevel level) {
      try (PrintWriter w = open("fight_officer_roles", "role health armor speed held off")) {
         for (int role = 0; role < 3; role++) {
            Cop o = new Cop(level);
            o.setRole(role);
            line(w, role, o.getMaxHealth(), o.getAttributeValue(Attributes.ARMOR), o.getAttributeBaseValue(Attributes.MOVEMENT_SPEED), item(o.getMainHandItem()), item(o.getOffhandItem()));
         }
      } catch (Exception e) {
         throw new IllegalStateException(e);
      }
   }

   static void crews(ServerLevel level) throws Exception {
      Method deploy = method(PoliceCar.class, "deploy", ServerLevel.class, ServerPlayer.class);
      Random r = new Random(12);
      try (PrintWriter w = open("fight_officer_crews", "van stars yaw n role x z")) {
         for (int i = 0; i < 60; i++) {
            for (Entity u : new ArrayList<>(Law.UNITS)) u.discard();
            Player p = new Player(level, 400);
            p.setPos(8, 125, 8);
            int van = r.nextInt(2), stars = 3 + r.nextInt(3);
            float yaw = r.nextFloat() * 360 - 180;
            stars(p, stars);
            PoliceCar c = PoliceCar.spawn(level, 0, 125, 0, yaw, van, PoliceCar.RESPOND);
            deploy.invoke(c, level, p);
            List<PoliceOfficer> out = new ArrayList<>();
            for (Entity u : Law.UNITS) if (u instanceof PoliceOfficer o && !o.isRemoved()) out.add(o);
            out.sort(Comparator.comparingInt(Entity::getId));
            for (int n = 0; n < out.size(); n++) line(w, van, stars, yaw, n, out.get(n).role(), out.get(n).getX(), out.get(n).getZ());
         }
         for (Entity u : new ArrayList<>(Law.UNITS)) u.discard();
      }
   }

   @SuppressWarnings("unchecked")
   static void steps(ServerLevel level) throws Exception {
      Method think = method(PoliceOfficer.class, "customServerAiStep");
      Map<UUID, Long> seen = (Map<UUID, Long>)field(Law.class, "SEEN").get(null);
      Field nav = field(Mob.class, "navigation");
      LawData d = LawData.get(level.getServer());
      d.stations.clear(); d.jailed.clear();
      LawData.Station s = new LawData.Station();
      s.id = 3; s.name = "Station"; s.front = new BlockPos(0, 125, 0); s.desk = new BlockPos(1, 125, 9);
      LawData.Cell cell = new LawData.Cell();
      cell.spawn = new BlockPos(0, 125, 20);
      cell.doors.add(new BlockPos(0, 125, 23));
      s.cells.add(cell);
      d.stations.add(s);
      Player[] ps = {new Player(level, 1), new Player(level, 2)};
      for (Player p : ps) join(level, p);
      try (PrintWriter w = open("fight_officer_steps", "run role seed age now x z idle los"
         + " x1 z1 stars1 fair1 tased1 seen1 angry1 x2 z2 stars2 fair2 tased2 seen2 angry2"
         + " target saw aims errand to_x to_z pace deed hit damage said leaves")) {
         for (int run = 0; run < 48; run++) {
            Random r = new Random(500 + run);
            // the last runs stand far from anybody, to be sent home
            boolean lonely = run >= 44;
            int role = run % 12 == 11 ? PoliceOfficer.DESK : run % 2 == 0 ? PoliceOfficer.PATROL : PoliceOfficer.SWAT;
            Cop o = new Cop(level);
            o.setRole(role);
            Feet feet = new Feet(o, level);
            nav.set(o, feet);
            Map<UUID, Long> provoked = (Map<UUID, Long>)field(PoliceOfficer.class, "provoked").get(o);
            long now = 100000 + run * 10000L;
            int age = r.nextInt(50);
            double x = 0, z = 0;
            double[] px = {10, -30}, pz = {5, 20};
            int[] star = {role == PoliceOfficer.SWAT ? 5 : 3, 0};
            boolean[] tased = {false, false};
            seen.clear();
            for (int step = 0; step < (lonely ? 420 : 160); step++) {
               age++;
               now += r.nextInt(40) == 0 ? 1 + r.nextInt(150) : 1;
               if (r.nextInt(12) == 0) o.los = r.nextInt(4) > 0;
               feet.idle = r.nextInt(5) == 0;
               for (int i = 0; i < 2; i++) {
                  int roll = r.nextInt(60);
                  double angle = r.nextDouble() * Math.PI * 2;
                  double[] near = {1.5, 2.2, 3, 5, 7, 8.5, 9.5, 12, 15, 25, 37, 39, 55, 58, 85, 95};
                  if (lonely) { px[i] = 150; pz[i] = i * 3; star[i] = 0; }
                  else if (roll < 3) { double b = near[r.nextInt(near.length)]; px[i] = x + Math.cos(angle) * b; pz[i] = z + Math.sin(angle) * b; }
                  else { px[i] += Math.cos(angle) * 0.25; pz[i] += Math.sin(angle) * 0.25; }
                  if (!lonely && r.nextInt(50) == 0) star[i] = r.nextInt(6);
                  if (r.nextInt(tased[i] ? 45 : 30) == 0) {
                     tased[i] = !tased[i];
                     // most of the stunned are at the officer's feet, or no arrest would ever be seen
                     if (tased[i] && !lonely && r.nextInt(3) > 0) { px[i] = x + 1.2; pz[i] = z + 0.8; }
                  }
                  ps[i].creative = r.nextInt(80) == 0;
                  ps[i].setPos(px[i], 125, pz[i]);
                  ps[i].setHealth(20f);
                  ps[i].hurtBy = 0;
                  ps[i].said.clear();
                  stars(ps[i], star[i]);
                  tag(ps[i]).putLong("indc_tased", tased[i] ? now + 5 : 0);
                  tag(ps[i]).putLong("indc_tase_free", 0);
                  if (r.nextInt(4) == 0) seen.put(ps[i].getUUID(), now - 1 - r.nextInt(80));
                  if (!lonely && r.nextInt(150) == 0) provoked.put(ps[i].getUUID(), now + 1 + r.nextInt(60));
               }
               ((ServerLevelData)level.getLevelData()).setGameTime(now);
               o.setPos(x, 125, z);
               o.tickCount = age;
               long seed = run * 1000L + step;
               o.getRandom().setSeed(seed);
               feet.told = "keep"; feet.to = Vec3.ZERO; feet.pace = 0;
               List<Object> out = new ArrayList<>(List.of(run, role, seed, age, now, x, z, feet.idle, o.los));
               for (int i = 0; i < 2; i++)
                  out.addAll(List.of(px[i], pz[i], star[i], !ps[i].creative, tased[i], seen.getOrDefault(ps[i].getUUID(), -9999L), provoked.getOrDefault(ps[i].getUUID(), 0L)));
               long tase = field(PoliceOfficer.class, "nextTase").getLong(o), hit = field(PoliceOfficer.class, "nextHit").getLong(o), shot = field(PoliceOfficer.class, "nextShot").getLong(o);
               think.invoke(o);
               UUID target = (UUID)field(PoliceOfficer.class, "target").get(o);
               int who = target == null ? 0 : target.equals(ps[0].getUUID()) ? 1 : 2;
               boolean saw = false, struck = false;
               String deed = "none", said = "";
               float damage = 0;
               for (int i = 0; i < 2; i++) {
                  if (seen.getOrDefault(ps[i].getUUID(), -9999L) == now) saw = true;
                  if (!tased[i] && tag(ps[i]).getLong("indc_tased") > now) struck = true;
                  damage = Math.max(damage, ps[i].hurtBy);
                  if (ps[i].said.contains("BEING CUFFED!")) said = "cuffed";
               }
               if (field(PoliceOfficer.class, "nextTase").getLong(o) != tase) deed = "tase";
               if (field(PoliceOfficer.class, "nextHit").getLong(o) != hit) deed = "baton";
               if (field(PoliceOfficer.class, "nextShot").getLong(o) != shot) deed = "rifle";
               if (!d.jailed.isEmpty()) deed = "arrest";
               d.jailed.clear();
               out.addAll(List.of(who, saw, o.isAiming(), feet.told, feet.to.x, feet.to.z, feet.pace, deed, struck || damage == 4.5f, damage, said, o.isRemoved()));
               line(w, out.toArray());
               if (o.isRemoved()) break;
               if (feet.told.equals("go") && r.nextInt(3) > 0) {
                  double dx = feet.to.x - x, dz = feet.to.z - z, far = Math.sqrt(dx * dx + dz * dz);
                  if (far > 0.5) { x += dx / far * 0.3; z += dz / far * 0.3; }
               }
            }
         }
      }
   }
}
