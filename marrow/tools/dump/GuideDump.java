package icdump;

import com.google.gson.*;
import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.indcomplex.guide.GuideIndex;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * Helper for the port, never shipped: writes the guide book the original builds from its recipes, jobs, shops and
 * texts into ./dump/guide.tsv. The first character of a line says what it is:
 *   = page: key, title, section, item, place, search words     (space) # - row of it: text, page it leads to
 *   * step: id, title, reward, place, check                    ! why    (space) how
 *   ? search word: pages it finds                              @ place: id, title
 */
@Mod("guidedump")
public class GuideDump {
   // What the original sets its keys to; its book only has their ids.
   static final Map<String, String> KEYS = Map.ofEntries(Map.entry("world_map", "J"), Map.entry("vehicle_horn", "H"), Map.entry("vehicle_down", "F"),
      Map.entry("vehicle_up", "R"), Map.entry("reload", "R"), Map.entry("minimap", "M"), Map.entry("minimap_zoom", "B"), Map.entry("guide_item", "I"),
      Map.entry("drone_exit", "V"), Map.entry("drone_view", "C"), Map.entry("nvg", "N"), Map.entry("vehicle_action", "G"),
      Map.entry("vehicle_missile", "V"), Map.entry("ship_horn", "H"), Map.entry("clock", "K"));

   public GuideDump() {
      NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
         try {
            run(e.getServer());
            System.out.println("ICDUMP ok");
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("ICDUMP failed " + t);
         }
      });
   }

   static String cell(String s) { return s == null ? "" : s.replaceAll("[\\t\\r\\n]+", " ").trim(); }

   static String line(char kind, String... cells) {
      StringBuilder b = new StringBuilder().append(kind);
      for (int i = 0; i < cells.length; i++) b.append(i == 0 ? "" : "\t").append(cell(cells[i]));
      return b.toString().replaceAll("\\t+$", "") + "\n";
   }

   static String text(JsonObject o, String key) { return o.has(key) ? o.get(key).getAsString() : ""; }

   static void run(MinecraftServer server) throws Exception {
      GuideIndex.keyName = id -> {
         String key = KEYS.get(id.substring(GuideIndex.KEY_PREFIX.length()));
         if (key == null) System.out.println("ICDUMP unknown key " + id);
         return key == null ? id : key;
      };
      List<String> problems = new ArrayList<>();
      GuideIndex.Book book = GuideIndex.build(server.getRecipeManager(), server.registryAccess(), 0, problems);
      for (String p : problems) System.out.println("ICDUMP " + p);
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("dump", "guide.tsv")))) {
         for (JsonElement e : GuideIndex.read("steps.json").getAsJsonArray("steps")) {
            JsonObject j = e.getAsJsonObject();
            w.print(line('*', text(j, "id"), text(j, "title"), text(j, "reward"), text(j, "where"), text(j, "check")));
            w.print(line('!', text(j, "why")));
            for (JsonElement how : j.getAsJsonArray("how")) w.print(line(' ', how.getAsString()));
         }
         for (JsonElement e : GuideIndex.read("places.json").getAsJsonArray("places"))
            w.print(line('@', text(e.getAsJsonObject(), "wp"), text(e.getAsJsonObject(), "title")));
         int n = 0;
         for (String section : book.sections) for (GuideIndex.Page p : book.bySection.getOrDefault(section, List.of())) {
            String item = p.icon == null ? "" : BuiltInRegistries.ITEM.getKey(p.icon).toString();
            String rows = "";
            StringBuilder said = new StringBuilder(p.titleLc).append(' ');
            for (GuideIndex.Row r : p.rows) {
               rows += line(r.style() == GuideIndex.Row.HEAD ? '#' : r.style() == GuideIndex.Row.DIM ? '-' : ' ', r.text(), r.link());
               // The search text was made before these rows had theirs.
               said.append(' ').append(r.text().startsWith("See also: ") ? "" : r.text().toLowerCase(Locale.ROOT));
            }
            // hay = title, search words, rows
            String words = p.hay.substring(p.titleLc.length(), p.hay.length() - (said.length() - p.titleLc.length() - 1)).trim();
            w.print(line('=', p.key, p.title, p.section, item, p.wp, words) + rows);
            n++;
         }
         var syn = GuideIndex.Book.class.getDeclaredField("synonyms");
         syn.setAccessible(true);
         for (var e : ((Map<String, List<String>>) syn.get(book)).entrySet()) w.print(line('?', e.getKey(), String.join(",", e.getValue())));
         System.out.println("ICDUMP guide pages " + n + " sections " + book.sections);
      }
   }
}
