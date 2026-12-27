package icmappeople;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.Tag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.storage.LevelResource;
import net.indcomplex.factions.Factions;
import net.indcomplex.factions.Soldier;
import net.indcomplex.people.People;
import net.indcomplex.townlife.TownNpc;
import net.indcomplex.world.IndustrialNpc;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * First it proves itself on this server's own world: people the original's code sets up are saved and read back from the
 * files. Only with TOUR it then reads the tour's world, so set that when the tour is over.
 * Everybody the original put on the nations map, from the world SiteTour.java left behind (read only):
 * people/towns.tsv has one row for a person, people_count.tsv how many of every kind of entity there are.
 *
 * The nations' traders are soldiers: net.indcomplex.factions.Soldier (faction_soldier) with the role "merchant". Its field
 * shop, saved as Shop, names the shop they keep (ostrand_food); empty, they stand at an open stall (Soldier.stallTrader),
 * whose goods net.indcomplex.stores.StallGoods reads from the blocks round them. The role "officer" is the quartermaster,
 * whose click opens the nation's desk (Soldier.mobInteract). Their rows hold: role merchant or officer, company the shop or
 * the nation, group shop, stall or desk, skin the very clothes (body+outfit), home their post, goods what the stall has.
 * All other soldiers go into people_soldiers.tsv: life is how long they still have, -1 for ever, party what an attack or a gang
 * marks its people with. The rows of people/towns.tsv leave out raiders, gangs and whoever is there for a time only.
 */
@Mod("icmappeople")
public class MapPeople {
   static final boolean TOUR = true;
   static final Path WORLD = Path.of("..", "orig38-sitetour", "nations", "entities");
   static final List<Person> SOLDIERS = new ArrayList<>();
   static int ticks = 0;
   static HolderLookup.Provider names;
   static final Set<String> GOODS = Set.of("food", "tools", "steel", "boxes", "outdoor", "clothing", "general");
   static final Codec<PalettedContainer<BlockState>> STATES = PalettedContainer.codecRW(Block.BLOCK_STATE_REGISTRY, BlockState.CODEC,
      PalettedContainer.Strategy.SECTION_STATES, Blocks.AIR.defaultBlockState());

   record Person(int x, int y, int z, String row) {}

   public MapPeople() {
      NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
         if (++ticks != 5) return;
         try {
            names = e.getServer().registryAccess();
            prove(e.getServer());
            if (TOUR) run(WORLD, "people", "towns"); else System.out.println("ICMAPPEOPLE the tour was not read");
            System.out.println("ICMAPPEOPLE ok");
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("ICMAPPEOPLE failed " + t);
         }
      });
   }

   /** One of each, with everything a row can hold, over a border between region files. */
   static void prove(MinecraftServer server) throws Exception {
      ServerLevel lv = server.overworld();
      List<String> want = new ArrayList<>();
      String not = "";
      for (int i = 0; i < 6; i++) {
         int x = -3 + i, z = -40 - i;
         lv.setChunkForced(x >> 4, z >> 4, true);
         lv.getChunk(x >> 4, z >> 4);
         BlockPos at = new BlockPos(x, 150, z), home = new BlockPos(x + 20, 125, z - 7);
         String kind = i % 3 == 0 ? "town_npc" : i % 3 == 1 ? "industrial_npc" : "security_guard";
         Entity n = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("indcomplex", kind)).create(lv);
         n.moveTo(x + 0.5, 150, z + 0.5, 30F * i, 0F);
         n.setNoGravity(true);
         String rest;
         if (n instanceof TownNpc t) {
            t.setup("gossip", "Ada \u00c9 " + i, "town_03", home, "bar", "ostrand");
            rest = String.join("\t", "gossip", "", "Ada \u00c9 " + i, "town_03", "bar", "ostrand", cell(home));
         } else if (n instanceof IndustrialNpc t) {
            t.setup("keystone_steel", "clerk", "town_04", "Bo " + i, home);
            rest = String.join("\t", "clerk", "keystone_steel", "Bo " + i, "town_04", "", "", cell(home));
         } else {
            CompoundTag t = n.saveWithoutId(new CompoundTag());
            t.putString("Post", "bank");
            t.putLong("PostPos", home.asLong());
            n.load(t);
            rest = String.join("\t", "guard", "", "", "", "bank", "", cell(home));
         }
         if (!lv.addFreshEntity(n)) throw new IOException("could not put down " + kind);
         want.add(String.join("\t", cell(at), String.format(Locale.ROOT, "%.1f", 30F * i), kind, rest, ""));
      }
      // soldiers: an open stall, a shop, a quartermaster, and a guard who is not to be found
      String[][] posts = {{"merchant", "", "stall", "steel,tools"}, {"merchant", "", "stall", "general"}, {"merchant", "ostrand_food", "shop", ""}, {"officer", "", "desk", ""}, {"guard", "", "", ""}};
      for (int i = 0; i < posts.length; i++) {
         String[] post = posts[i];
         BlockPos at = new BlockPos(30 + 8 * i, 150, -61);
         lv.setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
         lv.getChunk(at.getX() >> 4, at.getZ() >> 4);
         if (i == 0) {
            lv.setBlock(at.offset(2, 0, -2), bin("goods_bin", "steel"), 2);
            lv.setBlock(at.offset(-1, 1, 2), bin("goods_table", "tools"), 2);
            lv.setBlock(at.offset(3, 0, 0), bin("goods_bin", "food"), 2);
         }
         Soldier s = Factions.spawn(lv, "ostrand", post[0], at, at, null, -1);
         s.setNoGravity(true);
         s.setYRot(90F);
         if (!post[1].isEmpty()) {
            CompoundTag t = s.saveWithoutId(new CompoundTag());
            t.putString("Shop", post[1]);
            s.load(t);
         }
         String row = String.join("\t", cell(at), "90.0", "faction_soldier", post[0], post[1].isEmpty() ? "ostrand" : post[1], s.getCustomName().getString(),
            clothes(People.pick(s.getUUID(), People.regionOf(s), People.jobOf(s))), post[2], "ostrand", cell(at), post[3]);
         if (post[0].equals("guard")) not = s.getCustomName().getString(); else want.add(row);
      }
      lv.save(null, true, false);
      server.saveEverything(true, true, true);
      List<String> got = run(server.getWorldPath(LevelResource.ROOT).resolve("entities"), "people_proof", "towns");
      for (String w : want) if (!got.contains(w)) throw new IOException("not read back: " + w + "\ngot " + got);
      if (SOLDIERS.size() != 1 || !SOLDIERS.get(0).row().endsWith("\tostrand\tguard\t62\t150\t-61\t-1\t")) throw new IOException("the plain guard is not among the soldiers: " + SOLDIERS);
      for (String g : got) if (g.contains("\t" + not + "\t")) throw new IOException("a plain guard was read: " + g);
      System.out.println("ICMAPPEOPLE proof ok, " + want.size() + " of " + want.size() + " read back");
   }

   static BlockState bin(String id, String goods) {
      Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id));
      return with(b.defaultBlockState(), b.getStateDefinition().getProperty("goods"), goods);
   }

   static <T extends Comparable<T>> BlockState with(BlockState st, Property<T> p, String value) { return st.setValue(p, p.getValue(value).orElseThrow()); }

   static String clothes(String[] pick) { return pick[0] + "_" + pick[1] + "+" + pick[2]; }

   /** What net.indcomplex.stores.StallGoods.kinds finds round a stall trader, from the saved blocks. */
   static String goods(Path blocks, BlockPos at) throws IOException {
      TreeSet<String> out = new TreeSet<>();
      Map<Long, CompoundTag> near = new TreeMap<>();
      for (BlockPos q : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(2, 1, 2))) {
         int cx = q.getX() >> 4, cz = q.getZ() >> 4;
         long key = ((long) cx << 32) ^ (cz & 0xffffffffL);
         if (!near.containsKey(key)) {
            try (RandomAccessFile f = new RandomAccessFile(blocks.resolve("r." + (cx >> 5) + "." + (cz >> 5) + ".mca").toFile(), "r")) {
               f.seek(4L * ((cx & 31) + 32 * (cz & 31)));
               int where = f.readInt();
               if (where == 0) throw new IOException("no blocks at " + q);
               near.put(key, chunk(f, where, blocks));
            }
         }
         for (Tag s : near.get(key).getList("sections", Tag.TAG_COMPOUND)) {
            CompoundTag section = (CompoundTag) s;
            if (section.getByte("Y") != q.getY() >> 4 || !section.contains("block_states")) continue;
            BlockState st = STATES.parse(NbtOps.INSTANCE, section.getCompound("block_states")).getOrThrow(IOException::new).get(q.getX() & 15, q.getY() & 15, q.getZ() & 15);
            if (!BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace().equals("indcomplex")) continue;
            Property<?> pr = st.getBlock().getStateDefinition().getProperty("goods");
            if (pr == null) continue;
            String g = st.getValue(pr).toString().toLowerCase(Locale.ROOT);
            if (GOODS.contains(g)) out.add(g);
         }
      }
      return out.isEmpty() ? "general" : String.join(",", out);
   }

   static String cell(BlockPos p) { return p.getX() + "\t" + p.getY() + "\t" + p.getZ(); }

   static List<String> run(Path world, String dir, String name) throws Exception {
      if (!Files.isDirectory(world)) throw new IOException("no folder " + world.toAbsolutePath().normalize());
      List<Person> people = new ArrayList<>();
      SOLDIERS.clear();
      Map<String, Integer> kinds = new TreeMap<>();
      int files = 0, chunks = 0;
      try (DirectoryStream<Path> all = Files.newDirectoryStream(world, "*.mca")) {
         for (Path p : all) {
            files++;
            chunks += region(p, people, kinds);
         }
      }
      people.sort(Comparator.comparingInt(Person::x).thenComparingInt(Person::z).thenComparingInt(Person::y).thenComparing(Person::row));
      Files.createDirectories(Path.of(dir));
      List<String> out = new ArrayList<>();
      out.add(String.join("\t", "x", "y", "z", "yaw", "entity", "role", "company", "name", "skin", "group", "nation", "home_x", "home_y", "home_z", "goods"));
      // a site the server drew again after a bad stop has its people twice
      people.stream().distinct().forEach(p -> out.add(p.row));
      Files.write(Path.of(dir, name + ".tsv"), out);
      SOLDIERS.sort(Comparator.comparingInt(Person::x).thenComparingInt(Person::z).thenComparingInt(Person::y).thenComparing(Person::row));
      List<String> army = new ArrayList<>();
      army.add(String.join("\t", "x", "y", "z", "nation", "role", "home_x", "home_y", "home_z", "life", "party"));
      SOLDIERS.forEach(p -> army.add(p.row));
      Files.write(Path.of(dir + "_soldiers.tsv"), army);
      List<String> count = new ArrayList<>();
      count.add("entity\tcount");
      kinds.forEach((k, n) -> count.add(k + "\t" + n));
      Files.write(Path.of(dir + "_count.tsv"), count);
      System.out.println("ICMAPPEOPLE " + files + " files, " + chunks + " chunks, " + people.size() + " people");
      return out;
   }

   static int region(Path path, List<Person> people, Map<String, Integer> kinds) throws IOException {
      int read = 0;
      try (RandomAccessFile f = new RandomAccessFile(path.toFile(), "r")) {
         if (f.length() < 8192) return 0;
         int[] where = new int[1024];
         for (int i = 0; i < 1024; i++) where[i] = f.readInt();
         for (int at : where) {
            if (at == 0) continue;
            CompoundTag chunk = chunk(f, at, path);
            read++;
            for (Tag t : chunk.getList("Entities", Tag.TAG_COMPOUND)) entity((CompoundTag) t, people, kinds, path.toAbsolutePath().getParent().resolveSibling("region"));
         }
      }
      return read;
   }

   static CompoundTag chunk(RandomAccessFile f, int at, Path path) throws IOException {
      f.seek((at >>> 8) * 4096L);
      int len = f.readInt() - 1;
      int packed = f.readUnsignedByte();
      byte[] raw = new byte[len];
      f.readFully(raw);
      InputStream in = new ByteArrayInputStream(raw);
      in = switch (packed) {
         case 1 -> new GZIPInputStream(in);
         case 2 -> new InflaterInputStream(in);
         case 3 -> in;
         default -> throw new IOException(path + ": packed in way " + packed);
      };
            try (DataInputStream d = new DataInputStream(in)) { return NbtIo.read(d); }
   }

   /** Every soldier who is no trader and no quartermaster; each one is listed, also two on one spot. */
   static void soldier(CompoundTag t, String role) {
      String party = t.getCompound("NeoForgeData").getString("indc_gang");
      for (Tag tag : t.getList("Tags", Tag.TAG_STRING)) if (tag.getAsString().equals("indc_raider")) party = "raider";
      if ((role.equals("merchant") || role.equals("officer")) && t.getInt("Life") <= 0 && party.isEmpty()) return;
      ListTag pos = t.getList("Pos", Tag.TAG_DOUBLE);
      BlockPos at = BlockPos.containing(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2));
      SOLDIERS.add(new Person(at.getX(), at.getY(), at.getZ(), String.join("\t", cell(at), t.getString("Nation"), role,
         cell(BlockPos.of(t.getLong("Home"))), "" + t.getInt("Life"), party)));
   }

   static void entity(CompoundTag t, List<Person> people, Map<String, Integer> kinds, Path blocks) throws IOException {
      String id = t.getString("id");
      kinds.merge(id, 1, Integer::sum);
      for (Tag r : t.getList("Passengers", Tag.TAG_COMPOUND)) entity((CompoundTag) r, people, kinds, blocks);
      String role, company = "", name = "", skin = "", group = "", nation = "", goods = "";
      BlockPos home = null;
      switch (id) {
         case "indcomplex:town_npc" -> {
            role = t.getString("role");
            name = t.getString("nm");
            skin = t.getString("skin");
            group = t.getString("group");
            nation = t.getString("nation");
            home = BlockPos.of(t.getLong("home"));
         }
         case "indcomplex:industrial_npc" -> {
            role = t.getString("Role");
            company = t.getString("Company");
            name = t.getString("NpcName");
            skin = t.getString("Skin");
            home = BlockPos.of(t.getLong("Home"));
         }
         case "indcomplex:security_guard" -> {
            role = "guard";
            group = t.getString("Post");
            // guards of a truck, a stash or a lab come with it and are nobody's residents
            if (net.indcomplex.security.LooseGuards.LOOSE.contains(group)) return;
            if (t.contains("PostPos")) home = BlockPos.of(t.getLong("PostPos"));
         }
         case "indcomplex:faction_soldier" -> {
            role = t.getString("Role");
            soldier(t, role);
            if (!role.equals("merchant") && !role.equals("officer") || t.getInt("Life") > 0) return;
            for (Tag tag : t.getList("Tags", Tag.TAG_STRING)) if (tag.getAsString().equals("indc_raider")) return;
            if (!t.getCompound("NeoForgeData").getString("indc_gang").isEmpty()) return;
            nation = t.getString("Nation");
            company = t.getString("Shop");
            home = BlockPos.of(t.getLong("Home"));
            group = role.equals("officer") ? "desk" : company.isEmpty() ? "stall" : "shop";
            if (group.equals("stall")) goods = goods(blocks, home);
            if (company.isEmpty()) company = nation;
            name = Component.Serializer.fromJson(t.getString("CustomName"), names).getString();
            UUID id2 = t.getUUID("UUID");
            skin = clothes(People.pick(id2, People.regionOfNation(nation), People.jobOfRole(role)));
         }
         default -> { return; }
      }
      ListTag pos = t.getList("Pos", Tag.TAG_DOUBLE);
      int x = (int) Math.floor(pos.getDouble(0)), y = (int) Math.floor(pos.getDouble(1)), z = (int) Math.floor(pos.getDouble(2));
      if (home == null) home = new BlockPos(x, y, z);
      String yaw = String.format(Locale.ROOT, "%.1f", t.getList("Rotation", Tag.TAG_FLOAT).getFloat(0));
      people.add(new Person(x, y, z, String.join("\t", "" + x, "" + y, "" + z, yaw, id.substring(11), role, company, name, skin, group, nation,
         "" + home.getX(), "" + home.getY(), "" + home.getZ(), goods)));
   }
}
