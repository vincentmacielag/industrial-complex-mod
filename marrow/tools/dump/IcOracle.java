package icdump;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import net.indcomplex.aero.AeroBoost;
import net.indcomplex.aero.AeroGate;
import net.indcomplex.chips.Chips;
import net.indcomplex.cnc.Cnc;
import net.indcomplex.cnc.DesktopCncBlockEntity;
import net.indcomplex.datacenter.Hosting;
import net.indcomplex.energy.PlantLink;
import net.indcomplex.energy.PlantType;
import net.indcomplex.energy.parts.PlantMarket;
import net.indcomplex.gcode.*;
import net.indcomplex.machine.*;
import net.indcomplex.machine.brand.*;
import net.indcomplex.material.Metal;
import net.indcomplex.licensing.Gate;
import net.indcomplex.metals.Metals;
import net.indcomplex.metals.SmeltRecipe;
import net.indcomplex.metals.SmelterBlockEntity;
import net.indcomplex.metals.Smelters;
import net.indcomplex.oil.OilField;
import net.indcomplex.pharmalab.PharmaLab;
import net.indcomplex.power.Gen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Expected values computed by the original mod on the VPS; writes TSV rows in ./oracle. */
@Mod("icoracle")
public class IcOracle {
   interface Row<T> { Object[] of(T t) throws Exception; }
   static final Path OUT = Path.of("oracle");

   public IcOracle() {
      NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
         try {
            run(e.getServer().overworld());
            System.out.println("ICORACLE ok");
            // Every file is closed. Saving the chunks the probes touched would hold a server slot for ten minutes.
            System.out.flush();
            Thread.sleep(1000L);
            Runtime.getRuntime().halt(0);
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("ICORACLE failed " + t);
         }
      });
   }

   static <T> void table(String name, String head, Iterable<T> all, java.util.function.Function<T, String> id, Row<T> row) throws Exception {
      int n = 0, bad = 0;
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve(name + ".tsv")))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (T t : all) {
            String key = id.apply(t);
            if (key == null) continue;
            Object[] cells;
            try { cells = row.of(t); }
            catch (Throwable x) { System.out.println("ICORACLE bad row " + name + " " + key + " " + x); bad++; continue; }
            w.print(cell(key) + "\t" + Arrays.stream(cells).map(IcOracle::cell).collect(Collectors.joining("\t")) + "\n");
            n++;
         }
      }
      System.out.println("ICORACLE " + name + " rows " + n + " bad " + bad);
   }

   static String cell(Object o) {
      if (o == null) return "";
      if (o instanceof Double d) return Long.toString(Double.doubleToRawLongBits(d));
      if (o instanceof Float f) return Long.toString(Float.floatToRawIntBits(f) & 0xffffffffL);
      return o.toString().replaceAll("[\\t\\r\\n]+", " ").replace("indcomplex:", "").replace("minecraft:", "minecraft:");
   }

   static String item(Item i) { return BuiltInRegistries.ITEM.getKey(i).toString().replace("minecraft:", "minecraft:"); }
   static String itemId(net.minecraft.resources.ResourceLocation r) { return r == null ? "" : r.toString(); }
   static String b64(byte[] b) { return Base64.getEncoder().encodeToString(b); }
   static String join(List<String> xs) { return String.join("|", xs); }
   static double d(Object o) { return ((Number)o).doubleValue(); }
   static long l(Object o) { return ((Number)o).longValue(); }

   static final class Probe {
      final ServerLevel level;
      final long now;
      final Map<MachineType, BlockPos> plain = new EnumMap<>(MachineType.class);
      final Map<MachineType, BlockPos> crew = new EnumMap<>(MachineType.class);
      final Map<Long, long[]> robots;
      final Map<Long, long[]> cache;
      final Field powerAt;
      final Method tick;
      final Map<MachineType, PartSize> maxSize;
      final java.util.Set<MachineType> sizeAware;

      @SuppressWarnings("unchecked")
      Probe(ServerLevel level) throws Exception {
         this.level = level;
         this.now = level.getGameTime();
         Field rf = AeroBoost.class.getDeclaredField("ROBOTS");
         rf.setAccessible(true);
         robots = (Map<Long, long[]>) rf.get(null);
         Field cf = AeroBoost.class.getDeclaredField("CACHE");
         cf.setAccessible(true);
         cache = (Map<Long, long[]>) cf.get(null);
         powerAt = ProductionMachineBlockEntity.class.getDeclaredField("powerAt");
         powerAt.setAccessible(true);
         tick = ProductionMachineBlockEntity.class.getDeclaredMethod("tickServer");
         tick.setAccessible(true);
         Field mf = Sizing.class.getDeclaredField("MAX");
         mf.setAccessible(true);
         maxSize = (Map<MachineType, PartSize>)mf.get(null);
         Field sf = Sizing.class.getDeclaredField("SIZE_AWARE");
         sf.setAccessible(true);
         sizeAware = (java.util.Set<MachineType>)sf.get(null);
         AeroGate.bypass = true;
         Chips.powerForCheck(true);
         for (MachineType t : MachineType.values()) {
            BlockPos pp = probePos(t.ordinal(), 0);
            BlockPos cp = probePos(t.ordinal(), 1);
            plain.put(t, pp);
            crew.put(t, cp);
            cleanRoom(level, pp, t); cleanRoom(level, cp, t);
            cache.put(pp.asLong(), new long[]{now, Float.floatToIntBits(1.0F)});
            robots.put(cp.asLong(), new long[]{now, now});
         }
      }

      BlockPos probePos(int ord, int which) {
         int z = 4000 + which * 1000;
         for (int x = 1200 + ord * 8; ; x++) {
            BlockPos p = new BlockPos(x, 100, z);
            int h = p.hashCode();
            if (Math.floorMod(now + h, 40) != 0 && now % 20 != (h & 15)
               && Gate.nationAt(level, p) == null) return p;
         }
      }

      ProductionMachineBlockEntity make(MachineType t, Job j, Brand b, float spindle, boolean powered, boolean withCrew) throws Exception {
         BlockPos pos = withCrew ? crew.get(t) : plain.get(t);
         var holder = Machines.PRODUCTION.get(t);
         ProductionMachineBlock block = holder != null ? holder.get() : new ProductionMachineBlock(t, Machines.machineProps());
         ProductionMachineBlockEntity be = new ProductionMachineBlockEntity(pos, block.defaultBlockState()) {
            @Override public boolean isLab() { return false; }
         };
         be.setLevel(level);
         be.setBrand(b.id);
         if (spindle > 1.0F) {
            MachineItems.Upgrade u = spindle >= 3.0F ? MachineItems.Upgrade.SPINDLE_3 : (spindle >= 2.0F ? MachineItems.Upgrade.SPINDLE_2 : MachineItems.Upgrade.SPINDLE_1);
            be.inv.setStackInSlot(7, new ItemStack(Machines.UPGRADES.get(u).get()));
         }
         be.powered = powered;
         powerAt.setLong(be, now);
         return be;
      }

      float crew(MachineType t, Job j, Brand b) throws Exception {
         return AeroBoost.crew(make(t, j, b, 1.0F, false, true));
      }

      int total(MachineType t, Job j, Brand b, float spindle, boolean powered, boolean withCrew) throws Exception {
         ProductionMachineBlockEntity be = make(t, j, b, spindle, powered, withCrew);
         be.inv.setStackInSlot(6, new ItemStack(Machines.CBN_INSERT.get()));
         int k = 0;
         for (Job.Input in : j.inputs()) {
            ItemStack[] alts = in.ingredient().getItems();
            if (alts.length == 0) throw new IllegalStateException("no input item " + j.id());
            int left = in.count();
            int maxs = Math.max(1, alts[0].getMaxStackSize());
            while (left > 0) {
               if (k >= ProductionMachineBlockEntity.STOCK.length) throw new IllegalStateException("too many inputs " + t.id + " " + j.id());
               int n = Math.min(left, maxs);
               be.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[k++], alts[0].copyWithCount(n));
               left -= n;
            }
         }
         if (!be.remoteRun(j.id(), 0)) throw new IllegalStateException("remoteRun refused " + t.id + " " + j.id());
         boolean tooBig = !Sizing.fits(t, j);
         PartSize oldMax = null;
         boolean wasAware = false;
         if (tooBig) {
            oldMax = maxSize.get(t);
            maxSize.put(t, PartSize.XL);
            wasAware = sizeAware.contains(t);
            if (wasAware) sizeAware.remove(t);
         }
         try {
            tick.invoke(be);
         } finally {
            if (tooBig) {
               maxSize.put(t, oldMax);
               if (wasAware) sizeAware.add(t);
            }
         }
         if (be.totalTicks() == 1) throw new IllegalStateException("did not start " + t.id + " " + j.id() + " status=" + be.status() + " job=" + be.jobId());
         return be.totalTicks();
      }
   }

   /** The original's own rule needs a roof above the machine and a GMP Air Unit near it: build both in the world. */
   static void cleanRoom(ServerLevel level, BlockPos at, MachineType t) {
      level.setBlock(at.above(t.h), Blocks.STONE.defaultBlockState(), 2);
      level.setBlock(at.above(t.h - 1).north(2), PharmaLab.AIR_UNIT.get().defaultBlockState(), 2);
   }

   /** Rooms around a reactor: roof or none, air unit at an offset or none; the reason, and the state a ready machine shows after its tick. */
   static List<Object[]> cleanRows(ServerLevel level) throws Exception {
      Class<?> zone = Class.forName("net.indcomplex.pharmalab.CleanZone");
      Method problem = zone.getDeclaredMethod("problem", net.minecraft.world.level.Level.class, BlockPos.class, int.class); problem.setAccessible(true);
      Method needed = zone.getDeclaredMethod("needed", MachineType.class); needed.setAccessible(true);
      Method tick = ProductionMachineBlockEntity.class.getDeclaredMethod("tickServer"); tick.setAccessible(true);
      int[][] units = {null, {1, 0, 0}, {12, 0, 0}, {13, 0, 0}, {-12, 0, 0}, {-13, 0, 0}, {0, 12, 0}, {0, 13, 0}, {0, -12, 0}, {0, -13, 0}, {0, 0, 12}, {0, 0, 13}, {12, 12, 12}, {12, 12, 13}, {-12, -12, -12}, {-13, 0, 5}};
      MachineType[] types = {MachineType.PHARMA_REACTOR, MachineType.PHARMA_FILL_LINE, MachineType.PHARMA_QC_LAB, MachineType.PHARMA_STABILITY_CHAMBER, MachineType.EUV_SCANNER, MachineType.PROCESS_CLUSTER};
      List<Object[]> rows = new ArrayList<>();
      int n = 0;
      for (MachineType t : types) for (int roof = -1; roof <= 1; roof++) for (int[] u : units) {
         BlockPos at = probePos(level.getGameTime(), 20000 + n++ * 64, 9000);
         if (roof >= 0) level.setBlock(at.above(t.h - 1 + roof), Blocks.STONE.defaultBlockState(), 2);
         if (u != null) level.setBlock(at.offset(u[0], u[1], u[2]), PharmaLab.AIR_UNIT.get().defaultBlockState(), 2);
         Job job = Jobs.forMachine(t).get(0);
         ProductionMachineBlockEntity be = new ProductionMachineBlockEntity(at, Machines.PRODUCTION.get(t).get().defaultBlockState());
         be.setLevel(level);
         int k = 0;
         for (Job.Input in : job.inputs()) for (int left = in.count(); left > 0; ) {
            ItemStack one = in.ingredient().getItems()[0];
            int take = Math.min(left, one.getMaxStackSize());
            be.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[k++], one.copyWithCount(take));
            left -= take;
         }
         be.remoteRun(job.id(), 0);
         tick.invoke(be);
         rows.add(new Object[]{t.id, roof < 0 ? "none" : t.h - 1 + roof, u == null ? "" : u[0], u == null ? "" : u[1], u == null ? "" : u[2], needed.invoke(null, t),
            problem.invoke(null, level, at, t.h), be.status().ordinal(), be.status().text()});
      }
      return rows;
   }

   static BlockPos probePos(long now, int base, int z) {
      for (int x = base; ; x++) {
         BlockPos p = new BlockPos(x, 100, z);
         int h = p.hashCode();
         if (Math.floorMod(now + h, 40) != 0 && now % 20 != (h & 15)) return p;
      }
   }

   static Field levelDataField(Object level) throws Exception {
      Object ld = ((ServerLevel)level).getLevelData();
      for (Class<?> c = level.getClass(); c != null; c = c.getSuperclass()) {
         for (Field f : c.getDeclaredFields()) {
            f.setAccessible(true);
            try {
               if (f.get(level) == ld) return f;
            } catch (Throwable ignored) {
            }
         }
      }
      throw new IllegalStateException("no level data field");
   }

   static void setWorldSeed(ServerLevel level, long seed) throws Exception {
      if (UNSAFE == null) initUnsafe(SmelterBlockEntity.class.getDeclaredField("check"));
      Object wo = level.getServer().getWorldData().worldGenOptions();
      Field sf = wo.getClass().getDeclaredField("seed");
      long off = (Long)Class.forName("sun.misc.Unsafe").getMethod("objectFieldOffset", Field.class).invoke(UNSAFE, sf);
      Method put = Class.forName("sun.misc.Unsafe").getMethod("putLong", Object.class, long.class, long.class);
      put.invoke(UNSAFE, wo, off, seed);
   }

   static Object UNSAFE;
   static Method UNSAFE_PUT_INT;
   static long BATCH_OFFSET;

   static void initUnsafe(Field batchF) throws Exception {
      Class<?> uc = Class.forName("sun.misc.Unsafe");
      Field uf = uc.getDeclaredField("theUnsafe");
      uf.setAccessible(true);
      UNSAFE = uf.get(null);
      BATCH_OFFSET = (Long)uc.getMethod("objectFieldOffset", Field.class).invoke(UNSAFE, batchF);
      UNSAFE_PUT_INT = uc.getMethod("putInt", Object.class, long.class, int.class);
   }

   static void setBatch(Smelters.Kind kind, int v) throws Exception {
      UNSAFE_PUT_INT.invoke(UNSAFE, kind, BATCH_OFFSET, v);
   }

   /** A player who has done all research, written into the original's own progress file. */
   static java.util.UUID researched(ServerLevel level) throws Exception {
      java.util.UUID who = new java.util.UUID(7L, 38L);
      Class<?> data = Class.forName("net.indcomplex.progress.ProgressData");
      Method get = data.getDeclaredMethod("get", net.minecraft.server.MinecraftServer.class), player = data.getDeclaredMethod("player", java.util.UUID.class);
      get.setAccessible(true);
      player.setAccessible(true);
      net.minecraft.nbt.CompoundTag done = new net.minecraft.nbt.CompoundTag();
      Field all = Class.forName("net.indcomplex.progress.Research").getDeclaredField("ALL");
      all.setAccessible(true);
      for (Object node : (List<?>) all.get(null)) {
         Method id = node.getClass().getDeclaredMethod("id");
         id.setAccessible(true);
         done.putLong((String) id.invoke(node), 1L);
      }
      ((net.minecraft.nbt.CompoundTag) player.invoke(get.invoke(null, level.getServer()), who)).put("research", done);
      return who;
   }

   static int smeltCycle(ServerLevel level, SmeltRecipe r, Smelters.Kind kind, int probeBatch, BlockPos pos,
      Field batchF, Field checkF, Method tick, java.util.UUID researcher) throws Exception {
      int realBatch = kind.batch;
      setBatch(kind, probeBatch);
      try {
         BlockState state = (kind == Smelters.Kind.CRUCIBLE ? Metals.CRUCIBLE : kind == Smelters.Kind.ARC ? Metals.ARC : Metals.VACUUM).get().defaultBlockState();
         SmelterBlockEntity be = new SmelterBlockEntity(pos, state);
         be.setLevel(level);
         Field who = SmelterBlockEntity.class.getDeclaredField("researcher");
         who.setAccessible(true);
         who.set(be, researcher);
         int slot = 0;
         for (SmeltRecipe.In in : r.inputs()) {
            be.items.setStackInSlot(slot++, new ItemStack(in.items().get(0), in.count));
         }
         be.items.setStackInSlot(3, new ItemStack(Items.COAL, 64));
         checkF.setInt(be, 9);
         tick.invoke(null, level, pos, be.getBlockState(), be);
         if (researcher == null) return be.cycle;
         if (be.cycle <= 0) throw new IllegalStateException("smelt did not start " + r.id() + " units=" + be.units);
         return be.cycle;
      } finally {
         setBatch(kind, realBatch);
      }
   }

   static final class CncProbe {
      final ServerLevel level;
      final Field simF;
      final BlockPos pos = new BlockPos(8, 70, 8);

      CncProbe(ServerLevel level) throws Exception {
         this.level = level;
         simF = DesktopCncBlockEntity.class.getDeclaredField("sim");
         simF.setAccessible(true);
      }

      DesktopCncBlockEntity make(MachineKind kind) {
         BlockState state = (kind == MachineKind.LATHE ? Cnc.LATHE : Cnc.MILL).get().defaultBlockState();
         DesktopCncBlockEntity be = new DesktopCncBlockEntity(pos, state);
         be.setLevel(level);
         be.inv.setStackInSlot(0, Cnc.stockItem("steel", 1));
         return be;
      }
   }

   static String extract(List<String> lines, Map<String, String> params) {
      return ProgramWizard.generate(lines.get(0), params);
   }

   @SuppressWarnings("unchecked")
   static void run(ServerLevel level) throws Exception {
      Files.createDirectories(OUT);

      // Jobs and machines raw view.
      table("oracle_jobs", "job output out_count kind min_tier ticks metal graded insert_level size",
         Jobs.all(), j -> j.id(), j -> new Object[]{itemId(BuiltInRegistries.ITEM.getKey(j.output().get())), j.outCount(), j.kind().name(), j.minTier(), j.ticks(), j.metal() == null ? "" : j.metal().name().toLowerCase(Locale.ROOT), j.graded(), j.insertLevel(), Sizing.of(j).ordinal()});
      table("oracle_machines", "machine display w d h kind tier speed price batch max_size",
         Arrays.asList(MachineType.values()), t -> t.id, t -> new Object[]{t.display, t.w, t.d, t.h, t.kind.name(), t.tier, t.speed, t.price, t.batch, Sizing.max(t).ordinal()});

      // Every machine-job pair the original says can run.
      Map<MachineType, List<Job>> pairs = new LinkedHashMap<>();
      List<MachineType> ml = new ArrayList<>();
      for (MachineType t : MachineType.values()) {
         List<Job> js = new ArrayList<>();
         for (Job j : Jobs.all()) if (t.canRun(j)) js.add(j);
         if (!js.isEmpty()) { pairs.put(t, js); ml.add(t); }
      }
      Brand[] brands = Brand.values();
      StringBuilder h = new StringBuilder("machine job out_count job_ticks kind tier size max_size insert_level graded metal total_plain");
      for (Brand b : brands) h.append(" sp_").append(b.name().toLowerCase(Locale.ROOT));
      h.append(" up_spindle1 up_spindle2 up_spindle3 up_powered crew_factor total_crew total_crew_powered insert_wear_plain");
      for (Brand b : brands) h.append(" wear_").append(b.name().toLowerCase(Locale.ROOT));
      h.append(" grade_base precision_shift tier1_up tier3_down tier4_down");
      for (Brand b : brands) h.append(" worse_").append(b.name().toLowerCase(Locale.ROOT)).append(" better_").append(b.name().toLowerCase(Locale.ROOT));
      Probe probe = new Probe(level);
      List<Object[]> pairRows = new ArrayList<>();
      for (Map.Entry<MachineType, List<Job>> en : pairs.entrySet()) {
         MachineType t = en.getKey();
         for (Job j : en.getValue()) {
            List<Object> r = new ArrayList<>();
            r.add(t.id); r.add(j.id()); r.add(j.outCount()); r.add(j.ticks()); r.add(j.kind().name()); r.add(j.minTier());
            r.add(Sizing.of(j).ordinal()); r.add(Sizing.max(t).ordinal()); r.add(j.insertLevel()); r.add(j.graded());
            r.add(j.metal() == null ? "" : j.metal().name().toLowerCase(Locale.ROOT));
            r.add(probe.total(t, j, Brand.PLAIN, 1.0F, false, false));
            for (Brand b : brands) r.add(probe.total(t, j, b, 1.0F, false, false));
            r.add(probe.total(t, j, Brand.PLAIN, 1.5F, false, false));
            r.add(probe.total(t, j, Brand.PLAIN, 2.0F, false, false));
            r.add(probe.total(t, j, Brand.PLAIN, 3.0F, false, false));
            r.add(probe.total(t, j, Brand.PLAIN, 1.0F, true, false));
            r.add((double)probe.crew(t, j, Brand.PLAIN));
            r.add(probe.total(t, j, Brand.PLAIN, 1.0F, false, true));
            r.add(probe.total(t, j, Brand.PLAIN, 1.0F, true, true));
            r.add((double)Brand.PLAIN.wearFor(j.metal()));
            for (Brand b : brands) r.add((double)b.wearFor(j.metal()));
            int base = t.tier >= 2 ? 1 : 2;
            r.add(base); r.add(-1);
            r.add(t.tier == 1 ? 0.15 : 0.0); r.add(t.tier == 3 ? 0.25 : 0.0); r.add(t.tier >= 4 ? 0.5 : 0.0);
            for (Brand b : brands) { r.add((double)b.worse); r.add((double)b.better); }
            pairRows.add(r.toArray());
         }
      }
      table("oracle_machine_jobs", h.toString(), pairRows, r -> r[0].toString(), r -> Arrays.copyOfRange(r, 1, r.length));

      table("oracle_clean", "machine roof unit_x unit_y unit_z needed problem status text", cleanRows(level), r -> r[0].toString(), r -> Arrays.copyOfRange(r, 1, r.length));

      // Smelting rules: original data and cycle computed by the original block entity.
      Field batchF = Smelters.Kind.class.getField("batch");
      initUnsafe(batchF);
      Field checkF = SmelterBlockEntity.class.getDeclaredField("check");
      checkF.setAccessible(true);
      Method smeltTick = SmelterBlockEntity.class.getMethod("serverTick", net.minecraft.world.level.Level.class, BlockPos.class, BlockState.class, SmelterBlockEntity.class);
      BlockPos smPos = probePos(level.getGameTime(), 6000, 6000);
      List<Object[]> sm = new ArrayList<>();
      java.util.UUID researcher = researched(level);
      for (SmeltRecipe r : Smelters.ALL) {
         Smelters.Kind k = r.furnace();
         int batch = k.batch;
         int full = smeltCycle(level, r, k, 1, smPos, batchF, checkF, smeltTick, researcher);
         int one = smeltCycle(level, r, k, batch, smPos, batchF, checkF, smeltTick, researcher);
         int half = smeltCycle(level, r, k, 2, smPos, batchF, checkF, smeltTick, researcher);
         sm.add(new Object[]{r.id(), k.name(), batch, k.tier, k.heatPerUnit, k.price, r.outCount(), r.ticks(), Arrays.stream(r.inputs().toArray(new SmeltRecipe.In[0])).map(x -> x.count + "*" + x.items().stream().map(i -> item(i)).collect(Collectors.joining("/"))).collect(Collectors.joining("|")), item(r.output().get()), full, one, half, (long)batch * k.heatPerUnit, 0L, smeltCycle(level, r, k, 1, smPos, batchF, checkF, smeltTick, null) == 0});
      }
      table("oracle_smelt", "recipe furnace batch tier heat_per_unit price out_count ticks inputs output ticks_full ticks_one ticks_half heat_full grid_heat needs_research", sm, r -> r[0].toString(), r -> Arrays.copyOfRange(r, 1, r.length));

      // Power generators: original Gen enum and burn ticks.
      Item[] fuels = new Item[]{Items.COAL, Items.CHARCOAL, Items.COAL_BLOCK, Items.OAK_PLANKS, Items.BLAZE_ROD, Items.LAVA_BUCKET,
         BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("indcomplex:fuel_barrel")),
         BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("indcomplex:jet_fuel_barrel")),
         BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("indcomplex:reactor_fuel_assembly")),
         BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("indcomplex:fusion_fuel_cell"))};
      table("oracle_generators", "gen machine range cap free litre_ticks burn_coal burn_charcoal burn_coal_block burn_planks burn_blaze burn_lava burn_fuel_barrel burn_jet burn_fission burn_fusion",
         Arrays.asList(Gen.values()), g -> g.name(), g -> {
            List<Object> r = new ArrayList<>(Arrays.asList(g.type.id, g.range, g.cap, g.free, g.litreTicks()));
            for (Item it : fuels) r.add(g.burnTicks(new ItemStack(it)));
            return r.toArray();
         });

      // Hosting pure results.
      List<int[]> cases = new ArrayList<>();
      int[][] raw = {{1,1,0,1,0,1,24,8},{1,0,0,0,0,1,24,8},{0,0,2,1,0,1,24,8},{2,2,1,3,0,1,24,8},{4,4,0,2,10,1,24,8},{4,4,0,2,0,0,24,8},{2,0,1,1,0,1,1,0},{10,5,2,5,0,1,6,1},{3,3,3,4,60,1,24,8},{0,0,0,0,0,0,0,0}};
      List<Object[]> hostRows = new ArrayList<>();
      for (int[] c : raw) {
         Hosting.Site s = Hosting.work(c[0], c[1], c[2], c[3], c[4], c[5] == 1, c[6], c[7]);
         hostRows.add(new Object[]{c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], s.load, s.cooled, s.cooledAi, s.power, s.generator, s.hot, s.gross, s.bill, s.net()});
      }
      table("oracle_hosting", "compute storage ai coolers rating town allowed allowed_ai load cooled cooled_ai power generator hot gross bill net",
         hostRows, r -> r[0].toString(), r -> Arrays.copyOfRange(r, 1, r.length));

      // Plant formulas.
      List<Object[]> plantRows = new ArrayList<>();
      for (PlantType pt : PlantType.values()) {
         PlantLink.Plant p = new PlantLink.Plant(pt.id + "@tarnfell", "tarnfell", pt, BlockPos.ZERO, BlockPos.ZERO);
         Set<String> fams = PlantMarket.families(pt.id);
         plantRows.add(new Object[]{pt.id, pt.title, pt.priceFactor, pt.size, pt.certifiedOnly, PlantMarket.typeFactor(p), PlantMarket.scaleOf(p), String.join("|", fams), PlantMarket.buys(p, "transformer"), PlantMarket.fit(0, 2), PlantMarket.fit(1, 2), PlantMarket.fit(2, 0)});
      }
      table("oracle_plants", "type title price_factor size cert_only type_factor scale families buys_transformer fit_s2 fit_m2 fit_l0", plantRows, r -> r[0].toString(), r -> Arrays.copyOfRange(r, 1, r.length));

      // G-code programs: every wizard template with settings plus faulty/hand written programs.
      List<String[]> progs = new ArrayList<>();
      progs.add(new String[]{"pawn","LATHE",ProgramWizard.chessPawn()});
      progs.add(new String[]{"rook","LATHE",ProgramWizard.chessRook()});
      progs.add(new String[]{"knob24","LATHE",ProgramWizard.knob(24)});
      progs.add(new String[]{"knob40","LATHE",ProgramWizard.knob(40)});
      progs.add(new String[]{"shaft6","LATHE",ProgramWizard.steppedShaft(8,12,12,14,16,14,20,10)});
      progs.add(new String[]{"shaft8","LATHE",ProgramWizard.steppedShaft(10,5,16,8,12,12,20,6,8,4)});
      progs.add(new String[]{"ring22","LATHE",ProgramWizard.ring(22,14,8)});
      progs.add(new String[]{"ring40","LATHE",ProgramWizard.ring(40,20,12)});
      progs.add(new String[]{"bullet","LATHE",ProgramWizard.bullet()});
      progs.add(new String[]{"rocket","LATHE",ProgramWizard.rocketModel()});
      progs.add(new String[]{"text_hello","MILL",ProgramWizard.engraveText("HELLO")});
      progs.add(new String[]{"text_v2","MILL",ProgramWizard.engraveText("VINNY 2026")});
      progs.add(new String[]{"plate","MILL",ProgramWizard.nameplate("VINNY")});
      progs.add(new String[]{"plate2","MILL",ProgramWizard.nameplate("OLIVER")});
      progs.add(new String[]{"rect1","MILL",ProgramWizard.rectPocket(30,20,4)});
      progs.add(new String[]{"rect2","MILL",ProgramWizard.rectPocket(80,50,8)});
      progs.add(new String[]{"star1","MILL",ProgramWizard.starPocket(5,18,8,3)});
      progs.add(new String[]{"star2","MILL",ProgramWizard.starPocket(8,30,12,5)});
      progs.add(new String[]{"gear1","MILL",ProgramWizard.gearProfile(16,2,5)});
      progs.add(new String[]{"gear2","MILL",ProgramWizard.gearProfile(30,1.5,8)});
      progs.add(new String[]{"gear3","MILL",ProgramWizard.gearProfile(50,2.5,10)});
      String[] hand = {
         "blank", "LATHE", "",
         "nostock", "LATHE", "G0 X10 Z5\nG1 X5 Z-5\nM30",
         "nomoves", "LATHE", "(STOCK D20 L30)\nG21 G90\nM30",
         "expressions", "LATHE", "(STOCK D20 L30)\nG0 X10 Y#1\nG1 X5 Z-5",
         "rotary_mill", "MILL", "(STOCK X20 Y20 Z10)\nG0 X10 A5\nG0 Z2\n",
         "rotary_lathe", "LATHE", "(STOCK D20 L30)\nG0 X10 A5\nG1 X5 Z-5\n",
         "unknown_m", "LATHE", "(STOCK D20 L30)\nM3\nM7\nT0101\nG0 X20 Z2\nG1 X10 Z-5 F0.1\nM30",
         "canned", "MILL", "(STOCK X30 Y30 Z10)\nG0 X5 Y5\nG81 X10 Y10 Z-2 R1 F100\nG0 Z5\nM30",
         "g7_mill", "MILL", "(STOCK X30 Y30 Z10)\nG7 G17 G21 G90\nG0 X0 Y0\nG1 Z-1 F50\nG0 Z5\nM30",
         "g53", "LATHE", "(STOCK D20 L30)\nG0 X10 Z2\nG53 G1 X8 Z-5 F0.1\nM30",
         "rot_g91", "MILL", "(STOCK X20 Y20 Z10)\nG91 G0 X5 Y0\nG1 Z-1 F50\nG90 G0 Z5\nM30",
         "inch_g20", "MILL", "(STOCK X2 Y2 Z1)\nG20\nG0 X0 Y0\nG1 Z-0.1 F10\nG1 X0.5 Y0\nM30",
         "cutter_comp", "MILL", "(STOCK X30 Y30 Z10)\nG0 X5 Y5\nG41 G1 X10 Y5 F100\nG40 G0 Z5\nM30",
         "tool_offset", "MILL", "(STOCK X30 Y30 Z10)\nG43 G0 Z5\nG1 Z-1 F50\nG44 G0 Z5\nM30",
         "spindle_off_crash", "LATHE", "(STOCK D20 L30)\nT0101\nG0 X12 Z2\nG1 X8 Z-5 F0.1\nM30",
         "rapid_crash", "LATHE", "(STOCK D20 L30)\nT0101 M3\nG0 X8 Z-5\nM30",
         "arc_r_small", "LATHE", "(STOCK D20 L30)\nT0101 M3\nG0 X10 Z0\nG2 X18 Z0 R1\nM30",
         "arc_r_same", "LATHE", "(STOCK D20 L30)\nT0101 M3\nG0 X10 Z0\nG2 X10 Z0 R5\nM30",
         "arc_nocenter", "LATHE", "(STOCK D20 L30)\nT0101 M3\nG0 X10 Z0\nG2 X14 Z-4\nM30",
         "arc_ijk_diam", "LATHE", "(STOCK D40 L30)\nT0101 M3\nG0 X20 Z0\nG3 X20 Z0 I20 K0\nM30",
         "full_circle", "MILL", "(STOCK X40 Y40 Z10)\nT2 M3\nG0 X10 Y20\nG1 Z-1 F100\nG3 X10 Y20 I10 J0\nM30",
         "drill_offcenter", "LATHE", "(STOCK D20 L30)\nT0303 M3\nG0 X4 Z2\nG1 Z-10 F0.1\nM30",
         "drill_center", "LATHE", "(STOCK D20 L30)\nT0303 M3\nG0 X0 Z2\nG81 X0 Z-10 R2 F0.1\nG0 X0 Z2\nM30",
         "groove_part", "LATHE", "(STOCK D20 L25)\nT0101 M3\nG0 X20 Z2\nG1 X8 Z-5 F0.1\nG0 X21\nT0202 M3\nG0 X21 Z-10\nG1 X0 F0.05\nM30",
         "mill_ball", "MILL", "(STOCK X30 Y30 Z10)\nT5 M3\nG0 X5 Y5\nG1 Z-1 F100\nG1 X25 Y25\nM30",
         "mill_tool_missing", "MILL", "(STOCK X30 Y30 Z10)\nT9 M3\nG0 X5 Y5\nG1 Z-1 F100\nM30",
         "comments_pct", "LATHE", "%\n(STOCK D20 L30)\nT0101 M3 ; line comment\nG0 X20 Z2 (move)\nG1 X10 Z-5 F0.1\nM30\n%",
         "unclosed_paren", "MILL", "(STOCK X30 Y30 Z10)\nG0 X5 Y5 (unclosed\nG1 Z-1 F100\nM30",
         "bad_word", "LATHE", "(STOCK D20 L30)\nG0 X10 Q\nG1 X5 Z-5 F0.1\nM30",
         "stock_corner", "MILL", "(STOCK X30 Y40 Z12 CORNER)\nT1 M3\nG0 X2 Y2\nG1 Z-1 F100\nG1 X20 Y20\nM30",
         "stock_infer_lathe", "LATHE", "T0101 M3\nG0 X12 Z2\nG1 X6 Z-10 F0.1\nG0 X20\nM30",
         "stock_infer_mill", "MILL", "T1 M3\nG0 X-5 Y-5\nG1 Z-2 F100\nG1 X5 Y5\nM30",
         "tool_comment_override", "LATHE", "(STOCK D30 L25)\n(T2 GROOVE PART-OFF D3.0)\nT0202 M3\nG0 X31 Z-8\nG1 X4 F0.05\nM30"
      };
      for (int i = 0; i + 2 < hand.length; i += 3) progs.add(new String[]{hand[i], hand[i+1], hand[i+2]});
      CncProbe cncProbe = new CncProbe(level);
      List<Object[]> gcodeRows = new ArrayList<>();
      for (String[] p : progs) {
         MachineKind k = p[1].equals("LATHE") ? MachineKind.LATHE : MachineKind.MILL;
         List<String> warnings = List.of(), errors = List.of();
         double totalPath = 0.0;
         int runTicks = 0; double rate = 0.0;
         String resultB64 = ""; boolean empty = true;
         try {
            DesktopCncBlockEntity be = cncProbe.make(k);
            String err = be.start(p[2], "probe");
            Simulator s;
            if (err == null) {
               s = (Simulator)cncProbe.simF.get(be);
               rate = be.rate;
               totalPath = be.total;
               if (rate > 0.0) runTicks = (int)Math.round(be.total / rate);
            } else {
               System.out.println("ICORACLE cnc start refused " + p[0] + ": " + err);
               s = new Simulator(k, p[2]);
            }
            warnings = s.warnings(); errors = s.errors(); totalPath = s.totalPathMm();
            s.step(1.0e9);
            byte[] enc = s.result().encode();
            resultB64 = b64(enc); empty = s.result().isEmpty();
         } catch (Throwable t) {
            errors = List.of("EX:" + t.getClass().getSimpleName() + ":" + t.getMessage());
         }
         gcodeRows.add(new Object[]{p[1], b64(p[2].getBytes(java.nio.charset.StandardCharsets.UTF_8)), join(warnings), join(errors), totalPath, runTicks, rate, empty, resultB64});
      }
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve("oracle_gcode.tsv")))) {
         w.print("id\tkind\ttext_b64\twarnings\terrors\ttotal_path\trun_ticks\trate\tresult_empty\tresult_b64\n");
         String[] ids = new String[gcodeRows.size()];
         int gi = 0;
         for (String[] p : progs) ids[gi++] = p[0];
         gi = 0;
         for (Object[] r : gcodeRows) {
            w.print(ids[gi++] + "\t" + Arrays.stream(r).map(IcOracle::cell).collect(Collectors.joining("\t")) + "\n");
         }
      }
      System.out.println("ICORACLE oracle_gcode rows " + gcodeRows.size());

      // Oil: 50 cells x 4 seeds = 200 positions, through OilField.cell under each seed.
      Method mix = OilField.class.getDeclaredMethod("mix", long.class); mix.setAccessible(true);
      Method unit = OilField.class.getDeclaredMethod("unit", long.class); unit.setAccessible(true);
      Method biome = OilField.class.getDeclaredMethod("biomeFactor", ServerLevel.class, int.class, int.class); biome.setAccessible(true);
      Method cellM = OilField.class.getDeclaredMethod("cell", ServerLevel.class, int.class, int.class); cellM.setAccessible(true);
      Class<?> depC = Class.forName("net.indcomplex.oil.OilField$Deposit");
      Method depX = depC.getMethod("x");
      Method depZ = depC.getMethod("z");
      Method depR = depC.getMethod("r");
      Method depPeak = depC.getMethod("peak");
      Method depRich = depC.getMethod("richAt", double.class, double.class);
      long[] seeds = new long[]{level.getSeed(), 1L, 42L, 1337L};
      List<Object[]> oilRows = new ArrayList<>();
      int[] xs = new int[50]; int[] zs = new int[50];
      for (int i = 0; i < 50; i++) { xs[i] = (i * 137) % 4000 - 2000; zs[i] = (i * 251) % 4000 - 2000; }
      long origSeed = level.getSeed();
      try {
         for (long seed : seeds) {
            setWorldSeed(level, seed);
            OilField.clearCache();
            for (int i = 0; i < 50; i++) {
               int x = xs[i], z = zs[i];
               int cx = Math.floorDiv(x, 160), cz = Math.floorDiv(z, 160);
               Object dp = cellM.invoke(null, level, cx, cz);
               int dx = (Integer)depX.invoke(dp);
               int dz = (Integer)depZ.invoke(dp);
               int rad = (Integer)depR.invoke(dp);
               double peak = (Double)depPeak.invoke(dp);
               boolean exists = peak > 0.0;
               long oh = l(mix.invoke(null, seed * 31L + l(mix.invoke(null, cx * 341873128712L + cz * 132897987541L + 273L))));
               int candX = cx * 160 + 20 + (int)(d(unit.invoke(null, oh)) * 120.0);
               int candZ = cz * 160 + 20 + (int)(d(unit.invoke(null, l(mix.invoke(null, oh + 1L)))) * 120.0);
               double bf = d(biome.invoke(null, level, candX, candZ));
               double rich = (Double)depRich.invoke(dp, (double)x, (double)z);
               double pub = OilField.richnessAt(level, x, z);
               oilRows.add(new Object[]{seed, x, z, cx, cz, dx, dz, bf, exists, rad, peak, rich, pub, OilField.label(rich)});
            }
         }
      } finally {
         setWorldSeed(level, origSeed);
      }
      table("oracle_oil", "seed x z cell_x cell_z deposit_x deposit_z biome_factor exists radius peak rich_at_position public_richness label",
         oilRows, r -> r[0].toString(), r -> Arrays.copyOfRange(r, 1, r.length));
   }
}
