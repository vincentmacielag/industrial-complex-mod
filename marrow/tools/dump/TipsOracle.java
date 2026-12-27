package icdump;

import com.google.gson.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.indcomplex.licensing.Gate;
import net.indcomplex.machine.*;
import net.indcomplex.metals.*;
import net.indcomplex.tech.office.TechOffice;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.*;
import net.minecraft.world.item.*;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** What the original writes under the name of every item, printed by itself into ./ui/tips.tsv. Never shipped. */
@Mod("ictips")
public class TipsOracle {
   public TipsOracle() {
      NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
         try {
            run(e.getServer().overworld());
            System.out.println("ICTIPS ok");
            System.out.flush();
            Thread.sleep(1000L);
            Runtime.getRuntime().halt(0);
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("ICTIPS failed " + t);
         }
      });
   }

   record Line(int color, String text) {}
   static final class Row { Line line; String grades = ""; String shift = ""; }

   static void walk(Component c, StringBuilder out, int[] color) {
      TextColor k = c.getStyle().getColor();
      if (color[0] < 0 && k != null) color[0] = k.getValue();
      for (Component s : c.getSiblings()) walk(s, out, color);
   }

   static Line line(Component c) {
      int[] color = {-1};
      walk(c, null, color);
      return new Line(color[0] < 0 ? 0xFFFFFF : color[0], c.getString().replaceAll("[\\t\\r\\n]+", " ").replaceAll("\u00a7.", ""));
   }

   static Component gold(String s) { return Component.literal(s).withStyle(ChatFormatting.GOLD); }

   static List<Line> lines(ItemStack st, String path, Map<String, String> guide, Item.TooltipContext ctx) {
      List<Component> l = new ArrayList<>();
      l.add(Component.literal("name"));
      st.getItem().appendHoverText(st, ctx, l, TooltipFlag.NORMAL);
      NeoForge.EVENT_BUS.post(new ItemTooltipEvent(st, null, l, TooltipFlag.NORMAL, ctx));
      // The listeners that only a client has.
      if (path != null) {
         String tip = guide.get(path);
         if (tip != null && l.stream().noneMatch(c -> c.getString().equals(tip))) l.add(1, Component.literal(tip).withStyle(ChatFormatting.GRAY));
         String kind = Gate.itemKind(path);
         if (kind != null) l.add(gold("License required: " + Gate.licenseName(kind) + " (for the nation it is made in)"));
         if (TechOffice.kindOf(st) != null) l.add(Component.translatable("tooltip.indcomplex.office_place").withStyle(ChatFormatting.GRAY));
      }
      Set<String> smelt = new LinkedHashSet<>(), made = new LinkedHashSet<>();
      for (SmeltRecipe r : Smelters.ALL) {
         for (SmeltRecipe.In in : r.inputs()) if (in.items().contains(st.getItem())) smelt.add(r.furnace().display);
         if (r.output().get() == st.getItem()) made.add(r.furnace().display);
      }
      if (!smelt.isEmpty()) l.add(gold("Smelt in: " + String.join(", ", smelt)));
      if (!made.isEmpty()) l.add(Component.literal("Made in: " + String.join(", ", made)).withStyle(ChatFormatting.AQUA));
      List<Line> out = new ArrayList<>();
      for (int i = 1; i < l.size(); i++) out.add(line(l.get(i)));
      return out;
   }

   static void merge(List<Row> rows, List<Line> lines, String grade) {
      int at = 0;
      for (Line l : lines) {
         int found = -1;
         for (int i = 0; i < rows.size(); i++) if (rows.get(i).line.equals(l) && !rows.get(i).grades.contains(grade)) { found = i; break; }
         if (found < 0) { Row r = new Row(); r.line = l; rows.add(at, r); found = at; }
         rows.get(found).grades += grade;
         at = found + 1;
      }
   }

   static void run(net.minecraft.server.level.ServerLevel lv) throws Exception {
      Map<String, String> guide = new HashMap<>();
      try (Reader r = Files.newBufferedReader(net.neoforged.fml.ModList.get().getModFileById("indcomplex").getFile().findResource("assets", "indcomplex", "guide", "tips.json"))) {
         for (var e : JsonParser.parseReader(r).getAsJsonObject().getAsJsonObject("tips").entrySet()) guide.put(e.getKey(), e.getValue().getAsString());
      }
      System.out.println("ICTIPS guide tips " + guide.size());
      Method makes = null;
      for (Method m : MakesIndex.class.getDeclaredMethods()) if (m.getName().equals("makes") && m.getParameterCount() == 2) makes = m;
      makes.setAccessible(true);
      Field type = MultiblockControllerBlock.class.getDeclaredField("type");
      type.setAccessible(true);
      Item.TooltipContext ctx = Item.TooltipContext.of(lv);
      Files.createDirectories(Path.of("ui"));
      int items = 0, bad = 0;
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("ui/tips.tsv")))) {
         w.print("item\tgrades\tshift\tcolor\ttext\n");
         for (Item it : BuiltInRegistries.ITEM) {
            var key = BuiltInRegistries.ITEM.getKey(it);
            boolean ours = key.getNamespace().equals("indcomplex");
            if (!ours && !key.getNamespace().equals("minecraft")) continue;
            List<Row> rows = new ArrayList<>();
            try {
               ItemStack plain = new ItemStack(it), raw = new ItemStack(it), seen = new ItemStack(it);
               raw.set(Machines.GRADE.get(), 0);
               seen.set(Machines.GRADE.get(), 0);
               seen.set(Machines.INSPECTED.get(), true);
               String path = ours ? key.getPath() : null;
               merge(rows, lines(plain, path, guide, ctx), "p");
               merge(rows, lines(raw, path, guide, ctx), "g");
               merge(rows, lines(seen, path, guide, ctx), "i");
               if (it instanceof BlockItem b && b.getBlock() instanceof MultiblockControllerBlock) {
                  String all = (String) makes.invoke(null, type.get(b.getBlock()), 0);
                  for (int i = 0; i < rows.size(); i++) {
                     Row r = rows.get(i);
                     if (r.line.text.startsWith("Hold SHIFT")) r.shift = "n";
                     if (!r.line.text.startsWith("Makes: ") || r.line.text.equals("Makes: " + all)) continue;
                     r.shift = "n";
                     Row full = new Row(); full.line = new Line(r.line.color, "Makes: " + all); full.grades = r.grades; full.shift = "s";
                     rows.add(++i, full);
                  }
               }
            } catch (Throwable t) { bad++; System.out.println("ICTIPS bad " + key + " " + t); }
            if (!rows.isEmpty()) items++;
            for (Row r : rows) w.print(key + "\t" + r.grades + "\t" + r.shift + "\t" + String.format("%06x", r.line.color) + "\t" + r.line.text + "\n");
         }
      }
      System.out.println("ICTIPS items " + items + " bad " + bad);
   }
}