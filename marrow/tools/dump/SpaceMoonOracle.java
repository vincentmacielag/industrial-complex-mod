package icspacemoonoracle;

import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.indcomplex.moonbase.ModulePlans;
import net.indcomplex.space.moon.terrain.MoonChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Expected results of the original's Moon code, written by calling it. */
@Mod("icspacemoonoracle")
public class SpaceMoonOracle {
   static final Path OUT = Path.of("oracle");
   static final String BASE = "net.indcomplex.moonbase.";
   static final String[] TYPES = {"hab", "power", "pad", "greenhouse", "garage"};

   public SpaceMoonOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

   interface Part { void run() throws Exception; }

   void started(ServerStartedEvent e) {
      part("ground", SpaceMoonOracle::ground);
      part("modules", SpaceMoonOracle::modules);
      part("work", SpaceMoonOracle::work);
      part("inside", SpaceMoonOracle::inside);
      part("plants", SpaceMoonOracle::plants);
      part("winds", SpaceMoonOracle::winds);
      part("items", SpaceMoonOracle::items);
   }

   static void part(String name, Part p) {
      try { p.run(); System.out.println("icspacemoonoracle " + name + " ok"); }
      catch (Throwable t) { t.printStackTrace(); System.out.println("icspacemoonoracle " + name + " FAILED " + t); }
   }

   static void table(String name, String head, List<Object[]> rows) throws Exception {
      Files.createDirectories(OUT);
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve(name)))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) {
            StringBuilder b = new StringBuilder();
            for (Object o : r) b.append(b.length() == 0 ? "" : "\t").append(o instanceof Boolean x ? x ? "1" : "0" : String.valueOf(o));
            w.print(b + "\n");
         }
      }
   }

   static Object call(String type, String name, Object... args) throws Exception {
      for (Method m : Class.forName(type).getDeclaredMethods()) {
         if (!m.getName().equals(name) || m.getParameterCount() != args.length || !Modifier.isStatic(m.getModifiers())) continue;
         m.setAccessible(true);
         return m.invoke(null, args);
      }
      throw new NoSuchMethodException(type + "." + name);
   }

   static void ground() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(3);
      for (int i = 0; i < 6000; i++) {
         int wide = i % 3 == 0 ? 120 : i % 3 == 1 ? 900 : 200000;
         int x = (i % 3 == 2 ? 0 : 100000) + r.nextInt(wide * 2 + 1) - wide, z = (i % 3 == 2 ? 0 : 100000) + r.nextInt(wide * 2 + 1) - wide;
         rows.add(new Object[] {i, x, z, MoonChunkGenerator.height(x, z), call("net.indcomplex.space.moon.terrain.MoonChunkGenerator", "ice", x, z)});
      }
      table("space_moon_ground.tsv", "id x z top ice", rows);
   }

   static String name(BlockState s) {
      String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
      for (Property<?> p : s.getProperties()) if (p.getName().equals("kind") || p.getName().equals("moisture")) id += "[" + p.getName() + "=" + s.getValue(p).toString().toLowerCase(java.util.Locale.ROOT) + "]";
      return id;
   }

   static void modules() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      for (String id : TYPES) {
         ModulePlans.Type t = ModulePlans.type(id);
         for (ModulePlans.Piece p : ModulePlans.pieces(t, new BlockPos(1000, 70, -500)))
            rows.add(new Object[] {id, p.at().getX() - 1000, p.at().getY() - 70, p.at().getZ() + 500, name(p.state())});
      }
      table("space_moon_modules.tsv", "module x y z block", rows);
   }

   static String state(CompoundTag b) {
      StringBuilder s = new StringBuilder();
      for (Tag x : b.getList("modules", Tag.TAG_COMPOUND)) {
         CompoundTag m = (CompoundTag) x;
         s.append(m.getString("type") + "," + m.getInt("n") + "," + m.getInt("ticks") + "," + m.getInt("stall") + ";");
      }
      for (String id : TYPES) s.append(b.getCompound("kits").getInt(id + "_kit") + "/");
      return s.toString();
   }

   static void work() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(8);
      for (int c = 0; c < 60; c++) {
         String owner = "b:company_" + r.nextInt(100000);
         CompoundTag b = new CompoundTag(), kits = new CompoundTag();
         b.put("kits", kits);
         for (String id : TYPES) kits.putInt(id + "_kit", r.nextInt(4));
         String first = state(b);
         for (int step = 0; step < 40; step++) {
            String op = new String[] {"build", "build", "cancel", "work", "work", "work"}[r.nextInt(6)], arg = "", said = "";
            if (op.equals("build")) said = (String) call(BASE + "Base", "build", b, arg = TYPES[r.nextInt(5)]);
            if (op.equals("cancel")) { int i = r.nextInt(5); arg = "" + i; b.getList("modules", Tag.TAG_COMPOUND); said = (String) call(BASE + "Base", "cancel", b, i); }
            if (op.equals("work")) {
               int builders = r.nextInt(5), times = 1 + r.nextInt(40);
               arg = builders + "," + times;
               for (int k = 0; k < times; k++) call(BASE + "Base", "work", b, builders, (long) owner.hashCode());
            }
            rows.add(new Object[] {c, step, owner, first, op, arg, said, state(b), call(BASE + "Base", "powered", b)});
         }
      }
      table("space_moon_work.tsv", "case step owner first op arg said modules powered", rows);
   }

   static void inside() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(9);
      for (int i = 0; i < 4000; i++) {
         CompoundTag b = new CompoundTag();
         ListTag all = new ListTag();
         int slot = r.nextInt(5), mask = r.nextInt(8);
         b.putInt("slot", slot); b.putInt("y", 70);
         String[][] m = {{"hab", "0"}, {"hab", "1"}, {"greenhouse", "0"}};
         for (int k = 0; k < 3; k++) {
            if ((mask >> k & 1) == 0) continue;
            CompoundTag t = new CompoundTag();
            t.putString("type", m[k][0]); t.putInt("n", Integer.parseInt(m[k][1])); t.putInt("ticks", 6000);
            all.add(t);
         }
         b.put("modules", all);
         BlockPos site = net.indcomplex.moonbase.Base.site(b);
         BlockPos p = site.offset(r.nextInt(38) - 18, r.nextInt(6) - 1, r.nextInt(5) - 2);
         boolean room = false;
         for (Tag x : all) {
            CompoundTag t = (CompoundTag) x;
            ModulePlans.Type type = ModulePlans.type(t.getString("type"));
            room |= ModulePlans.air(type, (BlockPos) call(BASE + "Base", "origin", b, type, t.getInt("n"))).isInside(p);
         }
         rows.add(new Object[] {i, slot, mask, p.getX(), p.getY(), p.getZ(), room, call(BASE + "Tubes", "inside", b, p)});
      }
      table("space_moon_inside.tsv", "id slot mask x y z room tube", rows);
   }

   static void plants() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(10);
      for (int c = 0; c < 40; c++) {
         CompoundTag t = new CompoundTag();
         long now = 1 + r.nextInt(5000);
         for (int step = 0; step < 20; step++) {
            now += r.nextInt(9000);
            int add = r.nextInt(3) == 0 ? 0 : r.nextInt(60);
            boolean power = r.nextInt(4) > 0;
            call("net.indcomplex.moon2.Work", "cook", t, now, power);
            t.putInt("ice", t.getInt("ice") + add);
            rows.add(new Object[] {c, step, now, power, add, t.getInt("ice"), t.getInt("oxygen"), t.getLong("since")});
         }
      }
      table("space_moon_plants.tsv", "case step now power add ice oxygen since", rows);
   }

   /** Items of the space packages with their name, list price and stack size. */
   static void items() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      for (String id : ("liquid_oxygen liquid_methane launch_mount landing_pad flight_console tracking_dish propellant_tank flame_deflector tower_section launch_tower_section catch_arm"
            + " crew_gantry crew_capsule moon_lander space_helmet space_suit_torso space_suit_legs space_suit_boots moon_console hab_kit power_kit pad_kit greenhouse_kit garage_kit"
            + " lunar_builder_robot space_station_module planetary_rover space_telescope moon_oxygen_plant lunar_lab rover_charger company_flag lunar_ice sample_kit lunar_sample sample_report").split(" ")) {
         var item = BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", id));
         if (item == net.minecraft.world.item.Items.AIR) { System.out.println("icspacemoonoracle no item " + id); continue; }
         rows.add(new Object[] {id, item.getDescription().getString(), net.indcomplex.economy.Prices.base("indcomplex:" + id), item.getDefaultMaxStackSize()});
      }
      table("space_moon_items.tsv", "id name price stack", rows);
   }

   static void winds() throws Exception {
      List<Object[]> rows = new ArrayList<>();
      Random r = new Random(11);
      for (int i = 0; i < 1000; i++) {
         int dx = r.nextInt(3001) - 1500, dz = r.nextInt(3001) - 1500;
         rows.add(new Object[] {i, dx, dz, call("net.indcomplex.npclaunch.NpcSites", "where", (double) dx, (double) dz)});
      }
      table("space_moon_winds.tsv", "id dx dz where", rows);
   }
}
