package icfleetoracle;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.indcomplex.naval.Naval;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.naval.WarClass;
import net.indcomplex.naval.WarShip;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** What the original's warships do: gunnery, hulls, and how two of them sail when they fight and when they patrol. Never shipped. */
@Mod("icfleetoracle")
public class FleetOracle {
   static final Path OUT = Path.of("oracle");
   static ServerLevel level;
   interface Part { void run() throws Exception; }

   public FleetOracle() { NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, FleetOracle::started); }

   static void started(ServerStartedEvent e) {
      level = e.getServer().overworld();
      part("aim", FleetOracle::aim);
      part("hull", FleetOracle::hull);
      part("sail", FleetOracle::sail);
   }

   static void part(String name, Part p) {
      try { p.run(); System.out.println("icfleetoracle " + name + " ok"); }
      catch (Throwable t) { t.printStackTrace(); System.out.println("icfleetoracle " + name + " FAILED " + t); }
   }

   static void table(String name, String head, List<Object[]> rows) throws Exception {
      Files.createDirectories(OUT);
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve(name)))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) {
            StringBuilder b = new StringBuilder();
            for (Object o : r) b.append(b.length() == 0 ? "" : "\t").append(o);
            w.print(b + "\n");
         }
      }
   }

   static void aim() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Method solve = WarShip.class.getDeclaredMethod("solve", double.class, double.class, double.class, double.class);
      solve.setAccessible(true);
      Random r = new Random(5);
      for (int i = 0; i < 400; i++) {
         double d = r.nextDouble() * 260, dy = r.nextDouble() * 30 - 15;
         boolean rocket = r.nextBoolean();
         rows.add(new Object[] {i, d, dy, rocket ? 1 : 0, solve.invoke(null, d, dy, rocket ? WarShip.ROCKET_SPEED : WarShip.SHELL_SPEED, rocket ? WarShip.ROCKET_G : WarShip.SHELL_G)});
      }
      table("sea_aim.tsv", "id far up rocket elevation", rows);
   }

   /** On open water that lies still, wherever it is. */
   static class Afloat extends WarShip {
      Afloat() { super(Naval.WARSHIP.get(), FleetOracle.level); }
      @Override protected boolean landAt(double x, double z) { return false; }
      @Override protected double surfaceAt(double x, double z) { return 200 + cls().draft; }
   }

   static WarShip ship(WarClass c, String nation, double x, double z, float yaw) {
      WarShip s = new Afloat();
      s.init(c, nation);
      s.moveTo(x, 200, z, yaw, 0);
      s.setHome(new Vec3(x, 200 + c.draft, z), yaw);
      return s;
   }

   static void hull() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(6);
      int n = 0;
      for (WarClass c : WarClass.values()) {
         if (c.player()) continue;
         for (int i = 0; i < 150; i++) {
            float yaw = r.nextFloat() * 720 - 360;
            WarShip s = ship(c, "ostrand", 40, -70, yaw);
            double x = 40 + (r.nextDouble() - .5) * c.len * 1.2, y = 200 + r.nextDouble() * (c.deck + 6 * c.k) - 1, z = -70 + (r.nextDouble() - .5) * c.len * 1.2;
            if (i % 3 > 0) {   // near the hull line
               double u = (r.nextDouble() - .5) * c.len, v = (r.nextBoolean() ? 1 : -1) * (c.hitBeam((float) u) + .4 + (r.nextDouble() - .5));
               double a = Math.toRadians(yaw);
               x = 40 - Math.sin(a) * u + Math.cos(a) * v;
               z = -70 + Math.cos(a) * u + Math.sin(a) * v;
            }
            rows.add(new Object[] {n++, c.id, yaw, x - 40, y - 200, z + 70, s.shellHit(new Vec3(x, y, z)) ? 1 : 0});
         }
      }
      table("sea_warhull.tsv", "id class yaw dx dy dz hit", rows);
   }

   static Field field(Class<?> c, String name) throws Exception { Field f = c.getDeclaredField(name); f.setAccessible(true); return f; }

   /**
    * The ship's own orders each tick, against another that lies still, or against nobody. It is not in the world itself, so its
    * look-out is put off and the target handed to it.
    */
   static void sail() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Method ai = WarShip.class.getDeclaredMethod("aiTick");
      ai.setAccessible(true);
      Method drive = ShipBase.class.getDeclaredMethod("drive", float.class, float.class);
      drive.setAccessible(true);
      Field scan = field(WarShip.class, "scanCd"), target = field(WarShip.class, "targetId"), cd = field(WarShip.class, "cd");
      int run = 0;
      for (WarClass c : WarClass.values()) {
         if (c.player()) continue;
         for (int kind = 0; kind < 3; kind++, run++) {
            WarShip s = ship(c, "ostrand", kind == 1 ? -142 : kind == 2 ? -12 : 0, -32, 30 + 80 * kind);
            WarShip o = null;
            if (kind > 0) {
               o = ship(WarClass.PATROL, "ironhaven", 8, 8, 0);
               level.addFreshEntity(o);
            }
            for (int t = 1; t <= 1200; t++) {
               java.util.Arrays.fill((int[]) cd.get(s), 100);   // it holds its fire
               scan.setInt(s, 100);
               if (o != null) target.setInt(s, o.getId());
               ai.invoke(s);
               drive.invoke(s, s.aiFwd, s.aiSteer);
               Vec3 v = s.getDeltaMovement();
               s.setPos(s.getX() + v.x, s.getY() + v.y, s.getZ() + v.z);
               if (t % 20 == 0) rows.add(new Object[] {run + "_" + t, c.id, kind, t, s.getX(), s.getZ(), s.getYRot(), s.aiFwd, s.aiSteer, s.aimYaw(), s.aimPitch()});
            }
            if (o != null) o.discard();
         }
      }
      table("sea_warsail.tsv", "id class kind t x z yaw fwd steer aim_yaw aim_pitch", rows);
   }
}
