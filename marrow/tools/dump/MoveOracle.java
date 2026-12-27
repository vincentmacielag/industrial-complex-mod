package icdump;

import com.mojang.authlib.GameProfile;
import java.io.PrintWriter;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.indcomplex.aviation.AirLots;
import net.indcomplex.aviation.Airports;
import net.indcomplex.aviation.Ap;
import net.indcomplex.aviation.CivilPlane;
import net.indcomplex.aviation.Flights;
import net.indcomplex.cars.CarKind;
import net.indcomplex.cars.CivilianCar;
import net.indcomplex.core.DamageTypes;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.drones.DroneEntity;
import net.indcomplex.drones.DroneItem;
import net.indcomplex.drones.DroneType;
import net.indcomplex.karts.KartEntity;
import net.indcomplex.naval.CargoFreighter;
import net.indcomplex.naval.FreightJobs;
import net.indcomplex.naval.PatrolBoat;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.naval.WarShip;
import net.indcomplex.rail.RailNet;
import net.indcomplex.rail.Timetable;
import net.indcomplex.rail.Track;
import net.indcomplex.rail.TrainManager;
import net.indcomplex.rail.TrainPose;
import net.indcomplex.security.Wanted;
import net.indcomplex.ship.Reach;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipData;
import net.indcomplex.ship.TrainLink;
import net.indcomplex.ship.Travel;
import net.indcomplex.tank.TankEntity;
import net.indcomplex.traffic.Kinds;
import net.indcomplex.traffic.Route;
import net.indcomplex.traffic.Traffic;
import net.indcomplex.traffic.TrafficData;
import net.indcomplex.traffic.TrafficVehicle;
import net.indcomplex.bigrides.SubEntity;
import net.indcomplex.rides.JetSki;
import net.indcomplex.rides.RaceCar;
import net.indcomplex.rides.RideBike;
import net.indcomplex.vehicles.AttackHeli;
import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.CashTruck;
import net.indcomplex.vehicles.Forklift;
import net.indcomplex.vehicles.Helicopter;
import net.indcomplex.vehicles.HeavyLift;
import net.indcomplex.vehicles.Pickup;
import net.indcomplex.vehicles.StealthJet;
import net.indcomplex.vehicles.TransportHeli;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles2.FuelPrice;
import net.indcomplex.vehicles2.FuelPumpBlock;
import net.indcomplex.vehicles2.FuelPumpBlockEntity;
import net.indcomplex.vehicles2.JerrycanItem;
import net.indcomplex.vehicles2.V2;
import net.indcomplex.vehicles2.WrenchItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Expected move tables and original tick rows, written by the original mod itself on the VPS. */
@Mod("icmoveoracle")
public class MoveOracle {
   static final Path OUT_ORACLE = Path.of("oracle");
   static final Path OUT_MOVE = Path.of("move");
   static final String[] RUN_VEHICLES = {
      "pickup_truck", "forklift", "armored_truck", "apc", "car_sedan", "car_sports", "go_kart", "electric_kart", "tank"
   };
   /** ice drives exactly like flat ground, so it has no runs */
   static final String[] ROUGH_VEHICLES = {"pickup_truck", "car_sedan", "go_kart", "tank"};
   static final String[] CRASH_AMOUNTS = {"1", "5", "6", "10", "60", "600"};

   public MoveOracle() {
      NeoForge.EVENT_BUS.addListener(this::started);
   }

   void started(ServerStartedEvent e) {
      try {
         run(e.getServer().overworld());
         System.out.println("ICMOVEORACLE ok");
      } catch (Throwable t) {
         t.printStackTrace();
         System.out.println("ICMOVEORACLE failed " + t);
      }
   }

   static String cell(Object o) {
      if (o == null) return "";
      if (o instanceof Double || o instanceof Float) return fmt(((Number)o).doubleValue());
      return o.toString().replaceAll("[\\t\\r\\n]+", " ");
   }

   static String fmt(double v) {
      if (Double.isNaN(v)) return "nan";
      if (Double.isInfinite(v)) return v > 0.0 ? "inf" : "-inf";
      if (v == 0.0) return "0";
      String s = String.format(Locale.ROOT, "%.17g", v);
      int e = s.indexOf('e');
      if (e < 0) e = s.indexOf('E');
      int end = e < 0 ? s.length() : e;
      int dot = s.indexOf('.');
      if (dot >= 0 && dot < end) {
         int k = end;
         while (k > dot + 1 && s.charAt(k - 1) == '0') k--;
         if (k == dot + 1) k = dot;
         s = s.substring(0, k) + (e < 0 ? "" : s.substring(e));
      }
      return s.equals("-0") ? "0" : s;
   }

   static String bitsCell(Object o) {
      if (o == null) return "";
      if (o instanceof Double d) return Long.toString(Double.doubleToRawLongBits(d));
      if (o instanceof Float f) return Long.toString(Float.floatToRawIntBits(f) & 0xffffffffL);
      return o.toString().replaceAll("[\\t\\r\\n]+", " ");
   }

   static void table(String dir, String name, String head, List<Object[]> rows) throws Exception {
      table(dir, name, head, rows, false);
   }

   static void tableBits(String dir, String name, String head, List<Object[]> rows) throws Exception {
      table(dir, name, head, rows, true);
   }

   static void table(String dir, String name, String head, List<Object[]> rows, boolean bits) throws Exception {
      Files.createDirectories(Path.of(dir));
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of(dir, name + ".tsv")))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] row : rows) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < row.length; i++) {
               if (i > 0) b.append('\t');
               b.append(bits ? bitsCell(row[i]) : cell(row[i]));
            }
            w.print(b.toString().stripTrailing() + "\n");
         }
      }
      System.out.println("ICMOVEORACLE " + dir + "/" + name + " rows " + rows.size());
   }

   static long cellBits(Object o) {
      if (o instanceof Double d) return Double.doubleToRawLongBits(d);
      if (o instanceof Float f) return Float.floatToRawIntBits(f) & 0xffffffffL;
      return ((Number)o).longValue();
   }

   static long mix(int column, long bits) {
      long h = bits + (column + 1) * 0x9E3779B97F4A7C15L;
      h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
      h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
      return h ^ (h >>> 31);
   }

   /** The driver's messages as bits: 1 low fuel, 2 out of fuel, 4 battery empty, 8 anything else. */
   static int warnBits(String text) {
      int bits = 0;
      for (String part : text.split("\\|")) {
         bits |= part.isEmpty() ? 0 : part.equals("LOW FUEL") ? 1 : part.equals("OUT OF FUEL") ? 2 : part.equals("BATTERY EMPTY") ? 4
            : part.startsWith("Tyres are three") ? 16 : part.startsWith("The tyres are gone") ? 32 : part.startsWith("Tyres ") ? 64 : part.startsWith("Crash!") ? 0 : 8;
      }
      return bits;
   }

   static final int FULL_EVERY = 50;

   /**
    * Tick runs, small: the first and every 50th tick of a run in full; any other tick holds what the world gave
    * (`host`, and `moved` too unless the run is free) where it changed, and `hash` covers every `checked` cell,
    * with `moved` in a free run. A free run needs nothing from the world but its first row.
    */
   static void runs(String name, String head, String host, String moved, String checked, String free,
      List<Object[]> rows) throws Exception {
      List<String> names = List.of(head.split(" "));
      Set<String> hosts = Set.of(host.split(" ")), moves = Set.of(moved.split(" "));
      Set<String> checks = Set.of(checked.split(" ")), frees = Set.of(free.split(" "));
      List<String> order = new ArrayList<>(List.of("tick", "hash", "free"));
      for (Set<String> group : List.of(hosts, moves, checks, Set.copyOf(names))) {
         if (!names.containsAll(group)) throw new IllegalStateException(name + " has no column of " + group);
         for (String column : names) if (group.contains(column) && !order.contains(column)) order.add(column);
      }
      int warnCol = names.indexOf("warn");
      Object[] known = null;
      List<Object[]> out = new ArrayList<>();
      for (Object[] row : rows) {
         if (warnCol >= 0) row[warnCol] = warnBits((String)row[warnCol]);
         int tick = (Integer)row[names.indexOf("tick")];
         boolean isFree = frees.contains((String)row[names.indexOf("scenario")]);
         if (tick == 0) known = new Object[order.size()];
         Object[] cells = new Object[order.size()];
         long hash = 0L;
         for (int i = 3; i < cells.length; i++) {
            String column = order.get(i);
            Object value = row[names.indexOf(column)];
            boolean isMoved = moves.contains(column);
            if (checks.contains(column) || (isFree && isMoved)) hash += mix(i, cellBits(value));
            boolean given = hosts.contains(column) || (isMoved && !isFree);
            if (tick % FULL_EVERY == 0 || (given && !bitsCell(value).equals(bitsCell(known[i])))) {
               cells[i] = value;
               known[i] = value;
            }
         }
         cells[0] = tick;
         cells[1] = hash;
         cells[2] = tick == 0 ? (isFree ? 1 : 0) : null;
         out.add(cells);
      }
      tableBits("oracle", name, String.join(" ", order), out);
   }

   static Method findMethod(Class<?> type, String name, Class<?>... args) {
      for (Class<?> c = type; c != null; c = c.getSuperclass()) {
         try {
            Method m = c.getDeclaredMethod(name, args);
            m.setAccessible(true);
            return m;
         } catch (NoSuchMethodException ignored) {
         }
      }
      return null;
   }

   static Field findField(Class<?> type, String name) {
      for (Class<?> c = type; c != null; c = c.getSuperclass()) {
         try {
            Field f = c.getDeclaredField(name);
            f.setAccessible(true);
            return f;
         } catch (NoSuchFieldException ignored) {
         }
      }
      return null;
   }

   static Object call(Object target, String name, Class<?>[] args, Object... values) {
      try {
         Method m = findMethod(target.getClass(), name, args);
         return m == null ? null : m.invoke(target, values);
      } catch (Throwable t) {
         throw new RuntimeException("call " + name + " on " + target.getClass().getName(), t);
      }
   }

   static double number(Object target, String name) {
      Object value = call(target, name, new Class<?>[0]);
      return value instanceof Number n ? n.doubleValue() : 0.0;
   }

   static Object field(Object target, String name) {
      try {
         Field f = findField(target.getClass(), name);
         return f == null ? null : f.get(target);
      } catch (Throwable t) {
         return null;
      }
   }

   static EntityType<?> type(String id) {
      return BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id));
   }

   static String domainOf(Entity e) {
      if (e instanceof VehicleBase) {
         if (e instanceof Fighter) return "plane";
         if (e instanceof Helicopter) return "heli";
         return "land";
      }
      if (e instanceof net.indcomplex.naval.ShipBase) return "ship";
      if (e instanceof net.indcomplex.rail.TrainEntity) return "train";
      return "drone";
   }

   static String modelOf(Entity e) {
      if (e instanceof CivilPlane) return "plane";
      if (e instanceof Fighter) return "fighter";
      if (e instanceof Helicopter) return "heli";
      if (e instanceof TankEntity) return "tank";
      if (e instanceof JetSki) return "jet_ski";
      if (e instanceof SubEntity) return "sub";
      if (e instanceof VehicleBase) return "land";
      if (e instanceof net.indcomplex.naval.ShipBase) return "ship";
      if (e instanceof net.indcomplex.rail.TrainEntity) return "train";
      return "drone";
   }

   static String weaponKind(Entity e, String id) {
      if (e instanceof TankEntity) return "main gun + coax MG";
      if (e instanceof AttackHeli) return "chain gun + rockets + guided missiles";
      if (e instanceof TransportHeli) return "2 door guns";
      if (e instanceof Fighter && !(e instanceof CivilPlane)) {
         return e instanceof StealthJet ? "cannon + 4 missiles" : "cannon + 2 missiles";
      }
      if (id.equals("apc")) return "turret autocannon";
      if (e instanceof PatrolBoat) return "deck gun";
      if (e instanceof WarShip) return "deck guns";
      if (id.equals("fpv_strike_drone")) return "detonate";
      return "";
   }

   static String groupOf(Entity e) {
      if (e instanceof TankEntity) return "tracked land";
      if (e instanceof CivilPlane) return "civil fixed wing";
      if (e instanceof Fighter) return "jet";
      if (e instanceof Helicopter) return "rotor";
      if (e instanceof JetSki || e instanceof SubEntity) return "small boat";
      if (e instanceof VehicleBase) return "wheeled land";
      if (e instanceof net.indcomplex.naval.ShipBase) return "surface ship";
      if (e instanceof net.indcomplex.rail.TrainEntity) return "rail schedule";
      return "multi/fixed drone";
   }

   void writeVehicleTables(ServerLevel level) throws Exception {
      List<Object[]> cars = new ArrayList<>();
      for (CarKind k : CarKind.values()) {
         cars.add(new Object[]{k.id, k.label, k.len, k.wid, k.hgt, k.bbW, k.bbH, k.cushion, k.wheelPx,
            k.hp, k.speed, k.accel, k.turn, k.seats, k.slots, k.price});
      }
      table("move", "cars", "id label length width height bb_width bb_height cushion wheel_px max_health max_speed accel turn_rate seats trunk_slots price", cars);

      List<Object[]> rows = new ArrayList<>();
      String[] ids = {
         "pickup_truck", "forklift", "armored_truck", "apc", "car_sedan", "car_hatchback", "car_pickup", "car_van",
         "car_box_truck", "car_sports", "car_police", "go_kart", "electric_kart", "tank", "helicopter",
         "attack_helicopter", "transport_helicopter", "heavy_lift_helicopter", "fighter_jet", "stealth_jet",
         "civil_plane", "private_jet", "passenger_airliner", "patrol_boat", "cargo_freighter", "container_ship",
         "warship", "gunboat", "train", "motorcycle", "dirt_bike", "race_car", "jet_ski", "salvage_submarine"
      };
      for (String id : ids) {
         EntityType<?> t = type(id);
         Entity e = t == null ? null : t.create(level);
         if (e == null) {
            System.out.println("ICMOVEORACLE missing entity " + id);
            continue;
         }
         String cls = e.getClass().getName().replace("net.indcomplex.", "");
         double health = number(e, "maxHealth");
         double armor = e instanceof VehicleBase ? number(e, "armor") : 1.0;
         double speed = number(e, "maxSpeed");
         double accel = number(e, "accel");
         double turn = number(e, "turnRate");
         double grip = e instanceof VehicleBase ? number(e, "grip") : 0.0;
         double wheelPx = e instanceof VehicleBase ? number(e, "wheelRadiusPx") : 0.0;
         double step = e instanceof VehicleBase ? number(e, "stepHeight") : 0.0;
         int seats = 0;
         double fuelCap = 0.0;
         double minutes = 0.0;
         boolean takesFuel = false;
         String fuelName = "";
         double modelScale = 1.0;
         double cull = 0.0;
         double camera = 0.0;
         double chase = 0.0;
         double enginePitch = 0.0;
         double hornPitch = 0.0;
         boolean controls = false;
         int weapons = 0;
         String weapon = "";
         String notes = "";
         if (e instanceof VehicleBase v) {
            seats = (int)number(v, "maxSeats");
            fuelCap = number(v, "fuelCap");
            minutes = V2.minutes(v);
            takesFuel = (boolean)call(v, "takesFuel", new Class<?>[0]);
            fuelName = String.valueOf(call(v, "fuelName", new Class<?>[0]));
            modelScale = number(v, "modelScale");
            cull = number(v, "cullRadius");
            camera = number(v, "cameraDistance");
            chase = number(v, "chaseDistance");
            enginePitch = number(v, "engineSoundPitch");
            hornPitch = number(v, "hornPitch");
            controls = (boolean)call(v, "controlsByPlayer", new Class<?>[0]);
            weapon = weaponKind(v, id);
            weapons = weapon.isEmpty() ? 0 : 1;
         } else if (e instanceof net.indcomplex.naval.ShipBase s) {
            seats = (int)number(s, "maxSeats");
            modelScale = 1.0;
            cull = 0.0;
            camera = 0.0;
            chase = 0.0;
            enginePitch = 0.0;
            hornPitch = number(s, "hornPitch");
            weapon = weaponKind(s, id);
            weapons = weapon.isEmpty() ? 0 : 1;
         } else if (e instanceof net.indcomplex.rail.TrainEntity) {
            seats = 8;
            notes = "TrainManager runs schedules on Track; 8 seats";
         }
         double needsFuelMode = 1.0;
         if (e instanceof CivilPlane) needsFuelMode = 0.0;
         double speedMul = 0.0;
         double speedMulHooked = 0.0;
         double rotateAt = 0.0;
         double stall = 0.0;
         double planeYawRate = 0.0;
         double planePitchRate = 0.0;
         double pitchLimit = 0.0;
         double draft = 0.0;
         double halfLength = 0.0;
         int variant = 0;
         if (e instanceof AttackHeli) variant = 1;
         else if (e instanceof TransportHeli) variant = 2;
         else if (e instanceof HeavyLift) variant = 3;
         if (e instanceof Helicopter) {
            speedMul = number(e, "speedMul");
            if (e instanceof HeavyLift) speedMulHooked = 0.5;
         }
         if (e instanceof CivilPlane cp) {
            variant = cp instanceof CivilPlane.Small ? 0 : (cp instanceof CivilPlane.Biz ? 1 : 2);
            rotateAt = number(cp, "rotateAt");
            stall = number(cp, "stall");
            planeYawRate = number(cp, "yawRate");
            planePitchRate = number(cp, "pitchRate");
            pitchLimit = number(cp, "pitchLimit");
         } else if (e instanceof StealthJet) {
            variant = 1;
         }
         if (e instanceof net.indcomplex.naval.ShipBase s) {
            draft = number(s, "draft");
            halfLength = number(s, "halfLength");
            if (e instanceof PatrolBoat) variant = 0;
            else if (e instanceof net.indcomplex.naval.CargoFreighter) variant = 1;
            else if (e instanceof net.indcomplex.naval.NpcShip) variant = 2;
            else if (e instanceof WarShip) variant = id.equals("gunboat") ? 4 : 3;
         }
         rows.add(new Object[]{id, cls, domainOf(e), modelOf(e), groupOf(e), seats, fuelCap, minutes,
            takesFuel ? 1 : 0, fuelName, needsFuelMode, health, armor, speed, accel, turn, grip, wheelPx, step,
            modelScale, cull, camera, chase, enginePitch, hornPitch, controls ? 1 : 0, weapons, weapon, notes,
            speedMul, speedMulHooked, rotateAt, stall, planeYawRate, planePitchRate, pitchLimit, variant,
            draft, halfLength, 0.0, 0.0, 0.0, 0.0, 0, e.getBbWidth(), e.getBbHeight()});
         if (e instanceof net.indcomplex.rail.TrainEntity == false) {
            // no level side effects for unadded entities
         }
      }
      for (DroneType d : DroneType.values()) {
         String cls = "drones.DroneEntity (" + d.name() + ")";
         String weapon = weaponKind(null, d.id);
         int weapons = weapon.isEmpty() ? 0 : 1;
         rows.add(new Object[]{d.id, cls, "drone", "drone", "multi/fixed drone", 0, 1.0,
            d.batterySeconds / 60.0, 0, "BATTERY", 1.0, d.health, 1.0, d.topSpeed / 20.0, 0.0, 0.0, 0.0, 0.0,
            0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0, weapons, weapon,
            "width=" + fmt(d.width) + " height=" + fmt(d.height) + " climb=" + fmt(d.climb)
               + " range=" + d.range + " fixed_wing=" + d.fixedWing + " entity=drone",
            0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, d.ordinal(), 0.0, 0.0,
            d.topSpeed, d.climb, d.range, d.batterySeconds * 20, d.fixedWing ? 1 : 0, d.width, d.height});
      }
      table("move", "vehicles",
         "id original_class domain model rule_group seats fuel_cap run_minutes takes_fuel fuel_name needs_fuel "
            + "max_health armor max_speed accel turn_rate grip wheel_radius_px step_height model_scale cull_radius "
            + "camera_distance chase_distance engine_pitch horn_pitch controls_by_player weapons weapon notes "
            + "speed_mul speed_mul_hooked rotate_at stall plane_yaw_rate plane_pitch_rate pitch_limit variant "
            + "draft half_length drone_top_speed drone_climb drone_range drone_battery_ticks "
            + "drone_fixed_wing width height", rows);

      List<Object[]> models = new ArrayList<>();
      models.add(new Object[]{"land", "land", "wheeled land", 1, 1.0, 0.1, 0.8, 0.99, 2.2, 0.65, 2.0, 0.75,
         0.965, 0.995, 0.003, 0.997, 0.4, 0.97, 0,
         0.18, 5.0, 0.55, 0.45, 1.3, 1.0, 0.0, 1.0, -0.01,
         0.04, 0.06, 0.98, -0.05, 0.8, 0.02, 0.5, 0.6, 0.01, 0.25, 0.0});
      models.add(new Object[]{"tank", "tank", "tracked land", 1, 1.0, 0.1, 0.75, 0.99, 2.5, 0.5, 2.5, 0.8,
         0.93, 0.995, 0.004, 1.0, 0.45, 0.97, 1,
         0.0, 0.0, 0.0, 0.0, 1.3, 1.0, 0.4, 0.5, -0.01,
         0.04, 0.06, 0.98, -0.05, 0.8, 0.02, 0.5, 0.6, 0.01, 0.25, 0.2});
      String[] otherModels = {"heli", "fighter", "plane", "ship", "train", "drone", "jet_ski", "sub"};
      String[] otherDomains = {"heli", "plane", "plane", "ship", "train", "drone", "jet_ski", "sub"};
      String[] otherGroups = {"rotor", "jet", "civil fixed wing", "surface ship", "rail schedule", "multi/fixed drone",
         "small boat", "small boat"};
      for (int i = 0; i < otherModels.length; i++) {
         Object[] row = new Object[4 + 35];
         row[0] = otherModels[i];
         row[1] = otherDomains[i];
         row[2] = otherGroups[i];
         row[3] = 1;
         for (int j = 4; j < row.length; j++) row[j] = 0;
         models.add(row);
      }
      table("move", "models",
         "model domain rule_group implemented g_ground g_air brake_ground brake_air fwd_neg_gain fwd_drag "
            + "rev_pos_gain rev_neg_gain coast_ground coast_air stop_epsilon damping reverse_limit grip_air turn_kind "
            + "turn_low_base turn_low_slope turn_mid_base turn_mid_span turn_mid_offset turn_cap turn_tank_drag "
            + "turn_tank_speed_div turn_flip_threshold vy_ground_offset vy_air_sub vy_air_mul water_vy_floor "
            + "water_vy_mul water_vy_add track_single_halve track_steer_add track_steer_speed_min track_steer_factor grip_ground", models);

      List<Object[]> rules = new ArrayList<>();
      rules.add(new Object[]{"fuel_burn_batch", "0.05"});
      rules.add(new Object[]{"fuel_low_frac", "0.15"});
      rules.add(new Object[]{"fuel_out_level", "0.01"});
      rules.add(new Object[]{"fuel_set_epsilon", "0.001"});
      rules.add(new Object[]{"fuel_load_base", "0.1"});
      rules.add(new Object[]{"fuel_load_span", "0.9"});
      rules.add(new Object[]{"fuel_load_min_speed", "0.1"});
      rules.add(new Object[]{"fuel_seconds_per_minute", "60"});
      rules.add(new Object[]{"fuel_ticks_per_second", "20"});
      rules.add(new Object[]{"kart_speed_keep", "0.9"});
      rules.add(new Object[]{"kart_speed_add", "0.1"});
      rules.add(new Object[]{"kart_speed_cap", "3.0"});
      rules.add(new Object[]{"engine_flash_period", "150"});
      rules.add(new Object[]{"engine_flash_off", "22"});
      rules.add(new Object[]{"engine_flash_power", "0.55"});
      rules.add(new Object[]{"wreck_burn_base", "80"});
      rules.add(new Object[]{"wreck_burn_span", "40"});
      rules.add(new Object[]{"wreck_after_ticks", "5"});
      rules.add(new Object[]{"tank_wreck_timer", "6000"});
      rules.add(new Object[]{"crash_burn_explode", "5.0"});
      rules.add(new Object[]{"deg_to_rad", "0.01745329238474369"});
      rules.add(new Object[]{"pi", "3.141592653589793"});
      rules.add(new Object[]{"wheel_deg_factor", "180.0"});
      rules.add(new Object[]{"wheel_yaw_rate_factor", "6.0"});
      rules.add(new Object[]{"pixels_per_block", "16.0"});
      rules.add(new Object[]{"wheel_signed_epsilon", "0.001"});
      rules.add(new Object[]{"steer_want_clamp", "32.0"});
      rules.add(new Object[]{"steer_vis_lerp", "0.35"});
      rules.add(new Object[]{"steer_target_factor", "30.0"});
      rules.add(new Object[]{"steer_target_limit", "1.0"});
      rules.add(new Object[]{"degrees_circle", "360.0"});
      rules.add(new Object[]{"degrees_half", "180.0"});
      table("move", "rules", "key value", rules);
   }

   static final class Probe extends FakePlayer {
      final List<String> notes = new ArrayList<>();
      Probe(ServerLevel level) {
         this(level, "ic_move_oracle");
      }
      Probe(ServerLevel level, String name) {
         super(level, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
      }
      @Override public void displayClientMessage(net.minecraft.network.chat.Component c, boolean bar) {
         notes.add(c.getString());
      }
      @Override public void playNotifySound(SoundEvent s, SoundSource src, float volume, float pitch) {
      }
      @Override public void sendSystemMessage(net.minecraft.network.chat.Component c) {
      }
   }

   static final class Input {
      final double fwd;
      final double steer;
      final int flags;
      final double throttle;
      Input(double fwd, double steer, int flags, double throttle) {
         this.fwd = fwd;
         this.steer = steer;
         this.flags = flags;
         this.throttle = throttle;
      }
   }

   static Input inputAt(int tick) {
      if (tick < 60) return new Input(1.0, 0.0, 0, 0.5);
      if (tick < 90) return new Input(1.0, 1.0, 0, 0.5);
      if (tick < 120) return new Input(1.0, -1.0, 0, 0.5);
      if (tick < 140) return new Input(0.0, 0.0, 0, 0.5);
      if (tick < 160) return new Input(0.0, 0.0, 128, 0.5);
      if (tick < 180) return new Input(-1.0, 0.0, 0, 0.5);
      return new Input(1.0, 0.5, 0, 0.5);
   }

   static void setBlock(ServerLevel level, int x, int y, int z, BlockState state) {
      level.setBlock(new BlockPos(x, y, z), state, 2);
   }

   void clearTouched(ServerLevel level, List<BlockPos> touched) {
      for (BlockPos pos : touched) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
      touched.clear();
   }

   void put(List<BlockPos> touched, ServerLevel level, int x, int y, int z, BlockState state) {
      BlockPos pos = new BlockPos(x, y, z);
      level.setBlock(pos, state, 2);
      touched.add(pos);
   }

   void buildScene(ServerLevel level, int sceneIndex, int groundY, List<BlockPos> touched) {
      clearTouched(level, touched);
      int half = 48;
      BlockState stone = Blocks.STONE.defaultBlockState();
      BlockState slab = Blocks.STONE_SLAB.defaultBlockState();
      BlockState water = Blocks.WATER.defaultBlockState();
      for (int cx = -3; cx <= 3; cx++) {
         for (int cz = -1; cz <= 15; cz++) {
            level.setChunkForced(cx, cz, true);
         }
      }
      for (int x = -half; x <= half; x++) {
         for (int z = -8; z <= 232; z++) {
            if (sceneIndex == 4) {
               put(touched, level, x, groundY - 3, z, stone);
               put(touched, level, x, groundY - 2, z, water);
               put(touched, level, x, groundY - 1, z, water);
               continue;
            }
            put(touched, level, x, groundY - 1, z, sceneIndex == 3 ? Blocks.PACKED_ICE.defaultBlockState()
               : sceneIndex == 6 ? Blocks.GRASS_BLOCK.defaultBlockState() : stone);
            if (sceneIndex == 1 && z >= 8) {
               int k = Math.min((z - 8) / 2, 24);
               int full = k / 2;
               for (int j = 0; j < full; j++) put(touched, level, x, groundY + j, z, stone);
               if ((k & 1) == 1) put(touched, level, x, groundY + full, z, slab);
            }
            if (sceneIndex == 2 && z >= 20) put(touched, level, x, groundY, z, stone);
            if (sceneIndex == 5 && z >= 24 && z <= 25) {
               for (int y = groundY; y <= groundY + 2; y++) put(touched, level, x, y, z, stone);
            }
         }
      }
   }

   static double startY(int sceneIndex, int groundY) {
      return sceneIndex == 4 ? groundY - 1.0 : groundY;
   }

   int sceneIndex(String scenario) {
      if (scenario.equals("slope")) return 1;
      if (scenario.equals("step")) return 2;
      if (scenario.equals("ice")) return 3;
      if (scenario.equals("water")) return 4;
      if (scenario.equals("wall")) return 5;
      return 0;
   }

   void runTicks(ServerLevel level, List<Object[]> rows, int groundY, String scenario, String vehicleId) throws Exception {
      int scene = sceneIndex(scenario);
      EntityType<?> type = type(vehicleId);
      Entity created = type.create(level);
      if (!(created instanceof VehicleBase)) {
         created.discard();
         return;
      }
      VehicleBase v = (VehicleBase)created;
      double x0Start = 0.5;
      double y0Start = startY(scene, groundY);
      double z0Start = 0.5;
      v.setPos(x0Start, y0Start, z0Start);
      v.setYRot(0.0F);
      v.yRotO = 0.0F;
      v.xRotO = 0.0F;
      v.setDeltaMovement(Vec3.ZERO);
      v.xo = x0Start;
      v.yo = y0Start;
      v.zo = z0Start;
      v.tickCount = 0;
      level.addFreshEntity(v);
      Probe player = new Probe(level);
      try {
         Field vehicleField = findField(Entity.class, "vehicle");
         vehicleField.setAccessible(true);
         vehicleField.set(player, v);
         Method addPassenger = findMethod(Entity.class, "addPassenger", Entity.class);
         addPassenger.setAccessible(true);
         addPassenger.invoke(v, player);
      } catch (Throwable t) {
         throw new RuntimeException("attach passenger", t);
      }
      double cap = v.fuelCap();
      if (scenario.equals("fuel")) v.setFuel((float)(cap * 0.15 + 0.005));
      else if (scenario.equals("out")) v.setFuel(0.02F);
      else v.setFuel((float)cap);
      int dmg = 0;
      if (scenario.equals("engine")) dmg = 1;
      if (scenario.equals("dead")) dmg = 2;
      if (scenario.equals("track_l")) dmg = 4;
      if (scenario.equals("track_r")) dmg = 8;
      v.setDmg(dmg);
      v.setHealth(v.maxHealth());
      Method serverTick = findMethod(v.getClass(), "serverTick");
      Method drive = findMethod(v.getClass(), "drive", float.class, float.class, boolean.class);
      Method physics = findMethod(v.getClass(), "physics");
      Method clientVisuals = findMethod(v.getClass(), "clientVisuals");
      Method serverSpeed = findMethod(v.getClass(), "serverSpeed");
      if (serverTick == null || drive == null || physics == null) {
         throw new IllegalStateException("missing methods on " + v.getClass().getName());
      }
      serverTick.setAccessible(true);
      drive.setAccessible(true);
      physics.setAccessible(true);
      Object[][] out = new Object[1][];
      Input in = inputAt(0);
      int initDmg = dmg;
      for (int tick = 0; tick < 200; tick++) {
         in = inputAt(tick);
         double x0 = v.getX(), y0 = v.getY(), z0 = v.getZ();
         double xo0 = x0, yo0 = y0, zo0 = z0;
         Vec3 vel0 = v.getDeltaMovement();
         float yaw0 = v.getYRot();
         boolean ground0 = v.onGround();
         float fuel0 = v.fuel();
         int dmg0 = v.dmg();
         float health0 = v.health();
         int flags0 = v.flags();
         int tick0 = v.tickCount;
         double ss0 = serverSpeed == null ? 0.0 : ((Number)serverSpeed.invoke(v)).doubleValue();
         player.notes.clear();
         v.setOldPosAndRot();
         v.tickCount = tick0 + 1;
         v.baseTick();
         boolean water0 = v.isInWater();
         long day = level.getDayTime() % 24000;
         boolean dark = day > 12600 && day < 23400 || level.getMaxLocalRawBrightness(v.blockPosition()) < 7;
         serverTick.invoke(v);
         v.curFwd = (float)in.fwd;
         v.curSteer = (float)in.steer;
         v.inFlags = in.flags;
         v.inThrottle = (float)in.throttle;
         V2.filterControls(v);
         String warn = String.join("|", player.notes);
         Vec3 preDelta = v.getDeltaMovement();
         float preYaw = v.getYRot();
         drive.invoke(v, v.curFwd, v.curSteer, (v.inFlags & 128) != 0);
         Vec3 wanted = v.getDeltaMovement();
         float wantedYaw = v.getYRot();
         v.setDeltaMovement(preDelta);
         v.setYRot(preYaw);
         physics.invoke(v);
         double x1 = v.getX(), y1 = v.getY(), z1 = v.getZ();
         double xo1 = v.xo, yo1 = v.yo, zo1 = v.zo;
         Vec3 vel1 = v.getDeltaMovement();
         float yaw1 = v.getYRot();
         boolean ground1 = v.onGround();
         boolean water1 = v.isInWater();
         boolean hcol = v.horizontalCollision;
         boolean vcol = v.verticalCollision;
         float fuel1 = v.fuel();
         double ss1 = serverSpeed == null ? 0.0 : ((Number)serverSpeed.invoke(v)).doubleValue();
         boolean localCtrl = v.isControlledByLocalInstance();
         if (clientVisuals != null) clientVisuals.invoke(v);
         int flags1 = v.flags();
         boolean removed = v.isRemoved();
         rows.add(new Object[]{
            scenario, vehicleId, tick, in.fwd, in.steer, in.flags, warn,
            x0, y0, z0, vel0.x, vel0.y, vel0.z, yaw0, ground0 ? 1 : 0, water0 ? 1 : 0,
            fuel0, dmg0, health0, ss0, flags0,
            wanted.x, wanted.y, wanted.z, wantedYaw,
            x1, y1, z1, vel1.x, vel1.y, vel1.z, ground1 ? 1 : 0,
            hcol ? 1 : 0, fuel1, flags1, ss1,
            v.wheelAngle, v.steerVis, localCtrl ? 1 : 0, dark ? 1 : 0
         });
      }
      v.discard();
   }

   void writeRuns(ServerLevel level, int groundY) throws Exception {
      String head = "scenario vehicle tick fwd steer flags warn "
         + "x0 y0 z0 vx0 vy0 vz0 yaw0 grounded0 in_water0 fuel0 dmg0 health0 server_speed0 flags0 "
         + "wanted_vx wanted_vy wanted_vz wanted_yaw "
         + "x1 y1 z1 vx1 vy1 vz1 grounded1 hcol fuel1 flags1 server_speed1 "
         + "wheel_angle1 steer_vis1 local_ctrl dark";
      List<Object[]> rows = new ArrayList<>();
      List<BlockPos> touched = new ArrayList<>();
      String[][] plan = {
         {"flat", "fuel", "out", "engine", "dead", "track_l", "track_r"},
         {"slope"}, {"step"}, {}, {"water"}, {"wall"}
      };
      for (int scene = 0; scene < plan.length; scene++) {
         if (plan[scene].length == 0) continue;
         buildScene(level, scene, groundY, touched);
         for (String scenario : plan[scene]) {
            String[] vehicles = scenario.startsWith("track_") ? new String[]{"tank"} : scene == 0 ? RUN_VEHICLES : ROUGH_VEHICLES;
            for (String vehicle : vehicles) runTicks(level, rows, groundY, scenario, vehicle);
         }
      }
      clearTouched(level, touched);
      runs("move_runs", head, "fwd steer flags grounded0 in_water0 dark local_ctrl hcol grounded1 y1 vy1", "x1 z1 vx1 vz1",
         "wanted_vx wanted_vy wanted_vz wanted_yaw fuel1 health0 server_speed1 dmg0 flags1 warn wheel_angle1 steer_vis1",
         "flat fuel out engine dead track_l track_r", rows);
   }

   /** The same drive for every ride, with the boost key held now and then; the submarine goes down and up. */
   static Input rideInputAt(String id, int tick) {
      Input in = inputAt(tick);
      boolean sub = id.equals("salvage_submarine");
      int flags = in.flags;
      if (sub) flags = tick >= 20 && tick < 60 ? VehicleBase.IN_DOWN : tick >= 90 && tick < 170 ? VehicleBase.IN_UP : 0;
      else if (tick >= 30 && tick < 75 || tick >= 150 && tick < 170) flags |= VehicleBase.IN_BOOST;
      return new Input(in.fwd, in.steer, flags, in.throttle);
   }

   void runRide(ServerLevel level, List<Object[]> rows, int groundY, String scenario, String id) throws Exception {
      VehicleBase v = (VehicleBase)type(id).create(level);
      boolean sub = v instanceof SubEntity, afloat = scenario.startsWith("sea");
      double y = !afloat ? groundY : sub ? groundY - 4 : groundY - 0.3;
      v.setPos(0.5, y, 0.5);
      v.setYRot(0.0F);
      v.yRotO = 0.0F;
      v.setDeltaMovement(Vec3.ZERO);
      v.xo = 0.5;
      v.yo = y;
      v.zo = 0.5;
      v.tickCount = 0;
      level.addFreshEntity(v);
      attachProbe(level, v);
      v.setFuel(scenario.equals("fuel") ? v.fuelCap() * 0.15F + 0.005F : scenario.endsWith("out") ? 0.02F : v.fuelCap());
      v.setDmg(scenario.endsWith("engine") ? 1 : 0);
      v.setHealth(v.maxHealth());
      RaceCar race = v instanceof RaceCar r ? r : null;
      if (race != null && scenario.equals("worn")) race.setWear(0.74995F);
      if (race != null && scenario.equals("bald")) race.setWear(0.9999F);
      Method serverTick = findMethod(v.getClass(), "serverTick"), physics = findMethod(v.getClass(), "physics");
      Method on = findMethod(v.getClass(), "getBlockStateOn"), soft = findMethod(RideBike.class, "soft", BlockState.class);
      Method surface = findMethod(v.getClass(), "surface"), speed = findMethod(v.getClass(), "serverSpeed");
      Probe player = (Probe)v.getFirstPassenger();
      for (Method m : new Method[]{serverTick, physics, on, soft, surface, speed}) if (m != null) m.setAccessible(true);
      boolean fell = false;
      for (int tick = 0; tick < 200 && !fell; tick++) {
         Input in = rideInputAt(id, tick);
         double x0 = v.getX(), y0 = v.getY(), z0 = v.getZ();
         Vec3 vel0 = v.getDeltaMovement();
         float yaw0 = v.getYRot(), fuel0 = v.fuel(), health0 = v.health(), wear0 = race == null ? 0 : race.wear();
         boolean ground0 = v.onGround();
         int dmg0 = v.dmg(), flags0 = v.flags();
         player.notes.clear();
         v.setOldPosAndRot();
         v.tickCount = tick + 1;
         v.baseTick();
         boolean water0 = v.isInWater(), soft0 = (Boolean)soft.invoke(null, on.invoke(v));
         double surface0 = surface == null ? 0 : (Double)surface.invoke(v);
         serverTick.invoke(v);
         String notes = String.join("|", player.notes);
         fell = v.getPassengers().isEmpty();
         if (fell) in = new Input(0, 0, 0, 0);
         v.curFwd = (float)in.fwd;
         v.curSteer = (float)in.steer;
         v.inFlags = in.flags;
         if (v instanceof RideBike) v.setFlag(VehicleBase.F_AB, (in.flags & VehicleBase.IN_BOOST) != 0 && !v.engineOut());
         V2.filterControls(v);
         physics.invoke(v);
         Vec3 vel1 = v.getDeltaMovement();
         rows.add(new Object[]{scenario, id, tick, in.fwd, in.steer, in.flags, fell ? 1 : 0,
            Double.isNaN(surface0) ? -1000.0 : surface0, soft0 ? 1 : 0, water0 ? 1 : 0, notes,
            x0, y0, z0, vel0.x, vel0.y, vel0.z, yaw0, ground0 ? 1 : 0, fuel0, dmg0, health0, flags0, wear0,
            v.getX(), v.getY(), v.getZ(), vel1.x, vel1.y, vel1.z, v.getYRot(), v.onGround() ? 1 : 0,
            v.horizontalCollision ? 1 : 0, v.fuel(), v.health(), v.flags(), race == null ? 0.0F : race.wear(),
            speed == null ? 0.0 : ((Number)speed.invoke(v)).doubleValue()});
      }
      v.discard();
   }

   void writeRides(ServerLevel level, int groundY) throws Exception {
      List<Object[]> rows = new ArrayList<>();
      List<BlockPos> touched = new ArrayList<>();
      String[] wheels = {"motorcycle", "dirt_bike", "race_car"}, boats = {"jet_ski", "salvage_submarine"};
      buildScene(level, 0, groundY, touched);
      for (String id : wheels) for (String s : new String[]{"road", "fuel", "out", "engine"}) runRide(level, rows, groundY, s, id);
      for (String s : new String[]{"worn", "bald"}) runRide(level, rows, groundY, s, "race_car");
      for (String id : boats) runRide(level, rows, groundY, "beach", id);
      buildScene(level, 6, groundY, touched);
      for (String id : wheels) runRide(level, rows, groundY, "soft", id);
      buildScene(level, 5, groundY, touched);
      for (String id : wheels) runRide(level, rows, groundY, "wall", id);
      clearTouched(level, touched);
      buildWaterScene(level, groundY, touched);
      for (String id : boats) for (String s : new String[]{"sea", "sea_out", "sea_engine"}) runRide(level, rows, groundY, s, id);
      clearTouched(level, touched);
      runs("move_rides", "scenario vehicle tick fwd steer flags fell surface soft in_water0 warn x0 y0 z0 vx0 vy0 vz0 yaw0 grounded0 "
         + "fuel0 dmg0 health0 flags0 wear0 x1 y1 z1 vx1 vy1 vz1 yaw1 grounded1 hcol fuel1 health1 flags1 wear1 server_speed1",
         "fwd steer flags surface soft in_water0", "x1 y1 z1 vx1 vy1 vz1",
         "fell warn yaw1 grounded1 hcol fuel1 health1 flags1 wear1 server_speed1", "road fuel out engine worn bald beach soft wall sea sea_out sea_engine", rows);
   }

   void writeCrash(ServerLevel level) throws Exception {
      List<Object[]> rows = new ArrayList<>();
      String[] ids = {"pickup_truck", "forklift", "armored_truck", "apc", "car_sedan", "car_hatchback", "car_pickup",
         "car_van", "car_box_truck", "car_sports", "car_police", "go_kart", "electric_kart", "tank"};
      Field burnTicks = findField(VehicleBase.class, "burnTicks");
      for (String id : ids) {
         for (String amountText : CRASH_AMOUNTS) {
            float amount = Float.parseFloat(amountText);
            VehicleBase v = (VehicleBase)type(id).create(level);
            v.setHealth(v.maxHealth());
            float before = v.health();
            v.crashDamage(amount);
            int bt = burnTicks == null ? 0 : burnTicks.getInt(v);
            rows.add(new Object[]{id, amount, 0, before, v.health(), v.flags(), v.burning() ? 1 : 0,
               v.isRemoved() ? 1 : 0, bt});
            v.discard();
         }
      }
      for (String id : new String[]{"pickup_truck", "apc", "tank"}) {
         for (String amountText : CRASH_AMOUNTS) {
            float amount = Float.parseFloat(amountText);
            VehicleBase v = (VehicleBase)type(id).create(level);
            v.setHealth(v.maxHealth());
            v.setFlag(64, true);
            float before = v.health();
            v.crashDamage(amount);
            int bt = burnTicks == null ? 0 : burnTicks.getInt(v);
            rows.add(new Object[]{id, amount, 1, before, v.health(), v.flags(), v.burning() ? 1 : 0,
               v.isRemoved() ? 1 : 0, bt});
            v.discard();
         }
      }
      tableBits("oracle", "move_crash", "vehicle amount burning_before health_before health_after flags burning_after removed burn_ticks", rows);
   }

   /** Single moves of real vehicles among random blocks of every shape cars meet, on a stone floor. Boxes are in sixteenths, without the floor. */
   void writeSweep(ServerLevel level, int groundY) throws Exception {
      BlockState[] parts = {
         Blocks.STONE.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.STONE_SLAB.defaultBlockState(),
         Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP),
         Blocks.OAK_FENCE.defaultBlockState(), Blocks.COBBLESTONE_WALL.defaultBlockState(),
         Blocks.WHITE_CARPET.defaultBlockState(), Blocks.DIRT_PATH.defaultBlockState(),
         Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH),
         Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST),
         Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 4)
      };
      String[] ids = {"pickup_truck", "car_sedan", "go_kart", "tank"};
      Random r = new Random(0x5EEEEDL);
      List<Object[]> rows = new ArrayList<>();
      List<BlockPos> touched = new ArrayList<>();
      int reach = 7;
      for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) level.setChunkForced(cx, cz, true);
      for (int scene = 0; scene < 60; scene++) {
         clearTouched(level, touched);
         for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
               put(touched, level, x, groundY - 1, z, Blocks.STONE.defaultBlockState());
               boolean middle = Math.abs(x) <= 2 && Math.abs(z) <= 2;
               if (!middle && r.nextInt(4) == 0) put(touched, level, x, groundY, z, parts[r.nextInt(parts.length)]);
               if (!middle && r.nextInt(16) == 0) put(touched, level, x, groundY + 1 + r.nextInt(2), z, parts[r.nextInt(parts.length)]);
            }
         }
         StringBuilder boxes = new StringBuilder();
         AABB all = new AABB(-reach, groundY - 1, -reach, reach + 1, groundY + 6, reach + 1);
         for (VoxelShape shape : level.getBlockCollisions(null, all)) {
            for (AABB b : shape.toAabbs()) {
               if (b.maxY <= groundY) continue;
               if (boxes.length() > 0) boxes.append('|');
               double[] n = {b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ};
               for (int i = 0; i < 6; i++) boxes.append(i > 0 ? "," : "").append(Math.round(n[i] * 16));
            }
         }
         VehicleBase v = (VehicleBase)type(ids[scene % ids.length]).create(level);
         double x = 0.5, y = groundY, z = 0.5;
         boolean ground = true;
         for (int i = 0; i < 20; i++) {
            if (Math.abs(x) > 4 || Math.abs(z) > 4 || i % 5 == 0) {
               x = 0.5 + r.nextDouble() * 0.2;
               y = groundY + (r.nextInt(4) == 0 ? r.nextDouble() : 0);
               z = 0.5 + r.nextDouble() * 0.2;
               ground = y == groundY;
            }
            int way = r.nextInt(8);
            double vx = way == 0 ? 0 : (r.nextDouble() * 2 - 1) * 1.6;
            double vz = way == 1 ? 0 : (r.nextDouble() * 2 - 1) * 1.6;
            double vy = way == 2 ? 0 : way == 3 ? r.nextDouble() : -0.08 - r.nextInt(3) * 0.3;
            v.setPos(x, y, z);
            v.setOnGround(ground);
            Vec3 want = new Vec3(vx, vy, vz);
            v.setDeltaMovement(want);
            v.move(MoverType.SELF, want);
            rows.add(new Object[]{ids[scene % ids.length], i == 0 ? boxes.toString() : "", x, y, z, vx, vy, vz,
               ground ? 1 : 0, v.getX(), v.getY(), v.getZ(), v.horizontalCollision ? 1 : 0,
               v.verticalCollision ? 1 : 0, v.onGround() ? 1 : 0});
            x = v.getX();
            y = v.getY();
            z = v.getZ();
            ground = v.onGround();
         }
         v.discard();
      }
      clearTouched(level, touched);
      tableBits("oracle", "move_sweep", "vehicle boxes x y z vx vy vz ground x1 y1 z1 hcol vcol ground1", rows);
   }

   static final int AIR_TICKS = 120;
   static final String AIR_HEAD =
      "scenario vehicle tick fwd steer flags throttle driver ai_fwd ai_steer ai_pitch look_yaw look_pitch "
      + "x0 y0 z0 vx0 vy0 vz0 yaw0 pitch0 grounded0 in_water0 fuel0 dmg0 health0 tick0 flags0 speed0 "
      + "tail_spin0 flare_left0 hooked0 slung0 burn_acc0 burn_ticks0 surface_height0 "
      + "warn x1 y1 z1 vx1 vy1 vz1 yaw1 pitch1 grounded1 in_water1 hcol vcol fuel1 dmg1 health1 flags1 "
      + "speed1 tail_spin1 flare_left1 hooked1 slung1 burn_acc1 burn_ticks1 removed1 "
      + "vis_speed1 last_vis_signed1 pitch_vis1 roll_vis1 bob_vis1 pitch_vel1 roll_vel1 bob_vel1 "
      + "rotor_speed1 rotor_angle1 gear_prog1 door_prog1";

   static final class AirInput {
      final float fwd, steer, throttle, aiFwd, aiSteer, aiPitch, lookYaw, lookPitch;
      final int flags;
      AirInput(float fwd, float steer, int flags, float throttle, float aiFwd, float aiSteer,
         float aiPitch, float lookYaw, float lookPitch) {
         this.fwd = fwd;
         this.steer = steer;
         this.flags = flags;
         this.throttle = throttle;
         this.aiFwd = aiFwd;
         this.aiSteer = aiSteer;
         this.aiPitch = aiPitch;
         this.lookYaw = lookYaw;
         this.lookPitch = lookPitch;
      }
   }

   void buildAirScene(ServerLevel level, int groundY, List<BlockPos> touched) {
      clearTouched(level, touched);
      for (int cx = -4; cx <= 4; cx++) {
         for (int cz = -2; cz <= 19; cz++) {
            level.setChunkForced(cx, cz, true);
         }
      }
      for (int x = -48; x <= 48; x++) {
         for (int z = -16; z <= 300; z++) {
            put(touched, level, x, groundY - 1, z, Blocks.STONE.defaultBlockState());
         }
      }
   }

   Probe attachProbe(ServerLevel level, Entity v) throws Exception {
      Probe player = new Probe(level);
      Field vehicleField = findField(Entity.class, "vehicle");
      vehicleField.setAccessible(true);
      vehicleField.set(player, v);
      Method addPassenger = findMethod(Entity.class, "addPassenger", Entity.class);
      addPassenger.setAccessible(true);
      addPassenger.invoke(v, player);
      return player;
   }

   static final String HELI_FREE = "climb turn engine";

   static void airRuns(String name, String free, List<Object[]> rows) throws Exception {
      runs(name, AIR_HEAD, "fwd steer flags throttle driver ai_fwd ai_steer ai_pitch look_yaw look_pitch grounded0 "
         + "in_water0 surface_height0 hcol vcol", "x1 y1 z1 vx1 vy1 vz1 grounded1 in_water1 burn_ticks1",
         "yaw1 pitch1 fuel1 health1 dmg1 flags1 speed1 tail_spin1 flare_left1 hooked1 slung1 burn_acc1 removed1 warn "
         + "vis_speed1 last_vis_signed1 pitch_vis1 roll_vis1 bob_vis1 pitch_vel1 roll_vel1 bob_vel1 rotor_speed1 "
         + "rotor_angle1 gear_prog1 door_prog1", free, rows);
   }

   static boolean heliDriver(String scenario) {
      return !scenario.equals("climb") && !scenario.equals("turn") && !scenario.equals("fall");
   }

   static AirInput heliInputAt(String scenario, int tick) {
      float fwd = 0.0f, steer = 0.0f, throttle = 0.5f;
      float aiFwd = 0.0f, aiSteer = 0.0f, aiPitch = 0.0f;
      float lookYaw = 0.0f, lookPitch = 0.0f;
      int flags = 0;
      switch (scenario) {
         case "flat" -> {
            if (tick < 25) { fwd = 1.0f; }
            else if (tick < 50) { fwd = 1.0f; steer = 1.0f; }
            else if (tick < 75) { fwd = 1.0f; steer = -1.0f; }
            else if (tick < 95) { fwd = 0.0f; }
            else if (tick < 110) { fwd = -1.0f; }
            else { fwd = 0.5f; steer = 0.5f; }
         }
         case "climb" -> {
            aiFwd = 0.45f;
            aiSteer = 0.0f;
            aiPitch = tick < 50 ? 1.0f : (tick < 90 ? 0.2f : -0.8f);
            fwd = aiFwd;
            steer = aiSteer;
         }
         case "turn" -> {
            aiFwd = 0.45f;
            aiSteer = tick < 30 ? 1.0f : (tick < 60 ? -1.0f : (tick < 90 ? 0.5f : 0.0f));
            aiPitch = 0.2f;
            fwd = aiFwd;
            steer = aiSteer;
         }
         case "autorot", "out" -> {
            fwd = tick < 90 ? 1.0f : 0.5f;
            steer = tick < 60 ? 0.5f : -0.5f;
         }
         case "engine" -> { fwd = 1.0f; steer = 0.5f; }
         case "fuel" -> { fwd = 1.0f; steer = 0.4f; }
         case "wall" -> { fwd = 1.0f; }
         default -> { }
      }
      return new AirInput(fwd, steer, flags, throttle, aiFwd, aiSteer, aiPitch, lookYaw, lookPitch);
   }

   void runAirHeli(ServerLevel level, List<Object[]> rows, int groundY, String scenario, String id)
      throws Exception {
      VehicleBase v = (VehicleBase)type(id).create(level);
      double startX = 0.5, startZ = 0.5, startY = groundY;
      double vx = 0.0, vy = 0.0, vz = 0.0;
      float initYaw = 0.0f, initPitch = 0.0f, initSpeed = 0.0f;
      boolean driver = heliDriver(scenario);
      float fuel = v.fuelCap();
      int dmg = 0;
      switch (scenario) {
         case "climb" -> { startY = groundY + 20.0; }
         case "turn" -> { startY = groundY + 25.0; }
         case "autorot" -> { startY = groundY + 25.0; dmg = 2; }
         case "out" -> { startY = groundY + 25.0; fuel = 0.02f; }
         case "engine" -> { startY = groundY + 20.0; dmg = 1; }
         case "fuel" -> { fuel = v.fuelCap() * 0.15f + 0.005f; }
         case "fall" -> { startY = groundY + 15.0; }
         case "wall" -> {
            startY = groundY + 1.0;
            startZ = 22.0;
            vz = 0.7;
            initYaw = 0.0f;
         }
         case "vcrash" -> { startY = groundY + 0.1; vy = -0.5; }
         default -> { }
      }
      v.setPos(startX, startY, startZ);
      v.setYRot(initYaw);
      v.setXRot(initPitch);
      v.xRotO = initPitch;
      v.yRotO = initYaw;
      v.setDeltaMovement(new Vec3(vx, vy, vz));
      v.xo = startX;
      v.yo = startY;
      v.zo = startZ;
      v.tickCount = 0;
      v.setFuel(fuel);
      v.setDmg(dmg);
      v.setHealth(v.maxHealth());
      level.addFreshEntity(v);
      Probe player = driver ? attachProbe(level, v) : null;
      Method serverTick = findMethod(v.getClass(), "serverTick");
      Method physics = findMethod(v.getClass(), "physics");
      Method clientVisuals = findMethod(v.getClass(), "clientVisuals");
      serverTick.setAccessible(true);
      physics.setAccessible(true);
      clientVisuals.setAccessible(true);
      Field tailSpinField = findField(Helicopter.class, "tailSpin");
      Field flareField = findField(Helicopter.class, "flareLeft");
      Field burnTicksField = findField(VehicleBase.class, "burnTicks");
      Field lastVisField = findField(VehicleBase.class, "lastVisSpeedSigned");
      tailSpinField.setAccessible(true);
      flareField.setAccessible(true);
      burnTicksField.setAccessible(true);
      lastVisField.setAccessible(true);
      for (int tick = 0; tick < AIR_TICKS; tick++) {
         AirInput in = heliInputAt(scenario, tick);
         double x0 = v.getX(), y0 = v.getY(), z0 = v.getZ();
         Vec3 vel0 = v.getDeltaMovement();
         float yaw0 = v.getYRot(), pitch0 = v.getXRot();
         float fuel0 = v.fuel();
         int dmg0 = v.dmg();
         float health0 = v.health();
         int tick0 = v.tickCount;
         int flags0 = v.flags();
         float tail0 = tailSpinField.getFloat(v);
         int flare0 = flareField.getInt(v);
         int hooked0 = v instanceof HeavyLift hl && hl.hookedId() >= 0 ? 1 : 0;
         int slung0 = v.slungBy != 0 ? 1 : 0;
         float burnAcc0 = v.burnAcc;
         int burnTicks0 = burnTicksField.getInt(v);
         int surface0 = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x0), Mth.floor(z0));
         if (player != null) player.notes.clear();
         v.setOldPosAndRot();
         v.tickCount = tick0 + 1;
         v.baseTick();
         boolean ground0 = v.onGround();
         boolean water0 = v.isInWater();
         v.curFwd = in.fwd;
         v.curSteer = in.steer;
         v.inFlags = in.flags;
         v.inThrottle = in.throttle;
         v.aiFwd = in.aiFwd;
         v.aiSteer = in.aiSteer;
         v.aiPitch = in.aiPitch;
         if (player != null) {
            player.setYRot(in.lookYaw);
            player.setXRot(in.lookPitch);
         }
         serverTick.invoke(v);
         String warn = player == null ? "" : String.join("|", player.notes);
         V2.filterControls(v);
         physics.invoke(v);
         double x1 = v.getX(), y1 = v.getY(), z1 = v.getZ();
         Vec3 vel1 = v.getDeltaMovement();
         float yaw1 = v.getYRot(), pitch1 = v.getXRot();
         boolean ground1 = v.onGround(), water1 = v.isInWater();
         boolean hcol = v.horizontalCollision, vcol = v.verticalCollision;
         float fuel1 = v.fuel();
         int dmg1 = v.dmg();
         float health1 = v.health();
         int flags1 = v.flags();
         float tail1 = tailSpinField.getFloat(v);
         int flare1 = flareField.getInt(v);
         int hooked1 = v instanceof HeavyLift hl && hl.hookedId() >= 0 ? 1 : 0;
         int slung1 = v.slungBy != 0 ? 1 : 0;
         float burnAcc1 = v.burnAcc;
         int burnTicks1 = burnTicksField.getInt(v);
         int removed1 = v.isRemoved() ? 1 : 0;
         clientVisuals.invoke(v);
         double lastVis1 = lastVisField.getDouble(v);
         rows.add(new Object[]{
            scenario, id, tick, in.fwd, in.steer, in.flags, in.throttle, driver ? 1 : 0,
            in.aiFwd, in.aiSteer, in.aiPitch, in.lookYaw, in.lookPitch,
            x0, y0, z0, vel0.x, vel0.y, vel0.z, yaw0, pitch0, ground0 ? 1 : 0, water0 ? 1 : 0,
            fuel0, dmg0, health0, tick0, flags0, initSpeed, tail0, flare0, hooked0, slung0,
            burnAcc0, burnTicks0, surface0,
            warn, x1, y1, z1, vel1.x, vel1.y, vel1.z, yaw1, pitch1, ground1 ? 1 : 0, water1 ? 1 : 0,
            hcol ? 1 : 0, vcol ? 1 : 0, fuel1, dmg1, health1, flags1, initSpeed, tail1, flare1,
            hooked1, slung1, burnAcc1, burnTicks1, removed1,
            v.visSpeed, lastVis1, v.pitchVis, v.rollVis, v.bobVis, v.pitchVel, v.rollVel, v.bobVel,
            v.rotorSpeed, v.rotorAngle, v.gearProg, v.doorProg
         });
      }
      v.discard();
   }

   void writeHeliRuns(ServerLevel level, int groundY) throws Exception {
      List<Object[]> rows = new ArrayList<>();
      List<BlockPos> touched = new ArrayList<>();
      String[] ids = {"helicopter", "attack_helicopter", "transport_helicopter", "heavy_lift_helicopter"};
      String[] few = {"helicopter", "heavy_lift_helicopter"};
      String[] flatScenes = {"flat", "climb", "turn", "autorot", "out", "engine", "fuel", "fall", "vcrash"};
      buildAirScene(level, groundY, touched);
      for (String scenario : flatScenes) {
         boolean air = Set.of(HELI_FREE.split(" ")).contains(scenario);
         for (String id : air ? ids : few) runAirHeli(level, rows, groundY, scenario, id);
      }
      clearTouched(level, touched);
      buildScene(level, 5, groundY, touched);
      for (String id : few) runAirHeli(level, rows, groundY, "wall", id);
      clearTouched(level, touched);
      airRuns("move_heli", HELI_FREE, rows);
   }

   static boolean fighterDriver(String scenario) {
      return true;
   }

   static AirInput fighterInputAt(String scenario, int tick) {
      float fwd = 0.0f, steer = 0.0f, throttle = 0.5f;
      float aiFwd = 0.0f, aiSteer = 0.0f, aiPitch = 0.0f;
      float lookYaw = 0.0f, lookPitch = 0.0f;
      int flags = 0;
      switch (scenario) {
         case "runway" -> {
            throttle = tick < 20 ? 0.3f : (tick < 40 ? 0.6f : 1.0f);
            steer = tick >= 8 && tick < 18 ? 1.0f : 0.0f;
            lookPitch = tick >= 80 ? -8.0f : 0.0f;
         }
         case "taxi" -> {
            throttle = 0.3f;
            steer = tick < 25 ? 1.0f : 0.0f;
            lookYaw = tick >= 30 ? 20.0f : 0.0f;
         }
         case "climb" -> {
            throttle = 1.0f;
            lookPitch = tick < 40 ? -15.0f : (tick < 80 ? 5.0f : -10.0f);
            lookYaw = tick < 40 ? 0.0f : (tick < 80 ? 20.0f : -20.0f);
         }
         case "ab" -> {
            throttle = 1.0f;
            flags = 64;
            lookPitch = -10.0f;
         }
         case "turn" -> {
            throttle = 0.7f;
            lookYaw = tick < 30 ? 60.0f : (tick < 60 ? -60.0f : (tick < 90 ? 60.0f : 0.0f));
         }
         case "stall" -> { throttle = 0.0f; }
         case "fuel" -> { throttle = 1.0f; }
         case "out" -> { throttle = 1.0f; lookPitch = -5.0f; }
         case "engine", "dead" -> { throttle = 1.0f; }
         case "wall" -> { throttle = 1.0f; }
         case "vcrash" -> { throttle = 0.0f; lookPitch = tick == 0 ? 35.0f : 0.0f; }
         case "soft" -> { throttle = 0.0f; lookPitch = 20.0f; }
         default -> { }
      }
      return new AirInput(fwd, steer, flags, throttle, aiFwd, aiSteer, aiPitch, lookYaw, lookPitch);
   }

   static AirInput planeInputAt(String scenario, int tick) {
      float fwd = 0.0f, steer = 0.0f, throttle = 0.5f;
      float aiFwd = 0.0f, aiSteer = 0.0f, aiPitch = 0.0f;
      float lookYaw = 0.0f, lookPitch = 0.0f;
      int flags = 0;
      switch (scenario) {
         case "runway" -> {
            throttle = tick < 20 ? 0.3f : (tick < 40 ? 0.6f : 1.0f);
            steer = tick >= 8 && tick < 18 ? 1.0f : 0.0f;
            lookPitch = tick >= 80 ? -8.0f : 0.0f;
         }
         case "taxi" -> {
            throttle = 0.3f;
            steer = tick < 25 ? 1.0f : 0.0f;
            lookYaw = tick >= 30 ? 20.0f : 0.0f;
         }
         case "brake" -> { throttle = 0.2f; flags = 128; }
         case "climb" -> {
            throttle = 1.0f;
            lookPitch = tick < 40 ? -15.0f : (tick < 80 ? 5.0f : -10.0f);
            lookYaw = tick < 40 ? 0.0f : (tick < 80 ? 20.0f : -20.0f);
         }
         case "turn" -> {
            throttle = 0.7f;
            lookYaw = tick < 30 ? 60.0f : (tick < 60 ? -60.0f : (tick < 90 ? 60.0f : 0.0f));
         }
         case "stall" -> { throttle = 0.0f; }
         case "fuel" -> { throttle = 1.0f; }
         case "engine", "dead" -> { throttle = 1.0f; }
         case "wall" -> { throttle = 1.0f; }
         case "vcrash" -> { throttle = 0.0f; lookPitch = tick == 0 ? 35.0f : 0.0f; }
         case "soft" -> { throttle = 0.0f; lookPitch = 20.0f; }
         default -> { }
      }
      return new AirInput(fwd, steer, flags, throttle, aiFwd, aiSteer, aiPitch, lookYaw, lookPitch);
   }

   void runAirFighter(ServerLevel level, List<Object[]> rows, int groundY, String scenario, String id,
      boolean plane) throws Exception {
      VehicleBase v = (VehicleBase)type(id).create(level);
      Fighter f = (Fighter)v;
      double startX = 0.5, startZ = 0.5, startY = groundY;
      float initYaw = 0.0f, initPitch = 0.0f;
      double initSpeed = 0.0;
      float fuel = v.fuelCap();
      int dmg = 0;
      boolean initAbFlag = false;
      if (plane) {
         switch (scenario) {
            case "runway", "taxi", "fuel" -> { }
            case "brake" -> { initSpeed = 0.4; }
            case "climb" -> { startY = groundY + 30.0; startZ = 10.0; initSpeed = 0.8; }
            case "turn" -> { startY = groundY + 25.0; startZ = 10.0; initSpeed = 0.9; }
            case "stall" -> { startY = groundY + 60.0; startZ = 10.0; initSpeed = 0.5; }
            case "engine" -> { startY = groundY + 30.0; startZ = 10.0; initSpeed = 0.8; dmg = 1; }
            case "dead" -> { startY = groundY + 30.0; startZ = 10.0; initSpeed = 0.8; dmg = 2; }
            case "wall" -> { startY = groundY + 1.0; startZ = 22.0; initSpeed = 1.1; }
            case "vcrash" -> { startY = groundY + 1.0; initPitch = 35.0f; initSpeed = 1.0; }
            case "soft" -> { startY = groundY + 1.0; initPitch = 20.0f; initSpeed = 1.8; }
            default -> { }
         }
      } else {
         switch (scenario) {
            case "runway", "taxi", "fuel" -> { }
            case "climb" -> { startY = groundY + 30.0; startZ = 10.0; initSpeed = 0.8; }
            case "ab" -> {
               startY = groundY + 35.0;
               startZ = -5.0;
               initSpeed = 1.2;
               initAbFlag = true;
            }
            case "turn" -> { startY = groundY + 25.0; startZ = 10.0; initSpeed = 0.9; }
            case "stall" -> { startY = groundY + 60.0; startZ = 10.0; initSpeed = 0.6; }
            case "out" -> { startY = groundY + 30.0; startZ = 10.0; initSpeed = 0.8; fuel = 0.02f; }
            case "engine" -> { startY = groundY + 30.0; startZ = 10.0; initSpeed = 0.8; dmg = 1; }
            case "dead" -> { startY = groundY + 30.0; startZ = 10.0; initSpeed = 1.0; dmg = 2; }
            case "wall" -> { startY = groundY + 1.0; startZ = 22.0; initSpeed = 1.1; }
            case "vcrash" -> { startY = groundY + 1.0; initPitch = 35.0f; initSpeed = 1.0; }
            case "soft" -> { startY = groundY + 1.0; initPitch = 20.0f; initSpeed = 1.8; }
            default -> { }
         }
      }
      v.setPos(startX, startY, startZ);
      v.setYRot(initYaw);
      v.setXRot(initPitch);
      v.xRotO = initPitch;
      v.yRotO = initYaw;
      v.setDeltaMovement(Vec3.ZERO);
      v.xo = startX;
      v.yo = startY;
      v.zo = startZ;
      v.tickCount = 0;
      v.setFuel(fuel);
      v.setDmg(dmg);
      v.setHealth(v.maxHealth());
      f.speed = initSpeed;
      if (initAbFlag) v.setFlag(16, true);
      level.addFreshEntity(v);
      Probe player = attachProbe(level, v);
      Method serverTick = findMethod(v.getClass(), "serverTick");
      Method physics = findMethod(v.getClass(), "physics");
      Method clientVisuals = findMethod(v.getClass(), "clientVisuals");
      serverTick.setAccessible(true);
      physics.setAccessible(true);
      clientVisuals.setAccessible(true);
      Field burnTicksField = findField(VehicleBase.class, "burnTicks");
      Field lastVisField = findField(VehicleBase.class, "lastVisSpeedSigned");
      burnTicksField.setAccessible(true);
      lastVisField.setAccessible(true);
      for (int tick = 0; tick < AIR_TICKS; tick++) {
         AirInput in = plane ? planeInputAt(scenario, tick) : fighterInputAt(scenario, tick);
         double x0 = v.getX(), y0 = v.getY(), z0 = v.getZ();
         Vec3 vel0 = v.getDeltaMovement();
         float yaw0 = v.getYRot(), pitch0 = v.getXRot();
         float fuel0 = v.fuel();
         int dmg0 = v.dmg();
         float health0 = v.health();
         int tick0 = v.tickCount;
         int flags0 = v.flags();
         double speed0 = f.speed;
         float burnAcc0 = v.burnAcc;
         int burnTicks0 = burnTicksField.getInt(v);
         int surface0 = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x0), Mth.floor(z0));
         player.notes.clear();
         v.setOldPosAndRot();
         v.tickCount = tick0 + 1;
         v.baseTick();
         boolean ground0 = v.onGround();
         boolean water0 = v.isInWater();
         v.curFwd = in.fwd;
         v.curSteer = in.steer;
         v.inFlags = in.flags;
         v.inThrottle = in.throttle;
         v.aiFwd = in.aiFwd;
         v.aiSteer = in.aiSteer;
         v.aiPitch = in.aiPitch;
         player.setYRot(in.lookYaw);
         player.setXRot(in.lookPitch);
         serverTick.invoke(v);
         String warn = String.join("|", player.notes);
         V2.filterControls(v);
         physics.invoke(v);
         double x1 = v.getX(), y1 = v.getY(), z1 = v.getZ();
         Vec3 vel1 = v.getDeltaMovement();
         float yaw1 = v.getYRot(), pitch1 = v.getXRot();
         boolean ground1 = v.onGround(), water1 = v.isInWater();
         boolean hcol = v.horizontalCollision, vcol = v.verticalCollision;
         float fuel1 = v.fuel();
         int dmg1 = v.dmg();
         float health1 = v.health();
         int flags1 = v.flags();
         double speed1 = f.speed;
         float burnAcc1 = v.burnAcc;
         int burnTicks1 = burnTicksField.getInt(v);
         int removed1 = v.isRemoved() ? 1 : 0;
         clientVisuals.invoke(v);
         double lastVis1 = lastVisField.getDouble(v);
         rows.add(new Object[]{
            scenario, id, tick, in.fwd, in.steer, in.flags, in.throttle, 1,
            in.aiFwd, in.aiSteer, in.aiPitch, in.lookYaw, in.lookPitch,
            x0, y0, z0, vel0.x, vel0.y, vel0.z, yaw0, pitch0, ground0 ? 1 : 0, water0 ? 1 : 0,
            fuel0, dmg0, health0, tick0, flags0, speed0, 0.0f, 0, 0, 0, burnAcc0, burnTicks0, surface0,
            warn, x1, y1, z1, vel1.x, vel1.y, vel1.z, yaw1, pitch1, ground1 ? 1 : 0, water1 ? 1 : 0,
            hcol ? 1 : 0, vcol ? 1 : 0, fuel1, dmg1, health1, flags1, speed1, 0.0f, 0,
            0, 0, burnAcc1, burnTicks1, removed1,
            v.visSpeed, lastVis1, v.pitchVis, v.rollVis, v.bobVis, v.pitchVel, v.rollVel, v.bobVel,
            v.rotorSpeed, v.rotorAngle, v.gearProg, v.doorProg
         });
      }
      v.discard();
   }

   void writeFighterRuns(ServerLevel level, int groundY) throws Exception {
      List<Object[]> rows = new ArrayList<>();
      List<BlockPos> touched = new ArrayList<>();
      String[] ids = {"fighter_jet", "stealth_jet"};
      String[] map = {"runway", "taxi", "climb", "ab", "turn", "stall", "fuel", "out", "engine", "dead", "vcrash", "soft"};
      buildAirScene(level, groundY, touched);
      for (int i = 0; i < map.length; i++) {
         for (String id : ids) runAirFighter(level, rows, groundY, map[i], id, false);
      }
      clearTouched(level, touched);
      buildScene(level, 5, groundY, touched);
      for (String id : ids) runAirFighter(level, rows, groundY, "wall", id, false);
      clearTouched(level, touched);
      airRuns("move_jet", "climb ab turn stall engine dead out", rows);
   }

   static final String PLANE_FREE = "climb turn stall engine dead";

   void writePlaneRuns(ServerLevel level, int groundY) throws Exception {
      List<Object[]> rows = new ArrayList<>();
      List<BlockPos> touched = new ArrayList<>();
      String[] ids = {"civil_plane", "private_jet", "passenger_airliner"};
      String[] few = {"civil_plane", "passenger_airliner"};
      String[] map = {"runway", "taxi", "brake", "climb", "turn", "stall", "fuel", "engine", "dead", "vcrash", "soft"};
      buildAirScene(level, groundY, touched);
      for (String scenario : map) {
         boolean all = scenario.equals("runway") || Set.of(PLANE_FREE.split(" ")).contains(scenario);
         for (String id : all ? ids : few) runAirFighter(level, rows, groundY, scenario, id, true);
      }
      clearTouched(level, touched);
      buildScene(level, 5, groundY, touched);
      for (String id : few) runAirFighter(level, rows, groundY, "wall", id, true);
      clearTouched(level, touched);
      airRuns("move_plane", PLANE_FREE, rows);
   }

   static final String SHIP_HEAD =
      "scenario vehicle tick fwd steer flags throttle driver hcol_in target_y0 "
      + "x0 y0 z0 vx0 vy0 vz0 yaw0 pitch0 grounded0 in_water0 fuel0 dmg0 health0 tick0 flags0 "
      + "wanted_vx wanted_vy wanted_vz wanted_yaw turn_vis1 "
      + "x1 y1 z1 vx1 vy1 vz1 yaw1 pitch1 grounded1 in_water1 hcol vcol fuel1 dmg1 health1 flags1 removed1 "
      + "vis_speed1 tilt_pitch1 tilt_roll1 prop_angle1 wave_time1";

   void buildWaterScene(ServerLevel level, int groundY, List<BlockPos> touched) {
      clearTouched(level, touched);
      for (int cx = -4; cx <= 4; cx++) {
         for (int cz = -2; cz <= 19; cz++) {
            level.setChunkForced(cx, cz, true);
         }
      }
      BlockState stone = Blocks.STONE.defaultBlockState();
      BlockState water = Blocks.WATER.defaultBlockState();
      for (int x = -32; x <= 32; x++) {
         for (int z = -16; z <= 152; z++) {
            put(touched, level, x, groundY - 10, z, stone);
            for (int y = groundY - 9; y <= groundY - 1; y++) {
               put(touched, level, x, y, z, water);
            }
         }
      }
   }

   static AirInput shipInputAt(String scenario, int tick) {
      float fwd = 0.0f, steer = 0.0f;
      switch (scenario) {
         case "wet_forward", "dry_forward" -> {
            if (tick < 30) { fwd = 1.0f; }
            else if (tick < 55) { fwd = 1.0f; steer = 1.0f; }
            else if (tick < 80) { fwd = 1.0f; steer = -1.0f; }
            else if (tick < 100) { fwd = 0.0f; }
            else { fwd = -1.0f; steer = 0.5f; }
         }
         case "wet_turn" -> {
            fwd = 1.0f;
            steer = tick < 40 ? 0.5f : (tick < 80 ? -0.5f : 0.5f);
         }
         case "low_hp" -> { fwd = 1.0f; }
         default -> { }
      }
      return new AirInput(fwd, steer, 0, 0.5f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
   }

   void runAirShip(ServerLevel level, List<Object[]> rows, int groundY, String scenario, String id,
      boolean dry) throws Throwable {
      ShipBase v = (ShipBase)type(id).create(level);
      double startX = 0.5, startY = groundY, startZ = 8.0;
      v.setPos(startX, startY, startZ);
      v.setYRot(0.0f);
      v.setXRot(0.0f);
      v.xRotO = 0.0f;
      v.yRotO = 0.0f;
      v.setDeltaMovement(Vec3.ZERO);
      v.xo = startX;
      v.yo = startY;
      v.zo = startZ;
      v.tickCount = 0;
      v.setHealth(v.maxHealth());
      if (scenario.equals("low_hp")) v.setHealth(v.maxHealth() * 0.2f);
      level.addFreshEntity(v);
      Probe player = attachProbe(level, v);
      MethodHandles.Lookup shipLookup = MethodHandles.privateLookupIn(ShipBase.class, MethodHandles.lookup());
      MethodHandle drive = shipLookup.findSpecial(ShipBase.class, "drive",
         MethodType.methodType(void.class, float.class, float.class), ShipBase.class);
      Method targetY = findMethod(v.getClass(), "targetY");
      targetY.setAccessible(true);
      MethodHandle clientTick = shipLookup.findSpecial(ShipBase.class, "clientTick",
         MethodType.methodType(void.class), ShipBase.class);
      Field soundStarted = findField(ShipBase.class, "soundStarted");
      soundStarted.setAccessible(true);
      for (int tick = 0; tick < AIR_TICKS; tick++) {
         AirInput in = shipInputAt(scenario, tick);
         double x0 = v.getX(), y0 = v.getY(), z0 = v.getZ();
         Vec3 vel0 = v.getDeltaMovement();
         float yaw0 = v.getYRot(), pitch0 = v.getXRot();
         float fuel0 = 0.0f;
         int dmg0 = 0;
         float health0 = v.health();
         int tick0 = v.tickCount;
         int flags0 = 0;
         player.notes.clear();
         v.setOldPosAndRot();
         v.tickCount = tick0 + 1;
         v.baseTick();
         boolean ground0 = v.onGround();
         boolean water0 = v.isInWater();
         boolean hcolIn = v.horizontalCollision;
         double target = (Double)targetY.invoke(v);
         drive.invoke(v, in.fwd, in.steer);
         Vec3 wanted = v.getDeltaMovement();
         float wantedYaw = v.getYRot();
         float turnVis1 = v.turnVis;
         v.move(MoverType.SELF, v.getDeltaMovement());
         double x1 = v.getX(), y1 = v.getY(), z1 = v.getZ();
         Vec3 vel1 = v.getDeltaMovement();
         float yaw1 = v.getYRot(), pitch1 = v.getXRot();
         boolean ground1 = v.onGround(), water1 = v.isInWater();
         boolean hcol = v.horizontalCollision, vcol = v.verticalCollision;
         float health1 = v.health();
         int removed1 = v.isRemoved() ? 1 : 0;
         soundStarted.setBoolean(v, true);
         clientTick.invoke(v);
         rows.add(new Object[]{
            scenario, id, tick, in.fwd, in.steer, in.flags, in.throttle,
            v.getControllingPassenger() != null ? 1 : 0, hcolIn ? 1 : 0, target,
            x0, y0, z0, vel0.x, vel0.y, vel0.z, yaw0, pitch0, ground0 ? 1 : 0, water0 ? 1 : 0,
            fuel0, dmg0, health0, tick0, flags0,
            wanted.x, wanted.y, wanted.z, wantedYaw, turnVis1,
            x1, y1, z1, vel1.x, vel1.y, vel1.z, yaw1, pitch1, ground1 ? 1 : 0, water1 ? 1 : 0,
            hcol ? 1 : 0, vcol ? 1 : 0, 0.0f, 0, health1, 0, removed1,
            v.visSpeed, v.tiltPitch, v.tiltRoll, v.propAngle, v.waveTime
         });
      }
      v.discard();
   }

   void writeShipRuns(ServerLevel level, int groundY) throws Throwable {
      List<Object[]> rows = new ArrayList<>();
      List<BlockPos> touched = new ArrayList<>();
      String[] ids = {"patrol_boat", "cargo_freighter", "container_ship", "warship", "gunboat"};
      String[] dryIds = {"patrol_boat", "container_ship"};
      String[] dryScenes = {"dry_forward", "dry_idle"};
      buildAirScene(level, groundY, touched);
      for (String scenario : dryScenes) {
         for (String id : dryIds) runAirShip(level, rows, groundY, scenario, id, true);
      }
      clearTouched(level, touched);
      String[] wetScenes = {"wet_forward", "wet_idle", "wet_turn", "low_hp"};
      buildWaterScene(level, groundY, touched);
      for (String scenario : wetScenes) {
         for (String id : ids) runAirShip(level, rows, groundY, scenario, id, false);
      }
      runs("move_ship", SHIP_HEAD, "fwd steer flags throttle driver hcol_in target_y0 grounded0 in_water0",
         "x1 y1 z1 vx1 vy1 vz1 grounded1 in_water1", "wanted_vx wanted_vy wanted_vz wanted_yaw turn_vis1 yaw1 health1 "
         + "removed1 vis_speed1 tilt_pitch1 tilt_roll1 prop_angle1 wave_time1", "wet_forward wet_idle low_hp", rows);
   }


   static Track oracleTrainTrack() {
      int n = 300;
      float[] x = new float[n];
      float[] y = new float[n];
      float[] z = new float[n];
      for (int i = 0; i < n; i++) {
         x[i] = (float)(10.0 * Math.sin(i * 0.04) + 0.02 * i);
         y[i] = (float)(i * 0.02 + 0.5 * Math.sin(i * 0.07));
         z[i] = (float)i;
      }
      return new Track(x, y, z, new byte[n]);
   }

   static final class TrainConsist {
      final String[] cars;
      TrainConsist(String[] cars) { this.cars = cars; }
   }

   static TrainConsist trainConsist(int code) {
      String[] s = switch (code) {
         case 1 -> new String[]{"LOCO"};
         case 2 -> new String[]{"COACH", "VAN"};
         default -> TrainManager.CONSIST;
      };
      String[] copy = new String[s.length];
      for (int i = 0; i < s.length; i++) {
         copy[i] = s[i];
      }
      return new TrainConsist(copy);
   }

   void writeTrainRuns(ServerLevel level) throws Exception {
      Track track = oracleTrainTrack();
      int n = track.n;
      List<Object[]> trackRows = new ArrayList<>();
      for (int i = 0; i < n; i++) {
         trackRows.add(new Object[]{i, track.x[i], track.y[i], track.z[i]});
      }
      tableBits("oracle", "move_train_track", "i x y z", trackRows);

      List<Object[]> atRows = new ArrayList<>();
      double[] ss = {-5.0, 0.0, 0.25, 1.0, 2.75, 10.1, 50.333, 100.0, 250.5, n - 2.0, n - 1.5,
         n - 1.001, n - 1.0, n + 5.0};
      for (double s : ss) {
         double[] o = new double[5];
         track.at(s, o);
         atRows.add(new Object[]{s, o[0], o[1], o[2], o[3], o[4]});
      }
      tableBits("oracle", "move_train_at", "s x y z yaw pitch", atRows);

      List<Object[]> radiusRows = new ArrayList<>();
      int[] ris = {-5, 0, 1, 2, 3, 10, 50, 100, 150, 299, 350};
      for (int i : ris) radiusRows.add(new Object[]{i, track.radiusAt(i)});
      tableBits("oracle", "move_train_radius", "i radius", radiusRows);

      List<Object[]> limitRows = new ArrayList<>();
      float[] vmaxes = {24.0f, 18.0f, 26.0f};
      for (float vmax : vmaxes) {
         Track fresh = oracleTrainTrack();
         float[] lim = fresh.limits(vmax);
         for (int i = 0; i < n; i++) limitRows.add(new Object[]{vmax, i, lim[i]});
      }
      tableBits("oracle", "move_train_limits", "vmax i value", limitRows);

      List<Object[]> poseRows = new ArrayList<>();
      double[] scs = {0.0, 1.5, 10.3, 100.0, 250.25, 298.5, 500.0};
      for (int code : new int[]{0, 1, 2}) {
         TrainConsist tc = trainConsist(code);
         for (double sc : scs) {
            TrainPose.Car[] cars = TrainPose.compute(track, sc, tc.cars);
            for (int k = 0; k < cars.length; k++) {
               TrainPose.Car c = cars[k];
               poseRows.add(new Object[]{code, sc, cars.length, k,
                  c.x, c.y, c.z, c.yaw, c.pitch, c.sCentre,
                  c.bF[0], c.bF[1], c.bF[2], c.bF[3], c.bF[4],
                  c.bB[0], c.bB[1], c.bB[2], c.bB[3], c.bB[4]});
            }
         }
      }
      tableBits("oracle", "move_train_pose",
         "consist sc car_count car_index x y z yaw pitch scentre bfx bfy bfz bfyaw bfpitch bbx bby bbz bbyaw bbpitch",
         poseRows);

      Method sim = findMethod(TrainManager.class, "sim", ServerLevel.class, RailNet.class,
         RailNet.Line.class, RailNet.TrainRec.class, boolean.class, long.class);
      sim.setAccessible(true);
      String[] scenarios = {"run", "brake", "held", "disabled", "reverse"};
      List<Object[]> simRows = new ArrayList<>();
      for (String scenario : scenarios) {
         RailNet net = new RailNet();
         RailNet.Line line = new RailNet.Line();
         line.id = 1; line.stA = 1; line.stB = 2; line.track = track; line.built = true; line.vmax = 26.0;
         net.lines.put(1, line);
         RailNet.Station sa = new RailNet.Station(); sa.id = 1; sa.s = 0.0; sa.line = 1;
         RailNet.Station sb = new RailNet.Station(); sb.id = 2; sb.s = 280.0; sb.line = 1; sb.endB = true;
         net.stations.put(1, sa); net.stations.put(2, sb);
         RailNet.TrainRec r = new RailNet.TrainRec();
         r.id = 3; r.line = 1; r.cars = TrainManager.CONSIST.clone();
         r.dir = scenario.equals("reverse") ? -1 : 1;
         r.state = 1;
         r.sc = 10.0; r.v = 0.0; r.timer = 1.0e7; r.brake = false; r.ambushed = false; r.locoHealth = 160.0;
         switch (scenario) {
            case "brake" -> { r.sc = 50.0; r.v = 10.0; r.brake = true; }
            case "held" -> { r.state = 2; r.sc = 100.0; r.v = 5.0; r.timer = 1.0; }
            case "disabled" -> { r.state = 3; r.sc = 100.0; r.v = 5.0; r.timer = 1.0; }
            case "reverse" -> { r.sc = 280.0; r.v = 3.0; }
            default -> { }
         }
         for (int tick = 0; tick < 120; tick++) {
            long gt = 1000L + tick;
            double saS = 0.0, sbS = 280.0, lineVmax = 26.0;
            int id0 = r.id, dir0 = r.dir, state0 = r.state;
            double sc0 = r.sc, v0 = r.v, timer0 = r.timer, lh0 = r.locoHealth;
            boolean brake0 = r.brake, amb0 = r.ambushed;
            int dep0 = r.departures;
            sim.invoke(null, level, net, line, r, false, gt);
            simRows.add(new Object[]{
               scenario, tick, id0, dir0, state0, gt, 0, 0, 0, 0, saS, sbS, lineVmax,
               sc0, v0, timer0, brake0 ? 1 : 0, amb0 ? 1 : 0, lh0,
               r.sc, r.v, r.timer, r.state, r.dir, r.brake ? 1 : 0, r.ambushed ? 1 : 0,
               r.locoHealth, r.departures
            });
         }
      }
      tableBits("oracle", "move_train_sim",
         "scenario tick id dir state gt near may_depart forced obstacle sa_s sb_s line_vmax "
         + "sc0 v0 timer0 brake0 ambushed0 loco_health0 sc1 v1 timer1 state1 dir1 brake1 ambushed1 "
         + "loco_health1 departures1", simRows);
   }


   static final String DRONE_HEAD =
      "mode vehicle scenario tick fresh powered piloted returning in_fwd in_str in_up in_yaw in_pitch "
      + "ground_y home_ground_y "
      + "x0 y0 z0 vx0 vy0 vz0 yaw0 pitch0 landed0 roll0 throttle0 thrust0 speed0 hold_alt0 range_return0 "
      + "idle0 home_x0 home_y0 home_z0 "
      + "hcol vcol grounded removed lift_y moved_x moved_y moved_z "
      + "x1 y1 z1 vx1 vy1 vz1 yaw1 pitch1 landed1 roll1 throttle1 thrust1 speed1 idle1";

   static void droneSetSynced(DroneEntity v, String fieldName, Object value) throws Exception {
      Field af = findField(DroneEntity.class, fieldName);
      af.setAccessible(true);
      Object accessor = af.get(null);
      Method m = findMethod(SynchedEntityData.class, "set", EntityDataAccessor.class, Object.class);
      m.setAccessible(true);
      m.invoke(v.getEntityData(), accessor, value);
   }

   static float[] droneInputs(String mode, String scenario, int tick) {
      // fwd, str, up, yaw, pitch
      float fwd = 0.0f, str = 0.0f, up = 0.0f, yaw = 0.0f, pitch = 0.0f;
      if (mode.equals("quad")) {
         if (scenario.equals("hover")) {
            if (tick < 24) { up = 0.5f; yaw = 0.0f; }
            else if (tick < 48) { fwd = 1.0f; yaw = 30.0f; }
            else if (tick < 72) { str = 1.0f; up = -0.4f; pitch = 20.0f; yaw = 45.0f; }
            else if (tick < 96) { fwd = -0.5f; str = -0.5f; up = 1.0f; pitch = -25.0f; yaw = -30.0f; }
            else { yaw = -45.0f; }
         } else if (scenario.equals("sprint")) {
            fwd = 1.0f;
            yaw = 10.0f;
            pitch = 8.0f;
         } else if (scenario.equals("takeoff")) {
            fwd = 0.5f; str = 0.2f; up = 1.0f; yaw = 30.0f; pitch = 10.0f;
         }
      } else {
         if (scenario.equals("cruise")) {
            if (tick < 40) { fwd = 0.5f; str = 0.3f; pitch = 5.0f; }
            else if (tick < 80) { fwd = -0.2f; str = -0.4f; pitch = -6.0f; }
         }
      }
      return new float[]{fwd, str, up, yaw, pitch};
   }

   void runAirDrone(ServerLevel level, List<Object[]> rows, int groundY, String mode,
      String scenario, String id) throws Exception {
      DroneType dt = id.equals("recon_quadcopter") ? DroneType.QUAD
         : (id.equals("fpv_strike_drone") ? DroneType.FPV : DroneType.UAV);
      DroneEntity v = (DroneEntity)type("drone").create(level);
      Probe setupOwner = new Probe(level);
      v.setup(dt, setupOwner, 1.0f);
      Method refresh = findMethod(Entity.class, "refreshDimensions");
      if (refresh != null) {
         refresh.setAccessible(true);
         refresh.invoke(v);
      }
      Field ownerField = findField(DroneEntity.class, "owner");
      Field homeField = findField(DroneEntity.class, "home");
      Field speedField = findField(DroneEntity.class, "speed");
      Field holdField = findField(DroneEntity.class, "holdAlt");
      Field rangeRetField = findField(DroneEntity.class, "rangeReturn");
      Field idleField = findField(DroneEntity.class, "idleTicks");
      Field inFwdField = findField(DroneEntity.class, "inFwd");
      Field inStrField = findField(DroneEntity.class, "inStr");
      Field inUpField = findField(DroneEntity.class, "inUp");
      Field inYawField = findField(DroneEntity.class, "inYaw");
      Field inPitchField = findField(DroneEntity.class, "inPitch");
      Field velField = findField(DroneEntity.class, "vel");
      for (Field f : new Field[]{ownerField, homeField, speedField, holdField, rangeRetField,
            idleField, inFwdField, inStrField, inUpField, inYawField, inPitchField, velField}) {
         f.setAccessible(true);
      }
      ownerField.set(v, null);
      double startX = 0.5, startZ = 10.0, startY = groundY + 30.0;
      double homeX = 0.5, homeY = groundY + 20.0, homeZ = 10.0;
      double initSpeed = mode.equals("uav") ? 20.0 : 0.0;
      double holdAlt = startY;
      boolean initLanded = false;
      if (mode.equals("quad")) {
         if (scenario.equals("takeoff")) {
            startY = groundY + 10.0;
            initLanded = true;
         }
      } else {
         startY = groundY + 50.0;
         if (scenario.equals("return_home")) {
            startX = 20.0; startZ = 70.0; startY = groundY + 45.0;
            homeX = 0.5; homeY = groundY + 30.0; homeZ = 10.0;
            initSpeed = 25.0;
         } else if (scenario.equals("deadstick")) {
            startY = groundY + 80.0;
            initSpeed = 25.0;
         } else if (scenario.equals("alt_hold")) {
            startY = groundY + 60.0;
            holdAlt = groundY + 40.0;
         }
      }
      v.setPos(startX, startY, startZ);
      v.setYRot(0.0f);
      v.setXRot(0.0f);
      v.setDeltaMovement(Vec3.ZERO);
      homeField.set(v, new Vec3(homeX, homeY, homeZ));
      speedField.setFloat(v, (float)initSpeed);
      holdField.setDouble(v, holdAlt);
      v.setLanded(initLanded);
      v.setBattery(1.0f);
      droneSetSynced(v, "D_ROLL", 0.0f);
      droneSetSynced(v, "D_THROTTLE", 0.5f);
      droneSetSynced(v, "D_THRUST", 0.0f);
      velField.set(v, Vec3.ZERO);
      level.addFreshEntity(v);
      Method tickQuad = findMethod(DroneEntity.class, "tickQuad", DroneType.class, boolean.class,
         boolean.class, boolean.class);
      Method tickUav = findMethod(DroneEntity.class, "tickUav", boolean.class, boolean.class,
         boolean.class);
      tickQuad.setAccessible(true);
      tickUav.setAccessible(true);
      for (int tick = 0; tick < AIR_TICKS; tick++) {
         boolean fresh = true, powered = true, piloted = true, returning = false;
         if (mode.equals("uav")) {
            if (scenario.equals("cruise")) {
               fresh = tick < 80;
            } else if (scenario.equals("return_home")) {
               fresh = false;
               returning = true;
            } else if (scenario.equals("deadstick")) {
               fresh = false;
               powered = false;
            } else if (scenario.equals("alt_hold")) {
               fresh = false;
            }
         }
         float[] ins = droneInputs(mode, scenario, tick);
         inFwdField.setFloat(v, ins[0]);
         inStrField.setFloat(v, ins[1]);
         inUpField.setFloat(v, ins[2]);
         inYawField.setFloat(v, ins[3]);
         inPitchField.setFloat(v, ins[4]);
         double x0 = v.getX(), y0 = v.getY(), z0 = v.getZ();
         Vec3 vel0 = (Vec3)velField.get(v);
         float yaw0 = v.getYRot(), pitch0 = v.getXRot();
         boolean landed0 = v.isLanded();
         float roll0 = v.bank(), throttle0 = v.throttle(), thrust0 = v.thrust();
         float speed0 = speedField.getFloat(v);
         double hold0 = holdField.getDouble(v);
         boolean rangeRet0 = rangeRetField.getBoolean(v);
         int idle0 = idleField.getInt(v);
         Vec3 home0 = (Vec3)homeField.get(v);
         int ground0 = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x0), Mth.floor(z0));
         int hground0 = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(home0.x), Mth.floor(home0.z));
         double lift = landed0 && fresh && powered
            && (ins[2] > 0.1f || Math.abs(ins[0]) + Math.abs(ins[1]) > 0.1f) ? 0.05 : 0.0;
         if (mode.equals("quad")) {
            tickQuad.invoke(v, dt, fresh, powered, piloted);
         } else {
            tickUav.invoke(v, fresh, powered, returning);
         }
         double x1 = v.getX(), y1 = v.getY(), z1 = v.getZ();
         Vec3 vel1 = (Vec3)velField.get(v);
         float yaw1 = v.getYRot(), pitch1 = v.getXRot();
         boolean landed1 = v.isLanded();
         float roll1 = v.bank(), throttle1 = v.throttle(), thrust1 = v.thrust();
         float speed1 = speedField.getFloat(v);
         int idle1 = idleField.getInt(v);
         rows.add(new Object[]{
            mode, id, scenario, tick, fresh ? 1 : 0, powered ? 1 : 0, piloted ? 1 : 0, returning ? 1 : 0,
            ins[0], ins[1], ins[2], ins[3], ins[4], (double)ground0, (double)hground0,
            x0, y0, z0, vel0.x, vel0.y, vel0.z, yaw0, pitch0, landed0 ? 1 : 0, roll0, throttle0,
            thrust0, speed0, hold0, rangeRet0 ? 1 : 0, idle0, home0.x, home0.y, home0.z,
            v.horizontalCollision ? 1 : 0, v.verticalCollision ? 1 : 0, v.onGround() ? 1 : 0,
            v.isRemoved() ? 1 : 0, lift, x1 - x0, y1 - y0 - lift, z1 - z0,
            x1, y1, z1, vel1.x, vel1.y, vel1.z, yaw1, pitch1, landed1 ? 1 : 0, roll1, throttle1,
            thrust1, speed1, idle1
         });
      }
      v.discard();
   }

   void writeDroneRuns(ServerLevel level, int groundY) throws Exception {
      List<Object[]> rows = new ArrayList<>();
      List<BlockPos> touched = new ArrayList<>();
      buildAirScene(level, groundY, touched);
      for (String id : new String[]{"recon_quadcopter", "fpv_strike_drone"}) {
         for (String scenario : new String[]{"hover", "sprint", "takeoff"}) {
            runAirDrone(level, rows, groundY, "quad", scenario, id);
         }
      }
      for (String scenario : new String[]{"cruise", "return_home", "deadstick", "alt_hold"}) {
         runAirDrone(level, rows, groundY, "uav", scenario, "recon_uav");
      }
      clearTouched(level, touched);
      runs("move_drone", DRONE_HEAD, "fresh powered piloted returning in_fwd in_str in_up in_yaw in_pitch ground_y home_ground_y",
         "x1 y1 z1 vx1 vy1 vz1", "lift_y yaw1 pitch1 landed1 roll1 throttle1 thrust1 speed1 idle1 removed",
         "hover sprint takeoff cruise return_home deadstick alt_hold", rows);
   }

   static double randomDouble(Random r, int i) {
      switch (i & 7) {
         case 0: return (r.nextDouble() * 2.0 - 1.0) * 10.0;
         case 1: return (r.nextDouble() * 2.0 - 1.0) * 1.0e4;
         case 2: return Double.longBitsToDouble(r.nextLong());
         case 3: return Math.scalb(r.nextDouble(), r.nextInt(2100) - 1050);
         case 4: return (r.nextDouble() - 0.5) * Math.PI * 4.0;
         case 5: return (r.nextDouble() * 2.0 - 1.0) * 1.0e300;
         case 6: return r.nextGaussian();
         default: return (r.nextDouble() * 2.0 - 1.0) * 0.001;
      }
   }

   static double randomPowBase(Random r, int i) {
      switch (i & 3) {
         case 0: return Math.abs(randomDouble(r, i)) + 1.0e-9;
         case 1: return -Math.abs(randomDouble(r, i));
         case 2: return r.nextDouble() * 4.0;
         default: return randomDouble(r, i);
      }
   }

   static double randomPowExp(Random r, int i) {
      switch (i & 3) {
         case 0: return (r.nextInt(21) - 10);
         case 1: return r.nextDouble() * 4.0 - 2.0;
         case 2: return (r.nextDouble() * 2.0 - 1.0) * 100.0;
         default: return randomDouble(r, i);
      }
   }

   static float randomFloat(Random r, int i) {
      switch (i & 7) {
         case 0: return (float)(r.nextDouble() * 720.0 - 360.0);
         case 1: return (float)(r.nextDouble() * 20.0 - 10.0);
         case 2: return Float.intBitsToFloat(r.nextInt());
         case 3: return (float)((r.nextDouble() - 0.5) * 1.0e6);
         case 4: return (float)(r.nextGaussian() * 1000.0);
         case 5: return (float)(r.nextDouble() * 0.01);
         case 6: return Float.intBitsToFloat((r.nextInt() & 0x807fffff) | ((r.nextInt(254) + 1) << 23));
         default: return (float)(r.nextDouble() * 100.0);
      }
   }

   static long dbits(double v) { return Double.doubleToRawLongBits(v); }
   static long fbits(float v) { return Float.floatToRawIntBits(v) & 0xffffffffL; }

   static final String[] ALL_IDS = {
      "pickup_truck", "forklift", "armored_truck", "apc", "car_sedan", "car_hatchback", "car_pickup",
      "car_van", "car_box_truck", "car_sports", "car_police", "go_kart", "electric_kart", "tank",
      "helicopter", "attack_helicopter", "transport_helicopter", "heavy_lift_helicopter", "fighter_jet",
      "stealth_jet", "civil_plane", "private_jet", "passenger_airliner", "patrol_boat", "cargo_freighter",
      "container_ship", "warship", "gunboat", "train", "motorcycle", "dirt_bike", "race_car", "jet_ski",
      "salvage_submarine"
   };

   void writeTransportTables(ServerLevel level) throws Exception {
      List<Object[]> profiles = new ArrayList<>();
      List<Object[]> seats = new ArrayList<>();
      for (String id : ALL_IDS) {
         EntityType<?> et = type(id);
         Entity entity = et == null ? null : et.create(level);
         int seatCount = 0;
         int storageSlots = 0;
         String storageKind = "";
         double seatLift = 0.0;
         int cushion = 0;
         int boardable = 1;
         if (entity instanceof VehicleBase v) {
            seatCount = v.maxSeats();
            seatLift = v.seatLift();
            cushion = v.seatIsCushion() ? 1 : 0;
            boardable = v.boardable() ? 1 : 0;
            Object storageValue = call(v, "storage", new Class<?>[0]);
            if (storageValue instanceof Container container) {
               storageSlots = container.getContainerSize();
               if (v instanceof Pickup) storageKind = "bed";
               else if (v instanceof CashTruck) storageKind = "vault";
               else if (v instanceof CivilianCar) storageKind = "trunk";
               else storageKind = "storage";
            } else if (v instanceof Forklift) {
               storageKind = "fork";
            }
            for (int i = 0; i < seatCount; i++) {
               Vec3 pos = v.seatPos(i);
               seats.add(new Object[]{id, i, pos.x, pos.y, pos.z});
            }
         } else if (entity instanceof ShipBase s) {
            seatCount = s.maxSeats();
            boardable = 1;
            if (s instanceof CargoFreighter) {
               Field holdField = findField(s.getClass(), "hold");
               Object holdValue = holdField == null ? null : holdField.get(s);
               if (holdValue instanceof Container container) {
                  storageSlots = container.getContainerSize();
                  storageKind = "hold";
               }
            }
            Method seatOffset = findMethod(s.getClass(), "seatOffset", int.class);
            if (seatOffset != null) {
               seatOffset.setAccessible(true);
               for (int i = 0; i < seatCount; i++) {
                  Vec3 pos = (Vec3) seatOffset.invoke(s, i);
                  seats.add(new Object[]{id, i, pos.x, pos.y, pos.z});
               }
            }
         } else if (id.equals("train")) {
            seatCount = 8;
            boardable = 1;
         }
         profiles.add(new Object[]{id, storageSlots, storageKind, seatLift, cushion, boardable});
      }
      for (DroneType drone : DroneType.values()) {
         profiles.add(new Object[]{drone.id, 0, "", 0.0, 0, 0});
      }
      table("move", "transport", "id storage_slots storage_kind seat_lift cushion boardable", profiles);
      tableBits("oracle", "transport_profiles", "id storage_slots storage_kind seat_lift_bits cushion boardable", profiles);
      table("move", "seat_offsets", "id seat x y z", seats);
      tableBits("oracle", "transport_seats", "id seat x_bits y_bits z_bits", seats);
   }

   static Item transportItem(String id) {
      return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", id)).orElse(null);
   }

   void writeTransportFuel(ServerLevel level) throws Exception {
      List<Object[]> jerryRows = new ArrayList<>();
      String[] fuelIds = {"pickup_truck", "forklift", "armored_truck", "tank", "helicopter",
         "civil_plane", "electric_kart", "car_sports"};
      float[] fractions = {0.0f, 0.5f, 0.99f, 1.0f};
      int[] cans = {0, 5, 20};
      Probe jerryPlayer = new Probe(level, "jerry_player");
      for (String id : fuelIds) {
         for (float fraction : fractions) {
            for (int canIn : cans) {
               VehicleBase v = (VehicleBase)type(id).create(level);
               float cap = v.fuelCap();
               v.setFuel(cap * fraction);
               float fuelStart = v.fuel();
               ItemStack can = new ItemStack(transportItem("jerrycan"));
               JerrycanItem.set(can, canIn);
               jerryPlayer.notes.clear();
               jerryPlayer.getAbilities().instabuild = false;
               InteractionResult result = V2.interact(v, jerryPlayer, InteractionHand.MAIN_HAND, can);
               jerryRows.add(new Object[]{id, "normal", cap, fuelStart, canIn, 0, 0, 0,
                  result == null ? 0 : 1, v.fuel(), JerrycanItem.litres(can),
                  String.join("|", jerryPlayer.notes)});
               v.discard();
            }
         }
         String[] specials = {"creative", "locked", "burning"};
         for (String scenario : specials) {
            VehicleBase v = (VehicleBase)type(id).create(level);
            float cap = v.fuelCap();
            v.setFuel(cap * 0.25f);
            if (scenario.equals("locked")) {
               if (v instanceof TankEntity tank) {
                  tank.makeNpc("valemont", false, new BlockPos(0, 64, 0));
               } else {
                  v.setFaction("valemont", 1);
               }
               v.owned = false;
            } else if (scenario.equals("burning")) {
               v.setFlag(64, true);
            }
            float fuelStart = v.fuel();
            ItemStack can = new ItemStack(transportItem("jerrycan"));
            JerrycanItem.set(can, 5);
            jerryPlayer.notes.clear();
            jerryPlayer.getAbilities().instabuild = scenario.equals("creative");
            InteractionResult result = V2.interact(v, jerryPlayer, InteractionHand.MAIN_HAND, can);
            jerryPlayer.getAbilities().instabuild = false;
            jerryRows.add(new Object[]{id, scenario, cap, fuelStart, 5,
               scenario.equals("creative") ? 1 : 0, scenario.equals("locked") ? 1 : 0,
               scenario.equals("burning") ? 1 : 0, result == null ? 0 : 1, v.fuel(),
               JerrycanItem.litres(can), String.join("|", jerryPlayer.notes)});
            v.discard();
         }
      }
      tableBits("oracle", "transport_jerrycan",
         "vehicle scenario fuel_cap_bits fuel_start_bits can_in creative locked burning handled "
            + "fuel_out_bits can_out msg", jerryRows);

      List<Object[]> pumpRows = new ArrayList<>();
      BlockPos pumpPos = new BlockPos(0, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0) + 1, 0);
      BlockPos barrelPos = pumpPos.offset(1, 0, 1);
      Block pumpBlock = BuiltInRegistries.BLOCK.getOptional(
         ResourceLocation.fromNamespaceAndPath("indcomplex", "fuel_pump")).orElse(null);
      Block barrelBlock = BuiltInRegistries.BLOCK.getOptional(
         ResourceLocation.fromNamespaceAndPath("indcomplex", "fuel_barrel")).orElse(null);
      Hooks.Money oldCharge = Hooks.charge;
      java.util.function.ToDoubleFunction<net.minecraft.world.level.Level> oldLitre = FuelPrice.perLitre;
      java.util.function.ToDoubleFunction<net.minecraft.world.level.Level> oldAviation = FuelPrice.perLitreAviation;
      Probe pumpPlayer = new Probe(level, "pump_player");
      try {
         for (String vehicleId : new String[]{"pickup_truck", "helicopter"}) {
            boolean aviation = vehicleId.equals("helicopter");
            float cap = (float)((VehicleBase)type(vehicleId).create(level)).fuelCap();
            float[] starts = {0.0f, cap * 0.5f, cap - 0.2f, cap};
            String[] scenarios = {"normal0", "normalHalf", "almostFull", "full", "rate", "chargeFail",
               "creative", "ownBarrel", "minPrice", "gap40", "gap41"};
            for (String scenario : scenarios) {
               float start = switch (scenario) {
                  case "normal0" -> starts[0];
                  case "full" -> starts[3];
                  case "almostFull" -> starts[2];
                  default -> starts[1];
               };
               long elapsed = switch (scenario) {
                  case "normal0", "normalHalf", "almostFull", "chargeFail", "creative", "ownBarrel", "minPrice" -> 100L;
                  case "full" -> 10L;
                  case "rate" -> 0L;
                  case "gap40" -> 40L;
                  default -> 41L;
               };
               boolean creative = scenario.equals("creative");
               boolean ownBarrel = scenario.equals("ownBarrel");
               boolean chargeOk = !scenario.equals("chargeFail");
               double configuredPrice = scenario.equals("minPrice") ? 0.05 : (aviation ? 1.8 : 1.0);
               boolean aviationPrice = aviation;
               level.setBlock(pumpPos, Blocks.AIR.defaultBlockState(), 2);
               if (barrelBlock != null) level.setBlock(barrelPos, Blocks.AIR.defaultBlockState(), 2);
               BlockState state = pumpBlock.defaultBlockState().setValue(FuelPumpBlock.AVIATION, aviation);
               level.setBlock(pumpPos, state, 2);
               if (ownBarrel && barrelBlock != null) level.setBlock(barrelPos, barrelBlock.defaultBlockState(), 2);
               FuelPumpBlockEntity be = (FuelPumpBlockEntity)level.getBlockEntity(pumpPos);
               if (be == null) throw new IllegalStateException("no pump block entity");
               long now = level.getGameTime();
               be.lastPump = now - elapsed;
               be.session = scenario.startsWith("gap") ? 5.0f : 0.0f;
               be.sessionCost = scenario.startsWith("gap") ? 9.0f : 0.0f;
               be.aimYaw = 0.0f;
               be.aimDist = 1.5f;
               be.placedByPlayer = ownBarrel;
               final double priceValue = configuredPrice;
               final double aviationValue = aviation ? configuredPrice : 1.8;
               FuelPrice.perLitre = ignored -> priceValue;
               FuelPrice.perLitreAviation = ignored -> aviationValue;
               final boolean[] chargeCalled = {false};
               final long[] charged = {0L};
               final boolean finalChargeOk = chargeOk;
               Hooks.charge = (player, amount, reason) -> {
                  chargeCalled[0] = true;
                  charged[0] = amount;
                  return finalChargeOk;
               };
               VehicleBase v = (VehicleBase)type(vehicleId).create(level);
               v.setPos(pumpPos.getX() + 1.5, pumpPos.getY() + 0.5, pumpPos.getZ() + 1.5);
               v.setFuel(start);
               level.addFreshEntity(v);
               pumpPlayer.setPos(pumpPos.getX() + 1.5, pumpPos.getY() + 0.5, pumpPos.getZ() + 0.5);
               pumpPlayer.getAbilities().instabuild = creative;
               pumpPlayer.notes.clear();
               Method pump = findMethod(be.getClass(), "pump", ServerPlayer.class);
               pump.setAccessible(true);
               pump.invoke(be, pumpPlayer);
               pumpRows.add(new Object[]{"pump", vehicleId, aviation ? 1 : 0, cap, start,
                  elapsed, creative ? 1 : 0, ownBarrel ? 1 : 0, chargeOk ? 1 : 0,
                  configuredPrice, configuredPrice, v.fuel(), be.session, be.sessionCost,
                  be.lastPump - now, be.aimYaw, be.aimDist, be.price(),
                  String.join("|", pumpPlayer.notes), chargeCalled[0] ? 1 : 0, charged[0], 0, 0});
               pumpPlayer.getAbilities().instabuild = false;
               v.discard();
               if (barrelBlock != null) level.setBlock(barrelPos, Blocks.AIR.defaultBlockState(), 2);
            }
         }
         int[] canIns = {0, 19, 20};
         long[] fillElapsed = {0L, 6L, 41L};
         for (int canIn : canIns) {
            for (long elapsed : fillElapsed) {
               for (int mode = 0; mode < 3; mode++) {
                  boolean creative = mode == 1;
                  boolean chargeOk = mode != 2;
                  long now = level.getGameTime();
                  level.setBlock(pumpPos, Blocks.AIR.defaultBlockState(), 2);
                  BlockState state = pumpBlock.defaultBlockState().setValue(FuelPumpBlock.AVIATION, false);
                  level.setBlock(pumpPos, state, 2);
                  FuelPumpBlockEntity be = (FuelPumpBlockEntity)level.getBlockEntity(pumpPos);
                  be.lastPump = now - elapsed;
                  be.session = 5.0f;
                  be.sessionCost = 9.0f;
                  be.aimYaw = 0.0f;
                  be.aimDist = 1.5f;
                  be.placedByPlayer = false;
                  final double priceValue = 1.25;
                  FuelPrice.perLitre = ignored -> priceValue;
                  final boolean[] chargeCalled = {false};
                  final long[] charged = {0L};
                  final boolean finalChargeOk = chargeOk;
                  Hooks.charge = (player, amount, reason) -> {
                     chargeCalled[0] = true;
                     charged[0] = amount;
                     return finalChargeOk;
                  };
                  ItemStack can = new ItemStack(transportItem("jerrycan"));
                  JerrycanItem.set(can, canIn);
                  pumpPlayer.getAbilities().instabuild = creative;
                  pumpPlayer.setYRot(30.0f);
                  pumpPlayer.notes.clear();
                  Method fillCan = findMethod(be.getClass(), "fillCan", ServerPlayer.class, ItemStack.class);
                  fillCan.setAccessible(true);
                  fillCan.invoke(be, pumpPlayer, can);
                  pumpRows.add(new Object[]{"fillcan", "", 0, 0.0f, 0.0f, elapsed,
                     creative ? 1 : 0, 0, chargeOk ? 1 : 0, 1.25, 1.25, 0.0f, be.session,
                     be.sessionCost, be.lastPump - now, be.aimYaw, be.aimDist, be.price(),
                     String.join("|", pumpPlayer.notes), chargeCalled[0] ? 1 : 0, charged[0],
                     canIn, JerrycanItem.litres(can)});
                  pumpPlayer.getAbilities().instabuild = false;
               }
            }
         }
      } finally {
         Hooks.charge = oldCharge;
         FuelPrice.perLitre = oldLitre;
         FuelPrice.perLitreAviation = oldAviation;
         level.setBlock(pumpPos, Blocks.AIR.defaultBlockState(), 2);
         if (barrelBlock != null) level.setBlock(barrelPos, Blocks.AIR.defaultBlockState(), 2);
      }
      tableBits("oracle", "transport_pump",
         "kind vehicle aviation fuel_cap_bits fuel_start_bits elapsed creative own_barrel charge_ok "
            + "price_config_bits aviation_price_config_bits fuel_out_bits session_bits session_cost_bits last_delta "
            + "aim_yaw_bits aim_dist_bits price_bits msg charge_called charged can_in can_out",
         pumpRows);
   }

   static void transportRegisterProbe(ServerLevel level, Probe p) throws Exception {
      Field field = findField(level.getServer().getPlayerList().getClass(), "playersByUUID");
      if (field != null) {
         field.setAccessible(true);
         Object value = field.get(level.getServer().getPlayerList());
         if (value instanceof Map map) {
            map.put(p.getUUID(), p);
         }
      }
   }

   static void transportUnregisterProbe(ServerLevel level, Probe p) throws Exception {
      Field field = findField(level.getServer().getPlayerList().getClass(), "playersByUUID");
      if (field != null) {
         field.setAccessible(true);
         Object value = field.get(level.getServer().getPlayerList());
         if (value instanceof Map map) {
            map.remove(p.getUUID());
         }
      }
   }

   void writeTransportOwnership(ServerLevel level, int groundY) throws Exception {
      List<Object[]> keyRows = new ArrayList<>();
      List<Object[]> lockRows = new ArrayList<>();
      List<Object[]> packRows = new ArrayList<>();
      List<Object[]> hotRows = new ArrayList<>();
      List<Object[]> breakRows = new ArrayList<>();
      List<Object[]> chanceRows = new ArrayList<>();

      Probe keyA = new Probe(level, "key_a");
      Probe keyB = new Probe(level, "key_b");
      Probe keyC = new Probe(level, "key_c");
      String[] keyCases = {"open", "locked", "owner", "owner_locked", "trusted", "untrusted",
         "partner", "display", "creative", "display_owner"};
      for (String keyCase : keyCases) {
         CivilianCar car = (CivilianCar)type("car_sedan").create(level);
         Probe player = keyA;
         boolean creative = false;
         boolean partnerOk = false;
         switch (keyCase) {
            case "locked" -> { car.setLocked(true); player = keyA; }
            case "owner" -> { car.ownerId = keyA.getUUID(); player = keyA; }
            case "owner_locked" -> { car.ownerId = keyA.getUUID(); car.setLocked(true); player = keyA; }
            case "trusted" -> {
               car.ownerId = keyA.getUUID(); car.trusted.add(keyB.getUUID()); car.setLocked(true); player = keyB;
            }
            case "untrusted" -> {
               car.ownerId = keyA.getUUID(); car.setLocked(true); player = keyB;
            }
            case "partner" -> {
               car.ownerId = keyA.getUUID(); car.setLocked(true); player = keyC; partnerOk = true;
            }
            case "display" -> {
               car.ownerId = keyA.getUUID(); car.setLocked(true); car.setDisplay(true); player = keyA;
            }
            case "creative" -> {
               car.ownerId = keyA.getUUID(); car.setLocked(true); player = keyB; creative = true;
            }
            case "display_owner" -> {
               car.ownerId = keyA.getUUID(); car.setDisplay(true); player = keyA; creative = true;
            }
            default -> { }
         }
         BiPredicate<UUID, Player> oldPartner = CivilianCar.partnerCheck;
         final boolean partnerResult = partnerOk;
         CivilianCar.partnerCheck = (owner, who) -> partnerResult;
         player.getAbilities().instabuild = creative;
         boolean hasKey = car.hasKey(player);
         player.getAbilities().instabuild = false;
         CivilianCar.partnerCheck = oldPartner;
         keyRows.add(new Object[]{keyCase, "car_sedan", keyCase.contains("owner") ? 1 : 0,
            keyCase.contains("locked") ? 1 : 0, keyCase.equals("trusted") ? 1 : 0,
            keyCase.equals("display") || keyCase.contains("display") ? 1 : 0,
            creative ? 1 : 0, partnerOk ? 1 : 0, hasKey ? 1 : 0});
         car.discard();
      }
      tableBits("oracle", "transport_keys",
         "case vehicle has_owner locked trusted display creative partner has_key", keyRows);

      String[][] lockCases = {{"", "0", "0"}, {"valemont", "0", "0"},
         {"valemont", "1", "0"}, {"valemont", "0", "1"}, {"salt_marsh", "0", "0"}};
      for (String[] lockCase : lockCases) {
         VehicleBase v = (VehicleBase)type("pickup_truck").create(level);
         v.setFaction(lockCase[0], 1);
         v.owned = lockCase[1].equals("1");
         if (lockCase[2].equals("1")) v.addTag("indcomplex_stolen");
         lockRows.add(new Object[]{"pickup_truck", lockCase[0], lockCase[1], lockCase[2],
            v.isLocked() ? 1 : 0, v.factionName()});
         v.discard();
      }
      tableBits("oracle", "transport_locks",
         "vehicle faction owned stolen locked faction_name", lockRows);

      Probe packPlayer = new Probe(level, "pack_player");
      String[] packCases = {"pickup_empty", "pickup_bed", "forklift_cargo", "forklift_empty",
         "armored", "car", "pickup_passenger", "pickup_locked", "pickup_stolen", "tank", "helicopter"};
      for (String packCase : packCases) {
         VehicleBase v;
         Probe passenger = null;
         if (packCase.startsWith("pickup")) {
            v = (VehicleBase)type("pickup_truck").create(level);
         } else if (packCase.startsWith("forklift")) {
            v = (VehicleBase)type("forklift").create(level);
         } else if (packCase.equals("armored")) {
            v = (VehicleBase)type("armored_truck").create(level);
         } else if (packCase.equals("car")) {
            v = (VehicleBase)type("car_sedan").create(level);
         } else if (packCase.equals("tank")) {
            v = (VehicleBase)type("tank").create(level);
         } else {
            v = (VehicleBase)type("helicopter").create(level);
         }
         v.setPos(0.5, groundY + 1.0, 0.5);
         if (packCase.equals("pickup_bed")) {
            ((Pickup)v).bed.setItem(1, new ItemStack(Blocks.STONE.asItem(), 3));
         } else if (packCase.equals("forklift_cargo")) {
            ((Forklift)v).devSet(0.0f, Blocks.STONE.defaultBlockState());
         } else if (packCase.equals("pickup_passenger")) {
            passenger = attachProbe(level, v);
         } else if (packCase.equals("pickup_locked")) {
            v.setFaction("tarnfell", 1);
            v.owned = false;
         } else if (packCase.equals("pickup_stolen")) {
            v.setFaction("tarnfell", 1);
            v.addTag("indcomplex_stolen");
            v.owned = false;
         }
         level.addFreshEntity(v);
         packPlayer.notes.clear();
         Method pack = findMethod(v.getClass(), "packUp", Player.class);
         pack.setAccessible(true);
         boolean handled = (Boolean)pack.invoke(v, packPlayer);
         packRows.add(new Object[]{packCase, v.getClass().getSimpleName(), handled ? 1 : 0,
            v.isRemoved() ? 1 : 0, String.join("|", packPlayer.notes)});
         if (passenger != null) passenger.discard();
         v.discard();
      }
      tableBits("oracle", "transport_pack",
         "scenario vehicle handled removed msg", packRows);

      List<Hooks.VehicleStolen> oldStolenHooks = new ArrayList<>(Hooks.vehicleStolen);
      Hooks.vehicleStolen.clear();
      Field hotwirerField = findField(VehicleBase.class, "hotwirer");
      Field hotwireTicksField = findField(VehicleBase.class, "hotwireTicks");
      Field escapeTicksField = findField(VehicleBase.class, "escapeTicks");
      for (Field f : new Field[]{hotwirerField, hotwireTicksField, escapeTicksField}) f.setAccessible(true);
      Method startHotwire = findMethod(VehicleBase.class, "startHotwire", ServerPlayer.class);
      Method stealTick = findMethod(VehicleBase.class, "stealTick");
      startHotwire.setAccessible(true);
      stealTick.setAccessible(true);
      String[] hotScenarios = {"normal", "move", "hit", "unlock"};
      for (String hotScenario : hotScenarios) {
         VehicleBase v = (VehicleBase)type("pickup_truck").create(level);
         v.setPos(0.5, groundY + 1.0, 0.5);
         v.setFaction("valemont", 1);
         v.owned = false;
         level.addFreshEntity(v);
         Probe player = new Probe(level, "hotwire_" + hotScenario);
         player.setPos(0.5, groundY + 1.0, 0.5);
         player.setHealth(20.0f);
         transportRegisterProbe(level, player);
         startHotwire.invoke(v, player);
         int count = hotScenario.equals("normal") ? 82 : 8;
         double startX = 0.5, startY = groundY + 1.0, startZ = 0.5;
         for (int tick = 0; tick < count; tick++) {
            double offsetX = 0.0;
            float health = 20.0f;
            if (hotScenario.equals("move") && tick >= 5) offsetX = 3.0;
            if (hotScenario.equals("hit") && tick >= 5) health = 19.0f;
            if (hotScenario.equals("unlock") && tick >= 5) v.setFaction("", 0);
            player.setPos(startX + offsetX, startY, startZ);
            player.setHealth(health);
            v.tickCount = tick;
            player.notes.clear();
            stealTick.invoke(v);
            boolean present = hotwirerField.get(v) != null;
            int ticks = hotwireTicksField.getInt(v);
            boolean stolen = v.getTags().contains("indcomplex_stolen");
            int escape = escapeTicksField.getInt(v);
            hotRows.add(new Object[]{hotScenario, tick, offsetX, health, present ? 1 : 0,
               ticks, stolen ? 1 : 0, v.owned ? 1 : 0, escape, String.join("|", player.notes)});
         }
         transportUnregisterProbe(level, player);
         v.discard();
      }
      {
         VehicleBase v = (VehicleBase)type("pickup_truck").create(level);
         v.setPos(0.5, groundY + 1.0, 0.5);
         v.setFaction("valemont", 1);
         v.owned = false;
         level.addFreshEntity(v);
         Probe player = new Probe(level, "hotwire_escape");
         player.setPos(0.5, groundY + 1.0, 0.5);
         player.setHealth(20.0f);
         transportRegisterProbe(level, player);
         startHotwire.invoke(v, player);
         for (int tick = 0; tick < 80; tick++) {
            v.tickCount = tick;
            stealTick.invoke(v);
         }
         v.setPos(1000.5, groundY + 1.0, 0.5);
         for (int step = 0; step < 181; step++) {
            v.tickCount = (step + 1) * 20;
            player.notes.clear();
            stealTick.invoke(v);
            boolean present = hotwirerField.get(v) != null;
            int ticks = hotwireTicksField.getInt(v);
            boolean stolen = v.getTags().contains("indcomplex_stolen");
            int escape = escapeTicksField.getInt(v);
            hotRows.add(new Object[]{"escape", step, 0.0, 20.0f, present ? 1 : 0, ticks,
               stolen ? 1 : 0, v.owned ? 1 : 0, escape, String.join("|", player.notes)});
         }
         transportUnregisterProbe(level, player);
         v.discard();
      }
      tableBits("oracle", "transport_hotwire",
         "scenario tick player_dx player_hp active hotwire_ticks stolen owned escape_ticks msg", hotRows);

      Field breakerField = findField(CivilianCar.class, "breaker");
      Field breakTicksField = findField(CivilianCar.class, "breakTicks");
      Field alarmUntilField = findField(CivilianCar.class, "alarmUntil");
      for (Field f : new Field[]{breakerField, breakTicksField, alarmUntilField}) f.setAccessible(true);
      Method startBreakIn = findMethod(CivilianCar.class, "startBreakIn", ServerPlayer.class);
      Method breakTick = findMethod(CivilianCar.class, "breakTick");
      startBreakIn.setAccessible(true);
      breakTick.setAccessible(true);
      String[] breakScenarios = {"normal", "move", "hit"};
      for (String breakScenario : breakScenarios) {
         CivilianCar car = (CivilianCar)type("car_sedan").create(level);
         car.setPos(0.5, groundY + 1.0, 0.5);
         car.setLocked(true);
         level.addFreshEntity(car);
         Probe player = new Probe(level, "break_" + breakScenario);
         player.setPos(0.5, groundY + 1.0, 0.5);
         player.setHealth(20.0f);
         player.getAbilities().instabuild = true;
         transportRegisterProbe(level, player);
         startBreakIn.invoke(car, player);
         Wanted.raise(player, 5, 0);
         player.notes.clear();
         int count = breakScenario.equals("normal") ? 82 : 8;
         for (int tick = 0; tick < count; tick++) {
            double offsetX = 0.0;
            float health = 20.0f;
            if (breakScenario.equals("move") && tick >= 5) offsetX = 3.0;
            if (breakScenario.equals("hit") && tick >= 5) health = 19.0f;
            player.setPos(0.5 + offsetX, groundY + 1.0, 0.5);
            player.setHealth(health);
            player.notes.clear();
            breakTick.invoke(car);
            long alarmUntil = alarmUntilField.getLong(car);
            long alarmDelta = alarmUntil == 0L ? -1L : alarmUntil - level.getGameTime();
            breakRows.add(new Object[]{breakScenario, tick, offsetX, health,
               car.locked() ? 1 : 0, car.hot ? 1 : 0, car.getTags().contains("indcomplex_stolen") ? 1 : 0,
               car.getPassengers().size(), breakTicksField.getInt(car), alarmDelta,
               String.join("|", player.notes)});
         }
         player.getAbilities().instabuild = false;
         transportUnregisterProbe(level, player);
         car.discard();
      }
      {
         CivilianCar car = (CivilianCar)type("car_sedan").create(level);
         car.setLocked(true);
         double chance = car.breakInChance();
         chanceRows.add(new Object[]{"default", "50", chance});
         car.discard();
      }
      tableBits("oracle", "transport_breakin",
         "scenario tick player_dx player_hp locked hot stolen passengers break_ticks alarm_delta msg",
         breakRows);
      tableBits("oracle", "transport_breakin_chance", "scenario police chance_bits", chanceRows);
      Hooks.vehicleStolen.clear();
      Hooks.vehicleStolen.addAll(oldStolenHooks);
   }

   static int transportPlateCount(Player p, Item plate) {
      int count = 0;
      for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
         ItemStack stack = p.getInventory().getItem(i);
         if (stack.is(plate)) count += stack.getCount();
      }
      return count;
   }

   static void transportFillPlates(Player p, Item plate, int count) {
      for (int i = 0; i < p.getInventory().getContainerSize(); i++) p.getInventory().setItem(i, ItemStack.EMPTY);
      if (count > 0 && plate != null) {
         p.getInventory().setItem(0, new ItemStack(plate, count));
      }
   }

   static boolean transportSeedRandom(Entity e, long seed) {
      Field field = findField(e.getClass(), "random");
      if (field == null) return false;
      try {
         field.setAccessible(true);
         field.set(e, RandomSource.create(seed));
         return true;
      } catch (Throwable t) {
         System.out.println("ICMOVEORACLE random seed failed " + t);
         return false;
      }
   }

   void writeTransportRepair(ServerLevel level, int groundY) throws Exception {
      List<Object[]> wrenchRows = new ArrayList<>();
      List<Object[]> plateRows = new ArrayList<>();
      List<Object[]> damageRows = new ArrayList<>();
      Item steelPlate = transportItem("steel_plate");
      Item titaniumPlate = transportItem("titanium_plate");
      Method wrench = findMethod(V2.class, "wrench", VehicleBase.class, Player.class);
      wrench.setAccessible(true);
      Field repairsField = findField(V2.class, "REPAIRS");
      repairsField.setAccessible(true);
      Map repairs = (Map)repairsField.get(null);
      String[] wrenchScenarios = {"hull_plate", "part_plate", "engine_dead", "no_plate",
         "creative_part", "full_hull", "gap_reset"};
      for (String scenario : wrenchScenarios) {
         repairs.clear();
         VehicleBase v = (VehicleBase)type("pickup_truck").create(level);
         v.setPos(0.5, groundY + 1.0, 0.5);
         float startHealth = 60.0f;
         int startDmg = 0;
         boolean creative = false;
         int plateCount = 0;
         int calls = 16;
         int gapCall = -1;
         switch (scenario) {
            case "hull_plate" -> { startHealth = 10.0f; calls = 14; plateCount = 1; }
            case "part_plate" -> { startDmg = 4; calls = 17; plateCount = 1; }
            case "engine_dead" -> { startHealth = 40.0f; startDmg = 3; calls = 17; plateCount = 1; }
            case "no_plate" -> { startDmg = 4; calls = 2; }
            case "creative_part" -> { startDmg = 4; creative = true; calls = 16; }
            case "full_hull" -> { calls = 1; }
            case "gap_reset" -> { startDmg = 4; plateCount = 2; calls = 3; gapCall = 1; }
            default -> { }
         }
         v.setHealth(startHealth);
         v.setDmg(startDmg);
         Probe player = new Probe(level, "wrench_" + scenario);
         player.getAbilities().instabuild = creative;
         transportFillPlates(player, steelPlate, plateCount);
         long now = level.getGameTime();
         for (int call = 0; call < calls; call++) {
            Object rep = repairs.get(v);
            long lastIn = 0L;
            int progressIn = 0;
            int bitIn = 0;
            if (rep != null) {
               Field lastField = findField(rep.getClass(), "last");
               Field progressField = findField(rep.getClass(), "progress");
               Field bitField = findField(rep.getClass(), "bit");
               lastField.setAccessible(true);
               progressField.setAccessible(true);
               bitField.setAccessible(true);
               lastIn = lastField.getLong(rep);
               progressIn = progressField.getInt(rep);
               bitIn = bitField.getInt(rep);
               if (call == gapCall) {
                  lastField.setLong(rep, now - 10L);
                  lastIn = now - 10L;
               }
            }
            float healthIn = v.health();
            int dmgIn = v.dmg();
            int platesIn = transportPlateCount(player, steelPlate);
            player.notes.clear();
            Object result = wrench.invoke(null, v, player);
            float healthOut = v.health();
            int dmgOut = v.dmg();
            int platesOut = transportPlateCount(player, steelPlate);
            Object repOut = repairs.get(v);
            int progressOut = 0;
            int bitOut = 0;
            long lastOut = 0L;
            if (repOut != null) {
               Field lastField = findField(repOut.getClass(), "last");
               Field progressField = findField(repOut.getClass(), "progress");
               Field bitField = findField(repOut.getClass(), "bit");
               lastField.setAccessible(true);
               progressField.setAccessible(true);
               bitField.setAccessible(true);
               lastOut = lastField.getLong(repOut);
               progressOut = progressField.getInt(repOut);
               bitOut = bitField.getInt(repOut);
            }
            wrenchRows.add(new Object[]{scenario, call, now, "pickup_truck", creative ? 1 : 0,
               platesIn, healthIn, dmgIn, progressIn, bitIn, lastIn, result == null ? 0 : 1,
               healthOut, dmgOut, progressOut, bitOut, lastOut, platesOut,
               platesOut < platesIn ? 1 : 0, String.join("|", player.notes)});
         }
         player.getAbilities().instabuild = false;
         v.discard();
      }
      tableBits("oracle", "transport_wrench",
         "scenario call now vehicle creative plates_in health_in_bits dmg_in progress_in bit_in "
            + "last_in handled health_out_bits dmg_out progress_out bit_out last_out plates_out "
            + "plate_used msg", wrenchRows);

      String[] plateScenarios = {"pickup_steel", "pickup_full", "pickup_creative",
         "tank_titanium", "tank_steel", "tank_full_ti", "tank_creative_ti"};
      for (String scenario : plateScenarios) {
         boolean tank = scenario.startsWith("tank");
         boolean titanium = scenario.contains("titanium") || scenario.contains("_ti");
         boolean creative = scenario.contains("creative");
         float startHealth = tank ? 100.0f : 10.0f;
         if (scenario.equals("pickup_full")) startHealth = 60.0f;
         if (scenario.equals("tank_full_ti")) startHealth = 600.0f;
         VehicleBase v = (VehicleBase)type(tank ? "tank" : "pickup_truck").create(level);
         v.setPos(0.5, groundY + 1.0, 0.5);
         v.setHealth(startHealth);
         Probe player = new Probe(level, "plate_" + scenario);
         player.getAbilities().instabuild = creative;
         Item plate = titanium ? titaniumPlate : steelPlate;
         ItemStack held = new ItemStack(plate, 2);
         player.setItemInHand(InteractionHand.MAIN_HAND, held);
         player.notes.clear();
         float healthIn = v.health();
         int plateIn = held.getCount();
         InteractionResult result = v.interactAt(player, new Vec3(0.0, 0.0, 0.0), InteractionHand.MAIN_HAND);
         float healthOut = v.health();
         int plateOut = held.getCount();
         plateRows.add(new Object[]{scenario, tank ? "tank" : "pickup_truck",
            titanium ? 1 : 0, creative ? 1 : 0, healthIn, plateIn,
            result == InteractionResult.PASS ? 0 : 1, healthOut, plateOut,
            String.join("|", player.notes)});
         player.getAbilities().instabuild = false;
         v.discard();
      }
      tableBits("oracle", "transport_plate",
         "scenario vehicle titanium creative health_in_bits plates_in handled health_out_bits "
            + "plates_out msg", plateRows);

      String[] damageVehicles = {"pickup_truck", "tank", "helicopter", "attack_helicopter"};
      float[] healthFractions = {1.0f, 0.2f};
      int[] damageInit = {0, 4, 48};
      String[] positionNames = {"front", "back", "left", "right", "top", "none"};
      double[][] positionOffsets = {{0.0, 0.0, 2.0}, {0.0, 0.0, -2.0}, {2.0, 0.0, 0.0},
         {-2.0, 0.0, 0.0}, {0.0, 5.0, 0.0}, {0.0, 0.0, 0.0}};
      long[] seeds = {1L, 2L};
      float[] effects = {5.0f, 50.0f};
      boolean randomSeeded = true;
      for (String vehicleId : damageVehicles) {
         VehicleBase v = (VehicleBase)type(vehicleId).create(level);
         v.setPos(0.5, groundY + 1.0, 0.5);
         level.addFreshEntity(v);
         Probe listener = attachProbe(level, v);
         Probe attacker = new Probe(level, "attacker_" + vehicleId);
         int caseIndex = 0;
         for (float healthFraction : healthFractions) {
            for (int initialDmg : damageInit) {
               for (int positionIndex = 0; positionIndex < positionNames.length; positionIndex++) {
                  for (long seed : seeds) {
                     for (float effect : effects) {
                        v.setHealth(v.maxHealth() * healthFraction);
                        v.setDmg(initialDmg);
                        double[] offset = positionOffsets[positionIndex];
                        boolean hasSource = !positionNames[positionIndex].equals("none");
                        attacker.setPos(0.5 + offset[0], groundY + 1.0 + offset[1], 0.5 + offset[2]);
                        DamageSource source = hasSource ? level.damageSources().playerAttack(attacker)
                           : level.damageSources().generic();
                        Vec3 sourcePos = source.getSourcePosition();
                        double relX = 0.0, relY = 0.0, relZ = 0.0;
                        boolean actualSource = sourcePos != null;
                        if (actualSource) {
                           relX = sourcePos.x - v.getX();
                           relY = sourcePos.y - v.getY();
                           relZ = sourcePos.z - v.getZ();
                        }
                        if (!transportSeedRandom(v, seed)) randomSeeded = false;
                        listener.notes.clear();
                        float healthBefore = v.health();
                        int dmgBefore = v.dmg();
                        V2.onHit(v, source, effect);
                        damageRows.add(new Object[]{vehicleId, caseIndex, seed,
                           hasSource ? 1 : 0, actualSource ? 1 : 0, offset[0], offset[1], offset[2],
                           relX, relY, relZ, healthBefore, dmgBefore, effect, v.dmg(),
                           String.join("|", listener.notes)});
                        caseIndex++;
                     }
                  }
               }
            }
         }
         v.discard();
      }
      System.out.println("ICMOVEORACLE damage random seeded=" + randomSeeded);
      tableBits("oracle", "transport_damage",
         "vehicle case seed requested_source actual_source offset_x_bits offset_y_bits offset_z_bits "
            + "rel_x_bits rel_y_bits rel_z_bits health_before_bits dmg_in eff_bits dmg_out msg",
         damageRows);
   }

   static Block transportBlock(String id) {
      return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElse(null);
   }

   void writeTransportExtra(ServerLevel level, int groundY) throws Exception {
      List<Object[]> forkAllowedRows = new ArrayList<>();
      List<Object[]> forkMotionRows = new ArrayList<>();
      List<Object[]> forkCellRows = new ArrayList<>();
      List<Object[]> kartRows = new ArrayList<>();
      List<Object[]> hurtRows = new ArrayList<>();

      Hooks.CanBuild oldCanBuild = Hooks.canBuild;
      Method allowed = findMethod(Forklift.class, "allowed", ServerPlayer.class, BlockPos.class, BlockState.class);
      allowed.setAccessible(true);
      Forklift probeForklift = (Forklift)type("forklift").create(level);
      Probe forkPlayer = new Probe(level, "fork_player");
      BlockPos probePos = new BlockPos(0, groundY + 2, 0);
      String[] blockIds = {"minecraft:air", "minecraft:stone", "minecraft:bedrock", "minecraft:obsidian",
         "minecraft:water", "minecraft:chest", "indcomplex:steel_block", "indcomplex:fuel_pump"};
      try {
         for (String blockId : blockIds) {
            for (int canIndex = 0; canIndex < 2; canIndex++) {
               final boolean canValue = canIndex == 1;
               Hooks.canBuild = (player, pos) -> canValue;
               Block block = transportBlock(blockId);
               BlockState state = block == null ? Blocks.AIR.defaultBlockState() : block.defaultBlockState();
               level.setBlock(probePos, state, 2);
               boolean isAir = state.isAir();
               double destroySpeed = state.getDestroySpeed(level, probePos);
               boolean hasFluid = !state.getFluidState().isEmpty();
               boolean indcomplexBe = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("indcomplex")
                  && level.getBlockEntity(probePos) != null;
               boolean canBuild = Hooks.canBuild.can(forkPlayer, probePos);
               boolean result = (Boolean)allowed.invoke(probeForklift, forkPlayer, probePos, state);
               forkAllowedRows.add(new Object[]{blockId + (canValue ? "_build" : "_nobuild"), blockId,
                  isAir ? 1 : 0, destroySpeed, hasFluid ? 1 : 0, indcomplexBe ? 1 : 0,
                  canBuild ? 1 : 0, result ? 1 : 0});
               level.setBlock(probePos, Blocks.AIR.defaultBlockState(), 2);
            }
         }
      } finally {
         Hooks.canBuild = oldCanBuild;
         level.setBlock(probePos, Blocks.AIR.defaultBlockState(), 2);
         probeForklift.discard();
      }
      tableBits("oracle", "transport_forklift",
         "case block air destroy_speed_bits fluid indcomplex_be can_build allowed", forkAllowedRows);

      Method aiUpdate = findMethod(Forklift.class, "aiUpdate");
      aiUpdate.setAccessible(true);
      Method forkliftTick = findMethod(Forklift.class, "serverTick");
      forkliftTick.setAccessible(true);
      for (String scenario : new String[]{"ai_up", "ai_down", "ai_hold", "input_up", "input_down", "input_clamp"}) {
         Forklift forklift = (Forklift)type("forklift").create(level);
         forklift.setPos(0.5, groundY + 1.0, 0.5);
         float startFork = 0.2f;
         float pitch = 1.0f;
         int flags = 0;
         if (scenario.equals("ai_down")) { startFork = 0.8f; pitch = 0.0f; }
         else if (scenario.equals("ai_hold")) { startFork = 0.2f; pitch = 0.2f; }
         else if (scenario.equals("input_up")) { startFork = 0.2f; flags = 8; }
         else if (scenario.equals("input_down")) { startFork = 0.8f; flags = 16; }
         else if (scenario.equals("input_clamp")) { startFork = 0.99f; flags = 8; }
         forklift.devSet(startFork, Blocks.AIR.defaultBlockState());
         forklift.aiPitch = pitch;
         Probe driver = null;
         if (scenario.startsWith("input")) {
            level.addFreshEntity(forklift);
            driver = attachProbe(level, forklift);
         }
         for (int tick = 0; tick < 5; tick++) {
            float forkBefore = forklift.fork();
            forklift.inFlags = flags;
            if (scenario.startsWith("ai")) {
               aiUpdate.invoke(forklift);
            } else {
               forkliftTick.invoke(forklift);
            }
            forkMotionRows.add(new Object[]{scenario, tick, forkBefore, pitch,
               scenario.startsWith("input") ? flags : 0, forklift.fork()});
         }
         if (driver != null) driver.discard();
         forklift.discard();
      }
      tableBits("oracle", "transport_forklift_motion",
         "scenario tick fork_in_bits pitch_bits flags fork_out_bits", forkMotionRows);

      Method cargoCell = findMethod(Forklift.class, "cargoCell");
      cargoCell.setAccessible(true);
      float[] forks = {0.0f, 0.5f, 1.0f};
      float[] yaws = {0.0f, 90.0f, 180.0f, 270.0f, 37.5f};
      for (float forkValue : forks) {
         for (float yaw : yaws) {
            Forklift forklift = (Forklift)type("forklift").create(level);
            forklift.setPos(0.5, groundY + 1.0, 0.5);
            forklift.setYRot(yaw);
            forklift.devSet(forkValue, Blocks.AIR.defaultBlockState());
            BlockPos cell = (BlockPos)cargoCell.invoke(forklift);
            forkCellRows.add(new Object[]{forkValue, yaw, cell.getX(), cell.getY(), cell.getZ()});
            forklift.discard();
         }
      }
      tableBits("oracle", "transport_forklift_cell",
         "fork_bits yaw_bits cell_x cell_y cell_z", forkCellRows);

      Block stationBlock = transportBlock("indcomplex:charging_station");
      BlockPos stationPos = new BlockPos(1, groundY + 1, 1);
      Method chargeStep = findMethod(KartEntity.class, "chargeStep");
      chargeStep.setAccessible(true);
      float[] fuelValues = {0.0f, 50.0f, 99.5f, 99.995f};
      try {
         for (String kartId : new String[]{"electric_kart"}) {
            for (float fuelValue : fuelValues) {
               for (int flagsIndex = 0; flagsIndex < 2; flagsIndex++) {
                  boolean burning = flagsIndex == 1;
                  for (int stationIndex = 0; stationIndex < 2; stationIndex++) {
                     boolean hasStation = stationIndex == 1;
                     if (stationBlock != null) {
                        level.setBlock(stationPos, hasStation ? stationBlock.defaultBlockState()
                           : Blocks.AIR.defaultBlockState(), 2);
                     }
                     for (int driverIndex = 0; driverIndex < 2; driverIndex++) {
                        boolean hasDriver = driverIndex == 1;
                        KartEntity kart = (KartEntity)type(kartId).create(level);
                        kart.setPos(0.5, groundY + 1.0, 0.5);
                        kart.setFuel(fuelValue);
                        if (burning) kart.setFlag(64, true);
                        level.addFreshEntity(kart);
                        Probe driver = hasDriver ? attachProbe(level, kart) : null;
                        float fuelIn = kart.fuel();
                        if (driver != null) driver.notes.clear();
                        boolean ran = (Boolean)chargeStep.invoke(kart);
                        String msg = driver == null ? "" : String.join("|", driver.notes);
                        kartRows.add(new Object[]{kartId, fuelValue, burning ? 1 : 0,
                           hasStation ? 1 : 0, hasDriver ? 1 : 0, fuelIn, ran ? 1 : 0,
                           kart.fuel(), msg});
                        if (driver != null) driver.discard();
                        kart.discard();
                     }
                  }
               }
            }
         }
      } finally {
         if (stationBlock != null) level.setBlock(stationPos, Blocks.AIR.defaultBlockState(), 2);
      }
      tableBits("oracle", "transport_kart",
         "vehicle fuel_bits burning station driver fuel_in_bits ran fuel_out_bits msg", kartRows);

      Field burnTicksField = findField(VehicleBase.class, "burnTicks");
      burnTicksField.setAccessible(true);
      String[] hurtScenarios = {"generic", "fall", "player", "creative", "bullet",
         "burning_player", "burning_creative"};
      String[] hurtVehicles = {"pickup_truck", "tank"};
      float[] hurtAmounts = {5.0f, 100.0f};
      for (String vehicleId : hurtVehicles) {
         for (String scenario : hurtScenarios) {
            for (float amount : hurtAmounts) {
               for (int healthIndex = 0; healthIndex < 2; healthIndex++) {
                  boolean lowHealth = healthIndex == 1;
                  for (int dmgIndex = 0; dmgIndex < 2; dmgIndex++) {
                     int initialDmg = dmgIndex == 1 ? 4 : 0;
                     for (long seed : new long[]{1L, 2L}) {
                        VehicleBase v = (VehicleBase)type(vehicleId).create(level);
                        v.setPos(0.5, groundY + 1.0, 0.5);
                        float maxHealth = v.maxHealth();
                        v.setHealth(lowHealth ? maxHealth * 0.2f : maxHealth);
                        v.setDmg(initialDmg);
                        boolean burningIn = scenario.startsWith("burning");
                        if (burningIn) v.setFlag(64, true);
                        Probe attacker = new Probe(level, "hurt_attacker_" + scenario + seed);
                        attacker.setPos(1.5, groundY + 1.0, 1.5);
                        boolean creative = scenario.equals("creative") || scenario.equals("burning_creative");
                        attacker.getAbilities().instabuild = creative;
                        boolean isBullet = scenario.equals("bullet");
                        DamageSource source = switch (scenario) {
                           case "fall" -> level.damageSources().fall();
                           case "generic", "burning_player" -> level.damageSources().generic();
                           case "bullet" -> DamageTypes.bullet(level, attacker, attacker);
                           default -> level.damageSources().playerAttack(attacker);
                        };
                        if (scenario.equals("burning_player")) {
                           // non-creative player attack while burning
                           source = level.damageSources().playerAttack(attacker);
                        }
                        Vec3 srcPos = source.getSourcePosition();
                        boolean hasSource = srcPos != null;
                        double relX = 0.0, relY = 0.0, relZ = 0.0;
                        if (hasSource) {
                           relX = srcPos.x - v.getX();
                           relY = srcPos.y - v.getY();
                           relZ = srcPos.z - v.getZ();
                        }
                        Probe listener = attachProbe(level, v);
                        transportSeedRandom(v, seed);
                        listener.notes.clear();
                        float healthIn = v.health();
                        int dmgIn = v.dmg();
                        boolean accepted = v.hurt(source, amount);
                        int burnTicks = burnTicksField.getInt(v);
                        hurtRows.add(new Object[]{vehicleId, scenario, amount, healthIn, dmgIn,
                           burningIn ? 1 : 0, scenario.equals("fall") ? 1 : 0, creative ? 1 : 0,
                           isBullet ? 1 : 0, seed, hasSource ? 1 : 0, relX, relY, relZ,
                           accepted ? 1 : 0, v.health(), v.dmg(), v.flags(), burnTicks,
                           v.isRemoved() ? 1 : 0, String.join("|", listener.notes)});
                        listener.discard();
                        v.discard();
                     }
                  }
               }
            }
         }
      }
      tableBits("oracle", "transport_hurt",
         "vehicle scenario amount_bits health_before_bits dmg_in burning_in invulnerable creative "
            + "tank_bullet seed has_source rel_x_bits rel_y_bits rel_z_bits accepted health_out_bits "
            + "dmg_out flags_out burn_ticks removed msg", hurtRows);
   }

   static double probeBits(int highWord, int lowWord, boolean negative) {
      long bits = ((long)highWord << 32) | (lowWord & 0xffffffffL);
      if (negative) bits |= Long.MIN_VALUE;
      return Double.longBitsToDouble(bits);
   }

   static void addTrigRows(List<Object[]> rows, double x) {
      long bx = dbits(x);
      rows.add(new Object[]{"sin", bx, 0L, dbits(Math.sin(x))});
      rows.add(new Object[]{"cos", bx, 0L, dbits(Math.cos(x))});
      rows.add(new Object[]{"tan", bx, 0L, dbits(Math.tan(x))});
   }

   static void addUnaryRow(List<Object[]> rows, String fn, double x) {
      double out = switch (fn) {
         case "atan" -> Math.atan(x);
         case "asin" -> Math.asin(x);
         case "acos" -> Math.acos(x);
         case "sqrt" -> Math.sqrt(x);
         case "exp" -> Math.exp(x);
         default -> Math.log(x);
      };
      rows.add(new Object[]{fn, dbits(x), 0L, dbits(out)});
   }

   static void addBinaryRow(List<Object[]> rows, String fn, double a, double b) {
      double out = fn.equals("atan2") ? Math.atan2(a, b) : fn.equals("hypot") ? Math.hypot(a, b) : Math.pow(a, b);
      rows.add(new Object[]{fn, dbits(a), dbits(b), dbits(out)});
   }

   void writeMath() throws Exception {
      double[] edges = {
         0.0, -0.0, 1.0, -1.0, 2.0, -2.0, 0.5, -0.5, Math.PI, -Math.PI, Math.PI / 2.0, -Math.PI / 2.0,
         Math.PI / 4.0, -Math.PI / 4.0, Math.E, 0.25, -0.25, 1.5, -1.5, 0.49999999999999994,
         Math.nextUp(0.49999999999999994), 2.356194490192345, 1.5707963267948966, 3.141592653589793,
         1.0e-10, -1.0e-10, 1.0e10, -1.0e10, 1.0e-300, 1.0e300, 123456.789, -123456.789,
         Double.MIN_VALUE, -Double.MIN_VALUE, Double.MIN_NORMAL, -Double.MIN_NORMAL,
         Double.MAX_VALUE, -Double.MAX_VALUE, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
         Double.NaN, Double.longBitsToDouble(0xfff8000000000000L),
         Double.longBitsToDouble(0x7ff8000000000001L), Double.longBitsToDouble(0x7ff0000000000001L),
         0x1.0p-1022, 0x1.0p1023, -0x1.0p1023, 1.0e-9, -1.0e-9, 0.01, -0.01, 10.0, -10.0
      };
      double[] yEdges = {
         0.0, -0.0, 1.0, -1.0, 2.0, -2.0, 0.5, -0.5, 3.0, -3.0, Math.PI, -Math.PI,
         Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN,
         Double.longBitsToDouble(0xfff8000000000000L), Double.MIN_VALUE, Double.MAX_VALUE, 1.0e-300, 1.0e300
      };
      List<Object[]> rows = new ArrayList<>();
      for (double x : edges) {
         long bx = dbits(x);
         rows.add(new Object[]{"sin", bx, 0L, dbits(Math.sin(x))});
         rows.add(new Object[]{"cos", bx, 0L, dbits(Math.cos(x))});
         rows.add(new Object[]{"tan", bx, 0L, dbits(Math.tan(x))});
         rows.add(new Object[]{"atan", bx, 0L, dbits(Math.atan(x))});
         rows.add(new Object[]{"asin", bx, 0L, dbits(Math.asin(x))});
         rows.add(new Object[]{"acos", bx, 0L, dbits(Math.acos(x))});
         rows.add(new Object[]{"sqrt", bx, 0L, dbits(Math.sqrt(x))});
         rows.add(new Object[]{"exp", bx, 0L, dbits(Math.exp(x))});
         rows.add(new Object[]{"log", bx, 0L, dbits(Math.log(x))});
      }
      for (double y : yEdges) {
         for (double x : edges) {
            long by = dbits(y);
            long bx = dbits(x);
            rows.add(new Object[]{"atan2", by, bx, dbits(Math.atan2(y, x))});
            rows.add(new Object[]{"hypot", bx, by, dbits(Math.hypot(x, y))});
            rows.add(new Object[]{"pow2", bx, by, dbits(Math.pow(x, y))});
         }
      }

      // Directed trig samples: quadrants, pi/2 and pi/4 boundaries, range-reduction
      // thresholds, NPIO2 hardware cases, tiny/subnormal, huge, signed zero, NaN and infinities.
      List<Double> trig = new ArrayList<>();
      double[] angles = {Math.PI / 4.0, Math.PI / 2.0, Math.PI, 3.0 * Math.PI / 2.0, 2.0 * Math.PI,
         3.0 * Math.PI / 4.0, Math.PI / 3.0, 2.0 * Math.PI / 3.0, 5.0 * Math.PI / 4.0, 7.0 * Math.PI / 4.0};
      for (double a : angles) {
         trig.add(a);
         trig.add(-a);
         trig.add(Math.nextUp(a));
         trig.add(Math.nextDown(a));
         trig.add(-Math.nextUp(a));
         trig.add(-Math.nextDown(a));
      }
      double[] trigConstants = {0.0, -0.0, Double.MIN_VALUE, -Double.MIN_VALUE, Double.MIN_NORMAL,
         -Double.MIN_NORMAL, 1.0e-300, -1.0e-300, 1.0e-20, -1.0e-20, 1.0e-9, -1.0e-9, 0.1, -0.1,
         0.5, -0.5, 0.7853981633974483, -0.7853981633974483, 1.0, -1.0, 2.356194490192345,
         -2.356194490192345, 1.0e6, -1.0e6, 1.0e10, -1.0e10, 1.0e20, -1.0e20, 1.0e100,
         -1.0e100, 1.0e300, -1.0e300, Double.MAX_VALUE, -Double.MAX_VALUE,
         Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN,
         Double.longBitsToDouble(0xfff8000000000000L), Double.longBitsToDouble(0x7ff8000000000001L),
         Double.longBitsToDouble(0x7ff0000000000001L)};
      for (double v : trigConstants) trig.add(v);
      int[] trigHighWords = {0x3e300000, 0x3fd33333, 0x3fe59428, 0x3fe921fb, 0x3ff921fb, 0x4002d97c,
         0x400921fb, 0x4012d97c, 0x404921fb, 0x413921fb, 0x44100000, 0x7fefffff, 0x7ff00000};
      int[] lowWords = {0, 1, 0xffffffff};
      for (int highWord : trigHighWords) {
         for (int delta = -1; delta <= 1; delta++) {
            for (int lowWord : lowWords) {
               double value = probeBits(highWord + delta, lowWord, false);
               trig.add(value);
               trig.add(-value);
            }
         }
      }
      int[] npioHigh = {0x3FF921FB, 0x400921FB, 0x4012D97C, 0x401921FB, 0x401F6A7A, 0x4022D97C,
         0x4025FDBB, 0x402921FB, 0x402C463A, 0x402F6A7A, 0x4031475C, 0x4032D97C, 0x40346B9C,
         0x4035FDBB, 0x40378FDB, 0x403921FB, 0x403AB41B, 0x403C463A, 0x403DD85A, 0x403F6A7A,
         0x40407E4C, 0x4041475C, 0x4042106C, 0x4042D97C, 0x4043A28C, 0x40446B9C, 0x404534AC,
         0x4045FDBB, 0x4046C6CB, 0x40478FDB, 0x404858EB, 0x404921FB};
      for (int highWord : npioHigh) {
         double value = probeBits(highWord, 0, false);
         trig.add(value);
         trig.add(-value);
      }
      for (double x : trig) addTrigRows(rows, x);

      Random r = new Random(0x5EEDC0DEL);
      for (int i = 0; i < 700; i++) {
         double x = i % 5 == 0 ? (r.nextDouble() * 2.0 - 1.0) * Math.PI * 8.0 : randomDouble(r, i);
         long bx = dbits(x);
         rows.add(new Object[]{"sin", bx, 0L, dbits(Math.sin(x))});
         rows.add(new Object[]{"cos", bx, 0L, dbits(Math.cos(x))});
         double y = i % 7 == 0 ? Math.scalb(1.0, r.nextInt(200) - 100) : randomDouble(r, i + 3);
         rows.add(new Object[]{"atan2", dbits(y), bx, dbits(Math.atan2(y, x))});
      }
      for (int i = 0; i < 400; i++) {
         double x = randomPowBase(r, i);
         double y = randomPowExp(r, i);
         rows.add(new Object[]{"pow2", dbits(x), dbits(y), dbits(Math.pow(x, y))});
         double z = randomDouble(r, i + 5);
         rows.add(new Object[]{"hypot", dbits(x), dbits(z), dbits(Math.hypot(x, z))});
      }
      for (int i = 0; i < 260; i++) {
         double x = randomDouble(r, i + 1);
         long bx = dbits(x);
         rows.add(new Object[]{"tan", bx, 0L, dbits(Math.tan(x))});
         rows.add(new Object[]{"atan", bx, 0L, dbits(Math.atan(x))});
         rows.add(new Object[]{"asin", bx, 0L, dbits(Math.asin(x))});
         rows.add(new Object[]{"acos", bx, 0L, dbits(Math.acos(x))});
         rows.add(new Object[]{"sqrt", bx, 0L, dbits(Math.sqrt(x))});
         rows.add(new Object[]{"exp", bx, 0L, dbits(Math.exp(x))});
         rows.add(new Object[]{"log", bx, 0L, dbits(Math.log(x))});
      }

      // Directed probes for each fdlibm routine's special-value and reduction branches.
      List<Double> probe = new ArrayList<>();
      int[] unaryHigh = {0x3c600000, 0x3e200000, 0x3e400000, 0x3fdc0000, 0x3fe00000, 0x3fe60000,
         0x3fef3333, 0x3ff00000, 0x3ff30000, 0x3ff921fb, 0x40038000, 0x400921fb, 0x40862e42,
         0x4090cc00, 0x413921fb, 0x44100000, 0x7fefffff, 0x7ff00000};
      for (int highWord : unaryHigh) {
         for (int delta = -1; delta <= 1; delta++) {
            for (int lowWord : lowWords) {
               double v = probeBits(highWord + delta, lowWord, false);
               probe.add(v);
               probe.add(-v);
            }
         }
      }
      double[] specialProbes = {0.0, -0.0, Double.MIN_VALUE, -Double.MIN_VALUE, Double.MIN_NORMAL,
         -Double.MIN_NORMAL, Double.MAX_VALUE, -Double.MAX_VALUE, Double.POSITIVE_INFINITY,
         Double.NEGATIVE_INFINITY, Double.NaN, Double.longBitsToDouble(0xfff8000000000000L),
         Double.longBitsToDouble(0x7ff8000000000001L), Double.longBitsToDouble(0x7ff0000000000001L),
         Math.sqrt(2.0), Math.nextUp(Math.sqrt(2.0)), Math.nextDown(Math.sqrt(2.0)),
         1.0 - 1.1102230246251565e-16, 1.0 + 2.220446049250313e-16,
         0.34657359027997264, -0.34657359027997264, 0.34657359027997264 / 2.0,
         1.0397207708399179, -1.0397207708399179, 709.782712893384, -745.1332191019411,
         9007199254740992.0, -9007199254740992.0, 2147485696.0, -2147485696.0,
         3.2733937296446915e150, 3.054936363499605e-151, 2.2250738585072014e-308};
      for (double v : specialProbes) probe.add(v);
      for (double x : probe) {
         addUnaryRow(rows, "atan", x);
         addUnaryRow(rows, "asin", x);
         addUnaryRow(rows, "acos", x);
         addUnaryRow(rows, "sqrt", x);
         addUnaryRow(rows, "exp", x);
         addUnaryRow(rows, "log", x);
      }
      double[] powBases = {0.0, -0.0, 1.0, -1.0, 2.0, -2.0, 4.0, 0.5, -0.5, 1.0e-300, -1.0e-300,
         1.0e300, -1.0e300, Double.MAX_VALUE, -Double.MAX_VALUE, Double.MIN_VALUE, Double.MIN_NORMAL,
         0.9999995231628418, 1.0000009536743162, Math.nextUp(1.0), Math.nextDown(1.0),
         Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN,
         Double.longBitsToDouble(0x7ff8000000000001L)};
      double[] powExponents = {0.0, -0.0, 1.0, -1.0, 2.0, -2.0, 0.5, -0.5, 3.0, -3.0, 4.0,
         0.3333333333333333, -0.3333333333333333, 2147485696.0, -2147485696.0, 9007199254740992.0,
         1.0e10, -1.0e10, 1000.0, -1000.0, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
         Double.NaN, Double.longBitsToDouble(0xfff8000000000000L)};
      for (double base : powBases) {
         for (double exponent : powExponents) addBinaryRow(rows, "pow2", base, exponent);
      }
      double[] hypotProbes = {0.0, -0.0, 1.0, -1.0, 2.0, -2.0, 3.0, 1.0e-300, 1.0e-151,
         1.0e150, 3.2733937296446915e150, 3.054936363499605e-151, 2.2250738585072014e-308,
         Double.MIN_VALUE, Double.MAX_VALUE, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
         Double.NaN, Double.longBitsToDouble(0xfff8000000000000L)};
      for (double a : hypotProbes) {
         for (double b : hypotProbes) addBinaryRow(rows, "hypot", a, b);
      }
      tableBits("oracle", "move_math", "fn a_bits b_bits out_bits", rows);

      List<Object[]> f32Rows = new ArrayList<>();
      Field sinTable = Mth.class.getDeclaredField("SIN");
      sinTable.setAccessible(true);
      float[] table = (float[])sinTable.get(null);
      for (int block = 0; block < table.length; block += 256) {
         long hash = 0L;
         for (int i = 0; i < 256; i++) hash += mix(i, fbits(table[block + i]));
         f32Rows.add(new Object[]{"table", (long)block, hash});
      }
      float[] fEdges = {
         0.0f, -0.0f, 1.0f, -1.0f, 90.0f, -90.0f, 180.0f, -180.0f, 360.0f, -360.0f, 45.0f, -45.0f,
         1234.5f, -1.0e5f, Float.MIN_VALUE, -Float.MIN_VALUE, Float.MIN_NORMAL, -Float.MIN_NORMAL,
         Float.MAX_VALUE, -Float.MAX_VALUE, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
         Float.NaN, Float.intBitsToFloat(0xffc00000), 10430.378f, 16384.0f, 0.000095874f
      };
      for (float f : fEdges) {
         long b = fbits(f);
         f32Rows.add(new Object[]{"sin", b, fbits(Mth.sin(f))});
         f32Rows.add(new Object[]{"cos", b, fbits(Mth.cos(f))});
      }
      Random fr = new Random(0xF32C0DEL);
      for (int i = 0; i < 1500; i++) {
         float f = randomFloat(fr, i);
         long b = fbits(f);
         f32Rows.add(new Object[]{"sin", b, fbits(Mth.sin(f))});
         f32Rows.add(new Object[]{"cos", b, fbits(Mth.cos(f))});
      }
      tableBits("oracle", "move_math_f32", "fn a_bits out_bits", f32Rows);
   }

   void run(ServerLevel level) throws Throwable {
      Files.createDirectories(OUT_ORACLE);
      Files.createDirectories(OUT_MOVE);
      for (String name : new String[]{"move_runs.tsv", "move_sweep.tsv", "move_crash.tsv", "move_math.tsv", "move_math_f32.tsv",
            "move_heli.tsv", "move_jet.tsv", "move_plane.tsv", "move_ship.tsv", "move_train_track.tsv",
            "move_train_at.tsv", "move_train_radius.tsv", "move_train_limits.tsv", "move_train_pose.tsv",
            "move_train_sim.tsv", "transport_profiles.tsv", "transport_seats.tsv",
            "transport_jerrycan.tsv", "transport_pump.tsv", "transport_keys.tsv",
            "transport_locks.tsv", "transport_pack.tsv", "transport_hotwire.tsv",
            "transport_breakin.tsv", "transport_breakin_chance.tsv", "transport_wrench.tsv",
            "transport_plate.tsv", "transport_damage.tsv", "transport_forklift.tsv",
            "transport_forklift_motion.tsv", "transport_forklift_cell.tsv", "transport_kart.tsv",
            "transport_hurt.tsv", "transport_traffic_kinds.tsv", "transport_traffic_parts.tsv",
            "transport_traffic_pick.tsv", "transport_traffic_route_input.tsv",
            "transport_traffic_route.tsv", "transport_traffic_tag.tsv", "transport_traffic_cruise.tsv",
            "transport_traffic_place.tsv", "transport_traffic_free.tsv", "transport_traffic_supply.tsv",
            "transport_traffic_convoy.tsv", "transport_traffic_atan2.tsv",
            "transport_traffic_puppet.tsv", "transport_traffic_hurt.tsv",
            "transport_traffic_convoy_hurt.tsv", "transport_ship_specs.tsv",
            "transport_ship_repair.tsv", "transport_ship_hurt.tsv", "transport_ship_deck.tsv",
            "transport_shipping_math.tsv", "transport_shipping_opt.tsv",
            "transport_shipping_options_input.tsv", "transport_shipping_options.tsv",
            "transport_travel.tsv", "transport_freight.tsv", "transport_docks.tsv",
            "transport_rail_polyline_input.tsv", "transport_rail_polyline.tsv",
            "transport_profile_ground.tsv", "transport_profile.tsv",
            "transport_timetable_ensure.tsv", "transport_timetable_next.tsv",
            "transport_timetable_clock.tsv", "transport_timetable_dep.tsv",
            "transport_timetable_simrun.tsv", "transport_aviation_lots.tsv",
            "transport_aviation_prices.tsv", "transport_aviation_ap.tsv",
            "transport_aviation_weight.tsv", "transport_aviation_joins.tsv",
            "transport_civil_plane.tsv", "transport_flight_tick.tsv",
            "transport_drone_types.tsv", "transport_drone_battery.tsv"}) {
         Files.deleteIfExists(OUT_ORACLE.resolve(name));
      }
      int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0);
      writeVehicleTables(level);
      writeTransportTables(level);
      writeCrash(level);
      writeRuns(level, groundY);
      writeRides(level, groundY);
      writeSweep(level, groundY);
      writeHeliRuns(level, groundY);
      writeFighterRuns(level, groundY);
      writePlaneRuns(level, groundY);
      writeShipRuns(level, groundY);
      writeTrainRuns(level);
      writeDroneRuns(level, groundY);
      writeMath();
      writeTransportFuel(level);
      writeTransportOwnership(level, groundY);
      writeTransportRepair(level, groundY);
      writeTransportExtra(level, groundY);
      writeTraffic(level);
      writeShipping(level);
      writeRail(level);
      writeAviation(level);
   }

   static Route trafficRoute(int scenario) {
      Route r = new Route();
      List<double[]> pts = trafficRoutePoints(scenario);
      for (double[] p : pts) r.add(p[0], p[1], p[2], (byte)((int)p[3]));
      return r;
   }

   static List<double[]> trafficRoutePoints(int scenario) {
      List<double[]> pts = new ArrayList<>();
      if (scenario == 0) {
         pts.add(new double[]{0, 64, 0, 0});
         pts.add(new double[]{30, 64, 0, 0});
         pts.add(new double[]{60, 64.5, 0, 1});
         pts.add(new double[]{90, 64.5, 0, 2});
         pts.add(new double[]{120, 65, 0, 0});
      } else if (scenario == 1) {
         for (int i = 0; i <= 12; i++) {
            double a = Math.toRadians(i * 15.0);
            int fl = ((i / 3) % 2 == 0 ? 1 : 0) | (i % 4 == 0 ? 2 : 0);
            pts.add(new double[]{40.0 * Math.sin(a), 64.0 + i * 0.15, 40.0 * (1.0 - Math.cos(a)), fl});
         }
         for (int j = 1; j <= 4; j++) {
            int fl = (j % 2 == 0 ? 1 : 0) | (j == 3 ? 2 : 0);
            pts.add(new double[]{0, 64.0 + 12 * 0.15 + j * 0.4, 80.0 + j * 10.0, fl});
         }
      } else if (scenario == 2) {
         double[][] raw = {
            {0, 64, 0, 0}, {5, 64, 0, 0}, {5.1, 64, 0, 1}, {10, 64, 5, 1},
            {12, 64, 10, 2}, {8, 64, 14, 0}, {2, 64, 12, 1}, {0, 64, 8, 0},
            {1, 64, 4, 0}, {6, 64, 2, 2}, {14, 64, 0, 0}, {22, 64, 4, 1},
            {28, 64, 12, 0}, {30, 64, 22, 0}, {30, 64, 32, 0}, {24, 64, 40, 0},
            {16, 64, 44, 1}, {8, 64, 44, 0}, {0, 64, 48, 0}, {0, 64, 70, 1},
            {0, 64, 95, 0}, {0, 64, 120, 2}
         };
         for (double[] p : raw) pts.add(p);
      } else if (scenario == 3) {
         pts.add(new double[]{10, 64, 10, 0});
      } else if (scenario == 4) {
         // empty route
      } else if (scenario == 5) {
         for (int i = 0; i <= 14; i++) {
            double x = 8.0 * Math.sin(i * 0.7);
            double y = 64.0 + (i >= 8 ? 8.0 : 0.0) + i * 0.1;
            double z = i * 9.0;
            int fl = (i >= 5 && i <= 9 ? 1 : 0) | (i % 3 == 0 ? 2 : 0);
            pts.add(new double[]{x, y, z, fl});
            if (i == 4) pts.add(new double[]{x + 0.2, y + 10.0, z + 0.1, 0});
         }
      }
      return pts;
   }

   static void setField(Object target, String name, Object value) throws Exception {
      Field f = findField(target.getClass(), name);
      if (f == null) throw new NoSuchFieldException(name + " on " + target.getClass());
      f.setAccessible(true);
      f.set(target, value);
   }

   static Object getField(Object target, String name) throws Exception {
      Field f = findField(target.getClass(), name);
      if (f == null) throw new NoSuchFieldException(name + " on " + target.getClass());
      f.setAccessible(true);
      return f.get(target);
   }

   static int flagsOf(TrafficVehicle v) {
      int f = 0;
      if (v.flag(1)) f |= 1;
      if (v.flag(2)) f |= 2;
      if (v.flag(4)) f |= 4;
      if (v.flag(8)) f |= 8;
      if (v.flag(16)) f |= 16;
      return f;
   }

   static TrafficVehicle trafficVehicle(ServerLevel level, int kind, Route rt, double s) throws Exception {
      TrafficVehicle v = new TrafficVehicle((EntityType<?>)Traffic.TYPES[kind].get(), level, kind);
      setField(v, "route", rt);
      setField(v, "s", s);
      return v;
   }

   int[] trafficColors(boolean bus) throws Exception {
      Class<?> manager = Class.forName("net.indcomplex.traffic.TrafficManager");
      Field f = findField(manager, bus ? "BUS_COLORS" : "COLORS");
      f.setAccessible(true);
      return (int[])f.get(null);
   }

   void writeTraffic(ServerLevel level) throws Exception {
      List<Object[]> kindRows = new ArrayList<>();
      List<Object[]> partRows = new ArrayList<>();
      for (int k = 0; k < 8; k++) {
         float ew = Math.min(2.6F, Math.max(2.0F, Kinds.WID[k]));
         kindRows.add(new Object[]{k, Kinds.ID[k], Kinds.NAME[k], Kinds.LEN[k], Kinds.WID[k], Kinds.HGT[k],
            Kinds.HP[k], Kinds.SPEED[k], Kinds.WHEEL[k], Kinds.military(k) ? 1 : 0, ew, Kinds.HGT[k]});
         float[] off = Kinds.partOffsets(k);
         for (int i = 0; i < off.length; i++) partRows.add(new Object[]{k, i, off[i]});
      }
      tableBits("oracle", "transport_traffic_kinds",
         "kind id name len wid hgt hp speed wheel military entity_width entity_height", kindRows);
      tableBits("oracle", "transport_traffic_parts", "kind index off", partRows);

      List<Object[]> pickRows = new ArrayList<>();
      int[] colors = trafficColors(false);
      int[] busColors = trafficColors(true);
      for (int seed = 0; seed < 40; seed++) {
         for (int highway = 0; highway <= 1; highway++) {
            Random rng = new Random(seed);
            int kind = Kinds.pick(rng, highway != 0);
            int col = kind == 5 ? busColors[rng.nextInt(busColors.length)]
               : (kind != 4 && kind != 3 ? colors[rng.nextInt(colors.length)]
                  : colors[2 + rng.nextInt(4)]);
            pickRows.add(new Object[]{seed, highway, 0, -1, kind, col});
         }
      }
      for (int seed = 0; seed < 3; seed++) {
         for (int force = 0; force < 8; force++) {
            Random rng = new Random(seed * 97 + force);
            int kind = force;
            int col = kind == 5 ? busColors[rng.nextInt(busColors.length)]
               : (kind != 4 && kind != 3 ? colors[rng.nextInt(colors.length)]
                  : colors[2 + rng.nextInt(4)]);
            pickRows.add(new Object[]{seed * 97 + force, seed, 1, force, kind, col});
         }
      }
      table("oracle", "transport_traffic_pick", "seed highway mode force kind color", pickRows);

      List<Object[]> inputRows = new ArrayList<>();
      List<Object[]> queryRows = new ArrayList<>();
      List<Object[]> tagRows = new ArrayList<>();
      for (int scenario = 0; scenario < 6; scenario++) {
         List<double[]> pts = trafficRoutePoints(scenario);
         for (int i = 0; i < pts.size(); i++) {
            double[] p = pts.get(i);
            inputRows.add(new Object[]{"s" + scenario, i, p[0], p[1], p[2], (int)p[3]});
         }
         Route rt = trafficRoute(scenario);
         int[] tags = rt.toTag().getAsIntArray();
         Route fromTag = Route.fromTag(tags);
         for (int i = 0; i < tags.length; i++) tagRows.add(new Object[]{"s" + scenario, i, tags[i]});
         serializeRouteQueries(java.util.List.of("s" + scenario), rt, queryRows);
         if (rt.n > 0) {
            serializeRouteQueries(java.util.List.of("tag_s" + scenario), fromTag, queryRows);
         }
      }
      tableBits("oracle", "transport_traffic_route_input",
         "scenario idx x y z flags", inputRows);
      tableBits("oracle", "transport_traffic_route",
         "scenario query s x y z yaw bend flag bridge tail_n tail_len "
            + "tail_first_x tail_first_y tail_first_z tail_last_x tail_last_y tail_last_z",
         queryRows);
      table("oracle", "transport_traffic_tag", "scenario idx value", tagRows);

      List<Object[]> cruiseRows = new ArrayList<>();
      int[] cruiseRoutes = {0, 1, 2, 5};
      double[] persons = {0.92, 1.0};
      for (int ri : cruiseRoutes) {
         Route rt = trafficRoute(ri);
         double[] ss = {0.0, rt.len * 0.25, rt.len * 0.5, Math.max(0.0, rt.len - 5.0)};
         for (int kind = 0; kind < 8; kind++) {
            for (double personal : persons) {
               for (double s : ss) {
                  TrafficVehicle v = trafficVehicle(level, kind, rt, s);
                  setField(v, "personal", personal);
                  setField(v, "lane", 1.15);
                  Method cruise = findMethod(TrafficVehicle.class, "cruise");
                  cruise.setAccessible(true);
                  Object value = cruise.invoke(v);
                  cruiseRows.add(new Object[]{ri, kind, personal, 1.15, s, value});
               }
            }
         }
      }
      tableBits("oracle", "transport_traffic_cruise",
         "route kind personal lane s cruise", cruiseRows);

      List<Object[]> placeRows = new ArrayList<>();
      double nan = Double.NaN;
      for (int ri = 0; ri < 6; ri++) {
         Route rt = trafficRoute(ri);
         double[] ss = {0.0, rt.len * 0.4, rt.len * 0.75, rt.len};
         for (int first = 0; first <= 1; first++) {
            for (double s : ss) {
               for (double lane : new double[]{1.15, -1.0}) {
                  if (first == 1) {
                     TrafficVehicle v = trafficVehicle(level, 0, rt, s);
                     setField(v, "lane", lane);
                     setField(v, "y0", nan);
                     Method place = findMethod(TrafficVehicle.class, "place", boolean.class);
                     place.setAccessible(true);
                     place.invoke(v, true);
                     placeRows.add(new Object[]{ri, first, s, lane, nan, 0.0, v.getX(), v.getY(), v.getZ(),
                        v.getYRot(), getField(v, "y0")});
                  } else {
                     double[] y0s = {nan, 62.0, 72.0};
                     float[] yaws = {0.0F, 175.0F, -170.0F};
                     for (int ci = 0; ci < 3; ci++) {
                        double y0 = y0s[ci];
                        float yaw0 = yaws[ci];
                        TrafficVehicle v = trafficVehicle(level, 0, rt, s);
                        setField(v, "lane", lane);
                        setField(v, "y0", y0);
                        v.setYRot(yaw0);
                        Method place = findMethod(TrafficVehicle.class, "place", boolean.class);
                        place.setAccessible(true);
                        place.invoke(v, false);
                        placeRows.add(new Object[]{ri, first, s, lane, y0, (double)yaw0, v.getX(), v.getY(),
                           v.getZ(), v.getYRot(), getField(v, "y0")});
                     }
                  }
               }
            }
         }
      }
      tableBits("oracle", "transport_traffic_place",
         "route first s lane y0_in start_yaw x y z yaw y0_out", placeRows);

      List<Object[]> freeRows = new ArrayList<>();
      int[] freeRoutes = {0, 1, 2, 5};
      int[] freeKinds = {0, 1, 4, 6};
      double[] freeSpeeds = {0.0, 0.5, 8.0};
      double[] freeGaps = {1.0, 5.0, 30.0, 91.0};
      int rowIndex = 0;
      for (int ri : freeRoutes) {
         Route rt = trafficRoute(ri);
         for (int kind : freeKinds) {
            for (double speed : freeSpeeds) {
               for (double gap : freeGaps) {
                  double s = rowIndex % 4 == 0 ? Math.max(0.0, rt.len - 30.0 + 0.5)
                     : (rowIndex % 4 == 1 ? 4.0 : (rowIndex % 4 == 2 ? 20.0 : rt.len * 0.3));
                  boolean living = rowIndex % 2 == 0;
                  int blocked = rowIndex % 7 == 0 ? 30 : (rowIndex % 11 == 0 ? 31 : 0);
                  int flee = rowIndex % 9 == 0 ? 5 : 0;
                  int hornCd = rowIndex % 5 == 0 ? 10 : 0;
                  double personal = rowIndex % 3 == 0 ? 0.92 : 1.0;
                  double lane = rowIndex % 2 == 0 ? 1.15 : -0.8;
                  double y0 = rowIndex % 6 == 0 ? 62.0 : nan;
                  TrafficVehicle v = trafficVehicle(level, kind, rt, s);
                  v.setYRot(rowIndex % 4 == 0 ? 170.0F : 10.0F);
                  setField(v, "speed", speed);
                  setField(v, "gap", gap);
                  setField(v, "gapIsLiving", living);
                  setField(v, "blocked", blocked);
                  setField(v, "fleeTicks", flee);
                  setField(v, "hornCd", hornCd);
                  setField(v, "personal", personal);
                  setField(v, "lane", lane);
                  setField(v, "y0", y0);
                  setField(v, "age", 1);
                  Method free = findMethod(TrafficVehicle.class, "freeTick", ServerLevel.class);
                  free.setAccessible(true);
                  free.invoke(v, level);
                  freeRows.add(new Object[]{ri, kind, s, speed, gap, living ? 1 : 0, blocked, flee,
                     hornCd, personal, lane, y0, rowIndex % 4 == 0 ? 170.0 : 10.0,
                     getField(v, "speed"), getField(v, "s"), getField(v, "blocked"), flagsOf(v),
                     getField(v, "fleeTicks"), getField(v, "hornCd"), getField(v, "y0"),
                     v.getX(), v.getY(), v.getZ(), v.getYRot()});
                  rowIndex++;
               }
            }
         }
      }
      tableBits("oracle", "transport_traffic_free",
         "route kind s speed gap gap_living blocked flee horn_cd personal lane y0 yaw0 "
            + "out_speed out_s out_blocked out_flags out_flee out_horn_cd out_y0 x y z yaw",
         freeRows);

      List<Object[]> supplyRows = new ArrayList<>();
      double[] initials = {0.0, 0.2, 0.9, 1.0, -1.0, 2.0};
      double[] deltas = {-0.5, -0.1, 0.0, 0.1, 0.5};
      double[] sets = {-0.5, 0.0, 0.35, 1.0, 1.7};
      int si = 0;
      for (double initial : initials) {
         for (double delta : deltas) {
            TrafficData d = new TrafficData();
            d.setSupply("valemont", initial);
            d.addSupply("valemont", delta);
            double afterAdd = d.supplyOf("valemont");
            double set = sets[si % sets.length];
            d.setSupply("valemont", set);
            supplyRows.add(new Object[]{initial, delta, afterAdd, set, d.supplyOf("valemont"),
               d.supplyOf("missing")});
            si++;
         }
      }
      tableBits("oracle", "transport_traffic_supply",
         "initial delta after_add set after_set missing", supplyRows);

      List<Object[]> convoyRows = new ArrayList<>();
      int[] cRoutes = {0, 1, 2, 5};
      int[] cPatterns = {0, 1, 2};
      int[] cKinds = {1, 2, 3, 3};
      double[] cSpeeds = {0.0, 5.0, 9.0, 12.0};
      double[] cGaps = {10.0, 59.5, 60.0, 999.0};
      int[] cGapAges = {0, 30, 31};
      int[] cHolds = {-10, 0, 10};
      int ci = 0;
      for (int ri : cRoutes) {
         Route rt = trafficRoute(ri);
         for (int pattern = 0; pattern < 3; pattern++) {
            for (int dti = 0; dti < 2; dti++) {
               int dt = dti == 0 ? 1 : 20;
               for (int kindIndex = 0; kindIndex < 3; kindIndex++) {
                  double s = 4.0 + ((ci * 7) % 20) * 1.3 + kindIndex * 5.0;
                  if (ci % 19 == 0) s = Math.max(0.0, rt.len - 4.0);
                  if (s > rt.len - 5.0) s = Math.max(0.0, rt.len * 0.6);
                  double speed = cSpeeds[ci % cSpeeds.length];
                  double gap = cGaps[(ci / 2) % cGaps.length];
                  int gapAge = cGapAges[ci % cGapAges.length];
                  int hold = cHolds[(ci / 3) % cHolds.length];
                  int ambushMode = ci % 3;
                  int testMode = ci % 2;
                  if (ambushMode == 2) testMode = 0;
                  TrafficData d = new TrafficData();
                  d.setSupply("valemont", 0.2);
                  TrafficData.Convoy c = new TrafficData.Convoy();
                  c.id = 100 + ci;
                  c.nation = "valemont";
                  c.enemy = "";
                  c.origin = "a";
                  c.dest = "b";
                  c.route = rt;
                  c.test = testMode != 0;
                  int len = pattern == 0 ? 3 : (pattern == 1 ? 4 : 2);
                  c.kind = new int[len];
                  c.hp = new float[len];
                  c.kind[0] = 7; c.hp[0] = pattern == 2 ? 0.0F : 260.0F;
                  for (int k = 1; k < len; k++) {
                     c.kind[k] = 6;
                     c.hp[k] = pattern == 1 && k == 2 ? 0.0F : (pattern == 2 && k == 1 ? 140.0F : 140.0F);
                  }
                  c.ent = new UUID[len];
                  c.s = s;
                  c.speed = speed;
                  c.gap = gap;
                  long now = level.getGameTime();
                  c.gapT = now - gapAge;
                  c.holdUntil = now + hold;
                  c.ambushDone = false;
                  c.ambushS = ambushMode == 0 ? -1.0 : (ambushMode == 1 ? s + 100.0 : s + 0.0001);
                  if (ambushMode == 2) c.ambushS = Math.max(0.0, s - 0.0001);
                  d.tickConvoy(level, c, dt);
                  double supplyAfter = d.supplyOf("valemont");
                  convoyRows.add(new Object[]{ri, pattern, dt, len, c.kind[c.kind.length - 1], s, speed,
                     gap, gapAge, hold, testMode, ambushMode, c.ambushS,
                     c.speed, c.s, c.ambushDone ? 1 : 0, c.arrived ? 1 : 0,
                     c.trucks(), c.units(), supplyAfter, c.hp[0],
                     c.hp.length > 1 ? c.hp[1] : 0.0F,
                     c.hp.length > 2 ? c.hp[2] : 0.0F,
                     c.hp.length > 3 ? c.hp[3] : 0.0F});
                  ci++;
               }
            }
         }
      }
      tableBits("oracle", "transport_traffic_convoy",
         "route pattern dt len last_kind s speed gap gap_age hold test ambush_mode ambush_s "
            + "out_speed out_s ambush_done arrived trucks units supply_after hp0 hp1 hp2 hp3",
         convoyRows);

      List<Object[]> atanRows = new ArrayList<>();
      double[] probes = {0.0, -0.0, 1.0, -1.0, 0.5, -0.5, 2.0, -2.0, 1.0e-9, -1.0e-9,
         1.0e9, -1.0e9, Double.MIN_VALUE, -Double.MIN_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE,
         Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN,
         Double.longBitsToDouble(0x7ff8000000000001L)};
      for (double y : probes) {
         for (double x : probes) {
            atanRows.add(new Object[]{y, x, Mth.atan2(y, x)});
         }
      }
      Random ar = new Random(0xA7A2C0DEL);
      for (int i = 0; i < 400; i++) {
         double y = (ar.nextDouble() - 0.5) * Math.pow(10.0, ar.nextInt(9) - 4);
         double x = (ar.nextDouble() - 0.5) * Math.pow(10.0, ar.nextInt(9) - 4);
         atanRows.add(new Object[]{y, x, Mth.atan2(y, x)});
      }
      tableBits("oracle", "transport_traffic_atan2", "y x out", atanRows);

      TrafficData data = TrafficData.get(level);
      data.convoys.clear();
      TrafficData.Convoy puppetConvoy = null;
      List<Object[]> puppetRows = new ArrayList<>();
      int[] pRoutes = {0, 1};
      int[] pKinds = {0, 7};
      double[] pConvoyS = {5.0, 20.0, 45.0};
      double[] pSpeeds = {0.0, 5.0};
      int[] pHolds = {-10, 10};
      int pi = 0;
      for (int ri : pRoutes) {
         Route rt = trafficRoute(ri);
         for (int kind : pKinds) {
            for (int unit = 0; unit <= 1; unit++) {
               for (double cs : pConvoyS) {
                  for (double cspeed : pSpeeds) {
                     for (int hold : pHolds) {
                        boolean alive = pi % 3 != 0;
                        TrafficVehicle v = trafficVehicle(level, kind, rt, 0.0);
                        setField(v, "convoyId", 55L);
                        setField(v, "unit", unit);
                        setField(v, "age", 1);
                        setField(v, "y0", Double.NaN);
                        v.setYRot(0.0F);
                        TrafficData.Convoy c = new TrafficData.Convoy();
                        c.id = 55L;
                        c.nation = "valemont";
                        c.enemy = "";
                        c.origin = "a";
                        c.dest = "b";
                        c.route = rt;
                        c.s = cs;
                        c.speed = cspeed;
                        c.kind = new int[]{7, 6};
                        c.hp = new float[]{140.0F, 140.0F};
                        if (!alive) c.hp[unit] = 0.0F;
                        c.ent = new UUID[2];
                        long now = level.getGameTime();
                        c.holdUntil = now + hold;
                        c.arrived = false;
                        c.ambushDone = true;
                        c.ambushS = -1.0;
                        data.convoys.add(c);
                        Method puppet = findMethod(TrafficVehicle.class, "puppetTick", ServerLevel.class);
                        puppet.setAccessible(true);
                        puppet.invoke(v, level);
                        boolean entSet = c.ent[unit] != null;
                        puppetRows.add(new Object[]{ri, kind, unit, cs, cspeed, hold, alive ? 1 : 0,
                           v.isRemoved() ? 1 : 0, getField(v, "s"), getField(v, "speed"), flagsOf(v),
                           v.getX(), v.getY(), v.getZ(), v.getYRot(), getField(v, "y0"),
                           entSet ? 1 : 0});
                        data.convoys.clear();
                        pi++;
                     }
                  }
               }
            }
         }
      }
      tableBits("oracle", "transport_traffic_puppet",
         "route kind unit convoy_s speed hold alive removed out_s out_speed out_flags "
            + "x y z yaw y0 ent_set", puppetRows);

      Probe trafficCulprit = new Probe(level, "traffic_culprit");
      long now = level.getGameTime();
      List<Object[]> hurtRows = new ArrayList<>();
      int[] hKinds = {0, 6};
      float[] hHealths = {10.0F, 60.0F};
      float[] hAmounts = {1.0F, 5.0F, 10.0F, 60.0F};
      int[] hWantedAges = {100, 101, 500};
      int[] hHornCds = {0, 10};
      Route hurtRoute = trafficRoute(0);
      for (int kind : hKinds) {
         for (float health0 : hHealths) {
            for (float amount : hAmounts) {
               for (int culpritFlag = 0; culpritFlag <= 1; culpritFlag++) {
                  for (int wantedAge : hWantedAges) {
                     for (int hornCd : hHornCds) {
                        TrafficVehicle v = trafficVehicle(level, kind, hurtRoute, 0.0);
                        v.setHp(health0);
                        setField(v, "lastWanted", now - wantedAge);
                        setField(v, "attacker", null);
                        setField(v, "attackedAt", 0L);
                        setField(v, "fleeTicks", 0);
                        setField(v, "hornCd", hornCd);
                        trafficCulprit.notes.clear();
                        Method hurt = findMethod(TrafficVehicle.class, "hurtInternal", float.class, ServerPlayer.class);
                        hurt.setAccessible(true);
                        hurt.invoke(v, amount, culpritFlag != 0 ? trafficCulprit : null);
                        long ageAfter = now - (Long)getField(v, "lastWanted");
                        List<String> localNotes = new ArrayList<>();
                        for (String note : trafficCulprit.notes) {
                           if (note.startsWith("Witnesses saw you attack")) localNotes.add(note);
                        }
                        hurtRows.add(new Object[]{kind, health0, amount, culpritFlag, wantedAge, hornCd,
                           v.isRemoved() ? 1 : 0, v.health(), flagsOf(v),
                           getField(v, "fleeTicks"), getField(v, "hornCd"), ageAfter,
                           getField(v, "attacker") != null ? 1 : 0,
                           String.join("|", localNotes)});
                     }
                  }
               }
            }
         }
      }
      tableBits("oracle", "transport_traffic_hurt",
         "kind health0 amount culprit wanted_age horn_cd removed health_out flags flee horn_cd_out "
            + "wanted_age_after attacker_set crime_msg", hurtRows);

      List<Object[]> convoyHurtRows = new ArrayList<>();
      int[] chKinds = {6, 7};
      float[] chHealths = {10.0F, 60.0F};
      float[] chAmounts = {1.0F, 10.0F, 60.0F};
      for (int unitKind : chKinds) {
         for (int test = 0; test <= 1; test++) {
            for (float health0 : chHealths) {
               for (float amount : chAmounts) {
                  for (int culpritFlag = 0; culpritFlag <= 1; culpritFlag++) {
                     for (int otherAlive = 0; otherAlive <= 1; otherAlive++) {
                        long cNow = level.getGameTime();
                        data.convoys.clear();
                        data.setSupply("valemont", 0.5);
                        TrafficVehicle v = trafficVehicle(level, unitKind, hurtRoute, 0.0);
                        setField(v, "convoyId", 77L);
                        setField(v, "unit", 1);
                        v.setHp(health0);
                        setField(v, "fleeTicks", 0);
                        setField(v, "hornCd", 0);
                        TrafficData.Convoy c = new TrafficData.Convoy();
                        c.id = 77L;
                        c.nation = "valemont";
                        c.enemy = "";
                        c.origin = "a";
                        c.dest = "b";
                        c.route = hurtRoute;
                        c.s = 10.0;
                        c.kind = new int[]{7, unitKind};
                        c.hp = new float[]{otherAlive != 0 ? 260.0F : 0.0F, health0};
                        c.ent = new UUID[2];
                        c.test = test != 0;
                        c.ambushS = -1.0;
                        c.ambushDone = true;
                        c.holdUntil = cNow - 10L;
                        c.hostileTo = null;
                        c.hostileUntil = 0L;
                        data.convoys.add(c);
                        trafficCulprit.notes.clear();
                        Method hurt = findMethod(TrafficVehicle.class, "hurtInternal", float.class, ServerPlayer.class);
                        hurt.setAccessible(true);
                        hurt.invoke(v, amount, culpritFlag != 0 ? trafficCulprit : null);
                        long hostileRemain = c.hostileTo == null ? 0L : c.hostileUntil - cNow;
                        long holdRemain = c.holdUntil - cNow;
                        convoyHurtRows.add(new Object[]{unitKind, test, health0, amount, culpritFlag, otherAlive,
                           v.isRemoved() ? 1 : 0, v.health(), flagsOf(v),
                           getField(v, "fleeTicks"), getField(v, "hornCd"),
                           c.hp[1], hostileRemain, holdRemain, c.arrived ? 1 : 0,
                           data.supplyOf("valemont")});
                        data.convoys.clear();
                     }
                  }
               }
            }
         }
      }
      tableBits("oracle", "transport_traffic_convoy_hurt",
         "kind test health0 amount culprit other_alive removed health_out flags flee horn_cd_out "
            + "convoy_hp hostile_remaining hold_remaining arrived supply_after", convoyHurtRows);
   }

   static boolean serializeRouteQueries(List<String> names, Route rt, List<Object[]> rows) {
      if (rt.n == 0) return false;
      double[] qs = {-5.0, 0.0, 0.25, 1.7, 4.0, rt.len * 0.25, rt.len * 0.5, Math.max(0.0, rt.len - 2.0),
         rt.len, rt.len + 5.0};
      for (String name : names) {
         for (int qi = 0; qi < qs.length; qi++) {
            double s = qs[qi];
            double[] p = new double[3];
            rt.pos(s, p);
            float yaw = rt.yaw(s);
            double bend = rt.bend(s);
            byte flag = rt.flagAt(s);
            boolean bridge = rt.bridge(s);
            Route tail = rt.tail(s);
            double[] first = tail.first();
            double[] last = tail.last();
            rows.add(new Object[]{name, qi, s, p[0], p[1], p[2], yaw, bend, flag, bridge ? 1 : 0,
               tail.n, tail.len, first[0], first[1], first[2], last[0], last[1], last[2]});
         }
      }
      return true;
   }

   void writeShipping(ServerLevel level) throws Exception {
      List<Object[]> specRows = new ArrayList<>();
      for (String id : new String[]{"patrol_boat", "cargo_freighter", "container_ship", "warship", "gunboat"}) {
         Entity e = type(id).create(level);
         if (!(e instanceof ShipBase s)) continue;
         specRows.add(new Object[]{id, s.maxHealth(), s.maxSpeed(), s.accel(), s.turnRate(),
            number(s, "draft"), s.maxSeats(), number(s, "halfLength"), s.hornPitch(),
            ((Number)call(s, "wreckPlates", new Class<?>[0])).intValue(),
            ((Number)call(s, "partPool", new Class<?>[0])).intValue()});
      }
      tableBits("oracle", "transport_ship_specs",
         "id health speed accel turn draft seats half_len horn wreck_plates part_pool", specRows);

      Item hullPlate = BuiltInRegistries.ITEM.getOptional(
         ResourceLocation.fromNamespaceAndPath("indcomplex", "hull_plate")).orElse(null);
      Probe shipProbe = new Probe(level, "ship_probe");
      List<Object[]> repairRows = new ArrayList<>();
      List<Object[]> shipHurtRows = new ArrayList<>();
      for (String id : new String[]{"patrol_boat", "cargo_freighter"}) {
         for (int frac = 0; frac < 4; frac++) {
            for (int creative = 0; creative <= 1; creative++) {
               ShipBase s = (ShipBase)type(id).create(level);
               float max = s.maxHealth();
               float h0 = switch (frac) { case 0 -> 0.0F; case 1 -> max * 0.4F; case 2 -> max * 0.99F; default -> max; };
               s.setHealth(h0);
               shipProbe.getAbilities().instabuild = creative != 0;
               shipProbe.notes.clear();
               InteractionResult res = InteractionResult.PASS;
               if (hullPlate != null) {
                  shipProbe.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(hullPlate, 2));
                  try {
                     res = s.interact(shipProbe, InteractionHand.MAIN_HAND);
                  } catch (Throwable t) {
                     res = InteractionResult.PASS;
                  }
               }
               int held = shipProbe.getItemInHand(InteractionHand.MAIN_HAND).getCount();
               repairRows.add(new Object[]{id, h0, max, creative, res.consumesAction() ? 1 : 0,
                  s.health(), held, String.join("|", shipProbe.notes)});
               shipProbe.getAbilities().instabuild = false;
            }
         }
         for (float hf : new float[]{0.25F, 0.6F, 1.0F}) {
            for (float af : new float[]{0.1F, 0.5F, 2.0F}) {
               for (int creative = 0; creative <= 1; creative++) {
                  ShipBase s = (ShipBase)type(id).create(level);
                  float max = s.maxHealth();
                  float h0 = max * hf;
                  float amount = max * af;
                  s.setHealth(h0);
                  shipProbe.getAbilities().instabuild = creative != 0;
                  shipProbe.notes.clear();
                  DamageSource ds = level.damageSources().playerAttack(shipProbe);
                  boolean res = false;
                  try {
                     res = s.hurt(ds, amount);
                  } catch (Throwable t) {
                     res = false;
                  }
                  shipHurtRows.add(new Object[]{id, h0, amount, max, creative, res ? 1 : 0,
                     s.health(), s.isRemoved() ? 1 : 0, s.hurtFlash, String.join("|", shipProbe.notes)});
                  shipProbe.getAbilities().instabuild = false;
               }
            }
         }
      }
      tableBits("oracle", "transport_ship_repair",
         "id health0 max_health creative result health_out held_count msg", repairRows);
      tableBits("oracle", "transport_ship_hurt",
         "id health0 amount max_health creative result health_out removed hurt_flash msg", shipHurtRows);

      List<Object[]> deckRows = new ArrayList<>();
      Class<?> deckCls = Class.forName("net.indcomplex.naval.DeckPhysics");
      Method toLocal = findMethod(deckCls, "toLocal", double[].class, double.class, double.class,
         double.class, float.class, double.class, double.class, double.class);
      Method toWorld = findMethod(deckCls, "toWorld", double[].class, double.class, double.class,
         double.class, float.class, double.class, double.class, double.class);
      toLocal.setAccessible(true);
      toWorld.setAccessible(true);
      float[] deckYaws = {0.0F, 90.0F, -135.0F, 37.5F, 450.0F};
      double[][] deckPts = {{0, 0, 0}, {5, 2, -3}, {-7, 1, 9}, {100, -10, 50}};
      for (float yaw : deckYaws) {
         for (double[] p : deckPts) {
            double[] o = new double[3];
            toLocal.invoke(null, o, 10.5, 64.25, -3.5, yaw, p[0], p[1], p[2]);
            deckRows.add(new Object[]{0, 10.5, 64.25, -3.5, yaw, p[0], p[1], p[2], o[0], o[1], o[2]});
            double[] w = new double[3];
            toWorld.invoke(null, w, 10.5, 64.25, -3.5, yaw, p[0], p[1], p[2]);
            deckRows.add(new Object[]{1, 10.5, 64.25, -3.5, yaw, p[0], p[1], p[2], w[0], w[1], w[2]});
         }
      }
      tableBits("oracle", "transport_ship_deck", "mode sx sy sz yaw x y z ox oy oz", deckRows);

      List<Object[]> mathRows = new ArrayList<>();
      Method round5 = findMethod(Ship.class, "round5", double.class);
      round5.setAccessible(true);
      for (double v : new double[]{0.0, 1.0, 2.4, 2.5, 4.99, 5.0, 7.5, 80.0, 123.45, 0.1, -12.5}) {
         long got = (Long)round5.invoke(null, v);
         mathRows.add(new Object[]{"round5", "", v, null, null, null, got, ""});
      }
      Method fmt = findMethod(Ship.class, "fmtSecs", int.class);
      fmt.setAccessible(true);
      for (int secs : new int[]{0, 1, 89, 90, 91, 119, 120, 150, 3600}) {
         mathRows.add(new Object[]{"fmt", "", null, secs, null, null, null, fmt.invoke(null, secs)});
      }
      CargoFreighter cf = (CargoFreighter)type("cargo_freighter").create(level);
      Method updateStacks = findMethod(CargoFreighter.class, "updateStacks");
      updateStacks.setAccessible(true);
      for (int used = 0; used <= 54; used++) {
         for (int i = 0; i < 54; i++) {
            cf.hold.setItem(i, i < used ? new ItemStack(Items.STONE) : ItemStack.EMPTY);
         }
         updateStacks.invoke(cf);
         mathRows.add(new Object[]{"stacks", "", null, used, null, null, cf.stacks(), ""});
      }
      Method isBig = findMethod(Ship.class, "isBig", List.class);
      isBig.setAccessible(true);
      for (int stackCount : new int[]{0, 1, 2, 3, 4, 6, 8}) {
         for (int total : new int[]{0, 50, 255, 256, 300, 512}) {
            if (total > stackCount * 64) continue;
            List<ItemStack> list = new ArrayList<>();
            int left = total;
            for (int i = 0; i < stackCount; i++) {
               int c = Math.min(64, left);
               left -= c;
               list.add(c > 0 ? new ItemStack(Items.STONE, c) : ItemStack.EMPTY);
            }
            boolean big = (Boolean)isBig.invoke(null, list);
            mathRows.add(new Object[]{"isbig", "", null, stackCount, total, null, big ? 1 : 0, ""});
         }
      }
      Class<?> methodEnum = Class.forName("net.indcomplex.ship.Method");
      Method methodOf = methodEnum.getMethod("of", String.class);
      Field methodId = methodEnum.getField("id");
      Field methodLabel = methodEnum.getField("label");
      for (String in : new String[]{"self", "SELF", "drone", "truck_u", "Truck", "train", "heli", "ship", "bogus", ""}) {
         Object m = methodOf.invoke(null, in);
         if (m == null) mathRows.add(new Object[]{"method", in, null, null, null, null, 0, ""});
         else mathRows.add(new Object[]{"method", in, null, null, null, null, 1,
            methodId.get(m) + "|" + methodLabel.get(m)});
      }
      Field shipSpeedUp = findField(Ship.class, "speedUp");
      shipSpeedUp.setAccessible(true);
      for (int created : new int[]{0, 1000, 123456789}) {
         for (int secs : new int[]{0, 1, 5, 20, 90, 600}) {
            for (int speed : new int[]{1, 2, 3}) {
               long eta = created + Math.max(40L, secs * 20L / speed);
               mathRows.add(new Object[]{"eta", "", null, created, secs, speed, eta, ""});
            }
         }
      }
      for (double draw : new double[]{0.0, 0.059999, 0.06, 0.060001, 0.5}) {
         for (int uninsured = 0; uninsured <= 1; uninsured++) {
            for (int force = 0; force <= 1; force++) {
               boolean rob = uninsured != 0 && (force != 0 || draw < 0.06);
               mathRows.add(new Object[]{"rob", "", draw, uninsured, force, null, rob ? 1 : 0, ""});
            }
         }
      }
      tableBits("oracle", "transport_shipping_math",
         "op arg_text a_bits a_int b_int c_int out_int out_text", mathRows);

      List<Object[]> optRows = new ArrayList<>();
      Method optMethod = findMethod(Ship.class, "opt", String.class, String.class, long.class,
         int.class, boolean.class, boolean.class, String.class, String.class, long.class);
      optMethod.setAccessible(true);
      String[] optKeys = {"self", "drone", "truck", "truck_u", "train", "heli", "ship"};
      for (String key : optKeys) {
         for (int secs : new int[]{30, 200}) {
            for (int contract = 0; contract <= 1; contract++) {
               for (int ok = 0; ok <= 1; ok++) {
                  for (long left : new long[]{500L, 2500L}) {
                     for (int speed : new int[]{1, 2}) {
                        shipSpeedUp.setInt(null, speed);
                        String label = key + " label";
                        String why = ok == 0 ? "why text" : "";
                        String note = "note text";
                        Object opt = optMethod.invoke(null, key, label, 77L, secs, contract != 0,
                           ok != 0, why, note, left);
                        optRows.add(new Object[]{key, 77L, secs, contract, ok, why, note, left, speed,
                           call(opt, "bonus", new Class<?>[0]),
                           ((Boolean)call(opt, "ok", new Class<?>[0])) ? 1 : 0,
                           call(opt, "why", new Class<?>[0])});
                     }
                  }
               }
            }
         }
      }
      shipSpeedUp.setInt(null, 1);
      tableBits("oracle", "transport_shipping_opt",
         "key fee secs contract ok why note left speed_up bonus out_ok out_why", optRows);

      List<Object[]> travelRows = new ArrayList<>();
      Method travelPrice = findMethod(Travel.class, "price", String.class, double.class);
      travelPrice.setAccessible(true);
      double[] travelDists = {0.0, 1.0, 10.0, 100.0, 500.0, 1000.0, 5000.0, 20000.0, 100000.0};
      for (String kind : new String[]{"flight", "harbour", "airfield"}) {
         for (double dist : travelDists) {
            int price = kind.equals("flight") ? Flights.price(dist)
               : (Integer)travelPrice.invoke(null, kind, dist);
            int dur = kind.equals("harbour") ? 34 : Flights.duration(dist);
            travelRows.add(new Object[]{kind, dist, price, dur});
         }
      }
      tableBits("oracle", "transport_travel", "kind dist price duration", travelRows);

      List<Object[]> freightRows = new ArrayList<>();
      for (int dist : new int[]{0, 100, 500, 1000, 2000, 5000, 10000}) {
         for (int count : new int[]{1, 64, 256, 1024, 2048, 4096}) {
            freightRows.add(new Object[]{dist, count, FreightJobs.reward(dist, count)});
         }
      }
      tableBits("oracle", "transport_freight", "dist count reward", freightRows);

      writeShippingOptions(level);
   }

   static Object shipRoute(BlockPos fromPos, String fromName, BlockPos toPos, String toName,
      boolean contract) throws Exception {
      Class<?> placeC = Class.forName("net.indcomplex.ship.Reach$Place");
      java.lang.reflect.Constructor<?> pc = placeC.getDeclaredConstructor(BlockPos.class, String.class);
      pc.setAccessible(true);
      Object from = pc.newInstance(fromPos, fromName);
      Object to = pc.newInstance(toPos, toName);
      Class<?> routeC = Class.forName("net.indcomplex.ship.Ship$Route");
      java.lang.reflect.Constructor<?> rc = routeC.getDeclaredConstructor(placeC, placeC, boolean.class);
      rc.setAccessible(true);
      return rc.newInstance(from, to, contract);
   }

   void writeShippingOptions(ServerLevel level) throws Exception {
      List<Object[]> inputRows = new ArrayList<>();
      List<Object[]> outRows = new ArrayList<>();
      Probe player = new Probe(level, "ship_options_player");
      Reach.SameLand oldLand = Reach.SAME_LAND;
      Reach.Harbour oldHarbour = Reach.HARBOUR;
      java.util.function.BiFunction<ServerLevel, Integer, TrainLink.Plan> oldPlanner = TrainLink.PLANNER;
      Field speedUpField = findField(Ship.class, "speedUp");
      speedUpField.setAccessible(true);
      int oldSpeedUp = speedUpField.getInt(null);
      ShipData sd = ShipData.get(level.getServer());
      List<ShipData.Pad> oldPads = new ArrayList<>(sd.pads);
      sd.pads.clear();
      RailNet railNet = RailNet.get(level.getServer().overworld());
      Map<Integer, RailNet.Station> oldStations = new java.util.LinkedHashMap<>(railNet.stations);
      railNet.stations.clear();
      Method stationNearM = findMethod(Ship.class, "stationNear", ServerLevel.class, BlockPos.class);
      stationNearM.setAccessible(true);
      Class<?> routeC = Class.forName("net.indcomplex.ship.Ship$Route");
      Method optionsM = findMethod(Ship.class, "options", ServerPlayer.class, int.class, routeC,
         long.class, ServerLevel.class, BlockPos.class);
      optionsM.setAccessible(true);
      Class<?> rideC = Class.forName("net.indcomplex.ship.TrainLink$Ride");
      // Scenario table: n, dist, contract, left, speed, land, h1, h2, nearSt, farSt, pad, padFar, wait, waitText
      Object[][] scenarios = {
         {10, 500, 0, 10000L, 1, 1, 1, 1, 0, 0, 0, 0, 120L, "leaves 06:10, arrives 06:30"},
         {128, 250, 1, 8000L, 1, 1, 1, 1, 1, 1, 1, 0, 60L, "leaves 07:00, arrives 07:40"},
         {129, 700, 0, 1000L, 2, 0, 0, 0, 0, 0, 0, 0, 90L, "leaves 08:00, arrives 08:15"},
         {300, 3000, 1, 100000L, 1, 1, 1, 0, 0, 1, 1, 1, 300L, "leaves 09:00, arrives 09:50"},
         {40, 10000, 0, 500L, 1, 1, 1, 1, 1, 0, 0, 0, 30L, "leaves 06:05, arrives 09:00"},
         {80, 120, 1, 300L, 3, 1, 0, 1, 1, 1, 0, 0, 180L, "leaves 10:00, arrives 10:30"},
         {200, 1500, 0, 2000L, 2, 1, 1, 0, 0, 1, 1, 0, 420L, "leaves 11:00, arrives 11:45"},
         {20, 800, 1, 2000L, 1, 0, 0, 0, 1, 1, 1, 0, 45L, "leaves 06:30, arrives 06:50"},
         {500, 50, 0, 9000L, 1, 1, 1, 1, 1, 1, 1, 1, 5L, "leaves 06:00, arrives 06:05"},
         {10, 5000, 1, 9000L, 2, 1, 1, 1, 0, 0, 0, 0, 200L, "leaves 12:00, arrives 12:30"}
      };
      for (int si = 0; si < scenarios.length; si++) {
         Object[] sc = scenarios[si];
         int n = (Integer)sc[0];
         int dist = (Integer)sc[1];
         boolean contract = (Integer)sc[2] != 0;
         long left = (Long)sc[3];
         int speed = (Integer)sc[4];
         boolean land = (Integer)sc[5] != 0;
         boolean h1On = (Integer)sc[6] != 0;
         boolean h2On = (Integer)sc[7] != 0;
         boolean nearOn = (Integer)sc[8] != 0;
         boolean farOn = (Integer)sc[9] != 0;
         boolean padOn = (Integer)sc[10] != 0;
         boolean padFar = (Integer)sc[11] != 0;
         long waitTicks = (Long)sc[12];
         String waitText = (String)sc[13];
         BlockPos fromPos = new BlockPos(0, 64, 0);
         BlockPos toPos = new BlockPos(dist, 64, 0);
         BlockPos at = contract ? fromPos : new BlockPos(5000, 64, 0);
         String fromName = contract ? "Supplier Co" : "Origin Market";
         String toName = contract ? "Customer With A Very Long Name Here" : "Player Base";
         BlockPos h1Pos = new BlockPos(contract ? 100 : 5100, 64, 0);
         BlockPos h2Pos = new BlockPos(dist + 100, 64, 0);
         BlockPos h2Query = contract ? toPos : fromPos;
         boolean[] h1Alive = {h1On};
         boolean[] h2Alive = {h2On};
         Reach.SAME_LAND = (lv, a, b) -> land;
         Reach.HARBOUR = (lv, pos) -> {
            if (pos.equals(at)) return h1Alive[0] ? h1Pos : null;
            if (pos.equals(h2Query)) return h2Alive[0] ? h2Pos : null;
            return null;
         };
         TrainLink.PLANNER = (lv, secs) -> new TrainLink.Plan(waitTicks, waitText);
         speedUpField.setInt(null, speed);
         railNet.stations.clear();
         sd.pads.clear();
         int stId = 99000 + si * 2;
         if (nearOn) {
            BlockPos sp = contract ? at : toPos;
            RailNet.Station st = new RailNet.Station();
            st.id = stId; st.built = true; st.name = "Near Station";
            st.x = sp.getX(); st.y = 65; st.z = sp.getZ(); st.ux = 1; st.uz = 0;
            railNet.stations.put(st.id, st);
         }
         if (farOn) {
            BlockPos sp = contract ? toPos : fromPos;
            RailNet.Station st = new RailNet.Station();
            st.id = stId + 1; st.built = true; st.name = "Far Station";
            st.x = sp.getX(); st.y = 65; st.z = sp.getZ(); st.ux = 1; st.uz = 0;
            railNet.stations.put(st.id, st);
         }
         if (padOn) {
            BlockPos endpoint = contract ? toPos : fromPos;
            BlockPos padPos = endpoint.offset(padFar ? 3100 : 100, 0, 0);
            sd.pads.add(new ShipData.Pad(padPos.asLong(), player.getUUID(), "pad"));
         }
         Object route = shipRoute(fromPos, fromName, toPos, toName, contract);
         Object h1 = contract ? Reach.contractHarbour(level, at, 800.0) : Reach.harbourNear(level, at, 400.0);
         Object h2 = h1 == null ? null : (contract ? Reach.contractHarbour(level, toPos, 2500.0)
            : Reach.harbourNear(level, fromPos, 2500.0));
         boolean h1Found = h1 != null;
         boolean h2Found = h2 != null;
         long hd = dist;
         if (h1Found && h2Found) {
            BlockPos p1 = ((Reach.Place)h1).pos();
            BlockPos p2 = ((Reach.Place)h2).pos();
            hd = (long)Reach.dist(p1, p2);
         }
         Object nearStation = stationNearM.invoke(null, level, contract ? at : toPos);
         Object farStation = stationNearM.invoke(null, level, contract ? toPos : fromPos);
         boolean nearFound = nearStation != null;
         boolean farFound = farStation != null;
         int trainRun = 240 + dist / 3;
         // Call the package-private TrainLink.ride directly through reflection.
         Method rideM = findMethod(TrainLink.class, "ride", ServerLevel.class, int.class,
            RailNet.Station.class, RailNet.Station.class);
         rideM.setAccessible(true);
         Object rideObj = rideM.invoke(null, level, trainRun,
            contract ? nearStation : farStation, contract ? farStation : nearStation);
         Object planObj = call(rideObj, "plan", new Class<?>[0]);
         long plWait = (Long)call(planObj, "waitTicks", new Class<?>[0]);
         String plText = (String)call(planObj, "text", new Class<?>[0]);
         int runSecs = ((Number)call(rideObj, "runSecs", new Class<?>[0])).intValue();
         int droneStatus = net.indcomplex.automation.Delivery.padStatus(level, player.getUUID(), at);
         boolean droneSame = true;
         double dronePadDist = 0.0;
         boolean padTooFar = false;
         if (padOn) {
            double pd = contract ? Reach.dist(BlockPos.of(sd.pads.get(0).pos()), toPos)
               : Reach.dist(fromPos, BlockPos.of(sd.pads.get(0).pos()));
            padTooFar = pd > 3000.0;
         }
         inputRows.add(new Object[]{si, n, dist, contract ? 1 : 0, left, speed, land ? 1 : 0,
            droneStatus, dronePadDist, droneSame ? 1 : 0, nearFound ? 1 : 0, farFound ? 1 : 0,
            runSecs, plWait, plText, padOn ? 1 : 0, padTooFar ? 1 : 0, h1Found ? 1 : 0,
            h2Found ? 1 : 0, hd, fromName, toName});
         List<?> opts = (List<?>)optionsM.invoke(null, player, n, route, left, level, at);
         for (Object opt : opts) {
            outRows.add(new Object[]{si, call(opt, "key", new Class<?>[0]),
               call(opt, "label", new Class<?>[0]), call(opt, "fee", new Class<?>[0]),
               call(opt, "secs", new Class<?>[0]), call(opt, "bonus", new Class<?>[0]),
               ((Boolean)call(opt, "ok", new Class<?>[0])) ? 1 : 0,
               call(opt, "why", new Class<?>[0]), call(opt, "note", new Class<?>[0])});
         }
      }
      tableBits("oracle", "transport_shipping_options_input",
         "scenario n dist contract left speed_up land drone_status drone_pad_dist drone_same_land "
            + "near_station far_station train_run train_wait train_text has_pad pad_too_far "
            + "h1_found h2_found harbour_dist from_name to_name", inputRows);
      tableBits("oracle", "transport_shipping_options",
         "scenario key label fee secs bonus ok why note", outRows);
      Reach.SAME_LAND = oldLand;
      Reach.HARBOUR = oldHarbour;
      TrainLink.PLANNER = oldPlanner;
      speedUpField.setInt(null, oldSpeedUp);
      sd.pads.clear();
      sd.pads.addAll(oldPads);
      railNet.stations.clear();
      railNet.stations.putAll(oldStations);
   }

   void writeRail(ServerLevel level) throws Exception {
      List<Object[]> inputRows = new ArrayList<>();
      List<Object[]> outputRows = new ArrayList<>();
      double[][][] polyScenarios = {
         {{0, 0}, {100, 0}},
         {{0, 0}, {50, 10}, {100, 0}},
         {{0, 0}, {40, 0}, {40, 40}},
         {{0, 0}, {30, 12}, {55, -8}, {90, 25}, {120, 0}},
         {{0, 0}, {20, 0}, {40, 0}, {70, 15}},
         {{0, 0}, {10, 4}, {22, -6}, {38, 8}, {50, 0}, {70, 14}}
      };
      double[] polyRadii = {80.0, 80.0, 80.0, 80.0, 80.0, 40.0};
      for (int si = 0; si < polyScenarios.length; si++) {
         String name = "p" + si;
         List<double[]> pts = new ArrayList<>();
         for (double[] p : polyScenarios[si]) {
            pts.add(new double[]{p[0], p[1]});
            inputRows.add(new Object[]{name, polyRadii[si], pts.size() - 1, p[0], p[1]});
         }
         Track tr = Track.fromPolyline(pts, polyRadii[si]);
         for (int i = 0; i < tr.n; i++) outputRows.add(new Object[]{name, i, tr.x[i], tr.z[i]});
      }
      tableBits("oracle", "transport_rail_polyline_input",
         "scenario radius idx x z", inputRows);
      tableBits("oracle", "transport_rail_polyline", "scenario idx x z", outputRows);

      int pn = 160;
      float[] bx = new float[pn];
      float[] by = new float[pn];
      float[] bz = new float[pn];
      byte[] bt = new byte[pn];
      for (int i = 0; i < pn; i++) {
         bx[i] = (float)(i * 0.25);
         bz[i] = (float)(Math.sin(i * 0.09) * 2.0 + i * 0.02);
      }
      Class<?> profileC = Class.forName("net.indcomplex.rail.Profile");
      Method computeM = findMethod(profileC, "compute", ServerLevel.class, Track.class, int.class, int.class);
      computeM.setAccessible(true);
      int none = Integer.MIN_VALUE;
      Track base = new Track(bx.clone(), by.clone(), bz.clone(), bt.clone());
      int[] gt0 = (int[])computeM.invoke(null, level, base, none, none);
      int sea = ChunkGate.sea(level);
      List<Object[]> groundRows = new ArrayList<>();
      for (int i = 0; i < pn; i++) {
         groundRows.add(new Object[]{i, bx[i], bz[i], gt0[i] + 1, sea});
      }
      tableBits("oracle", "transport_profile_ground", "idx x z ground_h sea", groundRows);
      int[][] pins = {{none, none}, {100, none}, {none, 90}, {120, 110}};
      List<Object[]> profileRows = new ArrayList<>();
      for (int si = 0; si < pins.length; si++) {
         Track tr = new Track(bx.clone(), by.clone(), bz.clone(), bt.clone());
         computeM.invoke(null, level, tr, pins[si][0], pins[si][1]);
         for (int i = 0; i < pn; i++) {
            profileRows.add(new Object[]{si, pins[si][0], pins[si][1], i, tr.y[i], tr.type[i]});
         }
      }
      tableBits("oracle", "transport_profile",
         "scenario pin_a pin_b idx y type", profileRows);

      List<Object[]> ensureRows = new ArrayList<>();
      List<RailNet.Line> ensured = new ArrayList<>();
      Method ensureM = findMethod(Timetable.class, "ensure", RailNet.class, RailNet.Line.class);
      ensureM.setAccessible(true);
      Track trainTrack = oracleTrainTrack();
      Object[][] ensureCfg = {
         {1, 26.0, 0.0, 280.0}, {2, 26.0, 20.0, 260.0}, {3, 20.0, 0.0, 280.0},
         {4, 24.0, 50.0, 220.0}, {5, 22.0, 0.0, 280.0}
      };
      for (Object[] cfg : ensureCfg) {
         int lid = (Integer)cfg[0];
         double vmax = (Double)cfg[1];
         double aS = (Double)cfg[2];
         double bS = (Double)cfg[3];
         RailNet net = new RailNet();
         RailNet.Line line = new RailNet.Line();
         line.id = lid; line.name = "line" + lid; line.vmax = vmax; line.built = true;
         line.track = trainTrack; line.stA = 1; line.stB = 2;
         RailNet.Station sa = new RailNet.Station();
         sa.id = 1; sa.name = "A"; sa.s = aS; sa.built = true;
         RailNet.Station sb = new RailNet.Station();
         sb.id = 2; sb.name = "B"; sb.s = bS; sb.built = true;
         net.stations.put(1, sa); net.stations.put(2, sb);
         net.lines.put(lid, line);
         ensureM.invoke(null, net, line);
         ensured.add(line);
         ensureRows.add(new Object[]{ensured.size() - 1, lid, vmax, aS, bS, line.ttRun,
            line.ttCycle, line.ttK, line.ttT0, line.ttFreight});
      }
      tableBits("oracle", "transport_timetable_ensure",
         "line_idx line_id vmax a_s b_s tt_run tt_cycle tt_k tt_t0 tt_freight", ensureRows);

      Method nextM = findMethod(Timetable.class, "next", RailNet.Line.class, boolean.class, double.class);
      nextM.setAccessible(true);
      List<Object[]> nextRows = new ArrayList<>();
      double[] nows = {0.0, 300.0, 500.0, 720.0, 1000.0, 1439.0, 1440.0};
      for (RailNet.Line line : ensured) {
         for (int atA = 0; atA <= 1; atA++) {
            for (double now : nows) {
               Object nx = nextM.invoke(null, line, atA != 0, now);
               long k = ((Number)call(nx, "k", new Class<?>[0])).longValue();
               double off = ((Number)call(nx, "off", new Class<?>[0])).doubleValue();
               nextRows.add(new Object[]{line.id, line.vmax, line.ttRun, line.ttCycle, line.ttK,
                  line.ttT0, line.ttFreight, atA, now, k, off});
            }
         }
      }
      tableBits("oracle", "transport_timetable_next",
         "line_id vmax tt_run tt_cycle tt_k tt_t0 tt_freight at_a now out_k out_off",
         nextRows);

      Method depM = findMethod(Timetable.class, "depMin", RailNet.Line.class, boolean.class, int.class);
      depM.setAccessible(true);
      Method isFreightM = findMethod(Timetable.class, "isFreight", RailNet.Line.class, int.class);
      isFreightM.setAccessible(true);
      List<Object[]> depRows = new ArrayList<>();
      for (RailNet.Line line : ensured) {
         for (int atA = 0; atA <= 1; atA++) {
            for (int k = 0; k < Math.min(line.ttK + 2, 10); k++) {
               int dep = (Integer)depM.invoke(null, line, atA != 0, k);
               boolean fr = (Boolean)isFreightM.invoke(null, line, k);
               depRows.add(new Object[]{line.id, line.ttT0, line.ttCycle, line.ttK, line.ttFreight,
                  atA, k, dep, fr ? 1 : 0});
            }
         }
      }
      tableBits("oracle", "transport_timetable_dep",
         "line_id tt_t0 tt_cycle tt_k tt_freight at_a k dep_min freight", depRows);

      Method clockM = findMethod(Timetable.class, "clock", ServerLevel.class);
      Method absM = findMethod(Timetable.class, "abs", ServerLevel.class);
      Method fmtM = findMethod(Timetable.class, "fmt", double.class);
      Method up10M = findMethod(Timetable.class, "up10", double.class);
      clockM.setAccessible(true);
      absM.setAccessible(true);
      fmtM.setAccessible(true);
      up10M.setAccessible(true);
      long oldDay = level.getDayTime();
      List<Object[]> clockRows = new ArrayList<>();
      long[] days = {0L, 1000L, 6000L, 12000L, 23999L, 24000L, 50000L, -1000L};
      double[] upM = {0.0, 0.1, 10.0, 10.001, 15.0, 89.9, 100.0, 150.0};
      for (int i = 0; i < days.length; i++) {
         level.setDayTime(days[i]);
         double clk = (Double)clockM.invoke(null, level);
         double abs = (Double)absM.invoke(null, level);
         String fmt = (String)fmtM.invoke(null, clk);
         int up = (Integer)up10M.invoke(null, upM[i]);
         clockRows.add(new Object[]{days[i], clk, abs, fmt, upM[i], up});
      }
      level.setDayTime(oldDay);
      tableBits("oracle", "transport_timetable_clock",
         "day_time clock abs fmt m up10", clockRows);

      Method simRunM = findMethod(Timetable.class, "simRun", Track.class, double.class, double.class,
         int.class, double.class, double.class);
      simRunM.setAccessible(true);
      double consistLen = TrainPose.totalLength(TrainManager.CONSIST);
      double[][] sPairs = {{0.0, 280.0}, {20.0, 260.0}, {50.0, 220.0}};
      double[] simVmax = {26.0, 20.0, 18.0};
      List<Object[]> simRows = new ArrayList<>();
      for (double vm : simVmax) {
         for (double[] sp : sPairs) {
            for (int dir = -1; dir <= 1; dir += 2) {
               double got = (Double)simRunM.invoke(null, trainTrack, sp[0], sp[1], dir, consistLen, vm);
               simRows.add(new Object[]{vm, sp[0], sp[1], dir, consistLen, got});
            }
         }
      }
      tableBits("oracle", "transport_timetable_simrun",
         "vmax s0 s1 dir len out", simRows);
   }

   void writeAviation(ServerLevel level) throws Exception {
      List<Object[]> lotRows = new ArrayList<>();
      for (AirLots.Spec s : AirLots.PARK) {
         lotRows.add(new Object[]{s.id(), s.kind(), s.design(), s.u0(), s.u1(), s.v0(), s.v1(),
            s.signU(), s.signV(), AirLots.HALF.contains(s) ? 1 : 0});
      }
      tableBits("oracle", "transport_aviation_lots",
         "id kind design u0 u1 v0 v1 sign_u sign_v half", lotRows);

      Method nationMultM = findMethod(Airports.class, "nationMult", String.class);
      nationMultM.setAccessible(true);
      List<Object[]> priceRows = new ArrayList<>();
      for (String nation : new String[]{"ostrand", "tarnfell", "valemont", "ironhaven", "kaldera",
         "sunreach", "other", ""}) {
         double mult = (Double)nationMultM.invoke(null, nation);
         for (String kind : new String[]{"aerospace", "hangar", "test_site"}) {
            long base = kind.equals("aerospace") ? 10000000L : (kind.equals("hangar") ? 2500000L : 1200000L);
            long price = Math.round(base * mult / 10000.0) * 10000L;
            priceRows.add(new Object[]{nation, kind, mult, price});
         }
      }
      tableBits("oracle", "transport_aviation_prices", "nation kind mult price", priceRows);

      List<Object[]> apRows = new ArrayList<>();
      int[] orients = {0, 1, 2, 3};
      int[][] pts = {{0, 0}, {12, -7}, {-9, 15}};
      for (int o : orients) {
         Ap a = new Ap();
         a.o = o; a.ox = 100; a.oz = -40; a.y = 70;
         a.fp = new int[]{60, -80, 140, 0};
         for (int[] p : pts) {
            apRows.add(new Object[]{o, a.o, a.ox, a.oz, a.y, p[0], p[1], a.wx(p[0], p[1]),
               a.wz(p[0], p[1]), a.du().getName(), a.dv().getName(), a.fp[0], a.fp[1], a.fp[2],
               a.fp[3], a.cx(), a.cz()});
         }
      }
      tableBits("oracle", "transport_aviation_ap",
         "scenario o ox oz y u v wx wz du dv fp0 fp1 fp2 fp3 cx cz", apRows);

      Method weightM = findMethod(Airports.class, "weight", Ap.class, int.class, int.class);
      weightM.setAccessible(true);
      Method blendOnM = findMethod(Airports.class, "blendOn", Ap.class);
      blendOnM.setAccessible(true);
      Class<?> airCheckC = Class.forName("net.indcomplex.aviation.AirCheck");
      Method joinsM = findMethod(airCheckC, "joins", Ap.class, int.class, int.class);
      joinsM.setAccessible(true);
      List<Object[]> weightRows = new ArrayList<>();
      List<Object[]> joinRows = new ArrayList<>();
      Object[][] wCfgs = {
         {0, 0, 100, 80, 70, 0, new int[][]{}},
         {0, 0, 100, 80, 70, 3, new int[][]{{50, -20, 70}, {50, 40, 72}, {50, 100, 76}}},
         {-80, -60, 80, 60, 64, 3, new int[][]{{100, 0, 66}, {0, 0, 64}, {-100, 0, 62}}},
         {10, 10, 70, 70, 55, 2, new int[][]{{0, 40, 56}, {80, 40, 60}}}
      };
      int[][] wQueries = {{0, 0}, {50, 40}, {110, 40}, {100, 100}, {50, 120}, {120, 100}, {0, 0}};
      for (int ci = 0; ci < wCfgs.length; ci++) {
         int x0 = (Integer)wCfgs[ci][0];
         int z0 = (Integer)wCfgs[ci][1];
         int x1 = (Integer)wCfgs[ci][2];
         int z1 = (Integer)wCfgs[ci][3];
         int y = (Integer)wCfgs[ci][4];
         int nlinks = (Integer)wCfgs[ci][5];
         int[][] links = (int[][])wCfgs[ci][6];
         int[][] qs = ci == 2 ? new int[][]{{0, 0}, {100, 5}, {90, 9}, {0, 20}, {-90, -10}, {0, 80}}
            : (ci == 3 ? new int[][]{{10, 10}, {40, 40}, {80, 40}, {40, -5}, {90, 40}, {40, 80}, {0, 40}}
               : new int[][]{{0, 0}, {50, 40}, {50, 0}, {55, 35}, {20, 40}, {100, 60}, {50, 120}});
         for (int[] qx : qs) {
            Ap a = new Ap();
            a.id = "syn" + ci; a.o = 0; a.ox = 0; a.oz = 0; a.y = y; a.fp = new int[]{x0, z0, x1, z1};
            if (nlinks > 0) {
               a.link = new int[nlinks][3];
               for (int i = 0; i < nlinks; i++) {
                  a.link[i][0] = links[i][0]; a.link[i][1] = links[i][1]; a.link[i][2] = links[i][2];
               }
            }
            boolean blend = (Boolean)blendOnM.invoke(null, a);
            double[] w = (double[])weightM.invoke(null, a, qx[0], qx[1]);
            weightRows.add(new Object[]{
               ci, x0, z0, x1, z1, y, blend ? 1 : 0, nlinks,
               nlinks > 0 ? links[0][0] : 0, nlinks > 0 ? links[0][1] : 0, nlinks > 0 ? links[0][2] : 0,
               nlinks > 1 ? links[1][0] : 0, nlinks > 1 ? links[1][1] : 0, nlinks > 1 ? links[1][2] : 0,
               nlinks > 2 ? links[2][0] : 0, nlinks > 2 ? links[2][1] : 0, nlinks > 2 ? links[2][2] : 0,
               qx[0], qx[1], w[0], w[1], (int)w[2]});
            boolean jn = (Boolean)joinsM.invoke(null, a, qx[0], qx[1]);
            joinRows.add(new Object[]{ci, x0, z0, x1, z1, nlinks,
               nlinks > 0 ? links[nlinks - 1][0] : 0, nlinks > 0 ? links[nlinks - 1][1] : 0,
               qx[0], qx[1], jn ? 1 : 0});
         }
      }
      tableBits("oracle", "transport_aviation_weight",
         "scenario x0 z0 x1 z1 y blend nlinks lx0 lz0 ly0 lx1 lz1 ly1 lx2 lz2 ly2 x z w ty road",
         weightRows);
      tableBits("oracle", "transport_aviation_joins",
         "scenario x0 z0 x1 z1 nlink lx lz x z joins", joinRows);

      List<Object[]> planeRows = new ArrayList<>();
      String[] planeIds = {"civil_plane", "private_jet", "passenger_airliner"};
      String[] planeMethods = {"cruise", "accel", "rotateAt", "stall", "yawRate", "pitchRate",
         "pitchLimit", "maxHealth", "maxSeats", "modelScale", "cullRadius", "engineSoundPitch"};
      for (String id : planeIds) {
         Entity e = type(id).create(level);
         if (e == null) continue;
         Object[] row = new Object[13];
         row[0] = id;
         for (int m = 0; m < planeMethods.length; m++) {
            row[m + 1] = call(e, planeMethods[m], new Class<?>[0]);
         }
         planeRows.add(row);
      }
      tableBits("oracle", "transport_civil_plane",
         "id cruise accel rotate stall yaw_rate pitch_rate pitch_limit health seats scale cull engine",
         planeRows);

      Probe flightProbe = new Probe(level, "flight_tick_probe");
      List<Object[]> flightRows = new ArrayList<>();
      BlockPos farDest = new BlockPos(10000, 64, 10000);
      List<ServerPlayer> flightPs = new ArrayList<>();
      flightPs.add(flightProbe);
      int[] flightDurs = {100, 200, 1000};
      int[] flightTs = {0, 1, 2, 20, 24, 40, 60, 61, 70, 100, 140, 145, 199, 200, 201, 999, 1000, 1001};
      for (int dur : flightDurs) {
         for (int t : flightTs) {
            flightProbe.notes.clear();
            boolean done = Flights.tick(level.getServer(), farDest, t, dur, flightPs);
            flightRows.add(new Object[]{t, dur, done ? 1 : 0, String.join("|", flightProbe.notes)});
         }
      }
      tableBits("oracle", "transport_flight_tick", "t dur done notes", flightRows);

      List<Object[]> droneTypeRows = new ArrayList<>();
      for (DroneType t : DroneType.values()) {
         droneTypeRows.add(new Object[]{t.id, t.width, t.height, t.topSpeed, t.climb, t.range,
            t.batterySeconds, t.batteryTicks(), t.health, t.fixedWing ? 1 : 0, t.title()});
      }
      tableBits("oracle", "transport_drone_types",
         "id width height top_speed climb range battery_seconds battery_ticks health fixed_wing title",
         droneTypeRows);

      List<Object[]> batteryRows = new ArrayList<>();
      Item quadItem = DroneType.QUAD.item();
      DroneItem quadDrone = (DroneItem)quadItem;
      float[] bats = {-0.1f, 0.0f, 0.001f, 0.079f, 0.08f, 0.1999f, 0.2f, 0.4999f, 0.5f, 0.998f,
         0.999f, 1.0f, 1.2f};
      for (float b : bats) {
         ItemStack st = new ItemStack(quadItem);
         DroneItem.setBattery(st, b);
         float batt = DroneItem.battery(st);
         ItemStack st2 = new ItemStack(quadItem);
         DroneItem.setBattery(st2, batt + 0.0033333334F);
         float recharge = DroneItem.battery(st2);
         int pct = Math.round(batt * 100.0F);
         int rmin = Math.max(1, Math.round((1.0F - batt) * 6000.0F / 1200.0F));
         boolean launchOk = batt >= 0.08F;
         batteryRows.add(new Object[]{b, batt, quadDrone.isBarVisible(st) ? 1 : 0,
            quadDrone.getBarWidth(st), quadDrone.getBarColor(st), pct, recharge, rmin,
            launchOk ? 1 : 0});
      }
      tableBits("oracle", "transport_drone_battery",
         "b battery_out bar_visible bar_width bar_color pct recharge_out recharge_min launch_ok",
         batteryRows);
   }

}
