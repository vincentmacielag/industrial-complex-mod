package icsave;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.indcomplex.core.Hooks;
import net.indcomplex.mining.MineBuilder;
import net.indcomplex.mining.MineSites;
import net.indcomplex.factions.Factions;
import net.indcomplex.pharma.PharmaBuild;
import net.indcomplex.pharma.PharmaLabs;
import net.indcomplex.underworld.Fac;
import net.indcomplex.underworld.Sites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Helper for capturing structures from the original mod; never shipped. */
@Mod("icsave")
public class IcSave {
   static final String OUT = "structures_out";

   public IcSave() {
      NeoForge.EVENT_BUS.addListener(IcSave::commands);
   }

   static void commands(RegisterCommandsEvent e) {
      Hooks.settlementBuilt.clear();
      e.getDispatcher().register(
         net.minecraft.commands.Commands.literal("icsave").requires(s -> s.hasPermission(2))
            .then(net.minecraft.commands.Commands.argument("group", StringArgumentType.word())
               .then(net.minecraft.commands.Commands.argument("id", StringArgumentType.word())
                  .then(net.minecraft.commands.Commands.argument("x0", IntegerArgumentType.integer())
                     .then(net.minecraft.commands.Commands.argument("z0", IntegerArgumentType.integer())
                        .then(net.minecraft.commands.Commands.argument("x1", IntegerArgumentType.integer())
                           .then(net.minecraft.commands.Commands.argument("z1", IntegerArgumentType.integer())
                              .then(net.minecraft.commands.Commands.argument("groundY", IntegerArgumentType.integer())
                                 .then(net.minecraft.commands.Commands.argument("ymin", IntegerArgumentType.integer())
                                    .then(net.minecraft.commands.Commands.argument("ymax", IntegerArgumentType.integer())
                                       .executes(c -> {
                                          String g = StringArgumentType.getString(c, "group");
                                          String id = StringArgumentType.getString(c, "id");
                                          int x0 = IntegerArgumentType.getInteger(c, "x0");
                                          int z0 = IntegerArgumentType.getInteger(c, "z0");
                                          int x1 = IntegerArgumentType.getInteger(c, "x1");
                                          int z1 = IntegerArgumentType.getInteger(c, "z1");
                                          int gy = IntegerArgumentType.getInteger(c, "groundY");
                                          int y0 = IntegerArgumentType.getInteger(c, "ymin");
                                          int y1 = IntegerArgumentType.getInteger(c, "ymax");
                                          try {
                                             save(((net.minecraft.commands.CommandSourceStack)c.getSource()).getLevel(), g, id, x0, z0, x1, z1, gy, y0, y1);
                                             ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendSuccess(() -> Component.literal("icsave " + g + "/" + id), false);
                                          } catch (Throwable t) {
                                             t.printStackTrace();
                                             ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendFailure(Component.literal("icsave failed " + t));
                                          }
                                          return 1;
                                       })))))))))));
      e.getDispatcher().register(
         net.minecraft.commands.Commands.literal("icbuild").requires(s -> s.hasPermission(2))
            .then(net.minecraft.commands.Commands.literal("site")
               .then(net.minecraft.commands.Commands.argument("kind", StringArgumentType.word())
                  .then(net.minecraft.commands.Commands.argument("nation", StringArgumentType.word())
                     .then(net.minecraft.commands.Commands.argument("name", StringArgumentType.word())
                        .then(net.minecraft.commands.Commands.argument("x", IntegerArgumentType.integer())
                           .then(net.minecraft.commands.Commands.argument("y", IntegerArgumentType.integer())
                              .then(net.minecraft.commands.Commands.argument("z", IntegerArgumentType.integer())
                                 .executes(c -> {
                                    ServerLevel lv = ((net.minecraft.commands.CommandSourceStack)c.getSource()).getLevel();
                                    String kind = StringArgumentType.getString(c, "kind");
                                    Hooks.SiteBuilder b = Hooks.siteBuilders.get(kind);
                                    if (b == null) {
                                       ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendFailure(Component.literal("no site builder " + kind));
                                       return 0;
                                    }
                                    String nation = StringArgumentType.getString(c, "nation");
                                    String name = StringArgumentType.getString(c, "name");
                                    BlockPos p = new BlockPos(IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "y"), IntegerArgumentType.getInteger(c, "z"));
                                    try {
                                       b.build(lv, p, net.minecraft.world.level.block.Rotation.NONE, nation.equals("-") ? "" : nation, name.equals("-") ? "" : name);
                                       ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendSuccess(() -> Component.literal("icbuild site " + kind), false);
                                    } catch (Throwable t) {
                                       t.printStackTrace();
                                       ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendFailure(Component.literal("icbuild site failed " + t));
                                    }
                                    return 1;
                                 }))))))))
            .then(net.minecraft.commands.Commands.literal("faction")
               .then(net.minecraft.commands.Commands.argument("nation", StringArgumentType.word())
                  .then(net.minecraft.commands.Commands.argument("kind", StringArgumentType.word())
                     .then(net.minecraft.commands.Commands.argument("x", IntegerArgumentType.integer())
                        .then(net.minecraft.commands.Commands.argument("y", IntegerArgumentType.integer())
                           .then(net.minecraft.commands.Commands.argument("z", IntegerArgumentType.integer())
                              .executes(c -> {
                                 ServerLevel lv = ((net.minecraft.commands.CommandSourceStack)c.getSource()).getLevel();
                                 try {
                                    Factions.place(lv, StringArgumentType.getString(c, "nation"), StringArgumentType.getString(c, "kind"),
                                       IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "z"),
                                       IntegerArgumentType.getInteger(c, "y") - 1, StringArgumentType.getString(c, "nation"));
                                    ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendSuccess(() -> Component.literal("icbuild faction"), false);
                                 } catch (Throwable t) {
                                    t.printStackTrace();
                                    ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendFailure(Component.literal("faction failed " + t));
                                 }
                                 return 1;
                              })))))))
            .then(net.minecraft.commands.Commands.literal("pharm_pharmacy")
               .then(net.minecraft.commands.Commands.argument("nation", StringArgumentType.word())
                  .then(net.minecraft.commands.Commands.argument("x", IntegerArgumentType.integer())
                     .then(net.minecraft.commands.Commands.argument("y", IntegerArgumentType.integer())
                        .then(net.minecraft.commands.Commands.argument("z", IntegerArgumentType.integer())
                           .executes(c -> {
                              ServerLevel lv = ((net.minecraft.commands.CommandSourceStack)c.getSource()).getLevel();
                              String nat = StringArgumentType.getString(c, "nation");
                              PharmaBuild.pharmacy(lv, IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "y"), IntegerArgumentType.getInteger(c, "z"), nat.equals("-") ? null : nat);
                              ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendSuccess(() -> Component.literal("icbuild pharmacy"), false);
                              return 1;
                           }))))))
            .then(net.minecraft.commands.Commands.literal("pharm_hq")
               .then(net.minecraft.commands.Commands.argument("company", StringArgumentType.word())
                  .then(net.minecraft.commands.Commands.argument("x", IntegerArgumentType.integer())
                     .then(net.minecraft.commands.Commands.argument("y", IntegerArgumentType.integer())
                        .then(net.minecraft.commands.Commands.argument("z", IntegerArgumentType.integer())
                           .executes(c -> {
                              ServerLevel lv = ((net.minecraft.commands.CommandSourceStack)c.getSource()).getLevel();
                              String co = StringArgumentType.getString(c, "company");
                              PharmaBuild.HqSite hs = PharmaBuild.hqSite(co);
                              PharmaBuild.hq(lv, co, hs != null ? hs.name() : co, IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "y"), IntegerArgumentType.getInteger(c, "z"));
                              ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendSuccess(() -> Component.literal("icbuild hq"), false);
                              return 1;
                           }))))))
            .then(net.minecraft.commands.Commands.literal("pharm_lab")
               .then(net.minecraft.commands.Commands.argument("faction", StringArgumentType.word())
                  .then(net.minecraft.commands.Commands.argument("nation", StringArgumentType.word())
                     .then(net.minecraft.commands.Commands.argument("x", IntegerArgumentType.integer())
                        .then(net.minecraft.commands.Commands.argument("y", IntegerArgumentType.integer())
                           .then(net.minecraft.commands.Commands.argument("z", IntegerArgumentType.integer())
                              .executes(c -> {
                                 ServerLevel lv = ((net.minecraft.commands.CommandSourceStack)c.getSource()).getLevel();
                                 Fac f = Fac.get(StringArgumentType.getString(c, "faction"));
                                 String nat = StringArgumentType.getString(c, "nation");
                                 if (f == null) {
                                    ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendFailure(Component.literal("unknown faction"));
                                    return 0;
                                 }
                                 PharmaLabs.build(lv, f, IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "y"), IntegerArgumentType.getInteger(c, "z"), nat.equals("-") ? null : nat);
                                 ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendSuccess(() -> Component.literal("icbuild lab"), false);
                                 return 1;
                              })))))))
            .then(net.minecraft.commands.Commands.literal("underworld")
               .then(net.minecraft.commands.Commands.argument("faction", StringArgumentType.word())
                  .then(net.minecraft.commands.Commands.argument("tier", IntegerArgumentType.integer(1, 3))
                     .then(net.minecraft.commands.Commands.argument("x", IntegerArgumentType.integer())
                        .then(net.minecraft.commands.Commands.argument("y", IntegerArgumentType.integer())
                           .then(net.minecraft.commands.Commands.argument("z", IntegerArgumentType.integer())
                              .executes(c -> {
                                 ServerLevel lv = ((net.minecraft.commands.CommandSourceStack)c.getSource()).getLevel();
                                 Fac f = Fac.get(StringArgumentType.getString(c, "faction"));
                                 if (f == null) {
                                    ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendFailure(Component.literal("unknown faction"));
                                    return 0;
                                 }
                                 Sites.build(lv, f, IntegerArgumentType.getInteger(c, "tier"), new BlockPos(IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "y"), IntegerArgumentType.getInteger(c, "z")), false);
                                 ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendSuccess(() -> Component.literal("icbuild uw"), false);
                                 return 1;
                              })))))))
      );
      e.getDispatcher().register(
         net.minecraft.commands.Commands.literal("icmine").requires(s -> s.hasPermission(2))
            .then(net.minecraft.commands.Commands.argument("site", StringArgumentType.word()).executes(c -> {
               ServerLevel lv = ((net.minecraft.commands.CommandSourceStack)c.getSource()).getLevel();
               MineSites.Site site = MineSites.byId(StringArgumentType.getString(c, "site"));
               if (site == null) {
                  ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendFailure(Component.literal("unknown mine " + StringArgumentType.getString(c, "site")));
                  return 0;
               }
               int[] b = site.bounds();
               for (int cx = (b[0] - 16) >> 4; cx <= (b[2] + 16) >> 4; cx++) {
                  for (int cz = (b[1] - 16) >> 4; cz <= (b[3] + 16) >> 4; cz++) {
                     lv.getChunk(cx, cz);
                  }
               }
               int n = MineBuilder.forceBuild(lv, site);
               ((net.minecraft.commands.CommandSourceStack)c.getSource()).sendSuccess(() -> Component.literal("icmine " + site.id + " chunks=" + n), false);
               return 1;
            }))
      );
   }

   @SuppressWarnings({"rawtypes", "unchecked"})
   static String propPair(BlockState s, Property p) {
      return p.getName() + "=" + p.getName(s.getValue(p));
   }

   static String stateStringFull(BlockState s) {
      String name = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
      List<String> out = new ArrayList<>();
      for (Property<?> p : s.getProperties()) out.add(propPair(s, p));
      if (out.isEmpty()) return name;
      Collections.sort(out);
      return name + "[" + String.join(",", out) + "]";
   }

   static boolean isGround(BlockState s, int y) {
      if (y == -64) return s.is(Blocks.BEDROCK);
      if (y < 57) return s.is(Blocks.STONE);
      if (y < 60) return s.is(Blocks.DIRT);
      if (y == 60) return s.is(Blocks.GRASS_BLOCK) && !s.getValue(SnowyDirtBlock.SNOWY);
      return s.isAir();
   }

   static void save(ServerLevel lv, String group, String id, int bx0, int bz0, int bx1, int bz1, int groundY, int ymin, int ymax) throws IOException {
      int x0 = Math.min(bx0, bx1), x1 = Math.max(bx0, bx1), z0 = Math.min(bz0, bz1), z1 = Math.max(bz0, bz1);
      for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) lv.getChunk(cx, cz);
      Long2ObjectOpenHashMap<BlockState> changed = new Long2ObjectOpenHashMap<>();
      int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
      BlockPos.MutableBlockPos scanPos = new BlockPos.MutableBlockPos();
      for (int x = x0; x <= x1; x++) {
         for (int z = z0; z <= z1; z++) {
            for (int y = ymin; y <= ymax; y++) {
               scanPos.set(x, y, z);
               BlockState s = lv.getBlockState(scanPos);
               if (!isGround(s, y)) {
                  changed.put(BlockPos.asLong(x, y, z), s);
                  if (x < minX) minX = x; if (x > maxX) maxX = x;
                  if (y < minY) minY = y; if (y > maxY) maxY = y;
                  if (z < minZ) minZ = z; if (z > maxZ) maxZ = z;
               }
            }
         }
      }
      if (changed.isEmpty()) {
         Files.createDirectories(Path.of(OUT));
         Files.writeString(Path.of(OUT, "empty.txt"), group + "/" + id + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
         return;
      }
      int W = maxX - minX + 1, H = maxY - minY + 1, D = maxZ - minZ + 1;
      long total = (long) W * H * D;
      if (total > 80_000_000L) throw new IllegalStateException("box too big " + W + "x" + H + "x" + D);
      byte[] fill = new byte[(int) total];
      for (long key : changed.keySet()) {
         int lx = BlockPos.getX(key) - minX, ly = BlockPos.getY(key) - minY, lz = BlockPos.getZ(key) - minZ;
         fill[(lx * H + ly) * D + lz] = (byte)(changed.get(key).isAir() ? 0 : 1);
      }
      for (int lx = 0; lx < W; lx++) for (int ly = 0; ly < H; ly++) for (int lz = 0; lz < D; lz++) {
         int idx = (lx * H + ly) * D + lz;
         if (fill[idx] == 0 && minY + ly <= 60 && !changed.containsKey(BlockPos.asLong(minX + lx, minY + ly, minZ + lz))) fill[idx] = 3;
      }
      // exterior flood fill of air (state 0 -> 2)
      int[] q = new int[(int) total];
      int qh = 0;
      int[] tail = new int[]{0};
      java.util.function.IntConsumer add = idx -> { if (fill[idx] == 0) { fill[idx] = 2; q[tail[0]++] = idx; } };
      for (int lx = 0; lx < W; lx++) for (int ly = 0; ly < H; ly++) {
         add.accept((lx * H + ly) * D);
         add.accept((lx * H + ly) * D + D - 1);
      }
      for (int ly = 0; ly < H; ly++) for (int lz = 0; lz < D; lz++) {
         add.accept((0 * H + ly) * D + lz);
         add.accept(((W - 1) * H + ly) * D + lz);
      }
      for (int lx = 0; lx < W; lx++) for (int lz = 0; lz < D; lz++) {
         add.accept((lx * H + 0) * D + lz);
         add.accept((lx * H + (H - 1)) * D + lz);
      }
      while (qh < tail[0]) {
         int idx = q[qh++];
         int lz = idx % D;
         int t = idx / D;
         int ly = t % H;
         int lx = t / H;
         if (lx > 0 && fill[idx - H * D] == 0) { fill[idx - H * D] = 2; q[tail[0]++] = idx - H * D; }
         if (lx < W - 1 && fill[idx + H * D] == 0) { fill[idx + H * D] = 2; q[tail[0]++] = idx + H * D; }
         if (ly > 0 && fill[idx - D] == 0) { fill[idx - D] = 2; q[tail[0]++] = idx - D; }
         if (ly < H - 1 && fill[idx + D] == 0) { fill[idx + D] = 2; q[tail[0]++] = idx + D; }
         if (lz > 0 && fill[idx - 1] == 0) { fill[idx - 1] = 2; q[tail[0]++] = idx - 1; }
         if (lz < D - 1 && fill[idx + 1] == 0) { fill[idx + 1] = 2; q[tail[0]++] = idx + 1; }
      }
      // collect final blocks: changed + enclosed air (0)
      LinkedHashMap<String, Integer> palMap = new LinkedHashMap<>();
      List<long[]> bl = new ArrayList<>();
      List<BlockState> blState = new ArrayList<>();
      for (long key : changed.keySet()) {
         int wx = BlockPos.getX(key), wy = BlockPos.getY(key), wz = BlockPos.getZ(key);
         int lx = wx - minX, ly = wy - minY, lz = wz - minZ;
         String st = stateStringFull(changed.get(key));
         Integer si = palMap.get(st);
         if (si == null) { si = palMap.size(); palMap.put(st, si); }
         bl.add(new long[]{(long)lx, (long)ly, (long)lz, (long)si});
         blState.add(changed.get(key));
      }
      for (int lx = 0; lx < W; lx++) for (int ly = 0; ly < H; ly++) for (int lz = 0; lz < D; lz++) {
         if (fill[(lx * H + ly) * D + lz] == 0) {
            long key = BlockPos.asLong(minX + lx, minY + ly, minZ + lz);
            if (!changed.containsKey(key)) {
               String st = "minecraft:air";
               Integer si = palMap.get(st);
               if (si == null) { si = palMap.size(); palMap.put(st, si); }
               bl.add(new long[]{(long)lx, (long)ly, (long)lz, (long)si});
               blState.add(Blocks.AIR.defaultBlockState());
            }
         }
      }
      // palette sorted? keep insertion, deterministic enough scan order
      CompoundTag root = new CompoundTag();
      root.putInt("DataVersion", 3955);
      ListTag size = new ListTag();
      size.add(IntTag.valueOf(W)); size.add(IntTag.valueOf(H)); size.add(IntTag.valueOf(D));
      root.put("size", size);
      ListTag pal = new ListTag();
      String[] keys = palMap.keySet().toArray(new String[0]);
      for (String st : keys) {
         CompoundTag e = new CompoundTag();
         int br = st.indexOf('[');
         if (br < 0) e.putString("Name", st);
         else {
            e.putString("Name", st.substring(0, br));
            CompoundTag props = new CompoundTag();
            String body = st.substring(br + 1, st.length() - 1);
            if (!body.isEmpty()) for (String kv : body.split(",")) {
               int eq = kv.indexOf('=');
               if (eq > 0) props.putString(kv.substring(0, eq), kv.substring(eq + 1));
            }
            e.put("Properties", props);
         }
         pal.add(e);
      }
      root.put("palette", pal);
      ListTag blocksTag = new ListTag();
      int tiles = 0;
      for (int i = 0; i < bl.size(); i++) {
         long[] b = bl.get(i);
         CompoundTag be = new CompoundTag();
         ListTag pos = new ListTag();
         pos.add(IntTag.valueOf((int)b[0])); pos.add(IntTag.valueOf((int)b[1])); pos.add(IntTag.valueOf((int)b[2]));
         be.put("pos", pos);
         be.putInt("state", (int)b[3]);
         BlockPos wp = new BlockPos(minX + (int)b[0], minY + (int)b[1], minZ + (int)b[2]);
         BlockEntity tile = lv.getBlockEntity(wp);
         if (tile != null) {
            CompoundTag tn = tile.saveWithFullMetadata(lv.registryAccess());
            tn.putInt("x", (int)b[0]); tn.putInt("y", (int)b[1]); tn.putInt("z", (int)b[2]);
            tn.remove("UUID"); tn.remove("ForgeData");
            be.put("nbt", tn);
            tiles++;
         }
         blocksTag.add(be);
      }
      root.put("blocks", blocksTag);
      root.put("entities", new ListTag());
      Path out = Path.of(OUT, group, id + ".nbt");
      Files.createDirectories(out.getParent());
      NbtIo.writeCompressed(root, out);
      // spawns
      List<String[]> spawns = new ArrayList<>();
      AABB box = new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1);
      for (Entity en : lv.getEntitiesOfClass(Entity.class, box, en -> true)) {
         CompoundTag t = new CompoundTag();
         en.save(t);
         String eid = BuiltInRegistries.ENTITY_TYPE.getKey(en.getType()).toString();
         String role = "";
         for (String k : new String[]{"Company", "Nation", "Faction", "Shop", "Role"}) {
            if (t.contains(k)) role += (role.isEmpty() ? "" : ":") + t.getString(k);
         }
         StringBuilder data = new StringBuilder();
         for (String k : t.getAllKeys()) {
            if (k.matches("Pos|Motion|Rotation|UUID|id|Dimension|PortalCooldown|Air|OnGround|FallDistance|Fire|Invulnerable|TicksFrozen|Brain|Attributes|ActiveEffects|Inventory|Passengers|Health|HurtTime|HurtByTimestamp|DeathTime|AbsorptionAmount|foodLevel|XpP|XpTotal|XpSeed|Score|SelectedItemSlot|ShouldBeSaved|leashed|HandDropChances|ArmorDropChances|PersistenceRequired|LeftHanded|CanPickUpLoot|HiredAt|Home|Owed|LastPay|Paused|OldRoute|RouteByHand|FallFlying|attributes")) continue;
            Tag tv = t.get(k);
            String sv = null;
            if (tv instanceof IntTag it) sv = String.valueOf(it.getAsInt());
            else if (tv instanceof net.minecraft.nbt.ByteTag bt) sv = String.valueOf(bt.getAsByte());
            else if (tv instanceof net.minecraft.nbt.LongTag lt) sv = String.valueOf(lt.getAsLong());
            else if (tv instanceof net.minecraft.nbt.FloatTag ft) sv = String.valueOf(ft.getAsFloat());
            else if (tv instanceof net.minecraft.nbt.DoubleTag dt) sv = String.valueOf(dt.getAsDouble());
            else if (tv instanceof StringTag st) sv = st.getAsString();
            if (sv != null) {
               if (data.length() > 0) data.append(';');
               data.append(k).append('=').append(sv.replace('\t', ' ').replace('\n', ' ').replace(';', ','));
            }
         }
         spawns.add(new String[]{id, eid, role, String.format(java.util.Locale.ROOT, "%.3f", en.getX() - minX),
            String.format(java.util.Locale.ROOT, "%.3f", en.getY() - minY), String.format(java.util.Locale.ROOT, "%.3f", en.getZ() - minZ),
            String.format(java.util.Locale.ROOT, "%.1f", en.getYRot()), data.toString()});
      }
      Path sp = Path.of(OUT, "spawns.tsv");
      boolean newSp = Files.notExists(sp);
      StringBuilder sb = new StringBuilder();
      if (newSp) sb.append("structure\tentity\trole_or_company\tx\ty\tz\tyaw\tdata\n");
      for (String[] r : spawns) sb.append(String.join("\t", r)).append('\n');
      if (sb.length() > 0) Files.writeString(sp, sb.toString(), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
      Path mp = Path.of(OUT, "meta.tsv");
      boolean newMp = Files.notExists(mp);
      StringBuilder mb = new StringBuilder();
      if (newMp) mb.append("group\tid\tsx\tsy\tsz\tground_y\tblocks\tstates\ttiles\tmobs\n");
      mb.append(group).append('\t').append(id).append('\t').append(W).append('\t').append(H).append('\t').append(D).append('\t')
         .append(groundY - minY).append('\t').append(bl.size()).append('\t').append(palMap.size()).append('\t').append(tiles).append('\t').append(spawns.size()).append('\n');
      Files.writeString(mp, mb.toString(), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
      System.out.println("ICSAVE " + group + "/" + id + " size=" + W + "x" + H + "x" + D + " blocks=" + bl.size() + " pal=" + palMap.size() + " tiles=" + tiles + " mobs=" + spawns.size());
   }
}
