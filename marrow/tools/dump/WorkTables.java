package icdump;

import java.io.PrintWriter;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import net.indcomplex.aero.AeroGate;
import net.indcomplex.chips.Chips;
import net.indcomplex.economy.FabMade;
import net.indcomplex.machine.*;
import net.indcomplex.machine.MachineItems.*;
import net.indcomplex.machine.brand.*;
import net.indcomplex.metals.*;
import net.indcomplex.pharma.MedItem;
import net.indcomplex.plants.Build;
import net.indcomplex.power.Gen;
import net.indcomplex.power.Wear;
import net.indcomplex.progress.Research;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IItemStackExtension;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** The tables of the work package, printed by the original itself into ./machines and ./energy. Never shipped. */
@Mod("icworktables")
public class WorkTables {
   public WorkTables() {
      NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
         try {
            run();
            System.out.println("ICWORKTABLES ok");
            // Every file is closed. Saving the chunks the probes touched would hold a server slot for ten minutes.
            System.out.flush();
            Thread.sleep(1000L);
            Runtime.getRuntime().halt(0);
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("ICWORKTABLES failed " + t);
         }
      });
   }

   static void table(String file, String head, List<Object[]> rows) throws Exception {
      Path p = Path.of(file + ".tsv");
      Files.createDirectories(p.getParent());
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(p))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (Object[] r : rows) w.print(Arrays.stream(r).map(WorkTables::cell).collect(Collectors.joining("\t")) + "\n");
      }
      System.out.println("ICWORKTABLES " + file + " rows " + rows.size());
   }

   static String cell(Object o) {
      if (o == null) return "";
      if (o instanceof Boolean b) return b ? "yes" : "no";
      return o.toString().replaceAll("[\\t\\r\\n]+", " ").replace("indcomplex:", "");
   }

   /** The class path has the plain ItemStack; the running one is patched to have these. */
   static IItemStackExtension ext(ItemStack s) { return (IItemStackExtension) (Object) s; }

   static String id(Item i) { return BuiltInRegistries.ITEM.getKey(i).toString(); }

   static Object field(Class<?> c, String name) throws Exception {
      Field f = c.getDeclaredField(name);
      f.setAccessible(true);
      return f.get(null);
   }

   static Method method(Class<?> c, String name, Class<?>... args) throws Exception {
      Method m = c.getDeclaredMethod(name, args);
      m.setAccessible(true);
      return m;
   }

   static String inputs(Job j) {
      return j.inputs().stream().map(in -> {
         ItemStack[] alts = in.ingredient().getItems();
         boolean checked = alts.length > 0 && Boolean.TRUE.equals(alts[0].get(Machines.INSPECTED.get()));
         return in.count() + "*" + Arrays.stream(alts).map(s -> id(s.getItem())).collect(Collectors.joining("/")) + (checked ? "+inspected" : "");
      }).collect(Collectors.joining("|"));
   }

   @SuppressWarnings("unchecked")
   static void run() throws Exception {
      Set<MachineType> aware = (Set<MachineType>) field(Sizing.class, "SIZE_AWARE");
      Map<String, Set<MachineType>> only = (Map<String, Set<MachineType>>) field(Sizing.class, "ONLY");
      Class<?> boost = Class.forName("net.indcomplex.aero.AeroBoost"), clean = Class.forName("net.indcomplex.pharmalab.CleanZone");
      Method weld = method(boost, "weldWork", MachineType.Kind.class), tech = method(boost, "techWork", MachineType.Kind.class);
      Method needed = method(clean, "needed", MachineType.class);
      Method skill = method(Class.forName("net.indcomplex.prog3.Skills"), "skillOf", MachineType.Kind.class);
      List<Object[]> rows = new ArrayList<>();
      for (MachineType t : MachineType.values())
         rows.add(new Object[]{t.id, t.display, t.kind, t.tier, t.w, t.d, t.h, t.speed, t.price, t.batch, Sizing.max(t), aware.contains(t),
            BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", t.id)), t.builtInFeed(),
            Specs.family(t), Specs.kw(t, Brand.PLAIN), Specs.catalog().contains(t), weld.invoke(null, t.kind), tech.invoke(null, t.kind),
            needed.invoke(null, t), Chips.fabKind(t.kind), AeroGate.needRank(t), AeroGate.needText(t), skill.invoke(null, t.kind),
            Specs.bestAt(t, Brand.PLAIN), Jobs.forMachine(t).stream().map(Job::id).collect(Collectors.joining("|"))});
      table("machines/machines", "id display kind tier width depth height speed price batch max_size size_aware has_item built_in_feed family power_kw"
         + " catalog weld_crew tech_crew clean_zone needs_power lot_rank lot_text skill best_at jobs", rows);

      Method mark = method(ProductionMachineBlockEntity.class, "cleanRoomMark", Job.class, ItemStack.class);
      rows = new ArrayList<>();
      for (Job j : Jobs.all()) {
         ItemStack out = j.result();
         mark.invoke(null, j, out);
         Set<MachineType> on = only.get(j.id());
         rows.add(new Object[]{j.id(), id(j.output().get()), j.outCount(), j.kind(), j.minTier(), j.ticks(), j.metal() == null ? null : j.metal().id, j.graded(),
            j.insertLevel(), Sizing.of(j), out.get(Machines.GRADE.get()), Boolean.TRUE.equals(out.get(Machines.INSPECTED.get())), skill.invoke(null, j.kind()),
            on == null ? "" : on.stream().map(t -> t.id).collect(Collectors.joining("|")), inputs(j)});
      }
      table("machines/jobs", "id output count kind tier ticks metal graded insert size mark_grade mark_inspected skill only inputs", rows);

      rows = new ArrayList<>();
      for (Brand b : Brand.values()) rows.add(new Object[]{b.id, b.display, b.line, b.best, b.weak, b.body, b.accent, b.price, b.speed, b.hardSpeed, b.batch, b.wear,
         b.worse, b.better, b.power, b.hardWear, b.speedFor(null, PartSize.M), b.speedFor(null, PartSize.L)});
      table("machines/brands", "id display line best_at weak_at body_color accent_color price_mult speed hard_speed batch_mult wear worse_chance better_chance"
         + " power_mult hard_wear_mult small_speed large_speed", rows);

      rows = new ArrayList<>();
      for (Item i : BuiltInRegistries.ITEM) {
         int wear = new ItemStack(i).getMaxDamage();
         if (i instanceof InsertItem x) rows.add(new Object[]{id(i), "insert", x.level, wear, ""});
         if (i instanceof UpgradeItem x) rows.add(new Object[]{id(i), x.upgrade.name().toLowerCase(Locale.ROOT), 0, wear, x.upgrade.text});
         if (i instanceof MedItem || FabMade.item(id(i))) rows.add(new Object[]{id(i), "unmeasured", 0, 0, ""});
      }
      table("machines/item_roles", "id role level durability text", rows);

      rows = new ArrayList<>();
      for (Build.Part p : Build.PARTS) rows.add(new Object[]{p.id(), p.slot(), p.name(), p.speed(), p.better(), p.worse()});
      table("machines/build_parts", "id slot name speed better worse", rows);
      rows = new ArrayList<>();
      for (Build.Frame f : Build.FRAMES) rows.add(new Object[]{f.type().id, Arrays.stream(f.count()).mapToObj(String::valueOf).collect(Collectors.joining("|"))});
      table("machines/build_frames", "machine counts", rows);

      rows = new ArrayList<>();
      for (Smelters.Kind k : Smelters.Kind.values()) rows.add(new Object[]{k.name(), k.type.id, k.batch, k.tier, k.heatPerUnit, k.price});
      table("machines/smelters", "kind machine batch tier heat_per_unit price", rows);
      Map<String, Object> alloys = new HashMap<>();
      for (Object n : (List<Object>) field(Research.class, "ALL")) alloys.put((String) method(n.getClass(), "alloy").invoke(n), method(n.getClass(), "id").invoke(n));
      rows = new ArrayList<>();
      for (SmeltRecipe r : Smelters.ALL) rows.add(new Object[]{r.id(), r.furnace(), id(r.output().get()), r.outCount(), r.ticks(), alloys.get(r.id()),
         r.inputs().stream().map(i -> i.count + "*" + i.items().stream().map(WorkTables::id).collect(Collectors.joining("/"))).collect(Collectors.joining("|"))});
      table("machines/smelting", "id furnace output count ticks research inputs", rows);

      rows = new ArrayList<>();
      Map<Item, Integer> burns = new LinkedHashMap<>();
      for (Item i : BuiltInRegistries.ITEM) {
         ItemStack s = new ItemStack(i);
         IItemStackExtension x = ext(s);
         int burn = x.getBurnTime(RecipeType.SMELTING);
         if (burn <= 0) continue;
         rows.add(new Object[]{id(i), burn, x.hasCraftingRemainingItem() ? id(x.getCraftingRemainingItem().getItem()) : ""});
         if (!x.hasCraftingRemainingItem()) burns.put(i, x.getBurnTime(null));
      }
      table("energy/fuels", "id burn remainder", rows);

      rows = new ArrayList<>();
      for (Gen g : Gen.values()) {
         ItemStack coal = new ItemStack(Items.COAL);
         int mult = g.burnTicks(coal) / ext(coal).getBurnTime(null);
         List<String> own = new ArrayList<>();
         for (Item i : BuiltInRegistries.ITEM) {
            int n = g.burnTicks(new ItemStack(i));
            if (n != burns.getOrDefault(i, 0) * mult) own.add(n + "*" + id(i));
         }
         rows.add(new Object[]{g.name(), g.type.id, g.type.display, g.range, g.cap, g.free, g.litreTicks(), g.fuelText, mult, String.join("|", own),
            g == Gen.STEAM, Wear.wears(g), Wear.wears(g) ? Wear.kit(g) : ""});
      }
      table("energy/generators", "gen machine title range tank_ticks free litre_ticks fuel_text vanilla_mult own_fuels water wears service_kit", rows);
   }
}
