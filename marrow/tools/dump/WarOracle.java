package icdump;

import com.mojang.authlib.GameProfile;
import java.io.PrintWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Prices;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.garrison.Tier;
import net.indcomplex.property.Claim;
import net.indcomplex.war.Facilities;
import net.indcomplex.war.ThreatData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Threats, sites, garrison pay and prices, computed by the original mod. */
@Mod("icwaroracle")
public class WarOracle {
   static boolean done;
   static long money;
   static int standing;

   public WarOracle() {
      NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
         if (done) return;
         done = true;
         try {
            run(e.getServer());
            System.out.println("icwaroracle ok");
            System.out.flush();
            Runtime.getRuntime().halt(0);
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("icwaroracle failed " + t);
         }
      });
   }

   static class Player extends FakePlayer {
      int said;
      Player(ServerLevel level) { super(level, new GameProfile(new UUID(0L, 7L), "Ann")); }
      @Override public void displayClientMessage(Component m, boolean bar) { said++; }
      @Override public void sendSystemMessage(Component m) { said++; }
   }

   static Object call(Class<?> c, String name, Object self, Object... args) throws Exception {
      for (Method m : c.getDeclaredMethods()) {
         if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
         m.setAccessible(true);
         try {
            return m.invoke(self, args);
         } catch (InvocationTargetException e) {
            throw new RuntimeException(name, e.getCause());
         } catch (IllegalArgumentException e) {
            continue;
         }
      }
      throw new NoSuchMethodException(name);
   }

   static PrintWriter open(String name, String head) throws Exception {
      Files.createDirectories(Path.of("oracle"));
      PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("oracle", name + ".tsv")));
      w.print(head.replace(' ', '\t') + "\n");
      return w;
   }

   static void line(PrintWriter w, Object... cells) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < cells.length; i++) b.append(i > 0 ? "\t" : "").append(cells[i]);
      w.print(b + "\n");
   }

   static Claim claim(Claim.Kind kind, int id, int x0, int z0, int x1, int z1, long owner, String biz) {
      Claim c = new Claim(kind, id);
      c.x0 = x0; c.z0 = z0; c.x1 = x1; c.z1 = z1;
      c.owner = new UUID(0L, owner);
      c.biz = biz;
      return c;
   }

   static Facilities.Facility site(Claim c, long worth) {
      return new Facilities.Facility("k", Facilities.Type.WORKSHOP, c.owner, c, null, c.x0, c.z0, c.x1, c.z1, worth, 0);
   }

   static void run(MinecraftServer server) throws Exception {
      Class<?> threat = Class.forName("net.indcomplex.war.Threat");
      Class<?> director = Class.forName("net.indcomplex.war.Director");
      Random r = new Random(12);
      threatRows(threat, director, r);
      siteRows(server, threat, r);
      takeRows(threat, r);
      payRows(server, director, r);
   }

   static void threatRows(Class<?> threat, Class<?> director, Random r) throws Exception {
      long[] worths = {0, 49, 50, 499_999, 500_000, 999_999, 1_000_000, 2_499_999, 2_500_000, 4_999_999, 5_000_000, 5_000_001, 19_999_999, 20_000_000, 90_000_000};
      try (PrintWriter w = open("war_gap", "worth standing spread ticks")) {
         for (long worth : worths) for (int st : new int[]{-100, -50, -49, -1, 0, 30})
            for (double spread : new double[]{0.8, 0.8 + r.nextDouble() * 0.4, 1.2}) line(w, worth, st, spread, call(threat, "gapTicks", null, worth, st, spread));
      }
      try (PrintWriter w = open("war_worth", "worth strength deed lot budget")) {
         for (long worth : worths) {
            Claim deed = claim(Claim.Kind.DEED, 1, 0, 0, 15, 15, 1, ""), lot = claim(Claim.Kind.LOT, 1, 0, 0, 15, 15, 1, "");
            line(w, worth, Facilities.strength(worth), call(threat, "strength", null, site(deed, worth)), call(threat, "strength", null, site(lot, worth)), call(threat, "budget", null, worth));
         }
      }
      try (PrintWriter w = open("war_outcome", "defence strength outcome")) {
         for (int s : new int[]{1, 4, 8, 16, 32, 64}) for (int d = 0; d <= s + 1; d++) line(w, d, s, call(threat, "outcome", null, d, s));
      }
      try (PrintWriter w = open("war_defence", "devices guards wall tier gates towers value")) {
         for (int i = 0; i < 200; i++) {
            Facilities.Defence d = new Facilities.Defence(r.nextInt(40), r.nextInt(30), r.nextInt(5), r.nextInt(5), r.nextInt(8), r.nextInt(12));
            line(w, d.devices(), d.guardPoints(), d.wallKind(), d.wallTier(), d.gates(), d.towers(), d.value());
         }
      }
      try (PrintWriter w = open("war_prices", "unit count repair back")) {
         for (int i = 0; i < 200; i++) {
            long unit = i < 4 ? i : (long) Math.pow(10, 1 + r.nextDouble() * 6);
            int n = 1 + r.nextInt(16);
            line(w, unit, n, call(threat, "repairPrice", null, unit), call(threat, "buyBack", null, unit, n));
         }
      }
      try (PrintWriter w = open("war_compass", "x z tx tz compass")) {
         for (int i = 0; i < 300; i++) {
            int x = r.nextInt(400) - 200, z = r.nextInt(400) - 200;
            int tx = i < 9 ? x + (i % 3 - 1) * 50 : r.nextInt(400) - 200, tz = i < 9 ? z + (i / 3 - 1) * 50 : r.nextInt(400) - 200;
            line(w, x, z, tx, tz, call(director, "compass", null, new BlockPos(x, 64, z), new BlockPos(tx, 80, tz)));
         }
      }
      try (PrintWriter w = open("war_clock", "seconds clock")) {
         for (int s : new int[]{0, 5, 59, 60, 61, 300, 599, 600, 3600}) line(w, s, call(threat, "clock", null, s));
      }
   }

   static void siteRows(MinecraftServer server, Class<?> threat, Random r) throws Exception {
      Claim.Kind[] kinds = Claim.Kind.values();
      try (PrintWriter w = open("war_merge", "claims groups")) {
         for (int i = 0; i < 120; i++) {
            List<Claim> all = new ArrayList<>();
            StringBuilder in = new StringBuilder(), out = new StringBuilder();
            for (int id = 1, n = 1 + r.nextInt(9); id <= n; id++) {
               int x = r.nextInt(5) * 16, z = r.nextInt(5) * 16;
               Claim c = claim(r.nextInt(5) == 0 ? kinds[r.nextInt(3)] : Claim.Kind.DEED, id, x, z, x + 15, z + 15, 1 + r.nextInt(8) / 7, r.nextInt(6) == 0 ? "acme" : "");
               all.add(r.nextInt(all.size() + 1), c);
            }
            for (Claim c : all) in.append(in.length() > 0 ? ";" : "").append(c.kind == Claim.Kind.DEED ? 1 : 0).append(',').append(c.id).append(',').append(c.x0).append(',').append(c.z0)
                    .append(',').append(c.owner.getLeastSignificantBits()).append(',').append(c.biz.isEmpty() ? 0 : 1);
            for (Object group : (List<?>) call(Facilities.class, "merge", null, all)) {
               out.append(out.length() > 0 ? ";" : "");
               boolean first = true;
               for (Object c : (List<?>) group) { out.append(first ? "" : ",").append(((Claim) c).id); first = false; }
            }
            line(w, in, out);
         }
      }
      try (PrintWriter w = open("war_away", "x0 z0 x1 z1 x z blocks")) {
         for (int i = 0; i < 150; i++) {
            Claim c = claim(Claim.Kind.DEED, 1, r.nextInt(60), r.nextInt(60), 60 + r.nextInt(60), 60 + r.nextInt(60), 1, "");
            double x = r.nextInt(400) / 2.0 - 40, z = r.nextInt(400) / 2.0 - 40;
            line(w, c.x0, c.z0, c.x1, c.z1, x, z, call(threat, "away", null, site(c, 0), x, z));
         }
      }
      GarrisonData data = GarrisonData.get(server.overworld());
      try (PrintWriter w = open("war_staff_cap", "wide deep cap barracks_cap")) {
         for (int i = 0; i < 60; i++) {
            int wide = 1 + r.nextInt(i < 30 ? 40 : 300), deep = 1 + r.nextInt(i < 30 ? 40 : 300);
            Claim c = claim(Claim.Kind.DEED, 1, 100_000, 100_000, 100_000 + wide - 1, 100_000 + deep - 1, 1, "");
            GuardSites.Site s = new GuardSites.Site("k", "n", List.of(c));
            int plain = GuardSites.cap(server, s);
            BlockPos at = new BlockPos(100_000, 70, 100_000);
            data.addBarracks(c.owner, at);
            line(w, wide, deep, plain, GuardSites.cap(server, s));
            data.removeBarracks(at);
         }
      }
   }

   static void takeRows(Class<?> threat, Random r) throws Exception {
      String[] items = {"minecraft:iron_ingot", "minecraft:dirt", "minecraft:diamond", "indcomplex:steel_ingot", "indcomplex:circuit_board", "indcomplex:shaft"};
      try (PrintWriter w = open("war_take", "stacks most money chest taken held")) {
         for (int i = 0; i < 160; i++) {
            ChestBlockEntity chest = new ChestBlockEntity(BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
            StringBuilder in = new StringBuilder(), out = new StringBuilder();
            for (int slot = 0; slot < 27; slot++) {
               if (r.nextInt(5) != 0) continue;
               String id = items[r.nextInt(items.length)];
               ItemStack s = new ItemStack(Prices.item(id));
               s.setCount(1 + r.nextInt(s.getMaxStackSize()));
               chest.setItem(slot, s);
               in.append(in.length() > 0 ? ";" : "").append(id).append(',').append(s.getCount()).append(',').append(net.indcomplex.machine.ListPaid.base(s, Prices.base(id)));
            }
            int stacks = r.nextBoolean() ? 3 : 1, most = r.nextInt(60);
            long budget = r.nextInt(5) == 0 ? -1 : r.nextInt(3000);
            ThreatData.P p = new ThreatData.P();
            List<BlockEntity> boxes = new ArrayList<>(List.of(chest));
            Object taken = call(threat, "take", null, p, boxes, "black_ledger", stacks, most, budget);
            for (ThreatData.Held h : p.held) out.append(out.length() > 0 ? ";" : "").append(BuiltInRegistries.ITEM.getKey(h.stack.getItem())).append(',').append(h.stack.getCount()).append(',').append(h.price);
            line(w, stacks, most, budget, in, taken, out);
         }
      }
   }

   static void payRows(MinecraftServer server, Class<?> director, Random r) throws Exception {
      Player ann = new Player(server.overworld());
      Hooks.standing = new Hooks.Standing() {
         @Override public int get(ServerPlayer p, String nation) { return standing; }
         @Override public void add(ServerPlayer p, String nation, int delta, String why) {}
      };
      Hooks.balance = p -> money;
      Hooks.charge = (p, amount, why) -> { if (money < amount) return false; money -= amount; return true; };
      try (PrintWriter w = open("war_peace", "standing cost")) {
         for (standing = -100; standing <= 100; standing += 7) line(w, standing, call(director, "peaceCost", null, ann, "ostrand"));
      }
      Class<?> respawns = Class.forName("net.indcomplex.garrison.Respawns");
      try (PrintWriter w = open("war_fee", "tier fee")) {
         for (Tier t : Tier.values()) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("tier", t.ordinal());
            line(w, t.ordinal(), call(respawns, "fee", null, "guard", tag));
         }
      }
      Class<?> payroll = Class.forName("net.indcomplex.garrison.Payroll"), staff = Class.forName("net.indcomplex.garrison.Staff");
      Constructor<?> make = payroll.getDeclaredConstructor();
      make.setAccessible(true);
      Field owed = payroll.getDeclaredField("owed");
      owed.setAccessible(true);
      try (PrintWriter w = open("war_payroll", "run wage days income owed money told quits")) {
         for (int run = 0; run < 60; run++) {
            int wage = Tier.values()[r.nextInt(3)].wage;
            Object who = Proxy.newProxyInstance(staff.getClassLoader(), new Class<?>[]{staff}, (self, m, args) -> m.getName().equals("wage") ? wage : m.getName().equals("rosterName") ? "Vance" : null);
            Object pay = make.newInstance();
            money = 0;
            for (int step = 0; step < 12; step++) {
               int days = r.nextInt(3) + 1;
               long income = r.nextInt(3) == 0 ? r.nextInt(5) * 150L : 0;
               money += income;
               owed.setInt(pay, owed.getInt(pay) + days);
               ann.said = 0;
               Object quits = call(payroll, "pay", pay, ann, who);
               line(w, run, wage, days, income, owed.getInt(pay), money, ann.said, quits);
               if ((Boolean) quits) break;
            }
         }
      }
   }
}
