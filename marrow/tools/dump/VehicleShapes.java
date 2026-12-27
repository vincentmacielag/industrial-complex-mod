package icdump;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import java.util.jar.*;
import java.util.stream.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * Runs the original's own model code on the server with a drawing surface that writes every box and cylinder down, once at rest and
 * once for each thing that moves or switches. tools/mesh/shapes.py turns the lists into .mesh files. Never shipped.
 */
@Mod("icvehicleshapes")
public class VehicleShapes {
   /** What the client would have had: only what the model code touches. Name -> source. */
   static final Map<String, String> STUBS = new LinkedHashMap<>();
   static void stub(String name, String body) {
      int dot = name.lastIndexOf('.');
      STUBS.put(name, "package " + name.substring(0, dot) + ";\n" + body);
   }
   static {
      stub("com.mojang.blaze3d.vertex.PoseStack", """
         import org.joml.*;
         public class PoseStack {
            public final java.util.ArrayDeque<Matrix4f> all = new java.util.ArrayDeque<>(java.util.List.of(new Matrix4f()));
            public void pushPose() { all.push(new Matrix4f(all.peek())); }
            public void popPose() { all.pop(); }
            public void translate(double x, double y, double z) { all.peek().translate((float) x, (float) y, (float) z); }
            public void translate(float x, float y, float z) { all.peek().translate(x, y, z); }
            public void scale(float x, float y, float z) { all.peek().scale(x, y, z); }
            public void mulPose(Quaternionf q) { all.peek().rotate(q); }
         }""");
      stub("net.minecraft.client.renderer.MultiBufferSource", "public interface MultiBufferSource {}");
      stub("net.minecraft.client.renderer.culling.Frustum", "public class Frustum {}");
      stub("net.minecraft.client.renderer.entity.EntityRendererProvider", "public interface EntityRendererProvider<T> { class Context {} }");
      stub("net.minecraft.client.renderer.entity.EntityRenderer", """
         import com.mojang.blaze3d.vertex.PoseStack; import net.minecraft.client.renderer.MultiBufferSource;
         public abstract class EntityRenderer<T> {
            protected float shadowRadius;
            public EntityRenderer(EntityRendererProvider.Context c) {}
            public void render(T e, float yaw, float pt, PoseStack p, MultiBufferSource b, int light) {}
         }""");
      stub("net.minecraft.client.renderer.block.BlockRenderDispatcher", """
         public class BlockRenderDispatcher { public void renderSingleBlock(net.minecraft.world.level.block.state.BlockState s,
            com.mojang.blaze3d.vertex.PoseStack p, net.minecraft.client.renderer.MultiBufferSource b, int l, int o) {} }""");
      stub("net.minecraft.client.renderer.texture.OverlayTexture", "public class OverlayTexture { public static final int NO_OVERLAY = 0; }");
      stub("net.minecraft.client.renderer.GameRenderer", "public class GameRenderer { public net.minecraft.client.Camera getMainCamera() { return new net.minecraft.client.Camera(); } }");
      stub("net.minecraft.client.Camera", "public class Camera { public net.minecraft.world.phys.Vec3 getPosition() { return net.minecraft.world.phys.Vec3.ZERO; } }");
      stub("net.minecraft.client.CameraType", "public enum CameraType { A; public boolean isFirstPerson() { return false; } }");
      stub("net.minecraft.client.Options", "public class Options { public CameraType getCameraType() { return CameraType.A; } }");
      stub("net.minecraft.client.multiplayer.ClientLevel", "public abstract class ClientLevel {}");
      stub("net.minecraft.client.player.LocalPlayer", "public abstract class LocalPlayer {}");
      stub("net.minecraft.client.Minecraft", """
         public class Minecraft {
            static final Minecraft IT = new Minecraft();
            public static Minecraft getInstance() { return IT; }
            public final net.minecraft.client.renderer.GameRenderer gameRenderer = new net.minecraft.client.renderer.GameRenderer();
            public final Options options = new Options();
            public net.minecraft.client.player.LocalPlayer player; public net.minecraft.client.multiplayer.ClientLevel level;
            public net.minecraft.client.renderer.block.BlockRenderDispatcher getBlockRenderer() { return new net.minecraft.client.renderer.block.BlockRenderDispatcher(); }
         }""");
      stub("net.indcomplex.client.drones.DroneClient", "public class DroneClient { public static net.indcomplex.drones.DroneEntity drone; }");
      stub("net.indcomplex.client.model.RenderCtx", """
         import com.mojang.blaze3d.vertex.PoseStack; import com.mojang.math.Axis; import net.minecraft.client.renderer.MultiBufferSource; import org.joml.Matrix4f;
         public final class RenderCtx {
            public final PoseStack pose; private final MultiBufferSource buffers; private final int baseLight;
            private boolean glow; private int color = -1; public int brandBody, brandAccent; private String name = "paint_light";
            public static final java.util.List<String> OUT = new java.util.ArrayList<>();
            public RenderCtx(PoseStack p, MultiBufferSource b, int light) { pose = p; buffers = b; baseLight = light; }
            public static void clearCache() {}
            public RenderCtx sprite(String n) { name = n; return this; }
            public RenderCtx tint(int c) { color = c; return this; }
            public RenderCtx noTint() { color = -1; return this; }
            public RenderCtx glow(boolean on) { glow = on; return this; }
            public RenderCtx push() { pose.pushPose(); return this; }
            public RenderCtx pop() { pose.popPose(); return this; }
            public RenderCtx translate(float x, float y, float z) { pose.translate(x / 16f, y / 16f, z / 16f); return this; }
            public RenderCtx rotate(int axis, float deg, float px, float py, float pz) {
               translate(px, py, pz);
               pose.mulPose(axis == 0 ? Axis.XP.rotationDegrees(deg) : axis == 1 ? Axis.YP.rotationDegrees(deg) : Axis.ZP.rotationDegrees(deg));
               translate(-px, -py, -pz); return this;
            }
            public MultiBufferSource buffers() { return buffers; }
            public int light() { return baseLight; }
            public int color() { return color; }
            public RenderCtx scale(float s) { pose.scale(s, s, s); return this; }
            private RenderCtx say(String kind, double... a) {
               StringBuilder s = new StringBuilder(kind + "\\t" + name + "\\t" + String.format("%08X", color) + "\\t" + (glow ? 1 : 0) + "\\t");
               for (double v : a) s.append(Math.round(v * 10000) / 10000.0).append(' ');
               s.append('\\t'); Matrix4f m = pose.all.peek();
               for (int row = 0; row < 3; row++) for (int col = 0; col < 4; col++) s.append(Math.round(m.get(col, row) * (col == 3 ? 16 : 1) * 1e6) / 1e6).append(' ');
               OUT.add(s.toString()); return this;
            }
            public RenderCtx box(float a, float b, float c, float d, float e, float f) { return box(a, b, c, d, e, f, 63); }
            public RenderCtx box(float a, float b, float c, float d, float e, float f, int faces) { return say("box", a, b, c, d, e, f, faces); }
            public RenderCtx cylinder(int axis, float x, float y, float z, float r, float len, int sides) { return say("cyl", axis, x, y, z, r, len, sides); }
            public RenderCtx cone(int axis, float x, float y, float z, float r0, float r1, float len, int sides) { return say("cone", axis, x, y, z, r0, r1, len, sides); }
            public RenderCtx arc(float y0, float r0, float y1, float r1, int sides, int from, int count) { return say("arc", y0, r0, y1, r1, sides, from, count); }
            public RenderCtx face4(float[] a, float[] b, float[] c, float[] d, float[] o) {
               return say("face", a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2], o[0], o[1], o[2]);
            }
         }""");
   }

   /** The model code out of the mod's jar, tied to the stubs instead of the game's client. */
   static final class Client extends ClassLoader {
      final Path stubs; final JarFile jar;
      Client(Path stubs, JarFile jar) { super(VehicleShapes.class.getClassLoader()); this.stubs = stubs; this.jar = jar; }
      @Override protected Class<?> loadClass(String n, boolean resolve) throws ClassNotFoundException {
         synchronized (getClassLoadingLock(n)) {
            Class<?> c = findLoadedClass(n);
            if (c != null) return c;
            String file = n.replace('.', '/') + ".class";
            try {
               byte[] b = null;
               if (Files.exists(stubs.resolve(file))) b = Files.readAllBytes(stubs.resolve(file));
               else if (n.startsWith("net.indcomplex.") && n.contains(".client.")) {
                  JarEntry e = jar.getJarEntry(file);
                  if (e != null) try (InputStream in = jar.getInputStream(e)) { b = in.readAllBytes(); }
               }
               if (b != null) return defineClass(n, b, 0, b.length);
            } catch (IOException e) { throw new ClassNotFoundException(n, e); }
            return super.loadClass(n, resolve);
         }
      }
   }

   public VehicleShapes() {
      NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
         try { run(e.getServer().overworld()); System.out.println("ICVEHICLESHAPES ok"); }
         catch (Throwable t) { t.printStackTrace(); System.out.println("ICVEHICLESHAPES failed " + t); }
         System.out.flush();
         Runtime.getRuntime().halt(0);
      });
   }

   static Field field(Class<?> c, String name) {
      for (; c != null; c = c.getSuperclass()) try { Field f = c.getDeclaredField(name); f.setAccessible(true); return f; } catch (NoSuchFieldException e) { }
      return null;
   }
   static boolean set(Object o, String name, Object value) {
      Field f = field(o.getClass(), name);
      if (f == null) return false;
      try {
         if (f.getType() == EntityDataAccessor.class) { put(o, f.get(null), value); return true; }
         double v = ((Number) value).doubleValue();
         if (f.getType() == float.class) f.setFloat(o, (float) v);
         else if (f.getType() == int.class) f.setInt(o, (int) v);
         else if (f.getType() == double.class) f.setDouble(o, v);
         else if (f.getType() == float[].class) Arrays.fill((float[]) f.get(o), (float) v);
         else if (f.getType() == int[].class) Arrays.fill((int[]) f.get(o), (int) v);
         return true;
      } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
   }
   @SuppressWarnings({"unchecked", "rawtypes"})
   static void put(Object o, Object key, Object value) { ((Entity) o).getEntityData().set((EntityDataAccessor) key, value); }

   /** tag -> what is set, and for how the thing rests what it is set back to. */
   static final Object[][] MOVES = {
      {"wheel", 37, 0, "wheelAngle", "prevWheelAngle"}, {"steer", 20, 0, "steerVis", "prevSteerVis"}, {"turret", 31, 0, "turretYaw", "prevTurretYaw", "gunYaw", "prevGunYaw"},
      {"gun", 13, 0, "gunPitch", "prevGunPitch", "mPitch", "mPitchO"}, {"recoil", 1, 0, "recoil", "prevRecoil", "recoilO"}, {"rotor", 41, 0, "rotorAngle", "prevRotorAngle", "propSpin", "propSpinO", "propAngle", "prevPropAngle"},
      {"spool", 1, 0, "rotorSpeed"}, {"door", 1, 0, "doorProg", "prevDoorProg"}, {"gear", 0, 1, "gearProg", "prevGearProg"}, {"fork", 1, 0, "visFork", "prevVisFork"},
      {"wheelie", 20, 0, "wheelie", "prevWheelie"}, {"turn", 2, 0, "turnVis"}, {"mount", 31, null, "mYaw", "mYawO"}, {"time", 11, 0, "tickCount"}, {"time2", 40, 0, "tickCount"},
      {"speed", 0.5, 0, "visSpeed"}, {"flash", 1, 0, "flash"}, {"load", 4, 0, "LOAD"}, {"stacks", 8, 0, "STACKS"}, {"missiles", 4, 0, "MISSILES"}, {"bank", 20, 0, "bankO", "bankCur"},
      {"landed", true, false, "D_LANDED"}, {"piloted", true, false, "D_PILOTED"}, {"paint", 3, 1, "COLOR", "PAINT"},
      {"engine", 1, 0, "FLAGS"}, {"doors", 4, 0, "FLAGS"}, {"gearflag", 8, 0, "FLAGS"}, {"ab", 17, 0, "FLAGS"}, {"fire", 32, 0, "FLAGS"},
      {"dmg4", 4, 0, "DMG"}, {"dmg8", 8, 0, "DMG"}, {"dmg16", 16, 0, "DMG"}, {"dmg32", 32, 0, "DMG"}};

   @FunctionalInterface interface Draw { void at(Object ctx) throws Exception; }
   static Client client; static Class<?> ctx; static List<String> out;

   static List<String> once(float[] scale, Draw draw) throws Exception {
      Object pose = client.loadClass("com.mojang.blaze3d.vertex.PoseStack").getConstructor().newInstance();
      pose.getClass().getMethod("scale", float.class, float.class, float.class).invoke(pose, scale[0], scale[1], scale[2]);
      Class<?> buffers = client.loadClass("net.minecraft.client.renderer.MultiBufferSource");
      Object r = ctx.getConstructor(pose.getClass(), buffers, int.class).newInstance(pose, null, 0);
      out.clear();
      draw.at(r);
      return new ArrayList<>(out);
   }
   static void write(String file, Map<String, List<String>> all) throws IOException {
      Files.createDirectories(Path.of("shapes"));
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("shapes", file + ".tsv")))) {
         all.forEach((tag, rows) -> { w.print("state\t" + tag + "\n"); for (String s : rows) w.print(s + "\n"); });
      }
      System.out.println("ICVEHICLESHAPES " + file + " " + all.get("rest").size() + " " + all.keySet());
   }
   static Method method(String cls, String name, int args) throws Exception {
      for (Method m : client.loadClass("net.indcomplex." + cls).getDeclaredMethods()) if (m.getName().equals(name) && m.getParameterCount() == args) { m.setAccessible(true); return m; }
      throw new NoSuchMethodException(cls + "." + name);
   }

   static void entity(ServerLevel level, String file, String id, String cls, String name, float[] scale, Object... fixed) {
      try {
         Entity e = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)).create(level);
         if (e == null) throw new IllegalStateException("no entity " + id);
         for (int i = 0; i < fixed.length; i += 2) set(e, (String) fixed[i], fixed[i + 1]);
         Method k = Arrays.stream(e.getClass().getMethods()).filter(m -> m.getName().equals("modelScale")).findFirst().orElse(null);
         float s = k == null ? 1 : (float) k.invoke(e);
         float[] size = scale != null ? scale : new float[]{s, s, s};
         Field cur = field(client.loadClass("net.indcomplex.client.vehicles.Mdl"), "cur");
         if (net.indcomplex.vehicles.VehicleBase.class.isInstance(e)) cur.set(null, e);
         Draw draw;
         if (name == null) {
            Constructor<?> c = client.loadClass("net.indcomplex." + cls).getConstructors()[0];
            Object it = c.newInstance(new Object[]{null});
            Method m = Arrays.stream(it.getClass().getDeclaredMethods()).filter(x -> x.getName().equals("render") && !x.isBridge()).findFirst().orElseThrow();
            draw = r -> m.invoke(it, e, 0f, 1f, r.getClass().getField("pose").get(r), null, 0);
         } else {
            Method m = method(cls, name, 3);
            draw = r -> m.invoke(null, e, r, 1f);
         }
         for (Object[] v : MOVES) if (v[2] != null) for (int i = 3; i < v.length; i++) set(e, (String) v[i], v[2]);
         Map<String, List<String>> all = new LinkedHashMap<>();
         List<String> rest = once(size, draw);
         all.put("rest", rest);
         for (Object[] v : MOVES) {
            if (Arrays.asList(fixed).contains(v[3])) continue;
            boolean any = false;
            List<Object> old = new ArrayList<>();
            for (int i = 3; i < v.length; i++) {
               Field f = field(e.getClass(), (String) v[i]);
               old.add(f != null && f.getType() == float[].class ? ((float[]) f.get(e)).clone() : null);
               any |= set(e, (String) v[i], v[1]);
            }
            if (!any) continue;
            List<String> now = once(size, draw);
            if (!now.equals(rest)) all.put((String) v[0], now);
            for (int i = 3; i < v.length; i++) {
               if (old.get(i - 3) instanceof float[] a) { float[] to = (float[]) field(e.getClass(), (String) v[i]).get(e); System.arraycopy(a, 0, to, 0, a.length); }
               else set(e, (String) v[i], v[2]);
            }
         }
         cur.set(null, null);
         write(file, all);
      } catch (Throwable t) { System.out.println("ICVEHICLESHAPES failed " + file + " " + t + " " + t.getCause()); (t.getCause() == null ? t : t.getCause()).printStackTrace(); }
   }

   /** Street traffic is drawn from plain numbers: colour, seed, spin, steer, [bend of the trailer], night, brake. */
   static void traffic(String file, String cls, String name, Boolean first) {
      try {
         Method m = Arrays.stream(client.loadClass("net.indcomplex.client.traffic." + cls).getDeclaredMethods()).filter(x -> x.getName().equals(name)).findFirst().orElseThrow();
         m.setAccessible(true);
         field(client.loadClass("net.indcomplex.client.traffic.M"), "hidePeople").setBoolean(null, true);
         Map<String, List<String>> all = new LinkedHashMap<>();
         String[] tags = {"rest", "wheel", "steer", "bend", "night", "brake", "paint"};
         for (String tag : tags) {
            float[] turns = {tag.equals("wheel") ? 37 : 0, tag.equals("steer") ? 20 : 0, tag.equals("bend") ? 15 : 0};
            Class<?>[] p = m.getParameterTypes();
            Object[] a = new Object[p.length];
            all.put(tag, once(new float[]{1, 1, 1}, r -> {
               int f = 0, b = 0, n = 0;
               for (int i = 0; i < p.length; i++) {
                  if (i == 0) a[i] = r;
                  else if (p[i] == float.class) a[i] = turns[f++];
                  else if (p[i] == int.class) a[i] = n++ == 0 ? (tag.equals("paint") ? 0xFFFFFFFF : 0xFF808080) : 0;
                  else if (first != null && i == 1) a[i] = first;
                  else a[i] = b++ == 0 ? tag.equals("night") : tag.equals("brake");
               }
               m.invoke(null, a);
            }));
         }
         all.values().removeIf(new Predicate<>() { int i; public boolean test(List<String> x) { return i++ > 0 && x.equals(all.get("rest")); } });
         write(file, all);
      } catch (Throwable t) { System.out.println("ICVEHICLESHAPES failed " + file + " " + t); t.printStackTrace(); }
   }

   static void run(ServerLevel level) throws Exception {
      Path src = Path.of("build", "stubsrc"), bin = Path.of("build", "stubs").toAbsolutePath();
      Files.createDirectories(bin);
      List<String> cmd = new ArrayList<>(List.of(System.getProperty("user.home") + "/dev/claude-craft/bench/jdk/bin/javac", "-nowarn", "-proc:none", "-d", bin.toString()));
      try (Stream<Path> jars = Stream.concat(Files.walk(Path.of("libraries")), Files.walk(Path.of("mods")))) {
         cmd.add("-cp");
         cmd.add(jars.map(Path::toString).filter(x -> x.endsWith(".jar") && !x.matches(".*(-slim|-unpacked|-extra|server-1\\.21\\.1)\\.jar")).collect(Collectors.joining(":")));
      }
      for (var s : STUBS.entrySet()) {
         Path p = src.resolve(s.getKey().replace('.', '/') + ".java");
         Files.createDirectories(p.getParent());
         Files.writeString(p, s.getValue());
         cmd.add(p.toString());
      }
      ProcessBuilder make = new ProcessBuilder(cmd).redirectErrorStream(true);
      make.environment().remove("JAVA_TOOL_OPTIONS");
      Process p = make.start();
      String said = new String(p.getInputStream().readAllBytes());
      if (p.waitFor() != 0) throw new IllegalStateException("stubs: " + said);
      client = new Client(bin, new JarFile("mods/ic.jar"));
      ctx = client.loadClass("net.indcomplex.client.model.RenderCtx");
      @SuppressWarnings("unchecked") List<String> rows = (List<String>) ctx.getField("OUT").get(null);
      out = rows;

      String g = "client.vehicles.GroundModels", h = "client.vehicles.HeliModels", a = "client.aviation.AvClient", ride = "rides.client.RideModels";
      entity(level, "pickup_truck", "pickup_truck", g, "pickup", null);
      entity(level, "forklift", "forklift", g, "forklift", null);
      entity(level, "armored_truck", "armored_truck", g, "cashTruck", null);
      entity(level, "apc", "apc", g, "apc", null);
      for (String id : new String[]{"helicopter", "attack_helicopter", "transport_helicopter", "heavy_lift_helicopter"}) entity(level, id, id, h, "render", null);
      entity(level, "fighter_jet", "fighter_jet", "client.vehicles.AirModels", "jet", null);
      entity(level, "stealth_jet", "stealth_jet", "client.vehicles.StealthModel", "render", null);
      entity(level, "civil_plane", "civil_plane", a, "small", null);
      entity(level, "private_jet", "private_jet", a, "biz", null);
      entity(level, "passenger_airliner", "passenger_airliner", a, "liner", null);
      entity(level, "go_kart", "go_kart", "karts.client.KartModel", "render", null);
      entity(level, "electric_kart", "electric_kart", "karts.client.KartModel", "render", null);
      entity(level, "motorcycle", "motorcycle", ride, "motorcycle", null);
      entity(level, "dirt_bike", "dirt_bike", ride, "dirtBike", null);
      entity(level, "race_car", "race_car", ride, "raceCar", null);
      entity(level, "jet_ski", "jet_ski", ride, "jetSki", null);
      entity(level, "salvage_submarine", "salvage_submarine", "bigrides.client.SubModel", "render", null);
      entity(level, "patrol_boat", "patrol_boat", "client.naval.PatrolModel", "render", new float[]{2, 2, 2});
      entity(level, "container_ship", "container_ship", "client.naval.ContainerShipModel", "render", new float[]{2.8f, 2.8f, 5f});
      int n = 0;
      for (String c : new String[]{"patrol", "corvette", "frigate", "destroyer"}) entity(level, "warship_" + c, "warship", "client.naval.WarshipModel", "render", new float[]{1, 1, 1}, "CLS", n++);
      entity(level, "gunboat", "gunboat", "client.naval.WarshipModel", "render", new float[]{1, 1, 1}, "CLS", 4);
      n = 0;
      for (String d : new String[]{"recon_quadcopter", "fpv_strike_drone", "recon_uav"}) entity(level, d, "drone", "client.drones.DroneRenderer", null, new float[]{1, 1, 1}, "D_TYPE", n++);
      traffic("car_sedan", "TrafficModels", "car", true);
      traffic("car_hatchback", "TrafficModels", "car", false);
      for (String[] t : new String[][]{{"car_pickup", "pickup"}, {"car_box_truck", "boxTruck"}, {"semi", "semi"}, {"bus", "bus"}, {"mil_truck", "milTruck"}, {"escort", "escort"}}) traffic(t[0], "TrafficModels", t[1], null);
      traffic("car_van", "CarModels", "van", null);
      traffic("car_sports", "CarModels", "sports", null);
   }
}
