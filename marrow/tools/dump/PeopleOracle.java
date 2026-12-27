package icdump;

import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Pair;
import java.io.DataInputStream;
import java.io.InputStream;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Planned;
import net.indcomplex.factions.Nation;
import net.indcomplex.factions.NewNations;
import net.indcomplex.people.People;
import net.indcomplex.people.PeopleNames;
import net.indcomplex.routines.Glow;
import net.indcomplex.routines.Hours;
import net.indcomplex.routines.RoutData;
import net.indcomplex.routines.Routine;
import net.indcomplex.routines.Zones;
import net.indcomplex.stores.StoreBuilder;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.Dialogue;
import net.indcomplex.townlife.District;
import net.indcomplex.townlife.Ledger;
import net.indcomplex.townlife.Lines;
import net.indcomplex.townlife.Plot;
import net.indcomplex.townlife.Residents;
import net.indcomplex.townlife.Style;
import net.indcomplex.townlife.TownData;
import net.indcomplex.townlife.TownLife;
import net.indcomplex.townlife.TownNpc;
import net.indcomplex.world.IndustrialNpc;
import net.indcomplex.world.WorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.LevelTickAccess;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.level.storage.WritableLevelData;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.particles.ParticleOptions;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.JobGate;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.machine.SpecialJobs;
import net.indcomplex.orders.WorkerJob;
import net.indcomplex.security.SecItems;
import net.indcomplex.security.Wanted;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.shop.ShopServer;
import net.indcomplex.stores.StoreData;
import net.indcomplex.stores.Stores;
import net.indcomplex.townlife.NetworkData;
import net.indcomplex.townlife.Talk;
import net.indcomplex.world.World;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.neoforged.neoforge.common.util.FakePlayer;

/** Expected people values and data tables computed by the original mod on the VPS. */
@Mod("icpeopleoracle")
public class PeopleOracle {
   static final Path ORACLE = Path.of("oracle");
   static final Path PEOPLE = Path.of("people");
   static String nationsHook = null;
   static int standingHook = 0;

   static boolean started = false;
   static final TownNpc[] preHelpers = new TownNpc[8];

   public PeopleOracle() {
      NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
         try {
            ServerLevel lv = e.getServer().overworld();
            for (int cx = 0; cx <= 2; cx++) for (int cz = 0; cz <= 2; cz++) lv.getChunk(cx, cz);
            for (int i = 0; i < preHelpers.length; i++) {
               TownNpc h = (TownNpc)Residents.NPC.get().create(lv);
               h.setId(2000 + i);
               h.setup("hidden", "H", "town_01", new BlockPos(0, 0, 0), "hidden", "");
               h.moveTo(0.5, 64.0, 0.5, 0.0F, 0.0F);
               lv.addFreshEntity(h);
               preHelpers[i] = h;
            }
         } catch (Throwable t) {
            t.printStackTrace();
         }
      });
      NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
         if (started) return;
         started = true;
         try {
            run(e.getServer().overworld());
            System.out.println("ICPEOPLEORACLE ok");
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("ICPEOPLEORACLE failed " + t);
         }
      });
   }

   static String cell(Object o) {
      if (o == null) return "";
      if (o instanceof Double || o instanceof Float) {
         String s = String.format(Locale.ROOT, "%.6f", ((Number)o).doubleValue());
         s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
         return s.equals("-0") || s.isEmpty() ? "0" : s;
      }
      return o.toString().replaceAll("[\\t\\r\\n]+", " ");
   }

   static void line(PrintWriter w, Object... cells) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < cells.length; i++) {
         if (i > 0) b.append('\t');
         b.append(cell(cells[i]));
      }
      w.print(b.toString());
      w.print('\n');
   }

   static PrintWriter open(Path dir, String name, String head) throws Exception {
      Files.createDirectories(dir);
      PrintWriter w = new PrintWriter(Files.newBufferedWriter(dir.resolve(name + ".tsv")));
      w.print(head.replace(' ', '\t') + "\n");
      return w;
   }

   static Field field(Class<?> c, String name) throws Exception {
      Field f = c.getDeclaredField(name);
      f.setAccessible(true);
      return f;
   }

   @SuppressWarnings("unchecked")
   static List<String> classStrings(Class<?> cls) throws Exception {
      String resource = cls.getName().replace('.', '/') + ".class";
      try (InputStream raw = cls.getClassLoader().getResourceAsStream(resource);
           DataInputStream in = new DataInputStream(raw)) {
         if (in.readInt() != 0xCAFEBABE) return List.of();
         in.readUnsignedShort();
         in.readUnsignedShort();
         int count = in.readUnsignedShort();
         String[] utf8 = new String[count];
         List<Integer> stringRefs = new ArrayList<>();
         for (int i = 1; i < count; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
               case 1 -> utf8[i] = in.readUTF();
               case 3, 4 -> in.skipBytes(4);
               case 5, 6 -> { in.skipBytes(8); i++; }
               case 7, 16, 19, 20 -> in.skipBytes(2);
               case 8 -> stringRefs.add(in.readUnsignedShort());
               case 9, 10, 11, 12, 17, 18 -> in.skipBytes(4);
               case 15 -> in.skipBytes(3);
               default -> throw new IllegalStateException("bad constant pool tag " + tag);
            }
         }
         List<String> out = new ArrayList<>();
         for (int ref : stringRefs) if (utf8[ref] != null) out.add(utf8[ref]);
         return out;
      }
   }

   /** Sets the time as a world that has just started would see it: 0.3.8 counts days itself, at most one per 6,000 ticks. */
   static void clock(ServerLevel level, long dayTime) {
      level.setDayTime(dayTime);
      try {
         net.indcomplex.core.Days.of(level);
         Object days = level.getServer().overworld().getDataStorage().get(new net.minecraft.world.level.saveddata.SavedData.Factory<net.indcomplex.core.Days>(
            () -> { throw new IllegalStateException(); }, (t, r) -> { throw new IllegalStateException(); }, null), "indc_days");
         Field day = net.indcomplex.core.Days.class.getDeclaredField("day");
         day.setAccessible(true);
         day.setLong(days, -1L);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }
   static final class FixedRandom extends Random {
      final int value;

      FixedRandom(int value) {
         super(0L);
         this.value = value;
      }

      @Override
      public int nextInt(int bound) {
         return bound <= 0 ? 0 : this.value % bound;
      }
   }

   static String packNpcs(List<Plot.NpcSpec> npcs) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < npcs.size(); i++) {
         if (i > 0) b.append('|');
         Plot.NpcSpec s = npcs.get(i);
         b.append(s.pos().getX()).append(',').append(s.pos().getY()).append(',').append(s.pos().getZ())
            .append(',').append(s.role()).append(',').append(s.skin() == null ? "" : s.skin())
            .append(',').append(s.name() == null ? "" : s.name()).append(',')
            .append(s.group() == null ? "" : s.group());
      }
      return b.toString();
   }

   static String biomeStyle(ServerLevel level, BlockPos p) throws Exception {
      Method m = District.class.getDeclaredMethod("biomeStyle", ServerLevel.class, BlockPos.class);
      m.setAccessible(true);
      return (String)m.invoke(null, level, p);
   }

   static Map<String, String> companyRows() {
      Map<String, String> rows = new LinkedHashMap<>();
      for (Companies.Company c : Companies.ALL.values()) rows.put(c.id(), c.name());
      for (String s : new String[]{
         "barrel", "bar", "casino", "gas", "gas_", "gas_station", "fuel", "police", "POLICE",
         "golden_spindle", "ledger_arms", "ledger_plants", "ironclad_security", "port_authority",
         "bluewater_shipping", "barrel_fuel", "my_bar", "mini_casino", "ostrand", "OSTRAND",
         "ostmark", "Ostmark", "valemont", "unknown", "", "stores_guns", "foo_barrel_works"
      }) rows.putIfAbsent(s, s);
      return rows;
   }

   @SuppressWarnings("unchecked")
   static Map<String, BlockPos> findBiomePositions(ServerLevel level) throws Exception {
      Map<String, BlockPos> styles = new LinkedHashMap<>();
      Map<String, BlockPos> paths = new LinkedHashMap<>();
      for (int radius = 512; radius <= 16384 && (styles.size() < 7 || paths.size() < 12); radius *= 2) {
         int step = radius <= 1024 ? 64 : 128;
         for (int x = -radius; x <= radius; x += step) {
            for (int z = -radius; z <= radius; z += step) {
               BlockPos p = new BlockPos(x, 64, z);
               Holder<Biome> h = level.getBiome(p);
               String path = h.unwrapKey().map(k -> k.location().getPath()).orElse("");
               String style = styleOfPath(path);
               if (!styles.containsKey(style)) styles.put(style, p);
               if (!paths.containsKey(path) && paths.size() < 24) paths.put(path, p);
            }
         }
      }
      // Verify through the original method once chunks exist at each chosen position.
      Map<String, BlockPos> verified = new LinkedHashMap<>();
      for (Map.Entry<String, BlockPos> e : styles.entrySet()) {
         BlockPos p = e.getValue();
         level.getChunk(p.getX() >> 4, p.getZ() >> 4);
         String got = biomeStyle(level, p);
         if (!got.equals(e.getKey())) {
            throw new IllegalStateException("biome style mismatch at " + p + " wanted " + e.getKey() + " got " + got);
         }
         verified.put(e.getKey(), p);
      }
      verified.put("__paths__", new BlockPos(paths.size(), 0, 0));
      // Keep path positions in a side map via a static field.
      PATH_POSITIONS.clear();
      for (Map.Entry<String, BlockPos> e : paths.entrySet()) PATH_POSITIONS.put(e.getKey(), e.getValue());
      STYLE_POSITIONS.clear();
      for (Map.Entry<String, BlockPos> e : verified.entrySet()) {
         if (!e.getKey().equals("__paths__")) STYLE_POSITIONS.put(e.getKey(), e.getValue());
      }
      return verified;
   }

   static final Map<String, BlockPos> PATH_POSITIONS = new LinkedHashMap<>();
   static final Map<String, BlockPos> STYLE_POSITIONS = new LinkedHashMap<>();

   static String styleOfPath(String id) {
      if (id.contains("desert")) return "desert";
      if (id.contains("badlands") || id.contains("mesa")) return "mesa";
      if (id.contains("snow") || id.contains("ice") || id.contains("frozen") || id.contains("taiga") || id.contains("grove")) return "snow";
      if (id.contains("swamp") || id.contains("mangrove")) return "swamp";
      if (id.contains("jungle")) return "jungle";
      if (!id.contains("beach") && !id.contains("ocean") && !id.contains("river")) return "temperate";
      return "coast";
   }

   @SuppressWarnings("unchecked")
   static void run(ServerLevel level) throws Exception {
      Files.createDirectories(ORACLE);
      Files.createDirectories(PEOPLE);

      // ---- Runtime data tables: all taken from the original classes on the server. ----
      try (PrintWriter w = open(PEOPLE, "regions", "region base_count")) {
         for (String region : People.REGIONS) line(w, region, People.baseCount(region));
      }
      try (PrintWriter w = open(PEOPLE, "variants", "job count")) {
         Map<String, Integer> variants = new TreeMap<>(People.VARIANTS);
         for (Map.Entry<String, Integer> e : variants.entrySet()) line(w, e.getKey(), e.getValue());
      }
      try (PrintWriter w = open(PEOPLE, "jobs", "order job keywords")) {
         Map<String, List<String>> grouped = new LinkedHashMap<>();
         for (String s : classStrings(People.class)) {
            if (!s.matches("[a-z]+")) continue;
            String job = People.jobOfRole(s);
            if (job.equals("civilian")) continue;
            List<String> words = grouped.computeIfAbsent(job, k -> new ArrayList<>());
            if (!words.contains(s)) words.add(s);
         }
         int order = 1;
         for (Map.Entry<String, List<String>> e : grouped.entrySet()) {
            line(w, order++, e.getKey(), String.join("|", e.getValue()));
         }
      }
      Field firstF = field(PeopleNames.class, "FIRST");
      Field lastF = field(PeopleNames.class, "LAST");
      Map<String, String[]> firstMap = (Map<String, String[]>)firstF.get(null);
      Map<String, String[]> lastMap = (Map<String, String[]>)lastF.get(null);
      try (PrintWriter w = open(PEOPLE, "name_first", "region index name")) {
         for (String region : People.REGIONS) {
            String[] first = firstMap.getOrDefault(region, firstMap.get("spawn"));
            for (int i = 0; i < first.length; i++) line(w, region, i, first[i]);
         }
      }
      try (PrintWriter w = open(PEOPLE, "name_last", "region index name")) {
         for (String region : People.REGIONS) {
            String[] last = lastMap.get(region);
            if (last == null) {
               Nation n = Nation.get(region);
               last = n == null ? lastMap.get("spawn") : n.names();
            }
            for (int i = 0; i < last.length; i++) line(w, region, i, last[i]);
         }
      }
      Set<String> routineOut = (Set<String>)field(Routine.class, "OUT_OF_SCOPE").get(null);
      Set<String> roleSet = new TreeSet<>();
      roleSet.add("resident");
      for (String s : classStrings(Dialogue.class)) {
         if (!s.matches("[a-z_]+")) continue;
         if (!Dialogue.roleTitle(s).equals("Resident")) roleSet.add(s);
      }
      try (PrintWriter data = open(PEOPLE, "roles", "role title armed routine_out");
           PrintWriter proof = open(ORACLE, "people_roles", "role title armed routine_out")) {
         for (String role : roleSet) {
            String title = Dialogue.roleTitle(role);
            boolean armed = TownNpc.ARMED.contains(role);
            boolean out = routineOut.contains(role);
            line(data, role, title, armed, out);
            line(proof, role, title, armed, out);
         }
      }
      Map<String, int[]> spans = new LinkedHashMap<>();
      for (int k = 0; k < 100; k++) {
         String role = Residents.roleFor(new FixedRandom(k), "resident");
         int[] span = spans.get(role);
         if (span == null) spans.put(role, new int[]{k, k});
         else span[1] = k;
      }
      try (PrintWriter w = open(PEOPLE, "spawn_roles", "min max role")) {
         for (Map.Entry<String, int[]> e : spans.entrySet()) line(w, e.getValue()[0], e.getValue()[1], e.getKey());
      }
      try (PrintWriter w = open(PEOPLE, "lines", "pool index text")) {
         for (Field f : Lines.class.getFields()) {
            if (!List.class.isAssignableFrom(f.getType())) continue;
            List<String> items = (List<String>)f.get(null);
            if (items == null) continue;
            for (int i = 0; i < items.size(); i++) line(w, f.getName(), i, items.get(i));
         }
      }
      Map<String, String[]> nationLines = (Map<String, String[]>)field(Dialogue.class, "NATION").get(null);
      try (PrintWriter w = open(PEOPLE, "nation_lines", "nation index text")) {
         Set<String> allNations = new TreeSet<>(nationLines.keySet());
         for (String nid : NewNations.IDS) allNations.add(nid);
         for (String nation : allNations) {
            String[] arr = nationLines.get(nation);
            if (arr == null) arr = NewNations.lines(nation);
            if (arr == null) continue;
            for (int i = 0; i < arr.length; i++) line(w, nation, i, arr[i]);
         }
      }
      try (PrintWriter w = open(PEOPLE, "hours", "key value")) {
         line(w, "open_tick", Hours.OPEN_TICK);
         line(w, "close_tick", Hours.CLOSE_TICK);
         line(w, "opens_at", Hours.opensAt());
      }
      Set<String> always = (Set<String>)field(Hours.class, "ALWAYS").get(null);
      try (PrintWriter w = open(PEOPLE, "open_kinds", "kind")) {
         for (String kind : new TreeSet<>(always)) line(w, kind);
      }
      try (PrintWriter w = open(PEOPLE, "companies", "id name kind skin sells")) {
         for (Companies.Company c : Companies.ALL.values()) {
            line(w, c.id(), c.name(), c.kind().name(), c.skin(), c.sells());
         }
      }
      try (PrintWriter w = open(PEOPLE, "nations", "id name")) {
         for (Nation n : Nation.list()) line(w, n.id(), n.name());
      }
      try (PrintWriter w = open(PEOPLE, "buildings", "type w d back")) {
         for (District.Type t : District.Type.values()) {
            line(w, t.name(), field(District.Type.class, "w").getInt(t),
               field(District.Type.class, "d").getInt(t), field(District.Type.class, "back").getInt(t));
         }
      }
      try (PrintWriter w = open(PEOPLE, "district_kinds", "kind on_road radius target half_road av_start av_len n_av")) {
         WorldData wd = WorldData.get(level);
         int savedLayout = wd.layout;
         for (String kind : new String[]{"capital", "spawn", "village", "town", "unknown"}) {
            for (int radius : new int[]{0, 4, 42, 56}) {
               for (int road = 0; road < 2; road++) {
                  wd.layout = road == 1 ? 2 : 0;
                  District d = new District(level, new BlockPos(0, 64, 0), null, kind, 1L, radius, "Town");
                  line(w, kind, road == 1, radius, field(District.class, "target").getInt(d),
                     field(District.class, "halfRoad").getInt(d), field(District.class, "avStart").getInt(d),
                     field(District.class, "avLen").getInt(d), field(District.class, "nAv").getInt(d));
               }
            }
         }
         wd.layout = savedLayout;
      }

      // ---- Oracle proof rows. ----
      try (PrintWriter w = open(ORACLE, "people_look", "msb lsb region job set number outfit")) {
         String[] jobs = new String[]{
            "civilian", "syndicate", "bandit", "insurgent", "banker", "clerk", "official", "miner",
            "worker", "officer", "trooper", "guard", "riot", "police", "doctor", "lab", "sailor",
            "farmer", "trader", "visitor"
         };
         for (int seed = 0; seed < 4; seed++) {
            Random r = new Random(7100L + seed * 97L);
            for (String region : People.REGIONS) {
               for (String job : jobs) {
                  long msb = r.nextLong();
                  long lsb = r.nextLong();
                  String[] picked = People.pick(new UUID(msb, lsb), region, job);
                  line(w, msb, lsb, region, job, picked[0], picked[1], picked[2]);
               }
            }
         }
      }
      try (PrintWriter w = open(ORACLE, "people_region_job", "kind key result")) {
         LinkedHashSet<String> regions = new LinkedHashSet<>(Arrays.asList(
            "", "ostrand", "valemont", "red_mesa", "verdant", "ironhaven", "brinehold", "saltmarsh",
            "tarnfell", "kaldera", "sunreach", "dust", "spawn", "dust_reckoning", "dust_other",
            "sandreach", "unknown", "Ostrand", "OSTRAND", "dust_", "dust_extra"
         ));
         regions.addAll(Nation.ALL.keySet());
         for (String input : regions) line(w, "region", input, People.regionOfNation(input));
         String[] roles = new String[]{
            "", "resident", "gossip", "informant", "trader", "buyer", "bartender", "clerk",
            "salesperson", "cashier", "fixer", "fence", "launderer", "dealer", "smuggler",
            "enforcer", "lookout", "thug", "banker", "teller", "exec", "official", "mayor",
            "manager", "miner", "machinist", "loader", "hauler", "worker", "engineer", "operator",
            "officer", "trooper", "soldier", "marine", "patrol", "guard", "swat", "riot",
            "police", "cop", "doctor", "medic", "nurse", "chemist", "scientist", "lab", "sailor",
            "harbor", "shipwright", "captain", "dock", "farmer", "rancher", "merchant", "vendor",
            "car_salesman", "UNKNOWN", "SalesPerson", "police_officer"
         };
         for (String role : roles) line(w, "job", role, People.jobOfRole(role));
      }
      try (PrintWriter w = open(ORACLE, "people_names", "nation seed name")) {
         LinkedHashSet<String> nations = new LinkedHashSet<>(Nation.ALL.keySet());
         nations.addAll(Arrays.asList(People.REGIONS));
         nations.addAll(Arrays.asList("dust_reckoning", "dust", "sandreach", "dust_other", "unknown", "", "OSTRAND"));
         for (String nation : nations) {
            for (int seed = 0; seed < 8; seed++) {
               line(w, nation, seed, PeopleNames.full(nation, new Random(seed)));
            }
         }
      }
      try (PrintWriter w = open(ORACLE, "people_role_for", "asked k role")) {
         for (int k = 0; k < 100; k++) line(w, "resident", k, Residents.roleFor(new FixedRandom(k), "resident"));
         for (String asked : new String[]{"gossip", "trader", "bartender", "custom", ""}) {
            line(w, asked, 0, Residents.roleFor(new FixedRandom(0), asked));
            line(w, asked, 50, Residents.roleFor(new FixedRandom(50), asked));
         }
      }
      try (PrintWriter w = open(ORACLE, "people_spawn",
         "x y z role group nation in_name in_skin has_home home_x home_y home_z out_name out_skin yaw_bits out_group out_nation out_home_x out_home_y out_home_z")) {
         Hooks.NationAt savedNationAt = Hooks.nationAt;
         Hooks.nationAt = (lv, p) -> {
            if (nationsHook == null || nationsHook.isEmpty()) return null;
            return nationsHook;
         };
         try {
            String[] roles = new String[]{
               "resident", "gossip", "informant", "trader", "buyer", "bartender", "clerk",
               "car_salesman", "fixer", "fence", "launderer", "dealer", "smuggler", "enforcer",
               "lookout", "thug", "unknown_role", "RESIDENT"
            };
            String[] groups = new String[]{"", "shop", "bar", "park", "ledger_1", "custom_group"};
            String[] nationList = new String[]{
               "", "ostrand", "valemont", "red_mesa", "verdant", "ironhaven", "brinehold", "saltmarsh",
               "tarnfell", "kaldera", "sunreach", "dust_reckoning", "dust", "sandreach", "unknown", "OSTRAND"
            };
            int[] xs = new int[]{0, -1, 1, -12345, 12345, 29999000, -29999000, 8, -17, 100000, -100000, 333};
            int[] ys = new int[]{-64, 0, 64, 65, 319};
            int[] zs = new int[]{0, -2, 1, -54321, 54321, -29999000, 29999000, 12, 44};
            for (int i = 0; i < 420; i++) {
               int x = xs[i % xs.length];
               int z = zs[(i / xs.length + i * 3) % zs.length];
               int y = ys[i % ys.length];
               BlockPos pos = new BlockPos(x, y, z);
               String role = roles[i % roles.length];
               String group = groups[(i / 7) % groups.length];
               String nation = nationList[(i / 11) % nationList.length];
               String inName = i % 4 == 0 || i % 4 == 1 ? "Custom_" + i : "";
               String inSkin = i % 4 == 0 || i % 4 == 2 ? "custom_" + (i % 9) : "";
               boolean hasHome = i % 3 != 0;
               BlockPos home = hasHome ? new BlockPos(x + (i % 13) - 6, y + (i % 3) - 1, z - (i % 11) + 5) : null;
               nationsHook = nation;
               TownNpc n = Residents.spawn(level, pos, role, inSkin.isEmpty() ? null : inSkin, inName.isEmpty() ? null : inName,
                  group, home);
               if (n == null) throw new IllegalStateException("spawn returned null");
               int yawBits = Float.floatToRawIntBits(n.getYRot());
               line(w, x, y, z, role, group, nation, inName, inSkin, hasHome ? 1 : 0,
                  home == null ? "" : home.getX(), home == null ? "" : home.getY(), home == null ? "" : home.getZ(),
                  n.npcName(), n.skin(), yawBits, n.groupName(), n.nationId(),
                  n.homePos().getX(), n.homePos().getY(), n.homePos().getZ());
               n.discard();
            }
         } finally {
            Hooks.nationAt = savedNationAt;
         }
      }
      try (PrintWriter w = open(ORACLE, "people_plot_spawn",
         "x y z asked group nation in_name in_skin out_role out_name out_skin yaw_bits out_group out_nation out_home_x out_home_y out_home_z")) {
         Hooks.NationAt savedNationAt = Hooks.nationAt;
         Hooks.nationAt = (lv, p) -> (nationsHook == null || nationsHook.isEmpty()) ? null : nationsHook;
         try {
            String[] askedList = new String[]{"resident", "gossip", "informant", "trader", "buyer", "clerk", "thug", "custom"};
            String[] groups = new String[]{"", "shop", "bar", "park", "ledger_1"};
            String[] nationList = new String[]{
               "", "ostrand", "valemont", "red_mesa", "verdant", "ironhaven", "brinehold", "saltmarsh",
               "tarnfell", "kaldera", "sunreach", "dust_reckoning", "unknown"
            };
            for (int cx = 0; cx <= 2; cx++) for (int cz = 0; cz <= 3; cz++) level.getChunk(cx, cz);
            for (int i = 0; i < 160; i++) {
               int x = (i % 10) * 3;
               int z = (i / 10) * 3;
               int y = 64;
               BlockPos pos = new BlockPos(x, y, z);
               String asked = askedList[i % askedList.length];
               String group = groups[(i / 5) % groups.length];
               String nation = nationList[(i / 7) % nationList.length];
               String inName = i % 5 == 0 ? "Plot_" + i : null;
               String inSkin = i % 4 == 0 ? "plot_skin_" + (i % 7) : null;
               nationsHook = nation;
               net.indcomplex.townlife.Plot.NpcSpec spec = new net.indcomplex.townlife.Plot.NpcSpec(pos, asked, inSkin, inName, group);
               Residents.spawnFromPlot(level, spec);
               // Find the just-spawned entity by id/pos; Residents.spawnFromPlot does not return it.
               TownNpc n = null;
               for (Entity candidate : level.getAllEntities()) {
                  if (candidate instanceof TownNpc tn && !candidate.isRemoved() && tn.blockPosition().equals(pos) && tn.groupName().equals(group)) {
                     n = tn;
                     break;
                  }
               }
               if (n == null) throw new IllegalStateException("plot spawn not found at " + pos);
               int yawBits = Float.floatToRawIntBits(n.getYRot());
               line(w, x, y, z, asked, group, nation, inName == null ? "" : inName, inSkin == null ? "" : inSkin,
                  n.role(), n.npcName(), n.skin(), yawBits, n.groupName(), n.nationId(),
                  n.homePos().getX(), n.homePos().getY(), n.homePos().getZ());
               n.discard();
            }
         } finally {
            Hooks.nationAt = savedNationAt;
         }
      }
      try (PrintWriter w = open(ORACLE, "people_hours", "tod hour minute clock")) {
         for (long tod : new long[]{-25000L, -1L, 0L, 1L, 999L, 1000L, 1250L, 6000L, 11500L, 13000L,
                                    14000L, 22500L, 23999L, 24000L, 25000L, 100000L}) {
            line(w, tod, Hours.hour(tod), Hours.minute(tod), Hours.clock(tod));
         }
      }
      FixedLevel fixed = new FixedLevel(level, 0L);
      try (PrintWriter w = open(ORACLE, "people_dayparts", "tod fixed night dusk dawn")) {
         long[] times = new long[]{-1L, 0L, 599L, 600L, 11499L, 11500L, 12999L, 13000L, 13499L, 13500L,
                                   22499L, 22500L, 22999L, 23000L, 23999L, 24000L, 25000L};
         for (long tod : times) {
            clock(level, tod);
            line(w, tod, "false", Hours.isNight(level), Hours.isDusk(level), Hours.isDawn(level));
            fixed.setDayTime(tod);
            line(w, tod, "true", Hours.isNight(fixed), Hours.isDusk(fixed), Hours.isDawn(fixed));
         }
      }
      try (PrintWriter w = open(ORACLE, "people_open", "tod fixed kind open")) {
         long[] times = new long[]{-1L, 0L, 13999L, 14000L, 23999L, 24000L, 25000L};
         Set<String> kinds = new TreeSet<>(always);
         kinds.addAll(Arrays.asList("", "shop", "unknown", "BAR", "bar", "casino", "online", "ledger"));
         for (long tod : times) {
            clock(level, tod);
            for (String kind : kinds) line(w, tod, "false", kind, Hours.isOpen(level, kind));
            fixed.setDayTime(tod);
            for (String kind : kinds) line(w, tod, "true", kind, Hours.isOpen(fixed, kind));
         }
      }
      try (PrintWriter w = open(ORACLE, "people_company", "company display open_early open_late open_fixed")) {
         Set<String> companyNames = new LinkedHashSet<>(companyRows().keySet());
         for (String company : companyNames) {
            String display;
            try {
               display = Hours.displayName(company);
            } catch (Throwable t) {
               display = "THROWS";
            }
            clock(level, 5000L);
            boolean early = Hours.companyOpen(level, company);
            clock(level, 15000L);
            boolean late = Hours.companyOpen(level, company);
            fixed.setDayTime(15000L);
            boolean frozen = Hours.companyOpen(fixed, company);
            line(w, company, display, early, late, frozen);
         }
      }
      try (PrintWriter w = open(ORACLE, "people_glow", "kind x y z tod day result result2")) {
         Method hashM = Glow.class.getDeclaredMethod("hash", int.class, int.class, int.class);
         hashM.setAccessible(true);
         int[] coords = new int[]{0, 1, -1, 7, 13, -17, 1024, -2048, 123456};
         for (int i = 0; i < 40; i++) {
            int x = coords[i % coords.length];
            int y = coords[(i * 3 + 1) % coords.length];
            int z = coords[(i * 5 + 2) % coords.length];
            line(w, "hash", x, y, z, "", "", hashM.invoke(null, x, y, z), "");
         }
         long[] tods = new long[]{-1L, 0L, 149L, 150L, 11800L, 12199L, 12200L, 13199L, 13200L, 17000L, 20000L, 22799L, 22800L, 23999L};
         for (int i = 0; i < 80; i++) {
            int x = coords[i % coords.length];
            int y = coords[(i * 7 + 3) % coords.length];
            int z = coords[(i * 11 + 5) % coords.length];
            long tod = tods[i % tods.length];
            BlockPos p = new BlockPos(x, y, z);
            line(w, "lamp", x, y, z, tod, "", Glow.lampOn(tod, p), "");
            line(w, "window", x, y, z, tod, "", Glow.windowOn(tod, p), "");
            line(w, "glass", x, y, z, "", "", Glow.convertGlass(p), "");
         }
         for (int day = -1; day <= 2; day++) {
            for (long tod : new long[]{0L, 699L, 700L, 11799L, 11800L, 14099L, 14100L, 22799L, 22800L, 23999L}) {
               clock(level, day * 24000L + tod);
               int ep = Glow.epoch(level);
               line(w, "epoch", "", "", "", tod, day, ep, Glow.transition(ep));
            }
         }
         clock(level, 0L);
      }
      try (PrintWriter w = open(ORACLE, "people_days", "restart day_time game_time day")) {
         ServerLevelData clockData = (ServerLevelData)level.getLevelData();
         long gameBefore = clockData.getGameTime();
         Random clockRandom = new Random(0xDA75L);
         for (int run = 0; run < 20; run++) {
            long dayTime = clockRandom.nextInt(200000);
            long gameTime = 1000000L + clockRandom.nextInt(100000);
            for (int i = 0; i < 30; i++) {
               clockData.setGameTime(gameTime);
               level.setDayTime(dayTime);
               if (i == 0) clock(level, dayTime);
               line(w, i == 0, dayTime, gameTime, net.indcomplex.core.Days.of(level));
               long pass = clockRandom.nextInt(5000);
               gameTime += pass;
               int kind = clockRandom.nextInt(5);
               // time runs, somebody sleeps, or an operator turns the clock back
               dayTime = kind < 3 ? dayTime + pass : kind == 3 ? (dayTime / 24000L + 1) * 24000L : Math.max(0, dayTime - 30000L);
            }
         }
         clockData.setGameTime(gameBefore);
         clock(level, 0L);
      }
      try (PrintWriter w = open(ORACLE, "people_zones_names", "kind name value")) {
         Method radiusM = Zones.class.getDeclaredMethod("radiusFor", String.class);
         radiusM.setAccessible(true);
         String[] names = new String[]{"Capital City", "town", "Exchange", "outpost", "Base",
            "Airfield", "outpost capital", "Town Exchange", "mill", "steelworks", "foundry",
            "smelter", "plant", "factory", "refinery", "industry", "industrial", "yard",
            "fab", "forge", "steel", "shipyard", "shop", "MINE", "FAB", "Mixed Works", ""};
         for (String name : names) {
            line(w, "radius", name, radiusM.invoke(null, name));
            line(w, "industrial", name, Zones.industrial(name));
         }
      }
      try (PrintWriter w = open(ORACLE, "people_avenues",
         "kind radius on_road cx cy cz gate_wait_in seed ready_mask blocked_mask result out_gate_wait chosen cursor avenues")) {
         WorldData wd = WorldData.get(level);
         int savedLayout = wd.layout;
         Method chooseM = District.class.getDeclaredMethod("chooseAvenues");
         chooseM.setAccessible(true);
         Method readyM = ChunkGate.class.getMethod("ready", ServerLevel.class, int.class, int.class, int.class, int.class);
         Method checkM = Builder.class.getDeclaredMethod("checkRect", ServerLevel.class, int.class, int.class,
            int.class, int.class, int.class);
         checkM.setAccessible(true);
         Field gateWaitF = field(District.class, "gateWait");
         Field avenuesF = field(District.class, "avenues");
         Field chosenF = field(District.class, "chosen");
         Field cursorF = field(District.class, "cursor");
         String[][] setups = new String[][]{
            {"town", "0", "false", "12", "64", "12", "0", "1"},
            {"town", "0", "false", "20", "64", "20", "0", "2"},
            {"town", "0", "false", "-12", "64", "12", "0", "3"},
            {"village", "0", "false", "12", "64", "12", "0", "1"},
            {"capital", "42", "false", "76", "64", "12", "0", "1"},
            {"spawn", "56", "false", "12", "64", "12", "0", "1"},
            {"spawn", "56", "true", "76", "64", "12", "0", "1"},
            {"town", "42", "false", "42", "64", "42", "0", "1"}};
         for (String[] s : setups) {
            String kind = s[0];
            int radius = Integer.parseInt(s[1]);
            boolean onRoad = Boolean.parseBoolean(s[2]);
            int cx = Integer.parseInt(s[3]);
            int cy = Integer.parseInt(s[4]);
            int cz = Integer.parseInt(s[5]);
            int gw = Integer.parseInt(s[6]);
            long seed = Long.parseLong(s[7]);
            wd.layout = onRoad ? 2 : 0;
            District d = new District(level, new BlockPos(cx, cy, cz), null, kind, seed, radius, "Town");
            gateWaitF.setInt(d, gw);
            int avStart = field(District.class, "avStart").getInt(d);
            int readyMask = 0;
            int blockedMask = 0;
            for (int dir = 0; dir < 4; dir++) {
               if ((kind.equals("spawn") && dir == 0) || (onRoad && dir != 2)) continue;
               int dx = dir == 0 ? 1 : (dir == 2 ? -1 : 0);
               int dz = dir == 1 ? 1 : (dir == 3 ? -1 : 0);
               int bx = cx + dx * avStart;
               int bz = cz + dz * avStart;
               boolean ready = (Boolean)readyM.invoke(null, level, bx - 3, bz - 3, bx + 3, bz + 3);
               if (ready) readyMask |= 1 << dir;
               Object site = null;
               if (ready) site = checkM.invoke(null, level, bx - 3, bz - 3, bx + 3, bz + 3, 4);
               if (site == null) blockedMask |= 1 << dir;
            }
            boolean result = (boolean)chooseM.invoke(d);
            List<int[]> avs = (List<int[]>)avenuesF.get(d);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < avs.size(); i++) {
               if (i > 0) b.append('|');
               int[] a = avs.get(i);
               b.append(a[0]).append(',').append(a[1]).append(',').append(a[2]).append(',').append(a[3]);
            }
            line(w, kind, radius, onRoad, cx, cy, cz, gw, seed, readyMask, blockedMask, result,
               gateWaitF.getInt(d), chosenF.getBoolean(d), cursorF.getDouble(d), b.toString());
         }
         wd.layout = savedLayout;
      }
      try (PrintWriter w = open(ORACLE, "people_store_plan",
         "kind look_in rot cx cy cz name_in name_out out_look ox oy oz prot seed door_x door_y door_z "
         + "till_x till_y till_z company clerk_x clerk_y clerk_z guard_on guard_x guard_y guard_z guard_post")) {
         Hooks.NpcSpawner savedNpc = Hooks.spawnNpc;
         Hooks.GuardSpawner savedGuard = Hooks.spawnGuard;
         try {
            Method shopNameM = StoreBuilder.class.getDeclaredMethod("shopName", String.class, int.class, String.class);
            shopNameM.setAccessible(true);
            Method palM = StoreBuilder.class.getDeclaredMethod("pal", String.class);
            palM.setAccessible(true);
            Method finishM = StoreBuilder.class.getDeclaredMethod("finish", ServerLevel.class, Plot.class,
               Class.forName("net.indcomplex.stores.StoreBuilder$Q"), String.class, int.class, BlockPos.class,
               BlockPos.class, String.class);
            finishM.setAccessible(true);
            Class<?> qClass = Class.forName("net.indcomplex.stores.StoreBuilder$Q");
            java.lang.reflect.Constructor<?> qCtor = qClass.getDeclaredConstructor(Plot.class, boolean.class);
            qCtor.setAccessible(true);
            Method qXM = qClass.getDeclaredMethod("X", int.class);
            qXM.setAccessible(true);
            Field queueF = field(Builder.class, "queue");
            Field jobPlotF = field(Builder.Job.class, "plot");
            Rotation[] rots = new Rotation[]{Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180,
               Rotation.COUNTERCLOCKWISE_90};
            String[] kinds = new String[]{"shop_bakery", "shop_grocery", "shop_guns"};
            final BlockPos[] clerkPos = new BlockPos[1];
            final String[] clerkCompany = new String[1];
            final String[] clerkRole = new String[1];
            final BlockPos[] guardPos = new BlockPos[1];
            final String[] guardPost = new String[1];
            Hooks.spawnNpc = (lv, p, c, r) -> {
               clerkPos[0] = p;
               clerkCompany[0] = c;
               clerkRole[0] = r;
               return null;
            };
            Hooks.spawnGuard = (lv, p, o, post) -> {
               guardPos[0] = p;
               guardPost[0] = post;
               return null;
            };
            int row = 0;
            for (String kind : kinds) {
               for (int look = 0; look < 4; look++) {
                  for (int rot = 0; rot < 4; rot++) {
                     int cx = (row * 13) % 200 - 100;
                     int cz = (row * 7) % 160 - 80;
                     int cy = 64 + (row % 3);
                     String nation = (row % 2 == 0) ? "ostrand" : "valemont";
                     String nameIn = (row % 5 == 0) ? "Custom Store " + row : null;
                     StoreBuilder.build(level, new BlockPos(cx, cy, cz), rots[rot], nation, nameIn, kind, look);
                     java.util.ArrayDeque<Builder.Job> queue =
                        (java.util.ArrayDeque<Builder.Job>)queueF.get(null);
                     Builder.Job last = queue.peekLast();
                     Plot p = (Plot)jobPlotF.get(last);
                     queue.clear();
                     String nameOut = (String)shopNameM.invoke(null, kind, look, nameIn);
                     Object q = qCtor.newInstance(p, (look & 1) == 1);
                     clerkPos[0] = null; guardPos[0] = null;
                     finishM.invoke(null, level, p, q, kind, look, p.wp(8, 1, 2), p.wp(10, 2, 9), nameOut);
                     BlockPos door = p.wp(8, 1, 2);
                     int tillLocal = kind.equals("shop_guns") && look == 3 ? 7 : 10;
                     int tillX = (Integer)qXM.invoke(q, tillLocal);
                     BlockPos till = p.wp(tillX, 2, 9);
                     line(w, kind, look, rot, cx, cy, cz, nameIn == null ? "" : nameIn, nameOut, look,
                        p.ox, p.oy, p.oz, p.rot, p.seed, door.getX(), door.getY(), door.getZ(),
                        till.getX(), till.getY(), till.getZ(), clerkCompany[0], clerkPos[0].getX(),
                        clerkPos[0].getY(), clerkPos[0].getZ(), guardPos[0] == null ? 0 : 1,
                        guardPos[0] == null ? 0 : guardPos[0].getX(), guardPos[0] == null ? 0 : guardPos[0].getY(),
                        guardPos[0] == null ? 0 : guardPos[0].getZ(), guardPost[0] == null ? "" : guardPost[0]);
                     row++;
                  }
               }
            }
            Random storeRandom = new Random(0x570A_3004L);
            for (int i = 0; i < 80; i++) {
               String kind = kinds[storeRandom.nextInt(kinds.length)];
               int look = storeRandom.nextInt(4);
               int rot = storeRandom.nextInt(4);
               int cx = storeRandom.nextInt(2001) - 1000;
               int cz = storeRandom.nextInt(2001) - 1000;
               int cy = 50 + storeRandom.nextInt(25);
               String nation = (storeRandom.nextBoolean()) ? "ostrand" : "valemont";
               String nameIn = (storeRandom.nextInt(5) == 0) ? "Random Store " + i : null;
               StoreBuilder.build(level, new BlockPos(cx, cy, cz), rots[rot], nation, nameIn, kind, look);
               java.util.ArrayDeque<Builder.Job> queue2 =
                  (java.util.ArrayDeque<Builder.Job>)queueF.get(null);
               Builder.Job last2 = queue2.peekLast();
               Plot p2 = (Plot)jobPlotF.get(last2);
               queue2.clear();
               String nameOut2 = (String)shopNameM.invoke(null, kind, look, nameIn);
               Object q2 = qCtor.newInstance(p2, (look & 1) == 1);
               clerkPos[0] = null; guardPos[0] = null;
               finishM.invoke(null, level, p2, q2, kind, look, p2.wp(8, 1, 2), p2.wp(10, 2, 9), nameOut2);
               BlockPos door2 = p2.wp(8, 1, 2);
               int tillLocal2 = kind.equals("shop_guns") && look == 3 ? 7 : 10;
               int tillX2 = (Integer)qXM.invoke(q2, tillLocal2);
               BlockPos till2 = p2.wp(tillX2, 2, 9);
               line(w, kind, look, rot, cx, cy, cz, nameIn == null ? "" : nameIn, nameOut2, look,
                  p2.ox, p2.oy, p2.oz, p2.rot, p2.seed, door2.getX(), door2.getY(), door2.getZ(),
                  till2.getX(), till2.getY(), till2.getZ(), clerkCompany[0], clerkPos[0].getX(),
                  clerkPos[0].getY(), clerkPos[0].getZ(), guardPos[0] == null ? 0 : 1,
                  guardPos[0] == null ? 0 : guardPos[0].getX(), guardPos[0] == null ? 0 : guardPos[0].getY(),
                  guardPos[0] == null ? 0 : guardPos[0].getZ(), guardPost[0] == null ? "" : guardPost[0]);
            }
         } finally {
            Hooks.spawnNpc = savedNpc;
            Hooks.spawnGuard = savedGuard;
         }
      }
      try (PrintWriter w = open(ORACLE, "people_district_pos", "cx cy cz dir u v x z")) {
         District probe = new District(level, new BlockPos(0, 64, 0), null, "town", 1L, 42, "Town");
         Method posM = District.class.getDeclaredMethod("pos", int.class, double.class, double.class);
         posM.setAccessible(true);
         int[] centers = new int[]{-10, 0, 15, 100};
         int[] dirs = new int[]{0, 1, 2, 3};
         double[] us = new double[]{-3.0, -0.5, 0.0, 2.5, 17.0, 120.0};
         double[] vs = new double[]{-7.0, -1.0, 0.0, 4.5, 11.0};
         for (int center : centers) {
            Field cf = field(District.class, "center");
            cf.set(probe, new BlockPos(center, 64, -center));
            for (int dir : dirs) {
               for (double u : us) {
                  for (double v : vs) {
                     int[] out = (int[])posM.invoke(probe, dir, u, v);
                     line(w, center, 64, -center, dir, u, v, out[0], out[1]);
                  }
               }
            }
         }
      }
      try (PrintWriter w = open(ORACLE, "people_district_pick", "kind built parks seed roll picked")) {
         Method pickM = District.class.getDeclaredMethod("pick");
         pickM.setAccessible(true);
         Field builtF = field(District.class, "built");
         Field parksF = field(District.class, "parkCount");
         String[] kinds = new String[]{"capital", "spawn", "town", "village", "other"};
         for (String kind : kinds) {
            for (int built : new int[]{0, 2, 3, 5}) {
               for (int parks : new int[]{0, 1}) {
                  for (int seed = 0; seed < 12; seed++) {
                     District d = new District(level, new BlockPos(0, 64, 0), null, kind, seed, 42, "Town");
                     builtF.setInt(d, built);
                     parksF.setInt(d, parks);
                     Object picked = pickM.invoke(d);
                     int roll = new Random(seed).nextInt(100);
                     line(w, kind, built, parks, seed, roll, picked.toString());
                  }
               }
            }
         }
      }
      try (PrintWriter w = open(ORACLE, "people_plot_plan",
         "kind label seed ox oy oz rot built variant count npcs has_bar bar_x bar_y bar_z")) {
         Method houseM = District.class.getDeclaredMethod("housePlot", ServerLevel.class, CompoundTag.class);
         houseM.setAccessible(true);
         Method frontM = Ledger.class.getDeclaredMethod("frontPlot", ServerLevel.class, CompoundTag.class);
         frontM.setAccessible(true);
         Method hideoutM = Ledger.class.getDeclaredMethod("hideoutPlot", ServerLevel.class, CompoundTag.class);
         hideoutM.setAccessible(true);
         String[] houseKinds = new String[]{"COTTAGE", "HOUSE", "ROW", "APART", "STORE", "CAFE", "LAUNDRY", "PARK"};
         long[] seeds = new long[]{1L, -7L, 1234567L, 987654321L};
         for (int hi = 0; hi < houseKinds.length; hi++) {
            String kind = houseKinds[hi];
            for (int ri = 0; ri < 4; ri++) {
               int rot = ri;
               int ox = (hi * 31 + ri * 7) - 90;
               int oy = 64 + (ri % 2);
               int oz = (hi * 17 - ri * 13) + 40;
               long seed = seeds[(hi + ri) % seeds.length];
               int built = (hi + ri) % 5;
               CompoundTag spec = new CompoundTag();
               spec.putString("t", "house");
               spec.putLong("c", new BlockPos(0, 64, 0).asLong());
               spec.putString("kind", kind);
               spec.putString("town", "Town");
               spec.putInt("ox", ox);
               spec.putInt("by", oy);
               spec.putInt("oz", oz);
               spec.putInt("rot", rot);
               spec.putLong("seed", seed);
               spec.putInt("built", built);
               Plot p = (Plot)houseM.invoke(null, level, spec);
               long variant = 0L;
               if (kind.equals("APART")) variant = 3 + Math.floorMod(p.h(2, 2), 3);
               else if (kind.equals("STORE")) variant = Math.floorMod(p.h(9, 9), 4);
               boolean bar = kind.equals("CAFE");
               BlockPos barPos = bar ? p.wp(7, 1, 4) : BlockPos.ZERO;
               line(w, "house", kind, seed, ox, oy, oz, rot, built, variant, p.npcs.size(),
                  packNpcs(p.npcs), bar, barPos.getX(), barPos.getY(), barPos.getZ());
            }
         }
         int[] fxs = new int[]{-11, 23, 100};
         int[] fzs = new int[]{5, -27, 200};
         for (int rot = 0; rot < 4; rot++) {
            for (int i = 0; i < 3; i++) {
               int ox = fxs[i];
               int oz = fzs[(i + rot) % fzs.length];
               int by = 60 + rot;
               CompoundTag spec = new CompoundTag();
               spec.putInt("ox", ox);
               spec.putInt("oz", oz);
               spec.putInt("by", by);
               spec.putInt("rot", rot);
               Plot p = (Plot)frontM.invoke(null, level, spec);
               long variant = Math.floorMod(p.h(1, 1), 4);
               line(w, "front", "front", p.seed, ox, by, oz, rot, 0, variant, p.npcs.size(),
                  packNpcs(p.npcs), false, 0, 0, 0);
            }
         }
         int[][] hideouts = new int[][]{{0, 0}, {-30, 17}, {123, -98}};
         for (int[] h : hideouts) {
            int cx = h[0];
            int cz = h[1];
            int by = 65;
            CompoundTag spec = new CompoundTag();
            spec.putInt("cx", cx);
            spec.putInt("cz", cz);
            spec.putInt("by", by);
            spec.putString("name", "Hideout Test");
            Plot p = (Plot)hideoutM.invoke(null, level, spec);
            line(w, "hideout", "hideout", p.seed, cx - 14, by, cz - 14, 0, 0, 0L, p.npcs.size(),
               packNpcs(p.npcs), false, 0, 0, 0);
         }
         Random plotRandom = new Random(0x91A7_3003L);
         for (int i = 0; i < 220; i++) {
            String kind = houseKinds[plotRandom.nextInt(houseKinds.length)];
            int rot = plotRandom.nextInt(4);
            int ox = plotRandom.nextInt(2001) - 1000;
            int oy = 40 + plotRandom.nextInt(50);
            int oz = plotRandom.nextInt(2001) - 1000;
            long seed = plotRandom.nextLong();
            int built = plotRandom.nextInt(8);
            CompoundTag spec = new CompoundTag();
            spec.putString("t", "house");
            spec.putLong("c", new BlockPos(0, 64, 0).asLong());
            spec.putString("kind", kind);
            spec.putString("town", "Town");
            spec.putInt("ox", ox);
            spec.putInt("by", oy);
            spec.putInt("oz", oz);
            spec.putInt("rot", rot);
            spec.putLong("seed", seed);
            spec.putInt("built", built);
            Plot p = (Plot)houseM.invoke(null, level, spec);
            long variant = 0L;
            if (kind.equals("APART")) variant = 3 + Math.floorMod(p.h(2, 2), 3);
            else if (kind.equals("STORE")) variant = Math.floorMod(p.h(9, 9), 4);
            boolean bar = kind.equals("CAFE");
            BlockPos barPos = bar ? p.wp(7, 1, 4) : BlockPos.ZERO;
            line(w, "house", kind, seed, ox, oy, oz, rot, built, variant, p.npcs.size(),
               packNpcs(p.npcs), bar, barPos.getX(), barPos.getY(), barPos.getZ());
         }
         for (int i = 0; i < 80; i++) {
            int ox = plotRandom.nextInt(2001) - 1000;
            int oz = plotRandom.nextInt(2001) - 1000;
            int by = 50 + plotRandom.nextInt(30);
            int rot = plotRandom.nextInt(4);
            CompoundTag spec = new CompoundTag();
            spec.putInt("ox", ox);
            spec.putInt("oz", oz);
            spec.putInt("by", by);
            spec.putInt("rot", rot);
            Plot p = (Plot)frontM.invoke(null, level, spec);
            long variant = Math.floorMod(p.h(1, 1), 4);
            line(w, "front", "front", p.seed, ox, by, oz, rot, 0, variant, p.npcs.size(),
               packNpcs(p.npcs), false, 0, 0, 0);
         }
         for (int i = 0; i < 40; i++) {
            int cx = plotRandom.nextInt(2001) - 1000;
            int cz = plotRandom.nextInt(2001) - 1000;
            int by = 55 + plotRandom.nextInt(20);
            CompoundTag spec = new CompoundTag();
            spec.putInt("cx", cx);
            spec.putInt("cz", cz);
            spec.putInt("by", by);
            spec.putString("name", "Hideout Test");
            Plot p = (Plot)hideoutM.invoke(null, level, spec);
            line(w, "hideout", "hideout", p.seed, cx - 14, by, cz - 14, 0, 0, 0L, p.npcs.size(),
               packNpcs(p.npcs), false, 0, 0, 0);
         }
      }
      try (PrintWriter w = open(ORACLE, "people_biome_style", "path style")) {
         Map<String, BlockPos> positions = findBiomePositions(level);
         for (Map.Entry<String, BlockPos> e : PATH_POSITIONS.entrySet()) {
            BlockPos p = e.getValue();
            level.getChunk(p.getX() >> 4, p.getZ() >> 4);
            line(w, e.getKey(), biomeStyle(level, p));
         }
         // Ensure each of the seven styles really returns its style.
         for (Map.Entry<String, BlockPos> e : positions.entrySet()) {
            if (e.getKey().startsWith("__")) continue;
            BlockPos p = e.getValue();
            level.getChunk(p.getX() >> 4, p.getZ() >> 4);
            line(w, "style:" + e.getKey(), biomeStyle(level, p));
         }
         for (Map.Entry<String, BlockPos> e : STYLE_POSITIONS.entrySet()) {
            BlockPos p = e.getValue();
            level.getChunk(p.getX() >> 4, p.getZ() >> 4);
            String path = level.getBiome(p).unwrapKey().map(k -> k.location().getPath()).orElse("");
            line(w, path, biomeStyle(level, p));
         }
      }
      // ---- Routine and schedule rows. ----
      try (PrintWriter w = open(ORACLE, "people_routine",
         "kind day_time npc_id role group px py pz hx hy hz nav_done has_goal goal seed passenger has_target "
         + "tc_has tc_x tc_y tc_z bars helpers w_has w_day wx wy wz l_has l_day lx ly lz b_has b_day bx by bz "
         + "handled moved tx ty tz speed walker out_goal out_w_has out_w_day out_wx out_wy out_wz "
         + "out_l_has out_l_day out_lx out_ly out_lz out_b_has out_b_day out_bx out_by out_bz")) {
         for (int cx = 0; cx <= 2; cx++) for (int cz = 0; cz <= 2; cz++) level.getChunk(cx, cz);
         TownData td = TownData.get(level);
         List<Long> savedBars = new ArrayList<>(td.bars);
         Hooks.TownCenter savedTownCenter = Hooks.townCenter;
         TownNpc[] helpers = preHelpers;
         for (int i = 0; i < helpers.length; i++) {
            if (helpers[i] == null) {
               TownNpc h = (TownNpc)Residents.NPC.get().create(level);
               h.setId(2000 + i);
               h.setup("hidden", "H", "town_01", new BlockPos(0, 0, 0), "hidden", "");
               h.moveTo(0.5, 0.0, 0.5, 0.0F, 0.0F);
               boolean added = level.addFreshEntity(h);
               System.out.println("ICPEOPLEORACLE helper " + i + " added=" + added);
               helpers[i] = h;
            }
         }
         int visCount = level.getEntitiesOfClass(TownNpc.class, new AABB(new BlockPos(0, 64, 0)).inflate(100, 50, 100)).size();
         int allCount = 0;
         for (Entity e : level.getAllEntities()) if (e instanceof TownNpc) allCount++;
         System.out.println("ICPEOPLEORACLE helpers visible=" + visCount + " all=" + allCount);
         Method scheduleM = Residents.class.getDeclaredMethod("schedule", TownNpc.class, ServerLevel.class);
         scheduleM.setAccessible(true);
         List<HelperSpec> base = new ArrayList<>();
         base.add(new HelperSpec(10, 64, 0, "resident", "shop"));
         base.add(new HelperSpec(25, 64, 4, "resident", "shop"));
         base.add(new HelperSpec(12, 64, 5, "resident", "park"));
         base.add(new HelperSpec(8, 64, 0, "resident", ""));
         base.add(new HelperSpec(9, 64, 0, "bartender", ""));
         base.add(new HelperSpec(20, 64, 0, "resident", ""));
         base.add(new HelperSpec(5, 64, 0, "resident", ""));
         base.add(new HelperSpec(3, 64, 4, "resident", ""));
         List<RCase> cases = new ArrayList<>();
         for (String role : new String[]{"thug", "enforcer", "lookout", "bartender", "clerk", "car_salesman",
            "fixer", "fence", "launderer", "dealer", "smuggler"}) {
            RCase c = new RCase();
            c.role = role;
            cases.add(c);
         }
         for (String group : new String[]{"bar", "custom"}) {
            RCase c = new RCase();
            c.role = "resident";
            c.group = group;
            c.helpers = new ArrayList<>(base);
            cases.add(c);
         }
         // Post branches: away window, bed selection, cache, home fallback.
         for (String group : new String[]{"shop", "park"}) {
            for (long t : new long[]{13999L, 14000L, 23299L, 23300L, 14184L, 14185L}) {
               RCase c = new RCase();
               c.npcId = 5;
               c.group = group;
               c.dayTime = t;
               c.helpers = new ArrayList<>(base);
               cases.add(c);
            }
            RCase c0 = new RCase();
            c0.group = group;
            c0.dayTime = 14000L;
            c0.helpers = new ArrayList<>(base);
            cases.add(c0);
            RCase c1 = new RCase();
            c1.group = group;
            c1.dayTime = 14000L;
            c1.helpers = new ArrayList<>(base);
            c1.hasBed = true;
            c1.bedDay = 0;
            c1.bx = 31; c1.by = 64; c1.bz = -9;
            cases.add(c1);
            RCase c2 = new RCase();
            c2.group = group;
            c2.dayTime = 30000L;
            c2.helpers = new ArrayList<>(base);
            c2.hasBed = true;
            c2.bedDay = 0;
            c2.bx = 31; c2.by = 64; c2.bz = -9;
            cases.add(c2);
         }
         // Non-post time branches for id 2 (stag 82, lunch 5534, leave 13906).
         long[] times2 = new long[]{0L, 81L, 82L, 1499L, 1500L, 5499L, 5500L, 5533L, 5534L, 6999L,
            7000L, 10799L, 10800L, 13799L, 13800L, 13905L, 13906L, 22999L, 23000L, 24000L};
         for (long t : times2) {
            RCase c = new RCase();
            c.npcId = 2;
            c.dayTime = t;
            c.helpers = new ArrayList<>(base);
            cases.add(c);
         }
         // Owl branch and other ids.
         for (int id : new int[]{0, 1, 4, 5, 6, 7, 9, 11, 12, -1, -4}) {
            RCase c = new RCase();
            c.npcId = id;
            c.dayTime = 13906L;
            c.helpers = new ArrayList<>(base);
            cases.add(c);
         }
         RCase owlBefore = new RCase();
         owlBefore.npcId = 9; owlBefore.dayTime = 16476L; owlBefore.helpers = new ArrayList<>(base);
         cases.add(owlBefore);
         RCase owlAt = new RCase();
         owlAt.npcId = 9; owlAt.dayTime = 16477L; owlAt.helpers = new ArrayList<>(base);
         cases.add(owlAt);
         // Work and town-center branches.
         for (int id : new int[]{10, 5, 11, 15}) {
            for (long t : new long[]{6000L, 30000L}) {
               RCase c = new RCase();
               c.npcId = id; c.dayTime = t; c.helpers = new ArrayList<>(base);
               c.tc = new BlockPos(3, 64, -2); c.hx = 2; c.hz = 3;
               cases.add(c);
            }
         }
         for (int tcX : new int[]{139, 140, -140, 0}) {
            RCase c = new RCase();
            c.npcId = 10; c.dayTime = 6000L; c.helpers = new ArrayList<>();
            c.tc = new BlockPos(tcX, 64, 0);
            cases.add(c);
         }
         RCase workCacheHit = new RCase();
         workCacheHit.npcId = 2; workCacheHit.dayTime = 6000L; workCacheHit.helpers = new ArrayList<>(base);
         workCacheHit.hasWork = true; workCacheHit.workDay = 0; workCacheHit.wx = 33; workCacheHit.wy = 64; workCacheHit.wz = 44;
         cases.add(workCacheHit);
         RCase workCacheMiss = new RCase();
         workCacheMiss.npcId = 2; workCacheMiss.dayTime = 30000L; workCacheMiss.helpers = new ArrayList<>(base);
         workCacheMiss.hasWork = true; workCacheMiss.workDay = 0; workCacheMiss.wx = 33; workCacheMiss.wy = 64; workCacheMiss.wz = 44;
         cases.add(workCacheMiss);
         RCase noHelpersWork = new RCase();
         noHelpersWork.npcId = 2; noHelpersWork.dayTime = 6000L;
         cases.add(noHelpersWork);
         // Lunch: bar priority, park fallback, work fallback, limit and strict nearest.
         for (int mode = 0; mode < 3; mode++) {
            RCase c = new RCase();
            c.npcId = 2; c.dayTime = 5600L;
            if (mode == 0) {
               c.helpers = new ArrayList<>(base);
               c.bars.add(new BlockPos(10, 64, 0));
            } else if (mode == 1) {
               c.helpers = new ArrayList<>(base);
               c.helpers.remove(0);
               c.helpers.remove(1);
               c.helpers.remove(2);
               c.helpers.add(new HelperSpec(12, 64, 5, "resident", "park"));
            } else {
               c.helpers = new ArrayList<>();
               c.tc = new BlockPos(0, 64, 0);
            }
            cases.add(c);
         }
         for (int dist : new int[]{159, 160, 161}) {
            RCase c = new RCase();
            c.npcId = 2; c.dayTime = 5600L; c.bars.add(new BlockPos(dist, 64, 0));
            cases.add(c);
         }
         RCase barTie = new RCase();
         barTie.npcId = 2; barTie.dayTime = 5600L;
         barTie.bars.add(new BlockPos(10, 64, 0));
         barTie.bars.add(new BlockPos(-10, 64, 0));
         cases.add(barTie);
         RCase barY = new RCase();
         barY.npcId = 2; barY.dayTime = 5600L;
         barY.bars.add(new BlockPos(0, 70, 0));
         cases.add(barY);
         for (int id : new int[]{4, 5, 6, 7, 8}) {
            RCase c = new RCase();
            c.npcId = id; c.dayTime = 11000L; c.helpers = new ArrayList<>(base);
            c.bars.add(new BlockPos(10, 64, 0));
            cases.add(c);
            RCase d = new RCase();
            d.npcId = id; d.dayTime = 11000L; d.helpers = new ArrayList<>(base);
            cases.add(d);
         }
         // Distance thresholds, cache days, move conditions and wander.
         for (int[] pos : new int[][]{{0,64,0},{2,64,0},{3,64,0},{1,65,2},{1,66,2}}) {
            RCase c = new RCase();
            c.npcId = 2; c.dayTime = 82L; c.px = pos[0]; c.py = pos[1]; c.pz = pos[2];
            cases.add(c);
         }
         for (int seed = 0; seed < 8; seed++) {
            RCase c = new RCase();
            c.npcId = 2; c.dayTime = 82L; c.seed = seed; c.px = 0; c.py = 64; c.pz = 0;
            cases.add(c);
        }
         RCase navDoneSame = new RCase();
         navDoneSame.npcId = 2; navDoneSame.dayTime = 0L; navDoneSame.px = 3; navDoneSame.navDone = true;
         navDoneSame.hasGoal = true; navDoneSame.goal = new BlockPos(0, 64, 0).asLong();
         cases.add(navDoneSame);
         RCase navNotDoneSame = new RCase();
         navNotDoneSame.npcId = 2; navNotDoneSame.dayTime = 0L; navNotDoneSame.px = 3; navNotDoneSame.navDone = false;
         navNotDoneSame.hasGoal = true; navNotDoneSame.goal = new BlockPos(0, 64, 0).asLong();
         cases.add(navNotDoneSame);
         RCase navNotDoneOther = new RCase();
         navNotDoneOther.npcId = 2; navNotDoneOther.dayTime = 0L; navNotDoneOther.px = 3; navNotDoneOther.navDone = false;
         navNotDoneOther.hasGoal = true; navNotDoneOther.goal = new BlockPos(5, 64, 0).asLong();
         cases.add(navNotDoneOther);
         // Schedule rows.
         for (String kindFlag : new String[]{"passenger", "target"}) {
            RCase c = new RCase();
            c.kind = "schedule"; c.role = "resident"; c.group = "bar"; c.dayTime = 6000L;
            c.helpers = new ArrayList<>(base);
            if (kindFlag.equals("passenger")) c.passenger = true; else c.hasTarget = true;
            cases.add(c);
         }
         for (int dist : new int[]{0, 3, 4}) {
            RCase c = new RCase();
            c.kind = "schedule"; c.role = "bartender"; c.group = "";
            c.dayTime = 6000L; c.px = dist;
            cases.add(c);
         }
         for (long t : new long[]{12799L, 12800L, 22999L, 23000L}) {
            for (int[] pos : new int[][]{{2,64,1},{2,64,2}}) {
               RCase c = new RCase();
               c.kind = "schedule"; c.role = "resident"; c.group = "bar";
               c.dayTime = t; c.px = pos[0]; c.py = pos[1]; c.pz = pos[2];
               cases.add(c);
            }
         }
         for (long t : new long[]{10800L, 12799L}) {
            for (int mode = 0; mode < 4; mode++) {
               RCase c = new RCase();
               c.kind = "schedule"; c.role = "resident"; c.group = "bar";
               c.dayTime = t; c.px = 4;
               if (mode == 0) c.bars.add(new BlockPos(10, 64, 0));
               else if (mode == 1) c.bars.add(new BlockPos(2, 64, 0));
               else if (mode == 2) c.bars.add(new BlockPos(200, 64, 0));
               else if (mode == 3) c.bars.add(new BlockPos(199, 64, 0));
               cases.add(c);
            }
         }
         for (int seed = 0; seed < 10; seed++) {
            RCase c = new RCase();
            c.kind = "schedule"; c.role = "resident"; c.group = "bar";
            c.dayTime = 6000L; c.seed = seed;
            cases.add(c);
         }
         for (int dist : new int[]{3, 4}) {
            RCase c = new RCase();
            c.kind = "schedule"; c.role = "trader"; c.group = "bar";
            c.dayTime = 6000L; c.px = dist;
            cases.add(c);
         }
         RCase schedGossip = new RCase();
         schedGossip.kind = "schedule"; schedGossip.role = "gossip"; schedGossip.group = "bar";
         schedGossip.dayTime = 6000L; schedGossip.seed = 3;
         cases.add(schedGossip);
         RCase schedFix = new RCase();
         schedFix.kind = "schedule"; schedFix.role = "fence"; schedFix.group = "bar";
         schedFix.dayTime = 6000L; schedFix.px = 2;
         cases.add(schedFix);
         Random routineRandom = new Random(0x50E0_1001L);
         int[] borderIds = new int[]{0, 1, 2, 3, 4, 5, 6, 8, 9, 17, 25, -1, -4};
         int borderCount = 0;
         for (int bid : borderIds) {
            long[] borders = new long[]{
               0L, 600L, 1500L, 5500L, 7000L, 10800L, 12800L, 13800L, 14000L, 23000L, 23300L,
               14000L + bid * 37L % 700L, 5500L + bid * 17L % 600L,
               13800L + bid * 53L % 1500L + (bid % 9 == 0 ? 2200L : 0L)
            };
            for (long b : borders) {
               for (int delta = -1; delta <= 1; delta++) {
                  for (int dayOff = 0; dayOff <= 1; dayOff++) {
                     RCase c = randomRoutineCase(routineRandom);
                     c.dayTime = b + delta + dayOff * 24000L;
                     c.npcId = bid;
                     if (borderCount % 4 == 0) {
                        c.kind = "schedule";
                        String[] schedRoles = new String[]{"resident", "gossip", "trader", "bartender", "fence", "thug"};
                        c.role = schedRoles[borderCount % schedRoles.length];
                        c.group = (borderCount % 3 == 0) ? "bar" : (borderCount % 3 == 1 ? "" : "bar");
                     }
                     cases.add(c);
                     borderCount++;
                  }
               }
            }
         }
         while (cases.size() < 2000) cases.add(randomRoutineCase(routineRandom));
         int scheduled = 0;
         for (RCase c : cases) {
            emitRoutine(w, level, helpers, td, c, scheduleM);
            scheduled++;
         }
         long originalGameTime = ((ServerLevelData)level.getLevelData()).getGameTime();
         try (PrintWriter wi = open(ORACLE, "people_industrial",
            "npc_id role has_home px py pz hx hy hz hired shift_end gx gy gz nav_done game_time day_time "
            + "helpers b_has b_day bx by bz handled moved tx ty tz speed out_b_has out_b_day out_bx out_by out_bz")) {
            List<RCase> ics = new ArrayList<>();
            for (String role : new String[]{"worker", "clerk", "guard", "salesperson", "machinist", "trader"}) {
               for (long shift : new long[]{100L, 0L}) {
                  for (int gateX : new int[]{10, 2}) {
                     for (boolean navDone : new boolean[]{true, false}) {
                        RCase c = new RCase();
                        c.role = role; c.shift_end = shift; c.game_time = 50L;
                        c.gx = gateX; c.navDone = navDone; c.dayTime = 6000L;
                        ics.add(c);
                     }
                  }
               }
            }
            RCase hired = new RCase();
            hired.role = "worker"; hired.hired = true; hired.shift_end = 100; hired.game_time = 50;
            hired.gx = 10; ics.add(hired);
            RCase noHome = new RCase();
            noHome.role = "clerk"; noHome.has_home = false; ics.add(noHome);
            for (long t : new long[]{14144L, 14145L, 23299L, 23300L}) {
               for (String role : new String[]{"clerk", "salesperson"}) {
                  RCase c = new RCase();
                  c.npcId = 5; c.role = role; c.dayTime = t; c.helpers = new ArrayList<>(base);
                  ics.add(c);
               }
            }
            RCase atBed = new RCase();
            atBed.npcId = 5; atBed.role = "clerk"; atBed.dayTime = 14145L; atBed.px = 5;
            atBed.helpers = new ArrayList<>(base);
            ics.add(atBed);
            RCase cacheHit = new RCase();
            cacheHit.npcId = 5; cacheHit.role = "clerk"; cacheHit.dayTime = 14145L;
            cacheHit.helpers = new ArrayList<>();
            cacheHit.hasBed = true; cacheHit.bedDay = 0; cacheHit.bx = 30; cacheHit.by = 64; cacheHit.bz = 30;
            ics.add(cacheHit);
            RCase cacheMiss = new RCase();
            cacheMiss.npcId = 5; cacheMiss.role = "clerk"; cacheMiss.dayTime = 30000L;
            cacheMiss.helpers = new ArrayList<>(base);
            cacheMiss.hasBed = true; cacheMiss.bedDay = 0; cacheMiss.bx = 30; cacheMiss.by = 64; cacheMiss.bz = 30;
            ics.add(cacheMiss);
            RCase farHome = new RCase();
            farHome.npcId = 5; farHome.role = "clerk"; farHome.dayTime = 6000L; farHome.px = 4;
            ics.add(farHome);
            RCase outside = new RCase();
            outside.npcId = 5; outside.role = "clerk"; outside.dayTime = 14145L;
            outside.helpers.add(new HelperSpec(5, 100, 0, "resident", ""));
            ics.add(outside);
            RCase excluded = new RCase();
            excluded.npcId = 5; excluded.role = "clerk"; excluded.dayTime = 14145L;
            excluded.helpers.add(new HelperSpec(5, 64, 0, "bartender", ""));
            excluded.helpers.add(new HelperSpec(5, 64, 0, "resident", "shop"));
            ics.add(excluded);
            Random industrialRandom = new Random(0x1D05_2002L);
            int indBorder = 0;
            for (int bid : borderIds) {
               long[] borders = new long[]{
                  0L, 14000L, 23300L, 14000L + bid * 29L % 600L, 24000L
               };
               for (long b : borders) {
                  for (int delta = -1; delta <= 1; delta++) {
                     for (int dayOff = 0; dayOff <= 1; dayOff++) {
                        RCase c = randomIndustrialCase(industrialRandom);
                        c.dayTime = b + delta + dayOff * 24000L;
                        c.npcId = bid;
                        c.role = indBorder % 2 == 0 ? "clerk" : "salesperson";
                        c.shift_end = c.game_time - 1;
                        ics.add(c);
                        indBorder++;
                     }
                  }
               }
               for (int rIndex = 0; rIndex < 3; rIndex++) {
                  long[] gts = new long[]{50L, 100L, 200L};
                  for (long gt : gts) {
                     for (int delta = -1; delta <= 1; delta++) {
                        RCase c = randomIndustrialCase(industrialRandom);
                        c.game_time = gt;
                        c.shift_end = gt + delta;
                        c.role = rIndex == 0 ? "worker" : (rIndex == 1 ? "clerk" : "guard");
                        c.dayTime = 14000L + bid * 29L % 600L;
                        ics.add(c);
                     }
                  }
               }
            }
            while (ics.size() < 1000) ics.add(randomIndustrialCase(industrialRandom));
            int countI = 0;
            for (RCase c : ics) {
               emitIndustrial(wi, level, helpers, c, originalGameTime);
               countI++;
            }
            System.out.println("ICPEOPLEORACLE industrial rows " + countI);
         }
         for (TownNpc h : helpers) h.discard();
         td.bars.clear();
         td.bars.addAll(savedBars);
         Hooks.townCenter = savedTownCenter;
         townCenterHook = null;
         System.out.println("ICPEOPLEORACLE routine rows " + scheduled);
      }
      // ---- Flavor rows, with real style biomes and weather/time hooks. ----
      String[] styleList = new String[]{"desert", "snow", "jungle", "swamp", "coast", "mesa", "temperate"};
      Map<String, BlockPos> verifiedStyles = new LinkedHashMap<>();
      for (String style : styleList) {
         BlockPos p = STYLE_POSITIONS.get(style);
         if (p == null) throw new IllegalStateException("missing biome style " + style);
         level.getChunk(p.getX() >> 4, p.getZ() >> 4);
         if (!biomeStyle(level, p).equals(style)) throw new IllegalStateException("style mismatch " + style);
         verifiedStyles.put(style, p);
      }
      try (PrintWriter w = open(ORACLE, "people_flavor", "id role group nation day_time style thundering raining wanted standing line")) {
         Hooks.Wanted savedWanted = Hooks.isWanted;
         Hooks.Standing savedStanding = Hooks.standing;
         long originalTime = level.getDayTime();
         float wasRain = level.getRainLevel(1.0F);
         float wasThunder = level.getThunderLevel(1.0F);
         try {
            ServerPlayer player = FakePlayerFactory.get(level,
               new GameProfile(UUID.nameUUIDFromBytes("people-flavor-oracle".getBytes()), "OracleFlavor"));
            TownNpc n = Residents.NPC.get().create(level);
            if (n == null) throw new IllegalStateException("no npc");
            String[] nationList = new String[]{
               "", "ostrand", "valemont", "red_mesa", "verdant", "ironhaven", "brinehold", "saltmarsh",
               "tarnfell", "kaldera", "sunreach", "dust_reckoning", "dust", "sandreach", "unknown", "OSTRAND"
            };
            String[][] roleGroups = new String[][]{
               {"resident", ""}, {"resident", "bar"}, {"resident", "park"}, {"gossip", "bar"},
               {"gossip", ""}, {"bartender", ""}, {"bartender", "bar"}, {"trader", "shop"},
               {"buyer", "shop"}, {"clerk", "shop"}, {"thug", "ledger_1"}
            };
            long[] times = new long[]{-1L, 0L, 599L, 1499L, 1500L, 6000L, 12999L, 13000L, 22999L, 23000L, 23999L, 24000L};
            int[] standings = new int[]{-31, -30, 30, 31, 0};
            int id = 10000;
            int rowCount = 0;
            Set<String> seen = new LinkedHashSet<>();
            // helper via a small local list of specs, then call original for each.
            List<Object[]> specs = new ArrayList<>();
            for (String style : styleList) {
               for (int weather = 0; weather < 3; weather++) {
                  for (long dayTime : times) {
                     for (int wantedI = 0; wantedI < 2; wantedI++) {
                        for (int nationI = 0; nationI < 2; nationI++) {
                           String nation = nationList[(rowCount / 3) % nationList.length];
                           if (nationI == 1) nation = nationList[(rowCount * 7 + 3) % nationList.length];
                           String[] rg = roleGroups[rowCount % roleGroups.length];
                           int standing = standings[(rowCount / 7) % standings.length];
                           specs.add(new Object[]{style, weather, dayTime, wantedI == 1, nation, rg[0], rg[1], standing});
                           rowCount++;
                        }
                     }
                  }
               }
            }
            for (String nation : nationList) {
               for (String style : styleList) {
                  for (int weather = 0; weather < 3; weather++) {
                     for (int wantedI = 0; wantedI < 2; wantedI++) {
                        String[] rg = roleGroups[(rowCount / 5) % roleGroups.length];
                        long dayTime = times[(rowCount / 3) % times.length];
                        int standing = standings[(rowCount / 11) % standings.length];
                        specs.add(new Object[]{style, weather, dayTime, wantedI == 1, nation, rg[0], rg[1], standing});
                        rowCount++;
                     }
                  }
               }
            }
            for (String nation : nationList) {
               for (int standing : standings) {
                  for (int wantedI = 0; wantedI < 2; wantedI++) {
                     for (int ti = 0; ti < 2; ti++) {
                        String style = styleList[(rowCount + ti) % styleList.length];
                        int weather = (rowCount + ti) % 3;
                        long dayTime = times[(rowCount + ti * 3) % times.length];
                        String[] rg = roleGroups[(rowCount / 4) % roleGroups.length];
                        specs.add(new Object[]{style, weather, dayTime, wantedI == 1, nation, rg[0], rg[1], standing});
                        rowCount++;
                     }
                  }
               }
            }
            for (int gi = 0; gi < roleGroups.length; gi++) {
               for (String style : styleList) {
                  for (int weather = 0; weather < 3; weather++) {
                     for (int wantedI = 0; wantedI < 2; wantedI++) {
                        for (int ti = 0; ti < 4; ti++) {
                           String nation = nationList[(gi * 3 + ti + rowCount) % nationList.length];
                           long dayTime = times[(gi + ti * 2 + rowCount) % times.length];
                           int standing = standings[(gi + ti) % standings.length];
                           String[] rg = roleGroups[(gi + ti) % roleGroups.length];
                           specs.add(new Object[]{style, weather, dayTime, wantedI == 1, nation, rg[0], rg[1], standing});
                           rowCount++;
                        }
                     }
                  }
               }
            }
            for (Object[] s : specs) {
               String style = (String)s[0];
               int weather = (Integer)s[1];
               long dayTime = (Long)s[2];
               boolean wanted = (Boolean)s[3];
               String nation = (String)s[4];
               String role = (String)s[5];
               String group = (String)s[6];
               int standing = (Integer)s[7];
               Hooks.isWanted = p -> wanted;
               final int st = standing;
               Hooks.standing = new Hooks.Standing() {
                  @Override public int get(ServerPlayer p, String faction) { return st; }
                  @Override public void add(ServerPlayer p, String faction, int delta, String reason) {}
               };
               level.setRainLevel(weather >= 1 ? 1.0F : 0.0F);
               level.setThunderLevel(weather >= 2 ? 1.0F : 0.0F);
               clock(level, dayTime);
               BlockPos pos = verifiedStyles.get(style);
               n.setId(id);
               n.setup(role, "Oracle", "town_01", pos, group, nation);
               n.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
               String text = Dialogue.flavor(player, n);
               String actualStyle = biomeStyle(level, n.blockPosition());
               line(w, id, role, group, nation, level.getDayTime(), actualStyle, level.isThundering(),
                  level.isRaining(), wanted, standing, text);
               id += 137;
               if (id > 2000000000) id = 10000;
            }
         } finally {
            Hooks.isWanted = savedWanted;
            Hooks.standing = savedStanding;
            clock(level, originalTime);
            level.setRainLevel(wasRain);
            level.setThunderLevel(wasThunder);
         }
      }
      emitCommerce(level);
      emitWorkers(level);
      emitLedger(level);
      System.out.println("ICPEOPLEORACLE tables people=" + Files.list(PEOPLE).count());
   }

   static final class CapturePlayer extends FakePlayer {
      final List<String> chat = new ArrayList<>();
      final List<String> bar = new ArrayList<>();

      CapturePlayer(ServerLevel level, long id, String name) {
         super(level, new GameProfile(new UUID(0L, id), name));
      }

      public void sendSystemMessage(Component c) { this.chat.add(c.getString()); }
      public void sendSystemMessage(Component c, boolean overlay) { this.chat.add(c.getString()); }
      public void displayClientMessage(Component c, boolean actionbar) { this.bar.add(c.getString()); }
      void clearLog() { this.chat.clear(); this.bar.clear(); }
      String lastChat() { return this.chat.isEmpty() ? "" : this.chat.get(this.chat.size() - 1); }
      String lastBar() { return this.bar.isEmpty() ? "" : this.bar.get(this.bar.size() - 1); }
   }

   static final class FixedRandomSource implements RandomSource {
      int value;
      int lastBound;

      FixedRandomSource(int value) { this.value = value; }

      public RandomSource fork() { return new FixedRandomSource(this.value); }
      public PositionalRandomFactory forkPositional() { return null; }
      public void setSeed(long seed) {}
      public int nextInt() { return this.value; }
      public int nextInt(int bound) {
         this.lastBound = bound;
         return bound <= 0 ? 0 : ((this.value % bound) + bound) % bound;
      }
      public long nextLong() { return this.value; }
      public boolean nextBoolean() { return this.value != 0; }
      public float nextFloat() { return 0.0F; }
      public double nextDouble() { return 0.0; }
      public double nextGaussian() { return 0.0; }
   }

   static final class ChargeProbe implements Hooks.Money {
      long amount;
      String reason = "";
      int calls;
      boolean allow = true;

      public boolean charge(ServerPlayer p, long a, String r) {
         this.calls++;
         this.amount = a;
         this.reason = r;
         return this.allow;
      }

      void reset(boolean allow) {
         this.amount = 0;
         this.reason = "";
         this.calls = 0;
         this.allow = allow;
      }
   }

   static long cashValue(CapturePlayer player) {
      long total = 0;
      for (ItemStack stack : player.getInventory().items) {
         if (!stack.isEmpty() && SecItems.isLoot(stack)) total += SecItems.value(stack);
      }
      return total;
   }

   static void injectPlayer(ServerLevel level, CapturePlayer p) throws Exception {
      PlayerList pl = level.getServer().getPlayerList();
      ((List<ServerPlayer>)field(PlayerList.class, "players").get(pl)).add(p);
      ((Map<UUID, ServerPlayer>)field(PlayerList.class, "playersByUUID").get(pl)).put(p.getUUID(), p);
      ((List<ServerPlayer>)field(ServerLevel.class, "players").get(level)).add(p);
   }

   static void removePlayer(ServerLevel level, CapturePlayer p) throws Exception {
      PlayerList pl = level.getServer().getPlayerList();
      ((List<ServerPlayer>)field(PlayerList.class, "players").get(pl)).remove(p);
      ((Map<UUID, ServerPlayer>)field(PlayerList.class, "playersByUUID").get(pl)).remove(p.getUUID());
      ((List<ServerPlayer>)field(ServerLevel.class, "players").get(level)).remove(p);
   }

   static MachineType machineType(String id) {
      for (MachineType t : MachineType.values()) if (t.id.equals(id)) return t;
      return null;
   }

   static Item item(String id) {
      return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
   }

   static void emitCommerce(ServerLevel level) throws Exception {
      try (PrintWriter w = open(PEOPLE, "wages", "role wage")) {
         LinkedHashSet<String> roles = new LinkedHashSet<>(Arrays.asList(ShopServer.ROLES));
         roles.addAll(Arrays.asList("", "resident", "unknown_role"));
         for (String role : roles) line(w, role, ShopServer.wage(role));
      }
      try (PrintWriter w = open(PEOPLE, "worker_talk", "group index text")) {
         for (String name : new String[]{"TALK_SHOP", "TALK_CLERK", "TALK_MACH", "TALK_ANY"}) {
            String[] arr = (String[])field(IndustrialNpc.class, name).get(null);
            for (int i = 0; i < arr.length; i++) line(w, name, i, arr[i]);
         }
      }
      Method parseM = ShopRegistry.class.getDeclaredMethod("parse", String.class);
      parseM.setAccessible(true);
      try (PrintWriter w = open(ORACLE, "people_shop_parse", "input cycles")) {
         for (String s : new String[]{"5", "-1", "0", "abc", "", "1:2", "2147483648", "007", "-0", " 3", "+4"}) {
            line(w, s, parseM.invoke(null, s));
         }
      }
      Field randomField = field(Level.class, "random");
      RandomSource oldRandom = level.random;
      FixedRandomSource fixedRandom = new FixedRandomSource(0);
      randomField.set(level, fixedRandom);
      CapturePlayer probe = new CapturePlayer(level, 5001, "RobProbe");
      StoreData probeData = new StoreData();
      StoreData.Store probeStore = new StoreData.Store();
      probeStore.kind = "shop_grocery";
      probeStore.robbedAt = -999999L;
      probe.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item("indcomplex:bolt_cutters")));
      final long[] alarmRadius = new long[]{0};
      final String[] newsKind = new String[]{""};
      final String[] newsText = new String[]{""};
      Hooks.Alarm oldAlarm = Hooks.alarm;
      Hooks.NewsPoster oldNews = Hooks.postNews;
      Hooks.alarm = (lv, pos, sp, r) -> alarmRadius[0] = r;
      Hooks.postNews = (lv, kind, text, pos) -> { newsKind[0] = kind; newsText[0] = text.getString(); };
      Method robM = Stores.class.getDeclaredMethod("rob", ServerPlayer.class, ServerLevel.class, BlockPos.class,
         StoreData.Store.class, StoreData.class);
      robM.setAccessible(true);
      Field cooldownField = field(Stores.class, "cooldown");
      long oldCooldown = cooldownField.getLong(null);
      int probeCode = (Integer)robM.invoke(null, probe, level, new BlockPos(0, 64, 0), probeStore, probeData);
      long probeCash = cashValue(probe);
      long probeRange = fixedRandom.lastBound;
      int probeWanted = Wanted.level(probe);
      try (PrintWriter w = open(PEOPLE, "shop_rules", "key value")) {
         line(w, "chest_price", ShopServer.CHEST_PRICE);
         line(w, "queue_max", ShopRegistry.QUEUE_MAX);
         line(w, "licence_fee", Stores.LICENCE_FEE);
         line(w, "hated", field(Stores.class, "HATED").getInt(null));
      }
      cooldownField.setLong(null, oldCooldown);
      randomField.set(level, oldRandom);
      Hooks.alarm = oldAlarm;
      Hooks.postNews = oldNews;

      // ---- Store gun service and licence rows ----
      StoreData storeData = StoreData.get(level);
      List<StoreData.Store> savedStores = new ArrayList<>(storeData.stores);
      Map<UUID, Set<String>> savedLicences = new HashMap<>();
      for (Map.Entry<UUID, Set<String>> en : storeData.licences.entrySet()) savedLicences.put(en.getKey(), new HashSet<>(en.getValue()));
      storeData.stores.clear();
      storeData.licences.clear();
      Hooks.NationAt oldNation = Hooks.nationAt;
      Hooks.Wanted oldWanted = Hooks.isWanted;
      Hooks.Standing oldStanding = Hooks.standing;
      Hooks.MarketOpener oldOpen = Hooks.openMarket;
      Hooks.Money oldCharge = Hooks.charge;
      long originalDay = level.getDayTime();
      try {
         Method gunM = Stores.class.getDeclaredMethod("gunService", ServerPlayer.class);
         gunM.setAccessible(true);
         CapturePlayer gunPlayer = new CapturePlayer(level, 5002, "GunService");
         try (PrintWriter w = open(ORACLE, "people_store_gun",
            "day_time nation law wanted standing has_licence shop_open chat actionbar open_market")) {
            String[] nations = new String[]{"", "red_mesa", "valemont", "ostrand", "unknown_nation"};
            boolean[] wantedList = new boolean[]{false, true};
            int[] standings = new int[]{-61, -60, -59, 0};
            boolean[] licensed = new boolean[]{false, true};
            long[] times = new long[]{6000L, 13999L, 14000L, 15000L};
            int idx = 0;
            for (long time : times) {
               for (String nation : nations) {
                  String law = nation.isEmpty() ? "OPEN" : net.indcomplex.factions.Policy.of(nation).guns().name();
                  for (boolean wanted : wantedList) {
                     for (int standing : standings) {
                        if (wanted && standing != 0) continue;
                        for (boolean hasLic : licensed) {
                           if (idx % 3 != 0 && !hasLic) continue;
                           if (idx % 5 != 0 && wanted) continue;
                           clock(level, time);
                           storeData.licences.clear();
                           if (hasLic) {
                              storeData.licences.computeIfAbsent(gunPlayer.getUUID(), k -> new HashSet<>()).add(nation);
                           }
                           Hooks.nationAt = (lv, pos) -> nation;
                           Hooks.isWanted = p -> wanted;
                           final int st = standing;
                           Hooks.standing = new Hooks.Standing() {
                              public int get(ServerPlayer p, String f) { return st; }
                              public void add(ServerPlayer p, String f, int d, String r) {}
                           };
                           final String[] opened = new String[]{""};
                           Hooks.openMarket = (p, c, inPerson) -> opened[0] = c;
                           gunPlayer.clearLog();
                           gunM.invoke(null, gunPlayer);
                           boolean shopOpen = Hours.companyOpen(level, "stores_guns");
                           line(w, time, nation, law, wanted, standing, hasLic, shopOpen,
                              String.join("|", gunPlayer.chat), String.join("|", gunPlayer.bar), opened[0]);
                           idx++;
                        }
                     }
                  }
               }
            }
         }
         Method licenceM = Stores.class.getDeclaredMethod("buyLicence", ServerPlayer.class);
         licenceM.setAccessible(true);
         try (PrintWriter w = open(ORACLE, "people_store_licence",
            "near nation law wanted standing has_licence can_pay code chat licence_after charged reason")) {
            CapturePlayer buyer = new CapturePlayer(level, 5003, "LicenceBuyer");
            buyer.setPos(0.5, 64.0, 0.5);
            StoreData.Store shop = new StoreData.Store();
            shop.kind = "shop_guns";
            shop.door = new BlockPos(0, 64, 0).asLong();
            shop.till = new BlockPos(2, 64, 0).asLong();
            storeData.stores.clear();
            storeData.stores.add(shop);
            String[] nations = new String[]{"", "red_mesa", "valemont", "ostrand", "unknown_nation"};
            boolean[] nearList = new boolean[]{true, false};
            boolean[] wantedList = new boolean[]{false, true};
            int[] standings = new int[]{-61, -60, -59, 0};
            boolean[] licensed = new boolean[]{false, true};
            boolean[] payList = new boolean[]{true, false};
            int idx = 0;
            for (String nation : nations) {
               String law = nation.isEmpty() ? "OPEN" : net.indcomplex.factions.Policy.of(nation).guns().name();
               for (boolean near : nearList) {
                  for (boolean wanted : wantedList) {
                     for (int standing : standings) {
                        for (boolean hasLic : licensed) {
                           for (boolean canPay : payList) {
                              if (idx % 4 == 1) { idx++; continue; }
                              buyer.setPos(near ? 0.5 : 40.5, 64.0, 0.5);
                              storeData.licences.clear();
                              if (hasLic) {
                                 storeData.licences.computeIfAbsent(buyer.getUUID(), k -> new HashSet<>()).add(nation);
                              }
                              Hooks.nationAt = (lv, pos) -> nation;
                              Hooks.isWanted = p -> wanted;
                              final int st = standing;
                              Hooks.standing = new Hooks.Standing() {
                                 public int get(ServerPlayer p, String f) { return st; }
                                 public void add(ServerPlayer p, String f, int d, String r) {}
                              };
                              ChargeProbe probeCharge = new ChargeProbe();
                              probeCharge.allow = canPay;
                              Hooks.charge = probeCharge;
                              buyer.clearLog();
                              int code = (Integer)licenceM.invoke(null, buyer);
                              boolean after = storeData.hasLicence(buyer.getUUID(), nation);
                              line(w, near, nation, law, wanted, standing, hasLic, canPay, code,
                                 String.join("|", buyer.chat), after, probeCharge.amount, probeCharge.reason);
                              idx++;
                           }
                        }
                     }
                  }
               }
            }
            // explicit unaffordable licence rows for licensed nations
            for (String nation : new String[]{"valemont", "unknown_nation"}) {
               for (int standing : new int[]{-59, 0}) {
                  storeData.licences.clear();
                  buyer.setPos(0.5, 64.0, 0.5);
                  Hooks.nationAt = (lv, pos) -> nation;
                  Hooks.isWanted = p -> false;
                  final int st = standing;
                  Hooks.standing = new Hooks.Standing() {
                     public int get(ServerPlayer p, String f) { return st; }
                     public void add(ServerPlayer p, String f, int d, String r) {}
                  };
                  ChargeProbe probeCharge = new ChargeProbe();
                  probeCharge.allow = false;
                  Hooks.charge = probeCharge;
                  buyer.clearLog();
                  int code = (Integer)licenceM.invoke(null, buyer);
                  boolean after = storeData.hasLicence(buyer.getUUID(), nation);
                  line(w, true, nation, "LICENSED", false, standing, false, false, code,
                     String.join("|", buyer.chat), after, probeCharge.amount, probeCharge.reason);
               }
            }
         }
      } finally {
         Hooks.nationAt = oldNation;
         Hooks.isWanted = oldWanted;
         Hooks.standing = oldStanding;
         Hooks.openMarket = oldOpen;
         Hooks.charge = oldCharge;
         clock(level, originalDay);
         storeData.stores.clear();
         storeData.stores.addAll(savedStores);
         storeData.licences.clear();
         storeData.licences.putAll(savedLicences);
      }


      // ---- Shop queue pop rows using the real registry touch ----
      BlockPos machinePos = new BlockPos(512, 100, 512);
      level.getChunk(machinePos.getX() >> 4, machinePos.getZ() >> 4);
      MachineType popType = MachineType.MANUAL_LATHE;
      level.setBlock(machinePos, Machines.PRODUCTION.get(popType).get().defaultBlockState(), 3);
      ProductionMachineBlockEntity popBe = (ProductionMachineBlockEntity)level.getBlockEntity(machinePos);
      ShopRegistry shopReg = ShopRegistry.get(level.getServer());
      try (PrintWriter w = open(ORACLE, "people_shop_pop",
         "paused running in_process queue_in popped job_id cycles queue_out running_out")) {
         Field runningF = field(ProductionMachineBlockEntity.class, "running");
         Field inProcessF = field(ProductionMachineBlockEntity.class, "inProcess");
         Field jobIdF = field(ProductionMachineBlockEntity.class, "jobId");
         Field cyclesF = field(ProductionMachineBlockEntity.class, "cyclesLeft");
         shopReg.recs.clear();
         int[][] rows = new int[][]{
            {0, 0, 0}, {1, 0, 0}, {0, 1, 0}, {0, 0, 1}
         };
         String[] queues = new String[]{"", "shaft:3", "shaft:3|bushing:2", "shaft:abc", "bushing:-1", "bad_job:2"};
         int row = 0;
         for (String queueIn : queues) {
            for (int[] flags : rows) {
               if (queueIn.isEmpty() && flags[0] == 0) continue;
               if (row % 3 == 2 && !queueIn.startsWith("shaft")) { row++; continue; }
               String[] entries = queueIn.isEmpty() ? new String[0] : queueIn.split("\\|");
               boolean paused = flags[0] != 0;
               boolean running = flags[1] != 0;
               boolean inProcess = flags[2] != 0;
               shopReg.recs.clear();
               ShopRegistry.Rec rec = new ShopRegistry.Rec();
               rec.dim = level.dimension().location().toString();
               rec.pos = machinePos;
               rec.owner = probe.getUUID();
               rec.paused = paused;
               rec.queue.clear();
               for (String e : entries) rec.queue.add(e);
               shopReg.recs.put(rec.key(), rec);
               runningF.setBoolean(popBe, running);
               inProcessF.setBoolean(popBe, inProcess);
               jobIdF.set(popBe, "");
               cyclesF.setInt(popBe, 0);
               ShopRegistry.touchNow(popBe);
               String[] qout = rec.queue.toArray(new String[0]);
               line(w, paused, running, inProcess, queueIn, !java.util.Arrays.equals(entries, qout),
                  popBe.jobId(), popBe.cyclesLeft, String.join("|", qout), popBe.running());
               row++;
            }
         }
         shopReg.recs.clear();
      }
      level.setBlock(machinePos, Blocks.AIR.defaultBlockState(), 3);

      // ---- Shop actions rows ----
      Method actM = ShopServer.class.getDeclaredMethod("act", ServerPlayer.class, String.class, CompoundTag.class);
      actM.setAccessible(true);
      CapturePlayer ownerPlayer = new CapturePlayer(level, 5010, "ShopOwner");
      CapturePlayer otherPlayer = new CapturePlayer(level, 5011, "ShopOther");
      BlockPos recPos = new BlockPos(520, 100, 520);
      level.getChunk(recPos.getX() >> 4, recPos.getZ() >> 4);
      try (PrintWriter w = open(ORACLE, "people_shop_action",
         "action owned remote machine_type job_id cycles_present cycles queued paused_in job_valid can_run moved "
         + "moved_text rep_needed job_name result paused_out queue_out")) {
         ShopRegistry reg = ShopRegistry.get(level.getServer());
         reg.recs.clear();
         Job shaftJob = Jobs.get("shaft");
         MachineType lathe = MachineType.MANUAL_LATHE;
         MachineType mill = MachineType.MANUAL_MILL;
         Job lockedJob = null;
         MachineType lockedType = null;
         for (Job j : Jobs.all()) {
            if (j.id().startsWith("inspect:") || JobGate.repFor(j.output().get()) <= 0) continue;
            for (MachineType mt : MachineType.values()) {
               if (mt.canRun(j) && !SpecialJobs.moved(mt, j)) { lockedJob = j; lockedType = mt; break; }
            }
            if (lockedJob != null) break;
         }
         // action, owned, remote mode, machine type, job id, cycles(-999 absent), queueIn, pausedIn, playerRep
         List<Object[]> cases = new ArrayList<>();
         cases.add(new Object[]{"refresh", false, "none", "manual_lathe", "", -999, "", false});
         for (String a : new String[]{"run", "queue", "stop", "qclear", "resume"}) {
            cases.add(new Object[]{a, false, "none", "manual_lathe", "shaft", 2, "", false});
         }
         for (String a : new String[]{"run", "queue", "stop", "qclear", "resume"}) {
            cases.add(new Object[]{a, true, "none", "manual_lathe", "shaft", 2, "", false});
         }
         cases.add(new Object[]{"stop", true, "upg", "manual_lathe", "", -999, "", false});
         cases.add(new Object[]{"qclear", true, "upg", "manual_lathe", "", -999, "shaft:2|bushing:3", false});
         cases.add(new Object[]{"resume", true, "upg", "manual_lathe", "", -999, "", true});
         cases.add(new Object[]{"run", true, "upg", "manual_lathe", "shaft", 3, "", false});
         cases.add(new Object[]{"run", true, "upg", "manual_lathe", "shaft", -999, "", false});
         cases.add(new Object[]{"queue", true, "upg", "manual_lathe", "shaft", 2, "", false});
         cases.add(new Object[]{"queue", true, "upg", "manual_lathe", "bushing", 1, "shaft:1|shaft:2|shaft:3|shaft:4", false});
         cases.add(new Object[]{"queue", true, "upg", "manual_lathe", "shaft", 1, "shaft:1|shaft:2|shaft:3|shaft:4|bushing:2", false});
         cases.add(new Object[]{"run", true, "upg", "manual_mill", "shaft", 1, "", true});
         cases.add(new Object[]{"queue", true, "upg", "manual_mill", "shaft", 1, "", true});
         cases.add(new Object[]{"queue", true, "upg", "manual_lathe", "no_such_job", 1, "", false});
         cases.add(new Object[]{"run", true, "upg", "manual_lathe", "no_such_job", 1, "", false});
         if (lockedJob != null && lockedType != null) {
            cases.add(new Object[]{"run", true, "upg", lockedType.id, lockedJob.id(), 1, "", false});
            cases.add(new Object[]{"queue", true, "upg", lockedType.id, lockedJob.id(), 1, "", false});
         }
         cases.add(new Object[]{"run", true, "worker", "manual_lathe", "shaft", 1, "", false});
         int rowIdx = 0;
         for (Object[] c : cases) {
            String action = (String)c[0];
            boolean owned = (Boolean)c[1];
            String remote = (String)c[2];
            String typeId = (String)c[3];
            String jobId = (String)c[4];
            int cycles = (Integer)c[5];
            String queueIn = (String)c[6];
            boolean pausedIn = (Boolean)c[7];
            ShopRegistry.Rec rec = new ShopRegistry.Rec();
            rec.dim = level.dimension().location().toString();
            rec.pos = recPos;
            rec.owner = owned ? ownerPlayer.getUUID() : otherPlayer.getUUID();
            rec.paused = pausedIn;
            rec.snap = new CompoundTag();
            rec.snap.putString("typeId", typeId);
            rec.snap.putBoolean("upg", remote.equals("upg"));
            rec.queue.clear();
            if (!queueIn.isEmpty()) for (String e : queueIn.split("\\|")) rec.queue.add(e);
            reg.recs.clear();
            reg.recs.put(rec.key(), rec);
            IndustrialNpc worker = null;
            if (remote.equals("worker")) {
               worker = (IndustrialNpc)World.NPC.get().create(level);
               worker.setup("machinist_union", "machinist", "machinist", "W" + rowIdx, new BlockPos(0, 64, 0));
               worker.moveTo(recPos.getX() + 0.5, recPos.getY(), recPos.getZ() + 0.5, 0.0F, 0.0F);
               worker.hire(recPos, ownerPlayer.getUUID(), 0L);
               level.addFreshEntity(worker);
            }
            Job job = Jobs.get(jobId);
            MachineType mt = machineType(typeId);
            Job oldJob = job != null ? job : Jobs.retired(jobId);
            boolean moved = mt != null && SpecialJobs.moved(mt, oldJob);
            String movedText = moved ? SpecialJobs.movedText(oldJob) : "";
            boolean canRun = job != null && mt != null && mt.canRun(job);
            int repNeeded = job != null ? JobGate.repFor(job.output().get()) : 0;
            String jobName = job != null ? ShopRegistry.jobName(job) : "";
            CompoundTag d = new CompoundTag();
            d.putString("key", rec.key());
            if (!jobId.isEmpty()) d.putString("job", jobId);
            if (cycles != -999) d.putInt("cycles", cycles);
            String result = (String)actM.invoke(null, ownerPlayer, action, d);
            line(w, action, owned, remote, typeId, jobId, cycles != -999, cycles, queueIn, pausedIn,
               job != null, canRun, moved, movedText, repNeeded, jobName, result, rec.paused,
               String.join("|", rec.queue));
            if (worker != null) {
               worker.discard();
               level.getChunk(recPos.getX() >> 4, recPos.getZ() >> 4);
            }
            rowIdx++;
         }
         reg.recs.clear();
      }
   }

   static void loadArea(ServerLevel level, int x, int z, int radiusChunks) {
      int cx = x >> 4;
      int cz = z >> 4;
      for (int dx = -radiusChunks; dx <= radiusChunks; dx++) {
         for (int dz = -radiusChunks; dz <= radiusChunks; dz++) level.getChunk(cx + dx, cz + dz);
      }
   }

   static void discardIndustrialNear(ServerLevel level, BlockPos pos, double radius) {
      for (IndustrialNpc w : level.getEntitiesOfClass(IndustrialNpc.class, new AABB(pos).inflate(radius))) w.discard();
   }

   static void emitWorkers(ServerLevel level) throws Exception {
      Method smallTalkM = IndustrialNpc.class.getDeclaredMethod("smallTalk");
      smallTalkM.setAccessible(true);
      try (PrintWriter w = open(ORACLE, "people_smalltalk", "role uuid_lsb line")) {
         String[] roles = new String[]{"merchant", "salesperson", "dealer", "clerk", "banker", "agent", "exec",
            "officer", "machinist", "loader", "guard", "resident", "", "unknown_role"};
         long[] lsbs = new long[]{0L, 1L, 7L, 8L, 15L, 16L, 23L, 24L, 31L, 32L, -1L, -8L, -9L,
            1234567890123L, -1234567890123L};
         for (String role : roles) {
            for (long lsb : lsbs) {
               IndustrialNpc n = (IndustrialNpc)World.NPC.get().create(level);
               n.setup("machinist_union", role, "machinist", "Tester", new BlockPos(0, 64, 0));
               n.setUUID(new UUID(0x123456789abcdefL, lsb));
               String line = (String)smallTalkM.invoke(n);
               line(w, role, lsb, line);
               n.discard();
            }
         }
      }
      Method statusM = ShopServer.class.getDeclaredMethod("workerStatus", ServerPlayer.class, IndustrialNpc.class,
         ShopRegistry.class);
      statusM.setAccessible(true);
      ShopRegistry shopReg = ShopRegistry.get(level.getServer());
      shopReg.recs.clear();
      CapturePlayer workerPlayer = new CapturePlayer(level, 5020, "WorkerBoss");
      Field pausedF = field(IndustrialNpc.class, "paused");
      Field gaveUpF = field(IndustrialNpc.class, "gaveUpUntil");
      Field cantReachF = field(IndustrialNpc.class, "cantReach");
      Field orderStatusF = field(WorkerJob.class, "status");
      try (PrintWriter w = open(ORACLE, "people_worker_status",
         "role stuck has_machine paused order_status rec_found rec_type rec_job job_text mx my mz status")) {
         String[] roles = new String[]{"loader", "hauler", "salesperson", "guard", "machinist", "resident"};
         int[] modes = new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
         for (String role : roles) {
            for (int mode : modes) {
               if (mode > 3 && !role.equals("guard") && !role.equals("machinist") && !role.equals("resident")) continue;
               if (mode == 4 && !(role.equals("guard") || role.equals("machinist"))) continue;
               if (mode >= 5 && mode <= 8 && !role.equals("machinist")) continue;
               if (mode >= 9 && !role.equals("machinist")) continue;
               IndustrialNpc n = (IndustrialNpc)World.NPC.get().create(level);
               n.setup("machinist_union", role, "machinist", "Tester", new BlockPos(0, 64, 0));
               boolean hasMachine = mode >= 5 && mode <= 9;
               int mx = 0, my = 0, mz = 0;
               if (hasMachine) {
                  mx = 9000 + mode; my = 100; mz = 9000;
                  n.hire(new BlockPos(mx, my, mz), workerPlayer.getUUID(), 0L);
               }
               boolean paused = mode == 4 || mode == 7;
               pausedF.setBoolean(n, paused);
               String orderStatus = mode == 8 ? "Carrying 2x Shaft" : "";
               orderStatusF.set(n.order, orderStatus);
               boolean stuck = mode == 9;
               if (stuck) {
                  gaveUpF.setInt(n, 100);
                  n.tickCount = 0;
                  cantReachF.set(n, "Can't walk to the Block at 1, 2, 3: clear a path to it.");
               }
               boolean recFound = mode == 6 || mode == 7 || mode == 8 || mode == 9 || mode == 10;
               if (recFound) {
                  ShopRegistry.Rec rec = new ShopRegistry.Rec();
                  rec.dim = level.dimension().location().toString();
                  rec.pos = new BlockPos(mx, my, mz);
                  rec.owner = workerPlayer.getUUID();
                  rec.snap.putString("type", "Manual Lathe");
                  rec.snap.putString("job", mode == 6 || mode == 7 || mode == 8 ? "Shaft" : "");
                  shopReg.recs.clear();
                  shopReg.recs.put(rec.key(), rec);
               } else {
                  shopReg.recs.clear();
               }
               String jobText = (role.equals("loader") || role.equals("hauler") || role.equals("salesperson"))
                  ? n.jobText() : "";
               String result = (String)statusM.invoke(null, workerPlayer, n, shopReg);
               line(w, role, n.stuck(), n.machinePos() != null, n.isPaused(), orderStatus, recFound,
                  recFound ? "Manual Lathe" : "", recFound ? "Shaft" : "", jobText, mx, my, mz, result);
               n.discard();
            }
         }
         shopReg.recs.clear();
      }

      Method payM = IndustrialNpc.class.getDeclaredMethod("pay", ServerLevel.class);
      payM.setAccessible(true);
      Field lastPayF = field(IndustrialNpc.class, "lastPayDay");
      Field owedF = field(IndustrialNpc.class, "owedDays");
      Hooks.Money oldCharge = Hooks.charge;
      long payOriginalDay = level.getDayTime();
      try (PrintWriter w = open(ORACLE, "people_worker_pay",
         "role day last_pay_day owed_days owner_online can_pay charge_calls charged_amount charged_reason "
         + "message owed_after last_after quit")) {
         String[] pRoles = new String[]{"loader", "guard", "welder", "machinist", "resident"};
         long[] days = new long[]{5L, 10L};
         long[] lasts = new long[]{-1L, 4L, 5L, 6L};
         int[] oweds = new int[]{0, 1, 3};
         boolean[] onlineList = new boolean[]{true, false};
         boolean[] payList = new boolean[]{true, false};
         int rowIndex = 0;
         for (String role : pRoles) {
            for (long day : days) {
               for (long last : lasts) {
                  if (last > day) continue;
                  for (int owed : oweds) {
                     if (rowIndex % 3 == 1) { rowIndex++; continue; }
                     boolean online = onlineList[(rowIndex / 2) % onlineList.length];
                     boolean canPay = payList[rowIndex % payList.length];
                     rowIndex++;
                     clock(level, day * 24000L + 6000L);
                     UUID ownerId = new UUID(0L, 6100L + (rowIndex % 7));
                     CapturePlayer owner = new CapturePlayer(level, 6200L + rowIndex, "Boss" + rowIndex);
                     owner.setUUID(ownerId);
                     IndustrialNpc n = (IndustrialNpc)World.NPC.get().create(level);
                     n.setup("machinist_union", role, "machinist", "Tess", new BlockPos(0, 64, 0));
                     n.hireWorker(ownerId, day, new BlockPos(0, 64, 0));
                     lastPayF.setLong(n, last);
                     owedF.setInt(n, owed);
                     if (online) injectPlayer(level, owner);
                     ChargeProbe probe = new ChargeProbe();
                     probe.allow = canPay;
                     Hooks.charge = probe;
                     owner.clearLog();
                     payM.invoke(n, level);
                     line(w, role, day, last, owed, online, canPay, probe.calls, probe.amount, probe.reason,
                        String.join("|", owner.chat), owedF.getInt(n), lastPayF.getLong(n), n.isRemoved());
                     if (online) removePlayer(level, owner);
                     n.discard();
                  }
               }
            }
         }
      } finally {
         Hooks.charge = oldCharge;
         clock(level, payOriginalDay);
      }

      Method actM = ShopServer.class.getDeclaredMethod("act", ServerPlayer.class, String.class, CompoundTag.class);
      actM.setAccessible(true);
      BlockPos actPos = new BlockPos(760, 100, 760);
      loadArea(level, actPos.getX(), actPos.getZ(), 2);
      CapturePlayer actOwner = new CapturePlayer(level, 6301, "WorkerOwner");
      CapturePlayer actOther = new CapturePlayer(level, 6302, "WorkerOther");
      try (PrintWriter w = open(ORACLE, "people_worker_action",
         "action owner_ok paused_in result actionbar paused_after removed")) {
         String[][] cases = new String[][]{
            {"fire", "true", "false"}, {"fire", "false", "false"}, {"pause", "true", "false"},
            {"pause", "true", "true"}, {"pause", "false", "false"}, {"bad_id", "true", "false"},
            {"missing_id", "true", "false"}
         };
         for (String[] c : cases) {
            String action = c[0];
            boolean ownerOk = Boolean.parseBoolean(c[1]);
            boolean pausedIn = Boolean.parseBoolean(c[2]);
            CapturePlayer actor = ownerOk ? actOwner : actOther;
            IndustrialNpc n = (IndustrialNpc)World.NPC.get().create(level);
            n.setup("machinist_union", "guard", "machinist", "Bram", new BlockPos(0, 64, 0));
            n.hireWorker(actOwner.getUUID(), 0L, actPos);
            n.moveTo(actPos.getX() + 0.5, actPos.getY(), actPos.getZ() + 0.5, 0.0F, 0.0F);
            pausedF.setBoolean(n, pausedIn);
            level.addFreshEntity(n);
            CompoundTag d = new CompoundTag();
            if (action.equals("bad_id")) d.putString("id", "not-a-uuid");
            else if (!action.equals("missing_id")) d.putString("id", n.getUUID().toString());
            actor.clearLog();
            String result = (String)actM.invoke(null, actor, action.equals("bad_id") || action.equals("missing_id")
               ? "fire" : action, d);
            line(w, action, ownerOk, pausedIn, result, String.join("|", actor.bar), n.isPaused(), n.isRemoved());
            if (!n.isRemoved()) n.discard();
         }
      }

      Method hireM = ShopServer.class.getDeclaredMethod("hire", ServerPlayer.class, String.class,
         ShopRegistry.Rec.class);
      hireM.setAccessible(true);
      BlockPos machinePos = new BlockPos(780, 100, 780);
      BlockPos playerPos = new BlockPos(800, 100, 780);
      loadArea(level, machinePos.getX(), machinePos.getZ(), 3);
      MachineType hireType = MachineType.MANUAL_LATHE;
      Hooks.GuardSpawner oldGuard = Hooks.spawnGuard;
      Hooks.Money chargeOld = Hooks.charge;
      try (PrintWriter w = open(ORACLE, "people_hire",
         "role rec_state existing can_pay machine_display npc_name result charge_calls charge_amount "
         + "charge_reason guard_calls")) {
         Object[][] cases = new Object[][]{
            {"boss", "none", "", true}, {"guard", "none", "", true}, {"guard", "none", "", false},
            {"loader", "none", "", true}, {"loader", "none", "", false}, {"salesperson", "none", "", true},
            {"hauler", "none", "", true}, {"machinist", "none", "", true}, {"machinist", "unowned", "", true},
            {"machinist", "unloaded", "", true}, {"machinist", "loaded", "", false},
            {"machinist", "loaded", "", true}, {"machinist", "loaded", "machinist", true},
            {"welder", "none", "", true}, {"welder", "unowned", "", true}, {"welder", "unloaded", "", true},
            {"welder", "loaded", "", false}, {"welder", "loaded", "", true},
            {"welder", "loaded", "welder", true}, {"aircraft_tech", "loaded", "", true},
            {"aircraft_tech", "loaded", "aircraft_tech", true}
         };
         int rowIndex = 0;
         for (Object[] c : cases) {
            rowIndex++;
            String role = (String)c[0];
            String recState = (String)c[1];
            String existing = (String)c[2];
            boolean canPay = (Boolean)c[3];
            CapturePlayer player = new CapturePlayer(level, 6400L + rowIndex, "Hirer" + rowIndex);
            player.moveTo(playerPos.getX() + 0.5, playerPos.getY(), playerPos.getZ() + 0.5, 0.0F, 0.0F);
            discardIndustrialNear(level, machinePos, 40.0);
            shopReg.recs.clear();
            boolean placedMachine = recState.equals("loaded");
            if (placedMachine) {
               level.setBlock(machinePos, Machines.PRODUCTION.get(hireType).get().defaultBlockState(), 3);
            } else {
               level.setBlock(machinePos, Blocks.AIR.defaultBlockState(), 3);
            }
            ShopRegistry.Rec rec = null;
            if (!recState.equals("none")) {
               rec = new ShopRegistry.Rec();
               rec.dim = level.dimension().location().toString();
               rec.owner = recState.equals("unowned") ? actOther.getUUID() : player.getUUID();
               rec.pos = recState.equals("unloaded") ? new BlockPos(820, 100, 780) : machinePos;
               rec.owner = recState.equals("unowned") ? actOther.getUUID() : player.getUUID();
               rec.snap.putString("typeId", hireType.id);
               shopReg.recs.put(rec.key(), rec);
            }
            if (!existing.isEmpty()) {
               IndustrialNpc old = (IndustrialNpc)World.NPC.get().create(level);
               old.setup("machinist_union", existing, "machinist", "Old", machinePos);
               old.hire(machinePos, player.getUUID(), 0L);
               old.moveTo(machinePos.getX() + 1.5, machinePos.getY(), machinePos.getZ() + 0.5, 0.0F, 0.0F);
               level.addFreshEntity(old);
            }
            Set<Integer> beforeIds = new HashSet<>();
            for (IndustrialNpc existingNpc : level.getEntitiesOfClass(IndustrialNpc.class,
               new AABB(machinePos).inflate(40.0))) beforeIds.add(existingNpc.getId());
            ChargeProbe probe = new ChargeProbe();
            probe.allow = canPay;
            Hooks.charge = probe;
            final int[] guardCalls = new int[]{0};
            final CapturePlayer guardReturn = player;
            Hooks.spawnGuard = (lv, pos, owner, post) -> { guardCalls[0]++; return guardReturn; };
            String result = (String)hireM.invoke(null, player, role, rec);
            String npcName = "";
            for (IndustrialNpc after : level.getEntitiesOfClass(IndustrialNpc.class,
               new AABB(machinePos).inflate(40.0))) {
               if (!beforeIds.contains(after.getId()) && after.owner() != null
                  && after.owner().equals(player.getUUID()) && !npcName.equals("")) {
                  // keep first
               }
               if (!beforeIds.contains(after.getId()) && after.owner() != null
                  && after.owner().equals(player.getUUID())) {
                  npcName = after.npcName();
               }
            }
            line(w, role, recState, existing, canPay, placedMachine ? hireType.display : "", npcName, result,
               probe.calls, probe.amount, probe.reason, guardCalls[0]);
            discardIndustrialNear(level, machinePos, 40.0);
            level.setBlock(machinePos, Blocks.AIR.defaultBlockState(), 3);
            shopReg.recs.clear();
         }
      } finally {
         Hooks.spawnGuard = oldGuard;
         Hooks.charge = chargeOld;
         level.setBlock(machinePos, Blocks.AIR.defaultBlockState(), 3);
         shopReg.recs.clear();
      }
   }

   static Talk.Page sessionPage(ServerPlayer p) {
      try {
         Map<UUID, Object> sessions = (Map<UUID, Object>)field(Talk.class, "sessions").get(null);
         Object session = sessions.get(p.getUUID());
         if (session == null) return null;
         Field pageField = session.getClass().getDeclaredField("page");
         pageField.setAccessible(true);
         return (Talk.Page)pageField.get(session);
      } catch (Throwable t) {
         return null;
      }
   }

   static void clearTalk(ServerPlayer p) {
      try {
         ((Map<?, ?>)field(Talk.class, "sessions").get(null)).remove(p.getUUID());
      } catch (Throwable t) {
      }
   }

   static void openTalk(ServerPlayer p, Talk.Page page) {
      try {
         Talk.open(p, -1, "Oracle", "role", page);
      } catch (Throwable t) {
      }
   }

   static String labels(Talk.Page page) {
      if (page == null) return "";
      List<String> out = new ArrayList<>();
      for (Talk.Choice c : page.choices) out.add(c.label());
      return String.join("|", out);
   }

   static String clickLabel(ServerPlayer p, Talk.Page page, String label) {
      if (page == null) return "";
      for (Talk.Choice c : page.choices) {
         if (c.label().equals(label)) {
            try {
               c.act().accept(p);
            } catch (Throwable t) {
            }
            Talk.Page after = sessionPage(p);
            return after == null ? "" : after.text;
         }
      }
      return "";
   }

   static int itemCount(CapturePlayer p, Item item) {
      int n = 0;
      for (ItemStack st : p.getInventory().items) if (!st.isEmpty() && st.getItem() == item) n += st.getCount();
      return n;
   }

   static void emitLedger(ServerLevel level) throws Exception {
      // ---- Reputation state ----
      try (PrintWriter w = open(ORACLE, "people_reputation", "op start delta rep rank member")) {
         UUID u = new UUID(0L, 7000L);
         int[] starts = new int[]{0, 5, 9, 10, 29, 30, 69, 70, 100};
         int[] deltas = new int[]{-1000, -70, -10, -1, 0, 1, 10, 30, 70, 1000};
         NetworkData nd = new NetworkData();
         for (int start : starts) {
            for (int delta : deltas) {
               nd = new NetworkData();
               nd.setRep(u, start);
               nd.addRep(u, delta);
               line(w, "add", start, delta, nd.rep(u), nd.rank(u), nd.member(u));
            }
         }
         for (int v : new int[]{-5, 0, 9, 10, 29, 30, 69, 70, 100, 150}) {
            nd = new NetworkData();
            nd.setRep(u, v);
            line(w, "set", 0, v, nd.rep(u), nd.rank(u), nd.member(u));
         }
      }

      // ---- Travel fares ----
      Method feeM = Ledger.class.getDeclaredMethod("fee", NetworkData.class, ServerPlayer.class,
         NetworkData.Loc.class, NetworkData.Loc.class);
      feeM.setAccessible(true);
      try (PrintWriter w = open(ORACLE, "people_fee", "x1 z1 x2 z2 rep fee")) {
         CapturePlayer fp = new CapturePlayer(level, 7001, "FeePlayer");
         int[][] pads = new int[][]{
            {0, 0}, {1, 0}, {3, 4}, {10, 0}, {0, 100}, {100, 100}, {300, 400}, {1000, 1000},
            {10000, 0}, {-500, 750}
         };
         int[] reps = new int[]{0, 9, 10, 29, 30, 69, 70, 100};
         NetworkData nd = new NetworkData();
         UUID fu = fp.getUUID();
         for (int[] a : pads) {
            for (int[] b : pads) {
               int distSq = (a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]);
               if (distSq == 0) continue;
               for (int rep : reps) {
                  if ((a[0] + b[0] + rep) % 3 != 0) continue;
                  nd = new NetworkData();
                  nd.setRep(fu, rep);
                  NetworkData.Loc from = new NetworkData.Loc(1, "A", "front", "ostrand", new BlockPos(a[0], 64, a[1]));
                  NetworkData.Loc to = new NetworkData.Loc(2, "B", "front", "ostrand", new BlockPos(b[0], 64, b[1]));
                  int fee = (Integer)feeM.invoke(null, nd, fp, from, to);
                  line(w, a[0], a[1], b[0], b[1], rep, fee);
               }
            }
         }
      }

      // ---- Global ledger state for talk/fence/launder/rumor/guard rows ----
      NetworkData gnd = NetworkData.get(level.getServer());
      Field repMapF = field(NetworkData.class, "rep");
      Field knownMapF = field(NetworkData.class, "known");
      Field jobsMapF = field(NetworkData.class, "jobs");
      List<NetworkData.Loc> savedLocs = new ArrayList<>(gnd.locs);
      Map<UUID, Integer> savedRep = new HashMap<>((Map<UUID, Integer>)repMapF.get(gnd));
      Map<UUID, Set<Integer>> savedKnown = new HashMap<>();
      for (Map.Entry<UUID, Set<Integer>> en : ((Map<UUID, Set<Integer>>)knownMapF.get(gnd)).entrySet()) {
         savedKnown.put(en.getKey(), new TreeSet<>(en.getValue()));
      }
      Map<UUID, long[]> savedJobs = new HashMap<>();
      for (Map.Entry<UUID, long[]> en : ((Map<UUID, long[]>)jobsMapF.get(gnd)).entrySet()) {
         savedJobs.put(en.getKey(), en.getValue().clone());
      }
      Hooks.Deposit oldDeposit = Hooks.deposit;
      Hooks.Money oldCharge = Hooks.charge;
      Hooks.Wanted oldWanted = Hooks.isWanted;
      Consumer<ServerPlayer> oldClearWanted = Hooks.clearWanted;
      try {
         Map<UUID, Integer> repMap = (Map<UUID, Integer>)repMapF.get(gnd);
         Map<UUID, Set<Integer>> knownMap = (Map<UUID, Set<Integer>>)knownMapF.get(gnd);
         Map<UUID, long[]> jobsMap = (Map<UUID, long[]>)jobsMapF.get(gnd);

         // ---- Fence and launder talk pages and clicks ----
         try (PrintWriter w = open(ORACLE, "people_fence",
            "rep at_front gold bearer cash bundles page_text choices click_label result_text deposit_amount deposit_reason")) {
            CapturePlayer p = new CapturePlayer(level, 7010, "FenceTalker");
            {
               TownNpc npc = Residents.NPC.get().create(level);
               BlockPos npcPos = new BlockPos(25, 64, 25);
               npc.setup("fence", "Fence", "town_01", npcPos, "", "ostrand");
               npc.moveTo(npcPos.getX() + 0.5, npcPos.getY(), npcPos.getZ() + 0.5, 0.0F, 0.0F);
               int[][] stocks = new int[][]{
                  {0, 0, 0}, {1, 0, 0}, {2, 1, 0}, {0, 0, 3}, {1, 1, 1}, {3, 2, 0}
               };
               int[] reps = new int[]{0, 9, 10, 29, 30, 69, 70, 100};
               int rowIndex = 0;
               for (int rep : reps) {
                  for (boolean atFront : new boolean[]{true, false}) {
                     for (int[] stock : stocks) {
                        if ((rowIndex + rep) % 3 == 1 && stock[0] + stock[1] + stock[2] > 1) { rowIndex++; continue; }
                        rowIndex++;
                        gnd.locs.clear();
                        repMap.clear();
                        knownMap.clear();
                        jobsMap.clear();
                        repMap.put(p.getUUID(), rep);
                        gnd.add("Front Place", atFront ? "front" : "hideout", "ostrand", npcPos);
                        p.getInventory().clearContent();
                        clearTalk(p);
                        if (stock[0] > 0) p.getInventory().add(new ItemStack(SecItems.GOLD_BAR.get(), stock[0]));
                        if (stock[1] > 0) p.getInventory().add(new ItemStack(SecItems.BEARER_BOND.get(), stock[1]));
                        if (stock[2] > 0) p.getInventory().add(new ItemStack(SecItems.CASH_BUNDLE.get(), stock[2]));
                        final long[] depAmount = new long[]{0};
                        final String[] depReason = new String[]{""};
                        Hooks.deposit = (pl, amount, reason) -> { depAmount[0] = amount; depReason[0] = reason; };
                        try {
                           Ledger.talk(p, npc);
                        } catch (Throwable t) {
                        }
                        Talk.Page page = sessionPage(p);
                        String initialText = page == null ? "" : page.text;
                        String choiceText = labels(page);
                        String click = choiceText.contains("Sell all my stolen loot") ? "Sell all my stolen loot" : "";
                        String resultText = click.isEmpty() ? "" : clickLabel(p, page, click);
                        line(w, rep, atFront, stock[0], stock[1], stock[2], stock[2], initialText, choiceText,
                           click, resultText, depAmount[0], depReason[0]);
                     }
                  }
               }
               npc.discard();
            }
         }
         try (PrintWriter w = open(ORACLE, "people_launder",
            "rep bundles value page_text choices result_text deposit_amount deposit_reason bundles_after")) {
            CapturePlayer p = new CapturePlayer(level, 7011, "LaunderTalker");
            TownNpc npc = Residents.NPC.get().create(level);
            BlockPos npcPos = new BlockPos(35, 64, 35);
            npc.setup("launderer", "Laundry", "town_01", npcPos, "", "ostrand");
            npc.moveTo(npcPos.getX() + 0.5, npcPos.getY(), npcPos.getZ() + 0.5, 0.0F, 0.0F);
            int[] reps = new int[]{0, 9, 10, 29, 30, 69, 70, 100};
            int[] bundleCounts = new int[]{0, 1, 3};
            int[] values = new int[]{1000, 333};
            int rowIndex = 0;
            for (int rep : reps) {
               for (int bundles : bundleCounts) {
                  for (int val : values) {
                     if (rowIndex % 3 == 1 && bundles == 3) { rowIndex++; continue; }
                     rowIndex++;
                     gnd.locs.clear();
                     repMap.clear();
                     knownMap.clear();
                     jobsMap.clear();
                     repMap.put(p.getUUID(), rep);
                     gnd.add("Front Place", "front", "ostrand", npcPos);
                     p.getInventory().clearContent();
                     clearTalk(p);
                     for (int i = 0; i < bundles; i++) {
                        ItemStack stack = SecItems.cash(val);
                        stack.setCount(1);
                        p.getInventory().add(stack);
                     }
                     final long[] depAmount = new long[]{0};
                     final String[] depReason = new String[]{""};
                     Hooks.deposit = (pl, amount, reason) -> { depAmount[0] = amount; depReason[0] = reason; };
                     try {
                        Ledger.talk(p, npc);
                     } catch (Throwable t) {
                     }
                     Talk.Page page = sessionPage(p);
                     String initialText = page == null ? "" : page.text;
                     String choiceText = labels(page);
                     String click = choiceText.contains("Launder all my cash (marked bundles and hot cash)") ? "Launder all my cash (marked bundles and hot cash)" : "";
                     String resultText = click.isEmpty() ? "" : clickLabel(p, page, click);
                     int after = itemCount(p, SecItems.CASH_BUNDLE.get());
                     line(w, rep, bundles, val, initialText, choiceText, resultText, depAmount[0], depReason[0], after);
                  }
               }
            }
            npc.discard();
         }

         // ---- Ledger jobs: run offers and deliveries ----
         Method jobsM = Ledger.class.getDeclaredMethod("jobs", ServerPlayer.class, TownNpc.class, NetworkData.class,
            NetworkData.Loc.class);
         jobsM.setAccessible(true);
         TownNpc jobNpc = Residents.NPC.get().create(level);
         BlockPos jobPos = new BlockPos(45, 64, 45);
         jobNpc.setup("fixer", "Fixer", "town_01", jobPos, "", "ostrand");
         jobNpc.moveTo(jobPos.getX() + 0.5, jobPos.getY(), jobPos.getZ() + 0.5, 0.0F, 0.0F);
         try (PrintWriter w = open(ORACLE, "people_ledger_run",
            "rep here_present here_kind d1_present d1_kind d1_name d1_x d1_z d2_present d2_kind d2_name d2_x d2_z "
            + "now offer result_text dest_id limit pay learned package")) {
            CapturePlayer p = new CapturePlayer(level, 7020, "JobRunner");
            Object[][] cases = new Object[][]{
               {10, true, "front", true, "front", "Pawn Shop", 100, 0, true, "front", "Nightclub", 60, 80},
               {10, true, "front", true, "front", "Pawn Shop", 300, 400, false, "", "", 0, 0},
               {70, true, "front", true, "front", "Pawn Shop", 300, 400, true, "front", "Nightclub", 30, 40},
               {9, true, "front", true, "front", "Pawn Shop", 100, 0, true, "front", "Nightclub", 60, 80},
               {10, false, "front", true, "front", "Pawn Shop", 100, 0, true, "front", "Nightclub", 60, 80},
               {10, true, "front", true, "front", "Pawn Shop", 100, 0, true, "hideout", "Den", 20, 20},
               {10, true, "front", true, "front", "Pawn Shop", 10, 0, true, "hideout", "Den", 20, 0},
               {100, true, "front", true, "front", "Pawn Shop", 500, 0, false, "", "", 0, 0},
               {30, true, "front", true, "front", "Pawn Shop", 11, 0, false, "", "", 0, 0},
               {10, true, "hideout", true, "front", "Pawn Shop", 200, 200, false, "", "", 0, 0},
               {29, true, "hideout", true, "front", "Pawn Shop", 200, 200, true, "front", "Nightclub", 10, 0},
               {10, true, "front", true, "hideout", "Den", 100, 0, false, "", "", 0, 0}
            };
            for (Object[] c : cases) {
               int rep = (Integer)c[0];
               boolean herePresent = (Boolean)c[1];
               String hereKind = (String)c[2];
               boolean d1Present = (Boolean)c[3];
               String d1Kind = (String)c[4];
               String d1Name = (String)c[5];
               int d1X = (Integer)c[6];
               int d1Z = (Integer)c[7];
               boolean d2Present = (Boolean)c[8];
               String d2Kind = (String)c[9];
               String d2Name = (String)c[10];
               int d2X = (Integer)c[11];
               int d2Z = (Integer)c[12];
               NetworkData nd = new NetworkData();
               nd.setRep(p.getUUID(), rep);
               NetworkData.Loc here = herePresent
                  ? nd.add("Here", hereKind, "ostrand", new BlockPos(0, 64, 0)) : null;
               if (d1Present) nd.add(d1Name, d1Kind, "ostrand", new BlockPos(d1X, 64, d1Z));
               if (d2Present) nd.add(d2Name, d2Kind, "ostrand", new BlockPos(d2X, 64, d2Z));
               p.getInventory().clearContent();
               clearTalk(p);
               long now = level.getGameTime();
               Talk.Page page = (Talk.Page)jobsM.invoke(null, p, jobNpc, nd, here);
               openTalk(p, page);
               boolean offer = labels(page).contains("Take a smuggling run");
               String resultText = offer ? clickLabel(p, page, "Take a smuggling run") : "";
               long destId = 0, limit = 0, pay = 0;
               boolean learned = false;
               Map<UUID, long[]> jm = (Map<UUID, long[]>)jobsMapF.get(nd);
               long[] job = jm.get(p.getUUID());
               if (job != null) {
                  destId = job[0];
                  limit = job[1] - now;
                  pay = job[2];
                  learned = nd.known(p.getUUID()).contains((int)job[0]);
               }
               int packages = itemCount(p, Ledger.PACKAGE.get());
               line(w, rep, herePresent, hereKind, d1Present, d1Kind, d1Name, d1X, d1Z, d2Present, d2Kind,
                  d2Name, d2X, d2Z, now, offer, resultText, destId, limit, pay, learned, packages);
            }
         }
         try (PrintWriter w = open(ORACLE, "people_ledger_deliver",
            "rep at_here delta pay has_package now label result_text rep_after job_after deposit_amount "
            + "deposit_reason package_after")) {
            CapturePlayer p = new CapturePlayer(level, 7021, "JobDeliver");
            Object[][] cases = new Object[][]{
               {0, true, 100L, 400L, true}, {9, true, 0L, 500L, true}, {10, true, -1L, 600L, true},
               {10, true, 1L, 700L, false}, {100, true, 100L, 1000L, true}, {70, true, 100L, 777L, true},
               {10, false, 100L, 600L, true}, {10, false, -5000L, 600L, true}
            };
            for (Object[] c : cases) {
               int rep = (Integer)c[0];
               boolean atHere = (Boolean)c[1];
               long delta = (Long)c[2];
               long pay = (Long)c[3];
               boolean hasPackage = (Boolean)c[4];
               NetworkData nd = new NetworkData();
               nd.setRep(p.getUUID(), rep);
               NetworkData.Loc here = nd.add("Here", "front", "ostrand", new BlockPos(0, 64, 0));
               NetworkData.Loc dest = atHere ? here
                  : nd.add("Dest", "front", "ostrand", new BlockPos(100, 64, 0));
               long now = level.getGameTime();
               Map<UUID, long[]> jm = (Map<UUID, long[]>)jobsMapF.get(nd);
               jm.put(p.getUUID(), new long[]{dest.id(), now + delta, pay});
               p.getInventory().clearContent();
               if (hasPackage) p.getInventory().add(new ItemStack(Ledger.PACKAGE.get(), 1));
               clearTalk(p);
               Talk.Page page = (Talk.Page)jobsM.invoke(null, p, jobNpc, nd, here);
               openTalk(p, page);
               String label = "";
               for (Talk.Choice choice : page.choices) {
                  if (choice.label().equals("Deliver the package") || choice.label().startsWith("(Job:")) {
                     label = choice.label();
                     break;
                  }
               }
               String click = label.equals("Deliver the package") ? label : "";
               final long[] depAmount = new long[]{0};
               final String[] depReason = new String[]{""};
               Hooks.deposit = (pl, amount, reason) -> { depAmount[0] = amount; depReason[0] = reason; };
               String resultText = click.isEmpty() ? "" : clickLabel(p, page, click);
               line(w, rep, atHere, delta, pay, hasPackage, now, label, resultText, nd.rep(p.getUUID()),
                  jm.containsKey(p.getUUID()), depAmount[0], depReason[0],
                  itemCount(p, Ledger.PACKAGE.get()));
            }
         }
         jobNpc.discard();

         // ---- Rumors ----
         try (PrintWriter w = open(ORACLE, "people_rumor_base", "text target price")) {
            gnd.locs.clear();
            knownMap.clear();
            repMap.clear();
            List<Hooks.Rumor> base = Ledger.rumors(level, new BlockPos(0, 64, 0), null);
            Hooks.Rumor r0 = base.get(0);
            line(w, r0.text(), r0.target() == null ? "" : r0.target().getX(), r0.price());
         }
         try (PrintWriter w = open(ORACLE, "people_rumors",
            "name kind known player_present lx ly lz near_x near_y near_z emitted text tx ty tz price")) {
            CapturePlayer rp = new CapturePlayer(level, 7030, "RumorPlayer");
            String[] kinds = new String[]{"hideout", "front", "other"};
            String[] names = new String[]{"Den", "Pawn Shop", "Cafe"};
            int[][] pads = new int[][]{
               {0, 0}, {1, 0}, {3, 4}, {100, 0}, {300, 400}, {1499, 0}, {1500, 0}, {1501, 0},
               {900, 1200}, {-900, 1200}, {-300, 400}
            };
            int rowIndex = 0;
            for (int kindIndex = 0; kindIndex < kinds.length; kindIndex++) {
               for (int[] pad : pads) {
                  if (rowIndex % 5 == 3 && kindIndex != 0) { rowIndex++; continue; }
                  for (boolean known : new boolean[]{false, true}) {
                     if (rowIndex % 4 == 2 && known) { rowIndex++; continue; }
                     for (boolean playerPresent : new boolean[]{true, false}) {
                        if (kindIndex > 0 && !playerPresent) { rowIndex++; continue; }
                        rowIndex++;
                        gnd.locs.clear();
                        knownMap.clear();
                        repMap.clear();
                        UUID pu = new UUID(0L, 9000L + rowIndex);
                        rp.setUUID(pu);
                        NetworkData.Loc loc = gnd.add(names[kindIndex], kinds[kindIndex], "ostrand",
                           new BlockPos(pad[0], 64, pad[1]));
                        if (known) gnd.learn(pu, loc.id());
                        List<Hooks.Rumor> out = Ledger.rumors(level, new BlockPos(0, 64, 0),
                           playerPresent ? rp : null);
                        boolean emitted = out.size() > 1;
                        Hooks.Rumor extra = emitted ? out.get(1) : null;
                        line(w, names[kindIndex], kinds[kindIndex], known, playerPresent, pad[0], 64, pad[1],
                           0, 64, 0, emitted, extra == null ? "" : extra.text(),
                           extra == null || extra.target() == null ? "" : extra.target().getX(),
                           extra == null || extra.target() == null ? "" : extra.target().getY(),
                           extra == null || extra.target() == null ? "" : extra.target().getZ(),
                           extra == null ? 0 : extra.price());
                     }
                  }
               }
            }
         }

         // ---- Guard warning timers ----
         try (PrintWriter w = open(ORACLE, "people_guard",
            "player_present player_dx rep provoked warn_in lastwarn_in target_in chat warn_out lastwarn_out "
            + "target_out")) {
            Field warnF = field(TownNpc.class, "warnTicks");
            Field lastWarnF = field(TownNpc.class, "lastWarn");
            Field provokedF = field(TownNpc.class, "provoked");
            CapturePlayer nearP = new CapturePlayer(level, 7040, "GuardNear");
            CapturePlayer farTarget = new CapturePlayer(level, 7041, "GuardFarTarget");
            CapturePlayer closeTarget = new CapturePlayer(level, 7042, "GuardCloseTarget");
            farTarget.setPos(40.5, 64.0, 0.5);
            closeTarget.setPos(5.5, 64.0, 0.5);
            Object[][] cases = new Object[][]{
               {true, 1, 0, false, 0, 0, "none"},
               {true, 1, 0, false, 70, 0, "none"},
               {true, 1, 0, false, 150, 80, "none"},
               {true, 1, 0, false, 160, 160, "none"},
               {true, 1, 0, false, 190, 160, "none"},
               {true, 1, 0, false, 200, 160, "none"},
               {true, 1, 10, false, 0, 0, "near"},
               {true, 1, 70, false, 33, 0, "near"},
               {true, 1, 10, false, 40, 10, "far"},
               {true, 1, 10, true, 40, 10, "far"},
               {true, 1, 0, true, 40, 10, "none"},
               {true, 15, 0, false, 0, 0, "near"},
               {true, 14, 0, false, 0, 0, "none"},
               {true, 20, 0, false, 5, 0, "far"},
               {true, 20, 0, false, 5, 0, "close"},
               {true, 20, 10, false, 5, 0, "far"},
               {false, 1, 0, false, 5, 0, "none"},
               {false, 1, 0, false, 5, 0, "far"},
               {false, 1, 10, false, 5, 0, "close"}
            };
            int rowIndex = 0;
            for (Object[] c : cases) {
               rowIndex++;
               boolean hasPlayer = (Boolean)c[0];
               int dx = (Integer)c[1];
               int rep = (Integer)c[2];
               boolean provoked = (Boolean)c[3];
               int warnIn = (Integer)c[4];
               int lastWarnIn = (Integer)c[5];
               String targetKind = (String)c[6];
               TownNpc gn = Residents.NPC.get().create(level);
               gn.setup("guard", "Guard", "guard", new BlockPos(0, 64, 0), "", "ostrand");
               gn.moveTo(0.5, 64.0, 0.5, 0.0F, 0.0F);
               nearP.setPos(dx + 0.5, 64.0, 0.5);
               final UUID pu = new UUID(0L, 9100L + rowIndex);
               nearP.setUUID(pu);
               knownMap.clear();
               repMap.clear();
               repMap.put(pu, rep);
               warnF.setInt(gn, warnIn);
               lastWarnF.setInt(gn, lastWarnIn);
               provokedF.setBoolean(gn, provoked);
               if (targetKind.equals("near")) gn.setTarget(nearP);
               else if (targetKind.equals("far")) gn.setTarget(farTarget);
               else if (targetKind.equals("close")) gn.setTarget(closeTarget);
               else gn.setTarget(null);
               if (hasPlayer) injectPlayer(level, nearP);
               nearP.clearLog();
               Ledger.guardTick(gn, level);
               if (hasPlayer) removePlayer(level, nearP);
               String targetOut = gn.getTarget() == null ? "none"
                  : (gn.getTarget() == nearP ? "near" : "other");
               line(w, hasPlayer, dx, rep, provoked, warnIn, lastWarnIn, targetKind, nearP.lastChat(),
                  warnF.getInt(gn), lastWarnF.getInt(gn), targetOut);
               gn.setTarget(null);
               gn.discard();
            }
         }
      } finally {
         Hooks.deposit = oldDeposit;
         Hooks.charge = oldCharge;
         Hooks.isWanted = oldWanted;
         Hooks.clearWanted = oldClearWanted;
         gnd.locs.clear();
         gnd.locs.addAll(savedLocs);
         ((Map<UUID, Integer>)repMapF.get(gnd)).clear();
         ((Map<UUID, Integer>)repMapF.get(gnd)).putAll(savedRep);
         ((Map<UUID, Set<Integer>>)knownMapF.get(gnd)).clear();
         ((Map<UUID, Set<Integer>>)knownMapF.get(gnd)).putAll(savedKnown);
         ((Map<UUID, long[]>)jobsMapF.get(gnd)).clear();
         ((Map<UUID, long[]>)jobsMapF.get(gnd)).putAll(savedJobs);
      }
   }

   static final class HelperSpec {
      int px, py, pz;
      String role;
      String group;
      HelperSpec(int px, int py, int pz, String role, String group) {
         this.px = px; this.py = py; this.pz = pz; this.role = role; this.group = group;
      }
   }

   static final class RCase {
      String kind = "town";
      long dayTime = 6000L;
      int npcId = 10;
      String role = "resident";
      String group = "";
      int px = 0, py = 64, pz = 0;
      int hx = 0, hy = 64, hz = 0;
      boolean navDone = true;
      boolean hasGoal = false;
      long goal = 0L;
      long seed = 42L;
      boolean passenger = false;
      boolean hasTarget = false;
      BlockPos tc = null;
      List<BlockPos> bars = new ArrayList<>();
      List<HelperSpec> helpers = new ArrayList<>();
      boolean hasWork = false, hasLunch = false, hasBed = false;
      int workDay = 0, lunchDay = 0, bedDay = 0;
      int wx = 0, wy = 0, wz = 0, lx = 0, ly = 0, lz = 0, bx = 0, by = 0, bz = 0;
      boolean hired = false, has_home = true;
      long shift_end = 0L, game_time = 0L;
      int gx = 0, gy = 64, gz = 0;
   }


   static final String[] RANDOM_ROLES = new String[]{
      "resident", "gossip", "informant", "trader", "buyer", "bartender", "clerk", "car_salesman",
      "fixer", "fence", "launderer", "dealer", "smuggler", "enforcer", "lookout", "thug",
      "worker", "guard", "salesperson", "machinist", "trader", "unknown_role"
   };
   static final String[] RANDOM_GROUPS = new String[]{"", "shop", "bar", "park", "ledger_1", "custom_group"};
   static final String[] RANDOM_HELPER_ROLES = new String[]{"resident", "gossip", "bartender", "clerk", "thug"};
   static final String[] RANDOM_HELPER_GROUPS = new String[]{"", "shop", "park", "bar", "ledger_1"};

   static List<HelperSpec> randomHelpers(Random r, int hx, int hy, int hz) {
      List<HelperSpec> out = new ArrayList<>();
      int count = r.nextInt(8);
      for (int i = 0; i < count; i++) {
         int px = Math.max(0, Math.min(45, hx + r.nextInt(61) - 30));
         int pz = Math.max(0, Math.min(45, hz + r.nextInt(61) - 30));
         int py = Math.max(45, Math.min(90, hy + r.nextInt(31) - 10));
         String role = RANDOM_HELPER_ROLES[r.nextInt(RANDOM_HELPER_ROLES.length)];
         String group = RANDOM_HELPER_GROUPS[r.nextInt(RANDOM_HELPER_GROUPS.length)];
         out.add(new HelperSpec(px, py, pz, role, group));
      }
      return out;
   }

   static List<BlockPos> randomBars(Random r, int hx, int hy, int hz) {
      List<BlockPos> out = new ArrayList<>();
      int count = r.nextInt(5);
      for (int i = 0; i < count; i++) {
         int mode = r.nextInt(3);
         int dist = mode == 0 ? r.nextInt(40) : (mode == 1 ? r.nextInt(260) : r.nextInt(600));
         int bx = hx + r.nextInt(dist * 2 + 1) - dist;
         int bz = hz + r.nextInt(dist * 2 + 1) - dist;
         int by = hy + r.nextInt(19) - 9;
         out.add(new BlockPos(bx, by, bz));
      }
      return out;
   }

   static long[] DAY_TIMES = new long[]{
      0L, 599L, 600L, 1499L, 1500L, 5499L, 5500L, 6999L, 7000L, 10799L, 10800L, 12799L, 12800L,
      13799L, 13800L, 13999L, 14000L, 22999L, 23000L, 23299L, 23300L, 23999L, 24000L, 30000L
   };

   static long randomDayTime(Random r) {
      if (r.nextInt(3) == 0) return DAY_TIMES[r.nextInt(DAY_TIMES.length)];
      if (r.nextInt(6) == 0) return r.nextInt(100000);
      return r.nextInt(24000);
   }

   static RCase randomRoutineCase(Random r) {
      RCase c = new RCase();
      c.kind = r.nextInt(3) == 0 ? "schedule" : "town";
      c.dayTime = randomDayTime(r);
      c.npcId = r.nextInt(90) - 12;
      c.role = RANDOM_ROLES[r.nextInt(RANDOM_ROLES.length)];
      c.group = RANDOM_GROUPS[r.nextInt(RANDOM_GROUPS.length)];
      c.hy = 60 + r.nextInt(12);
      c.hx = r.nextInt(46);
      c.hz = r.nextInt(46);
      c.px = Math.max(0, Math.min(45, c.hx + r.nextInt(25) - 12));
      c.py = c.hy + r.nextInt(4) - 1;
      c.pz = Math.max(0, Math.min(45, c.hz + r.nextInt(25) - 12));
      c.navDone = r.nextBoolean();
      c.hasGoal = r.nextInt(3) == 0;
      if (c.hasGoal) {
         int gx = c.hx + r.nextInt(15) - 7;
         int gz = c.hz + r.nextInt(15) - 7;
         c.goal = new BlockPos(gx, c.hy, gz).asLong();
      }
      c.seed = r.nextLong();
      c.passenger = r.nextInt(25) == 0;
      c.hasTarget = r.nextInt(25) == 0;
      if (r.nextInt(3) != 0) {
         int tx = c.hx + r.nextInt(400) - 200;
         int tz = c.hz + r.nextInt(400) - 200;
         c.tc = new BlockPos(tx, c.hy + r.nextInt(5) - 2, tz);
      }
      c.bars = randomBars(r, c.hx, c.hy, c.hz);
      c.helpers = randomHelpers(r, c.hx, c.hy, c.hz);
      long day = c.dayTime / 24000L;
      c.hasWork = r.nextInt(2) == 0;
      c.workDay = c.hasWork ? (r.nextInt(4) == 0 ? (int)day - 1 : (int)day) : 0;
      c.wx = c.hx + r.nextInt(200) - 100; c.wy = c.hy; c.wz = c.hz + r.nextInt(200) - 100;
      c.hasLunch = r.nextInt(2) == 0;
      c.lunchDay = c.hasLunch ? (r.nextInt(4) == 0 ? (int)day - 1 : (int)day) : 0;
      c.lx = c.hx + r.nextInt(200) - 100; c.ly = c.hy; c.lz = c.hz + r.nextInt(200) - 100;
      c.hasBed = r.nextInt(2) == 0;
      c.bedDay = c.hasBed ? (r.nextInt(4) == 0 ? (int)day - 1 : (int)day) : 0;
      c.bx = c.hx + r.nextInt(200) - 100; c.by = c.hy; c.bz = c.hz + r.nextInt(200) - 100;
      return c;
   }

   static RCase randomIndustrialCase(Random r) {
      RCase c = new RCase();
      c.dayTime = randomDayTime(r);
      c.npcId = r.nextInt(80) - 8;
      String[] roles = new String[]{"worker", "clerk", "guard", "salesperson", "machinist", "trader",
         "driver", "harbormaster", "engineer"};
      c.role = roles[r.nextInt(roles.length)];
      c.hired = r.nextInt(8) == 0;
      c.has_home = r.nextInt(20) != 0;
      c.hy = 60 + r.nextInt(12);
      c.hx = r.nextInt(46);
      c.hz = r.nextInt(46);
      c.px = Math.max(0, Math.min(45, c.hx + r.nextInt(31) - 15));
      c.py = c.hy + r.nextInt(6) - 2;
      c.pz = Math.max(0, Math.min(45, c.hz + r.nextInt(31) - 15));
      c.game_time = r.nextInt(1200) - 100;
      int shiftMode = r.nextInt(4);
      if (shiftMode == 0) c.shift_end = c.game_time - 1;
      else if (shiftMode == 1) c.shift_end = c.game_time;
      else if (shiftMode == 2) c.shift_end = c.game_time + 1;
      else c.shift_end = c.game_time + r.nextInt(400);
      c.gx = c.hx + r.nextInt(60) - 30;
      c.gy = c.hy + r.nextInt(7) - 3;
      c.gz = c.hz + r.nextInt(60) - 30;
      c.navDone = r.nextBoolean();
      c.helpers = randomHelpers(r, c.hx, c.hy, c.hz);
      long day = c.dayTime / 24000L;
      c.hasBed = r.nextInt(2) == 0;
      c.bedDay = c.hasBed ? (r.nextInt(4) == 0 ? (int)day - 1 : (int)day) : 0;
      c.bx = c.hx + r.nextInt(200) - 100; c.by = c.hy; c.bz = c.hz + r.nextInt(200) - 100;
      return c;
   }

   static final class RecordingNav extends PathNavigation {
      boolean done = true;
      boolean moved = false;
      double tx, ty, tz, speed;

      RecordingNav(net.minecraft.world.entity.Mob npc, ServerLevel level) {
         super(npc, level);
      }

      void reset(boolean isDone) {
         this.done = isDone;
         this.moved = false;
         this.tx = this.ty = this.tz = this.speed = 0.0;
      }

      protected PathFinder createPathFinder(int maxVisitedNodes) { return null; }
      public boolean canUpdatePath() { return true; }
      public Vec3 getTempMobPos() { return this.mob.position(); }
      public boolean isDone() { return this.done; }
      public boolean moveTo(double x, double y, double z, double speed) {
         this.moved = true;
         this.tx = x;
         this.ty = y;
         this.tz = z;
         this.speed = speed;
         return true;
      }
   }

   static final class TestNpc extends TownNpc {
      final RecordingNav recorder;
      RandomSource rnd;
      boolean passengerFlag = false;

      TestNpc(ServerLevel level, long seed) {
         super((EntityType<? extends TownNpc>)Residents.NPC.get(), level);
         this.rnd = RandomSource.create(seed);
         this.recorder = new RecordingNav(this, level);
      }

      public PathNavigation getNavigation() {
         return this.recorder != null ? this.recorder : super.getNavigation();
      }

      public RandomSource getRandom() {
         return this.rnd;
      }

      public boolean isPassenger() {
         return this.passengerFlag || super.isPassenger();
      }
   }

   static BlockPos townCenterHook = null;

   static String encodeHelpers(List<HelperSpec> helpers) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < helpers.size(); i++) {
         if (i > 0) b.append('|');
         HelperSpec h = helpers.get(i);
         b.append(2000 + i).append(',').append(h.px).append(',').append(h.py).append(',').append(h.pz)
            .append(',').append(h.role).append(',').append(h.group);
      }
      return b.toString();
   }

   static String encodeBars(List<BlockPos> bars) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < bars.size(); i++) {
         if (i > 0) b.append('|');
         BlockPos p = bars.get(i);
         b.append(p.getX()).append(',').append(p.getY()).append(',').append(p.getZ());
      }
      return b.toString();
   }

   static CompoundTag persistentData(Object entity) throws Exception {
      Method m = entity.getClass().getMethod("getPersistentData");
      return (CompoundTag)m.invoke(entity);
   }

   static void emitRoutine(PrintWriter w, ServerLevel level, TownNpc[] helpers, TownData td, RCase c,
      Method scheduleM) throws Exception {
      for (TownNpc h : helpers) {
         h.setup("hidden", "H", "town_01", new BlockPos(0, 0, 0), "hidden", "");
         h.moveTo(0.5, 0.0, 0.5, 0.0F, 0.0F);
      }
      for (int i = 0; i < c.helpers.size() && i < helpers.length; i++) {
         HelperSpec s = c.helpers.get(i);
         helpers[i].setId(2000 + i);
         helpers[i].setup(s.role, "H", "town_01", new BlockPos(s.px, s.py, s.pz), s.group, "");
         helpers[i].moveTo(s.px + 0.5, s.py, s.pz + 0.5, 0.0F, 0.0F);
      }
      td.bars.clear();
      for (BlockPos b : c.bars) td.bars.add(b.asLong());
      townCenterHook = c.tc;
      Hooks.townCenter = l -> townCenterHook;
      clock(level, c.dayTime);
      TestNpc n = new TestNpc(level, c.seed);
      n.recorder.reset(c.navDone);
      n.passengerFlag = c.passenger;
      n.setId(c.npcId);
      n.setup(c.role, "Test", "town_01", new BlockPos(c.hx, c.hy, c.hz), c.group, "");
      n.moveTo(c.px + 0.5, c.py, c.pz + 0.5, 0.0F, 0.0F);
      CompoundTag pd = persistentData(n);
      pd.putLong("rt_work_d", c.workDay + 1L);
      if (c.hasWork) pd.putLong("rt_work", new BlockPos(c.wx, c.wy, c.wz).asLong()); else pd.remove("rt_work");
      pd.putLong("rt_lunch_d", c.lunchDay + 1L);
      if (c.hasLunch) pd.putLong("rt_lunch", new BlockPos(c.lx, c.ly, c.lz).asLong()); else pd.remove("rt_lunch");
      pd.putLong("rt_bed_d", c.bedDay + 1L);
      if (c.hasBed) pd.putLong("rt_bed", new BlockPos(c.bx, c.by, c.bz).asLong()); else pd.remove("rt_bed");
      if (c.hasGoal) pd.putLong("rt_goal", c.goal); else pd.remove("rt_goal");
      if (c.hasTarget) n.setTarget(helpers[0]);
      int beforeWalkers = Routine.statWalkers;
      int handled = 0;
      if (c.kind.equals("town")) {
         handled = Routine.townNpc(n, level) ? 1 : 0;
      } else {
         scheduleM.invoke(null, n, level);
      }
      int walkerDelta = Routine.statWalkers - beforeWalkers;
      boolean outHasWork = pd.contains("rt_work");
      boolean outHasLunch = pd.contains("rt_lunch");
      boolean outHasBed = pd.contains("rt_bed");
      long outWorkDay = outHasWork ? pd.getLong("rt_work_d") - 1L : -1L;
      long outLunchDay = outHasLunch ? pd.getLong("rt_lunch_d") - 1L : -1L;
      long outBedDay = outHasBed ? pd.getLong("rt_bed_d") - 1L : -1L;
      BlockPos wp = outHasWork ? BlockPos.of(pd.getLong("rt_work")) : BlockPos.ZERO;
      BlockPos lp = outHasLunch ? BlockPos.of(pd.getLong("rt_lunch")) : BlockPos.ZERO;
      BlockPos bp = outHasBed ? BlockPos.of(pd.getLong("rt_bed")) : BlockPos.ZERO;
      line(w, c.kind, c.dayTime, c.npcId, c.role, c.group, c.px, c.py, c.pz, c.hx, c.hy, c.hz,
         c.navDone, c.hasGoal, c.goal, c.seed, c.passenger, c.hasTarget,
         c.tc == null ? 0 : 1, c.tc == null ? 0 : c.tc.getX(), c.tc == null ? 0 : c.tc.getY(),
         c.tc == null ? 0 : c.tc.getZ(), encodeBars(c.bars), encodeHelpers(c.helpers),
         c.hasWork ? 1 : 0, c.workDay, c.wx, c.wy, c.wz,
         c.hasLunch ? 1 : 0, c.lunchDay, c.lx, c.ly, c.lz,
         c.hasBed ? 1 : 0, c.bedDay, c.bx, c.by, c.bz,
         handled, n.recorder.moved ? 1 : 0, n.recorder.tx, n.recorder.ty, n.recorder.tz, n.recorder.speed,
         walkerDelta, pd.getLong("rt_goal"),
         outHasWork ? 1 : 0, outWorkDay, wp.getX(), wp.getY(), wp.getZ(),
         outHasLunch ? 1 : 0, outLunchDay, lp.getX(), lp.getY(), lp.getZ(),
         outHasBed ? 1 : 0, outBedDay, bp.getX(), bp.getY(), bp.getZ());
   }

   static void emitIndustrial(PrintWriter w, ServerLevel level, TownNpc[] helpers, RCase c,
      long originalGameTime) throws Exception {
      for (TownNpc h : helpers) {
         h.setup("hidden", "H", "town_01", new BlockPos(0, 64, 0), "hidden", "");
         h.moveTo(0.5, 64.0, 0.5, 0.0F, 0.0F);
      }
      for (int i = 0; i < c.helpers.size() && i < helpers.length; i++) {
         HelperSpec s = c.helpers.get(i);
         helpers[i].setId(2000 + i);
         helpers[i].setup(s.role, "H", "town_01", new BlockPos(s.px, s.py, s.pz), s.group, "");
         helpers[i].moveTo(s.px + 0.5, s.py, s.pz + 0.5, 0.0F, 0.0F);
      }
      IndustrialNpc n = (IndustrialNpc)net.indcomplex.world.World.NPC.get().create(level);
      n.setId(c.npcId);
      BlockPos home = c.has_home ? new BlockPos(c.hx, c.hy, c.hz) : null;
      n.setup("test_company", c.role, "skin", "Ind", home);
      if (c.hired) n.hireWorker(UUID.randomUUID(), 0L, home);
      RecordingNav nav = new RecordingNav(n, level);
      nav.reset(c.navDone);
      field(Mob.class, "navigation").set(n, nav);
      n.moveTo(c.px + 0.5, c.py, c.pz + 0.5, 0.0F, 0.0F);
      CompoundTag pd = persistentData(n);
      pd.putLong("rt_shift", c.shift_end);
      pd.putLong("rt_gate", new BlockPos(c.gx, c.gy, c.gz).asLong());
      pd.putLong("rt_bed_d", c.bedDay + 1L);
      if (c.hasBed) pd.putLong("rt_bed", new BlockPos(c.bx, c.by, c.bz).asLong()); else pd.remove("rt_bed");
      clock(level, c.dayTime);
      ServerLevelData levelData = (ServerLevelData)level.getLevelData();
      levelData.setGameTime(c.game_time);
      boolean handled = Routine.industrial(n);
      boolean outHasBed = pd.contains("rt_bed");
      BlockPos bp = outHasBed ? BlockPos.of(pd.getLong("rt_bed")) : BlockPos.ZERO;
      long outBedDay = outHasBed ? pd.getLong("rt_bed_d") - 1L : -1L;
      line(w, c.npcId, c.role, c.has_home ? 1 : 0, c.px, c.py, c.pz, c.hx, c.hy, c.hz,
         c.hired ? 1 : 0, c.shift_end, c.gx, c.gy, c.gz, c.navDone ? 1 : 0, c.game_time, c.dayTime,
         encodeHelpers(c.helpers), c.hasBed ? 1 : 0, c.bedDay, c.bx, c.by, c.bz,
         handled ? 1 : 0, nav.moved ? 1 : 0, nav.tx, nav.ty, nav.tz, nav.speed,
         outHasBed ? 1 : 0, outBedDay, bp.getX(), bp.getY(), bp.getZ());
      levelData.setGameTime(originalGameTime);
   }

   static final class FixedData implements WritableLevelData {
      long dayTime;

      FixedData(long dayTime) { this.dayTime = dayTime; }
      public BlockPos getSpawnPos() { return BlockPos.ZERO; }
      public float getSpawnAngle() { return 0.0F; }
      public long getGameTime() { return this.dayTime; }
      public long getDayTime() { return this.dayTime; }
      public boolean isThundering() { return false; }
      public boolean isRaining() { return false; }
      public void setRaining(boolean raining) {}
      public boolean isHardcore() { return false; }
      public GameRules getGameRules() { return new GameRules(); }
      public Difficulty getDifficulty() { return Difficulty.NORMAL; }
      public boolean isDifficultyLocked() { return false; }
      public void setSpawn(BlockPos pos, float angle) {}
   }

   static final class FixedLevel extends Level {
      final FixedData data;

      FixedLevel(ServerLevel src, long dayTime) {
         super(new FixedData(dayTime), src.dimension(), src.registryAccess(), Holder.direct(fixedType(src.dimensionType())),
            () -> null, false, false, 0L, 0);
         this.data = (FixedData)this.levelData;
      }

      void setDayTime(long dayTime) { this.data.dayTime = dayTime; }

      static DimensionType fixedType(DimensionType o) {
         return new DimensionType(OptionalLong.of(6000L), o.hasSkyLight(), o.hasCeiling(), o.ultraWarm(), o.natural(),
            o.coordinateScale(), o.bedWorks(), o.respawnAnchorWorks(), o.minY(), o.height(), o.logicalHeight(),
            o.infiniburn(), o.effectsLocation(), o.ambientLight(), o.monsterSettings());
      }

      public void sendBlockUpdated(BlockPos pos, BlockState oldState, BlockState newState, int flags) {}
      public void playSeededSound(Player player, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {}
      public void playSeededSound(Player player, Entity entity, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {}
      public String gatherChunkSourceStats() { return ""; }
      public Entity getEntity(int id) { return null; }
      public TickRateManager tickRateManager() { return null; }
      public MapItemSavedData getMapData(MapId id) { return null; }
      public void setMapData(MapId id, MapItemSavedData data) {}
      public MapId getFreeMapId() { return null; }
      public void destroyBlockProgress(int id, BlockPos pos, int progress) {}
      public Scoreboard getScoreboard() { return null; }
      public RecipeManager getRecipeManager() { return null; }
      protected LevelEntityGetter<Entity> getEntities() { return null; }
      public PotionBrewing potionBrewing() { return null; }
      public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {}
      public void playSound(Player player, BlockPos pos, SoundEvent sound, SoundSource source, float volume, float pitch) {}
      public void addParticle(ParticleOptions particle, double x, double y, double z, double dx, double dy, double dz) {}
      public void levelEvent(Player player, int type, BlockPos pos, int data) {}
      public long nextSubTickCount() { return 0L; }
      public LevelTickAccess<Block> getBlockTicks() { return null; }
      public LevelTickAccess<Fluid> getFluidTicks() { return null; }
      public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) { return null; }
      public MinecraftServer getServer() { return null; }
      public ChunkSource getChunkSource() { return null; }
      public RandomSource getRandom() { return null; }
      public List<Entity> getEntities(Entity except, net.minecraft.world.phys.AABB box, Predicate<? super Entity> predicate) { return List.of(); }
      public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> test, net.minecraft.world.phys.AABB box, Predicate<? super T> predicate) { return List.of(); }
      public List<? extends Player> players() { return List.of(); }
      public FeatureFlagSet enabledFeatures() { return null; }
      public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) { return null; }
      public float getShade(Direction direction, boolean shade) { return 0.0F; }
      public LevelLightEngine getLightEngine() { return null; }
      public int getBlockTint(BlockPos pos, ColorResolver resolver) { return 0; }
   }
}
