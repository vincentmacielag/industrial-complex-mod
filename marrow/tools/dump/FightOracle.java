package icdump;

import com.mojang.authlib.GameProfile;
import java.io.PrintWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.indcomplex.armor.Armor;
import net.indcomplex.armor.ArmorEvents;
import net.indcomplex.armor.ArmorTier;
import net.indcomplex.armor.BallisticArmorItem;
import net.indcomplex.armor.ChargingStationBlock;
import net.indcomplex.armor.ChargingStationBlockEntity;
import net.indcomplex.armor.ExoChestItem;
import net.indcomplex.arsenal.ArsItems;
import net.indcomplex.arsenal.ArsNet;
import net.indcomplex.arsenal.Attach;
import net.indcomplex.arsenal.Arsenal;
import net.indcomplex.core.Dmg;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.defense.DefItems;
import net.indcomplex.defense.Defense;
import net.indcomplex.defense.DefConfig;
import net.indcomplex.defense.FragGrenadeEntity;
import net.indcomplex.defense.FragGrenadeItem;
import net.indcomplex.defense.GunItem;
import net.indcomplex.defense.GunType;
import net.indcomplex.defense.Gunplay;
import net.indcomplex.defense.MissileLauncherBlockEntity;
import net.indcomplex.defense.OrbitalRocketEntity;
import net.indcomplex.defense.Perks;
import net.indcomplex.law.PoliceOfficer;
import net.indcomplex.law.PoliceHeli;
import net.indcomplex.property.Claim;
import net.indcomplex.security.SecurityGuard;
import net.indcomplex.drones.DroneEntity;
import net.indcomplex.fortify.Emplaced;
import net.indcomplex.fortify.Fortify;
import net.indcomplex.fortify.Gun;
import net.indcomplex.fortify.RocketEntity;
import net.indcomplex.sentry.Sentry;
import net.indcomplex.sentry.SentryBE;
import net.indcomplex.sentry.SentryBlock;
import net.indcomplex.defense.RpgLauncherItem;
import net.indcomplex.defense.RpgRocketEntity;
import net.indcomplex.defense.TacticalMissileEntity;
import net.indcomplex.heavy.Grenade40Entity;
import net.indcomplex.heavy.Heavy;
import net.indcomplex.heavy.HeavyNet;
import net.indcomplex.heavy.Minigun;
import net.indcomplex.heavy.Sam;
import net.indcomplex.heavy.SamLauncherItem;
import net.indcomplex.heavy.SamMissileEntity;
import net.indcomplex.vehicles.Apc;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.entity.PartEntity;

/** Expected fight values and data tables, produced by the original mod itself on the VPS. */
@Mod("icfightoracle")
public class FightOracle {
   static final Path ORACLE = Path.of("oracle");
   static final Path FIGHT = Path.of("fight");
   static final List<String> packets = new ArrayList<>();
   static final List<String> hurts = new ArrayList<>();
   static final List<String> explosions = new ArrayList<>();
   static final List<String> gunFireRows = new ArrayList<>();
   static boolean gunFireCompress = false;

   static void fireRow(PrintWriter w, Object... values) {
      if (!gunFireCompress) { line(w, values); return; }
      java.io.StringWriter sw = new java.io.StringWriter();
      PrintWriter tw = new PrintWriter(sw);
      line(tw, values);
      tw.flush();
      gunFireRows.add(sw.toString().stripTrailing());
   }

   static void flushGunFire(PrintWriter w) {
      List<String[]> rows = new ArrayList<>();
      for (String row : gunFireRows) rows.add(row.split("\t", -1));
      rows.sort((a, b) -> {
         int c = a[11].compareTo(b[11]);
         if (c != 0) return c;
         c = a[12].compareTo(b[12]);
         if (c != 0) return c;
         return a[10].compareTo(b[10]);
      });
      String prevSeed = "\u0000";
      String prevEye = "\u0000";
      String prevLook = "\u0000";
      for (String[] r : rows) {
         if (r[10].equals(prevSeed)) r[10] = ""; else prevSeed = r[10];
         if (r[11].equals(prevEye)) r[11] = ""; else prevEye = r[11];
         if (r[12].equals(prevLook)) r[12] = ""; else prevLook = r[12];
         line(w, (Object[])r);
      }
   }
   static ServerLevel level;
   static Zombie[] gunZombies = null;
   static Entity gunApc = null;
   static Entity oracleRiding = null;
   static final long NOW = 1000L;
   static final int PROJ_NOW = 0;
   static boolean started = false;

   public FightOracle() {
      NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
         if (started) return;
         started = true;
         try {
            level = e.getServer().overworld();
            run(level);
            System.out.println("ICFIGHTORACLE ok");
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("ICFIGHTORACLE failed " + t);
         }
      });
      NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
         hurts.add(e.getEntity().getUUID() + ":" + Float.floatToRawIntBits(e.getOriginalAmount()));
      });
      NeoForge.EVENT_BUS.addListener((ExplosionEvent.Start e) -> {
         var x = e.getExplosion();
         Vec3 c = x.center();
         explosions.add(bitsD(c.x) + "," + bitsD(c.y) + "," + bitsD(c.z) + "," + bitsF(x.radius()) + "," + (x.interactsWithBlocks() ? "1" : "0"));
         e.setCanceled(true);
      });
   }

   static String bitsF(float f) { return Integer.toString(Float.floatToRawIntBits(f)); }
   static String bitsD(double d) { return Long.toString(Double.doubleToRawLongBits(d)); }
   static String us(long v) { return Long.toUnsignedString(v); }
   static long uf(String text) { return Long.parseUnsignedLong(text); }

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

   static Field findField(Class<?> type, String name) {
      for (Class<?> c = type; c != null; c = c.getSuperclass()) {
         try {
            Field f = c.getDeclaredField(name);
            f.setAccessible(true);
            return f;
         } catch (NoSuchFieldException ignored) {}
      }
      return null;
   }

   static final class CaptureConn extends ServerGamePacketListenerImpl {
      CaptureConn(net.minecraft.server.MinecraftServer s, Connection c, ServerPlayer p, CommonListenerCookie k) {
         super(s, c, p, k);
      }
      @Override public void send(Packet<?> p) { record(p); }
      @Override public void send(Packet<?> p, PacketSendListener l) { record(p); }
      static void record(Packet<?> p) {
         if (!(p instanceof ClientboundCustomPayloadPacket cp)) return;
         try {
            Object payload = field(ClientboundCustomPayloadPacket.class, "payload").get(cp);
            if (payload instanceof ArsNet.Shot s) {
               packets.add("Shot:" + s.gun() + "," + bitsF(s.kick()) + "," + bitsF(s.yawKick()) + "," + (s.flag() ? 1 : 0));
            } else if (payload instanceof ArsNet.HitMark h) {
               packets.add("Hit:" + (h.head() ? 1 : 0) + "," + (h.kill() ? 1 : 0));
            } else if (payload instanceof ArsNet.ReloadFx r) {
               packets.add("Reload:" + r.ticks());
            } else if (payload instanceof net.indcomplex.defense.DefNet.Kick k) {
               packets.add("Kick:" + bitsF(k.pitch()) + "," + bitsF(k.yaw()));
            } else if (payload instanceof HeavyNet.SamState s) {
               packets.add("SamState:" + s.target() + "," + s.prog());
            } else if (payload instanceof net.indcomplex.defense.DefNet.PerkSync ps) {
               packets.add("Perks:" + String.join("+", ps.perks()));
            }
         } catch (Throwable t) {
            packets.add("ERR:" + t);
         }
      }
   }

   static class CapturePlayer extends FakePlayer {
      final List<String> bar = new ArrayList<>();
      CapturePlayer(ServerLevel level, long id, String name) {
         super(level, new GameProfile(new UUID(0L, id), name));
         Connection conn = new Connection(PacketFlow.CLIENTBOUND);
         CommonListenerCookie cookie = new CommonListenerCookie(this.getGameProfile(), 0,
            net.minecraft.server.level.ClientInformation.createDefault(), false);
         new CaptureConn(level.getServer(), conn, this, cookie);
      }
      @Override public void displayClientMessage(net.minecraft.network.chat.Component c, boolean bar) {
         this.bar.add(c.getString());
      }
      @Override public void sendSystemMessage(net.minecraft.network.chat.Component c) {
         this.bar.add(c.getString());
      }
      @Override public void sendSystemMessage(net.minecraft.network.chat.Component c, boolean overlay) {
         this.bar.add(c.getString());
      }
      void clearLog() { this.bar.clear(); }
      String log() { return String.join("|", this.bar); }
   }

   static void inject(ServerPlayer p) throws Exception {
      var pl = level.getServer().getPlayerList();
      ((List<ServerPlayer>)field(net.minecraft.server.players.PlayerList.class, "players").get(pl)).add(p);
      ((Map<UUID, ServerPlayer>)field(net.minecraft.server.players.PlayerList.class, "playersByUUID").get(pl)).put(p.getUUID(), p);
      ((List<ServerPlayer>)field(ServerLevel.class, "players").get(level)).add(p);
   }

   static void remove(ServerPlayer p) throws Exception {
      var pl = level.getServer().getPlayerList();
      ((List<ServerPlayer>)field(net.minecraft.server.players.PlayerList.class, "players").get(pl)).remove(p);
      ((Map<UUID, ServerPlayer>)field(net.minecraft.server.players.PlayerList.class, "playersByUUID").get(pl)).remove(p.getUUID());
      ((List<ServerPlayer>)field(ServerLevel.class, "players").get(level)).remove(p);
   }

   static void setTime(long t) {
      ((ServerLevelData)level.getLevelData()).setGameTime(t);
      ((ServerLevelData)level.getLevelData()).setDayTime(t);
   }

   static void clearCooldowns(ServerPlayer p) throws Exception {
      var cds = p.getCooldowns();
      ((Map<?, ?>)field(net.minecraft.world.item.ItemCooldowns.class, "cooldowns").get(cds)).clear();
      field(net.minecraft.world.item.ItemCooldowns.class, "tickCount").setInt(cds, (int)NOW);
   }

   static long cooldownEnd(ServerPlayer p, Item item) throws Exception {
      var cds = p.getCooldowns();
      Map<?, ?> map = (Map<?, ?>)field(net.minecraft.world.item.ItemCooldowns.class, "cooldowns").get(cds);
      Object inst = map.get(item);
      if (inst == null) return 0;
      return ((Number)field(inst.getClass(), "endTime").get(inst)).longValue();
   }

   static Field reloadField() throws Exception { return field(Gunplay.class, "reloading"); }
   static Field spinField() throws Exception { return field(Minigun.class, "SPIN"); }

   static void clearReloading() throws Exception { ((Map<?, ?>)reloadField().get(null)).clear(); }
   static void clearSpin() throws Exception { ((Map<?, ?>)spinField().get(null)).clear(); }

   static void putReloading(ServerPlayer p, int slot, long end, GunItem gi) throws Exception {
      Class<?> rc = Class.forName("net.indcomplex.defense.Gunplay$Reload");
      Constructor<?> ctor = rc.getDeclaredConstructor(int.class, long.class, GunItem.class);
      ctor.setAccessible(true);
      Object rec = ctor.newInstance(slot, end, gi);
      ((Map<UUID, Object>)reloadField().get(null)).put(p.getUUID(), rec);
   }

   static void putSpin(ServerPlayer p, int spin, long last) throws Exception {
      ((Map<UUID, int[]>)spinField().get(null)).put(p.getUUID(), new int[]{spin, (int)last});
   }

   static ItemStack gunStack(GunType g, int mag, boolean ext, String muzzle, String under) {
      ItemStack st = new ItemStack(DefItems.GUNS.get(g).get());
      st.set(Defense.MAG.get(), mag);
      st.set(Arsenal.ATTACH.get(), new Attach("", muzzle == null ? "" : muzzle, under == null ? "" : under, ext, "none"));
      return st;
   }

   static String encodeEntity(Entity e) throws Exception {
      AABB bb = e.getBoundingBox();
      int flags = (e instanceof LivingEntity ? 1 : 0) | (Dmg.isVehicle(e) ? 2 : 0) | (e.isSpectator() ? 4 : 0) | (e.isPickable() ? 8 : 0);
      double eye = (e instanceof LivingEntity le) ? (double)le.getEyeHeight() : 0.0;
      double pick = (double)e.getPickRadius();
      Entity rv = e.getRootVehicle();
      return e.getId() + "," + bitsD(bb.minX) + "," + bitsD(bb.minY) + "," + bitsD(bb.minZ) + ","
         + bitsD(bb.maxX) + "," + bitsD(bb.maxY) + "," + bitsD(bb.maxZ) + "," + bitsD(e.getY()) + ","
         + bitsD(eye) + "," + bitsD(pick) + "," + flags + "," + rv.getId();
   }

   static String encodeProjEntity(Entity e) throws Exception {
      AABB bb = e.getBoundingBox();
      int flags = (e.isAlive() ? 1 : 0) | (e.isPickable() ? 2 : 0) | (Dmg.isVehicle(e) ? 4 : 0) | (e instanceof SamMissileEntity ? 8 : 0);
      return e.getId() + "," + bitsD(bb.minX) + "," + bitsD(bb.minY) + "," + bitsD(bb.minZ) + ","
         + bitsD(bb.maxX) + "," + bitsD(bb.maxY) + "," + bitsD(bb.maxZ) + "," + bitsD(e.getX()) + ","
         + bitsD(e.getY()) + "," + bitsD(e.getZ()) + "," + bitsD(e.getBbHeight()) + "," + flags;
   }

   static String encodeHurts(Map<UUID, Long> ids) {
      StringBuilder b = new StringBuilder();
      for (String h : hurts) {
         int colon = h.indexOf(':');
         String uuid = h.substring(0, colon);
         long id = ids.getOrDefault(UUID.fromString(uuid), 0L);
         if (b.length() > 0) b.append('|');
         b.append(id).append(':').append(h.substring(colon + 1));
      }
      return b.toString();
   }

   static void writeTables() throws Exception {
      try (PrintWriter w = open(FIGHT, "guns", "id damage spread kick pellets delay mag range reload pierce auto ammo sound sound_pitch bolt_action pump long_falloff hip_override hip_override_value hip_add is_grenade is_minigun amr")) {
         for (GunType g : GunType.values()) {
            boolean longF = g == GunType.RAIL || g == GunType.SNIPER || g == GunType.AMR;
            boolean over = g == GunType.SNIPER || g == GunType.AMR;
            float overV = over ? 0.05F : 0.0F;
            float addV = g == GunType.DMR ? 0.012F : 0.0F;
            line(w, g.id, bitsF(g.damage), bitsF(g.spread), bitsF(g.kick), g.pellets, g.delay, g.mag, g.range,
               g.reload, g.pierce, g.auto ? 1 : 0, g.ammoId, g.sound().getLocation().getPath(),
               bitsF(g.soundPitch()), g.boltAction() ? 1 : 0, g.pump() ? 1 : 0, longF ? 1 : 0, over ? 1 : 0,
               bitsF(overV), bitsF(addV), g == GunType.GRENADE ? 1 : 0, g == GunType.MINIGUN ? 1 : 0, g == GunType.AMR ? 1 : 0);
         }
      }
      try (PrintWriter w = open(FIGHT, "armor", "id bullet blast slow defense_boots defense_leggings defense_chest defense_helmet defense_body durability toughness knockback equip_sound")) {
         for (ArmorTier t : ArmorTier.values()) {
            line(w, t.id, bitsF(t.bullet), bitsF(t.blast), bitsF(t.slowPerPiece),
               t.defense[0], t.defense[1], t.defense[2], t.defense[3], t.defense[4],
               t.durability, bitsF(t.toughness), bitsF(t.knockback), t.equipSound().value().getLocation().getPath());
         }
      }
      try (PrintWriter w = open(FIGHT, "armor_pieces", "id tier slot defense max_damage bullet blast energy chargeable")) {
         String[][] names = {
            {"ballistic_helmet", "ballistic_vest", "ballistic_pants", "ballistic_boots"},
            {"tactical_helmet", "tactical_carrier", "tactical_pants", "tactical_boots"},
            {"eod_helmet", "eod_chestplate", "eod_leggings", "eod_boots"},
            {"exo_helmet", "exo_chestplate", "exo_leggings", "exo_boots"}
         };
         String[] slots = {"head", "chest", "legs", "feet"};
         for (int ti = 0; ti < names.length; ti++) {
            for (int s = 0; s < 4; s++) {
               String id = names[ti][s];
               Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id));
               ItemStack st = new ItemStack(item);
               ArmorTier tier = Armor.tierOf(st);
               int defense = item instanceof net.minecraft.world.item.ArmorItem ai ? ai.getDefense() : 0;
               float bullet = item instanceof BallisticArmorItem b ? b.bullet() : 0.0F;
               float blast = item instanceof BallisticArmorItem b ? b.blast() : 0.0F;
               line(w, id, tier == null ? "" : tier.id, slots[s], defense, st.getMaxDamage(),
                  bitsF(bullet), bitsF(blast), Armor.energy(st), ChargingStationBlockEntity.chargeable(st) ? 1 : 0);
            }
         }
         Item cellItem = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "power_cell"));
         ItemStack cellStack = new ItemStack(cellItem);
         line(w, "power_cell", "", "", 0, cellStack.getMaxDamage(), bitsF(0.0F), bitsF(0.0F),
            Armor.energy(cellStack), ChargingStationBlockEntity.chargeable(cellStack) ? 1 : 0);
         Item stoneItem = Blocks.STONE.asItem();
         ItemStack stoneStack = new ItemStack(stoneItem);
         line(w, "stone", "", "", 0, stoneStack.getMaxDamage(), bitsF(0.0F), bitsF(0.0F),
            Armor.energy(stoneStack), ChargingStationBlockEntity.chargeable(stoneStack) ? 1 : 0);
      }
      try (PrintWriter w = open(FIGHT, "sentry_kinds", "id title range delay shots store per defense damage eye can_item")) {
         for (Sentry.Kind k : Sentry.Kind.values()) {
            Item can = k.can();
            String canId = can == null ? "" : BuiltInRegistries.ITEM.getKey(can).getPath();
            line(w, k.id, k.title, k.range, k.delay, k.shots, k.store, k.per, k.defense,
               bitsF(k.damage), bitsD(k.eye), canId);
         }
      }
      try (PrintWriter w = open(FIGHT, "fortify_guns", "kind title item max delay reload range defense arc turn damage")) {
         for (Gun g : Gun.values()) {
            line(w, g.kind, g.title, g.item, g.max, g.delay, g.reload, g.range, g.defense,
               bitsF(g.arc), bitsF(g.turn), bitsF(g.damage));
         }
      }
      try (PrintWriter w = open(FIGHT, "fortify_ammo", "gun item rounds")) {
         Method ammoMethod = Fortify.class.getDeclaredMethod("ammo", Gun.class);
         ammoMethod.setAccessible(true);
         for (Gun g : Gun.values()) {
            List<Fortify.Ammo> list = (List<Fortify.Ammo>)ammoMethod.invoke(null, g);
            for (Fortify.Ammo a : list) {
               Item it = a.item().get();
               line(w, g.kind, BuiltInRegistries.ITEM.getKey(it).getPath(), a.rounds());
            }
         }
      }
      try (PrintWriter w = open(FIGHT, "ammo", "id source used_by name")) {
         String[] ammoIds = {"pistol_ammo", "magnum_ammo", "rifle_ammo", "sniper_ammo", "shotgun_shells", "rail_slug",
            "bmg_ammo", "grenade_40mm", "ammo_belt", "rpg_rocket", "manpads_missile"};
         for (String a : ammoIds) {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", a));
            String source = DefItems.ITEMS.containsKey(a) ? "defense" : (ArsItems.AMMO.containsKey(a) ? "arsenal" : "none");
            List<String> used = new ArrayList<>();
            for (GunType g : GunType.values()) if (g.ammoId.equals(a)) used.add(g.id);
            if (a.equals("rpg_rocket")) used.add("rpg_launcher");
            if (a.equals("manpads_missile")) used.add("manpads");
            line(w, a, source, String.join("|", used), new ItemStack(item).getHoverName().getString());
         }
      }
      Map<String, Object[]> rules = new LinkedHashMap<>();
      autoR32(rules, "headshot", Gunplay.HEADSHOT);
      autoR32(rules, "supp_damage", 0.95F);
      autoR32(rules, "spread_ads", 0.22F);
      autoR32(rules, "laser_hip_spread", 0.6F);
      autoR32(rules, "kick_compensator", 0.75F);
      autoR32(rules, "kick_grip", 0.7F);
      autoR32(rules, "kick_ads", 0.8F);
      autoR32(rules, "kick_yaw_half", 0.5F);
      autoR32(rules, "kick_packet_factor", 0.55F);
      autoR32(rules, "sound_supp_pitch", 1.25F);
      autoR32(rules, "sound_pitch_rand", 0.08F);
      autoR32(rules, "ext_mag_factor", 1.5F);
      autoR32(rules, "frag_velocity", 1.1F);
      autoR32(rules, "frag_pitch_offset", -6.0F);
      autoR32(rules, "frag_inaccuracy", 1.0F);
      autoR32(rules, "g40_velocity", 2.3F);
      autoR32(rules, "g40_ads_inacc", 0.2F);
      autoR32(rules, "g40_hip_inacc", 0.9F);
      autoR32(rules, "g40_power", 2.4F);
      autoR32(rules, "frag_power", 2.6F);
      autoR32(rules, "rpg_speed", RpgRocketEntity.SPEED);
      autoR32(rules, "rpg_power", RpgRocketEntity.POWER);
      autoR32(rules, "sam_power", SamMissileEntity.POWER);
      autoR32(rules, "sam_air_damage", SamMissileEntity.AIR_DAMAGE);
      autoR32(rules, "tactical_power", 6.0F);
      autoR32(rules, "orbital_burn_damage", 4.0F);
      autoR64(rules, "falloff_long_slope", 0.2);
      autoR64(rules, "falloff_short_slope", 0.45);
      autoR64(rules, "falloff_start_frac", 0.45);
      autoR64(rules, "falloff_span_frac", 0.55);
      autoR64(rules, "head_height_sub", 0.28);
      autoR64(rules, "muzzle_forward", 1.0);
      autoR64(rules, "muzzle_hip_right", 0.26);
      autoR64(rules, "muzzle_ads_y", -0.08);
      autoR64(rules, "muzzle_hip_y", -0.2);
      autoR64(rules, "bbox_pick_extra", 0.05);
      autoR64(rules, "min_pick_radius", 0.1);
      autoR64(rules, "candidate_inflate", 1.0);
      autoR64(rules, "rpg_gravity", -0.004);
      autoR64(rules, "rpg_ramp_base", 0.55);
      autoR64(rules, "rpg_ramp_slope", 0.075);
      autoR64(rules, "rpg_hit_inflate", 0.6);
      autoR64(rules, "rpg_off", 0.4);
      autoR64(rules, "frag_gravity", 0.05);
      autoR64(rules, "frag_bounce", 0.45);
      autoR64(rules, "frag_bounce_y_eps", 0.06);
      autoR64(rules, "frag_vertical_scale", 0.8);
      autoR64(rules, "g40_gravity", 0.04);
      autoR64(rules, "g40_burst_y", 0.1);
      autoR64(rules, "tactical_dist_div", 1.5);
      autoR64(rules, "tactical_apex_factor", 0.3);
      autoR64(rules, "tactical_apex_min", 28.0);
      autoR64(rules, "tactical_apex_max", 150.0);
      autoR64(rules, "tactical_descend", 1.2);
      autoR64(rules, "tactical_off", 0.4);
      autoR64(rules, "orbital_min_ceiling", 400.0);
      autoR64(rules, "orbital_ceiling_add", 340.0);
      autoR64(rules, "orbital_speed_max", 4.2);
      autoR64(rules, "orbital_accel", 0.018);
      autoR64(rules, "orbital_burn_inflate", 6.0);
      autoR64(rules, "orbital_burn_y_min", 12.0);
      autoR64(rules, "orbital_burn_y_max", 2.0);
      autoR64(rules, "orbital_burn_seconds", 4.0);
      autoR64(rules, "sam_speed_min", 0.6);
      autoR64(rules, "sam_speed_accel", 0.12);
      autoR64(rules, "sam_speed_max", 2.5);
      autoR64(rules, "sam_steer_keep", 0.72);
      autoR64(rules, "sam_steer_want", 0.28);
      autoR64(rules, "sam_target_inflate", 2.5);
      autoR64(rules, "sam_entity_inflate", 0.8);
      autoR64(rules, "sam_off", 0.4);
      autoR64(rules, "sam_cone", Sam.CONE);
      autoR64(rules, "sam_launch_speed", 0.6);
      autoR64(rules, "empty_cooldown", 8);
      autoR64(rules, "ext_reload_add", 6);
      autoR64(rules, "minigun_spin_needed", 20);
      autoR64(rules, "minigun_spin_max", 30);
      autoR64(rules, "minigun_spin_decay", 2);
      autoR64(rules, "minigun_stale_ticks", 2);
      autoR64(rules, "rpg_reload", RpgLauncherItem.RELOAD);
      autoR64(rules, "rpg_ramp_age", 6);
      autoR64(rules, "rpg_life", 160);
      autoR64(rules, "rpg_owner_age", 8);
      autoR64(rules, "frag_fuse", FragGrenadeEntity.FUSE);
      autoR64(rules, "frag_item_cooldown", 12);
      autoR64(rules, "g40_life", 80);
      autoR64(rules, "tactical_min_total", 50);
      autoR64(rules, "tactical_max_total", 420);
      autoR64(rules, "tactical_age_extra", 200);
      autoR64(rules, "orbital_hold", OrbitalRocketEntity.HOLD);
      autoR64(rules, "orbital_burn_age", 64);
      autoR64(rules, "sam_range", Sam.RANGE);
      autoR64(rules, "sam_lock_ticks", Sam.LOCK_TICKS);
      autoR64(rules, "sam_step", Sam.STEP);
      autoR64(rules, "sam_steer_age", 5);
      autoR64(rules, "sam_owner_age", 12);
      autoR64(rules, "sam_life", 220);
      autoR64(rules, "sam_reload", SamLauncherItem.RELOAD);
      autoR32(rules, "throw_eye_sub", 0.1F);
      autoR32(rules, "rpg_fire_kick", 9.0F);
      autoR32(rules, "sam_fire_kick", 8.0F);
      autoR64(rules, "rpg_launch_fwd", 1.1);
      autoR64(rules, "rpg_launch_right", 0.25);
      autoR64(rules, "rpg_launch_y", -0.25);
      autoR64(rules, "sam_launch_fwd", 1.2);
      autoR64(rules, "sam_launch_right", 0.25);
      autoR64(rules, "sam_launch_y", -0.15);
      autoR64(rules, "sam_launch_look_up", 0.12);
      autoR32(rules, "throw_water_drag", 0.8F);
      autoR32(rules, "throw_air_drag", 0.99F);
      autoR64(rules, "throw_frag_gravity", 0.05);
      autoR64(rules, "throw_g40_gravity", 0.04);
      autoR32(rules, "throw_pick_inflate", 0.3F);
      autoR64(rules, "throw_entity_inflate", 1.0);
      autoR64(rules, "frag_width", 0.25);
      autoR64(rules, "g40_width", 0.2);
      try (PrintWriter w = open(FIGHT, "rules", "key kind bits")) {
         for (var e : rules.entrySet()) line(w, e.getKey(), e.getValue()[0], e.getValue()[1]);
      }
      try (PrintWriter w = open(FIGHT, "messages", "key text")) {
         line(w, "reload_full", "Magazine full");
         line(w, "reload_no_ammo_prefix", "No ");
         line(w, "reload_no_ammo_suffix", " in inventory");
         line(w, "rpg_no_rockets", "No RPG rockets.");
         line(w, "sam_no_missiles", "No SAM missiles.");
         line(w, "sam_no_lock", "No lock: hold an aircraft in the box until the tone goes solid.");
         line(w, "orbit_no_payload", "The rocket reached orbit with no payload aboard.");
         line(w, "orbit_reached_prefix", "Orbit reached! ");
         line(w, "orbit_deployed_suffix", " deployed.");
         line(w, "orbit_perk_prefix", " Perk unlocked: ");
         line(w, "orbit_perk_suffix", ".");
         line(w, "cell_loaded_prefix", "Power cell connected: ");
         line(w, "cell_loaded_suffix", "%");
         line(w, "cell_empty", "Cell is empty / suit is full");
         line(w, "auto_load_prefix", "Power cell loaded: suit at ");
         line(w, "auto_load_suffix", "%");
         line(w, "suit_depleted", "Suit power is out (armor still protects, no servo bonus). Put a charged Power Cell in your inventory, or charge the suit at a Charging Station.");
         line(w, "suit_low", "Suit power is low. Put a charged Power Cell in your inventory, or use a Charging Station.");
         line(w, "no_power", "No power");
         line(w, "nvg_on", "Night vision: ON");
         line(w, "nvg_off", "Night vision: OFF");
         line(w, "cmd_owner_only", "Only the owner can change the settings.");
         line(w, "cmd_friends_full", "Friends list is full (6).");
         line(w, "cmd_no_player_prefix", "No player named '");
         line(w, "cmd_no_player_suffix", "' is online.");
         line(w, "cmd_owner_already", "You are the owner already.");
      }
      try (PrintWriter w = open(FIGHT, "orbit_items", "id name perk")) {
         String[] ids = {"", "indcomplex:recon_satellite", "indcomplex:comms_satellite",
            "indcomplex:gps_satellite", "indcomplex:warhead", "minecraft:stone"};
         for (String id : ids) {
            if (id.isEmpty()) { line(w, "", "", ""); continue; }
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
            String name = new ItemStack(item).getHoverName().getString();
            String perk = Perks.perkFor(item) == null ? "" : Perks.perkFor(item);
            line(w, id, name, perk);
         }
      }
   }

   static void autoR32(Map<String, Object[]> m, String k, float v) { m.put(k, new Object[]{"f32", bitsF(v)}); }
   static void autoR64(Map<String, Object[]> m, String k, double v) { m.put(k, new Object[]{"f64", bitsD(v)}); }
   static void autoR64(Map<String, Object[]> m, String k, long v) { m.put(k, new Object[]{"i64", v}); }

   static void writeRng() throws Exception {
      try (PrintWriter w = open(ORACLE, "fight_rng", "kind seed long1 float1 double1 int100 long2 g1 g2 g3")) {
         for (int i = 0; i < 400; i++) {
            long seed = (i * 7919L - 1234567L) ^ (i * 104729L);
            java.util.Random jr = new java.util.Random(seed);
            long l1 = jr.nextLong();
            float f1 = jr.nextFloat();
            double d1 = jr.nextDouble();
            int n100 = jr.nextInt(100);
            long l2 = jr.nextLong();
            java.util.Random jg = new java.util.Random(seed);
            double g1 = jg.nextGaussian();
            double g2 = jg.nextGaussian();
            double g3 = jg.nextGaussian();
            line(w, "java", seed, us(l1), bitsF(f1), bitsD(d1), n100, us(l2), bitsD(g1), bitsD(g2), bitsD(g3));
            net.minecraft.world.level.levelgen.LegacyRandomSource lr = new net.minecraft.world.level.levelgen.LegacyRandomSource(seed);
            long ll1 = lr.nextLong();
            float lf1 = lr.nextFloat();
            double ld1 = lr.nextDouble();
            int ln100 = lr.nextInt(100);
            long ll2 = lr.nextLong();
            line(w, "legacy", seed, us(ll1), bitsF(lf1), bitsD(ld1), ln100, us(ll2), "", "", "");
         }
      }
   }

   static void writeGunCapacity() throws Exception {
      try (PrintWriter w = open(ORACLE, "fight_gun_capacity", "gun ext_mag mag capacity bar_width bar_color")) {
         for (GunType g : GunType.values()) {
            for (boolean ext : new boolean[]{false, true}) {
               for (int mag : new int[]{0, 1, g.mag / 2, g.mag - 1, g.mag, g.mag + 1, Math.round(g.mag * 1.5F)}) {
                  ItemStack st = new ItemStack(DefItems.GUNS.get(g).get());
                  st.set(Defense.MAG.get(), mag);
                  st.set(Arsenal.ATTACH.get(), new Attach("", "", "", ext, "none"));
                  GunItem gi = (GunItem)st.getItem();
                  line(w, g.id, ext ? 1 : 0, mag, GunItem.capacity(st), gi.getBarWidth(st), gi.getBarColor(st));
               }
            }
         }
      }
   }

   static void writeMinigun(ServerLevel level) throws Exception {
      CapturePlayer p = new CapturePlayer(level, 7001L, "Spin");
      try (PrintWriter w = open(ORACLE, "fight_minigun", "steps results")) {
         String[] stepSets = {
            "S0", "S0,S0", "S0,S1", "S0,S1,T2,S2", "T0,S0", "S0,T1,T2,S2", "S0,T0,T1,T2,T3,T4",
            "S5,S5,S6,S7,S8,S9", "S10,T11,S11", "S20,T21,T22,S22", "S30,T40,T41,S41", "S19,S20,S21",
            "S0,T1,T2,S2,S2,T3,S3,T6,T7,T8,S8", "S5,T8,S8", "S5,T7,S7", "S5,T7,T8,S8", "T0,T1,T2",
            "S0,T0,T1,T2,T5,S5", "S5,T5,S5", "S5,T6,S6", "S5,T6,T6,S6", "S29,T30,S30", "S30,T33,S33,T34,T35",
            "S1,T2,T3,T4,T5,T6,S6", "S10,S10,S10,T12,S12", "S20,T20,T21,S21", "S20,T20,T23,S23"
         };
         for (int row = 0; row < stepSets.length; row++) {
            for (int variant = 0; variant < 3; variant++) {
               clearSpin();
               String steps = stepSets[row];
               String out = "";
               for (String st : steps.split(",")) {
                  char kind = st.charAt(0);
                  long t = Long.parseLong(st.substring(1)) + variant * 7L;
                  setTime(t);
                  if (kind == 'S') {
                     boolean r = Minigun.spun(p, false);
                     out += (out.isEmpty() ? "" : "|") + "S:" + (r ? 1 : 0) + ":" + Minigun.spin(p.getUUID());
                  } else {
                     Method tm = Minigun.class.getDeclaredMethod("tick", net.minecraft.server.MinecraftServer.class);
                     tm.setAccessible(true);
                     tm.invoke(null, level.getServer());
                     out += (out.isEmpty() ? "" : "|") + "T:" + Minigun.spin(p.getUUID());
                  }
               }
               line(w, steps + "@" + (variant * 7L), out);
            }
         }
      }
      clearSpin();
      setTime(NOW);
   }

   static void addWall(ServerLevel level) {
      BlockState stone = Blocks.STONE.defaultBlockState();
      for (int x = -30; x <= 30; x++) {
         for (int y = 61; y <= 100; y++) {
            level.setBlock(new BlockPos(x, y, 20), stone, 2);
            level.setBlock(new BlockPos(20, y, x), stone, 2);
         }
      }
   }

   static Zombie spawnZombie(ServerLevel level, double x, double y, double zz) {
      Zombie z = EntityType.ZOMBIE.create(level);
      z.setPos(x, y, zz);
      z.setNoAi(true);
      z.setSilent(true);
      z.setPersistenceRequired();
      if (z.getAttribute(Attributes.MAX_HEALTH) != null) {
         z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000000.0);
         z.setHealth(1000000.0F);
      }
      level.addFreshEntity(z);
      return z;
   }

   static void placeZombie(Zombie z, double x, double y, double zz) throws Exception {
      z.setPos(x, y, zz);
      z.setDeltaMovement(0, 0, 0);
      z.invulnerableTime = 0;
      z.hurtTime = 0;
      z.setHealth(1000000.0F);
      z.setRemainingFireTicks(0);
   }

   static final class ProbeApc extends Apc {
      ProbeApc(ServerLevel level) { super(Vehicles.APC.get(), level); }
      @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource s, float amount) {
         if (!this.level().isClientSide) {
            hurts.add(this.getUUID() + ":" + Float.floatToRawIntBits(amount));
         }
         return super.hurt(s, amount);
      }
   }

   static Entity spawnApc(ServerLevel level, double x, double y, double z) {
      Entity e = new ProbeApc(level);
      e.setPos(x, y, z);
      level.addFreshEntity(e);
      return e;
   }

   static void writeGunFire(ServerLevel level) throws Exception {
      CapturePlayer p = new CapturePlayer(level, 6001L, "Gunner");
      p.setPos(0.5, 65.0, 0.5);
      p.setYRot(0.0F);
      p.setXRot(0.0F);
      Zombie[] zs = new Zombie[5];
      for (int i = 0; i < zs.length; i++) zs[i] = spawnZombie(level, 0.5, 200.0 + i * 3, 200.0);
      Entity apc = spawnApc(level, 0.5, 200.0, 220.0);
      gunZombies = zs;
      gunApc = apc;
      try (PrintWriter w = open(ORACLE, "fight_gun_fire",
         "gun ext_mag muzzle under ads mag cooldown_before reloading spin spin_age seed eye look root world ents fired kind mag_after cooldown_end spin_after packets hits rng_next bar")) {
         gunFireCompress = true;
         gunFireRows.clear();
         int rowCounter = 0;
         // deterministic branch rows
         for (GunType g : GunType.values()) {
            rowCounter = emitFireRow(w, p, zs, apc, level, g.id, false, "", "", false, 0, 0, false, 0, 0,
               12345L + g.ordinal(), 0.0F, 0.0F, 0.5, 65.0, 0.5, 0, new Zombie[0], rowCounter);
         }
         for (GunType g : new GunType[]{GunType.PISTOL, GunType.RIFLE, GunType.RAIL, GunType.MINIGUN}) {
            for (long cd : new long[]{1, 6, 60}) {
               rowCounter = emitFireRow(w, p, zs, apc, level, g.id, false, "", "", false, 5, (int)cd, false, 0, 0,
                  20000L + rowCounter, 0.0F, 0.0F, 0.5, 65.0, 0.5, 0, new Zombie[0], rowCounter);
            }
         }
         for (GunType g : new GunType[]{GunType.PISTOL, GunType.REVOLVER, GunType.SHOTGUN, GunType.DMR, GunType.SNIPER, GunType.MINIGUN, GunType.GRENADE}) {
            rowCounter = emitFireRow(w, p, zs, apc, level, g.id, false, "", "", false, 5, 0, true, 0, 0,
               30000L + rowCounter, 0.0F, 0.0F, 0.5, 65.0, 0.5, 0, new Zombie[0], rowCounter);
         }
         for (int spin : new int[]{0, 1, 19, 20, 29, 30}) {
            for (int age : new int[]{0, 1, 5}) {
               rowCounter = emitFireRow(w, p, zs, apc, level, "minigun", false, "", "", false, 10, 0, false, spin, age,
                  40000L + rowCounter, 0.0F, 0.0F, 0.5, 65.0, 0.5, 0, new Zombie[0], rowCounter);
            }
         }
         for (int i = 0; i < 12; i++) {
            GunType g = i % 2 == 0 ? GunType.GRENADE : GunType.COMBAT_SHOTGUN;
            rowCounter = emitFireRow(w, p, zs, apc, level, i % 2 == 0 ? "grenade_launcher" : "combat_shotgun", i % 3 == 0,
               "", "", i % 4 == 1, i % 2 == 0 ? 1 : 3, 0, false, 0, 0, 50000L + i, 0.0F, 0.0F, 0.5, 65.0, 0.5, 0,
               i % 2 == 0 ? new Zombie[0] : new Zombie[]{zs[0]}, rowCounter);
         }
         for (int i = 0; i < 4; i++) {
            rowCounter = emitEmptyHandRow(w, p, 60000L + i, rowCounter);
         }
         // combos matrix: 16 guns x ads 2 x muzzle 2 x under 2 x 8 seeds = 1024
         int[] rowOffsets = {0, 3, 7, 11, 17, 23, 29, 37};
         for (GunType g : GunType.values()) {
            for (int ads = 0; ads < 2; ads++) {
               for (int mz = 0; mz < 2; mz++) {
                  for (int un = 0; un < 2; un++) {
                     for (int s = 0; s < 8; s++) {
                        int idx = rowCounter;
                        double dist = 3.0 + (idx % 14) + 0.37 * s;
                        double offx = ((idx % 7) - 3) * 0.11 + (s - 3.5) * 0.03;
                        double y1 = 65.0 + ((idx % 5) - 2) * 0.45;
                        Zombie[] targets = new Zombie[]{zs[(idx + s) % 2], zs[(idx + s + 1) % 2]};
                        placeZombie(targets[0], 0.5 + offx, y1, 0.5 + dist);
                        placeZombie(targets[1], 0.5 + offx - 0.25, y1 + ((idx % 3) - 1) * 0.2, 0.5 + dist + 2.4);
                        float yaw = ((idx % 5) - 2) * 0.6F;
                        float pitch = ((idx % 7) - 3) * 0.25F;
                        long seed = 100000L + idx * 7919L;
                        rowCounter = emitFireRow(w, p, zs, apc, level, g.id, false,
                           mz == 1 ? "suppressor" : "", un == 1 ? "laser_module" : "", ads == 1,
                           g == GunType.MINIGUN ? 50 : (g.mag > 0 ? g.mag : 5), 0, false, 30, 0,
                           seed, yaw, pitch, 0.5, 65.0, 0.5, 0, targets, rowCounter);
                     }
                  }
               }
            }
         }
         // muzzle/under recoil combinations with 3 seeds each
         for (String mz : new String[]{"", "compensator"}) {
            for (String un : new String[]{"", "vertical_grip"}) {
               for (int ads = 0; ads < 2; ads++) {
                  for (int s = 0; s < 4; s++) {
                     placeZombie(zs[0], 0.5, 65.0, 8.5);
                     long seed = 200000L + rowCounter * 104729L;
                     rowCounter = emitFireRow(w, p, zs, apc, level, "assault_rifle", false, mz, un, ads == 1, 10, 0, false, 0, 0,
                        seed, 0.0F, 0.0F, 0.5, 65.0, 0.5, 0, new Zombie[]{zs[0]}, rowCounter);
                  }
               }
            }
         }
         // head boundary, kill, pierce, wall, floor, vehicle rows
         GunType[] pierceGuns = {GunType.SNIPER, GunType.AMR, GunType.RAIL};
         for (int i = 0; i < 60; i++) {
            GunType g = pierceGuns[i % pierceGuns.length];
            Zombie[] ts = new Zombie[5];
            for (int k = 0; k < 5; k++) {
               double d = 2.0 + k * 2.2 + (i % 5) * 0.15;
               double ox = ((i % 3) - 1) * 0.05 + k * 0.02;
               placeZombie(zs[k], 0.5 + ox, 65.0 + (k % 2) * 0.1, 0.5 + d);
               ts[k] = zs[k];
            }
            long seed = 300000L + i * 13L;
            rowCounter = emitFireRow(w, p, zs, apc, level, g.id, false, "", "", false, 5, 0, false, 0, 0,
               seed, 0.0F, 0.0F, 0.5, 65.0, 0.5, 0, ts, rowCounter);
         }
         for (int i = 0; i < 40; i++) {
            GunType g = new GunType[]{GunType.PISTOL, GunType.REVOLVER, GunType.SNIPER, GunType.AMR, GunType.RIFLE}[i % 5];
            double d = 2.0 + (i % 10) * 1.3;
            double oy = ((i % 9) - 4) * 0.035;
            placeZombie(zs[0], 0.5, 65.0, 0.5 + d);
            long seed = 350000L + i * 17L;
            rowCounter = emitFireRow(w, p, zs, apc, level, g.id, false, "", "", false, 1, 0, false, 0, 0,
               seed, 0.0F, (float)(oy * 0.4), 0.5, 65.0, 0.5, 0, new Zombie[]{zs[0]}, rowCounter);
         }
         for (int i = 0; i < 24; i++) {
            GunType g = new GunType[]{GunType.PISTOL, GunType.REVOLVER, GunType.DMR, GunType.SNIPER, GunType.AMR}[i % 5];
            Zombie kill = spawnZombie(level, 0.5, 65.0, 0.5 + 3.5 + (i % 5) * 1.2);
            kill.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0);
            kill.setHealth(0.5F);
            long seed = 370000L + i * 19L;
            rowCounter = emitFireRow(w, p, zs, apc, level, g.id, false, "", "", false, 1, 0, false, 0, 0,
               seed, 0.0F, 0.0F, 0.5, 65.0, 0.5, 0, new Zombie[]{kill}, rowCounter);
            kill.discard();
         }
         for (int i = 0; i < 48; i++) {
            GunType g = i % 2 == 0 ? GunType.AMR : GunType.RIFLE;
            double d = 4.0 + (i % 8) * 1.4;
            apc.setPos(0.5 + ((i % 3) - 1) * 0.2, 65.0, 0.5 + d);
            apc.setDeltaMovement(0, 0, 0);
            long seed = 380000L + i * 23L;
            rowCounter = emitFireRow(w, p, zs, apc, level, g.id, false, "", "", i % 3 == 0, 5, 0, false, 0, 0,
               seed, 0.0F, 0.0F, 0.5, 65.0, 0.5, 0, new Entity[]{apc, zs[0]}, rowCounter);
         }
         // wall and floor rows
         for (int i = 0; i < 40; i++) {
            GunType g = new GunType[]{GunType.AMR, GunType.RIFLE, GunType.RAIL, GunType.SHOTGUN}[i % 4];
            double z = i % 2 == 0 ? 25.0 : 12.0;
            placeZombie(zs[0], 0.5 + ((i % 5) - 2) * 0.2, 65.0 + ((i % 3) - 1) * 0.2, z);
            long seed = 400000L + i * 29L;
            float yaw = i % 2 == 0 ? 0.0F : ((i % 5) - 2) * 0.4F;
            rowCounter = emitFireRow(w, p, zs, apc, level, g.id, false, "", "", i % 3 == 0, 5, 0, false, 0, 0,
               seed, yaw, -8.0F, 0.5, 65.0, 0.5, 0, new Zombie[]{zs[0]}, rowCounter);
         }
         // own root vehicle must be skipped; a target behind it can still be hit
         for (int i = 0; i < 24; i++) {
            GunType g = i % 2 == 0 ? GunType.RIFLE : GunType.AMR;
            double d = 5.0 + (i % 5) * 1.2;
            apc.setPos(0.5, 65.0, 0.5 + d);
            apc.setDeltaMovement(0, 0, 0);
            boolean hasTarget = i % 3 != 0;
            if (hasTarget) placeZombie(zs[0], 0.5 + ((i % 3) - 1) * 0.08, 65.0, 0.5 + d + 2.7);
            Entity[] targets = hasTarget ? new Entity[]{apc, zs[0]} : new Entity[]{apc};
            oracleRiding = apc;
            rowCounter = emitFireRow(w, p, zs, apc, level, g.id, false, "", "", i % 4 == 0, 5, 0, false, 0, 0,
               500000L + i * 31L, 0.0F, 0.0F, 0.5, 65.0, 0.5, 0, targets, rowCounter);
            oracleRiding = null;
         }
         flushGunFire(w);
         gunFireCompress = false;
         System.out.println("ICFIGHTORACLE gun_fire rows=" + rowCounter);
      } finally {
         for (Zombie z : zs) z.discard();
         apc.discard();
         gunZombies = null;
         gunApc = null;
      }
   }

   static boolean inTargets(Entity e, Entity[] targets) {
      if (targets == null) return false;
      for (Entity t : targets) if (t == e) return true;
      return false;
   }

   static void parkStrays(Entity[] targets) {
      if (gunZombies != null) {
         for (Zombie z : gunZombies) {
            if (!inTargets(z, targets)) {
               z.setPos(0.5, 400.0, 0.5);
               z.setDeltaMovement(0, 0, 0);
               z.setHealth(1000000.0F);
            }
         }
      }
      if (gunApc != null && !inTargets(gunApc, targets)) {
         gunApc.setPos(0.5, 400.0, 0.5);
         gunApc.setDeltaMovement(0, 0, 0);
      }
   }

   static int emitFireRow(PrintWriter w, CapturePlayer p, Zombie[] zs, Entity apc, ServerLevel level, String gunId,
      boolean ext, String muzzle, String under, boolean ads, int mag, int cooldownBefore, boolean reloading,
      int spin, int spinAge, long seed, float yaw, float pitch, double px, double py, double pz, int root,
      Entity[] targets, int rowIndex) throws Exception {
      GunType gt = null;
      for (GunType g : GunType.values()) if (g.id.equals(gunId)) gt = g;
      return emitFireCore(w, p, level, gt, ext, muzzle, under, ads, mag, cooldownBefore, reloading, spin, spinAge,
         seed, yaw, pitch, px, py, pz, root, targets, rowIndex, apc);
   }

   static int emitEmptyHandRow(PrintWriter w, CapturePlayer p, long seed, int rowIndex) throws Exception {
      return emitFireCore(w, p, level, null, false, "", "", false, 0, 0, false, 0, 0, seed, 0.0F, 0.0F,
         0.5, 65.0, 0.5, 0, new Entity[0], rowIndex, null);
   }

   static int emitFireCore(PrintWriter w, CapturePlayer p, ServerLevel level, GunType gt, boolean ext, String muzzle,
      String under, boolean ads, int mag, int cooldownBefore, boolean reloading, int spin, int spinAge, long seed,
      float yaw, float pitch, double px, double py, double pz, int root, Entity[] targets, int rowIndex, Entity apc) throws Exception {
      setTime(NOW);
      clearReloading();
      clearSpin();
      clearCooldowns(p);
      p.clearLog();
      packets.clear();
      hurts.clear();
      explosions.clear();
      p.getInventory().clearContent();
      p.getInventory().selected = 0;
      p.setPos(px, py, pz);
      p.setYRot(yaw);
      p.setXRot(pitch);
      p.setDeltaMovement(0, 0, 0);
      ItemStack held;
      GunItem gi = null;
      if (gt != null) {
         held = gunStack(gt, mag, ext, muzzle, under);
         gi = (GunItem)held.getItem();
         p.setItemInHand(InteractionHand.MAIN_HAND, held);
         if (cooldownBefore > 0) p.getCooldowns().addCooldown(held.getItem(), cooldownBefore);
         if (gt == GunType.MINIGUN) putSpin(p, spin, NOW - spinAge);
         if (reloading) putReloading(p, 0, NOW + 100L, gi);
      } else {
         held = ItemStack.EMPTY;
         p.setItemInHand(InteractionHand.MAIN_HAND, held);
      }
      p.getRandom().setSeed(seed);
      parkStrays(targets);
      Entity riding = oracleRiding;
      if (riding != null) field(Entity.class, "vehicle").set(p, riding);
      Vec3 eye = p.getEyePosition();
      Vec3 look = p.getLookAngle();
      // entity encodings
      String ents = "";
      for (int i = 0; i < targets.length; i++) {
         if (i > 0) ents += ";";
         ents += encodeEntity(targets[i]);
      }
      boolean fired;
      if (gt == null) {
         fired = Gunplay.fire(p, p.getMainHandItem(), ads);
      } else {
         fired = Gunplay.fire(p, p.getMainHandItem(), ads);
      }
      int magAfter = held.isEmpty() ? 0 : (held.get(Defense.MAG.get()) == null ? 0 : held.get(Defense.MAG.get()));
      long cdEnd = (gt == null) ? 0 : cooldownEnd(p, held.getItem());
      int spinAfter = Minigun.spin(p.getUUID());
      String pk = String.join("|", packets);
      String hs = encodeHurts(collectEntityIds(targets, apc));
      long nextRand = p.getRandom().nextLong();
      String bar = p.log();
      if (riding != null) field(Entity.class, "vehicle").set(p, null);
      int rootOut = riding == null ? 0 : riding.getId();
      String gunName = gt == null ? "" : gt.id;
      fireRow(w, gunName, ext ? 1 : 0, muzzle, under, ads ? 1 : 0, mag, cooldownBefore, reloading ? 1 : 0,
         spin, spinAge, seed, bitsD(eye.x) + "," + bitsD(eye.y) + "," + bitsD(eye.z),
         bitsD(look.x) + "," + bitsD(look.y) + "," + bitsD(look.z), rootOut, 0, ents,
         fired ? 1 : 0, "", magAfter, cdEnd, spinAfter, pk, hs, us(nextRand), bar);
      return rowIndex + 1;
   }

   static Map<UUID, Long> collectEntityIds(Entity[] targets, Entity apc) {
      Map<UUID, Long> map = new LinkedHashMap<>();
      if (apc != null) map.put(apc.getUUID(), (long)apc.getId());
      if (targets != null) for (Entity e : targets) map.put(e.getUUID(), (long)e.getId());
      return map;
   }

   static void writeReload(ServerLevel level) throws Exception {
      CapturePlayer p = new CapturePlayer(level, 5001L, "Reloader");
      inject(p);
      try (PrintWriter w = open(ORACLE, "fight_gun_reload",
         "gun ext_mag mag creative main1 main2 main3 main4 offhand second_start switch_kind dt online_after msgs_start reloading_start cd_start packets_start msgs_final reloading_final cd_final mag_after stacks_after packets_final")) {
         GunType[] guns = {GunType.PISTOL, GunType.REVOLVER, GunType.SMG, GunType.RAIL, GunType.SHOTGUN, GunType.DMR, GunType.MINIGUN, GunType.GRENADE, GunType.AMR};
         int row = 0;
         for (GunType g : guns) {
            for (boolean ext : new boolean[]{false, true}) {
               int cap = Math.round(g.mag * (ext ? 1.5F : 1.0F));
               int[] mags = {0, Math.max(0, cap - 1), cap, cap + 2};
               for (int mi = 0; mi < mags.length; mi++) {
                  int[] pattern = switch (row % 5) { case 0 -> new int[]{0, 0, 0, 0, 0}; case 1 -> new int[]{1, 0, 0, 0, 0};
                     case 2 -> new int[]{5, 10, 0, 0, 0}; case 3 -> new int[]{100, 0, 0, 0, 0}; default -> new int[]{2, 3, 4, 5, 7}; };
                  boolean creative = row % 11 == 0;
                  boolean second = row % 7 == 0;
                  int switchKind = row % 9 == 3 ? 1 : (row % 9 == 5 ? 2 : (row % 11 == 4 ? 3 : 0));
                  int relTicks = g.reload + (ext ? 6 : 0);
                  long[] dts = {0, relTicks - 1, relTicks, relTicks + 5};
                  long dt = dts[(row / 2) % dts.length];
                  boolean online = row % 13 != 6;
                  row++;
                  if (row > 190) continue;
                  runReloadRow(w, p, level, g, ext, mags[mi], creative, pattern, second, switchKind, dt, online);
               }
            }
         }
         for (int i = 0; i < 60; i++) {
            GunType g = guns[i % guns.length];
            int cap = g.mag;
            boolean ext = i % 2 == 0;
            if (ext) cap = Math.round(g.mag * 1.5F);
            int mag = i % 4 == 0 ? 0 : Math.max(0, cap - 2);
            int[] pattern = switch (i % 6) { case 0 -> new int[]{0,0,0,0,0}; case 1 -> new int[]{3,0,0,0,0}; case 2 -> new int[]{2,4,0,0,0};
               case 3 -> new int[]{1,2,3,4,5}; case 4 -> new int[]{50,0,0,0,0}; default -> new int[]{0,0,0,0,20}; };
            boolean creative = i % 7 == 0;
            boolean second = i % 5 == 0;
            int switchKind = i % 4 == 0 ? 1 : (i % 4 == 1 ? 2 : (i % 4 == 2 ? 3 : 0));
            int relTicks = g.reload + (ext ? 6 : 0);
            long[] dts = {0, 1, relTicks - 1, relTicks, relTicks + 3};
            runReloadRow(w, p, level, g, ext, mag, creative, pattern, second, switchKind, dts[i % dts.length], i % 7 != 6);
         }
      } finally {
         remove(p);
      }
   }

   static void runReloadRow(PrintWriter w, CapturePlayer p, ServerLevel level, GunType g, boolean ext, int mag,
      boolean creative, int[] pattern, boolean secondStart, int switchKind, long dt, boolean onlineAfter) throws Exception {
      setTime(NOW);
      clearReloading();
      clearCooldowns(p);
      p.clearLog();
      packets.clear();
      hurts.clear();
      p.getInventory().clearContent();
      p.getInventory().selected = 4;
      ItemStack gun = gunStack(g, mag, ext, "", "");
      p.setItemInHand(InteractionHand.MAIN_HAND, gun);
      if (creative) p.getAbilities().instabuild = true; else p.getAbilities().instabuild = false;
      Item ammo = g.ammo();
      for (int i = 0; i < 4; i++) {
         if (pattern[i] > 0) p.getInventory().items.set(i, new ItemStack(ammo, pattern[i]));
      }
      if (pattern[4] > 0) p.getInventory().offhand.set(0, new ItemStack(ammo, pattern[4]));
      packets.clear();
      Gunplay.startReload(p);
      String msgsStart = p.log();
      boolean relStart = Gunplay.isReloading(p.getUUID());
      long cdStart = cooldownEnd(p, gun.getItem());
      p.clearLog();
      if (secondStart) Gunplay.startReload(p);
      String msgsSecond = p.log();
      String pkStart = String.join("|", packets);
      p.clearLog();
      int switchKindLocal = switchKind;
      if (switchKindLocal == 1) {
         p.getInventory().selected = 5;
      } else if (switchKindLocal == 2) {
         GunType other = g == GunType.PISTOL ? GunType.REVOLVER : GunType.PISTOL;
         p.setItemInHand(InteractionHand.MAIN_HAND, gunStack(other, 1, false, "", ""));
      } else if (switchKindLocal == 3) {
         p.setItemInHand(InteractionHand.MAIN_HAND, gunStack(g, mag, ext, "", ""));
      }
      if (!onlineAfter) remove(p);
      setTime(NOW + dt);
      field(net.minecraft.world.item.ItemCooldowns.class, "tickCount").setInt(p.getCooldowns(), (int)(NOW + dt));
      packets.clear();
      Gunplay.serverTick(level.getServer());
      if (!onlineAfter) inject(p);
      ItemStack mainStack = p.getInventory().items.get(4);
      int magAfter = mainStack.get(Defense.MAG.get()) == null ? 0 : mainStack.get(Defense.MAG.get());
      long cdFinal = cooldownEnd(p, mainStack.getItem());
      StringBuilder stacks = new StringBuilder();
      for (int i = 0; i < 4; i++) {
         if (i > 0) stacks.append(',');
         ItemStack s = p.getInventory().items.get(i);
         stacks.append(s.getItem() == ammo ? s.getCount() : 0);
      }
      stacks.append(',').append(p.getInventory().offhand.get(0).getItem() == ammo ? p.getInventory().offhand.get(0).getCount() : 0);
      String msgStart = msgsStart + (msgsSecond.isEmpty() ? "" : (msgsStart.isEmpty() ? "" : "|") + msgsSecond);
      line(w, g.id, ext ? 1 : 0, mag, creative ? 1 : 0, pattern[0], pattern[1], pattern[2], pattern[3], pattern[4],
         secondStart ? 1 : 0, switchKind, dt, onlineAfter ? 1 : 0, msgStart, relStart ? 1 : 0, cdStart, pkStart,
         p.log(), Gunplay.isReloading(p.getUUID()) ? 1 : 0, cdFinal, magAfter, stacks.toString(), String.join("|", packets));
      p.getAbilities().instabuild = false;
   }

   static void writeGrenadeThrow(ServerLevel level) throws Exception {
      CapturePlayer p = new CapturePlayer(level, 4001L, "Thrower");
      p.setPos(0.5, 65.0, 0.5);
      p.setDeltaMovement(0, 0, 0);
      p.getAbilities().instabuild = false;
      try (PrintWriter w = open(ORACLE, "fight_throw",
         "kind xrot yrot pitch vel inacc seed eye_y px py pz dx dy dz rng_state")) {
         for (int i = 0; i < 136; i++) {
            long seed = 5000L + i * 7919L;
            float xrot = ((i % 9) - 4) * 7.5F;
            float yrot = ((i % 11) - 5) * 13.25F;
            boolean frag = i % 2 == 0;
            boolean ads = i % 3 == 0;
            float pitchOff = frag ? -6.0f : 0.0f;
            float vel = frag ? 1.1f : 2.3f;
            float inacc = i >= 120 ? 0.0f : (frag ? 1.0f : (ads ? 0.2f : 0.9f));
            p.setXRot(xrot);
            p.setYRot(yrot);
            Entity e;
            if (frag) {
               FragGrenadeEntity g = new FragGrenadeEntity(level, p);
               e = g;
            } else {
               Grenade40Entity g = new Grenade40Entity(level, p);
               e = g;
            }
            field(Entity.class, "random").set(e, new net.minecraft.world.level.levelgen.LegacyRandomSource(seed));
            net.minecraft.world.entity.projectile.ThrowableProjectile tp = (net.minecraft.world.entity.projectile.ThrowableProjectile)e;
            tp.shootFromRotation(p, xrot, yrot, pitchOff, vel, inacc);
            Vec3 dm = e.getDeltaMovement();
            long rngState = ((java.util.concurrent.atomic.AtomicLong)field(net.minecraft.world.level.levelgen.LegacyRandomSource.class, "seed").get(tp.getRandom())).get();
            line(w, frag ? "frag" : "g40", bitsF(xrot), bitsF(yrot), bitsF(pitchOff), bitsF(vel), bitsF(inacc), seed,
               bitsD(p.getEyeY()), bitsD(e.getX()), bitsD(e.getY()), bitsD(e.getZ()),
               bitsD(dm.x), bitsD(dm.y), bitsD(dm.z), us(rngState));
            e.discard();
         }
      }
   }

   static void writeGrenade(ServerLevel level) throws Exception {
      try (PrintWriter w = open(ORACLE, "fight_grenade",
         "kind op in_a in_b in_c out_a out_b out_c det_tick det_x det_y det_z power blocks aux cfg")) {
         // bounce rows
         String[] dirs = {"UP", "DOWN", "NORTH", "SOUTH", "WEST", "EAST"};
         Method onHit = FragGrenadeEntity.class.getDeclaredMethod("onHit", HitResult.class);
         onHit.setAccessible(true);
         for (int i = 0; i < 120; i++) {
            FragGrenadeEntity g = new FragGrenadeEntity(Defense.GRENADE.get(), level);
            double vx = ((i % 11) - 5) * 0.37;
            double vy = ((i % 7) - 3) * 0.29;
            double vz = ((i % 13) - 6) * 0.23;
            Direction dir = Direction.valueOf(dirs[i % dirs.length]);
            g.setDeltaMovement(vx, vy, vz);
            BlockHitResult hit = new BlockHitResult(new Vec3(0.5, 65.5, 0.5), dir, new BlockPos(0, 65, 0), false);
            onHit.invoke(g, hit);
            Vec3 r = g.getDeltaMovement();
            line(w, "bounce", "hit", bitsD(vx), bitsD(vy), bitsD(vz), bitsD(r.x), bitsD(r.y), bitsD(r.z), "", "", "", "", "", "", dir.name(), "");
         }
         // fuse rows: zero movement each tick, both block-damage config values and protected flag
         boolean savedGrenadeConfig = DefConfig.GRENADE_BLOCK_DAMAGE.get();
         try {
            for (int i = 0; i < 32; i++) {
               boolean frag = i % 2 == 0;
               boolean cfg = (i / 2) % 2 == 1;
               boolean prot = (i / 4) % 2 == 1;
               int variant = i / 8;
               DefConfig.GRENADE_BLOCK_DAMAGE.set(cfg);
               Hooks.Protected saved = Hooks.protectedArea;
               Hooks.protectedArea = (lv, bp) -> prot;
               try {
                  double x = 2.5 + variant * 3.1 + i * 0.13;
                  double y = 70.0 + (i % 3) * 0.5;
                  double z = -3.5 + i * 0.19;
                  explosions.clear();
                  if (frag) {
                     FragGrenadeEntity g = new FragGrenadeEntity(Defense.GRENADE.get(), level);
                     g.setPos(x, y, z);
                     level.addFreshEntity(g);
                     int tick = 0;
                     while (tick < 200 && explosions.isEmpty()) {
                        g.setDeltaMovement(0, 0, 0);
                        g.tickCount++;
                        g.tick();
                        tick++;
                        if (g.isRemoved() && explosions.isEmpty()) break;
                     }
                     g.discard();
                     String ex = explosions.isEmpty() ? "" : explosions.get(0);
                     String[] parts = ex.split(",");
                     line(w, "frag", "tick", bitsD(x), bitsD(y), bitsD(z), "", "", "", tick,
                        parts.length > 0 ? parts[0] : "", parts.length > 1 ? parts[1] : "", parts.length > 2 ? parts[2] : "",
                        parts.length > 3 ? parts[3] : "", parts.length > 4 ? parts[4] : "", prot ? "1" : "0", cfg ? "1" : "0");
                  } else {
                     Grenade40Entity g = new Grenade40Entity(Heavy.GRENADE40.get(), level);
                     g.setPos(x, y, z);
                     level.addFreshEntity(g);
                     int tick = 0;
                     while (tick < 200 && explosions.isEmpty()) {
                        g.setDeltaMovement(0, 0, 0);
                        g.tickCount++;
                        g.tick();
                        tick++;
                        if (g.isRemoved() && explosions.isEmpty()) break;
                     }
                     g.discard();
                     String ex = explosions.isEmpty() ? "" : explosions.get(0);
                     String[] parts = ex.split(",");
                     line(w, "g40", "tick", bitsD(x), bitsD(y), bitsD(z), "", "", "", tick,
                        parts.length > 0 ? parts[0] : "", parts.length > 1 ? parts[1] : "", parts.length > 2 ? parts[2] : "",
                        parts.length > 3 ? parts[3] : "", parts.length > 4 ? parts[4] : "", prot ? "1" : "0", cfg ? "1" : "0");
                  }
               } finally {
                  Hooks.protectedArea = saved;
               }
            }
         } finally {
            DefConfig.GRENADE_BLOCK_DAMAGE.set(savedGrenadeConfig);
         }
      }
   }

   static OrbitHook orbitalHook = null;
   interface OrbitHook { int orbit(OrbitalRocketEntity r); }

   static void writeRpg(ServerLevel level) throws Exception {
      Zombie target = spawnZombie(level, 0.5, 200.0, 200.0);
      CapturePlayer owner = new CapturePlayer(level, 3001L, "Owner");
      try (PrintWriter w = open(ORACLE, "fight_rpg",
         "px py pz dx dy dz owner world ticks det_pos det_power det_blocks trace ents cfg_block protected")) {
         boolean savedMissileConfig = DefConfig.MISSILE_BLOCK_DAMAGE.get();
         double[][] launches = {
            {0.5, 120.0, 0.5}, {0.5, 80.0, 0.5}, {-10.5, 90.0, -10.5}, {0.5, -70.0, 0.5},
            {0.5, 130.0, 10.5}, {25.0, 80.0, 0.5}, {0.5, 70.0, 5.5}, {0.5, 200.0, 0.5}
         };
         double[][] dirs = {{0, 0, 1}, {0.2, 0.1, 1}, {1, 0, 0}, {0, 0, -1}, {0, -0.2, 1}, {0, 0.3, 1}, {0.6, -0.1, 0.8}, {-0.3, 0.2, 0.9}};
         int row = 0;
         for (int i = 0; i < 160; i++) {
            int li = i % launches.length;
            int di = (i / 3) % dirs.length;
            double[] pos = launches[li];
            double[] dir = dirs[di];
            double scale = 0.5 + (i % 5) * 0.25;
            Vec3 p0 = new Vec3(pos[0] + (i % 7) * 0.1, pos[1] + (i % 5) * 0.3, pos[2] + (i % 3) * 0.2);
            Vec3 d = new Vec3(dir[0] * scale, dir[1] * scale, dir[2] * scale);
            boolean hitTarget = i % 9 == 4;
            if (hitTarget) {
               double dist = 3.0 + (i % 4) * 1.7;
               pos = new double[]{0.5, 90.0, 0.5};
               p0 = new Vec3(pos[0], pos[1], pos[2]);
               d = new Vec3((i % 5 - 2) * 0.01, 0.0, 1.0);
               placeZombie(target, 0.5, 90.0, 0.5 + dist);
            } else {
               target.setPos(1000.0, 1000.0, 1000.0);
            }
            boolean cfgBlock = (i / 4) % 2 == 0;
            boolean prot = (i / 8) % 2 == 1;
            DefConfig.MISSILE_BLOCK_DAMAGE.set(cfgBlock);
            Hooks.Protected savedProt = Hooks.protectedArea;
            Hooks.protectedArea = (lv, bp) -> prot;
            UUID ownerId = i % 2 == 0 ? owner.getUUID() : null;
            explosions.clear();
            hurts.clear();
            RpgRocketEntity r = new RpgRocketEntity(Defense.RPG_ROCKET.get(), level);
            r.launch(p0, d, ownerId);
            level.addFreshEntity(r);
            StringBuilder trace = new StringBuilder();
            int ticks = 0;
            try {
               for (int t = 1; t <= 200; t++) {
                  r.tick();
                  ticks = t;
                  if (t == 1 || t == 2 || t == 3 || t == 4 || t == 5 || t == 6 || t == 7 || t == 10 || t == 20 || t == 40 || t == 80 || t == 160) {
                     if (trace.length() > 0) trace.append('|');
                     trace.append(t).append(':').append(bitsD(r.getX())).append(':').append(bitsD(r.getY())).append(':').append(bitsD(r.getZ()));
                  }
                  if (r.isRemoved()) break;
               }
            } finally {
               Hooks.protectedArea = savedProt;
            }
            String ex = explosions.isEmpty() ? "" : explosions.get(0);
            String[] parts = ex.split(",");
            boolean det = parts.length >= 5;
            if (trace.length() > 0) trace.append('|');
            trace.append("end:").append(ticks).append(':').append(bitsD(r.getX())).append(':').append(bitsD(r.getY())).append(':').append(bitsD(r.getZ()));
            line(w, bitsD(p0.x), bitsD(p0.y), bitsD(p0.z), bitsD(d.x), bitsD(d.y), bitsD(d.z),
               ownerId == null ? 0 : 1, hitTarget ? 1 : 0, ticks,
               det ? parts[0] + "," + parts[1] + "," + parts[2] : "", det ? parts[3] : "", det ? parts[4] : "", trace.toString(),
               hitTarget ? encodeProjEntity(target) : "", cfgBlock ? 1 : 0, prot ? 1 : 0);
            r.discard();
            row++;
         }
         DefConfig.MISSILE_BLOCK_DAMAGE.set(savedMissileConfig);
         target.discard();
      }
   }

   static void writeTactical(ServerLevel level) throws Exception {
      CapturePlayer owner = new CapturePlayer(level, 3002L, "Owner2");
      try (PrintWriter w = open(ORACLE, "fight_tactical",
         "fx fy fz tx ty tz owner protected ticks det_pos det_power det_blocks trace cfg_block cfg_power")) {
         boolean savedMissileConfig = DefConfig.MISSILE_BLOCK_DAMAGE.get();
         double savedPower = DefConfig.MISSILE_POWER.get();
         int row = 0;
         for (int i = 0; i < 160; i++) {
            double fx, fy, fz, tx, ty, tz;
            boolean high = i % 13 == 12;
            boolean protectedFlag = (i % 4) >= 2;
            boolean cfgBlock = (i % 2) == 0;
            double cfgPower = new double[]{1.0, 6.0, 20.0}[(i / 4) % 3];
            DefConfig.MISSILE_BLOCK_DAMAGE.set(cfgBlock);
            DefConfig.MISSILE_POWER.set(cfgPower);
            float powerF = ((Number)DefConfig.MISSILE_POWER.get()).floatValue();
            if (high) {
               fx = -10.5 + (i % 4);
               fy = 400.0;
               fz = -12.5 + (i % 3);
               tx = 8.5 + (i % 5);
               ty = 410.0;
               tz = 9.5 + (i % 3);
            } else {
               fx = -25.5 + (i % 17) * 1.3;
               fy = 78.0 + (i % 5) * 2.0;
               fz = -28.5 + (i % 13) * 1.1;
               tx = -18.5 + (i * 7 % 25);
               ty = 65.0 + (i % 9) * 3.0;
               tz = -18.5 + (i * 5 % 23);
            }
            UUID ownerId = i % 2 == 0 ? owner.getUUID() : null;
            setTime(1000 + i);
            Hooks.Protected saved = Hooks.protectedArea;
            Hooks.protectedArea = (lv, pos) -> protectedFlag;
            explosions.clear();
            hurts.clear();
            try {
               TacticalMissileEntity m = new TacticalMissileEntity(Defense.MISSILE.get(), level);
               m.launch(new Vec3(fx, fy, fz), new Vec3(tx, ty, tz), ownerId);
               level.addFreshEntity(m);
               StringBuilder trace = new StringBuilder();
               int ticks = 0;
               int maxTicks = 700;
               for (int t = 1; t <= maxTicks; t++) {
                  m.tick();
                  ticks = t;
                  if (t == 1 || t == 2 || t == 5 || t == 10 || t == 20 || t == 40 || t == 60 || t == 100 || t == 200 || t == 400) {
                     if (trace.length() > 0) trace.append('|');
                     trace.append(t).append(':').append(bitsD(m.getX())).append(':').append(bitsD(m.getY())).append(':').append(bitsD(m.getZ()));
                  }
                  if (m.isRemoved()) break;
               }
               String ex = explosions.isEmpty() ? "" : explosions.get(0);
               String[] parts = ex.split(",");
               boolean det = parts.length >= 5;
               if (trace.length() > 0) trace.append('|');
               trace.append("end:").append(ticks).append(':').append(bitsD(m.getX())).append(':').append(bitsD(m.getY())).append(':').append(bitsD(m.getZ()));
               line(w, bitsD(fx), bitsD(fy), bitsD(fz), bitsD(tx), bitsD(ty), bitsD(tz),
                  ownerId == null ? 0 : 1, protectedFlag ? 1 : 0, ticks,
                  det ? parts[0] + "," + parts[1] + "," + parts[2] : "", det ? parts[3] : "", det ? parts[4] : "", trace.toString(),
                  cfgBlock ? 1 : 0, bitsF(powerF));
               m.discard();
            } finally {
               Hooks.protectedArea = saved;
            }
            row++;
         }
         DefConfig.MISSILE_BLOCK_DAMAGE.set(savedMissileConfig);
         DefConfig.MISSILE_POWER.set(savedPower);
      }
   }

   static void writeOrbital(ServerLevel level) throws Exception {
      Zombie burnTarget = spawnZombie(level, 0.5, 70.0, 0.5);
      CapturePlayer orbitPlayer = new CapturePlayer(level, 9001L, "Orbiter");
      inject(orbitPlayer);
      String[] payloads = {"", "indcomplex:recon_satellite", "indcomplex:comms_satellite",
         "indcomplex:gps_satellite", "indcomplex:warhead", "minecraft:stone"};
      try (PrintWriter w = open(ORACLE, "fight_orbital",
         "px py pz seed with_entity ticks orbit_tick end_y trace burn_hurts ents owner_present owner_online payload prev_perk perks_after orbit_message orbited_called packets")) {
         double[] ys = {50.0, 61.0, 64.0, 70.0, 100.0, 200.0, 300.0, 399.5, 400.0, 500.0};
         int total = 90;
         for (int i = 0; i < total; i++) {
            boolean extra = i >= 60;
            double y0 = extra ? 50.0 + (i % 5) * 14.0 : ys[i % ys.length] + (i % 7) * 0.25;
            double x = 0.5 + (i % 5) * 0.1;
            double z = 0.5 + (i % 3) * 0.1;
            boolean withEntity = !extra && i % 6 == 0;
            if (withEntity) placeZombie(burnTarget, x + 0.2, y0 - 1.0, z + 0.2);
            else burnTarget.setPos(1000.0, 1000.0, 1000.0);
            boolean ownerPresent = false;
            boolean ownerOnline = false;
            String payload = "";
            String prevPerk = "";
            if (extra) {
               int k = i - 60;
               int payloadIndex = k % payloads.length;
               int ownerCase = (k / payloads.length) % 5;
               payload = payloads[payloadIndex];
               ownerPresent = ownerCase >= 1;
               ownerOnline = ownerCase == 2 || ownerCase == 3;
               prevPerk = ownerCase == 3 ? "recon" : (ownerCase == 4 ? "gps" : "");
            }
            UUID ownerUuid = null;
            if (ownerPresent) {
               ownerUuid = ownerOnline ? orbitPlayer.getUUID() : UUID.nameUUIDFromBytes("fight-orbit-offline".getBytes());
               Perks.get(level.getServer()).clear(ownerUuid);
               if (!prevPerk.isEmpty()) Perks.get(level.getServer()).add(ownerUuid, prevPerk);
            }
            ItemStack payloadStack = payload.isEmpty() ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(payload)));
            hurts.clear();
            packets.clear();
            orbitPlayer.clearLog();
            String[] hookCalled = {""};
            Hooks.PayloadOrbited savedHook = Hooks.payloadOrbited;
            Hooks.payloadOrbited = (sp, stack) -> hookCalled[0] = "1";
            OrbitalRocketEntity r = new OrbitalRocketEntity(Defense.ROCKET.get(), level);
            r.setPos(x, y0, z);
            r.setup(payloadStack, ownerUuid);
            level.addFreshEntity(r);
            StringBuilder trace = new StringBuilder();
            int ticks = 0;
            int orbitTick = -1;
            String hurtsOut = "";
            try {
               for (int t = 1; t <= 400; t++) {
                  hurts.clear();
                  r.tick();
                  ticks = t;
                  if (!hurts.isEmpty()) {
                     for (String h : hurts) {
                        if (hurtsOut.length() > 0) hurtsOut += "|";
                        hurtsOut += t + ":" + h.substring(h.indexOf(':') + 1);
                     }
                  }
                  if (t == 1 || t == 2 || t == 23 || t == 24 || t == 25 || t == 26 || t == 40 || t == 63 || t == 64 || t == 65 || t == 80 || t == 120 || t == 200) {
                     if (trace.length() > 0) trace.append('|');
                     trace.append(t).append(':').append(bitsD(r.getY())).append(':').append(bitsD(r.getX())).append(':').append(bitsD(r.getZ()));
                  }
                  if (r.isRemoved()) { orbitTick = t; break; }
               }
            } finally {
               Hooks.payloadOrbited = savedHook;
            }
            String perksAfter = "";
            if (ownerPresent) {
               List<String> list = new ArrayList<>(Perks.get(level.getServer()).of(ownerUuid));
               Collections.sort(list);
               perksAfter = String.join("+", list);
            }
            String orbitMessage = ownerPresent && ownerOnline ? orbitPlayer.log() : "";
            String pk = ownerPresent && ownerOnline ? String.join("|", packets) : "";
            int orbitedCalled = ownerPresent && ownerOnline && hookCalled[0].equals("1") ? 1 : 0;
            r.discard();
            line(w, bitsD(x), bitsD(y0), bitsD(z), i, withEntity ? 1 : 0, ticks, orbitTick,
               bitsD(r.getY()), trace.toString(), hurtsOut, withEntity ? encodeProjEntity(burnTarget) : "",
               ownerPresent ? 1 : 0, ownerOnline ? 1 : 0, payload, prevPerk, perksAfter, orbitMessage, orbitedCalled, pk);
         }
      } finally {
         remove(orbitPlayer);
         burnTarget.discard();
      }
   }

   static void writeSam(ServerLevel level) throws Exception {
      Zombie target = spawnZombie(level, 0.5, 80.0, 12.5);
      try (PrintWriter w = open(ORACLE, "fight_sam",
         "px py pz dx dy dz owner target_kind target_id ticks det_pos det_power det_blocks vehicle_damage trace ents cfg_block protected")) {
         boolean savedMissileConfig = DefConfig.MISSILE_BLOCK_DAMAGE.get();
         for (int i = 0; i < 140; i++) {
            boolean hasTarget = i % 3 != 2;
            boolean useVehicle = i % 5 == 3;
            boolean cfgBlock = (i % 2) == 0;
            boolean prot = (i % 3) == 1;
            target.setPos(1000.0, 1000.0, 1000.0);
            target.setDeltaMovement(0, 0, 0);
            Entity localApc = null;
            Entity tgt = null;
            if (hasTarget) {
               if (useVehicle) {
                  localApc = spawnApc(level, 0.5 + ((i % 7) - 3) * 0.6, 80.0 + (i % 5) * 1.2, 15.5 + (i % 4) * 0.4);
                  tgt = localApc;
               } else {
                  target.setPos(0.5 + ((i % 7) - 3) * 0.6, 80.0 + (i % 5) * 1.2, 15.5 + (i % 4) * 0.4);
                  target.setDeltaMovement(0, 0, 0);
                  target.setHealth(1000000.0F);
                  tgt = target;
               }
            }
            double[] pos = {0.5 + (i % 5) * 0.2, 70.0 + (i % 4) * 1.5, 0.5 + (i % 3) * 0.2};
            double ang = (i % 11 - 5) * 0.06;
            Vec3 p0 = new Vec3(pos[0], pos[1], pos[2]);
            Vec3 d = new Vec3(ang, (i % 7 - 3) * 0.03 + 0.1, 1.0);
            UUID ownerId = i % 2 == 0 ? new UUID(0L, 3003L) : null;
            explosions.clear();
            hurts.clear();
            DefConfig.MISSILE_BLOCK_DAMAGE.set(cfgBlock);
            Hooks.Protected savedProt = Hooks.protectedArea;
            Hooks.protectedArea = (lv, bp) -> prot;
            SamMissileEntity m = new SamMissileEntity(net.indcomplex.heavy.Heavy.SAM_MISSILE.get(), level);
            long targetId = tgt == null ? -1 : tgt.getId();
            float healthBefore = 0.0F;
            if (tgt instanceof net.indcomplex.vehicles.VehicleBase vb) {
               try {
                  Method hm = net.indcomplex.vehicles.VehicleBase.class.getMethod("health");
                  healthBefore = ((Number)hm.invoke(vb)).floatValue();
               } catch (Throwable t) { healthBefore = 0.0F; }
            }
            m.launch(p0, d, ownerId, (int)targetId);
            level.addFreshEntity(m);
            StringBuilder trace = new StringBuilder();
            int ticks = 0;
            try {
               for (int t = 1; t <= 240; t++) {
                  m.tick();
                  ticks = t;
                  if (t == 1 || t == 2 || t == 3 || t == 4 || t == 5 || t == 6 || t == 10 || t == 20 || t == 40 || t == 80 || t == 120 || t == 200) {
                     if (trace.length() > 0) trace.append('|');
                     trace.append(t).append(':').append(bitsD(m.getX())).append(':').append(bitsD(m.getY())).append(':').append(bitsD(m.getZ()));
                  }
                  if (m.isRemoved()) break;
               }
            } finally {
               Hooks.protectedArea = savedProt;
            }
            String ex = explosions.isEmpty() ? "" : explosions.get(0);
            String[] parts = ex.split(",");
            boolean det = parts.length >= 5;
            String vd = "";
            if (tgt instanceof net.indcomplex.vehicles.VehicleBase vb) {
               try {
                  Method hm = net.indcomplex.vehicles.VehicleBase.class.getMethod("health");
                  float healthAfter = ((Number)hm.invoke(vb)).floatValue();
                  if (healthAfter < healthBefore) vd = bitsF(SamMissileEntity.AIR_DAMAGE);
               } catch (Throwable t) {
                  vd = "";
               }
            }
            if (trace.length() > 0) trace.append('|');
            trace.append("end:").append(ticks).append(':').append(bitsD(m.getX())).append(':').append(bitsD(m.getY())).append(':').append(bitsD(m.getZ()));
            line(w, bitsD(p0.x), bitsD(p0.y), bitsD(p0.z), bitsD(d.x), bitsD(d.y), bitsD(d.z),
               ownerId == null ? 0 : 1, tgt == null ? 0 : (useVehicle ? 2 : 1), targetId, ticks,
               det ? parts[0] + "," + parts[1] + "," + parts[2] : "", det ? parts[3] : "", det ? parts[4] : "", vd, trace.toString(),
               tgt == null ? "" : encodeProjEntity(tgt), cfgBlock ? 1 : 0, prot ? 1 : 0);
            m.discard();
            if (localApc != null) localApc.discard();
         }
         DefConfig.MISSILE_BLOCK_DAMAGE.set(savedMissileConfig);
         target.discard();
      }
   }

   static void clearProjectiles(ServerLevel level) {
      List<Entity> all = new ArrayList<>();
      for (Entity e : level.getAllEntities()) all.add(e);
      for (Entity e : all) {
         if (e instanceof RpgRocketEntity || e instanceof SamMissileEntity || e instanceof FragGrenadeEntity || e instanceof Grenade40Entity) {
            e.discard();
         }
      }
   }

   static Entity findNewProjectile(ServerLevel level, Class<?> cls) {
      for (Entity e : level.getAllEntities()) {
         if (cls.isInstance(e) && !e.isRemoved()) return e;
      }
      return null;
   }

   static void writeLaunchItems(ServerLevel level) throws Exception {
      CapturePlayer p = new CapturePlayer(level, 8001L, "Launcher");
      try (PrintWriter w = open(ORACLE, "fight_launch_items",
         "kind creative cooldown_before ammo_count lock_state yaw pitch eye look fired message cooldown_end ammo_after lock_after packets spawn_kind spawn_pos spawn_vel")) {
         int row = 0;
         for (int kind = 0; kind < 3; kind++) {
            for (int creative = 0; creative < 2; creative++) {
               for (int cdb : new int[]{0, 1, 60}) {
                  for (int ammo = 0; ammo < 3; ammo++) {
                     int states = kind == 0 ? 3 : (kind == 1 ? 5 : 1);
                     for (int lockState = 0; lockState < states; lockState++) {
                        if (kind == 2 && (ammo == 0 || lockState > 0)) continue;
                        if (kind == 0 && lockState > 0) continue;
                        int count = kind == 2 ? new int[]{1, 5, 16}[ammo] : ammo;
                        if (kind != 2 && ammo == 2 && (lockState > 0)) continue;
                        float yaw = ((row % 7) - 3) * 11.0F;
                        float pitch = ((row % 5) - 2) * 6.0F;
                        row = runLaunchItemRow(w, p, level, kind, creative == 1, cdb, count, lockState, yaw, pitch, row);
                     }
                  }
               }
            }
         }
         System.out.println("ICFIGHTORACLE launch_items rows=" + row);
      }
   }

   static int runLaunchItemRow(PrintWriter w, CapturePlayer p, ServerLevel level, int kind, boolean creative,
      int cooldownBefore, int ammoCount, int lockState, float yaw, float pitch, int row) throws Exception {
      setTime(NOW);
      clearProjectiles(level);
      clearCooldowns(p);
      p.clearLog();
      packets.clear();
      hurts.clear();
      p.getInventory().clearContent();
      p.getInventory().selected = 0;
      p.setPos(0.5, 65.0, 0.5);
      p.setYRot(yaw);
      p.setXRot(pitch);
      p.setDeltaMovement(0, 0, 0);
      p.getAbilities().instabuild = creative;
      p.setGameMode(creative ? net.minecraft.world.level.GameType.CREATIVE : net.minecraft.world.level.GameType.SURVIVAL);
      Map<UUID, Object> locks = (Map<UUID, Object>)field(Sam.class, "LOCKS").get(null);
      Map<UUID, Object> shown = (Map<UUID, Object>)field(Sam.class, "SHOWN").get(null);
      locks.clear();
      shown.clear();
      int prevTarget = 0;
      int prevTicks = 0;
      boolean prevShown = false;
      if (kind == 0) {
         ItemStack stack = new ItemStack(DefItems.RPG_LAUNCHER.get());
         p.setItemInHand(InteractionHand.MAIN_HAND, stack);
         if (ammoCount > 0) p.getInventory().items.set(1, new ItemStack(DefItems.RPG_ROCKET.get(), ammoCount));
         if (cooldownBefore > 0) p.getCooldowns().addCooldown(stack.getItem(), cooldownBefore);
      } else if (kind == 1) {
         ItemStack stack = new ItemStack(DefItems.SAM_LAUNCHER.get());
         p.setItemInHand(InteractionHand.MAIN_HAND, stack);
         if (ammoCount > 0) p.getInventory().items.set(1, new ItemStack(DefItems.ITEMS.get("manpads_missile").get(), ammoCount));
         if (cooldownBefore > 0) p.getCooldowns().addCooldown(stack.getItem(), cooldownBefore);
         if (lockState == 1) { prevTicks = 10; prevShown = true; prevTarget = 4242; }
         else if (lockState == 2) { prevTicks = 30; prevShown = true; prevTarget = 4242; }
         else if (lockState == 3) { prevTicks = 30; prevShown = false; prevTarget = 4242; }
         else if (lockState == 4) { prevTicks = 29; prevShown = true; prevTarget = 4242; }
         if (prevTarget != 0) locks.put(p.getUUID(), new Sam.Lock(prevTarget, prevTicks));
         if (prevShown) shown.put(p.getUUID(), true);
      } else {
         ItemStack stack = new ItemStack(DefItems.FRAG_GRENADE.get(), ammoCount);
         p.setItemInHand(InteractionHand.MAIN_HAND, stack);
         if (cooldownBefore > 0) p.getCooldowns().addCooldown(stack.getItem(), cooldownBefore);
      }
      Item held = p.getMainHandItem().getItem();
      Vec3 eye = p.getEyePosition();
      Vec3 look = p.getLookAngle();
      boolean fired = false;
      if (kind == 0) {
         fired = ((RpgLauncherItem)held).fire(p, p.getMainHandItem());
      } else if (kind == 1) {
         fired = ((SamLauncherItem)held).fire(p, p.getMainHandItem());
      } else {
         var res = ((FragGrenadeItem)held).use(level, p, InteractionHand.MAIN_HAND);
         fired = res.getResult().consumesAction();
      }
      String msg = p.log();
      long cdEnd = cooldownEnd(p, held);
      int ammoAfter;
      if (kind == 0) {
         ItemStack s = p.getInventory().items.get(1);
         ammoAfter = s.getItem() == DefItems.RPG_ROCKET.get() ? s.getCount() : 0;
      } else if (kind == 1) {
         ItemStack s = p.getInventory().items.get(1);
         ammoAfter = s.getItem() == DefItems.ITEMS.get("manpads_missile").get() ? s.getCount() : 0;
      } else {
         ItemStack s = p.getInventory().items.get(0);
         ammoAfter = s.getItem() == DefItems.FRAG_GRENADE.get() ? s.getCount() : 0;
      }
      String lockAfter = "none";
      if (locks.containsKey(p.getUUID())) {
         Sam.Lock l = (Sam.Lock)locks.get(p.getUUID());
         lockAfter = l.target() + ":" + l.ticks();
      } else if (kind == 2) {
         lockAfter = "";
      }
      String spawnKind = "";
      String spawnPos = "";
      String spawnVel = "";
      String cls = kind == 0 ? "rpg" : (kind == 1 ? "sam" : "frag");
      Entity spawned = null;
      if (kind == 0) spawned = findNewProjectile(level, RpgRocketEntity.class);
      else if (kind == 1) spawned = findNewProjectile(level, SamMissileEntity.class);
      else spawned = findNewProjectile(level, FragGrenadeEntity.class);
      if (spawned != null) {
         spawnKind = cls;
         spawnPos = bitsD(spawned.getX()) + "," + bitsD(spawned.getY()) + "," + bitsD(spawned.getZ());
         Vec3 dm = spawned.getDeltaMovement();
         if (kind != 2) spawnVel = bitsD(dm.x) + "," + bitsD(dm.y) + "," + bitsD(dm.z);
      }
      line(w, cls, creative ? 1 : 0, cooldownBefore, ammoCount, lockState,
         bitsF(yaw), bitsF(pitch),
         bitsD(eye.x) + "," + bitsD(eye.y) + "," + bitsD(eye.z),
         bitsD(look.x) + "," + bitsD(look.y) + "," + bitsD(look.z),
         fired ? 1 : 0, msg, cdEnd, ammoAfter, lockAfter, String.join("|", packets),
         spawnKind, spawnPos, spawnVel);
      p.getAbilities().instabuild = false;
      p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
      clearProjectiles(level);
      return row + 1;
   }

   static String encodeSamTarget(Entity e) throws Exception {
      AABB bb = e.getBoundingBox();
      boolean aircraft = (e instanceof net.indcomplex.vehicles.Helicopter || e instanceof net.indcomplex.vehicles.Fighter) && e.isAlive() && !e.onGround();
      return e.getId() + "," + bitsD(bb.minX) + "," + bitsD(bb.minY) + "," + bitsD(bb.minZ) + ","
         + bitsD(bb.maxX) + "," + bitsD(bb.maxY) + "," + bitsD(bb.maxZ) + "," + (aircraft ? 1 : 0);
   }

   static void writeSamLock(ServerLevel level) throws Exception {
      CapturePlayer p = new CapturePlayer(level, 8002L, "SamLock");
      EntityType<?> heliType = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "attack_helicopter"));
      Method samTick = Sam.class.getDeclaredMethod("tick", ServerPlayer.class);
      samTick.setAccessible(true);
      for (int cz = 8; cz <= 30; cz++) for (int cx = -1; cx <= 1; cx++) level.getChunk(cx, cz);
      try (PrintWriter w = open(ORACLE, "fight_sam_lock",
         "yaw pitch eye look root prev_target prev_ticks prev_shown ents packet_target packet_prog packet_count lock_present lock_target lock_ticks locked")) {
         Map<UUID, Object> locks = (Map<UUID, Object>)field(Sam.class, "LOCKS").get(null);
         Map<UUID, Object> shown = (Map<UUID, Object>)field(Sam.class, "SHOWN").get(null);
         for (int i = 0; i < 120; i++) {
            setTime(NOW);
            clearProjectiles(level);
            clearCooldowns(p);
            p.clearLog();
            packets.clear();
            p.getInventory().clearContent();
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(DefItems.SAM_LAUNCHER.get()));
            boolean ownRoot = i >= 96 && i < 104;
            boolean farRow = i >= 104;
            double baseZ = farRow ? 150.5 : 0.5;
            p.setPos(0.5, 65.0, baseZ);
            p.tickCount = 0;
            float yaw = 0.0F;
            float pitch = 0.0F;
            locks.clear();
            shown.clear();
            int prevTarget = 0;
            int prevTicks = 0;
            boolean prevShown = false;
            if (i < 96) {
               if (i % 4 == 1) { prevTarget = 7777; prevTicks = 28; prevShown = true; }
               if (i % 8 == 2) { prevTarget = 7777; prevTicks = 28; prevShown = true; }
               if (i % 8 == 3) { prevTarget = 7777; prevTicks = 30; prevShown = false; }
            }
            if (prevTarget != 0) locks.put(p.getUUID(), new Sam.Lock(prevTarget, prevTicks));
            if (prevShown) shown.put(p.getUUID(), true);
            List<Entity> aircraft = new ArrayList<>();
            int scenario = i % 12;
            if (ownRoot) {
               aircraft.add(spawnHeli(level, heliType, -2.5, 65.0, 15.5, false));
               if (i % 2 == 1) aircraft.add(spawnHeli(level, heliType, 1.5, 65.0, 15.5, false));
               field(Entity.class, "vehicle").set(p, aircraft.get(0));
            } else if (farRow) {
               double[] offsets = {250.0, 255.0, 258.0, 259.5, 260.5, 261.0, 265.0, 300.0, 400.0, 249.0, 259.9, 260.2, 250.5, 254.0, 262.0, 280.0};
               aircraft.add(spawnHeli(level, heliType, 0.5, 65.0, baseZ + offsets[(i - 104) % offsets.length], false));
            } else {
               switch (scenario) {
                  case 0 -> {}
                  case 1 -> { aircraft.add(spawnHeli(level, heliType, 0.5, 65.0, 15.5, false)); }
                  case 2 -> { aircraft.add(spawnHeli(level, heliType, 6.5, 65.0, 15.5, false)); }
                  case 3 -> { aircraft.add(spawnHeli(level, heliType, 0.5, 65.0, 5.5, false)); }
                  case 4 -> { aircraft.add(spawnHeli(level, heliType, 0.5, 65.0, 9.5, false)); }
                  case 5 -> { aircraft.add(spawnHeli(level, heliType, 0.5, 65.0, 11.5, false)); }
                  case 6 -> { aircraft.add(spawnHeli(level, heliType, 0.5, 65.0, 15.5, true)); }
                  case 7 -> { aircraft.add(spawnHeli(level, heliType, -5.5, 65.0, 15.5, false)); aircraft.add(spawnHeli(level, heliType, 2.5, 65.0, 13.5, false)); }
                  case 8 -> { aircraft.add(spawnHeli(level, heliType, 0.5, 65.0, 25.0, false)); }
                  case 9 -> { aircraft.add(spawnHeli(level, heliType, 0.5, 65.0, 18.5, false)); }
                  case 10 -> { aircraft.add(spawnHeli(level, heliType, 0.5, 60.0, 15.5, false)); }
                  default -> { aircraft.add(spawnHeli(level, heliType, 0.5, 75.0, 15.5, false)); }
               }
               if (prevTarget == 7777 && !aircraft.isEmpty()) {
                  prevTarget = aircraft.get(0).getId();
                  locks.clear();
                  shown.clear();
                  locks.put(p.getUUID(), new Sam.Lock(prevTarget, prevTicks));
                  if (prevShown) shown.put(p.getUUID(), true);
               }
               if (i % 5 == 0 && scenario != 0) yaw = (i % 9 - 4) * 1.5F;
               if (i % 7 == 0 && scenario != 0) pitch = ((i % 5) - 2) * 1.2F;
            }
            p.setYRot(yaw);
            p.setXRot(pitch);
            Vec3 eye = p.getEyePosition();
            Vec3 look = p.getLookAngle();
            String ents = "";
            for (int k = 0; k < aircraft.size(); k++) {
               if (k > 0) ents += ";";
               ents += encodeSamTarget(aircraft.get(k));
            }
            int rootOut = p.getRootVehicle() == p ? 0 : p.getRootVehicle().getId();
            packets.clear();
            samTick.invoke(null, p);
            Sam.Lock lock = Sam.lockOf(p);
            int pt = 0;
            int pp = 0;
            int pc = 0;
            for (String pk : packets) {
               if (pk.startsWith("SamState:")) {
                  String[] f = pk.substring("SamState:".length()).split(",");
                  pt = Integer.parseInt(f[0]);
                  pp = Integer.parseInt(f[1]);
                  pc++;
               }
            }
            line(w, bitsF(yaw), bitsF(pitch),
               bitsD(eye.x) + "," + bitsD(eye.y) + "," + bitsD(eye.z),
               bitsD(look.x) + "," + bitsD(look.y) + "," + bitsD(look.z),
               rootOut, prevTarget, prevTicks, prevShown ? 1 : 0, ents,
               pt, pp, pc,
               lock == null ? 0 : 1, lock == null ? 0 : lock.target(), lock == null ? 0 : lock.ticks(),
               lock != null && lock.locked() ? 1 : 0);
            field(Entity.class, "vehicle").set(p, null);
            for (Entity e : aircraft) e.discard();
         }
      }
   }

   static Entity spawnHeli(ServerLevel level, EntityType<?> type, double x, double y, double z, boolean onGround) {
      Entity e = type.create(level);
      e.setPos(x, y, z);
      e.setOnGround(onGround);
      e.setDeltaMovement(0, 0, 0);
      level.addFreshEntity(e);
      return e;
   }


   static void clearMobs(ServerLevel level) {
      List<Entity> all = new ArrayList<>();
      for (Entity e : level.getAllEntities()) all.add(e);
      for (Entity e : all) {
         if (e instanceof Zombie || e instanceof ProbeApc || e instanceof net.indcomplex.vehicles.VehicleBase) e.discard();
      }
   }

   static void buildWaterPool(ServerLevel level) {
      BlockState water = Blocks.WATER.defaultBlockState();
      for (int cx = 2; cx <= 2; cx++) for (int cz = 2; cz <= 2; cz++) level.getChunk(cx, cz);
      for (int x = 35; x <= 45; x++) {
         for (int z = 35; z <= 45; z++) {
            for (int y = 50; y <= 89; y++) level.setBlock(new BlockPos(x, y, z), water, 2);
         }
      }
   }

   static void writeGrenadeFlight(ServerLevel level) throws Exception {
      clearProjectiles(level);
      clearMobs(level);
      buildWaterPool(level);
      try (PrintWriter w = open(ORACLE, "fight_grenade_flight",
         "kind px py pz dx dy dz water cfg protected ticks det_tick det_pos det_power det_blocks trace")) {
         double[][] fragShots = {
            {0.5,67.0,0.5, 0.45,0.35,0.9}, {0.5,67.0,0.5, 0.2,0.55,1.4},
            {0.5,66.5,0.5, -0.35,0.2,1.1}, {0.5,68.0,0.5, 0.7,-0.2,1.8},
            {0.5,66.5,0.5, 0.0,0.0,0.9}, {0.5,65.8,0.5, 0.1,0.05,0.6},
            {0.5,70.0,10.5, 0.1,0.25,2.0}, {0.5,70.0,10.5, 0.3,0.1,1.6},
            {0.5,66.2,0.5, 0.25,0.12,0.75}, {0.5,66.2,0.5, -0.4,0.3,0.65},
            {0.5,69.0,0.5, 0.55,-0.25,1.2}, {0.5,69.0,0.5, -0.15,0.4,0.8},
            {0.5,66.0,0.5, 0.6,0.1,0.5}, {0.5,66.0,0.5, -0.25,0.18,1.5},
            {0.5,72.0,5.5, 0.15,0.2,1.1}, {0.5,72.0,5.5, -0.2,-0.1,0.7},
            {40.5,75.0,40.5, 0.05,0.0,0.1}, {40.5,75.0,40.5, -0.05,0.02,0.05},
            {40.5,75.0,40.5, 0.1,0.03,-0.08}, {40.5,75.0,40.5, 0.0,-0.02,0.0},
            {0.5,67.0,0.5, 0.9,0.6,1.6}, {0.5,67.0,0.5, -0.7,0.45,0.5},
            {0.5,70.0,17.0, 0.0,0.1,1.0}, {0.5,67.0,0.5, 0.3,-0.4,1.0}
         };
         double[][] g40Shots = {
            {0.5,66.5,0.5, 0.2,0.0,0.8}, {0.5,66.5,0.5, -0.3,0.1,0.6},
            {0.5,70.0,0.5, 0.4,-0.3,1.2}, {0.5,66.0,0.5, 0.0,0.05,0.5},
            {0.5,66.5,0.5, 0.5,0.2,1.0}, {0.5,66.5,0.5, -0.1,0.3,0.9},
            {0.5,120.0,0.5, 0.0,1.2,0.0}, {0.5,120.0,0.5, 0.3,0.8,0.4},
            {0.5,70.0,10.5, 0.1,0.2,2.0}, {0.5,70.0,10.5, 0.2,0.0,1.5},
            {40.5,75.0,40.5, 0.05,0.0,0.02}, {40.5,75.0,40.5, 0.0,0.03,-0.05},
            {40.5,75.0,40.5, 0.08,-0.02,0.04}, {40.5,75.0,40.5, 0.0,0.01,0.0},
            {0.5,67.0,0.5, 0.0,0.0,0.0}, {0.5,67.0,0.5, 0.35,0.25,0.55}
         };
         boolean savedCfg = DefConfig.GRENADE_BLOCK_DAMAGE.get();
         int rowIndex = 0;
         try {
            for (int group = 0; group < 2; group++) {
               double[][] shots = group == 0 ? fragShots : g40Shots;
               for (int i = 0; i < shots.length; i++) {
                  double[] s = shots[i];
                  boolean water = s[0] > 30.0;
                  boolean cfg = ((rowIndex / 2) % 2) == 1;
                  boolean prot = (rowIndex % 2) == 1;
                  DefConfig.GRENADE_BLOCK_DAMAGE.set(cfg);
                  Hooks.Protected savedProt = Hooks.protectedArea;
                  Hooks.protectedArea = (lv, bp) -> prot;
                  try {
                     clearProjectiles(level);
                     explosions.clear();
                     Entity g;
                     if (group == 0) {
                        FragGrenadeEntity f = new FragGrenadeEntity(Defense.GRENADE.get(), level);
                        g = f;
                     } else {
                        Grenade40Entity f = new Grenade40Entity(Heavy.GRENADE40.get(), level);
                        g = f;
                     }
                     g.setPos(s[0], s[1], s[2]);
                     g.setDeltaMovement(s[3], s[4], s[5]);
                     level.addFreshEntity(g);
                     StringBuilder trace = new StringBuilder();
                     int ticks = 0;
                     int detTick = 0;
                     String detPos = "";
                     String detPower = "";
                     String detBlocks = "";
                     for (int t = 1; t <= 200; t++) {
                        explosions.clear();
                        g.tickCount++;
                        g.tick();
                        ticks = t;
                        if (trace.length() > 0) trace.append('|');
                        Vec3 dm = g.getDeltaMovement();
                        trace.append(t).append(':').append(bitsD(g.getX())).append(':').append(bitsD(g.getY())).append(':')
                           .append(bitsD(g.getZ())).append(':').append(bitsD(dm.x)).append(':').append(bitsD(dm.y)).append(':').append(bitsD(dm.z));
                        if (!explosions.isEmpty()) {
                           String ex = explosions.get(0);
                           String[] parts = ex.split(",");
                           detTick = t;
                           detPos = parts[0] + "," + parts[1] + "," + parts[2];
                           detPower = parts[3];
                           detBlocks = parts[4];
                           break;
                        }
                        if (g.isRemoved()) break;
                     }
                     g.discard();
                     line(w, group == 0 ? "frag" : "g40",
                        bitsD(s[0]), bitsD(s[1]), bitsD(s[2]), bitsD(s[3]), bitsD(s[4]), bitsD(s[5]),
                        water ? 1 : 0, cfg ? 1 : 0, prot ? 1 : 0, ticks, detTick, detPos, detPower, detBlocks, trace.toString());
                     rowIndex++;
                  } finally {
                     Hooks.protectedArea = savedProt;
                  }
               }
            }
         } finally {
            DefConfig.GRENADE_BLOCK_DAMAGE.set(savedCfg);
         }
      }
   }

   static void writeDmg(ServerLevel level) throws Exception {
      clearProjectiles(level);
      clearMobs(level);
      Zombie zombie = spawnZombie(level, 0.5, 65.0, 0.5);
      EntityType<?> heliType = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "attack_helicopter"));
      // raw damage rows
      try (PrintWriter w = open(ORACLE, "fight_dmg_raw",
         "radius cx cy cz ex ey ez seen raw")) {
         double[] radii = {1.5, 2.4, 2.6, 3.6, 6.0, 0.5};
         for (int i = 0; i < 120; i++) {
            double radius = radii[i % radii.length];
            double cx = 0.5 + (i % 5) * 0.7;
            double cy = 66.0 + (i % 3) * 0.4;
            double cz = 0.5 + (i % 4) * 0.6;
            double ex = cx + ((i % 11) - 5) * 0.6;
            double ey = 65.0 + (i % 7) * 0.25;
            double ez = cz + ((i % 13) - 6) * 0.5;
            if (i % 8 == 0) { cx = 0.5; cy = 70.0; cz = 18.5; ex = 0.5; ey = 70.0; ez = 25.0; }
            placeZombie(zombie, ex, ey, ez);
            Explosion exObj = new Explosion(level, null, cx, cy, cz, (float)radius, false, Explosion.BlockInteraction.KEEP);
            Vec3 center = exObj.center();
            float seen = Explosion.getSeenPercent(center, zombie);
            float raw = Dmg.raw(exObj, zombie);
            line(w, bitsF((float)radius), bitsD(center.x), bitsD(center.y), bitsD(center.z),
               bitsD(zombie.getX()), bitsD(zombie.getY()), bitsD(zombie.getZ()), bitsF(seen), bitsF(raw));
         }
         for (int i = 0; i < 8; i++) {
            double cx = 0.5 + (i % 3) * 0.4;
            double cz = 18.5;
            double radius = 3.0 + (i % 2) * 0.7;
            double ex = cx + ((i % 5) - 2) * 0.1;
            double ey = 65.0 + (i % 2) * 0.6;
            double ez = 21.5 + (i % 3) * 0.4;
            placeZombie(zombie, ex, ey, ez);
            Explosion exObj = new Explosion(level, null, cx, 66.0, cz, (float)radius, false, Explosion.BlockInteraction.KEEP);
            Vec3 center = exObj.center();
            float seen = Explosion.getSeenPercent(center, zombie);
            float raw = Dmg.raw(exObj, zombie);
            line(w, bitsF((float)radius), bitsD(center.x), bitsD(center.y), bitsD(center.z),
               bitsD(zombie.getX()), bitsD(zombie.getY()), bitsD(zombie.getZ()), bitsF(seen), bitsF(raw));
         }
      }
      zombie.setPos(0.5, 65.0, 0.5);
      // nearest rows including multipart heli/root/part
      try (PrintWriter w = open(ORACLE, "fight_dmg_nearest",
         "kind vanilla root_differs root_raw parts_raw skip_index nearest")) {
         for (int i = 0; i < 30; i++) {
            placeZombie(zombie, 0.5 + (i % 5) * 0.6, 65.0, 5.5 + (i % 4) * 1.2);
            Explosion exObj = new Explosion(level, null, 0.5, 66.0, 0.5, (float)(1.2 + (i % 4) * 0.7), false, Explosion.BlockInteraction.KEEP);
            float vanilla = (i % 4) * 2.0F;
            float nearest = Dmg.nearest(exObj, zombie, vanilla);
            line(w, "plain", bitsF(vanilla), 0, bitsF(0.0F), "", -1, bitsF(nearest));
         }
         Entity heli = spawnHeli(level, heliType, 0.5, 65.0, 10.5, false);
         for (int i = 0; i < 40; i++) {
            Explosion exObj = new Explosion(level, null, 0.5 + (i % 3) * 0.5, 66.0, 5.5, (float)(1.5 + (i % 5) * 0.9), false, Explosion.BlockInteraction.KEEP);
            float vanilla = (i % 3) * 1.5F;
            if (i < 20) {
               float nearest = Dmg.nearest(exObj, heli, vanilla);
               Entity root = Dmg.root(heli);
               float rootRaw = Dmg.raw(exObj, root);
               StringBuilder partsRaw = new StringBuilder();
               PartEntity<?>[] parts = null;
               if (root instanceof net.indcomplex.vehicles.VehicleBase vb) parts = vb.isMultipartEntity() ? vb.getParts() : null;
               if (parts != null) {
                  for (int k = 0; k < parts.length; k++) {
                     if (k > 0) partsRaw.append(',');
                     partsRaw.append(parts[k] == null ? bitsF(0.0F) : bitsF(Dmg.raw(exObj, parts[k])));
                  }
               }
               line(w, "root", bitsF(vanilla), 0, bitsF(rootRaw), partsRaw.toString(), -1, bitsF(nearest));
            } else {
               PartEntity<?>[] parts = null;
               if (heli instanceof net.indcomplex.vehicles.VehicleBase vbh) parts = vbh.isMultipartEntity() ? vbh.getParts() : null;
               int idx = (i - 20) % (parts == null ? 1 : parts.length);
               Entity part = parts == null ? heli : parts[idx];
               float nearest = Dmg.nearest(exObj, part, vanilla);
               Entity root = Dmg.root(part);
               boolean rootDiff = root != part;
               float rootRaw = Dmg.raw(exObj, root);
               StringBuilder partsRaw = new StringBuilder();
               PartEntity<?>[] rparts = null;
               if (root instanceof net.indcomplex.vehicles.VehicleBase vbr) rparts = vbr.isMultipartEntity() ? vbr.getParts() : null;
               if (rparts != null) {
                  for (int k = 0; k < rparts.length; k++) {
                     if (k > 0) partsRaw.append(',');
                     partsRaw.append(rparts[k] == null ? bitsF(0.0F) : bitsF(Dmg.raw(exObj, rparts[k])));
                  }
               }
               line(w, "part", bitsF(vanilla), rootDiff ? 1 : 0, bitsF(rootRaw), partsRaw.toString(),
                  parts == null ? -1 : idx, bitsF(nearest));
            }
         }
         heli.discard();
      }
      // entity damage amount rows
      Entity apc = spawnApc(level, 0.5, 65.0, 4.5);
      CapturePlayer targetPlayer = new CapturePlayer(level, 9101L, "DmgTarget");
      targetPlayer.setPos(0.5, 65.0, 6.5);
      try (PrintWriter w = open(ORACLE, "fight_dmg_amount",
         "vanilla nearest is_vehicle player_fired is_shooter amount")) {
         Entity[] targets = {zombie, apc, targetPlayer};
         for (int i = 0; i < 90; i++) {
            Entity target = targets[i % targets.length];
            int shooterMode = (i / 3) % 4; // 0 null, 1 target, 2 targetPlayer, 3 zombie
            Entity shooter = shooterMode == 0 ? null : (shooterMode == 1 ? target : (shooterMode == 2 ? targetPlayer : zombie));
            Explosion exObj = new Explosion(level, null, 0.5, 66.0, 0.5, (float)(1.5 + (i % 5) * 0.7), false, Explosion.BlockInteraction.KEEP);
            ExplosionDamageCalculator calc = Dmg.calc(null, shooter);
            float vanilla = new ExplosionDamageCalculator().getEntityDamageAmount(exObj, target);
            float nearest = Dmg.nearest(exObj, target, vanilla);
            float amount = calc.getEntityDamageAmount(exObj, target);
            boolean playerFired = shooter instanceof net.minecraft.world.entity.player.Player;
            boolean isShooter = shooter == target;
            line(w, bitsF(vanilla), bitsF(nearest), Dmg.isVehicle(target) ? 1 : 0, playerFired ? 1 : 0,
               isShooter ? 1 : 0, bitsF(amount));
         }
      }
      // once per vehicle root rows
      Entity apc2 = spawnApc(level, 0.5, 65.0, 7.5);
      Entity heli2 = spawnHeli(level, heliType, 0.5, 65.0, 11.5, false);
      PartEntity<?>[] hparts = null;
      if (heli2 instanceof net.indcomplex.vehicles.VehicleBase vbh2) hparts = vbh2.isMultipartEntity() ? vbh2.getParts() : null;
      try (PrintWriter w = open(ORACLE, "fight_dmg_once", "seq should")) {
         for (int i = 0; i < 24; i++) {
            List<String> seq = new ArrayList<>();
            List<Entity> ents = new ArrayList<>();
            int n = 2 + (i % 5);
            for (int k = 0; k < n; k++) {
               int pick = (i + k * 3) % 7;
               if (pick == 0) { seq.add("z0"); ents.add(zombie); }
               else if (pick == 1) { seq.add("z1"); ents.add(targetPlayer); }
               else if (pick == 2) { seq.add("a0"); ents.add(apc); }
               else if (pick == 3) { seq.add("a1"); ents.add(apc2); }
               else if (pick == 4) { seq.add("h0"); ents.add(heli2); }
               else if (pick == 5 && hparts != null && hparts.length > 0) { seq.add("hp0"); ents.add(hparts[0]); }
               else if (pick == 6 && hparts != null && hparts.length > 1) { seq.add("hp1"); ents.add(hparts[1]); }
               else { seq.add("z0"); ents.add(zombie); }
            }
            Explosion exObj = new Explosion(level, null, 0.5, 66.0, 0.5, 4.0F, false, Explosion.BlockInteraction.KEEP);
            ExplosionDamageCalculator calc = Dmg.calc(null, null);
            StringBuilder should = new StringBuilder();
            for (int k = 0; k < ents.size(); k++) {
               if (k > 0) should.append(';');
               should.append(calc.shouldDamageEntity(exObj, ents.get(k)) ? "1" : "0");
            }
            line(w, String.join(";", seq), should.toString());
         }
      }
      heli2.discard();
      apc.discard();
      apc2.discard();
      zombie.discard();
   }

   /** The block a blast test has at a place: 0 one kind everywhere, 1 a floor under air, 2 a mix, 3 a wall. */
   static net.minecraft.world.level.block.Block blastBlock(int field, int x, int y, int z) {
      net.minecraft.world.level.block.Block[] kinds = {Blocks.DIRT, Blocks.STONE, Blocks.OBSIDIAN, Blocks.GLASS, Blocks.AIR, Blocks.OAK_PLANKS, Blocks.WATER, Blocks.AIR};
      int shape = field % 4;
      if (shape == 0) return kinds[field / 4 % 4];
      if (shape == 1) return y < 0 ? kinds[field / 4 % 4] : Blocks.AIR;
      if (shape == 2) return kinds[(int)(((x + 64) * 31L + (y + 64) * 17L * (field + 3) + (z + 64) * 7L * ((x + 64) % 5 + 1)) % 8)];
      return x == 2 && y < 3 && (z + 64) % 4 != 0 ? Blocks.STONE : Blocks.AIR;
   }

   static void writeBlast(ServerLevel level) throws Exception {
      try (PrintWriter w = open(FIGHT, "resistance", "block bits")) {
         for (var b : BuiltInRegistries.BLOCK) {
            var id = BuiltInRegistries.BLOCK.getKey(b);
            float hard = b.defaultBlockState().getDestroySpeed(level, BlockPos.ZERO);
            if (id.getNamespace().equals("minecraft") && !b.defaultBlockState().isAir() && b.getExplosionResistance() != hard) line(w, id.getPath(), bitsF(b.getExplosionResistance()));
         }
      }
      clearMobs(level);
      BlockPos mid = new BlockPos(8, 160, 8);
      Zombie zombie = spawnZombie(level, 0.5, 65.0, 0.5);
      try (PrintWriter w = open(ORACLE, "fight_blast", "field radius cx cy cz seed count sum squares ex ey ez seen dvx dvy dvz")) {
         float[] radii = {2.4F, 2.6F, 3.6F, 5.0F};
         for (int n = 0; n < 48; n++) {
            int field = n % 16;
            for (int x = -9; x <= 9; x++) for (int y = -9; y <= 9; y++) for (int z = -9; z <= 9; z++)
               level.setBlock(mid.offset(x, y, z), blastBlock(field, x, y, z).defaultBlockState(), 2 | 16);
            float radius = radii[n / 4 % 4];
            double cx = (n % 5) * 0.2, cy = 0.1 + (n % 3) * 0.4, cz = (n % 7) * 0.13;
            double ex = 3.4 + (n % 3) * 0.3, ey = (n % 4) * 0.5, ez = (n % 5) * 0.4 - 0.7;
            placeZombie(zombie, mid.getX() + ex, mid.getY() + ey, mid.getZ() + ez);
            zombie.setDeltaMovement(Vec3.ZERO);
            long seed = 1000L + n * 77L;
            Explosion e = new Explosion(level, null, mid.getX() + cx, mid.getY() + cy, mid.getZ() + cz, radius, false, Explosion.BlockInteraction.DESTROY);
            float seen = Explosion.getSeenPercent(e.center(), zombie);
            level.random.setSeed(seed);
            zombie.setInvulnerable(true);
            e.explode();
            long count = 0, sum = 0, squares = 0;
            for (BlockPos p : e.getToBlow()) {
               long k = (p.getX() - mid.getX() + 32) * 4096L + (p.getY() - mid.getY() + 32) * 64L + (p.getZ() - mid.getZ() + 32);
               count++; sum += k; squares += k * k;
            }
            Vec3 v = zombie.getDeltaMovement();
            line(w, field, bitsF(radius), bitsD(cx), bitsD(cy), bitsD(cz), seed, count, sum, squares, bitsD(ex), bitsD(ey), bitsD(ez), bitsF(seen), bitsD(v.x), bitsD(v.y), bitsD(v.z));
         }
      }
      zombie.discard();
      for (int x = -9; x <= 9; x++) for (int y = -9; y <= 9; y++) for (int z = -9; z <= 9; z++) level.setBlock(mid.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2 | 16);
   }

   static void writeDmgMisc(ServerLevel level) throws Exception {
      Entity zombie = spawnZombie(level, 0.5, 65.0, 0.5);
      try (PrintWriter w = open(ORACLE, "fight_dmg_misc", "kind a b c out")) {
         float[] bases = {0.0F, 0.5F, 1.0F, 3.5F, 7.5F, 12.0F, 42.25F, -2.0F};
         for (int i = 0; i < 24; i++) {
            float base = bases[i % bases.length] * (i >= 16 ? 1.0F : 1.0F + (i / 8));
            boolean playerFired = i % 2 == 0;
            line(w, "gun", bitsF(base), playerFired ? 1 : 0, "", bitsF(Dmg.gun(base, playerFired)));
         }
         Direction[] dirs = Direction.values();
         double[] ds = {0.0, 0.4, -0.4, 1.25, 0.1, 2.75};
         for (int i = 0; i < 48; i++) {
            Direction dir = dirs[i % dirs.length];
            Vec3 loc = new Vec3(0.5 + (i % 7) * 0.3, 65.0 + (i % 5) * 0.4, -2.5 + (i % 9) * 0.6);
            BlockHitResult bh = new BlockHitResult(loc, dir, new BlockPos(0, 64, 0), false);
            double d = ds[i % ds.length];
            Vec3 out = Dmg.off(bh, d);
            line(w, "block",
               bitsD(loc.x) + "," + bitsD(loc.y) + "," + bitsD(loc.z),
               bitsD((double)dir.getStepX()) + "," + bitsD((double)dir.getStepY()) + "," + bitsD((double)dir.getStepZ()),
               bitsD(d), bitsD(out.x) + "," + bitsD(out.y) + "," + bitsD(out.z));
         }
         for (int i = 0; i < 8; i++) {
            Vec3 loc = new Vec3(-1.5 + i * 0.4, 70.0 + i * 0.2, 3.5 - i * 0.3);
            net.minecraft.world.phys.EntityHitResult eh = new net.minecraft.world.phys.EntityHitResult(zombie, loc);
            double d = ds[i % ds.length];
            Vec3 out = Dmg.off(eh, d);
            line(w, "entity",
               bitsD(loc.x) + "," + bitsD(loc.y) + "," + bitsD(loc.z),
               bitsD(0.0) + "," + bitsD(0.0) + "," + bitsD(0.0), bitsD(d), bitsD(out.x) + "," + bitsD(out.y) + "," + bitsD(out.z));
         }
      }
      zombie.discard();
   }


   static final EquipmentSlot[] ARMOR_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
   static final List<String> probeHurts = new ArrayList<>();
   static final List<String> probeKbs = new ArrayList<>();

   static final class ProbeZombie extends Zombie {
      ProbeZombie(ServerLevel level) {
         super(EntityType.ZOMBIE, level);
         this.setNoAi(true);
         this.setSilent(true);
         if (this.getAttribute(Attributes.MAX_HEALTH) != null) {
            this.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000000.0);
            this.setHealth(1000000.0F);
         }
      }
      @Override public boolean hurt(DamageSource source, float amount) {
         probeHurts.add(this.getId() + ":" + bitsF(amount));
         return true;
      }
      @Override public void knockback(double strength, double x, double z) {
         probeKbs.add(this.getId() + ":" + bitsD(strength) + ":" + bitsD(x) + ":" + bitsD(z));
      }
   }

   static String[] armorPieces(String csv) {
      String[] out = {"", "", "", ""};
      if (csv == null || csv.isEmpty()) return out;
      String[] f = csv.split(",", -1);
      for (int i = 0; i < 4 && i < f.length; i++) out[i] = f[i];
      return out;
   }

   static ItemStack armorStack(String code, EquipmentSlot slot) {
      if (code == null || code.isEmpty()) return ItemStack.EMPTY;
      String ns = "indcomplex";
      String id = code;
      if (code.equals("iron")) {
         ns = "minecraft";
         id = switch (slot) {
            case HEAD -> "iron_helmet";
            case CHEST -> "iron_chestplate";
            case LEGS -> "iron_leggings";
            default -> "iron_boots";
         };
      } else if (code.contains(":")) {
         int at = code.indexOf(':');
         ns = code.substring(0, at);
         id = code.substring(at + 1);
      }
      return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(ns, id)));
   }

   static DamageSource armorSource(ServerLevel level, String kind) {
      if (kind.equals("bullet")) return net.indcomplex.core.DamageTypes.bullet(level, null, null);
      if (kind.equals("blast")) return level.damageSources().explosion((Entity)null, (Entity)null);
      if (kind.equals("fire")) return level.damageSources().inFire();
      if (kind.equals("fall")) return level.damageSources().fall();
      return level.damageSources().generic();
   }

   static int armorDefense(ItemStack stack) {
      return stack.getItem() instanceof ArmorItem ai ? ai.getDefense() : 0;
   }

   static void clearItemEntities(ServerLevel level, double x, double y, double z) {
      List<Entity> all = new ArrayList<>();
      for (Entity e : level.getAllEntities()) if (e instanceof ItemEntity) all.add(e);
      for (Entity e : all) e.discard();
   }

   static void writeArmorPieces(ServerLevel level) throws Exception {
      try (PrintWriter w = open(ORACLE, "fight_armor_tiers",
         "id bullet blast slow def_boots def_leggings def_chest def_helmet def_body durability toughness knockback sound")) {
         for (ArmorTier tier : ArmorTier.values()) {
            line(w, tier.id, bitsF(tier.bullet), bitsF(tier.blast), bitsF(tier.slowPerPiece),
               tier.defense[0], tier.defense[1], tier.defense[2], tier.defense[3], tier.defense[4],
               tier.durability, bitsF(tier.toughness), bitsF(tier.knockback),
               tier.equipSound().value().getLocation().getPath());
         }
      }
      try (PrintWriter w = open(ORACLE, "fight_armor_pieces",
         "id slot tier defense max_damage bullet blast energy chargeable")) {
         String[] ids = {
            "ballistic_helmet", "ballistic_vest", "ballistic_pants", "ballistic_boots",
            "tactical_helmet", "tactical_carrier", "tactical_pants", "tactical_boots",
            "eod_helmet", "eod_chestplate", "eod_leggings", "eod_boots",
            "exo_helmet", "exo_chestplate", "exo_leggings", "exo_boots",
            "power_cell", "stone"
         };
         for (String id : ids) {
            Item item = id.equals("stone")
               ? Blocks.STONE.asItem()
               : BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id));
            ItemStack st = new ItemStack(item);
            ArmorTier tier = Armor.tierOf(st);
            String slot = "";
            if (item instanceof ArmorItem ai) {
               slot = switch (ai.getEquipmentSlot()) {
                  case HEAD -> "head";
                  case CHEST -> "chest";
                  case LEGS -> "legs";
                  case FEET -> "feet";
                  default -> "";
               };
            }
            float bullet = item instanceof BallisticArmorItem b ? b.bullet() : 0.0F;
            float blast = item instanceof BallisticArmorItem b ? b.blast() : 0.0F;
            line(w, id, slot, tier == null ? "" : tier.id, armorDefense(st), st.getMaxDamage(),
               bitsF(bullet), bitsF(blast), Armor.energy(st), ChargingStationBlockEntity.chargeable(st) ? 1 : 0);
         }
      }
      try (PrintWriter w = open(ORACLE, "fight_armor_camo",
         "input camo camo_name atlas_tactical atlas_ballistic")) {
         String[] inputs = {"<absent>", "", "black", "tan", "woodland", "desert", "arctic", "BLACK", "Tan", "pink", "tan ", "blue"};
         Item tactical = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "tactical_helmet"));
         Item ballistic = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "ballistic_helmet"));
         for (String input : inputs) {
            ItemStack ts = new ItemStack(tactical);
            ItemStack bs = new ItemStack(ballistic);
            if (!input.equals("<absent>")) { Armor.setCamo(ts, input); Armor.setCamo(bs, input); }
            line(w, input, Armor.camo(ts), Armor.camoName(ts),
               BallisticArmorItem.atlas(ArmorTier.TACTICAL, ts).toString(),
               BallisticArmorItem.atlas(ArmorTier.BALLISTIC, bs).toString());
         }
      }
      try (PrintWriter w = open(ORACLE, "fight_armor_cell", "kind a b")) {
         Item cell = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "power_cell"));
         int[] energies = {0, 1, 100, 599, 600, 1000, 3000, 5999, 6000, 9000, 11999, 12000};
         for (int e : energies) {
            ItemStack base = new ItemStack(cell);
            Armor.setEnergy(base, e);
            int bar = ((net.indcomplex.armor.PowerCellItem)Armor.POWER_CELL.get()).getBarWidth(base);
            line(w, "bar", e, bar);
         }
         int[] raw = {-100, -1, 0, 1, 6000, 11999, 12000, 12001, 99999};
         for (int e : raw) {
            ItemStack st = new ItemStack(cell);
            Armor.setEnergy(st, e);
            line(w, "clamp", e, Armor.energy(st));
         }
      }
   }

   static void writeArmorExoUse(ServerLevel level) throws Exception {
      CapturePlayer p = new CapturePlayer(level, 9301L, "ArmorUse");
      Item chestItem = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "exo_chestplate"));
      Item cellItem = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "power_cell"));
      Item stoneItem = Blocks.STONE.asItem();
      try (PrintWriter w = open(ORACLE, "fight_armor_exouse",
         "case shift other_kind other_energy self_energy handled self_after other_present other_after cell_created cell_energy msg")) {
         int row = 0;
         String[] otherKinds = {"cell", "empty", "stone"};
         int[] selfs = {0, 1, 599, 3000, 11999, 12000};
         int[] cells = {0, 1, 1000, 6000, 12000};
         for (int self : selfs) {
            for (int cell : cells) {
               emitExoUse(w, level, p, chestItem, cellItem, stoneItem, row++, false, "cell", cell, self);
            }
         }
         for (int self : new int[]{0, 1, 3000, 6000, 12000}) {
            emitExoUse(w, level, p, chestItem, cellItem, stoneItem, row++, true, "cell", 5000, self);
            emitExoUse(w, level, p, chestItem, cellItem, stoneItem, row++, true, "empty", 0, self);
         }
         emitExoUse(w, level, p, chestItem, cellItem, stoneItem, row++, false, "empty", 0, 3000);
         emitExoUse(w, level, p, chestItem, cellItem, stoneItem, row++, false, "empty", 0, 0);
         emitExoUse(w, level, p, chestItem, cellItem, stoneItem, row++, true, "stone", 0, 3000);
         emitExoUse(w, level, p, chestItem, cellItem, stoneItem, row++, false, "stone", 0, 3000);
      }
   }

   static void emitExoUse(PrintWriter w, ServerLevel level, CapturePlayer p, Item chestItem, Item cellItem, Item stoneItem,
      int caseId, boolean shift, String otherKind, int otherEnergy, int selfEnergy) throws Exception {
      p.getInventory().clearContent();
      p.clearLog();
      clearItemEntities(level, 0, 0, 0);
      ItemStack self = new ItemStack(chestItem);
      Armor.setEnergy(self, selfEnergy);
      ItemStack other = otherKind.equals("cell") ? new ItemStack(cellItem)
         : (otherKind.equals("stone") ? new ItemStack(stoneItem) : ItemStack.EMPTY);
      if (otherKind.equals("cell")) Armor.setEnergy(other, otherEnergy);
      p.setItemInHand(InteractionHand.MAIN_HAND, self);
      p.setItemInHand(InteractionHand.OFF_HAND, other);
      p.setShiftKeyDown(shift);
      var res = ((ExoChestItem)self.getItem()).use(level, p, InteractionHand.MAIN_HAND);
      int handled = res.getResult().consumesAction() ? 1 : 0;
      int selfAfter = Armor.energy(p.getMainHandItem());
      ItemStack off = p.getOffhandItem();
      int otherPresent = off.isEmpty() ? 0 : 1;
      int otherAfter = Armor.energy(off);
      int cellCreated = 0;
      int cellEnergy = 0;
      for (ItemStack s : p.getInventory().items) {
         if (s.getItem() instanceof net.indcomplex.armor.PowerCellItem) {
            cellCreated = 1;
            cellEnergy = Armor.energy(s);
            break;
         }
      }
      if (cellCreated == 0) {
         for (Entity e : level.getAllEntities()) {
            if (e instanceof ItemEntity ie && !ie.getItem().isEmpty()
               && ie.getItem().getItem() instanceof net.indcomplex.armor.PowerCellItem) {
               cellCreated = 1;
               cellEnergy = Armor.energy(ie.getItem());
               break;
            }
         }
      }
      line(w, caseId, shift ? 1 : 0, otherKind, otherEnergy, selfEnergy,
         handled, selfAfter, otherPresent, otherAfter, cellCreated, cellEnergy, p.log());
      clearItemEntities(level, 0, 0, 0);
   }


   static void writeArmorIncoming(ServerLevel level) throws Exception {
      Method reduction = ArmorEvents.class.getDeclaredMethod("reduction", LivingEntity.class, DamageSource.class);
      reduction.setAccessible(true);
      Method incoming = ArmorEvents.class.getDeclaredMethod("incoming", LivingIncomingDamageEvent.class);
      incoming.setAccessible(true);
      try (PrintWriter w = open(ORACLE, "fight_armor_incoming",
         "case piece_h piece_c piece_l piece_f def_h def_c def_l def_f chest_energy src amount dmg_h dmg_c dmg_l dmg_f unbreak_mask red canceled amount_after energy_after dmg_h_after dmg_c_after dmg_l_after dmg_f_after")) {
         int caseId = 0;
         String[][] simple = {
            {"", "bullet", "10"}, {"", "blast", "10"}, {"", "fire", "10"}, {"", "fall", "10"}, {"", "other", "10"}
         };
         for (String[] s : simple) {
            caseId = emitIncoming(w, level, reduction, incoming, caseId, s[0], 0, s[1], Float.parseFloat(s[2]), new int[]{0,0,0,0}, 0);
         }
         String[][] sets = {
            {"ballistic_helmet,ballistic_vest,ballistic_pants,ballistic_boots", "0"},
            {"tactical_helmet,tactical_carrier,tactical_pants,tactical_boots", "0"},
            {"eod_helmet,eod_chestplate,eod_leggings,eod_boots", "0"},
            {"exo_helmet,exo_chestplate,exo_leggings,exo_boots", "6000"},
            {"exo_helmet,exo_chestplate,exo_leggings,exo_boots", "0"},
            {"exo_helmet,exo_chestplate,exo_leggings,exo_boots", "1"},
            {"tactical_helmet,exo_chestplate,eod_leggings,ballistic_boots", "6000"},
            {"tactical_helmet,exo_chestplate,eod_leggings,ballistic_boots", "0"},
            {"exo_helmet,exo_chestplate,,", "6000"},
            {",exo_chestplate,,", "6000"},
            {"iron,iron,iron,iron", "0"},
            {"iron,ballistic_vest,iron,ballistic_boots", "0"},
            {"iron,exo_chestplate,iron,iron", "6000"},
            {"tactical_helmet,exo_chestplate,iron,exo_boots", "6000"}
         };
         String[] srcs = {"bullet", "blast", "fire", "fall", "other"};
         for (String[] s : sets) {
            int ce = Integer.parseInt(s[1]);
            for (String src : srcs) {
               caseId = emitIncoming(w, level, reduction, incoming, caseId, s[0], ce, src, 10.0F, new int[]{0,0,0,0}, 0);
            }
            caseId = emitIncoming(w, level, reduction, incoming, caseId, s[0], ce, "bullet", 0.0F, new int[]{0,0,0,0}, 0);
            caseId = emitIncoming(w, level, reduction, incoming, caseId, s[0], ce, "bullet", 3.3F, new int[]{0,0,0,0}, 0);
            caseId = emitIncoming(w, level, reduction, incoming, caseId, s[0], ce, "blast", 7.25F, new int[]{0,0,0,0}, 0);
         }
         String exo = "exo_helmet,exo_chestplate,exo_leggings,exo_boots";
         String ballistic = "ballistic_helmet,ballistic_vest,ballistic_pants,ballistic_boots";
         caseId = emitIncoming(w, level, reduction, incoming, caseId, ballistic, 0, "bullet", 10.0F, new int[]{-1,0,-1,0}, 0);
         caseId = emitIncoming(w, level, reduction, incoming, caseId, ballistic, 0, "bullet", 10.0F, new int[]{-1,-1,-1,-1}, 0);
         caseId = emitIncoming(w, level, reduction, incoming, caseId, ballistic, 0, "bullet", 10.0F, new int[]{-1,-1,-1,-1}, 15);
         caseId = emitIncoming(w, level, reduction, incoming, caseId, ballistic, 0, "bullet", 10.0F, new int[]{0,0,0,0}, 1);
         caseId = emitIncoming(w, level, reduction, incoming, caseId, exo, 6000, "bullet", 10.0F, new int[]{-1,-1,-1,-1}, 0);
         caseId = emitIncoming(w, level, reduction, incoming, caseId, exo, 6000, "bullet", 10.0F, new int[]{-1,0,-1,0}, 0);
         caseId = emitIncoming(w, level, reduction, incoming, caseId, exo, 6000, "bullet", 10.0F, new int[]{-1,-1,-1,-1}, 2);
         caseId = emitIncoming(w, level, reduction, incoming, caseId, exo, 5, "bullet", 10.0F, new int[]{0,0,0,0}, 0);
         caseId = emitIncoming(w, level, reduction, incoming, caseId, exo, 1, "bullet", 0.01F, new int[]{0,0,0,0}, 0);
         caseId = emitIncoming(w, level, reduction, incoming, caseId, exo, 11999, "bullet", 2.5F, new int[]{0,0,0,0}, 0);
         caseId = emitIncoming(w, level, reduction, incoming, caseId, "tactical_helmet,exo_chestplate,iron,exo_boots", 6000, "bullet", 10.0F, new int[]{0,0,0,0}, 0);
         caseId = emitIncoming(w, level, reduction, incoming, caseId, "iron,exo_chestplate,eod_chestplate,iron", 6000, "blast", 10.0F, new int[]{0,0,0,0}, 0);
         caseId = emitIncoming(w, level, reduction, incoming, caseId, ",exo_chestplate,,", 6000, "bullet", 10.0F, new int[]{0,-1,0,0}, 0);
      }
   }

   static int emitIncoming(PrintWriter w, ServerLevel level, Method reduction, Method incoming, int caseId,
      String piecesCsv, int chestEnergy, String srcKind, float amount, int[] initDmg, int unbreakMask) throws Exception {
      String[] codes = armorPieces(piecesCsv);
      Zombie e = spawnZombie(level, 0.5, 65.0, 0.5);
      int[] defs = new int[4];
      int[] actualDmg = new int[4];
      for (int i = 0; i < 4; i++) {
         EquipmentSlot slot = ARMOR_SLOTS[i];
         ItemStack stack = armorStack(codes[i], slot);
         if (!stack.isEmpty()) {
            int d = initDmg[i] == -1 ? stack.getMaxDamage() - 1 : Math.max(0, initDmg[i]);
            actualDmg[i] = d;
            stack.setDamageValue(d);
            if ((unbreakMask & (1 << i)) != 0) stack.set(DataComponents.UNBREAKABLE, new Unbreakable(false));
            if (i == 1) Armor.setEnergy(stack, chestEnergy);
            e.setItemSlot(slot, stack);
            defs[i] = armorDefense(stack);
         }
      }
      int chestOut = e.getItemBySlot(EquipmentSlot.CHEST).isEmpty() ? 0 : Armor.energy(e.getItemBySlot(EquipmentSlot.CHEST));
      DamageSource src = armorSource(level, srcKind);
      float red = (Float)reduction.invoke(null, e, src);
      LivingIncomingDamageEvent ev = new LivingIncomingDamageEvent(e, new DamageContainer(src, amount));
      incoming.invoke(null, ev);
      int energyAfter = Armor.energy(e.getItemBySlot(EquipmentSlot.CHEST));
      int[] after = new int[4];
      for (int i = 0; i < 4; i++) {
         ItemStack st = e.getItemBySlot(ARMOR_SLOTS[i]);
         after[i] = st.isEmpty() ? -1 : st.getDamageValue();
      }
      line(w, caseId, codes[0], codes[1], codes[2], codes[3], defs[0], defs[1], defs[2], defs[3],
         chestOut, srcKind, bitsF(amount), actualDmg[0], actualDmg[1], actualDmg[2], actualDmg[3], unbreakMask,
         bitsF(red), ev.isCanceled() ? 1 : 0, bitsF(ev.getAmount()), energyAfter,
         after[0], after[1], after[2], after[3]);
      e.discard();
      return caseId + 1;
   }

   static void sortLogs(List<String> logs) {
      logs.sort((a, b) -> Long.compare(Long.parseLong(a.substring(0, a.indexOf(':'))), Long.parseLong(b.substring(0, b.indexOf(':')))));
   }

   static void writeArmorFall(ServerLevel level) throws Exception {
      Method fall = ArmorEvents.class.getDeclaredMethod("fall", LivingFallEvent.class);
      fall.setAccessible(true);
      double ox = 0.5, oy = 80.0, oz = 0.5;
      double[][] rel = {{0,0,0},{2.5,0,0},{0,0,3.5},{1.5,1.5,1.5},{9.5,0,0},{1.5,3.0,0},{0,-1.5,0},{0.5,0,0.5}};
      try (PrintWriter w = open(ORACLE, "fight_armor_fall",
         "case pieces chest_energy dist mult_in mult_out energy_after self_id entities hurts kbs")) {
         int caseId = 0;
         String exo = "exo_helmet,exo_chestplate,exo_leggings,exo_boots";
         float[] dists = {0.0F, 3.0F, 3.0001F, 3.01F, 4.0F, 6.0F, 9.0F, 12.0F, 20.0F};
         for (int ce : new int[]{6000, 1, 0}) {
            for (float dist : dists) {
               caseId = emitFall(w, level, fall, caseId, ox, oy, oz, rel, exo, ce, dist, 1.0F);
            }
         }
         caseId = emitFall(w, level, fall, caseId, ox, oy, oz, rel, exo, 6000, 10.0F, 0.5F);
         caseId = emitFall(w, level, fall, caseId, ox, oy, oz, rel, "exo_helmet,exo_chestplate,exo_leggings,", 6000, 10.0F, 1.0F);
         caseId = emitFall(w, level, fall, caseId, ox, oy, oz, rel, "tactical_helmet,tactical_carrier,tactical_pants,tactical_boots", 0, 10.0F, 1.0F);
         caseId = emitFall(w, level, fall, caseId, ox, oy, oz, rel, "", 0, 10.0F, 1.0F);
      }
   }

   static int emitFall(PrintWriter w, ServerLevel level, Method fall, int caseId, double ox, double oy, double oz,
      double[][] rel, String piecesCsv, int chestEnergy, float dist, float multIn) throws Exception {
      ProbeZombie e = new ProbeZombie(level);
      e.setPos(ox, oy, oz);
      String[] codes = armorPieces(piecesCsv);
      for (int i = 0; i < 4; i++) {
         ItemStack stack = armorStack(codes[i], ARMOR_SLOTS[i]);
         if (!stack.isEmpty()) {
            if (i == 1) Armor.setEnergy(stack, chestEnergy);
            e.setItemSlot(ARMOR_SLOTS[i], stack);
         }
      }
      level.addFreshEntity(e);
      List<ProbeZombie> probes = new ArrayList<>();
      probes.add(e);
      for (int i = 0; i < rel.length; i++) {
         ProbeZombie t = new ProbeZombie(level);
         t.setPos(ox + rel[i][0], oy + rel[i][1], oz + rel[i][2]);
         if (i == rel.length - 1) {
            t.discard();
         } else {
            level.addFreshEntity(t);
         }
         probes.add(t);
      }
      probeHurts.clear();
      probeKbs.clear();
      LivingFallEvent fe = new LivingFallEvent(e, dist, multIn);
      fall.invoke(null, fe);
      probes.sort((a, b) -> Integer.compare(a.getId(), b.getId()));
      String ents = "";
      for (int i = 0; i < probes.size(); i++) {
         if (i > 0) ents += ";";
         ents += encodeProjEntity(probes.get(i));
      }
      sortLogs(probeHurts);
      sortLogs(probeKbs);
      int energyAfter = Armor.energy(e.getItemBySlot(EquipmentSlot.CHEST));
      line(w, caseId, piecesCsv, chestEnergy, bitsF(dist), bitsF(multIn),
         bitsF(fe.getDamageMultiplier()), energyAfter, e.getId(), ents,
         String.join("|", probeHurts), String.join("|", probeKbs));
      for (ProbeZombie p : probes) p.discard();
      return caseId + 1;
   }


   static void writeArmorNvg(ServerLevel level) throws Exception {
      Method toggle = ArmorEvents.class.getDeclaredMethod("toggleNvg", ServerPlayer.class);
      toggle.setAccessible(true);
      CapturePlayer p = new CapturePlayer(level, 9351L, "ArmorNvg");
      Item chestItem = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "exo_chestplate"));
      try (PrintWriter w = open(ORACLE, "fight_armor_nvg",
         "case head_code nvg_on powered eff_present eff_ambient eff_visible eff_duration nvg_after has_effect msg")) {
         int caseId = 0;
         String[] heads = {"", "ballistic_helmet", "tactical_helmet", "eod_helmet", "exo_helmet"};
         int[][] effectStates = {
            {0, 0, 0, 0}, {1, 1, 0, 300}, {1, 1, 0, 301},
            {1, 0, 0, 100}, {1, 1, 1, 100}
         };
         for (String head : heads) {
            boolean isNvgTier = head.equals("tactical_helmet") || head.equals("exo_helmet");
            for (int nvg = 0; nvg <= 1; nvg++) {
               if (head.isEmpty() && nvg == 1) continue;
               for (int powered = 0; powered <= 1; powered++) {
                  if (!isNvgTier && powered == 1 && head.equals("ballistic_helmet")) continue;
                  int[][] states = isNvgTier ? effectStates : new int[][]{effectStates[0], effectStates[1]};
                  for (int[] es : states) {
                     caseId = emitNvg(w, level, toggle, p, chestItem, caseId, head, nvg == 1, powered == 1, es);
                  }
               }
            }
         }
      }
   }

   static int emitNvg(PrintWriter w, ServerLevel level, Method toggle, CapturePlayer p, Item chestItem, int caseId,
      String headCode, boolean nvgOn, boolean powered, int[] es) throws Exception {
      p.getInventory().clearContent();
      p.removeEffect(MobEffects.NIGHT_VISION);
      p.clearLog();
      ItemStack chest = new ItemStack(chestItem);
      Armor.setEnergy(chest, powered ? 100 : 0);
      p.setItemSlot(EquipmentSlot.CHEST, chest);
      ItemStack head = armorStack(headCode, EquipmentSlot.HEAD);
      if (!head.isEmpty()) {
         head.set((DataComponentType)Armor.NVG.get(), nvgOn);
         p.setItemSlot(EquipmentSlot.HEAD, head);
      }
      if (es[0] == 1) {
         p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, es[3], 0, es[1] == 1, es[2] == 1, false));
      }
      toggle.invoke(null, p);
      ItemStack after = p.getItemBySlot(EquipmentSlot.HEAD);
      int nvgAfter = after.isEmpty() ? 0 : (Armor.nvgOn(after) ? 1 : 0);
      int hasEffect = p.getEffect(MobEffects.NIGHT_VISION) != null ? 1 : 0;
      line(w, caseId, headCode, nvgOn ? 1 : 0, powered ? 1 : 0, es[0], es[1], es[2], es[3],
         nvgAfter, hasEffect, p.log());
      return caseId + 1;
   }

   static void writeArmorAutoLoad(ServerLevel level) throws Exception {
      Method autoLoad = ArmorEvents.class.getDeclaredMethod("autoLoad", ServerPlayer.class);
      autoLoad.setAccessible(true);
      Map<UUID, Long> lastWarn = (Map<UUID, Long>)field(ArmorEvents.class, "lastWarn").get(null);
      CapturePlayer p = new CapturePlayer(level, 9361L, "ArmorAuto");
      Item chestItem = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "exo_chestplate"));
      Item cellItem = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "power_cell"));
      try (PrintWriter w = open(ORACLE, "fight_armor_autoload",
         "case chest_energy cells main_count now has_warn warn_at chest_after cells_after msgs has_warn_after warn_after")) {
         int caseId = 0;
         int[][] cellSets = {{}, {0}, {1}, {500}, {1000}, {600, 600}, {0, 1000, 500}, {12000}, {500, 700}};
         int[] chests = {0, 1, 300, 600, 601, 2000, 3000, 3001, 5999, 6000, 11999, 12000};
         for (int chest : chests) {
            for (int ci = 0; ci < cellSets.length; ci++) {
               int mainCount = cellSets[ci].length;
               if (ci == cellSets.length - 1) mainCount = 1;
               caseId = emitAutoLoad(w, level, autoLoad, lastWarn, p, chestItem, cellItem, caseId, chest, cellSets[ci], mainCount, 10000L, false, 0L);
            }
         }
         int[] warnChests = {0, 300, 601, 3001};
         long[] warnStates = {-1L, 10000L - 599, 10000L - 600, 10000L - 601};
         for (int chest : warnChests) {
            for (long ws : warnStates) {
               boolean has = ws >= 0;
               caseId = emitAutoLoad(w, level, autoLoad, lastWarn, p, chestItem, cellItem, caseId, chest, new int[]{}, 0, 10000L, has, has ? ws : 0L);
            }
         }
      }
   }

   static int emitAutoLoad(PrintWriter w, ServerLevel level, Method autoLoad, Map<UUID, Long> lastWarn,
      CapturePlayer p, Item chestItem, Item cellItem, int caseId, int chestEnergy, int[] cells, int mainCount,
      long now, boolean hasWarn, long warnAt) throws Exception {
      p.getInventory().clearContent();
      ItemStack chest = new ItemStack(chestItem);
      Armor.setEnergy(chest, chestEnergy);
      p.setItemSlot(EquipmentSlot.CHEST, chest);
      for (int i = 0; i < cells.length; i++) {
         ItemStack cell = new ItemStack(cellItem);
         Armor.setEnergy(cell, cells[i]);
         if (i < mainCount) {
            p.getInventory().setItem(i, cell);
         } else {
            p.getInventory().offhand.set(0, cell);
         }
      }
      lastWarn.clear();
      if (hasWarn) lastWarn.put(p.getUUID(), warnAt);
      setTime(now);
      p.clearLog();
      autoLoad.invoke(null, p);
      int chestAfter = Armor.energy(p.getItemBySlot(EquipmentSlot.CHEST));
      String cellsAfter = "";
      for (int i = 0; i < cells.length; i++) {
         if (i > 0) cellsAfter += ",";
         ItemStack s = i < mainCount ? p.getInventory().getItem(i) : p.getInventory().offhand.get(0);
         cellsAfter += Armor.energy(s);
      }
      int hasWarnAfter = lastWarn.containsKey(p.getUUID()) ? 1 : 0;
      long warnAfter = hasWarnAfter == 1 ? lastWarn.get(p.getUUID()) : 0L;
      line(w, caseId, chestEnergy, joinInts(cells), mainCount, now, hasWarn ? 1 : 0, warnAt,
         chestAfter, cellsAfter, p.log(), hasWarnAfter, warnAfter);
      return caseId + 1;
   }

   static String joinInts(int[] values) {
      String out = "";
      for (int i = 0; i < values.length; i++) {
         if (i > 0) out += ",";
         out += values[i];
      }
      return out;
   }


   static final ResourceLocation AM_SPEED = ResourceLocation.fromNamespaceAndPath("indcomplex", "armor_speed");
   static final ResourceLocation AM_STEP = ResourceLocation.fromNamespaceAndPath("indcomplex", "exo_step");
   static final ResourceLocation AM_ATK = ResourceLocation.fromNamespaceAndPath("indcomplex", "exo_strength");
   static final ResourceLocation AM_MINE = ResourceLocation.fromNamespaceAndPath("indcomplex", "exo_mining");
   static final ResourceLocation AM_KB = ResourceLocation.fromNamespaceAndPath("indcomplex", "exo_kb");

   static void writeArmorTick(ServerLevel level) throws Exception {
      Method tick = ArmorEvents.class.getDeclaredMethod("playerTick", PlayerTickEvent.Post.class);
      tick.setAccessible(true);
      Map<UUID, Long> lastWarn = (Map<UUID, Long>)field(ArmorEvents.class, "lastWarn").get(null);
      CapturePlayer p = new CapturePlayer(level, 9371L, "ArmorTick");
      try (PrintWriter w = open(ORACLE, "fight_armor_tick",
         "case pieces chest_energy tick_count vel_x vel_z sprint on_fire head_nvg head_damage head_unbreakable eff_present eff_ambient eff_visible eff_duration cells main_count now has_warn warn_at speed step attack mining kb energy_after cells_after fire_after fire_res fire_res_dur nvg_after night_present night_ambient night_visible night_duration head_damage_after msgs has_warn_after warn_after")) {
         int caseId = 0;
         String BALL = "ballistic_helmet,ballistic_vest,ballistic_pants,ballistic_boots";
         String TAC = "tactical_helmet,tactical_carrier,tactical_pants,tactical_boots";
         String EOD = "eod_helmet,eod_chestplate,eod_leggings,eod_boots";
         String EXO = "exo_helmet,exo_chestplate,exo_leggings,exo_boots";
         String MIX = "tactical_helmet,exo_chestplate,ballistic_pants,";
         String EXO3 = "exo_helmet,exo_chestplate,exo_leggings,";
         String EXO1 = ",exo_chestplate,,";
         String EXOIRON = "iron,exo_chestplate,exo_leggings,exo_boots";
         String[] modSets = {BALL, TAC, EOD, EXO, MIX, EXO3, EXO1, EXOIRON, ""};
         for (String pieces : modSets) {
            int[] energies = pieces.contains("exo_chestplate") ? new int[]{6000, 0} : new int[]{0};
            for (int ce : energies) {
               caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, pieces, ce, 0, 0.0, 0.0, false, false,
                  false, 0, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
            }
         }
         for (double[] v : new double[][]{{0.0, 0.0}, {0.05, 0.0}, {0.1, 0.1}, {0.01, 0.0}}) {
            for (boolean sprint : new boolean[]{false, true}) {
               for (long tc : new long[]{1, 19, 20, 21, 40}) {
                  for (int ce : new int[]{6000, 5, 3, 0}) {
                     caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXO, ce, tc, v[0], v[1], sprint, false,
                        false, 0, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
                  }
               }
            }
         }
         for (long tc : new long[]{20, 40}) {
            caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXO, 6000, tc, 0.1, 0.0, false, false,
               true, 0, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
            caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXO3, 6000, tc, 0.1, 0.0, true, false,
               true, 0, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
            caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXO1, 6000, tc, 0.1, 0.0, true, false,
               true, 0, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
         }
         for (long tc : new long[]{0, 5, 20, 21, 40, 100}) {
            for (boolean onFire : new boolean[]{false, true}) {
               caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXO, 6000, tc, 0.0, 0.0, false, onFire,
                  false, 0, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
            }
            caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, MIX, 6000, tc, 0.0, 0.0, false, true,
               false, 0, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
         }
         String EXOTAC = "tactical_helmet,exo_chestplate,exo_leggings,exo_boots";
         for (long tc : new long[]{0, 20, 40, 100}) {
            caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXO, 0, tc, 0.0, 0.0, false, false,
               true, 0, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
         }
         caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXO, 0, 20, 0.0, 0.0, false, false,
            true, 0, false, true, true, false, 300, new int[]{}, 0, 10000L, false, 0L);
         for (long tc : new long[]{0, 20, 40, 80, 100, 200}) {
            for (int nvg = 0; nvg <= 1; nvg++) {
               caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXOTAC, 6000, tc, 0.0, 0.0, false, false,
                  nvg == 1, 0, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
            }
            caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXOTAC, 0, tc, 0.0, 0.0, false, false,
               true, 0, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
            caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXO, 6000, tc, 0.0, 0.0, false, false,
               true, 0, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
         }
         caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXOTAC, 6000, 100, 0.0, 0.0, false, false,
            true, -1, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
         caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXOTAC, 6000, 100, 0.0, 0.0, false, false,
            true, -1, true, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
         caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXOTAC, 6000, 200, 0.0, 0.0, false, false,
            true, 500, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
         int[][] effs = {{0,0,0,0},{1,1,0,300},{1,1,0,301},{1,0,0,100},{1,1,1,100}};
         for (int[] ef : effs) {
            caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXO, 6000, 20, 0.0, 0.0, false, false,
               false, 0, false, ef[0] == 1, ef[1] == 1, ef[2] == 1, ef[3], new int[]{}, 0, 10000L, false, 0L);
            caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, TAC, 0, 20, 0.0, 0.0, false, false,
               false, 0, false, ef[0] == 1, ef[1] == 1, ef[2] == 1, ef[3], new int[]{}, 0, 10000L, false, 0L);
         }
         for (long tc : new long[]{5, 6, 25, 205}) {
            for (int[] cells : new int[][]{{1000}, {}, {0, 500}, {12000}}) {
               int mainCount = cells.length;
               caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXO, 300, tc, 0.0, 0.0, false, false,
                  false, 0, false, false, false, false, 0, cells, mainCount, 10000L, false, 0L);
            }
            caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, MIX, 300, tc, 0.0, 0.0, false, false,
               false, 0, false, false, false, false, 0, new int[]{1000}, 1, 10000L, false, 0L);
         }
         caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXO, 300, 5, 0.0, 0.0, false, false,
            false, 0, false, false, false, false, 0, new int[]{}, 0, 10000L, true, 9000L);
         caseId = emitArmorTick(w, level, tick, lastWarn, p, caseId, EXO, 300, 5, 0.0, 0.0, false, false,
            false, 0, false, false, false, false, 0, new int[]{}, 0, 10000L, false, 0L);
      }
   }

   static int emitArmorTick(PrintWriter w, ServerLevel level, Method playerTick, Map<UUID, Long> lastWarn, CapturePlayer p,
      int caseId, String piecesCsv, int chestEnergy, long tickCount, double velX, double velZ, boolean sprint,
      boolean onFire, boolean headNvg, int headDamageIn, boolean headUnbreak, boolean effPresent, boolean effAmbient,
      boolean effVisible, int effDuration, int[] cells, int mainCount, long now, boolean hasWarn, long warnAt) throws Exception {
      p.getInventory().clearContent();
      p.removeEffect(MobEffects.NIGHT_VISION);
      p.removeEffect(MobEffects.FIRE_RESISTANCE);
      for (int i = 0; i < cells.length; i++) {
         ItemStack cell = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "power_cell")));
         Armor.setEnergy(cell, cells[i]);
         if (i < mainCount) p.getInventory().setItem(i, cell);
         else p.getInventory().offhand.set(0, cell);
      }
      String[] codes = armorPieces(piecesCsv);
      int headDamageActual = 0;
      for (int i = 0; i < 4; i++) {
         ItemStack stack = armorStack(codes[i], ARMOR_SLOTS[i]);
         if (stack.isEmpty()) continue;
         if (i == 1) Armor.setEnergy(stack, chestEnergy);
         if (i == 0) {
            int d = headDamageIn < 0 ? stack.getMaxDamage() - 1 : headDamageIn;
            stack.setDamageValue(d);
            headDamageActual = d;
            stack.set((DataComponentType)Armor.NVG.get(), headNvg);
            if (headUnbreak) stack.set(DataComponents.UNBREAKABLE, new Unbreakable(false));
         }
         p.setItemSlot(ARMOR_SLOTS[i], stack);
      }
      if (effPresent) {
         p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, effDuration, 0, effAmbient, effVisible, false));
      }
      lastWarn.clear();
      if (hasWarn) lastWarn.put(p.getUUID(), warnAt);
      setTime(now);
      p.tickCount = (int)tickCount;
      p.setDeltaMovement(velX, 0.0, velZ);
      p.setSprinting(sprint);
      p.setRemainingFireTicks(onFire ? 100 : 0);
      p.setShiftKeyDown(false);
      for (var inst : new net.minecraft.world.entity.ai.attributes.AttributeInstance[]{
         p.getAttribute(Attributes.MOVEMENT_SPEED), p.getAttribute(Attributes.STEP_HEIGHT),
         p.getAttribute(Attributes.ATTACK_DAMAGE), p.getAttribute(Attributes.BLOCK_BREAK_SPEED),
         p.getAttribute(Attributes.KNOCKBACK_RESISTANCE)}) {
         if (inst != null) {
            inst.removeModifier(AM_SPEED); inst.removeModifier(AM_STEP); inst.removeModifier(AM_ATK);
            inst.removeModifier(AM_MINE); inst.removeModifier(AM_KB);
         }
      }
      p.clearLog();
      playerTick.invoke(null, new PlayerTickEvent.Post(p));
      double speed = modifierAmount(p, Attributes.MOVEMENT_SPEED, AM_SPEED);
      double step = modifierAmount(p, Attributes.STEP_HEIGHT, AM_STEP);
      double attack = modifierAmount(p, Attributes.ATTACK_DAMAGE, AM_ATK);
      double mining = modifierAmount(p, Attributes.BLOCK_BREAK_SPEED, AM_MINE);
      double kb = modifierAmount(p, Attributes.KNOCKBACK_RESISTANCE, AM_KB);
      ItemStack chest = p.getItemBySlot(EquipmentSlot.CHEST);
      int energyAfter = Armor.energy(chest);
      String cellsAfter = "";
      for (int i = 0; i < cells.length; i++) {
         if (i > 0) cellsAfter += ",";
         ItemStack s = i < mainCount ? p.getInventory().getItem(i) : p.getInventory().offhand.get(0);
         cellsAfter += Armor.energy(s);
      }
      int fireAfter = p.getRemainingFireTicks();
      MobEffectInstance fr = p.getEffect(MobEffects.FIRE_RESISTANCE);
      int fireRes = fr != null ? 1 : 0;
      int fireResDur = fr != null ? fr.getDuration() : -1;
      ItemStack head = p.getItemBySlot(EquipmentSlot.HEAD);
      int nvgAfter = head.isEmpty() ? 0 : (Armor.nvgOn(head) ? 1 : 0);
      int headDamageAfter = head.isEmpty() ? -1 : head.getDamageValue();
      MobEffectInstance nv = p.getEffect(MobEffects.NIGHT_VISION);
      int nightPresent = nv != null ? 1 : 0;
      int nightAmbient = nv != null && nv.isAmbient() ? 1 : 0;
      int nightVisible = nv != null && nv.isVisible() ? 1 : 0;
      int nightDur = nv != null ? nv.getDuration() : -1;
      int hasWarnAfter = lastWarn.containsKey(p.getUUID()) ? 1 : 0;
      long warnAfter = hasWarnAfter == 1 ? lastWarn.get(p.getUUID()) : 0L;
      line(w, caseId, piecesCsv, chestEnergy, tickCount, bitsD(velX), bitsD(velZ), sprint ? 1 : 0, onFire ? 1 : 0,
         headNvg ? 1 : 0, headDamageIn < 0 ? headDamageActual : headDamageIn, headUnbreak ? 1 : 0,
         effPresent ? 1 : 0, effAmbient ? 1 : 0, effVisible ? 1 : 0, effDuration, joinInts(cells), mainCount, now,
         hasWarn ? 1 : 0, warnAt, bitsD(speed), bitsD(step), bitsD(attack), bitsD(mining), bitsD(kb),
         energyAfter, cellsAfter, fireAfter, fireRes, fireResDur, nvgAfter, nightPresent, nightAmbient, nightVisible,
         nightDur, headDamageAfter, p.log(), hasWarnAfter, warnAfter);
      return caseId + 1;
   }

   static double modifierAmount(LivingEntity e, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, ResourceLocation id) {
      var inst = e.getAttribute(attr);
      if (inst == null) return 0.0;
      var mod = inst.getModifier(id);
      return mod == null ? 0.0 : mod.amount();
   }


   static ItemStack stationStack(String id) {
      if (id.isEmpty() || id.equals("empty")) return ItemStack.EMPTY;
      if (id.equals("stone")) return new ItemStack(Blocks.STONE.asItem());
      return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)));
   }

   static ChargingStationBlockEntity resetStation(ServerLevel level, BlockPos pos, int cell, boolean directSlot, ItemStack stack) throws Exception {
      BlockState before = level.getBlockState(pos);
      level.setBlock(pos, before.setValue(ChargingStationBlock.CELL, cell), 3);
      ChargingStationBlockEntity be = (ChargingStationBlockEntity)level.getBlockEntity(pos);
      if (directSlot) field(ChargingStationBlockEntity.class, "slot").set(be, stack);
      return be;
   }

   static void writeArmorStation(ServerLevel level) throws Exception {
      BlockPos pos = new BlockPos(100, 100, 100);
      level.getChunk(6, 6);
      level.setBlock(pos, Armor.STATION.get().defaultBlockState(), 3);
      try (PrintWriter w = open(ORACLE, "fight_armor_station", "kind item a b c x y z w")) {
         String[] chargeItems = {"empty", "stone", "ballistic_helmet", "tactical_helmet", "eod_chestplate", "exo_chestplate", "power_cell"};
         for (String id : chargeItems) {
            ItemStack stack = stationStack(id);
            int ch = ChargingStationBlockEntity.chargeable(stack) ? 1 : 0;
            line(w, "chargeable", id, 0, 0, 0, ch, 0, 0, 0);
         }
         String[] stationItems = {"ballistic_helmet", "tactical_helmet", "eod_chestplate", "exo_chestplate", "power_cell", "stone", "empty"};
         int[] energies = {0, 30, 599, 6000, 11970, 11980, 11990, 11999, 12000};
         int caseId = 0;
         for (String id : stationItems) {
            for (int e : energies) {
               if (id.equals("empty") && e != 0) continue;
               ItemStack stack = stationStack(id);
               if (!stack.isEmpty()) Armor.setEnergy(stack, e);
               ChargingStationBlockEntity be = resetStation(level, pos, 2, false, ItemStack.EMPTY);
               be.setSlot(stack);
               int has = be.slot().isEmpty() ? 0 : 1;
               int en = Armor.energy(be.slot());
               int cell = level.getBlockState(pos).getValue(ChargingStationBlock.CELL);
               line(w, "set", id, e, 0, 0, has, en, cell, 0);
            }
         }
         for (String id : new String[]{"exo_chestplate", "power_cell", "stone", "empty"}) {
            for (int e : new int[]{0, 6000, 11999, 12000}) {
               if (id.equals("empty") && e != 0) continue;
               ItemStack stack = stationStack(id);
               if (!stack.isEmpty()) Armor.setEnergy(stack, e);
               ChargingStationBlockEntity be = resetStation(level, pos, 2, false, ItemStack.EMPTY);
               be.setSlot(stack);
               ItemStack taken = be.takeSlot();
               int has = be.slot().isEmpty() ? 0 : 1;
               int retHas = taken.isEmpty() ? 0 : 1;
               int retEnergy = Armor.energy(taken);
               int cell = level.getBlockState(pos).getValue(ChargingStationBlock.CELL);
               line(w, "take", id, e, 0, 0, has, retHas, retEnergy, cell);
            }
         }
         int[] tickCells = {0, 1, 2};
         int[] tickCounts = {1, 2};
         for (String id : new String[]{"exo_chestplate", "power_cell", "stone", "empty"}) {
            for (int e : new int[]{0, 30, 11970, 11980, 11990, 11999, 12000}) {
               if (id.equals("empty") && e != 0) continue;
               for (int cell : tickCells) {
                  for (int count : tickCounts) {
                     ItemStack stack = stationStack(id);
                     if (!stack.isEmpty()) Armor.setEnergy(stack, e);
                     ChargingStationBlockEntity be = resetStation(level, pos, cell, true, stack);
                     for (int k = 0; k < count; k++) {
                        ChargingStationBlockEntity.tick(level, pos, level.getBlockState(pos), be);
                     }
                     int has = be.slot().isEmpty() ? 0 : 1;
                     int en = Armor.energy(be.slot());
                     int stCell = level.getBlockState(pos).getValue(ChargingStationBlock.CELL);
                     line(w, "tick", id, e, cell, count, has, en, stCell, 0);
                  }
               }
            }
         }
      } finally {
         level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
      }
   }


   static ItemStack namedStack(String id) {
      if (id == null || id.isEmpty() || id.equals("empty")) return ItemStack.EMPTY;
      if (id.equals("stone")) return new ItemStack(Blocks.STONE.asItem());
      return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)));
   }

   static Block sentryBlock(Sentry.Kind kind) {
      return switch (kind) {
         case LIGHT -> Sentry.LIGHT.get();
         case HEAVY -> Sentry.HEAVY.get();
         case ROBOT -> Sentry.ROBOT.get();
         case RIFLE -> Sentry.RIFLE.get();
         case S50 -> Sentry.S50.get();
         case CRAM -> Sentry.CRAM.get();
         case BOFORS -> Sentry.BOFORS.get();
      };
   }

   static void writeTurrets(ServerLevel level) throws Exception {
      try (PrintWriter w = open(ORACLE, "fight_sentry_kinds",
         "id range delay shots store per defense damage eye can_item stores aa")) {
         for (Sentry.Kind k : Sentry.Kind.values()) {
            Item can = k.can();
            line(w, k.id, k.range, k.delay, k.shots, k.store, k.per, k.defense, bitsF(k.damage), bitsD(k.eye),
               can == null ? "" : BuiltInRegistries.ITEM.getKey(can).getPath(), k.stores() ? 1 : 0, k.aa() ? 1 : 0);
         }
      }
      String[] ammoItems = {"", "pistol_ammo", "rifle_ammo", "sniper_ammo", "ammo_762_box", "ammo_50bmg_can",
         "ammo_20mm_belt", "ammo_50mm_flak_can", "bmg_ammo", "stone"};
      try (PrintWriter w = open(ORACLE, "fight_sentry_ammo", "kind item empty mul")) {
         for (Sentry.Kind k : Sentry.Kind.values()) {
            for (String id : ammoItems) {
               ItemStack st = namedStack(id);
               line(w, k.id, id, st.isEmpty() ? 1 : 0, bitsF(k.ammoMul(st)));
            }
         }
      }
      BlockPos pos = new BlockPos(130, 100, 130);
      level.getChunk(8, 8);
      try (PrintWriter w = open(ORACLE, "fight_sentry_ops",
         "kind item inv_csv other_mask store count mode range own_prop engaged space add_n store_after rounds fill max_range eff_mode status working")) {
         int caseId = 0;
         for (Sentry.Kind k : Sentry.Kind.values()) {
            String ammo = k.stores() ? BuiltInRegistries.ITEM.getKey(k.can()).getPath()
               : (k == Sentry.Kind.HEAVY ? "sniper_ammo" : "rifle_ammo");
            int[][] scenarios = {
               {0, 0, 0, 0, 0, 10, 1, 0, 1, 0},
               {0, 5, 10, 0, k.stores() ? k.store / 2 : 0, 3, 2, 0, 1, 1},
               {0, 0, 0, 0, 0, 100, 2, 10, 0, 0},
               {0, 20, 0, 4, 0, 64, 0, 0, 1, 0},
               {0, 0, 0, 0, k.stores() ? Math.max(0, k.store - k.per) : 0, 1, 1, 0, 1, 0},
               {0, 3, 0, 0, 0, 50, 3, 13, 1, 0},
               {0, 0, 0, 0, 0, 5, 1, k.range + 7, 1, 0},
               {0, 0, 0, 0, 0, 5, 1, 5, 1, 0},
               {1, 0, 0, 0, 0, 5, 1, 0, 1, 0},
               {0, 2, 0, 0, 0, 2, 1, 0, 1, 0}
            };
            for (int si = 0; si < scenarios.length; si++) {
               int[] sc = scenarios[si];
               String item = si == 8 ? "stone" : ammo;
               String invCsv = sc[0] + "," + sc[1] + "," + sc[2] + "," + sc[3];
               int otherMask = (si == 8) ? 1 : 0;
               int store = k.stores() ? sc[4] : 0;
               if (!k.stores() && si == 4) store = 0;
               caseId = emitSentryOps(w, level, pos, k, caseId, item, invCsv, otherMask, store, sc[5], sc[6], sc[7], sc[8] == 1, sc[9] == 1);
            }
         }
         // range / mode sweeps on rifle and heavy
         for (int r : new int[]{0, 8, 9, 20, 36, 50}) {
            caseId = emitSentryOps(w, level, pos, Sentry.Kind.RIFLE, caseId, "ammo_762_box", "0,0,0,0", 0, 100, 5, 1, r, true, false);
         }
         for (int m : new int[]{0, 1, 2, 3}) {
            for (int own = 0; own <= 1; own++) {
               caseId = emitSentryOps(w, level, pos, Sentry.Kind.LIGHT, caseId, "rifle_ammo", "0,0,0,0", 0, 0, 5, m, 0, own == 1, false);
            }
         }
      } finally {
         level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
      }
      writeEmplaced(level);
      writeRocket(level);
   }

   static int emitSentryOps(PrintWriter w, ServerLevel level, BlockPos pos, Sentry.Kind kind, int caseId, String item,
      String invCsv, int otherMask, int store, int count, int mode, int range, boolean ownProp, boolean engaged) throws Exception {
      level.setBlock(pos, sentryBlock(kind).defaultBlockState(), 3);
      SentryBE be = (SentryBE)level.getBlockEntity(pos);
      String[] cs = invCsv.split(",", -1);
      int[] counts = new int[4];
      for (int i = 0; i < 4; i++) {
         counts[i] = Integer.parseInt(cs[i]);
         if ((otherMask & (1 << i)) != 0) {
            be.inv.setStackInSlot(i, new ItemStack(Blocks.STONE.asItem(), Math.max(1, counts[i])));
            counts[i] = Math.max(1, counts[i]);
         } else if (counts[i] > 0) {
            be.inv.setStackInSlot(i, new ItemStack(namedStack(item).getItem(), counts[i]));
         } else {
            be.inv.setStackInSlot(i, ItemStack.EMPTY);
         }
      }
      be.store = store;
      be.mode = mode;
      be.range = range;
      field(SentryBE.class, "ownProp").setBoolean(be, ownProp);
      be.engaged = engaged;
      ItemStack stack = namedStack(item);
      int space = be.ammoSpace(stack.getItem());
      int add = be.addAmmo(stack.getItem(), count);
      int storeAfter = be.store;
      int rounds = be.rounds();
      float fill = be.ammoFill();
      int maxRange = be.maxRange();
      int effMode = be.effectiveMode();
      int status = (Integer)be.data.get(6);
      int working = be.working() ? 1 : 0;
      // recompute rounds/fill after add would differ; store captured before add for stable test
      String invOut = counts[0] + "," + counts[1] + "," + counts[2] + "," + counts[3];
      line(w, kind.id, item, invOut, otherMask, store, count, mode, range, ownProp ? 1 : 0, engaged ? 1 : 0,
         space, add, storeAfter, rounds, bitsF(fill), maxRange, effMode, status, working);
      return caseId + 1;
   }

   static Emplaced newEmplaced(ServerLevel level, Gun gun) throws Exception {
      Method create = Fortify.class.getDeclaredMethod("create", Gun.class, ServerLevel.class);
      create.setAccessible(true);
      Emplaced e = (Emplaced)create.invoke(null, gun, level);
      e.setPos(0.5, 80.0, 0.5);
      return e;
   }

   static void writeEmplaced(ServerLevel level) throws Exception {
      try (PrintWriter w = open(ORACLE, "fight_emplaced_ops",
         "gun item count ammo crew per space add_n ammo_after fill defense working")) {
         Method ammoM = Fortify.class.getDeclaredMethod("ammo", Gun.class);
         ammoM.setAccessible(true);
         int caseId = 0;
         for (Gun g : Gun.values()) {
            List<Fortify.Ammo> list = (List<Fortify.Ammo>)ammoM.invoke(null, g);
            String good = BuiltInRegistries.ITEM.getKey(list.get(0).item().get()).getPath();
            String[] items = {good, "stone"};
            int[] ammos = {0, Math.min(1, g.max), Math.max(0, g.max - 1), g.max};
            int[] counts = {1, 10, 1000};
            for (String item : items) {
               for (int si = 0; si < ammos.length; si++) {
                  int count = counts[(si + (item.equals("stone") ? 1 : 0)) % counts.length];
                  for (int crew = 0; crew <= 1; crew++) {
                     Emplaced e = newEmplaced(level, g);
                     e.setAmmo(ammos[si]);
                     if (crew == 1) {
                        Zombie z = spawnZombie(level, 0.5, 80.0, 0.5);
                        e.setCrew(z);
                        z.discard();
                     }
                     ItemStack it = namedStack(item);
                     int per = e.per(it.getItem());
                     int space = e.ammoSpace(it.getItem());
                     int add = e.addAmmo(it.getItem(), count);
                     int ammoAfter = e.ammo();
                     float fill = e.ammoFill();
                     int defense = e.defenseValue();
                     int working = e.working() ? 1 : 0;
                     line(w, g.kind, item, count, ammos[si], crew, per, space, add, ammoAfter,
                        bitsF(fill), defense, working);
                     caseId++;
                  }
               }
            }
            // per for every ammo item
            for (Fortify.Ammo a : list) {
               String id = BuiltInRegistries.ITEM.getKey(a.item().get()).getPath();
               Emplaced e = newEmplaced(level, g);
               line(w, g.kind, id, 0, 0, 0, e.per(a.item().get()), e.ammoSpace(a.item().get()), 0, 0,
                  bitsF(0.0F), e.defenseValue(), 0);
               caseId++;
            }
         }
      }
      try (PrintWriter w = open(ORACLE, "fight_emplaced_tick",
         "case heat jam reload last_fired game_time tick_count heat_after jam_after reload_after")) {
         int caseId = 0;
         int[] heats = {0, 1, 50, 70, 99, 100, 120};
         int[] reloads = {0, 1, 5, 100};
         boolean[] jams = {false, true};
         long[] diffs = {0, 6, 7, 20};
         for (int h : heats) for (boolean jam : jams) for (int r : new int[]{0, 1}) for (long d : diffs) {
            int reload = reloads[(h + (jam ? 1 : 0) + r) % reloads.length];
            Emplaced e = newEmplaced(level, Gun.MG30);
            e.tickCount = 1;
            e.getEntityData().set(Emplaced.HEAT, h);
            e.getEntityData().set(Emplaced.JAM, jam);
            e.getEntityData().set(Emplaced.RELOAD, reload);
            field(Emplaced.class, "lastFired").setLong(e, 1000L - d);
            setTime(1000L);
            e.tick();
            line(w, caseId, h, jam ? 1 : 0, reload, 1000L - d, 1000L, 1,
               e.heat(), e.jammed() ? 1 : 0, e.reloading());
            caseId++;
         }
      }
      try (PrintWriter w = open(ORACLE, "fight_emplaced_shot",
         "case heat gun shot_heat jam_after")) {
         int caseId = 0;
         for (String g : new String[]{"mg_50", "mg_30"}) {
            for (int h : new int[]{0, 90, 94, 96, 98, 100, 118, 120}) {
               Emplaced e = newEmplaced(level, g.equals("mg_50") ? Gun.MG50 : Gun.MG30);
               e.getEntityData().set(Emplaced.HEAT, h);
               e.getEntityData().set(Emplaced.JAM, false);
               // emulate the heat lines of shoot without firing a ray
               int add = g.equals("mg_50") ? 4 : 2;
               int nh = Math.min(120, h + add);
               e.getEntityData().set(Emplaced.HEAT, nh);
               if (nh >= 100) e.getEntityData().set(Emplaced.JAM, true);
               line(w, caseId, h, g, e.heat(), e.jammed() ? 1 : 0);
               caseId++;
            }
         }
      }
   }

   static void writeRocket(ServerLevel level) throws Exception {
      Method speedM = RocketEntity.class.getDeclaredMethod("speed");
      speedM.setAccessible(true);
      Method orientM = RocketEntity.class.getDeclaredMethod("orient", Vec3.class);
      orientM.setAccessible(true);
      try (PrintWriter w = open(ORACLE, "fight_rocket",
         "case kind a b c speed yaw pitch")) {
         int caseId = 0;
         for (Gun g : new Gun[]{Gun.RECOILLESS, Gun.TOW, Gun.SPIKE}) {
            RocketEntity r = new RocketEntity((EntityType<?>)Fortify.ROCKET.get(), level);
            field(RocketEntity.class, "gun").set(r, g);
            double speed = (Double)speedM.invoke(r);
            line(w, caseId, g.kind, "0", "0", "0", bitsD(speed), 0, 0);
            caseId++;
         }
         double[] vs = {1,0,0, 0,0,1, -1,0,0, 0,1,0, 1,2,3, -3,-4,5};
         for (int i = 0; i < vs.length; i += 3) {
            RocketEntity r = new RocketEntity((EntityType<?>)Fortify.ROCKET.get(), level);
            Vec3 v = new Vec3(vs[i], vs[i+1], vs[i+2]);
            orientM.invoke(r, v);
            line(w, caseId, "orient", bitsD(v.x), bitsD(v.y), bitsD(v.z), 0,
               bitsF(r.getYRot()), bitsF(r.getXRot()));
            caseId++;
         }
      }
   }


   static class MarkerPlayer extends CapturePlayer {
      boolean creativeFlag;
      boolean spectatorFlag;
      MarkerPlayer(ServerLevel level, long id, String name) { super(level, id, name); }
      @Override public boolean isCreative() { return this.creativeFlag; }
      @Override public boolean isSpectator() { return this.spectatorFlag; }
   }

   static SentryBE placeSentry(ServerLevel level, BlockPos pos, Sentry.Kind kind) throws Exception {
      level.setBlock(pos, sentryBlock(kind).defaultBlockState(), 3);
      return (SentryBE)level.getBlockEntity(pos);
   }

   static Entity createEntity(ServerLevel level, String id) {
      int at = id.indexOf(':');
      String ns = at < 0 ? "minecraft" : id.substring(0, at);
      String path = at < 0 ? id : id.substring(at + 1);
      EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath(ns, path));
      return type == null ? null : type.create(level);
   }

   static void writeSentryValidity(ServerLevel level) throws Exception {
      Method validM = SentryBE.class.getDeclaredMethod("valid", Entity.class, int.class);
      validM.setAccessible(true);
      Method airM = SentryBE.class.getDeclaredMethod("airKind", Entity.class);
      airM.setAccessible(true);
      Method friendM = SentryBE.class.getDeclaredMethod("isFriend", Entity.class);
      friendM.setAccessible(true);
      Method policeM = SentryBE.class.getDeclaredMethod("isPolice", Entity.class);
      policeM.setAccessible(true);
      Field claimF = field(SentryBE.class, "claim");
      Field ownerF = findField(SecurityGuard.class, "owner");
      Field spectatorF = findField(net.minecraft.world.entity.player.Player.class, "isSpectator");
      BlockPos pos = new BlockPos(0, 80, 0);
      UUID ownerId = new UUID(0L, 7101L);
      UUID friendId = new UUID(0L, 7102L);
      try (PrintWriter w = open(ORACLE, "fight_sentry_valid",
         "case kind eff police ground claim_exists claim_contains alive spectator raider_tag air_kind is_player creative friend is_police guard_owned_by_friend is_enemy_living is_mob mob_owned mob_tamed_horse is_police_heli attacker valid")) {
         int caseId = 0;
         List<Entity> entities = new ArrayList<>();
         List<String> labels = new ArrayList<>();
         Zombie zombie = (Zombie)createEntity(level, "minecraft:zombie");
         zombie.setPos(0.5, 80.0, 10.5);
         entities.add(zombie); labels.add("zombie");
         Zombie dead = (Zombie)createEntity(level, "minecraft:zombie");
         dead.setPos(0.5, 80.0, 10.5); dead.discard();
         entities.add(dead); labels.add("dead");
         Zombie raider = (Zombie)createEntity(level, "minecraft:zombie");
         raider.setPos(0.5, 80.0, 10.5); raider.addTag("indc_raider");
         entities.add(raider); labels.add("raider");
         Pig pig = (Pig)createEntity(level, "minecraft:pig");
         pig.setPos(0.5, 80.0, 10.5);
         entities.add(pig); labels.add("pig");
         Horse horse = (Horse)createEntity(level, "minecraft:horse");
         horse.setPos(0.5, 80.0, 10.5);
         try { horse.setTamed(true); } catch (Throwable ignored) {}
         entities.add(horse); labels.add("horse");
         Wolf wolf = (Wolf)createEntity(level, "minecraft:wolf");
         wolf.setPos(0.5, 80.0, 10.5);
         try { wolf.setTame(true, true); wolf.setOwnerUUID(new UUID(0L, 7999L)); } catch (Throwable ignored) {}
         entities.add(wolf); labels.add("wolf");
         CapturePlayer ownerPlayer = new CapturePlayer(level, 7101L, "SentryOwner");
         ownerPlayer.setPos(0.5, 80.0, 10.5);
         entities.add(ownerPlayer); labels.add("owner_player");
         CapturePlayer friendPlayer = new CapturePlayer(level, 7102L, "SentryFriend");
         friendPlayer.setPos(0.5, 80.0, 10.5);
         entities.add(friendPlayer); labels.add("friend_player");
         CapturePlayer otherPlayer = new CapturePlayer(level, 7103L, "SentryOther");
         otherPlayer.setPos(0.5, 80.0, 10.5);
         entities.add(otherPlayer); labels.add("other_player");
         MarkerPlayer creativePlayer = new MarkerPlayer(level, 7104L, "SentryCreative");
         creativePlayer.setPos(0.5, 80.0, 10.5);
         creativePlayer.creativeFlag = true;
         entities.add(creativePlayer); labels.add("creative_player");
         MarkerPlayer specPlayer = new MarkerPlayer(level, 7105L, "SentrySpec");
         specPlayer.setPos(0.5, 80.0, 10.5);
         specPlayer.spectatorFlag = true;
         entities.add(specPlayer); labels.add("spectator_player");
         SecurityGuard guardFriend = (SecurityGuard)createEntity(level, "indcomplex:security_guard");
         guardFriend.setPos(0.5, 80.0, 10.5);
         if (ownerF != null) ownerF.set(guardFriend, ownerId);
         entities.add(guardFriend); labels.add("guard_owner");
         SecurityGuard guardOther = (SecurityGuard)createEntity(level, "indcomplex:security_guard");
         guardOther.setPos(0.5, 80.0, 10.5);
         if (ownerF != null) ownerF.set(guardOther, friendId);
         entities.add(guardOther); labels.add("guard_friend");
         PoliceOfficer officer = (PoliceOfficer)createEntity(level, "indcomplex:police_officer");
         officer.setPos(0.5, 80.0, 10.5);
         entities.add(officer); labels.add("officer");
         PoliceHeli policeHeli = (PoliceHeli)createEntity(level, "indcomplex:police_helicopter");
         policeHeli.setPos(0.5, 90.0, 10.5);
         entities.add(policeHeli); labels.add("police_heli");
         DroneEntity droneNone = (DroneEntity)createEntity(level, "indcomplex:drone");
         droneNone.setPos(0.5, 90.0, 10.5); droneNone.owner = null;
         entities.add(droneNone); labels.add("drone_none");
         DroneEntity droneOwn = (DroneEntity)createEntity(level, "indcomplex:drone");
         droneOwn.setPos(0.5, 90.0, 10.5); droneOwn.owner = ownerId;
         entities.add(droneOwn); labels.add("drone_owner");
         DroneEntity droneFriend = (DroneEntity)createEntity(level, "indcomplex:drone");
         droneFriend.setPos(0.5, 90.0, 10.5); droneFriend.owner = friendId;
         entities.add(droneFriend); labels.add("drone_friend");
         DroneEntity droneOther = (DroneEntity)createEntity(level, "indcomplex:drone");
         droneOther.setPos(0.5, 90.0, 10.5); droneOther.owner = new UUID(0L, 7199L);
         entities.add(droneOther); labels.add("drone_other");
         SecurityGuard gang = SecurityGuard.create(level, new BlockPos(0, 80, 10), new UUID(0L, 7198L), "stash");
         net.indcomplex.underworld.Gang.join(gang, "black_ledger");
         gang.setPos(0.5, 80.0, 10.5);
         entities.add(gang); labels.add("gang_guard");
         Entity insurgent = net.indcomplex.crime.CrimeEntities.INSURGENT.get().create(level);
         insurgent.setPos(0.5, 80.0, 10.5);
         entities.add(insurgent); labels.add("insurgent");
         Entity rpg = new RpgRocketEntity(Defense.RPG_ROCKET.get(), level);
         rpg.setPos(0.5, 90.0, 10.5); entities.add(rpg); labels.add("rpg");
         Entity tac = new TacticalMissileEntity(Defense.MISSILE.get(), level);
         tac.setPos(0.5, 90.0, 10.5); entities.add(tac); labels.add("tactical");
         Entity orb = new OrbitalRocketEntity(Defense.ROCKET.get(), level);
         orb.setPos(0.5, 90.0, 10.5); entities.add(orb); labels.add("orbital");
         Entity jetM = createEntity(level, "indcomplex:jet_missile");
         if (jetM != null) { jetM.setPos(0.5, 90.0, 10.5); entities.add(jetM); labels.add("jet_missile"); }
         Entity attack = createEntity(level, "indcomplex:attack_helicopter");
         if (attack != null) {
            attack.setPos(0.5, 90.0, 10.5); attack.setOnGround(false);
            entities.add(attack); labels.add("attack_air");
            Entity attackGround = createEntity(level, "indcomplex:attack_helicopter");
            attackGround.setPos(0.5, 70.0, 10.5); attackGround.setOnGround(true);
            entities.add(attackGround); labels.add("attack_ground");
         }
         Entity fighter = createEntity(level, "indcomplex:fighter_jet");
         if (fighter != null) {
            fighter.setPos(0.5, 90.0, 10.5); fighter.setOnGround(false);
            entities.add(fighter); labels.add("fighter_air");
         }
         Entity heli = createEntity(level, "indcomplex:helicopter");
         if (heli != null) {
            heli.setPos(0.5, 90.0, 10.5); heli.setOnGround(false);
            entities.add(heli); labels.add("heli_air");
            Entity heliFriend = createEntity(level, "indcomplex:helicopter");
            heliFriend.setPos(0.5, 90.0, 10.5); heliFriend.setOnGround(false);
            try {
               Method start = Entity.class.getMethod("startRiding", Entity.class, boolean.class);
               start.invoke(friendPlayer, heliFriend, true);
            } catch (Throwable ignored) {}
            entities.add(heliFriend); labels.add("heli_friend_pilot");
            Entity heliOther = createEntity(level, "indcomplex:helicopter");
            heliOther.setPos(0.5, 90.0, 10.5); heliOther.setOnGround(false);
            try {
               Method start = Entity.class.getMethod("startRiding", Entity.class, boolean.class);
               start.invoke(otherPlayer, heliOther, true);
            } catch (Throwable ignored) {}
            entities.add(heliOther); labels.add("heli_other_pilot");
         }
         Claim claim = new Claim(Claim.Kind.EXT, 1);
         claim.x0 = -50; claim.z0 = -50; claim.x1 = 50; claim.z1 = 50;
         claim.owner = ownerId;
         Claim otherClaim = new Claim(Claim.Kind.EXT, 2);
         otherClaim.x0 = 100; otherClaim.z0 = 100; otherClaim.x1 = 110; otherClaim.z1 = 110;
         otherClaim.owner = ownerId;
         String[] kinds = {"sentry_light", "sentry_cram", "sentry_bofors"};
         int[] effs = {1, 2, 3};
         for (int ei = 0; ei < entities.size(); ei++) {
            Entity e = entities.get(ei);
            for (String kindId : kinds) {
               Sentry.Kind kind = Sentry.Kind.valueOf(kindId.substring("sentry_".length()).toUpperCase(Locale.ROOT).replace("50", "50"));
               for (int eff : effs) {
                  for (int police = 0; police <= 1; police++) {
                     for (int ground = 0; ground <= 1; ground++) {
                        for (int ci = 0; ci < 4; ci++) {
                           SentryBE be = placeSentry(level, pos, kind);
                           be.owner = ownerId;
                           be.friends.put(friendId, "SentryFriend");
                           be.police = police == 1;
                           be.ground = ground == 1;
                           Claim useClaim = ci == 0 ? null : (ci == 1 ? claim : (ci == 2 ? otherClaim : claim));
                           claimF.set(be, useClaim);
                           int air = (Integer)airM.invoke(be, e);
                           boolean fl = (Boolean)friendM.invoke(be, e);
                           boolean pol = (Boolean)policeM.invoke(null, e);
                           boolean guardOwned = false;
                           if (e instanceof SecurityGuard g && g.getOwnerId() != null) {
                              guardOwned = g.getOwnerId().equals(be.owner) || be.friends.containsKey(g.getOwnerId());
                           }
                           boolean claimExists = useClaim != null;
                           boolean contains = useClaim != null && useClaim.contains(e.getBlockX(), e.getBlockZ());
                           boolean cream = e instanceof net.minecraft.world.entity.player.Player pl && pl.isCreative();
                           boolean result = (Boolean)validM.invoke(be, e, eff);
                           line(w, caseId, kind.id, eff, police, ground, claimExists ? 1 : 0, contains ? 1 : 0,
                              e.isAlive() ? 1 : 0, e.isSpectator() ? 1 : 0, e.getTags().contains("indc_raider") ? 1 : 0,
                              air, e instanceof ServerPlayer ? 1 : 0, cream ? 1 : 0, fl ? 1 : 0, pol ? 1 : 0,
                              guardOwned ? 1 : 0, e instanceof Enemy && e instanceof LivingEntity ? 1 : 0,
                              e instanceof Mob ? 1 : 0,
                              e instanceof OwnableEntity oe && oe.getOwnerUUID() != null ? 1 : 0,
                              e instanceof AbstractHorse h && h.isTamed() ? 1 : 0,
                              e instanceof PoliceHeli ? 1 : 0, e == gang || e == insurgent ? 1 : 0, result ? 1 : 0);
                           caseId++;
                        }
                     }
                  }
               }
            }
         }
         level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
         for (Entity e : entities) e.discard();
      }
   }


   static void writeSentryExtras(ServerLevel level) throws Exception {
      Method losM = SentryBE.class.getDeclaredMethod("los", ServerLevel.class, Entity.class);
      losM.setAccessible(true);
      Method feedM = SentryBE.class.getDeclaredMethod("feed");
      feedM.setAccessible(true);
      Method flakM = SentryBE.class.getDeclaredMethod("flak", ServerLevel.class, Vec3.class, ServerPlayer.class, int.class, Entity.class);
      flakM.setAccessible(true);
      Method validM = SentryBE.class.getDeclaredMethod("valid", Entity.class, int.class);
      validM.setAccessible(true);
      Method friendM = SentryBE.class.getDeclaredMethod("isFriend", Entity.class);
      friendM.setAccessible(true);
      Method cmdM = SentryBE.class.getDeclaredMethod("command", ServerPlayer.class, int.class, int.class, String.class);
      cmdM.setAccessible(true);
      BlockPos pos = new BlockPos(0, 80, 0);
      // line of sight
      try (PrintWriter w = open(ORACLE, "fight_sentry_los",
         "case kind bx by bz minx miny minz maxx maxy maxz los")) {
         SentryBE be = placeSentry(level, pos, Sentry.Kind.LIGHT);
         Zombie z = spawnZombie(level, 0.5, 80.0, 10.5);
         int caseId = 0;
         double[][] ps = {{0.5, 80.0, 10.5}, {0.5, 80.0, 25.5}, {25.5, 80.0, 10.5}, {10.5, 80.0, 10.5},
            {0.5, 50.0, 10.5}, {0.5, 90.0, 10.5}, {-20.5, 80.0, 10.5}, {0.5, 80.0, 19.0}, {0.5, 80.0, 21.5},
            {20.5, 80.0, 10.5}, {10.5, 100.0, 10.5}, {0.5, 65.0, 0.5}, {0.5, 61.0, 0.5}, {0.5, 71.0, 30.5}};
         for (double[] p : ps) {
            placeZombie(z, p[0], p[1], p[2]);
            boolean los = (Boolean)losM.invoke(be, level, z);
            var b = z.getBoundingBox();
            line(w, caseId, "sentry_light", pos.getX(), pos.getY(), pos.getZ(),
               bitsD(b.minX), bitsD(b.minY), bitsD(b.minZ), bitsD(b.maxX), bitsD(b.maxY), bitsD(b.maxZ), los ? 1 : 0);
            caseId++;
         }
         z.discard();
         level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
      }
      // feed loop
      try (PrintWriter w = open(ORACLE, "fight_sentry_feed",
         "case kind store inv_csv other_mask store_after inv_after_csv")) {
         int caseId = 0;
         int[][] invSets = {{0,0,0,0},{1,0,0,0},{3,2,1,0},{10,0,5,0},{500,0,0,0},{0,0,0,1}};
         for (int[] inv : invSets) {
            for (int store : new int[]{0, 500, 3500, 3999, 4000}) {
               for (int mask = 0; mask <= 1; mask++) {
                  SentryBE be = placeSentry(level, pos, Sentry.Kind.RIFLE);
                  for (int i = 0; i < 4; i++) be.inv.setStackInSlot(i, ItemStack.EMPTY);
                  Item can = Sentry.CAN_762.get();
                  int[] before = new int[4];
                  for (int i = 0; i < 4; i++) {
                     before[i] = (mask == 1 && i == 1) ? 1 : inv[i];
                     if (mask == 1 && i == 1) be.inv.setStackInSlot(i, new ItemStack(Blocks.STONE.asItem(), 1));
                     else if (inv[i] > 0) be.inv.setStackInSlot(i, new ItemStack(can, inv[i]));
                  }
                  be.store = store;
                  feedM.invoke(be);
                  String after = "";
                  for (int i = 0; i < 4; i++) {
                     if (i > 0) after += ",";
                     after += be.inv.getStackInSlot(i).getCount();
                  }
                  line(w, caseId, "sentry_rifle", store, joinInts(before), mask, be.store, after);
                  caseId++;
               }
            }
         }
         level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
      }
      // commands and friends
      CapturePlayer owner = new CapturePlayer(level, 7201L, "Commander");
      CapturePlayer friend = new CapturePlayer(level, 7202L, "Friend");
      CapturePlayer other = new CapturePlayer(level, 7203L, "Other");
      inject(owner); inject(friend); inject(other);
      try (PrintWriter w = open(ORACLE, "fight_sentry_command",
         "case is_owner action arg text init_range friend_count mode police range ground friends_count msg")) {
         String[] texts = {"Ghost", "Friend", "Commander"};
         int caseId = 0;
         for (int isOwner = 0; isOwner <= 1; isOwner++) {
            for (int action = 0; action <= 5; action++) {
               int[] args = action == 0 ? new int[]{-1, 1, 9} : (action == 2 ? new int[]{-20, -5, 5, 20} : (action == 4 ? new int[]{-1, 0, 5} : new int[]{0}));
               for (int arg : args) {
                  for (int tm = 0; tm < texts.length; tm++) {
                     int friendCount = action == 3 ? (tm == 1 ? 5 : 6) : 3;
                     int initRange = action == 2 ? (arg % 2 == 0 ? 0 : 20) : 24;
                     SentryBE be = placeSentry(level, pos, Sentry.Kind.LIGHT);
                     be.owner = owner.getUUID();
                     be.friends.clear();
                     for (int i = 0; i < friendCount; i++) be.friends.put(new UUID(0L, 9000L + i), "Dummy" + i);
                     be.mode = 1; be.police = false; be.range = initRange; be.ground = false;
                     CapturePlayer caller = isOwner == 1 ? owner : other;
                     caller.clearLog();
                     cmdM.invoke(be, caller, action, arg, texts[tm]);
                     line(w, caseId, isOwner, action, arg, texts[tm], initRange, friendCount,
                        be.mode, be.police ? 1 : 0, be.range, be.ground ? 1 : 0, be.friends.size(), caller.log());
                     caseId++;
                  }
               }
            }
         }
         for (int tm = 0; tm < texts.length; tm++) {
            for (int fc : new int[]{3, 5, 6}) {
               SentryBE be = placeSentry(level, pos, Sentry.Kind.LIGHT);
               be.owner = owner.getUUID();
               be.friends.clear();
               for (int i = 0; i < fc; i++) be.friends.put(new UUID(0L, 9000L + i), "Dummy" + i);
               be.mode = 1; be.police = false; be.range = 24; be.ground = false;
               owner.clearLog();
               cmdM.invoke(be, owner, 3, 0, texts[tm]);
               line(w, caseId, 1, 3, 0, texts[tm], 24, fc, be.mode, be.police ? 1 : 0, be.range,
                  be.ground ? 1 : 0, be.friends.size(), owner.log());
               caseId++;
            }
         }
         level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
      }
      // shared ownership/friends by player id
      try (PrintWriter w = open(ORACLE, "fight_sentry_share",
         "case owner_id friend_id target_id claim_partner is_owner can_open is_friend claim_member")) {
         Claim claim = new Claim(Claim.Kind.EXT, 3);
         claim.x0 = -10; claim.z0 = -10; claim.x1 = 10; claim.z1 = 10;
         UUID ownerU = new UUID(0L, 11L), friendU = new UUID(0L, 12L), otherU = new UUID(0L, 13L), partnerU = new UUID(0L, 14L);
         claim.owner = ownerU;
         claim.partners.put(partnerU, "Partner");
         int caseId = 0;
         long[] ids = {11, 12, 13, 14, 99};
         for (int useClaim = 0; useClaim <= 1; useClaim++) {
            for (long targetId : ids) {
               SentryBE be = placeSentry(level, pos, Sentry.Kind.LIGHT);
               be.owner = ownerU;
               be.friends.clear();
               be.friends.put(friendU, "Friend");
               field(SentryBE.class, "claim").set(be, useClaim == 1 ? claim : null);
               CapturePlayer target = new CapturePlayer(level, targetId, "P" + targetId);
               boolean isOwner = be.isOwner(target);
               boolean canOpen = be.canOpen(target);
               boolean isFriend = (Boolean)friendM.invoke(be, target);
               boolean member = useClaim == 1 && claim.isMember(new UUID(0L, targetId));
               line(w, caseId, 11, 12, targetId, 14, isOwner ? 1 : 0, canOpen ? 1 : 0, isFriend ? 1 : 0, member ? 1 : 0);
               caseId++;
            }
         }
         level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
      }
      // flak radius and selection
      try (PrintWriter w = open(ORACLE, "fight_sentry_flak",
         "case kind eff target_kind dx dy dz already valid alive dist_bits hurt_bits")) {
         int caseId = 0;
         double[] ds = {0.0, 1.0, 2.0, 3.99, 4.0, 4.001, 4.5, 5.0};
         for (String tk : new String[]{"zombie", "pig"}) {
            for (double d : ds) {
               for (int alreadyI = 0; alreadyI <= 1; alreadyI++) {
                  ProbeZombie target = new ProbeZombie(level);
                  if (tk.equals("zombie")) {
                     target.setPos(0.5 + d, 80.0, 0.5);
                  } else {
                     target.discard();
                  }
                  Entity tgt;
                  if (tk.equals("zombie")) {
                     level.addFreshEntity(target);
                     tgt = target;
                  } else {
                     Pig pig = (Pig)createEntity(level, "minecraft:pig");
                     pig.setPos(0.5 + d, 80.0, 0.5);
                     level.addFreshEntity(pig);
                     tgt = pig;
                  }
                  SentryBE be = placeSentry(level, pos, Sentry.Kind.BOFORS);
                  be.owner = new UUID(0L, 7011L);
                  Vec3 at = new Vec3(0.5, 80.5, 0.5);
                  boolean valid = (Boolean)validM.invoke(be, tgt, 1);
                  double dist = tgt.getBoundingBox().getCenter().distanceTo(at);
                  probeHurts.clear();
                  flakM.invoke(be, level, at, null, 1, alreadyI == 1 ? tgt : null);
                  int hurtBits = 0;
                  if (!probeHurts.isEmpty()) {
                     String h = probeHurts.get(0);
                     hurtBits = Integer.parseInt(h.substring(h.indexOf(':') + 1));
                  }
                  line(w, caseId, "sentry_bofors", 1, tk, bitsD(d), 0, 0, alreadyI,
                     valid ? 1 : 0, tgt.isAlive() ? 1 : 0, bitsD(dist), hurtBits);
                  tgt.discard();
                  caseId++;
               }
            }
         }
         level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
      }
      // rocket tick and boom (no entities)
      Method launchM = RocketEntity.class.getDeclaredMethod("launch", ServerLevel.class, Emplaced.class, Entity.class, ServerPlayer.class, Entity.class, Vec3.class, Vec3.class);
      launchM.setAccessible(true);
      try (PrintWriter w = open(ORACLE, "fight_rocket_tick",
         "case kind px py pz dx dy dz ticks last_x last_y last_z exploded expl_center expl_radius trace")) {
         int caseId = 0;
         Vec3[] ats = {new Vec3(50.5, 90.0, 50.0), new Vec3(50.5, 70.0, 50.0), new Vec3(50.5, 65.0, 50.0)};
         Vec3[] dirs = {new Vec3(0.0, -1.0, 0.0), new Vec3(0.2, -1.0, 0.3).normalize(), new Vec3(0.6, 0.0, 0.8).normalize()};
         for (Gun g : new Gun[]{Gun.RECOILLESS, Gun.TOW, Gun.SPIKE}) {
            for (int ai = 0; ai < ats.length; ai++) {
               Vec3 at = ats[ai];
               Vec3 dir = dirs[ai];
               clearProjectiles(level);
               List<Entity> all = new ArrayList<>();
               for (Entity e : level.getAllEntities()) if (e instanceof RocketEntity) all.add(e);
               for (Entity e : all) e.discard();
               Emplaced from = newEmplaced(level, g);
               launchM.invoke(null, level, from, null, null, null, at, dir);
               RocketEntity rocket = null;
               for (Entity e : level.getAllEntities()) if (e instanceof RocketEntity) rocket = (RocketEntity)e;
               explosions.clear();
               StringBuilder trace = new StringBuilder();
               int ticks = 0;
               while (ticks < 200 && rocket != null && !rocket.isRemoved()) {
                  rocket.tick();
                  ticks++;
                  if (trace.length() > 0) trace.append('|');
                  trace.append(ticks).append(':').append(bitsD(rocket.getX())).append(':').append(bitsD(rocket.getY())).append(':').append(bitsD(rocket.getZ()));
               }
               double lx = rocket == null ? 0.0 : rocket.getX();
               double ly = rocket == null ? 0.0 : rocket.getY();
               double lz = rocket == null ? 0.0 : rocket.getZ();
               String center = "";
               String radius = "";
               if (!explosions.isEmpty()) {
                  String[] ex = explosions.get(0).split(",");
                  center = ex[0] + "," + ex[1] + "," + ex[2];
                  radius = ex[3];
               }
               line(w, caseId, g.kind, bitsD(at.x), bitsD(at.y), bitsD(at.z), bitsD(dir.x), bitsD(dir.y), bitsD(dir.z),
                  ticks, bitsD(lx), bitsD(ly), bitsD(lz), explosions.isEmpty() ? 0 : 1, center, radius, trace.toString());
               if (rocket != null) rocket.discard();
               caseId++;
            }
         }
      }
   }


   static final class ZeroRandom implements net.minecraft.util.RandomSource {
      public net.minecraft.util.RandomSource fork() { return this; }
      public net.minecraft.world.level.levelgen.PositionalRandomFactory forkPositional() { return null; }
      public void setSeed(long s) {}
      public int nextInt() { return 0; }
      public int nextInt(int b) { return 0; }
      public long nextLong() { return 0L; }
      public boolean nextBoolean() { return false; }
      public float nextFloat() { return 0.0F; }
      public double nextDouble() { return 0.0; }
      public double nextGaussian() { return 0.0; }
   }

   static void writeEmplacedMulti(ServerLevel level) throws Exception {
      Method rayM = Emplaced.class.getDeclaredMethod("ray", ServerLevel.class, ServerPlayer.class, Vec3.class, Vec3.class);
      rayM.setAccessible(true);
      Field randomF = findField(net.minecraft.world.entity.Entity.class, "random");
      try (PrintWriter w = open(ORACLE, "fight_emplaced_ray",
         "case kind ids hit_log")) {
         int caseId = 0;
         for (String gunKind : new String[]{"mg_50", "mg_30"}) {
            Gun gun = gunKind.equals("mg_50") ? Gun.MG50 : Gun.MG30;
            Emplaced e = newEmplaced(level, gun);
            if (randomF != null) randomF.set(e, new ZeroRandom());
            List<ProbeZombie> probes = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
               ProbeZombie z = new ProbeZombie(level);
               z.setPos(5.0 + i * 5.0, 80.0, 0.5);
               level.addFreshEntity(z);
               probes.add(z);
            }
            probeHurts.clear();
            Vec3 look = new Vec3(1.0, 0.0, 0.0);
            rayM.invoke(e, level, null, new Vec3(1.5, 80.95, 0.5), look);
            String ids = "";
            for (int i = 0; i < probes.size(); i++) {
               if (i > 0) ids += ",";
               ids += probes.get(i).getId();
            }
            line(w, caseId, gunKind, ids, String.join("|", probeHurts));
            for (ProbeZombie z : probes) z.discard();
            caseId++;
         }
      }
   }

   /** One sentry ticked by the original for 60 ticks a case: aim, turn, scan, cooldown, ammo and every hit, with the level's random reseeded per tick. */
   static void writeSentryFire(ServerLevel level) throws Exception {
      Method tickM = SentryBE.class.getDeclaredMethod("serverTick", ServerLevel.class);
      tickM.setAccessible(true);
      String[] ints = {"cooldown", "scan"};
      BlockPos pos = new BlockPos(0, 80, 0);
      clearMobs(level);
      ProbeZombie[] zs = {new ProbeZombie(level), new ProbeZombie(level)};
      for (ProbeZombie z : zs) { z.setPos(0.5, 80.0, 200.5); level.addFreshEntity(z); }
      try (PrintWriter w = open(ORACLE, "fight_sentry_fire",
         "case kind move tick time seed z1 z2 yaw pitch cooldown scan aim_yaw aim_pitch last_fire store inv no_ammo engaged target hits")) {
         int caseId = 0;
         for (Sentry.Kind kind : Sentry.Kind.values()) for (String move : new String[]{"still", "orbit", "wall", "pair", "dry", "empty"}) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            SentryBE be = placeSentry(level, pos, kind);
            be.ground = true;
            boolean dry = move.equals("dry");
            Item ammo = kind.stores() ? kind.can() : GunType.ASSAULT.ammo();
            if (kind.stores()) be.store = dry ? 5 : 600;
            else {
               Item other = kind == Sentry.Kind.HEAVY ? GunType.SNIPER.ammo() : GunType.PISTOL.ammo();
               be.inv.setStackInSlot(1, new ItemStack(other, dry ? 1 : 3));
               be.inv.setStackInSlot(2, new ItemStack(ammo, dry ? 1 : 40));
            }
            for (int t = 0; t < 60; t++) {
               double a = Math.PI * 2 * t / 60.0;
               switch (move) {
                  case "orbit" -> { zs[0].setPos(0.5 + 12 * Math.cos(a), 80.0 + t * 0.1, 0.5 + 12 * Math.sin(a)); zs[1].setPos(0.5, 80.0, 200.5); }
                  case "wall" -> { zs[0].setPos(4.5, 80.0, t < 25 || t > 45 ? 15.5 : 23.5); zs[1].setPos(0.5, 80.0, 200.5); }
                  case "pair" -> { zs[0].setPos(-9.5, 80.0, 3.5 + (t < 30 ? 0 : 100)); zs[1].setPos(-12.5, 80.0, 4.5); }
                  case "empty" -> { zs[0].setPos(0.5, 80.0, 200.5); zs[1].setPos(0.5, 80.0, 200.5); }
                  default -> { zs[0].setPos(-3.5, 80.0, 14.5); zs[1].setPos(0.5, 80.0, 200.5); }
               }
               long seed = caseId * 1000L + t, time = NOW + t;
               setTime(time);
               level.random.setSeed(seed);
               probeHurts.clear();
               tickM.invoke(be, level);
               UUID target = (UUID)field(SentryBE.class, "target").get(be);
               int[] inv = new int[4];
               for (int i = 0; i < 4; i++) inv[i] = be.inv.getStackInSlot(i).getCount();
               List<String> hits = new ArrayList<>();
               for (String h : probeHurts) hits.add((h.startsWith(zs[0].getId() + ":") ? "1" : "2") + h.substring(h.indexOf(':')));
               line(w, caseId, kind.id, move, t, time, seed,
                  bitsD(zs[0].getX()) + "," + bitsD(zs[0].getY()) + "," + bitsD(zs[0].getZ()),
                  bitsD(zs[1].getX()) + "," + bitsD(zs[1].getY()) + "," + bitsD(zs[1].getZ()),
                  bitsF((Float)field(SentryBE.class, "curYaw").get(be)), bitsF((Float)field(SentryBE.class, "curPitch").get(be)),
                  field(SentryBE.class, ints[0]).get(be), field(SentryBE.class, ints[1]).get(be),
                  bitsF(be.aimYaw), bitsF(be.aimPitch), be.lastFire, be.store, joinInts(inv), be.noAmmo ? 1 : 0, be.engaged ? 1 : 0,
                  target == null ? 0 : target.equals(zs[0].getUUID()) ? 1 : 2, String.join("|", hits));
            }
            caseId++;
         }
      }
      for (ProbeZombie z : zs) z.discard();
      level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
      setTime(NOW);
   }

   static String vec(Vec3 v) { return bitsD(v.x) + "," + bitsD(v.y) + "," + bitsD(v.z); }

   static void writeDroneFlight(ServerLevel level) throws Exception {
      Method tickM = DroneEntity.class.getDeclaredMethod("serverTick");
      tickM.setAccessible(true);
      clearMobs(level);
      for (int x = -16; x <= 16; x++) for (int z = -16; z <= 16; z++) level.getChunk(x, z);
      CapturePlayer p = new CapturePlayer(level, 7301L, "DronePilot");
      inject(p);
      ProbeZombie zombie = new ProbeZombie(level);
      zombie.setPos(0.5, 61.0, 200.5);
      level.addFreshEntity(zombie);
      String[][] moves = {
         {"fly", "wall", "land", "empty", "lost", "idle"},
         {"fly", "wall", "zombie", "action", "empty", "slow"},
         {"fly", "idle", "home", "land", "crash", "empty", "lost"}};
      try (PrintWriter w = open(ORACLE, "fight_drone_flight",
         "case kind move tick start yaw0 pitch0 battery0 owner range zombie input pos yaw pitch roll speed throttle thrust battery landed piloted returning end")) {
         int caseId = 0;
         for (net.indcomplex.drones.DroneType type : net.indcomplex.drones.DroneType.values()) for (String move : moves[type.ordinal()]) {
            boolean uav = type.fixedWing;
            java.util.Random r = new java.util.Random(caseId + 40L);
            p.setPos(0.5, 61.0, 0.5);
            zombie.setPos(0.5, 61.0, move.equals("zombie") ? 12.5 : 200.5);
            float battery = move.equals("empty") ? (uav ? 0.0015f : 0.004f) : move.equals("home") ? 0.12f : 0.9f;
            boolean ground = !uav && move.equals("fly");
            Vec3 start = new Vec3(0.5, ground ? 61.0 : move.equals("zombie") ? 62.0 : uav ? (move.equals("land") ? 64.0 : move.equals("lost") ? 110.0 : 82.0) : 68.0, uav ? -20.5 : 0.5);
            float yaw0 = move.equals("home") ? 120f : uav && move.equals("fly") ? 35f : uav ? 180f : 0f, pitch0 = uav ? -5f : 0f;
            DroneEntity d = new DroneEntity(net.indcomplex.drones.Drones.DRONE.get(), level);
            d.setup(type, p, battery);
            d.moveTo(start.x, start.y, start.z, yaw0, pitch0);
            if (uav) d.launch(); else d.setLanded(ground);
            level.addFreshEntity(d);
            boolean flown = !move.equals("idle") && !move.equals("home");
            if (flown) net.indcomplex.drones.DroneControl.enter(p, d);
            int ticks = move.equals("idle") ? 760 : uav ? 260 : 140, every = move.equals("idle") ? 20 : 1;
            float f = 0, s = 0, u = 0, yaw = yaw0, pitch = 0;
            for (int t = 0; t < ticks; t++) {
               String input = "";
               boolean action = false;
               switch (move) {
                  case "fly" -> {
                     if (t % 12 == 0) {
                        f = r.nextInt(3) - 1; s = r.nextInt(3) - 1; u = t < 24 ? 1 : r.nextInt(3) - 1;
                        yaw += r.nextFloat() * 160 - 80; pitch = r.nextFloat() * 70 - (uav ? 45 : 35);
                     }
                  }
                  case "wall", "zombie" -> f = 1;
                  case "land" -> { f = uav ? -1 : t < 10 ? 1 : 0; u = -1; pitch = uav ? 6 : 0; }
                  case "empty" -> { f = 1; s = 0.4f; pitch = 3; }
                  case "lost" -> { f = 0.5f; s = 1; if (t == 40) p.setPos(400.5, 61.0, 0.5); if (t == 160) p.setPos(0.5, 61.0, 0.5); }
                  case "action" -> { f = 0.5f; u = 0.5f; action = t == 25; }
                  case "slow" -> { f = 0.1f; pitch = 60; u = -0.2f; }
                  case "crash" -> { pitch = 40; f = 1; }
                  default -> {}
               }
               if (flown && !(move.equals("fly") && t % 60 >= 40)) {
                  d.setInput(f, s, u, yaw, pitch, action);
                  input = bitsF(f) + "," + bitsF(s) + "," + bitsF(u) + "," + bitsF(yaw) + "," + bitsF(pitch) + "," + (action ? 1 : 0);
               }
               d.tickCount++;
               explosions.clear();
               tickM.invoke(d);
               String end = !d.isRemoved() ? "" : explosions.isEmpty() ? "crash" : "detonate";
               if (t % every == every - 1 || every == 1 || d.isRemoved())
                  line(w, caseId, type.name(), move, t, vec(start), bitsF(yaw0), bitsF(pitch0), bitsF(battery), vec(p.position()), d.range(),
                     vec(zombie.position()), input, vec(d.position()), bitsF(d.getYRot()), bitsF(d.getXRot()), bitsF(d.bank()),
                     bitsF((Float)field(DroneEntity.class, "speed").get(d)), bitsF(d.throttle()), bitsF(d.thrust()), bitsF(d.battery()),
                     d.isLanded() ? 1 : 0, d.pilot() != null ? 1 : 0, d.autoReturn() ? 1 : 0, end);
               if (d.isRemoved()) break;
            }
            net.indcomplex.drones.DroneControl.exit(p, 0);
            d.discard();
            for (ItemEntity it : level.getEntitiesOfClass(ItemEntity.class, new AABB(-300, 0, -300, 300, 200, 300))) it.discard();
            caseId++;
         }
      }
      zombie.discard();
      remove(p);
      clearMobs(level);
   }
   static String floats(float[] v) { return bitsF(v[0]) + "," + bitsF(v[1]) + "," + bitsF(v[2]); }

   /** Where hands, muzzle and attachments sit on every gun model, in model pixels. */
   static void writeGunView() throws Exception {
      try (PrintWriter w = open(FIGHT, "gun_view",
         "gun scale_bits grip_r grip_l muzzle eject optic muzzle_mount under optic_ok under_ok zoom_bits bolt pump scoped rocket has_mag mag_pt bolt_pt sight_y_bits bolt_travel_bits flash_bits ads_fov_bits reload")) {
         List<String> ids = new ArrayList<>();
         for (GunType g : GunType.values()) ids.add(g.id);
         ids.add("rpg_launcher");
         ids.add("manpads");
         for (String id : ids) {
            var v = net.indcomplex.client.arsenal.GunGeo.GEO.get(id);
            line(w, id, bitsF(v.scale()), floats(v.gripR()), floats(v.gripL()), floats(v.muzzle()), floats(v.eject()), floats(v.optic()),
               floats(v.muzzleMount()), floats(v.under()), v.opticOk() ? 1 : 0, v.underOk() ? 1 : 0, bitsF(v.builtinZoom()), v.boltAction() ? 1 : 0,
               v.pump() ? 1 : 0, v.scoped() ? 1 : 0, v.rocket() ? 1 : 0, v.hasMag() ? 1 : 0,
               floats(v.magPt()), floats(v.boltPt()), bitsF(v.sightY()), bitsF(v.boltTravel()), bitsF(v.flash()), bitsF(v.adsFov()), v.reload());
         }
      }
   }

   static void writeBench(ServerLevel level) throws Exception {
      CapturePlayer p = new CapturePlayer(level, 7302L, "Gunsmith");
      java.util.Random r = new java.util.Random(77L);
      List<List<String>> lists = List.of(Attach.OPTICS, Attach.MUZZLES, Attach.UNDERS, List.of("1"), Attach.CAMOS);
      try (PrintWriter w = open(ORACLE, "fight_bench",
         "gun mount choice optic muzzle under ext camo mag creative has optic2 muzzle2 under2 ext2 camo2 mag2 taken given message")) {
         for (GunType g : GunType.values()) for (int n = 0; n < 60; n++) {
            int cat = n % 5;
            List<String> list = lists.get(cat);
            int choice = r.nextInt(cat == 4 ? list.size() : list.size() + 1);
            String value = cat == 4 ? list.get(choice) : cat == 3 ? "" + choice : choice == 0 ? "" : list.get(choice - 1);
            String need = cat == 3 ? "extended_mag" : value;
            int o = r.nextInt(5), m = r.nextInt(3), u = r.nextInt(3), c = r.nextInt(7);
            boolean ext = r.nextBoolean(), creative = r.nextInt(4) == 0, has = r.nextInt(3) > 0;
            ItemStack gun = new ItemStack(DefItems.GUNS.get(g).get());
            gun.set(Arsenal.ATTACH.get(), new Attach(o == 0 ? "" : Attach.OPTICS.get(o - 1), m == 0 ? "" : Attach.MUZZLES.get(m - 1),
               u == 0 ? "" : Attach.UNDERS.get(u - 1), ext, Attach.CAMOS.get(c)));
            int mag = GunItem.capacity(gun);
            gun.set(Defense.MAG.get(), mag);
            p.getInventory().clearContent();
            p.setItemInHand(InteractionHand.MAIN_HAND, gun);
            p.getAbilities().instabuild = creative;
            var item = ArsItems.ATTACH.get(need);
            if (has && item != null) p.getInventory().setItem(20, new ItemStack(item.get(), 2));
            p.clearLog();
            net.indcomplex.arsenal.Bench.apply(p, cat, value);
            Attach a = Attach.of(gun);
            List<String> taken = new ArrayList<>(), given = new ArrayList<>();
            for (var e : ArsItems.ATTACH.entrySet()) {
               int before = has && e.getKey().equals(need) ? 2 : 0, now = p.getInventory().countItem(e.getValue().get());
               if (now < before) taken.add(e.getKey()); else if (now > before) given.add(e.getKey());
            }
            line(w, g.id, cat, choice, o, m, u, ext ? 1 : 0, c, mag, creative ? 1 : 0, has ? 1 : 0,
               Attach.OPTICS.indexOf(a.optic()) + 1, Attach.MUZZLES.indexOf(a.muzzle()) + 1, Attach.UNDERS.indexOf(a.under()) + 1, a.extMag() ? 1 : 0,
               Attach.CAMOS.indexOf(a.camo()), gun.get(Defense.MAG.get()), String.join("|", taken), String.join("|", given), p.log());
         }
      }
      p.discard();
   }
   /** Random keys in the original power suit, one row per tick: what the wearer did, then everything the suit changed. */
   static void writeSuit(ServerLevel level) throws Exception {
      Class<?> suit = net.indcomplex.armor.SuitAbilities.class;
      Method inputM = suit.getDeclaredMethod("input", ServerPlayer.class, int.class, int.class);
      Method tickM = suit.getDeclaredMethod("playerTick", PlayerTickEvent.Post.class);
      Method missilesM = suit.getDeclaredMethod("serverTick", net.neoforged.neoforge.event.tick.ServerTickEvent.Post.class);
      for (Method m : new Method[]{inputM, tickM, missilesM}) m.setAccessible(true);
      java.util.Random suitRandom = (java.util.Random)field(suit, "RND").get(null);
      List<?> missiles = (List<?>)field(suit, "MISSILES").get(null);
      Map<?, ?> states = (Map<?, ?>)field(suit, "STATE").get(null);
      Field water = findField(Entity.class, "wasTouchingWater");
      clearMobs(level);
      CapturePlayer p = new CapturePlayer(level, 7303L, "SuitWearer");
      inject(p);
      ProbeZombie[] zs = {new ProbeZombie(level), new ProbeZombie(level), new ProbeZombie(level)};
      for (ProbeZombie z : zs) { z.setPos(0.5, 61.0, 6.5); level.addFreshEntity(z); }
      EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
      ArmorItem.Type[] types = {ArmorItem.Type.HELMET, ArmorItem.Type.CHESTPLATE, ArmorItem.Type.LEGGINGS, ArmorItem.Type.BOOTS};
      try (PrintWriter w = open(ORACLE, "fight_suit",
         "case tick now seed act arg pieces mods creative ground water flying sprint walk sneak grenades energy0 pos vel0 eye look zombies "
         + "vel energy on weapon double_used slamming spin air jump_at double_at slam_at missiles_at blaster_at grenade_at say hits knocks missiles booms")) {
         for (int c = 0; c < 4; c++) {
            java.util.Random r = new java.util.Random(900L + c);
            states.clear(); missiles.clear();
            int mods = c == 1 ? 0 : 3, pieces = 4, energy = c == 2 ? 2600 : 12000, air = 0;
            boolean creative = c == 1;
            for (int i = 0; i < 4; i++) p.setItemSlot(slots[i], new ItemStack(Armor.SETS.get(ArmorTier.EXO).get(types[i]).get()));
            Armor.chest(p).set(net.indcomplex.armor.SuitAbilities.MODS.get(), mods);
            p.getAbilities().instabuild = creative;
            int act = -1, arg = 0, hold = 0;
            for (int t = 0; t < 500; t++) {
               long now = NOW + 200 + t, seed = c * 10000L + t;
               setTime(now);
               p.tickCount = t;
               if (t % 100 == 0) Armor.setEnergy(Armor.chest(p), energy);
               if (c == 3 && t == 250) p.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
               if (c == 3 && t == 300) p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Armor.SETS.get(ArmorTier.EXO).get(ArmorItem.Type.BOOTS).get()));
               pieces = c == 3 && t >= 250 && t < 300 ? 3 : 4;
               // hops of 40 ticks: 14 on the ground, 26 in the air
               int phase = t % 40;
               boolean ground = phase < 14, inWater = r.nextInt(40) == 0, flying = r.nextInt(30) == 0, sprint = r.nextInt(3) == 0;
               boolean walk = r.nextBoolean(), sneak = !ground && phase > 24 && (t / 40) % 2 == 1;
               double y = ground ? 61.0 : 61.0 + 14.0 * Math.sin((phase - 13) / 27.0 * Math.PI);
               p.setPos(0.5 + r.nextInt(3), y, 0.5);
               p.setOnGround(ground);
               water.setBoolean(p, inWater);
               p.getAbilities().flying = flying;
               p.setSprinting(sprint);
               p.zza = walk ? 1f : 0f;
               p.setShiftKeyDown(sneak);
               p.setXRot(r.nextFloat() * 40 - 15); p.setYRot(r.nextFloat() * 60 - 30);
               Vec3 vel0 = new Vec3(r.nextDouble() - 0.5, r.nextDouble() - 0.5, r.nextDouble() - 0.5);
               p.setDeltaMovement(vel0);
               p.fallDistance = 0;
               int grenades = r.nextInt(5) == 0 ? 0 : 3;
               p.getInventory().setItem(20, grenades == 0 ? ItemStack.EMPTY : new ItemStack(net.indcomplex.armor.SuitAbilities.GRENADE_40MM.get(), grenades));
               zs[0].setPos(0.5, 61.0, 6.5); zs[1].setPos(3.5, 61.0, 2.5); zs[2].setPos(-2.5, 61.0, 14.5);
               if (hold > 0) hold--;
               else {
                  int roll = r.nextInt(12);
                  act = roll < 8 ? roll : roll < 11 ? 6 : -1;
                  arg = act == 0 ? r.nextInt(30) : act == 6 ? r.nextInt(2) : 0;
                  hold = act == 6 ? 24 : act == 2 ? 6 : act == 5 ? 0 : r.nextInt(3);
                  if (act == 5 && r.nextInt(3) > 0) act = 6;
               }
               int energy0 = Armor.energy(Armor.chest(p));
               p.clearLog(); probeHurts.clear(); probeKbs.clear(); explosions.clear();
               Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
               String zombies = "";
               for (ProbeZombie z : zs) zombies += (zombies.isEmpty() ? "" : "|") + vec(z.position());
               suitRandom.setSeed(seed);
               if (act >= 0) inputM.invoke(null, p, act, arg);
               tickM.invoke(null, new PlayerTickEvent.Post(p));
               suitRandom.setSeed(seed + 1);
               missilesM.invoke(null, new net.neoforged.neoforge.event.tick.ServerTickEvent.Post(() -> true, level.getServer()));
               Object s = states.get(p.getUUID());
               List<String> flights = new ArrayList<>(), hits = new ArrayList<>(), knocks = new ArrayList<>();
               for (Object m : missiles) if (field(m.getClass(), "live").getBoolean(m))
                  flights.add(vec((Vec3)field(m.getClass(), "pos").get(m)) + "," + vec((Vec3)field(m.getClass(), "vel").get(m)));
               for (int i = 0; i < 3; i++) {
                  for (String h : probeHurts) if (h.startsWith(zs[i].getId() + ":")) hits.add((i + 2) + h.substring(h.indexOf(':')));
                  for (String h : probeKbs) if (h.startsWith(zs[i].getId() + ":")) knocks.add((i + 2) + h.substring(h.indexOf(':')));
               }
               Class<?> sc = s.getClass();
               line(w, c, t, now, seed, act, arg, pieces, mods, creative ? 1 : 0, ground ? 1 : 0, inWater ? 1 : 0, flying ? 1 : 0, sprint ? 1 : 0,
                  walk ? 1 : 0, sneak ? 1 : 0, grenades, energy0, vec(p.position()), vec(vel0), vec(eye), vec(look), zombies,
                  vec(p.getDeltaMovement()), Armor.energy(Armor.chest(p)), field(sc, "on").getBoolean(s) ? 1 : 0, field(sc, "sel").get(s),
                  field(sc, "dblUsed").getBoolean(s) ? 1 : 0, field(sc, "slamming").getBoolean(s) ? 1 : 0, field(sc, "spin").get(s),
                  field(sc, "airTicks").get(s), field(sc, "jumpCd").get(s), field(sc, "dblCd").get(s), field(sc, "slamCd").get(s),
                  field(sc, "missCd").get(s), field(sc, "blastCd").get(s), field(sc, "glCd").get(s), p.log(), String.join("|", hits),
                  String.join("|", knocks), String.join("|", flights), String.join("|", explosions));
            }
         }
      }
      states.clear(); missiles.clear();
      for (ProbeZombie z : zs) z.discard();
      remove(p);
      clearMobs(level);
      setTime(NOW);
   }
   /** Two players, two alarm sites and random alarms in the original Alarms and Wanted, one row per step. */
   static void writeSecurity(ServerLevel level) throws Exception {
      Class<?> alarms = net.indcomplex.security.Alarms.class, wanted = net.indcomplex.security.Wanted.class;
      Method tickM = wanted.getDeclaredMethod("tick", PlayerTickEvent.Post.class);
      Method wavesM = alarms.getDeclaredMethod("tick", net.neoforged.neoforge.event.tick.ServerTickEvent.Post.class);
      Method fadeM = wanted.getDeclaredMethod("tag", net.minecraft.world.entity.player.Player.class);
      for (Method m : new Method[]{tickM, wavesM, fadeM}) m.setAccessible(true);
      Map<?, ?> sites = (Map<?, ?>)field(alarms, "SITES").get(null);
      Map<?, ?> alerts = (Map<?, ?>)field(alarms, "ALERT").get(null);
      List<?> pending = (List<?>)field(alarms, "PENDING").get(null);
      clearMobs(level);
      sites.clear(); alerts.clear(); pending.clear();
      CapturePlayer[] ps = {new CapturePlayer(level, 7311L, "ThiefA"), new CapturePlayer(level, 7312L, "ThiefB")};
      for (CapturePlayer p : ps) { inject(p); p.setPos(0.5, 61.0, 0.5); }
      BlockPos[] places = {new BlockPos(4, 61, 4), new BlockPos(-8, 61, -8)};
      java.util.Random r = new java.util.Random(4242L);
      AABB all = new AABB(-200, 0, -200, 200, 200, 200);
      try (PrintWriter w = open(ORACLE, "fight_security",
         "step now op player place radius site least add guards safe heists stars fade alert say spawned pending made")) {
         for (int n = 0; n < 900; n++) {
            long now = 5000L + n * 20L;
            setTime(now);
            int who = r.nextInt(2), place = r.nextInt(2), radius = 20 + r.nextInt(60), least = r.nextInt(4), add = r.nextInt(3) - 1;
            boolean site = r.nextInt(4) > 0;
            int roll = r.nextInt(40);
            String op = roll == 0 ? "alarm" : roll == 1 ? "raise" : roll == 2 && r.nextInt(3) == 0 ? "clear" : "tick";
            CapturePlayer p = ps[who];
            for (CapturePlayer q : ps) q.clearLog();
            if (r.nextInt(12) == 0) for (SecurityGuard g : level.getEntitiesOfClass(SecurityGuard.class, all)) g.discard();
            int guards = level.getEntitiesOfClass(SecurityGuard.class, new AABB(places[place]).inflate(70)).size();
            switch (op) {
               case "alarm" -> net.indcomplex.security.Alarms.raise(level, places[place], p, radius, site, least);
               case "raise" -> net.indcomplex.security.Wanted.raise(p, least, add);
               case "clear" -> net.indcomplex.security.Wanted.clear(p);
               default -> {
                  for (SecurityGuard g : level.getEntitiesOfClass(SecurityGuard.class, all)) { g.forgive(ps[0].getUUID()); g.forgive(ps[1].getUUID()); }
                  p.tickCount = 7 + 20 * n;
                  tickM.invoke(null, new PlayerTickEvent.Post(p));
               }
            }
            int before = level.getEntitiesOfClass(SecurityGuard.class, all).size();
            wavesM.invoke(null, new net.neoforged.neoforge.event.tick.ServerTickEvent.Post(() -> true, level.getServer()));
            int made = level.getEntitiesOfClass(SecurityGuard.class, all).size() - before;
            List<Integer> spawned = new ArrayList<>();
            for (Object s : sites.values()) spawned.add(field(s.getClass(), "spawned").getInt(s));
            Collections.sort(spawned);
            List<String> say = new ArrayList<>();
            for (String m : p.bar) if (!m.contains("reinforcements")) say.add(m);
            var tag = (net.minecraft.nbt.CompoundTag)fadeM.invoke(null, p);
            Object alert = alerts.get(p.getUUID());
            line(w, n, now, op, who + 1, place, radius, site ? 1 : 0, least, add, guards,
               net.indcomplex.rules.Rules.inSpawnArea(level, places[place]) ? 1 : 0, net.indcomplex.security.SecConfig.heists() ? 1 : 0,
               tag.getInt("l"), tag.getInt("t"), alert == null ? 0 : alert, String.join("|", say), joinInts(spawned.stream().mapToInt(x -> x).toArray()),
               pending.size(), made);
         }
      }
      sites.clear(); alerts.clear(); pending.clear();
      for (SecurityGuard g : level.getEntitiesOfClass(SecurityGuard.class, all)) g.discard();
      for (CapturePlayer p : ps) remove(p);
      setTime(NOW);
   }
   static void writeLoot() throws Exception {
      Method valueM = net.indcomplex.security.SecItems.class.getDeclaredMethod("value", ItemStack.class);
      try (PrintWriter w = open(ORACLE, "fight_loot", "stash seed loot fence")) {
         for (int stash = 0; stash < 6; stash++) for (int n = 0; n < 200; n++) {
            long seed = stash * 1000L + n;
            var r = net.minecraft.util.RandomSource.create(seed);
            var kinds = net.indcomplex.security.Loot.ShelfKind.values();
            List<ItemStack> loot = stash == 0 ? net.indcomplex.security.Loot.cargo(r) : stash == 1 ? net.indcomplex.security.Loot.cash(r)
               : net.indcomplex.security.Loot.shelf(kinds[stash - 2], r);
            List<String> cells = new ArrayList<>();
            long total = 0;
            for (ItemStack s : loot) {
               long value = (Long)valueM.invoke(null, s);
               total += value;
               cells.add(BuiltInRegistries.ITEM.getKey(s.getItem()).getPath() + ":" + s.getCount() + ":" + value / s.getCount());
            }
            line(w, stash, seed, String.join("|", cells), Math.round(total * net.indcomplex.security.FenceDeskBlock.RATE));
         }
      }
   }
   static void run(ServerLevel level) throws Exception {
      setTime(NOW);
      System.out.println("ICFIGHTORACLE ground=" + level.getBlockState(new BlockPos(0, 60, 0)).getBlock()
         + " air=" + level.getBlockState(new BlockPos(0, 61, 0)).getBlock());
      addWall(level);
      writeTables();
      writeRng();
      writeGunCapacity();
      writeMinigun(level);
      writeGunFire(level);
      writeReload(level);
      writeGrenadeThrow(level);
      writeGrenade(level);
      writeRpg(level);
      writeTactical(level);
      writeOrbital(level);
      writeSam(level);
      writeLaunchItems(level);
      writeSamLock(level);
      writeGrenadeFlight(level);
      writeDmg(level);
      writeDmgMisc(level);
      writeBlast(level);
      writeArmorPieces(level);
      writeArmorExoUse(level);
      writeArmorIncoming(level);
      writeArmorFall(level);
      writeArmorNvg(level);
      writeArmorAutoLoad(level);
      writeArmorTick(level);
      writeArmorStation(level);
      writeTurrets(level);
      writeSentryValidity(level);
      writeSentryExtras(level);
      writeEmplacedMulti(level);
      writeSentryFire(level);
      writeDroneFlight(level);
      writeGunView();
      writeBench(level);
      writeSuit(level);
      writeSecurity(level);
      writeLoot();
      System.out.println("ICFIGHTORACLE done");
   }
}
