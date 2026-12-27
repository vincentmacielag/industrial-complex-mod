package sitetour;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.factions.BuildSlices;
import net.indcomplex.factions.MapSites;
import net.indcomplex.map.MapState;
import net.indcomplex.map.NationMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * Walks stand-in players over the whole nations map so the original builds everything it ever builds, and keeps every
 * chunk as it was generated in tour/base.dat. tools/world_cut.py compares that with the finished world. Never shipped.
 * Stops and starts again where it was: tour/done.txt has the stops made.
 */
@Mod("sitetour")
public class SiteTour {
   static final int CELL = 192, PLAYERS = 8, LOOK = 20, QUIET = 6, STAY = 1200, SHORT = 600, LONGEST = 9000;
   static final Path OUT = Path.of("tour");
   static final class Guest { ServerPlayer p; EmbeddedChannel ch; int[] stop; boolean there; int since, quiet, left, moved; }
   static final List<Guest> guests = new ArrayList<>();
   static final List<int[]> stops = new ArrayList<>();
   static final Set<String> done = new HashSet<>();
   /** Sites, then roads, that the map is told to build whoever is near. */
   static final List<String> orders = new ArrayList<>();
   static final int AHEAD = 6;
   static final Set<Long> kept = new HashSet<>();
   static DataOutputStream base;
   static int clock, total;
   static long began;

   public SiteTour() {
      NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, SiteTour::chunk);
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SiteTour::started);
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SiteTour::tick);
      // people, cars and trains take half the time and place no blocks
      NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (net.neoforged.neoforge.event.tick.EntityTickEvent.Pre e) -> { if (!(e.getEntity() instanceof Player)) e.setCanceled(true); });
      NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, SiteTour::moved);
   }

   /** A chunk nobody has touched yet: x, z, length, zlib of (section y, state numbers) for its sections that hold anything. */
   static synchronized void chunk(ChunkEvent.Load e) {
      if (!e.isNewChunk() || !(e.getChunk() instanceof LevelChunk c) || !(e.getLevel() instanceof ServerLevel lv) || lv.dimension() != Level.OVERWORLD) return;
      if (!kept.add(c.getPos().toLong())) return;
      try {
         if (base == null) { Files.createDirectories(OUT); base = new DataOutputStream(new FileOutputStream(OUT.resolve("base.dat").toFile(), true)); }
         byte[] raw = new byte[24 * 8193];
         int n = 0;
         for (int i = 0; i < c.getSectionsCount(); i++) {
            LevelChunkSection s = c.getSection(i);
            if (s.hasOnlyAir()) continue;
            raw[n++] = (byte)i;
            for (int k = 0; k < 4096; k++) {
               int id = Block.getId(s.getBlockState(k & 15, k >> 8, k >> 4 & 15));
               raw[n++] = (byte)(id >> 8);
               raw[n++] = (byte)id;
               if (id > 65535) throw new IllegalStateException("state number too large");
            }
         }
         var bytes = new java.io.ByteArrayOutputStream();
         try (var z = new DeflaterOutputStream(bytes, new Deflater(3))) { z.write(raw, 0, n); }
         base.writeInt(c.getPos().x);
         base.writeInt(c.getPos().z);
         base.writeInt(bytes.size());
         bytes.writeTo(base);
      } catch (Exception ex) { throw new RuntimeException(ex); }
   }

   static void started(ServerStartedEvent e) {
      MinecraftServer s = e.getServer();
      ServerLevel ow = s.overworld();
      try {
         Files.createDirectories(OUT);
         Files.deleteIfExists(OUT.resolve("stop"));
         StringBuilder names = new StringBuilder();
         for (int i = 0; i < Block.BLOCK_STATE_REGISTRY.size(); i++) {
            BlockState st = Block.stateById(i);
            names.append(BuiltInRegistries.BLOCK.getKey(st.getBlock()));
            st.getValues().entrySet().stream().map(v -> v.getKey().getName() + "=" + ((net.minecraft.world.level.block.state.properties.Property)v.getKey()).getName((Comparable)v.getValue()))
               .sorted().forEach(v -> names.append('|').append(v));
            names.append('\n');
         }
         Files.writeString(OUT.resolve("states.txt"), names);
         if (Files.exists(OUT.resolve("done.txt"))) done.addAll(Files.readAllLines(OUT.resolve("done.txt")));
         if (Files.exists(OUT.resolve("base.dat"))) try (var in = new java.io.DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(OUT.resolve("base.dat"))))) {
            while (true) {
               int x = in.readInt(), z = in.readInt();
               in.skipNBytes(in.readInt());
               kept.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
            }
         } catch (java.io.EOFException end) { }
      } catch (Exception ex) { throw new RuntimeException(ex); }
      GameRules g = ow.getGameRules();
      g.getRule(GameRules.RULE_RANDOMTICKING).set(0, s);
      for (var r : List.of(GameRules.RULE_DAYLIGHT, GameRules.RULE_WEATHER_CYCLE, GameRules.RULE_DOMOBSPAWNING, GameRules.RULE_DOFIRETICK, GameRules.RULE_MOBGRIEFING)) g.getRule(r).set(false, s);
      ow.setDayTime(6000);
      ow.setWeatherParameters(1000000, 0, false, false);
      s.tickRateManager().requestGameToSprint(Integer.MAX_VALUE);
      began = System.nanoTime();
   }

   static String key(int[] c) { return c[2] + ":" + c[0] + "," + c[1]; }

   /** Every site and road is ordered first. Then guests go round: pass 0 to each site, pass 1 over the other land with plans, for what is only built near a player. */
   static void plan(MinecraftServer s) throws Exception {
      if (Files.exists(OUT.resolve("repair.do"))) { repair(s.overworld()); Files.delete(OUT.resolve("repair.do")); }
      remember(s.overworld());
      if (Files.exists(OUT.resolve("again.do"))) { again(s.overworld()); Files.delete(OUT.resolve("again.do")); }
      // an estate is tried a few seconds after the start, so its land has to be clean before that
      for (var e : NationMap.get().sites) if (e.kind().equals("estate") && !MapState.get(s.overworld()).built.contains(e.id())) {
         int h = MapSites.sizeFor(e) / 2 + 48;
         for (int x = e.x() - h >> 4; x <= e.x() + h >> 4; x++) for (int z = e.z() - h >> 4; z <= e.z() + h >> 4; z++) s.overworld().getChunk(x, z);
         fetch(s.overworld(), e.id());
         System.out.println("sitetour cleans the land of " + e.id());
      }
      // an air base is asked for once, when its capital is built: a stop right after that lost it for good
      // one whose record has nobody posted never got to its last step, and is built anew on the same spot
      var army = (Collection<?>)field(call(Class.forName("net.indcomplex.military.MilData"), null, "get", s.overworld()), "sites");
      for (Object o : List.copyOf(army)) {
         if (!field(o, "kind").equals("base") || !((Collection<?>)field(o, "slots")).isEmpty()) continue;
         var at = (net.minecraft.core.BlockPos)field(o, "center");
         for (var b : NationMap.get().sites) if (b.kind().equals("base") && b.x() == at.getX() && b.z() == at.getZ()) {
            System.out.println("sitetour builds again " + b.id());
            army.remove(o);
            MapState.get(s.overworld()).built.remove(b.id());
            MapState.get(s.overworld()).setDirty();
         }
      }
      for (var b : NationMap.get().sites) {
         var has = MapState.get(s.overworld()).built;
         if (!b.kind().equals("base") || has.contains(b.id()) || NationMap.get().sites.stream().noneMatch(c -> c.kind().equals("capital") && c.nation().equals(b.nation()) && has.contains(c.id()))) continue;
         System.out.println("sitetour asks for " + b.id() + ": " + MapSites.queueMapBase(s.overworld(), NationMap.known(b.nation())));
      }
      var hits = Class.forName("net.indcomplex.core.Planned").getDeclaredMethod("index", ServerLevel.class);
      hits.setAccessible(true);
      hits.invoke(null, s.overworld());
      Map<Long, int[]> cells = new TreeMap<>();
      for (String name : List.of("GRID", "TAKEN")) {
         Field f = Class.forName("net.indcomplex.core.Planned").getDeclaredField(name);
         f.setAccessible(true);
         for (Object l : ((Map<?, ?>)f.get(null)).values()) for (Object o : (Collection<?>)l) {
            int[] r = (int[])o;
            if (r.length != 4) continue;
            double len = Math.max(Math.abs(r[2] - r[0]), Math.abs(r[3] - r[1]));
            int n = (int)Math.ceil(len / 64) + 1;
            for (int a = 0; a <= n; a++) for (int b = 0; b <= n; b++) {
               double ta = (double)a / n, tb = (double)b / n;
               int cx = Math.floorDiv((int)(r[0] + (r[2] - r[0]) * ta), CELL), cz = Math.floorDiv((int)(r[1] + (r[3] - r[1]) * tb), CELL);
               if (Math.abs(cx * CELL) > 16100 || Math.abs(cz * CELL) > 16100) continue;
               int row = Math.floorDiv(cz, 2);
               long order = ((long)(row + 1000) << 32) + ((row & 1) == 0 ? cx * 2 + 1000 + (cz & 1) : 1000 - cx * 2 + (cz & 1));
               cells.put(order, new int[]{cx * CELL + CELL / 2, cz * CELL + CELL / 2, 1});
            }
         }
      }
      List<NationMap.Site> sites = new ArrayList<>(NationMap.get().sites);
      sites.sort((a, b) -> {
         int ra = Math.floorDiv(a.z(), 1000), rb = Math.floorDiv(b.z(), 1000);
         return ra != rb ? ra - rb : (ra & 1) == 0 ? a.x() - b.x() : b.x() - a.x();
      });
      for (var t : sites) { stops.add(new int[]{t.x(), t.z(), 0}); orders.add(t.id()); }
      List<NationMap.Line> roads = new ArrayList<>(NationMap.get().roads);
      roads.sort((a, b) -> {
         int ra = Math.floorDiv(a.pts()[0][1], 1500), rb = Math.floorDiv(b.pts()[0][1], 1500);
         return ra != rb ? rb - ra : (ra & 1) == 0 ? a.pts()[0][0] - b.pts()[0][0] : b.pts()[0][0] - a.pts()[0][0];
      });
      for (var r : roads) orders.add(r.id());
      orders.removeIf(id -> !open(s.overworld(), id));
      List<int[]> pads = new ArrayList<>();
      for (String name : List.of("GRID", "TAKEN")) for (Object l : ((Map<?, ?>)of(Class.forName("net.indcomplex.core.Planned"), name)).values()) for (Object o : (Collection<?>)l)
         if (((int[])o).length == 4) pads.add((int[])o);
      for (String line : scatter(s)) {
         String[] f = line.split(" ");
         int x0 = Integer.parseInt(f[3]), z0 = Integer.parseInt(f[4]), x1 = Integer.parseInt(f[5]), z1 = Integer.parseInt(f[6]);
         pads.add(new int[]{x0, z0, x1, z1});
         stops.add(sites.size(), new int[]{(x0 + x1) / 2, (z0 + z1) / 2, 0});
         if (!done.contains(line)) orders.add(line);
      }
      total = stops.size();
      StringBuilder boxes = new StringBuilder();
      Set<String> told = new HashSet<>();
      for (int[] r : pads) { String line = r[0] + " " + r[1] + " " + r[2] + " " + r[3] + "\n"; if (told.add(line)) boxes.append(line); }
      Files.writeString(OUT.resolve("pads.txt"), boxes);
      stops.addAll(cells.values());
      total = stops.size();
      StringBuilder all = new StringBuilder();
      for (int[] c : stops) all.append(key(c)).append('\n');
      Files.writeString(OUT.resolve("stops.txt"), all);
      stops.removeIf(c -> done.contains(key(c)));
      // only these stops, when tour/only.txt names some
      Path only = OUT.resolve("only.txt");
      if (Files.exists(only)) {
         Set<String> few = new java.util.LinkedHashSet<>(Files.readAllLines(only));
         stops.removeIf(c -> !few.contains(key(c)));
         // and others it names, which are no stops of the usual round
         for (int[] c : stops) few.remove(key(c));
         few.removeAll(done);
         for (String l : few) { String[] f = l.substring(2).split(","); stops.add(new int[]{Integer.parseInt(f[0]), Integer.parseInt(f[1]), l.charAt(0) - '0'}); }
      }
      // as in any game: a place is built when somebody comes by, and nothing before that
      if (Files.exists(OUT.resolve("natural.do"))) orders.clear();
      System.out.println("sitetour " + orders.size() + " orders, " + total + " stops, " + stops.size() + " to go");
   }

   record Found(String id, net.minecraft.world.level.ChunkPos at, net.minecraft.world.level.levelgen.structure.StructureStart start) { }

   static net.minecraft.world.level.levelgen.structure.StructureStart begin(ServerLevel ow, String id, net.minecraft.world.level.ChunkPos at) {
      var made = ow.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).get(net.minecraft.resources.ResourceLocation.parse(id));
      var gen = ow.getChunkSource().getGenerator();
      return made.generate(ow.registryAccess(), gen, gen.getBiomeSource(), ow.getChunkSource().randomState(), ow.getStructureManager(), ow.getSeed(), at, 0, ow, made.biomes()::contains);
   }

   /** The works, launch sites and trading posts the original strews over the map by the seed: "s id chunk,chunk x0 z0 x1 z1", kept off everything planned. */
   static List<String> scatter(MinecraftServer s) throws Exception {
      Path file = OUT.resolve("scatter.txt");
      if (Files.exists(file)) return Files.readAllLines(file);
      ServerLevel ow = s.overworld();
      var gen = ow.getChunkSource().getGenerator();
      List<Found> want = new ArrayList<>();
      for (var set : ow.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE_SET).entrySet()) {
         if (!set.getKey().location().getNamespace().equals("indcomplex")) continue;
         if (!(set.getValue().placement() instanceof net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement at)) continue;
         var kind = set.getValue().structures().get(0).structure();
         String id = kind.unwrapKey().get().location().toString();
         int far = 1000 / at.spacing() + 1;
         for (int a = -far; a <= far; a++) for (int b = -far; b <= far; b++) {
            var c = at.getPotentialStructureChunk(ow.getSeed(), a * at.spacing(), b * at.spacing());
            if (Math.abs(c.x) > 1000 || Math.abs(c.z) > 1000) continue;
            var biome = gen.getBiomeSource().getNoiseBiome(c.getMiddleBlockX() >> 2, 18, c.getMiddleBlockZ() >> 2, ow.getChunkSource().randomState().sampler());
            if (kind.value().biomes().contains(biome)) want.add(new Found(id, c, null));
         }
      }
      System.out.println("sitetour looks at " + want.size() + " places for works and posts");
      var good = want.parallelStream().map(f -> new Found(f.id, f.at, begin(ow, f.id, f.at))).filter(f -> f.start.isValid()).toList();
      List<String> out = new ArrayList<>();
      Map<String, Integer> count = new TreeMap<>();
      for (Found f : good) {
         var b = f.start.getBoundingBox();
         if (net.indcomplex.core.Planned.hits(ow, b, b.getCenter())) continue;
         out.add("s " + f.id + " " + f.at.x + "," + f.at.z + " " + b.minX() + " " + b.minZ() + " " + b.maxX() + " " + b.maxZ());
         count.merge(f.id, 1, Integer::sum);
      }
      out.sort(java.util.Comparator.comparingInt(l -> Math.floorDiv(Integer.parseInt(l.split(" ")[4]), 1500)));
      Files.write(file, out);
      System.out.println("sitetour strews " + out.size() + " of " + good.size() + ": " + count);
      return out;
   }

   /** Builds one of them, as /place structure does; false while its chunks are still on their way. */
   static boolean strew(ServerLevel ow, String line) throws Exception {
      String[] f = line.split(" "), c = f[2].split(",");
      if (!ChunkGate.ready(ow, Integer.parseInt(f[3]) - 16, Integer.parseInt(f[4]) - 16, Integer.parseInt(f[5]) + 16, Integer.parseInt(f[6]) + 16)) return false;
      var start = begin(ow, f[1], new net.minecraft.world.level.ChunkPos(Integer.parseInt(c[0]), Integer.parseInt(c[1])));
      var b = start.getBoundingBox();
      net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(b.minX() >> 4, b.minZ() >> 4), new net.minecraft.world.level.ChunkPos(b.maxX() >> 4, b.maxZ() >> 4)).forEach(p ->
         start.placeInChunk(ow, ow.structureManager(), ow.getChunkSource().getGenerator(), ow.getRandom(),
            new net.minecraft.world.level.levelgen.structure.BoundingBox(p.getMinBlockX(), ow.getMinBuildHeight(), p.getMinBlockZ(), p.getMaxBlockX(), ow.getMaxBuildHeight(), p.getMaxBlockZ()), p));
      Files.writeString(OUT.resolve("done.txt"), line + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
      return true;
   }

   /** A company's site near here still has the painted dummies instead of its equipment. */
   static boolean bare(MinecraftServer s, int x, int z) throws Exception {
      Class<?> sites = Class.forName("net.indcomplex.npclaunch.NpcSites$Data");
      var get = sites.getDeclaredMethod("get", MinecraftServer.class);
      get.setAccessible(true);
      Field all = sites.getDeclaredField("sites");
      all.setAccessible(true);
      var ready = (Map<?, ?>)all.get(get.invoke(null, s));
      var plans = (Map<?, ?>)of(Class.forName("net.indcomplex.npclaunch.Equip"), "PLANS");
      for (var e : net.indcomplex.world.WorldData.get(s.overworld()).structures) {
         if (Math.abs(e.x() - x) > 60 || Math.abs(e.z() - z) > 60 || !plans.containsKey(e.id())) continue;
         if (!(ready.get(e.id() + "@" + e.x() + "," + e.z()) instanceof CompoundTag t) || !t.getBoolean("done")) return true;
      }
      return false;
   }

   static Object of(Class<?> c, String name) throws Exception { Field f = c.getDeclaredField(name); f.setAccessible(true); return f.get(null); }

   static boolean open(ServerLevel ow, String id) {
      try {
         var can = MapSites.class.getDeclaredMethod("buildable", NationMap.Site.class);
         can.setAccessible(true);
         var held = MapSites.class.getDeclaredMethod("held", String.class);
         held.setAccessible(true);
         if (MapState.get(ow).built.contains(id)) return false;
         var st = NationMap.get().byId.get(id);
         return st != null ? (boolean)can.invoke(null, st) : !(boolean)held.invoke(null, id);
      } catch (Exception ex) { throw new RuntimeException(ex); }
   }

   /** Asks for the chunks of an order, so they stand when its turn comes. */
   static void fetch(ServerLevel ow, String id) {
      if (id.startsWith("s ")) {
         String[] f = id.split(" ");
         ChunkGate.ready(ow, Integer.parseInt(f[3]) - 16, Integer.parseInt(f[4]) - 16, Integer.parseInt(f[5]) + 16, Integer.parseInt(f[6]) + 16);
         return;
      }
      var st = NationMap.get().byId.get(id);
      if (st != null) {
         int h = MapSites.sizeFor(st) / 2 + 48;
         ChunkGate.ready(ow, st.x() - h, st.z() - h, st.x() + h, st.z() + h);
         // two estates are only built where nobody has been, and guests do not count
         for (int x = st.x() - h >> 4; x <= st.x() + h >> 4; x++) for (int z = st.z() - h >> 4; z <= st.z() + h >> 4; z++) {
            var c = ow.getChunkSource().getChunkNow(x, z);
            if (c == null) continue;
            c.setInhabitedTime(0);
            // nor does a nest of wild bees
            if (st.kind().equals("estate")) for (var at : List.copyOf(c.getBlockEntitiesPos())) if (c.getBlockState(at).is(net.minecraft.world.level.block.Blocks.BEE_NEST) || c.getBlockState(at).is(net.minecraft.world.level.block.Blocks.BEEHIVE)) ow.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 18);
         }
         return;
      }
      for (var r : NationMap.get().roads) if (r.id().equals(id)) for (int i = 1; i < r.pts().length; i++) {
         int[] a = r.pts()[i - 1], b = r.pts()[i];
         int n = (int)(Math.hypot(b[0] - a[0], b[1] - a[1]) / 16) + 1;
         for (int k = 0; k <= n; k++) { int x = a[0] + (b[0] - a[0]) * k / n, z = a[1] + (b[1] - a[1]) * k / n; ChunkGate.ready(ow, x - 16, z - 16, x + 16, z + 16); }
      }
   }

   /** Works the orders off with a fifth of a second in every tick, where the game itself takes a few milliseconds. */
   static boolean conduct(MinecraftServer s) throws Exception {
      ServerLevel ow = s.overworld();
      var slice = BuildSlices.class.getDeclaredMethod("tick", ServerTickEvent.Post.class);
      slice.setAccessible(true);
      int t = s.getTickCount() - s.getTickCount() % 20;
      long end = System.nanoTime() + 200_000_000L;
      var forced = (Collection<?>)of(MapSites.class, "forced");
      if (clock % LOOK == 0) for (int i = 0; i < Math.min(AHEAD, orders.size()); i++) fetch(ow, orders.get(i));
      do {
         boolean idle = of(MapSites.class, "curSite") == null && of(MapSites.class, "roadJob") == null && forced.isEmpty();
         if (idle && orders.isEmpty()) return BuildSlices.busy() || ((Collection<?>)of(Class.forName("net.indcomplex.factions.Factions"), "PLAN")).size() > 0;
         if (idle && orders.get(0).startsWith("s ")) {
            if (BuildSlices.busy()) { slice.invoke(null, (Object)null); continue; }
            if (!strew(ow, orders.get(0))) return true;
            orders.remove(0);
            continue;
         }
         if (idle && ((Collection<?>)of(BuildSlices.class, "QUEUE")).size() < 2) MapSites.force(orders.remove(0));
         long blocks = BuildSlices.totalBlocks;
         if (BuildSlices.busy()) slice.invoke(null, (Object)null);
         MapSites.tick(s, t);
         boolean road = of(MapSites.class, "roadJob") != null && (int)of(Class.forName("net.indcomplex.factions.Roads"), "stage") != 1;
         if (!road && BuildSlices.totalBlocks == blocks) return true;
      } while (System.nanoTime() < end);
      return true;
   }

   static Guest join(MinecraftServer s, int number) {
      Guest g = new Guest();
      var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.nameUUIDFromBytes(("tour" + number).getBytes()), "tour" + number), false);
      g.p = new ServerPlayer(s, s.overworld(), cookie.gameProfile(), cookie.clientInformation());
      Connection c = new Connection(PacketFlow.SERVERBOUND);
      g.ch = new EmbeddedChannel(c);
      NetworkRegistry.configureMockConnection(c);
      s.getPlayerList().placeNewPlayer(c, g.p, cookie);
      g.p.setGameMode(GameType.CREATIVE);
      g.p.getAbilities().flying = true;
      g.p.setNoGravity(true);
      g.p.setInvulnerable(true);
      return g;
   }

   /** When a server stops between two saves the original forgets a sale board it has put up, and puts another one on top of it. The forgotten one goes: a quarry never gets built while it stands. */
   static final Set<String> LOWERED = Set.of("ostrand_capital_1_ind_p0", "ostrand_capital_1_ind_p1", "ostrand_capital_1_ind_p5", "ostrand_capital_1_ind_p6", "ironhaven_capital_1_ind_p0", "ironhaven_capital_1_ind_p5", "brinehold_capital_1_ind_p3", "brinehold_capital_1_ind_p8", "brinehold_capital_1_ind_p10", "quarry_saltmarsh_p1", "quarry_saltmarsh_p2", "quarry_saltmarsh_p3", "quarry_saltmarsh_p4");
   static void boards(MinecraftServer s) throws Exception {
      ServerLevel ow = s.overworld();
      var d = net.indcomplex.property.PropertyData.get(ow);
      List<net.indcomplex.property.Claim> all = new ArrayList<>(d.lots.values());
      all.addAll(d.deeds);
      all.addAll(d.exts);
      Set<Long> known = new HashSet<>();
      for (var c : all) { if (c.signPlaced || c.presetSign) known.add(c.signPos); known.addAll(c.signs); }
      var board = net.indcomplex.property.Property.FOR_SALE_SIGN.get();
      int gone = 0;
      for (var c : all) {
         if (!c.signPlaced) continue;
         var at = net.minecraft.core.BlockPos.of(c.signPos);
         // the forgotten board stood right: the one on top of it comes down to its place
         boolean fell = LOWERED.contains(c.key) && ow.getBlockState(at).is(board) && ow.getBlockState(at.below()).isAir();
         if (fell || ow.getBlockState(at).is(board) && ow.getBlockState(at.below()).is(board) && !known.contains(at.below().asLong())) {
            ow.setBlock(at.below(), ow.getBlockState(at), 2 | 16);
            ow.removeBlock(at, false);
            c.signPos = at.below().asLong();
            known.add(c.signPos);
            at = at.below();
            d.setDirty();
            System.out.println("sitetour sets the board of " + c.key + " down to " + at.toShortString());
         }
         for (int y = -8; y <= 8; y++) {
            var p = at.above(y);
            if (known.contains(p.asLong()) || !ow.getBlockState(p).is(board)) continue;
            ow.removeBlock(p, false);
            gone++;
            System.out.println("sitetour takes down a forgotten board of " + c.key + " at " + p.toShortString());
         }
      }
      // a monster room of the wild lies under the Ironhaven quarry: the original takes its cobblestone for somebody's and never builds there
      int room = 0;
      for (var p : net.minecraft.core.BlockPos.betweenClosed(6545, 76, -12716, 6577, 90, -12684)) {
         var b = ow.getBlockState(p);
         if (b.is(net.minecraft.world.level.block.Blocks.COBBLESTONE) || b.is(net.minecraft.world.level.block.Blocks.MOSSY_COBBLESTONE) || b.is(net.minecraft.world.level.block.Blocks.SPAWNER) || b.is(net.minecraft.world.level.block.Blocks.CHEST)) {
            ow.setBlock(p, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2 | 16);
            room++;
         }
      }
      Object mines = call(Class.forName("net.indcomplex.mining.MineBuilder$Data"), null, "get", ow);
      System.out.println("sitetour asks again for the stopped mines " + field(mines, "stopped") + ", " + room + " blocks of a monster room are stone now");
      ((Collection<?>)field(mines, "stopped")).clear();
      ((net.minecraft.world.level.saveddata.SavedData)mines).setDirty();
      System.out.println("sitetour looked at the boards of " + all.size() + " claims, " + gone + " forgotten ones gone");
   }

   static int held;

   static void tick(ServerTickEvent.Post e) {
      MinecraftServer s = e.getServer();
      clock++;
      for (Guest g : guests) { g.ch.outboundMessages().clear(); g.ch.inboundMessages().clear(); }
      try {
         if (Files.exists(OUT.resolve("open.do"))) { if (clock > 260 && script(s)) { clock = Integer.MIN_VALUE; end(s); } return; }
         if (clock == 260) { plan(s); if (Files.exists(OUT.resolve("boards.do"))) { boards(s); Files.delete(OUT.resolve("boards.do")); } if (Files.exists(OUT.resolve("works.do"))) works(s); }
         if (clock < 261) return;
         // the planes of the airports come from their plans alone, so they need no finished round
         if (!parked && s.getTickCount() > 600) {
            parked = true;
            try { airports(); System.out.println("sitetour airports written"); } catch (Exception ex) { System.out.println("sitetour airports failed: " + ex); }
         }
         if (Files.exists(OUT.resolve("posts.do"))) {
            if (!garrison(s)) return;
            if (base != null) base.flush();
            // stopped before its end it goes on the next time: what stands is near itself and passed over
            if (!owed.isEmpty()) { System.out.println("sitetour outposts stopped, " + owed.size() + " to go"); end(s); clock = Integer.MIN_VALUE; return; }
            Files.delete(OUT.resolve("posts.do"));
            Files.writeString(OUT.resolve("outposts.do"), "");
            return;
         }
         if (Files.exists(OUT.resolve("outposts.do"))) { if (scout(s)) { if (base != null) base.flush(); Files.delete(OUT.resolve("outposts.do")); System.out.println("sitetour outposts written"); end(s); clock = Integer.MIN_VALUE; } return; }
         if (Files.exists(OUT.resolve("lights.do"))) { if (lights(s)) { if (base != null) base.flush(); Files.delete(OUT.resolve("lights.do")); System.out.println("sitetour lights done"); end(s); clock = Integer.MIN_VALUE; } return; }
         if (guests.isEmpty() && !conduct(s)) {
            System.out.println("sitetour orders done, guests go round");
            for (int i = 0; i < PLAYERS; i++) guests.add(join(s, i));
         }
         if (round > 0 && !guests.isEmpty()) hurry(e, s);
         if (clock % LOOK != 0) return;
         for (int i = 0; i < guests.size(); i++) look(s, guests.get(i), i);
         if (round > 0 && !guests.isEmpty()) ask(s.overworld());
         if (clock % 2000 == 0) System.out.printf("sitetour %d orders and %d of %d stops left, %d chunks, %d min, %s%s%n", orders.size(), stops.size(), total, kept.size(), (System.nanoTime() - began) / 60000000000L, MapSites.describe(), round > 0 ? ", still to come " + kinds : "");
         boolean over = !guests.isEmpty() && stops.isEmpty() && guests.stream().allMatch(g -> g.stop == null);
         // what is queued is on record already, and would be lost for good; but nothing may hold the end up for ever
         if (over && queued() && ++held < 600) over = false;
         if (over && Files.exists(OUT.resolve("works.do")) && works(s)) over = false;
         if (over || Files.exists(OUT.resolve("stop")) && !at(s.overworld()) && !queued()) {
            if (base != null) base.flush();
            Files.writeString(OUT.resolve(over ? "finished" : "paused"), "ok");
            System.out.println("sitetour " + (over ? "finished" : "paused"));
            guests.clear();
            clock = Integer.MIN_VALUE;
            end(s);
         }
      } catch (Exception ex) { throw new RuntimeException(ex); }
   }

   /** The original dies while it waits for its chunks at a stop, before it saves anything, so all is saved first. */
   static void end(MinecraftServer s) {
      System.out.println("sitetour saved everything: " + s.saveEverything(true, true, true));
      s.halt(false);
   }

   static void look(MinecraftServer s, Guest g, int index) throws Exception {
      ServerLevel ow = s.overworld();
      if (g.stop == null) {
         if (stops.isEmpty()) return;
         // each guest works through a stretch of its own
         int at = stops.size() * index / PLAYERS;
         if (stops.get(at)[2] == 1 && guests.stream().anyMatch(o -> o.stop != null && o.stop[2] == 0)) return;
         if (stops.get(0)[2] == 0 && stops.get(at)[2] == 1) at = 0;
         if (round > 0) {
            // what is wanted most first, and each guest in a stretch of its own of that; places a neighbour has finished are passed over
            stops.removeIf(c -> c[2] == 2 && !left(ow).containsKey(cell(c[0], c[1])));
            if (stops.isEmpty()) return;
            int first = stops.get(0)[3], n = 0;
            while (n < stops.size() && stops.get(n)[3] == first) n++;
            at = n * index / PLAYERS;
         }
         g.stop = stops.remove(at);
         g.since = clock;
         g.quiet = 0;
         g.there = false;
      }
      if (!g.there) {
         if (!ChunkGate.ready(ow, g.stop[0] - 24, g.stop[1] - 24, g.stop[0] + 24, g.stop[1] + 24)) return;
         g.there = true;
         g.left = -1;
         g.moved = clock;
         g.since = clock;
         g.p.teleportTo(ow, g.stop[0] + 0.5, NationMap.get().heightAt(g.stop[0], g.stop[1]) + 60, g.stop[1] + 0.5, 0, 0);
         return;
      }
      // a town never stands still: lamps, plants and people go on, so only what is being built counts
      String why = at(ow) ? "building" : waiting(ow, g) ? "something is still to come" : "";
      g.quiet = why.isEmpty() ? g.quiet + 1 : 0;
      boolean late = clock - g.since > LONGEST;
      if (g.stop[2] == 2) {
         int x = g.stop[0], z = g.stop[1], n = left(ow).getOrDefault(cell(x, z), 0);
         ChunkGate.ready(ow, x - 112, z - 112, x + 112, z + 112);
         if (n != g.left) { g.left = n; g.moved = clock; }
         int all = kinds.getOrDefault("small town", 0);
         if (all != homesLeft) { homesLeft = all; homesMoved = clock; }
         boolean home = homes.contains(cell(x, z));
         if (!late && n > 0 && clock - Math.max(g.moved, home ? homesMoved : 0) < (home ? 1200 : slow.contains(cell(x, z)) ? 1800 : 500)) return;
         g.stop = null;
         return;
      }
      if (!late && (clock - g.since < (round > 0 ? SHORT : STAY) || g.quiet < QUIET)) return;
      if (late) System.out.println("sitetour gave up waiting at " + key(g.stop) + ": " + why + ", " + MapSites.describe());
      Files.writeString(OUT.resolve("done.txt"), key(g.stop) + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
      if (base != null) base.flush();
      g.stop = null;
   }

   static List<long[]> cells;
   static final StringBuilder posts = new StringBuilder();

   static List<String[]> owed;
   static int calm = -1;
   static boolean listed;

   /** Has the original build every outpost that tour/outposts.tsv found free, and those it has down and never finished.
     * With lines "X Z TIER NATION Y" in tour/posts.do only those, over what stands there. True when all stand. */
   static boolean garrison(MinecraftServer s) throws Exception {
      ServerLevel ow = s.overworld();
      Class<?> mil = Class.forName("net.indcomplex.military.Mil"), data = Class.forName("net.indcomplex.military.MilData");
      Object d = call(data, null, "get", ow);
      if (owed == null) {
         owed = new ArrayList<>();
         for (String line : Files.readAllLines(OUT.resolve("posts.do"))) owed.add(line.split(" "));
      }
      if (calm < 0) {
         calm = 0;
         if (owed.isEmpty()) for (Object o : new ArrayList<>((List<?>)field(d, "sites"))) {
            if (!((List<?>)field(o, "slots")).isEmpty() || !field(o, "kind").equals("outpost")) continue;
            var at = (net.minecraft.core.BlockPos)field(o, "center");
            ((List<?>)field(d, "sites")).remove(o);
            net.indcomplex.core.Hooks.reservedAreas.removeIf(b -> b.minX() <= at.getX() && b.maxX() >= at.getX() && b.minZ() <= at.getZ() && b.maxZ() >= at.getZ() && b.maxX() - b.minX() < 90 && b.maxZ() - b.minZ() < 90);
            owed.add(new String[]{"" + at.getX(), "" + at.getZ(), "" + field(o, "tier"), "" + field(o, "nation")});
         }
         int late = owed.size();
         if (Files.size(OUT.resolve("posts.do")) == 0) for (String line : Files.readAllLines(OUT.resolve("outposts.tsv"))) if (line.startsWith("free\t")) owed.add(java.util.Arrays.copyOfRange(line.split("\t"), 1, 5));
         System.out.println("sitetour has " + owed.size() + " outposts built, " + late + " of them late");
      }
      int busy = ((Collection<?>)of(mil, "PENDING")).size() + ((Collection<?>)of(mil, "QUEUE")).size();
      for (int i = 0, n = 0; listed && i < owed.size() && n < 6 && busy < 3; n++) {
         String[] f = owed.get(i);
         int x = Integer.parseInt(f[0]), z = Integer.parseInt(f[1]), far = 112;
         if (!ChunkGate.ready(ow, x - far, z - far, x + far, z + far)) { i++; continue; }
         owed.remove(i);
         Object near = call(data, d, "nearest", new net.minecraft.core.BlockPos(x, 0, z), 320);
         if (near != null) { System.out.println("sitetour no outpost at " + x + " " + z + ", another is near"); continue; }
         call(mil, null, "queueOutpost", ow, new net.minecraft.core.BlockPos(x, (int)call(mil, null, "height", ow, x, z), z), f[3], Integer.parseInt(f[2]), f.length > 4 ? Integer.valueOf(f[4]) : null, null);
         busy++;
      }
      // An outpost is on the list of planned land before it is built, and refuses its own ground when that list is made anew in between: so it
      // stays as it is. `nearest` keeps them off each other.
      var made = net.indcomplex.core.Planned.class.getDeclaredField("builtAt");
      made.setAccessible(true);
      if (listed) made.setInt(null, s.getTickCount());
      else if (busy == 0) { made.setInt(null, -100000); net.indcomplex.core.Planned.taken(ow, land(0, 0, 1), false); listed = true; }
      // the original builds on nothing that stands, unless it does not look
      if (Files.size(OUT.resolve("posts.do")) > 0) NationMap.mapMode = ((Collection<?>)of(mil, "PENDING")).isEmpty();
      if (clock % 1000 == 0) System.out.println("sitetour " + owed.size() + " outposts to go");
      calm = owed.isEmpty() && busy == 0 && !BuildSlices.busy() ? calm + 1 : 0;
      return calm > 200 || Files.exists(OUT.resolve("stop")) && busy == 0;
   }

   /** The outposts Mil.scan would build if a player came by every cell of its grid, asked with its own tests, and all it has built with their slots. */
   static boolean scout(MinecraftServer s) throws Exception {
      ServerLevel ow = s.overworld();
      Class<?> mil = Class.forName("net.indcomplex.military.Mil"), data = Class.forName("net.indcomplex.military.MilData");
      Object d = call(data, null, "get", ow);
      int size = 760;
      if (cells == null) {
         cells = new ArrayList<>();
         Map<Long, long[]> grid = new TreeMap<>();
         for (int cx = -22; cx <= 21; cx++) for (int cz = -22; cz <= 21; cz++) {
            long h = cx * 341873128712L + cz * 132897987541L + 0x5DEECE66DL; h ^= h >>> 21; h *= 0x9E3779B97F4A7C15L; h ^= h >>> 29;
            int x = cx * size + 90 + (int)Math.floorMod(h, (long)size - 180), z = cz * size + 90 + (int)Math.floorMod(h >>> 20, (long)size - 180);
            int roll = (int)Math.floorMod(h >>> 40, 100L), tier = roll < 35 ? 1 : roll < 65 ? 2 : roll < 90 ? 3 : 4;
            grid.put(((long)x << 32) ^ (z & 0xffffffffL), new long[]{x, z, tier});
         }
         for (Object o : (List<?>)field(d, "sites")) {
            var at = (net.minecraft.core.BlockPos)field(o, "center");
            boolean strewn = grid.remove(((long)at.getX() << 32) ^ (at.getZ() & 0xffffffffL)) != null;
            posts.append("site\t").append(strewn ? "strewn" : "town");
            for (String f : List.of("id", "kind", "tier", "nation", "w", "d")) posts.append('\t').append(field(o, f));
            posts.append('\t').append(spot(at)).append('\t').append(spot(field(o, "groundSpawn"))).append('\t').append(spot(field(o, "airSpawn")));
            for (String f : List.of("alarmLamps", "floodLamps", "gateClosed", "gateOpen")) {
               posts.append('\t');
               for (Object p : (List<?>)field(o, f)) posts.append(spot(p)).append(' ');
            }
            posts.append('\t');
            for (Object l : (List<?>)field(o, "slots")) posts.append(spot(field(l, "pos"))).append(',').append(field(l, "kind")).append(',').append(field(l, "arg")).append(',').append(field(l, "patrol")).append(',').append(field(l, "yaw")).append(' ');
            posts.append('\n');
         }
         for (long[] c : grid.values()) {
            int x = (int)c[0], z = (int)c[1], t = (int)c[2];
            if (Math.abs(x) > 15900 || Math.abs(z) > 15900 || NationMap.get().heightAt(x, z) < 60) continue;
            if (net.indcomplex.core.KeepOut.onRoad(x - 28, z - 28, x + 28, z + 28)) { posts.append("no\t" + x + "\t" + z + "\t" + t + "\troad\n"); continue; }
            if (net.indcomplex.core.Planned.taken(ow, land(x, z, t), false)) { posts.append("no\t" + x + "\t" + z + "\t" + t + "\tplanned land\n"); continue; }
            cells.add(c);
         }
         System.out.println("sitetour looks at " + cells.size() + " of " + grid.size() + " places for outposts");
      }
      for (int i = 0, n = 0; i < cells.size() && n < 24; n++) {
         long[] c = cells.get(i);
         int x = (int)c[0], z = (int)c[1], t = (int)c[2];
         if (!ChunkGate.ready(ow, x - 60, z - 60, x + 60, z + 60)) { i++; continue; }
         cells.remove(i);
         String why = "";
         var town = net.indcomplex.core.Hooks.townCenter.get(ow);
         int hh = (int)call(mil, null, "height", ow, x, z);
         String nation = hh < ChunkGate.sea(ow) + 1 ? null : (String)call(mil, null, "nationOf", ow, new net.minecraft.core.BlockPos(x, hh, z));
         var b = land(x, z, t);
         int y = (int)call(mil, null, "groundBase", ow, x, z, (b.maxX() - b.minX() + 1) / 2, (b.maxZ() - b.minZ() + 1) / 2);
         if (town != null && Math.hypot(x - town.getX(), z - town.getZ()) < 600) why = "town";
         else if (hh < ChunkGate.sea(ow) + 1) why = "water";
         else if (nation == null) why = "nobody's land";
         else if (call(data, d, "nearest", new net.minecraft.core.BlockPos(x, 0, z), 320) != null) why = "another is near";
         else if (MapSites.standing(ow, b.minX(), b.minZ(), b.maxX(), b.maxZ(), y) instanceof String at) why = at;
         posts.append(why.isEmpty() ? "free" : "no").append("\t" + x + "\t" + z + "\t" + t + "\t").append(why.isEmpty() ? nation + "\t" + y : why).append('\n');
      }
      if (!cells.isEmpty()) return false;
      Files.writeString(OUT.resolve("outposts.tsv"), posts);
      hideouts();
      airports();
      return true;
   }

   static long cell(int x, int z) { return ((long)Math.floorDiv(x, CELL) << 32) ^ (Math.floorDiv(z, CELL) & 0xffffffffL); }

   static Map<Long, Integer> left;
   static final Map<String, Integer> kinds = new TreeMap<>();
   static int leftAt = -1, round, before = Integer.MAX_VALUE;

   /** How soon somebody should go there: single buildings that are missing, then small towns, airports and the new areas, then the rest, highways last. */
   static final Map<Long, Integer> use = new java.util.HashMap<>();
   static int useOf(String kind) {
      return switch (kind) {
         case "company", "pharma headquarters", "pharmacy", "gas station", "bank", "ticket booth" -> 0;
         case "airport", "area", "pier", "small town" -> 1;
         case "highway" -> 3;
         default -> 2;
      };
   }

   static void owe(String kind, int x, int z) {
      use.merge(cell(x, z), useOf(kind), Math::min); left.merge(cell(x, z), 1, Integer::sum); kinds.merge(kind, 1, Integer::sum); }
   static StringBuilder whose;
   static void owe(String kind, Collection<?> all, Collection<?> done) {
      if (whose != null) for (Object k : all) whose.append(kind).append('\t').append(net.minecraft.world.level.ChunkPos.getX((Long)k)).append('\t').append(net.minecraft.world.level.ChunkPos.getZ((Long)k)).append('\n');
      for (Object k : all) if (!done.contains(k)) { long c = (Long)k; owe(kind, net.minecraft.world.level.ChunkPos.getX(c) * 16 + 8, net.minecraft.world.level.ChunkPos.getZ(c) * 16 + 8); }
   }
   static net.minecraft.world.level.saveddata.SavedData make(String type) {
      try { var c = Class.forName(type).getDeclaredConstructor(); c.setAccessible(true); return (net.minecraft.world.level.saveddata.SavedData)c.newInstance(); }
      catch (Exception ex) { throw new RuntimeException(ex); }
   }

   /** How many chunks each cell still waits for, by the lists of every builder that only works near a player. Counted once every look. */
   static Map<Long, Integer> left(ServerLevel ow) {
      try { return count(ow); } catch (Exception ex) { throw new RuntimeException(ex); }
   }

   static Map<Long, Integer> count(ServerLevel ow) throws Exception {
      if (leftAt == clock) return left;
      leftAt = clock;
      left = new TreeMap<>();
      kinds.clear();
      use.clear();
      String at = "net.indcomplex.";
      Class<?> roads = Class.forName(at + "living.road.LivingRoads");
      Object done = call(Class.forName(at + "living.road.LivingRoads$Done"), null, "of", ow.getServer());
      Collection<?> laid = (Collection<?>)field(done, "chunks"), later = (Collection<?>)of(roads, "later");
      // what is laid never comes back, so each count only asks for what the last one still missed
      if (highways == null || whose != null) highways = new ArrayList<>(((Map<?, ?>)field(call(roads, null, "data"), "segs")).keySet());
      if (whose == null) highways.removeIf(laid::contains);
      owe("highway", highways, later.isEmpty() ? laid : new Both(laid, later));

      Collection<?> areas = (Collection<?>)field(call(Class.forName(at + "area.AreaSites$Done"), null, "of", ow.getServer()), "chunks");
      Object air = call(Class.forName(at + "aviation.AirData"), null, "get", ow.getServer());
      Class<?> ports = Class.forName(at + "aviation.Airports");
      for (Object a : (Collection<?>)call(ports, null, "all")) {
         if (!(boolean)call(ports, null, "ready", ow.getServer(), a) || ((Collection<?>)field(air, "done")).contains("blocked:" + field(a, "id"))) continue;
         owe("airport", (Collection<?>)call(ports, null, "chunks", a), (Collection<?>)call(air.getClass(), air, "of", field(a, "id")));
      }
      var zones = (Collection<?>)call(Class.forName(at + "area.AreaData"), null, "all");
      if (grounds == null) grounds = new HashSet<>();
      Set<Object> ground = grounds;
      if (ground.isEmpty()) for (Object a : zones) for (Object o : (Collection<?>)call(Class.forName(at + "area.AreaLayout"), null, "boxes", a)) {
         int[] b = (int[])o;
         for (int x = b[0] >> 4; x <= (b[2] - 1) >> 4; x++) for (int z = b[1] >> 4; z <= (b[3] - 1) >> 4; z++) ground.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
      }
      owe("area", ground, areas);
      Object pier = ow.getDataStorage().get(new net.minecraft.world.level.saveddata.SavedData.Factory<net.minecraft.world.level.saveddata.SavedData>(() -> make("net.indcomplex.living.hub.Piers$Done"), (t, p) -> load("net.indcomplex.living.hub.Piers$Done", t, p), null), "indc_living_piers");
      Set<Object> planks = new HashSet<>();
      for (Object a : zones) for (Object c : (Collection<?>)call(Class.forName(at + "living.hub.Piers"), null, "columns", a)) planks.add(net.minecraft.world.level.ChunkPos.asLong(((int[])c)[0] >> 4, ((int[])c)[1] >> 4));
      owe("pier", planks, pier == null ? Set.of() : (Collection<?>)field(pier, "chunks"));

      Set<Object> quay = new HashSet<>();
      if ((boolean)call(Class.forName(at + "naval.CapitalPort"), null, "mapHasLand", ow)) for (int x = -5496 >> 4; x <= -5414 >> 4; x++) for (int z = -1650 >> 4; z <= -1510 >> 4; z++) quay.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
      owe("capital port", quay, (Collection<?>)field(call(Class.forName(at + "naval.CapitalPort$Done"), null, "get", ow), "chunks"));

      Object mines = call(Class.forName(at + "mining.MineBuilder$Data"), null, "get", ow);
      for (Object m : (Collection<?>)call(Class.forName(at + "mining.MineSites"), null, "all")) {
         Object id = field(m, "id");
         if (((Collection<?>)field(mines, "complete")).contains(id) || ((Collection<?>)field(mines, "stopped")).contains(id)) continue;
         owe("mine", (Collection<?>)call(Class.forName(at + "mining.MineBuilder"), null, "chunks", m), ((Map<Object, Collection<?>>)field(mines, "done")).getOrDefault(id, Set.of()));
      }
      Class<?> plots = Class.forName(at + "property.PlotDistricts");
      Object lots = call(Class.forName(at + "property.PlotDistricts$Data"), null, "get", ow);
      for (Object d : (Collection<?>)call(plots, null, "load")) {
         Object id = call(d.getClass(), d, "id");
         if (((Collection<?>)field(lots, "complete")).contains(id) || ((Collection<?>)field(lots, "stopped")).contains(id)) continue;
         if (!(boolean)call(plots, null, "registered", net.indcomplex.property.PropertyData.get(ow), d)) { kinds.merge("district not on the books", 1, Integer::sum); continue; }
         owe("district", (Collection<?>)call(plots, null, "chunks", call(plots, null, "line", ow, d)), ((Map<Object, Collection<?>>)field(lots, "done")).getOrDefault(id, Set.of()));
      }
      Object docks = call(Class.forName(at + "shipyard.DockData"), null, "get", ow);
      for (Object d : (Collection<?>)call(Class.forName(at + "shipyard.DockDef"), null, "list")) {
         Object st = call(docks.getClass(), docks, "st", field(d, "id"));
         var c = (net.minecraft.core.BlockPos)call(d.getClass(), d, "center", 64);
         if (!(boolean)field(st, "built") && !(boolean)field(st, "skipped")) owe("dry dock", c.getX(), c.getZ());
      }
      Object blend = call(Class.forName(at + "world.Blend$Data"), null, "get", ow);
      for (Object o : ((Map<?, ?>)field(blend, "pendS")).values()) { int[] v = (int[])o; owe("ring", (v[0] + v[2]) / 2, (v[1] + v[3]) / 2); }
      for (Object o : ((Map<?, ?>)field(blend, "pendR")).values()) { int[] v = (int[])o; owe("street", v[0], v[2]); }
      towns(ow);
      firms(ow);
      patches(ow);
      return left;
   }

   /** Cells where a small town is not done. They are built one after the other all over the map, so whoever waits at one waits for all. */
   static final Set<Long> homes = new HashSet<>();
   static int homesLeft = -1, homesMoved;
   static List<Object> highways;
   static Set<Object> grounds;
   static final Map<String, Object> shores = new java.util.HashMap<>();
   /** Two collections as one, only to be asked whether something is in them. */
   static class Both extends java.util.AbstractCollection<Object> {
      final Collection<?> a, b;
      Both(Collection<?> a, Collection<?> b) { this.a = a; this.b = b; }
      @Override public boolean contains(Object o) { return a.contains(o) || b.contains(o); }
      @Override public java.util.Iterator<Object> iterator() { throw new UnsupportedOperationException(); }
      @Override public int size() { return a.size() + b.size(); }
   }

   /** Those who build in steps instead of chunks: the 48 small towns with their homes and lots, finished factories, harbour shores, paving, drives and air bases. */
   static void towns(ServerLevel ow) throws Exception {
      String at = "net.indcomplex.";
      Class<?> living = Class.forName(at + "living.town.LivingTowns");
      homes.clear();
      CompoundTag data = (CompoundTag)field(call(Class.forName(at + "living.town.LivingTowns$State"), null, "of", ow.getServer()), "data");
      Map<?, ?> refused = (Map<?, ?>)of(living, "REFUSED");
      for (Object pl : (Collection<?>)call(living, null, "places")) {
         String key = (String)call(pl.getClass(), pl, "key");
         CompoundTag tag = data.getCompound(key);
         long no = refused.get(key) instanceof Long l ? l : 0L, done = tag.getLong("done") | no;
         List<?> small = (List<?>)call(pl.getClass(), pl, "towns"), lots = (List<?>)call(pl.getClass(), pl, "lots");
         int per = (int)call(pl.getClass(), pl, "townSteps");
         for (int i = 0; i < small.size() * per + lots.size() && i < 64; i++) {
            if ((done >>> i & 1) != 0) continue;
            if (i < small.size() * per) {
               Object t = small.get(i / per);
               if (!tag.contains("h" + i / per) && (no >>> i / per * per & 1) != 0) continue;   // no streets, no town
               int x = (int)call(t.getClass(), t, "x"), z = (int)call(t.getClass(), t, "z");
               owe("small town", x, z);
               if (i % per == 0 && !tag.contains("wild" + i / per)) owe("small town", x, z);   // its trees are felled first
               homes.add(cell(x, z));
            } else {
               Object l = lots.get(i - small.size() * per);
               int[] b = (int[])call(l.getClass(), l, "box");
               int x = (b[0] + b[2]) / 2, z = (b[1] + b[3]) / 2;
               owe("small town", x, z);
               if (!tag.contains("wild_" + call(l.getClass(), l, "id"))) owe("small town", x, z);
               homes.add(cell(x, z));
            }
         }
      }
      CompoundTag sales = data.getCompound("sales");
      for (String id : sales.getAllKeys()) { int[] b = sales.getCompound(id).getIntArray("box"); owe("small town", (b[0] + b[2]) / 2, (b[1] + b[3]) / 2); }

      Collection<?> picked = (Collection<?>)field(call(Class.forName(at + "property.NationFactory$Data"), null, "get", ow), "picked");
      for (var c : net.indcomplex.property.PropertyData.get(ow).exts) if (picked.contains(c.key)) owe("factory", (c.x0 + c.x1) / 2, (c.z0 + c.z1) / 2);

      Class<?> harbor = Class.forName(at + "factions.Harbor");
      Object pass = call(Class.forName(at + "factions.Harbor$Data"), null, "get", ow);
      var built = (Collection<?>)field(call(Class.forName(at + "map.MapState"), null, "get", ow), "built");
      int reach = (int)of(harbor, "REACH");
      for (var m : net.indcomplex.map.NationMap.get().sites) {
         if (m.harbour() == null || !built.contains(m.id()) || ((Collection<?>)field(pass, "done")).contains(m.id())) continue;
         if (!shores.containsKey(m.id())) shores.put(m.id(), call(harbor, null, "of", ow, m));
         Object h = shores.get(m.id());
         if (h == null) continue;
         int x0 = (int)field(h, "x0"), z0 = (int)field(h, "z0"), w = (int)field(h, "w");
         Object had = ((Map<?, ?>)field(pass, "chunks")).get(m.id());
         List<Object> all = new ArrayList<>();
         for (int x = x0 - reach >> 4; x <= x0 + w + reach >> 4; x++) for (int z = z0 - reach >> 4; z <= z0 + w + reach >> 4; z++) all.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
         owe("harbour", all, had == null ? Set.of() : (Collection<?>)had);
      }

      Class<?> comb = Class.forName(at + "factions.CombRoad");
      var laid = (Collection<?>)field(call(Class.forName(at + "factions.CombRoad$Data"), null, "get", ow), "done");
      var failed = (Collection<?>)of(comb, "failed");
      for (Object w : (Collection<?>)call(comb, null, "wants", ow)) {
         Object id = call(w.getClass(), w, "id");
         if (!laid.contains(id) && !failed.contains(id)) owe("drive", (int)call(w.getClass(), w, "sx"), (int)call(w.getClass(), w, "sz"));
      }
      int piece = (int)of(comb, "PIECE");
      for (var e : ((Map<?, ?>)of(comb, "paveTiles")).entrySet()) {
         List<?> tiles = (List<?>)e.getValue();
         if (!laid.contains("pave:" + e.getKey())) for (int i = 0; i < tiles.size(); i += piece) if (!laid.contains("pave:" + e.getKey() + ":" + i)) owe("paving", ((int[])tiles.get(i))[0], ((int[])tiles.get(i))[1]);
      }
      for (var b : net.indcomplex.map.NationMap.get().sites) if (b.kind().equals("base") && built.contains(b.id()) && !laid.contains("base:" + b.id())) owe("air base", b.x(), b.z());
   }

   static final Set<Long> slow = new HashSet<>();
   static final Map<String, NationMap.Site> lost = new TreeMap<>();
   static final Set<String> asked = new HashSet<>();

   /** What a settlement asks for when it is built, as Factions and Sites6 tell it: kind and radius. */
   static Object[] settlement(NationMap.Site t) throws Exception {
      return switch (t.kind()) {
         case "capital" -> new Object[]{"capital", 112};
         case "town" -> new Object[]{call(Class.forName("net.indcomplex.factions.Towns"), null, "settlementKind", t.variant()), 52};
         case "colony" -> new Object[]{"town", 72};
         case "hamlet" -> new Object[]{"village", 36};
         default -> null;
      };
   }

   /** Those who take their time: company buildings, pharma headquarters and pharmacies, and the gas stations and banks whose turn was lost when a server stopped. */
   static void firms(ServerLevel ow) throws Exception {
      String at = "net.indcomplex.";
      slow.clear();
      lost.clear();
      var stand = (Map<?, ?>)field(call(Class.forName(at + "npcco.NpcData"), null, "get", ow.getServer()), "built");
      for (Object p : (Collection<?>)call(Class.forName(at + "npcco.NpcCompanies"), null, "places")) {
         Object b = stand.get(call(p.getClass(), p, "key"));
         if (b == null || !(boolean)field(b, "done")) late("company", ((Number)call(p.getClass(), p, "cx")).intValue(), ((Number)call(p.getClass(), p, "cz")).intValue());
      }
      Object pharma = call(Class.forName(at + "pharma.PharmaData"), null, "get", ow.getServer());
      for (Object h : (Collection<?>)call(Class.forName(at + "pharma.PharmaBuild"), null, "hqSites"))
         if (!((Collection<?>)field(pharma, "hqBuilt")).contains(field(h, "company"))) late("pharma headquarters", (int)field(h, "cx"), (int)field(h, "cz"));
      var built = MapState.get(ow).built;
      var gas = (Collection<?>)field(call(Class.forName(at + "oil.OilData"), null, "get", ow.getServer()), "keys");
      var safe = (Collection<?>)field(call(Class.forName(at + "heists.HeistData"), null, "get", ow.getServer()), "keys");
      for (var t : NationMap.get().sites) {
         Object[] as = settlement(t);
         if (as == null || !built.contains(t.id())) continue;
         if ((t.kind().equals("capital") || t.kind().equals("town")) && !((Collection<?>)field(pharma, "done")).contains("ph:" + t.id())) late("pharmacy", t.x(), t.z());
         String n = ((String)call(NationMap.class, null, "known", t.nation())).toLowerCase(java.util.Locale.ROOT), c = t.x() + "," + t.z();
         if (!gas.contains("station:" + c)) { late("gas station", t.x(), t.z()); lost.put("gas " + t.id(), t); }
         boolean cap = as[0].equals("capital");
         if (cap && !safe.contains("bank:" + n + ":capital:" + c) || cap && (n.equals("valemont") || n.equals("red_mesa")) && !safe.contains("casino:" + n + ":" + c)
               || (as[0].equals("town") || as[0].equals("port")) && !safe.contains("branch:" + n + ":" + c)) { late("bank", t.x(), t.z()); lost.put("bank " + t.id(), t); }
      }
   }
   static final List<net.minecraft.core.BlockPos> booths = new ArrayList<>();
   /** The ticket booths of the harbours, and the small patches that are only tried where the ground is loaded. */
   static void patches(ServerLevel ow) throws Exception {
      booths.clear();
      Class<?> ports = Class.forName("net.indcomplex.aviation.Airports");
      for (Object o : (Collection<?>)field(call(Class.forName("net.indcomplex.ship.ShipData"), null, "get", ow.getServer()), "stops")) {
         if ((long)field(o, "counter") != Long.MIN_VALUE || field(o, "kind").equals("market")) continue;
         var b = net.minecraft.core.BlockPos.of((long)field(o, "pos"));
         late("ticket booth", b.getX(), b.getZ());
         booths.add(b);
      }
      for (String n : List.of("CombBuild", "FitBuild")) {
         Class<?> c = Class.forName("net.indcomplex.world." + n);
         Object patch = of(c, "patch");
         if (patch == null) continue;
         var had = (Collection<?>)field(call(Class.forName("net.indcomplex.world." + n + "$Data"), null, "get", ow), "done");
         var told = (Collection<?>)of(c, "told");
         for (Object q : (Collection<?>)field(patch, "pieces")) {
            Object id = field(q, "id");
            if (had.contains(id) || told.contains(id)) continue;
            var m = ((net.minecraft.world.level.levelgen.structure.BoundingBox)field(q, "box")).getCenter();
            late("patch", m.getX(), m.getZ());
         }
      }
   }
   static void late(String kind, int x, int z) { owe(kind, x, z); slow.add(cell(x, z)); }

   /** Asks once more for what a settlement lost, when somebody is there and its ground is loaded, and gives company buildings back their lost record. */
   static void ask(ServerLevel ow) throws Exception {
      Class<?> oil = Class.forName("net.indcomplex.oil.OilBuild"), safes = Class.forName("net.indcomplex.heists.Heists");
      for (var e : new TreeMap<>(lost).entrySet()) {
         var t = e.getValue();
         if (asked.contains(e.getKey()) || guests.stream().noneMatch(g -> g.there && Math.hypot(g.p.getX() - t.x(), g.p.getZ() - t.z()) < 150)) continue;
         Object[] as = settlement(t);
         int reach = (int)as[1] + 110;
         if (!ChunkGate.ready(ow, t.x() - reach, t.z() - reach, t.x() + reach, t.z() + reach)) continue;
         asked.add(e.getKey());
         call(e.getKey().startsWith("gas") ? oil : safes, null, "onSettlement", ow, new net.minecraft.core.BlockPos(t.x(), t.y(), t.z()), call(NationMap.class, null, "known", t.nation()), as[0], as[1]);
         System.out.println("sitetour asks again for the " + e.getKey() + " as " + as[0]);
      }
      for (var b : booths) {
         if (guests.stream().anyMatch(g -> Math.hypot(g.p.getX() - b.getX(), g.p.getZ() - b.getZ()) < 60)) continue;
         for (Guest g : guests) if (g.there && g.stop != null && g.stop[2] == 2 && cell(g.stop[0], g.stop[1]) == cell(b.getX(), b.getZ())) { g.p.teleportTo(ow, b.getX() + 0.5, b.getY() + 40, b.getZ() + 0.5, 0, 0); break; }
      }
      Class<?> firms = Class.forName("net.indcomplex.npcco.NpcBuildings");
      var held = (Collection<?>)of(firms, "held");
      if (held.isEmpty()) return;
      Object data = call(Class.forName("net.indcomplex.npcco.NpcData"), null, "get", ow.getServer());
      for (Object p : (Collection<?>)call(Class.forName("net.indcomplex.npcco.NpcCompanies"), null, "places")) {
         String key = (String)call(p.getClass(), p, "key");
         if (!held.contains(key) || asked.contains(key) || !(((Map<?, ?>)of(firms, "SPOTS")).get(key) instanceof int[] off) || off.length != 2) continue;
         int y = ((Number)call(p.getClass(), p, "y")).intValue(), same = 0;
         Object plan = call(firms, null, "plan", call(firms, null, "moved", p, off[0], off[1]), y);
         var box = (net.minecraft.world.level.levelgen.structure.BoundingBox)field(plan, "box");
         if (!ChunkGate.ready(ow, box.minX(), box.minZ(), box.maxX(), box.maxZ())) continue;
         asked.add(key);
         var want = (Map<?, ?>)field(plan, "blocks");
         for (var e : want.entrySet()) if (ow.getBlockState((net.minecraft.core.BlockPos)e.getKey()).is(((BlockState)e.getValue()).getBlock())) same++;
         System.out.println("sitetour " + key + " was refused, " + same + " of its " + want.size() + " blocks stand");
         if (same * 2 < want.size()) continue;
         var make = Class.forName("net.indcomplex.npcco.NpcData$Built").getDeclaredConstructor();
         make.setAccessible(true);
         Object b = make.newInstance();
         for (Object[] v : new Object[][]{{"ground", y}, {"dx", off[0]}, {"dz", off[1]}}) { Field f = b.getClass().getDeclaredField((String)v[0]); f.setAccessible(true); f.set(b, v[1]); }
         @SuppressWarnings("unchecked") var all = (Map<Object, Object>)field(data, "built");
         all.put(key, b);
         ((net.minecraft.world.level.saveddata.SavedData)data).setDirty();
         held.remove(key);
      }
   }

   /** Queues the original forgets when it stops. */
   static boolean queued() throws Exception {
      for (String[] q : new String[][]{{"oil.OilBuild", "PENDING"}, {"oil.OilBuild", "Q"}, {"heists.Heists", "PENDING"}, {"heists.Jobs", "Q"}, {"military.Mil", "PENDING"}, {"military.Mil", "QUEUE"}})
         if (!((Collection<?>)of(Class.forName("net.indcomplex." + q[0]), q[1])).isEmpty()) return true;
      return false;
   }

   static net.minecraft.world.level.saveddata.SavedData load(String type, CompoundTag t, net.minecraft.core.HolderLookup.Provider p) {
      try { return (net.minecraft.world.level.saveddata.SavedData)call(Class.forName(type), null, "load", t, p); } catch (Exception ex) { throw new RuntimeException(ex); }
   }

   static Set<Long> piers;
   static List<net.minecraft.world.level.ChunkPos> sold = List.of();
   /** The small towns put one home on sale after the other, and all of them wait for the ground of the first in line: it is kept loaded. */
   static void sale(MinecraftServer s) throws Exception {
      ServerLevel ow = s.overworld();
      CompoundTag sales = ((CompoundTag)field(call(Class.forName("net.indcomplex.living.town.LivingTowns$State"), null, "of", s), "data")).getCompound("sales");
      List<net.minecraft.world.level.ChunkPos> want = new ArrayList<>();
      if (!sales.isEmpty()) {
         int[] b = sales.getCompound(sales.getAllKeys().iterator().next()).getIntArray("box");
         for (int x = b[0] >> 4; x <= b[2] >> 4; x++) for (int z = b[1] >> 4; z <= b[3] >> 4; z++) want.add(new net.minecraft.world.level.ChunkPos(x, z));
      }
      if (want.equals(sold)) return;
      for (var c : sold) ow.setChunkForced(c.x, c.z, false);
      for (var c : want) ow.setChunkForced(c.x, c.z, true);
      sold = want;
   }

   static Object roadsDone, groundDone, airDone;

   /** The builders of roads, areas and airports lay one chunk every second tick, whoever waits. Here each goes on while there is something loaded, for a tenth of a second. */
   static void hurry(ServerTickEvent.Post e, MinecraftServer s) throws Exception {
      if (s.getTickCount() % 2 != 0) return;
      if (s.getTickCount() % 10 == 0) sale(s);
      ServerLevel ow = s.overworld();
      Class<?> roads = Class.forName("net.indcomplex.living.road.LivingRoads"), ground = Class.forName("net.indcomplex.area.AreaSites"), ports = Class.forName("net.indcomplex.aviation.Airports");
      if (roadsDone == null) {
         roadsDone = field(call(Class.forName("net.indcomplex.living.road.LivingRoads$Done"), null, "of", s), "chunks");
         groundDone = field(call(Class.forName("net.indcomplex.area.AreaSites$Done"), null, "of", s), "chunks");
         airDone = field(call(Class.forName("net.indcomplex.aviation.AirData"), null, "get", s), "built");
      }
      if (piers == null) {
         // the pier builder writes past the edge of what is loaded, and the server waits for each such chunk
         piers = new HashSet<>();
         for (Object a : (Collection<?>)call(Class.forName("net.indcomplex.area.AreaData"), null, "all")) for (Object c : (Collection<?>)call(Class.forName("net.indcomplex.living.hub.Piers"), null, "columns", a))
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) piers.add(net.minecraft.world.level.ChunkPos.asLong((((int[])c)[0] >> 4) + x, (((int[])c)[1] >> 4) + z));
         for (long c : piers) ow.setChunkForced(net.minecraft.world.level.ChunkPos.getX(c), net.minecraft.world.level.ChunkPos.getZ(c), true);
         System.out.println("sitetour keeps " + piers.size() + " chunks of the piers loaded");
      } else if (!piers.isEmpty() && kinds.getOrDefault("pier", 0) == 0 && leftAt > 0) {
         for (long c : piers) ow.setChunkForced(net.minecraft.world.level.ChunkPos.getX(c), net.minecraft.world.level.ChunkPos.getZ(c), false);
         piers.clear();
      }
      long end = System.nanoTime() + 100_000_000L;
      boolean road = true, land = true, air = true;
      Class<?> wild = Class.forName("net.indcomplex.living.town.Wild");
      for (int i = 0; i < 6 && of(wild, "job") != null; i++) call(wild, null, "tick", e);
      while ((road || land || air) && System.nanoTime() < end) {
         if (road) { long was = roadMark(roads); call(roads, null, "tick", e); road = roadMark(roads) != was; }
         if (land) { int was = ((Collection<?>)groundDone).size(); call(ground, null, "step", ow); land = ((Collection<?>)groundDone).size() != was; }
         if (air) { int was = airMark(); call(ports, null, "step", ow, s.getTickCount()); air = airMark() != was; }
      }
   }
   static long roadMark(Class<?> roads) throws Exception { return (((Collection<?>)roadsDone).size() + (long)((Collection<?>)of(roads, "later")).size()) * 1000 + (int)of(roads, "curCol"); }
   static int airMark() { int n = 0; for (Object c : ((Map<?, ?>)airDone).values()) n += ((Collection<?>)c).size(); return n; }

   /** The next round, instead of the usual one: every site of the map and company lot once, then the cells something is still owed in, until a round changes nothing. */
   static boolean works(MinecraftServer s) throws Exception {
      ServerLevel ow = s.overworld();
      if (round == 0) whose = new StringBuilder();
      var want = left(ow);
      if (round == 0) {
         for (var t : NationMap.get().sites) {
            int h = MapSites.sizeFor(t) / 2 + 8;
            for (int x = t.x() - h >> 4; x <= t.x() + h >> 4; x++) for (int z = t.z() - h >> 4; z <= t.z() + h >> 4; z++) whose.append(t.kind()).append('\t').append(x).append('\t').append(z).append('\n');
         }
         Files.writeString(OUT.resolve("whose.txt"), whose);
         whose = null;
      }
      int sum = kinds.values().stream().mapToInt(n -> n).sum();
      System.out.println("sitetour works round " + round + ": " + want.size() + " cells, still to come " + kinds);
      if (round > 0 && sum >= before || round > 6) { for (var e : want.entrySet()) System.out.println("sitetour never came " + (int)(e.getKey() >> 32) * CELL + "," + (int)(long)e.getKey() * CELL + " " + e.getValue()); return false; }
      if (round++ > 0) before = sum;
      stops.clear();
      if (round == 1) {
         for (var t : NationMap.get().sites) stops.add(new int[]{t.x(), t.z(), 0, 2});
         for (Object p : (Collection<?>)call(Class.forName("net.indcomplex.npcco.NpcCompanies"), null, "places")) { int[] b = (int[])call(p.getClass(), p, "rect"); stops.add(new int[]{(b[0] + b[2]) / 2, (b[1] + b[3]) / 2, 0, 2}); }
         stops.removeIf(c -> done.contains(key(c)));
      }
      for (long c : want.keySet()) stops.add(new int[]{(int)(c >> 32) * CELL + CELL / 2, (int)c * CELL + CELL / 2, 2, use.get(c)});
      stops.sort((a, b) -> {
         if (a[3] != b[3]) return a[3] - b[3];
         int ra = Math.floorDiv(a[1], 1000), rb = Math.floorDiv(b[1], 1000);
         return ra != rb ? ra - rb : (ra & 1) == 0 ? a[0] - b[0] : b[0] - a[0];
      });
      total = stops.size();
      System.out.println("sitetour goes to " + total + " stops, " + stops.stream().filter(c -> c[2] == 0).count() + " of them sites");
      return !stops.isEmpty();
   }

   static final class Patch { int x, z, pass, since; final List<net.minecraft.world.level.ChunkPos> chunks = new ArrayList<>(); }
   static List<Patch> patches;
   static long lamps, panes;

   /** Town windows, street lamps and soft lights in every town, by the original's own code: it does it only where a player comes near. At noon, so all of it is dark. */
   static boolean lights(MinecraftServer s) throws Exception {
      ServerLevel ow = s.overworld();
      Class<?> glow = Class.forName("net.indcomplex.world.TownGlow"), work = Class.forName("net.indcomplex.routines.Switcher");
      Object zones = call(Class.forName("net.indcomplex.routines.RoutData"), null, "get", ow);
      if (patches == null) {
         ow.setDayTime(ow.getDayTime() / 24000 * 24000 + 6000);
         Map<Long, Patch> all = new TreeMap<>();
         for (long k : kept) {
            var c = new net.minecraft.world.level.ChunkPos(k);
            int x = c.getMiddleBlockX(), z = c.getMiddleBlockZ();
            if ((int)call(glow, null, "ground", ow, x, z) == Integer.MIN_VALUE && !(boolean)call(zones.getClass(), zones, "inZone", x, z)) continue;
            Patch p = all.computeIfAbsent(((long)(c.x >> 3) << 32) ^ (c.z >> 3 & 0xffffffffL), n -> new Patch());
            p.x = c.x >> 3;
            p.z = c.z >> 3;
            p.chunks.add(c);
         }
         patches = new ArrayList<>(all.values());
         System.out.println("sitetour lights " + patches.stream().mapToInt(p -> p.chunks.size()).sum() + " chunks in " + patches.size() + " patches");
      }
      long end = System.nanoTime() + 200_000_000L;
      for (int i = 0, n = 0; i < patches.size() && n < 10 && System.nanoTime() < end; n++) {
         Patch p = patches.get(i);
         if (!ChunkGate.ready(ow, p.x * 128 - 16, p.z * 128 - 16, p.x * 128 + 143, p.z * 128 + 143) || clock - p.since < 40) { i++; continue; }
         int epoch = (int)call(Class.forName("net.indcomplex.routines.Glow"), null, "epoch", ow);
         for (var c : p.chunks) {
            var ch = ow.getChunkSource().getChunkNow(c.x, c.z);
            for (int k = 0, did = 1; p.pass == 0 && did > 0 && k < 40; k++) panes += did = (int)call(work, null, "visit", ow, c.x, c.z, epoch, false);
            int g = (int)call(glow, null, "ground", ow, c.getMiddleBlockX(), c.getMiddleBlockZ());
            // the light of the pass before has spread by now
            if (p.pass > 0 && g != Integer.MIN_VALUE) lamps += (int)call(glow, null, "light", ow, ch, g);
         }
         p.since = clock;
         if (++p.pass > 3) patches.remove(i); else i++;
      }
      if (clock % 2000 == 0) System.out.println("sitetour lights " + patches.size() + " patches left, " + panes + " windows and lamps, " + lamps + " soft lights");
      return patches.isEmpty();
   }

   /** What the original has down as built and lost when the server stopped before its turn: tour/repair.do has lines "site ID", "oil KIND x0 z0", "safe KEY x0 z0" and "branch NATION KIND TOWNX TOWNZ X Y Z FRONT". */
   static void repair(ServerLevel ow) throws Exception {
      Object oil = call(Class.forName("net.indcomplex.oil.OilData"), null, "get", ow.getServer());
      var sites = (List<?>)field(oil, "sites");
      var keys = (Collection<?>)field(oil, "keys");
      for (String line : Files.readAllLines(OUT.resolve("repair.do"))) {
         String[] f = line.trim().split(" ");
         if (f[0].equals("site")) { System.out.println("sitetour builds again " + f[1] + ": " + MapState.get(ow).built.remove(f[1])); MapState.get(ow).setDirty(); continue; }
         if (f[0].equals("branch")) { branch(ow, f); continue; }
         if (f[0].equals("safe")) { safe(ow, f[1], Integer.parseInt(f[2]), Integer.parseInt(f[3])); continue; }
         for (var it = sites.iterator(); it.hasNext(); ) {
            Object o = it.next();
            var b = (net.minecraft.world.level.levelgen.structure.BoundingBox)field(o, "box");
            if (!field(o, "kind").equals(f[1]) || b.minX() != Integer.parseInt(f[2]) || b.minZ() != Integer.parseInt(f[3])) continue;
            String want = f[1].equals("oil_field") ? "field:" : "station:", best = "";
            double near = 1e9;
            for (Object k : keys) if (((String)k).startsWith(want)) {
               String[] at = ((String)k).substring(want.length()).split(",");
               double d = Math.hypot(Integer.parseInt(at[0]) - b.minX(), Integer.parseInt(at[1]) - b.minZ());
               if (d < near) { near = d; best = (String)k; }
            }
            it.remove();
            keys.remove(best);
            int x = b.minX(), z = b.minZ();
            // somebody has to come by once more
            done.removeIf(k -> { if (!k.startsWith("0:")) return false; String[] at = k.substring(2).split(","); return Math.hypot(Integer.parseInt(at[0]) - x, Integer.parseInt(at[1]) - z) < 600; });
            System.out.println("sitetour builds again " + line + ", asked for by " + best + " at " + (int)near);
         }
      }
      ((net.minecraft.world.level.saveddata.SavedData)oil).setDirty();
   }

   /** A bank or casino whose building was lost: its ground is given free too, or it would come up somewhere else. */
   static void safe(ServerLevel ow, String key, int x, int z) throws Exception {
      Object safes = call(Class.forName("net.indcomplex.heists.HeistData"), null, "get", ow.getServer());
      var sites = (Collection<?>)field(safes, "sites");
      for (Object o : new ArrayList<>(sites)) {
         var b = (net.minecraft.world.level.levelgen.structure.BoundingBox)field(o, "box");
         if (b.minX() != x || b.minZ() != z) continue;
         sites.remove(o);
         boolean known = ((Collection<?>)field(safes, "keys")).remove(key);
         boolean held = ((Collection<?>)of(Class.forName("net.indcomplex.heists.Jobs"), "claimed")).removeIf(b::equals) | net.indcomplex.core.Hooks.reservedAreas.removeIf(b::equals);
         done.removeIf(k -> { if (!k.startsWith("0:")) return false; String[] at = k.substring(2).split(","); return Math.hypot(Integer.parseInt(at[0]) - x, Integer.parseInt(at[1]) - z) < 600; });
         System.out.println("sitetour builds again " + key + " at " + x + " " + z + ", on record " + known + ", ground held " + held);
      }
      ((net.minecraft.world.level.saveddata.SavedData)safes).setDirty();
   }

   /** The branch of a town whose lot was spoilt before the original looked (water had run into it): on the lot a run as in any game gave it. */
   static void branch(ServerLevel ow, String[] f) throws Exception {
      String key = "branch:" + f[1] + ":" + f[3] + "," + f[4];
      if (((Collection<?>)field(call(Class.forName("net.indcomplex.heists.HeistData"), null, "get", ow.getServer()), "keys")).contains(key)) return;
      Object d = call(Class.forName("net.indcomplex.heists.Sites2"), null, "branchFor", f[1], f[2].equals("port"));
      int sx = (int)call(d.getClass(), d, "sx"), sz = (int)call(d.getClass(), d, "sz"), sq = Math.max(sx, sz);
      var front = net.minecraft.core.Direction.byName(f[8]);
      boolean across = front.getAxis() == net.minecraft.core.Direction.Axis.X;
      int x = Integer.parseInt(f[5]) - (sq - (across ? sz : sx)) / 2, y = Integer.parseInt(f[6]), z = Integer.parseInt(f[7]) - (sq - (across ? sx : sz)) / 2;
      var c = Class.forName("net.indcomplex.heists.Lots$Lot").getDeclaredConstructors()[0];
      c.setAccessible(true);
      Object lot = c.newInstance(x, z, y, front, new net.minecraft.world.level.levelgen.structure.BoundingBox(x, y - 10, z, x + sq - 1, y + 60, z + sq - 1));
      call(Class.forName("net.indcomplex.heists.Jobs"), null, "queue", ow, d, lot, sq, f[1], call(d.getClass(), d, "title"), key);
      done.remove("0:" + f[3] + "," + f[4]);
      System.out.println("sitetour builds " + key + " at " + f[5] + " " + f[6] + " " + f[7]);
   }

   /** Plots that are built anew, and who came to live there since. */
   static final List<int[]> fresh = new ArrayList<>();
   static final Set<java.util.UUID> newcomers = new HashSet<>();

   /** Whoever was saved with a plot that is built anew goes: the new building brings its own people, signs and pictures. */
   static void moved(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) {
      if (fresh.isEmpty() || e.getLevel().isClientSide() || e.getEntity() instanceof Player) return;
      if (!e.loadedFromDisk()) { newcomers.add(e.getEntity().getUUID()); return; }
      int x = e.getEntity().getBlockX(), z = e.getEntity().getBlockZ();
      if (!newcomers.contains(e.getEntity().getUUID())) for (int[] b : fresh) if (x >= b[0] && x <= b[2] && z >= b[1] && z <= b[3]) { e.setCanceled(true); return; }
   }

   /** The plots and sale lots of small towns the original has not down as built. */
   static Map<String, int[]> undone(ServerLevel ow) throws Exception {
      Class<?> living = Class.forName("net.indcomplex.living.town.LivingTowns"), layout = Class.forName("net.indcomplex.living.town.LivingLayout");
      CompoundTag data = (CompoundTag)field(call(Class.forName("net.indcomplex.living.town.LivingTowns$State"), null, "of", ow.getServer()), "data");
      Map<String, int[]> plots = new TreeMap<>();
      for (Object pl : (Collection<?>)call(living, null, "places")) {
         CompoundTag tag = data.getCompound((String)call(pl.getClass(), pl, "key"));
         List<?> small = (List<?>)call(pl.getClass(), pl, "towns"), lots = (List<?>)call(pl.getClass(), pl, "lots");
         int per = (int)call(pl.getClass(), pl, "townSteps");
         for (int i = 0; i < small.size() * per + lots.size() && i < 64; i++) {
            if ((tag.getLong("done") >>> i & 1) != 0) continue;
            int[] box;
            if (i < small.size() * per) {
               if (i % per == 0 || i % per == per - 1 || !tag.contains("h" + i / per)) continue;
               Object t = small.get(i / per);
               Object it = ((List<?>)call(layout, null, "town", call(t.getClass(), t, "x"), call(t.getClass(), t, "z"), call(t.getClass(), t, "market"))).get(i % per - 1);
               box = (int[])call(it.getClass(), it, "full");
            } else {
               Object l = lots.get(i - small.size() * per);
               Object id = call(l.getClass(), l, "id");
               if (net.indcomplex.property.PropertyData.get(ow).exts.stream().anyMatch(c -> c.key.equals(id))) continue;
               box = (int[])call(l.getClass(), l, "box");
            }
            plots.put(call(pl.getClass(), pl, "id") + " " + i, box);
         }
      }
      return plots;
   }

   /** After another start: whoever is saved with a plot that waits to be built anew still has to go. tour/anew.txt has its corner. */
   static void remember(ServerLevel ow) throws Exception {
      if (!Files.exists(OUT.resolve("anew.txt"))) return;
      var was = new HashSet<>(Files.readAllLines(OUT.resolve("anew.txt")));
      for (int[] b : undone(ow).values()) if (was.contains(b[0] + " " + b[1])) fresh.add(b);
      System.out.println("sitetour " + fresh.size() + " plots still wait to be built anew");
   }

   /**
    * Plots of small towns with a building whose record was lost: the original takes them for somebody else's and refuses them for good.
    * Their ground becomes what was generated and the original is asked anew. Where it refuses that ground too, all is put back.
    */
   static void again(ServerLevel ow) throws Exception {
      Class<?> living = Class.forName("net.indcomplex.living.town.LivingTowns");
      Map<String, int[]> plots = new TreeMap<>();
      Map<Long, byte[]> old = new java.util.HashMap<>();
      for (var e : undone(ow).entrySet()) {
         int[] box = e.getValue();
         boolean known = true;
         for (int x = box[0] >> 4; x <= box[2] >> 4; x++) for (int z = box[1] >> 4; z <= box[3] >> 4; z++) known &= kept.contains(net.minecraft.world.level.ChunkPos.asLong(x, z));
         if (!known) continue;
         for (int x = box[0] >> 4; x <= box[2] >> 4; x++) for (int z = box[1] >> 4; z <= box[3] >> 4; z++) ow.getChunk(x, z);
         if ((int)call(living, null, "level", ow, box) != Integer.MIN_VALUE || !((String)of(living, "why")).startsWith("water")) continue;
         plots.put(e.getKey(), box);
         for (int x = box[0] >> 4; x <= box[2] >> 4; x++) for (int z = box[1] >> 4; z <= box[3] >> 4; z++) old.put(net.minecraft.world.level.ChunkPos.asLong(x, z), null);
      }
      try (var in = new java.io.DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(OUT.resolve("base.dat"))))) {
         while (true) {
            long at = net.minecraft.world.level.ChunkPos.asLong(in.readInt(), in.readInt());
            int n = in.readInt();
            if (old.containsKey(at)) old.put(at, new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(in.readNBytes(n))).readAllBytes()); else in.skipNBytes(n);
         }
      } catch (java.io.EOFException end) { }
      record Cell(net.minecraft.core.BlockPos at, BlockState st, CompoundTag thing) {}
      int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS, back = 0;
      for (var e : plots.entrySet()) {
         int[] b = e.getValue();
         List<Cell> was = new ArrayList<>();
         for (int x = b[0]; x <= b[2]; x++) for (int z = b[1]; z <= b[3]; z++) {
            byte[] raw = old.get(net.minecraft.world.level.ChunkPos.asLong(x >> 4, z >> 4));
            Map<Integer, Integer> from = new TreeMap<>();
            for (int o = 0; o < raw.length; o += 8193) from.put((int)raw[o], o + 1);
            for (int y = ow.getMinBuildHeight(); y < ow.getMaxBuildHeight(); y++) {
               Integer o = from.get(y - ow.getMinBuildHeight() >> 4);
               int k = o == null ? 0 : o + 2 * ((y & 15) << 8 | (z & 15) << 4 | x & 15);
               BlockState then = o == null ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : Block.stateById((raw[k] & 255) << 8 | raw[k + 1] & 255);
               var at = new net.minecraft.core.BlockPos(x, y, z);
               BlockState now = ow.getBlockState(at);
               if (now == then) continue;
               var thing = ow.getBlockEntity(at);
               was.add(new Cell(at, now, thing == null ? null : thing.saveWithFullMetadata(ow.registryAccess())));
               ow.setBlock(at, then, quiet);
            }
         }
         boolean ok = (int)call(living, null, "level", ow, b) != Integer.MIN_VALUE;
         System.out.println("sitetour plot " + e.getKey() + " at " + b[0] + " " + b[1] + ": " + was.size() + " cells, " + (ok ? "built anew" : "put back, " + of(living, "why")));
         if (ok) {
            back++;
            fresh.add(b);
            Files.writeString(OUT.resolve("anew.txt"), b[0] + " " + b[1] + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            for (var en : ow.getEntities((net.minecraft.world.entity.Entity)null, new net.minecraft.world.phys.AABB(b[0], -64, b[1], b[2] + 1, 320, b[3] + 1))) if (!(en instanceof Player)) en.discard();
         } else for (Cell c : was) {
            ow.setBlock(c.at, c.st, quiet);
            if (c.thing != null) { var thing = ow.getBlockEntity(c.at); if (thing != null) thing.loadWithComponents(c.thing, ow.registryAccess()); }
         }
      }
      System.out.println("sitetour " + back + " of " + plots.size() + " plots are built anew");
   }

   static List<String> script;
   static int step, since;
   static long sinceTime;
   static Path world(MinecraftServer s) { return s.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT); }

   /**
    * tour/open.do, line by line: "oil X Z" asks again for the oil field of the settlement there, "closed" copies what the airports will change to
    * tour/closed (their region files and all records), "air ID" opens an airport as an operator does and copies its region files to
    * tour/open/ID/before and after, also where the original's check holds it. tour/opened.tsv says which chunks are whose and what held it. True when all is done or tour/stop is there.
    */
   static boolean script(MinecraftServer s) throws Exception {
      ServerLevel ow = s.overworld();
      if (script == null) { script = new ArrayList<>(Files.readAllLines(OUT.resolve("open.do"))); script.removeIf(String::isBlank); remember(ow); since = clock; sinceTime = System.nanoTime(); }
      boolean stop = Files.exists(OUT.resolve("stop"));
      if (script.isEmpty() || stop) {
         if (base != null) base.flush();
         if (stop) Files.write(OUT.resolve("open.do"), script); else Files.delete(OUT.resolve("open.do"));
         System.out.println("sitetour open " + (stop ? "stopped, left: " + script : "done"));
         return true;
      }
      String[] f = script.get(0).trim().split(" ");
      boolean ok = switch (f[0]) { case "oil" -> oil(ow, Integer.parseInt(f[1]), Integer.parseInt(f[2])); case "closed" -> closed(s); default -> airport(s, f[1]); };
      if (ok) { System.out.println("sitetour open: " + script.remove(0) + " after " + (clock - since) + " ticks"); step = 0; since = clock; sinceTime = System.nanoTime(); }
      else if (System.nanoTime() - sinceTime > 1_800_000_000_000L) { System.out.println("sitetour open: gave up at " + script.get(0)); Files.writeString(OUT.resolve("stop"), ""); }
      return false;
   }

   static boolean oil(ServerLevel ow, int x, int z) throws Exception {
      Class<?> oil = Class.forName("net.indcomplex.oil.OilBuild");
      if (clock % 20 == 0) ChunkGate.ready(ow, x - 200, z - 200, x + 340, z + 300);
      if (step == 0) {
         if (!ChunkGate.ready(ow, x - 200, z - 200, x + 340, z + 300)) return false;
         for (var t : NationMap.get().sites) if (t.x() == x && t.z() == z) {
            Object[] as = settlement(t);
            call(oil, null, "onSettlement", ow, new net.minecraft.core.BlockPos(x, t.y(), z), call(NationMap.class, null, "known", t.nation()), as[0], as[1]);
            System.out.println("sitetour asks for the oil field of " + t.id() + " as " + as[0]);
            step = clock;
         }
         if (step == 0) throw new IllegalStateException("no settlement at " + x + " " + z);
      }
      if (!((Collection<?>)of(oil, "PENDING")).isEmpty() || !((Collection<?>)of(oil, "Q")).isEmpty() || BuildSlices.busy()) { step = clock; return false; }
      return clock - step > 400;
   }

   static Class<?> ports() throws Exception { return Class.forName("net.indcomplex.aviation.Airports"); }

   /** Its chunks, the ring round a strip and one more. */
   static Set<Long> ground(Object a) throws Exception {
      Set<Long> all = new java.util.TreeSet<>();
      int ring = (boolean)call(ports(), null, "blendOn", a) ? 5 : 1;
      int[] fp = (int[])field(a, "fp");
      for (int x = (fp[0] >> 4) - ring; x <= (fp[2] >> 4) + ring; x++) for (int z = (fp[1] >> 4) - ring; z <= (fp[3] >> 4) + ring; z++) all.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
      for (Object o : (Collection<?>)call(ports(), null, "chunks", a)) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
         all.add(net.minecraft.world.level.ChunkPos.asLong(net.minecraft.world.level.ChunkPos.getX((long)o) + x, net.minecraft.world.level.ChunkPos.getZ((long)o) + z));
      return all;
   }

   static void copy(MinecraftServer s, Set<Long> chunks, Path to, String... folders) throws Exception {
      Set<String> names = new java.util.TreeSet<>();
      for (long c : chunks) names.add("r." + (net.minecraft.world.level.ChunkPos.getX(c) >> 5) + "." + (net.minecraft.world.level.ChunkPos.getZ(c) >> 5) + ".mca");
      for (String folder : folders) {
         Files.createDirectories(to.resolve(folder));
         for (String n : names) {
            Path from = world(s).resolve(folder).resolve(n);
            if (Files.exists(from)) Files.copy(from, to.resolve(folder).resolve(n), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
         }
      }
   }

   /** Everybody's files whole, they are small: the table of people is read from them. */
   static boolean closed(MinecraftServer s) throws Exception {
      if (Files.exists(OUT.resolve("closed"))) throw new IllegalStateException("tour/closed is there already");
      s.saveEverything(true, true, true);
      Set<Long> all = new HashSet<>();
      for (Object a : (Collection<?>)call(ports(), null, "all")) if (!(boolean)call(ports(), null, "lazy", a)) all.addAll(ground(a));
      Path to = OUT.resolve("closed");
      copy(s, all, to, "region", "poi");
      for (String folder : List.of("entities", "data")) try (var files = Files.walk(world(s).resolve(folder))) {
         for (Path p : (Iterable<Path>)files::iterator) {
            Path t = to.resolve(folder).resolve(world(s).resolve(folder).relativize(p).toString());
            if (Files.isDirectory(p)) Files.createDirectories(t); else Files.copy(p, t);
         }
      }
      Files.copy(world(s).resolve("level.dat"), to.resolve("level.dat"));
      Files.writeString(to.resolve("whole"), "");
      return true;
   }

   static Set<Long> land;
   static boolean airport(MinecraftServer s, String id) throws Exception {
      ServerLevel ow = s.overworld();
      Object a = call(ports(), null, "byId", id), air = call(Class.forName("net.indcomplex.aviation.AirData"), null, "get", s);
      if (a == null) throw new IllegalStateException("no airport " + id);
      var flags = (Collection<?>)field(air, "done");
      if (step == 0) { land = ground(a); step = 1; }
      boolean there = true;
      if (step == 1 || clock % 20 == 0) for (long c : land) {
         int x = net.minecraft.world.level.ChunkPos.getX(c) * 16, z = net.minecraft.world.level.ChunkPos.getZ(c) * 16;
         there &= ChunkGate.ready(ow, x, z, x, z);
      }
      if (step == 1) { if (there && (boolean)of(ports(), "registered")) step = clock; return false; }
      Path to = OUT.resolve("open").resolve(id);
      if (step > 1) {
         if (clock - step < 200) return false;
         s.saveEverything(true, true, true);
         copy(s, land, to.resolve("before"), "region");
         Object no = call(ports(), null, "open", s, a);
         System.out.println("sitetour opens " + id + (no == null ? "" : ": refused, " + no));
         if (no != null) { note(id, "refused: " + no); return true; }
         step = -clock;
         return false;
      }
      Object why = ((Map<?, ?>)field(air, "held")).get(id);
      if (why != null) {
         // what holds it here may be a boulder of this one world: that is noted, and its blocks are wanted all the same
         note(id, "held: " + why);
         ((Map<?, ?>)field(air, "held")).remove(id);
         @SuppressWarnings("unchecked") var put = (Collection<Object>)flags;
         put.add("pass:" + id);
         call(ports(), null, "force", a);
      }
      if (!flags.contains("pass:" + id)) { step = -clock; return false; }
      if (airDone == null) airDone = field(air, "built");
      long end = System.nanoTime() + 100_000_000L;
      for (boolean on = true; on && System.nanoTime() < end; ) { int was = airMark(); call(ports(), null, "step", ow, s.getTickCount()); on = airMark() != was; }
      boolean ring = (boolean)call(ports(), null, "blendOn", a);
      for (int i = 0; i < 20 && ring && ((Collection<?>)of(ports(), "FORCED")).contains(a); i++) call(ports(), null, "blendTick", ow, s.getTickCount());
      int[] n = (int[])call(ports(), null, "progress", s, a);
      if (n[0] < n[1] || ((Map<?, ?>)of(ports(), "WANTS")).containsKey("all:" + id) || ring && ((Collection<?>)of(ports(), "FORCED")).contains(a) || BuildSlices.busy()) { step = -clock; return false; }
      // signs, lamps and water settle
      if (clock + step < 400) return false;
      s.saveEverything(true, true, true);
      copy(s, land, to.resolve("after"), "region");
      note(id, "built");
      return true;
   }

   static void note(String id, String what) throws Exception {
      StringBuilder out = new StringBuilder(id + "\t" + what + "\t");
      for (long c : land) out.append(net.minecraft.world.level.ChunkPos.getX(c)).append(',').append(net.minecraft.world.level.ChunkPos.getZ(c)).append(' ');
      Files.writeString(OUT.resolve("opened.tsv"), out.append('\n'), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
      System.out.println("sitetour " + id + " " + what);
   }

   static boolean parked;
   /** The planes and clerks of every airport, also of those that stay closed until an operator opens them. */
   static void airports() throws Exception {
      Class<?> ports = Class.forName("net.indcomplex.aviation.Airports");
      StringBuilder out = new StringBuilder("airport\topens\tkind\ttype\trole\tx\ty\tz\tyaw\n");
      for (Object a : (Collection<?>)call(ports, null, "all")) for (Object o : (Collection<?>)field(call(ports, null, "lay", a), "sp")) {
         String kind = (String)field(o, "k");
         if (!kind.equals("plane") && !kind.equals("npc")) continue;
         String[] with = (String[])field(o, "a");
         var at = (net.minecraft.core.BlockPos)field(o, "p");
         out.append(field(a, "id")).append('\t').append((boolean)call(ports, null, "lazy", a) ? "itself" : "operator").append('\t').append(kind).append('\t').append(with[0]).append('\t')
            .append(kind.equals("plane") ? "display" : with[1]).append('\t').append(at.getX() + 0.5).append('\t').append(at.getY() + (kind.equals("plane") ? 0.05 : 0)).append('\t').append(at.getZ() + 0.5).append('\t')
            .append((int)((net.minecraft.core.Direction)field(o, "f")).toYRot()).append('\n');
      }
      Files.writeString(OUT.resolve("airports.tsv"), out);
   }

   /** What stands where in the gangs' buildings: gang, tier, template, width, depth, then kind,x:y:z,facing with y 0 the ground and the front south. */
   static void hideouts() throws Exception {
      var kinds = (Map<?, ?>)of(Class.forName("net.indcomplex.underworld.Sites"), "TPL");
      StringBuilder out = new StringBuilder("gang\ttier\ttemplate\tw\td\tmarks\n");
      for (var e : new TreeMap<>(kinds).entrySet()) for (int t = 1; t <= 3; t++) {
         String[] name = (String[])e.getValue();
         int[] size = net.indcomplex.world.Arch.landmarkSize(name[0], name[t]);
         var placed = net.indcomplex.world.Arch.landmark((x, y, z, st) -> { }, name[0], name[t], 0, 0, 0, net.minecraft.core.Direction.SOUTH);
         out.append(e.getKey()).append('\t').append(t).append('\t').append(name[t]).append('\t').append(size[0]).append('\t').append(size[1]).append('\t');
         for (var m : placed.marks()) out.append(m.kind()).append(',').append(spot(m.pos())).append(',').append(m.facing()).append(' ');
         out.append('\n');
      }
      Files.writeString(OUT.resolve("hideouts.tsv"), out);
   }

   /** The land of an outpost there, as Mil.queue turns it. */
   static net.minecraft.world.level.levelgen.structure.BoundingBox land(int x, int z, int tier) {
      int w = tier == 1 ? 32 : tier == 2 ? 30 : tier == 3 ? 48 : 72, d = tier == 1 ? 22 : w;
      if (Math.floorMod(x * 7 + z * 13, 4) % 2 == 1) { int t = w; w = d; d = t; }
      return new net.minecraft.world.level.levelgen.structure.BoundingBox(x - w / 2, 0, z - d / 2, x - w / 2 + w - 1, 0, z - d / 2 + d - 1);
   }

   static String spot(Object p) { return p instanceof net.minecraft.core.BlockPos b ? b.getX() + ":" + b.getY() + ":" + b.getZ() : "-"; }

   static Object field(Object o, String name) throws Exception { Field f = o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o); }

   static Object call(Class<?> c, Object on, String name, Object... with) throws Exception {
      for (var m : c.getDeclaredMethods()) if (m.getName().equals(name) && m.getParameterCount() == with.length) { m.setAccessible(true); return m.invoke(on, with); }
      throw new NoSuchMethodException(name);
   }

   /** Whether the original is at work on anything it only builds near a player. */
   static boolean at(ServerLevel ow) throws Exception {
      Class<?> firms = Class.forName("net.indcomplex.npcco.NpcBuildings"), sites = Class.forName("net.indcomplex.npclaunch.NpcSites");
      var wild = Class.forName("net.indcomplex.living.town.Wild").getDeclaredMethod("busy", ServerLevel.class);
      wild.setAccessible(true);
      return BuildSlices.busy() || of(firms, "cur") != null || of(firms, "search") != null || of(sites, "drawing") != null || of(sites, "weeds") != null || (boolean)wild.invoke(null, ow);
   }

   /** A site or road the map still wants to build near this guest. */
   static boolean waiting(ServerLevel ow, Guest g) throws Exception {
      var built = MapState.get(ow).built;
      Field f = MapSites.class.getDeclaredField("skipped");
      f.setAccessible(true);
      Set<?> skipped = (Set<?>)f.get(null);
      var can = MapSites.class.getDeclaredMethod("buildable", NationMap.Site.class);
      can.setAccessible(true);
      var held = MapSites.class.getDeclaredMethod("held", String.class);
      held.setAccessible(true);
      NationMap m = NationMap.get();
      for (var t : m.sites) if (Math.hypot(t.x() - g.stop[0], t.z() - g.stop[1]) < 300 && !built.contains(t.id()) && !skipped.contains(t.id()) && (boolean)can.invoke(null, t)) return true;
      if (bare(ow.getServer(), g.stop[0], g.stop[1])) return true;
      if (g.stop[2] == 0) return false;
      for (var r : m.roads) {
         if (built.contains(r.id())) continue;
         boolean near = false;
         for (int[] p : r.pts()) near |= Math.hypot(p[0] - g.stop[0], p[1] - g.stop[1]) < 300;
         if (near && (r.a().equals("spawn") || built.contains(r.a())) && (r.b().equals("spawn") || built.contains(r.b())) && !(boolean)held.invoke(null, r.id())) return true;
      }
      return false;
   }
}
