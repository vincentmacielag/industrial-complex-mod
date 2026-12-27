package icdump;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import net.indcomplex.tank.TankEntity;
import net.indcomplex.vehicles.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** What the original's computer drivers decide: one random situation each, and the controls that come of it. Floats are written as their bits. */
@Mod("icoracle")
public class CrewOracle {
   static final Path OUT = Path.of("oracle");
   static final Random R = new Random(38);

   public CrewOracle() {
      NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
         try {
            Files.createDirectories(OUT);
            armies(e.getServer().overworld());
            tanks(e.getServer().overworld());
            trucks(e.getServer().overworld());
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

   static Field field(Class<?> c, String name) throws Exception {
      for (; c != null; c = c.getSuperclass()) try { Field f = c.getDeclaredField(name); f.setAccessible(true); return f; } catch (NoSuchFieldException ignored) { }
      throw new NoSuchFieldException(name);
   }
   static Method method(Class<?> c, String name) throws Exception {
      for (; c != null; c = c.getSuperclass()) try { Method m = c.getDeclaredMethod(name); m.setAccessible(true); return m; } catch (NoSuchMethodException ignored) { }
      throw new NoSuchMethodException(name);
   }
   static Entity make(ServerLevel l, String id) {
      ResourceLocation at = id.contains(":") ? ResourceLocation.parse(id) : ResourceLocation.fromNamespaceAndPath("indcomplex", id);
      EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.get(at);
      return t.create(l);
   }
   static PrintWriter file(String name, String head) throws Exception {
      PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve(name + ".tsv")));
      w.print(head.replace(' ', '\t') + "\n");
      return w;
   }
   static void row(PrintWriter w, Object... cells) {
      StringJoiner j = new StringJoiner("\t");
      for (Object c : cells) j.add(c instanceof Float f ? "" + (Float.floatToRawIntBits(f) & 0xffffffffL) : c instanceof Boolean b ? (b ? "1" : "0") : "" + c);
      w.print(j + "\n");
   }
   /** Two digits, so that the number in the file is the number that was used. */
   static double spot(double wide) { return Math.round((R.nextDouble() - 0.5) * 2 * wide * 100) / 100.0; }

   /** Half of the time it already points about the right way, where the steering is not at its limit. */
   static float facing(int n, double dx, double dz) {
      if (n / 2 % 2 == 0) return (float) spot(180);
      return (float) (Math.round((Math.toDegrees(Math.atan2(-dx, dz)) + spot(n % 8 < 4 ? 12 : 60)) * 100) / 100.0);
   }

   static int top(ServerLevel l, double x, double z) {
      return l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, net.minecraft.util.Mth.floor(x), net.minecraft.util.Mth.floor(z));
   }

   static void armies(ServerLevel l) throws Exception {
      Method think = method(VehicleBase.class, "npcTick");
      Field target = field(VehicleBase.class, "npcTarget"), wps = field(VehicleBase.class, "wps"), wpi = field(VehicleBase.class, "wpi");
      int rows = 0;
      try (PrintWriter w = file("move_crew", "id kind x y z yaw gx gz up ahead target war at fwd steer pitch")) {
         for (String id : new String[]{"apc", "attack_helicopter", "transport_helicopter", "fighter_jet"}) {
            VehicleBase v = (VehicleBase) make(l, id);
            int kind = (int) method(v.getClass(), "patrolKind").invoke(v);
            double range = (double) method(v.getClass(), "npcRange").invoke(v), high = (double) method(v.getClass(), "patrolAltitude").invoke(v);
            for (int n = 0; n < 400; n++) {
               double x = spot(60), z = spot(60), y = -60 + (kind == 0 ? 0 : n % 5 < 3 ? Math.round((high + spot(8)) * 100) / 100.0 : Math.abs(spot(90)));
               v.moveTo(x, y, z, 0, 0);
               v.tickCount = 1;
               v.npcPatrol = true;
               boolean war = n % 3 == 0, aims = n % 4 == 1 || n % 16 == 2;
               double gx = Math.round((x + spot(n % 2 == 0 ? 25 : 120)) * 100) / 100.0, gz = Math.round((z + spot(n % 2 == 0 ? 25 : 120)) * 100) / 100.0;
               v.warGoal = war ? new Vec3(gx, -60, gz) : null;
               @SuppressWarnings("unchecked") List<Vec3> way = (List<Vec3>) wps.get(v);
               way.clear();
               way.add(new Vec3(gx, -60, gz));
               way.add(new Vec3(gx + 50, -60, gz + 10));
               wpi.setInt(v, 0);
               Entity pig = null;
               double up = -60 + high;
               if (aims) {
                  pig = make(l, kind == 0 ? "pickup_truck" : "minecraft:pig");
                  double px = Math.round((x + spot(range * 0.6)) * 100) / 100.0, pz = Math.round((z + spot(range * 0.6)) * 100) / 100.0;
                  pig.moveTo(px, -60, pz, 0, 0);
                  if (pig.distanceToSqr(v) < range * range) { gx = px; gz = pz; up = -60 + (kind == 2 ? 30 : 14); } else pig = null;
               }
               target.set(v, pig);
               double far = pig == null ? -1 : pig.distanceToSqr(v);
               float yaw = facing(n, gx - x, gz - z);
               v.setYRot(yaw);
               // The ground is not flat where the world is not loaded, or where something grows.
               double reach = kind == 2 ? 30 : kind == 1 ? 10 : 6, px = gx, pz = gz;
               if (pig == null) {
                  if ((gx - x) * (gx - x) + (gz - z) * (gz - z) < reach * reach) { px += 50; pz += 10; }
                  up = top(l, px, pz) + high;
               }
               int ahead = top(l, x - Math.sin(yaw * net.minecraft.util.Mth.DEG_TO_RAD) * 40, z + Math.cos(yaw * net.minecraft.util.Mth.DEG_TO_RAD) * 40);
               think.invoke(v);
               row(w, id, kind, x, y, z, yaw, gx, gz, up, ahead, far, war, wpi.getInt(v), v.aiFwd, v.aiSteer, v.aiPitch);
               rows++;
            }
         }
      }
      System.out.println("ICORACLE move_crew rows " + rows + " bad 0");
   }

   static void tanks(ServerLevel l) throws Exception {
      Method think = method(TankEntity.class, "aiUpdate");
      Field route = field(TankEntity.class, "route"), target = field(TankEntity.class, "target");
      TankEntity v = (TankEntity) make(l, "tank");
      v.makeNpc("ostrand", true, v.blockPosition());
      int rows = 0;
      try (PrintWriter w = file("move_crew_tank", "x z yaw gx gz far fwd steer")) {
         for (int n = 0; n < 400; n++) {
            double x = spot(60), z = spot(60);
            v.moveTo(x, -60, z, 0, 0);
            v.tickCount = 1;
            double wide = n % 6 == 1 ? 8 : 60, gx = Math.round((x + 5 + Math.abs(spot(wide))) * 100) / 100.0, gz = Math.round((z + spot(wide)) * 100) / 100.0, far = -1;
            @SuppressWarnings("unchecked") List<Vec3> way = (List<Vec3>) route.get(v);
            way.clear();
            way.add(new Vec3(gx, -60, gz));
            target.set(v, null);
            if (n % 2 == 1) {
               Entity pig = make(l, "minecraft:pig");
               pig.moveTo(gx, -60, gz, 0, 0);
               target.set(v, pig);
               Vec3 c = pig.getBoundingBox().getCenter();
               far = c.distanceTo(v.position());
               gx = c.x;
               gz = c.z;
            }
            float yaw = facing(n, gx - x, gz - z);
            v.setYRot(yaw);
            think.invoke(v);
            row(w, x, z, yaw, gx, gz, far, v.aiFwd, v.aiSteer);
            rows++;
         }
      }
      System.out.println("ICORACLE move_crew_tank rows " + rows + " bad 0");
   }

   static void trucks(ServerLevel l) throws Exception {
      Method think = method(CashTruck.class, "aiUpdate");
      Field dest = field(CashTruck.class, "dest"), moved = field(CashTruck.class, "advancedAt"), back = field(CashTruck.class, "backTicks"), side = field(CashTruck.class, "backSide"),
         provoked = field(CashTruck.class, "provoked"), returning = field(CashTruck.class, "returning");
      int rows = 0;
      try (PrintWriter w = file("move_crew_truck", "x z yaw vx vz way at wait age moved back side provoked returning fwd steer at2 wait2 back2 returning2 first gone")) {
         for (int n = 0; n < 600; n++) {
            CashTruck v = (CashTruck) make(l, "armored_truck");
            double x = spot(60), z = spot(60), vx = spot(0.4), vz = spot(0.4);
            v.moveTo(x, -60, z, 0, 0);
            v.setDeltaMovement(vx, 0, vz);
            int len = 2 + R.nextInt(6), at = R.nextInt(len + 1);
            StringJoiner way = new StringJoiner(",");
            for (int k = 0; k < len; k++) {
               double reach = k == at ? (n % 3 == 0 ? 6 : 30) : 30;
               double px = Math.round((x + spot(reach)) * 100) / 100.0, pz = Math.round((z + spot(reach)) * 100) / 100.0;
               v.route.add(new Vec3(px, 0, pz));
               way.add(px + ":" + pz);
            }
            float yaw = at < len ? facing(n, v.route.get(at).x - x, v.route.get(at).z - z) : 0;
            v.setYRot(yaw);
            dest.set(v, null);
            v.routeIdx = at;
            v.waitTicks = n % 7 == 0 ? 1 : n % 7 == 1 ? 20 : 0;
            v.age = 1000;
            moved.setInt(v, n % 11 == 0 ? 600 : 599 + R.nextInt(400));
            back.setInt(v, n % 13 == 0 ? 5 : 0);
            side.setInt(v, R.nextBoolean() ? 1 : -1);
            provoked.setBoolean(v, n % 5 == 0);
            returning.setBoolean(v, n % 9 == 0);
            Object[] in = {x, z, yaw, vx, vz, way, at, v.waitTicks, v.age, moved.getInt(v), back.getInt(v), side.getInt(v), provoked.getBoolean(v), returning.getBoolean(v)};
            think.invoke(v);
            Object[] out = {v.curFwd, v.curSteer, v.routeIdx, v.waitTicks, back.getInt(v), returning.getBoolean(v), v.route.get(0).x, v.isRemoved()};
            Object[] all = Arrays.copyOf(in, in.length + out.length);
            System.arraycopy(out, 0, all, in.length, out.length);
            row(w, all);
            rows++;
         }
      }
      System.out.println("ICORACLE move_crew_truck rows " + rows + " bad 0");
   }
}